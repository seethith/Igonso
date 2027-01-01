package com.igonso.app.ui.screens.reader

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.igonso.app.data.IgonsoUiPrefs
import com.igonso.app.data.PageBookmark
import com.igonso.app.ui.components.HitonseeBorderlessFilterTab
import com.igonso.app.ui.components.HitonseeBottomSheet
import com.igonso.app.ui.components.HitonseeDivider
import com.igonso.app.ui.components.igonsoTextFieldColors
import com.igonso.app.ui.components.rememberFavoritePulse
import com.igonso.app.ui.interaction.SilkFeatheredGradients
import com.igonso.app.ui.screens.EhAsyncBitmapImage
import com.igonso.app.ui.screens.GalleryListSessionRegistry
import com.igonso.app.ui.screens.ImageLookupRequestPayload
import com.igonso.app.ui.theme.OledColors
import com.igonso.app.ui.viewmodel.IgonsoController
import com.igonso.app.ui.viewmodel.ReaderMode
import com.igonso.app.ui.viewmodel.ReaderUiState
import com.igonso.eh.model.FavoriteFolder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val ReaderHudContentColor = Color.White.copy(alpha = 0.90f)
private val ReaderHudSecondaryColor = Color.White.copy(alpha = 0.60f)
private val ReaderHudLightContentColor = Color(0xFF1A1C22).copy(alpha = 0.86f)
private val ReaderHudLightSecondaryColor = Color(0xFF1A1C22).copy(alpha = 0.50f)

private val ReaderHudTextStyle = TextStyle(
    fontSize = 11.sp,
    lineHeight = 14.sp,
    fontWeight = FontWeight.Medium,
    fontFeatureSettings = "tnum",
    shadow = Shadow(
        color = Color.Black.copy(alpha = 0.88f),
        offset = Offset(0f, 1f),
        blurRadius = 4f,
    ),
)

private val ReaderHudLightTextStyle = TextStyle(
    fontSize = 11.sp,
    lineHeight = 14.sp,
    fontWeight = FontWeight.Medium,
    fontFeatureSettings = "tnum",
    shadow = Shadow(
        color = Color.White.copy(alpha = 0.92f),
        offset = Offset(0f, 0.5f),
        blurRadius = 3f,
    ),
)

@Immutable
private data class ReaderSystemStatus(
    val timeText: String,
    val batteryPercent: Int?,
    val isCharging: Boolean,
)

private fun formatCurrentTime(): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

private fun extractBatteryStatus(intent: Intent?): Pair<Int?, Boolean> {
    if (intent == null) return null to false
    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
    val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
    val percent = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else null
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
        (status == BatteryManager.BATTERY_STATUS_FULL && plugged != 0)
    return percent to charging
}

/** 1:1 Hitonsee event-driven system time + battery BroadcastReceiver (zero 15s polling loop!). */
@Composable
private fun rememberReaderSystemStatus(): ReaderSystemStatus {
    val context = LocalContext.current
    var status by remember(context) {
        val sticky = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val (pct, charging) = extractBatteryStatus(sticky)
        mutableStateOf(ReaderSystemStatus(formatCurrentTime(), pct, charging))
    }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_TIME_TICK,
                    Intent.ACTION_TIME_CHANGED,
                    Intent.ACTION_TIMEZONE_CHANGED,
                    -> status = status.copy(timeText = formatCurrentTime())

                    Intent.ACTION_BATTERY_CHANGED -> {
                        val (pct, charging) = extractBatteryStatus(intent)
                        status = status.copy(batteryPercent = pct, isCharging = charging)
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        val sticky = runCatching { context.registerReceiver(receiver, filter) }.getOrNull()
        if (sticky != null && sticky.action == Intent.ACTION_BATTERY_CHANGED) {
            val (pct, charging) = extractBatteryStatus(sticky)
            status = status.copy(timeText = formatCurrentTime(), batteryPercent = pct, isCharging = charging)
        }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return status
}

/**
 * 1:1 Hitonsee `ReaderMiniStatusOverlay`:
 * - ZERO bottom edge progress bar, ZERO dark box, ZERO border!
 * - Auto dark-text + white-shadow on pure-white background (`isLightBackground`)
 * - Top-Right: `HH:mm  92%` (green when charging, red when <=15%)
 * - Bottom-Left: `widthIn(max = maxWidth * 0.5f)` title with ellipsis + never-ellipsized `P/Total`
 */
@Composable
internal fun BoxScope.ReaderCornerMiniHud(
    visible: Boolean,
    state: ReaderUiState,
    uiPrefs: IgonsoUiPrefs,
    totalPages: Int,
    isLightBackground: Boolean,
) {
    if (totalPages <= 0) return
    val systemStatus = rememberReaderSystemStatus()
    val hudStyle = if (isLightBackground) ReaderHudLightTextStyle else ReaderHudTextStyle
    val primaryColor = if (isLightBackground) ReaderHudLightContentColor else ReaderHudContentColor
    val secondaryColor = if (isLightBackground) ReaderHudLightSecondaryColor else ReaderHudSecondaryColor
    val chargingColor = if (isLightBackground) Color(0xFF1F7A38) else Color(0xFF9BE7A8)
    val lowBatteryColor = if (isLightBackground) Color(0xFFC62828) else Color(0xFFFF8A80)
    val batteryText = systemStatus.batteryPercent?.let { pct ->
        if (systemStatus.isCharging) "⚡$pct%" else "$pct%"
    }.orEmpty()

    val pagePart = "${state.currentPage.coerceIn(1, totalPages)}/$totalPages"

    AnimatedVisibility(
        visible = visible,
        modifier = Modifier.fillMaxSize(),
        enter = fadeIn(animationSpec = tween(durationMillis = 210, delayMillis = 60)),
        exit = fadeOut(animationSpec = tween(durationMillis = 90)),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
        ) {
            // Top-Right: Shadow-only Time + Battery tucked cleanly at the very top (1:1 Hitonsee, no statusBarsPadding!)
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 6.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = systemStatus.timeText,
                    style = hudStyle,
                    color = primaryColor,
                    maxLines = 1,
                )
                if (batteryText.isNotEmpty()) {
                    Text(
                        text = batteryText,
                        style = hudStyle,
                        color = when {
                            systemStatus.isCharging -> chargingColor
                            (systemStatus.batteryPercent ?: 100) <= 15 -> lowBatteryColor
                            else -> primaryColor
                        },
                        maxLines = 1,
                    )
                }
            }

            // Bottom-Left: Pure minimal page counter only (no manga title clutter!)
            Text(
                text = pagePart,
                style = hudStyle,
                color = primaryColor,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .navigationBarsPadding()
                    .padding(bottom = 8.dp, start = 2.dp),
            )
        }
    }
}

