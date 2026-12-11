package com.example.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.view.WindowManager
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Widget bitmap memory cap estimator, two-stage image downsampler, and compact
 * contribution-grid Canvas renderer following the glance-appwidget-updates-and-memory skill.
 */
object WidgetBitmapUtils {

    /**
     * Estimates the RemoteViews bitmap memory cap (~6 * width * height bytes).
     * Uses WindowManager.currentWindowMetrics on API 30+ with displayMetrics fallback.
     */
    fun calculateWidgetMemoryCapBytes(context: Context): Long {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = runCatching {
                context.getSystemService(WindowManager::class.java)?.currentWindowMetrics?.bounds
            }.getOrNull()
            if (bounds != null && bounds.width() > 0 && bounds.height() > 0) {
                return 6L * bounds.width().toLong() * bounds.height().toLong()
            }
        }
        val dm = context.resources.displayMetrics
        val w = dm.widthPixels.coerceAtLeast(320).toLong()
        val h = dm.heightPixels.coerceAtLeast(480).toLong()
        return 6L * w * h
    }

    /**
     * Two-stage downsampler for widget background photos:
     * Stage 1: Downsample to target widget maxWidthDp x maxHeightDp.
     * Stage 2: Enforce per-image byte ceiling (calculateWidgetMemoryCapBytes / distinctImageCount).
     * Defaults to Bitmap.Config.RGB_565 (2 bytes/px) for opaque photos and checks outConfig upgrades.
     */
    fun decodeDownsampledWidgetBitmap(
        context: Context,
        filePath: String,
        maxWidthDp: Float,
        maxHeightDp: Float,
        distinctImageCount: Int = 1,
        config: Bitmap.Config = Bitmap.Config.RGB_565
    ): Bitmap? {
        if (filePath.isBlank()) return null
        val file = File(filePath)
        if (!file.exists() || !file.isFile) return null

        val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
        val targetWidthPx = max(1, (maxWidthDp * density).toInt())
        val targetHeightPx = max(1, (maxHeightDp * density).toInt())

        val bounds = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
            inPreferredConfig = config
        }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        // Stage 1: Size to widget target dimensions first
        while (
            (bounds.outWidth / (sampleSize * 2) >= targetWidthPx &&
                bounds.outHeight / (sampleSize * 2) >= targetHeightPx) ||
            (bounds.outWidth / sampleSize > targetWidthPx * 2) ||
            (bounds.outHeight / sampleSize > targetHeightPx * 2)
        ) {
            sampleSize *= 2
        }

        // Stage 2: Enforce per-image memory ceiling
        val perImageCapBytes = calculateWidgetMemoryCapBytes(context) / max(1, distinctImageCount)
        val bytesPerPixel = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                bounds.outConfig != null &&
                bounds.outConfig != config -> 4L
            config == Bitmap.Config.ALPHA_8 -> 1L
            config == Bitmap.Config.RGB_565 -> 2L
            else -> 4L
        }

        while (
            max(1, bounds.outWidth / sampleSize).toLong() *
            max(1, bounds.outHeight / sampleSize).toLong() *
            bytesPerPixel > perImageCapBytes
        ) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = config
        }
        return runCatching {
            BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
        }.getOrNull()
    }

    /**
     * Renders the GitHub-style daily completion contribution grid onto a single memory-capped
     * Bitmap so Glance stays within RemoteViews' 10-child container limit while delivering crisp
     * rounded squares, month headers, intensity shading, and today's outline ring.
     *
     * Hoisted and revision-cached outside provideContent so SizeMode.Exact deduplicates it.
     */
    fun renderActivityHeatmapBitmap(
        context: Context,
        cells: List<ActivityDayCell>,
        customization: WidgetCustomization,
        theme: ResolvedWidgetTheme,
        widthDp: Float = 320f,
        heightDp: Float = 132f,
        distinctImageCount: Int = 1
    ): Bitmap? {
        if (cells.isEmpty()) return null

        val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
        // Render at up to 2.25x logical density for sharp edges, then clamp strictly below memory cap
        val effectiveScale = min(density, 2.25f)
        val targetWidthPx = max(160, (widthDp * effectiveScale).roundToInt())
        val targetHeightPx = max(80, (heightDp * effectiveScale).roundToInt())

        val showMonthHeader = customization.contentStyle == WidgetContentStyle.CLASSIC
        val maxCol = cells.maxOfOrNull { it.columnIndex } ?: 17
        val numCols = (maxCol + 1).coerceAtLeast(1)
        val numRows = 7
        val gapRatio = 0.22f

        val colsSpan = numCols + (numCols - 1) * gapRatio
        val rowsSpan = numRows + (numRows - 1) * gapRatio
        val headerUnits = if (showMonthHeader) 1.38f else 0f

        // Fit strictly to exact square cell proportions and size the bitmap tightly around the content
        // so zero excess empty margins are baked into the rendered bitmap.
        var cellSize = min(
            targetWidthPx / colsSpan,
            targetHeightPx / (rowsSpan + headerUnits)
        ).coerceAtLeast(4f)

        var gap = cellSize * gapRatio
        var usedGridW = numCols * cellSize + (numCols - 1) * gap
        var usedGridH = numRows * cellSize + (numRows - 1) * gap
        var topHeaderPx = if (showMonthHeader) headerUnits * cellSize else 0f

        var bmpWidth = max(120, kotlin.math.ceil(usedGridW.toDouble()).toInt())
        var bmpHeight = max(60, kotlin.math.ceil((topHeaderPx + usedGridH).toDouble()).toInt())

        val perImageCapBytes = (calculateWidgetMemoryCapBytes(context) / max(1, distinctImageCount))
            .coerceAtMost(2_400_000L) // Keep heatmap well under 2.4 MB even on huge displays
        val estimatedBytes = bmpWidth.toLong() * bmpHeight.toLong() * 4L
        if (estimatedBytes > perImageCapBytes && estimatedBytes > 0L) {
            val shrink = sqrt(perImageCapBytes.toDouble() / estimatedBytes.toDouble()).toFloat()
            cellSize = (cellSize * shrink).coerceAtLeast(4f)
            gap = cellSize * gapRatio
            usedGridW = numCols * cellSize + (numCols - 1) * gap
            usedGridH = numRows * cellSize + (numRows - 1) * gap
            topHeaderPx = if (showMonthHeader) headerUnits * cellSize else 0f
            bmpWidth = max(120, kotlin.math.ceil(usedGridW.toDouble()).toInt())
            bmpHeight = max(60, kotlin.math.ceil((topHeaderPx + usedGridH).toDouble()).toInt())
        }

        val bitmap = Bitmap.createBitmap(bmpWidth, bmpHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val startX = (bmpWidth - usedGridW) / 2f
        val startY = topHeaderPx + ((bmpHeight - topHeaderPx) - usedGridH) / 2f
        val cornerRadius = (cellSize * 0.28f).coerceAtLeast(2f)

        // Month labels in Classic mode (GitHub style: Sept, Oct, Nov, Dec)
        if (showMonthHeader) {
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (theme.isDarkSurface) 0xCCDFE2EC.toInt() else 0xCC3C404E.toInt()
                textSize = (topHeaderPx * 0.68f).coerceIn(11f, 26f)
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            var lastDrawnRight = -100f
            val monthColumns = cells
                .filter { !it.monthLabel.isNullOrBlank() }
                .distinctBy { it.columnIndex }
                .sortedBy { it.columnIndex }

            for (cell in monthColumns) {
                val label = cell.monthLabel ?: continue
                val x = startX + cell.columnIndex * (cellSize + gap)
                if (x >= lastDrawnRight + cellSize * 0.5f) {
                    canvas.drawText(label, x, topHeaderPx * 0.74f, textPaint)
                    lastDrawnRight = x + textPaint.measureText(label)
                }
            }
        }

        val emptyCellArgb = if (theme.isDarkSurface) 0xFF23252C.toInt() else 0xFFE3E6EE.toInt()
        val futureCellArgb = if (theme.isDarkSurface) 0xFF1A1B20.toInt() else 0xFFEDEFF5.toInt()
        val accentArgb = theme.accentArgb
        val accentR = AndroidColor.red(accentArgb)
        val accentG = AndroidColor.green(accentArgb)
        val accentB = AndroidColor.blue(accentArgb)

        val level1Argb = blendArgb(emptyCellArgb, accentArgb, 0.42f)
        val level2Argb = blendArgb(emptyCellArgb, accentArgb, 0.78f)
        val level3Argb = AndroidColor.rgb(accentR, accentG, accentB)

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (cellSize * 0.14f).coerceIn(1.5f, 3.2f)
            color = if (theme.isDarkSurface) 0xFFEFF1F7.toInt() else 0xFF181A20.toInt()
        }
        val rect = RectF()

        for (cell in cells) {
            val left = startX + cell.columnIndex * (cellSize + gap)
            val top = startY + cell.rowIndex * (cellSize + gap)
            rect.set(left, top, left + cellSize, top + cellSize)

            fillPaint.color = when {
                cell.isFuture -> futureCellArgb
                cell.level <= 0 -> emptyCellArgb
                cell.level == 1 -> level1Argb
                cell.level == 2 -> level2Argb
                else -> level3Argb
            }
            canvas.drawRoundRect(rect, cornerRadius, cornerRadius, fillPaint)

            if (cell.isToday) {
                val inset = strokePaint.strokeWidth * 0.5f
                rect.inset(inset, inset)
                canvas.drawRoundRect(rect, cornerRadius, cornerRadius, strokePaint)
            }
        }

        return bitmap
    }

    private fun blendArgb(from: Int, to: Int, ratio: Float): Int {
        val t = ratio.coerceIn(0f, 1f)
        val r = (AndroidColor.red(from) * (1f - t) + AndroidColor.red(to) * t).roundToInt().coerceIn(0, 255)
        val g = (AndroidColor.green(from) * (1f - t) + AndroidColor.green(to) * t).roundToInt().coerceIn(0, 255)
        val b = (AndroidColor.blue(from) * (1f - t) + AndroidColor.blue(to) * t).roundToInt().coerceIn(0, 255)
        return AndroidColor.rgb(r, g, b)
    }
}
