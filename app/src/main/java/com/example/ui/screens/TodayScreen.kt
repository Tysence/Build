package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.BeachAccess
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BeachAccess
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.FilterCenterFocus
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.AppCategory
import com.example.data.local.AppLimitEntity
import com.example.data.local.AppUsageSlice
import com.example.data.local.DailyUsageEntity
import com.example.domain.IslandEconomy
import com.example.domain.IsleDate
import com.example.domain.StreakCalculator
import com.example.ui.IsleUiState
import com.example.ui.canvas.ScreenTimeTrendChart
import com.example.ui.canvas.TrendChartPoint
import com.example.ui.components.AppLimitBottomSheet
import com.example.ui.components.AppLimitTarget
import com.example.ui.components.BlockAppBottomSheet
import com.example.ui.components.CategoryChipsRow
import com.example.ui.components.ExpressDotProgressBar
import com.example.ui.components.ExpressSegmentedPill
import com.example.ui.components.premiumPressScale
import com.example.ui.components.categoryIcon
import com.example.ui.components.categoryLabelRes
import com.example.ui.components.formatDuration
import com.example.ui.components.PremiumMotion
import com.example.ui.components.motionStaggeredEntrance
import com.example.ui.components.premiumClickable
import com.example.ui.components.premiumSelectionScale
import com.example.ui.components.premiumVerticalTickTransform
import com.example.ui.components.readableAppTint
import com.example.ui.components.rememberPremiumTick
import com.example.ui.components.warningAccentColor
import com.example.ui.theme.IsleCard
import com.example.ui.theme.LocalIsleDesign
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import com.example.data.local.TopAppsCodec
import com.example.ui.theme.DesignStyle
import com.example.ui.theme.TrendStartView
import java.text.SimpleDateFormat
import java.util.Locale

