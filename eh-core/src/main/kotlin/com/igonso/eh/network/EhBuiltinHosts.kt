package com.igonso.eh.network

import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap

/**
 * Authoritative built-in direct IP pool for E-Hentai / ExHentai / ehgt CDN + dynamic IP health
 * ranker + known DNS poisoning IP detector.
 *
 * Only live, SNI-less verified IPs are kept in the primary pool (dead legacy ehgt IPs removed).
 */
object EhBuiltinHosts {

    private val ehFrontendIps = listOf(
        "172.66.140.62",
        "172.66.132.196",
    )

    // Verified live LeaseWeb NL direct IPs for upld.e-hentai.org (serve valid *.e-hentai.org wildcard cert with NO SNI)
    private val ehUpldIps = listOf(
        "85.17.247.144",
        "95.211.142.153",
    )

    private val ehApiIps = listOf(
        "37.48.92.161",
        "95.211.79.44",
        "37.48.81.204",
        "5.79.104.110",
        "89.149.222.80",
        "212.7.202.51",
        "212.7.200.104",
    )

    private val exOriginIps = listOf(
        "178.175.132.22",
        "178.175.132.20",
        "178.175.129.254",
        "178.175.128.252",
        "178.175.132.19",
        "178.175.132.21",
        "178.175.128.251",
        "178.175.128.253",
        "178.175.129.251",
        "178.175.129.252",
        "178.175.129.253",
    )

    // Verified live ehgt.org origin CDN IPs serving /w/*.webp & /t/* with HTTP 200 (NO SNI),
    // ordered fastest-first based on real mobile ISP telemetry.
    private val ehgtLiveIps = listOf(
        "185.132.132.79",
        "62.112.8.152",
        "185.132.132.76",
    )

    val defaultHostIps: Map<String, List<String>> = mapOf(
        "e-hentai.org" to ehFrontendIps,
        "www.e-hentai.org" to ehFrontendIps,
        "forums.e-hentai.org" to ehFrontendIps,
        "upld.e-hentai.org" to ehUpldIps,
        "api.e-hentai.org" to ehApiIps,
        "exhentai.org" to exOriginIps,
        "s.exhentai.org" to exOriginIps,
        "upld.exhentai.org" to exOriginIps,
        "ehgt.org" to ehgtLiveIps,
        "ul.ehgt.org" to ehgtLiveIps,
        "s.ehgt.org" to ehgtLiveIps,
        "t.ehgt.org" to ehgtLiveIps,
    )

    private val allowedDynamicHosts = setOf(
        "e-hentai.org",
        "api.e-hentai.org",
        "exhentai.org",
        "ehgt.org",
    )

    // Verified runtime dynamic IP overlay (populated ONLY after TLS + System TrustManager + SAN verification)
    private val dynamicHostIps = ConcurrentHashMap<String, List<String>>()

    fun mergeVerifiedDynamicIps(hostIps: Map<String, List<String>>): Int {
        var added = 0
        hostIps.forEach { (rawHost, rawIps) ->
            val host = rawHost.trim().lowercase()
            if (host !in allowedDynamicHosts) return@forEach
            val clean = rawIps.map { it.trim() }
                .filter { ip -> isValidIpLiteral(ip) && !isLikelyPoisonedForEh(host, ip) }
                .distinct()
            if (clean.isEmpty()) return@forEach
            val prev = dynamicHostIps[host].orEmpty()
            val prevSet = prev.toSet()
            // Prepend newly verified IPs so fresh self-healed endpoints always evict the oldest entries once cap (12) is reached
            val merged = (clean + prev).distinct().take(12)
            dynamicHostIps[host] = merged
            added += merged.count { it !in prevSet }
        }
        return added
    }

    /** Replaces dynamic IPs ONLY for hosts that have at least one newly verified IP (used when self-healing dead hosts). */
    fun replaceDynamicIpsForHosts(hostIps: Map<String, List<String>>): Int {
        var updatedCount = 0
        hostIps.forEach { (rawHost, rawIps) ->
            val host = rawHost.trim().lowercase()
            if (host !in allowedDynamicHosts) return@forEach
            val clean = rawIps.map { it.trim() }
                .filter { ip -> isValidIpLiteral(ip) && !isLikelyPoisonedForEh(host, ip) }
                .distinct()
                .take(12)
            if (clean.isEmpty()) return@forEach
            dynamicHostIps[host] = clean
            updatedCount += clean.size
        }
        return updatedCount
    }

    fun replaceDynamicIps(hostIps: Map<String, List<String>>) {
        dynamicHostIps.clear()
        mergeVerifiedDynamicIps(hostIps)
    }

    fun snapshotDynamicIps(): Map<String, List<String>> =
        dynamicHostIps.entries.associate { (k, v) -> k to v.toList() }

    fun clearDynamicIps() {
        dynamicHostIps.clear()
    }

