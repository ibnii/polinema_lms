package id.polinema.lms.core.network

import id.polinema.lms.core.model.UserProfile
import id.polinema.lms.core.scraper.SpadaScraper
import id.polinema.lms.core.security.InMemorySessionStore
import id.polinema.lms.core.security.SessionCredentials
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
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

        val jar = PersistentCookieJar(allowedHosts = setOf("127.0.0.1", "localhost"))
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
        val jar = PersistentCookieJar(allowedHosts = setOf("127.0.0.1", "localhost"))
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
}
