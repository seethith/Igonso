package com.igonso.eh.network

import okhttp3.Dispatcher
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.Inet4Address
import java.net.InetAddress
import java.net.Proxy
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * High-speed split-domain DNS resolver tailored for E-Hentai / ExHentai & H@H:
 * 1. User Custom Hosts table (0ms, highest priority)
 * 2. Built-in verified direct IP pool (`EhBuiltinHosts`, exact + `*.ehgt.org` suffix) ranked live
 * 3. `*.hath.network` fast path via local System DNS (~15ms) with DoH fallback on `UnknownHostException`
 * 4. DoH with per-server cooldowns, shared-dispatcher cached bootstrap clients (zero thread-pool leaks!),
 *    automatic domestic failover (`alidns` -> `tencent`), and global circuit breaker.
 */
class EhDohDns(
    private val dohEnabledProvider: () -> Boolean,
    private val dohServerProvider: () -> DohServer,
    private val preferIpv6Provider: () -> Boolean = { false },
    private val useBuiltinHostsProvider: () -> Boolean = { true },
    private val customHostsProvider: () -> Map<String, List<String>> = { emptyMap() },
    private val ipRanker: EhIpHealthRanker = EhIpHealthRanker(),
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val fallbackSystemDns: Dns = Dns.SYSTEM,
    private val enableFailover: Boolean = true,
) : Dns {

    private data class CacheEntry(
        val addresses: List<InetAddress>,
        val expiresAtMs: Long,
        val cachedAtMs: Long,
    )

    private val cache = ConcurrentHashMap<String, CacheEntry>()
    private val inFlightStripes = Array(64) { Any() }
    private val lastTraces = ConcurrentHashMap<String, EhDnsTrace>()

    // Shared Dispatcher across all cached DoH bootstrap clients (prevents thread-pool leaks!)
    private val sharedBootstrapDispatcher = Dispatcher().apply {
        maxRequests = 16
        maxRequestsPerHost = 6
    }
    private val bootstrapClients = ConcurrentHashMap<String, OkHttpClient>()
    private val serverCooldownUntilMs = ConcurrentHashMap<String, Long>()
    private val hathRaceExecutor = Executors.newFixedThreadPool(8) { r ->
        Thread(r, "igonso-hath-dns-race").apply { isDaemon = true }
    }
    // Separate pool for parallel TYPE_AAAA queries when preferIpv6=true to prevent thread-pool starvation deadlock!
    private val aaaaParallelExecutor = Executors.newFixedThreadPool(4) { r ->
        Thread(r, "igonso-doh-aaaa").apply { isDaemon = true }
    }
    private val prewarmExecutor = Executors.newFixedThreadPool(2) { r ->
        Thread(r, "igonso-dns-prewarm").apply { isDaemon = true }
    }
    private val prewarmingHosts = ConcurrentHashMap.newKeySet<String>()

    // Global circuit breaker when all DoH servers fail
    private val consecutiveDohFailures = AtomicInteger(0)
    private val dohCircuitOpenUntilMs = AtomicLong(0L)

    fun clearCache() {
        cache.clear()
        serverCooldownUntilMs.clear()
        consecutiveDohFailures.set(0)
        dohCircuitOpenUntilMs.set(0L)
    }

    fun close() {
        runCatching { hathRaceExecutor.shutdownNow() }
        runCatching { aaaaParallelExecutor.shutdownNow() }
        runCatching { prewarmExecutor.shutdownNow() }
        bootstrapClients.values.forEach { client ->
            runCatching { client.connectionPool.evictAll() }
        }
        bootstrapClients.clear()
        runCatching { sharedBootstrapDispatcher.executorService.shutdownNow() }
    }

    fun cacheSize(): Int = cache.size

    fun lastTraceFor(hostname: String): EhDnsTrace? = lastTraces[hostname.trim().lowercase()]

    fun isDohCircuitOpen(): Boolean = nowMillis() < dohCircuitOpenUntilMs.get()

    /**
     * Asynchronously pre-resolves an upcoming `*.hath.network` host into the DNS cache during
     * metadata lookahead (zero image quota spent) so DNS latency is 0ms when the page downloads!
     */
    fun prewarmHostAsync(hostname: String) {
        val normalized = hostname.trim().lowercase()
        if (normalized.isBlank() || isIpLiteral(normalized) || !EhBuiltinHosts.isHathHost(normalized)) return
        val cached = cache[normalized]
        if (cached != null && nowMillis() < cached.expiresAtMs) return
        if (!prewarmingHosts.add(normalized)) return
        runCatching {
            prewarmExecutor.execute {
                try {
                    runCatching { lookup(normalized) }
                } finally {
                    prewarmingHosts.remove(normalized)
                }
            }
        }.onFailure {
            prewarmingHosts.remove(normalized)
        }
    }

    /**
     * Queries active DoH servers directly (bypassing built-in IP pool & local cache) and filters
     * out known poisoned IPs. Used by background dynamic IP self-healing before TLS+SAN probing.
     */
    fun resolveViaDohBypassingBuiltin(hostname: String): List<String> {
        val normalized = hostname.trim().lowercase()
        if (normalized.isBlank() || isIpLiteral(normalized)) return emptyList()
        if (!dohEnabledProvider() || isDohCircuitOpen()) return emptyList()
        return runCatching {
            queryDoh(normalized)
                .mapNotNull { it.address.hostAddress }
                .filter { ip -> !EhBuiltinHosts.isLikelyPoisonedForEh(normalized, ip) }
                .distinct()
        }.getOrDefault(emptyList())
    }

    override fun lookup(hostname: String): List<InetAddress> {
        val normalized = hostname.trim().lowercase()
        if (isIpLiteral(normalized)) {
            val res = listOf(InetAddress.getByName(normalized))
            recordTrace(normalized, EhDnsResolutionSource.LITERAL_IP, res)
            return res
        }
        if (normalized == "localhost") {
            return fallbackSystemDns.lookup(hostname)
        }

        // 1. User Custom Hosts table
        resolveCustomHost(normalized)?.let { custom ->
            val ranked = ipRanker.sortAddresses(custom)
            recordTrace(normalized, EhDnsResolutionSource.CUSTOM_HOSTS, ranked)
            return ranked
        }

        // 2. Built-in verified direct IP pool for EH/EX/ehgt (exact & suffix match)
        if (useBuiltinHostsProvider()) {
            EhBuiltinHosts.ipsFor(normalized)?.let { builtinStrings ->
                val parsed = builtinStrings.mapNotNull { ip ->
                    runCatching { InetAddress.getByName(ip) }.getOrNull()
                }
                if (parsed.isNotEmpty()) {
                    val ranked = ipRanker.sortAddresses(parsed)
                    recordTrace(normalized, EhDnsResolutionSource.BUILTIN_HOSTS, ranked)
                    return ranked
                }
            }
        }

        val now = nowMillis()
        val cached = cache[normalized]
        if (cached != null && now < cached.expiresAtMs) {
            val ranked = ipRanker.sortAddresses(cached.addresses)
            recordTrace(normalized, EhDnsResolutionSource.DOH_CACHE, ranked)
            return ranked
        }

        // Single-flight deduplication per stripe so concurrent requests to the same host share ONE lookup/race!
        val lock = inFlightStripes[(normalized.hashCode() and 0x7fffffff) % inFlightStripes.size]
        synchronized(lock) {
            val nowInner = nowMillis()
            val recheck = cache[normalized]
            if (recheck != null && nowInner < recheck.expiresAtMs) {
                val ranked = ipRanker.sortAddresses(recheck.addresses)
                recordTrace(normalized, EhDnsResolutionSource.DOH_CACHE, ranked)
                return ranked
            }

            // 3. Fast path for `*.hath.network`: 150ms delayed System-DNS vs DoH race (deduplicated inside lock!).
            // Preserves 3-13ms local router/ISP DNS cache hits while rescuing 2-5s cold UDP 53 stalls via DoH.
            if (EhBuiltinHosts.isHathHost(normalized)) {
                when (val raceOutcome = resolveHathWithDelayedDohRace(hostname, normalized, nowInner)) {
                    is HathRaceOutcome.Resolved -> return raceOutcome.addresses
                    is HathRaceOutcome.NxDomain -> throw raceOutcome.error
                    is HathRaceOutcome.FailedAfterDoh -> return staleOrSystemFallback(normalized, recheck)
                    HathRaceOutcome.NotAttempted -> Unit
                }
            }

            if (!dohEnabledProvider() || nowInner < dohCircuitOpenUntilMs.get()) {
                val sys = filterIpFamily(fallbackSystemDns.lookup(hostname))
                return guardAgainstPoison(normalized, sys, EhDnsResolutionSource.SYSTEM_DNS)
            }
            return try {
                val resolved = queryDoh(normalized)
                consecutiveDohFailures.set(0)
                if (resolved.isNotEmpty()) {
                    val rawAddresses = resolved.map { it.address }
                    val safe = guardAgainstPoison(normalized, rawAddresses, EhDnsResolutionSource.DOH)
                    val allRejectedAsPoison = safe.all { addr ->
                        EhBuiltinHosts.isLikelyPoisonedForEh(normalized, addr.hostAddress.orEmpty())
                    }
                    if (!allRejectedAsPoison) {
                        val minTtlSec = resolved.minOf { it.ttlSeconds }.coerceIn(60L, 3_600L)
                        putCacheEntry(
                            normalized,
                            CacheEntry(
                                addresses = safe,
                                expiresAtMs = nowMillis() + minTtlSec * 1_000L,
                                cachedAtMs = nowMillis(),
                            ),
                        )
                    }
                    safe
                } else {
                    staleOrSystemFallback(normalized, recheck)
                }
            } catch (nx: DohNxDomainException) {
                // Authoritative NXDOMAIN proves the DoH server is healthy — NEVER trip the circuit breaker!
                consecutiveDohFailures.set(0)
                throw nx
            } catch (_: Exception) {
                if (consecutiveDohFailures.incrementAndGet() >= DOH_CIRCUIT_THRESHOLD) {
                    dohCircuitOpenUntilMs.set(nowMillis() + DOH_CIRCUIT_COOLDOWN_MS)
                }
                staleOrSystemFallback(normalized, recheck)
            }
        }
    }

    private sealed interface HathRaceOutcome {
        data class Resolved(val addresses: List<InetAddress>) : HathRaceOutcome
        data class NxDomain(val error: DohNxDomainException) : HathRaceOutcome
        data object FailedAfterDoh : HathRaceOutcome
        data object NotAttempted : HathRaceOutcome
    }

    private fun resolveHathWithDelayedDohRace(
        hostname: String,
        normalized: String,
        now: Long,
    ): HathRaceOutcome {
        val canUseDoh = dohEnabledProvider() && now >= dohCircuitOpenUntilMs.get()
        if (!canUseDoh) {
            val sys = runCatching { filterIpFamily(fallbackSystemDns.lookup(hostname)) }.getOrNull()
            if (!sys.isNullOrEmpty()) {
                putCacheEntry(normalized, CacheEntry(sys, now + HATH_DNS_CACHE_MS, now))
                recordTrace(normalized, EhDnsResolutionSource.HATH_FAST_DNS, sys)
                return HathRaceOutcome.Resolved(sys)
            }
            return HathRaceOutcome.NotAttempted
        }

        val winner = java.util.concurrent.CompletableFuture<Pair<List<InetAddress>, EhDnsResolutionSource>>()
        val nxError = java.util.concurrent.atomic.AtomicReference<DohNxDomainException?>(null)
        val sysFuture = hathRaceExecutor.submit {
            val sys = runCatching { filterIpFamily(fallbackSystemDns.lookup(hostname)) }.getOrNull()
            if (!sys.isNullOrEmpty()) {
                winner.complete(sys to EhDnsResolutionSource.HATH_FAST_DNS)
            }
        }

        // Fast path: if local System DNS answers within 150ms, return immediately with ZERO DoH call!
        val fastSys = runCatching { winner.get(HATH_SYSTEM_DNS_HEADSTART_MS, TimeUnit.MILLISECONDS) }.getOrNull()
        if (fastSys != null) {
            val (addrs, src) = fastSys
            putCacheEntry(normalized, CacheEntry(addrs, now + HATH_DNS_CACHE_MS, now))
            recordTrace(normalized, src, addrs)
            return HathRaceOutcome.Resolved(addrs)
        }

        // Local DNS stalled > 150ms: launch DoH in parallel and take whichever finishes first!
        val dohFuture = hathRaceExecutor.submit {
            try {
                val doh = queryDoh(normalized).map { it.address }.let { filterIpFamily(it) }
                if (doh.isNotEmpty()) {
                    consecutiveDohFailures.set(0)
                    winner.complete(doh to EhDnsResolutionSource.DOH)
                }
            } catch (nx: DohNxDomainException) {
                consecutiveDohFailures.set(0)
                nxError.set(nx)
                winner.completeExceptionally(nx)
            } catch (_: Throwable) {
            }
        }

        val raced = try {
            winner.get(HATH_DNS_RACE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        } catch (_: Throwable) {
            null
        }
        if (raced != null) {
            val (addrs, src) = raced
            if (src == EhDnsResolutionSource.DOH) sysFuture.cancel(true) else dohFuture.cancel(true)
            putCacheEntry(normalized, CacheEntry(addrs, now + HATH_DNS_CACHE_MS, now))
            recordTrace(normalized, src, addrs)
            return HathRaceOutcome.Resolved(addrs)
        }
        sysFuture.cancel(true)
        dohFuture.cancel(true)
        nxError.get()?.let { return HathRaceOutcome.NxDomain(it) }
        return HathRaceOutcome.FailedAfterDoh
    }

    private fun guardAgainstPoison(
        hostname: String,
        candidates: List<InetAddress>,
        source: EhDnsResolutionSource,
    ): List<InetAddress> {
        val rejected = mutableListOf<String>()
        val clean = candidates.filter { addr ->
            val ip = addr.hostAddress.orEmpty()
            val poisoned = EhBuiltinHosts.isLikelyPoisonedForEh(hostname, ip)
            if (poisoned) rejected += ip
            !poisoned
        }
        if (clean.isNotEmpty()) {
            val ranked = ipRanker.sortAddresses(clean)
            recordTrace(hostname, source, ranked, rejected)
            return ranked
        }
        val builtin = EhBuiltinHosts.ipsFor(hostname)
            ?.mapNotNull { runCatching { InetAddress.getByName(it) }.getOrNull() }
            .orEmpty()
        if (builtin.isNotEmpty()) {
            val ranked = ipRanker.sortAddresses(builtin)
            recordTrace(hostname, EhDnsResolutionSource.POISON_FALLBACK_BUILTIN, ranked, rejected)
            return ranked
        }
        recordTrace(hostname, source, candidates, rejected)
        return candidates
    }

    private fun recordTrace(
        hostname: String,
        source: EhDnsResolutionSource,
        addresses: List<InetAddress>,
        rejectedPoison: List<String> = emptyList(),
    ) {
        if (lastTraces.size > MAX_TRACE_HOSTS) {
            lastTraces.clear()
        }
        lastTraces[hostname] = EhDnsTrace(
            hostname = hostname,
            source = source,
            ips = addresses.mapNotNull { it.hostAddress },
            rejectedPoisonIps = rejectedPoison,
        )
    }

    private fun resolveCustomHost(hostname: String): List<InetAddress>? {
        val hosts = customHostsProvider()
        if (hosts.isEmpty()) return null
        val ips = hosts[hostname]
            ?: hosts.entries.firstOrNull { (pattern, _) ->
                pattern.startsWith("*.") && hostname.endsWith(pattern.removePrefix("*"))
            }?.value
            ?: return null
        val parsed = ips.mapNotNull { ip ->
            runCatching { InetAddress.getByName(ip.trim()) }.getOrNull()
        }
        return parsed.takeIf { it.isNotEmpty() }
    }

    private fun queryDoh(hostname: String): List<DohDnsRecord> {
        val primary = dohServerProvider()
        val now = nowMillis()
        val allCandidates = buildList {
            add(primary)
            if (enableFailover) {
                if (primary.id != DOH_SERVER_ALIDNS) add(resolveEhDohServer(DOH_SERVER_ALIDNS))
                if (primary.id != DOH_SERVER_TENCENT) add(resolveEhDohServer(DOH_SERVER_TENCENT))
            }
        }
        // Skip individually cooled-down blocked servers (e.g. Cloudflare/Quad9 in China) so we don't pay 2s stall per lookup!
        val activeCandidates = allCandidates.filter { srv ->
            val until = serverCooldownUntilMs["${srv.id}|${srv.endpointUrl}"] ?: 0L
            now >= until
        }.ifEmpty { allCandidates }

        var lastError: Exception? = null
        for (server in activeCandidates) {
            val serverKey = "${server.id}|${server.endpointUrl}"
            try {
                val client = getOrCreateBootstrapClient(server)
                val records = mutableListOf<DohDnsRecord>()
                if (preferIpv6Provider()) {
                    // Parallel A + AAAA wire queries on a dedicated pool (prevents starvation deadlock with hathRaceExecutor!).
                    val aaaaFuture = aaaaParallelExecutor.submit<List<DohDnsRecord>> {
                        runCatching {
                            executeWireQuery(client, server.endpointUrl, hostname, DohPacketParser.TYPE_AAAA)
                        }.getOrDefault(emptyList())
                    }
                    val aRecords = executeWireQuery(client, server.endpointUrl, hostname, DohPacketParser.TYPE_A)
                    records += aRecords
                    records += runCatching { aaaaFuture.get(1_800L, TimeUnit.MILLISECONDS) }.getOrDefault(emptyList())
                } else {
                    records += executeWireQuery(client, server.endpointUrl, hostname, DohPacketParser.TYPE_A)
                }
                if (records.isNotEmpty()) {
                    serverCooldownUntilMs.remove(serverKey)
                    return records
                }
            } catch (nx: DohNxDomainException) {
                // Healthy server confirmed host does not exist — propagate immediately without cooling down server
                serverCooldownUntilMs.remove(serverKey)
                throw nx
            } catch (e: Exception) {
                lastError = e
                if (enableFailover) {
                    serverCooldownUntilMs[serverKey] = nowMillis() + SERVER_COOLDOWN_MS
                }
            }
        }
        throw lastError ?: UnknownHostException("All DoH servers failed for $hostname")
    }

    private fun executeWireQuery(
        client: OkHttpClient,
        endpointUrl: String,
        hostname: String,
        qType: Int,
    ): List<DohDnsRecord> {
        val wireBody = DohPacketParser.buildQueryPacket(hostname, qType)
        val request = Request.Builder()
            .url(endpointUrl)
            .post(wireBody.toRequestBody(DNS_MESSAGE_MEDIA_TYPE))
            .header("Accept", "application/dns-message")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw UnknownHostException("DoH HTTP ${response.code}")
            }
            val bytes = response.body.bytes()
            return DohPacketParser.parse(bytes, qType)
        }
    }

    private fun putCacheEntry(hostname: String, entry: CacheEntry) {
        if (cache.size >= MAX_CACHE_HOSTS) {
            val now = nowMillis()
            cache.entries.removeIf { now >= it.value.expiresAtMs }
            if (cache.size >= MAX_CACHE_HOSTS) {
                val oldestKeys = cache.entries
                    .sortedBy { it.value.cachedAtMs }
                    .take((cache.size - MAX_CACHE_HOSTS / 2).coerceAtLeast(1))
                    .map { it.key }
                oldestKeys.forEach { cache.remove(it) }
            }
        }
        cache[hostname] = entry
    }

    private fun getOrCreateBootstrapClient(server: DohServer): OkHttpClient {
        val key = "${server.id}|${server.endpointUrl}"
        if (bootstrapClients.size >= MAX_BOOTSTRAP_CLIENTS && !bootstrapClients.containsKey(key)) {
            val evicted = bootstrapClients.keys.firstOrNull()
            if (evicted != null) {
                bootstrapClients.remove(evicted)?.let { old ->
                    runCatching { old.connectionPool.evictAll() }
                }
            }
        }
        return bootstrapClients.computeIfAbsent(key) {
            val bootstrapDns = Dns { host ->
                if (server.bootstrapHost != null &&
                    host.equals(server.bootstrapHost, ignoreCase = true) &&
                    server.bootstrapIps.isNotEmpty()
                ) {
                    server.bootstrapIps.map { InetAddress.getByName(it) }
                } else {
                    fallbackSystemDns.lookup(host)
                }
            }
            OkHttpClient.Builder()
                .dispatcher(sharedBootstrapDispatcher)
                .proxy(Proxy.NO_PROXY)
                .dns(bootstrapDns)
                .connectTimeout(1_500L, TimeUnit.MILLISECONDS)
                .readTimeout(1_500L, TimeUnit.MILLISECONDS)
                .callTimeout(2_000L, TimeUnit.MILLISECONDS)
                .build()
        }
    }

    private fun staleOrSystemFallback(hostname: String, stale: CacheEntry?): List<InetAddress> {
        if (stale != null && (nowMillis() - stale.cachedAtMs) <= MAX_STALE_MS) {
            val ranked = ipRanker.sortAddresses(stale.addresses)
            recordTrace(hostname, EhDnsResolutionSource.DOH_CACHE, ranked)
            return ranked
        }
        val sys = filterIpFamily(fallbackSystemDns.lookup(hostname))
        return guardAgainstPoison(hostname, sys, EhDnsResolutionSource.SYSTEM_DNS)
    }

    private fun filterIpFamily(addresses: List<InetAddress>): List<InetAddress> {
        if (preferIpv6Provider()) return addresses
        val ipv4 = addresses.filterIsInstance<Inet4Address>()
        return ipv4.ifEmpty { addresses }
    }

    private fun isIpLiteral(host: String): Boolean {
        val segs = host.split('.')
        if (segs.size == 4 && segs.all { s -> s.isNotEmpty() && s.all(Char::isDigit) && s.toIntOrNull()?.let { it in 0..255 } == true }) {
            return true
        }
        return host.count { it == ':' } >= 2 && host.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }
    }

    private companion object {
        private val DNS_MESSAGE_MEDIA_TYPE = "application/dns-message".toMediaType()
        private const val MAX_STALE_MS = 24L * 60L * 60L * 1_000L
        private const val HATH_DNS_CACHE_MS = 10L * 60L * 1_000L
        private const val HATH_SYSTEM_DNS_HEADSTART_MS = 150L
        private const val HATH_DNS_RACE_TIMEOUT_MS = 2_200L
        private const val DOH_CIRCUIT_THRESHOLD = 2
        private const val DOH_CIRCUIT_COOLDOWN_MS = 5L * 60L * 1_000L
        private const val SERVER_COOLDOWN_MS = 5L * 60L * 1_000L
        private const val MAX_TRACE_HOSTS = 512
        private const val MAX_CACHE_HOSTS = 512
        private const val MAX_BOOTSTRAP_CLIENTS = 16
    }
}
