package com.example

import com.example.data.local.IslePrefsState
import com.example.ui.island.voxel.GlFailureCategory
import com.example.ui.island.voxel.IslandFallbackReason
import com.example.ui.island.voxel.IslandGlLifecycleState
import com.example.ui.island.voxel.IslandHostFailureState
import com.example.ui.island.voxel.IslandLaunchDiagnostic
import com.example.ui.island.voxel.IslandRenderWatchdog
import com.example.ui.island.voxel.IslandRendererSelector
import com.example.ui.island.voxel.RecoveryAction
import com.example.ui.island.voxel.SelectedIslandRenderer
import com.example.ui.island.voxel.WatchdogVerdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests covering the Island 3D renderer reliability invariants:
 * - H1: Recoverable EGL context loss / recreation never latches permanent 2D fallback.
 * - H2: Failure state separates recoverable vs fatal and resets only on genuinely new host generation.
 * - H4: Renderer selection reads ONLY persisted High Graphics preference + OpenGL ES 3 support,
 *       independent of unrelated Ambient Particles or Reduce Motion settings.
 * - H5: Progress-based watchdog pauses during EGL init & context restore and tracks actual frames drawn.
 * - Multi-launch reliability: 5+ consecutive launch cycles always select 3D and reach ACTIVE_RENDERING.
 */
class IslandRendererReliabilityUnitTest {

    // --- H4: Renderer selection from persisted High Graphics preference ---

    @Test
    fun selector_highGraphicsOnAndEs3Supported_selectsKool3d() {
        assertEquals(
            SelectedIslandRenderer.KOOL_3D,
            IslandRendererSelector.select(highGraphicIslandEnabled = true, supportsOpenGlEs3 = true)
        )
        assertEquals(
            IslandFallbackReason.NONE,
            IslandRendererSelector.fallbackReasonForSelection(
                highGraphicIslandEnabled = true,
                supportsOpenGlEs3 = true
            )
        )
    }

    @Test
    fun selector_highGraphicsOff_selectsSprite2dWithPrefOffReason() {
        assertEquals(
            SelectedIslandRenderer.SPRITE_2D,
            IslandRendererSelector.select(highGraphicIslandEnabled = false, supportsOpenGlEs3 = true)
        )
        assertEquals(
            IslandFallbackReason.PREF_HIGH_GRAPHICS_OFF,
            IslandRendererSelector.fallbackReasonForSelection(
                highGraphicIslandEnabled = false,
                supportsOpenGlEs3 = true
            )
        )
    }

    @Test
    fun selector_highGraphicsOnWithoutEs3_selectsSprite2dWithUnsupportedReason() {
        assertEquals(
            SelectedIslandRenderer.SPRITE_2D,
            IslandRendererSelector.select(highGraphicIslandEnabled = true, supportsOpenGlEs3 = false)
        )
        assertEquals(
            IslandFallbackReason.UNSUPPORTED_OPENGL_ES3,
            IslandRendererSelector.fallbackReasonForSelection(
                highGraphicIslandEnabled = true,
                supportsOpenGlEs3 = false
            )
        )
    }

    @Test
    fun prefsState_highGraphicIslandDecoupledFromAmbientParticles() {
        val prefs = IslePrefsState(
            ambientParticlesEnabled = false,
            highGraphicIslandEnabled = true
        )
        assertFalse(prefs.ambientParticlesEnabled)
        assertTrue(prefs.highGraphicIslandEnabled)
        assertEquals(
            SelectedIslandRenderer.KOOL_3D,
            IslandRendererSelector.select(
                highGraphicIslandEnabled = prefs.highGraphicIslandEnabled,
                supportsOpenGlEs3 = true
            )
        )
    }

    // --- H1 & H2: Failure-state transitions & recoverable EGL context loss ---

