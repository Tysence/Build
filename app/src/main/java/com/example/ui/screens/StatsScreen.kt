package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MonetizationOn
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.AppCategory
import com.example.data.local.DailyUsageEntity
import com.example.data.local.TopAppsCodec
import com.example.domain.IslandMapEngine
import com.example.domain.IsleDate
import com.example.domain.StreakCalculator
import com.example.domain.discipline.DisciplineUiState
import com.example.ui.IsleUiState
import com.example.ui.canvas.ConsistencyDonutRing
import com.example.ui.components.ExpressSegmentedPill
import com.example.ui.components.formatDuration
import com.example.ui.components.premiumClickable
import com.example.ui.components.premiumFadeScaleTransform
import com.example.ui.components.premiumHorizontalSlideTransform
import com.example.ui.components.premiumVerticalTickTransform
import com.example.ui.island.IslandSnapshotOrPreview
import com.example.ui.screens.discipline.DisciplineReportScreen
import com.example.ui.screens.discipline.DisciplineReportTopBarButton
import com.example.ui.screens.stats.ClassicStatsContent
import com.example.ui.screens.stats.ExpressStatsContent
import com.example.ui.screens.stats.MinimalStatsContent
import com.example.ui.theme.DesignStyle
import com.example.ui.theme.IsleCard
import com.example.ui.theme.LocalIsleDesign
import java.util.Locale

