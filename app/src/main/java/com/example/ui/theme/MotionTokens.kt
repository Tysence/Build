package com.example.ui.theme

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * Pure, unit-testable motion policy decisions shared across navigation, theme, and reduced motion.
 */
object MotionPolicy {
    /**
     * Reduced motion is active whenever either the in-app Reduce Motion preference is enabled
     * OR Android's global animator duration scale is set to 0 (e.g., "Remove animations" in
     * Accessibility or Developer Options).
     */
    fun resolveReducedMotion(
        appReduceMotion: Boolean,
        systemAnimatorDurationScale: Float
    ): Boolean = appReduceMotion || systemAnimatorDurationScale <= 0f

    /**
     * Directional sign for switching between indexed tabs or sibling subpages:
     * `+1` = forward (right-to-left push), `-1` = backward (left-to-right pop), `0` = same.
     */
    fun directionalStep(fromIndex: Int, toIndex: Int): Int = when {
        toIndex > fromIndex -> 1
        toIndex < fromIndex -> -1
        else -> 0
    }

    /**
     * App Lock must immediately hide protected content when locking (never crossfade or linger
     * sensitive content behind the lock gate).
     */
    fun shouldExitImmediatelyForLock(targetStage: Int, lockStage: Int = 0): Boolean =
        targetStage == lockStage

    /**
     * The 3D Island route sits over a persistent hardware SurfaceView; its NavHost route container
     * must never receive alpha, scale, or translation transforms.
     */
    fun isRouteContainerTransformAllowed(route: String?, islandRoute: String = "island"): Boolean =
        route != islandRoute
}

/**
 * Unified, style-aware motion tokens derived from Build's [DesignStyle] and effective
 * [reduceMotion] state. Every transition, spring, and duration in the app derives from here.
 */
