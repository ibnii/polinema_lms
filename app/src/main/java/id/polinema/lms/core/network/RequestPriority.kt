package id.polinema.lms.core.network

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * Mendahulukan halaman yang dibuka pengguna di atas verifikasi tugas di latar. Moodle dapat melayani
 * permintaan dari satu sesi secara bergantian, jadi verifikasi baru menunggu sampai tidak ada
 * permintaan pengguna yang berjalan, paling lama [maxYieldMs] supaya tidak pernah tertahan terus.
 */
class RequestPriority(private val maxYieldMs: Long = 10_000L) {
    private val foregroundCount = MutableStateFlow(0)

    /** Jalankan permintaan pengguna. Di dalam [background] tidak dihitung sebagai milik pengguna. */
    suspend fun <T> foreground(block: suspend () -> T): T {
        if (currentCoroutineContext()[BackgroundMarker] != null) return block()
        foregroundCount.update { it + 1 }
        try {
            return block()
        } finally {
            foregroundCount.update { it - 1 }
        }
    }

    suspend fun <T> background(block: suspend () -> T): T {
        withTimeoutOrNull(maxYieldMs) { foregroundCount.first { it == 0 } }
        return withContext(BackgroundMarker()) { block() }
    }

    private class BackgroundMarker : AbstractCoroutineContextElement(BackgroundMarker) {
        companion object : CoroutineContext.Key<BackgroundMarker>
    }
}
