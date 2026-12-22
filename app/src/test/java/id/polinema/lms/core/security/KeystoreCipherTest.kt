package id.polinema.lms.core.security

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.InvalidKeyException
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class KeystoreCipherTest {

    private class Keys(private var broken: Boolean) : SecretKeySource {
        var resets = 0
        private var seed = 1
        override fun loadOrCreate(): SecretKey {
            if (broken) throw InvalidKeyException("Keystore operation failed")
            return SecretKeySpec(ByteArray(32) { seed.toByte() }, "AES")
        }
        override fun reset() {
            resets++
            seed++
            broken = false
        }
    }

    /** Poin 55 */
    @Test
    fun brokenKeyIsReplacedInsteadOfCrashing() {
        val keys = Keys(broken = true)
        val cipher = KeystoreCipher(keys)
        assertNull(cipher.decrypt("AAAA", "k"))
        assertEquals("membaca tidak boleh membuang kunci", 0, keys.resets)
        val sealed = cipher.encrypt("rahasia", "k")
        assertEquals(1, keys.resets)
        assertEquals("rahasia", cipher.decrypt(sealed, "k"))
        assertNull(cipher.decrypt(sealed, "kunci lain"))
    }
}
