package com.igonso.app.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridItemInfo
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.ColorUtils
import com.igonso.app.data.IgonsoEngine
import com.igonso.app.ui.interaction.SilkFeatheredGradients
import com.igonso.app.ui.screens.EhAsyncBitmapImage
import com.igonso.app.ui.theme.OledColors
import com.igonso.eh.model.FavoriteFolder
import com.igonso.eh.model.GallerySummary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

// 1:1 Hitonsee PosterBottomScrim: 5-stop non-linear ease-in scrim so top/middle artwork stays crystal clear
private val PosterBottomScrim = Brush.verticalGradient(
    0.0f to Color.Transparent,
    0.44f to Color.Transparent,
    0.64f to Color.Black.copy(alpha = 0.20f),
    0.82f to Color.Black.copy(alpha = 0.62f),
    1.0f to Color.Black.copy(alpha = 0.92f),
)

private val PosterTextShadow = Shadow(
    color = Color.Black.copy(alpha = 0.78f),
    offset = Offset(0f, 1.5f),
    blurRadius = 5f,
)

private val RefreshSuccessGreen = Color(0xFF4CAF50)
private const val RefreshSuccessHoldMs = 520L

enum class MainAppTab(val index: Int, val label: String, val icon: ImageVector) {
    EXPLORE(0, "探索", Icons.Rounded.Home),
    FAVORITES(1, "收藏", Icons.Rounded.Bookmark),
    USER(2, "我的", Icons.Rounded.Person);

    companion object {
        val ordered = entries.toList()
        fun fromIndex(index: Int): MainAppTab = ordered.getOrElse(index) { EXPLORE }
    }
}

/** Unified pure-black OLED OutlinedTextField colors matching Hitonsee surfaceContainerLow. */
@Composable
fun igonsoTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = MaterialTheme.colorScheme.primary,
    unfocusedBorderColor = Color.Transparent,
    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    focusedTextColor = MaterialTheme.colorScheme.onSurface,
    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
    focusedLabelColor = MaterialTheme.colorScheme.primary,
    unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
    focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
    unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
    cursorColor = MaterialTheme.colorScheme.primary,
)

/** Clean flat Hitonsee surface card (`surfaceContainerLow`, ZERO glowing borders, ZERO glassmorphism). */
@Composable
fun HitonseeSectionCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
    contentPadding: Dp = 14.dp,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(cornerRadius),
        color = containerColor,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

/** 1:1 Hitonsee MenuGroup divider (`52dp` start indent, `0.5dp`, subtle outlineVariant). */
@Composable
fun HitonseeDivider(
    modifier: Modifier = Modifier,
    startIndent: Dp = 0.dp,
) {
    HorizontalDivider(
        modifier = modifier.padding(start = startIndent),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
    )
}

/**
 * Custom Hitonsee Bounce-Free Bottom Sheet (100% independent of Material 3 `ModalBottomSheet`!):
 * - Strictly clamps `translationY >= 0f` -> ZERO upward overshoot, ZERO half-screen anchor oscillation!
 * - Smooth `NestedScrollConnection` handoff: scroll inner lists freely; once scrolled to the top
 *   (or anywhere on a non-scrollable area), swiping down ANYWHERE on the sheet smoothly drags it down
 *   and dismisses on threshold/fling or springs cleanly back to `0f`!
 * - Hugs content height naturally and caps at 82% viewport height so it never slams into the status bar.
 */
@Composable
fun HitonseeBottomSheet(
    onDismissRequest: () -> Unit,
    scrollable: Boolean = true,
    maxHeightFraction: Float = 0.82f,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val screenHeightDp = LocalConfiguration.current.screenHeightDp.dp
    val maxSheetHeight = (screenHeightDp * maxHeightFraction).coerceAtLeast(240.dp)
    val dismissThresholdPx = with(density) { 108.dp.toPx() }

    val entryProgress = remember { Animatable(0f) }
    val dragOffsetY = remember { Animatable(0f) }
    var sheetHeightPx by remember { mutableFloatStateOf(0f) }
    var dismissing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        entryProgress.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 460f))
    }

    fun animateDismiss() {
        if (dismissing) return
        dismissing = true
        scope.launch {
            entryProgress.animateTo(0f, tween(durationMillis = 170, easing = FastOutSlowInEasing))
            onDismissRequest()
        }
    }

    fun settleAfterDrag(velocityY: Float) {
        if (dismissing) return
        if (dragOffsetY.value > dismissThresholdPx || (dragOffsetY.value > 24f && velocityY > 950f)) {
            animateDismiss()
        } else if (dragOffsetY.value > 0f) {
            scope.launch {
                dragOffsetY.animateTo(0f, spring(dampingRatio = 0.84f, stiffness = 500f))
            }
        }
    }

    // Seamless NestedScroll handoff: inner scroll takes priority while scrollable,
    // and downward overscroll at top smoothly drags the entire drawer!
    val nestedScrollConnection = remember(dismissThresholdPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // If the sheet is already pulled down and user drags back up, restore sheet to 0f first
                if (available.y < 0f && dragOffsetY.value > 0f) {
                    val consumedY = maxOf(available.y, -dragOffsetY.value)
                    scope.launch { dragOffsetY.snapTo((dragOffsetY.value + consumedY).coerceAtLeast(0f)) }
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                // Only respond to direct user finger drag (never fling momentum from inner list!)
                if (source == NestedScrollSource.UserInput && available.y > 0f) {
                    scope.launch { dragOffsetY.snapTo((dragOffsetY.value + available.y).coerceAtLeast(0f)) }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (dragOffsetY.value > 0f) {
                    settleAfterDrag(available.y)
                    return available
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (dragOffsetY.value > 0f) {
                    settleAfterDrag(available.y)
                }
                return Velocity.Zero
            }
        }
    }

    val dismissFraction = if (sheetHeightPx > 0f) (dragOffsetY.value / sheetHeightPx).coerceIn(0f, 1f) else 0f
    val scrimAlpha = (0.58f * entryProgress.value * (1f - dismissFraction * 0.85f)).coerceIn(0f, 0.58f)

    Dialog(
        onDismissRequest = ::animateDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Scrim
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = scrimAlpha))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = ::animateDismiss,
                    ),
            )

            // Sheet surface anchored at bottom
            Surface(
                shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                shadowElevation = 14.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .heightIn(max = maxSheetHeight)
                    .onSizeChanged { sheetHeightPx = it.height.toFloat() }
                    .graphicsLayer {
                        val entryOffset = if (sheetHeightPx > 0f) (1f - entryProgress.value) * sheetHeightPx else 0f
                        // Strictly >= 0f so the sheet can NEVER bounce above its resting top edge!
                        translationY = (entryOffset + dragOffsetY.value).coerceAtLeast(0f)
                    }
                    .nestedScroll(nestedScrollConnection)
                    .draggable(
                        orientation = Orientation.Vertical,
                        state = rememberDraggableState { delta ->
                            scope.launch {
                                dragOffsetY.snapTo((dragOffsetY.value + delta).coerceAtLeast(0f))
                            }
                        },
                        onDragStopped = { velocity -> settleAfterDrag(velocity) },
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Clean visual drag handle (drag works both here AND anywhere on the sheet!)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        val handleWidth = 36.dp + (10.dp * (dragOffsetY.value / dismissThresholdPx).coerceIn(0f, 1f))
                        Box(
                            modifier = Modifier
                                .width(handleWidth)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.36f)),
                        )
                    }
                    content()
                }
            }
        }
    }
}

