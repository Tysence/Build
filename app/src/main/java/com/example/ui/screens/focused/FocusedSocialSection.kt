package com.example.ui.screens.focused

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.focused.FocusedContentCategory
import com.example.domain.focused.FocusedContentStatus
import com.example.domain.focused.PlatformInstallInfo
import com.example.domain.focused.SocialPlatform
import com.example.ui.FocusedContentUiState
import com.example.ui.components.ExpressCookieSwitch
import com.example.ui.components.SettingsActionRow
import com.example.ui.components.SettingsSectionCard
import com.example.ui.components.SettingsSectionLabel
import com.example.ui.components.SettingsSubpageHeader
import com.example.ui.theme.IsleCard
import com.example.ui.theme.LocalIsleDesign

@Composable
fun FocusedSocialSection(
    state: FocusedContentUiState,
    nowWallMs: Long,
    onBack: () -> Unit,
    onRequestEnableAccessibility: () -> Unit,
    onToggleSocialEnabled: (Boolean) -> Unit,
    onSetSocialTimerMinutes: (Int) -> Unit,
    onToggleInstagramReels: (Boolean) -> Unit,
    onToggleFacebookReels: (Boolean) -> Unit,
    onToggleSnapchatSpotlight: (Boolean) -> Unit
) {
    BackHandler(onBack = onBack)

    val tokens = LocalIsleDesign.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = tokens.screenGutter),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "social_header") {
            Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                Spacer(modifier = Modifier.height(8.dp))
                SettingsSubpageHeader(
                    title = stringResource(R.string.focused_social_title),
                    subtitle = stringResource(R.string.focused_social_subtitle),
                    onBack = onBack
                )
            }
        }

        if (!state.environment.isAccessibilityEnabledInSettings || !state.environment.isAccessibilityServiceConnected) {
            item(key = "social_perm") {
                FocusedPermissionStatusCard(
                    environment = state.environment,
                    onRequestEnableAccessibility = onRequestEnableAccessibility,
                    modifier = Modifier.widthIn(max = 640.dp)
                )
            }
        }

        item(key = "social_master") {
            Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                SettingsSectionCard {
                    SettingsActionRow(
                        icon = Icons.Rounded.VideoLibrary,
                        title = stringResource(R.string.focused_social_enable_title),
                        subtitle = stringResource(R.string.focused_social_enable_desc),
                        trailing = {
                            ExpressCookieSwitch(
                                checked = state.settings.socialEnabled,
                                onCheckedChange = onToggleSocialEnabled,
                                testTag = "focused_social_master_switch"
                            )
                        }
                    )
                }
            }
        }

        item(key = "social_timer") {
            FocusedCategoryTimerCard(
                category = FocusedContentCategory.SOCIAL,
                enabled = state.settings.socialEnabled,
                timerMinutes = state.settings.socialTimerMinutes,
                endAtMs = state.settings.socialEndAtMs,
                nowWallMs = nowWallMs,
                onSelectTimerMinutes = onSetSocialTimerMinutes,
                timerExhausted = state.settings.socialTimerExhausted,
                remainingMs = state.settings.socialRemainingMs,
                timerDateIso = state.settings.socialTimerDateIso,
                modifier = Modifier.widthIn(max = 640.dp)
            )
        }

        item(key = "social_platforms_label") {
            SettingsSectionLabel(
                text = stringResource(R.string.focused_social_platforms_section),
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
            )
        }

        item(key = "social_instagram") {
            val info = state.environment.socialInstalls[SocialPlatform.INSTAGRAM]
                ?: PlatformInstallInfo(SocialPlatform.INSTAGRAM.primaryPackage, SocialPlatform.INSTAGRAM.displayName, false)
            SocialPlatformConfigCard(
                title = stringResource(R.string.focused_social_instagram_title),
                description = stringResource(R.string.focused_social_instagram_desc),
                installInfo = info,
                status = state.socialPlatformStatus(SocialPlatform.INSTAGRAM),
                checked = state.settings.instagramBlockReels,
                onCheckedChange = onToggleInstagramReels,
                switchTestTag = "focused_social_instagram_switch",
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
            )
        }

        item(key = "social_facebook") {
            val info = state.environment.socialInstalls[SocialPlatform.FACEBOOK]
                ?: PlatformInstallInfo(SocialPlatform.FACEBOOK.primaryPackage, SocialPlatform.FACEBOOK.displayName, false)
            SocialPlatformConfigCard(
                title = stringResource(R.string.focused_social_facebook_title),
                description = stringResource(R.string.focused_social_facebook_desc),
                installInfo = info,
                status = state.socialPlatformStatus(SocialPlatform.FACEBOOK),
                checked = state.settings.facebookBlockReels,
                onCheckedChange = onToggleFacebookReels,
                switchTestTag = "focused_social_facebook_switch",
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
            )
        }

        item(key = "social_snapchat") {
            val info = state.environment.socialInstalls[SocialPlatform.SNAPCHAT]
                ?: PlatformInstallInfo(SocialPlatform.SNAPCHAT.primaryPackage, SocialPlatform.SNAPCHAT.displayName, false)
            SocialPlatformConfigCard(
                title = stringResource(R.string.focused_social_snapchat_title),
                description = stringResource(R.string.focused_social_snapchat_desc),
                installInfo = info,
                status = state.socialPlatformStatus(SocialPlatform.SNAPCHAT),
                checked = state.settings.snapchatBlockSpotlight,
                onCheckedChange = onToggleSnapchatSpotlight,
                switchTestTag = "focused_social_snapchat_switch",
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
            )
        }

        item(key = "social_limitation") {
            FocusedLimitationNoticeCard(
                title = stringResource(R.string.focused_social_limitation_title),
                body = stringResource(R.string.focused_social_limitation_body),
                modifier = Modifier.widthIn(max = 640.dp)
            )
        }

        item(key = "social_bottom_spacer") {
            Spacer(modifier = Modifier.height(36.dp))
        }
    }
}

@Composable
private fun SocialPlatformConfigCard(
    title: String,
    description: String,
    installInfo: PlatformInstallInfo,
    status: FocusedContentStatus,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    switchTestTag: String,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    IsleCard(modifier = modifier.testTag("card_$switchTestTag")) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = cs.onSurface
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    FocusedInstallStatusLabel(info = installInfo)
                }
                Spacer(modifier = Modifier.width(10.dp))
                ExpressCookieSwitch(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    testTag = switchTestTag
                )
            }

            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant
            )

            FocusedStatusBadge(status = status)
        }
    }
}
