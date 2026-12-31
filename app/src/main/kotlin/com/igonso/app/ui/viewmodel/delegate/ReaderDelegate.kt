package com.igonso.app.ui.viewmodel.delegate

import android.content.Context
import com.igonso.app.data.DecodedReaderMedia
import com.igonso.app.data.DownloadGalleryTask
import com.igonso.app.data.DownloadStatus
import com.igonso.app.data.IgonsoDownloadManager
import com.igonso.app.data.IgonsoEngine
import com.igonso.app.data.IgonsoUiPrefs
import com.igonso.app.data.PageBookmark
import com.igonso.app.data.ReadHistoryEntry
import com.igonso.app.ui.viewmodel.ReaderMode
import com.igonso.app.ui.viewmodel.ReaderPageState
import com.igonso.app.ui.viewmodel.ReaderUiState
import com.igonso.app.ui.viewmodel.platform.AndroidMediaActions
import com.igonso.eh.model.EhHathPolicy
import com.igonso.eh.model.EhImageResampleSize
import com.igonso.eh.model.EhRoutingMode
import com.igonso.eh.model.GalleryDetail
import com.igonso.eh.pipeline.EhPageLoadResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

internal class ReaderDelegate(
    private val engine: IgonsoEngine,
    private val scope: CoroutineScope,
    private val uiPrefsProvider: () -> IgonsoUiPrefs,
    private val isLowQuotaProvider: () -> Boolean,
    private val detailFallbackCoverProvider: (Long) -> String,
    private val detailCachedFavoriteProvider: (Long) -> Int?,
    private val onUpdateDefaultReaderMode: (ReaderMode) -> Unit,
    private val onHistoryUpdated: (List<ReadHistoryEntry>) -> Unit,
    private val onProgressChanged: (gid: Long, page: Int) -> Unit,
    private val onBookmarksUpdated: (List<PageBookmark>) -> Unit,
    private val onSearchByImageBytes: (ByteArray, String) -> Unit,
    private val onRefreshTelemetry: () -> Unit,
) {
    private val jumpEventNonce = AtomicLong(0L)
    private val readerSessionGen = AtomicLong(0L)
    @Volatile
    private var readerSessionOpen: Boolean = false
    private val activeVisibleLoadJobs = ConcurrentHashMap<Int, Job>()
    private val consecutiveDirectSlowLoads = java.util.concurrent.atomic.AtomicInteger(0)
    @Volatile
    private var directOptHintDismissed: Boolean = false

    private val _reader = MutableStateFlow(
        ReaderUiState(mode = ReaderMode.fromName(engine.settings.loadUiPrefs().readerModeName))
    )
    val reader: StateFlow<ReaderUiState> = _reader.asStateFlow()

    fun onPageDimensionsResolved(gid: Long, pageIndex: Int, width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        val ratio = (width.toFloat() / height.toFloat()).coerceIn(0.05f, 3f)
        scope.launch(Dispatchers.Main.immediate) {
            if (!readerSessionOpen) return@launch
            _reader.update { cur ->
                if (cur.gid != gid || cur.resolvedAspectRatios[pageIndex] == ratio) cur
                else cur.copy(resolvedAspectRatios = cur.resolvedAspectRatios + (pageIndex to ratio))
            }
        }
    }

    fun dismissDirectOptimizationHint() {
        directOptHintDismissed = true
        _reader.update { it.copy(showDirectOptimizationHint = false) }
    }

    fun applyDirectOptimizationPreset(
        onPolicyApplied: (EhHathPolicy, EhImageResampleSize) -> Unit = { _, _ -> },
        onResult: (Boolean, String) -> Unit,
    ) {
        if (!engine.cookieJar.authCookie.isLoggedIn) {
            onResult(false, "请先登录 E-Hentai 账号")
            return
        }
        scope.launch {
            runCatching {
                val applied = engine.apiClient.updateAccountHathAndResampleSize(
                    policy = EhHathPolicy.DEFAULT_PORT_ONLY,
                    size = EhImageResampleSize.PX_1280,
                )
                val gid = _reader.value.gid
                if (gid > 0L) engine.readerPipeline.invalidateGalleryMeta(gid)
                applied
            }.onSuccess { applied ->
                directOptHintDismissed = true
                consecutiveDirectSlowLoads.set(0)
                _reader.update { it.copy(showDirectOptimizationHint = false) }
                onPolicyApplied(applied.hathPolicy, applied.resampleSize)
                onResult(true, "已开启官方「仅 443 端口 + 1280px 极速画质」，后续页面立即生效")
            }.onFailure { err ->
                if (err is CancellationException) throw err
                onResult(false, "开启失败：${err.message ?: err::class.java.simpleName}")
            }
        }
    }

    private fun noteDirectLoadOutcome(isSlowOrFailed: Boolean) {
        if (directOptHintDismissed) return
        val cfg = engine.transport.config
        if (cfg.routingMode != EhRoutingMode.DIRECT_DOH || !engine.cookieJar.authCookie.isLoggedIn) return
        if (!isSlowOrFailed) {
            consecutiveDirectSlowLoads.set(0)
            return
        }
        if (consecutiveDirectSlowLoads.incrementAndGet() >= 2) {
            _reader.update { cur ->
                if (cur.gid > 0L && !cur.isOfflineSession && !cur.showDirectOptimizationHint) {
                    cur.copy(showDirectOptimizationHint = true)
                } else cur
            }
        }
    }

    fun onPrefetchedPageReady(gid: Long, pageIndex: Int, media: DecodedReaderMedia) {
        scope.launch(Dispatchers.Main.immediate) {
            if (!readerSessionOpen) return@launch
            val cur = _reader.value
            val gen = readerSessionGen.get()
            // Keep single-page Pager UI state strictly within P-1..P+1 so P+2 never evicts P-1!
            // (P+2 stays warm in engine.pageMediaCache LRU for 0ms bounce-in upon flipping.)
            val maxAttachDelta = if (cur.mode == ReaderMode.WEBTOON || cur.mode.isDoublePage) 2 else 1
            if (cur.gid == gid && kotlin.math.abs(pageIndex - cur.currentPage) <= maxAttachDelta) {
                val existing = cur.pages[pageIndex]
                if ((existing == null || (!existing.hasContent && !existing.isLoading)) &&
                    !activeVisibleLoadJobs.containsKey(pageIndex)
                ) {
                    updateReaderPageState(
                        gid = gid,
                        sessionGen = gen,
                        pageState = ReaderPageState(
                            pageIndex = pageIndex,
                            media = media,
                            placeholderSprite = existing?.placeholderSprite,
                            result = existing?.result,
                            isLoading = false,
                        ),
                    )
                }
            }
        }
    }

    fun syncFavoriteSlot(gid: Long, favcat: Int?) {
        _reader.update { r -> if (r.gid == gid) r.copy(favoriteSlot = favcat) else r }
    }

    fun syncDefaultMode(mode: ReaderMode) {
        val cur = _reader.value
        if (cur.gid <= 0L || engine.settings.loadGalleryReaderMode(cur.gid) == null) {
            _reader.update { it.copy(mode = mode) }
        }
    }

    fun clearLoadedPages() {
        cancelAllVisibleLoadJobs()
        engine.readerPipeline.cancelAllPrefetch()
        _reader.update { it.copy(pages = emptyMap()) }
    }

    fun openReader(detail: GalleryDetail, startPage: Int = 1) {
        readerSessionGen.incrementAndGet()
        readerSessionOpen = true
        cancelAllVisibleLoadJobs()
        engine.readerPipeline.cancelAllPrefetch()
        engine.readerPipeline.seedGalleryDetail(detail)
        val safePage = startPage.coerceIn(1, detail.pages.coerceAtLeast(1))
        val remembered = engine.settings.loadGalleryReaderMode(detail.gid)
        val mode = ReaderMode.fromName(remembered ?: uiPrefsProvider().readerModeName)
        val cover = detail.coverUrl.ifBlank { detailFallbackCoverProvider(detail.gid) }
        _reader.value = ReaderUiState(
            gid = detail.gid,
            token = detail.token,
            title = detail.titleJpn.ifBlank { detail.title },
            coverUrl = cover,
            categoryName = detail.category.name,
            rating = detail.rating,
            language = detail.language,
            totalPages = detail.pages.coerceAtLeast(1),
            currentPage = safePage,
            mode = mode,
            pages = emptyMap(),
            showHud = false,
            favoriteSlot = detail.favoriteSlot,
            isOfflineSession = false,
            allPageTokens = engine.readerPipeline.cachedPageTokens(detail.gid)
                .ifEmpty { detail.pageTokens.sortedBy { it.pageIndex } },
        )
        onReaderPageFocused(safePage)
    }

    fun openOfflineReader(task: DownloadGalleryTask, startPage: Int = 1) {
        val gen = readerSessionGen.incrementAndGet()
        readerSessionOpen = true
        cancelAllVisibleLoadJobs()
        engine.readerPipeline.cancelAllPrefetch()
        val safePage = startPage.coerceIn(1, task.totalPages.coerceAtLeast(1))
        val remembered = engine.settings.loadGalleryReaderMode(task.gid)
        val mode = ReaderMode.fromName(remembered ?: uiPrefsProvider().readerModeName)
        val cachedFavSlot = detailCachedFavoriteProvider(task.gid)
        _reader.value = ReaderUiState(
            gid = task.gid,
            token = task.token,
            title = task.title,
            coverUrl = task.coverUrl,
            categoryName = task.categoryName,
            rating = task.rating,
            language = task.language,
            totalPages = task.totalPages.coerceAtLeast(1),
            currentPage = safePage,
            mode = mode,
            pages = emptyMap(),
            showHud = false,
            favoriteSlot = cachedFavSlot,
            isOfflineSession = true,
        )
        scope.launch {
            val offlineDetail = engine.downloadManager.loadOfflineDetail(task.gid) ?: return@launch
            engine.readerPipeline.seedGalleryDetail(offlineDetail)
            if (readerSessionOpen && readerSessionGen.get() == gen && _reader.value.gid == task.gid) {
                _reader.update { cur ->
                    val mergedTokens = engine.readerPipeline.cachedPageTokens(task.gid)
                        .ifEmpty { offlineDetail.pageTokens.sortedBy { it.pageIndex } }
                    cur.copy(
                        favoriteSlot = cur.favoriteSlot ?: offlineDetail.favoriteSlot,
                        allPageTokens = if (mergedTokens.isNotEmpty()) mergedTokens else cur.allPageTokens,
                    )
                }
            }
        }
        onReaderPageFocused(safePage)
    }

    /** Restores an interrupted Reader session seamlessly after Android process death. */
    suspend fun restoreReaderSession(
        gid: Long,
        token: String,
        savedPage: Int,
        preferOffline: Boolean,
    ): Boolean {
        if (gid <= 0L) return false
        engine.downloadManager.awaitInitialized()
        val targetPage = savedPage.coerceAtLeast(1)
        val offlineTask = engine.downloadManager.taskFor(gid)
        if ((preferOffline || IgonsoDownloadManager.isLocalCbzGid(gid)) &&
            offlineTask != null && offlineTask.downloadedPages > 0
        ) {
            openOfflineReader(offlineTask, targetPage)
            return true
        }
        val offlineDetail = engine.downloadManager.loadOfflineDetail(gid)
        if (offlineDetail != null) {
            openReader(offlineDetail, targetPage)
            return true
        }
        if (token.isBlank() || IgonsoDownloadManager.isLocalCbzGid(gid)) return false
        val detail = runCatching { engine.apiClient.fetchGalleryDetail(gid, token, previewPage = 0) }.getOrNull()
            ?: return false
        openReader(detail, targetPage)
        return true
    }

    fun onReaderExited() {
        readerSessionOpen = false
        readerSessionGen.incrementAndGet()
        cancelAllVisibleLoadJobs()
        engine.readerPipeline.cancelAllPrefetch()
        _reader.update { it.copy(gid = 0L, pages = emptyMap(), showHud = false, jumpToPageEvent = null, allPageTokens = emptyList()) }
    }

    fun refreshReaderPageTokens() {
        val gid = _reader.value.gid
        if (gid <= 0L) return
        val tokens = engine.readerPipeline.cachedPageTokens(gid)
        if (tokens.size > _reader.value.allPageTokens.size) {
            _reader.update { it.copy(allPageTokens = tokens) }
        }
    }

    fun dispose() {
        readerSessionOpen = false
        readerSessionGen.incrementAndGet()
        cancelAllVisibleLoadJobs()
        engine.readerPipeline.cancelAllPrefetch()
    }

    fun consumeJumpToPageEvent(nonce: Long) {
        _reader.update { cur ->
            if (cur.jumpToPageEvent?.second == nonce) cur.copy(jumpToPageEvent = null) else cur
        }
    }

    /** Switches mode for the active gallery (remembered per-gallery!) and updates default preference. */
    fun setReaderMode(mode: ReaderMode) {
        val gid = _reader.value.gid
        if (gid > 0L) {
            engine.settings.saveGalleryReaderMode(gid, mode.name)
        }
        onUpdateDefaultReaderMode(mode)
        _reader.update { it.copy(mode = mode) }
    }

    fun toggleReaderMode() {
        val next = when (_reader.value.mode) {
            ReaderMode.PAGER_LTR -> ReaderMode.PAGER_RTL
            ReaderMode.PAGER_RTL -> ReaderMode.DOUBLE_LTR
            ReaderMode.DOUBLE_LTR -> ReaderMode.DOUBLE_RTL
            ReaderMode.DOUBLE_RTL -> ReaderMode.WEBTOON
            ReaderMode.WEBTOON -> ReaderMode.PAGER_LTR
        }
        setReaderMode(next)
    }

    fun setReaderHudVisible(visible: Boolean) {
        if (_reader.value.showHud != visible) {
            _reader.update { it.copy(showHud = visible) }
        }
    }

    fun toggleReaderHud() {
        _reader.update { it.copy(showHud = !it.showHud) }
    }

    fun jumpToReaderPage(pageIndex: Int) {
        val state = _reader.value
        val clamped = pageIndex.coerceIn(1, state.totalPages.coerceAtLeast(1))
        _reader.update { it.copy(jumpToPageEvent = clamped to jumpEventNonce.incrementAndGet()) }
        onReaderPageFocused(clamped)
    }

    fun onReaderPageFocused(pageIndex: Int) {
        val state = _reader.value
        val clamped = pageIndex.coerceIn(1, state.totalPages.coerceAtLeast(1))
        cancelStaleVisibleLoadJobs(clamped)
        _reader.update { it.copy(currentPage = clamped) }
        if (state.gid > 0L) {
            val updatedHistory = engine.settings.recordReadHistory(
                ReadHistoryEntry(
                    gid = state.gid,
                    token = state.token,
                    title = state.title,
                    coverUrl = state.coverUrl,
                    categoryName = state.categoryName,
                    pages = state.totalPages,
                    rating = state.rating,
                    language = state.language,
                    lastPage = clamped,
                )
            )
            onHistoryUpdated(updatedHistory)
            onProgressChanged(state.gid, clamped)
        }
        val isFullyOffline = engine.downloadManager.taskFor(state.gid)?.status == DownloadStatus.COMPLETED
        if (!isFullyOffline && !IgonsoDownloadManager.isLocalCbzGid(state.gid)) {
            engine.readerPipeline.onPageFocused(
                gid = state.gid,
                galleryToken = state.token,
                currentPage = clamped,
                totalPages = state.totalPages,
                lowQuotaMode = isLowQuotaProvider(),
                prefetchCountOverride = uiPrefsProvider().readerPrefetchCount,
            )
        }
        ensureReaderPageLoaded(clamped, forceNlReload = false)
        hydrateNeighborFromLocalCache(state.gid, clamped + 1, state.totalPages)
        hydrateNeighborFromLocalCache(state.gid, clamped - 1, state.totalPages)
    }

    private fun hydrateNeighborFromLocalCache(gid: Long, pageIndex: Int, totalPages: Int) {
        if (!readerSessionOpen || gid <= 0L || pageIndex !in 1..totalPages) return
        val sessionGen = readerSessionGen.get()
        val existing = _reader.value.pages[pageIndex]
        if (existing != null && existing.hasContent) return

        val ramHit = engine.getCachedPageMedia(gid, pageIndex)
        if (ramHit != null) {
            updateReaderPageState(
                gid = gid,
                sessionGen = sessionGen,
                pageState = ReaderPageState(
                    pageIndex = pageIndex,
                    media = ramHit,
                    placeholderSprite = existing?.placeholderSprite ?: engine.getSpritePlaceholderBitmap(gid, pageIndex),
                    result = existing?.result,
                    isLoading = false,
                ),
            )
            return
        }

        val offlineFile = engine.downloadManager.getDownloadedPageFile(gid, pageIndex)
            ?: engine.readerPipeline.getCachedPageFile(gid, pageIndex)
        if (offlineFile != null) {
            scope.launch {
                val media = engine.decodeReaderMedia(gid, pageIndex, offlineFile) ?: return@launch
                val cur = _reader.value
                if (readerSessionOpen && readerSessionGen.get() == sessionGen &&
                    cur.gid == gid && kotlin.math.abs(pageIndex - cur.currentPage) <= 2
                ) {
                    updateReaderPageState(
                        gid = gid,
                        sessionGen = sessionGen,
                        pageState = ReaderPageState(
                            pageIndex = pageIndex,
                            media = media,
                            placeholderSprite = existing?.placeholderSprite ?: engine.getSpritePlaceholderBitmap(gid, pageIndex),
                            isLoading = false,
                        ),
                    )
                }
            }
        } else {
            val sprite = engine.getSpritePlaceholderBitmap(gid, pageIndex)
            if (sprite != null && existing == null) {
                updateReaderPageState(
                    gid = gid,
                    sessionGen = sessionGen,
                    pageState = ReaderPageState(
                        pageIndex = pageIndex,
                        placeholderSprite = sprite,
                        isLoading = false,
                    ),
                )
            }
        }
    }

    fun ensureReaderPageLoaded(pageIndex: Int, forceNlReload: Boolean = false) {
        if (!readerSessionOpen) return
        val sessionGen = readerSessionGen.get()
        val state = _reader.value
        val gid = state.gid
        val token = state.token
        if (gid <= 0L || pageIndex !in 1..state.totalPages) return

        val existing = state.pages[pageIndex]
        if (!forceNlReload && existing != null && (existing.hasContent || existing.isLoading)) {
            return
        }
        val spriteThumb = existing?.placeholderSprite ?: engine.getSpritePlaceholderBitmap(gid, pageIndex)
        if (forceNlReload) {
            engine.invalidatePageBitmap(gid, pageIndex)
        }
        val ramHit = if (!forceNlReload) engine.getCachedPageMedia(gid, pageIndex) else null
        if (ramHit != null) {
            updateReaderPageState(
                gid = gid,
                sessionGen = sessionGen,
                pageState = ReaderPageState(
                    pageIndex = pageIndex,
                    media = ramHit,
                    placeholderSprite = spriteThumb,
                    result = existing?.result,
                    isLoading = false,
                    isOriginQuality = existing?.isOriginQuality == true,
                ),
            )
            return
        }

        val offlineFile = if (!forceNlReload) engine.downloadManager.getDownloadedPageFile(gid, pageIndex) else null
        if (offlineFile != null) {
            updateReaderPageState(
                gid = gid,
                sessionGen = sessionGen,
                pageState = ReaderPageState(
                    pageIndex = pageIndex,
                    placeholderSprite = spriteThumb,
                    isLoading = true,
                    statusText = "从离线书架读取第 $pageIndex 页...",
                ),
            )
            lateinit var offlineJob: Job
            offlineJob = scope.launch {
                try {
                    val media = engine.decodeReaderMedia(gid, pageIndex, offlineFile)
                        ?: throw IllegalStateException("离线图片解码失败，已标记待修复")
                    val offlineResult = EhPageLoadResult(
                        gid = gid,
                        pageIndex = pageIndex,
                        file = offlineFile,
                        bytes = offlineFile.length(),
                        totalMs = 0L,
                        metaMs = 0L,
                        ttfbMs = 0L,
                        bodyMs = 0L,
                        hathNode = "offline-download",
                        nlSwitchCount = 0,
                        resolvedViaShowpage = false,
                        fromDiskCache = true,
                        width = media.sourceWidth,
                        height = media.sourceHeight,
                    )
                    updateReaderPageState(
                        gid = gid,
                        sessionGen = sessionGen,
                        pageState = ReaderPageState(
                            pageIndex = pageIndex,
                            media = media,
                            placeholderSprite = spriteThumb,
                            result = offlineResult,
                            isLoading = false,
                        ),
                    )
                } catch (ce: CancellationException) {
                    if (activeVisibleLoadJobs[pageIndex] === offlineJob) {
                        updateReaderPageState(gid, sessionGen, ReaderPageState(pageIndex = pageIndex, placeholderSprite = spriteThumb, isLoading = false))
                    }
                    throw ce
                } catch (err: Throwable) {
                    updateReaderPageState(
                        gid = gid,
                        sessionGen = sessionGen,
                        pageState = ReaderPageState(
                            pageIndex = pageIndex,
                            placeholderSprite = spriteThumb,
                            isLoading = false,
                            error = err.message ?: err::class.java.simpleName,
                        ),
                    )
                } finally {
                    activeVisibleLoadJobs.remove(pageIndex, offlineJob)
                }
            }
            activeVisibleLoadJobs[pageIndex] = offlineJob
            return
        }

        updateReaderPageState(
            gid = gid,
            sessionGen = sessionGen,
            pageState = ReaderPageState(
                pageIndex = pageIndex,
                placeholderSprite = spriteThumb,
                isLoading = true,
                statusText = "准备加载第 $pageIndex 页...",
            ),
        )
        if (forceNlReload) {
            activeVisibleLoadJobs.remove(pageIndex)?.cancel()
        }
        lateinit var loadJob: Job
        loadJob = scope.launch {
            val lastProgressUiMs = AtomicLong(0L)
            try {
                var loadResult = engine.readerPipeline.loadVisiblePage(
                    gid = gid,
                    galleryToken = token,
                    pageIndex = pageIndex,
                    forceReloadWithNl = forceNlReload,
                    onStatus = { status ->
                        scope.launch(Dispatchers.Main.immediate) {
                            if (!readerSessionOpen || readerSessionGen.get() != sessionGen) return@launch
                            val cur = _reader.value.pages[pageIndex]
                            if (cur != null && cur.isLoading && !cur.hasContent) {
                                updateReaderPageState(gid, sessionGen, cur.copy(statusText = status))
                            }
                        }
                    },
                    onProgress = { bytesRead, contentLength, elapsedMs ->
                        val nowMs = System.currentTimeMillis()
                        val prevMs = lastProgressUiMs.get()
                        if (nowMs - prevMs >= 160L && lastProgressUiMs.compareAndSet(prevMs, nowMs)) {
                            val speedKb = if (elapsedMs > 0L) (bytesRead * 1_000L / elapsedMs) / 1024L else 0L
                            scope.launch(Dispatchers.Main.immediate) {
                                if (!readerSessionOpen || readerSessionGen.get() != sessionGen) return@launch
                                val cur = _reader.value.pages[pageIndex]
                                if (cur != null && cur.isLoading && !cur.hasContent) {
                                    updateReaderPageState(
                                        gid,
                                        sessionGen,
                                        cur.copy(
                                            downloadBytesRead = bytesRead,
                                            downloadContentLength = contentLength,
                                            downloadSpeedKbPerSec = speedKb,
                                        ),
                                    )
                                }
                            }
                        }
                    },
                )
                var media = engine.decodeReaderMedia(gid, pageIndex, loadResult.file)
                if (media == null) {
                    engine.readerPipeline.deleteCachedPageFile(gid, pageIndex)
                    loadResult = engine.readerPipeline.loadVisiblePage(
                        gid = gid,
                        galleryToken = token,
                        pageIndex = pageIndex,
                        forceReloadWithNl = true,
                    )
                    media = engine.decodeReaderMedia(gid, pageIndex, loadResult.file)
                        ?: throw IllegalStateException("图片解码失败")
                }
                updateReaderPageState(
                    gid = gid,
                    sessionGen = sessionGen,
                    pageState = ReaderPageState(
                        pageIndex = pageIndex,
                        media = media,
                        placeholderSprite = spriteThumb,
                        result = loadResult,
                        isLoading = false,
                        isOriginQuality = loadResult.hathNode.startsWith("e-hentai-origin"),
                    ),
                )
                noteDirectLoadOutcome(
                    isSlowOrFailed = !loadResult.fromDiskCache && (loadResult.totalMs >= 5_500L || loadResult.nlSwitchCount >= 2),
                )
                onRefreshTelemetry()
            } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
                updateReaderPageState(
                    gid = gid,
                    sessionGen = sessionGen,
                    pageState = ReaderPageState(
                        pageIndex = pageIndex,
                        placeholderSprite = spriteThumb,
                        isLoading = false,
                        error = "第 $pageIndex 页加载超时，点击下方按钮换线重试",
                    ),
                )
                noteDirectLoadOutcome(isSlowOrFailed = true)
                onRefreshTelemetry()
            } catch (ce: CancellationException) {
                if (activeVisibleLoadJobs[pageIndex] === loadJob) {
                    updateReaderPageState(gid, sessionGen, ReaderPageState(pageIndex = pageIndex, placeholderSprite = spriteThumb, isLoading = false))
                }
                throw ce
            } catch (err: Throwable) {
                updateReaderPageState(
                    gid = gid,
                    sessionGen = sessionGen,
                    pageState = ReaderPageState(
                        pageIndex = pageIndex,
                        placeholderSprite = spriteThumb,
                        isLoading = false,
                        error = err.message ?: err::class.java.simpleName,
                    ),
                )
                noteDirectLoadOutcome(isSlowOrFailed = true)
                onRefreshTelemetry()
            } finally {
                activeVisibleLoadJobs.remove(pageIndex, loadJob)
            }
        }
        activeVisibleLoadJobs[pageIndex] = loadJob
    }

    /** Explicit user action to load full-resolution original image (`/fullimg/`) for a page. */
    fun loadOriginReaderPage(
        pageIndex: Int,
        onResult: (Boolean, String) -> Unit = { _, _ -> },
    ) {
        if (!readerSessionOpen) return
        val sessionGen = readerSessionGen.get()
        val state = _reader.value
        val gid = state.gid
        val token = state.token
        if (gid <= 0L || pageIndex !in 1..state.totalPages) return
        if (IgonsoDownloadManager.isLocalCbzGid(gid)) {
            onResult(false, "本地 CBZ 已是本地原始画质")
            return
        }
        val prev = state.pages[pageIndex]
        val spriteThumb = prev?.placeholderSprite ?: engine.getSpritePlaceholderBitmap(gid, pageIndex)
        activeVisibleLoadJobs.remove(pageIndex)?.cancel()
        updateReaderPageState(
            gid = gid,
            sessionGen = sessionGen,
            pageState = (prev ?: ReaderPageState(pageIndex = pageIndex, placeholderSprite = spriteThumb)).copy(
                isLoading = true,
                statusText = "正在拉取第 $pageIndex 页官方原图...",
                error = "",
            ),
        )
        lateinit var originJob: Job
        originJob = scope.launch {
            try {
                val res = engine.readerPipeline.loadOriginPage(
                    gid = gid,
                    galleryToken = token,
                    pageIndex = pageIndex,
                    onStatus = { status ->
                        scope.launch(Dispatchers.Main.immediate) {
                            if (!readerSessionOpen || readerSessionGen.get() != sessionGen) return@launch
                            val cur = _reader.value.pages[pageIndex]
                            if (cur != null && cur.isLoading) {
                                updateReaderPageState(gid, sessionGen, cur.copy(statusText = status))
                            }
                        }
                    },
                )
                engine.invalidatePageBitmap(gid, pageIndex)
                val media = engine.decodeReaderMedia(gid, pageIndex, res.file)
                    ?: throw IllegalStateException("原图解码失败")
                updateReaderPageState(
                    gid = gid,
                    sessionGen = sessionGen,
                    pageState = ReaderPageState(
                        pageIndex = pageIndex,
                        media = media,
                        placeholderSprite = spriteThumb,
                        result = res,
                        isLoading = false,
                        isOriginQuality = true,
                    ),
                )
                onRefreshTelemetry()
                val sizeMb = res.bytes / (1024f * 1024f)
                onResult(true, "已加载官方原图 (${"%.2f".format(sizeMb)} MB · ${media.sourceWidth}×${media.sourceHeight})")
            } catch (ce: CancellationException) {
                if (activeVisibleLoadJobs[pageIndex] === originJob) {
                    updateReaderPageState(
                        gid = gid,
                        sessionGen = sessionGen,
                        pageState = prev?.copy(isLoading = false, statusText = "")
                            ?: ReaderPageState(pageIndex = pageIndex, placeholderSprite = spriteThumb, isLoading = false),
                    )
                }
                throw ce
            } catch (err: Throwable) {
                val msg = err.message ?: err::class.java.simpleName
                // Preserve previous readable bitmap if user already had a resampled page open!
                if (prev != null && prev.hasContent) {
                    updateReaderPageState(
                        gid = gid,
                        sessionGen = sessionGen,
                        pageState = prev.copy(isLoading = false, statusText = "", error = ""),
                    )
                } else {
                    updateReaderPageState(
                        gid = gid,
                        sessionGen = sessionGen,
                        pageState = ReaderPageState(
                            pageIndex = pageIndex,
                            placeholderSprite = spriteThumb,
                            isLoading = false,
                            error = msg,
                        ),
                    )
                }
                onResult(false, msg)
            } finally {
                activeVisibleLoadJobs.remove(pageIndex, originJob)
            }
        }
        activeVisibleLoadJobs[pageIndex] = originJob
    }

    fun toggleReaderPageBookmark(pageIndex: Int): Boolean {
        val st = _reader.value
        if (st.gid <= 0L) return false
        val bm = PageBookmark(
            gid = st.gid,
            token = st.token,
            title = st.title,
            coverUrl = st.coverUrl,
            pageIndex = pageIndex.coerceIn(1, st.totalPages.coerceAtLeast(1)),
            totalPages = st.totalPages.coerceAtLeast(1),
        )
        val (added, list) = engine.settings.togglePageBookmark(bm)
        onBookmarksUpdated(list)
        return added
    }

    fun searchByReaderPage(
        pageIndex: Int,
        onSearchStarted: () -> Unit,
        onError: (String) -> Unit,
    ) {
        prepareReaderPageReverseSearch(
            pageIndex = pageIndex,
            onReady = { bytes, name ->
                onSearchByImageBytes(bytes, name)
                onSearchStarted()
            },
            onError = onError,
        )
    }

    fun prepareReaderPageReverseSearch(
        pageIndex: Int,
        onReady: (ByteArray, String) -> Unit,
        onError: (String) -> Unit,
    ) {
        val st = _reader.value
        val file = st.pages[pageIndex]?.media?.file
            ?: engine.downloadManager.getDownloadedPageFile(st.gid, pageIndex)
            ?: engine.readerPipeline.getCachedPageFile(st.gid, pageIndex)
        if (file == null || !file.exists()) {
            onError("该页尚未加载完成，请稍后再试")
            return
        }
        scope.launch {
            val prepared = withContext(Dispatchers.IO) {
                runCatching { AndroidMediaActions.prepareReverseSearchBytes(file, pageIndex) }
            }
            prepared.onSuccess { (bytes, name) ->
                onReady(bytes, name)
            }.onFailure { err ->
                onError("准备以图搜本失败：${err.message ?: err::class.java.simpleName}")
            }
        }
    }

    fun saveCurrentPageToGallery(context: Context, onResult: (Boolean, String) -> Unit) {
        val state = _reader.value
        val file = state.currentPageState.media?.file
            ?: engine.downloadManager.getDownloadedPageFile(state.gid, state.currentPage)
            ?: engine.readerPipeline.getCachedPageFile(state.gid, state.currentPage)
        if (file == null || !file.exists()) {
            onResult(false, "当前页尚未加载完成")
            return
        }
        val appContext = context.applicationContext
        val gid = state.gid
        val page = state.currentPage
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching { AndroidMediaActions.savePageFileToGallery(appContext, gid, page, file) }
            }
            res.onSuccess { name -> onResult(true, "已保存到相册 Pictures/Igonso/$name") }
                .onFailure { err -> onResult(false, "保存失败：${err.message ?: err::class.java.simpleName}") }
        }
    }

    fun shareCurrentPage(
        context: Context,
        onBeforeStartActivity: () -> Unit = {},
        onResult: (Boolean, String) -> Unit,
    ) {
        val state = _reader.value
        val file = state.currentPageState.media?.file
            ?: engine.downloadManager.getDownloadedPageFile(state.gid, state.currentPage)
            ?: engine.readerPipeline.getCachedPageFile(state.gid, state.currentPage)
        if (file == null || !file.exists()) {
            onResult(false, "当前页尚未加载完成")
            return
        }
        val gid = state.gid
        val page = state.currentPage
        scope.launch {
            val prepared = withContext(Dispatchers.IO) {
                runCatching { AndroidMediaActions.prepareShareUriAndMime(context, gid, page, file) }
            }
            prepared.onSuccess { (uri, mime) ->
                runCatching {
                    onBeforeStartActivity()
                    AndroidMediaActions.launchShareSheet(context, page, uri, mime)
                    onResult(true, "")
                }.onFailure { err ->
                    onResult(false, "无法打开分享面板：${err.message}")
                }
            }.onFailure { err ->
                onResult(false, "准备分享失败：${err.message ?: err::class.java.simpleName}")
            }
        }
    }

    fun goToReaderPage(pageIndex: Int, forceNlReload: Boolean = false) {
        val state = _reader.value
        val clamped = pageIndex.coerceIn(1, state.totalPages.coerceAtLeast(1))
        if (forceNlReload) {
            _reader.update { it.copy(currentPage = clamped) }
            ensureReaderPageLoaded(clamped, forceNlReload = true)
        } else {
            jumpToReaderPage(clamped)
        }
    }

    private fun cancelStaleVisibleLoadJobs(focusedPage: Int) {
        val maxDistance = if (_reader.value.mode == ReaderMode.WEBTOON) 2 else 1
        activeVisibleLoadJobs.entries.toList().forEach { (p, job) ->
            if (kotlin.math.abs(p - focusedPage) > maxDistance) {
                if (activeVisibleLoadJobs.remove(p, job)) {
                    job.cancel()
                }
            }
        }
    }

    private fun cancelAllVisibleLoadJobs() {
        activeVisibleLoadJobs.values.forEach { it.cancel() }
        activeVisibleLoadJobs.clear()
    }

    private fun updateReaderPageState(gid: Long, sessionGen: Long, pageState: ReaderPageState) {
        if (!readerSessionOpen || readerSessionGen.get() != sessionGen) return
        _reader.update { cur ->
            if (cur.gid != gid) return@update cur
            val nextMap = cur.pages.toMutableMap()
            nextMap[pageState.pageIndex] = pageState
            // Bound strong UI bitmap references generously enough that Pager never evicts P-1/P+1
            // and Webtoon never evicts on-screen short pages (pageMediaCache LRU bounds actual RAM).
            val maxHeld = when {
                cur.mode == ReaderMode.WEBTOON -> 8
                cur.mode.isDoublePage -> 5
                else -> 4
            }
            while (nextMap.size > maxHeld) {
                val farthest = nextMap.keys
                    .filter { p ->
                        p != pageState.pageIndex &&
                            p != cur.currentPage &&
                            (cur.mode == ReaderMode.WEBTOON || kotlin.math.abs(p - cur.currentPage) > 1)
                    }
                    .maxByOrNull { kotlin.math.abs(it - cur.currentPage) }
                    ?: break
                nextMap.remove(farthest)
            }
            cur.copy(pages = nextMap)
        }
    }
}
