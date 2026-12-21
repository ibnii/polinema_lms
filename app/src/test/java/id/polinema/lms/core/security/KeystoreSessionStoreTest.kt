package id.polinema.lms.core.security

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import id.polinema.lms.core.model.ThemeMode
import id.polinema.lms.core.model.UserProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Cipher palsu yang tetap memeriksa AAD, supaya nilai tidak bisa dipindah antar-kunci. */
private class FakeCipher : ValueCipher {
    override fun encrypt(plaintext: String, associatedData: String) = "enc[$associatedData]:" + plaintext.reversed()
    override fun decrypt(ciphertext: String, associatedData: String): String? {
        val prefix = "enc[$associatedData]:"
        return if (ciphertext.startsWith(prefix)) ciphertext.removePrefix(prefix).reversed() else null
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class KeystoreSessionStoreTest {
    private lateinit var context: Context
    private val creds = SessionCredentials(
        user = UserProfile("2441", "a@b.c", "A", "TI", "TI 2G"),
        spadaCookie = "S=1",
        moodleSession = "M=2",
        lastAuthEpochMs = 100L,
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("t", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun prefs() = context.getSharedPreferences("t", Context.MODE_PRIVATE)

    @Test
    fun githubDarkThemeRoundTrips() {
        val store = SecureSessionStore(prefs(), FakeCipher())
        store.setThemeMode(ThemeMode.GITHUB_DARK)
        assertEquals(ThemeMode.GITHUB_DARK, SecureSessionStore(prefs(), FakeCipher()).getThemeMode())
    }

    @Test
    fun storesOnlyCiphertextAndRoundTrips() {
        val store = SecureSessionStore(prefs(), FakeCipher())
        store.save(creds)
        store.setThemeMode(ThemeMode.DARK)

        val raw = prefs().getString(SecureSessionStore.KEY_CREDS, null)!!
        assertFalse(raw.contains("M=2"))
        assertEquals(creds, store.load())
        assertEquals(ThemeMode.DARK, store.getThemeMode())

        store.clear()
        assertNull(store.load())
    }

    @Test
    fun sessionIsDecryptedOnceAndFollowsSaveAndClear() {
        SecureSessionStore(prefs(), FakeCipher()).save(creds)
        var decrypts = 0
        val counting = object : ValueCipher {
            private val real = FakeCipher()
            override fun encrypt(plaintext: String, associatedData: String) = real.encrypt(plaintext, associatedData)
            override fun decrypt(ciphertext: String, associatedData: String) =
                real.decrypt(ciphertext, associatedData).also { decrypts++ }
        }
        val store = SecureSessionStore(prefs(), counting)
        repeat(3) { assertEquals(creds, store.load()) }
        assertEquals(1, decrypts)
        val updated = creds.copy(moodleSession = "M=3")
        store.save(updated)
        assertEquals(updated, store.load())
        store.clear()
        assertNull(store.load())
    }

    @Test
    fun valueMovedToAnotherKeyIsRejected() {
        val store = SecureSessionStore(prefs(), FakeCipher())
        store.setThemeMode(ThemeMode.DARK)
        val themeCipher = prefs().getString(SecureSessionStore.KEY_THEME, null)
        prefs().edit().putString(SecureSessionStore.KEY_CREDS, themeCipher).commit()
        assertNull(store.load())
    }

    @Test
    fun migratesLegacyValuesOnceAndDeletesLegacyFile() {
        var reads = 0
        var deleted = false
        val legacy = mapOf(
            SecureSessionStore.KEY_CREDS to SessionCodec.encode(creds),
            SecureSessionStore.KEY_THEME to "DARK",
            "unrelated" to "x",
        )
        val store = SecureSessionStore(prefs(), FakeCipher(), { reads++; legacy }, { deleted = true })

        assertEquals(creds, store.load())
        assertEquals(ThemeMode.DARK, store.getThemeMode())
        assertNull(prefs().getString("unrelated", null))
        assertTrue(deleted)

        val again = SecureSessionStore(prefs(), FakeCipher(), { reads++; legacy }, {})
        assertEquals(creds, again.load())
        assertEquals(1, reads)
    }

    @Test
    fun unreadableLegacyMeansLoggedOutNotCrash() {
        val store = SecureSessionStore(prefs(), FakeCipher(), { error("keystore rusak") }, {})
        assertNull(store.load())
        assertEquals(ThemeMode.LIGHT, store.getThemeMode())
    }
}
