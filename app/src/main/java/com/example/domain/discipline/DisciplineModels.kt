package com.example.domain.discipline

import com.example.ui.theme.DesignStyle

/**
 * Result of reading Android's real system-wide grayscale setting
 * (`Settings.Secure.accessibility_display_daltonizer_enabled` and
 * `Settings.Secure.accessibility_display_daltonizer`).
 */
enum class GrayscaleStatus {
    /** System color correction is enabled AND explicitly set to Grayscale (monochromacy = 0). */
    ACTIVE_GRAYSCALE,

    /** System color correction is currently disabled. */
    DISABLED,

    /** System color correction is enabled, but set to a non-grayscale filter (e.g. Protanomaly/Deuteranomaly). */
    WRONG_CORRECTION_MODE,

    /** Device/OEM prevented reading the system color-correction setting. */
    UNAVAILABLE
}

data class GrayscaleVerification(
    val status: GrayscaleStatus,
    val rawModeCode: Int? = null
) {
    val isVerifiedGrayscale: Boolean
        get() = status == GrayscaleStatus.ACTIVE_GRAYSCALE
}

/**
 * Record of a Focus Session completed during the current Discipline Mode period.
 * All Discipline records are permanently cleared when the user leaves Discipline Mode.
 */
data class DisciplineFocusSessionRecord(
    val id: Long,
    val sessionName: String = "",
    val startedAtMs: Long,
    val endedAtMs: Long,
    val durationSeconds: Int
)

/**
 * Persisted Discipline & Obsession mode state stored atomically in DataStore.
 */
data class DisciplineModeState(
    val disciplineEnabled: Boolean = false,
    val obsessionEnabled: Boolean = false,
    val previousDesignStyle: DesignStyle? = null,
    val dailyLimitLockedDateIso: String = "",
    val startedAtMs: Long = 0L,
    val obsessionStartedAtMs: Long = 0L
) {
    val isStyleLockedToMinimal: Boolean
        get() = disciplineEnabled && obsessionEnabled
}

/**
 * Explicit outcome of attempting to enable or disable Discipline Mode.
 */
sealed interface DisciplineToggleResult {
    data class Updated(val state: DisciplineModeState) : DisciplineToggleResult

    data class BlockedLimitExceedsMax(
        val currentLimitMinutes: Int,
        val maxAllowedMinutes: Int = DisciplinePolicy.MAX_DISCIPLINE_DAILY_LIMIT_MINUTES
    ) : DisciplineToggleResult

    data class BlockedUsageAtOrAboveHalf(
        val usedPercent: Int
    ) : DisciplineToggleResult

    data object BlockedVacationModeActive : DisciplineToggleResult
}

/**
 * Explicit result of attempting to activate Obsession Mode.
 */
sealed interface ObsessionActivationResult {
    data class Activated(
        val state: DisciplineModeState,
        val appliedStyle: DesignStyle
    ) : ObsessionActivationResult

    data object FailedRequiresDiscipline : ObsessionActivationResult

    data class FailedGrayscaleNotActive(
        val verification: GrayscaleVerification
    ) : ObsessionActivationResult
}

/**
 * Result of reconciling persisted Discipline & Obsession state against current device reality
 * (system grayscale setting and current logical date).
 */
data class DisciplineReconcileResult(
    val state: DisciplineModeState,
    val resolvedStyle: DesignStyle,
    val changed: Boolean = false,
    val obsessionAutoDeactivated: Boolean = false,
    val dailyLimitLatchCleared: Boolean = false
)

/**
 * Honest enforcement availability state distinguishing full enforcement from missing permissions.
 */
enum class DisciplineEnforcementLevel {
    INACTIVE,
    ACTIVE,
    PARTIAL_PERMISSIONS_MISSING
}

/**
 * Complete UI state for Discipline Mode, nested Obsession Mode, and the Discipline Report.
 */
data class DisciplineUiState(
    val disciplineEnabled: Boolean = false,
    val obsessionEnabled: Boolean = false,
    val previousDesignStyle: DesignStyle? = null,
    val disciplineStartedAtMs: Long = 0L,
    val obsessionStartedAtMs: Long = 0L,
    val disciplineFocusSessions: List<DisciplineFocusSessionRecord> = emptyList(),
    val grayscaleVerification: GrayscaleVerification = GrayscaleVerification(GrayscaleStatus.DISABLED),
    val lastObsessionFailure: GrayscaleVerification? = null,
    val obsessionDeactivatedByGrayscale: Boolean = false,
    val hasUsagePermission: Boolean = false,
    val hasAccessibilityPermission: Boolean = false,
    val isAccessibilityServiceConnected: Boolean = false,
    val isFocusSessionActive: Boolean = false,
    val isDailyLimitEnforced: Boolean = false,
    val todayMillis: Long = 0L,
    val todayMinutes: Int = 0,
    val dailyLimitMinutes: Int = 180,
    val dailyUsagePercent: Int = 0,
    val canEnableDiscipline: Boolean = true,
    val canDisableDiscipline: Boolean = true,
    val isVacationModeActive: Boolean = false,
    val dayStartHour: Int = 0,
    val detectedPhoneAppName: String = "",
    val detectedPhoneAppPackage: String = ""
) {
    val isStyleLockedToMinimal: Boolean
        get() = disciplineEnabled && obsessionEnabled

    val isCommitmentActive: Boolean
        get() = disciplineEnabled && (isFocusSessionActive || isDailyLimitEnforced)

    val enforcementLevel: DisciplineEnforcementLevel
        get() = when {
            !disciplineEnabled -> DisciplineEnforcementLevel.INACTIVE
            hasUsagePermission && hasAccessibilityPermission && isAccessibilityServiceConnected ->
                DisciplineEnforcementLevel.ACTIVE
            else -> DisciplineEnforcementLevel.PARTIAL_PERMISSIONS_MISSING
        }
}
