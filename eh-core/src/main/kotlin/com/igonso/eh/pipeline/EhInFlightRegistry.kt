package com.igonso.eh.pipeline

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class EhVisibleRequestTracker {
    private val count = AtomicInteger()
    val hasVisibleRequest: Boolean get() = count.get() > 0
    fun retain(): Int = count.incrementAndGet()
    fun release(): Int = count.decrementAndGet()
}

typealias EhProgressListener = (bytesRead: Long, contentLength: Long, elapsedMs: Long) -> Unit

class EhLoadHandle internal constructor(
    private val priorityRef: AtomicReference<EhRequestPriority>,
    private val visibleConsumers: AtomicInteger,
    private val visibleTracker: EhVisibleRequestTracker,
    private val statusListeners: CopyOnWriteArrayList<(String) -> Unit>,
    private val lastStatusRef: AtomicReference<String>,
    private val progressListeners: CopyOnWriteArrayList<EhProgressListener>,
    val promotedToVisible: CompletableDeferred<Unit>,
) {
    val priority: EhRequestPriority get() = priorityRef.get()
    val isVisible: Boolean get() = visibleConsumers.get() > 0
    val hasVisibleRequest: Boolean get() = visibleTracker.hasVisibleRequest
    val lastStatus: String get() = lastStatusRef.get()

    fun emitStatus(text: String) {
        if (text.isBlank()) return
        lastStatusRef.set(text)
        statusListeners.forEach { listener ->
            runCatching { listener(text) }
        }
    }

    fun emitProgress(bytesRead: Long, contentLength: Long, elapsedMs: Long) {
        if (progressListeners.isEmpty()) return
        progressListeners.forEach { listener ->
            runCatching { listener(bytesRead, contentLength, elapsedMs) }
        }
    }
}

/**
 * Race-free in-flight request deduplicator with live promotion (`PREFETCH` -> `VISIBLE`),
 * live status listener forwarding/replay, protected offline download consumers, and atomic
 * `ConcurrentHashMap.compute()` lifecycle transitions so:
 * 1. Brand-new VISIBLE / protected entries can NEVER be cancelled before consumers are retained.
 * 2. Incoming VISIBLE callers NEVER join an already-completed or preempted PREFETCH entry.
 * 3. Grace-period cancellation can NEVER race against a new caller re-attaching.
 */
