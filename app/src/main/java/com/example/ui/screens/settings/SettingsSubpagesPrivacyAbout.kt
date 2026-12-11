package com.example.ui.screens.settings

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.QueryStats
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.security.AppLockController
import com.example.security.AppLockFeedback
import com.example.security.AppLockUiState
import com.example.security.BiometricAvailability
import com.example.ui.IsleUiState
import com.example.ui.components.BuildAppIconMark
import com.example.ui.components.ExpressCookieSwitch
import com.example.ui.components.MotionExpandableCard
import com.example.ui.components.MotionExpandableContainer
import com.example.ui.components.SettingsActionRow
import com.example.ui.components.SettingsGroupDivider
import com.example.ui.components.SettingsSectionCard
import com.example.ui.components.SettingsSubpageHeader
import com.example.ui.components.appLockFeedbackMessageRes
import com.example.ui.components.motionButtonPress
import com.example.ui.components.premiumPressScale
import com.example.ui.theme.DesignStyle
import com.example.ui.theme.LocalIsleDesign
import kotlinx.coroutines.delay

/**
 * Full-screen Privacy subpage (replacing Support) styled in the Streak Express language.
 */
@Composable
fun PrivacySubpage(
    state: IsleUiState,
    appLockState: AppLockUiState,
    onBack: () -> Unit,
    onOpenUsageSettings: () -> Unit,
    onOpenExcludedApps: () -> Unit,
    onToggleAppLock: (Boolean) -> Unit
) {
    BackHandler(onBack = onBack)

    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    val privacyLockFeedbackRes = appLockFeedbackMessageRes(appLockState.feedback)
        ?: if (appLockState.availability != BiometricAvailability.AVAILABLE && !appLockState.isEnabled) {
            appLockFeedbackMessageRes(AppLockController.availabilityToFeedback(appLockState.availability))
        } else {
            null
        }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_privacy_subpage"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = tokens.screenGutter, vertical = 8.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(tokens.cardSpacing)
        ) {
            SettingsSubpageHeader(
                title = stringResource(R.string.settings_card_privacy_title),
                subtitle = stringResource(R.string.privacy_subpage_subtitle),
                onBack = onBack
            )

            Spacer(modifier = Modifier.height(if (tokens.style == DesignStyle.CLASSIC) 4.dp else 14.dp))

            SettingsSectionCard {
                SettingsActionRow(
                    icon = Icons.Outlined.Fingerprint,
                    title = stringResource(R.string.pref_app_lock),
                    subtitle = stringResource(R.string.privacy_app_lock_desc),
                    onClick = { onToggleAppLock(!appLockState.isEnabled) },
                    trailing = {
                        ExpressCookieSwitch(
                            checked = appLockState.isEnabled,
                            onCheckedChange = onToggleAppLock,
                            testTag = "switch_privacy_app_lock"
                        )
                    },
                    modifier = Modifier.testTag("privacy_app_lock_row")
                )
            }

            MotionExpandableContainer(
                expanded = privacyLockFeedbackRes != null,
                label = "privacy_app_lock_feedback_reveal"
            ) {
                if (privacyLockFeedbackRes != null) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (appLockState.feedback == AppLockFeedback.CANCELLED) {
                            cs.surfaceContainerLow
                        } else {
                            cs.errorContainer.copy(alpha = 0.72f)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("privacy_app_lock_feedback")
                    ) {
                        Text(
                            text = stringResource(privacyLockFeedbackRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (appLockState.feedback == AppLockFeedback.CANCELLED) {
                                cs.onSurfaceVariant
                            } else {
                                cs.onErrorContainer
                            },
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }
            }

            SettingsSectionCard {
                SettingsActionRow(
                    icon = Icons.Outlined.QueryStats,
                    title = stringResource(R.string.privacy_usage_title),
                    subtitle = stringResource(R.string.privacy_usage_desc),
                    valueText = if (state.hasUsagePermission) {
                        stringResource(R.string.privacy_status_granted)
                    } else {
                        stringResource(R.string.privacy_status_off)
                    },
                    onClick = onOpenUsageSettings,
                    modifier = Modifier.testTag("privacy_usage_access_row")
                )

                SettingsGroupDivider()

                SettingsActionRow(
                    icon = Icons.Outlined.Apps,
                    title = stringResource(R.string.settings_excluded_apps),
                    subtitle = stringResource(R.string.settings_excluded_apps_desc),
                    valueText = state.excludedApps.size.toString(),
                    onClick = onOpenExcludedApps,
                    modifier = Modifier.testTag("privacy_excluded_apps_row")
                )
            }

            // Expandable on-device storage summary card (starts expanded to preserve initial layout)
            var storageExpanded by remember { mutableStateOf(true) }
            val storageCardBorder = if (tokens.cardBorderWidth > 0.dp) {
                BorderStroke(tokens.cardBorderWidth, cs.outlineVariant)
            } else {
                null
            }
            MotionExpandableCard(
                expanded = storageExpanded,
                onToggle = { storageExpanded = !storageExpanded },
                shape = RoundedCornerShape(tokens.rowCardCornerRadius),
                containerColor = cs.surfaceContainer,
                border = storageCardBorder,
                header = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Storage,
                            contentDescription = null,
                            tint = cs.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = stringResource(R.string.privacy_local_storage_title),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = cs.onSurface
                        )
                    }
                },
                modifier = Modifier.testTag("privacy_local_storage_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    StorageStatChip(
                        label = stringResource(R.string.privacy_stat_days),
                        value = state.history.size.toString(),
                        modifier = Modifier.weight(1f)
                    )
                    StorageStatChip(
                        label = stringResource(R.string.privacy_stat_pieces),
                        value = state.piecesBuiltCount.toString(),
                        modifier = Modifier.weight(1f)
                    )
                    StorageStatChip(
                        label = stringResource(R.string.privacy_stat_limits),
                        value = state.appLimits.size.toString(),
                        modifier = Modifier.weight(1f)
                    )
                    StorageStatChip(
                        label = stringResource(R.string.privacy_stat_blocks),
                        value = state.plannedBlocks.size.toString(),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f, fill = true))
            Spacer(modifier = Modifier.height(28.dp))

            // Centered calm reassurance footer (mirrors the Support footer composition, adapted for Privacy)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.VerifiedUser,
                    contentDescription = null,
                    tint = cs.primary,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = stringResource(R.string.privacy_footer_heading),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = cs.onBackground,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = stringResource(R.string.privacy_footer_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
private fun StorageStatChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = cs.primary
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = cs.onSurfaceVariant
        )
    }
}

