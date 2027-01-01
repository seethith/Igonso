package com.igonso.app.ui.viewmodel.delegate

import android.content.Context
import android.net.Uri
import com.igonso.app.BuildConfig
import com.igonso.app.data.AppUpdateState
import com.igonso.app.data.CustomHostsParser
import com.igonso.app.data.DownloadGalleryTask
import com.igonso.app.data.IgonsoDownloadManager
import com.igonso.app.data.IgonsoEngine
import com.igonso.app.data.IgonsoUiPrefs
import com.igonso.app.data.IgonsoUpdateChecker
import com.igonso.app.data.IgonsoWebDavClient
import com.igonso.app.data.PageBookmark
import com.igonso.app.data.QuickSearchBookmark
import com.igonso.app.data.ReadHistoryEntry
import com.igonso.app.data.StorageUsageStats
import com.igonso.app.data.WebDavConfig
import com.igonso.app.data.mergeWebDavSyncSnapshots
import com.igonso.app.ui.theme.IgonsoPalette
import com.igonso.app.ui.viewmodel.CbzExportProgress
import com.igonso.app.ui.viewmodel.FavoritesUiState
import com.igonso.app.ui.viewmodel.MyTagsUiState
import com.igonso.app.ui.viewmodel.NetworkLabUiState
import com.igonso.app.ui.viewmodel.ReaderMode
import com.igonso.app.ui.viewmodel.WatchedUiState
import com.igonso.app.ui.viewmodel.platform.AndroidMediaActions
import com.igonso.eh.model.EhAuthCookie
import com.igonso.eh.model.EhHathPolicy
import com.igonso.eh.model.EhImageResampleSize
import com.igonso.eh.model.EhMyTagEntry
import com.igonso.eh.model.EhNetworkConfig
import com.igonso.eh.model.EhProxyConfig
import com.igonso.eh.model.EhProxyType
import com.igonso.eh.model.EhRoutingMode
import com.igonso.eh.model.EhSite
import com.igonso.eh.model.FavoritesSortOrder
import com.igonso.eh.model.GalleryDetail
import com.igonso.eh.model.GallerySummary
import com.igonso.eh.model.SearchQuery
import com.igonso.eh.model.SearchTab
import com.igonso.eh.tags.EhCommentFilter
import com.igonso.eh.tags.EhGalleryFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

