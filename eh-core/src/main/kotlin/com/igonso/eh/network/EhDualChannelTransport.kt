package com.igonso.eh.network

import com.igonso.eh.model.EhNetworkConfig
import com.igonso.eh.model.EhProxyType
import com.igonso.eh.model.EhRoutingMode
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.io.IOException
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * Dual-channel OkHttp transport engine:
 * - Channel A (Control Plane): Main site HTML, `api.php`, `home.php`, covers (`ehgt.org`).
 *   In DIRECT_DOH mode, uses `EhBuiltinHosts` (ranked by `EhIpHealthRanker`) + `EhDirectSslSocketFactory`
 *   (SNI-less TLS with full CA & HostnameVerifier verification) to bypass both DNS poisoning and SNI RST.
 * - Channel B (Data Plane): Global `*.hath.network` image servers.
 *   Uses independent ConnectionPool, higher concurrency, aggressive timeouts, and supports SPLIT routing.
 * - Both channels attach `EhDiagnosticRecorder` EventListeners for real-time stage-by-stage telemetry.
 */
class EhDualChannelTransport(
    initialConfig: EhNetworkConfig = EhNetworkConfig(),
    val cookieJar: EhCookieJar = EhCookieJar(),
    val hathHealth: HathNodeHealthRegistry = HathNodeHealthRegistry(),
    val ipRanker: EhIpHealthRanker = EhIpHealthRanker(),
    val diagnostics: EhDiagnosticRecorder = EhDiagnosticRecorder(),
) {
    @Volatile
    var config: EhNetworkConfig = initialConfig
        private set

    private val generationCounter = AtomicLong(1L)
    val networkGeneration: Long get() = generationCounter.get()

    val dohDns: EhDohDns = EhDohDns(
        dohEnabledProvider = { config.dohEnabled },
        dohServerProvider = { resolveEhDohServer(config.dohServerId, config.customDohUrl) },
        preferIpv6Provider = { config.preferIpv6 },
        useBuiltinHostsProvider = {
            config.useBuiltinHosts && config.routingMode == EhRoutingMode.DIRECT_DOH
        },
        customHostsProvider = {
            if (config.routingMode == EhRoutingMode.DIRECT_DOH) config.customHostIps else emptyMap()
        },
        ipRanker = ipRanker,
    )

    private val defaultTrustManager = EhDirectSslSocketFactory.defaultTrustManagerAndFactory().second
    private val directSslSocketFactory = EhDirectSslSocketFactory(
        sniBypassEnabledProvider = {
            config.sniBypassEnabled && config.routingMode != EhRoutingMode.FULL_PROXY
        },
    )

    @Volatile
    private var controlPool = ConnectionPool(12, 5, TimeUnit.MINUTES)
    @Volatile
    private var hathPool = ConnectionPool(24, 3, TimeUnit.MINUTES)
    @Volatile
    private var proxyFallbackPool = ConnectionPool(8, 2, TimeUnit.MINUTES)

    @Volatile
    private var _controlClient: OkHttpClient = buildControlClient(initialConfig)

    @Volatile
    private var _hathClient: OkHttpClient = buildHathClient(initialConfig)

    @Volatile
    private var _hathProxyFallbackClient: OkHttpClient? = buildHathProxyFallbackClient(initialConfig)

    val controlClient: OkHttpClient get() = _controlClient
    val hathClient: OkHttpClient get() = _hathClient

    /**
     * Routes image downloads to the exact right channel:
     * - In `SPLIT_CONTROL_PROXY_HATH_DIRECT`, non-H@H official origin URLs (e.g. `e-hentai.org` /
     *   `exhentai.org` when `EhHathPolicy.DISABLED` is active) must go through the proxied
     *   [controlClient] rather than the `NO_PROXY` [hathClient].
     * - All `*.hath.network` nodes (volunteer 4-part + official 3-part) and direct/full-proxy
     *   images use [hathClient] (which now carries SNI-less TLS for eligible hosts & domain-scoped cookies).
     */
    fun imageClientForUrl(url: String): OkHttpClient {
        val cfg = config
        if (cfg.routingMode == EhRoutingMode.SPLIT_CONTROL_PROXY_HATH_DIRECT) {
            val host = url.toHttpUrlOrNull()?.host?.lowercase().orEmpty()
            if (host.isNotBlank() && !EhBuiltinHosts.isHathHost(host)) {
                return controlClient
            }
        }
        return hathClient
    }

    /**
     * Non-null ONLY in `SPLIT_CONTROL_PROXY_HATH_DIRECT` mode: routes a single stubborn H@H image
     * through the user's configured proxy when all direct H@H nodes fail, eliminating dead pages
     * while keeping 95%+ of traffic on fast zero-proxy direct H@H!
     */
    val hathProxyFallbackClient: OkHttpClient? get() = _hathProxyFallbackClient

    private val evictExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "igonso-pool-evict").apply { isDaemon = true }
    }

    @Synchronized
    fun updateConfig(newConfig: EhNetworkConfig) {
        config = newConfig
        dohDns.clearCache()
        ipRanker.clear()
        // Swap in FRESH ConnectionPools BEFORE asynchronously evicting old pools so new clients
        // NEVER race against old-pool eviction or inherit stale-IP sockets!
        val oldControl = controlPool
        val oldHath = hathPool
        val oldProxy = proxyFallbackPool
        val oldControlClient = _controlClient
        val oldHathClient = _hathClient
        val oldProxyClient = _hathProxyFallbackClient
        controlPool = ConnectionPool(12, 5, TimeUnit.MINUTES)
        hathPool = ConnectionPool(24, 3, TimeUnit.MINUTES)
        proxyFallbackPool = ConnectionPool(8, 2, TimeUnit.MINUTES)
        generationCounter.incrementAndGet()
        _controlClient = buildControlClient(newConfig)
        _hathClient = buildHathClient(newConfig)
        _hathProxyFallbackClient = buildHathProxyFallbackClient(newConfig)
        evictExecutor.execute {
            runCatching { oldControl.evictAll() }
            runCatching { oldHath.evictAll() }
            runCatching { oldProxy.evictAll() }
            runCatching { oldControlClient.dispatcher.executorService.shutdown() }
            runCatching { oldHathClient.dispatcher.executorService.shutdown() }
            runCatching { oldProxyClient?.dispatcher?.executorService?.shutdown() }
        }
    }

    @Synchronized
    fun evictAllConnections() {
        val oldControl = controlPool
        val oldHath = hathPool
        val oldProxy = proxyFallbackPool
        val oldControlClient = _controlClient
        val oldHathClient = _hathClient
        val oldProxyClient = _hathProxyFallbackClient
        controlPool = ConnectionPool(12, 5, TimeUnit.MINUTES)
        hathPool = ConnectionPool(24, 3, TimeUnit.MINUTES)
        proxyFallbackPool = ConnectionPool(8, 2, TimeUnit.MINUTES)
        dohDns.clearCache()
        ipRanker.clear()
        generationCounter.incrementAndGet()
        _controlClient = buildControlClient(config)
        _hathClient = buildHathClient(config)
        _hathProxyFallbackClient = buildHathProxyFallbackClient(config)
        evictExecutor.execute {
            runCatching { oldControl.evictAll() }
            runCatching { oldHath.evictAll() }
            runCatching { oldProxy.evictAll() }
            runCatching { oldControlClient.dispatcher.executorService.shutdown() }
            runCatching { oldHathClient.dispatcher.executorService.shutdown() }
            runCatching { oldProxyClient?.dispatcher?.executorService?.shutdown() }
        }
    }

    fun close() {
        runCatching { controlPool.evictAll() }
        runCatching { hathPool.evictAll() }
        runCatching { proxyFallbackPool.evictAll() }
        runCatching { _controlClient.dispatcher.executorService.shutdown() }
        runCatching { _hathClient.dispatcher.executorService.shutdown() }
        runCatching { _hathProxyFallbackClient?.dispatcher?.executorService?.shutdown() }
        runCatching { dohDns.close() }
        runCatching { evictExecutor.shutdownNow() }
    }

    /**
     * Proxy-aware DNS selection:
     * - HTTP / SYSTEM proxy: OkHttp sends `CONNECT host:port` directly to the proxy without resolving
     *   target domains locally; using `Dns.SYSTEM` resolves only the proxy host (zero DoH leak).
     * - SOCKS5 proxy: OkHttp resolves target hosts locally BEFORE passing the IP to SOCKS5; using
     *   `Dns.SYSTEM` in Mainland China returns GFW-poisoned IPs for EH/EX! Route target domains
     *   through anti-poisoning [dohDns] while keeping the proxy's own host / LAN hosts on `Dns.SYSTEM`.
     */
    internal fun dnsForProxiedClient(cfg: EhNetworkConfig): Dns {
        if (cfg.proxy.type != EhProxyType.SOCKS5) return Dns.SYSTEM
        val proxyHost = cfg.proxy.host.trim().lowercase()
        return Dns { hostname ->
            val h = hostname.trim().lowercase()
            val isLocalOrProxy = h == proxyHost ||
                h == "localhost" ||
                h == "127.0.0.1" ||
                h == "::1" ||
                !h.contains('.') ||
                h.endsWith(".local") ||
                h.endsWith(".lan")
            if (isLocalOrProxy) Dns.SYSTEM.lookup(hostname) else dohDns.lookup(hostname)
        }
    }

    private fun buildControlClient(cfg: EhNetworkConfig): OkHttpClient {
        val dispatcher = Dispatcher().apply {
            maxRequests = 48
            maxRequestsPerHost = 16
        }
        val effectiveDns = if (cfg.routingMode == EhRoutingMode.DIRECT_DOH) dohDns else dnsForProxiedClient(cfg)
        val builder = OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(controlPool)
            .cookieJar(cookieJar)
            .dns(effectiveDns)
            .addNetworkInterceptor(cleartextGuardInterceptor)
            .eventListenerFactory(
                diagnostics.createEventListenerFactory(
                    channel = "CONTROL",
                    dnsTraceLookup = { host -> dohDns.lastTraceFor(host) },
                    sniModeLookup = { host ->
                        when {
                            cfg.routingMode != EhRoutingMode.DIRECT_DOH -> "PROXY(${cfg.proxy.type})"
                            directSslSocketFactory.shouldOmitSni(host) -> "SNI-LESS直连"
                            else -> "标准TLS"
                        }
                    },
                    ipRanker = ipRanker,
                )
            )
            .connectTimeout(cfg.controlConnectTimeoutSec, TimeUnit.SECONDS)
            .readTimeout(cfg.controlReadTimeoutSec, TimeUnit.SECONDS)
            .callTimeout(cfg.controlConnectTimeoutSec * 2 + cfg.controlReadTimeoutSec, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(false)

        if (cfg.routingMode == EhRoutingMode.DIRECT_DOH && cfg.sniBypassEnabled) {
            builder.sslSocketFactory(directSslSocketFactory, defaultTrustManager)
        }

        when (cfg.routingMode) {
            EhRoutingMode.DIRECT_DOH -> builder.proxy(Proxy.NO_PROXY)
            EhRoutingMode.SPLIT_CONTROL_PROXY_HATH_DIRECT,
            EhRoutingMode.FULL_PROXY -> applyProxy(builder, cfg)
        }
        return builder.build()
    }

    private fun buildHathClient(cfg: EhNetworkConfig): OkHttpClient {
        val dispatcher = Dispatcher().apply {
            maxRequests = 48
            maxRequestsPerHost = 12
        }
        val effectiveDns = if (cfg.routingMode == EhRoutingMode.FULL_PROXY) dnsForProxiedClient(cfg) else dohDns
        val builder = OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(hathPool)
            .cookieJar(cookieJar)
            .dns(effectiveDns)
            .addNetworkInterceptor(cleartextGuardInterceptor)
            .eventListenerFactory(
                diagnostics.createEventListenerFactory(
                    channel = "HATH",
                    dnsTraceLookup = { host -> dohDns.lastTraceFor(host) },
                    sniModeLookup = { host ->
                        when {
                            cfg.routingMode == EhRoutingMode.FULL_PROXY -> "PROXY(${cfg.proxy.type})"
                            cfg.sniBypassEnabled && directSslSocketFactory.shouldOmitSni(host) -> "SNI-LESS官方源"
                            else -> "H@H直连"
                        }
                    },
                    ipRanker = ipRanker,
                )
            )
            .connectTimeout(cfg.hathConnectTimeoutSec, TimeUnit.SECONDS)
            .readTimeout(cfg.hathReadTimeoutSec, TimeUnit.SECONDS)
            .callTimeout(cfg.hathCallTimeoutSec, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)

        if (cfg.routingMode != EhRoutingMode.FULL_PROXY && cfg.sniBypassEnabled) {
            builder.sslSocketFactory(directSslSocketFactory, defaultTrustManager)
        }

        when (cfg.routingMode) {
            EhRoutingMode.DIRECT_DOH,
            EhRoutingMode.SPLIT_CONTROL_PROXY_HATH_DIRECT -> builder.proxy(Proxy.NO_PROXY)
            EhRoutingMode.FULL_PROXY -> applyProxy(builder, cfg)
        }
        return builder.build()
    }

    private fun buildHathProxyFallbackClient(cfg: EhNetworkConfig): OkHttpClient? {
        if (cfg.routingMode != EhRoutingMode.SPLIT_CONTROL_PROXY_HATH_DIRECT) return null
        if (cfg.proxy.type != EhProxyType.SYSTEM && cfg.proxy.toJavaProxy() == null) return null
        val builder = OkHttpClient.Builder()
            .dispatcher(Dispatcher().apply {
                maxRequests = 16
                maxRequestsPerHost = 6
            })
            .connectionPool(proxyFallbackPool)
            .dns(dnsForProxiedClient(cfg))
            .addNetworkInterceptor(cleartextGuardInterceptor)
            .eventListenerFactory(
                diagnostics.createEventListenerFactory(
                    channel = "HATH-PROXY",
                    dnsTraceLookup = { host -> dohDns.lastTraceFor(host) },
                    sniModeLookup = { _ -> "分流代理兜底(${cfg.proxy.type})" },
                    ipRanker = ipRanker,
                )
            )
            .connectTimeout(8L, TimeUnit.SECONDS)
            .readTimeout(15L, TimeUnit.SECONDS)
            .callTimeout(25L, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
        applyProxy(builder, cfg)
        return builder.build()
    }

    private fun applyProxy(builder: OkHttpClient.Builder, cfg: EhNetworkConfig) {
        if (cfg.proxy.type == EhProxyType.SYSTEM) {
            builder.proxySelector(systemProxySelector())
        } else {
            val proxy = cfg.proxy.toJavaProxy()
            if (proxy != null) {
                builder.proxy(proxy)
            } else {
                builder.proxy(Proxy.NO_PROXY)
            }
        }
    }

    private fun systemProxySelector(): ProxySelector = object : ProxySelector() {
        override fun select(uri: URI?): List<Proxy> {
            if (uri == null) return listOf(Proxy.NO_PROXY)
            val host = uri.host?.lowercase().orEmpty()
            if (host == "localhost" || host == "127.0.0.1") return listOf(Proxy.NO_PROXY)
            return runCatching {
                ProxySelector.getDefault()?.select(uri)?.takeIf { it.isNotEmpty() }
            }.getOrNull() ?: listOf(Proxy.NO_PROXY)
        }

        override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) = Unit
    }

    companion object {
        const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"

        internal val cleartextGuardInterceptor = okhttp3.Interceptor { chain ->
            val req = chain.request()
            if (!req.url.isHttps && !isAllowedCleartextHost(req.url.host)) {
                throw IOException("已拦截非 HTTPS 明文连接：${req.url.host}")
            }
            chain.proceed(req)
        }

        /** Cleartext HTTP in :eh-core is strictly limited to local loopback test servers and legacy port-80 H@H nodes. */
        fun isAllowedCleartextHost(host: String): Boolean {
            val h = host.trim().lowercase()
            return h == "localhost" ||
                h == "127.0.0.1" ||
                h == "::1" ||
                h == "hath.network" ||
                h.endsWith(".hath.network")
        }
    }
}