internal enum class TrendChartRange { WEEK, MONTH, YEAR }
internal enum class AppSortMode { MOST_USED, ALPHABETICAL, LIMITS_FIRST }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(
    state: IsleUiState,
    isRefreshing: Boolean = false,
    onRefreshUsage: () -> Unit = {},
    onOpenUsageSettings: () -> Unit,
    onToggleVacationMode: (Boolean) -> Unit,
    onSelectDate: (IsleDate) -> Unit,
    onSaveAppLimit: (packageName: String, appLabel: String, limitMinutes: Int) -> Unit,
    onRemoveAppLimit: (packageName: String) -> Unit,
    onSetAppBlocked: (packageName: String, appLabel: String, blocked: Boolean) -> Unit = { _, _, _ -> },
    onTrendRangeChanged: (String) -> Unit = {},
    isFocusedContentActive: Boolean = false,
    onOpenFocusedContent: () -> Unit = {},
    onOpenPlan: () -> Unit = {},
    onOpenIsland: () -> Unit = {},
    onOpenStats: () -> Unit = {},
    onOpenSettings: () -> Unit = {}
) {
    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    val tickHaptic = rememberPremiumTick()
    val pullRefreshState = rememberPullToRefreshState()
    val warnColor = warningAccentColor()
    val locale = LocalConfiguration.current.locales.get(0) ?: Locale.getDefault()
    val today = state.todayDate
    val historyByIso = remember(state.history) { state.history.associateBy { it.dateIso } }

    val initialRange = remember(state.prefs.trendStartView, state.prefs.lastTrendRange) {
        when (state.prefs.trendStartView) {
            TrendStartView.WEEK -> TrendChartRange.WEEK
            TrendStartView.MONTH -> TrendChartRange.MONTH
            TrendStartView.YEAR -> TrendChartRange.YEAR
            TrendStartView.LAST_USED -> runCatching {
                TrendChartRange.valueOf(state.prefs.lastTrendRange)
            }.getOrDefault(TrendChartRange.WEEK)
        }
    }
    var chartRange by remember(initialRange) { mutableStateOf(initialRange) }
    var selectedCategory by remember { mutableStateOf(AppCategory.ALL) }
    var sortMode by remember { mutableStateOf(AppSortMode.MOST_USED) }
    var hideExcluded by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showScreenTimeApps by rememberSaveable(tokens.style) {
        mutableStateOf(tokens.style == DesignStyle.MINIMAL)
    }
    var appliedPastFirst by remember { mutableStateOf(false) }

    LaunchedEffect(state.prefs.openPastDaysFirst) {
        if (state.prefs.openPastDaysFirst && !appliedPastFirst && state.selectedDate == today) {
            appliedPastFirst = true
            onSelectDate(today.minusDays(1))
        }
    }

    // App Limit & Block App sheet/menu state
    var showLimitSheet by remember { mutableStateOf(false) }
    var limitTarget by remember { mutableStateOf<AppLimitTarget?>(null) }
    var showBlockAppSheet by remember { mutableStateOf(false) }
    var showPlusMenu by remember { mutableStateOf(false) }

    BackHandler(enabled = showPlusMenu) {
        showPlusMenu = false
    }

    // Resolve selected day's numbers (live for today, Room record for past days)
    val selectedDate = state.selectedDate
    val isViewingToday = selectedDate == today
    val selectedRec = historyByIso[selectedDate.toIso()]
    val displayMinutes = if (isViewingToday) state.todayMinutes else (selectedRec?.screenTimeMinutes ?: 0)
    val displayGoal = if (isViewingToday) state.prefs.dailyGoalMinutes else (selectedRec?.goalMinutes ?: state.prefs.dailyGoalMinutes)
    val displayVacation = if (isViewingToday) state.prefs.vacationMode else (selectedRec?.isVacation ?: false)
    val displayEnergy = if (displayVacation) 0 else IslandEconomy.calculateDailyEnergy(displayMinutes, displayGoal)
    val isOverGoal = !displayVacation && displayMinutes > displayGoal
    val goalProgress by animateFloatAsState(
        targetValue = (displayMinutes.toFloat() / displayGoal.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f),
        animationSpec = tokens.floatSpring,
        label = "trend_goal_progress"
    )

    // Greeting based on local hour of day (respecting dayStartHour offset)
    val greetingRes = remember(state.prefs.dayStartHour) {
        val rawHour = IsleDate.currentHourOfDay()
        val adjusted = (rawHour - state.prefs.dayStartHour + 24) % 24
        when (adjusted) {
            in 4..11 -> R.string.greeting_morning
            in 12..17 -> R.string.greeting_afternoon
            else -> R.string.greeting_evening
        }
    }
    val formattedSelectedDate = remember(selectedDate, locale) {
        val fmt = SimpleDateFormat("EEEE, d MMM", locale)
        fmt.format(selectedDate.toCalendar().time)
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
    }

    // Rotating calm quote from strings.xml (or user's custom local quote)
    val quotes = stringArrayResource(R.array.trend_motivational_quotes)
    val quoteText = remember(selectedDate, quotes, state.prefs.customQuote) {
        if (state.prefs.customQuote.isNotBlank()) {
            state.prefs.customQuote
        } else {
            val idx = ((selectedDate.year * 372 + selectedDate.month * 31 + selectedDate.day) % quotes.size)
                .coerceIn(0, quotes.lastIndex)
            quotes[idx]
        }
    }

    // Build 7-day per-app mini activity lookup from Room history
    val last7Dates = remember(today) { (6 downTo 0).map { today.minusDays(it) } }
    val appActivity7d = remember(historyByIso, last7Dates, state.todayApps, today) {
        val map = mutableMapOf<String, MutableList<Int>>()
        last7Dates.forEachIndexed { dayIdx, date ->
            if (date == today) {
                state.todayApps.forEach { slice ->
                    val arr = map.getOrPut(slice.appLabel.lowercase()) { MutableList(7) { 0 } }
                    arr[dayIdx] = slice.minutes
                }
            } else {
                val rec = historyByIso[date.toIso()]
                if (rec != null) {
                    TopAppsCodec.decode(rec.topAppsSummary).forEach { (name, mins) ->
                        val arr = map.getOrPut(name.lowercase()) { MutableList(7) { 0 } }
                        arr[dayIdx] = mins
                    }
                }
            }
        }
        map
    }

    // Build chart series for Week / Month / Year
    val chartPoints = remember(chartRange, state.history, today, locale) {
        buildTrendChartPoints(chartRange, historyByIso, today, locale)
    }

    // Build available categories + filtered/sorted app list
    val visibleCategories = remember(state.selectedDateApps) {
        val core = listOf(
            AppCategory.ALL,
            AppCategory.SOCIAL,
            AppCategory.VIDEO,
            AppCategory.GAMES,
            AppCategory.AUDIO,
            AppCategory.PRODUCTIVITY,
            AppCategory.NEWS,
            AppCategory.MAPS,
            AppCategory.OTHER
        )
        val present = state.selectedDateApps.map { it.category }.toSet()
        core.filter { it == AppCategory.ALL || it in present || it in listOf(AppCategory.SOCIAL, AppCategory.VIDEO, AppCategory.GAMES) }
    }

    val filteredApps = remember(
        state.selectedDateApps,
        selectedCategory,
        sortMode,
        hideExcluded,
        state.appLimits,
        state.prefs.onlyWithLimits,
        state.prefs.hideUnderLimit,
        state.prefs.completedLast
    ) {
        state.selectedDateApps
            .filter { slice ->
                val limit = state.appLimits[slice.packageName]
                val isUnderLimit = limit != null && slice.minutes <= limit.limitMinutes
                (!hideExcluded || !slice.isExcluded) &&
                    (selectedCategory == AppCategory.ALL || slice.category == selectedCategory) &&
                    (!state.prefs.onlyWithLimits || limit != null) &&
                    (!state.prefs.hideUnderLimit || !isUnderLimit)
            }
            .let { list ->
                val base = when (sortMode) {
                    AppSortMode.MOST_USED -> list.sortedByDescending { it.minutes }
                    AppSortMode.ALPHABETICAL -> list.sortedBy { it.appLabel.lowercase() }
                    AppSortMode.LIMITS_FIRST -> list.sortedWith(
                        compareByDescending<AppUsageSlice> { it.packageName in state.appLimits }
                            .thenByDescending { it.minutes }
                    )
                }
                if (state.prefs.completedLast) {
                    base.sortedBy { slice ->
                        val limit = state.appLimits[slice.packageName]
                        val under = limit != null && slice.minutes <= limit.limitMinutes
                        if (under) 1 else 0
                    }
                } else {
                    base
                }
            }
    }

    val refreshContainerColor = if (tokens.isDark) Color(0xFF1F2221) else cs.surfaceContainerHigh
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = {
            tickHaptic()
            onRefreshUsage()
        },
        state = pullRefreshState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("trend_pull_to_refresh"),
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = pullRefreshState,
                isRefreshing = isRefreshing,
                containerColor = refreshContainerColor,
                color = cs.primary,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    ) {
    if (tokens.style == DesignStyle.MINIMAL) {
        MinimalTodayContent(
            state = state,
            today = today,
            selectedDate = selectedDate,
            formattedSelectedDate = formattedSelectedDate,
            displayMinutes = displayMinutes,
            displayGoal = displayGoal,
            displayEnergy = displayEnergy,
            displayVacation = displayVacation,
            isOverGoal = isOverGoal,
            goalProgress = goalProgress,
            historyByIso = historyByIso,
            appActivity7d = appActivity7d,
            visibleCategories = visibleCategories,
            selectedCategory = selectedCategory,
            onSelectCategory = { selectedCategory = it },
            filteredApps = filteredApps,
            sortMode = sortMode,
            onSortModeChange = { sortMode = it },
            hideExcluded = hideExcluded,
            onToggleHideExcluded = { hideExcluded = !hideExcluded },
            chartRange = chartRange,
            onChartRangeChange = {
                chartRange = it
                onTrendRangeChanged(it.name)
            },
            chartPoints = chartPoints,
            locale = locale,
            onOpenUsageSettings = onOpenUsageSettings,
            onToggleVacationMode = onToggleVacationMode,
            onSelectDate = onSelectDate,
            onOpenAddLimit = { target ->
                limitTarget = target
                showLimitSheet = true
            },
            onOpenBlockApp = {
                showBlockAppSheet = true
            },
            isFocusedContentActive = isFocusedContentActive,
            onOpenFocusedContent = onOpenFocusedContent,
            onOpenPlan = onOpenPlan,
            onOpenIsland = onOpenIsland,
            onOpenStats = onOpenStats,
            onOpenSettings = onOpenSettings
        )
    } else {
    var entranceVisible by rememberSaveable { mutableStateOf(tokens.reduceMotion) }
    LaunchedEffect(Unit) {
        entranceVisible = true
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
                .padding(horizontal = tokens.screenGutter, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(tokens.rowSpacing)
        ) {
            val isClassic = tokens.style == DesignStyle.CLASSIC

            if (isClassic) {
                // Classic Top Bar matching Classic Today screenshot: "Today" left; circular vacation, pill Focus, bright "+ Limit" pill right
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .motionStaggeredEntrance(index = 0, visible = entranceVisible)
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (isFocusedContentActive) cs.primaryContainer else cs.surfaceContainerLow,
                        border = BorderStroke(
                            1.dp,
                            if (isFocusedContentActive) cs.primary else cs.outlineVariant
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .premiumClickable(pressedScale = 0.88f) { onOpenFocusedContent() }
                            .testTag("focused_content_entry_classic")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.FilterCenterFocus,
                                contentDescription = stringResource(R.string.focused_content_entry_cd),
                                tint = if (isFocusedContentActive) cs.primary else cs.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.today_classic_title),
                        style = MaterialTheme.typography.headlineLarge,
                        color = cs.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    val vacActive = state.prefs.vacationMode
                    Surface(
                        shape = CircleShape,
                        color = if (vacActive) cs.primaryContainer else cs.surfaceContainerLow,
                        border = BorderStroke(1.dp, if (vacActive) cs.primary else cs.outlineVariant),
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .premiumClickable(pressedScale = 0.88f) { onToggleVacationMode(!vacActive) }
                            .testTag("trend_vacation_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (vacActive) Icons.Rounded.BeachAccess else Icons.Outlined.BeachAccess,
                                contentDescription = stringResource(R.string.trend_vacation_toggle_desc),
                                tint = if (vacActive) cs.primary else cs.onSurface,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    Box {
                        Surface(
                            shape = CircleShape,
                            color = cs.primary,
                            modifier = Modifier
                                .height(40.dp)
                                .clip(CircleShape)
                                .premiumClickable(pressedScale = 0.92f) {
                                    showPlusMenu = true
                                }
                                .testTag("trend_add_limit_fab")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = stringResource(R.string.trend_add_limit_fab),
                                    tint = cs.onPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = stringResource(R.string.today_classic_new_limit),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = cs.onPrimary
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = showPlusMenu,
                            onDismissRequest = { showPlusMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.trend_fab_daily_limit_title)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Timer,
                                        contentDescription = null,
                                        tint = cs.primary
                                    )
                                },
                                onClick = {
                                    showPlusMenu = false
                                    limitTarget = null
                                    showLimitSheet = true
                                },
                                modifier = Modifier.testTag("trend_fab_daily_limit")
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.trend_fab_block_app_title)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Block,
                                        contentDescription = null,
                                        tint = cs.error
                                    )
                                },
                                onClick = {
                                    showPlusMenu = false
                                    showBlockAppSheet = true
                                },
                                modifier = Modifier.testTag("trend_fab_block_app")
                            )
                        }
                    }
                }

                // Week Strip
                if (state.prefs.showWeekStrip) {
                    WeekStripRow(
                        today = today,
                        selectedDate = selectedDate,
                        weekStartsMonday = state.prefs.weekStartsMonday,
                        connectTheDays = state.prefs.connectTheDays,
                        historyByIso = historyByIso,
                        onSelectDate = onSelectDate
                    )
                }

                // Motivational quote directly under week strip (matching Classic screenshot)
                if (state.prefs.showQuotes) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = cs.primary,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(16.dp)
                        )
                        AnimatedContent(
                            targetState = quoteText,
                            transitionSpec = { premiumVerticalTickTransform(reduceMotion = tokens.reduceMotion) },
                            label = "classic_quote_anim"
                        ) { q ->
                            Text(
                                text = q,
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSurfaceVariant
                            )
                        }
                    }
                }

                // Classic Summary Card with circular progress ring on the right (matching Classic screenshot)
                if (state.prefs.showProgressOnToday) {
                    val pct = (goalProgress * 100f).toInt().coerceIn(0, 100)
                    val ringColor = when {
                        displayVacation -> cs.tertiary
                        isOverGoal -> warnColor
                        else -> cs.primary
                    }
                    IsleCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = tokens.summaryCardMinHeight)
                            .motionStaggeredEntrance(index = 2, visible = entranceVisible)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = formattedSelectedDate,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = cs.onSurfaceVariant
                                )
                                AnimatedContent(
                                    targetState = stringResource(
                                        R.string.today_classic_of_goal,
                                        formatCompactHours(displayMinutes),
                                        formatGoalShort(displayGoal)
                                    ),
                                    transitionSpec = { premiumVerticalTickTransform(reduceMotion = tokens.reduceMotion) },
                                    label = "classic_hero_hours"
                                ) { heroText ->
                                    Text(
                                        text = heroText,
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = cs.onSurface,
                                        modifier = Modifier.testTag("trend_hero_hours")
                                    )
                                }
                                val statusText = when {
                                    displayVacation -> stringResource(R.string.trend_status_vacation)
                                    isOverGoal -> stringResource(R.string.trend_status_over)
                                    else -> stringResource(R.string.trend_status_under, displayEnergy)
                                }
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ringColor
                                )
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            Box(
                                modifier = Modifier.size(62.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                val track = cs.surfaceContainerHighest
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val stroke = 5.5.dp.toPx()
                                    drawArc(
                                        color = track,
                                        startAngle = 0f,
                                        sweepAngle = 360f,
                                        useCenter = false,
                                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                                    )
                                    if (goalProgress > 0.01f) {
                                        drawArc(
                                            color = ringColor,
                                            startAngle = -90f,
                                            sweepAngle = 360f * goalProgress.coerceIn(0f, 1f),
                                            useCenter = false,
                                            style = Stroke(width = stroke, cap = StrokeCap.Round)
                                        )
                                    }
                                }
                                Text(
                                    text = "$pct%",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = cs.onSurface
                                )
                            }
                        }
                    }
                }
            } else {
                // Express & Minimal header + summary layout
                // 1. Top utility bar: Focused Content entry (top-left) and vacation-mode icon button (top-right)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (isFocusedContentActive) cs.primaryContainer else cs.surfaceContainer,
                        tonalElevation = 0.dp,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(CircleShape)
                            .premiumClickable(pressedScale = 0.92f) { onOpenFocusedContent() }
                            .testTag("focused_content_entry_express")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FilterCenterFocus,
                                contentDescription = stringResource(R.string.focused_content_entry_cd),
                                tint = if (isFocusedContentActive) cs.onPrimaryContainer else cs.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                            Text(
                                text = stringResource(R.string.focused_content_title),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = if (isFocusedContentActive) cs.onPrimaryContainer else cs.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isFocusedContentActive) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(cs.primary)
                                )
                            }
                        }
                    }

                    val vacActive = state.prefs.vacationMode
                    Surface(
                        shape = CircleShape,
                        color = if (vacActive) cs.primaryContainer else Color.Transparent,
                        modifier = Modifier
                            .size(tokens.actionButtonSize)
                            .clip(CircleShape)
                            .premiumClickable(pressedScale = 0.88f) { onToggleVacationMode(!vacActive) }
                            .testTag("trend_vacation_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (vacActive) Icons.Rounded.BeachAccess else Icons.Outlined.BeachAccess,
                                contentDescription = stringResource(R.string.trend_vacation_toggle_desc),
                                tint = if (vacActive) cs.onPrimaryContainer else cs.onBackground,
                                modifier = Modifier.size(tokens.iconSize)
                            )
                        }
                    }
                }

                // 2. Week Strip (Sun-Sat or Mon-Sun)
                if (state.prefs.showWeekStrip) {
                    WeekStripRow(
                        today = today,
                        selectedDate = selectedDate,
                        weekStartsMonday = state.prefs.weekStartsMonday,
                        connectTheDays = state.prefs.connectTheDays,
                        historyByIso = historyByIso,
                        onSelectDate = onSelectDate
                    )
                }

                // 3. Bold Greeting (28sp) + Date on left; Hero Screen-Time Hours (42sp) / Goal on right
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .motionStaggeredEntrance(index = 1, visible = entranceVisible)
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(greetingRes),
                            style = MaterialTheme.typography.headlineLarge,
                            color = cs.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = formattedSelectedDate,
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onSurfaceVariant
                        )
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Row(verticalAlignment = Alignment.Bottom) {
                        AnimatedContent(
                            targetState = formatCompactHours(displayMinutes),
                            transitionSpec = { premiumVerticalTickTransform(reduceMotion = tokens.reduceMotion) },
                            label = "express_hero_hours"
                        ) { hoursText ->
                            Text(
                                text = hoursText,
                                style = MaterialTheme.typography.displayLarge,
                                color = if (isOverGoal) warnColor else cs.primary,
                                modifier = Modifier.testTag("trend_hero_hours")
                            )
                        }
                        Text(
                            text = "/${formatGoalShort(displayGoal)}",
                            style = MaterialTheme.typography.titleMedium,
                            color = cs.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 5.dp, start = 2.dp)
                        )
                    }
                }

                // 4. Summary Card (~140dp): status dot & text, 6dp progress bar with end dot, 3 divided stats
                if (state.prefs.showProgressOnToday) {
                    val calmDone = state.prefs.quietOnceDone && !isOverGoal && !displayVacation
                    IsleCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = tokens.summaryCardMinHeight)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(tokens.cardPadding),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            val statusColor = when {
                                displayVacation -> cs.tertiary
                                isOverGoal -> warnColor
                                calmDone -> cs.primary.copy(alpha = 0.86f)
                                else -> cs.primary
                            }
                            val statusText = when {
                                displayVacation -> stringResource(R.string.trend_status_vacation)
                                isOverGoal -> stringResource(R.string.trend_status_over)
                                else -> stringResource(R.string.trend_status_under, displayEnergy)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(statusColor)
                                )
                                Spacer(modifier = Modifier.width(7.dp))
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = cs.onSurfaceVariant
                                )
                            }

                            ExpressDotProgressBar(
                                progress = goalProgress,
                                fillColor = statusColor,
                                height = tokens.progressBarHeight
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SummaryStatColumn(
                                    modifier = Modifier.weight(1f),
                                    icon = Icons.Rounded.LocalFireDepartment,
                                    iconTint = cs.primary,
                                    value = state.streak.currentStreak.toString(),
                                    label = stringResource(R.string.stats_current_streak)
                                )
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .height(30.dp)
                                        .background(cs.outlineVariant)
                                )
                                SummaryStatColumn(
                                    modifier = Modifier.weight(1f),
                                    icon = Icons.Rounded.EmojiEvents,
                                    iconTint = warnColor,
                                    value = state.streak.bestStreak.toString(),
                                    label = stringResource(R.string.stats_best_streak)
                                )
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .height(30.dp)
                                        .background(cs.outlineVariant)
                                )
                                SummaryStatColumn(
                                    modifier = Modifier.weight(1f),
                                    icon = Icons.Rounded.TrackChanges,
                                    iconTint = cs.primary,
                                    value = "${state.streak.consistencyLast7Days}%",
                                    label = stringResource(R.string.trend_consistency)
                                )
                            }
                        }
                    }
                }

                // 5. Sparkle icon + rotating calm motivational line (or user custom quote)
                if (state.prefs.showQuotes) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = cs.primary,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(16.dp)
                        )
                        Text(
                            text = quoteText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height((tokens.sectionSpacing - tokens.rowSpacing).coerceAtLeast(0.dp)))

            // 6. Segmented Pill Week | Month | Year (46dp / 36dp) + Trend Line Chart Card
            if (state.prefs.showViewSwitcher) {
                ExpressSegmentedPill(
                    options = listOf(
                        TrendChartRange.WEEK to stringResource(R.string.stats_range_week),
                        TrendChartRange.MONTH to stringResource(R.string.stats_range_month),
                        TrendChartRange.YEAR to stringResource(R.string.stats_range_year)
                    ),
                    selected = chartRange,
                    onSelect = {
                        chartRange = it
                        onTrendRangeChanged(it.name)
                    },
                    tagPrefix = "trend_range"
                )
            }

            IsleCard(modifier = Modifier.fillMaxWidth()) {
                ScreenTimeTrendChart(
                    points = chartPoints,
                    goalMinutes = state.prefs.dailyGoalMinutes,
                    modifier = Modifier.padding(tokens.cardPadding)
                )
            }

            // 7. Category Chips (38dp visual / 44dp touch) + Round Green Filter/Sort Button
            CategoryChipsRow(
                categories = visibleCategories,
                selectedCategory = selectedCategory,
                onSelectCategory = { selectedCategory = it },
                trailingContent = {
                    val filterShape = if (isClassic) RoundedCornerShape(12.dp) else CircleShape
                    val arrowRotation by animateFloatAsState(
                        targetValue = if (showScreenTimeApps) 180f else 0f,
                        animationSpec = if (tokens.reduceMotion) snap() else PremiumMotion.FluidSpring,
                        label = "trend_apps_arrow_rotation"
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Arrow button to show / hide screen-time apps (hidden by default)
                        Box(
                            modifier = Modifier
                                .size(tokens.touchTargetMin)
                                .clip(filterShape)
                                .premiumClickable(pressedScale = 0.88f) {
                                    tickHaptic()
                                    showScreenTimeApps = !showScreenTimeApps
                                }
                                .testTag("trend_toggle_apps_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = filterShape,
                                color = if (showScreenTimeApps) cs.primaryContainer else cs.surfaceContainerHigh,
                                modifier = Modifier.size(tokens.filterChipHeight)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = stringResource(
                                            if (showScreenTimeApps) R.string.trend_hide_apps_cd
                                            else R.string.trend_show_apps_cd
                                        ),
                                        tint = if (showScreenTimeApps) cs.onPrimaryContainer else cs.onSurfaceVariant,
                                        modifier = Modifier
                                            .size(22.dp)
                                            .graphicsLayer { rotationZ = arrowRotation }
                                    )
                                }
                            }
                        }

                        Box {
                            Box(
                                modifier = Modifier
                                    .size(tokens.touchTargetMin)
                                    .clip(filterShape)
                                    .premiumClickable(pressedScale = 0.88f) { showSortMenu = true }
                                    .testTag("trend_filter_sort_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    shape = filterShape,
                                    color = cs.primary,
                                    modifier = Modifier.size(tokens.filterChipHeight)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.FilterList,
                                            contentDescription = stringResource(R.string.trend_filter_sort_desc),
                                            tint = cs.onPrimary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }

                            DropdownMenu(
                                expanded = showSortMenu,
                                onDismissRequest = { showSortMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.trend_sort_most_used)) },
                                    trailingIcon = if (sortMode == AppSortMode.MOST_USED) {
                                        { Icon(Icons.Rounded.Check, contentDescription = null) }
                                    } else null,
                                    onClick = {
                                        sortMode = AppSortMode.MOST_USED
                                        showSortMenu = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.trend_sort_name)) },
                                    trailingIcon = if (sortMode == AppSortMode.ALPHABETICAL) {
                                        { Icon(Icons.Rounded.Check, contentDescription = null) }
                                    } else null,
                                    onClick = {
                                        sortMode = AppSortMode.ALPHABETICAL
                                        showSortMenu = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.trend_sort_limits)) },
                                    trailingIcon = if (sortMode == AppSortMode.LIMITS_FIRST) {
                                        { Icon(Icons.Rounded.Check, contentDescription = null) }
                                    } else null,
                                    onClick = {
                                        sortMode = AppSortMode.LIMITS_FIRST
                                        showSortMenu = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (hideExcluded) stringResource(R.string.trend_filter_show_excluded)
                                            else stringResource(R.string.trend_filter_hide_excluded)
                                        )
                                    },
                                    onClick = {
                                        hideExcluded = !hideExcluded
                                        showSortMenu = false
                                    }
                                )
                            }
                        }
                    }
                }
            )

            // Missing permission gentle CTA when Usage Access is not yet granted
            if (!state.hasUsagePermission) {
                IsleCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(tokens.cardPadding),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.today_no_usage_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = cs.onSurface
                        )
                        Text(
                            text = stringResource(R.string.today_no_usage_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onSurfaceVariant
                        )
                        Button(
                            onClick = onOpenUsageSettings,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(tokens.primaryButtonHeight)
                                .testTag("today_grant_access_button"),
                            shape = RoundedCornerShape(tokens.pillCornerRadius)
                        ) {
                            Text(
                                text = stringResource(R.string.today_grant_access_cta),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }

            // 8. App Cards (hidden by default; expanded smoothly when arrow toggle is active)
            AnimatedVisibility(
                visible = showScreenTimeApps,
                enter = expandVertically(
                    animationSpec = if (tokens.reduceMotion) snap() else PremiumMotion.FluidSizeSpring
                ) + fadeIn(),
                exit = shrinkVertically(
                    animationSpec = if (tokens.reduceMotion) snap() else PremiumMotion.FluidSizeSpring
                ) + fadeOut()
            ) {
                if (filteredApps.isEmpty()) {
                    IsleCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = if (state.selectedDateApps.isEmpty()) {
                                stringResource(R.string.today_no_usage_title)
                            } else {
                                stringResource(R.string.trend_empty_category)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onSurfaceVariant,
                            modifier = Modifier.padding(tokens.cardPadding)
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(tokens.cardSpacing)) {
                        filteredApps.forEach { slice ->
                            val appLimit = state.appLimits[slice.packageName]
                            val weeklyHistory = appActivity7d[slice.appLabel.lowercase()] ?: emptyList()
                            TrendAppCard(
                                slice = slice,
                                appLimit = appLimit,
                                isBlocked = slice.packageName in state.blockedApps,
                                dailyGoalMinutes = displayGoal,
                                showActivityStrip = state.prefs.showActivityOnCards,
                                weeklyActivityMinutes = weeklyHistory,
                                swipeEnabled = state.prefs.swipeAppCards,
                                onSetLimitClick = {
                                    limitTarget = AppLimitTarget(
                                        packageName = slice.packageName,
                                        appLabel = slice.appLabel,
                                        category = slice.category,
                                        dominantColorArgb = slice.dominantColorArgb
                                    )
                                    showLimitSheet = true
                                }
                            )
                        }
                    }
                }
            }

            // Scroll clearance for floating nav bar (+ FAB in Express/Minimal)
            Spacer(
                modifier = Modifier.height(
                    when {
                        tokens.style == DesignStyle.CLASSIC -> 104.dp
                        tokens.useFloatingNavBar -> 144.dp
                        else -> 84.dp
                    }
                )
            )
        }

        // 9. Floating "+" FAB & speed-dial menu for Express (Daily app limit + Block app)
        if (tokens.style != DesignStyle.CLASSIC) {
            AnimatedVisibility(
                visible = showPlusMenu,
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(120)),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = if (tokens.isDark) 0.56f else 0.28f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { showPlusMenu = false }
                )
            }

            val fabRotation by animateFloatAsState(
                targetValue = if (showPlusMenu) 45f else 0f,
                animationSpec = if (tokens.reduceMotion) snap() else tokens.floatSpring,
                label = "trend_fab_rotation"
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(
                        end = tokens.screenGutter,
                        bottom = if (tokens.useFloatingNavBar) 82.dp else 16.dp
                    ),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AnimatedVisibility(
                    visible = showPlusMenu,
                    enter = fadeIn(tween(160)) + slideInVertically(
                        animationSpec = if (tokens.reduceMotion) snap() else PremiumMotion.FluidIntOffsetSpring
                    ) { it / 2 } + scaleIn(
                        initialScale = 0.92f,
                        transformOrigin = TransformOrigin(1f, 1f),
                        animationSpec = tween(160)
                    ),
                    exit = fadeOut(tween(110)) + slideOutVertically(tween(110)) { it / 3 } + scaleOut(
                        targetScale = 0.94f,
                        transformOrigin = TransformOrigin(1f, 1f),
                        animationSpec = tween(110)
                    )
                ) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(bottom = 4.dp)
                    ) {
                        TrendFabMenuOption(
                            icon = Icons.Rounded.Block,
                            title = stringResource(R.string.trend_fab_block_app_title),
                            subtitle = if (state.blockedApps.isNotEmpty()) {
                                stringResource(
                                    R.string.trend_fab_block_app_active_subtitle,
                                    state.blockedApps.size
                                )
                            } else {
                                stringResource(R.string.trend_fab_block_app_subtitle)
                            },
                            isDestructiveAccent = true,
                            testTag = "trend_fab_block_app",
                            onClick = {
                                showPlusMenu = false
                                showBlockAppSheet = true
                            }
                        )
                        TrendFabMenuOption(
                            icon = Icons.Rounded.Timer,
                            title = stringResource(R.string.trend_fab_daily_limit_title),
                            subtitle = stringResource(R.string.trend_fab_daily_limit_subtitle),
                            isDestructiveAccent = false,
                            testTag = "trend_fab_daily_limit",
                            onClick = {
                                showPlusMenu = false
                                limitTarget = null
                                showLimitSheet = true
                            }
                        )
                    }
                }

                Surface(
                    shape = tokens.fabShape,
                    color = cs.primary,
                    modifier = Modifier
                        .size(tokens.fabSize)
                        .clip(tokens.fabShape)
                        .premiumClickable(pressedScale = 0.88f) {
                            showPlusMenu = !showPlusMenu
                        }
                        .testTag("trend_add_limit_fab")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.trend_add_limit_fab),
                            tint = cs.onPrimary,
                            modifier = Modifier
                                .size(26.dp)
                                .rotate(fabRotation)
                        )
                    }
                }
            }
        }
    }
    }
    }

    if (showLimitSheet) {
        AppLimitBottomSheet(
            initialTarget = limitTarget,
            launchableApps = state.launchableApps,
            existingLimits = state.appLimits,
            onSaveLimit = onSaveAppLimit,
            onRemoveLimit = onRemoveAppLimit,
            onDismiss = { showLimitSheet = false }
        )
    }

    if (showBlockAppSheet) {
        BlockAppBottomSheet(
            launchableApps = state.launchableApps,
            blockedApps = state.blockedApps,
            onToggleBlock = onSetAppBlocked,
            onDismiss = { showBlockAppSheet = false }
        )
    }
}

