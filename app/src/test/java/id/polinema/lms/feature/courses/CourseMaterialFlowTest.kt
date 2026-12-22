package id.polinema.lms.feature.courses

import android.app.Application
import id.polinema.lms.FakeCampus
import id.polinema.lms.core.database.CacheJanitor
import id.polinema.lms.feature.assignment.UnsavedText
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.TimeUnit

/** Membuka materi dari layar matkul sampai berkasnya ada di HP. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CourseMaterialFlowTest {

    private lateinit var campus: FakeCampus
    private lateinit var vm: CoursesViewModel
    private fun url(path: String) = campus.container.endpoints.moodle + path

    @Before
    fun setUp() {
        campus = FakeCampus()
        vm = CoursesViewModel(campus.container)
    }

    @After
    fun tearDown() = campus.close()

    // --- poin 14

    @Test
    fun pdfWithoutExtensionOpensInsideTheApp() {
        campus.respond = { _, path, _ ->
            when {
                "mod/resource" in path -> MockResponse().setHeader("Content-Type", "text/html").setBody("""<div class="resourceworkaround"><a href="/pluginfile.php/1/mod_resource/content/2/Modul%203.pdf">Modul</a></div>""")
                "pluginfile" in path -> MockResponse().setHeader("Content-Type", "application/pdf").setHeader("ETag", "\"a\"").setBody("%PDF-1.4 isi")
                else -> MockResponse().setResponseCode(404)
            }
        }
        vm.openFile(campus.app, "Modul Pertemuan 3", url("mod/resource/view.php?id=5"))
        campus.await("penampil dibuka") { vm.detailState.value.viewerTarget != null }
        val target = vm.detailState.value.viewerTarget!!
        assertEquals("Modul 3.pdf", target.displayName)
        assertEquals("%PDF-1.4 isi", File(target.path).readText())
        assertNull(vm.detailState.value.notice)
        campus.await("bilah unduhan hilang") { vm.files.state.value == null }
    }

    // --- poin 16

    @Test
    fun failureShowsANoticeAndStopsTheProgressBar() {
        campus.respond = { _, _, _ -> MockResponse().setResponseCode(404) }
        vm.openFile(campus.app, "Modul", url("mod/resource/view.php?id=5"))
        campus.await("pesan gagal") { vm.detailState.value.notice != null && vm.files.state.value == null }
        assertNull(vm.detailState.value.busyLabel)
        vm.dismissNotice()
        assertNull(vm.detailState.value.notice)

        vm.openPage("9")
        assertNotNull(vm.detailState.value.busyLabel)
        campus.await("halaman gagal") { vm.detailState.value.notice != null || vm.detailState.value.pagePreview != null }
        assertNull(vm.detailState.value.busyLabel)
    }

    // --- poin 17

    @Test
    fun doubleTapDownloadsOnceAndCancelWorks() {
        campus.respond = { _, _, _ ->
            MockResponse().setHeader("Content-Type", "application/pdf").setBody(Buffer().write(ByteArray(300_000))).throttleBody(20_000, 1, TimeUnit.SECONDS)
        }
        val file = url("pluginfile.php/1/mod_folder/content/0/besar.pdf")
        vm.openFile(campus.app, "besar.pdf", file)
        campus.await("mulai") { campus.requests.size == 1 }
        vm.openFile(campus.app, "besar.pdf", file)
        campus.settle(200)
        assertEquals(1, campus.requests.size)
        assertNotNull(vm.files.state.value)
        vm.files.cancel()
        campus.await("batal") { vm.files.state.value == null }
        assertNull(vm.detailState.value.viewerTarget)
        assertNull(vm.detailState.value.notice)
    }

    // --- poin 40

    @Test
    fun oldestFilesAreRemovedFirstAndUnsentAnswersSurvive() = runBlocking {
        val dir = File(campus.app.cacheDir, "downloads")
        fun file(name: String, ageDays: Long) = File(dir, "$name/$name.pdf").apply {
            parentFile!!.mkdirs()
            writeBytes(ByteArray(400))
            File("$path.etag").writeText("x")
            setLastModified(System.currentTimeMillis() - ageDays * 86_400_000L)
        }
        val old = file("lama", 9)
        val mid = file("tengah", 5)
        val fresh = file("baru", 1)
        val janitor = CacheJanitor(campus.app.cacheDir, campus.container.database, maxFileBytes = 900)
        janitor.trim()
        assertFalse(old.exists() || File(old.path + ".etag").exists() || old.parentFile!!.exists())
        assertTrue(mid.exists() && fresh.exists())
        assertEquals(800L, janitor.sizeBytes())

        val cache = campus.container.newPageCache()
        cache.put("grades", "x")
        cache.put("unsaved_text_7", UnsavedText("jawaban", ""))
        janitor.clear()
        assertEquals(0L, janitor.sizeBytes())
        assertNull(cache.get<String>("grades"))
        assertEquals("jawaban", cache.get<UnsavedText>("unsaved_text_7")?.text)
    }

    /** Dosen mengganti berkas: halaman perantaranya sama, revisinya berbeda. */
    @Test
    fun replacedMaterialIsDownloadedAgain() {
        var revision = 1
        campus.respond = { _, path, _ ->
            if ("mod/resource" in path) MockResponse().setHeader("Content-Type", "text/html").setBody("""<div class="resourceworkaround"><a href="/pluginfile.php/1/mod_resource/content/$revision/Modul.pdf">Modul</a></div>""")
            else MockResponse().setHeader("Content-Type", "application/pdf").setBody("%PDF-1.4 revisi $revision")
        }
        fun open(): String {
            vm.openFile(campus.app, "Modul", url("mod/resource/view.php?id=5"))
            campus.await("dibuka") { vm.detailState.value.viewerTarget != null && vm.files.state.value == null }
            return File(vm.detailState.value.viewerTarget!!.path).readText().also { vm.consumeViewerTarget() }
        }
        assertEquals("%PDF-1.4 revisi 1", open())
        revision = 2
        assertEquals("%PDF-1.4 revisi 2", open())
    }
}
