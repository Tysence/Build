package com.example.ui.screens.focused

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.FilterCenterFocus
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.domain.focused.BrowserFilterMode
import com.example.domain.focused.FocusedContentStatus
import com.example.domain.focused.WebsiteListType
import com.example.domain.focused.WebsiteValidationResult
import com.example.domain.focused.YouTubeValidationResult
import com.example.ui.FocusedContentUiState
import com.example.ui.components.ExpressCookieSwitch
import com.example.ui.components.SettingsSectionLabel
import com.example.ui.components.SettingsSubpageHeader
import com.example.ui.theme.DesignStyle
import com.example.ui.theme.IsleCard
import com.example.ui.theme.LocalIsleDesign

private enum class FocusedContentSubpage {
    OVERVIEW,
    YOUTUBE,
    SOCIAL,
    BROWSER
}

@Composable
fun FocusedContentScreen(
    state: FocusedContentUiState,
    onBack: () -> Unit,
    onRefreshEnvironment: () -> Unit,
    onMarkAccessibilityExplained: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onToggleYoutubeEnabled: (Boolean) -> Unit,
    onToggleYoutubeBlockShorts: (Boolean) -> Unit,
    onToggleYoutubeApprovedOnly: (Boolean) -> Unit,
    onAddYoutubeChannel: (String, String, (YouTubeValidationResult) -> Unit) -> Unit,
    onRemoveYoutubeChannel: (Long) -> Unit,
    onToggleSocialEnabled: (Boolean) -> Unit,
    onToggleInstagramReels: (Boolean) -> Unit,
    onToggleFacebookReels: (Boolean) -> Unit,
    onToggleSnapchatSpotlight: (Boolean) -> Unit,
    onToggleBrowserEnabled: (Boolean) -> Unit,
    onSelectBrowserMode: (BrowserFilterMode) -> Unit,
    onAddWebsite: (String, WebsiteListType, (WebsiteValidationResult) -> Unit) -> Unit,
    onUpdateWebsite: (Long, String, WebsiteListType, (WebsiteValidationResult) -> Unit) -> Unit,
    onRemoveWebsite: (Long) -> Unit
) {
    var activeSubpage by rememberSaveable { mutableStateOf(FocusedContentSubpage.OVERVIEW) }
    var showAccessibilityExplanation by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        onRefreshEnvironment()
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshEnvironment()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val requestEnableAccessibility = {
        if (!state.environment.isAccessibilityEnabledInSettings) {
            showAccessibilityExplanation = true
        } else {
            onOpenAccessibilitySettings()
        }
    }

    when (activeSubpage) {
        FocusedContentSubpage.OVERVIEW -> {
            FocusedContentOverview(
                state = state,
                onBack = onBack,
                onRequestEnableAccessibility = requestEnableAccessibility,
                onOpenYoutube = { activeSubpage = FocusedContentSubpage.YOUTUBE },
                onOpenSocial = { activeSubpage = FocusedContentSubpage.SOCIAL },
                onOpenBrowser = { activeSubpage = FocusedContentSubpage.BROWSER },
                onToggleYoutubeEnabled = onToggleYoutubeEnabled,
                onToggleSocialEnabled = onToggleSocialEnabled,
                onToggleBrowserEnabled = onToggleBrowserEnabled
            )
        }
        FocusedContentSubpage.YOUTUBE -> {
            FocusedYouTubeSection(
                state = state,
                onBack = { activeSubpage = FocusedContentSubpage.OVERVIEW },
                onRequestEnableAccessibility = requestEnableAccessibility,
                onToggleYoutubeEnabled = onToggleYoutubeEnabled,
                onToggleBlockShorts = onToggleYoutubeBlockShorts,
                onToggleApprovedOnly = onToggleYoutubeApprovedOnly,
                onAddChannel = onAddYoutubeChannel,
                onRemoveChannel = onRemoveYoutubeChannel
            )
        }
        FocusedContentSubpage.SOCIAL -> {
            FocusedSocialSection(
                state = state,
                onBack = { activeSubpage = FocusedContentSubpage.OVERVIEW },
                onRequestEnableAccessibility = requestEnableAccessibility,
                onToggleSocialEnabled = onToggleSocialEnabled,
                onToggleInstagramReels = onToggleInstagramReels,
                onToggleFacebookReels = onToggleFacebookReels,
                onToggleSnapchatSpotlight = onToggleSnapchatSpotlight
            )
        }
        FocusedContentSubpage.BROWSER -> {
            FocusedBrowserSection(
                state = state,
                onBack = { activeSubpage = FocusedContentSubpage.OVERVIEW },
                onRequestEnableAccessibility = requestEnableAccessibility,
                onToggleBrowserEnabled = onToggleBrowserEnabled,
                onSelectBrowserMode = onSelectBrowserMode,
                onAddWebsite = onAddWebsite,
                onUpdateWebsite = onUpdateWebsite,
                onRemoveWebsite = onRemoveWebsite
            )
        }
    }

    if (showAccessibilityExplanation) {
        FocusedAccessibilityExplanationDialog(
            onDismiss = { showAccessibilityExplanation = false },
            onContinueToSettings = {
                showAccessibilityExplanation = false
                onMarkAccessibilityExplained()
                onOpenAccessibilitySettings()
            }
        )
    }
}

