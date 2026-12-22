package id.polinema.lms.core.security

import android.content.Context
import android.widget.Toast
import androidx.credentials.CreatePasswordRequest
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetPasswordOption
import androidx.credentials.PasswordCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.GetCredentialException
import kotlinx.coroutines.CancellationException

/**
 * Password SiAkad lewat Android Credential Manager (mis. Google Password Manager).
 * Aplikasi tidak pernah menyimpan password: password manager yang menyimpannya, dan aplikasi hanya
 * memintanya sesaat untuk login ulang ke SiAkad saat sesi di server berakhir.
 *
 * [context] harus Activity, karena Credential Manager menampilkan lembar sistem di atasnya.
 */
object SiakadCredentials {
    private const val SAVE_FAILED_MESSAGE =
        "Password belum tersimpan. Pastikan akun Google sudah masuk di HP ini."

    /**
     * Tawarkan menyimpan NIM + password ke password manager. True bila tersimpan. Penolakan pengguna
     * diam saja; kegagalan (mis. belum ada akun Google di HP) diberi tahu lewat pesan singkat.
     */
    suspend fun offerToSave(context: Context, nim: String, password: String): Boolean {
        if (nim.isBlank() || password.isEmpty()) return false
        return try {
            CredentialManager.create(context).createCredential(context, CreatePasswordRequest(nim, password))
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: CreateCredentialCancellationException) {
            false
        } catch (_: CreateCredentialException) {
            Toast.makeText(context, SAVE_FAILED_MESSAGE, Toast.LENGTH_LONG).show()
            false
        }
    }

    /**
     * Minta password tersimpan untuk [nim] saja, bukan akun lain di password manager. Sistem boleh memilihnya
     * tanpa interaksi (`isAutoSelectAllowed`). Tidak ada/ditolak → null.
     */
    suspend fun request(context: Context, nim: String): String? {
        val request = GetCredentialRequest(listOf(GetPasswordOption(allowedUserIds = setOf(nim.trim()), isAutoSelectAllowed = true)))
        return try {
            val credential = CredentialManager.create(context).getCredential(context, request).credential
            (credential as? PasswordCredential)
                ?.takeIf { it.id.trim() == nim.trim() }
                ?.password
        } catch (e: CancellationException) {
            throw e
        } catch (_: GetCredentialException) {
            null
        }
    }
}