/** 1:1 Hitonsee Pure-Black Feathered Sub-Page Top Bar (no circular button shells, no glass pill). */
@Composable
fun HitonseeTopBar(
    title: String,
    subtitle: String? = null,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onTitleClick: (() -> Unit)? = null,
    actions: @Composable () -> Unit = {},
) {
    val bgColor = MaterialTheme.colorScheme.background
    val topFeather = remember(bgColor) { SilkFeatheredGradients.topSilkFeather(bgColor) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .background(topFeather)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "返回",
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.90f),
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .let { base ->
                    if (onTitleClick != null) {
                        base
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onTitleClick)
                    } else base
                }
                .padding(horizontal = 4.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically),
        ) {
            Text(
                text = title,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        actions()
    }
}

/**
 * 1:1 Hitonsee `KujiraEditorialChannelBar`:
 * Left-aligned bold typography (`19sp`), ZERO underline bar (`showIndicator = false`),
 * pure luminance (1.0 vs 0.36) and scale (1.0 vs 0.84) contrast!
 */
@Composable
fun <T> EditorialChannelBar(
    items: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    itemSpacing: Dp = 18.dp,
    fontSizeSp: Float = 19f,
    barHeight: Dp = 40.dp,
) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = modifier
            .height(barHeight)
            .padding(start = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(itemSpacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { index, item ->
            val isSelected = item == selected
            val textColor by animateColorAsState(
                targetValue = if (isSelected) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.36f)
                },
                animationSpec = tween(durationMillis = 180),
                label = "editorial-tab-color-$index",
            )
            val textScale by animateFloatAsState(
                targetValue = if (isSelected) 1.0f else 0.84f,
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 500f),
                label = "editorial-tab-scale-$index",
            )
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .semantics {
                        role = Role.Tab
                        this.selected = isSelected
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        if (!isSelected) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(item)
                        }
                    }
                    .padding(horizontal = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = labelOf(item),
                    color = textColor,
                    fontSize = fontSizeSp.sp,
                    letterSpacing = (-0.3).sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    modifier = Modifier.graphicsLayer {
                        scaleX = textScale
                        scaleY = textScale
                    },
                )
            }
        }
    }
}

/** 1:1 Hitonsee `KujiraSoftFilterPill` — ZERO capsule background, ZERO border, pure typographic contrast! */
@Composable
fun HitonseeBorderlessFilterTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.74f, stiffness = 560f),
        label = "borderless-filter-scale",
    )
    val fgColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.40f)
        },
        animationSpec = tween(durationMillis = 150),
        label = "borderless-filter-fg",
    )
    Box(
        modifier = modifier
            .height(28.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
            ) {
                if (!selected) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            }
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = fgColor,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** 1:1 Hitonsee `KujiraGlassTriggerPill` — borderless text dropdown trigger with rotating chevron. */
@Composable
fun HitonseeBorderlessDropdownTrigger(
    label: String,
    active: Boolean,
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    maxLabelWidth: Dp = Dp.Unspecified,
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 560f),
        label = "trigger-scale",
    )
    val chevronRot by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 460f),
        label = "trigger-chevron",
    )
    val fgColor by animateColorAsState(
        targetValue = when {
            active -> MaterialTheme.colorScheme.primary
            expanded -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.90f)
            else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.50f)
        },
        animationSpec = tween(durationMillis = 150),
        label = "trigger-fg",
    )
    Row(
        modifier = modifier
            .height(28.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            modifier = if (maxLabelWidth != Dp.Unspecified) Modifier.widthIn(max = maxLabelWidth) else Modifier,
            color = fgColor,
            fontSize = 13.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Icon(
            imageVector = Icons.Rounded.KeyboardArrowDown,
            contentDescription = null,
            tint = fgColor.copy(alpha = 0.78f),
            modifier = Modifier
                .size(15.dp)
                .graphicsLayer { rotationZ = chevronRot },
        )
    }
}

/** 1:1 Hitonsee `KujiraAlphaFadingHorizontalRow` — true Offscreen DstIn transparent edge feathering. */
@Composable
fun HitonseeAlphaFadingHorizontalRow(
    listState: LazyListState,
    modifier: Modifier = Modifier,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(4.dp),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    leftFadeWidth: Dp = 18.dp,
    rightFadeWidth: Dp = 28.dp,
    content: LazyListScope.() -> Unit,
) {
    val canScrollBackward by remember(listState) { derivedStateOf { listState.canScrollBackward } }
    val canScrollForward by remember(listState) { derivedStateOf { listState.canScrollForward } }
    val leftAlpha by animateFloatAsState(if (canScrollBackward) 1f else 0f, tween(160), label = "fade-l")
    val rightAlpha by animateFloatAsState(if (canScrollForward) 1f else 0f, tween(160), label = "fade-r")

    LazyRow(
        state = listState,
        modifier = modifier
            .height(30.dp)
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                val leftPx = leftFadeWidth.toPx()
                val rightPx = rightFadeWidth.toPx()
                if (leftAlpha > 0.01f && leftPx > 0f) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color.Black.copy(alpha = 1f - leftAlpha), Color.Black),
                            startX = 0f,
                            endX = leftPx,
                        ),
                        topLeft = Offset.Zero,
                        size = Size(leftPx, size.height),
                        blendMode = BlendMode.DstIn,
                    )
                }
                if (rightAlpha > 0.01f && rightPx > 0f) {
                    val startX = (size.width - rightPx).coerceAtLeast(0f)
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color.Black, Color.Black.copy(alpha = 1f - rightAlpha)),
                            startX = startX,
                            endX = size.width,
                        ),
                        topLeft = Offset(startX, 0f),
                        size = Size(size.width - startX, size.height),
                        blendMode = BlendMode.DstIn,
                    )
                }
            },
        horizontalArrangement = horizontalArrangement,
        contentPadding = contentPadding,
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** 1:1 Hitonsee `RefinedDetailTagPill` — 6dp crisp radius, low-noise dark fill, ZERO borders! */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HitonseeTagChip(
    label: String,
    selected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    containerColor: Color? = null,
    contentColor: Color? = null,
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.74f, stiffness = 560f),
        label = "tag-chip-scale",
    )
    val bg = containerColor ?: if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f)
    }
    val fg = contentColor ?: if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.82f)
    }

    Box(
        modifier = modifier
            .heightIn(min = 28.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .let { base ->
                if (onLongClick != null) {
                    base.combinedClickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onClick()
                        },
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onLongClick()
                        },
                    )
                } else {
                    base.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onClick()
                    }
                }
            }
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 1:1 Hitonsee `PrimaryGlassBottomBar` (方向 3 · 纯黑无界羽化底栏):
 * - ZERO floating pill, ZERO glass box, ZERO text labels
 * - Pure black feathered gradient + 3 naked icons (`268dp` centered cluster)
 * - Tiny `5dp` primary accent dot gliding & stretching in real time with `pagerPosition`!
 */
