package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalIsleDesign
import com.example.ui.theme.MotionTokens

/**
 * Cohesive, GPU-accelerated motion helpers and reusable components for Build.
 * Style-specific physics live in [com.example.ui.theme.MotionTokens] via [LocalIsleDesign].
 * Existing [PremiumMotion] properties are preserved for backwards compatibility.
 */
object PremiumMotion {
    val PressSpring = spring<Float>(
        dampingRatio = 0.62f,
        stiffness = 560f
    )

    val BouncyPopSpring = spring<Float>(
        dampingRatio = 0.56f,
        stiffness = 430f
    )

    val FluidSpring = spring<Float>(
        dampingRatio = 0.82f,
        stiffness = 360f
    )

    val FluidDpSpring = spring<Dp>(
        dampingRatio = 0.82f,
        stiffness = 360f
    )

    val FluidIntOffsetSpring = spring<IntOffset>(
        dampingRatio = 0.86f,
        stiffness = 380f
    )

    val FluidSizeSpring = spring<IntSize>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 380f
    )

    val SmoothTween = tween<Float>(
        durationMillis = 220,
        easing = FastOutSlowInEasing
    )

    val FastFadeTween = tween<Float>(
        durationMillis = 150,
        easing = FastOutSlowInEasing
    )
}

/**
 * Animates a GPU-only scale press effect tied to [interactionSource] driven by the active
 * style's [MotionTokens.pressSpring], with zero relayout cost.
 */
fun Modifier.premiumPressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.96f,
    enabled: Boolean = true
): Modifier = composed {
    val motion = LocalIsleDesign.current.motion
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (enabled && isPressed && !motion.reduceMotion) pressedScale else 1f,
        animationSpec = motion.pressSpring,
        label = "premium_press_scale"
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Reusable button press feedback modifier combining GPU-only scale and subtle tonal dip
 * driven by the active style's [MotionTokens].
 */
fun Modifier.motionButtonPress(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
    pressedScale: Float? = null
): Modifier = composed {
    val motion = LocalIsleDesign.current.motion
    val isPressed by interactionSource.collectIsPressedAsState()
    val targetScale = pressedScale ?: motion.buttonPressedScale
    val scale by animateFloatAsState(
        targetValue = if (enabled && isPressed && !motion.reduceMotion) targetScale else 1f,
        animationSpec = motion.pressSpring,
        label = "motion_button_press_scale"
    )
    val pressAlpha by animateFloatAsState(
        targetValue = if (enabled && isPressed && !motion.reduceMotion) 0.92f else 1f,
        animationSpec = motion.fastFloatTween,
        label = "motion_button_press_alpha"
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
        alpha = pressAlpha
    }
}

/**
 * Subtle GPU spring scale lift when an element is in its active/selected state.
 */
fun Modifier.premiumSelectionScale(
    selected: Boolean,
    selectedScale: Float = 1.04f
): Modifier = composed {
    val motion = LocalIsleDesign.current.motion
    val scale by animateFloatAsState(
        targetValue = if (selected && !motion.reduceMotion) selectedScale else 1f,
        animationSpec = motion.popSpring,
        label = "premium_selection_scale"
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Subtle staggered app-opening / section reveal using GPU-only [graphicsLayer] alpha + Y offset.
 * Renders immediately at full opacity when [MotionTokens.reduceMotion] is active.
 */
fun Modifier.motionStaggeredEntrance(
    index: Int,
    visible: Boolean,
    slideDistanceDp: Dp = 14.dp
): Modifier = composed {
    val motion = LocalIsleDesign.current.motion
    if (motion.reduceMotion) return@composed this

    val density = LocalDensity.current
    val slidePx = with(density) { slideDistanceDp.toPx() }
    val clampedIndex = index.coerceIn(0, 6)
    val delayMs = clampedIndex * motion.staggerStepMs

    val alphaValue by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(
            durationMillis = motion.mediumMs,
            delayMillis = if (visible) delayMs else 0,
            easing = motion.emphasizedDecel
        ),
        label = "motion_stagger_alpha_$clampedIndex"
    )
    val offsetY by animateFloatAsState(
        targetValue = if (visible) 0f else slidePx,
        animationSpec = tween(
            durationMillis = motion.slowMs,
            delayMillis = if (visible) delayMs else 0,
            easing = motion.emphasizedDecel
        ),
        label = "motion_stagger_y_$clampedIndex"
    )
    graphicsLayer {
        alpha = alphaValue
        translationY = offsetY
    }
}

/**
 * Drop-in tactile clickable modifier combining Material ripple, GPU spring press-scale,
 * and a crisp haptic tick while respecting [LocalIsleDesign.current.reduceMotion].
 */
fun Modifier.premiumClickable(
    enabled: Boolean = true,
    pressedScale: Float = 0.96f,
    hapticFeedback: Boolean = true,
    role: Role? = null,
    boundedRipple: Boolean = true,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    this
        .premiumPressScale(
            interactionSource = interactionSource,
            pressedScale = pressedScale,
            enabled = enabled
        )
        .clickable(
            interactionSource = interactionSource,
            indication = if (boundedRipple) ripple(bounded = true) else null,
            enabled = enabled,
            role = role,
            onClick = {
                if (hapticFeedback) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                onClick()
            }
        )
}

/**
 * Performs a subtle tactile tick for custom buttons/Surfaces that manage their own onClick.
 */
@Composable
fun rememberPremiumTick(): () -> Unit {
    val haptic = LocalHapticFeedback.current
    return remember(haptic) {
        { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    }
}

/**
 * Reusable expand/collapse content reveal container driven by [MotionTokens.expandEnter] and
 * [MotionTokens.collapseExit] so surrounding content adjusts smoothly without jumps.
 */
@Composable
fun MotionExpandableContainer(
    expanded: Boolean,
    modifier: Modifier = Modifier,
    label: String = "motion_expandable_container",
    content: @Composable ColumnScope.() -> Unit
) {
    val motion = LocalIsleDesign.current.motion
    AnimatedVisibility(
        visible = expanded,
        enter = motion.expandEnter(),
        exit = motion.collapseExit(),
        label = label,
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            content()
        }
    }
}

/**
 * Reusable Settings expandable card with coordinated chevron rotation via [updateTransition]
 * + GPU [graphicsLayer], tactile header press feedback, and smooth content reveal with no jump.
 */
@Composable
fun MotionExpandableCard(
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(LocalIsleDesign.current.cardCornerRadius),
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    border: BorderStroke? = null,
    header: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val motion = LocalIsleDesign.current.motion
    val cs = MaterialTheme.colorScheme
    val tick = rememberPremiumTick()
    val interactionSource = remember { MutableInteractionSource() }
    val transition = updateTransition(targetState = expanded, label = "motion_expandable_card")
    val chevronRotation by transition.animateFloat(
        transitionSpec = { motion.spatialFloatSpring },
        label = "motion_expandable_card_chevron"
    ) { isOpen -> if (isOpen) 180f else 0f }

    Surface(
        shape = shape,
        color = containerColor,
        border = border,
        tonalElevation = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = motion.spatialSizeSpring)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .premiumPressScale(interactionSource, pressedScale = motion.cardPressedScale)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = ripple(bounded = true),
                        role = Role.Button,
                        onClick = {
                            tick()
                            onToggle()
                        }
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    header()
                }
                Spacer(modifier = Modifier.width(10.dp))
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = cs.onSurfaceVariant,
                    modifier = Modifier
                        .size(22.dp)
                        .graphicsLayer { rotationZ = chevronRotation }
                )
            }
            MotionExpandableContainer(
                expanded = expanded,
                label = "motion_expandable_card_body"
            ) {
                content()
            }
        }
    }
}