    @Test
    fun contextLoss_triggersRecoverableRebuildAndNeverLatchesFatalFallback() {
        var state = IslandHostFailureState().startFreshGeneration(nextGenerationId = 1L)
        state = state.onEglSurfaceReady().onFrameRendered(timestampMs = 1_000L)
        assertEquals(IslandGlLifecycleState.ACTIVE_RENDERING, state.lifecycleState)
        assertFalse(state.shouldUseEmergency2dFallback)

        // Simulate EGL context recreation after background reclaim
        val (recovering, action) = state.onEvent(
            GlFailureCategory.RECOVERABLE_CONTEXT_LOST,
            "EGL context recreated"
        )
        assertEquals(RecoveryAction.RECREATE_HOST, action)
        assertEquals(IslandGlLifecycleState.RESTORING_CONTEXT, recovering.lifecycleState)
        assertFalse(recovering.shouldUseEmergency2dFallback)
        assertEquals(IslandFallbackReason.NONE, recovering.fallbackReason)
        assertEquals(1, recovering.consecutiveRecoveryAttempts)

        // Rebuild host on new generation and render first frame -> healthy again, counter resets
        val rebuilt = recovering.beginRecoveryGeneration(nextGenerationId = 2L)
            .onEglSurfaceReady()
            .onFrameRendered(timestampMs = 2_500L)
        assertEquals(IslandGlLifecycleState.ACTIVE_RENDERING, rebuilt.lifecycleState)
        assertFalse(rebuilt.shouldUseEmergency2dFallback)
        assertEquals(0, rebuilt.consecutiveRecoveryAttempts)
        assertEquals(2_500L, rebuilt.firstFrameTimestampMs)
    }

    @Test
    fun surfaceDetachedOnActivityClose_retiresCleanlyWithoutFatalFallback() {
        val active = IslandHostFailureState()
            .startFreshGeneration(1L)
            .onEglSurfaceReady()
            .onFrameRendered(500L)

        val (detached, action) = active.onEvent(
            GlFailureCategory.RECOVERABLE_SURFACE_DETACHED,
            "Activity destroyed"
        )
        assertEquals(RecoveryAction.RETIRE_UNTIL_NEXT_ATTACH, action)
        assertEquals(IslandGlLifecycleState.IDLE, detached.lifecycleState)
        assertFalse(detached.shouldUseEmergency2dFallback)
        assertEquals(IslandFallbackReason.NONE, detached.fallbackReason)
    }

    @Test
    fun consecutiveLaunches_fiveCyclesAlwaysStartAndReachActiveRendering() {
        var state = IslandHostFailureState()
        for (launch in 1L..5L) {
            // Selection always selects 3D while High Graphics is ON
            assertEquals(
                SelectedIslandRenderer.KOOL_3D,
                IslandRendererSelector.select(highGraphicIslandEnabled = true, supportsOpenGlEs3 = true)
            )
            // Fresh host generation on launch
            state = state.startFreshGeneration(nextGenerationId = launch)
            assertEquals(IslandGlLifecycleState.INITIALIZING_EGL, state.lifecycleState)
            assertFalse(state.shouldUseEmergency2dFallback)
            assertNull(state.firstFrameTimestampMs)

            // EGL initializes and renders frames
            state = state.onEglSurfaceReady()
            assertEquals("SUCCESS", state.eglInitResult)
            state = state.onFrameRendered(timestampMs = launch * 10_000L)
            assertEquals(IslandGlLifecycleState.ACTIVE_RENDERING, state.lifecycleState)
            assertNotNull(state.firstFrameTimestampMs)
            assertEquals(IslandFallbackReason.NONE, state.fallbackReason)

            // App closed -> Activity destroyed -> clean detach (not fatal)
            val (afterClose, closeAction) = state.onEvent(
                GlFailureCategory.RECOVERABLE_SURFACE_DETACHED,
                "App closed on launch $launch"
            )
            assertEquals(RecoveryAction.RETIRE_UNTIL_NEXT_ATTACH, closeAction)
            assertFalse(afterClose.shouldUseEmergency2dFallback)
            state = afterClose
        }
    }

