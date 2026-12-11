package com.example.ui.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.formatDuration
import com.example.ui.components.warningAccentColor
import com.example.ui.theme.LocalIsleDesign
import kotlin.math.max
import kotlin.math.roundToInt

data class TrendChartPoint(
    val label: String,
    val detailLabel: String,
    val minutes: Int,
    val hasData: Boolean,
    val isVacation: Boolean
)

/**
 * Pure Compose Canvas interactive screen-time trend chart:
 * - Smooth area line chart with vertical translucent accent gradient
 * - Horizontal dashed daily-goal line
 * - Tap or drag to inspect any day/bucket
 */
@Composable
fun ScreenTimeTrendChart(
    points: List<TrendChartPoint>,
    goalMinutes: Int,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val warnColor = warningAccentColor()
    var selectedIndex by remember(points) { mutableIntStateOf(-1) }

    val safeGoal = goalMinutes.coerceAtLeast(15)
    val maxMinutes = remember(points, safeGoal) {
        val peak = points.maxOfOrNull { it.minutes } ?: 0
        max(safeGoal + 45, (peak * 1.18f).roundToInt()).coerceAtLeast(60)
    }

    val inspected = points.getOrNull(selectedIndex)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(tokens.rowSpacing)
    ) {
        // Header row: chart title or inspected day readout + Goal badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (inspected != null) {
                val over = inspected.hasData && !inspected.isVacation && inspected.minutes > safeGoal
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = inspected.detailLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = cs.onSurfaceVariant
                    )
                    Text(
                        text = if (inspected.hasData) formatDuration(inspected.minutes) else "0m",
                        style = MaterialTheme.typography.titleLarge,
                        color = if (over) warnColor else cs.primary
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.trend_chart_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = cs.onSurface
                    )
                    Text(
                        text = stringResource(R.string.trend_chart_tap_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(tokens.pillCornerRadius),
                color = cs.primaryContainer
            ) {
                Text(
                    text = stringResource(R.string.trend_chart_goal_label, formatDuration(safeGoal)),
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }

        // Interactive Canvas
        val lineColor = cs.primary
        val areaTop = cs.primary.copy(alpha = 0.30f)
        val areaBottom = cs.primary.copy(alpha = 0.0f)
        val gridColor = cs.outlineVariant.copy(alpha = 0.45f)
        val goalColor = cs.onSurfaceVariant.copy(alpha = 0.65f)
        val guideColor = cs.onSurface.copy(alpha = 0.25f)
        val surfaceBg = cs.surfaceContainerLow

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(152.dp)
                .testTag("trend_line_chart_canvas")
                .pointerInput(points) {
                    detectTapGestures { offset ->
                        if (points.isEmpty()) return@detectTapGestures
                        val padL = 14.dp.toPx()
                        val padR = 14.dp.toPx()
                        val plotW = (size.width - padL - padR).coerceAtLeast(1f)
                        val stepX = if (points.size > 1) plotW / (points.size - 1) else 0f
                        val idx = if (stepX > 0f) {
                            ((offset.x - padL) / stepX).roundToInt().coerceIn(0, points.lastIndex)
                        } else 0
                        selectedIndex = if (selectedIndex == idx) -1 else idx
                    }
                }
                .pointerInput(points) {
                    detectHorizontalDragGestures { change, _ ->
                        if (points.isEmpty()) return@detectHorizontalDragGestures
                        val padL = 14.dp.toPx()
                        val padR = 14.dp.toPx()
                        val plotW = (size.width - padL - padR).coerceAtLeast(1f)
                        val stepX = if (points.size > 1) plotW / (points.size - 1) else 0f
                        val idx = if (stepX > 0f) {
                            ((change.position.x - padL) / stepX).roundToInt().coerceIn(0, points.lastIndex)
                        } else 0
                        selectedIndex = idx
                    }
                }
        ) {
            val padL = 14.dp.toPx()
            val padR = 14.dp.toPx()
            val padT = 14.dp.toPx()
            val padB = 12.dp.toPx()
            val plotW = (size.width - padL - padR).coerceAtLeast(1f)
            val plotH = (size.height - padT - padB).coerceAtLeast(1f)

            fun yFor(mins: Int): Float {
                val frac = (mins.toFloat() / maxMinutes.toFloat()).coerceIn(0f, 1f)
                return padT + plotH * (1f - frac)
            }

            // Subtle horizontal reference grid
            for (step in 1..2) {
                val gy = padT + plotH * (step / 3f)
                drawLine(
                    color = gridColor,
                    start = Offset(padL, gy),
                    end = Offset(size.width - padR, gy),
                    strokeWidth = 1.dp.toPx()
                )
            }

            // Baseline
            drawLine(
                color = gridColor,
                start = Offset(padL, padT + plotH),
                end = Offset(size.width - padR, padT + plotH),
                strokeWidth = 1.dp.toPx()
            )

            // Dashed Goal Line
            val goalY = yFor(safeGoal)
            drawLine(
                color = goalColor,
                start = Offset(padL, goalY),
                end = Offset(size.width - padR, goalY),
                strokeWidth = 1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
            )

            if (points.isEmpty()) return@Canvas

            val stepX = if (points.size > 1) plotW / (points.size - 1) else 0f
            val coords = points.mapIndexed { i, p ->
                val cx = if (points.size == 1) padL + plotW / 2f else padL + i * stepX
                val cy = yFor(if (p.hasData) p.minutes else 0)
                Offset(cx, cy)
            }

            // Build smooth cubic line path & area fill path
            val linePath = Path().apply {
                moveTo(coords.first().x, coords.first().y)
                for (i in 1 until coords.size) {
                    val prev = coords[i - 1]
                    val curr = coords[i]
                    val midX = (prev.x + curr.x) / 2f
                    cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
                }
            }

            val areaPath = Path().apply {
                addPath(linePath)
                lineTo(coords.last().x, padT + plotH)
                lineTo(coords.first().x, padT + plotH)
                close()
            }

            drawPath(
                path = areaPath,
                brush = Brush.verticalGradient(
                    colors = listOf(areaTop, areaBottom),
                    startY = padT,
                    endY = padT + plotH
                )
            )

            drawPath(
                path = linePath,
                color = lineColor,
                style = Stroke(
                    width = 3.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )

            // Draw subtle dots for compact series or tapped point
            val showAllDots = points.size <= 14
            coords.forEachIndexed { i, pt ->
                val p = points[i]
                val isSel = i == selectedIndex
                if (!showAllDots && !isSel) return@forEachIndexed

                val over = p.hasData && !p.isVacation && p.minutes > safeGoal
                val dotColor = when {
                    over -> warnColor
                    p.hasData -> lineColor
                    else -> goalColor
                }

                if (isSel) {
                    drawLine(
                        color = guideColor,
                        start = Offset(pt.x, padT),
                        end = Offset(pt.x, padT + plotH),
                        strokeWidth = 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                    )
                    drawCircle(
                        color = dotColor.copy(alpha = 0.28f),
                        radius = 12.dp.toPx(),
                        center = pt
                    )
                    drawCircle(
                        color = surfaceBg,
                        radius = 6.5.dp.toPx(),
                        center = pt
                    )
                    drawCircle(
                        color = dotColor,
                        radius = 4.8.dp.toPx(),
                        center = pt
                    )
                } else {
                    drawCircle(
                        color = surfaceBg,
                        radius = 4.5.dp.toPx(),
                        center = pt
                    )
                    drawCircle(
                        color = dotColor,
                        radius = 3.dp.toPx(),
                        center = pt
                    )
                }
            }
        }

        // X-axis labels (evenly sampled so labels never overlap)
        if (points.isNotEmpty()) {
            val labelIndices = remember(points) {
                when {
                    points.size <= 7 -> points.indices.toList()
                    points.size <= 12 -> points.indices.filter { it % 2 == 0 || it == points.lastIndex }
                    else -> listOf(
                        0,
                        points.size / 4,
                        points.size / 2,
                        (points.size * 3) / 4,
                        points.lastIndex
                    ).distinct()
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                labelIndices.forEach { idx ->
                    val isSel = idx == selectedIndex
                    Text(
                        text = points[idx].label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSel) cs.primary else cs.onSurfaceVariant
                    )
                }
            }
        }
    }
}