@Composable
fun BorderlessFeatheredBottomBar(
    selectedTab: MainAppTab,
    onTabSelected: (MainAppTab) -> Unit,
    onActiveTabReselected: () -> Unit = {},
    pagerPosition: Float? = null,
    navigationBarInset: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val bgColor = MaterialTheme.colorScheme.background
    val featherBrush = remember(bgColor) { SilkFeatheredGradients.bottomSilkFeather(bgColor) }
    val barHeight = 52.dp
    val featherHeadroom = 36.dp
    val animatedIndex by animateFloatAsState(
        targetValue = selectedTab.index.toFloat(),
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "borderless-selected-tab",
    )
    val livePosition = (pagerPosition ?: animatedIndex)
        .coerceIn(0f, MainAppTab.ordered.lastIndex.toFloat())
    val travelFraction = livePosition - livePosition.toInt().toFloat()
    val dotStretchX = 1f + 0.85f * sin(travelFraction * PI).toFloat()

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(barHeight + featherHeadroom + navigationBarInset)
            .background(featherBrush)
            .padding(top = featherHeadroom, bottom = navigationBarInset),
        contentAlignment = Alignment.BottomCenter,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .width(268.dp)
                .height(barHeight),
        ) {
            val itemWidth = maxWidth / MainAppTab.ordered.size
            val dotWidth = 5.dp

            Row(modifier = Modifier.fillMaxSize()) {
                MainAppTab.ordered.forEach { tab ->
                    val isSelected = tab == selectedTab
                    val proximity = (1f - abs(livePosition - tab.index.toFloat())).coerceIn(0f, 1f)
                    val contentColor = lerp(
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.36f),
                        MaterialTheme.colorScheme.onSurface,
                        proximity,
                    )
                    val iconScale = 0.94f + 0.08f * proximity
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Tab,
                                onClick = {
                                    if (!isSelected) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onTabSelected(tab)
                                    } else {
                                        onActiveTabReselected()
                                    }
                                },
                            )
                            .semantics(mergeDescendants = true) {
                                contentDescription = tab.label
                                selected = isSelected
                                role = Role.Tab
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier
                                .padding(bottom = 8.dp)
                                .size(24.dp)
                                .graphicsLayer {
                                    scaleX = iconScale
                                    scaleY = iconScale
                                },
                        )
                    }
                }
            }

            // Gliding & stretching 5dp monochrome optical pure-white indicator dot (1:1 Hitonsee v1.4.0)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(bottom = 8.dp)
                    .offset {
                        val centerOffsetPx = (itemWidth * (livePosition + 0.5f) - dotWidth / 2f).roundToPx()
                        IntOffset(x = centerOffsetPx, y = 0)
                    }
                    .size(dotWidth)
                    .graphicsLayer { scaleX = dotStretchX }
                    .clip(CircleShape)
                    .background(SilkFeatheredGradients.OpticalPureWhite),
            )
        }
    }
}

/**
 * 1:1 Hitonsee `HitonseePullToRefreshBox`:
 * Pure dark circular disc spinner that springs into a green checkmark ✓ (`#4CAF50`) for 520ms on success!
 */