    @Test
    fun fatalGlError_entersEmergencyFallbackForGeneration_andResetsOnlyOnNewHostGeneration() {
        val gen1 = IslandHostFailureState().startFreshGeneration(1L)
        val (failed, action) = gen1.onEvent(
            GlFailureCategory.FATAL_DRIVER_OR_INIT,
            "Shader compile failed"
        )
        assertEquals(RecoveryAction.ENTER_FATAL_FALLBACK, action)
        assertTrue(failed.shouldUseEmergency2dFallback)
        assertEquals(IslandFallbackReason.FATAL_GL_ERROR, failed.fallbackReason)

        // Calling onEglSurfaceReady / onFrameRendered on the dead generation does NOT clear fatal state
        assertTrue(failed.onEglSurfaceReady().shouldUseEmergency2dFallback)
        assertTrue(failed.onFrameRendered(9_999L).shouldUseEmergency2dFallback)

        // Creating a genuinely new host generation (e.g. next launch or High Graphics OFF -> ON) resets cleanly
        val gen2 = failed.startFreshGeneration(2L)
        assertFalse(gen2.shouldUseEmergency2dFallback)
        assertEquals(IslandGlLifecycleState.INITIALIZING_EGL, gen2.lifecycleState)
        assertEquals(IslandFallbackReason.NONE, gen2.fallbackReason)
        assertEquals(0, gen2.consecutiveRecoveryAttempts)
    }

    @Test
    fun infiniteContextLossLoop_exhaustsRecoveryBudgetAndEntersFallbackSafely() {
        var state = IslandHostFailureState(maxRecoveryAttempts = 3).startFreshGeneration(1L)
        for (attempt in 1..3) {
            val (next, action) = state.onEvent(GlFailureCategory.RECOVERABLE_CONTEXT_LOST, "loop $attempt")
            assertEquals(RecoveryAction.RECREATE_HOST, action)
            assertFalse(next.shouldUseEmergency2dFallback)
            state = next.beginRecoveryGeneration(attempt.toLong() + 1L)
        }
        val (exhausted, finalAction) = state.onEvent(GlFailureCategory.RECOVERABLE_CONTEXT_LOST, "loop 4")
        assertEquals(RecoveryAction.ENTER_FATAL_FALLBACK, finalAction)
        assertTrue(exhausted.shouldUseEmergency2dFallback)
        assertEquals(IslandFallbackReason.RECOVERY_BUDGET_EXHAUSTED, exhausted.fallbackReason)
    }

    // --- H5: Progress-based rendering watchdog ---

    @Test
    fun watchdog_pausesWhileHiddenOrRestoringContext() {
        val watchdog = IslandRenderWatchdog(eglInitGraceMs = 4_000L, activeRenderStallMs = 2_000L)

        // Hidden for 20 seconds: must stay PAUSED, never stall
        repeat(40) {
            assertEquals(
                WatchdogVerdict.PAUSED,
                watchdog.evaluateTick(
                    deltaMs = 500L,
                    isVisibleAndResumed = false,
                    isSurfaceReady = false,
                    isRestoringContext = false,
                    currentFrameCount = 0L
                )
            )
        }

        // Restoring context for 20 seconds: must stay PAUSED, never stall
        repeat(40) {
            assertEquals(
                WatchdogVerdict.PAUSED,
                watchdog.evaluateTick(
                    deltaMs = 500L,
                    isVisibleAndResumed = true,
                    isSurfaceReady = false,
                    isRestoringContext = true,
                    currentFrameCount = 0L
                )
            )
        }
    }

