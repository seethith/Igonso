package com.igonso.app.ui.viewmodel

import android.content.Context
import android.net.Uri
import com.igonso.app.data.AppUpdateState
import com.igonso.app.data.CustomHostsParser
import com.igonso.app.data.DownloadGalleryTask
import com.igonso.app.data.IgonsoEngine
import com.igonso.app.data.IgonsoUiPrefs
import com.igonso.app.data.PageBookmark
import com.igonso.app.data.QuickSearchBookmark
import com.igonso.app.data.ReadHistoryEntry
import com.igonso.app.data.StorageUsageStats
import com.igonso.app.data.WebDavConfig
import com.igonso.app.ui.theme.IgonsoPalette
import com.igonso.app.ui.viewmodel.delegate.BrowseSearchDelegate
import com.igonso.app.ui.viewmodel.delegate.DetailDelegate
import com.igonso.app.ui.viewmodel.delegate.DiagnosticsDelegate
import com.igonso.app.ui.viewmodel.delegate.LibraryAccountDelegate
import com.igonso.app.ui.viewmodel.delegate.ReaderDelegate
import com.igonso.eh.model.EhCategory
import com.igonso.eh.model.EhHathPolicy
import com.igonso.eh.model.EhImageResampleSize
import com.igonso.eh.model.EhMyTagEntry
import com.igonso.eh.model.EhProxyType
import com.igonso.eh.model.EhRoutingMode
import com.igonso.eh.model.EhSite
import com.igonso.eh.model.FavoritesSortOrder
import com.igonso.eh.model.GalleryDetail
import com.igonso.eh.model.GallerySummary
import com.igonso.eh.model.SearchTab
import com.igonso.eh.model.ToplistPeriod
import com.igonso.eh.network.EhTraceEvent
import com.igonso.eh.tags.EhTagSuggestion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

/**
 * Thin facade coordinating modular domain delegates ([BrowseSearchDelegate], [DetailDelegate],
 * [ReaderDelegate], [LibraryAccountDelegate], [DiagnosticsDelegate]).
 * Keeps all Screen bindings stable while isolating business logic into focused, maintainable units.
 */
