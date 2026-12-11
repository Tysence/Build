package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.AppCategory
import com.example.data.local.AppLimitEntity
import com.example.data.usage.LaunchableAppInfo
import com.example.ui.theme.LocalIsleDesign
import kotlin.math.roundToInt

data class AppLimitTarget(
    val packageName: String,
    val appLabel: String,
    val category: AppCategory,
    val dominantColorArgb: Long
)

/**
 * Bottom sheet to either pick a launchable app and set a daily limit (from the cookie "+" FAB)
 * or immediately edit/remove a specific app's daily limit (from an app card's right-side button).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppLimitBottomSheet(
    initialTarget: AppLimitTarget?,
    launchableApps: List<LaunchableAppInfo>,
    existingLimits: Map<String, AppLimitEntity>,
    onSaveLimit: (packageName: String, appLabel: String, limitMinutes: Int) -> Unit,
    onRemoveLimit: (packageName: String) -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    var selectedTarget by remember(initialTarget) { mutableStateOf(initialTarget) }
    var searchQuery by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = cs.background
    ) {
        MotionSheetContent {
            AnimatedContent(
                targetState = selectedTarget,
                transitionSpec = {
                    tokens.motion.containerSwapTransform(forward = targetState != null)
                },
                label = "app_limit_sheet_step"
            ) { target ->
        if (target == null) {
            // Step 1: Search & pick an app (never offer Build itself as a limited app)
            val ownPkg = LocalContext.current.packageName
            val filtered = remember(launchableApps, searchQuery, ownPkg) {
                val eligible = launchableApps.filter { it.packageName != ownPkg }
                if (searchQuery.isBlank()) eligible
                else {
                    val q = searchQuery.trim().lowercase()
                    eligible.filter {
                        it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = tokens.screenGutter)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(tokens.rowSpacing)
            ) {
                Text(
                    text = stringResource(R.string.trend_limit_sheet_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = cs.onBackground
                )
                Text(
                    text = stringResource(R.string.trend_limit_sheet_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant
                )

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("limit_picker_search"),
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
                            .height(310.dp),
                        contentPadding = PaddingValues(vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(tokens.cardSpacing)
                    ) {
                        items(filtered, key = { it.packageName }) { app ->
                            val existing = existingLimits[app.packageName]
                            val tint = readableAppTint(app.dominantColorArgb, tokens.isDark)
                            Surface(
                                shape = RoundedCornerShape(tokens.rowCardCornerRadius),
                                color = cs.surfaceContainerLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(tokens.rowCardCornerRadius))
                                    .clickable {
                                        selectedTarget = AppLimitTarget(
                                            packageName = app.packageName,
                                            appLabel = app.label,
                                            category = app.category,
                                            dominantColorArgb = app.dominantColorArgb
                                        )
                                    }
                                    .testTag("limit_pick_app_${app.packageName}")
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
                                            .background(tint.copy(alpha = 0.22f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = categoryIcon(app.category),
                                            contentDescription = null,
                                            tint = tint,
                                            modifier = Modifier.size(tokens.iconSize)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = app.label,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = cs.onSurface
                                        )
                                        Text(
                                            text = stringResource(categoryLabelRes(app.category)),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.onSurfaceVariant
                                        )
                                    }
                                    if (existing != null) {
                                        Surface(
                                            shape = RoundedCornerShape(tokens.pillCornerRadius),
                                            color = cs.primaryContainer
                                        ) {
                                            Text(
                                                text = formatDuration(existing.limitMinutes),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = cs.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // Step 2: Configure limit minutes for selected app
            val existing = existingLimits[target.packageName]
            var limitMinutes by remember(target.packageName, existing) {
                mutableIntStateOf(existing?.limitMinutes ?: 45)
            }
            val tint = readableAppTint(target.dominantColorArgb, tokens.isDark)
            val presets = listOf(15, 30, 45, 60, 90, 120)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = tokens.screenGutter)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(tokens.iconTileSize)
                            .clip(tokens.smallTileShape)
                            .background(tint.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = categoryIcon(target.category),
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(tokens.iconSize)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.trend_limit_for_app, target.appLabel),
                            style = MaterialTheme.typography.titleLarge,
                            color = cs.onBackground
                        )
                        Text(
                            text = stringResource(categoryLabelRes(target.category)),
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.onSurfaceVariant
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(tokens.pillCornerRadius),
                        color = cs.primaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Timer,
                                contentDescription = null,
                                tint = cs.onPrimaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = formatDuration(limitMinutes),
                                style = MaterialTheme.typography.titleSmall,
                                color = cs.onPrimaryContainer
                            )
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    presets.forEach { mins ->
                        FilterChip(
                            selected = limitMinutes == mins,
                            onClick = { limitMinutes = mins },
                            shape = RoundedCornerShape(tokens.pillCornerRadius),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = cs.primary,
                                selectedLabelColor = cs.onPrimary
                            ),
                            label = { Text(formatDuration(mins)) }
                        )
                    }
                }

                Slider(
                    value = limitMinutes.toFloat(),
                    onValueChange = { raw ->
                        limitMinutes = if (raw < 15f) {
                            raw.roundToInt().coerceIn(1, 14)
                        } else {
                            ((raw / 5f).roundToInt() * 5).coerceIn(15, 240)
                        }
                    },
                    valueRange = 1f..240f,
                    modifier = Modifier.testTag("app_limit_slider")
                )

                val saveInteraction = remember { MutableInteractionSource() }
                Button(
                    onClick = {
                        onSaveLimit(target.packageName, target.appLabel, limitMinutes)
                        onDismiss()
                    },
                    interactionSource = saveInteraction,
                    shape = RoundedCornerShape(tokens.pillCornerRadius),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(tokens.primaryButtonHeight)
                        .motionButtonPress(saveInteraction)
                        .testTag("app_limit_save_button")
                ) {
                    Text(stringResource(R.string.trend_limit_save))
                }

                if (existing != null) {
                    val removeInteraction = remember { MutableInteractionSource() }
                    OutlinedButton(
                        onClick = {
                            onRemoveLimit(target.packageName)
                            onDismiss()
                        },
                        interactionSource = removeInteraction,
                        shape = RoundedCornerShape(tokens.pillCornerRadius),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = cs.error),
                        border = BorderStroke(1.dp, cs.error.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(tokens.actionButtonSize)
                            .motionButtonPress(removeInteraction)
                            .testTag("app_limit_remove_button")
                    ) {
                        Text(stringResource(R.string.trend_limit_remove))
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
            }
        }
            }
        }
    }
}
