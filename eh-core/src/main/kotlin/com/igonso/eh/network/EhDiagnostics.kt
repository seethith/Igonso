package com.igonso.eh.network

import com.igonso.eh.model.EhAuthCookie
import com.igonso.eh.model.EhNetworkConfig
import com.igonso.eh.model.HathNodeStats
import com.igonso.eh.pipeline.EhPipelineMetrics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.Handshake
import okhttp3.Protocol
import okhttp3.Response
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLSocket

/** Per-request tag attached to H@H calls so EhBodyStallFetcher can abort dead TLS handshakes fast
 *  (e.g. 2.4s) while allowing legitimate distant overseas H@H nodes up to 6.5s for HTTP TTFB. */
class HathCallPhaseTag {
    @Volatile var tlsStartNs: Long = 0L
    @Volatile var tlsFinished: Boolean = false
}

enum class EhDnsResolutionSource(val label: String) {
    CUSTOM_HOSTS("自定义Hosts"),
    BUILTIN_HOSTS("内置直连池"),
    HATH_FAST_DNS("H@H极速DNS"),
    DOH("DoH"),
    DOH_CACHE("DNS缓存"),
    SYSTEM_DNS("系统DNS"),
    POISON_FALLBACK_BUILTIN("拦截污染IP→内置池"),
    LITERAL_IP("字面IP"),
}

data class EhDnsTrace(
    val hostname: String,
    val source: EhDnsResolutionSource,
    val ips: List<String>,
    val rejectedPoisonIps: List<String> = emptyList(),
)

data class EhTraceEvent(
    val id: Long,
    val timestampMs: Long,
    val channel: String, // "CONTROL" or "HATH"
    val method: String,
    val host: String,
    val path: String,
    val dnsSource: String,
    val resolvedIps: List<String>,
    val connectedIp: String,
    val sniMode: String,
    val dnsMs: Long,
    val tcpMs: Long,
    val tlsMs: Long,
    val ttfbMs: Long,
    val totalMs: Long,
    val protocol: String,
    val httpCode: Int?,
    val bytes: Long,
    val errorStage: String,
    val errorMessage: String,
) {
    val isSuccess: Boolean get() = errorMessage.isBlank() && (httpCode == null || httpCode in 200..399)
}

data class EhIpProbeEntry(
    val host: String,
    val ip: String,
    val sniLess: Boolean,
    val reachable: Boolean,
    val tcpMs: Long,
    val tlsMs: Long,
    val httpMs: Long,
    val httpCode: Int?,
    val certSanMatched: Boolean,
    val certSummary: String,
    val error: String,
)

/**
 * Thread-safe ring-buffer diagnostic recorder attached to both OkHttp channels so every single
 * DNS/TCP/TLS/HTTP stage timing and error is captured for the Android Dev Test Console & report export.
 */
