package com.example.ui.screens.stats

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Adjust
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.FocusSessionEntity
import com.example.domain.ExpressStatsCalculator
import com.example.domain.FocusChartRange
import com.example.domain.IsleDate
import com.example.ui.IsleUiState
import com.example.ui.components.formatDuration
import com.example.ui.components.premiumClickable
import com.example.ui.components.premiumFadeScaleTransform
import com.example.ui.components.premiumVerticalTickTransform
import com.example.ui.components.rememberPremiumTick
import com.example.ui.screens.DayDetailSheetContent
import com.example.ui.screens.MyIslandOverviewCard
import com.example.ui.screens.discipline.DisciplineReportTopBarButton
import com.example.ui.theme.LocalIsleDesign
import java.util.Locale

private enum class MinimalStatsSubpage { MAIN, FOCUS_STATS, SESSION_HISTORY }

private enum class MinimalConsistencyWindow(val days: Int, val labelRes: Int) {
    DAYS_7(7, R.string.stats_window_7d),
    DAYS_30(30, R.string.stats_window_30d),
    DAYS_90(90, R.string.stats_window_90d),
    YEAR(365, R.string.stats_window_year)
}

/**
 * Minimal-style Statistics experience matching Screenshots 175036, 175039, 175040:
 * - Clean back arrow + large bold "Statistics" header
 * - My Island hero card
 * - High-contrast Minimal category chips (solid inverse selected chip + dark dot-chips)
 * - 2x2 Minimal metric tiles (Current streak, Best streak, Completions w/ per week sub, Consistency w/ window & delta sub)
 * - Activity section header with inline `< 2026 >` switcher + year heatmap card
 * - Times completed section header + 4-row card
 * - When are you most consistent? section header + weekday bar chart card
 * - Focus section header + 1x2 tappable Focus time & Sessions tiles
 * - By app section header + dot-coded per-app breakdown list card
 *
 * Used EXCLUSIVELY when [com.example.ui.theme.DesignStyle.MINIMAL] is active.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MinimalStatsContent(
    state: IsleUiState,
    onOpenIslandTab: () -> Unit,
    onOpenFocusTimer: () -> Unit,
    onDeleteFocusSession: (Long) -> Unit,
    onSubpageActiveChange: (Boolean) -> Unit,
    onBack: (() -> Unit)? = null,
    showDisciplineReportButton: Boolean = false,
    onOpenDisciplineReport: () -> Unit = {}
) {
    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    val today = state.todayDate
    val locale = LocalConfiguration.current.locales.get(0) ?: Locale.getDefault()
    val weekStartsMonday = state.prefs.weekStartsMonday
    val tick = rememberPremiumTick()

    var subpage by remember { mutableStateOf(MinimalStatsSubpage.MAIN) }
    var selectedYear by remember { mutableIntStateOf(today.year) }
    var consistencyWindow by remember { mutableStateOf(MinimalConsistencyWindow.DAYS_7) }
    var showWindowMenu by remember { mutableStateOf(false) }
    var inspectedDate by remember { mutableStateOf<IsleDate?>(null) }

    LaunchedEffect(subpage) {
        onSubpageActiveChange(subpage != MinimalStatsSubpage.MAIN)
    }
    DisposableEffect(Unit) {
        onDispose { onSubpageActiveChange(false) }
    }

    if (subpage != MinimalStatsSubpage.MAIN) {
        BackHandler { subpage = MinimalStatsSubpage.MAIN }
    }

    val mainScrollState = rememberScrollState()

    AnimatedContent(
        targetState = subpage,
        transitionSpec = {
            tokens.motion.screenPushPopTransform(
                forward = targetState.ordinal > initialState.ordinal
            )
        },
        label = "minimal_stats_subpage"
    ) { page ->
        when (page) {
            MinimalStatsSubpage.FOCUS_STATS -> {
                MinimalFocusStatsScreen(
                    focusSessions = state.focusSessions,
                    today = today,
                    weekStartsMonday = weekStartsMonday,
                    onBack = { subpage = MinimalStatsSubpage.MAIN },
                    onOpenSessionHistory = { subpage = MinimalStatsSubpage.SESSION_HISTORY }
                )
            }

            MinimalStatsSubpage.SESSION_HISTORY -> {
                SessionHistoryScreen(
                    focusSessions = state.focusSessions,
                    today = today,
                    onDeleteSession = onDeleteFocusSession,
                    onBack = { subpage = MinimalStatsSubpage.MAIN },
                    onAddSession = onOpenFocusTimer
                )
            }

            MinimalStatsSubpage.MAIN -> {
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
                        maxSlices = 6
                    )
                }

                val minSelectableYear = remember(state.history, today) {
                    val earliest = state.history.mapNotNull { IsleDate.parse(it.dateIso)?.year }.minOrNull()
                    minOf(earliest ?: today.year, today.year - 1)
                }

                val currentStreakStr = if (overview.currentStreak == 1) {
                    stringResource(R.string.focus_stats_streak_days_one, 1)
                } else {
                    stringResource(R.string.focus_stats_streak_days_many, overview.currentStreak)
                }
                val bestStreakStr = if (overview.bestStreak == 1) {
                    stringResource(R.string.focus_stats_streak_days_one, 1)
                } else {
                    stringResource(R.string.focus_stats_streak_days_many, overview.bestStreak)
                }
                val perWeekSub = stringResource(
                    R.string.stats_minimal_per_week_sub,
                    String.format(locale, "%.1f", overview.perWeek)
                )
                val windowText = stringResource(consistencyWindow.labelRes)
                val consistencySub = when {
                    consistencyComparison.deltaPercent > 0 -> stringResource(
                        R.string.stats_minimal_consistency_sub_pos,
                        windowText,
                        consistencyComparison.deltaPercent
                    )
                    consistencyComparison.deltaPercent < 0 -> stringResource(
                        R.string.stats_minimal_consistency_sub_neg,
                        windowText,
                        consistencyComparison.deltaPercent
                    )
                    else -> stringResource(R.string.stats_minimal_consistency_sub_same, windowText)
                }

                val cardBg = if (tokens.isDark) Color(0xFF141515) else cs.surfaceContainerLow
                val cardBorder = if (tokens.isDark) null else BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.42f))

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("minimal_stats_screen"),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 600.dp)
                            .fillMaxSize()
                            .verticalScroll(mainScrollState)
                            .padding(horizontal = tokens.screenGutter)
                            .navigationBarsPadding(),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // Top bar with optional back arrow (left) and Discipline Report button (right when active)
                        if (onBack != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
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
                                        .testTag("minimal_stats_back")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = stringResource(R.string.cd_navigate_back),
                                        tint = cs.onBackground,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                if (showDisciplineReportButton) {
                                    DisciplineReportTopBarButton(
                                        onClick = onOpenDisciplineReport
                                    )
                                }
                            }
                            Text(
                                text = stringResource(R.string.stats_title),
                                style = MaterialTheme.typography.displaySmall.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = (-0.5).sp
                                ),
                                color = cs.onBackground
                            )
                        } else {
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.stats_title),
                                    style = MaterialTheme.typography.displaySmall.copy(
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = (-0.5).sp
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
                        }

                        // My Island hero card
                        MyIslandOverviewCard(
                            state = state,
                            onClick = onOpenIslandTab
                        )

                        // 2x2 Minimal Stat Tiles
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                MinimalMetricTileCard(
                                    icon = Icons.Outlined.LocalFireDepartment,
                                    label = stringResource(R.string.stats_current_streak),
                                    value = currentStreakStr,
                                    testTag = "minimal_tile_current_streak",
                                    modifier = Modifier.weight(1f)
                                )
                                MinimalMetricTileCard(
                                    icon = Icons.Outlined.EmojiEvents,
                                    label = stringResource(R.string.stats_best_streak),
                                    value = bestStreakStr,
                                    testTag = "minimal_tile_best_streak",
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                MinimalMetricTileCard(
                                    icon = Icons.Outlined.Check,
                                    label = stringResource(R.string.stats_completions_label),
                                    value = overview.completions.toString(),
                                    subtitle = perWeekSub,
                                    testTag = "minimal_tile_completions",
                                    modifier = Modifier.weight(1f)
                                )

                                Box(modifier = Modifier.weight(1f)) {
                                    MinimalMetricTileCard(
                                        icon = Icons.Outlined.Adjust,
                                        label = stringResource(R.string.stats_consistency_label),
                                        value = "${consistencyComparison.currentPercent}%",
                                        subtitle = consistencySub,
                                        testTag = "minimal_tile_consistency",
                                        onClick = { showWindowMenu = true },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    DropdownMenu(
                                        expanded = showWindowMenu,
                                        onDismissRequest = { showWindowMenu = false }
                                    ) {
                                        MinimalConsistencyWindow.entries.forEach { option ->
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

                        // "Activity" header + inline `< 2026 >` switcher
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.stats_express_activity_title),
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                    color = cs.onBackground
                                )

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    val canPrev = selectedYear > minSelectableYear
                                    IconButton(
                                        onClick = {
                                            if (canPrev) {
                                                tick()
                                                selectedYear -= 1
                                            }
                                        },
                                        enabled = canPrev,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("minimal_stats_prev_year")
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                            contentDescription = stringResource(R.string.stats_prev_year),
                                            tint = if (canPrev) cs.onSurfaceVariant else cs.onSurfaceVariant.copy(alpha = 0.35f),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }

                                    AnimatedContent(
                                        targetState = selectedYear,
                                        transitionSpec = {
                                            premiumVerticalTickTransform(
                                                forward = targetState >= initialState,
                                                reduceMotion = tokens.reduceMotion
                                            )
                                        },
                                        label = "minimal_year_tick"
                                    ) { yr ->
                                        Text(
                                            text = yr.toString(),
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                            color = cs.onBackground,
                                            modifier = Modifier.testTag("minimal_stats_year_label")
                                        )
                                    }

                                    val canNext = selectedYear < today.year
                                    IconButton(
                                        onClick = {
                                            if (canNext) {
                                                tick()
                                                selectedYear += 1
                                            }
                                        },
                                        enabled = canNext,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("minimal_stats_next_year")
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                            contentDescription = stringResource(R.string.stats_next_year),
                                            tint = if (canNext) cs.onSurfaceVariant else cs.onSurfaceVariant.copy(alpha = 0.35f),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = cardBg,
                                border = cardBorder,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("minimal_activity_card")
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
                                        testTag = "minimal_year_heatmap"
                                    )
                                }
                            }
                        }

                        // "Times completed" section
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = stringResource(R.string.stats_times_completed),
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = cs.onBackground
                            )
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = cardBg,
                                border = cardBorder,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("minimal_times_completed_card")
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 18.dp, vertical = 6.dp)
                                ) {
                                    val yearRowLabel = if (state.prefs.last12Months && selectedYear == today.year) {
                                        stringResource(R.string.pref_last_12_months)
                                    } else {
                                        stringResource(R.string.stats_this_year)
                                    }
                                    val rows = listOf(
                                        stringResource(R.string.stats_this_week) to overview.thisWeek.toString(),
                                        stringResource(R.string.stats_this_month) to overview.thisMonth.toString(),
                                        yearRowLabel to overview.thisYear.toString(),
                                        stringResource(R.string.stats_all_time) to overview.allTime.toString()
                                    )
                                    rows.forEachIndexed { idx, (rowLabel, rowValue) ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 14.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = rowLabel,
                                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                                color = cs.onSurface
                                            )
                                            Text(
                                                text = rowValue,
                                                style = MaterialTheme.typography.titleMedium.copy(
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 18.sp
                                                ),
                                                color = cs.onSurface
                                            )
                                        }
                                        if (idx < rows.lastIndex) {
                                            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.25f))
                                        }
                                    }
                                }
                            }
                        }

                        // "When are you most consistent?" section
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = stringResource(R.string.stats_most_consistent_title),
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = cs.onBackground
                            )
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = cardBg,
                                border = cardBorder,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("minimal_weekday_consistency_card")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 18.dp)
                                ) {
                                    WeekdayConsistencyChart(
                                        weekdayCounts = activity.weekdayCompletions,
                                        weekStartsMonday = weekStartsMonday
                                    )
                                }
                            }
                        }

                        // "Focus" section
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = stringResource(R.string.stats_focus_section),
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = cs.onBackground
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                MinimalMetricTileCard(
                                    icon = Icons.Outlined.Timer,
                                    label = stringResource(R.string.stats_focus_time),
                                    value = ExpressStatsCalculator.formatFocusSeconds(focusSummary.totalSeconds),
                                    testTag = "minimal_tile_focus_time",
                                    onClick = { subpage = MinimalStatsSubpage.FOCUS_STATS },
                                    modifier = Modifier.weight(1f)
                                )
                                MinimalMetricTileCard(
                                    icon = Icons.Outlined.PlayCircle,
                                    label = stringResource(R.string.stats_focus_sessions),
                                    value = focusSummary.sessionCount.toString(),
                                    testTag = "minimal_tile_focus_sessions",
                                    onClick = { subpage = MinimalStatsSubpage.SESSION_HISTORY },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        // "By app" section (matching "By habit" in Screenshot 175039/175040)
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = stringResource(R.string.stats_by_app_title),
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = cs.onBackground
                            )
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = cardBg,
                                border = cardBorder,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("minimal_by_app_card")
                            ) {
                                if (topAppsBreakdown.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.stats_breakdown_empty),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 18.dp)
                                    )
                                } else {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 18.dp, vertical = 6.dp)
                                    ) {
                                        topAppsBreakdown.forEachIndexed { idx, slice ->
                                            val dotColor = ClassicBreakdownPalette[idx % ClassicBreakdownPalette.size]
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 14.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(9.dp)
                                                        .clip(CircleShape)
                                                        .background(dotColor)
                                                )
                                                Text(
                                                    text = slice.label,
                                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                                    color = cs.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Text(
                                                    text = formatDuration(slice.totalMinutes),
                                                    style = MaterialTheme.typography.titleMedium.copy(
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 17.sp
                                                    ),
                                                    color = cs.onSurface
                                                )
                                            }
                                            if (idx < topAppsBreakdown.lastIndex) {
                                                HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.25f))
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(28.dp))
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
 * Minimal-style "Focus stats" screen matching Screenshots 175043 & 175044:
 * - Top bar: `<` left + History icon right
 * - Bold "Focus stats" title
 * - 2x3 Minimal metric tiles: Focus time / Today, Sessions / Average session, Focus streak / Month
 * - "Focus time" row with right-aligned monochrome `Week | Month | Year` switcher
 * - Chart card with `<` / `This week / No sessions` / `>` + vertical bar chart
 * - "Focus activity" section + year heatmap card
 */
