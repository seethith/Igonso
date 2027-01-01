package com.igonso.app.ui.components

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.igonso.app.data.QuickSearchBookmark
import com.igonso.app.ui.interaction.motionEnabled
import com.igonso.app.ui.viewmodel.BrowseUiState
import com.igonso.eh.model.EhCategory
import com.igonso.eh.model.SearchTab
import com.igonso.eh.model.ToplistPeriod
import com.igonso.eh.tags.EhTagTranslator
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Monochrome optical industrial dial palette (obsidian + brushed titanium + optical pure white). */
internal object OpticalMonoDialPalette {
    val scrimInner = Color(0xD8050506)
    val scrimOuter = Color(0x66000000)
    val chassisInner = Color(0xFF09090A)
    val chassisOuter = Color(0xFF151517)
    val grooveBlack = Color(0xFF050506)
    val bezelFill = Color(0xFF0C0C0E)
    val bezelRimHighlight = Color(0x2EFFFFFF)
    val innerWedgeIdle = Color(0xFF121214)
    val innerWedgeSelected = Color(0xFF242428)
    val innerWedgeHover = Color(0xFF323238)
    val outerWedgeIdle = Color(0xFF161619)
    val outerWedgeSelected = Color(0xFF2A2A2F)
    val outerWedgeHover = Color(0xFFEBE9E4)
    val wedgeTopBevel = Color(0x42FFFFFF)
    val hubFill = Color(0xFF09090A)
    val hubRim = Color(0x36FFFFFF)
    val accent = Color(0xFFF2F0EB)
    val tickMinor = Color(0x22FFFFFF)
    val tickMajor = Color(0x62FFFFFF)
    val textIdleInner = Color(0xFF8A8A90)
    val textIdleOuter = Color(0xFFB5B5BC)
    val textSelected = Color(0xFFFFFFFF)
    val textHover = Color(0xFF0B0B0D)
}

/** Ultra-clean 2-mode inner ring: `发现` (feeds/rankings/watched) and `书签` (saved multi-tag views). */
enum class HomeDialMode(val label: String) {
    DISCOVER("发现"),
    BOOKMARKS("书签"),
}

sealed interface HomeDialAction {
    data class SelectChannel(val tab: SearchTab, val toplistPeriod: ToplistPeriod? = null) : HomeDialAction
    data class ApplyBookmark(val bookmark: QuickSearchBookmark) : HomeDialAction
    data object OpenBookmarkManager : HomeDialAction
}

internal data class DialSectorSlot<T>(
    val id: String,
    val shortLabel: String,
    val secondaryLabel: String? = null,
    val fullTitle: String,
    val hudPrimary: String? = null,
    val hudSecondary: String? = null,
    val startDeg: Float,
    val endDeg: Float,
    val isActive: Boolean,
    val payload: T,
) {
    val midDeg: Float get() = (startDeg + endDeg) * 0.5f
}

/** Resolves the ultra-minimal left channel title for Home's Hitonsee-style top bar. */
internal fun resolveMinimalHomeTopTitle(browseState: BrowseUiState): String = when {
    browseState.isImageLookupResult -> "以图搜本"
    browseState.tab == SearchTab.WATCHED -> "关注"
    browseState.tab == SearchTab.TOPLIST -> "榜单 · ${browseState.toplistPeriod.label}"
    browseState.selectedCategories.size == 1 -> browseState.selectedCategories.first().zhLabel
    browseState.selectedCategories.size > 1 -> "${browseState.selectedCategories.size} 个分类"
    browseState.tab == SearchTab.FRONT -> "最新"
    else -> "热门"
}

/** Builds a concise, low-saturation hint shown inside Home's transparent middle search zone (zero extra row!). */
internal fun resolveMinimalHomeFilterHint(
    browseState: BrowseUiState,
    effectiveOnlyChinese: Boolean,
    effectiveHideAi: Boolean,
): String {
    if (browseState.tab == SearchTab.TOPLIST) return ""
    return buildList {
        if (browseState.keyword.isNotBlank()) add(browseState.keyword.trim())
        if (effectiveOnlyChinese) add("仅中文")
        if (effectiveHideAi) add("去AI")
        if (browseState.minRating >= 2) add("≥${browseState.minRating}★")
        if (browseState.minPages > 0 || browseState.maxPages > 0) {
            val lo = if (browseState.minPages > 0) "${browseState.minPages}" else "0"
            val hi = if (browseState.maxPages > 0) "${browseState.maxPages}" else "∞"
            add("${lo}-${hi}P")
        }
        if (browseState.showExpunged) add("含已删")
        if (!browseState.jump.isNullOrBlank()) add("跳转:${browseState.jump}")
        if (browseState.range != null) add("${browseState.range}%")
        if (!browseState.activeResumeCursor.isNullOrBlank()) add("续刷")
    }.joinToString(" · ")
}

internal fun resolveInitialDialMode(browseState: BrowseUiState): HomeDialMode = HomeDialMode.DISCOVER

internal fun buildInnerModeSectors(selectedMode: HomeDialMode): List<DialSectorSlot<HomeDialMode>> {
    val modes = HomeDialMode.entries
    val spanHalf = 74f
    val gapDeg = 2.4f
    val totalSweep = spanHalf * 2f
    val sliceSweep = (totalSweep - gapDeg * (modes.size - 1)) / modes.size
    return modes.mapIndexed { idx, mode ->
        val start = -spanHalf + idx * (sliceSweep + gapDeg)
        DialSectorSlot(
            id = "mode_${mode.name}",
            shortLabel = mode.label,
            fullTitle = mode.label,
            startDeg = start,
            endDeg = start + sliceSweep,
            isActive = mode == selectedMode,
            payload = mode,
        )
    }
}

private val BOOKMARK_PART_SPLIT_REGEX = Regex("""\s*[+·/、,|｜]\s*""")
private val GENERIC_BOOKMARK_PREFIXES = setOf("热门", "最新", "关注", "首页视角", "发现")

internal data class BookmarkDialPresentation(
    val line1: String,
    val line2: String?,
    val hudPrimary: String,
    val hudSecondary: String?,
)

private fun extractBookmarkKeywordLabels(
    bm: QuickSearchBookmark,
    translator: EhTagTranslator?,
): List<String> {
    val kw = bm.keyword.trim()
    if (kw.isEmpty()) return emptyList()
    return buildList {
        com.igonso.app.ui.screens.parseSearchQueryTokens(kw).forEach { tok ->
            val raw = tok.trim()
            if (raw.isEmpty()) return@forEach
            val label = if (translator != null) {
                val (zh, neg) = com.igonso.app.ui.screens.formatSearchTokenLabel(raw, translator)
                if (neg) "-$zh" else zh
            } else {
                raw.substringAfter(':').trim('"').removeSuffix("$")
            }
            if (label.isNotBlank()) add(label)
        }
    }.distinct()
}