class EhDiagnosticRecorder(
    private val maxEntries: Int = 120,
) {
    private val lock = Any()
    private val buffer = ArrayDeque<EhTraceEvent>(maxEntries)
    private var nextId = 1L
    private val _events = MutableStateFlow<List<EhTraceEvent>>(emptyList())
    val events: StateFlow<List<EhTraceEvent>> = _events.asStateFlow()

    fun record(event: EhTraceEvent) {
        synchronized(lock) {
            if (buffer.size >= maxEntries) buffer.removeFirst()
            buffer.addLast(event)
            _events.value = buffer.toList().asReversed()
        }
    }

    fun nextId(): Long = synchronized(lock) { nextId++ }

    fun clear() {
        synchronized(lock) {
            buffer.clear()
            _events.value = emptyList()
        }
    }

    fun snapshot(): List<EhTraceEvent> = _events.value

    fun createEventListenerFactory(
        channel: String,
        dnsTraceLookup: (String) -> EhDnsTrace?,
        sniModeLookup: (String) -> String,
        ipRanker: EhIpHealthRanker,
    ): EventListener.Factory = EventListener.Factory {
        ChannelEventListener(channel, dnsTraceLookup, sniModeLookup, ipRanker, this)
    }

    private class ChannelEventListener(
        private val channel: String,
        private val dnsTraceLookup: (String) -> EhDnsTrace?,
        private val sniModeLookup: (String) -> String,
        private val ipRanker: EhIpHealthRanker,
        private val recorder: EhDiagnosticRecorder,
    ) : EventListener() {
        private var callStartNs = 0L
        private var dnsStartNs = 0L
        private var dnsMs = 0L
        private var connectStartNs = 0L
        private var tcpMs = 0L
        private var tlsStartNs = 0L
        private var tlsMs = 0L
        private var reqDoneNs = 0L
        private var ttfbMs = 0L
        private var resolvedIps: List<String> = emptyList()
        private var connectedIp = ""
        private var protocol = ""
        private var httpCode: Int? = null
        private var responseBytes = 0L
        private var currentStage = "INIT"
        private var reported = false

        override fun callStart(call: Call) {
            callStartNs = System.nanoTime()
            currentStage = "DNS"
        }

        override fun dnsStart(call: Call, domainName: String) {
            dnsStartNs = System.nanoTime()
            currentStage = "DNS"
        }

        override fun dnsEnd(call: Call, domainName: String, inetAddressList: List<InetAddress>) {
            if (dnsStartNs > 0L) dnsMs = elapsedMs(dnsStartNs)
            resolvedIps = inetAddressList.mapNotNull { it.hostAddress }
        }

        override fun connectStart(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy) {
            connectStartNs = System.nanoTime()
            tlsStartNs = 0L
            tcpMs = 0L
            tlsMs = 0L
            connectedIp = inetSocketAddress.address?.hostAddress ?: inetSocketAddress.hostString
            currentStage = "TCP"
        }

        override fun secureConnectStart(call: Call) {
            if (connectStartNs > 0L) tcpMs = elapsedMs(connectStartNs)
            tlsStartNs = System.nanoTime()
            call.request().tag(HathCallPhaseTag::class.java)?.let {
                it.tlsFinished = false
                it.tlsStartNs = tlsStartNs
            }
            currentStage = "TLS"
        }

        override fun secureConnectEnd(call: Call, handshake: Handshake?) {
            if (tlsStartNs > 0L) tlsMs = elapsedMs(tlsStartNs)
            call.request().tag(HathCallPhaseTag::class.java)?.tlsFinished = true
        }

        override fun connectEnd(
            call: Call,
            inetSocketAddress: InetSocketAddress,
            proxy: Proxy,
            protocol: Protocol?,
        ) {
            if (tlsStartNs == 0L && connectStartNs > 0L) tcpMs = elapsedMs(connectStartNs)
            this.protocol = protocol?.toString().orEmpty()
            val ip = inetSocketAddress.address?.hostAddress
            val host = call.request().url.host
            // Only rank direct non-H@H built-in control/cover IPs (never pollute with proxy or random H@H IPs!)
            if (!ip.isNullOrBlank() && proxy == Proxy.NO_PROXY && !EhBuiltinHosts.isHathHost(host)) {
                ipRanker.recordSuccess(ip, (tcpMs + tlsMs).coerceAtLeast(1L))
            }
            currentStage = "HTTP"
        }

        override fun connectFailed(
            call: Call,
            inetSocketAddress: InetSocketAddress,
            proxy: Proxy,
            protocol: Protocol?,
            ioe: IOException,
        ) {
            val ip = inetSocketAddress.address?.hostAddress
            val host = call.request().url.host
            if (!ip.isNullOrBlank() && proxy == Proxy.NO_PROXY && !EhBuiltinHosts.isHathHost(host)) {
                ipRanker.recordFailure(ip)
            }
        }

        override fun requestHeadersEnd(call: Call, request: okhttp3.Request) {
            reqDoneNs = System.nanoTime()
            currentStage = "TTFB"
        }

        override fun responseHeadersStart(call: Call) {
            if (reqDoneNs > 0L) ttfbMs = elapsedMs(reqDoneNs)
            currentStage = "BODY"
        }

        override fun responseHeadersEnd(call: Call, response: Response) {
            httpCode = response.code
        }

        override fun responseBodyEnd(call: Call, byteCount: Long) {
            responseBytes = byteCount
        }

        override fun callEnd(call: Call) {
            emit(call, errorMessage = "")
        }

        override fun callFailed(call: Call, ioe: IOException) {
            emit(call, errorMessage = "${ioe::class.java.simpleName}: ${ioe.message.orEmpty()}")
        }

        private fun emit(call: Call, errorMessage: String) {
            if (reported) return
            reported = true
            val url = call.request().url
            val dnsTrace = dnsTraceLookup(url.host)
            val sourceLabel = buildString {
                append(dnsTrace?.source?.label ?: "复用连接")
                if (dnsTrace != null && dnsTrace.rejectedPoisonIps.isNotEmpty()) {
                    append(" [拦截污染:${dnsTrace.rejectedPoisonIps.joinToString(",")}]")
                }
            }
            recorder.record(
                EhTraceEvent(
                    id = recorder.nextId(),
                    timestampMs = System.currentTimeMillis(),
                    channel = channel,
                    method = call.request().method,
                    host = url.host,
                    path = url.encodedPath + (url.encodedQuery?.let { "?$it" }.orEmpty()),
                    dnsSource = sourceLabel,
                    resolvedIps = resolvedIps.ifEmpty { dnsTrace?.ips.orEmpty() },
                    connectedIp = connectedIp,
                    sniMode = sniModeLookup(url.host),
                    dnsMs = dnsMs,
                    tcpMs = tcpMs,
                    tlsMs = tlsMs,
                    ttfbMs = ttfbMs,
                    totalMs = if (callStartNs > 0L) elapsedMs(callStartNs) else 0L,
                    protocol = protocol,
                    httpCode = httpCode,
                    bytes = responseBytes,
                    errorStage = if (errorMessage.isNotBlank()) currentStage else "",
                    errorMessage = errorMessage,
                )
            )
        }

        private fun elapsedMs(startNs: Long): Long =
            TimeUnit.NANOSECONDS.toMillis((System.nanoTime() - startNs).coerceAtLeast(0L))
    }
}

