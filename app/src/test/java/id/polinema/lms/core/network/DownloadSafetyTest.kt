package id.polinema.lms.core.network

import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DownloadSafetyTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var server: MockWebServer
    private lateinit var client: PolinemaHttpClient

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        val jar = CampusCookieJar(allowedHosts = setOf("127.0.0.1", "localhost", server.hostName))
        client = PolinemaHttpClient(jar, retryInterceptor = null)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun rejectsDownloadsOverLimitAndLeavesNoFile() = runTest {
        server.enqueue(MockResponse().setHeader("Content-Type", "application/pdf").setBody(Buffer().write(ByteArray(2048))))
        val target = File(tmp.root, "downloads/a/big.pdf")

        val result = client.downloadToFile(server.url("/f").toString(), target, maxBytes = 1024)

        assertTrue(result.isFailure)
        assertFalse(target.exists())
        assertFalse(File(target.path + ".part").exists())
    }

    @Test
    fun writesFileWithinLimit() = runTest {
        server.enqueue(MockResponse().setHeader("Content-Type", "application/pdf").setBody("hello"))
        val target = File(tmp.root, "downloads/a/ok.pdf")

        val result = client.downloadToFile(server.url("/f").toString(), target, maxBytes = 1024)

        assertEquals("hello", result.getOrThrow().readText())
        assertFalse(File(target.path + ".part").exists())
    }

    @Test
    fun safeFileNameStripsTraversalAndSeparators() {
        assertEquals("fallback.bin", DownloadPaths.safeFileName("..", "fallback.bin"))
        assertEquals("_etc_passwd", DownloadPaths.safeFileName("/etc/passwd", "x"))
        assertEquals("_.._secret.txt", DownloadPaths.safeFileName("/../secret.txt", "x"))
        assertEquals("Materi 1.pdf", DownloadPaths.safeFileName("Materi 1.pdf", "x"))
        assertTrue(DownloadPaths.safeFileName("a".repeat(300) + ".pdf", "x").let { it.length <= 120 && it.endsWith(".pdf") })
    }

    @Test
    fun sameNameDifferentUrlDoesNotCollide() {
        val cache = tmp.root
        val a = DownloadPaths.targetFor(cache, "https://lmsslc.polinema.ac.id/a", "Tugas.pdf", "x")
        val b = DownloadPaths.targetFor(cache, "https://lmsslc.polinema.ac.id/b", "Tugas.pdf", "x")
        assertNotEquals(a, b)
        assertEquals("Tugas.pdf", a.name)
        assertTrue(a.path.startsWith(File(cache, "downloads").path))
    }

    private fun pdf(body: String, etag: String) =
        MockResponse().setHeader("Content-Type", "application/pdf").setHeader("ETag", etag).setBody(body)

    @Test
    fun unchangedFileIsNotDownloadedAgain() = runTest {
        val target = File(tmp.root, "downloads/a/materi.pdf")
        val url = server.url("/f").toString()
        server.enqueue(pdf("v1", "W/\"h1\""))
        server.enqueue(MockResponse().setResponseCode(304))
        server.enqueue(pdf("v2", "\"h2\""))

        client.downloadToFile(url, target, reuseCached = true)
        assertEquals(null, server.takeRequest().getHeader("If-None-Match"))
        assertEquals("v1", client.downloadToFile(url, target, reuseCached = true).getOrThrow().readText())
        assertEquals("\"h1\"", server.takeRequest().getHeader("If-None-Match"))
        assertEquals("v2", client.downloadToFile(url, target, reuseCached = true).getOrThrow().readText())
    }

    @Test
    fun sameEtagWithout304StillKeepsCachedCopy() = runTest {
        val target = File(tmp.root, "downloads/a/materi.pdf")
        val url = server.url("/f").toString()
        server.enqueue(pdf("asli", "\"h1\""))
        server.enqueue(pdf("tidak dibaca", "W/\"h1\""))
        client.downloadToFile(url, target, reuseCached = true)
        assertEquals("asli", client.downloadToFile(url, target, reuseCached = true).getOrThrow().readText())
    }

    @Test
    fun cachedFileOpensOfflineButServerErrorIsReported() = runTest {
        val target = File(tmp.root, "downloads/a/materi.pdf")
        val url = server.url("/f").toString()
        server.enqueue(pdf("v1", "\"h1\""))
        server.enqueue(MockResponse().setResponseCode(404))
        client.downloadToFile(url, target, reuseCached = true)
        assertTrue(client.downloadToFile(url, target, reuseCached = true).isFailure)
        server.shutdown()
        assertEquals("v1", client.downloadToFile(url, target, reuseCached = true).getOrThrow().readText())
        assertTrue(client.downloadToFile(url, File(tmp.root, "lain.pdf"), reuseCached = true).isFailure)
    }

    @Test
    fun onlyRevisionedMaterialUrlsAreImmutable() {
        val base = "https://lmsslc.polinema.ac.id"
        assertTrue(DownloadPaths.isImmutable("$base/pluginfile.php/12/mod_resource/content/3/Materi.pdf"))
        assertFalse(DownloadPaths.isImmutable("$base/pluginfile.php/12/mod_resource/content/0/Materi.pdf"))
        assertFalse(DownloadPaths.isImmutable("$base/pluginfile.php/12/assignsubmission_file/submission_files/9/a.pdf"))
        assertFalse(DownloadPaths.isImmutable("$base/mod/resource/view.php?id=5"))
    }

    /** Poin 14 */
    @Test
    fun fileNameComesFromTheServerNotTheActivityTitle() {
        val view = "https://lmsslc.polinema.ac.id/mod/resource/view.php?id=5"
        val file = "https://lmsslc.polinema.ac.id/pluginfile.php/1/mod_resource/content/2/Modul%20C%2B%2B.pdf?forcedownload=1"
        assertEquals("Bab 3.pdf", DownloadPaths.resolveName("Modul", "attachment; filename=\"Bab 3.pdf\"", view, "application/pdf"))
        assertEquals("Ringkasan é.pdf", DownloadPaths.resolveName("Modul", "inline; filename=\"x\"; filename*=UTF-8''Ringkasan%20%C3%A9.pdf", view, null))
        assertEquals("Modul C++.pdf", DownloadPaths.resolveName("Modul", null, file, "application/octet-stream"))
        assertEquals("Modul Pertemuan 3.pdf", DownloadPaths.resolveName("Modul Pertemuan 3", null, view, "application/pdf; charset=binary"))
        assertEquals("tugas.docx", DownloadPaths.resolveName("tugas.docx", null, view, "application/pdf"))
        assertEquals("Bab 1.2 Pengantar", DownloadPaths.resolveName("Bab 1.2 Pengantar", null, view, "application/octet-stream"))
    }

    /** Poin 17 */
    @Test
    fun cancellingStopsTheTransferQuicklyAndLeavesNoFile() = kotlinx.coroutines.runBlocking {
        server.enqueue(
            MockResponse().setHeader("Content-Type", "application/pdf").setBody(Buffer().write(ByteArray(400_000)))
                .throttleBody(20_000, 1, java.util.concurrent.TimeUnit.SECONDS),
        )
        val target = File(tmp.root, "downloads/a/besar.pdf")
        val progress = java.util.concurrent.CopyOnWriteArrayList<Float?>()
        val job = launch(kotlinx.coroutines.Dispatchers.Default) {
            client.downloadToFile(server.url("/f").toString(), target, onProgress = { progress += it })
        }
        kotlinx.coroutines.withTimeout(30_000) { while (progress.none { (it ?: 0f) > 0f }) kotlinx.coroutines.delay(10) }
        val started = System.nanoTime()
        job.cancel()
        job.join()
        assertTrue("terlalu lama", System.nanoTime() - started < 10_000_000_000L)
        assertTrue(job.isCancelled)
        assertFalse(target.exists())
        assertFalse(File(target.path + ".part").exists())
        assertTrue(progress.all { it != null && it in 0f..1f })
    }
}
