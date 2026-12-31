package com.igonso.eh.pipeline

import com.igonso.eh.network.EhDualChannelTransport
import com.igonso.eh.network.HathCallPhaseTag
import com.igonso.eh.protocol.EhException
import com.igonso.eh.protocol.EhHttpException
import com.igonso.eh.protocol.EhQuotaExceededException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

class EhBackgroundPreempted : Exception("后台预取让出网络槽位")

class EhHathBodyStallException(
    val url: String,
    val observedBytesPerSec: Long,
    message: String = "H@H 节点掉速熔断 (${observedBytesPerSec / 1024} KB/s)",
) : EhException(message)

data class EhDownloadedFile(
    val file: File,
    val url: String,
    val bytes: Long,
    val ttfbMs: Long,
    val bodyMs: Long,
)

/**
 * Single-stream H@H image downloader with aggressive Body-Stall watchdog:
 * - Enforces header timeout so dead volunteer nodes abort fast
 * - Monitors streaming throughput during body read; if average speed drops below
 *   [bodyStallMinBytesPerSec] after [bodyStallGraceMs] with >= [bodyStallMinRemainingBytes] left,
 *   aborts the TCP socket immediately and throws [EhHathBodyStallException] so the pipeline can
 *   trigger E-Hentai's `?nl=` node switch without wasting 20–30 seconds waiting on a dead node.
 */