    private fun isValidIpLiteral(raw: String): Boolean {
        if (raw.isBlank() || raw.contains('/') || raw.contains(' ')) return false
        val v4 = raw.split('.')
        if (v4.size == 4 && v4.all { s ->
                s.isNotEmpty() && s.length <= 3 && s.all(Char::isDigit) && s.toIntOrNull()?.let { it in 0..255 } == true
            }
        ) return true
        return raw.count { it == ':' } >= 2 &&
            raw.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }
    }

    fun isHathHost(hostname: String): Boolean =
        hostname.trim().lowercase().endsWith(".hath.network")

    /**
     * Distinguishes E-Hentai's official 3-part European thumbnail/sprite CDN hosts
     * (e.g. `zurswtyclg.hath.network`, `praogxqcch.hath.network` on port 443) from
     * 4-part volunteer H@H image nodes (`ozdppdc.qwppnkanmmvu.hath.network:23333`).
     * Official 3-part sprite CDNs must NEVER be blacklisted into the volunteer H@H registry!
     */
    fun isOfficialSpriteHathCdn(hostname: String): Boolean {
        val h = hostname.trim().lowercase()
        if (!h.endsWith(".hath.network")) return false
        return h.split('.').size == 3
    }

    /** Domains eligible for SNI-less direct TLS handshakes when connecting directly without proxy. */
    fun supportsSniLessDirect(hostname: String): Boolean {
        val h = hostname.trim().lowercase()
        return h in defaultHostIps ||
            h.endsWith(".e-hentai.org") ||
            h.endsWith(".exhentai.org") ||
            h.endsWith(".ehgt.org") ||
            isOfficialSpriteHathCdn(h)
    }

    /** Exact or suffix match so any `*.ehgt.org` / `*.exhentai.org` subdomain hits the verified pool in 0ms. */
    fun ipsFor(hostname: String): List<String>? {
        val h = hostname.trim().lowercase()
        // upld.e-hentai.org uses dedicated LeaseWeb NL upload servers, NEVER Cloudflare frontend dynamic IPs!
        val canonicalKey = when {
            h == "upld.e-hentai.org" -> "upld.e-hentai.org"
            h == "upld.exhentai.org" -> "exhentai.org"
            h == "api.e-hentai.org" -> "api.e-hentai.org"
            h == "ehgt.org" || h.endsWith(".ehgt.org") -> "ehgt.org"
            h == "exhentai.org" || h.endsWith(".exhentai.org") -> "exhentai.org"
            h == "e-hentai.org" || h.endsWith(".e-hentai.org") -> "e-hentai.org"
            else -> null
        }
        val staticPool = defaultHostIps[h] ?: when (canonicalKey) {
            "upld.e-hentai.org" -> ehUpldIps
            "ehgt.org" -> ehgtLiveIps
            "exhentai.org" -> exOriginIps
            "e-hentai.org" -> ehFrontendIps
            "api.e-hentai.org" -> ehApiIps
            else -> null
        } ?: return null
        val dynamicPool = canonicalKey?.let { dynamicHostIps[it] }.orEmpty()
        return if (dynamicPool.isEmpty()) staticPool else (dynamicPool + staticPool).distinct()
    }

    private val knownPoisonPrefixes = listOf(
        "199.59.148.", "199.59.149.", "199.59.150.",
        "202.160.128.", "202.160.129.", "202.160.130.",
        "31.13.", "157.240.", "69.171.", "69.63.",
        "108.160.", "128.121.", "203.98.7.", "93.46.8.",
        "243.185.187.", "46.82.174.", "59.24.3.", "74.86.",
        "0.0.0.", "127.0.0.",
    )

    fun isLikelyPoisonedForEh(hostname: String, ip: String): Boolean {
        if (!supportsSniLessDirect(hostname)) return false
        return knownPoisonPrefixes.any { ip.startsWith(it) }
    }
}

/**
 * Dynamic per-IP RTT & failure cooldown ranker so OkHttp always tries the fastest proven-working
 * IP for the user's ISP first and skips dead/blocked IPs automatically.
 */
class EhIpHealthRanker(
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {
    private data class IpState(
        var ewmaMs: Double = 500.0,
        var successes: Int = 0,
        var failures: Int = 0,
        var cooldownUntilMs: Long = 0L,
    )

    private val states = ConcurrentHashMap<String, IpState>()

    fun recordSuccess(ip: String, latencyMs: Long) {
        val st = states.computeIfAbsent(ip) { IpState() }
        synchronized(st) {
            st.successes++
            st.cooldownUntilMs = 0L
            st.ewmaMs = if (st.successes == 1) latencyMs.toDouble() else 0.4 * latencyMs + 0.6 * st.ewmaMs
        }
    }

    fun recordFailure(ip: String) {
        val st = states.computeIfAbsent(ip) { IpState() }
        synchronized(st) {
            st.failures++
            st.cooldownUntilMs = nowMillis() + COOLDOWN_MS
        }
    }

    fun ewmaMsFor(ip: String): Double? {
        val st = states[ip] ?: return null
        return synchronized(st) { if (st.successes > 0) st.ewmaMs else null }
    }

    fun sortAddresses(addresses: List<InetAddress>): List<InetAddress> {
        if (addresses.size <= 1) return addresses
        val now = nowMillis()
        return addresses.sortedWith(
            compareBy<InetAddress>(
                { addr ->
                    val st = states[addr.hostAddress]
                    if (st != null && synchronized(st) { st.cooldownUntilMs > now }) 1 else 0
                },
                { addr ->
                    val st = states[addr.hostAddress]
                    if (st != null) synchronized(st) {
                        if (st.successes > 0) st.ewmaMs else 800.0 + st.failures * 200.0
                    } else 600.0
                },
            )
        )
    }

    fun clear() {
        states.clear()
    }

    private companion object {
        private const val COOLDOWN_MS = 120_000L
    }
}
