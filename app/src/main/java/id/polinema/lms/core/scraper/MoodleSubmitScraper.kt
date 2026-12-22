package id.polinema.lms.core.scraper

import id.polinema.lms.core.domain.formatSizeLimit
import id.polinema.lms.core.model.AssignmentDetail
import id.polinema.lms.core.network.BytesSource
import id.polinema.lms.core.network.HasUserMessage
import id.polinema.lms.core.network.MultipartFilePart
import id.polinema.lms.core.network.SessionCoordinator
import id.polinema.lms.core.network.UploadSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jsoup.Jsoup

class MoodleUploadException(
    message: String,
    val code: String = "UPLOAD_FAILED",
) : Exception(message), HasUserMessage

data class UploadFileInput(
    val fileName: String,
    val mimeType: String,
    val source: UploadSource,
) {
    constructor(fileName: String, mimeType: String, bytes: ByteArray) : this(fileName, mimeType, BytesSource(bytes))
}

data class UploadProgress(
    val fileIndex: Int,
    val fileName: String,
    val sentBytes: Long,
    val totalBytes: Long,
    val done: Boolean = false,
) {
    val fraction: Float get() = if (totalBytes <= 0L) 0f else (sentBytes.toFloat() / totalBytes).coerceIn(0f, 1f)
}

/** `sesskey` atau `MoodleSession` tidak lagi valid di tengah alur multi-langkah. */
class MoodleSessionLostException : Exception("Sesi Moodle kedaluwarsa"), HasUserMessage

sealed interface SubmitFinalResult {
    data class Success(val detail: AssignmentDetail) : SubmitFinalResult
    data class StatementRequired(val statementText: String) : SubmitFinalResult
}