@Immutable
data class MotionTokens(
    val style: DesignStyle,
    val reduceMotion: Boolean,
    // Durations (ms)
    val instantMs: Int,
    val fastMs: Int,
    val mediumMs: Int,
    val slowMs: Int,
    val themeColorMs: Int,
    val staggerStepMs: Int,
    // Tactile press scale targets
    val buttonPressedScale: Float,
    val cardPressedScale: Float,
    val iconPressedScale: Float,
    // Easings
    val standardEasing: Easing,
    val emphasizedDecel: Easing,
    val emphasizedAccel: Easing,
    // Springs & tweens
    val pressSpring: FiniteAnimationSpec<Float>,
    val popSpring: FiniteAnimationSpec<Float>,
    val spatialFloatSpring: FiniteAnimationSpec<Float>,
    val spatialDpSpring: FiniteAnimationSpec<Dp>,
    val spatialOffsetSpring: FiniteAnimationSpec<IntOffset>,
    val spatialSizeSpring: FiniteAnimationSpec<IntSize>,
    val colorSpec: FiniteAnimationSpec<Color>,
    val themeColorSpec: FiniteAnimationSpec<Color>,
    val fastFloatTween: FiniteAnimationSpec<Float>,
    val mediumFloatTween: FiniteAnimationSpec<Float>
) {
    /**
     * Directional NavHost tab enter transition (exact inverse of [tabExit]).
     */
    fun tabEnter(forward: Boolean): EnterTransition {
        if (reduceMotion) return fadeIn(tween(durationMillis = instantMs))
        val sign = if (forward) 1 else -1
        return slideInHorizontally(
            animationSpec = tween(durationMillis = mediumMs, easing = emphasizedDecel)
        ) { fullWidth -> sign * (fullWidth / 12) } +
            fadeIn(animationSpec = tween(durationMillis = mediumMs, easing = standardEasing)) +
            scaleIn(
                initialScale = 0.985f,
                animationSpec = tween(durationMillis = mediumMs, easing = emphasizedDecel)
            )
    }

    /**
     * Directional NavHost tab exit transition (exact inverse of [tabEnter]).
     */
    fun tabExit(forward: Boolean): ExitTransition {
        if (reduceMotion) return fadeOut(tween(durationMillis = instantMs))
        val sign = if (forward) -1 else 1
        return slideOutHorizontally(
            animationSpec = tween(durationMillis = fastMs, easing = emphasizedAccel)
        ) { fullWidth -> sign * (fullWidth / 16) } +
            fadeOut(animationSpec = tween(durationMillis = fastMs, easing = standardEasing)) +
            scaleOut(
                targetScale = 0.99f,
                animationSpec = tween(durationMillis = fastMs, easing = emphasizedAccel)
            )
    }

    /**
     * Directional push/pop ContentTransform for subpages and nested screens.
     * Passing `forward = false` produces the exact reverse motion for back navigation.
     */
    fun screenPushPopTransform(forward: Boolean): ContentTransform {
        if (reduceMotion) {
            return ContentTransform(
                targetContentEnter = fadeIn(tween(durationMillis = instantMs)),
                initialContentExit = fadeOut(tween(durationMillis = instantMs)),
                sizeTransform = SizeTransform(clip = false)
            )
        }
        val enterOffsetDivisor = 4
        val exitOffsetDivisor = 6
        val enter: EnterTransition = if (forward) {
            slideInHorizontally(animationSpec = spatialOffsetSpring) { it / enterOffsetDivisor } +
                fadeIn(animationSpec = tween(durationMillis = mediumMs, easing = emphasizedDecel)) +
                scaleIn(
                    initialScale = 0.982f,
                    animationSpec = tween(durationMillis = mediumMs, easing = emphasizedDecel)
                )
        } else {
            slideInHorizontally(animationSpec = spatialOffsetSpring) { -it / exitOffsetDivisor } +
                fadeIn(animationSpec = tween(durationMillis = mediumMs, easing = emphasizedDecel)) +
                scaleIn(
                    initialScale = 0.982f,
                    animationSpec = tween(durationMillis = mediumMs, easing = emphasizedDecel)
                )
        }
        val exit: ExitTransition = if (forward) {
            slideOutHorizontally(animationSpec = spatialOffsetSpring) { -it / exitOffsetDivisor } +
                fadeOut(animationSpec = tween(durationMillis = fastMs, easing = emphasizedAccel)) +
                scaleOut(
                    targetScale = 0.982f,
                    animationSpec = tween(durationMillis = fastMs, easing = emphasizedAccel)
                )
        } else {
            slideOutHorizontally(animationSpec = spatialOffsetSpring) { it / enterOffsetDivisor } +
                fadeOut(animationSpec = tween(durationMillis = fastMs, easing = emphasizedAccel)) +
                scaleOut(
                    targetScale = 0.982f,
                    animationSpec = tween(durationMillis = fastMs, easing = emphasizedAccel)
                )
        }
        return ContentTransform(
            targetContentEnter = enter,
            initialContentExit = exit,
            sizeTransform = SizeTransform(clip = false)
        )
    }

    /**
     * Active screen replacement inside a container (both outgoing and incoming animate and
     * reverse symmetrically when `forward = false`).
     */
    fun containerSwapTransform(forward: Boolean): ContentTransform =
        screenPushPopTransform(forward = forward)

    /**
     * Clean fade + gentle scale crossfade for chart/range/view-mode swaps.
     */
    fun fadeScaleTransform(): ContentTransform {
        if (reduceMotion) {
            return ContentTransform(
                targetContentEnter = fadeIn(tween(durationMillis = instantMs)),
                initialContentExit = fadeOut(tween(durationMillis = instantMs)),
                sizeTransform = SizeTransform(clip = false)
            )
        }
        return ContentTransform(
            targetContentEnter = fadeIn(animationSpec = tween(durationMillis = mediumMs, easing = emphasizedDecel)) +
                scaleIn(
                    initialScale = 0.975f,
                    animationSpec = tween(durationMillis = mediumMs, easing = emphasizedDecel)
                ),
            initialContentExit = fadeOut(animationSpec = tween(durationMillis = fastMs, easing = emphasizedAccel)) +
                scaleOut(
                    targetScale = 0.985f,
                    animationSpec = tween(durationMillis = fastMs, easing = emphasizedAccel)
                ),
            sizeTransform = SizeTransform(clip = false)
        )
    }

    /**
     * Rolling vertical crossfade for changing dates, counters, months, and quotes.
     */
    fun verticalTickTransform(forward: Boolean = true): ContentTransform {
        if (reduceMotion) {
            return ContentTransform(
                targetContentEnter = fadeIn(tween(durationMillis = instantMs)),
                initialContentExit = fadeOut(tween(durationMillis = instantMs)),
                sizeTransform = SizeTransform(clip = false)
            )
        }
        val dir = if (forward) 1 else -1
        return ContentTransform(
            targetContentEnter = slideInVertically(
                animationSpec = tween(durationMillis = mediumMs, easing = emphasizedDecel)
            ) { dir * it / 3 } +
                fadeIn(animationSpec = tween(durationMillis = mediumMs, easing = standardEasing)),
            initialContentExit = slideOutVertically(
                animationSpec = tween(durationMillis = fastMs, easing = emphasizedAccel)
            ) { -dir * it / 3 } +
                fadeOut(animationSpec = tween(durationMillis = fastMs, easing = standardEasing)),
            sizeTransform = SizeTransform(clip = false)
        )
    }

    /**
     * Expand transition for collapsible settings cards, inline drawers, and feedback banners.
     */
    fun expandEnter(): EnterTransition {
        if (reduceMotion) return fadeIn(tween(durationMillis = instantMs))
        return expandVertically(
            animationSpec = spatialSizeSpring,
            expandFrom = Alignment.Top
        ) + fadeIn(animationSpec = tween(durationMillis = mediumMs, easing = emphasizedDecel))
    }

    /**
     * Collapse transition paired symmetrically with [expandEnter].
     */
    fun collapseExit(): ExitTransition {
        if (reduceMotion) return fadeOut(tween(durationMillis = instantMs))
        return shrinkVertically(
            animationSpec = spatialSizeSpring,
            shrinkTowards = Alignment.Top
        ) + fadeOut(animationSpec = tween(durationMillis = fastMs, easing = emphasizedAccel))
    }
}

