package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.security.AppLockFeedback
import com.example.security.AppLockUiState
import com.example.ui.theme.LocalIsleDesign

/**
 * Maps an [AppLockFeedback] state to its localized user-facing message resource, or null if none.
 */
@StringRes
fun appLockFeedbackMessageRes(feedback: AppLockFeedback): Int? = when (feedback) {
    AppLockFeedback.NONE -> null
    AppLockFeedback.CANCELLED -> R.string.app_lock_feedback_cancelled
    AppLockFeedback.LOCKOUT -> R.string.app_lock_feedback_lockout
    AppLockFeedback.LOCKOUT_PERMANENT -> R.string.app_lock_feedback_lockout_permanent
    AppLockFeedback.AUTH_ERROR -> R.string.app_lock_feedback_error
    AppLockFeedback.UNAVAILABLE_NO_HARDWARE -> R.string.app_lock_unavailable_no_hardware
    AppLockFeedback.UNAVAILABLE_HARDWARE_BUSY -> R.string.app_lock_unavailable_hardware_busy
    AppLockFeedback.UNAVAILABLE_NONE_ENROLLED -> R.string.app_lock_unavailable_none_enrolled
    AppLockFeedback.UNAVAILABLE_SECURITY_UPDATE -> R.string.app_lock_unavailable_security_update
    AppLockFeedback.UNAVAILABLE_UNSUPPORTED -> R.string.app_lock_unavailable_unsupported
}

/**
 * Minimal privacy shield displayed while the application is locked behind Android's native
 * [androidx.biometric.BiometricPrompt].
 *
 * Intentionally does NOT contain any custom PIN pad, password field, or credential entry UI:
 * authentication is handled exclusively by Android's system BiometricPrompt dialog.
 */
@Composable
fun AppLockGateScreen(
    state: AppLockUiState,
    onUnlockClick: () -> Unit,
    onBackWhenLocked: () -> Unit
) {
    BackHandler(onBack = onBackWhenLocked)

    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val feedbackRes = appLockFeedbackMessageRes(state.feedback)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 32.dp)
            .testTag("app_lock_privacy_gate"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 360.dp)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            BuildAppIconMark(size = 84.dp)

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = stringResource(R.string.app_lock_gate_title),
                style = MaterialTheme.typography.headlineMedium,
                color = cs.onBackground,
                textAlign = TextAlign.Center
            )

            AnimatedContent(
                targetState = state.feedback,
                transitionSpec = { tokens.motion.fadeScaleTransform() },
                label = "app_lock_gate_feedback"
            ) { feedback ->
                val res = appLockFeedbackMessageRes(feedback)
                Text(
                    text = if (res != null) {
                        stringResource(res)
                    } else {
                        stringResource(R.string.app_lock_gate_subtitle)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (res != null && feedback != AppLockFeedback.CANCELLED) {
                        cs.error
                    } else {
                        cs.onSurfaceVariant
                    },
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("app_lock_gate_status")
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            val unlockInteraction = remember { MutableInteractionSource() }
            Button(
                onClick = onUnlockClick,
                enabled = !state.isPromptInFlight,
                interactionSource = unlockInteraction,
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(tokens.primaryButtonHeight)
                    .motionButtonPress(unlockInteraction, enabled = !state.isPromptInFlight)
                    .testTag("app_lock_unlock_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Fingerprint,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.app_lock_unlock_action),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}
