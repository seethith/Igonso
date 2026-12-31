package com.igonso.app.ui.components

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.igonso.app.data.QuickSearchBookmark
import com.igonso.app.ui.theme.OledColors
import com.igonso.app.ui.viewmodel.IgonsoController
import com.igonso.eh.model.EhCategory
import com.igonso.eh.model.SearchTab
import com.igonso.eh.model.ToplistPeriod

/**
 * Snapshot of the currently active list/search view offered for saving into the Quick Search Bookmark Bar.
 */
data class QuickSearchCurrentView(
    val defaultName: String,
    val tab: SearchTab = SearchTab.FRONT,
    val toplistPeriod: ToplistPeriod = ToplistPeriod.YESTERDAY,
    val keyword: String = "",
    val categories: Set<EhCategory> = emptySet(),
    val minRating: Int = 0,
    val minPages: Int = 0,
    val maxPages: Int = 0,
    val showExpunged: Boolean = false,
    val onlyChinese: Boolean = false,
    val hideAi: Boolean = false,
    val nextCursor: String? = null,
    val jump: String? = null,
    val range: Int? = null,
) {
    val canSaveCursor: Boolean
        get() = !nextCursor.isNullOrBlank() && tab != SearchTab.POPULAR && tab != SearchTab.TOPLIST
}

/**
 * Unified EhViewer-grade Quick Search Bookmark Bar Sheet shared by Home (`BrowseScreen`)
 * and stacked tag/search result lists (`GalleryListScreen`):
 * - Save current view with custom name + explicit toggle for remembering page cursor (default OFF)
 * - Tap any saved bookmark to jump immediately from ANY page
 * - Manage bookmarks: Edit query/filters in SearchScreen, Rename, Pin to top, Move up/down, Delete
 */
