package id.polinema.lms.feature.assignment

import id.polinema.lms.core.database.PageCache
import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.model.AssignmentDetail
import id.polinema.lms.core.model.TaskStatus
import id.polinema.lms.core.scraper.AssignmentPage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class AssignmentLoaderTest {
    private val state = MutableStateFlow(AssignmentUiState())
    private var now = 1_000_000L
    private var fetches = 0
    private var serverText = "<p>dari server</p>"
    private var pageError: Exception? = null
    private var formError: Exception? = null
    private val seenAtPage = mutableListOf<AssignmentUiState>()
    private val seenAtForm = mutableListOf<AssignmentUiState>()

    private val loader = AssignmentLoader(
        state = state,
        readCached = { detail(it, "Judul cache", "<p>draft lama</p>") },
        fetchPage = { cmid ->
            fetches++
            seenAtPage += state.value
            pageError?.let { throw it }
            AssignmentPage(detail(cmid, "Judul baru", ""), hasForm = true)
        },
        fetchForm = { page ->
            seenAtForm += state.value
            formError?.let { throw it }
            detail(page.detail.cmid, "Judul baru", serverText)
        },
        onLoaded = {},
        nowMs = { now },
    )

    @Test
    fun showsCacheThenPageThenFormWithoutExposingStaleDraft() = runTest {
        loader.load("7")

        assertEquals("Judul cache", seenAtPage.single().detail?.title)
        assertEquals(SubmissionFormState.LOADING, seenAtPage.single().form)
        assertEquals("", seenAtPage.single().onlineTextPlain)
        assertEquals("Judul baru", seenAtForm.single().detail?.title)
        assertEquals(SubmissionFormState.LOADING, seenAtForm.single().form)
        assertEquals(SubmissionFormState.READY, state.value.form)
        assertEquals("dari server", state.value.onlineTextPlain)
        assertFalse(state.value.isLoading)
    }

    @Test
    fun returningToSameAssignmentDoesNotReloadWhileFresh() = runTest {
        loader.load("7")
        assertFalse(loader.needsLoad("7"))
        assertTrue(loader.needsLoad("8"))
        now += PageCache.FRESH_MS + 1
        assertTrue(loader.needsLoad("7"))
        state.value = state.value.copy(isSubmitting = true)
        assertFalse(loader.needsLoad("7"))
    }

    @Test
    fun reloadKeepsUnsavedAnswerAndFiles() = runTest {
        loader.load("7")
        val file = PendingFile("a.pdf", "application/pdf", ByteArray(1))
        state.value = state.value.copy(onlineTextPlain = "jawaban saya", pendingFiles = listOf(file), removedFileNames = setOf("b.pdf"))
        serverText = "<p>diubah di web</p>"
        loader.load("7")

        assertEquals("jawaban saya", state.value.onlineTextPlain)
        assertEquals("diubah di web", state.value.initialEditableText)
        assertEquals(listOf(file), state.value.pendingFiles)
        assertEquals(setOf("b.pdf"), state.value.removedFileNames)
        assertEquals(SubmissionFormState.READY, seenAtPage.last().form)
    }

    @Test
    fun openingAnotherAssignmentStartsClean() = runTest {
        loader.load("7")
        state.value = state.value.copy(onlineTextPlain = "jawaban saya")
        loader.load("8")
        assertEquals("8", state.value.cmid)
        assertEquals("dari server", state.value.onlineTextPlain)
    }

    @Test
    fun offlineKeepsCachedDetailButBlocksForm() = runTest {
        pageError = IOException("timeout")
        loader.load("7")
        assertEquals("Judul cache", state.value.detail?.title)
        assertEquals(SubmissionFormState.UNAVAILABLE, state.value.form)
        assertTrue(state.value.feedbackBanner!!.contains("data tersimpan"))
        assertTrue(loader.needsLoad("7"))

        pageError = null
        loader.load("7")
        assertEquals(SubmissionFormState.READY, state.value.form)
        assertEquals(null, state.value.feedbackBanner)
    }

    @Test
    fun formFailureKeepsFreshPage() = runTest {
        formError = IOException("timeout")
        loader.load("7")
        assertEquals("Judul baru", state.value.detail?.title)
        assertEquals(SubmissionFormState.UNAVAILABLE, state.value.form)
        assertTrue(state.value.feedbackBanner!!.startsWith("Form pengumpulan gagal dimuat"))
    }

    private fun detail(cmid: String, title: String, onlineText: String): AssignmentDetail {
        val base = AssignmentLoader.previewOf(
            TaskEntity(
                cmid = cmid, courseId = "1", courseTitle = "MK", meetingTitle = "P1", title = title,
                deadlineRaw = "", deadlineEpochMs = null, status = TaskStatus.PENDING, submissionInfo = null,
                url = "", isWrongClass = false, verified = false, firstSeenAt = 0, lastSyncedAt = 0,
            ),
        )
        return base.copy(editConfig = base.editConfig.copy(allowOnlineText = true, existingOnlineTextHtml = onlineText))
    }
}