@Composable
fun MinimalFocusStatsScreen(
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
    val tick = rememberPremiumTick()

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

    val cardBg = if (tokens.isDark) Color(0xFF141515) else cs.surfaceContainerLow
    val cardBorder = if (tokens.isDark) null else BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.42f))
    val navBtnBg = if (tokens.isDark) Color(0xFF1E2020) else cs.surfaceContainerHigh

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("minimal_focus_stats_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = tokens.screenGutter)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top bar: `<` left, History icon right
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
                        .testTag("minimal_focus_stats_back")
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
                        onOpenSessionHistory()
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("minimal_focus_stats_open_history")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.History,
                        contentDescription = stringResource(R.string.session_history_open_cd),
                        tint = cs.onBackground,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            // Large bold "Focus stats" title
            Text(
                text = stringResource(R.string.focus_stats_title),
                style = MaterialTheme.typography.displaySmall.copy(
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.5).sp
                ),
                color = cs.onBackground
            )

            // 2x3 Minimal metric tiles matching Screenshots 175043 & 175044
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MinimalMetricTileCard(
                        icon = Icons.Outlined.Timer,
                        label = stringResource(R.string.stats_focus_time),
                        value = ExpressStatsCalculator.formatFocusSeconds(stats.totalSeconds),
                        testTag = "minimal_focus_total_tile",
                        modifier = Modifier.weight(1f)
                    )
                    MinimalMetricTileCard(
                        icon = Icons.Outlined.WbSunny,
                        label = stringResource(R.string.focus_stats_today),
                        value = ExpressStatsCalculator.formatFocusSeconds(stats.todaySeconds),
                        testTag = "minimal_focus_today_tile",
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MinimalMetricTileCard(
                        icon = Icons.Outlined.PlayCircle,
                        label = stringResource(R.string.focus_stats_sessions),
                        value = stats.sessionCount.toString(),
                        testTag = "minimal_focus_sessions_tile",
                        modifier = Modifier.weight(1f)
                    )
                    MinimalMetricTileCard(
                        icon = Icons.Outlined.MonitorHeart,
                        label = stringResource(R.string.focus_stats_average_session),
                        value = ExpressStatsCalculator.formatFocusSeconds(stats.averageSeconds),
                        testTag = "minimal_focus_avg_tile",
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MinimalMetricTileCard(
                        icon = Icons.Outlined.LocalFireDepartment,
                        label = stringResource(R.string.focus_stats_streak),
                        value = streakText,
                        testTag = "minimal_focus_streak_tile",
                        modifier = Modifier.weight(1f)
                    )
                    MinimalMetricTileCard(
                        icon = Icons.Outlined.CalendarMonth,
                        label = stringResource(R.string.focus_stats_month),
                        value = ExpressStatsCalculator.formatFocusSeconds(stats.monthSeconds),
                        testTag = "minimal_focus_month_tile",
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // "Focus time" header row + right-aligned monochrome Week | Month | Year tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.stats_focus_time),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = cs.onBackground
                )

                MinimalRangeTabs(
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
                    tagPrefix = "minimal_focus_range"
                )
            }

            // Focus time bar chart card
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = cardBg,
                border = cardBorder,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("minimal_focus_time_chart_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Surface(
                            onClick = {
                                tick()
                                periodOffset -= 1
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = navBtnBg,
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("minimal_focus_prev_period")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                    contentDescription = stringResource(R.string.focus_stats_prev_period),
                                    tint = cs.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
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

                        val canNext = periodOffset < 0
                        Surface(
                            onClick = {
                                if (canNext) {
                                    tick()
                                    periodOffset += 1
                                }
                            },
                            enabled = canNext,
                            shape = RoundedCornerShape(12.dp),
                            color = navBtnBg.copy(alpha = if (canNext) 1f else 0.45f),
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("minimal_focus_next_period")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = stringResource(R.string.focus_stats_next_period),
                                    tint = cs.onSurfaceVariant.copy(alpha = if (canNext) 1f else 0.35f),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    FocusPeriodBarChart(bars = chartData.bars)
                }
            }

            // "Focus activity" section
            Column(
                modifier = Modifier.padding(top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.focus_stats_activity_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = cs.onBackground
                )

                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = cardBg,
                    border = cardBorder,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("minimal_focus_activity_card")
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 16.dp)
                    ) {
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
                            testTag = "minimal_focus_activity_heatmap"
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(28.dp))
        }
    }
}