class EhBodyStallFetcher(
    private val clientProvider: () -> OkHttpClient,
    private val urlClientProvider: ((String) -> OkHttpClient)? = null,
    private val headersTimeoutMs: Long = DEFAULT_HEADERS_TIMEOUT_MS,
    private val fallbackHeadersTimeoutMs: Long = 8_500L,
    private val tlsHandshakeTimeoutMs: Long = DEFAULT_TLS_TIMEOUT_MS,
    private val fallbackTlsHandshakeTimeoutMs: Long = 6_000L,
    private val bodyStallGraceMs: Long = 1_500L,
    private val bodyStallMinBytesPerSec: Long = 55L * 1024L,
    private val fallbackBodyStallGraceMs: Long = 3_500L,
    private val fallbackBodyStallMinBytesPerSec: Long = 8L * 1024L,
    private val bodyStallMinRemainingBytes: Long = 48L * 1024L,
    private val maxImageBytes: Long = 40L * 1024L * 1024L,
    private val clockMillis: () -> Long = { TimeUnit.NANOSECONDS.toMillis(System.nanoTime()) },
) {
    suspend fun fetchToTempFile(
        url: String,
        referer: String,
        tempFileFactory: () -> File,
        acquirePermit: suspend () -> EhNetworkPermit,
        shouldPreempt: () -> Boolean,
        attemptIndex: Int = 0,
        relaxWatchdogs: Boolean = false,
        disableBodyStall: Boolean = false,
        overrideClient: OkHttpClient? = null,
        onPermitAcquired: (() -> Unit)? = null,
        onBodyProgress: ((bytesRead: Long, contentLength: Long, elapsedMs: Long) -> Unit)? = null,
    ): EhDownloadedFile {
        var permit: EhNetworkPermit? = null
        var call: Call? = null
        var response: Response? = null
        var tempFile: File? = null
        val stalledRate = AtomicLong(-1L)
        val preempted = AtomicBoolean(false)
        try {
            permit = acquirePermit()
            if (shouldPreempt()) throw EhBackgroundPreempted()
            onPermitAcquired?.invoke()

            val startedAt = clockMillis()
            val phaseTag = HathCallPhaseTag()
            val useRelaxed = relaxWatchdogs || attemptIndex >= 2
            val (effectiveHeadersTimeout, effectiveTlsTimeout) = resolvePortAwareTimeouts(
                url = url,
                useRelaxed = useRelaxed,
            )
            val effectiveStallGrace = if (useRelaxed) fallbackBodyStallGraceMs else bodyStallGraceMs
            val effectiveStallMinRate = if (useRelaxed) fallbackBodyStallMinBytesPerSec else bodyStallMinBytesPerSec
            val req = Request.Builder()
                .url(url)
                .get()
                .tag(HathCallPhaseTag::class.java, phaseTag)
                .header("User-Agent", EhDualChannelTransport.DEFAULT_USER_AGENT)
                .header("Accept", "image/webp,image/avif,image/*,*/*;q=0.8")
                .header("Referer", referer)
                .build()

            val baseClient = overrideClient ?: urlClientProvider?.invoke(url) ?: clientProvider()
            val effectiveClient = if (disableBodyStall && overrideClient == null) {
                // Slow-alive rescue / final attempt: keep readTimeout >= fallbackHeadersTimeoutMs (9.5s)
                // and callTimeout=45s so genuine 15-150KB/s streams finish cleanly while ZOMBIE_IDLE_MS=4.5s
                // in the body watchdog aborts true zero-byte zombies fast!
                baseClient.newBuilder()
                    .readTimeout(9_500L, TimeUnit.MILLISECONDS)
                    .callTimeout(45_000L, TimeUnit.MILLISECONDS)
                    .build()
            } else {
                baseClient
            }
            call = effectiveClient.newCall(req)
            response = awaitResponseHeaders(
                call = call,
                phaseTag = phaseTag,
                effectiveHeadersTimeoutMs = effectiveHeadersTimeout,
                effectiveTlsTimeoutMs = effectiveTlsTimeout,
                shouldPreempt = shouldPreempt,
            )
            val ttfbMs = (clockMillis() - startedAt).coerceAtLeast(0L)

            val finalPath = response.request.url.encodedPath
            if (response.code == 509 ||
                finalPath.endsWith("/509.gif", ignoreCase = true) ||
                finalPath.endsWith("/509s.gif", ignoreCase = true)
            ) {
                throw EhQuotaExceededException()
            }
            if (!response.isSuccessful) {
                throw EhHttpException(response.code, "H@H HTTP ${response.code}")
            }
            val contentType = response.header("Content-Type").orEmpty()
            if (contentType.isNotBlank() &&
                !contentType.startsWith("image/", ignoreCase = true) &&
                !contentType.contains("octet-stream", ignoreCase = true)
            ) {
                throw EhException("H@H 返回非图片内容 ($contentType)")
            }
            val contentLength = response.body.contentLength()
            if (contentLength == 0L) throw EhException("H@H 返回 0 字节响应")
            if (contentLength > maxImageBytes) throw EhException("图片体积超出限制 ($contentLength)")

            tempFile = tempFileFactory()
            val bytesRead = AtomicLong(0L)
            val bodyStart = clockMillis()
            val lastByteAt = AtomicLong(bodyStart)

            val totalBytes = coroutineScope {
                val finished = AtomicBoolean(false)
                // Always cancel the live OkHttp socket immediately upon coroutine cancellation (Conscrypt ignores Thread.interrupt)
                val cancelHandle = coroutineContext[kotlinx.coroutines.Job]?.invokeOnCompletion { cause ->
                    if (cause != null && !finished.get()) {
                        runCatching { call.cancel() }
                    }
                }
                val watchdog = launch(start = CoroutineStart.UNDISPATCHED) {
                    var windowStartMs = bodyStart
                    var windowStartBytes = 0L
                    var recentRate = -1L
                    try {
                        while (isActive && !finished.get()) {
                            // NEVER preempt once HTTP 200 headers arrived (quota & TLS handshake are already paid!):
                            // letting the body stream finish avoids discarding 80%-downloaded prefetches!
                            val now = clockMillis()
                            val readNow = bytesRead.get()
                            val realElapsed = (now - bodyStart).coerceAtLeast(1L)
                            onBodyProgress?.invoke(readNow, contentLength, realElapsed)
                            val avgRate = (readNow * 1_000L) / realElapsed
                            val windowElapsed = now - windowStartMs
                            if (windowElapsed >= SLIDING_WINDOW_MS) {
                                recentRate = ((readNow - windowStartBytes).coerceAtLeast(0L) * 1_000L) / windowElapsed.coerceAtLeast(1L)
                                windowStartMs = now
                                windowStartBytes = readNow
                            }
                            val effectiveRecentRate = if (recentRate >= 0L) recentRate else avgRate
                            val remaining = if (contentLength > 0L) {
                                (contentLength - readNow).coerceAtLeast(0L)
                            } else {
                                Long.MAX_VALUE
                            }
                            val idleMs = now - lastByteAt.get()
                            if (disableBodyStall) {
                                val isTrueZombie = idleMs >= ZOMBIE_IDLE_MS ||
                                    (realElapsed >= ZOMBIE_GRACE_MS && avgRate < ZOMBIE_MIN_BYTES_PER_SEC && remaining >= bodyStallMinRemainingBytes)
                                if (isTrueZombie) {
                                    stalledRate.set(avgRate)
                                    call.cancel()
                                    break
                                }
                            } else if (effectiveStallGrace > 0L && realElapsed >= effectiveStallGrace) {
                                // 1. Zero-byte zombie stream (no new bytes for >= 2.5s): abort fast!
                                val zombieCut = idleMs >= ACTIVE_ZOMBIE_IDLE_MS && remaining >= bodyStallMinRemainingBytes
                                // 2. Slow stream: protect streams that are almost done (ETA <= 6.5s) so we never
                                // kill an alive evening-peak node only to burn 4-5s + extra quota switching!
                                val etaMs = if (contentLength > 0L && effectiveRecentRate >= ETA_MIN_ALIVE_BPS) {
                                    (remaining * 1_000L) / effectiveRecentRate
                                } else {
                                    Long.MAX_VALUE
                                }
                                val protectedByEta = contentLength > 0L && etaMs <= ETA_PROTECT_MAX_MS
                                val slowCut = !protectedByEta &&
                                    avgRate < effectiveStallMinRate &&
                                    effectiveRecentRate < effectiveStallMinRate &&
                                    remaining >= bodyStallMinRemainingBytes
                                if (zombieCut || slowCut) {
                                    stalledRate.set(if (zombieCut) 0L else minOf(avgRate, effectiveRecentRate))
                                    call.cancel()
                                    break
                                }
                            }
                            delay(WATCHDOG_POLL_MS)
                        }
                    } finally {
                        if (!finished.get()) {
                            call.cancel()
                        }
                    }
                }
                try {
                    streamToFile(response, tempFile, bytesRead, lastByteAt)
                } finally {
                    finished.set(true)
                    cancelHandle?.dispose()
                    watchdog.cancelAndJoin()
                }
            }

            if (preempted.get()) throw EhBackgroundPreempted()
            val stall = stalledRate.get()
            if (stall >= 0L) throw EhHathBodyStallException(url, stall)
            if (totalBytes <= 0L) throw EhException("H@H 响应体为空")
            if (contentLength > 0L && totalBytes < contentLength) {
                throw IOException("H@H 响应体被截断 ($totalBytes/$contentLength B)")
            }

            val bodyMs = (clockMillis() - bodyStart).coerceAtLeast(0L)
            val doneFile = tempFile
            tempFile = null
            return EhDownloadedFile(
                file = doneFile,
                url = url,
                bytes = totalBytes,
                ttfbMs = ttfbMs,
                bodyMs = bodyMs,
            )
        } catch (err: Throwable) {
            tempFile?.delete()
            if (err is CancellationException) {
                call?.cancel()
                throw err
            }
            if (err is EhHathBodyStallException || err is EhBackgroundPreempted || err is EhQuotaExceededException) {
                throw err
            }
            if (preempted.get()) {
                throw EhBackgroundPreempted()
            }
            val stall = stalledRate.get()
            if (stall >= 0L) {
                throw EhHathBodyStallException(url, stall)
            }
            throw err
        } finally {
            try {
                response?.close()
            } finally {
                permit?.close()
            }
        }
    }

    private suspend fun awaitResponseHeaders(
        call: Call,
        phaseTag: HathCallPhaseTag,
        effectiveHeadersTimeoutMs: Long,
        effectiveTlsTimeoutMs: Long,
        shouldPreempt: () -> Boolean,
    ): Response {
        val completed = CompletableDeferred<Unit>()
        val pending = AtomicReference<Response?>()
        var delivered = false
        try {
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    completed.completeExceptionally(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    pending.set(response)
                    if (!completed.complete(Unit)) pending.getAndSet(null)?.close()
                }
            })
            val result = withTimeoutOrNull(effectiveHeadersTimeoutMs) {
                coroutineScope {
                    // Event-driven arrival via `completed.await()` — monitor only watches TLS stall & preemption
                    val monitor = launch {
                        while (isActive && !completed.isCompleted) {
                            if (shouldPreempt()) {
                                completed.completeExceptionally(EhBackgroundPreempted())
                                call.cancel()
                                return@launch
                            }
                            val tlsStart = phaseTag.tlsStartNs
                            if (tlsStart > 0L && !phaseTag.tlsFinished) {
                                val tlsElapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - tlsStart)
                                if (tlsElapsedMs >= effectiveTlsTimeoutMs) {
                                    completed.completeExceptionally(
                                        SocketTimeoutException("H@H TLS 握手超时 (${tlsElapsedMs}ms)")
                                    )
                                    call.cancel()
                                    return@launch
                                }
                            }
                            delay(HEADER_MONITOR_MS)
                        }
                    }
                    try {
                        completed.await()
                    } finally {
                        monitor.cancel()
                    }
                }
            }
            if (result == null) {
                throw SocketTimeoutException("H@H 响应头超时 (${effectiveHeadersTimeoutMs}ms)")
            }
            return checkNotNull(pending.getAndSet(null)).also { delivered = true }
        } finally {
            if (!delivered) {
                call.cancel()
                completed.cancel()
                pending.getAndSet(null)?.close()
            }
        }
    }

    private suspend fun streamToFile(
        response: Response,
        target: File,
        bytesRead: AtomicLong,
        lastByteAt: AtomicLong,
    ): Long = runInterruptible(Dispatchers.IO) {
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        FileOutputStream(target).use { out ->
            response.body.byteStream().use { input ->
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    if (n == 0) continue
                    if (total == 0L && looksLikeHtmlErrorPayload(buffer, n)) {
                        throw EhException("H@H 返回 HTML 错误页而非图片")
                    }
                    total += n
                    bytesRead.set(total)
                    lastByteAt.set(clockMillis())
                    if (total > maxImageBytes) throw EhException("图片体积超出限制")
                    out.write(buffer, 0, n)
                }
            }
        }
        total
    }

    /**
     * Port-differentiated timeouts (only applied on default production thresholds so custom test overrides stay exact):
     * - Standard ports (`80/443/8080/8443`): slightly more tolerant (`5.0s` headers / `4.2s` TLS) to avoid false kills on EU/US nodes.
     * - Non-standard high ports (e.g. `:19977`, `:30005`): fast-fail (`3.0s` headers / `2.5s` TLS) because domestic ISPs frequently blackhole high ports.
     */
    internal fun resolvePortAwareTimeouts(url: String, useRelaxed: Boolean): Pair<Long, Long> {
        if (useRelaxed) return fallbackHeadersTimeoutMs to fallbackTlsHandshakeTimeoutMs
        if (headersTimeoutMs != DEFAULT_HEADERS_TIMEOUT_MS || tlsHandshakeTimeoutMs != DEFAULT_TLS_TIMEOUT_MS) {
            return headersTimeoutMs to tlsHandshakeTimeoutMs
        }
        val parsed = url.toHttpUrlOrNull() ?: return headersTimeoutMs to tlsHandshakeTimeoutMs
        val host = parsed.host.lowercase()
        if (host == "localhost" || host == "127.0.0.1" || host == "::1") {
            return headersTimeoutMs to tlsHandshakeTimeoutMs
        }
        return if (parsed.port in STANDARD_PORTS) {
            STANDARD_PORT_HEADERS_TIMEOUT_MS to STANDARD_PORT_TLS_TIMEOUT_MS
        } else {
            HIGH_PORT_HEADERS_TIMEOUT_MS to HIGH_PORT_TLS_TIMEOUT_MS
        }
    }

    private fun looksLikeHtmlErrorPayload(buf: ByteArray, len: Int): Boolean {
        val sampleLen = len.coerceAtMost(64)
        var i = 0
        while (i < sampleLen && buf[i].toInt().toChar().isWhitespace()) i++
        if (i >= sampleLen || buf[i].toInt().toChar() != '<') return false
        val head = String(buf, i, (sampleLen - i).coerceAtMost(16), Charsets.US_ASCII).lowercase()
        return head.startsWith("<!doctype") ||
            head.startsWith("<html") ||
            head.startsWith("<head") ||
            head.startsWith("<body") ||
            head.startsWith("<?xml")
    }

    private companion object {
        private val STANDARD_PORTS = setOf(80, 443, 8080, 8443)
        private const val DEFAULT_HEADERS_TIMEOUT_MS = 4_500L
        private const val DEFAULT_TLS_TIMEOUT_MS = 3_600L
        private const val STANDARD_PORT_HEADERS_TIMEOUT_MS = 5_000L
        private const val STANDARD_PORT_TLS_TIMEOUT_MS = 4_200L
        private const val HIGH_PORT_HEADERS_TIMEOUT_MS = 3_000L
        private const val HIGH_PORT_TLS_TIMEOUT_MS = 2_500L
        private const val HEADER_MONITOR_MS = 120L
        private const val WATCHDOG_POLL_MS = 120L
        private const val SLIDING_WINDOW_MS = 1_200L
        private const val ACTIVE_ZOMBIE_IDLE_MS = 2_500L
        private const val ETA_MIN_ALIVE_BPS = 10L * 1024L
        private const val ETA_PROTECT_MAX_MS = 6_500L
        private const val ZOMBIE_IDLE_MS = 4_500L
        private const val ZOMBIE_GRACE_MS = 4_500L
        private const val ZOMBIE_MIN_BYTES_PER_SEC = 4L * 1024L
    }
}
