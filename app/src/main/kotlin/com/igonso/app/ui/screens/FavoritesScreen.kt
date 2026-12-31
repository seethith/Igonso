package com.igonso.app.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.igonso.app.LocalRequestNotificationPermission
import com.igonso.app.data.DownloadStatus
import com.igonso.app.ui.components.HitonseeBorderlessFilterTab
import com.igonso.app.ui.components.HitonseeBottomSheet
import com.igonso.app.ui.components.HitonseeDivider
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.igonso.app.ui.components.HitonseeLazyGridFastScrollOverlay
import com.igonso.app.ui.components.rememberSubpixelGridScroll
import com.igonso.app.ui.components.subpixelGridItem
import com.igonso.app.ui.components.HitonseePullToRefreshBox
import com.igonso.app.ui.components.HitonseeSectionCard
import com.igonso.app.ui.components.HitonseeTagChip
import com.igonso.app.ui.components.IgonsoGalleryCard
import com.igonso.app.ui.components.IgonsoGallerySkeletonGrid
import com.igonso.app.ui.components.igonsoTextFieldColors
import com.igonso.app.ui.components.rememberGalleryGridColumns
import com.igonso.app.ui.theme.OledColors
import com.igonso.app.ui.viewmodel.IgonsoController
import com.igonso.eh.model.FavoritesSortOrder
import com.igonso.eh.model.GallerySummary
import kotlinx.coroutines.flow.distinctUntilChanged

private enum class FavFilterMode(val label: String) {
    AND("同时满足"),
    OR("任一满足"),
    NOT("排除选中"),
}

private enum class FavoritesPageMode {
    FAVORITES,
    WATCHED,
}