private enum class StatsSection { OVERVIEW, ACTIVITY }
private enum class ActivityRange { WEEK, MONTH, YEAR }
private enum class ConsistencyWindow(val days: Int, val labelRes: Int) {
    DAYS_7(7, R.string.stats_window_7d),
    DAYS_30(30, R.string.stats_window_30d),
    DAYS_90(90, R.string.stats_window_90d),
    YEAR(365, R.string.stats_window_year)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(
    state: IsleUiState,
    disciplineState: DisciplineUiState = DisciplineUiState(),
    onOpenIslandTab: () -> Unit,
    onOpenFocusTimer: () -> Unit = {},
    onDeleteFocusSession: (Long) -> Unit = {},
    onSubpageActiveChange: (Boolean) -> Unit = {},
    onBack: (() -> Unit)? = null
) {
    var showDisciplineReport by remember { mutableStateOf(false) }
    var childSubpageActive by remember { mutableStateOf(false) }

    LaunchedEffect(disciplineState.disciplineEnabled) {
        if (!disciplineState.disciplineEnabled) {
            showDisciplineReport = false
        }
    }
    LaunchedEffect(showDisciplineReport, childSubpageActive) {
        onSubpageActiveChange(showDisciplineReport || childSubpageActive)
    }

    val tokens = LocalIsleDesign.current
    val showingReport = showDisciplineReport && disciplineState.disciplineEnabled
    val showDisciplineReportButton = disciplineState.disciplineEnabled
    val openDisciplineReport: () -> Unit = { showDisciplineReport = true }

    if (!showingReport && onBack != null) {
        BackHandler(onBack = onBack)
    }

    AnimatedContent(
        targetState = showingReport,
        transitionSpec = {
            premiumHorizontalSlideTransform(
                forward = targetState,
                reduceMotion = tokens.motion.reduceMotion,
                motion = tokens.motion
            )
        },
        label = "stats_discipline_report_transition",
        modifier = Modifier.fillMaxSize()
    ) { isReport ->
        if (isReport) {
            DisciplineReportScreen(
                disciplineState = disciplineState,
                onBack = { showDisciplineReport = false }
            )
        } else {
            when (tokens.style) {
                DesignStyle.EXPRESS -> {
                    ExpressStatsContent(
                        state = state,
                        onOpenIslandTab = onOpenIslandTab,
                        onOpenFocusTimer = onOpenFocusTimer,
                        onDeleteFocusSession = onDeleteFocusSession,
                        onSubpageActiveChange = { childSubpageActive = it },
                        showDisciplineReportButton = showDisciplineReportButton,
                        onOpenDisciplineReport = openDisciplineReport
                    )
                }
                DesignStyle.CLASSIC -> {
                    ClassicStatsContent(
                        state = state,
                        onOpenIslandTab = onOpenIslandTab,
                        onOpenFocusTimer = onOpenFocusTimer,
                        onDeleteFocusSession = onDeleteFocusSession,
                        onSubpageActiveChange = { childSubpageActive = it },
                        showDisciplineReportButton = showDisciplineReportButton,
                        onOpenDisciplineReport = openDisciplineReport
                    )
                }
                DesignStyle.MINIMAL -> {
                    MinimalStatsContent(
                        state = state,
                        onOpenIslandTab = onOpenIslandTab,
                        onOpenFocusTimer = onOpenFocusTimer,
                        onDeleteFocusSession = onDeleteFocusSession,
                        onSubpageActiveChange = { childSubpageActive = it },
                        onBack = onBack,
                        showDisciplineReportButton = showDisciplineReportButton,
                        onOpenDisciplineReport = openDisciplineReport
                    )
                }
            }
        }
    }
    return
    val cs = MaterialTheme.colorScheme
    val today = state.todayDate
    val historyByIso = remember(state.history) { state.history.associateBy { it.dateIso } }
    val locale = LocalConfiguration.current.locales.get(0) ?: Locale.getDefault()
    val weekStartsMonday = state.prefs.weekStartsMonday

    var activeSection by remember { mutableStateOf(StatsSection.OVERVIEW) }
    var selectedYear by remember { mutableIntStateOf(today.year) }
    var consistencyWindow by remember { mutableStateOf(ConsistencyWindow.DAYS_7) }
    var showWindowMenu by remember { mutableStateOf(false) }

    // Activity sub-tab states
    var selectedRange by remember { mutableStateOf(ActivityRange.YEAR) }
    var calendarMonth by remember { mutableStateOf(today.firstOfMonth()) }
    var inspectedDate by remember { mutableStateOf<IsleDate?>(null) }

    val categoryFilteredHistory = state.history

    val consistencyPercent = remember(categoryFilteredHistory, selectedYear, consistencyWindow, today) {
        StreakCalculator.consistencyPercentForYear(
            records = categoryFilteredHistory,
            year = selectedYear,
            today = today,
            windowDays = consistencyWindow.days
        )
    }

    val weekUnderGoal = remember(categoryFilteredHistory, today, weekStartsMonday) {
        val offset = if (weekStartsMonday) today.dayOfWeekMon1() - 1 else today.dayOfWeekMon1() % 7
        val start = today.minusDays(offset)
        StreakCalculator.daysUnderGoalInRange(categoryFilteredHistory, start, today, today = today)
    }
    val monthUnderGoal = remember(categoryFilteredHistory, today) {
        StreakCalculator.daysUnderGoalInRange(categoryFilteredHistory, today.firstOfMonth(), today, today = today)
    }
    val last12MonthsMode = state.prefs.last12Months
    val yearUnderGoal = remember(categoryFilteredHistory, selectedYear, today, last12MonthsMode) {
        if (last12MonthsMode && selectedYear == today.year) {
            StreakCalculator.daysUnderGoalInRange(categoryFilteredHistory, today.minusDays(364), today, today = today)
        } else {
            val start = IsleDate(selectedYear, 1, 1)
            val end = if (selectedYear == today.year) today else IsleDate(selectedYear, 12, 31)
            StreakCalculator.daysUnderGoalInRange(categoryFilteredHistory, start, end, today = today)
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = tokens.screenGutter, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(tokens.rowSpacing)
        ) {
            // 1. "Statistics" header (with top-left back arrow in Minimal style)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                if (onBack != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .size(44.dp)
                            .clip(CircleShape)
                            .premiumClickable(pressedScale = 0.88f, onClick = onBack)
                            .testTag("minimal_stats_back"),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_navigate_back),
                            tint = cs.onBackground,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.stats_title),
                    style = MaterialTheme.typography.headlineLarge,
                    color = cs.onBackground,
                    textAlign = TextAlign.Center
                )
                if (showDisciplineReportButton) {
                    DisciplineReportTopBarButton(
                        onClick = openDisciplineReport,
                        modifier = Modifier.align(Alignment.CenterEnd)
                    )
                }
            }

            // 2. Segmented Overview | Activity switch (46dp / 36dp)
            ExpressSegmentedPill(
                options = listOf(
                    StatsSection.OVERVIEW to stringResource(R.string.stats_tab_overview),
                    StatsSection.ACTIVITY to stringResource(R.string.stats_tab_activity)
                ),
                selected = activeSection,
                onSelect = { activeSection = it },
                tagPrefix = "stats_section"
            )

            AnimatedContent(
                targetState = activeSection,
                transitionSpec = {
                    premiumHorizontalSlideTransform(
                        forward = targetState == StatsSection.ACTIVITY,
                        reduceMotion = tokens.reduceMotion
                    )
                },
                label = "stats_section_transition"
            ) { section ->
            Column(verticalArrangement = Arrangement.spacedBy(tokens.rowSpacing)) {
            if (section == StatsSection.OVERVIEW) {
                // 3. Deep-navy "My island" card (160dp tall, 24sp title)
                MyIslandOverviewCard(
                    state = state,
                    onClick = onOpenIslandTab
                )

                // 4. Year Navigator: 46dp rounded-square chevron buttons around a tonal "2026" pill
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = tokens.smallTileShape,
                        color = cs.surfaceContainerLow,
                        modifier = Modifier
                            .size(tokens.actionButtonSize)
                            .clip(tokens.smallTileShape)
                            .premiumClickable(pressedScale = 0.88f) { selectedYear -= 1 }
                            .testTag("stats_prev_year_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                contentDescription = stringResource(R.string.stats_prev_year),
                                tint = cs.onSurface,
                                modifier = Modifier.size(tokens.iconSize)
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(tokens.pillCornerRadius),
                        color = cs.primaryContainer,
                        modifier = Modifier
                            .height(tokens.actionButtonSize)
                            .testTag("stats_year_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CalendarToday,
                                contentDescription = null,
                                tint = cs.onPrimaryContainer,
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
                                label = "stats_year_tick"
                            ) { yr ->
                                Text(
                                    text = yr.toString(),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = cs.onPrimaryContainer
                                )
                            }
                        }
                    }

                    val canGoNextYear = selectedYear < today.year
                    Surface(
                        shape = tokens.smallTileShape,
                        color = cs.surfaceContainerLow.copy(alpha = if (canGoNextYear) 1f else 0.45f),
                        modifier = Modifier
                            .size(tokens.actionButtonSize)
                            .clip(tokens.smallTileShape)
                            .premiumClickable(enabled = canGoNextYear, pressedScale = 0.88f) { selectedYear += 1 }
                            .testTag("stats_next_year_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = stringResource(R.string.stats_next_year),
                                tint = if (canGoNextYear) cs.onSurface else cs.onSurfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier.size(tokens.iconSize)
                            )
                        }
                    }
                }

                // 6. Consistency Donut Card
                IsleCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = tokens.cardPadding, vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ConsistencyDonutRing(percent = consistencyPercent)

                        Box {
                            Row(
                                modifier = Modifier
                                    .heightIn(min = tokens.touchTargetMin)
                                    .clip(RoundedCornerShape(tokens.pillCornerRadius))
                                    .premiumClickable(pressedScale = 0.94f) { showWindowMenu = true }
                                    .padding(horizontal = 14.dp)
                                    .testTag("stats_consistency_window_button"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = stringResource(consistencyWindow.labelRes),
                                    style = MaterialTheme.typography.bodyMedium,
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
                                ConsistencyWindow.entries.forEach { w ->
                                    DropdownMenuItem(
                                        text = { Text(stringResource(w.labelRes)) },
                                        onClick = {
                                            consistencyWindow = w
                                            showWindowMenu = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height((tokens.sectionSpacing - tokens.rowSpacing).coerceAtLeast(0.dp)))

                // 7. Green section title "Days under goal" (20sp bold) + 3 cookie-badge cards (5dp gap)
                Text(
                    text = stringResource(R.string.stats_days_under_goal),
                    style = MaterialTheme.typography.titleLarge,
                    color = cs.primary,
                    modifier = Modifier.padding(start = 2.dp)
                )

                Column(verticalArrangement = Arrangement.spacedBy(tokens.cardSpacing)) {
                    DaysUnderGoalRowCard(
                        label = stringResource(R.string.stats_this_week),
                        count = weekUnderGoal,
                        testTag = "stats_days_this_week"
                    )
                    DaysUnderGoalRowCard(
                        label = stringResource(R.string.stats_this_month),
                        count = monthUnderGoal,
                        testTag = "stats_days_this_month"
                    )
                    DaysUnderGoalRowCard(
                        label = if (last12MonthsMode && selectedYear == today.year) {
                            stringResource(R.string.pref_last_12_months)
                        } else {
                            stringResource(R.string.stats_this_year)
                        },
                        count = yearUnderGoal,
                        testTag = "stats_days_this_year"
                    )
                }
            } else {
                // ACTIVITY VIEW: existing GitHub-style Activity Grid + Month Calendar restyled
                ExpressSegmentedPill(
                    options = listOf(
                        ActivityRange.WEEK to stringResource(R.string.stats_range_week),
                        ActivityRange.MONTH to stringResource(R.string.stats_range_month),
                        ActivityRange.YEAR to stringResource(R.string.stats_range_year)
                    ),
                    selected = selectedRange,
                    onSelect = { selectedRange = it },
                    tagPrefix = "stats_range"
                )

                IsleCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(tokens.cardPadding),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = stringResource(R.string.stats_activity_title),
                                style = MaterialTheme.typography.titleLarge,
                                color = cs.onSurface
                            )
                            Text(
                                text = stringResource(R.string.stats_activity_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                        }

                        AnimatedContent(
                            targetState = selectedRange,
                            transitionSpec = { premiumFadeScaleTransform(tokens.reduceMotion) },
                            label = "stats_activity_range_grid"
                        ) { range ->
                            when (range) {
                                ActivityRange.WEEK -> WeekActivityGrid(
                                    today = today,
                                    historyByIso = historyByIso,
                                    locale = locale,
                                    onSelectDate = { inspectedDate = it }
                                )
                                ActivityRange.MONTH -> MonthActivityGrid(
                                    today = today,
                                    historyByIso = historyByIso,
                                    onSelectDate = { inspectedDate = it }
                                )
                                ActivityRange.YEAR -> YearActivityGrid(
                                    today = today,
                                    historyByIso = historyByIso,
                                    weekStartsMonday = weekStartsMonday,
                                    onSelectDate = { inspectedDate = it }
                                )
                            }
                        }

                        ActivityLegend()
                    }
                }

                IsleCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(tokens.cardPadding),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = calendarMonth.formatMonthYear(locale),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = cs.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.stats_tap_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant
                                )
                            }
                            Row {
                                IconButton(
                                    onClick = { calendarMonth = calendarMonth.plusMonths(-1) },
                                    modifier = Modifier.testTag("calendar_prev_month")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                        contentDescription = stringResource(R.string.stats_prev_month)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        val next = calendarMonth.plusMonths(1)
                                        if (next <= today.firstOfMonth()) {
                                            calendarMonth = next
                                        }
                                    },
                                    enabled = calendarMonth < today.firstOfMonth(),
                                    modifier = Modifier.testTag("calendar_next_month")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = stringResource(R.string.stats_next_month)
                                    )
                                }
                            }
                        }

                        MonthCalendarGrid(
                            monthStart = calendarMonth,
                            today = today,
                            historyByIso = historyByIso,
                            weekStartsMonday = weekStartsMonday,
                            onSelectDate = { inspectedDate = it }
                        )
                    }
                }
            }
            }
            }

            Spacer(modifier = Modifier.height(if (tokens.useFloatingNavBar) 92.dp else 16.dp))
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

