package id.polinema.lms.core.scraper

import id.polinema.lms.core.model.UserProfile
import id.polinema.lms.core.network.CampusCookieJar
import id.polinema.lms.core.network.PolinemaHttpClient
import id.polinema.lms.core.network.SessionCoordinator
import id.polinema.lms.core.security.InMemorySessionStore
import id.polinema.lms.core.security.SessionCredentials
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.URLDecoder
import java.util.concurrent.CopyOnWriteArrayList

class SubmissionEdgeCasesTest {

    // ------------------------------------------------------------ DraftFilePlanner

    private fun up(name: String, size: Int = 3) = UploadFileInput(name, "application/pdf", ByteArray(size))

    @Test
    fun sameNameAsExistingIsReplacementNotExtraFile() {
        val plan = DraftFilePlanner.plan(listOf("Laporan.pdf", "foto.jpg"), emptySet(), listOf(up("laporan.pdf")))
        assertEquals(listOf("Laporan.pdf"), plan.replacedNames)
        assertEquals("Laporan.pdf", plan.uploads.single().fileName)
        assertTrue(plan.deletes.isEmpty())
        assertEquals(2, plan.finalFileCount)
    }

    @Test
    fun duplicatePendingNamesFromContentResolverAreRenamed() {
        val plan = DraftFilePlanner.plan(emptyList(), emptySet(), listOf(up("IMG_0001.jpg"), up("img_0001.jpg"), up("IMG_0001.jpg")))
        assertEquals(listOf("IMG_0001.jpg", "img_0001 (1).jpg", "IMG_0001 (2).jpg"), plan.uploads.map { it.fileName })
        assertEquals(3, plan.finalFileCount)
    }

    @Test
    fun removedAndReplacedFileIsNotDeletedTwice() {
        val plan = DraftFilePlanner.plan(listOf("a.pdf", "b.pdf"), setOf("a.pdf", "b.pdf"), listOf(up("a.pdf")))
        assertEquals(listOf("b.pdf"), plan.deletes)
        assertEquals(1, plan.finalFileCount)
    }

    // ------------------------------------------------------------ MoodleRichText

    @Test
    fun convertsMoodleHtmlToEditableMarkupAndBack() {
        val html = """<p>Halo <strong>Pak</strong>, lihat <a href="https://github.com/x">repo</a>.</p>""" +
            """<ul><li>Satu</li><li><em>Dua</em></li></ul><ol><li>A</li><li>B</li></ol><h3>Judul</h3>"""
        val editable = MoodleRichText.htmlToEditable(html)
        assertEquals(
            "Halo **Pak**, lihat [repo](https://github.com/x).\n\n- Satu\n- *Dua*\n\n1. A\n2. B\n\n### Judul",
            editable,
        )
        val back = MoodleRichText.editableToHtml(editable)
        assertEquals(
            """<p>Halo <strong>Pak</strong>, lihat <a href="https://github.com/x">repo</a>.</p>""" +
                """<ul><li>Satu</li><li><em>Dua</em></li></ul><ol><li>A</li><li>B</li></ol><h3>Judul</h3>""",
            back,
        )
    }

    @Test
    fun escapesUserTextAndRejectsUnsafeLinks() {
        val html = MoodleRichText.editableToHtml("a < b & [klik](javascript:alert(1))\nbaris 2")
        assertTrue(html.contains("a &lt; b &amp;"))
        assertFalse(html.contains("<a "))
        assertTrue(html.contains("<br>"))
    }

    @Test
    fun detectsLossyContentAndUnchangedText() {
        val html = "<p>Lihat tabel</p><table><tr><td>1</td></tr></table>"
        assertTrue(MoodleRichText.hasLossyContent(html))
        assertTrue(MoodleRichText.isUnchanged(html, MoodleRichText.htmlToEditable(html) + "\n"))
        assertFalse(MoodleRichText.isUnchanged(html, "beda"))
        assertFalse(MoodleRichText.hasLossyContent("<p><strong>a</strong></p>"))
    }

