package com.example.ui.screens.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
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
import com.example.domain.FocusChartBar
import com.example.domain.IsleDate
import com.example.domain.StreakEvolutionPoint
import com.example.ui.components.premiumClickable
import com.example.ui.theme.Clover4Shape
import com.example.ui.theme.Cookie12Shape
import com.example.ui.theme.ExpressSquircleShape
import com.example.ui.theme.IsleCard
import com.example.ui.theme.LocalIsleDesign
import com.example.ui.theme.SoftScallop6Shape
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.ceil

internal enum class ExpressBadgeTone { PRIMARY, AMBER, BLUE }

internal enum class ExpressBadgeShapeKind { COOKIE12, SCALLOP6, CLOVER4, SQUIRCLE, CIRCLE }

@Composable
internal fun badgeColorsFor(tone: ExpressBadgeTone): Pair<Color, Color> {
    val cs = MaterialTheme.colorScheme
    val isDark = LocalIsleDesign.current.isDark
    return when (tone) {
        ExpressBadgeTone.PRIMARY -> {
            val fg = cs.primary
            val bg = if (isDark) cs.primary.copy(alpha = 0.18f) else cs.primary.copy(alpha = 0.14f)
            bg to fg
        }
        ExpressBadgeTone.AMBER -> {
            val fg = if (isDark) Color(0xFFF5A623) else Color(0xFFD9820B)
            val bg = if (isDark) Color(0xFF3A2B14) else Color(0xFFFFF1D6)
            bg to fg
        }
        ExpressBadgeTone.BLUE -> {
            val fg = if (isDark) Color(0xFF4B8BFF) else Color(0xFF2B6DE8)
            val bg = if (isDark) Color(0xFF162744) else Color(0xFFE1ECFF)
            bg to fg
        }
    }
}

internal fun shapeFor(kind: ExpressBadgeShapeKind): Shape = when (kind) {
    ExpressBadgeShapeKind.COOKIE12 -> Cookie12Shape
    ExpressBadgeShapeKind.SCALLOP6 -> SoftScallop6Shape
    ExpressBadgeShapeKind.CLOVER4 -> Clover4Shape
    ExpressBadgeShapeKind.SQUIRCLE -> ExpressSquircleShape
    ExpressBadgeShapeKind.CIRCLE -> CircleShape
}

@Composable
internal fun ExpressShapeBadge(
    icon: ImageVector,
    tone: ExpressBadgeTone,
    shapeKind: ExpressBadgeShapeKind,
    size: Dp = 46.dp,
    iconSize: Dp = 22.dp,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = badgeColorsFor(tone)
    Box(
        modifier = modifier
            .size(size)
            .clip(shapeFor(shapeKind))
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
internal fun ExpressSectionHeader(
    title: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleLarge.copy(
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.2).sp
        ),
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(top = 6.dp, bottom = 2.dp)
    )
}

@Composable
internal fun ExpressStatRowCard(
    label: String,
    value: String,
    icon: ImageVector,
    tone: ExpressBadgeTone,
    shapeKind: ExpressBadgeShapeKind,
    testTag: String,
    onClick: (() -> Unit)? = null
) {
    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    val clickModifier = if (onClick != null) {
        Modifier.premiumClickable(pressedScale = 0.98f, onClick = onClick)
    } else {
        Modifier
    }

    IsleCard(
        shape = RoundedCornerShape(tokens.rowCardCornerRadius),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 80.dp)
            .then(clickModifier)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ExpressShapeBadge(
                icon = icon,
                tone = tone,
                shapeKind = shapeKind,
                size = 48.dp,
                iconSize = 23.dp
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 26.sp
                    ),
                    color = cs.onSurface,
                    maxLines = 1
                )
            }
            if (onClick != null) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = cs.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
