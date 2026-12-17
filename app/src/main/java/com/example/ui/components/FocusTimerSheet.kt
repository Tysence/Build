package com.example.ui.components

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.local.FocusSessionEntity
import com.example.domain.FocusBackgroundPreset
import com.example.domain.FocusMode
import com.example.domain.FocusSessionPolicy
import com.example.domain.FocusSessionState
import com.example.domain.FocusTimerStyle
import com.example.domain.IsleDate
import com.example.ui.canvas.ConfettiOverlay
import com.example.ui.screens.stats.ClassicFocusStatsScreen
import com.example.ui.screens.stats.FocusStatsScreen
import com.example.ui.screens.stats.MinimalFocusStatsScreen
import com.example.ui.screens.stats.SessionHistoryScreen
import com.example.ui.theme.CompletionEffect
import com.example.ui.theme.DesignStyle
import com.example.ui.theme.LocalIsleDesign
import kotlinx.coroutines.delay
import java.util.Date

private enum class FocusSheetOverlay { NONE, STATS, HISTORY }

/**
 * Full-screen offline Focus Time interface backed by persisted DataStore [FocusSessionState].
 *
 * Supports:
 * - Timer (countdown with interactive dial & presets) and Flowtime (open-ended count-up stopwatch
 *   with identical 4h+ Coins & Energy rewards).
 * - Compact top-left leave/unlock-to-stop button while locked; Start session CTA anchored in its
 *   standard bottom position when idle.
 * - Editable motivational Focus Quote (default: "No distractions, just focus.").
 * - Options sheet for Background (Default, bundled photos, gallery picker) and Timer Style
 *   (Circle, Flip, Dots, Simple), automatically making the timer transparent over photo backgrounds.
 */