/**
 * Reusable entrance wrapper for Compose [androidx.compose.ui.window.Dialog] surfaces.
 * Animates scale, gentle upward rise, and fade in the draw layer via [graphicsLayer].
 */
@Composable
fun MotionDialogSurface(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val motion = LocalIsleDesign.current.motion
    val density = LocalDensity.current
    val risePx = with(density) { 14.dp.toPx() }
    var entered by remember { mutableStateOf(motion.reduceMotion) }
    LaunchedEffect(Unit) {
        entered = true
    }

    val transition = updateTransition(targetState = entered, label = "motion_dialog_enter")
    val alpha by transition.animateFloat(
        transitionSpec = { motion.fastFloatTween },
        label = "motion_dialog_alpha"
    ) { if (it) 1f else 0f }
    val scale by transition.animateFloat(
        transitionSpec = { motion.spatialFloatSpring },
        label = "motion_dialog_scale"
    ) { if (it || motion.reduceMotion) 1f else 0.93f }
    val translationY by transition.animateFloat(
        transitionSpec = { motion.mediumFloatTween },
        label = "motion_dialog_y"
    ) { if (it || motion.reduceMotion) 0f else risePx }

    Box(
        modifier = modifier.graphicsLayer {
            this.alpha = alpha
            scaleX = scale
            scaleY = scale
            this.translationY = translationY
        }
    ) {
        content()
    }
}

/**
 * Reusable inner content wrapper for [androidx.compose.material3.ModalBottomSheet].
 * Pairs M3's native drag-to-dismiss sheet physics with a crisp GPU settle animation
 * and smooth dynamic height adaptation.
 */
