package com.moneytracker.app

import com.moneytracker.app.domain.SubmitGuard
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubmitGuardTest {

    @Test(timeout = 10_000)
    fun rapidConcurrentAttemptsOnlyAcquireOnce() = runBlocking {
        val guard = SubmitGuard()
        val gate = CompletableDeferred<Unit>()
        var executions = 0

        val first = async(start = CoroutineStart.UNDISPATCHED) {
            guard.runExclusive {
                executions += 1
                gate.await()
                "saved"
            }
        }

        assertTrue(guard.isInFlight)

        val duplicate1 = guard.runExclusive {
            executions += 1
            "dup1"
        }
        val duplicate2 = guard.runExclusive {
            executions += 1
            "dup2"
        }

        assertNull(duplicate1)
        assertNull(duplicate2)
        assertEquals(1, executions)

        gate.complete(Unit)
        assertEquals("saved", first.await())
        assertFalse(guard.isInFlight)

        val next = guard.runExclusive {
            executions += 1
            "second"
        }
        assertEquals("second", next)
        assertEquals(2, executions)
    }

    @Test(timeout = 10_000)
    fun releasesGuardWhenBlockThrows() = runBlocking {
        val guard = SubmitGuard()
        var threw = false
        try {
            guard.runExclusive {
                throw IllegalStateException("network failure")
            }
        } catch (_: IllegalStateException) {
            threw = true
        }

        assertTrue(threw)
        assertFalse(guard.isInFlight)
        assertTrue(guard.tryAcquire())
        guard.release()
        assertFalse(guard.isInFlight)
    }
}
