package com.example.ui

import android.content.res.Configuration
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.EventNote
import androidx.compose.material.icons.outlined.Landscape
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.EventNote
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.security.AppLockUiState
import com.example.ui.canvas.ConfettiOverlay
import com.example.ui.components.AppLockGateScreen
import com.example.ui.components.CelebrationDialog
import com.example.ui.components.FocusTimerSheet
import com.example.ui.components.MotionDialogSurface
import com.example.ui.components.motionButtonPress
import com.example.ui.components.premiumPressScale
import com.example.ui.components.premiumSelectionScale
import com.example.ui.components.rememberPremiumTick
import com.example.ui.island.KoolPersistentSurfaceHost
import com.example.ui.screens.IslandScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.PlanScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StatsScreen
import com.example.ui.screens.TodayScreen
import com.example.ui.theme.DesignStyle
import com.example.ui.theme.IsleCard
import com.example.ui.theme.IsleSurfaceBackdrop
import com.example.ui.theme.IsleTheme
import com.example.ui.theme.LocalIsleDesign
import com.example.ui.theme.MotionPolicy
import java.util.Locale

import com.example.domain.focused.FocusedContentStatus
import com.example.ui.screens.focused.FocusedContentScreen

const val ROUTE_FOCUSED_CONTENT = "focused_content"

private enum class IsleTab(
    val route: String,
    @StringRes val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    TREND("trend", R.string.nav_trend, Icons.AutoMirrored.Rounded.TrendingUp, Icons.AutoMirrored.Outlined.TrendingUp),
    PLAN("plan", R.string.nav_plan, Icons.Rounded.EventNote, Icons.Outlined.EventNote),
    ISLAND("island", R.string.nav_island, Icons.Rounded.Landscape, Icons.Outlined.Landscape),
    STATS("stats", R.string.nav_stats, Icons.Rounded.BarChart, Icons.Outlined.BarChart),
    SETTINGS("settings", R.string.nav_settings, Icons.Rounded.Settings, Icons.Outlined.Settings)
}

