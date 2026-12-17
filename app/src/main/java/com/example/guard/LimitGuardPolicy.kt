package com.example.guard

import com.example.domain.VacationLockState
import com.example.domain.VacationPolicy
import com.example.domain.discipline.DisciplinePolicy

enum class GuardAction {
    ALLOW,
    BOUNCE_FOCUS_LOCK,
    BLOCK_APP_PERMANENT,
    BLOCK_DAILY_LIMIT,
    BLOCK_DISCIPLINE_DAILY_LIMIT,
    SCHEDULE_LIMIT_CHECK
}

data class GuardEvaluation(
    val action: GuardAction,
    val scheduleDelayMs: Long = 0L,
    val vacationExpired: Boolean = false
)

/**
 * Snapshot of a visible interactive window reported by `AccessibilityService.getWindows()`
 * while a Focus Session is active (Normal or Discipline Mode).
 */
data class FocusWindowSnapshot(
    val packageName: String,
    val className: String = "",
    val isApplicationWindow: Boolean = true,
    val isPictureInPicture: Boolean = false,
    val isFloatingOrSmallBounds: Boolean = false,
    val isActive: Boolean = false,
    val isFocused: Boolean = false
)

enum class FocusWindowViolationType {
    NONE,
    SMART_SIDEBAR_OPEN,
    FLOATING_OR_SMALL_APP_WINDOW,
    FULLSCREEN_OTHER_APP_WINDOW
}

data class FocusWindowEvaluation(
    val violation: FocusWindowViolationType = FocusWindowViolationType.NONE,
    val offendingPackage: String? = null
) {
    val hasViolation: Boolean
        get() = violation != FocusWindowViolationType.NONE
}

