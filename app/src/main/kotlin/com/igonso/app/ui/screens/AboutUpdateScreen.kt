package com.igonso.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.igonso.app.BuildConfig
import com.igonso.app.data.AppReleaseInfo
import com.igonso.app.data.AppUpdateState
import com.igonso.app.data.IGONSO_GITHUB_REPO_URL
import com.igonso.app.ui.components.HitonseeDivider
import com.igonso.app.ui.components.HitonseeTopBar
import com.igonso.app.ui.theme.OledColors
import com.igonso.app.ui.viewmodel.IgonsoController

/**
 * Hitonsee-inspired "关于与更新" screen:
 * - Current Version card (with 5-tap Dev Test Console unlock easter egg)
 * - Live GitHub Releases Update Check card (with release notes dialog & direct APK/Release link)
 * - Cold-start auto-check switch
 * - Selectable GitHub repository link + open button
 * - Tech Stack showcase
 */
@Composable
fun AboutUpdateScreen(
    controller: IgonsoController,
    devConsoleUnlocked: Boolean = BuildConfig.DEBUG,
    onUnlockDevConsole: () -> Unit = {},
    onBack: () -> Unit,
) {
    val uiPrefs by controller.uiPrefs.collectAsState()
    val updateState by controller.updateState.collectAsState()
    val context = LocalContext.current

    var versionTapCount by remember { mutableIntStateOf(0) }
    var releaseNotesDialog by remember { mutableStateOf<AppReleaseInfo?>(null) }

    val appIconBitmap = remember(context) {
        runCatching {
            context.packageManager
                .getApplicationIcon(context.packageName)
                .toBitmap(width = 192, height = 192)
                .asImageBitmap()
        }.getOrNull()
    }

    LaunchedEffect(Unit) {
        if (controller.updateState.value is AppUpdateState.Idle) {
            controller.checkAppUpdate(silent = false)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        HitonseeTopBar(title = "关于与更新", onBack = onBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Current Version Card (with 5-tap Dev Console easter egg)
            item(key = "about_version") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            if (devConsoleUnlocked) {
                                Toast.makeText(
                                    context,
                                    "Igonso v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            } else {
                                versionTapCount++
                                val rem = 5 - versionTapCount
                                if (rem <= 0) {
                                    onUnlockDevConsole()
                                    Toast.makeText(context, "已解锁 12 项深度开发测试台", Toast.LENGTH_SHORT).show()
                                } else if (rem <= 2) {
                                    Toast.makeText(context, "再点击 $rem 次解锁开发测试台", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (appIconBitmap != null) {
                            Image(
                                bitmap = appIconBitmap,
                                contentDescription = "Igonso",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(14.dp)),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Rounded.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(30.dp),
                                )
                            }
                        }
                        Spacer(Modifier.width(16.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Igonso",
                                color = OledColors.TextPrimary,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                                color = OledColors.TextSecondary,
                                fontSize = 14.sp,
                            )
                            Text(
                                text = "E-Hentai / ExHentai 极简纯黑 OLED 客户端",
                                color = OledColors.TextMuted,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
            }

            // 2. Update Status & Check Card
            item(key = "about_update_status") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "更新检查",
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )

                        when (val state = updateState) {
                            AppUpdateState.Idle,
                            AppUpdateState.Checking,
                            -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CircularProgressIndicator(
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    Text(
                                        text = "正在连接 GitHub 检查最新版本...",
                                        color = OledColors.TextPrimary,
                                        fontSize = 14.sp,
                                    )
                                }
                            }

                            is AppUpdateState.UpToDate -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.Rounded.Info,
                                            contentDescription = null,
                                            tint = OledColors.TextPrimary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = state.detailMessage,
                                            color = OledColors.TextPrimary,
                                            fontSize = 14.sp,
                                        )
                                        if (!state.latestVersion.isNullOrBlank()) {
                                            Text(
                                                text = "GitHub 最新发行版：v${state.latestVersion}",
                                                color = OledColors.TextMuted,
                                                fontSize = 12.sp,
                                            )
                                        }
                                    }
                                }
                            }

                            is AppUpdateState.UpdateAvailable -> {
                                val release = state.release
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.Rounded.NewReleases,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = "发现新版本 ${release.tagName}",
                                            color = MaterialTheme.colorScheme.primary,
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        val dateShort = release.publishedAt.take(10)
                                        Text(
                                            text = listOf(release.name, dateShort)
                                                .filter { it.isNotBlank() }
                                                .distinct()
                                                .joinToString(" · "),
                                            color = OledColors.TextSecondary,
                                            fontSize = 12.sp,
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Button(
                                        onClick = {
                                            openExternalUrl(context, release.downloadUrl ?: release.htmlUrl)
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(42.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.Download,
                                            contentDescription = null,
                                            modifier = Modifier.size(17.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text("下载更新", fontSize = 13.5.sp)
                                    }
                                    OutlinedButton(
                                        onClick = { releaseNotesDialog = release },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(42.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.Description,
                                            contentDescription = null,
                                            modifier = Modifier.size(17.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text("更新日志", fontSize = 13.5.sp)
                                    }
                                }
                            }

                            is AppUpdateState.Error -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(OledColors.Danger.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.Rounded.ErrorOutline,
                                            contentDescription = null,
                                            tint = OledColors.Danger,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    Text(
                                        text = state.message,
                                        color = OledColors.TextSecondary,
                                        fontSize = 13.sp,
                                    )
                                }
                            }
                        }

                        HitonseeDivider()

                        OutlinedButton(
                            onClick = { controller.checkAppUpdate(silent = false) },
                            enabled = updateState !is AppUpdateState.Checking,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (updateState is AppUpdateState.Checking) "检查中..." else "重新检查",
                                fontSize = 14.sp,
                            )
                        }
                    }
                }
            }

            // 3. Cold-Start Auto-Check Toggle Card
            item(key = "about_auto_check") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            controller.updateUiPrefs(
                                uiPrefs.copy(autoCheckUpdateEnabled = !uiPrefs.autoCheckUpdateEnabled)
                            )
                        },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "启动时自动检查更新",
                                color = OledColors.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = "仅冷启动检查；失败不提示。从后台回到应用不会检查。",
                                color = OledColors.TextSecondary,
                                fontSize = 12.5.sp,
                                lineHeight = 17.sp,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = uiPrefs.autoCheckUpdateEnabled,
                            onCheckedChange = { enabled ->
                                controller.updateUiPrefs(uiPrefs.copy(autoCheckUpdateEnabled = enabled))
                            },
                        )
                    }
                }
            }

            // 4. GitHub Repository Card
            item(key = "about_repo") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "项目仓库",
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        SelectionContainer {
                            Text(
                                text = IGONSO_GITHUB_REPO_URL,
                                color = OledColors.TextSecondary,
                                fontSize = 13.5.sp,
                            )
                        }
                        FilledTonalButton(
                            onClick = { openExternalUrl(context, IGONSO_GITHUB_REPO_URL) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Public,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("打开 GitHub 仓库", fontSize = 14.sp)
                        }
                    }
                }
            }

            // 5. Tech Stack Card
            item(key = "about_tech_stack") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "技术栈",
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        AboutTechRow(name = "Jetpack Compose", description = "声明式 UI 框架")
                        AboutTechRow(name = "Material 3", description = "纯黑 OLED 极简设计系统")
                        AboutTechRow(name = "Kotlin Coroutines & Flow", description = "异步并发与响应式数据流")
                        AboutTechRow(name = "OkHttp & Conscrypt", description = "A/B 双通道隔离、DoH 与无 SNI 直连")
                        AboutTechRow(name = "eh-core", description = "纯 JVM 核心引擎与三级 H@H 健康画像")
                        AboutTechRow(name = "Kotlinx Serialization & Keystore", description = "原子化存储与 AES-256-GCM 凭据加密")
                        AboutTechRow(name = "EhTagTranslation", description = "开源社区中文标签词库")
                    }
                }
            }

            item(key = "about_bottom_spacer") {
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    releaseNotesDialog?.let { release ->
        AlertDialog(
            onDismissRequest = { releaseNotesDialog = null },
            title = {
                Text(
                    text = "${release.name} (${release.tagName})",
                    color = OledColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = release.notes.ifBlank { "该发行版暂无详细更新说明，可前往 GitHub Release 页面查看。" },
                        color = OledColors.TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        releaseNotesDialog = null
                        openExternalUrl(context, release.downloadUrl ?: release.htmlUrl)
                    },
                ) {
                    Text("前往下载")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            val targetUrl = release.downloadUrl ?: release.htmlUrl
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("Igonso Release URL", targetUrl))
                            Toast.makeText(context, "已复制下载链接", Toast.LENGTH_SHORT).show()
                        },
                    ) {
                        Icon(
                            Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("复制链接")
                    }
                    TextButton(onClick = { releaseNotesDialog = null }) {
                        Text("关闭")
                    }
                }
            },
        )
    }
}

@Composable
private fun AboutTechRow(
    name: String,
    description: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Code,
                contentDescription = null,
                tint = OledColors.TextSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = name,
                color = OledColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = description,
                color = OledColors.TextSecondary,
                fontSize = 12.sp,
            )
        }
    }
}

private fun openExternalUrl(context: Context, url: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }.onFailure {
        Toast.makeText(context, "无法打开浏览器：$url", Toast.LENGTH_SHORT).show()
    }
}
