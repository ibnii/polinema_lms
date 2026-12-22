package id.polinema.lms.core.scraper

import id.polinema.lms.core.model.UserProfile
import id.polinema.lms.core.network.CampusCookieJar
import id.polinema.lms.core.network.PolinemaHttpClient
import id.polinema.lms.core.network.SessionCoordinator
import id.polinema.lms.core.security.InMemorySessionStore
import id.polinema.lms.core.security.SessionCredentials
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Tombol "Tambahkan pengumpulan" Moodle berupa form GET, bukan link. */
class EditSubmissionEntryTest {

    private lateinit var server: MockWebServer

    private val viewHtmlWithFormButton = """
        <html><body>
        <table class="submissionstatustable">
          <tr><th>Status pengajuan</th><td class="submissionstatus">Belum ada pengumpulan</td></tr>
        </table>
        <form action="https://lmsslc.polinema.ac.id/mod/assign/view.php" method="get">
          <input type="hidden" name="id" value="77" />
          <input type="hidden" name="action" value="editsubmission" />
          <button type="submit">Tambahkan pengumpulan</button>
        </form>
        </body></html>
    """.trimIndent()

    private val editHtml = """
        <html><body>
        <form class="mform" method="post">
          <input type="hidden" name="action" value="savesubmission" />
          <input type="hidden" name="sesskey" value="abc123" />
          <input type="hidden" name="files_filemanager" value="9988" />
          <textarea name="onlinetext_editor[text]"></textarea>
        </form>
        </body></html>
    """.trimIndent()

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun detectsBothLinkAndFormButton() {
        assertTrue(MoodleAssignScraper.hasEditSubmissionEntry(viewHtmlWithFormButton))
        assertTrue(MoodleAssignScraper.hasEditSubmissionEntry("""<a href="view.php?id=1&action=editsubmission">Edit</a>"""))
        assertFalse(MoodleAssignScraper.hasEditSubmissionEntry("""<input type="hidden" name="action" value="submit" />"""))
    }

    @Test
    fun fetchesEditFormWhenEntryIsFormButton() = runTest {
        server.enqueue(MockResponse().setBody(viewHtmlWithFormButton))
        server.enqueue(MockResponse().setBody(editHtml))

        val store = InMemorySessionStore().apply {
            save(SessionCredentials(UserProfile("1", "a@b.c", "A", "TI", "TI 2G"), "S=1", "M=2", 1L))
        }
        val jar = CampusCookieJar(allowedHosts = setOf("127.0.0.1", "localhost"))
        val client = PolinemaHttpClient(jar)
        val base = server.url("/").toString().trimEnd('/')
        val coord = SessionCoordinator(store, client, jar, null, SpadaScraper(client, "$base/spada/", "$base/"))

        val detail = MoodleAssignScraper(coord, moodleBaseUrl = "$base/").fetchAssignmentDetail("77")

        assertEquals(2, server.requestCount)
        server.takeRequest()
        assertTrue(server.takeRequest().path.orEmpty().contains("action=editsubmission"))
        assertTrue(detail.editConfig.canEdit)
        assertTrue(detail.editConfig.allowFileUpload)
        assertTrue(detail.editConfig.allowOnlineText)
    }

    /** Poin 35 */
    @Test
    fun readsCutoffAndOpeningDates() {
        val html = """<body id="page-mod-assign-view"><div class="activity-dates"><div><strong>Opened:</strong> Monday, 14 December 2026, 8:00 AM</div></div>
            <table class="submissionstatustable"><tr><th>Due date</th><td>Friday, 25 December 2026, 11:59 PM</td></tr>
            <tr><th>Cut-off date</th><td>Sunday, 27 December 2026, 11:59 PM</td></tr></table></body>"""
        val detail = MoodleAssignScraper.parseAssignmentDetail(html, "7")
        fun wib(ms: Long?) = ms?.let { id.polinema.lms.core.domain.DateUtils.formatIsoWib(it).take(16) }
        org.junit.Assert.assertEquals("2026-12-14T08:00", wib(detail.opensEpochMs))
        org.junit.Assert.assertEquals("2026-12-25T23:59", wib(detail.dueEpochMs))
        org.junit.Assert.assertEquals("2026-12-27T23:59", wib(detail.cutoffEpochMs))
    }
}