@Composable
private fun MinimalMetricTileCard(
    icon: ImageVector,
    label: String,
    value: String,
    testTag: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val cardBg = if (tokens.isDark) Color(0xFF141515) else cs.surfaceContainerLow
    val cardBorder = if (tokens.isDark) null else BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.42f))
    val clickMod = if (onClick != null) {
        Modifier
            .clip(RoundedCornerShape(18.dp))
            .premiumClickable(pressedScale = 0.97f, onClick = onClick)
    } else {
        Modifier
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = cardBg,
        border = cardBorder,
        modifier = modifier
            .heightIn(min = if (subtitle != null) 118.dp else 102.dp)
            .then(clickMod)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = cs.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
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

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 26.sp
                    ),
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun <T> MinimalRangeTabs(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    tagPrefix: String,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val tick = rememberPremiumTick()
    val containerBg = if (tokens.isDark) Color(0xFF181A1A) else cs.surfaceContainerHigh

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerBg,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEachIndexed { idx, (value, label) ->
                val isSelected = value == selected
                Surface(
                    onClick = {
                        tick()
                        onSelect(value)
                    },
                    shape = RoundedCornerShape(11.dp),
                    color = if (isSelected) cs.onSurface else Color.Transparent,
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .testTag("${tagPrefix}_$idx")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 13.sp
                            ),
                            color = if (isSelected) cs.surface else cs.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
