package com.igonso.app.ui.interaction

import android.animation.ValueAnimator
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.OverscrollFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Respects system "Remove Animations" / Animator Duration Scale = 0 accessibility setting. */
fun motionEnabled(): Boolean =
    Build.VERSION.SDK_INT < 26 || runCatching { ValueAnimator.areAnimatorsEnabled() }.getOrDefault(true)

/** Stable non-recomposition reader indicating whether the enclosing gallery grid is currently flinging/scrolling. */
val LocalGridScrolling = staticCompositionLocalOf<() -> Boolean> { { false } }

// ---------------------------------------------------------------------------
// 1. V3 Tactile Press Feedback (0.96 spring micro-scale, draw-phase only)
// ---------------------------------------------------------------------------

internal const val PressScale = 0.96f
private val PressInSpring = spring<Float>(dampingRatio = 0.94f, stiffness = 780f)
private val PressOutSpring = spring<Float>(dampingRatio = 0.64f, stiffness = 520f)

/**
 * Wraps the standard Material ripple indication so every `clickable` / `combinedClickable`
 * across Igonso gains unified V3 tactile spring micro-scale (`1.0 -> 0.96`) without changing layout bounds.
 */
class PressFeedbackIndication(
    private val ripple: IndicationNodeFactory,
) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): Modifier.Node =
        object : DelegatingNode(), DrawModifierNode {
            private val scaleAnim = Animatable(1f)

            init {
                delegate(ripple.create(interactionSource))
            }

            override fun onAttach() {
                coroutineScope.launch {
                    scaleAnim.snapTo(1f)
                    interactionSource.interactions
                        .filter {
                            it is PressInteraction.Press ||
                                it is PressInteraction.Release ||
                                it is PressInteraction.Cancel
                        }
                        .collectLatest { interaction ->
                            when (interaction) {
                                is PressInteraction.Press -> if (motionEnabled()) {
                                    scaleAnim.animateTo(PressScale, PressInSpring)
                                } else {
                                    scaleAnim.snapTo(1f)
                                }
                                is PressInteraction.Release,
                                is PressInteraction.Cancel,
                                -> if (motionEnabled()) {
                                    scaleAnim.animateTo(1f, PressOutSpring)
                                } else {
                                    scaleAnim.snapTo(1f)
                                }
                            }
                        }
                }
            }

            override fun ContentDrawScope.draw() {
                scale(scaleAnim.value) {
                    this@draw.drawContent()
                }
            }
        }

    override fun equals(other: Any?): Boolean =
        other is PressFeedbackIndication && ripple == other.ripple

    override fun hashCode(): Int = ripple.hashCode()
}

@Composable
fun Modifier.pressFeedback(source: InteractionSource): Modifier {
    val pressed by source.collectIsPressedAsState()
    val enabled = motionEnabled()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) PressScale else 1f,
        animationSpec = if (pressed) PressInSpring else PressOutSpring,
        label = "igonso-press-scale",
    )
    val pressAlpha by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.88f else 1f,
        animationSpec = if (pressed) PressInSpring else PressOutSpring,
        label = "igonso-press-alpha",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
        alpha = pressAlpha
    }
}

// ---------------------------------------------------------------------------
// 2. Scroll Edge Overscroll Haptic Feedback (CLOCK_TICK once per stretch)
// ---------------------------------------------------------------------------

internal class ScrollEdgeTracker {
    private var edge = 0

    fun collision(remaining: Float, visible: Boolean, userDriven: Boolean): Boolean {
        if (!visible) {
            edge = 0
            return false
        }
        if (!userDriven) return false
        val next = when {
            remaining > 0.5f -> 1
            remaining < -0.5f -> -1
            else -> 0
        }
        if (next == 0 || next == edge) return false
        edge = next
        return true
    }

    fun released() {
        edge = 0
    }
}

