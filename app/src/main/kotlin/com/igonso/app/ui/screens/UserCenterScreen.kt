package com.igonso.app.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Leaderboard
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.igonso.app.BuildConfig
import com.igonso.app.ui.components.HitonseeBottomSheet
import com.igonso.app.ui.components.HitonseeDivider
import com.igonso.app.ui.components.HitonseeSectionCard
import com.igonso.app.ui.theme.OledColors
import com.igonso.app.ui.viewmodel.IgonsoController
import com.igonso.eh.model.EhSite

/**
 * 1:1 Hitonsee Tab 3 (`我的`) — UserScreen twin:
 * - Pure-black feathered 54dp top bar: Left `"我的"` (19sp Bold), Right naked Gear icon -> SettingsScreen
 * - Account card (LoginHeader or UID + EX badge + Image Limits progress bar)
 * - 3-Column `QuickActionTile` row: `书签` / `历史` / `离线` with count badges
 * - Compact `MenuGroup` (`surfaceContainerLow`, 52dp-indented 0.5dp dividers):
 *   - 站点切换（表站 / 里站） (placed here per user decision!)
 *   - 中文标签词库 (count + 1-tap sync)
 *   - 内容过滤与标签屏蔽
 *   - 网络加速与分流
 *   - 缓存与存储管理 (opens flat Storage BottomSheet)
 *   - 12 项开发测试台 (if unlocked)
 * - Isolated red `退出登录` row (when logged in)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserCenterScreen(
    controller: IgonsoController,
    scrollToTopNonce: Int = 0,
    onOpenLogin: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenCommunityToplist: () -> Unit = {},
    onOpenContentFilter: () -> Unit,
    bottomPaddingDp: Int = 78,
) {
    val lab by controller.lab.collectAsState()
    val history by controller.readHistory.collectAsState()
    val pageBookmarks by controller.pageBookmarks.collectAsState()
    val downloadTasks by controller.downloadTasks.collectAsState()
    val tagDbCount by controller.tagDbCount.collectAsState()
    val tagDbSyncing by controller.tagDbSyncing.collectAsState()
    val tagDbMessage by controller.tagDbMessage.collectAsState()
    val storageUsage by controller.storageUsage.collectAsState()

    val context = LocalContext.current
    val scrollState = rememberScrollState()
    var showStorageSheet by remember { mutableStateOf(false) }
    var showLogoutConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(scrollToTopNonce) {
        if (scrollToTopNonce > 0) {
            scrollState.animateScrollTo(0)
        }
    }

    LaunchedEffect(Unit) {
        controller.refreshTagDbCount()
        controller.refreshStorageUsage()
    }

    LaunchedEffect(lab.authCookie.isLoggedIn) {
        if (lab.authCookie.isLoggedIn && lab.imageLimits == null && !lab.isFetchingLimits) {
            controller.fetchLiveImageLimits()
        }
    }

    val bgColor = MaterialTheme.colorScheme.background
    val topFeather = remember(bgColor) {
        Brush.verticalGradient(
            0.0f to bgColor,
            0.84f to bgColor.copy(alpha = 0.94f),
            1.0f to Color.Transparent,
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor),
    ) {
        // Pure-black feathered 54dp top bar: Left "我的" + Right naked Gear icon
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .background(topFeather)
                .padding(start = 16.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "我的",
                color = OledColors.TextPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp,
            )
            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = "设置",
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.84f),
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = bottomPaddingDp.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Account Card (Hitonsee flat surfaceContainerLow, 14dp radius, zero border)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onOpenLogin() },
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(
                                    if (lab.authCookie.isLoggedIn) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Person,
                                contentDescription = null,
                                tint = if (lab.authCookie.isLoggedIn) MaterialTheme.colorScheme.primary else OledColors.TextSecondary,
                                modifier = Modifier.size(23.dp),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = if (lab.authCookie.isLoggedIn) "UID ${lab.authCookie.memberId}" else "登录 E-Hentai 账号",
                                    color = OledColors.TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.5.sp,
                                )
                                if (lab.authCookie.hasExAccess) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(OledColors.Success.copy(alpha = 0.18f))
                                            .padding(horizontal = 5.dp, vertical = 1.dp),
                                    ) {
                                        Text("EX", color = OledColors.Success, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            Text(
                                text = when {
                                    lab.authCookie.hasExAccess -> "表站 + ExHentai 里站已解锁"
                                    lab.authCookie.isLoggedIn -> "表站账号已登录 · 点击管理凭据"
                                    else -> "同步 10 大云端收藏夹、配额查询与里站访问"
                                },
                                color = OledColors.TextSecondary,
                                fontSize = 12.sp,
                            )
                        }
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = OledColors.TextMuted)
                    }

                    // Live Image Limits Gauge (only when logged in)
                    if (lab.authCookie.isLoggedIn) {
                        lab.imageLimits?.let { limits ->
                            val ratio = if (limits.maximum > 0) (limits.current.toFloat() / limits.maximum).coerceIn(0f, 1f) else 0f
                            val barColor = if (limits.isLowQuota) OledColors.Danger else MaterialTheme.colorScheme.primary
                            HitonseeDivider()
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("看图配额 (Image Limits)", color = OledColors.TextSecondary, fontSize = 12.sp)
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            "${limits.current} / ${limits.maximum}",
                                            color = barColor,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        IconButton(
                                            onClick = { controller.fetchLiveImageLimits() },
                                            enabled = !lab.isFetchingLimits,
                                            modifier = Modifier.size(28.dp),
                                        ) {
                                            if (lab.isFetchingLimits) {
                                                CircularProgressIndicator(Modifier.size(13.dp), strokeWidth = 1.8.dp)
                                            } else {
                                                Icon(Icons.Rounded.Refresh, contentDescription = "刷新配额", tint = OledColors.TextSecondary, modifier = Modifier.size(15.dp))
                                            }
                                        }
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(ratio.coerceAtLeast(0.02f))
                                            .fillMaxHeight()
                                            .clip(CircleShape)
                                            .background(barColor),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2. 1:1 Hitonsee 3-Column QuickActionTile Row: 书签 / 历史 / 离线
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                QuickActionTile(
                    icon = Icons.Rounded.Bookmark,
                    label = "书签",
                    count = pageBookmarks.size,
                    onClick = onOpenBookmarks,
                    modifier = Modifier.weight(1f),
                )
                QuickActionTile(
                    icon = Icons.Rounded.History,
                    label = "历史",
                    count = history.size,
                    onClick = onOpenHistory,
                    modifier = Modifier.weight(1f),
                )
                QuickActionTile(
                    icon = Icons.Rounded.DownloadDone,
                    label = "离线",
                    count = downloadTasks.size,
                    onClick = onOpenDownloads,
                    modifier = Modifier.weight(1f),
                )
            }

            // 3. 1:1 Hitonsee MenuGroup (flat surfaceContainerLow, 52dp-indented 0.5dp dividers)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    val isEx = lab.config.site == EhSite.EX_HENTAI
                    UserMenuRow(
                        icon = Icons.Rounded.Language,
                        title = "站点切换",
                        trailingText = if (isEx) "ExHentai 里站" else "E-Hentai 表站",
                        trailingHighlight = isEx,
                        onClick = {
                            if (!isEx && !lab.authCookie.hasExAccess) {
                                Toast.makeText(context, "尚未获取 ExHentai 里站权限，请先登录验证账号", Toast.LENGTH_SHORT).show()
                                onOpenLogin()
                            } else {
                                val next = if (isEx) EhSite.E_HENTAI else EhSite.EX_HENTAI
                                controller.updateSite(next)
                                Toast.makeText(context, "已切换至 ${next.displayName}", Toast.LENGTH_SHORT).show()
                            }
                        },
                    )
                    HitonseeDivider(startIndent = 52.dp)
                    UserMenuRow(
                        icon = Icons.Rounded.Leaderboard,
                        title = "社区排行榜",
                        trailingText = "上传 · 标签 · H@H",
                        onClick = onOpenCommunityToplist,
                    )
                    HitonseeDivider(startIndent = 52.dp)
                    UserMenuRow(
                        icon = Icons.Rounded.Translate,
                        title = "中文标签词库",
                        trailingText = when {
                            tagDbSyncing -> "同步中..."
                            tagDbMessage.isNotBlank() && tagDbMessage.startsWith("同步失败") -> "重试"
                            else -> "$tagDbCount 条"
                        },
                        onClick = {
                            if (!tagDbSyncing) {
                                Toast.makeText(context, "正在同步官方 60,000+ 中文词库...", Toast.LENGTH_SHORT).show()
                                controller.syncTagDatabaseOnline()
                            }
                        },
                    )
                    HitonseeDivider(startIndent = 52.dp)
                    UserMenuRow(
                        icon = Icons.Rounded.FilterAlt,
                        title = "内容过滤与屏蔽",
                        onClick = onOpenContentFilter,
                    )
                    HitonseeDivider(startIndent = 52.dp)
                    UserMenuRow(
                        icon = Icons.Rounded.CleaningServices,
                        title = "缓存与存储管理",
                        trailingText = storageUsage?.let { "%.1f MB".format(it.totalBytes / (1024f * 1024f)) } ?: "",
                        onClick = {
                            controller.refreshStorageUsage()
                            showStorageSheet = true
                        },
                    )
                }
            }

            // 4. Isolated Bottom Red Logout Group (1:1 Hitonsee UserScreen!)
            if (lab.authCookie.isLoggedIn) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showLogoutConfirm = true },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.Logout,
                            contentDescription = null,
                            tint = OledColors.Danger,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("退出登录", color = OledColors.Danger, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }

    // Storage Management BottomSheet
    if (showStorageSheet) {
        val usage = storageUsage
        HitonseeBottomSheet(
            onDismissRequest = { showStorageSheet = false },
            scrollable = false,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("缓存与存储管理", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(
                        text = usage?.let { "合计 %.1f MB".format(it.totalBytes / (1024f * 1024f)) } ?: "统计中...",
                        color = OledColors.TextSecondary,
                        fontSize = 12.5.sp,
                    )
                }

                HitonseeSectionCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    StorageCleanRow(
                        label = "封面与雪碧图缓存",
                        sizeText = usage?.let { "%.1f MB".format(it.coverCacheBytes / (1024f * 1024f)) } ?: "-",
                    ) {
                        controller.clearCoverCacheOnly {
                            Toast.makeText(context, "已清理封面与雪碧图缓存", Toast.LENGTH_SHORT).show()
                        }
                    }
                    HitonseeDivider()
                    StorageCleanRow(
                        label = "在线阅读页磁盘缓存",
                        sizeText = usage?.let { "%.1f MB".format(it.readerCacheBytes / (1024f * 1024f)) } ?: "-",
                    ) {
                        controller.clearReaderPageCacheOnly {
                            Toast.makeText(context, "已清理在线阅读页缓存", Toast.LENGTH_SHORT).show()
                        }
                    }
                    HitonseeDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("离线书架（受保护）", color = OledColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text("清理缓存不会删除已下载的离线画廊", color = OledColors.TextSecondary, fontSize = 11.sp)
                        }
                        Text(
                            text = usage?.let { "%.1f MB".format(it.offlineDownloadsBytes / (1024f * 1024f)) } ?: "-",
                            color = OledColors.Success,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                Button(
                    onClick = {
                        showStorageSheet = false
                        controller.clearAllCaches {
                            Toast.makeText(context, "已清理全部图片缓存与节点黑名单", Toast.LENGTH_SHORT).show()
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                ) {
                    Text("一键清理全部缓存与节点黑名单", fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    if (showLogoutConfirm) {
        AlertDialog(
            onDismissRequest = { showLogoutConfirm = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("确认退出登录？", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = { Text("将清除本地加密保存的 E-Hentai Cookie 凭据，本地离线书架和历史记录不受影响。", color = OledColors.TextSecondary, fontSize = 13.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        showLogoutConfirm = false
                        controller.logoutAccount()
                        Toast.makeText(context, "已退出账号", Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(8.dp),
                ) { Text("退出") }
            },
            dismissButton = { TextButton(onClick = { showLogoutConfirm = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun QuickActionTile(
    icon: ImageVector,
    label: String,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
            .height(82.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(label, color = OledColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                if (count > 0) {
                    Text("$count", color = OledColors.TextSecondary, fontSize = 11.5.sp)
                }
            }
        }
    }
}

@Composable
internal fun UserMenuRow(
    icon: ImageVector,
    title: String,
    trailingText: String = "",
    trailingHighlight: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f),
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(16.dp))
        Text(
            text = title,
            color = OledColors.TextPrimary,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailingText.isNotBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = trailingText,
                color = if (trailingHighlight) MaterialTheme.colorScheme.primary else OledColors.TextSecondary,
                fontSize = 12.sp,
                fontWeight = if (trailingHighlight) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 165.dp).padding(end = 4.dp),
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = OledColors.TextMuted,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun StorageCleanRow(
    label: String,
    sizeText: String,
    onClean: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = OledColors.TextPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(sizeText, color = OledColors.TextSecondary, fontSize = 12.5.sp, modifier = Modifier.padding(end = 8.dp))
        TextButton(onClick = onClean) {
            Text("清理", color = MaterialTheme.colorScheme.primary, fontSize = 12.5.sp)
        }
    }
}
