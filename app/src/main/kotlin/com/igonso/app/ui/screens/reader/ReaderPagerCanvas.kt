package com.igonso.app.ui.screens.reader

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.igonso.app.data.IgonsoEngine
import com.igonso.app.data.NormalizedCropRect
import com.igonso.app.ui.theme.OledColors
import com.igonso.app.ui.viewmodel.ReaderPageState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun PagerPageCanvas(
    gid: Long,
    engine: IgonsoEngine,
    pageState: ReaderPageState,
    isFocused: Boolean,
    tapToTurn: Boolean,
    autoCropMargins: Boolean,
    onPinchStateChanged: (Boolean) -> Unit,
    onTapLeft: () -> Unit,
    onTapRight: () -> Unit,
    onTapCenter: () -> Unit,
    onLongPress: () -> Unit,
    onRetryNl: () -> Unit,
    isLoggedIn: Boolean,
    onOpenLogin: () -> Unit,
) {
    val density = LocalDensity.current
    val animScope = rememberCoroutineScope()
    val scaleAnim = remember(gid, pageState.pageIndex) { Animatable(1f) }
    val offsetXAnim = remember(gid, pageState.pageIndex) { Animatable(0f) }
    val offsetYAnim = remember(gid, pageState.pageIndex) { Animatable(0f) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    val media = pageState.media

    val activeCrop by produceState<NormalizedCropRect?>(
        initialValue = if (autoCropMargins) media?.cropBounds else null,
        key1 = media?.file?.absolutePath,
        key2 = autoCropMargins,
    ) {
        if (!autoCropMargins || media == null) {
            value = null
            return@produceState
        }
        value = media.cropBounds ?: engine.computeCropBoundsForFile(media.file)
    }

    val cropBoostScale = remember(activeCrop) {
        val c = activeCrop?.takeIf { it.hasTrim } ?: return@remember 1f
        (1f / maxOf(c.widthFraction, c.heightFraction)).coerceIn(1f, 1.32f)
    }
    val cropShiftXFrac = remember(activeCrop) {
        val c = activeCrop?.takeIf { it.hasTrim } ?: return@remember 0f
        0.5f - (c.left + c.right) / 2f
    }
    val cropShiftYFrac = remember(activeCrop) {
        val c = activeCrop?.takeIf { it.hasTrim } ?: return@remember 0f
        0.5f - (c.top + c.bottom) / 2f
    }

    val scale = scaleAnim.value
    val offset = Offset(offsetXAnim.value, offsetYAnim.value)

    fun maxBounds(targetScale: Float): Pair<Float, Float> {
        if (targetScale <= 1.02f || viewportSize.width <= 0 || viewportSize.height <= 0) return 0f to 0f
        val vw = viewportSize.width.toFloat()
        val vh = viewportSize.height.toFloat()
        val srcW = (media?.sourceWidth ?: viewportSize.width).coerceAtLeast(1).toFloat()
        val srcH = (media?.sourceHeight ?: viewportSize.height).coerceAtLeast(1).toFloat()
        val fitScale = minOf(vw / srcW, vh / srcH)
        val baseW = srcW * fitScale
        val baseH = srcH * fitScale
        val maxX = ((baseW * targetScale - vw) / 2f).coerceAtLeast(0f)
        val maxY = ((baseH * targetScale - vh) / 2f).coerceAtLeast(0f)
        return maxX to maxY
    }

    fun clampOffset(raw: Offset, targetScale: Float): Offset {
        val (maxX, maxY) = maxBounds(targetScale)
        return Offset(raw.x.coerceIn(-maxX, maxX), raw.y.coerceIn(-maxY, maxY))
    }

    // Reset zoom cleanly when swiping away from this page
    LaunchedEffect(isFocused) {
        if (!isFocused && scaleAnim.value > 1f) {
            scaleAnim.snapTo(1f)
            offsetXAnim.snapTo(0f)
            offsetYAnim.snapTo(0f)
            onPinchStateChanged(false)
        }
    }

    // Re-clamp pan offset whenever viewport rotates or resizes
    LaunchedEffect(viewportSize) {
        if (scaleAnim.value > 1.02f) {
            val clamped = clampOffset(Offset(offsetXAnim.value, offsetYAnim.value), scaleAnim.value)
            offsetXAnim.snapTo(clamped.x)
            offsetYAnim.snapTo(clamped.y)
        }
    }

    // Flicker-free HD Region Overlay routed through engine's ref-counted decoder pool + LRU tile cache
    var lastHdTile by remember(gid, pageState.pageIndex, media?.file?.absolutePath) {
        mutableStateOf<ZoomedTilePayload?>(null)
    }
    LaunchedEffect(media?.file?.absolutePath, scale, offset, viewportSize) {
        if (media == null || !media.supportsRegionTiling || scale < 1.8f || viewportSize.width <= 0 || viewportSize.height <= 0) {
            lastHdTile = null
            return@LaunchedEffect
        }
        val targetScale = scale
        val targetOffset = offset
        delay(120L)
        val decoded = decodeZoomedViewportRegion(
            engine = engine,
            file = media.file,
            srcW = media.sourceWidth,
            srcH = media.sourceHeight,
            viewW = viewportSize.width.toFloat(),
            viewH = viewportSize.height.toFloat(),
            scale = targetScale,
            offset = targetOffset,
        )
        if (decoded != null) {
            lastHdTile = decoded
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { viewportSize = it }
            .pointerInput(gid, pageState.pageIndex, media?.sourceWidth, media?.sourceHeight) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var hadMultiTouch = false
                    try {
                        do {
                            val event = awaitPointerEvent()
                            val pressedCount = event.changes.count { it.pressed }
                            if (pressedCount >= 2) {
                                if (!hadMultiTouch) {
                                    hadMultiTouch = true
                                    onPinchStateChanged(true)
                                }
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = true)
                                val prevScale = scaleAnim.value
                                val nextScale = (prevScale * zoomChange).coerceIn(1f, 5f)
                                val scaleRatio = nextScale / prevScale.coerceAtLeast(0.01f)
                                val cx = centroid.x - size.width / 2f
                                val cy = centroid.y - size.height / 2f
                                val adjusted = Offset(
                                    x = (offsetXAnim.value - cx) * scaleRatio + cx + panChange.x,
                                    y = (offsetYAnim.value - cy) * scaleRatio + cy + panChange.y,
                                )
                                val clamped = clampOffset(adjusted, nextScale)
                                animScope.launch {
                                    scaleAnim.snapTo(nextScale)
                                    offsetXAnim.snapTo(clamped.x)
                                    offsetYAnim.snapTo(clamped.y)
                                }
                                event.changes.forEach { it.consume() }
                            } else if (hadMultiTouch) {
                                event.changes.forEach { it.consume() }
                            } else if (pressedCount == 1 && scaleAnim.value > 1.02f) {
                                val panChange = event.calculatePan()
                                if (panChange != Offset.Zero) {
                                    val curX = offsetXAnim.value
                                    val curY = offsetYAnim.value
                                    val (maxX, _) = maxBounds(scaleAnim.value)
                                    val horizontalSwipe = abs(panChange.x) > abs(panChange.y) * 1.15f
                                    val atLeftEdge = panChange.x > 0f && curX >= maxX - 1.5f
                                    val atRightEdge = panChange.x < 0f && curX <= -maxX + 1.5f
                                    if (horizontalSwipe && (atLeftEdge || atRightEdge)) {
                                        // Do not consume -> HorizontalPager takes over natively
                                    } else {
                                        val next = clampOffset(Offset(curX + panChange.x, curY + panChange.y), scaleAnim.value)
                                        animScope.launch {
                                            offsetXAnim.snapTo(next.x)
                                            offsetYAnim.snapTo(next.y)
                                        }
                                        event.changes.forEach { if (it.pressed) it.consume() }
                                    }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    } finally {
                        if (hadMultiTouch) onPinchStateChanged(false)
                    }
                }
            }
            .pointerInput(gid, pageState.pageIndex, tapToTurn, media?.sourceWidth, media?.sourceHeight) {
                detectTapGestures(
                    onDoubleTap = { tap ->
                        val animSpec = tween<Float>(durationMillis = 220, easing = FastOutSlowInEasing)
                        if (scaleAnim.value > 1.2f) {
                            animScope.launch {
                                launch { scaleAnim.animateTo(1f, animSpec) }
                                launch { offsetXAnim.animateTo(0f, animSpec) }
                                launch { offsetYAnim.animateTo(0f, animSpec) }
                            }
                        } else {
                            val targetScale = 2.5f
                            val centered = Offset(
                                x = (size.width / 2f - tap.x) * (targetScale - 1f),
                                y = (size.height / 2f - tap.y) * (targetScale - 1f),
                            )
                            val clamped = clampOffset(centered, targetScale)
                            animScope.launch {
                                launch { scaleAnim.animateTo(targetScale, animSpec) }
                                launch { offsetXAnim.animateTo(clamped.x, animSpec) }
                                launch { offsetYAnim.animateTo(clamped.y, animSpec) }
                            }
                        }
                    },
                    onLongPress = { onLongPress() },
                    onTap = { tap ->
                        if (scaleAnim.value > 1.15f || !tapToTurn) {
                            onTapCenter()
                            return@detectTapGestures
                        }
                        val width = size.width.toFloat()
                        when {
                            tap.x < width * 0.28f -> onTapLeft()
                            tap.x > width * 0.72f -> onTapRight()
                            else -> onTapCenter()
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        when {
            media?.animatedDrawable != null -> {
                AnimatedPageView(
                    drawable = media.animatedDrawable,
                    isFocused = isFocused,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale,
                            translationX = offset.x,
                            translationY = offset.y,
                        ),
                )
            }
            pageState.bitmap != null -> {
                val bmp = pageState.bitmap!!
                val imgBmp = remember(bmp) { bmp.asImageBitmap() }
                val effectiveScale = scale * cropBoostScale
                val cropTx = if (viewportSize.width > 0) cropShiftXFrac * viewportSize.width * effectiveScale else 0f
                val cropTy = if (viewportSize.height > 0) cropShiftYFrac * viewportSize.height * effectiveScale else 0f
                Image(
                    bitmap = imgBmp,
                    contentDescription = "Page ${pageState.pageIndex}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(
                            scaleX = effectiveScale,
                            scaleY = effectiveScale,
                            translationX = offset.x + cropTx,
                            translationY = offset.y + cropTy,
                        ),
                )
                val activeHd = lastHdTile?.takeIf { !it.bitmap.isRecycled }
                if (activeHd != null && scale >= 1.6f && viewportSize.width > 0 && viewportSize.height > 0) {
                    val vw = viewportSize.width.toFloat()
                    val vh = viewportSize.height.toFloat()
                    val fitScale = minOf(vw / activeHd.srcW.toFloat(), vh / activeHd.srcH.toFloat())
                    val drawnW = activeHd.srcW * fitScale * effectiveScale
                    val drawnH = activeHd.srcH * fitScale * effectiveScale
                    val imgLeft = (vw - drawnW) / 2f + offset.x + cropTx
                    val imgTop = (vh - drawnH) / 2f + offset.y + cropTy
                    val dstLeft = imgLeft + (activeHd.srcLeft.toFloat() / activeHd.srcW.toFloat()) * drawnW
                    val dstTop = imgTop + (activeHd.srcTop.toFloat() / activeHd.srcH.toFloat()) * drawnH
                    val dstW = ((activeHd.srcRight - activeHd.srcLeft).toFloat() / activeHd.srcW.toFloat() * drawnW).coerceAtLeast(1f)
                    val dstH = ((activeHd.srcBottom - activeHd.srcTop).toFloat() / activeHd.srcH.toFloat() * drawnH).coerceAtLeast(1f)
                    val hdImg = remember(activeHd.bitmap) { activeHd.bitmap.asImageBitmap() }
                    Image(
                        bitmap = hdImg,
                        contentDescription = "Page ${pageState.pageIndex} HD",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .offset { IntOffset(dstLeft.roundToInt(), dstTop.roundToInt()) }
                            .size(
                                width = with(density) { dstW.toDp() },
                                height = with(density) { dstH.toDp() },
                            ),
                    )
                }
            }
            pageState.error.isNotBlank() -> {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(pageState.error, color = OledColors.Danger, fontSize = 13.sp)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = onRetryNl) {
                        Text("强制 ?nl= 换 H@H 节点重试")
                    }
                    if (!isLoggedIn) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = onOpenLogin) {
                            Text("登录 E 站账号开启官方 H@H 优化", fontSize = 12.sp)
                        }
                    }
                }
            }
            pageState.isLoading -> {
                val ph = pageState.placeholderSprite?.takeIf { !it.isRecycled }
                if (ph != null) {
                    val phImg = remember(ph) { ph.asImageBitmap() }
                    Image(
                        bitmap = phImg,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .blur(6.dp)
                            .alpha(0.55f),
                    )
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color.Black.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, OledColors.Hairline),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                    ) {
                        CircularProgressIndicator(strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = pageState.statusText.ifBlank { "正在加载第 ${pageState.pageIndex} 页..." },
                            color = Color.White.copy(alpha = 0.88f),
                            fontSize = 12.sp,
                        )
                    }
                }
            }
            else -> {
                val ph = pageState.placeholderSprite?.takeIf { !it.isRecycled }
                if (ph != null) {
                    val phImg = remember(ph) { ph.asImageBitmap() }
                    Image(
                        bitmap = phImg,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .blur(6.dp)
                            .alpha(0.45f),
                    )
                }
                OutlinedButton(onClick = onRetryNl) {
                    Text("点击加载第 ${pageState.pageIndex} 页", fontSize = 12.sp)
                }
            }
        }
    }
}