/**
 * Deep-navy "My island" hero card with cropped live voxel island canvas on the right,
 * coin count top-left, bold title, stage subtitle, and thin progress bar.
 */
@Composable
internal fun MyIslandOverviewCard(
    state: IsleUiState,
    onClick: () -> Unit
) {
    val tokens = LocalIsleDesign.current
    val navyStart = Color(0xFF0C2A3E)
    val navyEnd = Color(0xFF133B55)
    val builtTiles = state.builtTileCount.coerceIn(0, IslandMapEngine.TOTAL_TILES)
    val progress = (builtTiles.toFloat() / IslandMapEngine.TOTAL_TILES.toFloat()).coerceIn(0.05f, 1f)
    val catalogById = remember(state.islandCatalog) { state.islandCatalog.associateBy { it.id } }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(tokens.myIslandCardHeight)
            .clip(RoundedCornerShape(tokens.cardCornerRadius))
            .background(Brush.horizontalGradient(listOf(navyStart, navyEnd)))
            .premiumClickable(pressedScale = 0.975f, onClick = onClick)
            .testTag("stats_my_island_card")
    ) {
        // Live cropped read-only preview of the user's sprite island
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxWidth(0.56f)
                .fillMaxHeight()
        ) {
            IslandSnapshotOrPreview(
                occupancyIndex = state.occupancyIndex,
                catalogById = catalogById,
                sprites = state.loadedSprites,
                terrainRefWidthPx = state.terrainRefWidthPx,
                expansionRing = state.prefs.islandExpansionRing,
                weather = state.weather,
                timeOfDay = state.timeOfDay,
                cropZoom = 1.55f,
                contentDescription = stringResource(R.string.stats_my_island),
                modifier = Modifier.fillMaxSize()
            )
            // Soft navy gradient fade on the left edge so text reads effortlessly
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0.0f to navyStart,
                            0.36f to navyStart.copy(alpha = 0.65f),
                            0.72f to Color.Transparent
                        )
                    )
            )
        }

        // Left-side text stack (always high-contrast light ink over deep navy in Dark, Light, & OLED)
        Column(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth(0.62f)
                .fillMaxHeight()
                .padding(tokens.cardPadding),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.MonetizationOn,
                    contentDescription = stringResource(R.string.island_coins),
                    tint = Color(0xFFE6F0F7),
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = state.prefs.coins.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    color = Color(0xFFF3F8FC)
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.stats_my_island),
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color(0xFFF6FAFD)
                )
                Text(
                    text = stringResource(R.string.stats_tiles_built, builtTiles),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFB7CEDE)
                )
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth(0.76f)
                        .height(tokens.progressBarHeight)
                        .clip(CircleShape),
                    strokeCap = StrokeCap.Round,
                    color = Color(0xFFE6F4FA),
                    trackColor = Color(0x408BB3CC)
                )
            }
        }
    }
}

