package com.example.ui.screens.settings

import android.Manifest
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.HourglassBottom
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.local.CustomNotificationEntity
import com.example.domain.CustomNotificationPolicy
import com.example.domain.CustomNotificationType
import com.example.domain.NotificationRepeatMode
import com.example.notifications.CustomNotificationDisplayer
import com.example.ui.IsleUiState
import com.example.ui.components.ExpressCookieSwitch
import com.example.ui.components.SettingsSubpageHeader
import com.example.ui.components.formatDuration
import com.example.ui.components.motionButtonPress
import com.example.ui.components.premiumClickable
import com.example.ui.theme.IsleCard
import com.example.ui.theme.LocalIsleDesign

@Composable
fun CustomNotificationsSubpage(
    state: IsleUiState,
    onBack: () -> Unit,
    onOpenUsageSettings: () -> Unit,
    onSaveNotification: (CustomNotificationDraft) -> Unit,
    onToggleNotificationEnabled: (Long, Boolean) -> Unit,
    onDeleteNotification: (Long) -> Unit
) {
    BackHandler(onBack = onBack)

    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }

    var notificationsAllowed by remember {
        mutableStateOf(CustomNotificationDisplayer.areNotificationsEnabled(context))
    }
    var hasRuntimePermission by remember {
        mutableStateOf(CustomNotificationDisplayer.hasNotificationPermission(context))
    }
    var hasPromptedOnce by remember { mutableStateOf(false) }

    var isEditorOpen by remember { mutableStateOf(false) }
    var editingEntity by remember { mutableStateOf<CustomNotificationEntity?>(null) }
    var pendingDeleteEntity by remember { mutableStateOf<CustomNotificationEntity?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPromptedOnce = true
        hasRuntimePermission = granted || CustomNotificationDisplayer.hasNotificationPermission(context)
        notificationsAllowed = CustomNotificationDisplayer.areNotificationsEnabled(context)
    }

    // Re-sync permission state whenever returning from Android Notification Settings
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasRuntimePermission = CustomNotificationDisplayer.hasNotificationPermission(context)
                notificationsAllowed = CustomNotificationDisplayer.areNotificationsEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun requestNotificationPermissionOrOpenSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasRuntimePermission && !hasPromptedOnce) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            runCatching {
                context.startActivity(CustomNotificationDisplayer.buildAppNotificationSettingsIntent(context))
            }
        }
    }

    val notifications = state.customNotifications
    val activeCount = remember(notifications) { notifications.count { it.isEnabled } }
    val hasEnabledScreenTimeRule = remember(notifications) {
        notifications.any {
            it.isEnabled && CustomNotificationType.fromStored(it.type) == CustomNotificationType.SCREEN_TIME_BASED
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_custom_notifications_subpage"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .padding(horizontal = tokens.screenGutter)
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            SettingsSubpageHeader(
                title = stringResource(R.string.custom_notifications_title),
                subtitle = stringResource(R.string.custom_notifications_subtitle),
                onBack = onBack
            )

            Spacer(modifier = Modifier.height(12.dp))

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(tokens.cardSpacing),
                contentPadding = PaddingValues(bottom = 104.dp)
            ) {
                // Notification permission status banner (Android 13+ or OS-level toggle disabled)
                if (!notificationsAllowed) {
                    item(key = "permission_banner") {
                        PermissionBannerCard(
                            title = stringResource(R.string.custom_notifications_permission_title),
                            description = stringResource(R.string.custom_notifications_permission_desc),
                            ctaText = stringResource(
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    !hasRuntimePermission &&
                                    !hasPromptedOnce
                                ) {
                                    R.string.custom_notifications_permission_allow
                                } else {
                                    R.string.custom_notifications_permission_settings
                                }
                            ),
                            onAction = ::requestNotificationPermissionOrOpenSettings,
                            testTag = "custom_notifications_permission_banner"
                        )
                    }
                }

                // Usage Access hint if screen-time notifications exist without Usage Access
                if (hasEnabledScreenTimeRule && !state.hasUsagePermission) {
                    item(key = "usage_access_banner") {
                        PermissionBannerCard(
                            title = stringResource(R.string.custom_notifications_usage_title),
                            description = stringResource(R.string.custom_notifications_usage_desc),
                            ctaText = stringResource(R.string.custom_notifications_usage_cta),
                            onAction = onOpenUsageSettings,
                            testTag = "custom_notifications_usage_banner"
                        )
                    }
                }

                if (notifications.isEmpty()) {
                    item(key = "empty_state") {
                        CustomNotificationsEmptyState(
                            onCreateClick = {
                                editingEntity = null
                                isEditorOpen = true
                            }
                        )
                    }
                } else {
                    item(key = "summary_row") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.custom_notifications_summary_total,
                                    notifications.size
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = cs.onSurfaceVariant
                            )
                            Surface(
                                shape = CircleShape,
                                color = cs.primaryContainer
                            ) {
                                Text(
                                    text = stringResource(
                                        R.string.settings_custom_notifications_active_count,
                                        activeCount
                                    ),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = cs.primary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    items(
                        items = notifications,
                        key = { it.id }
                    ) { entity ->
                        CustomNotificationCard(
                            entity = entity,
                            is24Hour = is24Hour,
                            weekStartsMonday = state.prefs.weekStartsMonday,
                            onToggleEnabled = { enabled ->
                                if (enabled && !notificationsAllowed) {
                                    requestNotificationPermissionOrOpenSettings()
                                }
                                onToggleNotificationEnabled(entity.id, enabled)
                            },
                            onEdit = {
                                editingEntity = entity
                                isEditorOpen = true
                            },
                            onDelete = { pendingDeleteEntity = entity },
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            }
        }

        // Bottom primary create action comfortably positioned above system nav bars
        AnimatedVisibility(
            visible = notifications.isNotEmpty(),
            enter = fadeIn(animationSpec = tokens.motion.fastFloatTween),
            exit = fadeOut(animationSpec = tokens.motion.fastFloatTween),
            label = "custom_notifications_add_cta_visibility",
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = tokens.screenGutter, vertical = 14.dp)
        ) {
            val addInteraction = remember { MutableInteractionSource() }
            Button(
                onClick = {
                    editingEntity = null
                    isEditorOpen = true
                },
                interactionSource = addInteraction,
                shape = RoundedCornerShape(tokens.pillCornerRadius),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(tokens.primaryButtonHeight)
                    .motionButtonPress(addInteraction)
                    .testTag("custom_notifications_add_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.custom_notifications_new_cta),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                )
            }
        }
    }

    if (isEditorOpen) {
        CustomNotificationEditorSheet(
            editing = editingEntity,
            weekStartsMonday = state.prefs.weekStartsMonday,
            onSave = { draft ->
                onSaveNotification(draft)
                isEditorOpen = false
                editingEntity = null
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    !hasRuntimePermission &&
                    !hasPromptedOnce
                ) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            onDismiss = {
                isEditorOpen = false
                editingEntity = null
            }
        )
    }

    val deleteTarget = pendingDeleteEntity
    if (deleteTarget != null) {
        AlertDialog(
            onDismissRequest = { pendingDeleteEntity = null },
            title = {
                Text(text = stringResource(R.string.custom_notifications_delete_title))
            },
            text = {
                Text(
                    text = stringResource(
                        R.string.custom_notifications_delete_message,
                        deleteTarget.title
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteNotification(deleteTarget.id)
                        pendingDeleteEntity = null
                    },
                    modifier = Modifier.testTag("custom_notification_delete_confirm")
                ) {
                    Text(
                        text = stringResource(R.string.custom_notifications_delete_confirm),
                        color = cs.error
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDeleteEntity = null },
                    modifier = Modifier.testTag("custom_notification_delete_cancel")
                ) {
                    Text(text = stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun PermissionBannerCard(
    title: String,
    description: String,
    ctaText: String,
    onAction: () -> Unit,
    testTag: String
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    IsleCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(tokens.cardPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(cs.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.NotificationsOff,
                        contentDescription = null,
                        tint = cs.onPrimaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = cs.onSurface,
                    modifier = Modifier.weight(1f)
                )
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant
            )
            OutlinedButton(
                onClick = onAction,
                shape = RoundedCornerShape(tokens.pillCornerRadius),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("${testTag}_cta")
            ) {
                Text(text = ctaText, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun CustomNotificationsEmptyState(
    onCreateClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    IsleCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("custom_notifications_empty_state")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(cs.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.NotificationsActive,
                    contentDescription = null,
                    tint = cs.onPrimaryContainer,
                    modifier = Modifier.size(30.dp)
                )
            }
            Text(
                text = stringResource(R.string.custom_notifications_empty_title),
                style = MaterialTheme.typography.titleLarge,
                color = cs.onSurface,
                textAlign = TextAlign.Center
            )
            Text(
                text = stringResource(R.string.custom_notifications_empty_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            val createInteraction = remember { MutableInteractionSource() }
            Button(
                onClick = onCreateClick,
                interactionSource = createInteraction,
                shape = RoundedCornerShape(tokens.pillCornerRadius),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(tokens.primaryButtonHeight)
                    .motionButtonPress(createInteraction)
                    .testTag("custom_notifications_empty_create_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.custom_notifications_create_cta),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                )
            }
        }
    }
}

@Composable
private fun CustomNotificationCard(
    entity: CustomNotificationEntity,
    is24Hour: Boolean,
    weekStartsMonday: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val notifType = CustomNotificationType.fromStored(entity.type)
    val triggerSummary = formatTriggerSummary(
        entity = entity,
        is24Hour = is24Hour,
        weekStartsMonday = weekStartsMonday
    )
    val contentAlpha = if (entity.isEnabled) 1f else 0.6f

    IsleCard(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(tokens.cardCornerRadius))
            .premiumClickable(pressedScale = 0.985f, onClick = onEdit)
            .testTag("custom_notification_card_${entity.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(tokens.cardPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(tokens.badgeShape)
                        .background(
                            if (entity.isEnabled) cs.primaryContainer
                            else cs.surfaceContainerHigh
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (notifType == CustomNotificationType.TIME_BASED) {
                            Icons.Outlined.Schedule
                        } else {
                            Icons.Outlined.HourglassBottom
                        },
                        contentDescription = null,
                        tint = if (entity.isEnabled) cs.onPrimaryContainer else cs.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .alpha(contentAlpha),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = entity.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = entity.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (entity.isEnabled) {
                                cs.primaryContainer.copy(alpha = 0.72f)
                            } else {
                                cs.surfaceContainerHigh
                            }
                        ) {
                            Text(
                                text = triggerSummary,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = if (entity.isEnabled) cs.primary else cs.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = stringResource(
                                if (entity.isEnabled) R.string.custom_notifications_status_enabled
                                else R.string.custom_notifications_status_disabled
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                }

                ExpressCookieSwitch(
                    checked = entity.isEnabled,
                    onCheckedChange = onToggleEnabled,
                    testTag = "custom_notification_switch_${entity.id}"
                )
            }

            HorizontalDivider(
                color = cs.outlineVariant.copy(alpha = 0.45f),
                thickness = 0.75.dp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onEdit,
                    modifier = Modifier.testTag("custom_notification_edit_${entity.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.custom_notifications_action_edit))
                }
                Spacer(modifier = Modifier.width(4.dp))
                TextButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("custom_notification_delete_${entity.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = null,
                        tint = cs.error,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.custom_notifications_action_delete),
                        color = cs.error
                    )
                }
            }
        }
    }
}

@Composable
private fun formatRepeatLabel(
    entity: CustomNotificationEntity,
    weekStartsMonday: Boolean
): String {
    return when (NotificationRepeatMode.fromStored(entity.repeatMode)) {
        NotificationRepeatMode.ONCE -> stringResource(R.string.custom_notifications_repeat_once)
        NotificationRepeatMode.DAILY -> stringResource(R.string.custom_notifications_repeat_daily)
        NotificationRepeatMode.WEEKDAYS -> {
            val ordered = CustomNotificationPolicy.orderedWeekdayBits(weekStartsMonday)
            val selected = ordered.filter {
                CustomNotificationPolicy.isWeekdaySelected(entity.weekdaysMask, it)
            }
            if (selected.size == 7) {
                stringResource(R.string.custom_notifications_repeat_daily)
            } else if (selected.isEmpty()) {
                stringResource(R.string.custom_notifications_repeat_weekdays)
            } else {
                selected.map { stringResource(weekdayShortRes(it)) }.joinToString(", ")
            }
        }
    }
}

@Composable
private fun formatTriggerSummary(
    entity: CustomNotificationEntity,
    is24Hour: Boolean,
    weekStartsMonday: Boolean
): String {
    val repeatLabel = formatRepeatLabel(
        entity = entity,
        weekStartsMonday = weekStartsMonday
    )
    return when (CustomNotificationType.fromStored(entity.type)) {
        CustomNotificationType.SCREEN_TIME_BASED -> {
            val thresholdText = stringResource(
                R.string.custom_notifications_trigger_screen_time,
                formatDuration(entity.thresholdMinutes)
            )
            stringResource(
                R.string.custom_notifications_trigger_screen_time_format,
                thresholdText,
                repeatLabel
            )
        }
        CustomNotificationType.TIME_BASED -> {
            val formattedTime = CustomNotificationPolicy.formatClockTime(
                hourOfDay = entity.hourOfDay,
                minute = entity.minute,
                is24Hour = is24Hour
            )
            stringResource(
                R.string.custom_notifications_trigger_time_format,
                formattedTime,
                repeatLabel
            )
        }
    }
}
