package com.example.ui.screens.stats

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.GridView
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.ExpressStatsCalculator
import com.example.domain.IsleDate
import com.example.ui.IsleUiState
import com.example.ui.canvas.ConsistencyDonutRing
import com.example.ui.components.ExpressSegmentedPill
import com.example.ui.components.premiumFadeScaleTransform
import com.example.ui.components.premiumHorizontalSlideTransform
import com.example.ui.components.premiumVerticalTickTransform
import com.example.ui.screens.DayDetailSheetContent
import com.example.ui.screens.MyIslandOverviewCard
import com.example.ui.screens.discipline.DisciplineReportTopBarButton
import com.example.ui.theme.IsleCard
import com.example.ui.theme.LocalIsleDesign
import java.util.Locale

private enum class ExpressStatsTab { OVERVIEW, ACTIVITY }
private enum class ExpressStatsSubpage { MAIN, FOCUS_STATS, SESSION_HISTORY }

private enum class ExpressConsistencyWindow(val days: Int, val labelRes: Int) {
    DAYS_7(7, R.string.stats_window_7d),
    DAYS_30(30, R.string.stats_window_30d),
    DAYS_90(90, R.string.stats_window_90d),
    YEAR(365, R.string.stats_window_year)
}

/**
 * Express-style Statistics experience matching the reference screenshots:
 * - Overview tab: Consistency wavy donut + vs-previous delta, Times completed (Week/Month/Year/All time),
 *   Streaks (Current/Best/Perfect day streak), Completions (Completions/Per week/Perfect days/Active days/
 *   Completion rate/Best month), and Focus (Focus time > / Sessions >).
 * - Activity tab: Year GitHub heatmap, Completions / Month line chart, Weekday consistency bars,
 *   90-day Streak evolution dot-matrix chart with Avg line, and Completion time distribution card.
 * - Subpages: Focus stats and Session history (hides floating bottom nav bar while open).
 *
 * Used EXCLUSIVELY when [com.example.ui.theme.DesignStyle.EXPRESS] is active.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpressStatsContent(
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

    var subpage by remember { mutableStateOf(ExpressStatsSubpage.MAIN) }
    var activeTab by remember { mutableStateOf(ExpressStatsTab.OVERVIEW) }
    var selectedYear by remember { mutableIntStateOf(today.year) }
    var consistencyWindow by remember { mutableStateOf(ExpressConsistencyWindow.DAYS_7) }
    var showWindowMenu by remember { mutableStateOf(false) }
    var inspectedDate by remember { mutableStateOf<IsleDate?>(null) }

    LaunchedEffect(subpage) {
        onSubpageActiveChange(subpage != ExpressStatsSubpage.MAIN)
    }
    DisposableEffect(Unit) {
        onDispose { onSubpageActiveChange(false) }
    }

    if (subpage != ExpressStatsSubpage.MAIN) {
        BackHandler { subpage = ExpressStatsSubpage.MAIN }
    }

    val mainScrollState = rememberScrollState()

    AnimatedContent(
        targetState = subpage,
        transitionSpec = {
            tokens.motion.screenPushPopTransform(
                forward = targetState.ordinal > initialState.ordinal
            )
        },
        label = "express_stats_subpage"
    ) { page ->
        when (page) {
            ExpressStatsSubpage.FOCUS_STATS -> {
                FocusStatsScreen(
                    focusSessions = state.focusSessions,
                    today = today,
                    weekStartsMonday = weekStartsMonday,
                    onBack = { subpage = ExpressStatsSubpage.MAIN },
                    onOpenSessionHistory = { subpage = ExpressStatsSubpage.SESSION_HISTORY }
                )
            }

            ExpressStatsSubpage.SESSION_HISTORY -> {
                SessionHistoryScreen(
                    focusSessions = state.focusSessions,
                    today = today,
                    onDeleteSession = onDeleteFocusSession,
                    onBack = { subpage = ExpressStatsSubpage.MAIN },
                    onAddSession = onOpenFocusTimer
                )
            }

            ExpressStatsSubpage.MAIN -> {
                val categoryFilteredHistory = state.history
                val historyByIso = remember(categoryFilteredHistory) {
                    categoryFilteredHistory.associateBy { it.dateIso }
                }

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

                val minSelectableYear = remember(state.history, today) {
                    val earliest = state.history.mapNotNull { IsleDate.parse(it.dateIso)?.year }.minOrNull()
                    minOf(earliest ?: today.year, today.year - 1)
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("express_stats_screen"),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 600.dp)
                            .fillMaxSize()
                            .verticalScroll(mainScrollState)
                            .padding(horizontal = tokens.screenGutter)
                            .padding(top = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // Centered bold "Statistics" header with right-top Discipline Report button when active
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.stats_title),
                                style = MaterialTheme.typography.headlineLarge.copy(
                                    fontWeight = FontWeight.ExtraBold
                                ),
                                color = cs.onBackground,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = if (showDisciplineReportButton) 52.dp else 0.dp)
                            )
                            if (showDisciplineReportButton) {
                                DisciplineReportTopBarButton(
                                    onClick = onOpenDisciplineReport,
                                    modifier = Modifier.align(Alignment.CenterEnd)
                                )
                            }
                        }

                        // Overview | Activity segmented pill
                        ExpressSegmentedPill(
                            options = listOf(
                                ExpressStatsTab.OVERVIEW to stringResource(R.string.stats_tab_overview),
                                ExpressStatsTab.ACTIVITY to stringResource(R.string.stats_tab_activity)
                            ),
                            selected = activeTab,
                            onSelect = { activeTab = it },
                            tagPrefix = "stats_tab"
                        )

                        // Deep-navy "My island" hero card
                        MyIslandOverviewCard(
                            state = state,
                            onClick = onOpenIslandTab
                        )

                        // Year navigator: < | 📅 2026 | >
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                onClick = { if (selectedYear > minSelectableYear) selectedYear -= 1 },
                                enabled = selectedYear > minSelectableYear,
                                shape = RoundedCornerShape(14.dp),
                                color = cs.surfaceContainerLow,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("stats_prev_year")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                        contentDescription = stringResource(R.string.stats_prev_year),
                                        tint = if (selectedYear > minSelectableYear) {
                                            cs.onSurface
                                        } else {
                                            cs.onSurfaceVariant.copy(alpha = 0.35f)
                                        }
                                    )
                                }
                            }

                            Surface(
                                shape = CircleShape,
                                color = cs.primaryContainer,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("stats_year_pill")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.CalendarToday,
                                        contentDescription = null,
                                        tint = cs.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    AnimatedContent(
                                        targetState = selectedYear,
                                        transitionSpec = {
                                            premiumVerticalTickTransform(
                                                forward = targetState >= initialState,
                                                reduceMotion = tokens.reduceMotion
                                            )
                                        },
                                        label = "express_year_tick"
                                    ) { yr ->
                                        Text(
                                            text = yr.toString(),
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = cs.primary
                                        )
                                    }
                                }
                            }

                            Surface(
                                onClick = { if (selectedYear < today.year) selectedYear += 1 },
                                enabled = selectedYear < today.year,
                                shape = RoundedCornerShape(14.dp),
                                color = cs.surfaceContainerLow,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("stats_next_year")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = stringResource(R.string.stats_next_year),
                                        tint = if (selectedYear < today.year) {
                                            cs.onSurface
                                        } else {
                                            cs.onSurfaceVariant.copy(alpha = 0.35f)
                                        }
                                    )
                                }
                            }
                        }

                        // Overview vs Activity animated content
                        AnimatedContent(
                            targetState = activeTab,
                            transitionSpec = {
                                premiumHorizontalSlideTransform(
                                    forward = targetState == ExpressStatsTab.ACTIVITY,
                                    reduceMotion = tokens.reduceMotion
                                )
                            },
                            label = "express_stats_tab_content"
                        ) { tab ->
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                if (tab == ExpressStatsTab.OVERVIEW) {
                                    // 1. Consistency wavy donut card with vs-previous delta
                                    IsleCard(
                                        shape = RoundedCornerShape(tokens.cardCornerRadius),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("express_consistency_card")
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 20.dp, vertical = 22.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            ConsistencyDonutRing(
                                                percent = consistencyComparison.currentPercent,
                                                modifier = Modifier.size(188.dp)
                                            )

                                            Box {
                                                Row(
                                                    modifier = Modifier
                                                        .clip(CircleShape)
                                                        .clickable { showWindowMenu = true }
                                                        .padding(horizontal = 14.dp, vertical = 8.dp)
                                                        .testTag("consistency_window_selector"),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Text(
                                                        text = stringResource(consistencyWindow.labelRes),
                                                        style = MaterialTheme.typography.titleSmall.copy(
                                                            fontWeight = FontWeight.SemiBold
                                                        ),
                                                        color = cs.onSurfaceVariant
                                                    )
                                                    Icon(
                                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                                        contentDescription = null,
                                                        tint = cs.onSurfaceVariant,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }

                                                DropdownMenu(
                                                    expanded = showWindowMenu,
                                                    onDismissRequest = { showWindowMenu = false }
                                                ) {
                                                    ExpressConsistencyWindow.entries.forEach { option ->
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

                                            val deltaLabel = when {
                                                consistencyComparison.deltaPercent > 0 ->
                                                    stringResource(R.string.stats_vs_previous_pos, consistencyComparison.deltaPercent)
                                                consistencyComparison.deltaPercent < 0 ->
                                                    stringResource(R.string.stats_vs_previous_neg, consistencyComparison.deltaPercent)
                                                else -> stringResource(R.string.stats_vs_previous_same)
                                            }
                                            Text(
                                                text = deltaLabel,
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    fontWeight = FontWeight.SemiBold
                                                ),
                                                color = cs.primary,
                                                modifier = Modifier.testTag("express_consistency_delta")
                                            )
                                        }
                                    }

                                    // 2. Times completed (This week / This month / This year / All time)
                                    ExpressSectionHeader(stringResource(R.string.stats_times_completed))
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        ExpressStatRowCard(
                                            label = stringResource(R.string.stats_this_week),
                                            value = overview.thisWeek.toString(),
                                            icon = Icons.Outlined.CheckCircle,
                                            tone = ExpressBadgeTone.PRIMARY,
                                            shapeKind = ExpressBadgeShapeKind.COOKIE12,
                                            testTag = "stats_row_week"
                                        )
                                        ExpressStatRowCard(
                                            label = stringResource(R.string.stats_this_month),
                                            value = overview.thisMonth.toString(),
                                            icon = Icons.Outlined.CheckCircle,
                                            tone = ExpressBadgeTone.PRIMARY,
                                            shapeKind = ExpressBadgeShapeKind.COOKIE12,
                                            testTag = "stats_row_month"
                                        )
                                        ExpressStatRowCard(
                                            label = stringResource(R.string.stats_this_year),
                                            value = overview.thisYear.toString(),
                                            icon = Icons.Outlined.CheckCircle,
                                            tone = ExpressBadgeTone.PRIMARY,
                                            shapeKind = ExpressBadgeShapeKind.COOKIE12,
                                            testTag = "stats_row_year"
                                        )
                                        ExpressStatRowCard(
                                            label = stringResource(R.string.stats_all_time),
                                            value = overview.allTime.toString(),
                                            icon = Icons.Outlined.CheckCircle,
                                            tone = ExpressBadgeTone.PRIMARY,
                                            shapeKind = ExpressBadgeShapeKind.COOKIE12,
                                            testTag = "stats_row_all_time"
                                        )
                                    }

                                    // 3. Streaks (Current streak / Best streak / Perfect day streak)
                                    ExpressSectionHeader(stringResource(R.string.stats_streaks_section))
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        ExpressStatRowCard(
                                            label = stringResource(R.string.stats_current_streak),
                                            value = overview.currentStreak.toString(),
                                            icon = Icons.Outlined.LocalFireDepartment,
                                            tone = ExpressBadgeTone.AMBER,
                                            shapeKind = ExpressBadgeShapeKind.COOKIE12,
                                            testTag = "stats_row_current_streak"
                                        )
                                        ExpressStatRowCard(
                                            label = stringResource(R.string.stats_best_streak),
                                            value = overview.bestStreak.toString(),
                                            icon = Icons.Outlined.EmojiEvents,
                                            tone = ExpressBadgeTone.PRIMARY,
                                            shapeKind = ExpressBadgeShapeKind.SQUIRCLE,
                                            testTag = "stats_row_best_streak"
                                        )
                                        ExpressStatRowCard(
                                            label = stringResource(R.string.stats_perfect_day_streak),
                                            value = overview.perfectDayStreak.toString(),
                                            icon = Icons.Outlined.AutoAwesome,
                                            tone = ExpressBadgeTone.BLUE,
                                            shapeKind = ExpressBadgeShapeKind.CLOVER4,
                                            testTag = "stats_row_perfect_day_streak"
                                        )
                                    }

                                    // 4. Completions (Completions / Per week / Perfect days / Active days / Completion rate / Best month)
                                    ExpressSectionHeader(stringResource(R.string.stats_completions_section))
                                    val bestMonthLabel = overview.bestMonthNumber?.let {
                                        ExpressStatsCalculator.formatShortMonthName(it, locale)
                                    } ?: "—"
                                    val perWeekFormatted = String.format(locale, "%.1f", overview.perWeek)

                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        ExpressStatRowCard(
                                            label = stringResource(R.string.stats_completions_label),
                                            value = overview.completions.toString(),
                                            icon = Icons.Outlined.Tag,
                                            tone = ExpressBadgeTone.PRIMARY,
                                            shapeKind = ExpressBadgeShapeKind.COOKIE12,
                                            testTag = "stats_row_completions"
                                        )
                                        ExpressStatRowCard(
                                            label = stringResource(R.string.stats_per_week),
                                            value = perWeekFormatted,
                                            icon = Icons.Outlined.Repeat,
                                            tone = ExpressBadgeTone.PRIMARY,
                                            shapeKind = ExpressBadgeShapeKind.CIRCLE,
                                            testTag = "stats_row_per_week"
                                        )
                                        ExpressStatRowCard(
                                            label = stringResource(R.string.stats_perfect_days),
                                            value = overview.perfectDays.toString(),
                                            icon = Icons.Outlined.EventAvailable,
                                            tone = ExpressBadgeTone.PRIMARY,
                                            shapeKind = ExpressBadgeShapeKind.SCALLOP6,
                                            testTag = "stats_row_perfect_days"
                                        )
                                        ExpressStatRowCard(
                                            label = stringResource(R.string.stats_active_days),
                                            value = overview.activeDays.toString(),
                                            icon = Icons.Outlined.CalendarToday,
                                            tone = ExpressBadgeTone.PRIMARY,
                                            shapeKind = ExpressBadgeShapeKind.SQUIRCLE,
                                            testTag = "stats_row_active_days"
                                        )
                                        ExpressStatRowCard(
                                            label = stringResource(R.string.stats_completion_rate),
                                            value = "${overview.completionRate}%",
                                            icon = Icons.Outlined.Percent,
                                            tone = ExpressBadgeTone.BLUE,
                                            shapeKind = ExpressBadgeShapeKind.CLOVER4,
                                            testTag = "stats_row_completion_rate"
                                        )
                                        ExpressStatRowCard(
                                            label = stringResource(R.string.stats_best_month),
                                            value = bestMonthLabel,
                                            icon = Icons.Outlined.DateRange,
                                            tone = ExpressBadgeTone.AMBER,
                                            shapeKind = ExpressBadgeShapeKind.COOKIE12,
                                            testTag = "stats_row_best_month"
                                        )
                                    }

                                    // 5. Focus (tappable rows opening Focus stats & Session history)
                                    ExpressSectionHeader(stringResource(R.string.stats_focus_section))
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        ExpressStatRowCard(
                                            label = stringResource(R.string.stats_focus_time),
                                            value = ExpressStatsCalculator.formatFocusSeconds(focusSummary.totalSeconds),
                                            icon = Icons.Outlined.Timer,
                                            tone = ExpressBadgeTone.PRIMARY,
                                            shapeKind = ExpressBadgeShapeKind.SCALLOP6,
                                            testTag = "stats_row_focus_time",
                                            onClick = { subpage = ExpressStatsSubpage.FOCUS_STATS }
                                        )
                                        ExpressStatRowCard(
                                            label = stringResource(R.string.stats_focus_sessions),
                                            value = focusSummary.sessionCount.toString(),
                                            icon = Icons.Outlined.PlayCircle,
                                            tone = ExpressBadgeTone.BLUE,
                                            shapeKind = ExpressBadgeShapeKind.COOKIE12,
                                            testTag = "stats_row_focus_sessions",
                                            onClick = { subpage = ExpressStatsSubpage.SESSION_HISTORY }
                                        )
                                    }
                                } else {
                                    // ACTIVITY TAB
                                    // 1. Activity year GitHub heatmap card
                                    IsleCard(
                                        shape = RoundedCornerShape(tokens.cardCornerRadius),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("express_activity_card")
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(tokens.cardPadding),
                                            verticalArrangement = Arrangement.spacedBy(14.dp)
                                        ) {
                                            ExpressChartCardHeader(
                                                title = stringResource(R.string.stats_express_activity_title),
                                                icon = Icons.Outlined.GridView,
                                                tone = ExpressBadgeTone.PRIMARY,
                                                shapeKind = ExpressBadgeShapeKind.SQUIRCLE
                                            )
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
                                                testTag = "express_year_heatmap"
                                            )
                                        }
                                    }

                                    // 2. Completions / Month line chart card
                                    IsleCard(
                                        shape = RoundedCornerShape(tokens.cardCornerRadius),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("express_completions_month_card")
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(tokens.cardPadding),
                                            verticalArrangement = Arrangement.spacedBy(14.dp)
                                        ) {
                                            ExpressChartCardHeader(
                                                title = stringResource(R.string.stats_completions_per_month),
                                                icon = Icons.AutoMirrored.Rounded.ShowChart,
                                                tone = ExpressBadgeTone.PRIMARY,
                                                shapeKind = ExpressBadgeShapeKind.COOKIE12
                                            )
                                            CompletionsPerMonthChart(
                                                monthlyCounts = activity.monthlyCompletions,
                                                locale = locale
                                            )
                                        }
                                    }

                                    // 3. "When are you most consistent?" weekday bar chart card
                                    IsleCard(
                                        shape = RoundedCornerShape(tokens.cardCornerRadius),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("express_weekday_consistency_card")
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(tokens.cardPadding),
                                            verticalArrangement = Arrangement.spacedBy(16.dp)
                                        ) {
                                            ExpressChartCardHeader(
                                                title = stringResource(R.string.stats_most_consistent_title),
                                                icon = Icons.Outlined.CalendarMonth,
                                                tone = ExpressBadgeTone.PRIMARY,
                                                shapeKind = ExpressBadgeShapeKind.CLOVER4
                                            )
                                            WeekdayConsistencyChart(
                                                weekdayCounts = activity.weekdayCompletions,
                                                weekStartsMonday = weekStartsMonday
                                            )
                                        }
                                    }

                                    // 4. "Streak evolution" 90-day dot-matrix chart card
                                    IsleCard(
                                        shape = RoundedCornerShape(tokens.cardCornerRadius),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("express_streak_evolution_card")
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(tokens.cardPadding),
                                            verticalArrangement = Arrangement.spacedBy(14.dp)
                                        ) {
                                            ExpressChartCardHeader(
                                                title = stringResource(R.string.stats_streak_evolution),
                                                icon = Icons.AutoMirrored.Rounded.TrendingUp,
                                                tone = ExpressBadgeTone.PRIMARY,
                                                shapeKind = ExpressBadgeShapeKind.CIRCLE
                                            )
                                            StreakEvolutionChart(
                                                points = activity.streakEvolution,
                                                averageStreak = activity.averageStreak,
                                                locale = locale
                                            )
                                        }
                                    }

                                    // 5. "Completion time" card
                                    CompletionTimeCard(
                                        buckets = activity.completionTimeBuckets,
                                        totalTimedEvents = activity.totalTimedEvents
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(if (tokens.useFloatingNavBar) 96.dp else 20.dp))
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