@Composable
private fun DaysUnderGoalRowCard(
    label: String,
    count: Int,
    testTag: String
) {
    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    IsleCard(
        shape = RoundedCornerShape(tokens.rowCardCornerRadius),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = tokens.settingsRowHeight)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = tokens.settingsRowHeight)
                .padding(horizontal = tokens.cardPadding, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(tokens.cookieBadgeSize)
                    .clip(tokens.badgeShape)
                    .background(cs.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = cs.onPrimaryContainer,
                    modifier = Modifier.size(tokens.iconSize)
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant
                )
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.headlineMedium,
                    color = cs.onSurface
                )
            }
        }
    }
}

internal fun matchesCategoryName(appName: String, category: AppCategory): Boolean {
    val lower = appName.lowercase()
    return when (category) {
        AppCategory.ALL -> true
        AppCategory.SOCIAL -> listOf("insta", "whats", "tele", "face", "snap", "reddit", "discord", "x", "thread", "chat", "messenger").any { lower.contains(it) }
        AppCategory.VIDEO -> listOf("youtube", "netflix", "tiktok", "twitch", "video", "prime", "disney").any { lower.contains(it) }
        AppCategory.GAMES -> listOf("game", "clash", "minecraft", "chess", "roblox", "puzzle").any { lower.contains(it) }
        AppCategory.AUDIO -> listOf("spotify", "music", "podcast", "audible", "audio").any { lower.contains(it) }
        AppCategory.PRODUCTIVITY -> listOf("docs", "mail", "notion", "slack", "notes", "calendar", "drive", "work").any { lower.contains(it) }
        AppCategory.NEWS -> listOf("news", "kindle", "medium", "reader", "book").any { lower.contains(it) }
        AppCategory.MAPS -> listOf("maps", "waze", "uber", "transit").any { lower.contains(it) }
        AppCategory.OTHER -> true
    }
}

