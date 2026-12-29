package com.igonso.app.ui.screens

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.igonso.app.LocalRequestNotificationPermission
import com.igonso.app.LocalSuppressAutoLock
import com.igonso.app.data.DownloadGalleryTask
import com.igonso.app.data.DownloadStatus
import com.igonso.app.data.IgonsoDownloadManager
import com.igonso.app.data.PageBookmark
import com.igonso.app.data.ReadHistoryEntry
import com.igonso.app.ui.components.EditorialChannelBar
import com.igonso.app.ui.components.IgonsoGalleryCard
import com.igonso.app.ui.components.IgonsoGallerySkeletonGrid
import com.igonso.app.ui.components.ObsidianGlassCard
import com.igonso.app.ui.components.igonsoTextFieldColors
import com.igonso.app.ui.theme.OledColors
import com.igonso.app.ui.viewmodel.IgonsoController
import com.igonso.eh.model.GallerySummary
import kotlinx.coroutines.flow.distinctUntilChanged

private enum class LibrarySegment(val label: String) {
    CLOUD_FAVS("云端收藏"),
    OFFLINE_DOWNLOADS("离线书架"),
    PAGE_BOOKMARKS("单页书签"),
    LOCAL_HISTORY("浏览历史"),
}

private enum class FavFilterMode(val label: String) {
    AND("同时满足 AND"),
    OR("任一满足 OR"),
    NOT("排除 NOT"),
}

