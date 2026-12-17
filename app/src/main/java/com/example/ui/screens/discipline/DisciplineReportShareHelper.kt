package com.example.ui.screens.discipline

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Palette used to draw the shareable Discipline Report image so it matches Build's active theme.
 */
data class DisciplineReportSharePalette(
    val background: Int,
    val cardBackground: Int,
    val cardBorder: Int,
    val pillBackground: Int,
    val primary: Int,
    val primaryContainer: Int,
    val onPrimaryContainer: Int,
    val error: Int,
    val onSurface: Int,
    val onSurfaceVariant: Int,
    val trackColor: Int
)

data class DisciplineReportShareSessionItem(
    val title: String,
    val formattedTime: String,
    val formattedDuration: String
)

/**
 * Self-contained, localized snapshot of the Discipline Report rendered into a crisp PNG poster.
 */
data class DisciplineReportShareSnapshot(
    val brandTitle: String,
    val reportTitle: String,
    val statusBadge: String,
    val timeSpentLabel: String,
    val durationFormatted: String,
    val startedAtText: String?,
    val dailyUsageText: String,
    val dailyUsagePercent: Int,
    val isDailyLimitEnforced: Boolean,
    val obsessionTitle: String,
    val obsessionEnabled: Boolean,
    val obsessionStatusBadge: String,
    val obsessionDetailText: String,
    val obsessionPills: List<String>,
    val focusSectionTitle: String,
    val focusCountLabel: String,
    val focusCountValue: String,
    val focusTotalLabel: String,
    val focusTotalValue: String,
    val sessions: List<DisciplineReportShareSessionItem>,
    val emptySessionsText: String,
    val moreSessionsText: String?,
    val footerText: String,
    val palette: DisciplineReportSharePalette
)

/**
 * Renders the user's Discipline Report as a high-resolution editorial PNG poster and shares it
 * through Android's system share sheet via [FileProvider] (zero storage permissions required).
 */
object DisciplineReportShareHelper {

    private const val IMAGE_WIDTH = 1080
    private const val OUTER_PADDING = 64f
    private const val CARD_PADDING = 44f
    private const val CARD_SPACING = 28f
    private const val CARD_RADIUS = 38f
    private const val TILE_RADIUS = 32f
    private const val BENTO_GAP = 24f
    private const val MAX_VISIBLE_SESSIONS = 5
    private const val SHARE_DIR = "shared_reports"
    private const val SHARE_FILE_NAME = "discipline_report.png"

    private fun withAlpha(color: Int, alphaFraction: Float): Int {
        val alpha = (alphaFraction.coerceIn(0f, 1f) * 255f).toInt()
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
    }

