package id.polinema.lms.core.network

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PolinemaHttpClientTest {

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
    fun neverSendsPolinemaCookiesToNonAllowlistedHost() {
        val jar = CampusCookieJar(
            allowedHosts = setOf("lmsslc.polinema.ac.id", "slc.polinema.ac.id", "siakad.polinema.ac.id"),
        )
        jar.seedCookies(
            spadaCookie = "POLIMASPADA=abc123; SESSIONKEY=xyz",
            moodleSession = "MoodleSession=moodlesecret",
        )
        val client = PolinemaHttpClient(cookieJar = jar)

        server.enqueue(MockResponse().setBody("ok"))
        val url = server.url("/leak-check").toString() // localhost is NOT allowlisted
        kotlinx.coroutines.runBlocking { client.get(url) }

        val recorded = server.takeRequest()
        assertNull(recorded.getHeader("Cookie"))
    }

    @Test
    fun sendsScopedCookiesWhenHostIsInAllowlist() {
        val jar = CampusCookieJar(
            allowedHosts = setOf("127.0.0.1", "localhost"),
        )
        jar.seedHostCookie("localhost", "MoodleSession=secret999")
        jar.seedHostCookie("127.0.0.1", "POLIMASPADA=spada123")
        val client = PolinemaHttpClient(cookieJar = jar)

        server.enqueue(MockResponse().setBody("ok"))
        val url = server.url("/course/view.php?id=10").toString()
        val res = kotlinx.coroutines.runBlocking { client.get(url) }

        val recorded = server.takeRequest()
        val cookie = recorded.getHeader("Cookie").orEmpty()
        assertTrue(cookie.contains("MoodleSession=secret999") || cookie.contains("POLIMASPADA=spada123"))
        assertEquals(200, res.code)
    }

    @Test
    fun dropsExpiredCookiesAndClearsSingleHost() {
        val jar = CampusCookieJar(
            allowedHosts = setOf("127.0.0.1", "localhost", "slc.polinema.ac.id", "siakad.polinema.ac.id"),
        )
        val client = PolinemaHttpClient(cookieJar = jar)
        server.enqueue(
            MockResponse()
                .addHeader("Set-Cookie", "siakad=keep; Path=/")
                .addHeader("Set-Cookie", "siakad=deleted_placeholder; Max-Age=-100; Path=/")
                .setBody("ok"),
        )
        val url = server.url("/").toString()
        val host = server.url("/").host
        kotlinx.coroutines.runBlocking { client.get(url) }
        assertEquals("", jar.exportHeaderForHost(host))

        jar.seedHostCookie("slc.polinema.ac.id", "POLIMASPADA=old")
        jar.seedHostCookie("siakad.polinema.ac.id", "siakad_sess=live")
        jar.clearHost("slc.polinema.ac.id")
        assertEquals("", jar.exportHeaderForHost("slc.polinema.ac.id"))
        assertEquals("siakad_sess=live", jar.exportHeaderForHost("siakad.polinema.ac.id"))
    }
}
