package id.polinema.lms.core.scraper

import id.polinema.lms.core.network.HttpResponseData
import id.polinema.lms.core.network.CampusCookieJar
import id.polinema.lms.core.network.PolinemaHttpClient
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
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

    /** Server tiruan SiAkad: balasan AJAX dipilih dari `idThnSem`, karena semester diambil paralel. */
    private fun siakadDispatcher(localPage: String, ajaxBySemester: Map<String, String>) = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse = when {
            request.method == "POST" -> {
                val semester = request.body.clone().readUtf8().substringAfter("idThnSem=")
                ajaxBySemester[semester]?.let { MockResponse().setBody(it) } ?: MockResponse().setResponseCode(404)
            }
            else -> MockResponse().setBody(localPage)
        }
    }

    private fun localScraper(
        base: String,
        loadPageUrl: () -> String? = { null },
        savePageUrl: (String?) -> Unit = {},
    ) = SiakadPresensiScraper(
        PolinemaHttpClient(cookieJar = CampusCookieJar(allowedHosts = setOf("127.0.0.1", "localhost"))),
        base,
        loadPageUrl = loadPageUrl,
        savePageUrl = savePageUrl,
    )

    @Test
    fun fetchAllPostsAjaxForEverySemesterNewestFirst() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val base = server.url("/").toString().trimEnd('/')
            val localPage = page.replace("https://siakad.polinema.ac.id", base)
            server.dispatcher = siakadDispatcher(
                localPage,
                mapOf("20251" to emptyTable, "20252" to table, "20261" to emptyTable),
            )
            var saved: String? = null
            val scraper = localScraper(base, savePageUrl = { saved = it })

            val result = scraper.fetchAll()

            assertEquals(listOf("2026/2027 Ganjil", "2025/2026 Genap", "2025/2026 Ganjil"), result.map { it.semester.label })
            assertEquals("Desain Antarmuka", result[1].report.records.single().courseName)
            assertTrue(result[0].report.records.isEmpty())
            assertEquals("/beranda", server.takeRequest().path)
            assertEquals("/mahasiswa/presensi/index/gm/akademik", server.takeRequest().path)
            val ajax = (1..3).map { server.takeRequest() }
            assertTrue(ajax.all { it.method == "POST" && it.path == "/mahasiswa/presensi/load_DataPresensiPerSemester/" })
            assertTrue(ajax.all { it.getHeader("X-Requested-With") == "XMLHttpRequest" })
            assertEquals(
                setOf("idThnSem=20251", "idThnSem=20252", "idThnSem=20261"),
                ajax.map { it.body.readUtf8() }.toSet(),
            )
            assertEquals("$base/mahasiswa/presensi/index/gm/akademik", saved)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun storedPageUrlSkipsBeranda() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val base = server.url("/").toString().trimEnd('/')
            val localPage = page.replace("https://siakad.polinema.ac.id", base)
            server.dispatcher = siakadDispatcher(
                localPage,
                mapOf("20251" to emptyTable, "20252" to table, "20261" to emptyTable),
            )
            val scraper = localScraper(base, loadPageUrl = { "$base/mahasiswa/presensi/index/gm/akademik" })

            val result = scraper.fetchAll()

            assertEquals(3, result.size)
            assertEquals("/mahasiswa/presensi/index/gm/akademik", server.takeRequest().path)
            assertEquals(4, server.requestCount)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun storedPageUrlOnOtherHostIsIgnored() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val base = server.url("/").toString().trimEnd('/')
            val localPage = page.replace("https://siakad.polinema.ac.id", base)
            server.dispatcher = siakadDispatcher(localPage, mapOf("20251" to emptyTable, "20252" to table, "20261" to emptyTable))
            val scraper = localScraper(base, loadPageUrl = { "https://evil.example/mahasiswa/presensi" })

            scraper.fetchAll()

            assertEquals("/beranda", server.takeRequest().path)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun failedPageForgetsStoredUrl() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val base = server.url("/").toString().trimEnd('/')
            server.enqueue(MockResponse().setResponseCode(404))
            var saved: String? = "$base/lama"
            val scraper = localScraper(base, loadPageUrl = { saved }, savePageUrl = { saved = it })

            runCatching { scraper.fetchAll() }

            assertEquals("/lama", server.takeRequest().path)
            assertEquals(null, saved)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun sumsHourMinuteDurations() {
        assertEquals("6:30", PresensiDuration.sum(listOf("4:0", "2:30", null, "")))
        assertEquals("1:10", PresensiDuration.sum(listOf("0:40", "0:30")))
    }

    /** Poin 93 */
    @Test
    fun oneFailingSemesterDoesNotDiscardTheOthers() = runTest {
        val report = PresensiReport(emptyList(), "1", "0", "0", "1", hasTable = true)
        val s1 = PresensiSemesterOption("1", "2024/2025 Ganjil")
        val s2 = PresensiSemesterOption("2", "2024/2025 Genap")
        val s3 = PresensiSemesterOption("3", "2025/2026 Ganjil")
        val fresh = listOf(SemesterPresensi(s3, report), SemesterPresensi.unavailable(s2), SemesterPresensi.unavailable(s1))
        val merged = PresensiSnapshot.mergeWithCache(fresh, listOf(SemesterPresensi(s2, report.copy(totalAlpha = "7"))))
        assertEquals(listOf(true, true, false), merged.map { it.report.hasTable })
        assertEquals("7", merged[1].report.totalAlpha)
        assertEquals(listOf(false, true, false), merged.map { it.isFromCache })
    }

    @Test
    fun serverErrorInOneSemesterIsMarkedUnavailable() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val base = server.url("/").toString().trimEnd('/')
            val localPage = page.replace("https://siakad.polinema.ac.id", base)
            server.dispatcher = siakadDispatcher(localPage, mapOf("20252" to table, "20261" to emptyTable))
            val result = localScraper(base).fetchAll()
            assertEquals(listOf(false, false, true), result.map { it.isUnavailable })

            server.dispatcher = siakadDispatcher(localPage, emptyMap())
            assertTrue(runCatching { localScraper(base).fetchAll() }.isFailure)
        } finally {
            server.shutdown()
        }
    }
}
