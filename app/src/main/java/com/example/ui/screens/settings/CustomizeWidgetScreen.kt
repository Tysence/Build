package com.example.ui.screens.settings

import android.graphics.Color as AndroidColor
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.IsleUiState
import com.example.ui.components.ExpressCookieSwitch
import com.example.ui.components.premiumClickable
import com.example.ui.theme.LocalIsleDesign
import com.example.widget.ActivityFilterMode
import com.example.widget.BuildWidgetType
import com.example.widget.WidgetBackgroundMode
import com.example.widget.WidgetContentStyle
import com.example.widget.WidgetCustomization
import com.example.widget.WidgetDataLoader
import com.example.widget.WidgetPalettes
import kotlin.math.roundToInt

/**
 * Full-screen Customize Widget experience faithfully following the provided Streak-style
 * Customize Widget reference screenshots:
 * - Sticky top live widget preview stage
 * - Content section (Classic | Card segmented pill, Show activity of selector, 14-swatch Dot color)
 * - Background section (Color | Image segmented pill, 14-swatch palette + Custom color / Photo Picker,
 *   Follow system theme toggle, Opacity % slider)
 * - Border section toggle
 * - Sticky bottom Save primary pill button + Reset to default text action
 */
@Composable
fun CustomizeWidgetScreen(
    widgetType: BuildWidgetType,
    initialCustomization: WidgetCustomization,
    importedBackgroundPath: String?,
    state: IsleUiState,
    onPickBackgroundImage: (BuildWidgetType) -> Unit,
    onSave: (WidgetCustomization) -> Unit,
    onResetToDefault: (BuildWidgetType) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val context = LocalContext.current

    var draft by remember(widgetType, initialCustomization) {
        mutableStateOf(initialCustomization)
    }
    var showCustomColorSheet by remember { mutableStateOf(false) }

    // Apply newly picked background image immediately into live draft
    LaunchedEffect(importedBackgroundPath) {
        if (!importedBackgroundPath.isNullOrBlank()) {
            draft = draft.copy(
                backgroundMode = WidgetBackgroundMode.IMAGE,
                backgroundImagePath = importedBackgroundPath
            )
        }
    }

    val topApp = remember(state.todayApps) {
        state.todayApps.firstOrNull { !it.isExcluded && it.minutes > 0 }
    }
    val liveSnapshot = remember(
        state.prefs,
        state.history,
        state.focusSessions,
        state.todayDate,
        state.todayMinutes,
        topApp,
        draft.activityFilter,
        draft.focusSessionFilter,
        draft.contentStyle
    ) {
        WidgetDataLoader.buildSnapshotFromData(
            prefs = state.prefs,
            history = state.history,
            focusSessions = state.focusSessions,
            today = state.todayDate,
            todayScreenTimeMinutes = state.todayMinutes,
            topAppLabel = topApp?.appLabel.orEmpty(),
            topAppMinutes = topApp?.minutes ?: 0,
            hasUsagePermission = state.hasUsagePermission,
            activityFilter = draft.activityFilter,
            focusSessionFilter = draft.focusSessionFilter,
            activityWeeks = if (draft.contentStyle == WidgetContentStyle.CARD) 20 else 18
        )
    }

    val previewHeight = when (widgetType) {
        BuildWidgetType.DAILY_PROGRESS -> 146.dp
        BuildWidgetType.FOCUS_TIME -> 162.dp
        BuildWidgetType.DAILY_ACTIVITY -> 152.dp
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("customize_widget_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
        ) {
            // 1. Top Header (safe from status bar via parent statusBarsPadding)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = tokens.screenGutter, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    onClick = onBack,
                    shape = tokens.smallTileShape,
                    color = cs.surfaceContainer,
                    modifier = Modifier
                        .size(42.dp)
                        .testTag("customize_widget_back")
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
                Text(
                    text = stringResource(R.string.widget_customize_title),
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = cs.onBackground,
                    modifier = Modifier.weight(1f)
                )
            }

            // 2. Sticky Live Widget Preview Stage (matches screenshot top rounded card)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = tokens.screenGutter)
                    .padding(bottom = 10.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(cs.surfaceContainerHigh.copy(alpha = 0.72f))
                    .padding(14.dp)
            ) {
                BuildWidgetLivePreview(
                    type = widgetType,
                    customization = draft,
                    snapshot = liveSnapshot,
                    modifier = Modifier
                        .height(previewHeight)
                        .testTag("customize_widget_live_preview")
                )
            }

            // 3. Scrollable Customization Controls
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = tokens.screenGutter)
                    .padding(top = 6.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // CONTENT SECTION
                CustomizeSectionHeading(text = stringResource(R.string.widget_section_content))

                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = cs.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(modifier = Modifier.padding(10.dp)) {
                        TwoOptionSegmentedPill(
                            leftLabel = stringResource(R.string.widget_style_classic),
                            rightLabel = stringResource(R.string.widget_style_card),
                            isLeftSelected = draft.contentStyle == WidgetContentStyle.CLASSIC,
                            onSelectLeft = { draft = draft.copy(contentStyle = WidgetContentStyle.CLASSIC) },
                            onSelectRight = { draft = draft.copy(contentStyle = WidgetContentStyle.CARD) },
                            leftTag = "widget_content_classic",
                            rightTag = "widget_content_card"
                        )
                    }
                }

                // SHOW ACTIVITY OF + DOT COLOR CARD (matches Screenshot 3)
                if (widgetType == BuildWidgetType.DAILY_ACTIVITY) {
                    CustomizeSectionHeading(text = stringResource(R.string.widget_section_show_activity_of))
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = cs.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            val options = listOf(
                                Triple(
                                    ActivityFilterMode.DAILY_LIMIT,
                                    stringResource(R.string.widget_filter_daily_limit),
                                    Color(0xFF39C16C)
                                ),
                                Triple(
                                    ActivityFilterMode.PERFECT_DAYS,
                                    stringResource(R.string.widget_filter_perfect_days),
                                    Color(0xFF8B6BFF)
                                ),
                                Triple(
                                    ActivityFilterMode.FOCUS_SESSIONS,
                                    stringResource(R.string.widget_filter_focus_sessions),
                                    Color(0xFFFF9800)
                                ),
                                Triple(
                                    ActivityFilterMode.ALL_CALM_DAYS,
                                    stringResource(R.string.widget_filter_all_calm_days),
                                    Color(0xFFFFC107)
                                )
                            )
                            options.forEachIndexed { idx, (mode, label, dotColor) ->
                                ActivitySelectorRow(
                                    dotColor = dotColor,
                                    label = label,
                                    selected = draft.activityFilter == mode,
                                    onClick = { draft = draft.copy(activityFilter = mode) },
                                    testTag = "widget_filter_${mode.name.lowercase()}"
                                )
                                if (idx < options.lastIndex) {
                                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.35f))
                                }
                            }

                            HorizontalDivider(
                                color = cs.outlineVariant.copy(alpha = 0.35f),
                                modifier = Modifier.padding(vertical = 8.dp)
                            )

                            Text(
                                text = stringResource(R.string.widget_dot_color_label),
                                style = MaterialTheme.typography.labelLarge,
                                color = cs.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 10.dp)
                            )

                            ColorSwatchGrid(
                                swatches = WidgetPalettes.dotSwatches,
                                selectedArgb = draft.dotColorArgb,
                                onSelectArgb = { draft = draft.copy(dotColorArgb = it) },
                                tagPrefix = "widget_dot_swatch"
                            )
                        }
                    }
                } else {
                    // Focus Time (optional session filter if user has sessions) + Accent/Dot color card
                    if (widgetType == BuildWidgetType.FOCUS_TIME && liveSnapshot.recentFocusSessionNames.isNotEmpty()) {
                        CustomizeSectionHeading(text = stringResource(R.string.widget_section_focus_filter))
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = cs.surfaceContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                            ) {
                                ActivitySelectorRow(
                                    dotColor = cs.primary,
                                    label = stringResource(R.string.widget_focus_all_sessions),
                                    selected = draft.focusSessionFilter.isBlank(),
                                    onClick = { draft = draft.copy(focusSessionFilter = "") },
                                    testTag = "widget_focus_filter_all"
                                )
                                liveSnapshot.recentFocusSessionNames.forEachIndexed { idx, name ->
                                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.35f))
                                    val dotPalette = listOf(
                                        Color(0xFFA2E070),
                                        Color(0xFF38BDF8),
                                        Color(0xFFFF9800),
                                        Color(0xFFE91E63),
                                        Color(0xFFFFC107)
                                    )
                                    ActivitySelectorRow(
                                        dotColor = dotPalette[idx % dotPalette.size],
                                        label = name,
                                        selected = draft.focusSessionFilter.equals(name, ignoreCase = true),
                                        onClick = { draft = draft.copy(focusSessionFilter = name) },
                                        testTag = "widget_focus_filter_$idx"
                                    )
                                }
                            }
                        }
                    }

                    CustomizeSectionHeading(text = stringResource(R.string.widget_accent_color_label))
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = cs.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                        ) {
                            ColorSwatchGrid(
                                swatches = WidgetPalettes.dotSwatches,
                                selectedArgb = draft.dotColorArgb,
                                onSelectArgb = { draft = draft.copy(dotColorArgb = it) },
                                tagPrefix = "widget_accent_swatch"
                            )
                        }
                    }
                }

                // BACKGROUND SECTION (matches Screenshot 2: Color | Image, 14 swatches, Custom color, Follow system theme, Opacity)
                CustomizeSectionHeading(text = stringResource(R.string.widget_section_background))

                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = cs.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        TwoOptionSegmentedPill(
                            leftLabel = stringResource(R.string.widget_bg_mode_color),
                            rightLabel = stringResource(R.string.widget_bg_mode_image),
                            isLeftSelected = draft.backgroundMode == WidgetBackgroundMode.COLOR,
                            onSelectLeft = { draft = draft.copy(backgroundMode = WidgetBackgroundMode.COLOR) },
                            onSelectRight = { draft = draft.copy(backgroundMode = WidgetBackgroundMode.IMAGE) },
                            leftTag = "widget_bg_color_tab",
                            rightTag = "widget_bg_image_tab"
                        )

                        if (draft.backgroundMode == WidgetBackgroundMode.COLOR) {
                            ColorSwatchGrid(
                                swatches = WidgetPalettes.backgroundSwatches,
                                selectedArgb = draft.backgroundColorArgb,
                                onSelectArgb = {
                                    draft = draft.copy(
                                        backgroundColorArgb = it,
                                        followSystemTheme = false
                                    )
                                },
                                tagPrefix = "widget_bg_swatch"
                            )

                            Surface(
                                onClick = { showCustomColorSheet = true },
                                shape = RoundedCornerShape(14.dp),
                                color = cs.surfaceContainerHigh,
                                modifier = Modifier
                                    .heightIn(min = 44.dp)
                                    .testTag("widget_custom_color_button")
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = stringResource(R.string.widget_custom_color),
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = cs.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            // Zero-permission Android Photo Picker selector
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = { onPickBackgroundImage(widgetType) },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = cs.surfaceContainerHigh,
                                        contentColor = cs.onSurface
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("widget_choose_image_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.PhotoLibrary,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(R.string.widget_choose_image),
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                                    )
                                }

                                if (draft.backgroundImagePath.isNotBlank()) {
                                    OutlinedButton(
                                        onClick = {
                                            draft = draft.copy(
                                                backgroundImagePath = "",
                                                backgroundMode = WidgetBackgroundMode.COLOR
                                            )
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("widget_clear_image_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = stringResource(R.string.widget_remove_image),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.35f))

                        // Follow system theme toggle
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .clickable {
                                    draft = draft.copy(followSystemTheme = !draft.followSystemTheme)
                                },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.widget_follow_system_theme),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = cs.onSurface
                            )
                            ExpressCookieSwitch(
                                checked = draft.followSystemTheme,
                                onCheckedChange = { draft = draft.copy(followSystemTheme = it) },
                                testTag = "widget_follow_system_switch"
                            )
                        }

                        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.35f))

                        // Opacity row + slider
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = stringResource(R.string.widget_opacity_label),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = cs.onSurface
                                )
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = cs.surfaceContainerHigh
                                ) {
                                    Text(
                                        text = "${draft.opacityPercent}%",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = cs.onSurface,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            Slider(
                                value = draft.opacityPercent.toFloat(),
                                onValueChange = { value ->
                                    draft = draft.copy(opacityPercent = value.roundToInt().coerceIn(0, 100))
                                },
                                valueRange = 0f..100f,
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = cs.primary,
                                    inactiveTrackColor = cs.surfaceContainerHighest
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("widget_opacity_slider")
                            )
                        }
                    }
                }

                // BORDER SECTION (matches Screenshot 2 bottom card)
                CustomizeSectionHeading(text = stringResource(R.string.widget_section_border))

                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = cs.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { draft = draft.copy(showBorder = !draft.showBorder) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.widget_section_border),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = cs.onSurface
                        )
                        ExpressCookieSwitch(
                            checked = draft.showBorder,
                            onCheckedChange = { draft = draft.copy(showBorder = it) },
                            testTag = "widget_border_switch"
                        )
                    }
                }
            }

            // 4. Sticky Bottom Save + Reset to default footer (matches reference screenshots)
            Surface(
                color = cs.background.copy(alpha = 0.96f),
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = tokens.screenGutter, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Button(
                        onClick = {
                            onSave(draft)
                            Toast.makeText(
                                context,
                                context.getString(R.string.widget_saved_toast),
                                Toast.LENGTH_SHORT
                            ).show()
                            onBack()
                        },
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = cs.primary,
                            contentColor = cs.onPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("widget_save_button")
                    ) {
                        Text(
                            text = stringResource(R.string.widget_save),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }

                    TextButton(
                        onClick = {
                            draft = WidgetCustomization.defaultFor(widgetType)
                            onResetToDefault(widgetType)
                            Toast.makeText(
                                context,
                                context.getString(R.string.widget_reset_toast),
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        modifier = Modifier.testTag("widget_reset_default_button")
                    ) {
                        Text(
                            text = stringResource(R.string.widget_reset_to_default),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = cs.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    if (showCustomColorSheet) {
        CustomWidgetColorSheet(
            initialArgb = draft.backgroundColorArgb,
            onApply = { chosen ->
                draft = draft.copy(
                    backgroundColorArgb = chosen,
                    backgroundMode = WidgetBackgroundMode.COLOR,
                    followSystemTheme = false
                )
                showCustomColorSheet = false
            },
            onDismiss = { showCustomColorSheet = false }
        )
    }
}

@Composable
private fun CustomizeSectionHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp)
    )
}

@Composable
private fun TwoOptionSegmentedPill(
    leftLabel: String,
    rightLabel: String,
    isLeftSelected: Boolean,
    onSelectLeft: () -> Unit,
    onSelectRight: () -> Unit,
    leftTag: String,
    rightTag: String
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(cs.surfaceContainerLow)
            .padding(4.dp)
    ) {
        SegmentedPillTab(
            label = leftLabel,
            selected = isLeftSelected,
            onClick = onSelectLeft,
            modifier = Modifier
                .weight(1f)
                .testTag(leftTag)
        )
        SegmentedPillTab(
            label = rightLabel,
            selected = !isLeftSelected,
            onClick = onSelectRight,
            modifier = Modifier
                .weight(1f)
                .testTag(rightTag)
        )
    }
}

@Composable
private fun SegmentedPillTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(if (selected) cs.surfaceContainerHighest else Color.Transparent)
            .premiumClickable(pressedScale = 0.97f, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = if (selected) cs.onSurface else cs.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun ActivitySelectorRow(
    dotColor: Color,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = cs.onSurface,
            modifier = Modifier.weight(1f)
        )
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(if (selected) cs.primary else Color.Transparent)
                .border(
                    width = if (selected) 0.dp else 1.5.dp,
                    color = if (selected) Color.Transparent else cs.outlineVariant,
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = cs.onPrimary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun ColorSwatchGrid(
    swatches: List<Int>,
    selectedArgb: Int,
    onSelectArgb: (Int) -> Unit,
    tagPrefix: String
) {
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        swatches.chunked(7).forEachIndexed { rowIdx, rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                rowItems.forEachIndexed { colIdx, argb ->
                    val isSelected = argb == selectedArgb
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .then(
                                if (isSelected) {
                                    Modifier.border(2.2.dp, cs.onSurface, CircleShape)
                                } else {
                                    Modifier.border(1.dp, cs.outlineVariant.copy(alpha = 0.4f), CircleShape)
                                }
                            )
                            .padding(if (isSelected) 3.dp else 0.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .premiumClickable(pressedScale = 0.90f) { onSelectArgb(argb) }
                            .testTag("${tagPrefix}_${rowIdx}_${colIdx}")
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomWidgetColorSheet(
    initialArgb: Int,
    onApply: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val initialHsv = remember(initialArgb) {
        FloatArray(3).also { AndroidColor.colorToHSV(initialArgb, it) }
    }
    var hue by remember { mutableFloatStateOf(initialHsv[0]) }
    var sat by remember { mutableFloatStateOf(initialHsv[1].coerceIn(0f, 1f)) }
    var value by remember { mutableFloatStateOf(initialHsv[2].coerceIn(0.06f, 1f)) }
    val previewArgb = AndroidColor.HSVToColor(floatArrayOf(hue, sat, value))

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = cs.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.widget_custom_color),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = cs.onSurface
                )
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color(previewArgb))
                        .border(1.5.dp, cs.outlineVariant, CircleShape)
                )
            }

            // Extra curated dark & vibrant swatches
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                WidgetPalettes.customColorExtras.take(6).forEach { extraArgb ->
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color(extraArgb))
                            .border(1.dp, cs.outlineVariant.copy(alpha = 0.5f), CircleShape)
                            .clickable {
                                val hsv = FloatArray(3)
                                AndroidColor.colorToHSV(extraArgb, hsv)
                                hue = hsv[0]
                                sat = hsv[1]
                                value = hsv[2]
                            }
                    )
                }
            }

            Column {
                Text(
                    text = stringResource(R.string.widget_color_hue),
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.onSurfaceVariant
                )
                Slider(value = hue, onValueChange = { hue = it }, valueRange = 0f..360f)
            }

            Column {
                Text(
                    text = stringResource(R.string.widget_color_saturation),
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.onSurfaceVariant
                )
                Slider(value = sat, onValueChange = { sat = it }, valueRange = 0f..1f)
            }

            Column {
                Text(
                    text = stringResource(R.string.widget_color_brightness),
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.onSurfaceVariant
                )
                Slider(value = value, onValueChange = { value = it }, valueRange = 0.05f..1f)
            }

            Button(
                onClick = { onApply(previewArgb) },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text(
                    text = stringResource(R.string.widget_save),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                )
            }
        }
    }
}