/**
 * Concurrently probes every candidate IP for `e-hentai.org`, `exhentai.org`, `ehgt.org`, and
 * `api.e-hentai.org` (TCP -> SNI-less TLS -> Cert SAN -> HTTP HEAD) and feeds live timings straight
 * back into [EhIpHealthRanker] so subsequent browsing picks the fastest reachable IP on the user's ISP.
 */
object EhDirectMatrixProber {

    suspend fun probeAllBuiltinHosts(
        ranker: EhIpHealthRanker,
        sniLess: Boolean = true,
        timeoutMs: Int = 3_500,
    ): List<EhIpProbeEntry> = coroutineScope {
        val targets = listOf(
            "e-hentai.org" to EhBuiltinHosts.ipsFor("e-hentai.org").orEmpty().take(6),
            "exhentai.org" to EhBuiltinHosts.ipsFor("exhentai.org").orEmpty().take(6),
            "ehgt.org" to EhBuiltinHosts.ipsFor("ehgt.org").orEmpty().take(6),
            "api.e-hentai.org" to EhBuiltinHosts.ipsFor("api.e-hentai.org").orEmpty().take(6),
        )
        val jobs = targets.flatMap { (host, ips) ->
            ips.map { ip ->
                async(Dispatchers.IO) {
                    val res = probeSingleIp(host, ip, sniLess, timeoutMs)
                    if (res.reachable) {
                        ranker.recordSuccess(ip, (res.tcpMs + res.tlsMs).coerceAtLeast(1L))
                    } else {
                        ranker.recordFailure(ip)
                    }
                    res
                }
            }
        }
        jobs.awaitAll().sortedWith(
            compareBy<EhIpProbeEntry>({ it.host }, { if (it.reachable) 0 else 1 }, { it.tcpMs + it.tlsMs })
        )
    }

