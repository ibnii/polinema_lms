package id.polinema.lms.feature.chat

import android.app.Application
import id.polinema.lms.FakeCampus
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ChatNetworkTest {
    private lateinit var campus: FakeCampus
    private var ajax: (String) -> String = { "" }
    private fun sends() = campus.requests.count { "core_message_send" in it && it.startsWith("POST") }

    @Before
    fun setUp() {
        campus = FakeCampus()
        campus.respond = { method, path, body ->
            when {
                path == "/my/" -> MockResponse().setBody("""<div id="nav-notification-popover-container" data-userid="5"></div><script>{"sesskey":"k"}</script>""")
                method == "POST" && "service.php" in path -> MockResponse().setBody(ajax(body))
                path == "/spada/" -> MockResponse().setBody("<script>var IDXPG='tok';</script>")
                else -> MockResponse().setBody("ok")
            }
        }
    }

    @After
    fun tearDown() = campus.close()

    /** Poin 23: jawaban yang tidak terbaca tidak boleh membuat pesan terkirim dua kali. */
    @Test
    fun unreadableAnswerIsNotSentAgain() = runBlocking {
        ajax = { "<html>Terjadi kesalahan</html>" }
        val thrown = runCatching { campus.container.moodleChatScraper.sendMessage(3, "Halo") }.exceptionOrNull()
        assertEquals(1, sends())
        assertTrue(thrown!!.message!!.contains("memastikan pesan sudah terkirim"))
    }

    @Test
    fun rejectedSesskeyIsRetriedBecauseNothingWasSent() = runBlocking {
        var calls = 0
        ajax = {
            if (++calls == 1) """[{"error":true,"exception":{"errorcode":"invalidsesskey","message":"x"}}]"""
            else """[{"error":false,"data":[{"id":9,"useridfrom":5,"text":"<p>Halo<br>Pak</p>","timecreated":100}]}]"""
        }
        val sent = campus.container.moodleChatScraper.sendMessage(3, "Halo")
        assertEquals(2, sends())
        assertEquals("Halo\nPak", sent.textPlain)
    }

    /** Poin 24 */
    @Test
    fun messagesCarryTheSenderName() = runBlocking {
        ajax = { """[{"error":false,"data":{"members":[{"id":8,"fullname":"SITI AMINAH"}],"messages":[{"id":1,"useridfrom":8,"text":"Halo","timecreated":100}]}}]""" }
        assertEquals("SITI AMINAH", campus.container.moodleChatScraper.fetchMessages(3).messages.single().senderName)
    }
}
