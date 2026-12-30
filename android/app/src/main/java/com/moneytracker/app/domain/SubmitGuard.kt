package com.moneytracker.app.domain

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Synchronous, thread-safe in-flight submission lock used to ignore duplicate
 * rapid taps while an expense save request is already running.
 */
class SubmitGuard {
    private val inFlight = AtomicBoolean(false)

    val isInFlight: Boolean
        get() = inFlight.get()

    fun tryAcquire(): Boolean = inFlight.compareAndSet(false, true)

    fun release() {
        inFlight.set(false)
    }

    suspend inline fun <T> runExclusive(block: suspend () -> T): T? {
        if (!tryAcquire()) return null
        return try {
            block()
        } finally {
            release()
        }
    }
}