    // ------------------------------------------------------------ Group submission

    @Test
    fun parsesTeamSubmissionAndPendingMembers() {
        val view = """
            <html><body><h2>Proyek Akhir</h2>
            <div class="submissionstatustable">
              <p>This is a team submission for Kelompok 3.</p>
              <table class="generaltable">
                <tr><th>Submission status</th><td class="submissionstatusdraft">Draft (not submitted)</td></tr>
                <tr><th>File submissions</th><td><a href="https://lmsslc.polinema.ac.id/pluginfile.php/1/a.pdf">a.pdf</a></td></tr>
              </table>
              <div>Users who need to submit: Budi Santoso, Ani Lestari</div>
            </div>
            </body></html>
        """.trimIndent()
        val detail = MoodleAssignScraper.parseAssignmentDetail(view, "55")
        assertTrue(detail.isGroupAssignment)
        assertEquals("Kelompok 3", detail.teamName)
        assertEquals(listOf("Budi Santoso", "Ani Lestari"), detail.teamMembersPendingSubmit)
        assertTrue(detail.hasExistingTeamSubmission)
    }

    // ------------------------------------------------------------ Submit flow

    private lateinit var server: MockWebServer
    private val requests = CopyOnWriteArrayList<RecordedRequest>()

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun editForm(sesskey: String, itemId: String, textareaHtml: String = "") = """
        <html><body>
        <form class="mform" method="post">
          <input type="hidden" name="action" value="savesubmission" />
          <input type="hidden" name="sesskey" value="$sesskey" />
          <input type="hidden" name="files_filemanager" value="$itemId" />
          <textarea name="onlinetext_editor[text]">${textareaHtml.replace("<", "&lt;").replace(">", "&gt;")}</textarea>
        </form>
        <script>M.form_filemanager.init(Y, {"client_id":"c1","maxbytes":1048576,"maxfiles":3,"context":{"id":42},"list":[]});</script>
        </body></html>
    """.trimIndent()

    private val viewAfterSave = """
        <html><body><h2>Tugas 77</h2>
        <table class="submissionstatustable"><tr><th>Submission status</th><td class="submissionstatusdraft">Draft</td></tr></table>
        </body></html>
    """.trimIndent()

    private fun submitter(): MoodleSubmitScraper {
        val store = InMemorySessionStore().apply {
            save(SessionCredentials(UserProfile("1", "a@b.c", "A", "TI", "TI 2G"), "S=1", "M=2", 1L))
        }
        val jar = CampusCookieJar(allowedHosts = setOf("127.0.0.1", "localhost", server.hostName))
        val client = PolinemaHttpClient(jar, retryInterceptor = null)
        val base = server.url("/").toString().trimEnd('/')
        val coord = SessionCoordinator(store, client, jar, null, SpadaScraper(client, "$base/spada/", "$base/"))
        return MoodleSubmitScraper(coord, moodleBaseUrl = "$base/")
    }

    private fun decodedBody(req: RecordedRequest) = URLDecoder.decode(req.body.readUtf8(), "UTF-8")

