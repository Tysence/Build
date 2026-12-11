package com.example.ui.screens.settings

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.widget.ActivityDayCell
import com.example.widget.BuildWidgetType
import com.example.widget.FocusWidgetDayBar
import com.example.widget.ResolvedWidgetTheme
import com.example.widget.WidgetBackgroundMode
import com.example.widget.WidgetContentStyle
import com.example.widget.WidgetCustomization
import com.example.widget.WidgetFormatters
import com.example.widget.WidgetSnapshotData
import com.example.widget.resolveWidgetTheme
import java.io.File
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Live Compose previews mirroring the exact visual design of all 3 Jetpack Glance widgets.
 */
@Composable
fun BuildWidgetLivePreview(
    type: BuildWidgetType,
    customization: WidgetCustomization,
    snapshot: WidgetSnapshotData,
    modifier: Modifier = Modifier
) {
    val systemDark = isSystemInDarkTheme()
    val theme = remember(customization, systemDark) {
        resolveWidgetTheme(customization, systemIsDark = systemDark)
    }

    val bgImageBitmap = remember(customization.backgroundMode, customization.backgroundImagePath) {
        if (customization.backgroundMode == WidgetBackgroundMode.IMAGE &&
            customization.backgroundImagePath.isNotBlank()
        ) {
            val file = File(customization.backgroundImagePath)
            if (file.exists()) {
                runCatching {
                    val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                    BitmapFactory.decodeFile(file.absolutePath, opts)?.asImageBitmap()
                }.getOrNull()
            } else {
                null
            }
        } else {
            null
        }
    }

    val shape = RoundedCornerShape(24.dp)
    val borderStroke = if (customization.showBorder) {
        BorderStroke(1.5.dp, theme.borderColor)
    } else {
        null
    }

    val showBackgroundImage = bgImageBitmap != null && customization.opacityPercent > 0

    Surface(
        shape = shape,
        color = if (showBackgroundImage || customization.opacityPercent <= 0) Color.Transparent else theme.containerColor,
        border = borderStroke,
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (showBackgroundImage && bgImageBitmap != null) {
                Image(
                    bitmap = bgImageBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                val scrimAlpha = (0.36f + (customization.opacityPercent / 100f) * 0.28f).coerceIn(0.28f, 0.70f)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = scrimAlpha))
                )
            }

            when (type) {
                BuildWidgetType.DAILY_PROGRESS -> DailyProgressPreviewContent(
                    customization = customization,
                    theme = theme,
                    snapshot = snapshot
                )
                BuildWidgetType.FOCUS_TIME -> FocusTimePreviewContent(
                    customization = customization,
                    theme = theme,
                    snapshot = snapshot
                )
                BuildWidgetType.DAILY_ACTIVITY -> DailyActivityPreviewContent(
                    customization = customization,
                    theme = theme,
                    snapshot = snapshot
                )
            }
        }
    }
}

