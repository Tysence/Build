package com.example.ui.screens

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.backup.BackupExportResult
import com.example.data.backup.BackupImportResult
import com.example.data.backup.BackupStorage
import com.example.ui.DataStatusEvent
import com.example.ui.components.rememberProfileAvatar
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.security.AppLockUiState
import com.example.ui.IsleUiState
import com.example.ui.IsleViewModel
import com.example.ui.components.MotionSheetContent
import com.example.ui.components.motionButtonPress
import com.example.ui.components.premiumClickable
import com.example.ui.components.rememberPremiumTick
import com.example.ui.screens.discipline.DisciplineScreen
import com.example.ui.screens.settings.AboutSubpage
import com.example.ui.screens.settings.AppStyleSubpage
import com.example.ui.screens.settings.AppearanceSubpage
import com.example.ui.screens.settings.CustomNotificationsSubpage
import com.example.ui.screens.settings.CustomizeWidgetScreen
import com.example.ui.screens.settings.DataSubpage
import com.example.ui.screens.settings.PreferencesSubpage
import com.example.ui.screens.settings.PrivacySubpage
import com.example.ui.screens.settings.WidgetsSubpage
import com.example.ui.theme.DesignStyle
import com.example.ui.theme.IsleCard
import com.example.ui.theme.LocalIsleDesign
import com.example.widget.BuildWidgetType
import java.io.File

private enum class SettingsSubpage {
    NONE, APP_STYLE, APPEARANCE, DISCIPLINE, WIDGETS, CUSTOMIZE_WIDGET, PREFERENCES, CUSTOM_NOTIFICATIONS, DATA, PRIVACY, ABOUT
}