private fun extractBookmarkFilterLabels(bm: QuickSearchBookmark): List<String> = buildList {
    bm.categoryNames.forEach { catName ->
        runCatching { EhCategory.valueOf(catName).zhLabel }.getOrNull()?.let { add(it) }
    }
    if (bm.onlyChinese) add("仅中文")
    if (bm.hideAi) add("去AI")
    if (bm.minRating >= 2) add("≥${bm.minRating}★")
    if (bm.minPages > 0 || bm.maxPages > 0) {
        val lo = if (bm.minPages > 0) "${bm.minPages}" else "0"
        val hi = if (bm.maxPages > 0) "${bm.maxPages}" else "∞"
        add("${lo}-${hi}P")
    }
    if (bm.showExpunged) add("含已删")
    if (!bm.jump.isNullOrBlank()) add("跳转:${bm.jump}")
    if (bm.range != null) add("${bm.range}%")
    if (!bm.nextCursor.isNullOrBlank()) add("续刷")
}.distinct()

/**
 * Formats a saved [QuickSearchBookmark] into:
 * 1. Crisp 1-or-2-line outer wedge labels that skip redundant generic prefixes (like "热门")
 *    whenever distinguishing categories/tags follow, preventing duplicate-looking wedges.
 * 2. Frameless right-side HUD readout (`hudPrimary` + `hudSecondary`) for full multi-tag clarity.
 */
internal fun formatBookmarkDialPresentation(
    bm: QuickSearchBookmark,
    translator: EhTagTranslator? = null,
): BookmarkDialPresentation {
    val cleanName = bm.name.trim()
    val rawNameParts = BOOKMARK_PART_SPLIT_REGEX.split(cleanName)
        .map { it.trim() }
        .filter { it.isNotEmpty() }

    val keywordLabels = extractBookmarkKeywordLabels(bm, translator)
    val filterLabels = extractBookmarkFilterLabels(bm)
    val derivedAll = (keywordLabels + filterLabels).distinct()

    // Skip generic feed prefixes ("热门", "最新", etc.) when actual distinguishing parts exist
    val distinctiveNameParts = rawNameParts
        .filterNot { it in GENERIC_BOOKMARK_PREFIXES }
        .ifEmpty { rawNameParts }

    val (line1, line2) = when {
        distinctiveNameParts.size >= 2 -> {
            val l1 = distinctiveNameParts[0].take(4)
            val extra = distinctiveNameParts.size - 2
            val l2 = if (extra > 0) "${distinctiveNameParts[1].take(3)}+$extra" else distinctiveNameParts[1].take(5)
            l1 to l2
        }
        distinctiveNameParts.size == 1 -> {
            val head = distinctiveNameParts[0]
            val extraCues = derivedAll.filterNot { cue ->
                head.contains(cue, ignoreCase = true) || cue.contains(head, ignoreCase = true)
            }
            val l2 = when {
                extraCues.size >= 2 -> "${extraCues[0].take(3)}+${extraCues.size - 1}"
                extraCues.size == 1 -> extraCues[0].take(5)
                head.length > 5 -> head.substring(4).take(4)
                else -> null
            }
            head.take(4) to l2
        }
        derivedAll.size >= 2 -> {
            val extra = derivedAll.size - 2
            val l2 = if (extra > 0) "${derivedAll[1].take(3)}+$extra" else derivedAll[1].take(5)
            derivedAll[0].take(4) to l2
        }
        derivedAll.size == 1 -> derivedAll[0].take(4) to null
        else -> "书签" to null
    }

    // Build clean frameless HUD lines
    val tabLabel = runCatching { SearchTab.valueOf(bm.tabName) }.getOrNull()?.let { tab ->
        when (tab) {
            SearchTab.TOPLIST -> {
                val period = runCatching { ToplistPeriod.valueOf(bm.toplistPeriodName) }.getOrDefault(ToplistPeriod.YESTERDAY)
                "榜单·${period.label}"
            }
            else -> tab.label
        }
    }

    val hudPrimary = when {
        cleanName.isNotEmpty() && !(keywordLabels.isNotEmpty() && cleanName.equals(bm.keyword.trim(), ignoreCase = true)) -> cleanName
        keywordLabels.isNotEmpty() -> keywordLabels.joinToString(" · ")
        filterLabels.isNotEmpty() -> filterLabels.joinToString(" · ")
        else -> line1
    }

    val extraHudParts = buildList {
        if (!tabLabel.isNullOrBlank() && !hudPrimary.contains(tabLabel)) add(tabLabel)
        derivedAll.forEach { cue ->
            val alreadyShown = when {
                hudPrimary.contains(cue, ignoreCase = true) -> true
                cue == "去AI" && (hudPrimary.contains("无AI", ignoreCase = true) || hudPrimary.contains("屏蔽AI", ignoreCase = true)) -> true
                cue == "仅中文" && hudPrimary.contains("中文") -> true
                cue.startsWith("≥") && cue.endsWith("★") -> {
                    val star = cue.removePrefix("≥").removeSuffix("★")
                    hudPrimary.contains("${star}星") || hudPrimary.contains("${star}★")
                }
                else -> false
            }
            if (!alreadyShown) add(cue)
        }
    }.distinct()

    val hudSecondary = extraHudParts.joinToString(" · ").ifBlank { null }
    return BookmarkDialPresentation(
        line1 = line1,
        line2 = line2,
        hudPrimary = hudPrimary,
        hudSecondary = hudSecondary,
    )
}

internal fun formatBookmarkDialLabels(
    bm: QuickSearchBookmark,
    translator: EhTagTranslator? = null,
): Pair<String, String?> {
    val p = formatBookmarkDialPresentation(bm, translator)
    return p.line1 to p.line2
}

