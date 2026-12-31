package com.igonso.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.igonso.app.BuildConfig
import com.igonso.app.LocalCanUseDeviceAuth
import com.igonso.app.LocalSuppressAutoLock
import com.igonso.app.data.SafOfflineArchiveBridge
import com.igonso.app.data.WebDavConfig
import com.igonso.app.ui.components.HitonseeBottomSheet
import com.igonso.app.ui.components.HitonseeDiscreteColumnSlider
import com.igonso.app.ui.components.HitonseeDivider
import com.igonso.app.ui.components.HitonseeSectionCard
import com.igonso.app.ui.components.HitonseeTagChip
import com.igonso.app.ui.components.HitonseeTopBar
import com.igonso.app.ui.components.formatGridColumnsLabel
import com.igonso.app.ui.components.igonsoTextFieldColors
import com.igonso.app.ui.theme.IgonsoPalette
import com.igonso.app.ui.theme.OledColors
import com.igonso.app.ui.viewmodel.IgonsoController
import com.igonso.app.ui.viewmodel.platform.IgonsoLauncherDisguise
import com.igonso.eh.tags.EhGalleryFilter
import com.igonso.eh.tags.EhTagSuggestion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Deduplicated Hitonsee-style Settings Screen:
 * - Appearance: 5 OLED palettes + Hitonsee-style 5-page Grid Columns slider sheet (自适应 / 1..6 列)
 * - Privacy & Backup: App Lock + JSON export/import
 * - Connection & Advanced: Network Lab (single source of truth), Dev Test Console (single entry), About (5-tap unlock)
 * - All Reader settings live exclusively inside the Reader's in-reader settings sheet;
 *   Site Switch & Content Filter live exclusively on UserCenterScreen (`我的`).
 */
