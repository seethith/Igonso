package com.igonso.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.igonso.app.LocalSuppressAutoLock
import com.igonso.app.data.DownloadStatus
import com.igonso.app.data.QuickSearchBookmark
import com.igonso.app.ui.components.HitonseeBottomSheet
import com.igonso.app.ui.components.HitonseeDivider
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.igonso.app.ui.components.HitonseeLazyGridFastScrollOverlay
import androidx.compose.runtime.CompositionLocalProvider
import com.igonso.app.ui.interaction.LocalGridScrolling
import com.igonso.app.ui.components.HitonseePullToRefreshBox
import com.igonso.app.ui.components.HitonseeSectionCard
import com.igonso.app.ui.components.HitonseeTagChip
import com.igonso.app.ui.components.HitonseeTopBar
import com.igonso.app.ui.components.IgonsoGalleryCard
import com.igonso.app.ui.components.IgonsoGallerySkeletonGrid
import com.igonso.app.ui.components.QuickSearchBookmarksSheet
import com.igonso.app.ui.components.QuickSearchCurrentView
import com.igonso.app.ui.components.igonsoTextFieldColors
import com.igonso.app.ui.components.rememberGalleryGridColumns
import com.igonso.app.ui.theme.OledColors
import com.igonso.app.ui.viewmodel.IgonsoController
import com.igonso.eh.model.EhCategory
import com.igonso.eh.model.GallerySummary
import com.igonso.eh.model.SearchQuery
import com.igonso.eh.model.SearchTab
import com.igonso.eh.tags.EhGalleryFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Transient in-memory payload for stacked Reverse Image Lookup requests. */
data class ImageLookupRequestPayload(
    val bytes: ByteArray,
    val fileName: String = "lookup.jpg",
    val useSimilarity: Boolean = true,
    val coversOnly: Boolean = false,
    val showExpunged: Boolean = false,
)

/** Per-stack-entry cached list state so Back from Detail -> Tag restores items & scroll instantly (0ms)! */
class GalleryListSessionState(
    initialCategories: Set<EhCategory> = emptySet(),
    initialMinRating: Int = 0,
    initialMinPages: Int = 0,
    initialMaxPages: Int = 0,
    initialShowExpunged: Boolean = false,
    initialOnlyChinese: Boolean? = null,
    initialHideAi: Boolean? = null,
    initialJump: String? = null,
    initialRange: Int? = null,
    initialResumeCursor: String? = null,
) {
    var items by mutableStateOf<List<GallerySummary>>(emptyList())
    var nextCursor by mutableStateOf<String?>(null)
    var isLoading by mutableStateOf(false)
    var isLoadingMore by mutableStateOf(false)
    var isEmptyResult by mutableStateOf(false)
    var error by mutableStateOf("")
    var loadMoreError by mutableStateOf("")
    var hasLoadedOnce by mutableStateOf(false)
    var resolvedLookupUrl by mutableStateOf<String?>(null)
    var lookupShowExpungedOverride by mutableStateOf<Boolean?>(null)

    var selectedCategories by mutableStateOf(initialCategories)
    var minRating by mutableIntStateOf(initialMinRating)
    var minPages by mutableIntStateOf(initialMinPages)
    var maxPages by mutableIntStateOf(initialMaxPages)
    var showExpunged by mutableStateOf(initialShowExpunged)
    var onlyChineseOverride by mutableStateOf(initialOnlyChinese)
    var hideAiOverride by mutableStateOf(initialHideAi)
    var jump by mutableStateOf(initialJump)
    var range by mutableStateOf(initialRange)
    var resumeCursor by mutableStateOf(initialResumeCursor)
}

object GalleryListSessionRegistry {
    private val imageLookups = ConcurrentHashMap<String, ImageLookupRequestPayload>()
    private val states = ConcurrentHashMap<String, GalleryListSessionState>()

    fun putImageLookup(payload: ImageLookupRequestPayload): String {
        val id = UUID.randomUUID().toString()
        imageLookups[id] = payload
        // Keep registry bounded if user runs many image lookups in one session
        if (imageLookups.size > 16) {
            imageLookups.keys.firstOrNull { it != id }?.let { imageLookups.remove(it) }
        }
        return id
    }

