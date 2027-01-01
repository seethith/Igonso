package com.igonso.app.ui.screens

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.igonso.app.LocalRequestNotificationPermission
import com.igonso.app.LocalSuppressAutoLock
import com.igonso.app.data.DownloadGalleryTask
import com.igonso.app.data.DownloadStatus
import com.igonso.app.data.IgonsoDownloadManager
import com.igonso.app.data.PageBookmark
import com.igonso.app.data.QuickSearchBookmark
import com.igonso.app.data.ReadHistoryEntry
import com.igonso.app.ui.components.HitonseeBorderlessFilterTab
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.igonso.app.ui.components.HitonseeLazyGridFastScrollOverlay
import androidx.compose.runtime.CompositionLocalProvider
import com.igonso.app.ui.interaction.LocalGridScrolling
import com.igonso.app.ui.components.HitonseeSectionCard
import com.igonso.app.ui.components.HitonseeTagChip
import com.igonso.app.ui.components.HitonseeTopBar
import com.igonso.app.ui.components.IgonsoGalleryCard
import com.igonso.app.ui.components.igonsoTextFieldColors
import com.igonso.app.ui.components.rememberGalleryGridColumns
import com.igonso.app.ui.theme.OledColors
import com.igonso.app.ui.viewmodel.IgonsoController