@Composable
fun SettingsScreen(
    controller: IgonsoController,
    devConsoleUnlocked: Boolean = BuildConfig.DEBUG,
    onUnlockDevConsole: () -> Unit = {},
    onBack: () -> Unit,
    onOpenLab: () -> Unit,
    onOpenDevConsole: () -> Unit,
) {
    val lab by controller.lab.collectAsState()
    val uiPrefs by controller.uiPrefs.collectAsState()
    val webDavConfig by controller.webDavConfig.collectAsState()
    val webDavSyncing by controller.webDavSyncing.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val suppressAutoLock = LocalSuppressAutoLock.current
    val canUseDeviceAuth = LocalCanUseDeviceAuth.current

    var includeCookiesInBackup by rememberSaveable { mutableStateOf(false) }
    var backupStatusBanner by remember { mutableStateOf("") }
    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }
    var showGridColumnsSheet by remember { mutableStateOf(false) }
    var showDisguiseSheet by remember { mutableStateOf(false) }
    var showSafDirSheet by remember { mutableStateOf(false) }
    var showWebDavSheet by remember { mutableStateOf(false) }
    var currentDisguise by remember { mutableStateOf(IgonsoLauncherDisguise.current(context)) }
    var safBusy by remember { mutableStateOf(false) }
    var safProgressText by remember { mutableStateOf("") }
    var safProgressFrac by remember { mutableStateOf<Float?>(null) }
    var versionTapCount by remember { mutableIntStateOf(0) }

    val safTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri == null) return@rememberLauncherForActivityResult
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(treeUri, flags)
        }
        controller.updateUiPrefs(uiPrefs.copy(customDownloadTreeUri = treeUri.toString()))
        scope.launch {
            val nomediaOk = SafOfflineArchiveBridge.ensureNomediaInTree(context, treeUri)
            safProgressText = if (nomediaOk) "已绑定自定义目录并写入 .nomedia 防相册扫描" else "已绑定自定义目录"
            Toast.makeText(context, safProgressText, Toast.LENGTH_SHORT).show()
        }
    }

    val exportDateFmt = remember { SimpleDateFormat("yyyyMMdd_HHmm", Locale.US) }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val res = runCatching {
                val json = withContext(Dispatchers.IO) { controller.exportBackupJson(includeCookies = includeCookiesInBackup) }
                withContext(Dispatchers.IO) {
                    val out = context.contentResolver.openOutputStream(uri) ?: throw IllegalStateException("无法打开导出文件")
                    out.bufferedWriter().use { it.write(json) }
                }
            }
            res.onSuccess {
                backupStatusBanner = if (includeCookiesInBackup) "已导出完整备份（含 Cookie）" else "已导出安全脱敏备份"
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
        if (uri != null) pendingImportUri = uri
    }

    val gridSummary = remember(
        uiPrefs.gridColumnsHome,
        uiPrefs.gridColumnsFavorites,
        uiPrefs.gridColumnsSearch,
        uiPrefs.gridColumnsHistory,
        uiPrefs.gridColumnsDetailPreview,
    ) {
        "首页 ${formatGridColumnsLabel(uiPrefs.gridColumnsHome)} · " +
            "收藏 ${formatGridColumnsLabel(uiPrefs.gridColumnsFavorites)} · " +
            "搜索 ${formatGridColumnsLabel(uiPrefs.gridColumnsSearch)} · " +
            "历史 ${formatGridColumnsLabel(uiPrefs.gridColumnsHistory)} · " +
            "预览 ${formatGridColumnsLabel(uiPrefs.gridColumnsDetailPreview)}"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        HitonseeTopBar(title = "设置", onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Appearance: 5 OLED Palettes + 5-Page Grid Columns
            SettingsSectionLabel("显示与外观")
            HitonseeSectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IgonsoPalette.entries.forEach { pal ->
                        val active = lab.palette == pal
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) pal.accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainer)
                                .clickable { controller.updatePalette(pal) }
                                .padding(vertical = 10.dp, horizontal = 2.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(pal.accent),
                            ) {
                                if (active) {
                                    Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.Black, modifier = Modifier.size(13.dp))
                                }
                            }
                            Text(
                                text = pal.displayName,
                                color = if (active) pal.accent else OledColors.TextSecondary,
                                fontSize = 10.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                HitonseeDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showGridColumnsSheet = true }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GridView,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f),
                        modifier = Modifier.size(20.dp),
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("画廊网格列数", color = OledColors.TextPrimary, fontSize = 14.5.sp)
                        Text(
                            text = gridSummary,
                            color = OledColors.TextSecondary,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = OledColors.TextMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }

                HitonseeDivider()
                SettingsSwitchRow(
                    title = "大屏 / 横屏双栏详情",
                    subtitle = "平板或横屏（宽度 ≥600dp）下详情页左信息右预览分栏展示",
                    checked = uiPrefs.tabletSplitLayout,
                ) {
                    controller.updateUiPrefs(uiPrefs.copy(tabletSplitLayout = it))
                }
                HitonseeDivider()
                SettingsSwitchRow(
                    title = "隐藏底部导航栏",
                    subtitle = "隐藏底栏，改用左右滑动在探索 / 收藏 / 我的之间切换",
                    checked = uiPrefs.hideBottomNavBar,
                ) {
                    controller.updateUiPrefs(uiPrefs.copy(hideBottomNavBar = it))
                }
            }

            // 2. Privacy, Disguise, Custom Archive & Cloud Sync
            SettingsSectionLabel("隐私、存储与同步")
            HitonseeSectionCard {
                SettingsSwitchRow(
                    title = "隐私应用锁与防截屏",
                    subtitle = "返回前台生物识别/密码解锁，多任务隐藏画面",
                    checked = uiPrefs.appLockEnabled,
                ) { enabled ->
                    if (enabled && !canUseDeviceAuth()) {
                        Toast.makeText(context, "请先在系统设置中开启锁屏密码或指纹", Toast.LENGTH_LONG).show()
                    } else {
                        controller.updateUiPrefs(uiPrefs.copy(appLockEnabled = enabled))
                    }
                }
                HitonseeDivider()
                SettingsActionRow(
                    icon = Icons.Rounded.Image,
                    title = "桌面图标伪装",
                    subtitle = "替换桌面图标与名称（${currentDisguise.label}）",
                    onClick = { showDisguiseSheet = true },
                )
                HitonseeDivider()
                SettingsActionRow(
                    icon = Icons.Rounded.FolderOpen,
                    title = "自定义离线归档目录",
                    subtitle = "${SafOfflineArchiveBridge.formatReadableTreeLabel(uiPrefs.customDownloadTreeUri)} · 自动写 .nomedia 防进相册",
                    onClick = { showSafDirSheet = true },
                )
                HitonseeDivider()
                SettingsActionRow(
                    icon = Icons.Rounded.CloudSync,
                    title = "WebDAV 跨设备云同步",
                    subtitle = if (webDavConfig.isConfigured) {
                        "已配置 · ${webDavConfig.serverUrl.removePrefix("https://").removePrefix("http://").take(26)}"
                    } else {
                        "双向合并阅读进度、书签与屏蔽词（绝不上传 Cookie）"
                    },
                    onClick = { showWebDavSheet = true },
                )
                HitonseeDivider()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable { includeCookiesInBackup = !includeCookiesInBackup },
                ) {
                    Checkbox(checked = includeCookiesInBackup, onCheckedChange = { includeCookiesInBackup = it })
                    Column {
                        Text("导出备份包含登录 Cookie", color = OledColors.TextPrimary, fontSize = 13.sp)
                        Text("默认关闭以保护凭据；仅换机迁移时勾选", color = OledColors.TextSecondary, fontSize = 11.sp)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            suppressAutoLock()
                            exportBackupLauncher.launch("igonso_backup_${exportDateFmt.format(Date())}.json")
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(42.dp),
                    ) { Text("导出 JSON", fontSize = 13.sp) }
                    OutlinedButton(
                        onClick = {
                            suppressAutoLock()
                            importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(42.dp),
                    ) { Text("导入恢复", fontSize = 13.sp) }
                }
                if (backupStatusBanner.isNotBlank()) {
                    Text(
                        text = backupStatusBanner,
                        color = if (backupStatusBanner.contains("失败")) OledColors.Danger else OledColors.Success,
                        fontSize = 11.5.sp,
                    )
                }
            }

            // 3. Connection, Diagnostics & About (single source of truth!)
            SettingsSectionLabel("连接与关于")
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    UserMenuRow(
                        icon = Icons.Rounded.Speed,
                        title = "网络加速与分流",
                        trailingText = lab.config.routingMode.displayName,
                        onClick = onOpenLab,
                    )
                    if (devConsoleUnlocked) {
                        HitonseeDivider(startIndent = 52.dp)
                        UserMenuRow(
                            icon = Icons.Rounded.BugReport,
                            title = "12 项深度开发测试台",
                            onClick = onOpenDevConsole,
                        )
                    }
                    HitonseeDivider(startIndent = 52.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .clickable {
                                if (devConsoleUnlocked) {
                                    Toast.makeText(context, "Igonso v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", Toast.LENGTH_SHORT).show()
                                } else {
                                    versionTapCount++
                                    val rem = 5 - versionTapCount
                                    if (rem <= 0) {
                                        onUnlockDevConsole()
                                        Toast.makeText(context, "已解锁开发测试台", Toast.LENGTH_SHORT).show()
                                    } else if (rem <= 2) {
                                        Toast.makeText(context, "再点 $rem 次解锁开发测试台", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f), modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(16.dp))
                        Text("关于 Igonso", color = OledColors.TextPrimary, fontSize = 14.5.sp, modifier = Modifier.weight(1f))
                        Text("v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", color = OledColors.TextSecondary, fontSize = 12.5.sp)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    // Hitonsee-style 5-Page Per-Screen Grid Columns Slider Sheet
    if (showGridColumnsSheet) {
        var draftHome by remember(uiPrefs.gridColumnsHome) { mutableIntStateOf(uiPrefs.gridColumnsHome) }
        var draftFav by remember(uiPrefs.gridColumnsFavorites) { mutableIntStateOf(uiPrefs.gridColumnsFavorites) }
        var draftSearch by remember(uiPrefs.gridColumnsSearch) { mutableIntStateOf(uiPrefs.gridColumnsSearch) }
        var draftHistory by remember(uiPrefs.gridColumnsHistory) { mutableIntStateOf(uiPrefs.gridColumnsHistory) }
        var draftPreview by remember(uiPrefs.gridColumnsDetailPreview) { mutableIntStateOf(uiPrefs.gridColumnsDetailPreview) }

        HitonseeBottomSheet(
            onDismissRequest = { showGridColumnsSheet = false },
            scrollable = true,
            maxHeightFraction = 0.85f,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("网格列数", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    TextButton(
                        onClick = {
                            draftHome = 0
                            draftFav = 0
                            draftSearch = 0
                            draftHistory = 0
                            draftPreview = 0
                        },
                    ) {
                        Text("全部自适应", fontSize = 12.5.sp)
                    }
                }
                Text(
                    text = "分别设置各页面每行显示的画廊数量，0 = 自适应屏幕宽度。启用较高列数可能会增加渲染负担。",
                    color = OledColors.TextSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 16.5.sp,
                )

                GridColumnSliderBlock(Icons.Rounded.Home, "首页（热门 / 最新 / 榜单）", draftHome) { draftHome = it }
                HitonseeDivider()
                GridColumnSliderBlock(Icons.Rounded.Bookmarks, "收藏夹与关注", draftFav) { draftFav = it }
                HitonseeDivider()
                GridColumnSliderBlock(Icons.Rounded.Search, "搜索与标签结果页", draftSearch) { draftSearch = it }
                HitonseeDivider()
                GridColumnSliderBlock(Icons.Rounded.History, "浏览历史", draftHistory) { draftHistory = it }
                HitonseeDivider()
                GridColumnSliderBlock(Icons.Rounded.PhotoLibrary, "详情页画廊预览", draftPreview) { draftPreview = it }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = { showGridColumnsSheet = false },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(44.dp),
                    ) {
                        Text("取消", fontSize = 13.5.sp)
                    }
                    Button(
                        onClick = {
                            controller.updateUiPrefs(
                                uiPrefs.copy(
                                    gridColumnsHome = draftHome,
                                    gridColumnsFavorites = draftFav,
                                    gridColumnsSearch = draftSearch,
                                    gridColumnsHistory = draftHistory,
                                    gridColumnsDetailPreview = draftPreview,
                                )
                            )
                            showGridColumnsSheet = false
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(44.dp),
                    ) {
                        Text("确定", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    // Launcher Disguise Sheet (Hitonsee-style visual icon & name picker)
    if (showDisguiseSheet) {
        HitonseeBottomSheet(
            onDismissRequest = { showDisguiseSheet = false },
            scrollable = true,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("桌面图标与名称伪装", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(
                    text = "切换后系统桌面会在几秒内刷新图标和名称（部分定制桌面可能需要返回桌面稍候片刻）。",
                    color = OledColors.TextSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 16.5.sp,
                )
                IgonsoLauncherDisguise.entries.forEach { option ->
                    val active = currentDisguise == option
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .then(
                                if (active) Modifier.border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp))
                                else Modifier
                            )
                            .clickable {
                                IgonsoLauncherDisguise.apply(context, option)
                                currentDisguise = option
                                showDisguiseSheet = false
                                Toast.makeText(context, "已切换为「${option.appNamePreview}」，返回桌面稍候刷新", Toast.LENGTH_LONG).show()
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Image(
                                painter = painterResource(option.previewDrawableRes),
                                contentDescription = option.label,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(10.dp)),
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "${option.label}（${option.appNamePreview}）",
                                    color = if (active) MaterialTheme.colorScheme.primary else OledColors.TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                )
                                Text(option.subtitle, color = OledColors.TextSecondary, fontSize = 11.5.sp)
                            }
                            if (active) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    // Custom SAF Offline Archive Directory Sheet
    if (showSafDirSheet) {
        val hasCustomTree = uiPrefs.customDownloadTreeUri.isNotBlank()
        HitonseeBottomSheet(
            onDismissRequest = { if (!safBusy) showSafDirSheet = false },
            scrollable = true,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("自定义离线归档目录 (SAF)", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(
                    text = "选择外部/自定义文件夹后，会自动创建 .nomedia 防止系统相册扫描；可将已下载离线书架增量打包为 .cbz 归档保存，换机或重装后可一键扫描恢复。",
                    color = OledColors.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.5.sp,
                )
                HitonseeSectionCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Text("当前目录", color = OledColors.TextSecondary, fontSize = 11.5.sp)
                    Text(
                        text = SafOfflineArchiveBridge.formatReadableTreeLabel(uiPrefs.customDownloadTreeUri),
                        color = OledColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                if (safProgressFrac != null) {
                    LinearProgressIndicator(
                        progress = { safProgressFrac!!.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                    )
                }
                if (safProgressText.isNotBlank()) {
                    Text(safProgressText, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            suppressAutoLock()
                            safTreeLauncher.launch(null)
                        },
                        enabled = !safBusy,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(42.dp),
                    ) { Text(if (hasCustomTree) "更换目录" else "选择目录", fontWeight = FontWeight.SemiBold, fontSize = 13.sp) }
                    if (hasCustomTree) {
                        OutlinedButton(
                            onClick = {
                                controller.updateUiPrefs(uiPrefs.copy(customDownloadTreeUri = ""))
                                safProgressText = "已切回默认应用目录"
                            },
                            enabled = !safBusy,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.height(42.dp),
                        ) { Text("恢复默认", fontSize = 13.sp) }
                    }
                }
                if (hasCustomTree) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                val uri = Uri.parse(uiPrefs.customDownloadTreeUri)
                                scope.launch {
                                    safBusy = true
                                    safProgressFrac = 0f
                                    safProgressText = "正在增量归档离线画廊..."
                                    val rep = SafOfflineArchiveBridge.syncCompletedDownloadsToTree(
                                        context = context,
                                        treeUri = uri,
                                        downloadManager = controller.engine.downloadManager,
                                    ) { done, total, title ->
                                        safProgressFrac = if (total > 0) done.toFloat() / total.toFloat() else 1f
                                        if (title.isNotBlank()) safProgressText = "归档中 ($done/$total)：${title.take(24)}"
                                    }
                                    safBusy = false
                                    safProgressFrac = null
                                    safProgressText = "归档完成：新导出 ${rep.exported} 本，已跳过 ${rep.skipped} 本" +
                                        if (rep.failed > 0) "，失败 ${rep.failed} 本" else ""
                                }
                            },
                            enabled = !safBusy,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).height(42.dp),
                        ) { Text("归档到目录", fontSize = 12.5.sp) }
                        OutlinedButton(
                            onClick = {
                                val uri = Uri.parse(uiPrefs.customDownloadTreeUri)
                                scope.launch {
                                    safBusy = true
                                    safProgressFrac = 0f
                                    safProgressText = "正在扫描目录中的 CBZ / ZIP..."
                                    val rep = SafOfflineArchiveBridge.restoreCbzFromTree(
                                        context = context,
                                        treeUri = uri,
                                        downloadManager = controller.engine.downloadManager,
                                    ) { done, total, name ->
                                        safProgressFrac = if (total > 0) done.toFloat() / total.toFloat() else 1f
                                        if (name.isNotBlank()) safProgressText = "恢复中 ($done/$total)：${name.take(24)}"
                                    }
                                    safBusy = false
                                    safProgressFrac = null
                                    safProgressText = "恢复完成：新导入 ${rep.exported} 本，已存在 ${rep.skipped} 本" +
                                        if (rep.failed > 0) "，失败 ${rep.failed} 本" else ""
                                    controller.refreshStorageUsage()
                                }
                            },
                            enabled = !safBusy,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).height(42.dp),
                        ) { Text("从目录恢复", fontSize = 12.5.sp) }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    // Encrypted WebDAV Two-Way Sync Sheet
    if (showWebDavSheet) {
        var urlDraft by remember(webDavConfig.serverUrl) { mutableStateOf(webDavConfig.serverUrl) }
        var userDraft by remember(webDavConfig.username) { mutableStateOf(webDavConfig.username) }
        var passDraft by remember(webDavConfig.password) { mutableStateOf(webDavConfig.password) }
        var pathDraft by remember(webDavConfig.remotePath) { mutableStateOf(webDavConfig.remotePath.ifBlank { "Igonso/igonso_sync_v1.json" }) }
        var showPass by remember { mutableStateOf(false) }
        var webDavMsg by remember { mutableStateOf("") }
        var testingConn by remember { mutableStateOf(false) }

        fun draftCfg() = WebDavConfig(
            serverUrl = urlDraft.trim(),
            username = userDraft.trim(),
            password = passDraft,
            remotePath = pathDraft.trim().ifBlank { "Igonso/igonso_sync_v1.json" },
        )

        HitonseeBottomSheet(
            onDismissRequest = { showWebDavSheet = false },
            scrollable = true,
            maxHeightFraction = 0.86f,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("WebDAV 跨设备双向同步", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(
                    text = "兼容坚果云 / Nextcloud / Alist / 群晖。双向智能合并阅读进度、历史、搜索书签、单页书签与屏蔽词，绝不上传 E 站登录 Cookie；账号密码由 Android Keystore AES-256-GCM 硬件加密存储。",
                    color = OledColors.TextSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 16.5.sp,
                )
                OutlinedTextField(
                    value = urlDraft,
                    onValueChange = { urlDraft = it },
                    label = { Text("服务器地址（如 https://dav.jianguoyun.com/dav/）", fontSize = 11.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = igonsoTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = userDraft,
                    onValueChange = { userDraft = it },
                    label = { Text("用户名 / 邮箱", fontSize = 11.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = igonsoTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = passDraft,
                    onValueChange = { passDraft = it },
                    label = { Text("应用专用密码", fontSize = 11.sp) },
                    singleLine = true,
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPass = !showPass }) {
                            Icon(if (showPass) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = "显示密码")
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = igonsoTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = pathDraft,
                    onValueChange = { pathDraft = it },
                    label = { Text("云端路径", fontSize = 11.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = igonsoTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                SettingsSwitchRow(
                    title = "启动时静默双向同步",
                    subtitle = "冷启动后在后台自动拉取合并并回传最新进度与书签",
                    checked = uiPrefs.webDavAutoSyncOnStart,
                ) {
                    controller.updateUiPrefs(uiPrefs.copy(webDavAutoSyncOnStart = it))
                }
                if (webDavMsg.isNotBlank()) {
                    Text(
                        text = webDavMsg,
                        color = if (webDavMsg.contains("失败")) OledColors.Danger else OledColors.Success,
                        fontSize = 12.sp,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            val cfg = draftCfg()
                            controller.saveWebDavConfig(cfg)
                            testingConn = true
                            webDavMsg = "正在测试连接..."
                            controller.testWebDavConnection(cfg) { _, msg ->
                                testingConn = false
                                webDavMsg = msg
                            }
                        },
                        enabled = !testingConn && !webDavSyncing,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(44.dp),
                    ) {
                        if (testingConn) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        else Text("保存并测试", fontSize = 13.sp)
                    }
                    Button(
                        onClick = {
                            val cfg = draftCfg()
                            controller.saveWebDavConfig(cfg)
                            webDavMsg = "正在双向合并同步..."
                            controller.syncWebDavTwoWay(cfg) { _, msg ->
                                webDavMsg = msg
                            }
                        },
                        enabled = !webDavSyncing && !testingConn,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(44.dp),
                    ) {
                        if (webDavSyncing) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        } else {
                            Text("立即双向同步", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    pendingImportUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingImportUri = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("确认导入备份？", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = { Text("将使用备份文件覆盖当前设置、屏蔽词与浏览历史。", color = OledColors.TextSecondary, fontSize = 13.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        pendingImportUri = null
                        scope.launch {
                            val raw = withContext(Dispatchers.IO) {
                                runCatching {
                                    val input = context.contentResolver.openInputStream(uri) ?: throw IllegalStateException("无法读取备份文件")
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
                    shape = RoundedCornerShape(8.dp),
                ) { Text("确认恢复") }
            },
            dismissButton = { TextButton(onClick = { pendingImportUri = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun GridColumnSliderBlock(
    icon: ImageVector,
    label: String,
    value: Int,
    onValueChange: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Text(label, color = OledColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
            Text(
                text = formatGridColumnsLabel(value),
                color = MaterialTheme.colorScheme.primary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        HitonseeDiscreteColumnSlider(
            value = value,
            onValueChange = onValueChange,
        )
    }
}

/**
 * Dedicated Content Filter & Tag/Comment Blocking Sub-Screen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ContentFilterScreen(
    controller: IgonsoController,
    onBack: () -> Unit,
) {
    val uiPrefs by controller.uiPrefs.collectAsState()
    val labState by controller.lab.collectAsState()
    val translator = controller.engine.tagTranslator
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    var newBlockedTag by remember { mutableStateOf("") }
    var tagSuggestions by remember { mutableStateOf<List<EhTagSuggestion>>(emptyList()) }
    var newCommentKeyword by remember { mutableStateOf("") }
    var isSyncingMyTags by remember { mutableStateOf(false) }
    var myTagsSyncStatus by remember { mutableStateOf("") }
    var myTagsSyncOk by remember { mutableStateOf<Boolean?>(null) }

    LaunchedEffect(newBlockedTag) {
        val q = newBlockedTag.trim()
        tagSuggestions = if (q.isEmpty()) {
            emptyList()
        } else {
            withContext(Dispatchers.Default) { translator.suggest(q, limit = 8) }
        }
    }

    val syncableMyTagCount = remember(uiPrefs.blockedTags, uiPrefs.hideAi) {
        EhGalleryFilter.toMyTagNames(uiPrefs.blockedTags, hideAi = uiPrefs.hideAi, translator = translator).size
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding(),
    ) {
        HitonseeTopBar(title = "内容过滤与屏蔽", onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            HitonseeSectionCard {
                SettingsSwitchRow("默认仅看中文汉化", "全站热门 / 最新 / 总榜 / 搜索统一生效", uiPrefs.onlyChinese) {
                    controller.updateUiPrefs(uiPrefs.copy(onlyChinese = it))
                    controller.refreshBrowse(clearExisting = true)
                }
                HitonseeDivider()
                SettingsSwitchRow("默认全站屏蔽 AI 图", "全站自动排除 other:\"ai generated$\"", uiPrefs.hideAi) {
                    controller.updateUiPrefs(uiPrefs.copy(hideAi = it))
                    controller.refreshBrowse(clearExisting = true)
                }
            }

            SettingsSectionLabel("全局屏蔽标签 / 关键词（全站 + 总榜自动补全标签过滤）")
            HitonseeSectionCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newBlockedTag,
                        onValueChange = { newBlockedTag = it },
                        placeholder = { Text("输入中文或英文标签，如 纯男性 / male:yaoi$", fontSize = 12.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            if (newBlockedTag.isNotBlank()) {
                                controller.addBlockedTag(newBlockedTag)
                                newBlockedTag = ""
                                tagSuggestions = emptyList()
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
                                tagSuggestions = emptyList()
                                controller.refreshBrowse(clearExisting = true)
                            }
                        },
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "添加", tint = MaterialTheme.colorScheme.primary)
                    }
                }
                if (tagSuggestions.isNotEmpty()) {
                    Text(
                        text = "点击联想标签一键添加标准屏蔽词：",
                        fontSize = 11.sp,
                        color = OledColors.TextSecondary,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        tagSuggestions.forEach { sug ->
                            val nsZh = translator.translateNamespace(sug.namespace)
                            HitonseeTagChip(
                                label = "+ $nsZh:${sug.zhName} (${sug.rawName})",
                                onClick = {
                                    controller.addBlockedTag(sug.toSearchToken())
                                    newBlockedTag = ""
                                    tagSuggestions = emptyList()
                                    controller.refreshBrowse(clearExisting = true)
                                },
                            )
                        }
                    }
                }
                if (uiPrefs.blockedTags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        uiPrefs.blockedTags.forEach { tag ->
                            val displayLabel = remember(tag) {
                                EhGalleryFilter.formatDisplayLabel(tag, translator)
                            }
                            HitonseeTagChip(
                                label = "× $displayLabel",
                                containerColor = OledColors.Danger.copy(alpha = 0.15f),
                                contentColor = OledColors.Danger,
                                onClick = {
                                    controller.removeBlockedTag(tag)
                                    controller.refreshBrowse(clearExisting = true)
                                },
                            )
                        }
                    }
                }
            }

            SettingsSectionLabel("E 站云端 MyTags 源头隐藏（服务端 + 本地双保险）")
            HitonseeSectionCard {
                Text(
                    text = "将本地标准屏蔽标签同步到你登录的 E-Hentai 账号 MyTags（设为隐藏 & 权重 -10），让 E 站服务器在返回热门 / 最新 / 排行前就从源头过滤；本地客户端仍会继续兜底。",
                    fontSize = 12.sp,
                    color = OledColors.TextSecondary,
                    lineHeight = 17.sp,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (labState.authCookie.isLoggedIn) {
                            "可同步标准标签：$syncableMyTagCount 项"
                        } else {
                            "未登录 E 站账号（登录后可开启云端隐藏）"
                        },
                        fontSize = 12.sp,
                        color = if (labState.authCookie.isLoggedIn) OledColors.TextPrimary else OledColors.TextSecondary,
                    )
                    Button(
                        onClick = {
                            if (isSyncingMyTags) return@Button
                            isSyncingMyTags = true
                            myTagsSyncOk = null
                            myTagsSyncStatus = "正在准备同步..."
                            controller.syncBlockedTagsToCloudMyTags(
                                onProgress = { progress -> myTagsSyncStatus = progress },
                                onResult = { ok, msg ->
                                    isSyncingMyTags = false
                                    myTagsSyncOk = ok
                                    myTagsSyncStatus = msg
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    if (ok) controller.refreshBrowse(clearExisting = true)
                                },
                            )
                        },
                        enabled = labState.authCookie.isLoggedIn && syncableMyTagCount > 0 && !isSyncingMyTags,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        if (isSyncingMyTags) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("同步中...", fontSize = 12.sp)
                        } else {
                            Icon(Icons.Rounded.CloudSync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("同步到云端 MyTags", fontSize = 12.sp)
                        }
                    }
                }
                if (myTagsSyncStatus.isNotBlank()) {
                    Text(
                        text = myTagsSyncStatus,
                        fontSize = 11.5.sp,
                        color = when (myTagsSyncOk) {
                            true -> OledColors.Success
                            false -> OledColors.Danger
                            null -> OledColors.TextSecondary
                        },
                    )
                }
            }

            SettingsSectionLabel("评论区本地屏蔽词（点击移除）")
            HitonseeSectionCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newCommentKeyword,
                        onValueChange = { newCommentKeyword = it },
                        placeholder = { Text("如 加群 / 剧透 / 广告词", fontSize = 12.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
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
                        Icon(Icons.Rounded.Add, contentDescription = "添加", tint = MaterialTheme.colorScheme.primary)
                    }
                }
                if (uiPrefs.commentFilterKeywords.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        uiPrefs.commentFilterKeywords.forEach { kw ->
                            HitonseeTagChip(
                                label = "× $kw",
                                onClick = { controller.removeCommentFilterKeyword(kw) },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f),
            modifier = Modifier.size(20.dp),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = OledColors.TextPrimary, fontSize = 14.sp)
            Text(
                text = subtitle,
                color = OledColors.TextSecondary,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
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
private fun SettingsSectionLabel(text: String) {
    Text(
        text = text,
        color = OledColors.TextSecondary,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(start = 4.dp, top = 2.dp),
    )
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = OledColors.TextPrimary, fontSize = 14.sp)
            Text(subtitle, color = OledColors.TextSecondary, fontSize = 11.5.sp, lineHeight = 16.sp)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
