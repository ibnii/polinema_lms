package id.polinema.lms.core.network

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException

/**
 * Retry idempoten untuk gangguan jaringan kampus yang sifatnya sementara.
 *
 * - GET/HEAD: retry pada [SocketTimeoutException] / gagal konek / HTTP 502-504, dengan backoff
 *   eksponensial (menghormati `Retry-After` yang kecil).
 *   Timeout hanya diulang [maxTimeoutRetries] kali karena tiap percobaan sudah menunggu belasan detik.
 * - POST & metode lain: **hanya** retry bila koneksi belum pernah terbentuk ([ConnectException]),
 *   sehingga form/unggahan tidak pernah terkirim dua kali.
 * - Berhenti segera bila call dibatalkan (coroutine dibatalkan).
 */
class TransientRetryInterceptor(
    private val maxRetries: Int = 2,
    private val maxTimeoutRetries: Int = 1,
    private val baseBackoffMs: Long = 400L,
    private val maxRetryAfterMs: Long = 3_000L,
    private val sleeper: (Long) -> Unit = { Thread.sleep(it) },
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val idempotent = request.method == "GET" || request.method == "HEAD"
        var attempt = 0
        var timeouts = 0
        while (true) {
            val response: Response
            try {
                response = chain.proceed(request)
            } catch (e: IOException) {
                val retryable = when {
                    chain.call().isCanceled() -> false
                    e is ConnectException || e is NoRouteToHostException -> true
                    idempotent && e is SocketTimeoutException -> timeouts++ < maxTimeoutRetries
                    else -> false
                }
                if (!retryable || attempt >= maxRetries) throw e
                backoff(chain, attempt++, null)
                continue
            }
            if (idempotent && response.code in RETRYABLE_CODES && attempt < maxRetries && !chain.call().isCanceled()) {
                val retryAfter = response.header("Retry-After")?.trim()?.toLongOrNull()?.times(1000)
                if (retryAfter == null || retryAfter <= maxRetryAfterMs) {
                    response.close()
                    backoff(chain, attempt++, retryAfter)
                    continue
                }
            }
            return response
        }
    }

    private fun backoff(chain: Interceptor.Chain, attempt: Int, retryAfterMs: Long?) {
        val waitMs = retryAfterMs ?: (baseBackoffMs shl attempt)
        try {
            sleeper(waitMs)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw InterruptedIOException("Retry dibatalkan")
        }
        if (chain.call().isCanceled()) throw IOException("Canceled")
    }

    private companion object {
        val RETRYABLE_CODES = setOf(502, 503, 504)
    }
}
