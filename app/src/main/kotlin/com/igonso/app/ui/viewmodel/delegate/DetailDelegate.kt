package com.igonso.app.ui.viewmodel.delegate

import com.igonso.app.data.IgonsoEngine
import com.igonso.app.ui.viewmodel.DetailUiState
import com.igonso.eh.model.FavoriteFolder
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

internal class DetailDelegate(
    private val engine: IgonsoEngine,
    private val scope: CoroutineScope,
    private val isLoggedIn: () -> Boolean,
    private val favoriteFoldersProvider: () -> List<FavoriteFolder>,
    private val onFavoriteSynced: (gid: Long, favcat: Int?) -> Unit,
) {
    private var detailJob: Job? = null
    private var detailMoreJob: Job? = null
    private var torrentsJob: Job? = null

    // Bounded 6-entry LRU cache so Detail A -> B -> Back restores A in 0ms!
    private val detailStateCache = object : LinkedHashMap<Long, DetailUiState>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, DetailUiState>?): Boolean = size > 6
    }

    private val _detail = MutableStateFlow(DetailUiState())
    val detail: StateFlow<DetailUiState> = _detail.asStateFlow()

    fun clearCache() {
        detailStateCache.clear()
    }

    fun cachedFavoriteSlot(gid: Long): Int? =
        _detail.value.detail?.takeIf { it.gid == gid }?.favoriteSlot
            ?: detailStateCache[gid]?.detail?.favoriteSlot

    fun syncSavedProgress(gid: Long, page: Int) {
        _detail.update { cur -> if (cur.detail?.gid == gid) cur.copy(savedProgressPage = page) else cur }
        detailStateCache[gid]?.let { cached ->
            detailStateCache[gid] = cached.copy(savedProgressPage = page)
        }
    }

    fun setActionBanner(gid: Long?, message: String) {
        _detail.update { cur ->
            if (gid == null || cur.detail?.gid == gid) cur.copy(actionBanner = message) else cur
        }
    }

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
        curState.detail?.let { curDetail ->
            if (curDetail.gid != gid && curState.error.isBlank() && !curState.isLoading) {
                detailStateCache[curDetail.gid] = curState.copy(actionBanner = "")
            }
        }
        if (!forceRefresh && curState.detail?.gid == gid && curState.error.isBlank() && !curState.isLoading) {
            detailJob?.cancel()
            detailMoreJob?.cancel()
            torrentsJob?.cancel()
            val savedPage = engine.settings.loadReadProgress(gid)
            _detail.update { it.copy(requestedGid = gid, savedProgressPage = savedPage) }
            return
        }
        if (!forceRefresh) {
            detailStateCache[gid]?.let { cached ->
                detailJob?.cancel()
                detailMoreJob?.cancel()
                torrentsJob?.cancel()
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
                    // Cache full tags immediately so list screens never miss tags omitted by dm_e HTML
                    engine.cacheCompleteGalleryTags(detail)
                    // Zero-quota metadata-only prewarm (never wastes Page 1 Image Limits before user opens reader)
                    engine.readerPipeline.prewarmFromDetail(detail, prefetchFirstPageImage = false)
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
                        launch(Dispatchers.IO) {
                            val sliced = engine.preSliceSpriteSheet(detail.pageTokens)
                            if (sliced == 0 && _detail.value.detail?.gid == gid && _detail.value.spriteRetryCount == 0) {
                                runCatching {
                                    engine.apiClient.fetchGalleryDetail(gid, token, previewPage = 0, forceRefresh = true)
                                }.onSuccess { refreshed ->
                                    engine.readerPipeline.seedGalleryDetail(refreshed)
                                    engine.preSliceSpriteSheet(refreshed.pageTokens)
                                    withContext(Dispatchers.Main.immediate) {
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
                                    }
                                }.onFailure { err ->
                                    if (err is CancellationException) throw err
                                    withContext(Dispatchers.Main.immediate) {
                                        _detail.update { cur ->
                                            if (cur.detail?.gid == gid) cur.copy(firstSpriteSheetReady = true) else cur
                                        }
                                    }
                                }
                            } else {
                                withContext(Dispatchers.Main.immediate) {
                                    _detail.update { cur ->
                                        if (cur.detail?.gid == gid) {
                                            cur.copy(firstSpriteSheetReady = true).also { detailStateCache[gid] = it }
                                        } else cur
                                    }
                                }
                            }
                        }
                    }
                }
                .onFailure { err ->
                    if (err is CancellationException) throw err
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
                        launch(Dispatchers.IO) { engine.preSliceSpriteSheet(nextDetail.pageTokens) }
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
        if (!isLoggedIn()) return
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
        if (!isLoggedIn()) {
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
                        favoriteFoldersProvider().firstOrNull { it.slot == s }?.name ?: "收藏夹 ${s + 1}"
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
                        ).also { detailStateCache[gid] = it }
                    }
                    detailStateCache[gid]?.let { cached ->
                        cached.detail?.let { d ->
                            detailStateCache[gid] = cached.copy(
                                detail = d.copy(favoriteSlot = favcat, favoriteName = folderName),
                                favoriteNote = if (favcat == null) "" else note,
                            )
                        }
                    }
                    onFavoriteSynced(gid, favcat)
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
        if (!isLoggedIn()) {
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
                    ).also { detailStateCache[targetGid] = it }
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
        if (!isLoggedIn()) {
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
                        ).also { detailStateCache[targetGid] = it }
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
        if (!isLoggedIn()) {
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
                    cur.copy(detail = cur.detail.copy(comments = updatedComments)).also { detailStateCache[targetGid] = it }
                }
            }.onFailure { err ->
                _detail.update { cur ->
                    if (cur.detail?.gid == targetGid) cur.copy(actionBanner = "投票失败：${err.message}") else cur
                }
            }
        }
    }
}
