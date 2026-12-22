package id.polinema.lms.feature.assignment

import android.app.Application
import android.net.Uri
import id.polinema.lms.FakeCampus
import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.model.TaskStatus
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AssignmentSubmissionFlowTest {

    private lateinit var campus: FakeCampus
    private val savedText = mutableMapOf("7" to "draft lama", "8" to "")
    private val finals = mutableSetOf<String>()
    private var saveError = false
    private var saveDelayMs = 0L

    private fun isFinalPost(request: String) = request.startsWith("POST") && "action=submitforgrading" in request
    private fun isSavePost(request: String) = request.startsWith("POST") && "action=savesubmission" in request

    @Before
    fun setUp() {
        campus = FakeCampus()
        campus.respond = { method, path, body ->
            val id = Regex("""[?&]id=(\d+)""").find("$path&$body")?.groupValues?.get(1).orEmpty()
            when {
                method == "POST" && "action=savesubmission" in body -> {
                    if (saveError) {
                        MockResponse().setBody("""<div class="alert-danger">Batas waktu sudah lewat</div>""")
                    } else {
                        savedText[id] = Regex("""onlinetext_editor\[text]=<p>(.*?)</p>""").find(body)?.groupValues?.get(1) ?: savedText[id].orEmpty()
                        MockResponse().setBody("<html>ok</html>").setBodyDelay(saveDelayMs, TimeUnit.MILLISECONDS)
                    }
                }
                method == "POST" && "action=submitforgrading" in body -> {
                    finals += id
                    MockResponse().setBody("<html>ok</html>")
                }
                "action=editsubmission" in path -> MockResponse().setBody(
                    """<form class="mform"><input type="hidden" name="action" value="savesubmission"><input type="hidden" name="sesskey" value="k">
                       <input type="hidden" name="files_filemanager" value="5"><textarea name="onlinetext_editor[text]">&lt;p&gt;${savedText[id]}&lt;/p&gt;</textarea></form>
                       <script>M.form_filemanager.init(Y, {"client_id":"c","maxbytes":1000,"maxfiles":3,"context":{"id":1},"list":[]});</script>""",
                )
                "action=submit" in path -> MockResponse().setBody("""<form class="mform"><input type="hidden" name="sesskey" value="k"></form>""")
                "mod/assign/view.php" in path -> {
                    val state = if (id in finals) "submissionstatussubmitted" else "submissionstatusdraft"
                    val buttons = if (id in finals) "" else """<a href="?id=$id&action=editsubmission">Edit</a><input name="action" value="submit">"""
                    MockResponse().setBody("""<body id="page-mod-assign-view"><h2>Tugas $id</h2><table class="submissionstatustable"><tr><th>Submission status</th><td class="$state">x</td></tr></table>$buttons</body>""")
                }
                else -> MockResponse().setResponseCode(404)
            }
        }
        runBlocking { campus.container.database.taskDao().insertAll(listOf(task("7"), task("8"))) }
    }

    @After
    fun tearDown() = campus.close()

    private fun task(cmid: String, wrongClass: Boolean = false) = TaskEntity(
        cmid, "1", "MK", "P", "Tugas $cmid", "-", System.currentTimeMillis() + 90_000_000L, TaskStatus.PENDING, null, "u", wrongClass, true, 1L, 1L,
    )

    private fun opened(cmid: String, vm: AssignmentViewModel = AssignmentViewModel(campus.container)): AssignmentViewModel {
        vm.load(cmid)
        campus.await("form tugas $cmid siap") { vm.state.value.cmid == cmid && vm.state.value.form == SubmissionFormState.READY && !vm.state.value.isLoading }
        return vm
    }

    private fun statusOf(cmid: String) = runBlocking { campus.container.database.taskDao().getByCmid(cmid)!!.status }

    // --- poin 1

    @Test
    fun sendFinalSavesTheEditedAnswerFirst() {
        val vm = opened("7")
        vm.updateOnlineText("jawaban baru")
        vm.requestConfirmFinal()
        assertFalse(vm.state.value.confirmFinalDialogVisible)
        campus.await("dialog konfirmasi") { vm.state.value.confirmFinalDialogVisible && !vm.state.value.isSubmitting }
        assertEquals("jawaban baru", savedText["7"])
        assertTrue(campus.requests.none(::isFinalPost))

        vm.submitFinal(acceptStatement = false)
        campus.await("terkirim final") { vm.state.value.detail?.status == TaskStatus.SUBMITTED && !vm.state.value.isSubmitting }
        assertTrue(campus.requests.indexOfFirst(::isSavePost) < campus.requests.indexOfFirst(::isFinalPost))
        campus.await("status di daftar") { statusOf("7") == TaskStatus.SUBMITTED }
    }

    @Test
    fun failedSaveStopsTheFinalSubmission() {
        val vm = opened("7")
        saveError = true
        vm.updateOnlineText("jawaban baru")
        vm.requestConfirmFinal()
        campus.await("pesan gagal") { vm.state.value.isError && !vm.state.value.isSubmitting }
        assertEquals("Batas waktu sudah lewat", vm.state.value.feedbackBanner)
        assertFalse(vm.state.value.confirmFinalDialogVisible)
        assertEquals("jawaban baru", vm.state.value.onlineTextPlain)

        vm.submitFinal(acceptStatement = true)
        campus.await("tidak ada yang berjalan") { !vm.state.value.isSubmitting }
        assertTrue(campus.requests.none(::isFinalPost))
    }

    // --- poin 3

    @Test
    fun resultOfAnotherAssignmentIsNotShownHere() {
        val vm = opened("7")
        vm.updateOnlineText("untuk tugas 7")
        saveDelayMs = 400
        vm.saveDraft()
        campus.await("simpan terkirim") { campus.requests.any(::isSavePost) }
        saveDelayMs = 0
        opened("8", vm)
        assertFalse(vm.state.value.isSubmitting)
        // Setelah simpan, form tugas 7 dibaca ulang: permintaan ketiga menandai alurnya hampir selesai.
        campus.await("tugas 7 selesai") { campus.requests.count { "id=7&action=editsubmission" in it } >= 3 }
        campus.settle()
        assertEquals("8", vm.state.value.detail?.cmid)
        assertEquals("", vm.state.value.onlineTextPlain)
        assertEquals("untuk tugas 7", savedText["7"])
    }

    // --- poin 2: isian bertahan walau proses dimatikan

    @Test
    fun typedAnswerSurvivesProcessDeath() {
        val first = opened("7")
        first.updateOnlineText("belum sempat disimpan")
        campus.await("tersimpan di HP") {
            shadowOf(android.os.Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS)
            runBlocking { campus.container.newPageCache().get<UnsavedText>("unsaved_text_7") } != null
        }
        val second = opened("7")
        assertEquals("belum sempat disimpan", second.state.value.onlineTextPlain)
        assertTrue(second.state.value.hasUnsavedChanges)

        second.discardChanges()
        campus.await("draft lokal dibuang") { runBlocking { campus.container.newPageCache().get<UnsavedText>("unsaved_text_7") } == null }
        assertEquals("draft lama", opened("7").state.value.onlineTextPlain)
    }

    // --- poin 18 dan 30

    @Test
    fun unreadableFileIsReportedAndReadableOnesAreKept() {
        val vm = opened("7")
        val good = Uri.parse("content://berkas/laporan.pdf")
        val bad = Uri.parse("content://berkas/rusak.pdf")
        val big = Uri.parse("content://berkas/besar.pdf")
        val resolver = shadowOf(campus.app.contentResolver)
        resolver.registerInputStream(good, ByteArrayInputStream(ByteArray(10)))
        resolver.registerInputStreamSupplier(bad) { throw java.io.FileNotFoundException("x") }
        resolver.registerInputStream(big, ByteArrayInputStream(ByteArray(5_000)))
        vm.addFilesFromUris(campus.app, listOf(good, bad, big))
        campus.await("berkas dipilih") { vm.state.value.pendingFiles.isNotEmpty() }
        val state = vm.state.value
        assertEquals(listOf("laporan.pdf"), state.pendingFiles.map { it.name })
        assertEquals(10L, state.pendingFiles.single().source.size)
        assertTrue(state.isError)
        assertTrue(state.feedbackBanner!!.contains("\"rusak.pdf\" tidak bisa dibaca"))
        assertTrue(state.feedbackBanner!!.contains("\"besar.pdf\" melebihi"))

        val uploads = java.io.File(campus.app.cacheDir, "uploads")
        assertEquals(1, uploads.list()!!.size)
        vm.removePendingFile("laporan.pdf")
        assertEquals(0, uploads.list()!!.size)
    }

    @Test
    fun openingAnotherClassTaskDoesNotMakeItMine() {
        savedText["9"] = ""
        runBlocking { campus.container.database.taskDao().insertAll(listOf(task("9", wrongClass = true))) }
        campus.respond = { _, _, _ -> MockResponse().setBody("""<body id="page-mod-assign-view"><h2>Tugas 9</h2></body>""") }
        opened("9")
        assertTrue(runBlocking { campus.container.database.taskDao().getByCmid("9")!!.isWrongClass })
    }

    // --- temuan tinjauan akhir

    private fun slowFile(name: String, millis: Long): Uri {
        val uri = Uri.parse("content://berkas/$name")
        shadowOf(campus.app.contentResolver).registerInputStreamSupplier(uri) {
            Thread.sleep(millis)
            ByteArrayInputStream(ByteArray(10))
        }
        return uri
    }

    @Test
    fun finalWaitsForAFileThatIsStillBeingRead() {
        val vm = opened("7")
        vm.addFilesFromUris(campus.app, listOf(slowFile("lambat.pdf", 300)))
        vm.requestConfirmFinal()
        vm.submitFinal(acceptStatement = true)
        campus.settle(100)
        assertFalse(vm.state.value.confirmFinalDialogVisible)
        campus.await("berkas terbaca") { vm.state.value.pendingFiles.size == 1 }
        assertTrue(campus.requests.none(::isFinalPost))
        assertTrue(vm.state.value.hasUnsavedChanges)
    }

    @Test
    fun fileThatArrivesDuringASaveIsNotDropped() {
        val vm = opened("7")
        vm.updateOnlineText("jawaban")
        vm.addFilesFromUris(campus.app, listOf(slowFile("susulan.pdf", 300)))
        saveDelayMs = 700
        vm.saveDraft()
        campus.await("berkas terbaca") { vm.state.value.pendingFiles.isNotEmpty() && !vm.state.value.isSubmitting }
        campus.settle()
        assertEquals(listOf("susulan.pdf"), vm.state.value.pendingFiles.map { it.name })
    }
}
