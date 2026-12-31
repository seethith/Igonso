package com.igonso.eh.pipeline

import com.igonso.eh.model.EhRoutingMode
import com.igonso.eh.model.GalleryDetail
import com.igonso.eh.model.PageTokenEntry
import com.igonso.eh.model.ResolvedPageSource
import com.igonso.eh.protocol.EhApiClient
import com.igonso.eh.protocol.EhException
import com.igonso.eh.protocol.EhHttpException
import com.igonso.eh.protocol.EhIpBannedException
import com.igonso.eh.protocol.EhOriginGpRequiredException
import com.igonso.eh.protocol.EhQuotaExceededException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

data class EhPageLoadResult(
    val gid: Long,
    val pageIndex: Int,
    val file: File,
    val bytes: Long,
    val totalMs: Long,
    val metaMs: Long,
    val ttfbMs: Long,
    val bodyMs: Long,
    val hathNode: String,
    val nlSwitchCount: Int,
    val nlChain: List<String> = emptyList(),
    val resolvedViaShowpage: Boolean,
    val fromDiskCache: Boolean,
    val width: Int = 0,
    val height: Int = 0,
) {
    val throughputKbPerSec: Long
        get() = if (bodyMs > 0L) (bytes * 1_000L / bodyMs) / 1024L else 0L
}

data class EhPipelineMetrics(
    val totalLoads: Long,
    val diskHits: Long,
    val showpageHits: Long,
    val htmlFallbacks: Long,
    val nlSwitches: Long,
    val bodyStallsRescued: Long,
    val delayedRacesTriggered: Long,
    val quota509Errors: Long,
    val activeInFlight: Int,
)

data class EhBenchmarkReport(
    val gid: Long,
    val pagesTested: Int,
    val successCount: Int,
    val totalWallMs: Long,
    val avgPageMs: Long,
    val p50PageMs: Long,
    val p90PageMs: Long,
    val avgMetaMs: Long,
    val avgTtfbMs: Long,
    val avgBodyMs: Long,
    val showpageRatio: Float,
    val totalNlSwitches: Int,
    val results: List<EhPageLoadResult>,
    val errors: List<String>,
)

/**
 * 3-stage quota-friendly E-Hentai / ExHentai reader image pipeline (v0.1.5):
 * - Stage 0: Self-healing per-gallery `ptoken` index cache + free `showpage` next-ptoken harvesting
 * - Stage 1: Ahead-of-time `showpage` JSON pre-resolver (0 image quota spent) with single-flight showkey
 * - Stage 2:
 *   - Split proactive dead-cluster skip budget (`maxProactiveSkips = 6`) vs real network retry budget
 *     (`maxNetworkRetries = 3`) so skipping dead ISP clusters never exhausts real download retries!
 *   - Quota-friendly 2.2s delayed hedged rescue ONLY for stalled VISIBLE pages (healthy 300–800ms
 *     pages never trigger a 2nd request; stalled pages race a fresh `&nl=` node at 2.2s!)
 *   - Hard 16s visible deadline + live status callbacks so pages never silently spin forever.
 */
