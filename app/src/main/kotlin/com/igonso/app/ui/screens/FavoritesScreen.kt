package com.igonso.app.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.igonso.app.LocalRequestNotificationPermission
import com.igonso.app.data.DownloadStatus
import com.igonso.app.ui.components.HitonseeBorderlessFilterTab
import com.igonso.app.ui.components.HitonseeBottomSheet
import com.igonso.app.ui.components.HitonseeDivider
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.igonso.app.ui.components.FavoritesVisualFolderDeckOverlay
import com.igonso.app.ui.components.HitonseeLazyGridFastScrollOverlay
import com.igonso.app.ui.interaction.LocalGridScrolling
import com.igonso.app.ui.interaction.ScrollLinkedChromeState
import com.igonso.app.ui.interaction.SilkFeatheredGradients
import com.igonso.app.ui.interaction.rememberScrollLinkedChromeConnection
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

/**
 * 1:1 Hitonsee v1.4.0 Tab 2 (`收藏`):
 * - True edge-to-edge full-bleed poster grid underneath an 8-stop silk top bar (zero top dead black bar!)
 * - Left: `[color dot + folder name + muted count + rotating ▾]` -> opens frameless 3-cover spring Album Deck
 * - Middle: Transparent blank tap zone -> inline frameless search with 0.75dp bottom hairline
 * - Right: ONLY naked `🔍` + naked `FilterList` (selection mode puts `全选 / 下载 / 移至分组 / 取消收藏` right in the top bar!)
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FavoritesScreen(
    controller: IgonsoController,
    scrollToTopNonce: Int = 0,
    onOpenDetail: (Long, String, String) -> Unit,
    onOpenLogin: () -> Unit,
    statusBarInset: Dp = 0.dp,
    bottomPaddingDp: Int = 78,
    onSelectionModeChanged: (Boolean) -> Unit = {},
    chromeState: ScrollLinkedChromeState? = null,
    onDeckExpandedChanged: (Boolean) -> Unit = {},
) {
    val favState by controller.favorites.collectAsState()
    val labState by controller.lab.collectAsState()
    val uiPrefs by controller.uiPrefs.collectAsState()
    val history by controller.readHistory.collectAsState()
    val downloadTasks by controller.downloadTasks.collectAsState()
    val context = LocalContext.current
    val requestNotifPermission = LocalRequestNotificationPermission.current
    val keyboard = LocalSoftwareKeyboardController.current
    val resolvedCols = rememberGalleryGridColumns(uiPrefs.gridColumnsFavorites)

    var favSearchText by remember(favState.keyword) { mutableStateOf(favState.keyword) }
    var searchExpanded by remember { mutableStateOf(false) }
    var folderMenuExpanded by remember { mutableStateOf(false) }
    val folderCoversBySlot = remember { mutableStateMapOf<Int, List<String>>() }
    var allFavPreviewCovers by remember { mutableStateOf<List<String>>(emptyList()) }

    LaunchedEffect(favState.items, favState.selectedSlot) {
        if (favState.items.isNotEmpty()) {
            if (favState.selectedSlot == null) {
                allFavPreviewCovers = favState.items.map { it.coverUrl }.filter { it.isNotBlank() }.take(3)
                favState.items.groupBy { it.favoriteSlot }.forEach { (slot, list) ->
                    if (slot != null) {
                        val urls = list.map { it.coverUrl }.filter { it.isNotBlank() }.take(3)
                        if (urls.isNotEmpty()) folderCoversBySlot[slot] = urls
                    }
                }
            } else {
                val urls = favState.items.map { it.coverUrl }.filter { it.isNotBlank() }.take(3)
                if (urls.isNotEmpty()) folderCoversBySlot[favState.selectedSlot!!] = urls
            }
        }
    }

    LaunchedEffect(folderMenuExpanded) {
        onDeckExpandedChanged(folderMenuExpanded)
        if (folderMenuExpanded) chromeState?.reveal(animate = true)
    }
    DisposableEffect(Unit) {
        onDispose { onDeckExpandedChanged(false) }
    }

    // Multi-select batch mode for Cloud Favorites
    var selectedFavGids by remember { mutableStateOf<Set<Long>>(emptySet()) }
    val inSelectionMode = selectedFavGids.isNotEmpty()
    var showBatchMoveSheet by remember { mutableStateOf(false) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(inSelectionMode) {
        onSelectionModeChanged(inSelectionMode)
    }
    DisposableEffect(Unit) {
        onDispose { onSelectionModeChanged(false) }
    }
    BackHandler(enabled = inSelectionMode || searchExpanded) {
        if (inSelectionMode) {
            selectedFavGids = emptySet()
        } else if (searchExpanded) {
            keyboard?.hide()
            searchExpanded = false
            if (favSearchText.isNotEmpty()) {
                favSearchText = ""
                controller.refreshFavorites(favState.selectedSlot, "")
            }
        }
    }

    var showFilterSheet by remember { mutableStateOf(false) }
    var filterMode by remember { mutableStateOf(FavFilterMode.AND) }
    var selectedFilterTags by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedFilterUploaders by remember { mutableStateOf<Set<String>>(emptySet()) }

    val favGridState = rememberLazyGridState()
    val progressByGid = remember(history) { history.associate { it.gid to it.lastPage } }
    val downloadedGids = remember(downloadTasks) {
        downloadTasks.filter { it.status == DownloadStatus.COMPLETED }.mapTo(HashSet()) { it.gid }
    }

    LaunchedEffect(scrollToTopNonce) {
        if (scrollToTopNonce > 0) {
            favGridState.animateScrollToItem(0)
        }
    }

    LaunchedEffect(labState.authCookie.isLoggedIn) {
        if (labState.authCookie.isLoggedIn && favState.items.isEmpty() && !favState.isLoading && favState.error.isBlank()) {
            controller.refreshFavorites()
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
    val folderTitle = selectedFolder?.name ?: "我的收藏"
    val folderCountText = when {
        selectedFolder != null && selectedFolder.count > 0 -> "${selectedFolder.count}"
        selectedFolder == null && totalFolderCount > 0 -> "$totalFolderCount"
        favState.items.isNotEmpty() -> "${favState.items.size}"
        else -> ""
    }

    val bgColor = MaterialTheme.colorScheme.background
    val density = LocalDensity.current
    val topBarContentHeight = 56.dp
    val topFeatherTail = 24.dp
    val favTopContentPadding = statusBarInset + topBarContentHeight
    val topBarTotalHeight = statusBarInset + topBarContentHeight + topFeatherTail
    val topBarTotalPx = with(density) { topBarTotalHeight.toPx() }

    val topFeather = remember(bgColor) { SilkFeatheredGradients.topSilkFeather(bgColor) }
    val favChromeConn = rememberScrollLinkedChromeConnection(
        chromeState = chromeState,
        travelPx = topBarTotalPx,
        canCollapse = {
            !folderMenuExpanded && !inSelectionMode && !searchExpanded &&
                (favGridState.firstVisibleItemIndex > 0 || favGridState.firstVisibleItemScrollOffset > 24)
        },
    )
    LaunchedEffect(inSelectionMode, searchExpanded) {
        chromeState?.reveal(animate = true)
    }

    // True Edge-to-Edge Hitonsee Box-Overlay layout: covers scroll all the way behind the status bar!
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor),
    ) {
        if (!labState.authCookie.isLoggedIn) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(top = favTopContentPadding, bottom = bottomPaddingDp.dp),
                contentAlignment = Alignment.Center,
            ) {
                CleanEmptyBlock(
                    icon = Icons.Rounded.Person,
                    title = "登录同步云端收藏夹",
                    subtitle = "同步你在 E-Hentai 的 10 个云端收藏夹与阅读备注",
                ) {
                    Button(onClick = onOpenLogin, shape = RoundedCornerShape(10.dp)) {
                        Text("去登录账号", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        } else {
            val cols = resolvedCols
            HitonseePullToRefreshBox(
                isRefreshing = favState.isLoading && favState.items.isNotEmpty(),
                isError = favState.error.isNotBlank(),
                onRefresh = { controller.refreshFavorites(favState.selectedSlot, favSearchText) },
                indicatorTopPadding = favTopContentPadding,
                modifier = Modifier.fillMaxSize(),
            ) {
                when {
                    favState.isLoading && favState.items.isEmpty() -> {
                        IgonsoGallerySkeletonGrid(
                            columns = cols,
                            topPaddingDp = favTopContentPadding.value.toInt(),
                            bottomPaddingDp = bottomPaddingDp,
                        )
                    }
                    favState.error.isNotBlank() && favState.items.isEmpty() -> {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(top = favTopContentPadding, bottom = bottomPaddingDp.dp),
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
                                .padding(top = favTopContentPadding, bottom = bottomPaddingDp.dp),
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
                        val isFavScrolling = remember(favGridState) { { favGridState.isScrollInProgress } }
                        CompositionLocalProvider(LocalGridScrolling provides isFavScrolling) {
                            LazyVerticalGrid(
                                state = favGridState,
                                columns = GridCells.Fixed(cols),
                                contentPadding = PaddingValues(
                                    start = 10.dp,
                                    end = 10.dp,
                                    top = favTopContentPadding,
                                    bottom = bottomPaddingDp.dp,
                                ),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .nestedScroll(favChromeConn),
                            ) {
                                items(filteredFavItems, key = { it.gid }, contentType = { "gallery_card" }) { g ->
                                    val isSelected = g.gid in selectedFavGids
                                    IgonsoGalleryCard(
                                        engine = controller.engine,
                                        summary = g,
                                        progressPage = progressByGid[g.gid],
                                        isDownloaded = g.gid in downloadedGids,
                                        selectionMode = inSelectionMode,
                                        isSelected = isSelected,
                                        columns = cols,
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
                        }
                        HitonseeLazyGridFastScrollOverlay(
                            gridState = favGridState,
                            itemCount = filteredFavItems.size,
                            columns = cols,
                            topPadding = favTopContentPadding,
                            bottomPadding = bottomPaddingDp.dp,
                        )
                    }
                }
            }
        }

        // Frameless Album-Sleeve Folder Deck Overlay (1:1 Hitonsee v1.4.0)
        FavoritesVisualFolderDeckOverlay(
            engine = controller.engine,
            expanded = folderMenuExpanded && labState.authCookie.isLoggedIn && !inSelectionMode,
            topBarBottomOffset = favTopContentPadding,
            selectedSlot = favState.selectedSlot,
            folders = favState.folders,
            totalCount = totalFolderCount,
            allCoverUrls = allFavPreviewCovers,
            coverUrlsBySlot = folderCoversBySlot,
            sortOrder = favState.sortOrder,
            onSelectSortOrder = { order -> controller.setFavoritesSortOrder(order) },
            onSelectSlot = { slot ->
                resetLocalFavFilters()
                controller.refreshFavorites(slot, favSearchText)
            },
            onDismiss = { folderMenuExpanded = false },
            modifier = Modifier.fillMaxSize(),
        )

        // 1:1 Hitonsee v1.4.0 Frameless Silk Top Bar (NORMAL / SEARCH / SELECTION all cleanly in top bar!)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .graphicsLayer {
                    val collapse = if (folderMenuExpanded || inSelectionMode || searchExpanded) 0f
                    else chromeState?.collapseFraction ?: 0f
                    translationY = -collapse * topBarTotalPx
                    alpha = (1f - collapse * 0.80f).coerceIn(0f, 1f)
                }
                .background(topFeather)
                .padding(top = statusBarInset, bottom = topFeatherTail, start = 12.dp, end = 6.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(topBarContentHeight),
                contentAlignment = Alignment.Center,
            ) {
                val barMode = when {
                    inSelectionMode -> 2
                    searchExpanded && labState.authCookie.isLoggedIn -> 1
                    else -> 0
                }
                AnimatedContent(
                    targetState = barMode,
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(130)) },
                    label = "fav-frameless-toolbar-mode",
                ) { mode ->
                    when (mode) {
                        // 2 = Hitonsee Frameless Selection Bar (frees 100% of bottom viewport!)
                        2 -> {
                            val allVisibleSelected = filteredFavItems.isNotEmpty() && filteredFavItems.all { it.gid in selectedFavGids }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                IconButton(
                                    onClick = { selectedFavGids = emptySet() },
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = "退出多选", tint = Color(0xFFE6E6EC), modifier = Modifier.size(21.dp))
                                }
                                Text(
                                    text = "已选 ${selectedFavGids.size}",
                                    color = Color(0xFFF5F5F7),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(horizontal = 4.dp),
                                )
                                IconButton(
                                    onClick = {
                                        selectedFavGids = if (allVisibleSelected) {
                                            emptySet()
                                        } else {
                                            filteredFavItems.mapTo(HashSet()) { it.gid }
                                        }
                                    },
                                    modifier = Modifier.size(42.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.SelectAll,
                                        contentDescription = if (allVisibleSelected) "全不选" else "全选",
                                        tint = if (allVisibleSelected) SilkFeatheredGradients.OpticalPureWhite else Color(0xFFE6E6EC),
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        val chosen = filteredFavItems.filter { it.gid in selectedFavGids }
                                        selectedFavGids = emptySet()
                                        requestNotifPermission()
                                        Toast.makeText(context, "正在将 ${chosen.size} 本加入离线队列...", Toast.LENGTH_SHORT).show()
                                        controller.batchEnqueueDownloads(chosen) { _, msg ->
                                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    modifier = Modifier.size(42.dp),
                                ) {
                                    Icon(Icons.Rounded.Download, contentDescription = "批量下载", tint = Color(0xFFE6E6EC), modifier = Modifier.size(22.dp))
                                }
                                IconButton(
                                    onClick = { showBatchMoveSheet = true },
                                    modifier = Modifier.size(42.dp),
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = "移至分组", tint = Color(0xFFE6E6EC), modifier = Modifier.size(22.dp))
                                }
                                IconButton(
                                    onClick = { showBatchDeleteConfirm = true },
                                    modifier = Modifier.size(42.dp),
                                ) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "取消收藏", tint = Color(0xFFE56B6F), modifier = Modifier.size(22.dp))
                                }
                            }
                        }

                        // 1 = Hitonsee Frameless Pure-Black Search Bar (0.75dp white hairline, zero gray box!)
                        1 -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                IconButton(
                                    onClick = {
                                        keyboard?.hide()
                                        searchExpanded = false
                                        if (favSearchText.isNotEmpty()) {
                                            favSearchText = ""
                                            controller.refreshFavorites(favState.selectedSlot, "")
                                        }
                                    },
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "退出搜索",
                                        tint = Color(0xFFE6E6EC),
                                        modifier = Modifier.size(21.dp),
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxSize(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            modifier = Modifier.weight(1f),
                                            contentAlignment = Alignment.CenterStart,
                                        ) {
                                            if (favSearchText.isEmpty()) {
                                                Text(
                                                    text = "搜索收藏夹标题 / 标签...",
                                                    color = Color(0xFF72727A),
                                                    fontSize = 15.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            BasicTextField(
                                                value = favSearchText,
                                                onValueChange = { favSearchText = it },
                                                singleLine = true,
                                                textStyle = TextStyle(color = Color(0xFFF2F0EB), fontSize = 15.sp),
                                                cursorBrush = SolidColor(SilkFeatheredGradients.OpticalPureWhite),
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
                                            IconButton(
                                                onClick = {
                                                    favSearchText = ""
                                                    resetLocalFavFilters()
                                                    controller.refreshFavorites(favState.selectedSlot, "")
                                                },
                                                modifier = Modifier.size(38.dp),
                                            ) {
                                                Icon(Icons.Rounded.Close, contentDescription = "清除", tint = Color(0xFFB4B4BC), modifier = Modifier.size(19.dp))
                                            }
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .fillMaxWidth()
                                            .height(0.75.dp)
                                            .background(Color.White.copy(alpha = 0.22f)),
                                    )
                                }
                            }
                        }

                        // 0 = Hitonsee Frameless Normal Bar (Left Folder Deck Trigger + Middle Blank Search + Right Search/Filter)
                        else -> {
                            val chevronRotation by animateFloatAsState(
                                targetValue = if (folderMenuExpanded) 180f else 0f,
                                animationSpec = tween(200),
                                label = "fav-deck-chevron",
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .height(48.dp)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                        ) {
                                            if (labState.authCookie.isLoggedIn) {
                                                folderMenuExpanded = !folderMenuExpanded
                                            }
                                        }
                                        .padding(end = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    selectedFolder?.let { f ->
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(Color(f.colorHex)),
                                        )
                                    }
                                    Text(
                                        text = if (labState.authCookie.isLoggedIn) folderTitle else "我的收藏",
                                        color = Color(0xFFF5F5F7),
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = (-0.2).sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (labState.authCookie.isLoggedIn) {
                                        if (folderCountText.isNotEmpty()) {
                                            Text(
                                                text = folderCountText,
                                                color = Color(0xFF8A8A94),
                                                fontSize = 12.sp,
                                                modifier = Modifier.padding(top = 1.dp),
                                            )
                                        }
                                        Icon(
                                            Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = "切换收藏夹",
                                            tint = Color(0xFFA4A4AC),
                                            modifier = Modifier
                                                .size(18.dp)
                                                .graphicsLayer { rotationZ = chevronRotation },
                                        )
                                    }
                                }

                                // Middle transparent blank search area (also shows compact active local filter hint!)
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                        ) {
                                            if (labState.authCookie.isLoggedIn) {
                                                folderMenuExpanded = false
                                                searchExpanded = true
                                            }
                                        }
                                        .padding(horizontal = 4.dp),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    val favHint = when {
                                        favSearchText.isNotBlank() -> favSearchText
                                        activeFilterCount > 0 -> "筛选 ${filteredFavItems.size}/${favState.items.size}"
                                        else -> ""
                                    }
                                    if (favHint.isNotBlank()) {
                                        Text(
                                            text = favHint,
                                            color = Color(0xFF8A8A94),
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }

                                if (labState.authCookie.isLoggedIn) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                            ) {
                                                folderMenuExpanded = false
                                                searchExpanded = true
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.Rounded.Search,
                                            contentDescription = "搜索收藏",
                                            tint = Color(0xFFD6D6DC),
                                            modifier = Modifier.size(23.dp),
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                            ) {
                                                folderMenuExpanded = false
                                                showFilterSheet = true
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.Rounded.FilterList,
                                            contentDescription = "筛选",
                                            tint = if (activeFilterCount > 0) SilkFeatheredGradients.OpticalPureWhite else Color(0xFFD6D6DC),
                                            modifier = Modifier.size(23.dp),
                                        )
                                        if (activeFilterCount > 0) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(top = 8.dp, end = 8.dp)
                                                    .size(5.dp)
                                                    .clip(CircleShape)
                                                    .background(SilkFeatheredGradients.OpticalPureWhite),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (labState.authCookie.isLoggedIn && favState.error.isNotBlank() && favState.items.isNotEmpty()) {
                Surface(
                    color = OledColors.Danger.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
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