internal fun ExpressChartCardHeader(
    title: String,
    icon: ImageVector,
    tone: ExpressBadgeTone = ExpressBadgeTone.PRIMARY,
    shapeKind: ExpressBadgeShapeKind = ExpressBadgeShapeKind.SQUIRCLE
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ExpressShapeBadge(
            icon = icon,
            tone = tone,
            shapeKind = shapeKind,
            size = 38.dp,
            iconSize = 19.dp
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.ExtraBold,
                lineHeight = 26.sp
            ),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/**
 * Horizontally scrollable GitHub-style heatmap grid with month labels across the top.
 * Auto-scrolls to the latest weeks (Sep..Dec / current month) on initial display.
 */
@Composable
internal fun ExpressYearActivityHeatmap(
    year: Int,
    today: IsleDate,
    weekStartsMonday: Boolean,
    locale: Locale,
    intensityForDate: (IsleDate) -> Float, // 0f = empty, 0.25f..1f = active intensity, -1f = vacation
    onSelectDate: ((IsleDate) -> Unit)? = null,
    testTag: String = "express_activity_heatmap"
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val jan1 = remember(year) { IsleDate(year, 1, 1) }
    val dec31 = remember(year) { IsleDate(year, 12, 31) }

    val startOffset = if (weekStartsMonday) jan1.dayOfWeekMon1() - 1 else jan1.dayOfWeekMon1() % 7
    val gridStart = remember(jan1, startOffset) { jan1.minusDays(startOffset) }
    val totalDays = remember(gridStart, dec31) { IsleDate.daysBetween(gridStart, dec31) + 1 }
    val numWeeks = remember(totalDays) { ((totalDays + 6) / 7).coerceIn(52, 54) }

    val monthLabelsByCol = remember(gridStart, numWeeks, year, locale) {
        val fmt = SimpleDateFormat("MMM", locale)
        val map = LinkedHashMap<Int, String>()
        var lastMonth = -1
        for (col in 0 until numWeeks) {
            val colStart = gridStart.plusDays(col * 7)
            val probe = if (colStart.year < year) jan1 else colStart
            if (probe.year == year && probe.month != lastMonth) {
                lastMonth = probe.month
                map[col] = fmt.format(probe.toCalendar().time)
                    .replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
            }
        }
        map
    }

    val scrollState = rememberScrollState()
    LaunchedEffect(year) {
        // Scroll to the recent end (matching Screenshot Sep..Dec) for current year
        if (year == today.year) {
            scrollState.scrollTo(scrollState.maxValue)
        } else {
            scrollState.scrollTo(0)
        }
    }

    val cellSize = 15.dp
    val cellGap = 4.dp
    val emptyCellColor = if (tokens.isDark) Color(0xFF232524) else cs.surfaceContainerHighest.copy(alpha = 0.72f)
    val futureCellColor = if (tokens.isDark) Color(0xFF1A1C1B) else cs.surfaceContainerHighest.copy(alpha = 0.36f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState)
            .testTag(testTag),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Month header strip aligned to week columns
        Row(horizontalArrangement = Arrangement.spacedBy(cellGap)) {
            for (col in 0 until numWeeks) {
                val label = monthLabelsByCol[col]
                Box(
                    modifier = Modifier.width(cellSize),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (label != null) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Visible
                        )
                    }
                }
            }
        }

        // 7-row x N-week square tiles
        Row(horizontalArrangement = Arrangement.spacedBy(cellGap)) {
            for (col in 0 until numWeeks) {
                Column(verticalArrangement = Arrangement.spacedBy(cellGap)) {
                    for (row in 0 until 7) {
                        val date = gridStart.plusDays(col * 7 + row)
                        val inYear = date.year == year
                        val isFuture = date > today
                        val intensity = if (!inYear || isFuture) 0f else intensityForDate(date)
                        val tileColor = when {
                            !inYear -> Color.Transparent
                            isFuture -> futureCellColor
                            intensity < 0f -> cs.tertiary.copy(alpha = 0.58f)
                            intensity <= 0f -> emptyCellColor
                            intensity <= 0.35f -> cs.primary.copy(alpha = 0.42f)
                            intensity <= 0.65f -> cs.primary.copy(alpha = 0.68f)
                            intensity <= 0.85f -> cs.primary.copy(alpha = 0.85f)
                            else -> cs.primary
                        }
                        val isToday = date == today
                        val tileShape = RoundedCornerShape(4.dp)

                        Box(
                            modifier = Modifier
                                .size(cellSize)
                                .clip(tileShape)
                                .background(tileColor)
                                .then(
                                    if (isToday) {
                                        Modifier.border(1.5.dp, cs.onSurface.copy(alpha = 0.85f), tileShape)
                                    } else {
                                        Modifier
                                    }
                                )
                                .then(
                                    if (onSelectDate != null && inYear && !isFuture) {
                                        Modifier.clickable { onSelectDate(date) }
                                    } else {
                                        Modifier
                                    }
                                )
                        )
                    }
                }
            }
        }
    }
}

/**
 * "Completions / Month" line chart matching Screenshot 194632 & 194652:
 * Dashed Y-axis gridlines, smooth vertical gradient under primary line, and hollow circular markers.
 */
