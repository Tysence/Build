package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.FocusBackgroundPreset
import com.example.domain.FocusMode
import com.example.domain.FocusSessionPolicy
import com.example.domain.FocusSessionState
import com.example.domain.FocusTimerStyle
import com.example.domain.IslandEconomy
import java.io.File
import com.example.domain.TimeOfDayOverride
import com.example.domain.VacationLockState
import com.example.domain.focused.BrowserFilterMode
import com.example.domain.focused.FocusedContentSettings
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.AccentOption
import com.example.ui.theme.AppIconColorMode
import com.example.ui.theme.AutoBackupFrequency
import com.example.ui.theme.BackgroundStyle
import com.example.ui.theme.CheckStyle
import com.example.ui.theme.ColorThemePreset
import com.example.ui.theme.CompletionEffect
import com.example.ui.theme.DesignStyle
import com.example.ui.theme.LanguageMode
import com.example.ui.theme.ThemeMode
import com.example.ui.theme.TrendStartView
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.isleDataStore: DataStore<Preferences> by preferencesDataStore(name = "isle_prefs")

data class ClaimedFocusCompletion(
    val minutes: Int,
    val sessionName: String,
    val endedAtMs: Long,
    val coinsEarned: Int = 0,
    val energyEarned: Int = 0
)

data class FlowtimeStopResult(
    val startedAtMs: Long,
    val endedAtMs: Long,
    val elapsedSeconds: Int,
    val sessionName: String,
    val coinsEarned: Int,
    val energyEarned: Int
)

data class PendingDailyCelebration(
    val dateIso: String,
    val energyBanked: Int,
    val coinsEarned: Int
)

data class IslePrefsState(
    val onboardingCompleted: Boolean = false,
    val dailyGoalMinutes: Int = 180,
    val vacationMode: Boolean = false,
    val vacationLockedUntil: Long = 0L,
    val vacationLockedUntilElapsed: Long = 0L,
    val vacationLockBootCount: Int = -1,
    val vacationDayIso: String = "",
    val weekStartsMonday: Boolean = false,
    // Profile
    val profileName: String = "",
    val profilePhotoPath: String = "",
    // Economy (real_coins & real_banked_energy keys preserved)
    val bankedEnergy: Int = 0,
    val coins: Int = 0,
    val islandExpansionRing: Int = 0,
    val lastProcessedDateIso: String = "",
    // Celebrations
    val pendingCelebrationEnergy: Int = 0,
    val pendingCelebrationCoins: Int = 0,
    val pendingCelebrationDateIso: String = "",
    // Appearance preferences — Classic Dark Lavender is the default
    val designStyle: DesignStyle = DesignStyle.CLASSIC,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val colorThemePreset: ColorThemePreset = ColorThemePreset.BUILD,
    val accentOption: AccentOption = AccentOption.LAVENDER,
    val customAccentColorArgb: Int = 0,
    val appIconColorMode: AppIconColorMode = AppIconColorMode.DEFAULT,
    val backgroundStyle: BackgroundStyle = BackgroundStyle.SOLID,
    val checkStyle: CheckStyle = CheckStyle.SQUARE,
    val reduceMotion: Boolean = false,
    val ambientParticlesEnabled: Boolean = true,
    val highGraphicIslandEnabled: Boolean = true,
    val languageMode: LanguageMode = LanguageMode.SYSTEM,
    val timeOverride: TimeOfDayOverride = TimeOfDayOverride.AUTO,
    // General & behavior preferences
    val dayStartHour: Int = 0,
    val completionEffect: CompletionEffect = CompletionEffect.CONFETTI,
    val soundOnComplete: Boolean = true,
    // Trend & Stats display preferences
    val trendStartView: TrendStartView = TrendStartView.LAST_USED,
    val lastTrendRange: String = "WEEK",
    val showActivityOnCards: Boolean = true,
    val showViewSwitcher: Boolean = true,
    val connectTheDays: Boolean = false,
    val last12Months: Boolean = false,
    val completedLast: Boolean = false,
    val onlyWithLimits: Boolean = false,
    val hideUnderLimit: Boolean = false,
    val openPastDaysFirst: Boolean = false,
    // Features preferences
    val focusEnabled: Boolean = true,
    val focusGoalMinutes: Int = 25,
    val swipeAppCards: Boolean = false,
    val showProgressOnToday: Boolean = true,
    val showWeekStrip: Boolean = true,
    val quietOnceDone: Boolean = true,
    val showQuotes: Boolean = true,
    val customQuote: String = "",
    // Data & Privacy preferences
    val autoBackupFrequency: AutoBackupFrequency = AutoBackupFrequency.OFF,
    val lastAutoBackupEpochMs: Long = 0L,
    val lastAutoBackupUri: String = "",
    // Persisted Focus Time session
    val focusSessionEndAtMs: Long = 0L,
    val focusSessionMinutes: Int = 0,
    val focusSessionPausedRemainingMs: Long = 0L,
    val focusSessionRewardClaimed: Boolean = false,
    val focusSessionName: String = "",
    val focusSessionIsFlowtime: Boolean = false,
    val focusSessionStartedAtMs: Long = 0L,
    val focusSessionPausedElapsedMs: Long = 0L,
    // Focus Time customization
    val focusQuote: String = "",
    val focusTimerStyle: FocusTimerStyle = FocusTimerStyle.CIRCLE,
    val focusBackgroundPreset: FocusBackgroundPreset = FocusBackgroundPreset.DEFAULT,
    val focusCustomBackgroundPath: String = "",
    val focusDefaultMode: FocusMode = FocusMode.TIMER,
    // One-time Accessibility permission prompt tracking
    val guardPermissionPrompted: Boolean = false,
    // Focused Content permanent restriction settings (independent of Focus Sessions & Vacation)
    val focusedYoutubeEnabled: Boolean = false,
    val focusedYoutubeBlockShorts: Boolean = true,
    val focusedYoutubeApprovedChannelsOnly: Boolean = false,
    val focusedSocialEnabled: Boolean = false,
    val focusedInstagramBlockReels: Boolean = false,
    val focusedFacebookBlockReels: Boolean = false,
    val focusedSnapchatBlockSpotlight: Boolean = false,
    val focusedBrowserEnabled: Boolean = false,
    val focusedBrowserMode: BrowserFilterMode = BrowserFilterMode.BLOCKLIST,
    val focusedAccessibilityExplained: Boolean = false
) {
    val focusedContentSettings: FocusedContentSettings
        get() = FocusedContentSettings(
            youtubeEnabled = focusedYoutubeEnabled,
            youtubeBlockShorts = focusedYoutubeBlockShorts,
            youtubeApprovedChannelsOnly = focusedYoutubeApprovedChannelsOnly,
            socialEnabled = focusedSocialEnabled,
            instagramBlockReels = focusedInstagramBlockReels,
            facebookBlockReels = focusedFacebookBlockReels,
            snapchatBlockSpotlight = focusedSnapchatBlockSpotlight,
            browserEnabled = focusedBrowserEnabled,
            browserMode = focusedBrowserMode,
            accessibilityExplained = focusedAccessibilityExplained
        )

    val resolvedAccentColor: Color
        get() = if (customAccentColorArgb != 0) Color(customAccentColorArgb) else accentOption.swatchColor

    val resolvedFocusQuote: String
        get() = focusQuote.ifBlank { FocusSessionPolicy.DEFAULT_FOCUS_QUOTE }

    val vacationLockState: VacationLockState
        get() = VacationLockState(
            vacationMode = vacationMode,
            lockedUntilWallMs = vacationLockedUntil,
            lockedUntilElapsedMs = vacationLockedUntilElapsed,
            lockBootCount = vacationLockBootCount,
            vacationDayIso = vacationDayIso
        )

    val focusSessionState: FocusSessionState
        get() = FocusSessionState(
            endAtMs = focusSessionEndAtMs,
            minutes = focusSessionMinutes,
            pausedRemainingMs = focusSessionPausedRemainingMs,
            rewardClaimed = focusSessionRewardClaimed,
            sessionName = focusSessionName,
            isFlowtime = focusSessionIsFlowtime,
            startedAtMs = focusSessionStartedAtMs,
            pausedElapsedMs = focusSessionPausedElapsedMs
        )
}

