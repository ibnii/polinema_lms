package id.polinema.lms.core.domain

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay

/**
 * Pembatas konkurensi adaptif (AIMD) untuk request ke `lmsslc.polinema.ac.id`.
 *
 * - Paling banyak [currentLimit] request berjalan bersamaan; antrean dilayani FIFO sehingga urutan
 *   prioritas (deadline terdekat dulu) dipertahankan.
 * - Setiap mulai request diberi jarak minimal [minSpacingMs] + penalti agar server kampus tidak
 *   menerima ledakan request sekaligus.
 * - [onThrottled] (timeout / HTTP 429/5xx) memotong batas jadi setengah dan menambah penalti jeda;
 *   [onSuccess] beruntun menaikkan batas satu per satu sampai [maxPermits].
 */
class AdaptiveConcurrencyLimiter(
    initialPermits: Int = 4,
    private val minPermits: Int = 1,
    private val maxPermits: Int = 6,
    private val minSpacingMs: Long = 120L,
    private val successesToGrow: Int = 3,
    private val maxPenaltyMs: Long = 4_000L,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val lock = Any()
    private var limit = initialPermits.coerceIn(minPermits, maxPermits)
    private var inFlight = 0
    private var successStreak = 0
    private var penaltyMs = 0L
    private var nextStartAtMs = 0L
    private val waiters = ArrayDeque<CompletableDeferred<Unit>>()

    val currentLimit: Int get() = synchronized(lock) { limit }
    val currentPenaltyMs: Long get() = synchronized(lock) { penaltyMs }

    suspend fun <T> withPermit(block: suspend () -> T): T {
        acquire()
        try {
            return block()
        } finally {
            release()
        }
    }

    fun onSuccess() {
        synchronized(lock) {
            penaltyMs = if (penaltyMs < 50L) 0L else penaltyMs / 2
            successStreak++
            if (successStreak >= successesToGrow && limit < maxPermits) {
                limit++
                successStreak = 0
                wakeAvailableLocked()
            }
        }
    }

    fun onThrottled() {
        synchronized(lock) {
            successStreak = 0
            limit = (limit / 2).coerceAtLeast(minPermits)
            penaltyMs = if (penaltyMs == 0L) 500L else (penaltyMs * 2).coerceAtMost(maxPenaltyMs)
        }
    }

    private suspend fun acquire() {
        val waiter: CompletableDeferred<Unit>?
        synchronized(lock) {
            if (inFlight < limit && waiters.isEmpty()) {
                inFlight++
                waiter = null
            } else {
                waiter = CompletableDeferred()
                waiters.addLast(waiter)
            }
        }
        if (waiter != null) {
            try {
                // Slot diserahkan langsung oleh release() (inFlight sudah dinaikkan) sehingga FIFO terjaga.
                waiter.await()
            } catch (e: CancellationException) {
                val granted = synchronized(lock) {
                    waiters.remove(waiter)
                    waiter.isCompleted
                }
                if (granted) release()
                throw e
            }
        }
        val waitMs = synchronized(lock) {
            val now = clock()
            val startAt = maxOf(now, nextStartAtMs)
            nextStartAtMs = startAt + minSpacingMs + penaltyMs
            startAt - now
        }
        if (waitMs > 0) {
            try {
                delay(waitMs)
            } catch (e: CancellationException) {
                release()
                throw e
            }
        }
    }

    private fun release() {
        synchronized(lock) {
            inFlight = (inFlight - 1).coerceAtLeast(0)
            wakeAvailableLocked()
        }
    }

    private fun wakeAvailableLocked() {
        var slots = limit - inFlight
        while (slots > 0 && waiters.isNotEmpty()) {
            inFlight++
            waiters.removeFirst().complete(Unit)
            slots--
        }
    }

}
