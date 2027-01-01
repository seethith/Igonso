package com.igonso.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ManageSearch
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.igonso.app.LocalRequestNotificationPermission
import com.igonso.app.data.DownloadStatus
import com.igonso.app.ui.components.HitonseeBottomSheet
import com.igonso.app.ui.components.HitonseeDivider
import com.igonso.app.ui.components.HitonseeSectionCard
import com.igonso.app.ui.components.HitonseeTagChip
import com.igonso.app.ui.components.IgonsoShimmerBox
import com.igonso.app.ui.components.igonsoTextFieldColors
import com.igonso.app.ui.components.rememberCoverAmbientPalette
import com.igonso.app.ui.components.rememberFavoritePulse
import com.igonso.app.ui.components.rememberPreviewGridColumns
import com.igonso.app.ui.interaction.DetailCoverOrigin
import com.igonso.app.ui.interaction.DetailDragPose
import com.igonso.app.ui.interaction.HitonseeCoverMotion
import com.igonso.app.ui.interaction.SilkFeatheredGradients
import com.igonso.app.ui.interaction.computeTopPullDetailPose
import com.igonso.app.ui.interaction.lerpRect
import com.igonso.app.ui.interaction.motionEnabled
import com.igonso.app.ui.interaction.shouldDismissTopPull
import com.igonso.app.ui.theme.OledColors
import com.igonso.app.ui.viewmodel.IgonsoController
import com.igonso.eh.model.FavoriteFolder
import com.igonso.eh.model.GalleryDetail
import com.igonso.eh.tags.EhCommentFilter
import com.igonso.eh.tags.EhGalleryFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

private data class TagWikiInspectTarget(
    val namespace: String,
    val rawTag: String,
    val zhName: String,
    val intro: String,
    val queryToken: String,
)

/**
 * Spreads direct children evenly from top to bottom across the available height (matching SpaceBetween),
 * while guaranteeing a minimum 4dp gap if large accessibility font scales exceed the cover height.
 */
private val EvenSpreadWithMinGap = object : Arrangement.Vertical {
    override val spacing = 4.dp
    override fun Density.arrange(totalSize: Int, sizes: IntArray, outPositions: IntArray) {
        if (sizes.isEmpty()) return
        if (sizes.size == 1) {
            outPositions[0] = 0
            return
        }
        val minGapPx = 4.dp.roundToPx()
        val contentSum = sizes.sum()
        val extra = (totalSize - contentSum).coerceAtLeast(minGapPx * (sizes.size - 1))
        val step = extra.toFloat() / (sizes.size - 1)
        var y = 0f
        for (i in sizes.indices) {
            outPositions[i] = y.roundToInt()
            y += sizes[i] + step
        }
    }
}

/** Formats E-Hentai sizes like `"362.0 MiB"` / `"1.24 GiB"` into crisp compact `"362 MB"` / `"1.2 GB"`. */
internal fun formatCompactFileSize(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    val match = Regex("""^(\d+(?:\.\d+)?)\s*([KMGTP])i?B$""", RegexOption.IGNORE_CASE).find(trimmed)
        ?: return trimmed
    val num = match.groupValues[1].toDoubleOrNull() ?: return trimmed
    val unit = match.groupValues[2].uppercase() + "B"
    val formattedNum = when {
        num >= 100.0 || num == num.toLong().toDouble() -> num.roundToInt().toString()
        else -> "%.1f".format(num).removeSuffix(".0")
    }
    return "$formattedNum $unit"
}

/**
 * Generates a tiny (~12 KB) pre-blurred atmospheric backdrop off the main thread so DetailScreen
 * renders a soft ambient veil with ZERO per-frame GPU `Modifier.blur()` cost during transitions.
 */
private fun buildSoftBlurredBackdrop(src: Bitmap): Bitmap? {
    if (src.isRecycled || src.width <= 0 || src.height <= 0) return null
    val targetW = 48
    val targetH = ((src.height.toFloat() / src.width.toFloat()) * targetW).roundToInt().coerceIn(32, 96)
    val readableSrc = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
        src.config == Bitmap.Config.HARDWARE
    ) {
        src.copy(Bitmap.Config.ARGB_8888, false) ?: return null
    } else {
        src
    }
    return try {
        val soft = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(soft)
        val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(readableSrc, null, android.graphics.Rect(0, 0, targetW, targetH), paint)
        val pixels = IntArray(targetW * targetH)
        val scratch = IntArray(targetW * targetH)
        soft.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
        val radius = 3
        repeat(2) {
            boxBlurHorizontal(pixels, scratch, targetW, targetH, radius)
            boxBlurVertical(scratch, pixels, targetW, targetH, radius)
        }
        soft.setPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
        soft
    } catch (_: Throwable) {
        null
    } finally {
        if (readableSrc !== src && !readableSrc.isRecycled) {
            readableSrc.recycle()
        }
    }
}

