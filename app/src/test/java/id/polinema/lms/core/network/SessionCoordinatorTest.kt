package id.polinema.lms.core.network

import id.polinema.lms.core.model.UserProfile
import id.polinema.lms.core.scraper.SiakadAuthResult
import id.polinema.lms.core.scraper.SiakadPresensiScraper
import id.polinema.lms.core.scraper.SiakadScraper
import id.polinema.lms.core.scraper.SpadaScraper
import id.polinema.lms.core.security.InMemorySessionStore
import id.polinema.lms.core.security.SessionCredentials
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SessionCoordinatorTest {

    private lateinit var spadaServer: MockWebServer
    private lateinit var moodleServer: MockWebServer

    @Before
    fun setUp() {
        spadaServer = MockWebServer().apply { start() }
        moodleServer = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() {
        spadaServer.shutdown()
        moodleServer.shutdown()
    }

    @Test
    fun transparentlyRefreshesExpiredMoodleSessionUsingSavedUserProfile() = runTest {
        val store = InMemorySessionStore()
        store.save(
            SessionCredentials(
                user = UserProfile("2441", "2441@polinema.ac.id", "BUDI", "TI", "TI 2G"),
                spadaCookie = "POLIMASPADA=old",
                moodleSession = "MoodleSession=expired",
                lastAuthEpochMs = 1L,
            ),
        )

        // 1. Initial Moodle call returns login page (expired)
        moodleServer.enqueue(MockResponse().setBody("<html><form action='/login/index.php'>Log in</form></html>"))
        // 2. SPADA refresh sequence: GET /spada -> IDXPG, POST ?lg=1, GET ?gotourl, GET moodle root
        spadaServer.enqueue(MockResponse().setBody("<script>var IDXPG = 'tok123';</script>"))
        spadaServer.enqueue(MockResponse().setHeader("Set-Cookie", "POLIMASPADA=fresh; Path=/").setBody("ok"))
        spadaServer.enqueue(MockResponse().setHeader("Set-Cookie", "SESSIONKEY=sk1; Path=/").setBody("ok"))
        moodleServer.enqueue(MockResponse().setHeader("Set-Cookie", "MoodleSession=freshM; Path=/").setBody("<span class='usertext'>BUDI</span>"))
        // 3. Retried Moodle call succeeds
        moodleServer.enqueue(MockResponse().setBody("<html><h1>Tugas Akhir</h1></html>"))

        val jar = CampusCookieJar(allowedHosts = setOf("127.0.0.1", "localhost"))
        val client = PolinemaHttpClient(jar)
        val spada = SpadaScraper(
            client = client,
            spadaBaseUrl = spadaServer.url("/spada/").toString(),
            moodleBaseUrl = moodleServer.url("/").toString(),
        )
        val coordinator = SessionCoordinator(
            sessionStore = store,
            httpClient = client,
            cookieJar = jar,
            siakadScraper = null,
            spadaScraper = spada,
        )

        val html = coordinator.fetchMoodleHtml(moodleServer.url("/mod/assign/view.php?id=99").toString())
        assertEquals("<html><h1>Tugas Akhir</h1></html>", html)
        assertEquals("MoodleSession=freshM", store.load()?.moodleSession)
    }

    private fun coordinatorWith(store: InMemorySessionStore): SessionCoordinator {
        val jar = CampusCookieJar(allowedHosts = setOf("127.0.0.1", "localhost"))
        val client = PolinemaHttpClient(jar)
        val spada = SpadaScraper(
            client = client,
            spadaBaseUrl = spadaServer.url("/spada/").toString(),
            moodleBaseUrl = moodleServer.url("/").toString(),
        )
        return SessionCoordinator(store, client, jar, siakadScraper = null, spadaScraper = spada)
    }

    private fun storeWithName(name: String) = InMemorySessionStore().apply {
        save(
            SessionCredentials(
                user = UserProfile("2441", "2441@polinema.ac.id", name, "TI", "TI 2G"),
                spadaCookie = "POLIMASPADA=ok",
                moodleSession = "MoodleSession=ok",
                lastAuthEpochMs = 1L,
            ),
        )
    }

    @Test
    fun healsFallbackNameFromMoodleUserMenu() = runTest {
        val store = storeWithName("MAHASISWA 2441")
        moodleServer.enqueue(MockResponse().setBody("<div class='usermenu'><span class='usertext mr-1'>Budi  Santoso</span></div>"))

        val healed = coordinatorWith(store).healProfileNameIfNeeded()

        assertEquals("BUDI SANTOSO", healed?.name)
        assertEquals("BUDI SANTOSO", store.load()?.user?.name)
    }

    @Test
    fun loginReturnsBeforeSpadaHandshakeAndFirstRequestsConnectOnce() = runTest {
        val siakad = MockWebServer().apply { start() }
        try {
            val base = siakad.url("/").toString().trimEnd('/')
            siakad.enqueue(MockResponse().setHeader("Set-Cookie", "ci_session=s1; Path=/").setBody("login"))
            siakad.enqueue(MockResponse().setBody("{\"output\":\"ok\"}"))
            siakad.enqueue(MockResponse().setBody("<html><body>beranda</body></html>"))
            val store = InMemorySessionStore()
            val jar = CampusCookieJar(allowedHosts = setOf("127.0.0.1", "localhost"))
            val client = PolinemaHttpClient(jar)
            val spada = SpadaScraper(client, spadaServer.url("/spada/").toString(), moodleServer.url("/").toString())
            val coordinator = SessionCoordinator(store, client, jar, SiakadScraper(client, base), spada)

            assertTrue(coordinator.login("2441", "rahasia") is SiakadAuthResult.Success)
            assertEquals("2441", store.load()?.user?.nim)
            assertEquals(0, spadaServer.requestCount)

            spadaServer.enqueue(MockResponse().setBody("<script>var IDXPG = 'tok123';</script>"))
            spadaServer.enqueue(MockResponse().setHeader("Set-Cookie", "POLIMASPADA=fresh; Path=/").setBody("ok"))
            spadaServer.enqueue(MockResponse().setBody("ok"))
            moodleServer.enqueue(MockResponse().setHeader("Set-Cookie", "MoodleSession=freshM; Path=/").setBody("beranda"))
            moodleServer.enqueue(MockResponse().setBody("isi"))
            moodleServer.enqueue(MockResponse().setBody("isi"))
            val url = moodleServer.url("/mod/assign/view.php?id=9").toString()
            val pages = coroutineScope { List(2) { async { coordinator.fetchMoodleHtml(url) } }.awaitAll() }

            assertEquals(listOf("isi", "isi"), pages)
            assertEquals(3, spadaServer.requestCount)
            assertTrue(store.load()!!.lastAuthEpochMs > 0L)
        } finally {
            siakad.shutdown()
        }
    }

    @Test
    fun keepsRealNameWithoutTouchingTheNetwork() = runTest {
        val store = storeWithName("BUDI SANTOSO")
        val healed = coordinatorWith(store).healProfileNameIfNeeded()
        assertEquals("BUDI SANTOSO", healed?.name)
        assertEquals(0, moodleServer.requestCount)
    }

    @Test
    fun extractsNameFromLoginInfoWhenUserMenuMissing() {
        val html = "<div class='logininfo'>Anda masuk sebagai <a href='https://lmsslc.polinema.ac.id/user/profile.php?id=5'>Siti Aminah</a></div>"
        assertEquals("SITI AMINAH", SpadaScraper.extractMoodleUserName(html))
        assertEquals(null, SpadaScraper.extractMoodleUserName("<html><body>kosong</body></html>"))
    }

    @Test
    fun seedsSavedSiakadCookieOnStartup() {
        val store = InMemorySessionStore().apply {
            save(
                SessionCredentials(
                    user = UserProfile("2441", "2441@polinema.ac.id", "BUDI", "TI", "TI 2G"),
                    spadaCookie = "",
                    moodleSession = "",
                    lastAuthEpochMs = 1L,
                    siakadCookie = "ci_session=abc",
                ),
            )
        }
        val jar = CampusCookieJar(allowedHosts = setOf("siakad.polinema.ac.id"))
        SessionCoordinator(store, PolinemaHttpClient(jar), jar, siakadScraper = null, spadaScraper = SpadaScraper(PolinemaHttpClient(jar)))
        assertEquals("ci_session=abc", jar.exportHeaderForHost("siakad.polinema.ac.id"))
    }

    @Test
    fun fetchPresensiCachesSnapshotForNextLaunch() = runTest {
        val siakad = MockWebServer().apply { start() }
        try {
            val base = siakad.url("/").toString().trimEnd('/')
            val page = """
                <a href="$base/mahasiswa/presensi/index">Presensi</a>
                <select id="idThnSem" name="idThnSem"><option value="20252">2025/2026 Genap</option></select>
                <script>url: base_url+"mahasiswa/presensi/load_DataPresensiPerSemester/",</script>
            """.trimIndent()
            val table = """
                <table><tr><th>NO</th><th>MATA KULIAH</th><th>PERTEMUAN</th><th>TANGGAL</th><th>ALPHA</th><th>IJIN</th><th>SAKIT</th></tr>
                <tr><td>1</td><td>Desain Antarmuka</td><td>Minggu Ke-3</td><td>23/Feb/2026</td><td>4:0</td><td>0:0</td><td>0:0</td></tr>
                <tr><td colspan="4">Total AIS</td><td colspan="3">4:0</td></tr></table>
            """.trimIndent()
            siakad.enqueue(MockResponse().setBody(page)) // beranda
            siakad.enqueue(MockResponse().setBody(page)) // presensi
            siakad.enqueue(MockResponse().setBody(table)) // ajax
            val store = storeWithName("BUDI")
            val jar = CampusCookieJar(allowedHosts = setOf("127.0.0.1", "localhost"))
            val client = PolinemaHttpClient(jar)
            val coordinator = SessionCoordinator(
                store, client, jar, siakadScraper = null, spadaScraper = SpadaScraper(client),
                presensiScraper = SiakadPresensiScraper(client, base),
            )

            coordinator.fetchPresensi()

            val cached = SessionCoordinator(store, client, jar, siakadScraper = null, spadaScraper = SpadaScraper(client)).cachedPresensi()
            assertEquals("4:0", cached?.semesters?.single()?.report?.totalAis)
            assertEquals("Desain Antarmuka", cached?.semesters?.single()?.report?.records?.single()?.courseName)
            store.clear()
            assertNull(store.getPresensiCache())
        } finally {
            siakad.shutdown()
        }
    }

    /** Poin 6: halaman login setelah sesi diperbarui bukan jawaban yang sah. */
    @Test
    fun loginPageAfterRefreshIsAnErrorNotContent() = runTest {
        val login = "<html><form action='/login/index.php'>Log in</form></html>"
        moodleServer.enqueue(MockResponse().setBody(login))
        spadaServer.enqueue(MockResponse().setBody("<script>var IDXPG = 'tok123';</script>"))
        spadaServer.enqueue(MockResponse().setBody("ok"))
        spadaServer.enqueue(MockResponse().setBody("ok"))
        moodleServer.enqueue(MockResponse().setBody(login)) // halaman depan saat handshake
        moodleServer.enqueue(MockResponse().setBody(login)) // percobaan ulang

        val coordinator = coordinatorWith(storeWithName("BUDI"))
        val thrown = runCatching {
            coordinator.fetchMoodleHtml(moodleServer.url("/mod/assign/view.php?id=99").toString())
        }.exceptionOrNull()
        assertTrue("$thrown", thrown is MoodleLoginRequiredException)
    }
}
