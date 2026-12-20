package id.polinema.lms.core.security

import id.polinema.lms.core.model.ThemeMode
import id.polinema.lms.core.model.UserProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class SecureSessionStoreTest {

    @Test
    fun serializedCredentialsNeverContainPasswordField() {
        val creds = SessionCredentials(
            user = UserProfile(
                nim = "244107020001",
                email = "244107020001@polinema.ac.id",
                name = "BUDI SANTOSO",
                prodi = "D-IV Teknik Informatika",
                classCode = "TI 2G",
            ),
            spadaCookie = "POLIMASPADA=abc",
            moodleSession = "MoodleSession=def",
            lastAuthEpochMs = 1_700_000_000_000L,
        )
        val encoded = SessionCodec.encode(creds)
        assertFalse(encoded.contains("password", ignoreCase = true))
        val decoded = SessionCodec.decode(encoded)
        assertEquals(creds, decoded)
    }

    @Test
    fun inMemoryStoreRoundTripsAndClearsCleanly() {
        val store = InMemorySessionStore()
        assertNull(store.load())
        val creds = SessionCredentials(
            user = UserProfile("2441", "a@b.c", "A", "TI", "TI 2G"),
            spadaCookie = "S=1",
            moodleSession = "M=2",
            lastAuthEpochMs = 100L,
        )
        store.save(creds)
        assertEquals(creds, store.load())
        store.setThemeMode(ThemeMode.DARK)
        assertEquals(ThemeMode.DARK, store.getThemeMode())
        store.clear()
        assertNull(store.load())
    }
}
