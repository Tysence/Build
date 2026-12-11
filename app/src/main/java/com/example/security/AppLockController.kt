package com.example.security

import androidx.biometric.BiometricPrompt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class PendingAuthPurpose {
    NONE,
    UNLOCK_APP,
    ENABLE_APP_LOCK,
    DISABLE_APP_LOCK,
    STOP_FOCUS_SESSION
}

enum class AppLockFeedback {
    NONE,
    CANCELLED,
    LOCKOUT,
    LOCKOUT_PERMANENT,
    AUTH_ERROR,
    UNAVAILABLE_NO_HARDWARE,
    UNAVAILABLE_HARDWARE_BUSY,
    UNAVAILABLE_NONE_ENROLLED,
    UNAVAILABLE_SECURITY_UPDATE,
    UNAVAILABLE_UNSUPPORTED
}

data class AppLockUiState(
    val isEnabled: Boolean = false,
    val isUnlocked: Boolean = true,
    val isPromptInFlight: Boolean = false,
    val hasAutoPromptedForCycle: Boolean = false,
    val pendingPurpose: PendingAuthPurpose = PendingAuthPurpose.NONE,
    val availability: BiometricAvailability = BiometricAvailability.AVAILABLE,
    val feedback: AppLockFeedback = AppLockFeedback.NONE
) {
    /**
     * True whenever protected application content MUST be hidden behind the privacy gate.
     */
    val isLocked: Boolean
        get() = isEnabled && !isUnlocked

    /**
     * True whenever FLAG_SECURE / Recents privacy protection must be active.
     * Kept active whenever App Lock is enabled so Android never captures sensitive content
     * in the Recent Apps preview when leaving the app or while locked.
     */
    val shouldSecureWindow: Boolean
        get() = isEnabled || isLocked
}

/**
 * Pure lifecycle-safe state machine for Android-native App Lock.
 *
 * Held inside [com.example.ui.IsleViewModel] so lock/unlock state survives configuration changes
 * (screen rotation, theme switch, locale change) without allowing rotation bypasses or spurious
 * re-prompts, while always starting locked on fresh process creation if App Lock is enabled.
 */