internal class HapticOverscrollEffect(
    private val delegate: OverscrollEffect,
    private val feedback: () -> Unit,
) : OverscrollEffect {
    private val tracker = ScrollEdgeTracker()
    private var userCycle = false

    override val node get() = delegate.node
    override val isInProgress get() = delegate.isInProgress

    override fun applyToScroll(
        delta: Offset,
        source: NestedScrollSource,
        performScroll: (Offset) -> Offset,
    ): Offset {
        if (!delegate.isInProgress) tracker.released()
        if (source == NestedScrollSource.UserInput) userCycle = true
        var remaining = Offset.Zero
        val result = delegate.applyToScroll(delta, source) { available ->
            performScroll(available).also { remaining = available - it }
        }
        if (tracker.collision(
                remaining = remaining.y,
                visible = delegate.isInProgress || node.node.isAttached,
                userDriven = source == NestedScrollSource.UserInput,
            )
        ) {
            feedback()
        }
        return result
    }

    override suspend fun applyToFling(
        velocity: Velocity,
        performFling: suspend (Velocity) -> Velocity,
    ) {
        var remaining = Velocity.Zero
        try {
            delegate.applyToFling(velocity) { available ->
                performFling(available).also { remaining = available - it }
            }
            if (tracker.collision(
                    remaining = remaining.y,
                    visible = delegate.isInProgress || node.node.isAttached,
                    userDriven = userCycle,
                )
            ) {
                feedback()
            }
        } finally {
            userCycle = false
        }
    }
}

private data class HapticOverscrollFactory(
    val delegate: OverscrollFactory,
    val feedback: () -> Unit,
) : OverscrollFactory {
    override fun createOverscrollEffect(): OverscrollEffect =
        HapticOverscrollEffect(delegate.createOverscrollEffect(), feedback)
}

@Composable
fun ProvideScrollEdgeFeedback(
    feedback: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val platform = LocalOverscrollFactory.current
    val view = LocalView.current
    val latest by rememberUpdatedState(feedback)
    val factory = remember(platform, view) {
        if (platform == null || platform is HapticOverscrollFactory) {
            platform
        } else {
            HapticOverscrollFactory(platform) {
                val custom = latest
                if (custom != null) {
                    custom.invoke()
                } else {
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                }
            }
        }
    }
    CompositionLocalProvider(LocalOverscrollFactory provides factory, content = content)
}

// ---------------------------------------------------------------------------
// 3. 1:1 Pixel Scroll-Linked Top/Bottom Bar Chrome State (Safari / Hitonsee)
// ---------------------------------------------------------------------------

@Stable
class ScrollLinkedChromeState(
    private val scope: CoroutineScope,
) {
    /** `0f` = fully expanded & visible; `1f` = fully collapsed off-screen. */
    var collapseFraction by mutableFloatStateOf(0f)
        private set

    private var settleJob: Job? = null

    val isMostlyVisible: Boolean
        get() = collapseFraction < 0.55f

    /**
     * Feeds raw vertical scroll pixel delta:
     * - `availableY < 0` (scrolling down into content) pushes [collapseFraction] toward `1f`.
     * - `availableY > 0` (scrolling back up) pulls [collapseFraction] toward `0f`.
     */
    fun onScrollDelta(
        availableY: Float,
        travelPx: Float,
        allowCollapse: Boolean,
    ) {
        if (travelPx <= 0f || abs(availableY) < 0.25f) return
        settleJob?.cancel()
        settleJob = null
        if (!allowCollapse) {
            if (availableY > 0f || collapseFraction > 0f) {
                collapseFraction = (collapseFraction - availableY / travelPx).coerceIn(0f, 1f)
            }
            return
        }
        collapseFraction = (collapseFraction - availableY / travelPx).coerceIn(0f, 1f)
    }

    fun settle(forceReveal: Boolean = false, animate: Boolean = true) {
        val target = if (forceReveal || collapseFraction < 0.45f) 0f else 1f
        if (abs(collapseFraction - target) < 0.004f) {
            settleJob?.cancel()
            settleJob = null
            collapseFraction = target
            return
        }
        settleJob?.cancel()
        if (!animate || !motionEnabled()) {
            collapseFraction = target
            return
        }
        val start = collapseFraction
        settleJob = scope.launch {
            val anim = Animatable(start)
            anim.animateTo(
                targetValue = target,
                animationSpec = spring(dampingRatio = 0.88f, stiffness = 520f),
            ) {
                collapseFraction = value
            }
            collapseFraction = target
        }
    }

    fun reveal(animate: Boolean = true) {
        settle(forceReveal = true, animate = animate)
    }

    fun dispose() {
        settleJob?.cancel()
        settleJob = null
    }
}

