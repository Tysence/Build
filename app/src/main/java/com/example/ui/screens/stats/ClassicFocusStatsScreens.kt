package com.example.ui.screens.stats

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.FocusSessionEntity
import com.example.domain.ExpressStatsCalculator
import com.example.domain.FocusChartRange
import com.example.domain.IsleDate
import com.example.ui.components.rememberPremiumTick
import com.example.ui.theme.IsleCard
import com.example.ui.theme.LocalIsleDesign
import java.util.Date
import java.util.Locale

private enum class ClassicSessionFilter { ALL, COMPLETED, STOPPED }

@Composable
private fun ClassicSubpageInlineHeader(
    title: String,
    onBack: () -> Unit,
    rightIcon: ImageVector,
    rightContentDescription: String,
    rightTestTag: String,
    onRightClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val tick = rememberPremiumTick()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = {
                tick()
                onBack()
            },
            modifier = Modifier
                .size(48.dp)
                .testTag("classic_focus_subpage_back")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                contentDescription = stringResource(R.string.cd_navigate_back),
                tint = cs.onBackground,
                modifier = Modifier.size(28.dp)
            )
        }

        Spacer(modifier = Modifier.width(4.dp))

        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium.copy(
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.3).sp
            ),
            color = cs.onBackground,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        IconButton(
            onClick = {
                tick()
                onRightClick()
            },
            modifier = Modifier
                .size(48.dp)
                .testTag(rightTestTag)
        ) {
            Icon(
                imageVector = rightIcon,
                contentDescription = rightContentDescription,
                tint = cs.onBackground,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

/**
 * Classic-style "Focus stats" screen matching Screenshots 173652 & 173654:
 * - Inline header: `<  Focus stats` left + History icon right
 * - 2×3 bordered metric cards: Today / Week, Month / Total, Sessions / Average session
 * - Full-width "Focus streak" banner row card with right-aligned "X days"
 * - "Focus time" card with rounded-square bar-chart badge, compact Week|Month|Year tabs,
 *   `< This week / No sessions >` switcher, and vertical pill bar chart
 * - "Focus activity" card with rounded-square grid badge and scrollable daily heatmap
 */
@Composable
fun ClassicFocusStatsScreen(
    focusSessions: List<FocusSessionEntity>,
    today: IsleDate,
    weekStartsMonday: Boolean,
    onBack: () -> Unit,
    onOpenSessionHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val locale = LocalConfiguration.current.locales.get(0) ?: Locale.getDefault()

    var chartRange by remember { mutableStateOf(FocusChartRange.WEEK) }
    var periodOffset by remember { mutableIntStateOf(0) }

    val stats = remember(focusSessions, today, weekStartsMonday) {
        ExpressStatsCalculator.computeFocusStats(focusSessions, today, weekStartsMonday)
    }
    val chartData = remember(focusSessions, chartRange, periodOffset, today, weekStartsMonday, locale) {
        ExpressStatsCalculator.computeFocusPeriodChart(
            sessions = focusSessions,
            range = chartRange,
            periodOffset = periodOffset,
            today = today,
            weekStartsMonday = weekStartsMonday,
            locale = locale
        )
    }

    val periodTitle = when {
        periodOffset == 0 && chartRange == FocusChartRange.WEEK -> stringResource(R.string.focus_stats_this_week)
        periodOffset == 0 && chartRange == FocusChartRange.MONTH -> stringResource(R.string.focus_stats_this_month)
        periodOffset == 0 && chartRange == FocusChartRange.YEAR -> stringResource(R.string.focus_stats_this_year)
        chartRange == FocusChartRange.WEEK -> "${chartData.periodStart.formatShort(locale)} – ${chartData.periodEnd.formatShort(locale)}"
        chartRange == FocusChartRange.MONTH -> chartData.periodStart.formatMonthYear(locale)
        else -> chartData.periodStart.year.toString()
    }

    val periodSubtitle = when {
        chartData.sessionCount == 0 -> stringResource(R.string.focus_stats_no_sessions)
        chartData.sessionCount == 1 -> stringResource(
            R.string.focus_stats_period_summary_one,
            ExpressStatsCalculator.formatFocusSeconds(chartData.totalSeconds)
        )
        else -> stringResource(
            R.string.focus_stats_period_summary_many,
            ExpressStatsCalculator.formatFocusSeconds(chartData.totalSeconds),
            chartData.sessionCount
        )
    }

    val streakText = if (stats.focusStreakDays == 1) {
        stringResource(R.string.focus_stats_streak_days_one, 1)
    } else {
        stringResource(R.string.focus_stats_streak_days_many, stats.focusStreakDays)
    }

    val maxDailyFocusSec = remember(stats.dailySecondsByIso) {
        (stats.dailySecondsByIso.values.maxOrNull() ?: 0).coerceAtLeast(1500)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("classic_focus_stats_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = tokens.screenGutter)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ClassicSubpageInlineHeader(
                title = stringResource(R.string.focus_stats_title),
                onBack = onBack,
                rightIcon = Icons.Outlined.History,
                rightContentDescription = stringResource(R.string.session_history_open_cd),
                rightTestTag = "classic_focus_stats_open_history",
                onRightClick = onOpenSessionHistory
            )

            // Row 1: Today | Week
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ClassicMetricTileCard(
                    icon = Icons.Outlined.WbSunny,
                    tone = ExpressBadgeTone.PRIMARY,
                    value = ExpressStatsCalculator.formatFocusSeconds(stats.todaySeconds),
                    label = stringResource(R.string.focus_stats_today),
                    testTag = "classic_focus_today_tile",
                    modifier = Modifier.weight(1f)
                )
                ClassicMetricTileCard(
                    icon = Icons.Outlined.CalendarToday,
                    tone = ExpressBadgeTone.BLUE,
                    value = ExpressStatsCalculator.formatFocusSeconds(stats.weekSeconds),
                    label = stringResource(R.string.focus_stats_week),
                    testTag = "classic_focus_week_tile",
                    modifier = Modifier.weight(1f)
                )
            }

            // Row 2: Month | Total
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ClassicMetricTileCard(
                    icon = Icons.Outlined.CalendarMonth,
                    tone = ExpressBadgeTone.AMBER,
                    value = ExpressStatsCalculator.formatFocusSeconds(stats.monthSeconds),
                    label = stringResource(R.string.focus_stats_month),
                    testTag = "classic_focus_month_tile",
                    modifier = Modifier.weight(1f)
                )
                ClassicMetricTileCard(
                    icon = Icons.Outlined.Timer,
                    tone = ExpressBadgeTone.PRIMARY,
                    value = ExpressStatsCalculator.formatFocusSeconds(stats.totalSeconds),
                    label = stringResource(R.string.focus_stats_total),
                    testTag = "classic_focus_total_tile",
                    modifier = Modifier.weight(1f)
                )
            }

            // Row 3: Sessions | Average session
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ClassicMetricTileCard(
                    icon = Icons.Outlined.PlayCircle,
                    tone = ExpressBadgeTone.PRIMARY,
                    value = stats.sessionCount.toString(),
                    label = stringResource(R.string.focus_stats_sessions),
                    testTag = "classic_focus_sessions_tile",
                    modifier = Modifier.weight(1f)
                )
                ClassicMetricTileCard(
                    icon = Icons.Outlined.MonitorHeart,
                    tone = ExpressBadgeTone.BLUE,
                    value = ExpressStatsCalculator.formatFocusSeconds(stats.averageSeconds),
                    label = stringResource(R.string.focus_stats_average_session),
                    testTag = "classic_focus_avg_tile",
                    modifier = Modifier.weight(1f)
                )
            }

            // Full-width Focus streak card
            IsleCard(
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("classic_focus_streak_row")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ClassicCircleIconBadge(
                        icon = Icons.Outlined.LocalFireDepartment,
                        tone = ExpressBadgeTone.AMBER,
                        size = 36.dp,
                        iconSize = 18.dp
                    )
                    Text(
                        text = stringResource(R.string.focus_stats_streak),
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        color = cs.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = streakText,
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 22.sp
                        ),
                        color = cs.onSurface
                    )
                }
            }

            // "Focus time" card
            IsleCard(
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("classic_focus_time_chart_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.stats_focus_time),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                            color = cs.onSurface
                        )
                        ClassicSquareHeaderBadge(icon = Icons.Outlined.BarChart)
                    }

                    ClassicCompactRangeTabs(
                        options = listOf(
                            FocusChartRange.WEEK to stringResource(R.string.focus_stats_range_week),
                            FocusChartRange.MONTH to stringResource(R.string.focus_stats_range_month),
                            FocusChartRange.YEAR to stringResource(R.string.focus_stats_range_year)
                        ),
                        selected = chartRange,
                        onSelect = { next ->
                            if (next != chartRange) {
                                chartRange = next
                                periodOffset = 0
                            }
                        },
                        tagPrefix = "classic_focus_range"
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(
                            onClick = { periodOffset -= 1 },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("classic_focus_prev_period")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                contentDescription = stringResource(R.string.focus_stats_prev_period),
                                tint = cs.onSurfaceVariant
                            )
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = periodTitle,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = cs.primary
                            )
                            Text(
                                text = periodSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                        }

                        IconButton(
                            onClick = { if (periodOffset < 0) periodOffset += 1 },
                            enabled = periodOffset < 0,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("classic_focus_next_period")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = stringResource(R.string.focus_stats_next_period),
                                tint = cs.onSurfaceVariant.copy(alpha = if (periodOffset < 0) 1f else 0.35f)
                            )
                        }
                    }

                    FocusPeriodBarChart(bars = chartData.bars)
                }
            }

            // "Focus activity" card
            IsleCard(
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("classic_focus_activity_card")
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
                            text = stringResource(R.string.focus_stats_activity_title),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                            color = cs.onSurface
                        )
                        ClassicSquareHeaderBadge(icon = Icons.Outlined.GridView)
                    }

                    ExpressYearActivityHeatmap(
                        year = today.year,
                        today = today,
                        weekStartsMonday = weekStartsMonday,
                        locale = locale,
                        intensityForDate = { date ->
                            val secs = stats.dailySecondsByIso[date.toIso()] ?: 0
                            if (secs <= 0) 0f
                            else (secs.toFloat() / maxDailyFocusSec.toFloat()).coerceIn(0.30f, 1f)
                        },
                        testTag = "classic_focus_activity_heatmap"
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

/**
 * Classic-style "Session history" screen matching Classic's inline top bar, bordered cards,
 * circular icon badges, and compact rounded-rect filter chips.
 */
@Composable
fun ClassicSessionHistoryScreen(
    focusSessions: List<FocusSessionEntity>,
    today: IsleDate,
    onDeleteSession: (Long) -> Unit,
    onBack: () -> Unit,
    onOpenFocusStats: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales.get(0) ?: Locale.getDefault()
    val tick = rememberPremiumTick()

    var filter by remember { mutableStateOf(ClassicSessionFilter.ALL) }

    val filteredSessions = remember(focusSessions, filter) {
        when (filter) {
            ClassicSessionFilter.ALL -> focusSessions
            ClassicSessionFilter.COMPLETED -> focusSessions.filter { it.completed }
            ClassicSessionFilter.STOPPED -> focusSessions.filter { !it.completed }
        }
    }

    val groupedByDate = remember(filteredSessions) {
        filteredSessions.groupBy { it.dateIso }
    }

    val totalSeconds = remember(focusSessions) {
        focusSessions.sumOf { it.durationSeconds.coerceAtLeast(0) }
    }
    val completedCount = remember(focusSessions) { focusSessions.count { it.completed } }
    val completionRate = if (focusSessions.isEmpty()) 0 else (completedCount * 100) / focusSessions.size

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("classic_session_history_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = tokens.screenGutter)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ClassicSubpageInlineHeader(
                title = stringResource(R.string.session_history_title),
                onBack = onBack,
                rightIcon = Icons.Outlined.BarChart,
                rightContentDescription = stringResource(R.string.focus_stats_open_cd),
                rightTestTag = "classic_session_history_open_stats",
                onRightClick = onOpenFocusStats
            )

            // Summary strip card
            IsleCard(
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ClassicHistorySummaryMetric(
                        value = focusSessions.size.toString(),
                        label = stringResource(R.string.focus_stats_sessions),
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(28.dp)
                            .background(cs.outlineVariant.copy(alpha = 0.45f))
                    )
                    ClassicHistorySummaryMetric(
                        value = ExpressStatsCalculator.formatFocusSeconds(totalSeconds),
                        label = stringResource(R.string.focus_stats_total),
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(28.dp)
                            .background(cs.outlineVariant.copy(alpha = 0.45f))
                    )
                    ClassicHistorySummaryMetric(
                        value = "$completionRate%",
                        label = stringResource(R.string.stats_completion_rate),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Classic compact filter tabs
            ClassicCompactRangeTabs(
                options = listOf(
                    ClassicSessionFilter.ALL to stringResource(R.string.session_history_filter_all),
                    ClassicSessionFilter.COMPLETED to stringResource(R.string.session_history_filter_completed),
                    ClassicSessionFilter.STOPPED to stringResource(R.string.session_history_filter_stopped)
                ),
                selected = filter,
                onSelect = { filter = it },
                tagPrefix = "classic_session_filter"
            )

            if (filteredSessions.isEmpty()) {
                IsleCard(
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("classic_session_history_empty")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ClassicCircleIconBadge(
                            icon = Icons.Outlined.Timer,
                            tone = ExpressBadgeTone.PRIMARY,
                            size = 54.dp,
                            iconSize = 26.dp
                        )
                        Text(
                            text = stringResource(R.string.session_history_empty_title),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = cs.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = stringResource(R.string.session_history_empty_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                val yesterday = remember(today) { today.minusDays(1) }
                val timeFmt = remember(context) { DateFormat.getTimeFormat(context) }

                groupedByDate.forEach { (dateIso, daySessions) ->
                    val parsed = IsleDate.parse(dateIso)
                    val dateHeader = when (parsed) {
                        today -> stringResource(R.string.session_history_today)
                        yesterday -> stringResource(R.string.session_history_yesterday)
                        null -> dateIso
                        else -> parsed.formatMedium(locale)
                    }

                    Text(
                        text = dateHeader.uppercase(locale),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.8.sp
                        ),
                        color = cs.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp, start = 2.dp)
                    )

                    IsleCard(
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            daySessions.forEachIndexed { idx, session ->
                                val displayName = session.sessionName.ifBlank {
                                    stringResource(R.string.focus_default_session_name)
                                }
                                val timeRange = if (session.startedAtMs > 0L && session.endedAtMs > 0L) {
                                    "${timeFmt.format(Date(session.startedAtMs))} – ${timeFmt.format(Date(session.endedAtMs))}"
                                } else {
                                    ""
                                }
                                val statusColor = if (session.completed) cs.primary else Color(0xFFF5A623)

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp)
                                        .testTag("classic_session_item_${session.id}"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    ClassicCircleIconBadge(
                                        icon = if (session.completed) Icons.Rounded.CheckCircle else Icons.Rounded.StopCircle,
                                        tone = if (session.completed) ExpressBadgeTone.PRIMARY else ExpressBadgeTone.AMBER,
                                        size = 38.dp,
                                        iconSize = 19.dp
                                    )

                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            text = displayName,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = cs.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            if (timeRange.isNotEmpty()) {
                                                Text(
                                                    text = timeRange,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = cs.onSurfaceVariant
                                                )
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = statusColor.copy(alpha = 0.14f),
                                                border = BorderStroke(0.8.dp, statusColor.copy(alpha = 0.35f))
                                            ) {
                                                Text(
                                                    text = stringResource(
                                                        if (session.completed) {
                                                            R.string.session_history_status_completed
                                                        } else {
                                                            R.string.session_history_status_stopped
                                                        }
                                                    ),
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontWeight = FontWeight.SemiBold,
                                                        fontSize = 10.sp
                                                    ),
                                                    color = statusColor,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }

                                    Text(
                                        text = ExpressStatsCalculator.formatFocusSeconds(session.durationSeconds),
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                        color = cs.onSurface
                                    )

                                    IconButton(
                                        onClick = {
                                            tick()
                                            onDeleteSession(session.id)
                                        },
                                        modifier = Modifier.testTag("classic_session_delete_${session.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = stringResource(R.string.session_history_delete_cd),
                                            tint = cs.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }

                                if (idx < daySessions.lastIndex) {
                                    HorizontalDivider(
                                        color = cs.outlineVariant.copy(alpha = 0.35f),
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ClassicHistorySummaryMetric(
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
            color = cs.onSurface,
            maxLines = 1
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = cs.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
