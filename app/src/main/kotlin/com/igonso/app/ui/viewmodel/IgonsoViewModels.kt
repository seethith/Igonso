package com.igonso.app.ui.viewmodel

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.CookieManager
import androidx.core.content.FileProvider
import com.igonso.app.BuildConfig
import com.igonso.app.IgonsoApplication
import com.igonso.app.data.CustomHostsParser
import com.igonso.app.data.DecodedReaderMedia
import com.igonso.app.data.DownloadGalleryTask
import com.igonso.app.data.DownloadStatus
import com.igonso.app.data.IgonsoEngine
import com.igonso.app.data.IgonsoUiPrefs
import com.igonso.app.data.PageBookmark
import com.igonso.app.data.ReadHistoryEntry
import com.igonso.app.data.StorageUsageStats
import com.igonso.app.ui.theme.IgonsoPalette
import com.igonso.eh.model.ControlPlaneProbeResult
import com.igonso.eh.model.EhAuthCookie
import com.igonso.eh.model.EhCategory
import com.igonso.eh.model.EhHathPolicy
import com.igonso.eh.model.EhNetworkConfig
import com.igonso.eh.model.EhProxyConfig
import com.igonso.eh.model.EhProxyType
import com.igonso.eh.model.EhRoutingMode
import com.igonso.eh.model.EhSite
import com.igonso.eh.model.FavoriteFolder
import com.igonso.eh.model.GalleryDetail
import com.igonso.eh.model.GallerySummary
import com.igonso.eh.model.GalleryTorrent
import com.igonso.eh.model.HathNodeStats
import com.igonso.eh.model.ImageLimits
import com.igonso.eh.model.PageTokenEntry
import com.igonso.eh.model.SearchQuery
import com.igonso.eh.model.SearchTab
import com.igonso.eh.model.ToplistPeriod
import com.igonso.eh.network.EhBatchCoverAudit
import com.igonso.eh.network.EhBuiltinHosts
import com.igonso.eh.network.EhDiagnosticReportFormatter
import com.igonso.eh.network.EhDirectMatrixProber
import com.igonso.eh.network.EhDohProbeEntry
import com.igonso.eh.network.EhDohProber
import com.igonso.eh.network.EhGalleryBenchSlice
import com.igonso.eh.network.EhIpProbeEntry
import com.igonso.eh.network.EhNewVsPopularAudit
import com.igonso.eh.network.EhNlHopRecord
import com.igonso.eh.network.EhNlProtocolAudit
import com.igonso.eh.network.EhPtokenAudit
import com.igonso.eh.network.EhSimulatedReadingAudit
import com.igonso.eh.network.EhSpriteAudit
import com.igonso.eh.network.EhSpriteCdnAudit
import com.igonso.eh.network.EhSpriteCdnSample
import com.igonso.eh.network.EhTraceEvent
import com.igonso.eh.pipeline.EhBenchmarkReport
import com.igonso.eh.pipeline.EhPageLoadResult
import com.igonso.eh.pipeline.EhPipelineMetrics
import com.igonso.eh.tags.EhCommentFilter
import com.igonso.eh.tags.EhTagSuggestion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

data class CbzExportProgress(
    val gid: Long,
    val title: String,
    val done: Int,
    val total: Int,
)

data class BrowseUiState(
    val tab: SearchTab = SearchTab.POPULAR,
    val toplistPeriod: ToplistPeriod = ToplistPeriod.YESTERDAY,
    val toplistPage: Int = 0,
    val toplistHasMore: Boolean = true,
    val keyword: String = "",
    val suggestions: List<EhTagSuggestion> = emptyList(),
    val selectedCategories: Set<EhCategory> = emptySet(),
    val minRating: Int = 0,
    val minPages: Int = 0,
    val maxPages: Int = 0,
    val showExpunged: Boolean = false,
    val items: List<GallerySummary> = emptyList(),
    val nextCursor: String? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isEmptyResult: Boolean = false,
    val isImageLookupResult: Boolean = false,
    val error: String = "",
    val loadMoreError: String = "",
    val lastErrorTrace: EhTraceEvent? = null,
    val site: EhSite = EhSite.E_HENTAI,
)

data class FavoritesUiState(
    val folders: List<FavoriteFolder> = (0..9).map { FavoriteFolder(it, "收藏夹 ${it + 1}", 0) },
    val selectedSlot: Int? = null,
    val keyword: String = "",
    val items: List<GallerySummary> = emptyList(),
    val nextCursor: String? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: String = "",
    val loadMoreError: String = "",
)

data class DetailUiState(
    val requestedGid: Long = 0L,
    val isLoading: Boolean = false,
    val detail: GalleryDetail? = null,
    val isOfflineSnapshot: Boolean = false,
    val allPageTokens: List<PageTokenEntry> = emptyList(),
    val loadedPreviewPages: Int = 0,
    val totalPreviewPages: Int = 1,
    val reachedPreviewEnd: Boolean = false,
    val firstSpriteSheetReady: Boolean = false,
    val isLoadingMorePreviews: Boolean = false,
    val previewLoadError: String = "",
    val fallbackCoverUrl: String = "",
    val spriteRetryCount: Int = 0,
    val savedProgressPage: Int = 1,
    val torrents: List<GalleryTorrent> = emptyList(),
    val isLoadingTorrents: Boolean = false,
    val torrentsError: String = "",
    val isUpdatingFavorite: Boolean = false,
    val favoriteNote: String = "",
    val isSubmittingRating: Boolean = false,
    val isSubmittingComment: Boolean = false,
    val actionBanner: String = "",
    val error: String = "",
) {
    val hasMorePreviews: Boolean
        get() {
            if (reachedPreviewEnd) return false
            val d = detail ?: return false
            if (loadedPreviewPages < totalPreviewPages) return true
            return d.pages > 0 && allPageTokens.size < d.pages
        }
}

enum class ReaderMode(val label: String) {
    PAGER_LTR("页漫"),
    PAGER_RTL("日漫"),
    DOUBLE_LTR("双页"),
    DOUBLE_RTL("双页日漫"),
    WEBTOON("条漫");

    val isDoublePage: Boolean get() = this == DOUBLE_LTR || this == DOUBLE_RTL
    val isRtl: Boolean get() = this == PAGER_RTL || this == DOUBLE_RTL

    companion object {
        fun fromName(name: String): ReaderMode = entries.firstOrNull { it.name == name } ?: WEBTOON
    }
}

data class ReaderPageState(
    val pageIndex: Int,
    val media: DecodedReaderMedia? = null,
    val placeholderSprite: Bitmap? = null,
    val result: EhPageLoadResult? = null,
    val isLoading: Boolean = false,
    val statusText: String = "",
    val error: String = "",
) {
    val bitmap: Bitmap? get() = media?.bitmap?.takeIf { !it.isRecycled }
    val hasContent: Boolean get() = media != null && (bitmap != null || media.animatedDrawable != null)
}

data class ReaderUiState(
    val gid: Long = 0L,
    val token: String = "",
    val title: String = "",
    val coverUrl: String = "",
    val categoryName: String = EhCategory.MISC.name,
    val rating: Float = 0f,
    val language: String = "",
    val totalPages: Int = 1,
    val currentPage: Int = 1,
    val mode: ReaderMode = ReaderMode.WEBTOON,
    val pages: Map<Int, ReaderPageState> = emptyMap(),
    val showHud: Boolean = false,
    val favoriteSlot: Int? = null,
    val jumpToPageEvent: Pair<Int, Long>? = null,
) {
    val currentPageState: ReaderPageState
        get() = pages[currentPage] ?: ReaderPageState(currentPage)
}

data class NetworkLabUiState(
    val config: EhNetworkConfig = EhNetworkConfig(),
    val customHostsText: String = "",
    val cookieInput: String = "",
    val authCookie: EhAuthCookie = EhAuthCookie(),
    val isLoggingIn: Boolean = false,
    val loginMessage: String = "",
    val loginError: Boolean = false,
    val accountHathPolicy: EhHathPolicy? = null,
    val isUpdatingHathPolicy: Boolean = false,
    val hathPolicyMessage: String = "",
    val palette: IgonsoPalette = IgonsoPalette.LINEAR,
    val isProbing: Boolean = false,
    val probeResult: ControlPlaneProbeResult? = null,
    val ehProbeResult: ControlPlaneProbeResult? = null,
    val exProbeResult: ControlPlaneProbeResult? = null,
    val isScanningMatrix: Boolean = false,
    val matrixResults: List<EhIpProbeEntry> = emptyList(),
    val isTestingCover: Boolean = false,
    val coverAudit: EhBatchCoverAudit? = null,
    val isTestingSprite: Boolean = false,
    val spriteAudit: EhSpriteAudit? = null,
    val isTestingPtoken: Boolean = false,
    val ptokenAudit: EhPtokenAudit? = null,
    val isTestingDoh: Boolean = false,
    val dohProbes: List<EhDohProbeEntry> = emptyList(),
    val isTestingNl: Boolean = false,
    val nlAudit: EhNlProtocolAudit? = null,
    val isTestingNewVsPopular: Boolean = false,
    val newVsPopularAudit: EhNewVsPopularAudit? = null,
    val isTestingSpriteCdn: Boolean = false,
    val spriteCdnAudit: EhSpriteCdnAudit? = null,
    val isTestingSimReading: Boolean = false,
    val simReadingAudit: EhSimulatedReadingAudit? = null,
    val isRunningAdvancedSuite: Boolean = false,
    val isRunningFullSuite: Boolean = false,
    val isFetchingLimits: Boolean = false,
    val imageLimits: ImageLimits? = null,
    val limitsError: String = "",
    val isBenchmarking: Boolean = false,
    val benchmarkReport: EhBenchmarkReport? = null,
    val benchmarkError: String = "",
    val hathNodes: List<HathNodeStats> = emptyList(),
    val pipelineMetrics: EhPipelineMetrics? = null,
    val statusBanner: String = "",
)