    @Test
    fun watchdog_extendsGraceDuringEglInitAndResetsOnceFramesAdvance() {
        val watchdog = IslandRenderWatchdog(eglInitGraceMs = 12_000L, activeRenderStallMs = 6_500L)

        // 8 seconds waiting for slow cold EGL init (longer than old 5.5s timeout!) must NOT stall
        repeat(16) {
            assertEquals(
                WatchdogVerdict.WAITING_FOR_EGL_INIT,
                watchdog.evaluateTick(
                    deltaMs = 500L,
                    isVisibleAndResumed = true,
                    isSurfaceReady = false,
                    isRestoringContext = false,
                    currentFrameCount = 0L
                )
            )
        }

        // Surface becomes ready and first frame renders -> HEALTHY_PROGRESS
        assertEquals(
            WatchdogVerdict.HEALTHY_PROGRESS,
            watchdog.evaluateTick(
                deltaMs = 500L,
                isVisibleAndResumed = true,
                isSurfaceReady = true,
                isRestoringContext = false,
                currentFrameCount = 1L
            )
        )

        // Reduce motion idle with >=1 frame drawn -> HEALTHY_IDLE forever
        repeat(30) {
            assertEquals(
                WatchdogVerdict.HEALTHY_IDLE,
                watchdog.evaluateTick(
                    deltaMs = 500L,
                    isVisibleAndResumed = true,
                    isSurfaceReady = true,
                    isRestoringContext = false,
                    currentFrameCount = 1L,
                    expectContinuousFrames = false
                )
            )
        }
    }

    @Test
    fun watchdog_triggersStallOnlyAfterSustainedZeroProgressPostInit_andAttemptsRecoveryFirst() {
        val watchdog = IslandRenderWatchdog(eglInitGraceMs = 12_000L, activeRenderStallMs = 2_000L)
        watchdog.reset(0L)

        // 1500ms after surface ready with 0 frames -> still waiting
        repeat(3) {
            assertEquals(
                WatchdogVerdict.WAITING_FOR_FRAME,
                watchdog.evaluateTick(
                    deltaMs = 500L,
                    isVisibleAndResumed = true,
                    isSurfaceReady = true,
                    isRestoringContext = false,
                    currentFrameCount = 0L,
                    expectContinuousFrames = true
                )
            )
        }

        // At 2000ms with 0 frames -> STALLED_NO_PROGRESS
        assertEquals(
            WatchdogVerdict.STALLED_NO_PROGRESS,
            watchdog.evaluateTick(
                deltaMs = 500L,
                isVisibleAndResumed = true,
                isSurfaceReady = true,
                isRestoringContext = false,
                currentFrameCount = 0L,
                expectContinuousFrames = true
            )
        )

        // First stall feeds into state machine -> recoverable host rebuild (NOT immediate fatal fallback)
        val state = IslandHostFailureState(maxRecoveryAttempts = 2).startFreshGeneration(1L)
        val (recovering, action) = state.onEvent(
            GlFailureCategory.RECOVERABLE_RENDER_STALL,
            "Zero frame progress"
        )
        assertEquals(RecoveryAction.RECREATE_HOST, action)
        assertFalse(recovering.shouldUseEmergency2dFallback)
    }

    @Test
    fun diagnosticFormat_containsRequiredTelemetryFields() {
        val diag = IslandLaunchDiagnostic(
            launchNumber = 3L,
            hostGenerationId = 4L,
            selectedRenderer = SelectedIslandRenderer.KOOL_3D,
            highGraphicPref = true,
            supportsOpenGlEs3 = true,
            lifecycleState = IslandGlLifecycleState.ACTIVE_RENDERING,
            eglInitResult = "SUCCESS",
            firstFrameTimestampMs = 42_150L,
            firstFrameLatencyMs = 185L,
            fallbackReason = IslandFallbackReason.NONE
        )
        val line = diag.formatLogLine("FIRST_FRAME_DRAWN")
        assertTrue(line.contains("renderer=KOOL_3D"))
        assertTrue(line.contains("eglInit=SUCCESS"))
        assertTrue(line.contains("firstFrameTsMs=42150"))
        assertTrue(line.contains("fallback=NONE"))
    }
}