/** Side-by-side Double-Page Spread canvas with smooth pinch/double-tap zoom, edge handoff, and per-side long-press! */
@Composable
internal fun DoublePageSpreadCanvas(
    gid: Long,
    engine: IgonsoEngine,
    leftState: ReaderPageState,
    rightState: ReaderPageState,
    isFocused: Boolean,
    tapToTurn: Boolean,
    autoCropMargins: Boolean,
    onPinchStateChanged: (Boolean) -> Unit,
    onTapLeft: () -> Unit,
    onTapRight: () -> Unit,
    onTapCenter: () -> Unit,
    onLongPressPage: (Int) -> Unit,
    onRetryNl: (Int) -> Unit,
) {
    val animScope = rememberCoroutineScope()
    val scaleAnim = remember(gid, leftState.pageIndex, rightState.pageIndex) { Animatable(1f) }
    val offsetXAnim = remember(gid, leftState.pageIndex, rightState.pageIndex) { Animatable(0f) }
    val offsetYAnim = remember(gid, leftState.pageIndex, rightState.pageIndex) { Animatable(0f) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    fun clampSpread(raw: Offset, s: Float): Offset {
        if (s <= 1.02f || viewportSize.width <= 0 || viewportSize.height <= 0) return Offset.Zero
        val maxX = (viewportSize.width * (s - 1f) / 2f).coerceAtLeast(0f)
        val maxY = (viewportSize.height * (s - 1f) / 2f).coerceAtLeast(0f)
        return Offset(raw.x.coerceIn(-maxX, maxX), raw.y.coerceIn(-maxY, maxY))
    }

    LaunchedEffect(isFocused) {
        if (!isFocused && scaleAnim.value > 1f) {
            scaleAnim.snapTo(1f)
            offsetXAnim.snapTo(0f)
            offsetYAnim.snapTo(0f)
            onPinchStateChanged(false)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { viewportSize = it }
            .pointerInput(gid, leftState.pageIndex, rightState.pageIndex) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var hadMulti = false
                    try {
                        do {
                            val event = awaitPointerEvent()
                            val count = event.changes.count { it.pressed }
                            if (count >= 2) {
                                if (!hadMulti) {
                                    hadMulti = true
                                    onPinchStateChanged(true)
                                }
                                val nextScale = (scaleAnim.value * event.calculateZoom()).coerceIn(1f, 4f)
                                val pan = event.calculatePan()
                                val clamped = clampSpread(Offset(offsetXAnim.value + pan.x, offsetYAnim.value + pan.y), nextScale)
                                animScope.launch {
                                    scaleAnim.snapTo(nextScale)
                                    offsetXAnim.snapTo(clamped.x)
                                    offsetYAnim.snapTo(clamped.y)
                                }
                                event.changes.forEach { it.consume() }
                            } else if (hadMulti) {
                                event.changes.forEach { it.consume() }
                            } else if (count == 1 && scaleAnim.value > 1.02f) {
                                val pan = event.calculatePan()
                                val maxX = (size.width * (scaleAnim.value - 1f) / 2f).coerceAtLeast(0f)
                                val horiz = abs(pan.x) > abs(pan.y) * 1.15f
                                val atEdge = (pan.x > 0f && offsetXAnim.value >= maxX - 1.5f) ||
                                    (pan.x < 0f && offsetXAnim.value <= -maxX + 1.5f)
                                if (!(horiz && atEdge)) {
                                    val clamped = clampSpread(Offset(offsetXAnim.value + pan.x, offsetYAnim.value + pan.y), scaleAnim.value)
                                    animScope.launch {
                                        offsetXAnim.snapTo(clamped.x)
                                        offsetYAnim.snapTo(clamped.y)
                                    }
                                    event.changes.forEach { if (it.pressed) it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    } finally {
                        if (hadMulti) onPinchStateChanged(false)
                    }
                }
            }
            .pointerInput(gid, leftState.pageIndex, rightState.pageIndex, tapToTurn) {
                detectTapGestures(
                    onDoubleTap = { tap ->
                        val spec = tween<Float>(220, easing = FastOutSlowInEasing)
                        if (scaleAnim.value > 1.2f) {
                            animScope.launch {
                                launch { scaleAnim.animateTo(1f, spec) }
                                launch { offsetXAnim.animateTo(0f, spec) }
                                launch { offsetYAnim.animateTo(0f, spec) }
                            }
                        } else {
                            val target = 2.2f
                            val clamped = clampSpread(
                                Offset((size.width / 2f - tap.x) * (target - 1f), (size.height / 2f - tap.y) * (target - 1f)),
                                target,
                            )
                            animScope.launch {
                                launch { scaleAnim.animateTo(target, spec) }
                                launch { offsetXAnim.animateTo(clamped.x, spec) }
                                launch { offsetYAnim.animateTo(clamped.y, spec) }
                            }
                        }
                    },
                    onLongPress = { pos ->
                        onLongPressPage(if (pos.x < size.width / 2f) leftState.pageIndex else rightState.pageIndex)
                    },
                    onTap = { tap ->
                        if (scaleAnim.value > 1.15f || !tapToTurn) {
                            onTapCenter()
                            return@detectTapGestures
                        }
                        when {
                            tap.x < size.width * 0.28f -> onTapLeft()
                            tap.x > size.width * 0.72f -> onTapRight()
                            else -> onTapCenter()
                        }
                    },
                )
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scaleAnim.value,
                    scaleY = scaleAnim.value,
                    translationX = offsetXAnim.value,
                    translationY = offsetYAnim.value,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SpreadHalfPane(
                engine = engine,
                pageState = leftState,
                isFocused = isFocused,
                autoCropMargins = autoCropMargins,
                alignment = Alignment.CenterEnd,
                onRetryNl = { onRetryNl(leftState.pageIndex) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            SpreadHalfPane(
                engine = engine,
                pageState = rightState,
                isFocused = isFocused,
                autoCropMargins = autoCropMargins,
                alignment = Alignment.CenterStart,
                onRetryNl = { onRetryNl(rightState.pageIndex) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun SpreadHalfPane(
    engine: IgonsoEngine,
    pageState: ReaderPageState,
    isFocused: Boolean,
    autoCropMargins: Boolean,
    alignment: Alignment,
    onRetryNl: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val media = pageState.media
    val activeCrop by produceState<NormalizedCropRect?>(
        initialValue = if (autoCropMargins) media?.cropBounds else null,
        key1 = media?.file?.absolutePath,
        key2 = autoCropMargins,
    ) {
        if (!autoCropMargins || media == null) {
            value = null
            return@produceState
        }
        value = media.cropBounds ?: engine.computeCropBoundsForFile(media.file)
    }
    val cropBoost = remember(activeCrop) {
        val c = activeCrop?.takeIf { it.hasTrim } ?: return@remember 1f
        (1f / maxOf(c.widthFraction, c.heightFraction)).coerceIn(1f, 1.28f)
    }

    Box(modifier = modifier.clipToBounds(), contentAlignment = alignment) {
        when {
            media?.animatedDrawable != null -> AnimatedPageView(
                drawable = media.animatedDrawable,
                isFocused = isFocused,
                modifier = Modifier.fillMaxSize(),
            )
            pageState.bitmap != null -> {
                val imgBmp = remember(pageState.bitmap) { pageState.bitmap!!.asImageBitmap() }
                Image(
                    bitmap = imgBmp,
                    contentDescription = "Page ${pageState.pageIndex}",
                    contentScale = ContentScale.Fit,
                    alignment = alignment,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(scaleX = cropBoost, scaleY = cropBoost),
                )
            }
            pageState.error.isNotBlank() -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.align(Alignment.Center).padding(10.dp),
            ) {
                Text("P${pageState.pageIndex}: 失败", color = OledColors.Danger, fontSize = 11.sp)
                Spacer(Modifier.height(6.dp))
                OutlinedButton(onClick = onRetryNl) { Text("重拉", fontSize = 11.sp) }
            }
            else -> CircularProgressIndicator(
                strokeWidth = 2.dp,
                modifier = Modifier.align(Alignment.Center).size(22.dp),
            )
        }
    }
}
