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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.example.ui.components.ExpressSegmentedPill
import com.example.ui.components.premiumClickable
import com.example.ui.components.rememberPremiumTick
import com.example.ui.theme.IsleCard
import com.example.ui.theme.LocalIsleDesign
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun FocusSubpageTopBar(
    onBack: () -> Unit,
    rightIcon: ImageVector,
    rightContentDescription: String,
    rightTestTag: String,
    onRightClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val tick = rememberPremiumTick()
    val buttonBg = if (tokens.isDark) cs.surfaceContainerHigh else cs.surfaceContainerLow

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            onClick = {
                tick()
                onBack()
            },
            shape = RoundedCornerShape(14.dp),
            color = buttonBg,
            modifier = Modifier
                .size(48.dp)
                .testTag("focus_subpage_back_button")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_navigate_back),
                    tint = cs.onSurface,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        Surface(
            onClick = {
                tick()
                onRightClick()
            },
            shape = RoundedCornerShape(14.dp),
            color = buttonBg,
            modifier = Modifier
                .size(48.dp)
                .testTag(rightTestTag)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = rightIcon,
                    contentDescription = rightContentDescription,
                    tint = cs.onSurface,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

/**
 * Full-screen "Focus stats" subpage matching Screenshots 194617 & 194619:
 * - Rounded-square Back (left) + History (right) top bar
 * - Bold left-aligned "Focus stats" title
 * - Hero summary card (SoftScallop6 timer badge + Total + Today / Sessions / Average session strip)
 * - Stacked breakdown cards: Week (Blue Cookie12), Month (Amber Clover4), Focus streak (Amber Cookie12 fire)
 * - "Focus time" interactive bar chart card (Week | Month | Year + < period > + bars + vs previous period)
 * - "Focus activity" scrollable GitHub-style daily heatmap card
 */
@Composable
fun FocusStatsScreen(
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

    val deltaText = when (val delta = chartData.deltaPercentVsPrevious) {
        null -> stringResource(R.string.focus_stats_vs_prev_none)
        0 -> stringResource(R.string.focus_stats_vs_prev_same)
        else -> if (delta > 0) {
            stringResource(R.string.focus_stats_vs_prev_pos, delta)
        } else {
            stringResource(R.string.focus_stats_vs_prev_neg, delta)
        }
    }

    val (_, blueFg) = badgeColorsFor(ExpressBadgeTone.BLUE)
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
            .testTag("focus_stats_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = tokens.screenGutter)
                .padding(top = 6.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            FocusSubpageTopBar(
                onBack = onBack,
                rightIcon = Icons.Outlined.History,
                rightContentDescription = stringResource(R.string.session_history_open_cd),
                rightTestTag = "focus_stats_open_history_button",
                onRightClick = onOpenSessionHistory
            )

            Text(
                text = stringResource(R.string.focus_stats_title),
                style = MaterialTheme.typography.displaySmall.copy(
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.5).sp
                ),
                color = cs.onBackground
            )

            // 1. Hero Total card with Today | Sessions | Average session footer strip
            IsleCard(
                shape = RoundedCornerShape(tokens.cardCornerRadius),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("focus_stats_hero_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        ExpressShapeBadge(
                            icon = Icons.Outlined.Timer,
                            tone = ExpressBadgeTone.PRIMARY,
                            shapeKind = ExpressBadgeShapeKind.SCALLOP6,
                            size = 62.dp,
                            iconSize = 28.dp
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.focus_stats_total),
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = cs.onSurfaceVariant
                            )
                            Text(
                                text = ExpressStatsCalculator.formatFocusSeconds(stats.totalSeconds),
                                style = MaterialTheme.typography.displaySmall.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 34.sp
                                ),
                                color = cs.onSurface
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FocusHeroMiniStat(
                            icon = Icons.Outlined.WbSunny,
                            iconTint = cs.primary,
                            value = ExpressStatsCalculator.formatFocusSeconds(stats.todaySeconds),
                            label = stringResource(R.string.focus_stats_today),
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(34.dp)
                                .background(cs.outlineVariant.copy(alpha = 0.45f))
                        )
                        FocusHeroMiniStat(
                            icon = Icons.Outlined.PlayCircle,
                            iconTint = blueFg,
                            value = stats.sessionCount.toString(),
                            label = stringResource(R.string.focus_stats_sessions),
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(34.dp)
                                .background(cs.outlineVariant.copy(alpha = 0.45f))
                        )
                        FocusHeroMiniStat(
                            icon = Icons.Outlined.MonitorHeart,
                            iconTint = cs.primary,
                            value = ExpressStatsCalculator.formatFocusSeconds(stats.averageSeconds),
                            label = stringResource(R.string.focus_stats_average_session),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 2. Stacked Breakdown Cards: Week / Month / Focus streak
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ExpressStatRowCard(
                    label = stringResource(R.string.focus_stats_week),
                    value = ExpressStatsCalculator.formatFocusSeconds(stats.weekSeconds),
                    icon = Icons.Outlined.CalendarToday,
                    tone = ExpressBadgeTone.BLUE,
                    shapeKind = ExpressBadgeShapeKind.COOKIE12,
                    testTag = "focus_stats_week_card"
                )
                ExpressStatRowCard(
                    label = stringResource(R.string.focus_stats_month),
                    value = ExpressStatsCalculator.formatFocusSeconds(stats.monthSeconds),
                    icon = Icons.Outlined.CalendarMonth,
                    tone = ExpressBadgeTone.AMBER,
                    shapeKind = ExpressBadgeShapeKind.CLOVER4,
                    testTag = "focus_stats_month_card"
                )
                ExpressStatRowCard(
                    label = stringResource(R.string.focus_stats_streak),
                    value = streakText,
                    icon = Icons.Outlined.LocalFireDepartment,
                    tone = ExpressBadgeTone.AMBER,
                    shapeKind = ExpressBadgeShapeKind.COOKIE12,
                    testTag = "focus_stats_streak_card"
                )
            }

            // 3. "Focus time" interactive period chart card
            IsleCard(
                shape = RoundedCornerShape(tokens.cardCornerRadius),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("focus_stats_chart_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(tokens.cardPadding),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    ExpressChartCardHeader(
                        title = stringResource(R.string.stats_focus_time),
                        icon = Icons.Outlined.BarChart,
                        tone = ExpressBadgeTone.PRIMARY,
                        shapeKind = ExpressBadgeShapeKind.SQUIRCLE
                    )

                    ExpressSegmentedPill(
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
                        tagPrefix = "focus_range"
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Surface(
                            onClick = { periodOffset -= 1 },
                            shape = CircleShape,
                            color = cs.surfaceContainerHigh,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("focus_chart_prev_period")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                    contentDescription = stringResource(R.string.focus_stats_prev_period),
                                    tint = cs.onSurfaceVariant
                                )
                            }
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

                        Surface(
                            onClick = { if (periodOffset < 0) periodOffset += 1 },
                            enabled = periodOffset < 0,
                            shape = CircleShape,
                            color = cs.surfaceContainerHigh.copy(alpha = if (periodOffset < 0) 1f else 0.45f),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("focus_chart_next_period")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = stringResource(R.string.focus_stats_next_period),
                                    tint = cs.onSurfaceVariant.copy(alpha = if (periodOffset < 0) 1f else 0.35f)
                                )
                            }
                        }
                    }

                    FocusPeriodBarChart(bars = chartData.bars)

                    Text(
                        text = deltaText,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = if ((chartData.deltaPercentVsPrevious ?: 0) > 0) cs.primary else cs.onSurfaceVariant
                    )
                }
            }

            // 4. "Focus activity" year heatmap card
            IsleCard(
                shape = RoundedCornerShape(tokens.cardCornerRadius),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("focus_stats_activity_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(tokens.cardPadding),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    ExpressChartCardHeader(
                        title = stringResource(R.string.focus_stats_activity_title),
                        icon = Icons.Outlined.GridView,
                        tone = ExpressBadgeTone.PRIMARY,
                        shapeKind = ExpressBadgeShapeKind.SQUIRCLE
                    )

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
                        testTag = "focus_activity_heatmap"
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun FocusHeroMiniStat(
    icon: ImageVector,
    iconTint: Color,
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                color = cs.onSurface,
                maxLines = 1
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = cs.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Unified "History" screen shared across Classic, Minimal, and Express app styles
 * (matching Screenshot 175048), automatically inheriting each style's own font via MaterialTheme.typography:
 * - Top bar: `<` back chevron left, `+` start-session action right
 * - Bold left-aligned "History" title
 * - Date-grouped headers ("Saturday, 21 Nov" left | "13 sessions · 4h 59m" right)
 * - Individual dark rounded session cards: circular tinted document badge left, bold session title +
 *   "2:33 PM · 25 min" metadata middle, accent duration + status check/cancel icon right.
 * - Tapping any session card opens a confirmation dialog to delete that session.
 */
@Composable
fun SessionHistoryScreen(
    focusSessions: List<FocusSessionEntity>,
    today: IsleDate,
    onDeleteSession: (Long) -> Unit,
    onBack: () -> Unit,
    onAddSession: () -> Unit = onBack,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales.get(0) ?: Locale.getDefault()
    val tick = rememberPremiumTick()

    var pendingDeleteSession by remember { mutableStateOf<FocusSessionEntity?>(null) }

    val groupedByDate = remember(focusSessions) {
        focusSessions.groupBy { it.dateIso }
    }
    val dateHeaderFmt = remember(locale) { SimpleDateFormat("EEEE, d MMM", locale) }
    val timeFmt = remember(context) { DateFormat.getTimeFormat(context) }

    val cardBg = if (tokens.isDark) Color(0xFF141515) else cs.surfaceContainerLow

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("session_history_screen"),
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
            // Top bar: `<` left, `+` right (matching Screenshot 175048)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        tick()
                        onBack()
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("session_history_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = stringResource(R.string.cd_navigate_back),
                        tint = cs.onBackground,
                        modifier = Modifier.size(28.dp)
                    )
                }

                IconButton(
                    onClick = {
                        tick()
                        onAddSession()
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("session_history_add_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.session_history_add_cd),
                        tint = cs.onBackground,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            // Large bold "History" title in the active style's own font
            Text(
                text = stringResource(R.string.session_history_short_title),
                style = MaterialTheme.typography.displaySmall.copy(
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.5).sp
                ),
                color = cs.onBackground,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
            )

            if (focusSessions.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = cardBg,
                    border = if (tokens.isDark) null else BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .testTag("session_history_empty_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 34.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(cs.primary.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Timer,
                                contentDescription = null,
                                tint = cs.primary,
                                modifier = Modifier.size(26.dp)
                            )
                        }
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
                groupedByDate.forEach { (dateIso, daySessions) ->
                    val parsed = IsleDate.parse(dateIso)
                    val formattedDate = remember(dateIso, locale) {
                        if (parsed != null) {
                            dateHeaderFmt.format(parsed.toCalendar().time)
                                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
                        } else {
                            dateIso
                        }
                    }
                    val dayTotalSeconds = daySessions.sumOf { it.durationSeconds.coerceAtLeast(0) }
                    val dayDurationLabel = ExpressStatsCalculator.formatFocusSeconds(dayTotalSeconds)
                    val daySummary = if (daySessions.size == 1) {
                        stringResource(R.string.session_history_day_summary_one, dayDurationLabel)
                    } else {
                        stringResource(R.string.session_history_day_summary_many, daySessions.size, dayDurationLabel)
                    }

                    // Date group header row: "Saturday, 21 Nov" left | "13 sessions · 4h 59m" right
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 2.dp, start = 4.dp, end = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = formattedDate,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            ),
                            color = cs.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = daySummary,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                            color = cs.onSurfaceVariant,
                            maxLines = 1
                        )
                    }

                    // Individual rounded session cards matching Screenshot 175048
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        daySessions.forEach { session ->
                            val displayName = session.sessionName.ifBlank {
                                stringResource(R.string.focus_default_session_name)
                            }
                            val startTimeStr = if (session.startedAtMs > 0L) {
                                timeFmt.format(Date(session.startedAtMs))
                            } else {
                                ""
                            }
                            val plannedMins = (session.plannedSeconds / 60).coerceAtLeast(1)
                            val detailSuffix = if (session.completed) {
                                stringResource(R.string.session_history_planned_min, plannedMins)
                            } else {
                                stringResource(R.string.session_history_status_stopped)
                            }
                            val subtitle = if (startTimeStr.isNotEmpty()) {
                                "$startTimeStr  ·  $detailSuffix"
                            } else {
                                detailSuffix
                            }
                            val accentColor = if (session.completed) cs.primary else Color(0xFFF5A623)

                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = cardBg,
                                border = if (tokens.isDark) null else BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.42f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(20.dp))
                                    .premiumClickable(pressedScale = 0.985f) {
                                        pendingDeleteSession = session
                                    }
                                    .testTag("session_history_item_${session.id}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    // Left circular tinted document badge
                                    Box(
                                        modifier = Modifier
                                            .size(42.dp)
                                            .clip(CircleShape)
                                            .background(accentColor.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Description,
                                            contentDescription = null,
                                            tint = accentColor,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }

                                    // Center title + start time · target duration
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            text = displayName,
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 16.sp
                                            ),
                                            color = cs.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = subtitle,
                                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                                            color = cs.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    // Right column: accent duration + status check/cancel icon
                                    Column(
                                        horizontalAlignment = Alignment.End,
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = ExpressStatsCalculator.formatFocusSeconds(session.durationSeconds),
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 16.sp
                                            ),
                                            color = accentColor,
                                            maxLines = 1
                                        )
                                        Icon(
                                            imageVector = if (session.completed) {
                                                Icons.Outlined.CheckCircle
                                            } else {
                                                Icons.Outlined.Cancel
                                            },
                                            contentDescription = stringResource(
                                                if (session.completed) {
                                                    R.string.session_history_status_completed
                                                } else {
                                                    R.string.session_history_status_stopped
                                                }
                                            ),
                                            tint = accentColor,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(28.dp))
        }
    }

    val sessionToDelete = pendingDeleteSession
    if (sessionToDelete != null) {
        val displayName = sessionToDelete.sessionName.ifBlank {
            stringResource(R.string.focus_default_session_name)
        }
        val durationStr = ExpressStatsCalculator.formatFocusSeconds(sessionToDelete.durationSeconds)
        AlertDialog(
            onDismissRequest = { pendingDeleteSession = null },
            title = {
                Text(text = stringResource(R.string.session_history_delete_confirm_title))
            },
            text = {
                Text(
                    text = stringResource(
                        R.string.session_history_delete_confirm_body,
                        displayName,
                        durationStr
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        tick()
                        onDeleteSession(sessionToDelete.id)
                        pendingDeleteSession = null
                    },
                    modifier = Modifier.testTag("session_delete_confirm_${sessionToDelete.id}")
                ) {
                    Text(
                        text = stringResource(R.string.session_history_delete_cd),
                        color = cs.error
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDeleteSession = null },
                    modifier = Modifier.testTag("session_delete_cancel")
                ) {
                    Text(text = stringResource(R.string.action_cancel))
                }
            }
        )
    }
}
