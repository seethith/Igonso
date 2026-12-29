package com.igonso.app.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import com.igonso.app.data.IgonsoEngine
import com.igonso.app.ui.screens.EhAsyncBitmapImage
import com.igonso.app.ui.theme.OledColors
import com.igonso.eh.model.FavoriteFolder
import com.igonso.eh.model.GallerySummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

private val CardBottomScrimBrush = Brush.verticalGradient(
    listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
)
private val TabularNumStyle = TextStyle(fontFeatureSettings = "tnum")

enum class MainAppTab(val index: Int, val label: String, val icon: ImageVector) {
    EXPLORE(0, "探索", Icons.Rounded.Explore),
    FAVORITES(1, "收藏", Icons.Rounded.Bookmarks),
    USER(2, "我的", Icons.Rounded.Person);

    companion object {
        val ordered = entries.toList()
    }
}

/** Unified pure-black OLED OutlinedTextField colors so no dialog/sheet leaks default M3 grey styling. */
@Composable
fun igonsoTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = MaterialTheme.colorScheme.primary,
    unfocusedBorderColor = OledColors.Hairline,
    focusedContainerColor = OledColors.Background,
    unfocusedContainerColor = OledColors.Surface,
    focusedTextColor = OledColors.TextPrimary,
    unfocusedTextColor = OledColors.TextPrimary,
    focusedLabelColor = MaterialTheme.colorScheme.primary,
    unfocusedLabelColor = OledColors.TextSecondary,
    focusedPlaceholderColor = OledColors.TextMuted,
    unfocusedPlaceholderColor = OledColors.TextMuted,
    cursorColor = MaterialTheme.colorScheme.primary,
)

/** Specular obsidian hairline rim: subtle top reflection fading into pure OLED black. */
@Composable
fun specularRimBrush(
    accent: Color? = null,
    topAlpha: Float = 0.22f,
    bottomAlpha: Float = 0.04f,
): Brush = remember(accent, topAlpha, bottomAlpha) {
    val top = accent?.copy(alpha = topAlpha + 0.08f) ?: Color.White.copy(alpha = topAlpha)
    val mid = accent?.copy(alpha = bottomAlpha + 0.05f) ?: Color.White.copy(alpha = (topAlpha + bottomAlpha) * 0.36f)
    val bottom = Color.White.copy(alpha = bottomAlpha)
    Brush.verticalGradient(listOf(top, mid, bottom))
}

@Composable
fun ObsidianGlassCard(
    modifier: Modifier = Modifier,
    accent: Color? = null,
    cornerRadius: Dp = 14.dp,
    contentPadding: Dp = 14.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(cornerRadius),
        color = OledColors.Surface,
        border = BorderStroke(1.dp, specularRimBrush(accent = accent)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

/** Smooth diagonal obsidian shimmer placeholder using drawBehind (zero recomposition per animation frame). */
@Composable
fun IgonsoShimmerBox(
    modifier: Modifier = Modifier,
    shimmerProgress: Float? = null,
) {
    val progress = shimmerProgress ?: run {
        val transition = rememberInfiniteTransition(label = "igonso-shimmer")
        val anim by transition.animateFloat(
            initialValue = -0.5f,
            targetValue = 1.5f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1_250, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "igonso-shimmer-x",
        )
        anim
    }
    Box(
        modifier = modifier.drawBehind {
            val w = size.width
            val h = size.height
            drawRect(Color(0xFF0E0E13))
            val startX = w * progress
            val brush = Brush.linearGradient(
                colors = listOf(
                    Color(0xFF0E0E13),
                    Color(0xFF1C1C26),
                    Color(0xFF0E0E13),
                ),
                start = Offset(startX - w * 0.45f, 0f),
                end = Offset(startX + w * 0.45f, h * 0.65f),
            )
            drawRect(brush)
        },
    )
}

/** Synchronized multi-column OLED gallery skeleton grid (single shared shimmer clock across all cards!). */
@Composable
fun IgonsoGallerySkeletonGrid(
    columns: Int = 2,
    itemCount: Int = 8,
    bottomPaddingDp: Int = 88,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "grid-skeleton-clock")
    val sharedProgress by transition.animateFloat(
        initialValue = -0.5f,
        targetValue = 1.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_250, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "grid-skeleton-x",
    )
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns.coerceIn(2, 3)),
        contentPadding = PaddingValues(
            start = 12.dp,
            end = 12.dp,
            top = 6.dp,
            bottom = bottomPaddingDp.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        userScrollEnabled = false,
        modifier = modifier.fillMaxSize(),
    ) {
        items(itemCount) {
            Column(modifier = Modifier.fillMaxWidth()) {
                IgonsoShimmerBox(
                    shimmerProgress = sharedProgress,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.71f)
                        .clip(RoundedCornerShape(10.dp))
                        .border(0.5.dp, OledColors.BorderSubtle, RoundedCornerShape(10.dp)),
                )
                Spacer(Modifier.height(6.dp))
                IgonsoShimmerBox(
                    shimmerProgress = sharedProgress,
                    modifier = Modifier
                        .fillMaxWidth(0.86f)
                        .height(11.dp)
                        .clip(RoundedCornerShape(4.dp)),
                )
                Spacer(Modifier.height(5.dp))
                IgonsoShimmerBox(
                    shimmerProgress = sharedProgress,
                    modifier = Modifier
                        .fillMaxWidth(0.55f)
                        .height(10.dp)
                        .clip(RoundedCornerShape(4.dp)),
                )
            }
        }
    }
}

