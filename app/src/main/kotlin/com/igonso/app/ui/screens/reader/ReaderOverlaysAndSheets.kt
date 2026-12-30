package com.igonso.app.ui.screens.reader

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.igonso.app.data.IgonsoUiPrefs
import com.igonso.app.data.PageBookmark
import com.igonso.app.ui.theme.OledColors
import com.igonso.app.ui.viewmodel.IgonsoController
import com.igonso.app.ui.viewmodel.ReaderMode
import com.igonso.app.ui.viewmodel.ReaderUiState
import kotlin.math.roundToInt

@Composable
internal fun BoxScope.ReaderCornerMiniHud(
    state: ReaderUiState,
    uiPrefs: IgonsoUiPrefs,
    totalPages: Int,
    clockAndBattery: String,
) {
    val res = state.currentPageState.result
    val leftText = buildString {
        append("${state.currentPage}/$totalPages")
        if (state.currentPageState.isOriginQuality) {
            append(" · 原图")
        } else if (uiPrefs.showReaderTelemetry && res != null && res.throughputKbPerSec > 0) {
            append(" · ${res.throughputKbPerSec}KB/s")
        } else if (uiPrefs.showReaderTelemetry && res?.fromDiskCache == true) {
            append(" · 瞬切")
        }
    }
    Surface(
        color = Color.Black.copy(alpha = 0.62f),
        shape = RoundedCornerShape(6.dp),
        modifier = Modifier
            .align(Alignment.BottomStart)
            .navigationBarsPadding()
            .displayCutoutPadding()
            .padding(start = 10.dp, bottom = 10.dp),
    ) {
        Text(
            text = leftText,
            color = Color.White.copy(alpha = 0.85f),
            fontSize = 10.sp,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
        )
    }
    if (clockAndBattery.isNotBlank()) {
        Surface(
            color = Color.Black.copy(alpha = 0.62f),
            shape = RoundedCornerShape(6.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .displayCutoutPadding()
                .padding(end = 10.dp, bottom = 10.dp),
        ) {
            Text(
                text = clockAndBattery,
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 10.sp,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            )
        }
    }
}

@Composable
internal fun BoxScope.ReaderTopGlassHud(
    state: ReaderUiState,
    uiPrefs: IgonsoUiPrefs,
    totalPages: Int,
    autoScrollActive: Boolean,
    currentPageBookmarked: Boolean,
    isLoggedIn: Boolean,
    onBack: () -> Unit,
    onToggleAutoScroll: () -> Unit,
    onToggleBookmark: () -> Unit,
    onClickFavorite: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    AnimatedVisibility(
        visible = state.showHud,
        enter = fadeIn() + slideInVertically { -it },
        exit = fadeOut() + slideOutVertically { -it },
        modifier = Modifier.align(Alignment.TopCenter),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.94f), Color.Black.copy(alpha = 0.72f)))
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .statusBarsPadding()
                .displayCutoutPadding()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = Color.White)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = state.title,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val res = state.currentPageState.result
                val isOrigin = state.currentPageState.isOriginQuality
                val sub = if (uiPrefs.showReaderTelemetry && res != null) {
                    "${state.mode.label} · ${if (isOrigin) "原图" else if (res.fromDiskCache) "DISK" else if (res.resolvedViaShowpage) "JSON" else "HTML"} · ${res.totalMs}ms · ${res.hathNode.substringBefore(".hath.network")}"
                } else {
                    buildString {
                        append("${state.mode.label} · 第 ${state.currentPage}/$totalPages 页")
                        if (isOrigin) append(" · 官方原图")
                    }
                }
                Text(sub, color = OledColors.TextSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onToggleAutoScroll) {
                Icon(
                    if (autoScrollActive) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = "自动滚屏/翻页",
                    tint = if (autoScrollActive) MaterialTheme.colorScheme.primary else Color.White,
                )
            }
            IconButton(onClick = onToggleBookmark) {
                Icon(
                    if (currentPageBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                    contentDescription = "单页书签",
                    tint = if (currentPageBookmarked) OledColors.Warning else Color.White,
                )
            }
            if (isLoggedIn) {
                val isFav = state.favoriteSlot != null
                IconButton(onClick = onClickFavorite) {
                    Icon(
                        if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = "收藏",
                        tint = if (isFav) OledColors.Danger else Color.White,
                    )
                }
            }
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Rounded.Tune, contentDescription = "阅读设置", tint = Color.White)
            }
        }
    }
}

