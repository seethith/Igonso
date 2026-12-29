package com.igonso.eh.pipeline

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

/** Dynamically resizable coroutine permit pool (ported from Hitonsee ReaderDynamicLimiter). */
class EhDynamicLimiter(initialLimit: Int) {
    @Volatile
    var limit: Int = initialLimit.coerceAtLeast(0)
        private set

    @Volatile
    private var inUse = 0
    private val availability = MutableStateFlow(0L)

    @Synchronized
    fun updateLimit(newLimit: Int) {
        val updated = newLimit.coerceAtLeast(0)
        if (limit == updated) return
        limit = updated
        availability.value++
    }

    @Synchronized
    fun tryAcquire(): Boolean {
        if (inUse >= limit) return false
        inUse++
        return true
    }

    suspend fun acquire() {
        while (true) {
            val revision = availability.value
            if (tryAcquire()) return
            availability.first { it != revision }
        }
    }

    @Synchronized
    fun release() {
        check(inUse > 0) { "EhDynamicLimiter permit released without acquisition" }
        inUse--
        availability.value++
    }
}
