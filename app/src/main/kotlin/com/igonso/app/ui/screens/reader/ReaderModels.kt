package com.igonso.app.ui.screens.reader

import android.graphics.Bitmap
import android.graphics.Rect
import androidx.compose.ui.geometry.Offset
import com.igonso.app.data.IgonsoEngine
import java.io.File
import kotlin.math.roundToInt

/** Lightweight metadata for tall webtoon pages (no Bitmap strong refs!) so eviction never collapses strip rows. */
internal data class TallPageSpec(
    val srcW: Int,
    val srcH: Int,
    val file: File,
    val fileMod: Long,
    val sampleSize: Int,
)

internal sealed interface WebtoonRow {
    val key: String
    val pageIndex: Int

    data class SinglePage(override val pageIndex: Int) : WebtoonRow {
        override val key: String = "p_$pageIndex"
    }

    data class TallStrip(
        override val pageIndex: Int,
        val stripIndex: Int,
        val top: Int,
        val bottom: Int,
        val srcW: Int,
        val srcH: Int,
        val file: File,
        val fileMod: Long,
        val sampleSize: Int,
    ) : WebtoonRow {
        override val key: String = "p_${pageIndex}_s_${stripIndex}_$fileMod"
    }
}

internal data class ZoomedTilePayload(
    val bitmap: Bitmap,
    val srcLeft: Int,
    val srcTop: Int,
    val srcRight: Int,
    val srcBottom: Int,
    val srcW: Int,
    val srcH: Int,
)

/**
 * Decodes ONLY the currently visible zoomed viewport via [IgonsoEngine.decodeRegionTile]
 * (shared ref-counted decoder pool + LRU tile cache, capped <= 2048px on BOTH axes!) and returns
 * source bounds so the UI can smoothly reproject the tile while panning without blurry flicker.
 */
internal suspend fun decodeZoomedViewportRegion(
    engine: IgonsoEngine,
    file: File,
    srcW: Int,
    srcH: Int,
    viewW: Float,
    viewH: Float,
    scale: Float,
    offset: Offset,
): ZoomedTilePayload? {
    if (srcW <= 0 || srcH <= 0 || viewW <= 0f || viewH <= 0f) return null
    val fitScale = minOf(viewW / srcW.toFloat(), viewH / srcH.toFloat())
    val baseW = srcW * fitScale
    val baseH = srcH * fitScale
    val drawnW = baseW * scale
    val drawnH = baseH * scale
    val imgLeft = (viewW - drawnW) / 2f + offset.x
    val imgTop = (viewH - drawnH) / 2f + offset.y

    val visLeftPx = (((0f - imgLeft) / drawnW) * srcW).roundToInt().coerceIn(0, srcW - 1)
    val visTopPx = (((0f - imgTop) / drawnH) * srcH).roundToInt().coerceIn(0, srcH - 1)
    val visRightPx = (((viewW - imgLeft) / drawnW) * srcW).roundToInt().coerceIn(visLeftPx + 1, srcW)
    val visBottomPx = (((viewH - imgTop) / drawnH) * srcH).roundToInt().coerceIn(visTopPx + 1, srcH)

    val regionW = visRightPx - visLeftPx
    val regionH = visBottomPx - visTopPx
    if (regionW < 32 || regionH < 32) return null

    // Enforce <= 2048px on BOTH axes (`||`) so ultra-wide/tall zoomed crops never allocate huge bitmaps
    val maxTilePx = minOf(2048, maxOf(viewW.toInt(), viewH.toInt()).coerceAtLeast(1080) * 2)
    var sample = 1
    while ((regionW / sample) > maxTilePx || (regionH / sample) > maxTilePx) {
        sample *= 2
    }

    val bmp = engine.decodeRegionTile(
        file = file,
        rect = Rect(visLeftPx, visTopPx, visRightPx, visBottomPx),
        sampleSize = sample,
    ) ?: return null

    return ZoomedTilePayload(
        bitmap = bmp,
        srcLeft = visLeftPx,
        srcTop = visTopPx,
        srcRight = visRightPx,
        srcBottom = visBottomPx,
        srcW = srcW,
        srcH = srcH,
    )
}