@Composable
fun MotionSheetContent(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val motion = LocalIsleDesign.current.motion
    val density = LocalDensity.current
    val risePx = with(density) { 10.dp.toPx() }
    var entered by remember { mutableStateOf(motion.reduceMotion) }
    LaunchedEffect(Unit) {
        entered = true
    }

    val alpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = motion.fastFloatTween,
        label = "motion_sheet_alpha"
    )
    val offsetY by animateFloatAsState(
        targetValue = if (entered || motion.reduceMotion) 0f else risePx,
        animationSpec = motion.mediumFloatTween,
        label = "motion_sheet_offset_y"
    )

    Box(
        modifier = modifier
            .animateContentSize(animationSpec = motion.spatialSizeSpring)
            .graphicsLayer {
                this.alpha = alpha
                translationY = offsetY
            }
    ) {
        content()
    }
}

/**
 * Directional push/pop transition for subpages and horizontal section switches.
 * Delegates to [MotionTokens.screenPushPopTransform] when [motion] is provided, or preserves
 * the style-consistent default when called with only [forward] and [reduceMotion].
 */
fun premiumHorizontalSlideTransform(
    forward: Boolean,
    reduceMotion: Boolean,
    motion: MotionTokens? = null
): ContentTransform {
    if (motion != null) return motion.screenPushPopTransform(forward = forward)
    if (reduceMotion) {
        return ContentTransform(
            targetContentEnter = fadeIn(tween(1)),
            initialContentExit = fadeOut(tween(1)),
            sizeTransform = SizeTransform(clip = false)
        )
    }
    return if (forward) {
        ContentTransform(
            targetContentEnter = slideInHorizontally(animationSpec = PremiumMotion.FluidIntOffsetSpring) { it / 4 } +
                fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing)) +
                scaleIn(initialScale = 0.985f, animationSpec = tween(220, easing = FastOutSlowInEasing)),
            initialContentExit = slideOutHorizontally(animationSpec = PremiumMotion.FluidIntOffsetSpring) { -it / 6 } +
                fadeOut(animationSpec = tween(150, easing = FastOutSlowInEasing)) +
                scaleOut(targetScale = 0.985f, animationSpec = tween(150, easing = FastOutSlowInEasing)),
            sizeTransform = SizeTransform(clip = false)
        )
    } else {
        ContentTransform(
            targetContentEnter = slideInHorizontally(animationSpec = PremiumMotion.FluidIntOffsetSpring) { -it / 6 } +
                fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing)) +
                scaleIn(initialScale = 0.985f, animationSpec = tween(220, easing = FastOutSlowInEasing)),
            initialContentExit = slideOutHorizontally(animationSpec = PremiumMotion.FluidIntOffsetSpring) { it / 4 } +
                fadeOut(animationSpec = tween(150, easing = FastOutSlowInEasing)) +
                scaleOut(targetScale = 0.985f, animationSpec = tween(150, easing = FastOutSlowInEasing)),
            sizeTransform = SizeTransform(clip = false)
        )
    }
}

/**
 * Clean fade + gentle scale crossfade for view mode switches and chart/range panels.
 */
fun premiumFadeScaleTransform(
    reduceMotion: Boolean,
    motion: MotionTokens? = null
): ContentTransform {
    if (motion != null) return motion.fadeScaleTransform()
    if (reduceMotion) {
        return ContentTransform(
            targetContentEnter = fadeIn(tween(1)),
            initialContentExit = fadeOut(tween(1)),
            sizeTransform = SizeTransform(clip = false)
        )
    }
    return ContentTransform(
        targetContentEnter = fadeIn(animationSpec = tween(210, easing = FastOutSlowInEasing)) +
            scaleIn(initialScale = 0.975f, animationSpec = tween(210, easing = FastOutSlowInEasing)),
        initialContentExit = fadeOut(animationSpec = tween(140, easing = FastOutSlowInEasing)) +
            scaleOut(targetScale = 0.985f, animationSpec = tween(140, easing = FastOutSlowInEasing)),
        sizeTransform = SizeTransform(clip = false)
    )
}

/**
 * Subtle rolling vertical crossfade for changing dates, numbers, months, and quotes.
 */
fun premiumVerticalTickTransform(
    forward: Boolean = true,
    reduceMotion: Boolean,
    motion: MotionTokens? = null
): ContentTransform {
    if (motion != null) return motion.verticalTickTransform(forward = forward)
    if (reduceMotion) {
        return ContentTransform(
            targetContentEnter = fadeIn(tween(1)),
            initialContentExit = fadeOut(tween(1)),
            sizeTransform = SizeTransform(clip = false)
        )
    }
    val dir = if (forward) 1 else -1
    return ContentTransform(
        targetContentEnter = slideInVertically(animationSpec = tween(210, easing = FastOutSlowInEasing)) { dir * it / 3 } +
            fadeIn(animationSpec = tween(210, easing = FastOutSlowInEasing)),
        initialContentExit = slideOutVertically(animationSpec = tween(150, easing = FastOutSlowInEasing)) { -dir * it / 3 } +
            fadeOut(animationSpec = tween(150, easing = FastOutSlowInEasing)),
        sizeTransform = SizeTransform(clip = false)
    )
}