/** Connects any vertical LazyGrid/LazyColumn directly to [ScrollLinkedChromeState] with zero recomposition. */
@Composable
fun rememberScrollLinkedChromeConnection(
    chromeState: ScrollLinkedChromeState?,
    travelPx: Float,
    canCollapse: () -> Boolean,
): NestedScrollConnection {
    val latestTravelPx by rememberUpdatedState(travelPx)
    val latestCanCollapse by rememberUpdatedState(canCollapse)
    return remember(chromeState) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val state = chromeState ?: return Offset.Zero
                if (source != NestedScrollSource.UserInput && source != NestedScrollSource.SideEffect) {
                    return Offset.Zero
                }
                if (abs(available.y) > abs(available.x) * 0.6f) {
                    state.onScrollDelta(
                        availableY = available.y,
                        travelPx = latestTravelPx.coerceAtLeast(1f),
                        allowCollapse = latestCanCollapse(),
                    )
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                chromeState?.settle(forceReveal = !latestCanCollapse())
                return Velocity.Zero
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 4. Hierarchical Spring Parallax Navigation Motion (Hitonsee v1.4.0)
// ---------------------------------------------------------------------------

object IgonsoNavigationMotion {
    const val HierarchicalSpringStiffness = 560f
    const val HierarchicalSpringDampingRatio = 0.88f
    const val BackgroundParallaxFraction = 0.26f
    const val BackgroundDepthScale = 0.955f
    const val BackgroundDimAlpha = 0.48f

    val HierarchicalSpring: FiniteAnimationSpec<IntOffset> = spring(
        stiffness = HierarchicalSpringStiffness,
        dampingRatio = HierarchicalSpringDampingRatio,
    )

    private val DepthFloatSpring: FiniteAnimationSpec<Float> = spring(
        stiffness = HierarchicalSpringStiffness,
        dampingRatio = HierarchicalSpringDampingRatio,
    )

    val MainTabAnimationSpec: FiniteAnimationSpec<Float> = spring(
        dampingRatio = 0.92f,
        stiffness = 460f,
    )

    fun hierarchicalEnter(): EnterTransition =
        slideInHorizontally(
            animationSpec = HierarchicalSpring,
            initialOffsetX = { fullWidth -> fullWidth },
        ) + fadeIn(
            animationSpec = tween(durationMillis = 140),
            initialAlpha = 0.92f,
        )

    fun hierarchicalExit(): ExitTransition =
        slideOutHorizontally(
            animationSpec = HierarchicalSpring,
            targetOffsetX = { fullWidth ->
                -(fullWidth * BackgroundParallaxFraction).roundToInt()
            },
        ) + scaleOut(
            animationSpec = DepthFloatSpring,
            targetScale = BackgroundDepthScale,
        ) + fadeOut(
            animationSpec = DepthFloatSpring,
            targetAlpha = BackgroundDimAlpha,
        )

    fun hierarchicalPopEnter(): EnterTransition =
        slideInHorizontally(
            animationSpec = HierarchicalSpring,
            initialOffsetX = { fullWidth ->
                -(fullWidth * BackgroundParallaxFraction).roundToInt()
            },
        ) + scaleIn(
            animationSpec = DepthFloatSpring,
            initialScale = BackgroundDepthScale,
        ) + fadeIn(
            animationSpec = DepthFloatSpring,
            initialAlpha = BackgroundDimAlpha,
        )

    fun hierarchicalPopExit(): ExitTransition =
        slideOutHorizontally(
            animationSpec = HierarchicalSpring,
            targetOffsetX = { fullWidth -> fullWidth },
        )
}

// ---------------------------------------------------------------------------
// 5. 8-Stop Nonlinear S-Curve Silk Feathered Gradients (Top / Bottom / Reader)
// ---------------------------------------------------------------------------

object SilkFeatheredGradients {
    val OpticalPureWhite = Color(0xFFF2F0EB)

    /** Top bar 8-stop nonlinear S-curve feathering: eliminates harsh black-band crease over covers. */
    fun topSilkFeather(bgColor: Color): Brush = Brush.verticalGradient(
        0.00f to bgColor,
        0.14f to bgColor.copy(alpha = 0.95f),
        0.28f to bgColor.copy(alpha = 0.84f),
        0.46f to bgColor.copy(alpha = 0.62f),
        0.64f to bgColor.copy(alpha = 0.36f),
        0.78f to bgColor.copy(alpha = 0.16f),
        0.90f to bgColor.copy(alpha = 0.04f),
        1.00f to Color.Transparent,
    )

    /** Bottom bar 8-stop mirror S-curve feathering: covers dissolve smoothly into pure #000000. */
    fun bottomSilkFeather(bgColor: Color): Brush = Brush.verticalGradient(
        0.00f to Color.Transparent,
        0.16f to bgColor.copy(alpha = 0.03f),
        0.32f to bgColor.copy(alpha = 0.11f),
        0.48f to bgColor.copy(alpha = 0.27f),
        0.64f to bgColor.copy(alpha = 0.52f),
        0.78f to bgColor.copy(alpha = 0.78f),
        0.90f to bgColor.copy(alpha = 0.94f),
        1.00f to bgColor,
    )

    /** Reader top HUD 8-stop silk feathering: readable even over bright white manga scans. */
    fun readerTopSilkFeather(): Brush = Brush.verticalGradient(
        0.00f to Color.Black.copy(alpha = 0.96f),
        0.14f to Color.Black.copy(alpha = 0.91f),
        0.28f to Color.Black.copy(alpha = 0.80f),
        0.44f to Color.Black.copy(alpha = 0.58f),
        0.60f to Color.Black.copy(alpha = 0.34f),
        0.76f to Color.Black.copy(alpha = 0.14f),
        0.88f to Color.Black.copy(alpha = 0.04f),
        1.00f to Color.Transparent,
    )

    /** Reader bottom HUD 8-stop silk feathering: smooth feathered buffer with zero gray bar crease. */
    fun readerBottomSilkFeather(): Brush = Brush.verticalGradient(
        0.00f to Color.Transparent,
        0.12f to Color.Black.copy(alpha = 0.04f),
        0.26f to Color.Black.copy(alpha = 0.14f),
        0.42f to Color.Black.copy(alpha = 0.34f),
        0.58f to Color.Black.copy(alpha = 0.60f),
        0.74f to Color.Black.copy(alpha = 0.82f),
        0.88f to Color.Black.copy(alpha = 0.93f),
        1.00f to Color.Black.copy(alpha = 0.97f),
    )
}

// ---------------------------------------------------------------------------
// 6. 1:1 Hitonsee Cover-Hero & Top-Only Pull-Down Detail Motion (Zero Crash!)
// ---------------------------------------------------------------------------

/** Exact Hitonsee CoverMotion curve & timing constants. */
object HitonseeCoverMotion {
    const val CoverEnterMillis = 250
    const val ContentDelayMillis = 105L
    const val ContentEnterMillis = 175
    const val CoverExitMillis = 220
    const val DismissThresholdFraction = 0.18f
    const val DismissFlingVelocityDpPerSec = 1200f
    val CoverEasing = CubicBezierEasing(0.16f, 0f, 0f, 1f)
}

/** Window-space bounds of the tapped gallery card, passed transiently with zero bitmap capture. */
data class DetailCoverOrigin(
    val gid: Long,
    val boundsInWindow: Rect,
)

/**
 * Plain non-state registry holding the most recently tapped card's window bounds so DetailScreen
 * can run 1:1 Hitonsee hero cover flight & return without altering navigation callback signatures
 * or triggering any recomposition during scrolling.
 */
object DetailCoverOriginRegistry {
    @Volatile
    private var pending: DetailCoverOrigin? = null
    private val activeByKey = HashMap<String, DetailCoverOrigin>()

    fun recordTap(gid: Long, boundsInWindow: Rect) {
        if (boundsInWindow.width > 1f && boundsInWindow.height > 1f) {
            pending = DetailCoverOrigin(gid, boundsInWindow)
        }
    }

    fun bindForRoute(routeKey: String, gid: Long): DetailCoverOrigin? {
        activeByKey[routeKey]?.let { return it }
        val p = pending?.takeIf { it.gid == gid } ?: return null
        pending = null
        if (activeByKey.size >= 4) {
            activeByKey.keys.firstOrNull()?.let { activeByKey.remove(it) }
        }
        activeByKey[routeKey] = p
        return p
    }

    fun peek(routeKey: String): DetailCoverOrigin? = activeByKey[routeKey]

    fun remove(routeKey: String) {
        activeByKey.remove(routeKey)
    }

    fun clear() {
        pending = null
        activeByKey.clear()
    }
}

/** Exact Hitonsee CoverPose adapted strictly for TOP-ONLY pull-down dismiss (`offset.y >= 0`). */
data class DetailDragPose(
    val scale: Float = 1f,
    val x: Float = 0f,
    val y: Float = 0f,
    val dim: Float = 1f,
) {
    fun interpolate(to: DetailDragPose, fraction: Float): DetailDragPose {
        val f = fraction.coerceIn(0f, 1f)
        fun mix(a: Float, b: Float) = a + (b - a) * f
        return DetailDragPose(
            scale = mix(scale, to.scale),
            x = mix(x, to.x),
            y = mix(y, to.y),
            dim = mix(dim, to.dim),
        )
    }
}

/**
 * Computes Hitonsee 1:1 `coverDragPose` strictly for top-edge downward pulls (`offset.y > 0f`).
 * Upward pulls at the bottom (`offset.y <= 0f`) NEVER trigger dismiss scaling so bottom gallery
 * preview loading can never accidentally dismiss the page!
 */
internal fun computeTopPullDetailPose(offset: Offset, viewportHeightPx: Float): DetailDragPose {
    if (offset.y <= 0f) {
        return DetailDragPose(scale = 1f, x = 0f, y = 0f, dim = 1f)
    }
    val fraction = (offset.y / (viewportHeightPx * 0.40f).coerceAtLeast(1f)).coerceIn(0f, 1f)
    return DetailDragPose(
        scale = 1f - 0.30f * fraction,
        x = offset.x,
        y = offset.y,
        dim = (1f - fraction * 0.85f).coerceIn(0.15f, 1f),
    )
}

internal fun shouldDismissTopPull(
    distanceY: Float,
    velocityY: Float,
    viewportHeightPx: Float,
    density: Float,
): Boolean = viewportHeightPx > 0f &&
    distanceY > 0f &&
    (
        distanceY >= viewportHeightPx * HitonseeCoverMotion.DismissThresholdFraction ||
            (velocityY > HitonseeCoverMotion.DismissFlingVelocityDpPerSec * density && distanceY >= 24f * density)
        )

internal fun lerpRect(from: Rect, to: Rect, fraction: Float): Rect {
    val f = fraction.coerceIn(0f, 1f)
    return Rect(
        left = from.left + (to.left - from.left) * f,
        top = from.top + (to.top - from.top) * f,
        right = from.right + (to.right - from.right) * f,
        bottom = from.bottom + (to.bottom - from.bottom) * f,
    )
}
