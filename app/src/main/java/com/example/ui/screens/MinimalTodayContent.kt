package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.BeachAccess
import androidx.compose.material.icons.outlined.EventNote
import androidx.compose.material.icons.outlined.Landscape
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BeachAccess
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.FilterCenterFocus
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.AppCategory
import com.example.data.local.AppLimitEntity
import com.example.data.local.AppUsageSlice
import com.example.data.local.DailyUsageEntity
import com.example.data.local.TopAppsCodec
import com.example.domain.IsleDate
import com.example.domain.StreakCalculator
import com.example.ui.IsleUiState
import com.example.ui.canvas.ScreenTimeTrendChart
import com.example.ui.canvas.TrendChartPoint
import com.example.ui.components.AppLimitTarget
import com.example.ui.components.CategoryChipsRow
import com.example.ui.components.ExpressDotProgressBar
import com.example.ui.components.ExpressSegmentedPill
import com.example.ui.components.PremiumMotion
import com.example.ui.components.categoryIcon
import com.example.ui.components.formatDuration
import com.example.ui.components.motionStaggeredEntrance
import com.example.ui.components.premiumClickable
import com.example.ui.components.premiumHorizontalSlideTransform
import com.example.ui.components.premiumSelectionScale
import com.example.ui.components.readableAppTint
import com.example.ui.components.rememberPremiumTick
import com.example.ui.components.warningAccentColor
import com.example.ui.theme.IsleCard
import com.example.ui.theme.LocalIsleDesign
import java.text.SimpleDateFormat
import java.util.Locale

private enum class MinimalViewMode {
    DETAILED,
    GRID,
    COMPACT
}

