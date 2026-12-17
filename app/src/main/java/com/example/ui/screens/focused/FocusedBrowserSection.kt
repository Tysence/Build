package com.example.ui.screens.focused

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.FocusedWebsiteEntity
import com.example.domain.focused.BrowserFilterMode
import com.example.domain.focused.FocusedContentCategory
import com.example.domain.focused.WebsiteListType
import com.example.domain.focused.WebsiteValidationError
import com.example.domain.focused.WebsiteValidationResult
import com.example.ui.FocusedContentUiState
import com.example.ui.components.ExpressCookieSwitch
import com.example.ui.components.SettingsActionRow
import com.example.ui.components.SettingsSectionCard
import com.example.ui.components.SettingsSectionLabel
import com.example.ui.components.SettingsSubpageHeader
import com.example.ui.theme.IsleCard
import com.example.ui.theme.LocalIsleDesign

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FocusedBrowserSection(
    state: FocusedContentUiState,
    nowWallMs: Long,
    onBack: () -> Unit,
    onRequestEnableAccessibility: () -> Unit,
    onToggleBrowserEnabled: (Boolean) -> Unit,
    onSetBrowserTimerMinutes: (Int) -> Unit,
    onSelectBrowserMode: (BrowserFilterMode) -> Unit,
    onAddWebsite: (String, WebsiteListType, (WebsiteValidationResult) -> Unit) -> Unit,
    onUpdateWebsite: (Long, String, WebsiteListType, (WebsiteValidationResult) -> Unit) -> Unit,
    onRemoveWebsite: (Long) -> Unit
) {
    BackHandler(onBack = onBack)

    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current

    var selectedListTab by remember { mutableStateOf(WebsiteListType.BLOCKLIST) }
    var showAddDialog by remember { mutableStateOf(false) }
    var editingSite by remember { mutableStateOf<FocusedWebsiteEntity?>(null) }

    val displayedSites = if (selectedListTab == WebsiteListType.BLOCKLIST) {
        state.blocklistWebsites
    } else {
        state.allowlistWebsites
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = tokens.screenGutter),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "browser_header") {
            Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                Spacer(modifier = Modifier.height(8.dp))
                SettingsSubpageHeader(
                    title = stringResource(R.string.focused_browser_title),
                    subtitle = stringResource(R.string.focused_browser_subtitle),
                    onBack = onBack
                )
            }
        }

        if (!state.environment.isAccessibilityEnabledInSettings || !state.environment.isAccessibilityServiceConnected) {
            item(key = "browser_perm") {
                FocusedPermissionStatusCard(
                    environment = state.environment,
                    onRequestEnableAccessibility = onRequestEnableAccessibility,
                    modifier = Modifier.widthIn(max = 640.dp)
                )
            }
        }

        item(key = "browser_master") {
            Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                SettingsSectionCard {
                    SettingsActionRow(
                        icon = Icons.Rounded.Public,
                        title = stringResource(R.string.focused_browser_enable_title),
                        subtitle = stringResource(R.string.focused_browser_enable_desc),
                        trailing = {
                            ExpressCookieSwitch(
                                checked = state.settings.browserEnabled,
                                onCheckedChange = onToggleBrowserEnabled,
                                testTag = "focused_browser_master_switch"
                            )
                        }
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                FocusedStatusBadge(status = state.browserStatus)
            }
        }

        item(key = "browser_timer") {
            FocusedCategoryTimerCard(
                category = FocusedContentCategory.BROWSER,
                enabled = state.settings.browserEnabled,
                timerMinutes = state.settings.browserTimerMinutes,
                endAtMs = state.settings.browserEndAtMs,
                nowWallMs = nowWallMs,
                onSelectTimerMinutes = onSetBrowserTimerMinutes,
                timerExhausted = state.settings.browserTimerExhausted,
                remainingMs = state.settings.browserRemainingMs,
                timerDateIso = state.settings.browserTimerDateIso,
                modifier = Modifier.widthIn(max = 640.dp)
            )
        }

        item(key = "browser_mode") {
            IsleCard(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.focused_browser_mode_section),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = cs.onSurface
                    )

                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = state.settings.browserMode == BrowserFilterMode.BLOCKLIST,
                            onClick = { onSelectBrowserMode(BrowserFilterMode.BLOCKLIST) },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("focused_browser_mode_blocklist")
                        ) {
                            Text(text = stringResource(R.string.focused_browser_mode_blocklist))
                        }
                        SegmentedButton(
                            selected = state.settings.browserMode == BrowserFilterMode.ALLOWLIST,
                            onClick = { onSelectBrowserMode(BrowserFilterMode.ALLOWLIST) },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("focused_browser_mode_allowlist")
                        ) {
                            Text(text = stringResource(R.string.focused_browser_mode_allowlist))
                        }
                    }

                    Text(
                        text = stringResource(
                            if (state.settings.browserMode == BrowserFilterMode.BLOCKLIST) {
                                R.string.focused_browser_mode_blocklist_desc
                            } else {
                                R.string.focused_browser_mode_allowlist_desc
                            }
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                }
            }
        }

        item(key = "browser_lists_header") {
            Column(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SettingsSectionLabel(
                        text = stringResource(R.string.focused_browser_lists_section),
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(
                        onClick = { showAddDialog = true },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("focused_browser_add_site_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = stringResource(R.string.focused_browser_add_site_cta))
                    }
                }

                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = selectedListTab == WebsiteListType.BLOCKLIST,
                        onClick = { selectedListTab = WebsiteListType.BLOCKLIST },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("focused_browser_tab_blocklist")
                    ) {
                        Text(
                            text = stringResource(
                                R.string.focused_browser_tab_blocklist,
                                state.blocklistWebsites.size
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    SegmentedButton(
                        selected = selectedListTab == WebsiteListType.ALLOWLIST,
                        onClick = { selectedListTab = WebsiteListType.ALLOWLIST },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("focused_browser_tab_allowlist")
                    ) {
                        Text(
                            text = stringResource(
                                R.string.focused_browser_tab_allowlist,
                                state.allowlistWebsites.size
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (displayedSites.isEmpty()) {
            item(key = "browser_list_empty") {
                IsleCard(
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(
                            if (selectedListTab == WebsiteListType.BLOCKLIST) {
                                R.string.focused_browser_blocklist_empty
                            } else {
                                R.string.focused_browser_allowlist_empty
                            }
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(displayedSites, key = { it.id }) { site ->
                WebsiteRuleRow(
                    site = site,
                    onEdit = { editingSite = site },
                    onRemove = { onRemoveWebsite(site.id) },
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                )
            }
        }

        item(key = "browser_supported_apps") {
            IsleCard(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.focused_browser_supported_section),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = cs.onSurface
                    )
                    val installed = state.environment.installedBrowsers
                    if (installed.isEmpty()) {
                        Text(
                            text = stringResource(R.string.focused_browser_none_installed),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            installed.forEach { browser ->
                                Surface(
                                    shape = CircleShape,
                                    color = cs.surfaceContainerHigh,
                                    border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.5f))
                                ) {
                                    Text(
                                        text = if (browser.versionName.isNotBlank()) {
                                            "${browser.spec.displayName} (${browser.versionName})"
                                        } else {
                                            browser.spec.displayName
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = cs.onSurface,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "browser_limitation") {
            FocusedLimitationNoticeCard(
                title = stringResource(R.string.focused_browser_limitation_title),
                body = stringResource(R.string.focused_browser_limitation_body),
                modifier = Modifier.widthIn(max = 640.dp)
            )
        }

        item(key = "browser_bottom_spacer") {
            Spacer(modifier = Modifier.height(36.dp))
        }
    }

    if (showAddDialog) {
        WebsiteEditorDialog(
            title = stringResource(R.string.focused_browser_add_site_title),
            initialDomain = "",
            onDismiss = { showAddDialog = false },
            onSubmit = { rawInput, onError ->
                onAddWebsite(rawInput, selectedListTab) { result ->
                    when (result) {
                        is WebsiteValidationResult.Valid -> showAddDialog = false
                        is WebsiteValidationResult.Invalid -> onError(result.error)
                    }
                }
            }
        )
    }

    val siteToEdit = editingSite
    if (siteToEdit != null) {
        WebsiteEditorDialog(
            title = stringResource(R.string.focused_browser_edit_site_title),
            initialDomain = siteToEdit.domain,
            onDismiss = { editingSite = null },
            onSubmit = { rawInput, onError ->
                onUpdateWebsite(siteToEdit.id, rawInput, siteToEdit.listTypeEnum) { result ->
                    when (result) {
                        is WebsiteValidationResult.Valid -> editingSite = null
                        is WebsiteValidationResult.Invalid -> onError(result.error)
                    }
                }
            }
        )
    }
}

@Composable
private fun WebsiteRuleRow(
    site: FocusedWebsiteEntity,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    IsleCard(modifier = modifier.testTag("focused_browser_site_${site.id}")) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = site.domain,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onEdit,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("focused_browser_edit_site_${site.id}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = stringResource(R.string.focused_browser_edit_site_cd, site.domain),
                    tint = cs.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("focused_browser_remove_site_${site.id}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = stringResource(R.string.focused_browser_remove_site_cd, site.domain),
                    tint = cs.error
                )
            }
        }
    }
}

@Composable
private fun WebsiteEditorDialog(
    title: String,
    initialDomain: String,
    onDismiss: () -> Unit,
    onSubmit: (String, (WebsiteValidationError) -> Unit) -> Unit
) {
    var domainInput by remember(initialDomain) { mutableStateOf(initialDomain) }
    var error by remember { mutableStateOf<WebsiteValidationError?>(null) }

    val errorMessage = when (error) {
        WebsiteValidationError.EMPTY -> stringResource(R.string.focused_browser_error_empty)
        WebsiteValidationError.INVALID_HOST -> stringResource(R.string.focused_browser_error_invalid)
        WebsiteValidationError.DUPLICATE -> stringResource(R.string.focused_browser_error_duplicate)
        null -> null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title) },
        text = {
            OutlinedTextField(
                value = domainInput,
                onValueChange = {
                    domainInput = it
                    error = null
                },
                label = { Text(stringResource(R.string.focused_browser_site_input_label)) },
                placeholder = { Text(stringResource(R.string.focused_browser_site_input_hint)) },
                singleLine = true,
                isError = errorMessage != null,
                supportingText = errorMessage?.let { msg -> { Text(msg) } },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("focused_browser_site_input")
            )
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(domainInput) { err -> error = err } },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("focused_browser_site_save_button")
            ) {
                Text(text = stringResource(R.string.focused_browser_save_cta))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(text = stringResource(R.string.focused_browser_cancel_cta))
            }
        }
    )
}