    /**
     * Zero-maintenance dynamic IP self-healing:
     * 1. Resolves core E-Hentai / ExHentai / ehgt / API domains via DoH (bypassing static builtin pool)
     * 2. Rejects any poisoned IP immediately
     * 3. Strictly verifies every candidate IP via full TLS + System TrustManager + RFC 6125 SAN + HTTP HEAD
     * 4. Only cryptographically verified & reachable IPs are merged into [EhBuiltinHosts] and ranked.
     */
    suspend fun discoverAndVerifyFreshIps(
        dohDns: EhDohDns,
        ranker: EhIpHealthRanker,
        sniLess: Boolean = true,
        timeoutMs: Int = 3_500,
        targetHosts: List<String> = listOf("e-hentai.org", "api.e-hentai.org", "ehgt.org", "exhentai.org"),
        replaceExistingForVerifiedHosts: Boolean = false,
    ): Map<String, List<String>> = coroutineScope {
        val verifiedByHost = java.util.concurrent.ConcurrentHashMap<String, MutableList<String>>()
        val candidateJobs = targetHosts.map { host ->
            async(Dispatchers.IO) {
                val staticSet = EhBuiltinHosts.defaultHostIps[host].orEmpty().toSet()
                val discovered = dohDns.resolveViaDohBypassingBuiltin(host)
                    .filter { ip -> ip !in staticSet }
                    .take(4)
                host to discovered
            }
        }.awaitAll()

        val probeJobs = candidateJobs.flatMap { (host, ips) ->
            ips.map { ip ->
                async(Dispatchers.IO) {
                    val res = probeSingleIp(host, ip, sniLess, timeoutMs)
                    if (res.reachable && res.certSanMatched) {
                        ranker.recordSuccess(ip, (res.tcpMs + res.tlsMs).coerceAtLeast(1L))
                        verifiedByHost.computeIfAbsent(host) { java.util.Collections.synchronizedList(mutableListOf()) }
                            .add(ip)
                    }
                }
            }
        }
        probeJobs.awaitAll()

        val snapshot = verifiedByHost.entries.associate { (k, v) -> k to v.distinct() }
        if (snapshot.isNotEmpty()) {
            if (replaceExistingForVerifiedHosts) {
                EhBuiltinHosts.replaceDynamicIpsForHosts(snapshot)
            } else {
                EhBuiltinHosts.mergeVerifiedDynamicIps(snapshot)
            }
        }
        snapshot
    }

    private fun matchesSanHostRfc6125(host: String, pattern: String): Boolean {
        val h = host.trim().lowercase()
        val p = pattern.trim().lowercase()
        if (h == p) return true
        if (!p.startsWith("*.")) return false
        val suffix = p.removePrefix("*") // e.g. ".e-hentai.org"
        if (!h.endsWith(suffix)) return false
        val prefix = h.removeSuffix(suffix)
        // RFC 6125: wildcard covers exactly ONE left-most label (no dots allowed in prefix)
        return prefix.isNotEmpty() && '.' !in prefix
    }

    fun probeSingleIp(
        host: String,
        ip: String,
        sniLess: Boolean,
        timeoutMs: Int = 3_500,
    ): EhIpProbeEntry {
        var tcpMs = 0L
        var tlsMs = 0L
        var httpMs = 0L
        var httpCode: Int? = null
        var certSummary = ""
        var sanMatched = false
        val (factory, _) = EhDirectSslSocketFactory.defaultTrustManagerAndFactory()
        val rawSocket = Socket()
        try {
            val t0 = System.nanoTime()
            rawSocket.connect(InetSocketAddress(InetAddress.getByName(ip), 443), timeoutMs)
            rawSocket.soTimeout = timeoutMs
            tcpMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0)

            val t1 = System.nanoTime()
            val peerHost = if (sniLess) ip else host
            val sslSocket = factory.createSocket(rawSocket, peerHost, 443, true) as SSLSocket
            if (sniLess) {
                runCatching {
                    val p = sslSocket.sslParameters
                    p.serverNames = emptyList()
                    sslSocket.sslParameters = p
                }
            }
            sslSocket.soTimeout = timeoutMs
            sslSocket.startHandshake()
            tlsMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t1)

            val cert = sslSocket.session.peerCertificates.firstOrNull() as? X509Certificate
            val sans = cert?.subjectAlternativeNames
                ?.filter { it.size >= 2 && it[0] == 2 }
                ?.mapNotNull { it[1]?.toString() }
                .orEmpty()
            certSummary = sans.take(3).joinToString(",")
            sanMatched = sans.any { pattern -> matchesSanHostRfc6125(host, pattern) }

            val t2 = System.nanoTime()
            val out = sslSocket.outputStream
            out.write("HEAD / HTTP/1.1\r\nHost: $host\r\nUser-Agent: Igonso-Probe\r\nConnection: close\r\n\r\n".toByteArray())
            out.flush()
            val line = sslSocket.inputStream.bufferedReader().readLine().orEmpty()
            httpMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t2)
            httpCode = Regex("""HTTP/\d(?:\.\d)?\s+(\d{3})""").find(line)?.groupValues?.get(1)?.toIntOrNull()
            sslSocket.close()

            val ok = httpCode != null && sanMatched
            return EhIpProbeEntry(
                host = host,
                ip = ip,
                sniLess = sniLess,
                reachable = ok,
                tcpMs = tcpMs,
                tlsMs = tlsMs,
                httpMs = httpMs,
                httpCode = httpCode,
                certSanMatched = sanMatched,
                certSummary = certSummary,
                error = if (ok) "" else "HTTP=$httpCode SAN=$certSummary",
            )
        } catch (err: Exception) {
            runCatching { rawSocket.close() }
            return EhIpProbeEntry(
                host = host,
                ip = ip,
                sniLess = sniLess,
                reachable = false,
                tcpMs = tcpMs,
                tlsMs = tlsMs,
                httpMs = httpMs,
                httpCode = httpCode,
                certSanMatched = sanMatched,
                certSummary = certSummary,
                error = "${err::class.java.simpleName}: ${err.message.orEmpty()}",
            )
        }
    }
}

