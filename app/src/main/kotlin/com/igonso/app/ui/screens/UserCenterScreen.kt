package com.igonso.app.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.igonso.app.BuildConfig
import com.igonso.app.LocalCanUseDeviceAuth
import com.igonso.app.LocalSuppressAutoLock
import com.igonso.app.ui.components.ObsidianGlassCard
import com.igonso.app.ui.components.igonsoTextFieldColors
import com.igonso.app.ui.theme.IgonsoPalette
import com.igonso.app.ui.theme.OledColors
import com.igonso.app.ui.viewmodel.IgonsoController
import com.igonso.app.ui.viewmodel.ReaderMode
import com.igonso.eh.model.EhSite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Igonso User & Settings Center (Tab 3):
 * - Account & live Image Limits, EhTagTranslation 60,000+ online sync
 * - Device-security-validated Privacy App Lock + auto-lock suppression on file pickers
 * - Confirmed async JSON Backup Import & Cache Clear
 * - Release-gated Dev Console (always visible in debug; 5-tap version unlock in release)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UserCenterScreen(
    controller: IgonsoController,
    scrollToTopNonce: Int = 0,
    devConsoleUnlocked: Boolean = BuildConfig.DEBUG,
    onUnlockDevConsole: () -> Unit = {},
    onOpenLogin: () -> Unit,
    onOpenLab: () -> Unit,
    onOpenDevConsole: () -> Unit,
    bottomPaddingDp: Int = 88,
) {
    val lab by controller.lab.collectAsState()
    val uiPrefs by controller.uiPrefs.collectAsState()
    val tagDbCount by controller.tagDbCount.collectAsState()
    val tagDbSyncing by controller.tagDbSyncing.collectAsState()
    val tagDbMessage by controller.tagDbMessage.collectAsState()
    val storageUsage by controller.storageUsage.collectAsState()

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val scrollState = rememberScrollState()
    val suppressAutoLock = LocalSuppressAutoLock.current
    val canUseDeviceAuth = LocalCanUseDeviceAuth.current

    var newBlockedTag by remember { mutableStateOf("") }
    var newCommentKeyword by remember { mutableStateOf("") }
    var includeCookiesInBackup by rememberSaveable { mutableStateOf(false) }
    var backupStatusBanner by remember { mutableStateOf("") }
    var cacheClearedBanner by remember { mutableStateOf("") }
    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }
    var showClearCacheConfirm by remember { mutableStateOf(false) }
    var versionTapCount by remember { mutableIntStateOf(0) }

    LaunchedEffect(scrollToTopNonce) {
        if (scrollToTopNonce > 0) {
            scrollState.animateScrollTo(0)
        }
    }

    val exportDateFmt = remember { SimpleDateFormat("yyyyMMdd_HHmm", Locale.US) }
    val displayDateFmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val res = runCatching {
                val json = withContext(Dispatchers.IO) {
                    controller.exportBackupJson(includeCookies = includeCookiesInBackup)
                }
                withContext(Dispatchers.IO) {
                    val out = context.contentResolver.openOutputStream(uri)
                        ?: throw IllegalStateException("无法打开导出文件")
                    out.bufferedWriter().use { it.write(json) }
                }
            }
            res.onSuccess {
                backupStatusBanner = if (includeCookiesInBackup) "已导出完整备份（含登录 Cookie）" else "已导出安全脱敏备份（不含 Cookie）"
                Toast.makeText(context, backupStatusBanner, Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                backupStatusBanner = "导出失败：${err.message}"
                Toast.makeText(context, backupStatusBanner, Toast.LENGTH_LONG).show()
            }
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            pendingImportUri = uri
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OledColors.Background)
            .imePadding()
            .verticalScroll(scrollState)
            .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = bottomPaddingDp.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Text("我的", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 22.sp)
            Text("Igonso v${BuildConfig.VERSION_NAME}", color = OledColors.TextSecondary, fontSize = 11.sp)
        }

        // 1. Account Hero Card
        ObsidianGlassCard(
            accent = if (lab.authCookie.isLoggedIn) OledColors.Success else MaterialTheme.colorScheme.primary,
            modifier = Modifier.clickable { onOpenLogin() },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(
                            if (lab.authCookie.isLoggedIn) OledColors.Success.copy(alpha = 0.16f)
                            else MaterialTheme.colorScheme.primaryContainer
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (lab.authCookie.isLoggedIn) Icons.Rounded.CheckCircle else Icons.Rounded.Person,
                        contentDescription = null,
                        tint = if (lab.authCookie.isLoggedIn) OledColors.Success else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            lab.authCookie.hasExAccess -> "E-Hentai + 里站已解锁"
                            lab.authCookie.isLoggedIn -> "表站账号已登录"
                            else -> "点击登录 E-Hentai 账号"
                        },
                        color = OledColors.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                    )
                    Text(
                        text = if (lab.authCookie.isLoggedIn) {
                            "ID: ${lab.authCookie.memberId} · 官方源站直出兜底已开启"
                        } else {
                            "支持无代理账密直连 / Cookie / 官方网页登录"
                        },
                        color = OledColors.TextSecondary,
                        fontSize = 11.sp,
                    )
                }
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = OledColors.TextSecondary)
            }

            if (lab.authCookie.isLoggedIn) {
                lab.imageLimits?.let { limits ->
                    val ratio = if (limits.maximum > 0) (limits.current.toFloat() / limits.maximum).coerceIn(0f, 1f) else 0f
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("看图配额 (Image Limits)", color = OledColors.TextSecondary, fontSize = 11.sp)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "${limits.current} / ${limits.maximum}",
                                    color = if (limits.isLowQuota) OledColors.Danger else MaterialTheme.colorScheme.primary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Spacer(Modifier.width(4.dp))
                                IconButton(
                                    onClick = { controller.fetchLiveImageLimits() },
                                    enabled = !lab.isFetchingLimits,
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    if (lab.isFetchingLimits) {
                                        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                                    } else {
                                        Icon(Icons.Rounded.Refresh, contentDescription = "刷新", tint = OledColors.TextSecondary, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                        LinearProgressIndicator(
                            progress = { ratio },
                            modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                            color = if (limits.isLowQuota) OledColors.Danger else MaterialTheme.colorScheme.primary,
                            trackColor = OledColors.SurfaceElevated,
                        )
                    }
                }
            }
        }

        // 2. EhTagTranslation Chinese Tag Database Card
        ObsidianGlassCard(
            accent = if (tagDbCount > 5_000) OledColors.Success else null,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("EhTagTranslation 中文词库", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    text = "已载入 $tagDbCount 条",
                    color = if (tagDbCount > 5_000) OledColors.Success else OledColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            val updatedMs = remember(tagDbCount, tagDbMessage) { controller.engine.settings.loadTagDbUpdatedAtMs() }
            val updatedHint = if (updatedMs > 0L) {
                "上次同步：${displayDateFmt.format(Date(updatedMs))} · 支持全站标签中文翻译、搜索联想与长按百科释义"
            } else {
                "当前使用内置常用词库；一键同步官方 60,000+ 完整中文标签与百科释义"
            }
            Text(updatedHint, color = OledColors.TextSecondary, fontSize = 11.sp, lineHeight = 16.sp)
            if (tagDbMessage.isNotBlank()) {
                Text(
                    text = tagDbMessage,
                    color = if (tagDbMessage.startsWith("同步失败")) OledColors.Danger else MaterialTheme.colorScheme.primary,
                    fontSize = 11.sp,
                )
            }
            Button(
                onClick = { controller.syncTagDatabaseOnline() },
                enabled = !tagDbSyncing,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (tagDbSyncing) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    Spacer(Modifier.width(8.dp))
                    Text("正在拉取官方中文词库...", fontSize = 12.sp)
                } else {
                    Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (tagDbCount > 5_000) "更新 60,000+ 官方完整中文词库" else "一键同步 60,000+ 官方完整中文词库",
                        fontSize = 12.sp,
                    )
                }
            }
        }

        // 3. Site & Content Preferences
        ObsidianGlassCard {
            Text("站点与内容过滤", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EhSite.entries.forEach { site ->
                    val active = lab.config.site == site
                    val lockedEx = site == EhSite.EX_HENTAI && !lab.authCookie.hasExAccess
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = if (active) MaterialTheme.colorScheme.primaryContainer else OledColors.SurfaceElevated,
                        border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else OledColors.Hairline),
                        modifier = Modifier.weight(1f).clickable {
                            if (lockedEx) {
                                Toast.makeText(context, "尚未获取 ExHentai 里站权限，请先登录并验证账号", Toast.LENGTH_SHORT).show()
                            } else {
                                controller.updateSite(site)
                            }
                        },
                    ) {
                        Text(
                            text = if (lockedEx) "${site.displayName} (需里站)" else site.displayName,
                            color = if (active) MaterialTheme.colorScheme.primary else OledColors.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    }
                }
            }

            SettingToggleRow("默认仅看中文汉化", "列表与搜索自动过滤 language:chinese$", uiPrefs.onlyChinese) {
                controller.updateUiPrefs(uiPrefs.copy(onlyChinese = it))
                controller.refreshBrowse(clearExisting = true)
            }
            SettingToggleRow("默认全站屏蔽 AI 图", "自动排除 -other:\"ai generated$\"", uiPrefs.hideAi) {
                controller.updateUiPrefs(uiPrefs.copy(hideAi = it))
                controller.refreshBrowse(clearExisting = true)
            }

            Text("全局屏蔽标签（服务端自动排除）", color = OledColors.TextSecondary, fontSize = 11.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = newBlockedTag,
                    onValueChange = { newBlockedTag = it },
                    placeholder = { Text("例如 male:yaoi$ 或 female:guro$", fontSize = 11.sp) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        if (newBlockedTag.isNotBlank()) {
                            controller.addBlockedTag(newBlockedTag)
                            newBlockedTag = ""
                            controller.refreshBrowse(clearExisting = true)
                            keyboard?.hide()
                        }
                    }),
                    colors = igonsoTextFieldColors(),
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = {
                        if (newBlockedTag.isNotBlank()) {
                            controller.addBlockedTag(newBlockedTag)
                            newBlockedTag = ""
                            controller.refreshBrowse(clearExisting = true)
                        }
                    },
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "添加屏蔽词", tint = MaterialTheme.colorScheme.primary)
                }
            }
            if (uiPrefs.blockedTags.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    uiPrefs.blockedTags.forEach { tag ->
                        Surface(
                            shape = RoundedCornerShape(7.dp),
                            color = OledColors.Danger.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, OledColors.Danger.copy(alpha = 0.4f)),
                            modifier = Modifier.clickable {
                                controller.removeBlockedTag(tag)
                                controller.refreshBrowse(clearExisting = true)
                            },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(tag, color = OledColors.Danger, fontSize = 11.sp)
                                Spacer(Modifier.width(4.dp))
                                Icon(Icons.Rounded.Close, contentDescription = null, tint = OledColors.Danger, modifier = Modifier.size(12.dp))
                            }
                        }
                    }
                }
            }

            Text("评论区本地屏蔽词（自动隐藏广告/引战，不隐藏上传者说明）", color = OledColors.TextSecondary, fontSize = 11.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = newCommentKeyword,
                    onValueChange = { newCommentKeyword = it },
                    placeholder = { Text("添加评论屏蔽关键词（如 加群 / 剧透）", fontSize = 11.sp) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        if (newCommentKeyword.isNotBlank()) {
                            controller.addCommentFilterKeyword(newCommentKeyword)
                            newCommentKeyword = ""
                            keyboard?.hide()
                        }
                    }),
                    colors = igonsoTextFieldColors(),
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = {
                        if (newCommentKeyword.isNotBlank()) {
                            controller.addCommentFilterKeyword(newCommentKeyword)
                            newCommentKeyword = ""
                        }
                    },
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "添加评论屏蔽词", tint = MaterialTheme.colorScheme.primary)
                }
            }
            if (uiPrefs.commentFilterKeywords.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    uiPrefs.commentFilterKeywords.forEach { kw ->
                        Surface(
                            shape = RoundedCornerShape(7.dp),
                            color = OledColors.SurfaceElevated,
                            border = BorderStroke(1.dp, OledColors.Hairline),
                            modifier = Modifier.clickable { controller.removeCommentFilterKeyword(kw) },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(kw, color = OledColors.TextPrimary, fontSize = 11.sp)
                                Spacer(Modifier.width(4.dp))
                                Icon(Icons.Rounded.Close, contentDescription = null, tint = OledColors.TextSecondary, modifier = Modifier.size(12.dp))
                            }
                        }
                    }
                }
            }
        }

        // 4. Appearance & Reader
        ObsidianGlassCard {
            Text("外观与阅读体验", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text("纯黑 OLED 强调色板", color = OledColors.TextSecondary, fontSize = 11.sp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                IgonsoPalette.entries.forEach { pal ->
                    val active = lab.palette == pal
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = if (active) pal.accent.copy(alpha = 0.22f) else OledColors.SurfaceElevated,
                        border = BorderStroke(1.dp, if (active) pal.accent else OledColors.Hairline),
                        modifier = Modifier.weight(1f).clickable { controller.updatePalette(pal) },
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 2.dp),
                        ) {
                            Box(Modifier.size(14.dp).clip(CircleShape).background(pal.accent))
                            Spacer(Modifier.height(4.dp))
                            Text(
                                pal.displayName,
                                color = OledColors.TextPrimary,
                                fontSize = 9.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("网格列数", color = OledColors.TextPrimary, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(2, 3).forEach { col ->
                        val active = uiPrefs.gridColumns == col
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (active) MaterialTheme.colorScheme.primaryContainer else OledColors.SurfaceElevated,
                            border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else OledColors.Hairline),
                            modifier = Modifier.clickable { controller.updateUiPrefs(uiPrefs.copy(gridColumns = col)) },
                        ) {
                            Text(
                                "${col} 列",
                                color = if (active) MaterialTheme.colorScheme.primary else OledColors.TextSecondary,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("默认阅读方向", color = OledColors.TextPrimary, fontSize = 13.sp)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ReaderMode.entries.forEach { m ->
                        val active = uiPrefs.readerModeName == m.name
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (active) MaterialTheme.colorScheme.primaryContainer else OledColors.SurfaceElevated,
                            border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else OledColors.Hairline),
                            modifier = Modifier.clickable { controller.setReaderMode(m) },
                        ) {
                            Text(
                                m.label,
                                color = if (active) MaterialTheme.colorScheme.primary else OledColors.TextSecondary,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }

            SettingToggleRow("自动裁掉扫描白边", "黑白扫描本自动裁去厚重白边，屏幕画面更大", uiPrefs.autoCropMargins) {
                controller.updateUiPrefs(uiPrefs.copy(autoCropMargins = it))
            }
            SettingToggleRow("点按边缘翻页", "阅读页漫/日漫/双页时点击左右边缘翻页", uiPrefs.tapToTurn) {
                controller.updateUiPrefs(uiPrefs.copy(tapToTurn = it))
            }
            SettingToggleRow("音量键翻页", "阅读时按音量上下键翻页或滚屏", uiPrefs.volumeKeyPaging) {
                controller.updateUiPrefs(uiPrefs.copy(volumeKeyPaging = it))
            }
            SettingToggleRow("阅读时屏幕常亮", "看漫画时不自动息屏", uiPrefs.keepScreenOn) {
                controller.updateUiPrefs(uiPrefs.copy(keepScreenOn = it))
            }
            SettingToggleRow("四角迷你阅读浮标", "左下角页码/速度，右下角时间电量", uiPrefs.showCornerHud) {
                controller.updateUiPrefs(uiPrefs.copy(showCornerHud = it))
            }
            SettingToggleRow("阅读器节点/延迟遥测", "开启后顶栏展示 H@H 节点耗时与 nl 换线明细", uiPrefs.showReaderTelemetry) {
                controller.updateUiPrefs(uiPrefs.copy(showReaderTelemetry = it))
            }
        }

        // 5. Privacy App Lock & JSON Backup / Restore
        ObsidianGlassCard {
            Text("隐私与配置备份", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            SettingToggleRow(
                title = "隐私应用锁（生物识别 / 系统锁屏 + 防截屏）",
                subtitle = "切回前台自动锁定，并在系统多任务预览中隐藏画面",
                checked = uiPrefs.appLockEnabled,
            ) { enabled ->
                if (enabled && !canUseDeviceAuth()) {
                    Toast.makeText(context, "请先在系统设置中开启锁屏密码或指纹，再启用应用锁", Toast.LENGTH_LONG).show()
                } else {
                    controller.updateUiPrefs(uiPrefs.copy(appLockEnabled = enabled))
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { includeCookiesInBackup = !includeCookiesInBackup },
            ) {
                Checkbox(checked = includeCookiesInBackup, onCheckedChange = { includeCookiesInBackup = it })
                Column {
                    Text("导出备份时包含登录 Cookie", color = OledColors.TextPrimary, fontSize = 12.sp)
                    Text("默认关闭以保护账号凭据；仅在本人换机迁移时勾选", color = OledColors.TextSecondary, fontSize = 10.sp)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        suppressAutoLock()
                        val stamp = exportDateFmt.format(Date())
                        exportBackupLauncher.launch("igonso_backup_$stamp.json")
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Backup, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("导出备份", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = {
                        suppressAutoLock()
                        importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("导入恢复", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            if (backupStatusBanner.isNotBlank()) {
                Text(
                    text = backupStatusBanner,
                    color = if (backupStatusBanner.contains("失败")) OledColors.Danger else OledColors.Success,
                    fontSize = 11.sp,
                )
            }
        }

        // 6. Storage Breakdown & Selective Cache Cleaner
        ObsidianGlassCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("存储空间明细与分项清理", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    text = storageUsage?.let { "合计 %.1f MB".format(it.totalBytes / (1024f * 1024f)) } ?: "统计中...",
                    color = OledColors.TextSecondary,
                    fontSize = 11.sp,
                )
            }
            val usage = storageUsage
            StorageItemRow(
                label = "封面与雪碧图缓存",
                sizeText = usage?.let { "%.1f MB".format(it.coverCacheBytes / (1024f * 1024f)) } ?: "-",
                actionLabel = "清理",
            ) {
                controller.clearCoverCacheOnly {
                    Toast.makeText(context, "已清理封面与雪碧图缓存", Toast.LENGTH_SHORT).show()
                }
            }
            StorageItemRow(
                label = "在线阅读页磁盘缓存",
                sizeText = usage?.let { "%.1f MB".format(it.readerCacheBytes / (1024f * 1024f)) } ?: "-",
                actionLabel = "清理",
            ) {
                controller.clearReaderPageCacheOnly {
                    Toast.makeText(context, "已清理在线阅读页缓存", Toast.LENGTH_SHORT).show()
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("离线书架（全本下载 + 本地 CBZ）", color = OledColors.TextPrimary, fontSize = 12.sp)
                    Text("独立存储保护，清理缓存不会误删离线漫画", color = OledColors.TextSecondary, fontSize = 10.sp)
                }
                Text(
                    text = usage?.let { "%.1f MB".format(it.offlineDownloadsBytes / (1024f * 1024f)) } ?: "-",
                    color = OledColors.Success,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        // 7. Network & Geek Tools
        ObsidianGlassCard {
            Text("网络引擎与极客工具", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            NavigationActionRow(
                icon = Icons.Rounded.Speed,
                title = "网络加速与分流实验室",
                subtitle = "${lab.config.routingMode.displayName} · 无SNI=${if (lab.config.sniBypassEnabled) "开" else "关"}",
                onClick = onOpenLab,
            )
            if (devConsoleUnlocked) {
                NavigationActionRow(
                    icon = Icons.Rounded.BugReport,
                    title = "12 项深度开发测试台",
                    subtitle = "一键 12 项体检 · H@H 节点监控 · 导出精简诊断报告",
                    onClick = onOpenDevConsole,
                )
            }
            NavigationActionRow(
                icon = Icons.Rounded.CleaningServices,
                title = "清空图片与节点缓存",
                subtitle = cacheClearedBanner.ifBlank { "释放磁盘封面/正图缓存并重置 H@H 黑名单（保留离线书架）" },
                onClick = { showClearCacheConfirm = true },
            )
        }

        // 8. About & Release Dev-Mode Unlock
        ObsidianGlassCard(
            modifier = Modifier.clickable {
                if (devConsoleUnlocked) {
                    Toast.makeText(context, "Igonso v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · 开发者工具已开启", Toast.LENGTH_SHORT).show()
                } else {
                    versionTapCount++
                    val remaining = 5 - versionTapCount
                    if (remaining <= 0) {
                        onUnlockDevConsole()
                        Toast.makeText(context, "已解锁 12 项深度开发测试台", Toast.LENGTH_SHORT).show()
                    } else if (remaining <= 2) {
                        Toast.makeText(context, "再点 $remaining 次解锁开发测试台", Toast.LENGTH_SHORT).show()
                    }
                }
            },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Info, contentDescription = null, tint = OledColors.TextSecondary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("关于 Igonso", color = OledColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text(
                            if (devConsoleUnlocked) "纯黑 OLED 客户端 · 开发者测试台已启用"
                            else "纯黑 OLED 客户端 · Keystore 加密存储",
                            color = OledColors.TextSecondary,
                            fontSize = 11.sp,
                        )
                    }
                }
                Text(
                    text = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    color = OledColors.TextMuted,
                    fontSize = 11.sp,
                )
            }
        }
    }

    // Confirm Backup Import Dialog
    pendingImportUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingImportUri = null },
            containerColor = OledColors.Surface,
            title = { Text("确认导入备份？", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = { Text("将使用备份文件覆盖当前网络设置、筛选词、阅读偏好与浏览历史（如果备份中包含 Cookie 也会同步更新）。", color = OledColors.TextSecondary, fontSize = 12.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        pendingImportUri = null
                        scope.launch {
                            val raw = withContext(Dispatchers.IO) {
                                runCatching {
                                    val input = context.contentResolver.openInputStream(uri)
                                        ?: throw IllegalStateException("无法读取备份文件")
                                    input.bufferedReader().use { it.readText() }
                                }
                            }
                            raw.onFailure { err ->
                                backupStatusBanner = "恢复失败：${err.message}"
                                Toast.makeText(context, backupStatusBanner, Toast.LENGTH_LONG).show()
                            }.onSuccess { text ->
                                controller.importBackupJsonAsync(text) { res ->
                                    res.onSuccess { summary ->
                                        backupStatusBanner = summary
                                        Toast.makeText(context, summary, Toast.LENGTH_LONG).show()
                                    }.onFailure { err ->
                                        backupStatusBanner = "恢复失败：${err.message}"
                                        Toast.makeText(context, backupStatusBanner, Toast.LENGTH_LONG).show()
                                    }
                                }
                            }
                        }
                    },
                ) { Text("确认恢复") }
            },
            dismissButton = {
                TextButton(onClick = { pendingImportUri = null }) { Text("取消") }
            },
        )
    }

    // Confirm Clear All Caches Dialog
    if (showClearCacheConfirm) {
        AlertDialog(
            onDismissRequest = { showClearCacheConfirm = false },
            containerColor = OledColors.Surface,
            title = { Text("清空缓存与节点黑名单？", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = { Text("将清理封面/阅读页磁盘缓存与 H@H 节点统计，已下载的「离线书架」画廊和账号登录态不受影响。", color = OledColors.TextSecondary, fontSize = 12.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        showClearCacheConfirm = false
                        controller.clearAllCaches {
                            cacheClearedBanner = "缓存与黑名单已清空"
                            Toast.makeText(context, "已清空图片缓存与节点黑名单", Toast.LENGTH_SHORT).show()
                        }
                    },
                ) { Text("确认清理") }
            },
            dismissButton = {
                TextButton(onClick = { showClearCacheConfirm = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, color = OledColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = OledColors.TextSecondary, fontSize = 11.sp)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun StorageItemRow(
    label: String,
    sizeText: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = OledColors.TextPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text(sizeText, color = OledColors.TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(end = 10.dp))
        Surface(
            shape = RoundedCornerShape(7.dp),
            color = OledColors.SurfaceElevated,
            border = BorderStroke(1.dp, OledColors.Hairline),
            modifier = Modifier.clickable { onAction() },
        ) {
            Text(
                text = actionLabel,
                color = MaterialTheme.colorScheme.primary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun NavigationActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = OledColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = OledColors.TextSecondary, fontSize = 11.sp)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = OledColors.TextSecondary)
    }
}