private val EmphasizedDecelerateEasing: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
private val EmphasizedAccelerateEasing: Easing = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)

/**
 * Builds the canonical [MotionTokens] for a given [DesignStyle] and effective [reduceMotion] flag.
 * Reuses and extends the style-specific spring physics originally defined in [designTokensFor].
 */
fun motionTokensFor(
    style: DesignStyle,
    reduceMotion: Boolean
): MotionTokens {
    if (reduceMotion) {
        return MotionTokens(
            style = style,
            reduceMotion = true,
            instantMs = 1,
            fastMs = 1,
            mediumMs = 1,
            slowMs = 1,
            themeColorMs = 1,
            staggerStepMs = 0,
            buttonPressedScale = 1f,
            cardPressedScale = 1f,
            iconPressedScale = 1f,
            standardEasing = FastOutSlowInEasing,
            emphasizedDecel = FastOutSlowInEasing,
            emphasizedAccel = FastOutSlowInEasing,
            pressSpring = snap(),
            popSpring = snap(),
            spatialFloatSpring = snap(),
            spatialDpSpring = snap(),
            spatialOffsetSpring = snap(),
            spatialSizeSpring = snap(),
            colorSpec = snap(),
            themeColorSpec = snap(),
            fastFloatTween = tween(durationMillis = 1),
            mediumFloatTween = tween(durationMillis = 1)
        )
    }

    return when (style) {
        DesignStyle.EXPRESS -> MotionTokens(
            style = style,
            reduceMotion = false,
            instantMs = 1,
            fastMs = 160,
            mediumMs = 260,
            slowMs = 360,
            themeColorMs = 300,
            staggerStepMs = 36,
            buttonPressedScale = 0.955f,
            cardPressedScale = 0.975f,
            iconPressedScale = 0.89f,
            standardEasing = FastOutSlowInEasing,
            emphasizedDecel = EmphasizedDecelerateEasing,
            emphasizedAccel = EmphasizedAccelerateEasing,
            pressSpring = spring(dampingRatio = 0.62f, stiffness = 560f),
            popSpring = spring(dampingRatio = 0.56f, stiffness = 430f),
            spatialFloatSpring = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 300f),
            spatialDpSpring = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 300f),
            spatialOffsetSpring = spring(dampingRatio = 0.82f, stiffness = 360f),
            spatialSizeSpring = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 360f),
            colorSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
            themeColorSpec = tween(durationMillis = 300, easing = EmphasizedDecelerateEasing),
            fastFloatTween = tween(durationMillis = 160, easing = FastOutSlowInEasing),
            mediumFloatTween = tween(durationMillis = 260, easing = EmphasizedDecelerateEasing)
        )

        DesignStyle.CLASSIC -> MotionTokens(
            style = style,
            reduceMotion = false,
            instantMs = 1,
            fastMs = 145,
            mediumMs = 220,
            slowMs = 310,
            themeColorMs = 260,
            staggerStepMs = 28,
            buttonPressedScale = 0.965f,
            cardPressedScale = 0.98f,
            iconPressedScale = 0.90f,
            standardEasing = FastOutSlowInEasing,
            emphasizedDecel = EmphasizedDecelerateEasing,
            emphasizedAccel = EmphasizedAccelerateEasing,
            pressSpring = spring(dampingRatio = 0.72f, stiffness = 600f),
            popSpring = spring(dampingRatio = 0.68f, stiffness = 460f),
            spatialFloatSpring = spring(dampingRatio = 0.85f, stiffness = 320f),
            spatialDpSpring = spring(dampingRatio = 0.85f, stiffness = 320f),
            spatialOffsetSpring = spring(dampingRatio = 0.88f, stiffness = 400f),
            spatialSizeSpring = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 400f),
            colorSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing),
            themeColorSpec = tween(durationMillis = 260, easing = EmphasizedDecelerateEasing),
            fastFloatTween = tween(durationMillis = 145, easing = FastOutSlowInEasing),
            mediumFloatTween = tween(durationMillis = 220, easing = EmphasizedDecelerateEasing)
        )

        DesignStyle.MINIMAL -> MotionTokens(
            style = style,
            reduceMotion = false,
            instantMs = 1,
            fastMs = 125,
            mediumMs = 180,
            slowMs = 250,
            themeColorMs = 220,
            staggerStepMs = 20,
            buttonPressedScale = 0.975f,
            cardPressedScale = 0.985f,
            iconPressedScale = 0.92f,
            standardEasing = FastOutSlowInEasing,
            emphasizedDecel = EmphasizedDecelerateEasing,
            emphasizedAccel = EmphasizedAccelerateEasing,
            pressSpring = spring(dampingRatio = 0.84f, stiffness = 680f),
            popSpring = spring(dampingRatio = 0.82f, stiffness = 520f),
            spatialFloatSpring = spring(dampingRatio = 0.88f, stiffness = 340f),
            spatialDpSpring = spring(dampingRatio = 0.88f, stiffness = 340f),
            spatialOffsetSpring = spring(dampingRatio = 0.94f, stiffness = 460f),
            spatialSizeSpring = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 460f),
            colorSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
            themeColorSpec = tween(durationMillis = 220, easing = EmphasizedDecelerateEasing),
            fastFloatTween = tween(durationMillis = 125, easing = FastOutSlowInEasing),
            mediumFloatTween = tween(durationMillis = 180, easing = EmphasizedDecelerateEasing)
        )
    }
}

