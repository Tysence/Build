package com.example.ui.screens.focused

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.domain.focused.FocusedContentCategory
import com.example.domain.focused.FocusedContentSettings
import com.example.ui.components.CustomDurationPicker
import com.example.ui.components.premiumSelectionScale
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material.icons.rounded.SyncProblem
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.focused.FocusedContentEnvironment
import com.example.domain.focused.FocusedContentStatus
import com.example.domain.focused.PlatformInstallInfo
import com.example.ui.theme.IsleCard
import com.example.ui.theme.LocalIsleDesign

@Composable
fun FocusedStatusBadge(
    status: FocusedContentStatus,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val motion = LocalIsleDesign.current.motion
    val (targetBg, targetFg, icon, labelRes) = when (status) {
        FocusedContentStatus.ACTIVE -> Quad(
            cs.primaryContainer,
            cs.onPrimaryContainer,
            Icons.Rounded.CheckCircle,
            R.string.focused_status_active
        )
        FocusedContentStatus.INACTIVE -> Quad(
            cs.surfaceContainerHighest,
            cs.onSurfaceVariant,
            Icons.Rounded.PauseCircleOutline,
            R.string.focused_status_inactive
        )
        FocusedContentStatus.PERMISSION_REQUIRED -> Quad(
            cs.errorContainer,
            cs.onErrorContainer,
            Icons.Rounded.WarningAmber,
            R.string.focused_status_permission_required
        )
        FocusedContentStatus.UNSUPPORTED -> Quad(
            cs.surfaceContainerHigh,
            cs.onSurfaceVariant,
            Icons.Rounded.Block,
            R.string.focused_status_unsupported
        )
        FocusedContentStatus.SERVICE_UNAVAILABLE -> Quad(
            cs.tertiaryContainer,
            cs.onTertiaryContainer,
            Icons.Rounded.SyncProblem,
            R.string.focused_status_service_unavailable
        )
    }
    val bg by animateColorAsState(
        targetValue = targetBg,
        animationSpec = motion.colorSpec,
        label = "focused_badge_bg"
    )
    val fg by animateColorAsState(
        targetValue = targetFg,
        animationSpec = motion.colorSpec,
        label = "focused_badge_fg"
    )

    Surface(
        shape = CircleShape,
        color = bg,
        tonalElevation = 0.dp,
        modifier = modifier
            .animateContentSize(animationSpec = motion.spatialSizeSpring)
            .testTag("focused_status_badge_${status.name.lowercase()}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = stringResource(labelRes),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun FocusedPermissionStatusCard(
    environment: FocusedContentEnvironment,
    onRequestEnableAccessibility: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val status = when {
        !environment.isAccessibilityEnabledInSettings -> FocusedContentStatus.PERMISSION_REQUIRED
        !environment.isAccessibilityServiceConnected -> FocusedContentStatus.SERVICE_UNAVAILABLE
        else -> FocusedContentStatus.ACTIVE
    }
    val description = when (status) {
        FocusedContentStatus.ACTIVE -> stringResource(R.string.focused_permission_granted_desc)
        FocusedContentStatus.SERVICE_UNAVAILABLE -> stringResource(R.string.focused_permission_reconnecting_desc)
        else -> stringResource(R.string.focused_permission_missing_desc)
    }
    val containerColor = when (status) {
        FocusedContentStatus.PERMISSION_REQUIRED -> cs.errorContainer.copy(alpha = 0.28f)
        FocusedContentStatus.SERVICE_UNAVAILABLE -> cs.tertiaryContainer.copy(alpha = 0.28f)
        else -> cs.surfaceContainerLow
    }

    IsleCard(
        containerColor = containerColor,
        modifier = modifier
            .fillMaxWidth()
            .testTag("focused_permission_card")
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
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(
                                if (status == FocusedContentStatus.PERMISSION_REQUIRED) {
                                    cs.errorContainer
                                } else {
                                    cs.primaryContainer
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AccessibilityNew,
                            contentDescription = null,
                            tint = if (status == FocusedContentStatus.PERMISSION_REQUIRED) {
                                cs.onErrorContainer
                            } else {
                                cs.onPrimaryContainer
                            },
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Text(
                        text = stringResource(R.string.focused_permission_card_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = cs.onSurface
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                FocusedStatusBadge(status = status)
            }

            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant
            )

            if (status != FocusedContentStatus.ACTIVE) {
                Button(
                    onClick = onRequestEnableAccessibility,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("focused_permission_enable_button")
                ) {
                    Text(
                        text = stringResource(
                            if (status == FocusedContentStatus.PERMISSION_REQUIRED) {
                                R.string.focused_permission_action_enable
                            } else {
                                R.string.focused_permission_action_settings
                            }
                        )
                    )
                }
            } else {
                OutlinedButton(
                    onClick = onRequestEnableAccessibility,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("focused_permission_settings_button")
                ) {
                    Text(text = stringResource(R.string.focused_permission_action_settings))
                }
            }
        }
    }
}

@Composable
fun FocusedAccessibilityExplanationDialog(
    onDismiss: () -> Unit,
    onContinueToSettings: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.AccessibilityNew,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = stringResource(R.string.focused_permission_dialog_title),
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Text(
                text = stringResource(R.string.focused_permission_dialog_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(
                onClick = onContinueToSettings,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("focused_permission_dialog_confirm")
            ) {
                Text(text = stringResource(R.string.focused_permission_dialog_continue))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("focused_permission_dialog_cancel")
            ) {
                Text(text = stringResource(R.string.focused_permission_dialog_cancel))
            }
        }
    )
}

@Composable
fun FocusedLimitationNoticeCard(
    title: String,
    body: String,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.55f)),
        tonalElevation = 0.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = cs.onSurfaceVariant,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(18.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = cs.onSurface
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun FocusedInstallStatusLabel(
    info: PlatformInstallInfo,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val text = when {
        !info.isInstalled -> stringResource(R.string.focused_app_not_installed)
        info.versionName.isNotBlank() -> stringResource(R.string.focused_app_installed_version, info.versionName)
        else -> stringResource(R.string.focused_app_installed_plain)
    }
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = if (info.isInstalled) cs.primary else cs.onSurfaceVariant,
        modifier = modifier
    )
}

@Composable
fun FocusedTimerCountdownPill(
    category: FocusedContentCategory,
    enabled: Boolean,
    timerMinutes: Int,
    endAtMs: Long,
    nowWallMs: Long,
    timerExhausted: Boolean = false,
    remainingMs: Long = 0L,
    timerDateIso: String = "",
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val safeMinutes = FocusedContentSettings.clampTimerMinutes(timerMinutes)
    val budgetMs = safeMinutes * 60_000L
    val isResetDueForDay = timerDateIso.isNotBlank() &&
        timerDateIso != FocusedContentSettings.localDateIsoAt(nowWallMs)
    val effectiveEndAtMs = if (isResetDueForDay) 0L else endAtMs
    val effectiveRemainingMs = if (isResetDueForDay) 0L else remainingMs
    val effectiveExhausted = if (isResetDueForDay) false else timerExhausted
    val isExhausted = enabled && safeMinutes > 0 && (effectiveExhausted || effectiveEndAtMs in 1L..nowWallMs)
    val isCountingDown = enabled && safeMinutes > 0 && !isExhausted && effectiveEndAtMs > nowWallMs
    val isPaused = enabled && safeMinutes > 0 && !isExhausted && !isCountingDown && effectiveRemainingMs in 1L until budgetMs
    if (!isCountingDown && !isPaused && !isExhausted && safeMinutes <= 0) return

    val label = when {
        isCountingDown -> stringResource(
            R.string.focused_timer_remaining_pill,
            FocusedContentSettings.formatCountdown(effectiveEndAtMs - nowWallMs)
        )
        isPaused -> stringResource(
            R.string.focused_timer_paused_pill,
            FocusedContentSettings.formatCountdown(effectiveRemainingMs)
        )
        isExhausted -> stringResource(R.string.focused_timer_exhausted_pill)
        else -> stringResource(
            R.string.focused_timer_configured_pill,
            FocusedContentSettings.formatDurationShort(safeMinutes)
        )
    }

    val motion = LocalIsleDesign.current.motion
    val bg by animateColorAsState(
        targetValue = when {
            isCountingDown -> cs.secondaryContainer
            isPaused -> cs.tertiaryContainer
            isExhausted -> cs.primaryContainer
            else -> cs.surfaceContainerHigh
        },
        animationSpec = motion.colorSpec,
        label = "focused_timer_pill_bg"
    )
    val fg by animateColorAsState(
        targetValue = when {
            isCountingDown -> cs.onSecondaryContainer
            isPaused -> cs.onTertiaryContainer
            isExhausted -> cs.onPrimaryContainer
            else -> cs.onSurfaceVariant
        },
        animationSpec = motion.colorSpec,
        label = "focused_timer_pill_fg"
    )

    Surface(
        shape = CircleShape,
        color = bg,
        tonalElevation = 0.dp,
        modifier = modifier
            .animateContentSize(animationSpec = motion.spatialSizeSpring)
            .testTag("focused_timer_pill_${category.name.lowercase()}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = if (isPaused) Icons.Rounded.PauseCircleOutline else Icons.Rounded.Timer,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FocusedCategoryTimerCard(
    category: FocusedContentCategory,
    enabled: Boolean,
    timerMinutes: Int,
    endAtMs: Long,
    nowWallMs: Long,
    onSelectTimerMinutes: (Int) -> Unit,
    timerExhausted: Boolean = false,
    remainingMs: Long = 0L,
    timerDateIso: String = "",
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val safeMinutes = FocusedContentSettings.clampTimerMinutes(timerMinutes)
    val budgetMs = safeMinutes * 60_000L
    val isResetDueForDay = timerDateIso.isNotBlank() &&
        timerDateIso != FocusedContentSettings.localDateIsoAt(nowWallMs)
    val effectiveEndAtMs = if (isResetDueForDay) 0L else endAtMs
    val effectiveRemainingMs = if (isResetDueForDay) 0L else remainingMs
    val effectiveExhausted = if (isResetDueForDay) false else timerExhausted
    val isExhausted = enabled && safeMinutes > 0 && (effectiveExhausted || effectiveEndAtMs in 1L..nowWallMs)
    val isCountingDown = enabled && safeMinutes > 0 && !isExhausted && effectiveEndAtMs > nowWallMs
    val isPaused = enabled && safeMinutes > 0 && !isExhausted && !isCountingDown && effectiveRemainingMs in 1L until budgetMs
    val isArmed = enabled && safeMinutes > 0 && !isExhausted && !isCountingDown && !isPaused
    val tagPrefix = "focused_timer_${category.name.lowercase()}"

    var showCustomPicker by remember(category) {
        mutableStateOf(safeMinutes > 0 && safeMinutes !in FocusedContentSettings.TIMER_PRESET_MINUTES)
    }

    val caption = when {
        isCountingDown -> stringResource(R.string.focused_timer_active_caption)
        isPaused -> stringResource(
            R.string.focused_timer_paused_caption,
            FocusedContentSettings.formatCountdown(effectiveRemainingMs)
        )
        isExhausted -> stringResource(R.string.focused_timer_exhausted_caption)
        isArmed -> stringResource(R.string.focused_timer_armed_caption)
        safeMinutes > 0 -> stringResource(R.string.focused_timer_idle_caption)
        else -> stringResource(R.string.focused_timer_manual_caption)
    }

    val motion = LocalIsleDesign.current.motion

    IsleCard(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = motion.spatialSizeSpring)
            .testTag("${tagPrefix}_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isCountingDown -> cs.secondaryContainer
                                    isPaused -> cs.tertiaryContainer
                                    isExhausted -> cs.primaryContainer
                                    else -> cs.surfaceContainerHigh
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isPaused) Icons.Rounded.PauseCircleOutline else Icons.Rounded.Timer,
                            contentDescription = null,
                            tint = when {
                                isCountingDown -> cs.onSecondaryContainer
                                isPaused -> cs.onTertiaryContainer
                                isExhausted -> cs.onPrimaryContainer
                                else -> cs.onSurfaceVariant
                            },
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.focused_timer_card_title),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = cs.onSurface
                        )
                        Text(
                            text = stringResource(R.string.focused_timer_card_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                }
                if (isCountingDown || isPaused || isExhausted || safeMinutes > 0) {
                    Spacer(modifier = Modifier.width(8.dp))
                    FocusedTimerCountdownPill(
                        category = category,
                        enabled = enabled,
                        timerMinutes = safeMinutes,
                        endAtMs = effectiveEndAtMs,
                        nowWallMs = nowWallMs,
                        timerExhausted = effectiveExhausted,
                        remainingMs = effectiveRemainingMs,
                        timerDateIso = timerDateIso
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                FocusedContentSettings.TIMER_PRESET_MINUTES.forEach { presetMins ->
                    val selected = safeMinutes == presetMins
                    val presetLabel = if (presetMins == 0) {
                        stringResource(R.string.focused_timer_off_label)
                    } else {
                        FocusedContentSettings.formatDurationShort(presetMins)
                    }
                    FilterChip(
                        selected = selected,
                        onClick = {
                            onSelectTimerMinutes(presetMins)
                            if (presetMins == 0) {
                                showCustomPicker = false
                            }
                        },
                        label = {
                            Text(
                                text = presetLabel,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                )
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = cs.primaryContainer,
                            selectedLabelColor = cs.onPrimaryContainer
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .premiumSelectionScale(selected = selected, selectedScale = 1.03f)
                            .testTag("${tagPrefix}_preset_${presetMins}")
                    )
                }
            }

            OutlinedButton(
                onClick = { showCustomPicker = !showCustomPicker },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("${tagPrefix}_custom_toggle")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(
                        if (showCustomPicker) {
                            R.string.focused_timer_custom_hide_cta
                        } else {
                            R.string.focused_timer_custom_cta
                        }
                    )
                )
            }

            AnimatedVisibility(
                visible = showCustomPicker,
                enter = motion.expandEnter(),
                exit = motion.collapseExit()
            ) {
                CustomDurationPicker(
                    totalMinutes = safeMinutes,
                    minTotalMinutes = 0,
                    maxTotalMinutes = FocusedContentSettings.MAX_CATEGORY_TIMER_MINUTES,
                    minuteStep = 5,
                    onTotalMinutesChange = { mins ->
                        onSelectTimerMinutes(FocusedContentSettings.clampTimerMinutes(mins))
                    },
                    testTagPrefix = "${tagPrefix}_custom_picker"
                )
            }

            Text(
                text = caption,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant
            )
        }
    }
}

private data class Quad<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D
)
