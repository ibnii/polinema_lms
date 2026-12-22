package id.polinema.lms.feature.assignment

import id.polinema.lms.core.database.PageCache
import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.model.AssignmentDetail
import id.polinema.lms.core.model.AssignmentEditConfig
import id.polinema.lms.core.model.TaskStatus
import id.polinema.lms.core.network.UserErrors
import id.polinema.lms.core.scraper.AssignmentPage
import id.polinema.lms.core.scraper.MoodleRichText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/**
 * Memuat detail tugas bertahap: cache (atau data daftar tugas) → halaman tugas → form pengumpulan.
 *
 * Form hanya tampil dari data yang baru diambil ([SubmissionFormState.READY]), tidak pernah dari
 * cache, supaya draft lama tidak menimpa versi terbaru di Moodle. Isian yang belum disimpan
 * dipertahankan saat tugas yang sama dimuat ulang.
 */
class AssignmentLoader(
    private val state: MutableStateFlow<AssignmentUiState>,
    private val readCached: suspend (cmid: String) -> AssignmentDetail?,
    private val fetchPage: suspend (cmid: String) -> AssignmentPage,
    private val fetchForm: suspend (AssignmentPage) -> AssignmentDetail,
    private val onLoaded: suspend (AssignmentDetail) -> Unit,
    private val readUnsavedText: suspend (cmid: String) -> UnsavedText? = { null },
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private var loadedAtMs = 0L

    /** false bila [cmid] sudah tampil dan masih baru, atau sedang dikirim. */
    fun needsLoad(cmid: String): Boolean {
        val current = state.value
        if (current.cmid != cmid) return true
        if (current.isSubmitting) return false
        return current.form != SubmissionFormState.READY || nowMs() - loadedAtMs > PageCache.FRESH_MS
    }

    fun markFresh() {
        loadedAtMs = nowMs()
    }

    suspend fun load(cmid: String) {
        val isReload = state.value.cmid == cmid && state.value.detail != null
        if (isReload) {
            state.update {
                it.copy(
                    isLoading = true,
                    // Pesan gagal dari percobaan sebelumnya tidak berlaku lagi.
                    feedbackBanner = if (it.isError) null else it.feedbackBanner,
                    isError = false,
                    form = if (it.form == SubmissionFormState.READY) it.form else SubmissionFormState.LOADING,
                )
            }
        } else {
            state.value = AssignmentUiState(cmid = cmid, isLoading = true)
            readCached(cmid)?.let { cached -> state.update { it.copy(detail = cached) } }
        }

        var pageLoaded = false
        try {
            val page = fetchPage(cmid)
            pageLoaded = true
            val detail = if (page.hasForm) {
                // Form yang sudah tampil tidak diganti versi sementara tanpa form.
                if (state.value.form != SubmissionFormState.READY) state.update { it.copy(detail = page.detail) }
                onLoaded(page.detail)
                fetchForm(page)
            } else {
                page.detail
            }
            val html = detail.editConfig.existingOnlineTextHtml
            val (editable, lossy) = withContext(Dispatchers.Default) {
                MoodleRichText.htmlToEditable(html) to MoodleRichText.hasLossyContent(html)
            }
            val unsaved = if (isReload || !detail.editConfig.allowOnlineText) null else readUnsavedText(cmid)
            state.update { it.withLoaded(detail, editable, lossy).withUnsavedText(unsaved) }
            markFresh()
            onLoaded(detail)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val reason = UserErrors.message(e, "Gagal memuat detail tugas.")
            state.update {
                it.copy(
                    isLoading = false,
                    form = if (it.form == SubmissionFormState.READY) it.form else SubmissionFormState.UNAVAILABLE,
                    feedbackBanner = when {
                        it.detail == null -> reason
                        pageLoaded -> "Form pengumpulan gagal dimuat ($reason)."
                        else -> "Menampilkan data tersimpan ($reason)."
                    },
                    isError = true,
                )
            }
        }
    }

    companion object {
        /** Tampilan sementara dari daftar tugas saat detailnya belum pernah dibuka. */
        fun previewOf(task: TaskEntity): AssignmentDetail = AssignmentDetail(
            cmid = task.cmid,
            courseId = task.courseId,
            courseTitle = task.courseTitle,
            title = task.title,
            instructionsHtml = "",
            attachments = emptyList(),
            status = task.status,
            submissionStatusLabel = when (task.status) {
                TaskStatus.SUBMITTED -> "Submitted for grading"
                TaskStatus.DRAFT -> "Draft"
                TaskStatus.PENDING -> "Belum dikumpulkan"
            },
            gradingStatusLabel = "Status nilai belum dimuat",
            dueDateRaw = task.deadlineRaw,
            dueEpochMs = task.deadlineEpochMs,
            timeRemaining = null,
            lastModified = null,
            submittedOnlineTextHtml = null,
            submittedFiles = emptyList(),
            gradeValue = null,
            feedbackHtml = null,
            comments = emptyList(),
            isGroupAssignment = false,
            needsFinalConfirm = false,
            submissionStatement = null,
            editConfig = AssignmentEditConfig(
                canEdit = false,
                allowOnlineText = false,
                allowFileUpload = false,
                maxBytes = 0L,
                maxFiles = 0,
                existingOnlineTextHtml = "",
                existingFiles = emptyList(),
            ),
            moodleUrl = task.url,
        )
    }
}