@Composable
internal fun BoxScope.ReaderBottomScrubberHud(
    controller: IgonsoController,
    state: ReaderUiState,
    totalPages: Int,
    scrubbingPage: Int?,
    onScrubbingPageChanged: (Int?) -> Unit,
    onOpenJumpDialog: () -> Unit,
) {
    AnimatedVisibility(
        visible = state.showHud,
        enter = fadeIn() + slideInVertically { it },
        exit = fadeOut() + slideOutVertically { it },
        modifier = Modifier.align(Alignment.BottomCenter),
    ) {
        val isRtl = state.mode.isRtl
        val displayPage = scrubbingPage ?: state.currentPage
        val sliderValue = if (isRtl) (totalPages + 1 - displayPage).toFloat() else displayPage.toFloat()

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val previewTargetPage = scrubbingPage
            if (previewTargetPage != null) {
                val previewBmp = remember(state.gid, previewTargetPage) {
                    controller.engine.getCachedPageBitmap(state.gid, previewTargetPage)
                        ?: controller.engine.getSpritePlaceholderBitmap(state.gid, previewTargetPage)
                }?.takeIf { !it.isRecycled }
                val pct = (previewTargetPage * 100 / totalPages).coerceIn(1, 100)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = OledColors.Surface.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                    modifier = Modifier.padding(bottom = 10.dp),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(8.dp),
                    ) {
                        if (previewBmp != null) {
                            val previewImg = remember(previewBmp) { previewBmp.asImageBitmap() }
                            Image(
                                bitmap = previewImg,
                                contentDescription = "第 $previewTargetPage 页预览",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .width(86.dp)
                                    .height(122.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                            )
                            Spacer(Modifier.height(6.dp))
                        }
                        Text(
                            text = "第 $previewTargetPage / $totalPages 页 · $pct%",
                            color = OledColors.TextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.72f), Color.Black.copy(alpha = 0.96f)))
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .navigationBarsPadding()
                    .displayCutoutPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(
                        onClick = {
                            val target = if (isRtl) state.currentPage + 1 else state.currentPage - 1
                            controller.jumpToReaderPage(target)
                        },
                        enabled = if (isRtl) state.currentPage < totalPages else state.currentPage > 1,
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.NavigateBefore,
                            contentDescription = if (isRtl) "下一页" else "上一页",
                            tint = Color.White,
                        )
                    }
                    Slider(
                        value = sliderValue.coerceIn(1f, maxOf(2, totalPages).toFloat()),
                        enabled = totalPages > 1,
                        onValueChange = { v ->
                            val raw = v.roundToInt().coerceIn(1, totalPages)
                            onScrubbingPageChanged(if (isRtl) (totalPages + 1 - raw) else raw)
                        },
                        onValueChangeFinished = {
                            val commit = scrubbingPage
                            onScrubbingPageChanged(null)
                            if (commit != null && commit != state.currentPage) {
                                controller.jumpToReaderPage(commit)
                            }
                        },
                        valueRange = 1f..maxOf(2, totalPages).toFloat(),
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = {
                            val target = if (isRtl) state.currentPage - 1 else state.currentPage + 1
                            controller.jumpToReaderPage(target)
                        },
                        enabled = if (isRtl) state.currentPage > 1 else state.currentPage < totalPages,
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.NavigateNext,
                            contentDescription = if (isRtl) "上一页" else "下一页",
                            tint = Color.White,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = OledColors.SurfaceElevated,
                        border = BorderStroke(1.dp, OledColors.Hairline),
                        modifier = Modifier.clickable { onOpenJumpDialog() },
                    ) {
                        Text(
                            text = "$displayPage / $totalPages · 跳页",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    Text(
                        text = if (isRtl) "从右向左 · 长按图片快捷菜单" else "点中央唤出HUD · 长按图片快捷菜单",
                        color = OledColors.TextSecondary,
                        fontSize = 10.sp,
                    )
                }
            }
        }
    }
}

