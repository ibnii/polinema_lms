package id.polinema.lms.core.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Enkripsi terautentikasi untuk nilai kecil (string), dengan data terkait (AAD) = nama kunci. */
interface ValueCipher {
    fun encrypt(plaintext: String, associatedData: String): String

    /** @return null bila ciphertext rusak, dipindah dari kunci lain, atau kunci enkripsi hilang. */
    fun decrypt(ciphertext: String, associatedData: String): String?
}

/**
 * AES-256-GCM dengan kunci di Android Keystore (tidak bisa diekspor dari perangkat). Format:
 * Base64(IV 12 byte ‖ ciphertext+tag). Pengganti `EncryptedSharedPreferences` yang sudah deprecated.
 */
class KeystoreCipher(private val keys: SecretKeySource = AndroidKeystoreKey()) : ValueCipher {

    @Volatile
    private var cachedKey: SecretKey? = null

    private fun key(): SecretKey = cachedKey ?: synchronized(this) {
        cachedKey ?: keys.loadOrCreate().also { cachedKey = it }
    }

    /**
     * Kunci bisa rusak setelah pembaruan sistem atau pemulihan HP. Data lama memang tidak bisa dibaca
     * lagi, jadi kuncinya diganti dan pengguna cukup masuk ulang.
     */
    override fun encrypt(plaintext: String, associatedData: String): String = try {
        seal(plaintext, associatedData)
    } catch (_: Exception) {
        synchronized(this) {
            cachedKey = null
            keys.reset()
        }
        seal(plaintext, associatedData)
    }

    private fun seal(plaintext: String, associatedData: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(associatedData.toByteArray())
        val sealed = cipher.doFinal(plaintext.toByteArray())
        return Base64.encodeToString(cipher.iv + sealed, Base64.NO_WRAP)
    }

    override fun decrypt(ciphertext: String, associatedData: String): String? = runCatching {
        val raw = Base64.decode(ciphertext, Base64.NO_WRAP)
        if (raw.size <= IV_BYTES) return null
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, raw, 0, IV_BYTES))
        cipher.updateAAD(associatedData.toByteArray())
        String(cipher.doFinal(raw, IV_BYTES, raw.size - IV_BYTES))
    }.getOrNull()

    private companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}

/** Asal kunci enkripsi; dipisah supaya perilaku saat kunci rusak bisa diuji. */
interface SecretKeySource {
    fun loadOrCreate(): SecretKey
    fun reset()
}

class AndroidKeystoreKey(private val alias: String = DEFAULT_ALIAS) : SecretKeySource {

    private fun store(): KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    override fun reset() = store().deleteEntry(alias)

    override fun loadOrCreate(): SecretKey {
        (store().getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val DEFAULT_ALIAS = "polinema_session_key_v2"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
    }
}