internal class LibraryAccountDelegate(
    private val engine: IgonsoEngine,
    private val scope: CoroutineScope,
    private val _lab: MutableStateFlow<NetworkLabUiState>,
    private val onSyncBrowseSite: (EhSite) -> Unit,
    private val onRefreshBrowse: (Boolean) -> Unit,
    private val onReloadSearchHistory: () -> Unit,
    private val onSyncDefaultReaderMode: (ReaderMode) -> Unit,
    private val onClearReaderLoadedPages: () -> Unit,
    private val onDetailActionBanner: (Long?, String) -> Unit,
    private val onClearDetailCache: () -> Unit,
    private val onOpenOnlineReader: (GalleryDetail, Int) -> Unit,
    private val onOpenOfflineReader: (DownloadGalleryTask, Int) -> Unit,
    private val onFiltersChanged: () -> Unit = {},
) {
    private var favoritesJob: Job? = null
    private var favoritesLoadMoreJob: Job? = null
    private var watchedJob: Job? = null
    private var watchedLoadMoreJob: Job? = null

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

    private val _quickSearchBookmarks = MutableStateFlow(engine.settings.loadQuickSearchBookmarks())
    val quickSearchBookmarks: StateFlow<List<QuickSearchBookmark>> = _quickSearchBookmarks.asStateFlow()

    private val _storageUsage = MutableStateFlow<StorageUsageStats?>(null)
    val storageUsage: StateFlow<StorageUsageStats?> = _storageUsage.asStateFlow()

    private val _isImportingCbz = MutableStateFlow(false)
    val isImportingCbz: StateFlow<Boolean> = _isImportingCbz.asStateFlow()

    private val _favorites = MutableStateFlow(FavoritesUiState())
    val favorites: StateFlow<FavoritesUiState> = _favorites.asStateFlow()

    private val _watched = MutableStateFlow(WatchedUiState())
    val watched: StateFlow<WatchedUiState> = _watched.asStateFlow()

    private val _myTags = MutableStateFlow(MyTagsUiState())
    val myTags: StateFlow<MyTagsUiState> = _myTags.asStateFlow()

    private val webDavClient = IgonsoWebDavClient()
    private val _webDavConfig = MutableStateFlow(engine.settings.loadWebDavConfig())
    val webDavConfig: StateFlow<WebDavConfig> = _webDavConfig.asStateFlow()
    private val _webDavSyncing = MutableStateFlow(false)
    val webDavSyncing: StateFlow<Boolean> = _webDavSyncing.asStateFlow()

    private var updateCheckJob: Job? = null
    private val _updateState = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val updateState: StateFlow<AppUpdateState> = _updateState.asStateFlow()

    fun checkAppUpdate(silent: Boolean = false) {
        if (updateCheckJob?.isActive == true) return
        if (!silent) {
            _updateState.value = AppUpdateState.Checking
        }
        updateCheckJob = scope.launch {
            val result = IgonsoUpdateChecker.checkLatestRelease(BuildConfig.VERSION_NAME)
            if (silent && result is AppUpdateState.Error) {
                // Silent cold-start check never shows failure prompts; keep Idle so manual check runs cleanly.
                return@launch
            }
            _updateState.value = result
        }
    }

    fun setReadHistory(list: List<ReadHistoryEntry>) {
        _readHistory.value = list
    }

    fun setPageBookmarks(list: List<PageBookmark>) {
        _pageBookmarks.value = list
    }

    fun syncFavoriteSlotChange(gid: Long, favcat: Int?) {
        if (favcat == null) {
            _favorites.update { f -> f.copy(items = f.items.filterNot { it.gid == gid }) }
        } else {
            _favorites.update { f ->
                f.copy(items = f.items.map { if (it.gid == gid) it.copy(favoriteSlot = favcat) else it })
            }
        }
        _watched.update { w ->
            if (w.items.none { it.gid == gid }) w
            else w.copy(items = w.items.map { if (it.gid == gid) it.copy(favoriteSlot = favcat) else it })
        }
    }

    // ---- Watched Subscriptions (关注，位于收藏页) ----

    fun refreshWatched(clearExisting: Boolean = false) {
        watchedJob?.cancel()
        watchedLoadMoreJob?.cancel()
        if (!_lab.value.authCookie.isLoggedIn) {
            _watched.value = WatchedUiState()
            return
        }
        watchedJob = scope.launch {
            _watched.update {
                it.copy(
                    items = if (clearExisting) emptyList() else it.items,
                    nextCursor = if (clearExisting) null else it.nextCursor,
                    isLoading = true,
                    isLoadingMore = false,
                    isEmptyResult = false,
                    error = "",
                    loadMoreError = "",
                )
            }
            val prefs = _uiPrefs.value
            val effectiveKw = if (prefs.onlyChinese) "language:chinese$" else ""
            val excluded = EhGalleryFilter.toServerExclusionTokens(
                blockedTags = prefs.blockedTags,
                hideAi = prefs.hideAi,
                translator = engine.tagTranslator,
            )
            runCatching {
                engine.apiClient.fetchGalleryList(
                    SearchQuery(
                        tab = SearchTab.WATCHED,
                        keyword = effectiveKw,
                        excludedTags = excluded,
                    )
                )
            }.onSuccess { page ->
                val hasFilters = EhGalleryFilter.hasActiveFilters(prefs.onlyChinese, prefs.hideAi, prefs.blockedTags)
                val expectedBlocked = prefs.blockedTags.count { it.isNotBlank() } + (if (prefs.hideAi) 1 else 0)
                val requireComplete = expectedBlocked > 0 && excluded.size < expectedBlocked
                val enriched = engine.enrichGalleryTagsIfNeeded(
                    items = page.items,
                    forceEnrichTagless = hasFilters,
                    requireCompleteTags = requireComplete,
                )
                val filtered = EhGalleryFilter.filterGalleries(
                    items = enriched,
                    onlyChinese = prefs.onlyChinese,
                    hideAi = prefs.hideAi,
                    blockedTags = prefs.blockedTags,
                    translator = engine.tagTranslator,
                )
                _watched.update {
                    it.copy(
                        items = filtered,
                        nextCursor = page.nextCursor,
                        isLoading = false,
                        isEmptyResult = filtered.isEmpty(),
                        hasLoadedOnce = true,
                        error = "",
                    )
                }
                if (filtered.isNotEmpty()) {
                    engine.prewarmCoverUrls(filtered.map { it.coverUrl })
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _watched.update {
                    it.copy(
                        isLoading = false,
                        hasLoadedOnce = true,
                        error = err.message ?: err::class.java.simpleName,
                    )
                }
            }
        }
    }

    fun loadMoreWatched() {
        val state = _watched.value
        val cursor = state.nextCursor ?: return
        if (state.isLoading || state.isLoadingMore || !_lab.value.authCookie.isLoggedIn) return
        watchedLoadMoreJob?.cancel()
        watchedLoadMoreJob = scope.launch {
            _watched.update { it.copy(isLoadingMore = true, loadMoreError = "") }
            val prefs = _uiPrefs.value
            val effectiveKw = if (prefs.onlyChinese) "language:chinese$" else ""
            val excluded = EhGalleryFilter.toServerExclusionTokens(
                blockedTags = prefs.blockedTags,
                hideAi = prefs.hideAi,
                translator = engine.tagTranslator,
            )
            runCatching {
                engine.apiClient.fetchGalleryList(
                    SearchQuery(
                        tab = SearchTab.WATCHED,
                        keyword = effectiveKw,
                        excludedTags = excluded,
                        nextCursor = cursor,
                    )
                )
            }.onSuccess { page ->
                val hasFilters = EhGalleryFilter.hasActiveFilters(prefs.onlyChinese, prefs.hideAi, prefs.blockedTags)
                val expectedBlocked = prefs.blockedTags.count { it.isNotBlank() } + (if (prefs.hideAi) 1 else 0)
                val requireComplete = expectedBlocked > 0 && excluded.size < expectedBlocked
                val enriched = engine.enrichGalleryTagsIfNeeded(
                    items = page.items,
                    forceEnrichTagless = hasFilters,
                    requireCompleteTags = requireComplete,
                )
                val filtered = EhGalleryFilter.filterGalleries(
                    items = enriched,
                    onlyChinese = prefs.onlyChinese,
                    hideAi = prefs.hideAi,
                    blockedTags = prefs.blockedTags,
                    translator = engine.tagTranslator,
                )
                _watched.update { cur ->
                    val existing = cur.items.mapTo(HashSet()) { it.gid }
                    val appended = filtered.filter { it.gid !in existing }
                    cur.copy(
                        items = cur.items + appended,
                        nextCursor = page.nextCursor,
                        isLoadingMore = false,
                        loadMoreError = "",
                    )
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _watched.update {
                    it.copy(
                        isLoadingMore = false,
                        loadMoreError = err.message ?: err::class.java.simpleName,
                    )
                }
            }
        }
    }

    // ---- Official E-Hentai My Tags (Watch / Hide) ----

    fun loadMyTags(forceRefresh: Boolean = false) {
        if (!_lab.value.authCookie.isLoggedIn) {
            _myTags.value = MyTagsUiState(error = "请先登录 E-Hentai 账号")
            return
        }
        if (!forceRefresh && _myTags.value.isLoading) return
        scope.launch {
            _myTags.update { it.copy(isLoading = true, error = "") }
            runCatching { engine.apiClient.fetchMyTags() }
                .onSuccess { page ->
                    _myTags.value = MyTagsUiState(
                        apiUid = page.apiUid,
                        apiKey = page.apiKey,
                        tags = page.tags,
                        isLoading = false,
                        hasLoadedOnce = true,
                    )
                }
                .onFailure { err ->
                    if (err is CancellationException) throw err
                    _myTags.update {
                        it.copy(isLoading = false, hasLoadedOnce = true, error = err.message ?: err::class.java.simpleName)
                    }
                }
        }
    }

    fun addCloudMyTag(
        rawTag: String,
        watched: Boolean,
        hidden: Boolean,
        onResult: (Boolean, String) -> Unit = { _, _ -> },
    ) {
        if (!_lab.value.authCookie.isLoggedIn) {
            onResult(false, "请先登录账号后再管理云端关注标签")
            return
        }
        scope.launch {
            _myTags.update { it.copy(isSubmitting = true, error = "") }
            runCatching { engine.apiClient.addMyTag(rawTag, watched = watched, hidden = hidden) }
                .onSuccess { page ->
                    _myTags.value = MyTagsUiState(
                        apiUid = page.apiUid,
                        apiKey = page.apiKey,
                        tags = page.tags,
                        isLoading = false,
                        isSubmitting = false,
                        hasLoadedOnce = true,
                    )
                    if (watched && _watched.value.hasLoadedOnce) {
                        refreshWatched(clearExisting = true)
                    }
                    val action = when {
                        watched && hidden -> "关注并隐藏"
                        watched -> "加入云端关注"
                        hidden -> "加入云端隐藏"
                        else -> "保存到 My Tags"
                    }
                    onResult(true, "已$action：$rawTag")
                }
                .onFailure { err ->
                    if (err is CancellationException) throw err
                    val msg = err.message ?: err::class.java.simpleName
                    _myTags.update { it.copy(isSubmitting = false, error = msg) }
                    onResult(false, msg)
                }
        }
    }

    fun toggleCloudMyTag(
        entry: EhMyTagEntry,
        watched: Boolean,
        hidden: Boolean,
        onResult: (Boolean, String) -> Unit = { _, _ -> },
    ) {
        val cur = _myTags.value
        scope.launch {
            _myTags.update { it.copy(isSubmitting = true, error = "") }
            runCatching {
                val (uid, key) = if (cur.apiUid > 0L && cur.apiKey.isNotBlank()) {
                    cur.apiUid to cur.apiKey
                } else {
                    val fresh = engine.apiClient.fetchMyTags()
                    fresh.apiUid to fresh.apiKey
                }
                engine.apiClient.updateMyTag(uid, key, entry.tagId, watched = watched, hidden = hidden, weight = entry.weight)
            }.onSuccess {
                _myTags.update { st ->
                    st.copy(
                        isSubmitting = false,
                        tags = st.tags.map {
                            if (it.tagId == entry.tagId) it.copy(watched = watched, hidden = hidden) else it
                        },
                    )
                }
                if (_watched.value.hasLoadedOnce) refreshWatched(clearExisting = true)
                onResult(true, "已更新：${entry.tagName}")
            }.onFailure { err ->
                if (err is CancellationException) throw err
                val msg = err.message ?: err::class.java.simpleName
                _myTags.update { it.copy(isSubmitting = false, error = msg) }
                onResult(false, msg)
            }
        }
    }

    fun deleteCloudMyTag(
        tagId: Long,
        onResult: (Boolean, String) -> Unit = { _, _ -> },
    ) {
        scope.launch {
            _myTags.update { it.copy(isSubmitting = true, error = "") }
            runCatching { engine.apiClient.deleteMyTags(listOf(tagId)) }
                .onSuccess { page ->
                    _myTags.value = MyTagsUiState(
                        apiUid = page.apiUid,
                        apiKey = page.apiKey,
                        tags = page.tags,
                        isLoading = false,
                        isSubmitting = false,
                        hasLoadedOnce = true,
                    )
                    if (_watched.value.hasLoadedOnce) refreshWatched(clearExisting = true)
                    onResult(true, "已从云端移除该标签")
                }
                .onFailure { err ->
                    if (err is CancellationException) throw err
                    val msg = err.message ?: err::class.java.simpleName
                    _myTags.update { it.copy(isSubmitting = false, error = msg) }
                    onResult(false, msg)
                }
        }
    }

    // ---- Batch Cloud Favorites & Batch Offline Downloads ----

    fun batchUpdateFavorites(
        gids: List<Long>,
        targetFavcat: Int?,
        onResult: (Boolean, String) -> Unit = { _, _ -> },
    ) {
        if (!_lab.value.authCookie.isLoggedIn) {
            onResult(false, "请先登录账号")
            return
        }
        val targets = gids.distinct()
        if (targets.isEmpty()) return
        scope.launch {
            runCatching { engine.apiClient.batchUpdateFavorites(targets, targetFavcat) }
                .onSuccess {
                    if (targetFavcat == null) {
                        val removed = targets.toHashSet()
                        _favorites.update { f -> f.copy(items = f.items.filterNot { it.gid in removed }) }
                    }
                    refreshFavorites(_favorites.value.selectedSlot, _favorites.value.keyword, clearExisting = false)
                    val msg = if (targetFavcat == null) {
                        "已批量取消收藏 ${targets.size} 本画廊"
                    } else {
                        val name = _favorites.value.folders.firstOrNull { it.slot == targetFavcat }?.name ?: "收藏夹 ${targetFavcat + 1}"
                        "已移动 ${targets.size} 本画廊至「$name」"
                    }
                    onResult(true, msg)
                }
                .onFailure { err ->
                    if (err is CancellationException) throw err
                    onResult(false, "批量操作失败：${err.message ?: err::class.java.simpleName}")
                }
        }
    }

    fun batchEnqueueDownloads(
        galleries: List<GallerySummary>,
        onResult: (Boolean, String) -> Unit = { _, _ -> },
    ) {
        val targets = galleries.distinctBy { it.gid }
        if (targets.isEmpty()) return
        scope.launch {
            var queued = 0
            for (g in targets) {
                val existing = engine.downloadManager.taskFor(g.gid)
                if (existing != null) {
                    if (existing.status == com.igonso.app.data.DownloadStatus.PAUSED ||
                        existing.status == com.igonso.app.data.DownloadStatus.FAILED
                    ) {
                        engine.downloadManager.resume(g.gid)
                        queued++
                    }
                    continue
                }
                val detail = runCatching { engine.apiClient.fetchGalleryDetail(g.gid, g.token, 0) }.getOrNull()
                if (detail != null) {
                    engine.downloadManager.enqueue(detail)
                    queued++
                }
            }
            onResult(queued > 0, if (queued > 0) "已加入 $queued 本到离线下载队列" else "所选画廊已在离线队列或加载详情失败")
        }
    }

    fun batchPauseDownloads(gids: Collection<Long>) {
        gids.forEach { engine.downloadManager.pause(it) }
    }

    fun batchResumeDownloads(gids: Collection<Long>) {
        gids.forEach { engine.downloadManager.resume(it) }
    }

    fun batchDeleteDownloads(gids: Collection<Long>) {
        gids.forEach { engine.downloadManager.delete(it) }
    }

    // ---- WebDAV Encrypted Two-Way Sync ----

    fun saveWebDavConfig(config: WebDavConfig) {
        engine.settings.saveWebDavConfig(config)
        _webDavConfig.value = config
    }

    fun testWebDavConnection(config: WebDavConfig, onResult: (Boolean, String) -> Unit) {
        scope.launch {
            val res = webDavClient.testConnection(config)
            res.onSuccess { msg -> onResult(true, msg) }
                .onFailure { err -> onResult(false, err.message ?: err::class.java.simpleName) }
        }
    }

    fun syncWebDavTwoWay(
        config: WebDavConfig = _webDavConfig.value,
        onResult: (Boolean, String) -> Unit = { _, _ -> },
    ) {
        if (_webDavSyncing.value) return
        if (!config.isConfigured) {
            onResult(false, "请先填写 WebDAV 地址、账号与密码")
            return
        }
        scope.launch {
            _webDavSyncing.value = true
            val res = runCatching {
                val localSnap = withContext(Dispatchers.IO) { engine.settings.buildWebDavSyncSnapshot() }
                val remoteSnap = webDavClient.downloadSnapshot(config).getOrThrow()
                val merged = if (remoteSnap != null) mergeWebDavSyncSnapshots(localSnap, remoteSnap) else localSnap
                withContext(Dispatchers.IO) {
                    engine.settings.applyMergedWebDavSnapshot(merged)
                }
                webDavClient.uploadSnapshot(config, merged).getOrThrow()
                merged
            }
            _webDavSyncing.value = false
            res.onSuccess { merged ->
                _readHistory.value = engine.settings.loadReadHistory()
                _pageBookmarks.value = engine.settings.loadPageBookmarks()
                _quickSearchBookmarks.value = engine.settings.loadQuickSearchBookmarks()
                _uiPrefs.value = engine.settings.loadUiPrefs()
                onResult(
                    true,
                    "双向同步成功（${merged.readHistory.size} 历史 · ${merged.quickSearchBookmarks.size} 搜索书签 · ${merged.pageBookmarks.size} 单页书签）",
                )
            }.onFailure { err ->
                if (err is CancellationException) throw err
                onResult(false, "WebDAV 同步失败：${err.message ?: err::class.java.simpleName}")
            }
        }
    }

    // ---- Cloud Favorites ----

    fun refreshFavorites(
        slot: Int? = _favorites.value.selectedSlot,
        keyword: String = _favorites.value.keyword,
        clearExisting: Boolean = false,
        sortOrder: FavoritesSortOrder = _favorites.value.sortOrder,
        applySortOrder: Boolean = false,
    ) {
        favoritesJob?.cancel()
        favoritesLoadMoreJob?.cancel()
        if (!_lab.value.authCookie.isLoggedIn) {
            _favorites.update { it.copy(items = emptyList(), nextCursor = null, error = "", loadMoreError = "", isLoading = false) }
            return
        }
        val cleanKw = keyword.trim()
        val prev = _favorites.value
        val sortChanged = applySortOrder || prev.sortOrder != sortOrder
        val shouldClear = clearExisting || prev.selectedSlot != slot || prev.keyword != cleanKw || sortChanged
        favoritesJob = scope.launch {
            _favorites.update {
                it.copy(
                    selectedSlot = slot,
                    keyword = cleanKw,
                    sortOrder = sortOrder,
                    items = if (shouldClear) emptyList() else it.items,
                    nextCursor = if (shouldClear) null else it.nextCursor,
                    isLoading = true,
                    isLoadingMore = false,
                    error = "",
                    loadMoreError = "",
                )
            }
            runCatching {
                engine.apiClient.fetchFavoritesPage(
                    favcat = slot,
                    keyword = cleanKw,
                    nextCursor = null,
                    sortOrder = if (sortChanged) sortOrder else null,
                )
            }
                .onSuccess { page ->
                    _favorites.update {
                        it.copy(
                            folders = page.folders,
                            items = page.items,
                            nextCursor = page.nextCursor,
                            isLoading = false,
                        )
                    }
                    if (page.items.isNotEmpty()) {
                        engine.prewarmCoverUrls(page.items.map { it.coverUrl })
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

    fun setFavoritesSortOrder(sortOrder: FavoritesSortOrder) {
        refreshFavorites(
            slot = _favorites.value.selectedSlot,
            keyword = _favorites.value.keyword,
            clearExisting = true,
            sortOrder = sortOrder,
            applySortOrder = true,
        )
    }

    fun saveQuickSearchBookmark(bookmark: QuickSearchBookmark) {
        _quickSearchBookmarks.value = engine.settings.addQuickSearchBookmark(bookmark)
    }

    fun updateQuickSearchBookmark(bookmark: QuickSearchBookmark) {
        _quickSearchBookmarks.value = engine.settings.updateQuickSearchBookmark(bookmark)
    }

    fun renameQuickSearchBookmark(id: String, newName: String) {
        _quickSearchBookmarks.value = engine.settings.renameQuickSearchBookmark(id, newName)
    }

    fun pinQuickSearchBookmarkToTop(id: String) {
        _quickSearchBookmarks.value = engine.settings.pinQuickSearchBookmarkToTop(id)
    }

    fun moveQuickSearchBookmark(id: String, delta: Int) {
        _quickSearchBookmarks.value = engine.settings.moveQuickSearchBookmark(id, delta)
    }

    fun removeQuickSearchBookmark(id: String) {
        _quickSearchBookmarks.value = engine.settings.removeQuickSearchBookmark(id)
    }

    fun clearQuickSearchBookmarks() {
        engine.settings.clearQuickSearchBookmarks()
        _quickSearchBookmarks.value = emptyList()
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

    // ---- UI Prefs, Tag DB & Backup ----

    fun updateUiPrefs(next: IgonsoUiPrefs) {
        engine.settings.saveUiPrefs(next)
        engine.autoCropMarginsEnabled = next.autoCropMargins
        _uiPrefs.value = next
        onSyncDefaultReaderMode(ReaderMode.fromName(next.readerModeName))
    }

    fun addBlockedTag(rawTag: String) {
        val canonical = EhGalleryFilter.canonicalizeForStorage(rawTag, engine.tagTranslator)
        if (canonical.isBlank()) return
        val cur = _uiPrefs.value
        if (cur.blockedTags.any { EhGalleryFilter.isSameBlockedEntry(it, canonical) }) return
        val next = cur.copy(blockedTags = cur.blockedTags + canonical)
        updateUiPrefs(next)
        reapplyWatchedFilters(next)
        onFiltersChanged()
    }

    fun removeBlockedTag(tag: String) {
        val cur = _uiPrefs.value
        val nextBlocked = cur.blockedTags.filterNot { EhGalleryFilter.isSameBlockedEntry(it, tag) }
        if (nextBlocked.size == cur.blockedTags.size) return
        val next = cur.copy(blockedTags = nextBlocked)
        updateUiPrefs(next)
        reapplyWatchedFilters(next)
        onFiltersChanged()
    }

    private fun reapplyWatchedFilters(prefs: IgonsoUiPrefs) {
        val cur = _watched.value
        if (cur.items.isEmpty()) return
        val filtered = EhGalleryFilter.filterGalleries(
            items = cur.items,
            onlyChinese = prefs.onlyChinese,
            hideAi = prefs.hideAi,
            blockedTags = prefs.blockedTags,
            translator = engine.tagTranslator,
        )
        if (filtered.size != cur.items.size) {
            _watched.update { it.copy(items = filtered, isEmptyResult = filtered.isEmpty() && !it.isLoading) }
        }
    }

    /**
     * Pushes all canonical local blocked tags (plus AI tag if `hideAi` is enabled) to E-Hentai's
     * official `mytags` cloud list with `hidden = true` and negative weight `-10` so E-Hentai
     * servers hide matching galleries at the source across Popular / Front / Toplist / Search.
     */
    fun syncBlockedTagsToCloudMyTags(
        onProgress: (String) -> Unit = {},
        onResult: (Boolean, String) -> Unit,
    ) {
        if (!_lab.value.authCookie.isLoggedIn) {
            onResult(false, "请先登录 E-Hentai 账号后再同步到云端 MyTags")
            return
        }
        val prefs = _uiPrefs.value
        val targets = EhGalleryFilter.toMyTagNames(
            blockedTags = prefs.blockedTags,
            hideAi = prefs.hideAi,
            translator = engine.tagTranslator,
        )
        if (targets.isEmpty()) {
            onResult(false, "当前没有可同步的标准标签（纯标题关键词仅在本地生效）")
            return
        }
        scope.launch {
            _myTags.update { it.copy(isSubmitting = true, error = "") }
            runCatching {
                onProgress("正在读取云端 MyTags (共 ${targets.size} 项待同步)...")
                var page = engine.apiClient.fetchMyTags()
                val existingByName = page.tags.associateBy { it.tagName.trim().lowercase() }.toMutableMap()
                var added = 0
                var updated = 0
                var alreadyHidden = 0
                var failed = 0

                targets.forEachIndexed { idx, tagName ->
                    val key = tagName.trim().lowercase()
                    val existing = existingByName[key]
                    when {
                        existing != null && existing.hidden -> {
                            alreadyHidden++
                        }
                        existing != null -> {
                            onProgress("正在更新云端隐藏 (${idx + 1}/${targets.size})：$tagName")
                            val ok = runCatching {
                                engine.apiClient.updateMyTag(
                                    apiUid = page.apiUid,
                                    apiKey = page.apiKey,
                                    tagId = existing.tagId,
                                    watched = existing.watched,
                                    hidden = true,
                                    weight = minOf(existing.weight, -10),
                                )
                            }.isSuccess
                            if (ok) {
                                updated++
                                existingByName[key] = existing.copy(hidden = true, weight = minOf(existing.weight, -10))
                            } else {
                                failed++
                            }
                            delay(250L)
                        }
                        else -> {
                            onProgress("正在添加云端隐藏 (${idx + 1}/${targets.size})：$tagName")
                            val nextPage = runCatching {
                                engine.apiClient.addMyTag(
                                    rawTag = tagName,
                                    watched = false,
                                    hidden = true,
                                    weight = -10,
                                )
                            }.getOrNull()
                            if (nextPage != null) {
                                page = nextPage
                                nextPage.tags.forEach { existingByName[it.tagName.trim().lowercase()] = it }
                                added++
                            } else {
                                failed++
                            }
                            delay(250L)
                        }
                    }
                }
                val finalPage = runCatching { engine.apiClient.fetchMyTags() }.getOrDefault(page)
                _myTags.value = MyTagsUiState(
                    apiUid = finalPage.apiUid,
                    apiKey = finalPage.apiKey,
                    tags = finalPage.tags,
                    isLoading = false,
                    isSubmitting = false,
                    hasLoadedOnce = true,
                )
                buildString {
                    append("云端 MyTags 同步完成：")
                    append("新增隐藏 $added 个")
                    if (updated > 0) append("、更新 $updated 个")
                    if (alreadyHidden > 0) append("、已在云端 $alreadyHidden 个")
                    if (failed > 0) append("、失败 $failed 个")
                }
            }.onSuccess { summary ->
                onResult(true, summary)
            }.onFailure { err ->
                if (err is CancellationException) throw err
                val msg = err.message ?: err::class.java.simpleName
                _myTags.update { it.copy(isSubmitting = false, error = msg) }
                onResult(false, "同步失败：$msg")
            }
        }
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
                _quickSearchBookmarks.value = engine.settings.loadQuickSearchBookmarks()
                onReloadSearchHistory()
                // Use full engine.updateNetworkConfig so multiIpRacer, showkey & pipeline meta also flush!
                engine.updateNetworkConfig(cfg)
                engine.updateAuthCookie(cookie)
                onClearDetailCache()
                onSyncDefaultReaderMode(ReaderMode.fromName(prefs.readerModeName))
                onSyncBrowseSite(cfg.site)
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
                onRefreshBrowse(true)
            }
            onDone(result)
        }
    }

    // ---- Downloads, CBZ, Bookmarks, History & Storage ----

    fun enqueueDownload(detail: GalleryDetail) {
        engine.downloadManager.enqueue(detail)
        onDetailActionBanner(detail.gid, "已加入离线下载队列（${detail.pages} 页）")
    }

    fun pauseDownload(gid: Long) = engine.downloadManager.pause(gid)
    fun resumeDownload(gid: Long) = engine.downloadManager.resume(gid)
    fun deleteDownload(gid: Long) = engine.downloadManager.delete(gid)
    fun pauseAllDownloads() = engine.downloadManager.pauseAll()
    fun resumeAllDownloads() = engine.downloadManager.resumeAll()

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
                    val name = AndroidMediaActions.resolveDisplayName(appContext, uri) ?: "本地漫画"
                    val input = appContext.contentResolver.openInputStream(uri)
                        ?: throw IOException("无法读取所选文件")
                    input.use { stream -> engine.downloadManager.importLocalCbz(stream, name) }
                }
            }
            _isImportingCbz.value = false
            refreshStorageUsage()
            onComplete(res)
        }
    }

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

    fun removePageBookmark(gid: Long, pageIndex: Int) {
        _pageBookmarks.value = engine.settings.removePageBookmark(gid, pageIndex)
    }

    fun clearPageBookmarks() {
        engine.settings.clearPageBookmarks()
        _pageBookmarks.value = emptyList()
    }

    fun openBookmarkDirectly(
        bookmark: PageBookmark,
        onOpenReaderRoute: () -> Unit,
        onOpenDetailFallback: (Long, String, String) -> Unit,
    ) {
        val offlineTask = engine.downloadManager.taskFor(bookmark.gid)
        if (offlineTask != null && offlineTask.downloadedPages > 0) {
            onOpenOfflineReader(offlineTask, bookmark.pageIndex)
            onOpenReaderRoute()
            return
        }
        if (IgonsoDownloadManager.isLocalCbzGid(bookmark.gid)) return
        scope.launch {
            val detail = runCatching { engine.apiClient.fetchGalleryDetail(bookmark.gid, bookmark.token, 0) }.getOrNull()
            if (detail != null) {
                onOpenOnlineReader(detail, bookmark.pageIndex)
                onOpenReaderRoute()
            } else {
                onOpenDetailFallback(bookmark.gid, bookmark.token, bookmark.coverUrl)
            }
        }
    }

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
                onOpenOnlineReader(detail, pageIndex)
                onOpenReaderRoute()
            }.onFailure { err ->
                if (err is CancellationException) throw err
                onError("解析单页链接失败：${err.message ?: err::class.java.simpleName}")
            }
        }
    }

    fun removeReadHistory(gid: Long) {
        _readHistory.value = engine.settings.removeReadHistory(gid)
    }

    fun clearReadHistory() {
        engine.settings.clearReadHistory()
        _readHistory.value = emptyList()
    }

    /** Reads independent persisted progress so clearing history never hides saved offline progress! */
    fun readProgressFor(gid: Long): Int? {
        val saved = engine.settings.loadReadProgress(gid)
        if (saved > 1) return saved
        return _readHistory.value.firstOrNull { it.gid == gid }?.lastPage
    }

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
        onClearReaderLoadedPages()
        scope.launch {
            withContext(Dispatchers.IO) { engine.clearReaderPageCacheOnly() }
            refreshStorageUsage()
            onDone?.invoke()
        }
    }

    // ---- Account & Network Config ----

    fun updateSite(site: EhSite) {
        if (site == EhSite.EX_HENTAI && !_lab.value.authCookie.hasExAccess) {
            _lab.update { it.copy(statusBanner = "尚未获取 ExHentai 里站权限（缺少有效 igneous Cookie），请先在「账号登录」完成验证") }
            return
        }
        val changed = _lab.value.config.site != site
        applyNetworkConfig(_lab.value.config.copy(site = site))
        if (changed) {
            onClearDetailCache()
            onRefreshBrowse(true)
            if (_watched.value.hasLoadedOnce) refreshWatched(clearExisting = true)
        }
    }

    fun updateRoutingMode(mode: EhRoutingMode) = applyNetworkConfig(_lab.value.config.copy(routingMode = mode))

    fun fetchAccountHathPolicy() {
        if (!_lab.value.authCookie.isLoggedIn) return
        scope.launch {
            _lab.update { it.copy(isUpdatingHathPolicy = true, hathPolicyMessage = "正在读取 E 站账号 H@H 与画质策略...") }
            runCatching { engine.apiClient.fetchAccountImageConfig() }
                .onSuccess { cfg ->
                    _lab.update {
                        it.copy(
                            accountHathPolicy = cfg.hathPolicy,
                            accountResampleSize = cfg.resampleSize,
                            isUpdatingHathPolicy = false,
                            hathPolicyMessage = "当前账号官方策略：${cfg.hathPolicy.displayName}",
                            resampleSizeMessage = "当前官方重采样：${cfg.resampleSize.displayName}",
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

    fun updateAccountResampleSize(size: EhImageResampleSize) {
        if (!_lab.value.authCookie.isLoggedIn) {
            _lab.update { it.copy(resampleSizeMessage = "请先登录 E-Hentai 账号后再修改官方重采样分辨率") }
            return
        }
        scope.launch {
            _lab.update { it.copy(isUpdatingResampleSize = true, resampleSizeMessage = "正在同步「${size.displayName}」到 E 站账号...") }
            runCatching { engine.apiClient.updateAccountResampleSize(size) }
                .onSuccess { applied ->
                    engine.readerPipeline.clearDiskCache()
                    onClearReaderLoadedPages()
                    _lab.update {
                        it.copy(
                            accountResampleSize = applied,
                            isUpdatingResampleSize = false,
                            resampleSizeMessage = "已生效！E 站官方重采样已切换为「${applied.displayName}」",
                            statusBanner = "E 站官方重采样分辨率已切换为：${applied.displayName}",
                        )
                    }
                }
                .onFailure { err ->
                    _lab.update {
                        it.copy(
                            isUpdatingResampleSize = false,
                            resampleSizeMessage = "切换失败：${err.message ?: err::class.java.simpleName}",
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
        onClearDetailCache()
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
                onClearDetailCache()
                onSuccess()
                fetchLiveImageLimits()
                fetchAccountHathPolicy()
                onRefreshBrowse(true)
            }
        }
    }

    fun loginWithCookieFields(memberId: String, passHash: String, igneous: String) {
        val cleanMember = memberId.trim()
        val prev = engine.cookieJar.authCookie
        val cookie = EhAuthCookie(
            memberId = cleanMember,
            passHash = passHash.trim(),
            igneous = igneous.trim(),
            sk = if (prev.memberId == cleanMember) prev.sk else "",
            uconfig = if (prev.memberId == cleanMember) prev.uconfig else "",
        )
        engine.updateAuthCookie(cookie)
        onClearDetailCache()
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
                onClearDetailCache()
                fetchAccountHathPolicy()
                onRefreshBrowse(true)
            }
        }
    }

    fun logoutAccount() {
        engine.cookieJar.clearAuth()
        engine.apiClient.clearShowkeyCache()
        engine.readerPipeline.invalidateForContextChange()
        engine.settings.clearBrowseSnapshot()
        onClearDetailCache()
        AndroidMediaActions.clearWebViewSessionData()
        val wasEx = _lab.value.config.site == EhSite.EX_HENTAI
        if (wasEx) {
            applyNetworkConfig(_lab.value.config.copy(site = EhSite.E_HENTAI))
        }
        _favorites.value = FavoritesUiState()
        _watched.value = WatchedUiState()
        _myTags.value = MyTagsUiState()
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
        onRefreshBrowse(true)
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

    private fun applyNetworkConfig(config: EhNetworkConfig) {
        engine.updateNetworkConfig(config)
        _lab.update { it.copy(config = config, statusBanner = "网络配置已即时生效") }
        onSyncBrowseSite(config.site)
    }
}