/**
 * Igonso Library Tab (`云端收藏 | 离线书架 | 单页书签 | 浏览历史`):
 * - Cloud 10 folders + instant local multi-tag filter (auto-resets on folder switch + load-more helper)
 * - Controller-scoped `.cbz` export with progress bar (never cancels on tab switch!) + cached offline covers
 * - Local search in Offline Downloads & Reading History, Clear History confirm dialog & single-item delete
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun FavoritesScreen(
    controller: IgonsoController,
    scrollToTopNonce: Int = 0,
    onOpenDetail: (Long, String, String) -> Unit,
    onOpenOfflineRead: (DownloadGalleryTask, Int) -> Unit,
    onOpenBookmark: (PageBookmark) -> Unit = {},
    onOpenLogin: () -> Unit,
    bottomPaddingDp: Int = 88,
) {
    val favState by controller.favorites.collectAsState()
    val labState by controller.lab.collectAsState()
    val uiPrefs by controller.uiPrefs.collectAsState()
    val history by controller.readHistory.collectAsState()
    val pageBookmarks by controller.pageBookmarks.collectAsState()
    val downloadTasks by controller.downloadTasks.collectAsState()
    val cbzProgress by controller.cbzExportProgress.collectAsState()
    val isImportingCbz by controller.isImportingCbz.collectAsState()

    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val suppressAutoLock = LocalSuppressAutoLock.current
    val requestNotifPermission = LocalRequestNotificationPermission.current

    var segment by remember { mutableStateOf(LibrarySegment.CLOUD_FAVS) }
    var favSearchText by remember(favState.keyword) { mutableStateOf(favState.keyword) }
    var showSearchInput by remember { mutableStateOf(false) }
    var localFilterQuery by remember { mutableStateOf("") }

    // Local instant multi-tag Favorites Filter state
    var showFilterSheet by remember { mutableStateOf(false) }
    var filterMode by remember { mutableStateOf(FavFilterMode.AND) }
    var selectedFilterTags by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedFilterUploaders by remember { mutableStateOf<Set<String>>(emptySet()) }

    // Confirm dialogs & process-safe CBZ export target
    var deleteDownloadTarget by remember { mutableStateOf<DownloadGalleryTask?>(null) }
    var deleteHistoryTarget by remember { mutableStateOf<ReadHistoryEntry?>(null) }
    var showClearHistoryConfirm by remember { mutableStateOf(false) }
    var showClearBookmarksConfirm by remember { mutableStateOf(false) }
    var pendingCbzGid by rememberSaveable { mutableStateOf<Long?>(null) }

    val cbzImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        Toast.makeText(context, "正在导入本地 CBZ / ZIP 漫画...", Toast.LENGTH_SHORT).show()
        controller.importLocalCbzAsync(context, uri) { result ->
            result.onSuccess { task ->
                Toast.makeText(context, "已导入《${task.title}》（共 ${task.totalPages} 页）", Toast.LENGTH_LONG).show()
            }.onFailure { err ->
                Toast.makeText(context, "导入失败：${err.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    val cbzExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.comicbook+zip"),
    ) { uri ->
        val targetGid = pendingCbzGid
        pendingCbzGid = null
        val task = targetGid?.let { id -> controller.downloadTasks.value.firstOrNull { it.gid == id } }
        if (uri == null || task == null) return@rememberLauncherForActivityResult
        controller.exportCbzAsync(context, task, uri) { result ->
            result.onSuccess { count ->
                Toast.makeText(context, "已导出 CBZ（共 $count 页）", Toast.LENGTH_LONG).show()
            }.onFailure { err ->
                Toast.makeText(context, "导出 CBZ 失败：${err.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    val favGridState = rememberLazyGridState()
    val historyGridState = rememberLazyGridState()
    val offlineListState = rememberLazyListState()
    val bookmarksListState = rememberLazyListState()
    val progressByGid = remember(history) { history.associate { it.gid to it.lastPage } }
    val downloadedGids = remember(downloadTasks) {
        downloadTasks.filter { it.status == DownloadStatus.COMPLETED }.mapTo(HashSet()) { it.gid }
    }

    LaunchedEffect(scrollToTopNonce) {
        if (scrollToTopNonce > 0) {
            when (segment) {
                LibrarySegment.CLOUD_FAVS -> favGridState.animateScrollToItem(0)
                LibrarySegment.OFFLINE_DOWNLOADS -> offlineListState.animateScrollToItem(0)
                LibrarySegment.PAGE_BOOKMARKS -> bookmarksListState.animateScrollToItem(0)
                LibrarySegment.LOCAL_HISTORY -> historyGridState.animateScrollToItem(0)
            }
        }
    }

    LaunchedEffect(labState.authCookie.isLoggedIn, segment) {
        if (segment == LibrarySegment.CLOUD_FAVS && labState.authCookie.isLoggedIn && favState.items.isEmpty() && !favState.isLoading && favState.error.isBlank()) {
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
                if (nearEnd && favState.nextCursor != null && favState.loadMoreError.isBlank() && segment == LibrarySegment.CLOUD_FAVS) {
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OledColors.Background),
    ) {
        // Editorial Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EditorialChannelBar(
                items = LibrarySegment.entries,
                selected = segment,
                labelOf = { seg ->
                    when {
                        seg == LibrarySegment.OFFLINE_DOWNLOADS && downloadTasks.isNotEmpty() -> "${seg.label} (${downloadTasks.size})"
                        seg == LibrarySegment.PAGE_BOOKMARKS && pageBookmarks.isNotEmpty() -> "${seg.label} (${pageBookmarks.size})"
                        else -> seg.label
                    }
                },
                onSelect = {
                    segment = it
                    showSearchInput = false
                    localFilterQuery = ""
                },
                modifier = Modifier.weight(1f),
            )
            when (segment) {
                LibrarySegment.CLOUD_FAVS -> if (labState.authCookie.isLoggedIn) {
                    IconButton(onClick = { showFilterSheet = true }, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.Rounded.FilterList,
                            contentDescription = "多标签本地筛选",
                            tint = if (activeFilterCount > 0) MaterialTheme.colorScheme.primary else OledColors.TextPrimary,
                        )
                    }
                    IconButton(onClick = { showSearchInput = !showSearchInput }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Search, contentDescription = "搜收藏", tint = OledColors.TextPrimary)
                    }
                    IconButton(onClick = { controller.refreshFavorites(favState.selectedSlot, favSearchText) }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "同步收藏", tint = OledColors.TextPrimary)
                    }
                }
                LibrarySegment.OFFLINE_DOWNLOADS -> {
                    IconButton(
                        onClick = {
                            suppressAutoLock()
                            cbzImportLauncher.launch(arrayOf("application/zip", "application/vnd.comicbook+zip", "application/octet-stream", "*/*"))
                        },
                        enabled = !isImportingCbz,
                        modifier = Modifier.size(36.dp),
                    ) {
                        if (isImportingCbz) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.FileOpen, contentDescription = "导入本地 CBZ/ZIP", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    if (downloadTasks.isNotEmpty()) {
                        IconButton(onClick = { showSearchInput = !showSearchInput }, modifier = Modifier.size(36.dp)) {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = "筛选离线书架",
                                tint = if (localFilterQuery.isNotBlank()) MaterialTheme.colorScheme.primary else OledColors.TextPrimary,
                            )
                        }
                    }
                }
                LibrarySegment.PAGE_BOOKMARKS -> if (pageBookmarks.isNotEmpty()) {
                    IconButton(onClick = { showSearchInput = !showSearchInput }, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = "筛选书签",
                            tint = if (localFilterQuery.isNotBlank()) MaterialTheme.colorScheme.primary else OledColors.TextPrimary,
                        )
                    }
                    IconButton(onClick = { showClearBookmarksConfirm = true }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "清空书签", tint = OledColors.TextSecondary)
                    }
                }
                LibrarySegment.LOCAL_HISTORY -> if (history.isNotEmpty()) {
                    IconButton(onClick = { showSearchInput = !showSearchInput }, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = "筛选历史",
                            tint = if (localFilterQuery.isNotBlank()) MaterialTheme.colorScheme.primary else OledColors.TextPrimary,
                        )
                    }
                    IconButton(onClick = { showClearHistoryConfirm = true }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "清空历史", tint = OledColors.TextSecondary)
                    }
                }
            }
        }

        val cols = uiPrefs.gridColumns.coerceIn(2, 3)

        when (segment) {
            LibrarySegment.CLOUD_FAVS -> {
                if (!labState.authCookie.isLoggedIn) {
                    Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(Icons.Rounded.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp))
                            Text("登录 E-Hentai 账号同步 10 大云端收藏夹", color = OledColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                            Text("支持自定义收藏夹名称、颜色分组与单本备注同步", color = OledColors.TextSecondary, fontSize = 12.sp)
                            Button(onClick = onOpenLogin, shape = RoundedCornerShape(10.dp)) {
                                Text("去登录账号")
                            }
                        }
                    }
                } else {
                    if (showSearchInput) {
                        OutlinedTextField(
                            value = favSearchText,
                            onValueChange = { favSearchText = it },
                            placeholder = { Text("在收藏夹内搜索标题或标签...", fontSize = 12.sp) },
                            trailingIcon = {
                                if (favSearchText.isNotEmpty()) {
                                    IconButton(onClick = {
                                        favSearchText = ""
                                        resetLocalFavFilters()
                                        controller.refreshFavorites(favState.selectedSlot, "")
                                    }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "清空", tint = OledColors.TextSecondary)
                                    }
                                }
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = {
                                resetLocalFavFilters()
                                controller.refreshFavorites(favState.selectedSlot, favSearchText)
                            }),
                            colors = igonsoTextFieldColors(),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 4.dp),
                        )
                    }

                    if (activeFilterCount > 0) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "本地筛选 (${filterMode.label}) · 匹配 ${filteredFavItems.size} / ${favState.items.size} 本",
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "清除筛选",
                                color = OledColors.Danger,
                                fontSize = 11.sp,
                                modifier = Modifier.clickable { resetLocalFavFilters() },
                            )
                        }
                    }

                    // 10 Colored Cloud Favorite Folder Pills (switching folder resets local tag filter cleanly!)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        val allSelected = favState.selectedSlot == null
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (allSelected) MaterialTheme.colorScheme.primaryContainer else OledColors.Surface,
                            border = BorderStroke(1.dp, if (allSelected) MaterialTheme.colorScheme.primary else OledColors.Hairline),
                            modifier = Modifier.clickable {
                                resetLocalFavFilters()
                                controller.refreshFavorites(null, favSearchText)
                            },
                        ) {
                            Text(
                                text = "全部",
                                color = if (allSelected) MaterialTheme.colorScheme.primary else OledColors.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (allSelected) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                            )
                        }
                        favState.folders.forEach { folder ->
                            val selected = favState.selectedSlot == folder.slot
                            val dotColor = Color(folder.colorHex)
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (selected) dotColor.copy(alpha = 0.22f) else OledColors.Surface,
                                border = BorderStroke(1.dp, if (selected) dotColor else OledColors.Hairline),
                                modifier = Modifier.clickable {
                                    resetLocalFavFilters()
                                    controller.refreshFavorites(folder.slot, favSearchText)
                                },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(Modifier.size(7.dp).clip(CircleShape).background(dotColor))
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = if (folder.count > 0) "${folder.name} (${folder.count})" else folder.name,
                                        color = if (selected) OledColors.TextPrimary else OledColors.TextSecondary,
                                        fontSize = 12.sp,
                                    )
                                }
                            }
                        }
                    }

                    if (favState.error.isNotBlank() && favState.items.isNotEmpty()) {
                        Surface(
                            color = OledColors.Danger.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, OledColors.Danger.copy(alpha = 0.45f)),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 4.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = favState.error,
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
                                    modifier = Modifier.clickable { controller.refreshFavorites(favState.selectedSlot, favSearchText) },
                                )
                            }
                        }
                    }

                    PullToRefreshBox(
                        isRefreshing = favState.isLoading && favState.items.isNotEmpty(),
                        onRefresh = { controller.refreshFavorites(favState.selectedSlot, favSearchText) },
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        when {
                            favState.isLoading && favState.items.isEmpty() -> {
                                IgonsoGallerySkeletonGrid(
                                    columns = cols,
                                    bottomPaddingDp = bottomPaddingDp,
                                )
                            }
                            favState.error.isNotBlank() && favState.items.isEmpty() -> {
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                        .padding(24.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(favState.error, color = OledColors.Danger, fontSize = 13.sp)
                                        Spacer(Modifier.height(10.dp))
                                        Button(onClick = { controller.refreshFavorites(favState.selectedSlot, favSearchText) }) {
                                            Text("重试")
                                        }
                                    }
                                }
                            }
                            filteredFavItems.isEmpty() -> {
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
                                            if (activeFilterCount > 0) "已加载的 ${favState.items.size} 本中无匹配项" else "该收藏夹暂无画廊",
                                            color = OledColors.TextSecondary,
                                            fontSize = 13.sp,
                                        )
                                        if (activeFilterCount > 0 && favState.nextCursor != null) {
                                            Button(onClick = { controller.loadMoreFavorites() }) {
                                                Text("加载下一页继续匹配", fontSize = 12.sp)
                                            }
                                        }
                                    }
                                }
                            }
                            else -> {
                                LazyVerticalGrid(
                                    state = favGridState,
                                    columns = GridCells.Fixed(cols),
                                    contentPadding = PaddingValues(
                                        start = 12.dp,
                                        end = 12.dp,
                                        top = 4.dp,
                                        bottom = bottomPaddingDp.dp,
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                    items(filteredFavItems, key = { it.gid }) { g ->
                                        IgonsoGalleryCard(
                                            engine = controller.engine,
                                            summary = g,
                                            progressPage = progressByGid[g.gid],
                                            isDownloaded = g.gid in downloadedGids,
                                            onClick = { onOpenDetail(g.gid, g.token, g.coverUrl) },
                                        )
                                    }
                                    if (favState.isLoadingMore) {
                                        item(span = { GridItemSpan(cols) }) {
                                            Box(Modifier.fillMaxWidth().padding(14.dp), contentAlignment = Alignment.Center) {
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
                                                OutlinedButton(onClick = { controller.loadMoreFavorites() }) {
                                                    Text("重试下一页", fontSize = 12.sp)
                                                }
                                            }
                                        }
                                    } else if (activeFilterCount > 0 && favState.nextCursor != null) {
                                        item(span = { GridItemSpan(cols) }) {
                                            Box(Modifier.fillMaxWidth().padding(10.dp), contentAlignment = Alignment.Center) {
                                                OutlinedButton(onClick = { controller.loadMoreFavorites() }) {
                                                    Text("加载更多收藏以继续筛选", fontSize = 12.sp)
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

            LibrarySegment.OFFLINE_DOWNLOADS -> {
                // O(1) cached total disk bytes (zero walkTopDown filesystem traversal on UI recomposition!)
                val diskBytes = remember(downloadTasks) { controller.engine.downloadManager.totalDiskBytes() }
                val completedCount = downloadTasks.count { it.status == DownloadStatus.COMPLETED }
                val activeCount = downloadTasks.count { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED }
                val resumableCount = downloadTasks.count { it.status == DownloadStatus.PAUSED || it.status == DownloadStatus.FAILED }
                val filteredTasks = remember(downloadTasks, localFilterQuery) {
                    val q = localFilterQuery.trim()
                    if (q.isEmpty()) downloadTasks
                    else downloadTasks.filter { it.title.contains(q, ignoreCase = true) || it.gid.toString().contains(q) }
                }

                if (showSearchInput && downloadTasks.isNotEmpty()) {
                    OutlinedTextField(
                        value = localFilterQuery,
                        onValueChange = { localFilterQuery = it },
                        placeholder = { Text("搜索离线画廊标题或 GID...", fontSize = 12.sp) },
                        trailingIcon = {
                            if (localFilterQuery.isNotEmpty()) {
                                IconButton(onClick = { localFilterQuery = "" }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "清空", tint = OledColors.TextSecondary)
                                }
                            }
                        },
                        singleLine = true,
                        colors = igonsoTextFieldColors(),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                    )
                }

                if (downloadTasks.isEmpty()) {
                    Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Rounded.DownloadDone, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp))
                            Text("离线书架还是空的", color = OledColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                            Text("在画廊详情页底部点击下载图标，或直接导入本地 .cbz / .zip 漫画包", color = OledColors.TextSecondary, fontSize = 12.sp)
                            OutlinedButton(
                                onClick = {
                                    suppressAutoLock()
                                    cbzImportLauncher.launch(arrayOf("application/zip", "application/vnd.comicbook+zip", "application/octet-stream", "*/*"))
                                },
                                enabled = !isImportingCbz,
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (isImportingCbz) "正在导入..." else "导入本地 CBZ / ZIP 漫画", fontSize = 12.sp)
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        state = offlineListState,
                        contentPadding = PaddingValues(
                            start = 14.dp,
                            end = 14.dp,
                            top = 6.dp,
                            bottom = bottomPaddingDp.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        item {
                            ObsidianGlassCard(contentPadding = 12.dp) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                "离线书架 · 已完成 $completedCount / ${downloadTasks.size} 本",
                                                color = OledColors.TextPrimary,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.sp,
                                            )
                                            Text(
                                                "已占存储 %.1f MB · 支持飞行模式 0ms 离线直读与无损极速 CBZ 归档".format(diskBytes / (1024f * 1024f)),
                                                color = OledColors.TextSecondary,
                                                fontSize = 11.sp,
                                            )
                                        }
                                        if (cbzProgress != null) {
                                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                        }
                                    }
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = OledColors.SurfaceElevated,
                                            border = BorderStroke(1.dp, OledColors.Hairline),
                                            modifier = Modifier.clickable(enabled = !isImportingCbz) {
                                                suppressAutoLock()
                                                cbzImportLauncher.launch(arrayOf("application/zip", "application/vnd.comicbook+zip", "application/octet-stream", "*/*"))
                                            },
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Icon(Icons.Rounded.FileOpen, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(13.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text(if (isImportingCbz) "导入中..." else "导入 CBZ/ZIP", color = OledColors.TextPrimary, fontSize = 11.sp)
                                            }
                                        }
                                        if (activeCount > 0) {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = OledColors.SurfaceElevated,
                                                border = BorderStroke(1.dp, OledColors.Hairline),
                                                modifier = Modifier.clickable { controller.pauseAllDownloads() },
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Icon(Icons.Rounded.Pause, contentDescription = null, tint = OledColors.TextPrimary, modifier = Modifier.size(13.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("全部暂停 ($activeCount)", color = OledColors.TextPrimary, fontSize = 11.sp)
                                                }
                                            }
                                        }
                                        if (resumableCount > 0) {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                                                modifier = Modifier.clickable {
                                                    requestNotifPermission()
                                                    controller.resumeAllDownloads()
                                                },
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(13.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("全部继续 ($resumableCount)", color = MaterialTheme.colorScheme.primary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                                }
                                            }
                                        }
                                    }
                                    cbzProgress?.let { prog ->
                                        Text(
                                            "正在导出 CBZ：${prog.done}/${prog.total} 页（切换标签不会中断）",
                                            color = MaterialTheme.colorScheme.primary,
                                            fontSize = 11.sp,
                                        )
                                        LinearProgressIndicator(
                                            progress = { (prog.done.toFloat() / prog.total.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f) },
                                            modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape),
                                        )
                                    }
                                }
                            }
                        }

                        if (filteredTasks.isEmpty()) {
                            item {
                                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                    Text("无匹配的离线画廊", color = OledColors.TextSecondary, fontSize = 13.sp)
                                }
                            }
                        } else {
                            items(filteredTasks, key = { it.gid }) { task ->
                                OfflineDownloadTaskCard(
                                    controller = controller,
                                    task = task,
                                    savedPage = progressByGid[task.gid] ?: 1,
                                    onOpenDetail = {
                                        if (IgonsoDownloadManager.isLocalCbzGid(task.gid)) {
                                            onOpenOfflineRead(task, progressByGid[task.gid] ?: 1)
                                        } else {
                                            onOpenDetail(task.gid, task.token, task.coverUrl)
                                        }
                                    },
                                    onReadOffline = { onOpenOfflineRead(task, progressByGid[task.gid] ?: 1) },
                                    onPause = { controller.pauseDownload(task.gid) },
                                    onResume = {
                                        requestNotifPermission()
                                        controller.resumeDownload(task.gid)
                                    },
                                    onExportCbz = {
                                        val safeName = task.title
                                            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
                                            .take(48)
                                            .ifBlank { "gallery_${task.gid}" }
                                        pendingCbzGid = task.gid
                                        suppressAutoLock()
                                        cbzExportLauncher.launch("${safeName}_${task.gid}.cbz")
                                    },
                                    onDelete = { deleteDownloadTarget = task },
                                )
                            }
                        }
                    }
                }
            }

            LibrarySegment.PAGE_BOOKMARKS -> {
                val filteredBookmarks = remember(pageBookmarks, localFilterQuery) {
                    val q = localFilterQuery.trim()
                    if (q.isEmpty()) pageBookmarks
                    else pageBookmarks.filter { it.title.contains(q, ignoreCase = true) || it.gid.toString().contains(q) }
                }
                if (showSearchInput && pageBookmarks.isNotEmpty()) {
                    OutlinedTextField(
                        value = localFilterQuery,
                        onValueChange = { localFilterQuery = it },
                        placeholder = { Text("搜索书签标题或 GID...", fontSize = 12.sp) },
                        trailingIcon = {
                            if (localFilterQuery.isNotEmpty()) {
                                IconButton(onClick = { localFilterQuery = "" }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "清空", tint = OledColors.TextSecondary)
                                }
                            }
                        },
                        singleLine = true,
                        colors = igonsoTextFieldColors(),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                    )
                }
                if (filteredBookmarks.isEmpty()) {
                    Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Rounded.Bookmark, contentDescription = null, tint = OledColors.Warning, modifier = Modifier.size(44.dp))
                            Text(
                                if (pageBookmarks.isEmpty()) "还没有单页书签" else "无匹配的单页书签",
                                color = OledColors.TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                            )
                            Text("看漫时点顶栏书签图标或长按画面即可收藏单页，随时一键直达", color = OledColors.TextSecondary, fontSize = 12.sp)
                        }
                    }
                } else {
                    LazyColumn(
                        state = bookmarksListState,
                        contentPadding = PaddingValues(
                            start = 14.dp,
                            end = 14.dp,
                            top = 6.dp,
                            bottom = bottomPaddingDp.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(filteredBookmarks, key = { "${it.gid}_${it.pageIndex}" }) { bm ->
                            ObsidianGlassCard(
                                contentPadding = 11.dp,
                                modifier = Modifier.clickable { onOpenBookmark(bm) },
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(56.dp)
                                            .aspectRatio(0.71f)
                                            .clip(RoundedCornerShape(7.dp))
                                            .background(OledColors.SurfaceElevated),
                                    ) {
                                        if (bm.coverUrl.isNotBlank()) {
                                            EhAsyncBitmapImage(
                                                engine = controller.engine,
                                                url = bm.coverUrl,
                                                contentDescription = bm.title,
                                                modifier = Modifier.fillMaxSize(),
                                                allowTapRetry = false,
                                            )
                                        } else {
                                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                                Icon(Icons.Rounded.Bookmark, contentDescription = null, tint = OledColors.Warning, modifier = Modifier.size(22.dp))
                                            }
                                        }
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(
                                            text = bm.title,
                                            color = OledColors.TextPrimary,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(5.dp),
                                                color = OledColors.Warning.copy(alpha = 0.16f),
                                                border = BorderStroke(1.dp, OledColors.Warning.copy(alpha = 0.5f)),
                                            ) {
                                                Text(
                                                    text = "第 ${bm.pageIndex} / ${bm.totalPages} 页",
                                                    color = OledColors.Warning,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                )
                                            }
                                            Text("点击直跳此页", color = MaterialTheme.colorScheme.primary, fontSize = 11.sp)
                                        }
                                    }
                                    IconButton(
                                        onClick = { controller.removePageBookmark(bm.gid, bm.pageIndex) },
                                        modifier = Modifier.size(30.dp),
                                    ) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除书签", tint = OledColors.TextSecondary, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            LibrarySegment.LOCAL_HISTORY -> {
                val filteredHistory = remember(history, localFilterQuery) {
                    val q = localFilterQuery.trim()
                    if (q.isEmpty()) history
                    else history.filter { it.title.contains(q, ignoreCase = true) || it.gid.toString().contains(q) }
                }

                if (showSearchInput && history.isNotEmpty()) {
                    OutlinedTextField(
                        value = localFilterQuery,
                        onValueChange = { localFilterQuery = it },
                        placeholder = { Text("搜索浏览历史标题或 GID...", fontSize = 12.sp) },
                        trailingIcon = {
                            if (localFilterQuery.isNotEmpty()) {
                                IconButton(onClick = { localFilterQuery = "" }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "清空", tint = OledColors.TextSecondary)
                                }
                            }
                        },
                        singleLine = true,
                        colors = igonsoTextFieldColors(),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                    )
                }

                if (filteredHistory.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            if (history.isEmpty()) "还没有阅读记录，去「探索」挑一本看看吧" else "无匹配的历史记录",
                            color = OledColors.TextSecondary,
                            fontSize = 13.sp,
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        state = historyGridState,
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
                        item(span = { GridItemSpan(cols) }) {
                            Text(
                                "共 ${filteredHistory.size} 条记录 · 长按卡片可删除单条",
                                color = OledColors.TextSecondary,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 2.dp),
                            )
                        }
                        items(filteredHistory, key = { it.gid }) { entry ->
                            IgonsoGalleryCard(
                                engine = controller.engine,
                                summary = entry.toSummary(),
                                progressPage = entry.lastPage,
                                isDownloaded = entry.gid in downloadedGids,
                                onClick = { onOpenDetail(entry.gid, entry.token, entry.coverUrl) },
                                onLongClick = { deleteHistoryTarget = entry },
                            )
                        }
                    }
                }
            }
        }
    }

    // Instant Multi-Tag Favorites Filter Sheet
    if (showFilterSheet) {
        val translator = controller.engine.tagTranslator
        val tagFreq = remember(favState.items) {
            favState.items
                .flatMap { it.tags }
                .groupingBy { it }
                .eachCount()
                .entries
                .sortedByDescending { it.value }
                .take(48)
        }
        val uploaderFreq = remember(favState.items) {
            favState.items
                .map { it.uploader }
                .filter { it.isNotBlank() }
                .groupingBy { it }
                .eachCount()
                .entries
                .sortedByDescending { it.value }
                .take(20)
        }
        ModalBottomSheet(
            onDismissRequest = { showFilterSheet = false },
            containerColor = OledColors.Surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text("收藏夹本地瞬间筛选", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text(
                            "0ms 客户端即时过滤 · 当前匹配 ${filteredFavItems.size} / ${favState.items.size} 本",
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 11.sp,
                        )
                    }
                    TextButton(onClick = { resetLocalFavFilters() }) { Text("重置") }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FavFilterMode.entries.forEach { mode ->
                        val active = filterMode == mode
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (active) MaterialTheme.colorScheme.primaryContainer else OledColors.SurfaceElevated,
                            border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else OledColors.Hairline),
                            modifier = Modifier.weight(1f).clickable { filterMode = mode },
                        ) {
                            Box(Modifier.padding(vertical = 7.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    mode.label,
                                    color = if (active) MaterialTheme.colorScheme.primary else OledColors.TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            }
                        }
                    }
                }

                if (tagFreq.isNotEmpty()) {
                    Text("按标签筛选 (${tagFreq.size})", color = OledColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        tagFreq.forEach { (tag, count) ->
                            val rawKey = tag.raw
                            val selected = rawKey in selectedFilterTags
                            val label = if (tag.namespace.isNotBlank()) {
                                translator.translateTag(tag.namespace, tag.name)
                            } else {
                                tag.name
                            }
                            Surface(
                                shape = RoundedCornerShape(7.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else OledColors.SurfaceElevated,
                                border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else OledColors.Hairline),
                                modifier = Modifier.clickable {
                                    selectedFilterTags = if (selected) selectedFilterTags - rawKey else selectedFilterTags + rawKey
                                },
                            ) {
                                Text(
                                    text = "$label ($count)",
                                    color = if (selected) MaterialTheme.colorScheme.primary else OledColors.TextPrimary,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }
                } else {
                    Text("当前已载入的收藏页暂无标签元数据", color = OledColors.TextSecondary, fontSize = 12.sp)
                }

                if (uploaderFreq.isNotEmpty()) {
                    Text("按上传者筛选", color = OledColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        uploaderFreq.forEach { (uploader, count) ->
                            val selected = uploader in selectedFilterUploaders
                            Surface(
                                shape = RoundedCornerShape(7.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else OledColors.SurfaceElevated,
                                border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else OledColors.Hairline),
                                modifier = Modifier.clickable {
                                    selectedFilterUploaders = if (selected) selectedFilterUploaders - uploader else selectedFilterUploaders + uploader
                                },
                            ) {
                                Text(
                                    text = "$uploader ($count)",
                                    color = if (selected) MaterialTheme.colorScheme.primary else OledColors.TextPrimary,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }
                }

                Button(
                    onClick = { showFilterSheet = false },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                ) {
                    Text("查看匹配的 ${filteredFavItems.size} 本画廊")
                }
                Spacer(Modifier.height(18.dp))
            }
        }
    }

    // Delete offline download confirmation
    deleteDownloadTarget?.let { task ->
        AlertDialog(
            onDismissRequest = { deleteDownloadTarget = null },
            containerColor = OledColors.Surface,
            title = { Text("删除离线画廊？", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = { Text("将永久删除《${task.title}》的 ${task.downloadedPages} 页本地缓存文件，云端收藏不受影响。", color = OledColors.TextSecondary, fontSize = 12.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        controller.deleteDownload(task.gid)
                        deleteDownloadTarget = null
                        Toast.makeText(context, "已删除离线画廊", Toast.LENGTH_SHORT).show()
                    },
                ) { Text("确认删除") }
            },
            dismissButton = {
                TextButton(onClick = { deleteDownloadTarget = null }) { Text("取消") }
            },
        )
    }

    // Single reading history item delete dialog
    deleteHistoryTarget?.let { entry ->
        AlertDialog(
            onDismissRequest = { deleteHistoryTarget = null },
            containerColor = OledColors.Surface,
            title = { Text("移除该条历史？", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = { Text("《${entry.title}》（读至第 ${entry.lastPage} 页）", color = OledColors.TextSecondary, fontSize = 12.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        controller.removeReadHistory(entry.gid)
                        deleteHistoryTarget = null
                    },
                ) { Text("移除") }
            },
            dismissButton = {
                TextButton(onClick = { deleteHistoryTarget = null }) { Text("取消") }
            },
        )
    }

    // Clear ALL bookmarks confirmation dialog
    if (showClearBookmarksConfirm) {
        AlertDialog(
            onDismissRequest = { showClearBookmarksConfirm = false },
            containerColor = OledColors.Surface,
            title = { Text("清空全部单页书签？", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = { Text("将清除全部 ${pageBookmarks.size} 条单页书签，无法撤销。", color = OledColors.TextSecondary, fontSize = 12.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        controller.clearPageBookmarks()
                        showClearBookmarksConfirm = false
                        Toast.makeText(context, "已清空单页书签", Toast.LENGTH_SHORT).show()
                    },
                ) { Text("确认清空") }
            },
            dismissButton = {
                TextButton(onClick = { showClearBookmarksConfirm = false }) { Text("取消") }
            },
        )
    }

    // Clear ALL reading history confirmation dialog
    if (showClearHistoryConfirm) {
        AlertDialog(
            onDismissRequest = { showClearHistoryConfirm = false },
            containerColor = OledColors.Surface,
            title = { Text("清空全部浏览历史？", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = { Text("将清除全部 ${history.size} 条本地阅读记录与续读页码，无法撤销。", color = OledColors.TextSecondary, fontSize = 12.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        controller.clearReadHistory()
                        showClearHistoryConfirm = false
                        Toast.makeText(context, "已清空浏览历史", Toast.LENGTH_SHORT).show()
                    },
                ) { Text("确认清空") }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryConfirm = false }) { Text("取消") }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OfflineDownloadTaskCard(
    controller: IgonsoController,
    task: DownloadGalleryTask,
    savedPage: Int,
    onOpenDetail: () -> Unit,
    onReadOffline: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onExportCbz: () -> Unit,
    onDelete: () -> Unit,
) {
    // Keyed ONLY on task.gid & backed by engine RAM LRU cache (zero disk re-decode per page!)
    val ramCover = remember(task.gid) { controller.engine.getCachedOfflineCoverBitmap(task.gid) }
    val localCoverBmp by produceState<Bitmap?>(initialValue = ramCover, key1 = task.gid) {
        if (ramCover != null && !ramCover.isRecycled) {
            value = ramCover
            return@produceState
        }
        value = controller.engine.loadOfflineCoverBitmap(task.gid)
    }

    val statusColor = when (task.status) {
        DownloadStatus.COMPLETED -> OledColors.Success
        DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> MaterialTheme.colorScheme.primary
        DownloadStatus.PAUSED -> OledColors.Warning
        DownloadStatus.FAILED -> OledColors.Danger
    }

    ObsidianGlassCard(
        accent = if (task.status == DownloadStatus.COMPLETED) OledColors.Success else null,
        contentPadding = 11.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(11.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .width(72.dp)
                    .aspectRatio(0.71f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(OledColors.SurfaceElevated)
                    .clickable { onOpenDetail() },
            ) {
                val safeBmp = localCoverBmp?.takeIf { !it.isRecycled }
                if (safeBmp != null) {
                    val img = remember(safeBmp) { safeBmp.asImageBitmap() }
                    Image(
                        bitmap = img,
                        contentDescription = task.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    EhAsyncBitmapImage(
                        engine = controller.engine,
                        url = task.coverUrl,
                        contentDescription = task.title,
                        modifier = Modifier.fillMaxSize(),
                        allowTapRetry = false,
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = task.title,
                    color = OledColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable { onOpenDetail() },
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(5.dp),
                        color = statusColor.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.55f)),
                    ) {
                        Text(
                            text = task.status.label,
                            color = statusColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                    }
                    Text(
                        text = "${task.downloadedPages} / ${task.totalPages} 页",
                        color = OledColors.TextSecondary,
                        fontSize = 11.sp,
                    )
                    if (task.failedPages > 0) {
                        Text("失败 ${task.failedPages}", color = OledColors.Danger, fontSize = 10.sp)
                    }
                }

                LinearProgressIndicator(
                    progress = { task.progress },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                    color = statusColor,
                    trackColor = OledColors.SurfaceElevated,
                )

                if (task.lastError.isNotBlank()) {
                    Text(task.lastError, color = OledColors.Danger, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    if (task.downloadedPages > 0) {
                        Surface(
                            shape = RoundedCornerShape(7.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                            modifier = Modifier.clickable { onReadOffline() },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(13.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    if (savedPage > 1) "离线续读 P$savedPage" else "离线阅读",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    when (task.status) {
                        DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> {
                            Surface(
                                shape = RoundedCornerShape(7.dp),
                                color = OledColors.SurfaceElevated,
                                border = BorderStroke(1.dp, OledColors.Hairline),
                                modifier = Modifier.clickable { onPause() },
                            ) {
                                Row(Modifier.padding(horizontal = 8.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Pause, contentDescription = null, tint = OledColors.TextPrimary, modifier = Modifier.size(13.dp))
                                    Spacer(Modifier.width(3.dp))
                                    Text("暂停", color = OledColors.TextPrimary, fontSize = 11.sp)
                                }
                            }
                        }
                        DownloadStatus.PAUSED, DownloadStatus.FAILED -> {
                            Surface(
                                shape = RoundedCornerShape(7.dp),
                                color = OledColors.Warning.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, OledColors.Warning.copy(alpha = 0.5f)),
                                modifier = Modifier.clickable { onResume() },
                            ) {
                                Row(Modifier.padding(horizontal = 8.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = OledColors.Warning, modifier = Modifier.size(13.dp))
                                    Spacer(Modifier.width(3.dp))
                                    Text(if (task.status == DownloadStatus.FAILED) "补下失败页" else "继续", color = OledColors.Warning, fontSize = 11.sp)
                                }
                            }
                        }
                        DownloadStatus.COMPLETED -> Unit
                    }

                    if (task.downloadedPages > 0) {
                        Surface(
                            shape = RoundedCornerShape(7.dp),
                            color = OledColors.SurfaceElevated,
                            border = BorderStroke(1.dp, OledColors.Hairline),
                            modifier = Modifier.clickable { onExportCbz() },
                        ) {
                            Row(Modifier.padding(horizontal = 8.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Archive, contentDescription = null, tint = OledColors.TextSecondary, modifier = Modifier.size(13.dp))
                                Spacer(Modifier.width(3.dp))
                                Text("CBZ", color = OledColors.TextSecondary, fontSize = 11.sp)
                            }
                        }
                    }

                    IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除", tint = OledColors.TextSecondary, modifier = Modifier.size(16.dp))
                    }
                }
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