/**
 * Full-screen About subpage matching the Streak About screenshots (172017 / 172019 / 172020)
 * with animated typewriter story reveal, Licenses & Share pill buttons, and
 * "Made with ☕ by @Tysence" credit above the version and tappable MIT license footer.
 */
@Composable
fun AboutSubpage(
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    var showLicensesDialog by remember { mutableStateOf(false) }

    val fullSubtitle = stringResource(R.string.about_typewriter_headline)
    val fullStory = stringResource(R.string.about_typewriter_story)
    val combinedLength = fullSubtitle.length + fullStory.length
    var visibleChars by remember(tokens.reduceMotion) {
        mutableIntStateOf(if (tokens.reduceMotion) combinedLength else 0)
    }

    LaunchedEffect(tokens.reduceMotion, combinedLength) {
        if (tokens.reduceMotion) {
            visibleChars = combinedLength
            return@LaunchedEffect
        }
        visibleChars = 0
        while (visibleChars < combinedLength) {
            delay(22L)
            visibleChars = (visibleChars + 2).coerceAtMost(combinedLength)
        }
    }

    val shownSubtitle = fullSubtitle.take(visibleChars.coerceAtMost(fullSubtitle.length))
    val shownStory = if (visibleChars > fullSubtitle.length) {
        fullStory.take(visibleChars - fullSubtitle.length)
    } else ""

    val shareText = stringResource(R.string.about_share_text)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_about_subpage"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = tokens.screenGutter, vertical = 8.dp)
                .navigationBarsPadding()
        ) {
            // Top-left back button
            val backInteraction = remember { MutableInteractionSource() }
            Surface(
                onClick = onBack,
                interactionSource = backInteraction,
                shape = tokens.smallTileShape,
                color = cs.surfaceContainer,
                modifier = Modifier
                    .size(44.dp)
                    .premiumPressScale(backInteraction, pressedScale = 0.88f)
                    .testTag("settings_subpage_back")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_navigate_back),
                        tint = cs.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Centered glowing app icon mark
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                BuildAppIconMark(size = 86.dp)
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 40sp bold "Build" title + typewriter reveal
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.displayMedium,
                color = cs.onBackground
            )

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = shownSubtitle,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = cs.onSurfaceVariant
            )

            if (shownStory.isNotEmpty()) {
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = shownStory,
                    style = MaterialTheme.typography.bodyLarge,
                    color = cs.onSurfaceVariant.copy(alpha = 0.88f)
                )
            }

            Spacer(modifier = Modifier.weight(1f, fill = true))
            Spacer(modifier = Modifier.height(28.dp))

            // Side-by-side pill action buttons: Licenses & Share
            val licensesInteraction = remember { MutableInteractionSource() }
            val shareInteraction = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    onClick = { showLicensesDialog = true },
                    interactionSource = licensesInteraction,
                    shape = CircleShape,
                    color = cs.surfaceContainer,
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .motionButtonPress(licensesInteraction)
                        .testTag("about_licenses_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Description,
                            contentDescription = null,
                            tint = cs.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.about_licenses_short),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = cs.onSurface
                        )
                    }
                }

                Surface(
                    onClick = {
                        runCatching {
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, shareText)
                            }
                            context.startActivity(Intent.createChooser(sendIntent, null))
                        }
                    },
                    interactionSource = shareInteraction,
                    shape = CircleShape,
                    color = cs.surfaceContainer,
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .motionButtonPress(shareInteraction)
                        .testTag("about_share_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Share,
                            contentDescription = null,
                            tint = cs.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.about_share_button),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = cs.onSurface
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            // "Made with ☕ by @Tysence" placed at the exact screenshot location above version & license text
            val madeByPrefix = stringResource(R.string.about_made_by_prefix)
            val makerName = stringResource(R.string.about_maker_name)
            val makerGitHubUrl = "https://github.com/Tysence"
            val uriHandler = LocalUriHandler.current
            Text(
                text = buildAnnotatedString {
                    append(madeByPrefix)
                    append(" ")
                    withLink(
                        LinkAnnotation.Url(
                            url = makerGitHubUrl,
                            styles = TextLinkStyles(
                                style = SpanStyle(color = cs.primary, fontWeight = FontWeight.Bold)
                            ),
                            linkInteractionListener = {
                                runCatching { uriHandler.openUri(makerGitHubUrl) }
                            }
                        )
                    ) {
                        append(makerName)
                    }
                },
                style = MaterialTheme.typography.bodyLarge,
                color = cs.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("about_made_by_tysence")
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = stringResource(R.string.about_version_short),
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = stringResource(R.string.about_license_footer),
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant.copy(alpha = 0.72f),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showLicensesDialog = true }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .testTag("about_license_footer_tap")
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showLicensesDialog) {
        AlertDialog(
            onDismissRequest = { showLicensesDialog = false },
            containerColor = cs.surface,
            shape = RoundedCornerShape(28.dp),
            title = { Text(stringResource(R.string.about_licenses_title)) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.about_licenses_mykonos_credit),
                        style = MaterialTheme.typography.titleMedium,
                        color = cs.primary
                    )
                    Text(
                        text = stringResource(R.string.about_licenses_mit_text),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showLicensesDialog = false },
                    modifier = Modifier.testTag("about_licenses_close_button")
                ) {
                    Text(stringResource(R.string.day_detail_close))
                }
            }
        )
    }
}
