package com.igonso.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.igonso.app.data.DownloadStatus
import com.igonso.app.data.IgonsoEngine
import com.igonso.app.data.QuickSearchBookmark
import com.igonso.app.ui.components.EditorialChannelBar
import com.igonso.app.ui.components.HitonseeAlphaFadingHorizontalRow
import com.igonso.app.ui.components.HitonseeBorderlessFilterTab
import com.igonso.app.ui.components.HitonseeBottomSheet
import com.igonso.app.ui.components.HitonseeDivider
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import com.igonso.app.ui.components.CloudMyTagsSheet
import com.igonso.app.ui.components.HomeArcDialState
import com.igonso.app.ui.components.HomeDialAction
import com.igonso.app.ui.components.HomeDialTriggerIcon
import com.igonso.app.ui.components.HitonseeLazyGridFastScrollOverlay
import com.igonso.app.ui.components.resolveInitialDialMode
import com.igonso.app.ui.components.resolveMinimalHomeFilterHint
import com.igonso.app.ui.components.resolveMinimalHomeTopTitle
import kotlin.math.abs
import androidx.compose.runtime.CompositionLocalProvider
import com.igonso.app.ui.interaction.LocalGridScrolling
import com.igonso.app.ui.interaction.ScrollLinkedChromeState
import com.igonso.app.ui.interaction.SilkFeatheredGradients
import com.igonso.app.ui.interaction.rememberScrollLinkedChromeConnection
import com.igonso.app.ui.components.HitonseePullToRefreshBox
import com.igonso.app.ui.components.HitonseeSectionCard
import com.igonso.app.ui.components.HitonseeTagChip
import com.igonso.app.ui.components.IgonsoGalleryCard
import com.igonso.app.ui.components.IgonsoGallerySkeletonGrid
import com.igonso.app.ui.components.IgonsoShimmerBox
import com.igonso.app.ui.components.QuickSearchBookmarksSheet
import com.igonso.app.ui.components.QuickSearchCurrentView
import com.igonso.app.ui.components.igonsoTextFieldColors
import com.igonso.app.ui.components.rememberGalleryGridColumns
import com.igonso.app.ui.theme.OledColors
import com.igonso.app.ui.viewmodel.IgonsoController
import com.igonso.eh.model.EhCategory
import com.igonso.eh.model.GallerySummary
import com.igonso.eh.model.SearchTab
import com.igonso.eh.model.SpriteRegion
import com.igonso.eh.model.ToplistPeriod
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first

private enum class HomeChannel(val label: String) {
    POPULAR("热门"),
    LATEST("最新"),
    TOPLIST("榜单"),
}

@Composable
fun EhAsyncBitmapImage(
    engine: IgonsoEngine,
    url: String,
    sprite: SpriteRegion? = null,
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    allowTapRetry: Boolean = true,
) {
    var retryTick by remember(url, sprite) { mutableIntStateOf(0) }
    val isGridScrolling = LocalGridScrolling.current
    // Pure O(1) RAM lookup on Main thread; NEVER touch disk File.exists() during composition!
    val ramCached = remember(url, sprite) { engine.getCachedCoverBitmap(url, sprite) }
    val loadState by produceState<Pair<Bitmap?, Boolean>>(
        initialValue = ramCached to (ramCached == null),
        url,
        sprite,
        retryTick,
    ) {
        if (ramCached != null && !ramCached.isRecycled) {
            value = ramCached to false
            return@produceState
        }
        value = null to true
        // Disk cache probe runs safely off the Main thread (zero scroll jank!)
        val diskCached = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            engine.hasDiskCachedCover(url, sprite)
        }
        // Hitonsee fling gate: disk-cached covers decode immediately even during fling,
        // while uncached network covers wait until the grid settles so fast flings never flood the pool.
        if (!diskCached && isGridScrolling()) {
            snapshotFlow { isGridScrolling() }.first { !it }
            delay(80L)
        }
        var bmp = engine.loadCoverOrSprite(url, sprite)
        if (bmp == null && url.isNotBlank()) {
            delay(500L)
            bmp = engine.loadCoverOrSprite(url, sprite)
        }
        value = bmp to false
    }
    val (rawBmp, isLoading) = loadState
    val bmp = rawBmp?.takeIf { !it.isRecycled }
    val revealAnim = remember(url, sprite) { Animatable(if (ramCached != null) 1f else 0f) }
    LaunchedEffect(bmp) {
        if (bmp != null && revealAnim.value < 1f) {
            if (isGridScrolling()) {
                revealAnim.snapTo(1f)
            } else {
                revealAnim.animateTo(1f, tween(durationMillis = 180, easing = FastOutSlowInEasing))
            }
        }
    }

    Box(
        modifier = modifier
            .background(OledColors.SurfaceElevated)
            .let { base ->
                if (allowTapRetry && bmp == null && !isLoading) base.clickable { retryTick++ } else base
            },
        contentAlignment = Alignment.Center,
    ) {
        when {
            bmp != null -> {
                val imgBmp = remember(bmp) { bmp.asImageBitmap() }
                Image(
                    bitmap = imgBmp,
                    contentDescription = contentDescription,
                    contentScale = contentScale,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = revealAnim.value },
                )
            }
            isLoading -> {
                IgonsoShimmerBox(modifier = Modifier.fillMaxSize())
            }
            else -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Icon(
                        Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = OledColors.TextMuted,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        if (allowTapRetry) "点击重试" else "加载失败",
                        color = OledColors.TextMuted,
                        fontSize = 10.sp,
                    )
                }
            }
        }
    }
}

