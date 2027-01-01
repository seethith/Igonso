package com.igonso.app.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ManageSearch
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.igonso.app.LocalRequestNotificationPermission
import com.igonso.app.LocalSuppressAutoLock
import com.igonso.app.data.DownloadStatus
import com.igonso.app.ui.components.HitonseeBottomSheet
import com.igonso.app.ui.components.HitonseeTagChip
import com.igonso.app.ui.screens.reader.DoublePageSpreadCanvas
import com.igonso.app.ui.screens.reader.PageHalfSlice
import com.igonso.app.ui.screens.reader.PagerPageCanvas
import com.igonso.app.ui.screens.reader.ReaderBottomScrubberHud
import com.igonso.app.ui.screens.reader.ReaderCornerMiniHud
import com.igonso.app.ui.screens.reader.ReaderFavoriteFolderSheet
import com.igonso.app.ui.screens.reader.ReaderPageContextSheet
import com.igonso.app.ui.screens.reader.ReaderSettingsSheet
import com.igonso.app.ui.screens.reader.ReaderThumbnailGridSheet
import com.igonso.app.ui.screens.reader.ReaderTopGlassHud
import com.igonso.app.ui.screens.reader.ReaderUnfavoriteDialog
import com.igonso.app.ui.screens.reader.TallPageSpec
import com.igonso.app.ui.screens.reader.TallWebtoonSingleStripItem
import com.igonso.app.ui.screens.reader.WebtoonPageItem
import com.igonso.app.ui.screens.reader.WebtoonRow
import com.igonso.app.ui.screens.reader.buildSplitSinglePageSlices
import com.igonso.app.ui.screens.reader.readerGestures
import com.igonso.app.ui.screens.reader.rememberReaderZoomState
import com.igonso.app.ui.theme.OledColors
import com.igonso.app.ui.viewmodel.IgonsoController
import com.igonso.app.ui.viewmodel.ReaderMode
import com.igonso.app.ui.viewmodel.ReaderPageState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val CLICK_PAGE_TURN_ANIMATION_MS = 60

/** 1:1 Hitonsee ease-out-cubic curve for Webtoon tap-to-turn page transitions. */
private val ReaderTapTurnSpec: AnimationSpec<Float> = tween(
    durationMillis = 280,
    easing = CubicBezierEasing(0.215f, 0.61f, 0.355f, 1f),
)

private fun LazyListState.offsetOfVisibleIndex(targetIdx: Int): Float? =
    layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetIdx }?.offset?.toFloat()

private suspend fun LazyListState.alignToIndexTop(targetIdx: Int) {
    val offset = offsetOfVisibleIndex(targetIdx) ?: return
    if (offset != 0f) scrollBy(offset)
}