/** Cinematic ambient palette extracted from cover bitmap (zero extra network). */
@Immutable
data class CoverAmbientPalette(
    val glow: Color,
    val accent: Color,
    val onAccent: Color,
)

@Composable
fun rememberCoverAmbientPalette(
    engine: IgonsoEngine,
    coverUrl: String,
): CoverAmbientPalette? {
    var palette by remember(coverUrl) { mutableStateOf<CoverAmbientPalette?>(null) }
    LaunchedEffect(coverUrl) {
        if (coverUrl.isBlank()) {
            palette = null
            return@LaunchedEffect
        }
        val bmp = engine.getCachedCoverBitmap(coverUrl) ?: engine.loadCoverOrSprite(coverUrl)
        palette = if (bmp != null && !bmp.isRecycled) {
            withContext(Dispatchers.Default) { extractAmbientPaletteFromBitmap(bmp) }
        } else null
    }
    return palette
}

fun extractAmbientPaletteFromBitmap(bitmap: Bitmap): CoverAmbientPalette? {
    if (bitmap.isRecycled || bitmap.config == Bitmap.Config.HARDWARE) return null
    val width = bitmap.width
    val height = bitmap.height
    if (width <= 0 || height <= 0) return null
    val stepX = (width / 24).coerceAtLeast(1)
    val stepY = (height / 32).coerceAtLeast(1)
    val bucketWeight = FloatArray(12)
    val bucketHueSum = FloatArray(12)
    val bucketSatSum = FloatArray(12)
    val hsl = FloatArray(3)
    var totalWeight = 0f

    return runCatching {
        var y = 0
        while (y < height) {
            val centerYWeight = 1f - abs(y / height.toFloat() - 0.45f) * 0.5f
            var x = 0
            while (x < width) {
                val pixel = bitmap.getPixel(x, y)
                if ((pixel ushr 24) >= 200) {
                    ColorUtils.colorToHSL(pixel, hsl)
                    val hue = hsl[0]
                    val sat = hsl[1]
                    val light = hsl[2]
                    if (sat >= 0.16f && light in 0.14f..0.88f) {
                        val weight = (sat * sat) * (1f - abs(light - 0.52f)) * centerYWeight
                        val bucket = ((hue / 30f).toInt()).coerceIn(0, 11)
                        bucketWeight[bucket] += weight
                        bucketHueSum[bucket] += hue * weight
                        bucketSatSum[bucket] += sat * weight
                        totalWeight += weight
                    }
                }
                x += stepX
            }
            y += stepY
        }
        if (totalWeight < 1.2f) return@runCatching null
        var bestBucket = 0
        var bestWeight = bucketWeight[0]
        for (i in 1 until 12) {
            if (bucketWeight[i] > bestWeight) {
                bestWeight = bucketWeight[i]
                bestBucket = i
            }
        }
        if (bestWeight <= 0f) return@runCatching null
        val dominantHue = (bucketHueSum[bestBucket] / bestWeight).coerceIn(0f, 360f)
        val dominantSat = (bucketSatSum[bestBucket] / bestWeight).coerceIn(0f, 1f)
        val glow = Color(ColorUtils.HSLToColor(floatArrayOf(dominantHue, dominantSat.coerceIn(0.35f, 0.65f), 0.48f)))
        val accent = Color(ColorUtils.HSLToColor(floatArrayOf(dominantHue, dominantSat.coerceIn(0.34f, 0.58f), 0.74f)))
        val onAccent = Color(ColorUtils.HSLToColor(floatArrayOf(dominantHue, 0.24f, 0.10f)))
        CoverAmbientPalette(glow = glow, accent = accent, onAccent = onAccent)
    }.getOrNull()
}

