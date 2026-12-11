package com.example.ui.island

import androidx.compose.ui.geometry.Offset
import com.example.domain.IslandCategory
import com.example.domain.IslandMapEngine
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pixel-calibrated opaque bounding box of a sprite in original-image coordinates.
 * Storing bounds in original image pixels keeps scale, anchors, and inferred footprints
 * completely invariant across `inSampleSize` re-decodes when zoom changes.
 */
data class SpritePixelBounds(
    val imageWidth: Int,
    val imageHeight: Int,
    val opaqueMinX: Float,
    val opaqueMaxX: Float,
    val opaqueMinY: Float,
    val opaqueMaxY: Float,
    val hasOpaquePixels: Boolean
) {
    val opaqueWidth: Float
        get() = (opaqueMaxX - opaqueMinX).coerceAtLeast(1f)

    val opaqueHeight: Float
        get() = (opaqueMaxY - opaqueMinY).coerceAtLeast(1f)

    val opaqueCenterXFraction: Float
        get() = if (imageWidth > 0) ((opaqueMinX + opaqueMaxX) * 0.5f) / imageWidth.toFloat() else 0.5f

    val opaqueTopYFraction: Float
        get() = if (imageHeight > 0) opaqueMinY / imageHeight.toFloat() else 0f

    val opaqueBottomYFraction: Float
        get() = if (imageHeight > 0) opaqueMaxY / imageHeight.toFloat() else 1f
}

/**
 * Drawn sprite rectangle and anchor point in cache pixel coordinates.
 */
data class SpritePlacementRect(
    val dstLeft: Float,
    val dstTop: Float,
    val drawW: Float,
    val drawH: Float,
    val anchorX: Float,
    val anchorY: Float
)

/**
 * Dynamic 2:1 isometric coordinate metrics for the offscreen static island cache.
 * Scales smoothly with viewport size and settled zoom up to 2560px wide while staying strictly under 20 MB.
 */
