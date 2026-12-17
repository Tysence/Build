package com.example.ui.screens.focused

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.FocusedYouTubeChannelEntity
import com.example.domain.focused.FocusedContentCategory
import com.example.domain.focused.YouTubeValidationError
import com.example.domain.focused.YouTubeValidationResult
import com.example.ui.FocusedContentUiState
import com.example.ui.components.ExpressCookieSwitch
import com.example.ui.components.SettingsActionRow
import com.example.ui.components.SettingsGroupDivider
import com.example.ui.components.SettingsSectionCard
import com.example.ui.components.SettingsSectionLabel
import com.example.ui.components.SettingsSubpageHeader
import com.example.ui.theme.IsleCard
import com.example.ui.theme.LocalIsleDesign

@Composable
fun FocusedYouTubeSection(
    state: FocusedContentUiState,
    nowWallMs: Long,
    onBack: () -> Unit,
    onRequestEnableAccessibility: () -> Unit,
    onToggleYoutubeEnabled: (Boolean) -> Unit,
    onSetYoutubeTimerMinutes: (Int) -> Unit,
    onToggleBlockShorts: (Boolean) -> Unit,
    onToggleApprovedOnly: (Boolean) -> Unit,
    onAddChannel: (String, String, (YouTubeValidationResult) -> Unit) -> Unit,
    onRemoveChannel: (Long) -> Unit
) {
    BackHandler(onBack = onBack)

    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    var showAddDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = tokens.screenGutter),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "yt_header") {
            Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                Spacer(modifier = Modifier.height(8.dp))
                SettingsSubpageHeader(
                    title = stringResource(R.string.focused_youtube_title),
                    subtitle = stringResource(R.string.focused_youtube_subtitle),
                    onBack = onBack
                )
            }
        }

        item(key = "yt_status") {
            IsleCard(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.environment.youtubeInstall.displayName,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = cs.onSurface
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        FocusedInstallStatusLabel(info = state.environment.youtubeInstall)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    FocusedStatusBadge(status = state.youtubeStatus)
                }
            }
        }

        if (!state.environment.isAccessibilityEnabledInSettings || !state.environment.isAccessibilityServiceConnected) {
            item(key = "yt_perm") {
                FocusedPermissionStatusCard(
                    environment = state.environment,
                    onRequestEnableAccessibility = onRequestEnableAccessibility,
                    modifier = Modifier.widthIn(max = 640.dp)
                )
            }
        }

        item(key = "yt_controls") {
            Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                SettingsSectionCard {
                    SettingsActionRow(
                        icon = Icons.Rounded.SmartDisplay,
                        title = stringResource(R.string.focused_youtube_enable_title),
                        subtitle = stringResource(R.string.focused_youtube_enable_desc),
                        trailing = {
                            ExpressCookieSwitch(
                                checked = state.settings.youtubeEnabled,
                                onCheckedChange = onToggleYoutubeEnabled,
                                testTag = "focused_youtube_master_switch"
                            )
                        }
                    )
                    SettingsGroupDivider()
                    SettingsActionRow(
                        icon = Icons.Rounded.PlayCircleOutline,
                        title = stringResource(R.string.focused_youtube_block_shorts_title),
                        subtitle = stringResource(R.string.focused_youtube_block_shorts_desc),
                        trailing = {
                            ExpressCookieSwitch(
                                checked = state.settings.youtubeBlockShorts,
                                onCheckedChange = onToggleBlockShorts,
                                testTag = "focused_youtube_shorts_switch"
                            )
                        }
                    )
                    SettingsGroupDivider()
                    SettingsActionRow(
                        icon = Icons.Rounded.VerifiedUser,
                        title = stringResource(R.string.focused_youtube_approved_only_title),
                        subtitle = stringResource(R.string.focused_youtube_approved_only_desc),
                        trailing = {
                            ExpressCookieSwitch(
                                checked = state.settings.youtubeApprovedChannelsOnly,
                                onCheckedChange = onToggleApprovedOnly,
                                testTag = "focused_youtube_approved_only_switch"
                            )
                        }
                    )
                }
            }
        }

        item(key = "yt_timer") {
            FocusedCategoryTimerCard(
                category = FocusedContentCategory.YOUTUBE,
                enabled = state.settings.youtubeEnabled,
                timerMinutes = state.settings.youtubeTimerMinutes,
                endAtMs = state.settings.youtubeEndAtMs,
                nowWallMs = nowWallMs,
                onSelectTimerMinutes = onSetYoutubeTimerMinutes,
                timerExhausted = state.settings.youtubeTimerExhausted,
                remainingMs = state.settings.youtubeRemainingMs,
                timerDateIso = state.settings.youtubeTimerDateIso,
                modifier = Modifier.widthIn(max = 640.dp)
            )
        }

        if (state.settings.youtubeApprovedChannelsOnly && state.youtubeChannels.isEmpty()) {
            item(key = "yt_empty_warn") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = cs.errorContainer.copy(alpha = 0.35f),
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = cs.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.focused_youtube_empty_approved_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurface
                        )
                    }
                }
            }
        }

        item(key = "yt_channels_header") {
            Row(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                SettingsSectionLabel(
                    text = stringResource(R.string.focused_youtube_approved_channels_section),
                    modifier = Modifier.weight(1f)
                )
                FilledTonalButton(
                    onClick = { showAddDialog = true },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("focused_youtube_add_channel_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.focused_youtube_add_channel_cta))
                }
            }
        }

        if (state.youtubeChannels.isEmpty()) {
            item(key = "yt_channels_empty") {
                IsleCard(
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.focused_youtube_channels_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(state.youtubeChannels, key = { it.id }) { channel ->
                YouTubeChannelRow(
                    channel = channel,
                    onRemove = { onRemoveChannel(channel.id) },
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                )
            }
        }

        item(key = "yt_limitation") {
            FocusedLimitationNoticeCard(
                title = stringResource(R.string.focused_youtube_limitation_title),
                body = stringResource(R.string.focused_youtube_limitation_body),
                modifier = Modifier.widthIn(max = 640.dp)
            )
        }

        item(key = "yt_bottom_spacer") {
            Spacer(modifier = Modifier.height(36.dp))
        }
    }

    if (showAddDialog) {
        AddYouTubeChannelDialog(
            onDismiss = { showAddDialog = false },
            onSubmit = { rawInput, customName, onError ->
                onAddChannel(rawInput, customName) { result ->
                    when (result) {
                        is YouTubeValidationResult.Valid -> showAddDialog = false
                        is YouTubeValidationResult.Invalid -> onError(result.error)
                    }
                }
            }
        )
    }
}

@Composable
private fun YouTubeChannelRow(
    channel: FocusedYouTubeChannelEntity,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    IsleCard(modifier = modifier.testTag("focused_youtube_channel_${channel.id}")) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = channel.displayName,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = channel.channelIdentifier,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("focused_youtube_remove_channel_${channel.id}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = stringResource(
                        R.string.focused_youtube_remove_channel_cd,
                        channel.displayName
                    ),
                    tint = cs.error
                )
            }
        }
    }
}

