package id.polinema.lms.core.security

import android.content.Context
import androidx.credentials.CreatePasswordRequest
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetPasswordOption
import androidx.credentials.PasswordCredential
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

    /** Tawarkan menyimpan NIM + password ke password manager. True bila tersimpan; ditolak/gagal → false. */
    suspend fun offerToSave(context: Context, nim: String, password: String): Boolean {
        if (nim.isBlank() || password.isEmpty()) return false
        return try {
            CredentialManager.create(context).createCredential(context, CreatePasswordRequest(nim, password))
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: CreateCredentialException) {
            // Pengguna menolak atau tidak ada penyedia: tidak masalah.
            false
        }
    }

    /**
     * Minta password tersimpan untuk [nim]. Bila hanya ada satu akun, sistem boleh memilihnya
     * tanpa interaksi (`isAutoSelectAllowed`). Tidak ada/ditolak → null.
     */
    suspend fun request(context: Context, nim: String): String? {
        val request = GetCredentialRequest(listOf(GetPasswordOption(isAutoSelectAllowed = true)))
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
