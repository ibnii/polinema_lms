package id.polinema.lms.core.network

import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/** Pengecualian yang pesannya memang ditulis untuk pengguna. Bukan cek nama kelas, karena R8 menggantinya. */
interface HasUserMessage

/**
 * Pesan yang bisa dimengerti pengguna. Pesan bawaan pustaka ("Unable to resolve host …") tidak
 * pernah ditampilkan; pesan buatan aplikasi sendiri dipakai apa adanya.
 */
object UserErrors {
    /** @param server nama server untuk pengguna, mis. "GitHub" saat mengecek pembaruan. */
    fun message(error: Throwable, fallback: String, server: String = "server kampus"): String {
        if (error is HasUserMessage) return error.message ?: fallback
        val network = generateSequence(error) { it.cause }.take(5).filterIsInstance<IOException>().firstOrNull()
        return when (network) {
            // `error("…")` di aplikasi ini selalu ditulis untuk pengguna.
            null -> error.message?.takeIf { it.isNotBlank() && error.javaClass == IllegalStateException::class.java } ?: fallback
            is UnknownHostException, is ConnectException, is NoRouteToHostException ->
                "Tidak bisa terhubung ke $server. Periksa koneksi internet lalu coba lagi."
            is InterruptedIOException ->
                "${server.replaceFirstChar(Char::uppercase)} terlalu lama merespons. Coba lagi sebentar lagi."
            is SSLException ->
                "Koneksi aman ke $server gagal. Periksa tanggal dan jam di HP, lalu coba lagi."
            else -> "Koneksi ke $server terputus. Coba lagi."
        }
    }
}