private enum class SettingsModal {
    NONE, PROFILE, EXCLUDED_APPS
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: IsleUiState,
    appLockState: AppLockUiState,
    viewModel: IsleViewModel,
    onOpenUsageSettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit = {},
    onOpenColorCorrectionSettings: () -> Unit = {},
    onRequestToggleAppLock: (Boolean) -> Unit,
    onSubpageActiveChange: (Boolean) -> Unit = {},
    onBackToToday: (() -> Unit)? = null
) {
    val tokens = LocalIsleDesign.current
    val context = LocalContext.current
    var activeSubpage by remember { mutableStateOf(SettingsSubpage.NONE) }
    var activeWidgetType by remember { mutableStateOf(BuildWidgetType.DAILY_PROGRESS) }
    var activeModal by remember { mutableStateOf(SettingsModal.NONE) }
    var dataStatusMessage by remember { mutableStateOf<String?>(null) }
    val widgetCustomizations by viewModel.widgetCustomizations.collectAsStateWithLifecycle()
    val importedWidgetImage by viewModel.importedWidgetImagePath.collectAsStateWithLifecycle()
    val disciplineState by viewModel.disciplineState.collectAsStateWithLifecycle()

    fun formatExportMessage(result: BackupExportResult): String = when (result) {
        is BackupExportResult.Saved -> when {
            result.folderLabel.isNotBlank() && result.fileName.isNotBlank() ->
                context.getString(R.string.data_export_saved_to, result.folderLabel, result.fileName)
            result.fileName.isNotBlank() ->
                context.getString(R.string.data_export_saved_file, result.fileName)
            else -> context.getString(R.string.data_export_success)
        }
        BackupExportResult.Error -> context.getString(R.string.data_export_error)
    }

    fun formatImportMessage(result: BackupImportResult): String = when (result) {
        BackupImportResult.Ok -> context.getString(R.string.data_import_success)
        BackupImportResult.InvalidFile -> context.getString(R.string.data_import_error)
        BackupImportResult.NewerVersion -> context.getString(R.string.data_import_newer_version)
        BackupImportResult.IoError -> context.getString(R.string.data_import_io_error)
    }

    LaunchedEffect(activeSubpage) {
        onSubpageActiveChange(activeSubpage != SettingsSubpage.NONE)
    }
    DisposableEffect(Unit) {
        onDispose { onSubpageActiveChange(false) }
    }

    val dataStatusEvent by viewModel.dataStatusEvent.collectAsStateWithLifecycle()
    val resolvedDataStatusMessage = when (val ev = dataStatusEvent) {
        null -> dataStatusMessage
        is DataStatusEvent.Export -> formatExportMessage(ev.result)
        is DataStatusEvent.Import -> formatImportMessage(ev.result)
        DataStatusEvent.ClearProgressDone -> context.getString(R.string.data_clear_progress_done)
        DataStatusEvent.ResetAllDone -> context.getString(R.string.data_reset_done)
        DataStatusEvent.PickerUnavailable -> context.getString(R.string.picker_unavailable_error)
    }
    val launchProfilePhotoPicker: () -> Unit = {
        viewModel.requestPickProfilePhoto()
    }

    // Hoisted outside AnimatedContent so returning from any subpage restores exact scroll position.
    val rootScrollState = rememberScrollState()

    // Full-screen Settings subpages with smooth directional slide + scale transition
    AnimatedContent(
        targetState = activeSubpage,
        transitionSpec = {
            val isBackNested = (initialState == SettingsSubpage.WIDGETS && targetState == SettingsSubpage.APPEARANCE) ||
                (initialState == SettingsSubpage.DISCIPLINE && targetState == SettingsSubpage.APPEARANCE) ||
                (initialState == SettingsSubpage.CUSTOM_NOTIFICATIONS && targetState == SettingsSubpage.APPEARANCE) ||
                (initialState == SettingsSubpage.CUSTOMIZE_WIDGET && targetState == SettingsSubpage.WIDGETS)
            tokens.motion.screenPushPopTransform(
                forward = targetState != SettingsSubpage.NONE && !isBackNested
            )
        },
        label = "settings_subpage_transition"
    ) { currentSubpage ->
        when (currentSubpage) {
            SettingsSubpage.APP_STYLE -> {
                AppStyleSubpage(
                    selectedStyle = state.prefs.designStyle,
                    isLockedToMinimal = disciplineState.isStyleLockedToMinimal,
                    onSelectStyle = { viewModel.setDesignStyle(it) },
                    onBack = { activeSubpage = SettingsSubpage.NONE }
                )
            }

            SettingsSubpage.APPEARANCE -> {
                AppearanceSubpage(
                    state = state,
                    disciplineState = disciplineState,
                    onBack = { activeSubpage = SettingsSubpage.NONE },
                    onThemeModeChange = { viewModel.setThemeMode(it) },
                    onColorThemeChange = { viewModel.setColorThemePreset(it) },
                    onAccentOptionChange = { viewModel.setAccentOption(it) },
                    onCustomAccentColorChange = { viewModel.setCustomAccentColorArgb(it) },
                    onAppIconColorModeChange = { viewModel.setAppIconColorMode(it) },
                    onBackgroundStyleChange = { viewModel.setBackgroundStyle(it) },
                    onCheckStyleChange = { viewModel.setCheckStyle(it) },
                    onOpenWidgets = { activeSubpage = SettingsSubpage.WIDGETS },
                    onOpenCustomReminder = { activeSubpage = SettingsSubpage.CUSTOM_NOTIFICATIONS },
                    onReduceMotionChange = { viewModel.setReduceMotion(it) },
                    onHighGraphicIslandChange = { viewModel.setHighGraphicIslandEnabled(it) },
                    onToggleDisciplineMode = { viewModel.setDisciplineModeEnabled(it) },
                    onOpenDiscipline = { activeSubpage = SettingsSubpage.DISCIPLINE }
                )
            }

            SettingsSubpage.DISCIPLINE -> {
                DisciplineScreen(
                    disciplineState = disciplineState,
                    onBack = { activeSubpage = SettingsSubpage.APPEARANCE },
                    onToggleDiscipline = { viewModel.setDisciplineModeEnabled(it) },
                    onChangeDailyGoal = { viewModel.setDailyGoalMinutes(it) },
                    onRequestActivateObsession = { viewModel.requestActivateObsessionMode() },
                    onDeactivateObsession = { viewModel.deactivateObsessionMode() },
                    onDismissObsessionFailure = { viewModel.dismissObsessionFailure() },
                    onDismissObsessionAutoDeactivated = { viewModel.dismissObsessionAutoDeactivatedNotice() },
                    onOpenUsageSettings = onOpenUsageSettings,
                    onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                    onOpenColorCorrectionSettings = onOpenColorCorrectionSettings
                )
            }

            SettingsSubpage.WIDGETS -> {
                WidgetsSubpage(
                    state = state,
                    customizations = widgetCustomizations,
                    onCustomizeWidget = { type ->
                        activeWidgetType = type
                        viewModel.clearImportedWidgetImagePath()
                        activeSubpage = SettingsSubpage.CUSTOMIZE_WIDGET
                    },
                    onBack = { activeSubpage = SettingsSubpage.APPEARANCE }
                )
            }

            SettingsSubpage.CUSTOMIZE_WIDGET -> {
                CustomizeWidgetScreen(
                    widgetType = activeWidgetType,
                    initialCustomization = widgetCustomizations[activeWidgetType],
                    importedBackgroundPath = importedWidgetImage
                        ?.takeIf { it.first == activeWidgetType }
                        ?.second,
                    state = state,
                    onPickBackgroundImage = { type -> viewModel.requestPickWidgetBackground(type) },
                    onSave = { updated ->
                        viewModel.saveWidgetCustomization(updated)
                        viewModel.clearImportedWidgetImagePath()
                    },
                    onResetToDefault = { type ->
                        viewModel.resetWidgetCustomization(type)
                        viewModel.clearImportedWidgetImagePath()
                    },
                    onBack = {
                        viewModel.clearImportedWidgetImagePath()
                        activeSubpage = SettingsSubpage.WIDGETS
                    }
                )
            }

            SettingsSubpage.PREFERENCES -> {
                PreferencesSubpage(
                    state = state,
                    isDisciplineCommitmentActive = disciplineState.isCommitmentActive,
                    onBack = { activeSubpage = SettingsSubpage.NONE },
                    onLanguageModeChange = { viewModel.setLanguageMode(it) },
                    onWeekStartsMondayChange = { viewModel.setWeekStartsMonday(it) },
                    onDayStartHourChange = { viewModel.setDayStartHour(it) },
                    onCompletionEffectChange = { viewModel.setCompletionEffect(it) },
                    onSoundOnCompleteChange = { viewModel.setSoundOnComplete(it) },
                    onTrendStartViewChange = { viewModel.setTrendStartView(it) },
                    onShowActivityOnCardsChange = { viewModel.setShowActivityOnCards(it) },
                    onShowViewSwitcherChange = { viewModel.setShowViewSwitcher(it) },
                    onConnectTheDaysChange = { viewModel.setConnectTheDays(it) },
                    onLast12MonthsChange = { viewModel.setLast12Months(it) },
                    onCompletedLastChange = { viewModel.setCompletedLast(it) },
                    onVacationModeChange = { viewModel.setVacationMode(it) },
                    onOnlyWithLimitsChange = { viewModel.setOnlyWithLimits(it) },
                    onHideUnderLimitChange = { viewModel.setHideUnderLimit(it) },
                    onOpenPastDaysFirstChange = { viewModel.setOpenPastDaysFirst(it) },
                    onFocusEnabledChange = { viewModel.setFocusEnabled(it) },
                    onFocusGoalMinutesChange = { viewModel.setFocusGoalMinutes(it) },
                    onDailyGoalChange = { viewModel.setDailyGoalMinutes(it) },
                    onSwipeAppCardsChange = { viewModel.setSwipeAppCards(it) },
                    onShowProgressOnTodayChange = { viewModel.setShowProgressOnToday(it) },
                    onShowWeekStripChange = { viewModel.setShowWeekStrip(it) },
                    onQuietOnceDoneChange = { viewModel.setQuietOnceDone(it) },
                    onShowQuotesChange = { viewModel.setShowQuotes(it) },
                    onCustomQuoteChange = { viewModel.setCustomQuote(it) }
                )
            }

            SettingsSubpage.CUSTOM_NOTIFICATIONS -> {
                CustomNotificationsSubpage(
                    state = state,
                    onBack = { activeSubpage = SettingsSubpage.APPEARANCE },
                    onOpenUsageSettings = onOpenUsageSettings,
                    onSaveNotification = { draft -> viewModel.saveCustomNotification(draft) },
                    onToggleNotificationEnabled = { id, enabled ->
                        viewModel.toggleCustomNotificationEnabled(id, enabled)
                    },
                    onDeleteNotification = { id -> viewModel.deleteCustomNotification(id) }
                )
            }

            SettingsSubpage.DATA -> {
                DataSubpage(
                    state = state,
                    statusMessage = resolvedDataStatusMessage,
                    onBack = { activeSubpage = SettingsSubpage.NONE },
                    onLaunchImport = { viewModel.requestImportBackup() },
                    onLaunchExport = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            viewModel.exportBackupDirect()
                        } else {
                            viewModel.requestExportBackup(BackupStorage.exportFileName())
                        }
                    },
                    onAutoBackupFrequencyChange = { viewModel.setAutoBackupFrequency(it) },
                    onRunAutoBackupNow = { viewModel.runAutoBackupNow() },
                    onRestoreAutoBackup = { viewModel.restoreLocalAutoBackup() },
                    onOpenExcludedApps = { activeModal = SettingsModal.EXCLUDED_APPS },
                    onClearProgressOnly = { viewModel.clearProgressOnly() },
                    onEraseAllData = { viewModel.resetAllLocalData() }
                )
            }

            SettingsSubpage.PRIVACY -> {
                PrivacySubpage(
                    state = state,
                    appLockState = appLockState,
                    onBack = {
                        viewModel.appLockController.clearFeedback()
                        activeSubpage = SettingsSubpage.NONE
                    },
                    onOpenUsageSettings = onOpenUsageSettings,
                    onOpenExcludedApps = { activeModal = SettingsModal.EXCLUDED_APPS },
                    onToggleAppLock = onRequestToggleAppLock
                )
            }

            SettingsSubpage.ABOUT -> {
                AboutSubpage(onBack = { activeSubpage = SettingsSubpage.NONE })
            }

            SettingsSubpage.NONE -> {
                val avatarBitmap = rememberProfileAvatar(state.prefs.profilePhotoPath)
                val displayName = state.prefs.profileName.ifBlank {
                    stringResource(R.string.settings_default_profile_name)
                }

                SettingsRootContent(
                    state = state,
                    scrollState = rootScrollState,
                    displayName = displayName,
                    avatarBitmap = avatarBitmap,
                    onBackToToday = onBackToToday,
                    onOpenProfile = { activeModal = SettingsModal.PROFILE },
                    onOpenAppStyle = { activeSubpage = SettingsSubpage.APP_STYLE },
                    onOpenAppearance = { activeSubpage = SettingsSubpage.APPEARANCE },
                    onOpenPreferences = { activeSubpage = SettingsSubpage.PREFERENCES },
                    onOpenData = {
                        dataStatusMessage = null
                        viewModel.clearDataStatus()
                        activeSubpage = SettingsSubpage.DATA
                    },
                    onOpenPrivacy = { activeSubpage = SettingsSubpage.PRIVACY },
                    onOpenAbout = { activeSubpage = SettingsSubpage.ABOUT }
                )
            }
        }
    }

    // Shared Modal Bottom Sheets (Profile, App Style, Excluded Apps)
    when (activeModal) {
        SettingsModal.NONE -> Unit

        SettingsModal.PROFILE -> {
            val avatarBitmap = rememberProfileAvatar(state.prefs.profilePhotoPath)
            val displayName = state.prefs.profileName.ifBlank {
                stringResource(R.string.settings_default_profile_name)
            }
            var draftName by remember(state.prefs.profileName) {
                mutableStateOf(state.prefs.profileName)
            }
            ModalBottomSheet(
                onDismissRequest = { activeModal = SettingsModal.NONE },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = MaterialTheme.colorScheme.background
            ) {
                MotionSheetContent {
                    val pickInteraction = remember { MutableInteractionSource() }
                    val saveInteraction = remember { MutableInteractionSource() }
                    val tick = rememberPremiumTick()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = tokens.screenGutter)
                            .padding(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = stringResource(R.string.settings_edit_profile),
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .clip(tokens.avatarShape)
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .premiumClickable(pressedScale = 0.94f, onClick = launchProfilePhotoPicker),
                            contentAlignment = Alignment.Center
                        ) {
                            if (avatarBitmap != null) {
                                Image(
                                    bitmap = avatarBitmap,
                                    contentDescription = displayName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Person,
                                    contentDescription = displayName,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    tick()
                                    launchProfilePhotoPicker()
                                },
                                interactionSource = pickInteraction,
                                shape = RoundedCornerShape(tokens.pillCornerRadius),
                                modifier = Modifier
                                    .motionButtonPress(pickInteraction)
                                    .testTag("profile_pick_photo_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PhotoLibrary,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.settings_profile_pick_photo))
                            }

                            if (avatarBitmap != null) {
                                TextButton(
                                    onClick = { viewModel.clearProfilePhoto() },
                                    modifier = Modifier.testTag("profile_remove_photo_button")
                                ) {
                                    Text(stringResource(R.string.settings_profile_remove_photo))
                                }
                            }
                        }

                        OutlinedTextField(
                            value = draftName,
                            onValueChange = { if (it.length <= 30) draftName = it },
                            label = { Text(stringResource(R.string.settings_profile_name_label)) },
                            singleLine = true,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("profile_name_input")
                        )

                        Button(
                            onClick = {
                                tick()
                                viewModel.setProfileName(draftName)
                                activeModal = SettingsModal.NONE
                            },
                            interactionSource = saveInteraction,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(tokens.primaryButtonHeight)
                                .motionButtonPress(saveInteraction)
                                .testTag("profile_save_button"),
                            shape = RoundedCornerShape(tokens.pillCornerRadius)
                        ) {
                            Text(stringResource(R.string.settings_profile_save))
                        }
                    }
                }
            }
        }

        SettingsModal.EXCLUDED_APPS -> {
            val excludedSet = remember(state.excludedApps) {
                state.excludedApps.map { it.packageName }.toSet()
            }
            var searchQuery by remember { mutableStateOf("") }
            val filteredApps = remember(state.launchableApps, searchQuery) {
                if (searchQuery.isBlank()) {
                    state.launchableApps
                } else {
                    val q = searchQuery.trim().lowercase()
                    state.launchableApps.filter {
                        it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
                    }
                }
            }

            ModalBottomSheet(
                onDismissRequest = { activeModal = SettingsModal.NONE },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = MaterialTheme.colorScheme.background
            ) {
                MotionSheetContent {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = tokens.screenGutter)
                            .padding(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.excluded_title),
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = stringResource(R.string.excluded_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("excluded_search_input"),
                            singleLine = true,
                            placeholder = { Text(stringResource(R.string.excluded_search_hint)) },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            shape = RoundedCornerShape(tokens.pillCornerRadius)
                        )

                        val essentialsInteraction = remember { MutableInteractionSource() }
                        OutlinedButton(
                            onClick = { viewModel.excludeSuggestedEssentials() },
                            interactionSource = essentialsInteraction,
                            modifier = Modifier
                                .fillMaxWidth()
                                .motionButtonPress(essentialsInteraction)
                                .testTag("exclude_suggested_essentials_button"),
                            shape = RoundedCornerShape(tokens.pillCornerRadius)
                        ) {
                            Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.excluded_quick_essentials))
                        }

                    if (filteredApps.isEmpty()) {
                        Text(
                            text = stringResource(R.string.excluded_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 16.dp)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(300.dp),
                            contentPadding = PaddingValues(vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(filteredApps, key = { it.packageName }) { app ->
                                val isExcluded = app.packageName in excludedSet
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable {
                                            viewModel.toggleExcludedApp(app.packageName, app.label, !isExcluded)
                                        }
                                        .padding(horizontal = 6.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Checkbox(
                                        checked = isExcluded,
                                        onCheckedChange = { checked ->
                                            viewModel.toggleExcludedApp(app.packageName, app.label, checked)
                                        }
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = app.label,
                                            style = MaterialTheme.typography.bodyLarge
                                        )
                                        Text(
                                            text = app.packageName,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                    if (app.isSuggestedEssential) {
                                        Surface(
                                            shape = RoundedCornerShape(tokens.pillCornerRadius),
                                            color = MaterialTheme.colorScheme.primaryContainer
                                        ) {
                                            Text(
                                                text = stringResource(R.string.excluded_essential_badge),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val closeInteraction = remember { MutableInteractionSource() }
                    Button(
                        onClick = { activeModal = SettingsModal.NONE },
                        interactionSource = closeInteraction,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(tokens.primaryButtonHeight)
                            .motionButtonPress(closeInteraction),
                        shape = RoundedCornerShape(tokens.pillCornerRadius)
                    ) {
                        Text(stringResource(R.string.day_detail_close))
                    }
                }
                }
            }
        }
    }
}

@Composable
private fun SettingsRootContent(
    state: IsleUiState,
    scrollState: ScrollState,
    displayName: String,
    avatarBitmap: androidx.compose.ui.graphics.ImageBitmap?,
    onBackToToday: (() -> Unit)?,
    onOpenProfile: () -> Unit,
    onOpenAppStyle: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenPreferences: () -> Unit,
    onOpenData: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenAbout: () -> Unit
) {
    val tokens = LocalIsleDesign.current

    if (tokens.style == DesignStyle.MINIMAL) {
        MinimalSettingsRootContent(
            state = state,
            scrollState = scrollState,
            displayName = displayName,
            avatarBitmap = avatarBitmap,
            onBackToToday = onBackToToday,
            onOpenProfile = onOpenProfile,
            onOpenAppStyle = onOpenAppStyle,
            onOpenAppearance = onOpenAppearance,
            onOpenPreferences = onOpenPreferences,
            onOpenData = onOpenData,
            onOpenPrivacy = onOpenPrivacy,
            onOpenAbout = onOpenAbout
        )
        return
    }

    if (tokens.style == DesignStyle.CLASSIC) {
        ClassicSettingsRootContent(
            state = state,
            scrollState = scrollState,
            displayName = displayName,
            avatarBitmap = avatarBitmap,
            onOpenProfile = onOpenProfile,
            onOpenAppStyle = onOpenAppStyle,
            onOpenAppearance = onOpenAppearance,
            onOpenPreferences = onOpenPreferences,
            onOpenData = onOpenData,
            onOpenPrivacy = onOpenPrivacy,
            onOpenAbout = onOpenAbout
        )
        return
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = tokens.screenGutter, vertical = 8.dp)
        ) {
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(top = 4.dp)
            )

            Spacer(modifier = Modifier.height(tokens.sectionSpacing))

            // 1. Profile Card
            IsleCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = tokens.settingsProfileCardHeight)
                    .clip(RoundedCornerShape(tokens.cardCornerRadius))
                    .premiumClickable(pressedScale = 0.98f, onClick = onOpenProfile)
                    .testTag("settings_profile_card"),
                shape = RoundedCornerShape(tokens.cardCornerRadius)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = tokens.settingsProfileCardHeight)
                        .padding(tokens.cardPadding),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(tokens.avatarSize)
                            .clip(tokens.avatarShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        if (avatarBitmap != null) {
                            Image(
                                bitmap = avatarBitmap,
                                contentDescription = displayName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = displayName,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = displayName,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Surface(
                            shape = RoundedCornerShape(tokens.pillCornerRadius),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier
                                .clip(RoundedCornerShape(tokens.pillCornerRadius))
                                .clickable(onClick = onOpenProfile)
                                .testTag("settings_edit_profile_pill")
                        ) {
                            Text(
                                text = stringResource(R.string.settings_edit_profile),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(tokens.rowSpacing))

            // 2. "App style" Row
            IsleCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = tokens.settingsRowHeight)
                    .clip(RoundedCornerShape(tokens.rowCardCornerRadius))
                    .premiumClickable(pressedScale = 0.98f, onClick = onOpenAppStyle)
                    .testTag("settings_app_style_row"),
                shape = RoundedCornerShape(tokens.rowCardCornerRadius)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = tokens.settingsRowHeight)
                        .padding(horizontal = tokens.cardPadding, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Smartphone,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(tokens.iconSize)
                        )
                    }

                    Text(
                        text = stringResource(R.string.settings_app_style_row),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )

                    val styleTrailing = if (state.prefs.isObsessionStyleLocked) {
                        stringResource(
                            R.string.app_style_locked_trailing,
                            stringResource(state.prefs.designStyle.labelRes)
                        )
                    } else {
                        stringResource(state.prefs.designStyle.labelRes)
                    }
                    Text(
                        text = styleTrailing,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )

                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(tokens.iconSize)
                    )
                }
            }

            Spacer(modifier = Modifier.height(tokens.sectionSpacing))

            // 3. 2x2 Grid of Tonal Cards: Appearance, Preferences, Data, Privacy (no Support)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(tokens.gridGap)
            ) {
                SettingsGridCard(
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_card_appearance"),
                    icon = Icons.Outlined.Palette,
                    title = stringResource(R.string.settings_card_appearance_title),
                    subtitle = stringResource(R.string.settings_card_appearance_desc),
                    onClick = onOpenAppearance
                )
                SettingsGridCard(
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_card_preferences"),
                    icon = Icons.Outlined.Tune,
                    title = stringResource(R.string.settings_card_preferences_title),
                    subtitle = stringResource(R.string.settings_card_preferences_desc),
                    onClick = onOpenPreferences
                )
            }

            Spacer(modifier = Modifier.height(tokens.gridGap))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(tokens.gridGap)
            ) {
                SettingsGridCard(
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_card_data"),
                    icon = Icons.Outlined.SaveAlt,
                    title = stringResource(R.string.settings_card_data_title),
                    subtitle = stringResource(R.string.settings_card_data_desc),
                    onClick = onOpenData
                )
                SettingsGridCard(
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_card_privacy"),
                    icon = Icons.Outlined.VerifiedUser,
                    title = stringResource(R.string.settings_card_privacy_title),
                    subtitle = stringResource(R.string.settings_card_privacy_desc),
                    onClick = onOpenPrivacy
                )
            }

            Spacer(modifier = Modifier.height(tokens.sectionSpacing))

            // 4. "About this app" Row
            IsleCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = tokens.settingsRowHeight)
                    .clip(RoundedCornerShape(tokens.rowCardCornerRadius))
                    .premiumClickable(pressedScale = 0.98f, onClick = onOpenAbout)
                    .testTag("settings_about_row"),
                shape = RoundedCornerShape(tokens.rowCardCornerRadius)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = tokens.settingsRowHeight)
                        .padding(horizontal = tokens.cardPadding, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(tokens.iconSize)
                        )
                    }
                    Text(
                        text = stringResource(R.string.settings_about_row),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(tokens.iconSize)
                    )
                }
            }

            // 5. Small Letter-Spaced Caps Footer: "BUILD v1.0.0"
            Text(
                text = stringResource(R.string.app_version_footer),
                style = MaterialTheme.typography.labelSmall.copy(
                    letterSpacing = 3.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp, bottom = 4.dp)
                    .testTag("settings_version_footer")
            )

            Spacer(modifier = Modifier.height(if (tokens.useFloatingNavBar) 92.dp else 16.dp))
        }
    }
}