@Composable
fun IsleApp(
    viewModel: IsleViewModel,
    onOpenUsageSettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit = {},
    onOpenColorCorrectionSettings: () -> Unit = {},
    onRequestUnlock: () -> Unit = {},
    onRequestToggleAppLock: (Boolean) -> Unit = {},
    onRequestStopFocusSession: () -> Unit = {},
    onLockedBack: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val appLockState by viewModel.appLockState.collectAsStateWithLifecycle()
    val showFocusStopNoLockDialog by viewModel.showFocusStopNoLockDialog.collectAsStateWithLifecycle()

    // Instant in-app locale switching between System, English, and Español via Android string resources
    val baseContext = LocalContext.current
    val baseConfig = LocalConfiguration.current
    val localizedPair = remember(state.prefs.languageMode, baseConfig) {
        val tag = state.prefs.languageMode.localeTag
        if (tag == null) {
            baseContext to baseConfig
        } else {
            val locale = Locale.forLanguageTag(tag)
            val newConfig = Configuration(baseConfig).apply { setLocale(locale) }
            val newContext = baseContext.createConfigurationContext(newConfig)
            newContext to newConfig
        }
    }

    CompositionLocalProvider(
        LocalContext provides localizedPair.first,
        LocalConfiguration provides localizedPair.second
    ) {
        IsleTheme(
            designStyle = state.prefs.designStyle,
            themeMode = state.prefs.themeMode,
            colorThemePreset = state.prefs.colorThemePreset,
            accentOption = state.prefs.accentOption,
            customAccentColorArgb = state.prefs.customAccentColorArgb,
            backgroundStyle = state.prefs.backgroundStyle,
            checkStyle = state.prefs.checkStyle,
            reduceMotion = state.prefs.reduceMotion,
            ambientParticlesEnabled = state.prefs.ambientParticlesEnabled,
            appIconColorMode = state.prefs.appIconColorMode
        ) {
            IsleSurfaceBackdrop {
                // Hard authentication gate: protected UI and NavHost are never composed while locked.
                val rootStage = when {
                    appLockState.isLocked -> 0
                    !state.isReady -> 1
                    !state.prefs.onboardingCompleted -> 2
                    else -> 3
                }
                val motion = LocalIsleDesign.current.motion
                AnimatedContent(
                    targetState = rootStage,
                    transitionSpec = {
                        when {
                            // Locking MUST hide protected UI immediately with zero lingering frame.
                            MotionPolicy.shouldExitImmediatelyForLock(targetState) -> {
                                (fadeIn(tween(durationMillis = motion.instantMs)) togetherWith
                                    ExitTransition.None)
                                    .using(SizeTransform(clip = false))
                            }
                            // Initial hydration -> first screen: avoid loading flash; let first screen's own
                            // staggered entrance play cleanly over the already-drawn surface backdrop.
                            initialState == 1 -> {
                                (fadeIn(tween(durationMillis = motion.fastMs, easing = motion.emphasizedDecel)) togetherWith
                                    ExitTransition.None)
                                    .using(SizeTransform(clip = false))
                            }
                            else -> motion.fadeScaleTransform()
                        }
                    },
                    label = "isle_root_stage"
                ) { stage ->
                    when (stage) {
                        0 -> AppLockGateScreen(
                            state = appLockState,
                            onUnlockClick = onRequestUnlock,
                            onBackWhenLocked = onLockedBack
                        )
                        1 -> Box(modifier = Modifier.fillMaxSize())
                        2 -> OnboardingScreen(
                            state = state,
                            hasUsagePermission = state.hasUsagePermission,
                            hasAccessibilityPermission = state.hasAccessibilityPermission,
                            onOpenUsageSettings = onOpenUsageSettings,
                            onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                            onContinue = { viewModel.completeOnboarding() }
                        )
                        else -> MainIsleShell(
                            state = state,
                            appLockState = appLockState,
                            viewModel = viewModel,
                            onOpenUsageSettings = onOpenUsageSettings,
                            onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                            onOpenColorCorrectionSettings = onOpenColorCorrectionSettings,
                            onRequestToggleAppLock = onRequestToggleAppLock
                        )
                    }
                }

                if (!appLockState.isLocked) {

                    LaunchedEffect(viewModel, localizedPair.first) {
                        viewModel.vacationToastEvents.collect { event ->
                            val message = when (event) {
                                is VacationToastEvent.OverThreshold -> localizedPair.first.getString(
                                    R.string.vacation_over_limit_toast,
                                    event.usedPercent
                                )
                                is VacationToastEvent.Locked -> localizedPair.first.getString(
                                    R.string.vacation_locked_toast,
                                    event.unlockTimeFormatted
                                )
                            }
                            Toast.makeText(localizedPair.first, message, Toast.LENGTH_SHORT).show()
                        }
                    }

                    LaunchedEffect(viewModel, localizedPair.first) {
                        viewModel.profilePhotoErrorEvents.collect { msgRes ->
                            Toast.makeText(
                                localizedPair.first,
                                localizedPair.first.getString(msgRes),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }

                    // Celebration effect overlay (Confetti / Sparkles / None)
                    ConfettiOverlay(
                        triggerKey = state.confettiBurstCounter,
                        effect = state.prefs.completionEffect,
                        reduceMotion = state.prefs.reduceMotion
                    )

                    // Calm celebration dialog when a day finishes under goal
                    val celebration = state.celebration
                    if (celebration != null) {
                        CelebrationDialog(
                            event = celebration,
                            onDismiss = { viewModel.dismissCelebration() }
                        )
                    }

                    // Standard Material 3 confirmation dialog before locking Vacation Mode on
                    val confirmUnlockTime = state.pendingVacationConfirmTime
                    if (confirmUnlockTime != null) {
                        AlertDialog(
                            onDismissRequest = { viewModel.dismissVacationConfirmation() },
                            text = {
                                Text(
                                    text = stringResource(
                                        R.string.vacation_confirm_message,
                                        confirmUnlockTime
                                    )
                                )
                            },
                            confirmButton = {
                                TextButton(
                                    onClick = { viewModel.confirmStartVacation() },
                                    modifier = Modifier.testTag("vacation_confirm_start_button")
                                ) {
                                    Text(text = stringResource(R.string.vacation_confirm_start))
                                }
                            },
                            dismissButton = {
                                TextButton(
                                    onClick = { viewModel.dismissVacationConfirmation() },
                                    modifier = Modifier.testTag("vacation_confirm_cancel_button")
                                ) {
                                    Text(text = stringResource(R.string.vacation_confirm_cancel))
                                }
                            }
                        )
                    }

                    // Full-screen persisted Focus Timer (auto-reopens on launch while active/paused)
                    if (state.isReady && state.prefs.onboardingCompleted && state.isFocusSheetOpen) {
                        FocusTimerSheet(
                            defaultMinutes = state.prefs.focusGoalMinutes,
                            sessionState = state.prefs.focusSessionState,
                            focusMode = state.prefs.focusDefaultMode,
                            focusQuote = state.prefs.resolvedFocusQuote,
                            timerStyle = state.prefs.focusTimerStyle,
                            backgroundPreset = state.prefs.focusBackgroundPreset,
                            customBackgroundPath = state.prefs.focusCustomBackgroundPath,
                            focusSessions = state.focusSessions,
                            todayDate = state.todayDate,
                            weekStartsMonday = state.prefs.weekStartsMonday,
                            onStartSession = { mins, name -> viewModel.startFocusSession(mins, name) },
                            onStartFlowtime = { name -> viewModel.startFlowtimeSession(name) },
                            onSelectFocusMode = { mode -> viewModel.setFocusDefaultMode(mode) },
                            onSaveFocusQuote = { quote -> viewModel.setFocusQuote(quote) },
                            onSelectTimerStyle = { style -> viewModel.setFocusTimerStyle(style) },
                            onSelectBackgroundPreset = { preset -> viewModel.setFocusBackgroundPreset(preset) },
                            onPickCustomBackground = { viewModel.requestPickFocusBackground() },
                            onRequestRiskStop = onRequestStopFocusSession,
                            disciplineModeEnabled = state.prefs.disciplineModeEnabled,
                            onEmergencyStopFocus = { viewModel.emergencyStopFocusSession() },
                            onDeleteFocusSession = { id -> viewModel.deleteFocusSession(id) },
                            confettiBurstCounter = state.confettiBurstCounter,
                            completionEffect = state.prefs.completionEffect,
                            onCheckFocusCompletion = { viewModel.checkFocusCompletionIfDue() },
                            onDismiss = { viewModel.closeFocusSheet() }
                        )
                    }

                    // Fallback dialog only when no biometric or screen lock is enrolled on the device
                    if (showFocusStopNoLockDialog) {
                        AlertDialog(
                            onDismissRequest = { viewModel.dismissFocusStopNoLockDialog() },
                            title = {
                                Text(text = stringResource(R.string.focus_stop_no_lock_title))
                            },
                            text = {
                                Text(text = stringResource(R.string.focus_stop_no_lock_message))
                            },
                            confirmButton = {
                                TextButton(
                                    onClick = { viewModel.stopFocusSessionAfterAuth() },
                                    modifier = Modifier.testTag("focus_stop_no_lock_confirm")
                                ) {
                                    Text(text = stringResource(R.string.focus_stop_anyway))
                                }
                            },
                            dismissButton = {
                                TextButton(
                                    onClick = { viewModel.dismissFocusStopNoLockDialog() },
                                    modifier = Modifier.testTag("focus_stop_no_lock_cancel")
                                ) {
                                    Text(text = stringResource(R.string.action_cancel))
                                }
                            }
                        )
                    }

                    // One-time Accessibility permission card (exact same IsleCard style as Usage Access card)
                    if (state.showGuardPermissionCard && !state.hasAccessibilityPermission) {
                        val cs = MaterialTheme.colorScheme
                        val tokens = LocalIsleDesign.current
                        val ctaInteraction = remember { MutableInteractionSource() }
                        val tick = rememberPremiumTick()
                        Dialog(onDismissRequest = { viewModel.dismissGuardPermissionCard() }) {
                            MotionDialogSurface {
                                IsleCard(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("guard_permission_card")
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(tokens.cardPadding),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.guard_permission_card_title),
                                            style = MaterialTheme.typography.titleLarge,
                                            color = cs.onSurface
                                        )
                                        Text(
                                            text = stringResource(R.string.guard_accessibility_description),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = cs.onSurfaceVariant
                                        )
                                        Button(
                                            onClick = {
                                                tick()
                                                viewModel.dismissGuardPermissionCard()
                                                onOpenAccessibilitySettings()
                                            },
                                            interactionSource = ctaInteraction,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(tokens.primaryButtonHeight)
                                                .motionButtonPress(ctaInteraction)
                                                .testTag("guard_open_accessibility_button"),
                                            shape = RoundedCornerShape(tokens.pillCornerRadius)
                                        ) {
                                            Text(
                                                text = stringResource(R.string.guard_permission_card_cta),
                                                style = MaterialTheme.typography.labelLarge
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MainIsleShell(
    state: IsleUiState,
    appLockState: AppLockUiState,
    viewModel: IsleViewModel,
    onOpenUsageSettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenColorCorrectionSettings: () -> Unit,
    onRequestToggleAppLock: (Boolean) -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: IsleTab.TREND.route
    val tokens = LocalIsleDesign.current
    var settingsSubpageActive by remember { mutableStateOf(false) }
    var statsSubpageActive by remember { mutableStateOf(false) }
    var planSubpageActive by remember { mutableStateOf(false) }
    val isNotesOpen by viewModel.isNotesOpen.collectAsStateWithLifecycle()
    val pendingWidgetTabRoute by viewModel.pendingWidgetTabRoute.collectAsStateWithLifecycle()
    val showBottomChrome = currentRoute != ROUTE_FOCUSED_CONTENT &&
        !(currentRoute == IsleTab.SETTINGS.route && settingsSubpageActive) &&
        !(currentRoute == IsleTab.STATS.route && statsSubpageActive) &&
        !(currentRoute == IsleTab.PLAN.route && (planSubpageActive || isNotesOpen))

    fun navigateToTab(tab: IsleTab) {
        if (tab != IsleTab.SETTINGS) {
            settingsSubpageActive = false
        }
        if (tab != IsleTab.STATS) {
            statsSubpageActive = false
        }
        if (tab != IsleTab.PLAN) {
            planSubpageActive = false
            if (isNotesOpen) viewModel.closeNotes()
        }
        navController.navigate(tab.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    LaunchedEffect(pendingWidgetTabRoute) {
        val route = pendingWidgetTabRoute ?: return@LaunchedEffect
        val target = IsleTab.entries.firstOrNull { it.route == route }
        if (target != null) {
            navigateToTab(target)
        }
        viewModel.consumePendingWidgetTabRoute()
    }

    // If App Lock re-locked while the user was picking/capturing a photo in Notes/AddNote,
    // restore the Plan tab automatically upon unlock so their draft and new photo are right there.
    LaunchedEffect(isNotesOpen) {
        if (isNotesOpen && currentRoute != IsleTab.PLAN.route) {
            navController.navigate(IsleTab.PLAN.route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val containerMaxWidth = maxWidth
        val useRail = containerMaxWidth >= 600.dp

        if (useRail) {
            Scaffold(
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets.safeDrawing
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.94f),
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(modifier = Modifier.weight(1f))
                        IsleTab.entries.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(tab) },
                                modifier = Modifier.testTag("nav_${tab.route}"),
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) }
                            )
                        }
                        Spacer(modifier = Modifier.weight(1f))
                    }

                    IsleNavHost(
                        navController = navController,
                        state = state,
                        appLockState = appLockState,
                        viewModel = viewModel,
                        onOpenUsageSettings = onOpenUsageSettings,
                        onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                        onOpenColorCorrectionSettings = onOpenColorCorrectionSettings,
                        onRequestToggleAppLock = onRequestToggleAppLock,
                        onNavigateToTab = ::navigateToTab,
                        minimalBackToToday = null,
                        onSettingsSubpageActiveChange = { settingsSubpageActive = it },
                        onStatsSubpageActiveChange = { statsSubpageActive = it },
                        onPlanSubpageActiveChange = { planSubpageActive = it },
                        transitionMs = tokens.transitionDurationMs,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        } else if (tokens.useFloatingNavBar) {
            val isClassicStyle = tokens.style == DesignStyle.CLASSIC
            var isClassicNavCompact by remember { mutableStateOf(false) }
            val scrollThresholdPx = with(LocalDensity.current) { 18.dp.toPx() }
            LaunchedEffect(currentRoute, tokens.style, showBottomChrome) {
                isClassicNavCompact = false
            }
            val classicNavScrollConnection = remember(isClassicStyle, scrollThresholdPx) {
                object : NestedScrollConnection {
                    private var accumulatedY = 0f

                    override fun onPostScroll(
                        consumed: Offset,
                        available: Offset,
                        source: NestedScrollSource
                    ): Offset {
                        if (!isClassicStyle) return Offset.Zero
                        val dy = consumed.y
                        if (abs(dy) > 0.5f && abs(dy) >= abs(consumed.x)) {
                            if ((dy < 0f && accumulatedY > 0f) || (dy > 0f && accumulatedY < 0f)) {
                                accumulatedY = 0f
                            }
                            accumulatedY += dy
                            if (accumulatedY <= -scrollThresholdPx) {
                                isClassicNavCompact = true
                                accumulatedY = 0f
                            } else if (accumulatedY >= scrollThresholdPx) {
                                isClassicNavCompact = false
                                accumulatedY = 0f
                            }
                        } else if (dy == 0f && available.y > scrollThresholdPx) {
                            // Pulling down while already at the top restores the full bar
                            isClassicNavCompact = false
                            accumulatedY = 0f
                        }
                        return Offset.Zero
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (isClassicStyle) Modifier.nestedScroll(classicNavScrollConnection)
                        else Modifier
                    )
            ) {
                IsleNavHost(
                    navController = navController,
                    state = state,
                    appLockState = appLockState,
                    viewModel = viewModel,
                    onOpenUsageSettings = onOpenUsageSettings,
                    onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                    onOpenColorCorrectionSettings = onOpenColorCorrectionSettings,
                    onRequestToggleAppLock = onRequestToggleAppLock,
                    onNavigateToTab = ::navigateToTab,
                    minimalBackToToday = null,
                    onSettingsSubpageActiveChange = { settingsSubpageActive = it },
                    onStatsSubpageActiveChange = { statsSubpageActive = it },
                    onPlanSubpageActiveChange = { planSubpageActive = it },
                    transitionMs = tokens.transitionDurationMs,
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                )

                AnimatedVisibility(
                    visible = showBottomChrome,
                    enter = if (tokens.reduceMotion) {
                        fadeIn(tween(tokens.motion.instantMs))
                    } else {
                        slideInVertically(animationSpec = tokens.motion.spatialOffsetSpring) { it } +
                            fadeIn(tween(tokens.motion.fastMs, easing = tokens.motion.emphasizedDecel))
                    },
                    exit = if (tokens.reduceMotion) {
                        fadeOut(tween(tokens.motion.instantMs))
                    } else {
                        slideOutVertically(animationSpec = tokens.motion.spatialOffsetSpring) { it } +
                            fadeOut(tween(tokens.motion.fastMs, easing = tokens.motion.emphasizedAccel))
                    },
                    label = "floating_bottom_nav_visibility",
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    if (isClassicStyle) {
                        ClassicFloatingNavBar(
                            currentRoute = currentRoute,
                            onSelectTab = ::navigateToTab,
                            isCompact = isClassicNavCompact,
                            availableWidth = containerMaxWidth,
                            modifier = Modifier
                                .navigationBarsPadding()
                                .padding(vertical = 10.dp)
                        )
                    } else {
                        ExpressFloatingNavBar(
                            currentRoute = currentRoute,
                            onSelectTab = ::navigateToTab,
                            modifier = Modifier
                                .navigationBarsPadding()
                                .padding(horizontal = tokens.screenGutter, vertical = 10.dp)
                        )
                    }
                }
            }
        } else if (tokens.style == DesignStyle.MINIMAL) {
            // Minimal style: no 5-tab bottom bar; Today shows its centered 3-icon view pill + "..." menu,
            // and Plan/Island/Stats/Settings show a crisp top-left back arrow returning to Today.
            Box(modifier = Modifier.fillMaxSize()) {
                IsleNavHost(
                    navController = navController,
                    state = state,
                    appLockState = appLockState,
                    viewModel = viewModel,
                    onOpenUsageSettings = onOpenUsageSettings,
                    onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                    onOpenColorCorrectionSettings = onOpenColorCorrectionSettings,
                    onRequestToggleAppLock = onRequestToggleAppLock,
                    onNavigateToTab = ::navigateToTab,
                    minimalBackToToday = { navigateToTab(IsleTab.TREND) },
                    onSettingsSubpageActiveChange = { settingsSubpageActive = it },
                    onStatsSubpageActiveChange = { statsSubpageActive = it },
                    onPlanSubpageActiveChange = { planSubpageActive = it },
                    transitionMs = tokens.transitionDurationMs,
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                )
            }
        } else {
            Scaffold(
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = {
                    if (showBottomChrome) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.96f),
                            tonalElevation = 0.dp
                        ) {
                            IsleTab.entries.forEach { tab ->
                                val selected = currentRoute == tab.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateToTab(tab) },
                                    modifier = Modifier.testTag("nav_${tab.route}"),
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(tab.labelRes),
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                IsleNavHost(
                    navController = navController,
                    state = state,
                    appLockState = appLockState,
                    viewModel = viewModel,
                    onOpenUsageSettings = onOpenUsageSettings,
                    onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                    onOpenColorCorrectionSettings = onOpenColorCorrectionSettings,
                    onRequestToggleAppLock = onRequestToggleAppLock,
                    onNavigateToTab = ::navigateToTab,
                    minimalBackToToday = null,
                    onSettingsSubpageActiveChange = { settingsSubpageActive = it },
                    onStatsSubpageActiveChange = { statsSubpageActive = it },
                    onPlanSubpageActiveChange = { planSubpageActive = it },
                    transitionMs = tokens.transitionDurationMs,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                )
            }
        }
    }
}

@Composable
private fun ExpressFloatingNavBar(
    currentRoute: String,
    onSelectTab: (IsleTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val isDark = tokens.isDark
    val tick = rememberPremiumTick()
    Surface(
        modifier = modifier
            .height(tokens.floatingNavBarHeight)
            .testTag("express_floating_nav_bar"),
        shape = CircleShape,
        color = cs.primaryContainer,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 6.dp)
                .animateContentSize(animationSpec = tokens.motion.spatialSizeSpring),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IsleTab.entries.forEach { tab ->
                val selected = currentRoute == tab.route
                val pillBg by animateColorAsState(
                    targetValue = if (selected) cs.primary else Color.Transparent,
                    animationSpec = tokens.motion.colorSpec,
                    label = "nav_pill_bg_${tab.route}"
                )
                val unselectedTint = if (isDark) cs.onBackground.copy(alpha = 0.88f) else cs.onPrimaryContainer
                val contentColor by animateColorAsState(
                    targetValue = if (selected) cs.onPrimary else unselectedTint,
                    animationSpec = tokens.motion.colorSpec,
                    label = "nav_pill_fg_${tab.route}"
                )

                val interactionSource = remember { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .height(tokens.floatingNavPillHeight)
                        .premiumPressScale(interactionSource, pressedScale = 0.92f)
                        .clip(CircleShape)
                        .background(pillBg)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = ripple(bounded = true),
                            onClick = {
                                tick()
                                onSelectTab(tab)
                            }
                        )
                        .padding(horizontal = if (selected) 14.dp else 10.dp)
                        .testTag("nav_${tab.route}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                        contentDescription = stringResource(tab.labelRes),
                        tint = contentColor,
                        modifier = Modifier
                            .size(tokens.iconSize)
                            .premiumSelectionScale(selected, selectedScale = 1.08f)
                    )
                    AnimatedVisibility(
                        visible = selected,
                        enter = if (tokens.reduceMotion) {
                            fadeIn(tween(tokens.motion.instantMs))
                        } else {
                            expandHorizontally(animationSpec = tokens.motion.spatialSizeSpring) +
                                fadeIn(tween(tokens.motion.fastMs, easing = tokens.motion.emphasizedDecel))
                        },
                        exit = if (tokens.reduceMotion) {
                            fadeOut(tween(tokens.motion.instantMs))
                        } else {
                            shrinkHorizontally(animationSpec = tokens.motion.spatialSizeSpring) +
                                fadeOut(tween(tokens.motion.fastMs / 2, easing = tokens.motion.emphasizedAccel))
                        },
                        label = "express_nav_label_${tab.route}"
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = stringResource(tab.labelRes),
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                                color = contentColor,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Classic style floating capsule bottom navigation bar matching the Classic screenshots:
 * sleek bordered dark capsule displaying icon + label for all 5 tabs when expanded, and
 * smoothly morphing into a centered, icon-only floating capsule pill when scrolled down.
 */
@Composable
private fun ClassicFloatingNavBar(
    currentRoute: String,
    onSelectTab: (IsleTab) -> Unit,
    isCompact: Boolean,
    availableWidth: Dp,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val tick = rememberPremiumTick()
    val morphSpec = tokens.motion.spatialDpSpring
    val expandedWidth = (availableWidth - 28.dp).coerceAtMost(520.dp).coerceAtLeast(240.dp)
    val compactWidth = (availableWidth * 0.74f).coerceIn(272.dp, 312.dp).coerceAtMost(expandedWidth)
    val animatedWidth by animateDpAsState(
        targetValue = if (isCompact) compactWidth else expandedWidth,
        animationSpec = morphSpec,
        label = "classic_nav_width"
    )
    val animatedHeight by animateDpAsState(
        targetValue = if (isCompact) 54.dp else tokens.floatingNavBarHeight,
        animationSpec = morphSpec,
        label = "classic_nav_height"
    )
    val animatedIconSize by animateDpAsState(
        targetValue = if (isCompact) 22.dp else 20.dp,
        animationSpec = morphSpec,
        label = "classic_nav_icon_size"
    )
    val animatedShadow by animateDpAsState(
        targetValue = if (isCompact) 10.dp else 0.dp,
        animationSpec = morphSpec,
        label = "classic_nav_shadow"
    )

    Surface(
        modifier = modifier
            .width(animatedWidth)
            .height(animatedHeight)
            .testTag("classic_floating_nav_bar"),
        shape = CircleShape,
        color = cs.surfaceContainerLow.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.8f)),
        tonalElevation = 0.dp,
        shadowElevation = animatedShadow
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IsleTab.entries.forEach { tab ->
                val selected = currentRoute == tab.route
                val pillBg by animateColorAsState(
                    targetValue = if (selected) cs.primaryContainer else Color.Transparent,
                    animationSpec = tokens.motion.colorSpec,
                    label = "classic_nav_bg_${tab.route}"
                )
                val fgColor by animateColorAsState(
                    targetValue = if (selected) cs.primary else cs.onSurfaceVariant,
                    animationSpec = tokens.motion.colorSpec,
                    label = "classic_nav_fg_${tab.route}"
                )
                val borderColor by animateColorAsState(
                    targetValue = if (selected) cs.primary.copy(alpha = 0.28f) else Color.Transparent,
                    animationSpec = tokens.motion.colorSpec,
                    label = "classic_nav_border_${tab.route}"
                )
                val interactionSource = remember { MutableInteractionSource() }

                Surface(
                    shape = CircleShape,
                    color = pillBg,
                    border = if (selected) BorderStroke(1.dp, borderColor) else null,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .premiumPressScale(interactionSource, pressedScale = 0.92f)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = ripple(bounded = true),
                            onClick = {
                                tick()
                                onSelectTab(tab)
                            }
                        )
                        .testTag("nav_${tab.route}")
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = stringResource(tab.labelRes),
                            tint = fgColor,
                            modifier = Modifier
                                .size(animatedIconSize)
                                .premiumSelectionScale(selected, selectedScale = 1.10f)
                        )
                        AnimatedVisibility(
                            visible = !isCompact,
                            enter = if (tokens.reduceMotion) {
                                fadeIn(tween(tokens.motion.instantMs))
                            } else {
                                expandVertically(
                                    animationSpec = tokens.motion.spatialSizeSpring,
                                    expandFrom = Alignment.Top
                                ) + fadeIn(tween(tokens.motion.fastMs, easing = tokens.motion.emphasizedDecel))
                            },
                            exit = if (tokens.reduceMotion) {
                                fadeOut(tween(tokens.motion.instantMs))
                            } else {
                                shrinkVertically(
                                    animationSpec = tokens.motion.spatialSizeSpring,
                                    shrinkTowards = Alignment.Top
                                ) + fadeOut(tween(tokens.motion.fastMs / 2, easing = tokens.motion.emphasizedAccel))
                            },
                            label = "classic_nav_label_${tab.route}"
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = stringResource(tab.labelRes),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 11.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = fgColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IsleNavHost(
    navController: androidx.navigation.NavHostController,
    state: IsleUiState,
    appLockState: AppLockUiState,
    viewModel: IsleViewModel,
    onOpenUsageSettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenColorCorrectionSettings: () -> Unit,
    onRequestToggleAppLock: (Boolean) -> Unit,
    onNavigateToTab: (IsleTab) -> Unit,
    minimalBackToToday: (() -> Unit)?,
    onSettingsSubpageActiveChange: (Boolean) -> Unit,
    onStatsSubpageActiveChange: (Boolean) -> Unit,
    onPlanSubpageActiveChange: (Boolean) -> Unit,
    transitionMs: Int,
    modifier: Modifier = Modifier
) {
    val tokens = LocalIsleDesign.current
    val motion = tokens.motion
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val context = LocalContext.current
    val highGraphicIsland = state.prefs.highGraphicIslandEnabled
    val isIslandRoute = navBackStackEntry?.destination?.route == IsleTab.ISLAND.route
    var hasVisitedHighGraphicIsland by remember { mutableStateOf(false) }
    val mountPersistentKool = highGraphicIsland && (hasVisitedHighGraphicIsland || isIslandRoute)
    LaunchedEffect(isIslandRoute, highGraphicIsland) {
        if (isIslandRoute && highGraphicIsland) hasVisitedHighGraphicIsland = true
        if (isIslandRoute) {
            com.example.ui.island.voxel.KoolHostController.logSelectionDecision(
                highGraphicPref = highGraphicIsland,
                supportsOpenGlEs3 = com.example.ui.island.voxel.KoolIslandHost.supportsOpenGlEs3(context)
            )
        }
    }

    fun routeIndex(route: String?): Int =
        IsleTab.entries.indexOfFirst { it.route == route }.takeIf { it >= 0 } ?: 0

    Box(modifier = modifier) {
        // Sole owner of the Kool 3D GLSurfaceView: mounts lazily on the first High Graphic Island visit,
        // stays alive across tab switches while High Graphics is ON, and cleanly unmounts & retires the
        // host when High Graphics is turned OFF or when the Activity is destroyed.
        // Never apply alpha, scale, or rotation to this container.
        if (mountPersistentKool) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = tokens.screenGutter,
                        end = tokens.screenGutter,
                        top = 8.dp,
                        bottom = if (tokens.useFloatingNavBar) 84.dp else 12.dp
                    )
                    .navigationBarsPadding(),
                contentAlignment = Alignment.Center
            ) {
                KoolPersistentSurfaceHost(
                    isIslandVisible = isIslandRoute && highGraphicIsland,
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxSize()
                )
            }
        }

        NavHost(
            navController = navController,
            startDestination = IsleTab.TREND.route,
            modifier = Modifier.fillMaxSize(),
            enterTransition = {
                val targetRoute = targetState.destination.route
                if (!MotionPolicy.isRouteContainerTransformAllowed(targetRoute)) {
                    EnterTransition.None
                } else {
                    val step = MotionPolicy.directionalStep(
                        routeIndex(initialState.destination.route),
                        routeIndex(targetRoute)
                    )
                    motion.tabEnter(forward = step >= 0)
                }
            },
            exitTransition = {
                val initialRoute = initialState.destination.route
                if (!MotionPolicy.isRouteContainerTransformAllowed(initialRoute)) {
                    ExitTransition.None
                } else {
                    val step = MotionPolicy.directionalStep(
                        routeIndex(initialRoute),
                        routeIndex(targetState.destination.route)
                    )
                    motion.tabExit(forward = step >= 0)
                }
            },
            popEnterTransition = {
                val targetRoute = targetState.destination.route
                if (!MotionPolicy.isRouteContainerTransformAllowed(targetRoute)) {
                    EnterTransition.None
                } else {
                    val step = MotionPolicy.directionalStep(
                        routeIndex(initialState.destination.route),
                        routeIndex(targetRoute)
                    )
                    motion.tabEnter(forward = step > 0)
                }
            },
            popExitTransition = {
                val initialRoute = initialState.destination.route
                if (!MotionPolicy.isRouteContainerTransformAllowed(initialRoute)) {
                    ExitTransition.None
                } else {
                    val step = MotionPolicy.directionalStep(
                        routeIndex(initialRoute),
                        routeIndex(targetState.destination.route)
                    )
                    motion.tabExit(forward = step > 0)
                }
            }
        ) {
            composable(IsleTab.TREND.route) {
                val isRefreshingUsage by viewModel.isRefreshingUsage.collectAsStateWithLifecycle()
                val focusedState by viewModel.focusedContentState.collectAsStateWithLifecycle()
                TodayScreen(
                    state = state,
                    isRefreshing = isRefreshingUsage,
                    onRefreshUsage = { viewModel.refreshScreenTimeNow() },
                    onOpenUsageSettings = onOpenUsageSettings,
                    onToggleVacationMode = { viewModel.setVacationMode(it) },
                    onSelectDate = { viewModel.selectTrendDate(it) },
                    onSaveAppLimit = { pkg, label, mins -> viewModel.setAppLimit(pkg, label, mins) },
                    onRemoveAppLimit = { pkg -> viewModel.removeAppLimit(pkg) },
                    onSetAppBlocked = { pkg, label, blocked -> viewModel.setAppBlocked(pkg, label, blocked) },
                    onTrendRangeChanged = { range -> viewModel.setLastTrendRange(range) },
                    isFocusedContentActive = focusedState.overallStatus == FocusedContentStatus.ACTIVE,
                    onOpenFocusedContent = {
                        navController.navigate(ROUTE_FOCUSED_CONTENT) {
                            launchSingleTop = true
                        }
                    },
                    onOpenPlan = { onNavigateToTab(IsleTab.PLAN) },
                    onOpenIsland = { onNavigateToTab(IsleTab.ISLAND) },
                    onOpenStats = { onNavigateToTab(IsleTab.STATS) },
                    onOpenSettings = { onNavigateToTab(IsleTab.SETTINGS) }
                )
            }
            composable(ROUTE_FOCUSED_CONTENT) {
                val focusedState by viewModel.focusedContentState.collectAsStateWithLifecycle()
                FocusedContentScreen(
                    state = focusedState,
                    onBack = { navController.popBackStack() },
                    onRefreshEnvironment = { viewModel.refreshFocusedContentEnvironment() },
                    onMarkAccessibilityExplained = { viewModel.markFocusedAccessibilityExplained() },
                    onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                    onSetCategoryTimer = { category, mins -> viewModel.setFocusedCategoryTimerMinutes(category, mins) },
                    onToggleYoutubeEnabled = { viewModel.setFocusedYoutubeEnabled(it) },
                    onToggleYoutubeBlockShorts = { viewModel.setFocusedYoutubeBlockShorts(it) },
                    onToggleYoutubeApprovedOnly = { viewModel.setFocusedYoutubeApprovedChannelsOnly(it) },
                    onAddYoutubeChannel = { raw, name, cb -> viewModel.addFocusedYoutubeChannel(raw, name, cb) },
                    onRemoveYoutubeChannel = { id -> viewModel.removeFocusedYoutubeChannel(id) },
                    onToggleSocialEnabled = { viewModel.setFocusedSocialEnabled(it) },
                    onToggleInstagramReels = { viewModel.setFocusedInstagramBlockReels(it) },
                    onToggleFacebookReels = { viewModel.setFocusedFacebookBlockReels(it) },
                    onToggleSnapchatSpotlight = { viewModel.setFocusedSnapchatBlockSpotlight(it) },
                    onToggleBrowserEnabled = { viewModel.setFocusedBrowserEnabled(it) },
                    onSelectBrowserMode = { viewModel.setFocusedBrowserMode(it) },
                    onAddWebsite = { raw, type, cb -> viewModel.addFocusedWebsite(raw, type, cb) },
                    onUpdateWebsite = { id, raw, type, cb -> viewModel.updateFocusedWebsite(id, raw, type, cb) },
                    onRemoveWebsite = { id -> viewModel.removeFocusedWebsite(id) }
                )
            }
            composable(IsleTab.PLAN.route) {
                PlanScreen(
                    state = state,
                    viewModel = viewModel,
                    onAddBlock = { title, dateIso, startMins, durationMins, categoryName ->
                        viewModel.addPlannedBlock(title, dateIso, startMins, durationMins, categoryName)
                    },
                    onToggleBlock = { block, dateIso -> viewModel.togglePlannedBlock(block, dateIso) },
                    onDeleteBlock = { id -> viewModel.deletePlannedBlock(id) },
                    onOpenFocusSheet = { viewModel.openFocusSheet() },
                    onSubpageActiveChange = onPlanSubpageActiveChange,
                    onBack = minimalBackToToday
                )
            }
            composable(
                route = IsleTab.ISLAND.route,
                enterTransition = { EnterTransition.None },
                exitTransition = { ExitTransition.None },
                popEnterTransition = { EnterTransition.None },
                popExitTransition = { ExitTransition.None }
            ) {
                IslandScreen(
                    state = state,
                    onPlacePiece = { spec, gx, gy, flipped -> viewModel.placePiece(spec, gx, gy, flipped) },
                    onErasePieceAt = { gx, gy -> viewModel.erasePieceAt(gx, gy) },
                    onExpandIsland = { viewModel.expandIsland() },
                    onInsufficientFunds = { viewModel.notifyInsufficientFunds() },
                    onCycleTimeOverride = { viewModel.setTimeOverride(it) },
                    onCacheTileWidthChanged = { viewModel.updateSpriteDecodeTileWidth(it) },
                    onBack = minimalBackToToday,
                    externallyHosted = true,
                    isRouteActive = isIslandRoute
                )
            }
        composable(IsleTab.STATS.route) {
            val disciplineState by viewModel.disciplineState.collectAsStateWithLifecycle()
            StatsScreen(
                state = state,
                disciplineState = disciplineState,
                onOpenIslandTab = { onNavigateToTab(IsleTab.ISLAND) },
                onOpenFocusTimer = { viewModel.openFocusSheet() },
                onDeleteFocusSession = { id -> viewModel.deleteFocusSession(id) },
                onSubpageActiveChange = onStatsSubpageActiveChange,
                onBack = minimalBackToToday
            )
        }
        composable(IsleTab.SETTINGS.route) {
            SettingsScreen(
                state = state,
                appLockState = appLockState,
                viewModel = viewModel,
                onOpenUsageSettings = onOpenUsageSettings,
                onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                onOpenColorCorrectionSettings = onOpenColorCorrectionSettings,
                onRequestToggleAppLock = onRequestToggleAppLock,
                onSubpageActiveChange = onSettingsSubpageActiveChange,
                onBackToToday = minimalBackToToday
            )
        }
        }
    }
}