class MoodleSubmitScraper(
    private val coordinator: SessionCoordinator,
    private val moodleBaseUrl: String = SpadaScraper.MOODLE_BASE_URL,
) {
    /**
     * Simpan pengumpulan (draft/final tergantung pengaturan tugas).
     *
     * @param onlineTextHtml HTML Online Text baru; `null` = pertahankan HTML yang sudah ada di Moodle
     *   apa adanya (lossless, mis. draft rich-text dari web/PC yang tidak diubah).
     * @param onProgress progres unggah per berkas (index berkas, byte terkirim, total byte).
     *
     * Bila `sesskey`/`MoodleSession` kedaluwarsa di tengah proses (mis. unggahan besar yang lama),
     * sesi diperbarui, form diambil ulang (itemid draft area baru) lalu seluruh rencana diulang dari awal
     * — berkas yang sempat terunggah di draft area lama tidak ikut tersimpan, jadi tidak ada duplikat.
     */
    suspend fun saveSubmission(
        cmid: String,
        onlineTextHtml: String?,
        filesToUpload: List<UploadFileInput>,
        removeFileNames: List<String>,
        onProgress: (UploadProgress) -> Unit = {},
    ): AssignmentDetail {
        var attempt = 0
        while (true) {
            try {
                return saveSubmissionOnce(cmid, onlineTextHtml, filesToUpload, removeFileNames, onProgress)
            } catch (e: MoodleSessionLostException) {
                if (attempt++ >= MAX_SESSION_RECOVERY) {
                    throw MoodleUploadException(
                        "Sesi Moodle berakhir saat menyimpan tugas. Silakan coba lagi.",
                        "SESSION_LOST",
                    )
                }
                coordinator.refreshSpadaAndMoodle()
            }
        }
    }

    private suspend fun saveSubmissionOnce(
        cmid: String,
        onlineTextHtml: String?,
        filesToUpload: List<UploadFileInput>,
        removeFileNames: List<String>,
        onProgress: (UploadProgress) -> Unit,
    ): AssignmentDetail = withContext(Dispatchers.Default) {
        val editUrl = "${moodleBaseUrl}mod/assign/view.php?id=${MoodleUrlSecurity.requireMoodleId(cmid)}&action=editsubmission"
        val editRes = coordinator.fetchMoodleResponse(editUrl)
        val form = MoodleAssignScraper.parseEditSubmissionForm(editRes.body, moodleBaseUrl)

        if (form.sesskey.isBlank()) {
            throw MoodleUploadException("Form pengumpulan tugas tidak dapat diakses atau sudah ditutup.", "FORM_UNAVAILABLE")
        }

        if (filesToUpload.isNotEmpty() && !form.allowFileUpload) {
            throw MoodleUploadException("Tugas ini tidak menerima unggahan berkas.", "FILE_UPLOAD_DISABLED")
        }

        val plan = DraftFilePlanner.plan(
            existingNames = form.existingFiles.map { it.name },
            removedNames = removeFileNames.toSet(),
            pending = filesToUpload,
        )

        if (form.allowFileUpload) {
            if (plan.finalFileCount > form.maxFiles) {
                throw MoodleUploadException(
                    "Jumlah file melebihi batas maksimal tugas ini (${form.maxFiles} file).",
                    "TOO_MANY_FILES",
                )
            }
            for (file in plan.uploads) {
                if (file.source.size > form.maxBytes) {
                    throw MoodleUploadException(
                        "File \"${file.fileName}\" melebihi batas ukuran Moodle (${formatSizeLimit(form.maxBytes)}).",
                        "FILE_TOO_LARGE_MOODLE",
                    )
                }
            }
        }

        if (form.allowFileUpload && !form.fileManagerItemId.isNullOrBlank()) {
            for (filename in plan.deletes) {
                val delRes = coordinator.postMoodleForm(
                    url = "${moodleBaseUrl}repository/draftfiles_ajax.php?action=delete",
                    fields = listOf(
                        "sesskey" to form.sesskey,
                        "itemid" to form.fileManagerItemId,
                        "filepath" to "/",
                        "filename" to filename,
                        "client_id" to form.clientId.orEmpty(),
                    ),
                    headers = mapOf("Referer" to editUrl),
                )
                val delError = extractJsonError(delRes.body)
                if (isSessionLost(delRes.body, delError)) throw MoodleSessionLostException()
                if (!delRes.isSuccessful || delError != null) {
                    throw MoodleUploadException(
                        delError ?: "Gagal menghapus berkas lama \"$filename\" dari Moodle.",
                        "DELETE_FILE_FAILED",
                    )
                }
            }

            plan.uploads.forEachIndexed { index, file ->
                onProgress(UploadProgress(index, file.fileName, 0L, file.source.size))
                val upRes = coordinator.postMoodleMultipart(
                    url = "${moodleBaseUrl}repository/repository_ajax.php?action=upload",
                    fields = mapOf(
                        "sesskey" to form.sesskey,
                        "repo_id" to (form.uploadRepoId ?: "4"),
                        "itemid" to form.fileManagerItemId,
                        "client_id" to form.clientId.orEmpty(),
                        "ctx_id" to form.ctxId.orEmpty(),
                        "env" to "filemanager",
                        "savepath" to "/",
                        "overwrite" to "1",
                    ),
                    files = listOf(
                        MultipartFilePart("repo_upload_file", file.fileName, file.mimeType, file.source),
                    ),
                    headers = mapOf("Referer" to editUrl),
                    onProgress = { sent, total ->
                        onProgress(UploadProgress(index, file.fileName, sent, total))
                    },
                )
                val upError = extractJsonError(upRes.body)
                if (isSessionLost(upRes.body, upError)) throw MoodleSessionLostException()
                if (!upRes.isSuccessful || upError != null) {
                    throw MoodleUploadException(
                        upError ?: "Gagal mengunggah file \"${file.fileName}\" ke Moodle.",
                        "MOODLE_UPLOAD_REJECTED",
                    )
                }
                onProgress(UploadProgress(index, file.fileName, file.source.size, file.source.size, done = true))
            }
        }

        val saveFields = LinkedHashMap<String, String>(form.hiddenFields)
        saveFields["id"] = cmid
        saveFields["action"] = "savesubmission"
        saveFields["sesskey"] = form.sesskey
        saveFields["submitbutton"] = "Save changes"

        if (form.allowOnlineText) {
            saveFields["onlinetext_editor[text]"] = onlineTextHtml ?: form.rawOnlineTextHtml.ifBlank { form.existingOnlineTextHtml }
            saveFields["onlinetext_editor[format]"] = "1"
            form.onlineTextItemId?.let { saveFields["onlinetext_editor[itemid]"] = it }
        }
        if (form.allowFileUpload && !form.fileManagerItemId.isNullOrBlank()) {
            saveFields["files_filemanager"] = form.fileManagerItemId
        }

        val saveRes = coordinator.postMoodleForm(
            url = "${moodleBaseUrl}mod/assign/view.php",
            fields = saveFields.entries.map { it.key to it.value },
            headers = mapOf("Referer" to editUrl),
        )
        val saveErr = extractMoodleErrorBanner(saveRes.body)
        if (isSessionLost(saveRes.body, saveErr)) throw MoodleSessionLostException()
        if (!saveRes.isSuccessful || saveErr != null) {
            throw MoodleUploadException(
                saveErr ?: "Moodle menolak penyimpanan pengumpulan tugas. Periksa batas waktu dan jenis berkas.",
                "SAVE_REJECTED",
            )
        }

        reloadAfterWrite(cmid, "Pengumpulan sudah tersimpan di Moodle")
    }

    /**
     * Baca ulang halaman tugas setelah Moodle menerima perubahan. Kegagalan di sini bukan kegagalan
     * menyimpan, jadi pesannya harus mengatakan bahwa perubahannya sudah masuk.
     */
    private suspend fun reloadAfterWrite(cmid: String, doneMessage: String): AssignmentDetail {
        val viewUrl = "${moodleBaseUrl}mod/assign/view.php?id=$cmid"
        return try {
            val viewHtml = coordinator.fetchMoodleHtml(viewUrl)
            val editHtml = if (MoodleAssignScraper.hasEditSubmissionEntry(viewHtml)) {
                coordinator.fetchMoodleHtml("$viewUrl&action=editsubmission")
            } else {
                null
            }
            MoodleAssignScraper.parseAssignmentDetail(viewHtml, cmid, editHtml, moodleBaseUrl)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            throw MoodleUploadException("$doneMessage, tetapi halamannya gagal dimuat ulang. Tarik layar untuk memeriksa.", SAVED_UNVERIFIED)
        }
    }

    /** Sesi yang habis di tengah alur dipulihkan sekali, sama seperti [saveSubmission]. */
    suspend fun submitFinal(cmid: String, acceptStatement: Boolean): SubmitFinalResult {
        var attempt = 0
        while (true) {
            try {
                return submitFinalOnce(cmid, acceptStatement)
            } catch (e: MoodleSessionLostException) {
                if (attempt++ >= MAX_SESSION_RECOVERY) {
                    throw MoodleUploadException("Sesi Moodle berakhir saat mengirim final. Silakan coba lagi.", "SESSION_LOST")
                }
                coordinator.refreshSpadaAndMoodle()
            }
        }
    }

    private suspend fun submitFinalOnce(cmid: String, acceptStatement: Boolean): SubmitFinalResult = withContext(Dispatchers.Default) {
        val confirmUrl = "${moodleBaseUrl}mod/assign/view.php?id=${MoodleUrlSecurity.requireMoodleId(cmid)}&action=submit"
        val confirmRes = coordinator.fetchMoodleResponse(confirmUrl)
        if (isSessionLost(confirmRes.body, null)) throw MoodleSessionLostException()
        val doc = Jsoup.parse(confirmRes.body)
        val form = doc.selectFirst("form.mform")
            ?: throw MoodleUploadException("Halaman konfirmasi pengiriman final tidak ditemukan.", "CONFIRM_UNAVAILABLE")

        val statementInput = form.selectFirst("input[name=submissionstatement]")
        if (statementInput != null && !acceptStatement) {
            val labelText = form.selectFirst("label")?.text()?.replace(Regex("""\s+"""), " ")?.trim()
                ?.ifBlank { DEFAULT_STATEMENT }
                ?: DEFAULT_STATEMENT
            return@withContext SubmitFinalResult.StatementRequired(labelText)
        }

        val bodyFields = LinkedHashMap<String, String>()
        form.select("input[type=hidden]").forEach { el ->
            val name = el.attr("name")
            if (name.isNotBlank()) bodyFields[name] = el.attr("value")
        }
        if (bodyFields["sesskey"].isNullOrBlank()) {
            throw MoodleUploadException("Token konfirmasi Moodle tidak ditemukan.", "CONFIRM_UNAVAILABLE")
        }
        bodyFields["id"] = cmid
        bodyFields["action"] = "submitforgrading"
        if (statementInput != null) bodyFields["submissionstatement"] = "1"
        bodyFields["submitbutton"] = "Continue"

        val postRes = coordinator.postMoodleForm(
            url = "${moodleBaseUrl}mod/assign/view.php",
            fields = bodyFields.entries.map { it.key to it.value },
            headers = mapOf("Referer" to confirmUrl),
        )
        val postErr = extractMoodleErrorBanner(postRes.body)
        if (isSessionLost(postRes.body, postErr)) throw MoodleSessionLostException()
        if (!postRes.isSuccessful || postErr != null) {
            throw MoodleUploadException(postErr ?: "Konfirmasi final ditolak oleh Moodle.", "CONFIRM_REJECTED")
        }

        SubmitFinalResult.Success(reloadAfterWrite(cmid, "Tugas sudah dikirim final"))
    }

    companion object {
        private const val DEFAULT_STATEMENT = "Saya menyatakan tugas ini adalah karya saya sendiri."
        private const val MAX_SESSION_RECOVERY = 1

        /** Kode [MoodleUploadException]: perubahan diterima Moodle, hanya pembacaan ulangnya yang gagal. */
        const val SAVED_UNVERIFIED = "SAVED_UNVERIFIED"
        // Hanya penanda spesifik: kata "sesskey" sendiri muncul di hampir setiap halaman (M.cfg).
        private val SESSION_LOST_MARKERS = listOf(
            "invalidsesskey",
            "requireloginerror",
            "session has most likely timed out",
            "your session has expired",
            "sesi anda kemungkinan besar telah habis",
            "sesi anda telah berakhir",
        )

        /** Deteksi respons Moodle yang menandakan `sesskey`/sesi tidak berlaku lagi. */
        fun isSessionLost(body: String, extractedError: String?): Boolean {
            val haystack = (extractedError.orEmpty() + " " + body.take(8_000)).lowercase()
            return SESSION_LOST_MARKERS.any { haystack.contains(it) }
        }

        private fun extractJsonError(raw: String): String? = runCatching {
            val obj = Json.parseToJsonElement(raw).jsonObject
            obj["error"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
        }.getOrNull()

        private fun extractMoodleErrorBanner(html: String): String? {
            val doc = Jsoup.parse(html)
            // Moodle menaruh wadah error kosong di tiap isian: cari yang pertama berisi teks.
            fun firstText(query: String) = doc.select(query).firstNotNullOfOrNull { el ->
                el.text().replace(Regex("""\s+"""), " ").trim().takeIf(String::isNotBlank)
            }
            return firstText(".alert-danger, .errorbox, .errormessage")
                ?: firstText("span.error, div.form-control-feedback, div.invalid-feedback")
        }
    }
}