@Composable
internal fun CompletionsPerMonthChart(
    monthlyCounts: List<Int>,
    locale: Locale,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val counts = if (monthlyCounts.size == 12) monthlyCounts else List(12) { monthlyCounts.getOrElse(it) { 0 } }
    val maxVal = (counts.maxOrNull() ?: 0).coerceAtLeast(3)
    val yStep = ceil(maxVal / 3f).toInt().coerceAtLeast(1)
    val yTop = yStep * 3
    val yTicks = listOf(yTop, yStep * 2, yStep, 0)

    val monthLabels = remember(locale) {
        (1..12).map { m -> ExpressStatsCalculator.formatShortMonthName(m, locale).take(3) }
    }
    val cardBg = if (tokens.isDark) cs.surfaceContainerLow else cs.surfaceContainerLowest
    val gridColor = cs.outlineVariant.copy(alpha = 0.45f)
    val primary = cs.primary

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(172.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .width(26.dp)
                    .fillMaxHeight()
                    .padding(vertical = 8.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.Start
            ) {
                yTicks.forEach { tick ->
                    Text(
                        text = tick.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = cs.onSurfaceVariant
                    )
                }
            }

            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(top = 12.dp, bottom = 12.dp, start = 6.dp, end = 10.dp)
            ) {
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
                            colors = listOf(primary.copy(alpha = 0.24f), Color.Transparent),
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
                            width = 2.6.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }

                // Hollow circular markers matching the reference screenshots
                val ringRadius = 4.2.dp.toPx()
                points.forEach { pt ->
                    drawCircle(
                        color = cardBg,
                        radius = ringRadius,
                        center = pt
                    )
                    drawCircle(
                        color = primary,
                        radius = ringRadius,
                        center = pt,
                        style = Stroke(width = 2.2.dp.toPx())
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 28.dp, end = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            monthLabels.forEachIndexed { idx, label ->
                // Show all 12 short labels compactly (3 letters)
                Text(
                    text = if (idx % 2 == 0 || idx == 11) label else label.take(1),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = cs.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * "When are you most consistent?" 7-day rounded vertical pill bar chart with full-height background tracks.
 */
@Composable
internal fun WeekdayConsistencyChart(
    weekdayCounts: List<Int>,
    weekStartsMonday: Boolean,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val counts = if (weekdayCounts.size == 7) weekdayCounts else List(7) { 0 }
    val maxVal = (counts.maxOrNull() ?: 0).coerceAtLeast(1)
    val labels = if (weekStartsMonday) {
        listOf(
            R.string.weekday_mon, R.string.weekday_tue, R.string.weekday_wed,
            R.string.weekday_thu, R.string.weekday_fri, R.string.weekday_sat, R.string.weekday_sun
        )
    } else {
        listOf(
            R.string.weekday_sun, R.string.weekday_mon, R.string.weekday_tue,
            R.string.weekday_wed, R.string.weekday_thu, R.string.weekday_fri, R.string.weekday_sat
        )
    }
    val trackColor = if (tokens.isDark) Color(0xFF222423) else cs.surfaceContainerHighest.copy(alpha = 0.65f)
    val gridColor = cs.outlineVariant.copy(alpha = 0.42f)
    val primary = cs.primary

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .width(24.dp)
                    .fillMaxHeight()
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = maxVal.toString(),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = cs.onSurfaceVariant
                )
                Text(
                    text = "0",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = cs.onSurfaceVariant
                )
            }

            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                val w = size.width
                val h = size.height
                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 10f), 0f)
                drawLine(
                    color = gridColor,
                    start = Offset(0f, 4.dp.toPx()),
                    end = Offset(w, 4.dp.toPx()),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = dashEffect
                )

                val slotW = w / 7f
                val barW = (slotW * 0.34f).coerceIn(8.dp.toPx(), 16.dp.toPx())
                val radius = CornerRadius(barW / 2f, barW / 2f)

                counts.forEachIndexed { idx, value ->
                    val cx = slotW * idx + slotW / 2f
                    val left = cx - barW / 2f
                    // Faint full-height background pill track
                    drawRoundRect(
                        color = trackColor,
                        topLeft = Offset(left, 0f),
                        size = Size(barW, h),
                        cornerRadius = radius
                    )
                    if (value > 0) {
                        val frac = (value.toFloat() / maxVal.toFloat()).coerceIn(0.08f, 1f)
                        val barH = (h * frac).coerceAtLeast(barW)
                        drawRoundRect(
                            color = primary,
                            topLeft = Offset(left, h - barH),
                            size = Size(barW, barH),
                            cornerRadius = radius
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 30.dp, end = 6.dp)
        ) {
            labels.forEach { res ->
                Text(
                    text = stringResource(res).take(1),
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * "Streak evolution" chart matching Screenshot 194641 & 194652:
 * Subtle dot-matrix background grid, trailing 90-day streak curve, dashed Avg reference line + label,
 * and start/end date labels below.
 */
@Composable
internal fun StreakEvolutionChart(
    points: List<StreakEvolutionPoint>,
    averageStreak: Int,
    locale: Locale,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val maxStreak = (points.maxOfOrNull { it.streak } ?: 0).coerceAtLeast(2)
    val midStreak = maxStreak / 2
    val primary = cs.primary
    val dotColor = cs.onSurfaceVariant.copy(alpha = 0.22f)
    val gridColor = cs.outlineVariant.copy(alpha = 0.42f)
    val avgLineColor = cs.onSurfaceVariant.copy(alpha = 0.65f)

    val startLabel = remember(points, locale) {
        points.firstOrNull()?.date?.formatShort(locale) ?: ""
    }
    val endLabel = remember(points, locale) {
        points.lastOrNull()?.date?.formatShort(locale) ?: ""
    }
    val avgLabel = stringResource(R.string.stats_streak_avg, averageStreak)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .width(24.dp)
                    .fillMaxHeight()
                    .padding(vertical = 8.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = maxStreak.toString(),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = cs.onSurfaceVariant
                )
                Text(
                    text = midStreak.toString(),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = cs.onSurfaceVariant
                )
                Text(
                    text = "0",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = cs.onSurfaceVariant
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(start = 6.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height

                    // Dot-matrix background matching Screenshot 194641
                    val cols = 28
                    val rows = 10
                    val dotR = 1.1.dp.toPx()
                    for (r in 0..rows) {
                        val y = h * (r.toFloat() / rows.toFloat())
                        for (c in 0..cols) {
                            val x = w * (c.toFloat() / cols.toFloat())
                            drawCircle(color = dotColor, radius = dotR, center = Offset(x, y))
                        }
                    }

                    // Dashed horizontal reference lines at top and middle
                    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 10f), 0f)
                    drawLine(gridColor, Offset(0f, 0f), Offset(w, 0f), 1.dp.toPx(), pathEffect = dashEffect)
                    drawLine(gridColor, Offset(0f, h * 0.5f), Offset(w, h * 0.5f), 1.dp.toPx(), pathEffect = dashEffect)

                    // Average dashed line
                    val avgFrac = (averageStreak.toFloat() / maxStreak.toFloat()).coerceIn(0f, 1f)
                    val avgY = (h * (1f - avgFrac) - 2.dp.toPx()).coerceIn(2.dp.toPx(), h - 2.dp.toPx())
                    drawLine(
                        color = avgLineColor,
                        start = Offset(0f, avgY),
                        end = Offset(w, avgY),
                        strokeWidth = 1.2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 7f), 0f)
                    )

                    if (points.size >= 2) {
                        val stepX = w / (points.size - 1)
                        val linePath = Path()
                        val fillPath = Path()
                        points.forEachIndexed { idx, pt ->
                            val x = idx * stepX
                            val frac = (pt.streak.toFloat() / maxStreak.toFloat()).coerceIn(0f, 1f)
                            val y = h * (1f - frac)
                            if (idx == 0) {
                                linePath.moveTo(x, y)
                                fillPath.moveTo(x, h)
                                fillPath.lineTo(x, y)
                            } else {
                                linePath.lineTo(x, y)
                                fillPath.lineTo(x, y)
                            }
                        }
                        fillPath.lineTo(w, h)
                        fillPath.close()

                        drawPath(
                            path = fillPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(primary.copy(alpha = 0.22f), Color.Transparent),
                                startY = 0f,
                                endY = h
                            )
                        )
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
                }

                // Avg label bottom-right inside chart matching Screenshot 194641
                Text(
                    text = avgLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.sp
                    ),
                    color = cs.onSurfaceVariant,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 2.dp, bottom = 6.dp)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 28.dp, end = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = startLabel,
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant
            )
            Text(
                text = endLabel,
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant
            )
        }
    }
}