class EhReaderPipeline(
    private val apiClient: EhApiClient,
    private val cacheDir: File,
    totalNetworkConcurrency: Int = 6,
    backgroundNetworkConcurrency: Int = 2,
    private val maxProactiveSkips: Int = 7,
    private val maxNetworkRetries: Int = 4,
    private val visibleDelayedRaceMs: Long = 2_200L,
    private val visibleLoadDeadlineMs: Long = 30_000L,
    private val metaLookaheadCount: Int = 6,
    private val imagePrefetchCount: Int = 3,
    private val maxDiskCacheBytes: Long = 256L * 1024L * 1024L,
    private val onPageCachedToDisk: (suspend (gid: Long, pageIndex: Int, file: File) -> Unit)? = null,
    private val onQuotaOrBanDetected: ((Throwable) -> Unit)? = null,
    private val externalLocalFileProvider: ((gid: Long, pageIndex: Int) -> File?)? = null,
    private val onPageDimensionsResolved: ((gid: Long, pageIndex: Int, width: Int, height: Int) -> Unit)? = null,
    private val fetcher: EhBodyStallFetcher = EhBodyStallFetcher(
        clientProvider = { apiClient.transport.hathClient },
        urlClientProvider = { url -> apiClient.transport.imageClientForUrl(url) },
    ),
) {
    private data class PageKey(val gid: Long, val pageIndex: Int)
    private data class CachedMeta(val source: ResolvedPageSource, val cachedAtMs: Long)
    private data class FocusContext(
        val gid: Long,
        val galleryToken: String,
        val currentPage: Int,
        val totalPages: Int,
        val lowQuotaMode: Boolean,
        val prefetchCountOverride: Int?,
        val direction: Int,
    )

    private sealed interface DelayedRaceOutcome {
        data class Winner(
            val file: EhDownloadedFile,
            val source: ResolvedPageSource,
            val extraSwitches: Int,
            val addedNls: List<String>,
            val triedNodes: Set<String>,
        ) : DelayedRaceOutcome

        data class BothFailed(
            val error: Throwable,
            val latestSource: ResolvedPageSource,
            val extraSwitches: Int,
            val addedNls: List<String>,
            val triedNodes: Set<String>,
            val slowAliveCandidate: ResolvedPageSource? = null,
            val slowAliveRate: Long = -1L,
        ) : DelayedRaceOutcome
    }

    private class GalleryIndexState(
        val token: String,
        @Volatile var totalPages: Int,
        @Volatile var previewsPerPage: Int,
        val tokens: ConcurrentHashMap<Int, PageTokenEntry> = ConcurrentHashMap(),
        val fetchedPreviewPages: MutableSet<Int> = ConcurrentHashMap.newKeySet(),
        val previewFetchMutex: Mutex = Mutex(),
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val visibleTracker = EhVisibleRequestTracker()
    private val scheduler = EhNetworkScheduler(
        totalConcurrency = totalNetworkConcurrency,
        initialBackgroundConcurrency = backgroundNetworkConcurrency,
        yieldBackgroundOnVisibleProvider = {
            apiClient.transport.config.routingMode == EhRoutingMode.DIRECT_DOH
        },
    )
    private val nlSwitchSemaphore = Semaphore(2)
    private val inFlight = EhInFlightRegistry<PageKey, EhPageLoadResult>(
        scope = scope,
        visibleTracker = visibleTracker,
        onPromotedToVisible = { scheduler.notifyPriorityChanged() },
        onVisibleIdle = {
            scheduler.notifyPriorityChanged()
            resumePreemptedPrefetchesIfIdle()
        },
    )

    private val galleryIndices = ConcurrentHashMap<Long, GalleryIndexState>()
    private val resolvedMetaCache = ConcurrentHashMap<PageKey, CachedMeta>()
    private val metaResolveMutexes = Array(64) { Mutex() }
    @Volatile
    private var metaLookaheadJob: kotlinx.coroutines.Job? = null
    @Volatile
    private var prefetchDebounceJob: kotlinx.coroutines.Job? = null
    @Volatile
    private var lastFocusContext: FocusContext? = null
    private val lastFocusTimestampMs = AtomicLong(0L)
    private val preemptedPrefetchKeys = ConcurrentHashMap.newKeySet<PageKey>()
    private val diskTrimLock = Any()
    private val protectedDiskFiles = ConcurrentHashMap<String, AtomicInteger>()
    // In-memory LRU access timestamps so reading cached pages NEVER mutates file.lastModified() and invalidates RAM caches!
    private val diskAccessTimesMs = ConcurrentHashMap<String, Long>()
    // Cross-click memory so manual "nl 换线重试" remembers previously failed nl tokens & nodes!
    private val pageFailedNls = ConcurrentHashMap<PageKey, MutableSet<String>>()
    private val pageFailedNodes = ConcurrentHashMap<PageKey, MutableSet<String>>()
    // Session circuit breakers
    @Volatile
    private var originGpCircuitUntilMs: Long = 0L
    @Volatile
    private var quotaCircuitUntilMs: Long = 0L
    @Volatile
    private var ipBanCircuitUntilMs: Long = 0L

    private fun metaMutexFor(key: PageKey): Mutex =
        metaResolveMutexes[(key.hashCode() and 0x7fffffff) % metaResolveMutexes.size]

    fun resetOriginGpCircuit() {
        originGpCircuitUntilMs = 0L
    }

    fun resetQuotaAndBanCircuits() {
        quotaCircuitUntilMs = 0L
        ipBanCircuitUntilMs = 0L
    }

    fun isOriginGpCircuitOpen(): Boolean = System.currentTimeMillis() < originGpCircuitUntilMs

    fun isQuotaCircuitOpen(): Boolean = System.currentTimeMillis() < quotaCircuitUntilMs

    fun isIpBanCircuitOpen(): Boolean = System.currentTimeMillis() < ipBanCircuitUntilMs

    /** Clears context-bound metadata & cancels in-flight prefetches when site/proxy/account changes. */
    fun invalidateForContextChange() {
        cancelAllPrefetch()
        resolvedMetaCache.clear()
        pageFailedNls.clear()
        pageFailedNodes.clear()
        resetOriginGpCircuit()
        resetQuotaAndBanCircuits()
    }

    fun invalidateGalleryMeta(gid: Long) {
        resolvedMetaCache.keys.removeIf { it.gid == gid }
        pageFailedNls.keys.removeIf { it.gid == gid }
        pageFailedNodes.keys.removeIf { it.gid == gid }
    }

    private fun tripQuotaOrBanCircuit(err: Throwable) {
        val now = System.currentTimeMillis()
        when (err) {
            is EhQuotaExceededException -> {
                quotaCircuitUntilMs = maxOf(quotaCircuitUntilMs, now + QUOTA_CIRCUIT_MS)
                cancelAllPrefetch()
                runCatching { onQuotaOrBanDetected?.invoke(err) }
            }
            is EhIpBannedException -> {
                ipBanCircuitUntilMs = maxOf(ipBanCircuitUntilMs, now + IP_BAN_CIRCUIT_MS)
                cancelAllPrefetch()
                runCatching { onQuotaOrBanDetected?.invoke(err) }
            }
        }
    }

    fun getSpriteForPage(gid: Long, pageIndex: Int): com.igonso.eh.model.SpriteRegion? =
        galleryIndices[gid]?.tokens?.get(pageIndex)?.sprite

    fun deleteCachedPageFile(gid: Long, pageIndex: Int) {
        diskFileFor(gid, pageIndex).delete()
    }

    // Metrics
    private val totalLoads = AtomicLong()
    private val diskHits = AtomicLong()
    private val showpageHits = AtomicLong()
    private val htmlFallbacks = AtomicLong()
    private val nlSwitches = AtomicLong()
    private val bodyStallsRescued = AtomicLong()
    private val delayedRacesTriggered = AtomicLong()
    private val quota509Errors = AtomicLong()
    private val diskTrimCounter = AtomicInteger()

    init {
        cacheDir.mkdirs()
    }

    fun seedGalleryDetail(detail: GalleryDetail) {
        trimGalleryIndicesIfNeeded()
        val state = galleryIndices.computeIfAbsent(detail.gid) {
            GalleryIndexState(
                token = detail.token,
                totalPages = detail.pages,
                previewsPerPage = detail.previewsPerPage.coerceAtLeast(1),
            )
        }
        if (detail.pages > 0) state.totalPages = detail.pages
        if (detail.pageTokens.isNotEmpty()) {
            state.fetchedPreviewPages.add(detail.currentPreviewPage)
            // Never shrink previewsPerPage from a trailing partial preview page!
            if (detail.currentPreviewPage == 0 && detail.pages > detail.pageTokens.size) {
                state.previewsPerPage = detail.pageTokens.size
            } else if (detail.pageTokens.size > state.previewsPerPage) {
                state.previewsPerPage = detail.pageTokens.size
            }
            detail.pageTokens.forEach { entry ->
                state.tokens[entry.pageIndex] = entry
            }
        }
    }

    private fun harvestNeighborPtokens(gid: Long, galleryToken: String, source: ResolvedPageSource) {
        val state = galleryIndices.computeIfAbsent(gid) {
            GalleryIndexState(token = galleryToken, totalPages = 0, previewsPerPage = 20)
        }
        source.nextPagePtoken?.let { (pIdx, tok) ->
            state.tokens.putIfAbsent(pIdx, PageTokenEntry(pageIndex = pIdx, ptoken = tok))
        }
        source.prevPagePtoken?.let { (pIdx, tok) ->
            state.tokens.putIfAbsent(pIdx, PageTokenEntry(pageIndex = pIdx, ptoken = tok))
        }
    }

    fun getCachedPageFile(gid: Long, pageIndex: Int): File? {
        val file = diskFileFor(gid, pageIndex)
        if (!file.exists() || file.length() <= 64L) return null
        diskAccessTimesMs[file.absolutePath] = System.currentTimeMillis()
        return file
    }

    /**
     * Explicit user-initiated full-resolution original image download (`/fullimg/`).
     * Never silently skipped by the background GP circuit breaker so users can inspect exact
     * GP/login/quota errors and choose when to spend Image Limits / GP.
     */
    suspend fun loadOriginPage(
        gid: Long,
        galleryToken: String,
        pageIndex: Int,
        onStatus: ((String) -> Unit)? = null,
    ): EhPageLoadResult {
        if (!apiClient.transport.cookieJar.authCookie.isLoggedIn) {
            throw EhException("加载官方原图需要先登录 E-Hentai 账号")
        }
        val startedNs = System.nanoTime()
        onStatus?.invoke("正在获取第 $pageIndex 页官方原图链接...")
        val key = PageKey(gid, pageIndex)
        var source = ensureResolvedMeta(gid, galleryToken, pageIndex)
        if (source.originUrl.isNullOrBlank()) {
            // Re-fetch single-page HTML once in case cached showpage metadata lacked the fullimg link
            resolvedMetaCache.remove(key)
            val ptoken = ensurePageToken(gid, galleryToken, pageIndex)
            source = apiClient.resolvePageSource(gid, ptoken, pageIndex, nlChain = listOf(""))
            putCachedMeta(key, source)
        }
        val originUrl = source.originUrl?.takeIf { it.isNotBlank() }
            ?: throw EhException("该页无独立原图链接（当前已是原图或画廊未提供原图）")

        onStatus?.invoke("正在下载官方原图 (可能消耗较多配额)...")
        val tmpFile = File(cacheDir, "tmp_manual_origin_${gid}_${pageIndex}_${UUID.randomUUID()}.part")
        return try {
            val referer = apiClient.urlBuilder.singlePageUrl(gid, source.ptoken, pageIndex)
            val bytesWritten = withTimeout(45_000L) {
                apiClient.fetchOriginImageToFile(originUrl, referer, tmpFile)
            }
            val target = diskFileFor(gid, pageIndex)
            target.parentFile?.mkdirs()
            if (!tmpFile.renameTo(target)) {
                tmpFile.copyTo(target, overwrite = true)
                tmpFile.delete()
            }
            maybeTrimDiskCache()
            pageFailedNls.remove(key)
            pageFailedNodes.remove(key)
            EhPageLoadResult(
                gid = gid,
                pageIndex = pageIndex,
                file = target,
                bytes = bytesWritten,
                totalMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNs),
                metaMs = 0L,
                ttfbMs = 0L,
                bodyMs = 0L,
                hathNode = "e-hentai-origin-full",
                nlSwitchCount = 0,
                resolvedViaShowpage = false,
                fromDiskCache = false,
                width = source.width,
                height = source.height,
            )
        } catch (quota: EhQuotaExceededException) {
            tmpFile.delete()
            quota509Errors.incrementAndGet()
            tripQuotaOrBanCircuit(quota)
            throw quota
        } catch (ban: EhIpBannedException) {
            tmpFile.delete()
            tripQuotaOrBanCircuit(ban)
            throw ban
        } catch (t: Throwable) {
            tmpFile.delete()
            throw t
        }
    }

    suspend fun loadVisiblePage(
        gid: Long,
        galleryToken: String,
        pageIndex: Int,
        forceReloadWithNl: Boolean = false,
        onStatus: ((String) -> Unit)? = null,
        onProgress: EhProgressListener? = null,
    ): EhPageLoadResult {
        if (forceReloadWithNl) {
            diskFileFor(gid, pageIndex).delete()
        }
        return try {
            withTimeout(visibleLoadDeadlineMs) {
                loadPage(
                    gid = gid,
                    galleryToken = galleryToken,
                    pageIndex = pageIndex,
                    priority = EhRequestPriority.VISIBLE,
                    forceReloadWithNl = forceReloadWithNl,
                    onStatus = onStatus,
                    onProgress = onProgress,
                )
            }
        } catch (te: TimeoutCancellationException) {
            // Convert timeout to a regular EhException so callers never mistake it for user/scroll cancellation!
            throw EhException("第 $pageIndex 页加载超时 (${visibleLoadDeadlineMs / 1000}s)，点击重试可换线拉取", te)
        }
    }

    /**
     * Low-priority offline download entry point for `IgonsoDownloadManager`:
     * - Runs strictly under `EhRequestPriority.PREFETCH` so it yields immediately to visible reader pages
     *   and never triggers 2.2s visible hedged racing.
     * - Moves/writes straight to [destFile] without duplicating a second copy inside `cacheDir`.
     */
    suspend fun downloadPageLowPriority(
        gid: Long,
        galleryToken: String,
        pageIndex: Int,
        destFile: File,
    ): Long {
        if (destFile.exists() && destFile.length() > 64L) return destFile.length()
        getCachedPageFile(gid, pageIndex)?.let { cached ->
            destFile.parentFile?.mkdirs()
            val tmp = File(destFile.parentFile, "${destFile.name}.tmp")
            cached.copyTo(tmp, overwrite = true)
            if (!tmp.renameTo(destFile)) {
                tmp.copyTo(destFile, overwrite = true)
                tmp.delete()
            }
            return destFile.length()
        }
        val res = loadPage(
            gid = gid,
            galleryToken = galleryToken,
            pageIndex = pageIndex,
            priority = EhRequestPriority.PREFETCH,
            forceReloadWithNl = false,
            onStatus = null,
            directDestFile = destFile,
            protectedFromPrefetchCancel = true,
        )
        // If we joined an in-flight reader request, `res.file` may live in `cacheDir` instead of `destFile`!
        // Guarantee `destFile` is atomically populated regardless of deduplication path.
        if (res.file.absolutePath != destFile.absolutePath || !destFile.exists() || destFile.length() <= 64L) {
            destFile.parentFile?.mkdirs()
            val tmp = File(destFile.parentFile, "${destFile.name}.tmp")
            res.file.copyTo(tmp, overwrite = true)
            if (!tmp.renameTo(destFile)) {
                tmp.copyTo(destFile, overwrite = true)
                tmp.delete()
            }
        }
        return destFile.length()
    }

    fun prewarmFromDetail(detail: GalleryDetail, prefetchFirstPageImage: Boolean = false) {
        seedGalleryDetail(detail)
        val total = detail.pages.coerceAtLeast(detail.pageTokens.size)
        if (total <= 0) return
        if (isQuotaCircuitOpen() || isIpBanCircuitOpen()) return
        scope.launch {
            val metaEnd = minOf(3, total)
            for (p in 1..metaEnd) {
                if (isQuotaCircuitOpen() || isIpBanCircuitOpen()) return@launch
                try {
                    ensureResolvedMeta(detail.gid, detail.token, p)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: EhQuotaExceededException) {
                    quota509Errors.incrementAndGet()
                    tripQuotaOrBanCircuit(e)
                    return@launch
                } catch (e: EhIpBannedException) {
                    tripQuotaOrBanCircuit(e)
                    return@launch
                } catch (_: Throwable) {
                }
            }
            if (prefetchFirstPageImage && !isQuotaCircuitOpen() && !isIpBanCircuitOpen() && getCachedPageFile(detail.gid, 1) == null) {
                try {
                    val res = loadPage(detail.gid, detail.token, 1, EhRequestPriority.PREFETCH, false, null)
                    onPageCachedToDisk?.invoke(detail.gid, 1, res.file)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                }
            }
        }
    }

    fun cachedPageTokens(gid: Long): List<PageTokenEntry> =
        galleryIndices[gid]?.tokens?.values?.sortedBy { it.pageIndex }.orEmpty()

    fun onPageFocused(
        gid: Long,
        galleryToken: String,
        currentPage: Int,
        totalPages: Int,
        lowQuotaMode: Boolean = false,
        prefetchCountOverride: Int? = null,
    ) {
        val prevCtx = lastFocusContext
        val direction = when {
            prevCtx != null && prevCtx.gid == gid && currentPage < prevCtx.currentPage -> -1
            prevCtx != null && prevCtx.gid == gid && currentPage > prevCtx.currentPage -> 1
            prevCtx != null && prevCtx.gid == gid -> prevCtx.direction
            else -> 1
        }
        val focusCtx = FocusContext(
            gid = gid,
            galleryToken = galleryToken,
            currentPage = currentPage,
            totalPages = totalPages,
            lowQuotaMode = lowQuotaMode,
            prefetchCountOverride = prefetchCountOverride,
            direction = direction,
        )
        lastFocusContext = focusCtx

        val requested = prefetchCountOverride?.coerceIn(0, 6) ?: imagePrefetchCount
        val effectiveImagePrefetch = if (lowQuotaMode) requested.coerceAtMost(1) else requested
        val keepRange = if (direction < 0) {
            (currentPage - effectiveImagePrefetch)..(currentPage + 1)
        } else {
            (currentPage - 1)..(currentPage + effectiveImagePrefetch)
        }
        inFlight.cancelPrefetchMatching { key ->
            key.gid != gid || key.pageIndex !in keepRange
        }
        preemptedPrefetchKeys.removeIf { key -> key.gid != gid || key.pageIndex !in keepRange }
        if (isQuotaCircuitOpen() || isIpBanCircuitOpen()) return

        // Rapid-flip debounce: if user is scrubbing pages (<400ms since last flip), wait 200ms before
        // kicking off metadata/image prefetch so intermediate pages don't waste requests or Image Limits.
        val nowMs = System.currentTimeMillis()
        val prevTs = lastFocusTimestampMs.getAndSet(nowMs)
        val isRapidScrub = prevCtx != null && prevCtx.gid == gid && prevCtx.currentPage != currentPage &&
            (nowMs - prevTs) in 0L until RAPID_FLIP_WINDOW_MS

        prefetchDebounceJob?.cancel()
        prefetchDebounceJob = scope.launch {
            if (isRapidScrub) {
                delay(RAPID_FLIP_DEBOUNCE_MS)
            }
            if (lastFocusContext != focusCtx) return@launch
            launchDirectionAwarePrefetch(focusCtx, effectiveImagePrefetch)
        }
    }

    private fun launchDirectionAwarePrefetch(ctx: FocusContext, effectiveImagePrefetch: Int) {
        if (isQuotaCircuitOpen() || isIpBanCircuitOpen()) return
        val metaTargets = buildList {
            for (step in 1..metaLookaheadCount) {
                val p = ctx.currentPage + ctx.direction * step
                if (p in 1..ctx.totalPages) add(p)
            }
        }
        metaLookaheadJob?.cancel()
        if (metaTargets.isNotEmpty()) {
            metaLookaheadJob = scope.launch {
                for (p in metaTargets) {
                    if (findLocalPageFile(ctx.gid, p) != null) continue
                    try {
                        ensureResolvedMeta(ctx.gid, ctx.galleryToken, p)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                    }
                }
            }
        }

        if (effectiveImagePrefetch <= 0) return
        val prefetchTargets = buildList {
            for (step in 1..effectiveImagePrefetch) {
                val p = ctx.currentPage + ctx.direction * step
                if (p in 1..ctx.totalPages) add(p)
            }
            val backNeighbor = ctx.currentPage - ctx.direction
            if (backNeighbor in 1..ctx.totalPages) add(backNeighbor)
        }
        for (p in prefetchTargets) {
            scheduleSinglePrefetch(ctx.gid, ctx.galleryToken, p)
        }
    }

    private fun scheduleSinglePrefetch(gid: Long, galleryToken: String, pageIndex: Int) {
        val existing = findLocalPageFile(gid, pageIndex)
        if (existing != null) {
            preemptedPrefetchKeys.remove(PageKey(gid, pageIndex))
            scope.launch {
                try {
                    onPageCachedToDisk?.invoke(gid, pageIndex, existing)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                }
            }
            return
        }
        scope.launch {
            try {
                val res = loadPage(gid, galleryToken, pageIndex, EhRequestPriority.PREFETCH, false, null)
                preemptedPrefetchKeys.remove(PageKey(gid, pageIndex))
                onPageCachedToDisk?.invoke(gid, pageIndex, res.file)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: EhBackgroundPreempted) {
                // Remember preempted prefetch so it automatically resumes as soon as visible loads go idle!
                preemptedPrefetchKeys.add(PageKey(gid, pageIndex))
            } catch (_: Throwable) {
            }
        }
    }

    private fun resumePreemptedPrefetchesIfIdle() {
        if (preemptedPrefetchKeys.isEmpty() || isQuotaCircuitOpen() || isIpBanCircuitOpen()) return
        val ctx = lastFocusContext ?: return
        val pending = preemptedPrefetchKeys
            .filter { it.gid == ctx.gid }
            .sortedBy { kotlin.math.abs(it.pageIndex - ctx.currentPage) }
        for (key in pending) {
            if (preemptedPrefetchKeys.remove(key)) {
                scheduleSinglePrefetch(ctx.gid, ctx.galleryToken, key.pageIndex)
            }
        }
    }

    private fun findLocalPageFile(gid: Long, pageIndex: Int): File? {
        val ext = runCatching { externalLocalFileProvider?.invoke(gid, pageIndex) }.getOrNull()
        if (ext != null && ext.isFile && ext.length() > 64L) return ext
        return getCachedPageFile(gid, pageIndex)
    }

    /** Marks a disk cache file as actively in use by an open BitmapRegionDecoder so LRU trim skips it. */
    fun protectCachedFile(file: File) {
        protectedDiskFiles.computeIfAbsent(file.absolutePath) { AtomicInteger(0) }.incrementAndGet()
    }

    fun unprotectCachedFile(file: File) {
        val path = file.absolutePath
        val counter = protectedDiskFiles[path] ?: return
        if (counter.decrementAndGet() <= 0) {
            protectedDiskFiles.remove(path, counter)
        }
    }

    fun cancelAllPrefetch() {
        prefetchDebounceJob?.cancel()
        prefetchDebounceJob = null
        metaLookaheadJob?.cancel()
        metaLookaheadJob = null
        preemptedPrefetchKeys.clear()
        lastFocusContext = null
        inFlight.cancelAllPrefetch()
    }

    fun metricsSnapshot(): EhPipelineMetrics = EhPipelineMetrics(
        totalLoads = totalLoads.get(),
        diskHits = diskHits.get(),
        showpageHits = showpageHits.get(),
        htmlFallbacks = htmlFallbacks.get(),
        nlSwitches = nlSwitches.get(),
        bodyStallsRescued = bodyStallsRescued.get(),
        delayedRacesTriggered = delayedRacesTriggered.get(),
        quota509Errors = quota509Errors.get(),
        activeInFlight = inFlight.activeCount(),
    )

    fun clearDiskCache() {
        cacheDir.listFiles()?.forEach { it.delete() }
        resolvedMetaCache.clear()
        pageFailedNls.clear()
        pageFailedNodes.clear()
    }

    fun close() {
        scope.cancel()
    }

    suspend fun runBenchmark(
        detail: GalleryDetail,
        maxPages: Int = 8,
        clearCacheFirst: Boolean = true,
    ): EhBenchmarkReport {
        seedGalleryDetail(detail)
        val count = minOf(maxPages, detail.pages.coerceAtLeast(detail.pageTokens.size)).coerceAtLeast(1)
        if (clearCacheFirst) {
            for (p in 1..count) {
                diskFileFor(detail.gid, p).delete()
                resolvedMetaCache.remove(PageKey(detail.gid, p))
            }
            apiClient.invalidateShowkey(detail.gid)
        }
        val wallStart = System.nanoTime()
        val results = mutableListOf<EhPageLoadResult>()
        val errors = mutableListOf<String>()
        for (p in 1..count) {
            onPageFocused(detail.gid, detail.token, p, detail.pages)
            try {
                results += loadVisiblePage(detail.gid, detail.token, p)
            } catch (e: Exception) {
                errors += "P$p: ${e.message ?: e::class.java.simpleName}"
            }
        }
        val wallMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - wallStart)
        val sortedTotal = results.map { it.totalMs }.sorted()
        val avgPage = if (results.isEmpty()) 0L else results.map { it.totalMs }.average().toLong()
        val p50 = percentile(sortedTotal, 0.50)
        val p90 = percentile(sortedTotal, 0.90)
        val avgMeta = if (results.isEmpty()) 0L else results.map { it.metaMs }.average().toLong()
        val avgTtfb = if (results.isEmpty()) 0L else results.map { it.ttfbMs }.average().toLong()
        val avgBody = if (results.isEmpty()) 0L else results.map { it.bodyMs }.average().toLong()
        val showpageRatio = if (results.isEmpty()) 0f else {
            results.count { it.resolvedViaShowpage }.toFloat() / results.size
        }
        return EhBenchmarkReport(
            gid = detail.gid,
            pagesTested = count,
            successCount = results.size,
            totalWallMs = wallMs,
            avgPageMs = avgPage,
            p50PageMs = p50,
            p90PageMs = p90,
            avgMetaMs = avgMeta,
            avgTtfbMs = avgTtfb,
            avgBodyMs = avgBody,
            showpageRatio = showpageRatio,
            totalNlSwitches = results.sumOf { it.nlSwitchCount },
            results = results,
            errors = errors,
        )
    }

    private suspend fun loadPage(
        gid: Long,
        galleryToken: String,
        pageIndex: Int,
        priority: EhRequestPriority,
        forceReloadWithNl: Boolean,
        onStatus: ((String) -> Unit)?,
        onProgress: EhProgressListener? = null,
        directDestFile: File? = null,
        protectedFromPrefetchCancel: Boolean = false,
    ): EhPageLoadResult {
        totalLoads.incrementAndGet()
        if (!forceReloadWithNl) {
            getCachedPageFile(gid, pageIndex)?.let { cached ->
                diskHits.incrementAndGet()
                val meta = getFreshCachedMeta(PageKey(gid, pageIndex))
                return EhPageLoadResult(
                    gid = gid,
                    pageIndex = pageIndex,
                    file = cached,
                    bytes = cached.length(),
                    totalMs = 0L,
                    metaMs = 0L,
                    ttfbMs = 0L,
                    bodyMs = 0L,
                    hathNode = "disk-cache",
                    nlSwitchCount = 0,
                    resolvedViaShowpage = meta?.resolvedViaShowpageApi == true,
                    fromDiskCache = true,
                    width = meta?.width ?: 0,
                    height = meta?.height ?: 0,
                )
            }
        }

        if (priority == EhRequestPriority.PREFETCH) {
            if (isQuotaCircuitOpen()) throw EhQuotaExceededException()
            if (isIpBanCircuitOpen()) throw EhIpBannedException("IP 临时封禁冷却中，已暂停后台请求")
        }

        val key = PageKey(gid, pageIndex)
        return inFlight.request(
            key = key,
            priority = priority,
            onStatus = onStatus,
            onProgress = onProgress,
            protectedFromPrefetchCancel = protectedFromPrefetchCancel,
            bypassExisting = forceReloadWithNl,
        ) { handle ->
            val startedNs = System.nanoTime()
            if (!forceReloadWithNl) {
                getCachedPageFile(gid, pageIndex)?.let { cached ->
                    diskHits.incrementAndGet()
                    return@request EhPageLoadResult(
                        gid = gid,
                        pageIndex = pageIndex,
                        file = cached,
                        bytes = cached.length(),
                        totalMs = 0L,
                        metaMs = 0L,
                        ttfbMs = 0L,
                        bodyMs = 0L,
                        hathNode = "disk-cache",
                        nlSwitchCount = 0,
                        resolvedViaShowpage = false,
                        fromDiskCache = true,
                    )
                }
            }

            handle.emitStatus("正在解析第 $pageIndex 页 showpage...")
            val metaStartNs = System.nanoTime()
            // On manual reload, invalidate any stale cached keystamp / 404 source FIRST!
            if (forceReloadWithNl) {
                resolvedMetaCache.remove(key)
            }
            var source = try {
                ensureResolvedMeta(gid, galleryToken, pageIndex)
            } catch (quota: EhQuotaExceededException) {
                quota509Errors.incrementAndGet()
                tripQuotaOrBanCircuit(quota)
                throw quota
            } catch (ban: EhIpBannedException) {
                tripQuotaOrBanCircuit(ban)
                throw ban
            }
            val metaMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - metaStartNs)
            if (source.resolvedViaShowpageApi) showpageHits.incrementAndGet() else htmlFallbacks.incrementAndGet()

            // Separate cross-click memory from THIS call's cycle detection so an earlier prefetch
            // failure NEVER poisons `seenNlsThisCall` and causes an `nl×0` premature abort!
            val prevNls = if (forceReloadWithNl) pageFailedNls[key]?.toList().orEmpty() else emptyList()
            val prevNodes = if (forceReloadWithNl) pageFailedNodes[key]?.toList().orEmpty() else emptyList()
            if (prevNls.size >= 8) {
                pageFailedNls.remove(key)
                pageFailedNodes.remove(key)
            }
            val accumulatedNl = LinkedHashSet<String>().apply {
                if (prevNls.size < 8) addAll(prevNls)
            }
            val seenNlsThisCall = HashSet<String>()
            val triedNodeKeys = HashSet<String>().apply {
                if (prevNodes.size < 8) addAll(prevNodes)
            }
            // Track the best slow-but-alive node (hit Body-Stall, NOT TCP/TLS dead) so if E-Hentai's
            // regional pool cycles back to dead clusters we can rescue from this alive node with stall OFF!
            var bestSlowAliveSource: ResolvedPageSource? = null
            var bestSlowAliveRate: Long = -1L
            var bestOriginUrl: String? = source.originUrl?.takeIf { it.isNotBlank() }
            val skippedCandidates = mutableListOf<ResolvedPageSource>()
            val realTriedKeys = HashSet<String>()
            var proactiveSkips = 0
            var networkAttempts = 0
            var totalSwitches = 0
            var nlCycleDetected = false
            var lastOriginError: String? = null

            val forcedNl = source.reloadNl
            if (forceReloadWithNl && !forcedNl.isNullOrBlank()) {
                val curNode = apiClient.transport.hathHealth.nodeKeyFor(source.imageUrl)
                triedNodeKeys.add(curNode)
                accumulatedNl.add(forcedNl)
                seenNlsThisCall.add(forcedNl)
                rememberPageFailure(key, curNode, forcedNl)
                handle.emitStatus("正在强制 ?nl= 换新节点...")
                source = switchHathNodeViaNl(gid, galleryToken, source, accumulatedNl.toList())
                source.originUrl?.takeIf { it.isNotBlank() }?.let { bestOriginUrl = it }
                totalSwitches++
            }

            var lastError: Throwable? = null
            while (true) {
                val maxAttemptsForPriority = if (handle.isVisible) maxNetworkRetries else minOf(2, maxNetworkRetries)
                if (networkAttempts > maxAttemptsForPriority) break

                // Fast skip loop for known dead clusters / Client IDs:
                // Cap background PREFETCH at 2 skips (foreground at min(5, maxProactiveSkips)) so
                // concurrent prefetch pages never hammer E-Hentai with serial full HTML `/s/?nl=` storms!
                val skipBudget = if (handle.isVisible) minOf(5, maxProactiveSkips) else minOf(2, maxProactiveSkips)
                while (proactiveSkips < skipBudget) {
                    val curKey = apiClient.transport.hathHealth.nodeKeyFor(source.imageUrl)
                    val skipNl = source.reloadNl
                    val isBad = curKey in triedNodeKeys ||
                        apiClient.transport.hathHealth.isCooledDown(source.imageUrl, skipNl)
                    if (!isBad || skipNl.isNullOrBlank()) break
                    if (!seenNlsThisCall.add(skipNl)) {
                        nlCycleDetected = true
                        break
                    }
                    accumulatedNl.add(skipNl)

                    skippedCandidates.add(source)
                    triedNodeKeys.add(curKey)
                    val cluster = apiClient.transport.hathHealth.clusterKeyFor(source.imageUrl) ?: curKey
                    handle.emitStatus("0ms 跳过黑洞集群 ${cluster.substringBefore('.')}...")
                    val nextSrc = switchHathNodeViaNl(gid, galleryToken, source, accumulatedNl.toList())
                    nextSrc.originUrl?.takeIf { it.isNotBlank() }?.let { bestOriginUrl = it }
                    val nextKey = apiClient.transport.hathHealth.nodeKeyFor(nextSrc.imageUrl)
                    proactiveSkips++
                    totalSwitches++
                    source = nextSrc
                    if (nextKey in triedNodeKeys && totalSwitches >= 2) {
                        nlCycleDetected = true
                        break
                    }
                }

                // If E-Hentai's regional mirror pool has cycled:
                // 1) Prefer rescuing from any slow-but-alive node (hit stall or non-hard-dead skipped cluster)
                //    with Body-Stall OFF!
                // 2) NEVER abort at 0 real network attempts: if all candidates in the cycle were pre-cooled,
                //    pick a non-hard-dead skipped candidate first (e.g. slow-alive `bqlsmbxfnjgt`), or try
                //    logged-in official `originUrl` first and still make 1 real probe before giving up!
                val currentNodeKey = apiClient.transport.hathHealth.nodeKeyFor(source.imageUrl)
                val isFinalAttempt = networkAttempts == maxAttemptsForPriority
                val rescueCandidate = bestSlowAliveSource
                val nonHardDeadSkipped = if (nlCycleDetected && networkAttempts == 0) {
                    (skippedCandidates + source).firstOrNull { cand ->
                        val k = apiClient.transport.hathHealth.nodeKeyFor(cand.imageUrl)
                        k !in realTriedKeys && !apiClient.transport.hathHealth.isHardDeadClusterOrNode(cand.imageUrl, cand.reloadNl)
                    }
                } else null

                val useSlowAliveRescue = when {
                    nlCycleDetected && currentNodeKey in triedNodeKeys && rescueCandidate != null -> {
                        source = rescueCandidate
                        handle.emitStatus("区域节点已循环，切换慢速存活节点保底下载...")
                        true
                    }
                    nonHardDeadSkipped != null -> {
                        source = nonHardDeadSkipped
                        handle.emitStatus("环路内检测到慢速存活节点，关闭限速熔断保底下载...")
                        true
                    }
                    else -> false
                }

                if (!useSlowAliveRescue && nlCycleDetected && currentNodeKey in triedNodeKeys) {
                    // If logged in & we have an official `/fullimg/` URL and all cycle nodes are hard-dead,
                    // jump straight to official origin server BEFORE retrying a 0%-dead blackhole!
                    val isHardDeadNow = apiClient.transport.hathHealth.isHardDeadClusterOrNode(source.imageUrl, source.reloadNl)
                    if (isHardDeadNow || currentNodeKey in realTriedKeys) {
                        val (rescued, originErr) = tryOriginFallbackIfLoggedIn(
                            gid, pageIndex, source, bestOriginUrl, key, startedNs, metaMs, totalSwitches, accumulatedNl, handle, directDestFile,
                        )
                        if (rescued != null) return@request rescued
                        if (originErr != null) lastOriginError = originErr
                        val proxyRescued = trySplitProxyHathFallback(
                            gid, pageIndex, source, key, startedNs, metaMs, totalSwitches, accumulatedNl, handle, directDestFile,
                        )
                        if (proxyRescued != null) return@request proxyRescued
                    }
                    if (currentNodeKey in realTriedKeys) {
                        throw lastError ?: EhException(
                            formatCycleFailureMessage(totalSwitches, bestOriginUrl, lastOriginError)
                        )
                    }
                }

                val activeNodeKey = apiClient.transport.hathHealth.nodeKeyFor(source.imageUrl)
                triedNodeKeys.add(activeNodeKey)
                realTriedKeys.add(activeNodeKey)
                val disableStallThisTry = useSlowAliveRescue || isFinalAttempt || nlCycleDetected
                handle.emitStatus(
                    if (useSlowAliveRescue) "慢速节点保底下载 ${activeNodeKey.substringBefore('.')}..."
                    else "正在连接节点 ${activeNodeKey.substringBefore('.')} (第 ${networkAttempts + 1} 试)..."
                )

                // On first attempt, run delayed-race wrapper for BOTH visible AND prefetch loads:
                // - Visible pages get the 2.2s delayed hedged rescue immediately.
                // - Prefetch loads do ZERO racing while background, BUT if the user flips to this
                //   page mid-flight (`handle.promotedToVisible` completes), the race arms immediately
                //   (zero wait if already stalled >= 2.2s)!
                val allowDelayedRace = visibleDelayedRaceMs > 0L &&
                    networkAttempts == 0 &&
                    !useSlowAliveRescue &&
                    !nlCycleDetected &&
                    !source.reloadNl.isNullOrBlank()

                try {
                    val (downloaded, winnerSource, extraSwitches) = if (allowDelayedRace) {
                        when (
                            val outcome = fetchWithDelayedVisibleRace(
                                gid = gid,
                                galleryToken = galleryToken,
                                pageIndex = pageIndex,
                                key = key,
                                primarySource = source,
                                baseNlSnapshot = accumulatedNl.toList(),
                                baseTriedNodes = triedNodeKeys.toSet(),
                                handle = handle,
                                onStatus = { handle.emitStatus(it) },
                            )
                        ) {
                            is DelayedRaceOutcome.Winner -> {
                                accumulatedNl.addAll(outcome.addedNls)
                                triedNodeKeys.addAll(outcome.triedNodes)
                                Triple(outcome.file, outcome.source, outcome.extraSwitches)
                            }
                            is DelayedRaceOutcome.BothFailed -> {
                                accumulatedNl.addAll(outcome.addedNls)
                                seenNlsThisCall.addAll(outcome.addedNls)
                                triedNodeKeys.addAll(outcome.triedNodes)
                                realTriedKeys.addAll(outcome.triedNodes)
                                totalSwitches += outcome.extraSwitches
                                source = outcome.latestSource
                                source.originUrl?.takeIf { it.isNotBlank() }?.let { bestOriginUrl = it }
                                // Note: primary & secondary health stats were already recorded inside fetchWithDelayedVisibleRace;
                                // advance straight to next nl switch / fallback without double-counting in catch!
                                networkAttempts++
                                lastError = outcome.error
                                if (outcome.error is EhQuotaExceededException) {
                                    quota509Errors.incrementAndGet()
                                    tripQuotaOrBanCircuit(outcome.error)
                                    throw outcome.error
                                }
                                if (outcome.error is EhIpBannedException) {
                                    tripQuotaOrBanCircuit(outcome.error)
                                    throw outcome.error
                                }
                                if (outcome.slowAliveCandidate != null && outcome.slowAliveRate > bestSlowAliveRate) {
                                    bestSlowAliveRate = outcome.slowAliveRate
                                    bestSlowAliveSource = outcome.slowAliveCandidate
                                }
                                val nextNl = source.reloadNl
                                val maxNow = if (handle.isVisible) maxNetworkRetries else minOf(2, maxNetworkRetries)
                                if (networkAttempts <= maxNow && !nextNl.isNullOrBlank()) {
                                    val addedNew = seenNlsThisCall.add(nextNl)
                                    accumulatedNl.add(nextNl)
                                    if (!addedNew) {
                                        nlCycleDetected = true
                                    } else {
                                        handle.emitStatus("双路均失败，自动 &nl= 切换下一节点...")
                                        val nextSrc = switchHathNodeViaNl(gid, galleryToken, source, accumulatedNl.toList())
                                        nextSrc.originUrl?.takeIf { it.isNotBlank() }?.let { bestOriginUrl = it }
                                        if (apiClient.transport.hathHealth.nodeKeyFor(nextSrc.imageUrl) in triedNodeKeys) {
                                            nlCycleDetected = true
                                        }
                                        source = nextSrc
                                        totalSwitches++
                                    }
                                    continue
                                }
                                break
                            }
                        }
                    } else {
                        val file = downloadSingle(
                            source = source,
                            gid = gid,
                            pageIndex = pageIndex,
                            handle = handle,
                            attemptIndex = networkAttempts,
                            disableBodyStall = disableStallThisTry,
                        )
                        Triple(file, source, 0)
                    }
                    totalSwitches += extraSwitches

                    apiClient.transport.hathHealth.recordSuccess(
                        url = downloaded.url,
                        ttfbMs = downloaded.ttfbMs,
                        bytes = downloaded.bytes,
                        bodyMillis = downloaded.bodyMs,
                        reloadNl = winnerSource.reloadNl,
                    )
                    pageFailedNls.remove(key)
                    pageFailedNodes.remove(key)
                    val target = directDestFile ?: diskFileFor(gid, pageIndex)
                    target.parentFile?.mkdirs()
                    if (!downloaded.file.renameTo(target)) {
                        downloaded.file.copyTo(target, overwrite = true)
                        downloaded.file.delete()
                    }
                    if (directDestFile == null) maybeTrimDiskCache()
                    val totalMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNs)
                    return@request EhPageLoadResult(
                        gid = gid,
                        pageIndex = pageIndex,
                        file = target,
                        bytes = downloaded.bytes,
                        totalMs = totalMs,
                        metaMs = metaMs,
                        ttfbMs = downloaded.ttfbMs,
                        bodyMs = downloaded.bodyMs,
                        hathNode = apiClient.transport.hathHealth.nodeKeyFor(downloaded.url),
                        nlSwitchCount = totalSwitches,
                        nlChain = accumulatedNl.toList(),
                        resolvedViaShowpage = winnerSource.resolvedViaShowpageApi,
                        fromDiskCache = false,
                        width = winnerSource.width,
                        height = winnerSource.height,
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (preempted: EhBackgroundPreempted) {
                    // Race guard: if a visible caller promoted this in-flight prefetch right as it yielded,
                    // un-mark activeNodeKey so proactiveSkips won't skip this healthy node unnecessarily!
                    if (handle.isVisible) {
                        triedNodeKeys.remove(activeNodeKey)
                        realTriedKeys.remove(activeNodeKey)
                        handle.emitStatus("已切回前台优先加载...")
                        continue
                    }
                    throw preempted
                } catch (quota: EhQuotaExceededException) {
                    quota509Errors.incrementAndGet()
                    apiClient.transport.hathHealth.recordFailure(source.imageUrl, isQuota509 = true, reloadNl = source.reloadNl)
                    tripQuotaOrBanCircuit(quota)
                    throw quota
                } catch (ban: EhIpBannedException) {
                    tripQuotaOrBanCircuit(ban)
                    throw ban
                } catch (stall: EhHathBodyStallException) {
                    lastError = stall
                    networkAttempts++
                    // Remember the fastest alive slow node in case E-Hentai's nl pool loops back to dead clusters!
                    if (stall.observedBytesPerSec > bestSlowAliveRate) {
                        bestSlowAliveRate = stall.observedBytesPerSec
                        bestSlowAliveSource = source
                    }
                    apiClient.transport.hathHealth.recordBodyStall(source.imageUrl, stall.observedBytesPerSec, reloadNl = source.reloadNl)
                    val nextNl = source.reloadNl
                    val maxNow = if (handle.isVisible) maxNetworkRetries else minOf(2, maxNetworkRetries)
                    if (networkAttempts <= maxNow && !nextNl.isNullOrBlank()) {
                        bodyStallsRescued.incrementAndGet()
                        val addedNew = seenNlsThisCall.add(nextNl)
                        accumulatedNl.add(nextNl)
                        if (!addedNew) {
                            nlCycleDetected = true
                            continue
                        }
                        handle.emitStatus("节点掉速，自动 &nl= 切换新节点...")
                        val nextSrc = switchHathNodeViaNl(gid, galleryToken, source, accumulatedNl.toList())
                        nextSrc.originUrl?.takeIf { it.isNotBlank() }?.let { bestOriginUrl = it }
                        if (apiClient.transport.hathHealth.nodeKeyFor(nextSrc.imageUrl) in triedNodeKeys) {
                            nlCycleDetected = true
                        }
                        source = nextSrc
                        totalSwitches++
                        continue
                    }
                    val (rescued, originErr) = tryOriginFallbackIfLoggedIn(
                        gid, pageIndex, source, bestOriginUrl, key, startedNs, metaMs, totalSwitches, accumulatedNl, handle, directDestFile,
                    )
                    if (rescued != null) return@request rescued
                    if (originErr != null) lastOriginError = originErr
                    val proxyRescued = trySplitProxyHathFallback(
                        gid, pageIndex, source, key, startedNs, metaMs, totalSwitches, accumulatedNl, handle, directDestFile,
                    )
                    if (proxyRescued != null) return@request proxyRescued
                    throw EhException("${stall.message} [nl×$totalSwitches]")
                } catch (err: Throwable) {
                    lastError = err
                    networkAttempts++
                    val failedNodeKey = apiClient.transport.hathHealth.nodeKeyFor(source.imageUrl)
                    apiClient.transport.hathHealth.recordFailure(source.imageUrl, reloadNl = source.reloadNl)
                    rememberPageFailure(key, failedNodeKey, source.reloadNl)
                    val is404 = err is EhHttpException && err.code == 404
                    if (is404) {
                        // HTTP 404 on H@H usually means expired keystamp or unsynced mirror -> purge cache!
                        resolvedMetaCache.remove(key)
                    }
                    val nextNl = source.reloadNl
                    val maxNow = if (handle.isVisible) maxNetworkRetries else minOf(2, maxNetworkRetries)
                    if (networkAttempts <= maxNow && !nextNl.isNullOrBlank()) {
                        val addedNew = seenNlsThisCall.add(nextNl)
                        accumulatedNl.add(nextNl)
                        if (!addedNew) {
                            nlCycleDetected = true
                            if (bestSlowAliveSource != null && !useSlowAliveRescue) continue
                        } else {
                            handle.emitStatus(if (is404) "节点 404，刷新 keystamp 并换新节点..." else "节点失败，自动 &nl= 切换备用节点...")
                            val nextSrc = switchHathNodeViaNl(gid, galleryToken, source, accumulatedNl.toList())
                            nextSrc.originUrl?.takeIf { it.isNotBlank() }?.let { bestOriginUrl = it }
                            if (apiClient.transport.hathHealth.nodeKeyFor(nextSrc.imageUrl) in triedNodeKeys) {
                                nlCycleDetected = true
                            }
                            source = nextSrc
                            totalSwitches++
                            continue
                        }
                    }
                    val (rescued, originErr) = tryOriginFallbackIfLoggedIn(
                        gid, pageIndex, source, bestOriginUrl, key, startedNs, metaMs, totalSwitches, accumulatedNl, handle, directDestFile,
                    )
                    if (rescued != null) return@request rescued
                    if (originErr != null) lastOriginError = originErr
                    val proxyRescued = trySplitProxyHathFallback(
                        gid, pageIndex, source, key, startedNs, metaMs, totalSwitches, accumulatedNl, handle, directDestFile,
                    )
                    if (proxyRescued != null) return@request proxyRescued
                    if (totalSwitches > 0) {
                        val originNote = lastOriginError?.let { " | 源站兜底: $it" }.orEmpty()
                        throw EhException("${lastError.message ?: lastError::class.java.simpleName} [nl×$totalSwitches]$originNote", lastError)
                    }
                    throw lastError
                }
            }
            val (rescued, originErr) = tryOriginFallbackIfLoggedIn(
                gid, pageIndex, source, bestOriginUrl, key, startedNs, metaMs, totalSwitches, accumulatedNl, handle, directDestFile,
            )
            if (rescued != null) return@request rescued
            if (originErr != null) lastOriginError = originErr
            val proxyRescued = trySplitProxyHathFallback(
                gid, pageIndex, source, key, startedNs, metaMs, totalSwitches, accumulatedNl, handle, directDestFile,
            )
            if (proxyRescued != null) return@request proxyRescued
            throw lastError ?: EhException(formatCycleFailureMessage(totalSwitches, bestOriginUrl, lastOriginError))
        }
    }

    private fun formatCycleFailureMessage(
        totalSwitches: Int,
        bestOriginUrl: String?,
        lastOriginError: String?,
    ): String {
        val loggedIn = apiClient.transport.cookieJar.authCookie.isLoggedIn
        return when {
            !loggedIn -> "该页区域 H@H 节点均无响应 [nl×$totalSwitches]（登录免费 E 站账号可开启官方源站直出兜底）"
            !lastOriginError.isNullOrBlank() -> "该页区域 H@H 均失败，官方源站兜底失败($lastOriginError) [nl×$totalSwitches]"
            bestOriginUrl.isNullOrBlank() -> "该页区域 H@H 节点均无响应 [nl×$totalSwitches]（该页未提供官方原图兜底链接，可重试或切智能分流）"
            else -> "该页区域 H@H 节点均无响应 [nl×$totalSwitches]"
        }
    }

    /** Ultimate logged-in fallback: stream full image directly to disk via SNI-less Channel A `originUrl`. */
    private suspend fun tryOriginFallbackIfLoggedIn(
        gid: Long,
        pageIndex: Int,
        source: ResolvedPageSource,
        bestOriginUrl: String?,
        key: PageKey,
        startedNs: Long,
        metaMs: Long,
        totalSwitches: Int,
        accumulatedNl: LinkedHashSet<String>,
        handle: EhLoadHandle,
        directDestFile: File? = null,
    ): Pair<EhPageLoadResult?, String?> {
        val originUrl = bestOriginUrl?.takeIf { it.isNotBlank() } ?: source.originUrl
        if (originUrl.isNullOrBlank() || !apiClient.transport.cookieJar.authCookie.isLoggedIn) {
            return null to null
        }
        if (isOriginGpCircuitOpen()) {
            return null to "原图需GP(已自动跳过)"
        }
        handle.emitStatus("H@H 均失败，自动切换官方源站原图兜底...")
        val tmpFile = File(cacheDir, "tmp_origin_${gid}_${pageIndex}_${UUID.randomUUID()}.part")
        val res = try {
            val referer = apiClient.urlBuilder.singlePageUrl(gid, source.ptoken, pageIndex)
            val bytesWritten = apiClient.fetchOriginImageToFile(originUrl, referer, tmpFile)
            val target = directDestFile ?: diskFileFor(gid, pageIndex)
            target.parentFile?.mkdirs()
            if (!tmpFile.renameTo(target)) {
                tmpFile.copyTo(target, overwrite = true)
                tmpFile.delete()
            }
            if (directDestFile == null) maybeTrimDiskCache()
            pageFailedNls.remove(key)
            pageFailedNodes.remove(key)
            Result.success(
                EhPageLoadResult(
                    gid = gid,
                    pageIndex = pageIndex,
                    file = target,
                    bytes = bytesWritten,
                    totalMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNs),
                    metaMs = metaMs,
                    ttfbMs = 0L,
                    bodyMs = 0L,
                    hathNode = "e-hentai-origin",
                    nlSwitchCount = totalSwitches,
                    nlChain = accumulatedNl.toList(),
                    resolvedViaShowpage = false,
                    fromDiskCache = false,
                    width = source.width,
                    height = source.height,
                )
            )
        } catch (ce: CancellationException) {
            tmpFile.delete()
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
        return if (res.isSuccess) {
            res.getOrNull() to null
        } else {
            tmpFile.delete()
            val err = res.exceptionOrNull()
            if (err is EhQuotaExceededException) {
                quota509Errors.incrementAndGet()
                tripQuotaOrBanCircuit(err)
                throw err
            }
            if (err is EhIpBannedException) {
                tripQuotaOrBanCircuit(err)
                throw err
            }
            if (err is EhOriginGpRequiredException) {
                // Auto-circuit-break /fullimg/ for 30 minutes so 0-GP accounts don't waste timeouts on every page!
                originGpCircuitUntilMs = System.currentTimeMillis() + ORIGIN_GP_CIRCUIT_MS
            }
            null to (err?.message ?: err?.javaClass?.simpleName ?: "未知错误")
        }
    }

    /**
     * Ultimate single-page rescue in `SPLIT_CONTROL_PROXY_HATH_DIRECT` mode:
     * When all direct H@H mirrors fail/cycle for a stubborn page, tunnel ONLY this single page
     * through the user's configured proxy so 95% of pages stay fast direct while the last 5% never fail!
     */
    private suspend fun trySplitProxyHathFallback(
        gid: Long,
        pageIndex: Int,
        source: ResolvedPageSource,
        key: PageKey,
        startedNs: Long,
        metaMs: Long,
        totalSwitches: Int,
        accumulatedNl: LinkedHashSet<String>,
        handle: EhLoadHandle,
        directDestFile: File? = null,
    ): EhPageLoadResult? {
        val proxyClient = apiClient.transport.hathProxyFallbackClient ?: return null
        handle.emitStatus("直连节点均不可达，临时借道代理兜底拉取...")
        val res = try {
            val referer = apiClient.urlBuilder.singlePageUrl(gid, source.ptoken, pageIndex)
            val downloaded = fetcher.fetchToTempFile(
                url = source.imageUrl,
                referer = referer,
                tempFileFactory = { File(cacheDir, "tmp_proxy_${gid}_${pageIndex}_${UUID.randomUUID()}.part") },
                acquirePermit = {
                    scheduler.acquire(
                        isVisible = { handle.isVisible },
                        hasVisibleRequest = { handle.hasVisibleRequest },
                        isRescueRace = true,
                    )
                },
                shouldPreempt = { !handle.isVisible && scheduler.shouldYieldBackground(handle.hasVisibleRequest) },
                attemptIndex = 2,
                relaxWatchdogs = true,
                disableBodyStall = true,
                overrideClient = proxyClient,
            )
            val target = directDestFile ?: diskFileFor(gid, pageIndex)
            target.parentFile?.mkdirs()
            if (!downloaded.file.renameTo(target)) {
                downloaded.file.copyTo(target, overwrite = true)
                downloaded.file.delete()
            }
            if (directDestFile == null) maybeTrimDiskCache()
            pageFailedNls.remove(key)
            pageFailedNodes.remove(key)
            Result.success(
                EhPageLoadResult(
                gid = gid,
                pageIndex = pageIndex,
                file = target,
                bytes = downloaded.bytes,
                totalMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNs),
                metaMs = metaMs,
                ttfbMs = downloaded.ttfbMs,
                bodyMs = downloaded.bodyMs,
                hathNode = "proxy-rescue:${apiClient.transport.hathHealth.nodeKeyFor(downloaded.url)}",
                nlSwitchCount = totalSwitches,
                nlChain = accumulatedNl.toList(),
                resolvedViaShowpage = source.resolvedViaShowpageApi,
                fromDiskCache = false,
                width = source.width,
                height = source.height,
            )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
        return res.getOrNull()
    }

    /**
     * Quota-friendly delayed visible race: starts primary download; ONLY if primary hasn't finished
     * after [visibleDelayedRaceMs] (2.2s), resolves an alternate `&nl=` H@H node in parallel and
     * races both — first success wins and cancels the loser cleanly!
     *
     * Thread-safe & stateful (v0.1.7): never mutates caller's sets concurrently and ALWAYS returns
     * the latest rescue `ResolvedPageSource` + failed node telemetry on dual failure so outer retries
     * keep advancing along the cumulative `&nl=` chain (reaching official `NZE-` fallback edges).
     */
    private suspend fun fetchWithDelayedVisibleRace(
        gid: Long,
        galleryToken: String,
        pageIndex: Int,
        key: PageKey,
        primarySource: ResolvedPageSource,
        baseNlSnapshot: List<String>,
        baseTriedNodes: Set<String>,
        handle: EhLoadHandle,
        onStatus: ((String) -> Unit)?,
    ): DelayedRaceOutcome {
        // Measure elapsed download time ONLY after the network permit is actually acquired (prevents 0ms false
        // double-racing when a PREFETCH request sat in the scheduler queue > 2.2s before promotion!).
        val primaryNetworkStartedMs = AtomicLong(0L)
        val primaryBytes = AtomicLong(0L)
        val primaryContentLen = AtomicLong(-1L)
        val primaryElapsed = AtomicLong(0L)
        val primaryTask = scope.async {
            try {
                Result.success(
                    downloadSingle(
                        source = primarySource,
                        gid = gid,
                        pageIndex = pageIndex,
                        handle = handle,
                        attemptIndex = 0,
                        onPermitAcquired = {
                            primaryNetworkStartedMs.compareAndSet(0L, System.currentTimeMillis())
                        },
                        onBodyProgress = { bytes, total, elapsed ->
                            primaryBytes.set(bytes)
                            primaryContentLen.set(total)
                            primaryElapsed.set(elapsed)
                            handle.emitProgress(bytes, total, elapsed)
                        },
                    )
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }
        var secondaryTask: Deferred<Result<EhDownloadedFile>>? = null
        var winnerFile: File? = null
        try {
            // If started as PREFETCH, wait silently until EITHER primary finishes OR caller promotes to VISIBLE!
            if (!handle.isVisible) {
                val earlyPrefetch: Result<EhDownloadedFile>? = select {
                    primaryTask.onAwait { it }
                    handle.promotedToVisible.onAwait { null }
                }
                if (earlyPrefetch != null) {
                    if (earlyPrefetch.isSuccess) {
                        val win = earlyPrefetch.getOrThrow()
                        winnerFile = win.file
                        return DelayedRaceOutcome.Winner(
                            file = win,
                            source = primarySource,
                            extraSwitches = 0,
                            addedNls = emptyList(),
                            triedNodes = emptySet(),
                        )
                    }
                    throw checkNotNull(earlyPrefetch.exceptionOrNull())
                }
            }

            // Now visibly focused: wait ONLY the remaining slice of [visibleDelayedRaceMs] since actual network start!
            val netStart = primaryNetworkStartedMs.get()
            val alreadyElapsedMs = if (netStart > 0L) (System.currentTimeMillis() - netStart).coerceAtLeast(0L) else 0L
            val remainingRaceDelayMs = (visibleDelayedRaceMs - alreadyElapsedMs).coerceAtLeast(0L)
            val early = if (remainingRaceDelayMs > 0L) {
                withTimeoutOrNull(remainingRaceDelayMs) { primaryTask.await() }
            } else if (primaryTask.isCompleted) {
                primaryTask.await()
            } else {
                null
            }
            if (early != null) {
                if (early.isSuccess) {
                    val win = early.getOrThrow()
                    winnerFile = win.file
                    return DelayedRaceOutcome.Winner(
                        file = win,
                        source = primarySource,
                        extraSwitches = 0,
                        addedNls = emptyList(),
                        triedNodes = emptySet(),
                    )
                }
                throw checkNotNull(early.exceptionOrNull())
            }

            // Quota guard: if primary is actively streaming fast (>= 256 KB/s) or already >= 50% done
            // on a large PNG, let it finish instead of burning a second Image Limits hit!
            val pBytes = primaryBytes.get()
            val pTotal = primaryContentLen.get()
            val pElapsed = primaryElapsed.get().coerceAtLeast(1L)
            val pRate = (pBytes * 1_000L) / pElapsed
            val primaryHealthyStreaming = pBytes > 0L && (
                pRate >= HEALTHY_STREAM_SKIP_RACE_BPS ||
                    (pTotal > 0L && pBytes * 2L >= pTotal)
                )
            val primaryNl = primarySource.reloadNl
            if (primaryNl.isNullOrBlank() || primaryHealthyStreaming) {
                val res = primaryTask.await()
                if (res.isSuccess) {
                    val win = res.getOrThrow()
                    winnerFile = win.file
                    return DelayedRaceOutcome.Winner(
                        file = win,
                        source = primarySource,
                        extraSwitches = 0,
                        addedNls = emptyList(),
                        triedNodes = emptySet(),
                    )
                }
                throw checkNotNull(res.exceptionOrNull())
            }

            delayedRacesTriggered.incrementAndGet()
            onStatus?.invoke("节点较慢 (>2.2s)，正在并发抢跑备用节点...")
            val localNls = java.util.Collections.synchronizedSet(LinkedHashSet<String>(baseNlSnapshot))
            val localTried = ConcurrentHashMap.newKeySet<String>().apply { addAll(baseTriedNodes) }
            val raceSwitches = AtomicInteger(0)
            val secondarySourceRef = AtomicReference<ResolvedPageSource?>(null)

            fun recordRaceError(src: ResolvedPageSource, err: Throwable?) {
                val nodeKey = apiClient.transport.hathHealth.nodeKeyFor(src.imageUrl)
                when (err) {
                    is EhHathBodyStallException -> {
                        apiClient.transport.hathHealth.recordBodyStall(src.imageUrl, err.observedBytesPerSec, reloadNl = src.reloadNl)
                    }
                    is EhQuotaExceededException -> {
                        apiClient.transport.hathHealth.recordFailure(src.imageUrl, isQuota509 = true, reloadNl = src.reloadNl)
                    }
                    else -> {
                        apiClient.transport.hathHealth.recordFailure(src.imageUrl, isQuota509 = false, reloadNl = src.reloadNl)
                    }
                }
                rememberPageFailure(key, nodeKey, src.reloadNl)
            }

            val secTask: Deferred<Result<EhDownloadedFile>> = scope.async {
                try {
                    localNls.add(primaryNl)
                    val nlSnap0 = synchronized(localNls) { localNls.toList() }
                    var alt = switchHathNodeViaNl(gid, galleryToken, primarySource, nlSnap0)
                    raceSwitches.incrementAndGet()
                    var skips = 0
                    while (skips < 4) {
                        val altKey = apiClient.transport.hathHealth.nodeKeyFor(alt.imageUrl)
                        val altNl = alt.reloadNl
                        val bad = altKey in localTried || apiClient.transport.hathHealth.isCooledDown(alt.imageUrl, altNl)
                        if (!bad || altNl.isNullOrBlank() || !localNls.add(altNl)) break
                        localTried.add(altKey)
                        val nlSnap = synchronized(localNls) { localNls.toList() }
                        alt = switchHathNodeViaNl(gid, galleryToken, alt, nlSnap)
                        raceSwitches.incrementAndGet()
                        skips++
                    }
                    localTried.add(apiClient.transport.hathHealth.nodeKeyFor(alt.imageUrl))
                    secondarySourceRef.set(alt)
                    Result.success(
                        downloadSingle(
                            source = alt,
                            gid = gid,
                            pageIndex = pageIndex,
                            handle = handle,
                            attemptIndex = 1,
                            isRescueRace = true,
                            onBodyProgress = { bytes, total, elapsed ->
                                handle.emitProgress(bytes, total, elapsed)
                            },
                        )
                    )
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    Result.failure(t)
                }
            }
            secondaryTask = secTask

            val (firstResult, isPrimaryWinner, otherTask) =
                select<Triple<Result<EhDownloadedFile>, Boolean, Deferred<Result<EhDownloadedFile>>>> {
                    primaryTask.onAwait { Triple(it, true, secTask) }
                    secTask.onAwait { Triple(it, false, primaryTask) }
                }

            if (firstResult.isSuccess) {
                val win = firstResult.getOrThrow()
                winnerFile = win.file
                // If rescue node beat a stalled primary (>2.2s), penalize the slow primary in hathHealth
                // so subsequent pages don't keep getting stuck on the same half-dead node!
                if (!isPrimaryWinner) {
                    val loserElapsed = primaryElapsed.get().coerceAtLeast(1L)
                    val loserBytes = primaryBytes.get()
                    val observedBps = if (loserBytes > 0L) (loserBytes * 1_000L) / loserElapsed else 0L
                    apiClient.transport.hathHealth.recordBodyStall(
                        primarySource.imageUrl,
                        observedBps,
                        reloadNl = primarySource.reloadNl,
                    )
                    rememberPageFailure(
                        key,
                        apiClient.transport.hathHealth.nodeKeyFor(primarySource.imageUrl),
                        primarySource.reloadNl,
                    )
                }
                // Truly non-blocking loser cleanup (tasks are owned by pipeline scope, not inner supervisorScope!)
                cancelLoserAsync(otherTask, winnerFile)
                val winSrc = if (isPrimaryWinner) primarySource else (secondarySourceRef.get() ?: primarySource)
                return DelayedRaceOutcome.Winner(
                    file = win,
                    source = winSrc,
                    extraSwitches = raceSwitches.get(),
                    addedNls = synchronized(localNls) { localNls.toList() },
                    triedNodes = localTried.toSet(),
                )
            }

            val firstErr = firstResult.exceptionOrNull()
            val primaryErr: Throwable?
            val secondaryErr: Throwable?
            if (isPrimaryWinner) {
                recordRaceError(primarySource, firstErr)
            } else {
                secondarySourceRef.get()?.let { sec -> recordRaceError(sec, firstErr) }
            }

            val secondResult = otherTask.await()
            if (secondResult.isSuccess) {
                val win = secondResult.getOrThrow()
                winnerFile = win.file
                val winSrc = if (!isPrimaryWinner) primarySource else (secondarySourceRef.get() ?: primarySource)
                return DelayedRaceOutcome.Winner(
                    file = win,
                    source = winSrc,
                    extraSwitches = raceSwitches.get(),
                    addedNls = synchronized(localNls) { localNls.toList() },
                    triedNodes = localTried.toSet(),
                )
            }

            val secondErr = secondResult.exceptionOrNull()
            if (!isPrimaryWinner) {
                recordRaceError(primarySource, secondErr)
                primaryErr = secondErr
                secondaryErr = firstErr
            } else {
                secondarySourceRef.get()?.let { sec -> recordRaceError(sec, secondErr) }
                primaryErr = firstErr
                secondaryErr = secondErr
            }

            val secSrc = secondarySourceRef.get()
            var slowCand: ResolvedPageSource? = null
            var slowRate = -1L
            if (primaryErr is EhHathBodyStallException && primaryErr.observedBytesPerSec > slowRate) {
                slowCand = primarySource
                slowRate = primaryErr.observedBytesPerSec
            }
            if (secSrc != null && secondaryErr is EhHathBodyStallException && secondaryErr.observedBytesPerSec > slowRate) {
                slowCand = secSrc
                slowRate = secondaryErr.observedBytesPerSec
            }

            val candidates = listOfNotNull(firstErr, secondErr)
            val err = candidates.firstOrNull { it is EhQuotaExceededException || it is EhIpBannedException }
                ?: checkNotNull(secondErr ?: firstErr)
            return DelayedRaceOutcome.BothFailed(
                error = err,
                latestSource = secSrc ?: primarySource,
                extraSwitches = raceSwitches.get(),
                addedNls = synchronized(localNls) { localNls.toList() },
                triedNodes = localTried.toSet(),
                slowAliveCandidate = slowCand,
                slowAliveRate = slowRate,
            )
        } finally {
            cancelLoserAsync(primaryTask, winnerFile)
            secondaryTask?.let { cancelLoserAsync(it, winnerFile) }
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun cancelLoserAsync(
        task: Deferred<Result<EhDownloadedFile>>,
        winnerFile: File?,
    ) {
        if (task.isActive) task.cancel()
        task.invokeOnCompletion {
            if (!task.isCancelled) {
                val done = runCatching { task.getCompleted() }.getOrNull()?.getOrNull()
                if (done != null && done.file != winnerFile) {
                    runCatching { done.file.delete() }
                }
            }
        }
    }

    private suspend fun downloadSingle(
        source: ResolvedPageSource,
        gid: Long,
        pageIndex: Int,
        handle: EhLoadHandle,
        attemptIndex: Int,
        disableBodyStall: Boolean = false,
        isRescueRace: Boolean = false,
        onPermitAcquired: (() -> Unit)? = null,
        onBodyProgress: ((bytesRead: Long, contentLength: Long, elapsedMs: Long) -> Unit)? = null,
    ): EhDownloadedFile {
        val referer = apiClient.urlBuilder.singlePageUrl(gid, source.ptoken, pageIndex)
        val isOfficialFallbackEdge = source.reloadNl?.startsWith("NZE-", ignoreCase = true) == true
        return fetcher.fetchToTempFile(
            url = source.imageUrl,
            referer = referer,
            tempFileFactory = { File(cacheDir, "tmp_${gid}_${pageIndex}_${UUID.randomUUID()}.part") },
            acquirePermit = {
                scheduler.acquire(
                    isVisible = { handle.isVisible },
                    hasVisibleRequest = { handle.hasVisibleRequest },
                    isRescueRace = isRescueRace,
                )
            },
            shouldPreempt = { !handle.isVisible && scheduler.shouldYieldBackground(handle.hasVisibleRequest) },
            attemptIndex = attemptIndex,
            relaxWatchdogs = isOfficialFallbackEdge || attemptIndex >= 2 || disableBodyStall,
            disableBodyStall = disableBodyStall,
            onPermitAcquired = onPermitAcquired,
            onBodyProgress = onBodyProgress ?: { bytes, total, elapsed ->
                handle.emitProgress(bytes, total, elapsed)
            },
        )
    }

    private fun prewarmImageHostDns(imageUrl: String) {
        val host = imageUrl.toHttpUrlOrNull()?.host?.lowercase().orEmpty()
        if (host.isNotBlank()) {
            apiClient.transport.dohDns.prewarmHostAsync(host)
        }
    }

    private suspend fun switchHathNodeViaNl(
        gid: Long,
        galleryToken: String,
        current: ResolvedPageSource,
        nlChain: List<String>,
    ): ResolvedPageSource = nlSwitchSemaphore.withPermit {
        nlSwitches.incrementAndGet()
        val refreshed = try {
            apiClient.resolvePageSource(
                gid = gid,
                ptoken = current.ptoken,
                pageIndex = current.pageIndex,
                nlChain = nlChain,
            )
        } catch (quota: EhQuotaExceededException) {
            quota509Errors.incrementAndGet()
            tripQuotaOrBanCircuit(quota)
            throw quota
        } catch (ban: EhIpBannedException) {
            tripQuotaOrBanCircuit(ban)
            throw ban
        }
        harvestNeighborPtokens(gid, galleryToken, refreshed)
        putCachedMeta(PageKey(gid, current.pageIndex), refreshed)
        prewarmImageHostDns(refreshed.imageUrl)
        refreshed
    }

    suspend fun ensureResolvedMeta(
        gid: Long,
        galleryToken: String,
        pageIndex: Int,
    ): ResolvedPageSource {
        val key = PageKey(gid, pageIndex)
        getFreshCachedMeta(key)?.let {
            prewarmImageHostDns(it.imageUrl)
            return it
        }
        val mutex = metaMutexFor(key)
        return mutex.withLock {
            getFreshCachedMeta(key)?.let {
                prewarmImageHostDns(it.imageUrl)
                return it
            }
            try {
                val ptoken = ensurePageToken(gid, galleryToken, pageIndex)
                val resolved = apiClient.resolvePageSource(gid, ptoken, pageIndex, nlChain = emptyList())
                harvestNeighborPtokens(gid, galleryToken, resolved)
                putCachedMeta(key, resolved)
                prewarmImageHostDns(resolved.imageUrl)
                resolved
            } catch (quota: EhQuotaExceededException) {
                quota509Errors.incrementAndGet()
                tripQuotaOrBanCircuit(quota)
                throw quota
            } catch (ban: EhIpBannedException) {
                tripQuotaOrBanCircuit(ban)
                throw ban
            }
        }
    }

    private fun putCachedMeta(key: PageKey, source: ResolvedPageSource) {
        val now = System.currentTimeMillis()
        if (resolvedMetaCache.size >= MAX_RESOLVED_META_ENTRIES) {
            resolvedMetaCache.entries.removeIf { now - it.value.cachedAtMs > META_KEYSTAMP_TTL_MS }
            if (resolvedMetaCache.size >= MAX_RESOLVED_META_ENTRIES) {
                val oldest = resolvedMetaCache.entries
                    .sortedBy { it.value.cachedAtMs }
                    .take((resolvedMetaCache.size - MAX_RESOLVED_META_ENTRIES / 2).coerceAtLeast(1))
                    .map { it.key }
                oldest.forEach { resolvedMetaCache.remove(it) }
            }
        }
        resolvedMetaCache[key] = CachedMeta(source, now)
        if (source.width > 0 && source.height > 0) {
            runCatching { onPageDimensionsResolved?.invoke(key.gid, key.pageIndex, source.width, source.height) }
        }
    }

    private fun trimGalleryIndicesIfNeeded() {
        if (galleryIndices.size >= MAX_GALLERY_INDICES) {
            val victims = galleryIndices.keys.take((galleryIndices.size - MAX_GALLERY_INDICES / 2).coerceAtLeast(1))
            victims.forEach { galleryIndices.remove(it) }
        }
    }

    private fun getFreshCachedMeta(key: PageKey): ResolvedPageSource? {
        val cached = resolvedMetaCache[key] ?: return null
        if (System.currentTimeMillis() - cached.cachedAtMs > META_KEYSTAMP_TTL_MS) {
            resolvedMetaCache.remove(key, cached)
            return null
        }
        return cached.source
    }

    private fun rememberPageFailure(key: PageKey, nodeKey: String, nl: String?) {
        if (pageFailedNodes.size >= MAX_FAILED_TRACK_ENTRIES && !pageFailedNodes.containsKey(key)) {
            pageFailedNodes.keys.take(MAX_FAILED_TRACK_ENTRIES / 4).forEach { pageFailedNodes.remove(it) }
        }
        if (pageFailedNls.size >= MAX_FAILED_TRACK_ENTRIES && !pageFailedNls.containsKey(key)) {
            pageFailedNls.keys.take(MAX_FAILED_TRACK_ENTRIES / 4).forEach { pageFailedNls.remove(it) }
        }
        pageFailedNodes.computeIfAbsent(key) { ConcurrentHashMap.newKeySet() }.add(nodeKey)
        if (!nl.isNullOrBlank()) {
            pageFailedNls.computeIfAbsent(key) { ConcurrentHashMap.newKeySet() }.add(nl)
        }
    }

    suspend fun ensurePageToken(
        gid: Long,
        galleryToken: String,
        pageIndex: Int,
    ): String {
        val state = galleryIndices.computeIfAbsent(gid) {
            GalleryIndexState(token = galleryToken, totalPages = 0, previewsPerPage = 20)
        }
        state.tokens[pageIndex]?.let { return it.ptoken }

        state.previewFetchMutex.withLock {
            state.tokens[pageIndex]?.let { return it.ptoken }

            if (0 !in state.fetchedPreviewPages) {
                val p0 = apiClient.fetchGalleryDetail(gid, state.token, previewPage = 0)
                seedGalleryDetail(p0)
                state.tokens[pageIndex]?.let { return it.ptoken }
            }

            var perPage = state.previewsPerPage.coerceAtLeast(1)
            var targetPreviewPage = ((pageIndex - 1) / perPage).coerceAtLeast(0)
            val attemptedPages = HashSet<Int>()

            repeat(3) {
                if (!attemptedPages.add(targetPreviewPage)) return@repeat
                val detail = apiClient.fetchGalleryDetail(gid, state.token, previewPage = targetPreviewPage)
                seedGalleryDetail(detail)
                state.tokens[pageIndex]?.let { return it.ptoken }

                val minP = detail.pageTokens.minOfOrNull { it.pageIndex }
                val maxP = detail.pageTokens.maxOfOrNull { it.pageIndex }
                if (minP != null && maxP != null) {
                    val actualSpan = (maxP - minP + 1).coerceAtLeast(1)
                    if (targetPreviewPage > 0 && minP > 1) {
                        val inferredStride = ((minP - 1) / targetPreviewPage).coerceAtLeast(actualSpan)
                        if (inferredStride > 0) {
                            perPage = inferredStride
                            state.previewsPerPage = inferredStride
                        }
                    }
                    targetPreviewPage = when {
                        pageIndex < minP -> ((pageIndex - 1) / perPage).coerceAtLeast(0).let {
                            if (it == targetPreviewPage) (targetPreviewPage - 1).coerceAtLeast(0) else it
                        }
                        pageIndex > maxP -> ((pageIndex - 1) / perPage).coerceAtLeast(targetPreviewPage + 1)
                        else -> targetPreviewPage
                    }
                } else {
                    return@repeat
                }
            }

            state.tokens[pageIndex]?.let { return it.ptoken }
            throw EhException(
                "无法获取第 $pageIndex 页的 ptoken (gid=$gid, stride=${state.previewsPerPage}, known=${state.tokens.size})"
            )
        }
    }

    private fun percentile(sorted: List<Long>, p: Double): Long {
        if (sorted.isEmpty()) return 0L
        val idx = ((sorted.size - 1) * p).toInt().coerceIn(0, sorted.lastIndex)
        return sorted[idx]
    }

    private fun diskFileFor(gid: Long, pageIndex: Int): File =
        File(cacheDir, "eh_${gid}_p${pageIndex}.img")

    private fun maybeTrimDiskCache() {
        if (diskTrimCounter.incrementAndGet() % 20 != 0) return
        synchronized(diskTrimLock) {
            val files = cacheDir.listFiles { f -> f.isFile && f.name.endsWith(".img") } ?: return
            var total = files.sumOf { it.length() }
            if (total <= maxDiskCacheBytes) return
            val now = System.currentTimeMillis()
            val sorted = files.sortedBy { f ->
                maxOf(f.lastModified(), diskAccessTimesMs[f.absolutePath] ?: 0L)
            }
            val target = (maxDiskCacheBytes * 0.8).toLong()
            for (file in sorted) {
                if (total <= target) break
                // Never evict actively decoded files or freshly accessed/written pages!
                if ((protectedDiskFiles[file.absolutePath]?.get() ?: 0) > 0) continue
                val lastUsed = maxOf(file.lastModified(), diskAccessTimesMs[file.absolutePath] ?: 0L)
                if (now - lastUsed < ACTIVE_FILE_TRIM_GRACE_MS) continue
                val len = file.length()
                if (file.delete()) {
                    diskAccessTimesMs.remove(file.absolutePath)
                    total -= len
                }
            }
        }
    }

    private companion object {
        // E-Hentai H@H keystamps expire after ~10–15 minutes; evict cached metadata at 8m to prevent 404s.
        private const val META_KEYSTAMP_TTL_MS = 8L * 60L * 1_000L
        private const val ORIGIN_GP_CIRCUIT_MS = 30L * 60L * 1_000L
        private const val QUOTA_CIRCUIT_MS = 5L * 60L * 1_000L
        private const val IP_BAN_CIRCUIT_MS = 5L * 60L * 1_000L
        private const val HEALTHY_STREAM_SKIP_RACE_BPS = 256L * 1024L
        private const val LRU_TOUCH_INTERVAL_MS = 60_000L
        private const val RAPID_FLIP_WINDOW_MS = 400L
        private const val RAPID_FLIP_DEBOUNCE_MS = 200L
        private const val ACTIVE_FILE_TRIM_GRACE_MS = 30_000L
        private const val MAX_GALLERY_INDICES = 64
        private const val MAX_RESOLVED_META_ENTRIES = 512
        private const val MAX_FAILED_TRACK_ENTRIES = 256
    }
}