internal fun buildOuterOptionSectors(
    mode: HomeDialMode,
    browseState: BrowseUiState,
    bookmarks: List<QuickSearchBookmark>,
    translator: EhTagTranslator? = null,
): List<DialSectorSlot<HomeDialAction>> {
    data class Draft(
        val id: String,
        val shortLabel: String,
        val secondaryLabel: String? = null,
        val fullTitle: String,
        val hudPrimary: String? = null,
        val hudSecondary: String? = null,
        val isActive: Boolean,
        val action: HomeDialAction,
    )

    val drafts: List<Draft> = when (mode) {
        HomeDialMode.DISCOVER -> listOf(
            Draft(
                id = "ch_popular",
                shortLabel = "热门",
                fullTitle = "热门画廊",
                isActive = browseState.tab == SearchTab.POPULAR,
                action = HomeDialAction.SelectChannel(SearchTab.POPULAR),
            ),
            Draft(
                id = "ch_latest",
                shortLabel = "最新",
                fullTitle = "最新上传",
                isActive = browseState.tab == SearchTab.FRONT,
                action = HomeDialAction.SelectChannel(SearchTab.FRONT),
            ),
            Draft(
                id = "ch_watched",
                shortLabel = "关注",
                fullTitle = "关注订阅",
                isActive = browseState.tab == SearchTab.WATCHED,
                action = HomeDialAction.SelectChannel(SearchTab.WATCHED),
            ),
            Draft(
                id = "ch_top_yesterday",
                shortLabel = "昨榜",
                fullTitle = "榜单 · 昨日",
                isActive = browseState.tab == SearchTab.TOPLIST && browseState.toplistPeriod == ToplistPeriod.YESTERDAY,
                action = HomeDialAction.SelectChannel(SearchTab.TOPLIST, ToplistPeriod.YESTERDAY),
            ),
            Draft(
                id = "ch_top_month",
                shortLabel = "月榜",
                fullTitle = "榜单 · 近月",
                isActive = browseState.tab == SearchTab.TOPLIST && browseState.toplistPeriod == ToplistPeriod.PAST_MONTH,
                action = HomeDialAction.SelectChannel(SearchTab.TOPLIST, ToplistPeriod.PAST_MONTH),
            ),
            Draft(
                id = "ch_top_year",
                shortLabel = "年榜",
                fullTitle = "榜单 · 近年",
                isActive = browseState.tab == SearchTab.TOPLIST && browseState.toplistPeriod == ToplistPeriod.PAST_YEAR,
                action = HomeDialAction.SelectChannel(SearchTab.TOPLIST, ToplistPeriod.PAST_YEAR),
            ),
            Draft(
                id = "ch_top_all",
                shortLabel = "总榜",
                fullTitle = "榜单 · 总榜",
                isActive = browseState.tab == SearchTab.TOPLIST && browseState.toplistPeriod == ToplistPeriod.ALL_TIME,
                action = HomeDialAction.SelectChannel(SearchTab.TOPLIST, ToplistPeriod.ALL_TIME),
            ),
        )

        HomeDialMode.BOOKMARKS -> buildList {
            bookmarks.take(6).forEach { bm ->
                val pres = formatBookmarkDialPresentation(bm, translator)
                add(
                    Draft(
                        id = "bm_${bm.id}",
                        shortLabel = pres.line1,
                        secondaryLabel = pres.line2,
                        fullTitle = pres.hudPrimary,
                        hudPrimary = pres.hudPrimary,
                        hudSecondary = pres.hudSecondary,
                        isActive = browseState.keyword.trim() == bm.keyword.trim() && bm.keyword.isNotBlank(),
                        action = HomeDialAction.ApplyBookmark(bm),
                    ),
                )
            }
            add(
                Draft(
                    id = "bm_manage",
                    shortLabel = "管理",
                    secondaryLabel = if (bookmarks.size > 6) "+${bookmarks.size - 6}" else null,
                    fullTitle = "书签栏管理",
                    isActive = false,
                    action = HomeDialAction.OpenBookmarkManager,
                ),
            )
        }
    }

    val spanHalf = 75f
    val gapDeg = 1.5f
    val totalSweep = spanHalf * 2f
    val sliceSweep = (totalSweep - gapDeg * (drafts.size - 1)) / drafts.size.coerceAtLeast(1)
    return drafts.mapIndexed { idx, draft ->
        val start = -spanHalf + idx * (sliceSweep + gapDeg)
        DialSectorSlot(
            id = draft.id,
            shortLabel = draft.shortLabel,
            secondaryLabel = draft.secondaryLabel,
            fullTitle = draft.fullTitle,
            hudPrimary = draft.hudPrimary,
            hudSecondary = draft.hudSecondary,
            startDeg = start,
            endDeg = start + sliceSweep,
            isActive = draft.isActive,
            payload = draft.action,
        )
    }
}

internal sealed interface DialHitResult {
    data object Hub : DialHitResult
    data class Inner(val sector: DialSectorSlot<HomeDialMode>) : DialHitResult
    data class Outer(val sector: DialSectorSlot<HomeDialAction>) : DialHitResult
    data object Outside : DialHitResult
}

internal fun hitTestAnnularDial(
    pointer: Offset,
    pivot: Offset,
    hubRadiusPx: Float,
    innerInnerR: Float,
    innerOuterR: Float,
    outerInnerR: Float,
    outerOuterR: Float,
    extraOuterSlopPx: Float,
    innerSectors: List<DialSectorSlot<HomeDialMode>>,
    outerSectors: List<DialSectorSlot<HomeDialAction>>,
): DialHitResult {
    val dx = pointer.x - pivot.x
    val dy = pointer.y - pivot.y
    val r = hypot(dx, dy)
    if (r <= hubRadiusPx) return DialHitResult.Hub
    if (r > outerOuterR + extraOuterSlopPx) return DialHitResult.Outside

    val angleDeg = (atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI).toFloat()
    if (abs(angleDeg) > 87f) return DialHitResult.Outside

    val ringBoundary = (innerOuterR + outerInnerR) * 0.5f
    return if (r < ringBoundary) {
        val hit = innerSectors.firstOrNull { angleDeg in (it.startDeg - 2f)..(it.endDeg + 2f) }
            ?: innerSectors.minByOrNull { abs(it.midDeg - angleDeg) }?.takeIf { abs(it.midDeg - angleDeg) <= 18f }
        if (hit != null) DialHitResult.Inner(hit) else DialHitResult.Outside
    } else {
        val hit = outerSectors.firstOrNull { angleDeg in (it.startDeg - 1.5f)..(it.endDeg + 1.5f) }
            ?: outerSectors.minByOrNull { abs(it.midDeg - angleDeg) }?.takeIf { abs(it.midDeg - angleDeg) <= 14f }
        if (hit != null) DialHitResult.Outer(hit) else DialHitResult.Outside
    }
}