/**
 * 1:1 Hitonsee Tab 2 (`收藏`) — Cloud Favorites + Watched Subscriptions (`关注`):
 * - Left: `[全部收藏 ▾ 数量]` + right next to it `关注` (editorial toggle)
 * - Right: Search + Multi-tag Filter (Refresh button removed — pull-to-refresh handles refresh!)
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FavoritesScreen(
    controller: IgonsoController,
    scrollToTopNonce: Int = 0,
    onOpenDetail: (Long, String, String) -> Unit,
    onOpenLogin: () -> Unit,
    bottomPaddingDp: Int = 78,
    onSelectionModeChanged: (Boolean) -> Unit = {},
) {
    val favState by controller.favorites.collectAsState()
    val watchedState by controller.watched.collectAsState()
    val myTagsState by controller.myTags.collectAsState()
    val labState by controller.lab.collectAsState()
    val uiPrefs by controller.uiPrefs.collectAsState()
    val history by controller.readHistory.collectAsState()
    val downloadTasks by controller.downloadTasks.collectAsState()
    val context = LocalContext.current
    val requestNotifPermission = LocalRequestNotificationPermission.current
    val keyboard = LocalSoftwareKeyboardController.current
    val resolvedCols = rememberGalleryGridColumns(uiPrefs.gridColumnsFavorites)

    var pageMode by rememberSaveable { mutableStateOf(FavoritesPageMode.FAVORITES) }
    var favSearchText by remember(favState.keyword) { mutableStateOf(favState.keyword) }
    var searchExpanded by remember { mutableStateOf(false) }
    var folderMenuExpanded by remember { mutableStateOf(false) }

    // Multi-select batch mode for Cloud Favorites
    var selectedFavGids by remember { mutableStateOf<Set<Long>>(emptySet()) }
    val inSelectionMode = pageMode == FavoritesPageMode.FAVORITES && selectedFavGids.isNotEmpty()
    var showBatchMoveSheet by remember { mutableStateOf(false) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(inSelectionMode) {
        onSelectionModeChanged(inSelectionMode)
    }
    DisposableEffect(Unit) {
        onDispose { onSelectionModeChanged(false) }
    }
    BackHandler(enabled = inSelectionMode) {
        selectedFavGids = emptySet()
    }

    // Official E-Hentai My Tags sheet (in Watched mode)
    var showMyTagsSheet by remember { mutableStateOf(false) }

    var showFilterSheet by remember { mutableStateOf(false) }
    var filterMode by remember { mutableStateOf(FavFilterMode.AND) }
    var selectedFilterTags by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedFilterUploaders by remember { mutableStateOf<Set<String>>(emptySet()) }

    val favGridState = rememberLazyGridState()
    val watchedGridState = rememberLazyGridState()
    val progressByGid = remember(history) { history.associate { it.gid to it.lastPage } }
    val downloadedGids = remember(downloadTasks) {
        downloadTasks.filter { it.status == DownloadStatus.COMPLETED }.mapTo(HashSet()) { it.gid }
    }

    LaunchedEffect(scrollToTopNonce) {
        if (scrollToTopNonce > 0) {
            if (pageMode == FavoritesPageMode.WATCHED) {
                watchedGridState.animateScrollToItem(0)
            } else {
                favGridState.animateScrollToItem(0)
            }
        }
    }

    LaunchedEffect(labState.authCookie.isLoggedIn) {
        if (labState.authCookie.isLoggedIn && favState.items.isEmpty() && !favState.isLoading && favState.error.isBlank()) {
            controller.refreshFavorites()
        }
    }

    LaunchedEffect(pageMode, labState.authCookie.isLoggedIn) {
        if (pageMode == FavoritesPageMode.WATCHED && labState.authCookie.isLoggedIn &&
            !watchedState.hasLoadedOnce && !watchedState.isLoading && watchedState.items.isEmpty()
        ) {
            controller.refreshWatched()
        }
    }

    LaunchedEffect(favGridState, favState.items.size, favState.nextCursor, favState.loadMoreError) {
        snapshotFlow {
            val lastVisible = favGridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val total = favGridState.layoutInfo.totalItemsCount
            total > 0 && lastVisible >= total - 6
        }
            .distinctUntilChanged()
            .collect { nearEnd ->
                if (nearEnd && favState.nextCursor != null && favState.loadMoreError.isBlank()) {
                    controller.loadMoreFavorites()
                }
            }
    }

    LaunchedEffect(watchedGridState, watchedState.items.size, watchedState.nextCursor, watchedState.loadMoreError) {
        snapshotFlow {
            val lastVisible = watchedGridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val total = watchedGridState.layoutInfo.totalItemsCount
            total > 0 && lastVisible >= total - 6
        }
            .distinctUntilChanged()
            .collect { nearEnd ->
                if (nearEnd && watchedState.nextCursor != null && watchedState.loadMoreError.isBlank()) {
                    controller.loadMoreWatched()
                }
            }
    }

    fun resetLocalFavFilters() {
        selectedFilterTags = emptySet()
        selectedFilterUploaders = emptySet()
        filterMode = FavFilterMode.AND
    }

    val activeFilterCount = selectedFilterTags.size + selectedFilterUploaders.size
    val filteredFavItems = remember(favState.items, filterMode, selectedFilterTags, selectedFilterUploaders) {
        applyLocalFavoritesFilter(
            items = favState.items,
            mode = filterMode,
            selectedTags = selectedFilterTags,
            selectedUploaders = selectedFilterUploaders,
        )
    }

    val selectedFolder = remember(favState.selectedSlot, favState.folders) {
        favState.selectedSlot?.let { slot -> favState.folders.firstOrNull { it.slot == slot } }
    }
    val totalFolderCount = remember(favState.folders) { favState.folders.sumOf { it.count } }
    val folderTitle = selectedFolder?.name ?: "全部收藏"
    val folderCountText = when {
        selectedFolder != null && selectedFolder.count > 0 -> "${selectedFolder.count}"
        selectedFolder == null && totalFolderCount > 0 -> "$totalFolderCount"
        favState.items.isNotEmpty() -> "${favState.items.size}"
        else -> ""
    }

    val bgColor = MaterialTheme.colorScheme.background
    val density = LocalDensity.current
    var topOverlayHeightPx by remember { mutableIntStateOf(0) }
    val topOverlayHeightDp = if (topOverlayHeightPx > 0) {
        with(density) { topOverlayHeightPx.toDp() }
    } else 64.dp

    val topFeather = remember(bgColor) {
        Brush.verticalGradient(
            0.0f to bgColor.copy(alpha = 0.98f),
            0.76f to bgColor.copy(alpha = 0.90f),
            1.0f to Color.Transparent,
        )
    }

    // Hitonsee Box-Overlay layout: covers scroll smoothly underneath the feathered top bar!
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor),
    ) {
        if (!labState.authCookie.isLoggedIn) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(top = topOverlayHeightDp, bottom = bottomPaddingDp.dp),
                contentAlignment = Alignment.Center,
            ) {
                CleanEmptyBlock(
                    icon = Icons.Rounded.Person,
                    title = if (pageMode == FavoritesPageMode.WATCHED) "登录后开启「关注订阅」" else "登录同步云端收藏夹",
                    subtitle = if (pageMode == FavoritesPageMode.WATCHED) {
                        "同步你在 E-Hentai 订阅的画师、社团与标签更新"
                    } else {
                        "同步你在 E-Hentai 的 10 个云端收藏夹与阅读备注"
                    },
                ) {
                    Button(onClick = onOpenLogin, shape = RoundedCornerShape(10.dp)) {
                        Text("去登录账号", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        } else if (pageMode == FavoritesPageMode.WATCHED) {
            val cols = resolvedCols
            HitonseePullToRefreshBox(
                isRefreshing = watchedState.isLoading && watchedState.items.isNotEmpty(),
                isError = watchedState.error.isNotBlank(),
                onRefresh = { controller.refreshWatched() },
                indicatorTopPadding = topOverlayHeightDp,
                modifier = Modifier.fillMaxSize(),
            ) {
                when {
                    watchedState.isLoading && watchedState.items.isEmpty() -> {
                        IgonsoGallerySkeletonGrid(
                            columns = cols,
                            topPaddingDp = topOverlayHeightDp.value.toInt(),
                            bottomPaddingDp = bottomPaddingDp,
                        )
                    }
                    watchedState.error.isNotBlank() && watchedState.items.isEmpty() -> {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(top = topOverlayHeightDp, bottom = bottomPaddingDp.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CleanEmptyBlock(
                                icon = Icons.Rounded.Visibility,
                                title = "关注订阅加载失败",
                                subtitle = watchedState.error,
                                iconTint = OledColors.Danger,
                            ) {
                                Button(onClick = { controller.refreshWatched() }, shape = RoundedCornerShape(10.dp)) {
                                    Text("重试")
                                }
                            }
                        }
                    }
                    watchedState.items.isEmpty() -> {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(top = topOverlayHeightDp, bottom = bottomPaddingDp.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CleanEmptyBlock(
                                icon = Icons.Rounded.Visibility,
                                title = "关注列表暂无更新",
                                subtitle = "在 E-Hentai 官网「My Tags」订阅画师或标签后，最新画廊会自动汇总于此",
                            )
                        }
                    }
                    else -> {
                        val watchedSubpixel = rememberSubpixelGridScroll(watchedGridState, cols)
                        LazyVerticalGrid(
                            state = watchedGridState,
                            columns = GridCells.Fixed(cols),
                            contentPadding = PaddingValues(
                                start = 10.dp,
                                end = 10.dp,
                                top = topOverlayHeightDp,
                                bottom = bottomPaddingDp.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .nestedScroll(watchedSubpixel),
                        ) {
                            items(watchedState.items, key = { it.gid }) { g ->
                                IgonsoGalleryCard(
                                    engine = controller.engine,
                                    summary = g,
                                    progressPage = progressByGid[g.gid],
                                    isDownloaded = g.gid in downloadedGids,
                                    onClick = { onOpenDetail(g.gid, g.token, g.coverUrl) },
                                    modifier = Modifier.subpixelGridItem(watchedSubpixel),
                                )
                            }
                            if (watchedState.isLoadingMore) {
                                item(span = { GridItemSpan(cols) }) {
                                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                    }
                                }
                            } else if (watchedState.loadMoreError.isNotBlank()) {
                                item(span = { GridItemSpan(cols) }) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text("加载更多失败：${watchedState.loadMoreError}", color = OledColors.Danger, fontSize = 11.sp)
                                        OutlinedButton(onClick = { controller.loadMoreWatched() }, shape = RoundedCornerShape(10.dp)) {
                                            Text("重试下一页", fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                        HitonseeLazyGridFastScrollOverlay(
                            gridState = watchedGridState,
                            itemCount = watchedState.items.size,
                            columns = cols,
                            topPadding = topOverlayHeightDp,
                            bottomPadding = bottomPaddingDp.dp,
                        )
                    }
                }
            }
        } else {
            val cols = resolvedCols
            HitonseePullToRefreshBox(
                isRefreshing = favState.isLoading && favState.items.isNotEmpty(),
                isError = favState.error.isNotBlank(),
                onRefresh = { controller.refreshFavorites(favState.selectedSlot, favSearchText) },
                indicatorTopPadding = topOverlayHeightDp,
                modifier = Modifier.fillMaxSize(),
            ) {
                when {
                    favState.isLoading && favState.items.isEmpty() -> {
                        IgonsoGallerySkeletonGrid(
                            columns = cols,
                            topPaddingDp = topOverlayHeightDp.value.toInt(),
                            bottomPaddingDp = bottomPaddingDp,
                        )
                    }
                    favState.error.isNotBlank() && favState.items.isEmpty() -> {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(top = topOverlayHeightDp, bottom = bottomPaddingDp.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CleanEmptyBlock(
                                icon = Icons.Rounded.Bookmarks,
                                title = "云端收藏加载失败",
                                subtitle = favState.error,
                                iconTint = OledColors.Danger,
                            ) {
                                Button(onClick = { controller.refreshFavorites(favState.selectedSlot, favSearchText) }, shape = RoundedCornerShape(10.dp)) {
                                    Text("重试同步")
                                }
                            }
                        }
                    }
                    filteredFavItems.isEmpty() -> {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(top = topOverlayHeightDp, bottom = bottomPaddingDp.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CleanEmptyBlock(
                                icon = Icons.Rounded.Bookmarks,
                                title = if (activeFilterCount > 0) "已载入的 ${favState.items.size} 本中无匹配项" else "该收藏夹暂无画廊",
                                subtitle = if (activeFilterCount > 0) "可加载更多分页或调整筛选条件" else "在画廊详情页点击收藏即可加入",
                            ) {
                                if (activeFilterCount > 0 && favState.nextCursor != null) {
                                    Button(onClick = { controller.loadMoreFavorites() }, shape = RoundedCornerShape(10.dp)) {
                                        Text("加载下一页继续匹配", fontSize = 12.5.sp)
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        val favSubpixel = rememberSubpixelGridScroll(favGridState, cols)
                        LazyVerticalGrid(
                            state = favGridState,
                            columns = GridCells.Fixed(cols),
                            contentPadding = PaddingValues(
                                start = 10.dp,
                                end = 10.dp,
                                top = topOverlayHeightDp,
                                bottom = bottomPaddingDp.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .nestedScroll(favSubpixel),
                        ) {
                            items(filteredFavItems, key = { it.gid }) { g ->
                                val isSelected = g.gid in selectedFavGids
                                IgonsoGalleryCard(
                                    engine = controller.engine,
                                    summary = g,
                                    progressPage = progressByGid[g.gid],
                                    isDownloaded = g.gid in downloadedGids,
                                    selectionMode = inSelectionMode,
                                    isSelected = isSelected,
                                    onClick = {
                                        if (inSelectionMode) {
                                            selectedFavGids = if (isSelected) selectedFavGids - g.gid else selectedFavGids + g.gid
                                        } else {
                                            onOpenDetail(g.gid, g.token, g.coverUrl)
                                        }
                                    },
                                    onLongClick = {
                                        selectedFavGids = if (isSelected) selectedFavGids - g.gid else selectedFavGids + g.gid
                                    },
                                    modifier = Modifier.subpixelGridItem(favSubpixel),
                                )
                            }
                            if (favState.isLoadingMore) {
                                item(span = { GridItemSpan(cols) }) {
                                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                    }
                                }
                            } else if (favState.loadMoreError.isNotBlank()) {
                                item(span = { GridItemSpan(cols) }) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text("加载更多失败：${favState.loadMoreError}", color = OledColors.Danger, fontSize = 11.sp)
                                        OutlinedButton(onClick = { controller.loadMoreFavorites() }, shape = RoundedCornerShape(10.dp)) {
                                            Text("重试下一页", fontSize = 12.sp)
                                        }
                                    }
                                }
                            } else if (activeFilterCount > 0 && favState.nextCursor != null) {
                                item(span = { GridItemSpan(cols) }) {
                                    Box(Modifier.fillMaxWidth().padding(10.dp), contentAlignment = Alignment.Center) {
                                        OutlinedButton(onClick = { controller.loadMoreFavorites() }, shape = RoundedCornerShape(10.dp)) {
                                            Text("加载更多收藏继续筛选", fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                        HitonseeLazyGridFastScrollOverlay(
                            gridState = favGridState,
                            itemCount = filteredFavItems.size,
                            columns = cols,
                            topPadding = topOverlayHeightDp,
                            bottomPadding = (if (inSelectionMode) 76 else bottomPaddingDp).dp,
                        )
                    }
                }
            }
        }

        // Batch Multi-Select Bottom Action Bar (replaces bottom nav cleanly near bottom edge)
        AnimatedVisibility(
            visible = inSelectionMode,
            enter = fadeIn(tween(140)) + slideInVertically(tween(180)) { it / 2 },
            exit = fadeOut(tween(120)) + slideOutVertically(tween(140)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = 8.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = { showBatchMoveSheet = true }) {
                        Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("移至分组", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(
                        onClick = {
                            val chosen = filteredFavItems.filter { it.gid in selectedFavGids }
                            selectedFavGids = emptySet()
                            requestNotifPermission()
                            Toast.makeText(context, "正在将 ${chosen.size} 本加入离线队列...", Toast.LENGTH_SHORT).show()
                            controller.batchEnqueueDownloads(chosen) { _, msg ->
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        },
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("批量下载", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = { showBatchDeleteConfirm = true }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = OledColors.Danger, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("取消收藏", color = OledColors.Danger, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Top Feathered Overlay Header (FavoritesToolbar + optional filter/error banners)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(topFeather)
                .onSizeChanged { topOverlayHeightPx = it.height }
                .padding(bottom = 14.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (inSelectionMode) {
                    val allVisibleSelected = filteredFavItems.isNotEmpty() && filteredFavItems.all { it.gid in selectedFavGids }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            IconButton(
                                onClick = { selectedFavGids = emptySet() },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "退出多选", tint = OledColors.TextPrimary)
                            }
                            Text(
                                text = "已选 ${selectedFavGids.size} 本",
                                color = OledColors.TextPrimary,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        TextButton(
                            onClick = {
                                selectedFavGids = if (allVisibleSelected) {
                                    emptySet()
                                } else {
                                    filteredFavItems.mapTo(HashSet()) { it.gid }
                                }
                            },
                        ) {
                            Icon(Icons.Rounded.SelectAll, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (allVisibleSelected) "全不选" else "全选", fontSize = 13.sp)
                        }
                    }
                } else AnimatedContent(
                    targetState = searchExpanded && pageMode == FavoritesPageMode.FAVORITES && labState.authCookie.isLoggedIn,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "fav-toolbar-morph",
                ) { isSearching ->
                    if (isSearching) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainer)
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(Icons.Rounded.Search, contentDescription = null, tint = OledColors.TextSecondary, modifier = Modifier.size(18.dp))
                                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                    if (favSearchText.isEmpty()) {
                                        Text("在当前收藏夹搜索...", color = OledColors.TextSecondary.copy(alpha = 0.65f), fontSize = 13.sp)
                                    }
                                    BasicTextField(
                                        value = favSearchText,
                                        onValueChange = { favSearchText = it },
                                        singleLine = true,
                                        textStyle = TextStyle(color = OledColors.TextPrimary, fontSize = 13.5.sp),
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                        keyboardActions = KeyboardActions(onSearch = {
                                            keyboard?.hide()
                                            resetLocalFavFilters()
                                            controller.refreshFavorites(favState.selectedSlot, favSearchText)
                                        }),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                if (favSearchText.isNotEmpty()) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "清空",
                                        tint = OledColors.TextSecondary,
                                        modifier = Modifier
                                            .size(17.dp)
                                            .clickable {
                                                favSearchText = ""
                                                resetLocalFavFilters()
                                                controller.refreshFavorites(favState.selectedSlot, "")
                                            },
                                    )
                                }
                            }
                            TextButton(
                                onClick = {
                                    keyboard?.hide()
                                    searchExpanded = false
                                    if (favSearchText.isNotEmpty()) {
                                        favSearchText = ""
                                        controller.refreshFavorites(favState.selectedSlot, "")
                                    }
                                },
                            ) {
                                Text("取消", color = OledColors.TextSecondary, fontSize = 13.sp)
                            }
                        }
                    } else {
                        val isFavActive = pageMode == FavoritesPageMode.FAVORITES
                        val favTextColor by animateColorAsState(
                            targetValue = if (isFavActive) OledColors.TextPrimary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                            animationSpec = tween(180),
                            label = "fav-tab-color",
                        )
                        val watchedTextColor by animateColorAsState(
                            targetValue = if (!isFavActive) OledColors.TextPrimary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                            animationSpec = tween(180),
                            label = "watched-tab-color",
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box {
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                if (!isFavActive) {
                                                    pageMode = FavoritesPageMode.FAVORITES
                                                } else if (labState.authCookie.isLoggedIn) {
                                                    folderMenuExpanded = true
                                                }
                                            }
                                            .padding(horizontal = 4.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        selectedFolder?.let { f ->
                                            Box(
                                                modifier = Modifier
                                                    .size(8.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(f.colorHex).copy(alpha = if (isFavActive) 1f else 0.45f)),
                                            )
                                        }
                                        Text(
                                            text = if (labState.authCookie.isLoggedIn) folderTitle else "收藏",
                                            color = favTextColor,
                                            fontSize = if (isFavActive) 18.5.sp else 16.5.sp,
                                            fontWeight = if (isFavActive) FontWeight.Bold else FontWeight.Medium,
                                            letterSpacing = (-0.3).sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (labState.authCookie.isLoggedIn) {
                                            Icon(
                                                Icons.Rounded.KeyboardArrowDown,
                                                contentDescription = "切换收藏夹",
                                                tint = if (isFavActive) OledColors.TextSecondary else OledColors.TextMuted.copy(alpha = 0.55f),
                                                modifier = Modifier.size(17.dp),
                                            )
                                            if (folderCountText.isNotEmpty()) {
                                                Text(
                                                    text = folderCountText,
                                                    color = if (isFavActive) OledColors.TextMuted else OledColors.TextMuted.copy(alpha = 0.5f),
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.Medium,
                                                )
                                            }
                                        }
                                    }

                                    DropdownMenu(
                                        expanded = folderMenuExpanded,
                                        onDismissRequest = { folderMenuExpanded = false },
                                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                    ) {
                                        // Native E-Hentai Cloud Favorites Sort Order Toggle (fs_f / fs_p)
                                        FavoritesSortOrder.entries.forEach { order ->
                                            val isCurOrder = favState.sortOrder == order
                                            DropdownMenuItem(
                                                text = {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    ) {
                                                        Text(
                                                            text = "排序 · ${order.label}",
                                                            color = if (isCurOrder) MaterialTheme.colorScheme.primary else OledColors.TextSecondary,
                                                            fontWeight = if (isCurOrder) FontWeight.SemiBold else FontWeight.Normal,
                                                            fontSize = 12.5.sp,
                                                            modifier = Modifier.weight(1f),
                                                        )
                                                        if (isCurOrder) {
                                                            Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                                                        }
                                                    }
                                                },
                                                onClick = {
                                                    folderMenuExpanded = false
                                                    controller.setFavoritesSortOrder(order)
                                                },
                                            )
                                        }
                                        HitonseeDivider()
                                        DropdownMenuItem(
                                            text = {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    Text(
                                                        "全部收藏",
                                                        color = if (favState.selectedSlot == null) MaterialTheme.colorScheme.primary else OledColors.TextPrimary,
                                                        fontWeight = if (favState.selectedSlot == null) FontWeight.SemiBold else FontWeight.Normal,
                                                        fontSize = 13.5.sp,
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                    if (totalFolderCount > 0) {
                                                        Text("$totalFolderCount", color = OledColors.TextMuted, fontSize = 12.sp)
                                                    }
                                                    if (favState.selectedSlot == null) {
                                                        Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                                    }
                                                }
                                            },
                                            onClick = {
                                                folderMenuExpanded = false
                                                resetLocalFavFilters()
                                                controller.refreshFavorites(null, favSearchText)
                                            },
                                        )
                                        HitonseeDivider()
                                        favState.folders.forEach { folder ->
                                            val isCurrent = favState.selectedSlot == folder.slot
                                            DropdownMenuItem(
                                                text = {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    ) {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(8.dp)
                                                                .clip(CircleShape)
                                                                .background(Color(folder.colorHex)),
                                                        )
                                                        Text(
                                                            text = folder.name,
                                                            color = if (isCurrent) MaterialTheme.colorScheme.primary else OledColors.TextPrimary,
                                                            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                                            fontSize = 13.5.sp,
                                                            modifier = Modifier.weight(1f),
                                                        )
                                                        if (folder.count > 0) {
                                                            Text("${folder.count}", color = OledColors.TextMuted, fontSize = 12.sp)
                                                        }
                                                        if (isCurrent) {
                                                            Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                                        }
                                                    }
                                                },
                                                onClick = {
                                                    folderMenuExpanded = false
                                                    resetLocalFavFilters()
                                                    controller.refreshFavorites(folder.slot, favSearchText)
                                                },
                                            )
                                        }
                                    }
                                }

                                // 「关注」placed cleanly right next to 「全部收藏 ▾ 数量」
                                Text(
                                    text = "关注",
                                    color = watchedTextColor,
                                    fontSize = if (!isFavActive) 18.5.sp else 16.5.sp,
                                    fontWeight = if (!isFavActive) FontWeight.Bold else FontWeight.Medium,
                                    letterSpacing = (-0.3).sp,
                                    maxLines = 1,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            searchExpanded = false
                                            selectedFavGids = emptySet()
                                            pageMode = FavoritesPageMode.WATCHED
                                        }
                                        .padding(horizontal = 4.dp, vertical = 6.dp),
                                )
                            }

                            if (labState.authCookie.isLoggedIn && !isFavActive) {
                                IconButton(
                                    onClick = {
                                        showMyTagsSheet = true
                                        controller.loadMyTags(forceRefresh = !myTagsState.hasLoadedOnce)
                                    },
                                    modifier = Modifier.size(38.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Style,
                                        contentDescription = "管理云端关注标签",
                                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.84f),
                                        modifier = Modifier.size(21.dp),
                                    )
                                }
                            } else if (labState.authCookie.isLoggedIn && isFavActive) {
                                IconButton(
                                    onClick = { searchExpanded = true },
                                    modifier = Modifier.size(38.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Search,
                                        contentDescription = "搜索收藏",
                                        tint = if (favSearchText.isNotBlank()) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f)
                                        },
                                        modifier = Modifier.size(21.dp),
                                    )
                                }
                                IconButton(
                                    onClick = { showFilterSheet = true },
                                    modifier = Modifier.size(38.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Rounded.FilterList,
                                            contentDescription = "多标签筛选",
                                            tint = if (activeFilterCount > 0) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f)
                                            },
                                            modifier = Modifier.size(21.dp),
                                        )
                                        if (activeFilterCount > 0) {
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
                        }
                    }
                }
            }

            if (pageMode == FavoritesPageMode.FAVORITES && activeFilterCount > 0 && labState.authCookie.isLoggedIn) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "本地筛选 (${filterMode.label}) · 匹配 ${filteredFavItems.size} / ${favState.items.size}",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = "清除",
                        color = OledColors.Danger,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { resetLocalFavFilters() },
                    )
                }
            }

            if (pageMode == FavoritesPageMode.FAVORITES && labState.authCookie.isLoggedIn && favState.error.isNotBlank() && favState.items.isNotEmpty()) {
                Surface(
                    color = OledColors.Danger.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(favState.error, color = OledColors.Danger, fontSize = 11.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "重试",
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { controller.refreshFavorites(favState.selectedSlot, favSearchText) },
                        )
                    }
                }
            }
        }
    }

    // Flat Hitonsee Multi-Tag Filter Sheet
    if (showFilterSheet) {
        val translator = controller.engine.tagTranslator
        val tagFreq = remember(favState.items) {
            favState.items.flatMap { it.tags }.groupingBy { it }.eachCount().entries
                .sortedByDescending { it.value }.take(48)
        }
        val uploaderFreq = remember(favState.items) {
            favState.items.map { it.uploader }.filter { it.isNotBlank() }
                .groupingBy { it }.eachCount().entries
                .sortedByDescending { it.value }.take(20)
        }
        HitonseeBottomSheet(
            onDismissRequest = { showFilterSheet = false },
            scrollable = true,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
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
                    Column {
                        Text("本地多标签筛选", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text("匹配 ${filteredFavItems.size} / ${favState.items.size} 本", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                    }
                    TextButton(onClick = { resetLocalFavFilters() }) { Text("重置") }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    FavFilterMode.entries.forEach { m ->
                        HitonseeBorderlessFilterTab(
                            label = m.label,
                            selected = filterMode == m,
                            onClick = { filterMode = m },
                        )
                    }
                }

                HitonseeDivider()

                if (tagFreq.isNotEmpty()) {
                    Text("标签 (${tagFreq.size})", color = OledColors.TextSecondary, fontSize = 12.sp)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        tagFreq.forEach { (tag, count) ->
                            val rawKey = tag.raw
                            val selected = rawKey in selectedFilterTags
                            val label = if (tag.namespace.isNotBlank()) translator.translateTag(tag.namespace, tag.name) else tag.name
                            HitonseeTagChip(
                                label = "$label ($count)",
                                selected = selected,
                                onClick = {
                                    selectedFilterTags = if (selected) selectedFilterTags - rawKey else selectedFilterTags + rawKey
                                },
                            )
                        }
                    }
                }

                if (uploaderFreq.isNotEmpty()) {
                    Text("上传者", color = OledColors.TextSecondary, fontSize = 12.sp)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        uploaderFreq.forEach { (uploader, count) ->
                            val selected = uploader in selectedFilterUploaders
                            HitonseeTagChip(
                                label = "$uploader ($count)",
                                selected = selected,
                                onClick = {
                                    selectedFilterUploaders = if (selected) selectedFilterUploaders - uploader else selectedFilterUploaders + uploader
                                },
                            )
                        }
                    }
                }

                Button(
                    onClick = { showFilterSheet = false },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                ) {
                    Text("查看 ${filteredFavItems.size} 本画廊", fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // Batch Move to Folder Sheet
    if (showBatchMoveSheet) {
        val gidsToMove = selectedFavGids.toList()
        HitonseeBottomSheet(
            onDismissRequest = { showBatchMoveSheet = false },
            scrollable = true,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "批量移动 ${gidsToMove.size} 本至收藏夹",
                    color = OledColors.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                )
                favState.folders.forEach { folder ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                showBatchMoveSheet = false
                                selectedFavGids = emptySet()
                                controller.batchUpdateFavorites(gidsToMove, folder.slot) { _, msg ->
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(Color(folder.colorHex)),
                            )
                            Text(folder.name, color = OledColors.TextPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            if (folder.count > 0) {
                                Text("${folder.count}", color = OledColors.TextMuted, fontSize = 12.sp)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    // Batch Unfavorite Confirm Dialog
    if (showBatchDeleteConfirm) {
        val gidsToRemove = selectedFavGids.toList()
        AlertDialog(
            onDismissRequest = { showBatchDeleteConfirm = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("批量取消收藏？", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = { Text("将从云端收藏夹移除选中的 ${gidsToRemove.size} 本画廊，不可撤销。", color = OledColors.TextSecondary, fontSize = 13.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        showBatchDeleteConfirm = false
                        selectedFavGids = emptySet()
                        controller.batchUpdateFavorites(gidsToRemove, null) { _, msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    },
                    shape = RoundedCornerShape(8.dp),
                ) { Text("确认移除") }
            },
            dismissButton = { TextButton(onClick = { showBatchDeleteConfirm = false }) { Text("取消") } },
        )
    }

    // Official E-Hentai Cloud My Tags Management Sheet (opened from `关注` tab top-right!)
    if (showMyTagsSheet) {
        var newTagInput by remember { mutableStateOf("") }
        val translator = controller.engine.tagTranslator
        HitonseeBottomSheet(
            onDismissRequest = { showMyTagsSheet = false },
            scrollable = true,
            maxHeightFraction = 0.85f,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text("云端关注标签 (My Tags)", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.5.sp)
                        Text("同步至 E-Hentai 官网，控制「关注」动态流与云端隐藏", color = OledColors.TextSecondary, fontSize = 11.5.sp)
                    }
                    TextButton(onClick = { controller.loadMyTags(forceRefresh = true) }, enabled = !myTagsState.isLoading) {
                        Text("刷新", fontSize = 12.5.sp)
                    }
                }

                // Quick add new cloud tag
                HitonseeSectionCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    OutlinedTextField(
                        value = newTagInput,
                        onValueChange = { newTagInput = it },
                        placeholder = { Text("例如 artist:xxx 或 parody:nikke", fontSize = 12.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        colors = igonsoTextFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                val t = newTagInput.trim()
                                if (t.isNotEmpty()) {
                                    controller.addCloudMyTag(t, watched = true, hidden = false) { ok, msg ->
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        if (ok) newTagInput = ""
                                    }
                                }
                            },
                            enabled = !myTagsState.isSubmitting && newTagInput.isNotBlank(),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).height(40.dp),
                        ) { Text("加入关注 (Watch)", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold) }
                        OutlinedButton(
                            onClick = {
                                val t = newTagInput.trim()
                                if (t.isNotEmpty()) {
                                    controller.addCloudMyTag(t, watched = false, hidden = true) { ok, msg ->
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        if (ok) newTagInput = ""
                                    }
                                }
                            },
                            enabled = !myTagsState.isSubmitting && newTagInput.isNotBlank(),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).height(40.dp),
                        ) { Text("云端隐藏 (Hide)", fontSize = 12.5.sp) }
                    }
                }

                if (myTagsState.error.isNotBlank()) {
                    Text(myTagsState.error, color = OledColors.Danger, fontSize = 12.sp)
                }

                when {
                    myTagsState.isLoading && myTagsState.tags.isEmpty() -> {
                        Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                        }
                    }
                    myTagsState.tags.isEmpty() -> {
                        Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                            Text("云端暂无 My Tags 规则，可在上方添加或在画廊详情长按任意标签加入", color = OledColors.TextMuted, fontSize = 12.sp)
                        }
                    }
                    else -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            myTagsState.tags.forEach { entry ->
                                val colon = entry.tagName.indexOf(':')
                                val zhLabel = if (colon > 0) {
                                    translator.translateTag(entry.tagName.substring(0, colon), entry.tagName.substring(colon + 1))
                                } else entry.tagName
                                HitonseeSectionCard(contentPadding = 11.dp, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(zhLabel, color = OledColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(entry.tagName, color = OledColors.TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        HitonseeTagChip(
                                            label = "关注",
                                            selected = entry.watched,
                                            onClick = {
                                                if (!myTagsState.isSubmitting) {
                                                    controller.toggleCloudMyTag(entry, watched = !entry.watched, hidden = entry.hidden) { _, msg ->
                                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            },
                                        )
                                        HitonseeTagChip(
                                            label = "隐藏",
                                            selected = entry.hidden,
                                            containerColor = if (entry.hidden) OledColors.Danger.copy(alpha = 0.18f) else null,
                                            contentColor = if (entry.hidden) OledColors.Danger else null,
                                            onClick = {
                                                if (!myTagsState.isSubmitting) {
                                                    controller.toggleCloudMyTag(entry, watched = entry.watched, hidden = !entry.hidden) { _, msg ->
                                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            },
                                        )
                                        IconButton(
                                            onClick = {
                                                if (!myTagsState.isSubmitting) {
                                                    controller.deleteCloudMyTag(entry.tagId) { _, msg ->
                                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            },
                                            modifier = Modifier.size(30.dp),
                                        ) {
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除", tint = OledColors.TextSecondary, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

private fun applyLocalFavoritesFilter(
    items: List<GallerySummary>,
    mode: FavFilterMode,
    selectedTags: Set<String>,
    selectedUploaders: Set<String>,
): List<GallerySummary> {
    if (selectedTags.isEmpty() && selectedUploaders.isEmpty()) return items
    return items.filter { g ->
        val tagSet = g.tags.map { it.raw }.toSet()
        val tagMatch = if (selectedTags.isEmpty()) null else when (mode) {
            FavFilterMode.AND -> selectedTags.all { it in tagSet }
            FavFilterMode.OR -> selectedTags.any { it in tagSet }
            FavFilterMode.NOT -> selectedTags.none { it in tagSet }
        }
        val uploaderMatch = if (selectedUploaders.isEmpty()) null else when (mode) {
            FavFilterMode.AND, FavFilterMode.OR -> g.uploader in selectedUploaders
            FavFilterMode.NOT -> g.uploader !in selectedUploaders
        }
        when {
            tagMatch != null && uploaderMatch != null -> when (mode) {
                FavFilterMode.OR -> tagMatch || uploaderMatch
                FavFilterMode.AND, FavFilterMode.NOT -> tagMatch && uploaderMatch
            }
            tagMatch != null -> tagMatch
            uploaderMatch != null -> uploaderMatch
            else -> true
        }
    }
}