class EhInFlightRegistry<K : Any, V>(
    private val scope: CoroutineScope,
    private val cancellationGraceMs: Long = 350L,
    private val visibleTracker: EhVisibleRequestTracker = EhVisibleRequestTracker(),
    private val onPromotedToVisible: () -> Unit = {},
    private val onVisibleIdle: () -> Unit = {},
) {
    private class Entry<V>(
        val deferred: Deferred<V>,
        val priorityRef: AtomicReference<EhRequestPriority>,
        val visibleConsumers: AtomicInteger,
        val prefetchConsumers: AtomicInteger,
        val protectedConsumers: AtomicInteger,
        val statusListeners: CopyOnWriteArrayList<(String) -> Unit>,
        val lastStatusRef: AtomicReference<String>,
        val progressListeners: CopyOnWriteArrayList<EhProgressListener>,
        val promotedToVisible: CompletableDeferred<Unit>,
    )

    private val entries = ConcurrentHashMap<K, Entry<V>>()

    suspend fun request(
        key: K,
        priority: EhRequestPriority,
        onStatus: ((String) -> Unit)? = null,
        onProgress: EhProgressListener? = null,
        protectedFromPrefetchCancel: Boolean = false,
        bypassExisting: Boolean = false,
        loader: suspend (EhLoadHandle) -> V,
    ): V {
        var displacedOld: Entry<V>? = null
        val selected = entries.compute(key) { _, existing ->
            val reusable = if (bypassExisting) {
                if (existing != null && !existing.deferred.isCompleted &&
                    existing.visibleConsumers.get() <= 0 && existing.protectedConsumers.get() <= 0
                ) {
                    displacedOld = existing
                }
                null
            } else {
                existing?.takeIf { !it.deferred.isCompleted && !it.deferred.isCancelled }
            }
            val target = reusable ?: createEntry(key, loader)
            if (protectedFromPrefetchCancel) target.protectedConsumers.incrementAndGet()
            retain(target, priority)
            target
        }!!
        displacedOld?.deferred?.cancel()

        return try {
            if (onStatus != null) {
                selected.statusListeners.add(onStatus)
                val cachedStatus = selected.lastStatusRef.get()
                if (cachedStatus.isNotBlank()) {
                    runCatching { onStatus(cachedStatus) }
                }
            }
            if (onProgress != null) {
                selected.progressListeners.add(onProgress)
            }
            selected.deferred.start()
            selected.deferred.await()
        } finally {
            if (onStatus != null) {
                selected.statusListeners.remove(onStatus)
            }
            if (onProgress != null) {
                selected.progressListeners.remove(onProgress)
            }
            release(key, selected, priority, protectedFromPrefetchCancel)
        }
    }

    fun cancelPrefetchMatching(predicate: (K) -> Boolean): Int {
        var cancelled = 0
        entries.keys.toList().forEach { key ->
            if (!predicate(key)) return@forEach
            var toCancel: Entry<V>? = null
            entries.computeIfPresent(key) { _, entry ->
                if (entry.visibleConsumers.get() <= 0 && entry.protectedConsumers.get() <= 0) {
                    toCancel = entry
                    null
                } else {
                    entry
                }
            }
            toCancel?.let {
                it.deferred.cancel()
                cancelled++
            }
        }
        return cancelled
    }

    fun cancelAllPrefetch(): Int = cancelPrefetchMatching { true }

    fun activeCount(): Int = entries.size

    private fun createEntry(key: K, loader: suspend (EhLoadHandle) -> V): Entry<V> {
        val priorityRef = AtomicReference(EhRequestPriority.PREFETCH)
        val visibleConsumers = AtomicInteger()
        val prefetchConsumers = AtomicInteger()
        val statusListeners = CopyOnWriteArrayList<(String) -> Unit>()
        val lastStatusRef = AtomicReference("")
        val progressListeners = CopyOnWriteArrayList<EhProgressListener>()
        val promotedToVisible = CompletableDeferred<Unit>()
        val handle = EhLoadHandle(
            priorityRef = priorityRef,
            visibleConsumers = visibleConsumers,
            visibleTracker = visibleTracker,
            statusListeners = statusListeners,
            lastStatusRef = lastStatusRef,
            progressListeners = progressListeners,
            promotedToVisible = promotedToVisible,
        )
        val deferred = scope.async(start = CoroutineStart.LAZY) { loader(handle) }
        val entry = Entry(
            deferred = deferred,
            priorityRef = priorityRef,
            visibleConsumers = visibleConsumers,
            prefetchConsumers = prefetchConsumers,
            protectedConsumers = AtomicInteger(),
            statusListeners = statusListeners,
            lastStatusRef = lastStatusRef,
            progressListeners = progressListeners,
            promotedToVisible = promotedToVisible,
        )
        // Evict completed/failed entries immediately so a new VISIBLE caller never joins a stale failure
        deferred.invokeOnCompletion {
            entries.remove(key, entry)
        }
        return entry
    }

    private fun retain(entry: Entry<V>, priority: EhRequestPriority) {
        if (priority == EhRequestPriority.VISIBLE) {
            val wasPrefetch = entry.visibleConsumers.get() <= 0 && entry.prefetchConsumers.get() > 0
            entry.visibleConsumers.incrementAndGet()
            visibleTracker.retain()
            entry.priorityRef.set(EhRequestPriority.VISIBLE)
            entry.promotedToVisible.complete(Unit)
            if (wasPrefetch) {
                runCatching { onPromotedToVisible() }
            }
        } else {
            entry.prefetchConsumers.incrementAndGet()
            if (entry.visibleConsumers.get() <= 0) {
                entry.priorityRef.set(EhRequestPriority.PREFETCH)
            }
        }
    }

    private fun release(
        key: K,
        entry: Entry<V>,
        priority: EhRequestPriority,
        protectedFromPrefetchCancel: Boolean,
    ) {
        var shouldScheduleGraceCancel = false
        var visibleBecameIdle = false
        entries.compute(key) { _, current ->
            if (protectedFromPrefetchCancel) entry.protectedConsumers.decrementAndGet()
            if (priority == EhRequestPriority.VISIBLE) {
                val remaining = entry.visibleConsumers.decrementAndGet()
                if (visibleTracker.release() <= 0) {
                    visibleBecameIdle = true
                }
                if (remaining <= 0) {
                    entry.priorityRef.set(EhRequestPriority.PREFETCH)
                }
            } else {
                entry.prefetchConsumers.decrementAndGet()
            }

            if (current !== entry) return@compute current
            val noConsumers = entry.visibleConsumers.get() <= 0 &&
                entry.prefetchConsumers.get() <= 0 &&
                entry.protectedConsumers.get() <= 0

            if (entry.deferred.isCompleted) {
                if (noConsumers) null else current
            } else {
                if (noConsumers) shouldScheduleGraceCancel = true
                current
            }
        }
        if (visibleBecameIdle) {
            runCatching { onVisibleIdle() }
        }

        if (shouldScheduleGraceCancel) {
            scope.launch {
                if (cancellationGraceMs > 0L) delay(cancellationGraceMs)
                var toCancel: Entry<V>? = null
                entries.computeIfPresent(key) { _, current ->
                    if (current === entry &&
                        entry.visibleConsumers.get() <= 0 &&
                        entry.prefetchConsumers.get() <= 0 &&
                        entry.protectedConsumers.get() <= 0 &&
                        !entry.deferred.isCompleted
                    ) {
                        toCancel = entry
                        null
                    } else {
                        current
                    }
                }
                toCancel?.deferred?.cancel()
            }
        }
    }
}