class IgonsoController(val engine: IgonsoEngine) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tagSuggestJob: Job? = null
    private var browseJob: Job? = null
    private var browseLoadMoreJob: Job? = null
    private var favoritesJob: Job? = null
    private var favoritesLoadMoreJob: Job? = null
    private var detailJob: Job? = null
    private var detailMoreJob: Job? = null
    private var torrentsJob: Job? = null
    private val browseGeneration = AtomicLong(0L)
    private val jumpEventNonce = AtomicLong(0L)
    private val readerSessionGen = AtomicLong(0L)
    @Volatile
    private var readerSessionOpen: Boolean = false

    // Bounded 6-entry LRU cache of DetailUiState so Detail A -> B -> Back restores A in 0ms!
    private val detailStateCache = object : LinkedHashMap<Long, DetailUiState>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, DetailUiState>?): Boolean = size > 6
    }

    // Tracks active VISIBLE reader page loads so rapid flicking cancels stale off-viewport loads immediately
    private val activeVisibleLoadJobs = ConcurrentHashMap<Int, Job>()

    val traceEvents: StateFlow<List<EhTraceEvent>> = engine.transport.diagnostics.events

    private val _uiPrefs = MutableStateFlow(engine.settings.loadUiPrefs())
    val uiPrefs: StateFlow<IgonsoUiPrefs> = _uiPrefs.asStateFlow()

    val downloadTasks = engine.downloadManager.tasks

    private val _cbzExportProgress = MutableStateFlow<CbzExportProgress?>(null)
    val cbzExportProgress: StateFlow<CbzExportProgress?> = _cbzExportProgress.asStateFlow()

    private val _tagDbCount = MutableStateFlow(engine.tagTranslator.size())
    val tagDbCount: StateFlow<Int> = _tagDbCount.asStateFlow()

    private val _tagDbSyncing = MutableStateFlow(false)
    val tagDbSyncing: StateFlow<Boolean> = _tagDbSyncing.asStateFlow()

    private val _tagDbMessage = MutableStateFlow("")
    val tagDbMessage: StateFlow<String> = _tagDbMessage.asStateFlow()

    private val _readHistory = MutableStateFlow(engine.settings.loadReadHistory())
    val readHistory: StateFlow<List<ReadHistoryEntry>> = _readHistory.asStateFlow()

    private val _pageBookmarks = MutableStateFlow(engine.settings.loadPageBookmarks())
    val pageBookmarks: StateFlow<List<PageBookmark>> = _pageBookmarks.asStateFlow()

    private val _storageUsage = MutableStateFlow<StorageUsageStats?>(null)
    val storageUsage: StateFlow<StorageUsageStats?> = _storageUsage.asStateFlow()

    private val _isImportingCbz = MutableStateFlow(false)
    val isImportingCbz: StateFlow<Boolean> = _isImportingCbz.asStateFlow()

    private val _searchHistory = MutableStateFlow(engine.settings.loadSearchHistory())
    val searchHistory: StateFlow<List<String>> = _searchHistory.asStateFlow()

    private val _favorites = MutableStateFlow(FavoritesUiState())
    val favorites: StateFlow<FavoritesUiState> = _favorites.asStateFlow()

    private val _browse = MutableStateFlow(BrowseUiState(site = engine.transport.config.site))
    val browse: StateFlow<BrowseUiState> = _browse.asStateFlow()

    private val _detail = MutableStateFlow(DetailUiState())
    val detail: StateFlow<DetailUiState> = _detail.asStateFlow()

    private val _reader = MutableStateFlow(
        ReaderUiState(mode = ReaderMode.fromName(engine.settings.loadUiPrefs().readerModeName))
    )
    val reader: StateFlow<ReaderUiState> = _reader.asStateFlow()

    private val _lab = MutableStateFlow(
        NetworkLabUiState(
            config = engine.transport.config,
            customHostsText = CustomHostsParser.format(engine.transport.config.customHostIps),
            cookieInput = engine.cookieJar.authCookie.toCookieHeader(),
            authCookie = engine.cookieJar.authCookie,
            palette = IgonsoPalette.fromId(engine.settings.loadPaletteId()),
            hathNodes = engine.transport.hathHealth.snapshot(),
            pipelineMetrics = engine.readerPipeline.metricsSnapshot(),
        )
    )
    val lab: StateFlow<NetworkLabUiState> = _lab.asStateFlow()

    init {
        // 0ms Cold-Start Snapshot hydration: render last cached Popular/Front gallery grid instantly, then refresh silently!
        scope.launch {
            val initState = _browse.value
            val cached = withContext(Dispatchers.IO) {
                engine.settings.loadBrowseSnapshot(initState.site, initState.tab)
            }
            if (cached.isNotEmpty() && _browse.value.items.isEmpty() && !_browse.value.isImageLookupResult) {
                _browse.update { it.copy(items = cached) }
            }
        }
        // Keep UI auth state synced when server Set-Cookie refreshes igneous / sk
        engine.onAuthCookieSynced = { updated ->
            scope.launch(Dispatchers.Main.immediate) {
                _lab.update { it.copy(authCookie = updated, cookieInput = updated.toCookieHeader()) }
            }
        }
        // Silently feed decoded background PREFETCH neighbor pages into Reader UI without promoting them to VISIBLE!
        engine.onPrefetchedPageReady = { gid, pageIndex, media ->
            scope.launch(Dispatchers.Main.immediate) {
                if (!readerSessionOpen) return@launch
                val cur = _reader.value
                val gen = readerSessionGen.get()
                if (cur.gid == gid && kotlin.math.abs(pageIndex - cur.currentPage) <= 2) {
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
    }

    fun dispose() {
        engine.onPrefetchedPageReady = null
        engine.onAuthCookieSynced = null
        readerSessionOpen = false
        readerSessionGen.incrementAndGet()
        cancelAllVisibleLoadJobs()
        engine.readerPipeline.cancelAllPrefetch()
        engine.settings.flushPendingWrites(sync = false)
        scope.cancel()
    }

    private fun buildEffectiveBrowseQuery(state: BrowseUiState, nextCursor: String? = null, toplistPage: Int = 0): SearchQuery {
        val prefs = _uiPrefs.value
        val effectiveKeyword = buildString {
            val k = state.keyword.trim()
            if (k.isNotEmpty()) append(k)
            if (prefs.onlyChinese && state.tab != SearchTab.TOPLIST && !k.contains("language:chinese", ignoreCase = true)) {
                if (isNotEmpty()) append(' ')
                append("language:chinese$")
            }
        }
        val excluded = buildList {
            if (prefs.hideAi && state.tab != SearchTab.TOPLIST) add("other:\"ai generated$\"")
            addAll(prefs.blockedTags)
        }
        // When user applies filters/keywords/expunged on POPULAR tab, E-Hentai only accepts search params on FRONT (`/`)
        val effectiveTab = if (state.tab == SearchTab.POPULAR &&
            (effectiveKeyword.isNotBlank() ||
                state.selectedCategories.isNotEmpty() ||
                state.minRating > 0 ||
                state.minPages > 0 ||
                state.maxPages > 0 ||
                state.showExpunged ||
                excluded.isNotEmpty())
        ) {
            SearchTab.FRONT
        } else state.tab
        return SearchQuery(
            tab = effectiveTab,
            toplistPeriod = state.toplistPeriod,
            toplistPage = toplistPage,
            keyword = effectiveKeyword,
            includedCategories = state.selectedCategories,
            minRating = state.minRating,
            minPages = state.minPages,
            maxPages = state.maxPages,
            showExpunged = state.showExpunged,
            excludedTags = excluded,
            nextCursor = nextCursor,
        )
    }

    fun refreshBrowse(clearExisting: Boolean = false) {
        val state = _browse.value
        browseJob?.cancel()
        browseLoadMoreJob?.cancel()
        val gen = browseGeneration.incrementAndGet()

        // Guard WATCHED tab when logged out: don't trigger a scary red network error
        if (state.tab == SearchTab.WATCHED && !_lab.value.authCookie.isLoggedIn) {
            _browse.update {
                it.copy(
                    items = emptyList(),
                    nextCursor = null,
                    isLoading = false,
                    isLoadingMore = false,
                    isEmptyResult = false,
                    error = "",
                    loadMoreError = "",
                    site = engine.transport.config.site,
                )
            }
            return
        }

        browseJob = scope.launch {
            _browse.update {
                it.copy(
                    items = if (clearExisting) emptyList() else it.items,
                    nextCursor = if (clearExisting) null else it.nextCursor,
                    isLoading = true,
                    isLoadingMore = false,
                    isEmptyResult = false,
                    isImageLookupResult = false,
                    toplistPage = 0,
                    toplistHasMore = true,
                    error = "",
                    loadMoreError = "",
                    lastErrorTrace = null,
                    site = engine.transport.config.site,
                )
            }
            val query = buildEffectiveBrowseQuery(state, nextCursor = null, toplistPage = 0)
            runCatching { engine.apiClient.fetchGalleryList(query) }
                .onSuccess { page ->
                    if (browseGeneration.get() != gen) return@onSuccess
                    _browse.update {
                        it.copy(
                            items = page.items,
                            nextCursor = page.nextCursor,
                            toplistHasMore = page.items.isNotEmpty(),
                            isLoading = false,
                            isEmptyResult = page.items.isEmpty(),
                            error = "",
                        )
                    }
                    // Save clean unfiltered snapshot for 0ms instant cold-start on next launch
                    if (page.items.isNotEmpty() &&
                        state.keyword.isBlank() &&
                        state.selectedCategories.isEmpty() &&
                        state.minRating == 0 &&
                        state.minPages == 0 &&
                        state.maxPages == 0 &&
                        !state.showExpunged &&
                        (state.tab == SearchTab.POPULAR || state.tab == SearchTab.FRONT)
                    ) {
                        engine.settings.saveBrowseSnapshotAsync(engine.transport.config.site, state.tab, page.items)
                    }
                }
                .onFailure { err ->
                    if (err is CancellationException) throw err
                    if (browseGeneration.get() != gen) return@onFailure
                    val latestTrace = engine.transport.diagnostics.snapshot().firstOrNull()
                    _browse.update {
                        it.copy(
                            isLoading = false,
                            error = err.message ?: err::class.java.simpleName,
                            lastErrorTrace = latestTrace,
                        )
                    }
                }
        }
    }

    fun loadMoreBrowse() {
        val state = _browse.value
        if (state.isLoading || state.isLoadingMore || state.isImageLookupResult) return
        val gen = browseGeneration.get()
        if (state.tab == SearchTab.TOPLIST) {
            if (!state.toplistHasMore) return
            val nextPage = state.toplistPage + 1
            if (nextPage > 199) {
                _browse.update { it.copy(toplistHasMore = false) }
                return
            }
            browseLoadMoreJob?.cancel()
            browseLoadMoreJob = scope.launch {
                _browse.update { it.copy(isLoadingMore = true, loadMoreError = "") }
                val query = buildEffectiveBrowseQuery(state, toplistPage = nextPage)
                runCatching { engine.apiClient.fetchGalleryList(query) }
                    .onSuccess { page ->
                        if (browseGeneration.get() != gen) return@onSuccess
                        _browse.update { cur ->
                            val existing = cur.items.map { it.gid }.toHashSet()
                            val appended = page.items.filter { it.gid !in existing }
                            cur.copy(
                                items = cur.items + appended,
                                toplistPage = nextPage,
                                toplistHasMore = appended.isNotEmpty(),
                                isLoadingMore = false,
                                loadMoreError = "",
                            )
                        }
                    }
                    .onFailure { err ->
                        if (err is CancellationException) throw err
                        if (browseGeneration.get() != gen) return@onFailure
                        _browse.update {
                            it.copy(
                                isLoadingMore = false,
                                loadMoreError = err.message ?: err::class.java.simpleName,
                            )
                        }
                    }
            }
            return
        }
        val cursor = state.nextCursor ?: return
        browseLoadMoreJob?.cancel()
        browseLoadMoreJob = scope.launch {
            _browse.update { it.copy(isLoadingMore = true, loadMoreError = "") }
            val query = buildEffectiveBrowseQuery(state, nextCursor = cursor)
            runCatching { engine.apiClient.fetchGalleryList(query) }
                .onSuccess { page ->
                    if (browseGeneration.get() != gen) return@onSuccess
                    _browse.update { current ->
                        val existing = current.items.map { it.gid }.toHashSet()
                        val appended = page.items.filter { it.gid !in existing }
                        current.copy(
                            items = current.items + appended,
                            nextCursor = page.nextCursor,
                            isLoadingMore = false,
                            loadMoreError = "",
                        )
                    }
                }
                .onFailure { err ->
                    if (err is CancellationException) throw err
                    if (browseGeneration.get() != gen) return@onFailure
                    _browse.update {
                        it.copy(
                            isLoadingMore = false,
                            loadMoreError = err.message ?: err::class.java.simpleName,
                        )
                    }
                }
        }
    }

    fun selectTab(tab: SearchTab) {
        if (_browse.value.tab == tab && _browse.value.items.isNotEmpty() && !_browse.value.isImageLookupResult) return
        _browse.update {
            it.copy(
                tab = tab,
                items = emptyList(),
                nextCursor = null,
                toplistPage = 0,
                toplistHasMore = true,
                isImageLookupResult = false,
                isEmptyResult = false,
                error = "",
                loadMoreError = "",
            )
        }
        refreshBrowse(clearExisting = true)
    }

    fun selectToplistPeriod(period: ToplistPeriod) {
        val cur = _browse.value
        if (cur.tab == SearchTab.TOPLIST && cur.toplistPeriod == period && cur.items.isNotEmpty()) return
        _browse.update {
            it.copy(
                tab = SearchTab.TOPLIST,
                toplistPeriod = period,
                toplistPage = 0,
                toplistHasMore = true,
                items = emptyList(),
                error = "",
                loadMoreError = "",
            )
        }
        refreshBrowse(clearExisting = true)
    }

    fun clearKeyword() {
        if (_browse.value.keyword.isBlank() && !_browse.value.isImageLookupResult) return
        _browse.update { it.copy(keyword = "", suggestions = emptyList(), isImageLookupResult = false) }
        refreshBrowse(clearExisting = true)
    }

    fun resetAllFilters() {
        updateUiPrefs(_uiPrefs.value.copy(onlyChinese = false, hideAi = false))
        _browse.update {
            it.copy(
                keyword = "",
                suggestions = emptyList(),
                selectedCategories = emptySet(),
                minRating = 0,
                minPages = 0,
                maxPages = 0,
                showExpunged = false,
                isImageLookupResult = false,
            )
        }
        refreshBrowse(clearExisting = true)
    }

    fun applyQuickFilters(
        categories: Set<EhCategory>,
        minRating: Int,
        minPages: Int,
        maxPages: Int,
        showExpunged: Boolean,
        onlyChinese: Boolean,
        hideAi: Boolean,
    ) {
        val safeMin = minPages.coerceAtLeast(0)
        val safeMax = if (maxPages > 0 && safeMin > 0 && maxPages < safeMin) safeMin else maxPages.coerceAtLeast(0)
        updateUiPrefs(_uiPrefs.value.copy(onlyChinese = onlyChinese, hideAi = hideAi))
        val anyFilterActive = categories.isNotEmpty() || minRating > 0 || safeMin > 0 || safeMax > 0 || showExpunged || onlyChinese || hideAi
        _browse.update { cur ->
            val nextTab = if (cur.tab == SearchTab.TOPLIST && anyFilterActive) SearchTab.FRONT else cur.tab
            cur.copy(
                tab = nextTab,
                selectedCategories = categories,
                minRating = minRating,
                minPages = safeMin,
                maxPages = safeMax,
                showExpunged = showExpunged,
                isImageLookupResult = false,
            )
        }
        refreshBrowse(clearExisting = true)
    }

    fun submitSearch(
        keyword: String,
        categories: Set<EhCategory> = _browse.value.selectedCategories,
        minRating: Int = _browse.value.minRating,
        minPages: Int = _browse.value.minPages,
        maxPages: Int = _browse.value.maxPages,
        showExpunged: Boolean = _browse.value.showExpunged,
    ) {
        val clean = keyword.trim()
        val safeMin = minPages.coerceAtLeast(0)
        val safeMax = if (maxPages > 0 && safeMin > 0 && maxPages < safeMin) safeMin else maxPages.coerceAtLeast(0)
        if (clean.isNotEmpty()) {
            _searchHistory.value = engine.settings.addSearchHistory(clean)
        }
        _browse.update {
            it.copy(
                tab = SearchTab.FRONT,
                keyword = clean,
                suggestions = emptyList(),
                selectedCategories = categories,
                minRating = minRating,
                minPages = safeMin,
                maxPages = safeMax,
                showExpunged = showExpunged,
                isImageLookupResult = false,
            )
        }
        refreshBrowse(clearExisting = true)
    }

    fun searchByImageBytes(
        bytes: ByteArray,
        fileName: String = "lookup.jpg",
        useSimilarity: Boolean = true,
        coversOnly: Boolean = false,
        showExpunged: Boolean = false,
    ) {
        browseJob?.cancel()
        browseLoadMoreJob?.cancel()
        val gen = browseGeneration.incrementAndGet()
        browseJob = scope.launch {
            _browse.update {
                it.copy(
                    tab = SearchTab.FRONT,
                    keyword = "",
                    suggestions = emptyList(),
                    isLoading = true,
                    isLoadingMore = false,
                    isEmptyResult = false,
                    isImageLookupResult = true,
                    error = "",
                    loadMoreError = "",
                    items = emptyList(),
                    nextCursor = null,
                )
            }
            runCatching {
                engine.apiClient.searchByImage(bytes, fileName, useSimilarity, coversOnly, showExpunged)
            }.onSuccess { page ->
                if (browseGeneration.get() != gen) return@onSuccess
                _browse.update {
                    it.copy(
                        items = page.items,
                        nextCursor = page.nextCursor,
                        isLoading = false,
                        isEmptyResult = page.items.isEmpty(),
                        error = "",
                    )
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                if (browseGeneration.get() != gen) return@onFailure
                _browse.update {
                    it.copy(isLoading = false, error = "以图搜本失败：${err.message ?: err::class.java.simpleName}")
                }
            }
        }
    }

    fun clearSearchHistory() {
        engine.settings.clearSearchHistory()
        _searchHistory.value = emptyList()
    }

    // ---- Cloud Favorites (10 folders) ----

    fun refreshFavorites(
        slot: Int? = _favorites.value.selectedSlot,
        keyword: String = _favorites.value.keyword,
        clearExisting: Boolean = false,
    ) {
        favoritesJob?.cancel()
        favoritesLoadMoreJob?.cancel()
        if (!_lab.value.authCookie.isLoggedIn) {
            _favorites.update { it.copy(items = emptyList(), nextCursor = null, error = "", loadMoreError = "", isLoading = false) }
            return
        }
        val cleanKw = keyword.trim()
        val prev = _favorites.value
        val shouldClear = clearExisting || prev.selectedSlot != slot || prev.keyword != cleanKw
        favoritesJob = scope.launch {
            _favorites.update {
                it.copy(
                    selectedSlot = slot,
                    keyword = cleanKw,
                    items = if (shouldClear) emptyList() else it.items,
                    nextCursor = if (shouldClear) null else it.nextCursor,
                    isLoading = true,
                    isLoadingMore = false,
                    error = "",
                    loadMoreError = "",
                )
            }
            runCatching { engine.apiClient.fetchFavoritesPage(favcat = slot, keyword = cleanKw, nextCursor = null) }
                .onSuccess { page ->
                    _favorites.update {
                        it.copy(
                            folders = page.folders,
                            items = page.items,
                            nextCursor = page.nextCursor,
                            isLoading = false,
                        )
                    }
                }
                .onFailure { err ->
                    if (err is CancellationException) throw err
                    _favorites.update {
                        it.copy(isLoading = false, error = err.message ?: err::class.java.simpleName)
                    }
                }
        }
    }

    fun loadMoreFavorites() {
        val state = _favorites.value
        val cursor = state.nextCursor ?: return
        if (state.isLoading || state.isLoadingMore) return
        val expectedSlot = state.selectedSlot
        val expectedKw = state.keyword
        favoritesLoadMoreJob?.cancel()
        favoritesLoadMoreJob = scope.launch {
            _favorites.update { it.copy(isLoadingMore = true, loadMoreError = "") }
            runCatching { engine.apiClient.fetchFavoritesPage(expectedSlot, expectedKw, cursor) }
                .onSuccess { page ->
                    _favorites.update { cur ->
                        if (cur.selectedSlot != expectedSlot || cur.keyword != expectedKw) return@update cur
                        val existing = cur.items.map { it.gid }.toHashSet()
                        val appended = page.items.filter { it.gid !in existing }
                        cur.copy(
                            items = cur.items + appended,
                            nextCursor = page.nextCursor,
                            isLoadingMore = false,
                            loadMoreError = "",
                        )
                    }
                }
                .onFailure { err ->
                    if (err is CancellationException) throw err
                    _favorites.update {
                        it.copy(
                            isLoadingMore = false,
                            loadMoreError = err.message ?: err::class.java.simpleName,
                        )
                    }
                }
        }
    }

    // ---- UI Preferences, Blocked Tags & Local History ----

    fun updateUiPrefs(next: IgonsoUiPrefs) {
        engine.settings.saveUiPrefs(next)
        engine.autoCropMarginsEnabled = next.autoCropMargins
        _uiPrefs.value = next
        _reader.update { it.copy(mode = ReaderMode.fromName(next.readerModeName)) }
    }

    fun addBlockedTag(rawTag: String) {
        val clean = rawTag.trim()
        if (clean.isBlank()) return
        val cur = _uiPrefs.value
        if (clean in cur.blockedTags) return
        updateUiPrefs(cur.copy(blockedTags = cur.blockedTags + clean))
    }

    fun removeBlockedTag(tag: String) {
        val cur = _uiPrefs.value
        updateUiPrefs(cur.copy(blockedTags = cur.blockedTags.filterNot { it == tag }))
    }

    fun addCommentFilterKeyword(keyword: String) {
        val clean = keyword.trim()
        if (clean.isBlank()) return
        val cur = _uiPrefs.value
        val next = EhCommentFilter.normalizeKeywords(cur.commentFilterKeywords + clean)
        updateUiPrefs(cur.copy(commentFilterKeywords = next))
    }

    fun removeCommentFilterKeyword(keyword: String) {
        val cur = _uiPrefs.value
        updateUiPrefs(cur.copy(commentFilterKeywords = cur.commentFilterKeywords.filterNot { it.equals(keyword, ignoreCase = true) }))
    }

    fun refreshTagDbCount() {
        _tagDbCount.value = engine.tagTranslator.size()
    }

    fun syncTagDatabaseOnline() {
        if (_tagDbSyncing.value) return
        scope.launch {
            _tagDbSyncing.value = true
            _tagDbMessage.value = "正在从 EhTagTranslation 官方镜像同步 60,000+ 中文标签..."
            runCatching { engine.syncTagDatabaseOnline() }
                .onSuccess { count ->
                    _tagDbCount.value = engine.tagTranslator.size()
                    _tagDbSyncing.value = false
                    _tagDbMessage.value = "同步完成！已载入 $count 条官方中文标签与百科释义"
                }
                .onFailure { err ->
                    _tagDbSyncing.value = false
                    _tagDbMessage.value = "同步失败：${err.message ?: err::class.java.simpleName}"
                }
        }
    }

    fun exportBackupJson(includeCookies: Boolean): String =
        engine.settings.exportBackupJson(includeAuthCookies = includeCookies)

    fun importBackupJsonAsync(rawJson: String, onDone: (Result<String>) -> Unit) {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { engine.settings.importBackupJson(rawJson) }
            }
            result.onSuccess { summary ->
                val prefs = engine.settings.loadUiPrefs()
                val cfg = engine.settings.loadNetworkConfig()
                val cookie = engine.settings.loadAuthCookie()
                val palette = IgonsoPalette.fromId(engine.settings.loadPaletteId())
                _uiPrefs.value = prefs
                engine.autoCropMarginsEnabled = prefs.autoCropMargins
                _readHistory.value = engine.settings.loadReadHistory()
                _pageBookmarks.value = engine.settings.loadPageBookmarks()
                _searchHistory.value = engine.settings.loadSearchHistory()
                engine.transport.updateConfig(cfg)
                engine.updateAuthCookie(cookie)
                _reader.update { it.copy(mode = ReaderMode.fromName(prefs.readerModeName)) }
                _browse.update { it.copy(site = cfg.site) }
                _lab.update {
                    it.copy(
                        config = cfg,
                        customHostsText = CustomHostsParser.format(cfg.customHostIps),
                        authCookie = cookie,
                        cookieInput = cookie.toCookieHeader(),
                        palette = palette,
                        statusBanner = summary,
                    )
                }
                refreshBrowse(clearExisting = true)
            }
            onDone(result)
        }
    }

    // ---- Offline Full-Gallery Download & CBZ Export Controls ----

    fun enqueueDownload(detail: GalleryDetail) {
        engine.downloadManager.enqueue(detail)
        _detail.update { it.copy(actionBanner = "已加入离线下载队列（${detail.pages} 页）") }
    }

    fun pauseDownload(gid: Long) = engine.downloadManager.pause(gid)
    fun resumeDownload(gid: Long) = engine.downloadManager.resume(gid)
    fun deleteDownload(gid: Long) = engine.downloadManager.delete(gid)
    fun pauseAllDownloads() = engine.downloadManager.pauseAll()
    fun resumeAllDownloads() = engine.downloadManager.resumeAll()

    /** Imports a user-picked local `.cbz` or `.zip` comic into the Offline Bookshelf. */
    fun importLocalCbzAsync(
        context: Context,
        uri: Uri,
        onComplete: (Result<DownloadGalleryTask>) -> Unit,
    ) {
        if (_isImportingCbz.value) {
            onComplete(Result.failure(IllegalStateException("正在导入其他本地压缩包，请稍候")))
            return
        }
        val appContext = context.applicationContext
        scope.launch {
            _isImportingCbz.value = true
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val name = resolveDisplayName(appContext, uri) ?: "本地漫画"
                    val input = appContext.contentResolver.openInputStream(uri)
                        ?: throw IOException("无法读取所选文件")
                    input.use { stream ->
                        engine.downloadManager.importLocalCbz(stream, name)
                    }
                }
            }
            _isImportingCbz.value = false
            refreshStorageUsage()
            onComplete(res)
        }
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0)?.takeIf { it.isNotBlank() } else null
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')

    // ---- Single-Page Bookmarks ----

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
        _pageBookmarks.value = list
        return added
    }

    fun removePageBookmark(gid: Long, pageIndex: Int) {
        _pageBookmarks.value = engine.settings.removePageBookmark(gid, pageIndex)
    }

    fun clearPageBookmarks() {
        engine.settings.clearPageBookmarks()
        _pageBookmarks.value = emptyList()
    }

    /** Opens a saved PageBookmark directly into Reader (uses offline bookshelf if downloaded!). */
    fun openBookmarkDirectly(
        bookmark: PageBookmark,
        onOpenReaderRoute: () -> Unit,
        onOpenDetailFallback: (Long, String, String) -> Unit,
    ) {
        val offlineTask = engine.downloadManager.taskFor(bookmark.gid)
        if (offlineTask != null && offlineTask.downloadedPages > 0) {
            openOfflineReader(offlineTask, bookmark.pageIndex)
            onOpenReaderRoute()
            return
        }
        if (com.igonso.app.data.IgonsoDownloadManager.isLocalCbzGid(bookmark.gid)) {
            return
        }
        scope.launch {
            val detail = runCatching { engine.apiClient.fetchGalleryDetail(bookmark.gid, bookmark.token, 0) }.getOrNull()
            if (detail != null) {
                openReader(detail, bookmark.pageIndex)
                onOpenReaderRoute()
            } else {
                onOpenDetailFallback(bookmark.gid, bookmark.token, bookmark.coverUrl)
            }
        }
    }

    /** Resolves an E-Hentai single-page deep link `/s/{ptoken}/{gid}-{page}` and opens Reader at that exact page! */
    fun openSinglePageDeepLink(
        gid: Long,
        ptoken: String,
        pageIndex: Int,
        onOpenReaderRoute: () -> Unit,
        onError: (String) -> Unit,
    ) {
        scope.launch {
            runCatching {
                val galleryToken = engine.apiClient.fetchGalleryToken(gid, ptoken, pageIndex)
                val detail = engine.apiClient.fetchGalleryDetail(gid, galleryToken, 0)
                openReader(detail, pageIndex)
                onOpenReaderRoute()
            }.onFailure { err ->
                if (err is CancellationException) throw err
                onError("解析单页链接失败：${err.message ?: err::class.java.simpleName}")
            }
        }
    }

    /** Runs Reverse Image Search using an already-downloaded reader page file (zero re-download!). */
    fun searchByReaderPage(
        pageIndex: Int,
        onSearchStarted: () -> Unit,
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
                runCatching {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(file.absolutePath, bounds)
                    val maxSide = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
                    if (file.length() <= 1_500_000L && maxSide <= 1600) {
                        val (ext, _) = detectImageExtAndMime(file)
                        file.readBytes() to "page_${pageIndex}.$ext"
                    } else {
                        var sample = 1
                        while (maxSide / sample > 1600) sample *= 2
                        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                        val bmp = BitmapFactory.decodeFile(file.absolutePath, opts)
                            ?: throw IOException("无法解码当前页图片")
                        try {
                            val out = ByteArrayOutputStream()
                            bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
                            out.toByteArray() to "page_${pageIndex}.jpg"
                        } finally {
                            bmp.recycle()
                        }
                    }
                }
            }
            prepared.onSuccess { (bytes, name) ->
                searchByImageBytes(bytes = bytes, fileName = name)
                onSearchStarted()
            }.onFailure { err ->
                onError("准备以图搜本失败：${err.message ?: err::class.java.simpleName}")
            }
        }
    }

    // ---- Storage Breakdown & Selective Cache Cleaner ----

    fun refreshStorageUsage() {
        scope.launch {
            _storageUsage.value = engine.computeStorageUsage()
        }
    }

    fun clearCoverCacheOnly(onDone: (() -> Unit)? = null) {
        scope.launch {
            withContext(Dispatchers.IO) { engine.clearCoverCacheOnly() }
            refreshStorageUsage()
            onDone?.invoke()
        }
    }

    fun clearReaderPageCacheOnly(onDone: (() -> Unit)? = null) {
        cancelAllVisibleLoadJobs()
        engine.readerPipeline.cancelAllPrefetch()
        _reader.update { it.copy(pages = emptyMap()) }
        scope.launch {
            withContext(Dispatchers.IO) { engine.clearReaderPageCacheOnly() }
            refreshStorageUsage()
            onDone?.invoke()
        }
    }

    /** Runs CBZ export inside controller scope with single-flight guard so concurrent exports cannot collide! */
    fun exportCbzAsync(
        context: Context,
        task: DownloadGalleryTask,
        uri: Uri,
        onComplete: (Result<Int>) -> Unit,
    ) {
        if (_cbzExportProgress.value != null) {
            onComplete(Result.failure(IllegalStateException("已有正在进行的 CBZ 导出任务，请稍候")))
            return
        }
        val appContext = context.applicationContext
        scope.launch {
            _cbzExportProgress.value = CbzExportProgress(task.gid, task.title, 0, task.downloadedPages.coerceAtLeast(1))
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val out = appContext.contentResolver.openOutputStream(uri)
                        ?: throw IOException("无法写入目标文件")
                    out.use { stream ->
                        engine.downloadManager.exportToCbzStream(task.gid, stream) { done, total ->
                            _cbzExportProgress.value = CbzExportProgress(task.gid, task.title, done, total)
                        }
                    }
                }
            }
            _cbzExportProgress.value = null
            onComplete(res)
        }
    }

    fun openOfflineReader(task: DownloadGalleryTask, startPage: Int = 1) {
        val gen = readerSessionGen.incrementAndGet()
        readerSessionOpen = true
        cancelAllVisibleLoadJobs()
        engine.readerPipeline.cancelAllPrefetch()
        val safePage = startPage.coerceIn(1, task.totalPages.coerceAtLeast(1))
        val mode = ReaderMode.fromName(_uiPrefs.value.readerModeName)
        val cachedFavSlot = _detail.value.detail?.takeIf { it.gid == task.gid }?.favoriteSlot
            ?: detailStateCache[task.gid]?.detail?.favoriteSlot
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
        )
        // Seed offline detail.json in background so missing pages can fall back to online + favorite badge stays accurate
        scope.launch {
            val offlineDetail = engine.downloadManager.loadOfflineDetail(task.gid) ?: return@launch
            engine.readerPipeline.seedGalleryDetail(offlineDetail)
            if (readerSessionOpen && readerSessionGen.get() == gen && _reader.value.gid == task.gid) {
                _reader.update { cur ->
                    if (cur.favoriteSlot == null && offlineDetail.favoriteSlot != null) {
                        cur.copy(favoriteSlot = offlineDetail.favoriteSlot)
                    } else cur
                }
            }
        }
        onReaderPageFocused(safePage)
    }

    fun removeReadHistory(gid: Long) {
        _readHistory.value = engine.settings.removeReadHistory(gid)
    }

    fun clearReadHistory() {
        engine.settings.clearReadHistory()
        _readHistory.value = emptyList()
    }

    fun readProgressFor(gid: Long): Int? =
        _readHistory.value.firstOrNull { it.gid == gid }?.lastPage

    fun updateKeyword(text: String) {
        _browse.update { it.copy(keyword = text) }
        tagSuggestJob?.cancel()
        val tokenFragment = text.substringAfterLast(' ').trim()
        if (tokenFragment.isEmpty()) {
            _browse.update { it.copy(suggestions = emptyList()) }
            return
        }
        // Offload 60,000+ EhTagTranslation search off Main thread with 100ms debounce
        tagSuggestJob = scope.launch {
            delay(100L)
            val suggestions = withContext(Dispatchers.Default) {
                engine.tagTranslator.suggest(tokenFragment, limit = 8)
            }
            if (_browse.value.keyword == text) {
                _browse.update { it.copy(suggestions = suggestions) }
            }
        }
    }

    fun applyTagSuggestion(suggestion: EhTagSuggestion) {
        val current = _browse.value.keyword
        val prefix = if (' ' in current) current.substringBeforeLast(' ') + " " else ""
        val next = "$prefix${suggestion.toSearchToken()} "
        _browse.update { it.copy(keyword = next, suggestions = emptyList()) }
    }

    fun toggleCategory(category: EhCategory) {
        _browse.update { state ->
            val next = state.selectedCategories.toMutableSet()
            if (!next.add(category)) next.remove(category)
            state.copy(selectedCategories = next)
        }
        refreshBrowse(clearExisting = true)
    }

    // ---- Gallery Detail ----

    fun clearDetailActionBanner() {
        _detail.update { if (it.actionBanner.isNotBlank()) it.copy(actionBanner = "") else it }
    }

    fun openGalleryDetail(
        gid: Long,
        token: String,
        fallbackCoverUrl: String = "",
        forceRefresh: Boolean = false,
    ) {
        val curState = _detail.value
        // Save current valid detail into 6-entry LRU cache before switching to another gallery
        curState.detail?.let { curDetail ->
            if (curDetail.gid != gid && curState.error.isBlank() && !curState.isLoading) {
                detailStateCache[curDetail.gid] = curState.copy(actionBanner = "")
            }
        }
        // Preserve already-loaded previews & comments when returning from Reader to the same gallery!
        if (!forceRefresh && curState.detail?.gid == gid && curState.error.isBlank() && !curState.isLoading) {
            val savedPage = engine.settings.loadReadProgress(gid)
            _detail.update { it.copy(requestedGid = gid, savedProgressPage = savedPage) }
            return
        }
        // 0ms instant restore when navigating back from Detail B -> Detail A!
        if (!forceRefresh) {
            detailStateCache[gid]?.let { cached ->
                val savedPage = engine.settings.loadReadProgress(gid)
                cached.detail?.let { engine.readerPipeline.seedGalleryDetail(it) }
                _detail.value = cached.copy(
                    requestedGid = gid,
                    savedProgressPage = savedPage,
                    fallbackCoverUrl = cached.fallbackCoverUrl.ifBlank { fallbackCoverUrl },
                )
                return
            }
        } else {
            detailStateCache.remove(gid)
        }

        detailJob?.cancel()
        detailMoreJob?.cancel()
        torrentsJob?.cancel()

        detailJob = scope.launch {
            _detail.value = DetailUiState(requestedGid = gid, isLoading = true, fallbackCoverUrl = fallbackCoverUrl)
            runCatching { engine.apiClient.fetchGalleryDetail(gid, token, previewPage = 0, forceRefresh = forceRefresh) }
                .onSuccess { detail ->
                    engine.readerPipeline.prewarmFromDetail(detail)
                    val perPage = detail.previewsPerPage.coerceAtLeast(detail.pageTokens.size.coerceAtLeast(20))
                    val estimatedPages = if (detail.pages > 0) {
                        ((detail.pages + perPage - 1) / perPage).coerceAtLeast(detail.previewPageCount)
                    } else {
                        detail.previewPageCount.coerceAtLeast(1)
                    }
                    val hasSprites = detail.pageTokens.any { it.sprite != null }
                    val savedPage = engine.settings.loadReadProgress(gid)
                    val reachedEnd = detail.pages > 0 && detail.pageTokens.size >= detail.pages
                    val loadedState = DetailUiState(
                        requestedGid = gid,
                        isLoading = false,
                        detail = detail,
                        isOfflineSnapshot = false,
                        allPageTokens = detail.pageTokens,
                        loadedPreviewPages = 1,
                        totalPreviewPages = if (reachedEnd) 1 else estimatedPages,
                        reachedPreviewEnd = reachedEnd,
                        firstSpriteSheetReady = !hasSprites,
                        savedProgressPage = savedPage,
                        fallbackCoverUrl = fallbackCoverUrl,
                    )
                    _detail.value = loadedState
                    detailStateCache[gid] = loadedState
                    if (hasSprites) {
                        // Child coroutine of detailJob: automatically cancelled if user switches away!
                        launch(Dispatchers.IO) {
                            val sliced = engine.preSliceSpriteSheet(detail.pageTokens)
                            if (sliced == 0 && _detail.value.detail?.gid == gid && _detail.value.spriteRetryCount == 0) {
                                // Bypass 3-min detailCache on dead sprite sheet so E-Hentai assigns a fresh H@H node!
                                runCatching {
                                    engine.apiClient.fetchGalleryDetail(gid, token, previewPage = 0, forceRefresh = true)
                                }.onSuccess { refreshed ->
                                    engine.readerPipeline.seedGalleryDetail(refreshed)
                                    engine.preSliceSpriteSheet(refreshed.pageTokens)
                                    _detail.update { cur ->
                                        if (cur.detail?.gid == gid) {
                                            val merged = (refreshed.pageTokens + cur.allPageTokens)
                                                .distinctBy { it.pageIndex }
                                                .sortedBy { it.pageIndex }
                                            cur.copy(
                                                detail = refreshed,
                                                allPageTokens = merged,
                                                firstSpriteSheetReady = true,
                                                spriteRetryCount = cur.spriteRetryCount + 1,
                                            ).also { detailStateCache[gid] = it }
                                        } else cur
                                    }
                                }.onFailure {
                                    _detail.update { cur ->
                                        if (cur.detail?.gid == gid) cur.copy(firstSpriteSheetReady = true) else cur
                                    }
                                }
                            } else {
                                _detail.update { cur ->
                                    if (cur.detail?.gid == gid) cur.copy(firstSpriteSheetReady = true).also { detailStateCache[gid] = it } else cur
                                }
                            }
                        }
                    }
                }
                .onFailure { err ->
                    if (err is CancellationException) throw err
                    // Fallback to persisted offline detail.json if this gallery was downloaded!
                    val offlineDetail = engine.downloadManager.loadOfflineDetail(gid)
                    if (offlineDetail != null) {
                        engine.readerPipeline.seedGalleryDetail(offlineDetail)
                        _detail.value = DetailUiState(
                            requestedGid = gid,
                            isLoading = false,
                            detail = offlineDetail,
                            isOfflineSnapshot = true,
                            allPageTokens = offlineDetail.pageTokens,
                            loadedPreviewPages = 1,
                            totalPreviewPages = 1,
                            reachedPreviewEnd = true,
                            firstSpriteSheetReady = true,
                            savedProgressPage = engine.settings.loadReadProgress(gid),
                            fallbackCoverUrl = fallbackCoverUrl,
                            actionBanner = "当前离线模式：正在展示本地已保存的画廊详情",
                        )
                    } else {
                        _detail.value = DetailUiState(
                            requestedGid = gid,
                            isLoading = false,
                            fallbackCoverUrl = fallbackCoverUrl,
                            error = err.message ?: err::class.java.simpleName,
                        )
                    }
                }
        }
    }

    /** Loads the next batch of gallery sprite preview thumbnails (`?p=1, 2, ...`). */
    fun loadMoreDetailPreviews() {
        val state = _detail.value
        val detail = state.detail ?: return
        if (state.isLoading || state.isLoadingMorePreviews || !state.hasMorePreviews) return
        val nextPreviewPage = state.loadedPreviewPages
        detailMoreJob?.cancel()
        detailMoreJob = scope.launch {
            _detail.update { it.copy(isLoadingMorePreviews = true, previewLoadError = "") }
            runCatching { engine.apiClient.fetchGalleryDetail(detail.gid, detail.token, previewPage = nextPreviewPage) }
                .onSuccess { nextDetail ->
                    engine.readerPipeline.seedGalleryDetail(nextDetail)
                    _detail.update { cur ->
                        if (cur.detail?.gid != detail.gid) return@update cur
                        val merged = (cur.allPageTokens + nextDetail.pageTokens)
                            .distinctBy { it.pageIndex }
                            .sortedBy { it.pageIndex }
                        val newCount = cur.loadedPreviewPages + 1
                        val reachedEnd = nextDetail.pageTokens.isEmpty() ||
                            merged.size == cur.allPageTokens.size ||
                            (detail.pages > 0 && merged.size >= detail.pages)
                        cur.copy(
                            allPageTokens = merged,
                            loadedPreviewPages = newCount,
                            totalPreviewPages = if (reachedEnd) newCount else maxOf(cur.totalPreviewPages, nextDetail.previewPageCount),
                            reachedPreviewEnd = reachedEnd,
                            isLoadingMorePreviews = false,
                            previewLoadError = "",
                        ).also { detailStateCache[detail.gid] = it }
                    }
                    if (nextDetail.pageTokens.any { it.sprite != null }) {
                        launch(Dispatchers.IO) {
                            engine.preSliceSpriteSheet(nextDetail.pageTokens)
                        }
                    }
                }
                .onFailure { err ->
                    if (err is CancellationException) throw err
                    _detail.update { cur ->
                        if (cur.detail?.gid != detail.gid) return@update cur
                        cur.copy(
                            isLoadingMorePreviews = false,
                            previewLoadError = err.message ?: err::class.java.simpleName,
                        )
                    }
                }
        }
    }

    fun loadGalleryTorrents() {
        val detail = _detail.value.detail ?: return
        if (_detail.value.isLoadingTorrents) return
        val targetGid = detail.gid
        torrentsJob?.cancel()
        torrentsJob = scope.launch {
            _detail.update { it.copy(isLoadingTorrents = true, torrentsError = "") }
            runCatching { engine.apiClient.fetchGalleryTorrents(detail.gid, detail.token) }
                .onSuccess { list ->
                    _detail.update { cur ->
                        if (cur.detail?.gid == targetGid) cur.copy(isLoadingTorrents = false, torrents = list) else cur
                    }
                }
                .onFailure { err ->
                    if (err is CancellationException) throw err
                    _detail.update { cur ->
                        if (cur.detail?.gid == targetGid) {
                            cur.copy(isLoadingTorrents = false, torrentsError = err.message ?: err::class.java.simpleName)
                        } else cur
                    }
                }
        }
    }

    fun loadCurrentFavoriteNote() {
        val detail = _detail.value.detail ?: return
        if (!_lab.value.authCookie.isLoggedIn) return
        val targetGid = detail.gid
        scope.launch {
            runCatching { engine.apiClient.fetchFavoriteNote(detail.gid, detail.token) }
                .onSuccess { (_, note) ->
                    _detail.update { cur -> if (cur.detail?.gid == targetGid) cur.copy(favoriteNote = note) else cur }
                }
        }
    }

    fun updateGalleryFavorite(favcat: Int?, note: String = "") {
        val detail = _detail.value.detail ?: return
        updateGalleryFavorite(detail.gid, detail.token, favcat, note)
    }

    /** Works cleanly from BOTH DetailScreen AND ReaderScreen (including Offline Reader!). */
    fun updateGalleryFavorite(
        gid: Long,
        token: String,
        favcat: Int?,
        note: String = "",
        onResult: ((Boolean, String) -> Unit)? = null,
    ) {
        if (gid <= 0L || token.isBlank()) {
            onResult?.invoke(false, "缺少画廊标识，无法收藏")
            return
        }
        if (!_lab.value.authCookie.isLoggedIn) {
            val msg = "请先登录后再使用云端收藏夹"
            _detail.update { cur -> if (cur.detail?.gid == gid) cur.copy(actionBanner = msg) else cur }
            onResult?.invoke(false, msg)
            return
        }
        scope.launch {
            _detail.update { cur -> if (cur.detail?.gid == gid) cur.copy(isUpdatingFavorite = true, actionBanner = "") else cur }
            runCatching { engine.apiClient.updateFavorite(gid, token, favcat, note) }
                .onSuccess {
                    val folderName = favcat?.let { s ->
                        _favorites.value.folders.firstOrNull { it.slot == s }?.name ?: "收藏夹 ${s + 1}"
                    }.orEmpty()
                    val banner = if (favcat == null) "已取消收藏" else "已收藏至「$folderName」"
                    _detail.update { cur ->
                        if (cur.detail?.gid != gid) return@update cur
                        val updated = cur.detail.copy(favoriteSlot = favcat, favoriteName = folderName)
                        cur.copy(
                            detail = updated,
                            favoriteNote = if (favcat == null) "" else note,
                            isUpdatingFavorite = false,
                            actionBanner = banner,
                        )
                    }
                    _reader.update { r -> if (r.gid == gid) r.copy(favoriteSlot = favcat) else r }
                    // Keep Favorites tab list consistent when unfavoriting
                    if (favcat == null) {
                        _favorites.update { f -> f.copy(items = f.items.filterNot { it.gid == gid }) }
                    }
                    onResult?.invoke(true, banner)
                }
                .onFailure { err ->
                    val msg = "收藏操作失败：${err.message ?: err::class.java.simpleName}"
                    _detail.update { cur ->
                        if (cur.detail?.gid == gid) cur.copy(isUpdatingFavorite = false, actionBanner = msg) else cur
                    }
                    onResult?.invoke(false, msg)
                }
        }
    }

    fun rateCurrentGallery(stars: Float) {
        val detail = _detail.value.detail ?: return
        val targetGid = detail.gid
        if (!_lab.value.authCookie.isLoggedIn) {
            _detail.update { it.copy(actionBanner = "请先登录后再打星评分") }
            return
        }
        scope.launch {
            _detail.update { it.copy(isSubmittingRating = true, actionBanner = "") }
            runCatching {
                engine.apiClient.rateGallery(detail.gid, detail.token, detail.apiUid, detail.apiKey, stars)
            }.onSuccess { (avg, cnt) ->
                _detail.update { cur ->
                    if (cur.detail?.gid != targetGid) return@update cur
                    cur.copy(
                        detail = cur.detail.copy(rating = avg, ratingCount = cnt.coerceAtLeast(cur.detail.ratingCount)),
                        isSubmittingRating = false,
                        actionBanner = "已评分 %.1f ★（当前均分 %.2f）".format(stars, avg),
                    )
                }
            }.onFailure { err ->
                _detail.update { cur ->
                    if (cur.detail?.gid == targetGid) {
                        cur.copy(isSubmittingRating = false, actionBanner = "评分失败：${err.message}")
                    } else cur
                }
            }
        }
    }

    fun postGalleryComment(text: String, onSuccess: () -> Unit = {}) {
        val detail = _detail.value.detail ?: return
        val targetGid = detail.gid
        if (!_lab.value.authCookie.isLoggedIn) {
            _detail.update { it.copy(actionBanner = "请先登录后再发表评论") }
            return
        }
        scope.launch {
            _detail.update { it.copy(isSubmittingComment = true, actionBanner = "") }
            runCatching { engine.apiClient.postComment(detail.gid, detail.token, text) }
                .onSuccess { refreshed ->
                    _detail.update { cur ->
                        if (cur.detail?.gid != targetGid) return@update cur
                        cur.copy(
                            detail = cur.detail.copy(comments = refreshed.comments),
                            isSubmittingComment = false,
                            actionBanner = "评论发表成功",
                        )
                    }
                    onSuccess()
                }
                .onFailure { err ->
                    _detail.update { cur ->
                        if (cur.detail?.gid == targetGid) {
                            cur.copy(isSubmittingComment = false, actionBanner = "发表评论失败：${err.message}")
                        } else cur
                    }
                }
        }
    }

    fun voteGalleryComment(commentId: Long, vote: Int) {
        val detail = _detail.value.detail ?: return
        val targetGid = detail.gid
        if (!_lab.value.authCookie.isLoggedIn) {
            _detail.update { it.copy(actionBanner = "请先登录后再点赞/点踩") }
            return
        }
        scope.launch {
            runCatching {
                engine.apiClient.voteComment(detail.gid, detail.token, detail.apiUid, detail.apiKey, commentId, vote)
            }.onSuccess { (newScore, newMyVote) ->
                _detail.update { cur ->
                    if (cur.detail?.gid != targetGid) return@update cur
                    val updatedComments = cur.detail.comments.map { c ->
                        if (c.id == commentId) c.copy(score = newScore, myVote = newMyVote) else c
                    }
                    cur.copy(detail = cur.detail.copy(comments = updatedComments))
                }
            }.onFailure { err ->
                _detail.update { cur ->
                    if (cur.detail?.gid == targetGid) cur.copy(actionBanner = "投票失败：${err.message}") else cur
                }
            }
        }
    }

    // ---- Reader ----

    fun openReader(detail: GalleryDetail, startPage: Int = 1) {
        readerSessionGen.incrementAndGet()
        readerSessionOpen = true
        cancelAllVisibleLoadJobs()
        engine.readerPipeline.cancelAllPrefetch()
        engine.readerPipeline.seedGalleryDetail(detail)
        val safePage = startPage.coerceIn(1, detail.pages.coerceAtLeast(1))
        val mode = ReaderMode.fromName(_uiPrefs.value.readerModeName)
        val cover = _detail.value.fallbackCoverUrl.ifBlank { detail.coverUrl }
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
        )
        onReaderPageFocused(safePage)
    }

    /** Releases strong Bitmap references & cancels in-flight jobs when exiting ReaderScreen. */
    fun onReaderExited() {
        readerSessionOpen = false
        readerSessionGen.incrementAndGet()
        cancelAllVisibleLoadJobs()
        engine.readerPipeline.cancelAllPrefetch()
        _reader.update { it.copy(pages = emptyMap(), showHud = false, jumpToPageEvent = null) }
    }

    /** Consumes a one-shot jump event after ReaderScreen has scrolled so switching Pager<->Webtoon never replays it. */
    fun consumeJumpToPageEvent(nonce: Long) {
        _reader.update { cur ->
            if (cur.jumpToPageEvent?.second == nonce) cur.copy(jumpToPageEvent = null) else cur
        }
    }

    fun setReaderMode(mode: ReaderMode) {
        updateUiPrefs(_uiPrefs.value.copy(readerModeName = mode.name))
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

    /** Programmatic jump (used by Slider, Prev/Next buttons, Jump-to-Page dialog) — scrolls Webtoon & Pager alike! */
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
            _readHistory.value = engine.settings.recordReadHistory(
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
            _detail.update { cur -> if (cur.detail?.gid == state.gid) cur.copy(savedProgressPage = clamped) else cur }
        }
        val isFullyOffline = engine.downloadManager.taskFor(state.gid)?.status == DownloadStatus.COMPLETED
        if (!isFullyOffline) {
            val lowQuota = _lab.value.imageLimits?.isLowQuota == true
            engine.readerPipeline.onPageFocused(
                gid = state.gid,
                galleryToken = state.token,
                currentPage = clamped,
                totalPages = state.totalPages,
                lowQuotaMode = lowQuota,
            )
        }
        ensureReaderPageLoaded(clamped, forceNlReload = false)
        hydrateNeighborFromLocalCache(state.gid, clamped + 1, state.totalPages)
        hydrateNeighborFromLocalCache(state.gid, clamped - 1, state.totalPages)
    }

    /** Hydrates an adjacent page ONLY from RAM cache or completed offline files (zero network promotion!). */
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
                ),
            )
            return
        }

        // 0ms Offline Download hit: zero network traffic, zero Image Limits quota!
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
                    updateReaderPageState(gid, sessionGen, ReaderPageState(pageIndex = pageIndex, placeholderSprite = spriteThumb, isLoading = false))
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
                    ),
                )
                refreshLabTelemetry()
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
                refreshLabTelemetry()
            } catch (ce: CancellationException) {
                updateReaderPageState(gid, sessionGen, ReaderPageState(pageIndex = pageIndex, placeholderSprite = spriteThumb, isLoading = false))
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
                refreshLabTelemetry()
            } finally {
                activeVisibleLoadJobs.remove(pageIndex, loadJob)
            }
        }
        activeVisibleLoadJobs[pageIndex] = loadJob
    }

    /** Saves the currently focused reader page image to the device gallery (`Pictures/Igonso`). */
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
                runCatching {
                    val (ext, mime) = detectImageExtAndMime(file)
                    val displayName = "igonso_${gid}_p${page}.$ext"
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                        put(MediaStore.Images.Media.MIME_TYPE, mime)
                        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Igonso")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                    val resolver = appContext.contentResolver
                    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                        ?: throw IOException("无法创建相册文件")
                    try {
                        resolver.openOutputStream(uri)?.use { out ->
                            file.inputStream().use { it.copyTo(out) }
                        } ?: throw IOException("无法写入相册")
                        val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                        resolver.update(uri, done, null, null)
                        displayName
                    } catch (t: Throwable) {
                        resolver.delete(uri, null, null)
                        throw t
                    }
                }
            }
            res.onSuccess { name -> onResult(true, "已保存到相册 Pictures/Igonso/$name") }
                .onFailure { err -> onResult(false, "保存失败：${err.message ?: err::class.java.simpleName}") }
        }
    }

    /** Shares the currently focused reader page via system share sheet using FileProvider + ClipData preview. */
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
                runCatching {
                    val (ext, mime) = detectImageExtAndMime(file)
                    val shareDir = File(context.cacheDir, "shared_pages").apply { mkdirs() }
                    shareDir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(5)?.forEach { it.delete() }
                    val target = File(shareDir, "igonso_${gid}_p${page}.$ext")
                    file.copyTo(target, overwrite = true)
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target)
                    uri to mime
                }
            }
            prepared.onSuccess { (uri, mime) ->
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newRawUri("", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching {
                    onBeforeStartActivity()
                    context.startActivity(Intent.createChooser(intent, "分享第 $page 页"))
                    onResult(true, "")
                }.onFailure { err ->
                    onResult(false, "无法打开分享面板：${err.message}")
                }
            }.onFailure { err ->
                onResult(false, "准备分享失败：${err.message ?: err::class.java.simpleName}")
            }
        }
    }

    private fun detectImageExtAndMime(file: File): Pair<String, String> {
        val header = ByteArray(16)
        val n = runCatching { file.inputStream().use { it.read(header) } }.getOrDefault(0)
        if (n >= 4) {
            if (header[0] == 0x89.toByte() && header[1] == 0x50.toByte() && header[2] == 0x4E.toByte() && header[3] == 0x47.toByte()) {
                return "png" to "image/png"
            }
            if (header[0] == 0x47.toByte() && header[1] == 0x49.toByte() && header[2] == 0x46.toByte()) {
                return "gif" to "image/gif"
            }
            if (n >= 12 &&
                header[0] == 'R'.code.toByte() && header[1] == 'I'.code.toByte() && header[2] == 'F'.code.toByte() && header[3] == 'F'.code.toByte() &&
                header[8] == 'W'.code.toByte() && header[9] == 'E'.code.toByte() && header[10] == 'B'.code.toByte() && header[11] == 'P'.code.toByte()
            ) {
                return "webp" to "image/webp"
            }
            if (n >= 12 &&
                header[4] == 'f'.code.toByte() && header[5] == 't'.code.toByte() && header[6] == 'y'.code.toByte() && header[7] == 'p'.code.toByte()
            ) {
                val brand = String(header, 8, 4, Charsets.ISO_8859_1).lowercase()
                if (brand == "avif" || brand == "avis") {
                    return "avif" to "image/avif"
                }
            }
        }
        return "jpg" to "image/jpeg"
    }

    private fun cancelStaleVisibleLoadJobs(focusedPage: Int) {
        activeVisibleLoadJobs.entries.toList().forEach { (p, job) ->
            if (kotlin.math.abs(p - focusedPage) > 1) {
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

    private fun updateReaderPageState(gid: Long, sessionGen: Long, pageState: ReaderPageState) {
        if (!readerSessionOpen || readerSessionGen.get() != sessionGen) return
        _reader.update { cur ->
            if (cur.gid != gid) return@update cur
            val nextMap = cur.pages.toMutableMap()
            nextMap[pageState.pageIndex] = pageState
            val maxHeld = if (cur.mode == ReaderMode.WEBTOON) 8 else 5
            while (nextMap.size > maxHeld) {
                val farthest = nextMap.keys
                    .filter { it != pageState.pageIndex && it != cur.currentPage }
                    .maxByOrNull { kotlin.math.abs(it - cur.currentPage) }
                    ?: break
                nextMap.remove(farthest)
            }
            cur.copy(pages = nextMap)
        }
    }

    // ---- Network Lab & 12-Step Deep Dev Test Console actions ----

    fun updateSite(site: EhSite) {
        if (site == EhSite.EX_HENTAI && !_lab.value.authCookie.hasExAccess) {
            _lab.update { it.copy(statusBanner = "尚未获取 ExHentai 里站权限（缺少有效 igneous Cookie），请先在「账号登录」完成验证") }
            return
        }
        val changed = _lab.value.config.site != site
        applyNetworkConfig(_lab.value.config.copy(site = site))
        if (changed) {
            refreshBrowse(clearExisting = true)
        }
    }

    fun updateRoutingMode(mode: EhRoutingMode) = applyNetworkConfig(_lab.value.config.copy(routingMode = mode))

    fun fetchAccountHathPolicy() {
        if (!_lab.value.authCookie.isLoggedIn) return
        scope.launch {
            _lab.update { it.copy(isUpdatingHathPolicy = true, hathPolicyMessage = "正在读取 E 站账号 H@H 策略...") }
            runCatching { engine.apiClient.fetchAccountHathPolicy() }
                .onSuccess { policy ->
                    _lab.update {
                        it.copy(
                            accountHathPolicy = policy,
                            isUpdatingHathPolicy = false,
                            hathPolicyMessage = "当前账号官方策略：${policy.displayName}",
                        )
                    }
                }
                .onFailure { err ->
                    _lab.update {
                        it.copy(
                            isUpdatingHathPolicy = false,
                            hathPolicyMessage = "读取策略失败：${err.message ?: err::class.java.simpleName}",
                        )
                    }
                }
        }
    }

    fun updateAccountHathPolicy(policy: EhHathPolicy) {
        if (!_lab.value.authCookie.isLoggedIn) {
            _lab.update { it.copy(hathPolicyMessage = "请先登录 E-Hentai 账号后再修改官方 H@H 策略") }
            return
        }
        scope.launch {
            _lab.update { it.copy(isUpdatingHathPolicy = true, hathPolicyMessage = "正在同步「${policy.displayName}」到 E 站账号...") }
            runCatching { engine.apiClient.updateAccountHathPolicy(policy) }
                .onSuccess { applied ->
                    engine.transport.hathHealth.clear()
                    _lab.update {
                        it.copy(
                            accountHathPolicy = applied,
                            isUpdatingHathPolicy = false,
                            hathPolicyMessage = "已生效！E 站服务器已切换为「${applied.displayName}」",
                            statusBanner = "E 站官方 H@H 策略已切换为：${applied.displayName}",
                        )
                    }
                }
                .onFailure { err ->
                    _lab.update {
                        it.copy(
                            isUpdatingHathPolicy = false,
                            hathPolicyMessage = "切换失败：${err.message ?: err::class.java.simpleName}",
                        )
                    }
                }
        }
    }

    fun updateDirectOptions(useBuiltinHosts: Boolean, sniBypassEnabled: Boolean) {
        applyNetworkConfig(
            _lab.value.config.copy(useBuiltinHosts = useBuiltinHosts, sniBypassEnabled = sniBypassEnabled)
        )
    }

    fun updateDoh(enabled: Boolean, serverId: String) {
        applyNetworkConfig(_lab.value.config.copy(dohEnabled = enabled, dohServerId = serverId))
    }

    fun updateProxy(type: EhProxyType, host: String, port: Int) {
        val safeHost = host.trim().ifBlank { "127.0.0.1" }
        val safePort = port.coerceIn(1, 65535)
        applyNetworkConfig(_lab.value.config.copy(proxy = EhProxyConfig(type = type, host = safeHost, port = safePort)))
    }

    fun updateCustomHosts(raw: String) {
        val parsed = CustomHostsParser.parse(raw)
        _lab.update { it.copy(customHostsText = raw) }
        applyNetworkConfig(_lab.value.config.copy(customHostIps = parsed))
    }

    fun updatePalette(palette: IgonsoPalette) {
        engine.settings.savePaletteId(palette.id)
        _lab.update { it.copy(palette = palette) }
    }

    fun saveCookieString(raw: String) {
        val parsed = EhAuthCookie.parse(raw)
        engine.updateAuthCookie(parsed)
        val banner = if (parsed.hasExAccess) {
            "Cookie 已保存（含 ExHentai 里站权限，正在验证有效态...）"
        } else if (parsed.isLoggedIn) {
            "Cookie 已保存（正在验证登录态与里站权限...）"
        } else {
            "已清空登录 Cookie（游客模式）"
        }
        _lab.update {
            it.copy(
                cookieInput = parsed.toCookieHeader(),
                authCookie = parsed,
                loginMessage = banner,
                loginError = false,
                statusBanner = banner,
            )
        }
        if (parsed.isLoggedIn) {
            verifyAccountAndExAccess()
        }
    }

    fun loginWithCredentials(username: String, password: String, onSuccess: () -> Unit = {}) {
        scope.launch {
            _lab.update { it.copy(isLoggingIn = true, loginMessage = "正在通过无 SNI 直连登录 E-Hentai...", loginError = false) }
            val result = engine.apiClient.loginWithCredentials(username, password)
            _lab.update {
                it.copy(
                    isLoggingIn = false,
                    authCookie = result.cookie,
                    cookieInput = result.cookie.toCookieHeader(),
                    loginMessage = result.message,
                    loginError = !result.success,
                    statusBanner = result.message,
                )
            }
            if (result.success) {
                onSuccess()
                fetchLiveImageLimits()
                fetchAccountHathPolicy()
                refreshBrowse(clearExisting = true)
            }
        }
    }

    fun loginWithCookieFields(memberId: String, passHash: String, igneous: String) {
        val cleanMember = memberId.trim()
        val prev = engine.cookieJar.authCookie
        // Preserve existing sk/uconfig when updating cookies for the same account
        val cookie = EhAuthCookie(
            memberId = cleanMember,
            passHash = passHash.trim(),
            igneous = igneous.trim(),
            sk = if (prev.memberId == cleanMember) prev.sk else "",
            uconfig = if (prev.memberId == cleanMember) prev.uconfig else "",
        )
        engine.updateAuthCookie(cookie)
        _lab.update {
            it.copy(
                authCookie = cookie,
                cookieInput = cookie.toCookieHeader(),
                loginMessage = "正在验证 Cookie 有效性与里站权限...",
                loginError = false,
            )
        }
        verifyAccountAndExAccess()
    }

    fun verifyAccountAndExAccess() {
        scope.launch {
            _lab.update { it.copy(isLoggingIn = true) }
            val (sessionValid, limits) = runCatching { engine.apiClient.verifyLoggedInSession() }
                .getOrDefault(false to null)
            val enriched = if (sessionValid) {
                runCatching { engine.apiClient.probeExHentaiAccess() }.getOrDefault(engine.cookieJar.authCookie)
            } else {
                engine.cookieJar.authCookie
            }
            val msg = when {
                !enriched.isLoggedIn -> "未检测到登录 Cookie，请输入完整凭据"
                !sessionValid -> "Cookie 已过期或无效（E-Hentai 拒绝了当前凭据），请重新登录"
                enriched.hasExAccess -> "验证成功！已解锁表站 + 里站 (ExHentai)，官方源站兜底已启用"
                else -> "表站登录有效 (ID: ${enriched.memberId})！官方源站兜底已启用（该账号暂未开通里站）"
            }
            _lab.update {
                it.copy(
                    isLoggingIn = false,
                    authCookie = enriched,
                    cookieInput = enriched.toCookieHeader(),
                    imageLimits = limits ?: it.imageLimits,
                    loginMessage = msg,
                    loginError = !sessionValid,
                    statusBanner = msg,
                )
            }
            if (sessionValid) {
                fetchAccountHathPolicy()
                refreshBrowse(clearExisting = true)
            }
        }
    }

    fun logoutAccount() {
        engine.cookieJar.clearAuth()
        engine.apiClient.clearShowkeyCache()
        // Clear Android WebView cookies too so WebLoginScreen doesn't auto-relogin the previous account
        runCatching {
            val cm = CookieManager.getInstance()
            cm.removeAllCookies(null)
            cm.flush()
        }
        val wasEx = _lab.value.config.site == EhSite.EX_HENTAI
        if (wasEx) {
            applyNetworkConfig(_lab.value.config.copy(site = EhSite.E_HENTAI))
        }
        _favorites.value = FavoritesUiState()
        _lab.update {
            it.copy(
                authCookie = EhAuthCookie(),
                cookieInput = "",
                imageLimits = null,
                accountHathPolicy = null,
                hathPolicyMessage = "",
                loginMessage = "已退出登录，当前切换回游客模式",
                loginError = false,
                statusBanner = "已退出登录",
            )
        }
        refreshBrowse(clearExisting = true)
    }

    fun scanDirectIpMatrix(thenRefreshBrowse: Boolean = false) {
        scope.launch {
            _lab.update { it.copy(isScanningMatrix = true, statusBanner = "Step 1: 正在并发扫描 15 个内置直连 IP...") }
            val results = EhDirectMatrixProber.probeAllBuiltinHosts(
                ranker = engine.transport.ipRanker,
                sniLess = _lab.value.config.sniBypassEnabled,
            )
            val reachable = results.count { it.reachable }
            _lab.update {
                it.copy(
                    isScanningMatrix = false,
                    matrixResults = results,
                    statusBanner = "Step 1 完成：$reachable/${results.size} 个直连 IP 可达，已置顶最快 IP",
                )
            }
            if (thenRefreshBrowse) refreshBrowse()
        }
    }

    fun probeSpecificSite(site: EhSite) {
        scope.launch {
            _lab.update { it.copy(isProbing = true, statusBanner = "正在探测 ${site.displayName}...") }
            val result = engine.apiClient.probeControlPlane(targetSite = site)
            _lab.update {
                it.copy(
                    isProbing = false,
                    probeResult = result,
                    ehProbeResult = if (site == EhSite.E_HENTAI) result else it.ehProbeResult,
                    exProbeResult = if (site == EhSite.EX_HENTAI) result else it.exProbeResult,
                    statusBanner = when {
                        result.reachable -> "${site.displayName} 可达：${result.latencyMs}ms，解析 ${result.galleryCountParsed} 本"
                        result.sadPanda -> "${site.displayName} 源站已通 (${result.latencyMs}ms)，Sad Panda 需里站 Cookie"
                        else -> "${site.displayName} 探测失败：${result.error}"
                    },
                )
            }
            refreshLabTelemetry()
        }
    }

    fun runControlPlaneProbe() = probeSpecificSite(_lab.value.config.site)

    fun runBatchCoverAudit() {
        scope.launch {
            _lab.update { it.copy(isTestingCover = true, statusBanner = "Step 4: 正在并发测速 5 张封面...") }
            val audit = executeBatchCoverAudit()
            _lab.update {
                it.copy(
                    isTestingCover = false,
                    coverAudit = audit,
                    statusBanner = "Step 4 封面并发测速：${audit.succeeded}/${audit.attempted} 成功，总 ${audit.totalWallMs}ms，均 ${audit.avgMs}ms",
                )
            }
            refreshLabTelemetry()
        }
    }

    fun runSpriteAudit() {
        scope.launch {
            _lab.update { it.copy(isTestingSprite = true, statusBanner = "Step 5: 正在测试 #gdt 雪碧图下载与切片裁剪...") }
            val audit = executeSpriteAudit()
            _lab.update {
                it.copy(
                    isTestingSprite = false,
                    spriteAudit = audit,
                    statusBanner = if (audit.ok) {
                        "Step 5 雪碧图成功：${audit.bytes / 1024}KB / ${audit.downloadMs}ms，裁 ${audit.croppedCount} 张 (${audit.cropMs}ms) @ ${audit.sheetHost}"
                    } else {
                        "Step 5 雪碧图失败：${audit.error}"
                    },
                )
            }
            refreshLabTelemetry()
        }
    }

    fun runPtokenAudit() {
        scope.launch {
            _lab.update { it.copy(isTestingPtoken = true, statusBanner = "Step 6: 正在测试跨页 ptoken 索引与 showpage 自动提取...") }
            val audit = executePtokenAudit()
            _lab.update {
                it.copy(
                    isTestingPtoken = false,
                    ptokenAudit = audit,
                    statusBanner = "Step 6 跨页 ptoken：${audit.resolvedCount}/${audit.checkedPages.size} 成功 (${audit.elapsedMs}ms)",
                )
            }
            refreshLabTelemetry()
        }
    }

    fun runDohAudit() {
        scope.launch {
            _lab.update { it.copy(isTestingDoh = true, statusBanner = "Step 8: 正在体检全部 DoH 通道...") }
            val probes = EhDohProber.probeAllDohServers()
            _lab.update {
                it.copy(
                    isTestingDoh = false,
                    dohProbes = probes,
                    statusBanner = "Step 8 DoH 体检完成：${probes.count { it.ok }}/${probes.size} 可达",
                )
            }
        }
    }

    fun runNlProtocolAudit() {
        scope.launch {
            _lab.update { it.copy(isTestingNl = true, statusBanner = "Test 9: 正在实测 E 站单 nl vs 累计 nl 换源效果...") }
            val audit = executeNlProtocolAudit()
            _lab.update {
                it.copy(
                    isTestingNl = false,
                    nlAudit = audit,
                    statusBanner = if (audit.ok) {
                        "Test 9 完成：单nl独立节点=${audit.singleUniqueNodes}，累计nl独立节点=${audit.cumulativeUniqueNodes}"
                    } else {
                        "Test 9 失败：${audit.error}"
                    },
                )
            }
            refreshLabTelemetry()
        }
    }

    fun runNewVsPopularAudit() {
        scope.launch {
            _lab.update { it.copy(isTestingNewVsPopular = true, statusBanner = "Test 10: 正在对照压测首页新本 vs 热门经典本...") }
            val audit = executeNewVsPopularAudit()
            _lab.update {
                it.copy(
                    isTestingNewVsPopular = false,
                    newVsPopularAudit = audit,
                    statusBanner = "Test 10 完成：新本=${audit.newGallery?.successCount ?: 0}/5，热门=${audit.popularGallery?.successCount ?: 0}/5",
                )
            }
            refreshLabTelemetry()
        }
    }

    fun runSpriteCdnAudit() {
        scope.launch {
            _lab.update { it.copy(isTestingSpriteCdn = true, statusBanner = "Test 11: 正在抽测 3 本画廊的官方雪碧图 CDN...") }
            val audit = executeSpriteCdnAudit()
            _lab.update {
                it.copy(
                    isTestingSpriteCdn = false,
                    spriteCdnAudit = audit,
                    statusBanner = "Test 11 雪碧图专项：${audit.okCount}/${audit.samples.size} 成功",
                )
            }
            refreshLabTelemetry()
        }
    }

    fun runSimulatedReadingAudit() {
        scope.launch {
            _lab.update { it.copy(isTestingSimReading = true, statusBanner = "Test 12: 正在模拟真人连翻 15 页阅读（每页停留 1.5s）...") }
            val audit = executeSimulatedReadingAudit()
            val hitPct = if (audit.pagesSimulated > 0) audit.instantHitCount * 100 / audit.pagesSimulated else 0
            _lab.update {
                it.copy(
                    isTestingSimReading = false,
                    simReadingAudit = audit,
                    statusBanner = "Test 12 完成：${audit.successCount}/${audit.pagesSimulated}成功 · 0ms瞬切 ${hitPct}% · 体感均等 ${audit.avgPerceivedWaitMs}ms",
                )
            }
            refreshLabTelemetry()
        }
    }

    fun runAdvancedDiagnosticSuite() {
        if (_lab.value.isRunningAdvancedSuite || _lab.value.isRunningFullSuite) return
        scope.launch {
            _lab.update { it.copy(isRunningAdvancedSuite = true, statusBanner = "[Test 9/12] nl 换源协议实效审计...") }
            val nl = executeNlProtocolAudit()
            _lab.update { it.copy(nlAudit = nl, statusBanner = "[Test 10/12] 首页新本 vs 热门经典本对照压测...") }
            val nvp = executeNewVsPopularAudit()
            _lab.update { it.copy(newVsPopularAudit = nvp, statusBanner = "[Test 11/12] 3 本画廊官方雪碧图 CDN 审计...") }
            val sc = executeSpriteCdnAudit()
            _lab.update { it.copy(spriteCdnAudit = sc, statusBanner = "[Test 12/12] 15 页真人模拟阅读体感压测（约 25 秒）...") }
            val sr = executeSimulatedReadingAudit()
            _lab.update {
                it.copy(
                    isRunningAdvancedSuite = false,
                    simReadingAudit = sr,
                    statusBanner = "进阶 4 项 (Test 9-12) 全部完成！点击「复制完整报告」即可包含全部 12 项结果。",
                )
            }
            refreshLabTelemetry()
        }
    }

    fun runFullDevDiagnosticSuite() {
        if (_lab.value.isRunningFullSuite || _lab.value.isRunningAdvancedSuite) return
        scope.launch {
            _lab.update { it.copy(isRunningFullSuite = true, statusBanner = "[1/12] 扫描内置直连 IP 矩阵...") }
            val matrix = EhDirectMatrixProber.probeAllBuiltinHosts(
                ranker = engine.transport.ipRanker,
                sniLess = _lab.value.config.sniBypassEnabled,
            )
            _lab.update { it.copy(matrixResults = matrix, statusBanner = "[2-3/12] 探测表站与里站控制面...") }

            val ehProbe = engine.apiClient.probeControlPlane(EhSite.E_HENTAI)
            val exProbe = engine.apiClient.probeControlPlane(EhSite.EX_HENTAI)
            val prev = engine.transport.config
            _lab.update {
                it.copy(
                    ehProbeResult = ehProbe,
                    exProbeResult = exProbe,
                    probeResult = if (prev.site == EhSite.E_HENTAI) ehProbe else exProbe,
                    statusBanner = "[4/12] 5 张封面并发拉取与解码测速...",
                )
            }

            val coverAudit = executeBatchCoverAudit()
            _lab.update { it.copy(coverAudit = coverAudit, statusBanner = "[5/12] 雪碧图下载与裁剪专项测速...") }

            val spriteAudit = executeSpriteAudit()
            _lab.update { it.copy(spriteAudit = spriteAudit, statusBanner = "[6/12] 跨页 ptoken 索引与 showpage 提取审计...") }

            val ptokenAudit = executePtokenAudit()
            _lab.update { it.copy(ptokenAudit = ptokenAudit, statusBanner = "[7/12] 8 页端到端阅读管线压测...") }

            var benchReport: EhBenchmarkReport? = null
            var benchErr = ""
            try {
                val target = pickSampleGallery(minPages = 8)
                    ?: throw IllegalStateException("未获取到可压测画廊")
                val detail = engine.apiClient.fetchGalleryDetail(target.gid, target.token, 0)
                benchReport = engine.readerPipeline.runBenchmark(detail, maxPages = 8, clearCacheFirst = true)
            } catch (e: Exception) {
                benchErr = e.message ?: e::class.java.simpleName
            }
            _lab.update {
                it.copy(
                    benchmarkReport = benchReport ?: it.benchmarkReport,
                    benchmarkError = benchErr,
                    statusBanner = "[8/12] 全部 DoH 通道体检...",
                )
            }

            val dohProbes = EhDohProber.probeAllDohServers()
            _lab.update { it.copy(dohProbes = dohProbes, statusBanner = "[9/12] nl 换源协议实效审计...") }

            val nl = executeNlProtocolAudit()
            _lab.update { it.copy(nlAudit = nl, statusBanner = "[10/12] 首页新本 vs 热门经典本对照压测...") }

            val nvp = executeNewVsPopularAudit()
            _lab.update { it.copy(newVsPopularAudit = nvp, statusBanner = "[11/12] 3 本画廊官方雪碧图 CDN 审计...") }

            val sc = executeSpriteCdnAudit()
            _lab.update { it.copy(spriteCdnAudit = sc, statusBanner = "[12/12] 15 页真人模拟阅读体感压测（约 25 秒）...") }

            val sr = executeSimulatedReadingAudit()
            _lab.update {
                it.copy(
                    isRunningFullSuite = false,
                    simReadingAudit = sr,
                    statusBanner = "全部 12 项深度体检完成！点「复制完整报告」一次粘贴即可（已精简不截断）。",
                )
            }
            refreshLabTelemetry()
        }
    }

    fun fetchLiveImageLimits() {
        scope.launch {
            _lab.update { it.copy(isFetchingLimits = true, limitsError = "") }
            runCatching { engine.apiClient.fetchImageLimits() }
                .onSuccess { limits ->
                    _lab.update {
                        it.copy(
                            isFetchingLimits = false,
                            imageLimits = limits,
                            limitsError = if (limits == null) "未解析到配额信息（请先登录账号）" else "",
                        )
                    }
                }
                .onFailure { err ->
                    _lab.update {
                        it.copy(
                            isFetchingLimits = false,
                            limitsError = err.message ?: err::class.java.simpleName,
                        )
                    }
                }
        }
    }

    fun runLiveEngineBenchmark() {
        scope.launch {
            _lab.update {
                it.copy(
                    isBenchmarking = true,
                    benchmarkError = "",
                    statusBanner = "Step 7: 正在运行 8 页端到端阅读管线压测...",
                )
            }
            runCatching {
                val target = pickSampleGallery(minPages = 8)
                    ?: throw IllegalStateException("当前线路未获取到可测试画廊")
                val detail = engine.apiClient.fetchGalleryDetail(target.gid, target.token, 0)
                engine.readerPipeline.runBenchmark(detail, maxPages = 8, clearCacheFirst = true)
            }.onSuccess { report ->
                _lab.update {
                    it.copy(
                        isBenchmarking = false,
                        benchmarkReport = report,
                        statusBanner = "压测完成：${report.successCount}/${report.pagesTested} 页成功，P50 ${report.p50PageMs}ms / P90 ${report.p90PageMs}ms，nl×${report.totalNlSwitches}",
                    )
                }
                refreshLabTelemetry()
            }.onFailure { err ->
                _lab.update {
                    it.copy(
                        isBenchmarking = false,
                        benchmarkError = err.message ?: err::class.java.simpleName,
                        statusBanner = "压测失败：${err.message}",
                    )
                }
                refreshLabTelemetry()
            }
        }
    }

    fun buildCopyableDiagnosticReport(filesDir: File? = null): String {
        val state = _lab.value
        val device = "${Build.MANUFACTURER} ${Build.MODEL} / Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
        val crashSummary = filesDir?.let { dir ->
            val f = File(dir, IgonsoApplication.CRASH_LOG_NAME)
            if (f.exists()) f.readText().lines().take(3).joinToString(" | ") else ""
        }.orEmpty()
        return EhDiagnosticReportFormatter.buildMarkdownReport(
            appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            deviceSummary = device,
            config = state.config,
            authCookie = state.authCookie,
            dohCircuitOpen = engine.transport.dohDns.isDohCircuitOpen(),
            matrixResults = state.matrixResults,
            ehProbe = state.ehProbeResult,
            exProbe = state.exProbeResult,
            coverAudit = state.coverAudit,
            spriteAudit = state.spriteAudit,
            ptokenAudit = state.ptokenAudit,
            benchmark = state.benchmarkReport,
            dohProbes = state.dohProbes,
            nlAudit = state.nlAudit,
            newVsPopularAudit = state.newVsPopularAudit,
            spriteCdnAudit = state.spriteCdnAudit,
            simReadingAudit = state.simReadingAudit,
            traces = engine.transport.diagnostics.snapshot(),
            hathNodes = engine.transport.hathHealth.snapshot(),
            cooledClusters = engine.transport.hathHealth.cooledClustersSnapshot(),
            cooledClientIdsCount = engine.transport.hathHealth.activeCooledClientIdsCount(),
            metrics = engine.readerPipeline.metricsSnapshot(),
            lastCrashSummary = crashSummary,
        )
    }

    fun clearDiagnosticLogs() {
        engine.transport.diagnostics.clear()
        _lab.update { it.copy(statusBanner = "已清空网络追踪日志") }
    }

    /** Clears caches asynchronously on Dispatchers.IO so UI thread never stutters. */
    fun clearAllCaches(onDone: (() -> Unit)? = null) {
        cancelAllVisibleLoadJobs()
        engine.readerPipeline.cancelAllPrefetch()
        detailStateCache.clear()
        _reader.update { it.copy(pages = emptyMap()) }
        scope.launch {
            withContext(Dispatchers.IO) {
                engine.clearAllCaches()
                engine.transport.ipRanker.clear()
            }
            refreshLabTelemetry()
            refreshStorageUsage()
            _lab.update { it.copy(statusBanner = "已清理图片缓存、IP 排序与 H@H 节点黑名单") }
            onDone?.invoke()
        }
    }

    fun refreshLabTelemetry() {
        _lab.update {
            it.copy(
                hathNodes = engine.transport.hathHealth.snapshot(),
                pipelineMetrics = engine.readerPipeline.metricsSnapshot(),
            )
        }
    }

    private suspend fun pickSampleGallery(minPages: Int = 1): GallerySummary? {
        val cached = _browse.value.items
        val pool = if (cached.isNotEmpty()) cached else runCatching {
            engine.apiClient.fetchGalleryList(SearchQuery()).items
        }.getOrDefault(emptyList())
        return pool.firstOrNull { it.pages >= minPages } ?: pool.firstOrNull()
    }

    private suspend fun executeBatchCoverAudit(): EhBatchCoverAudit = coroutineScope {
        val list = _browse.value.items.ifEmpty {
            runCatching { engine.apiClient.fetchGalleryList(SearchQuery()).items }.getOrDefault(emptyList())
        }.filter { it.coverUrl.isNotBlank() }.take(5)
        if (list.isEmpty()) {
            return@coroutineScope EhBatchCoverAudit(0, 0, 0, 0, 0, listOf("未获取到可测封面列表"))
        }
        val wallStart = System.nanoTime()
        val results = list.mapIndexed { idx, g ->
            async(Dispatchers.IO) {
                val t0 = System.nanoTime()
                runCatching {
                    val bytes = engine.apiClient.fetchCoverBytes(g.coverUrl)
                    val ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0)
                    Triple(true, bytes.size.toLong(), "C${idx + 1} #${g.gid}: ${bytes.size / 1024}KB / ${ms}ms") to ms
                }.getOrElse { e ->
                    val ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0)
                    Triple(false, 0L, "C${idx + 1} #${g.gid}: ERR ${e.message} (${ms}ms)") to ms
                }
            }
        }.awaitAll()
        val wallMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - wallStart)
        val okCount = results.count { it.first.first }
        val totalBytes = results.sumOf { it.first.second }
        val avgMs = results.map { it.second }.average().toLong()
        EhBatchCoverAudit(
            attempted = list.size,
            succeeded = okCount,
            totalWallMs = wallMs,
            avgMs = avgMs,
            totalBytes = totalBytes,
            details = results.map { it.first.third },
        )
    }

    private suspend fun executeSpriteAudit(): EhSpriteAudit {
        val target = pickSampleGallery(minPages = 4)
            ?: return EhSpriteAudit(false, 0, "", "", false, 0, 0, 0, 0, false, "未获取到画廊")
        var detail = runCatching { engine.apiClient.fetchGalleryDetail(target.gid, target.token, 0) }
            .getOrElse { e ->
                return EhSpriteAudit(false, target.gid, "", "", false, 0, 0, 0, 0, false, "详情拉取失败: ${e.message}")
            }
        var sprites = detail.pageTokens.mapNotNull { it.sprite }.take(4)
        if (sprites.isEmpty()) {
            return EhSpriteAudit(false, target.gid, "", "", false, 0, 0, 0, 0, false, "该画廊未使用雪碧图或未解析到坐标")
        }
        var sheetUrl = sprites.first().sheetUrl
        var sheetHost = sheetUrl.toHttpUrlOrNull()?.host.orEmpty()
        var isHath = EhBuiltinHosts.isHathHost(sheetHost)
        var retried = false

        val t0 = System.nanoTime()
        var bytes = runCatching { engine.apiClient.fetchCoverBytes(sheetUrl) }.getOrNull()
        if (bytes == null || bytes.size <= 64) {
            retried = true
            runCatching { engine.apiClient.fetchGalleryDetail(target.gid, target.token, 0, forceRefresh = true) }.getOrNull()?.let { fresh ->
                detail = fresh
                sprites = fresh.pageTokens.mapNotNull { it.sprite }.take(4)
                sprites.firstOrNull()?.let {
                    sheetUrl = it.sheetUrl
                    sheetHost = sheetUrl.toHttpUrlOrNull()?.host.orEmpty()
                    isHath = EhBuiltinHosts.isHathHost(sheetHost)
                    bytes = runCatching { engine.apiClient.fetchCoverBytes(sheetUrl) }.getOrNull()
                }
            }
        }
        val dlMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0)
        val raw = bytes
        if (raw == null || raw.size <= 64) {
            return EhSpriteAudit(false, target.gid, sheetUrl, sheetHost, isHath, dlMs, 0, 0, 0, retried, "雪碧图下载失败")
        }
        engine.putCoverSheetBytes(sheetUrl, raw)
        val cropStart = System.nanoTime()
        var cropped = 0
        for (sp in sprites) {
            if (engine.loadCoverOrSprite(sp.sheetUrl, sp) != null) cropped++
        }
        val cropMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - cropStart)
        return EhSpriteAudit(
            ok = cropped > 0,
            gid = target.gid,
            sheetUrl = sheetUrl,
            sheetHost = sheetHost,
            isHathHosted = isHath,
            downloadMs = dlMs,
            bytes = raw.size,
            croppedCount = cropped,
            cropMs = cropMs,
            retriedFreshDetail = retried,
            error = if (cropped > 0) "" else "雪碧图解码或裁剪返回空",
        )
    }

    private suspend fun executePtokenAudit(): EhPtokenAudit {
        val target = pickSampleGallery(minPages = 25) ?: pickSampleGallery(minPages = 2)
            ?: return EhPtokenAudit(false, 0, 0, emptyList(), 0, 0, false, listOf("未获取到画廊"))
        val t0 = System.nanoTime()
        val detail = runCatching { engine.apiClient.fetchGalleryDetail(target.gid, target.token, 0) }
            .getOrElse { e ->
                return EhPtokenAudit(false, target.gid, 0, emptyList(), 0, 0, false, listOf("详情失败: ${e.message}"))
            }
        engine.readerPipeline.seedGalleryDetail(detail)
        val total = detail.pages.coerceAtLeast(detail.pageTokens.size).coerceAtLeast(1)
        val stride = detail.previewsPerPage.coerceAtLeast(20)
        val probes = buildList {
            add(1)
            if (total >= stride) add(stride)
            if (total >= stride + 1) add(stride + 1)
            if (total >= stride * 2 + 1) add(stride * 2 + 1)
            if (total > 1 && total !in this) add(total)
        }
        var ok = 0
        var harvested = false
        val lines = mutableListOf<String>()
        for (p in probes) {
            runCatching {
                val tok = engine.readerPipeline.ensurePageToken(detail.gid, detail.token, p)
                if (p == 1) {
                    val meta = engine.readerPipeline.ensureResolvedMeta(detail.gid, detail.token, 1)
                    harvested = meta.nextPagePtoken != null
                }
                ok++
                lines += "P$p -> $tok (OK)"
            }.onFailure { e ->
                lines += "P$p -> ERR: ${e.message}"
            }
        }
        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0)
        return EhPtokenAudit(
            ok = ok == probes.size,
            gid = detail.gid,
            totalPages = total,
            checkedPages = probes,
            resolvedCount = ok,
            elapsedMs = elapsedMs,
            harvestedViaShowpage = harvested,
            details = lines,
        )
    }

    private suspend fun executeNlProtocolAudit(): EhNlProtocolAudit {
        val target = pickSampleGallery(minPages = 4)
            ?: return EhNlProtocolAudit(false, 0, 1, 0, 0, emptyList(), "未获取到测试画廊")
        val detail = runCatching { engine.apiClient.fetchGalleryDetail(target.gid, target.token, 0) }
            .getOrElse { e -> return EhNlProtocolAudit(false, target.gid, 1, 0, 0, emptyList(), e.message.orEmpty()) }
        val p1Tok = detail.pageTokens.firstOrNull { it.pageIndex == 1 }?.ptoken
            ?: return EhNlProtocolAudit(false, target.gid, 1, 0, 0, emptyList(), "缺少 P1 ptoken")

        val hops = mutableListOf<EhNlHopRecord>()
        return try {
            val t0 = System.nanoTime()
            val initSrc = engine.apiClient.resolvePageSource(detail.gid, p1Tok, 1, nlChain = emptyList())
            val initNode = engine.transport.hathHealth.nodeKeyFor(initSrc.imageUrl)
            val initNl = initSrc.reloadNl.orEmpty()
            hops += EhNlHopRecord("INITIAL", emptyList(), initNode, initNl, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0))

            val singleNodes = linkedSetOf(initNode)
            var curNl = initNl
            repeat(3) {
                if (curNl.isBlank()) return@repeat
                val ts = System.nanoTime()
                val res = engine.apiClient.resolvePageSource(detail.gid, p1Tok, 1, nlChain = listOf(curNl))
                val node = engine.transport.hathHealth.nodeKeyFor(res.imageUrl)
                val next = res.reloadNl.orEmpty()
                singleNodes.add(node)
                hops += EhNlHopRecord("SINGLE_NL", listOf(curNl), node, next, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - ts))
                curNl = next
            }

            val cumNodes = linkedSetOf(initNode)
            val chain = linkedSetOf<String>()
            var nextCumNl = initNl
            repeat(3) {
                if (nextCumNl.isBlank()) return@repeat
                chain.add(nextCumNl)
                val ts = System.nanoTime()
                val res = engine.apiClient.resolvePageSource(detail.gid, p1Tok, 1, nlChain = chain.toList())
                val node = engine.transport.hathHealth.nodeKeyFor(res.imageUrl)
                val next = res.reloadNl.orEmpty()
                cumNodes.add(node)
                hops += EhNlHopRecord("CUMULATIVE_NL", chain.toList(), node, next, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - ts))
                nextCumNl = next
            }

            EhNlProtocolAudit(
                ok = true,
                gid = detail.gid,
                pageIndex = 1,
                singleUniqueNodes = singleNodes.size,
                cumulativeUniqueNodes = cumNodes.size,
                hops = hops,
            )
        } catch (e: Exception) {
            EhNlProtocolAudit(false, detail.gid, 1, 0, 0, hops, e.message ?: e::class.java.simpleName)
        }
    }

    private suspend fun executeNewVsPopularAudit(): EhNewVsPopularAudit {
        suspend fun benchOne(label: String, tab: SearchTab): EhGalleryBenchSlice? {
            val list = runCatching { engine.apiClient.fetchGalleryList(SearchQuery(tab = tab)).items }.getOrDefault(emptyList())
            val pick = list.firstOrNull { it.pages >= 5 } ?: list.firstOrNull() ?: return null
            return try {
                val detail = engine.apiClient.fetchGalleryDetail(pick.gid, pick.token, 0)
                val rep = engine.readerPipeline.runBenchmark(detail, maxPages = 5, clearCacheFirst = true)
                val count404 = rep.errors.count { it.contains("404") }
                EhGalleryBenchSlice(
                    label = label,
                    gid = pick.gid,
                    successCount = rep.successCount,
                    totalPages = rep.pagesTested,
                    http404Count = count404,
                    avgMs = rep.avgPageMs,
                    nlSwitches = rep.totalNlSwitches,
                    errorSummary = rep.errors.take(2).joinToString("; "),
                )
            } catch (e: Exception) {
                EhGalleryBenchSlice(label, pick.gid, 0, 5, 0, 0, 0, e.message.orEmpty())
            }
        }
        val newSlice = benchOne("首页新本", SearchTab.FRONT)
        val popSlice = benchOne("热门经典本", SearchTab.POPULAR)
        return EhNewVsPopularAudit(newSlice, popSlice)
    }

    private suspend fun executeSpriteCdnAudit(): EhSpriteCdnAudit {
        val list = _browse.value.items.ifEmpty {
            runCatching { engine.apiClient.fetchGalleryList(SearchQuery()).items }.getOrDefault(emptyList())
        }.take(3)
        val samples = mutableListOf<EhSpriteCdnSample>()
        for (g in list) {
            val detail = runCatching { engine.apiClient.fetchGalleryDetail(g.gid, g.token, 0) }.getOrNull()
            val sprites = detail?.pageTokens?.mapNotNull { it.sprite }?.take(4).orEmpty()
            val sheetUrl = sprites.firstOrNull()?.sheetUrl
            if (sheetUrl.isNullOrBlank()) {
                samples += EhSpriteCdnSample(
                    gid = g.gid,
                    host = "-",
                    isOfficial3Part = false,
                    resolvedIp = "-",
                    blacklisted = false,
                    ok = false,
                    downloadMs = 0,
                    bytes = 0,
                    cropMs = 0,
                    error = "无雪碧图",
                )
                continue
            }
            val host = sheetUrl.toHttpUrlOrNull()?.host.orEmpty()
            val isOfficial3 = EhBuiltinHosts.isOfficialSpriteHathCdn(host)
            val resolvedIp = runCatching {
                withContext(Dispatchers.IO) {
                    engine.transport.dohDns.lookup(host).firstOrNull()?.hostAddress.orEmpty()
                }
            }.getOrDefault("")
            val blacklisted = engine.transport.hathHealth.isCooledDown(sheetUrl)
            var noSniTlsMs: Long? = null
            var withSniTlsMs: Long? = null
            if (isOfficial3 && resolvedIp.isNotBlank() && samples.isEmpty()) {
                val noSniProbe = withContext(Dispatchers.IO) {
                    EhDirectMatrixProber.probeSingleIp(host, resolvedIp, sniLess = true, timeoutMs = 4_000)
                }
                val withSniProbe = withContext(Dispatchers.IO) {
                    EhDirectMatrixProber.probeSingleIp(host, resolvedIp, sniLess = false, timeoutMs = 4_000)
                }
                noSniTlsMs = if (noSniProbe.reachable) noSniProbe.tcpMs + noSniProbe.tlsMs else -1L
                withSniTlsMs = if (withSniProbe.reachable) withSniProbe.tcpMs + withSniProbe.tlsMs else -1L
            }
            val t0 = System.nanoTime()
            val dlRes = runCatching { engine.apiClient.fetchCoverBytes(sheetUrl) }
            val dlMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0)
            val bytes = dlRes.getOrNull()
            if (bytes == null || bytes.size <= 64) {
                val errMsg = dlRes.exceptionOrNull()?.let { "${it::class.java.simpleName}: ${it.message.orEmpty()}" }
                    ?: "下载失败"
                samples += EhSpriteCdnSample(
                    gid = g.gid,
                    host = host,
                    isOfficial3Part = isOfficial3,
                    resolvedIp = resolvedIp,
                    blacklisted = blacklisted,
                    ok = false,
                    downloadMs = dlMs,
                    bytes = 0,
                    cropMs = 0,
                    sniLessTlsMs = noSniTlsMs,
                    withSniTlsMs = withSniTlsMs,
                    error = errMsg,
                )
            } else {
                engine.putCoverSheetBytes(sheetUrl, bytes)
                val tc = System.nanoTime()
                var okCrops = 0
                for (sp in sprites) {
                    if (engine.loadCoverOrSprite(sp.sheetUrl, sp) != null) okCrops++
                }
                val cropMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - tc)
                samples += EhSpriteCdnSample(
                    gid = g.gid,
                    host = host,
                    isOfficial3Part = isOfficial3,
                    resolvedIp = resolvedIp,
                    blacklisted = blacklisted,
                    ok = okCrops > 0,
                    downloadMs = dlMs,
                    bytes = bytes.size,
                    cropMs = cropMs,
                    sniLessTlsMs = noSniTlsMs,
                    withSniTlsMs = withSniTlsMs,
                )
            }
        }
        return EhSpriteCdnAudit(samples)
    }

    private suspend fun executeSimulatedReadingAudit(): EhSimulatedReadingAudit {
        val popList = runCatching { engine.apiClient.fetchGalleryList(SearchQuery(tab = SearchTab.POPULAR)).items }
            .getOrDefault(emptyList())
        val pick = popList.firstOrNull { it.pages >= 15 }
            ?: _browse.value.items.firstOrNull { it.pages >= 15 }
            ?: popList.firstOrNull()
            ?: return EhSimulatedReadingAudit(0, 0, 0, 0, 0, 0, 0, 0, listOf("未找到>=15页画廊"))

        val detail = runCatching { engine.apiClient.fetchGalleryDetail(pick.gid, pick.token, 0) }
            .getOrElse { e ->
                return EhSimulatedReadingAudit(pick.gid, 0, 0, 0, 0, 0, 0, 0, listOf("详情失败: ${e.message}"))
            }
        val count = minOf(15, detail.pages.coerceAtLeast(detail.pageTokens.size)).coerceAtLeast(1)
        // Clear ONLY this benchmark gallery's cache instead of wiping the entire app cache!
        withContext(Dispatchers.IO) { engine.clearReaderCacheForGallery(detail.gid) }
        engine.readerPipeline.seedGalleryDetail(detail)

        val waitTimes = mutableListOf<Long>()
        val errors = mutableListOf<String>()
        var instantHits = 0
        var totalNl = 0
        for (p in 1..count) {
            val tStart = System.nanoTime()
            engine.readerPipeline.onPageFocused(detail.gid, detail.token, p, detail.pages)
            val ramHit = engine.getCachedPageMedia(detail.gid, p)
            if (ramHit != null) {
                val wait = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - tStart)
                waitTimes += wait
                if (wait <= 50L) instantHits++
            } else {
                runCatching {
                    val res = engine.readerPipeline.loadVisiblePage(detail.gid, detail.token, p)
                    engine.decodeReaderMedia(detail.gid, p, res.file)
                    totalNl += res.nlSwitchCount
                    val wait = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - tStart)
                    waitTimes += wait
                    if (wait <= 50L) instantHits++
                }.onFailure { e ->
                    errors += "P$p: ${e.message ?: e::class.java.simpleName}"
                }
            }
            if (p < count) delay(1_500L)
        }
        val rt = Runtime.getRuntime()
        val heapMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)
        return EhSimulatedReadingAudit(
            gid = detail.gid,
            pagesSimulated = count,
            successCount = waitTimes.size,
            instantHitCount = instantHits,
            avgPerceivedWaitMs = if (waitTimes.isEmpty()) 0L else waitTimes.average().toLong(),
            maxPerceivedWaitMs = waitTimes.maxOrNull() ?: 0L,
            heapUsedMb = heapMb,
            totalNlSwitches = totalNl,
            errors = errors,
        )
    }

    private fun applyNetworkConfig(config: EhNetworkConfig) {
        engine.updateNetworkConfig(config)
        _lab.update { it.copy(config = config, statusBanner = "网络配置已即时生效") }
        _browse.update { it.copy(site = config.site) }
    }
}
