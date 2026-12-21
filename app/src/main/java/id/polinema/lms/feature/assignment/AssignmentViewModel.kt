package id.polinema.lms.feature.assignment

import id.polinema.lms.core.network.DownloadPaths
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.polinema.lms.AppContainer
import id.polinema.lms.core.database.PageCache
import id.polinema.lms.core.model.AssignmentDetail
import id.polinema.lms.core.model.AssignmentEditConfig
import id.polinema.lms.core.model.AssignmentFile
import id.polinema.lms.core.model.TaskStatus
import id.polinema.lms.core.scraper.DraftFilePlanner
import id.polinema.lms.core.scraper.MoodleRichText
import id.polinema.lms.core.scraper.MoodleUrlSecurity
import id.polinema.lms.core.scraper.SubmitFinalResult
import id.polinema.lms.core.scraper.UploadFileInput
import id.polinema.lms.core.viewer.FileViewerKind
import id.polinema.lms.core.viewer.ViewerTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

data class PendingFile(
    val name: String,
    val mimeType: String,
    val bytes: ByteArray,
)

object SubmissionValidator {
    fun formatSizeLimit(bytes: Long): String {
        return if (bytes >= 1024L * 1024L) {
            val mb = bytes.toDouble() / (1024.0 * 1024.0)
            if (bytes % (1024L * 1024L) == 0L) "${mb.toInt()} MB" else String.format(Locale.US, "%.1f MB", mb)
        } else {
            "${(bytes / 1024L).coerceAtLeast(1)} KB"
        }
    }

    fun checkDuplicateFile(
        candidateName: String,
        pendingFiles: List<PendingFile>,
        existingFiles: List<AssignmentFile>,
        removedNames: Set<String>,
    ): String? {
        val dupPending = pendingFiles.any { it.name.equals(candidateName, ignoreCase = true) }
        val dupExisting = existingFiles.any {
            !removedNames.contains(it.name) && it.name.equals(candidateName, ignoreCase = true)
        }
        return if (dupPending || dupExisting) "File \"$candidateName\" sudah ada di daftar unggahan." else null
    }

    /**
     * Nama final untuk berkas pilihan dari `ContentResolver`:
     * - sama dengan berkas pending lain → diberi akhiran " (1)" dst. (dua berkas berbeda bernama sama);
     * - sama dengan berkas lama di Moodle → dipertahankan, artinya **mengganti** berkas lama.
     */
    fun resolvePendingName(candidateName: String, pendingFiles: List<PendingFile>): String =
        DraftFilePlanner.uniqueName(candidateName, pendingFiles.mapTo(HashSet()) { it.name.trim().lowercase(Locale.ROOT) })

    fun replacesExisting(candidateName: String, existingFiles: List<AssignmentFile>): Boolean =
        existingFiles.any { it.name.equals(candidateName.trim(), ignoreCase = true) }

    fun validateSizeBeforeRead(
        fileName: String,
        reportedSize: Long?,
        maxBytes: Long,
    ): String? {
        if (reportedSize != null && reportedSize > maxBytes && maxBytes > 0L) {
            return "Ukuran \"$fileName\" (${formatSizeLimit(reportedSize)}) melebihi batas Moodle (${formatSizeLimit(maxBytes)})."
        }
        return null
    }

    fun validate(
        config: AssignmentEditConfig,
        onlineTextPlain: String,
        newFiles: List<PendingFile>,
        removedFileNames: Set<String>,
    ): String? {
        val plan = DraftFilePlanner.plan(
            existingNames = config.existingFiles.map { it.name },
            removedNames = removedFileNames,
            pending = newFiles.map { UploadFileInput(it.name, it.mimeType, it.bytes) },
        )
        val hasAnyFile = plan.finalFileCount > 0
        val hasText = config.allowOnlineText && onlineTextPlain.trim().isNotEmpty()
        if (!hasAnyFile && !hasText) {
            return "Isi teks jawaban atau pilih minimal 1 file sebelum menyimpan."
        }
        if (config.allowFileUpload && plan.finalFileCount > config.maxFiles) {
            return "Maksimal ${config.maxFiles} berkas untuk tugas ini."
        }
        for (file in newFiles) {
            if (file.bytes.size.toLong() > config.maxBytes) {
                return "Ukuran \"${file.name}\" melebihi batas Moodle (${formatSizeLimit(config.maxBytes)})."
            }
        }
        return null
    }
}

/** Kesiapan form pengumpulan; hanya [READY] yang boleh diisi dan dikirim. */
enum class SubmissionFormState { LOADING, READY, UNAVAILABLE }