/**
 * 1:1 Hitonsee Pure-Black Feathered `ReaderTopBar`:
 * - Spring slide-in (`dampingRatio = 0.88f, stiffness = 540f`) + crisp `175ms` exit
 * - Left: Back + Title / Subtitle
 * - Right: 2 naked icons: Favorite (click toggle + long-press 10-folder picker!) + Download
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BoxScope.ReaderTopGlassHud(
    state: ReaderUiState,
    uiPrefs: IgonsoUiPrefs,
    totalPages: Int,
    isLoggedIn: Boolean,
    isDownloaded: Boolean,
    onBack: () -> Unit,
    onClickFavorite: () -> Unit,
    onLongClickFavorite: () -> Unit,
    onDownloadGallery: () -> Unit,
) {
    val favPulse = rememberFavoritePulse()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val opticalSlidePx = with(density) { 8.dp.roundToPx() }
    val topFeather = remember { SilkFeatheredGradients.readerTopSilkFeather() }

    AnimatedVisibility(
        visible = state.showHud,
        enter = slideInVertically(
            initialOffsetY = { -opticalSlidePx },
            animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing),
        ) + fadeIn(tween(180, easing = FastOutSlowInEasing)),
        exit = slideOutVertically(
            targetOffsetY = { -opticalSlidePx },
            animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
        ) + fadeOut(tween(140, easing = FastOutSlowInEasing)),
        modifier = Modifier.align(Alignment.TopCenter),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(topFeather)
                .statusBarsPadding()
                .displayCutoutPadding()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(horizontal = 6.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回",
                        tint = Color.White.copy(alpha = 0.92f),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = state.title.ifBlank { "阅读" },
                        color = Color.White.copy(alpha = 0.95f),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val res = state.currentPageState.result
                    if (uiPrefs.showReaderTelemetry && res != null) {
                        val isOrigin = state.currentPageState.isOriginQuality
                        val telemetry = "${if (isOrigin) "原图" else if (res.fromDiskCache) "DISK" else if (res.resolvedViaShowpage) "JSON" else "HTML"} · ${res.totalMs}ms · ${res.hathNode.substringBefore(".hath.network")}"
                        Text(
                            text = telemetry,
                            color = Color.White.copy(alpha = 0.56f),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (!state.isOfflineSession) {
                    val isFav = state.favoriteSlot != null
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .combinedClickable(
                                role = Role.Button,
                                onClick = {
                                    if (isLoggedIn && !isFav) favPulse.trigger()
                                    onClickFavorite()
                                },
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onLongClickFavorite()
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        val halo = favPulse.haloProgress
                        if (halo > 0f) {
                            Canvas(Modifier.size(28.dp)) {
                                drawCircle(
                                    color = OledColors.Danger.copy(alpha = (1f - halo) * 0.7f),
                                    radius = size.minDimension * (0.4f + halo * 0.7f),
                                    style = Stroke(width = 1.5.dp.toPx()),
                                )
                            }
                        }
                        Icon(
                            imageVector = if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = if (isFav) "已收藏" else "收藏",
                            tint = if (isFav) OledColors.Danger else Color.White.copy(alpha = 0.86f),
                            modifier = Modifier
                                .size(22.dp)
                                .graphicsLayer {
                                    scaleX = favPulse.scale
                                    scaleY = favPulse.scale
                                },
                        )
                    }
                    IconButton(onClick = onDownloadGallery, modifier = Modifier.size(44.dp)) {
                        Icon(
                            imageVector = if (isDownloaded) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                            contentDescription = if (isDownloaded) "已离线下载" else "下载",
                            tint = if (isDownloaded) OledColors.Success else Color.White.copy(alpha = 0.86f),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * 1:1 Hitonsee Pure-Black Feathered `ToolsBar`:
 * - Spring slide-in (`dampingRatio = 0.88f, stiffness = 540f`) + crisp `175ms` exit
 * - Finger-tracking tilted `6dp` floating page bubble (`rotationZ = ±5°`) while scrubbing
 * - Optional `"还原页面缩放"` button right above the progress bar when zoomed
 * - Expandable `8dp` Auto-Read speed bar (`Play/Pause + 速度 N + Slider + Close`)
 * - Single-gesture live-scrub `PageProgressBar` (6dp track + 10dp thumb + 3dp white dot + haptic tick, supports RTL!)
 * - Ultra-clean 3 pure naked icon row (NO text labels): `页码目录(缩略图总览)` / `自动阅读` / `阅读设置`
 */
