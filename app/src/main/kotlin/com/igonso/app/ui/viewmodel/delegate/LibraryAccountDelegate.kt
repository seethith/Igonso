package com.igonso.app.ui.viewmodel.delegate

import android.content.Context
import android.net.Uri
import com.igonso.app.data.CustomHostsParser
import com.igonso.app.data.DownloadGalleryTask
import com.igonso.app.data.IgonsoDownloadManager
import com.igonso.app.data.IgonsoEngine
import com.igonso.app.data.IgonsoUiPrefs
import com.igonso.app.data.PageBookmark
import com.igonso.app.data.ReadHistoryEntry
import com.igonso.app.data.StorageUsageStats
import com.igonso.app.ui.theme.IgonsoPalette
import com.igonso.app.ui.viewmodel.CbzExportProgress
import com.igonso.app.ui.viewmodel.FavoritesUiState
import com.igonso.app.ui.viewmodel.NetworkLabUiState
import com.igonso.app.ui.viewmodel.ReaderMode
import com.igonso.app.ui.viewmodel.platform.AndroidMediaActions
import com.igonso.eh.model.EhAuthCookie
import com.igonso.eh.model.EhHathPolicy
import com.igonso.eh.model.EhNetworkConfig
import com.igonso.eh.model.EhProxyConfig
import com.igonso.eh.model.EhProxyType
import com.igonso.eh.model.EhRoutingMode
import com.igonso.eh.model.EhSite
import com.igonso.eh.model.GalleryDetail
import com.igonso.eh.tags.EhCommentFilter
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
) {
    private var favoritesJob: Job? = null
    private var favoritesLoadMoreJob: Job? = null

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

    private val _favorites = MutableStateFlow(FavoritesUiState())
    val favorites: StateFlow<FavoritesUiState> = _favorites.asStateFlow()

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
    }

    // ---- Cloud Favorites ----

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

    // ---- UI Prefs, Tag DB & Backup ----

    fun updateUiPrefs(next: IgonsoUiPrefs) {
        engine.settings.saveUiPrefs(next)
        engine.autoCropMarginsEnabled = next.autoCropMargins
        _uiPrefs.value = next
        onSyncDefaultReaderMode(ReaderMode.fromName(next.readerModeName))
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
