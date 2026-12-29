package com.igonso.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.igonso.app.data.DownloadStatus
import com.igonso.app.data.IgonsoEngine
import com.igonso.app.ui.components.EditorialChannelBar
import com.igonso.app.ui.components.IgonsoGalleryCard
import com.igonso.app.ui.components.IgonsoGallerySkeletonGrid
import com.igonso.app.ui.components.IgonsoShimmerBox
import com.igonso.app.ui.components.igonsoTextFieldColors
import com.igonso.app.ui.components.igonsoTextFieldColors
import com.igonso.app.ui.components.specularRimBrush
import com.igonso.app.ui.theme.OledColors
import com.igonso.app.ui.viewmodel.IgonsoController
import com.igonso.eh.model.EhCategory
import com.igonso.eh.model.EhSite
import com.igonso.eh.model.GallerySummary
import com.igonso.eh.model.SearchTab
import com.igonso.eh.model.SpriteRegion
import com.igonso.eh.model.ToplistPeriod
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
fun EhAsyncBitmapImage(
    engine: IgonsoEngine,
    url: String,
    sprite: SpriteRegion? = null,
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    allowTapRetry: Boolean = true,
) {
    var retryTick by remember(url, sprite) { mutableIntStateOf(0) }
    val ramCached = remember(url, sprite) { engine.getCachedCoverBitmap(url, sprite) }
    val loadState by produceState<Pair<Bitmap?, Boolean>>(
        initialValue = ramCached to (ramCached == null),
        url,
        sprite,
        retryTick,
    ) {
        if (ramCached != null && !ramCached.isRecycled) {
            value = ramCached to false
            return@produceState
        }
        value = null to true
        var bmp = engine.loadCoverOrSprite(url, sprite)
        if (bmp == null && url.isNotBlank()) {
            delay(500L)
            bmp = engine.loadCoverOrSprite(url, sprite)
        }
        value = bmp to false
    }
    val (rawBmp, isLoading) = loadState
    val bmp = rawBmp?.takeIf { !it.isRecycled }
    Box(
        modifier = modifier
            .background(OledColors.SurfaceElevated)
            .let { base ->
                if (allowTapRetry && bmp == null && !isLoading) base.clickable { retryTick++ } else base
            },
        contentAlignment = Alignment.Center,
    ) {
        when {
            bmp != null -> {
                val imgBmp = remember(bmp) { bmp.asImageBitmap() }
                Image(
                    bitmap = imgBmp,
                    contentDescription = contentDescription,
                    contentScale = contentScale,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            isLoading -> {
                IgonsoShimmerBox(modifier = Modifier.fillMaxSize())
            }
            else -> {
                Text(if (allowTapRetry) "重试" else "加载失败", color = OledColors.TextSecondary, fontSize = 10.sp)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BrowseScreen(
    controller: IgonsoController,
    scrollToTopNonce: Int = 0,
    onOpenDetail: (Long, String, String) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenDevConsole: () -> Unit,
    onOpenLogin: () -> Unit = {},
    bottomPaddingDp: Int = 88,
) {
    val state by controller.browse.collectAsState()
    val labState by controller.lab.collectAsState()
    val uiPrefs by controller.uiPrefs.collectAsState()
    val history by controller.readHistory.collectAsState()
    val downloadTasks by controller.downloadTasks.collectAsState()
    val context = LocalContext.current
    val gridState = rememberLazyGridState()
    var showFilterSheet by remember { mutableStateOf(false) }
    var longPressedGallery by remember { mutableStateOf<GallerySummary?>(null) }

    val progressByGid = remember(history) { history.associate { it.gid to it.lastPage } }
    val downloadedGids = remember(downloadTasks) {
        downloadTasks.filter { it.status == DownloadStatus.COMPLETED }.mapTo(HashSet()) { it.gid }
    }
    val hasActiveFilter = uiPrefs.onlyChinese || uiPrefs.hideAi ||
        state.selectedCategories.isNotEmpty() || state.minRating > 0 ||
        state.minPages > 0 || state.maxPages > 0 || state.showExpunged

    LaunchedEffect(Unit) {
        if (state.items.isEmpty() && !state.isLoading && state.error.isBlank() && !state.isEmptyResult) {
            controller.refreshBrowse()
        }
    }

    LaunchedEffect(scrollToTopNonce) {
        if (scrollToTopNonce > 0) {
            gridState.animateScrollToItem(0)
        }
    }

    LaunchedEffect(gridState, state.items.size, state.nextCursor, state.tab, state.toplistHasMore, state.loadMoreError) {
        snapshotFlow {
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val total = gridState.layoutInfo.totalItemsCount
            total > 0 && lastVisible >= total - 6
        }
            .distinctUntilChanged()
            .collect { nearEnd ->
                val canLoadMore = (state.nextCursor != null || (state.tab == SearchTab.TOPLIST && state.toplistHasMore))
                if (nearEnd && canLoadMore && state.loadMoreError.isBlank()) {
                    controller.loadMoreBrowse()
                }
            }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OledColors.Background),
    ) {
        // Editorial Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EditorialChannelBar(
                items = SearchTab.entries,
                selected = state.tab,
                labelOf = { it.label },
                onSelect = { controller.selectTab(it) },
                modifier = Modifier.weight(1f),
            )

            // Quick EH / EX site badge (tappable when ExHentai is unlocked!)
            if (labState.authCookie.hasExAccess) {
                val isEx = labState.config.site == EhSite.EX_HENTAI
                Surface(
                    shape = RoundedCornerShape(7.dp),
                    color = if (isEx) MaterialTheme.colorScheme.primaryContainer else OledColors.SurfaceElevated,
                    border = BorderStroke(1.dp, specularRimBrush(accent = if (isEx) MaterialTheme.colorScheme.primary else null)),
                    modifier = Modifier.clickable {
                        controller.updateSite(if (isEx) EhSite.E_HENTAI else EhSite.EX_HENTAI)
                    },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.SwapHoriz,
                            contentDescription = null,
                            tint = if (isEx) MaterialTheme.colorScheme.primary else OledColors.TextSecondary,
                            modifier = Modifier.size(13.dp),
                        )
                        Spacer(Modifier.width(2.dp))
                        Text(
                            if (isEx) "里站" else "表站",
                            color = if (isEx) MaterialTheme.colorScheme.primary else OledColors.TextSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            if (state.tab != SearchTab.TOPLIST) {
                IconButton(
                    onClick = { showFilterSheet = true },
                    modifier = Modifier.size(38.dp).testTag("browse_filter_btn"),
                ) {
                    Box {
                        Icon(
                            Icons.Rounded.FilterList,
                            contentDescription = "快速筛选",
                            tint = if (hasActiveFilter) MaterialTheme.colorScheme.primary else OledColors.TextPrimary,
                            modifier = Modifier.size(21.dp),
                        )
                        if (hasActiveFilter) {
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
            }

            IconButton(
                onClick = onOpenSearch,
                modifier = Modifier.size(38.dp).testTag("browse_search_btn"),
            ) {
                Icon(
                    Icons.Rounded.Search,
                    contentDescription = "搜索与以图搜本",
                    tint = OledColors.TextPrimary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        // Sub-bar: Toplist period selector OR active search/filter summary bar
        if (state.tab == SearchTab.TOPLIST) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ToplistPeriod.entries.forEach { period ->
                    val selected = state.toplistPeriod == period
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else OledColors.Surface,
                        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else OledColors.Hairline),
                        modifier = Modifier.clickable { controller.selectToplistPeriod(period) },
                    ) {
                        Text(
                            text = period.label,
                            color = if (selected) MaterialTheme.colorScheme.primary else OledColors.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        } else if (state.keyword.isNotBlank() || state.isImageLookupResult || hasActiveFilter) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.isImageLookupResult) {
                    ActivePill("以图搜本结果", icon = Icons.Rounded.ImageSearch) {
                        controller.selectTab(SearchTab.POPULAR)
                    }
                }
                if (state.keyword.isNotBlank()) {
                    ActivePill("搜: ${state.keyword}") {
                        controller.clearKeyword()
                    }
                }
                if (uiPrefs.onlyChinese) {
                    ActivePill("仅中文") {
                        controller.applyQuickFilters(
                            state.selectedCategories, state.minRating, state.minPages, state.maxPages, state.showExpunged,
                            onlyChinese = false, hideAi = uiPrefs.hideAi,
                        )
                    }
                }
                if (uiPrefs.hideAi) {
                    ActivePill("屏蔽 AI") {
                        controller.applyQuickFilters(
                            state.selectedCategories, state.minRating, state.minPages, state.maxPages, state.showExpunged,
                            onlyChinese = uiPrefs.onlyChinese, hideAi = false,
                        )
                    }
                }
                if (state.minRating >= 2) {
                    ActivePill("≥${state.minRating}★") {
                        controller.applyQuickFilters(
                            state.selectedCategories, 0, state.minPages, state.maxPages, state.showExpunged,
                            onlyChinese = uiPrefs.onlyChinese, hideAi = uiPrefs.hideAi,
                        )
                    }
                }
                if (state.minPages > 0 || state.maxPages > 0) {
                    val rangeLabel = when {
                        state.minPages > 0 && state.maxPages > 0 -> "${state.minPages}~${state.maxPages}P"
                        state.minPages > 0 -> "≥${state.minPages}P"
                        else -> "≤${state.maxPages}P"
                    }
                    ActivePill(rangeLabel) {
                        controller.applyQuickFilters(
                            state.selectedCategories, state.minRating, 0, 0, state.showExpunged,
                            onlyChinese = uiPrefs.onlyChinese, hideAi = uiPrefs.hideAi,
                        )
                    }
                }
                if (state.showExpunged) {
                    ActivePill("含已删画廊") {
                        controller.applyQuickFilters(
                            state.selectedCategories, state.minRating, state.minPages, state.maxPages, false,
                            onlyChinese = uiPrefs.onlyChinese, hideAi = uiPrefs.hideAi,
                        )
                    }
                }
                if (state.selectedCategories.isNotEmpty()) {
                    ActivePill("${state.selectedCategories.size} 个分类") {
                        controller.applyQuickFilters(
                            emptySet(), state.minRating, state.minPages, state.maxPages, state.showExpunged,
                            onlyChinese = uiPrefs.onlyChinese, hideAi = uiPrefs.hideAi,
                        )
                    }
                }
            }
        }

        // Non-blocking error banner when refreshing fails with existing items on screen
        if (state.error.isNotBlank() && state.items.isNotEmpty()) {
            Surface(
                color = OledColors.Danger.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, OledColors.Danger.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = state.error,
                        color = OledColors.Danger,
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "重试",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { controller.refreshBrowse() },
                    )
                }
            }
        }

        // Logged-out WATCHED tab prompt (use if/else — NEVER non-local `return`, which skipped ModalBottomSheet!)
        if (state.tab == SearchTab.WATCHED && !labState.authCookie.isLoggedIn) {
            Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icons.Rounded.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp))
                    Text("登录后查看「关注订阅」动态", color = OledColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text("自动聚合你在 E-Hentai 订阅的画师、社团与标签更新", color = OledColors.TextSecondary, fontSize = 12.sp)
                    Button(onClick = onOpenLogin, shape = RoundedCornerShape(10.dp)) {
                        Text("去登录账号")
                    }
                }
            }
        } else {
            // Pull-to-refresh adaptive grid
            PullToRefreshBox(
                isRefreshing = state.isLoading && state.items.isNotEmpty(),
                onRefresh = { controller.refreshBrowse() },
                modifier = Modifier.fillMaxSize(),
            ) {
                when {
                    state.isLoading && state.items.isEmpty() -> {
                        IgonsoGallerySkeletonGrid(
                            columns = uiPrefs.gridColumns,
                            bottomPaddingDp = bottomPaddingDp,
                        )
                    }
                    state.error.isNotBlank() && state.items.isEmpty() -> {
                        val lowerErr = state.error.lowercase()
                        val isQuota = lowerErr.contains("509") || lowerErr.contains("配额")
                        val isSadPanda = lowerErr.contains("sad panda") || lowerErr.contains("igneous")
                        val isBan = lowerErr.contains("ban") || lowerErr.contains("封禁")
                        val headline = when {
                            isQuota -> "图片配额已达上限 (509)"
                            isSadPanda -> "ExHentai 里站需要有效登录权限"
                            isBan -> "当前 IP 已被临时限流"
                            else -> "加载失败"
                        }
                        val hint = when {
                            isQuota -> "后台下载与预取已自动暂停。可等待配额恢复、前往网络实验室切换代理，或使用免费账号登录。"
                            isSadPanda -> "当前 Cookie 尚未获得里站 igneous 权限，请重新验证账号或切回 E-Hentai 表站。"
                            isBan -> "请求过于频繁或共享出口 IP 被限，请稍候片刻或切换网络通道后再试。"
                            else -> state.error
                        }
                        Box(
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = OledColors.Danger.copy(alpha = 0.14f),
                                    modifier = Modifier.size(52.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Rounded.WarningAmber,
                                            contentDescription = null,
                                            tint = OledColors.Danger,
                                            modifier = Modifier.size(26.dp),
                                        )
                                    }
                                }
                                Text(headline, color = OledColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                Text(
                                    text = hint,
                                    color = OledColors.TextSecondary,
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Center,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(onClick = { controller.refreshBrowse() }, shape = RoundedCornerShape(10.dp)) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("重试")
                                    }
                                    if (isSadPanda) {
                                        OutlinedButton(onClick = onOpenLogin, shape = RoundedCornerShape(10.dp)) {
                                            Text("账号验证")
                                        }
                                    } else {
                                        OutlinedButton(onClick = onOpenDevConsole, shape = RoundedCornerShape(10.dp)) {
                                            Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(15.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("网络设置")
                                        }
                                    }
                                }
                            }
                        }
                    }
                    state.isEmptyResult && state.items.isEmpty() -> {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = if (state.isImageLookupResult) "以图搜本未找到匹配画廊" else "没有找到符合条件的画廊",
                                    color = OledColors.TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp,
                                )
                                Text(
                                    text = "可尝试放宽筛选条件、更换关键词或刷新重试",
                                    color = OledColors.TextSecondary,
                                    fontSize = 12.sp,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (hasActiveFilter || state.keyword.isNotBlank() || state.isImageLookupResult) {
                                        Button(onClick = { controller.resetAllFilters() }) {
                                            Text("清除全部筛选")
                                        }
                                    }
                                    OutlinedButton(onClick = { controller.refreshBrowse() }) {
                                        Text("刷新重试")
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        val cols = uiPrefs.gridColumns.coerceIn(2, 3)
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(cols),
                            contentPadding = PaddingValues(
                                start = 12.dp,
                                end = 12.dp,
                                top = 6.dp,
                                bottom = bottomPaddingDp.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(state.items, key = { it.gid }) { gallery ->
                                IgonsoGalleryCard(
                                    engine = controller.engine,
                                    summary = gallery,
                                    progressPage = progressByGid[gallery.gid],
                                    isDownloaded = gallery.gid in downloadedGids,
                                    onClick = { onOpenDetail(gallery.gid, gallery.token, gallery.coverUrl) },
                                    onLongClick = { longPressedGallery = gallery },
                                )
                            }
                            if (state.isLoadingMore) {
                                item(span = { GridItemSpan(cols) }) {
                                    Box(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                                    }
                                }
                            } else if (state.loadMoreError.isNotBlank()) {
                                item(span = { GridItemSpan(cols) }) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text("加载更多失败：${state.loadMoreError}", color = OledColors.Danger, fontSize = 11.sp)
                                        OutlinedButton(onClick = { controller.loadMoreBrowse() }, shape = RoundedCornerShape(8.dp)) {
                                            Text("重试下一页", fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    longPressedGallery?.let { item ->
        val isFav = item.favoriteSlot != null
        ModalBottomSheet(
            onDismissRequest = { longPressedGallery = null },
            containerColor = OledColors.Surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = item.titleJpn.ifBlank { item.title },
                    color = OledColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "#${item.gid} · ${item.category.zhLabel} · ${item.pages}P",
                    color = OledColors.TextSecondary,
                    fontSize = 11.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            longPressedGallery = null
                            if (!labState.authCookie.isLoggedIn) {
                                Toast.makeText(context, "请先登录后再使用云端收藏夹", Toast.LENGTH_SHORT).show()
                                onOpenLogin()
                            } else {
                                controller.updateGalleryFavorite(
                                    gid = item.gid,
                                    token = item.token,
                                    favcat = if (isFav) null else 0,
                                ) { _, msg ->
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(
                            if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (isFav) "取消收藏" else "快速收藏", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            val url = "${state.site.baseUrl}/g/${item.gid}/${item.token}/"
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("gallery_url", url))
                            longPressedGallery = null
                            Toast.makeText(context, "已复制画廊链接", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("复制链接", fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    if (showFilterSheet) {
        var draftCats by remember(state.selectedCategories) { mutableStateOf(state.selectedCategories) }
        var draftMinRating by remember(state.minRating) { mutableIntStateOf(state.minRating) }
        var draftMinPages by remember(state.minPages) { mutableStateOf(if (state.minPages > 0) state.minPages.toString() else "") }
        var draftMaxPages by remember(state.maxPages) { mutableStateOf(if (state.maxPages > 0) state.maxPages.toString() else "") }
        var draftOnlyChinese by remember(uiPrefs.onlyChinese) { mutableStateOf(uiPrefs.onlyChinese) }
        var draftHideAi by remember(uiPrefs.hideAi) { mutableStateOf(uiPrefs.hideAi) }
        var draftExpunged by remember(state.showExpunged) { mutableStateOf(state.showExpunged) }

        ModalBottomSheet(
            onDismissRequest = { showFilterSheet = false },
            containerColor = OledColors.Surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("快速筛选", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(
                        text = "重置全部",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 12.sp,
                        modifier = Modifier.clickable {
                            draftCats = emptySet()
                            draftMinRating = 0
                            draftMinPages = ""
                            draftMaxPages = ""
                            draftOnlyChinese = false
                            draftHideAi = false
                            draftExpunged = false
                        },
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text("仅看中文汉化", color = OledColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("自动注入 language:chinese$", color = OledColors.TextSecondary, fontSize = 11.sp)
                    }
                    Switch(checked = draftOnlyChinese, onCheckedChange = { draftOnlyChinese = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text("全站屏蔽 AI 生成图", color = OledColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("自动排除 -other:\"ai generated$\"", color = OledColors.TextSecondary, fontSize = 11.sp)
                    }
                    Switch(checked = draftHideAi, onCheckedChange = { draftHideAi = it })
                }

                Text("最低评分", color = OledColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(0 to "不限", 2 to "≥2★", 3 to "≥3★", 4 to "≥4★", 5 to "5★").forEach { (r, label) ->
                        val active = draftMinRating == r
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (active) MaterialTheme.colorScheme.primaryContainer else OledColors.SurfaceElevated,
                            border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else OledColors.Hairline),
                            modifier = Modifier.clickable { draftMinRating = r },
                        ) {
                            Text(
                                text = label,
                                color = if (active) MaterialTheme.colorScheme.primary else OledColors.TextSecondary,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                            )
                        }
                    }
                }

                Text("页数区间（留空=不限）", color = OledColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draftMinPages,
                        onValueChange = { draftMinPages = it.filter(Char::isDigit).take(5) },
                        label = { Text("最少页数", fontSize = 11.sp) },
                        singleLine = true,
                        colors = igonsoTextFieldColors(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = draftMaxPages,
                        onValueChange = { draftMaxPages = it.filter(Char::isDigit).take(5) },
                        label = { Text("最多页数", fontSize = 11.sp) },
                        singleLine = true,
                        colors = igonsoTextFieldColors(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }

                Text("10 大官方分类（不选=全部）", color = OledColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    EhCategory.entries.filter { it != EhCategory.PRIVATE }.forEach { cat ->
                        val active = cat in draftCats
                        val catColor = Color(cat.colorHex)
                        Surface(
                            shape = RoundedCornerShape(7.dp),
                            color = if (active) catColor.copy(alpha = 0.25f) else OledColors.SurfaceElevated,
                            border = BorderStroke(1.dp, if (active) catColor else OledColors.Hairline),
                            modifier = Modifier.clickable {
                                draftCats = if (active) draftCats - cat else draftCats + cat
                            },
                        ) {
                            Text(
                                text = cat.zhLabel,
                                color = if (active) catColor else OledColors.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("包含已删除画廊 (f_sh)", color = OledColors.TextSecondary, fontSize = 12.sp)
                    Switch(checked = draftExpunged, onCheckedChange = { draftExpunged = it })
                }

                Button(
                    onClick = {
                        showFilterSheet = false
                        controller.applyQuickFilters(
                            categories = draftCats,
                            minRating = draftMinRating,
                            minPages = draftMinPages.toIntOrNull() ?: 0,
                            maxPages = draftMaxPages.toIntOrNull() ?: 0,
                            showExpunged = draftExpunged,
                            onlyChinese = draftOnlyChinese,
                            hideAi = draftHideAi,
                        )
                    },
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("应用筛选", fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }
}

@Composable
private fun ActivePill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onRemove: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        modifier = Modifier.clickable { onRemove() },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(4.dp))
            }
            Text(label, color = MaterialTheme.colorScheme.primary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Rounded.Close, contentDescription = "清除", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(12.dp))
        }
    }
}
