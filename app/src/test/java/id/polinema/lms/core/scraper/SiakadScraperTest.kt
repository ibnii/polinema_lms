package id.polinema.lms.core.scraper

import id.polinema.lms.core.network.CampusCookieJar
import id.polinema.lms.core.network.PolinemaHttpClient
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SiakadScraperTest {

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
    fun parsesBerandaProfileAndStripsTrailingNim() {
        val html = """
            <html><body>
            <div class="navbar"><a class="dropdown-toggle">BUDI SANTOSO (244107020001)</a></div>
            <table>
              <tr><th>Program Studi</th><td>: D-IV Teknik Informatika</td></tr>
              <tr><th>Kelas</th><td>: TI-2G</td></tr>
              <tr><th>Email</th><td>: budi@polinema.ac.id</td></tr>
            </table>
            </body></html>
        """.trimIndent()

        val profile = SiakadScraper.parseBeranda(html, "244107020001")
        assertEquals("244107020001", profile.nim)
        assertEquals("BUDI SANTOSO", profile.name)
        assertEquals("D-IV Teknik Informatika", profile.prodi)
        assertEquals("TI 2G", profile.classCode)
        assertEquals("budi@polinema.ac.id", profile.email)
    }

    @Test
    fun authenticatesAgainstSiakadAndExtractsBeranda() = runTest {
        server.enqueue(MockResponse().setBody("<html>ok</html>")) // GET /
        server.enqueue(MockResponse().setBody("""{"output":"ok"}""")) // POST /login
        server.enqueue(
            MockResponse().setBody(
                """
                <html><body>
                <table>
                  <tr><th>Nama Lengkap</th><td>Siti Aminah</td></tr>
                  <tr><th>Program Studi</th><td>D-IV Teknik Informatika</td></tr>
                  <tr><th>Kelas</th><td>TI 2G</td></tr>
                </table>
                </body></html>
                """.trimIndent(),
            ),
        ) // GET /beranda

        val client = PolinemaHttpClient(
            cookieJar = CampusCookieJar(allowedHosts = setOf("127.0.0.1", "localhost")),
        )
        val scraper = SiakadScraper(client, baseUrl = server.url("/").toString().trimEnd('/'))
        val result = scraper.authenticate("244107020099", "secret123")

        assertTrue(result is SiakadAuthResult.Success)
        val profile = (result as SiakadAuthResult.Success).profile
        assertEquals("SITI AMINAH", profile.name)
        assertEquals("244107020099@polinema.ac.id", profile.email)
    }

    /** Poin 28 */
    @Test
    fun maintenancePageIsNotReportedAsWrongPassword() = runTest {
        server.enqueue(MockResponse().setBody("<html>ok</html>"))
        server.enqueue(MockResponse().setBody("<html><h1>SiAkad sedang dalam pemeliharaan</h1></html>"))
        val client = PolinemaHttpClient(cookieJar = CampusCookieJar(allowedHosts = setOf("127.0.0.1", "localhost")))
        val scraper = SiakadScraper(client, baseUrl = server.url("/").toString().trimEnd('/'))

        val result = scraper.authenticate("244107020099", "secret123")

        assertTrue("$result", result is SiakadAuthResult.NetworkError)
    }

    @Test
    fun rejectedLoginIsStillReportedAsInvalidCredentials() = runTest {
        server.enqueue(MockResponse().setBody("<html>ok</html>"))
        server.enqueue(MockResponse().setBody("""{"output":"<b>Password salah</b>"}"""))
        val client = PolinemaHttpClient(cookieJar = CampusCookieJar(allowedHosts = setOf("127.0.0.1", "localhost")))
        val scraper = SiakadScraper(client, baseUrl = server.url("/").toString().trimEnd('/'))

        assertEquals(SiakadAuthResult.InvalidCredentials("Password salah"), scraper.authenticate("244107020099", "x"))
    }
}
