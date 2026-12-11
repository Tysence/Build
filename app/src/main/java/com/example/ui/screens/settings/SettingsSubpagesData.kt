package com.example.ui.screens.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.IsleUiState
import com.example.ui.components.MotionExpandableContainer
import com.example.ui.components.MotionSheetContent
import com.example.ui.components.SettingsActionRow
import com.example.ui.components.SettingsGroupDivider
import com.example.ui.components.SettingsSectionCard
import com.example.ui.components.SettingsSubpageHeader
import com.example.ui.components.motionButtonPress
import com.example.ui.components.premiumPressScale
import com.example.ui.theme.AutoBackupFrequency
import com.example.ui.theme.DesignStyle
import com.example.ui.theme.LocalIsleDesign
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DataSubpage(
    state: IsleUiState,
    statusMessage: String?,
    onBack: () -> Unit,
    onLaunchImport: () -> Unit,
    onLaunchExport: () -> Unit,
    onAutoBackupFrequencyChange: (AutoBackupFrequency) -> Unit,
    onRunAutoBackupNow: () -> Unit,
    onRestoreAutoBackup: () -> Unit,
    onOpenExcludedApps: () -> Unit,
    onClearProgressOnly: () -> Unit,
    onEraseAllData: () -> Unit
) {
    BackHandler(onBack = onBack)

    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    var showAutoBackupSheet by remember { mutableStateOf(false) }
    var showClearProgressDialog by remember { mutableStateOf(false) }
    var showEraseAllDialog by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_data_subpage"),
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
                title = stringResource(R.string.settings_card_data_title),
                subtitle = stringResource(R.string.data_subpage_subtitle),
                onBack = onBack
            )

            Spacer(modifier = Modifier.height(if (tokens.style == DesignStyle.CLASSIC) 4.dp else 14.dp))

            MotionExpandableContainer(
                expanded = !statusMessage.isNullOrBlank(),
                label = "data_status_message_reveal"
            ) {
                if (!statusMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = cs.primaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = statusMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }
            }

            SettingsSectionCard {
                SettingsActionRow(
                    icon = Icons.Outlined.FileUpload,
                    title = stringResource(R.string.data_import_backup_title),
                    onClick = onLaunchImport,
                    modifier = Modifier.testTag("data_import_button")
                )

                SettingsGroupDivider()

                SettingsActionRow(
                    icon = Icons.Outlined.FileDownload,
                    title = stringResource(R.string.data_export_backup_title),
                    onClick = onLaunchExport,
                    modifier = Modifier.testTag("data_export_button")
                )

                SettingsGroupDivider()

                SettingsActionRow(
                    icon = Icons.Outlined.Restore,
                    title = stringResource(R.string.data_auto_backup_title),
                    valueText = stringResource(state.prefs.autoBackupFrequency.labelRes),
                    onClick = { showAutoBackupSheet = true },
                    modifier = Modifier.testTag("data_auto_backup_row")
                )

                SettingsGroupDivider()

                SettingsActionRow(
                    icon = Icons.Outlined.Inventory2,
                    title = stringResource(R.string.settings_excluded_apps),
                    valueText = state.excludedApps.size.toString(),
                    onClick = onOpenExcludedApps,
                    modifier = Modifier.testTag("data_excluded_apps_row")
                )
            }

            SettingsSectionCard {
                SettingsActionRow(
                    icon = Icons.Outlined.CleaningServices,
                    title = stringResource(R.string.data_clear_progress_title),
                    onClick = { showClearProgressDialog = true },
                    modifier = Modifier.testTag("data_clear_progress_button")
                )

                SettingsGroupDivider()

                SettingsActionRow(
                    icon = Icons.Outlined.WarningAmber,
                    title = stringResource(R.string.data_erase_all_title),
                    destructive = true,
                    onClick = { showEraseAllDialog = true },
                    modifier = Modifier.testTag("data_reset_button")
                )
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (showAutoBackupSheet) {
        val lastBackupFormatted = remember(state.prefs.lastAutoBackupEpochMs) {
            if (state.prefs.lastAutoBackupEpochMs <= 0L) null
            else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                .format(Date(state.prefs.lastAutoBackupEpochMs))
        }
        ModalBottomSheet(
            onDismissRequest = { showAutoBackupSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = cs.surface,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            MotionSheetContent {
                val backupNowInteraction = remember { MutableInteractionSource() }
                val restoreInteraction = remember { MutableInteractionSource() }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.data_auto_backup_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = cs.onSurface
                    )
                    Text(
                        text = if (lastBackupFormatted != null) {
                            stringResource(R.string.data_auto_backup_last, lastBackupFormatted)
                        } else {
                            stringResource(R.string.data_auto_backup_desc)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    AutoBackupFrequency.entries.forEach { freq ->
                        val selected = state.prefs.autoBackupFrequency == freq
                        val freqInteraction = remember { MutableInteractionSource() }
                        val freqBg by animateColorAsState(
                            targetValue = if (selected) cs.primaryContainer else cs.surfaceContainer,
                            animationSpec = tokens.motion.colorSpec,
                            label = "auto_backup_freq_bg_${freq.name}"
                        )
                        Surface(
                            onClick = { onAutoBackupFrequencyChange(freq) },
                            interactionSource = freqInteraction,
                            shape = RoundedCornerShape(tokens.rowCardCornerRadius),
                            color = freqBg,
                            modifier = Modifier
                                .fillMaxWidth()
                                .premiumPressScale(freqInteraction, pressedScale = tokens.motion.cardPressedScale)
                        ) {
                            Text(
                                text = stringResource(freq.labelRes),
                                style = MaterialTheme.typography.titleMedium,
                                color = if (selected) cs.primary else cs.onSurface,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Button(
                        onClick = {
                            onRunAutoBackupNow()
                            showAutoBackupSheet = false
                        },
                        interactionSource = backupNowInteraction,
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .motionButtonPress(backupNowInteraction)
                            .testTag("data_auto_backup_now_button")
                    ) {
                        Text(stringResource(R.string.data_auto_backup_now))
                    }

                    OutlinedButton(
                        onClick = {
                            onRestoreAutoBackup()
                            showAutoBackupSheet = false
                        },
                        interactionSource = restoreInteraction,
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .motionButtonPress(restoreInteraction)
                            .testTag("data_auto_backup_restore_button")
                    ) {
                        Text(stringResource(R.string.data_auto_backup_restore))
                    }
                }
            }
        }
    }

    if (showClearProgressDialog) {
        AlertDialog(
            onDismissRequest = { showClearProgressDialog = false },
            containerColor = cs.surface,
            shape = RoundedCornerShape(28.dp),
            title = { Text(stringResource(R.string.data_clear_progress_title)) },
            text = { Text(stringResource(R.string.data_clear_progress_desc)) },
            confirmButton = {
                Button(
                    onClick = {
                        showClearProgressDialog = false
                        onClearProgressOnly()
                    },
                    modifier = Modifier.testTag("data_clear_progress_confirm")
                ) {
                    Text(stringResource(R.string.data_clear_progress_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearProgressDialog = false }) {
                    Text(stringResource(R.string.data_cancel))
                }
            }
        )
    }

    if (showEraseAllDialog) {
        AlertDialog(
            onDismissRequest = { showEraseAllDialog = false },
            containerColor = cs.surface,
            shape = RoundedCornerShape(28.dp),
            title = { Text(stringResource(R.string.data_reset_confirm_title)) },
            text = { Text(stringResource(R.string.data_reset_confirm_desc)) },
            confirmButton = {
                Button(
                    onClick = {
                        showEraseAllDialog = false
                        onEraseAllData()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = cs.error,
                        contentColor = cs.onError
                    ),
                    modifier = Modifier.testTag("data_reset_confirm_button")
                ) {
                    Text(stringResource(R.string.data_reset_confirm_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { showEraseAllDialog = false }) {
                    Text(stringResource(R.string.data_cancel))
                }
            }
        )
    }
}