@Composable
private fun TrendFabMenuOption(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isDestructiveAccent: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val tick = rememberPremiumTick()
    val interaction = remember { MutableInteractionSource() }
    val accent = if (isDestructiveAccent) cs.error else cs.primary
    val accentBg = if (isDestructiveAccent) cs.errorContainer else cs.primaryContainer
    Surface(
        onClick = {
            tick()
            onClick()
        },
        interactionSource = interaction,
        shape = RoundedCornerShape(20.dp),
        color = if (tokens.isDark) cs.surfaceContainerHigh else cs.surfaceContainerLowest,
        border = BorderStroke(
            width = 1.dp,
            color = accent.copy(alpha = 0.45f)
        ),
        shadowElevation = 6.dp,
        modifier = Modifier
            .widthIn(min = 224.dp, max = 286.dp)
            .heightIn(min = 56.dp)
            .premiumPressScale(interaction, pressedScale = 0.95f)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accentBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f, fill = false)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun WeekStripRow(
    today: IsleDate,
    selectedDate: IsleDate,
    weekStartsMonday: Boolean,
    connectTheDays: Boolean,
    historyByIso: Map<String, DailyUsageEntity>,
    onSelectDate: (IsleDate) -> Unit
) {
    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val tick = rememberPremiumTick()
    val latestSelected by rememberUpdatedState(selectedDate)
    val latestToday by rememberUpdatedState(today)
    val latestOnSelect by rememberUpdatedState(onSelectDate)
    val swipeThresholdPx = with(density) { 36.dp.toPx() }

    val weekStart = remember(selectedDate, weekStartsMonday) {
        val offset = if (weekStartsMonday) {
            selectedDate.dayOfWeekMon1() - 1
        } else {
            selectedDate.dayOfWeekMon1() % 7
        }
        selectedDate.minusDays(offset)
    }
    val days = remember(weekStart) { (0..6).map { weekStart.plusDays(it) } }
    val weekdayLabels = if (weekStartsMonday) {
        listOf(
            R.string.weekday_short_mon, R.string.weekday_short_tue, R.string.weekday_short_wed,
            R.string.weekday_short_thu, R.string.weekday_short_fri, R.string.weekday_short_sat,
            R.string.weekday_short_sun
        )
    } else {
        listOf(
            R.string.weekday_short_sun, R.string.weekday_short_mon, R.string.weekday_short_tue,
            R.string.weekday_short_wed, R.string.weekday_short_thu, R.string.weekday_short_fri,
            R.string.weekday_short_sat
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(swipeThresholdPx) {
                var totalDragX = 0f
                detectHorizontalDragGestures(
                    onDragStart = { totalDragX = 0f },
                    onHorizontalDrag = { _, dragAmount -> totalDragX += dragAmount },
                    onDragCancel = { totalDragX = 0f },
                    onDragEnd = {
                        when {
                            totalDragX > swipeThresholdPx -> {
                                tick()
                                latestOnSelect(latestSelected.minusDays(1))
                            }
                            totalDragX < -swipeThresholdPx && latestSelected < latestToday -> {
                                tick()
                                latestOnSelect(latestSelected.plusDays(1))
                            }
                        }
                        totalDragX = 0f
                    }
                )
            }
            .testTag("trend_week_strip"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        days.forEachIndexed { idx, date ->
            val isToday = date == today
            val isSelected = date == selectedDate
            val isFuture = date > today
            val rec = historyByIso[date.toIso()]
            val underGoal = rec != null &&
                !rec.isVacation &&
                rec.isUnderGoal &&
                StreakCalculator.isCompletedRecord(rec, today) &&
                !isFuture

            val isClassicStyle = tokens.style == DesignStyle.CLASSIC
            val circleBg by animateColorAsState(
                targetValue = when {
                    isClassicStyle && (isToday || isSelected) -> cs.primaryContainer
                    isClassicStyle -> Color.Transparent
                    underGoal && !isToday -> cs.primary
                    isSelected && underGoal -> cs.primary
                    isSelected -> cs.surfaceContainerHigh
                    else -> cs.surfaceContainerLow
                },
                label = "week_day_bg_$idx"
            )
            val numberColor = when {
                isFuture -> cs.onSurfaceVariant.copy(alpha = 0.45f)
                isClassicStyle && (isToday || isSelected) -> cs.onBackground
                isClassicStyle -> cs.onSurface
                (underGoal && !isToday) || (isSelected && underGoal) -> cs.onPrimary
                isToday || isSelected -> cs.onBackground
                else -> cs.onSurfaceVariant
            }
            val borderStroke = when {
                isToday -> BorderStroke(2.dp, cs.primary)
                isSelected -> BorderStroke(2.dp, if (isClassicStyle) cs.primary else cs.onBackground)
                rec?.isVacation == true -> BorderStroke(1.5.dp, cs.tertiary)
                isClassicStyle && underGoal -> BorderStroke(1.5.dp, cs.primary.copy(alpha = 0.65f))
                isClassicStyle -> BorderStroke(1.dp, cs.outlineVariant.copy(alpha = if (isFuture) 0.45f else 0.85f))
                else -> null
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = tokens.touchTargetMin)
                    .clip(RoundedCornerShape(14.dp))
                    .premiumClickable(enabled = !isFuture, pressedScale = 0.90f) { onSelectDate(date) }
                    .padding(vertical = 3.dp)
                    .testTag("week_strip_day_${date.toIso()}"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(weekdayLabels[idx]),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = if (isToday || isSelected) cs.onBackground else cs.onSurfaceVariant
                )

                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    if (connectTheDays && underGoal) {
                        val prevUnder = idx > 0 && historyByIso[days[idx - 1].toIso()]?.let { !it.isVacation && it.isUnderGoal } == true
                        val nextUnder = idx < days.lastIndex && days[idx + 1] <= today &&
                            historyByIso[days[idx + 1].toIso()]?.let { !it.isVacation && it.isUnderGoal } == true
                        if (prevUnder) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .fillMaxWidth(0.5f)
                                    .height(6.dp)
                                    .background(cs.primary.copy(alpha = 0.5f))
                            )
                        }
                        if (nextUnder) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .fillMaxWidth(0.5f)
                                    .height(6.dp)
                                    .background(cs.primary.copy(alpha = 0.5f))
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(tokens.weekStripCircleSize)
                            .premiumSelectionScale(isSelected, selectedScale = 1.07f)
                            .clip(CircleShape)
                            .background(circleBg)
                            .then(
                                if (borderStroke != null) Modifier.border(borderStroke, CircleShape)
                                else Modifier
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = date.day.toString(),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Bold
                            ),
                            color = numberColor
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryStatColumn(
    modifier: Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    value: String,
    label: String
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = cs.onSurface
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TrendAppCard(
    slice: AppUsageSlice,
    appLimit: AppLimitEntity?,
    dailyGoalMinutes: Int,
    showActivityStrip: Boolean,
    weeklyActivityMinutes: List<Int>,
    swipeEnabled: Boolean,
    onSetLimitClick: () -> Unit,
    isBlocked: Boolean = false
) {
    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    val warnColor = warningAccentColor()
    val appColor = readableAppTint(slice.dominantColorArgb, tokens.isDark)
    val targetMinutes = appLimit?.limitMinutes ?: dailyGoalMinutes.coerceAtLeast(1)
    val overLimit = !slice.isExcluded && appLimit != null && slice.minutes > appLimit.limitMinutes
    val progress = if (slice.isExcluded) 0f else (slice.minutes.toFloat() / targetMinutes.toFloat()).coerceIn(0f, 1f)
    val barColor = if (overLimit) warnColor else appColor

    val swipeModifier = if (swipeEnabled) {
        Modifier.pointerInput(slice.packageName) {
            var dragged = 0f
            detectHorizontalDragGestures(
                onDragStart = { dragged = 0f },
                onHorizontalDrag = { _, dragAmount -> dragged += dragAmount },
                onDragEnd = {
                    if (kotlin.math.abs(dragged) > 96f) {
                        onSetLimitClick()
                    }
                }
            )
        }
    } else {
        Modifier
    }

    IsleCard(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = tokens.appCardMinHeight)
            .then(swipeModifier)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = tokens.appCardMinHeight)
                .padding(tokens.cardPadding),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(tokens.iconTileSize)
                        .clip(tokens.smallTileShape)
                        .background(appColor.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = categoryIcon(slice.category),
                        contentDescription = null,
                        tint = appColor,
                        modifier = Modifier.size(tokens.iconSize)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = slice.appLabel,
                        style = MaterialTheme.typography.titleLarge,
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(tokens.pillCornerRadius),
                            color = (if (overLimit) warnColor else appColor).copy(alpha = if (tokens.isDark) 0.18f else 0.14f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AccessTime,
                                    contentDescription = null,
                                    tint = if (overLimit) warnColor else appColor,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = formatDuration(slice.minutes),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (overLimit) warnColor else appColor
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(tokens.pillCornerRadius),
                            color = cs.surfaceContainerHigh
                        ) {
                            Text(
                                text = stringResource(categoryLabelRes(slice.category)),
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }

                        if (isBlocked) {
                            Surface(
                                shape = RoundedCornerShape(tokens.pillCornerRadius),
                                color = cs.errorContainer
                            ) {
                                Text(
                                    text = stringResource(R.string.block_app_status_blocked),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = cs.onErrorContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }

                // Right-side action button honoring CheckStyle (Square, Circle, or Cookie)
                val btnBorderColor = when {
                    overLimit -> warnColor
                    appLimit != null -> cs.primary
                    else -> appColor.copy(alpha = 0.70f)
                }
                Box(
                    modifier = Modifier
                        .size(tokens.actionButtonSize)
                        .clip(tokens.checkButtonShape)
                        .border(1.5.dp, btnBorderColor, tokens.checkButtonShape)
                        .premiumClickable(pressedScale = 0.88f, onClick = onSetLimitClick)
                        .testTag("app_limit_button_${slice.packageName}"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (appLimit != null) Icons.Rounded.Timer else Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.trend_limit_button_desc, slice.appLabel),
                        tint = btnBorderColor,
                        modifier = Modifier.size(tokens.iconSize)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 6dp progress bar with trailing dot + optional 7-day mini activity dots
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ExpressDotProgressBar(
                    progress = progress,
                    fillColor = barColor,
                    height = tokens.progressBarHeight
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (slice.isExcluded) {
                            stringResource(R.string.trend_limit_excluded_label)
                        } else {
                            stringResource(
                                R.string.trend_limit_usage_of,
                                formatDuration(slice.minutes),
                                formatDuration(targetMinutes)
                            )
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (overLimit) warnColor else cs.onSurfaceVariant
                    )

                    if (showActivityStrip) {
                        val cells = if (weeklyActivityMinutes.size == 7) weeklyActivityMinutes else List(7) { 0 }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            cells.forEach { mins ->
                                val ratio = (mins.toFloat() / targetMinutes.toFloat()).coerceIn(0f, 1.2f)
                                val dotColor = when {
                                    mins <= 0 -> cs.surfaceContainerHigh
                                    ratio > 1f -> warnColor
                                    else -> barColor.copy(alpha = (0.35f + ratio * 0.65f).coerceIn(0.35f, 1f))
                                }
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(dotColor)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun formatCompactHours(minutes: Int): String {
    if (minutes <= 0) return "0h"
    if (minutes < 60) return "${minutes}m"
    val hours = minutes / 60.0
    return if (minutes % 60 == 0) {
        "${minutes / 60}h"
    } else {
        String.format(Locale.US, "%.1fh", hours)
    }
}

internal fun formatGoalShort(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h > 0 && m == 0 -> "${h}h"
        h > 0 -> "${h}h${m}m"
        else -> "${m}m"
    }
}

private fun buildTrendChartPoints(
    range: TrendChartRange,
    historyByIso: Map<String, DailyUsageEntity>,
    today: IsleDate,
    locale: Locale
): List<TrendChartPoint> {
    val dayFmt = SimpleDateFormat("EEE", locale)
    val monthFmt = SimpleDateFormat("MMM", locale)
    return when (range) {
        TrendChartRange.WEEK -> {
            (6 downTo 0).map { offset ->
                val d = today.minusDays(offset)
                val rec = historyByIso[d.toIso()]
                TrendChartPoint(
                    label = dayFmt.format(d.toCalendar().time).take(3),
                    detailLabel = d.formatMedium(locale),
                    minutes = rec?.screenTimeMinutes ?: 0,
                    hasData = rec != null,
                    isVacation = rec?.isVacation ?: false
                )
            }
        }
        TrendChartRange.MONTH -> {
            (29 downTo 0).map { offset ->
                val d = today.minusDays(offset)
                val rec = historyByIso[d.toIso()]
                TrendChartPoint(
                    label = d.day.toString(),
                    detailLabel = d.formatMedium(locale),
                    minutes = rec?.screenTimeMinutes ?: 0,
                    hasData = rec != null,
                    isVacation = rec?.isVacation ?: false
                )
            }
        }
        TrendChartRange.YEAR -> {
            (11 downTo 0).map { monthsBack ->
                val mStart = today.firstOfMonth().plusMonths(-monthsBack)
                val daysInM = mStart.daysInMonth()
                val recs = (1..daysInM).mapNotNull { day ->
                    val d = mStart.copy(day = day)
                    if (d > today) null else historyByIso[d.toIso()]
                }.filter { !it.isVacation }
                val avgMins = if (recs.isEmpty()) 0 else recs.sumOf { it.screenTimeMinutes } / recs.size
                TrendChartPoint(
                    label = monthFmt.format(mStart.toCalendar().time).take(3),
                    detailLabel = mStart.formatMonthYear(locale),
                    minutes = avgMins,
                    hasData = recs.isNotEmpty(),
                    isVacation = false
                )
            }
        }
    }
}