@Composable
private fun FocusedContentOverview(
    state: FocusedContentUiState,
    onBack: () -> Unit,
    onRequestEnableAccessibility: () -> Unit,
    onOpenYoutube: () -> Unit,
    onOpenSocial: () -> Unit,
    onOpenBrowser: () -> Unit,
    onToggleYoutubeEnabled: (Boolean) -> Unit,
    onToggleSocialEnabled: (Boolean) -> Unit,
    onToggleBrowserEnabled: (Boolean) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current

    val overallDesc = when (state.overallStatus) {
        FocusedContentStatus.ACTIVE -> stringResource(R.string.focused_overview_status_active_desc)
        FocusedContentStatus.INACTIVE -> stringResource(R.string.focused_overview_status_inactive_desc)
        FocusedContentStatus.PERMISSION_REQUIRED -> stringResource(R.string.focused_overview_status_permission_desc)
        FocusedContentStatus.SERVICE_UNAVAILABLE -> stringResource(R.string.focused_overview_status_service_unavailable_desc)
        FocusedContentStatus.UNSUPPORTED -> stringResource(R.string.focused_overview_status_unsupported_desc)
    }

    val ytRuleSummary = when {
        state.settings.youtubeBlockShorts && state.settings.youtubeApprovedChannelsOnly ->
            stringResource(R.string.focused_youtube_summary_both)
        state.settings.youtubeBlockShorts ->
            stringResource(R.string.focused_youtube_summary_shorts_only)
        state.settings.youtubeApprovedChannelsOnly ->
            stringResource(R.string.focused_youtube_summary_channels_only)
        else ->
            stringResource(R.string.focused_youtube_summary_none)
    }
    val ytSummary = stringResource(
        R.string.focused_youtube_summary_rules,
        ytRuleSummary,
        state.youtubeChannels.size
    )

    val enabledSocialCount = listOf(
        state.settings.instagramBlockReels,
        state.settings.facebookBlockReels,
        state.settings.snapchatBlockSpotlight
    ).count { it }
    val socialSummary = stringResource(R.string.focused_social_summary_count, enabledSocialCount)

    val browserSummary = if (state.settings.browserMode == BrowserFilterMode.BLOCKLIST) {
        stringResource(R.string.focused_browser_summary_blocklist, state.blocklistWebsites.size)
    } else {
        stringResource(R.string.focused_browser_summary_allowlist, state.allowlistWebsites.size)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = tokens.screenGutter)
            .testTag("focused_content_overview_list"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "fc_header") {
            Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                Spacer(modifier = Modifier.height(8.dp))
                SettingsSubpageHeader(
                    title = stringResource(R.string.focused_content_title),
                    subtitle = stringResource(R.string.focused_content_subtitle),
                    onBack = onBack
                )
                Surface(
                    shape = CircleShape,
                    color = cs.tertiaryContainer,
                    tonalElevation = 0.dp,
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .testTag("focused_content_beta_badge")
                ) {
                    Text(
                        text = stringResource(R.string.focused_content_beta_badge),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = cs.onTertiaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }

        item(key = "fc_overall_status") {
            IsleCard(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .testTag("focused_overall_status_card")
            ) {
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(cs.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FilterCenterFocus,
                                    contentDescription = null,
                                    tint = cs.onPrimaryContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Text(
                                text = stringResource(R.string.focused_overview_status_title),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = cs.onSurface
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        FocusedStatusBadge(status = state.overallStatus)
                    }
                    Text(
                        text = overallDesc,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                }
            }
        }

        item(key = "fc_permission") {
            FocusedPermissionStatusCard(
                environment = state.environment,
                onRequestEnableAccessibility = onRequestEnableAccessibility,
                modifier = Modifier.widthIn(max = 640.dp)
            )
        }

        item(key = "fc_categories_label") {
            SettingsSectionLabel(
                text = stringResource(R.string.focused_categories_section),
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
            )
        }

        item(key = "fc_cat_youtube") {
            FocusedCategoryCard(
                icon = Icons.Rounded.SmartDisplay,
                title = stringResource(R.string.focused_youtube_title),
                summary = ytSummary,
                status = state.youtubeStatus,
                enabled = state.settings.youtubeEnabled,
                onToggle = onToggleYoutubeEnabled,
                onOpenDetail = onOpenYoutube,
                cardTestTag = "focused_category_youtube_card",
                switchTestTag = "focused_category_youtube_switch",
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
            )
        }

        item(key = "fc_cat_social") {
            FocusedCategoryCard(
                icon = Icons.Rounded.VideoLibrary,
                title = stringResource(R.string.focused_social_title),
                summary = socialSummary,
                status = state.socialStatus,
                enabled = state.settings.socialEnabled,
                onToggle = onToggleSocialEnabled,
                onOpenDetail = onOpenSocial,
                cardTestTag = "focused_category_social_card",
                switchTestTag = "focused_category_social_switch",
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
            )
        }

        item(key = "fc_cat_browser") {
            FocusedCategoryCard(
                icon = Icons.Rounded.Public,
                title = stringResource(R.string.focused_browser_title),
                summary = browserSummary,
                status = state.browserStatus,
                enabled = state.settings.browserEnabled,
                onToggle = onToggleBrowserEnabled,
                onOpenDetail = onOpenBrowser,
                cardTestTag = "focused_category_browser_card",
                switchTestTag = "focused_category_browser_switch",
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
            )
        }

        item(key = "fc_always_on") {
            FocusedLimitationNoticeCard(
                title = stringResource(R.string.focused_content_title),
                body = stringResource(R.string.focused_always_on_note),
                modifier = Modifier.widthIn(max = 640.dp)
            )
        }

        item(key = "fc_bottom_spacer") {
            Spacer(modifier = Modifier.height(36.dp))
        }
    }
}

@Composable
private fun FocusedCategoryCard(
    icon: ImageVector,
    title: String,
    summary: String,
    status: FocusedContentStatus,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onOpenDetail: () -> Unit,
    cardTestTag: String,
    switchTestTag: String,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val isBordered = tokens.style == DesignStyle.CLASSIC || (tokens.style == DesignStyle.MINIMAL && !tokens.isDark)

    Surface(
        onClick = onOpenDetail,
        shape = RoundedCornerShape(tokens.rowCardCornerRadius),
        color = cs.surfaceContainerLow,
        border = if (isBordered) BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.6f)) else null,
        tonalElevation = 0.dp,
        modifier = modifier.testTag(cardTestTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(if (tokens.style == DesignStyle.CLASSIC) RoundedCornerShape(12.dp) else CircleShape)
                        .background(if (enabled) cs.primaryContainer else cs.surfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (enabled) cs.onPrimaryContainer else cs.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                ExpressCookieSwitch(
                    checked = enabled,
                    onCheckedChange = onToggle,
                    testTag = switchTestTag
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                FocusedStatusBadge(status = status)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.focused_configure_cta),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = cs.primary
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = cs.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