private enum class RefreshVisualStage { PULLING, LOADING, SUCCESS }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HitonseePullToRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    indicatorTopPadding: Dp = 0.dp,
    isError: Boolean = false,
    state: PullToRefreshState = rememberPullToRefreshState(),
    content: @Composable BoxScope.() -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    var sawRefreshing by remember { mutableStateOf(false) }
    var showSuccessCheck by remember { mutableStateOf(false) }

    LaunchedEffect(isRefreshing) {
        if (isRefreshing) {
            sawRefreshing = true
            showSuccessCheck = false
        } else if (sawRefreshing) {
            sawRefreshing = false
            if (!isError) {
                showSuccessCheck = true
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                delay(RefreshSuccessHoldMs)
                showSuccessCheck = false
            }
        }
    }

    val reachedThreshold by remember(state) { derivedStateOf { state.distanceFraction >= 1f } }
    var hadReached by remember { mutableStateOf(false) }
    LaunchedEffect(reachedThreshold) {
        if (reachedThreshold && !hadReached) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        hadReached = reachedThreshold
    }

    val effectiveRefreshing = isRefreshing || showSuccessCheck
    PullToRefreshBox(
        isRefreshing = effectiveRefreshing,
        onRefresh = { if (!effectiveRefreshing) onRefresh() },
        state = state,
        modifier = modifier,
        indicator = {
            HitonseePullRefreshIndicator(
                state = state,
                isRefreshing = isRefreshing,
                showSuccessCheck = showSuccessCheck,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = indicatorTopPadding),
            )
        },
        content = content,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HitonseePullRefreshIndicator(
    state: PullToRefreshState,
    isRefreshing: Boolean,
    showSuccessCheck: Boolean,
    modifier: Modifier = Modifier,
) {
    val effectiveRefreshing = isRefreshing || showSuccessCheck
    val stage = when {
        showSuccessCheck -> RefreshVisualStage.SUCCESS
        isRefreshing -> RefreshVisualStage.LOADING
        else -> RefreshVisualStage.PULLING
    }
    val containerColor by animateColorAsState(
        targetValue = if (showSuccessCheck) Color(0xFF16281A) else MaterialTheme.colorScheme.surfaceContainerHighest,
        animationSpec = tween(180),
        label = "refresh-bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (showSuccessCheck) {
            RefreshSuccessGreen.copy(alpha = 0.72f)
        } else if (state.distanceFraction >= 1f || isRefreshing) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.40f)
        },
        animationSpec = tween(180),
        label = "refresh-border",
    )

    PullToRefreshDefaults.IndicatorBox(
        state = state,
        isRefreshing = effectiveRefreshing,
        modifier = modifier,
        containerColor = Color.Transparent,
        elevation = 0.dp,
    ) {
        Surface(
            modifier = Modifier.size(40.dp),
            shape = CircleShape,
            color = containerColor,
            border = BorderStroke(0.8.dp, borderColor),
            shadowElevation = 6.dp,
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                AnimatedContent(
                    targetState = stage,
                    transitionSpec = {
                        if (targetState == RefreshVisualStage.SUCCESS) {
                            (scaleIn(
                                initialScale = 0.55f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMedium,
                                ),
                            ) + fadeIn(tween(150))) togetherWith (scaleOut(animationSpec = tween(120), targetScale = 0.7f) + fadeOut(tween(120)))
                        } else {
                            fadeIn(tween(140)) togetherWith fadeOut(tween(110))
                        }
                    },
                    label = "refresh-stage",
                ) { currentStage ->
                    when (currentStage) {
                        RefreshVisualStage.SUCCESS -> Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "刷新成功",
                            tint = RefreshSuccessGreen,
                            modifier = Modifier.size(22.dp),
                        )
                        RefreshVisualStage.LOADING -> CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.4.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        RefreshVisualStage.PULLING -> {
                            val fraction = state.distanceFraction.coerceIn(0f, 1.35f)
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "下拉刷新",
                                tint = if (fraction >= 1f) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface.copy(alpha = (0.35f + fraction * 0.55f).coerceIn(0.35f, 0.90f))
                                },
                                modifier = Modifier
                                    .size(20.dp)
                                    .graphicsLayer {
                                        rotationZ = fraction * 240f
                                        val s = (0.78f + fraction * 0.22f).coerceAtMost(1.06f)
                                        scaleX = s; scaleY = s
                                    },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 1:1 Hitonsee FavoritePulse (120ms scale 1 -> 1.25 + 220ms overshoot settle + expanding halo ring). */
class FavoritePulseState(private val scope: CoroutineScope) {
    private val scaleAnim = Animatable(1f)
    private val haloAnim = Animatable(0f)
    private var job: Job? = null

    val scale: Float get() = scaleAnim.value
    val haloProgress: Float get() = haloAnim.value

    fun trigger() {
        job?.cancel()
        job = scope.launch {
            scaleAnim.snapTo(1f)
            haloAnim.snapTo(0f)
            launch {
                haloAnim.animateTo(1f, tween(340, easing = FastOutSlowInEasing))
                haloAnim.snapTo(0f)
            }
            scaleAnim.animateTo(1.25f, tween(120, easing = FastOutSlowInEasing))
            scaleAnim.animateTo(1f, spring(dampingRatio = 0.52f, stiffness = 480f))
        }
    }
}

@Composable
fun rememberFavoritePulse(): FavoritePulseState {
    val scope = rememberCoroutineScope()
    return remember(scope) { FavoritePulseState(scope) }
}

/** Smooth diagonal obsidian shimmer placeholder using drawBehind (zero per-frame recomposition). */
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
            drawRect(Color(0xFF0E0E12))
            val startX = w * progress
            val brush = Brush.linearGradient(
                colors = listOf(Color(0xFF0E0E12), Color(0xFF1A1A22), Color(0xFF0E0E12)),
                start = Offset(startX - w * 0.45f, 0f),
                end = Offset(startX + w * 0.45f, h * 0.65f),
            )
            drawRect(brush)
        },
    )
}

/** Resolves Hitonsee-style per-page grid columns: 0 = adaptive by screen width, 1..6 = fixed. */
@Composable
fun rememberGalleryGridColumns(configured: Int): Int {
    val widthDp = LocalConfiguration.current.screenWidthDp
    return remember(configured, widthDp) { resolveGalleryGridColumns(configured, widthDp) }
}

/** Resolves Hitonsee-style Detail preview thumbnail columns: 0 = adaptive (4 on phone, 5-6 on tablet), 1..6 = fixed. */
@Composable
fun rememberPreviewGridColumns(configured: Int): Int {
    val widthDp = LocalConfiguration.current.screenWidthDp
    return remember(configured, widthDp) { resolvePreviewGridColumns(configured, widthDp) }
}

fun resolveGalleryGridColumns(configured: Int, screenWidthDp: Int): Int {
    if (configured in 1..6) return configured
    return (screenWidthDp / 165).coerceIn(2, 6)
}

fun resolvePreviewGridColumns(configured: Int, screenWidthDp: Int): Int {
    if (configured in 1..6) return configured
    return (screenWidthDp / 92).coerceIn(4, 6)
}

fun formatGridColumnsLabel(columns: Int): String =
    if (columns <= 0) "自适应" else "$columns 列"

/** Hitonsee-style discrete slider for `自适应 / 1 / 2 / 3 / 4 / 5 / 6` column selection. */
@Composable
fun HitonseeDiscreteColumnSlider(
    value: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val clamped = value.coerceIn(0, 6)
    val labels = remember { listOf("自适应", "1", "2", "3", "4", "5", "6") }
    Column(modifier = modifier.fillMaxWidth()) {
        Slider(
            value = clamped.toFloat(),
            onValueChange = { raw ->
                val snapped = kotlin.math.round(raw).toInt().coerceIn(0, 6)
                if (snapped != clamped) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onValueChange(snapped)
                }
            },
            valueRange = 0f..6f,
            steps = 5,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            labels.forEachIndexed { idx, label ->
                val selected = idx == clamped
                Text(
                    text = label,
                    color = if (selected) MaterialTheme.colorScheme.primary else OledColors.TextMuted,
                    fontSize = 10.5.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable {
                            if (idx != clamped) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onValueChange(idx)
                            }
                        }
                        .padding(horizontal = 3.dp, vertical = 2.dp),
                )
            }
        }
    }
}

