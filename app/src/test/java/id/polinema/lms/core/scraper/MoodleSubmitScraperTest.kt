package id.polinema.lms.core.scraper

import id.polinema.lms.core.model.UserProfile
import id.polinema.lms.core.network.PersistentCookieJar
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

class MoodleSubmitScraperTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun rejectsOversizedFileBeforeDeletingAnyExistingDraftFiles() = runTest {
        val editHtml = """
            <html><body>
            <form class="mform" method="post">
              <input type="hidden" name="action" value="savesubmission" />
              <input type="hidden" name="sesskey" value="abc123" />
              <input type="hidden" name="files_filemanager" value="9988" />
            </form>
            <script>
              M.form_filemanager.init(Y, {"client_id":"cid1","maxbytes":100,"maxfiles":1,"context":{"id":42},"list":[{"filename":"old.pdf","url":"/old.pdf","size":10}]});
            </script>
            </body></html>
        """.trimIndent()
        server.enqueue(MockResponse().setBody(editHtml))

        val store = InMemorySessionStore().apply {
            save(SessionCredentials(UserProfile("1", "a@b.c", "A", "TI", "TI 2G"), "S=1", "M=2", 1L))
        }
        val jar = PersistentCookieJar(allowedHosts = setOf("127.0.0.1", "localhost"))
        val client = PolinemaHttpClient(jar)
        val base = server.url("/").toString().trimEnd('/')
        val coord = SessionCoordinator(store, client, jar, null, SpadaScraper(client, "$base/spada/", "$base/"))
        val submitter = MoodleSubmitScraper(coord, moodleBaseUrl = "$base/")

        var thrown: MoodleUploadException? = null
        try {
            submitter.saveSubmission(
                cmid = "77",
                onlineTextHtml = null,
                filesToUpload = listOf(UploadFileInput("big.pdf", "application/pdf", ByteArray(250))),
                removeFileNames = listOf("old.pdf"),
            )
        } catch (e: MoodleUploadException) {
            thrown = e
        }

        assertEquals("FILE_TOO_LARGE_MOODLE", thrown?.code)
        assertEquals(1, server.requestCount) // Only GET editsubmission ran; deleteDraft was never called
    }

    @Test
    fun returnsStatementRequiredWhenConfirmationHasCheckbox() = runTest {
        val confirmHtml = """
            <html><body>
            <form class="mform" method="post">
              <input type="hidden" name="sesskey" value="sk99" />
              <label><input type="checkbox" name="submissionstatement" value="1" /> Saya menyatakan karya asli.</label>
            </form>
            </body></html>
        """.trimIndent()
        server.enqueue(MockResponse().setBody(confirmHtml))

        val store = InMemorySessionStore().apply {
            save(SessionCredentials(UserProfile("1", "a@b.c", "A", "TI", "TI 2G"), "S=1", "M=2", 1L))
        }
        val jar = PersistentCookieJar(allowedHosts = setOf("127.0.0.1", "localhost"))
        val client = PolinemaHttpClient(jar)
        val base = server.url("/").toString().trimEnd('/')
        val coord = SessionCoordinator(store, client, jar, null, SpadaScraper(client, "$base/spada/", "$base/"))
        val submitter = MoodleSubmitScraper(coord, moodleBaseUrl = "$base/")

        val res = submitter.submitFinal(cmid = "77", acceptStatement = false)
        assertTrue(res is SubmitFinalResult.StatementRequired)
        assertTrue((res as SubmitFinalResult.StatementRequired).statementText.contains("karya asli"))
    }

    @Test
    fun preservesEditConfigAfterSavingDraft() = runTest {
        val editHtml = """
            <html><body>
            <form class="mform" method="post">
              <input type="hidden" name="action" value="savesubmission" />
              <input type="hidden" name="sesskey" value="abc123" />
              <input type="hidden" name="files_filemanager" value="9988" />
              <textarea name="onlinetext_editor[text]">Halo</textarea>
            </form>
            <script>
              M.form_filemanager.init(Y, {"client_id":"cid1","maxbytes":2097152,"maxfiles":2,"context":{"id":42},"list":[]});
            </script>
            </body></html>
        """.trimIndent()
        val viewAfterSave = """
            <html><body>
            <h2>Tugas 77</h2>
            <table class="submissionstatustable">
              <tr><th>Submission status</th><td class="submissionstatusdraft">Draft (not submitted)</td></tr>
            </table>
            <a href="/mod/assign/view.php?id=77&amp;action=editsubmission">Edit</a>
            </body></html>
        """.trimIndent()
        server.enqueue(MockResponse().setBody(editHtml)) // GET editsubmission
        server.enqueue(MockResponse().setBody("<html><body>ok</body></html>")) // POST savesubmission
        server.enqueue(MockResponse().setBody(viewAfterSave)) // GET view.php
        server.enqueue(MockResponse().setBody(editHtml)) // GET editsubmission re-fetch

        val store = InMemorySessionStore().apply {
            save(SessionCredentials(UserProfile("1", "a@b.c", "A", "TI", "TI 2G"), "S=1", "M=2", 1L))
        }
        val jar = PersistentCookieJar(allowedHosts = setOf("127.0.0.1", "localhost"))
        val client = PolinemaHttpClient(jar)
        val base = server.url("/").toString().trimEnd('/')
        val coord = SessionCoordinator(store, client, jar, null, SpadaScraper(client, "$base/spada/", "$base/"))
        val submitter = MoodleSubmitScraper(coord, moodleBaseUrl = "$base/")

        val updated = submitter.saveSubmission("77", "Halo dunia", emptyList(), emptyList())
        assertTrue(updated.editConfig.allowOnlineText)
        assertTrue(updated.editConfig.allowFileUpload)
        assertFalse(updated.editConfig.canEdit.not())
    }
}