data class IsoMetrics(
    val cacheW: Int,
    val cacheH: Int
) {
    val tileW: Float = cacheW / BASE_TILES_ACROSS
    val tileH: Float = tileW * 0.5f
    val halfW: Float = tileW * 0.5f
    val halfH: Float = tileH * 0.5f
    val originX: Float = cacheW * 0.5f
    val originY: Float = cacheH * ORIGIN_Y_FRACTION

    /** Unit scale relative to legacy 64px tile width (used for decorative strokes, dust, boats). */
    val strokeUnit: Float = tileW / 64f

    /** Estimated ARGB_8888 bitmap allocation in bytes. */
    val byteCount: Long = cacheW.toLong() * cacheH.toLong() * 4L

    /**
     * Exact grid corner in isometric cache space.
     * Cell (gx, gy) spans u in [gx, gx + 1], v in [gy, gy + 1]:
     * - Top vertex = corner(gx, gy)
     * - Right vertex = corner(gx + 1, gy)
     * - Front (bottom) vertex = corner(gx + 1, gy + 1)
     * - Left vertex = corner(gx, gy + 1)
     */
    fun corner(u: Float, v: Float): Offset {
        val sx = originX + (u - v) * halfW
        val sy = originY - halfH + (u + v) * halfH
        return Offset(sx, sy)
    }

    fun cellCenter(gx: Float, gy: Float): Offset {
        val sx = originX + (gx - gy) * halfW
        val sy = originY + (gx + gy) * halfH
        return Offset(sx, sy)
    }

    /** Top vertex of cell (gx, gy) where terrain sprites anchor their opaque top-center. */
    fun terrainTopVertex(gx: Int, gy: Int): Offset = corner(gx.toFloat(), gy.toFloat())

    /**
     * Front (bottom-most) vertex of the footprint's base diamond spanning
     * [gx .. gx + fw - 1] x [gy .. gy + fh - 1], where object sprites anchor their opaque bottom-center.
     */
    fun footprintFrontVertex(gx: Int, gy: Int, fw: Int, fh: Int): Offset {
        val safeW = fw.coerceAtLeast(1)
        val safeH = fh.coerceAtLeast(1)
        return corner((gx + safeW).toFloat(), (gy + safeH).toFloat())
    }

    /**
     * Four vertices (top, right, front, left) of the footprint's base diamond.
     */
    fun footprintCorners(gx: Int, gy: Int, fw: Int, fh: Int): List<Offset> {
        val safeW = fw.coerceAtLeast(1)
        val safeH = fh.coerceAtLeast(1)
        return listOf(
            corner(gx.toFloat(), gy.toFloat()),
            corner((gx + safeW).toFloat(), gy.toFloat()),
            corner((gx + safeW).toFloat(), (gy + safeH).toFloat()),
            corner(gx.toFloat(), (gy + safeH).toFloat())
        )
    }

    fun screenToGrid(cacheX: Float, cacheY: Float): Pair<Int, Int>? {
        val dx = (cacheX - originX) / halfW
        val dy = (cacheY - originY) / halfH
        val gx = floor((dx + dy) * 0.5f + 0.5f).toInt()
        val gy = floor((dy - dx) * 0.5f + 0.5f).toInt()
        return if (IslandMapEngine.isInsideGrid(gx, gy)) gx to gy else null
    }

    companion object {
        const val BASE_TILES_ACROSS = 17.5f // 1120 / 64
        const val ASPECT_H_OVER_W = 740f / 1120f
        const val ORIGIN_Y_FRACTION = 172f / 740f
        const val MIN_CACHE_WIDTH = 640
        const val MAX_CACHE_WIDTH = 2560
        const val MAX_CACHE_BYTES = 19L * 1024L * 1024L // Strictly under 20 MB
        const val FIT_MARGIN_FACTOR = 1.18f

        val DEFAULT = forTargetWidth(1408)

        /**
         * Computes the drawn on-screen width of the entire island cache for a given viewport and zoom.
         * Independent of the offscreen bitmap resolution so scaling an older bitmap while pinching
         * produces zero visual jump.
         */
        fun onScreenIslandWidth(viewportW: Float, viewportH: Float, zoom: Float): Float {
            if (viewportW <= 1f || viewportH <= 1f) return MIN_CACHE_WIDTH.toFloat()
            val baseW = min(viewportW, viewportH / ASPECT_H_OVER_W)
            return baseW * FIT_MARGIN_FACTOR * zoom.coerceAtLeast(0.25f)
        }

        /**
         * Selects a cache resolution at roughly 2x the on-screen island width, quantized to 128px steps,
         * capped at [maxWidthCap] (default 2560px) and guaranteed under 20 MB in ARGB_8888.
         */
        fun forViewport(
            viewportW: Float,
            viewportH: Float,
            settledZoom: Float,
            maxWidthCap: Int = MAX_CACHE_WIDTH
        ): IsoMetrics {
            if (viewportW <= 1f || viewportH <= 1f) return DEFAULT
            val desiredW = (onScreenIslandWidth(viewportW, viewportH, settledZoom) * 2f).roundToInt()
            val quantized = ((desiredW + 64) / 128) * 128
            return forTargetWidth(quantized.coerceIn(MIN_CACHE_WIDTH, maxWidthCap.coerceAtMost(MAX_CACHE_WIDTH)))
        }

        fun forTargetWidth(rawWidthPx: Int): IsoMetrics {
            var w = rawWidthPx.coerceIn(MIN_CACHE_WIDTH, MAX_CACHE_WIDTH)
            var h = (w * ASPECT_H_OVER_W).roundToInt().coerceAtLeast(1)
            if (h % 2 != 0) h += 1

            val bytes = w.toLong() * h.toLong() * 4L
            if (bytes > MAX_CACHE_BYTES) {
                val factor = sqrt(MAX_CACHE_BYTES.toDouble() / bytes.toDouble())
                w = ((w * factor).toInt() / 2) * 2
                h = ((w * ASPECT_H_OVER_W).roundToInt() / 2) * 2
            }
            return IsoMetrics(cacheW = w.coerceAtLeast(MIN_CACHE_WIDTH), cacheH = h.coerceAtLeast(424))
        }
    }
}

/**
 * Pure-Kotlin pixel calibration, scale, anchor, footprint inference, and keyword categorization engine.
 * Designed with zero Android dependencies so synthetic-bitmap tests run fast on the JVM.
 */
object IslandSpriteCalibrator {

    const val DEFAULT_ALPHA_THRESHOLD = 16

