package com.igonso.app.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Leaderboard
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.igonso.eh.model.CommunityToplistEntry
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.igonso.app.ui.components.HitonseeAlphaFadingHorizontalRow
import com.igonso.app.ui.components.HitonseeBorderlessFilterTab
import com.igonso.app.ui.components.HitonseeDivider
import com.igonso.app.ui.components.HitonseeTopBar
import com.igonso.app.ui.theme.OledColors
import com.igonso.app.ui.viewmodel.IgonsoController
import com.igonso.eh.model.CommunityToplistCategory
import com.igonso.eh.model.CommunityToplistOverview
import com.igonso.eh.model.ToplistPeriod
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Official E-Hentai Community Leaderboards Sub-Screen (opened from `我的 -> 社区排行榜`):
 * Houses all 6 official non-gallery leaderboards from `toplist.php`
 * (上传 / 标签 / H@H / 追踪 / 整理 / 审核) × 4 time windows (昨日 / 近一月 / 近一年 / 总榜).
 * Tapping an Uploader pushes a stackable GalleryList of their uploads!
 */
@Composable
fun CommunityToplistScreen(
    controller: IgonsoController,
    onBack: () -> Unit,
    onOpenUploader: (uploaderQuery: String, uploaderName: String) -> Unit,
) {
    var selectedCategory by rememberSaveable { mutableStateOf(CommunityToplistCategory.UPLOADER) }
    var selectedPeriod by rememberSaveable { mutableStateOf(ToplistPeriod.YESTERDAY) }
    var overview by remember { mutableStateOf<CommunityToplistOverview?>(null) }
    val directBoardCache = remember { mutableStateMapOf<Pair<CommunityToplistCategory, ToplistPeriod>, List<CommunityToplistEntry>>() }
    var isLoading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    val scope = rememberCoroutineScope()
    val categoryRowState = rememberLazyListState()

    fun loadCurrent(forceRefresh: Boolean = false) {
        val cat = selectedCategory
        val period = selectedPeriod
        scope.launch {
            isLoading = true
            error = ""
            runCatching {
                // 1. Try full overview page first (caches all 6x4 boards in 1 request)
                val ov = if (forceRefresh || overview == null) {
                    controller.engine.apiClient.fetchCommunityToplists().also { overview = it }
                } else {
                    overview!!
                }
                val fromOverview = ov.entriesFor(cat, period)
                if (fromOverview.isNotEmpty()) {
                    fromOverview
                } else {
                    // 2. Fallback: fetch dedicated `toplist.php?tl=XX` board directly (full Top 50-200!)
                    val key = cat to period
                    if (!forceRefresh && directBoardCache[key]?.isNotEmpty() == true) {
                        directBoardCache[key]!!
                    } else {
                        controller.engine.apiClient.fetchCommunityToplistBoard(cat, period).also { list ->
                            if (list.isNotEmpty()) directBoardCache[key] = list
                        }
                    }
                }
            }.onSuccess {
                isLoading = false
            }.onFailure { err ->
                if (err is CancellationException) throw err
                error = err.message ?: err::class.java.simpleName
                isLoading = false
            }
        }
    }

    LaunchedEffect(selectedCategory, selectedPeriod) {
        val hasCached = overview?.entriesFor(selectedCategory, selectedPeriod)?.isNotEmpty() == true ||
            directBoardCache[selectedCategory to selectedPeriod]?.isNotEmpty() == true
        if (!hasCached) loadCurrent(forceRefresh = false)
    }

    val entries = remember(overview, directBoardCache.size, selectedCategory, selectedPeriod) {
        directBoardCache[selectedCategory to selectedPeriod]?.takeIf { it.isNotEmpty() }
            ?: overview?.entriesFor(selectedCategory, selectedPeriod).orEmpty()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        HitonseeTopBar(
            title = "社区排行榜",
            subtitle = "E-Hentai 官方非画廊榜单",
            onBack = onBack,
            actions = {
                IconButton(onClick = { loadCurrent(forceRefresh = true) }, enabled = !isLoading) {
                    Icon(
                        Icons.Rounded.Refresh,
                        contentDescription = "刷新",
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.82f),
                        modifier = Modifier.size(20.dp),
                    )
                }
            },
        )

        // 6 Official Non-Gallery Categories (horizontal borderless tabs)
        HitonseeAlphaFadingHorizontalRow(
            listState = categoryRowState,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(CommunityToplistCategory.entries, key = { it.name }) { cat ->
                HitonseeBorderlessFilterTab(
                    label = "${cat.label}榜",
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = cat },
                )
            }
        }

        // 4 Official Time Periods
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            ToplistPeriod.entries.forEach { period ->
                HitonseeBorderlessFilterTab(
                    label = period.label,
                    selected = selectedPeriod == period,
                    onClick = { selectedPeriod = period },
                )
            }
        }

        HitonseeDivider(modifier = Modifier.padding(top = 4.dp))

        when {
            isLoading && entries.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 2.2.dp)
                        Text("正在加载官方社区榜单...", color = OledColors.TextSecondary, fontSize = 12.5.sp)
                    }
                }
            }
            error.isNotBlank() && entries.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CleanEmptyBlock(
                        icon = Icons.Rounded.WarningAmber,
                        title = "社区排行榜加载失败",
                        subtitle = error,
                        iconTint = OledColors.Danger,
                    ) {
                        Button(onClick = { loadCurrent(forceRefresh = true) }, shape = RoundedCornerShape(10.dp)) {
                            Text("重试")
                        }
                    }
                }
            }
            entries.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CleanEmptyBlock(
                        icon = Icons.Rounded.Leaderboard,
                        title = "该时段暂无榜单数据",
                        subtitle = "请切换其他榜单或时间范围，或点击右上角刷新",
                    )
                }
            }
            else -> {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (selectedCategory == CommunityToplistCategory.UPLOADER) {
                        item {
                            Text(
                                text = "点击任意上传者可直接查看 TA 发布的全部画廊",
                                color = OledColors.TextMuted,
                                fontSize = 11.5.sp,
                                modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
                            )
                        }
                    }
                    items(entries, key = { "${selectedCategory.name}_${selectedPeriod.name}_${it.rank}_${it.name}" }) { entry ->
                        val rankColor = when (entry.rank) {
                            1 -> OledColors.Warning
                            2 -> MaterialTheme.colorScheme.primary
                            3 -> MaterialTheme.colorScheme.secondary
                            else -> OledColors.TextSecondary
                        }
                        val clickableUploader = entry.uploaderQuery
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .let { base ->
                                    if (clickableUploader != null) {
                                        base.clickable { onOpenUploader(clickableUploader, entry.name) }
                                    } else base
                                },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "#${entry.rank}",
                                    color = rankColor,
                                    fontSize = 13.5.sp,
                                    fontWeight = if (entry.rank <= 3) FontWeight.Bold else FontWeight.Medium,
                                    modifier = Modifier.width(42.dp),
                                )
                                Text(
                                    text = entry.name,
                                    color = OledColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = if (entry.rank <= 3) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (entry.detail.isNotBlank()) {
                                    Text(
                                        text = entry.detail,
                                        color = OledColors.TextSecondary,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(end = 4.dp),
                                    )
                                }
                                if (clickableUploader != null) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = "查看上传者画廊",
                                        tint = OledColors.TextMuted,
                                        modifier = Modifier.size(18.dp),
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