    fun renderReportBitmap(snapshot: DisciplineReportShareSnapshot): Bitmap {
        val visibleSessions = snapshot.sessions.take(MAX_VISIBLE_SESSIONS)
        val hasMoreSessions = snapshot.sessions.size > MAX_VISIBLE_SESSIONS && !snapshot.moreSessionsText.isNullOrBlank()

        val headerHeight = 108f
        val heroCardHeight = 396f
        val bentoRowHeight = if (snapshot.obsessionEnabled && snapshot.obsessionPills.isNotEmpty()) {
            286f
        } else {
            246f
        }
        val sessionsListHeight = if (visibleSessions.isEmpty()) {
            116f
        } else {
            val rowsHeight = visibleSessions.size * 102f
            val moreHeight = if (hasMoreSessions) 54f else 0f
            rowsHeight + moreHeight + 28f
        }
        val footerHeight = 68f

        val totalHeight = (
            OUTER_PADDING +
                headerHeight +
                CARD_SPACING +
                heroCardHeight +
                CARD_SPACING +
                bentoRowHeight +
                CARD_SPACING +
                50f + // focus section label
                sessionsListHeight +
                CARD_SPACING +
                footerHeight +
                OUTER_PADDING
            ).toInt().coerceAtLeast(1180)

        val bitmap = Bitmap.createBitmap(IMAGE_WIDTH, totalHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val p = snapshot.palette

        // 1. Canvas Background + Subtle Ambient Radial Glow
        canvas.drawColor(p.background)
        val ambientGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                IMAGE_WIDTH * 0.88f,
                totalHeight * 0.14f,
                IMAGE_WIDTH * 0.85f,
                intArrayOf(withAlpha(p.primary, 0.15f), withAlpha(p.primary, 0.03f), Color.TRANSPARENT),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, IMAGE_WIDTH.toFloat(), totalHeight.toFloat(), ambientGlowPaint)

        val cardLeft = OUTER_PADDING
        val cardRight = IMAGE_WIDTH - OUTER_PADDING
        val cardWidth = cardRight - cardLeft
        val contentLeft = cardLeft + CARD_PADDING
        val contentRight = cardRight - CARD_PADDING
        val contentWidth = contentRight - contentLeft

        val cardFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.cardBackground
            style = Paint.Style.FILL
        }
        val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.cardBorder
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(p.cardBorder, 0.65f)
            strokeWidth = 1.8f
        }

        val sansBold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        val sansMedium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val sansNormal = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        val monoBold = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        val monoNormal = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)

        fun textPaint(size: Float, color: Int, typeface: Typeface): TextPaint =
            TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = size
                this.color = color
                this.typeface = typeface
            }

        fun drawBoxCard(left: Float, top: Float, right: Float, bottom: Float, radius: Float = CARD_RADIUS, fillColor: Int = p.cardBackground, borderColor: Int = p.cardBorder) {
            val rect = RectF(left, top, right, bottom)
            val fill = Paint(cardFillPaint).apply { color = fillColor }
            val border = Paint(cardBorderPaint).apply { color = borderColor }
            canvas.drawRoundRect(rect, radius, radius, fill)
            canvas.drawRoundRect(rect, radius, radius, border)
        }

        fun drawPill(
            text: String,
            rightEdge: Float? = null,
            leftEdge: Float? = null,
            centerY: Float,
            bgColor: Int,
            fgColor: Int,
            textSize: Float = 22f,
            typeface: Typeface = sansBold
        ): Float {
            val tp = textPaint(textSize, fgColor, typeface)
            val textW = tp.measureText(text)
            val padH = 24f
            val pillW = textW + padH * 2f
            val pillH = textSize + 22f
            val left = when {
                rightEdge != null -> rightEdge - pillW
                leftEdge != null -> leftEdge
                else -> contentLeft
            }
            val rect = RectF(left, centerY - pillH / 2f, left + pillW, centerY + pillH / 2f)
            val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
            canvas.drawRoundRect(rect, pillH / 2f, pillH / 2f, pillPaint)
            val fm = tp.fontMetrics
            val baseline = centerY - (fm.ascent + fm.descent) / 2f
            canvas.drawText(text, left + padH, baseline, tp)
            return pillW
        }

        fun drawEllipsized(text: String, x: Float, y: Float, maxWidth: Float, tp: TextPaint) {
            val clipped = TextUtils.ellipsize(text, tp, maxWidth.coerceAtLeast(40f), TextUtils.TruncateAt.END)
            canvas.drawText(clipped, 0, clipped.length, x, y, tp)
        }

        var cursorY = OUTER_PADDING

        // 2. Editorial Header
        val brandPaint = textPaint(24f, p.primary, monoBold).apply { letterSpacing = 0.16f }
        canvas.drawText(snapshot.brandTitle.uppercase(), cardLeft, cursorY + 28f, brandPaint)

        val titlePaint = textPaint(56f, p.onSurface, sansBold).apply { letterSpacing = -0.02f }
        drawEllipsized(snapshot.reportTitle, cardLeft, cursorY + 94f, cardWidth - 220f, titlePaint)

        drawPill(
            text = snapshot.statusBadge.uppercase(),
            rightEdge = cardRight,
            centerY = cursorY + 56f,
            bgColor = p.primaryContainer,
            fgColor = p.onPrimaryContainer,
            textSize = 22f,
            typeface = monoBold
        )

        cursorY += headerHeight + CARD_SPACING

        // 3. Hero Timepiece Card with subtle accent radial glow
        drawBoxCard(cardLeft, cursorY, cardRight, cursorY + heroCardHeight)
        canvas.save()
        val heroClipPath = android.graphics.Path().apply {
            addRoundRect(
                RectF(cardLeft, cursorY, cardRight, cursorY + heroCardHeight),
                CARD_RADIUS,
                CARD_RADIUS,
                android.graphics.Path.Direction.CW
            )
        }
        canvas.clipPath(heroClipPath)
        val heroGlowCenterX = cardRight - 140f
        val heroGlowCenterY = cursorY + 70f
        val heroGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                heroGlowCenterX,
                heroGlowCenterY,
                420f,
                intArrayOf(withAlpha(p.primary, 0.22f), withAlpha(p.primary, 0.04f), Color.TRANSPARENT),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(heroGlowCenterX, heroGlowCenterY, 420f, heroGlow)
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(p.primary, 0.14f)
            style = Paint.Style.STROKE
            strokeWidth = 2.4f
        }
        canvas.drawCircle(heroGlowCenterX, heroGlowCenterY, 190f, ringPaint)
        canvas.drawCircle(heroGlowCenterX, heroGlowCenterY, 300f, ringPaint)
        canvas.restore()

        val labelPaint = textPaint(23f, p.onSurfaceVariant, monoBold).apply { letterSpacing = 0.10f }
        drawEllipsized(snapshot.timeSpentLabel.uppercase(), contentLeft, cursorY + 64f, contentWidth - 260f, labelPaint)

        if (!snapshot.startedAtText.isNullOrBlank()) {
            val startedPaint = textPaint(22f, p.onSurfaceVariant, monoNormal)
            val startedW = startedPaint.measureText(snapshot.startedAtText)
            drawEllipsized(
                snapshot.startedAtText,
                (contentRight - startedW).coerceAtLeast(contentLeft + 340f),
                cursorY + 64f,
                contentWidth * 0.48f,
                startedPaint
            )
        }

        val heroPaint = textPaint(78f, p.onSurface, sansBold).apply { letterSpacing = -0.025f }
        drawEllipsized(snapshot.durationFormatted, contentLeft, cursorY + 178f, contentWidth, heroPaint)

        val dividerY = cursorY + 236f
        canvas.drawLine(contentLeft, dividerY, contentRight, dividerY, dividerPaint)

        val usageY = dividerY + 62f
        val usagePaint = textPaint(27f, p.onSurface, sansMedium)
        val pctColor = if (snapshot.isDailyLimitEnforced) p.error else p.primary
        val pctPaint = textPaint(30f, pctColor, monoBold)
        val pctText = "${snapshot.dailyUsagePercent.coerceIn(0, 100)}%"
        val pctWidth = pctPaint.measureText(pctText)
        drawEllipsized(snapshot.dailyUsageText, contentLeft, usageY, contentWidth - pctWidth - 24f, usagePaint)
        canvas.drawText(pctText, contentRight - pctWidth, usageY, pctPaint)

        val barTop = usageY + 26f
        val barHeight = 16f
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = p.trackColor }
        val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pctColor }
        canvas.drawRoundRect(
            RectF(contentLeft, barTop, contentRight, barTop + barHeight),
            barHeight / 2f,
            barHeight / 2f,
            trackPaint
        )
        val clampedFraction = (snapshot.dailyUsagePercent / 100f).coerceIn(0f, 1f)
        if (clampedFraction > 0f) {
            val fillWidth = (contentWidth * clampedFraction).coerceAtLeast(barHeight)
            canvas.drawRoundRect(
                RectF(contentLeft, barTop, contentLeft + fillWidth, barTop + barHeight),
                barHeight / 2f,
                barHeight / 2f,
                progressPaint
            )
        }

        cursorY += heroCardHeight + CARD_SPACING

        // 4. Asymmetric 2-Column Bento Row: Focus Summary (Left) + Obsession Mode (Right)
        val tileWidth = (cardWidth - BENTO_GAP) / 2f
        val leftTileLeft = cardLeft
        val leftTileRight = cardLeft + tileWidth
        val rightTileLeft = leftTileRight + BENTO_GAP
        val rightTileRight = cardRight
        val tileBottom = cursorY + bentoRowHeight

        // Left Bento Tile: Focus Metrics
        drawBoxCard(leftTileLeft, cursorY, leftTileRight, tileBottom, TILE_RADIUS)
        val tileContentW = tileWidth - CARD_PADDING * 2f
        val tileLabelPaint = textPaint(21f, p.onSurfaceVariant, monoBold).apply { letterSpacing = 0.08f }
        drawEllipsized(snapshot.focusCountLabel.uppercase(), leftTileLeft + CARD_PADDING, cursorY + 56f, tileContentW, tileLabelPaint)

        val bigStatPaint = textPaint(76f, p.onSurface, sansBold)
        drawEllipsized(snapshot.focusCountValue, leftTileLeft + CARD_PADDING, cursorY + 148f, tileContentW, bigStatPaint)

        val focusedLabelPaint = textPaint(23f, p.onSurfaceVariant, sansNormal)
        val focusedLabelW = focusedLabelPaint.measureText(snapshot.focusTotalLabel)
        drawEllipsized(snapshot.focusTotalLabel, leftTileLeft + CARD_PADDING, tileBottom - 44f, tileContentW * 0.5f, focusedLabelPaint)
        val focusedValPaint = textPaint(26f, p.primary, monoBold)
        drawEllipsized(
            snapshot.focusTotalValue,
            leftTileLeft + CARD_PADDING + focusedLabelW + 14f,
            tileBottom - 44f,
            tileContentW - focusedLabelW - 14f,
            focusedValPaint
        )

        // Right Bento Tile: Obsession Status
        val obsessionBg = if (snapshot.obsessionEnabled) withAlpha(p.primaryContainer, 0.55f) else p.cardBackground
        val obsessionBorder = if (snapshot.obsessionEnabled) withAlpha(p.primary, 0.55f) else p.cardBorder
        drawBoxCard(rightTileLeft, cursorY, rightTileRight, tileBottom, TILE_RADIUS, obsessionBg, obsessionBorder)

        drawPill(
            text = snapshot.obsessionStatusBadge.uppercase(),
            rightEdge = rightTileRight - CARD_PADDING,
            centerY = cursorY + 52f,
            bgColor = if (snapshot.obsessionEnabled) p.primary else p.pillBackground,
            fgColor = if (snapshot.obsessionEnabled) p.background else p.onSurfaceVariant,
            textSize = 20f,
            typeface = monoBold
        )

        val obsTitlePaint = textPaint(32f, p.onSurface, sansBold)
        drawEllipsized(snapshot.obsessionTitle, rightTileLeft + CARD_PADDING, cursorY + 126f, tileContentW, obsTitlePaint)

        val obsDetailPaint = textPaint(
            24f,
            if (snapshot.obsessionEnabled) p.primary else p.onSurfaceVariant,
            if (snapshot.obsessionEnabled) monoBold else sansNormal
        )
        drawEllipsized(snapshot.obsessionDetailText, rightTileLeft + CARD_PADDING, cursorY + 170f, tileContentW, obsDetailPaint)

        if (snapshot.obsessionEnabled && snapshot.obsessionPills.isNotEmpty()) {
            var pillX = rightTileLeft + CARD_PADDING
            val pillY = tileBottom - 48f
            snapshot.obsessionPills.take(2).forEach { pillLabel ->
                val maxLabel = if (pillLabel.length > 14) pillLabel.substringBefore(":").trim() else pillLabel
                val drawnW = drawPill(
                    text = maxLabel,
                    leftEdge = pillX,
                    centerY = pillY,
                    bgColor = withAlpha(p.background, 0.55f),
                    fgColor = p.onSurface,
                    textSize = 18f,
                    typeface = sansMedium
                )
                pillX += drawnW + 10f
            }
        }

        cursorY += bentoRowHeight + CARD_SPACING

        // 5. Focus Sessions Ledger
        val sectionLabelPaint = textPaint(22f, p.onSurfaceVariant, monoBold).apply { letterSpacing = 0.10f }
        canvas.drawText(snapshot.focusSectionTitle.uppercase(), cardLeft + 6f, cursorY + 26f, sectionLabelPaint)
        cursorY += 50f

        drawBoxCard(cardLeft, cursorY, cardRight, cursorY + sessionsListHeight, TILE_RADIUS)
        if (visibleSessions.isEmpty()) {
            val emptyPaint = textPaint(27f, p.onSurfaceVariant, sansNormal)
            drawEllipsized(snapshot.emptySessionsText, contentLeft, cursorY + 68f, contentWidth, emptyPaint)
        } else {
            var rowTop = cursorY + 14f
            val rowTitlePaint = textPaint(29f, p.onSurface, sansMedium)
            val rowSubPaint = textPaint(22f, p.onSurfaceVariant, monoNormal)
            val accentBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = p.primary }

            visibleSessions.forEachIndexed { idx, item ->
                if (idx > 0) {
                    canvas.drawLine(contentLeft, rowTop, contentRight, rowTop, dividerPaint)
                }
                canvas.drawRoundRect(
                    RectF(contentLeft, rowTop + 26f, contentLeft + 6f, rowTop + 76f),
                    3f,
                    3f,
                    accentBarPaint
                )
                val pillW = drawPill(
                    text = item.formattedDuration,
                    rightEdge = contentRight,
                    centerY = rowTop + 51f,
                    bgColor = p.pillBackground,
                    fgColor = p.onSurface,
                    textSize = 22f,
                    typeface = monoBold
                )
                val maxTextW = contentWidth - pillW - 44f
                drawEllipsized(item.title, contentLeft + 24f, rowTop + 44f, maxTextW, rowTitlePaint)
                drawEllipsized(item.formattedTime, contentLeft + 24f, rowTop + 80f, maxTextW, rowSubPaint)
                rowTop += 102f
            }

            if (hasMoreSessions && !snapshot.moreSessionsText.isNullOrBlank()) {
                val morePaint = textPaint(23f, p.onSurfaceVariant, monoNormal)
                drawEllipsized(snapshot.moreSessionsText, contentLeft, rowTop + 34f, contentWidth, morePaint)
            }
        }

        cursorY += sessionsListHeight + CARD_SPACING

        // 6. Subtle Footer
        val footerPaint = textPaint(22f, p.onSurfaceVariant, monoNormal)
        val footerW = footerPaint.measureText(snapshot.footerText)
        canvas.drawText(
            snapshot.footerText,
            (IMAGE_WIDTH - footerW) / 2f,
            cursorY + 40f,
            footerPaint
        )

        return bitmap
    }

    fun writeReportBitmapToCache(context: Context, bitmap: Bitmap): File {
        val dir = File(context.cacheDir, SHARE_DIR).apply { mkdirs() }
        val file = File(dir, SHARE_FILE_NAME)
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.flush()
        }
        return file
    }

    suspend fun shareReport(
        context: Context,
        snapshot: DisciplineReportShareSnapshot,
        chooserTitle: String
    ): Boolean {
        val imageFile = withContext(Dispatchers.IO) {
            val bitmap = renderReportBitmap(snapshot)
            try {
                writeReportBitmapToCache(context, bitmap)
            } finally {
                bitmap.recycle()
            }
        }

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            imageFile
        )

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(snapshot.reportTitle, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        val chooser = Intent.createChooser(shareIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        return runCatching {
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }
}