    /**
     * Scans an ARGB pixel buffer for opaque pixels (alpha > [alphaThreshold]) and projects the
     * opaque bounding box back to the sprite's original full-resolution dimensions.
     */
    fun measureOpaqueBounds(
        pixels: IntArray,
        decodedWidth: Int,
        decodedHeight: Int,
        originalWidth: Int = decodedWidth,
        originalHeight: Int = decodedHeight,
        alphaThreshold: Int = DEFAULT_ALPHA_THRESHOLD
    ): SpritePixelBounds {
        val safeOrigW = originalWidth.coerceAtLeast(1)
        val safeOrigH = originalHeight.coerceAtLeast(1)
        if (decodedWidth <= 0 || decodedHeight <= 0 || pixels.size < decodedWidth * decodedHeight) {
            return SpritePixelBounds(
                imageWidth = safeOrigW,
                imageHeight = safeOrigH,
                opaqueMinX = 0f,
                opaqueMaxX = safeOrigW.toFloat(),
                opaqueMinY = 0f,
                opaqueMaxY = safeOrigH.toFloat(),
                hasOpaquePixels = false
            )
        }

        var minX = decodedWidth
        var maxX = -1
        var minY = decodedHeight
        var maxY = -1

        for (y in 0 until decodedHeight) {
            val rowOffset = y * decodedWidth
            for (x in 0 until decodedWidth) {
                val alpha = (pixels[rowOffset + x] ushr 24) and 0xFF
                if (alpha > alphaThreshold) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }

        if (maxX < minX || maxY < minY) {
            return SpritePixelBounds(
                imageWidth = safeOrigW,
                imageHeight = safeOrigH,
                opaqueMinX = 0f,
                opaqueMaxX = safeOrigW.toFloat(),
                opaqueMinY = 0f,
                opaqueMaxY = safeOrigH.toFloat(),
                hasOpaquePixels = false
            )
        }

        val scaleX = safeOrigW.toFloat() / decodedWidth.toFloat()
        val scaleY = safeOrigH.toFloat() / decodedHeight.toFloat()

        return SpritePixelBounds(
            imageWidth = safeOrigW,
            imageHeight = safeOrigH,
            opaqueMinX = minX * scaleX,
            opaqueMaxX = (maxX + 1) * scaleX,
            opaqueMinY = minY * scaleY,
            opaqueMaxY = (maxY + 1) * scaleY,
            hasOpaquePixels = true
        )
    }

    /**
     * Takes the median opaque width of terrain sprites as the 1-tile reference width.
     */
    fun computeMedianTerrainWidth(terrainOpaqueWidths: Collection<Float>): Float {
        val valid = terrainOpaqueWidths.filter { it.isFinite() && it > 0f }.sorted()
        if (valid.isEmpty()) return 64f
        val mid = valid.size / 2
        return if (valid.size % 2 == 1) {
            valid[mid]
        } else {
            (valid[mid - 1] + valid[mid]) * 0.5f
        }
    }

    /**
     * Uniform pixel-to-cache scale factor: `TILE_W / medianTerrainOpaqueWidth`.
     * Applied identically to every terrain and object sprite (no 1.04 / 1.12 fudge factors).
     */
    fun computeUniformScale(tileWidthPx: Float, terrainRefOpaqueWidthPx: Float): Float {
        if (!terrainRefOpaqueWidthPx.isFinite() || terrainRefOpaqueWidthPx <= 0f) return 1f
        return tileWidthPx / terrainRefOpaqueWidthPx
    }

    /**
     * Infers a grid footprint `(W, H)` when no metadata provides one:
     * `span = scaledOpaqueWidth / TILE_W`, then `W + H = round(2 * span)`, `W >= H`, clamped to `1..4`.
     */
    fun inferFootprintFromScaledWidth(scaledOpaqueWidthPx: Float, tileWidthPx: Float): Pair<Int, Int> {
        if (!scaledOpaqueWidthPx.isFinite() || scaledOpaqueWidthPx <= 0f || tileWidthPx <= 0f) {
            return 1 to 1
        }
        val span = scaledOpaqueWidthPx / tileWidthPx
        val sum = (2f * span).roundToInt().coerceIn(2, 8)
        val w = ((sum + 1) / 2).coerceIn(1, 4)
        val h = (sum - w).coerceIn(1, 4)
        return max(w, h) to min(w, h)
    }

    /**
     * Computes destination draw rect for a terrain sprite: places the top-center of its opaque
     * pixels directly on the cell's top vertex so side/cliff thickness hangs below.
     */
    fun computeTerrainPlacementRect(
        bounds: SpritePixelBounds,
        scale: Float,
        cellTopVertexX: Float,
        cellTopVertexY: Float
    ): SpritePlacementRect {
        val drawW = bounds.imageWidth * scale
        val drawH = bounds.imageHeight * scale
        val dstLeft = cellTopVertexX - drawW * bounds.opaqueCenterXFraction
        val dstTop = cellTopVertexY - drawH * bounds.opaqueTopYFraction
        return SpritePlacementRect(
            dstLeft = dstLeft,
            dstTop = dstTop,
            drawW = drawW,
            drawH = drawH,
            anchorX = cellTopVertexX,
            anchorY = cellTopVertexY
        )
    }

    /**
     * Computes destination draw rect for an object sprite: places the bottom-center of its opaque
     * pixels directly on the front vertex of the footprint's base diamond.
     */
    fun computeObjectPlacementRect(
        bounds: SpritePixelBounds,
        scale: Float,
        footprintFrontVertexX: Float,
        footprintFrontVertexY: Float
    ): SpritePlacementRect {
        val drawW = bounds.imageWidth * scale
        val drawH = bounds.imageHeight * scale
        val dstLeft = footprintFrontVertexX - drawW * bounds.opaqueCenterXFraction
        val dstTop = footprintFrontVertexY - drawH * bounds.opaqueBottomYFraction
        return SpritePlacementRect(
            dstLeft = dstLeft,
            dstTop = dstTop,
            drawW = drawW,
            drawH = drawH,
            anchorX = footprintFrontVertexX,
            anchorY = footprintFrontVertexY
        )
    }

    /**
     * Power-of-two `inSampleSize` that decodes a PNG at or slightly above the required cache draw size.
     */
    fun computeInSampleSize(srcW: Int, srcH: Int, reqW: Int, reqH: Int): Int {
        if (srcW <= 0 || srcH <= 0) return 1
        val targetW = reqW.coerceAtLeast(1)
        val targetH = reqH.coerceAtLeast(1)
        var sample = 1
        while ((srcW / (sample * 2)) >= targetW && (srcH / (sample * 2)) >= targetH) {
            sample *= 2
        }
        return sample.coerceAtLeast(1)
    }

    private val KEYWORD_RULES: List<Pair<IslandCategory, List<String>>> = listOf(
        // Multi-word terrain/water phrases first so they beat generic single words
        IslandCategory.TERRAIN to listOf("sea wall", "seawall"),
        IslandCategory.WATER to listOf("garden bed", "gardenbed"),
        // Buildings (checked before stone/sand/etc. so e.g. stone_house -> buildings)
        IslandCategory.BUILDINGS to listOf("house", "villa", "chapel", "tower", "windmill"),
        // Water & farm structures (checked before stone/wood so e.g. stone_bridge, stone_well -> water)
        IslandCategory.WATER to listOf("bridge", "pier", "boat", "well", "crop"),
        // Props (checked before stone so e.g. stone_fence, stone_lantern -> props)
        IslandCategory.PROPS to listOf("fence", "railing", "lantern", "sign", "banner"),
        // Nature
        IslandCategory.NATURE to listOf("tree", "bush", "flower", "rock"),
        // Terrain
        IslandCategory.TERRAIN to listOf("path", "stone", "sand", "grass", "stairs")
    )

    /**
     * Keyword-based category inference used only when neither folder name nor JSON/TXT metadata
     * defines a category. Returns the inferred category and the matched keyword (or null if fallback).
     */
    fun inferCategoryByKeywords(id: String): Pair<IslandCategory, String?> {
        val normalized = id.lowercase()
            .replace('_', ' ')
            .replace('-', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
        val compact = normalized.replace(" ", "")

        for ((category, keywords) in KEYWORD_RULES) {
            for (kw in keywords) {
                if (normalized.contains(kw) || compact.contains(kw.replace(" ", ""))) {
                    return category to kw
                }
            }
        }
        return IslandCategory.PROPS to null
    }
}
