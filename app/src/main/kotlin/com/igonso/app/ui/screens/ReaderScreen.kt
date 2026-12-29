package com.igonso.app.ui.screens

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.drawable.AnimatedImageDrawable
import android.os.BatteryManager
import android.view.WindowManager
import android.widget.ImageView
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.igonso.app.LocalSuppressAutoLock
import com.igonso.app.data.IgonsoEngine
import com.igonso.app.data.NormalizedCropRect
import com.igonso.app.ui.theme.OledColors
import com.igonso.app.ui.viewmodel.IgonsoController
import com.igonso.app.ui.viewmodel.ReaderMode
import com.igonso.app.ui.viewmodel.ReaderPageState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Lightweight metadata for tall webtoon pages (no Bitmap strong refs!) so eviction never collapses strip rows. */
private data class TallPageSpec(
    val srcW: Int,
    val srcH: Int,
    val file: File,
    val fileMod: Long,
    val sampleSize: Int,
)

private sealed interface WebtoonRow {
    val key: String
    val pageIndex: Int

    data class SinglePage(override val pageIndex: Int) : WebtoonRow {
        override val key: String = "p_$pageIndex"
    }

    data class TallStrip(
        override val pageIndex: Int,
        val stripIndex: Int,
        val top: Int,
        val bottom: Int,
        val srcW: Int,
        val srcH: Int,
        val file: File,
        val fileMod: Long,
        val sampleSize: Int,
    ) : WebtoonRow {
        override val key: String = "p_${pageIndex}_s_${stripIndex}_$fileMod"
    }
}

private data class ZoomedTilePayload(
    val bitmap: Bitmap,
    val srcLeft: Int,
    val srcTop: Int,
    val srcRight: Int,
    val srcBottom: Int,
    val srcW: Int,
    val srcH: Int,
)

/** Builds deterministic double-page spreads, honoring optional solo cover page 1 & wide 2-page illustrations. */
internal fun buildDoublePageSpreads(
    totalPages: Int,
    coverOffset: Boolean,
    widePages: Set<Int> = emptySet(),
): List<List<Int>> {
    if (totalPages <= 0) return emptyList()
    val spreads = mutableListOf<List<Int>>()
    var p = 1
    if (coverOffset && p <= totalPages) {
        spreads.add(listOf(p))
        p++
    }
    while (p <= totalPages) {
        if (p in widePages) {
            spreads.add(listOf(p))
            p++
        } else if (p + 1 <= totalPages && (p + 1) !in widePages) {
            spreads.add(listOf(p, p + 1))
            p += 2
        } else {
            spreads.add(listOf(p))
            p++
        }
    }
    return spreads
}