@Composable
private fun WeekActivityGrid(
    today: IsleDate,
    historyByIso: Map<String, DailyUsageEntity>,
    locale: Locale,
    onSelectDate: (IsleDate) -> Unit
) {
    val tokens = LocalIsleDesign.current
    val days = remember(today) { (6 downTo 0).map { today.minusDays(it) } }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        days.forEach { date ->
            val rec = historyByIso[date.toIso()]
            val color = tileColorFor(rec)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(tokens.tileCornerRadius + 4.dp))
                    .clickable { onSelectDate(date) }
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .clip(RoundedCornerShape(tokens.tileCornerRadius + 4.dp))
                        .background(color)
                        .then(
                            if (date == today) {
                                Modifier.border(
                                    width = 2.dp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    shape = RoundedCornerShape(tokens.tileCornerRadius + 4.dp)
                                )
                            } else Modifier
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (rec != null) {
                        Text(
                            text = if (rec.isVacation) "☀" else "${rec.screenTimeMinutes}m",
                            style = MaterialTheme.typography.labelSmall,
                            color = tileTextColorFor(rec)
                        )
                    }
                }
                Text(
                    text = date.formatShort(locale),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun MonthActivityGrid(
    today: IsleDate,
    historyByIso: Map<String, DailyUsageEntity>,
    onSelectDate: (IsleDate) -> Unit
) {
    val tokens = LocalIsleDesign.current
    val days = remember(today) { (29 downTo 0).map { today.minusDays(it) } }
    val rows = remember(days) { days.chunked(6) }

    Column(verticalArrangement = Arrangement.spacedBy(tokens.gridGap)) {
        rows.forEach { rowDays ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(tokens.gridGap)
            ) {
                rowDays.forEach { date ->
                    val rec = historyByIso[date.toIso()]
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1.2f)
                            .clip(RoundedCornerShape(tokens.tileCornerRadius + 2.dp))
                            .background(tileColorFor(rec))
                            .then(
                                if (date == today) {
                                    Modifier.border(
                                        1.5.dp,
                                        MaterialTheme.colorScheme.onSurface,
                                        RoundedCornerShape(tokens.tileCornerRadius + 2.dp)
                                    )
                                } else Modifier
                            )
                            .clickable { onSelectDate(date) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = date.day.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = tileTextColorFor(rec)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun YearActivityGrid(
    today: IsleDate,
    historyByIso: Map<String, DailyUsageEntity>,
    weekStartsMonday: Boolean,
    onSelectDate: (IsleDate) -> Unit
) {
    val tokens = LocalIsleDesign.current
    val scrollState = rememberScrollState()
    LaunchedEffect(Unit) {
        scrollState.scrollTo(scrollState.maxValue)
    }

    val startDate = remember(today, weekStartsMonday) {
        val rawStart = today.minusDays(363)
        val offset = if (weekStartsMonday) {
            rawStart.dayOfWeekMon1() - 1
        } else {
            rawStart.dayOfWeekMon1() % 7
        }
        rawStart.minusDays(offset)
    }
    val totalDays = remember(startDate, today) {
        IsleDate.daysBetween(startDate, today) + 1
    }
    val weekCount = remember(totalDays) { ((totalDays + 6) / 7).coerceAtLeast(1) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        for (week in 0 until weekCount) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (dow in 0 until 7) {
                    val date = startDate.plusDays(week * 7 + dow)
                    if (date > today) {
                        Spacer(modifier = Modifier.size(13.dp))
                    } else {
                        val rec = historyByIso[date.toIso()]
                        Box(
                            modifier = Modifier
                                .size(13.dp)
                                .clip(RoundedCornerShape(tokens.tileCornerRadius))
                                .background(tileColorFor(rec))
                                .clickable { onSelectDate(date) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityLegend() {
    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = stringResource(R.string.stats_legend_more),
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant
            )
            val swatches = listOf(
                cs.surfaceContainerHighest,
                cs.primary.copy(alpha = 0.30f),
                cs.primary.copy(alpha = 0.56f),
                cs.primary.copy(alpha = 0.80f),
                cs.primary
            )
            swatches.forEach { c ->
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(RoundedCornerShape(tokens.tileCornerRadius))
                        .background(c)
                )
            }
            Text(
                text = stringResource(R.string.stats_legend_less),
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(cs.tertiary.copy(alpha = 0.72f))
            )
            Text(
                text = stringResource(R.string.stats_legend_vacation),
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun MonthCalendarGrid(
    monthStart: IsleDate,
    today: IsleDate,
    historyByIso: Map<String, DailyUsageEntity>,
    weekStartsMonday: Boolean,
    onSelectDate: (IsleDate) -> Unit
) {
    val tokens = LocalIsleDesign.current
    val weekdayLabels = if (weekStartsMonday) {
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

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(modifier = Modifier.fillMaxWidth()) {
            weekdayLabels.forEach { res ->
                Text(
                    text = stringResource(res),
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        val leadingBlanks = if (weekStartsMonday) {
            monthStart.dayOfWeekMon1() - 1
        } else {
            monthStart.dayOfWeekMon1() % 7
        }
        val totalDays = monthStart.daysInMonth()
        val cells = leadingBlanks + totalDays
        val rowCount = (cells + 6) / 7

        for (r in 0 until rowCount) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (c in 0 until 7) {
                    val idx = r * 7 + c
                    val dayNum = idx - leadingBlanks + 1
                    if (dayNum !in 1..totalDays) {
                        Spacer(modifier = Modifier.weight(1f))
                    } else {
                        val date = monthStart.copy(day = dayNum)
                        val isFuture = date > today
                        val rec = historyByIso[date.toIso()]
                        val bg = if (isFuture) Color.Transparent else tileColorFor(rec)
                        val isToday = date == today

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(tokens.tileCornerRadius + 4.dp))
                                .background(bg)
                                .then(
                                    if (isToday) {
                                        Modifier.border(
                                            BorderStroke(2.dp, MaterialTheme.colorScheme.onSurface),
                                            RoundedCornerShape(tokens.tileCornerRadius + 4.dp)
                                        )
                                    } else Modifier
                                )
                                .clickable(enabled = !isFuture) { onSelectDate(date) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = dayNum.toString(),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isFuture) {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                } else {
                                    tileTextColorFor(rec)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun tileColorFor(record: DailyUsageEntity?): Color {
    val cs = MaterialTheme.colorScheme
    if (record == null) return cs.surfaceContainerHighest.copy(alpha = 0.55f)
    if (record.isVacation) return cs.tertiary.copy(alpha = 0.58f)
    val goal = record.goalMinutes.coerceAtLeast(1)
    val ratio = record.screenTimeMinutes.toFloat() / goal.toFloat()
    return when {
        ratio <= 0.35f -> cs.primary
        ratio <= 0.65f -> cs.primary.copy(alpha = 0.78f)
        ratio <= 0.85f -> cs.primary.copy(alpha = 0.54f)
        ratio <= 1.00f -> cs.primary.copy(alpha = 0.30f)
        else -> cs.surfaceContainerHighest
    }
}

@Composable
private fun tileTextColorFor(record: DailyUsageEntity?): Color {
    val cs = MaterialTheme.colorScheme
    if (record == null) return cs.onSurfaceVariant
    if (record.isVacation) return cs.onTertiary
    val ratio = record.screenTimeMinutes.toFloat() / record.goalMinutes.coerceAtLeast(1).toFloat()
    return if (ratio <= 0.65f) cs.onPrimary else cs.onSurface
}

@Composable
internal fun DayDetailSheetContent(
    date: IsleDate,
    record: DailyUsageEntity?,
    locale: Locale,
    onClose: () -> Unit
) {
    val tokens = LocalIsleDesign.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = tokens.screenGutter)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = date.formatMedium(locale),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground
        )

        val statusRes = when {
            record == null -> R.string.day_detail_status_no_data
            record.isVacation -> R.string.day_detail_status_vacation
            record.isUnderGoal -> R.string.day_detail_status_under
            else -> R.string.day_detail_status_over
        }
        Surface(
            shape = RoundedCornerShape(tokens.pillCornerRadius),
            color = MaterialTheme.colorScheme.primaryContainer
        ) {
            Text(
                text = stringResource(statusRes),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }

        if (record != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DetailMetricTile(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.day_detail_screen_time),
                    value = formatDuration(record.screenTimeMinutes)
                )
                DetailMetricTile(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.day_detail_goal),
                    value = formatDuration(record.goalMinutes)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DetailMetricTile(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.day_detail_energy),
                    value = "${record.energyRemaining} ⚡"
                )
                DetailMetricTile(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.day_detail_coins),
                    value = "+${record.coinsEarned} 🪙"
                )
            }

            val topApps = remember(record.topAppsSummary) {
                TopAppsCodec.decode(record.topAppsSummary)
            }
            if (topApps.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(
                    text = stringResource(R.string.day_detail_top_apps),
                    style = MaterialTheme.typography.titleMedium
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    topApps.forEach { (appName, mins) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = appName,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = formatDuration(mins),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
        Button(
            onClick = onClose,
            modifier = Modifier
                .fillMaxWidth()
                .height(tokens.primaryButtonHeight)
                .testTag("day_detail_close_button"),
            shape = RoundedCornerShape(tokens.pillCornerRadius)
        ) {
            Text(stringResource(R.string.day_detail_close))
        }
    }
}

@Composable
private fun DetailMetricTile(
    modifier: Modifier,
    label: String,
    value: String
) {
    val tokens = LocalIsleDesign.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(tokens.iconTileCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
