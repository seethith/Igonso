package com.igonso.eh.network

import com.igonso.eh.model.EhRoutingMode
import com.igonso.eh.protocol.EhHttpException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Multi-IP sharded + hedged-racing cover & control-plane accelerator for `DIRECT_DOH` mode:
 * - Pins an independent OkHttpClient (independent TCP socket & ConnectionPool) to EACH verified
 *   `ehgt.org` IP (`62.112.8.152`, `185.132.132.76`, `185.132.132.79`) so cross-border TCP packet
 *   loss on one IP NEVER head-of-line blocks the other two IPs!
 * - `ehgt.org` covers consume ZERO E-Hentai Image Limits, so we shard by URL hash across the 3 IPs
 *   and launch an 800ms cross-IP hedged race whenever the primary IP stalls (plus 3rd-IP fallback).
 * - Also provides dual-IP 1.2s hedged racing for idempotent `e-hentai.org` GETs when cold/stalled.
 */
class EhMultiIpRacer(
    private val transport: EhDualChannelTransport,
    private val coverHedgeDelayMs: Long = 1_150L,
    private val exCoverHedgeDelayMs: Long = 2_200L,
    private val controlHedgeDelayMs: Long = 2_800L,
) {
    private val pinnedClients = ConcurrentHashMap<String, OkHttpClient>()
    // Shared OkHttp Dispatcher across ALL pinned IP & sprite clients:
    // 3+ pinned IPs share the same hostname (`ehgt.org` / `s.exhentai.org`), so `maxRequestsPerHost`
    // must be generous enough that independent IPs never queue behind each other!
    private val sharedDispatcher = Dispatcher().apply {
        maxRequests = 96
        maxRequestsPerHost = 36
    }
    private val trustManager = EhDirectSslSocketFactory.defaultTrustManagerAndFactory().second
    private val directSslFactory = EhDirectSslSocketFactory(
        sniBypassEnabledProvider = {
            transport.config.sniBypassEnabled && transport.config.routingMode == EhRoutingMode.DIRECT_DOH
        },
    )

    private val evictExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "igonso-racer-evict").apply { isDaemon = true }
    }

    fun evictAll() {
        val snapshot = pinnedClients.values.toList()
        pinnedClients.clear()
        evictExecutor.execute {
            snapshot.forEach { client -> runCatching { client.connectionPool.evictAll() } }
        }
    }

    private fun pruneStaleGenerationClients() {
        val currentPrefix = "${transport.networkGeneration}|"
        val stale = mutableListOf<OkHttpClient>()
        pinnedClients.entries.forEach { (k, client) ->
            if (!k.startsWith(currentPrefix) && pinnedClients.remove(k, client)) {
                stale += client
            }
        }
        if (stale.isNotEmpty()) {
            evictExecutor.execute {
                stale.forEach { c -> runCatching { c.connectionPool.evictAll() } }
            }
        }
    }

    /**
     * Fetches an `ehgt.org` or `s.exhentai.org` cover using multi-IP sharding + hedged racing.
     * - `ehgt.org` (3 LeaseWeb NL IPs): shards across proven-fast IPs with a 1.15s hedge delay
     *   (avoids cold-handshake 2x request storms while recovering fast from stalled TCP streams).
     * - `s.exhentai.org` (ExHentai origin IPs): attaches auth cookies + uses a gentler 2.2s hedge
     *   delay across top healthy IPs so ExHentai covers never serialize behind control HTML.
     * Falls back to `transport.controlClient` when not in `DIRECT_DOH` mode or for other hosts.
     */
    suspend fun fetchEhgtCoverRaced(
        url: String,
        referer: String,
    ): ByteArray = withContext(Dispatchers.IO) {
        val cfg = transport.config
        val host = url.toHttpUrlOrNull()?.host?.lowercase().orEmpty()
        val isEhgt = host == "ehgt.org" || host.endsWith(".ehgt.org")
        val isExStatic = host == "s.exhentai.org"
        val ips = if (cfg.routingMode == EhRoutingMode.DIRECT_DOH && cfg.useBuiltinHosts && (isEhgt || isExStatic)) {
            EhBuiltinHosts.ipsFor(host)?.takeIf { it.size >= 2 }
        } else null

        if (ips == null) {
            return@withContext executeSingleBytes(transport.controlClient, url, referer)
        }

        // Order IPs by live health ranker. Prefer sharding primary across proven-fast IPs (<900ms)
        // so slow European IPs experiencing TCP retransmissions are reserved as fallback!
        val ordered = transport.ipRanker
            .sortAddresses(ips.map { InetAddress.getByName(it) })
            .mapNotNull { it.hostAddress }
        val fastPool = ordered.filter { ip ->
            val ewma = transport.ipRanker.ewmaMsFor(ip)
            ewma == null || ewma < 900.0
        }.ifEmpty { ordered }.take(4)
        val primaryIp = fastPool[(url.hashCode() and 0x7fffffff) % fastPool.size]
        val remaining = ordered.filter { it != primaryIp }
        val secondaryIp = remaining.firstOrNull() ?: ordered.first()
        val tertiaryIp = remaining.getOrNull(1)

        raceBytesAcrossIps(
            url = url,
            referer = referer,
            primaryIp = primaryIp,
            secondaryIp = secondaryIp,
            tertiaryIp = tertiaryIp,
            hedgeDelayMs = if (isExStatic) exCoverHedgeDelayMs else coverHedgeDelayMs,
            includeCookies = isExStatic,
        )
    }

    /**
     * Fetches an official 3-part E-Hentai European Sprite CDN sheet (e.g. `zurswtyclg.hath.network`,
     * `sunvxqrqcj.hath.network`) in `DIRECT_DOH` mode using:
     * 1. SNI-less direct TLS (verified: official 3-part hosts return valid CA-signed `*.hath.network`
     *    certificates without plaintext SNI, avoiding domestic SNI throttling on LeaseWeb NL :443).
     * 2. Two independent TCP ConnectionPools with a 3.2s hedged race so a packet-loss-throttled
     *    international TCP stream never stalls a 200KB sprite sheet until the 13s timeout!
     * 3. Clean fallback to standard SNI if a future 3-part server rejects SNI-less handshakes.
     */
    suspend fun fetchOfficialSpriteHathRaced(
        url: String,
        referer: String,
        hedgeDelayMs: Long = 1_800L,
    ): ByteArray = withContext(Dispatchers.IO) {
        val cfg = transport.config
        if (cfg.routingMode != EhRoutingMode.DIRECT_DOH) {
            val spriteClient = transport.hathClient.newBuilder()
                .connectTimeout(4_000L, TimeUnit.MILLISECONDS)
                .readTimeout(10_000L, TimeUnit.MILLISECONDS)
                .callTimeout(14_000L, TimeUnit.MILLISECONDS)
                .build()
            return@withContext executeSingleBytes(spriteClient, url, referer)
        }

        val primaryClient = spriteHathClient(slot = 0, useSniLess = cfg.sniBypassEnabled)
        val hedgeClient = spriteHathClient(slot = 1, useSniLess = cfg.sniBypassEnabled)
        val raced = runCatching {
            supervisorScope {
                val primaryCall = newCoverCall(primaryClient, url, referer)
                val primaryTask = async { executeCallBytes(primaryCall) }
                var hedgeCall: Call? = null
                var hedgeTask: Deferred<Result<ByteArray>>? = null
                try {
                    val early = withTimeoutOrNull(hedgeDelayMs) { primaryTask.await() }
                    if (early != null && early.isSuccess) {
                        return@supervisorScope early.getOrThrow()
                    }
                    hedgeCall = newCoverCall(hedgeClient, url, referer)
                    hedgeTask = async { executeCallBytes(hedgeCall) }

                    if (early != null && early.isFailure) {
                        return@supervisorScope hedgeTask.await().getOrThrow()
                    }

                    val (firstRes, loserTask, loserCall) =
                        select<Triple<Result<ByteArray>, Deferred<Result<ByteArray>>, Call>> {
                            primaryTask.onAwait { Triple(it, hedgeTask, hedgeCall) }
                            hedgeTask.onAwait { Triple(it, primaryTask, primaryCall) }
                        }
                    if (firstRes.isSuccess) {
                        loserCall.cancel()
                        loserTask.cancel()
                        return@supervisorScope firstRes.getOrThrow()
                    }
                    loserTask.await().getOrThrow()
                } finally {
                    withContext(NonCancellable) {
                        if (primaryTask.isActive) {
                            primaryCall.cancel()
                            primaryTask.cancel()
                        }
                        if (hedgeTask?.isActive == true) {
                            hedgeCall?.cancel()
                            hedgeTask.cancel()
                        }
                    }
                }
            }
        }
        if (raced.isSuccess) return@withContext raced.getOrThrow()
        val firstErr = raced.exceptionOrNull()
        if (firstErr is CancellationException) throw firstErr

        // If SNI-less failed for any unexpected reason, fall back once to standard SNI
        if (cfg.sniBypassEnabled) {
            val stdClient = spriteHathClient(slot = 2, useSniLess = false)
            return@withContext executeSingleBytes(stdClient, url, referer)
        }
        throw checkNotNull(firstErr)
    }

    private fun spriteHathClient(slot: Int, useSniLess: Boolean): OkHttpClient {
        pruneStaleGenerationClients()
        val key = "${transport.networkGeneration}|sprite3|$slot|$useSniLess"
        return pinnedClients.computeIfAbsent(key) {
            val builder = OkHttpClient.Builder()
                .dispatcher(sharedDispatcher)
                // Separate pool per slot guarantees Hedge #2 opens a brand-new TCP flow!
                .connectionPool(ConnectionPool(4, 2, TimeUnit.MINUTES))
                .dns(transport.dohDns)
                .addNetworkInterceptor(EhDualChannelTransport.cleartextGuardInterceptor)
                .proxy(Proxy.NO_PROXY)
                .eventListenerFactory(
                    transport.diagnostics.createEventListenerFactory(
                        channel = if (slot == 0) "SPRITE-A" else if (slot == 1) "SPRITE-B" else "SPRITE-SNI",
                        dnsTraceLookup = { host -> transport.dohDns.lastTraceFor(host) },
                        sniModeLookup = { host ->
                            if (useSniLess && directSslFactory.shouldOmitSni(host)) "SNI-LESS雪碧图" else "标准TLS雪碧图"
                        },
                        ipRanker = transport.ipRanker,
                    )
                )
                .connectTimeout(4_000L, TimeUnit.MILLISECONDS)
                .readTimeout(10_000L, TimeUnit.MILLISECONDS)
                .callTimeout(14_000L, TimeUnit.MILLISECONDS)
                .retryOnConnectionFailure(true)
                .followRedirects(true)

            if (useSniLess) {
                builder.sslSocketFactory(directSslFactory, trustManager)
            }
            builder.build()
        }
    }

    /**
     * Races idempotent control-plane GET requests (list / detail / s/...) across `e-hentai.org`'s
     * two verified direct IPs whenever the first IP stalls beyond [controlHedgeDelayMs].
     * Strictly disabled on `exhentai.org` to avoid triggering strict ExHentai anti-flood IP bans.
     */
    suspend fun fetchControlHtmlRaced(
        url: String,
    ): Pair<String, String?> = withContext(Dispatchers.IO) {
        val cfg = transport.config
        val host = url.toHttpUrlOrNull()?.host?.lowercase().orEmpty()
        val isRaceAllowedHost = host == "e-hentai.org" || host == "www.e-hentai.org"
        val ips = if (
            isRaceAllowedHost &&
            cfg.routingMode == EhRoutingMode.DIRECT_DOH &&
            cfg.useBuiltinHosts &&
            cfg.baseUrlOverride.isNullOrBlank()
        ) {
            EhBuiltinHosts.ipsFor(host)?.takeIf { it.size >= 2 }
        } else null

        if (ips == null) {
            return@withContext executeSingleText(transport.controlClient, url)
        }

        val ordered = transport.ipRanker
            .sortAddresses(ips.map { InetAddress.getByName(it) })
            .mapNotNull { it.hostAddress }
        val primaryIp = ordered[0]
        val secondaryIp = ordered[1]

        raceTextAcrossIps(
            url = url,
            primaryIp = primaryIp,
            secondaryIp = secondaryIp,
            hedgeDelayMs = controlHedgeDelayMs,
        )
    }

    private suspend fun raceBytesAcrossIps(
        url: String,
        referer: String,
        primaryIp: String,
        secondaryIp: String,
        tertiaryIp: String?,
        hedgeDelayMs: Long,
        includeCookies: Boolean = false,
    ): ByteArray = supervisorScope {
        val primaryCall = newCoverCall(clientForPinnedIp(primaryIp, isCover = true, includeCookies = includeCookies), url, referer)
        val primaryTask = async { executeCallBytes(primaryCall) }
        var secondaryCall: Call? = null
        var secondaryTask: Deferred<Result<ByteArray>>? = null

        try {
            val early = withTimeoutOrNull(hedgeDelayMs) { primaryTask.await() }
            if (early != null && early.isSuccess) {
                return@supervisorScope early.getOrThrow()
            }
            if (early != null && early.isFailure) {
                transport.ipRanker.recordFailure(primaryIp)
            }

            secondaryCall = newCoverCall(clientForPinnedIp(secondaryIp, isCover = true, includeCookies = includeCookies), url, referer)
            secondaryTask = async { executeCallBytes(secondaryCall) }

            if (early != null && early.isFailure) {
                val secRes = secondaryTask.await()
                if (secRes.isSuccess) return@supervisorScope secRes.getOrThrow()
                transport.ipRanker.recordFailure(secondaryIp)
                if (tertiaryIp != null) {
                    val tertCall = newCoverCall(clientForPinnedIp(tertiaryIp, isCover = true, includeCookies = includeCookies), url, referer)
                    val tertRes = executeCallBytes(tertCall)
                    if (tertRes.isSuccess) return@supervisorScope tertRes.getOrThrow()
                    transport.ipRanker.recordFailure(tertiaryIp)
                    throw checkNotNull(tertRes.exceptionOrNull())
                }
                throw checkNotNull(secRes.exceptionOrNull())
            }

            // Both primary and secondary are live — first success wins, cancel loser immediately!
            val (firstIp, firstRes, loserIp, loserTask, loserCall) =
                select<RacedBytesResult> {
                    primaryTask.onAwait { RacedBytesResult(primaryIp, it, secondaryIp, secondaryTask, secondaryCall) }
                    secondaryTask.onAwait { RacedBytesResult(secondaryIp, it, primaryIp, primaryTask, primaryCall) }
                }
            if (firstRes.isSuccess) {
                loserCall.cancel()
                loserTask.cancel()
                return@supervisorScope firstRes.getOrThrow()
            }
            transport.ipRanker.recordFailure(firstIp)
            val secondRes = loserTask.await()
            if (secondRes.isSuccess) return@supervisorScope secondRes.getOrThrow()
            transport.ipRanker.recordFailure(loserIp)
            if (tertiaryIp != null) {
                val tertCall = newCoverCall(clientForPinnedIp(tertiaryIp, isCover = true, includeCookies = includeCookies), url, referer)
                val tertRes = executeCallBytes(tertCall)
                if (tertRes.isSuccess) return@supervisorScope tertRes.getOrThrow()
                transport.ipRanker.recordFailure(tertiaryIp)
                throw checkNotNull(tertRes.exceptionOrNull())
            }
            throw checkNotNull(secondRes.exceptionOrNull() ?: firstRes.exceptionOrNull())
        } finally {
            withContext(NonCancellable) {
                if (primaryTask.isActive) {
                    primaryCall.cancel()
                    primaryTask.cancel()
                }
                if (secondaryTask?.isActive == true) {
                    secondaryCall?.cancel()
                    secondaryTask.cancel()
                }
            }
        }
    }

    private data class RacedBytesResult(
        val winnerIp: String,
        val result: Result<ByteArray>,
        val loserIp: String,
        val loserTask: Deferred<Result<ByteArray>>,
        val loserCall: Call,
    )

    private suspend fun raceTextAcrossIps(
        url: String,
        primaryIp: String,
        secondaryIp: String,
        hedgeDelayMs: Long,
    ): Pair<String, String?> = supervisorScope {
        val primaryCall = newHtmlCall(clientForPinnedIp(primaryIp, isCover = false), url)
        val primaryTask = async { executeCallText(primaryCall) }
        var secondaryCall: Call? = null
        var secondaryTask: Deferred<Result<Pair<String, String?>>>? = null

        try {
            val early = withTimeoutOrNull(hedgeDelayMs) { primaryTask.await() }
            if (early != null && early.isSuccess) {
                return@supervisorScope early.getOrThrow()
            }

            secondaryCall = newHtmlCall(clientForPinnedIp(secondaryIp, isCover = false), url)
            secondaryTask = async { executeCallText(secondaryCall) }

            if (early != null && early.isFailure) {
                return@supervisorScope secondaryTask.await().getOrThrow()
            }

            val (firstRes, loserTask, loserCall) = select<Triple<Result<Pair<String, String?>>, Deferred<Result<Pair<String, String?>>>, Call>> {
                primaryTask.onAwait { Triple(it, secondaryTask, secondaryCall) }
                secondaryTask.onAwait { Triple(it, primaryTask, primaryCall) }
            }
            if (firstRes.isSuccess) {
                loserCall.cancel()
                loserTask.cancel()
                return@supervisorScope firstRes.getOrThrow()
            }
            loserTask.await().getOrThrow()
        } finally {
            withContext(NonCancellable) {
                if (primaryTask.isActive) {
                    primaryCall.cancel()
                    primaryTask.cancel()
                }
                if (secondaryTask?.isActive == true) {
                    secondaryCall?.cancel()
                    secondaryTask.cancel()
                }
            }
        }
    }

    private fun clientForPinnedIp(ip: String, isCover: Boolean, includeCookies: Boolean = !isCover): OkHttpClient {
        pruneStaleGenerationClients()
        val key = "${transport.networkGeneration}|$ip|$isCover|$includeCookies"
        return pinnedClients.computeIfAbsent(key) {
            val cfg = transport.config
            val pinnedAddr = listOf(InetAddress.getByName(ip))
            val builder = OkHttpClient.Builder()
                .dispatcher(sharedDispatcher)
                .connectionPool(ConnectionPool(6, 3, TimeUnit.MINUTES))
                .apply {
                    if (includeCookies) cookieJar(transport.cookieJar)
                }
                .addNetworkInterceptor(EhDualChannelTransport.cleartextGuardInterceptor)
                // Only pin IP for hosts that own this IP; delegate cross-host 301/302 redirects to normal DoH DNS!
                .dns(Dns { lookupHost ->
                    val ipsForLookup = EhBuiltinHosts.ipsFor(lookupHost)
                    if (ipsForLookup != null && ip in ipsForLookup) {
                        pinnedAddr
                    } else {
                        transport.dohDns.lookup(lookupHost)
                    }
                })
                .proxy(Proxy.NO_PROXY)
                .eventListenerFactory(
                    transport.diagnostics.createEventListenerFactory(
                        channel = if (isCover) "COVER[$ip]" else "CTRL[$ip]",
                        dnsTraceLookup = { traceHost ->
                            val ipsForLookup = EhBuiltinHosts.ipsFor(traceHost)
                            if (ipsForLookup != null && ip in ipsForLookup) {
                                EhDnsTrace(traceHost, EhDnsResolutionSource.BUILTIN_HOSTS, listOf(ip))
                            } else {
                                transport.dohDns.lastTraceFor(traceHost)
                            }
                        },
                        sniModeLookup = { host ->
                            if (directSslFactory.shouldOmitSni(host)) "SNI-LESS竞速" else "标准TLS"
                        },
                        ipRanker = transport.ipRanker,
                    )
                )
                .connectTimeout(if (isCover) 3_000L else cfg.controlConnectTimeoutSec * 1_000L, TimeUnit.MILLISECONDS)
                .readTimeout(if (isCover) 6_000L else cfg.controlReadTimeoutSec * 1_000L, TimeUnit.MILLISECONDS)
                .callTimeout(if (isCover) 8_000L else 14_000L, TimeUnit.MILLISECONDS)
                .retryOnConnectionFailure(false)
                .followRedirects(true)
                .followSslRedirects(false)

            if (cfg.sniBypassEnabled) {
                builder.sslSocketFactory(directSslFactory, trustManager)
            }
            builder.build()
        }
    }

    private fun newCoverCall(client: OkHttpClient, url: String, referer: String): Call =
        client.newCall(
            Request.Builder()
                .url(url)
                .get()
                .header("User-Agent", EhDualChannelTransport.DEFAULT_USER_AGENT)
                .header("Accept", "image/webp,image/*,*/*;q=0.8")
                .header("Referer", referer)
                .build()
        )

    private fun newHtmlCall(client: OkHttpClient, url: String): Call =
        client.newCall(
            Request.Builder()
                .url(url)
                .get()
                .header("User-Agent", EhDualChannelTransport.DEFAULT_USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                .build()
        )

    private suspend fun executeCallBytes(call: Call): Result<ByteArray> = try {
        val bytes = awaitCall(call) { resp ->
            if (!resp.isSuccessful) throw EhHttpException(resp.code)
            val data = resp.body.bytes()
            if (data.size <= 64) throw IOException("封面响应过小 (${data.size}B)")
            data
        }
        Result.success(bytes)
    } catch (ce: CancellationException) {
        throw ce
    } catch (t: Throwable) {
        Result.failure(t)
    }

    private suspend fun executeCallText(call: Call): Result<Pair<String, String?>> = try {
        val pair = awaitCall(call) { resp ->
            if (!resp.isSuccessful) throw EhHttpException(resp.code)
            resp.body.string() to resp.header("Content-Type")
        }
        Result.success(pair)
    } catch (ce: CancellationException) {
        throw ce
    } catch (t: Throwable) {
        Result.failure(t)
    }

    private suspend fun executeSingleBytes(client: OkHttpClient, url: String, referer: String): ByteArray =
        awaitCall(newCoverCall(client, url, referer)) { resp ->
            if (!resp.isSuccessful) throw EhHttpException(resp.code)
            resp.body.bytes()
        }

    private suspend fun executeSingleText(client: OkHttpClient, url: String): Pair<String, String?> =
        awaitCall(newHtmlCall(client, url)) { resp ->
            if (!resp.isSuccessful) throw EhHttpException(resp.code)
            resp.body.string() to resp.header("Content-Type")
        }

    private suspend fun <T> awaitCall(call: Call, transform: (Response) -> T): T =
        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { runCatching { call.cancel() } }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    if (!cont.isActive) {
                        response.close()
                        return
                    }
                    try {
                        val value = response.use(transform)
                        if (cont.isActive) cont.resume(value)
                    } catch (t: Throwable) {
                        if (cont.isActive) cont.resumeWithException(t)
                    }
                }
            })
        }
}