/**
 * Dedicated Offline Downloads & Local CBZ Library Sub-Screen (opened from UserCenter QuickActionTile `离线`).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DownloadsScreen(
    controller: IgonsoController,
    onBack: () -> Unit,
    onOpenDetail: (Long, String, String) -> Unit,
    onOpenOfflineRead: (DownloadGalleryTask, Int) -> Unit,
) {
    val downloadTasks by controller.downloadTasks.collectAsState()
    val history by controller.readHistory.collectAsState()
    val cbzProgress by controller.cbzExportProgress.collectAsState()
    val isImportingCbz by controller.isImportingCbz.collectAsState()
    val context = LocalContext.current
    val suppressAutoLock = LocalSuppressAutoLock.current
    val requestNotifPermission = LocalRequestNotificationPermission.current

    var showSearch by remember { mutableStateOf(false) }
    var filterQuery by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<DownloadGalleryTask?>(null) }
    var pendingCbzGid by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedGids by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }

    val progressByGid = remember(history) { history.associate { it.gid to it.lastPage } }
    val diskBytes = remember(downloadTasks) { controller.engine.downloadManager.totalDiskBytes() }
    val completedCount = downloadTasks.count { it.status == DownloadStatus.COMPLETED }
    val activeCount = downloadTasks.count { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED }
    val resumableCount = downloadTasks.count { it.status == DownloadStatus.PAUSED || it.status == DownloadStatus.FAILED }
    val filteredTasks = remember(downloadTasks, filterQuery) {
        val q = filterQuery.trim()
        if (q.isEmpty()) downloadTasks
        else downloadTasks.filter { it.title.contains(q, ignoreCase = true) || it.gid.toString().contains(q) }
    }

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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        HitonseeTopBar(
            title = if (selectionMode) "已选 ${selectedGids.size} 本" else "离线书架",
            subtitle = if (!selectionMode && downloadTasks.isNotEmpty()) "$completedCount/${downloadTasks.size} 本 · %.1f MB".format(diskBytes / (1024f * 1024f)) else null,
            onBack = {
                if (selectionMode) {
                    selectionMode = false
                    selectedGids = emptySet()
                } else {
                    onBack()
                }
            },
            actions = {
                if (selectionMode) {
                    val allSelected = filteredTasks.isNotEmpty() && filteredTasks.all { it.gid in selectedGids }
                    TextButton(
                        onClick = {
                            selectedGids = if (allSelected) emptySet() else filteredTasks.mapTo(HashSet()) { it.gid }
                        },
                    ) {
                        Text(if (allSelected) "全不选" else "全选", fontSize = 13.sp)
                    }
                } else {
                    if (isImportingCbz) {
                        CircularProgressIndicator(Modifier.padding(end = 12.dp).size(18.dp), strokeWidth = 2.dp)
                    } else {
                        IconButton(
                            onClick = {
                                suppressAutoLock()
                                cbzImportLauncher.launch(arrayOf("application/zip", "application/vnd.comicbook+zip", "application/octet-stream", "*/*"))
                            },
                        ) {
                            Icon(Icons.Rounded.FileOpen, contentDescription = "导入 CBZ/ZIP", tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f))
                        }
                    }
                    if (downloadTasks.isNotEmpty()) {
                        IconButton(onClick = { selectionMode = true }) {
                            Icon(Icons.Rounded.Checklist, contentDescription = "批量管理", tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.82f))
                        }
                        IconButton(onClick = { showSearch = !showSearch }) {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = "搜索",
                                tint = if (showSearch || filterQuery.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f),
                            )
                        }
                    }
                }
            },
        )

        if (selectionMode && selectedGids.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HitonseeTagChip(
                    label = "批量继续",
                    selected = true,
                    onClick = {
                        requestNotifPermission()
                        controller.batchResumeDownloads(selectedGids)
                        selectionMode = false
                        selectedGids = emptySet()
                    },
                )
                HitonseeTagChip(
                    label = "批量暂停",
                    onClick = {
                        controller.batchPauseDownloads(selectedGids)
                        selectionMode = false
                        selectedGids = emptySet()
                    },
                )
                HitonseeTagChip(
                    label = "批量删除 (${selectedGids.size})",
                    containerColor = OledColors.Danger.copy(alpha = 0.16f),
                    contentColor = OledColors.Danger,
                    onClick = { showBatchDeleteConfirm = true },
                )
            }
        }

        if (showSearch && downloadTasks.isNotEmpty()) {
            OutlinedTextField(
                value = filterQuery,
                onValueChange = { filterQuery = it },
                placeholder = { Text("搜索离线标题或 GID...", fontSize = 12.5.sp) },
                trailingIcon = {
                    if (filterQuery.isNotEmpty()) {
                        IconButton(onClick = { filterQuery = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "清空", tint = OledColors.TextSecondary)
                        }
                    }
                },
                singleLine = true,
                colors = igonsoTextFieldColors(),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }

        if (downloadTasks.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CleanEmptyBlock(
                    icon = Icons.Rounded.DownloadDone,
                    title = "离线书架还是空的",
                    subtitle = "在画廊详情页点击下载即可 0ms 离线阅读，或导入本地 .cbz / .zip",
                ) {
                    Button(
                        onClick = {
                            suppressAutoLock()
                            cbzImportLauncher.launch(arrayOf("application/zip", "application/vnd.comicbook+zip", "application/octet-stream", "*/*"))
                        },
                        enabled = !isImportingCbz,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text(if (isImportingCbz) "正在导入..." else "导入本地 CBZ / ZIP")
                    }
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (activeCount > 0 || resumableCount > 0 || cbzProgress != null) {
                    item {
                        HitonseeSectionCard {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (activeCount > 0) {
                                    HitonseeTagChip(label = "全部暂停 ($activeCount)", onClick = { controller.pauseAllDownloads() })
                                }
                                if (resumableCount > 0) {
                                    HitonseeTagChip(
                                        label = "全部继续 ($resumableCount)",
                                        selected = true,
                                        onClick = {
                                            requestNotifPermission()
                                            controller.resumeAllDownloads()
                                        },
                                    )
                                }
                            }
                            cbzProgress?.let { prog ->
                                Text("正在导出 CBZ：${prog.done}/${prog.total} 页", color = MaterialTheme.colorScheme.primary, fontSize = 11.5.sp)
                                LinearProgressIndicator(
                                    progress = { (prog.done.toFloat() / prog.total.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape),
                                )
                            }
                        }
                    }
                }

                items(filteredTasks, key = { it.gid }) { task ->
                    val isSelected = task.gid in selectedGids
                    OfflineDownloadRow(
                        controller = controller,
                        task = task,
                        savedPage = progressByGid[task.gid] ?: 1,
                        selectionMode = selectionMode,
                        isSelected = isSelected,
                        onToggleSelect = {
                            selectionMode = true
                            selectedGids = if (isSelected) selectedGids - task.gid else selectedGids + task.gid
                        },
                        onOpenDetail = {
                            if (selectionMode) {
                                selectedGids = if (isSelected) selectedGids - task.gid else selectedGids + task.gid
                            } else if (IgonsoDownloadManager.isLocalCbzGid(task.gid)) {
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
                            val safeName = task.title.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(48).ifBlank { "gallery_${task.gid}" }
                            pendingCbzGid = task.gid
                            suppressAutoLock()
                            cbzExportLauncher.launch("${safeName}_${task.gid}.cbz")
                        },
                        onDelete = { deleteTarget = task },
                    )
                }
            }
        }
    }

    deleteTarget?.let { task ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("删除离线画廊？", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = { Text("将删除《${task.title}》的 ${task.downloadedPages} 页本地缓存，云端收藏不受影响。", color = OledColors.TextSecondary, fontSize = 13.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        controller.deleteDownload(task.gid)
                        deleteTarget = null
                        Toast.makeText(context, "已删除离线画廊", Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(8.dp),
                ) { Text("确认删除") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("取消") }
            },
        )
    }

    if (showBatchDeleteConfirm && selectedGids.isNotEmpty()) {
        val targets = selectedGids.toList()
        AlertDialog(
            onDismissRequest = { showBatchDeleteConfirm = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("批量删除 ${targets.size} 本离线画廊？", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = { Text("将删除选中画廊的全部本地离线图片文件，云端收藏不受影响。", color = OledColors.TextSecondary, fontSize = 13.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        controller.batchDeleteDownloads(targets)
                        showBatchDeleteConfirm = false
                        selectionMode = false
                        selectedGids = emptySet()
                        Toast.makeText(context, "已批量删除 ${targets.size} 本离线画廊", Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(8.dp),
                ) { Text("确认删除") }
            },
            dismissButton = { TextButton(onClick = { showBatchDeleteConfirm = false }) { Text("取消") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun OfflineDownloadRow(
    controller: IgonsoController,
    task: DownloadGalleryTask,
    savedPage: Int,
    selectionMode: Boolean = false,
    isSelected: Boolean = false,
    onToggleSelect: () -> Unit = {},
    onOpenDetail: () -> Unit,
    onReadOffline: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onExportCbz: () -> Unit,
    onDelete: () -> Unit,
) {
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

    HitonseeSectionCard(
        contentPadding = 12.dp,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .then(
                if (selectionMode && isSelected) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp))
                else Modifier
            )
            .combinedClickable(
                onClick = { if (selectionMode) onToggleSelect() else onOpenDetail() },
                onLongClick = onToggleSelect,
            ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            if (selectionMode) {
                Box(
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh)
                        .border(1.5.dp, if (isSelected) MaterialTheme.colorScheme.primary else OledColors.TextMuted, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isSelected) {
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(14.dp))
                    }
                }
            }
            Box(
                modifier = Modifier
                    .width(68.dp)
                    .aspectRatio(0.71f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable { onOpenDetail() },
            ) {
                val safeBmp = localCoverBmp?.takeIf { !it.isRecycled }
                if (safeBmp != null) {
                    val img = remember(safeBmp) { safeBmp.asImageBitmap() }
                    Image(bitmap = img, contentDescription = task.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    EhAsyncBitmapImage(engine = controller.engine, url = task.coverUrl, contentDescription = task.title, modifier = Modifier.fillMaxSize(), allowTapRetry = false)
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = task.title,
                    color = OledColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    lineHeight = 18.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable { onOpenDetail() },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(task.status.label, color = statusColor, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    Text("${task.downloadedPages} / ${task.totalPages} 页", color = OledColors.TextSecondary, fontSize = 11.5.sp)
                    if (task.failedPages > 0) {
                        Text("失败 ${task.failedPages}", color = OledColors.Danger, fontSize = 11.sp)
                    }
                }
                LinearProgressIndicator(
                    progress = { task.progress },
                    modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape),
                    color = statusColor,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                )
                if (task.lastError.isNotBlank()) {
                    Text(task.lastError, color = OledColors.Danger, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    if (task.downloadedPages > 0) {
                        HitonseeTagChip(
                            label = if (savedPage > 1) "续读 P$savedPage" else "阅读",
                            selected = true,
                            onClick = onReadOffline,
                        )
                    }
                    when (task.status) {
                        DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> HitonseeTagChip(label = "暂停", onClick = onPause)
                        DownloadStatus.PAUSED, DownloadStatus.FAILED -> HitonseeTagChip(
                            label = if (task.status == DownloadStatus.FAILED) "补下" else "继续",
                            onClick = onResume,
                        )
                        DownloadStatus.COMPLETED -> Unit
                    }
                    if (task.downloadedPages > 0) {
                        HitonseeTagChip(label = "导出 CBZ", onClick = onExportCbz)
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除", tint = OledColors.TextSecondary, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

/**
 * Unified Bookmarks Sub-Screen (opened from UserCenter QuickActionTile `书签`):
 * - Tab 1: 搜索书签 (EhViewer-style Quick Search / Saved View Bookmarks)
 * - Tab 2: 单页书签 (Gallery Single-Page Bookmarks)
 */
@Composable
fun BookmarksScreen(
    controller: IgonsoController,
    onBack: () -> Unit,
    onOpenBookmark: (PageBookmark) -> Unit,
    onApplyQuickSearch: (QuickSearchBookmark) -> Unit = {},
    onEditQuickSearch: (QuickSearchBookmark) -> Unit = {},
) {
    val pageBookmarks by controller.pageBookmarks.collectAsState()
    val quickSearchBookmarks by controller.quickSearchBookmarks.collectAsState()
    val context = LocalContext.current
    var activeTab by rememberSaveable { mutableStateOf(0) } // 0 = 搜索书签, 1 = 单页书签
    var showSearch by remember { mutableStateOf(false) }
    var filterQuery by remember { mutableStateOf("") }
    var showClearConfirm by remember { mutableStateOf(false) }

    val filteredQuick = remember(quickSearchBookmarks, filterQuery) {
        val q = filterQuery.trim()
        if (q.isEmpty()) quickSearchBookmarks
        else quickSearchBookmarks.filter {
            it.name.contains(q, ignoreCase = true) || it.keyword.contains(q, ignoreCase = true)
        }
    }
    val filteredPages = remember(pageBookmarks, filterQuery) {
        val q = filterQuery.trim()
        if (q.isEmpty()) pageBookmarks
        else pageBookmarks.filter { it.title.contains(q, ignoreCase = true) || it.gid.toString().contains(q) }
    }
    val activeListEmpty = if (activeTab == 0) quickSearchBookmarks.isEmpty() else pageBookmarks.isEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        HitonseeTopBar(
            title = "书签",
            subtitle = "${quickSearchBookmarks.size} 搜索 · ${pageBookmarks.size} 单页",
            onBack = onBack,
            actions = {
                if (!activeListEmpty) {
                    IconButton(onClick = { showSearch = !showSearch }) {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = "搜索",
                            tint = if (showSearch || filterQuery.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f),
                        )
                    }
                    IconButton(onClick = { showClearConfirm = true }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "清空", tint = OledColors.TextSecondary)
                    }
                }
            },
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HitonseeBorderlessFilterTab(
                label = "搜索书签 (${quickSearchBookmarks.size})",
                selected = activeTab == 0,
                onClick = { activeTab = 0 },
            )
            HitonseeBorderlessFilterTab(
                label = "单页书签 (${pageBookmarks.size})",
                selected = activeTab == 1,
                onClick = { activeTab = 1 },
            )
        }

        if (showSearch && !activeListEmpty) {
            OutlinedTextField(
                value = filterQuery,
                onValueChange = { filterQuery = it },
                placeholder = { Text(if (activeTab == 0) "搜索书签名称或标签..." else "搜索画廊标题或 GID...", fontSize = 12.5.sp) },
                trailingIcon = {
                    if (filterQuery.isNotEmpty()) {
                        IconButton(onClick = { filterQuery = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "清空", tint = OledColors.TextSecondary)
                        }
                    }
                },
                singleLine = true,
                colors = igonsoTextFieldColors(),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }

        if (activeTab == 0) {
            if (filteredQuick.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CleanEmptyBlock(
                        icon = Icons.Rounded.Bookmarks,
                        title = if (quickSearchBookmarks.isEmpty()) "还没有搜索书签" else "无匹配的搜索书签",
                        subtitle = "点首页右上角书签图标即可保存常用筛选视角、标签组合或翻页位置",
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(filteredQuick, key = { it.id }) { bm ->
                        HitonseeSectionCard(
                            contentPadding = 12.dp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onApplyQuickSearch(bm) },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Rounded.Bookmarks,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = bm.name,
                                        color = OledColors.TextPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = bm.summarySubtitle(),
                                        color = OledColors.TextSecondary,
                                        fontSize = 11.5.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(
                                    onClick = { onEditQuickSearch(bm) },
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(Icons.Rounded.Tune, contentDescription = "编辑条件", tint = OledColors.TextSecondary, modifier = Modifier.size(16.dp))
                                }
                                IconButton(
                                    onClick = { controller.pinQuickSearchBookmarkToTop(bm.id) },
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(Icons.Rounded.PushPin, contentDescription = "置顶书签", tint = OledColors.TextSecondary, modifier = Modifier.size(16.dp))
                                }
                                IconButton(
                                    onClick = { controller.removeQuickSearchBookmark(bm.id) },
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除书签", tint = OledColors.TextSecondary, modifier = Modifier.size(17.dp))
                                }
                            }
                        }
                    }
                }
            }
        } else {
            if (filteredPages.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CleanEmptyBlock(
                        icon = Icons.Rounded.Bookmark,
                        title = if (pageBookmarks.isEmpty()) "还没有单页书签" else "无匹配的书签",
                        subtitle = "阅读时长按任意页面即可添加单页书签",
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(filteredPages, key = { "${it.gid}_${it.pageIndex}" }) { bm ->
                        HitonseeSectionCard(
                            contentPadding = 10.dp,
                            modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { onOpenBookmark(bm) },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(52.dp)
                                        .aspectRatio(0.71f)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                ) {
                                    if (bm.coverUrl.isNotBlank()) {
                                        EhAsyncBitmapImage(engine = controller.engine, url = bm.coverUrl, contentDescription = bm.title, modifier = Modifier.fillMaxSize(), allowTapRetry = false)
                                    } else {
                                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                            Icon(Icons.Rounded.Bookmark, contentDescription = null, tint = OledColors.Warning, modifier = Modifier.size(20.dp))
                                        }
                                    }
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(bm.title, color = OledColors.TextPrimary, fontWeight = FontWeight.Medium, fontSize = 13.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text("第 ${bm.pageIndex} / ${bm.totalPages} 页", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                }
                                IconButton(onClick = { controller.removePageBookmark(bm.gid, bm.pageIndex) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除书签", tint = OledColors.TextSecondary, modifier = Modifier.size(17.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showClearConfirm) {
        val isQuickTab = activeTab == 0
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text(if (isQuickTab) "清空全部搜索书签？" else "清空全部单页书签？", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Text(
                    if (isQuickTab) "将清除全部 ${quickSearchBookmarks.size} 条搜索书签，无法撤销。"
                    else "将清除全部 ${pageBookmarks.size} 条单页书签，无法撤销。",
                    color = OledColors.TextSecondary,
                    fontSize = 13.sp,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (isQuickTab) {
                            controller.clearQuickSearchBookmarks()
                            Toast.makeText(context, "已清空搜索书签", Toast.LENGTH_SHORT).show()
                        } else {
                            controller.clearPageBookmarks()
                            Toast.makeText(context, "已清空单页书签", Toast.LENGTH_SHORT).show()
                        }
                        showClearConfirm = false
                    },
                    shape = RoundedCornerShape(8.dp),
                ) { Text("确认清空") }
            },
            dismissButton = { TextButton(onClick = { showClearConfirm = false }) { Text("取消") } },
        )
    }
}

/**
 * Dedicated Reading History Sub-Screen (opened from UserCenter QuickActionTile `历史`).
 */
@Composable
fun HistoryScreen(
    controller: IgonsoController,
    onBack: () -> Unit,
    onOpenDetail: (Long, String, String) -> Unit,
) {
    val history by controller.readHistory.collectAsState()
    val uiPrefs by controller.uiPrefs.collectAsState()
    val downloadTasks by controller.downloadTasks.collectAsState()
    val context = LocalContext.current

    var showSearch by remember { mutableStateOf(false) }
    var filterQuery by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<ReadHistoryEntry?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val downloadedGids = remember(downloadTasks) {
        downloadTasks.filter { it.status == DownloadStatus.COMPLETED }.mapTo(HashSet()) { it.gid }
    }
    val filtered = remember(history, filterQuery) {
        val q = filterQuery.trim()
        if (q.isEmpty()) history
        else history.filter { it.title.contains(q, ignoreCase = true) || it.gid.toString().contains(q) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        HitonseeTopBar(
            title = "浏览历史",
            subtitle = if (history.isNotEmpty()) "${history.size} 条 · 长按单条移除" else null,
            onBack = onBack,
            actions = {
                if (history.isNotEmpty()) {
                    IconButton(onClick = { showSearch = !showSearch }) {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = "搜索",
                            tint = if (showSearch || filterQuery.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f),
                        )
                    }
                    IconButton(onClick = { showClearConfirm = true }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "清空", tint = OledColors.TextSecondary)
                    }
                }
            },
        )

        if (showSearch && history.isNotEmpty()) {
            OutlinedTextField(
                value = filterQuery,
                onValueChange = { filterQuery = it },
                placeholder = { Text("搜索浏览历史标题或 GID...", fontSize = 12.5.sp) },
                trailingIcon = {
                    if (filterQuery.isNotEmpty()) {
                        IconButton(onClick = { filterQuery = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "清空", tint = OledColors.TextSecondary)
                        }
                    }
                },
                singleLine = true,
                colors = igonsoTextFieldColors(),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }

        if (filtered.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CleanEmptyBlock(
                    icon = Icons.Rounded.History,
                    title = if (history.isEmpty()) "还没有浏览历史" else "无匹配的历史记录",
                    subtitle = if (history.isEmpty()) "去「探索」打开一本画册开始阅读吧" else "换个关键词试试",
                )
            }
        } else {
            val cols = rememberGalleryGridColumns(uiPrefs.gridColumnsHistory)
            val historyGridState = rememberLazyGridState()
            val isHistoryScrolling = remember(historyGridState) { { historyGridState.isScrollInProgress } }
            Box(modifier = Modifier.fillMaxSize()) {
                CompositionLocalProvider(LocalGridScrolling provides isHistoryScrolling) {
                    LazyVerticalGrid(
                        state = historyGridState,
                        columns = GridCells.Fixed(cols),
                        contentPadding = PaddingValues(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(filtered, key = { it.gid }, contentType = { "gallery_card" }) { entry ->
                            IgonsoGalleryCard(
                                engine = controller.engine,
                                summary = entry.toSummary(),
                                progressPage = entry.lastPage,
                                isDownloaded = entry.gid in downloadedGids,
                                columns = cols,
                                onClick = { onOpenDetail(entry.gid, entry.token, entry.coverUrl) },
                                onLongClick = { deleteTarget = entry },
                            )
                        }
                    }
                }
                HitonseeLazyGridFastScrollOverlay(
                    gridState = historyGridState,
                    itemCount = filtered.size,
                    columns = cols,
                    bottomPadding = 12.dp,
                )
            }
        }
    }

    deleteTarget?.let { entry ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("移除该条历史？", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = { Text("《${entry.title}》（读至第 ${entry.lastPage} 页）", color = OledColors.TextSecondary, fontSize = 13.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        controller.removeReadHistory(entry.gid)
                        deleteTarget = null
                    },
                    shape = RoundedCornerShape(8.dp),
                ) { Text("移除") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("取消") } },
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("清空全部历史？", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = { Text("将清除全部 ${history.size} 条浏览历史与阅读进度，无法撤销。", color = OledColors.TextSecondary, fontSize = 13.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        controller.clearReadHistory()
                        showClearConfirm = false
                        Toast.makeText(context, "已清空浏览历史", Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(8.dp),
                ) { Text("确认清空") }
            },
            dismissButton = { TextButton(onClick = { showClearConfirm = false }) { Text("取消") } },
        )
    }
}
