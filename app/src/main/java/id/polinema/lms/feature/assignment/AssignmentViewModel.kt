package id.polinema.lms.feature.assignment

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.viewModelScope
import id.polinema.lms.AppContainer
import id.polinema.lms.core.database.PageCache
import id.polinema.lms.core.domain.formatSizeLimit
import id.polinema.lms.core.model.AssignmentDetail
import id.polinema.lms.core.model.AssignmentEditConfig
import id.polinema.lms.core.model.AssignmentFile
import id.polinema.lms.core.model.TaskStatus
import id.polinema.lms.core.network.BytesSource
import id.polinema.lms.core.network.FileSource
import id.polinema.lms.core.network.UploadSource
import id.polinema.lms.core.network.UserErrors
import id.polinema.lms.core.scraper.DraftFilePlanner
import id.polinema.lms.core.scraper.MoodleRichText
import id.polinema.lms.core.scraper.MoodleSubmitScraper
import id.polinema.lms.core.scraper.MoodleUploadException
import id.polinema.lms.core.scraper.SubmitFinalResult
import id.polinema.lms.core.scraper.UploadFileInput
import id.polinema.lms.core.viewer.ViewerTarget
import id.polinema.lms.feature.navigation.SessionViewModel
import id.polinema.lms.feature.viewer.FileOpener
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

data class PendingFile(
    val name: String,
    val mimeType: String,
    val source: UploadSource,
) {
    constructor(name: String, mimeType: String, bytes: ByteArray) : this(name, mimeType, BytesSource(bytes))

    fun toUpload() = UploadFileInput(name, mimeType, source)
}

/** Jawaban yang diketik tetapi belum dikirim. [base] = teks di Moodle saat mulai mengetik. */
@Serializable
data class UnsavedText(val text: String, val base: String)

object SubmissionValidator {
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
            pending = newFiles.map(PendingFile::toUpload),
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
            if (file.source.size > config.maxBytes) {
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
    /** Setelah simpan berhasil, lanjutkan ke dialog konfirmasi kirim final. */
    val finalAfterSave: Boolean = false,
    /** Berkas pilihan sedang disalin (bisa lama bila asalnya dari cloud); simpan dan kirim menunggu. */
    val isReadingFiles: Boolean = false,
    /** Progres unggah per nama berkas (0f..1f). */
    val uploadProgress: Map<String, Float> = emptyMap(),
    val viewerTarget: ViewerTarget? = null,
) {
    val onlineTextEdited: Boolean get() = onlineTextPlain.trim() != initialEditableText.trim()

    /** Ada isian yang akan hilang bila halaman ini ditinggalkan. */
    val hasUnsavedChanges: Boolean
        get() = form == SubmissionFormState.READY &&
            (pendingFiles.isNotEmpty() || removedFileNames.isNotEmpty() || onlineTextEdited)

    /** Pulihkan jawaban yang belum sempat dikirim sebelum aplikasi ditutup. */
    fun withUnsavedText(unsaved: UnsavedText?): AssignmentUiState {
        if (unsaved == null || onlineTextEdited || unsaved.text.trim() == initialEditableText.trim()) return this
        val changedInMoodle = unsaved.base.trim() != initialEditableText.trim()
        return copy(
            onlineTextPlain = unsaved.text,
            feedbackBanner = if (changedInMoodle) {
                "Jawaban yang belum tersimpan dipulihkan, tetapi versi di Moodle sudah berubah sejak itu. Periksa sebelum menyimpan."
            } else {
                "Jawaban yang belum tersimpan dipulihkan. Simpan supaya masuk ke Moodle."
            },
            isError = changedInMoodle,
        )
    }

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
) : SessionViewModel(container) {

    private val _state = MutableStateFlow(AssignmentUiState())
    val state: StateFlow<AssignmentUiState> = _state.asStateFlow()

    private val pageCache = container.newPageCache()
    private var loadJob: Job? = null
    private var unsavedTextJob: Job? = null

    /** Tugas yang sedang disimpan atau dikirim, walau pengguna sudah membuka tugas lain. */
    private val submitting = MutableStateFlow<Set<String>>(emptySet())

    private val loader = AssignmentLoader(
        state = _state,
        readCached = { cmid ->
            pageCache.get<AssignmentDetail>(PageCache.assignment(cmid))
                ?: container.database.taskDao().getByCmid(cmid)?.let(AssignmentLoader::previewOf)
        },
        fetchPage = { cmid -> container.moodleAssignScraper.fetchAssignmentPage(cmid) },
        fetchForm = { page -> container.moodleAssignScraper.fetchSubmissionForm(page) },
        onLoaded = ::persist,
        readUnsavedText = { cmid -> pageCache.get<UnsavedText>(PageCache.unsavedText(cmid)) },
    )

    /** Ubah layar hanya bila [cmid] masih tugas yang terbuka; hasil tugas lain tidak boleh tampil di sini. */
    private inline fun updateFor(cmid: String, crossinline change: AssignmentUiState.() -> AssignmentUiState) {
        _state.update { if (it.cmid == cmid) it.change() else it }
    }

    /**
     * Buka tugas [cmid]. Kembali ke tugas yang sama (mis. dari penampil berkas) tidak memuat ulang
     * selama datanya masih baru, dan isian yang belum disimpan tetap ada.
     */
    fun load(cmid: String) {
        val alreadyLoading = _state.value.cmid == cmid && loadJob?.isActive == true
        if (alreadyLoading || !loader.needsLoad(cmid)) return
        startLoad(cmid)
    }

    /** Muat ulang dari Moodle: tombol "Coba lagi" dan tarik untuk menyegarkan. */
    fun retry() {
        val current = _state.value
        if (current.isSubmitting) return
        startLoad(current.cmid ?: return)
    }

    private fun startLoad(cmid: String) {
        // Respons tugas sebelumnya tidak boleh menimpa tugas yang sekarang dibuka.
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            loader.load(cmid)
        }
        updateFor(cmid) { copy(isSubmitting = cmid in submitting.value) }
    }

