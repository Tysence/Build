package com.example.guard

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.FilterCenterFocus
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.IslePrefsState
import com.example.domain.IsleRepository
import com.example.ui.theme.IsleSurfaceBackdrop
import com.example.ui.theme.IsleTheme
import com.example.ui.theme.LocalIsleDesign

enum class ShieldMode {
    DAILY_LIMIT,
    APP_BLOCKED,
    FOCUSED_CONTENT,
    DISCIPLINE_LIMIT;

    companion object {
        fun fromExtra(raw: String?): ShieldMode =
            entries.firstOrNull { it.name == raw } ?: DAILY_LIMIT
    }
}

/**
 * Full-screen shield displayed when a user opens an app that has reached its daily time limit,
 * is completely blocked, or triggers a Focused Content restriction. Stays reliably on screen
 * until the user taps Home (or presses Back), which takes them directly to their mobile Home screen.
 */
class BlockedActivity : ComponentActivity() {

    private val blockedAppLabelState = mutableStateOf("")
    private val shieldModeState = mutableStateOf(ShieldMode.DAILY_LIMIT)
    private val reasonDetailState = mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val repo = IsleRepository.getInstance(applicationContext)
        updateFromIntent(intent)

        setContent {
            val prefs by repo.prefsFlow.collectAsState(initial = IslePrefsState())
            val appLabel = blockedAppLabelState.value.ifBlank { getString(R.string.app_name) }
            val mode = shieldModeState.value

            // Pressing Back also routes to the mobile Home screen instead of returning to the blocked app.
            BackHandler {
                goHomeAndFinish()
            }

            IsleTheme(
                designStyle = prefs.designStyle,
                themeMode = prefs.themeMode,
                colorThemePreset = prefs.colorThemePreset,
                accentOption = prefs.accentOption,
                customAccentColorArgb = prefs.customAccentColorArgb,
                backgroundStyle = prefs.backgroundStyle,
                checkStyle = prefs.checkStyle,
                reduceMotion = prefs.reduceMotion,
                ambientParticlesEnabled = prefs.ambientParticlesEnabled,
                appIconColorMode = prefs.appIconColorMode
            ) {
                val cs = MaterialTheme.colorScheme
                val tokens = LocalIsleDesign.current
                IsleSurfaceBackdrop {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(horizontal = 24.dp)
                            .testTag("blocked_activity_screen"),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            modifier = Modifier
                                .widthIn(max = 360.dp)
                                .fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Surface(
                                shape = tokens.badgeShape,
                                color = cs.primaryContainer,
                                modifier = Modifier.size(64.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = when (mode) {
                                            ShieldMode.DAILY_LIMIT -> Icons.Rounded.HourglassBottom
                                            ShieldMode.APP_BLOCKED -> Icons.Rounded.Block
                                            ShieldMode.FOCUSED_CONTENT -> Icons.Rounded.FilterCenterFocus
                                            ShieldMode.DISCIPLINE_LIMIT -> Icons.Rounded.Lock
                                        },
                                        contentDescription = null,
                                        tint = cs.primary,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }

                            Text(
                                text = when (mode) {
                                    ShieldMode.DAILY_LIMIT -> stringResource(R.string.blocked_daily_limit_title, appLabel)
                                    ShieldMode.APP_BLOCKED -> stringResource(R.string.blocked_app_title, appLabel)
                                    ShieldMode.FOCUSED_CONTENT -> stringResource(R.string.blocked_focused_content_title, appLabel)
                                    ShieldMode.DISCIPLINE_LIMIT -> stringResource(R.string.blocked_discipline_limit_title)
                                },
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                color = cs.onBackground,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.testTag("blocked_shield_title")
                            )

                            val reasonDetail = reasonDetailState.value
                            val detailText = when {
                                mode == ShieldMode.DISCIPLINE_LIMIT ->
                                    reasonDetail.ifBlank { stringResource(R.string.blocked_discipline_limit_detail) }
                                mode == ShieldMode.FOCUSED_CONTENT && reasonDetail.isNotBlank() -> reasonDetail
                                else -> ""
                            }
                            if (detailText.isNotBlank()) {
                                Text(
                                    text = detailText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = cs.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.testTag("blocked_shield_detail")
                                )
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            Button(
                                onClick = { goHomeAndFinish() },
                                shape = RoundedCornerShape(tokens.pillCornerRadius),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(tokens.primaryButtonHeight)
                                    .testTag("blocked_home_button")
                            ) {
                                Text(text = stringResource(R.string.blocked_home_button))
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        updateFromIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        lastResumedElapsedMs = SystemClock.elapsedRealtime()
        isCurrentlyVisible = true
        GuardAccessibilityService.dismissActiveOverlay()
    }

    override fun onPause() {
        isCurrentlyVisible = false
        super.onPause()
    }

    private fun updateFromIntent(intent: Intent?) {
        blockedAppLabelState.value = intent?.getStringExtra(EXTRA_APP_LABEL).orEmpty()
            .ifBlank { getString(R.string.app_name) }
        shieldModeState.value = ShieldMode.fromExtra(intent?.getStringExtra(EXTRA_SHIELD_MODE))
        reasonDetailState.value = intent?.getStringExtra(EXTRA_REASON_DETAIL).orEmpty()
    }

    private fun goHomeAndFinish() {
        val wentHomeViaService = GuardAccessibilityService.requestGoHome()
        if (!wentHomeViaService) {
            val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
            }
            runCatching { startActivity(homeIntent) }
        }
        finishAndRemoveTask()
    }

    companion object {
        private const val EXTRA_APP_LABEL = "extra_blocked_app_label"
        private const val EXTRA_SHIELD_MODE = "extra_shield_mode"
        private const val EXTRA_REASON_DETAIL = "extra_reason_detail"

        @Volatile
        var lastResumedElapsedMs: Long = 0L

        @Volatile
        var isCurrentlyVisible: Boolean = false

        fun createIntent(
            context: Context,
            appLabel: String,
            mode: ShieldMode = ShieldMode.DAILY_LIMIT,
            reasonDetail: String = ""
        ): Intent {
            return Intent(context, BlockedActivity::class.java).apply {
                putExtra(EXTRA_APP_LABEL, appLabel)
                putExtra(EXTRA_SHIELD_MODE, mode.name)
                if (reasonDetail.isNotBlank()) {
                    putExtra(EXTRA_REASON_DETAIL, reasonDetail)
                }
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION
                )
            }
        }
    }
}
