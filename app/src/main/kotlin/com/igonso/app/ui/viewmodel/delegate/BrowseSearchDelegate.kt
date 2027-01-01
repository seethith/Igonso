package com.igonso.app.ui.viewmodel.delegate

import com.igonso.app.data.IgonsoEngine
import com.igonso.app.data.IgonsoUiPrefs
import com.igonso.app.data.QuickSearchBookmark
import com.igonso.app.ui.viewmodel.BrowseUiState
import com.igonso.eh.model.EhCategory
import com.igonso.eh.model.EhSite
import com.igonso.eh.model.GallerySummary
import com.igonso.eh.model.SearchQuery
import com.igonso.eh.model.SearchTab
import com.igonso.eh.model.ToplistPeriod
import com.igonso.eh.tags.EhGalleryFilter
import com.igonso.eh.tags.EhTagSuggestion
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
import java.util.concurrent.atomic.AtomicLong

internal class BrowseSearchDelegate(
    private val engine: IgonsoEngine,
    private val scope: CoroutineScope,
    private val isLoggedIn: () -> Boolean,
    private val uiPrefsProvider: () -> IgonsoUiPrefs,
    private val onUpdateUiPrefs: (IgonsoUiPrefs) -> Unit,
) {
    private var tagSuggestJob: Job? = null
    private var browseJob: Job? = null
    private var browseLoadMoreJob: Job? = null
    private var browseTailEnrichJob: Job? = null
    private val browseGeneration = AtomicLong(0L)

    private val _searchHistory = MutableStateFlow(engine.settings.loadSearchHistory())
    val searchHistory: StateFlow<List<String>> = _searchHistory.asStateFlow()

    private val _browse = MutableStateFlow(BrowseUiState(site = engine.transport.config.site))
    val browse: StateFlow<BrowseUiState> = _browse.asStateFlow()

    fun hydrateColdStartSnapshot() {
        scope.launch {
            val initState = _browse.value
            val cached = withContext(Dispatchers.IO) {
                engine.settings.loadBrowseSnapshot(initState.site, initState.tab)
            }
            if (cached.isNotEmpty() && _browse.value.items.isEmpty() && !_browse.value.isImageLookupResult) {
                val filtered = applyLocalFilters(cached, _browse.value, uiPrefsProvider())
                if (filtered.isNotEmpty()) {
                    _browse.update { it.copy(items = filtered) }
                }
            }
        }
    }

    /** Immediately removes newly blocked galleries from the currently displayed browse list. */
    fun reapplyCurrentFilters() {
        val state = _browse.value
        if (state.items.isEmpty() || state.isImageLookupResult) return
        val prefs = uiPrefsProvider()
        val filtered = applyLocalFilters(state.items, state, prefs)
        if (filtered.size != state.items.size) {
            _browse.update {
                it.copy(
                    items = filtered,
                    isEmptyResult = filtered.isEmpty() && !it.isLoading,
                )
            }
        }
    }

    fun syncSite(site: EhSite) {
        _browse.update { it.copy(site = site) }
    }

    fun reloadSearchHistory() {
        _searchHistory.value = engine.settings.loadSearchHistory()
    }

    fun recordSearchHistory(query: String) {
        val clean = query.trim()
        if (clean.isNotEmpty()) {
            _searchHistory.value = engine.settings.addSearchHistory(clean)
        }
    }

    /** Keeps favorite badges on visible Browse cards immediately consistent after Detail/Reader favorite toggles. */
    fun syncFavoriteSlot(gid: Long, favcat: Int?) {
        _browse.update { cur ->
            if (cur.items.none { it.gid == gid }) return@update cur
            cur.copy(items = cur.items.map { if (it.gid == gid) it.copy(favoriteSlot = favcat) else it })
        }
    }

    private fun buildEffectiveBrowseQuery(
        state: BrowseUiState,
        nextCursor: String? = null,
        toplistPage: Int = 0,
    ): SearchQuery {
        val prefs = uiPrefsProvider()
        val effectiveOnlyChinese = state.onlyChineseOverride ?: prefs.onlyChinese
        val effectiveHideAi = state.hideAiOverride ?: prefs.hideAi
        val effectiveKeyword = buildString {
            val k = state.keyword.trim()
            if (k.isNotEmpty()) append(k)
            if (effectiveOnlyChinese && state.tab != SearchTab.TOPLIST && !k.contains("language:chinese", ignoreCase = true)) {
                if (isNotEmpty()) append(' ')
                append("language:chinese$")
            }
        }
        val excluded = if (state.tab == SearchTab.TOPLIST) {
            emptyList()
        } else {
            EhGalleryFilter.toServerExclusionTokens(
                blockedTags = prefs.blockedTags,
                hideAi = effectiveHideAi,
                translator = engine.tagTranslator,
            )
        }
        // NEVER silently downgrade POPULAR to FRONT just because global prefs (onlyChinese/hideAi/blockedTags)
        // are active — that caused "热门" and "最新" to show identical FRONT lists!
        // Only switch POPULAR -> FRONT when the user explicitly entered a keyword or category/rating/page filter.
        val effectiveTab = if (state.tab == SearchTab.POPULAR &&
            (state.keyword.isNotBlank() ||
                state.selectedCategories.isNotEmpty() ||
                state.minRating > 0 ||
                state.minPages > 0 ||
                state.maxPages > 0 ||
                state.showExpunged ||
                !state.jump.isNullOrBlank() ||
                state.range != null ||
                !state.activeResumeCursor.isNullOrBlank())
        ) {
            SearchTab.FRONT
        } else state.tab
        val effectiveCursor = nextCursor ?: state.activeResumeCursor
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
            nextCursor = effectiveCursor,
            jump = if (nextCursor == null) state.jump else null,
            range = if (nextCursor == null) state.range else null,
        )
    }

    fun refreshBrowse(clearExisting: Boolean = false) {
        val state = _browse.value
        browseJob?.cancel()
        browseLoadMoreJob?.cancel()
        browseTailEnrichJob?.cancel()
        val gen = browseGeneration.incrementAndGet()

        if (state.tab == SearchTab.WATCHED && !isLoggedIn()) {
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
                .onSuccess { firstPage ->
                    if (browseGeneration.get() != gen) return@onSuccess
                    val prefs = uiPrefsProvider()
                    val splitTail = needsCompleteTagEnrichment(state, prefs) && firstPage.items.size > 25
                    val headRaw = if (splitTail) firstPage.items.take(25) else firstPage.items
                    val tailRaw = if (splitTail) firstPage.items.drop(25) else emptyList()
                    var displayItems = enrichAndFilter(headRaw, state, prefs)
                    var nextCursor = firstPage.nextCursor
                    var currentToplistPage = 0
                    var lastRawCount = firstPage.items.size

                    // If head 25 were all filtered out while tail exists, try tail immediately before advancing pages
                    var pendingTail = tailRaw
                    if (displayItems.isEmpty() && pendingTail.isNotEmpty()) {
                        displayItems = enrichAndFilter(pendingTail, state, prefs)
                        pendingTail = emptyList()
                    }

                    // If local filtering wiped out page 1 completely, auto-advance up to 2 pages so users don't hit a false empty screen.
                    var extraHops = 0
                    while (displayItems.isEmpty() && lastRawCount > 0 && extraHops < 2) {
                        val nextQuery = if (query.tab == SearchTab.TOPLIST) {
                            if (currentToplistPage >= 199) break
                            currentToplistPage += 1
                            buildEffectiveBrowseQuery(state, toplistPage = currentToplistPage)
                        } else {
                            val c = nextCursor ?: break
                            buildEffectiveBrowseQuery(state, nextCursor = c)
                        }
                        val nextPage = runCatching { engine.apiClient.fetchGalleryList(nextQuery) }.getOrNull() ?: break
                        if (browseGeneration.get() != gen) return@onSuccess
                        lastRawCount = nextPage.items.size
                        nextCursor = nextPage.nextCursor
                        displayItems = enrichAndFilter(nextPage.items, state, prefs)
                        extraHops++
                    }

                    _browse.update {
                        it.copy(
                            items = displayItems,
                            nextCursor = nextCursor,
                            toplistPage = currentToplistPage,
                            toplistHasMore = lastRawCount > 0,
                            isLoading = false,
                            isEmptyResult = displayItems.isEmpty(),
                            error = "",
                        )
                    }
                    if (displayItems.isNotEmpty()) {
                        engine.prewarmCoverUrls(displayItems.map { it.coverUrl })
                    }
                    if (displayItems.isNotEmpty() &&
                        state.keyword.isBlank() &&
                        state.selectedCategories.isEmpty() &&
                        state.minRating == 0 &&
                        state.minPages == 0 &&
                        state.maxPages == 0 &&
                        !state.showExpunged &&
                        state.jump.isNullOrBlank() &&
                        state.range == null &&
                        state.activeResumeCursor.isNullOrBlank() &&
                        (state.tab == SearchTab.POPULAR || state.tab == SearchTab.FRONT)
                    ) {
                        engine.settings.saveBrowseSnapshotAsync(engine.transport.config.site, state.tab, displayItems)
                    }
                    // Enrich remaining >25 rows asynchronously so first screen never waits 4.5s for chunk #2!
                    if (pendingTail.isNotEmpty()) {
                        browseTailEnrichJob = scope.launch {
                            val tailFiltered = enrichAndFilter(pendingTail, state, uiPrefsProvider())
                            if (browseGeneration.get() != gen || tailFiltered.isEmpty()) return@launch
                            _browse.update { cur ->
                                val seen = cur.items.mapTo(HashSet()) { it.gid }
                                val appended = tailFiltered.filter { it.gid !in seen }
                                if (appended.isEmpty()) cur else cur.copy(items = cur.items + appended, isEmptyResult = false)
                            }
                            engine.prewarmCoverUrls(tailFiltered.map { it.coverUrl })
                        }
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
                        val filteredPage = enrichAndFilter(page.items, state, uiPrefsProvider())
                        _browse.update { cur ->
                            val existing = cur.items.map { it.gid }.toHashSet()
                            val appended = filteredPage.filter { it.gid !in existing }
                            cur.copy(
                                items = cur.items + appended,
                                toplistPage = nextPage,
                                toplistHasMore = page.items.isNotEmpty(),
                                isLoadingMore = false,
                                loadMoreError = "",
                            )
                        }
                    }
                    .onFailure { err ->
                        if (err is CancellationException) throw err
                        if (browseGeneration.get() != gen) return@onFailure
                        _browse.update {
                            it.copy(isLoadingMore = false, loadMoreError = err.message ?: err::class.java.simpleName)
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
                    val filteredPage = enrichAndFilter(page.items, state, uiPrefsProvider())
                    _browse.update { current ->
                        val existing = current.items.map { it.gid }.toHashSet()
                        val appended = filteredPage.filter { it.gid !in existing }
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
                        it.copy(isLoadingMore = false, loadMoreError = err.message ?: err::class.java.simpleName)
                    }
                }
        }
    }

    fun selectTab(tab: SearchTab) {
        if (_browse.value.tab == tab && _browse.value.items.isNotEmpty() && !_browse.value.isImageLookupResult &&
            _browse.value.onlyChineseOverride == null && _browse.value.hideAiOverride == null
        ) return
        _browse.update {
            it.copy(
                tab = tab,
                items = emptyList(),
                nextCursor = null,
                onlyChineseOverride = null,
                hideAiOverride = null,
                jump = null,
                range = null,
                activeResumeCursor = null,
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
        onUpdateUiPrefs(uiPrefsProvider().copy(onlyChinese = false, hideAi = false))
        _browse.update {
            it.copy(
                keyword = "",
                suggestions = emptyList(),
                selectedCategories = emptySet(),
                minRating = 0,
                minPages = 0,
                maxPages = 0,
                showExpunged = false,
                onlyChineseOverride = null,
                hideAiOverride = null,
                jump = null,
                range = null,
                activeResumeCursor = null,
                isImageLookupResult = false,
            )
        }
        refreshBrowse(clearExisting = true)
    }

    fun applyDateJump(jump: String?, range: Int?) {
        val cleanJump = jump?.trim()?.takeIf { it.isNotEmpty() }
        val safeRange = range?.takeIf { it in 0..100 }
        _browse.update { cur ->
            val nextTab = if (cur.tab == SearchTab.POPULAR || cur.tab == SearchTab.TOPLIST) SearchTab.FRONT else cur.tab
            cur.copy(
                tab = nextTab,
                jump = cleanJump,
                range = safeRange,
                activeResumeCursor = null,
                isImageLookupResult = false,
            )
        }
        refreshBrowse(clearExisting = true)
    }

    fun clearDateJump() {
        val cur = _browse.value
        if (cur.jump.isNullOrBlank() && cur.range == null && cur.activeResumeCursor.isNullOrBlank()) return
        _browse.update { it.copy(jump = null, range = null, activeResumeCursor = null) }
        refreshBrowse(clearExisting = true)
    }

    fun applyQuickSearchBookmark(bm: QuickSearchBookmark) {
        val targetTab = runCatching { SearchTab.valueOf(bm.tabName) }.getOrDefault(SearchTab.FRONT)
        val targetPeriod = runCatching { ToplistPeriod.valueOf(bm.toplistPeriodName) }.getOrDefault(ToplistPeriod.YESTERDAY)
        // NEVER overwrite global uiPrefs.onlyChinese / hideAi when jumping to a saved bookmark!
        _browse.update {
            it.copy(
                tab = targetTab,
                toplistPeriod = targetPeriod,
                toplistPage = 0,
                toplistHasMore = true,
                keyword = bm.keyword,
                suggestions = emptyList(),
                selectedCategories = bm.categories(),
                minRating = bm.minRating,
                minPages = bm.minPages,
                maxPages = bm.maxPages,
                showExpunged = bm.showExpunged,
                onlyChineseOverride = bm.onlyChinese,
                hideAiOverride = bm.hideAi,
                jump = bm.jump,
                range = bm.range,
                activeResumeCursor = bm.nextCursor,
                isImageLookupResult = false,
                isEmptyResult = false,
                error = "",
                loadMoreError = "",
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
        onUpdateUiPrefs(uiPrefsProvider().copy(onlyChinese = onlyChinese, hideAi = hideAi))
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
                onlyChineseOverride = null,
                hideAiOverride = null,
                activeResumeCursor = null,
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
                activeResumeCursor = null,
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

    fun updateKeyword(text: String) {
        _browse.update { it.copy(keyword = text) }
        tagSuggestJob?.cancel()
        val tokenFragment = extractActiveTagFragment(text)
        if (tokenFragment.isEmpty()) {
            _browse.update { it.copy(suggestions = emptyList()) }
            return
        }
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

    fun applyTagSuggestion(suggestion: EhTagSuggestion, exclude: Boolean = false) {
        val current = _browse.value.keyword
        val prefix = if (' ' in current) current.substringBeforeLast(' ') + " " else ""
        val rawToken = suggestion.toSearchToken()
        val token = if (exclude && !rawToken.startsWith("-")) "-$rawToken" else rawToken
        val next = "$prefix$token "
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

    private fun needsCompleteTagEnrichment(
        state: BrowseUiState,
        prefs: IgonsoUiPrefs,
    ): Boolean {
        val effectiveHideAi = state.hideAiOverride ?: prefs.hideAi
        val hasTagBlockRules = effectiveHideAi || prefs.blockedTags.any { it.isNotBlank() }
        if (!hasTagBlockRules) return false
        if (state.tab == SearchTab.POPULAR || state.tab == SearchTab.TOPLIST) return true
        val serverTokens = EhGalleryFilter.toServerExclusionTokens(
            blockedTags = prefs.blockedTags,
            hideAi = effectiveHideAi,
            translator = engine.tagTranslator,
        )
        val expectedCount = prefs.blockedTags.count { it.isNotBlank() } + (if (effectiveHideAi) 1 else 0)
        return serverTokens.size < expectedCount
    }

    private suspend fun enrichAndFilter(
        items: List<GallerySummary>,
        state: BrowseUiState,
        prefs: IgonsoUiPrefs,
    ): List<GallerySummary> {
        val effectiveOnlyChinese = state.onlyChineseOverride ?: prefs.onlyChinese
        val effectiveHideAi = state.hideAiOverride ?: prefs.hideAi
        val hasFilters = EhGalleryFilter.hasActiveFilters(
            onlyChinese = effectiveOnlyChinese,
            hideAi = effectiveHideAi,
            blockedTags = prefs.blockedTags,
        )
        if (!hasFilters || items.isEmpty()) return items
        val requireCompleteTags = needsCompleteTagEnrichment(state, prefs)
        val enriched = engine.enrichGalleryTagsIfNeeded(
            items = items,
            forceEnrichTagless = true,
            requireCompleteTags = requireCompleteTags,
        )
        return EhGalleryFilter.filterGalleries(
            items = enriched,
            onlyChinese = effectiveOnlyChinese,
            hideAi = effectiveHideAi,
            blockedTags = prefs.blockedTags,
            translator = engine.tagTranslator,
        )
    }

    private fun applyLocalFilters(
        items: List<GallerySummary>,
        state: BrowseUiState,
        prefs: IgonsoUiPrefs,
    ): List<GallerySummary> {
        val effectiveOnlyChinese = state.onlyChineseOverride ?: prefs.onlyChinese
        val effectiveHideAi = state.hideAiOverride ?: prefs.hideAi
        return EhGalleryFilter.filterGalleries(
            items = items,
            onlyChinese = effectiveOnlyChinese,
            hideAi = effectiveHideAi,
            blockedTags = prefs.blockedTags,
            translator = engine.tagTranslator,
        )
    }

    private fun extractActiveTagFragment(text: String): String {
        val trimmed = text.trimEnd()
        if (trimmed.isEmpty()) return ""
        val lastQuote = trimmed.lastIndexOf('"')
        val quoteCount = trimmed.count { it == '"' }
        if (quoteCount % 2 == 1 && lastQuote >= 0) {
            return trimmed.substring(lastQuote + 1).trim()
        }
        return text.substringAfterLast(' ').trim()
    }
}
