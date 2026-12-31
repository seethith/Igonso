package com.igonso.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.igonso.app.ui.theme.OledColors
import com.igonso.app.ui.viewmodel.IgonsoController
import com.igonso.eh.model.FavoriteFolder
import com.igonso.eh.model.GalleryDetail
import com.igonso.eh.tags.EhCommentFilter
import com.igonso.eh.tags.EhGalleryFilter
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.roundToInt

private data class TagWikiInspectTarget(
    val namespace: String,
    val rawTag: String,
    val zhName: String,
    val intro: String,
    val queryToken: String,
)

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

    val statusTopDp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottomDp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    var scrolledPastHeader by remember(gid) { mutableStateOf(false) }

    val bgColor = MaterialTheme.colorScheme.background
    val topBarFeather = remember(bgColor) {
        Brush.verticalGradient(
            0.0f to bgColor.copy(alpha = 0.96f),
            0.78f to bgColor.copy(alpha = 0.86f),
            1.0f to Color.Transparent,
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .imePadding(),
    ) {
        // Subtle Hitonsee-matched blurred cover atmosphere fading cleanly into #000000
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(310.dp + statusTopDp),
        ) {
            val safeBackdrop = backdropBitmap?.takeIf { !it.isRecycled }
            if (safeBackdrop != null) {
                val img = remember(safeBackdrop) { safeBackdrop.asImageBitmap() }
                Image(
                    bitmap = img,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(28.dp)
                        .graphicsLayer {
                            alpha = 0.24f
                            scaleX = 1.15f
                            scaleY = 1.15f
                        },
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to glowColor.copy(alpha = 0.16f),
                            0.42f to bgColor.copy(alpha = 0.65f),
                            0.85f to bgColor.copy(alpha = 0.95f),
                            1.0f to bgColor,
                        ),
                    ),
            )
        }

        when {
            isCurrentLoading -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = statusTopDp + 64.dp, start = 14.dp, end = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
                        if (coverUrl.isNotBlank()) {
                            EhAsyncBitmapImage(
                                engine = controller.engine,
                                url = coverUrl,
                                contentDescription = null,
                                modifier = Modifier
                                    .width(136.dp)
                                    .aspectRatio(0.71f)
                                    .clip(RoundedCornerShape(6.dp)),
                                allowTapRetry = false,
                            )
                        } else {
                            IgonsoShimmerBox(
                                modifier = Modifier
                                    .width(136.dp)
                                    .aspectRatio(0.71f)
                                    .clip(RoundedCornerShape(6.dp)),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            IgonsoShimmerBox(modifier = Modifier.fillMaxWidth().height(18.dp).clip(RoundedCornerShape(4.dp)))
                            IgonsoShimmerBox(modifier = Modifier.fillMaxWidth(0.76f).height(15.dp).clip(RoundedCornerShape(4.dp)))
                            IgonsoShimmerBox(modifier = Modifier.fillMaxWidth(0.50f).height(12.dp).clip(RoundedCornerShape(4.dp)))
                            Spacer(Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(14.dp), color = accent)
                                Text("正在解析画廊信息...", color = OledColors.TextSecondary, fontSize = 12.sp)
                            }
                        }
                    }
                    IgonsoShimmerBox(modifier = Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(10.dp)))
                    IgonsoShimmerBox(modifier = Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(10.dp)))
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
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            // Clean 6dp Hitonsee Cover (no border, tap starts reading)
                            Box(
                                modifier = Modifier
                                    .width(if (useTabletSplit) 124.dp else 138.dp)
                                    .aspectRatio(0.71f)
                                    .clip(RoundedCornerShape(6.dp))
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

                            // Right Metadata Column
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                val displayTitle = detail.titleJpn.ifBlank { detail.title }
                                Text(
                                    text = displayTitle,
                                    color = OledColors.TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    lineHeight = 21.sp,
                                    maxLines = 4,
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
                                        color = accent,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.clickable {
                                            onSearchTag("uploader:\"${detail.uploader}\"")
                                        },
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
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
                                        Icon(Icons.Rounded.Star, contentDescription = null, tint = OledColors.Warning, modifier = Modifier.size(14.dp))
                                        Text(
                                            text = "%.2f (%d)".format(detail.rating, detail.ratingCount),
                                            color = OledColors.TextPrimary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                    Text("收藏 ${detail.favoriteCount}", color = OledColors.TextSecondary, fontSize = 12.sp, maxLines = 1)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(detail.category.zhLabel, color = OledColors.TextSecondary, fontSize = 12.sp, maxLines = 1)
                                    if (detail.pages > 0) Text("${detail.pages}P", color = OledColors.TextSecondary, fontSize = 12.sp, maxLines = 1)
                                    if (detail.fileSize.isNotBlank()) Text(detail.fileSize, color = OledColors.TextSecondary, fontSize = 12.sp, maxLines = 1)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "#${detail.gid}",
                                        color = OledColors.TextMuted,
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        modifier = Modifier.clickable {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText("gid", detail.gid.toString()))
                                            Toast.makeText(context, "已复制 #${detail.gid}", Toast.LENGTH_SHORT).show()
                                        },
                                    )
                                    if (detail.posted.isNotBlank()) Text(detail.posted.take(10), color = OledColors.TextMuted, fontSize = 11.5.sp, maxLines = 1)
                                }
                                if (detail.favoriteName.isNotBlank()) {
                                    Text("★ ${detail.favoriteName}", color = favColor, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }

                        if (state.actionBanner.isNotBlank()) {
                            Surface(shape = RoundedCornerShape(8.dp), color = accent.copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth()) {
                                Text(state.actionBanner, color = accent, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            Row(modifier = Modifier.fillMaxWidth().height(40.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                    Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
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
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (isFav) "已收藏" else "收藏", color = if (isFav) favColor else OledColors.TextPrimary.copy(alpha = 0.88f), fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(10.dp)).clickable {
                                        controller.loadGalleryTorrents()
                                        showTorrentsSheet = true
                                    },
                                ) {
                                    Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.Link, contentDescription = "种子", tint = if (detail.torrentCount > 0) accent else OledColors.TextSecondary, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (detail.torrentCount > 0) "种子 (${detail.torrentCount})" else "种子", color = if (detail.torrentCount > 0) OledColors.TextPrimary else OledColors.TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(10.dp)).clickable {
                                        val q = buildSimilarGalleryQuery(detail)
                                        if (q.isNotBlank()) onSearchTag(q)
                                        else Toast.makeText(context, "未提取到可用于搜索相似画廊的标题关键词", Toast.LENGTH_SHORT).show()
                                    },
                                ) {
                                    Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.AutoMirrored.Rounded.ManageSearch, contentDescription = "相似画廊", tint = OledColors.TextPrimary.copy(alpha = 0.85f), modifier = Modifier.size(17.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("相似画廊", color = OledColors.TextPrimary.copy(alpha = 0.88f), fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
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
                    onClick = {
                        keyboard?.hide()
                        onBack()
                    },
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

                IconButton(
                    onClick = {
                        val link = "${labState.config.site.baseUrl}/g/$gid/$token/"
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("gallery_url", link))
                        Toast.makeText(context, "已复制画廊链接", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        Icons.Rounded.Share,
                        contentDescription = "分享链接",
                        tint = Color.White.copy(alpha = 0.86f),
                        modifier = Modifier.size(20.dp),
                    )
                }

                // Top-Right Naked Download Icon (replaces Refresh completely!)
                matchedDetail?.let { d ->
                    val topDlTask = downloadTasks.firstOrNull { it.gid == d.gid }
                    val topDlTint = when (topDlTask?.status) {
                        DownloadStatus.COMPLETED -> OledColors.Success
                        DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> accent
                        DownloadStatus.PAUSED -> OledColors.Warning
                        DownloadStatus.FAILED -> OledColors.Danger
                        null -> Color.White.copy(alpha = 0.86f)
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                when (topDlTask?.status) {
                                    null -> {
                                        requestNotifPermission()
                                        controller.enqueueDownload(d)
                                        Toast.makeText(context, "开始离线下载全本 (${d.pages} 页)", Toast.LENGTH_SHORT).show()
                                    }
                                    DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> {
                                        controller.pauseDownload(d.gid)
                                        Toast.makeText(context, "已暂停下载", Toast.LENGTH_SHORT).show()
                                    }
                                    DownloadStatus.PAUSED, DownloadStatus.FAILED -> {
                                        requestNotifPermission()
                                        controller.resumeDownload(d.gid)
                                        Toast.makeText(context, "继续下载...", Toast.LENGTH_SHORT).show()
                                    }
                                    DownloadStatus.COMPLETED -> {
                                        Toast.makeText(context, "已完整离线，阅读时自动 0ms 直读", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Icon(
                            imageVector = when (topDlTask?.status) {
                                DownloadStatus.COMPLETED -> Icons.Rounded.DownloadDone
                                DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> Icons.Rounded.Pause
                                DownloadStatus.PAUSED -> Icons.Rounded.PlayArrow
                                DownloadStatus.FAILED -> Icons.Rounded.Refresh
                                null -> Icons.Rounded.Download
                            },
                            contentDescription = "离线下载",
                            tint = topDlTint,
                            modifier = Modifier.size(21.dp),
                        )
                        if (topDlTask?.status == DownloadStatus.DOWNLOADING || topDlTask?.status == DownloadStatus.QUEUED) {
                            Text(
                                text = "${(topDlTask.progress * 100).roundToInt()}%",
                                color = topDlTint,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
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
