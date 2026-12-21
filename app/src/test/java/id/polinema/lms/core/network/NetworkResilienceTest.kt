package id.polinema.lms.core.network

import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.X509TrustManager

class NetworkResilienceTest {
    private lateinit var server: MockWebServer
    private lateinit var client: PolinemaHttpClient

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        val jar = PersistentCookieJar(allowedHosts = setOf("127.0.0.1", "localhost", server.hostName))
        client = PolinemaHttpClient(jar, retryInterceptor = TransientRetryInterceptor(sleeper = {}))
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun retriesIdempotentGetOnGatewayErrors() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(503))
        server.enqueue(MockResponse().setResponseCode(502))
        server.enqueue(MockResponse().setBody("ok"))
        val res = client.get(server.url("/x").toString())
        assertEquals(200, res.code)
        assertEquals(3, server.requestCount)
    }

    @Test
    fun neverRetriesPostOnServerError() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(503))
        server.enqueue(MockResponse().setBody("should-not-be-used"))
        val res = client.postForm(server.url("/save").toString(), listOf("a" to "1"))
        assertEquals(503, res.code)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun timeoutIsRetriedOnlyOnce() {
        var calls = 0
        val failing = okhttp3.OkHttpClient.Builder()
            .addInterceptor(TransientRetryInterceptor(sleeper = {}))
            .addInterceptor { calls++; throw java.net.SocketTimeoutException("timeout") }
            .build()
        val request = okhttp3.Request.Builder().url(server.url("/slow")).build()
        assertTrue(runCatching { failing.newCall(request).execute() }.isFailure)
        assertEquals(2, calls)
    }

    @Test
    fun stuckDnsLookupDoesNotOutliveTheDeadline() = runBlocking {
        val release = java.util.concurrent.CountDownLatch(1)
        val stuckDns = object : okhttp3.Dns {
            override fun lookup(hostname: String): List<java.net.InetAddress> {
                release.await(10, java.util.concurrent.TimeUnit.SECONDS)
                throw java.net.UnknownHostException(hostname)
            }
        }
        val limited = PolinemaHttpClient(
            PersistentCookieJar(allowedHosts = setOf("macet.test")),
            pageCallTimeoutMs = 300,
            dns = stuckDns,
        )
        val started = System.currentTimeMillis()
        val failure = runCatching { limited.get("http://macet.test/") }.exceptionOrNull()
        assertTrue("$failure", failure is java.net.SocketTimeoutException)
        assertTrue(System.currentTimeMillis() - started < 3_000)
        release.countDown()
    }

    @Test
    fun pageLoadHasOverallDeadline() = runBlocking {
        val jar = PersistentCookieJar(allowedHosts = setOf(server.hostName))
        val limited = PolinemaHttpClient(jar, pageCallTimeoutMs = 300)
        server.enqueue(MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.NO_RESPONSE))
        val started = System.currentTimeMillis()
        assertTrue(runCatching { limited.get(server.url("/slow").toString()) }.isFailure)
        assertTrue(System.currentTimeMillis() - started < 3_000)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun coroutineCancellationCancelsInFlightRequest() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.NO_RESPONSE))
        val started = System.currentTimeMillis()
        val call = async { client.get(server.url("/slow").toString()) }
        delay(200)
        call.cancel()
        withTimeout(2_000) { runCatching { call.await() } }
        assertTrue(System.currentTimeMillis() - started < 3_000)
    }

    @Test
    fun followsJsSoftRedirectWithinAllowlistOnly() = runBlocking {
        server.enqueue(MockResponse().setBody("<script>window.location.href='${server.url("/moodle/")}';</script>"))
        server.enqueue(MockResponse().setBody("<html>moodle home</html>"))
        val first = client.get(server.url("/spada/?gotourl=x").toString())
        val final = client.followSoftRedirects(first)
        assertTrue(final.finalUrl.endsWith("/moodle/"))
        assertEquals(2, server.requestCount)

        val offsite = HttpResponseData(200, server.url("/a").toString(), "<script>location.replace('https://evil.example/');</script>", null)
        assertEquals(offsite, client.followSoftRedirects(offsite))
    }

    @Test
    fun softRedirectParserHandlesMetaRefreshAndIgnoresLargePages() {
        assertEquals(
            "https://lmsslc.polinema.ac.id/my/",
            SoftRedirect.extract("""<meta http-equiv="refresh" content="0; url=/my/">""", "https://lmsslc.polinema.ac.id/x"),
        )
        assertNull(SoftRedirect.extract("<script>location.href='https:' + rest</script>", "https://slc.polinema.ac.id/spada/"))
        assertNull(SoftRedirect.extract("x".repeat(5_000) + "location.href='https://a.b/'", "https://slc.polinema.ac.id/"))
        assertNull(SoftRedirect.extract("<script>location.href='http://slc.polinema.ac.id/'</script>", "https://slc.polinema.ac.id/"))
    }

    // --- TLS fallback -------------------------------------------------------

    private val bundled: List<X509Certificate> by lazy {
        IntermediateAwareTrustManager.parsePem(File("src/main/res/raw/polinema_intermediates.pem").inputStream())
    }

    /** Mensimulasikan perangkat lama yang gagal memverifikasi rantai tak lengkap. */
    private fun failingSystem(issuers: Array<X509Certificate> = IntermediateAwareTrustManager.systemDefault().acceptedIssuers) =
        object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) =
                throw CertificateException("Trust anchor for certification path not found.")
            override fun getAcceptedIssuers(): Array<X509Certificate> = issuers
        }

    @Test
    fun bundleContainsOnlyCaCertificates() {
        assertEquals(4, bundled.size)
        assertTrue(bundled.all { it.basicConstraints >= 0 })
    }

    @Test
    fun rebuildsIncompleteLetsEncryptChainToSystemRoot() {
        val ye2 = bundled.first { it.subjectX500Principal.name.contains("CN=YE2") }
        IntermediateAwareTrustManager(failingSystem(), bundled).checkServerTrusted(arrayOf(ye2), "ECDHE_ECDSA")
    }

    @Test(expected = CertificateException::class)
    fun stillRejectsWithoutBundledIntermediates() {
        val ye2 = bundled.first { it.subjectX500Principal.name.contains("CN=YE2") }
        IntermediateAwareTrustManager(failingSystem(), emptyList()).checkServerTrusted(arrayOf(ye2), "ECDHE_ECDSA")
    }

    @Test(expected = CertificateException::class)
    fun intermediatesAreNeverTrustAnchors() {
        val ye2 = bundled.first { it.subjectX500Principal.name.contains("CN=YE2") }
        // Tanpa root CA sistem, intermediate yang dibundel saja tidak cukup untuk dipercaya.
        IntermediateAwareTrustManager(failingSystem(emptyArray()), bundled).checkServerTrusted(arrayOf(ye2), "ECDHE_ECDSA")
    }
}
