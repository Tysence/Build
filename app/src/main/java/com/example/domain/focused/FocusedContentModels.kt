package com.example.domain.focused

/**
 * Operational status displayed across Focused Content overview and platform cards.
 * Never reports [ACTIVE] unless enforcement is genuinely enabled, permitted, connected,
 * and supported on the current device.
 */
enum class FocusedContentStatus {
    ACTIVE,
    INACTIVE,
    PERMISSION_REQUIRED,
    UNSUPPORTED,
    SERVICE_UNAVAILABLE
}

enum class YouTubeIdentifierType {
    HANDLE,
    CHANNEL_ID,
    CUSTOM_URL,
    LEGACY_USER;

    companion object {
        fun fromStored(raw: String): YouTubeIdentifierType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: HANDLE
    }
}

enum class BrowserFilterMode {
    BLOCKLIST,
    ALLOWLIST;

    companion object {
        fun fromStored(raw: String?): BrowserFilterMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: BLOCKLIST
    }
}

enum class WebsiteListType {
    ALLOWLIST,
    BLOCKLIST;

    companion object {
        fun fromStored(raw: String): WebsiteListType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: BLOCKLIST
    }
}

enum class SocialPlatform(
    val packageNames: List<String>,
    val primaryPackage: String,
    val displayName: String,
    val featureLabel: String
) {
    INSTAGRAM(
        packageNames = listOf("com.instagram.android"),
        primaryPackage = "com.instagram.android",
        displayName = "Instagram",
        featureLabel = "Reels"
    ),
    FACEBOOK(
        packageNames = listOf("com.facebook.katana", "com.facebook.lite"),
        primaryPackage = "com.facebook.katana",
        displayName = "Facebook",
        featureLabel = "Reels"
    ),
    SNAPCHAT(
        packageNames = listOf("com.snapchat.android"),
        primaryPackage = "com.snapchat.android",
        displayName = "Snapchat",
        featureLabel = "Spotlight"
    );

    companion object {
        fun fromPackage(packageName: String): SocialPlatform? =
            entries.firstOrNull { platform ->
                platform.packageNames.any { it.equals(packageName, ignoreCase = true) }
            }
    }
}

data class PlatformInstallInfo(
    val packageName: String,
    val displayName: String,
    val isInstalled: Boolean,
    val versionName: String = ""
)

data class SupportedBrowserSpec(
    val packageName: String,
    val displayName: String,
    val urlBarViewIds: List<String>
)

data class SupportedBrowserStatus(
    val spec: SupportedBrowserSpec,
    val isInstalled: Boolean,
    val versionName: String = ""
)

enum class FocusedContentCategory {
    YOUTUBE,
    SOCIAL,
    BROWSER
}

/**
 * Lifecycle phase for each category's optional watch-allowance timer (max 3 hours):
 * - [OFF]: Category disabled or no timer configured (enforces immediately whenever enabled).
 * - [ARMED]: Category enabled with timer > 0 and full budget unused; waiting for the user to start watching restricted content.
 * - [PAUSED]: User watched restricted content earlier and stopped; remaining budget is preserved and will resume next time they watch.
 * - [RUNNING]: Auto-activated while actively watching restricted content; counts down to `endAtMs`.
 * - [EXHAUSTED]: Total watched allowance time ran out; category remains enabled and enforces restrictions immediately.
 */
enum class FocusedCategoryTimerPhase {
    OFF,
    ARMED,
    PAUSED,
    RUNNING,
    EXHAUSTED
}