data class AssignmentUiState(
    val cmid: String? = null,
    val isLoading: Boolean = true,
    val form: SubmissionFormState = SubmissionFormState.LOADING,
    val isSubmitting: Boolean = false,
    val detail: AssignmentDetail? = null,
    val onlineTextPlain: String = "",
    val pendingFiles: List<PendingFile> = emptyList(),
    val removedFileNames: Set<String> = emptySet(),
    val statementDialogText: String? = null,
    val confirmFinalDialogVisible: Boolean = false,
    val feedbackBanner: String? = null,
    val isError: Boolean = false,
    /** Teks editor awal hasil konversi HTML Moodle; bila tak diubah, HTML asli dikirim apa adanya. */
    val initialEditableText: String = "",
    /** Draft dari web memuat elemen (tabel/gambar/dll.) yang hilang bila teksnya diedit di sini. */
    val richTextLossWarning: Boolean = false,
    val groupOverwriteDialogVisible: Boolean = false,
    /** Progres unggah per nama berkas (0f..1f). */
    val uploadProgress: Map<String, Float> = emptyMap(),
    val viewerTarget: ViewerTarget? = null,
) {
    val onlineTextEdited: Boolean get() = onlineTextPlain.trim() != initialEditableText.trim()

    /** Terapkan [detail] terbaru; teks yang sudah diketik dan berkas pilihan tidak ikut hilang. */
    fun withLoaded(detail: AssignmentDetail, editableText: String, lossy: Boolean): AssignmentUiState = copy(
        isLoading = false,
        form = SubmissionFormState.READY,
        detail = detail,
        onlineTextPlain = if (onlineTextEdited) onlineTextPlain else editableText,
        initialEditableText = editableText,
        richTextLossWarning = lossy,
    )
}

