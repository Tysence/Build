package com.example.ui.screens.settings

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BeachAccess
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Celebration
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.NightsStay
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.outlined.SwipeRight
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ViewWeek
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.IslePreferences
import com.example.domain.discipline.DisciplinePolicy
import com.example.ui.IsleUiState
import com.example.ui.components.ChoiceItem
import com.example.ui.components.ChoicePickerBottomSheet
import com.example.ui.components.ClassicInlineSegmentedPill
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
import com.example.ui.theme.CompletionEffect
import com.example.ui.theme.DesignStyle
import com.example.ui.theme.LanguageMode
import com.example.ui.theme.LocalIsleDesign
import com.example.ui.theme.TrendStartView
import kotlin.math.roundToInt

private enum class PrefsSheet {
    NONE, LANGUAGE, WEEK_START, DAY_START, EFFECT, TREND_OPEN, FOCUS_GOAL, DAILY_GOAL, QUOTES
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PreferencesSubpage(
    state: IsleUiState,
    isDisciplineCommitmentActive: Boolean = false,
    onBack: () -> Unit,
    onLanguageModeChange: (LanguageMode) -> Unit,
    onWeekStartsMondayChange: (Boolean) -> Unit,
    onDayStartHourChange: (Int) -> Unit,
    onCompletionEffectChange: (CompletionEffect) -> Unit,
    onSoundOnCompleteChange: (Boolean) -> Unit,
    onTrendStartViewChange: (TrendStartView) -> Unit,
    onShowActivityOnCardsChange: (Boolean) -> Unit,
    onShowViewSwitcherChange: (Boolean) -> Unit,
    onConnectTheDaysChange: (Boolean) -> Unit,
    onLast12MonthsChange: (Boolean) -> Unit,
    onCompletedLastChange: (Boolean) -> Unit,
    onVacationModeChange: (Boolean) -> Unit,
    onOnlyWithLimitsChange: (Boolean) -> Unit,
    onHideUnderLimitChange: (Boolean) -> Unit,
    onOpenPastDaysFirstChange: (Boolean) -> Unit,
    onFocusEnabledChange: (Boolean) -> Unit,
    onFocusGoalMinutesChange: (Int) -> Unit,
    onDailyGoalChange: (Int) -> Unit,
    onSwipeAppCardsChange: (Boolean) -> Unit,
    onShowProgressOnTodayChange: (Boolean) -> Unit,
    onShowWeekStripChange: (Boolean) -> Unit,
    onQuietOnceDoneChange: (Boolean) -> Unit,
    onShowQuotesChange: (Boolean) -> Unit,
    onCustomQuoteChange: (String) -> Unit
) {
    BackHandler(onBack = onBack)

    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    val prefs = state.prefs
    var activeSheet by remember { mutableStateOf(PrefsSheet.NONE) }

    val dayStartLabel = when (prefs.dayStartHour) {
        2 -> stringResource(R.string.pref_day_start_2am)
        4 -> stringResource(R.string.pref_day_start_4am)
        6 -> stringResource(R.string.pref_day_start_6am)
        else -> stringResource(R.string.pref_day_start_midnight)
    }
    val focusGoalLabel = if (prefs.focusGoalMinutes <= 0) {
        stringResource(R.string.auto_backup_off)
    } else {
        formatDuration(prefs.focusGoalMinutes)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_preferences_subpage"),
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
                title = stringResource(R.string.settings_card_preferences_title),
                subtitle = stringResource(R.string.preferences_subtitle),
                onBack = onBack
            )

            // GENERAL
            SettingsSectionLabel(text = stringResource(R.string.pref_section_general))

            SettingsSectionCard {
                SettingsActionRow(
                    icon = Icons.Outlined.Language,
                    title = stringResource(R.string.settings_language_label),
                    valueText = stringResource(prefs.languageMode.labelRes),
                    onClick = { activeSheet = PrefsSheet.LANGUAGE },
                    modifier = Modifier.testTag("pref_row_language")
                )

                SettingsGroupDivider()

                val weekMonShort = stringResource(R.string.custom_notifications_day_mon_short)
                val weekSunShort = stringResource(R.string.custom_notifications_day_sun_short)
                SettingsActionRow(
                    icon = Icons.Outlined.DateRange,
                    title = stringResource(R.string.settings_week_start_label),
                    valueText = when (tokens.style) {
                        DesignStyle.CLASSIC -> null
                        DesignStyle.MINIMAL -> if (prefs.weekStartsMonday) weekMonShort else weekSunShort
                        DesignStyle.EXPRESS -> if (prefs.weekStartsMonday) {
                            stringResource(R.string.settings_week_monday)
                        } else {
                            stringResource(R.string.settings_week_sunday)
                        }
                    },
                    onClick = {
                        if (tokens.style == DesignStyle.CLASSIC) {
                            onWeekStartsMondayChange(!prefs.weekStartsMonday)
                        } else {
                            activeSheet = PrefsSheet.WEEK_START
                        }
                    },
                    trailing = if (tokens.style == DesignStyle.CLASSIC) {
                        {
                            ClassicInlineSegmentedPill(
                                options = listOf(
                                    true to weekMonShort,
                                    false to weekSunShort
                                ),
                                selected = prefs.weekStartsMonday,
                                onSelect = onWeekStartsMondayChange
                            )
                        }
                    } else {
                        null
                    },
                    modifier = Modifier.testTag("pref_row_week_start")
                )

                SettingsGroupDivider()

                SettingsActionRow(
                    icon = Icons.Outlined.Schedule,
                    title = stringResource(R.string.pref_day_starts),
                    valueText = dayStartLabel,
                    onClick = { activeSheet = PrefsSheet.DAY_START },
                    modifier = Modifier.testTag("pref_row_day_start")
                )

                SettingsGroupDivider()

                SettingsActionRow(
                    icon = Icons.Outlined.Celebration,
                    title = stringResource(R.string.pref_completion_effect),
                    valueText = stringResource(prefs.completionEffect.labelRes),
                    onClick = { activeSheet = PrefsSheet.EFFECT },
                    modifier = Modifier.testTag("pref_row_effect")
                )

                SettingsGroupDivider()

                SettingsActionRow(
                    icon = Icons.AutoMirrored.Outlined.VolumeUp,
                    title = stringResource(R.string.pref_sound_on_complete),
                    onClick = { onSoundOnCompleteChange(!prefs.soundOnComplete) },
                    trailing = {
                        ExpressCookieSwitch(
                            checked = prefs.soundOnComplete,
                            onCheckedChange = onSoundOnCompleteChange,
                            testTag = "switch_sound_complete"
                        )
                    }
                )
            }

            // TREND
            SettingsSectionLabel(text = stringResource(R.string.nav_trend))

            SettingsSectionCard {
                SettingsActionRow(
                    icon = Icons.Outlined.CalendarToday,
                    title = stringResource(R.string.pref_trend_opens_on),
                    valueText = stringResource(prefs.trendStartView.labelRes),
                    onClick = { activeSheet = PrefsSheet.TREND_OPEN },
                    modifier = Modifier.testTag("pref_row_trend_open")
                )

                SettingsGroupDivider()

                SettingsActionRow(
                    icon = Icons.Outlined.ShowChart,
                    title = stringResource(R.string.pref_activity_on_cards),
                    onClick = { onShowActivityOnCardsChange(!prefs.showActivityOnCards) },
                    trailing = {
                        ExpressCookieSwitch(
                            checked = prefs.showActivityOnCards,
                            onCheckedChange = onShowActivityOnCardsChange,
                            testTag = "switch_activity_cards"
                        )
                    }
                )

                SettingsGroupDivider()

                SettingsActionRow(
                    icon = Icons.Outlined.GridView,
                    title = stringResource(R.string.pref_view_switcher),
                    onClick = { onShowViewSwitcherChange(!prefs.showViewSwitcher) },
                    trailing = {
                        ExpressCookieSwitch(
                            checked = prefs.showViewSwitcher,
                            onCheckedChange = onShowViewSwitcherChange,
                            testTag = "switch_view_switcher"
                        )
                    }
                )

                SettingsGroupDivider()

                SettingsActionRow(
                    icon = Icons.Outlined.Tune,
                    title = stringResource(R.string.pref_connect_days),
                    onClick = { onConnectTheDaysChange(!prefs.connectTheDays) },
                    trailing = {
                        ExpressCookieSwitch(
                            checked = prefs.connectTheDays,
                            onCheckedChange = onConnectTheDaysChange,
                            testTag = "switch_connect_days"
                        )
                    }
                )

                SettingsGroupDivider()

                SettingsActionRow(
                    icon = Icons.Outlined.CalendarMonth,
                    title = stringResource(R.string.pref_last_12_months),
                    onClick = { onLast12MonthsChange(!prefs.last12Months) },
                    trailing = {
                        ExpressCookieSwitch(
                            checked = prefs.last12Months,
                            onCheckedChange = onLast12MonthsChange,
                            testTag = "switch_last_12_months"
                        )
                    }
                )

                SettingsGroupDivider()

                SettingsActionRow(
                    icon = Icons.Rounded.SwapVert,
                    title = stringResource(R.string.pref_completed_last),
                    onClick = { onCompletedLastChange(!prefs.completedLast) },
                    trailing = {
                        ExpressCookieSwitch(
                            checked = prefs.completedLast,
                            onCheckedChange = onCompletedLastChange,
                            testTag = "switch_completed_last"
                        )
                    }
                )

                SettingsGroupDivider()

                val vacationDisabledByDiscipline = prefs.disciplineModeEnabled && !prefs.vacationMode
                SettingsActionRow(
                    icon = Icons.Outlined.BeachAccess,
                    title = stringResource(R.string.pref_pause_tracking),
                    subtitle = if (vacationDisabledByDiscipline) {
                        stringResource(R.string.pref_discipline_vacation_locked)
                    } else {
                        null
                    },
                    onClick = {
                        if (!vacationDisabledByDiscipline) {
                            onVacationModeChange(!prefs.vacationMode)
                        }
                    },
                    trailing = {
                        ExpressCookieSwitch(
                            checked = prefs.vacationMode,
                            onCheckedChange = onVacationModeChange,
                            enabled = !state.isVacationLocked && !vacationDisabledByDiscipline,
                            testTag = "settings_vacation_switch"
                        )
                    }
                )

                SettingsGroupDivider()

                SettingsActionRow(
                    icon = Icons.Outlined.EventAvailable,
                    title = stringResource(R.string.pref_only_with_limits),
                    onClick = { onOnlyWithLimitsChange(!prefs.onlyWithLimits) },
                    trailing = {
                        ExpressCookieSwitch(
                            checked = prefs.onlyWithLimits,
                            onCheckedChange = onOnlyWithLimitsChange,
                            testTag = "switch_only_limits"
                        )
                    }
                )

                SettingsGroupDivider()

                SettingsActionRow(
                    icon = Icons.Outlined.VisibilityOff,
                    title = stringResource(R.string.pref_hide_under_limit),
                    onClick = { onHideUnderLimitChange(!prefs.hideUnderLimit) },
                    trailing = {
                        ExpressCookieSwitch(
                            checked = prefs.hideUnderLimit,
                            onCheckedChange = onHideUnderLimitChange,
                            testTag = "switch_hide_under_limit"
                        )
                    }
                )

                SettingsGroupDivider()

                SettingsActionRow(
                    icon = Icons.Outlined.History,
                    title = stringResource(R.string.pref_open_past_days_first),
                    onClick = { onOpenPastDaysFirstChange(!prefs.openPastDaysFirst) },
                    trailing = {
                        ExpressCookieSwitch(
                            checked = prefs.openPastDaysFirst,
                            onCheckedChange = onOpenPastDaysFirstChange,
                            testTag = "switch_open_past_first"
                        )
                    }
                )
            }

            // FEATURES
            SettingsSectionLabel(text = stringResource(R.string.pref_section_features))

            SettingsSectionCard {
                SettingsActionRow(
                    icon = Icons.Outlined.Timer,
                    title = stringResource(R.string.pref_focus),
                    onClick = { onFocusEnabledChange(!prefs.focusEnabled) },
                    trailing = {
                        ExpressCookieSwitch(
                            checked = prefs.focusEnabled,
                            onCheckedChange = onFocusEnabledChange,
                            testTag = "switch_focus"
                        )
                    }
                )

                SettingsGroupDivider()

                SettingsActionRow(
                    icon = Icons.Outlined.TrackChanges,
                    title = stringResource(R.string.pref_focus_goal),
                    valueText = focusGoalLabel,
                    onClick = { activeSheet = PrefsSheet.FOCUS_GOAL },
                    modifier = Modifier.testTag("pref_row_focus_goal")
                )

                SettingsGroupDivider()

                SettingsActionRow(
                    icon = Icons.Outlined.FilterList,
                    title = stringResource(R.string.settings_daily_goal),
                    valueText = formatDuration(prefs.dailyGoalMinutes),
                    onClick = { activeSheet = PrefsSheet.DAILY_GOAL },
                    modifier = Modifier.testTag("pref_row_daily_goal")
                )

                SettingsGroupDivider()

                SettingsActionRow(
                    icon = Icons.Outlined.SwipeRight,
                    title = stringResource(R.string.pref_swipe_cards),
                    onClick = { onSwipeAppCardsChange(!prefs.swipeAppCards) },
                    trailing = {
                        ExpressCookieSwitch(
                            checked = prefs.swipeAppCards,
                            onCheckedChange = onSwipeAppCardsChange,
                            testTag = "switch_swipe_cards"
                        )
                    }
                )

                SettingsGroupDivider()

                SettingsActionRow(
                    icon = Icons.Outlined.AutoAwesome,
                    title = stringResource(R.string.pref_progress_on_trend),
                    onClick = { onShowProgressOnTodayChange(!prefs.showProgressOnToday) },
                    trailing = {
                        ExpressCookieSwitch(
                            checked = prefs.showProgressOnToday,
                            onCheckedChange = onShowProgressOnTodayChange,
                            testTag = "switch_progress_trend"
                        )
                    }
                )

                SettingsGroupDivider()

                SettingsActionRow(
                    icon = Icons.Outlined.ViewWeek,
                    title = stringResource(R.string.pref_week_strip),
                    onClick = { onShowWeekStripChange(!prefs.showWeekStrip) },
                    trailing = {
                        ExpressCookieSwitch(
                            checked = prefs.showWeekStrip,
                            onCheckedChange = onShowWeekStripChange,
                            testTag = "switch_week_strip"
                        )
                    }
                )

                SettingsGroupDivider()

                SettingsActionRow(
                    icon = Icons.Outlined.NightsStay,
                    title = stringResource(R.string.pref_quiet_once_done),
                    onClick = { onQuietOnceDoneChange(!prefs.quietOnceDone) },
                    trailing = {
                        ExpressCookieSwitch(
                            checked = prefs.quietOnceDone,
                            onCheckedChange = onQuietOnceDoneChange,
                            testTag = "switch_quiet_once_done"
                        )
                    }
                )

                if (tokens.style != DesignStyle.MINIMAL) {
                    SettingsGroupDivider()
                    SettingsActionRow(
                        icon = Icons.Outlined.FormatQuote,
                        title = stringResource(R.string.pref_quotes),
                        valueText = if (!prefs.showQuotes) {
                            stringResource(R.string.auto_backup_off)
                        } else if (prefs.customQuote.isNotBlank()) {
                            stringResource(R.string.pref_quotes_custom)
                        } else {
                            stringResource(R.string.pref_quotes_on)
                        },
                        onClick = { activeSheet = PrefsSheet.QUOTES },
                        modifier = Modifier.testTag("pref_row_quotes")
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    when (activeSheet) {
        PrefsSheet.NONE -> Unit

        PrefsSheet.LANGUAGE -> ChoicePickerBottomSheet(
            title = stringResource(R.string.settings_language_label),
            items = LanguageMode.entries.map { ChoiceItem(it, stringResource(it.labelRes)) },
            selected = prefs.languageMode,
            onSelect = onLanguageModeChange,
            onDismiss = { activeSheet = PrefsSheet.NONE }
        )

        PrefsSheet.WEEK_START -> ChoicePickerBottomSheet(
            title = stringResource(R.string.settings_week_start_label),
            items = listOf(
                ChoiceItem(false, stringResource(R.string.settings_week_sunday)),
                ChoiceItem(true, stringResource(R.string.settings_week_monday))
            ),
            selected = prefs.weekStartsMonday,
            onSelect = onWeekStartsMondayChange,
            onDismiss = { activeSheet = PrefsSheet.NONE }
        )

        PrefsSheet.DAY_START -> ChoicePickerBottomSheet(
            title = stringResource(R.string.pref_day_starts),
            items = listOf(
                ChoiceItem(0, stringResource(R.string.pref_day_start_midnight)),
                ChoiceItem(2, stringResource(R.string.pref_day_start_2am)),
                ChoiceItem(4, stringResource(R.string.pref_day_start_4am)),
                ChoiceItem(6, stringResource(R.string.pref_day_start_6am))
            ),
            selected = prefs.dayStartHour,
            onSelect = onDayStartHourChange,
            onDismiss = { activeSheet = PrefsSheet.NONE }
        )

        PrefsSheet.EFFECT -> ChoicePickerBottomSheet(
            title = stringResource(R.string.pref_completion_effect),
            items = CompletionEffect.entries.map { ChoiceItem(it, stringResource(it.labelRes)) },
            selected = prefs.completionEffect,
            onSelect = onCompletionEffectChange,
            onDismiss = { activeSheet = PrefsSheet.NONE }
        )

        PrefsSheet.TREND_OPEN -> ChoicePickerBottomSheet(
            title = stringResource(R.string.pref_trend_opens_on),
            items = TrendStartView.entries.map { ChoiceItem(it, stringResource(it.labelRes)) },
            selected = prefs.trendStartView,
            onSelect = onTrendStartViewChange,
            onDismiss = { activeSheet = PrefsSheet.NONE }
        )

        PrefsSheet.FOCUS_GOAL -> {
            var draftFocusMinutes by remember(prefs.focusGoalMinutes) {
                mutableIntStateOf(prefs.focusGoalMinutes)
            }
            val focusPresets = listOf(0, 15, 25, 45, 60, 90)
            ModalBottomSheet(
                onDismissRequest = { activeSheet = PrefsSheet.NONE },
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
                            .padding(bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.pref_focus_goal),
                            style = MaterialTheme.typography.titleLarge,
                            color = cs.onSurface
                        )
                        Surface(
                            shape = CircleShape,
                            color = cs.primaryContainer
                        ) {
                            Text(
                                text = if (draftFocusMinutes <= 0) {
                                    stringResource(R.string.auto_backup_off)
                                } else {
                                    formatDuration(draftFocusMinutes)
                                },
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = cs.primary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.pref_focus_timer_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        focusPresets.forEach { preset ->
                            val selected = draftFocusMinutes == preset
                            Surface(
                                onClick = { draftFocusMinutes = preset },
                                shape = CircleShape,
                                color = if (selected) cs.primary else cs.surfaceContainer,
                                modifier = Modifier.testTag("pref_focus_preset_$preset")
                            ) {
                                Text(
                                    text = if (preset == 0) {
                                        stringResource(R.string.auto_backup_off)
                                    } else {
                                        formatDuration(preset)
                                    },
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (selected) cs.onPrimary else cs.onSurface,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                                )
                            }
                        }
                    }

                    CustomDurationPicker(
                        totalMinutes = draftFocusMinutes,
                        minTotalMinutes = 0,
                        maxTotalMinutes = IslePreferences.MAX_FOCUS_TIMER_MINUTES,
                        minuteStep = 5,
                        onTotalMinutesChange = { draftFocusMinutes = it },
                        testTagPrefix = "pref_focus_custom"
                    )

                    val saveFocusInteraction = remember { MutableInteractionSource() }
                    Button(
                        onClick = {
                            onFocusGoalMinutesChange(draftFocusMinutes)
                            activeSheet = PrefsSheet.NONE
                        },
                        interactionSource = saveFocusInteraction,
                        shape = RoundedCornerShape(tokens.pillCornerRadius),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(tokens.primaryButtonHeight)
                            .motionButtonPress(saveFocusInteraction)
                            .testTag("settings_focus_timer_save")
                    ) {
                        Text(stringResource(R.string.settings_profile_save))
                    }
                }
                }
            }
        }

        PrefsSheet.DAILY_GOAL -> {
            val maxAllowedGoal = if (prefs.disciplineModeEnabled) {
                DisciplinePolicy.MAX_DISCIPLINE_DAILY_LIMIT_MINUTES
            } else {
                IslePreferences.MAX_DAILY_LIMIT_MINUTES
            }
            var draftLimitMinutes by remember(prefs.dailyGoalMinutes, maxAllowedGoal) {
                mutableIntStateOf(
                    prefs.dailyGoalMinutes.coerceIn(IslePreferences.MIN_DAILY_LIMIT_MINUTES, maxAllowedGoal)
                )
            }
            val limitPresets = listOf(60, 120, 180, 240, 360, 480)
            ModalBottomSheet(
                onDismissRequest = { activeSheet = PrefsSheet.NONE },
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
                            .padding(bottom = 28.dp),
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
                        text = stringResource(R.string.settings_daily_goal_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant
                    )
                    if (prefs.disciplineModeEnabled) {
                        Text(
                            text = stringResource(R.string.pref_discipline_daily_limit_max),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.primary
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        limitPresets.filter { it <= maxAllowedGoal }.forEach { preset ->
                            val selected = draftLimitMinutes == preset
                            Surface(
                                onClick = { draftLimitMinutes = preset },
                                shape = CircleShape,
                                color = if (selected) cs.primary else cs.surfaceContainer,
                                modifier = Modifier.testTag("pref_limit_preset_$preset")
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
                        testTagPrefix = "pref_daily_limit_custom"
                    )

                    if (maxAllowedGoal > IslePreferences.MIN_DAILY_LIMIT_MINUTES) {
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
                            modifier = Modifier.testTag("settings_goal_slider")
                        )
                    }

                    val saveLimitInteraction = remember { MutableInteractionSource() }
                    Button(
                        onClick = {
                            onDailyGoalChange(draftLimitMinutes.coerceAtMost(maxAllowedGoal))
                            activeSheet = PrefsSheet.NONE
                        },
                        interactionSource = saveLimitInteraction,
                        shape = RoundedCornerShape(tokens.pillCornerRadius),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(tokens.primaryButtonHeight)
                            .motionButtonPress(saveLimitInteraction)
                            .testTag("settings_daily_limit_save")
                    ) {
                        Text(stringResource(R.string.settings_profile_save))
                    }
                }
                }
            }
        }

        PrefsSheet.QUOTES -> {
            var draftQuote by remember(prefs.customQuote) { mutableStateOf(prefs.customQuote) }
            ModalBottomSheet(
                onDismissRequest = { activeSheet = PrefsSheet.NONE },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = cs.surface,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            ) {
                MotionSheetContent {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .padding(bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.pref_quotes),
                            style = MaterialTheme.typography.titleLarge,
                            color = cs.onSurface
                        )
                        SettingsActionRow(
                            icon = Icons.Outlined.FormatQuote,
                            title = stringResource(R.string.pref_quotes_show_toggle),
                            onClick = { onShowQuotesChange(!prefs.showQuotes) },
                            trailing = {
                                ExpressCookieSwitch(
                                    checked = prefs.showQuotes,
                                    onCheckedChange = onShowQuotesChange
                                )
                            }
                        )
                        OutlinedTextField(
                            value = draftQuote,
                            onValueChange = { if (it.length <= 120) draftQuote = it },
                            label = { Text(stringResource(R.string.pref_quotes_custom_label)) },
                            placeholder = { Text(stringResource(R.string.pref_quotes_custom_hint)) },
                            singleLine = false,
                            maxLines = 3,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            if (draftQuote.isNotBlank()) {
                                TextButton(
                                    onClick = {
                                        draftQuote = ""
                                        onCustomQuoteChange("")
                                    }
                                ) {
                                    Text(stringResource(R.string.pref_quotes_use_default))
                                }
                            }
                            val saveQuoteInteraction = remember { MutableInteractionSource() }
                            Button(
                                onClick = {
                                    onCustomQuoteChange(draftQuote)
                                    activeSheet = PrefsSheet.NONE
                                },
                                interactionSource = saveQuoteInteraction,
                                shape = CircleShape,
                                modifier = Modifier.motionButtonPress(saveQuoteInteraction)
                            ) {
                                Text(stringResource(R.string.settings_profile_save))
                            }
                        }
                    }
                }
            }
        }
    }
}
