package id.polinema.lms.core.scraper

import id.polinema.lms.core.network.HttpResponseData
import id.polinema.lms.core.network.PersistentCookieJar
import id.polinema.lms.core.network.PolinemaHttpClient
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SiakadPresensiScraperTest {

    /** Halaman `mahasiswa/presensi` asli: dropdown + skrip AJAX, tabel belum ada. */
    private val page = """
        <html><body>
        <ul><li><a href="https://siakad.polinema.ac.id/mahasiswa/presensi/index/gm/akademik">Presensi</a></li></ul>
        <select name="idThnSem" id="idThnSem" class="form-control">
          <option value="20251">2025/2026 Ganjil</option>
          <option value="20252">2025/2026 Genap</option>
          <option value="20261">2026/2027 Ganjil</option>
        </select>
        <div id="scrDataPresensiPerSemester"></div>
        <script>
          var base_url = "https://siakad.polinema.ac.id/";
          function loadDataPresensiPerSemester() {
            var dataProcess = ${'$'}.ajax({ type: "POST", data: {idThnSem:idThnSem},
              url: base_url+"mahasiswa/presensi/load_DataPresensiPerSemester/", });
          }
        </script>
        </body></html>
    """.trimIndent()

    private val table = """
        <table class="table">
          <thead><tr><th>NO</th><th>MATA KULIAH</th><th>PERTEMUAN</th><th>TANGGAL</th><th>ALPHA</th><th>IJIN</th><th>SAKIT</th></tr></thead>
          <tbody>
            <tr><td>1</td><td>Desain Antarmuka</td><td>Minggu Ke-3</td><td>23/Feb/2026</td><td>4:0</td><td>0:0</td><td>0:0</td></tr>
            <tr><td colspan="4" align="right"><b>Jumlah</b></td><td>4:0</td><td>0:0</td><td>0:0</td></tr>
            <tr><td colspan="4" align="right"><b>Total AIS</b></td><td colspan="3">4:0</td></tr>
          </tbody>
        </table>
    """.trimIndent()

    private val emptyTable = """
        <table class="table">
          <thead><tr><th>NO</th><th>MATA KULIAH</th><th>PERTEMUAN</th><th>TANGGAL</th><th>ALPHA</th><th>IJIN</th><th>SAKIT</th></tr></thead>
          <tbody>
            <tr><td colspan="4"><b>Jumlah</b></td><td>0:0</td><td>0:0</td><td>0:0</td></tr>
            <tr><td colspan="4"><b>Total AIS</b></td><td colspan="3">0:0</td></tr>
          </tbody>
        </table>
    """.trimIndent()

    @Test
    fun parsesSemestersAndAjaxEndpoint() {
        val parsed = SiakadPresensiScraper.parsePresensiPage(page, "https://siakad.polinema.ac.id")
        assertEquals(listOf("20251", "20252", "20261"), parsed.semesters.map { it.value })
        assertEquals("2025/2026 Genap", parsed.semesters[1].label)
        assertEquals("idThnSem", parsed.selectName)
        assertEquals("https://siakad.polinema.ac.id/mahasiswa/presensi/load_DataPresensiPerSemester/", parsed.ajaxUrl)
    }

    @Test
    fun parsesTableRecordsAndTotals() {
        val report = SiakadPresensiScraper.parsePresensiTable(table)
        val r = report.records.single()
        assertEquals("Desain Antarmuka", r.courseName)
        assertEquals("Minggu Ke-3", r.meeting)
        assertEquals("23/Feb/2026", r.date)
        assertEquals("4:0", r.alpha)
        assertEquals("4:0", report.totalAlpha)
        assertEquals("0:0", report.totalIjin)
        assertEquals("0:0", report.totalSakit)
        assertEquals("4:0", report.totalAis)
        assertTrue(report.hasTable)
    }

    @Test
    fun findsPresensiLinkInSidebar() {
        assertEquals(
            "https://siakad.polinema.ac.id/mahasiswa/presensi/index/gm/akademik",
            SiakadPresensiScraper.findPresensiLink(page, "https://siakad.polinema.ac.id/beranda"),
        )
    }

    @Test
    fun detectsLoginPageAndSessionlessStub() {
        val login = HttpResponseData(200, "https://siakad.polinema.ac.id/", "<form><input name=username><input name=password type=password></form>", null)
        assertTrue(SiakadPresensiScraper.isLoginPage(login))
        val stub = HttpResponseData(200, "https://siakad.polinema.ac.id/beranda", "<script>window.location.href='/';</script>", null)
        assertTrue(SiakadPresensiScraper.isLoginPage(stub))
        val ajax = HttpResponseData(200, "https://siakad.polinema.ac.id/mahasiswa/presensi/load_DataPresensiPerSemester/", emptyTable, null)
        assertFalse(SiakadPresensiScraper.isLoginPage(ajax))
    }

    @Test
    fun fetchAllPostsAjaxForEverySemesterNewestFirst() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val base = server.url("/").toString().trimEnd('/')
            val localPage = page.replace("https://siakad.polinema.ac.id", base)
            server.enqueue(MockResponse().setBody(localPage)) // /beranda
            server.enqueue(MockResponse().setBody(localPage)) // GET presensi
            server.enqueue(MockResponse().setBody(emptyTable)) // 20251
            server.enqueue(MockResponse().setBody(table)) // 20252
            server.enqueue(MockResponse().setBody(emptyTable)) // 20261
            val scraper = SiakadPresensiScraper(
                PolinemaHttpClient(cookieJar = PersistentCookieJar(allowedHosts = setOf("127.0.0.1", "localhost"))),
                base,
            )

            val result = scraper.fetchAll()

            assertEquals(listOf("2026/2027 Ganjil", "2025/2026 Genap", "2025/2026 Ganjil"), result.map { it.semester.label })
            assertEquals("Desain Antarmuka", result[1].report.records.single().courseName)
            assertTrue(result[0].report.records.isEmpty())
            server.takeRequest() // beranda
            assertEquals("/mahasiswa/presensi/index/gm/akademik", server.takeRequest().path)
            val ajax = server.takeRequest()
            assertEquals("POST", ajax.method)
            assertEquals("/mahasiswa/presensi/load_DataPresensiPerSemester/", ajax.path)
            assertEquals("idThnSem=20251", ajax.body.readUtf8())
            assertEquals("XMLHttpRequest", ajax.getHeader("X-Requested-With"))
            assertEquals("idThnSem=20252", server.takeRequest().body.readUtf8())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun sumsHourMinuteDurations() {
        assertEquals("6:30", PresensiDuration.sum(listOf("4:0", "2:30", null, "")))
        assertEquals("1:10", PresensiDuration.sum(listOf("0:40", "0:30")))
    }
}