class AssignmentViewModel(
    private val container: AppContainer,
) : ViewModel() {

    private val _state = MutableStateFlow(AssignmentUiState())
    val state: StateFlow<AssignmentUiState> = _state.asStateFlow()

    private val pageCache = container.newPageCache()
    private var loadJob: Job? = null

    private val loader = AssignmentLoader(
        state = _state,
        readCached = { cmid ->
            pageCache.get<AssignmentDetail>(PageCache.assignment(cmid))
                ?: container.database.taskDao().getByCmid(cmid)?.let(AssignmentLoader::previewOf)
        },
        fetchPage = { cmid -> container.moodleAssignScraper.fetchAssignmentPage(cmid) },
        fetchForm = { page -> container.moodleAssignScraper.fetchSubmissionForm(page) },
        onLoaded = ::persist,
    )

    /**
     * Buka tugas [cmid]. Kembali ke tugas yang sama (mis. dari penampil berkas) tidak memuat ulang
     * selama datanya masih baru, dan isian yang belum disimpan tetap ada.
     */
    fun load(cmid: String) {
        val alreadyLoading = _state.value.cmid == cmid && loadJob?.isActive == true
        if (alreadyLoading || !loader.needsLoad(cmid)) return
        startLoad(cmid)
    }

    /** Tombol "Coba lagi" saat form pengumpulan gagal dimuat. */
    fun retry() {
        val cmid = _state.value.cmid ?: return
        startLoad(cmid)
    }

    private fun startLoad(cmid: String) {
        // Respons tugas sebelumnya tidak boleh menimpa tugas yang sekarang dibuka.
        loadJob?.cancel()
        loadJob = viewModelScope.launch { loader.load(cmid) }
    }

    /** Simpan detail terbaru ke cache dan samakan status di daftar tugas. */
    private suspend fun persist(detail: AssignmentDetail) {
        pageCache.put(PageCache.assignment(detail.cmid), detail)
        container.database.taskDao().updateVerification(
            cmid = detail.cmid,
            status = detail.status,
            submissionInfo = detail.submittedFiles.joinToString(", ") { it.name }.ifBlank { null },
            isWrongClass = false,
            verified = true,
            verifiedAt = System.currentTimeMillis(),
        )
        if (detail.status == TaskStatus.SUBMITTED) {
            container.deadlineScheduler.cancelForTask(detail.cmid)
        }
    }

    fun updateOnlineText(value: String) {
        _state.value = _state.value.copy(onlineTextPlain = value, feedbackBanner = null, isError = false)
    }

    fun addFilesFromUris(context: Context, uris: List<Uri>) {
        val current = _state.value
        val detail = current.detail ?: return
        val maxBytes = detail.editConfig.maxBytes

        viewModelScope.launch(Dispatchers.IO) {
            val nextPending = current.pendingFiles.toMutableList()
            var errorMsg: String? = null
            var infoMsg: String? = null

            for (uri in uris) {
                val (resolvedName, reportedSize) = resolveFileMeta(context, uri)
                val name = SubmissionValidator.resolvePendingName(
                    resolvedName ?: "berkas_${System.currentTimeMillis()}",
                    nextPending,
                )
                if (SubmissionValidator.replacesExisting(name, detail.editConfig.existingFiles)) {
                    infoMsg = "\"$name\" akan menggantikan berkas lama dengan nama yang sama."
                }

                val sizeErr = SubmissionValidator.validateSizeBeforeRead(name, reportedSize, maxBytes)
                if (sizeErr != null) {
                    errorMsg = sizeErr
                    continue
                }

                val bytes = runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val buffer = java.io.ByteArrayOutputStream()
                        val chunk = ByteArray(8192)
                        var total = 0L
                        while (true) {
                            val n = stream.read(chunk)
                            if (n <= 0) break
                            total += n
                            if (maxBytes > 0L && total > maxBytes) {
                                errorMsg = "Ukuran \"$name\" melebihi batas Moodle (${SubmissionValidator.formatSizeLimit(maxBytes)})."
                                return@use null
                            }
                            buffer.write(chunk, 0, n)
                        }
                        buffer.toByteArray()
                    }
                }.getOrNull() ?: continue

                val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                nextPending += PendingFile(name, mime, bytes)
            }

            _state.value = _state.value.copy(
                pendingFiles = nextPending,
                feedbackBanner = errorMsg ?: infoMsg,
                isError = errorMsg != null,
            )
        }
    }

    fun removePendingFile(name: String) {
        _state.value = _state.value.copy(
            pendingFiles = _state.value.pendingFiles.filterNot { it.name == name },
        )
    }

    fun toggleRemoveExistingFile(name: String) {
        val set = _state.value.removedFileNames
        val next = if (set.contains(name)) set - name else set + name
        _state.value = _state.value.copy(removedFileNames = next)
    }

    /**
     * @param confirmedGroupOverwrite pengguna sudah setuju menimpa draft/final kelompok yang dibuat
     *   anggota lain (team submission bersifat satu untuk seluruh kelompok).
     */
    fun saveDraft(confirmedGroupOverwrite: Boolean = false) {
        val current = _state.value
        val detail = current.detail ?: return
        if (current.isSubmitting || current.form != SubmissionFormState.READY) return

        val validationError = SubmissionValidator.validate(
            config = detail.editConfig,
            onlineTextPlain = current.onlineTextPlain,
            newFiles = current.pendingFiles,
            removedFileNames = current.removedFileNames,
        )
        if (validationError != null) {
            _state.value = current.copy(feedbackBanner = validationError, isError = true)
            return
        }
        if (detail.hasExistingTeamSubmission && !confirmedGroupOverwrite) {
            _state.value = current.copy(groupOverwriteDialogVisible = true)
            return
        }

        val onlineTextHtml = when {
            !detail.editConfig.allowOnlineText -> null
            // Tidak diubah → kirim HTML asli Moodle apa adanya (tanpa kehilangan format web/PC).
            MoodleRichText.isUnchanged(detail.editConfig.existingOnlineTextHtml, current.onlineTextPlain) -> null
            else -> MoodleRichText.editableToHtml(current.onlineTextPlain)
        }

        loadJob?.cancel()
        _state.value = current.copy(
            isLoading = false,
            isSubmitting = true,
            feedbackBanner = null,
            isError = false,
            groupOverwriteDialogVisible = false,
            uploadProgress = current.pendingFiles.associate { it.name to 0f },
        )
        viewModelScope.launch {
            runCatching {
                container.moodleSubmitScraper.saveSubmission(
                    cmid = detail.cmid,
                    onlineTextHtml = onlineTextHtml,
                    filesToUpload = current.pendingFiles.map { UploadFileInput(it.name, it.mimeType, it.bytes) },
                    removeFileNames = current.removedFileNames.toList(),
                    onProgress = { p ->
                        // Nama bisa berubah oleh planner (penggantian berkas lama) → cocokkan berdasarkan index.
                        val key = current.pendingFiles.getOrNull(p.fileIndex)?.name ?: p.fileName
                        _state.update { it.copy(uploadProgress = it.uploadProgress + (key to p.fraction)) }
                    },
                )
            }.onSuccess { updated ->
                val editable = MoodleRichText.htmlToEditable(updated.editConfig.existingOnlineTextHtml)
                val pendingTeam = updated.teamMembersPendingSubmit
                _state.value = _state.value.copy(
                    isSubmitting = false,
                    detail = updated,
                    onlineTextPlain = editable.ifBlank { current.onlineTextPlain },
                    initialEditableText = editable.ifBlank { current.onlineTextPlain },
                    richTextLossWarning = MoodleRichText.hasLossyContent(updated.editConfig.existingOnlineTextHtml),
                    pendingFiles = emptyList(),
                    removedFileNames = emptySet(),
                    uploadProgress = emptyMap(),
                    feedbackBanner = when {
                        updated.needsFinalConfirm -> "Draft tersimpan. Tekan \"Kirim Final\" agar dinilai dosen."
                        pendingTeam.isNotEmpty() -> "Tersimpan. Menunggu anggota kelompok: ${pendingTeam.joinToString(", ")}."
                        else -> "Pengumpulan tersimpan dan terverifikasi di Moodle."
                    },
                    isError = false,
                )
                loader.markFresh()
                persist(updated)
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _state.value = _state.value.copy(
                    isSubmitting = false,
                    uploadProgress = emptyMap(),
                    feedbackBanner = err.message ?: "Gagal menyimpan pengumpulan tugas.",
                    isError = true,
                )
            }
        }
    }

    fun dismissGroupOverwriteDialog() {
        _state.value = _state.value.copy(groupOverwriteDialogVisible = false)
    }

    fun requestConfirmFinal() {
        _state.value = _state.value.copy(confirmFinalDialogVisible = true)
    }

    fun dismissConfirmDialogs() {
        _state.value = _state.value.copy(confirmFinalDialogVisible = false, statementDialogText = null)
    }

    fun submitFinal(acceptStatement: Boolean) {
        val detail = _state.value.detail ?: return
        loadJob?.cancel()
        _state.value = _state.value.copy(
            isLoading = false,
            isSubmitting = true,
            confirmFinalDialogVisible = false,
            statementDialogText = null,
            feedbackBanner = null,
        )
        viewModelScope.launch {
            runCatching {
                container.moodleSubmitScraper.submitFinal(detail.cmid, acceptStatement)
            }.onSuccess { res ->
                when (res) {
                    is SubmitFinalResult.StatementRequired -> {
                        _state.value = _state.value.copy(
                            isSubmitting = false,
                            statementDialogText = res.statementText,
                        )
                    }
                    is SubmitFinalResult.Success -> {
                        val pendingTeam = res.detail.teamMembersPendingSubmit
                        _state.value = _state.value.copy(
                            isSubmitting = false,
                            detail = res.detail,
                            feedbackBanner = if (pendingTeam.isNotEmpty()) {
                                "Konfirmasi Anda terkirim. Menunggu anggota kelompok: ${pendingTeam.joinToString(", ")}."
                            } else {
                                "Tugas berhasil dikirim final!"
                            },
                            isError = false,
                        )
                        loader.markFresh()
                        persist(res.detail)
                    }
                }
            }.onFailure { err ->
                _state.value = _state.value.copy(
                    isSubmitting = false,
                    feedbackBanner = err.message ?: "Konfirmasi final gagal.",
                    isError = true,
                )
            }
        }
    }

    fun downloadAttachment(context: Context, file: AssignmentFile) {
        viewModelScope.launch {
            val target = DownloadPaths.targetFor(context.cacheDir, file.url, file.name, "lampiran.bin")
            val safeName = target.name
            container.sessionCoordinator.downloadAuthenticatedFile(file.url, target)
                .onSuccess { downloaded ->
                    if (FileViewerKind.of(file.name, file.mimeType) != FileViewerKind.OTHER) {
                        _state.value = _state.value.copy(viewerTarget = ViewerTarget(downloaded.path, file.name))
                        return@onSuccess
                    }
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", downloaded)
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, context.contentResolver.getType(uri) ?: "*/*")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching { context.startActivity(intent) }.onFailure {
                        _state.value = _state.value.copy(
                            feedbackBanner = "Tidak ada aplikasi pembuka untuk $safeName.",
                            isError = true,
                        )
                    }
                }
                .onFailure { err ->
                    _state.value = _state.value.copy(
                        feedbackBanner = err.message ?: "Gagal mengunduh lampiran.",
                        isError = true,
                    )
                }
        }
    }

    fun consumeViewerTarget() {
        _state.value = _state.value.copy(viewerTarget = null)
    }

    fun showError(msg: String) {
        _state.value = _state.value.copy(feedbackBanner = msg, isError = true)
    }

    fun ssoUrlFor(moodleUrl: String): String = container.spadaScraper.resolveGatewaySsoUrl(moodleUrl)

    private fun resolveFileMeta(context: Context, uri: Uri): Pair<String?, Long?> {
        var name: String? = null
        var size: Long? = null
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nIdx >= 0) name = cursor.getString(nIdx)
                if (sIdx >= 0 && !cursor.isNull(sIdx)) size = cursor.getLong(sIdx)
            }
        }
        return (name ?: uri.lastPathSegment?.substringAfterLast('/')) to size
    }
}