/**
 * Pure Kotlin decision engine for [GuardAccessibilityService].
 *
 * Guarantees:
 * - Focus-timer lock is NEVER disabled or affected by vacation mode. While active, ANY other
 *   foreground package (launcher, Recents, other apps, Settings, package installer) bounces
 *   immediately back to Build. Calls, emergency apps, SystemUI (excluding legacy RecentsActivity),
 *   and keyboards remain allowed.
 * - Completely blocked apps are always blocked whenever opened (except exempt system/calling/own apps).
 * - When Discipline Mode is active and the configured daily screen-time limit is reached, ALL
 *   other apps are blocked until the next daily reset or authorized deactivation, while ONLY
 *   the automatically detected Phone (Call) app (plus emergency/in-call UI, Build, Settings,
 *   SystemUI, keyboards, and the Home launcher) remains accessible.
 * - While vacation is locked on (and Discipline Mode is not enforcing daily limit), per-app
 *   daily-limit blocking is suspended, re-enabling the exact moment the lock expires.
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
        isAppBlocked: Boolean = false,
        disciplineModeEnabled: Boolean = false,
        disciplineTotalUsedMillisToday: Long = 0L,
        disciplineDailyGoalMinutes: Int = 0,
        disciplineLimitLatchedDateIso: String = "",
        todayDateIso: String = "",
        isEssentialApp: Boolean = false,
        disciplineExemptPackages: Set<String> = emptySet()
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

        // 3. Discipline Mode strict daily screen-time enforcement (blocks inaccessible apps except Phone, Settings, and Home).
        val isPhoneHomeOrSettingsForDiscipline = foregroundPackage in disciplineExemptPackages ||
            isAlwaysExemptForDisciplinePackage(foregroundPackage)

        var disciplineScheduleDelayMs = 0L
        if (disciplineModeEnabled && !isPhoneHomeOrSettingsForDiscipline) {
            val disciplineEnforced = DisciplinePolicy.isDailyLimitEnforced(
                disciplineEnabled = true,
                usedMillisToday = disciplineTotalUsedMillisToday,
                dailyGoalMinutes = disciplineDailyGoalMinutes,
                latchedDateIso = disciplineLimitLatchedDateIso,
                todayDateIso = todayDateIso
            )
            if (disciplineEnforced) {
                return GuardEvaluation(
                    action = GuardAction.BLOCK_DISCIPLINE_DAILY_LIMIT,
                    scheduleDelayMs = 0L,
                    vacationExpired = vacationExpired
                )
            }
            val remainingDailyMs = DisciplinePolicy.remainingDailyBudgetMillis(
                disciplineEnabled = true,
                usedMillisToday = disciplineTotalUsedMillisToday,
                dailyGoalMinutes = disciplineDailyGoalMinutes,
                latchedDateIso = disciplineLimitLatchedDateIso,
                todayDateIso = todayDateIso
            )
            if (remainingDailyMs > 0L) {
                disciplineScheduleDelayMs = remainingDailyMs.coerceAtLeast(250L)
            }
        }

        // 4. While vacation is locked on, suspend per-app daily-limit blocking.
        if (vacationLockedOn) {
            return if (disciplineScheduleDelayMs > 0L) {
                GuardEvaluation(
                    action = GuardAction.SCHEDULE_LIMIT_CHECK,
                    scheduleDelayMs = disciplineScheduleDelayMs,
                    vacationExpired = false
                )
            } else {
                GuardEvaluation(action = GuardAction.ALLOW, vacationExpired = false)
            }
        }

        // 5. Per-app daily limit enforcement.
        val limitMinutes = limitMinutesForPackage
        if (limitMinutes != null && limitMinutes > 0) {
            val limitMs = limitMinutes.toLong() * 60_000L
            val safeUsedMs = usedMillisToday.coerceAtLeast(0L)
            if (safeUsedMs >= limitMs) {
                return GuardEvaluation(
                    action = GuardAction.BLOCK_DAILY_LIMIT,
                    scheduleDelayMs = 0L,
                    vacationExpired = vacationExpired
                )
            }
            val appDelayMs = (limitMs - safeUsedMs).coerceAtLeast(250L)
            val nextCheckMs = if (disciplineScheduleDelayMs > 0L) {
                minOf(appDelayMs, disciplineScheduleDelayMs)
            } else {
                appDelayMs
            }
            return GuardEvaluation(
                action = GuardAction.SCHEDULE_LIMIT_CHECK,
                scheduleDelayMs = nextCheckMs,
                vacationExpired = vacationExpired
            )
        }

        return if (disciplineScheduleDelayMs > 0L) {
            GuardEvaluation(
                action = GuardAction.SCHEDULE_LIMIT_CHECK,
                scheduleDelayMs = disciplineScheduleDelayMs,
                vacationExpired = vacationExpired
            )
        } else {
            GuardEvaluation(action = GuardAction.ALLOW, vacationExpired = vacationExpired)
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

    /**
     * Evaluates ALL currently visible windows during an active Focus Session (Normal or Discipline
     * Mode) so OEM Smart Sidebars, floating/freeform small windows, pop-up views, PiP windows, and
     * split-screen panes cannot bypass the Focus lock even when Build remains visible underneath.
     */
    fun evaluateFocusSessionWindows(
        windows: List<FocusWindowSnapshot>,
        ownPackage: String,
        exemptPackages: Set<String>,
        focusSessionActive: Boolean
    ): FocusWindowEvaluation {
        if (!focusSessionActive || windows.isEmpty()) {
            return FocusWindowEvaluation()
        }

        val hasOwnWindowVisible = windows.any { it.packageName == ownPackage }

        // First priority: any non-exempt application window (floating/small, PiP, split-screen, or fullscreen).
        var firstFullscreenOtherPkg: String? = null
        var firstSmartSidebarPkg: String? = null

        for (win in windows) {
            val pkg = win.packageName.trim()
            if (pkg.isBlank() || pkg == ownPackage) continue

            // Check OEM Smart Sidebar / Floating Dock / Edge Panel overlays first (can be system or app type).
            if (isSmartSidebarOrFloatingLauncherPackage(pkg, win.className, win.isFloatingOrSmallBounds)) {
                if (firstSmartSidebarPkg == null) {
                    firstSmartSidebarPkg = pkg
                }
                continue
            }

            if (!win.isApplicationWindow) continue

            val isLegacySystemUiRecents = pkg.equals("com.android.systemui", ignoreCase = true) &&
                win.className.contains("recents", ignoreCase = true)
            val isSystemCredentialPrompt = (pkg.equals("com.android.settings", ignoreCase = true) ||
                pkg.equals("com.android.systemui", ignoreCase = true)) && (
                win.className.contains("ConfirmDeviceCredential", ignoreCase = true) ||
                    win.className.contains("ConfirmLock", ignoreCase = true) ||
                    win.className.contains("BiometricPrompt", ignoreCase = true)
                )

            val isExempt = isSystemCredentialPrompt ||
                (!isLegacySystemUiRecents && (
                    pkg in exemptPackages ||
                        isAlwaysExemptSystemPackage(pkg)
                    ))
            if (isExempt) continue

            val isFloatingOrCoexisting = win.isFloatingOrSmallBounds ||
                win.isPictureInPicture ||
                hasOwnWindowVisible
            if (isFloatingOrCoexisting) {
                return FocusWindowEvaluation(
                    violation = FocusWindowViolationType.FLOATING_OR_SMALL_APP_WINDOW,
                    offendingPackage = pkg
                )
            }
            if (firstFullscreenOtherPkg == null) {
                firstFullscreenOtherPkg = pkg
            }
        }

        if (firstSmartSidebarPkg != null) {
            return FocusWindowEvaluation(
                violation = FocusWindowViolationType.SMART_SIDEBAR_OPEN,
                offendingPackage = firstSmartSidebarPkg
            )
        }

        if (firstFullscreenOtherPkg != null) {
            return FocusWindowEvaluation(
                violation = FocusWindowViolationType.FULLSCREEN_OTHER_APP_WINDOW,
                offendingPackage = firstFullscreenOtherPkg
            )
        }

        return FocusWindowEvaluation()
    }

    /**
     * Identifies OEM Smart Sidebar, Edge Panel, Floating Dock, and Freeform launcher overlays
     * (ColorOS/Realme UI/OxygenOS Smart Sidebar, MIUI/HyperOS Floating Sidebar, Samsung Edge Panel,
     * Vivo/iQOO/Honor/Huawei/Motorola multi-window docks).
     */
    fun isSmartSidebarOrFloatingLauncherPackage(
        pkg: String,
        className: String = "",
        isFloatingOrSmallBounds: Boolean = false
    ): Boolean {
        val lower = pkg.lowercase()
        val clsLower = className.lowercase()
        if (lower.contains("smartsidebar") ||
            lower.contains("floatassistant") ||
            lower.contains("assistiveball") ||
            lower.contains("floatball") ||
            lower.contains("cocktailbar") ||
            lower.contains("edgepanel") ||
            lower.contains("freeform") ||
            lower.contains("smartmultiwindow") ||
            lower.contains("multiwindow") ||
            lower.contains("sidebar") ||
            lower.contains("floatingwindow") ||
            lower.contains("oplus.float") ||
            lower.contains("coloros.float")
        ) {
            return true
        }
        // MIUI / HyperOS Game Turbo & Video Toolbox sidebar lives inside com.miui.securitycenter.
        if (lower == "com.miui.securitycenter" && (
                isFloatingOrSmallBounds ||
                    clsLower.contains("dock") ||
                    clsLower.contains("sidebar") ||
                    clsLower.contains("float") ||
                    clsLower.contains("freeform") ||
                    clsLower.contains("gamebooster")
                )
        ) {
            return true
        }
        return false
    }

    /**
     * During Discipline Mode daily screen-time blocking, the automatically detected Phone
     * (Call) app (via `exemptPackages`/`isAlwaysExemptSystemPackage`), device Settings,
     * essential OS dialogs (permission/package installer/resolver), and Home launchers
     * remain accessible.
     */
    fun isAlwaysExemptForDisciplinePackage(pkg: String): Boolean {
        val lower = pkg.lowercase()
        return lower == "com.android.settings" ||
            lower == "com.samsung.android.settings" ||
            lower == "com.coloros.settings" ||
            lower == "com.oplus.settings" ||
            lower == "com.miui.home" ||
            lower == "org.lineageos.trebuchet" ||
            lower == "com.bbk.launcher2" ||
            lower == "com.android.permissioncontroller" ||
            lower == "com.google.android.permissioncontroller" ||
            lower == "com.android.packageinstaller" ||
            lower == "com.google.android.packageinstaller" ||
            lower == "com.android.intentresolver" ||
            lower.contains("launcher")
    }
}
