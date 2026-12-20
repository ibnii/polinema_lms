package id.polinema.lms.core.domain

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class AdaptiveConcurrencyLimiterTest {

    @Test
    fun neverExceedsLimitAndPreservesFifoOrder() = runTest {
        val limiter = AdaptiveConcurrencyLimiter(initialPermits = 3, maxPermits = 3, minSpacingMs = 0, clock = { testScheduler.currentTime })
        val inFlight = AtomicInteger(0)
        var peak = 0
        val started = mutableListOf<Int>()
        (0 until 10).map { i ->
            async {
                limiter.withPermit {
                    synchronized(started) { started += i }
                    val now = inFlight.incrementAndGet()
                    peak = maxOf(peak, now)
                    delay(100)
                    inFlight.decrementAndGet()
                }
            }
        }.awaitAll()
        assertEquals(3, peak)
        assertEquals((0 until 10).toList(), started)
    }

    @Test
    fun throttlingHalvesLimitAndSuccessStreakGrowsItBack() {
        val limiter = AdaptiveConcurrencyLimiter(initialPermits = 4, maxPermits = 6, successesToGrow = 2)
        limiter.onThrottled()
        assertEquals(2, limiter.currentLimit)
        assertEquals(500L, limiter.currentPenaltyMs)
        limiter.onThrottled()
        limiter.onThrottled()
        assertEquals(1, limiter.currentLimit)
        assertEquals(2_000L, limiter.currentPenaltyMs)
        repeat(4) { limiter.onSuccess() }
        assertEquals(3, limiter.currentLimit)
        assertTrue(limiter.currentPenaltyMs < 2_000L)
    }

    @Test
    fun spacesRequestStartsByMinimumInterval() = runTest {
        val limiter = AdaptiveConcurrencyLimiter(initialPermits = 4, minSpacingMs = 200, clock = { testScheduler.currentTime })
        val starts = mutableListOf<Long>()
        (0 until 3).map { async { limiter.withPermit { starts += testScheduler.currentTime } } }.awaitAll()
        assertEquals(listOf(0L, 200L, 400L), starts)
    }

    @Test
    fun cancelledWaiterDoesNotLeakPermit() = runTest {
        val limiter = AdaptiveConcurrencyLimiter(initialPermits = 1, maxPermits = 1, minSpacingMs = 0, clock = { testScheduler.currentTime })
        val holder = launch { limiter.withPermit { delay(1_000) } }
        val waiter = launch { limiter.withPermit { } }
        advanceUntilIdle().also { }
        waiter.cancel()
        holder.join()
        var ran = false
        limiter.withPermit { ran = true }
        assertTrue(ran)
    }
}