private data class TabSlot(val x: Float, val width: Float)

/** Editorial Magazine Channel Bar: scrollable, >=44dp touch targets, drawBehind indicator (zero frame recomposition). */
@Composable
fun <T> EditorialChannelBar(
    items: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    itemSpacing: Dp = 18.dp,
    fontSizeSp: Float = 17.5f,
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scrollState = rememberScrollState()
    val slots = remember { mutableStateMapOf<Int, TabSlot>() }
    val selectedIndex = items.indexOf(selected).coerceAtLeast(0)
    val activeSlot = slots[selectedIndex]

    val indicatorX = remember { Animatable(0f) }
    val indicatorW = remember { Animatable(0f) }
    var snappedInitial by remember { mutableStateOf(false) }

    val minIndicatorPx = with(density) { 16.dp.toPx() }
    val indicatorHeightPx = with(density) { 2.5.dp.toPx() }
    LaunchedEffect(activeSlot) {
        val slot = activeSlot ?: return@LaunchedEffect
        val targetX = slot.x + slot.width * 0.22f
        val targetW = (slot.width * 0.56f).coerceAtLeast(minIndicatorPx)
        val scrollTarget = (slot.x - 48f).roundToInt().coerceAtLeast(0)
        if (!snappedInitial) {
            indicatorX.snapTo(targetX)
            indicatorW.snapTo(targetW)
            scrollState.scrollTo(scrollTarget.coerceAtMost(scrollState.maxValue))
            snappedInitial = true
        } else {
            launch { indicatorX.animateTo(targetX, spring(dampingRatio = 0.76f, stiffness = 460f)) }
            launch { indicatorW.animateTo(targetW, spring(dampingRatio = 0.76f, stiffness = 460f)) }
            launch { scrollState.animateScrollTo(scrollTarget.coerceAtMost(scrollState.maxValue)) }
        }
    }

    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val indicatorBrush = remember(primary, secondary) {
        Brush.horizontalGradient(listOf(primary.copy(alpha = 0.92f), primary, secondary.copy(alpha = 0.85f)))
    }

    Box(
        modifier = modifier
            .height(44.dp)
            .horizontalScroll(scrollState)
            .drawBehind {
                val w = indicatorW.value
                if (w > 0f) {
                    val x = indicatorX.value
                    val top = size.height - indicatorHeightPx
                    drawRoundRect(
                        brush = indicatorBrush,
                        topLeft = Offset(x, top),
                        size = Size(w, indicatorHeightPx),
                        cornerRadius = CornerRadius(indicatorHeightPx / 2f, indicatorHeightPx / 2f),
                    )
                }
            },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(itemSpacing),
            modifier = Modifier.fillMaxHeight(),
        ) {
            items.forEachIndexed { idx, item ->
                val isSelected = item == selected
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxHeight()
                        .onGloballyPositioned { coords ->
                            val next = TabSlot(coords.positionInParent().x, coords.size.width.toFloat())
                            if (slots[idx] != next) slots[idx] = next
                        }
                        .semantics {
                            role = Role.Tab
                            this.selected = isSelected
                        }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            if (!isSelected) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(item)
                        }
                        .padding(horizontal = 2.dp),
                ) {
                    Text(
                        text = labelOf(item),
                        fontSize = if (isSelected) (fontSizeSp + 1f).sp else fontSizeSp.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) OledColors.TextPrimary else OledColors.TextSecondary.copy(alpha = 0.72f),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Borderless Feathered Pure-Black OLED Bottom Bar with touch guard & reselect-to-top. */
@Composable
fun BorderlessFeatheredBottomBar(
    selectedTab: MainAppTab,
    onTabSelected: (MainAppTab) -> Unit,
    onActiveTabReselected: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val bgColor = OledColors.Background
    val featherBrush = remember(bgColor) {
        Brush.verticalGradient(
            0.0f to Color.Transparent,
            0.38f to bgColor.copy(alpha = 0.88f),
            1.0f to bgColor,
        )
    }
    val barHeight = 56.dp
    val animatedIndex by animateFloatAsState(
        targetValue = selectedTab.index.toFloat(),
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "bottom-tab-index",
    )
    val primary = MaterialTheme.colorScheme.primary
    val density = LocalDensity.current

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(barHeight + 14.dp)
            .background(featherBrush)
            .padding(top = 14.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeight)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
            contentAlignment = Alignment.Center,
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .widthIn(max = 276.dp)
                    .fillMaxWidth()
                    .height(barHeight),
            ) {
                val itemWidthPx = with(density) { (maxWidth / MainAppTab.ordered.size).toPx() }
                val dotWidth = 5.dp
                val dotWidthPx = with(density) { dotWidth.toPx() }
                val dotBottomY = with(density) { (-2).dp.roundToPx() }

                Row(modifier = Modifier.fillMaxSize()) {
                    MainAppTab.ordered.forEach { tab ->
                        val isSelected = tab == selectedTab
                        val proximity = (1f - abs(animatedIndex - tab.index.toFloat())).coerceIn(0f, 1f)
                        val color = lerp(
                            OledColors.TextPrimary.copy(alpha = 0.36f),
                            OledColors.TextPrimary,
                            proximity,
                        )
                        val scale = 0.94f + 0.08f * proximity
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .semantics {
                                    role = Role.Tab
                                    selected = isSelected
                                }
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) {
                                    if (!isSelected) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onTabSelected(tab)
                                    } else {
                                        onActiveTabReselected()
                                    }
                                },
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = color,
                                modifier = Modifier
                                    .size(22.dp)
                                    .graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                    },
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = tab.label,
                                color = color,
                                fontSize = 10.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                            )
                        }
                    }
                }

                // Gliding accent dot positioned in layout phase (IntOffset lambda)
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .offset {
                            val xPx = itemWidthPx * (animatedIndex + 0.5f) - dotWidthPx / 2f
                            IntOffset(xPx.roundToInt(), dotBottomY)
                        }
                        .size(width = dotWidth, height = 3.5.dp)
                        .graphicsLayer {
                            val travel = (animatedIndex - floor(animatedIndex)).coerceIn(0f, 1f)
                            scaleX = 1f + 0.85f * sin(travel * PI).toFloat()
                        }
                        .clip(CircleShape)
                        .background(primary),
                )
            }
        }
    }
}

