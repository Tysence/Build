package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColor
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.AppIconColorMode
import com.example.ui.theme.Cookie12Shape
import com.example.ui.theme.DesignStyle
import com.example.ui.theme.LocalIsleDesign
import com.example.ui.theme.deriveDarkTonalContainer

private val LocalInSettingsGroup = compositionLocalOf { false }

/**
 * Style-aware toggle switch used across all Settings and feature surfaces:
 * - EXPRESS: scalloped Cookie12 thumb with checkmark (unchanged).
 * - CLASSIC: sleek two-segment [ Off | On ] pill switch with sliding accent highlight.
 * - MINIMAL: crisp M3 capsule switch (solid accent + dark circle when ON; outlined track + soft circle when OFF).
 */
@Composable
fun ExpressCookieSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    testTag: String? = null
) {
    val tokens = LocalIsleDesign.current
    when (tokens.style) {
        DesignStyle.CLASSIC -> {
            ClassicOffOnToggle(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = modifier,
                enabled = enabled,
                testTag = testTag
            )
            return
        }
        DesignStyle.MINIMAL -> {
            MinimalPillSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = modifier,
                enabled = enabled,
                testTag = testTag
            )
            return
        }
        DesignStyle.EXPRESS -> Unit
    }

    val cs = MaterialTheme.colorScheme
    val motion = tokens.motion
    val tick = rememberPremiumTick()
    val switchTransition = updateTransition(targetState = checked, label = "cookie_switch")
    val trackColor by switchTransition.animateColor(
        transitionSpec = { motion.colorSpec },
        label = "cookie_switch_track"
    ) { isOn -> if (isOn) cs.primary else cs.surfaceContainerHigh }
    val thumbOffset by switchTransition.animateDp(
        transitionSpec = { motion.spatialDpSpring },
        label = "cookie_switch_offset"
    ) { isOn -> if (isOn) 23.dp else 4.dp }
    val thumbSize by switchTransition.animateDp(
        transitionSpec = { motion.spatialDpSpring },
        label = "cookie_switch_size"
    ) { isOn -> if (isOn) 27.dp else 22.dp }
    val thumbRotation by switchTransition.animateFloat(
        transitionSpec = { motion.popSpring },
        label = "cookie_switch_rotation"
    ) { isOn -> if (isOn) 20f else 0f }
    val thumbColor by switchTransition.animateColor(
        transitionSpec = { motion.colorSpec },
        label = "cookie_switch_thumb"
    ) { isOn -> if (isOn) Color.White else if (tokens.isDark) cs.background.copy(alpha = 0.85f) else cs.surface }

    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .heightIn(min = 44.dp)
            .then(
                if (enabled) Modifier.premiumPressScale(interactionSource, pressedScale = 0.90f)
                else Modifier
            )
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Switch,
                onClick = {
                    if (enabled) {
                        tick()
                        onCheckedChange(!checked)
                    }
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(54.dp)
                .height(32.dp)
                .clip(CircleShape)
                .background(trackColor),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(thumbSize)
                    .graphicsLayer { rotationZ = thumbRotation }
                    .clip(if (checked) Cookie12Shape else CircleShape)
                    .background(thumbColor),
                contentAlignment = Alignment.Center
            ) {
                AnimatedVisibility(
                    visible = checked,
                    enter = scaleIn(animationSpec = motion.popSpring) + fadeIn(animationSpec = motion.fastFloatTween),
                    exit = scaleOut(animationSpec = motion.fastFloatTween) + fadeOut(animationSpec = motion.fastFloatTween),
                    label = "cookie_switch_check"
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = cs.primary,
                        modifier = Modifier
                            .size(14.dp)
                            .graphicsLayer { rotationZ = -thumbRotation }
                    )
                }
            }
        }
    }
}

/**
 * Classic-style segmented [ Off | On ] toggle with sliding accent pill.
 */
