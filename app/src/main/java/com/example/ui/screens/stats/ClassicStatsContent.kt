package com.example.ui.screens.stats

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.outlined.Adjust
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Percent
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.ExpressStatsCalculator
import com.example.domain.IsleDate
import com.example.ui.IsleUiState
import com.example.ui.components.formatDuration
import com.example.ui.components.premiumFadeScaleTransform
import com.example.ui.components.premiumVerticalTickTransform
import com.example.ui.components.rememberPremiumTick
import com.example.ui.screens.DayDetailSheetContent
import com.example.ui.screens.MyIslandOverviewCard
import com.example.ui.screens.discipline.DisciplineReportTopBarButton
import com.example.ui.theme.IsleCard
import com.example.ui.theme.LocalIsleDesign
import java.util.Locale

private enum class ClassicStatsSubpage { MAIN, FOCUS_STATS, SESSION_HISTORY }

private enum class ClassicConsistencyWindow(val days: Int, val labelRes: Int) {
    DAYS_7(7, R.string.stats_window_7d),
    DAYS_30(30, R.string.stats_window_30d),
    DAYS_90(90, R.string.stats_window_90d),
    YEAR(365, R.string.stats_window_year)
}

/**
 * Classic-style Statistics experience matching the Classic reference screenshots:
 * Single continuous vertical feed (no Overview / Activity tab switcher):
 * - Left-aligned bold "Statistics" header, My Island hero card, Category chips, compact year switcher
 * - Year activity heatmap card
 * - 2x2 Primary Metric Grid (Completions, Best streak, Current streak, Completion rate)
 * - Times completed card with check header badge and 4 divider rows
 * - 1x2 Focus Quick Cards (Focus time -> ClassicFocusStatsScreen, Sessions -> ClassicSessionHistoryScreen)
 * - Highlighted PERFECT DAY STREAK banner card
 * - Streak evolution dot-matrix chart card
 * - Completions / Month solid-dot line chart card
 * - Side-by-side 2-column Consistency gauge + When are you most consistent? weekday bars
 * - Multi-color Breakdown Donut card + Ranking horizontal bar card
 * - OVERVIEW section with 2x2 Secondary Metric Grid (Active days, Perfect days, Per week, Best month)
 *
 * Used EXCLUSIVELY when [com.example.ui.theme.DesignStyle.CLASSIC] is active.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClassicStatsContent(
    state: IsleUiState,
    onOpenIslandTab: () -> Unit,
    onOpenFocusTimer: () -> Unit = {},
    onDeleteFocusSession: (Long) -> Unit,
    onSubpageActiveChange: (Boolean) -> Unit,
    showDisciplineReportButton: Boolean = false,
    onOpenDisciplineReport: () -> Unit = {}
) {
    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    val today = state.todayDate
    val locale = LocalConfiguration.current.locales.get(0) ?: Locale.getDefault()
    val weekStartsMonday = state.prefs.weekStartsMonday
    val tick = rememberPremiumTick()

    var subpage by remember { mutableStateOf(ClassicStatsSubpage.MAIN) }
    var selectedYear by remember { mutableIntStateOf(today.year) }
    var consistencyWindow by remember { mutableStateOf(ClassicConsistencyWindow.DAYS_7) }
    var showWindowMenu by remember { mutableStateOf(false) }
    var inspectedDate by remember { mutableStateOf<IsleDate?>(null) }

    LaunchedEffect(subpage) {
        onSubpageActiveChange(subpage != ClassicStatsSubpage.MAIN)
    }
    DisposableEffect(Unit) {
        onDispose { onSubpageActiveChange(false) }
    }

    if (subpage != ClassicStatsSubpage.MAIN) {
        BackHandler { subpage = ClassicStatsSubpage.MAIN }
    }

    val mainScrollState = rememberScrollState()

    AnimatedContent(
        targetState = subpage,
        transitionSpec = {
            tokens.motion.screenPushPopTransform(
                forward = targetState.ordinal > initialState.ordinal
            )
        },
        label = "classic_stats_subpage"
    ) { page ->
        when (page) {
            ClassicStatsSubpage.FOCUS_STATS -> {
                ClassicFocusStatsScreen(
                    focusSessions = state.focusSessions,
                    today = today,
                    weekStartsMonday = weekStartsMonday,
                    onBack = { subpage = ClassicStatsSubpage.MAIN },
                    onOpenSessionHistory = { subpage = ClassicStatsSubpage.SESSION_HISTORY }
                )
            }

            ClassicStatsSubpage.SESSION_HISTORY -> {
                SessionHistoryScreen(
                    focusSessions = state.focusSessions,
                    today = today,
                    onDeleteSession = onDeleteFocusSession,
                    onBack = { subpage = ClassicStatsSubpage.MAIN },
                    onAddSession = onOpenFocusTimer
                )
            }

            ClassicStatsSubpage.MAIN -> {
                val categoryFilteredHistory = state.history
                val historyByIso = remember(categoryFilteredHistory) {
                    categoryFilteredHistory.associateBy { it.dateIso }
                }

                val filteredTodayApps = state.todayApps

                val consistencyComparison = remember(
                    categoryFilteredHistory, selectedYear, consistencyWindow, today
                ) {
                    ExpressStatsCalculator.computeConsistencyComparison(
                        records = categoryFilteredHistory,
                        year = selectedYear,
                        today = today,
                        windowDays = consistencyWindow.days
                    )
                }

                val overview = remember(
                    categoryFilteredHistory, selectedYear, today, weekStartsMonday,
                    state.prefs.last12Months, state.prefs.vacationMode
                ) {
                    ExpressStatsCalculator.computeOverviewMetrics(
                        records = categoryFilteredHistory,
                        selectedYear = selectedYear,
                        today = today,
                        weekStartsMonday = weekStartsMonday,
                        last12MonthsMode = state.prefs.last12Months,
                        vacationActiveToday = state.prefs.vacationMode
                    )
                }

                val activity = remember(
                    categoryFilteredHistory, state.focusSessions, selectedYear, today, weekStartsMonday
                ) {
                    ExpressStatsCalculator.computeActivityMetrics(
                        records = categoryFilteredHistory,
                        focusSessions = state.focusSessions,
                        selectedYear = selectedYear,
                        today = today,
                        weekStartsMonday = weekStartsMonday
                    )
                }

                val focusSummary = remember(state.focusSessions, today, weekStartsMonday) {
                    ExpressStatsCalculator.computeFocusStats(
                        sessions = state.focusSessions,
                        today = today,
                        weekStartsMonday = weekStartsMonday
                    )
                }

                val topAppsBreakdown = remember(
                    categoryFilteredHistory, filteredTodayApps, selectedYear, today
                ) {
                    ExpressStatsCalculator.computeTopAppsBreakdown(
                        records = categoryFilteredHistory,
                        todayApps = filteredTodayApps,
                        selectedYear = selectedYear,
                        today = today,
                        maxSlices = 5
                    )
                }

                val minSelectableYear = remember(state.history, today) {
                    val earliest = state.history.mapNotNull { IsleDate.parse(it.dateIso)?.year }.minOrNull()
                    minOf(earliest ?: today.year, today.year - 1)
                }

                val bestMonthFullLabel = overview.bestMonthNumber?.let {
                    ExpressStatsCalculator.formatFullMonthName(it, locale)
                } ?: "—"
                val perWeekFormatted = String.format(locale, "%.1f", overview.perWeek)
                val highlightMonthNumber = overview.bestMonthNumber
                    ?: if (selectedYear == today.year) today.month else null
                val breakdownTotalMinutes = remember(topAppsBreakdown) {
                    topAppsBreakdown.sumOf { it.totalMinutes }
                }
                val donutCenterText = if (breakdownTotalMinutes > 0) {
                    formatDuration(breakdownTotalMinutes)
                } else {
                    "0m"
                }

                val deltaLabel = when {
                    consistencyComparison.deltaPercent > 0 ->
                        stringResource(R.string.stats_vs_previous_pos, consistencyComparison.deltaPercent)
                    consistencyComparison.deltaPercent < 0 ->
                        stringResource(R.string.stats_vs_previous_neg, consistencyComparison.deltaPercent)
                    else -> stringResource(R.string.stats_vs_previous_same)
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("classic_stats_screen"),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 600.dp)
                            .fillMaxSize()
                            .verticalScroll(mainScrollState)
                            .padding(horizontal = tokens.screenGutter)
                            .padding(top = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // 1. Left-aligned bold "Statistics" header with right-top Discipline Report button when active
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.stats_title),
                                style = MaterialTheme.typography.headlineLarge.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = (-0.4).sp
                                ),
                                color = cs.onBackground,
                                modifier = Modifier.weight(1f)
                            )
                            if (showDisciplineReportButton) {
                                DisciplineReportTopBarButton(
                                    onClick = onOpenDisciplineReport
                                )
                            }
                        }

                        // 2. Deep-navy "My island" hero card
                        MyIslandOverviewCard(
                            state = state,
                            onClick = onOpenIslandTab
                        )

                        // 3. Centered compact year switcher: (<)  2026  (>)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val canPrevYear = selectedYear > minSelectableYear
                            Surface(
                                onClick = {
                                    if (canPrevYear) {
                                        tick()
                                        selectedYear -= 1
                                    }
                                },
                                enabled = canPrevYear,
                                shape = CircleShape,
                                color = if (tokens.isDark) Color(0xFF1A1C1B) else cs.surfaceContainerHigh,
                                border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("classic_stats_prev_year")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                        contentDescription = stringResource(R.string.stats_prev_year),
                                        tint = if (canPrevYear) cs.onSurface else cs.onSurfaceVariant.copy(alpha = 0.35f),
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }

                            AnimatedContent(
                                targetState = selectedYear,
                                transitionSpec = {
                                    premiumVerticalTickTransform(
                                        forward = targetState >= initialState,
                                        reduceMotion = tokens.reduceMotion
                                    )
                                },
                                label = "classic_year_tick"
                            ) { yr ->
                                Text(
                                    text = yr.toString(),
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 20.sp
                                    ),
                                    color = cs.onBackground,
                                    modifier = Modifier.testTag("classic_stats_year_label")
                                )
                            }

                            val canNextYear = selectedYear < today.year
                            Surface(
                                onClick = {
                                    if (canNextYear) {
                                        tick()
                                        selectedYear += 1
                                    }
                                },
                                enabled = canNextYear,
                                shape = CircleShape,
                                color = if (tokens.isDark) Color(0xFF1A1C1B) else cs.surfaceContainerHigh,
                                border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("classic_stats_next_year")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = stringResource(R.string.stats_next_year),
                                        tint = if (canNextYear) cs.onSurface else cs.onSurfaceVariant.copy(alpha = 0.35f),
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }

                        // 5. Year Activity Heatmap Card (clean card without inner title)
                        IsleCard(
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("classic_year_heatmap_card")
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 16.dp)
                            ) {
                                ExpressYearActivityHeatmap(
                                    year = selectedYear,
                                    today = today,
                                    weekStartsMonday = weekStartsMonday,
                                    locale = locale,
                                    intensityForDate = { date ->
                                        val rec = historyByIso[date.toIso()]
                                        when {
                                            rec == null -> 0f
                                            rec.isVacation -> -1f
                                            !com.example.domain.StreakCalculator.isCompletedRecord(rec, today) -> 0f
                                            !rec.isUnderGoal -> 0f
                                            else -> {
                                                val goal = rec.goalMinutes.coerceAtLeast(1)
                                                val ratio = rec.screenTimeMinutes.toFloat() / goal.toFloat()
                                                when {
                                                    ratio <= 0.35f -> 1f
                                                    ratio <= 0.65f -> 0.8f
                                                    ratio <= 0.85f -> 0.6f
                                                    else -> 0.4f
                                                }
                                            }
                                        }
                                    },
                                    onSelectDate = { inspectedDate = it },
                                    testTag = "classic_year_heatmap"
                                )
                            }
                        }

                        // 6. 2x2 Primary Metric Grid
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                ClassicMetricTileCard(
                                    icon = Icons.Outlined.Tag,
                                    tone = ExpressBadgeTone.PRIMARY,
                                    value = overview.completions.toString(),
                                    label = stringResource(R.string.stats_completions_label),
                                    testTag = "classic_tile_completions",
                                    modifier = Modifier.weight(1f)
                                )
                                ClassicMetricTileCard(
                                    icon = Icons.Outlined.EmojiEvents,
                                    tone = ExpressBadgeTone.PRIMARY,
                                    value = overview.bestStreak.toString(),
                                    label = stringResource(R.string.stats_best_streak),
                                    testTag = "classic_tile_best_streak",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                ClassicMetricTileCard(
                                    icon = Icons.Outlined.LocalFireDepartment,
                                    tone = ExpressBadgeTone.AMBER,
                                    value = overview.currentStreak.toString(),
                                    label = stringResource(R.string.stats_current_streak),
                                    testTag = "classic_tile_current_streak",
                                    modifier = Modifier.weight(1f)
                                )
                                ClassicMetricTileCard(
                                    icon = Icons.Outlined.Percent,
                                    tone = ExpressBadgeTone.BLUE,
                                    value = "${overview.completionRate}%",
                                    label = stringResource(R.string.stats_completion_rate),
                                    testTag = "classic_tile_completion_rate",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        // 7. "Times completed" card with 4 divider rows
                        IsleCard(
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("classic_times_completed_card")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 18.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(R.string.stats_times_completed),
                                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                                        color = cs.onSurface
                                    )
                                    ClassicSquareHeaderBadge(icon = Icons.Outlined.CheckCircle)
                                }

                                Spacer(modifier = Modifier.height(2.dp))

                                val yearRowLabel = if (state.prefs.last12Months && selectedYear == today.year) {
                                    stringResource(R.string.pref_last_12_months)
                                } else {
                                    stringResource(R.string.stats_this_year)
                                }
                                val rows = listOf(
                                    Triple(stringResource(R.string.stats_this_week), overview.thisWeek.toString(), false),
                                    Triple(stringResource(R.string.stats_this_month), overview.thisMonth.toString(), false),
                                    Triple(yearRowLabel, overview.thisYear.toString(), false),
                                    Triple(stringResource(R.string.stats_all_time), overview.allTime.toString(), true)
                                )

                                rows.forEachIndexed { idx, (rowLabel, rowValue, accentValue) ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = rowLabel,
                                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                            color = cs.onSurfaceVariant
                                        )
                                        Text(
                                            text = rowValue,
                                            style = MaterialTheme.typography.titleLarge.copy(
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 20.sp
                                            ),
                                            color = if (accentValue) cs.primary else cs.onSurface
                                        )
                                    }
                                    if (idx < rows.lastIndex) {
                                        HorizontalDivider(
                                            color = cs.outlineVariant.copy(alpha = 0.35f)
                                        )
                                    }
                                }
                            }
                        }

                        // 8. 1x2 Tappable Focus Quick Cards
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            ClassicMetricTileCard(
                                icon = Icons.Outlined.Timer,
                                tone = ExpressBadgeTone.PRIMARY,
                                value = ExpressStatsCalculator.formatFocusSeconds(focusSummary.totalSeconds),
                                label = stringResource(R.string.stats_focus_time),
                                testTag = "classic_tile_focus_time",
                                onClick = { subpage = ClassicStatsSubpage.FOCUS_STATS },
                                modifier = Modifier.weight(1f)
                            )
                            ClassicMetricTileCard(
                                icon = Icons.Outlined.PlayCircle,
                                tone = ExpressBadgeTone.BLUE,
                                value = focusSummary.sessionCount.toString(),
                                label = stringResource(R.string.stats_focus_sessions),
                                testTag = "classic_tile_focus_sessions",
                                onClick = { subpage = ClassicStatsSubpage.SESSION_HISTORY },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        // 9. "PERFECT DAY STREAK" highlight banner card
                        val perfectBannerLine = when {
                            overview.perfectDayStreak <= 0 ->
                                "\uD83D\uDCAA  ${stringResource(R.string.stats_perfect_day_cta_start)}"
                            overview.perfectDayStreak == 1 ->
                                "\uD83D\uDD25  ${stringResource(R.string.stats_perfect_day_cta_one)}"
                            else ->
                                "\uD83D\uDD25  ${stringResource(R.string.stats_perfect_day_cta_many, overview.perfectDayStreak)}"
                        }
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = cs.primary.copy(alpha = if (tokens.isDark) 0.09f else 0.08f),
                            border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("classic_perfect_day_streak_banner")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 18.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.stats_perfect_day_streak_upper),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.1.sp
                                    ),
                                    color = cs.onSurfaceVariant
                                )
                                Text(
                                    text = perfectBannerLine,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 17.sp
                                    ),
                                    color = cs.onSurface
                                )
                            }
                        }

                        // 10. "Streak evolution" dot-matrix chart card
                        IsleCard(
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("classic_streak_evolution_card")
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
                                        text = stringResource(R.string.stats_streak_evolution),
                                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                                        color = cs.onSurface
                                    )
                                    ClassicSquareHeaderBadge(icon = Icons.AutoMirrored.Rounded.TrendingUp)
                                }
                                StreakEvolutionChart(
                                    points = activity.streakEvolution,
                                    averageStreak = activity.averageStreak,
                                    locale = locale
                                )
                            }
                        }

                        // 11. "Completions / Month" solid-dot line chart card
                        IsleCard(
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("classic_completions_month_card")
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
                                        text = stringResource(R.string.stats_completions_per_month),
                                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                                        color = cs.onSurface
                                    )
                                    ClassicSquareHeaderBadge(icon = Icons.AutoMirrored.Rounded.ShowChart)
                                }
                                ClassicCompletionsPerMonthChart(
                                    monthlyCounts = activity.monthlyCompletions,
                                    highlightMonthNumber = highlightMonthNumber,
                                    locale = locale
                                )
                            }
                        }

                        // 12. Side-by-side 2-column row: Consistency Gauge | When are you most consistent?
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Max),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // Left: Consistency Gauge Card
                            IsleCard(
                                shape = RoundedCornerShape(22.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .testTag("classic_consistency_card")
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 14.dp, vertical = 16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = stringResource(R.string.stats_consistency_label),
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 15.sp
                                            ),
                                            color = cs.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        ClassicSquareHeaderBadge(
                                            icon = Icons.Outlined.Adjust,
                                            size = 30.dp,
                                            iconSize = 16.dp
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(6.dp))

                                    ClassicConsistencyGauge(
                                        percent = consistencyComparison.currentPercent,
                                        deltaLabel = deltaLabel
                                    )

                                    Spacer(modifier = Modifier.height(6.dp))

                                    Box {
                                        Surface(
                                            onClick = {
                                                tick()
                                                showWindowMenu = true
                                            },
                                            shape = CircleShape,
                                            color = cs.primary.copy(alpha = 0.14f),
                                            border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.30f)),
                                            modifier = Modifier
                                                .heightIn(min = 38.dp)
                                                .testTag("classic_consistency_window_selector")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Text(
                                                    text = stringResource(consistencyWindow.labelRes),
                                                    style = MaterialTheme.typography.labelMedium.copy(
                                                        fontWeight = FontWeight.SemiBold
                                                    ),
                                                    color = cs.primary,
                                                    maxLines = 1
                                                )
                                                Icon(
                                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                                    contentDescription = null,
                                                    tint = cs.primary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }

                                        DropdownMenu(
                                            expanded = showWindowMenu,
                                            onDismissRequest = { showWindowMenu = false }
                                        ) {
                                            ClassicConsistencyWindow.entries.forEach { option ->
                                                DropdownMenuItem(
                                                    text = { Text(stringResource(option.labelRes)) },
                                                    onClick = {
                                                        consistencyWindow = option
                                                        showWindowMenu = false
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Right: "When are you most consistent?" compact weekday bar card
                            IsleCard(
                                shape = RoundedCornerShape(22.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .testTag("classic_weekday_consistency_card")
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 14.dp, vertical = 16.dp),
                                    verticalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = stringResource(R.string.stats_most_consistent_title),
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 15.sp,
                                            lineHeight = 19.sp
                                        ),
                                        color = cs.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )

                                    Spacer(modifier = Modifier.height(12.dp))

                                    ClassicCompactWeekdayBars(
                                        weekdayCounts = activity.weekdayCompletions,
                                        weekStartsMonday = weekStartsMonday
                                    )
                                }
                            }
                        }

                        // 13. Breakdown Donut card + Ranking horizontal bar card
                        ClassicBreakdownDonutCard(
                            slices = topAppsBreakdown,
                            centerValue = donutCenterText
                        )

                        ClassicRankingCard(
                            slices = topAppsBreakdown,
                            badgeIcon = Icons.Outlined.BarChart
                        )

                        // 14. "OVERVIEW" uppercase header + 2x2 Secondary Metric Grid
                        Text(
                            text = stringResource(R.string.stats_overview_upper),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.2.sp
                            ),
                            color = cs.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp, start = 4.dp)
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                ClassicMetricTileCard(
                                    icon = Icons.Outlined.CalendarToday,
                                    tone = ExpressBadgeTone.PRIMARY,
                                    value = overview.activeDays.toString(),
                                    label = stringResource(R.string.stats_active_days),
                                    testTag = "classic_tile_active_days",
                                    modifier = Modifier.weight(1f)
                                )
                                ClassicMetricTileCard(
                                    icon = Icons.Outlined.AutoAwesome,
                                    tone = ExpressBadgeTone.PRIMARY,
                                    value = overview.perfectDays.toString(),
                                    label = stringResource(R.string.stats_perfect_days),
                                    testTag = "classic_tile_perfect_days",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                ClassicMetricTileCard(
                                    icon = Icons.Outlined.Repeat,
                                    tone = ExpressBadgeTone.BLUE,
                                    value = perWeekFormatted,
                                    label = stringResource(R.string.stats_per_week),
                                    testTag = "classic_tile_per_week",
                                    modifier = Modifier.weight(1f)
                                )
                                ClassicMetricTileCard(
                                    icon = Icons.Outlined.DateRange,
                                    tone = ExpressBadgeTone.AMBER,
                                    value = bestMonthFullLabel,
                                    label = stringResource(R.string.stats_best_month),
                                    testTag = "classic_tile_best_month",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        // Generous bottom clearance for Classic floating navigation bar
                        Spacer(modifier = Modifier.height(96.dp))
                    }
                }

                val detailDate = inspectedDate
                if (detailDate != null) {
                    val record = historyByIso[detailDate.toIso()]
                    ModalBottomSheet(
                        onDismissRequest = { inspectedDate = null },
                        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                        containerColor = cs.background
                    ) {
                        DayDetailSheetContent(
                            date = detailDate,
                            record = record,
                            locale = locale,
                            onClose = { inspectedDate = null }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Compact 7-day vertical pill bar chart tailored for the half-width Classic right card
 * ("When are you most consistent?", Screenshot 194739 bottom-right).
 */
@Composable
private fun ClassicCompactWeekdayBars(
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
    val trackColor = if (tokens.isDark) Color(0xFF232524) else cs.surfaceContainerHighest.copy(alpha = 0.65f)
    val primary = cs.primary

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(142.dp)
        ) {
            val w = size.width
            val h = size.height
            val slotW = w / 7f
            val barW = (slotW * 0.44f).coerceIn(6.dp.toPx(), 11.dp.toPx())
            val radius = CornerRadius(barW / 2f, barW / 2f)

            counts.forEachIndexed { idx, value ->
                val cx = slotW * idx + slotW / 2f
                val left = cx - barW / 2f
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(left, 0f),
                    size = Size(barW, h),
                    cornerRadius = radius
                )
                if (value > 0) {
                    val frac = (value.toFloat() / maxVal.toFloat()).coerceIn(0.10f, 1f)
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

        Row(modifier = Modifier.fillMaxWidth()) {
            labels.forEach { res ->
                Text(
                    text = stringResource(res).take(1),
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.sp
                    ),
                    color = cs.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}