private fun buildAnnularWedgePath(
    pivot: Offset,
    innerR: Float,
    outerR: Float,
    startDeg: Float,
    endDeg: Float,
): Path {
    val sweep = endDeg - startDeg
    val outerRect = Rect(pivot.x - outerR, pivot.y - outerR, pivot.x + outerR, pivot.y + outerR)
    val innerRect = Rect(pivot.x - innerR, pivot.y - innerR, pivot.x + innerR, pivot.y + innerR)
    return Path().apply {
        arcTo(rect = outerRect, startAngleDegrees = startDeg, sweepAngleDegrees = sweep, forceMoveTo = true)
        arcTo(rect = innerRect, startAngleDegrees = endDeg, sweepAngleDegrees = -sweep, forceMoveTo = false)
        close()
    }
}

@Stable
class HomeArcDialState {
    var isOpen by mutableStateOf(false)
        private set
    var selectedMode by mutableStateOf(HomeDialMode.DISCOVER)
        private set
    var originFractionY by mutableFloatStateOf(0.52f)
        private set
    var isLiveScrubbing by mutableStateOf(false)
        private set
    var livePointer by mutableStateOf<Offset?>(null)
        private set
    var hoveredInnerMode by mutableStateOf<HomeDialMode?>(null)
        private set
    var hoveredOuterId by mutableStateOf<String?>(null)
        private set
    var hoveredOuterAction by mutableStateOf<HomeDialAction?>(null)
        private set

    private var openedAtMillis by mutableLongStateOf(0L)
    private var lastPointer by mutableStateOf<Offset?>(null)
    private var postOpenTravelPx by mutableFloatStateOf(0f)

    fun openFromButton(initialMode: HomeDialMode, onHaptic: () -> Unit = {}) {
        selectedMode = initialMode
        originFractionY = 0.52f
        isLiveScrubbing = false
        livePointer = null
        hoveredInnerMode = null
        hoveredOuterId = null
        hoveredOuterAction = null
        postOpenTravelPx = 0f
        openedAtMillis = System.currentTimeMillis()
        isOpen = true
        onHaptic()
    }

    fun startRightSwipeScrub(
        initialMode: HomeDialMode,
        originYFraction: Float,
        pointerInOverlay: Offset,
        onHaptic: () -> Unit = {},
    ) {
        selectedMode = initialMode
        originFractionY = originYFraction.coerceIn(0.38f, 0.64f)
        isLiveScrubbing = true
        livePointer = pointerInOverlay
        lastPointer = pointerInOverlay
        hoveredInnerMode = null
        hoveredOuterId = null
        hoveredOuterAction = null
        postOpenTravelPx = 0f
        openedAtMillis = System.currentTimeMillis()
        isOpen = true
        onHaptic()
    }

    fun updateLiveScrub(pointerInOverlay: Offset) {
        if (!isOpen || !isLiveScrubbing) return
        lastPointer?.let { prev ->
            postOpenTravelPx += hypot(pointerInOverlay.x - prev.x, pointerInOverlay.y - prev.y)
        }
        lastPointer = pointerInOverlay
        livePointer = pointerInOverlay
    }

    fun selectMode(mode: HomeDialMode, onTick: () -> Unit = {}) {
        if (selectedMode != mode) {
            selectedMode = mode
            hoveredOuterId = null
            hoveredOuterAction = null
            onTick()
        }
    }

    internal fun updateHover(hit: DialHitResult, onTick: () -> Unit = {}) {
        when (hit) {
            is DialHitResult.Inner -> {
                if (hoveredInnerMode != hit.sector.payload) {
                    hoveredInnerMode = hit.sector.payload
                    onTick()
                }
                if (selectedMode != hit.sector.payload) {
                    selectedMode = hit.sector.payload
                }
                hoveredOuterId = null
                hoveredOuterAction = null
            }
            is DialHitResult.Outer -> {
                hoveredInnerMode = null
                if (hoveredOuterId != hit.sector.id) {
                    hoveredOuterId = hit.sector.id
                    hoveredOuterAction = hit.sector.payload
                    onTick()
                }
            }
            DialHitResult.Hub,
            DialHitResult.Outside,
            -> {
                hoveredInnerMode = null
                hoveredOuterId = null
                hoveredOuterAction = null
            }
        }
    }

    fun clearHover() {
        hoveredInnerMode = null
        hoveredOuterId = null
        hoveredOuterAction = null
    }

    /**
     * Completes a right-swipe scrub gesture:
     * - If the user dragged onto an outer sector after opening -> executes that action & closes!
     * - If the user did a quick flick-right -> stays docked open so they can tap comfortably!
     */
    fun finishLiveScrub(
        onAction: (HomeDialAction) -> Unit,
        onConfirmHaptic: () -> Unit = {},
    ) {
        if (!isOpen || !isLiveScrubbing) return
        val action = hoveredOuterAction
        val elapsedMs = System.currentTimeMillis() - openedAtMillis
        val intentionalScrub = action != null && (postOpenTravelPx > 32f || elapsedMs > 180L)
        isLiveScrubbing = false
        livePointer = null
        lastPointer = null
        if (intentionalScrub) {
            onConfirmHaptic()
            onAction(action)
            dismiss()
        } else {
            clearHover()
        }
    }

    fun dismiss() {
        isOpen = false
        isLiveScrubbing = false
        livePointer = null
        lastPointer = null
        hoveredInnerMode = null
        hoveredOuterId = null
        hoveredOuterAction = null
        postOpenTravelPx = 0f
    }
}

@Composable
fun rememberHomeArcDialState(): HomeArcDialState = remember { HomeArcDialState() }

/** Minimal dual-arc camera lens micro-icon for invoking the optical mechanical dial. */
@Composable
fun HomeDialTriggerIcon(
    tint: Color,
    accentColor: Color = OpticalMonoDialPalette.accent,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(19.dp)) {
        val pivot = Offset(x = size.width * 0.16f, y = size.height * 0.5f)
        val outerR = size.width * 0.72f
        val innerR = size.width * 0.43f
        drawArc(
            color = tint.copy(alpha = 0.80f),
            startAngle = -64f,
            sweepAngle = 128f,
            useCenter = false,
            topLeft = Offset(pivot.x - outerR, pivot.y - outerR),
            size = Size(outerR * 2f, outerR * 2f),
            style = Stroke(width = 1.45.dp.toPx(), cap = StrokeCap.Round),
        )
        drawArc(
            color = tint.copy(alpha = 0.42f),
            startAngle = -54f,
            sweepAngle = 108f,
            useCenter = false,
            topLeft = Offset(pivot.x - innerR, pivot.y - innerR),
            size = Size(innerR * 2f, innerR * 2f),
            style = Stroke(width = 1.15.dp.toPx(), cap = StrokeCap.Round),
        )
        drawCircle(
            color = accentColor,
            radius = 2.3.dp.toPx(),
            center = pivot,
        )
    }
}