    /** Simpan detail terbaru ke cache dan samakan status di daftar tugas. */
    private suspend fun persist(detail: AssignmentDetail) {
        pageCache.put(PageCache.assignment(detail.cmid), detail)
        val dao = container.database.taskDao()
        val before = dao.getByCmid(detail.cmid) ?: return
        dao.updateVerification(
            cmid = detail.cmid,
            status = detail.status,
            submissionInfo = detail.submittedFiles.joinToString(", ") { it.name }.ifBlank { null },
            // Melihat tugas kelas lain tidak menjadikannya tugas sendiri.
            isWrongClass = before.isWrongClass && detail.status == TaskStatus.PENDING,
            verified = true,
            verifiedAt = System.currentTimeMillis(),
        )
        if (detail.status == before.status) return
        if (detail.status == TaskStatus.SUBMITTED) {
            container.deadlineScheduler.cancelForTask(detail.cmid)
        } else {
            container.taskSyncRunner.rescheduleReminders(skipMissed = { it.cmid == detail.cmid })
        }
    }

    fun updateOnlineText(value: String) {
        val cmid = _state.value.cmid ?: return
        if (_state.value.isSubmitting) return
        updateFor(cmid) { copy(onlineTextPlain = value, feedbackBanner = null, isError = false) }
        val base = _state.value.initialEditableText
        unsavedTextJob?.cancel()
        unsavedTextJob = viewModelScope.launch {
            delay(UNSAVED_TEXT_DELAY_MS)
            pageCache.put(PageCache.unsavedText(cmid), UnsavedText(value, base))
        }
    }

    private suspend fun forgetUnsavedText(cmid: String) {
        unsavedTextJob?.cancelAndJoin()
        pageCache.remove(PageCache.unsavedText(cmid))
    }

    /** Pengguna memilih meninggalkan isian yang belum disimpan. */
    fun discardChanges() {
        val current = _state.value
        val cmid = current.cmid ?: return
        current.pendingFiles.forEach { it.source.discard() }
        updateFor(cmid) {
            copy(onlineTextPlain = initialEditableText, pendingFiles = emptyList(), removedFileNames = emptySet(), feedbackBanner = null, isError = false)
        }
        viewModelScope.launch { forgetUnsavedText(cmid) }
    }