@Composable
internal fun ReaderUnfavoriteDialog(
    onDismiss: () -> Unit,
    onConfirmUnfavorite: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = OledColors.Surface,
        title = { Text("取消收藏此画廊？", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp) },
        text = { Text("取消收藏会移除其所在收藏夹分类与收藏备注。", color = OledColors.TextSecondary, fontSize = 12.sp) },
        confirmButton = {
            Button(onClick = onConfirmUnfavorite) { Text("确认取消") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("保留收藏") }
        },
    )
}

@Composable
internal fun ReaderJumpToPageDialog(
    currentPage: Int,
    totalPages: Int,
    onDismiss: () -> Unit,
    onJump: (Int) -> Unit,
) {
    var pageInput by remember { mutableStateOf(currentPage.toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = OledColors.Surface,
        title = { Text("跳转到指定页", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            OutlinedTextField(
                value = pageInput,
                onValueChange = { pageInput = it.filter(Char::isDigit) },
                label = { Text("页码 (1 - $totalPages)", fontSize = 12.sp) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = OledColors.Hairline,
                    focusedTextColor = OledColors.TextPrimary,
                    unfocusedTextColor = OledColors.TextPrimary,
                    focusedLabelColor = MaterialTheme.colorScheme.primary,
                    unfocusedLabelColor = OledColors.TextSecondary,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    val target = pageInput.toIntOrNull()?.coerceIn(1, totalPages)
                    onDismiss()
                    if (target != null) onJump(target)
                },
            ) { Text("跳转") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ReaderPageContextSheet(
    context: Context,
    controller: IgonsoController,
    state: ReaderUiState,
    targetPage: Int,
    totalPages: Int,
    pageBookmarks: List<PageBookmark>,
    isLoggedIn: Boolean,
    suppressAutoLock: () -> Unit,
    onDismiss: () -> Unit,
    onOpenLogin: () -> Unit,
    onReverseImageSearchDone: () -> Unit,
) {
    val ps = state.pages[targetPage]
    val media = ps?.media
    val res = ps?.result
    val isTargetBookmarked = pageBookmarks.any { it.gid == state.gid && it.pageIndex == targetPage }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = OledColors.Surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "第 $targetPage / $totalPages 页 · 快捷操作",
                color = OledColors.TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
            )
            val metaSummary = buildString {
                if (media != null && media.sourceWidth > 0) append("${media.sourceWidth}×${media.sourceHeight}")
                if (media != null && media.fileLength > 0L) {
                    if (isNotEmpty()) append(" · ")
                    append("${media.fileLength / 1024} KB")
                }
                if (res != null) {
                    if (isNotEmpty()) append(" · ")
                    append(res.hathNode.substringBefore(".hath.network"))
                    if (res.throughputKbPerSec > 0) append(" (${res.throughputKbPerSec}KB/s)")
                }
            }
            if (metaSummary.isNotBlank()) {
                Text(metaSummary, color = OledColors.TextSecondary, fontSize = 11.sp)
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ReaderQuickActionChip(
                    icon = if (isTargetBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                    label = if (isTargetBookmarked) "取消书签" else "收藏书签",
                    highlighted = isTargetBookmarked,
                ) {
                    val added = controller.toggleReaderPageBookmark(targetPage)
                    onDismiss()
                    Toast.makeText(context, if (added) "已加入单页书签 (P$targetPage)" else "已取消该页书签", Toast.LENGTH_SHORT).show()
                }
                ReaderQuickActionChip(icon = Icons.Rounded.Download, label = "保存相册") {
                    onDismiss()
                    controller.onReaderPageFocused(targetPage)
                    controller.saveCurrentPageToGallery(context) { _, msg ->
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                }
                ReaderQuickActionChip(icon = Icons.Rounded.Share, label = "分享此页") {
                    onDismiss()
                    controller.onReaderPageFocused(targetPage)
                    controller.shareCurrentPage(context, onBeforeStartActivity = suppressAutoLock) { ok, msg ->
                        if (!ok && msg.isNotBlank()) Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                }
                ReaderQuickActionChip(icon = Icons.Rounded.ImageSearch, label = "以图搜本") {
                    onDismiss()
                    Toast.makeText(context, "正在用第 $targetPage 页反查相似画廊...", Toast.LENGTH_SHORT).show()
                    controller.searchByReaderPage(
                        pageIndex = targetPage,
                        onSearchStarted = { onReverseImageSearchDone() },
                        onError = { msg -> Toast.makeText(context, msg, Toast.LENGTH_LONG).show() },
                    )
                }
                ReaderQuickActionChip(
                    icon = Icons.Rounded.HighQuality,
                    label = if (ps?.isOriginQuality == true) "已是原图" else "加载原图",
                    highlighted = ps?.isOriginQuality == true,
                ) {
                    onDismiss()
                    if (!isLoggedIn) {
                        Toast.makeText(context, "加载官方原图需要先登录 E 站账号", Toast.LENGTH_SHORT).show()
                        onOpenLogin()
                    } else {
                        Toast.makeText(context, "正在请求第 $targetPage 页官方原图...", Toast.LENGTH_SHORT).show()
                        controller.loadOriginReaderPage(targetPage) { _, msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }
                    }
                }
                ReaderQuickActionChip(icon = Icons.Rounded.Autorenew, label = "nl 换线重拉") {
                    onDismiss()
                    controller.ensureReaderPageLoaded(targetPage, forceNlReload = true)
                }
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ReaderSettingsSheet(
    context: Context,
    controller: IgonsoController,
    state: ReaderUiState,
    uiPrefs: IgonsoUiPrefs,
    isLoggedIn: Boolean,
    onDismiss: () -> Unit,
    onOpenLogin: () -> Unit,
    onStartAutoScroll: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = OledColors.Surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("阅读设置", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        if (!isLoggedIn) {
                            Toast.makeText(context, "加载官方原图需要先登录账号", Toast.LENGTH_SHORT).show()
                            onOpenLogin()
                        } else {
                            Toast.makeText(context, "正在拉取第 ${state.currentPage} 页官方原图...", Toast.LENGTH_SHORT).show()
                            controller.loadOriginReaderPage(state.currentPage) { _, msg ->
                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Icon(Icons.Rounded.HighQuality, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (state.currentPageState.isOriginQuality) "当前页已是原图" else "加载本页原图",
                        fontSize = 12.sp,
                        maxLines = 1,
                    )
                }
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        controller.goToReaderPage(state.currentPage, forceNlReload = true)
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Icon(Icons.Rounded.Autorenew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("本页 nl 换线", fontSize = 12.sp, maxLines = 1)
                }
            }

            Text("阅读方向与模式（按本自动记忆 · 支持双页对开）", color = OledColors.TextSecondary, fontSize = 12.sp)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ReaderMode.entries.forEach { m ->
                    val active = state.mode == m
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (active) MaterialTheme.colorScheme.primaryContainer else OledColors.SurfaceElevated,
                        border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else OledColors.Hairline),
                        modifier = Modifier.clickable { controller.setReaderMode(m) },
                    ) {
                        Box(Modifier.padding(horizontal = 13.dp, vertical = 9.dp), contentAlignment = Alignment.Center) {
                            Text(
                                text = m.label,
                                color = if (active) MaterialTheme.colorScheme.primary else OledColors.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }

            if (state.mode.isDoublePage) {
                ReaderToggleLine("双页模式：封面（第 1 页）单独显示", uiPrefs.doublePageCoverOffset) {
                    controller.updateUiPrefs(uiPrefs.copy(doublePageCoverOffset = it))
                }
            }

            ReaderToggleLine("自动裁掉扫描白边（黑白本画面更大）", uiPrefs.autoCropMargins) {
                controller.updateUiPrefs(uiPrefs.copy(autoCropMargins = it))
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("解放双手 · 自动滚屏/翻页速度", color = OledColors.TextPrimary, fontSize = 13.sp)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("档位 ${uiPrefs.autoScrollSpeed}", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onStartAutoScroll()
                            },
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text("立刻开始", fontSize = 11.sp)
                        }
                    }
                }
                Slider(
                    value = uiPrefs.autoScrollSpeed.toFloat(),
                    onValueChange = { controller.updateUiPrefs(uiPrefs.copy(autoScrollSpeed = it.roundToInt().coerceIn(1, 10))) },
                    valueRange = 1f..10f,
                    steps = 8,
                )
            }

            Text("阅读画布背景色", color = OledColors.TextSecondary, fontSize = 12.sp)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("BLACK" to "纯黑 OLED", "DARK_GRAY" to "深岩灰", "SEPIA_DARK" to "夜读暖棕").forEach { (code, label) ->
                    val active = uiPrefs.readerBgMode == code
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (active) MaterialTheme.colorScheme.primaryContainer else OledColors.SurfaceElevated,
                        border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else OledColors.Hairline),
                        modifier = Modifier.weight(1f).clickable {
                            controller.updateUiPrefs(uiPrefs.copy(readerBgMode = code))
                        },
                    ) {
                        Box(Modifier.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                            Text(
                                text = label,
                                color = if (active) MaterialTheme.colorScheme.primary else OledColors.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val isAutoBright = uiPrefs.readerBrightness < 0f
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("阅读独立亮度", color = OledColors.TextPrimary, fontSize = 13.sp)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            if (isAutoBright) "跟随系统" else "${(uiPrefs.readerBrightness * 100).roundToInt()}%",
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 12.sp,
                        )
                        if (!isAutoBright) {
                            Text(
                                "恢复系统",
                                color = OledColors.TextSecondary,
                                fontSize = 11.sp,
                                modifier = Modifier.clickable { controller.updateUiPrefs(uiPrefs.copy(readerBrightness = -1f)) },
                            )
                        }
                    }
                }
                Slider(
                    value = if (isAutoBright) 0.5f else uiPrefs.readerBrightness.coerceIn(0.02f, 1f),
                    onValueChange = { controller.updateUiPrefs(uiPrefs.copy(readerBrightness = it.coerceIn(0.02f, 1f))) },
                    valueRange = 0.02f..1f,
                )
            }

            Text("屏幕方向锁定", color = OledColors.TextSecondary, fontSize = 12.sp)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("AUTO" to "跟随系统", "PORTRAIT" to "锁定竖屏", "LANDSCAPE" to "锁定横屏").forEach { (code, label) ->
                    val active = uiPrefs.orientationLock == code
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (active) MaterialTheme.colorScheme.primaryContainer else OledColors.SurfaceElevated,
                        border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else OledColors.Hairline),
                        modifier = Modifier.weight(1f).clickable {
                            controller.updateUiPrefs(uiPrefs.copy(orientationLock = code))
                        },
                    ) {
                        Box(Modifier.padding(vertical = 9.dp), contentAlignment = Alignment.Center) {
                            Text(
                                text = label,
                                color = if (active) MaterialTheme.colorScheme.primary else OledColors.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("夜间 OLED 压暗护眼", color = OledColors.TextPrimary, fontSize = 13.sp)
                    Text("${(uiPrefs.oledDimAlpha * 100).roundToInt()}%", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                }
                Slider(
                    value = uiPrefs.oledDimAlpha,
                    onValueChange = { controller.updateUiPrefs(uiPrefs.copy(oledDimAlpha = it.coerceIn(0f, 0.75f))) },
                    valueRange = 0f..0.75f,
                )
            }

            ReaderToggleLine("点按屏幕左右边缘翻页", uiPrefs.tapToTurn) {
                controller.updateUiPrefs(uiPrefs.copy(tapToTurn = it))
            }
            ReaderToggleLine("屏幕常亮", uiPrefs.keepScreenOn) {
                controller.updateUiPrefs(uiPrefs.copy(keepScreenOn = it))
            }
            ReaderToggleLine("音量键翻页 / 条漫滚屏", uiPrefs.volumeKeyPaging) {
                controller.updateUiPrefs(uiPrefs.copy(volumeKeyPaging = it))
            }
            ReaderToggleLine("四角迷你浮标（页码 / 时间电量）", uiPrefs.showCornerHud) {
                controller.updateUiPrefs(uiPrefs.copy(showCornerHud = it))
            }
            ReaderToggleLine("极客模式：显示 H@H 节点与延迟遥测", uiPrefs.showReaderTelemetry) {
                controller.updateUiPrefs(uiPrefs.copy(showReaderTelemetry = it))
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun ReaderQuickActionChip(
    icon: ImageVector,
    label: String,
    highlighted: Boolean = false,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (highlighted) MaterialTheme.colorScheme.primaryContainer else OledColors.SurfaceElevated,
        border = BorderStroke(1.dp, if (highlighted) MaterialTheme.colorScheme.primary else OledColors.Hairline),
        modifier = Modifier.clickable { onClick() },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (highlighted) MaterialTheme.colorScheme.primary else OledColors.TextPrimary,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                color = if (highlighted) MaterialTheme.colorScheme.primary else OledColors.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun ReaderToggleLine(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = OledColors.TextPrimary, fontSize = 13.sp)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
