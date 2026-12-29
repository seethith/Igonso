package com.igonso.eh.network

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.igonso.eh.model.HathNodeStats
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

data class HathClusterStats(
    val clusterKey: String,
    val successCount: Int,
    val failureCount: Int,
    val stallCount: Int,
    val cooledDownUntilMs: Long,
) {
    fun isCooledDown(nowMs: Long): Boolean = cooledDownUntilMs > nowMs
    /** True when the cluster only experiences low throughput (alive!) rather than hard TCP/TLS failures. */
    val isSlowAliveOnly: Boolean get() = stallCount > 0 && failureCount <= 1
}

/**
 * Multi-layer H@H node health & adaptive blacklist registry:
 * 1. Exact `host:port` node stats (EWMA TTFB, throughput KB/s, cooldown)
 * 2. H@H **Cluster suffix** tracking (`*.ptlgbgdifuha.hath.network` -> `ptlgbgdifuha.hath.network`):
 *    if an entire ISP/ASN cluster repeatedly fails/stalls with near-zero successes, automatically
 *    cools down the whole cluster for 5 minutes so other pages skip it in 0ms!
 * 3. H@H **Client ID** tracking (the numeric prefix before `-` in `nl` tokens like `52895-499542`):
 *    once Client ID `52895` fails on one page, other pages assigned the same Client ID immediately
 *    bypass it via `?nl=` without wasting another connection!
 */
