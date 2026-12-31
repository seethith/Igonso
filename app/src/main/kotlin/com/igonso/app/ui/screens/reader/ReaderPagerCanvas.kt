package com.igonso.app.ui.screens.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.igonso.app.data.IgonsoEngine
import com.igonso.app.data.NormalizedCropRect
import com.igonso.app.ui.theme.OledColors
import com.igonso.app.ui.viewmodel.ReaderPageState
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Half-page crop slice for auto-splitting wide 2-page manga spreads in portrait reading. */
enum class PageHalfSlice {
    FULL,
    LEFT,
    RIGHT,
}

/** Builds deterministic single-page slices, auto-splitting wide 2-page spreads into 2 half-pages. */
internal fun buildSplitSinglePageSlices(
    totalPages: Int,
    widePages: Set<Int>,
    isRtl: Boolean,
): List<Pair<Int, PageHalfSlice>> {
    if (totalPages <= 0) return emptyList()
    val out = ArrayList<Pair<Int, PageHalfSlice>>(totalPages + widePages.size)
    for (p in 1..totalPages) {
        if (p in widePages) {
            if (isRtl) {
                out.add(p to PageHalfSlice.RIGHT)
                out.add(p to PageHalfSlice.LEFT)
            } else {
                out.add(p to PageHalfSlice.LEFT)
                out.add(p to PageHalfSlice.RIGHT)
            }
        } else {
            out.add(p to PageHalfSlice.FULL)
        }
    }
    return out
}

/**
 * Pure single-page rendering canvas (transforms/gestures are driven uniformly by Hitonsee `readerGestures`).
 * Preserves auto-crop scanner margins, wide-spread half-page slicing, animated GIF/WebP playback, and HD region tiling.
 */