/**
 * Classic Settings screen matching the Classic reference screenshot:
 * centered circular avatar + bold name + tinted Edit profile pill, standalone App style pill card,
 * grouped bordered card (Appearance, Preferences, Data, Privacy) with hairline dividers,
 * and standalone About this app card.
 */
@Composable
private fun ClassicSettingsRootContent(
    state: IsleUiState,
    scrollState: ScrollState,
    displayName: String,
    avatarBitmap: androidx.compose.ui.graphics.ImageBitmap?,
    onOpenProfile: () -> Unit,
    onOpenAppStyle: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenPreferences: () -> Unit,
    onOpenData: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenAbout: () -> Unit
) {
    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    val cardShape = RoundedCornerShape(22.dp)

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = tokens.screenGutter, vertical = 8.dp)
        ) {
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineLarge,
                color = cs.onBackground,
                modifier = Modifier.padding(top = 6.dp)
            )

            Spacer(modifier = Modifier.height(18.dp))

            // 1. Centered Circular Avatar + Name + Tinted "Edit profile" Pill
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_profile_card"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = cs.primaryContainer,
                    border = BorderStroke(1.dp, cs.outlineVariant),
                    modifier = Modifier
                        .size(86.dp)
                        .clip(CircleShape)
                        .premiumClickable(pressedScale = 0.93f, onClick = onOpenProfile)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (avatarBitmap != null) {
                            Image(
                                bitmap = avatarBitmap,
                                contentDescription = displayName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = displayName,
                                tint = cs.onPrimaryContainer,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                    }
                }

                Text(
                    text = displayName,
                    style = MaterialTheme.typography.titleLarge,
                    color = cs.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Surface(
                    shape = CircleShape,
                    color = cs.primaryContainer,
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .clip(CircleShape)
                        .premiumClickable(pressedScale = 0.94f, onClick = onOpenProfile)
                        .testTag("settings_edit_profile_pill")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.settings_edit_profile),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = cs.primary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            // 2. Standalone "App style" Card
            IsleCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .premiumClickable(pressedScale = 0.98f, onClick = onOpenAppStyle)
                    .testTag("settings_app_style_row"),
                shape = cardShape
            ) {
                val classicStyleTrailing = if (state.prefs.isObsessionStyleLocked) {
                    stringResource(
                        R.string.app_style_locked_trailing,
                        stringResource(state.prefs.designStyle.labelRes)
                    )
                } else {
                    stringResource(state.prefs.designStyle.labelRes)
                }
                ClassicSettingsListRow(
                    icon = Icons.Outlined.Smartphone,
                    title = stringResource(R.string.settings_app_style_row),
                    trailingValue = classicStyleTrailing
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 3. Grouped Bordered Card: Appearance, Preferences, Data, Privacy
            IsleCard(
                modifier = Modifier.fillMaxWidth(),
                shape = cardShape
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    ClassicSettingsListRow(
                        icon = Icons.Outlined.Palette,
                        title = stringResource(R.string.settings_card_appearance_title),
                        onClick = onOpenAppearance,
                        modifier = Modifier.testTag("settings_card_appearance")
                    )
                    HorizontalDivider(
                        color = cs.outlineVariant.copy(alpha = 0.55f),
                        thickness = 0.75.dp,
                        modifier = Modifier.padding(start = 66.dp, end = 16.dp)
                    )
                    ClassicSettingsListRow(
                        icon = Icons.Outlined.Tune,
                        title = stringResource(R.string.settings_card_preferences_title),
                        onClick = onOpenPreferences,
                        modifier = Modifier.testTag("settings_card_preferences")
                    )
                    HorizontalDivider(
                        color = cs.outlineVariant.copy(alpha = 0.55f),
                        thickness = 0.75.dp,
                        modifier = Modifier.padding(start = 66.dp, end = 16.dp)
                    )
                    ClassicSettingsListRow(
                        icon = Icons.Outlined.SaveAlt,
                        title = stringResource(R.string.settings_card_data_title),
                        onClick = onOpenData,
                        modifier = Modifier.testTag("settings_card_data")
                    )
                    HorizontalDivider(
                        color = cs.outlineVariant.copy(alpha = 0.55f),
                        thickness = 0.75.dp,
                        modifier = Modifier.padding(start = 66.dp, end = 16.dp)
                    )
                    ClassicSettingsListRow(
                        icon = Icons.Outlined.VerifiedUser,
                        title = stringResource(R.string.settings_card_privacy_title),
                        onClick = onOpenPrivacy,
                        modifier = Modifier.testTag("settings_card_privacy")
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 4. Standalone "About this app" Card
            IsleCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .premiumClickable(pressedScale = 0.98f, onClick = onOpenAbout)
                    .testTag("settings_about_row"),
                shape = cardShape
            ) {
                ClassicSettingsListRow(
                    icon = Icons.Outlined.Info,
                    title = stringResource(R.string.settings_about_row)
                )
            }

            // 5. Version Footer
            Text(
                text = stringResource(R.string.app_version_footer),
                style = MaterialTheme.typography.labelSmall.copy(
                    letterSpacing = 3.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = cs.onSurfaceVariant.copy(alpha = 0.65f),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp, bottom = 4.dp)
                    .testTag("settings_version_footer")
            )

            Spacer(modifier = Modifier.height(98.dp))
        }
    }
}

