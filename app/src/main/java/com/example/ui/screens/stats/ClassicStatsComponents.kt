package com.example.ui.screens.stats

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.ExpressStatsCalculator
import com.example.ui.components.formatDuration
import com.example.ui.components.premiumClickable
import com.example.ui.components.rememberPremiumTick
import com.example.ui.theme.IsleCard
import com.example.ui.theme.LocalIsleDesign
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Distinct warm-to-cool palette used for Classic breakdown Donut & Ranking horizontal bars,
 * matching Screenshot 194733 (vibrant orange, golden yellow, emerald, sky blue, violet).
 */
internal val ClassicBreakdownPalette = listOf(
    Color(0xFFF97316), // Orange
    Color(0xFFFACC15), // Gold Yellow
    Color(0xFF22C55E), // Emerald
    Color(0xFF3B82F6), // Blue
    Color(0xFFA855F7)  // Violet
)

@Composable
internal fun ClassicCircleIconBadge(
    icon: ImageVector,
    tone: ExpressBadgeTone,
    size: Dp = 36.dp,
    iconSize: Dp = 18.dp,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = badgeColorsFor(tone)
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
internal fun ClassicSquareHeaderBadge(
    icon: ImageVector,
    tone: ExpressBadgeTone = ExpressBadgeTone.PRIMARY,
    size: Dp = 38.dp,
    iconSize: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = badgeColorsFor(tone)
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Classic 2-column metric grid tile matching Screenshots 194746, 194742, 194733, and 173652:
 * bordered card with circular tinted icon top-left, large bold value, and muted label below.
 */
@Composable
internal fun ClassicMetricTileCard(
    icon: ImageVector,
    tone: ExpressBadgeTone,
    value: String,
    label: String,
    testTag: String,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val clickMod = if (onClick != null) {
        Modifier.premiumClickable(pressedScale = 0.97f, onClick = onClick)
    } else {
        Modifier
    }

    IsleCard(
        shape = RoundedCornerShape(22.dp),
        modifier = modifier
            .heightIn(min = 124.dp)
            .then(clickMod)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ClassicCircleIconBadge(
                icon = icon,
                tone = tone,
                size = 36.dp,
                iconSize = 18.dp
            )
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 24.sp
                    ),
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp
                    ),
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Classic compact rounded-rectangle range switcher (Week | Month | Year) matching Screenshot 173652.
 */
@Composable
internal fun <T> ClassicCompactRangeTabs(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    tagPrefix: String,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val tick = rememberPremiumTick()
    val containerBg = if (tokens.isDark) Color(0xFF1F2121) else cs.surfaceContainerHigh

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerBg,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEachIndexed { idx, (value, label) ->
                val isSelected = value == selected
                Surface(
                    onClick = {
                        tick()
                        onSelect(value)
                    },
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSelected) cs.primary else Color.Transparent,
                    modifier = Modifier
                        .heightIn(min = 38.dp)
                        .testTag("${tagPrefix}_$idx")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold
                            ),
                            color = if (isSelected) cs.onPrimary else cs.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * Classic "Completions / Month" chart matching Screenshot 194739:
 * Solid filled circular dots, vertical gradient fill under line, dashed Avg line + "Avg X" label,
 * and highlighted primary-colored label for the active/best month.
 */
@Composable
internal fun ClassicCompletionsPerMonthChart(
    monthlyCounts: List<Int>,
    highlightMonthNumber: Int?,
    locale: Locale,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val counts = if (monthlyCounts.size == 12) monthlyCounts else List(12) { monthlyCounts.getOrElse(it) { 0 } }
    val maxVal = (counts.maxOrNull() ?: 0).coerceAtLeast(3)
    val yStep = ceil(maxVal / 3f).toInt().coerceAtLeast(1)
    val yTop = yStep * 3
    val yTicks = listOf(yTop, yStep * 2, yStep, 0)
    val avgMonthly = (counts.sum().toFloat() / 12f).roundToInt()

    val monthLabels = remember(locale) {
        (1..12).map { m -> ExpressStatsCalculator.formatShortMonthName(m, locale).take(3) }
    }
    val gridColor = cs.outlineVariant.copy(alpha = 0.40f)
    val avgColor = cs.onSurfaceVariant.copy(alpha = 0.60f)
    val primary = cs.primary
    val avgLabel = stringResource(R.string.stats_streak_avg, avgMonthly)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(174.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .width(24.dp)
                    .fillMaxHeight()
                    .padding(vertical = 8.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                yTicks.forEach { tick ->
                    Text(
                        text = tick.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = cs.onSurfaceVariant
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(top = 12.dp, bottom = 12.dp, start = 6.dp, end = 8.dp)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 10f), 0f)

                    for (i in 0..3) {
                        val y = h * (i / 3f)
                        drawLine(
                            color = gridColor,
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = dashEffect
                        )
                    }

                    // Average dashed horizontal line
                    val avgFrac = (avgMonthly.toFloat() / yTop.toFloat()).coerceIn(0f, 1f)
                    val avgY = (h * (1f - avgFrac) - 6.dp.toPx()).coerceIn(4.dp.toPx(), h - 4.dp.toPx())
                    drawLine(
                        color = avgColor,
                        start = Offset(0f, avgY),
                        end = Offset(w, avgY),
                        strokeWidth = 1.1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 7f), 0f)
                    )

                    val stepX = if (counts.size > 1) w / (counts.size - 1) else w
                    val points = counts.mapIndexed { idx, value ->
                        val x = idx * stepX
                        val ratio = (value.toFloat() / yTop.toFloat()).coerceIn(0f, 1f)
                        Offset(x, h * (1f - ratio))
                    }

                    if (points.size >= 2) {
                        val fillPath = Path().apply {
                            moveTo(points.first().x, h)
                            points.forEach { lineTo(it.x, it.y) }
                            lineTo(points.last().x, h)
                            close()
                        }
                        drawPath(
                            path = fillPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(primary.copy(alpha = 0.22f), Color.Transparent),
                                startY = 0f,
                                endY = h
                            )
                        )
                        val linePath = Path().apply {
                            moveTo(points.first().x, points.first().y)
                            for (i in 1 until points.size) {
                                lineTo(points[i].x, points[i].y)
                            }
                        }
                        drawPath(
                            path = linePath,
                            color = primary,
                            style = Stroke(
                                width = 2.4.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    }

                    // Solid filled circular markers matching Screenshot 194739
                    val dotRadius = 3.8.dp.toPx()
                    points.forEachIndexed { idx, pt ->
                        val isHighlighted = highlightMonthNumber == idx + 1 && counts[idx] > 0
                        drawCircle(
                            color = primary,
                            radius = if (isHighlighted) dotRadius * 1.35f else dotRadius,
                            center = pt
                        )
                    }
                }

                Text(
                    text = avgLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = cs.onSurfaceVariant,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 2.dp, bottom = 10.dp)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            monthLabels.forEachIndexed { idx, label ->
                val isHighlighted = highlightMonthNumber == idx + 1
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.5.sp,
                        fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.Normal
                    ),
                    color = if (isHighlighted) cs.primary else cs.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Classic open-bottom circular gauge arc for the left half of the Consistency + Weekday row
 * (Screenshot 194739 bottom-left).
 */
@Composable
internal fun ClassicConsistencyGauge(
    percent: Int,
    deltaLabel: String,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val clamped = percent.coerceIn(0, 100)
    val trackColor = if (tokens.isDark) Color(0xFF232524) else cs.surfaceContainerHighest
    val primary = cs.primary

    Box(
        modifier = modifier.size(134.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 11.dp.toPx()
            val inset = strokePx / 2f + 4.dp.toPx()
            val diameter = (size.minDimension - inset * 2f).coerceAtLeast(1f)
            val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
            val arcSize = Size(diameter, diameter)

            // Open-bottom gauge: starts at 135° (bottom-left), sweeps 270° clockwise to 45° (bottom-right)
            drawArc(
                color = trackColor,
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            if (clamped > 0) {
                val sweep = (270f * (clamped / 100f)).coerceAtLeast(12f)
                drawArc(
                    color = primary,
                    startAngle = 135f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(horizontal = 16.dp)
        ) {
            Text(
                text = "$clamped%",
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 24.sp
                ),
                color = cs.onSurface
            )
            Text(
                text = deltaLabel,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.5.sp,
                    lineHeight = 13.sp
                ),
                color = cs.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2
            )
        }
    }
}

/**
 * Classic multi-color segmented Donut Breakdown card matching Screenshot 194733 top.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ClassicBreakdownDonutCard(
    slices: List<ExpressStatsCalculator.BreakdownSlice>,
    centerValue: String,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val trackColor = if (tokens.isDark) Color(0xFF232524) else cs.surfaceContainerHighest

    IsleCard(
        shape = RoundedCornerShape(22.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("classic_breakdown_donut_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Box(
                modifier = Modifier.size(176.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokePx = 22.dp.toPx()
                    val inset = strokePx / 2f + 4.dp.toPx()
                    val diameter = (size.minDimension - inset * 2f).coerceAtLeast(1f)
                    val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
                    val arcSize = Size(diameter, diameter)

                    if (slices.isEmpty()) {
                        drawArc(
                            color = trackColor,
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )
                    } else if (slices.size == 1) {
                        drawArc(
                            color = ClassicBreakdownPalette[0],
                            startAngle = -90f,
                            sweepAngle = 359.5f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )
                    } else {
                        val total = slices.sumOf { it.totalMinutes }.coerceAtLeast(1).toFloat()
                        val gapDeg = 14f
                        var currentStart = -90f
                        slices.forEachIndexed { idx, slice ->
                            val rawSweep = (slice.totalMinutes / total) * 360f
                            val sweep = (rawSweep - gapDeg).coerceAtLeast(8f)
                            drawArc(
                                color = ClassicBreakdownPalette[idx % ClassicBreakdownPalette.size],
                                startAngle = currentStart + gapDeg / 2f,
                                sweepAngle = sweep,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokePx, cap = StrokeCap.Round)
                            )
                            currentStart += rawSweep
                        }
                    }
                }

                Text(
                    text = centerValue,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 26.sp
                    ),
                    color = cs.onSurface
                )
            }

            if (slices.isEmpty()) {
                Text(
                    text = stringResource(R.string.stats_breakdown_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    slices.forEachIndexed { idx, slice ->
                        val color = ClassicBreakdownPalette[idx % ClassicBreakdownPalette.size]
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(color)
                            )
                            Text(
                                text = slice.label,
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${slice.percent}%",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                color = cs.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Classic "Ranking" horizontal colored bar card matching Screenshot 194733 middle.
 */
@Composable
internal fun ClassicRankingCard(
    slices: List<ExpressStatsCalculator.BreakdownSlice>,
    badgeIcon: ImageVector,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val maxMins = (slices.maxOfOrNull { it.totalMinutes } ?: 1).coerceAtLeast(1)

    IsleCard(
        shape = RoundedCornerShape(22.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("classic_ranking_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.stats_ranking_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                    color = cs.onSurface
                )
                ClassicSquareHeaderBadge(icon = badgeIcon)
            }

            if (slices.isEmpty()) {
                Text(
                    text = stringResource(R.string.stats_breakdown_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    slices.forEachIndexed { idx, slice ->
                        val barColor = ClassicBreakdownPalette[idx % ClassicBreakdownPalette.size]
                        val frac = (slice.totalMinutes.toFloat() / maxMins.toFloat()).coerceIn(0.12f, 1f)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = slice.label,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = cs.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.width(86.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(frac)
                                        .fillMaxHeight()
                                        .clip(CircleShape)
                                        .background(barColor)
                                )
                            }
                            Text(
                                text = formatDuration(slice.totalMinutes),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = cs.onSurface,
                                textAlign = TextAlign.End,
                                modifier = Modifier.width(54.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
