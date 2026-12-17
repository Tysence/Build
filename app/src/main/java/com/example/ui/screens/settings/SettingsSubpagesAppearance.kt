package com.example.ui.screens.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.discipline.DisciplineEnforcementLevel
import com.example.domain.discipline.DisciplinePolicy
import com.example.domain.discipline.DisciplineUiState
import com.example.ui.IsleUiState
import com.example.ui.screens.discipline.DisciplineDisableBlockedDialog
import com.example.ui.screens.discipline.DisciplineDisableConfirmDialog
import com.example.ui.screens.discipline.DisciplineEnableBlockedDialog
import com.example.ui.screens.discipline.DisciplineEnableConfirmDialog
import com.example.ui.screens.discipline.DisciplineVacationBlockedDialog
import com.example.ui.components.AccentColorPickerSheet
import com.example.ui.components.BuildAppIconMark
import com.example.ui.components.ChoiceItem
import com.example.ui.components.ChoicePickerBottomSheet
import com.example.ui.components.ExpressCookieSwitch
import com.example.ui.components.MotionSheetContent
import com.example.ui.components.SettingsActionRow
import com.example.ui.components.SettingsGroupDivider
import com.example.ui.components.SettingsSectionCard
import com.example.ui.components.SettingsSectionLabel
import com.example.ui.components.SettingsSubpageHeader
import com.example.ui.components.premiumClickable
import com.example.ui.components.premiumSelectionScale
import com.example.ui.theme.AccentOption
import com.example.ui.theme.AppIconColorMode
import com.example.ui.theme.BackgroundStyle
import com.example.ui.theme.CheckStyle
import com.example.ui.theme.ColorThemePreset
import com.example.ui.theme.DesignStyle
import com.example.ui.theme.LocalIsleDesign
import com.example.ui.theme.ThemeMode

private enum class AppearancePicker {
    NONE, THEME, COLOR_THEME, ACCENT, APP_ICON_COLOR, BACKGROUND, CHECK_STYLE
}