@Composable
internal fun PagerPageCanvas(
    gid: Long,
    engine: IgonsoEngine,
    pageState: ReaderPageState,
    isFocused: Boolean,
    autoCropMargins: Boolean,
    zoomState: ReaderZoomState,
    onRetryNl: () -> Unit,
    isLoggedIn: Boolean,
    onOpenLogin: () -> Unit,
    halfSlice: PageHalfSlice = PageHalfSlice.FULL,
) {
    val density = LocalDensity.current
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

    val scale = if (isFocused) zoomState.scale else 1f
    val offset = if (isFocused) zoomState.offset else androidx.compose.ui.geometry.Offset.Zero

    // Flicker-free HD Region Overlay when zoomed >= 1.8x (includes auto-crop scale & shift!)
    var lastHdTile by remember(gid, pageState.pageIndex, media?.file?.absolutePath) {
        mutableStateOf<ZoomedTilePayload?>(null)
    }
    LaunchedEffect(
        isFocused,
        media?.file?.absolutePath,
        scale,
        offset,
        viewportSize,
        cropBoostScale,
        cropShiftXFrac,
        cropShiftYFrac,
    ) {
        if (!isFocused || media == null || !media.supportsRegionTiling || scale < 1.8f ||
            viewportSize.width <= 0 || viewportSize.height <= 0
        ) {
            lastHdTile = null
            return@LaunchedEffect
        }
        val targetScale = scale
        val targetOffset = offset
        val cropTx = cropShiftXFrac * viewportSize.width * cropBoostScale
        val cropTy = cropShiftYFrac * viewportSize.height * cropBoostScale
        val effectiveScale = targetScale * cropBoostScale
        val effectiveOffset = androidx.compose.ui.geometry.Offset(
            x = targetOffset.x + cropTx * targetScale,
            y = targetOffset.y + cropTy * targetScale,
        )
        delay(120L)
        val decoded = decodeZoomedViewportRegion(
            engine = engine,
            file = media.file,
            srcW = media.sourceWidth,
            srcH = media.sourceHeight,
            viewW = viewportSize.width.toFloat(),
            viewH = viewportSize.height.toFloat(),
            scale = effectiveScale,
            offset = effectiveOffset,
        )
        if (decoded != null) {
            lastHdTile = decoded
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { viewportSize = it },
        contentAlignment = Alignment.Center,
    ) {
        when {
            media?.animatedDrawable != null -> {
                AnimatedPageView(
                    drawable = media.animatedDrawable,
                    isFocused = isFocused,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            pageState.bitmap != null -> {
                val bmp = pageState.bitmap!!
                val imgBmp = remember(bmp) { bmp.asImageBitmap() }
                if (halfSlice != PageHalfSlice.FULL && imgBmp.width > 2 && imgBmp.height > 2) {
                    val halfW = imgBmp.width / 2
                    val srcOffset = if (halfSlice == PageHalfSlice.LEFT) IntOffset(0, 0) else IntOffset(halfW, 0)
                    val srcSize = if (halfSlice == PageHalfSlice.LEFT) {
                        IntSize(halfW, imgBmp.height)
                    } else {
                        IntSize((imgBmp.width - halfW).coerceAtLeast(1), imgBmp.height)
                    }
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val vw = size.width
                        val vh = size.height
                        if (vw > 0f && vh > 0f) {
                            val fitScale = minOf(vw / srcSize.width.toFloat(), vh / srcSize.height.toFloat())
                            val dstW = (srcSize.width * fitScale).roundToInt().coerceAtLeast(1)
                            val dstH = (srcSize.height * fitScale).roundToInt().coerceAtLeast(1)
                            val dstX = ((vw - dstW) / 2f).roundToInt()
                            val dstY = ((vh - dstH) / 2f).roundToInt()
                            drawImage(
                                image = imgBmp,
                                srcOffset = srcOffset,
                                srcSize = srcSize,
                                dstOffset = IntOffset(dstX, dstY),
                                dstSize = IntSize(dstW, dstH),
                                filterQuality = FilterQuality.High,
                            )
                        }
                    }
                } else {
                    val cropTx = if (viewportSize.width > 0) cropShiftXFrac * viewportSize.width * cropBoostScale else 0f
                    val cropTy = if (viewportSize.height > 0) cropShiftYFrac * viewportSize.height * cropBoostScale else 0f
                    Image(
                        bitmap = imgBmp,
                        contentDescription = "Page ${pageState.pageIndex}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = cropBoostScale,
                                scaleY = cropBoostScale,
                                translationX = cropTx,
                                translationY = cropTy,
                            ),
                    )
                    val activeHd = lastHdTile?.takeIf { !it.bitmap.isRecycled }
                    if (isFocused && activeHd != null && scale >= 1.8f && viewportSize.width > 0 && viewportSize.height > 0) {
                        val vw = viewportSize.width.toFloat()
                        val vh = viewportSize.height.toFloat()
                        val fitScale = minOf(vw / activeHd.srcW.toFloat(), vh / activeHd.srcH.toFloat())
                        val drawnW = activeHd.srcW * fitScale * cropBoostScale
                        val drawnH = activeHd.srcH * fitScale * cropBoostScale
                        val imgLeft = (vw - drawnW) / 2f + cropTx
                        val imgTop = (vh - drawnH) / 2f + cropTy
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
            }
            pageState.error.isNotBlank() -> {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = OledColors.Surface,
                    modifier = Modifier.padding(24.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "第 ${pageState.pageIndex} 页加载受阻",
                            color = OledColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = pageState.error,
                            color = OledColors.Danger,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = onRetryNl,
                            shape = CircleShape,
                        ) {
                            Text("强制 ?nl= 换 H@H 节点重试", fontSize = 12.5.sp)
                        }
                        if (!isLoggedIn) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = onOpenLogin,
                                shape = CircleShape,
                            ) {
                                Text("登录账号开启官方 H@H 优化", fontSize = 11.5.sp)
                            }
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
                            .blur(10.dp)
                            .alpha(0.50f),
                    )
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = OledColors.Surface,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 16.dp),
                    ) {
                        val prog = pageState.downloadProgress
                        if (prog != null) {
                            CircularProgressIndicator(
                                progress = { prog },
                                strokeWidth = 2.4.dp,
                                modifier = Modifier.size(28.dp),
                            )
                        } else {
                            CircularProgressIndicator(strokeWidth = 2.2.dp, modifier = Modifier.size(26.dp))
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = pageState.statusText.ifBlank { "正在加载第 ${pageState.pageIndex} 页..." },
                            color = Color.White.copy(alpha = 0.90f),
                            fontSize = 12.sp,
                        )
                        if (pageState.downloadBytesRead > 0L) {
                            val readKb = (pageState.downloadBytesRead / 1024L).coerceAtLeast(1L)
                            val totalKb = if (pageState.downloadContentLength > 0L) {
                                (pageState.downloadContentLength / 1024L).coerceAtLeast(readKb)
                            } else 0L
                            val pct = prog?.let { (it * 100f).roundToInt().coerceIn(0, 100) }
                            val progressLabel = buildString {
                                if (totalKb > 0L && pct != null) {
                                    append("${readKb}KB / ${totalKb}KB ($pct%)")
                                } else {
                                    append("已接收 ${readKb}KB")
                                }
                                if (pageState.downloadSpeedKbPerSec > 0L) {
                                    append(" · ${pageState.downloadSpeedKbPerSec}KB/s")
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = progressLabel,
                                color = OledColors.TextSecondary,
                                fontSize = 11.sp,
                            )
                        }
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
                            .blur(10.dp)
                            .alpha(0.42f),
                    )
                }
                OutlinedButton(
                    onClick = onRetryNl,
                    shape = CircleShape,
                ) {
                    Text("点击加载第 ${pageState.pageIndex} 页", fontSize = 12.sp)
                }
            }
        }
    }
}

/** Side-by-side Double-Page Spread canvas driven uniformly by Hitonsee `readerGestures`. */
@Composable
internal fun DoublePageSpreadCanvas(
    engine: IgonsoEngine,
    leftState: ReaderPageState,
    rightState: ReaderPageState,
    isFocused: Boolean,
    autoCropMargins: Boolean,
    onRetryNl: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds(),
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
