package id.polinema.lms.core.network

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
        val jar = PersistentCookieJar(allowedHosts = setOf("127.0.0.1", "localhost", server.hostName))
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
}