@Composable
fun AppearanceSubpage(
    state: IsleUiState,
    disciplineState: DisciplineUiState = DisciplineUiState(),
    onBack: () -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onColorThemeChange: (ColorThemePreset) -> Unit,
    onAccentOptionChange: (AccentOption) -> Unit,
    onCustomAccentColorChange: (Int) -> Unit,
    onAppIconColorModeChange: (AppIconColorMode) -> Unit,
    onBackgroundStyleChange: (BackgroundStyle) -> Unit,
    onCheckStyleChange: (CheckStyle) -> Unit,
    onOpenWidgets: () -> Unit,
    onOpenCustomReminder: () -> Unit,
    onReduceMotionChange: (Boolean) -> Unit,
    onHighGraphicIslandChange: (Boolean) -> Unit,
    onToggleDisciplineMode: (Boolean) -> Unit = {},
    onOpenDiscipline: () -> Unit = {}
) {
    BackHandler(onBack = onBack)

    val tokens = LocalIsleDesign.current
    var picker by remember { mutableStateOf(AppearancePicker.NONE) }
    var showDisciplineEnableConfirm by remember { mutableStateOf(false) }
    var showDisciplineVacationBlocked by remember { mutableStateOf(false) }
    var showDisciplineDisableConfirm by remember { mutableStateOf(false) }
    var showDisciplineEnableBlocked by remember { mutableStateOf(false) }
    var showDisciplineDisableBlocked by remember { mutableStateOf(false) }

    val handleDisciplineToggle: (Boolean) -> Unit = { desired ->
        if (desired) {
            when {
                disciplineState.isVacationModeActive -> showDisciplineVacationBlocked = true
                !DisciplinePolicy.canEnableDiscipline(disciplineState.dailyLimitMinutes) -> showDisciplineEnableBlocked = true
                else -> showDisciplineEnableConfirm = true
            }
        } else {
            if (!disciplineState.canDisableDiscipline) {
                showDisciplineDisableBlocked = true
            } else {
                showDisciplineDisableConfirm = true
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_appearance_subpage"),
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
                title = stringResource(R.string.settings_card_appearance_title),
                subtitle = stringResource(R.string.appearance_subtitle),
                onBack = onBack
            )

            Spacer(modifier = Modifier.height(if (tokens.style == DesignStyle.CLASSIC) 4.dp else 14.dp))

            SettingsSectionCard {
                SettingsActionRow(
                    icon = Icons.Outlined.Contrast,
                    title = stringResource(R.string.settings_theme_label),
                    valueText = stringResource(state.prefs.themeMode.labelRes),
                    onClick = { picker = AppearancePicker.THEME },
                    modifier = Modifier.testTag("appearance_row_theme")
                )

                SettingsGroupDivider()

                SettingsActionRow(
                    icon = Icons.Outlined.Palette,
                    title = stringResource(R.string.appearance_color_theme),
                    valueText = stringResource(state.prefs.colorThemePreset.labelRes),
                    onClick = { picker = AppearancePicker.COLOR_THEME },
                    modifier = Modifier.testTag("appearance_row_color_theme")
                )

                SettingsGroupDivider()

                SettingsActionRow(
                    icon = Icons.Outlined.ColorLens,
                    title = stringResource(R.string.settings_accent_label),
                    onClick = { picker = AppearancePicker.ACCENT },
                    modifier = Modifier.testTag("appearance_row_accent"),
                    trailing = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(tokens.badgeShape)
                                    .background(state.prefs.resolvedAccentColor)
                            )
                            if (tokens.style != DesignStyle.EXPRESS) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                )

                SettingsGroupDivider()

                SettingsActionRow(
                    icon = Icons.Outlined.Apps,
                    title = stringResource(R.string.appearance_app_icon_color),
                    valueText = stringResource(state.prefs.appIconColorMode.labelRes),
                    onClick = { picker = AppearancePicker.APP_ICON_COLOR },
                    modifier = Modifier.testTag("appearance_row_app_icon_color"),
                    trailing = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(state.prefs.appIconColorMode.labelRes),
                                style = MaterialTheme.typography.titleSmall,
                                color = if (tokens.style == DesignStyle.EXPRESS) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                            BuildAppIconMark(
                                size = 32.dp,
                                overrideColorMode = state.prefs.appIconColorMode,
                                accentColorOverride = state.prefs.resolvedAccentColor,
                                showGlow = false
                            )
                            if (tokens.style != DesignStyle.EXPRESS) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                )

                SettingsGroupDivider()

                SettingsActionRow(
                    icon = Icons.Outlined.Wallpaper,
                    title = stringResource(R.string.settings_background_label),
                    valueText = stringResource(state.prefs.backgroundStyle.labelRes),
                    onClick = { picker = AppearancePicker.BACKGROUND },
                    modifier = Modifier.testTag("appearance_row_background")
                )

                SettingsGroupDivider()

                SettingsActionRow(
                    icon = Icons.Outlined.CheckBox,
                    title = stringResource(R.string.appearance_check_style),
                    valueText = stringResource(state.prefs.checkStyle.labelRes),
                    onClick = { picker = AppearancePicker.CHECK_STYLE },
                    modifier = Modifier.testTag("appearance_row_check_style")
                )
            }

            // DISCIPLINE MODE (Obsession Mode is accessible exclusively inside Discipline Status & Controls)
            SettingsSectionLabel(text = stringResource(R.string.discipline_mode_section_title))

            SettingsSectionCard {
                SettingsActionRow(
                    icon = Icons.Outlined.Shield,
                    title = stringResource(R.string.discipline_mode_title),
                    subtitle = stringResource(R.string.discipline_mode_desc),
                    onClick = { handleDisciplineToggle(!disciplineState.disciplineEnabled) },
                    trailing = {
                        ExpressCookieSwitch(
                            checked = disciplineState.disciplineEnabled,
                            onCheckedChange = handleDisciplineToggle,
                            testTag = "switch_discipline_mode"
                        )
                    },
                    modifier = Modifier.testTag("appearance_row_discipline_mode")
                )

                AnimatedVisibility(
                    visible = disciplineState.disciplineEnabled,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        SettingsGroupDivider()

                        val dashboardSubtitle = when {
                            disciplineState.obsessionEnabled ->
                                stringResource(R.string.discipline_dashboard_row_subtitle_obsession)
                            disciplineState.enforcementLevel == DisciplineEnforcementLevel.PARTIAL_PERMISSIONS_MISSING ->
                                stringResource(R.string.discipline_dashboard_row_subtitle_permissions)
                            else ->
                                stringResource(R.string.discipline_dashboard_row_subtitle_active)
                        }

                        SettingsActionRow(
                            icon = Icons.Outlined.Tune,
                            title = stringResource(R.string.discipline_dashboard_row_title),
                            subtitle = dashboardSubtitle,
                            onClick = onOpenDiscipline,
                            modifier = Modifier.testTag("appearance_row_discipline_dashboard")
                        )
                    }
                }
            }

            SettingsSectionLabel(text = stringResource(R.string.appearance_widgets_title))

            SettingsSectionCard {
                SettingsActionRow(
                    icon = Icons.Outlined.Widgets,
                    title = stringResource(R.string.appearance_widgets_title),
                    subtitle = stringResource(R.string.appearance_widgets_row_subtitle),
                    onClick = onOpenWidgets,
                    modifier = Modifier.testTag("appearance_row_widgets")
                )
            }

            SettingsSectionLabel(text = stringResource(R.string.settings_custom_notifications_row))

            val activeRemindersCount = remember(state.customNotifications) {
                state.customNotifications.count { it.isEnabled }
            }
            SettingsSectionCard {
                SettingsActionRow(
                    icon = Icons.Outlined.NotificationsActive,
                    title = stringResource(R.string.settings_custom_notifications_row),
                    subtitle = if (activeRemindersCount > 0) {
                        stringResource(
                            R.string.settings_custom_notifications_active_count,
                            activeRemindersCount
                        )
                    } else {
                        stringResource(R.string.settings_custom_notifications_subtitle)
                    },
                    onClick = onOpenCustomReminder,
                    modifier = Modifier.testTag("settings_custom_notifications_row")
                )
            }

            SettingsSectionLabel(text = stringResource(R.string.appearance_section_performance))

            SettingsSectionCard {
                SettingsActionRow(
                    icon = Icons.Outlined.Speed,
                    title = stringResource(R.string.appearance_reduce_animations),
                    subtitle = stringResource(R.string.appearance_reduce_animations_desc),
                    onClick = { onReduceMotionChange(!state.prefs.reduceMotion) },
                    trailing = {
                        ExpressCookieSwitch(
                            checked = state.prefs.reduceMotion,
                            onCheckedChange = onReduceMotionChange,
                            testTag = "switch_reduce_animations"
                        )
                    }
                )

                SettingsGroupDivider()

                SettingsActionRow(
                    icon = Icons.Outlined.AutoAwesome,
                    title = stringResource(R.string.appearance_ambient_particles),
                    subtitle = stringResource(R.string.appearance_ambient_particles_desc),
                    onClick = { onHighGraphicIslandChange(!state.prefs.highGraphicIslandEnabled) },
                    trailing = {
                        ExpressCookieSwitch(
                            checked = state.prefs.highGraphicIslandEnabled,
                            onCheckedChange = onHighGraphicIslandChange,
                            testTag = "switch_high_graphic_island"
                        )
                    }
                )
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    when (picker) {
        AppearancePicker.NONE -> Unit

        AppearancePicker.THEME -> ChoicePickerBottomSheet(
            title = stringResource(R.string.settings_theme_label),
            items = ThemeMode.entries.map { ChoiceItem(it, stringResource(it.labelRes)) },
            selected = state.prefs.themeMode,
            onSelect = onThemeModeChange,
            onDismiss = { picker = AppearancePicker.NONE }
        )

        AppearancePicker.COLOR_THEME -> ChoicePickerBottomSheet(
            title = stringResource(R.string.appearance_color_theme),
            items = ColorThemePreset.entries.map { ChoiceItem(it, stringResource(it.labelRes)) },
            selected = state.prefs.colorThemePreset,
            onSelect = onColorThemeChange,
            onDismiss = { picker = AppearancePicker.NONE }
        )

        AppearancePicker.APP_ICON_COLOR -> AppIconColorPickerSheet(
            selectedMode = state.prefs.appIconColorMode,
            accentColor = state.prefs.resolvedAccentColor,
            onSelect = { mode ->
                onAppIconColorModeChange(mode)
                picker = AppearancePicker.NONE
            },
            onDismiss = { picker = AppearancePicker.NONE }
        )

        AppearancePicker.BACKGROUND -> ChoicePickerBottomSheet(
            title = stringResource(R.string.settings_background_label),
            items = BackgroundStyle.entries.map { ChoiceItem(it, stringResource(it.labelRes)) },
            selected = state.prefs.backgroundStyle,
            onSelect = onBackgroundStyleChange,
            onDismiss = { picker = AppearancePicker.NONE }
        )

        AppearancePicker.CHECK_STYLE -> ChoicePickerBottomSheet(
            title = stringResource(R.string.appearance_check_style),
            items = CheckStyle.entries.map { ChoiceItem(it, stringResource(it.labelRes)) },
            selected = state.prefs.checkStyle,
            onSelect = onCheckStyleChange,
            onDismiss = { picker = AppearancePicker.NONE }
        )

        AppearancePicker.ACCENT -> AccentColorPickerSheet(
            currentColor = state.prefs.resolvedAccentColor,
            isDefaultSelected = state.prefs.customAccentColorArgb == 0 &&
                state.prefs.accentOption == AccentOption.LAVENDER,
            onSelectDefault = {
                onAccentOptionChange(AccentOption.LAVENDER)
            },
            onSelectColorArgb = onCustomAccentColorChange,
            onDismiss = { picker = AppearancePicker.NONE }
        )
    }

    if (showDisciplineVacationBlocked) {
        DisciplineVacationBlockedDialog(
            onDismiss = { showDisciplineVacationBlocked = false }
        )
    }

    if (showDisciplineEnableBlocked) {
        DisciplineEnableBlockedDialog(
            currentLimitMinutes = disciplineState.dailyLimitMinutes,
            onDismiss = { showDisciplineEnableBlocked = false }
        )
    }

    if (showDisciplineEnableConfirm) {
        DisciplineEnableConfirmDialog(
            onConfirm = {
                showDisciplineEnableConfirm = false
                onToggleDisciplineMode(true)
            },
            onDismiss = { showDisciplineEnableConfirm = false }
        )
    }

    if (showDisciplineDisableBlocked) {
        DisciplineDisableBlockedDialog(
            usedPercent = disciplineState.dailyUsagePercent,
            onDismiss = { showDisciplineDisableBlocked = false }
        )
    }

    if (showDisciplineDisableConfirm) {
        DisciplineDisableConfirmDialog(
            onConfirm = {
                showDisciplineDisableConfirm = false
                onToggleDisciplineMode(false)
            },
            onDismiss = { showDisciplineDisableConfirm = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppIconColorPickerSheet(
    selectedMode: AppIconColorMode,
    accentColor: Color,
    onSelect: (AppIconColorMode) -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = cs.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        val motion = tokens.motion
        MotionSheetContent {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 26.dp)
                    .navigationBarsPadding()
                    .testTag("app_icon_color_picker_sheet"),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = stringResource(R.string.appearance_app_icon_color),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = cs.onSurface
                    )
                    Text(
                        text = stringResource(R.string.appearance_app_icon_color_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                AppIconColorMode.entries.forEach { mode ->
                    val isSelected = mode == selectedMode
                    val cardColor by animateColorAsState(
                        targetValue = if (isSelected) cs.primaryContainer.copy(alpha = 0.52f) else cs.surfaceContainer,
                        animationSpec = motion.colorSpec,
                        label = "icon_mode_bg_${mode.name}"
                    )
                    val borderColor by animateColorAsState(
                        targetValue = if (isSelected) cs.primary else cs.outlineVariant.copy(alpha = 0.65f),
                        animationSpec = motion.colorSpec,
                        label = "icon_mode_border_${mode.name}"
                    )
                    val shape = RoundedCornerShape(20.dp)

                    Surface(
                        shape = shape,
                        color = cardColor,
                        border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor),
                        modifier = Modifier
                            .fillMaxWidth()
                            .premiumSelectionScale(isSelected, selectedScale = 1.015f)
                            .clip(shape)
                            .premiumClickable(pressedScale = 0.97f) { onSelect(mode) }
                            .testTag("app_icon_color_option_${mode.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            BuildAppIconMark(
                                size = 46.dp,
                                overrideColorMode = mode,
                                accentColorOverride = accentColor,
                                showGlow = false
                            )

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = stringResource(mode.labelRes),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (isSelected) cs.primary else cs.onSurface
                                )
                                Text(
                                    text = stringResource(mode.descRes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant
                                )
                            }

                            AnimatedVisibility(
                                visible = isSelected,
                                enter = scaleIn(animationSpec = motion.popSpring) + fadeIn(animationSpec = motion.fastFloatTween),
                                exit = scaleOut(animationSpec = motion.fastFloatTween) + fadeOut(animationSpec = motion.fastFloatTween),
                                label = "icon_mode_check_${mode.name}"
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(cs.primary),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = cs.onPrimary,
                                        modifier = Modifier.size(16.dp)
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
