package com.example.ui.screens.settings

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.HourglassBottom
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.CustomNotificationEntity
import com.example.domain.CustomNotificationPolicy
import com.example.domain.CustomNotificationType
import com.example.domain.NotificationRepeatMode
import com.example.domain.NotificationValidationError
import com.example.domain.NotificationValidationResult
import com.example.ui.components.CustomDurationPicker
import com.example.ui.components.MotionExpandableContainer
import com.example.ui.components.MotionSheetContent
import com.example.ui.components.formatDuration
import com.example.ui.components.motionButtonPress
import com.example.ui.theme.LocalIsleDesign
import java.util.Locale

data class CustomNotificationDraft(
    val id: Long = 0L,
    val title: String,
    val message: String,
    val type: CustomNotificationType,
    val hourOfDay: Int,
    val minute: Int,
    val repeatMode: NotificationRepeatMode,
    val weekdaysMask: Int,
    val thresholdMinutes: Int
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CustomNotificationEditorSheet(
    editing: CustomNotificationEntity?,
    weekStartsMonday: Boolean,
    onSave: (CustomNotificationDraft) -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val context = LocalContext.current
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }

    var type by remember(editing?.id) {
        mutableStateOf(
            editing?.let { CustomNotificationType.fromStored(it.type) }
                ?: CustomNotificationType.TIME_BASED
        )
    }
    var title by remember(editing?.id) { mutableStateOf(editing?.title.orEmpty()) }
    var message by remember(editing?.id) { mutableStateOf(editing?.message.orEmpty()) }
    var hourOfDay by remember(editing?.id) { mutableIntStateOf(editing?.hourOfDay ?: 9) }
    var minute by remember(editing?.id) { mutableIntStateOf(editing?.minute ?: 0) }
    var repeatMode by remember(editing?.id) {
        mutableStateOf(
            editing?.let { NotificationRepeatMode.fromStored(it.repeatMode) }
                ?: NotificationRepeatMode.DAILY
        )
    }
    var weekdaysMask by remember(editing?.id) {
        mutableIntStateOf(
            editing?.weekdaysMask?.takeIf { it != 0 }
                ?: (CustomNotificationPolicy.BIT_MONDAY or
                    CustomNotificationPolicy.BIT_TUESDAY or
                    CustomNotificationPolicy.BIT_WEDNESDAY or
                    CustomNotificationPolicy.BIT_THURSDAY or
                    CustomNotificationPolicy.BIT_FRIDAY)
        )
    }
    var thresholdMinutes by remember(editing?.id) {
        mutableIntStateOf(editing?.thresholdMinutes ?: 60)
    }
    var validationError by remember { mutableStateOf<NotificationValidationError?>(null) }

    val thresholdPresets = listOf(30, 60, 120, 180, 240)
    val orderedWeekdayBits = remember(weekStartsMonday) {
        CustomNotificationPolicy.orderedWeekdayBits(weekStartsMonday)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = cs.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        MotionSheetContent {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
                    .testTag("custom_notification_editor_sheet"),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
            Text(
                text = stringResource(
                    if (editing == null) R.string.custom_notifications_editor_create_title
                    else R.string.custom_notifications_editor_edit_title
                ),
                style = MaterialTheme.typography.titleLarge,
                color = cs.onSurface
            )

            // Type segmented toggle: Time-Based vs Screen-Time-Based
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.custom_notifications_type_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = cs.onSurfaceVariant
                )
                Surface(
                    shape = CircleShape,
                    color = cs.surfaceContainerLow,
                    border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TypeSegmentPill(
                            label = stringResource(R.string.custom_notifications_type_time),
                            icon = Icons.Outlined.Schedule,
                            selected = type == CustomNotificationType.TIME_BASED,
                            onClick = {
                                type = CustomNotificationType.TIME_BASED
                                validationError = null
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("editor_type_time")
                        )
                        TypeSegmentPill(
                            label = stringResource(R.string.custom_notifications_type_screen_time),
                            icon = Icons.Outlined.HourglassBottom,
                            selected = type == CustomNotificationType.SCREEN_TIME_BASED,
                            onClick = {
                                type = CustomNotificationType.SCREEN_TIME_BASED
                                validationError = null
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("editor_type_screen_time")
                        )
                    }
                }
            }

            // Title input
            OutlinedTextField(
                value = title,
                onValueChange = {
                    if (it.length <= CustomNotificationPolicy.MAX_TITLE_LENGTH) {
                        title = it
                        if (validationError == NotificationValidationError.EMPTY_TITLE) {
                            validationError = null
                        }
                    }
                },
                label = { Text(stringResource(R.string.custom_notifications_title_label)) },
                placeholder = { Text(stringResource(R.string.custom_notifications_title_placeholder)) },
                isError = validationError == NotificationValidationError.EMPTY_TITLE,
                supportingText = if (validationError == NotificationValidationError.EMPTY_TITLE) {
                    { Text(stringResource(R.string.custom_notifications_error_empty_title)) }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("editor_title_input")
            )

            // Message input
            OutlinedTextField(
                value = message,
                onValueChange = {
                    if (it.length <= CustomNotificationPolicy.MAX_MESSAGE_LENGTH) {
                        message = it
                        if (validationError == NotificationValidationError.EMPTY_MESSAGE) {
                            validationError = null
                        }
                    }
                },
                label = { Text(stringResource(R.string.custom_notifications_message_label)) },
                placeholder = { Text(stringResource(R.string.custom_notifications_message_placeholder)) },
                isError = validationError == NotificationValidationError.EMPTY_MESSAGE,
                supportingText = if (validationError == NotificationValidationError.EMPTY_MESSAGE) {
                    { Text(stringResource(R.string.custom_notifications_error_empty_message)) }
                } else null,
                singleLine = false,
                minLines = 2,
                maxLines = 3,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("editor_message_input")
            )

            // Type-specific trigger configuration with smooth crossfade
            AnimatedContent(
                targetState = type,
                transitionSpec = { tokens.motion.fadeScaleTransform() },
                label = "editor_type_trigger_section"
            ) { activeType ->
                if (activeType == CustomNotificationType.TIME_BASED) {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        TimePickerCard(
                            hourOfDay = hourOfDay,
                            minute = minute,
                            is24Hour = is24Hour,
                            onTimeChange = { h, m ->
                                hourOfDay = h
                                minute = m
                            }
                        )

                        // Repetition mode selector
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.custom_notifications_repeat_label),
                                style = MaterialTheme.typography.labelLarge,
                                color = cs.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                RepeatChip(
                                    label = stringResource(R.string.custom_notifications_repeat_once),
                                    selected = repeatMode == NotificationRepeatMode.ONCE,
                                    onClick = {
                                        repeatMode = NotificationRepeatMode.ONCE
                                        validationError = null
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("editor_repeat_once")
                                )
                                RepeatChip(
                                    label = stringResource(R.string.custom_notifications_repeat_daily),
                                    selected = repeatMode == NotificationRepeatMode.DAILY,
                                    onClick = {
                                        repeatMode = NotificationRepeatMode.DAILY
                                        validationError = null
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("editor_repeat_daily")
                                )
                                RepeatChip(
                                    label = stringResource(R.string.custom_notifications_repeat_weekdays),
                                    selected = repeatMode == NotificationRepeatMode.WEEKDAYS,
                                    onClick = {
                                        repeatMode = NotificationRepeatMode.WEEKDAYS
                                        validationError = null
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("editor_repeat_weekdays")
                                )
                            }
                        }

                        // Weekday pills when WEEKDAYS repetition is selected
                        MotionExpandableContainer(
                            expanded = repeatMode == NotificationRepeatMode.WEEKDAYS,
                            label = "editor_weekdays_expand"
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = stringResource(R.string.custom_notifications_select_days_label),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = cs.onSurfaceVariant
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    orderedWeekdayBits.forEach { bit ->
                                        val selected = CustomNotificationPolicy.isWeekdaySelected(weekdaysMask, bit)
                                        val letter = stringResource(weekdayLetterRes(bit))
                                        val fullShort = stringResource(weekdayShortRes(bit))
                                        val bgColor by animateColorAsState(
                                            targetValue = if (selected) cs.primary else cs.surfaceContainerHigh,
                                            animationSpec = tokens.motion.colorSpec,
                                            label = "weekday_bg_$bit"
                                        )
                                        val fgColor by animateColorAsState(
                                            targetValue = if (selected) cs.onPrimary else cs.onSurface,
                                            animationSpec = tokens.motion.colorSpec,
                                            label = "weekday_fg_$bit"
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(42.dp)
                                                .clip(CircleShape)
                                                .background(bgColor)
                                                .clickable {
                                                    weekdaysMask = CustomNotificationPolicy.toggleWeekdayBit(weekdaysMask, bit)
                                                    if (validationError == NotificationValidationError.NO_WEEKDAYS_SELECTED) {
                                                        validationError = null
                                                    }
                                                }
                                                .semantics { contentDescription = fullShort }
                                                .testTag("editor_weekday_$bit"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = letter,
                                                style = MaterialTheme.typography.labelLarge.copy(
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                color = fgColor
                                            )
                                        }
                                    }
                                }
                                if (validationError == NotificationValidationError.NO_WEEKDAYS_SELECTED) {
                                    Text(
                                        text = stringResource(R.string.custom_notifications_error_no_weekdays),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.error
                                    )
                                }
                            }
                        }
                    }
                } else {
                    // Screen-Time-Based threshold configuration
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.custom_notifications_threshold_label),
                                style = MaterialTheme.typography.labelLarge,
                                color = cs.onSurfaceVariant
                            )
                            Surface(
                                shape = CircleShape,
                                color = cs.primaryContainer
                            ) {
                                Text(
                                    text = formatDuration(thresholdMinutes),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = cs.primary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                )
                            }
                        }

                        Text(
                            text = stringResource(R.string.custom_notifications_threshold_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            thresholdPresets.forEach { preset ->
                                val selected = thresholdMinutes == preset
                                val chipBg by animateColorAsState(
                                    targetValue = if (selected) cs.primary else cs.surfaceContainer,
                                    animationSpec = tokens.motion.colorSpec,
                                    label = "threshold_preset_bg_$preset"
                                )
                                Surface(
                                    onClick = {
                                        thresholdMinutes = preset
                                        validationError = null
                                    },
                                    shape = CircleShape,
                                    color = chipBg,
                                    modifier = Modifier.testTag("editor_threshold_preset_$preset")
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
                            totalMinutes = thresholdMinutes,
                            minTotalMinutes = CustomNotificationPolicy.MIN_THRESHOLD_MINUTES,
                            maxTotalMinutes = CustomNotificationPolicy.MAX_THRESHOLD_MINUTES,
                            minuteStep = 1,
                            onTotalMinutesChange = {
                                thresholdMinutes = it
                                validationError = null
                            },
                            testTagPrefix = "editor_threshold_custom"
                        )

                        if (validationError == NotificationValidationError.INVALID_THRESHOLD) {
                            Text(
                                text = stringResource(R.string.custom_notifications_error_invalid_threshold),
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.error
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Save and Cancel actions
            val cancelInteraction = remember { MutableInteractionSource() }
            val saveInteraction = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    interactionSource = cancelInteraction,
                    shape = RoundedCornerShape(tokens.pillCornerRadius),
                    modifier = Modifier
                        .weight(1f)
                        .height(tokens.primaryButtonHeight)
                        .motionButtonPress(cancelInteraction)
                        .testTag("editor_cancel_button")
                ) {
                    Text(text = stringResource(R.string.action_cancel))
                }

                Button(
                    onClick = {
                        when (
                            val check = CustomNotificationPolicy.validate(
                                title = title,
                                message = message,
                                type = type,
                                repeatMode = repeatMode,
                                weekdaysMask = weekdaysMask,
                                thresholdMinutes = thresholdMinutes
                            )
                        ) {
                            NotificationValidationResult.Valid -> {
                                onSave(
                                    CustomNotificationDraft(
                                        id = editing?.id ?: 0L,
                                        title = CustomNotificationPolicy.sanitizeTitle(title),
                                        message = CustomNotificationPolicy.sanitizeMessage(message),
                                        type = type,
                                        hourOfDay = hourOfDay.coerceIn(0, 23),
                                        minute = minute.coerceIn(0, 59),
                                        repeatMode = repeatMode,
                                        weekdaysMask = weekdaysMask and CustomNotificationPolicy.ALL_WEEKDAYS_MASK,
                                        thresholdMinutes = thresholdMinutes.coerceIn(
                                            CustomNotificationPolicy.MIN_THRESHOLD_MINUTES,
                                            CustomNotificationPolicy.MAX_THRESHOLD_MINUTES
                                        )
                                    )
                                )
                            }
                            is NotificationValidationResult.Invalid -> {
                                validationError = check.error
                            }
                        }
                    },
                    interactionSource = saveInteraction,
                    shape = RoundedCornerShape(tokens.pillCornerRadius),
                    modifier = Modifier
                        .weight(1f)
                        .height(tokens.primaryButtonHeight)
                        .motionButtonPress(saveInteraction)
                        .testTag("editor_save_button")
                ) {
                    Text(text = stringResource(R.string.settings_profile_save))
                }
            }
        }
        }
    }
}