@Composable
fun FocusTimerSheet(
    defaultMinutes: Int,
    sessionState: FocusSessionState,
    focusMode: FocusMode = FocusMode.TIMER,
    focusQuote: String = FocusSessionPolicy.DEFAULT_FOCUS_QUOTE,
    timerStyle: FocusTimerStyle = FocusTimerStyle.CIRCLE,
    backgroundPreset: FocusBackgroundPreset = FocusBackgroundPreset.DEFAULT,
    customBackgroundPath: String = "",
    focusSessions: List<FocusSessionEntity> = emptyList(),
    todayDate: IsleDate = IsleDate.today(),
    weekStartsMonday: Boolean = false,
    onStartSession: (minutes: Int, sessionName: String) -> Unit,
    onStartFlowtime: (sessionName: String) -> Unit = {},
    onSelectFocusMode: (FocusMode) -> Unit = {},
    onSaveFocusQuote: (String) -> Unit = {},
    onSelectTimerStyle: (FocusTimerStyle) -> Unit = {},
    onSelectBackgroundPreset: (FocusBackgroundPreset) -> Unit = {},
    onPickCustomBackground: () -> Unit = {},
    onRequestRiskStop: () -> Unit,
    disciplineModeEnabled: Boolean = false,
    onEmergencyStopFocus: () -> Unit = {},
    onDeleteFocusSession: (Long) -> Unit = {},
    confettiBurstCounter: Int = 0,
    completionEffect: CompletionEffect = CompletionEffect.CONFETTI,
    onCheckFocusCompletion: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val tickHaptic = rememberPremiumTick()

    val presets = remember { listOf(15, 25, 45, 60, 240) }
    val initialMins = when {
        sessionState.minutes > 0 -> sessionState.minutes
        defaultMinutes > 0 -> defaultMinutes
        else -> 25
    }
    var selectedMinutes by remember(sessionState.minutes, defaultMinutes) {
        mutableIntStateOf(
            initialMins.coerceIn(
                FocusSessionPolicy.MIN_FOCUS_MINUTES,
                FocusSessionPolicy.MAX_FOCUS_MINUTES
            )
        )
    }
    var sessionName by remember(sessionState.sessionName) {
        mutableStateOf(sessionState.sessionName)
    }
    var showCustomInput by remember { mutableStateOf(false) }
    var activeOverlay by remember { mutableStateOf(FocusSheetOverlay.NONE) }
    var showOptionsSheet by remember { mutableStateOf(false) }
    var optionsTab by remember { mutableStateOf(FocusOptionsTab.BACKGROUND) }
    var showQuoteDialog by remember { mutableStateOf(false) }
    var showExitConfirmDialog by remember { mutableStateOf(false) }
    var disciplineBackNoticeTick by remember { mutableIntStateOf(0) }
    var showDisciplineBackNotice by remember { mutableStateOf(false) }
    var nowWallMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val isRunning = sessionState.isRunningAt(nowWallMs)
    val isPaused = sessionState.isPaused
    val isLocked = isRunning || isPaused
    val isDisciplineSessionLocked = isLocked && disciplineModeEnabled && !sessionState.isFlowtime
    val completed = !sessionState.isFlowtime &&
        sessionState.rewardClaimed &&
        sessionState.minutes > 0 &&
        sessionState.endAtMs == 0L &&
        sessionState.pausedRemainingMs == 0L
    val isDueUnclaimed = sessionState.isCompletedUnclaimedAt(nowWallMs)

    LaunchedEffect(isDueUnclaimed) {
        if (isDueUnclaimed) {
            onCheckFocusCompletion()
        }
    }

    val activeMode = when {
        isLocked -> if (sessionState.isFlowtime) FocusMode.FLOWTIME else FocusMode.TIMER
        else -> focusMode
    }
    val isFlowtimeIdle = !isLocked && !completed && !isDueUnclaimed && activeMode == FocusMode.FLOWTIME
    val isFlowtimeActive = isLocked && sessionState.isFlowtime

    LaunchedEffect(isLocked) {
        if (isLocked) {
            showCustomInput = false
            activeOverlay = FocusSheetOverlay.NONE
            showQuoteDialog = false
            focusManager.clearFocus()
        } else {
            showExitConfirmDialog = false
            showDisciplineBackNotice = false
        }
    }

    LaunchedEffect(disciplineBackNoticeTick) {
        if (disciplineBackNoticeTick > 0) {
            showDisciplineBackNotice = true
            delay(2_400L)
            showDisciplineBackNotice = false
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                nowWallMs = System.currentTimeMillis()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Keep live countdown / Flowtime stopwatch and "Ends at" readout phase-locked to exact 1-second boundaries.
    LaunchedEffect(
        sessionState.endAtMs,
        sessionState.pausedRemainingMs,
        sessionState.minutes,
        sessionState.isFlowtime,
        sessionState.startedAtMs,
        sessionState.pausedElapsedMs
    ) {
        while (true) {
            val now = System.currentTimeMillis()
            nowWallMs = now
            val nextDelayMs = if (sessionState.isRunningAt(now)) {
                if (sessionState.isFlowtime) {
                    val elapsedMs = (now - sessionState.startedAtMs).coerceAtLeast(0L)
                    (1_000L - (elapsedMs % 1_000L) + 4L).coerceIn(50L, 1_004L)
                } else {
                    val remainingMsNow = (sessionState.endAtMs - now).coerceAtLeast(0L)
                    if (remainingMsNow <= 1_000L) {
                        (remainingMsNow + 5L).coerceAtLeast(50L)
                    } else {
                        val mod = remainingMsNow % 1_000L
                        if (mod == 0L) 1_004L else (mod + 4L).coerceIn(50L, 1_004L)
                    }
                }
            } else {
                15_000L
            }
            delay(nextDelayMs)
        }
    }

    val effectiveMinutes = if (isLocked || completed) {
        sessionState.minutes.coerceAtLeast(1)
    } else {
        selectedMinutes.coerceIn(
            FocusSessionPolicy.MIN_FOCUS_MINUTES,
            FocusSessionPolicy.MAX_FOCUS_MINUTES
        )
    }

    val elapsedFlowtimeMs = if (isFlowtimeActive) sessionState.elapsedMillisAt(nowWallMs) else 0L
    val remainingMs = when {
        isFlowtimeActive -> 0L
        isLocked -> sessionState.remainingMillisAt(nowWallMs)
        completed -> 0L
        else -> effectiveMinutes.toLong() * 60_000L
    }

    val totalMs = (effectiveMinutes.toLong() * 60_000L).coerceAtLeast(1_000L)
    val targetSweepFraction = when {
        isFlowtimeActive -> ((elapsedFlowtimeMs % 60_000L).toFloat() / 60_000f).coerceIn(0.015f, 1f)
        isFlowtimeIdle -> 1f
        isLocked -> (remainingMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
        completed -> 0f
        else -> (effectiveMinutes.coerceAtMost(60).toFloat() / 60f).coerceIn(1f / 60f, 1f)
    }

    val animatedSweepFraction by animateFloatAsState(
        targetValue = targetSweepFraction,
        animationSpec = if (tokens.reduceMotion) tween(1) else tokens.floatSpring,
        label = "focus_dial_sweep"
    )
    val effectiveSweepFraction = if (isFlowtimeActive) targetSweepFraction else animatedSweepFraction

    val formattedTime = when {
        isFlowtimeActive -> FocusSessionPolicy.formatElapsedTime(elapsedFlowtimeMs)
        else -> FocusSessionPolicy.formatRemainingTime(remainingMs)
    }

    val endAtWallMs = when {
        isRunning && !sessionState.isFlowtime -> sessionState.endAtMs
        isPaused && !sessionState.isFlowtime -> nowWallMs + sessionState.pausedRemainingMs
        else -> nowWallMs + remainingMs
    }
    val formattedEndTime = remember(endAtWallMs, context) {
        DateFormat.getTimeFormat(context).format(Date(endAtWallMs))
    }

    val dialSubtitle = when {
        completed -> stringResource(R.string.focus_status_completed)
        isFlowtimeIdle -> stringResource(R.string.focus_flowtime_no_limit)
        isFlowtimeActive -> if (isPaused) {
            stringResource(R.string.focus_status_paused)
        } else {
            stringResource(R.string.focus_lock_active_badge)
        }
        else -> stringResource(R.string.focus_ends_at, formattedEndTime)
    }

    val hasPhotoBackground = backgroundPreset != FocusBackgroundPreset.DEFAULT &&
        (backgroundPreset != FocusBackgroundPreset.CUSTOM || customBackgroundPath.isNotBlank())

    val dialBg = if (tokens.isDark) Color(0xFF070808) else cs.background
    val cardSurface = if (hasPhotoBackground) {
        Color.Black.copy(alpha = 0.36f)
    } else if (tokens.isDark) {
        Color(0xFF141616)
    } else {
        cs.surfaceContainerLow
    }
    val chipSurface = if (hasPhotoBackground) {
        Color.Black.copy(alpha = 0.38f)
    } else if (tokens.isDark) {
        Color(0xFF1A1C1C)
    } else {
        cs.surfaceContainer
    }
    val cardBorderColor = if (hasPhotoBackground) {
        Color.White.copy(alpha = 0.16f)
    } else {
        cs.outlineVariant.copy(alpha = 0.45f)
    }
    val primaryInk = if (hasPhotoBackground) Color.White else cs.onSurface
    val secondaryInk = if (hasPhotoBackground) Color.White.copy(alpha = 0.72f) else cs.onSurfaceVariant
    val dialTrackColor = if (tokens.isDark) Color(0xFF1A1D1D) else cs.surfaceContainerHigh
    val dialTickColor = if (tokens.isDark) Color(0xFF3A3F3F) else cs.outlineVariant

    val displayQuote = focusQuote.ifBlank { FocusSessionPolicy.DEFAULT_FOCUS_QUOTE }

    Dialog(
        onDismissRequest = {
            when {
                showExitConfirmDialog -> showExitConfirmDialog = false
                showQuoteDialog -> showQuoteDialog = false
                showOptionsSheet -> showOptionsSheet = false
                isDisciplineSessionLocked -> disciplineBackNoticeTick += 1
                isLocked -> Unit
                activeOverlay != FocusSheetOverlay.NONE -> activeOverlay = FocusSheetOverlay.NONE
                else -> onDismiss()
            }
        },
        properties = DialogProperties(
            dismissOnBackPress = !isLocked && activeOverlay == FocusSheetOverlay.NONE && !showOptionsSheet && !showQuoteDialog && !showExitConfirmDialog,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler(enabled = isLocked || activeOverlay != FocusSheetOverlay.NONE || showOptionsSheet || showQuoteDialog || showExitConfirmDialog) {
            when {
                showExitConfirmDialog -> showExitConfirmDialog = false
                showQuoteDialog -> showQuoteDialog = false
                showOptionsSheet -> showOptionsSheet = false
                isDisciplineSessionLocked -> disciplineBackNoticeTick += 1
                !isLocked && activeOverlay != FocusSheetOverlay.NONE -> activeOverlay = FocusSheetOverlay.NONE
            }
        }

        Surface(
            modifier = Modifier
                .fillMaxSize()
                .testTag("focus_timer_sheet"),
            color = dialBg
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Edge-to-edge background layer (default theme solid or photo artwork)
                if (activeOverlay == FocusSheetOverlay.NONE) {
                    FocusBackgroundLayer(
                        preset = backgroundPreset,
                        customPath = customBackgroundPath,
                        defaultBgColor = dialBg
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .imePadding(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    when (activeOverlay) {
                        FocusSheetOverlay.STATS -> {
                            when (tokens.style) {
                                DesignStyle.CLASSIC -> ClassicFocusStatsScreen(
                                    focusSessions = focusSessions,
                                    today = todayDate,
                                    weekStartsMonday = weekStartsMonday,
                                    onBack = { activeOverlay = FocusSheetOverlay.NONE },
                                    onOpenSessionHistory = { activeOverlay = FocusSheetOverlay.HISTORY }
                                )
                                DesignStyle.MINIMAL -> MinimalFocusStatsScreen(
                                    focusSessions = focusSessions,
                                    today = todayDate,
                                    weekStartsMonday = weekStartsMonday,
                                    onBack = { activeOverlay = FocusSheetOverlay.NONE },
                                    onOpenSessionHistory = { activeOverlay = FocusSheetOverlay.HISTORY }
                                )
                                DesignStyle.EXPRESS -> FocusStatsScreen(
                                    focusSessions = focusSessions,
                                    today = todayDate,
                                    weekStartsMonday = weekStartsMonday,
                                    onBack = { activeOverlay = FocusSheetOverlay.NONE },
                                    onOpenSessionHistory = { activeOverlay = FocusSheetOverlay.HISTORY }
                                )
                            }
                            return@Box
                        }
                        FocusSheetOverlay.HISTORY -> {
                            SessionHistoryScreen(
                                focusSessions = focusSessions,
                                today = todayDate,
                                onDeleteSession = onDeleteFocusSession,
                                onBack = { activeOverlay = FocusSheetOverlay.NONE },
                                onAddSession = { activeOverlay = FocusSheetOverlay.NONE }
                            )
                            return@Box
                        }
                        FocusSheetOverlay.NONE -> Unit
                    }

                    BoxWithConstraints(
                        modifier = Modifier
                            .widthIn(max = 560.dp)
                            .fillMaxSize()
                            .padding(horizontal = 20.dp)
                    ) {
                        val ctaBottomSpacing = (maxHeight * 0.095f).coerceIn(32.dp, 88.dp)
                        Column(modifier = Modifier.fillMaxSize()) {
                            // 1. Top utility bar
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 12.dp, bottom = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (!isLocked) {
                                    Surface(
                                        onClick = {
                                            tickHaptic()
                                            onDismiss()
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        color = chipSurface,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("focus_close_button")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = stringResource(R.string.focus_close),
                                                tint = primaryInk,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }
                                } else {
                                    // Compact top-left status / leave button while locked
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        if (isDisciplineSessionLocked) {
                                            Surface(
                                                shape = CircleShape,
                                                color = cs.primaryContainer.copy(alpha = if (hasPhotoBackground) 0.78f else 0.92f),
                                                border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.5f)),
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .testTag("focus_discipline_lock_badge")
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Lock,
                                                        contentDescription = stringResource(R.string.focus_discipline_lock_badge),
                                                        tint = cs.onPrimaryContainer,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                            }
                                        } else {
                                            Surface(
                                                onClick = {
                                                    tickHaptic()
                                                    showExitConfirmDialog = true
                                                },
                                                shape = CircleShape,
                                                color = chipSurface,
                                                border = BorderStroke(
                                                    1.dp,
                                                    if (hasPhotoBackground) Color.White.copy(alpha = 0.16f)
                                                    else cs.outlineVariant.copy(alpha = 0.45f)
                                                ),
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .testTag("focus_risk_stop_button")
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Rounded.Logout,
                                                        contentDescription = stringResource(R.string.focus_risk_stop_button),
                                                        tint = primaryInk,
                                                        modifier = Modifier.size(21.dp)
                                                    )
                                                }
                                            }
                                        }

                                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                            Text(
                                                text = stringResource(R.string.focus_default_session_name),
                                                style = MaterialTheme.typography.titleMedium.copy(
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                color = primaryInk,
                                                maxLines = 1
                                            )
                                            Text(
                                                text = when {
                                                    isDisciplineSessionLocked ->
                                                        stringResource(R.string.focus_discipline_lock_badge)
                                                    isFlowtimeActive ->
                                                        stringResource(R.string.focus_flowtime_running_label)
                                                    else ->
                                                        stringResource(R.string.focus_lock_active_badge)
                                                },
                                                style = MaterialTheme.typography.labelMedium,
                                                color = secondaryInk,
                                                maxLines = 1,
                                                modifier = Modifier.testTag("focus_lock_active_badge")
                                            )
                                        }
                                    }
                                }

                                // Top-right utility actions: Stats + History (when idle) + Options (always)
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (!isLocked) {
                                        Surface(
                                            onClick = {
                                                tickHaptic()
                                                focusManager.clearFocus()
                                                activeOverlay = FocusSheetOverlay.STATS
                                            },
                                            shape = RoundedCornerShape(14.dp),
                                            color = chipSurface,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("focus_open_stats_button")
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Outlined.BarChart,
                                                    contentDescription = stringResource(R.string.focus_stats_open_cd),
                                                    tint = primaryInk,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                            }
                                        }
                                        Surface(
                                            onClick = {
                                                tickHaptic()
                                                focusManager.clearFocus()
                                                activeOverlay = FocusSheetOverlay.HISTORY
                                            },
                                            shape = RoundedCornerShape(14.dp),
                                            color = chipSurface,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("focus_open_history_button")
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Outlined.History,
                                                    contentDescription = stringResource(R.string.session_history_open_cd),
                                                    tint = primaryInk,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                            }
                                        }
                                    }

                                    // Options button (Background & Timer style)
                                    Surface(
                                        onClick = {
                                            tickHaptic()
                                            focusManager.clearFocus()
                                            showOptionsSheet = true
                                        },
                                        shape = if (isLocked) CircleShape else RoundedCornerShape(14.dp),
                                        color = chipSurface,
                                        border = if (isLocked && hasPhotoBackground) {
                                            BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
                                        } else {
                                            null
                                        },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("focus_options_button")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.Tune,
                                                contentDescription = stringResource(R.string.focus_options_cd),
                                                tint = primaryInk,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            // 2. Scrollable main body
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState()),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = if (isLocked) {
                                    Arrangement.spacedBy(20.dp, Alignment.CenterVertically)
                                } else {
                                    Arrangement.spacedBy(16.dp)
                                }
                            ) {
                                if (!isLocked) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                }

                                // Centerpiece Timer / Flowtime Display (Circle / Flip / Dots / Simple)
                                FocusTimerDisplay(
                                    timerStyle = timerStyle,
                                    sweepFraction = effectiveSweepFraction,
                                    formattedTime = formattedTime,
                                    subtitle = dialSubtitle,
                                    subtitleIsHighlight = completed,
                                    isFlowtimeIdle = isFlowtimeIdle,
                                    interactive = !isLocked && activeMode == FocusMode.TIMER,
                                    isTransparent = hasPhotoBackground,
                                    primaryColor = cs.primary,
                                    trackColor = dialTrackColor,
                                    tickColor = dialTickColor,
                                    centerBgColor = dialBg,
                                    onDragMinutesChanged = { draggedMins ->
                                        if (!isLocked && activeMode == FocusMode.TIMER && draggedMins != selectedMinutes) {
                                            selectedMinutes = draggedMins
                                            tickHaptic()
                                        }
                                    }
                                )

                                // Quote row (editable when idle, calm display while active)
                                FocusQuoteRow(
                                    quote = displayQuote,
                                    editable = !isLocked,
                                    hasPhotoBackground = hasPhotoBackground,
                                    primaryInk = primaryInk,
                                    secondaryInk = secondaryInk,
                                    chipSurface = chipSurface,
                                    borderColor = cardBorderColor,
                                    onEditClick = {
                                        tickHaptic()
                                        focusManager.clearFocus()
                                        showQuoteDialog = true
                                    }
                                )

                                // Celebration badge ONLY after completing a 4h+ session
                                val sessionReward = FocusSessionPolicy.calculateReward(effectiveMinutes)
                                if (completed && sessionReward.hasReward) {
                                    Surface(
                                        shape = CircleShape,
                                        color = cs.primary.copy(alpha = 0.16f),
                                        border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.45f)),
                                        modifier = Modifier.testTag("focus_reward_earned_badge")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.AutoAwesome,
                                                contentDescription = null,
                                                tint = cs.primary,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Text(
                                                text = stringResource(
                                                    R.string.focus_reward_earned,
                                                    sessionReward.coins,
                                                    sessionReward.energy
                                                ),
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    fontWeight = FontWeight.SemiBold
                                                ),
                                                color = cs.primary
                                            )
                                        }
                                    }
                                }

                                // Idle Mode Switcher (Timer | Flowtime) + Mode-specific controls
                                if (!isLocked && !completed && !isDueUnclaimed) {
                                    FocusModeSwitcher(
                                        selectedMode = activeMode,
                                        chipSurface = chipSurface,
                                        borderColor = cardBorderColor,
                                        secondaryInk = secondaryInk,
                                        onSelectMode = { mode ->
                                            if (mode != activeMode) {
                                                tickHaptic()
                                                showCustomInput = false
                                                onSelectFocusMode(mode)
                                            }
                                        }
                                    )

                                    if (activeMode == FocusMode.TIMER) {
                                        // Subtle custom-duration pill when duration isn't one of the quick presets
                                        if (effectiveMinutes !in presets) {
                                            Surface(
                                                shape = CircleShape,
                                                color = cs.primary.copy(alpha = 0.14f),
                                                border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.4f))
                                            ) {
                                                Text(
                                                    text = stringResource(
                                                        R.string.focus_custom_badge,
                                                        formatFocusDurationLabel(effectiveMinutes)
                                                    ),
                                                    style = MaterialTheme.typography.labelMedium.copy(
                                                        fontWeight = FontWeight.SemiBold
                                                    ),
                                                    color = cs.primary,
                                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                                )
                                            }
                                        }

                                        // Preset duration pills + custom edit pencil button
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            presets.forEach { preset ->
                                                val selected = effectiveMinutes == preset && !showCustomInput
                                                Surface(
                                                    onClick = {
                                                        tickHaptic()
                                                        showCustomInput = false
                                                        selectedMinutes = preset
                                                    },
                                                    shape = RoundedCornerShape(16.dp),
                                                    color = if (selected) cs.primary.copy(alpha = 0.18f) else chipSurface,
                                                    border = if (selected) {
                                                        BorderStroke(1.5.dp, cs.primary)
                                                    } else {
                                                        BorderStroke(1.dp, cardBorderColor)
                                                    },
                                                    modifier = Modifier
                                                        .heightIn(min = 48.dp)
                                                        .testTag("focus_preset_$preset")
                                                ) {
                                                    Box(
                                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Text(
                                                            text = if (preset >= 120 && preset % 60 == 0) {
                                                                stringResource(R.string.focus_preset_hr, preset / 60)
                                                            } else {
                                                                stringResource(R.string.focus_preset_min, preset)
                                                            },
                                                            style = MaterialTheme.typography.labelLarge.copy(
                                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold
                                                            ),
                                                            color = if (selected) cs.primary else secondaryInk,
                                                            maxLines = 1
                                                        )
                                                    }
                                                }
                                            }

                                            val customHighlighted = showCustomInput || effectiveMinutes !in presets
                                            Surface(
                                                onClick = {
                                                    tickHaptic()
                                                    showCustomInput = !showCustomInput
                                                },
                                                shape = RoundedCornerShape(16.dp),
                                                color = if (customHighlighted) cs.primary.copy(alpha = 0.18f) else chipSurface,
                                                border = if (customHighlighted) {
                                                    BorderStroke(1.5.dp, cs.primary)
                                                } else {
                                                    BorderStroke(1.dp, cardBorderColor)
                                                },
                                                modifier = Modifier
                                                    .size(width = 56.dp, height = 48.dp)
                                                    .testTag("focus_preset_custom")
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Edit,
                                                        contentDescription = stringResource(R.string.focus_edit_duration),
                                                        tint = if (customHighlighted) cs.primary else secondaryInk,
                                                        modifier = Modifier.size(19.dp)
                                                    )
                                                }
                                            }
                                        }

                                        AnimatedVisibility(
                                            visible = showCustomInput,
                                            enter = expandVertically() + fadeIn(),
                                            exit = shrinkVertically() + fadeOut()
                                        ) {
                                            CustomDurationPicker(
                                                totalMinutes = selectedMinutes,
                                                minTotalMinutes = FocusSessionPolicy.MIN_FOCUS_MINUTES,
                                                maxTotalMinutes = FocusSessionPolicy.MAX_FOCUS_MINUTES,
                                                minuteStep = 1,
                                                onTotalMinutesChange = { updated ->
                                                    selectedMinutes = updated
                                                },
                                                testTagPrefix = "focus_sheet_custom"
                                            )
                                        }
                                    } else {
                                        // Calm Flowtime explanation (matches reference screen)
                                        Text(
                                            text = stringResource(R.string.focus_flowtime_desc),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = secondaryInk,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp)
                                                .testTag("focus_flowtime_description")
                                        )
                                    }
                                }

                                // "What are you focusing on?" session name card (or active session card when locked)
                                Surface(
                                    shape = RoundedCornerShape(22.dp),
                                    color = cardSurface,
                                    border = BorderStroke(1.dp, cardBorderColor),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    if (!isLocked) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(16.dp),
                                            verticalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Text(
                                                text = stringResource(R.string.focus_what_focusing_on),
                                                style = MaterialTheme.typography.titleSmall.copy(
                                                    fontWeight = FontWeight.SemiBold
                                                ),
                                                color = secondaryInk
                                            )

                                            OutlinedTextField(
                                                value = sessionName,
                                                onValueChange = { raw ->
                                                    sessionName = raw.take(FocusSessionPolicy.MAX_SESSION_NAME_LENGTH)
                                                },
                                                placeholder = {
                                                    Text(
                                                        text = stringResource(R.string.focus_session_name_placeholder),
                                                        color = secondaryInk.copy(alpha = 0.72f)
                                                    )
                                                },
                                                leadingIcon = {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(34.dp)
                                                            .clip(RoundedCornerShape(10.dp))
                                                            .background(cs.primary.copy(alpha = 0.16f)),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Outlined.Timer,
                                                            contentDescription = null,
                                                            tint = cs.primary,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                },
                                                trailingIcon = {
                                                    if (sessionName.isNotEmpty()) {
                                                        IconButton(
                                                            onClick = { sessionName = "" },
                                                            modifier = Modifier.testTag("focus_clear_name_button")
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.Close,
                                                                contentDescription = stringResource(R.string.focus_clear_name),
                                                                tint = secondaryInk,
                                                                modifier = Modifier.size(18.dp)
                                                            )
                                                        }
                                                    }
                                                },
                                                singleLine = true,
                                                textStyle = MaterialTheme.typography.titleMedium.copy(
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = primaryInk
                                                ),
                                                keyboardOptions = KeyboardOptions(
                                                    capitalization = KeyboardCapitalization.Sentences,
                                                    imeAction = ImeAction.Done
                                                ),
                                                keyboardActions = KeyboardActions(
                                                    onDone = { focusManager.clearFocus() }
                                                ),
                                                shape = RoundedCornerShape(16.dp),
                                                colors = OutlinedTextFieldDefaults.colors(
                                                    focusedBorderColor = cs.primary,
                                                    unfocusedBorderColor = cardBorderColor,
                                                    focusedContainerColor = chipSurface.copy(alpha = 0.65f),
                                                    unfocusedContainerColor = chipSurface.copy(alpha = 0.45f),
                                                    focusedTextColor = primaryInk,
                                                    unfocusedTextColor = primaryInk
                                                ),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("focus_session_name_input")
                                            )
                                        }
                                    } else {
                                        val displaySessionName = sessionState.sessionName.ifBlank {
                                            stringResource(R.string.focus_default_session_name)
                                        }
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(18.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = displaySessionName,
                                                style = MaterialTheme.typography.titleLarge.copy(
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                color = primaryInk,
                                                textAlign = TextAlign.Center,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.testTag("focus_active_session_name")
                                            )
                                            Text(
                                                text = stringResource(
                                                    when {
                                                        isDisciplineSessionLocked -> R.string.focus_discipline_active_note
                                                        isFlowtimeActive -> R.string.focus_flowtime_lock_active_note
                                                        else -> R.string.focus_lock_active_note
                                                    }
                                                ),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = secondaryInk,
                                                textAlign = TextAlign.Center
                                            )
                                            AnimatedVisibility(
                                                visible = showDisciplineBackNotice && isDisciplineSessionLocked,
                                                enter = fadeIn() + expandVertically(),
                                                exit = fadeOut() + shrinkVertically()
                                            ) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = cs.errorContainer.copy(alpha = 0.85f),
                                                    modifier = Modifier
                                                        .padding(top = 6.dp)
                                                        .testTag("focus_discipline_back_notice")
                                                ) {
                                                    Text(
                                                        text = stringResource(R.string.focus_discipline_back_blocked),
                                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                        color = cs.onErrorContainer,
                                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))
                            }

                            // 3. Bottom pinned primary action button (unchanged position for Start session;
                            //    omitted while locked because Unlock-to-stop lives on the top-left bar)
                            if (!isLocked) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(
                                            top = 8.dp,
                                            bottom = ctaBottomSpacing
                                        )
                                ) {
                                    if (completed || isDueUnclaimed) {
                                        Button(
                                            onClick = {
                                                tickHaptic()
                                                onDismiss()
                                            },
                                            shape = CircleShape,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = cs.primary,
                                                contentColor = cs.onPrimary
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(58.dp)
                                                .testTag("focus_done_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = stringResource(R.string.focus_finish),
                                                style = MaterialTheme.typography.titleMedium.copy(
                                                    fontWeight = FontWeight.Bold
                                                )
                                            )
                                        }
                                    } else {
                                        val ctaLabel = if (activeMode == FocusMode.FLOWTIME) {
                                            stringResource(R.string.focus_start_flowtime_cta)
                                        } else {
                                            stringResource(
                                                R.string.focus_start_session_cta,
                                                formatFocusDurationLabel(selectedMinutes)
                                            )
                                        }
                                        Button(
                                            onClick = {
                                                tickHaptic()
                                                focusManager.clearFocus()
                                                val cleanName = FocusSessionPolicy.sanitizeSessionName(sessionName)
                                                if (activeMode == FocusMode.FLOWTIME) {
                                                    onStartFlowtime(cleanName)
                                                } else {
                                                    onStartSession(selectedMinutes, cleanName)
                                                }
                                            },
                                            shape = CircleShape,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = cs.primary,
                                                contentColor = cs.onPrimary
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(58.dp)
                                                .testTag("focus_start_session_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.PlayArrow,
                                                contentDescription = null,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = ctaLabel,
                                                style = MaterialTheme.typography.titleMedium.copy(
                                                    fontWeight = FontWeight.Bold
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Completion celebration overlay inside the full-screen Dialog window
                    ConfettiOverlay(
                        triggerKey = if (completed) confettiBurstCounter else 0,
                        effect = completionEffect,
                        reduceMotion = tokens.reduceMotion
                    )
                }

                // In-Dialog Options Bottom Sheet (Background & Timer style)
                FocusOptionsBottomSheet(
                    visible = showOptionsSheet,
                    activeTab = optionsTab,
                    onSelectTab = { tab ->
                        tickHaptic()
                        optionsTab = tab
                    },
                    selectedBackground = backgroundPreset,
                    customBackgroundPath = customBackgroundPath,
                    selectedTimerStyle = timerStyle,
                    defaultBgPreviewColor = dialBg,
                    onSelectBackground = { preset ->
                        tickHaptic()
                        onSelectBackgroundPreset(preset)
                    },
                    onPickCustomBackground = {
                        tickHaptic()
                        onPickCustomBackground()
                    },
                    onSelectTimerStyle = { style ->
                        tickHaptic()
                        onSelectTimerStyle(style)
                    },
                    onDismiss = { showOptionsSheet = false }
                )

                // Quote Edit Dialog
                if (showQuoteDialog) {
                    FocusQuoteEditDialog(
                        initialQuote = displayQuote,
                        onSave = { updated ->
                            onSaveFocusQuote(updated)
                        },
                        onDismiss = { showQuoteDialog = false }
                    )
                }

                // Exit Focus Confirmation Dialog before triggering device unlock-to-stop (non-Discipline)
                if (showExitConfirmDialog && isLocked && !isDisciplineSessionLocked) {
                    AlertDialog(
                        onDismissRequest = { showExitConfirmDialog = false },
                        text = {
                            Text(
                                text = stringResource(R.string.focus_exit_confirm_message),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    tickHaptic()
                                    showExitConfirmDialog = false
                                    onRequestRiskStop()
                                },
                                modifier = Modifier.testTag("focus_exit_confirm_stop")
                            ) {
                                Text(
                                    text = stringResource(R.string.focus_exit_confirm_stop),
                                    color = cs.error,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        },
                        dismissButton = {
                            TextButton(
                                onClick = {
                                    tickHaptic()
                                    showExitConfirmDialog = false
                                },
                                modifier = Modifier.testTag("focus_exit_confirm_no")
                            ) {
                                Text(text = stringResource(R.string.focus_exit_confirm_no))
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun FocusModeSwitcher(
    selectedMode: FocusMode,
    chipSurface: Color,
    borderColor: Color,
    secondaryInk: Color,
    onSelectMode: (FocusMode) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = chipSurface,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(
                FocusMode.TIMER to Pair(stringResource(R.string.focus_mode_timer), "focus_mode_timer"),
                FocusMode.FLOWTIME to Pair(stringResource(R.string.focus_mode_flowtime), "focus_mode_flowtime")
            ).forEach { (mode, meta) ->
                val selected = selectedMode == mode
                Surface(
                    onClick = { onSelectMode(mode) },
                    shape = CircleShape,
                    color = if (selected) cs.primary else Color.Transparent,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .testTag(meta.second)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = meta.first,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold
                            ),
                            color = if (selected) cs.onPrimary else secondaryInk,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FocusQuoteRow(
    quote: String,
    editable: Boolean,
    hasPhotoBackground: Boolean,
    primaryInk: Color,
    secondaryInk: Color,
    chipSurface: Color,
    borderColor: Color,
    onEditClick: () -> Unit
) {
    val quoteColor = if (hasPhotoBackground) Color.White.copy(alpha = 0.84f) else primaryInk.copy(alpha = 0.86f)
    if (editable) {
        Surface(
            shape = CircleShape,
            color = chipSurface.copy(alpha = if (hasPhotoBackground) 0.55f else 0.72f),
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier
                .heightIn(min = 44.dp)
                .clip(CircleShape)
                .clickable(onClick = onEditClick)
                .testTag("focus_quote_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "“$quote”",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontStyle = FontStyle.Italic,
                        fontWeight = FontWeight.Medium
                    ),
                    color = quoteColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = stringResource(R.string.focus_quote_edit_cd),
                    tint = secondaryInk,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    } else {
        Text(
            text = "“$quote”",
            style = MaterialTheme.typography.bodyLarge.copy(
                fontStyle = FontStyle.Italic,
                fontWeight = FontWeight.Medium
            ),
            color = quoteColor,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .testTag("focus_quote_display")
        )
    }
}

@Composable
private fun formatFocusDurationLabel(totalMinutes: Int): String {
    val safe = totalMinutes.coerceAtLeast(1)
    return if (safe < 60) {
        stringResource(R.string.focus_preset_min, safe)
    } else {
        formatDuration(safe)
    }
}