class AppLockController(
    private val store: AppLockStore
) {
    private val initialEnabled = store.isAppLockEnabled()
    private var backgroundedDuringDisablePrompt = false

    private val _state = MutableStateFlow(
        AppLockUiState(
            isEnabled = initialEnabled,
            isUnlocked = !initialEnabled
        )
    )
    val state: StateFlow<AppLockUiState> = _state.asStateFlow()

    fun updateAvailability(availability: BiometricAvailability) {
        _state.update { current ->
            val updatedFeedback = if (availability == BiometricAvailability.AVAILABLE &&
                current.feedback.isUnavailableReason()
            ) {
                AppLockFeedback.NONE
            } else {
                current.feedback
            }
            current.copy(
                availability = availability,
                feedback = updatedFeedback
            )
        }
    }

    /**
     * Returns true only once per lock cycle when returning to foreground while locked,
     * preventing repeated BiometricPrompt loops from lifecycle callbacks.
     */
    fun shouldAutoPromptOnForeground(): Boolean {
        val s = _state.value
        return s.isLocked && !s.isPromptInFlight && !s.hasAutoPromptedForCycle
    }

    fun onPromptStarted(purpose: PendingAuthPurpose, isAutoPrompt: Boolean) {
        backgroundedDuringDisablePrompt = false
        _state.update { current ->
            current.copy(
                isPromptInFlight = true,
                pendingPurpose = purpose,
                hasAutoPromptedForCycle = if (isAutoPrompt) true else current.hasAutoPromptedForCycle,
                feedback = AppLockFeedback.NONE
            )
        }
    }

    fun onPromptUnavailable(availability: BiometricAvailability, purpose: PendingAuthPurpose) {
        backgroundedDuringDisablePrompt = false
        val feedback = availabilityToFeedback(availability)
        _state.update { current ->
            current.copy(
                availability = availability,
                isPromptInFlight = false,
                pendingPurpose = PendingAuthPurpose.NONE,
                hasAutoPromptedForCycle = if (purpose == PendingAuthPurpose.UNLOCK_APP) {
                    true
                } else {
                    current.hasAutoPromptedForCycle
                },
                feedback = feedback
            )
        }
    }

    fun onAuthenticationSucceeded(): PendingAuthPurpose {
        backgroundedDuringDisablePrompt = false
        val purpose = _state.value.pendingPurpose
        when (purpose) {
            PendingAuthPurpose.UNLOCK_APP -> {
                _state.update { current ->
                    current.copy(
                        isUnlocked = true,
                        isPromptInFlight = false,
                        pendingPurpose = PendingAuthPurpose.NONE,
                        feedback = AppLockFeedback.NONE
                    )
                }
            }
            PendingAuthPurpose.ENABLE_APP_LOCK -> {
                store.setAppLockEnabled(true)
                _state.update { current ->
                    current.copy(
                        isEnabled = true,
                        isUnlocked = true,
                        isPromptInFlight = false,
                        hasAutoPromptedForCycle = false,
                        pendingPurpose = PendingAuthPurpose.NONE,
                        feedback = AppLockFeedback.NONE
                    )
                }
            }
            PendingAuthPurpose.DISABLE_APP_LOCK -> {
                store.setAppLockEnabled(false)
                _state.update { current ->
                    current.copy(
                        isEnabled = false,
                        isUnlocked = true,
                        isPromptInFlight = false,
                        hasAutoPromptedForCycle = false,
                        pendingPurpose = PendingAuthPurpose.NONE,
                        feedback = AppLockFeedback.NONE
                    )
                }
            }
            PendingAuthPurpose.STOP_FOCUS_SESSION,
            PendingAuthPurpose.NONE -> {
                _state.update { current ->
                    current.copy(
                        isPromptInFlight = false,
                        pendingPurpose = PendingAuthPurpose.NONE,
                        feedback = AppLockFeedback.NONE
                    )
                }
            }
        }
        return purpose
    }

    /**
     * Called when a single biometric scan does not match. The system dialog remains visible
     * and the app remains securely locked.
     */
    fun onAuthenticationFailedAttempt() {
        // Intentionally keeps isLocked unchanged and isPromptInFlight = true while system prompt stays open.
    }

    /**
     * Called when authentication is cancelled, times out, hits lockout, or errors out.
     * Never unlocks the app and never mutates the persisted App Lock preference.
     */
    fun onAuthenticationError(errorCode: Int) {
        val feedback = when (errorCode) {
            BiometricPrompt.ERROR_USER_CANCELED,
            BiometricPrompt.ERROR_NEGATIVE_BUTTON,
            BiometricPrompt.ERROR_CANCELED -> AppLockFeedback.CANCELLED
            BiometricPrompt.ERROR_LOCKOUT -> AppLockFeedback.LOCKOUT
            BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> AppLockFeedback.LOCKOUT_PERMANENT
            BiometricPrompt.ERROR_NO_BIOMETRICS,
            BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL -> AppLockFeedback.UNAVAILABLE_NONE_ENROLLED
            BiometricPrompt.ERROR_HW_NOT_PRESENT -> AppLockFeedback.UNAVAILABLE_NO_HARDWARE
            BiometricPrompt.ERROR_HW_UNAVAILABLE -> AppLockFeedback.UNAVAILABLE_HARDWARE_BUSY
            else -> AppLockFeedback.AUTH_ERROR
        }

        val shouldLockAfterBackgroundedDisable = backgroundedDuringDisablePrompt &&
            errorCode == BiometricPrompt.ERROR_CANCELED
        backgroundedDuringDisablePrompt = false

        _state.update { current ->
            val wasUnlock = current.pendingPurpose == PendingAuthPurpose.UNLOCK_APP
            val nextUnlocked = when {
                wasUnlock -> false
                shouldLockAfterBackgroundedDisable && current.isEnabled -> false
                else -> current.isUnlocked
            }
            val nextAutoPrompted = when {
                wasUnlock -> true
                shouldLockAfterBackgroundedDisable -> false
                else -> current.hasAutoPromptedForCycle
            }
            current.copy(
                isUnlocked = nextUnlocked,
                isPromptInFlight = false,
                pendingPurpose = PendingAuthPurpose.NONE,
                hasAutoPromptedForCycle = nextAutoPrompted,
                feedback = if (shouldLockAfterBackgroundedDisable) AppLockFeedback.NONE else feedback
            )
        }
    }

    /**
     * Called when the user disables App Lock from an already-unlocked session after device
     * authentication was removed at the OS level, so the user is not permanently trapped in Settings.
     */
    fun disableWhenDeviceAuthUnavailableAndUnlocked() {
        val current = _state.value
        if (!current.isEnabled || current.isLocked) return
        backgroundedDuringDisablePrompt = false
        store.setAppLockEnabled(false)
        _state.update {
            it.copy(
                isEnabled = false,
                isUnlocked = true,
                isPromptInFlight = false,
                pendingPurpose = PendingAuthPurpose.NONE,
                feedback = AppLockFeedback.NONE
            )
        }
    }

    /**
     * Called from Activity.onStop().
     *
     * - Ignores configuration changes (screen rotation, dark/light switch) so rotation cannot
     *   bypass a locked session or spuriously re-lock an unlocked session.
     * - Ignores transitions caused while a system BiometricPrompt / ConfirmDeviceCredential
     *   activity is actively in flight to avoid infinite prompt loops.
     * - Otherwise immediately re-locks whenever App Lock is enabled and re-arms the foreground prompt.
     */
    fun onBackgrounded(
        isChangingConfigurations: Boolean,
        suppressLockForFocusBounce: Boolean = false
    ) {
        if (isChangingConfigurations) return
        val current = _state.value
        if (!current.isEnabled) return
        if (suppressLockForFocusBounce && current.isUnlocked) return
        if (current.isPromptInFlight) {
            if (current.pendingPurpose == PendingAuthPurpose.DISABLE_APP_LOCK) {
                backgroundedDuringDisablePrompt = true
            }
            return
        }

        _state.update {
            it.copy(
                isUnlocked = false,
                hasAutoPromptedForCycle = false,
                pendingPurpose = PendingAuthPurpose.NONE,
                feedback = AppLockFeedback.NONE
            )
        }
    }

    fun clearFeedback() {
        _state.update { it.copy(feedback = AppLockFeedback.NONE) }
    }

    companion object {
        fun availabilityToFeedback(availability: BiometricAvailability): AppLockFeedback = when (availability) {
            BiometricAvailability.AVAILABLE -> AppLockFeedback.NONE
            BiometricAvailability.NO_HARDWARE -> AppLockFeedback.UNAVAILABLE_NO_HARDWARE
            BiometricAvailability.HARDWARE_UNAVAILABLE -> AppLockFeedback.UNAVAILABLE_HARDWARE_BUSY
            BiometricAvailability.NONE_ENROLLED -> AppLockFeedback.UNAVAILABLE_NONE_ENROLLED
            BiometricAvailability.SECURITY_UPDATE_REQUIRED -> AppLockFeedback.UNAVAILABLE_SECURITY_UPDATE
            BiometricAvailability.UNSUPPORTED -> AppLockFeedback.UNAVAILABLE_UNSUPPORTED
        }
    }
}

private fun AppLockFeedback.isUnavailableReason(): Boolean = when (this) {
    AppLockFeedback.UNAVAILABLE_NO_HARDWARE,
    AppLockFeedback.UNAVAILABLE_HARDWARE_BUSY,
    AppLockFeedback.UNAVAILABLE_NONE_ENROLLED,
    AppLockFeedback.UNAVAILABLE_SECURITY_UPDATE,
    AppLockFeedback.UNAVAILABLE_UNSUPPORTED -> true
    else -> false
}