@Composable
internal fun MinimalTodayContent(
    state: IsleUiState,
    today: IsleDate,
    selectedDate: IsleDate,
    formattedSelectedDate: String,
    displayMinutes: Int,
    displayGoal: Int,
    displayEnergy: Int,
    displayVacation: Boolean,
    isOverGoal: Boolean,
    goalProgress: Float,
    historyByIso: Map<String, DailyUsageEntity>,
    appActivity7d: Map<String, List<Int>>,
    visibleCategories: List<AppCategory>,
    selectedCategory: AppCategory,
    onSelectCategory: (AppCategory) -> Unit,
    filteredApps: List<AppUsageSlice>,
    sortMode: AppSortMode,
    onSortModeChange: (AppSortMode) -> Unit,
    hideExcluded: Boolean,
    onToggleHideExcluded: () -> Unit,
    chartRange: TrendChartRange,
    onChartRangeChange: (TrendChartRange) -> Unit,
    chartPoints: List<TrendChartPoint>,
    locale: Locale,
    onOpenUsageSettings: () -> Unit,
    onToggleVacationMode: (Boolean) -> Unit,
    onSelectDate: (IsleDate) -> Unit,
    onOpenAddLimit: (AppLimitTarget?) -> Unit,
    onOpenBlockApp: () -> Unit = {},
    isFocusedContentActive: Boolean = false,
    onOpenFocusedContent: () -> Unit = {},
    onOpenPlan: () -> Unit,
    onOpenIsland: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    val warnColor = warningAccentColor()

    var viewMode by remember { mutableStateOf(MinimalViewMode.DETAILED) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showPlusMenu by remember { mutableStateOf(false) }
    var otherAppsExpanded by remember { mutableStateOf(false) }

    // 5-day window ending on selectedDate (matching Sun Mon Tue Wed Thu columns in the Minimal screenshot)
    val fiveDayDates = remember(selectedDate) { (4 downTo 0).map { selectedDate.minusDays(it) } }
    val fiveDayLabels = remember(fiveDayDates, locale) {
        val fmt = SimpleDateFormat("EEE", locale)
        fiveDayDates.map { d ->
            fmt.format(d.toCalendar().time)
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
                .take(3)
        }
    }
    val appActivity5d = remember(historyByIso, fiveDayDates, state.todayApps, today) {
        val map = mutableMapOf<String, MutableList<Int>>()
        fiveDayDates.forEachIndexed { idx, date ->
            if (date == today) {
                state.todayApps.forEach { slice ->
                    val arr = map.getOrPut(slice.appLabel.lowercase()) { MutableList(5) { 0 } }
                    arr[idx] = slice.minutes
                }
            } else {
                val rec = historyByIso[date.toIso()]
                if (rec != null) {
                    TopAppsCodec.decode(rec.topAppsSummary).forEach { (name, mins) ->
                        val arr = map.getOrPut(name.lowercase()) { MutableList(5) { 0 } }
                        arr[idx] = mins
                    }
                }
            }
        }
        map
    }

    // Split into primary cards + collapsible "Other apps (N)" matching Minimal's clean fold
    val primaryApps = remember(filteredApps, state.appLimits) {
        val withLimits = filteredApps.filter { it.packageName in state.appLimits }
        when {
            withLimits.isNotEmpty() -> withLimits
            filteredApps.size <= 4 -> filteredApps
            else -> filteredApps.take(4)
        }
    }
    val primaryPackages = remember(primaryApps) { primaryApps.map { it.packageName }.toSet() }
    val otherApps = remember(filteredApps, primaryPackages) {
        filteredApps.filter { it.packageName !in primaryPackages }
    }

    BackHandler(enabled = showOverflowMenu) {
        showOverflowMenu = false
    }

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
                .padding(horizontal = tokens.screenGutter, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Minimal Top Bar: [...] + [Gear] on left; [Light Filter] + [+] on right
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .motionStaggeredEntrance(index = 0, visible = entranceVisible)
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MinimalCircleIconButton(
                        icon = Icons.Rounded.MoreHoriz,
                        contentDescription = stringResource(R.string.minimal_menu_more),
                        onClick = { showOverflowMenu = !showOverflowMenu },
                        modifier = Modifier.testTag("minimal_more_button")
                    )
                    MinimalCircleIconButton(
                        icon = Icons.Outlined.Settings,
                        contentDescription = stringResource(R.string.nav_settings),
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("minimal_settings_button")
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        val filterBg = if (tokens.isDark) Color(0xFFE6E6E6) else cs.onBackground
                        val filterFg = if (tokens.isDark) Color(0xFF101111) else cs.background
                        Surface(
                            shape = CircleShape,
                            color = filterBg,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .premiumClickable(pressedScale = 0.88f) { showSortMenu = true }
                                .testTag("trend_filter_sort_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.FilterList,
                                    contentDescription = stringResource(R.string.trend_filter_sort_desc),
                                    tint = filterFg,
                                    modifier = Modifier.size(21.dp)
                                )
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
                                    onSortModeChange(AppSortMode.MOST_USED)
                                    showSortMenu = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.trend_sort_name)) },
                                trailingIcon = if (sortMode == AppSortMode.ALPHABETICAL) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null) }
                                } else null,
                                onClick = {
                                    onSortModeChange(AppSortMode.ALPHABETICAL)
                                    showSortMenu = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.trend_sort_limits)) },
                                trailingIcon = if (sortMode == AppSortMode.LIMITS_FIRST) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null) }
                                } else null,
                                onClick = {
                                    onSortModeChange(AppSortMode.LIMITS_FIRST)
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
                                    onToggleHideExcluded()
                                    showSortMenu = false
                                }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.pref_pause_tracking)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (state.prefs.vacationMode) Icons.Rounded.BeachAccess else Icons.Outlined.BeachAccess,
                                        contentDescription = null,
                                        tint = if (state.prefs.vacationMode) cs.primary else cs.onSurfaceVariant
                                    )
                                },
                                trailingIcon = if (state.prefs.vacationMode) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null, tint = cs.primary) }
                                } else null,
                                onClick = {
                                    onToggleVacationMode(!state.prefs.vacationMode)
                                    showSortMenu = false
                                }
                            )
                        }
                    }

                    Box {
                        MinimalCircleIconButton(
                            icon = Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.trend_add_limit_fab),
                            onClick = { showPlusMenu = true },
                            modifier = Modifier.testTag("trend_add_limit_fab")
                        )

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
                                    onOpenAddLimit(null)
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
                                    onOpenBlockApp()
                                },
                                modifier = Modifier.testTag("trend_fab_block_app")
                            )
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(stringResource(R.string.focused_content_title))
                                        Text(
                                            text = stringResource(
                                                if (isFocusedContentActive) {
                                                    R.string.focused_content_minimal_menu_active_subtitle
                                                } else {
                                                    R.string.focused_content_minimal_menu_subtitle
                                                }
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (isFocusedContentActive) cs.primary else cs.onSurfaceVariant
                                        )
                                    }
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.FilterCenterFocus,
                                        contentDescription = null,
                                        tint = if (isFocusedContentActive) cs.primary else cs.onSurfaceVariant
                                    )
                                },
                                onClick = {
                                    showPlusMenu = false
                                    onOpenFocusedContent()
                                },
                                modifier = Modifier.testTag("trend_fab_focused_content")
                            )
                        }
                    }
                }
            }

            // 2. Minimal 7-day Week Strip
            if (state.prefs.showWeekStrip) {
                MinimalWeekStripRow(
                    today = today,
                    selectedDate = selectedDate,
                    weekStartsMonday = state.prefs.weekStartsMonday,
                    historyByIso = historyByIso,
                    onSelectDate = onSelectDate
                )
            }

            // 3. Iconless Rounded-Rect Category Chips (omitted on the first Detailed view; kept on Grid & Compact)
            if (viewMode != MinimalViewMode.DETAILED) {
                CategoryChipsRow(
                    categories = visibleCategories,
                    selectedCategory = selectedCategory,
                    onSelectCategory = onSelectCategory
                )
            }

            // 4. Usage Access gentle CTA when permission not yet granted
            if (!state.hasUsagePermission) {
                IsleCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(tokens.cardPadding),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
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
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.today_grant_access_cta),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }

            // 5. Active Minimal View Mode Content with smooth horizontal directional slide + fade
            AnimatedContent(
                targetState = viewMode,
                transitionSpec = {
                    premiumHorizontalSlideTransform(
                        forward = targetState.ordinal >= initialState.ordinal,
                        reduceMotion = tokens.reduceMotion
                    )
                },
                label = "minimal_view_mode_transition"
            ) { activeViewMode ->
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            when (activeViewMode) {
                MinimalViewMode.COMPACT -> {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (filteredApps.isEmpty()) {
                                MinimalEmptyCard(hasAnyApps = state.selectedDateApps.isNotEmpty())
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    primaryApps.forEach { slice ->
                                        MinimalCompactAppCard(
                                            slice = slice,
                                            appLimit = state.appLimits[slice.packageName],
                                            dailyGoalMinutes = displayGoal,
                                            fiveDayLabels = fiveDayLabels,
                                            fiveDayMinutes = appActivity5d[slice.appLabel.lowercase()] ?: List(5) { 0 },
                                            swipeEnabled = state.prefs.swipeAppCards,
                                            onClick = {
                                                onOpenAddLimit(
                                                    AppLimitTarget(
                                                        packageName = slice.packageName,
                                                        appLabel = slice.appLabel,
                                                        category = slice.category,
                                                        dominantColorArgb = slice.dominantColorArgb
                                                    )
                                                )
                                            }
                                        )
                                    }
                                }

                                if (otherApps.isNotEmpty()) {
                                    val chevronRotation by animateFloatAsState(
                                        targetValue = if (otherAppsExpanded) 90f else 0f,
                                        animationSpec = if (tokens.reduceMotion) snap() else PremiumMotion.FluidSpring,
                                        label = "minimal_other_apps_chevron"
                                    )
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .premiumClickable(pressedScale = 0.97f) { otherAppsExpanded = !otherAppsExpanded }
                                                .heightIn(min = 44.dp)
                                                .padding(horizontal = 4.dp, vertical = 6.dp)
                                                .testTag("minimal_other_apps_toggle"),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                                contentDescription = null,
                                                tint = cs.onSurfaceVariant,
                                                modifier = Modifier
                                                    .size(18.dp)
                                                    .graphicsLayer { rotationZ = chevronRotation }
                                            )
                                            Text(
                                                text = stringResource(R.string.minimal_other_apps_count, otherApps.size),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = cs.onSurfaceVariant
                                            )
                                        }

                                        AnimatedVisibility(
                                            visible = otherAppsExpanded,
                                            enter = expandVertically(animationSpec = if (tokens.reduceMotion) snap() else PremiumMotion.FluidSizeSpring) + fadeIn(),
                                            exit = shrinkVertically(animationSpec = if (tokens.reduceMotion) snap() else PremiumMotion.FluidSizeSpring) + fadeOut()
                                        ) {
                                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                                otherApps.forEach { slice ->
                                                    MinimalCompactAppCard(
                                                        slice = slice,
                                                        appLimit = state.appLimits[slice.packageName],
                                                        dailyGoalMinutes = displayGoal,
                                                        fiveDayLabels = fiveDayLabels,
                                                        fiveDayMinutes = appActivity5d[slice.appLabel.lowercase()] ?: List(5) { 0 },
                                                        swipeEnabled = state.prefs.swipeAppCards,
                                                        onClick = {
                                                            onOpenAddLimit(
                                                                AppLimitTarget(
                                                                    packageName = slice.packageName,
                                                                    appLabel = slice.appLabel,
                                                                    category = slice.category,
                                                                    dominantColorArgb = slice.dominantColorArgb
                                                                )
                                                            )
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                        }
                    }
                }

                MinimalViewMode.GRID -> {
                    if (filteredApps.isEmpty()) {
                        MinimalEmptyCard(hasAnyApps = state.selectedDateApps.isNotEmpty())
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            filteredApps.chunked(2).forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    rowItems.forEach { slice ->
                                        MinimalGridAppCard(
                                            slice = slice,
                                            appLimit = state.appLimits[slice.packageName],
                                            dailyGoalMinutes = displayGoal,
                                            fiveDayMinutes = appActivity5d[slice.appLabel.lowercase()] ?: List(5) { 0 },
                                            onClick = {
                                                onOpenAddLimit(
                                                    AppLimitTarget(
                                                        packageName = slice.packageName,
                                                        appLabel = slice.appLabel,
                                                        category = slice.category,
                                                        dominantColorArgb = slice.dominantColorArgb
                                                    )
                                                )
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (rowItems.size == 1) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }

                MinimalViewMode.DETAILED -> {
                    // Compact summary card + trend chart + full app cards
                    if (state.prefs.showProgressOnToday) {
                        val statusColor = when {
                            displayVacation -> cs.tertiary
                            isOverGoal -> warnColor
                            else -> cs.primary
                        }
                        IsleCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Bottom
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = formattedSelectedDate,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = cs.onSurfaceVariant
                                        )
                                        Text(
                                            text = stringResource(
                                                R.string.today_classic_of_goal,
                                                formatCompactHours(displayMinutes),
                                                formatGoalShort(displayGoal)
                                            ),
                                            style = MaterialTheme.typography.headlineMedium,
                                            color = cs.onSurface,
                                            modifier = Modifier.testTag("trend_hero_hours")
                                        )
                                    }
                                    Text(
                                        text = when {
                                            displayVacation -> stringResource(R.string.trend_status_vacation)
                                            isOverGoal -> stringResource(R.string.trend_status_over)
                                            else -> stringResource(R.string.trend_status_under, displayEnergy)
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = statusColor
                                    )
                                }
                                ExpressDotProgressBar(
                                    progress = goalProgress,
                                    fillColor = statusColor,
                                    height = tokens.progressBarHeight
                                )
                            }
                        }
                    }

                    if (state.prefs.showViewSwitcher) {
                        ExpressSegmentedPill(
                            options = listOf(
                                TrendChartRange.WEEK to stringResource(R.string.stats_range_week),
                                TrendChartRange.MONTH to stringResource(R.string.stats_range_month),
                                TrendChartRange.YEAR to stringResource(R.string.stats_range_year)
                            ),
                            selected = chartRange,
                            onSelect = onChartRangeChange,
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
                }
            }
            }
            }

            // Scroll clearance for centered floating 3-icon view switcher pill
            Spacer(modifier = Modifier.height(104.dp))
        }

        // 6. Centered Floating 3-Icon View-Switcher Pill (matching the Minimal bottom bar)
        MinimalFloatingViewPill(
            activeMode = viewMode,
            onSelectMode = { viewMode = it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 14.dp)
        )

        // 7. Top-Left Floating Overflow Menu ("..." menu matching Image 3)
        AnimatedVisibility(
            visible = showOverflowMenu,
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
                    ) { showOverflowMenu = false }
            )
        }

        AnimatedVisibility(
            visible = showOverflowMenu,
            enter = fadeIn(tween(160)) + scaleIn(
                initialScale = 0.92f,
                transformOrigin = TransformOrigin(0f, 0f),
                animationSpec = tween(160)
            ),
            exit = fadeOut(tween(110)) + scaleOut(
                targetScale = 0.94f,
                transformOrigin = TransformOrigin(0f, 0f),
                animationSpec = tween(110)
            ),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = tokens.screenGutter, top = 8.dp)
        ) {
            MinimalOverflowMenuCard(
                onPlan = {
                    showOverflowMenu = false
                    onOpenPlan()
                },
                onIsland = {
                    showOverflowMenu = false
                    onOpenIsland()
                },
                onStats = {
                    showOverflowMenu = false
                    onOpenStats()
                },
                onSettings = {
                    showOverflowMenu = false
                    onOpenSettings()
                }
            )
        }
    }
}