data class FocusedContentSettings(
    val youtubeEnabled: Boolean = false,
    val youtubeBlockShorts: Boolean = true,
    val youtubeApprovedChannelsOnly: Boolean = false,
    val youtubeTimerMinutes: Int = 0,
    val youtubeEndAtMs: Long = 0L,
    val youtubeRemainingMs: Long = 0L,
    val youtubeTimerExhausted: Boolean = false,
    val socialEnabled: Boolean = false,
    val instagramBlockReels: Boolean = false,
    val facebookBlockReels: Boolean = false,
    val snapchatBlockSpotlight: Boolean = false,
    val socialTimerMinutes: Int = 0,
    val socialEndAtMs: Long = 0L,
    val socialRemainingMs: Long = 0L,
    val socialTimerExhausted: Boolean = false,
    val browserEnabled: Boolean = false,
    val browserMode: BrowserFilterMode = BrowserFilterMode.BLOCKLIST,
    val browserTimerMinutes: Int = 0,
    val browserEndAtMs: Long = 0L,
    val browserRemainingMs: Long = 0L,
    val browserTimerExhausted: Boolean = false,
    val accessibilityExplained: Boolean = false,
    val youtubeTimerDateIso: String = "",
    val socialTimerDateIso: String = "",
    val browserTimerDateIso: String = ""
) {
    val hasAnyCategoryEnabled: Boolean
        get() = youtubeEnabled || socialEnabled || browserEnabled

    val hasAnyMidnightResettableState: Boolean
        get() = (youtubeEnabled && youtubeTimerMinutes > 0) ||
            (socialEnabled && socialTimerMinutes > 0) ||
            (browserEnabled && browserTimerMinutes > 0) ||
            youtubeEndAtMs > 0L || youtubeRemainingMs > 0L || youtubeTimerExhausted ||
            socialEndAtMs > 0L || socialRemainingMs > 0L || socialTimerExhausted ||
            browserEndAtMs > 0L || browserRemainingMs > 0L || browserTimerExhausted

    val hasAnyEffectiveRuleConfigured: Boolean
        get() = (youtubeEnabled && (youtubeBlockShorts || youtubeApprovedChannelsOnly)) ||
            (socialEnabled && (instagramBlockReels || facebookBlockReels || snapchatBlockSpotlight)) ||
            browserEnabled

    fun timerMinutesFor(category: FocusedContentCategory): Int = when (category) {
        FocusedContentCategory.YOUTUBE -> clampTimerMinutes(youtubeTimerMinutes)
        FocusedContentCategory.SOCIAL -> clampTimerMinutes(socialTimerMinutes)
        FocusedContentCategory.BROWSER -> clampTimerMinutes(browserTimerMinutes)
    }

    fun timerBudgetMillisFor(category: FocusedContentCategory): Long =
        timerMinutesFor(category) * 60_000L

    fun endAtMsFor(category: FocusedContentCategory): Long = when (category) {
        FocusedContentCategory.YOUTUBE -> youtubeEndAtMs.coerceAtLeast(0L)
        FocusedContentCategory.SOCIAL -> socialEndAtMs.coerceAtLeast(0L)
        FocusedContentCategory.BROWSER -> browserEndAtMs.coerceAtLeast(0L)
    }

    fun storedRemainingMsFor(category: FocusedContentCategory): Long = when (category) {
        FocusedContentCategory.YOUTUBE -> youtubeRemainingMs.coerceAtLeast(0L)
        FocusedContentCategory.SOCIAL -> socialRemainingMs.coerceAtLeast(0L)
        FocusedContentCategory.BROWSER -> browserRemainingMs.coerceAtLeast(0L)
    }

    fun isTimerExhaustedFor(category: FocusedContentCategory): Boolean = when (category) {
        FocusedContentCategory.YOUTUBE -> youtubeTimerExhausted
        FocusedContentCategory.SOCIAL -> socialTimerExhausted
        FocusedContentCategory.BROWSER -> browserTimerExhausted
    }

    fun timerDateIsoFor(category: FocusedContentCategory): String = when (category) {
        FocusedContentCategory.YOUTUBE -> youtubeTimerDateIso.trim()
        FocusedContentCategory.SOCIAL -> socialTimerDateIso.trim()
        FocusedContentCategory.BROWSER -> browserTimerDateIso.trim()
    }

    fun isEnabledFor(category: FocusedContentCategory): Boolean = when (category) {
        FocusedContentCategory.YOUTUBE -> youtubeEnabled
        FocusedContentCategory.SOCIAL -> socialEnabled
        FocusedContentCategory.BROWSER -> browserEnabled
    }

    fun isCategoryResetDueAt(
        category: FocusedContentCategory,
        nowWallMs: Long,
        timeZone: java.util.TimeZone = java.util.TimeZone.getDefault()
    ): Boolean {
        val storedDate = timerDateIsoFor(category)
        if (storedDate.isEmpty()) return false
        val todayIso = localDateIsoAt(nowWallMs, timeZone)
        return storedDate != todayIso
    }

    fun hasAnyMidnightResetDueAt(
        nowWallMs: Long,
        timeZone: java.util.TimeZone = java.util.TimeZone.getDefault()
    ): Boolean = FocusedContentCategory.entries.any {
        isCategoryResetDueAt(it, nowWallMs, timeZone)
    }

    /**
     * Resets any category whose recorded day differs from [nowWallMs]'s local calendar day
     * (12:00 AM midnight rollover) back to [FocusedCategoryTimerPhase.ARMED] with full custom
     * watch allowance (`endAtMs = 0L`, `remainingMs = 0L`, `timerExhausted = false`), while keeping
     * category enablement, custom `timerMinutes`, and all filtering rules intact.
     */
    fun withMidnightResetAt(
        nowWallMs: Long,
        timeZone: java.util.TimeZone = java.util.TimeZone.getDefault()
    ): FocusedContentSettings {
        val todayIso = localDateIsoAt(nowWallMs, timeZone)
        val resetYt = isCategoryResetDueAt(FocusedContentCategory.YOUTUBE, nowWallMs, timeZone)
        val resetSocial = isCategoryResetDueAt(FocusedContentCategory.SOCIAL, nowWallMs, timeZone)
        val resetBrowser = isCategoryResetDueAt(FocusedContentCategory.BROWSER, nowWallMs, timeZone)
        if (!resetYt && !resetSocial && !resetBrowser) return this
        return copy(
            youtubeEndAtMs = if (resetYt) 0L else youtubeEndAtMs,
            youtubeRemainingMs = if (resetYt) 0L else youtubeRemainingMs,
            youtubeTimerExhausted = if (resetYt) false else youtubeTimerExhausted,
            youtubeTimerDateIso = if (resetYt) todayIso else youtubeTimerDateIso,
            socialEndAtMs = if (resetSocial) 0L else socialEndAtMs,
            socialRemainingMs = if (resetSocial) 0L else socialRemainingMs,
            socialTimerExhausted = if (resetSocial) false else socialTimerExhausted,
            socialTimerDateIso = if (resetSocial) todayIso else socialTimerDateIso,
            browserEndAtMs = if (resetBrowser) 0L else browserEndAtMs,
            browserRemainingMs = if (resetBrowser) 0L else browserRemainingMs,
            browserTimerExhausted = if (resetBrowser) false else browserTimerExhausted,
            browserTimerDateIso = if (resetBrowser) todayIso else browserTimerDateIso
        )
    }

    fun timerPhaseAt(
        category: FocusedContentCategory,
        nowWallMs: Long
    ): FocusedCategoryTimerPhase {
        if (!isEnabledFor(category)) return FocusedCategoryTimerPhase.OFF
        val budgetMs = timerBudgetMillisFor(category)
        if (budgetMs <= 0L) return FocusedCategoryTimerPhase.OFF
        if (isCategoryResetDueAt(category, nowWallMs)) {
            return FocusedCategoryTimerPhase.ARMED
        }
        val endAt = endAtMsFor(category)
        if (isTimerExhaustedFor(category) || endAt in 1L..nowWallMs) {
            return FocusedCategoryTimerPhase.EXHAUSTED
        }
        if (endAt > nowWallMs) {
            return FocusedCategoryTimerPhase.RUNNING
        }
        val savedRemaining = storedRemainingMsFor(category)
        if (savedRemaining in 1L until budgetMs) {
            return FocusedCategoryTimerPhase.PAUSED
        }
        return FocusedCategoryTimerPhase.ARMED
    }

    fun isAllowanceActiveAt(category: FocusedContentCategory, nowWallMs: Long): Boolean {
        return timerPhaseAt(category, nowWallMs) == FocusedCategoryTimerPhase.RUNNING
    }

    fun shouldAutoStartTimerAt(category: FocusedContentCategory, nowWallMs: Long): Boolean {
        val phase = timerPhaseAt(category, nowWallMs)
        return phase == FocusedCategoryTimerPhase.ARMED || phase == FocusedCategoryTimerPhase.PAUSED
    }

    /**
     * Returns true when [category] should actively enforce its restriction at [nowWallMs]:
     * - Category is enabled AND has no timer configured ([FocusedCategoryTimerPhase.OFF]), OR
     * - Category is enabled AND its watch-allowance timer has elapsed ([FocusedCategoryTimerPhase.EXHAUSTED]).
     * Returns false while [FocusedCategoryTimerPhase.ARMED], [FocusedCategoryTimerPhase.PAUSED]
     * (will auto-start/resume timer on restricted watch), or [FocusedCategoryTimerPhase.RUNNING]
     * (user is within their allowed watch window).
     */
    fun shouldEnforceRestrictionAt(category: FocusedContentCategory, nowWallMs: Long): Boolean {
        if (!isEnabledFor(category)) return false
        return when (timerPhaseAt(category, nowWallMs)) {
            FocusedCategoryTimerPhase.OFF,
            FocusedCategoryTimerPhase.EXHAUSTED -> true
            FocusedCategoryTimerPhase.ARMED,
            FocusedCategoryTimerPhase.PAUSED,
            FocusedCategoryTimerPhase.RUNNING -> false
        }
    }

    /**
     * Starts (from [FocusedCategoryTimerPhase.ARMED]) or resumes (from [FocusedCategoryTimerPhase.PAUSED])
     * [category]'s watch-allowance timer at [nowWallMs]. No-op if already running, off, or exhausted.
     */
    fun withTimerStartedAt(
        category: FocusedContentCategory,
        nowWallMs: Long
    ): FocusedContentSettings {
        val normalized = withMidnightResetAt(nowWallMs)
        val phase = normalized.timerPhaseAt(category, nowWallMs)
        if (phase != FocusedCategoryTimerPhase.ARMED && phase != FocusedCategoryTimerPhase.PAUSED) {
            return normalized
        }
        val budgetMs = normalized.timerBudgetMillisFor(category)
        if (budgetMs <= 0L) return normalized
        val durationToRunMs = if (phase == FocusedCategoryTimerPhase.PAUSED) {
            normalized.storedRemainingMsFor(category).coerceIn(1L, budgetMs)
        } else {
            budgetMs
        }
        val newEndAt = nowWallMs + durationToRunMs
        val todayIso = localDateIsoAt(nowWallMs)
        return when (category) {
            FocusedContentCategory.YOUTUBE -> normalized.copy(
                youtubeEndAtMs = newEndAt,
                youtubeRemainingMs = durationToRunMs,
                youtubeTimerExhausted = false,
                youtubeTimerDateIso = todayIso
            )
            FocusedContentCategory.SOCIAL -> normalized.copy(
                socialEndAtMs = newEndAt,
                socialRemainingMs = durationToRunMs,
                socialTimerExhausted = false,
                socialTimerDateIso = todayIso
            )
            FocusedContentCategory.BROWSER -> normalized.copy(
                browserEndAtMs = newEndAt,
                browserRemainingMs = durationToRunMs,
                browserTimerExhausted = false,
                browserTimerDateIso = todayIso
            )
        }
    }

    /**
     * Pauses [category]'s currently running watch-allowance timer at [nowWallMs] when the user
     * stops watching restricted content. Preserves exact remaining allowance in `remainingMs`
     * (or transitions to [FocusedCategoryTimerPhase.EXHAUSTED] if remaining time already reached 0).
     */
    fun withTimerPausedAt(
        category: FocusedContentCategory,
        nowWallMs: Long
    ): FocusedContentSettings {
        val normalized = withMidnightResetAt(nowWallMs)
        if (isCategoryResetDueAt(category, nowWallMs)) return normalized
        val endAt = normalized.endAtMsFor(category)
        if (endAt <= 0L) return normalized
        val enabled = normalized.isEnabledFor(category)
        val budgetMs = normalized.timerBudgetMillisFor(category)
        if (!enabled || budgetMs <= 0L) {
            return normalized.clearTimerStateFor(category, exhausted = false)
        }
        val remaining = (endAt - nowWallMs).coerceIn(0L, budgetMs)
        if (remaining <= 0L) {
            return normalized.clearTimerStateFor(category, exhausted = true)
        }
        return when (category) {
            FocusedContentCategory.YOUTUBE -> normalized.copy(
                youtubeEndAtMs = 0L,
                youtubeRemainingMs = remaining,
                youtubeTimerExhausted = false
            )
            FocusedContentCategory.SOCIAL -> normalized.copy(
                socialEndAtMs = 0L,
                socialRemainingMs = remaining,
                socialTimerExhausted = false
            )
            FocusedContentCategory.BROWSER -> normalized.copy(
                browserEndAtMs = 0L,
                browserRemainingMs = remaining,
                browserTimerExhausted = false
            )
        }
    }

    fun withAllRunningTimersPausedAt(
        nowWallMs: Long,
        exceptCategory: FocusedContentCategory? = null
    ): FocusedContentSettings {
        var result = withMidnightResetAt(nowWallMs)
        for (category in FocusedContentCategory.entries) {
            if (category != exceptCategory && result.endAtMsFor(category) > 0L) {
                result = result.withTimerPausedAt(category, nowWallMs)
            }
        }
        return result
    }

    private fun clearTimerStateFor(
        category: FocusedContentCategory,
        exhausted: Boolean
    ): FocusedContentSettings = when (category) {
        FocusedContentCategory.YOUTUBE -> copy(
            youtubeEndAtMs = 0L,
            youtubeRemainingMs = 0L,
            youtubeTimerExhausted = exhausted
        )
        FocusedContentCategory.SOCIAL -> copy(
            socialEndAtMs = 0L,
            socialRemainingMs = 0L,
            socialTimerExhausted = exhausted
        )
        FocusedContentCategory.BROWSER -> copy(
            browserEndAtMs = 0L,
            browserRemainingMs = 0L,
            browserTimerExhausted = exhausted
        )
    }

    fun isCategoryActiveAt(category: FocusedContentCategory, nowWallMs: Long): Boolean {
        return isEnabledFor(category)
    }

    fun remainingMillisFor(category: FocusedContentCategory, nowWallMs: Long): Long {
        return when (timerPhaseAt(category, nowWallMs)) {
            FocusedCategoryTimerPhase.RUNNING -> (endAtMsFor(category) - nowWallMs).coerceAtLeast(0L)
            FocusedCategoryTimerPhase.PAUSED -> storedRemainingMsFor(category)
                .coerceIn(0L, timerBudgetMillisFor(category))
            FocusedCategoryTimerPhase.ARMED -> timerBudgetMillisFor(category)
            FocusedCategoryTimerPhase.OFF,
            FocusedCategoryTimerPhase.EXHAUSTED -> 0L
        }
    }

    fun hasActiveTimerAt(category: FocusedContentCategory, nowWallMs: Long): Boolean {
        return timerPhaseAt(category, nowWallMs) == FocusedCategoryTimerPhase.RUNNING
    }

    fun hasAnyActiveTimerAt(nowWallMs: Long): Boolean {
        return FocusedContentCategory.entries.any { hasActiveTimerAt(it, nowWallMs) }
    }

    fun hasAnyExpiredTimerAt(nowWallMs: Long): Boolean {
        return FocusedContentCategory.entries.any { category ->
            if (isCategoryResetDueAt(category, nowWallMs)) return@any false
            val endAt = endAtMsFor(category)
            val remaining = storedRemainingMsFor(category)
            val enabled = isEnabledFor(category)
            val exhausted = isTimerExhaustedFor(category)
            (enabled && endAt in 1L..nowWallMs) || (!enabled && (endAt > 0L || remaining > 0L || exhausted))
        }
    }

    /**
     * Returns an effective snapshot at [nowWallMs] where any category from a previous calendar day
     * resets at 12:00 AM midnight to its full daily allowance, and any running same-day allowance
     * timer that has elapsed transitions to exhausted (`endAtMs = 0L`, `timerExhausted = true`)
     * while keeping Focused Content ENABLED so restrictions immediately take over.
     */
    fun effectiveAt(nowWallMs: Long): FocusedContentSettings {
        val dayNormalized = withMidnightResetAt(nowWallMs)
        val ytExpired = dayNormalized.youtubeEnabled && dayNormalized.youtubeEndAtMs in 1L..nowWallMs
        val socialExpired = dayNormalized.socialEnabled && dayNormalized.socialEndAtMs in 1L..nowWallMs
        val browserExpired = dayNormalized.browserEnabled && dayNormalized.browserEndAtMs in 1L..nowWallMs
        val ytStaleOff = !dayNormalized.youtubeEnabled &&
            (dayNormalized.youtubeEndAtMs > 0L || dayNormalized.youtubeRemainingMs > 0L || dayNormalized.youtubeTimerExhausted)
        val socialStaleOff = !dayNormalized.socialEnabled &&
            (dayNormalized.socialEndAtMs > 0L || dayNormalized.socialRemainingMs > 0L || dayNormalized.socialTimerExhausted)
        val browserStaleOff = !dayNormalized.browserEnabled &&
            (dayNormalized.browserEndAtMs > 0L || dayNormalized.browserRemainingMs > 0L || dayNormalized.browserTimerExhausted)
        if (!ytExpired && !socialExpired && !browserExpired &&
            !ytStaleOff && !socialStaleOff && !browserStaleOff
        ) {
            return dayNormalized
        }
        return dayNormalized.copy(
            youtubeEndAtMs = if (ytExpired || ytStaleOff) 0L else dayNormalized.youtubeEndAtMs,
            youtubeRemainingMs = if (ytExpired || ytStaleOff) 0L else dayNormalized.youtubeRemainingMs,
            youtubeTimerExhausted = when {
                ytExpired -> true
                ytStaleOff -> false
                else -> dayNormalized.youtubeTimerExhausted
            },
            socialEndAtMs = if (socialExpired || socialStaleOff) 0L else dayNormalized.socialEndAtMs,
            socialRemainingMs = if (socialExpired || socialStaleOff) 0L else dayNormalized.socialRemainingMs,
            socialTimerExhausted = when {
                socialExpired -> true
                socialStaleOff -> false
                else -> dayNormalized.socialTimerExhausted
            },
            browserEndAtMs = if (browserExpired || browserStaleOff) 0L else dayNormalized.browserEndAtMs,
            browserRemainingMs = if (browserExpired || browserStaleOff) 0L else dayNormalized.browserRemainingMs,
            browserTimerExhausted = when {
                browserExpired -> true
                browserStaleOff -> false
                else -> dayNormalized.browserTimerExhausted
            }
        )
    }

    fun nextExpirationAtMs(nowWallMs: Long): Long? {
        return FocusedContentCategory.entries
            .mapNotNull { category ->
                if (timerPhaseAt(category, nowWallMs) != FocusedCategoryTimerPhase.RUNNING) {
                    return@mapNotNull null
                }
                endAtMsFor(category).takeIf { it > nowWallMs }
            }
            .minOrNull()
    }

    companion object {
        const val MAX_CATEGORY_TIMER_MINUTES = 180 // 3 hours max per category
        val TIMER_PRESET_MINUTES: List<Int> = listOf(0, 15, 30, 60, 120, 180)

        fun localDateIsoAt(
            nowWallMs: Long,
            timeZone: java.util.TimeZone = java.util.TimeZone.getDefault()
        ): String {
            val cal = java.util.Calendar.getInstance(timeZone).apply {
                timeInMillis = nowWallMs
            }
            return com.example.domain.IsleDate.fromCalendar(cal).toIso()
        }

        fun nextLocalMidnightMillis(
            nowWallMs: Long,
            timeZone: java.util.TimeZone = java.util.TimeZone.getDefault()
        ): Long {
            val cal = java.util.Calendar.getInstance(timeZone).apply {
                timeInMillis = nowWallMs
                set(java.util.Calendar.HOUR_OF_DAY, 0)
                set(java.util.Calendar.MINUTE, 0)
                set(java.util.Calendar.SECOND, 0)
                set(java.util.Calendar.MILLISECOND, 0)
                add(java.util.Calendar.DAY_OF_MONTH, 1)
            }
            return cal.timeInMillis
        }

        fun clampTimerMinutes(minutes: Int): Int =
            minutes.coerceIn(0, MAX_CATEGORY_TIMER_MINUTES)

        fun computeEndAtMs(timerMinutes: Int, nowWallMs: Long): Long {
            val clamped = clampTimerMinutes(timerMinutes)
            return if (clamped > 0) nowWallMs + clamped * 60_000L else 0L
        }

        fun formatDurationShort(totalMinutes: Int): String {
            val clamped = clampTimerMinutes(totalMinutes)
            if (clamped <= 0) return "Off"
            val hours = clamped / 60
            val mins = clamped % 60
            return when {
                hours > 0 && mins > 0 -> "${hours}h ${mins}m"
                hours > 0 -> "${hours}h"
                else -> "${mins}m"
            }
        }

        fun formatCountdown(remainingMs: Long): String {
            val totalSeconds = ((remainingMs + 999L) / 1_000L).coerceAtLeast(0L)
            val hours = totalSeconds / 3600L
            val minutes = (totalSeconds % 3600L) / 60L
            val seconds = totalSeconds % 60L
            return when {
                hours > 0L -> "%dh %02dm %02ds".format(hours, minutes, seconds)
                minutes > 0L -> "%dm %02ds".format(minutes, seconds)
                else -> "%ds".format(seconds)
            }
        }
    }
}

data class FocusedContentEnvironment(
    val isAccessibilityEnabledInSettings: Boolean = false,
    val isAccessibilityServiceConnected: Boolean = false,
    val youtubeInstall: PlatformInstallInfo = PlatformInstallInfo(
        packageName = YOUTUBE_PACKAGE,
        displayName = "YouTube",
        isInstalled = false
    ),
    val socialInstalls: Map<SocialPlatform, PlatformInstallInfo> = SocialPlatform.entries.associateWith {
        PlatformInstallInfo(
            packageName = it.primaryPackage,
            displayName = it.displayName,
            isInstalled = false
        )
    },
    val supportedBrowsers: List<SupportedBrowserStatus> = emptyList()
) {
    val installedBrowsers: List<SupportedBrowserStatus>
        get() = supportedBrowsers.filter { it.isInstalled }

    val hasAnySupportedBrowserInstalled: Boolean
        get() = installedBrowsers.isNotEmpty()

    companion object {
        const val YOUTUBE_PACKAGE = "com.google.android.youtube"
    }
}