data class EhDohProbeEntry(
    val serverId: String,
    val serverName: String,
    val ok: Boolean,
    val latencyMs: Long,
    val ips: List<String>,
    val error: String = "",
)

data class EhBatchCoverAudit(
    val attempted: Int,
    val succeeded: Int,
    val totalWallMs: Long,
    val avgMs: Long,
    val totalBytes: Long,
    val details: List<String>,
)

data class EhSpriteAudit(
    val ok: Boolean,
    val gid: Long,
    val sheetUrl: String,
    val sheetHost: String,
    val isHathHosted: Boolean,
    val downloadMs: Long,
    val bytes: Int,
    val croppedCount: Int,
    val cropMs: Long,
    val retriedFreshDetail: Boolean,
    val error: String = "",
)

data class EhPtokenAudit(
    val ok: Boolean,
    val gid: Long,
    val totalPages: Int,
    val checkedPages: List<Int>,
    val resolvedCount: Int,
    val elapsedMs: Long,
    val harvestedViaShowpage: Boolean,
    val details: List<String>,
)

/** Test 9: Live audit of E-Hentai `?nl=` node switching behavior (single vs cumulative nl). */
data class EhNlHopRecord(
    val mode: String, // "INITIAL" | "SINGLE_NL" | "CUMULATIVE_NL"
    val sentNls: List<String>,
    val returnedNode: String,
    val returnedNl: String,
    val latencyMs: Long,
)

data class EhNlProtocolAudit(
    val ok: Boolean,
    val gid: Long,
    val pageIndex: Int,
    val singleUniqueNodes: Int,
    val cumulativeUniqueNodes: Int,
    val hops: List<EhNlHopRecord>,
    val error: String = "",
)

/** Test 10: Front-page brand-new upload vs Popular classic gallery H@H comparison. */
data class EhGalleryBenchSlice(
    val label: String,
    val gid: Long,
    val successCount: Int,
    val totalPages: Int,
    val http404Count: Int,
    val avgMs: Long,
    val nlSwitches: Int,
    val errorSummary: String = "",
)

data class EhNewVsPopularAudit(
    val newGallery: EhGalleryBenchSlice?,
    val popularGallery: EhGalleryBenchSlice?,
)

/** Test 11: Multi-gallery official 3-part Sprite CDN vs 4-part volunteer H@H audit. */
data class EhSpriteCdnSample(
    val gid: Long,
    val host: String,
    val isOfficial3Part: Boolean,
    val resolvedIp: String,
    val blacklisted: Boolean,
    val ok: Boolean,
    val downloadMs: Long,
    val bytes: Int,
    val cropMs: Long,
    val sniLessTlsMs: Long? = null,
    val withSniTlsMs: Long? = null,
    val error: String = "",
)

data class EhSpriteCdnAudit(
    val samples: List<EhSpriteCdnSample>,
) {
    val okCount: Int get() = samples.count { it.ok }
}

/** Test 12: 15-page simulated real human reading experience (1.5s dwell per page). */
data class EhSimulatedReadingAudit(
    val gid: Long,
    val pagesSimulated: Int,
    val successCount: Int,
    val instantHitCount: Int, // <= 50ms perceived wait
    val avgPerceivedWaitMs: Long,
    val maxPerceivedWaitMs: Long,
    val heapUsedMb: Long,
    val totalNlSwitches: Int,
    val errors: List<String>,
)