@Composable
private fun ClassicOffOnToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    testTag: String? = null
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val motion = tokens.motion
    val tick = rememberPremiumTick()
    val segmentWidth = 42.dp
    val trackPadding = 3.dp
    val trackBg = if (tokens.isDark) Color(0xFF1F2220) else cs.surfaceContainerHighest
    val toggleTransition = updateTransition(targetState = checked, label = "classic_off_on_toggle")
    val thumbOffset by toggleTransition.animateDp(
        transitionSpec = { motion.spatialDpSpring },
        label = "classic_toggle_offset"
    ) { isOn -> if (isOn) segmentWidth else 0.dp }
    val offTextColor by toggleTransition.animateColor(
        transitionSpec = { motion.colorSpec },
        label = "classic_toggle_off_fg"
    ) { isOn -> if (!isOn) cs.onPrimary else cs.onSurfaceVariant }
    val onTextColor by toggleTransition.animateColor(
        transitionSpec = { motion.colorSpec },
        label = "classic_toggle_on_fg"
    ) { isOn -> if (isOn) cs.onPrimary else cs.onSurfaceVariant }
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .heightIn(min = 44.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .then(
                if (enabled) Modifier.premiumPressScale(interactionSource, pressedScale = 0.94f)
                else Modifier
            )
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Switch,
                onClick = {
                    if (enabled) {
                        tick()
                        onCheckedChange(!checked)
                    }
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(11.dp))
                .background(trackBg)
                .padding(trackPadding)
        ) {
            Box(
                modifier = Modifier
                    .width(segmentWidth * 2)
                    .height(28.dp)
            ) {
                Box(
                    modifier = Modifier
                        .offset(x = thumbOffset)
                        .width(segmentWidth)
                        .height(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(cs.primary)
                )
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.toggle_off),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 12.sp,
                                fontWeight = if (!checked) FontWeight.Bold else FontWeight.SemiBold
                            ),
                            color = offTextColor,
                            maxLines = 1
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.toggle_on),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 12.sp,
                                fontWeight = if (checked) FontWeight.Bold else FontWeight.SemiBold
                            ),
                            color = onTextColor,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * Classic-style inline multi-option segmented pill (e.g., [ Mon | Sun ] for Week starts).
 */