@Composable
fun QuickSearchBookmarksSheet(
    controller: IgonsoController,
    currentView: QuickSearchCurrentView,
    onDismiss: () -> Unit,
    onSelectBookmark: (QuickSearchBookmark) -> Unit,
    onEditBookmark: (QuickSearchBookmark) -> Unit,
) {
    val quickSearchBookmarks by controller.quickSearchBookmarks.collectAsState()
    val context = LocalContext.current
    var draftName by remember(currentView.defaultName) { mutableStateOf(currentView.defaultName) }
    var includeCursor by remember(currentView.canSaveCursor) { mutableStateOf(false) }
    var renamingBookmark by remember { mutableStateOf<QuickSearchBookmark?>(null) }

    HitonseeBottomSheet(
        onDismissRequest = onDismiss,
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
                Column(modifier = Modifier.weight(1f)) {
                    Text("书签栏（快速搜索）", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text(
                        text = "保存当前标签组合与筛选视角，或随时一键切换其他书签",
                        color = OledColors.TextSecondary,
                        fontSize = 11.5.sp,
                    )
                }
                if (quickSearchBookmarks.isNotEmpty()) {
                    Text("${quickSearchBookmarks.size} 条", color = OledColors.TextMuted, fontSize = 12.sp)
                }
            }

            // Save Current View Card
            HitonseeSectionCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                OutlinedTextField(
                    value = draftName,
                    onValueChange = { draftName = it.take(64) },
                    label = { Text("书签名称", fontSize = 11.5.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = igonsoTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (currentView.canSaveCursor) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text("同时记住当前翻页位置", color = OledColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text("关闭则每次从最新第一页开始刷", color = OledColors.TextSecondary, fontSize = 11.sp)
                        }
                        Switch(checked = includeCursor, onCheckedChange = { includeCursor = it })
                    }
                }
                Button(
                    onClick = {
                        val bm = QuickSearchBookmark(
                            name = draftName.trim().ifBlank { currentView.defaultName },
                            tabName = currentView.tab.name,
                            toplistPeriodName = currentView.toplistPeriod.name,
                            keyword = currentView.keyword,
                            categoryNames = currentView.categories.map { it.name },
                            minRating = currentView.minRating,
                            minPages = currentView.minPages,
                            maxPages = currentView.maxPages,
                            showExpunged = currentView.showExpunged,
                            onlyChinese = currentView.onlyChinese,
                            hideAi = currentView.hideAi,
                            nextCursor = if (includeCursor && currentView.canSaveCursor) currentView.nextCursor else null,
                            jump = currentView.jump,
                            range = currentView.range,
                        )
                        controller.saveQuickSearchBookmark(bm)
                        Toast.makeText(context, "已保存到书签栏：${bm.name}", Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().height(42.dp),
                ) {
                    Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("保存当前视角为书签", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                }
            }

            if (quickSearchBookmarks.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 22.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "暂无已存书签，点上方按钮即可收藏当前视角",
                        color = OledColors.TextMuted,
                        fontSize = 12.5.sp,
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("已保存的书签（点击直达）", color = OledColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    quickSearchBookmarks.forEachIndexed { idx, bm ->
                        var menuExpanded by remember(bm.id) { mutableStateOf(false) }
                        HitonseeSectionCard(
                            contentPadding = 11.dp,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onDismiss()
                                    onSelectBookmark(bm)
                                },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.Bookmarks,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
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
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        onDismiss()
                                        onEditBookmark(bm)
                                    },
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Tune,
                                        contentDescription = "编辑条件",
                                        tint = OledColors.TextSecondary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                                Box {
                                    IconButton(
                                        onClick = { menuExpanded = true },
                                        modifier = Modifier.size(32.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.MoreVert,
                                            contentDescription = "更多操作",
                                            tint = OledColors.TextSecondary,
                                            modifier = Modifier.size(17.dp),
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = menuExpanded,
                                        onDismissRequest = { menuExpanded = false },
                                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("编辑标签与筛选条件", fontSize = 13.sp) },
                                            leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                            onClick = {
                                                menuExpanded = false
                                                onDismiss()
                                                onEditBookmark(bm)
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("重命名", fontSize = 13.sp) },
                                            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                            onClick = {
                                                menuExpanded = false
                                                renamingBookmark = bm
                                            },
                                        )
                                        if (idx > 0) {
                                            DropdownMenuItem(
                                                text = { Text("置顶", fontSize = 13.sp) },
                                                leadingIcon = { Icon(Icons.Rounded.PushPin, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                                onClick = {
                                                    menuExpanded = false
                                                    controller.pinQuickSearchBookmarkToTop(bm.id)
                                                },
                                            )
                                            DropdownMenuItem(
                                                text = { Text("上移", fontSize = 13.sp) },
                                                leadingIcon = { Icon(Icons.Rounded.ArrowUpward, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                                onClick = {
                                                    menuExpanded = false
                                                    controller.moveQuickSearchBookmark(bm.id, -1)
                                                },
                                            )
                                        }
                                        if (idx < quickSearchBookmarks.lastIndex) {
                                            DropdownMenuItem(
                                                text = { Text("下移", fontSize = 13.sp) },
                                                leadingIcon = { Icon(Icons.Rounded.ArrowDownward, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                                onClick = {
                                                    menuExpanded = false
                                                    controller.moveQuickSearchBookmark(bm.id, 1)
                                                },
                                            )
                                        }
                                        HitonseeDivider()
                                        DropdownMenuItem(
                                            text = { Text("删除", color = OledColors.Danger, fontSize = 13.sp) },
                                            leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = OledColors.Danger, modifier = Modifier.size(16.dp)) },
                                            onClick = {
                                                menuExpanded = false
                                                controller.removeQuickSearchBookmark(bm.id)
                                            },
                                        )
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

    renamingBookmark?.let { target ->
        var editText by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renamingBookmark = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("重命名书签", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                OutlinedTextField(
                    value = editText,
                    onValueChange = { editText = it.take(64) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = igonsoTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        controller.renameQuickSearchBookmark(target.id, editText)
                        renamingBookmark = null
                    },
                    shape = RoundedCornerShape(8.dp),
                ) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { renamingBookmark = null }) { Text("取消") } },
        )
    }
}
