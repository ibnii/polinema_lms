package id.polinema.lms.core.network

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RequestPriorityTest {
    private val priority = RequestPriority(maxYieldMs = 1_000)

    @Test
    fun backgroundWaitsForUserRequest() = runTest {
        val userDone = CompletableDeferred<Unit>()
        var started = false
        val user = launch { priority.foreground { userDone.await() } }
        runCurrent()
        launch { priority.background { started = true } }
        runCurrent()
        assertFalse(started)
        userDone.complete(Unit)
        user.join()
        runCurrent()
        assertTrue(started)
    }

    @Test
    fun backgroundIsNeverHeldForever() = runTest {
        val user = launch { priority.foreground { CompletableDeferred<Unit>().await() } }
        runCurrent()
        var started = false
        launch { priority.background { started = true } }
        advanceTimeBy(1_100)
        assertTrue(started)
        user.cancel()
    }

    @Test
    fun requestsInsideBackgroundDoNotBlockOtherBackgroundWork() = runTest {
        val gate = CompletableDeferred<Unit>()
        val order = mutableListOf<String>()
        launch { priority.background { priority.foreground { gate.await(); order += "a" } } }
        runCurrent()
        launch { priority.background { order += "b" } }
        runCurrent()
        assertEquals(listOf("b"), order)
        gate.complete(Unit)
    }
}
