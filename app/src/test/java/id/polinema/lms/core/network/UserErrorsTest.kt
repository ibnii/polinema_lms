package id.polinema.lms.core.network

import id.polinema.lms.core.scraper.MoodleServerBusyException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

class UserErrorsTest {

    @Test
    fun libraryMessagesNeverReachTheUser() {
        val errors = listOf(
            UnknownHostException("Unable to resolve host \"slc.polinema.ac.id\""),
            SocketTimeoutException("timeout"),
            SSLHandshakeException("Chain validation failed"),
            java.io.IOException("unexpected end of stream"),
            NullPointerException("Attempt to invoke virtual method"),
            RuntimeException(UnknownHostException("Unable to resolve host")),
        )
        for (error in errors) {
            val text = UserErrors.message(error, "Gagal memuat.")
            val raw = generateSequence(error as Throwable) { it.cause }.mapNotNull { it.message }
            assertTrue(text, raw.none { it in text } && text.endsWith("."))
        }
    }

    @Test
    fun ownMessagesAreKept() {
        assertEquals("Berkas terlalu besar", UserErrors.message(IllegalStateException("Berkas terlalu besar"), "x"))
        assertTrue(UserErrors.message(SessionExpiredException(), "x").contains("masuk ulang"))
        assertTrue(UserErrors.message(MoodleServerBusyException(503), "x").contains("sibuk"))
        assertTrue(UserErrors.message(UnknownHostException(), "x", server = "GitHub").contains("GitHub"))
    }
}