/** Probes all built-in DoH resolvers against a non-blocked test domain to inspect ISP DoH health. */
object EhDohProber {
    suspend fun probeAllDohServers(testDomain: String = "example.com"): List<EhDohProbeEntry> = coroutineScope {
        builtinEhDohServers.map { server ->
            async(Dispatchers.IO) {
                val t0 = System.nanoTime()
                val dns = EhDohDns(
                    dohEnabledProvider = { true },
                    dohServerProvider = { server },
                    useBuiltinHostsProvider = { false },
                    fallbackSystemDns = okhttp3.Dns { throw IOException("No fallback during probe") },
                    enableFailover = false,
                )
                try {
                    val ips = dns.lookup(testDomain).mapNotNull { it.hostAddress }
                    val ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0)
                    EhDohProbeEntry(server.id, server.name, ips.isNotEmpty(), ms, ips)
                } catch (e: Exception) {
                    val ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0)
                    EhDohProbeEntry(server.id, server.name, false, ms, emptyList(), e.message ?: e::class.java.simpleName)
                } finally {
                    dns.close()
                }
            }
        }.awaitAll()
    }
}

/** Formats a clean, secret-sanitized, comprehensive Markdown diagnostic report for user feedback. */
object EhDiagnosticReportFormatter {
    fun buildMarkdownReport(
        appVersion: String,
        deviceSummary: String,
        config: EhNetworkConfig,
        authCookie: EhAuthCookie,
        dohCircuitOpen: Boolean = false,
        matrixResults: List<EhIpProbeEntry> = emptyList(),
        ehProbe: com.igonso.eh.model.ControlPlaneProbeResult? = null,
        exProbe: com.igonso.eh.model.ControlPlaneProbeResult? = null,
        coverAudit: EhBatchCoverAudit? = null,
        spriteAudit: EhSpriteAudit? = null,
        ptokenAudit: EhPtokenAudit? = null,
        benchmark: com.igonso.eh.pipeline.EhBenchmarkReport? = null,
        dohProbes: List<EhDohProbeEntry> = emptyList(),
        nlAudit: EhNlProtocolAudit? = null,
        newVsPopularAudit: EhNewVsPopularAudit? = null,
        spriteCdnAudit: EhSpriteCdnAudit? = null,
        simReadingAudit: EhSimulatedReadingAudit? = null,
        traces: List<EhTraceEvent> = emptyList(),
        hathNodes: List<HathNodeStats> = emptyList(),
        cooledClusters: List<HathClusterStats> = emptyList(),
        cooledClientIdsCount: Int = 0,
        metrics: EhPipelineMetrics? = null,
        lastCrashSummary: String = "",
    ): String = buildString {
        appendLine("# Igonso 深度诊断测试报告 (12 项体检)")
        appendLine("- 版本: `$appVersion` | 设备: `$deviceSummary`")
        appendLine("- 站点: `${config.site.name}` | 路由模式: `${config.routingMode.name}`")
        appendLine("- 内置直连池: `${config.useBuiltinHosts}` | 无SNI直连: `${config.sniBypassEnabled}` | DoH: `${config.dohEnabled}` (`${config.dohServerId}`, circuitOpen=`$dohCircuitOpen`)")
        val proxyLabel = if (config.proxy.type == com.igonso.eh.model.EhProxyType.SYSTEM) {
            "SYSTEM"
        } else {
            "${config.proxy.type} (custom)"
        }
        appendLine("- 代理配置: `$proxyLabel` | 自定义Hosts数: `${config.customHostIps.size}`")
        appendLine("- 登录态(已脱敏): loggedIn=`${authCookie.isLoggedIn}`, hasExAccess=`${authCookie.hasExAccess}`")
        if (lastCrashSummary.isNotBlank()) {
            appendLine("- **上次崩溃摘要**: `$lastCrashSummary`")
        }
        appendLine()

        if (matrixResults.isNotEmpty()) {
            val okTotal = matrixResults.count { it.reachable }
            appendLine("## 1. 内置 IP 矩阵 ($okTotal/${matrixResults.size} 可达)")
            matrixResults.groupBy { it.host }.forEach { (host, list) ->
                val oks = list.filter { it.reachable }
                val best = oks.minOfOrNull { it.tcpMs + it.tlsMs } ?: 0L
                val worst = oks.maxOfOrNull { it.tcpMs + it.tlsMs } ?: 0L
                val bestTcp = oks.minOfOrNull { it.tcpMs } ?: 0L
                appendLine("- `$host`: ${oks.size}/${list.size} OK (minTcp=${bestTcp}ms, handshake=${best}~${worst}ms)")
                list.filter { !it.reachable }.forEach { f ->
                    appendLine("  - [FAIL] `${f.ip}`: ${f.error}")
                }
            }
            appendLine()
        }

        if (ehProbe != null || exProbe != null) {
            appendLine("## 2-3. 表站 / 里站控制面探测")
            ehProbe?.let {
                appendLine("- E-Hentai: reachable=${it.reachable}, ${it.latencyMs}ms, http=${it.httpCode}, items=${it.galleryCountParsed}, err=${it.error}")
            }
            exProbe?.let {
                appendLine("- ExHentai: reachable=${it.reachable}, sadPanda=${it.sadPanda}, ${it.latencyMs}ms, http=${it.httpCode}, items=${it.galleryCountParsed}, err=${it.error}")
            }
            appendLine()
        }

        coverAudit?.let { c ->
            appendLine("## 4. 封面并发 (${c.succeeded}/${c.attempted}) wall=${c.totalWallMs}ms avg=${c.avgMs}ms ${c.totalBytes / 1024}KB")
            appendLine("- ${c.details.joinToString(" | ")}")
            appendLine()
        }

        spriteAudit?.let { s ->
            appendLine("## 5. 雪碧图专项 ok=${s.ok} #${s.gid} `${s.sheetHost}` dl=${s.downloadMs}ms ${s.bytes / 1024}KB crop=${s.croppedCount}/${s.cropMs}ms ${s.error}")
            appendLine()
        }

        ptokenAudit?.let { p ->
            val errLines = p.details.filter { it.contains("ERR") }
            appendLine("## 6. 跨页 ptoken ok=${p.ok} #${p.gid}(${p.totalPages}P) ${p.resolvedCount}/${p.checkedPages.size} ${p.checkedPages} in ${p.elapsedMs}ms harvest=${p.harvestedViaShowpage}")
            errLines.forEach { appendLine("- $it") }
            appendLine()
        }

        benchmark?.let { b ->
            appendLine("## 7. 8页管线压测 (#${b.gid}: ${b.successCount}/${b.pagesTested}) wall=${b.totalWallMs}ms avg=${b.avgPageMs}ms P50=${b.p50PageMs}ms P90=${b.p90PageMs}ms json=${(b.showpageRatio * 100).toInt()}% nl×${b.totalNlSwitches}")
            b.results.forEach { r ->
                if (r.fromDiskCache) {
                    appendLine("- P${r.pageIndex}: 0ms (${r.bytes / 1024}KB disk)")
                } else {
                    val shortNode = r.hathNode.substringBefore(".hath.network")
                    appendLine("- P${r.pageIndex}: ${r.totalMs}ms (m=${r.metaMs}/t=${r.ttfbMs}/b=${r.bodyMs}) ${r.bytes / 1024}KB ${r.throughputKbPerSec}KB/s nl×${r.nlSwitchCount} `$shortNode`")
                }
            }
            b.errors.forEach { appendLine("- ERR: $it") }
            appendLine()
        }

        if (dohProbes.isNotEmpty()) {
            val summary = dohProbes.joinToString(" | ") { d ->
                "${d.serverId}:${if (d.ok) "${d.latencyMs}ms" else "FAIL"}"
            }
            appendLine("## 8. DoH: $summary")
            appendLine()
        }

        nlAudit?.let { n ->
            val chainSummary = n.hops.joinToString(" -> ") { h ->
                "${h.mode.take(3)}:${h.returnedNode.substringBefore('.')} (${h.latencyMs}ms)"
            }
            appendLine("## 9a. nl审计 (#${n.gid} P${n.pageIndex}): 单nl=${n.singleUniqueNodes}节点 / 累计nl=${n.cumulativeUniqueNodes}节点 ${n.error}")
            appendLine("- $chainSummary")
            appendLine()
        }

        newVsPopularAudit?.let { nv ->
            appendLine("## 9b. 首页新本 vs 热门经典本对照压测")
            listOfNotNull(nv.newGallery, nv.popularGallery).forEach { s ->
                appendLine("- [${s.label}] #${s.gid}: ${s.successCount}/${s.totalPages} 成功, 404数=${s.http404Count}, avg=${s.avgMs}ms, nl×${s.nlSwitches} ${s.errorSummary}")
            }
            appendLine()
        }

        spriteCdnAudit?.let { sc ->
            appendLine("## 9c. 官方 3 段雪碧图 CDN 专项审计 (${sc.okCount}/${sc.samples.size})")
            sc.samples.forEach { s ->
                val tlsCmp = if (s.sniLessTlsMs != null || s.withSniTlsMs != null) {
                    " [TLS: noSni=${s.sniLessTlsMs ?: -1}ms vs sni=${s.withSniTlsMs ?: -1}ms]"
                } else ""
                appendLine("- [${if (s.ok) "OK" else "FAIL"}] #${s.gid} `${s.host}` (official3Part=${s.isOfficial3Part}, ip=${s.resolvedIp}, blacklisted=${s.blacklisted}): dl=${s.downloadMs}ms, ${s.bytes / 1024}KB, crop=${s.cropMs}ms$tlsCmp ${s.error}")
            }
            appendLine()
        }

        simReadingAudit?.let { sr ->
            val hitPct = if (sr.pagesSimulated > 0) (sr.instantHitCount * 100 / sr.pagesSimulated) else 0
            appendLine("## 9d. 15 页真实模拟阅读体感压测 (#${sr.gid})")
            appendLine("- 成功=${sr.successCount}/${sr.pagesSimulated}, 0ms瞬切命中=${sr.instantHitCount}/${sr.pagesSimulated} (${hitPct}%), 平均体感等待=${sr.avgPerceivedWaitMs}ms, 最大等待=${sr.maxPerceivedWaitMs}ms, 堆内存=${sr.heapUsedMb}MB, nl×${sr.totalNlSwitches}")
            sr.errors.forEach { appendLine("- ERR: $it") }
            appendLine()
        }

        if (metrics != null) {
            appendLine("## 10. 管线累计指标与错误阶段统计")
            appendLine("- loads=${metrics.totalLoads}, diskHits=${metrics.diskHits}, showpage=${metrics.showpageHits}, html=${metrics.htmlFallbacks}, nlSwitches=${metrics.nlSwitches}, stallsRescued=${metrics.bodyStallsRescued}, delayedRaces=${metrics.delayedRacesTriggered}, quota509=${metrics.quota509Errors}")
            val errByStage = traces.filter { !it.isSuccess }.groupingBy { it.errorStage.ifBlank { "UNKNOWN" } }.eachCount()
            if (errByStage.isNotEmpty()) {
                appendLine("- 错误按阶段分布: ${errByStage.entries.joinToString(", ") { "${it.key}=${it.value}" }}")
            }
            appendLine()
        }

        if (cooledClusters.isNotEmpty() || cooledClientIdsCount > 0) {
            appendLine("## 10a. H@H 死亡/慢速集群 (Top 6, 拉黑ID=$cooledClientIdsCount)")
            val now = System.currentTimeMillis()
            cooledClusters.take(6).forEach { c ->
                val state = when {
                    c.isSlowAliveOnly && c.isCooledDown(now) -> "SLOW"
                    c.isCooledDown(now) -> "COOLED"
                    else -> "WARN"
                }
                appendLine("- [$state] `*.${c.clusterKey.removeSuffix(".hath.network")}`: ok=${c.successCount}/fail=${c.failureCount}/stall=${c.stallCount}")
            }
            appendLine()
        }

        if (hathNodes.isNotEmpty()) {
            appendLine("## 10. H@H 节点健康 Top 6")
            for (n in hathNodes.take(6)) {
                appendLine("- `${n.nodeKey.replace(".hath.network", "")}`: ${(n.ewmaBytesPerSec / 1024).toInt()}KB/s, ttfb=${n.ewmaTtfbMs.toInt()}ms, ok=${n.successCount}/f=${n.failureCount}/s=${n.stallCount}")
            }
            appendLine()
        }

        val failedTraces = traces.filter { !it.isSuccess }.take(4)
        val okTraces = traces.filter { it.isSuccess }.take(4)
        val compactTraces = (failedTraces + okTraces).distinctBy { it.id }.sortedByDescending { it.timestampMs }.take(6)
        val localTimeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
        appendLine("## 11. 关键追踪 (${compactTraces.size}/${traces.size} 条)")
        for (t in compactTraces) {
            val ts = localTimeFmt.format(Date(t.timestampMs))
            val status = if (t.isSuccess) "HTTP ${t.httpCode}(${t.bytes / 1024}KB)" else "ERR@${t.errorStage}:${t.errorMessage.take(48)}"
            appendLine("- `[$ts][${t.channel}]` `${t.host.removeSuffix(".hath.network")}` `${t.connectedIp}` tot=${t.totalMs}ms | $status")
        }
    }
}