@Composable
private fun AddYouTubeChannelDialog(
    onDismiss: () -> Unit,
    onSubmit: (String, String, (YouTubeValidationError) -> Unit) -> Unit
) {
    var channelInput by remember { mutableStateOf("") }
    var displayNameInput by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<YouTubeValidationError?>(null) }

    val errorMessage = when (error) {
        YouTubeValidationError.EMPTY -> stringResource(R.string.focused_youtube_error_empty)
        YouTubeValidationError.NOT_YOUTUBE_DOMAIN -> stringResource(R.string.focused_youtube_error_not_youtube)
        YouTubeValidationError.VIDEO_OR_SHORTS_URL -> stringResource(R.string.focused_youtube_error_video_url)
        YouTubeValidationError.INVALID_FORMAT -> stringResource(R.string.focused_youtube_error_invalid)
        YouTubeValidationError.DUPLICATE -> stringResource(R.string.focused_youtube_error_duplicate)
        null -> null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.focused_youtube_add_channel_cta)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = channelInput,
                    onValueChange = {
                        channelInput = it
                        error = null
                    },
                    label = { Text(stringResource(R.string.focused_youtube_channel_input_label)) },
                    placeholder = { Text(stringResource(R.string.focused_youtube_channel_input_hint)) },
                    singleLine = true,
                    isError = errorMessage != null,
                    supportingText = errorMessage?.let { msg -> { Text(msg) } },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("focused_youtube_channel_input")
                )
                OutlinedTextField(
                    value = displayNameInput,
                    onValueChange = { displayNameInput = it },
                    label = { Text(stringResource(R.string.focused_youtube_channel_name_label)) },
                    placeholder = { Text(stringResource(R.string.focused_youtube_channel_name_hint)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("focused_youtube_channel_name_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSubmit(channelInput, displayNameInput) { err -> error = err }
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("focused_youtube_channel_save_button")
            ) {
                Text(text = stringResource(R.string.focused_browser_save_cta))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(text = stringResource(R.string.focused_browser_cancel_cta))
            }
        }
    )
}