    fun addFilesFromUris(context: Context, uris: List<Uri>) {
        val current = _state.value
        val detail = current.detail ?: return
        val cmid = detail.cmid
        val maxBytes = detail.editConfig.maxBytes
        val resolver = context.applicationContext.contentResolver
        val uploadDir = File(context.applicationContext.cacheDir, FileSource.DIR)

        if (current.isReadingFiles || current.isSubmitting) return
        updateFor(cmid) { copy(isReadingFiles = true, feedbackBanner = null, isError = false) }
        viewModelScope.launch {
            val picked = mutableListOf<PendingFile>()
            val errors = mutableListOf<String>()
            withContext(Dispatchers.IO) {
                for (uri in uris) {
                    val (resolvedName, reportedSize) = runCatching { resolveFileMeta(resolver, uri) }.getOrDefault(null to null)
                    val name = resolvedName?.ifBlank { null } ?: "berkas_${System.currentTimeMillis()}"
                    val sizeError = SubmissionValidator.validateSizeBeforeRead(name, reportedSize, maxBytes)
                    if (sizeError != null) {
                        errors += sizeError
                        continue
                    }
                    when (val copy = copyToCache(resolver, uri, uploadDir, maxBytes)) {
                        is CopyResult.Done -> picked += PendingFile(name, resolver.getType(uri) ?: "application/octet-stream", FileSource(copy.file))
                        CopyResult.TooLarge ->
                            errors += "Ukuran \"$name\" melebihi batas Moodle (${formatSizeLimit(maxBytes)})."
                        CopyResult.Unreadable -> errors += "\"$name\" tidak bisa dibaca. Unduh dulu ke HP bila berkasnya ada di cloud, lalu pilih lagi."
                    }
                }
            }
            if (_state.value.cmid != cmid) {
                picked.forEach { it.source.discard() }
                return@launch
            }
            updateFor(cmid) {
                val files = picked.fold(pendingFiles) { acc, file ->
                    acc + file.copy(name = SubmissionValidator.resolvePendingName(file.name, acc))
                }
                val replaced = files.drop(pendingFiles.size).filter { SubmissionValidator.replacesExisting(it.name, detail.editConfig.existingFiles) }
                copy(
                    isReadingFiles = false,
                    pendingFiles = files,
                    feedbackBanner = when {
                        errors.isNotEmpty() -> errors.joinToString("\n")
                        replaced.isNotEmpty() -> "\"${replaced.last().name}\" akan menggantikan berkas lama dengan nama yang sama."
                        else -> null
                    },
                    isError = errors.isNotEmpty(),
                )
            }
        }
    }

    /** Berkas yang belum selesai dibaca tidak boleh tertinggal dari pengumpulan. */
    private fun blockedByFileReading(current: AssignmentUiState): Boolean {
        if (!current.isReadingFiles) return false
        _state.update { it.copy(feedbackBanner = "Berkas pilihanmu masih dibaca. Tunggu sebentar lalu coba lagi.", isError = true) }
        return true
    }

    fun removePendingFile(name: String) {
        _state.value.pendingFiles.filter { it.name == name }.forEach { it.source.discard() }
        _state.update { state -> state.copy(pendingFiles = state.pendingFiles.filterNot { it.name == name }) }
    }

    fun toggleRemoveExistingFile(name: String) {
        _state.update {
            it.copy(removedFileNames = if (name in it.removedFileNames) it.removedFileNames - name else it.removedFileNames + name)
        }
    }

