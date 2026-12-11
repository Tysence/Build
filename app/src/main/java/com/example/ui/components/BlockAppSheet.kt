package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.BlockedAppEntity
import com.example.data.usage.LaunchableAppInfo
import com.example.ui.theme.LocalIsleDesign

/**
 * Bottom sheet accessed from the Trend screen's "+" button allowing the user to completely block
 * or unblock installed apps. Opening a blocked app shows "<AppName> Blocked" with a Home button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlockAppBottomSheet(
    launchableApps: List<LaunchableAppInfo>,
    blockedApps: Map<String, BlockedAppEntity>,
    onToggleBlock: (packageName: String, appLabel: String, blocked: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    val ownPkg = LocalContext.current.packageName
    val tick = rememberPremiumTick()
    var searchQuery by remember { mutableStateOf("") }

    val filtered = remember(launchableApps, blockedApps, searchQuery, ownPkg) {
        val eligible = launchableApps.filter { it.packageName != ownPkg }
        val matching = if (searchQuery.isBlank()) {
            eligible
        } else {
            val q = searchQuery.trim().lowercase()
            eligible.filter {
                it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
            }
        }
        matching.sortedWith(
            compareByDescending<LaunchableAppInfo> { it.packageName in blockedApps }
                .thenBy { it.label.lowercase() }
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = cs.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = tokens.screenGutter)
                .padding(bottom = 24.dp)
                .testTag("block_app_sheet"),
            verticalArrangement = Arrangement.spacedBy(tokens.rowSpacing)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.block_app_sheet_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = cs.onBackground
                )
                if (blockedApps.isNotEmpty()) {
                    Surface(
                        shape = CircleShape,
                        color = cs.errorContainer
                    ) {
                        Text(
                            text = stringResource(
                                R.string.trend_fab_block_app_active_subtitle,
                                blockedApps.size
                            ),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = cs.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            Text(
                text = stringResource(R.string.block_app_sheet_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant
            )

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("block_app_search"),
                singleLine = true,
                placeholder = { Text(stringResource(R.string.excluded_search_hint)) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                shape = RoundedCornerShape(tokens.pillCornerRadius)
            )

            if (filtered.isEmpty()) {
                Text(
                    text = stringResource(R.string.excluded_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(tokens.cardSpacing)
                ) {
                    items(filtered, key = { it.packageName }) { app ->
                        val isBlocked = app.packageName in blockedApps
                        val tint = readableAppTint(app.dominantColorArgb, tokens.isDark)
                        Surface(
                            shape = RoundedCornerShape(tokens.rowCardCornerRadius),
                            color = if (isBlocked) {
                                cs.errorContainer.copy(alpha = if (tokens.isDark) 0.28f else 0.35f)
                            } else {
                                cs.surfaceContainerLow
                            },
                            border = if (isBlocked) {
                                BorderStroke(1.dp, cs.error.copy(alpha = 0.45f))
                            } else {
                                null
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(tokens.rowCardCornerRadius))
                                .premiumClickable(pressedScale = 0.98f) {
                                    tick()
                                    onToggleBlock(app.packageName, app.label, !isBlocked)
                                }
                                .testTag("block_app_row_${app.packageName}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(tokens.iconTileSize)
                                        .clip(tokens.smallTileShape)
                                        .background(
                                            if (isBlocked) cs.error.copy(alpha = 0.18f)
                                            else tint.copy(alpha = 0.22f)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (isBlocked) Icons.Rounded.Block else categoryIcon(app.category),
                                        contentDescription = null,
                                        tint = if (isBlocked) cs.error else tint,
                                        modifier = Modifier.size(tokens.iconSize)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = app.label,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = cs.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (isBlocked) {
                                            stringResource(R.string.block_app_status_blocked)
                                        } else {
                                            stringResource(categoryLabelRes(app.category))
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isBlocked) cs.error else cs.onSurfaceVariant
                                    )
                                }
                                Surface(
                                    onClick = {
                                        tick()
                                        onToggleBlock(app.packageName, app.label, !isBlocked)
                                    },
                                    shape = RoundedCornerShape(tokens.pillCornerRadius),
                                    color = if (isBlocked) cs.error else cs.surfaceContainerHigh,
                                    modifier = Modifier
                                        .heightIn(min = 38.dp)
                                        .testTag("block_app_toggle_${app.packageName}")
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = stringResource(
                                                if (isBlocked) R.string.block_app_action_unblock
                                                else R.string.block_app_action_block
                                            ),
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                            color = if (isBlocked) cs.onError else cs.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
