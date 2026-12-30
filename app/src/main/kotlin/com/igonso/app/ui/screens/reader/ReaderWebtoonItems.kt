package com.igonso.app.ui.screens.reader

import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.drawable.AnimatedImageDrawable
import android.widget.ImageView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.igonso.app.data.IgonsoEngine
import com.igonso.app.data.NormalizedCropRect
import com.igonso.app.ui.theme.OledColors
import com.igonso.app.ui.viewmodel.ReaderPageState

@Composable
internal fun WebtoonPageItem(
    engine: IgonsoEngine,
    pageState: ReaderPageState,
    isFocused: Boolean,
    autoCropMargins: Boolean,
    cachedRatio: Float?,
    onRetryNl: () -> Unit,
    isLoggedIn: Boolean,
    onOpenLogin: () -> Unit,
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
        (1f / c.widthFraction).coerceIn(1f, 1.32f)
    }
    when {
        media?.animatedDrawable != null -> {
            val ratio = (media.sourceWidth.toFloat() / media.sourceHeight.coerceAtLeast(1).toFloat()).coerceIn(0.35f, 3f)
            AnimatedPageView(
                drawable = media.animatedDrawable,
                isFocused = isFocused,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(ratio),
            )
        }
        pageState.bitmap != null -> {
            val bmp = pageState.bitmap!!
            val imgBmp = remember(bmp) { bmp.asImageBitmap() }
            val ratio = (media!!.sourceWidth.toFloat() / media.sourceHeight.coerceAtLeast(1).toFloat()).coerceIn(0.05f, 3f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(ratio)
                    .clipToBounds(),
            ) {
                Image(
                    bitmap = imgBmp,
                    contentDescription = "Page ${pageState.pageIndex}",
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(scaleX = cropBoost, scaleY = cropBoost),
                )
            }
        }
        else -> {
            val boxMod = if (cachedRatio != null) {
                Modifier.fillMaxWidth().aspectRatio(cachedRatio)
            } else {
                Modifier.fillMaxWidth().height(420.dp)
            }
            Box(
                modifier = boxMod.background(OledColors.Surface),
                contentAlignment = Alignment.Center,
            ) {
                val ph = pageState.placeholderSprite?.takeIf { !it.isRecycled }
                if (ph != null && pageState.error.isBlank()) {
                    val phImg = remember(ph) { ph.asImageBitmap() }
                    Image(
                        bitmap = phImg,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .blur(6.dp)
                            .alpha(0.45f),
                    )
                }
                if (pageState.error.isNotBlank()) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
                        Text("P${pageState.pageIndex}: ${pageState.error}", color = OledColors.Danger, fontSize = 12.sp)
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = onRetryNl) { Text("nl 换线重试", fontSize = 12.sp) }
                        if (!isLoggedIn) {
                            Spacer(Modifier.height(6.dp))
                            OutlinedButton(onClick = onOpenLogin) {
                                Text("登录账号开启官方 H@H 优化", fontSize = 11.sp)
                            }
                        }
                    }
                } else if (pageState.isLoading) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.Black.copy(alpha = 0.68f),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                        ) {
                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = pageState.statusText.ifBlank { "P${pageState.pageIndex}" },
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 11.sp,
                            )
                        }
                    }
                } else {
                    OutlinedButton(onClick = onRetryNl) {
                        Text("加载第 ${pageState.pageIndex} 页", fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

/**
 * Single lazy strip item of a tall Webtoon image (>2.5:1):
 * - Decoded ONLY when this strip enters the LazyColumn viewport (zero 20-strip OOM spike!)
 * - Gracefully falls back to full preview bitmap on formats unsupported by BitmapRegionDecoder (e.g. AVIF)
 */
@Composable
internal fun TallWebtoonSingleStripItem(
    engine: IgonsoEngine,
    row: WebtoonRow.TallStrip,
    fallbackBitmap: Bitmap?,
) {
    val stripH = (row.bottom - row.top).coerceAtLeast(1)
    val ratio = (row.srcW.toFloat() / stripH.toFloat()).coerceIn(0.15f, 10f)
    val tileState by produceState<Pair<Bitmap?, Boolean>>(
        initialValue = null to true,
        key1 = row.key,
    ) {
        val decoded = engine.decodeRegionTile(
            file = row.file,
            rect = Rect(0, row.top, row.srcW, row.bottom),
            sampleSize = row.sampleSize,
        )
        value = decoded to false
    }
    val (tile, isDecoding) = tileState
    when {
        tile != null && !tile.isRecycled -> {
            val img = remember(tile) { tile.asImageBitmap() }
            Image(
                bitmap = img,
                contentDescription = "Page ${row.pageIndex} strip ${row.stripIndex + 1}",
                contentScale = ContentScale.FillWidth,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(ratio),
            )
        }
        !isDecoding && row.stripIndex == 0 && fallbackBitmap != null && !fallbackBitmap.isRecycled -> {
            val fullRatio = (row.srcW.toFloat() / row.srcH.coerceAtLeast(1).toFloat()).coerceIn(0.05f, 3f)
            val img = remember(fallbackBitmap) { fallbackBitmap.asImageBitmap() }
            Image(
                bitmap = img,
                contentDescription = "Page ${row.pageIndex}",
                contentScale = ContentScale.FillWidth,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(fullRatio),
            )
        }
        !isDecoding && fallbackBitmap != null && !fallbackBitmap.isRecycled -> {
            Spacer(Modifier.height(0.dp))
        }
        else -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(ratio)
                    .background(OledColors.Surface),
            )
        }
    }
}

@Composable
internal fun AnimatedPageView(
    drawable: AnimatedImageDrawable,
    isFocused: Boolean,
    modifier: Modifier = Modifier,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(drawable, isFocused, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> if (isFocused) drawable.start()
                Lifecycle.Event.ON_STOP -> drawable.stop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (isFocused && lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            drawable.start()
        } else {
            drawable.stop()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            drawable.stop()
        }
    }
    AndroidView(
        factory = { ctx ->
            ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageDrawable(drawable)
                if (isFocused) drawable.start()
            }
        },
        update = { view ->
            if (view.drawable !== drawable) {
                view.setImageDrawable(drawable)
            }
            if (isFocused) drawable.start() else drawable.stop()
        },
        onRelease = { view ->
            drawable.stop()
            view.setImageDrawable(null)
        },
        modifier = modifier,
    )
}