@Composable
internal fun BoxScope.ReaderBottomScrubberHud(
    state: ReaderUiState,
    uiPrefs: IgonsoUiPrefs,
    totalPages: Int,
    autoReadActive: Boolean,
    showAutoReadBar: Boolean,
    showResetZoom: Boolean,
    onPageSelectedLive: (Int) -> Unit,
    onResetZoom: () -> Unit,
    onOpenThumbnails: () -> Unit,
    onToggleAutoReadBar: () -> Unit,
    onToggleAutoReadRunning: () -> Unit,
    onAutoScrollSpeedChange: (Int) -> Unit,
    onCloseAutoReadBar: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val isRtl = state.mode.isRtl
    val safePage = state.currentPage.coerceIn(1, totalPages.coerceAtLeast(1))

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    var prevScrubFraction by remember { mutableFloatStateOf(0f) }
    var containerWidthPx by remember { mutableIntStateOf(0) }
    var bubbleWidthPx by remember { mutableIntStateOf(0) }
    val rawTilt = if (isScrubbing) ((scrubFraction - prevScrubFraction) * 180f).coerceIn(-5f, 5f) else 0f
    val bubbleTilt by animateFloatAsState(
        targetValue = rawTilt,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f),
        label = "reader-scrub-bubble-tilt",
    )

    val density = LocalDensity.current
    val opticalSlidePx = with(density) { 8.dp.roundToPx() }
    val trackSideInsetPx = with(density) { 28.dp.toPx() }
    val bottomFeather = remember { SilkFeatheredGradients.readerBottomSilkFeather() }

    AnimatedVisibility(
        visible = state.showHud,
        enter = slideInVertically(
            initialOffsetY = { opticalSlidePx },
            animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing),
        ) + fadeIn(tween(180, easing = FastOutSlowInEasing)),
        exit = slideOutVertically(
            targetOffsetY = { opticalSlidePx },
            animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
        ) + fadeOut(tween(140, easing = FastOutSlowInEasing)),
        modifier = Modifier.align(Alignment.BottomCenter),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Finger-tracking tilted 6dp floating page indicator bubble (aligned to centered track)
            Box(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .onSizeChanged { containerWidthPx = it.width },
            ) {
                val targetBubbleOffsetX = if (containerWidthPx > 0 && bubbleWidthPx > 0) {
                    val usable = (containerWidthPx - trackSideInsetPx * 2f).coerceAtLeast(1f)
                    val center = trackSideInsetPx + usable * scrubFraction.coerceIn(0f, 1f)
                    (center - bubbleWidthPx / 2f)
                        .coerceIn(0f, (containerWidthPx - bubbleWidthPx).coerceAtLeast(0).toFloat())
                } else 0f
                val smoothBubbleOffsetX by animateFloatAsState(
                    targetValue = targetBubbleOffsetX,
                    animationSpec = spring(dampingRatio = 0.82f, stiffness = 700f),
                    label = "reader-scrub-bubble-x",
                )
                androidx.compose.animation.AnimatedVisibility(
                    visible = isScrubbing && totalPages > 0,
                    enter = fadeIn(tween(100, easing = FastOutSlowInEasing)),
                    exit = fadeOut(tween(140)),
                    modifier = Modifier
                        .offset { IntOffset(smoothBubbleOffsetX.roundToInt(), 0) }
                        .graphicsLayer { rotationZ = bubbleTilt }
                        .onSizeChanged { bubbleWidthPx = it.width },
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color(0xEB111216),
                        border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.14f)),
                    ) {
                        Text(
                            text = "$safePage / $totalPages",
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            // Pure-Black Feathered Bottom Control Deck
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(bottomFeather)
                    .navigationBarsPadding()
                    .displayCutoutPadding()
                    .padding(top = 14.dp, bottom = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    // Expandable compact Auto-Read bar (1:1 Hitonsee 8dp dark strip)
                    AnimatedVisibility(
                        visible = showAutoReadBar,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xCC14151A),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                IconButton(
                                    onClick = onToggleAutoReadRunning,
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(
                                        imageVector = if (autoReadActive) Icons.Rounded.PauseCircleOutline else Icons.Rounded.PlayArrow,
                                        contentDescription = if (autoReadActive) "暂停自动阅读" else "开始自动阅读",
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Text(
                                    text = "速度 ${uiPrefs.autoScrollSpeed}",
                                    color = Color.White.copy(alpha = 0.90f),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                                Slider(
                                    value = uiPrefs.autoScrollSpeed.toFloat(),
                                    onValueChange = { onAutoScrollSpeedChange(it.roundToInt().coerceIn(1, 10)) },
                                    valueRange = 1f..10f,
                                    steps = 8,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = onCloseAutoReadBar,
                                    modifier = Modifier.size(30.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "关闭自动阅读面板",
                                        modifier = Modifier.size(18.dp),
                                        tint = Color.White.copy(alpha = 0.62f),
                                    )
                                }
                            }
                        }
                    }

                    if (showResetZoom) {
                        TextButton(
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                            onClick = onResetZoom,
                        ) {
                            Text(
                                text = "还原页面缩放",
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }

                    // 1:1 Hitonsee v1.4.0 Centered & Narrowed Live-Scrub PageProgressBar
                    // (keeps thumb comfortably inset from system left/right edge-back zones!)
                    HitonseeLivePageProgressBar(
                        currentIndex = (safePage - 1).coerceAtLeast(0),
                        pageCount = totalPages,
                        isRtl = isRtl,
                        onPageSelected = { zeroIdx -> onPageSelectedLive(zeroIdx + 1) },
                        onScrubStateChanged = { scrubbing, visualFrac ->
                            isScrubbing = scrubbing
                            if (scrubbing) {
                                prevScrubFraction = scrubFraction
                                scrubFraction = visualFrac
                            }
                        },
                        modifier = Modifier
                            .widthIn(max = 560.dp)
                            .fillMaxWidth()
                            .padding(horizontal = 28.dp),
                    )

                    // 1:1 Hitonsee 3 Pure Naked Icons Row (ZERO text clutter!)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BottomQuickIconAction(
                            icon = Icons.AutoMirrored.Rounded.MenuBook,
                            contentDescription = "页码目录与跳页",
                            onClick = onOpenThumbnails,
                            modifier = Modifier.weight(1f),
                        )
                        BottomQuickIconAction(
                            icon = if (autoReadActive) Icons.Rounded.PauseCircleOutline else Icons.Rounded.PlayCircleOutline,
                            contentDescription = if (autoReadActive) "暂停自动阅读" else "自动阅读",
                            active = autoReadActive || showAutoReadBar,
                            onClick = onToggleAutoReadBar,
                            modifier = Modifier.weight(1f),
                        )
                        BottomQuickIconAction(
                            icon = Icons.Rounded.Tune,
                            contentDescription = "阅读设置",
                            onClick = onOpenSettings,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BottomQuickIconAction(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tint = if (active) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.88f)
    Box(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
    }
}

/** 1:1 Hitonsee single-gesture live-scrub `PageProgressBar` (supports RTL!). */
@Composable
private fun HitonseeLivePageProgressBar(
    currentIndex: Int,
    pageCount: Int,
    isRtl: Boolean,
    onPageSelected: (index: Int) -> Unit,
    onScrubStateChanged: (scrubbing: Boolean, visualFraction: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val trackColor = Color.White.copy(alpha = 0.22f)
    val disabledColor = Color.White.copy(alpha = 0.32f)
    val haptic = LocalHapticFeedback.current
    var size by remember { mutableStateOf(IntSize.Zero) }
    var lastHapticPage by remember { mutableIntStateOf(currentIndex) }

    fun selectFromX(x: Float): Float {
        if (pageCount <= 1 || size.width <= 0) return 0f
        val visualFraction = (x / size.width).coerceIn(0f, 1f)
        val logicalFraction = if (isRtl) 1f - visualFraction else visualFraction
        val target = (logicalFraction * (pageCount - 1)).roundToInt().coerceIn(0, pageCount - 1)
        if (target != lastHapticPage) {
            lastHapticPage = target
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onPageSelected(target)
        }
        return visualFraction
    }

    Box(
        modifier = modifier
            .height(32.dp)
            .onSizeChanged { size = it }
            .pointerInput(pageCount, isRtl, size) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val initialFrac = selectFromX(down.position.x)
                    onScrubStateChanged(true, initialFrac)
                    try {
                        do {
                            val event = awaitPointerEvent()
                            event.changes.forEach { change ->
                                if (change.pressed) {
                                    val frac = selectFromX(change.position.x)
                                    onScrubStateChanged(true, frac)
                                    change.consume()
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    } finally {
                        onScrubStateChanged(false, 0f)
                    }
                }
            },
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val trackHeight = 6.dp.toPx()
            val thumbRadius = 10.dp.toPx()
            val centerY = this.size.height / 2f
            val radius = trackHeight / 2f
            val logicalFraction = if (pageCount <= 1) 0f else {
                (currentIndex.toFloat() / (pageCount - 1).toFloat()).coerceIn(0f, 1f)
            }
            val visualFraction = if (isRtl) 1f - logicalFraction else logicalFraction
            val usableWidth = (this.size.width - thumbRadius * 2f).coerceAtLeast(1f)
            val thumbX = thumbRadius + usableWidth * visualFraction
            val activeColor = if (pageCount > 1) primary else disabledColor

            drawRoundRect(
                color = trackColor,
                topLeft = Offset(0f, centerY - trackHeight / 2f),
                size = Size(this.size.width, trackHeight),
                cornerRadius = CornerRadius(radius, radius),
            )
            if (isRtl) {
                drawRoundRect(
                    color = activeColor,
                    topLeft = Offset(thumbX, centerY - trackHeight / 2f),
                    size = Size((this.size.width - thumbX).coerceAtLeast(0f), trackHeight),
                    cornerRadius = CornerRadius(radius, radius),
                )
            } else {
                drawRoundRect(
                    color = activeColor,
                    topLeft = Offset(0f, centerY - trackHeight / 2f),
                    size = Size(thumbX.coerceAtLeast(0f), trackHeight),
                    cornerRadius = CornerRadius(radius, radius),
                )
            }
            drawCircle(color = activeColor, radius = thumbRadius, center = Offset(thumbX, centerY))
            drawCircle(color = Color.White.copy(alpha = 0.88f), radius = 3.dp.toPx(), center = Offset(thumbX, centerY))
        }
    }
}

/**
 * Gallery Thumbnail Grid & Quick Page Jump Sheet (opened from bottom bar's `MenuBook` icon):
 * - Tab 1: 全本页码缩略图网格 + 底部直输入页码跳页
 * - Tab 2: 本话单页书签（如有）
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderThumbnailGridSheet(
    controller: IgonsoController,
    state: ReaderUiState,
    totalPages: Int,
    galleryBookmarks: List<PageBookmark>,
    onSelectPage: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var activeTab by remember { mutableIntStateOf(0) }
    var pageInput by remember(state.currentPage) { mutableStateOf(state.currentPage.toString()) }
    val tokenMap = remember(state.allPageTokens) { state.allPageTokens.associateBy { it.pageIndex } }
    val pageNumbers = remember(totalPages) { (1..totalPages.coerceAtLeast(1)).toList() }

    HitonseeBottomSheet(
        onDismissRequest = onDismiss,
        scrollable = true,
        maxHeightFraction = 0.78f,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 10.dp, top = 4.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HitonseeBorderlessFilterTab(
                        label = "页码总览 ($totalPages)",
                        selected = activeTab == 0,
                        onClick = { activeTab = 0 },
                    )
                    HitonseeBorderlessFilterTab(
                        label = "本话书签 (${galleryBookmarks.size})",
                        selected = activeTab == 1,
                        onClick = { activeTab = 1 },
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = OledColors.TextSecondary)
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

            if (activeTab == 0) {
                // Quick exact-page jump row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = pageInput,
                        onValueChange = { pageInput = it.filter(Char::isDigit).take(5) },
                        label = { Text("跳转页码 (1-$totalPages)", fontSize = 11.5.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = igonsoTextFieldColors(),
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = {
                            val target = pageInput.toIntOrNull()?.coerceIn(1, totalPages)
                            if (target != null) {
                                onDismiss()
                                onSelectPage(target)
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(48.dp),
                    ) {
                        Text("跳转", fontWeight = FontWeight.SemiBold)
                    }
                }

                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp),
                ) {
                    items(pageNumbers, key = { it }) { p ->
                        val isCurrent = p == state.currentPage
                        val entry = tokenMap[p]
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(0.71f)
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .then(
                                    if (isCurrent) {
                                        Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp))
                                    } else Modifier
                                )
                                .clickable {
                                    onDismiss()
                                    onSelectPage(p)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (entry != null && (entry.previewUrl.isNotBlank() || entry.sprite != null)) {
                                EhAsyncBitmapImage(
                                    engine = controller.engine,
                                    url = entry.previewUrl,
                                    sprite = entry.sprite,
                                    contentDescription = "第 $p 页",
                                    modifier = Modifier.fillMaxSize(),
                                    allowTapRetry = false,
                                )
                            } else {
                                Text(
                                    text = "P$p",
                                    color = if (isCurrent) MaterialTheme.colorScheme.primary else OledColors.TextSecondary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(4.dp)
                                    .background(
                                        if (isCurrent) MaterialTheme.colorScheme.primary else Color(0xA6000000),
                                        RoundedCornerShape(4.dp),
                                    )
                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                            ) {
                                Text(
                                    text = "$p",
                                    color = if (isCurrent) MaterialTheme.colorScheme.onPrimary else Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            } else {
                if (galleryBookmarks.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 36.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("本话还没有单页书签，阅读时长按页面可添加", color = OledColors.TextMuted, fontSize = 12.5.sp)
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        galleryBookmarks.forEach { bm ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onDismiss()
                                        onSelectPage(bm.pageIndex)
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(Icons.Rounded.Bookmark, contentDescription = null, tint = OledColors.Warning, modifier = Modifier.size(18.dp))
                                        Text("第 ${bm.pageIndex} / ${bm.totalPages} 页", color = OledColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                    }
                                    Text("前往", color = MaterialTheme.colorScheme.primary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 10-Folder Cloud Favorite Picker triggered on long-press of ReaderTopBar Favorite icon (1:1 Hitonsee!). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderFavoriteFolderSheet(
    folders: List<FavoriteFolder>,
    currentSlot: Int?,
    onSelectSlot: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    HitonseeBottomSheet(
        onDismissRequest = onDismiss,
        scrollable = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("选择云端收藏夹", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                if (currentSlot != null) {
                    TextButton(onClick = { onSelectSlot(null) }) {
                        Text("取消收藏", color = OledColors.Danger, fontSize = 13.sp)
                    }
                }
            }
            folders.forEach { folder ->
                val selected = currentSlot == folder.slot
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelectSlot(folder.slot) },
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
                        Text(
                            text = folder.name,
                            color = if (selected) MaterialTheme.colorScheme.primary else OledColors.TextPrimary,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            fontSize = 14.sp,
                            modifier = Modifier.weight(1f),
                        )
                        if (folder.count > 0) {
                            Text("${folder.count}", color = OledColors.TextMuted, fontSize = 12.sp)
                        }
                        if (selected) {
                            Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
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
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        title = { Text("取消收藏此画廊？", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = { Text("取消收藏会移除其所在收藏夹分类与备注。", color = OledColors.TextSecondary, fontSize = 13.sp) },
        confirmButton = {
            Button(onClick = onConfirmUnfavorite, shape = RoundedCornerShape(8.dp)) { Text("确认取消") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("保留") }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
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
    onReverseImageSearchSession: (String) -> Unit,
) {
    val ps = state.pages[targetPage]
    val media = ps?.media
    val res = ps?.result
    val isTargetBookmarked = pageBookmarks.any { it.gid == state.gid && it.pageIndex == targetPage }

    HitonseeBottomSheet(
        onDismissRequest = onDismiss,
        scrollable = false,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("第 $targetPage / $totalPages 页", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                if (ps?.isOriginQuality == true) {
                    Text("官方原图 HD", color = OledColors.Success, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            val metaChips = buildList {
                if (media != null && media.sourceWidth > 0) add("${media.sourceWidth}×${media.sourceHeight}")
                if (media != null && media.fileLength > 0L) add("${media.fileLength / 1024} KB")
                if (res != null) {
                    add(res.hathNode.substringBefore(".hath.network"))
                    if (res.throughputKbPerSec > 0) add("${res.throughputKbPerSec} KB/s")
                }
            }
            if (metaChips.isNotEmpty()) {
                Text(
                    text = metaChips.joinToString(" · "),
                    color = OledColors.TextSecondary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReaderContextTile(
                    icon = if (isTargetBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                    label = if (isTargetBookmarked) "取消书签" else "收藏书签",
                    highlighted = isTargetBookmarked,
                    accentColor = OledColors.Warning,
                    modifier = Modifier.weight(1f),
                ) {
                    val added = controller.toggleReaderPageBookmark(targetPage)
                    onDismiss()
                    Toast.makeText(context, if (added) "已加入单页书签 (P$targetPage)" else "已取消该页书签", Toast.LENGTH_SHORT).show()
                }
                ReaderContextTile(
                    icon = Icons.Rounded.Download,
                    label = "保存相册",
                    modifier = Modifier.weight(1f),
                ) {
                    onDismiss()
                    controller.onReaderPageFocused(targetPage)
                    controller.saveCurrentPageToGallery(context) { _, msg ->
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                }
                ReaderContextTile(
                    icon = Icons.Rounded.Share,
                    label = "分享此页",
                    modifier = Modifier.weight(1f),
                ) {
                    onDismiss()
                    controller.onReaderPageFocused(targetPage)
                    controller.shareCurrentPage(context, onBeforeStartActivity = suppressAutoLock) { ok, msg ->
                        if (!ok && msg.isNotBlank()) Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReaderContextTile(
                    icon = Icons.Rounded.ImageSearch,
                    label = "以图搜本",
                    modifier = Modifier.weight(1f),
                ) {
                    onDismiss()
                    Toast.makeText(context, "正在用第 $targetPage 页反查相似画廊...", Toast.LENGTH_SHORT).show()
                    controller.prepareReaderPageReverseSearch(
                        pageIndex = targetPage,
                        onReady = { bytes, name ->
                            val sid = GalleryListSessionRegistry.putImageLookup(
                                ImageLookupRequestPayload(
                                    bytes = bytes,
                                    fileName = name,
                                    useSimilarity = true,
                                    showExpunged = true,
                                )
                            )
                            onReverseImageSearchSession(sid)
                        },
                        onError = { msg -> Toast.makeText(context, msg, Toast.LENGTH_LONG).show() },
                    )
                }
                ReaderContextTile(
                    icon = Icons.Rounded.HighQuality,
                    label = if (ps?.isOriginQuality == true) "已是原图" else "加载原图",
                    highlighted = ps?.isOriginQuality == true,
                    accentColor = OledColors.Success,
                    modifier = Modifier.weight(1f),
                ) {
                    onDismiss()
                    if (!isLoggedIn) {
                        Toast.makeText(context, "加载官方原图需要先登录账号", Toast.LENGTH_SHORT).show()
                        onOpenLogin()
                    } else {
                        Toast.makeText(context, "正在请求第 $targetPage 页官方原图...", Toast.LENGTH_SHORT).show()
                        controller.loadOriginReaderPage(targetPage) { _, msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }
                    }
                }
                ReaderContextTile(
                    icon = Icons.Rounded.Autorenew,
                    label = "nl 换线",
                    modifier = Modifier.weight(1f),
                ) {
                    onDismiss()
                    controller.ensureReaderPageLoaded(targetPage, forceNlReload = true)
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun ReaderContextTile(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (highlighted) accentColor.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 6.dp),
        ) {
            Icon(icon, contentDescription = label, tint = if (highlighted) accentColor else OledColors.TextPrimary, modifier = Modifier.size(20.dp))
            Text(label, color = if (highlighted) accentColor else OledColors.TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}

/**
 * 1:1 Hitonsee Single-Page `ReaderSettingsSheet`:
 * - Clean single scrollable page (ZERO tabs, ZERO cluttered cards!)
 * - Segmented rows for Reading Mode & Screen Orientation
 * - Unified Custom Brightness + Night Dim slider (-75%..100%)
 * - Real color swatches (纯黑 / 深灰 / 纯白)
 * - Switch rows with clear title + muted subtitle (点击翻页 / 音量键翻页 / 显示阅读信息 / 图片间距 / 保持屏幕常亮 / 自动裁白边 / 节点遥测)
 * - Webtoon Width % slider (70%..100%) & Image Prefetch Count slider (关闭 / 1..6 张)
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ReaderSettingsSheet(
    controller: IgonsoController,
    state: ReaderUiState,
    uiPrefs: IgonsoUiPrefs,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val brightnessLabel = when {
        !uiPrefs.readerCustomBrightnessEnabled -> "跟随系统"
        uiPrefs.readerBrightnessLevel < 0 -> "夜间压暗 ${-uiPrefs.readerBrightnessLevel}%"
        uiPrefs.readerBrightnessLevel == 0 -> "系统最低"
        else -> "亮度 ${uiPrefs.readerBrightnessLevel}%"
    }

    HitonseeBottomSheet(
        onDismissRequest = onDismiss,
        scrollable = true,
        maxHeightFraction = 0.84f,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 10.dp, top = 4.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "阅读设置",
                    color = OledColors.TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭阅读设置", tint = OledColors.TextSecondary)
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // 1. 阅读模式（1:1 Hitonsee 3格主模式 + E站双页模式补充行）
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("阅读模式", color = OledColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    ReaderSegmentedButtonRow(
                        options = listOf(
                            ReaderMode.WEBTOON to "条漫",
                            ReaderMode.PAGER_RTL to "日漫右→左",
                            ReaderMode.PAGER_LTR to "页漫左→右",
                        ),
                        selected = state.mode,
                        onSelect = { controller.setReaderMode(it) },
                    )
                    ReaderSegmentedButtonRow(
                        options = listOf(
                            ReaderMode.DOUBLE_RTL to "双页日漫右→左",
                            ReaderMode.DOUBLE_LTR to "双页左→右",
                        ),
                        selected = state.mode,
                        onSelect = { controller.setReaderMode(it) },
                    )
                    if (state.mode.isDoublePage) {
                        ReaderSettingSwitchRow(
                            title = "封面单独显示",
                            subtitle = "双页模式下将第 1 页封面单独展示",
                            checked = uiPrefs.doublePageCoverOffset,
                            onCheckedChange = { controller.updateUiPrefs(uiPrefs.copy(doublePageCoverOffset = it)) },
                        )
                    }
                }

                // 2. 屏幕方向（自动 / 竖屏 / 横屏）
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("屏幕方向", color = OledColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    ReaderSegmentedButtonRow(
                        options = listOf(
                            "AUTO" to "自动",
                            "PORTRAIT" to "竖屏",
                            "LANDSCAPE" to "横屏",
                        ),
                        selected = uiPrefs.orientationLock,
                        onSelect = { controller.updateUiPrefs(uiPrefs.copy(orientationLock = it)) },
                    )
                }

                HitonseeDivider()

                // 3. 自定义亮度 + 夜间压暗一体化滑块 (1:1 Hitonsee -75..100!)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Brightness6,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text("自定义亮度", color = OledColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text(brightnessLabel, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                        Switch(
                            checked = uiPrefs.readerCustomBrightnessEnabled,
                            onCheckedChange = { enabled ->
                                controller.updateUiPrefs(uiPrefs.copy(readerCustomBrightnessEnabled = enabled))
                            },
                        )
                    }
                    if (uiPrefs.readerCustomBrightnessEnabled) {
                        Slider(
                            value = uiPrefs.readerBrightnessLevel.toFloat(),
                            onValueChange = {
                                controller.updateUiPrefs(
                                    uiPrefs.copy(
                                        readerCustomBrightnessEnabled = true,
                                        readerBrightnessLevel = it.roundToInt().coerceIn(-75, 100),
                                    )
                                )
                            },
                            valueRange = -75f..100f,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("夜间压暗", fontSize = 11.sp, color = OledColors.TextSecondary)
                            Text("最亮", fontSize = 11.sp, color = OledColors.TextSecondary)
                        }
                    }
                }

                HitonseeDivider()

                // 4. 背景颜色（1:1 Hitonsee 纯黑 / 深灰 / 纯白）
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("背景颜色", color = OledColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ReaderBackgroundSwatch(
                            label = "纯黑",
                            swatchColor = Color.Black,
                            labelOnLight = false,
                            selected = uiPrefs.readerBgMode == "BLACK",
                            onClick = { controller.updateUiPrefs(uiPrefs.copy(readerBgMode = "BLACK")) },
                        )
                        ReaderBackgroundSwatch(
                            label = "深灰",
                            swatchColor = Color(0xFF23262E),
                            labelOnLight = false,
                            selected = uiPrefs.readerBgMode == "DARK_GRAY",
                            onClick = { controller.updateUiPrefs(uiPrefs.copy(readerBgMode = "DARK_GRAY")) },
                        )
                        ReaderBackgroundSwatch(
                            label = "纯白",
                            swatchColor = Color(0xFFF5F5F5),
                            labelOnLight = true,
                            selected = uiPrefs.readerBgMode == "WHITE",
                            onClick = { controller.updateUiPrefs(uiPrefs.copy(readerBgMode = "WHITE")) },
                        )
                    }
                }

                HitonseeDivider()

                // 5. 高频阅读开关组（1:1 Hitonsee 带主标题 + 副说明）
                ReaderSettingSwitchRow(
                    title = "点击翻页",
                    subtitle = "关闭后单击屏幕任意位置仅呼出/隐藏菜单",
                    checked = uiPrefs.tapToTurn,
                    onCheckedChange = { controller.updateUiPrefs(uiPrefs.copy(tapToTurn = it)) },
                )
                ReaderSettingSwitchRow(
                    title = "音量键翻页",
                    subtitle = "音量下键下一页，音量上键上一页",
                    checked = uiPrefs.volumeKeyPaging,
                    onCheckedChange = { controller.updateUiPrefs(uiPrefs.copy(volumeKeyPaging = it)) },
                )
                if (uiPrefs.volumeKeyPaging) {
                    ReaderSettingSwitchRow(
                        title = "音量键方向反转",
                        subtitle = "改为音量上键下一页，音量下键上一页",
                        checked = uiPrefs.volumeKeyInvert,
                        onCheckedChange = { controller.updateUiPrefs(uiPrefs.copy(volumeKeyInvert = it)) },
                    )
                }
                ReaderSettingSwitchRow(
                    title = "宽图自动拆双页",
                    subtitle = "单页/条漫模式下将横向双页扫描图自动拆为左右两半页",
                    checked = uiPrefs.readerSplitWidePages,
                    onCheckedChange = { controller.updateUiPrefs(uiPrefs.copy(readerSplitWidePages = it)) },
                )
                ReaderSettingSwitchRow(
                    title = "显示阅读信息",
                    subtitle = "阅读时在边角显示标题页码、时间与电量",
                    checked = uiPrefs.showCornerHud,
                    onCheckedChange = { controller.updateUiPrefs(uiPrefs.copy(showCornerHud = it)) },
                )
                ReaderSettingSwitchRow(
                    title = "图片间距",
                    subtitle = "条漫模式下在页与页之间保留细微间隔",
                    checked = uiPrefs.readerShowPageGap,
                    onCheckedChange = { controller.updateUiPrefs(uiPrefs.copy(readerShowPageGap = it)) },
                )
                ReaderSettingSwitchRow(
                    title = "保持屏幕常亮",
                    subtitle = "停留阅读时不自动息屏",
                    checked = uiPrefs.keepScreenOn,
                    onCheckedChange = { controller.updateUiPrefs(uiPrefs.copy(keepScreenOn = it)) },
                )
                ReaderSettingSwitchRow(
                    title = "自动裁掉扫描白边",
                    subtitle = "自动检测并裁切漫画页面四周空白边缘",
                    checked = uiPrefs.autoCropMargins,
                    onCheckedChange = { controller.updateUiPrefs(uiPrefs.copy(autoCropMargins = it)) },
                )
                ReaderSettingSwitchRow(
                    title = "显示 H@H 节点遥测",
                    subtitle = "在顶栏显示图片节点名称与加载耗时",
                    checked = uiPrefs.showReaderTelemetry,
                    onCheckedChange = { controller.updateUiPrefs(uiPrefs.copy(showReaderTelemetry = it)) },
                )

                HitonseeDivider()

                // 6. 画面宽度（条漫模式 70%..100%，1:1 Hitonsee!）
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text("画面宽度", color = OledColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text("条漫滚动模式下调整画面占屏宽度", color = OledColors.TextSecondary, fontSize = 12.sp)
                        }
                        Text(
                            text = "${uiPrefs.readerWidthPercent}%",
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Slider(
                        value = uiPrefs.readerWidthPercent.toFloat(),
                        onValueChange = {
                            val snapped = ((it / 5f).roundToInt() * 5).coerceIn(70, 100)
                            if (snapped != uiPrefs.readerWidthPercent) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                controller.updateUiPrefs(uiPrefs.copy(readerWidthPercent = snapped))
                            }
                        },
                        valueRange = 70f..100f,
                        steps = 5,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                HitonseeDivider()

                // 7. 图片预加载张数（0 = 关闭，1..6 张，1:1 Hitonsee!）
                val clampedPrefetch = uiPrefs.readerPrefetchCount.coerceIn(0, 6)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text("图片预加载", color = OledColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text("提前加载后续页数，翻页更流畅", color = OledColors.TextSecondary, fontSize = 12.sp)
                        }
                        Text(
                            text = if (clampedPrefetch == 0) "关闭" else "$clampedPrefetch 张",
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Slider(
                        value = clampedPrefetch.toFloat(),
                        onValueChange = { raw ->
                            val next = raw.roundToInt().coerceIn(0, 6)
                            if (next != clampedPrefetch) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                controller.updateUiPrefs(uiPrefs.copy(readerPrefetchCount = next))
                            }
                        },
                        valueRange = 0f..6f,
                        steps = 5,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun <T> ReaderSegmentedButtonRow(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { (id, text) ->
            val isSelected = id == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                        else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f),
                    )
                    .border(
                        width = if (isSelected) 1.dp else 0.75.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(12.dp),
                    )
                    .clickable { onSelect(id) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = text,
                    fontSize = 12.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else OledColors.TextSecondary,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun ReaderBackgroundSwatch(
    label: String,
    swatchColor: Color,
    labelOnLight: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
    }
    Box(
        modifier = Modifier
            .height(30.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(swatchColor)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(10.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (labelOnLight) Color(0xFF1F2329) else Color(0xFFF0F2F7),
        )
    }
}

@Composable
private fun ReaderSettingSwitchRow(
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
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(text = title, color = OledColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(text = subtitle, color = OledColors.TextSecondary, fontSize = 12.sp)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