@Composable
private fun MinimalCircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.85f)),
        modifier = modifier
            .size(44.dp)
            .clip(CircleShape)
            .premiumClickable(pressedScale = 0.88f, onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = cs.onSurface,
                modifier = Modifier.size(21.dp)
            )
        }
    }
}

@Composable
private fun MinimalWeekStripRow(
    today: IsleDate,
    selectedDate: IsleDate,
    weekStartsMonday: Boolean,
    historyByIso: Map<String, DailyUsageEntity>,
    onSelectDate: (IsleDate) -> Unit
) {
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

            val ringBorder = when {
                isSelected -> BorderStroke(1.6.dp, cs.onSurface.copy(alpha = 0.72f))
                isToday -> BorderStroke(1.4.dp, cs.primary.copy(alpha = 0.75f))
                rec?.isVacation == true -> BorderStroke(1.2.dp, cs.tertiary.copy(alpha = 0.75f))
                underGoal -> BorderStroke(1.2.dp, cs.primary.copy(alpha = 0.48f))
                isFuture -> BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.35f))
                else -> BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.85f))
            }
            val circleBg by animateColorAsState(
                targetValue = if (isSelected) cs.surfaceContainer else Color.Transparent,
                label = "minimal_week_bg_$idx"
            )
            val labelColor = when {
                isFuture -> cs.onSurfaceVariant.copy(alpha = 0.35f)
                isSelected || isToday -> cs.onBackground
                else -> cs.onSurfaceVariant
            }
            val numColor = when {
                isFuture -> cs.onSurfaceVariant.copy(alpha = 0.32f)
                isSelected || isToday -> cs.onBackground
                else -> cs.onSurface.copy(alpha = 0.88f)
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .premiumClickable(enabled = !isFuture, pressedScale = 0.90f) { onSelectDate(date) }
                    .padding(vertical = 2.dp)
                    .testTag("week_strip_day_${date.toIso()}"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Text(
                    text = stringResource(weekdayLabels[idx]),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (isSelected || isToday) FontWeight.SemiBold else FontWeight.Medium
                    ),
                    color = labelColor
                )

                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .premiumSelectionScale(isSelected, selectedScale = 1.07f)
                        .clip(CircleShape)
                        .background(circleBg)
                        .border(ringBorder, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = date.day.toString(),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.SemiBold
                        ),
                        color = numColor
                    )
                }
            }
        }
    }
}

