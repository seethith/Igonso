package com.igonso.eh.pipeline

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

enum class EhRequestPriority {
    PREFETCH,
    VISIBLE,
}

class EhNetworkPermit(
    private val releaseAction: () -> Unit,
) : AutoCloseable {
    private val released = AtomicBoolean(false)

    override fun close() {
        if (released.compareAndSet(false, true)) releaseAction()
    }
}

/**
 * Quota-friendly event-driven priority network scheduler:
 * - Visible pages (default up to 4 permits) NEVER block behind background prefetch (default 1–2 permits).
 * - Background prefetch immediately yields whenever a visible request is waiting.
 * - Uses event-driven `MutableSharedFlow` wakeup on permit release instead of 12ms busy-polling!
 */
class EhNetworkScheduler(
    totalConcurrency: Int = 6,
    initialBackgroundConcurrency: Int = 2,
    rescueConcurrency: Int = 2,
    private val yieldBackgroundOnVisibleProvider: () -> Boolean = { false },
) {
    private val totalLimiter = EhDynamicLimiter(totalConcurrency.coerceAtLeast(1))
    // Dedicated permit pool for delayed hedged rescue so stalled primaries can NEVER deadlock their own rescue!
    private val rescueLimiter = EhDynamicLimiter(rescueConcurrency.coerceAtLeast(1))
    private val waitingForeground = AtomicInteger()
    private val backgroundLimiter = if (totalConcurrency > 1) {
        EhDynamicLimiter(initialBackgroundConcurrency.coerceIn(1, totalConcurrency - 1))
    } else {
        null
    }
    private val stateChanged = MutableSharedFlow<Unit>(
        replay = 0,
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    fun updateBackgroundLimit(limit: Int) {
        val bg = backgroundLimiter ?: return
        bg.updateLimit(limit.coerceIn(0, (totalLimiter.limit - 1).coerceAtLeast(0)))
        signalWaiters()
    }

    fun notifyPriorityChanged() {
        signalWaiters()
    }

    fun shouldYieldBackground(hasVisibleRequest: Boolean): Boolean =
        waitingForeground.get() > 0 ||
            (hasVisibleRequest && (backgroundLimiter == null || yieldBackgroundOnVisibleProvider()))

    suspend fun acquire(
        isVisible: () -> Boolean,
        hasVisibleRequest: () -> Boolean,
        isRescueRace: Boolean = false,
    ): EhNetworkPermit {
        if (isRescueRace) {
            rescueLimiter.acquire()
            return EhNetworkPermit {
                rescueLimiter.release()
                signalWaiters()
            }
        }
        val bg = backgroundLimiter
        while (true) {
            if (isVisible()) return acquireForegroundPermit()
            if (!shouldYieldBackground(hasVisibleRequest()) && bg?.tryAcquire() != false) {
                if (totalLimiter.tryAcquire()) {
                    if (isVisible()) {
                        bg?.release()
                        signalWaiters()
                        return EhNetworkPermit {
                            totalLimiter.release()
                            signalWaiters()
                        }
                    }
                    if (!shouldYieldBackground(hasVisibleRequest())) {
                        return EhNetworkPermit {
                            totalLimiter.release()
                            bg?.release()
                            signalWaiters()
                        }
                    }
                    totalLimiter.release()
                }
                bg?.release()
            }
            // Event-driven wakeup on permit release / limit change (with 200ms safety net for priority upgrade)
            withTimeoutOrNull(SAFETY_WAKEUP_MS) { stateChanged.first() }
        }
    }

    private suspend fun acquireForegroundPermit(): EhNetworkPermit {
        if (!totalLimiter.tryAcquire()) {
            waitingForeground.incrementAndGet()
            try {
                totalLimiter.acquire()
            } finally {
                waitingForeground.decrementAndGet()
                signalWaiters()
            }
        }
        return EhNetworkPermit {
            totalLimiter.release()
            signalWaiters()
        }
    }

    private fun signalWaiters() {
        stateChanged.tryEmit(Unit)
    }

    private companion object {
        private const val SAFETY_WAKEUP_MS = 200L
    }
}