/** Hitonsee-matched 6dp full-bleed poster skeleton grid. */
@Composable
fun IgonsoGallerySkeletonGrid(
    columns: Int = 2,
    itemCount: Int = 12,
    topPaddingDp: Int = 8,
    bottomPaddingDp: Int = 72,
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
        columns = GridCells.Fixed(columns.coerceIn(1, 6)),
        contentPadding = PaddingValues(
            start = 10.dp,
            end = 10.dp,
            top = topPaddingDp.dp,
            bottom = bottomPaddingDp.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        userScrollEnabled = false,
        modifier = modifier.fillMaxSize(),
    ) {
        items(itemCount) {
            IgonsoShimmerBox(
                shimmerProgress = sharedProgress,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.71f)
                    .clip(RoundedCornerShape(6.dp)),
            )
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

/** 根据拖动比例把滚动条映射回目标条目下标（1:1 Hitonsee 算法）。 */
internal fun computeFastScrollTargetIndex(
    fraction: Float,
    itemCount: Int,
    headerOffset: Int = 0,
): Int {
    if (itemCount <= 1) return headerOffset.coerceAtLeast(0)
    val clamped = fraction.coerceIn(0f, 1f)
    return headerOffset.coerceAtLeast(0) + ((itemCount - 1) * clamped).roundToInt()
}

/**
 * 基于恒定视口行数（而非抖动的 visibleItemsInfo.size）计算连续滚动比例，
 * 彻底消除快速滑动时新行进出视口引发的分母抖动与滑块抽搐。
 */
internal fun computeGridScrollFraction(
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
    rowStridePx: Int,
    viewportHeightPx: Int,
    totalContentCount: Int,
    headerOffset: Int,
    columns: Int,
): Float {
    val safeCols = columns.coerceAtLeast(1)
    if (totalContentCount <= safeCols || rowStridePx <= 0 || viewportHeightPx <= 0) return 0f
    val totalRows = ceil(totalContentCount / safeCols.toFloat())
    val viewportRows = viewportHeightPx / rowStridePx.toFloat()
    val maxScrollRows = (totalRows - viewportRows).coerceAtLeast(0.001f)

    val logicalIndex = (firstVisibleItemIndex - headerOffset).coerceAtLeast(0)
    val currentRow = floor(logicalIndex / safeCols.toFloat())
    val subRow = if (firstVisibleItemIndex >= headerOffset) {
        (firstVisibleItemScrollOffset.toFloat() / rowStridePx.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    return ((currentRow + subRow) / maxScrollRows).coerceIn(0f, 1f)
}

/** 拖动滑块时将比例换算为行首索引 + 行内像素偏移，拖动同样顺滑不跳格。 */
internal fun computeDragScrollTarget(
    fraction: Float,
    rowStridePx: Int,
    viewportHeightPx: Int,
    totalContentCount: Int,
    headerOffset: Int,
    columns: Int,
): Pair<Int, Int> {
    val safeCols = columns.coerceAtLeast(1)
    val safeHeader = headerOffset.coerceAtLeast(0)
    if (totalContentCount <= safeCols || rowStridePx <= 0 || viewportHeightPx <= 0) {
        return computeFastScrollTargetIndex(fraction, totalContentCount, safeHeader) to 0
    }
    val totalRows = ceil(totalContentCount / safeCols.toFloat())
    val viewportRows = viewportHeightPx / rowStridePx.toFloat()
    val maxScrollRows = (totalRows - viewportRows).coerceAtLeast(0f)
    val targetRowFloat = (fraction.coerceIn(0f, 1f) * maxScrollRows).coerceAtLeast(0f)
    val rowIndex = floor(targetRowFloat).toInt()
    val itemIndex = (safeHeader + rowIndex * safeCols).coerceAtMost(safeHeader + totalContentCount - 1)
    val subOffsetPx = ((targetRowFloat - rowIndex) * rowStridePx).roundToInt().coerceAtLeast(0)
    return itemIndex to subOffsetPx
}

/**
 * 1:1 Hitonsee 极简右侧快速滚动条（防卡死 / 120Hz 零重组稳定版）：
 * - 平时隐藏不占交互区域；滑动或拖动时从右缘柔和滑入，停止 1.1s 后平滑淡出；
 * - 使用 `Modifier.offset { IntOffset(...) }` 在 Layout Placement 阶段更新位置（滚动全程零重组且无 `derivedStateOf` / 嵌套 `graphicsLayer` 漏刷新）；
 * - 拖动采用 `awaitEachGesture + awaitFirstDown` 零延迟接管、`systemGestureExclusion()` 避让系统侧滑返回，并通过 `snapshotFlow.conflate().collect` 确保每次 `scrollToItem` 完整落位、绝不被 120Hz 触摸采样反复取消卡死。
 */
@Composable
fun BoxScope.HitonseeLazyGridFastScrollOverlay(
    gridState: LazyGridState,
    itemCount: Int = -1,
    columns: Int = 0,
    topPadding: Dp = 0.dp,
    bottomPadding: Dp = 0.dp,
    modifier: Modifier = Modifier,
    headerOffset: Int = 0,
    minItemsForFastScroll: Int = 18,
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val resolvedItemCount = if (itemCount >= 0) itemCount else gridState.layoutInfo.totalItemsCount
    if (resolvedItemCount < minItemsForFastScroll) return

    val currentItemCount by rememberUpdatedState(resolvedItemCount)
    val currentHeaderOffset by rememberUpdatedState(headerOffset)
    val currentExplicitColumns by rememberUpdatedState(columns.coerceAtLeast(0))
    // 缓存最近一次有效行高与列数，切换列数时重置行高避免旧列高污染新布局。
    val cachedMetrics = remember(columns) { intArrayOf(0, if (columns > 0) columns else 2) } // [rowStridePx, columns]

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var barVisible by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose { isDragging = false }
    }

    val scrolling = gridState.isScrollInProgress
    LaunchedEffect(scrolling, isDragging) {
        if (scrolling || isDragging) {
            barVisible = true
        } else if (barVisible) {
            delay(1_100L)
            barVisible = false
        }
    }

    fun readLayoutMetrics(): Triple<Int, Int, Int> {
        val layoutInfo = gridState.layoutInfo
        val visible = layoutInfo.visibleItemsInfo
        var firstContent: LazyGridItemInfo? = null
        val offset = currentHeaderOffset
        val contentEndExclusive = offset + currentItemCount
        for (i in visible.indices) {
            val item = visible[i]
            // 严格过滤掉顶部 header 和底部 loading/retry footer，防止全宽条目把行高或列数污染成 1。
            if (item.index in offset until contentEndExclusive) {
                firstContent = item
                break
            }
        }
        val explicitCols = currentExplicitColumns
        if (explicitCols > 0) {
            cachedMetrics[1] = explicitCols
        }
        if (firstContent != null) {
            val stride = firstContent.size.height + layoutInfo.mainAxisItemSpacing
            if (stride > 0) cachedMetrics[0] = stride
            if (explicitCols <= 0) {
                val topY = firstContent.offset.y
                var inferredCols = 0
                for (i in visible.indices) {
                    val item = visible[i]
                    if (item.index in offset until contentEndExclusive && item.offset.y == topY) {
                        inferredCols++
                    }
                }
                if (inferredCols > 0) cachedMetrics[1] = inferredCols
            }
        }
        val viewportPx = (
            layoutInfo.viewportEndOffset -
                layoutInfo.viewportStartOffset -
                layoutInfo.beforeContentPadding -
                layoutInfo.afterContentPadding
            ).coerceAtLeast(1)
        val safeStride = if (cachedMetrics[0] > 0) cachedMetrics[0] else (viewportPx / 3).coerceAtLeast(1)
        val safeCols = cachedMetrics[1].coerceAtLeast(1)
        return Triple(safeStride, safeCols, viewportPx)
    }

    fun computeCurrentFraction(): Float {
        if (isDragging) return dragFraction.coerceIn(0f, 1f)
        val (stride, cols, viewportPx) = readLayoutMetrics()
        return computeGridScrollFraction(
            firstVisibleItemIndex = gridState.firstVisibleItemIndex,
            firstVisibleItemScrollOffset = gridState.firstVisibleItemScrollOffset,
            rowStridePx = stride,
            viewportHeightPx = viewportPx,
            totalContentCount = currentItemCount,
            headerOffset = currentHeaderOffset,
            columns = cols,
        )
    }

    // 关键修复：使用 conflate().collect 替代 collectLatest！
    // 120Hz/240Hz 拖动采样下 collectLatest 会反复取消尚未完成布局的 scrollToItem 导致列表假死；
    // conflate() 保证每次 scrollToItem 完整落位后立即消费最新 dragFraction，跟手且永不卡死。
    LaunchedEffect(isDragging) {
        if (!isDragging) return@LaunchedEffect
        snapshotFlow { dragFraction }
            .distinctUntilChanged()
            .conflate()
            .collect { fraction ->
                val (stride, cols, viewportPx) = readLayoutMetrics()
                val (targetIndex, subOffset) = computeDragScrollTarget(
                    fraction = fraction,
                    rowStridePx = stride,
                    viewportHeightPx = viewportPx,
                    totalContentCount = currentItemCount,
                    headerOffset = currentHeaderOffset,
                    columns = cols,
                )
                gridState.scrollToItem(targetIndex, subOffset)
            }
    }

    val shouldShow = barVisible || isDragging
    val barProgress by animateFloatAsState(
        targetValue = if (shouldShow) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (shouldShow) 140 else 260,
            easing = FastOutSlowInEasing,
        ),
        label = "fast-scroll-progress",
    )
    val thumbWidth by animateDpAsState(
        targetValue = if (isDragging) 7.dp else 4.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 540f),
        label = "fast-scroll-thumb-width",
    )
    val thumbColor by animateColorAsState(
        targetValue = if (isDragging) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.48f)
        },
        animationSpec = tween(durationMillis = 120),
        label = "fast-scroll-thumb-color",
    )
    val bubbleProgress by animateFloatAsState(
        targetValue = if (isDragging) 1f else 0f,
        animationSpec = if (isDragging) {
            spring(dampingRatio = 0.80f, stiffness = 520f)
        } else {
            tween(durationMillis = 150, easing = FastOutSlowInEasing)
        },
        label = "fast-scroll-bubble-progress",
    )

    val touchInteractive = shouldShow || barProgress > 0.05f
    val currentTouchInteractive by rememberUpdatedState(touchInteractive)

    val thumbHeight = 48.dp
    val thumbHeightPx = with(density) { thumbHeight.toPx() }
    val exclusionHeight = 112.dp
    val exclusionExtraHalfPx = with(density) { ((exclusionHeight - thumbHeight) / 2f).toPx() }
    val hiddenSlideOffsetPx = with(density) { 10.dp.toPx() }

    BoxWithConstraints(
        modifier = modifier
            .align(Alignment.CenterEnd)
            .fillMaxHeight()
            .padding(top = topPadding + 12.dp, bottom = bottomPadding + 20.dp, end = 2.dp)
            .width(32.dp)
            .graphicsLayer {
                alpha = barProgress
                translationX = (1f - barProgress) * hiddenSlideOffsetPx
            },
    ) {
        val trackHeightPx = with(density) { maxHeight.toPx() }
        val travelPx = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
        val currentTravelPx by rememberUpdatedState(travelPx)
        val currentTrackHeightPx by rememberUpdatedState(trackHeightPx)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (!currentTouchInteractive) return@awaitEachGesture
                        down.consume()
                        isDragging = true
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        dragFraction = ((down.position.y - thumbHeightPx / 2f) / currentTravelPx).coerceIn(0f, 1f)
                        try {
                            val pointerId = down.id
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    break
                                }
                                change.consume()
                                dragFraction = ((change.position.y - thumbHeightPx / 2f) / currentTravelPx).coerceIn(0f, 1f)
                            }
                        } finally {
                            // 无论手势正常抬起、被中断还是退出，确保永不把 isDragging 卡死为 true。
                            isDragging = false
                        }
                    }
                },
        ) {
            // 仅在滚动条可见时动态注册滑块附近 112dp 的系统侧滑返回避让区（严格小于 Android 200dp 单边上限），
            // 既防止右缘拖拽被系统返回手势劫持，又不影响滚动条隐藏时的正常侧滑返回。
            if (touchInteractive) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset {
                            val rawY = (computeCurrentFraction() * currentTravelPx - exclusionExtraHalfPx).roundToInt()
                            val maxExclY = (currentTrackHeightPx - exclusionHeight.toPx()).roundToInt().coerceAtLeast(0)
                            IntOffset(0, rawY.coerceIn(0, maxExclY))
                        }
                        .width(32.dp)
                        .height(exclusionHeight)
                        .systemGestureExclusion(),
                )
            }

            // Layout Placement 阶段位移：滚动全程零重组、位置与手势坐标严格同步、杜绝嵌套 graphicsLayer 漏刷。
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset {
                        val y = (computeCurrentFraction() * currentTravelPx).roundToInt()
                        IntOffset(0, y.coerceIn(0, currentTravelPx.roundToInt()))
                    }
                    .padding(end = 3.dp)
                    .width(thumbWidth)
                    .height(thumbHeight)
                    .clip(RoundedCornerShape(50))
                    .background(thumbColor),
            )
        }

        if (bubbleProgress > 0.01f) {
            val displayIndex = ((dragFraction * (resolvedItemCount - 1)).roundToInt() + 1)
                .coerceIn(1, resolvedItemCount)
            val bubbleOffsetX = with(density) { -36.dp.toPx() }
            val bubbleSlideX = with(density) { 8.dp.toPx() }
            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset {
                        val y = (dragFraction * currentTravelPx).roundToInt()
                        IntOffset(0, y.coerceIn(0, currentTravelPx.roundToInt()))
                    }
                    .graphicsLayer {
                        alpha = bubbleProgress
                        val s = 0.90f + 0.10f * bubbleProgress
                        scaleX = s
                        scaleY = s
                        translationX = bubbleOffsetX + (1f - bubbleProgress) * bubbleSlideX
                    },
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            ) {
                Text(
                    text = "$displayIndex / $resolvedItemCount",
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
    }
}