private fun boxBlurHorizontal(src: IntArray, dst: IntArray, width: Int, height: Int, radius: Int) {
    val div = radius * 2 + 1
    for (y in 0 until height) {
        val rowOffset = y * width
        var rSum = 0
        var gSum = 0
        var bSum = 0
        for (i in -radius..radius) {
            val px = src[rowOffset + i.coerceIn(0, width - 1)]
            rSum += (px shr 16) and 0xFF
            gSum += (px shr 8) and 0xFF
            bSum += px and 0xFF
        }
        for (x in 0 until width) {
            dst[rowOffset + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
            val removePx = src[rowOffset + (x - radius).coerceAtLeast(0)]
            val addPx = src[rowOffset + (x + radius + 1).coerceAtMost(width - 1)]
            rSum += ((addPx shr 16) and 0xFF) - ((removePx shr 16) and 0xFF)
            gSum += ((addPx shr 8) and 0xFF) - ((removePx shr 8) and 0xFF)
            bSum += (addPx and 0xFF) - (removePx and 0xFF)
        }
    }
}

private fun boxBlurVertical(src: IntArray, dst: IntArray, width: Int, height: Int, radius: Int) {
    val div = radius * 2 + 1
    for (x in 0 until width) {
        var rSum = 0
        var gSum = 0
        var bSum = 0
        for (i in -radius..radius) {
            val px = src[i.coerceIn(0, height - 1) * width + x]
            rSum += (px shr 16) and 0xFF
            gSum += (px shr 8) and 0xFF
            bSum += px and 0xFF
        }
        for (y in 0 until height) {
            dst[y * width + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
            val removePx = src[(y - radius).coerceAtLeast(0) * width + x]
            val addPx = src[(y + radius + 1).coerceAtMost(height - 1) * width + x]
            rSum += ((addPx shr 16) and 0xFF) - ((removePx shr 16) and 0xFF)
            gSum += ((addPx shr 8) and 0xFF) - ((removePx shr 8) and 0xFF)
            bSum += (addPx and 0xFF) - (removePx and 0xFF)
        }
    }
}

/**
 * Android-ICU-safe core-title extractor for "Similar Galleries":
 * Strips `[...]`, `(...)`, `{...}`, `【...】` bracket metadata without fragile ICU regexes
 * (which throw PatternSyntaxException on unescaped `}` / `]` on Android!).
 */
internal fun buildSimilarGalleryQuery(detail: GalleryDetail): String {
    val raw = detail.title.ifBlank { detail.titleJpn }
    val sb = StringBuilder(raw.length)
    var roundDepth = 0
    var squareDepth = 0
    var curlyDepth = 0
    var cjkDepth = 0
    for (ch in raw) {
        when (ch) {
            '[' -> squareDepth++
            ']' -> if (squareDepth > 0) squareDepth--
            '(' -> roundDepth++
            ')' -> if (roundDepth > 0) roundDepth--
            '{' -> curlyDepth++
            '}' -> if (curlyDepth > 0) curlyDepth--
            '【' -> cjkDepth++
            '】' -> if (cjkDepth > 0) cjkDepth--
            else -> {
                if (roundDepth == 0 && squareDepth == 0 && curlyDepth == 0 && cjkDepth == 0) {
                    if (ch in "|~_/:;!?") sb.append(' ') else sb.append(ch)
                }
            }
        }
    }
    val core = sb.toString()
        .trim()
        .split(' ', '\t', '\n', '\r')
        .filter { it.isNotBlank() }
        .joinToString(" ")
        .take(48)
        .trim()
    if (core.length >= 3) return core
    val artist = detail.tagsByNamespace["artist"]?.firstOrNull()
    if (!artist.isNullOrBlank()) {
        return if (' ' in artist) "artist:\"$artist$\"" else "artist:$artist$"
    }
    return raw.take(32).trim()
}

/**
 * 1:1 Hitonsee ComicDetailScreen twin adapted for E-Hentai/ExHentai:
 * - Pure-black feathered sticky top bar (`54dp`): Back + scrolled title/quick-read CTA + naked Comment/Refresh/Share icons
 * - Subtle blurred cover backdrop fading cleanly into pure #000000
 * - Left 140dp 6dp-radius cover + Right metadata (title, uploader, interactive rating, GID/pages/size, date)
 * - Hitonsee Mid-Screen Golden Thumb Zone (NO floating bottom bar!):
 *   - Resume strip (if progress > 1)
 *   - Row 1 (46dp): `[从头开始]` + `[继续阅读 / 开始阅读]`
 *   - Row 2 (40dp): `[♡ 收藏 (FavoritePulse + long-press 10 folders)]` · `[↓ 下载]` · `[种子]`
 * - Compact flat grouped tags (`6dp` borderless `HitonseeTagChip`, tap search, long-press Tag Wiki/block)
 * - 4-column `#gdt` sprite-sheet preview grid (`6dp` clean thumbnails, auto-load more)
 * - Comment BottomSheet triggered from top-right naked ChatBubble icon
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun DetailScreen(
    controller: IgonsoController,
    gid: Long,
    token: String,
    initialCoverUrl: String = "",
    coverOrigin: DetailCoverOrigin? = null,
    hasLiveUnderlyingLayer: Boolean = false,
    onPullProgressChanged: (Float) -> Unit = {},
    onBack: () -> Unit,
    onOpenGallery: (Long, String, String) -> Unit,
    onStartRead: (GalleryDetail, Int) -> Unit,
    onSearchTag: (String) -> Unit,
    onOpenSearchWithQuery: (String) -> Unit = onSearchTag,
    onOpenLogin: () -> Unit = {},
) {
    val state by controller.detail.collectAsState()
    val favState by controller.favorites.collectAsState()
    val labState by controller.lab.collectAsState()
    val uiPrefs by controller.uiPrefs.collectAsState()
    val downloadTasks by controller.downloadTasks.collectAsState()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val keyboard = LocalSoftwareKeyboardController.current
    val requestNotifPermission = LocalRequestNotificationPermission.current
    val favPulse = rememberFavoritePulse()
    val previewCols = rememberPreviewGridColumns(uiPrefs.gridColumnsDetailPreview)

    var showCommentsSheet by remember(gid) { mutableStateOf(false) }
    var showFavoritePicker by remember(gid) { mutableStateOf(false) }
    var showRatingDialog by remember(gid) { mutableStateOf(false) }
    var showTorrentsSheet by remember(gid) { mutableStateOf(false) }
    var showFullTitleDialog by remember(gid) { mutableStateOf(false) }
    var showMoreMenu by remember(gid) { mutableStateOf(false) }
    var commentDraft by remember(gid) { mutableStateOf("") }
    var showHiddenComments by remember(gid) { mutableStateOf(false) }
    var tagWikiTarget by remember(gid) { mutableStateOf<TagWikiInspectTarget?>(null) }
    val selectedComboTags = remember(gid) { mutableStateListOf<Pair<String, String>>() }

    LaunchedEffect(gid, token) {
        controller.openGalleryDetail(gid, token, fallbackCoverUrl = initialCoverUrl)
    }

    var lastAuthSiteContext by remember(gid) { mutableStateOf(labState.authCookie.memberId to labState.config.site) }
    LaunchedEffect(labState.authCookie.memberId, labState.config.site) {
        val cur = labState.authCookie.memberId to labState.config.site
        if (cur != lastAuthSiteContext) {
            lastAuthSiteContext = cur
            controller.openGalleryDetail(gid, token, fallbackCoverUrl = initialCoverUrl, forceRefresh = true)
        }
    }

    LaunchedEffect(state.actionBanner, state.isOfflineSnapshot) {
        if (state.actionBanner.isNotBlank() && !state.isOfflineSnapshot) {
            delay(3_500L)
            controller.clearDetailActionBanner()
        }
    }

    val matchedDetail = state.detail?.takeIf { it.gid == gid }
    val isCurrentLoading = state.isLoading || (matchedDetail == null && state.error.isBlank()) ||
        (state.requestedGid != 0L && state.requestedGid != gid)
    val currentError = if (state.requestedGid == 0L || state.requestedGid == gid) state.error else ""

    val coverUrl = initialCoverUrl.ifBlank { matchedDetail?.coverUrl.orEmpty() }.ifBlank { state.fallbackCoverUrl }
    val ambient = rememberCoverAmbientPalette(controller.engine, coverUrl)
    val accent = ambient?.accent ?: MaterialTheme.colorScheme.primary
    val onAccent = ambient?.onAccent ?: MaterialTheme.colorScheme.onPrimary
    val glowColor = ambient?.glow ?: MaterialTheme.colorScheme.primary

    val backdropBitmap by produceState<Bitmap?>(initialValue = controller.engine.getCachedCoverBitmap(coverUrl), key1 = coverUrl) {
        if (coverUrl.isBlank()) {
            value = null
            return@produceState
        }
        value = controller.engine.getCachedCoverBitmap(coverUrl) ?: controller.engine.loadCoverOrSprite(coverUrl)
    }
    val blurredBackdropBitmap by produceState<Bitmap?>(initialValue = null, key1 = backdropBitmap) {
        val src = backdropBitmap?.takeIf { !it.isRecycled }
        value = if (src != null) {
            withContext(Dispatchers.Default) { buildSoftBlurredBackdrop(src) }
        } else {
            null
        }
    }

    val statusTopDp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottomDp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    var scrolledPastHeader by remember(gid) { mutableStateOf(false) }

    val bgColor = MaterialTheme.colorScheme.background
    val topBarFeather = remember(bgColor) { SilkFeatheredGradients.topSilkFeather(bgColor) }

    // 1:1 Hitonsee CoverDetailTransition Motion Engine (phone layout):
    // - Hero Cover Flight entrance (250ms CoverEasing) + 105ms-staggered 175ms content glide
    // - Strictly TOP-ONLY Pull-Down dismiss (bottom pull-up is disabled so preview loading never mis-triggers!)
    // - Dual NestedScrollConnection + pointerInput(Initial/Final) + VelocityTracker + damped horizontal follow
    // - Unified CoverEasing exit animation for Pull-Down release, Back button & System Back (zero horizontal jump!)
    val view = LocalView.current
    val density = LocalDensity.current
    val viewConfig = LocalViewConfiguration.current
    val config = LocalConfiguration.current
    val motionScope = rememberCoroutineScope()
    val isPhoneDetail = !(uiPrefs.tabletSplitLayout && config.screenWidthDp >= 600)
    val dragBlocked = showCommentsSheet || showFavoritePicker || showRatingDialog ||
        showTorrentsSheet || showFullTitleDialog || tagWikiTarget != null
    val screenWidthPx = with(density) { config.screenWidthDp.dp.toPx() }.coerceAtLeast(1f)
    val screenHeightPx = with(density) { config.screenHeightDp.dp.toPx() }.coerceAtLeast(1f)
    val dismissThresholdPx = screenHeightPx * HitonseeCoverMotion.DismissThresholdFraction
    val contentSlidePx = with(density) { 12.dp.toPx() }
    val parallaxMaxPx = with(density) { 260.dp.toPx() }

    var entered by rememberSaveable(gid) { mutableStateOf(false) }
    val coverProgress = remember(gid) { Animatable(if (entered || !motionEnabled()) 1f else 0f) }
    val contentProgress = remember(gid) { Animatable(if (entered || !motionEnabled()) 1f else 0f) }
    var rootWindowPos by remember(gid) { mutableStateOf(Offset.Zero) }
    var destCoverRectInRoot by remember(gid) { mutableStateOf<Rect?>(null) }

    var dragPose by remember(gid) { mutableStateOf(DetailDragPose()) }
    var isDragging by remember(gid) { mutableStateOf(false) }
    var isExiting by remember(gid) { mutableStateOf(false) }
    var exitStartPose by remember(gid) { mutableStateOf(DetailDragPose()) }
    val dragState = remember(gid) {
        object {
            var rawOffset = Offset.Zero
            var crossedThreshold = false
            var touchDown = false
            var touchHorizontal = false
            var touchOwned = false
            var touchTravelled = Offset.Zero
            var settleJob: Job? = null
        }
    }

    LaunchedEffect(gid) {
        if (!entered) {
            entered = true
            if (motionEnabled()) {
                coroutineScope {
                    launch {
                        coverProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(
                                durationMillis = HitonseeCoverMotion.CoverEnterMillis,
                                easing = HitonseeCoverMotion.CoverEasing,
                            ),
                        )
                    }
                    launch {
                        delay(HitonseeCoverMotion.ContentDelayMillis)
                        contentProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(
                                durationMillis = HitonseeCoverMotion.ContentEnterMillis,
                                easing = HitonseeCoverMotion.CoverEasing,
                            ),
                        )
                    }
                }
            } else {
                coverProgress.snapTo(1f)
                contentProgress.snapTo(1f)
            }
        }
    }

    fun applyTopPullOffset(nextOffset: Offset) {
        val clamped = Offset(nextOffset.x, nextOffset.y.coerceAtLeast(0f))
        dragState.rawOffset = clamped
        dragPose = computeTopPullDetailPose(clamped, screenHeightPx)
        val nowCrossed = clamped.y >= dismissThresholdPx
        if (nowCrossed != dragState.crossedThreshold) {
            dragState.crossedThreshold = nowCrossed
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    fun animateDragBackToRest() {
        isDragging = false
        dragState.rawOffset = Offset.Zero
        dragState.crossedThreshold = false
        val start = dragPose
        if (start == DetailDragPose()) return
        dragState.settleJob?.cancel()
        dragState.settleJob = motionScope.launch {
            if (motionEnabled()) {
                val frac = Animatable(0f)
                frac.animateTo(1f, spring(dampingRatio = 0.80f, stiffness = 520f)) {
                    dragPose = start.interpolate(DetailDragPose(), value)
                }
            }
            dragPose = DetailDragPose()
        }
    }

    fun commitHitonseeExit() {
        if (isExiting) return
        keyboard?.hide()
        isExiting = true
        isDragging = false
        dragState.crossedThreshold = false
        dragState.settleJob?.cancel()
        exitStartPose = dragPose
        if (!motionEnabled()) {
            onPullProgressChanged(0f)
            onBack()
            return
        }
        val draggedAlready = exitStartPose.scale < 0.96f
        val fadeMs = if (draggedAlready) 52 else 110
        motionScope.launch {
            val startContent = contentProgress.value
            if (startContent > 0f) {
                contentProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(
                        durationMillis = (fadeMs * startContent).roundToInt().coerceAtLeast(16),
                        easing = LinearEasing,
                    ),
                )
            }
            val startCover = coverProgress.value
            if (startCover > 0f) {
                coverProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(
                        durationMillis = (HitonseeCoverMotion.CoverExitMillis * startCover).roundToInt().coerceAtLeast(60),
                        easing = HitonseeCoverMotion.CoverEasing,
                    ),
                )
            }
            onPullProgressChanged(0f)
            onBack()
        }
    }

    fun releaseTopPull(velocityY: Float) {
        if (!isDragging) return
        val distY = dragState.rawOffset.y
        isDragging = false
        dragState.crossedThreshold = false
        if (!dragBlocked && shouldDismissTopPull(distY, velocityY, screenHeightPx, density.density)) {
            commitHitonseeExit()
        } else {
            animateDragBackToRest()
        }
    }

    BackHandler(enabled = !dragBlocked && !isExiting) {
        commitHitonseeExit()
    }

    val pullDismissNestedScroll = remember(gid, isPhoneDetail, dragBlocked, dismissThresholdPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!isPhoneDetail || !isDragging || source != NestedScrollSource.UserInput || isExiting) {
                    return Offset.Zero
                }
                val nextY = (dragState.rawOffset.y + available.y).coerceAtLeast(0f)
                if (nextY <= 0.5f && available.y < 0f) {
                    // User pushed back up to resting top edge: cleanly hand scroll back to grid
                    val consumedY = -dragState.rawOffset.y
                    isDragging = false
                    dragState.rawOffset = Offset.Zero
                    dragState.crossedThreshold = false
                    dragPose = DetailDragPose()
                    return Offset(0f, consumedY)
                }
                applyTopPullOffset(Offset(dragState.rawOffset.x, nextY))
                return Offset(0f, available.y)
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                // STRICT TOP-ONLY PULL DOWN: available.y MUST be strictly positive (> 0.5f)!
                // Pulling UP at the bottom (available.y < 0) NEVER triggers dismiss.
                if (!isPhoneDetail ||
                    source != NestedScrollSource.UserInput ||
                    !dragState.touchDown ||
                    dragState.touchHorizontal ||
                    dragBlocked ||
                    isExiting ||
                    available.y <= 0.5f ||
                    dragState.touchTravelled.y <= viewConfig.touchSlop
                ) {
                    return Offset.Zero
                }
                if (!isDragging) {
                    dragState.settleJob?.cancel()
                    isDragging = true
                    dragState.rawOffset = Offset.Zero
                    dragState.crossedThreshold = false
                }
                dragState.touchOwned = true
                applyTopPullOffset(Offset(dragState.rawOffset.x, dragState.rawOffset.y + available.y))
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                return if (dragState.touchOwned || isDragging) Velocity(0f, available.y) else Velocity.Zero
            }
        }
    }

    val topPullGestureModifier = if (!isPhoneDetail) {
        Modifier
    } else {
        Modifier
            .nestedScroll(pullDismissNestedScroll)
            .pointerInput(gid, dragBlocked, screenHeightPx) {
                val slop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val first = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    dragState.touchDown = true
                    dragState.touchHorizontal = false
                    dragState.touchOwned = false
                    dragState.touchTravelled = Offset.Zero
                    val tracker = VelocityTracker().apply { addPosition(first.uptimeMillis, first.position) }
                    var previous = first.position
                    var completed = false
                    var owned = false
                    try {
                        do {
                            val initial = awaitPointerEvent(PointerEventPass.Initial)
                            val change = initial.changes.firstOrNull { it.id == first.id } ?: break
                            val delta = change.position - previous
                            previous = change.position
                            tracker.addPosition(change.uptimeMillis, change.position)
                            dragState.touchTravelled = change.position - first.position
                            if (initial.changes.count { it.pressed } > 1) {
                                owned = owned || isDragging
                                animateDragBackToRest()
                                dragState.touchHorizontal = true
                            }
                            if (!isDragging && !dragState.touchOwned &&
                                abs(dragState.touchTravelled.x) > slop &&
                                abs(dragState.touchTravelled.x) > abs(dragState.touchTravelled.y)
                            ) {
                                dragState.touchHorizontal = true
                            }
                            val poseBefore = dragPose
                            val wasDragging = isDragging
                            val final = awaitPointerEvent(PointerEventPass.Final)
                            if (!dragState.touchHorizontal &&
                                !dragBlocked &&
                                !isExiting &&
                                change.pressed &&
                                !change.isConsumed &&
                                dragState.touchTravelled.y > slop &&
                                (isDragging || dragState.touchTravelled.y > abs(dragState.touchTravelled.x))
                            ) {
                                if (isDragging) {
                                    // Hitonsee damped horizontal follow so the sheet glides naturally with the thumb
                                    if (poseBefore == dragPose) {
                                        applyTopPullOffset(
                                            Offset(
                                                dragState.rawOffset.x + delta.x * 0.42f,
                                                dragState.rawOffset.y + delta.y,
                                            ),
                                        )
                                    } else if (abs(delta.x) > 0.1f) {
                                        applyTopPullOffset(
                                            Offset(
                                                dragState.rawOffset.x + delta.x * 0.34f,
                                                dragState.rawOffset.y,
                                            ),
                                        )
                                    }
                                    change.consume()
                                    owned = true
                                } else if (delta.y > 0f) {
                                    // Begin top-pull from non-scrollable header / top bar directly
                                    dragState.settleJob?.cancel()
                                    isDragging = true
                                    dragState.rawOffset = Offset.Zero
                                    dragState.crossedThreshold = false
                                    change.consume()
                                    owned = true
                                }
                            }
                            if (!wasDragging && isDragging) {
                                tracker.resetTracking()
                                tracker.addPosition(change.uptimeMillis, change.position)
                                dragState.touchOwned = true
                            }
                            if ((owned || dragState.touchOwned) && dragState.touchHorizontal) {
                                final.changes.forEach { it.consume() }
                            }
                            if (final.changes.none { it.pressed }) {
                                completed = true
                                releaseTopPull(tracker.calculateVelocity().y)
                            }
                        } while (final.changes.any { it.pressed })
                    } finally {
                        dragState.touchDown = false
                        if (!completed && isDragging) {
                            animateDragBackToRest()
                        }
                    }
                }
            }
    }

    val cProg = coverProgress.value.coerceIn(0f, 1f)
    val contentProg = contentProgress.value.coerceIn(0f, 1f)
    val dragFraction = ((1f - dragPose.scale) / 0.30f).coerceIn(0f, 1f)
    val morphCornerDp = if (cProg >= 0.999f) (28f * dragFraction).dp else (28f * dragFraction * cProg).dp
    val effectiveScale = if (isExiting) {
        exitStartPose.scale * (0.88f + 0.12f * cProg)
    } else {
        dragPose.scale
    }
    val effectiveDimAlpha = if (isExiting) {
        exitStartPose.dim * cProg
    } else if (cProg < 0.999f) {
        cProg
    } else {
        dragPose.dim
    }
    val underlyingBreath = if (isExiting) {
        // Smoothly finish underlying MainTabs breathing -> 1.00 as Detail exits
        1f - (1f - ((1f - exitStartPose.scale) / 0.30f).coerceIn(0f, 1f)) * cProg
    } else if (cProg < 0.999f) {
        1f - cProg
    } else {
        dragFraction
    }
    val showFlyingCover = (cProg < 0.999f || isExiting) &&
        coverOrigin != null &&
        destCoverRectInRoot != null &&
        backdropBitmap?.takeIf { !it.isRecycled } != null

    SideEffect {
        onPullProgressChanged(underlyingBreath)
    }
    DisposableEffect(gid) {
        onDispose { onPullProgressChanged(0f) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                if (coords.isAttached) rootWindowPos = coords.positionInWindow()
            }
            .background(
                if (hasLiveUnderlyingLayer && (cProg < 0.999f || dragFraction > 0.002f || isExiting)) {
                    Color.Black.copy(alpha = effectiveDimAlpha.coerceIn(0f, 1f))
                } else {
                    bgColor
                },
            ),
    ) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(topPullGestureModifier)
            .graphicsLayer {
                translationX = if (isExiting) exitStartPose.x * cProg else dragPose.x
                translationY = if (isExiting) exitStartPose.y + (1f - cProg) * 48f else dragPose.y
                scaleX = effectiveScale
                scaleY = effectiveScale
                alpha = cProg
                clip = morphCornerDp > 0.25.dp
                shape = if (morphCornerDp > 0.25.dp) RoundedCornerShape(morphCornerDp) else RoundedCornerShape(0.dp)
            }
            .background(bgColor)
            .imePadding(),
    ) {
        // 1:1 Hitonsee pre-blurred cover atmosphere + warm radial ambient glow (clipped strictly to bounds!)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(360.dp + statusTopDp)
                .clipToBounds(),
        ) {
            val safeBlurred = blurredBackdropBitmap?.takeIf { !it.isRecycled }
            if (safeBlurred != null) {
                val img = remember(safeBlurred) { safeBlurred.asImageBitmap() }
                Image(
                    bitmap = img,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = 0.28f
                        },
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            0.0f to glowColor.copy(alpha = 0.24f),
                            0.52f to glowColor.copy(alpha = 0.08f),
                            1.0f to Color.Transparent,
                            center = Offset(280f, 180f),
                            radius = 960f,
                        ),
                    ),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.00f to Color.Transparent,
                            0.35f to bgColor.copy(alpha = 0.42f),
                            0.68f to bgColor.copy(alpha = 0.82f),
                            0.90f to bgColor.copy(alpha = 0.96f),
                            1.00f to bgColor,
                        ),
                    ),
            )
        }

        when {
            isCurrentLoading -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = statusTopDp + 64.dp, start = 16.dp, end = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
                        val skeletonCoverModifier = Modifier
                            .width(180.dp)
                            .aspectRatio(0.75f)
                            .onGloballyPositioned { coords ->
                                if (coords.isAttached && !isDragging && !isExiting && coords.size.width > 0) {
                                    val tl = coords.positionInWindow() - rootWindowPos
                                    destCoverRectInRoot = Rect(tl, Size(coords.size.width.toFloat(), coords.size.height.toFloat()))
                                }
                            }
                            .graphicsLayer { alpha = if (showFlyingCover) 0f else 1f }
                            .clip(RoundedCornerShape(6.dp))
                        if (coverUrl.isNotBlank()) {
                            EhAsyncBitmapImage(
                                engine = controller.engine,
                                url = coverUrl,
                                contentDescription = null,
                                modifier = skeletonCoverModifier,
                                allowTapRetry = false,
                            )
                        } else {
                            IgonsoShimmerBox(modifier = skeletonCoverModifier)
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .graphicsLayer {
                                    alpha = contentProg
                                    translationX = contentSlidePx * (1f - contentProg)
                                },
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            IgonsoShimmerBox(modifier = Modifier.fillMaxWidth().height(22.dp).clip(RoundedCornerShape(4.dp)))
                            IgonsoShimmerBox(modifier = Modifier.fillMaxWidth(0.72f).height(20.dp).clip(RoundedCornerShape(4.dp)))
                            IgonsoShimmerBox(modifier = Modifier.fillMaxWidth(0.55f).height(16.dp).clip(RoundedCornerShape(4.dp)))
                            IgonsoShimmerBox(modifier = Modifier.fillMaxWidth(0.45f).height(14.dp).clip(RoundedCornerShape(4.dp)))
                            Spacer(Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(14.dp), color = accent)
                                Text("正在解析画廊信息...", color = OledColors.TextSecondary, fontSize = 12.sp)
                            }
                        }
                    }
                    IgonsoShimmerBox(modifier = Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(10.dp)))
                    IgonsoShimmerBox(modifier = Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(10.dp)))
                }
            }
            currentError.isNotBlank() -> {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    CleanEmptyBlock(
                        icon = Icons.Rounded.WarningAmber,
                        title = "画廊信息加载失败",
                        subtitle = currentError,
                        iconTint = OledColors.Danger,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { controller.openGalleryDetail(gid, token, initialCoverUrl, forceRefresh = true) },
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("重试")
                            }
                            if (!labState.authCookie.isLoggedIn) {
                                OutlinedButton(onClick = onOpenLogin, shape = RoundedCornerShape(10.dp)) {
                                    Text("去登录")
                                }
                            }
                        }
                    }
                }
            }
            matchedDetail != null -> {
                val detail = matchedDetail
                val tokens = state.allPageTokens.ifEmpty { detail.pageTokens }
                val translator = controller.engine.tagTranslator
                val gridState = rememberLazyGridState()
                val resumePage = state.savedProgressPage.coerceIn(1, detail.pages.coerceAtLeast(1))
                val hasProgress = resumePage > 1
                val isFav = detail.favoriteSlot != null
                val favColor = detail.favoriteSlot?.let { slot ->
                    Color(FavoriteFolder.DEFAULT_COLORS.getOrElse(slot) { 0xFFE53935 })
                } ?: OledColors.Danger

                LaunchedEffect(gridState) {
                    snapshotFlow { gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 180 }
                        .distinctUntilChanged()
                        .collect { scrolledPastHeader = it }
                }

                val shouldAutoLoadMore by remember(
                    tokens.size,
                    state.hasMorePreviews,
                    state.isLoadingMorePreviews,
                    state.firstSpriteSheetReady,
                    state.previewLoadError,
                ) {
                    derivedStateOf {
                        val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                        val totalItems = gridState.layoutInfo.totalItemsCount
                        state.firstSpriteSheetReady &&
                            state.hasMorePreviews &&
                            !state.isLoadingMorePreviews &&
                            state.previewLoadError.isBlank() &&
                            totalItems > 1 &&
                            lastVisible >= totalItems - 5
                    }
                }
                LaunchedEffect(shouldAutoLoadMore) {
                    if (shouldAutoLoadMore) controller.loadMoreDetailPreviews()
                }

                val useTabletSplit = uiPrefs.tabletSplitLayout && LocalConfiguration.current.screenWidthDp >= 600

                @Composable
                fun DetailMetadataAndTagsColumn() {
                    val coverShape = RoundedCornerShape(6.dp)
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 2.dp)
                                .graphicsLayer {
                                    if (!useTabletSplit && motionEnabled()) {
                                        val scrollPx = if (gridState.firstVisibleItemIndex == 0) {
                                            gridState.firstVisibleItemScrollOffset.toFloat()
                                        } else {
                                            parallaxMaxPx
                                        }
                                        val ratio = (scrollPx / parallaxMaxPx).coerceIn(0f, 1f)
                                        translationY = scrollPx * 0.16f
                                        alpha = 1f - ratio * 0.42f
                                    }
                                },
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            // 1:1 Hitonsee 180dp (3:4) hero cover with ambient drop shadow (tap starts reading)
                            Box(
                                modifier = Modifier
                                    .width(if (useTabletSplit) 156.dp else 180.dp)
                                    .aspectRatio(0.75f)
                                    .onGloballyPositioned { coords ->
                                        if (coords.isAttached && !isDragging && !isExiting && coords.size.width > 0) {
                                            val tl = coords.positionInWindow() - rootWindowPos
                                            destCoverRectInRoot = Rect(tl, Size(coords.size.width.toFloat(), coords.size.height.toFloat()))
                                        }
                                    }
                                    .graphicsLayer { alpha = if (showFlyingCover) 0f else 1f }
                                    .shadow(
                                        elevation = 16.dp,
                                        shape = coverShape,
                                        ambientColor = glowColor.copy(alpha = 0.36f),
                                        spotColor = glowColor.copy(alpha = 0.50f),
                                    )
                                    .clip(coverShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                    .clickable { onStartRead(detail, resumePage) },
                            ) {
                                EhAsyncBitmapImage(
                                    engine = controller.engine,
                                    url = coverUrl,
                                    contentDescription = detail.title,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }

                            // 1:1 Hitonsee Right Metadata Column: evenly distributed top-to-bottom across cover height
                            val coverTargetHeight = if (useTabletSplit) 208.dp else 240.dp
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = coverTargetHeight)
                                    .graphicsLayer {
                                        alpha = contentProg
                                        translationX = contentSlidePx * (1f - contentProg)
                                    },
                                verticalArrangement = EvenSpreadWithMinGap,
                            ) {
                                val displayTitle = detail.titleJpn.ifBlank { detail.title }
                                Text(
                                    text = displayTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.5.sp,
                                    lineHeight = 20.sp,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.combinedClickable(
                                        onClick = { showFullTitleDialog = true },
                                        onLongClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText("title", displayTitle))
                                            Toast.makeText(context, "已复制标题", Toast.LENGTH_SHORT).show()
                                        },
                                    ),
                                )
                                if (detail.uploader.isNotBlank()) {
                                    Text(
                                        text = detail.uploader,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = accent,
                                        fontSize = 15.sp,
                                        lineHeight = 19.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.clickable {
                                            onSearchTag("uploader:\"${detail.uploader}\"")
                                        },
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .clickable {
                                            if (!labState.authCookie.isLoggedIn) {
                                                Toast.makeText(context, "请先登录后再评分", Toast.LENGTH_SHORT).show()
                                                onOpenLogin()
                                            } else {
                                                showRatingDialog = true
                                            }
                                        },
                                ) {
                                    Icon(
                                        Icons.Rounded.Star,
                                        contentDescription = "评分",
                                        tint = OledColors.Warning,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Text(
                                        text = "%.2f (%d)".format(detail.rating, detail.ratingCount),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontSize = 13.5.sp,
                                        lineHeight = 17.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Favorite,
                                        contentDescription = "收藏数",
                                        tint = accent,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Text(
                                        text = "${detail.favoriteCount}",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontSize = 13.5.sp,
                                        lineHeight = 17.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                                val compactSize = remember(detail.fileSize) { formatCompactFileSize(detail.fileSize) }
                                val categoryWithSize = if (compactSize.isNotBlank()) {
                                    "${detail.category.zhLabel} · $compactSize"
                                } else {
                                    detail.category.zhLabel
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(Color(detail.category.colorHex)),
                                    )
                                    Text(
                                        text = categoryWithSize,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontSize = 13.5.sp,
                                        lineHeight = 17.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (detail.pages > 0) {
                                    Text(
                                        text = "${detail.pages} 页",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontSize = 13.5.sp,
                                        lineHeight = 17.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.88f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = "#${detail.gid}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontSize = 15.sp,
                                    lineHeight = 19.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    modifier = Modifier.clickable {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("gid", detail.gid.toString()))
                                        Toast.makeText(context, "已复制 #${detail.gid}", Toast.LENGTH_SHORT).show()
                                    },
                                )
                                if (detail.posted.isNotBlank()) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Schedule,
                                            contentDescription = "上传日期",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.82f),
                                            modifier = Modifier.size(13.dp),
                                        )
                                        Text(
                                            text = detail.posted.take(10),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontSize = 13.5.sp,
                                            lineHeight = 17.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }

                        if (state.actionBanner.isNotBlank()) {
                            Surface(shape = RoundedCornerShape(8.dp), color = accent.copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth()) {
                                Text(state.actionBanner, color = accent, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                            }
                        }

                        Column(
                            modifier = Modifier.graphicsLayer {
                                alpha = contentProg
                                translationY = contentSlidePx * (1f - contentProg)
                            },
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (hasProgress) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onStartRead(detail, resumePage) },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Icon(Icons.Rounded.History, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
                                            Text("上次阅读 · 第 $resumePage / ${detail.pages} 页", color = OledColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                                        }
                                        Text("继续", color = accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                            Row(modifier = Modifier.fillMaxWidth().height(46.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (hasProgress) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        modifier = Modifier.weight(0.42f).fillMaxHeight().clip(RoundedCornerShape(10.dp)).clickable { onStartRead(detail, 1) },
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text("从头开始", color = OledColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                                        }
                                    }
                                }
                                Button(
                                    onClick = { onStartRead(detail, resumePage) },
                                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(if (hasProgress) 0.58f else 1f).fillMaxHeight(),
                                ) {
                                    Text(if (hasProgress) "继续阅读 · P$resumePage" else "开始阅读", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                }
                            }
                            Row(modifier = Modifier.fillMaxWidth().height(44.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isFav) favColor.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(10.dp))
                                        .combinedClickable(
                                            enabled = !state.isUpdatingFavorite,
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                if (!labState.authCookie.isLoggedIn) {
                                                    Toast.makeText(context, "请先登录后使用云端收藏夹", Toast.LENGTH_SHORT).show()
                                                    onOpenLogin()
                                                } else if (isFav) {
                                                    controller.loadCurrentFavoriteNote()
                                                    showFavoritePicker = true
                                                } else {
                                                    favPulse.trigger()
                                                    controller.updateGalleryFavorite(0, "")
                                                }
                                            },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                if (!labState.authCookie.isLoggedIn) {
                                                    Toast.makeText(context, "请先登录后使用云端收藏夹", Toast.LENGTH_SHORT).show()
                                                    onOpenLogin()
                                                } else {
                                                    controller.loadCurrentFavoriteNote()
                                                    showFavoritePicker = true
                                                }
                                            },
                                        ),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(22.dp)) {
                                            val halo = favPulse.haloProgress
                                            if (halo > 0f) {
                                                Canvas(Modifier.fillMaxSize()) {
                                                    drawCircle(
                                                        color = favColor.copy(alpha = (1f - halo) * 0.65f),
                                                        radius = size.minDimension * (0.4f + halo * 0.7f),
                                                        style = Stroke(width = 1.5.dp.toPx()),
                                                    )
                                                }
                                            }
                                            if (state.isUpdatingFavorite) {
                                                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 1.8.dp, color = accent)
                                            } else {
                                                Icon(
                                                    if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                                    contentDescription = "收藏",
                                                    tint = if (isFav) favColor else OledColors.TextPrimary.copy(alpha = 0.85f),
                                                    modifier = Modifier.size(16.dp).graphicsLayer { scaleX = favPulse.scale; scaleY = favPulse.scale },
                                                )
                                            }
                                        }
                                        Spacer(Modifier.width(6.dp))
                                        val favButtonLabel = if (isFav) detail.favoriteName.ifBlank { "已收藏" } else "收藏"
                                        Text(
                                            text = favButtonLabel,
                                            color = if (isFav) favColor else OledColors.TextPrimary.copy(alpha = 0.90f),
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                // Scheme A (1:1 Hitonsee): 2nd wide symmetrical action button = Offline Download
                                val dlTask = downloadTasks.firstOrNull { it.gid == detail.gid }
                                val dlTint = when (dlTask?.status) {
                                    DownloadStatus.COMPLETED -> OledColors.Success
                                    DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> accent
                                    DownloadStatus.PAUSED -> OledColors.Warning
                                    DownloadStatus.FAILED -> OledColors.Danger
                                    null -> OledColors.TextPrimary.copy(alpha = 0.90f)
                                }
                                val dlLabel = when (dlTask?.status) {
                                    DownloadStatus.COMPLETED -> "已离线"
                                    DownloadStatus.DOWNLOADING -> "下载 ${(dlTask.progress * 100).roundToInt()}%"
                                    DownloadStatus.QUEUED -> "等待下载"
                                    DownloadStatus.PAUSED -> "已暂停 ${(dlTask.progress * 100).roundToInt()}%"
                                    DownloadStatus.FAILED -> "重试下载"
                                    null -> "下载"
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (dlTask?.status == DownloadStatus.COMPLETED) {
                                        OledColors.Success.copy(alpha = 0.14f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainer
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            when (dlTask?.status) {
                                                null -> {
                                                    requestNotifPermission()
                                                    controller.enqueueDownload(detail)
                                                    Toast.makeText(context, "开始离线下载全本 (${detail.pages} 页)", Toast.LENGTH_SHORT).show()
                                                }
                                                DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> {
                                                    controller.pauseDownload(detail.gid)
                                                    Toast.makeText(context, "已暂停下载", Toast.LENGTH_SHORT).show()
                                                }
                                                DownloadStatus.PAUSED, DownloadStatus.FAILED -> {
                                                    requestNotifPermission()
                                                    controller.resumeDownload(detail.gid)
                                                    Toast.makeText(context, "继续下载...", Toast.LENGTH_SHORT).show()
                                                }
                                                DownloadStatus.COMPLETED -> {
                                                    Toast.makeText(context, "已完整离线，阅读时自动 0ms 直读", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        },
                                ) {
                                    Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = when (dlTask?.status) {
                                                DownloadStatus.COMPLETED -> Icons.Rounded.DownloadDone
                                                DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> Icons.Rounded.Pause
                                                DownloadStatus.PAUSED -> Icons.Rounded.PlayArrow
                                                DownloadStatus.FAILED -> Icons.Rounded.Refresh
                                                null -> Icons.Rounded.Download
                                            },
                                            contentDescription = dlLabel,
                                            tint = dlTint,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = dlLabel,
                                            color = dlTint,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }

                        if (detail.parentLink != null || detail.newerVersions.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                detail.parentLink?.let { parent ->
                                    HitonseeTagChip(label = "父版本 #${parent.gid}", onClick = { onOpenGallery(parent.gid, parent.token, "") })
                                }
                                detail.newerVersions.forEach { newer ->
                                    HitonseeTagChip(label = "新版 · ${newer.title.take(18)}", selected = true, onClick = { onOpenGallery(newer.gid, newer.token, "") })
                                }
                            }
                        }

                        if (detail.tagsByNamespace.isNotEmpty()) {
                            val compiledBlockedRules = remember(uiPrefs.blockedTags, translator.size()) {
                                EhGalleryFilter.compileBlockedRules(uiPrefs.blockedTags, translator)
                            }
                            Column(modifier = Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                HitonseeDivider()
                                detail.tagsByNamespace.forEach { (ns, tags) ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = translator.translateNamespace(ns),
                                            color = OledColors.TextSecondary,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.width(46.dp).padding(top = 5.dp),
                                        )
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            tags.forEach { rawTag ->
                                                val zh = translator.translateTag(ns, rawTag)
                                                val intro = translator.explainTag(ns, rawTag)
                                                val queryToken = if (' ' in rawTag) "$ns:\"$rawTag$\"" else "$ns:$rawTag$"
                                                val isBlocked = EhGalleryFilter.isTagBlockedWithRules(ns, rawTag, compiledBlockedRules, translator)
                                                val isInCombo = selectedComboTags.any { it.first == queryToken }
                                                HitonseeTagChip(
                                                    label = when {
                                                        isInCombo -> "✓ $zh"
                                                        isBlocked -> "× $zh"
                                                        else -> zh
                                                    },
                                                    selected = isInCombo,
                                                    containerColor = if (isBlocked && !isInCombo) OledColors.Danger.copy(alpha = 0.16f) else null,
                                                    contentColor = if (isBlocked && !isInCombo) OledColors.Danger else null,
                                                    onClick = {
                                                        if (selectedComboTags.isNotEmpty()) {
                                                            if (isInCombo) selectedComboTags.removeAll { it.first == queryToken }
                                                            else selectedComboTags.add(queryToken to zh)
                                                        } else {
                                                            onSearchTag(queryToken)
                                                        }
                                                    },
                                                    onLongClick = {
                                                        tagWikiTarget = TagWikiInspectTarget(ns, rawTag, zh, intro, queryToken)
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (useTabletSplit) {
                    // Tablet / Foldable / Landscape 2-Pane Split Layout: Left Info + Right Preview Wall!
                    Row(
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Column(
                            modifier = Modifier
                                .width(360.dp)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState())
                                .padding(
                                    start = 16.dp,
                                    end = 12.dp,
                                    top = statusTopDp + 58.dp,
                                    bottom = navBottomDp + if (selectedComboTags.isNotEmpty()) 88.dp else 24.dp,
                                ),
                        ) {
                            DetailMetadataAndTagsColumn()
                        }
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(previewCols),
                            contentPadding = PaddingValues(
                                start = 10.dp,
                                end = 16.dp,
                                top = statusTopDp + 58.dp,
                                bottom = navBottomDp + if (selectedComboTags.isNotEmpty()) 88.dp else 24.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        ) {
                            item(span = { GridItemSpan(previewCols) }) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(if (!state.firstSpriteSheetReady) "预览加载中…" else "画廊预览", color = OledColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    Text("${tokens.size} / ${detail.pages.coerceAtLeast(tokens.size)} 页", color = OledColors.TextSecondary, fontSize = 12.sp)
                                }
                            }
                            items(tokens, key = { it.pageIndex }) { entry ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(0.71f)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                        .clickable { onStartRead(detail, entry.pageIndex) },
                                ) {
                                    EhAsyncBitmapImage(engine = controller.engine, url = entry.previewUrl, sprite = entry.sprite, modifier = Modifier.fillMaxSize(), allowTapRetry = false)
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(4.dp)
                                            .background(Color(0x90000000), RoundedCornerShape(4.dp))
                                            .padding(horizontal = 4.dp, vertical = 1.dp),
                                    ) {
                                        Text("${entry.pageIndex}", color = Color.White.copy(alpha = 0.88f), fontSize = 9.5.sp, fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                            item(span = { GridItemSpan(previewCols) }) {
                                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                                    when {
                                        state.isLoadingMorePreviews -> Row(verticalAlignment = Alignment.CenterVertically) {
                                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = accent)
                                            Spacer(Modifier.width(8.dp))
                                            Text("正在加载第 ${state.loadedPreviewPages + 1} 批预览...", color = OledColors.TextSecondary, fontSize = 12.sp)
                                        }
                                        state.previewLoadError.isNotBlank() -> OutlinedButton(onClick = { controller.loadMoreDetailPreviews() }, shape = RoundedCornerShape(8.dp)) {
                                            Text("重试预览", fontSize = 12.sp)
                                        }
                                        state.hasMorePreviews -> OutlinedButton(onClick = { controller.loadMoreDetailPreviews() }, shape = RoundedCornerShape(8.dp)) {
                                            Text("加载更多预览（${tokens.size}/${detail.pages}）", fontSize = 12.sp)
                                        }
                                        else -> Text("已加载全部 ${tokens.size} 页预览", color = OledColors.TextMuted, fontSize = 11.5.sp)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(previewCols),
                        contentPadding = PaddingValues(
                            start = 14.dp,
                            end = 14.dp,
                            top = statusTopDp + 58.dp,
                            bottom = navBottomDp + if (selectedComboTags.isNotEmpty()) 88.dp else 24.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        item(span = { GridItemSpan(previewCols) }) {
                            DetailMetadataAndTagsColumn()
                        }
                        item(span = { GridItemSpan(previewCols) }) {
                            Column(modifier = Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                HitonseeDivider()
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(if (!state.firstSpriteSheetReady) "预览加载中…" else "画廊预览", color = OledColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    Text("${tokens.size} / ${detail.pages.coerceAtLeast(tokens.size)} 页", color = OledColors.TextSecondary, fontSize = 12.sp)
                                }
                            }
                        }
                        items(tokens, key = { it.pageIndex }) { entry ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(0.71f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                    .clickable { onStartRead(detail, entry.pageIndex) },
                            ) {
                                EhAsyncBitmapImage(engine = controller.engine, url = entry.previewUrl, sprite = entry.sprite, modifier = Modifier.fillMaxSize(), allowTapRetry = false)
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(4.dp)
                                        .background(Color(0x90000000), RoundedCornerShape(4.dp))
                                        .padding(horizontal = 4.dp, vertical = 1.dp),
                                ) {
                                    Text("${entry.pageIndex}", color = Color.White.copy(alpha = 0.88f), fontSize = 9.5.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                        item(span = { GridItemSpan(previewCols) }) {
                            Box(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                                when {
                                    state.isLoadingMorePreviews -> Row(verticalAlignment = Alignment.CenterVertically) {
                                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = accent)
                                        Spacer(Modifier.width(8.dp))
                                        Text("正在加载第 ${state.loadedPreviewPages + 1} 批预览...", color = OledColors.TextSecondary, fontSize = 12.sp)
                                    }
                                    state.previewLoadError.isNotBlank() -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text("加载预览失败：${state.previewLoadError}", color = OledColors.Danger, fontSize = 11.5.sp)
                                        OutlinedButton(onClick = { controller.loadMoreDetailPreviews() }, shape = RoundedCornerShape(8.dp)) { Text("重试", fontSize = 12.sp) }
                                    }
                                    state.hasMorePreviews -> OutlinedButton(onClick = { controller.loadMoreDetailPreviews() }, shape = RoundedCornerShape(8.dp)) {
                                        Text("加载更多预览（${tokens.size}/${detail.pages}）", fontSize = 12.sp)
                                    }
                                    else -> Text("已加载全部 ${tokens.size} 页预览", color = OledColors.TextMuted, fontSize = 11.5.sp)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Pure-black feathered Sticky Top Bar (54dp, naked icons!)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(if (scrolledPastHeader) topBarFeather else Brush.verticalGradient(listOf(bgColor.copy(alpha = 0.65f), Color.Transparent)))
                .statusBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = { commitHitonseeExit() },
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回",
                        tint = Color.White.copy(alpha = 0.92f),
                    )
                }

                // Scrolled-past title + compact ambientAccent Read CTA (1:1 Hitonsee!)
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = scrolledPastHeader && matchedDetail != null,
                        enter = fadeIn(),
                        exit = fadeOut(),
                    ) {
                        matchedDetail?.let { d ->
                            val resumeP = state.savedProgressPage.coerceIn(1, d.pages.coerceAtLeast(1))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = d.titleJpn.ifBlank { d.title },
                                    color = OledColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = accent,
                                    modifier = Modifier
                                        .height(30.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { onStartRead(d, resumeP) },
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 10.dp),
                                    ) {
                                        Text(
                                            text = if (resumeP > 1) "继续" else "阅读",
                                            color = onAccent,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Top-Right Naked Comment Bubble Icon (opens Comment BottomSheet!)
                if (matchedDetail != null) {
                    val commentCount = matchedDetail.comments.size
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showCommentsSheet = true }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Icon(
                            Icons.Rounded.ChatBubbleOutline,
                            contentDescription = "评论区",
                            tint = Color.White.copy(alpha = 0.88f),
                            modifier = Modifier.size(20.dp),
                        )
                        if (commentCount > 0) {
                            Text(
                                text = commentCount.toString(),
                                color = Color.White.copy(alpha = 0.82f),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }

                // Top-Right Scheme A: ONLY Comment Bubble + clean MoreVert overflow menu (Similar / Torrents / Share / Refresh)
                Box {
                    IconButton(
                        onClick = { showMoreMenu = true },
                        modifier = Modifier.size(42.dp),
                    ) {
                        Icon(
                            Icons.Rounded.MoreVert,
                            contentDescription = "更多操作",
                            tint = Color.White.copy(alpha = 0.88f),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = showMoreMenu,
                        onDismissRequest = { showMoreMenu = false },
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        matchedDetail?.let { d ->
                            DropdownMenuItem(
                                text = { Text("相似画廊", color = OledColors.TextPrimary, fontSize = 14.sp) },
                                leadingIcon = {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.ManageSearch,
                                        contentDescription = null,
                                        tint = OledColors.TextPrimary.copy(alpha = 0.86f),
                                        modifier = Modifier.size(20.dp),
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    val q = buildSimilarGalleryQuery(d)
                                    if (q.isNotBlank()) onSearchTag(q)
                                    else Toast.makeText(context, "未提取到可用于搜索相似画廊的标题关键词", Toast.LENGTH_SHORT).show()
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = if (d.torrentCount > 0) "种子下载 (${d.torrentCount})" else "种子下载",
                                        color = if (d.torrentCount > 0) accent else OledColors.TextPrimary,
                                        fontSize = 14.sp,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.Link,
                                        contentDescription = null,
                                        tint = if (d.torrentCount > 0) accent else OledColors.TextSecondary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    controller.loadGalleryTorrents()
                                    showTorrentsSheet = true
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("分享画廊链接", color = OledColors.TextPrimary, fontSize = 14.sp) },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.Share,
                                    contentDescription = null,
                                    tint = OledColors.TextPrimary.copy(alpha = 0.86f),
                                    modifier = Modifier.size(19.dp),
                                )
                            },
                            onClick = {
                                showMoreMenu = false
                                val link = "${labState.config.site.baseUrl}/g/$gid/$token/"
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("gallery_url", link))
                                Toast.makeText(context, "已复制画廊链接", Toast.LENGTH_SHORT).show()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("刷新画廊详情", color = OledColors.TextPrimary, fontSize = 14.sp) },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    tint = OledColors.TextPrimary.copy(alpha = 0.86f),
                                    modifier = Modifier.size(19.dp),
                                )
                            },
                            onClick = {
                                showMoreMenu = false
                                controller.openGalleryDetail(gid, token, initialCoverUrl, forceRefresh = true)
                            },
                        )
                    }
                }
            }
        }

        // Floating Multi-Tag Combo Bar (only appears after adding a tag via long-press -> "加入组合")
        AnimatedVisibility(
            visible = selectedComboTags.isNotEmpty(),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 12.dp),
        ) {
            val comboQuery = selectedComboTags.joinToString(" ") { it.first }
            val comboPreview = selectedComboTags.joinToString(" + ") { it.second }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = 8.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = "已组合 ${selectedComboTags.size} 个标签（点其他标签继续添加）",
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = comboPreview,
                            color = OledColors.TextPrimary,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = {
                            selectedComboTags.clear()
                            onOpenSearchWithQuery("$comboQuery ")
                        },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Tune,
                            contentDescription = "在搜索页微调",
                            tint = OledColors.TextPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Button(
                        onClick = {
                            selectedComboTags.clear()
                            onSearchTag(comboQuery)
                        },
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.height(34.dp),
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("搜组合", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    IconButton(
                        onClick = { selectedComboTags.clear() },
                        modifier = Modifier.size(30.dp),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "清空组合", tint = OledColors.TextSecondary, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }

    // 1:1 Hitonsee Flying Hero Cover Overlay (pure geometry + RAM cover bitmap, ZERO GraphicsLayer.toImageBitmap crash!)
    if (showFlyingCover) {
        val originRect = coverOrigin.boundsInWindow.translate(-rootWindowPos)
        val rawDest = destCoverRectInRoot!!
        val poseForDest = if (isExiting) exitStartPose else dragPose
        val posedDest = if (poseForDest == DetailDragPose()) {
            rawDest
        } else {
            val cx = screenWidthPx * 0.5f
            val cy = screenHeightPx * 0.5f
            Rect(
                left = (rawDest.left - cx) * poseForDest.scale + cx + poseForDest.x,
                top = (rawDest.top - cy) * poseForDest.scale + cy + poseForDest.y,
                right = (rawDest.right - cx) * poseForDest.scale + cx + poseForDest.x,
                bottom = (rawDest.bottom - cy) * poseForDest.scale + cy + poseForDest.y,
            )
        }
        val currentRect = lerpRect(originRect, posedDest, cProg)
        val heroBmp = backdropBitmap?.takeIf { !it.isRecycled }
        if (heroBmp != null && currentRect.width > 1f && currentRect.height > 1f) {
            val heroImg = remember(heroBmp) { heroBmp.asImageBitmap() }
            val wDp = with(density) { currentRect.width.toDp() }
            val hDp = with(density) { currentRect.height.toDp() }
            Image(
                bitmap = heroImg,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .offset { IntOffset(currentRect.left.roundToInt(), currentRect.top.roundToInt()) }
                    .width(wDp)
                    .height(hDp)
                    .clip(RoundedCornerShape(6.dp)),
            )
        }
    }
    }

    // Full Title Modal
    if (showFullTitleDialog && matchedDetail != null) {
        AlertDialog(
            onDismissRequest = { showFullTitleDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("完整标题", fontSize = 16.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (matchedDetail.titleJpn.isNotBlank()) {
                        Text(matchedDetail.titleJpn, color = OledColors.TextPrimary, fontSize = 14.sp, lineHeight = 20.sp)
                    }
                    if (matchedDetail.title.isNotBlank() && matchedDetail.title != matchedDetail.titleJpn) {
                        Text(matchedDetail.title, color = OledColors.TextSecondary, fontSize = 12.5.sp, lineHeight = 18.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("title", matchedDetail.titleJpn.ifBlank { matchedDetail.title }))
                        Toast.makeText(context, "已复制标题", Toast.LENGTH_SHORT).show()
                        showFullTitleDialog = false
                    },
                ) { Text("复制") }
            },
            dismissButton = {
                TextButton(onClick = { showFullTitleDialog = false }) { Text("关闭") }
            },
        )
    }

    // Hitonsee-style Comment BottomSheet (keeps Detail clean & full-screen for previews!)
    if (showCommentsSheet && matchedDetail != null) {
        val detail = matchedDetail
        val filteredComments = remember(detail.comments, uiPrefs.commentFilterKeywords) {
            EhCommentFilter.filterComments(detail.comments, uiPrefs.commentFilterKeywords)
        }
        val hiddenCount = (detail.comments.size - filteredComments.size).coerceAtLeast(0)
        val displayedComments = if (showHiddenComments) detail.comments else filteredComments

        HitonseeBottomSheet(
            onDismissRequest = { showCommentsSheet = false },
            scrollable = true,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "评论 (${detail.comments.size})",
                        color = OledColors.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                    )
                    if (hiddenCount > 0) {
                        Text(
                            text = if (showHiddenComments) "隐藏已过滤($hiddenCount)" else "显示已过滤($hiddenCount)",
                            color = accent,
                            fontSize = 12.sp,
                            modifier = Modifier.clickable { showHiddenComments = !showHiddenComments },
                        )
                    }
                }

                // Comment Input
                if (!labState.authCookie.isLoggedIn) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("登录后可发表评论与投票", color = OledColors.TextSecondary, fontSize = 12.5.sp)
                        TextButton(
                            onClick = {
                                showCommentsSheet = false
                                onOpenLogin()
                            },
                        ) { Text("去登录", fontSize = 12.5.sp) }
                    }
                } else {
                    val trimmedLen = commentDraft.trim().length
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = commentDraft,
                            onValueChange = { commentDraft = it },
                            placeholder = { Text("写下评论（至少 10 个字符）...", fontSize = 12.sp) },
                            enabled = !state.isSubmittingComment,
                            maxLines = 3,
                            shape = RoundedCornerShape(10.dp),
                            colors = igonsoTextFieldColors(),
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = {
                                keyboard?.hide()
                                val textToSend = commentDraft
                                controller.postGalleryComment(textToSend) {
                                    commentDraft = ""
                                }
                            },
                            enabled = trimmedLen >= 10 && !state.isSubmittingComment,
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "发送",
                                tint = if (trimmedLen >= 10) accent else OledColors.TextMuted,
                            )
                        }
                    }
                }

                if (displayedComments.isEmpty()) {
                    CleanEmptyBlock(
                        icon = Icons.Rounded.ChatBubbleOutline,
                        title = if (hiddenCount > 0) "全部 $hiddenCount 条评论已被本地过滤" else "暂无评论",
                        subtitle = if (hiddenCount > 0) "点击右上角可临时查看被屏蔽的评论" else "成为第一个留言的读者吧",
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                    ) {
                        itemsIndexed(
                            items = displayedComments,
                            key = { idx, c -> if (c.id > 0L) "c_${c.id}_$idx" else "cu_${c.author}_${c.posted}_$idx" },
                        ) { _, c ->
                            HitonseeSectionCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow, contentPadding = 12.dp) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(c.author, color = OledColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                            if (c.isUploader) {
                                                Text("上传者", color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                        Text(c.posted, color = OledColors.TextMuted, fontSize = 10.5.sp)
                                    }
                                    if (!c.isUploader) {
                                        Text(
                                            text = if (c.score > 0) "+${c.score}" else "${c.score}",
                                            color = when {
                                                c.score > 0 -> OledColors.Success
                                                c.score < 0 -> OledColors.Danger
                                                else -> OledColors.TextSecondary
                                            },
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                                Text(
                                    text = c.contentText,
                                    color = OledColors.TextPrimary.copy(alpha = 0.92f),
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                )
                                if (!c.isUploader && c.canVote) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        HitonseeTagChip(
                                            label = "赞同",
                                            selected = c.myVote > 0,
                                            onClick = { controller.voteGalleryComment(c.id, 1) },
                                        )
                                        HitonseeTagChip(
                                            label = "踩",
                                            selected = c.myVote < 0,
                                            containerColor = if (c.myVote < 0) OledColors.Danger.copy(alpha = 0.16f) else null,
                                            contentColor = if (c.myVote < 0) OledColors.Danger else null,
                                            onClick = { controller.voteGalleryComment(c.id, -1) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // 10-Folder + Note Favorite Picker Dialog
    if (showFavoritePicker && matchedDetail != null) {
        val d = matchedDetail
        var selectedSlot by remember(d.gid, d.favoriteSlot) { mutableIntStateOf(d.favoriteSlot ?: 0) }
        var noteText by remember(d.gid) { mutableStateOf(state.favoriteNote) }
        var userEditedNote by remember(d.gid) { mutableStateOf(false) }
        LaunchedEffect(state.favoriteNote) {
            if (!userEditedNote && state.favoriteNote.isNotBlank()) {
                noteText = state.favoriteNote
            }
        }
        AlertDialog(
            onDismissRequest = { showFavoritePicker = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("选择云端收藏夹", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        favState.folders.forEach { folder ->
                            val active = selectedSlot == folder.slot
                            val dotColor = Color(folder.colorHex)
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (active) dotColor.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .clickable { selectedSlot = folder.slot }
                                    .padding(horizontal = 9.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Box(Modifier.size(7.dp).clip(CircleShape).background(dotColor))
                                Text(
                                    text = folder.name,
                                    color = if (active) Color.White else OledColors.TextPrimary.copy(alpha = 0.84f),
                                    fontSize = 12.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = noteText,
                        onValueChange = {
                            userEditedNote = true
                            noteText = it
                        },
                        label = { Text("个人备注（选填）", fontSize = 11.sp) },
                        maxLines = 2,
                        shape = RoundedCornerShape(10.dp),
                        colors = igonsoTextFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showFavoritePicker = false
                        favPulse.trigger()
                        controller.updateGalleryFavorite(selectedSlot, noteText)
                    },
                    shape = RoundedCornerShape(8.dp),
                ) { Text("保存") }
            },
            dismissButton = {
                Row {
                    if (d.favoriteSlot != null) {
                        TextButton(onClick = {
                            showFavoritePicker = false
                            controller.updateGalleryFavorite(null, "")
                        }) { Text("移除", color = OledColors.Danger) }
                    }
                    TextButton(onClick = { showFavoritePicker = false }) { Text("取消") }
                }
            },
        )
    }

    // 0.5-Star Rating Dialog
    if (showRatingDialog && matchedDetail != null) {
        val snappedInit = ((matchedDetail.rating * 2f).roundToInt() / 2f).coerceIn(0.5f, 5.0f)
        var draftStars by remember(matchedDetail.gid) { mutableFloatStateOf(snappedInit) }
        AlertDialog(
            onDismissRequest = { showRatingDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("为画廊打星评分", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("%.1f ★".format(draftStars), color = OledColors.Warning, fontWeight = FontWeight.Bold, fontSize = 24.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        listOf(1f, 2f, 3f, 4f, 5f).forEach { s ->
                            IconButton(onClick = { draftStars = s }, modifier = Modifier.size(40.dp)) {
                                Icon(
                                    if (draftStars >= s) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                                    contentDescription = "$s 星",
                                    tint = OledColors.Warning,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(0.5f, 1.5f, 2.5f, 3.5f, 4.5f).forEach { half ->
                            HitonseeTagChip(
                                label = "%.1f".format(half),
                                selected = draftStars == half,
                                onClick = { draftStars = half },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRatingDialog = false
                        controller.rateCurrentGallery(draftStars)
                    },
                    shape = RoundedCornerShape(8.dp),
                ) { Text("提交") }
            },
            dismissButton = {
                TextButton(onClick = { showRatingDialog = false }) { Text("取消") }
            },
        )
    }

    // Official Torrents Sheet
    if (showTorrentsSheet) {
        HitonseeBottomSheet(
            onDismissRequest = { showTorrentsSheet = false },
            scrollable = true,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("官方关联种子 (Torrents)", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                when {
                    state.isLoadingTorrents -> {
                        Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp, color = accent)
                        }
                    }
                    state.torrentsError.isNotBlank() -> {
                        Text(state.torrentsError, color = OledColors.Danger, fontSize = 12.sp)
                        OutlinedButton(onClick = { controller.loadGalleryTorrents() }, shape = RoundedCornerShape(8.dp)) {
                            Text("重试加载种子", fontSize = 12.sp)
                        }
                    }
                    state.torrents.isEmpty() -> {
                        Text("该画廊暂无官方关联种子", color = OledColors.TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(vertical = 18.dp))
                    }
                    else -> {
                        state.torrents.forEach { t ->
                            HitonseeSectionCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow, contentPadding = 12.dp) {
                                Text(t.name, color = OledColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${t.size} · 做种 ${t.seeds} · 下载 ${t.downloads} · ${t.uploader}",
                                    color = OledColors.TextSecondary,
                                    fontSize = 11.sp,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText("magnet", t.magnetUri))
                                            Toast.makeText(context, "已复制磁力链接", Toast.LENGTH_SHORT).show()
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("复制磁力", fontSize = 11.5.sp)
                                    }
                                    Button(
                                        onClick = {
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(t.downloadUrl)))
                                            }.onFailure {
                                                Toast.makeText(context, "未找到可打开 .torrent 链接的应用，请点击「复制磁力」", Toast.LENGTH_LONG).show()
                                            }
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text("打开 .torrent", fontSize = 11.5.sp)
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }

    // Tag Wiki & Multi-Tag / Global Block Dialog
    tagWikiTarget?.let { target ->
        val nsZh = controller.engine.tagTranslator.translateNamespace(target.namespace)
        val alreadyBlocked = EhGalleryFilter.isTagBlocked(
            target.namespace,
            target.rawTag,
            uiPrefs.blockedTags,
            controller.engine.tagTranslator,
        )
        val alreadyInCombo = selectedComboTags.any { it.first == target.queryToken }
        val cleanedIntro = remember(target.intro) { cleanTagWikiIntro(target.intro) }
        AlertDialog(
            onDismissRequest = { tagWikiTarget = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "$nsZh · ${target.zhName}",
                        color = OledColors.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                    )
                    Text(
                        text = "${target.namespace}:${target.rawTag}",
                        color = OledColors.TextSecondary,
                        fontSize = 11.5.sp,
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = cleanedIntro.ifBlank {
                            "暂无该标签的详细中文释义。你可以在「我的 -> 中文标签词库」中同步完整官方标签百科。"
                        },
                        color = if (cleanedIntro.isNotBlank()) OledColors.TextPrimary else OledColors.TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                    Text(
                        text = "语法：${target.queryToken}",
                        color = OledColors.TextMuted,
                        fontSize = 11.5.sp,
                    )
                    if (labState.authCookie.isLoggedIn) {
                        val cloudTagExpr = "${target.namespace}:${target.rawTag}"
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            HitonseeTagChip(
                                label = "＋ 云端关注 (Watch)",
                                selected = true,
                                onClick = {
                                    controller.addCloudMyTag(cloudTagExpr, watched = true, hidden = false) { _, msg ->
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    }
                                    tagWikiTarget = null
                                },
                            )
                            HitonseeTagChip(
                                label = "云端隐藏 (Hide)",
                                containerColor = OledColors.Danger.copy(alpha = 0.14f),
                                contentColor = OledColors.Danger,
                                onClick = {
                                    controller.addCloudMyTag(cloudTagExpr, watched = false, hidden = true) { _, msg ->
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    }
                                    tagWikiTarget = null
                                },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = {
                            if (alreadyInCombo) {
                                selectedComboTags.removeAll { it.first == target.queryToken }
                            } else {
                                selectedComboTags.add(target.queryToken to target.zhName)
                            }
                            tagWikiTarget = null
                        },
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(if (alreadyInCombo) "移出组合" else "加入组合", fontSize = 12.5.sp)
                    }
                    Button(
                        onClick = {
                            val q = target.queryToken
                            tagWikiTarget = null
                            onSearchTag(q)
                        },
                        shape = RoundedCornerShape(8.dp),
                    ) { Text("单搜此标签", fontSize = 12.5.sp) }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        if (alreadyBlocked) {
                            controller.removeBlockedTag(target.queryToken)
                            Toast.makeText(context, "已取消屏蔽：${target.zhName}", Toast.LENGTH_SHORT).show()
                        } else {
                            controller.addBlockedTag(target.queryToken)
                            Toast.makeText(context, "已屏蔽：${target.zhName}", Toast.LENGTH_SHORT).show()
                        }
                        tagWikiTarget = null
                    },
                ) {
                    Text(
                        text = if (alreadyBlocked) "取消屏蔽" else "全局屏蔽",
                        color = if (alreadyBlocked) OledColors.Success else OledColors.Danger,
                    )
                }
            },
        )
    }
}

private fun cleanTagWikiIntro(raw: String): String {
    if (raw.isBlank()) return ""
    return raw
        .replace(Regex("!\\[[^\\]]*\\]\\([^)]*\\)"), "")
        .replace(Regex("\\[([^\\]]+)\\]\\([^)]*\\)"), "$1")
        .replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
        .replace(Regex("`([^`]+)`"), "$1")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()
}