@Composable
private fun ClassicSettingsListRow(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    trailingValue: String? = null,
    onClick: (() -> Unit)? = null
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.premiumClickable(pressedScale = 0.985f, onClick = onClick) else Modifier)
            .heightIn(min = 60.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(cs.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = cs.onSurfaceVariant,
                modifier = Modifier.size(19.dp)
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = cs.onSurface,
            modifier = Modifier.weight(1f)
        )
        if (!trailingValue.isNullOrBlank()) {
            Text(
                text = trailingValue,
                style = MaterialTheme.typography.bodyLarge,
                color = cs.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = cs.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

/**
 * Minimal Settings screen matching the Minimal Settings screenshot:
 * top-left back arrow, left-aligned circular avatar + bold name + subtle edit pencil,
 * standalone App style card, dividerless grouped card (Appearance, Preferences, Data, Privacy),
 * standalone About this app card, and centered BUILD / Made with ❤️ by Tysence / v1.0.0 footer.
 */
@Composable
private fun MinimalSettingsRootContent(
    state: IsleUiState,
    scrollState: ScrollState,
    displayName: String,
    avatarBitmap: androidx.compose.ui.graphics.ImageBitmap?,
    onBackToToday: (() -> Unit)?,
    onOpenProfile: () -> Unit,
    onOpenAppStyle: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenPreferences: () -> Unit,
    onOpenData: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenAbout: () -> Unit
) {
    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    val cardShape = RoundedCornerShape(22.dp)

    if (onBackToToday != null) {
        BackHandler(onBack = onBackToToday)
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = tokens.screenGutter, vertical = 8.dp)
                .navigationBarsPadding()
        ) {
            if (onBackToToday != null) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .premiumClickable(pressedScale = 0.88f, onClick = onBackToToday)
                        .testTag("minimal_settings_back"),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_navigate_back),
                        tint = cs.onBackground,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 1. Left-aligned circular avatar + bold name + subtle edit pencil (no card box)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .premiumClickable(pressedScale = 0.98f, onClick = onOpenProfile)
                    .padding(vertical = 4.dp)
                    .testTag("settings_profile_card"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = cs.surfaceContainer,
                    border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.7f)),
                    modifier = Modifier.size(60.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (avatarBitmap != null) {
                            Image(
                                bitmap = avatarBitmap,
                                contentDescription = displayName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = displayName,
                                tint = cs.onSurfaceVariant,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = cs.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = stringResource(R.string.settings_edit_profile),
                        tint = cs.onSurfaceVariant.copy(alpha = 0.75f),
                        modifier = Modifier
                            .size(17.dp)
                            .testTag("settings_edit_profile_pill")
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // 2. Standalone "App style" Card
            IsleCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .premiumClickable(pressedScale = 0.98f, onClick = onOpenAppStyle)
                    .testTag("settings_app_style_row"),
                shape = cardShape
            ) {
                val minimalStyleTrailing = if (state.prefs.isObsessionStyleLocked) {
                    stringResource(
                        R.string.app_style_locked_trailing,
                        stringResource(state.prefs.designStyle.labelRes)
                    )
                } else {
                    stringResource(state.prefs.designStyle.labelRes)
                }
                MinimalSettingsListRow(
                    icon = Icons.Outlined.Smartphone,
                    title = stringResource(R.string.settings_app_style_row),
                    trailingValue = minimalStyleTrailing
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 3. Single Grouped Card (no dividers): Appearance, Preferences, Data, Privacy
            IsleCard(
                modifier = Modifier.fillMaxWidth(),
                shape = cardShape
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp)
                ) {
                    MinimalSettingsListRow(
                        icon = Icons.Outlined.Palette,
                        title = stringResource(R.string.settings_card_appearance_title),
                        onClick = onOpenAppearance,
                        modifier = Modifier.testTag("settings_card_appearance")
                    )
                    MinimalSettingsListRow(
                        icon = Icons.Outlined.Tune,
                        title = stringResource(R.string.settings_card_preferences_title),
                        onClick = onOpenPreferences,
                        modifier = Modifier.testTag("settings_card_preferences")
                    )
                    MinimalSettingsListRow(
                        icon = Icons.Outlined.SaveAlt,
                        title = stringResource(R.string.settings_card_data_title),
                        onClick = onOpenData,
                        modifier = Modifier.testTag("settings_card_data")
                    )
                    MinimalSettingsListRow(
                        icon = Icons.Outlined.VerifiedUser,
                        title = stringResource(R.string.settings_card_privacy_title),
                        onClick = onOpenPrivacy,
                        modifier = Modifier.testTag("settings_card_privacy")
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 4. Standalone "About this app" Card
            IsleCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .premiumClickable(pressedScale = 0.98f, onClick = onOpenAbout)
                    .testTag("settings_about_row"),
                shape = cardShape
            ) {
                MinimalSettingsListRow(
                    icon = Icons.Outlined.Info,
                    title = stringResource(R.string.settings_about_row)
                )
            }

            Spacer(modifier = Modifier.height(44.dp))

            // 5. Centered Minimal Brand Footer
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp)
                    .testTag("settings_version_footer"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.minimal_footer_brand),
                    style = MaterialTheme.typography.labelMedium.copy(
                        letterSpacing = 4.sp,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    ),
                    color = cs.onSurfaceVariant.copy(alpha = 0.85f)
                )
                Text(
                    text = stringResource(R.string.minimal_footer_tagline),
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant.copy(alpha = 0.68f),
                    textAlign = TextAlign.Center
                )
                Text(
                    text = stringResource(R.string.about_version_short),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant.copy(alpha = 0.52f)
                )
            }
        }
    }
}

@Composable
private fun MinimalSettingsListRow(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    trailingValue: String? = null,
    onClick: (() -> Unit)? = null
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.premiumClickable(pressedScale = 0.985f, onClick = onClick) else Modifier)
            .heightIn(min = 58.dp)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = cs.onSurfaceVariant,
            modifier = Modifier.size(21.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Medium,
                fontSize = 16.sp
            ),
            color = cs.onSurface,
            modifier = Modifier.weight(1f)
        )
        if (!trailingValue.isNullOrBlank()) {
            Text(
                text = trailingValue,
                style = MaterialTheme.typography.bodyLarge,
                color = cs.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = cs.onSurfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun SettingsGridCard(
    modifier: Modifier,
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val tokens = LocalIsleDesign.current
    IsleCard(
        modifier = modifier
            .heightIn(min = tokens.settingsGridCardHeight)
            .clip(RoundedCornerShape(tokens.gridCardCornerRadius))
            .premiumClickable(pressedScale = 0.96f, onClick = onClick),
        shape = RoundedCornerShape(tokens.gridCardCornerRadius)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = tokens.settingsGridCardHeight)
                .padding(tokens.cardPadding),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(tokens.cookieBadgeSize)
                    .clip(tokens.badgeShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(tokens.iconSize)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