    fun getImageLookup(id: String): ImageLookupRequestPayload? = imageLookups[id]

    fun getOrCreateState(
        key: String,
        categories: Set<EhCategory>,
        minRating: Int,
        minPages: Int,
        maxPages: Int,
        showExpunged: Boolean,
        onlyChinese: Boolean? = null,
        hideAi: Boolean? = null,
        jump: String? = null,
        range: Int? = null,
        resumeCursor: String? = null,
    ): GalleryListSessionState = states.getOrPut(key) {
        GalleryListSessionState(
            initialCategories = categories,
            initialMinRating = minRating,
            initialMinPages = minPages,
            initialMaxPages = maxPages,
            initialShowExpunged = showExpunged,
            initialOnlyChinese = onlyChinese,
            initialHideAi = hideAi,
            initialJump = jump,
            initialRange = range,
            initialResumeCursor = resumeCursor,
        )
    }

    fun remove(key: String, imageLookupSessionId: String = "") {
        states.remove(key)
        if (imageLookupSessionId.isNotBlank()) imageLookups.remove(imageLookupSessionId)
    }

    fun removeImageLookup(imageLookupSessionId: String) {
        if (imageLookupSessionId.isNotBlank()) imageLookups.remove(imageLookupSessionId)
    }
}

/**
 * Stackable independent Tag / Search / Uploader / Image-Lookup Gallery List Screen:
 * - Pushes infinitely onto the back stack (`首页 -> 漫画A -> 标签1 -> 漫画B -> 标签2 -> 漫画C`)
 * - Pressing Back pops strictly in LIFO order and restores the exact previous list & scroll offset!
 * - Never pollutes or resets the Home `Explore` tab.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GalleryListScreen(
    controller: IgonsoController,
    sessionKey: String,
    title: String,
    keyword: String,
    initialCategories: Set<EhCategory>,
    initialMinRating: Int,
    initialMinPages: Int,
    initialMaxPages: Int,
    initialShowExpunged: Boolean,
    initialOnlyChinese: Boolean? = null,
    initialHideAi: Boolean? = null,
    initialJump: String? = null,
    initialRange: Int? = null,
    initialResumeCursor: String? = null,
    imageLookupSessionId: String,
    onBack: () -> Unit,
    onOpenDetail: (Long, String, String) -> Unit,
    onOpenSearchWithContext: (
        keyword: String,
        categories: Set<EhCategory>,
        minRating: Int,
        minPages: Int,
        maxPages: Int,
        showExpunged: Boolean,
    ) -> Unit,
    onOpenBookmark: (QuickSearchBookmark) -> Unit,
    onEditBookmark: (QuickSearchBookmark) -> Unit,
    onOpenImageSearchWorkbench: (engine: ImageSearchEngine, sessionId: String) -> Unit = { _, _ -> },
    onOpenLogin: () -> Unit,
) {
    val session = remember(sessionKey) {
        GalleryListSessionRegistry.getOrCreateState(
            key = sessionKey,
            categories = initialCategories,
            minRating = initialMinRating,
            minPages = initialMinPages,
            maxPages = initialMaxPages,
            showExpunged = initialShowExpunged,
            onlyChinese = initialOnlyChinese,
            hideAi = initialHideAi,
            jump = initialJump,
            range = initialRange,
            resumeCursor = initialResumeCursor,
        )
    }
    val labState by controller.lab.collectAsState()
    val uiPrefs by controller.uiPrefs.collectAsState()
    val history by controller.readHistory.collectAsState()
    val downloadTasks by controller.downloadTasks.collectAsState()
    val quickSearchBookmarks by controller.quickSearchBookmarks.collectAsState()
    val context = LocalContext.current
    val suppressAutoLock = LocalSuppressAutoLock.current
    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()
    val resolvedCols = rememberGalleryGridColumns(uiPrefs.gridColumnsSearch)

    val isImageLookup = imageLookupSessionId.isNotBlank()
    var showFilterSheet by remember { mutableStateOf(false) }
    var showQuickSearchSheet by remember { mutableStateOf(false) }
    var longPressedGallery by remember { mutableStateOf<GallerySummary?>(null) }

    val effectiveOnlyChinese = session.onlyChineseOverride ?: uiPrefs.onlyChinese
    val effectiveHideAi = session.hideAiOverride ?: uiPrefs.hideAi

    val progressByGid = remember(history) { history.associate { it.gid to it.lastPage } }
    val downloadedGids = remember(downloadTasks) {
        downloadTasks.filter { it.status == DownloadStatus.COMPLETED }.mapTo(HashSet()) { it.gid }
    }
    val officialCategories = remember { EhCategory.entries.filter { it != EhCategory.PRIVATE } }

    fun buildQuery(nextCursor: String? = null): SearchQuery {
        val effectiveKeyword = buildString {
            val k = keyword.trim()
            if (k.isNotEmpty()) append(k)
            if (effectiveOnlyChinese && !k.contains("language:chinese", ignoreCase = true)) {
                if (isNotEmpty()) append(' ')
                append("language:chinese$")
            }
        }
        val excluded = EhGalleryFilter.toServerExclusionTokens(
            blockedTags = uiPrefs.blockedTags,
            hideAi = effectiveHideAi,
            translator = controller.engine.tagTranslator,
        )
        val cursorToUse = nextCursor ?: session.resumeCursor
        return SearchQuery(
            tab = SearchTab.FRONT,
            keyword = effectiveKeyword,
            includedCategories = session.selectedCategories,
            minRating = session.minRating,
            minPages = session.minPages,
            maxPages = session.maxPages,
            showExpunged = session.showExpunged,
            excludedTags = excluded,
            nextCursor = cursorToUse,
            jump = if (cursorToUse == null) session.jump else null,
            range = if (cursorToUse == null) session.range else null,
        )
    }

    fun loadFirstPage(clearExisting: Boolean = false) {
        if (session.isLoading) return
        scope.launch {
            if (clearExisting) {
                session.items = emptyList()
                session.nextCursor = null
            }
            session.isLoading = true
            session.isLoadingMore = false
            session.isEmptyResult = false
            session.error = ""
            session.loadMoreError = ""
            try {
                val page = if (isImageLookup) {
                    val payload = GalleryListSessionRegistry.getImageLookup(imageLookupSessionId)
                        ?: throw IllegalStateException("以图搜本图片会话已失效，请重新选图")
                    controller.engine.apiClient.searchByImage(
                        imageBytes = payload.bytes,
                        fileName = payload.fileName,
                        useSimilarity = payload.useSimilarity,
                        coversOnly = payload.coversOnly,
                        showExpunged = session.lookupShowExpungedOverride ?: payload.showExpunged,
                    )
                } else {
                    controller.engine.apiClient.fetchGalleryList(buildQuery(nextCursor = null))
                }
                val filtered = if (isImageLookup) {
                    page.items
                } else {
                    val hasFilters = EhGalleryFilter.hasActiveFilters(effectiveOnlyChinese, effectiveHideAi, uiPrefs.blockedTags)
                    val serverTokens = EhGalleryFilter.toServerExclusionTokens(
                        blockedTags = uiPrefs.blockedTags,
                        hideAi = effectiveHideAi,
                        translator = controller.engine.tagTranslator,
                    )
                    val expectedBlocked = uiPrefs.blockedTags.count { it.isNotBlank() } + (if (effectiveHideAi) 1 else 0)
                    val requireComplete = expectedBlocked > 0 && serverTokens.size < expectedBlocked
                    val enriched = controller.engine.enrichGalleryTagsIfNeeded(
                        items = page.items,
                        forceEnrichTagless = hasFilters,
                        requireCompleteTags = requireComplete,
                    )
                    EhGalleryFilter.filterGalleries(
                        items = enriched,
                        onlyChinese = effectiveOnlyChinese,
                        hideAi = effectiveHideAi,
                        blockedTags = uiPrefs.blockedTags,
                        translator = controller.engine.tagTranslator,
                    )
                }
                session.items = filtered
                session.nextCursor = page.nextCursor
                if (isImageLookup) {
                    session.resolvedLookupUrl = page.resolvedLookupUrl
                }
                session.isEmptyResult = filtered.isEmpty()
                session.hasLoadedOnce = true
                if (filtered.isNotEmpty()) {
                    controller.engine.prewarmCoverUrls(filtered.map { it.coverUrl })
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                session.hasLoadedOnce = true
                session.error = err.message ?: err::class.java.simpleName
            } finally {
                session.isLoading = false
            }
        }
    }

    fun loadMore() {
        val cursor = session.nextCursor ?: return
        if (session.isLoading || session.isLoadingMore) return
        val lookupBaseUrl = session.resolvedLookupUrl
        if (isImageLookup && lookupBaseUrl.isNullOrBlank()) return
        scope.launch {
            session.isLoadingMore = true
            session.loadMoreError = ""
            try {
                val page = if (isImageLookup && !lookupBaseUrl.isNullOrBlank()) {
                    controller.engine.apiClient.fetchGalleryListByUrl(lookupBaseUrl, nextCursor = cursor)
                } else {
                    controller.engine.apiClient.fetchGalleryList(buildQuery(nextCursor = cursor))
                }
                val filtered = if (isImageLookup) {
                    page.items
                } else {
                    val hasFilters = EhGalleryFilter.hasActiveFilters(effectiveOnlyChinese, effectiveHideAi, uiPrefs.blockedTags)
                    val serverTokens = EhGalleryFilter.toServerExclusionTokens(
                        blockedTags = uiPrefs.blockedTags,
                        hideAi = effectiveHideAi,
                        translator = controller.engine.tagTranslator,
                    )
                    val expectedBlocked = uiPrefs.blockedTags.count { it.isNotBlank() } + (if (effectiveHideAi) 1 else 0)
                    val requireComplete = expectedBlocked > 0 && serverTokens.size < expectedBlocked
                    val enriched = controller.engine.enrichGalleryTagsIfNeeded(
                        items = page.items,
                        forceEnrichTagless = hasFilters,
                        requireCompleteTags = requireComplete,
                    )
                    EhGalleryFilter.filterGalleries(
                        items = enriched,
                        onlyChinese = effectiveOnlyChinese,
                        hideAi = effectiveHideAi,
                        blockedTags = uiPrefs.blockedTags,
                        translator = controller.engine.tagTranslator,
                    )
                }
                val seen = session.items.mapTo(HashSet()) { it.gid }
                session.items = session.items + filtered.filter { it.gid !in seen }
                session.nextCursor = page.nextCursor
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                session.loadMoreError = err.message ?: err::class.java.simpleName
            } finally {
                session.isLoadingMore = false
            }
        }
    }

    LaunchedEffect(sessionKey) {
        if (!session.hasLoadedOnce && !session.isLoading) {
            loadFirstPage()
        }
    }

    LaunchedEffect(uiPrefs.blockedTags, effectiveOnlyChinese, effectiveHideAi) {
        if (!isImageLookup && session.items.isNotEmpty()) {
            val pruned = EhGalleryFilter.filterGalleries(
                items = session.items,
                onlyChinese = effectiveOnlyChinese,
                hideAi = effectiveHideAi,
                blockedTags = uiPrefs.blockedTags,
                translator = controller.engine.tagTranslator,
            )
            if (pruned.size != session.items.size) {
                session.items = pruned
                session.isEmptyResult = pruned.isEmpty() && !session.isLoading
            }
        }
    }

    LaunchedEffect(gridState, session.items.size, session.nextCursor, session.loadMoreError) {
        snapshotFlow {
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val total = gridState.layoutInfo.totalItemsCount
            total > 0 && lastVisible >= total - 6
        }
            .distinctUntilChanged()
            .collect { nearEnd ->
                if (nearEnd && session.nextCursor != null && session.loadMoreError.isBlank()) {
                    loadMore()
                }
            }
    }

    val hasLocalFilter = session.selectedCategories.isNotEmpty() ||
        session.minRating > 0 || session.minPages > 0 || session.maxPages > 0 ||
        session.showExpunged || !session.jump.isNullOrBlank() || session.range != null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        val openSearch = {
            onOpenSearchWithContext(
                keyword,
                session.selectedCategories,
                session.minRating,
                session.minPages,
                session.maxPages,
                session.showExpunged,
            )
        }
        HitonseeTopBar(
            title = title.ifBlank { keyword.ifBlank { "搜索结果" } },
            subtitle = when {
                isImageLookup -> "官方以图搜本"
                keyword.isNotBlank() && keyword != title -> keyword
                else -> null
            },
            onBack = onBack,
            onTitleClick = openSearch,
            actions = {
                if (!isImageLookup) {
                    IconButton(onClick = { showFilterSheet = true }, modifier = Modifier.size(40.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.FilterList,
                                contentDescription = "筛选",
                                tint = if (hasLocalFilter) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f),
                                modifier = Modifier.size(21.dp),
                            )
                            if (hasLocalFilter) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary),
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = { showQuickSearchSheet = true },
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.LibraryBooks,
                            contentDescription = "书签栏",
                            tint = if (quickSearchBookmarks.isNotEmpty()) {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f)
                            } else {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
                            },
                            modifier = Modifier.size(20.dp),
                        )
                    }
                } else {
                    IconButton(
                        onClick = { onOpenImageSearchWorkbench(ImageSearchEngine.SOUTUBOT, imageLookupSessionId) },
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            Icons.Rounded.ImageSearch,
                            contentDescription = "用多引擎识图工作台继续反查",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                IconButton(
                    onClick = openSearch,
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        Icons.Rounded.Search,
                        contentDescription = "编辑或追加搜索标签",
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.84f),
                        modifier = Modifier.size(21.dp),
                    )
                }
            },
        )

        HitonseePullToRefreshBox(
            isRefreshing = session.isLoading && session.items.isNotEmpty(),
            isError = session.error.isNotBlank(),
            onRefresh = { loadFirstPage() },
            modifier = Modifier.fillMaxSize(),
        ) {
            val cols = resolvedCols
            when {
                session.isLoading && session.items.isEmpty() -> {
                    IgonsoGallerySkeletonGrid(columns = cols, bottomPaddingDp = 24)
                }
                session.error.isNotBlank() && session.items.isEmpty() -> {
                    val lookupPayload = remember(imageLookupSessionId) {
                        if (isImageLookup) GalleryListSessionRegistry.getImageLookup(imageLookupSessionId) else null
                    }
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CleanEmptyBlock(
                            icon = Icons.Rounded.WarningAmber,
                            title = if (isImageLookup) "官方以图搜本失败" else "列表加载失败",
                            subtitle = session.error,
                            iconTint = OledColors.Danger,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Button(onClick = { loadFirstPage() }, shape = RoundedCornerShape(10.dp)) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("重试")
                                }
                                if (isImageLookup) {
                                    WorkbenchImageLookupActionRow(
                                        onOpenEngine = { engine ->
                                            onOpenImageSearchWorkbench(engine, imageLookupSessionId)
                                        },
                                        onShareImage = lookupPayload?.let { payload ->
                                            {
                                                scope.launch {
                                                    shareLookupImageExternally(
                                                        context = context,
                                                        bytes = payload.bytes,
                                                        fileName = payload.fileName,
                                                        suppressAutoLock = suppressAutoLock,
                                                    )
                                                }
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
                session.isEmptyResult && session.items.isEmpty() -> {
                    val lookupPayload = remember(imageLookupSessionId) {
                        if (isImageLookup) GalleryListSessionRegistry.getImageLookup(imageLookupSessionId) else null
                    }
                    val effectiveExpunged = session.lookupShowExpungedOverride ?: (lookupPayload?.showExpunged ?: false)
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CleanEmptyBlock(
                            icon = Icons.Rounded.SearchOff,
                            title = if (isImageLookup) "未找到匹配的原画廊" else "没有找到符合条件的画廊",
                            subtitle = if (isImageLookup) {
                                "官方反查对局部裁剪截图、重压水印图或表/里站差异较敏感；点击下方引擎将直接打开内置识图工作台并自动带入当前图片"
                            } else {
                                "可尝试调整筛选条件或换个标签"
                            },
                        ) {
                            if (isImageLookup) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    if (!effectiveExpunged) {
                                        Button(
                                            onClick = {
                                                session.lookupShowExpungedOverride = true
                                                loadFirstPage(clearExisting = true)
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                        ) {
                                            Text("包含已删除画廊重试")
                                        }
                                    } else {
                                        OutlinedButton(onClick = { loadFirstPage() }, shape = RoundedCornerShape(10.dp)) {
                                            Text("刷新重试")
                                        }
                                    }
                                    WorkbenchImageLookupActionRow(
                                        onOpenEngine = { engine ->
                                            onOpenImageSearchWorkbench(engine, imageLookupSessionId)
                                        },
                                        onShareImage = lookupPayload?.let { payload ->
                                            {
                                                scope.launch {
                                                    shareLookupImageExternally(
                                                        context = context,
                                                        bytes = payload.bytes,
                                                        fileName = payload.fileName,
                                                        suppressAutoLock = suppressAutoLock,
                                                    )
                                                }
                                            }
                                        },
                                    )
                                }
                            } else {
                                OutlinedButton(onClick = { loadFirstPage() }, shape = RoundedCornerShape(10.dp)) {
                                    Text("刷新重试")
                                }
                            }
                        }
                    }
                }
                else -> {
                    val isGridScrolling = remember(gridState) { { gridState.isScrollInProgress } }
                    CompositionLocalProvider(LocalGridScrolling provides isGridScrolling) {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(cols),
                            contentPadding = PaddingValues(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(session.items, key = { it.gid }, contentType = { "gallery_card" }) { gallery ->
                                IgonsoGalleryCard(
                                    engine = controller.engine,
                                    summary = gallery,
                                    progressPage = progressByGid[gallery.gid],
                                    isDownloaded = gallery.gid in downloadedGids,
                                    columns = cols,
                                    onClick = { onOpenDetail(gallery.gid, gallery.token, gallery.coverUrl) },
                                    onLongClick = { longPressedGallery = gallery },
                                )
                            }
                            if (session.isLoadingMore) {
                                item(span = { GridItemSpan(cols) }) {
                                    Box(Modifier.fillMaxWidth().padding(vertical = 18.dp), contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                                    }
                                }
                            } else if (session.loadMoreError.isNotBlank()) {
                                item(span = { GridItemSpan(cols) }) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text("加载更多失败：${session.loadMoreError}", color = OledColors.Danger, fontSize = 11.sp)
                                        OutlinedButton(onClick = { loadMore() }, shape = RoundedCornerShape(10.dp)) {
                                            Text("重试下一页", fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    HitonseeLazyGridFastScrollOverlay(
                        gridState = gridState,
                        itemCount = session.items.size,
                        columns = cols,
                        bottomPadding = 12.dp,
                    )
                }
            }
        }
    }

    // Long-press Quick Action Sheet
    longPressedGallery?.let { item ->
        val isFav = item.favoriteSlot != null
        HitonseeBottomSheet(
            onDismissRequest = { longPressedGallery = null },
            scrollable = false,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                    Box(
                        modifier = Modifier.width(60.dp).aspectRatio(0.71f).clip(RoundedCornerShape(6.dp)),
                    ) {
                        EhAsyncBitmapImage(controller.engine, item.coverUrl, contentDescription = item.title, modifier = Modifier.fillMaxSize(), allowTapRetry = false)
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(item.titleJpn.ifBlank { item.title }, color = OledColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(item.category.zhLabel, color = OledColors.TextSecondary, fontSize = 11.5.sp)
                            if (item.pages > 0) Text("· ${item.pages}P", color = OledColors.TextSecondary, fontSize = 11.5.sp)
                            if (item.rating > 0f) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Star, contentDescription = null, tint = OledColors.Warning, modifier = Modifier.size(12.dp))
                                    Spacer(Modifier.width(2.dp))
                                    Text("%.1f".format(item.rating), color = OledColors.TextPrimary, fontSize = 11.5.sp)
                                }
                            }
                        }
                    }
                }
                HitonseeDivider()
                Button(
                    onClick = {
                        longPressedGallery = null
                        onOpenDetail(item.gid, item.token, item.coverUrl)
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("打开画廊详情", fontWeight = FontWeight.SemiBold)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(10.dp)).clickable {
                            longPressedGallery = null
                            if (!labState.authCookie.isLoggedIn) {
                                Toast.makeText(context, "请先登录后使用云端收藏", Toast.LENGTH_SHORT).show()
                                onOpenLogin()
                            } else {
                                controller.updateGalleryFavorite(item.gid, item.token, if (isFav) null else 0) { _, msg ->
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                    ) {
                        Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, contentDescription = null, tint = if (isFav) OledColors.Danger else MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isFav) "取消收藏" else "快速收藏", color = OledColors.TextPrimary, fontSize = 12.5.sp)
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(10.dp)).clickable {
                            val url = "${labState.config.site.baseUrl}/g/${item.gid}/${item.token}/"
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("gallery_url", url))
                            longPressedGallery = null
                            Toast.makeText(context, "已复制画廊链接", Toast.LENGTH_SHORT).show()
                        },
                    ) {
                        Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = OledColors.TextPrimary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("复制链接", color = OledColors.TextPrimary, fontSize = 12.5.sp)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    // Scoped Quick Filter Sheet (only affects this stacked list!)
    if (showFilterSheet) {
        var draftCats by remember(session.selectedCategories) { mutableStateOf(session.selectedCategories) }
        var draftMinRating by remember(session.minRating) { mutableIntStateOf(session.minRating) }
        var draftMinPages by remember(session.minPages) { mutableStateOf(if (session.minPages > 0) session.minPages.toString() else "") }
        var draftMaxPages by remember(session.maxPages) { mutableStateOf(if (session.maxPages > 0) session.maxPages.toString() else "") }
        var draftExpunged by remember(session.showExpunged) { mutableStateOf(session.showExpunged) }
        var draftJump by remember(session.jump) { mutableStateOf(session.jump.orEmpty()) }
        var draftRange by remember(session.range) { mutableStateOf(session.range?.toString().orEmpty()) }

        HitonseeBottomSheet(
            onDismissRequest = { showFilterSheet = false },
            scrollable = true,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("当前列表筛选", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    TextButton(
                        onClick = {
                            draftCats = emptySet()
                            draftMinRating = 0
                            draftMinPages = ""
                            draftMaxPages = ""
                            draftExpunged = false
                            draftJump = ""
                            draftRange = ""
                        },
                    ) { Text("重置") }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("最低评分", color = OledColors.TextSecondary, fontSize = 12.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        listOf(0 to "不限", 2 to "≥2★", 3 to "≥3★", 4 to "≥4★", 5 to "5★").forEach { (r, label) ->
                            HitonseeTagChip(label = label, selected = draftMinRating == r, onClick = { draftMinRating = r })
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draftMinPages,
                        onValueChange = { draftMinPages = it.filter(Char::isDigit).take(5) },
                        label = { Text("最少页数", fontSize = 11.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        colors = igonsoTextFieldColors(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = draftMaxPages,
                        onValueChange = { draftMaxPages = it.filter(Char::isDigit).take(5) },
                        label = { Text("最多页数", fontSize = 11.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        colors = igonsoTextFieldColors(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }

                HitonseeSectionCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("包含已删除画廊 (f_sh)", color = OledColors.TextPrimary, fontSize = 13.5.sp)
                        Switch(checked = draftExpunged, onCheckedChange = { draftExpunged = it })
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("按日期 / 时间跨度直跳", color = OledColors.TextSecondary, fontSize = 12.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        listOf("" to "最新", "1d" to "1天前", "1w" to "1周前", "1m" to "1月前", "6m" to "半年前", "1y" to "1年前").forEach { (code, label) ->
                            HitonseeTagChip(
                                label = label,
                                selected = draftJump == code && draftRange.isBlank(),
                                onClick = {
                                    draftJump = code
                                    draftRange = ""
                                },
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = draftJump,
                            onValueChange = {
                                draftJump = it.trim().take(12)
                                if (draftJump.isNotEmpty()) draftRange = ""
                            },
                            label = { Text("指定日期 YYYY-MM-DD", fontSize = 11.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            colors = igonsoTextFieldColors(),
                            modifier = Modifier.weight(1.35f),
                        )
                        OutlinedTextField(
                            value = draftRange,
                            onValueChange = { raw ->
                                val digits = raw.filter(Char::isDigit).take(3)
                                draftRange = digits
                                if (digits.isNotEmpty()) draftJump = ""
                            },
                            label = { Text("位置 %", fontSize = 11.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            colors = igonsoTextFieldColors(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(0.85f),
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("官方分类", color = OledColors.TextSecondary, fontSize = 12.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        officialCategories.forEach { cat ->
                            val active = cat in draftCats
                            HitonseeTagChip(
                                label = cat.zhLabel,
                                selected = active,
                                onClick = { draftCats = if (active) draftCats - cat else draftCats + cat },
                            )
                        }
                    }
                }

                Button(
                    onClick = {
                        showFilterSheet = false
                        val minP = draftMinPages.toIntOrNull() ?: 0
                        val maxP = draftMaxPages.toIntOrNull() ?: 0
                        val (sMin, sMax) = if (minP > 0 && maxP > 0 && minP > maxP) maxP to minP else minP to maxP
                        session.selectedCategories = draftCats
                        session.minRating = draftMinRating
                        session.minPages = sMin
                        session.maxPages = sMax
                        session.showExpunged = draftExpunged
                        session.jump = draftJump.trim().takeIf { it.isNotEmpty() }
                        session.range = draftRange.toIntOrNull()?.coerceIn(0, 100)
                        session.resumeCursor = null
                        loadFirstPage(clearExisting = true)
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                ) {
                    Text("应用筛选", fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    // Unified EhViewer-grade Quick Search Bookmark Bar (save current view OR jump to any other bookmark!)
    if (showQuickSearchSheet) {
        QuickSearchBookmarksSheet(
            controller = controller,
            currentView = QuickSearchCurrentView(
                defaultName = title.ifBlank { keyword.ifBlank { "搜索书签" } }.take(48),
                tab = SearchTab.FRONT,
                keyword = keyword,
                categories = session.selectedCategories,
                minRating = session.minRating,
                minPages = session.minPages,
                maxPages = session.maxPages,
                showExpunged = session.showExpunged,
                onlyChinese = effectiveOnlyChinese,
                hideAi = effectiveHideAi,
                nextCursor = session.nextCursor,
                jump = session.jump,
                range = session.range,
            ),
            onDismiss = { showQuickSearchSheet = false },
            onSelectBookmark = onOpenBookmark,
            onEditBookmark = onEditBookmark,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorkbenchImageLookupActionRow(
    onOpenEngine: (ImageSearchEngine) -> Unit,
    onShareImage: (() -> Unit)?,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "内置多引擎识图工作台（自动带图）",
            color = OledColors.TextMuted,
            fontSize = 11.5.sp,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                ImageSearchEngine.SOUTUBOT,
                ImageSearchEngine.SAUCENAO,
                ImageSearchEngine.YANDEX,
                ImageSearchEngine.ASCII2D,
            ).forEach { engine ->
                HitonseeTagChip(
                    label = engine.label,
                    selected = engine == ImageSearchEngine.SOUTUBOT,
                    onClick = { onOpenEngine(engine) },
                )
            }
            if (onShareImage != null) {
                OutlinedButton(
                    onClick = onShareImage,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("分享给其他应用", fontSize = 12.sp)
                }
            }
        }
    }
}