@Composable
fun <T> ClassicInlineSegmentedPill(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    segmentWidth: Dp = 44.dp
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val motion = tokens.motion
    val tick = rememberPremiumTick()
    val trackBg = if (tokens.isDark) Color(0xFF1F2220) else cs.surfaceContainerHighest
    val selectedIndex = options.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    val indicatorOffset by animateDpAsState(
        targetValue = segmentWidth * selectedIndex,
        animationSpec = motion.spatialDpSpring,
        label = "classic_inline_seg_offset"
    )

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(11.dp))
            .background(trackBg)
            .padding(3.dp)
    ) {
        Box(
            modifier = Modifier
                .width(segmentWidth * options.size)
                .height(28.dp)
        ) {
            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(segmentWidth)
                    .height(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(cs.primary)
            )
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                options.forEach { (value, label) ->
                    val isSelected = value == selected
                    val fg by animateColorAsState(
                        targetValue = if (isSelected) cs.onPrimary else cs.onSurfaceVariant,
                        animationSpec = motion.colorSpec,
                        label = "classic_inline_seg_fg_$label"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                if (!isSelected) {
                                    tick()
                                    onSelect(value)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold
                            ),
                            color = fg,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * Minimal-style capsule toggle switch:
 * - ON: solid accent track with dark circular thumb on the right.
 * - OFF: dark surface with crisp outline border and smaller muted circular thumb on the left.
 */
@Composable
private fun MinimalPillSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    testTag: String? = null
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val motion = tokens.motion
    val tick = rememberPremiumTick()
    val switchTransition = updateTransition(targetState = checked, label = "minimal_pill_switch")
    val trackColor by switchTransition.animateColor(
        transitionSpec = { motion.colorSpec },
        label = "minimal_switch_track"
    ) { isOn ->
        if (isOn) {
            cs.primary
        } else if (tokens.isDark) {
            Color(0xFF171918)
        } else {
            cs.surfaceContainerHigh
        }
    }
    val borderColor by switchTransition.animateColor(
        transitionSpec = { motion.colorSpec },
        label = "minimal_switch_border"
    ) { isOn -> if (isOn) Color.Transparent else cs.onSurfaceVariant.copy(alpha = 0.65f) }
    val thumbColor by switchTransition.animateColor(
        transitionSpec = { motion.colorSpec },
        label = "minimal_switch_thumb"
    ) { isOn -> if (isOn) cs.onPrimary else cs.onSurfaceVariant.copy(alpha = 0.88f) }
    val thumbSize by switchTransition.animateDp(
        transitionSpec = { motion.spatialDpSpring },
        label = "minimal_switch_thumb_size"
    ) { isOn -> if (isOn) 22.dp else 16.dp }
    val thumbOffset by switchTransition.animateDp(
        transitionSpec = { motion.spatialDpSpring },
        label = "minimal_switch_thumb_offset"
    ) { isOn -> if (isOn) 25.dp else 6.dp }
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .heightIn(min = 44.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .then(
                if (enabled) Modifier.premiumPressScale(interactionSource, pressedScale = 0.90f)
                else Modifier
            )
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Switch,
                onClick = {
                    if (enabled) {
                        tick()
                        onCheckedChange(!checked)
                    }
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .width(50.dp)
                .height(28.dp),
            shape = CircleShape,
            color = trackColor,
            border = if (checked) null else BorderStroke(1.5.dp, borderColor),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.CenterStart
            ) {
                Box(
                    modifier = Modifier
                        .offset(x = thumbOffset)
                        .size(thumbSize)
                        .clip(CircleShape)
                        .background(thumbColor)
                )
            }
        }
    }
}

/**
 * Full-screen Settings subpage header:
 * - EXPRESS: rounded-square back button, large display title, and muted subtitle (unchanged).
 * - CLASSIC: compact single-row top bar with plain back arrow + bold title inline (no subtitle).
 * - MINIMAL: plain top-left back arrow, large bold title below, and subtle muted subtitle.
 */
@Composable
fun SettingsSubpageHeader(
    title: String,
    subtitle: String? = null,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val tick = rememberPremiumTick()
    val isClassic = tokens.style == DesignStyle.CLASSIC
    val isMinimal = tokens.style == DesignStyle.MINIMAL

    if (isClassic) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .premiumClickable(pressedScale = 0.88f, onClick = onBack)
                    .testTag("settings_subpage_back"),
                contentAlignment = Alignment.CenterStart
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_navigate_back),
                    tint = cs.onBackground,
                    modifier = Modifier.size(24.dp)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold
                ),
                color = cs.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        return
    }

    Column(modifier = modifier.fillMaxWidth()) {
        if (isMinimal) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .premiumClickable(pressedScale = 0.88f, onClick = onBack)
                    .testTag("settings_subpage_back"),
                contentAlignment = Alignment.CenterStart
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_navigate_back),
                    tint = cs.onBackground,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.displaySmall.copy(
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.4).sp
                ),
                color = cs.onBackground
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant
                )
            }
        } else {
            val backInteraction = remember { MutableInteractionSource() }
            Surface(
                onClick = {
                    tick()
                    onBack()
                },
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
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.displaySmall,
                color = cs.onBackground
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyLarge,
                    color = cs.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * Style-aware section label used inside Settings subpages:
 * - EXPRESS: accent-colored bold label (unchanged).
 * - CLASSIC: tracked uppercase muted section heading ("GENERAL", "TODAY").
 * - MINIMAL: bold title-case neutral heading ("General", "Today").
 */
@Composable
fun SettingsSectionLabel(
    text: String,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    when (tokens.style) {
        DesignStyle.CLASSIC -> {
            Text(
                text = text.uppercase(),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.6.sp
                ),
                color = cs.onSurfaceVariant,
                modifier = modifier.padding(start = 4.dp, top = 16.dp, bottom = 4.dp)
            )
        }
        DesignStyle.MINIMAL -> {
            Text(
                text = text,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = cs.onBackground,
                modifier = modifier.padding(start = 4.dp, top = 18.dp, bottom = 6.dp)
            )
        }
        DesignStyle.EXPRESS -> {
            Text(
                text = text,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = cs.primary,
                modifier = modifier.padding(start = 6.dp, top = 16.dp, bottom = 6.dp)
            )
        }
    }
}

/**
 * Style-aware settings section container:
 * - EXPRESS: renders standalone spaced rows (100% identical to original layout).
 * - CLASSIC: groups rows inside a rounded bordered dark card with subtle hairline dividers.
 * - MINIMAL: groups rows inside a clean borderless, dividerless rounded dark card.
 */
@Composable
fun SettingsSectionCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    when (tokens.style) {
        DesignStyle.EXPRESS -> {
            CompositionLocalProvider(LocalInSettingsGroup provides false) {
                Column(
                    modifier = modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(tokens.cardSpacing)
                ) {
                    content()
                }
            }
        }
        DesignStyle.CLASSIC -> {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = if (tokens.isDark) Color(0xFF141514) else cs.surfaceContainerLow,
                border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.65f)),
                tonalElevation = 0.dp,
                modifier = modifier.fillMaxWidth()
            ) {
                CompositionLocalProvider(LocalInSettingsGroup provides true) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        content()
                    }
                }
            }
        }
        DesignStyle.MINIMAL -> {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = if (tokens.isDark) Color(0xFF141515) else cs.surfaceContainerLow,
                border = if (tokens.isDark) null else BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.42f)),
                tonalElevation = 0.dp,
                modifier = modifier.fillMaxWidth()
            ) {
                CompositionLocalProvider(LocalInSettingsGroup provides true) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                    ) {
                        content()
                    }
                }
            }
        }
    }
}