/**
 * "Completion time" card matching Screenshot 194641:
 * Shows centered Green Cookie12 sparkle badge when empty, or clean time-of-day distribution bars
 * once real focus sessions have been completed.
 */
@Composable
internal fun CompletionTimeCard(
    buckets: List<Int>,
    totalTimedEvents: Int,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val safeBuckets = if (buckets.size == 4) buckets else List(4) { 0 }
    val labels = listOf(
        stringResource(R.string.stats_time_morning),
        stringResource(R.string.stats_time_afternoon),
        stringResource(R.string.stats_time_evening),
        stringResource(R.string.stats_time_night)
    )
    val trackBg = if (tokens.isDark) Color(0xFF222423) else cs.surfaceContainerHighest.copy(alpha = 0.65f)

    IsleCard(
        shape = RoundedCornerShape(tokens.cardCornerRadius),
        modifier = modifier
            .fillMaxWidth()
            .testTag("express_completion_time_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(tokens.cardPadding),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ExpressChartCardHeader(
                title = stringResource(R.string.stats_completion_time),
                icon = Icons.Outlined.Schedule,
                tone = ExpressBadgeTone.PRIMARY,
                shapeKind = ExpressBadgeShapeKind.COOKIE12
            )

            if (totalTimedEvents <= 0) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ExpressShapeBadge(
                        icon = Icons.Outlined.AutoAwesome,
                        tone = ExpressBadgeTone.PRIMARY,
                        shapeKind = ExpressBadgeShapeKind.COOKIE12,
                        size = 64.dp,
                        iconSize = 30.dp
                    )
                    Text(
                        text = stringResource(R.string.stats_completion_time_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                val maxBucket = safeBuckets.maxOrNull()?.coerceAtLeast(1) ?: 1
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    labels.forEachIndexed { idx, label ->
                        val count = safeBuckets[idx]
                        val frac = (count.toFloat() / maxBucket.toFloat()).coerceIn(0f, 1f)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                color = cs.onSurfaceVariant,
                                modifier = Modifier.width(74.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(14.dp)
                                    .clip(CircleShape)
                                    .background(trackBg)
                            ) {
                                if (count > 0) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(frac.coerceAtLeast(0.08f))
                                            .fillMaxHeight()
                                            .clip(CircleShape)
                                            .background(cs.primary)
                                    )
                                }
                            }
                            Text(
                                text = count.toString(),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = cs.onSurface,
                                textAlign = TextAlign.End,
                                modifier = Modifier.width(28.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Interactive Focus time vertical rounded-pill bar chart matching Screenshots 194617 & 194619.
 */
@Composable
internal fun FocusPeriodBarChart(
    bars: List<FocusChartBar>,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val maxSeconds = (bars.maxOfOrNull { it.seconds } ?: 0).coerceAtLeast(60)
    val maxLabel = ExpressStatsCalculator.formatFocusSeconds(maxSeconds)
    val trackColor = if (tokens.isDark) Color(0xFF222423) else cs.surfaceContainerHighest.copy(alpha = 0.65f)
    val gridColor = cs.outlineVariant.copy(alpha = 0.42f)
    val primary = cs.primary

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(152.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .width(38.dp)
                    .fillMaxHeight()
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = maxLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = cs.onSurfaceVariant,
                    maxLines = 1
                )
                Text(
                    text = "0",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = cs.onSurfaceVariant
                )
            }

            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(horizontal = 4.dp, vertical = 4.dp)
            ) {
                val w = size.width
                val h = size.height
                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 10f), 0f)
                drawLine(
                    color = gridColor,
                    start = Offset(0f, 4.dp.toPx()),
                    end = Offset(w, 4.dp.toPx()),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = dashEffect
                )

                val n = bars.size.coerceAtLeast(1)
                val slotW = w / n.toFloat()
                val barW = (slotW * 0.36f).coerceIn(7.dp.toPx(), 16.dp.toPx())
                val radius = CornerRadius(barW / 2f, barW / 2f)

                bars.forEachIndexed { idx, bar ->
                    val cx = slotW * idx + slotW / 2f
                    val left = cx - barW / 2f
                    drawRoundRect(
                        color = trackColor,
                        topLeft = Offset(left, 0f),
                        size = Size(barW, h),
                        cornerRadius = radius
                    )
                    if (bar.seconds > 0) {
                        val frac = (bar.seconds.toFloat() / maxSeconds.toFloat()).coerceIn(0.08f, 1f)
                        val barH = (h * frac).coerceAtLeast(barW)
                        drawRoundRect(
                            color = if (bar.isCurrentBucket) primary else primary.copy(alpha = 0.85f),
                            topLeft = Offset(left, h - barH),
                            size = Size(barW, barH),
                            cornerRadius = radius
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 42.dp, end = 4.dp)
        ) {
            bars.forEach { bar ->
                Text(
                    text = bar.label,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = if (bars.size > 9) 10.sp else 12.sp,
                        fontWeight = if (bar.isCurrentBucket) FontWeight.Bold else FontWeight.Normal
                    ),
                    color = if (bar.isCurrentBucket) cs.primary else cs.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}
