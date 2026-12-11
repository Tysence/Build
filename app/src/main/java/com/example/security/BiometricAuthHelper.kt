package com.example.security

import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators
import androidx.biometric.BiometricPrompt

/**
 * High-level availability status of Android's native biometric / device credential framework.
 */
enum class BiometricAvailability {
    AVAILABLE,
    NO_HARDWARE,
    HARDWARE_UNAVAILABLE,
    NONE_ENROLLED,
    SECURITY_UPDATE_REQUIRED,
    UNSUPPORTED
}

/**
 * Resolved authentication policy for the current device and Android API level.
 *
 * @property availability Whether native authentication can be invoked right now.
 * @property allowedAuthenticators Bitmask safe to pass to [BiometricPrompt.PromptInfo.Builder.setAllowedAuthenticators]
 *   on the current Android API level (0 when unavailable).
 */
data class AuthenticatorPolicy(
    val availability: BiometricAvailability,
    val allowedAuthenticators: Int
) {
    val canAuthenticate: Boolean
        get() = availability == BiometricAvailability.AVAILABLE && allowedAuthenticators != 0
}

/**
 * Compatibility layer over [BiometricManager] and [BiometricPrompt] supporting API 24–36.
 *
 * Respects AndroidX Biometric API restrictions:
 * - API 30+ (Android 11+): uses `BIOMETRIC_STRONG | DEVICE_CREDENTIAL` by default; falls back to
 *   `BIOMETRIC_WEAK | DEVICE_CREDENTIAL` when only Class 2 biometrics (e.g. 2D face unlock) are
 *   enrolled so face authentication remains available alongside device PIN/pattern/password.
 * - API 24–29 (Android 7–10): uses `BIOMETRIC_WEAK | DEVICE_CREDENTIAL` because combining
 *   `BIOMETRIC_STRONG | DEVICE_CREDENTIAL` throws IllegalArgumentException on API <= 29.
 */
object BiometricAuthHelper {

    fun checkPolicy(context: Context): AuthenticatorPolicy {
        val manager = BiometricManager.from(context)
        val sdkInt = Build.VERSION.SDK_INT
        return if (sdkInt >= Build.VERSION_CODES.R) {
            val strongStatus = manager.canAuthenticate(Authenticators.BIOMETRIC_STRONG)
            val weakStatus = manager.canAuthenticate(Authenticators.BIOMETRIC_WEAK)
            val strongOrCredStatus = manager.canAuthenticate(
                Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL
            )
            resolveAuthenticatorPolicy(
                sdkInt = sdkInt,
                strongBiometricStatus = strongStatus,
                weakBiometricStatus = weakStatus,
                combinedStatus = strongOrCredStatus
            )
        } else {
            val legacyCombinedStatus = manager.canAuthenticate(
                Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL
            )
            resolveAuthenticatorPolicy(
                sdkInt = sdkInt,
                strongBiometricStatus = BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED,
                weakBiometricStatus = BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED,
                combinedStatus = legacyCombinedStatus
            )
        }
    }

    /**
     * Pure API-level policy resolver kept separate from Android framework calls for unit testing.
     */
    fun resolveAuthenticatorPolicy(
        sdkInt: Int,
        strongBiometricStatus: Int,
        weakBiometricStatus: Int,
        combinedStatus: Int
    ): AuthenticatorPolicy {
        if (sdkInt >= Build.VERSION_CODES.R) {
            val strongAndCred = Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL
            val weakAndCred = Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL

            return when {
                strongBiometricStatus == BiometricManager.BIOMETRIC_SUCCESS -> {
                    AuthenticatorPolicy(BiometricAvailability.AVAILABLE, strongAndCred)
                }
                weakBiometricStatus == BiometricManager.BIOMETRIC_SUCCESS -> {
                    // Device has Class 2 face/biometric enrolled without Class 3 biometric.
                    AuthenticatorPolicy(BiometricAvailability.AVAILABLE, weakAndCred)
                }
                combinedStatus == BiometricManager.BIOMETRIC_SUCCESS -> {
                    // No biometric enrolled, but device PIN/pattern/password is available.
                    AuthenticatorPolicy(BiometricAvailability.AVAILABLE, strongAndCred)
                }
                else -> {
                    AuthenticatorPolicy(mapBiometricStatus(combinedStatus), 0)
                }
            }
        }

        // API 24–29: BIOMETRIC_STRONG | DEVICE_CREDENTIAL is unsupported and throws IllegalArgumentException.
        // BIOMETRIC_WEAK | DEVICE_CREDENTIAL is supported across API 24–29 and automatically handles
        // fingerprint, face (where supported), and device PIN/pattern/password fallback.
        val legacyAuthenticators = Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL
        return if (combinedStatus == BiometricManager.BIOMETRIC_SUCCESS) {
            AuthenticatorPolicy(BiometricAvailability.AVAILABLE, legacyAuthenticators)
        } else {
            AuthenticatorPolicy(mapBiometricStatus(combinedStatus), 0)
        }
    }

    fun buildPromptInfo(
        title: CharSequence,
        subtitle: CharSequence,
        allowedAuthenticators: Int
    ): BiometricPrompt.PromptInfo {
        // Never set negativeButtonText when DEVICE_CREDENTIAL is included in allowedAuthenticators.
        return BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(allowedAuthenticators)
            .setConfirmationRequired(false)
            .build()
    }

    fun mapBiometricStatus(status: Int): BiometricAvailability = when (status) {
        BiometricManager.BIOMETRIC_SUCCESS -> BiometricAvailability.AVAILABLE
        BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> BiometricAvailability.NO_HARDWARE
        BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> BiometricAvailability.HARDWARE_UNAVAILABLE
        BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricAvailability.NONE_ENROLLED
        BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED -> BiometricAvailability.SECURITY_UPDATE_REQUIRED
        else -> BiometricAvailability.UNSUPPORTED
    }
}
