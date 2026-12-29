package com.igonso.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.rounded.Send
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
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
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
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.igonso.app.LocalRequestNotificationPermission
import com.igonso.app.data.DownloadStatus
import com.igonso.app.ui.components.EditorialChannelBar
import com.igonso.app.ui.components.ObsidianGlassCard
import com.igonso.app.ui.components.rememberCoverAmbientPalette
import com.igonso.app.ui.components.specularRimBrush
import com.igonso.app.ui.theme.OledColors
import com.igonso.app.ui.viewmodel.IgonsoController
import com.igonso.eh.model.GalleryDetail
import com.igonso.eh.tags.EhCommentFilter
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

private enum class DetailSectionTab(val label: String) {
    TAGS_PREVIEWS("标签与预览"),
    COMMENTS("评论区"),
}

/**
 * Cinematic Ambient Gallery Detail Screen:
 * - Top ambient glow bleeds seamlessly behind the transparent status bar
 * - Instant 0ms cover + skeleton preview while metadata loads, dynamic scrolling top-bar title
 * - Offline snapshot fallback, memoized comment filtering, login-guided favorite/rating/comment actions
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

    var activeSection by remember(gid) { mutableStateOf(DetailSectionTab.TAGS_PREVIEWS) }
    var showFavoritePicker by remember(gid) { mutableStateOf(false) }
    var showRatingDialog by remember(gid) { mutableStateOf(false) }
    var showTorrentsSheet by remember(gid) { mutableStateOf(false) }
    var commentDraft by remember(gid) { mutableStateOf("") }
    var showHiddenComments by remember(gid) { mutableStateOf(false) }
    var tagWikiTarget by remember(gid) { mutableStateOf<TagWikiInspectTarget?>(null) }

    LaunchedEffect(gid, token) {
        controller.openGalleryDetail(gid, token, fallbackCoverUrl = initialCoverUrl)
    }

    // Refresh detail automatically if user logs in/out or switches site while this DetailScreen is on the back stack
    var lastAuthSiteContext by remember(gid) { mutableStateOf(labState.authCookie.memberId to labState.config.site) }
    LaunchedEffect(labState.authCookie.memberId, labState.config.site) {
        val cur = labState.authCookie.memberId to labState.config.site
        if (cur != lastAuthSiteContext) {
            lastAuthSiteContext = cur
            controller.openGalleryDetail(gid, token, fallbackCoverUrl = initialCoverUrl, forceRefresh = true)
        }
    }

    // Auto-dismiss transient action banners after 3.5s (preserve offline indicator banner)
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

    val statusTopDp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottomDp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    var scrolledPastHeader by remember(gid) { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OledColors.Background)
            .imePadding(),
    ) {
        // Cinematic top ambient glow bleeding cleanly behind transparent status bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(290.dp + statusTopDp)
                .background(
                    Brush.verticalGradient(
                        0.0f to glowColor.copy(alpha = 0.26f),
                        0.55f to glowColor.copy(alpha = 0.08f),
                        1.0f to Color.Transparent,
                    )
                ),
        )

        when {
            isCurrentLoading -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = statusTopDp + 64.dp, start = 18.dp, end = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
                        if (coverUrl.isNotBlank()) {
                            EhAsyncBitmapImage(
                                engine = controller.engine,
                                url = coverUrl,
                                contentDescription = null,
                                modifier = Modifier
                                    .width(114.dp)
                                    .aspectRatio(0.71f)
                                    .clip(RoundedCornerShape(10.dp)),
                                allowTapRetry = false,
                            )
                        } else {
                            com.igonso.app.ui.components.IgonsoShimmerBox(
                                modifier = Modifier
                                    .width(114.dp)
                                    .aspectRatio(0.71f)
                                    .clip(RoundedCornerShape(10.dp)),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            com.igonso.app.ui.components.IgonsoShimmerBox(
                                modifier = Modifier.fillMaxWidth().height(16.dp).clip(RoundedCornerShape(5.dp)),
                            )
                            com.igonso.app.ui.components.IgonsoShimmerBox(
                                modifier = Modifier.fillMaxWidth(0.72f).height(14.dp).clip(RoundedCornerShape(5.dp)),
                            )
                            com.igonso.app.ui.components.IgonsoShimmerBox(
                                modifier = Modifier.fillMaxWidth(0.5f).height(12.dp).clip(RoundedCornerShape(5.dp)),
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(14.dp), color = accent)
                                Text("正在加载画廊元数据...", color = OledColors.TextSecondary, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
            currentError.isNotBlank() -> {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(currentError, color = OledColors.Danger, fontSize = 13.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = { controller.openGalleryDetail(gid, token, initialCoverUrl, forceRefresh = true) }) {
                                Text("重试")
                            }
                            if (!labState.authCookie.isLoggedIn) {
                                OutlinedButton(onClick = onOpenLogin) {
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
                LaunchedEffect(gridState) {
                    snapshotFlow { gridState.firstVisibleItemIndex > 0 }
                        .distinctUntilChanged()
                        .collect { scrolledPastHeader = it }
                }
                val shouldAutoLoadMore by remember(
                    activeSection,
                    tokens.size,
                    state.hasMorePreviews,
                    state.isLoadingMorePreviews,
                    state.firstSpriteSheetReady,
                    state.previewLoadError,
                ) {
                    derivedStateOf {
                        val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                        val totalItems = gridState.layoutInfo.totalItemsCount
                        activeSection == DetailSectionTab.TAGS_PREVIEWS &&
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
                val filteredComments = remember(detail.comments, uiPrefs.commentFilterKeywords) {
                    EhCommentFilter.filterComments(detail.comments, uiPrefs.commentFilterKeywords)
                }

                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(4),
                    contentPadding = PaddingValues(
                        start = 14.dp,
                        end = 14.dp,
                        top = statusTopDp + 54.dp,
                        bottom = navBottomDp + 96.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    // Header info block
                    item(span = { GridItemSpan(4) }) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(modifier = Modifier.fillMaxWidth()) {
                                EhAsyncBitmapImage(
                                    engine = controller.engine,
                                    url = coverUrl,
                                    contentDescription = detail.title,
                                    modifier = Modifier
                                        .width(126.dp)
                                        .aspectRatio(0.71f)
                                        .clip(RoundedCornerShape(10.dp)),
                                )
                                Spacer(Modifier.width(13.dp))
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    val displayTitle = detail.titleJpn.ifBlank { detail.title }
                                    Text(
                                        text = displayTitle,
                                        color = OledColors.TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        lineHeight = 20.sp,
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.combinedClickable(
                                            onClick = {},
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                cm.setPrimaryClip(ClipData.newPlainText("title", displayTitle))
                                                Toast.makeText(context, "已复制画廊标题", Toast.LENGTH_SHORT).show()
                                            },
                                        ),
                                    )
                                    if (detail.titleJpn.isNotBlank() && detail.title != detail.titleJpn) {
                                        Text(
                                            text = detail.title,
                                            color = OledColors.TextSecondary,
                                            fontSize = 11.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        val catColor = Color(detail.category.colorHex)
                                        Surface(
                                            shape = RoundedCornerShape(5.dp),
                                            color = catColor.copy(alpha = 0.22f),
                                            border = BorderStroke(1.dp, catColor.copy(alpha = 0.7f)),
                                        ) {
                                            Text(
                                                detail.category.zhLabel,
                                                color = catColor,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                        Text(
                                            text = "${detail.pages} 页 · ${detail.fileSize}",
                                            color = OledColors.TextSecondary,
                                            fontSize = 11.sp,
                                        )
                                    }

                                    // Interactive Star Rating Row (guarded when logged out)
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable {
                                                if (!labState.authCookie.isLoggedIn) {
                                                    Toast.makeText(context, "请先登录账号后再评分", Toast.LENGTH_SHORT).show()
                                                    onOpenLogin()
                                                } else {
                                                    showRatingDialog = true
                                                }
                                            }
                                            .padding(vertical = 2.dp),
                                    ) {
                                        Icon(Icons.Rounded.Star, contentDescription = null, tint = OledColors.Warning, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(3.dp))
                                        Text(
                                            text = "%.2f (%d) · 点此评分".format(detail.rating, detail.ratingCount),
                                            color = accent,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }

                                    Text(
                                        text = "收藏 ${detail.favoriteCount}${if (detail.favoriteName.isNotBlank()) " · 已藏「${detail.favoriteName}」" else ""}",
                                        color = OledColors.TextSecondary,
                                        fontSize = 11.sp,
                                    )
                                    if (detail.uploader.isNotBlank()) {
                                        Text(
                                            text = "上传者：${detail.uploader}  ${detail.posted}",
                                            color = OledColors.TextSecondary,
                                            fontSize = 11.sp,
                                            modifier = Modifier.clickable {
                                                onSearchTag("uploader:\"${detail.uploader}\"")
                                            },
                                        )
                                    }
                                }
                            }

                            if (state.actionBanner.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = accent.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = state.actionBanner,
                                        color = accent,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    )
                                }
                            }

                            if (detail.parentLink != null || detail.newerVersions.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    detail.parentLink?.let { parent ->
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = OledColors.Surface,
                                            border = BorderStroke(1.dp, specularRimBrush()),
                                            modifier = Modifier.clickable { onOpenGallery(parent.gid, parent.token, "") },
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Icon(Icons.Rounded.History, contentDescription = null, tint = accent, modifier = Modifier.size(13.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("父版本 #${parent.gid}", color = OledColors.TextPrimary, fontSize = 11.sp)
                                            }
                                        }
                                    }
                                    detail.newerVersions.forEach { newer ->
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = accent.copy(alpha = 0.15f),
                                            border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
                                            modifier = Modifier.clickable { onOpenGallery(newer.gid, newer.token, "") },
                                        ) {
                                            Text(
                                                text = "新版：${newer.title.take(20)}",
                                                color = accent,
                                                fontSize = 11.sp,
                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                            )
                                        }
                                    }
                                }
                            }

                            EditorialChannelBar(
                                items = DetailSectionTab.entries,
                                selected = activeSection,
                                labelOf = { tab ->
                                    if (tab == DetailSectionTab.COMMENTS) "${tab.label} (${detail.comments.size})"
                                    else tab.label
                                },
                                onSelect = { activeSection = it },
                                fontSizeSp = 15.5f,
                            )
                        }
                    }

                    when (activeSection) {
                        DetailSectionTab.TAGS_PREVIEWS -> {
                            if (detail.tagsByNamespace.isNotEmpty()) {
                                item(span = { GridItemSpan(4) }) {
                                    ObsidianGlassCard(contentPadding = 12.dp) {
                                        Text("标签（点按搜索 · 长按查百科/全局屏蔽）", color = OledColors.TextSecondary, fontSize = 11.sp)
                                        detail.tagsByNamespace.forEach { (ns, tags) ->
                                            Row(
                                                modifier = Modifier.padding(vertical = 2.dp),
                                                verticalAlignment = Alignment.Top,
                                            ) {
                                                Text(
                                                    text = translator.translateNamespace(ns),
                                                    color = OledColors.TextSecondary,
                                                    fontSize = 11.sp,
                                                    modifier = Modifier.width(52.dp).padding(top = 4.dp),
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
                                                        val isBlocked = queryToken in uiPrefs.blockedTags
                                                        Surface(
                                                            shape = RoundedCornerShape(6.dp),
                                                            color = if (isBlocked) OledColors.Danger.copy(alpha = 0.14f) else OledColors.SurfaceElevated,
                                                            border = BorderStroke(1.dp, if (isBlocked) OledColors.Danger.copy(alpha = 0.5f) else OledColors.Hairline),
                                                            modifier = Modifier.combinedClickable(
                                                                onClick = { onSearchTag(queryToken) },
                                                                onLongClick = {
                                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                    tagWikiTarget = TagWikiInspectTarget(
                                                                        namespace = ns,
                                                                        rawTag = rawTag,
                                                                        zhName = zh,
                                                                        intro = intro,
                                                                        queryToken = queryToken,
                                                                    )
                                                                },
                                                            ),
                                                        ) {
                                                            Text(
                                                                text = if (isBlocked) "× $zh" else zh,
                                                                color = if (isBlocked) OledColors.Danger else OledColors.TextPrimary,
                                                                fontSize = 11.sp,
                                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            item(span = { GridItemSpan(4) }) {
                                Text(
                                    text = if (!state.firstSpriteSheetReady) {
                                        "雪碧图下载中…（已解析 ${tokens.size} / ${detail.pages.coerceAtLeast(tokens.size)} 页索引，点击可直接阅读）"
                                    } else {
                                        "雪碧图预览（已加载 ${tokens.size} / ${detail.pages.coerceAtLeast(tokens.size)} 页 · 点击直达）"
                                    },
                                    color = if (!state.firstSpriteSheetReady) accent else OledColors.TextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }

                            items(tokens, key = { it.pageIndex }) { entry ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(0.7f)
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { onStartRead(detail, entry.pageIndex) },
                                ) {
                                    EhAsyncBitmapImage(
                                        engine = controller.engine,
                                        url = entry.previewUrl,
                                        sprite = entry.sprite,
                                        modifier = Modifier.fillMaxSize(),
                                        allowTapRetry = false,
                                    )
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .background(Color.Black.copy(alpha = 0.72f))
                                            .padding(horizontal = 4.dp, vertical = 1.dp),
                                    ) {
                                        Text("${entry.pageIndex}", color = Color.White, fontSize = 10.sp)
                                    }
                                }
                            }

                            item(span = { GridItemSpan(4) }) {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    when {
                                        state.isLoadingMorePreviews -> {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                                Spacer(Modifier.width(8.dp))
                                                Text("正在加载第 ${state.loadedPreviewPages + 1} 批预览...", color = OledColors.TextSecondary, fontSize = 12.sp)
                                            }
                                        }
                                        state.previewLoadError.isNotBlank() -> {
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Text("加载更多预览失败：${state.previewLoadError}", color = OledColors.Danger, fontSize = 11.sp)
                                                OutlinedButton(onClick = { controller.loadMoreDetailPreviews() }, shape = RoundedCornerShape(8.dp)) {
                                                    Text("重试加载预览", fontSize = 12.sp)
                                                }
                                            }
                                        }
                                        state.hasMorePreviews -> {
                                            OutlinedButton(onClick = { controller.loadMoreDetailPreviews() }, shape = RoundedCornerShape(8.dp)) {
                                                Text("加载更多预览（${tokens.size} / ${detail.pages} 页）", fontSize = 12.sp)
                                            }
                                        }
                                        else -> {
                                            Text("已加载全部 ${tokens.size} 页预览", color = OledColors.TextSecondary, fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }

                        DetailSectionTab.COMMENTS -> {
                            val hiddenCount = (detail.comments.size - filteredComments.size).coerceAtLeast(0)
                            val displayedComments = if (showHiddenComments) detail.comments else filteredComments

                            item(span = { GridItemSpan(4) }) {
                                val trimmedLen = commentDraft.trim().length
                                ObsidianGlassCard(contentPadding = 12.dp) {
                                    if (!labState.authCookie.isLoggedIn) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text("登录 E-Hentai 账号后可发表评论与点赞", color = OledColors.TextSecondary, fontSize = 12.sp)
                                            OutlinedButton(onClick = onOpenLogin, shape = RoundedCornerShape(8.dp)) {
                                                Text("去登录", fontSize = 11.sp)
                                            }
                                        }
                                    } else {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedTextField(
                                            value = commentDraft,
                                            onValueChange = { commentDraft = it },
                                            placeholder = {
                                                Text(
                                                    if (labState.authCookie.isLoggedIn) "发表评论（至少 10 个字符）..." else "请先登录后发表评论",
                                                    fontSize = 12.sp,
                                                )
                                            },
                                            supportingText = if (labState.authCookie.isLoggedIn && commentDraft.isNotEmpty() && trimmedLen < 10) {
                                                { Text("还差 ${10 - trimmedLen} 个字符", color = OledColors.Warning, fontSize = 10.sp) }
                                            } else null,
                                            enabled = labState.authCookie.isLoggedIn && !state.isSubmittingComment,
                                            maxLines = 4,
                                            colors = OutlinedTextFieldDefaults.colors(
                                                focusedBorderColor = accent,
                                                unfocusedBorderColor = OledColors.Hairline,
                                                focusedTextColor = OledColors.TextPrimary,
                                                unfocusedTextColor = OledColors.TextPrimary,
                                            ),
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
                                            enabled = labState.authCookie.isLoggedIn && trimmedLen >= 10 && !state.isSubmittingComment,
                                        ) {
                                            if (state.isSubmittingComment) {
                                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                            } else {
                                                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "发表", tint = accent)
                                            }
                                        }
                                    }
                                    }
                                    if (hiddenCount > 0) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = "本地评论过滤已隐藏 $hiddenCount 条广告/屏蔽词评论",
                                                color = OledColors.TextSecondary,
                                                fontSize = 11.sp,
                                            )
                                            Text(
                                                text = if (showHiddenComments) "重新隐藏" else "临时展开",
                                                color = accent,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.clickable { showHiddenComments = !showHiddenComments },
                                            )
                                        }
                                    }
                                }
                            }

                            if (displayedComments.isEmpty()) {
                                item(span = { GridItemSpan(4) }) {
                                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                        Text(
                                            if (hiddenCount > 0) "全部 $hiddenCount 条评论已被屏蔽词过滤" else "暂无评论",
                                            color = OledColors.TextSecondary,
                                            fontSize = 13.sp,
                                        )
                                    }
                                }
                            } else {
                                itemsIndexed(
                                    items = displayedComments,
                                    key = { idx, c -> if (c.id > 0L) "c_${c.id}_$idx" else "cu_${c.author}_${c.posted}_$idx" },
                                    span = { _, _ -> GridItemSpan(4) },
                                ) { _, c ->
                                    ObsidianGlassCard(
                                        accent = if (c.isUploader) accent else null,
                                        contentPadding = 12.dp,
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(c.author, color = OledColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                                if (c.isUploader) {
                                                    Spacer(Modifier.width(6.dp))
                                                    Surface(
                                                        shape = RoundedCornerShape(4.dp),
                                                        color = accent.copy(alpha = 0.2f),
                                                    ) {
                                                        Text("上传者", color = accent, fontSize = 9.sp, modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp))
                                                    }
                                                }
                                            }
                                            Text(c.posted, color = OledColors.TextSecondary, fontSize = 10.sp)
                                        }
                                        Text(c.contentText, color = OledColors.TextPrimary, fontSize = 13.sp, lineHeight = 19.sp)
                                        if (!c.isUploader) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Text("评分 ${if (c.score > 0) "+${c.score}" else "${c.score}"}", color = OledColors.TextSecondary, fontSize = 11.sp)
                                                if (c.canVote) {
                                                    IconButton(onClick = { controller.voteGalleryComment(c.id, 1) }, modifier = Modifier.size(28.dp)) {
                                                        Icon(Icons.Rounded.ThumbUp, contentDescription = "赞", tint = if (c.myVote > 0) accent else OledColors.TextSecondary, modifier = Modifier.size(14.dp))
                                                    }
                                                    IconButton(onClick = { controller.voteGalleryComment(c.id, -1) }, modifier = Modifier.size(28.dp)) {
                                                        Icon(Icons.Rounded.ThumbDown, contentDescription = "踩", tint = if (c.myVote < 0) OledColors.Danger else OledColors.TextSecondary, modifier = Modifier.size(14.dp))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Floating Golden Thumb Bottom Action Bar (with navigationBarsPadding)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color.Transparent,
                                0.35f to OledColors.Background.copy(alpha = 0.92f),
                                1.0f to OledColors.Background,
                            )
                        )
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val resumePage = state.savedProgressPage.coerceIn(1, detail.pages.coerceAtLeast(1))
                        Button(
                            onClick = { onStartRead(detail, resumePage) },
                            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).height(48.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (resumePage > 1) "继续阅读 · 第 $resumePage 页" else "开始极速阅读",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                maxLines = 1,
                            )
                        }

                        // Heart Favorite button (login-guided + anti-double-tap loading indicator)
                        val isFav = detail.favoriteSlot != null
                        Surface(
                            shape = CircleShape,
                            color = if (isFav) OledColors.Danger.copy(alpha = 0.18f) else OledColors.Surface,
                            border = BorderStroke(1.dp, specularRimBrush(accent = if (isFav) OledColors.Danger else null)),
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .combinedClickable(
                                    enabled = !state.isUpdatingFavorite,
                                    onClick = {
                                        if (!labState.authCookie.isLoggedIn) {
                                            Toast.makeText(context, "请先登录后使用云端收藏夹", Toast.LENGTH_SHORT).show()
                                            onOpenLogin()
                                        } else if (isFav) {
                                            controller.loadCurrentFavoriteNote()
                                            showFavoritePicker = true
                                        } else {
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
                            Box(contentAlignment = Alignment.Center) {
                                if (state.isUpdatingFavorite) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = accent,
                                    )
                                } else {
                                    Icon(
                                        if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                        contentDescription = "收藏（长按选夹）",
                                        tint = if (isFav) OledColors.Danger else OledColors.TextPrimary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }

                        // Offline Full-Gallery Download Button (distinct FAILED vs PAUSED icon!)
                        val dlTask = downloadTasks.firstOrNull { it.gid == detail.gid }
                        Surface(
                            shape = CircleShape,
                            color = when (dlTask?.status) {
                                DownloadStatus.COMPLETED -> OledColors.Success.copy(alpha = 0.18f)
                                DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> accent.copy(alpha = 0.18f)
                                DownloadStatus.FAILED -> OledColors.Danger.copy(alpha = 0.18f)
                                else -> OledColors.Surface
                            },
                            border = BorderStroke(
                                1.dp,
                                specularRimBrush(
                                    accent = when (dlTask?.status) {
                                        DownloadStatus.COMPLETED -> OledColors.Success
                                        DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> accent
                                        DownloadStatus.FAILED -> OledColors.Danger
                                        else -> null
                                    }
                                ),
                            ),
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable {
                                    when (dlTask?.status) {
                                        null -> {
                                            requestNotifPermission()
                                            controller.enqueueDownload(detail)
                                            Toast.makeText(context, "开始离线下载全本 (${detail.pages} 页)", Toast.LENGTH_SHORT).show()
                                        }
                                        DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> {
                                            controller.pauseDownload(detail.gid)
                                            Toast.makeText(context, "已暂停下载 (${dlTask.downloadedPages}/${dlTask.totalPages})", Toast.LENGTH_SHORT).show()
                                        }
                                        DownloadStatus.PAUSED -> {
                                            requestNotifPermission()
                                            controller.resumeDownload(detail.gid)
                                            Toast.makeText(context, "继续离线下载...", Toast.LENGTH_SHORT).show()
                                        }
                                        DownloadStatus.FAILED -> {
                                            requestNotifPermission()
                                            controller.resumeDownload(detail.gid)
                                            Toast.makeText(context, "正在补下失败页...", Toast.LENGTH_SHORT).show()
                                        }
                                        DownloadStatus.COMPLETED -> {
                                            Toast.makeText(context, "已完整离线下载（0ms 离线直读）", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                when (dlTask?.status) {
                                    DownloadStatus.COMPLETED -> Icon(
                                        Icons.Rounded.DownloadDone,
                                        contentDescription = "已离线",
                                        tint = OledColors.Success,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> {
                                        CircularProgressIndicator(
                                            progress = { dlTask.progress.coerceAtLeast(0.06f) },
                                            strokeWidth = 2.dp,
                                            color = accent,
                                            modifier = Modifier.size(30.dp),
                                        )
                                        Icon(
                                            Icons.Rounded.Pause,
                                            contentDescription = "暂停下载",
                                            tint = accent,
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                    DownloadStatus.PAUSED -> Icon(
                                        Icons.Rounded.PlayArrow,
                                        contentDescription = "继续下载",
                                        tint = OledColors.Warning,
                                        modifier = Modifier.size(21.dp),
                                    )
                                    DownloadStatus.FAILED -> Icon(
                                        Icons.Rounded.Refresh,
                                        contentDescription = "补下失败页",
                                        tint = OledColors.Danger,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    null -> Icon(
                                        Icons.Rounded.Download,
                                        contentDescription = "离线下载全本",
                                        tint = OledColors.TextPrimary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }

                        // Official Torrents Button
                        Surface(
                            shape = CircleShape,
                            color = OledColors.Surface,
                            border = BorderStroke(1.dp, specularRimBrush()),
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable {
                                    controller.loadGalleryTorrents()
                                    showTorrentsSheet = true
                                },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.Link,
                                    contentDescription = "官方种子",
                                    tint = if (detail.torrentCount > 0) accent else OledColors.TextSecondary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Always-available Floating Top Bar (works during loading, error, AND loaded states!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.85f), Color.Transparent))
                )
                .statusBarsPadding()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = {
                keyboard?.hide()
                onBack()
            }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = OledColors.TextPrimary)
            }
            Text(
                text = when {
                    scrolledPastHeader && matchedDetail != null -> matchedDetail.titleJpn.ifBlank { matchedDetail.title }
                    state.isOfflineSnapshot && matchedDetail != null -> "#$gid · 离线"
                    else -> "#$gid"
                },
                color = if (scrolledPastHeader) OledColors.TextPrimary else OledColors.TextSecondary,
                fontSize = if (scrolledPastHeader) 13.sp else 12.sp,
                fontWeight = if (scrolledPastHeader) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = {
                    val link = "${labState.config.site.baseUrl}/g/$gid/$token/"
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("gallery_url", link))
                    Toast.makeText(context, "已复制画廊链接", Toast.LENGTH_SHORT).show()
                },
            ) {
                Icon(Icons.Rounded.Share, contentDescription = "复制画廊链接", tint = OledColors.TextPrimary, modifier = Modifier.size(19.dp))
            }
            IconButton(
                onClick = {
                    controller.openGalleryDetail(gid, token, initialCoverUrl, forceRefresh = true)
                },
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = "刷新详情", tint = OledColors.TextPrimary, modifier = Modifier.size(20.dp))
            }
        }
    }

    // 10-Folder + Note Favorite Picker Dialog (scrollable + preserves user typing when server note arrives!)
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
            containerColor = OledColors.Surface,
            title = { Text("选择云端收藏夹", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        favState.folders.forEach { folder ->
                            val active = selectedSlot == folder.slot
                            val dotColor = Color(folder.colorHex)
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (active) dotColor.copy(alpha = 0.24f) else OledColors.SurfaceElevated,
                                border = BorderStroke(1.dp, if (active) dotColor else OledColors.Hairline),
                                modifier = Modifier.clickable { selectedSlot = folder.slot },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(Modifier.size(7.dp).clip(CircleShape).background(dotColor))
                                    Spacer(Modifier.width(5.dp))
                                    Text(folder.name, color = OledColors.TextPrimary, fontSize = 11.sp)
                                }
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
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = accent,
                            unfocusedBorderColor = OledColors.Hairline,
                            focusedTextColor = OledColors.TextPrimary,
                            unfocusedTextColor = OledColors.TextPrimary,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    showFavoritePicker = false
                    controller.updateGalleryFavorite(selectedSlot, noteText)
                }) { Text("保存收藏") }
            },
            dismissButton = {
                Row {
                    if (d.favoriteSlot != null) {
                        TextButton(onClick = {
                            showFavoritePicker = false
                            controller.updateGalleryFavorite(null, "")
                        }) { Text("移除收藏", color = OledColors.Danger) }
                    }
                    TextButton(onClick = { showFavoritePicker = false }) { Text("取消") }
                }
            },
        )
    }

    // Official Star Rating Dialog (snapped cleanly to nearest 0.5 star, 360dp-safe!)
    if (showRatingDialog && matchedDetail != null) {
        val snappedInit = ((matchedDetail.rating * 2f).roundToInt() / 2f).coerceIn(0.5f, 5.0f)
        var draftStars by remember(matchedDetail.gid) { mutableFloatStateOf(snappedInit) }
        AlertDialog(
            onDismissRequest = { showRatingDialog = false },
            containerColor = OledColors.Surface,
            title = { Text("给画廊打星评分", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("%.1f ★".format(draftStars), color = OledColors.Warning, fontWeight = FontWeight.Bold, fontSize = 22.sp)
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
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (draftStars == half) OledColors.Warning.copy(alpha = 0.22f) else OledColors.SurfaceElevated,
                                modifier = Modifier.clickable { draftStars = half },
                            ) {
                                Text("%.1f".format(half), color = OledColors.TextPrimary, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    showRatingDialog = false
                    controller.rateCurrentGallery(draftStars)
                }) { Text("提交评分") }
            },
            dismissButton = {
                TextButton(onClick = { showRatingDialog = false }) { Text("取消") }
            },
        )
    }

    // Scrollable Official Torrents Sheet with Retry
    if (showTorrentsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showTorrentsSheet = false },
            containerColor = OledColors.Surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("官方种子列表 (Torrents)", color = OledColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                when {
                    state.isLoadingTorrents -> {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        }
                    }
                    state.torrentsError.isNotBlank() -> {
                        Text(state.torrentsError, color = OledColors.Danger, fontSize = 12.sp)
                        OutlinedButton(onClick = { controller.loadGalleryTorrents() }) {
                            Text("重试加载种子", fontSize = 12.sp)
                        }
                    }
                    state.torrents.isEmpty() -> {
                        Text("该画廊暂无官方关联种子", color = OledColors.TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(vertical = 16.dp))
                    }
                    else -> {
                        state.torrents.forEach { t ->
                            ObsidianGlassCard(contentPadding = 12.dp) {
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
                                            Toast.makeText(context, "已复制磁力/种子链接", Toast.LENGTH_SHORT).show()
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                    ) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("复制磁力", fontSize = 11.sp)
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
                                    ) {
                                        Text("打开 .torrent", fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
            }
        }
    }

    // Long-press Tag Wiki Inspector Dialog (scrollable, cleaned Markdown, toggle block/unblock)
    tagWikiTarget?.let { target ->
        val nsZh = controller.engine.tagTranslator.translateNamespace(target.namespace)
        val alreadyBlocked = target.queryToken in uiPrefs.blockedTags
        val cleanedIntro = remember(target.intro) { cleanTagWikiIntro(target.intro) }
        AlertDialog(
            onDismissRequest = { tagWikiTarget = null },
            containerColor = OledColors.Surface,
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(5.dp),
                            color = accent.copy(alpha = 0.18f),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
                        ) {
                            Text(
                                text = nsZh,
                                color = accent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                        Text(
                            text = target.zhName,
                            color = OledColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                        )
                    }
                    Text(
                        text = "${target.namespace}:${target.rawTag}",
                        color = OledColors.TextSecondary,
                        fontSize = 11.sp,
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = cleanedIntro.ifBlank {
                            "暂无该标签的详细中文释义。你可以在「我的 -> EhTagTranslation 中文词库」中一键同步 60,000+ 官方完整标签百科。"
                        },
                        color = if (cleanedIntro.isNotBlank()) OledColors.TextPrimary else OledColors.TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                    Text(
                        text = "检索语法：${target.queryToken}",
                        color = OledColors.TextSecondary,
                        fontSize = 11.sp,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val q = target.queryToken
                        tagWikiTarget = null
                        onSearchTag(q)
                    },
                ) { Text("搜索此标签") }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            if (alreadyBlocked) {
                                controller.removeBlockedTag(target.queryToken)
                                Toast.makeText(context, "已取消屏蔽：${target.zhName}", Toast.LENGTH_SHORT).show()
                            } else {
                                controller.addBlockedTag(target.queryToken)
                                Toast.makeText(context, "已加入全局屏蔽：${target.zhName}", Toast.LENGTH_SHORT).show()
                            }
                            tagWikiTarget = null
                        },
                    ) {
                        Text(
                            text = if (alreadyBlocked) "取消屏蔽" else "全局屏蔽",
                            color = if (alreadyBlocked) OledColors.Success else OledColors.Danger,
                        )
                    }
                    TextButton(onClick = { tagWikiTarget = null }) { Text("关闭") }
                }
            },
        )
    }
}

private fun cleanTagWikiIntro(raw: String): String {
    if (raw.isBlank()) return ""
    return raw
        .replace(Regex("!\\[[^\\]]*]\\([^)]*\\)"), "") // remove markdown images
        .replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1") // [text](url) -> text
        .replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
        .replace(Regex("`([^`]+)`"), "$1")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()
}
