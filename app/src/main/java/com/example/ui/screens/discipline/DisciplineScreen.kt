package com.example.ui.screens.discipline

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.FilterBAndW
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.QueryStats
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.IslePreferences
import com.example.domain.discipline.DisciplineEnforcementLevel
import com.example.domain.discipline.DisciplinePolicy
import com.example.domain.discipline.DisciplineUiState
import com.example.domain.discipline.GrayscaleStatus
import com.example.domain.discipline.GrayscaleVerification
import com.example.ui.components.CustomDurationPicker
import com.example.ui.components.ExpressCookieSwitch
import com.example.ui.components.MotionSheetContent
import com.example.ui.components.SettingsActionRow
import com.example.ui.components.SettingsGroupDivider
import com.example.ui.components.SettingsSectionCard
import com.example.ui.components.SettingsSectionLabel
import com.example.ui.components.SettingsSubpageHeader
import com.example.ui.components.formatDuration
import com.example.ui.components.motionButtonPress
import com.example.ui.components.motionStaggeredEntrance
import com.example.ui.theme.IsleCard
import com.example.ui.theme.LocalIsleDesign
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DisciplineScreen(
    disciplineState: DisciplineUiState,
    onBack: () -> Unit,
    onToggleDiscipline: (Boolean) -> Unit,
    onChangeDailyGoal: (Int) -> Unit = {},
    onRequestActivateObsession: () -> Unit,
    onDeactivateObsession: () -> Unit,
    onDismissObsessionFailure: () -> Unit,
    onDismissObsessionAutoDeactivated: () -> Unit,
    onOpenUsageSettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenColorCorrectionSettings: () -> Unit
) {
    BackHandler(onBack = onBack)

    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    var showEnableConfirmDialog by remember { mutableStateOf(false) }
    var showVacationBlockedDialog by remember { mutableStateOf(false) }
    var showDisableConfirmDialog by remember { mutableStateOf(false) }
    var showEnableBlockedDialog by remember { mutableStateOf(false) }
    var showDisableBlockedDialog by remember { mutableStateOf(false) }
    var showDailyLimitSheet by remember { mutableStateOf(false) }
    var screenEntered by remember { mutableStateOf(tokens.motion.reduceMotion) }
    LaunchedEffect(Unit) {
        screenEntered = true
    }

    val activePulseScale = if (!tokens.motion.reduceMotion && disciplineState.enforcementLevel == DisciplineEnforcementLevel.ACTIVE) {
        val pulseTransition = rememberInfiniteTransition(label = "discipline_active_pulse")
        pulseTransition.animateFloat(
            initialValue = 1f,
            targetValue = 1.12f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1600),
                repeatMode = RepeatMode.Reverse
            ),
            label = "discipline_lock_pulse"
        ).value
    } else {
        1f
    }

    val handleDisciplineToggle: (Boolean) -> Unit = { desired ->
        if (desired) {
            when {
                disciplineState.isVacationModeActive -> showVacationBlockedDialog = true
                !DisciplinePolicy.canEnableDiscipline(disciplineState.dailyLimitMinutes) -> showEnableBlockedDialog = true
                else -> showEnableConfirmDialog = true
            }
        } else {
            if (!disciplineState.canDisableDiscipline) {
                showDisableBlockedDialog = true
            } else {
                showDisableConfirmDialog = true
            }
        }
    }

    val resetTimeLabel = when (disciplineState.dayStartHour) {
        2 -> stringResource(R.string.pref_day_start_2am)
        4 -> stringResource(R.string.pref_day_start_4am)
        6 -> stringResource(R.string.pref_day_start_6am)
        else -> stringResource(R.string.pref_day_start_midnight)
    }

    val detectedPhoneLabel = disciplineState.detectedPhoneAppName.ifBlank {
        stringResource(R.string.discipline_phone_app_default_name)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("discipline_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = tokens.screenGutter, vertical = 8.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(tokens.cardSpacing)
        ) {
            SettingsSubpageHeader(
                title = stringResource(R.string.discipline_screen_title),
                subtitle = stringResource(R.string.discipline_screen_subtitle),
                onBack = onBack
            )

            // 1. Master Status Hero + Toggle
            IsleCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .motionStaggeredEntrance(index = 0, visible = screenEntered)
                    .animateContentSize(animationSpec = tokens.motion.spatialSizeSpring)
                    .testTag("discipline_status_hero_card"),
                shape = RoundedCornerShape(tokens.cardCornerRadius)
            ) {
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
                        val (badgeLabel, targetBadgeContainer, targetBadgeContent) = when (disciplineState.enforcementLevel) {
                            DisciplineEnforcementLevel.ACTIVE -> Triple(
                                stringResource(R.string.discipline_status_active),
                                cs.primaryContainer,
                                cs.onPrimaryContainer
                            )
                            DisciplineEnforcementLevel.PARTIAL_PERMISSIONS_MISSING -> Triple(
                                stringResource(R.string.discipline_status_permissions_needed),
                                cs.errorContainer,
                                cs.onErrorContainer
                            )
                            DisciplineEnforcementLevel.INACTIVE -> Triple(
                                stringResource(R.string.discipline_status_inactive),
                                cs.surfaceContainerHigh,
                                cs.onSurfaceVariant
                            )
                        }
                        val badgeContainer by animateColorAsState(
                            targetValue = targetBadgeContainer,
                            animationSpec = tokens.motion.colorSpec,
                            label = "discipline_badge_container"
                        )
                        val badgeContent by animateColorAsState(
                            targetValue = targetBadgeContent,
                            animationSpec = tokens.motion.colorSpec,
                            label = "discipline_badge_content"
                        )

                        Surface(
                            shape = CircleShape,
                            color = badgeContainer,
                            modifier = Modifier.testTag("discipline_status_badge")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = when (disciplineState.enforcementLevel) {
                                        DisciplineEnforcementLevel.ACTIVE -> Icons.Rounded.Lock
                                        DisciplineEnforcementLevel.PARTIAL_PERMISSIONS_MISSING -> Icons.Outlined.WarningAmber
                                        DisciplineEnforcementLevel.INACTIVE -> Icons.Outlined.Shield
                                    },
                                    contentDescription = null,
                                    tint = badgeContent,
                                    modifier = Modifier
                                        .size(15.dp)
                                        .graphicsLayer {
                                            scaleX = activePulseScale
                                            scaleY = activePulseScale
                                        }
                                )
                                Text(
                                    text = badgeLabel,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = badgeContent
                                )
                            }
                        }

                        ExpressCookieSwitch(
                            checked = disciplineState.disciplineEnabled,
                            onCheckedChange = handleDisciplineToggle,
                            testTag = "discipline_screen_master_switch"
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(R.string.discipline_mode_title),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = cs.onSurface
                        )
                        Text(
                            text = stringResource(R.string.discipline_mode_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onSurfaceVariant
                        )
                    }

                    if (disciplineState.disciplineEnabled) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (!disciplineState.canDisableDiscipline) {
                                cs.errorContainer.copy(alpha = 0.35f)
                            } else {
                                cs.primaryContainer.copy(alpha = 0.42f)
                            },
                            border = BorderStroke(
                                1.dp,
                                if (!disciplineState.canDisableDiscipline) {
                                    cs.error.copy(alpha = 0.35f)
                                } else {
                                    cs.primary.copy(alpha = 0.35f)
                                }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = if (!disciplineState.canDisableDiscipline) cs.error else cs.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (!disciplineState.canDisableDiscipline) {
                                        stringResource(
                                            R.string.discipline_turn_off_locked_banner,
                                            disciplineState.dailyUsagePercent
                                        )
                                    } else {
                                        stringResource(R.string.discipline_commitment_locked_note)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurface
                                )
                            }
                        }
                    }
                }
            }

            // 2. Permissions Check Card (shown whenever Discipline is ON and any permission/service is missing)
            AnimatedVisibility(
                visible = disciplineState.disciplineEnabled &&
                    disciplineState.enforcementLevel == DisciplineEnforcementLevel.PARTIAL_PERMISSIONS_MISSING,
                enter = tokens.motion.expandEnter(),
                exit = tokens.motion.collapseExit()
            ) {
                IsleCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("discipline_permissions_card"),
                    shape = RoundedCornerShape(tokens.cardCornerRadius)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(tokens.cardPadding),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WarningAmber,
                                contentDescription = null,
                                tint = cs.error,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = stringResource(R.string.discipline_permissions_title),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = cs.onSurface
                            )
                        }
                        Text(
                            text = stringResource(R.string.discipline_permissions_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )

                        PermissionStatusRow(
                            icon = Icons.Outlined.QueryStats,
                            label = stringResource(R.string.discipline_perm_usage_label),
                            statusText = if (disciplineState.hasUsagePermission) {
                                stringResource(R.string.discipline_perm_granted)
                            } else {
                                stringResource(R.string.discipline_perm_missing)
                            },
                            isHealthy = disciplineState.hasUsagePermission
                        )

                        PermissionStatusRow(
                            icon = Icons.Outlined.AccessibilityNew,
                            label = stringResource(R.string.discipline_perm_accessibility_label),
                            statusText = when {
                                disciplineState.hasAccessibilityPermission && disciplineState.isAccessibilityServiceConnected ->
                                    stringResource(R.string.discipline_perm_granted)
                                disciplineState.hasAccessibilityPermission ->
                                    stringResource(R.string.discipline_perm_reconnecting)
                                else ->
                                    stringResource(R.string.discipline_perm_missing)
                            },
                            isHealthy = disciplineState.hasAccessibilityPermission && disciplineState.isAccessibilityServiceConnected
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (!disciplineState.hasUsagePermission) {
                                val usageBtnInteraction = remember { MutableInteractionSource() }
                                Button(
                                    onClick = onOpenUsageSettings,
                                    interactionSource = usageBtnInteraction,
                                    shape = RoundedCornerShape(tokens.pillCornerRadius),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .motionButtonPress(usageBtnInteraction)
                                        .testTag("discipline_grant_usage_button")
                                ) {
                                    Text(
                                        text = stringResource(R.string.discipline_open_usage_settings),
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }
                            if (!disciplineState.hasAccessibilityPermission || !disciplineState.isAccessibilityServiceConnected) {
                                val accessibilityBtnInteraction = remember { MutableInteractionSource() }
                                Button(
                                    onClick = onOpenAccessibilitySettings,
                                    interactionSource = accessibilityBtnInteraction,
                                    shape = RoundedCornerShape(tokens.pillCornerRadius),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .motionButtonPress(accessibilityBtnInteraction)
                                        .testTag("discipline_grant_accessibility_button")
                                ) {
                                    Text(
                                        text = stringResource(R.string.discipline_open_accessibility_settings),
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. Uninterruptible Focus Sessions Card
            SettingsSectionLabel(
                text = stringResource(R.string.discipline_focus_section_title),
                modifier = Modifier.motionStaggeredEntrance(index = 1, visible = screenEntered)
            )

            IsleCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .motionStaggeredEntrance(index = 1, visible = screenEntered)
                    .testTag("discipline_focus_card"),
                shape = RoundedCornerShape(tokens.cardCornerRadius)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(tokens.cardPadding),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Timer,
                                contentDescription = null,
                                tint = cs.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = if (disciplineState.isFocusSessionActive) {
                                    stringResource(R.string.discipline_focus_active_status)
                                } else {
                                    stringResource(R.string.discipline_focus_idle_status)
                                },
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = cs.onSurface
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.discipline_focus_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                }
            }

            // 4. Strict Daily Screen-Time Enforcement Card
            SettingsSectionLabel(
                text = stringResource(R.string.discipline_daily_section_title),
                modifier = Modifier.motionStaggeredEntrance(index = 2, visible = screenEntered)
            )

            IsleCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .motionStaggeredEntrance(index = 2, visible = screenEntered)
                    .testTag("discipline_daily_limit_card"),
                shape = RoundedCornerShape(tokens.cardCornerRadius)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(tokens.cardPadding),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Schedule,
                                contentDescription = null,
                                tint = if (disciplineState.isDailyLimitEnforced) cs.error else cs.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(
                                    R.string.discipline_daily_usage_progress,
                                    formatDuration(disciplineState.todayMinutes),
                                    formatDuration(disciplineState.dailyLimitMinutes)
                                ),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = cs.onSurface
                            )
                        }

                        if (disciplineState.disciplineEnabled) {
                            Surface(
                                shape = CircleShape,
                                color = if (disciplineState.isDailyLimitEnforced) cs.errorContainer else cs.primaryContainer
                            ) {
                                Text(
                                    text = if (disciplineState.isDailyLimitEnforced) {
                                        stringResource(R.string.discipline_daily_enforced_badge)
                                    } else {
                                        stringResource(R.string.discipline_daily_monitoring_badge)
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (disciplineState.isDailyLimitEnforced) cs.onErrorContainer else cs.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    val progress = if (disciplineState.dailyLimitMinutes > 0) {
                        (disciplineState.todayMinutes.toFloat() / disciplineState.dailyLimitMinutes.toFloat())
                            .coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    val animatedProgress by animateFloatAsState(
                        targetValue = if (screenEntered) progress else 0f,
                        animationSpec = tokens.motion.mediumFloatTween,
                        label = "discipline_daily_progress"
                    )
                    val progressColor by animateColorAsState(
                        targetValue = if (disciplineState.isDailyLimitEnforced) cs.error else cs.primary,
                        animationSpec = tokens.motion.colorSpec,
                        label = "discipline_daily_progress_color"
                    )
                    LinearProgressIndicator(
                        progress = { animatedProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(CircleShape),
                        color = progressColor,
                        trackColor = cs.surfaceContainerHigh,
                        strokeCap = StrokeCap.Round
                    )

                    Text(
                        text = stringResource(
                            R.string.discipline_daily_reset_note,
                            resetTimeLabel,
                            detectedPhoneLabel
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )

                    val limitBtnInteraction = remember { MutableInteractionSource() }
                    OutlinedButton(
                        onClick = { showDailyLimitSheet = true },
                        interactionSource = limitBtnInteraction,
                        shape = RoundedCornerShape(tokens.pillCornerRadius),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .motionButtonPress(limitBtnInteraction)
                            .testTag("discipline_change_daily_limit_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(
                                R.string.discipline_change_daily_limit_cta,
                                formatDuration(disciplineState.dailyLimitMinutes)
                            ),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }

            // Auto-detected Phone app card (no user essential app selection)
            IsleCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .motionStaggeredEntrance(index = 3, visible = screenEntered)
                    .testTag("discipline_phone_app_card"),
                shape = RoundedCornerShape(tokens.cardCornerRadius)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(tokens.cardPadding),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Call,
                        contentDescription = null,
                        tint = cs.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.discipline_phone_app_title, detectedPhoneLabel),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = cs.onSurface
                        )
                        Text(
                            text = stringResource(R.string.discipline_phone_app_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                }
            }

            // 5. Nested Obsession Mode (ONLY shown here inside Discipline Status & Controls when Discipline Mode is enabled)
            AnimatedVisibility(
                visible = disciplineState.disciplineEnabled,
                enter = tokens.motion.expandEnter(),
                exit = tokens.motion.collapseExit()
            ) {
                Column(
                    modifier = Modifier
                        .motionStaggeredEntrance(index = 4, visible = screenEntered)
                        .animateContentSize(animationSpec = tokens.motion.spatialSizeSpring),
                    verticalArrangement = Arrangement.spacedBy(tokens.cardSpacing)
                ) {
                    SettingsSectionLabel(text = stringResource(R.string.obsession_mode_title))

                    SettingsSectionCard {
                        SettingsActionRow(
                            icon = Icons.Outlined.FilterBAndW,
                            title = stringResource(R.string.obsession_mode_label),
                            subtitle = stringResource(R.string.obsession_mode_desc),
                            onClick = {
                                if (disciplineState.obsessionEnabled) {
                                    onDeactivateObsession()
                                } else {
                                    onRequestActivateObsession()
                                }
                            },
                            trailing = {
                                ExpressCookieSwitch(
                                    checked = disciplineState.obsessionEnabled,
                                    onCheckedChange = { enable ->
                                        if (enable) {
                                            onRequestActivateObsession()
                                        } else {
                                            onDeactivateObsession()
                                        }
                                    },
                                    testTag = "switch_obsession_mode_dashboard"
                                )
                            },
                            modifier = Modifier.testTag("discipline_obsession_row")
                        )

                        if (disciplineState.obsessionEnabled) {
                            SettingsGroupDivider()
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                ObsessionStatusIndicators()
                                val prevStyle = disciplineState.previousDesignStyle
                                if (prevStyle != null) {
                                    Text(
                                        text = stringResource(
                                            R.string.obsession_previous_style_note,
                                            stringResource(prevStyle.labelRes)
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    if (disciplineState.obsessionDeactivatedByGrayscale && !disciplineState.obsessionEnabled) {
                        ObsessionAutoDeactivatedBanner(
                            onDismiss = onDismissObsessionAutoDeactivated
                        )
                    }

                    val failure = disciplineState.lastObsessionFailure
                    if (failure != null && !disciplineState.obsessionEnabled) {
                        ObsessionGrayscaleGuidanceCard(
                            verification = failure,
                            onOpenColorCorrectionSettings = onOpenColorCorrectionSettings,
                            onVerifyAndActivate = onRequestActivateObsession,
                            onDismiss = onDismissObsessionFailure
                        )
                    }
                }
            }

            // 6. Honest Android System Limitations Note
            IsleCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .motionStaggeredEntrance(index = 5, visible = screenEntered),
                shape = RoundedCornerShape(tokens.cardCornerRadius)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(tokens.cardPadding),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = cs.onSurfaceVariant,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(18.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(R.string.obsession_limitations_title),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = cs.onSurface
                        )
                        Text(
                            text = stringResource(R.string.obsession_limitations_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (showDailyLimitSheet) {
        val maxAllowedGoal = DisciplinePolicy.MAX_DISCIPLINE_DAILY_LIMIT_MINUTES
        var draftLimitMinutes by remember(disciplineState.dailyLimitMinutes) {
            mutableIntStateOf(
                disciplineState.dailyLimitMinutes.coerceIn(
                    IslePreferences.MIN_DAILY_LIMIT_MINUTES,
                    maxAllowedGoal
                )
            )
        }
        val limitPresets = listOf(60, 120, 180, 240)
        ModalBottomSheet(
            onDismissRequest = { showDailyLimitSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = cs.surface,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            MotionSheetContent {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 28.dp)
                        .navigationBarsPadding(),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.settings_daily_goal),
                            style = MaterialTheme.typography.titleLarge,
                            color = cs.onSurface
                        )
                        Surface(
                            shape = CircleShape,
                            color = cs.primaryContainer
                        ) {
                            Text(
                                text = formatDuration(draftLimitMinutes),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = cs.primary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.pref_discipline_daily_limit_max),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.primary
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        limitPresets.forEach { preset ->
                            val selected = draftLimitMinutes == preset
                            Surface(
                                onClick = { draftLimitMinutes = preset },
                                shape = CircleShape,
                                color = if (selected) cs.primary else cs.surfaceContainer,
                                modifier = Modifier.testTag("discipline_limit_preset_$preset")
                            ) {
                                Text(
                                    text = formatDuration(preset),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (selected) cs.onPrimary else cs.onSurface,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                                )
                            }
                        }
                    }

                    CustomDurationPicker(
                        totalMinutes = draftLimitMinutes,
                        minTotalMinutes = IslePreferences.MIN_DAILY_LIMIT_MINUTES,
                        maxTotalMinutes = maxAllowedGoal,
                        minuteStep = 15,
                        onTotalMinutesChange = { draftLimitMinutes = it.coerceAtMost(maxAllowedGoal) },
                        testTagPrefix = "discipline_daily_limit_custom"
                    )

                    Slider(
                        value = draftLimitMinutes.toFloat().coerceIn(15f, maxAllowedGoal.toFloat()),
                        onValueChange = { raw ->
                            val stepped = ((raw / 15f).roundToInt() * 15).coerceIn(
                                IslePreferences.MIN_DAILY_LIMIT_MINUTES,
                                maxAllowedGoal
                            )
                            draftLimitMinutes = stepped
                        },
                        valueRange = 15f..maxAllowedGoal.toFloat(),
                        modifier = Modifier.testTag("discipline_goal_slider")
                    )

                    val saveLimitInteraction = remember { MutableInteractionSource() }
                    Button(
                        onClick = {
                            onChangeDailyGoal(draftLimitMinutes.coerceAtMost(maxAllowedGoal))
                            showDailyLimitSheet = false
                        },
                        interactionSource = saveLimitInteraction,
                        shape = RoundedCornerShape(tokens.pillCornerRadius),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(tokens.primaryButtonHeight)
                            .motionButtonPress(saveLimitInteraction)
                            .testTag("discipline_daily_limit_save")
                    ) {
                        Text(stringResource(R.string.settings_profile_save))
                    }
                }
            }
        }
    }

    if (showVacationBlockedDialog) {
        DisciplineVacationBlockedDialog(
            onDismiss = { showVacationBlockedDialog = false }
        )
    }

    if (showEnableBlockedDialog) {
        DisciplineEnableBlockedDialog(
            currentLimitMinutes = disciplineState.dailyLimitMinutes,
            onDismiss = { showEnableBlockedDialog = false }
        )
    }

    if (showEnableConfirmDialog) {
        DisciplineEnableConfirmDialog(
            onConfirm = {
                showEnableConfirmDialog = false
                onToggleDiscipline(true)
            },
            onDismiss = { showEnableConfirmDialog = false }
        )
    }

    if (showDisableBlockedDialog) {
        DisciplineDisableBlockedDialog(
            usedPercent = disciplineState.dailyUsagePercent,
            onDismiss = { showDisableBlockedDialog = false }
        )
    }

    if (showDisableConfirmDialog) {
        DisciplineDisableConfirmDialog(
            onConfirm = {
                showDisableConfirmDialog = false
                onToggleDiscipline(false)
            },
            onDismiss = { showDisableConfirmDialog = false }
        )
    }
}

@Composable
private fun PermissionStatusRow(
    icon: ImageVector,
    label: String,
    statusText: String,
    isHealthy: Boolean
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isHealthy) cs.primary else cs.error,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = cs.onSurface,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = statusText,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (isHealthy) cs.primary else cs.error
        )
    }
}

/**
 * Shared visual status indicators for active Obsession Mode:
 * - Minimal Style: LOCKED
 * - System Grayscale: ACTIVE
 * - Obsession Status: ACTIVE
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ObsessionStatusIndicators(modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .testTag("obsession_status_indicators"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ObsessionStatusPill(
            icon = Icons.Outlined.Lock,
            label = stringResource(R.string.obsession_indicator_style_locked),
            containerColor = cs.primaryContainer,
            contentColor = cs.onPrimaryContainer,
            testTag = "obsession_indicator_minimal_locked"
        )
        ObsessionStatusPill(
            icon = Icons.Outlined.FilterBAndW,
            label = stringResource(R.string.obsession_indicator_grayscale_active),
            containerColor = cs.secondaryContainer,
            contentColor = cs.onSecondaryContainer,
            testTag = "obsession_indicator_grayscale_active"
        )
        ObsessionStatusPill(
            icon = Icons.Outlined.CheckCircle,
            label = stringResource(R.string.obsession_indicator_status_active),
            containerColor = cs.primary.copy(alpha = 0.14f),
            contentColor = cs.primary,
            testTag = "obsession_indicator_status_active"
        )
    }
}

@Composable
private fun ObsessionStatusPill(
    icon: ImageVector,
    label: String,
    containerColor: Color,
    contentColor: Color,
    testTag: String
) {
    Surface(
        shape = CircleShape,
        color = containerColor,
        modifier = Modifier.testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = contentColor
            )
        }
    }
}

/**
 * Shared guided card shown when Obsession Mode activation fails grayscale verification.
 */
@Composable
fun ObsessionGrayscaleGuidanceCard(
    verification: GrayscaleVerification,
    onOpenColorCorrectionSettings: () -> Unit,
    onVerifyAndActivate: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val bodyRes = when (verification.status) {
        GrayscaleStatus.WRONG_CORRECTION_MODE -> R.string.obsession_grayscale_wrong_mode_body
        GrayscaleStatus.UNAVAILABLE -> R.string.obsession_grayscale_unavailable_body
        else -> R.string.obsession_grayscale_disabled_body
    }

    Surface(
        shape = RoundedCornerShape(tokens.cardCornerRadius),
        color = cs.errorContainer.copy(alpha = 0.38f),
        border = BorderStroke(1.dp, cs.error.copy(alpha = 0.45f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("obsession_grayscale_guidance_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.WarningAmber,
                        contentDescription = null,
                        tint = cs.error,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.obsession_grayscale_required_title),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = cs.onSurface
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("obsession_guidance_dismiss")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.day_detail_close),
                        tint = cs.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Text(
                text = stringResource(bodyRes),
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurface
            )

            Text(
                text = stringResource(R.string.obsession_grayscale_oem_note),
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onOpenColorCorrectionSettings,
                    shape = RoundedCornerShape(tokens.pillCornerRadius),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("obsession_open_grayscale_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.obsession_open_grayscale_settings),
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                OutlinedButton(
                    onClick = onVerifyAndActivate,
                    shape = RoundedCornerShape(tokens.pillCornerRadius),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("obsession_verify_activate_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.obsession_verify_and_activate),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

/**
 * Shared notice displayed when Obsession Mode was automatically deactivated because
 * Android's system-wide Grayscale setting was turned off or changed.
 */
@Composable
fun ObsessionAutoDeactivatedBanner(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current

    Surface(
        shape = RoundedCornerShape(tokens.cardCornerRadius),
        color = cs.surfaceContainerHigh,
        border = BorderStroke(1.dp, cs.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("obsession_auto_deactivated_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = cs.primary,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(18.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = stringResource(R.string.obsession_deactivated_notice_title),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = cs.onSurface
                )
                Text(
                    text = stringResource(R.string.obsession_deactivated_notice_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("obsession_auto_deactivated_dismiss")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.day_detail_close),
                    tint = cs.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

/**
 * Confirmation dialog shown before turning Discipline Mode ON.
 */
@Composable
fun DisciplineEnableConfirmDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = stringResource(R.string.discipline_mode_title))
        },
        text = {
            Text(text = stringResource(R.string.discipline_enable_confirm_body))
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = Modifier.testTag("discipline_enable_confirm_yes_button")
            ) {
                Text(
                    text = stringResource(R.string.action_yes),
                    color = cs.primary,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("discipline_enable_confirm_no_button")
            ) {
                Text(text = stringResource(R.string.action_no))
            }
        }
    )
}

/**
 * Dialog shown when the user tries to enable Discipline Mode while Vacation Mode is active.
 */
@Composable
fun DisciplineVacationBlockedDialog(
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = stringResource(R.string.discipline_vacation_blocked_title))
        },
        text = {
            Text(text = stringResource(R.string.discipline_vacation_blocked_body))
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("discipline_vacation_blocked_ok_button")
            ) {
                Text(text = stringResource(R.string.action_ok))
            }
        }
    )
}

/**
 * Dialog shown when the user tries to enable Discipline Mode with a daily screen-time limit > 4 hours.
 */
@Composable
fun DisciplineEnableBlockedDialog(
    currentLimitMinutes: Int,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = stringResource(R.string.discipline_enable_blocked_title))
        },
        text = {
            Text(
                text = stringResource(
                    R.string.discipline_enable_blocked_body,
                    formatDuration(currentLimitMinutes)
                )
            )
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("discipline_enable_blocked_ok_button")
            ) {
                Text(text = stringResource(R.string.action_ok))
            }
        }
    )
}

/**
 * Dialog shown when the user tries to turn off Discipline Mode while screen-time usage is >= 50%.
 */
@Composable
fun DisciplineDisableBlockedDialog(
    usedPercent: Int,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = stringResource(R.string.discipline_disable_blocked_title))
        },
        text = {
            Text(
                text = stringResource(
                    R.string.discipline_disable_blocked_body,
                    usedPercent
                )
            )
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("discipline_disable_blocked_ok_button")
            ) {
                Text(text = stringResource(R.string.action_ok))
            }
        }
    )
}

/**
 * Mandatory warning dialog shown whenever the user attempts to leave Discipline Mode.
 * Clearly warns that all Discipline Mode records will be permanently removed.
 */
@Composable
fun DisciplineDisableConfirmDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = stringResource(R.string.discipline_disable_confirm_title))
        },
        text = {
            Text(text = stringResource(R.string.discipline_disable_confirm_body))
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = Modifier.testTag("discipline_disable_confirm_button")
            ) {
                Text(
                    text = stringResource(R.string.discipline_disable_confirm_cta),
                    color = cs.error,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("discipline_disable_cancel_button")
            ) {
                Text(text = stringResource(R.string.action_cancel))
            }
        }
    )
}