/**
 * Renders an indented hairline divider between rows ONLY in Classic grouped cards.
 * No-op in Express (rows are separate cards) and Minimal (grouped card is dividerless).
 */
@Composable
fun SettingsGroupDivider() {
    val tokens = LocalIsleDesign.current
    if (tokens.style == DesignStyle.CLASSIC && LocalInSettingsGroup.current) {
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            thickness = 0.75.dp,
            modifier = Modifier.padding(start = 66.dp, end = 16.dp)
        )
    }
}

/**
 * Standard style-aware action row used across Appearance, Preferences, Data, and Privacy subpages.
 */
@Composable
fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    valueText: String? = null,
    destructive: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val isClassic = tokens.style == DesignStyle.CLASSIC
    val isMinimal = tokens.style == DesignStyle.MINIMAL
    val isBorderedStyle = isClassic || isMinimal
    val inGroup = LocalInSettingsGroup.current
    val badgeBg = when {
        destructive -> cs.errorContainer.copy(alpha = 0.45f)
        isMinimal -> Color.Transparent
        isClassic -> cs.surfaceContainerHigh
        else -> cs.primaryContainer
    }
    val badgeFg = when {
        destructive -> cs.error
        isBorderedStyle -> cs.onSurfaceVariant
        else -> cs.primary
    }
    val rowBorder = when {
        inGroup -> null
        isClassic -> BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.65f))
        isMinimal && !tokens.isDark -> BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.42f))
        else -> null
    }
    val badgeShape = if (isClassic) RoundedCornerShape(10.dp) else CircleShape
    val showChevron = isBorderedStyle && trailing == null && onClick != null && !destructive

    val content: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (inGroup) 60.dp else if (isMinimal) 62.dp else 66.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isMinimal && !destructive) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = badgeFg,
                    modifier = Modifier.size(21.dp)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(if (isClassic) 36.dp else 42.dp)
                        .clip(badgeShape)
                        .background(badgeBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = badgeFg,
                        modifier = Modifier.size(if (isClassic) 19.dp else 20.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = if (isMinimal) FontWeight.Medium else FontWeight.SemiBold
                    ),
                    color = if (destructive) cs.error else cs.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (trailing != null) {
                Spacer(modifier = Modifier.width(10.dp))
                trailing()
            } else if (!valueText.isNullOrBlank() || showChevron) {
                Spacer(modifier = Modifier.width(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (!valueText.isNullOrBlank()) {
                        Text(
                            text = valueText,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontSize = if (isBorderedStyle) 15.sp else 14.sp,
                                fontWeight = when {
                                    isMinimal -> FontWeight.Normal
                                    isClassic -> FontWeight.Medium
                                    else -> FontWeight.Bold
                                }
                            ),
                            color = when {
                                destructive -> cs.error
                                isBorderedStyle -> cs.onSurfaceVariant
                                else -> cs.primary
                            },
                            maxLines = 1
                        )
                    }
                    if (showChevron) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = cs.onSurfaceVariant.copy(alpha = 0.72f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }

    if (inGroup) {
        val tick = rememberPremiumTick()
        Box(
            modifier = modifier
                .fillMaxWidth()
                .then(
                    if (onClick != null) {
                        Modifier.premiumClickable(pressedScale = 0.985f) {
                            tick()
                            onClick()
                        }
                    } else {
                        Modifier
                    }
                )
        ) {
            content()
        }
        return
    }

    val containerColor = when {
        isClassic -> if (tokens.isDark) Color(0xFF141514) else cs.surfaceContainerLow
        isMinimal -> if (tokens.isDark) Color(0xFF141515) else cs.surfaceContainerLow
        else -> cs.surfaceContainer
    }

    if (onClick != null) {
        val tick = rememberPremiumTick()
        val rowInteraction = remember { MutableInteractionSource() }
        Surface(
            onClick = {
                tick()
                onClick()
            },
            interactionSource = rowInteraction,
            shape = RoundedCornerShape(tokens.rowCardCornerRadius),
            color = containerColor,
            border = rowBorder,
            tonalElevation = 0.dp,
            modifier = modifier
                .fillMaxWidth()
                .premiumPressScale(rowInteraction, pressedScale = 0.98f)
        ) {
            content()
        }
    } else {
        Surface(
            shape = RoundedCornerShape(tokens.rowCardCornerRadius),
            color = containerColor,
            border = rowBorder,
            tonalElevation = 0.dp,
            modifier = modifier.fillMaxWidth()
        ) {
            content()
        }
    }
}

/**
 * Clean geometric Build app emblem rendered in Compose Canvas with soft accent radial glow for the About screen.
 */
@Composable
fun BuildAppIconMark(
    size: Dp = 88.dp,
    modifier: Modifier = Modifier,
    overrideColorMode: AppIconColorMode? = null,
    accentColorOverride: Color? = null,
    showGlow: Boolean = true
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val effectiveMode = overrideColorMode ?: tokens.appIconColorMode
    val primary = when {
        effectiveMode == AppIconColorMode.DEFAULT -> Color(0xFFA78BFA)
        accentColorOverride != null -> accentColorOverride
        else -> cs.primary
    }
    val container = when (effectiveMode) {
        AppIconColorMode.DEFAULT -> Color(0xFF302F41)
        AppIconColorMode.FOLLOW_ACCENT -> deriveDarkTonalContainer(primary)
    }
    val cornerRadius = size * (24f / 88f)
    val innerPadding = size * (18f / 88f)
    val outerSize = if (showGlow) size + (size * (36f / 88f)) else size

    Box(
        modifier = modifier.size(outerSize),
        contentAlignment = Alignment.Center
    ) {
        if (showGlow) {
            // Soft ambient glow behind the icon
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            primary.copy(alpha = 0.34f),
                            primary.copy(alpha = 0.12f),
                            Color.Transparent
                        ),
                        center = Offset(this.size.width / 2f, this.size.height / 2f),
                        radius = this.size.minDimension * 0.5f
                    )
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(cornerRadius),
            color = container,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            modifier = Modifier.size(size)
        ) {
            Canvas(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                val w = this.size.width
                val h = this.size.height
                val cx = w / 2f

                // Isometric terraced island blocks rising upward
                val topDiamond = Path().apply {
                    moveTo(cx, h * 0.12f)
                    lineTo(w * 0.84f, h * 0.36f)
                    lineTo(cx, h * 0.60f)
                    lineTo(w * 0.16f, h * 0.36f)
                    close()
                }
                val leftFace = Path().apply {
                    moveTo(w * 0.16f, h * 0.36f)
                    lineTo(cx, h * 0.60f)
                    lineTo(cx, h * 0.88f)
                    lineTo(w * 0.16f, h * 0.64f)
                    close()
                }
                val rightFace = Path().apply {
                    moveTo(w * 0.84f, h * 0.36f)
                    lineTo(cx, h * 0.60f)
                    lineTo(cx, h * 0.88f)
                    lineTo(w * 0.84f, h * 0.64f)
                    close()
                }
                val crown = Path().apply {
                    moveTo(cx, h * 0.22f)
                    lineTo(w * 0.66f, h * 0.36f)
                    lineTo(cx, h * 0.50f)
                    lineTo(w * 0.34f, h * 0.36f)
                    close()
                }

                drawPath(leftFace, color = primary.copy(alpha = 0.72f))
                drawPath(rightFace, color = primary.copy(alpha = 0.48f))
                drawPath(topDiamond, color = primary)
                drawPath(crown, color = Color.White.copy(alpha = 0.90f))
            }
        }
    }
}