class IgonsoController(val engine: IgonsoEngine) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val traceEvents: StateFlow<List<EhTraceEvent>> = engine.transport.diagnostics.events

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

    private lateinit var browseDelegate: BrowseSearchDelegate
    private lateinit var detailDelegate: DetailDelegate
    private lateinit var readerDelegate: ReaderDelegate
    private lateinit var libraryAccountDelegate: LibraryAccountDelegate
    private lateinit var diagnosticsDelegate: DiagnosticsDelegate

    init {
        browseDelegate = BrowseSearchDelegate(
            engine = engine,
            scope = scope,
            isLoggedIn = { _lab.value.authCookie.isLoggedIn },
            uiPrefsProvider = { libraryAccountDelegate.uiPrefs.value },
            onUpdateUiPrefs = { libraryAccountDelegate.updateUiPrefs(it) },
        )

        detailDelegate = DetailDelegate(
            engine = engine,
            scope = scope,
            isLoggedIn = { _lab.value.authCookie.isLoggedIn },
            favoriteFoldersProvider = { libraryAccountDelegate.favorites.value.folders },
            onFavoriteSynced = { gid, favcat ->
                readerDelegate.syncFavoriteSlot(gid, favcat)
                browseDelegate.syncFavoriteSlot(gid, favcat)
                libraryAccountDelegate.syncFavoriteSlotChange(gid, favcat)
            },
        )

        readerDelegate = ReaderDelegate(
            engine = engine,
            scope = scope,
            uiPrefsProvider = { libraryAccountDelegate.uiPrefs.value },
            isLowQuotaProvider = { _lab.value.imageLimits?.isLowQuota == true },
            detailFallbackCoverProvider = { gid ->
                detailDelegate.detail.value.takeIf { it.requestedGid == gid }?.fallbackCoverUrl.orEmpty()
            },
            detailCachedFavoriteProvider = { gid -> detailDelegate.cachedFavoriteSlot(gid) },
            onUpdateDefaultReaderMode = { mode ->
                val cur = libraryAccountDelegate.uiPrefs.value
                if (cur.readerModeName != mode.name) {
                    libraryAccountDelegate.updateUiPrefs(cur.copy(readerModeName = mode.name))
                }
            },
            onHistoryUpdated = { list -> libraryAccountDelegate.setReadHistory(list) },
            onProgressChanged = { gid, page -> detailDelegate.syncSavedProgress(gid, page) },
            onBookmarksUpdated = { list -> libraryAccountDelegate.setPageBookmarks(list) },
            onSearchByImageBytes = { bytes, name -> browseDelegate.searchByImageBytes(bytes = bytes, fileName = name) },
            onRefreshTelemetry = { diagnosticsDelegate.refreshLabTelemetry() },
        )

        libraryAccountDelegate = LibraryAccountDelegate(
            engine = engine,
            scope = scope,
            _lab = _lab,
            onSyncBrowseSite = { site -> browseDelegate.syncSite(site) },
            onRefreshBrowse = { clear -> browseDelegate.refreshBrowse(clearExisting = clear) },
            onReloadSearchHistory = { browseDelegate.reloadSearchHistory() },
            onSyncDefaultReaderMode = { mode -> readerDelegate.syncDefaultMode(mode) },
            onClearReaderLoadedPages = { readerDelegate.clearLoadedPages() },
            onDetailActionBanner = { gid, msg -> detailDelegate.setActionBanner(gid, msg) },
            onClearDetailCache = { detailDelegate.clearCache() },
            onOpenOnlineReader = { detail, page -> readerDelegate.openReader(detail, page) },
            onOpenOfflineReader = { task, page -> readerDelegate.openOfflineReader(task, page) },
            onFiltersChanged = { browseDelegate.reapplyCurrentFilters() },
        )

        diagnosticsDelegate = DiagnosticsDelegate(
            engine = engine,
            scope = scope,
            _lab = _lab,
            browseItemsProvider = { browseDelegate.browse.value.items },
            onRefreshBrowse = { browseDelegate.refreshBrowse() },
            onClearAllCachesBeforeDisk = {
                readerDelegate.clearLoadedPages()
                detailDelegate.clearCache()
            },
            onRefreshStorageUsage = { libraryAccountDelegate.refreshStorageUsage() },
        )

        browseDelegate.hydrateColdStartSnapshot()

        engine.onAuthCookieSynced = { updated ->
            scope.launch(Dispatchers.Main.immediate) {
                _lab.update { it.copy(authCookie = updated, cookieInput = updated.toCookieHeader()) }
            }
        }
        engine.onPrefetchedPageReady = { gid, pageIndex, media ->
            readerDelegate.onPrefetchedPageReady(gid, pageIndex, media)
        }
        engine.onPageDimensionsResolved = { gid, pageIndex, width, height ->
            readerDelegate.onPageDimensionsResolved(gid, pageIndex, width, height)
        }
        engine.onQuotaOrBanTriggered = { msg ->
            scope.launch(Dispatchers.Main.immediate) {
                _lab.update { it.copy(statusBanner = msg) }
            }
        }
    }

    // ---- Exposed StateFlows ----
    val uiPrefs: StateFlow<IgonsoUiPrefs> get() = libraryAccountDelegate.uiPrefs
    val downloadTasks: StateFlow<List<DownloadGalleryTask>> get() = libraryAccountDelegate.downloadTasks
    val cbzExportProgress: StateFlow<CbzExportProgress?> get() = libraryAccountDelegate.cbzExportProgress
    val tagDbCount: StateFlow<Int> get() = libraryAccountDelegate.tagDbCount
    val tagDbSyncing: StateFlow<Boolean> get() = libraryAccountDelegate.tagDbSyncing
    val tagDbMessage: StateFlow<String> get() = libraryAccountDelegate.tagDbMessage
    val readHistory: StateFlow<List<ReadHistoryEntry>> get() = libraryAccountDelegate.readHistory
    val pageBookmarks: StateFlow<List<PageBookmark>> get() = libraryAccountDelegate.pageBookmarks
    val quickSearchBookmarks: StateFlow<List<QuickSearchBookmark>> get() = libraryAccountDelegate.quickSearchBookmarks
    val storageUsage: StateFlow<StorageUsageStats?> get() = libraryAccountDelegate.storageUsage
    val isImportingCbz: StateFlow<Boolean> get() = libraryAccountDelegate.isImportingCbz
    val searchHistory: StateFlow<List<String>> get() = browseDelegate.searchHistory
    val favorites: StateFlow<FavoritesUiState> get() = libraryAccountDelegate.favorites
    val watched: StateFlow<WatchedUiState> get() = libraryAccountDelegate.watched
    val myTags: StateFlow<MyTagsUiState> get() = libraryAccountDelegate.myTags
    val webDavConfig: StateFlow<WebDavConfig> get() = libraryAccountDelegate.webDavConfig
    val webDavSyncing: StateFlow<Boolean> get() = libraryAccountDelegate.webDavSyncing
    val updateState: StateFlow<AppUpdateState> get() = libraryAccountDelegate.updateState
    val browse: StateFlow<BrowseUiState> get() = browseDelegate.browse
    val detail: StateFlow<DetailUiState> get() = detailDelegate.detail
    val reader: StateFlow<ReaderUiState> get() = readerDelegate.reader

    fun dispose() {
        engine.onPrefetchedPageReady = null
        engine.onPageDimensionsResolved = null
        engine.onAuthCookieSynced = null
        engine.onQuotaOrBanTriggered = null
        readerDelegate.dispose()
        engine.settings.flushPendingWrites(sync = false)
        scope.cancel()
    }

    // ---- Browse & Search ----
    fun refreshBrowse(clearExisting: Boolean = false) = browseDelegate.refreshBrowse(clearExisting)
    fun loadMoreBrowse() = browseDelegate.loadMoreBrowse()
    fun selectTab(tab: SearchTab) = browseDelegate.selectTab(tab)
    fun selectToplistPeriod(period: ToplistPeriod) = browseDelegate.selectToplistPeriod(period)
    fun clearKeyword() = browseDelegate.clearKeyword()
    fun resetAllFilters() = browseDelegate.resetAllFilters()
    fun applyDateJump(jump: String?, range: Int?) = browseDelegate.applyDateJump(jump, range)
    fun clearDateJump() = browseDelegate.clearDateJump()
    fun applyQuickSearchBookmark(bm: QuickSearchBookmark) = browseDelegate.applyQuickSearchBookmark(bm)
    fun applyQuickFilters(
        categories: Set<EhCategory>,
        minRating: Int,
        minPages: Int,
        maxPages: Int,
        showExpunged: Boolean,
        onlyChinese: Boolean,
        hideAi: Boolean,
    ) = browseDelegate.applyQuickFilters(categories, minRating, minPages, maxPages, showExpunged, onlyChinese, hideAi)

    fun submitSearch(
        keyword: String,
        categories: Set<EhCategory> = browse.value.selectedCategories,
        minRating: Int = browse.value.minRating,
        minPages: Int = browse.value.minPages,
        maxPages: Int = browse.value.maxPages,
        showExpunged: Boolean = browse.value.showExpunged,
    ) = browseDelegate.submitSearch(keyword, categories, minRating, minPages, maxPages, showExpunged)

    fun searchByImageBytes(
        bytes: ByteArray,
        fileName: String = "lookup.jpg",
        useSimilarity: Boolean = true,
        coversOnly: Boolean = false,
        showExpunged: Boolean = false,
    ) = browseDelegate.searchByImageBytes(bytes, fileName, useSimilarity, coversOnly, showExpunged)

    fun clearSearchHistory() = browseDelegate.clearSearchHistory()
    fun recordSearchHistory(query: String) = browseDelegate.recordSearchHistory(query)
    fun updateKeyword(text: String) = browseDelegate.updateKeyword(text)
    fun applyTagSuggestion(suggestion: EhTagSuggestion, exclude: Boolean = false) =
        browseDelegate.applyTagSuggestion(suggestion, exclude)
    fun toggleCategory(category: EhCategory) = browseDelegate.toggleCategory(category)

    // ---- Detail ----
    fun clearDetailActionBanner() = detailDelegate.clearDetailActionBanner()
    fun openGalleryDetail(
        gid: Long,
        token: String,
        fallbackCoverUrl: String = "",
        forceRefresh: Boolean = false,
    ) = detailDelegate.openGalleryDetail(gid, token, fallbackCoverUrl, forceRefresh)
    fun loadMoreDetailPreviews() = detailDelegate.loadMoreDetailPreviews()
    fun loadGalleryTorrents() = detailDelegate.loadGalleryTorrents()
    fun loadCurrentFavoriteNote() = detailDelegate.loadCurrentFavoriteNote()
    fun updateGalleryFavorite(favcat: Int?, note: String = "") = detailDelegate.updateGalleryFavorite(favcat, note)
    fun updateGalleryFavorite(
        gid: Long,
        token: String,
        favcat: Int?,
        note: String = "",
        onResult: ((Boolean, String) -> Unit)? = null,
    ) = detailDelegate.updateGalleryFavorite(gid, token, favcat, note, onResult)
    fun rateCurrentGallery(stars: Float) = detailDelegate.rateCurrentGallery(stars)
    fun postGalleryComment(text: String, onSuccess: () -> Unit = {}) = detailDelegate.postGalleryComment(text, onSuccess)
    fun voteGalleryComment(commentId: Long, vote: Int) = detailDelegate.voteGalleryComment(commentId, vote)

    // ---- Reader ----
    fun openReader(detail: GalleryDetail, startPage: Int = 1) = readerDelegate.openReader(detail, startPage)
    fun openOfflineReader(task: DownloadGalleryTask, startPage: Int = 1) = readerDelegate.openOfflineReader(task, startPage)
    suspend fun restoreReaderSession(gid: Long, token: String, savedPage: Int, preferOffline: Boolean): Boolean =
        readerDelegate.restoreReaderSession(gid, token, savedPage, preferOffline)
    fun onReaderExited() = readerDelegate.onReaderExited()
    fun consumeJumpToPageEvent(nonce: Long) = readerDelegate.consumeJumpToPageEvent(nonce)
    fun setReaderMode(mode: ReaderMode) = readerDelegate.setReaderMode(mode)
    fun toggleReaderMode() = readerDelegate.toggleReaderMode()
    fun setReaderHudVisible(visible: Boolean) = readerDelegate.setReaderHudVisible(visible)
    fun toggleReaderHud() = readerDelegate.toggleReaderHud()
    fun jumpToReaderPage(pageIndex: Int) = readerDelegate.jumpToReaderPage(pageIndex)
    fun dismissDirectOptimizationHint() = readerDelegate.dismissDirectOptimizationHint()
    fun applyDirectOptimizationPreset(onResult: (Boolean, String) -> Unit) =
        readerDelegate.applyDirectOptimizationPreset(
            onPolicyApplied = { policy, size ->
                _lab.update { it.copy(accountHathPolicy = policy, accountResampleSize = size) }
            },
            onResult = onResult,
        )
    fun refreshReaderPageTokens() = readerDelegate.refreshReaderPageTokens()
    fun enqueueDownloadForCurrentReader(onResult: (Boolean, String) -> Unit = { _, _ -> }) {
        val r = reader.value
        if (r.gid <= 0L || r.token.isBlank()) {
            onResult(false, "当前画廊无法离线下载")
            return
        }
        val existingDetail = detail.value.detail?.takeIf { it.gid == r.gid }
        if (existingDetail != null) {
            enqueueDownload(existingDetail)
            onResult(true, "已加入离线下载队列（${existingDetail.pages} 页）")
            return
        }
        scope.launch {
            runCatching { engine.apiClient.fetchGalleryDetail(r.gid, r.token, previewPage = 0) }
                .onSuccess { d ->
                    enqueueDownload(d)
                    onResult(true, "已加入离线下载队列（${d.pages} 页）")
                }
                .onFailure { err ->
                    onResult(false, "加入下载失败：${err.message ?: err::class.java.simpleName}")
                }
        }
    }
    fun onReaderPageFocused(pageIndex: Int) = readerDelegate.onReaderPageFocused(pageIndex)
    fun ensureReaderPageLoaded(pageIndex: Int, forceNlReload: Boolean = false) =
        readerDelegate.ensureReaderPageLoaded(pageIndex, forceNlReload)
    fun loadOriginReaderPage(pageIndex: Int, onResult: (Boolean, String) -> Unit = { _, _ -> }) =
        readerDelegate.loadOriginReaderPage(pageIndex, onResult)
    fun goToReaderPage(pageIndex: Int, forceNlReload: Boolean = false) =
        readerDelegate.goToReaderPage(pageIndex, forceNlReload)
    fun toggleReaderPageBookmark(pageIndex: Int): Boolean = readerDelegate.toggleReaderPageBookmark(pageIndex)
    fun searchByReaderPage(pageIndex: Int, onSearchStarted: () -> Unit, onError: (String) -> Unit) =
        readerDelegate.searchByReaderPage(pageIndex, onSearchStarted, onError)
    fun prepareReaderPageReverseSearch(pageIndex: Int, onReady: (ByteArray, String) -> Unit, onError: (String) -> Unit) =
        readerDelegate.prepareReaderPageReverseSearch(pageIndex, onReady, onError)
    fun saveCurrentPageToGallery(context: Context, onResult: (Boolean, String) -> Unit) =
        readerDelegate.saveCurrentPageToGallery(context, onResult)
    fun shareCurrentPage(
        context: Context,
        onBeforeStartActivity: () -> Unit = {},
        onResult: (Boolean, String) -> Unit,
    ) = readerDelegate.shareCurrentPage(context, onBeforeStartActivity, onResult)

    // ---- Favorites, Downloads, Bookmarks, History & Storage ----
    fun refreshFavorites(
        slot: Int? = favorites.value.selectedSlot,
        keyword: String = favorites.value.keyword,
        clearExisting: Boolean = false,
    ) = libraryAccountDelegate.refreshFavorites(slot, keyword, clearExisting)
    fun setFavoritesSortOrder(sortOrder: FavoritesSortOrder) = libraryAccountDelegate.setFavoritesSortOrder(sortOrder)
    fun refreshWatched(clearExisting: Boolean = false) = libraryAccountDelegate.refreshWatched(clearExisting)
    fun loadMoreWatched() = libraryAccountDelegate.loadMoreWatched()
    fun loadMyTags(forceRefresh: Boolean = false) = libraryAccountDelegate.loadMyTags(forceRefresh)
    fun addCloudMyTag(rawTag: String, watched: Boolean, hidden: Boolean, onResult: (Boolean, String) -> Unit = { _, _ -> }) =
        libraryAccountDelegate.addCloudMyTag(rawTag, watched, hidden, onResult)
    fun toggleCloudMyTag(entry: EhMyTagEntry, watched: Boolean, hidden: Boolean, onResult: (Boolean, String) -> Unit = { _, _ -> }) =
        libraryAccountDelegate.toggleCloudMyTag(entry, watched, hidden, onResult)
    fun deleteCloudMyTag(tagId: Long, onResult: (Boolean, String) -> Unit = { _, _ -> }) =
        libraryAccountDelegate.deleteCloudMyTag(tagId, onResult)
    fun batchUpdateFavorites(gids: List<Long>, targetFavcat: Int?, onResult: (Boolean, String) -> Unit = { _, _ -> }) =
        libraryAccountDelegate.batchUpdateFavorites(gids, targetFavcat, onResult)
    fun batchEnqueueDownloads(galleries: List<GallerySummary>, onResult: (Boolean, String) -> Unit = { _, _ -> }) =
        libraryAccountDelegate.batchEnqueueDownloads(galleries, onResult)
    fun batchPauseDownloads(gids: Collection<Long>) = libraryAccountDelegate.batchPauseDownloads(gids)
    fun batchResumeDownloads(gids: Collection<Long>) = libraryAccountDelegate.batchResumeDownloads(gids)
    fun batchDeleteDownloads(gids: Collection<Long>) = libraryAccountDelegate.batchDeleteDownloads(gids)
    fun saveWebDavConfig(config: WebDavConfig) = libraryAccountDelegate.saveWebDavConfig(config)
    fun testWebDavConnection(config: WebDavConfig, onResult: (Boolean, String) -> Unit) =
        libraryAccountDelegate.testWebDavConnection(config, onResult)
    fun syncWebDavTwoWay(config: WebDavConfig = webDavConfig.value, onResult: (Boolean, String) -> Unit = { _, _ -> }) =
        libraryAccountDelegate.syncWebDavTwoWay(config, onResult)
    fun saveQuickSearchBookmark(bookmark: QuickSearchBookmark) = libraryAccountDelegate.saveQuickSearchBookmark(bookmark)
    fun updateQuickSearchBookmark(bookmark: QuickSearchBookmark) = libraryAccountDelegate.updateQuickSearchBookmark(bookmark)
    fun renameQuickSearchBookmark(id: String, newName: String) = libraryAccountDelegate.renameQuickSearchBookmark(id, newName)
    fun pinQuickSearchBookmarkToTop(id: String) = libraryAccountDelegate.pinQuickSearchBookmarkToTop(id)
    fun moveQuickSearchBookmark(id: String, delta: Int) = libraryAccountDelegate.moveQuickSearchBookmark(id, delta)
    fun removeQuickSearchBookmark(id: String) = libraryAccountDelegate.removeQuickSearchBookmark(id)
    fun clearQuickSearchBookmarks() = libraryAccountDelegate.clearQuickSearchBookmarks()
    fun loadMoreFavorites() = libraryAccountDelegate.loadMoreFavorites()
    fun enqueueDownload(detail: GalleryDetail) = libraryAccountDelegate.enqueueDownload(detail)
    fun pauseDownload(gid: Long) = libraryAccountDelegate.pauseDownload(gid)
    fun resumeDownload(gid: Long) = libraryAccountDelegate.resumeDownload(gid)
    fun deleteDownload(gid: Long) = libraryAccountDelegate.deleteDownload(gid)
    fun pauseAllDownloads() = libraryAccountDelegate.pauseAllDownloads()
    fun resumeAllDownloads() = libraryAccountDelegate.resumeAllDownloads()
    fun importLocalCbzAsync(context: Context, uri: Uri, onComplete: (Result<DownloadGalleryTask>) -> Unit) =
        libraryAccountDelegate.importLocalCbzAsync(context, uri, onComplete)
    fun exportCbzAsync(context: Context, task: DownloadGalleryTask, uri: Uri, onComplete: (Result<Int>) -> Unit) =
        libraryAccountDelegate.exportCbzAsync(context, task, uri, onComplete)
    fun removePageBookmark(gid: Long, pageIndex: Int) = libraryAccountDelegate.removePageBookmark(gid, pageIndex)
    fun clearPageBookmarks() = libraryAccountDelegate.clearPageBookmarks()
    fun openBookmarkDirectly(
        bookmark: PageBookmark,
        onOpenReaderRoute: () -> Unit,
        onOpenDetailFallback: (Long, String, String) -> Unit,
    ) = libraryAccountDelegate.openBookmarkDirectly(bookmark, onOpenReaderRoute, onOpenDetailFallback)
    fun openSinglePageDeepLink(
        gid: Long,
        ptoken: String,
        pageIndex: Int,
        onOpenReaderRoute: () -> Unit,
        onError: (String) -> Unit,
    ) = libraryAccountDelegate.openSinglePageDeepLink(gid, ptoken, pageIndex, onOpenReaderRoute, onError)
    fun removeReadHistory(gid: Long) = libraryAccountDelegate.removeReadHistory(gid)
    fun clearReadHistory() = libraryAccountDelegate.clearReadHistory()
    fun readProgressFor(gid: Long): Int? = libraryAccountDelegate.readProgressFor(gid)
    fun refreshStorageUsage() = libraryAccountDelegate.refreshStorageUsage()
    fun clearCoverCacheOnly(onDone: (() -> Unit)? = null) = libraryAccountDelegate.clearCoverCacheOnly(onDone)
    fun clearReaderPageCacheOnly(onDone: (() -> Unit)? = null) = libraryAccountDelegate.clearReaderPageCacheOnly(onDone)

    // ---- Account, Prefs & Network Config ----
    fun checkAppUpdate(silent: Boolean = false) = libraryAccountDelegate.checkAppUpdate(silent)
    fun updateUiPrefs(next: IgonsoUiPrefs) = libraryAccountDelegate.updateUiPrefs(next)
    fun addBlockedTag(rawTag: String) = libraryAccountDelegate.addBlockedTag(rawTag)
    fun removeBlockedTag(tag: String) = libraryAccountDelegate.removeBlockedTag(tag)
    fun syncBlockedTagsToCloudMyTags(
        onProgress: (String) -> Unit = {},
        onResult: (Boolean, String) -> Unit,
    ) = libraryAccountDelegate.syncBlockedTagsToCloudMyTags(onProgress, onResult)
    fun addCommentFilterKeyword(keyword: String) = libraryAccountDelegate.addCommentFilterKeyword(keyword)
    fun removeCommentFilterKeyword(keyword: String) = libraryAccountDelegate.removeCommentFilterKeyword(keyword)
    fun refreshTagDbCount() = libraryAccountDelegate.refreshTagDbCount()
    fun syncTagDatabaseOnline() = libraryAccountDelegate.syncTagDatabaseOnline()
    fun exportBackupJson(includeCookies: Boolean): String = libraryAccountDelegate.exportBackupJson(includeCookies)
    fun importBackupJsonAsync(rawJson: String, onDone: (Result<String>) -> Unit) =
        libraryAccountDelegate.importBackupJsonAsync(rawJson, onDone)
    fun updateSite(site: EhSite) = libraryAccountDelegate.updateSite(site)
    fun updateRoutingMode(mode: EhRoutingMode) = libraryAccountDelegate.updateRoutingMode(mode)
    fun fetchAccountHathPolicy() = libraryAccountDelegate.fetchAccountHathPolicy()
    fun updateAccountHathPolicy(policy: EhHathPolicy) = libraryAccountDelegate.updateAccountHathPolicy(policy)
    fun updateAccountResampleSize(size: EhImageResampleSize) = libraryAccountDelegate.updateAccountResampleSize(size)
    fun updateDirectOptions(useBuiltinHosts: Boolean, sniBypassEnabled: Boolean) =
        libraryAccountDelegate.updateDirectOptions(useBuiltinHosts, sniBypassEnabled)
    fun updateDoh(enabled: Boolean, serverId: String) = libraryAccountDelegate.updateDoh(enabled, serverId)
    fun updateProxy(type: EhProxyType, host: String, port: Int) = libraryAccountDelegate.updateProxy(type, host, port)
    fun updateCustomHosts(raw: String) = libraryAccountDelegate.updateCustomHosts(raw)
    fun updatePalette(palette: IgonsoPalette) = libraryAccountDelegate.updatePalette(palette)
    fun saveCookieString(raw: String) = libraryAccountDelegate.saveCookieString(raw)
    fun loginWithCredentials(username: String, password: String, onSuccess: () -> Unit = {}) =
        libraryAccountDelegate.loginWithCredentials(username, password, onSuccess)
    fun loginWithCookieFields(memberId: String, passHash: String, igneous: String) =
        libraryAccountDelegate.loginWithCookieFields(memberId, passHash, igneous)
    fun verifyAccountAndExAccess() = libraryAccountDelegate.verifyAccountAndExAccess()
    fun logoutAccount() = libraryAccountDelegate.logoutAccount()
    fun fetchLiveImageLimits() = libraryAccountDelegate.fetchLiveImageLimits()

    // ---- Diagnostics & Benchmarks ----
    fun scanDirectIpMatrix(thenRefreshBrowse: Boolean = false) = diagnosticsDelegate.scanDirectIpMatrix(thenRefreshBrowse)
    fun probeSpecificSite(site: EhSite) = diagnosticsDelegate.probeSpecificSite(site)
    fun runControlPlaneProbe() = diagnosticsDelegate.runControlPlaneProbe()
    fun runBatchCoverAudit() = diagnosticsDelegate.runBatchCoverAudit()
    fun runSpriteAudit() = diagnosticsDelegate.runSpriteAudit()
    fun runPtokenAudit() = diagnosticsDelegate.runPtokenAudit()
    fun runDohAudit() = diagnosticsDelegate.runDohAudit()
    fun runNlProtocolAudit() = diagnosticsDelegate.runNlProtocolAudit()
    fun runNewVsPopularAudit() = diagnosticsDelegate.runNewVsPopularAudit()
    fun runSpriteCdnAudit() = diagnosticsDelegate.runSpriteCdnAudit()
    fun runSimulatedReadingAudit() = diagnosticsDelegate.runSimulatedReadingAudit()
    fun runAdvancedDiagnosticSuite() = diagnosticsDelegate.runAdvancedDiagnosticSuite()
    fun runFullDevDiagnosticSuite() = diagnosticsDelegate.runFullDevDiagnosticSuite()
    fun runLiveEngineBenchmark() = diagnosticsDelegate.runLiveEngineBenchmark()
    fun buildCopyableDiagnosticReport(filesDir: File? = null): String =
        diagnosticsDelegate.buildCopyableDiagnosticReport(filesDir)
    fun clearDiagnosticLogs() = diagnosticsDelegate.clearDiagnosticLogs()
    fun resetHathNodeHealth() = diagnosticsDelegate.resetHathNodeHealth()
    fun clearAllCaches(onDone: (() -> Unit)? = null) = diagnosticsDelegate.clearAllCaches(onDone)
    fun refreshLabTelemetry() = diagnosticsDelegate.refreshLabTelemetry()
}