/**
 * Minimal compact app card matching the Study / Running cards in the Minimal Today screenshot:
 * left tinted rounded-square icon tile + app title (with subtle usage caption),
 * right 5-day mini weekday headers above 5 rounded tinted activity squares.
 */
@Composable
private fun MinimalCompactAppCard(
    slice: AppUsageSlice,
    appLimit: AppLimitEntity?,
    dailyGoalMinutes: Int,
    fiveDayLabels: List<String>,
    fiveDayMinutes: List<Int>,
    swipeEnabled: Boolean,
    onClick: () -> Unit
) {
    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    val warnColor = warningAccentColor()
    val appColor = readableAppTint(slice.dominantColorArgb, tokens.isDark)
    val targetMinutes = appLimit?.limitMinutes ?: (dailyGoalMinutes / 3).coerceAtLeast(15)
    val overLimit = !slice.isExcluded && appLimit != null && slice.minutes > appLimit.limitMinutes

    val swipeModifier = if (swipeEnabled) {
        Modifier.pointerInput(slice.packageName) {
            var dragged = 0f
            detectHorizontalDragGestures(
                onDragStart = { dragged = 0f },
                onHorizontalDrag = { _, dragAmount -> dragged += dragAmount },
                onDragEnd = {
                    if (kotlin.math.abs(dragged) > 96f) onClick()
                }
            )
        }
    } else Modifier

    val cardShape = RoundedCornerShape(22.dp)
    IsleCard(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .premiumClickable(pressedScale = 0.975f, onClick = onClick)
            .then(swipeModifier)
            .testTag("minimal_app_card_${slice.packageName}"),
        shape = cardShape
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(appColor.copy(alpha = if (tokens.isDark) 0.20f else 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = categoryIcon(slice.category),
                    contentDescription = null,
                    tint = appColor,
                    modifier = Modifier.size(21.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = slice.appLabel,
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 17.sp),
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (appLimit != null) {
                        "${formatDuration(slice.minutes)} / ${formatDuration(appLimit.limitMinutes)}"
                    } else {
                        formatDuration(slice.minutes)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (overLimit) warnColor else cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (i in 0 until 5) {
                    val label = fiveDayLabels.getOrElse(i) { "" }
                    val mins = fiveDayMinutes.getOrElse(i) { 0 }
                    val isOver = appLimit != null && mins > appLimit.limitMinutes
                    val intensity = (mins.toFloat() / targetMinutes.toFloat()).coerceIn(0f, 1f)
                    val cellColor = when {
                        isOver -> warnColor.copy(alpha = if (tokens.isDark) 0.72f else 0.65f)
                        mins > 0 -> appColor.copy(alpha = (0.28f + intensity * 0.52f).coerceIn(0.28f, 0.82f))
                        else -> appColor.copy(alpha = if (tokens.isDark) 0.16f else 0.10f)
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = cs.onSurfaceVariant.copy(alpha = 0.85f),
                            maxLines = 1
                        )
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(cellColor)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MinimalGridAppCard(
    slice: AppUsageSlice,
    appLimit: AppLimitEntity?,
    dailyGoalMinutes: Int,
    fiveDayMinutes: List<Int>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    val warnColor = warningAccentColor()
    val appColor = readableAppTint(slice.dominantColorArgb, tokens.isDark)
    val targetMinutes = appLimit?.limitMinutes ?: (dailyGoalMinutes / 3).coerceAtLeast(15)
    val overLimit = !slice.isExcluded && appLimit != null && slice.minutes > appLimit.limitMinutes
    val shape = RoundedCornerShape(22.dp)

    IsleCard(
        modifier = modifier
            .clip(shape)
            .premiumClickable(pressedScale = 0.96f, onClick = onClick)
            .testTag("minimal_grid_card_${slice.packageName}"),
        shape = shape
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(appColor.copy(alpha = if (tokens.isDark) 0.20f else 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = categoryIcon(slice.category),
                        contentDescription = null,
                        tint = appColor,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Text(
                    text = formatDuration(slice.minutes),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = if (overLimit) warnColor else cs.onSurface
                )
            }

            Text(
                text = slice.appLabel,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = cs.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (i in 0 until 5) {
                    val mins = fiveDayMinutes.getOrElse(i) { 0 }
                    val isOver = appLimit != null && mins > appLimit.limitMinutes
                    val intensity = (mins.toFloat() / targetMinutes.toFloat()).coerceIn(0f, 1f)
                    val cellColor = when {
                        isOver -> warnColor.copy(alpha = 0.72f)
                        mins > 0 -> appColor.copy(alpha = (0.30f + intensity * 0.55f).coerceIn(0.30f, 0.85f))
                        else -> appColor.copy(alpha = if (tokens.isDark) 0.15f else 0.10f)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(cellColor)
                    )
                }
            }
        }
    }
}

@Composable
private fun MinimalEmptyCard(hasAnyApps: Boolean) {
    val cs = MaterialTheme.colorScheme
    IsleCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = if (hasAnyApps) {
                stringResource(R.string.trend_empty_category)
            } else {
                stringResource(R.string.today_no_usage_title)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = cs.onSurfaceVariant,
            modifier = Modifier.padding(16.dp)
        )
    }
}

@Composable
private fun MinimalFloatingViewPill(
    activeMode: MinimalViewMode,
    onSelectMode: (MinimalViewMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val items = listOf(
        Triple(MinimalViewMode.DETAILED, Icons.Rounded.ViewAgenda, R.string.minimal_view_detailed),
        Triple(MinimalViewMode.GRID, Icons.Rounded.GridView, R.string.minimal_view_grid),
        Triple(MinimalViewMode.COMPACT, Icons.Rounded.Checklist, R.string.minimal_view_compact)
    )

    val selectedIndex = items.indexOfFirst { it.first == activeMode }.coerceAtLeast(0)
    val pillOffset by animateDpAsState(
        targetValue = (56.dp + 4.dp) * selectedIndex,
        animationSpec = if (tokens.reduceMotion) snap() else PremiumMotion.FluidDpSpring,
        label = "minimal_floating_pill_offset"
    )

    Surface(
        modifier = modifier
            .height(tokens.floatingNavBarHeight)
            .testTag("minimal_floating_view_bar"),
        shape = CircleShape,
        color = if (tokens.isDark) Color(0xFF141616) else cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.85f)),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            // Sliding active background capsule
            Box(
                modifier = Modifier
                    .offset(x = pillOffset)
                    .width(56.dp)
                    .height(44.dp)
                    .clip(CircleShape)
                    .background(cs.primaryContainer)
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEach { (mode, icon, labelRes) ->
                    val selected = activeMode == mode
                    val fg by animateColorAsState(
                        targetValue = if (selected) cs.primary else cs.onSurfaceVariant,
                        label = "minimal_pill_fg_${mode.name}"
                    )
                    Box(
                        modifier = Modifier
                            .width(56.dp)
                            .height(44.dp)
                            .clip(CircleShape)
                            .premiumClickable(pressedScale = 0.90f) { onSelectMode(mode) }
                            .testTag("minimal_view_${mode.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = stringResource(labelRes),
                            tint = fg,
                            modifier = Modifier
                                .size(22.dp)
                                .premiumSelectionScale(selected, selectedScale = 1.10f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MinimalOverflowMenuCard(
    onPlan: () -> Unit,
    onIsland: () -> Unit,
    onStats: () -> Unit,
    onSettings: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val shape = RoundedCornerShape(26.dp)
    Surface(
        modifier = Modifier
            .width(228.dp)
            .testTag("minimal_overflow_menu"),
        shape = shape,
        color = if (tokens.isDark) Color(0xFF0E0F0F) else cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.9f)),
        tonalElevation = 0.dp,
        shadowElevation = 8.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            MinimalOverflowMenuItem(
                icon = Icons.Outlined.EventNote,
                label = stringResource(R.string.nav_plan),
                onClick = onPlan,
                modifier = Modifier.testTag("minimal_menu_plan")
            )
            MinimalOverflowMenuItem(
                icon = Icons.Outlined.Landscape,
                label = stringResource(R.string.nav_island),
                onClick = onIsland,
                modifier = Modifier.testTag("minimal_menu_island")
            )
            MinimalOverflowMenuItem(
                icon = Icons.Outlined.BarChart,
                label = stringResource(R.string.nav_stats),
                onClick = onStats,
                modifier = Modifier.testTag("minimal_menu_stats")
            )
            MinimalOverflowMenuItem(
                icon = Icons.Outlined.Settings,
                label = stringResource(R.string.nav_settings),
                onClick = onSettings,
                modifier = Modifier.testTag("minimal_menu_settings")
            )
        }
    }
}

@Composable
private fun MinimalOverflowMenuItem(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .clip(RoundedCornerShape(16.dp))
            .premiumClickable(pressedScale = 0.96f, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(cs.surfaceContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = cs.onSurface,
                modifier = Modifier.size(18.dp)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Medium,
                fontSize = 16.sp
            ),
            color = cs.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