    /**
     * @param confirmedGroupOverwrite pengguna sudah setuju menimpa draft/final kelompok yang dibuat
     *   anggota lain (team submission bersifat satu untuk seluruh kelompok).
     * @param thenConfirmFinal lanjutkan ke dialog kirim final, hanya bila penyimpanannya berhasil.
     */
    fun saveDraft(confirmedGroupOverwrite: Boolean = false, thenConfirmFinal: Boolean = false) {
        val current = _state.value
        val detail = current.detail ?: return
        val cmid = detail.cmid
        if (current.isSubmitting || current.form != SubmissionFormState.READY) return
        if (blockedByFileReading(current)) return

        val validationError = SubmissionValidator.validate(
            config = detail.editConfig,
            onlineTextPlain = current.onlineTextPlain,
            newFiles = current.pendingFiles,
            removedFileNames = current.removedFileNames,
        )
        if (validationError != null) {
            updateFor(cmid) { copy(feedbackBanner = validationError, isError = true, finalAfterSave = false) }
            return
        }
        if (detail.hasExistingTeamSubmission && !confirmedGroupOverwrite) {
            updateFor(cmid) { copy(groupOverwriteDialogVisible = true, finalAfterSave = thenConfirmFinal) }
            return
        }

        val onlineTextHtml = when {
            !detail.editConfig.allowOnlineText -> null
            // Tidak diubah → kirim HTML asli Moodle apa adanya (tanpa kehilangan format web/PC).
            MoodleRichText.isUnchanged(detail.editConfig.existingOnlineTextHtml, current.onlineTextPlain) -> null
            else -> MoodleRichText.editableToHtml(current.onlineTextPlain)
        }

        runSubmission(
            cmid = cmid,
            fallbackError = "Gagal menyimpan pengumpulan tugas.",
            start = {
                copy(
                    groupOverwriteDialogVisible = false,
                    finalAfterSave = false,
                    uploadProgress = current.pendingFiles.associate { it.name to 0f },
                )
            },
            onFailed = { copy(pendingFiles = pendingFiles.ifEmpty { current.pendingFiles }) },
            onAccepted = {
                current.pendingFiles.forEach { it.source.discard() }
                forgetUnsavedText(cmid)
            },
        ) {
            val updated = container.moodleSubmitScraper.saveSubmission(
                cmid = cmid,
                onlineTextHtml = onlineTextHtml,
                filesToUpload = current.pendingFiles.map(PendingFile::toUpload),
                removeFileNames = current.removedFileNames.toList(),
                onProgress = { p ->
                    // Nama bisa berubah oleh planner (penggantian berkas lama) → cocokkan berdasarkan index.
                    val key = current.pendingFiles.getOrNull(p.fileIndex)?.name ?: p.fileName
                    updateFor(cmid) { copy(uploadProgress = uploadProgress + (key to p.fraction)) }
                },
            )
            val editable = MoodleRichText.htmlToEditable(updated.editConfig.existingOnlineTextHtml)
            val pendingTeam = updated.teamMembersPendingSubmit
            updateFor(cmid) {
                copy(
                    detail = updated,
                    onlineTextPlain = editable.ifBlank { current.onlineTextPlain },
                    initialEditableText = editable.ifBlank { current.onlineTextPlain },
                    richTextLossWarning = MoodleRichText.hasLossyContent(updated.editConfig.existingOnlineTextHtml),
                    pendingFiles = pendingFiles - current.pendingFiles.toSet(),
                    removedFileNames = emptySet(),
                    confirmFinalDialogVisible = thenConfirmFinal && updated.needsFinalConfirm,
                    feedbackBanner = when {
                        thenConfirmFinal && updated.needsFinalConfirm -> "Perubahan tersimpan sebagai draft."
                        updated.needsFinalConfirm -> "Draft tersimpan. Tekan \"Kirim Final\" agar dinilai dosen."
                        pendingTeam.isNotEmpty() -> "Tersimpan. Menunggu anggota kelompok: ${pendingTeam.joinToString(", ")}."
                        else -> "Pengumpulan tersimpan dan terverifikasi di Moodle."
                    },
                )
            }
            updated
        }
    }

    /**
     * Jalankan [send] untuk [cmid]. Tetap berjalan bila pengguna membuka tugas lain; hasilnya masuk ke
     * cache dan daftar tugas, tetapi hanya ditampilkan bila tugas ini masih terbuka.
     *
     * @param send mengembalikan detail terbaru, atau null bila belum ada yang berubah di Moodle.
     * @param onAccepted dijalankan setelah Moodle menerima perubahan.
     */
    private fun runSubmission(
        cmid: String,
        fallbackError: String,
        start: AssignmentUiState.() -> AssignmentUiState,
        onFailed: AssignmentUiState.() -> AssignmentUiState = { this },
        onAccepted: suspend () -> Unit = {},
        send: suspend () -> AssignmentDetail?,
    ) {
        if (cmid in submitting.value) return
        submitting.update { it + cmid }
        loadJob?.cancel()
        updateFor(cmid) { start().copy(isLoading = false, isSubmitting = true, feedbackBanner = null, isError = false) }
        viewModelScope.launch {
            try {
                val updated = send() ?: return@launch
                onAccepted()
                if (_state.value.cmid == cmid) loader.markFresh()
                persist(updated)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val accepted = (e as? MoodleUploadException)?.code == MoodleSubmitScraper.SAVED_UNVERIFIED
                if (accepted) onAccepted()
                updateFor(cmid) {
                    val base = if (accepted) {
                        copy(initialEditableText = onlineTextPlain, pendingFiles = emptyList(), removedFileNames = emptySet())
                    } else {
                        onFailed()
                    }
                    base.copy(feedbackBanner = UserErrors.message(e, fallbackError), isError = true)
                }
            } finally {
                submitting.update { it - cmid }
                updateFor(cmid) { copy(isSubmitting = false, uploadProgress = emptyMap()) }
            }
        }
    }

    fun dismissGroupOverwriteDialog() {
        _state.update { it.copy(groupOverwriteDialogVisible = false, finalAfterSave = false) }
    }