data class ChoiceItem<T>(
    val value: T,
    val label: String,
    val subtitle: String? = null
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> ChoicePickerBottomSheet(
    title: String,
    items: List<ChoiceItem<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = cs.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        val motion = tokens.motion
        MotionSheetContent {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = cs.onSurface,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                val tick = rememberPremiumTick()
                items.forEach { item ->
                    val isSelected = item.value == selected
                    val rowInteraction = remember { MutableInteractionSource() }
                    val rowBg by animateColorAsState(
                        targetValue = if (isSelected) cs.primaryContainer else cs.surfaceContainer,
                        animationSpec = motion.colorSpec,
                        label = "choice_sheet_bg_${item.label}"
                    )
                    Surface(
                        onClick = {
                            tick()
                            onSelect(item.value)
                            onDismiss()
                        },
                        interactionSource = rowInteraction,
                        shape = RoundedCornerShape(tokens.rowCardCornerRadius),
                        color = rowBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .premiumPressScale(rowInteraction, pressedScale = motion.cardPressedScale)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.label,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (isSelected) cs.primary else cs.onSurface
                                )
                                if (!item.subtitle.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = item.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.onSurfaceVariant
                                    )
                                }
                            }
                            AnimatedVisibility(
                                visible = isSelected,
                                enter = scaleIn(animationSpec = motion.popSpring) + fadeIn(animationSpec = motion.fastFloatTween),
                                exit = scaleOut(animationSpec = motion.fastFloatTween) + fadeOut(animationSpec = motion.fastFloatTween),
                                label = "choice_sheet_check_${item.label}"
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(Cookie12Shape)
                                        .background(cs.primary),
                                    contentAlignment = Alignment.Center
                                ) {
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
                }
            }
        }
    }
}
