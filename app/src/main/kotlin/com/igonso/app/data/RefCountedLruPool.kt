package com.igonso.app.data

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Thread-safe bounded LRU pool with reference-counted leases so evicted or cleared native
 * resources (such as Android [android.graphics.BitmapRegionDecoder]) are NEVER recycled while
 * another thread is actively using them.
 *
 * Pure JVM (no Android imports) so concurrent eviction & trim races are 100% unit-testable.
 */
internal class RefCountedLruPool<K : Any, V : Any>(
    private val maxEntries: Int,
    private val isAlive: (V) -> Boolean = { true },
    private val onRecycle: (V) -> Unit,
) {
    init {
        require(maxEntries >= 1) { "maxEntries must be >= 1" }
    }

    internal class Slot<V : Any>(val value: V) {
        var inUse: Int = 0
        var evicted: Boolean = false
        var recycled: Boolean = false
    }

    inner class Lease internal constructor(private val slot: Slot<V>) : AutoCloseable {
        val value: V get() = slot.value
        private val released = AtomicBoolean(false)

        override fun close() {
            if (!released.compareAndSet(false, true)) return
            var toRecycle: V? = null
            synchronized(lock) {
                slot.inUse = (slot.inUse - 1).coerceAtLeast(0)
                if (slot.evicted && slot.inUse == 0 && !slot.recycled) {
                    slot.recycled = true
                    toRecycle = slot.value
                }
            }
            if (toRecycle != null) {
                onRecycle(toRecycle!!)
            }
        }
    }

    private val lock = Any()
    private val map = LinkedHashMap<K, Slot<V>>(maxEntries + 2, 0.75f, true)

    fun acquire(key: K): Lease? {
        var deadToRecycle: V? = null
        val acquired = synchronized(lock) {
            val slot = map[key] ?: return@synchronized null
            if (slot.evicted || slot.recycled || !isAlive(slot.value)) {
                map.remove(key)
                slot.evicted = true
                if (slot.inUse == 0 && !slot.recycled) {
                    slot.recycled = true
                    deadToRecycle = slot.value
                }
                return@synchronized null
            }
            slot.inUse++
            Lease(slot)
        }
        if (deadToRecycle != null) {
            onRecycle(deadToRecycle!!)
        }
        return acquired
    }

    /**
     * Inserts [value] under [key] (if not already present with a live entry) and immediately
     * returns an acquired [Lease]. If a live entry already existed for [key], returns a lease on
     * the existing entry and recycles the redundant [value] safely outside the lock.
     */
    fun putAndAcquire(key: K, value: V): Lease {
        val toRecycleNow = mutableListOf<V>()
        val lease = synchronized(lock) {
            val existing = map[key]
            if (existing != null && !existing.evicted && !existing.recycled && isAlive(existing.value)) {
                existing.inUse++
                if (existing.value !== value) {
                    toRecycleNow += value
                }
                return@synchronized Lease(existing)
            }
            if (existing != null) {
                map.remove(key)
                existing.evicted = true
                if (existing.inUse == 0 && !existing.recycled) {
                    existing.recycled = true
                    toRecycleNow += existing.value
                }
            }
            val slot = Slot(value).apply { inUse = 1 }
            map[key] = slot
            evictOverflowLocked(toRecycleNow)
            Lease(slot)
        }
        toRecycleNow.forEach(onRecycle)
        return lease
    }

    fun clear() {
        val toRecycleNow = mutableListOf<V>()
        synchronized(lock) {
            map.values.forEach { slot ->
                slot.evicted = true
                if (slot.inUse == 0 && !slot.recycled) {
                    slot.recycled = true
                    toRecycleNow += slot.value
                }
            }
            map.clear()
        }
        toRecycleNow.forEach(onRecycle)
    }

    fun removeMatching(predicate: (K) -> Boolean) {
        val toRecycleNow = mutableListOf<V>()
        synchronized(lock) {
            val it = map.entries.iterator()
            while (it.hasNext()) {
                val entry = it.next()
                if (predicate(entry.key)) {
                    val slot = entry.value
                    slot.evicted = true
                    if (slot.inUse == 0 && !slot.recycled) {
                        slot.recycled = true
                        toRecycleNow += slot.value
                    }
                    it.remove()
                }
            }
        }
        toRecycleNow.forEach(onRecycle)
    }

    fun size(): Int = synchronized(lock) { map.size }

    private fun evictOverflowLocked(toRecycleNow: MutableList<V>) {
        val it = map.entries.iterator()
        while (map.size > maxEntries && it.hasNext()) {
            val eldest = it.next().value
            eldest.evicted = true
            if (eldest.inUse == 0 && !eldest.recycled) {
                eldest.recycled = true
                toRecycleNow += eldest.value
            }
            it.remove()
        }
    }
}