private val CHINESE_TITLE_MARKER = Regex("""[\[【(（](?:[^\]】)）]*(?:中国翻訳|中国語|中文|漢化|汉化|chinese|繁體|简体|个人翻译|機翻|机翻)[^\]】)）]*)[\]】)）]""", RegexOption.IGNORE_CASE)
private val ENGLISH_TITLE_MARKER = Regex("""[\[【(（](?:english|eng)[\]】)）]""", RegexOption.IGNORE_CASE)
private val KOREAN_TITLE_MARKER = Regex("""[\[【(（](?:korean|한국어)[\]】)）]""", RegexOption.IGNORE_CASE)
private val JAPANESE_TITLE_MARKER = Regex("""[\[【(（](?:japanese|日本語)[\]】)）]""", RegexOption.IGNORE_CASE)

/** Resolves a concise gallery language badge (`label to isChinese`) from language field, tags, or title markers. */
internal fun resolveGalleryLanguageBadge(summary: GallerySummary, compact: Boolean = false): Pair<String, Boolean> {
    val rawLang = summary.language.trim().lowercase()
        .takeIf { it.isNotEmpty() && it != "translated" && it != "rewrite" }
        ?: summary.tags.firstOrNull {
            it.namespace.equals("language", ignoreCase = true) &&
                !it.name.equals("translated", ignoreCase = true) &&
                !it.name.equals("rewrite", ignoreCase = true)
        }?.name?.trim()?.lowercase().orEmpty()
        .ifEmpty {
            val titleProbe = "${summary.title} ${summary.titleJpn}"
            when {
                CHINESE_TITLE_MARKER.containsMatchIn(titleProbe) -> "chinese"
                ENGLISH_TITLE_MARKER.containsMatchIn(titleProbe) -> "english"
                KOREAN_TITLE_MARKER.containsMatchIn(titleProbe) -> "korean"
                JAPANESE_TITLE_MARKER.containsMatchIn(titleProbe) -> "japanese"
                else -> ""
            }
        }

    if (rawLang.isEmpty()) return "" to false
    return when (rawLang) {
        "chinese" -> "中" to true
        "english" -> "英" to false
        "japanese" -> "日" to false
        "korean" -> "韩" to false
        "speechless", "text cleaned" -> "无" to false
        "spanish" -> "西" to false
        "russian" -> "俄" to false
        "french" -> "法" to false
        "german" -> "德" to false
        "thai" -> "泰" to false
        "vietnamese" -> "越" to false
        "indonesian" -> "印" to false
        "portuguese" -> "葡" to false
        "italian" -> "意" to false
        "polish" -> "波" to false
        else -> rawLang.take(1).uppercase() to false
    }
}