@Composable
private fun TypeSegmentPill(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val motion = LocalIsleDesign.current.motion
    val bg by animateColorAsState(
        targetValue = if (selected) cs.primary else cs.surfaceContainerLow,
        animationSpec = motion.colorSpec,
        label = "type_seg_bg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) cs.onPrimary else cs.onSurfaceVariant,
        animationSpec = motion.colorSpec,
        label = "type_seg_fg"
    )
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = bg,
        modifier = modifier.height(44.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = fg,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun RepeatChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) cs.primaryContainer else cs.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) cs.primary.copy(alpha = 0.45f) else cs.outlineVariant.copy(alpha = 0.6f)
        ),
        modifier = modifier.height(42.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) cs.primary else cs.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun TimePickerCard(
    hourOfDay: Int,
    minute: Int,
    is24Hour: Boolean,
    onTimeChange: (Int, Int) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val isPm = hourOfDay >= 12
    val displayHour = if (is24Hour) {
        String.format(Locale.getDefault(), "%02d", hourOfDay)
    } else {
        val h12 = when {
            hourOfDay == 0 -> 12
            hourOfDay > 12 -> hourOfDay - 12
            else -> hourOfDay
        }
        String.format(Locale.getDefault(), "%02d", h12)
    }
    val displayMinute = String.format(Locale.getDefault(), "%02d", minute)

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cs.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.custom_notifications_time_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = cs.onSurfaceVariant
                )
                Surface(
                    shape = CircleShape,
                    color = cs.primaryContainer
                ) {
                    Text(
                        text = CustomNotificationPolicy.formatClockTime(hourOfDay, minute, is24Hour),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = cs.primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Hour stepper column
                TimeStepperColumn(
                    label = stringResource(R.string.custom_notifications_hour_label),
                    valueText = displayHour,
                    onDecrease = {
                        val nextH = (hourOfDay + 23) % 24
                        onTimeChange(nextH, minute)
                    },
                    onIncrease = {
                        val nextH = (hourOfDay + 1) % 24
                        onTimeChange(nextH, minute)
                    },
                    decreaseCd = stringResource(R.string.pref_decrease_hours),
                    increaseCd = stringResource(R.string.pref_increase_hours),
                    testTagPrefix = "editor_time_hour",
                    modifier = Modifier.weight(1f)
                )

                Text(
                    text = ":",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = cs.onSurfaceVariant
                )

                // Minute stepper column
                TimeStepperColumn(
                    label = stringResource(R.string.custom_notifications_minute_label),
                    valueText = displayMinute,
                    onDecrease = {
                        val nextM = (minute + 59) % 60
                        onTimeChange(hourOfDay, nextM)
                    },
                    onIncrease = {
                        val nextM = (minute + 1) % 60
                        onTimeChange(hourOfDay, nextM)
                    },
                    decreaseCd = stringResource(R.string.pref_decrease_minutes),
                    increaseCd = stringResource(R.string.pref_increase_minutes),
                    testTagPrefix = "editor_time_minute",
                    modifier = Modifier.weight(1f)
                )

                // AM / PM toggle in 12-hour mode
                if (!is24Hour) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Surface(
                            onClick = {
                                if (isPm) onTimeChange(hourOfDay - 12, minute)
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = if (!isPm) cs.primary else cs.surfaceContainerHigh,
                            modifier = Modifier
                                .height(42.dp)
                                .testTag("editor_time_am")
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = stringResource(R.string.custom_notifications_am),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = if (!isPm) cs.onPrimary else cs.onSurface
                                )
                            }
                        }
                        Surface(
                            onClick = {
                                if (!isPm) onTimeChange(hourOfDay + 12, minute)
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = if (isPm) cs.primary else cs.surfaceContainerHigh,
                            modifier = Modifier
                                .height(42.dp)
                                .testTag("editor_time_pm")
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = stringResource(R.string.custom_notifications_pm),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = if (isPm) cs.onPrimary else cs.onSurface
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
private fun TimeStepperColumn(
    label: String,
    valueText: String,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    decreaseCd: String,
    increaseCd: String,
    testTagPrefix: String,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = cs.onSurfaceVariant
        )
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = cs.surface,
            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = valueText,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 26.sp
                ),
                color = cs.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(vertical = 10.dp)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilledTonalIconButton(
                onClick = onDecrease,
                shape = RoundedCornerShape(12.dp),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = cs.surfaceContainerHigh,
                    contentColor = cs.onSurface
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .testTag("${testTagPrefix}_minus")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Remove,
                    contentDescription = decreaseCd,
                    modifier = Modifier.size(18.dp)
                )
            }
            FilledTonalIconButton(
                onClick = onIncrease,
                shape = RoundedCornerShape(12.dp),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = cs.surfaceContainerHigh,
                    contentColor = cs.onSurface
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .testTag("${testTagPrefix}_plus")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = increaseCd,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

internal fun weekdayLetterRes(bit: Int): Int = when (bit) {
    CustomNotificationPolicy.BIT_MONDAY -> R.string.custom_notifications_day_mon_letter
    CustomNotificationPolicy.BIT_TUESDAY -> R.string.custom_notifications_day_tue_letter
    CustomNotificationPolicy.BIT_WEDNESDAY -> R.string.custom_notifications_day_wed_letter
    CustomNotificationPolicy.BIT_THURSDAY -> R.string.custom_notifications_day_thu_letter
    CustomNotificationPolicy.BIT_FRIDAY -> R.string.custom_notifications_day_fri_letter
    CustomNotificationPolicy.BIT_SATURDAY -> R.string.custom_notifications_day_sat_letter
    else -> R.string.custom_notifications_day_sun_letter
}

internal fun weekdayShortRes(bit: Int): Int = when (bit) {
    CustomNotificationPolicy.BIT_MONDAY -> R.string.custom_notifications_day_mon_short
    CustomNotificationPolicy.BIT_TUESDAY -> R.string.custom_notifications_day_tue_short
    CustomNotificationPolicy.BIT_WEDNESDAY -> R.string.custom_notifications_day_wed_short
    CustomNotificationPolicy.BIT_THURSDAY -> R.string.custom_notifications_day_thu_short
    CustomNotificationPolicy.BIT_FRIDAY -> R.string.custom_notifications_day_fri_short
    CustomNotificationPolicy.BIT_SATURDAY -> R.string.custom_notifications_day_sat_short
    else -> R.string.custom_notifications_day_sun_short
}