/**
 * Flagship Immersive OLED Reader:
 * - True Edge-to-Edge Immersive Fullscreen (system bars + cutout safe areas + live scrubber preview bubble)
 * - 5 Reading Modes: 页漫 (LTR) / 日漫 (RTL) / 双页对开 (LTR & RTL with smart wide-spread & cover offset) / 条漫
 * - Explicit Full-Res Original Image loader, Per-Gallery Mode Memory, Auto-Crop Scanner White Margins,
 *   Long-Press Page Context Sheet, Hands-Free Auto-Scroll, Independent Brightness, Background Theme & OLED Dimming
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReaderScreen(
    controller: IgonsoController,
    volumeKeyEvents: SharedFlow<Int>,
    onBack: () -> Unit,
    onOpenLogin: () -> Unit = {},
    onReverseImageSearchDone: () -> Unit = {},
) {
    val state by controller.reader.collectAsState()
    val labState by controller.lab.collectAsState()
    val uiPrefs by controller.uiPrefs.collectAsState()
    val pageBookmarks by controller.pageBookmarks.collectAsState()
    val isLoggedIn = labState.authCookie.isLoggedIn
    val uiScope = rememberCoroutineScope()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val suppressAutoLock = LocalSuppressAutoLock.current
    val totalPages = state.totalPages.coerceAtLeast(1)

    var showSettingsSheet by remember { mutableStateOf(false) }
    var showJumpDialog by remember { mutableStateOf(false) }
    var showUnfavoriteConfirm by remember { mutableStateOf(false) }
    var scrubbingPage by remember { mutableStateOf<Int?>(null) }
    var longPressedPage by remember { mutableStateOf<Int?>(null) }
    var autoScrollActive by remember { mutableStateOf(false) }

    val currentPageBookmarked = remember(pageBookmarks, state.gid, state.currentPage) {
        pageBookmarks.any { it.gid == state.gid && it.pageIndex == state.currentPage }
    }
    val readerBackgroundColor = remember(uiPrefs.readerBgMode) {
        when (uiPrefs.readerBgMode) {
            "DARK_GRAY" -> Color(0xFF141418)
            "SEPIA_DARK" -> Color(0xFF16130E)
            else -> Color.Black
        }
    }

    // Immediately release strong Bitmap references & cancel in-flight jobs upon exiting Reader
    DisposableEffect(Unit) {
        onDispose { controller.onReaderExited() }
    }

    // Independent Reader Brightness (-1f = follow system)
    DisposableEffect(uiPrefs.readerBrightness) {
        val window = (context as? Activity)?.window
        if (window != null) {
            val lp = window.attributes
            lp.screenBrightness = uiPrefs.readerBrightness
            window.attributes = lp
        }
        onDispose {
            if (window != null) {
                val lp = window.attributes
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                window.attributes = lp
            }
        }
    }

    // Pause hands-free auto-scroll cleanly when opening HUD or settings
    LaunchedEffect(state.showHud, showSettingsSheet, longPressedPage) {
        if (state.showHud || showSettingsSheet || longPressedPage != null) {
            autoScrollActive = false
        }
    }

    // True Immersive Fullscreen: hide system bars while reading, reveal cleanly when HUD is open
    DisposableEffect(state.showHud) {
        val window = (context as? Activity)?.window
        val insetsController = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        insetsController?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (state.showHud) {
            insetsController?.show(WindowInsetsCompat.Type.systemBars())
        } else {
            insetsController?.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {}
    }
    DisposableEffect(Unit) {
        onDispose {
            val window = (context as? Activity)?.window
            window?.let {
                WindowCompat.getInsetsController(it, it.decorView).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    // Orientation Lock (AUTO / PORTRAIT / LANDSCAPE)
    DisposableEffect(uiPrefs.orientationLock) {
        val activity = context as? Activity
        activity?.requestedOrientation = when (uiPrefs.orientationLock) {
            "PORTRAIT" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            "LANDSCAPE" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // Keep Screen On while reading
    DisposableEffect(uiPrefs.keepScreenOn) {
        val window = (context as? Activity)?.window
        if (uiPrefs.keepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Live clock + battery percentage for corner mini-HUD
    var clockAndBattery by remember { mutableStateOf("") }
    LaunchedEffect(uiPrefs.showCornerHud) {
        if (!uiPrefs.showCornerHud) return@LaunchedEffect
        val fmt = SimpleDateFormat("HH:mm", Locale.US)
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        while (true) {
            val pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
            val timeStr = fmt.format(Date())
            clockAndBattery = if (pct in 0..100) "$timeStr · $pct%" else timeStr
            delay(15_000L)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(readerBackgroundColor),
    ) {
        if (state.mode == ReaderMode.PAGER_LTR || state.mode == ReaderMode.PAGER_RTL) {
            val reverseLayout = state.mode == ReaderMode.PAGER_RTL
            val pagerState = rememberPagerState(
                initialPage = (state.currentPage - 1).coerceIn(0, totalPages - 1),
                pageCount = { totalPages },
            )
            var currentPageZoomed by remember { mutableStateOf(false) }

            // Auto-hide HUD & pause auto-turn when user starts swiping pages
            LaunchedEffect(pagerState) {
                snapshotFlow { pagerState.isScrollInProgress }
                    .distinctUntilChanged()
                    .collect { scrolling ->
                        if (scrolling && state.showHud) controller.setReaderHudVisible(false)
                    }
            }

            // Hands-Free Auto-Page-Turn in Single-Page Pager mode
            LaunchedEffect(autoScrollActive, uiPrefs.autoScrollSpeed, totalPages) {
                if (!autoScrollActive) return@LaunchedEffect
                while (autoScrollActive) {
                    val delayMs = ((11 - uiPrefs.autoScrollSpeed.coerceIn(1, 10)) * 900L).coerceIn(900L, 9_500L)
                    delay(delayMs)
                    if (!autoScrollActive) break
                    val next = pagerState.currentPage + 1
                    if (next < totalPages) {
                        pagerState.animateScrollToPage(next)
                    } else {
                        autoScrollActive = false
                    }
                }
            }

            // Hardware volume key paging
            LaunchedEffect(volumeKeyEvents, uiPrefs.volumeKeyPaging, totalPages) {
                volumeKeyEvents.collect { delta ->
                    if (!uiPrefs.volumeKeyPaging) return@collect
                    val target = (pagerState.currentPage + delta).coerceIn(0, totalPages - 1)
                    if (target != pagerState.currentPage) {
                        pagerState.animateScrollToPage(target)
                    }
                }
            }

            // Programmatic jumps (Slider / Prev / Next / Jump-to-Page dialog) — consumed once so mode switch won't replay!
            LaunchedEffect(state.jumpToPageEvent) {
                val (targetPage, nonce) = state.jumpToPageEvent ?: return@LaunchedEffect
                controller.consumeJumpToPageEvent(nonce)
                val target = (targetPage - 1).coerceIn(0, totalPages - 1)
                if (pagerState.currentPage != target) {
                    pagerState.scrollToPage(target)
                }
            }

            LaunchedEffect(pagerState) {
                snapshotFlow { pagerState.currentPage + 1 }
                    .distinctUntilChanged()
                    .collect { pageIdx ->
                        currentPageZoomed = false
                        controller.onReaderPageFocused(pageIdx)
                    }
            }

            HorizontalPager(
                state = pagerState,
                reverseLayout = reverseLayout,
                beyondViewportPageCount = 1,
                // Keep pager enabled even while zoomed so reaching the horizontal image edge smoothly swipes to next/prev page!
                // Only temporarily disabled during active 2-finger pinch.
                userScrollEnabled = !currentPageZoomed,
                modifier = Modifier.fillMaxSize(),
            ) { zeroBasedIndex ->
                val pageIndex = zeroBasedIndex + 1
                val isFocused = pageIndex == pagerState.currentPage + 1
                val pageState = state.pages[pageIndex] ?: ReaderPageState(pageIndex, isLoading = isFocused)
                LaunchedEffect(state.gid, pageIndex, isFocused, pageState.hasContent, pageState.isLoading, pageState.error) {
                    if (isFocused && !pageState.hasContent && !pageState.isLoading && pageState.error.isBlank()) {
                        controller.ensureReaderPageLoaded(pageIndex)
                    }
                }
                PagerPageCanvas(
                    gid = state.gid,
                    engine = controller.engine,
                    pageState = pageState,
                    isFocused = isFocused,
                    tapToTurn = uiPrefs.tapToTurn,
                    autoCropMargins = uiPrefs.autoCropMargins,
                    onPinchStateChanged = { pinching -> if (isFocused) currentPageZoomed = pinching },
                    onTapLeft = {
                        autoScrollActive = false
                        val delta = if (reverseLayout) 1 else -1
                        val next = (zeroBasedIndex + delta).coerceIn(0, totalPages - 1)
                        if (next != zeroBasedIndex) uiScope.launch { pagerState.animateScrollToPage(next) }
                    },
                    onTapRight = {
                        autoScrollActive = false
                        val delta = if (reverseLayout) -1 else 1
                        val next = (zeroBasedIndex + delta).coerceIn(0, totalPages - 1)
                        if (next != zeroBasedIndex) uiScope.launch { pagerState.animateScrollToPage(next) }
                    },
                    onTapCenter = { controller.toggleReaderHud() },
                    onLongPress = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        longPressedPage = pageIndex
                    },
                    onRetryNl = { controller.ensureReaderPageLoaded(pageIndex, forceNlReload = true) },
                    isLoggedIn = isLoggedIn,
                    onOpenLogin = onOpenLogin,
                )
            }
        } else if (state.mode.isDoublePage) {
            // Smart Double-Page Spread Mode (Landscape / Tablet / Foldable flagship mode!)
            val reverseLayout = state.mode.isRtl
            val widePages = remember(state.gid) { mutableStateMapOf<Int, Boolean>() }
            LaunchedEffect(state.gid, state.pages) {
                state.pages.forEach { (p, ps) ->
                    val m = ps.media ?: return@forEach
                    if (m.sourceWidth > 0 && m.sourceHeight > 0 && m.sourceWidth > m.sourceHeight * 1.15f) {
                        if (widePages[p] != true) widePages[p] = true
                    }
                }
            }
            val wideSnapshot = widePages.keys.toSet()
            val spreads = remember(state.gid, totalPages, uiPrefs.doublePageCoverOffset, wideSnapshot) {
                buildDoublePageSpreads(totalPages, uiPrefs.doublePageCoverOffset, wideSnapshot)
            }
            val initialSpreadIdx = remember(state.gid, spreads) {
                spreads.indexOfFirst { state.currentPage in it }.coerceAtLeast(0)
            }
            val spreadPagerState = rememberPagerState(
                initialPage = initialSpreadIdx.coerceIn(0, (spreads.size - 1).coerceAtLeast(0)),
                pageCount = { spreads.size.coerceAtLeast(1) },
            )
            val currentSpreads by rememberUpdatedState(spreads)
            var anchoredSpreads by remember(state.gid) { mutableStateOf(spreads) }
            var spreadPinching by remember { mutableStateOf(false) }

            // Re-anchor spreadPagerState whenever dynamically detected wide pages shift spread indices!
            // Gate focus reporting via `anchoredSpreads` so intermediate recomposition cannot overwrite `currentPage` backwards.
            LaunchedEffect(spreads) {
                val anchorPage = state.currentPage
                val anchoredSpread = spreads.indexOfFirst { anchorPage in it }
                if (anchoredSpread >= 0 && spreadPagerState.currentPage != anchoredSpread) {
                    spreadPagerState.scrollToPage(anchoredSpread)
                }
                anchoredSpreads = spreads
            }

            LaunchedEffect(spreadPagerState) {
                snapshotFlow { spreadPagerState.isScrollInProgress }
                    .distinctUntilChanged()
                    .collect { scrolling ->
                        if (scrolling && state.showHud) controller.setReaderHudVisible(false)
                    }
            }

            // Hands-Free Auto-Turn for Double-Page Spreads
            LaunchedEffect(autoScrollActive, uiPrefs.autoScrollSpeed, spreads.size) {
                if (!autoScrollActive) return@LaunchedEffect
                while (autoScrollActive) {
                    val delayMs = ((11 - uiPrefs.autoScrollSpeed.coerceIn(1, 10)) * 1_100L).coerceIn(1_200L, 11_000L)
                    delay(delayMs)
                    if (!autoScrollActive) break
                    val next = spreadPagerState.currentPage + 1
                    if (next < currentSpreads.size) {
                        spreadPagerState.animateScrollToPage(next)
                    } else {
                        autoScrollActive = false
                    }
                }
            }

            LaunchedEffect(volumeKeyEvents, uiPrefs.volumeKeyPaging) {
                volumeKeyEvents.collect { delta ->
                    if (!uiPrefs.volumeKeyPaging) return@collect
                    val target = (spreadPagerState.currentPage + delta).coerceIn(0, (currentSpreads.size - 1).coerceAtLeast(0))
                    if (target != spreadPagerState.currentPage) {
                        spreadPagerState.animateScrollToPage(target)
                    }
                }
            }

            LaunchedEffect(state.jumpToPageEvent) {
                val (targetPage, nonce) = state.jumpToPageEvent ?: return@LaunchedEffect
                controller.consumeJumpToPageEvent(nonce)
                val targetSpread = currentSpreads.indexOfFirst { targetPage in it }.coerceAtLeast(0)
                if (spreadPagerState.currentPage != targetSpread) {
                    spreadPagerState.scrollToPage(targetSpread)
                }
            }

            LaunchedEffect(spreadPagerState, state.gid) {
                snapshotFlow {
                    if (anchoredSpreads !== currentSpreads) return@snapshotFlow null
                    currentSpreads.getOrNull(spreadPagerState.currentPage) ?: listOf(1)
                }
                    .distinctUntilChanged()
                    .collect { pagesInSpread ->
                        if (pagesInSpread == null) return@collect
                        spreadPinching = false
                        pagesInSpread.firstOrNull()?.let { controller.onReaderPageFocused(it) }
                        pagesInSpread.drop(1).forEach { second -> controller.ensureReaderPageLoaded(second) }
                    }
            }

            HorizontalPager(
                state = spreadPagerState,
                reverseLayout = reverseLayout,
                beyondViewportPageCount = 1,
                userScrollEnabled = !spreadPinching,
                modifier = Modifier.fillMaxSize(),
            ) { spreadIdx ->
                val spreadPages = spreads.getOrElse(spreadIdx) { listOf(1) }
                val isFocused = spreadIdx == spreadPagerState.currentPage
                LaunchedEffect(state.gid, spreadPages, isFocused) {
                    if (isFocused) {
                        spreadPages.forEach { p ->
                            val ps = state.pages[p]
                            if (ps == null || (!ps.hasContent && !ps.isLoading && ps.error.isBlank())) {
                                controller.ensureReaderPageLoaded(p)
                            }
                        }
                    }
                }
                if (spreadPages.size == 1) {
                    val p = spreadPages.first()
                    val ps = state.pages[p] ?: ReaderPageState(p, isLoading = isFocused)
                    PagerPageCanvas(
                        gid = state.gid,
                        engine = controller.engine,
                        pageState = ps,
                        isFocused = isFocused,
                        tapToTurn = uiPrefs.tapToTurn,
                        autoCropMargins = uiPrefs.autoCropMargins,
                        onPinchStateChanged = { pinching -> if (isFocused) spreadPinching = pinching },
                        onTapLeft = {
                            autoScrollActive = false
                            val delta = if (reverseLayout) 1 else -1
                            val next = (spreadIdx + delta).coerceIn(0, (spreads.size - 1).coerceAtLeast(0))
                            if (next != spreadIdx) uiScope.launch { spreadPagerState.animateScrollToPage(next) }
                        },
                        onTapRight = {
                            autoScrollActive = false
                            val delta = if (reverseLayout) -1 else 1
                            val next = (spreadIdx + delta).coerceIn(0, (spreads.size - 1).coerceAtLeast(0))
                            if (next != spreadIdx) uiScope.launch { spreadPagerState.animateScrollToPage(next) }
                        },
                        onTapCenter = { controller.toggleReaderHud() },
                        onLongPress = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            longPressedPage = p
                        },
                        onRetryNl = { controller.ensureReaderPageLoaded(p, forceNlReload = true) },
                        isLoggedIn = isLoggedIn,
                        onOpenLogin = onOpenLogin,
                    )
                } else {
                    val ordered = if (reverseLayout) listOf(spreadPages[1], spreadPages[0]) else spreadPages
                    DoublePageSpreadCanvas(
                        gid = state.gid,
                        engine = controller.engine,
                        leftState = state.pages[ordered[0]] ?: ReaderPageState(ordered[0], isLoading = isFocused),
                        rightState = state.pages[ordered[1]] ?: ReaderPageState(ordered[1], isLoading = isFocused),
                        isFocused = isFocused,
                        tapToTurn = uiPrefs.tapToTurn,
                        autoCropMargins = uiPrefs.autoCropMargins,
                        onPinchStateChanged = { pinching -> if (isFocused) spreadPinching = pinching },
                        onTapLeft = {
                            autoScrollActive = false
                            val delta = if (reverseLayout) 1 else -1
                            val next = (spreadIdx + delta).coerceIn(0, (spreads.size - 1).coerceAtLeast(0))
                            if (next != spreadIdx) uiScope.launch { spreadPagerState.animateScrollToPage(next) }
                        },
                        onTapRight = {
                            autoScrollActive = false
                            val delta = if (reverseLayout) -1 else 1
                            val next = (spreadIdx + delta).coerceIn(0, (spreads.size - 1).coerceAtLeast(0))
                            if (next != spreadIdx) uiScope.launch { spreadPagerState.animateScrollToPage(next) }
                        },
                        onTapCenter = { controller.toggleReaderHud() },
                        onLongPressPage = { pressedP ->
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            longPressedPage = pressedP
                        },
                        onRetryNl = { p -> controller.ensureReaderPageLoaded(p, forceNlReload = true) },
                    )
                }
            }
        } else {
            // Vertical Webtoon continuous strip mode:
            // - Persists lightweight TallPageSpec (zero Bitmaps!) so evicted pages NEVER collapse & teleport scroll position!
            // - Supports smooth pinch/double-tap zoom (1x..3x) with dynamic top/bottom padding so edges remain reachable!
            val cachedRatios = remember(state.gid) { mutableStateMapOf<Int, Float>() }
            val tallPageSpecs = remember(state.gid) { mutableStateMapOf<Int, TallPageSpec>() }
            var webtoonScale by remember(state.gid) { mutableFloatStateOf(1f) }
            var webtoonOffsetX by remember(state.gid) { mutableFloatStateOf(0f) }
            var webtoonViewport by remember { mutableStateOf(IntSize.Zero) }

            // Populate lightweight aspect ratios & tall-strip specs cleanly inside LaunchedEffect (never mutate state during remember!)
            LaunchedEffect(state.gid, state.pages) {
                state.pages.forEach { (p, ps) ->
                    val media = ps.media ?: return@forEach
                    if (media.sourceWidth > 0 && media.sourceHeight > 0) {
                        cachedRatios[p] = (media.sourceWidth.toFloat() / media.sourceHeight.toFloat()).coerceIn(0.05f, 3f)
                    }
                    if (media.isTallWebtoon && media.supportsRegionTiling && media.sourceWidth > 0 && media.sourceHeight > 0) {
                        val spec = TallPageSpec(
                            srcW = media.sourceWidth,
                            srcH = media.sourceHeight,
                            file = media.file,
                            fileMod = media.fileLastModified,
                            sampleSize = if (media.sourceWidth > 2048) 2 else 1,
                        )
                        if (tallPageSpecs[p] != spec) {
                            tallPageSpecs[p] = spec
                        }
                    }
                }
            }

            // Recompute rows ONLY when tallPageSpecs actually adds/updates a tall page — zero churn on normal page loads!
            val tallSpecsSnapshot = tallPageSpecs.toMap()
            val rows = remember(state.gid, totalPages, tallSpecsSnapshot) {
                buildList {
                    for (p in 1..totalPages) {
                        val spec = tallSpecsSnapshot[p]
                        if (spec != null) {
                            val stripH = 1400
                            var top = 0
                            var stripIdx = 0
                            while (top < spec.srcH) {
                                val nextBottom = (top + stripH).coerceAtMost(spec.srcH)
                                val effectiveBottom = if (spec.srcH - nextBottom in 1..360) spec.srcH else nextBottom
                                add(
                                    WebtoonRow.TallStrip(
                                        pageIndex = p,
                                        stripIndex = stripIdx++,
                                        top = top,
                                        bottom = effectiveBottom,
                                        srcW = spec.srcW,
                                        srcH = spec.srcH,
                                        file = spec.file,
                                        fileMod = spec.fileMod,
                                        sampleSize = spec.sampleSize,
                                    )
                                )
                                top = effectiveBottom
                            }
                        } else {
                            add(WebtoonRow.SinglePage(p))
                        }
                    }
                }
            }
            val pageToFirstRowIdx = remember(rows) {
                val map = HashMap<Int, Int>(totalPages)
                rows.forEachIndexed { idx, row ->
                    if (row.pageIndex !in map) map[row.pageIndex] = idx
                }
                map
            }
            val listState = rememberLazyListState(
                initialFirstVisibleItemIndex = pageToFirstRowIdx[state.currentPage]
                    ?: (state.currentPage - 1).coerceIn(0, (rows.size - 1).coerceAtLeast(0)),
            )
            val currentRows by rememberUpdatedState(rows)
            val currentPageToRow by rememberUpdatedState(pageToFirstRowIdx)

            // Auto-hide HUD on Webtoon scroll
            LaunchedEffect(listState) {
                snapshotFlow { listState.isScrollInProgress }
                    .distinctUntilChanged()
                    .collect { scrolling ->
                        if (scrolling && state.showHud) controller.setReaderHudVisible(false)
                    }
            }

            // Smooth 60fps Hands-Free Auto-Scroll in Webtoon mode (stops automatically at bottom or on user touch)
            LaunchedEffect(autoScrollActive, uiPrefs.autoScrollSpeed, listState) {
                if (!autoScrollActive) return@LaunchedEffect
                var lastFrameNs = 0L
                while (autoScrollActive) {
                    withFrameNanos { frameNs ->
                        if (lastFrameNs != 0L) {
                            val dtSec = ((frameNs - lastFrameNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                            val pxPerSec = 110f + uiPrefs.autoScrollSpeed.coerceIn(1, 10) * 65f
                            val delta = pxPerSec * dtSec
                            if (delta > 0f) {
                                val consumed = listState.dispatchRawDelta(delta)
                                if (consumed < delta * 0.1f && !listState.canScrollForward) {
                                    autoScrollActive = false
                                }
                            }
                        }
                        lastFrameNs = frameNs
                    }
                }
            }

            // Smooth viewport-height scrolling for hardware volume keys in Webtoon mode
            LaunchedEffect(volumeKeyEvents, uiPrefs.volumeKeyPaging) {
                volumeKeyEvents.collect { delta ->
                    if (!uiPrefs.volumeKeyPaging) return@collect
                    val step = (webtoonViewport.height.takeIf { it > 0 } ?: 1400) * 0.82f
                    listState.animateScrollBy(delta * step)
                }
            }

            // Programmatic jumps (Slider / Prev / Next / Jump-to-Page dialog) — consumed once!
            LaunchedEffect(state.jumpToPageEvent) {
                val (targetPage, nonce) = state.jumpToPageEvent ?: return@LaunchedEffect
                controller.consumeJumpToPageEvent(nonce)
                val rowIdx = currentPageToRow[targetPage] ?: (targetPage - 1).coerceIn(0, (currentRows.size - 1).coerceAtLeast(0))
                listState.scrollToItem(rowIdx)
            }

            // Track dominant visible page across flattened rows without restarting collector when tall strips expand!
            LaunchedEffect(listState, state.gid) {
                snapshotFlow {
                    val activeRows = currentRows
                    val layout = listState.layoutInfo
                    val vpStart = layout.viewportStartOffset
                    val vpEnd = layout.viewportEndOffset
                    val visByPage = HashMap<Int, Int>()
                    layout.visibleItemsInfo.forEach { item ->
                        val row = activeRows.getOrNull(item.index) ?: return@forEach
                        val vis = (minOf(item.offset + item.size, vpEnd) - maxOf(item.offset, vpStart)).coerceAtLeast(0)
                        visByPage[row.pageIndex] = (visByPage[row.pageIndex] ?: 0) + vis
                    }
                    val best = visByPage.maxByOrNull { it.value }?.key
                    (best ?: activeRows.getOrNull(listState.firstVisibleItemIndex)?.pageIndex ?: 1).coerceIn(1, totalPages)
                }
                    .distinctUntilChanged()
                    .collect { pageIdx ->
                        controller.onReaderPageFocused(pageIdx)
                    }
            }

            // Also ensure any other visible pages on screen (>=15% viewport) are loaded promptly
            LaunchedEffect(listState, state.gid) {
                snapshotFlow {
                    val activeRows = currentRows
                    val layout = listState.layoutInfo
                    val vpStart = layout.viewportStartOffset
                    val vpEnd = layout.viewportEndOffset
                    val vpHeight = (vpEnd - vpStart).coerceAtLeast(1)
                    val visByPage = HashMap<Int, Int>()
                    layout.visibleItemsInfo.forEach { item ->
                        val row = activeRows.getOrNull(item.index) ?: return@forEach
                        val vis = (minOf(item.offset + item.size, vpEnd) - maxOf(item.offset, vpStart)).coerceAtLeast(0)
                        visByPage[row.pageIndex] = (visByPage[row.pageIndex] ?: 0) + vis
                    }
                    visByPage.entries
                        .filter { it.value >= vpHeight * 0.15f }
                        .sortedByDescending { it.value }
                        .take(3)
                        .map { it.key }
                }
                    .distinctUntilChanged()
                    .collect { visiblePages ->
                        visiblePages.forEach { p -> controller.ensureReaderPageLoaded(p) }
                    }
            }

            val density = LocalDensity.current
            // Dynamic vertical padding when zoomed keeps top of page 1 & bottom of last page reachable!
            val zoomedVerticalPadDp = remember(webtoonScale, webtoonViewport.height) {
                if (webtoonScale <= 1.02f || webtoonViewport.height <= 0) 0.dp
                else {
                    val extraPx = webtoonViewport.height * (webtoonScale - 1f) / (2f * webtoonScale)
                    with(density) { extraPx.toDp() }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .onSizeChanged { webtoonViewport = it }
                    .pointerInput(state.gid) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                // Intercept 2-finger pinch in Initial pass BEFORE LazyColumn steals vertical drag!
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val pressedCount = event.changes.count { it.pressed }
                                if (pressedCount >= 2) {
                                    val zoomChange = event.calculateZoom()
                                    val panChange = event.calculatePan()
                                    val nextScale = (webtoonScale * zoomChange).coerceIn(1f, 3f)
                                    webtoonScale = nextScale
                                    webtoonOffsetX = if (nextScale > 1.02f) {
                                        val maxX = size.width * (nextScale - 1f) / 2f
                                        (webtoonOffsetX + panChange.x).coerceIn(-maxX, maxX)
                                    } else 0f
                                    event.changes.forEach { if (it.pressed) it.consume() }
                                } else if (pressedCount == 1 && webtoonScale > 1.02f) {
                                    val panChange = event.calculatePan()
                                    if (abs(panChange.x) > abs(panChange.y) * 1.15f) {
                                        val maxX = size.width * (webtoonScale - 1f) / 2f
                                        webtoonOffsetX = (webtoonOffsetX + panChange.x).coerceIn(-maxX, maxX)
                                        event.changes.forEach { if (it.pressed) it.consume() }
                                    } else if (abs(panChange.y) > 0.5f) {
                                        // Synchronous 1/scale raw scroll delta: natural 1:1 zoomed speed with zero coroutine churn!
                                        val scaledDeltaY = -panChange.y / webtoonScale
                                        listState.dispatchRawDelta(scaledDeltaY)
                                        event.changes.forEach { if (it.pressed) it.consume() }
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }
                    .pointerInput(state.gid) {
                        detectTapGestures(
                            onDoubleTap = { tap ->
                                autoScrollActive = false
                                if (webtoonScale > 1.15f) {
                                    webtoonScale = 1f
                                    webtoonOffsetX = 0f
                                } else {
                                    val targetScale = 2.0f
                                    val maxX = size.width * (targetScale - 1f) / 2f
                                    val centered = (size.width / 2f - tap.x) * (targetScale - 1f)
                                    webtoonScale = targetScale
                                    webtoonOffsetX = centered.coerceIn(-maxX, maxX)
                                }
                            },
                            onLongPress = {
                                autoScrollActive = false
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                longPressedPage = state.currentPage
                            },
                            onTap = {
                                if (autoScrollActive) {
                                    autoScrollActive = false
                                } else {
                                    controller.toggleReaderHud()
                                }
                            },
                        )
                    },
            ) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(vertical = zoomedVerticalPadDp),
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = webtoonScale
                            scaleY = webtoonScale
                            translationX = webtoonOffsetX
                        },
                ) {
                    items(items = rows, key = { it.key }) { row ->
                        when (row) {
                            is WebtoonRow.SinglePage -> {
                                val pageIndex = row.pageIndex
                                val isPrimary = pageIndex == state.currentPage
                                val pageState = state.pages[pageIndex] ?: ReaderPageState(pageIndex, isLoading = isPrimary)
                                LaunchedEffect(state.gid, pageIndex, isPrimary, pageState.hasContent, pageState.isLoading, pageState.error) {
                                    if (isPrimary && !pageState.hasContent && !pageState.isLoading && pageState.error.isBlank()) {
                                        controller.ensureReaderPageLoaded(pageIndex)
                                    }
                                }
                                WebtoonPageItem(
                                    engine = controller.engine,
                                    pageState = pageState,
                                    isFocused = isPrimary,
                                    autoCropMargins = uiPrefs.autoCropMargins,
                                    cachedRatio = cachedRatios[pageIndex],
                                    onRetryNl = { controller.ensureReaderPageLoaded(pageIndex, forceNlReload = true) },
                                    isLoggedIn = isLoggedIn,
                                    onOpenLogin = onOpenLogin,
                                )
                            }
                            is WebtoonRow.TallStrip -> {
                                val fallbackBmp = state.pages[row.pageIndex]?.bitmap
                                TallWebtoonSingleStripItem(
                                    engine = controller.engine,
                                    row = row,
                                    fallbackBitmap = fallbackBmp,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Optional OLED Dimming overlay for comfortable pitch-black night reading
        if (uiPrefs.oledDimAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = uiPrefs.oledDimAlpha.coerceIn(0f, 0.75f))),
            )
        }

        // Floating Hands-Free Auto-Scroll indicator pill (tap anywhere on it to pause immediately)
        if (autoScrollActive && !state.showHud) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .padding(top = 10.dp, end = 12.dp)
                    .clickable { autoScrollActive = false },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Pause, contentDescription = "暂停自动阅读", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (state.mode == ReaderMode.WEBTOON) "自动滚屏 ×${uiPrefs.autoScrollSpeed} · 点此停" else "自动翻页 ×${uiPrefs.autoScrollSpeed} · 点此停",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        // 4-Corner Minimalist Floating HUD
        if (uiPrefs.showCornerHud && !state.showHud) {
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

        // Animated Top Glass HUD (with statusBarsPadding + displayCutoutPadding + pointer consumption)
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
                IconButton(
                    onClick = {
                        autoScrollActive = !autoScrollActive
                        if (autoScrollActive) controller.setReaderHudVisible(false)
                    },
                ) {
                    Icon(
                        if (autoScrollActive) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = "自动滚屏/翻页",
                        tint = if (autoScrollActive) MaterialTheme.colorScheme.primary else Color.White,
                    )
                }
                IconButton(
                    onClick = {
                        val added = controller.toggleReaderPageBookmark(state.currentPage)
                        Toast.makeText(
                            context,
                            if (added) "已加入单页书签 (P${state.currentPage})" else "已取消该页书签",
                            Toast.LENGTH_SHORT,
                        ).show()
                    },
                ) {
                    Icon(
                        if (currentPageBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        contentDescription = "单页书签",
                        tint = if (currentPageBookmarked) OledColors.Warning else Color.White,
                    )
                }
                if (isLoggedIn) {
                    val isFav = state.favoriteSlot != null
                    IconButton(
                        onClick = {
                            if (isFav) {
                                // Prevent accidental 1-tap unfavorite wiping user's custom folder & note!
                                showUnfavoriteConfirm = true
                            } else {
                                controller.updateGalleryFavorite(
                                    gid = state.gid,
                                    token = state.token,
                                    favcat = 0,
                                ) { _, msg ->
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                    ) {
                        Icon(
                            if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "收藏",
                            tint = if (isFav) OledColors.Danger else Color.White,
                        )
                    }
                }
                IconButton(onClick = { showSettingsSheet = true }) {
                    Icon(Icons.Rounded.Tune, contentDescription = "阅读设置", tint = Color.White)
                }
            }
        }

        // Animated Bottom Glass Scrubber Bar + Flagship Floating Thumbnail Preview Bubble!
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
                // Live Scrubber Preview Bubble (0 extra network: uses cached sprite or decoded page bitmap!)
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
                            Icon(Icons.AutoMirrored.Filled.NavigateBefore, contentDescription = if (isRtl) "下一页" else "上一页", tint = Color.White)
                        }
                        Slider(
                            value = sliderValue.coerceIn(1f, maxOf(2, totalPages).toFloat()),
                            enabled = totalPages > 1,
                            onValueChange = { v ->
                                val raw = v.roundToInt().coerceIn(1, totalPages)
                                scrubbingPage = if (isRtl) (totalPages + 1 - raw) else raw
                            },
                            onValueChangeFinished = {
                                val commit = scrubbingPage
                                scrubbingPage = null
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
                            Icon(Icons.AutoMirrored.Filled.NavigateNext, contentDescription = if (isRtl) "上一页" else "下一页", tint = Color.White)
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
                            modifier = Modifier.clickable { showJumpDialog = true },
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

    // Unfavorite confirmation dialog (prevents accidental tap from erasing folder + note)
    if (showUnfavoriteConfirm) {
        AlertDialog(
            onDismissRequest = { showUnfavoriteConfirm = false },
            containerColor = OledColors.Surface,
            title = { Text("取消收藏此画廊？", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = { Text("取消收藏会移除其所在收藏夹分类与收藏备注。", color = OledColors.TextSecondary, fontSize = 12.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        showUnfavoriteConfirm = false
                        controller.updateGalleryFavorite(gid = state.gid, token = state.token, favcat = null) { _, msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    },
                ) { Text("确认取消") }
            },
            dismissButton = {
                TextButton(onClick = { showUnfavoriteConfirm = false }) { Text("保留收藏") }
            },
        )
    }

    // Jump-to-Page Dialog
    if (showJumpDialog) {
        var pageInput by remember { mutableStateOf(state.currentPage.toString()) }
        AlertDialog(
            onDismissRequest = { showJumpDialog = false },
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
                        showJumpDialog = false
                        if (target != null) {
                            controller.jumpToReaderPage(target)
                            controller.setReaderHudVisible(false)
                        }
                    },
                ) { Text("跳转") }
            },
            dismissButton = {
                TextButton(onClick = { showJumpDialog = false }) { Text("取消") }
            },
        )
    }

    // Long-Press Page Context Sheet (Save / Share / Bookmark / Reverse Image Search / nl Retry / Metadata)
    longPressedPage?.let { targetPage ->
        val ps = state.pages[targetPage]
        val media = ps?.media
        val res = ps?.result
        val isTargetBookmarked = pageBookmarks.any { it.gid == state.gid && it.pageIndex == targetPage }
        ModalBottomSheet(
            onDismissRequest = { longPressedPage = null },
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
                        longPressedPage = null
                        Toast.makeText(context, if (added) "已加入单页书签 (P$targetPage)" else "已取消该页书签", Toast.LENGTH_SHORT).show()
                    }
                    ReaderQuickActionChip(icon = Icons.Rounded.Download, label = "保存相册") {
                        longPressedPage = null
                        controller.onReaderPageFocused(targetPage)
                        controller.saveCurrentPageToGallery(context) { _, msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    }
                    ReaderQuickActionChip(icon = Icons.Rounded.Share, label = "分享此页") {
                        longPressedPage = null
                        controller.onReaderPageFocused(targetPage)
                        controller.shareCurrentPage(context, onBeforeStartActivity = suppressAutoLock) { ok, msg ->
                            if (!ok && msg.isNotBlank()) Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    }
                    ReaderQuickActionChip(icon = Icons.Rounded.ImageSearch, label = "以图搜本") {
                        longPressedPage = null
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
                        longPressedPage = null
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
                        longPressedPage = null
                        controller.ensureReaderPageLoaded(targetPage, forceNlReload = true)
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }

    // Bottom Settings Sheet inside Reader (5 modes, Origin Image, Double-Page cover offset, Auto-Crop, Auto-Scroll, Brightness, Bg)
    if (showSettingsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSettingsSheet = false },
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
                            showSettingsSheet = false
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
                            showSettingsSheet = false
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
                                    showSettingsSheet = false
                                    controller.setReaderHudVisible(false)
                                    autoScrollActive = true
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
}

@Composable
private fun ReaderQuickActionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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

@Composable
private fun PagerPageCanvas(
    gid: Long,
    engine: IgonsoEngine,
    pageState: ReaderPageState,
    isFocused: Boolean,
    tapToTurn: Boolean,
    autoCropMargins: Boolean,
    onPinchStateChanged: (Boolean) -> Unit,
    onTapLeft: () -> Unit,
    onTapRight: () -> Unit,
    onTapCenter: () -> Unit,
    onLongPress: () -> Unit,
    onRetryNl: () -> Unit,
    isLoggedIn: Boolean,
    onOpenLogin: () -> Unit,
) {
    val density = LocalDensity.current
    val animScope = rememberCoroutineScope()
    val scaleAnim = remember(gid, pageState.pageIndex) { Animatable(1f) }
    val offsetXAnim = remember(gid, pageState.pageIndex) { Animatable(0f) }
    val offsetYAnim = remember(gid, pageState.pageIndex) { Animatable(0f) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    val media = pageState.media

    val activeCrop by produceState<NormalizedCropRect?>(
        initialValue = if (autoCropMargins) media?.cropBounds else null,
        key1 = media?.file?.absolutePath,
        key2 = autoCropMargins,
    ) {
        if (!autoCropMargins || media == null) {
            value = null
            return@produceState
        }
        value = media.cropBounds ?: engine.computeCropBoundsForFile(media.file)
    }

    val cropBoostScale = remember(activeCrop) {
        val c = activeCrop?.takeIf { it.hasTrim } ?: return@remember 1f
        (1f / maxOf(c.widthFraction, c.heightFraction)).coerceIn(1f, 1.32f)
    }
    val cropShiftXFrac = remember(activeCrop) {
        val c = activeCrop?.takeIf { it.hasTrim } ?: return@remember 0f
        0.5f - (c.left + c.right) / 2f
    }
    val cropShiftYFrac = remember(activeCrop) {
        val c = activeCrop?.takeIf { it.hasTrim } ?: return@remember 0f
        0.5f - (c.top + c.bottom) / 2f
    }

    val scale = scaleAnim.value
    val offset = Offset(offsetXAnim.value, offsetYAnim.value)

    fun maxBounds(targetScale: Float): Pair<Float, Float> {
        if (targetScale <= 1.02f || viewportSize.width <= 0 || viewportSize.height <= 0) return 0f to 0f
        val vw = viewportSize.width.toFloat()
        val vh = viewportSize.height.toFloat()
        val srcW = (media?.sourceWidth ?: viewportSize.width).coerceAtLeast(1).toFloat()
        val srcH = (media?.sourceHeight ?: viewportSize.height).coerceAtLeast(1).toFloat()
        val fitScale = minOf(vw / srcW, vh / srcH)
        val baseW = srcW * fitScale
        val baseH = srcH * fitScale
        val maxX = ((baseW * targetScale - vw) / 2f).coerceAtLeast(0f)
        val maxY = ((baseH * targetScale - vh) / 2f).coerceAtLeast(0f)
        return maxX to maxY
    }

    fun clampOffset(raw: Offset, targetScale: Float): Offset {
        val (maxX, maxY) = maxBounds(targetScale)
        return Offset(raw.x.coerceIn(-maxX, maxX), raw.y.coerceIn(-maxY, maxY))
    }

    // Reset zoom cleanly when swiping away from this page
    LaunchedEffect(isFocused) {
        if (!isFocused && scaleAnim.value > 1f) {
            scaleAnim.snapTo(1f)
            offsetXAnim.snapTo(0f)
            offsetYAnim.snapTo(0f)
            onPinchStateChanged(false)
        }
    }

    // Re-clamp pan offset whenever viewport rotates or resizes
    LaunchedEffect(viewportSize) {
        if (scaleAnim.value > 1.02f) {
            val clamped = clampOffset(Offset(offsetXAnim.value, offsetYAnim.value), scaleAnim.value)
            offsetXAnim.snapTo(clamped.x)
            offsetYAnim.snapTo(clamped.y)
        }
    }

    // Flicker-free HD Region Overlay routed through engine's shared decoder pool + LRU tile cache!
    // Retains previous HD tile smoothly scaled to current transform while new tile decodes -> zero blurry flash!
    var lastHdTile by remember(gid, pageState.pageIndex, media?.file?.absolutePath) {
        mutableStateOf<ZoomedTilePayload?>(null)
    }
    LaunchedEffect(media?.file?.absolutePath, scale, offset, viewportSize) {
        if (media == null || !media.supportsRegionTiling || scale < 1.8f || viewportSize.width <= 0 || viewportSize.height <= 0) {
            lastHdTile = null
            return@LaunchedEffect
        }
        val targetScale = scale
        val targetOffset = offset
        delay(120L)
        val decoded = decodeZoomedViewportRegion(
            engine = engine,
            file = media.file,
            srcW = media.sourceWidth,
            srcH = media.sourceHeight,
            viewW = viewportSize.width.toFloat(),
            viewH = viewportSize.height.toFloat(),
            scale = targetScale,
            offset = targetOffset,
        )
        if (decoded != null) {
            lastHdTile = decoded
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { viewportSize = it }
            .pointerInput(gid, pageState.pageIndex, media?.sourceWidth, media?.sourceHeight) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var hadMultiTouch = false
                    try {
                        do {
                            val event = awaitPointerEvent()
                            val pressedCount = event.changes.count { it.pressed }
                            if (pressedCount >= 2) {
                                if (!hadMultiTouch) {
                                    hadMultiTouch = true
                                    onPinchStateChanged(true)
                                }
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = true)
                                val prevScale = scaleAnim.value
                                val nextScale = (prevScale * zoomChange).coerceIn(1f, 5f)
                                val scaleRatio = nextScale / prevScale.coerceAtLeast(0.01f)
                                val cx = centroid.x - size.width / 2f
                                val cy = centroid.y - size.height / 2f
                                val adjusted = Offset(
                                    x = (offsetXAnim.value - cx) * scaleRatio + cx + panChange.x,
                                    y = (offsetYAnim.value - cy) * scaleRatio + cy + panChange.y,
                                )
                                val clamped = clampOffset(adjusted, nextScale)
                                animScope.launch {
                                    scaleAnim.snapTo(nextScale)
                                    offsetXAnim.snapTo(clamped.x)
                                    offsetYAnim.snapTo(clamped.y)
                                }
                                event.changes.forEach { it.consume() }
                            } else if (hadMultiTouch) {
                                event.changes.forEach { it.consume() }
                            } else if (pressedCount == 1 && scaleAnim.value > 1.02f) {
                                val panChange = event.calculatePan()
                                if (panChange != Offset.Zero) {
                                    val curX = offsetXAnim.value
                                    val curY = offsetYAnim.value
                                    val (maxX, _) = maxBounds(scaleAnim.value)
                                    val horizontalSwipe = abs(panChange.x) > abs(panChange.y) * 1.15f
                                    val atLeftEdge = panChange.x > 0f && curX >= maxX - 1.5f
                                    val atRightEdge = panChange.x < 0f && curX <= -maxX + 1.5f
                                    // Native edge handoff: hitting ±maxX lets HorizontalPager swipe cleanly to adjacent page!
                                    if (horizontalSwipe && (atLeftEdge || atRightEdge)) {
                                        // Do not consume -> HorizontalPager takes over natively!
                                    } else {
                                        val next = clampOffset(Offset(curX + panChange.x, curY + panChange.y), scaleAnim.value)
                                        animScope.launch {
                                            offsetXAnim.snapTo(next.x)
                                            offsetYAnim.snapTo(next.y)
                                        }
                                        event.changes.forEach { if (it.pressed) it.consume() }
                                    }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    } finally {
                        if (hadMultiTouch) onPinchStateChanged(false)
                    }
                }
            }
            .pointerInput(gid, pageState.pageIndex, tapToTurn, media?.sourceWidth, media?.sourceHeight) {
                detectTapGestures(
                    onDoubleTap = { tap ->
                        val animSpec = tween<Float>(durationMillis = 220, easing = FastOutSlowInEasing)
                        if (scaleAnim.value > 1.2f) {
                            animScope.launch {
                                launch { scaleAnim.animateTo(1f, animSpec) }
                                launch { offsetXAnim.animateTo(0f, animSpec) }
                                launch { offsetYAnim.animateTo(0f, animSpec) }
                            }
                        } else {
                            val targetScale = 2.5f
                            val centered = Offset(
                                x = (size.width / 2f - tap.x) * (targetScale - 1f),
                                y = (size.height / 2f - tap.y) * (targetScale - 1f),
                            )
                            val clamped = clampOffset(centered, targetScale)
                            animScope.launch {
                                launch { scaleAnim.animateTo(targetScale, animSpec) }
                                launch { offsetXAnim.animateTo(clamped.x, animSpec) }
                                launch { offsetYAnim.animateTo(clamped.y, animSpec) }
                            }
                        }
                    },
                    onLongPress = { onLongPress() },
                    onTap = { tap ->
                        if (scaleAnim.value > 1.15f || !tapToTurn) {
                            onTapCenter()
                            return@detectTapGestures
                        }
                        val width = size.width.toFloat()
                        when {
                            tap.x < width * 0.28f -> onTapLeft()
                            tap.x > width * 0.72f -> onTapRight()
                            else -> onTapCenter()
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        when {
            media?.animatedDrawable != null -> {
                AnimatedPageView(
                    drawable = media.animatedDrawable,
                    isFocused = isFocused,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale,
                            translationX = offset.x,
                            translationY = offset.y,
                        ),
                )
            }
            pageState.bitmap != null -> {
                val bmp = pageState.bitmap!!
                val imgBmp = remember(bmp) { bmp.asImageBitmap() }
                val effectiveScale = scale * cropBoostScale
                val cropTx = if (viewportSize.width > 0) cropShiftXFrac * viewportSize.width * effectiveScale else 0f
                val cropTy = if (viewportSize.height > 0) cropShiftYFrac * viewportSize.height * effectiveScale else 0f
                Image(
                    bitmap = imgBmp,
                    contentDescription = "Page ${pageState.pageIndex}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(
                            scaleX = effectiveScale,
                            scaleY = effectiveScale,
                            translationX = offset.x + cropTx,
                            translationY = offset.y + cropTy,
                        ),
                )
                // Reproject the latest HD tile dynamically into current screen space (works seamlessly with Auto-Crop too!)
                val activeHd = lastHdTile?.takeIf { !it.bitmap.isRecycled }
                if (activeHd != null && scale >= 1.6f && viewportSize.width > 0 && viewportSize.height > 0) {
                    val vw = viewportSize.width.toFloat()
                    val vh = viewportSize.height.toFloat()
                    val fitScale = minOf(vw / activeHd.srcW.toFloat(), vh / activeHd.srcH.toFloat())
                    val drawnW = activeHd.srcW * fitScale * effectiveScale
                    val drawnH = activeHd.srcH * fitScale * effectiveScale
                    val imgLeft = (vw - drawnW) / 2f + offset.x + cropTx
                    val imgTop = (vh - drawnH) / 2f + offset.y + cropTy
                    val dstLeft = imgLeft + (activeHd.srcLeft.toFloat() / activeHd.srcW.toFloat()) * drawnW
                    val dstTop = imgTop + (activeHd.srcTop.toFloat() / activeHd.srcH.toFloat()) * drawnH
                    val dstW = ((activeHd.srcRight - activeHd.srcLeft).toFloat() / activeHd.srcW.toFloat() * drawnW).coerceAtLeast(1f)
                    val dstH = ((activeHd.srcBottom - activeHd.srcTop).toFloat() / activeHd.srcH.toFloat() * drawnH).coerceAtLeast(1f)
                    val hdImg = remember(activeHd.bitmap) { activeHd.bitmap.asImageBitmap() }
                    Image(
                        bitmap = hdImg,
                        contentDescription = "Page ${pageState.pageIndex} HD",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .offset { IntOffset(dstLeft.roundToInt(), dstTop.roundToInt()) }
                            .size(
                                width = with(density) { dstW.toDp() },
                                height = with(density) { dstH.toDp() },
                            ),
                    )
                }
            }
            pageState.error.isNotBlank() -> {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(pageState.error, color = OledColors.Danger, fontSize = 13.sp)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = onRetryNl) {
                        Text("强制 ?nl= 换 H@H 节点重试")
                    }
                    if (!isLoggedIn) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = onOpenLogin) {
                            Text("登录 E 站账号开启官方 H@H 优化", fontSize = 12.sp)
                        }
                    }
                }
            }
            pageState.isLoading -> {
                val ph = pageState.placeholderSprite?.takeIf { !it.isRecycled }
                if (ph != null) {
                    val phImg = remember(ph) { ph.asImageBitmap() }
                    Image(
                        bitmap = phImg,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .blur(6.dp)
                            .alpha(0.55f),
                    )
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color.Black.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, OledColors.Hairline),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                    ) {
                        CircularProgressIndicator(strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = pageState.statusText.ifBlank { "正在加载第 ${pageState.pageIndex} 页..." },
                            color = Color.White.copy(alpha = 0.88f),
                            fontSize = 12.sp,
                        )
                    }
                }
            }
            else -> {
                val ph = pageState.placeholderSprite?.takeIf { !it.isRecycled }
                if (ph != null) {
                    val phImg = remember(ph) { ph.asImageBitmap() }
                    Image(
                        bitmap = phImg,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .blur(6.dp)
                            .alpha(0.45f),
                    )
                }
                OutlinedButton(onClick = onRetryNl) {
                    Text("点击加载第 ${pageState.pageIndex} 页", fontSize = 12.sp)
                }
            }
        }
    }
}

/** Side-by-side Double-Page Spread canvas with smooth pinch/double-tap zoom, edge handoff, and per-side long-press! */
@Composable
private fun DoublePageSpreadCanvas(
    gid: Long,
    engine: IgonsoEngine,
    leftState: ReaderPageState,
    rightState: ReaderPageState,
    isFocused: Boolean,
    tapToTurn: Boolean,
    autoCropMargins: Boolean,
    onPinchStateChanged: (Boolean) -> Unit,
    onTapLeft: () -> Unit,
    onTapRight: () -> Unit,
    onTapCenter: () -> Unit,
    onLongPressPage: (Int) -> Unit,
    onRetryNl: (Int) -> Unit,
) {
    val animScope = rememberCoroutineScope()
    val scaleAnim = remember(gid, leftState.pageIndex, rightState.pageIndex) { Animatable(1f) }
    val offsetXAnim = remember(gid, leftState.pageIndex, rightState.pageIndex) { Animatable(0f) }
    val offsetYAnim = remember(gid, leftState.pageIndex, rightState.pageIndex) { Animatable(0f) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    fun clampSpread(raw: Offset, s: Float): Offset {
        if (s <= 1.02f || viewportSize.width <= 0 || viewportSize.height <= 0) return Offset.Zero
        val maxX = (viewportSize.width * (s - 1f) / 2f).coerceAtLeast(0f)
        val maxY = (viewportSize.height * (s - 1f) / 2f).coerceAtLeast(0f)
        return Offset(raw.x.coerceIn(-maxX, maxX), raw.y.coerceIn(-maxY, maxY))
    }

    LaunchedEffect(isFocused) {
        if (!isFocused && scaleAnim.value > 1f) {
            scaleAnim.snapTo(1f)
            offsetXAnim.snapTo(0f)
            offsetYAnim.snapTo(0f)
            onPinchStateChanged(false)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { viewportSize = it }
            .pointerInput(gid, leftState.pageIndex, rightState.pageIndex) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var hadMulti = false
                    try {
                        do {
                            val event = awaitPointerEvent()
                            val count = event.changes.count { it.pressed }
                            if (count >= 2) {
                                if (!hadMulti) {
                                    hadMulti = true
                                    onPinchStateChanged(true)
                                }
                                val nextScale = (scaleAnim.value * event.calculateZoom()).coerceIn(1f, 4f)
                                val pan = event.calculatePan()
                                val clamped = clampSpread(Offset(offsetXAnim.value + pan.x, offsetYAnim.value + pan.y), nextScale)
                                animScope.launch {
                                    scaleAnim.snapTo(nextScale)
                                    offsetXAnim.snapTo(clamped.x)
                                    offsetYAnim.snapTo(clamped.y)
                                }
                                event.changes.forEach { it.consume() }
                            } else if (hadMulti) {
                                event.changes.forEach { it.consume() }
                            } else if (count == 1 && scaleAnim.value > 1.02f) {
                                val pan = event.calculatePan()
                                val maxX = (size.width * (scaleAnim.value - 1f) / 2f).coerceAtLeast(0f)
                                val horiz = abs(pan.x) > abs(pan.y) * 1.15f
                                val atEdge = (pan.x > 0f && offsetXAnim.value >= maxX - 1.5f) ||
                                    (pan.x < 0f && offsetXAnim.value <= -maxX + 1.5f)
                                if (!(horiz && atEdge)) {
                                    val clamped = clampSpread(Offset(offsetXAnim.value + pan.x, offsetYAnim.value + pan.y), scaleAnim.value)
                                    animScope.launch {
                                        offsetXAnim.snapTo(clamped.x)
                                        offsetYAnim.snapTo(clamped.y)
                                    }
                                    event.changes.forEach { if (it.pressed) it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    } finally {
                        if (hadMulti) onPinchStateChanged(false)
                    }
                }
            }
            .pointerInput(gid, leftState.pageIndex, rightState.pageIndex, tapToTurn) {
                detectTapGestures(
                    onDoubleTap = { tap ->
                        val spec = tween<Float>(220, easing = FastOutSlowInEasing)
                        if (scaleAnim.value > 1.2f) {
                            animScope.launch {
                                launch { scaleAnim.animateTo(1f, spec) }
                                launch { offsetXAnim.animateTo(0f, spec) }
                                launch { offsetYAnim.animateTo(0f, spec) }
                            }
                        } else {
                            val target = 2.2f
                            val clamped = clampSpread(
                                Offset((size.width / 2f - tap.x) * (target - 1f), (size.height / 2f - tap.y) * (target - 1f)),
                                target,
                            )
                            animScope.launch {
                                launch { scaleAnim.animateTo(target, spec) }
                                launch { offsetXAnim.animateTo(clamped.x, spec) }
                                launch { offsetYAnim.animateTo(clamped.y, spec) }
                            }
                        }
                    },
                    onLongPress = { pos ->
                        onLongPressPage(if (pos.x < size.width / 2f) leftState.pageIndex else rightState.pageIndex)
                    },
                    onTap = { tap ->
                        if (scaleAnim.value > 1.15f || !tapToTurn) {
                            onTapCenter()
                            return@detectTapGestures
                        }
                        when {
                            tap.x < size.width * 0.28f -> onTapLeft()
                            tap.x > size.width * 0.72f -> onTapRight()
                            else -> onTapCenter()
                        }
                    },
                )
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scaleAnim.value,
                    scaleY = scaleAnim.value,
                    translationX = offsetXAnim.value,
                    translationY = offsetYAnim.value,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SpreadHalfPane(
                engine = engine,
                pageState = leftState,
                isFocused = isFocused,
                autoCropMargins = autoCropMargins,
                alignment = Alignment.CenterEnd,
                onRetryNl = { onRetryNl(leftState.pageIndex) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            SpreadHalfPane(
                engine = engine,
                pageState = rightState,
                isFocused = isFocused,
                autoCropMargins = autoCropMargins,
                alignment = Alignment.CenterStart,
                onRetryNl = { onRetryNl(rightState.pageIndex) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun SpreadHalfPane(
    engine: IgonsoEngine,
    pageState: ReaderPageState,
    isFocused: Boolean,
    autoCropMargins: Boolean,
    alignment: Alignment,
    onRetryNl: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val media = pageState.media
    val activeCrop by produceState<NormalizedCropRect?>(
        initialValue = if (autoCropMargins) media?.cropBounds else null,
        key1 = media?.file?.absolutePath,
        key2 = autoCropMargins,
    ) {
        if (!autoCropMargins || media == null) {
            value = null
            return@produceState
        }
        value = media.cropBounds ?: engine.computeCropBoundsForFile(media.file)
    }
    val cropBoost = remember(activeCrop) {
        val c = activeCrop?.takeIf { it.hasTrim } ?: return@remember 1f
        (1f / maxOf(c.widthFraction, c.heightFraction)).coerceIn(1f, 1.28f)
    }

    Box(modifier = modifier.clipToBounds(), contentAlignment = alignment) {
        when {
            media?.animatedDrawable != null -> AnimatedPageView(
                drawable = media.animatedDrawable,
                isFocused = isFocused,
                modifier = Modifier.fillMaxSize(),
            )
            pageState.bitmap != null -> {
                val imgBmp = remember(pageState.bitmap) { pageState.bitmap!!.asImageBitmap() }
                Image(
                    bitmap = imgBmp,
                    contentDescription = "Page ${pageState.pageIndex}",
                    contentScale = ContentScale.Fit,
                    alignment = alignment,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(scaleX = cropBoost, scaleY = cropBoost),
                )
            }
            pageState.error.isNotBlank() -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.align(Alignment.Center).padding(10.dp),
            ) {
                Text("P${pageState.pageIndex}: 失败", color = OledColors.Danger, fontSize = 11.sp)
                Spacer(Modifier.height(6.dp))
                OutlinedButton(onClick = onRetryNl) { Text("重拉", fontSize = 11.sp) }
            }
            else -> CircularProgressIndicator(
                strokeWidth = 2.dp,
                modifier = Modifier.align(Alignment.Center).size(22.dp),
            )
        }
    }
}

@Composable
private fun WebtoonPageItem(
    engine: IgonsoEngine,
    pageState: ReaderPageState,
    isFocused: Boolean,
    autoCropMargins: Boolean,
    cachedRatio: Float?,
    onRetryNl: () -> Unit,
    isLoggedIn: Boolean,
    onOpenLogin: () -> Unit,
) {
    val media = pageState.media
    val activeCrop by produceState<NormalizedCropRect?>(
        initialValue = if (autoCropMargins) media?.cropBounds else null,
        key1 = media?.file?.absolutePath,
        key2 = autoCropMargins,
    ) {
        if (!autoCropMargins || media == null) {
            value = null
            return@produceState
        }
        value = media.cropBounds ?: engine.computeCropBoundsForFile(media.file)
    }
    val cropBoost = remember(activeCrop) {
        val c = activeCrop?.takeIf { it.hasTrim } ?: return@remember 1f
        (1f / c.widthFraction).coerceIn(1f, 1.32f)
    }
    when {
        media?.animatedDrawable != null -> {
            val ratio = (media.sourceWidth.toFloat() / media.sourceHeight.coerceAtLeast(1).toFloat()).coerceIn(0.35f, 3f)
            AnimatedPageView(
                drawable = media.animatedDrawable,
                isFocused = isFocused,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(ratio),
            )
        }
        pageState.bitmap != null -> {
            val bmp = pageState.bitmap!!
            val imgBmp = remember(bmp) { bmp.asImageBitmap() }
            val ratio = (media!!.sourceWidth.toFloat() / media.sourceHeight.coerceAtLeast(1).toFloat()).coerceIn(0.05f, 3f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(ratio)
                    .clipToBounds(),
            ) {
                Image(
                    bitmap = imgBmp,
                    contentDescription = "Page ${pageState.pageIndex}",
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(scaleX = cropBoost, scaleY = cropBoost),
                )
            }
        }
        else -> {
            val boxMod = if (cachedRatio != null) {
                Modifier.fillMaxWidth().aspectRatio(cachedRatio)
            } else {
                Modifier.fillMaxWidth().height(420.dp)
            }
            Box(
                modifier = boxMod.background(OledColors.Surface),
                contentAlignment = Alignment.Center,
            ) {
                val ph = pageState.placeholderSprite?.takeIf { !it.isRecycled }
                if (ph != null && pageState.error.isBlank()) {
                    val phImg = remember(ph) { ph.asImageBitmap() }
                    Image(
                        bitmap = phImg,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .blur(6.dp)
                            .alpha(0.45f),
                    )
                }
                if (pageState.error.isNotBlank()) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
                        Text("P${pageState.pageIndex}: ${pageState.error}", color = OledColors.Danger, fontSize = 12.sp)
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = onRetryNl) { Text("nl 换线重试", fontSize = 12.sp) }
                        if (!isLoggedIn) {
                            Spacer(Modifier.height(6.dp))
                            OutlinedButton(onClick = onOpenLogin) {
                                Text("登录账号开启官方 H@H 优化", fontSize = 11.sp)
                            }
                        }
                    }
                } else if (pageState.isLoading) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.Black.copy(alpha = 0.68f),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                        ) {
                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = pageState.statusText.ifBlank { "P${pageState.pageIndex}" },
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 11.sp,
                            )
                        }
                    }
                } else {
                    OutlinedButton(onClick = onRetryNl) {
                        Text("加载第 ${pageState.pageIndex} 页", fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

/**
 * Single lazy strip item of a tall Webtoon image (>2.5:1):
 * - Decoded ONLY when this strip enters the LazyColumn viewport (zero 20-strip OOM spike!)
 * - Gracefully falls back to full preview bitmap on formats unsupported by BitmapRegionDecoder (e.g. AVIF)
 */
@Composable
private fun TallWebtoonSingleStripItem(
    engine: IgonsoEngine,
    row: WebtoonRow.TallStrip,
    fallbackBitmap: Bitmap?,
) {
    val stripH = (row.bottom - row.top).coerceAtLeast(1)
    val ratio = (row.srcW.toFloat() / stripH.toFloat()).coerceIn(0.15f, 10f)
    val tileState by produceState<Pair<Bitmap?, Boolean>>(
        initialValue = null to true,
        key1 = row.key,
    ) {
        val decoded = engine.decodeRegionTile(
            file = row.file,
            rect = Rect(0, row.top, row.srcW, row.bottom),
            sampleSize = row.sampleSize,
        )
        value = decoded to false
    }
    val (tile, isDecoding) = tileState
    when {
        tile != null && !tile.isRecycled -> {
            val img = remember(tile) { tile.asImageBitmap() }
            Image(
                bitmap = img,
                contentDescription = "Page ${row.pageIndex} strip ${row.stripIndex + 1}",
                contentScale = ContentScale.FillWidth,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(ratio),
            )
        }
        !isDecoding && row.stripIndex == 0 && fallbackBitmap != null && !fallbackBitmap.isRecycled -> {
            // Fallback for unsupported region-decoder formats (e.g. AVIF): render base bitmap cleanly once
            val fullRatio = (row.srcW.toFloat() / row.srcH.coerceAtLeast(1).toFloat()).coerceIn(0.05f, 3f)
            val img = remember(fallbackBitmap) { fallbackBitmap.asImageBitmap() }
            Image(
                bitmap = img,
                contentDescription = "Page ${row.pageIndex}",
                contentScale = ContentScale.FillWidth,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(fullRatio),
            )
        }
        !isDecoding && fallbackBitmap != null && !fallbackBitmap.isRecycled -> {
            // Subsequent strips already covered by strip 0 fallback
            Spacer(Modifier.height(0.dp))
        }
        else -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(ratio)
                    .background(OledColors.Surface),
            )
        }
    }
}

@Composable
private fun AnimatedPageView(
    drawable: AnimatedImageDrawable,
    isFocused: Boolean,
    modifier: Modifier = Modifier,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(drawable, isFocused, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> if (isFocused) drawable.start()
                Lifecycle.Event.ON_STOP -> drawable.stop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (isFocused && lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            drawable.start()
        } else {
            drawable.stop()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            drawable.stop()
        }
    }
    AndroidView(
        factory = { ctx ->
            ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageDrawable(drawable)
                if (isFocused) drawable.start()
            }
        },
        update = { view ->
            if (view.drawable !== drawable) {
                view.setImageDrawable(drawable)
            }
            if (isFocused) drawable.start() else drawable.stop()
        },
        onRelease = { view ->
            drawable.stop()
            view.setImageDrawable(null)
        },
        modifier = modifier,
    )
}

/**
 * Decodes ONLY the currently visible zoomed viewport via [IgonsoEngine.decodeRegionTile]
 * (shared decoder pool + LRU tile cache, capped <= 2048px on BOTH axes!) and returns source bounds
 * so the UI can smoothly reproject the tile while panning without blurry flicker!
 */
private suspend fun decodeZoomedViewportRegion(
    engine: IgonsoEngine,
    file: File,
    srcW: Int,
    srcH: Int,
    viewW: Float,
    viewH: Float,
    scale: Float,
    offset: Offset,
): ZoomedTilePayload? {
    if (srcW <= 0 || srcH <= 0 || viewW <= 0f || viewH <= 0f) return null
    val fitScale = minOf(viewW / srcW.toFloat(), viewH / srcH.toFloat())
    val baseW = srcW * fitScale
    val baseH = srcH * fitScale
    val drawnW = baseW * scale
    val drawnH = baseH * scale
    val imgLeft = (viewW - drawnW) / 2f + offset.x
    val imgTop = (viewH - drawnH) / 2f + offset.y

    val visLeftPx = (((0f - imgLeft) / drawnW) * srcW).roundToInt().coerceIn(0, srcW - 1)
    val visTopPx = (((0f - imgTop) / drawnH) * srcH).roundToInt().coerceIn(0, srcH - 1)
    val visRightPx = (((viewW - imgLeft) / drawnW) * srcW).roundToInt().coerceIn(visLeftPx + 1, srcW)
    val visBottomPx = (((viewH - imgTop) / drawnH) * srcH).roundToInt().coerceIn(visTopPx + 1, srcH)

    val regionW = visRightPx - visLeftPx
    val regionH = visBottomPx - visTopPx
    if (regionW < 32 || regionH < 32) return null

    // Enforce <= 2048px on BOTH axes (`||`) so ultra-wide/tall zoomed crops never allocate huge bitmaps
    val maxTilePx = minOf(2048, maxOf(viewW.toInt(), viewH.toInt()).coerceAtLeast(1080) * 2)
    var sample = 1
    while ((regionW / sample) > maxTilePx || (regionH / sample) > maxTilePx) {
        sample *= 2
    }

    val bmp = engine.decodeRegionTile(
        file = file,
        rect = Rect(visLeftPx, visTopPx, visRightPx, visBottomPx),
        sampleSize = sample,
    ) ?: return null

    return ZoomedTilePayload(
        bitmap = bmp,
        srcLeft = visLeftPx,
        srcTop = visTopPx,
        srcRight = visRightPx,
        srcBottom = visBottomPx,
        srcW = srcW,
        srcH = srcH,
    )
}