/**
 * Observes Android's system [Settings.Global.ANIMATOR_DURATION_SCALE] and combines it with Build's
 * own [appReduceMotion] setting via [MotionPolicy.resolveReducedMotion].
 */
@Composable
fun rememberEffectiveReducedMotion(appReduceMotion: Boolean): Boolean {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var systemScale by remember(context) {
        mutableFloatStateOf(readSystemAnimatorScale(context))
    }

    DisposableEffect(context, lifecycleOwner) {
        val resolver = context.contentResolver
        val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        val contentObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                systemScale = readSystemAnimatorScale(context)
            }
        }
        runCatching {
            resolver.registerContentObserver(uri, false, contentObserver)
        }
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                systemScale = readSystemAnimatorScale(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        onDispose {
            runCatching { resolver.unregisterContentObserver(contentObserver) }
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
        }
    }

    return MotionPolicy.resolveReducedMotion(
        appReduceMotion = appReduceMotion,
        systemAnimatorDurationScale = systemScale
    )
}

private fun readSystemAnimatorScale(context: android.content.Context): Float =
    runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
    }.getOrDefault(1f)

/**
 * Returns `true` only while the hosting [Lifecycle] is at least [Lifecycle.State.RESUMED].
 * Used to pause infinite ambient animations whenever the app is paused or backgrounded.
 */
@Composable
fun rememberIsLifecycleResumed(): Boolean {
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
    return isResumed
}