/**
 * 1:1 Hitonsee Home Screen (探索):
 * - Pure-black feathered 56dp top bar: Left `发现 | 榜单 | 分类` (`EditorialChannelBar`),
 *   Right ONLY 2 naked icons: Search + Quick Filter (no site toggle on Home; no glass capsules).
 * - Horizontal sliding sub-bar:
 *   - 发现: 热门 / 最新 / 关注订阅 (`HitonseeBorderlessFilterTab`)
 *   - 榜单: 昨日 / 近月 / 近年 / 总榜 (evenly spaced)
 *   - 分类: `HitonseeAlphaFadingHorizontalRow` over 全部 + 10 official E-Hentai categories + right `筛选 ▾`
 * - `HitonseePullToRefreshBox` + 10dp poster wall (`IgonsoGalleryCard`, 6dp radius, zero borders).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun BrowseScreen(
    controller: IgonsoController,
    scrollToTopNonce: Int = 0,
    onOpenDetail: (Long, String, String) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenDevConsole: () -> Unit,
    onOpenLogin: () -> Unit = {},
    onOpenBookmark: (QuickSearchBookmark) -> Unit = { controller.applyQuickSearchBookmark(it) },
    onEditBookmark: (QuickSearchBookmark) -> Unit = {},
    statusBarInset: Dp = 0.dp,
    bottomPaddingDp: Int = 78,
    chromeState: ScrollLinkedChromeState? = null,
    dialState: HomeArcDialState? = null,
    onDialAction: ((HomeDialAction) -> Unit)? = null,
    openFilterSheetNonce: Int = 0,
    openQuickSearchSheetNonce: Int = 0,
) {
    val state by controller.browse.collectAsState()
    val labState by controller.lab.collectAsState()
    val uiPrefs by controller.uiPrefs.collectAsState()
    val history by controller.readHistory.collectAsState()
    val downloadTasks by controller.downloadTasks.collectAsState()
    val quickSearchBookmarks by controller.quickSearchBookmarks.collectAsState()
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val gridState = rememberLazyGridState()
    val resolvedCols = rememberGalleryGridColumns(uiPrefs.gridColumnsHome)

    var showFilterSheet by remember { mutableStateOf(false) }
    var showQuickSearchSheet by remember { mutableStateOf(false) }
    var showMyTagsSheet by remember { mutableStateOf(false) }
    var longPressedGallery by remember { mutableStateOf<GallerySummary?>(null) }
    var rootWidthPx by remember { mutableIntStateOf(0) }
    var rootHeightPx by remember { mutableIntStateOf(0) }

    val topBarContentHeight = 56.dp
    val topFeatherTail = 24.dp
    val homeTopContentPadding = statusBarInset + topBarContentHeight
    val topBarTotalHeight = statusBarInset + topBarContentHeight + topFeatherTail
    val topBarTotalPx = with(density) { topBarTotalHeight.toPx() }
    val topGuardPx = with(density) { homeTopContentPadding.toPx() }

    LaunchedEffect(openFilterSheetNonce) {
        if (openFilterSheetNonce > 0) showFilterSheet = true
    }
    LaunchedEffect(openQuickSearchSheetNonce) {
        if (openQuickSearchSheetNonce > 0) showQuickSearchSheet = true
    }

    val effectiveOnlyChinese = state.onlyChineseOverride ?: uiPrefs.onlyChinese
    val effectiveHideAi = state.hideAiOverride ?: uiPrefs.hideAi
    val topBarTitle = remember(
        state.isImageLookupResult,
        state.tab,
        state.toplistPeriod,
        state.selectedCategories,
    ) {
        resolveMinimalHomeTopTitle(state)
    }
    val middleFilterHint = remember(
        state.tab,
        state.keyword,
        state.minRating,
        state.minPages,
        state.maxPages,
        state.showExpunged,
        state.jump,
        state.range,
        state.activeResumeCursor,
        effectiveOnlyChinese,
        effectiveHideAi,
    ) {
        resolveMinimalHomeFilterHint(state, effectiveOnlyChinese, effectiveHideAi)
    }

    val progressByGid = remember(history) { history.associate { it.gid to it.lastPage } }
    val downloadedGids = remember(downloadTasks) {
        downloadTasks.filter { it.status == DownloadStatus.COMPLETED }.mapTo(HashSet()) { it.gid }
    }
    // Strictly reflects controls inside the Quick Filter sheet (never permanent global blockedTags!)
    val hasActiveFilter = effectiveOnlyChinese || effectiveHideAi ||
        state.selectedCategories.isNotEmpty() || state.minRating > 0 ||
        state.minPages > 0 || state.maxPages > 0 || state.showExpunged ||
        !state.jump.isNullOrBlank() || state.range != null || !state.activeResumeCursor.isNullOrBlank()

    val hasTemporaryQuery = state.keyword.isNotBlank() ||
        state.isImageLookupResult ||
        !state.jump.isNullOrBlank() ||
        state.range != null ||
        !state.activeResumeCursor.isNullOrBlank()

    LaunchedEffect(Unit) {
        if (state.items.isEmpty() && !state.isLoading && state.error.isBlank() && !state.isEmptyResult) {
            if (state.tab != SearchTab.WATCHED || labState.authCookie.isLoggedIn) {
                controller.refreshBrowse()
            }
        }
    }

    LaunchedEffect(scrollToTopNonce) {
        if (scrollToTopNonce > 0) {
            gridState.animateScrollToItem(0)
        }
    }

    LaunchedEffect(gridState, state.items.size, state.nextCursor, state.tab, state.toplistHasMore, state.loadMoreError) {
        snapshotFlow {
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val total = gridState.layoutInfo.totalItemsCount
            total > 0 && lastVisible >= total - 6
        }
            .distinctUntilChanged()
            .collect { nearEnd ->
                val canLoadMore = (state.nextCursor != null || (state.tab == SearchTab.TOPLIST && state.toplistHasMore))
                if (nearEnd && canLoadMore && state.loadMoreError.isBlank()) {
                    controller.loadMoreBrowse()
                }
            }
    }

    val bgColor = MaterialTheme.colorScheme.background
    // 1:1 Hitonsee v1.4.0 8-stop nonlinear silk top feather + full edge-to-edge 1:1 push/pull!
    val topFeather = remember(bgColor) { SilkFeatheredGradients.topSilkFeather(bgColor) }
    val homeChromeConn = rememberScrollLinkedChromeConnection(
        chromeState = chromeState,
        travelPx = topBarTotalPx,
        canCollapse = {
            dialState?.isOpen != true && !showFilterSheet && !showQuickSearchSheet && !showMyTagsSheet &&
                (gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 24)
        },
    )
    LaunchedEffect(state.tab, state.toplistPeriod, state.selectedCategories) {
        chromeState?.reveal(animate = true)
    }

    val officialCategories = remember {
        EhCategory.entries.filter { it != EhCategory.PRIVATE }
    }

    // Right-swipe gesture from inner-left zone (18dp..48% width) summons the monochrome optical dial
    // cleanly without colliding with Android's far-left system edge-back or HorizontalPager!
    val edgeGuardPx = with(density) { 18.dp.toPx() }
    val triggerDxPx = with(density) { 20.dp.toPx() }
    val rightSwipeDialModifier = if (dialState != null) {
        Modifier.pointerInput(dialState, onDialAction, showFilterSheet, showQuickSearchSheet, showMyTagsSheet, longPressedGallery) {
            if (showFilterSheet || showQuickSearchSheet || showMyTagsSheet || longPressedGallery != null) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val w = rootWidthPx.toFloat()
                val h = rootHeightPx.toFloat()
                if (w <= 0f || h <= 0f) return@awaitEachGesture
                if (down.position.x < edgeGuardPx || down.position.x > w * 0.48f) return@awaitEachGesture
                if (down.position.y < topGuardPx) return@awaitEachGesture

                val startPos = down.position
                var activated = false
                var rejected = false
                val pointerId = down.id
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                    if (!change.pressed) {
                        if (activated) {
                            change.consume()
                            dialState.finishLiveScrub(
                                onAction = { act -> onDialAction?.invoke(act) },
                                onConfirmHaptic = { view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) },
                            )
                        }
                        break
                    }
                    if (activated) {
                        change.consume()
                        dialState.updateLiveScrub(change.position)
                    } else if (!rejected) {
                        val dx = change.position.x - startPos.x
                        val dy = change.position.y - startPos.y
                        if (abs(dy) > triggerDxPx * 0.9f && abs(dy) >= dx) {
                            rejected = true
                        } else if (dx < -triggerDxPx * 0.6f) {
                            rejected = true
                        } else if (dx > triggerDxPx && dx > abs(dy) * 1.45f) {
                            activated = true
                            change.consume()
                            dialState.startRightSwipeScrub(
                                initialMode = resolveInitialDialMode(state),
                                originYFraction = (startPos.y / h).coerceIn(0.38f, 0.64f),
                                pointerInOverlay = change.position,
                                onHaptic = { view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) },
                            )
                        }
                    }
                }
            }
        }
    } else {
        Modifier
    }

    // Hitonsee Box-Overlay layout: LazyVerticalGrid fills entire screen cleanly underneath the single-row feathered top bar!
    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged {
                rootWidthPx = it.width
                rootHeightPx = it.height
            }
            .then(rightSwipeDialModifier)
            .background(bgColor),
    ) {
        HitonseePullToRefreshBox(
            isRefreshing = state.isLoading && state.items.isNotEmpty(),
            isError = state.error.isNotBlank(),
            onRefresh = { controller.refreshBrowse() },
            indicatorTopPadding = homeTopContentPadding,
            modifier = Modifier.fillMaxSize(),
        ) {
            when {
                state.tab == SearchTab.WATCHED && !labState.authCookie.isLoggedIn -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = homeTopContentPadding, bottom = bottomPaddingDp.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CleanEmptyBlock(
                            icon = Icons.Rounded.Visibility,
                            title = "登录后开启「关注订阅」",
                            subtitle = "同步你在 E-Hentai 订阅的画师、社团与标签动态更新",
                        ) {
                            Button(onClick = onOpenLogin, shape = RoundedCornerShape(10.dp)) {
                                Text("去登录账号", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                state.isLoading && state.items.isEmpty() -> {
                    IgonsoGallerySkeletonGrid(
                        columns = resolvedCols,
                        topPaddingDp = homeTopContentPadding.value.toInt(),
                        bottomPaddingDp = bottomPaddingDp,
                    )
                }
                state.error.isNotBlank() && state.items.isEmpty() -> {
                    val lowerErr = state.error.lowercase()
                    val isQuota = lowerErr.contains("509") || lowerErr.contains("配额")
                    val isSadPanda = lowerErr.contains("sad panda") || lowerErr.contains("igneous")
                    val isBan = lowerErr.contains("ban") || lowerErr.contains("封禁")
                    val headline = when {
                        isQuota -> "图片配额已达上限 (509)"
                        isSadPanda -> "ExHentai 里站需要有效登录权限"
                        isBan -> "当前 IP 已被临时限流"
                        else -> "画廊加载受阻"
                    }
                    val hint = when {
                        isQuota -> "后台下载与预取已自动暂停。可等待配额恢复、切换代理或登录账号。"
                        isSadPanda -> "当前 Cookie 尚未获得里站 igneous 权限，请重新验证账号或切回表站。"
                        isBan -> "请求过于频繁或共享出口 IP 被限，请稍候片刻或切换网络通道。"
                        else -> state.error
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(top = homeTopContentPadding, bottom = bottomPaddingDp.dp),
                    ) {
                        Spacer(Modifier.height(40.dp))
                        CleanEmptyBlock(
                            icon = Icons.Rounded.WarningAmber,
                            title = headline,
                            subtitle = hint,
                            iconTint = OledColors.Danger,
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(onClick = { controller.refreshBrowse() }, shape = RoundedCornerShape(10.dp)) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("重试")
                                }
                                if (isSadPanda) {
                                    OutlinedButton(onClick = onOpenLogin, shape = RoundedCornerShape(10.dp)) {
                                        Text("账号验证")
                                    }
                                } else {
                                    OutlinedButton(onClick = onOpenDevConsole, shape = RoundedCornerShape(10.dp)) {
                                        Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text("网络设置")
                                    }
                                }
                            }
                        }
                    }
                }
                state.isEmptyResult && state.items.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(top = homeTopContentPadding, bottom = bottomPaddingDp.dp),
                    ) {
                        Spacer(Modifier.height(40.dp))
                        CleanEmptyBlock(
                            icon = if (state.tab == SearchTab.WATCHED) Icons.Rounded.Visibility else Icons.Rounded.SearchOff,
                            title = when {
                                state.isImageLookupResult -> "以图搜本未找到匹配画廊"
                                state.tab == SearchTab.WATCHED -> "关注列表暂无更新"
                                else -> "没有找到符合条件的画廊"
                            },
                            subtitle = if (state.tab == SearchTab.WATCHED) {
                                "在「My Tags」订阅画师或标签后，最新画廊会自动汇总于此"
                            } else {
                                "可尝试放宽筛选条件、更换关键词或刷新重试"
                            },
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (state.tab == SearchTab.WATCHED && labState.authCookie.isLoggedIn) {
                                    Button(
                                        onClick = {
                                            controller.loadMyTags()
                                            showMyTagsSheet = true
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                    ) {
                                        Text("管理 My Tags")
                                    }
                                } else if (hasActiveFilter || state.keyword.isNotBlank() || state.isImageLookupResult) {
                                    Button(onClick = { controller.resetAllFilters() }, shape = RoundedCornerShape(10.dp)) {
                                        Text("清除筛选")
                                    }
                                }
                                OutlinedButton(onClick = { controller.refreshBrowse() }, shape = RoundedCornerShape(10.dp)) {
                                    Text("刷新重试")
                                }
                            }
                        }
                    }
                }
                else -> {
                    val cols = resolvedCols
                    val isHomeGridScrolling = remember(gridState) { { gridState.isScrollInProgress } }
                    CompositionLocalProvider(LocalGridScrolling provides isHomeGridScrolling) {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(cols),
                            userScrollEnabled = dialState?.isOpen != true,
                            contentPadding = PaddingValues(
                                start = 10.dp,
                                end = 10.dp,
                                top = homeTopContentPadding,
                                bottom = bottomPaddingDp.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .nestedScroll(homeChromeConn),
                        ) {
                            items(state.items, key = { it.gid }, contentType = { "gallery_card" }) { gallery ->
                                IgonsoGalleryCard(
                                    engine = controller.engine,
                                    summary = gallery,
                                    progressPage = progressByGid[gallery.gid],
                                    isDownloaded = gallery.gid in downloadedGids,
                                    columns = cols,
                                    onClick = { onOpenDetail(gallery.gid, gallery.token, gallery.coverUrl) },
                                    onLongClick = { longPressedGallery = gallery },
                                )
                            }
                            if (state.isLoadingMore) {
                                item(span = { GridItemSpan(cols) }) {
                                    Box(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(22.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            } else if (state.loadMoreError.isNotBlank()) {
                                item(span = { GridItemSpan(cols) }) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text("加载更多失败：${state.loadMoreError}", color = OledColors.Danger, fontSize = 11.sp)
                                        OutlinedButton(onClick = { controller.loadMoreBrowse() }, shape = RoundedCornerShape(10.dp)) {
                                            Text("重试下一页", fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    HitonseeLazyGridFastScrollOverlay(
                        gridState = gridState,
                        itemCount = state.items.size,
                        columns = cols,
                        headerOffset = 0,
                        topPadding = homeTopContentPadding,
                        bottomPadding = bottomPaddingDp.dp,
                    )
                }
            }
        }

        // 1:1 Hitonsee v1.4.0 Frameless Silk Minimal Top Bar:
        // - True edge-to-edge: includes statusBarInset inside and translates completely above y=0 when collapsed!
        // - Left: Optical Dial icon + single active channel label (tap opens dial, long-press resets filters)
        // - Middle: Transparent full-width tap-to-search region (quietly displays active filter hints with zero extra row!)
        // - Right: Minimal naked Search icon (plus My Tags icon when in Watched mode, or clear icon for temp queries)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .graphicsLayer {
                    val collapse = if (dialState?.isOpen == true) 0f
                    else chromeState?.collapseFraction ?: 0f
                    translationY = -collapse * topBarTotalPx
                    alpha = (1f - collapse * 0.80f).coerceIn(0f, 1f)
                }
                .background(topFeather)
                .padding(top = statusBarInset, bottom = topFeatherTail, start = 12.dp, end = 6.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(topBarContentHeight),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Left: Optical dual-arc icon + current channel label (tap -> dial, long-press -> clear filters)
                Row(
                    modifier = Modifier
                        .height(48.dp)
                        .combinedClickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                if (dialState != null) {
                                    dialState.openFromButton(
                                        initialMode = resolveInitialDialMode(state),
                                        onHaptic = { view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) },
                                    )
                                } else {
                                    showFilterSheet = true
                                }
                            },
                            onLongClick = {
                                if (hasActiveFilter || hasTemporaryQuery) {
                                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                    controller.resetAllFilters()
                                    Toast.makeText(context, "已清空全部首页筛选", Toast.LENGTH_SHORT).show()
                                }
                            },
                        )
                        .padding(end = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HomeDialTriggerIcon(
                        tint = Color(0xFFE8E8EE),
                        accentColor = SilkFeatheredGradients.OpticalPureWhite,
                    )
                    Text(
                        text = topBarTitle,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.2).sp,
                        color = Color(0xFFF5F5F7),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // Middle: Transparent hidden search area (shows restrained low-saturation active filter hint if any)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onOpenSearch,
                        )
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (middleFilterHint.isNotBlank()) {
                        Text(
                            text = middleFilterHint,
                            color = Color(0xFF8A8A94),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // Right: Minimal contextual naked action(s)
                if (state.tab == SearchTab.WATCHED && labState.authCookie.isLoggedIn) {
                    IconButton(
                        onClick = {
                            controller.loadMyTags()
                            showMyTagsSheet = true
                        },
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Style,
                            contentDescription = "管理云端关注标签",
                            tint = Color(0xFFD6D6DC),
                            modifier = Modifier.size(21.dp),
                        )
                    }
                } else if (hasTemporaryQuery) {
                    IconButton(
                        onClick = {
                            if (state.isImageLookupResult) {
                                controller.selectTab(SearchTab.POPULAR)
                            } else {
                                controller.resetAllFilters()
                            }
                        },
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "清除临时视角",
                            tint = Color(0xFFB4B4BC),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .testTag("browse_search_btn")
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onOpenSearch,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "搜索",
                        tint = Color(0xFFD6D6DC),
                        modifier = Modifier.size(23.dp),
                    )
                }

                // Naked Filter icon placed symmetrically right of Search (matches Favorites bar!)
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .testTag("browse_filter_btn")
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { showFilterSheet = true },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FilterList,
                        contentDescription = "筛选",
                        tint = if (hasActiveFilter) SilkFeatheredGradients.OpticalPureWhite else Color(0xFFD6D6DC),
                        modifier = Modifier.size(23.dp),
                    )
                    if (hasActiveFilter) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 8.dp, end = 8.dp)
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(SilkFeatheredGradients.OpticalPureWhite),
                        )
                    }
                }
            }

            // Non-blocking error banner when refreshing fails with existing items on screen
            if (state.error.isNotBlank() && state.items.isNotEmpty()) {
                Surface(
                    color = OledColors.Danger.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = state.error,
                            color = OledColors.Danger,
                            fontSize = 11.5.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "重试",
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { controller.refreshBrowse() },
                        )
                    }
                }
            }
        }
    }

    // Flat Hitonsee Long-Press Quick Action Sheet
    longPressedGallery?.let { item ->
        val isFav = item.favoriteSlot != null
        HitonseeBottomSheet(
            onDismissRequest = { longPressedGallery = null },
            scrollable = false,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        modifier = Modifier
                            .width(60.dp)
                            .aspectRatio(0.71f)
                            .clip(RoundedCornerShape(6.dp)),
                    ) {
                        EhAsyncBitmapImage(
                            engine = controller.engine,
                            url = item.coverUrl,
                            contentDescription = item.title,
                            modifier = Modifier.fillMaxSize(),
                            allowTapRetry = false,
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = item.titleJpn.ifBlank { item.title },
                            color = OledColors.TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            lineHeight = 18.sp,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(item.category.zhLabel, color = OledColors.TextSecondary, fontSize = 11.5.sp)
                            if (item.pages > 0) {
                                Text("· ${item.pages}P", color = OledColors.TextSecondary, fontSize = 11.5.sp)
                            }
                            if (item.rating > 0f) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Star, contentDescription = null, tint = OledColors.Warning, modifier = Modifier.size(12.dp))
                                    Spacer(Modifier.width(2.dp))
                                    Text("%.1f".format(item.rating), color = OledColors.TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                        Text("#${item.gid}", color = OledColors.TextMuted, fontSize = 11.sp)
                    }
                }

                HitonseeDivider()

                Button(
                    onClick = {
                        longPressedGallery = null
                        onOpenDetail(item.gid, item.token, item.coverUrl)
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("打开画廊详情", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                longPressedGallery = null
                                if (!labState.authCookie.isLoggedIn) {
                                    Toast.makeText(context, "请先登录后再使用云端收藏夹", Toast.LENGTH_SHORT).show()
                                    onOpenLogin()
                                } else {
                                    controller.updateGalleryFavorite(
                                        gid = item.gid,
                                        token = item.token,
                                        favcat = if (isFav) null else 0,
                                    ) { _, msg ->
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = null,
                                tint = if (isFav) OledColors.Danger else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (isFav) "取消收藏" else "快速收藏", color = OledColors.TextPrimary, fontSize = 12.5.sp)
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                val url = "${state.site.baseUrl}/g/${item.gid}/${item.token}/"
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("gallery_url", url))
                                longPressedGallery = null
                                Toast.makeText(context, "已复制画廊链接", Toast.LENGTH_SHORT).show()
                            },
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = OledColors.TextPrimary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("复制链接", color = OledColors.TextPrimary, fontSize = 12.5.sp)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    // Unified EhViewer-grade Quick Search Bookmark Bar BottomSheet
    if (showQuickSearchSheet) {
        val defaultName = remember(
            state.tab,
            state.toplistPeriod,
            state.keyword,
            state.selectedCategories,
            effectiveOnlyChinese,
            effectiveHideAi,
            state.minRating,
            state.jump,
        ) {
            buildDefaultQuickSearchName(
                tab = state.tab,
                toplistPeriod = state.toplistPeriod,
                keyword = state.keyword,
                categories = state.selectedCategories,
                onlyChinese = effectiveOnlyChinese,
                hideAi = effectiveHideAi,
                minRating = state.minRating,
                jump = state.jump,
            )
        }
        QuickSearchBookmarksSheet(
            controller = controller,
            currentView = QuickSearchCurrentView(
                defaultName = defaultName,
                tab = state.tab,
                toplistPeriod = state.toplistPeriod,
                keyword = state.keyword,
                categories = state.selectedCategories,
                minRating = state.minRating,
                minPages = state.minPages,
                maxPages = state.maxPages,
                showExpunged = state.showExpunged,
                onlyChinese = effectiveOnlyChinese,
                hideAi = effectiveHideAi,
                nextCursor = state.nextCursor,
                jump = state.jump,
                range = state.range,
            ),
            onDismiss = { showQuickSearchSheet = false },
            onSelectBookmark = { bm ->
                onOpenBookmark(bm)
                Toast.makeText(context, "已切换视角：${bm.name}", Toast.LENGTH_SHORT).show()
            },
            onEditBookmark = onEditBookmark,
        )
    }

    // Flat Hitonsee Quick Filter Sheet (with E-Hentai native Date / Time-Span Jump)
    if (showFilterSheet) {
        var draftCats by remember(state.selectedCategories) { mutableStateOf(state.selectedCategories) }
        var draftMinRating by remember(state.minRating) { mutableIntStateOf(state.minRating) }
        var draftMinPages by remember(state.minPages) { mutableStateOf(if (state.minPages > 0) state.minPages.toString() else "") }
        var draftMaxPages by remember(state.maxPages) { mutableStateOf(if (state.maxPages > 0) state.maxPages.toString() else "") }
        var draftOnlyChinese by remember(effectiveOnlyChinese) { mutableStateOf(effectiveOnlyChinese) }
        var draftHideAi by remember(effectiveHideAi) { mutableStateOf(effectiveHideAi) }
        var draftExpunged by remember(state.showExpunged) { mutableStateOf(state.showExpunged) }
        var draftJump by remember(state.jump) { mutableStateOf(state.jump.orEmpty()) }
        var draftRange by remember(state.range) { mutableStateOf(state.range?.toString().orEmpty()) }

        HitonseeBottomSheet(
            onDismissRequest = { showFilterSheet = false },
            scrollable = true,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("快速筛选", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    TextButton(
                        onClick = {
                            draftCats = emptySet()
                            draftMinRating = 0
                            draftMinPages = ""
                            draftMaxPages = ""
                            draftOnlyChinese = false
                            draftHideAi = false
                            draftExpunged = false
                            draftJump = ""
                            draftRange = ""
                        },
                    ) {
                        Text("重置", color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
                    }
                }

                HitonseeSectionCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    FilterSwitchRow("仅看中文汉化", "自动附加 language:chinese$", draftOnlyChinese) { draftOnlyChinese = it }
                    HitonseeDivider()
                    FilterSwitchRow("屏蔽 AI 生成图", "自动排除 -other:\"ai generated$\"", draftHideAi) { draftHideAi = it }
                    HitonseeDivider()
                    FilterSwitchRow("包含已删除画廊", "开启官方 f_sh 选项", draftExpunged) { draftExpunged = it }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("最低评分", color = OledColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(0 to "不限", 2 to "≥2★", 3 to "≥3★", 4 to "≥4★", 5 to "5★").forEach { (r, label) ->
                            HitonseeTagChip(
                                label = label,
                                selected = draftMinRating == r,
                                onClick = { draftMinRating = r },
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("页数区间", color = OledColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = draftMinPages,
                            onValueChange = { draftMinPages = it.filter(Char::isDigit).take(5) },
                            label = { Text("最少页数", fontSize = 11.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            colors = igonsoTextFieldColors(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = draftMaxPages,
                            onValueChange = { draftMaxPages = it.filter(Char::isDigit).take(5) },
                            label = { Text("最多页数", fontSize = 11.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            colors = igonsoTextFieldColors(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                // EhViewer-style Native Date / Time-Span / Percentage Jump
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("按日期 / 时间跨度直跳（E 站原生）", color = OledColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(
                            "" to "最新",
                            "1d" to "1天前",
                            "3d" to "3天前",
                            "1w" to "1周前",
                            "1m" to "1月前",
                            "6m" to "半年前",
                            "1y" to "1年前",
                        ).forEach { (code, label) ->
                            HitonseeTagChip(
                                label = label,
                                selected = draftJump == code && draftRange.isBlank(),
                                onClick = {
                                    draftJump = code
                                    draftRange = ""
                                },
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = draftJump,
                            onValueChange = {
                                draftJump = it.trim().take(12)
                                if (draftJump.isNotEmpty()) draftRange = ""
                            },
                            label = { Text("指定日期 YYYY-MM-DD", fontSize = 11.sp) },
                            placeholder = { Text("如 2025-10-01", fontSize = 11.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            colors = igonsoTextFieldColors(),
                            modifier = Modifier.weight(1.35f),
                        )
                        OutlinedTextField(
                            value = draftRange,
                            onValueChange = { raw ->
                                val digits = raw.filter(Char::isDigit).take(3)
                                draftRange = digits
                                if (digits.isNotEmpty()) draftJump = ""
                            },
                            label = { Text("位置 % (0-100)", fontSize = 11.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            colors = igonsoTextFieldColors(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(0.85f),
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("官方分类（留空 = 全部）", color = OledColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        officialCategories.forEach { cat ->
                            val active = cat in draftCats
                            HitonseeTagChip(
                                label = cat.zhLabel,
                                selected = active,
                                onClick = {
                                    draftCats = if (active) draftCats - cat else draftCats + cat
                                },
                            )
                        }
                    }
                }

                Button(
                    onClick = {
                        showFilterSheet = false
                        val jumpVal = draftJump.trim().takeIf { it.isNotEmpty() }
                        val rangeVal = draftRange.toIntOrNull()?.coerceIn(0, 100)
                        controller.applyQuickFilters(
                            categories = draftCats,
                            minRating = draftMinRating,
                            minPages = draftMinPages.toIntOrNull() ?: 0,
                            maxPages = draftMaxPages.toIntOrNull() ?: 0,
                            showExpunged = draftExpunged,
                            onlyChinese = draftOnlyChinese,
                            hideAi = draftHideAi,
                        )
                        if (jumpVal != state.jump || rangeVal != state.range) {
                            controller.applyDateJump(jumpVal, rangeVal)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("应用筛选", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    if (showMyTagsSheet) {
        CloudMyTagsSheet(
            controller = controller,
            onDismiss = { showMyTagsSheet = false },
        )
    }
}

private fun formatJumpLabel(jump: String?): String = when (jump?.lowercase()) {
    "1d" -> "1天前"
    "3d" -> "3天前"
    "1w" -> "1周前"
    "2w" -> "2周前"
    "1m" -> "1月前"
    "6m" -> "半年前"
    "1y" -> "1年前"
    else -> jump.orEmpty()
}

private fun buildDefaultQuickSearchName(
    tab: SearchTab,
    toplistPeriod: ToplistPeriod,
    keyword: String,
    categories: Set<EhCategory>,
    onlyChinese: Boolean,
    hideAi: Boolean,
    minRating: Int,
    jump: String?,
): String {
    if (keyword.isNotBlank()) return keyword.trim().take(28)
    val parts = buildList {
        if (tab == SearchTab.TOPLIST) {
            add("榜单·${toplistPeriod.label}")
        } else {
            add(tab.label)
        }
        if (categories.isNotEmpty()) {
            add(categories.take(2).joinToString("/") { it.zhLabel })
        }
        if (onlyChinese) add("中文")
        if (hideAi) add("无AI")
        if (minRating in 2..5) add("${minRating}星+")
        if (!jump.isNullOrBlank()) add(formatJumpLabel(jump))
    }
    return parts.joinToString(" · ").take(48).ifBlank { "首页视角" }
}

@Composable
private fun FilterSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, color = OledColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = OledColors.TextSecondary, fontSize = 11.sp)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ActiveFilterTag(
    label: String,
    icon: ImageVector? = null,
    onRemove: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .clickable { onRemove() }
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = primary, modifier = Modifier.size(12.dp))
        }
        Text(
            text = label,
            color = primary,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Icon(Icons.Rounded.Close, contentDescription = "清除", tint = primary.copy(alpha = 0.78f), modifier = Modifier.size(12.dp))
    }
}

@Composable
internal fun CleanEmptyBlock(
    icon: ImageVector,
    title: String,
    subtitle: String,
    iconTint: Color = OledColors.TextSecondary,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, contentDescription = null, tint = iconTint.copy(alpha = 0.85f), modifier = Modifier.size(34.dp))
        Text(
            text = title,
            color = OledColors.TextPrimary,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            textAlign = TextAlign.Center,
        )
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                color = OledColors.TextSecondary,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                textAlign = TextAlign.Center,
            )
        }
        if (action != null) {
            Spacer(Modifier.height(4.dp))
            action()
        }
    }
}
