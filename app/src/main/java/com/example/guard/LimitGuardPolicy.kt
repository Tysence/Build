package com.example.guard

import com.example.domain.VacationLockState
import com.example.domain.VacationPolicy

enum class GuardAction {
    ALLOW,
    BOUNCE_FOCUS_LOCK,
    BLOCK_APP_PERMANENT,
    BLOCK_DAILY_LIMIT,
    SCHEDULE_LIMIT_CHECK
}

data class GuardEvaluation(
    val action: GuardAction,
    val scheduleDelayMs: Long = 0L,
    val vacationExpired: Boolean = false
)

/**
 * Pure Kotlin decision engine for [GuardAccessibilityService].
 *
 * Guarantees:
 * - Focus-timer lock is NEVER disabled or affected by vacation mode. While active, ANY other
 *   foreground package (launcher, Recents, other apps, Settings, package installer) bounces
 *   immediately back to Build. Calls, emergency apps, SystemUI (excluding legacy RecentsActivity),
 *   and keyboards remain allowed.
 * - Completely blocked apps are always blocked whenever opened (except exempt system/calling/own apps).
 * - While vacation is locked on, daily-limit blocking is suspended (only Vacation mode can disable
 *   daily-limit blocking), re-enabling the exact moment the lock expires.
 * - Build, default dialer, in-call UI, emergency apps, SystemUI, and keyboards are never blocked.
 */
object LimitGuardPolicy {

    fun evaluateForegroundApp(
        foregroundPackage: String,
        ownPackage: String,
        exemptPackages: Set<String>,
        focusSessionActive: Boolean,
        vacationLock: VacationLockState,
        limitMinutesForPackage: Int?,
        usedMillisToday: Long,
        nowWallMs: Long,
        nowElapsedMs: Long,
        currentBootCount: Int,
        foregroundClassName: String = "",
        isAppBlocked: Boolean = false
    ): GuardEvaluation {
        val vacationExpired = VacationPolicy.isLockExpired(
            state = vacationLock,
            nowWallMs = nowWallMs,
            nowElapsedMs = nowElapsedMs,
            currentBootCount = currentBootCount
        )
        val vacationLockedOn = VacationPolicy.isLockActive(
            state = vacationLock,
            nowWallMs = nowWallMs,
            nowElapsedMs = nowElapsedMs,
            currentBootCount = currentBootCount
        )

        val isOwnApp = foregroundPackage == ownPackage
        val isLegacySystemUiRecents = foregroundPackage.equals("com.android.systemui", ignoreCase = true) &&
            foregroundClassName.contains("recents", ignoreCase = true)
        val isSystemCredentialPrompt = (foregroundPackage.equals("com.android.settings", ignoreCase = true) ||
            foregroundPackage.equals("com.android.systemui", ignoreCase = true)) && (
            foregroundClassName.contains("ConfirmDeviceCredential", ignoreCase = true) ||
                foregroundClassName.contains("ConfirmLock", ignoreCase = true) ||
                foregroundClassName.contains("BiometricPrompt", ignoreCase = true)
            )

        val isExemptForFocus = isOwnApp ||
            isSystemCredentialPrompt ||
            (!isLegacySystemUiRecents && (
                foregroundPackage in exemptPackages ||
                    isAlwaysExemptSystemPackage(foregroundPackage)
                ))

        // 1. Focus-timer lock is NOT affected by vacation.
        if (focusSessionActive) {
            return if (isExemptForFocus) {
                GuardEvaluation(action = GuardAction.ALLOW, vacationExpired = vacationExpired)
            } else {
                GuardEvaluation(action = GuardAction.BOUNCE_FOCUS_LOCK, vacationExpired = vacationExpired)
            }
        }

        // Never block Build, dialer, in-call, emergency, SystemUI, or keyboards.
        val isExemptForLimits = isOwnApp ||
            foregroundPackage in exemptPackages ||
            isAlwaysExemptSystemPackage(foregroundPackage)
        if (isExemptForLimits) {
            return GuardEvaluation(action = GuardAction.ALLOW, vacationExpired = vacationExpired)
        }

        // 2. Complete app block always blocks the app regardless of daily usage.
        if (isAppBlocked) {
            return GuardEvaluation(
                action = GuardAction.BLOCK_APP_PERMANENT,
                scheduleDelayMs = 0L,
                vacationExpired = vacationExpired
            )
        }

        // 3. While vacation is locked on, suspend all daily-limit blocking and scheduled checks.
        if (vacationLockedOn) {
            return GuardEvaluation(action = GuardAction.ALLOW, vacationExpired = false)
        }

        // 4. Daily app-limit enforcement.
        val limitMinutes = limitMinutesForPackage ?: return GuardEvaluation(
            action = GuardAction.ALLOW,
            vacationExpired = vacationExpired
        )
        if (limitMinutes <= 0) {
            return GuardEvaluation(action = GuardAction.ALLOW, vacationExpired = vacationExpired)
        }

        val limitMs = limitMinutes.toLong() * 60_000L
        val safeUsedMs = usedMillisToday.coerceAtLeast(0L)
        return if (safeUsedMs >= limitMs) {
            GuardEvaluation(
                action = GuardAction.BLOCK_DAILY_LIMIT,
                scheduleDelayMs = 0L,
                vacationExpired = vacationExpired
            )
        } else {
            GuardEvaluation(
                action = GuardAction.SCHEDULE_LIMIT_CHECK,
                scheduleDelayMs = (limitMs - safeUsedMs).coerceAtLeast(250L),
                vacationExpired = vacationExpired
            )
        }
    }

    fun isAlwaysExemptSystemPackage(pkg: String): Boolean {
        val lower = pkg.lowercase()
        return lower == "com.android.systemui" ||
            lower == "android" ||
            lower == "com.android.phone" ||
            lower == "com.android.server.telecom" ||
            lower == "com.google.android.apps.safetyhub" ||
            lower.contains("incallui") ||
            lower.contains("telecom") ||
            lower.contains("dialer") ||
            lower.contains("emergency") ||
            lower.contains("inputmethod") ||
            lower.contains("keyboard") ||
            lower.contains("gboard")
    }
}
