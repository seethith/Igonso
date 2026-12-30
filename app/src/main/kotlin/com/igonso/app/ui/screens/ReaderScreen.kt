package com.igonso.app.ui.screens

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.os.BatteryManager
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.igonso.app.LocalSuppressAutoLock
import com.igonso.app.ui.screens.reader.DoublePageSpreadCanvas
import com.igonso.app.ui.screens.reader.PagerPageCanvas
import com.igonso.app.ui.screens.reader.ReaderBottomScrubberHud
import com.igonso.app.ui.screens.reader.ReaderCornerMiniHud
import com.igonso.app.ui.screens.reader.ReaderJumpToPageDialog
import com.igonso.app.ui.screens.reader.ReaderPageContextSheet
import com.igonso.app.ui.screens.reader.ReaderSettingsSheet
import com.igonso.app.ui.screens.reader.ReaderTopGlassHud
import com.igonso.app.ui.screens.reader.ReaderUnfavoriteDialog
import com.igonso.app.ui.screens.reader.TallPageSpec
import com.igonso.app.ui.screens.reader.TallWebtoonSingleStripItem
import com.igonso.app.ui.screens.reader.WebtoonPageItem
import com.igonso.app.ui.screens.reader.WebtoonRow
import com.igonso.app.ui.viewmodel.IgonsoController
import com.igonso.app.ui.viewmodel.ReaderMode
import com.igonso.app.ui.viewmodel.ReaderPageState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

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
 * Flagship Immersive OLED Reader coordinator (modularized under `ui/screens/reader/`):
 * - True Edge-to-Edge Immersive Fullscreen (system bars + cutout safe areas + live scrubber preview bubble)
 * - 5 Reading Modes: 页漫 (LTR) / 日漫 (RTL) / 双页对开 (LTR & RTL with smart wide-spread & cover offset) / 条漫
 * - Explicit Full-Res Original Image loader, Per-Gallery Mode Memory, Auto-Crop Scanner White Margins,
 *   Long-Press Page Context Sheet, Hands-Free Auto-Scroll, Independent Brightness, Background Theme & OLED Dimming
 */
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

            LaunchedEffect(pagerState) {
                snapshotFlow { pagerState.isScrollInProgress }
                    .distinctUntilChanged()
                    .collect { scrolling ->
                        if (scrolling && state.showHud) controller.setReaderHudVisible(false)
                    }
            }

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

            LaunchedEffect(volumeKeyEvents, uiPrefs.volumeKeyPaging, totalPages) {
                volumeKeyEvents.collect { delta ->
                    if (!uiPrefs.volumeKeyPaging) return@collect
                    val target = (pagerState.currentPage + delta).coerceIn(0, totalPages - 1)
                    if (target != pagerState.currentPage) {
                        pagerState.animateScrollToPage(target)
                    }
                }
            }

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
            val cachedRatios = remember(state.gid) { mutableStateMapOf<Int, Float>() }
            val tallPageSpecs = remember(state.gid) { mutableStateMapOf<Int, TallPageSpec>() }
            var webtoonScale by remember(state.gid) { mutableFloatStateOf(1f) }
            var webtoonOffsetX by remember(state.gid) { mutableFloatStateOf(0f) }
            var webtoonViewport by remember { mutableStateOf(IntSize.Zero) }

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

            LaunchedEffect(listState) {
                snapshotFlow { listState.isScrollInProgress }
                    .distinctUntilChanged()
                    .collect { scrolling ->
                        if (scrolling && state.showHud) controller.setReaderHudVisible(false)
                    }
            }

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

            LaunchedEffect(volumeKeyEvents, uiPrefs.volumeKeyPaging) {
                volumeKeyEvents.collect { delta ->
                    if (!uiPrefs.volumeKeyPaging) return@collect
                    val step = (webtoonViewport.height.takeIf { it > 0 } ?: 1400) * 0.82f
                    listState.animateScrollBy(delta * step)
                }
            }

            LaunchedEffect(state.jumpToPageEvent) {
                val (targetPage, nonce) = state.jumpToPageEvent ?: return@LaunchedEffect
                controller.consumeJumpToPageEvent(nonce)
                val rowIdx = currentPageToRow[targetPage] ?: (targetPage - 1).coerceIn(0, (currentRows.size - 1).coerceAtLeast(0))
                listState.scrollToItem(rowIdx)
            }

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

        // Floating Hands-Free Auto-Scroll indicator pill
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

        if (uiPrefs.showCornerHud && !state.showHud) {
            ReaderCornerMiniHud(
                state = state,
                uiPrefs = uiPrefs,
                totalPages = totalPages,
                clockAndBattery = clockAndBattery,
            )
        }

        ReaderTopGlassHud(
            state = state,
            uiPrefs = uiPrefs,
            totalPages = totalPages,
            autoScrollActive = autoScrollActive,
            currentPageBookmarked = currentPageBookmarked,
            isLoggedIn = isLoggedIn,
            onBack = onBack,
            onToggleAutoScroll = {
                autoScrollActive = !autoScrollActive
                if (autoScrollActive) controller.setReaderHudVisible(false)
            },
            onToggleBookmark = {
                val added = controller.toggleReaderPageBookmark(state.currentPage)
                Toast.makeText(
                    context,
                    if (added) "已加入单页书签 (P${state.currentPage})" else "已取消该页书签",
                    Toast.LENGTH_SHORT,
                ).show()
            },
            onClickFavorite = {
                if (state.favoriteSlot != null) {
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
            onOpenSettings = { showSettingsSheet = true },
        )

        ReaderBottomScrubberHud(
            controller = controller,
            state = state,
            totalPages = totalPages,
            scrubbingPage = scrubbingPage,
            onScrubbingPageChanged = { scrubbingPage = it },
            onOpenJumpDialog = { showJumpDialog = true },
        )
    }

    if (showUnfavoriteConfirm) {
        ReaderUnfavoriteDialog(
            onDismiss = { showUnfavoriteConfirm = false },
            onConfirmUnfavorite = {
                showUnfavoriteConfirm = false
                controller.updateGalleryFavorite(gid = state.gid, token = state.token, favcat = null) { _, msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            },
        )
    }

    if (showJumpDialog) {
        ReaderJumpToPageDialog(
            currentPage = state.currentPage,
            totalPages = totalPages,
            onDismiss = { showJumpDialog = false },
            onJump = { target ->
                controller.jumpToReaderPage(target)
                controller.setReaderHudVisible(false)
            },
        )
    }

    longPressedPage?.let { targetPage ->
        ReaderPageContextSheet(
            context = context,
            controller = controller,
            state = state,
            targetPage = targetPage,
            totalPages = totalPages,
            pageBookmarks = pageBookmarks,
            isLoggedIn = isLoggedIn,
            suppressAutoLock = suppressAutoLock,
            onDismiss = { longPressedPage = null },
            onOpenLogin = onOpenLogin,
            onReverseImageSearchDone = onReverseImageSearchDone,
        )
    }

    if (showSettingsSheet) {
        ReaderSettingsSheet(
            context = context,
            controller = controller,
            state = state,
            uiPrefs = uiPrefs,
            isLoggedIn = isLoggedIn,
            onDismiss = { showSettingsSheet = false },
            onOpenLogin = onOpenLogin,
            onStartAutoScroll = {
                controller.setReaderHudVisible(false)
                autoScrollActive = true
            },
        )
    }
}