    /**
     * Tombol "Kirim Final". Yang dikirim final adalah draft yang ada di Moodle, jadi perubahan di layar
     * disimpan dulu; dialog konfirmasi baru muncul setelah itu berhasil.
     */
    fun requestConfirmFinal() {
        val current = _state.value
        if (current.isSubmitting || blockedByFileReading(current)) return
        if (current.hasUnsavedChanges) {
            saveDraft(thenConfirmFinal = true)
        } else {
            _state.update { it.copy(confirmFinalDialogVisible = true) }
        }
    }

    fun dismissConfirmDialogs() {
        _state.update { it.copy(confirmFinalDialogVisible = false, statementDialogText = null) }
    }

    fun submitFinal(acceptStatement: Boolean) {
        val current = _state.value
        val cmid = current.detail?.cmid ?: return
        if (current.isSubmitting || blockedByFileReading(current)) return
        if (current.hasUnsavedChanges) {
            dismissConfirmDialogs()
            _state.update { it.copy(feedbackBanner = "Ada perubahan yang belum tersimpan. Simpan dulu sebelum mengirim final.", isError = true) }
            return
        }
        runSubmission(
            cmid = cmid,
            fallbackError = "Konfirmasi final gagal.",
            start = { copy(confirmFinalDialogVisible = false, statementDialogText = null) },
        ) {
            when (val result = container.moodleSubmitScraper.submitFinal(cmid, acceptStatement)) {
                is SubmitFinalResult.StatementRequired -> {
                    updateFor(cmid) { copy(statementDialogText = result.statementText) }
                    null
                }
                is SubmitFinalResult.Success -> {
                    val pendingTeam = result.detail.teamMembersPendingSubmit
                    updateFor(cmid) {
                        copy(
                            detail = result.detail,
                            feedbackBanner = if (pendingTeam.isNotEmpty()) {
                                "Konfirmasi kamu terkirim. Menunggu anggota kelompok: ${pendingTeam.joinToString(", ")}."
                            } else {
                                "Tugas berhasil dikirim final!"
                            },
                        )
                    }
                    result.detail
                }
            }
        }
    }

    val files = FileOpener(
        scope = viewModelScope,
        // Koordinator baru dibuat saat pertama dipakai, bukan di konstruktor.
        download = { dir, url, title, onProgress -> container.sessionCoordinator.downloadMaterial(dir, url, title, onProgress) },
        onReady = { target -> _state.update { it.copy(viewerTarget = target) } },
        onError = ::showError,
    )

    fun consumeViewerTarget() {
        _state.update { it.copy(viewerTarget = null) }
    }

    fun showError(msg: String) {
        _state.update { it.copy(feedbackBanner = msg, isError = true) }
    }

    fun ssoUrlFor(moodleUrl: String): String = container.spadaScraper.resolveGatewaySsoUrl(moodleUrl)

    private companion object {
        const val UNSAVED_TEXT_DELAY_MS = 400L
    }
}

private sealed interface CopyResult {
    data class Done(val file: File) : CopyResult
    data object TooLarge : CopyResult
    data object Unreadable : CopyResult
}

/** Salin isi [uri] ke cache tanpa memuatnya utuh ke memori. */
private fun copyToCache(resolver: ContentResolver, uri: Uri, dir: File, maxBytes: Long): CopyResult {
    dir.mkdirs()
    val target = File(dir, UUID.randomUUID().toString())
    var tooLarge = false
    val copied = runCatching {
        val input = resolver.openInputStream(uri) ?: return CopyResult.Unreadable
        input.use { source ->
            target.outputStream().use { sink ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val n = source.read(buffer)
                    if (n < 0) break
                    total += n
                    if (maxBytes in 1..<total) {
                        tooLarge = true
                        return@runCatching false
                    }
                    sink.write(buffer, 0, n)
                }
            }
        }
        true
    }.getOrDefault(false)
    if (copied) return CopyResult.Done(target)
    target.delete()
    return if (tooLarge) CopyResult.TooLarge else CopyResult.Unreadable
}

private fun resolveFileMeta(resolver: ContentResolver, uri: Uri): Pair<String?, Long?> {
    var name: String? = null
    var size: Long? = null
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val nIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (nIdx >= 0) name = cursor.getString(nIdx)
            if (sIdx >= 0 && !cursor.isNull(sIdx)) size = cursor.getLong(sIdx)
        }
    }
    return (name ?: uri.lastPathSegment?.substringAfterLast('/')) to size
}