private suspend fun LazyListState.slideToIndexTop(targetIdx: Int, spec: AnimationSpec<Float>) {
    if (targetIdx == firstVisibleItemIndex) {
        alignToIndexTop(targetIdx)
        return
    }
    val delta = offsetOfVisibleIndex(targetIdx)
    if (delta != null && delta != 0f) {
        animateScrollBy(delta, spec)
        alignToIndexTop(targetIdx)
        return
    }
    if (delta == 0f) {
        alignToIndexTop(targetIdx)
        return
    }
    animateScrollToItem(targetIdx)
    alignToIndexTop(targetIdx)
}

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
 * 1:1 Hitonsee Immersive OLED Reader adapted for E-Hentai/ExHentai:
 * - Unified physics `ReaderZoomState` (rubber-band pinch, VelocityTracker inertial fling, spring double-tap)
 * - 1:1 Hitonsee `ReaderMiniStatusOverlay` (event-driven clock/battery, auto dark text on pure white, zero bottom bar)
 * - 1:1 Hitonsee `ReaderTopBar` (feathered pure black, Favorite click + long-press 10-folder picker, Download)
 * - 1:1 Hitonsee `ToolsBar` (finger-tracking tilted 6dp bubble, live-scrub progress bar, Reset Zoom, 3 naked icons)
 * - 1:1 Hitonsee single-page `ReaderSettingsSheet` (unified brightness/night-dim -75..100, 3 bg swatches, page gap, width %, prefetch)
 * - Preserves E-Hentai superpowers: 5 modes (incl. Double Page), Thumbnail Grid TOC, Long-Press Single-Page Menu (原图/nl/搜图/书签/保存/分享), Tall Webtoon Tiling
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReaderScreen(
    controller: IgonsoController,
    volumeKeyEvents: SharedFlow<Int>,
    onBack: () -> Unit,
    onOpenLogin: () -> Unit = {},
    onReverseImageSearchSession: (String) -> Unit = {},
    onOpenSimilarSearch: (String) -> Unit = {},
    onOpenVersionGallery: (Long, String) -> Unit = { _, _ -> },
) {
    val state by controller.reader.collectAsState()
    val detailState by controller.detail.collectAsState()
    val labState by controller.lab.collectAsState()
    val favState by controller.favorites.collectAsState()
    val uiPrefs by controller.uiPrefs.collectAsState()
    val pageBookmarks by controller.pageBookmarks.collectAsState()
    val downloadTasks by controller.downloadTasks.collectAsState()
    val isLoggedIn = labState.authCookie.isLoggedIn
    val uiScope = rememberCoroutineScope()
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val suppressAutoLock = LocalSuppressAutoLock.current
    val requestNotifPermission = LocalRequestNotificationPermission.current
    val totalPages = state.totalPages.coerceAtLeast(1)
    val matchedDetail = detailState.detail?.takeIf { it.gid == state.gid }

    val zoomState = rememberReaderZoomState()

    var showSettingsSheet by remember { mutableStateOf(false) }
    var showThumbnailsSheet by remember { mutableStateOf(false) }
    var showFavoriteFolderSheet by remember { mutableStateOf(false) }
    var showUnfavoriteConfirm by remember { mutableStateOf(false) }
    var showEndSheet by remember { mutableStateOf(false) }
    var longPressedPage by remember { mutableStateOf<Int?>(null) }
    var autoReadActive by remember { mutableStateOf(false) }
    var showAutoReadBar by remember { mutableStateOf(false) }
    var isProgrammaticJump by remember { mutableStateOf(false) }

    val hasModalOpen = showSettingsSheet || showThumbnailsSheet || showFavoriteFolderSheet ||
        showUnfavoriteConfirm || showEndSheet || longPressedPage != null

    val isDownloaded = remember(downloadTasks, state.gid) {
        downloadTasks.any { it.gid == state.gid && it.status == DownloadStatus.COMPLETED }
    }
    val galleryBookmarks = remember(pageBookmarks, state.gid) {
        pageBookmarks.filter { it.gid == state.gid }.sortedBy { it.pageIndex }
    }
    val readerBackgroundColor = remember(uiPrefs.readerBgMode) {
        when (uiPrefs.readerBgMode) {
            "DARK_GRAY" -> Color(0xFF1C1E24)
            "WHITE" -> Color(0xFFF7F7F7)
            "SEPIA_DARK" -> Color(0xFF16130E)
            else -> Color.Black
        }
    }
    val isLightBackground = uiPrefs.readerBgMode == "WHITE"
    val nightDimAlpha = if (uiPrefs.readerCustomBrightnessEnabled && uiPrefs.readerBrightnessLevel < 0) {
        (-uiPrefs.readerBrightnessLevel / 100f).coerceIn(0f, 0.75f)
    } else 0f

    // Reset zoom cleanly when switching reading mode
    LaunchedEffect(state.mode) {
        zoomState.reset()
    }

    // Note: controller.onReaderExited() is invoked by MainActivity when IgonsoRoute.Reader is
    // actually popped from backStack (NOT here in onDispose), so pushing AccountLogin / Search /
    // Detail on top of Reader preserves the active reading session when returning back!

    // 1:1 Hitonsee Unified Brightness (-75..100: <=0 uses minimum hardware brightness + night dim overlay)
    DisposableEffect(uiPrefs.readerCustomBrightnessEnabled, uiPrefs.readerBrightnessLevel) {
        val window = (context as? Activity)?.window
        if (window != null) {
            val lp = window.attributes
            lp.screenBrightness = if (!uiPrefs.readerCustomBrightnessEnabled) {
                WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            } else if (uiPrefs.readerBrightnessLevel <= 0) {
                0.01f
            } else {
                (uiPrefs.readerBrightnessLevel / 100f).coerceIn(0.01f, 1f)
            }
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

    // Pause hands-free auto-read cleanly when opening HUD or modals
    LaunchedEffect(state.showHud, hasModalOpen) {
        if (state.showHud || hasModalOpen) {
            autoReadActive = false
        }
        if (!state.showHud) {
            showAutoReadBar = false
        }
    }

    // True Immersive Fullscreen: defer initial hide until the hierarchical slide-in spring settles (~270ms)
    // so Android DecorView WindowInsets relayout never causes a mid-transition frame hitch!
    var enterTransitionSettled by remember { mutableStateOf(false) }
    LaunchedEffect(state.showHud) {
        val window = (context as? Activity)?.window
        val insetsController = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        insetsController?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (state.showHud) {
            enterTransitionSettled = true
            insetsController?.show(WindowInsetsCompat.Type.systemBars())
        } else {
            if (!enterTransitionSettled) {
                delay(270L)
                enterTransitionSettled = true
            }
            insetsController?.hide(WindowInsetsCompat.Type.systemBars())
        }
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(readerBackgroundColor),
    ) {
        if (state.mode == ReaderMode.PAGER_LTR || state.mode == ReaderMode.PAGER_RTL) {
            val reverseLayout = state.mode == ReaderMode.PAGER_RTL
            val widePages = remember(state.gid) { mutableStateMapOf<Int, Boolean>() }
            LaunchedEffect(state.gid, state.pages, uiPrefs.readerSplitWidePages) {
                if (!uiPrefs.readerSplitWidePages) return@LaunchedEffect
                state.pages.forEach { (p, ps) ->
                    val m = ps.media ?: return@forEach
                    if (m.sourceWidth > 0 && m.sourceHeight > 0 && m.sourceWidth > m.sourceHeight * 1.15f) {
                        if (widePages[p] != true) widePages[p] = true
                    }
                }
            }
            val wideSnapshot = if (uiPrefs.readerSplitWidePages) widePages.keys.toSet() else emptySet()
            val slices = remember(state.gid, totalPages, wideSnapshot, reverseLayout) {
                buildSplitSinglePageSlices(totalPages, wideSnapshot, reverseLayout)
            }
            val initialSliceIdx = remember(state.gid, slices) {
                slices.indexOfFirst { it.first == state.currentPage }.coerceAtLeast(0)
            }
            val pagerState = rememberPagerState(
                initialPage = initialSliceIdx.coerceIn(0, (slices.size - 1).coerceAtLeast(0)),
                pageCount = { slices.size.coerceAtLeast(1) },
            )
            val currentSlices by rememberUpdatedState(slices)
            var anchoredSlices by remember(state.gid) { mutableStateOf(slices) }

            LaunchedEffect(slices) {
                val anchorPage = state.currentPage
                val anchoredIdx = slices.indexOfFirst { it.first == anchorPage }
                if (anchoredIdx >= 0 && pagerState.currentPage != anchoredIdx) {
                    pagerState.scrollToPage(anchoredIdx)
                }
                anchoredSlices = slices
            }

            LaunchedEffect(pagerState) {
                snapshotFlow { pagerState.isScrollInProgress }
                    .distinctUntilChanged()
                    .collect { scrolling ->
                        if (scrolling && !isProgrammaticJump && state.showHud) controller.setReaderHudVisible(false)
                    }
            }

            // 1:1 Hitonsee Pager Auto-Read interval
            LaunchedEffect(autoReadActive, uiPrefs.autoScrollSpeed, slices.size, hasModalOpen) {
                if (!autoReadActive || hasModalOpen) return@LaunchedEffect
                val speed = uiPrefs.autoScrollSpeed.coerceIn(1, 10)
                val intervalMs = (8_500L - (speed - 1) * 750L).coerceAtLeast(1_500L)
                while (autoReadActive) {
                    delay(intervalMs)
                    if (!autoReadActive) break
                    val next = pagerState.currentPage + 1
                    if (next < currentSlices.size) {
                        pagerState.animateScrollToPage(next)
                    } else {
                        autoReadActive = false
                        showEndSheet = true
                    }
                }
            }

            LaunchedEffect(volumeKeyEvents, uiPrefs.volumeKeyPaging, uiPrefs.volumeKeyInvert, slices.size, hasModalOpen) {
                volumeKeyEvents.collect { rawDelta ->
                    if (!uiPrefs.volumeKeyPaging || hasModalOpen) return@collect
                    autoReadActive = false
                    val delta = if (uiPrefs.volumeKeyInvert) -rawDelta else rawDelta
                    val lastIdx = (currentSlices.size - 1).coerceAtLeast(0)
                    if (delta > 0 && pagerState.currentPage >= lastIdx) {
                        showEndSheet = true
                        return@collect
                    }
                    val target = (pagerState.currentPage + delta).coerceIn(0, lastIdx)
                    if (target != pagerState.currentPage) {
                        zoomState.reset()
                        pagerState.animateScrollToPage(target)
                    }
                }
            }

            LaunchedEffect(state.jumpToPageEvent) {
                val (targetPage, nonce) = state.jumpToPageEvent ?: return@LaunchedEffect
                controller.consumeJumpToPageEvent(nonce)
                val target = currentSlices.indexOfFirst { it.first == targetPage }.coerceAtLeast(0)
                zoomState.reset()
                if (pagerState.currentPage != target) {
                    isProgrammaticJump = true
                    try {
                        pagerState.scrollToPage(target)
                    } finally {
                        isProgrammaticJump = false
                    }
                }
            }

            LaunchedEffect(pagerState, state.gid) {
                snapshotFlow {
                    if (anchoredSlices !== currentSlices) return@snapshotFlow null
                    currentSlices.getOrNull(pagerState.currentPage)?.first ?: 1
                }
                    .distinctUntilChanged()
                    .collect { pageIdx ->
                        if (pageIdx == null) return@collect
                        zoomState.reset()
                        controller.onReaderPageFocused(pageIdx)
                    }
            }

            HorizontalPager(
                state = pagerState,
                reverseLayout = reverseLayout,
                beyondViewportPageCount = 1,
                userScrollEnabled = !zoomState.isZoomed,
                modifier = Modifier
                    .fillMaxSize()
                    .readerGestures(
                        zoomState = zoomState,
                        onNormalTap = { pos, vpSize ->
                            if (autoReadActive) {
                                autoReadActive = false
                                return@readerGestures
                            }
                            if (!uiPrefs.tapToTurn) {
                                controller.toggleReaderHud()
                                return@readerGestures
                            }
                            val w = vpSize.width.toFloat()
                            val lastIdx = (currentSlices.size - 1).coerceAtLeast(0)
                            when {
                                pos.x < w / 3f -> {
                                    val delta = if (reverseLayout) 1 else -1
                                    if (delta > 0 && pagerState.currentPage >= lastIdx) {
                                        showEndSheet = true
                                    } else {
                                        val next = (pagerState.currentPage + delta).coerceIn(0, lastIdx)
                                        if (next != pagerState.currentPage) {
                                            uiScope.launch {
                                                pagerState.animateScrollToPage(next, animationSpec = tween(CLICK_PAGE_TURN_ANIMATION_MS))
                                            }
                                        }
                                    }
                                }
                                pos.x > w * 2f / 3f -> {
                                    val delta = if (reverseLayout) -1 else 1
                                    if (delta > 0 && pagerState.currentPage >= lastIdx) {
                                        showEndSheet = true
                                    } else {
                                        val next = (pagerState.currentPage + delta).coerceIn(0, lastIdx)
                                        if (next != pagerState.currentPage) {
                                            uiScope.launch {
                                                pagerState.animateScrollToPage(next, animationSpec = tween(CLICK_PAGE_TURN_ANIMATION_MS))
                                            }
                                        }
                                    }
                                }
                                else -> controller.toggleReaderHud()
                            }
                        },
                        onZoomedCenterTap = {
                            autoReadActive = false
                            controller.toggleReaderHud()
                        },
                        onLongPress = { _, _ ->
                            autoReadActive = false
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            longPressedPage = currentSlices.getOrNull(pagerState.currentPage)?.first ?: state.currentPage
                        },
                    ),
            ) { sliceIdx ->
                val (pageIndex, halfSlice) = slices.getOrElse(sliceIdx) { 1 to PageHalfSlice.FULL }
                val isFocused = sliceIdx == pagerState.currentPage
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
                    autoCropMargins = uiPrefs.autoCropMargins,
                    zoomState = zoomState,
                    onRetryNl = { controller.ensureReaderPageLoaded(pageIndex, forceNlReload = true) },
                    isLoggedIn = isLoggedIn,
                    onOpenLogin = onOpenLogin,
                    halfSlice = halfSlice,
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
                        if (scrolling && !isProgrammaticJump && state.showHud) controller.setReaderHudVisible(false)
                    }
            }

            LaunchedEffect(autoReadActive, uiPrefs.autoScrollSpeed, spreads.size, hasModalOpen) {
                if (!autoReadActive || hasModalOpen) return@LaunchedEffect
                val speed = uiPrefs.autoScrollSpeed.coerceIn(1, 10)
                val intervalMs = (9_500L - (speed - 1) * 800L).coerceAtLeast(1_800L)
                while (autoReadActive) {
                    delay(intervalMs)
                    if (!autoReadActive) break
                    val next = spreadPagerState.currentPage + 1
                    if (next < currentSpreads.size) {
                        spreadPagerState.animateScrollToPage(next)
                    } else {
                        autoReadActive = false
                        showEndSheet = true
                    }
                }
            }

            LaunchedEffect(volumeKeyEvents, uiPrefs.volumeKeyPaging, uiPrefs.volumeKeyInvert, hasModalOpen) {
                volumeKeyEvents.collect { rawDelta ->
                    if (!uiPrefs.volumeKeyPaging || hasModalOpen) return@collect
                    autoReadActive = false
                    val delta = if (uiPrefs.volumeKeyInvert) -rawDelta else rawDelta
                    val lastIdx = (currentSpreads.size - 1).coerceAtLeast(0)
                    if (delta > 0 && spreadPagerState.currentPage >= lastIdx) {
                        showEndSheet = true
                        return@collect
                    }
                    val target = (spreadPagerState.currentPage + delta).coerceIn(0, lastIdx)
                    if (target != spreadPagerState.currentPage) {
                        zoomState.reset()
                        spreadPagerState.animateScrollToPage(target)
                    }
                }
            }

            LaunchedEffect(state.jumpToPageEvent) {
                val (targetPage, nonce) = state.jumpToPageEvent ?: return@LaunchedEffect
                controller.consumeJumpToPageEvent(nonce)
                val targetSpread = currentSpreads.indexOfFirst { targetPage in it }.coerceAtLeast(0)
                zoomState.reset()
                if (spreadPagerState.currentPage != targetSpread) {
                    isProgrammaticJump = true
                    try {
                        spreadPagerState.scrollToPage(targetSpread)
                    } finally {
                        isProgrammaticJump = false
                    }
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
                        zoomState.reset()
                        pagesInSpread.firstOrNull()?.let { controller.onReaderPageFocused(it) }
                        pagesInSpread.drop(1).forEach { second -> controller.ensureReaderPageLoaded(second) }
                    }
            }

            HorizontalPager(
                state = spreadPagerState,
                reverseLayout = reverseLayout,
                beyondViewportPageCount = 1,
                userScrollEnabled = !zoomState.isZoomed,
                modifier = Modifier
                    .fillMaxSize()
                    .readerGestures(
                        zoomState = zoomState,
                        onNormalTap = { pos, vpSize ->
                            if (autoReadActive) {
                                autoReadActive = false
                                return@readerGestures
                            }
                            if (!uiPrefs.tapToTurn) {
                                controller.toggleReaderHud()
                                return@readerGestures
                            }
                            val w = vpSize.width.toFloat()
                            val curIdx = spreadPagerState.currentPage
                            val lastIdx = (currentSpreads.size - 1).coerceAtLeast(0)
                            when {
                                pos.x < w / 3f -> {
                                    val delta = if (reverseLayout) 1 else -1
                                    if (delta > 0 && curIdx >= lastIdx) {
                                        showEndSheet = true
                                    } else {
                                        val next = (curIdx + delta).coerceIn(0, lastIdx)
                                        if (next != curIdx) {
                                            uiScope.launch { spreadPagerState.animateScrollToPage(next, animationSpec = tween(CLICK_PAGE_TURN_ANIMATION_MS)) }
                                        }
                                    }
                                }
                                pos.x > w * 2f / 3f -> {
                                    val delta = if (reverseLayout) -1 else 1
                                    if (delta > 0 && curIdx >= lastIdx) {
                                        showEndSheet = true
                                    } else {
                                        val next = (curIdx + delta).coerceIn(0, lastIdx)
                                        if (next != curIdx) {
                                            uiScope.launch { spreadPagerState.animateScrollToPage(next, animationSpec = tween(CLICK_PAGE_TURN_ANIMATION_MS)) }
                                        }
                                    }
                                }
                                else -> controller.toggleReaderHud()
                            }
                        },
                        onZoomedCenterTap = {
                            autoReadActive = false
                            controller.toggleReaderHud()
                        },
                        onLongPress = { pos, vpSize ->
                            autoReadActive = false
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            val spreadPages = currentSpreads.getOrElse(spreadPagerState.currentPage) { listOf(state.currentPage) }
                            val chosen = if (spreadPages.size == 2) {
                                val ordered = if (reverseLayout) listOf(spreadPages[1], spreadPages[0]) else spreadPages
                                if (pos.x < vpSize.width / 2f) ordered[0] else ordered[1]
                            } else {
                                spreadPages.first()
                            }
                            longPressedPage = chosen
                        },
                    ),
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
                        autoCropMargins = uiPrefs.autoCropMargins,
                        zoomState = zoomState,
                        onRetryNl = { controller.ensureReaderPageLoaded(p, forceNlReload = true) },
                        isLoggedIn = isLoggedIn,
                        onOpenLogin = onOpenLogin,
                    )
                } else {
                    val ordered = if (reverseLayout) listOf(spreadPages[1], spreadPages[0]) else spreadPages
                    DoublePageSpreadCanvas(
                        engine = controller.engine,
                        leftState = state.pages[ordered[0]] ?: ReaderPageState(ordered[0], isLoading = isFocused),
                        rightState = state.pages[ordered[1]] ?: ReaderPageState(ordered[1], isLoading = isFocused),
                        isFocused = isFocused,
                        autoCropMargins = uiPrefs.autoCropMargins,
                        onRetryNl = { p -> controller.ensureReaderPageLoaded(p, forceNlReload = true) },
                    )
                }
            }
        } else {
            // 1:1 Hitonsee ComicScrollRead (Webtoon) + Tall-Image Region Tiling + Tap-to-Turn + Width% + Page Gap!
            val cachedRatios = remember(state.gid) { mutableStateMapOf<Int, Float>() }
            val tallPageSpecs = remember(state.gid) { mutableStateMapOf<Int, TallPageSpec>() }
            var tapTurnJob by remember { mutableStateOf<Job?>(null) }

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

            fun scrollWebtoonByPageDelta(delta: Int) {
                val targetPage = (state.currentPage + delta).coerceIn(1, totalPages)
                if (targetPage == state.currentPage) return
                val rowIdx = currentPageToRow[targetPage]
                    ?: (targetPage - 1).coerceIn(0, (currentRows.size - 1).coerceAtLeast(0))
                controller.onReaderPageFocused(targetPage)
                tapTurnJob?.cancel()
                tapTurnJob = uiScope.launch {
                    try {
                        listState.slideToIndexTop(rowIdx, ReaderTapTurnSpec)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    }
                }
            }

            LaunchedEffect(listState) {
                snapshotFlow { listState.isScrollInProgress }
                    .distinctUntilChanged()
                    .collect { scrolling ->
                        if (scrolling && !isProgrammaticJump && state.showHud) controller.setReaderHudVisible(false)
                    }
            }

            // 1:1 Hitonsee Webtoon smooth frame-synced Auto-Read loop
            LaunchedEffect(autoReadActive, uiPrefs.autoScrollSpeed, listState, hasModalOpen) {
                if (!autoReadActive || hasModalOpen) return@LaunchedEffect
                val speed = uiPrefs.autoScrollSpeed.coerceIn(1, 10)
                val pxPerSecond = with(density) { (36f + (speed - 1) * 32f).dp.toPx() }
                var lastFrameNs = withFrameNanos { it }
                while (autoReadActive) {
                    val frameNs = withFrameNanos { it }
                    val dtSec = ((frameNs - lastFrameNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    lastFrameNs = frameNs
                    if (dtSec > 0f) {
                        if (!listState.canScrollForward) {
                            autoReadActive = false
                            break
                        }
                        listState.scrollBy(pxPerSecond * dtSec)
                    }
                }
            }

            LaunchedEffect(volumeKeyEvents, uiPrefs.volumeKeyPaging, uiPrefs.volumeKeyInvert, hasModalOpen) {
                volumeKeyEvents.collect { rawDelta ->
                    if (!uiPrefs.volumeKeyPaging || hasModalOpen) return@collect
                    autoReadActive = false
                    zoomState.reset()
                    val delta = if (uiPrefs.volumeKeyInvert) -rawDelta else rawDelta
                    scrollWebtoonByPageDelta(delta)
                }
            }

            LaunchedEffect(state.jumpToPageEvent) {
                val (targetPage, nonce) = state.jumpToPageEvent ?: return@LaunchedEffect
                controller.consumeJumpToPageEvent(nonce)
                val rowIdx = currentPageToRow[targetPage]
                    ?: (targetPage - 1).coerceIn(0, (currentRows.size - 1).coerceAtLeast(0))
                zoomState.reset()
                isProgrammaticJump = true
                try {
                    listState.scrollToItem(rowIdx)
                } finally {
                    isProgrammaticJump = false
                }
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

            val widthFraction = uiPrefs.readerWidthPercent.coerceIn(70, 100) / 100f

            LazyColumn(
                state = listState,
                userScrollEnabled = !zoomState.isZoomed,
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (uiPrefs.readerShowPageGap) 8.dp else 0.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .readerGestures(
                        zoomState = zoomState,
                        onZoomedVerticalScroll = { deltaY -> listState.dispatchRawDelta(deltaY) },
                        onNormalTap = { pos, vpSize ->
                            if (autoReadActive) {
                                autoReadActive = false
                                return@readerGestures
                            }
                            if (!uiPrefs.tapToTurn) {
                                controller.toggleReaderHud()
                                return@readerGestures
                            }
                            val h = vpSize.height.toFloat()
                            when {
                                pos.y < h / 3f -> scrollWebtoonByPageDelta(-1)
                                pos.y > h * 2f / 3f -> scrollWebtoonByPageDelta(1)
                                else -> controller.toggleReaderHud()
                            }
                        },
                        onZoomedCenterTap = {
                            autoReadActive = false
                            controller.toggleReaderHud()
                        },
                        onLongPress = { pos, _ ->
                            autoReadActive = false
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            val activeRows = currentRows
                            val layout = listState.layoutInfo
                            val hitY = pos.y + layout.viewportStartOffset
                            val hitItem = layout.visibleItemsInfo.firstOrNull { item ->
                                hitY >= item.offset && hitY <= (item.offset + item.size)
                            }
                            val hitPage = hitItem?.let { activeRows.getOrNull(it.index)?.pageIndex }
                            longPressedPage = (hitPage ?: state.currentPage).coerceIn(1, totalPages)
                        },
                    ),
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
                            val spriteRatio = pageState.placeholderSprite
                                ?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
                                ?.let { (it.width.toFloat() / it.height.toFloat()).coerceIn(0.05f, 3f) }
                            WebtoonPageItem(
                                engine = controller.engine,
                                pageState = pageState,
                                isFocused = isPrimary,
                                autoCropMargins = uiPrefs.autoCropMargins,
                                cachedRatio = cachedRatios[pageIndex] ?: state.resolvedAspectRatios[pageIndex] ?: spriteRatio,
                                widthFraction = widthFraction,
                                splitWidePages = uiPrefs.readerSplitWidePages,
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
                                widthFraction = widthFraction,
                            )
                        }
                    }
                }
                // End-of-Gallery Completion Footer Card for Webtoon mode
                item(key = "reader_webtoon_end_card") {
                    ReaderEndOfGalleryCard(
                        totalPages = totalPages,
                        isOffline = state.isOfflineSession,
                        matchedDetail = matchedDetail,
                        onBack = onBack,
                        onOpenSimilar = {
                            val q = matchedDetail?.let { buildSimilarGalleryQuery(it) }.orEmpty()
                            if (q.isNotBlank()) onOpenSimilarSearch(q)
                        },
                        onOpenVersion = onOpenVersionGallery,
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 28.dp),
                    )
                }
            }
        }

        // 1:1 Hitonsee Night Dim overlay (active whenever unified brightness slider < 0)
        if (nightDimAlpha > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = nightDimAlpha)),
            )
        }

        // Subtle floating indicator while Auto-Read is running
        if (autoReadActive && !state.showHud) {
            Surface(
                color = Color(0xCC14151A),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .padding(top = 10.dp, start = 12.dp)
                    .clickable { autoReadActive = false },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Pause, contentDescription = "暂停自动阅读", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (state.mode == ReaderMode.WEBTOON) "自动阅读 ×${uiPrefs.autoScrollSpeed} · 点停" else "自动翻页 ×${uiPrefs.autoScrollSpeed} · 点停",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }

        // Non-intrusive one-tap official 443 + 1280px preset banner when DIRECT_DOH experiences repeated slowness
        if (state.showDirectOptimizationHint && !state.showHud && !hasModalOpen) {
            var isApplyingOpt by remember { mutableStateOf(false) }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = OledColors.SurfaceElevated.copy(alpha = 0.94f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 18.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "免代理直连较慢？推荐开启官方极速配置",
                            color = OledColors.TextPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "仅 443 端口 + 1280px（免费、0 GP，单页仍可随时看原图）",
                            color = OledColors.TextSecondary,
                            fontSize = 11.sp,
                        )
                    }
                    TextButton(
                        onClick = { controller.dismissDirectOptimizationHint() },
                        enabled = !isApplyingOpt,
                    ) { Text("忽略", fontSize = 11.5.sp, color = OledColors.TextSecondary) }
                    Button(
                        onClick = {
                            if (isApplyingOpt) return@Button
                            isApplyingOpt = true
                            controller.applyDirectOptimizationPreset { _, msg ->
                                isApplyingOpt = false
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        },
                        enabled = !isApplyingOpt,
                        shape = RoundedCornerShape(10.dp),
                    ) { Text(if (isApplyingOpt) "开启中..." else "一键开启", fontSize = 11.5.sp) }
                }
            }
        }

        // 1:1 Hitonsee Corner Mini HUD
        ReaderCornerMiniHud(
            visible = uiPrefs.showCornerHud && !state.showHud && !hasModalOpen,
            state = state,
            uiPrefs = uiPrefs,
            totalPages = totalPages,
            isLightBackground = isLightBackground,
        )

        // 1:1 Hitonsee Pure-Black Feathered Top Bar
        ReaderTopGlassHud(
            state = state,
            uiPrefs = uiPrefs,
            totalPages = totalPages,
            isLoggedIn = isLoggedIn,
            isDownloaded = isDownloaded,
            onBack = onBack,
            onClickFavorite = {
                if (!isLoggedIn) {
                    Toast.makeText(context, "请先登录后使用云端收藏夹", Toast.LENGTH_SHORT).show()
                    onOpenLogin()
                } else if (state.favoriteSlot != null) {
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
            onLongClickFavorite = {
                if (!isLoggedIn) {
                    Toast.makeText(context, "请先登录后使用云端收藏夹", Toast.LENGTH_SHORT).show()
                    onOpenLogin()
                } else {
                    controller.setReaderHudVisible(false)
                    showFavoriteFolderSheet = true
                }
            },
            onDownloadGallery = {
                if (isDownloaded) {
                    Toast.makeText(context, "该画廊已完整离线缓存", Toast.LENGTH_SHORT).show()
                } else {
                    requestNotifPermission()
                    controller.enqueueDownloadForCurrentReader { _, msg ->
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                }
            },
        )

        // 1:1 Hitonsee Pure-Black Feathered Bottom Bar
        ReaderBottomScrubberHud(
            state = state,
            uiPrefs = uiPrefs,
            totalPages = totalPages,
            autoReadActive = autoReadActive,
            showAutoReadBar = showAutoReadBar,
            showResetZoom = zoomState.isZoomed,
            onPageSelectedLive = { target ->
                zoomState.reset()
                controller.jumpToReaderPage(target)
            },
            onResetZoom = { zoomState.animateReset(uiScope) },
            onOpenThumbnails = {
                controller.refreshReaderPageTokens()
                controller.setReaderHudVisible(false)
                showThumbnailsSheet = true
            },
            onToggleAutoReadBar = {
                if (autoReadActive) {
                    autoReadActive = false
                } else {
                    showAutoReadBar = !showAutoReadBar
                }
            },
            onToggleAutoReadRunning = {
                if (autoReadActive) {
                    autoReadActive = false
                } else {
                    showAutoReadBar = false
                    controller.setReaderHudVisible(false)
                    autoReadActive = true
                }
            },
            onAutoScrollSpeedChange = { speed ->
                controller.updateUiPrefs(uiPrefs.copy(autoScrollSpeed = speed.coerceIn(1, 10)))
            },
            onCloseAutoReadBar = {
                autoReadActive = false
                showAutoReadBar = false
            },
            onOpenSettings = {
                controller.setReaderHudVisible(false)
                showSettingsSheet = true
            },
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

    if (showFavoriteFolderSheet) {
        ReaderFavoriteFolderSheet(
            folders = favState.folders,
            currentSlot = state.favoriteSlot,
            onSelectSlot = { slot ->
                showFavoriteFolderSheet = false
                controller.updateGalleryFavorite(gid = state.gid, token = state.token, favcat = slot) { _, msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { showFavoriteFolderSheet = false },
        )
    }

    if (showThumbnailsSheet) {
        ReaderThumbnailGridSheet(
            controller = controller,
            state = state,
            totalPages = totalPages,
            galleryBookmarks = galleryBookmarks,
            onSelectPage = { target ->
                zoomState.reset()
                controller.jumpToReaderPage(target)
            },
            onDismiss = { showThumbnailsSheet = false },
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
            onReverseImageSearchSession = onReverseImageSearchSession,
        )
    }

    if (showEndSheet) {
        HitonseeBottomSheet(
            onDismissRequest = { showEndSheet = false },
            scrollable = false,
        ) {
            ReaderEndOfGalleryCard(
                totalPages = totalPages,
                isOffline = state.isOfflineSession,
                matchedDetail = matchedDetail,
                onBack = {
                    showEndSheet = false
                    onBack()
                },
                onOpenSimilar = {
                    showEndSheet = false
                    val q = matchedDetail?.let { buildSimilarGalleryQuery(it) }.orEmpty()
                    if (q.isNotBlank()) onOpenSimilarSearch(q)
                },
                onOpenVersion = { g, t ->
                    showEndSheet = false
                    onOpenVersionGallery(g, t)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            )
        }
    }

    if (showSettingsSheet) {
        ReaderSettingsSheet(
            controller = controller,
            state = state,
            uiPrefs = uiPrefs,
            onDismiss = { showSettingsSheet = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReaderEndOfGalleryCard(
    totalPages: Int,
    isOffline: Boolean,
    matchedDetail: com.igonso.eh.model.GalleryDetail?,
    onBack: () -> Unit,
    onOpenSimilar: () -> Unit,
    onOpenVersion: (Long, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = Icons.Rounded.CheckCircleOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp),
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "已读完本画廊",
                    color = OledColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "共 $totalPages 页",
                    color = OledColors.TextSecondary,
                    fontSize = 12.sp,
                )
            }
            if (!isOffline && matchedDetail != null && (matchedDetail.parentLink != null || matchedDetail.newerVersions.isNotEmpty())) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    matchedDetail.parentLink?.let { parent ->
                        HitonseeTagChip(
                            label = "父版本 #${parent.gid}",
                            onClick = { onOpenVersion(parent.gid, parent.token) },
                        )
                    }
                    matchedDetail.newerVersions.forEach { newer ->
                        HitonseeTagChip(
                            label = "新版 · ${newer.title.take(16)}",
                            selected = true,
                            onClick = { onOpenVersion(newer.gid, newer.token) },
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!isOffline && matchedDetail != null) {
                    OutlinedButton(
                        onClick = onOpenSimilar,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).height(42.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ManageSearch, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("相似画廊", fontSize = 13.sp)
                    }
                }
                Button(
                    onClick = onBack,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).height(42.dp),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("返回详情", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