class IslePreferences(
    private val context: Context,
    private val dataStore: DataStore<Preferences> = context.isleDataStore
) {

    private object Keys {
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val DAILY_GOAL_MINUTES = intPreferencesKey("daily_goal_minutes")
        val VACATION_MODE = booleanPreferencesKey("vacation_mode")
        val VACATION_LOCKED_UNTIL = longPreferencesKey("vacation_locked_until")
        val VACATION_LOCKED_UNTIL_ELAPSED = longPreferencesKey("vacation_locked_until_elapsed")
        val VACATION_LOCK_BOOT_COUNT = intPreferencesKey("vacation_lock_boot_count")
        val VACATION_DAY_ISO = stringPreferencesKey("vacation_day_iso")
        val WEEK_STARTS_MONDAY = booleanPreferencesKey("week_starts_monday")

        val PROFILE_NAME = stringPreferencesKey("profile_name")
        val PROFILE_PHOTO_PATH = stringPreferencesKey("profile_photo_path")

        val BANKED_ENERGY = intPreferencesKey("real_banked_energy")
        val COINS = intPreferencesKey("real_coins")
        val ISLAND_EXPANSION_RING = intPreferencesKey("island_expansion_ring")
        val LAST_PROCESSED_DATE = stringPreferencesKey("real_last_processed_date")

        val PENDING_CELEBRATION_ENERGY = intPreferencesKey("pending_celebration_energy")
        val PENDING_CELEBRATION_COINS = intPreferencesKey("pending_celebration_coins")
        val PENDING_CELEBRATION_DATE = stringPreferencesKey("pending_celebration_date")

        val DESIGN_STYLE = stringPreferencesKey("design_style")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val COLOR_THEME_PRESET = stringPreferencesKey("color_theme_preset")
        val ACCENT_OPTION = stringPreferencesKey("accent_option")
        val CUSTOM_ACCENT_COLOR_ARGB = intPreferencesKey("custom_accent_color_argb")
        val APP_ICON_COLOR_MODE = stringPreferencesKey("app_icon_color_mode")
        val BACKGROUND_STYLE = stringPreferencesKey("background_style")
        val CHECK_STYLE = stringPreferencesKey("check_style")
        val REDUCE_MOTION = booleanPreferencesKey("reduce_motion")
        val AMBIENT_PARTICLES = booleanPreferencesKey("ambient_particles_enabled")
        val HIGH_GRAPHIC_ISLAND = booleanPreferencesKey("high_graphic_island_enabled")
        val LANGUAGE_MODE = stringPreferencesKey("language_mode")
        val TIME_OVERRIDE = stringPreferencesKey("time_override")

        val DAY_START_HOUR = intPreferencesKey("day_start_hour")
        val COMPLETION_EFFECT = stringPreferencesKey("completion_effect")
        val SOUND_ON_COMPLETE = booleanPreferencesKey("sound_on_complete")

        val TREND_START_VIEW = stringPreferencesKey("trend_start_view")
        val LAST_TREND_RANGE = stringPreferencesKey("last_trend_range")
        val SHOW_ACTIVITY_ON_CARDS = booleanPreferencesKey("show_activity_on_cards")
        val SHOW_VIEW_SWITCHER = booleanPreferencesKey("show_view_switcher")
        val CONNECT_THE_DAYS = booleanPreferencesKey("connect_the_days")
        val LAST_12_MONTHS = booleanPreferencesKey("last_12_months")
        val COMPLETED_LAST = booleanPreferencesKey("completed_last")
        val ONLY_WITH_LIMITS = booleanPreferencesKey("only_with_limits")
        val HIDE_UNDER_LIMIT = booleanPreferencesKey("hide_under_limit")
        val OPEN_PAST_DAYS_FIRST = booleanPreferencesKey("open_past_days_first")

        val FOCUS_ENABLED = booleanPreferencesKey("focus_enabled")
        val FOCUS_GOAL_MINUTES = intPreferencesKey("focus_goal_minutes")
        val SWIPE_APP_CARDS = booleanPreferencesKey("swipe_app_cards")
        val SHOW_PROGRESS_ON_TODAY = booleanPreferencesKey("show_progress_on_today")
        val SHOW_WEEK_STRIP = booleanPreferencesKey("show_week_strip")
        val QUIET_ONCE_DONE = booleanPreferencesKey("quiet_once_done")
        val SHOW_QUOTES = booleanPreferencesKey("show_quotes")
        val CUSTOM_QUOTE = stringPreferencesKey("custom_quote")

        val AUTO_BACKUP_FREQUENCY = stringPreferencesKey("auto_backup_frequency")
        val LAST_AUTO_BACKUP_MS = longPreferencesKey("last_auto_backup_ms")
        val LAST_AUTO_BACKUP_URI = stringPreferencesKey("last_auto_backup_uri")

        val FOCUS_SESSION_END_AT = longPreferencesKey("focus_session_end_at")
        val FOCUS_SESSION_MINUTES = intPreferencesKey("focus_session_minutes")
        val FOCUS_SESSION_PAUSED_REMAINING = longPreferencesKey("focus_session_paused_remaining")
        val FOCUS_SESSION_REWARD_CLAIMED = booleanPreferencesKey("focus_session_reward_claimed")
        val FOCUS_SESSION_NAME = stringPreferencesKey("focus_session_name")
        val FOCUS_SESSION_IS_FLOWTIME = booleanPreferencesKey("focus_session_is_flowtime")
        val FOCUS_SESSION_STARTED_AT = longPreferencesKey("focus_session_started_at")
        val FOCUS_SESSION_PAUSED_ELAPSED = longPreferencesKey("focus_session_paused_elapsed")
        val FOCUS_QUOTE = stringPreferencesKey("focus_quote")
        val FOCUS_TIMER_STYLE = stringPreferencesKey("focus_timer_style")
        val FOCUS_BACKGROUND_PRESET = stringPreferencesKey("focus_background_preset")
        val FOCUS_CUSTOM_BACKGROUND_PATH = stringPreferencesKey("focus_custom_background_path")
        val FOCUS_DEFAULT_MODE = stringPreferencesKey("focus_default_mode")
        val GUARD_PERMISSION_PROMPTED = booleanPreferencesKey("guard_permission_prompted")

        // Focused Content keys
        val FOCUSED_YT_ENABLED = booleanPreferencesKey("focused_yt_enabled")
        val FOCUSED_YT_BLOCK_SHORTS = booleanPreferencesKey("focused_yt_block_shorts")
        val FOCUSED_YT_APPROVED_ONLY = booleanPreferencesKey("focused_yt_approved_only")
        val FOCUSED_SOCIAL_ENABLED = booleanPreferencesKey("focused_social_enabled")
        val FOCUSED_IG_REELS = booleanPreferencesKey("focused_ig_reels")
        val FOCUSED_FB_REELS = booleanPreferencesKey("focused_fb_reels")
        val FOCUSED_SC_SPOTLIGHT = booleanPreferencesKey("focused_sc_spotlight")
        val FOCUSED_BROWSER_ENABLED = booleanPreferencesKey("focused_browser_enabled")
        val FOCUSED_BROWSER_MODE = stringPreferencesKey("focused_browser_mode")
        val FOCUSED_ACCESSIBILITY_EXPLAINED = booleanPreferencesKey("focused_accessibility_explained")
    }

    val stateFlow: Flow<IslePrefsState> = dataStore.data.map { prefs ->
        IslePrefsState(
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            dailyGoalMinutes = (prefs[Keys.DAILY_GOAL_MINUTES] ?: 180).coerceIn(MIN_DAILY_LIMIT_MINUTES, MAX_DAILY_LIMIT_MINUTES),
            vacationMode = prefs[Keys.VACATION_MODE] ?: false,
            vacationLockedUntil = prefs[Keys.VACATION_LOCKED_UNTIL] ?: 0L,
            vacationLockedUntilElapsed = prefs[Keys.VACATION_LOCKED_UNTIL_ELAPSED] ?: 0L,
            vacationLockBootCount = prefs[Keys.VACATION_LOCK_BOOT_COUNT] ?: -1,
            vacationDayIso = prefs[Keys.VACATION_DAY_ISO] ?: "",
            weekStartsMonday = prefs[Keys.WEEK_STARTS_MONDAY] ?: false,
            profileName = prefs[Keys.PROFILE_NAME] ?: "",
            profilePhotoPath = prefs[Keys.PROFILE_PHOTO_PATH] ?: "",
            bankedEnergy = (prefs[Keys.BANKED_ENERGY] ?: 0).coerceAtLeast(0),
            coins = (prefs[Keys.COINS] ?: 0).coerceAtLeast(0),
            islandExpansionRing = (prefs[Keys.ISLAND_EXPANSION_RING] ?: 0)
                .coerceIn(0, IslandEconomy.MAX_EXPANSION_RING),
            lastProcessedDateIso = prefs[Keys.LAST_PROCESSED_DATE] ?: "",
            pendingCelebrationEnergy = prefs[Keys.PENDING_CELEBRATION_ENERGY] ?: 0,
            pendingCelebrationCoins = prefs[Keys.PENDING_CELEBRATION_COINS] ?: 0,
            pendingCelebrationDateIso = prefs[Keys.PENDING_CELEBRATION_DATE] ?: "",
            designStyle = parseEnum(prefs[Keys.DESIGN_STYLE], DesignStyle.CLASSIC),
            themeMode = parseEnum(prefs[Keys.THEME_MODE], ThemeMode.DARK),
            colorThemePreset = parseEnum(prefs[Keys.COLOR_THEME_PRESET], ColorThemePreset.BUILD),
            accentOption = parseEnum(prefs[Keys.ACCENT_OPTION], AccentOption.LAVENDER),
            customAccentColorArgb = prefs[Keys.CUSTOM_ACCENT_COLOR_ARGB] ?: 0,
            appIconColorMode = parseEnum(prefs[Keys.APP_ICON_COLOR_MODE], AppIconColorMode.DEFAULT),
            backgroundStyle = parseEnum(prefs[Keys.BACKGROUND_STYLE], BackgroundStyle.SOLID),
            checkStyle = parseEnum(prefs[Keys.CHECK_STYLE], CheckStyle.SQUARE),
            reduceMotion = prefs[Keys.REDUCE_MOTION] ?: false,
            ambientParticlesEnabled = prefs[Keys.AMBIENT_PARTICLES] ?: true,
            highGraphicIslandEnabled = prefs[Keys.HIGH_GRAPHIC_ISLAND] ?: prefs[Keys.AMBIENT_PARTICLES] ?: true,
            languageMode = parseEnum(prefs[Keys.LANGUAGE_MODE], LanguageMode.SYSTEM),
            timeOverride = parseEnum(prefs[Keys.TIME_OVERRIDE], TimeOfDayOverride.AUTO),
            dayStartHour = (prefs[Keys.DAY_START_HOUR] ?: 0).coerceIn(0, 6),
            completionEffect = parseEnum(prefs[Keys.COMPLETION_EFFECT], CompletionEffect.CONFETTI),
            soundOnComplete = prefs[Keys.SOUND_ON_COMPLETE] ?: true,
            trendStartView = parseEnum(prefs[Keys.TREND_START_VIEW], TrendStartView.LAST_USED),
            lastTrendRange = prefs[Keys.LAST_TREND_RANGE] ?: "WEEK",
            showActivityOnCards = prefs[Keys.SHOW_ACTIVITY_ON_CARDS] ?: true,
            showViewSwitcher = prefs[Keys.SHOW_VIEW_SWITCHER] ?: true,
            connectTheDays = prefs[Keys.CONNECT_THE_DAYS] ?: false,
            last12Months = prefs[Keys.LAST_12_MONTHS] ?: false,
            completedLast = prefs[Keys.COMPLETED_LAST] ?: false,
            onlyWithLimits = prefs[Keys.ONLY_WITH_LIMITS] ?: false,
            hideUnderLimit = prefs[Keys.HIDE_UNDER_LIMIT] ?: false,
            openPastDaysFirst = prefs[Keys.OPEN_PAST_DAYS_FIRST] ?: false,
            focusEnabled = prefs[Keys.FOCUS_ENABLED] ?: true,
            focusGoalMinutes = (prefs[Keys.FOCUS_GOAL_MINUTES] ?: 25).coerceIn(0, MAX_FOCUS_TIMER_MINUTES),
            swipeAppCards = prefs[Keys.SWIPE_APP_CARDS] ?: false,
            showProgressOnToday = prefs[Keys.SHOW_PROGRESS_ON_TODAY] ?: true,
            showWeekStrip = prefs[Keys.SHOW_WEEK_STRIP] ?: true,
            quietOnceDone = prefs[Keys.QUIET_ONCE_DONE] ?: true,
            showQuotes = prefs[Keys.SHOW_QUOTES] ?: true,
            customQuote = prefs[Keys.CUSTOM_QUOTE] ?: "",
            autoBackupFrequency = parseEnum(prefs[Keys.AUTO_BACKUP_FREQUENCY], AutoBackupFrequency.OFF),
            lastAutoBackupEpochMs = prefs[Keys.LAST_AUTO_BACKUP_MS] ?: 0L,
            lastAutoBackupUri = prefs[Keys.LAST_AUTO_BACKUP_URI] ?: "",
            focusSessionEndAtMs = prefs[Keys.FOCUS_SESSION_END_AT] ?: 0L,
            focusSessionMinutes = prefs[Keys.FOCUS_SESSION_MINUTES] ?: 0,
            focusSessionPausedRemainingMs = prefs[Keys.FOCUS_SESSION_PAUSED_REMAINING] ?: 0L,
            focusSessionRewardClaimed = prefs[Keys.FOCUS_SESSION_REWARD_CLAIMED] ?: false,
            focusSessionName = prefs[Keys.FOCUS_SESSION_NAME] ?: "",
            focusSessionIsFlowtime = prefs[Keys.FOCUS_SESSION_IS_FLOWTIME] ?: false,
            focusSessionStartedAtMs = prefs[Keys.FOCUS_SESSION_STARTED_AT] ?: 0L,
            focusSessionPausedElapsedMs = prefs[Keys.FOCUS_SESSION_PAUSED_ELAPSED] ?: 0L,
            focusQuote = prefs[Keys.FOCUS_QUOTE] ?: "",
            focusTimerStyle = parseEnum(prefs[Keys.FOCUS_TIMER_STYLE], FocusTimerStyle.CIRCLE),
            focusBackgroundPreset = run {
                val rawPreset = parseEnum(prefs[Keys.FOCUS_BACKGROUND_PRESET], FocusBackgroundPreset.DEFAULT)
                val customPath = prefs[Keys.FOCUS_CUSTOM_BACKGROUND_PATH] ?: ""
                if (rawPreset == FocusBackgroundPreset.CUSTOM && (customPath.isBlank() || !File(customPath).exists())) {
                    FocusBackgroundPreset.DEFAULT
                } else {
                    rawPreset
                }
            },
            focusCustomBackgroundPath = run {
                val path = prefs[Keys.FOCUS_CUSTOM_BACKGROUND_PATH] ?: ""
                if (path.isNotBlank() && File(path).exists()) path else ""
            },
            focusDefaultMode = parseEnum(prefs[Keys.FOCUS_DEFAULT_MODE], FocusMode.TIMER),
            guardPermissionPrompted = prefs[Keys.GUARD_PERMISSION_PROMPTED] ?: false,
            focusedYoutubeEnabled = prefs[Keys.FOCUSED_YT_ENABLED] ?: false,
            focusedYoutubeBlockShorts = prefs[Keys.FOCUSED_YT_BLOCK_SHORTS] ?: true,
            focusedYoutubeApprovedChannelsOnly = prefs[Keys.FOCUSED_YT_APPROVED_ONLY] ?: false,
            focusedSocialEnabled = prefs[Keys.FOCUSED_SOCIAL_ENABLED] ?: false,
            focusedInstagramBlockReels = prefs[Keys.FOCUSED_IG_REELS] ?: false,
            focusedFacebookBlockReels = prefs[Keys.FOCUSED_FB_REELS] ?: false,
            focusedSnapchatBlockSpotlight = prefs[Keys.FOCUSED_SC_SPOTLIGHT] ?: false,
            focusedBrowserEnabled = prefs[Keys.FOCUSED_BROWSER_ENABLED] ?: false,
            focusedBrowserMode = BrowserFilterMode.fromStored(prefs[Keys.FOCUSED_BROWSER_MODE]),
            focusedAccessibilityExplained = prefs[Keys.FOCUSED_ACCESSIBILITY_EXPLAINED] ?: false
        )
    }

    suspend fun getSnapshot(): IslePrefsState = stateFlow.first()

    suspend fun setOnboardingCompleted(completed: Boolean) {
        dataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setDailyGoalMinutes(minutes: Int) {
        dataStore.edit {
            it[Keys.DAILY_GOAL_MINUTES] = minutes.coerceIn(MIN_DAILY_LIMIT_MINUTES, MAX_DAILY_LIMIT_MINUTES)
        }
    }

    suspend fun saveVacationLock(lock: VacationLockState) {
        dataStore.edit { prefs ->
            prefs[Keys.VACATION_MODE] = lock.vacationMode
            prefs[Keys.VACATION_LOCKED_UNTIL] = lock.lockedUntilWallMs
            prefs[Keys.VACATION_LOCKED_UNTIL_ELAPSED] = lock.lockedUntilElapsedMs
            prefs[Keys.VACATION_LOCK_BOOT_COUNT] = lock.lockBootCount
            prefs[Keys.VACATION_DAY_ISO] = lock.vacationDayIso
        }
    }

    suspend fun clearVacationLock() {
        dataStore.edit { prefs ->
            prefs[Keys.VACATION_MODE] = false
            prefs[Keys.VACATION_LOCKED_UNTIL] = 0L
            prefs[Keys.VACATION_LOCKED_UNTIL_ELAPSED] = 0L
            prefs[Keys.VACATION_LOCK_BOOT_COUNT] = -1
            prefs[Keys.VACATION_DAY_ISO] = ""
        }
    }

    suspend fun setWeekStartsMonday(monday: Boolean) {
        dataStore.edit { it[Keys.WEEK_STARTS_MONDAY] = monday }
    }

    suspend fun setProfileName(name: String) {
        dataStore.edit { it[Keys.PROFILE_NAME] = name.trim() }
    }

    suspend fun setProfilePhotoPath(path: String) {
        dataStore.edit { it[Keys.PROFILE_PHOTO_PATH] = path }
    }

    suspend fun setDesignStyle(style: DesignStyle) {
        dataStore.edit { it[Keys.DESIGN_STYLE] = style.name }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setColorThemePreset(preset: ColorThemePreset) {
        dataStore.edit { it[Keys.COLOR_THEME_PRESET] = preset.name }
    }

    suspend fun setAccentOption(accent: AccentOption) {
        dataStore.edit {
            it[Keys.ACCENT_OPTION] = accent.name
            it[Keys.CUSTOM_ACCENT_COLOR_ARGB] = 0
        }
    }

    suspend fun setCustomAccentColorArgb(argb: Int) {
        dataStore.edit {
            it[Keys.CUSTOM_ACCENT_COLOR_ARGB] = argb
            if (argb == 0) {
                it[Keys.ACCENT_OPTION] = AccentOption.LAVENDER.name
            }
        }
    }

    suspend fun setAppIconColorMode(mode: AppIconColorMode) {
        dataStore.edit { it[Keys.APP_ICON_COLOR_MODE] = mode.name }
    }

    suspend fun setBackgroundStyle(bg: BackgroundStyle) {
        dataStore.edit { it[Keys.BACKGROUND_STYLE] = bg.name }
    }

    suspend fun setCheckStyle(style: CheckStyle) {
        dataStore.edit { it[Keys.CHECK_STYLE] = style.name }
    }

    suspend fun setReduceMotion(reduce: Boolean) {
        dataStore.edit { it[Keys.REDUCE_MOTION] = reduce }
    }

    suspend fun setAmbientParticlesEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.AMBIENT_PARTICLES] = enabled }
    }

    suspend fun setHighGraphicIslandEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.HIGH_GRAPHIC_ISLAND] = enabled }
    }

    suspend fun setLanguageMode(lang: LanguageMode) {
        dataStore.edit { it[Keys.LANGUAGE_MODE] = lang.name }
    }

    suspend fun setTimeOverride(override: TimeOfDayOverride) {
        dataStore.edit { it[Keys.TIME_OVERRIDE] = override.name }
    }

    suspend fun setDayStartHour(hour: Int) {
        dataStore.edit { it[Keys.DAY_START_HOUR] = hour.coerceIn(0, 6) }
    }

    suspend fun setCompletionEffect(effect: CompletionEffect) {
        dataStore.edit { it[Keys.COMPLETION_EFFECT] = effect.name }
    }

    suspend fun setSoundOnComplete(enabled: Boolean) {
        dataStore.edit { it[Keys.SOUND_ON_COMPLETE] = enabled }
    }

    suspend fun setTrendStartView(view: TrendStartView) {
        dataStore.edit { it[Keys.TREND_START_VIEW] = view.name }
    }

    suspend fun setLastTrendRange(range: String) {
        dataStore.edit { it[Keys.LAST_TREND_RANGE] = range }
    }

    suspend fun setShowActivityOnCards(enabled: Boolean) {
        dataStore.edit { it[Keys.SHOW_ACTIVITY_ON_CARDS] = enabled }
    }

    suspend fun setShowViewSwitcher(enabled: Boolean) {
        dataStore.edit { it[Keys.SHOW_VIEW_SWITCHER] = enabled }
    }

    suspend fun setConnectTheDays(enabled: Boolean) {
        dataStore.edit { it[Keys.CONNECT_THE_DAYS] = enabled }
    }

    suspend fun setLast12Months(enabled: Boolean) {
        dataStore.edit { it[Keys.LAST_12_MONTHS] = enabled }
    }

    suspend fun setCompletedLast(enabled: Boolean) {
        dataStore.edit { it[Keys.COMPLETED_LAST] = enabled }
    }

    suspend fun setOnlyWithLimits(enabled: Boolean) {
        dataStore.edit { it[Keys.ONLY_WITH_LIMITS] = enabled }
    }

    suspend fun setHideUnderLimit(enabled: Boolean) {
        dataStore.edit { it[Keys.HIDE_UNDER_LIMIT] = enabled }
    }

    suspend fun setOpenPastDaysFirst(enabled: Boolean) {
        dataStore.edit { it[Keys.OPEN_PAST_DAYS_FIRST] = enabled }
    }

    suspend fun setFocusEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.FOCUS_ENABLED] = enabled }
    }

    suspend fun setFocusGoalMinutes(minutes: Int) {
        dataStore.edit {
            it[Keys.FOCUS_GOAL_MINUTES] = minutes.coerceIn(0, MAX_FOCUS_TIMER_MINUTES)
        }
    }

    suspend fun setSwipeAppCards(enabled: Boolean) {
        dataStore.edit { it[Keys.SWIPE_APP_CARDS] = enabled }
    }

    suspend fun setShowProgressOnToday(enabled: Boolean) {
        dataStore.edit { it[Keys.SHOW_PROGRESS_ON_TODAY] = enabled }
    }

    suspend fun setShowWeekStrip(enabled: Boolean) {
        dataStore.edit { it[Keys.SHOW_WEEK_STRIP] = enabled }
    }

    suspend fun setQuietOnceDone(enabled: Boolean) {
        dataStore.edit { it[Keys.QUIET_ONCE_DONE] = enabled }
    }

    suspend fun setShowQuotes(enabled: Boolean) {
        dataStore.edit { it[Keys.SHOW_QUOTES] = enabled }
    }

    suspend fun setCustomQuote(quote: String) {
        dataStore.edit { it[Keys.CUSTOM_QUOTE] = quote.trim() }
    }

    suspend fun setAutoBackupFrequency(freq: AutoBackupFrequency) {
        dataStore.edit { it[Keys.AUTO_BACKUP_FREQUENCY] = freq.name }
    }

    suspend fun setLastAutoBackupEpochMs(epochMs: Long) {
        dataStore.edit { it[Keys.LAST_AUTO_BACKUP_MS] = epochMs }
    }

    suspend fun setLastAutoBackup(epochMs: Long, uri: String) {
        dataStore.edit {
            it[Keys.LAST_AUTO_BACKUP_MS] = epochMs
            it[Keys.LAST_AUTO_BACKUP_URI] = uri
        }
    }

    suspend fun clearLastAutoBackup() {
        dataStore.edit {
            it[Keys.LAST_AUTO_BACKUP_MS] = 0L
            it[Keys.LAST_AUTO_BACKUP_URI] = ""
        }
    }

    suspend fun setFocusQuote(quote: String) {
        val clean = FocusSessionPolicy.sanitizeQuote(quote)
        dataStore.edit {
            it[Keys.FOCUS_QUOTE] = if (clean == FocusSessionPolicy.DEFAULT_FOCUS_QUOTE) "" else clean
        }
    }

    suspend fun setFocusTimerStyle(style: FocusTimerStyle) {
        dataStore.edit { it[Keys.FOCUS_TIMER_STYLE] = style.name }
    }

    suspend fun setFocusBackgroundPreset(preset: FocusBackgroundPreset) {
        dataStore.edit {
            it[Keys.FOCUS_BACKGROUND_PRESET] = preset.name
            if (preset != FocusBackgroundPreset.CUSTOM) {
                it[Keys.FOCUS_CUSTOM_BACKGROUND_PATH] = ""
            }
        }
    }

    suspend fun setFocusCustomBackgroundPath(path: String) {
        dataStore.edit {
            it[Keys.FOCUS_CUSTOM_BACKGROUND_PATH] = path
            if (path.isNotBlank()) {
                it[Keys.FOCUS_BACKGROUND_PRESET] = FocusBackgroundPreset.CUSTOM.name
            }
        }
    }

    suspend fun setFocusDefaultMode(mode: FocusMode) {
        dataStore.edit { it[Keys.FOCUS_DEFAULT_MODE] = mode.name }
    }

    suspend fun saveFocusSession(session: FocusSessionState) {
        dataStore.edit { prefs ->
            prefs[Keys.FOCUS_SESSION_END_AT] = session.endAtMs
            prefs[Keys.FOCUS_SESSION_MINUTES] = session.minutes
            prefs[Keys.FOCUS_SESSION_PAUSED_REMAINING] = session.pausedRemainingMs
            prefs[Keys.FOCUS_SESSION_REWARD_CLAIMED] = session.rewardClaimed
            prefs[Keys.FOCUS_SESSION_NAME] = session.sessionName
            prefs[Keys.FOCUS_SESSION_IS_FLOWTIME] = session.isFlowtime
            prefs[Keys.FOCUS_SESSION_STARTED_AT] = session.startedAtMs
            prefs[Keys.FOCUS_SESSION_PAUSED_ELAPSED] = session.pausedElapsedMs
        }
    }

    suspend fun clearFocusSession() {
        saveFocusSession(FocusSessionPolicy.reset())
    }

    /**
     * Atomically stops an active Flowtime stopwatch session, credits identical 4h+ Coins/Energy
     * rewards as Timer sessions, and clears the persisted active session.
     */
    suspend fun stopFlowtimeAndClaimReward(
        nowWallMs: Long = System.currentTimeMillis()
    ): FlowtimeStopResult? {
        var result: FlowtimeStopResult? = null
        dataStore.edit { prefs ->
            val current = FocusSessionState(
                endAtMs = prefs[Keys.FOCUS_SESSION_END_AT] ?: 0L,
                minutes = prefs[Keys.FOCUS_SESSION_MINUTES] ?: 0,
                pausedRemainingMs = prefs[Keys.FOCUS_SESSION_PAUSED_REMAINING] ?: 0L,
                rewardClaimed = prefs[Keys.FOCUS_SESSION_REWARD_CLAIMED] ?: false,
                sessionName = prefs[Keys.FOCUS_SESSION_NAME] ?: "",
                isFlowtime = prefs[Keys.FOCUS_SESSION_IS_FLOWTIME] ?: false,
                startedAtMs = prefs[Keys.FOCUS_SESSION_STARTED_AT] ?: 0L,
                pausedElapsedMs = prefs[Keys.FOCUS_SESSION_PAUSED_ELAPSED] ?: 0L
            )
            if (!current.isFlowtime || !current.isActiveAt(nowWallMs)) return@edit

            val elapsedMs = current.elapsedMillisAt(nowWallMs)
            val elapsedSeconds = (elapsedMs / 1_000L).toInt().coerceAtLeast(0)
            val completedMinutes = (elapsedMs / 60_000L).toInt().coerceAtLeast(0)
            val reward = FocusSessionPolicy.calculateReward(completedMinutes)

            if (reward.coins > 0) {
                prefs[Keys.COINS] = (prefs[Keys.COINS] ?: 0) + reward.coins
            }
            if (reward.energy > 0) {
                prefs[Keys.BANKED_ENERGY] = (prefs[Keys.BANKED_ENERGY] ?: 0) + reward.energy
            }

            prefs[Keys.FOCUS_SESSION_END_AT] = 0L
            prefs[Keys.FOCUS_SESSION_MINUTES] = 0
            prefs[Keys.FOCUS_SESSION_PAUSED_REMAINING] = 0L
            prefs[Keys.FOCUS_SESSION_REWARD_CLAIMED] = false
            prefs[Keys.FOCUS_SESSION_NAME] = ""
            prefs[Keys.FOCUS_SESSION_IS_FLOWTIME] = false
            prefs[Keys.FOCUS_SESSION_STARTED_AT] = 0L
            prefs[Keys.FOCUS_SESSION_PAUSED_ELAPSED] = 0L

            result = FlowtimeStopResult(
                startedAtMs = if (current.startedAtMs > 0L) current.startedAtMs else (nowWallMs - elapsedMs).coerceAtLeast(0L),
                endedAtMs = nowWallMs,
                elapsedSeconds = elapsedSeconds,
                sessionName = current.sessionName,
                coinsEarned = reward.coins,
                energyEarned = reward.energy
            )
        }
        return result
    }

    /**
     * Atomically checks whether a persisted focus session has reached its end time and claims
     * its completion once, preserving its custom name and end timestamp for session history.
     */
    suspend fun claimFocusSessionCompletionIfDue(
        nowWallMs: Long = System.currentTimeMillis()
    ): ClaimedFocusCompletion? {
        var claimed: ClaimedFocusCompletion? = null
        dataStore.edit { prefs ->
            val current = FocusSessionState(
                endAtMs = prefs[Keys.FOCUS_SESSION_END_AT] ?: 0L,
                minutes = prefs[Keys.FOCUS_SESSION_MINUTES] ?: 0,
                pausedRemainingMs = prefs[Keys.FOCUS_SESSION_PAUSED_REMAINING] ?: 0L,
                rewardClaimed = prefs[Keys.FOCUS_SESSION_REWARD_CLAIMED] ?: false,
                sessionName = prefs[Keys.FOCUS_SESSION_NAME] ?: "",
                isFlowtime = prefs[Keys.FOCUS_SESSION_IS_FLOWTIME] ?: false,
                startedAtMs = prefs[Keys.FOCUS_SESSION_STARTED_AT] ?: 0L,
                pausedElapsedMs = prefs[Keys.FOCUS_SESSION_PAUSED_ELAPSED] ?: 0L
            )
            val (updated, newlyClaimed) = FocusSessionPolicy.claimCompletionIfDue(current, nowWallMs)
            if (newlyClaimed != null) {
                val reward = FocusSessionPolicy.calculateReward(newlyClaimed)
                prefs[Keys.FOCUS_SESSION_END_AT] = updated.endAtMs
                prefs[Keys.FOCUS_SESSION_MINUTES] = updated.minutes
                prefs[Keys.FOCUS_SESSION_PAUSED_REMAINING] = updated.pausedRemainingMs
                prefs[Keys.FOCUS_SESSION_REWARD_CLAIMED] = updated.rewardClaimed
                prefs[Keys.FOCUS_SESSION_NAME] = updated.sessionName
                prefs[Keys.FOCUS_SESSION_IS_FLOWTIME] = updated.isFlowtime
                prefs[Keys.FOCUS_SESSION_STARTED_AT] = updated.startedAtMs
                prefs[Keys.FOCUS_SESSION_PAUSED_ELAPSED] = updated.pausedElapsedMs
                if (reward.coins > 0) {
                    prefs[Keys.COINS] = (prefs[Keys.COINS] ?: 0) + reward.coins
                }
                if (reward.energy > 0) {
                    prefs[Keys.BANKED_ENERGY] = (prefs[Keys.BANKED_ENERGY] ?: 0) + reward.energy
                }
                claimed = ClaimedFocusCompletion(
                    minutes = newlyClaimed,
                    sessionName = current.sessionName,
                    endedAtMs = if (current.endAtMs > 0L) current.endAtMs else nowWallMs,
                    coinsEarned = reward.coins,
                    energyEarned = reward.energy
                )
            }
        }
        return claimed
    }

    /**
     * Atomically finishes the active/selected focus session early and claims reward once.
     */
    suspend fun finishFocusSessionEarly(selectedMinutes: Int): Int? {
        var claimedMinutes: Int? = null
        dataStore.edit { prefs ->
            val current = FocusSessionState(
                endAtMs = prefs[Keys.FOCUS_SESSION_END_AT] ?: 0L,
                minutes = prefs[Keys.FOCUS_SESSION_MINUTES] ?: 0,
                pausedRemainingMs = prefs[Keys.FOCUS_SESSION_PAUSED_REMAINING] ?: 0L,
                rewardClaimed = prefs[Keys.FOCUS_SESSION_REWARD_CLAIMED] ?: false,
                sessionName = prefs[Keys.FOCUS_SESSION_NAME] ?: "",
                isFlowtime = prefs[Keys.FOCUS_SESSION_IS_FLOWTIME] ?: false,
                startedAtMs = prefs[Keys.FOCUS_SESSION_STARTED_AT] ?: 0L,
                pausedElapsedMs = prefs[Keys.FOCUS_SESSION_PAUSED_ELAPSED] ?: 0L
            )
            val (updated, newlyClaimed) = FocusSessionPolicy.finishEarly(current, selectedMinutes)
            if (newlyClaimed != null) {
                prefs[Keys.FOCUS_SESSION_END_AT] = updated.endAtMs
                prefs[Keys.FOCUS_SESSION_MINUTES] = updated.minutes
                prefs[Keys.FOCUS_SESSION_PAUSED_REMAINING] = updated.pausedRemainingMs
                prefs[Keys.FOCUS_SESSION_REWARD_CLAIMED] = updated.rewardClaimed
                prefs[Keys.FOCUS_SESSION_NAME] = updated.sessionName
                prefs[Keys.FOCUS_SESSION_IS_FLOWTIME] = updated.isFlowtime
                prefs[Keys.FOCUS_SESSION_STARTED_AT] = updated.startedAtMs
                prefs[Keys.FOCUS_SESSION_PAUSED_ELAPSED] = updated.pausedElapsedMs
                claimedMinutes = newlyClaimed
            }
        }
        return claimedMinutes
    }

    suspend fun setGuardPermissionPrompted(prompted: Boolean) {
        dataStore.edit { it[Keys.GUARD_PERMISSION_PROMPTED] = prompted }
    }

    // Focused Content setters
    suspend fun setFocusedYoutubeEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.FOCUSED_YT_ENABLED] = enabled }
    }

    suspend fun setFocusedYoutubeBlockShorts(enabled: Boolean) {
        dataStore.edit { it[Keys.FOCUSED_YT_BLOCK_SHORTS] = enabled }
    }

    suspend fun setFocusedYoutubeApprovedChannelsOnly(enabled: Boolean) {
        dataStore.edit { it[Keys.FOCUSED_YT_APPROVED_ONLY] = enabled }
    }

    suspend fun setFocusedSocialEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.FOCUSED_SOCIAL_ENABLED] = enabled }
    }

    suspend fun setFocusedInstagramBlockReels(enabled: Boolean) {
        dataStore.edit {
            it[Keys.FOCUSED_IG_REELS] = enabled
            if (enabled) it[Keys.FOCUSED_SOCIAL_ENABLED] = true
        }
    }

    suspend fun setFocusedFacebookBlockReels(enabled: Boolean) {
        dataStore.edit {
            it[Keys.FOCUSED_FB_REELS] = enabled
            if (enabled) it[Keys.FOCUSED_SOCIAL_ENABLED] = true
        }
    }

    suspend fun setFocusedSnapchatBlockSpotlight(enabled: Boolean) {
        dataStore.edit {
            it[Keys.FOCUSED_SC_SPOTLIGHT] = enabled
            if (enabled) it[Keys.FOCUSED_SOCIAL_ENABLED] = true
        }
    }

    suspend fun setFocusedBrowserEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.FOCUSED_BROWSER_ENABLED] = enabled }
    }

    suspend fun setFocusedBrowserMode(mode: BrowserFilterMode) {
        dataStore.edit { it[Keys.FOCUSED_BROWSER_MODE] = mode.name }
    }

    suspend fun setFocusedAccessibilityExplained(explained: Boolean) {
        dataStore.edit { it[Keys.FOCUSED_ACCESSIBILITY_EXPLAINED] = explained }
    }

    suspend fun addRewards(
        energyDelta: Int,
        coinsDelta: Int,
        processedDateIso: String,
        celebrateUnderGoal: Boolean
    ) {
        dataStore.edit { prefs ->
            prefs[Keys.BANKED_ENERGY] = (prefs[Keys.BANKED_ENERGY] ?: 0) + energyDelta
            prefs[Keys.COINS] = (prefs[Keys.COINS] ?: 0) + coinsDelta
            prefs[Keys.LAST_PROCESSED_DATE] = processedDateIso
            if (celebrateUnderGoal) {
                prefs[Keys.PENDING_CELEBRATION_ENERGY] = energyDelta
                prefs[Keys.PENDING_CELEBRATION_COINS] = coinsDelta
                prefs[Keys.PENDING_CELEBRATION_DATE] = processedDateIso
            }
        }
    }

    suspend fun updateLastProcessedDate(dateIso: String) {
        dataStore.edit { it[Keys.LAST_PROCESSED_DATE] = dateIso }
    }

    /**
     * Single atomic spend function that deducts coins and energy together inside one DataStore transaction.
     * Returns true only when both balances were sufficient and deducted atomically.
     */
    suspend fun spendCoinsAndEnergy(
        coinCost: Int,
        energyCost: Int,
        incrementExpansionRing: Boolean = false
    ): Boolean {
        val safeCoins = coinCost.coerceAtLeast(0)
        val safeEnergy = energyCost.coerceAtLeast(0)
        var spent = false
        dataStore.edit { prefs ->
            val curCoins = prefs[Keys.COINS] ?: 0
            val curEnergy = prefs[Keys.BANKED_ENERGY] ?: 0
            val curRing = prefs[Keys.ISLAND_EXPANSION_RING] ?: 0
            if (curCoins >= safeCoins && curEnergy >= safeEnergy) {
                if (incrementExpansionRing && curRing >= IslandEconomy.MAX_EXPANSION_RING) {
                    return@edit
                }
                prefs[Keys.COINS] = curCoins - safeCoins
                prefs[Keys.BANKED_ENERGY] = curEnergy - safeEnergy
                if (incrementExpansionRing) {
                    prefs[Keys.ISLAND_EXPANSION_RING] = curRing + 1
                }
                spent = true
            }
        }
        return spent
    }

    /**
     * Refunds coins when erasing a placed piece (50% coins, 0 energy).
     */
    suspend fun refundCoins(coinAmount: Int) {
        val safe = coinAmount.coerceAtLeast(0)
        if (safe == 0) return
        dataStore.edit { prefs ->
            prefs[Keys.COINS] = (prefs[Keys.COINS] ?: 0) + safe
        }
    }

    suspend fun restoreFromBackup(
        dailyGoalMinutes: Int,
        weekStartsMonday: Boolean,
        profileName: String,
        bankedEnergy: Int,
        coins: Int,
        islandExpansionRing: Int,
        designStyle: DesignStyle,
        themeMode: ThemeMode,
        accentOption: AccentOption,
        backgroundStyle: BackgroundStyle,
        languageMode: LanguageMode,
        colorThemePreset: ColorThemePreset = ColorThemePreset.BUILD,
        checkStyle: CheckStyle = CheckStyle.SQUARE,
        dayStartHour: Int = 0,
        completionEffect: CompletionEffect = CompletionEffect.CONFETTI,
        soundOnComplete: Boolean = true,
        focusEnabled: Boolean = true,
        focusGoalMinutes: Int = 25,
        showQuotes: Boolean = true,
        customQuote: String = "",
        autoBackupFrequency: AutoBackupFrequency = AutoBackupFrequency.OFF,
        customAccentColorArgb: Int = 0,
        appIconColorMode: AppIconColorMode = AppIconColorMode.DEFAULT
    ) {
        dataStore.edit { prefs ->
            prefs[Keys.DAILY_GOAL_MINUTES] = dailyGoalMinutes.coerceIn(MIN_DAILY_LIMIT_MINUTES, MAX_DAILY_LIMIT_MINUTES)
            // Backup import must NEVER start, stop, or shorten a vacation lock.
            prefs[Keys.WEEK_STARTS_MONDAY] = weekStartsMonday
            prefs[Keys.PROFILE_NAME] = profileName
            prefs[Keys.BANKED_ENERGY] = bankedEnergy.coerceAtLeast(0)
            prefs[Keys.COINS] = coins.coerceAtLeast(0)
            prefs[Keys.ISLAND_EXPANSION_RING] = islandExpansionRing.coerceIn(0, IslandEconomy.MAX_EXPANSION_RING)
            prefs[Keys.DESIGN_STYLE] = designStyle.name
            prefs[Keys.THEME_MODE] = themeMode.name
            prefs[Keys.COLOR_THEME_PRESET] = colorThemePreset.name
            prefs[Keys.ACCENT_OPTION] = accentOption.name
            prefs[Keys.CUSTOM_ACCENT_COLOR_ARGB] = customAccentColorArgb
            prefs[Keys.APP_ICON_COLOR_MODE] = appIconColorMode.name
            prefs[Keys.BACKGROUND_STYLE] = backgroundStyle.name
            prefs[Keys.CHECK_STYLE] = checkStyle.name
            prefs[Keys.LANGUAGE_MODE] = languageMode.name
            prefs[Keys.DAY_START_HOUR] = dayStartHour.coerceIn(0, 6)
            prefs[Keys.COMPLETION_EFFECT] = completionEffect.name
            prefs[Keys.SOUND_ON_COMPLETE] = soundOnComplete
            prefs[Keys.FOCUS_ENABLED] = focusEnabled
            prefs[Keys.FOCUS_GOAL_MINUTES] = focusGoalMinutes.coerceIn(0, MAX_FOCUS_TIMER_MINUTES)
            prefs[Keys.SHOW_QUOTES] = showQuotes
            prefs[Keys.CUSTOM_QUOTE] = customQuote
            prefs[Keys.AUTO_BACKUP_FREQUENCY] = autoBackupFrequency.name
        }
    }

    suspend fun resetEconomyAndProgress(preserveActiveVacation: Boolean = false) {
        dataStore.edit { prefs ->
            prefs[Keys.BANKED_ENERGY] = 0
            prefs[Keys.COINS] = 0
            prefs[Keys.ISLAND_EXPANSION_RING] = 0
            if (!preserveActiveVacation) {
                prefs[Keys.VACATION_MODE] = false
                prefs[Keys.VACATION_LOCKED_UNTIL] = 0L
                prefs[Keys.VACATION_LOCKED_UNTIL_ELAPSED] = 0L
                prefs[Keys.VACATION_LOCK_BOOT_COUNT] = -1
                prefs[Keys.VACATION_DAY_ISO] = ""
            }
            prefs[Keys.LAST_PROCESSED_DATE] = ""
            prefs[Keys.PENDING_CELEBRATION_ENERGY] = 0
            prefs[Keys.PENDING_CELEBRATION_COINS] = 0
            prefs[Keys.PENDING_CELEBRATION_DATE] = ""
        }
    }

    suspend fun clearPendingCelebration() {
        dataStore.edit { prefs ->
            prefs[Keys.PENDING_CELEBRATION_ENERGY] = 0
            prefs[Keys.PENDING_CELEBRATION_COINS] = 0
            prefs[Keys.PENDING_CELEBRATION_DATE] = ""
        }
    }

    /**
     * Atomically reads and clears a pending next-day under-limit celebration so it fires
     * exactly once on the first opening of the app the following day.
     */
    suspend fun consumePendingCelebration(): PendingDailyCelebration? {
        var consumed: PendingDailyCelebration? = null
        dataStore.edit { prefs ->
            val dateIso = prefs[Keys.PENDING_CELEBRATION_DATE] ?: ""
            val energy = prefs[Keys.PENDING_CELEBRATION_ENERGY] ?: 0
            val coins = prefs[Keys.PENDING_CELEBRATION_COINS] ?: 0
            if (dateIso.isNotBlank() && (energy > 0 || coins > 0)) {
                consumed = PendingDailyCelebration(
                    dateIso = dateIso,
                    energyBanked = energy,
                    coinsEarned = coins
                )
                prefs[Keys.PENDING_CELEBRATION_ENERGY] = 0
                prefs[Keys.PENDING_CELEBRATION_COINS] = 0
                prefs[Keys.PENDING_CELEBRATION_DATE] = ""
            }
        }
        return consumed
    }

    private inline fun <reified T : Enum<T>> parseEnum(raw: String?, fallback: T): T {
        if (raw == null) return fallback
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(fallback)
    }

    companion object {
        const val MIN_DAILY_LIMIT_MINUTES = 15
        const val MAX_DAILY_LIMIT_MINUTES = 1440
        const val MAX_FOCUS_TIMER_MINUTES = 360
    }
}
