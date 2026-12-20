package id.polinema.lms.core.scraper

import id.polinema.lms.core.model.TaskStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MoodleAssignStatusScraperTest {

    @Test
    fun distinguishesDraftFromSubmittedAndDetectsWrongClass() {
        val draftHtml = """
            <table class="submissionstatustable">
              <tr><th>Submission status</th><td class="submissionstatusdraft">Draft (not submitted)</td></tr>
            </table>
            <div id="module-55">You belong to TI-2A</div>
        """.trimIndent()
        val draftResult = MoodleAssignStatusScraper.parseStatus(
            html = draftHtml,
            finalUrl = "https://lmsslc.polinema.ac.id/mod/assign/view.php?id=55",
            userClass = "TI 2G",
            cmid = "55",
        )
        assertEquals(TaskStatus.DRAFT, draftResult.status)
        assertTrue(draftResult.isWrongClass)

        val submittedHtml = """
            <table class="submissionstatustable">
              <tr><th>Status pengajuan</th><td class="submissionstatussubmitted">Sudah dikumpulkan untuk dinilai</td></tr>
            </table>
        """.trimIndent()
        val subResult = MoodleAssignStatusScraper.parseStatus(
            html = submittedHtml,
            finalUrl = "https://lmsslc.polinema.ac.id/mod/assign/view.php?id=56",
            userClass = "TI 2G",
            cmid = "56",
        )
        assertEquals(TaskStatus.SUBMITTED, subResult.status)
        assertFalse(subResult.isWrongClass)
    }

    @Test
    fun ignoresInstructorAttachmentsInsideIntroWhenCheckingStatus() {
        val htmlWithIntroFile = """
            <div id="intro">
              <div class="fileuploadsubmission"><a href="https://lmsslc.polinema.ac.id/pluginfile.php/1/intro.pdf">Jobsheet12.pdf</a></div>
            </div>
            <table class="submissionstatustable">
              <tr><th>Submission status</th><td class="submissionstatus">No attempt</td></tr>
            </table>
        """.trimIndent()
        val result = MoodleAssignStatusScraper.parseStatus(
            html = htmlWithIntroFile,
            finalUrl = "https://lmsslc.polinema.ac.id/mod/assign/view.php?id=57",
            userClass = "TI 2G",
            cmid = "57",
        )
        assertEquals(TaskStatus.PENDING, result.status)
    }
}
