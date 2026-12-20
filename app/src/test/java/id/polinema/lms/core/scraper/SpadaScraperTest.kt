package id.polinema.lms.core.scraper

import id.polinema.lms.core.model.TaskStatus
import id.polinema.lms.core.model.UserProfile
import id.polinema.lms.core.network.PersistentCookieJar
import id.polinema.lms.core.network.PolinemaHttpClient
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SpadaScraperTest {

    @Test
    fun parsesTaskTreeWithDraftSubmittedPendingAndWrongClassFiltering() {
        val rawJson = """
            [
              {
                "id": 101,
                "title": "Pemrograman Mobile : Diploma IV Teknik Informatika - TI 2G",
                "children": [
                  {
                    "title": "Pertemuan 12",
                    "children": [
                      {
                        "title": "<span idmodule=\"5001\" title=\"Jobsheet 12 - TI 2G\" duedate=\"20 Desember 2026 23:59\">Jobsheet 12</span>"
                      },
                      {
                        "title": "<span idmodule=\"5002\" title=\"Jobsheet 12 - TI 2A\" duedate=\"20 Desember 2026 23:59\">Jobsheet 12</span>"
                      },
                      {
                        "title": "<span idmodule=\"5003\" title=\"Laporan Lab 11\" duedate=\"19 Desember 2026 23:59\" jawaban=\"%5B%7B%22status%22%3A%22DRAFT%22%2C%22txt%22%3A%22draft.pdf%22%7D%5D\">Laporan</span>"
                      }
                    ]
                  }
                ]
              }
            ]
        """.trimIndent()

        val result = SpadaScraper.parseTaskTree(rawJson, userClassHint = "TI 2G")
        assertEquals(3, result.tasks.size)

        val t5001 = result.tasks.first { it.cmid == "5001" }
        assertEquals(TaskStatus.PENDING, t5001.status)
        assertFalse(t5001.isWrongClass)

        val t5002 = result.tasks.first { it.cmid == "5002" }
        assertTrue(t5002.isWrongClass)

        val t5003 = result.tasks.first { it.cmid == "5003" }
        assertEquals(TaskStatus.DRAFT, t5003.status)
        assertEquals("draft.pdf", t5003.submissionInfo)
    }

    @Test(expected = ScraperParseException::class)
    fun throwsLoudlyWhenTaskTreeIsNotJsonArray() {
        SpadaScraper.parseTaskTree("<html>login required</html>", "TI 2G")
    }

    @Test
    fun extractsIdxpgAcrossJsDeclarations() {
        assertEquals("a1", SpadaScraper.extractIdxpg("<script>var IDXPG='a1';</script>"))
        assertEquals("b2", SpadaScraper.extractIdxpg("<script>let IDXPG = \"b2\";</script>"))
        assertEquals("c3", SpadaScraper.extractIdxpg("<script>window.IDXPG = 'c3';</script>"))
    }

    @Test
    fun retriesOnceAndClearsStaleSpadaCookieWhenFirstHomeHasNoIdxpg() = runTest {
        val spadaServer = MockWebServer().apply { start() }
        val moodleServer = MockWebServer().apply { start() }
        try {
            spadaServer.enqueue(MockResponse().setResponseCode(503).setBody("<title>503 Busy</title>"))
            spadaServer.enqueue(MockResponse().setBody("<script>var IDXPG='tok99';</script>"))
            spadaServer.enqueue(MockResponse().setHeader("Set-Cookie", "POLIMASPADA=fresh; Path=/").setBody("ok"))
            spadaServer.enqueue(MockResponse().setHeader("Set-Cookie", "SESSIONKEY=sk1; Path=/").setBody("ok"))
            moodleServer.enqueue(
                MockResponse()
                    .setHeader("Set-Cookie", "MoodleSession=ms1; Path=/")
                    .setBody("<span class='usertext'>BUDI</span>"),
            )

            val spadaUrl = spadaServer.url("/spada/").toString()
            val spadaHost = spadaServer.url("/").host
            val jar = PersistentCookieJar(allowedHosts = setOf(spadaHost, "127.0.0.1", "localhost"))
            jar.seedHostCookie(spadaHost, "POLIMASPADA=stale")
            val scraper = SpadaScraper(
                client = PolinemaHttpClient(jar, retryInterceptor = null),
                spadaBaseUrl = spadaUrl,
                moodleBaseUrl = moodleServer.url("/").toString(),
            )
            val profile = UserProfile("254107020258", "254107020258@polinema.ac.id", "BUDI", "TI", "TI 2G")
            val established = scraper.establishSpadaAndMoodleSession(profile)

            assertTrue(established.spadaCookie.contains("POLIMASPADA=fresh"))
            assertEquals("MoodleSession=ms1", established.moodleSession)
            val firstReq = spadaServer.takeRequest()
            val secondReq = spadaServer.takeRequest()
            // Handshake selalu dimulai dari jar SPADA/Moodle yang bersih (seperti referensi web).
            assertFalse(firstReq.getHeader("Cookie")?.contains("POLIMASPADA=stale") == true)
            assertFalse(secondReq.getHeader("Cookie")?.contains("POLIMASPADA=stale") == true)
        } finally {
            spadaServer.shutdown()
            moodleServer.shutdown()
        }
    }

    @Test
    fun reportsRealHttpStatusAndCleanParseErrorWhenSpadaHomeFails() = runTest {
        val spadaServer = MockWebServer().apply { start() }
        val moodleServer = MockWebServer().apply { start() }
        try {
            spadaServer.enqueue(MockResponse().setResponseCode(502).setBody("<title>502 Bad Gateway</title>"))
            spadaServer.enqueue(MockResponse().setResponseCode(502).setBody("<title>502 Bad Gateway</title>"))

            val jar = PersistentCookieJar(allowedHosts = setOf("127.0.0.1", "localhost"))
            val scraper = SpadaScraper(
                client = PolinemaHttpClient(jar, retryInterceptor = null),
                spadaBaseUrl = spadaServer.url("/spada/").toString(),
                moodleBaseUrl = moodleServer.url("/").toString(),
            )
            val profile = UserProfile("2541", "2541@polinema.ac.id", "BUDI", "TI", "TI 2G")
            try {
                scraper.establishSpadaAndMoodleSession(profile)
                fail("Expected exception for persistent 502")
            } catch (e: Exception) {
                assertTrue(e.message.orEmpty().contains("502"))
                assertFalse(e.message.orEmpty().contains("halaman halaman"))
            }

            spadaServer.enqueue(MockResponse().setResponseCode(200).setBody("<html><title>Maintenance</title></html>"))
            spadaServer.enqueue(MockResponse().setResponseCode(200).setBody("<html><title>Maintenance</title></html>"))
            try {
                scraper.establishSpadaAndMoodleSession(profile)
                fail("Expected ScraperParseException")
            } catch (e: ScraperParseException) {
                assertFalse(e.message.orEmpty().contains("halaman halaman"))
                assertTrue(e.message.orEmpty().contains("Maintenance"))
            }
        } finally {
            spadaServer.shutdown()
            moodleServer.shutdown()
        }
    }
}