/**
 * 1:1 Hitonsee `Comic.kt` Full-Bleed Poster Card adapted cleanly for E-Hentai:
 * - Top-Right: Language badge (中文/英文/日文等) + Favorite heart
 * - Bottom meta row: Category dot + Category/Uploader (ellipsized cleanly) + ★Rating (always visible)
 * - Auto-adapts density via `BoxWithConstraints` for 1..6 columns
 * - Supports optional multi-select overlay (`selectionMode` / `isSelected`)
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun IgonsoGalleryCard(
    engine: IgonsoEngine,
    summary: GallerySummary,
    progressPage: Int? = null,
    isDownloaded: Boolean = false,
    selectionMode: Boolean = false,
    isSelected: Boolean = false,
    columns: Int = 2,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val cardScaleState = animateFloatAsState(
        targetValue = if (pressed) 0.964f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f),
        label = "poster-card-scale",
    )

    val clampedProgress = progressPage?.let { p ->
        if (summary.pages > 0) p.coerceIn(1, summary.pages) else p.coerceAtLeast(1)
    }
    val hasProgress = clampedProgress != null && clampedProgress > 1 && summary.pages > 0
    val topLeftDotColor = when {
        hasProgress -> MaterialTheme.colorScheme.primary
        isDownloaded -> OledColors.Success
        else -> null
    }
    val favColor = summary.favoriteSlot?.let { slot ->
        Color(FavoriteFolder.DEFAULT_COLORS.getOrElse(slot) { 0xFFE53935 })
    }
    val categoryColor = Color(summary.category.colorHex)
    val bottomMetaLine = remember(summary.gid, summary.category, summary.uploader, summary.tags) {
        val creator = summary.uploader.trim().ifBlank {
            summary.tags.firstOrNull { it.namespace.equals("artist", ignoreCase = true) }?.name.orEmpty()
        }
        if (creator.isNotBlank()) "${summary.category.zhLabel} · $creator" else summary.category.zhLabel
    }

    // Compute density tier directly from screenWidthDp & columns (eliminates expensive BoxWithConstraints subcomposition per card!)
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val safeCols = columns.coerceAtLeast(1)
    val estimatedCardWidthDp = (screenWidthDp - 20f - 10f * (safeCols - 1)) / safeCols
    val isUltraDense = estimatedCardWidthDp < 88f
    val isCompact = estimatedCardWidthDp < 130f

    // Zero-recomposition plain bounds holder for 1:1 Hitonsee Cover Hero flight into DetailScreen
    val cardWindowBoundsRef = remember(summary.gid) { arrayOfNulls<androidx.compose.ui.geometry.Rect>(1) }
    val handleCardClick: () -> Unit = {
        cardWindowBoundsRef[0]?.let { bounds ->
            com.igonso.app.ui.interaction.DetailCoverOriginRegistry.recordTap(summary.gid, bounds)
        }
        onClick()
    }

    val cardShape = RoundedCornerShape(6.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(0.71f)
            .onGloballyPositioned { coords ->
                if (coords.isAttached && coords.size.width > 0 && coords.size.height > 0) {
                    val topLeft = coords.localToWindow(Offset.Zero)
                    cardWindowBoundsRef[0] = androidx.compose.ui.geometry.Rect(
                        topLeft,
                        Size(coords.size.width.toFloat(), coords.size.height.toFloat()),
                    )
                }
            }
            .graphicsLayer {
                val s = cardScaleState.value
                scaleX = s
                scaleY = s
            }
            .clip(cardShape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .let { base ->
                if (selectionMode && isSelected) {
                    base.border(2.dp, MaterialTheme.colorScheme.primary, cardShape)
                } else base
            }
            .let { base ->
                if (onLongClick != null) {
                    base.combinedClickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = handleCardClick,
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onLongClick()
                        },
                    )
                } else {
                    base.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = handleCardClick,
                    )
                }
            },
    ) {
        val (langBadge, isChineseLang) = remember(summary.gid, summary.language, summary.tags, summary.title, summary.titleJpn, isCompact) {
            resolveGalleryLanguageBadge(summary, compact = isCompact)
        }

        val topLeftBadgeText = when {
            isUltraDense -> null
            isCompact -> when {
                hasProgress -> "P$clampedProgress"
                summary.pages > 0 -> "${summary.pages}P"
                isDownloaded -> "离线"
                else -> null
            }
            else -> when {
                hasProgress -> "P$clampedProgress/${summary.pages}"
                isDownloaded && summary.pages > 0 -> "离线 · ${summary.pages}P"
                isDownloaded -> "离线"
                summary.pages > 0 -> "${summary.pages}P"
                else -> null
            }
        }

        EhAsyncBitmapImage(
            engine = engine,
            url = summary.coverUrl,
            contentDescription = summary.title,
            modifier = Modifier.fillMaxSize(),
            allowTapRetry = false,
        )

        // 5-stop non-linear ease-in bottom scrim (middle/top cover 100% unobstructed)
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(PosterBottomScrim),
        )

        if (selectionMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) MaterialTheme.colorScheme.primary else Color(0x99000000))
                    .border(
                        width = 1.5.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.85f),
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "已选中",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        } else if (isUltraDense) {
            // Ultra-dense (5-6 cols): minimal dot + flush compact single-char language/fav indicator
            if (topLeftDotColor != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(3.dp)
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(topLeftDotColor),
                )
            }
            if (langBadge.isNotEmpty() || favColor != null) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .background(Color(0x9E000000), RoundedCornerShape(bottomStart = 4.dp))
                        .padding(horizontal = 3.5.dp, vertical = 1.5.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (langBadge.isNotEmpty()) {
                        Text(
                            text = langBadge,
                            color = if (isChineseLang) OledColors.Success else Color.White.copy(alpha = 0.94f),
                            fontSize = 8.5.sp,
                            lineHeight = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
                    if (favColor != null) {
                        Icon(
                            imageVector = Icons.Rounded.Favorite,
                            contentDescription = "已收藏",
                            tint = favColor,
                            modifier = Modifier.size(8.5.dp),
                        )
                    }
                }
            }
        } else {
            // Top-Left: Flush corner badge for Pages / Reading progress / Offline
            if (!topLeftBadgeText.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .background(
                            Color(0x94000000),
                            RoundedCornerShape(bottomEnd = if (isCompact) 5.dp else 6.dp),
                        )
                        .padding(
                            horizontal = if (isCompact) 5.dp else 6.5.dp,
                            vertical = if (isCompact) 2.5.dp else 3.dp,
                        ),
                    horizontalArrangement = Arrangement.spacedBy(3.5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (topLeftDotColor != null) {
                        Box(
                            modifier = Modifier
                                .size(if (isCompact) 4.5.dp else 5.dp)
                                .clip(CircleShape)
                                .background(topLeftDotColor),
                        )
                    }
                    Text(
                        text = topLeftBadgeText,
                        color = Color.White.copy(alpha = 0.94f),
                        fontSize = if (isCompact) 9.5.sp else 11.sp,
                        lineHeight = if (isCompact) 11.sp else 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            // Top-Right: Flush corner single-char Language badge (中/英/日/韩等) + Favorite heart
            if (langBadge.isNotEmpty() || favColor != null) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .background(
                            Color(0x9C000000),
                            RoundedCornerShape(bottomStart = if (isCompact) 5.dp else 6.dp),
                        )
                        .padding(
                            horizontal = if (isCompact) 5.dp else 6.5.dp,
                            vertical = if (isCompact) 2.5.dp else 3.dp,
                        ),
                    horizontalArrangement = Arrangement.spacedBy(3.5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (langBadge.isNotEmpty()) {
                        Text(
                            text = langBadge,
                            color = if (isChineseLang) OledColors.Success else Color.White.copy(alpha = 0.96f),
                            fontSize = if (isCompact) 9.5.sp else 11.sp,
                            lineHeight = if (isCompact) 11.sp else 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
                    if (favColor != null) {
                        Icon(
                            imageVector = Icons.Rounded.Favorite,
                            contentDescription = "已收藏",
                            tint = favColor,
                            modifier = Modifier.size(if (isCompact) 10.dp else 11.5.dp),
                        )
                    }
                }
            }
        }

        // Bottom: Density-adaptive poster typography + Uploader (ellipsis) + ★Rating (always visible)
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(
                    horizontal = when {
                        isUltraDense -> 4.dp
                        isCompact -> 6.dp
                        else -> 8.dp
                    },
                    vertical = when {
                        isUltraDense -> 4.dp
                        isCompact -> 5.dp
                        else -> 7.dp
                    },
                ),
            verticalArrangement = Arrangement.spacedBy(if (isCompact) 2.dp else 3.dp),
        ) {
            Text(
                text = summary.titleJpn.ifBlank { summary.title },
                style = TextStyle(
                    color = Color.White,
                    fontSize = when {
                        isUltraDense -> 9.5.sp
                        isCompact -> 11.sp
                        else -> 13.sp
                    },
                    lineHeight = when {
                        isUltraDense -> 12.sp
                        isCompact -> 13.5.sp
                        else -> 16.sp
                    },
                    fontWeight = FontWeight.SemiBold,
                    shadow = PosterTextShadow,
                ),
                maxLines = if (isUltraDense) 1 else 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!isUltraDense) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(if (isCompact) 4.dp else 5.dp)
                            .clip(CircleShape)
                            .background(categoryColor),
                    )
                    Text(
                        text = bottomMetaLine,
                        modifier = Modifier.weight(1f),
                        style = TextStyle(
                            color = Color.White.copy(alpha = 0.84f),
                            fontSize = if (isCompact) 9.5.sp else 11.sp,
                            lineHeight = if (isCompact) 12.sp else 14.sp,
                            fontWeight = FontWeight.Medium,
                            shadow = PosterTextShadow,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (summary.rating > 0f) {
                        Text(
                            text = "★%.1f".format(summary.rating),
                            style = TextStyle(
                                color = Color(0xFFFFD54F),
                                fontSize = if (isCompact) 9.sp else 10.5.sp,
                                lineHeight = if (isCompact) 12.sp else 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                shadow = PosterTextShadow,
                            ),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}