    @Test
    fun unchangedOnlineTextResendsRawMoodleHtmlLosslessly() = runBlocking {
        val rich = """<p style="color:red">Draft <span class="x">web</span></p><table><tr><td>1</td></tr></table>"""
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests += request
                val path = request.path.orEmpty()
                return when {
                    request.method == "GET" && path.contains("action=editsubmission") -> MockResponse().setBody(editForm("k1", "500", rich))
                    request.method == "POST" -> MockResponse().setBody("<html><body>ok</body></html>")
                    else -> MockResponse().setBody(viewAfterSave)
                }
            }
        }
        submitter().saveSubmission("77", onlineTextHtml = null, filesToUpload = emptyList(), removeFileNames = emptyList())
        val save = requests.first { it.method == "POST" }
        assertTrue(decodedBody(save).contains("onlinetext_editor[text]=$rich"))
    }

    @Test
    fun recoversWhenSesskeyExpiresMidUploadAndRestartsWithFreshDraftArea() = runBlocking {
        var editFetches = 0
        val progress = CopyOnWriteArrayList<UploadProgress>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests += request
                val path = request.path.orEmpty()
                return when {
                    path.contains("action=editsubmission") -> {
                        editFetches++
                        if (editFetches == 1) MockResponse().setBody(editForm("stale", "100")) else MockResponse().setBody(editForm("fresh", "200"))
                    }
                    path.contains("repository_ajax.php") -> {
                        val body = request.body.clone().readUtf8()
                        if (body.contains("stale")) {
                            MockResponse().setBody("""{"error":"Your session has most likely timed out. Please log in again.","errorcode":"invalidsesskey"}""")
                        } else {
                            MockResponse().setBody("""{"url":"x","file":"tugas.pdf"}""")
                        }
                    }
                    // Alur refresh SPADA → Moodle
                    path.startsWith("/spada/?lg=1") -> MockResponse().setBody("1")
                    path.startsWith("/spada/?gotourl") -> MockResponse().setBody("ok")
                    path == "/spada/" -> MockResponse().setBody("<script>var IDXPG='tok';</script>")
                    request.method == "POST" -> MockResponse().setBody("<html><body>ok</body></html>")
                    else -> MockResponse().setBody(viewAfterSave)
                }
            }
        }
        submitter().saveSubmission(
            cmid = "77",
            onlineTextHtml = "<p>x</p>",
            filesToUpload = listOf(up("tugas.pdf", size = 64 * 1024)),
            removeFileNames = emptyList(),
            onProgress = { progress += it },
        )
        val uploads = requests.filter { it.path.orEmpty().contains("repository_ajax.php") }
        assertEquals(2, uploads.size)
        assertTrue(requests.any { it.path.orEmpty().startsWith("/spada/?lg=1") })
        val save = requests.last { it.method == "POST" && it.path.orEmpty() == "/mod/assign/view.php" }
        val saveBody = decodedBody(save)
        assertTrue(saveBody.contains("sesskey=fresh"))
        assertTrue(saveBody.contains("files_filemanager=200"))
        assertTrue(progress.any { it.done && it.fileName == "tugas.pdf" })
        assertTrue(progress.any { !it.done && it.sentBytes in 1 until it.totalBytes })
    }

    @Test
    fun genericMoodlePageWithSesskeyIsNotTreatedAsSessionLoss() {
        assertFalse(MoodleSubmitScraper.isSessionLost("""<script>M.cfg = {"sesskey":"abc"}</script><input name="sesskey">""", null))
        assertTrue(MoodleSubmitScraper.isSessionLost("""{"errorcode":"invalidsesskey"}""", "x"))
    }

    // ------------------------------------------------------------ Kode program (poin 91)

    @Test
    fun operatorsAreNotMistakenForEmphasis() {
        assertEquals("<p>x ** 2 ** 3</p>", MoodleRichText.editableToHtml("x ** 2 ** 3"))
        assertEquals("<p>char **a, **b;</p>", MoodleRichText.editableToHtml("char **a, **b;"))
        assertEquals("<p>a**2 + b**2</p>", MoodleRichText.editableToHtml("a**2 + b**2"))
        assertEquals("<p>int *a, *b;</p>", MoodleRichText.editableToHtml("int *a, *b;"))
        assertEquals("<p>x<strong>y</strong>z <strong>t u</strong>, <em>m</em></p>", MoodleRichText.editableToHtml("x**y**z **t u**, *m*"))
    }

    @Test
    fun leadingSpacesSurviveSendingAndReopening() {
        val code = "  def f(x):\n      return x\n\tpass"
        val html = MoodleRichText.editableToHtml(code)
        assertEquals("<p>&nbsp;&nbsp;def f(x):<br>&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;return x<br>&nbsp;&nbsp;&nbsp;&nbsp;pass</p>", html)
        assertEquals("  def f(x):\n      return x\n    pass", MoodleRichText.htmlToEditable(html))
    }

    @Test
    fun fencedBlockBecomesPreAndRoundTrips() {
        val text = "Jawaban:\n\n```python\nif a < b:\n\n    print(\"**x**\")\n```\n\nSelesai"
        val html = MoodleRichText.editableToHtml(text)
        assertEquals("<p>Jawaban:</p><pre>if a &lt; b:\n\n    print(&quot;**x**&quot;)</pre><p>Selesai</p>", html)
        assertEquals("Jawaban:\n\n```\nif a < b:\n\n    print(\"**x**\")\n```\n\nSelesai", MoodleRichText.htmlToEditable(html))
        assertFalse(MoodleRichText.hasLossyContent(html))
    }

    // ------------------------------------------------------------ Baris baru (poin 21)

    @Test
    fun readableTextKeepsLineBreaks() {
        assertEquals("Halo\nbaris dua\nparagraf", MoodleUrlSecurity.htmlToReadableText("<p>Halo<br>baris\n  dua</p><p>paragraf</p>"))
    }

    // ------------------------------------------------------------ Error validasi (poin 31)

    @Test
    fun findsValidationErrorBehindAnEmptyPlaceholder() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.path.orEmpty().contains("action=editsubmission") -> MockResponse().setBody(editForm("k", "1"))
                request.method == "POST" -> MockResponse().setBody(
                    """<form><div class="form-control-feedback"></div><div class="form-control-feedback">Berkas wajib diisi</div></form>""",
                )
                else -> MockResponse().setBody(viewAfterSave)
            }
        }
        val thrown = runCatching {
            submitter().saveSubmission("77", onlineTextHtml = "<p>x</p>", filesToUpload = emptyList(), removeFileNames = emptyList())
        }.exceptionOrNull()
        assertEquals("Berkas wajib diisi", thrown?.message)
    }

    // ------------------------------------------------------------ Kirim final (poin 32)

    @Test
    fun finalSubmissionRecoversFromExpiredSesskey() = runBlocking {
        var confirms = 0
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests += request
                val path = request.path.orEmpty()
                return when {
                    path.contains("action=submit") -> {
                        val key = if (++confirms == 1) "stale" else "fresh"
                        MockResponse().setBody("""<form class="mform"><input type="hidden" name="sesskey" value="$key"></form>""")
                    }
                    path.startsWith("/spada/?") -> MockResponse().setBody("ok")
                    path == "/spada/" -> MockResponse().setBody("<script>var IDXPG='tok';</script>")
                    request.method == "POST" && request.body.clone().readUtf8().contains("stale") ->
                        MockResponse().setBody("""<div class="errorbox">Your session has most likely timed out.</div>""")
                    request.method == "POST" -> MockResponse().setBody("ok")
                    else -> MockResponse().setBody(viewAfterSave)
                }
            }
        }
        val result = submitter().submitFinal("77", acceptStatement = false)
        assertTrue(result is SubmitFinalResult.Success)
        assertEquals(2, confirms)
    }

    @Test
    fun savedButUnreadablePageIsNotReportedAsAFailedSave() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.path.orEmpty().contains("action=editsubmission") -> MockResponse().setBody(editForm("k", "1"))
                request.method == "POST" -> MockResponse().setBody("ok")
                else -> MockResponse().setResponseCode(404).setBody("hilang")
            }
        }
        val thrown = runCatching { submitter().saveSubmission("77", "<p>x</p>", emptyList(), emptyList()) }.exceptionOrNull()
        assertEquals(MoodleSubmitScraper.SAVED_UNVERIFIED, (thrown as MoodleUploadException).code)
        assertTrue(thrown.message!!.contains("sudah tersimpan"))
    }
}
