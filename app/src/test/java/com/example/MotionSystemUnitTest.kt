package com.example

import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import com.example.ui.theme.BackgroundStyle
import com.example.ui.theme.DesignStyle
import com.example.ui.theme.MotionPolicy
import com.example.ui.theme.designTokensFor
import com.example.ui.theme.motionTokensFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests verifying Build's unified motion policy and per-style token contracts:
 * - Reduced-motion resolution (in-app setting OR system animator_duration_scale <= 0f)
 * - Style-specific physics for Express, Classic, and Minimal
 * - Instant/snap specs under reduced motion
 * - Directional navigation sign calculation
 * - App Lock immediate-exit security invariant
 * - 3D Island SurfaceView container transform safety guard
 */
class MotionSystemUnitTest {

    @Test
    fun resolveReducedMotion_returnsTrueWhenAppReduceMotionEnabled() {
        assertTrue(MotionPolicy.resolveReducedMotion(appReduceMotion = true, systemAnimatorDurationScale = 1f))
        assertTrue(MotionPolicy.resolveReducedMotion(appReduceMotion = true, systemAnimatorDurationScale = 2f))
        assertTrue(MotionPolicy.resolveReducedMotion(appReduceMotion = true, systemAnimatorDurationScale = 0.5f))
    }

    @Test
    fun resolveReducedMotion_returnsTrueWhenSystemAnimatorScaleZeroOrNegative() {
        assertTrue(MotionPolicy.resolveReducedMotion(appReduceMotion = false, systemAnimatorDurationScale = 0f))
        assertTrue(MotionPolicy.resolveReducedMotion(appReduceMotion = false, systemAnimatorDurationScale = -1f))
    }

    @Test
    fun resolveReducedMotion_returnsFalseOnlyWhenAppAllowsAndSystemScalePositive() {
        assertFalse(MotionPolicy.resolveReducedMotion(appReduceMotion = false, systemAnimatorDurationScale = 1f))
        assertFalse(MotionPolicy.resolveReducedMotion(appReduceMotion = false, systemAnimatorDurationScale = 0.5f))
        assertFalse(MotionPolicy.resolveReducedMotion(appReduceMotion = false, systemAnimatorDurationScale = 1.5f))
    }

    @Test
    fun motionTokensFor_normalMode_preservesDistinctPerStylePacingAndPhysics() {
        val express = motionTokensFor(DesignStyle.EXPRESS, reduceMotion = false)
        val classic = motionTokensFor(DesignStyle.CLASSIC, reduceMotion = false)
        val minimal = motionTokensFor(DesignStyle.MINIMAL, reduceMotion = false)

        // All active styles have reduceMotion = false and ordered durations (Express > Classic > Minimal)
        assertFalse(express.reduceMotion)
        assertFalse(classic.reduceMotion)
        assertFalse(minimal.reduceMotion)

        assertTrue(express.mediumMs > classic.mediumMs)
        assertTrue(classic.mediumMs > minimal.mediumMs)
        assertTrue(express.themeColorMs > classic.themeColorMs)
        assertTrue(classic.themeColorMs > minimal.themeColorMs)
        assertTrue(express.staggerStepMs > classic.staggerStepMs)
        assertTrue(classic.staggerStepMs > minimal.staggerStepMs)

        // Press scales are subtle and style-differentiated (Minimal most restrained, Express most tactile)
        assertTrue(express.buttonPressedScale < classic.buttonPressedScale)
        assertTrue(classic.buttonPressedScale < minimal.buttonPressedScale)
        assertTrue(minimal.buttonPressedScale < 1f)

        // Normal mode uses real springs and tweens (never SnapSpec)
        listOf(express, classic, minimal).forEach { tokens ->
            assertTrue(tokens.pressSpring is SpringSpec)
            assertTrue(tokens.popSpring is SpringSpec)
            assertTrue(tokens.spatialFloatSpring is SpringSpec)
            assertTrue(tokens.spatialDpSpring is SpringSpec)
            assertTrue(tokens.spatialOffsetSpring is SpringSpec)
            assertTrue(tokens.spatialSizeSpring is SpringSpec)
            assertTrue(tokens.colorSpec is TweenSpec)
            assertTrue(tokens.themeColorSpec is TweenSpec)
        }
    }