/**
 * Monochrome Optical Dual-Ring Mechanical Dial Overlay (1:1 Hitonsee v1.4.0 craft, tailored for E-Hentai):
 * - Pure Compose Canvas anodized dark-metal chassis + 73-tooth knurled outer bezel + triangular index cursor;
 * - Inner 4 orthogonal modes (`频道 / 分类 / 书签 / 筛选`) × gear-linked outer ring options;
 * - Supports both tap-to-select (驻留点选) and one-stroke cross-ring blind scrub (一笔画盲操) with mechanical ticks.
 */
@Composable
fun HomeArcRadialWheelOverlay(
    state: HomeArcDialState,
    browseState: BrowseUiState,
    bookmarks: List<QuickSearchBookmark>,
    translator: EhTagTranslator? = null,
    onAction: (HomeDialAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val motion = motionEnabled()
    val openProgress = remember { Animatable(0f) }
    val outerMorphProgress = remember { Animatable(1f) }

    fun tickHaptic() {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    fun confirmHaptic() {
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    LaunchedEffect(state.isOpen, motion) {
        if (state.isOpen) {
            if (motion) {
                openProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.84f, stiffness = 460f),
                )
            } else {
                openProgress.snapTo(1f)
            }
        } else {
            if (motion) {
                openProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 155, easing = FastOutSlowInEasing),
                )
            } else {
                openProgress.snapTo(0f)
            }
        }
    }

    LaunchedEffect(state.selectedMode, motion) {
        if (state.isOpen && motion) {
            outerMorphProgress.snapTo(0.25f)
            outerMorphProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.86f, stiffness = 540f),
            )
        } else {
            outerMorphProgress.snapTo(1f)
        }
    }

    if (!state.isOpen && openProgress.value <= 0.005f) return

    BackHandler(enabled = state.isOpen) {
        state.dismiss()
    }

    val palette = OpticalMonoDialPalette
    val innerSectors = remember(state.selectedMode) {
        buildInnerModeSectors(state.selectedMode)
    }
    val outerSectors = remember(
        state.selectedMode,
        browseState.tab,
        browseState.toplistPeriod,
        browseState.keyword,
        bookmarks,
        translator,
    ) {
        buildOuterOptionSectors(
            mode = state.selectedMode,
            browseState = browseState,
            bookmarks = bookmarks,
            translator = translator,
        )
    }

    val density = LocalDensity.current

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val pivotX = with(density) { (-6).dp.toPx() }

        val outerOuterR = (widthPx - pivotX - with(density) { 46.dp.toPx() })
            .coerceIn(with(density) { 196.dp.toPx() }, with(density) { 236.dp.toPx() })
        val bezelOuterR = outerOuterR + with(density) { 13.dp.toPx() }
        val outerInnerR = outerOuterR * 0.625f
        val innerOuterR = outerInnerR - with(density) { 4.dp.toPx() }
        val innerInnerR = outerOuterR * 0.275f
        val hubRadiusPx = innerInnerR - with(density) { 3.5.dp.toPx() }
        val extraOuterSlopPx = with(density) { 30.dp.toPx() }

        val minPivotY = bezelOuterR + with(density) { 18.dp.toPx() }
        val maxPivotY = (heightPx - bezelOuterR - with(density) { 18.dp.toPx() }).coerceAtLeast(minPivotY)
        val pivotY = (heightPx * state.originFractionY).coerceIn(minPivotY, maxPivotY)
        val pivot = Offset(pivotX, pivotY)

        LaunchedEffect(
            state.isLiveScrubbing,
            state.livePointer,
            innerSectors,
            outerSectors,
            pivot,
            outerOuterR,
        ) {
            if (!state.isLiveScrubbing) return@LaunchedEffect
            val ptr = state.livePointer ?: return@LaunchedEffect
            val hit = hitTestAnnularDial(
                pointer = ptr,
                pivot = pivot,
                hubRadiusPx = hubRadiusPx,
                innerInnerR = innerInnerR,
                innerOuterR = innerOuterR,
                outerInnerR = outerInnerR,
                outerOuterR = outerOuterR,
                extraOuterSlopPx = extraOuterSlopPx,
                innerSectors = innerSectors,
                outerSectors = outerSectors,
            )
            state.updateHover(hit, onTick = ::tickHaptic)
        }

        val focusedOuter = remember(outerSectors, state.hoveredOuterId) {
            outerSectors.firstOrNull { it.id == state.hoveredOuterId }
                ?: outerSectors.firstOrNull { it.isActive }
        }
        val focusedInner = remember(innerSectors, state.selectedMode) {
            innerSectors.firstOrNull { it.payload == state.selectedMode }
        }

        val targetBezelAngle = focusedOuter?.midDeg ?: focusedInner?.midDeg ?: 0f
        val animatedBezelAngle by animateFloatAsState(
            targetValue = targetBezelAngle,
            animationSpec = if (motion) {
                spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium)
            } else {
                tween(0)
            },
            label = "igonso-bezel-index-angle",
        )

        val progress = openProgress.value
        val morph = outerMorphProgress.value
        val swipeDismissPx = with(density) { 46.dp.toPx() }

        val interactiveModifier = if (state.isOpen && !state.isLiveScrubbing) {
            Modifier.pointerInput(
                state,
                innerSectors,
                outerSectors,
                pivot,
                outerOuterR,
                onAction,
            ) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startPos = down.position
                    var moved = false
                    var scrubbing = false
                    var swipingLeftToClose = false
                    var lastHit: DialHitResult = hitTestAnnularDial(
                        pointer = startPos,
                        pivot = pivot,
                        hubRadiusPx = hubRadiusPx,
                        innerInnerR = innerInnerR,
                        innerOuterR = innerOuterR,
                        outerInnerR = outerInnerR,
                        outerOuterR = outerOuterR,
                        extraOuterSlopPx = extraOuterSlopPx,
                        innerSectors = innerSectors,
                        outerSectors = outerSectors,
                    )
                    if (lastHit is DialHitResult.Outer) {
                        state.updateHover(lastHit, onTick = ::tickHaptic)
                    }

                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break

                        if (!change.pressed) {
                            if (!swipingLeftToClose) {
                                when (val hit = lastHit) {
                                    is DialHitResult.Inner -> {
                                        state.selectMode(hit.sector.payload, onTick = ::tickHaptic)
                                        state.clearHover()
                                    }
                                    is DialHitResult.Outer -> {
                                        confirmHaptic()
                                        onAction(hit.sector.payload)
                                        state.dismiss()
                                    }
                                    DialHitResult.Hub,
                                    DialHitResult.Outside,
                                    -> {
                                        if (!scrubbing) {
                                            state.dismiss()
                                        } else {
                                            state.clearHover()
                                        }
                                    }
                                }
                            }
                            break
                        }

                        val dx = change.position.x - startPos.x
                        val dy = change.position.y - startPos.y
                        if (!moved && hypot(dx, dy) > viewConfiguration.touchSlop) {
                            moved = true
                            if (dx < -viewConfiguration.touchSlop && abs(dx) > abs(dy) * 1.3f && lastHit is DialHitResult.Outside) {
                                swipingLeftToClose = true
                            } else {
                                scrubbing = true
                            }
                        }

                        if (swipingLeftToClose) {
                            change.consume()
                            if (dx < -swipeDismissPx) {
                                state.dismiss()
                                break
                            }
                        } else if (scrubbing) {
                            change.consume()
                            lastHit = hitTestAnnularDial(
                                pointer = change.position,
                                pivot = pivot,
                                hubRadiusPx = hubRadiusPx,
                                innerInnerR = innerInnerR,
                                innerOuterR = innerOuterR,
                                outerInnerR = outerInnerR,
                                outerOuterR = outerOuterR,
                                extraOuterSlopPx = extraOuterSlopPx,
                                innerSectors = innerSectors,
                                outerSectors = outerSectors,
                            )
                            state.updateHover(lastHit, onTick = ::tickHaptic)
                        }
                    }
                }
            }
        } else {
            Modifier
        }

        val hubDisplayText = remember(focusedOuter, state.hoveredOuterId, state.selectedMode) {
            if (state.hoveredOuterId != null && focusedOuter != null) focusedOuter.shortLabel
            else state.selectedMode.label
        }

        val activeHudSector = remember(focusedOuter, state.hoveredOuterId) {
            if (state.hoveredOuterId != null && focusedOuter != null && focusedOuter.hudPrimary != null) {
                val primary = focusedOuter.hudPrimary
                val secondary = focusedOuter.hudSecondary
                val needsHud = !secondary.isNullOrBlank() || primary.length > 4 || !focusedOuter.secondaryLabel.isNullOrBlank()
                if (needsHud) focusedOuter else null
            } else {
                null
            }
        }
        var lastHudSector by remember { mutableStateOf<DialSectorSlot<HomeDialAction>?>(null) }
        if (activeHudSector != null) {
            lastHudSector = activeHudSector
        }
        val hudAlpha by animateFloatAsState(
            targetValue = if (activeHudSector != null && state.isOpen) 1f else 0f,
            animationSpec = if (motion) tween(durationMillis = 135, easing = FastOutSlowInEasing) else tween(0),
            label = "igonso-dial-hud-alpha",
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(interactiveModifier),
        ) {
            // 1. Anodized Dual-Ring Metal Chassis Canvas
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = progress.coerceIn(0f, 1f) },
            ) {
                drawRect(
                    brush = Brush.radialGradient(
                        0.0f to palette.scrimInner,
                        0.68f to Color(0x9E000000),
                        1.0f to palette.scrimOuter,
                        center = pivot,
                        radius = (widthPx * 1.05f).coerceAtLeast(1f),
                    ),
                )

                val scale = 0.78f + 0.22f * progress
                val sBezelR = bezelOuterR * scale
                val sOuterOuterR = outerOuterR * scale
                val sOuterInnerR = outerInnerR * scale
                val sInnerOuterR = innerOuterR * scale
                val sInnerInnerR = innerInnerR * scale
                val sHubR = hubRadiusPx * scale

                drawCircle(
                    brush = Brush.radialGradient(
                        0.82f to Color(0x96000000),
                        0.94f to Color(0x45000000),
                        1.0f to Color.Transparent,
                        center = pivot,
                        radius = sBezelR + 22.dp.toPx(),
                    ),
                    radius = sBezelR + 22.dp.toPx(),
                    center = pivot,
                )

                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to palette.chassisInner,
                        0.58f to palette.chassisOuter,
                        1.0f to palette.bezelFill,
                        center = pivot,
                        radius = sBezelR,
                    ),
                    radius = sBezelR,
                    center = pivot,
                )

                // 73-tooth knurled outer bezel (every 2.5°, major every 15°)
                val knurlInner = sOuterOuterR + 3.dp.toPx()
                val knurlOuter = sBezelR - 2.dp.toPx()
                var deg = -87.5f
                while (deg <= 87.5f) {
                    val isMajor = abs(deg % 15f) < 0.01f
                    val rad = deg * PI / 180.0
                    val c = cos(rad).toFloat()
                    val s = sin(rad).toFloat()
                    val startR = if (isMajor) knurlInner - 1.dp.toPx() else knurlInner + 2.dp.toPx()
                    drawLine(
                        color = if (isMajor) palette.tickMajor else palette.tickMinor,
                        start = Offset(pivot.x + startR * c, pivot.y + startR * s),
                        end = Offset(pivot.x + knurlOuter * c, pivot.y + knurlOuter * s),
                        strokeWidth = if (isMajor) 1.05.dp.toPx() else 0.65.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    deg += 2.5f
                }

                drawCircle(
                    color = palette.bezelRimHighlight,
                    radius = sBezelR,
                    center = pivot,
                    style = Stroke(width = 0.8.dp.toPx()),
                )

                val barrelSpin = (1f - progress) * -8f
                val outerAngleOffset = barrelSpin + (1f - morph) * -12f
                outerSectors.forEach { sector ->
                    val isHover = sector.id == state.hoveredOuterId
                    val isSelected = sector.isActive
                    val wedgePath = buildAnnularWedgePath(
                        pivot = pivot,
                        innerR = sOuterInnerR,
                        outerR = sOuterOuterR,
                        startDeg = sector.startDeg + outerAngleOffset,
                        endDeg = sector.endDeg + outerAngleOffset,
                    )
                    val baseFill = when {
                        isHover -> palette.outerWedgeHover
                        isSelected -> palette.outerWedgeSelected
                        else -> palette.outerWedgeIdle
                    }
                    drawPath(path = wedgePath, color = baseFill)

                    if (isHover || isSelected) {
                        val arcRect = Rect(
                            pivot.x - sOuterOuterR + 0.6.dp.toPx(),
                            pivot.y - sOuterOuterR + 0.6.dp.toPx(),
                            pivot.x + sOuterOuterR - 0.6.dp.toPx(),
                            pivot.y + sOuterOuterR - 0.6.dp.toPx(),
                        )
                        drawArc(
                            color = if (isHover) palette.accent.copy(alpha = 0.88f) else palette.wedgeTopBevel,
                            startAngle = sector.startDeg + outerAngleOffset + 0.5f,
                            sweepAngle = (sector.endDeg - sector.startDeg - 1f).coerceAtLeast(1f),
                            useCenter = false,
                            topLeft = arcRect.topLeft,
                            size = arcRect.size,
                            style = Stroke(width = if (isHover) 1.5.dp.toPx() else 0.9.dp.toPx()),
                        )
                        val midRad = (sector.midDeg + outerAngleOffset) * PI / 180.0
                        val mc = cos(midRad).toFloat()
                        val ms = sin(midRad).toFloat()
                        drawLine(
                            color = palette.accent,
                            start = Offset(
                                pivot.x + (sOuterOuterR - 7.dp.toPx()) * mc,
                                pivot.y + (sOuterOuterR - 7.dp.toPx()) * ms,
                            ),
                            end = Offset(
                                pivot.x + (sOuterOuterR - 1.5.dp.toPx()) * mc,
                                pivot.y + (sOuterOuterR - 1.5.dp.toPx()) * ms,
                            ),
                            strokeWidth = 2.2.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }

                // Concentric groove between inner & outer rings
                drawCircle(
                    color = palette.grooveBlack,
                    radius = (sInnerOuterR + sOuterInnerR) * 0.5f,
                    center = pivot,
                    style = Stroke(width = (sOuterInnerR - sInnerOuterR).coerceAtLeast(2.dp.toPx())),
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.08f),
                    radius = sOuterInnerR,
                    center = pivot,
                    style = Stroke(width = 0.6.dp.toPx()),
                )

                // Inner 4-mode sectors
                innerSectors.forEach { sector ->
                    val isHover = sector.payload == state.hoveredInnerMode
                    val isSelected = sector.isActive
                    val wedgePath = buildAnnularWedgePath(
                        pivot = pivot,
                        innerR = sInnerInnerR,
                        outerR = sInnerOuterR,
                        startDeg = sector.startDeg + barrelSpin,
                        endDeg = sector.endDeg + barrelSpin,
                    )
                    val baseFill = when {
                        isHover -> palette.innerWedgeHover
                        isSelected -> palette.innerWedgeSelected
                        else -> palette.innerWedgeIdle
                    }
                    drawPath(path = wedgePath, color = baseFill)

                    if (isSelected || isHover) {
                        val arcRect = Rect(
                            pivot.x - sInnerOuterR + 0.6.dp.toPx(),
                            pivot.y - sInnerOuterR + 0.6.dp.toPx(),
                            pivot.x + sInnerOuterR - 0.6.dp.toPx(),
                            pivot.y + sInnerOuterR - 0.6.dp.toPx(),
                        )
                        drawArc(
                            color = if (isSelected) palette.accent.copy(alpha = 0.72f) else palette.wedgeTopBevel,
                            startAngle = sector.startDeg + barrelSpin + 0.8f,
                            sweepAngle = (sector.endDeg - sector.startDeg - 1.6f).coerceAtLeast(1f),
                            useCenter = false,
                            topLeft = arcRect.topLeft,
                            size = arcRect.size,
                            style = Stroke(width = 1.3.dp.toPx()),
                        )
                        val midRad = (sector.midDeg + barrelSpin) * PI / 180.0
                        drawCircle(
                            color = palette.accent,
                            radius = 2.2.dp.toPx(),
                            center = Offset(
                                pivot.x + (sInnerOuterR - 5.5.dp.toPx()) * cos(midRad).toFloat(),
                                pivot.y + (sInnerOuterR - 5.5.dp.toPx()) * sin(midRad).toFloat(),
                            ),
                        )
                    }
                }

                // Precision triangular bezel pointer cursor
                val idxRad = (animatedBezelAngle + barrelSpin) * PI / 180.0
                val ic = cos(idxRad).toFloat()
                val isin = sin(idxRad).toFloat()
                val perpX = -isin
                val perpY = ic
                val tipR = sOuterOuterR + 1.5.dp.toPx()
                val baseR = sBezelR + 1.5.dp.toPx()
                val halfW = 4.2.dp.toPx()
                val indexTriangle = Path().apply {
                    moveTo(pivot.x + tipR * ic, pivot.y + tipR * isin)
                    lineTo(pivot.x + baseR * ic + perpX * halfW, pivot.y + baseR * isin + perpY * halfW)
                    lineTo(pivot.x + baseR * ic - perpX * halfW, pivot.y + baseR * isin - perpY * halfW)
                    close()
                }
                drawPath(path = indexTriangle, color = palette.accent)

                // Recessed ceramic center hub (tap to close)
                drawCircle(color = palette.grooveBlack, radius = sHubR + 3.5.dp.toPx(), center = pivot)
                drawCircle(color = palette.hubFill, radius = sHubR, center = pivot)
                drawCircle(
                    color = palette.hubRim,
                    radius = sHubR,
                    center = pivot,
                    style = Stroke(width = 0.85.dp.toPx()),
                )
            }

            // 2. Center Hub Readout: strictly concise 2-4 char anchor with exact safe chord width + circular physical clip
            val scale = 0.78f + 0.22f * progress
            val scaledHubR = hubRadiusPx * scale
            val clippedHubR = (scaledHubR - with(density) { 1.5.dp.toPx() }).coerceAtLeast(1f)
            val hubLeftOnScreenPx = with(density) { 4.dp.toPx() }
            val hubRightOnScreenPx = (pivot.x + scaledHubR - with(density) { 7.dp.toPx() })
                .coerceAtLeast(hubLeftOnScreenPx + with(density) { 24.dp.toPx() })
            val safeHubWidthDp = with(density) { (hubRightOnScreenPx - hubLeftOnScreenPx).toDp() }
            val hubLocalLeftPx = hubLeftOnScreenPx - (pivot.x - clippedHubR)
            val hubDiameterDp = with(density) { (clippedHubR * 2f).toDp() }

            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = (pivot.x - clippedHubR).roundToInt(),
                            y = (pivotY - clippedHubR).roundToInt(),
                        )
                    }
                    .size(hubDiameterDp)
                    .clip(CircleShape)
                    .graphicsLayer { alpha = progress.coerceIn(0f, 1f) },
            ) {
                Box(
                    modifier = Modifier
                        .offset { IntOffset(x = hubLocalLeftPx.roundToInt(), y = 0) }
                        .width(safeHubWidthDp)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = hubDisplayText,
                        fontSize = when {
                            hubDisplayText.length <= 2 -> 13.sp
                            hubDisplayText.length == 3 -> 11.sp
                            else -> 9.5.sp
                        },
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textSelected,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // 3. Inner Ring Labels (Discover / Bookmarks)
            val barrelSpin = (1f - progress) * -8f
            val innerMidR = ((innerInnerR + innerOuterR) * 0.5f - with(density) { 2.dp.toPx() }) * scale
            innerSectors.forEach { sector ->
                val isHover = sector.payload == state.hoveredInnerMode
                val isSelected = sector.isActive
                val rad = (sector.midDeg + barrelSpin) * PI / 180.0
                val cx = pivot.x + innerMidR * cos(rad).toFloat()
                val cy = pivot.y + innerMidR * sin(rad).toFloat()
                var size by remember { mutableStateOf(IntSize.Zero) }

                Text(
                    text = sector.shortLabel,
                    fontSize = 14.sp,
                    fontWeight = if (isSelected || isHover) FontWeight.Bold else FontWeight.Medium,
                    letterSpacing = 0.5.sp,
                    color = if (isSelected || isHover) palette.textSelected else palette.textIdleInner,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                x = (cx - size.width / 2f).roundToInt(),
                                y = (cy - size.height / 2f).roundToInt(),
                            )
                        }
                        .onSizeChanged { size = it }
                        .graphicsLayer { alpha = progress.coerceIn(0f, 1f) },
                )
            }

            // 4. Outer Ring Labels (geometry-aware width constraint so text never touches slanted dividers)
            val outerMidR = ((outerInnerR + outerOuterR) * 0.5f - with(density) { 2.dp.toPx() }) * scale
            val outerBandWidthDp = with(density) { (outerOuterR - outerInnerR).toDp() }
            val outerAngleOffset = barrelSpin + (1f - morph) * -12f
            outerSectors.forEach { sector ->
                val isHover = sector.id == state.hoveredOuterId
                val isSelected = sector.isActive
                val hasSub = !sector.secondaryLabel.isNullOrBlank()
                val isSteepAngle = abs(sector.midDeg) > 48f
                val sectorMaxWidth = if (isSteepAngle) {
                    (outerBandWidthDp * 0.62f).coerceIn(42.dp, 54.dp)
                } else {
                    (outerBandWidthDp * 0.72f).coerceIn(50.dp, 62.dp)
                }
                val rad = (sector.midDeg + outerAngleOffset) * PI / 180.0
                val cx = pivot.x + outerMidR * cos(rad).toFloat()
                val cy = pivot.y + outerMidR * sin(rad).toFloat()
                var size by remember { mutableStateOf(IntSize.Zero) }
                val primaryColor = when {
                    isHover -> palette.textHover
                    isSelected -> palette.textSelected
                    else -> palette.textIdleOuter
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                x = (cx - size.width / 2f).roundToInt(),
                                y = (cy - size.height / 2f).roundToInt(),
                            )
                        }
                        .onSizeChanged { size = it }
                        .widthIn(max = sectorMaxWidth)
                        .graphicsLayer { alpha = (progress * morph).coerceIn(0f, 1f) },
                ) {
                    Text(
                        text = sector.shortLabel,
                        fontSize = if (hasSub) 11.sp else 12.5.sp,
                        lineHeight = if (hasSub) 12.5.sp else 14.sp,
                        fontWeight = if (isSelected || isHover) FontWeight.Bold else FontWeight.Medium,
                        letterSpacing = 0.1.sp,
                        color = primaryColor,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (hasSub) {
                        Text(
                            text = sector.secondaryLabel.orEmpty(),
                            fontSize = 9.5.sp,
                            lineHeight = 11.sp,
                            fontWeight = FontWeight.Normal,
                            color = primaryColor.copy(alpha = if (isHover) 0.78f else 0.68f),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // 5. Scheme B: Frameless pure-text optical HUD readout in the upper-right darkened scrim
            //    ONLY appears when hovering a complex / multi-tag bookmark (never a box, never for simple feeds!)
            val hudTarget = activeHudSector ?: lastHudSector
            if (hudTarget?.hudPrimary != null && hudAlpha > 0.01f) {
                val hudTopPx = (pivotY - bezelOuterR * 0.90f)
                    .coerceAtLeast(with(density) { 84.dp.toPx() })
                val sampleDy = abs((hudTopPx + with(density) { 40.dp.toPx() }) - pivotY)
                val arcRightPx = if (sampleDy < bezelOuterR) {
                    pivot.x + sqrt((bezelOuterR * bezelOuterR - sampleDy * sampleDy).coerceAtLeast(0f))
                } else {
                    pivot.x
                }
                val hudMaxWidthDp = with(density) {
                    (widthPx - arcRightPx - 28.dp.toPx())
                        .coerceIn(116.dp.toPx(), 210.dp.toPx())
                        .toDp()
                }
                val hudShadow = Shadow(
                    color = Color(0xDE000000),
                    offset = Offset(0f, with(density) { 1.dp.toPx() }),
                    blurRadius = with(density) { 6.dp.toPx() },
                )

                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 16.dp)
                        .offset {
                            IntOffset(
                                x = 0,
                                y = (hudTopPx + (1f - hudAlpha) * with(density) { 6.dp.toPx() }).roundToInt(),
                            )
                        }
                        .graphicsLayer { alpha = (progress * hudAlpha).coerceIn(0f, 1f) },
                ) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier.widthIn(max = hudMaxWidthDp),
                    ) {
                        Text(
                            text = hudTarget.hudPrimary,
                            style = TextStyle(
                                fontSize = 14.sp,
                                lineHeight = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textSelected,
                                shadow = hudShadow,
                            ),
                            textAlign = TextAlign.End,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!hudTarget.hudSecondary.isNullOrBlank()) {
                            Text(
                                text = hudTarget.hudSecondary,
                                style = TextStyle(
                                    fontSize = 11.5.sp,
                                    lineHeight = 15.5.sp,
                                    fontWeight = FontWeight.Normal,
                                    color = Color(0xD6DCDCE4),
                                    shadow = hudShadow,
                                ),
                                textAlign = TextAlign.End,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    // Subtle optical index hair-tick anchoring the frameless HUD typography
                    Box(
                        modifier = Modifier
                            .padding(top = 3.dp)
                            .width(1.5.dp)
                            .height(if (hudTarget.hudSecondary.isNullOrBlank()) 14.dp else 28.dp)
                            .background(palette.accent.copy(alpha = 0.72f)),
                    )
                }
            }
        }
    }
}