/**
 * Ultra-clean pure-black OLED Gallery Card:
 * - Subtle 0.5dp border so dark covers never melt into #000000
 * - Favorite folder heart badge & offline downloaded indicator
 * - Bottom hairline reading-progress bar + tabular-numeral metadata
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun IgonsoGalleryCard(
    engine: IgonsoEngine,
    summary: GallerySummary,
    progressPage: Int? = null,
    isDownloaded: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val catColor = Color(summary.category.colorHex)
    val catTextColor = if (catColor.luminance() > 0.38f) Color.Black else Color.White
    val langBadge = when {
        summary.language.equals("chinese", ignoreCase = true) -> "中"
        summary.language.equals("japanese", ignoreCase = true) -> "日"
        summary.language.equals("english", ignoreCase = true) -> "EN"
        summary.language.equals("korean", ignoreCase = true) -> "韩"
        else -> ""
    }
    val clampedProgress = progressPage?.let { p ->
        if (summary.pages > 0) p.coerceIn(1, summary.pages) else p.coerceAtLeast(1)
    }
    val hasProgress = clampedProgress != null && clampedProgress > 1 && summary.pages > 0
    val progressRatio = if (hasProgress) (clampedProgress.toFloat() / summary.pages.toFloat()).coerceIn(0.05f, 1f) else 0f
    val favColor = summary.favoriteSlot?.let { slot ->
        Color(FavoriteFolder.DEFAULT_COLORS.getOrElse(slot) { 0xFFE53935 })
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .let { base ->
                if (onLongClick != null) {
                    base.combinedClickable(
                        onClick = onClick,
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onLongClick()
                        },
                    )
                } else {
                    base.clickable { onClick() }
                }
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.71f)
                .clip(RoundedCornerShape(10.dp))
                .background(OledColors.SurfaceElevated)
                .border(0.5.dp, OledColors.BorderSubtle, RoundedCornerShape(10.dp)),
        ) {
            EhAsyncBitmapImage(
                engine = engine,
                url = summary.coverUrl,
                contentDescription = summary.title,
                modifier = Modifier.fillMaxSize(),
                allowTapRetry = false,
            )

            // Pre-allocated bottom feathered scrim (zero per-recomposition allocation)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .align(Alignment.BottomCenter)
                    .background(CardBottomScrimBrush),
            )

            // Slim category badge at top-left
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(catColor.copy(alpha = 0.88f))
                    .padding(horizontal = 5.dp, vertical = 1.5.dp),
            ) {
                Text(
                    text = summary.category.zhLabel,
                    color = catTextColor,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }

            // Compact top-right cluster: Favorite heart + Offline icon + Language micro-pill
            if (favColor != null || isDownloaded || langBadge.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (favColor != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color.Black.copy(alpha = 0.72f))
                                .padding(3.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Favorite,
                                contentDescription = "已收藏",
                                tint = favColor,
                                modifier = Modifier.size(10.dp),
                            )
                        }
                    }
                    if (isDownloaded) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color.Black.copy(alpha = 0.72f))
                                .padding(3.dp),
                        ) {
                            Icon(
                                Icons.Rounded.CloudDone,
                                contentDescription = "已离线",
                                tint = OledColors.Success,
                                modifier = Modifier.size(10.dp),
                            )
                        }
                    }
                    if (langBadge.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color.Black.copy(alpha = 0.72f))
                                .padding(horizontal = 5.dp, vertical = 1.5.dp),
                        ) {
                            Text(
                                text = langBadge,
                                color = if (langBadge == "中") OledColors.Success else Color.White,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            // Bottom row: rating left, page count / progress right
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 7.dp, vertical = if (hasProgress) 7.dp else 5.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (summary.rating > 0f) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Star,
                            contentDescription = null,
                            tint = OledColors.Warning,
                            modifier = Modifier.size(11.dp),
                        )
                        Spacer(Modifier.width(2.dp))
                        Text(
                            text = "%.1f".format(summary.rating),
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = TabularNumStyle,
                        )
                    }
                } else {
                    Spacer(Modifier.width(1.dp))
                }
                val pageLabel = when {
                    hasProgress -> "$clampedProgress/${summary.pages}P"
                    summary.pages > 0 -> "${summary.pages}P"
                    else -> ""
                }
                if (pageLabel.isNotEmpty()) {
                    Text(
                        text = pageLabel,
                        color = if (hasProgress) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.9f),
                        fontSize = 10.sp,
                        fontWeight = if (hasProgress) FontWeight.Bold else FontWeight.Medium,
                        style = TabularNumStyle,
                    )
                }
            }

            // Hairline reading progress accent bar at the very bottom edge
            if (hasProgress) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .align(Alignment.BottomStart)
                        .background(Color.White.copy(alpha = 0.12f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progressRatio)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }
        }

        Spacer(Modifier.height(5.dp))
        Text(
            text = summary.titleJpn.ifBlank { summary.title },
            color = OledColors.TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            lineHeight = 16.sp,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
    }
}