@Composable
private fun DailyProgressPreviewContent(
    customization: WidgetCustomization,
    theme: ResolvedWidgetTheme,
    snapshot: WidgetSnapshotData
) {
    val context = LocalContext.current
    val usedMins = snapshot.todayScreenTimeMinutes.coerceAtLeast(0)
    val limitMins = snapshot.dailyLimitMinutes.coerceAtLeast(1)
    val ratio = (usedMins.toFloat() / limitMins.toFloat()).coerceIn(0f, 1f)
    val isOverLimit = usedMins > limitMins && !snapshot.isVacationToday
    val barColor = if (isOverLimit) Color(0xFFFF6B6B) else theme.accentColor

    val statusText = when {
        snapshot.isVacationToday -> stringResource(R.string.widget_status_vacation)
        isOverLimit -> stringResource(
            R.string.widget_over_limit_by,
            WidgetFormatters.formatScreenTimeCompact(usedMins - limitMins)
        )
        else -> stringResource(
            R.string.widget_remaining_today,
            WidgetFormatters.formatScreenTimeCompact((limitMins - usedMins).coerceAtLeast(0))
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.widget_daily_progress_title),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = theme.secondaryTextColor,
                maxLines = 1
            )
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(theme.mutedTrackColor.copy(alpha = 0.65f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    tint = theme.primaryTextColor,
                    modifier = Modifier.size(14.dp)
                )
            }
        }

        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = WidgetFormatters.formatScreenTimeCompact(usedMins),
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold,
                color = theme.primaryTextColor,
                maxLines = 1
            )
            Text(
                text = context.getString(
                    R.string.widget_of_daily_limit,
                    WidgetFormatters.formatScreenTimeCompact(limitMins)
                ),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = theme.secondaryTextColor,
                maxLines = 1,
                modifier = Modifier.padding(bottom = 5.dp)
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(theme.mutedTrackColor)
        ) {
            if (ratio > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(ratio.coerceIn(0.04f, 1f))
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(4.dp))
                        .background(barColor)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = statusText,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = if (isOverLimit) barColor else theme.secondaryTextColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            val rightBadge = if (customization.contentStyle == WidgetContentStyle.CARD &&
                snapshot.topAppLabel.isNotBlank()
            ) {
                "${snapshot.topAppLabel} · ${WidgetFormatters.formatScreenTimeCompact(snapshot.topAppMinutes)}"
            } else {
                "${(ratio * 100f).roundToInt().coerceIn(0, 999)}%"
            }
            Text(
                text = rightBadge,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = theme.primaryTextColor,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun FocusTimePreviewContent(
    customization: WidgetCustomization,
    theme: ResolvedWidgetTheme,
    snapshot: WidgetSnapshotData
) {
    val bars = snapshot.focusLast7Days.ifEmpty {
        listOf("T", "F", "S", "S", "M", "T", "W").map {
            FocusWidgetDayBar("", it, 0, false)
        }
    }
    val maxDaySeconds = bars.maxOfOrNull { it.seconds }?.coerceAtLeast(1) ?: 1
    val pillTrackColor = if (theme.isDarkSurface) Color(0x554B5568) else Color(0x4464748B)
    val playBtnBg = if (theme.isDarkSurface) Color(0x664B5568) else Color(0x22141418)

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = WidgetFormatters.formatFocusCompact(snapshot.focusTodaySeconds),
                fontSize = 36.sp,
                fontWeight = FontWeight.Bold,
                color = theme.primaryTextColor,
                maxLines = 1
            )
            Text(
                text = stringResource(R.string.widget_focus_today),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = theme.primaryTextColor,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(
                    R.string.widget_focus_week_row,
                    WidgetFormatters.formatFocusCompact(snapshot.focusWeekSeconds)
                ),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = theme.secondaryTextColor,
                maxLines = 1
            )
            Text(
                text = stringResource(
                    R.string.widget_focus_month_row,
                    WidgetFormatters.formatFocusCompact(snapshot.focusMonthSeconds)
                ),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = theme.secondaryTextColor,
                maxLines = 1
            )
            val footerLabel = snapshot.latestFocusSessionName.ifBlank {
                stringResource(R.string.focus_default_session_name)
            }
            Text(
                text = footerLabel,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = theme.secondaryTextColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = snapshot.focusStreakDays.toString(),
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = theme.primaryTextColor,
                        maxLines = 1
                    )
                    Text(
                        text = stringResource(R.string.widget_streak_days),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = theme.primaryTextColor,
                        maxLines = 1
                    )
                }
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(playBtnBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = theme.primaryTextColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                bars.take(7).forEach { bar ->
                    val hasActivity = bar.seconds > 0
                    val fillRatio = if (!hasActivity) {
                        0f
                    } else if (customization.contentStyle == WidgetContentStyle.CLASSIC) {
                        val scaled = (bar.seconds.toFloat() / maxDaySeconds.toFloat()).coerceIn(0.35f, 1f)
                        if (bars.count { it.seconds > 0 } <= 1) 1f else scaled
                    } else {
                        (bar.seconds.toFloat() / maxDaySeconds.toFloat()).coerceIn(0.28f, 1f)
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(10.dp)
                                .height(54.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(pillTrackColor),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            if (fillRatio > 0f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .fillMaxHeight(fillRatio)
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(theme.accentColor)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = bar.dayLetter,
                            fontSize = 10.sp,
                            fontWeight = if (bar.isToday) FontWeight.Bold else FontWeight.Medium,
                            color = if (bar.isToday) theme.primaryTextColor else theme.secondaryTextColor,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DailyActivityPreviewContent(
    customization: WidgetCustomization,
    theme: ResolvedWidgetTheme,
    snapshot: WidgetSnapshotData
) {
    val cells = snapshot.activityCells
    val showCardTitle = customization.contentStyle == WidgetContentStyle.CARD

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (showCardTitle) {
            Text(
                text = stringResource(R.string.widget_activity_card_title),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = theme.primaryTextColor,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(6.dp))
        } else {
            // Classic GitHub month labels row
            val months = remember(cells) {
                cells.filter { !it.monthLabel.isNullOrBlank() }
                    .distinctBy { it.monthLabel }
                    .takeLast(4)
                    .mapNotNull { it.monthLabel }
            }
            if (months.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    months.forEach { month ->
                        Text(
                            text = month,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Normal,
                            color = theme.secondaryTextColor,
                            maxLines = 1
                        )
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
            }
        }

        ActivityHeatmapCanvas(
            cells = cells,
            theme = theme,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )
    }
}

@Composable
private fun ActivityHeatmapCanvas(
    cells: List<ActivityDayCell>,
    theme: ResolvedWidgetTheme,
    modifier: Modifier = Modifier
) {
    val emptyColor = if (theme.isDarkSurface) Color(0xFF23252C) else Color(0xFFE3E6EE)
    val futureColor = if (theme.isDarkSurface) Color(0xFF1A1B20) else Color(0xFFEDEFF5)
    val level1Color = lerp(emptyColor, theme.accentColor, 0.42f)
    val level2Color = lerp(emptyColor, theme.accentColor, 0.78f)
    val level3Color = theme.accentColor
    val todayStrokeColor = if (theme.isDarkSurface) Color(0xFFEFF1F7) else Color(0xFF181A20)

    Canvas(modifier = modifier) {
        if (cells.isEmpty()) return@Canvas
        val numCols = (cells.maxOfOrNull { it.columnIndex } ?: 17) + 1
        val numRows = 7
        val gapRatio = 0.22f
        val cellW = size.width / (numCols + (numCols - 1) * gapRatio)
        val cellH = size.height / (numRows + (numRows - 1) * gapRatio)
        val cellSize = min(cellW, cellH).coerceAtLeast(3f)
        val gap = cellSize * gapRatio
        val totalW = numCols * cellSize + (numCols - 1) * gap
        val totalH = numRows * cellSize + (numRows - 1) * gap
        val offsetX = (size.width - totalW) / 2f
        val offsetY = (size.height - totalH) / 2f
        val radius = CornerRadius(cellSize * 0.28f, cellSize * 0.28f)
        val strokeWidth = (cellSize * 0.14f).coerceIn(1.2f, 2.6f)

        cells.forEach { cell ->
            val x = offsetX + cell.columnIndex * (cellSize + gap)
            val y = offsetY + cell.rowIndex * (cellSize + gap)
            val fill = when {
                cell.isFuture -> futureColor
                cell.level <= 0 -> emptyColor
                cell.level == 1 -> level1Color
                cell.level == 2 -> level2Color
                else -> level3Color
            }
            drawRoundRect(
                color = fill,
                topLeft = Offset(x, y),
                size = Size(cellSize, cellSize),
                cornerRadius = radius
            )
            if (cell.isToday) {
                val inset = strokeWidth / 2f
                drawRoundRect(
                    color = todayStrokeColor,
                    topLeft = Offset(x + inset, y + inset),
                    size = Size(cellSize - strokeWidth, cellSize - strokeWidth),
                    cornerRadius = radius,
                    style = Stroke(width = strokeWidth)
                )
            }
        }
    }
}