class HathNodeHealthRegistry(
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val onStateChanged: (() -> Unit)? = null,
) {
    private class MutableStats(
        val nodeKey: String,
        var successCount: Int = 0,
        var failureCount: Int = 0,
        var stallCount: Int = 0,
        var consecutiveErrors: Int = 0,
        var ewmaTtfbMs: Double = 0.0,
        var ewmaBytesPerSec: Double = 0.0,
        var cooledDownUntilMs: Long = 0L,
    )

    private class MutableCluster(
        val clusterKey: String,
        var successCount: Int = 0,
        var failureCount: Int = 0,
        var stallCount: Int = 0,
        var consecutiveErrors: Int = 0,
        var cooledDownUntilMs: Long = 0L,
    )

    private val nodes = ConcurrentHashMap<String, MutableStats>()
    private val clusters = ConcurrentHashMap<String, MutableCluster>()
    private val cooledClientIds = ConcurrentHashMap<String, Long>()
    private val clientIdFailureCounts = ConcurrentHashMap<String, Int>()
    private val lastPersistNotifyMs = AtomicLong(0L)

    private fun notifyChanged() {
        val cb = onStateChanged ?: return
        val now = nowMillis()
        val prev = lastPersistNotifyMs.get()
        if (now - prev >= 1_500L && lastPersistNotifyMs.compareAndSet(prev, now)) {
            runCatching { cb() }
        }
    }

    /**
     * Exports cooled clusters, failed Client IDs, and top node health to JSON so the app remembers
     * dead ISP clusters (like `*.ptlgbgdifuha.hath.network`) across restarts (up to 12 hours TTL)!
     */
    fun exportPersistentJson(gson: Gson = Gson()): String {
        val now = nowMillis()
        val root = JsonObject()
        root.addProperty("savedAtMs", now)

        val clusterArr = JsonArray()
        clusters.values.forEach { c ->
            synchronized(c) {
                if (c.cooledDownUntilMs > now || (c.failureCount + c.stallCount) >= 2) {
                    clusterArr.add(JsonObject().apply {
                        addProperty("key", c.clusterKey)
                        addProperty("ok", c.successCount)
                        addProperty("fail", c.failureCount)
                        addProperty("stall", c.stallCount)
                        addProperty("until", c.cooledDownUntilMs)
                    })
                }
            }
        }
        root.add("clusters", clusterArr)

        val idObj = JsonObject()
        cooledClientIds.forEach { (id, until) ->
            if (until > now) idObj.addProperty(id, until)
        }
        root.add("clientIds", idObj)
        return gson.toJson(root)
    }

    fun importPersistentJson(json: String, gson: Gson = Gson()): Int {
        if (json.isBlank()) return 0
        val now = nowMillis()
        val root = runCatching { gson.fromJson(json, JsonObject::class.java) }.getOrNull() ?: return 0
        var imported = 0
        root.get("clusters")?.takeIf { it.isJsonArray }?.asJsonArray?.forEach { el ->
            if (!el.isJsonObject) return@forEach
            val obj = el.asJsonObject
            val key = runCatching { obj.get("key")?.takeIf { it.isJsonPrimitive }?.asString }.getOrNull().orEmpty()
            val until = runCatching { obj.get("until")?.takeIf { it.isJsonPrimitive }?.asLong ?: 0L }.getOrDefault(0L)
            if (key.isNotBlank() && until > now) {
                val cappedUntil = until.coerceAtMost(now + PERSISTED_CLUSTER_TTL_MS)
                clusters[key] = MutableCluster(
                    clusterKey = key,
                    successCount = runCatching { obj.get("ok")?.takeIf { it.isJsonPrimitive }?.asInt ?: 0 }.getOrDefault(0),
                    failureCount = runCatching { obj.get("fail")?.takeIf { it.isJsonPrimitive }?.asInt ?: 0 }.getOrDefault(0),
                    stallCount = runCatching { obj.get("stall")?.takeIf { it.isJsonPrimitive }?.asInt ?: 0 }.getOrDefault(0),
                    consecutiveErrors = 3,
                    cooledDownUntilMs = cappedUntil,
                )
                imported++
            }
        }
        root.get("clientIds")?.takeIf { it.isJsonObject }?.asJsonObject?.entrySet()?.forEach { (id, v) ->
            val until = runCatching { v.takeIf { it.isJsonPrimitive }?.asLong ?: 0L }.getOrDefault(0L)
            if (id.isNotBlank() && until > now) {
                cooledClientIds[id] = until.coerceAtMost(now + PERSISTED_CLIENT_ID_TTL_MS)
                imported++
            }
        }
        return imported
    }

    fun nodeKeyFor(url: String): String {
        val parsed = url.toHttpUrlOrNull() ?: return url
        return "${parsed.host}:${parsed.port}"
    }

    /** Extracts `ptlgbgdifuha.hath.network` from `shnsfhl.ptlgbgdifuha.hath.network`. */
    fun clusterKeyFor(url: String): String? {
        val host = url.toHttpUrlOrNull()?.host?.lowercase() ?: return null
        if (!host.endsWith(".hath.network")) return null
        val parts = host.split('.')
        return if (parts.size >= 4) parts.takeLast(3).joinToString(".") else null
    }

    /** Extracts H@H Client ID (`"52895"`) from E-Hentai `nl` token (`"52895-499542"`). */
    fun clientIdFromNl(nl: String?): String? {
        if (nl.isNullOrBlank()) return null
        val prefix = nl.substringBefore('-').trim()
        return prefix.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
    }

    fun isCooledDown(url: String, reloadNl: String? = null): Boolean {
        val host = url.toHttpUrlOrNull()?.host.orEmpty()
        // NEVER blacklist E-Hentai's official 3-part European sprite CDN hosts!
        if (EhBuiltinHosts.isOfficialSpriteHathCdn(host)) return false
        val now = nowMillis()
        // 1. Exact node check
        val key = nodeKeyFor(url)
        val entry = nodes[key]
        if (entry != null && synchronized(entry) { entry.cooledDownUntilMs > now }) {
            return true
        }
        // 2. H@H Client ID check
        val clientId = clientIdFromNl(reloadNl)
        if (clientId != null) {
            val until = cooledClientIds[clientId] ?: 0L
            if (until > now) return true
        }
        // 3. Cluster-level dead-zone check (e.g. ptlgbgdifuha.hath.network)
        val clusterKey = clusterKeyFor(url)
        if (clusterKey != null) {
            val c = clusters[clusterKey]
            if (c != null && synchronized(c) { c.cooledDownUntilMs > now }) {
                return true
            }
        }
        return false
    }

    /**
     * Distinguishes genuinely dead TCP/TLS blackhole clusters (e.g. `ptlgbgdifuha` 0/189) from
     * slow-but-alive clusters (e.g. `bqlsmbxfnjgt` `fail=1, stall=24`) or transient Client ID hits.
     * Used when E-Hentai's regional pool cycles so we rescue from slow-alive nodes instead of aborting!
     */
    fun isHardDeadClusterOrNode(url: String, reloadNl: String? = null): Boolean {
        val host = url.toHttpUrlOrNull()?.host.orEmpty()
        if (EhBuiltinHosts.isOfficialSpriteHathCdn(host)) return false
        val now = nowMillis()
        val clusterKey = clusterKeyFor(url)
        if (clusterKey != null) {
            val c = clusters[clusterKey]
            if (c != null) {
                val hardDead = synchronized(c) {
                    c.cooledDownUntilMs > now &&
                        c.successCount == 0 &&
                        c.failureCount >= CLUSTER_ZERO_OK_THRESHOLD &&
                        c.failureCount > c.stallCount * 2
                }
                if (hardDead) return true
            }
        }
        val key = nodeKeyFor(url)
        val entry = nodes[key]
        if (entry != null) {
            val nodeHardDead = synchronized(entry) {
                entry.cooledDownUntilMs > now &&
                    entry.successCount == 0 &&
                    entry.failureCount >= 3 &&
                    entry.failureCount > entry.stallCount * 2
            }
            if (nodeHardDead) return true
        }
        return false
    }

    fun recordSuccess(url: String, ttfbMs: Long, bytes: Long, bodyMillis: Long, reloadNl: String? = null) {
        val key = nodeKeyFor(url)
        val entry = nodes.computeIfAbsent(key) { MutableStats(key) }
        val throughput = if (bodyMillis > 0L) (bytes * 1_000.0) / bodyMillis else bytes * 1_000.0
        synchronized(entry) {
            entry.successCount++
            entry.consecutiveErrors = 0
            entry.cooledDownUntilMs = 0L
            entry.ewmaTtfbMs = if (entry.ewmaTtfbMs <= 0.0) {
                ttfbMs.toDouble()
            } else {
                EWMA_ALPHA * ttfbMs + (1.0 - EWMA_ALPHA) * entry.ewmaTtfbMs
            }
            if (bytes >= 8_192L) {
                entry.ewmaBytesPerSec = if (entry.ewmaBytesPerSec <= 0.0) {
                    throughput
                } else {
                    EWMA_ALPHA * throughput + (1.0 - EWMA_ALPHA) * entry.ewmaBytesPerSec
                }
            }
        }
        var unblacklisted = false
        clientIdFromNl(reloadNl)?.let {
            if (cooledClientIds.remove(it) != null) unblacklisted = true
            clientIdFailureCounts.remove(it)
        }
        clusterKeyFor(url)?.let { ck ->
            val c = clusters.computeIfAbsent(ck) { MutableCluster(ck) }
            synchronized(c) {
                c.successCount++
                c.consecutiveErrors = 0
                if (c.cooledDownUntilMs > 0L) unblacklisted = true
                c.cooledDownUntilMs = 0L
            }
        }
        if (unblacklisted) notifyChanged()
    }

    fun recordBodyStall(url: String, observedBytesPerSec: Long, reloadNl: String? = null) {
        val key = nodeKeyFor(url)
        val entry = nodes.computeIfAbsent(key) { MutableStats(key) }
        val now = nowMillis()
        synchronized(entry) {
            entry.stallCount++
            entry.consecutiveErrors++
            entry.ewmaBytesPerSec = observedBytesPerSec.toDouble()
            val cooldownMs = STALL_BASE_COOLDOWN_MS * entry.consecutiveErrors.coerceAtMost(4)
            entry.cooledDownUntilMs = maxOf(entry.cooledDownUntilMs, now + cooldownMs)
        }
        clientIdFromNl(reloadNl)?.let { id ->
            // Body-stall is a slow-but-alive node: apply short 4-min cooldown instead of 6h persistence!
            cooledClientIds.merge(id, now + CLIENT_ID_COOLDOWN_MS, ::maxOf)
        }
        recordClusterError(url, isStall = true, now = now)
    }

    fun recordFailure(url: String, isQuota509: Boolean = false, reloadNl: String? = null) {
        val host = url.toHttpUrlOrNull()?.host.orEmpty()
        if (EhBuiltinHosts.isOfficialSpriteHathCdn(host)) return
        val key = nodeKeyFor(url)
        val entry = nodes.computeIfAbsent(key) { MutableStats(key) }
        val now = nowMillis()
        synchronized(entry) {
            entry.failureCount++
            entry.consecutiveErrors++
            val cooldownMs = if (isQuota509) {
                QUOTA_509_COOLDOWN_MS
            } else {
                FAILURE_BASE_COOLDOWN_MS * (1L shl (entry.consecutiveErrors - 1).coerceAtMost(3))
            }
            entry.cooledDownUntilMs = maxOf(entry.cooledDownUntilMs, now + cooldownMs)
        }
        clientIdFromNl(reloadNl)?.let { id ->
            val fails = clientIdFailureCounts.merge(id, 1, Int::plus) ?: 1
            val idCooldownMs = when {
                isQuota509 -> QUOTA_509_COOLDOWN_MS
                fails == 1 -> CLIENT_ID_COOLDOWN_MS
                fails == 2 -> CLIENT_ID_ESCALATED_COOLDOWN_MS
                else -> PERSISTED_CLIENT_ID_TTL_MS
            }
            cooledClientIds.merge(id, now + idCooldownMs, ::maxOf)
            if (fails >= 3) notifyChanged()
        }
        if (!isQuota509) {
            recordClusterError(url, isStall = false, now = now)
        }
    }

    private fun recordClusterError(url: String, isStall: Boolean, now: Long) {
        val ck = clusterKeyFor(url) ?: return
        val c = clusters.computeIfAbsent(ck) { MutableCluster(ck) }
        synchronized(c) {
            if (isStall) c.stallCount++ else c.failureCount++
            c.consecutiveErrors++
            val totalErrors = c.failureCount + c.stallCount
            val total = totalErrors + c.successCount
            val isHardDead = c.successCount == 0 &&
                c.failureCount >= CLUSTER_ZERO_OK_THRESHOLD &&
                c.failureCount > c.stallCount * 2
            val shouldCooldown = (c.successCount == 0 && totalErrors >= CLUSTER_ZERO_OK_THRESHOLD) ||
                (total >= 5 && totalErrors.toDouble() / total >= 0.85 && c.consecutiveErrors >= 3)
            if (shouldCooldown) {
                val ttlMs = if (isHardDead) {
                    if (c.failureCount >= 6) PERSISTED_CLUSTER_TTL_MS else HARD_DEAD_CLUSTER_COOLDOWN_MS
                } else {
                    // Slow-alive or mixed clusters get a short 5-min cooldown instead of 12h blackhole!
                    CLUSTER_COOLDOWN_MS
                }
                c.cooledDownUntilMs = maxOf(c.cooledDownUntilMs, now + ttlMs)
                if (isHardDead) notifyChanged()
            }
        }
    }

    fun cooledClustersSnapshot(): List<HathClusterStats> {
        val now = nowMillis()
        return clusters.values.map { c ->
            synchronized(c) {
                HathClusterStats(
                    clusterKey = c.clusterKey,
                    successCount = c.successCount,
                    failureCount = c.failureCount,
                    stallCount = c.stallCount,
                    cooledDownUntilMs = c.cooledDownUntilMs,
                )
            }
        }.filter { it.isCooledDown(now) || (it.failureCount + it.stallCount) >= 2 }
            .sortedByDescending { it.failureCount + it.stallCount }
    }

    fun activeCooledClientIdsCount(): Int {
        val now = nowMillis()
        return cooledClientIds.values.count { it > now }
    }

    fun snapshot(): List<HathNodeStats> = nodes.values.map { entry ->
        synchronized(entry) {
            HathNodeStats(
                nodeKey = entry.nodeKey,
                successCount = entry.successCount,
                failureCount = entry.failureCount,
                stallCount = entry.stallCount,
                ewmaTtfbMs = entry.ewmaTtfbMs,
                ewmaBytesPerSec = entry.ewmaBytesPerSec,
                cooledDownUntilMs = entry.cooledDownUntilMs,
            )
        }
    }.sortedWith(
        compareByDescending<HathNodeStats> { it.successCount + it.failureCount + it.stallCount }
            .thenBy { it.ewmaTtfbMs }
    )

    fun clear() {
        nodes.clear()
        clusters.clear()
        cooledClientIds.clear()
        clientIdFailureCounts.clear()
    }

    private companion object {
        private const val EWMA_ALPHA = 0.35
        private const val STALL_BASE_COOLDOWN_MS = 120_000L
        private const val FAILURE_BASE_COOLDOWN_MS = 90_000L
        private const val QUOTA_509_COOLDOWN_MS = 300_000L
        private const val CLIENT_ID_COOLDOWN_MS = 240_000L // 4m for transient/stall
        private const val CLIENT_ID_ESCALATED_COOLDOWN_MS = 15L * 60L * 1_000L // 15m on 2nd failure
        private const val CLUSTER_COOLDOWN_MS = 300_000L // 5m for slow-alive/mixed clusters
        private const val HARD_DEAD_CLUSTER_COOLDOWN_MS = 2L * 60L * 60L * 1_000L // 2h for hard-dead clusters
        private const val PERSISTED_CLUSTER_TTL_MS = 4L * 60L * 60L * 1_000L // max 4h persisted hard-dead
        private const val PERSISTED_CLIENT_ID_TTL_MS = 2L * 60L * 60L * 1_000L // max 2h persisted >=3x failed ID
        private const val CLUSTER_ZERO_OK_THRESHOLD = 3
    }
}