    @Test
    fun motionTokensFor_reducedMotion_usesSnapAndMinimalDurationsForAllStyles() {
        DesignStyle.entries.forEach { style ->
            val reduced = motionTokensFor(style, reduceMotion = true)
            assertTrue("Expected reduceMotion=true for $style", reduced.reduceMotion)
            assertEquals(1, reduced.instantMs)
            assertEquals(1, reduced.fastMs)
            assertEquals(1, reduced.mediumMs)
            assertEquals(1, reduced.slowMs)
            assertEquals(1, reduced.themeColorMs)
            assertEquals(0, reduced.staggerStepMs)
            assertEquals(1f, reduced.buttonPressedScale, 0.0001f)
            assertEquals(1f, reduced.cardPressedScale, 0.0001f)
            assertEquals(1f, reduced.iconPressedScale, 0.0001f)

            assertTrue(reduced.pressSpring is SnapSpec)
            assertTrue(reduced.popSpring is SnapSpec)
            assertTrue(reduced.spatialFloatSpring is SnapSpec)
            assertTrue(reduced.spatialDpSpring is SnapSpec)
            assertTrue(reduced.spatialOffsetSpring is SnapSpec)
            assertTrue(reduced.spatialSizeSpring is SnapSpec)
            assertTrue(reduced.colorSpec is SnapSpec)
            assertTrue(reduced.themeColorSpec is SnapSpec)
        }
    }

    @Test
    fun designTokensFor_derivesLegacyMotionFieldsFromUnifiedMotionTokens() {
        val defaultBg = BackgroundStyle.entries.first()
        DesignStyle.entries.forEach { style ->
            val normal = designTokensFor(
                style = style,
                backgroundStyle = defaultBg,
                isDark = true,
                reduceMotion = false
            )
            assertEquals(normal.motion.mediumMs, normal.transitionDurationMs)
            assertEquals(normal.motion.spatialFloatSpring, normal.floatSpring)
            assertEquals(normal.motion.spatialDpSpring, normal.dpSpring)

            val reduced = designTokensFor(
                style = style,
                backgroundStyle = defaultBg,
                isDark = true,
                reduceMotion = true
            )
            assertTrue(reduced.motion.reduceMotion)
            assertEquals(0, reduced.transitionDurationMs)
        }
    }

    @Test
    fun directionalStep_computesSymmetricForwardBackwardAndZeroSigns() {
        assertEquals(1, MotionPolicy.directionalStep(fromIndex = 0, toIndex = 2))
        assertEquals(1, MotionPolicy.directionalStep(fromIndex = 1, toIndex = 4))
        assertEquals(-1, MotionPolicy.directionalStep(fromIndex = 3, toIndex = 1))
        assertEquals(-1, MotionPolicy.directionalStep(fromIndex = 4, toIndex = 0))
        assertEquals(0, MotionPolicy.directionalStep(fromIndex = 2, toIndex = 2))
    }

    @Test
    fun shouldExitImmediatelyForLock_onlyTrueForLockStage() {
        assertTrue(MotionPolicy.shouldExitImmediatelyForLock(targetStage = 0))
        assertFalse(MotionPolicy.shouldExitImmediatelyForLock(targetStage = 1))
        assertFalse(MotionPolicy.shouldExitImmediatelyForLock(targetStage = 2))
        assertFalse(MotionPolicy.shouldExitImmediatelyForLock(targetStage = 3))
    }

    @Test
    fun isRouteContainerTransformAllowed_forbidsIsland3DSurfaceRoute() {
        assertFalse(MotionPolicy.isRouteContainerTransformAllowed("island"))
        assertTrue(MotionPolicy.isRouteContainerTransformAllowed("trend"))
        assertTrue(MotionPolicy.isRouteContainerTransformAllowed("plan"))
        assertTrue(MotionPolicy.isRouteContainerTransformAllowed("stats"))
        assertTrue(MotionPolicy.isRouteContainerTransformAllowed("settings"))
        assertTrue(MotionPolicy.isRouteContainerTransformAllowed(null))
    }
}
