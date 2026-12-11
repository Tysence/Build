package com.example.ui.island.voxel

/**
 * High-level renderer choice derived purely from user preference and hardware capability.
 *
 * Intentionally distinct from [IslandGlLifecycleState]: High Graphics ON + OpenGL ES 3 support
 * always *selects* [KOOL_3D], whereas initialization progress, context recovery, and emergency
 * runtime fallback are tracked independently by [IslandGlLifecycleState].
 */
enum class SelectedIslandRenderer {
    KOOL_3D,
    SPRITE_2D
}

/**
 * Runtime lifecycle state of the 3D Kool renderer host.
 */
enum class IslandGlLifecycleState {
    /** Host has not been attached / started yet. */
    IDLE,
    /** GLSurfaceView is mounted and awaiting EGL context + surface readiness. */
    INITIALIZING_EGL,
    /** Recoverable EGL context loss or Activity recreation triggered a clean host rebuild. */
    RESTORING_CONTEXT,
    /** EGL surface is ready and at least one 3D frame has been drawn on the current context. */
    ACTIVE_RENDERING,
    /** Unrecoverable GPU/driver error forced emergency 2D fallback for this host generation. */
    FATAL_FALLBACK
}

/**
 * Classifies GL/lifecycle events so recoverable Android surface/context events can NEVER
 * poison process-wide state into permanent 2D fallback.
 */
enum class GlFailureCategory {
    /** EGLContext was recreated after window detach, relaunch, or background GPU reclaim. */
    RECOVERABLE_CONTEXT_LOST,
    /** Surface detached because Activity/container left composition; next launch creates a fresh host. */
    RECOVERABLE_SURFACE_DETACHED,
    /** Renderer made zero frame progress after EGL init completed; try a clean rebuild first. */
    RECOVERABLE_RENDER_STALL,
    /** Device lacks OpenGL ES 3 support. */
    FATAL_UNSUPPORTED_ES3,
    /** Unrecoverable EGL config, shader compilation, or GL draw error on a fresh context. */
    FATAL_DRIVER_OR_INIT
}

/**
 * Machine-readable fallback reason recorded in structured launch telemetry.
 */
enum class IslandFallbackReason {
    NONE,
    PREF_HIGH_GRAPHICS_OFF,
    UNSUPPORTED_OPENGL_ES3,
    FATAL_GL_ERROR,
    RECOVERY_BUDGET_EXHAUSTED,
    WATCHDOG_STALL_AFTER_RECOVERY
}

/**
 * Pure renderer selection policy (H4): reads ONLY the persisted High Graphics preference
 * and device OpenGL ES 3 capability. Unrelated settings (such as Ambient Particles or Reduce Motion)
 * never influence renderer selection.
 */
object IslandRendererSelector {
    fun select(
        highGraphicIslandEnabled: Boolean,
        supportsOpenGlEs3: Boolean
    ): SelectedIslandRenderer = when {
        !highGraphicIslandEnabled -> SelectedIslandRenderer.SPRITE_2D
        !supportsOpenGlEs3 -> SelectedIslandRenderer.SPRITE_2D
        else -> SelectedIslandRenderer.KOOL_3D
    }

    fun fallbackReasonForSelection(
        highGraphicIslandEnabled: Boolean,
        supportsOpenGlEs3: Boolean
    ): IslandFallbackReason = when {
        !highGraphicIslandEnabled -> IslandFallbackReason.PREF_HIGH_GRAPHICS_OFF
        !supportsOpenGlEs3 -> IslandFallbackReason.UNSUPPORTED_OPENGL_ES3
        else -> IslandFallbackReason.NONE
    }
}

/**
 * Immutable snapshot of a single host generation's failure & recovery state (H1, H2).
 *
 * Failure state is scoped to a host [generationId] and resets cleanly whenever a genuinely
 * new host instance is created (for example, on Activity relaunch or context-loss rebuild).
 */
data class IslandHostFailureState(
    val generationId: Long = 0L,
    val lifecycleState: IslandGlLifecycleState = IslandGlLifecycleState.IDLE,
    val consecutiveRecoveryAttempts: Int = 0,
    val maxRecoveryAttempts: Int = DEFAULT_MAX_RECOVERY_ATTEMPTS,
    val fallbackReason: IslandFallbackReason = IslandFallbackReason.NONE,
    val lastDiagnosticMessage: String? = null,
    val eglInitResult: String = "PENDING",
    val firstFrameTimestampMs: Long? = null
) {
    val shouldUseEmergency2dFallback: Boolean
        get() = lifecycleState == IslandGlLifecycleState.FATAL_FALLBACK

    val isReadyAndRendering: Boolean
        get() = lifecycleState == IslandGlLifecycleState.ACTIVE_RENDERING

    val isInitializingOrRestoring: Boolean
        get() = lifecycleState == IslandGlLifecycleState.INITIALIZING_EGL ||
            lifecycleState == IslandGlLifecycleState.RESTORING_CONTEXT

    /**
     * Begins a genuinely new host generation (e.g. fresh launch or user re-enabling High Graphics).
     * Resets fatal fallback and recovery counters so a previous fatal error cannot poison later launches.
     */
    fun startFreshGeneration(nextGenerationId: Long): IslandHostFailureState =
        IslandHostFailureState(
            generationId = nextGenerationId,
            lifecycleState = IslandGlLifecycleState.INITIALIZING_EGL,
            consecutiveRecoveryAttempts = 0,
            maxRecoveryAttempts = maxRecoveryAttempts,
            fallbackReason = IslandFallbackReason.NONE,
            lastDiagnosticMessage = null,
            eglInitResult = "PENDING",
            firstFrameTimestampMs = null
        )

    /**
     * Marks EGL surface creation/sizing complete; renderer is initialized and awaiting frames.
     */
    fun onEglSurfaceReady(): IslandHostFailureState {
        if (lifecycleState == IslandGlLifecycleState.FATAL_FALLBACK) return this
        return copy(
            lifecycleState = if (firstFrameTimestampMs != null) {
                IslandGlLifecycleState.ACTIVE_RENDERING
            } else {
                IslandGlLifecycleState.INITIALIZING_EGL
            },
            eglInitResult = "SUCCESS"
        )
    }

    /**
     * Records a completed 3D frame on the active EGL context.
     * Clears any accumulated recovery attempt count because the new context is demonstrably healthy.
     */
    fun onFrameRendered(timestampMs: Long): IslandHostFailureState {
        if (lifecycleState == IslandGlLifecycleState.FATAL_FALLBACK) return this
        return copy(
            lifecycleState = IslandGlLifecycleState.ACTIVE_RENDERING,
            consecutiveRecoveryAttempts = 0,
            fallbackReason = IslandFallbackReason.NONE,
            eglInitResult = "SUCCESS",
            firstFrameTimestampMs = firstFrameTimestampMs ?: timestampMs
        )
    }

    /**
     * Transitions state for a GL/lifecycle event.
     *
     * Recoverable events (context lost, surface detached, initial render stall) NEVER latch
     * [IslandGlLifecycleState.FATAL_FALLBACK] while recovery budget remains; they transition
     * to [IslandGlLifecycleState.RESTORING_CONTEXT] (or [IslandGlLifecycleState.IDLE] on detach)
     * so the host controller rebuilds a clean KoolContext on the new EGL context.
     */
    fun onEvent(
        category: GlFailureCategory,
        detail: String? = null
    ): Pair<IslandHostFailureState, RecoveryAction> {
        return when (category) {
            GlFailureCategory.RECOVERABLE_SURFACE_DETACHED -> {
                copy(
                    lifecycleState = IslandGlLifecycleState.IDLE,
                    lastDiagnosticMessage = detail,
                    eglInitResult = "DETACHED"
                ) to RecoveryAction.RETIRE_UNTIL_NEXT_ATTACH
            }

            GlFailureCategory.RECOVERABLE_CONTEXT_LOST -> {
                val nextAttempts = consecutiveRecoveryAttempts + 1
                if (nextAttempts <= maxRecoveryAttempts) {
                    copy(
                        lifecycleState = IslandGlLifecycleState.RESTORING_CONTEXT,
                        consecutiveRecoveryAttempts = nextAttempts,
                        fallbackReason = IslandFallbackReason.NONE,
                        lastDiagnosticMessage = detail,
                        eglInitResult = "CONTEXT_RECREATED_RECOVERING"
                    ) to RecoveryAction.RECREATE_HOST
                } else {
                    copy(
                        lifecycleState = IslandGlLifecycleState.FATAL_FALLBACK,
                        consecutiveRecoveryAttempts = nextAttempts,
                        fallbackReason = IslandFallbackReason.RECOVERY_BUDGET_EXHAUSTED,
                        lastDiagnosticMessage = detail,
                        eglInitResult = "FAILED_CONTEXT_RECOVERY_LOOP"
                    ) to RecoveryAction.ENTER_FATAL_FALLBACK
                }
            }

            GlFailureCategory.RECOVERABLE_RENDER_STALL -> {
                val nextAttempts = consecutiveRecoveryAttempts + 1
                if (nextAttempts <= maxRecoveryAttempts) {
                    copy(
                        lifecycleState = IslandGlLifecycleState.RESTORING_CONTEXT,
                        consecutiveRecoveryAttempts = nextAttempts,
                        fallbackReason = IslandFallbackReason.NONE,
                        lastDiagnosticMessage = detail,
                        eglInitResult = "STALL_RECOVERING"
                    ) to RecoveryAction.RECREATE_HOST
                } else {
                    copy(
                        lifecycleState = IslandGlLifecycleState.FATAL_FALLBACK,
                        consecutiveRecoveryAttempts = nextAttempts,
                        fallbackReason = IslandFallbackReason.WATCHDOG_STALL_AFTER_RECOVERY,
                        lastDiagnosticMessage = detail,
                        eglInitResult = "FAILED_WATCHDOG_STALL"
                    ) to RecoveryAction.ENTER_FATAL_FALLBACK
                }
            }

            GlFailureCategory.FATAL_UNSUPPORTED_ES3 -> {
                copy(
                    lifecycleState = IslandGlLifecycleState.FATAL_FALLBACK,
                    fallbackReason = IslandFallbackReason.UNSUPPORTED_OPENGL_ES3,
                    lastDiagnosticMessage = detail,
                    eglInitResult = "UNSUPPORTED_ES3"
                ) to RecoveryAction.ENTER_FATAL_FALLBACK
            }

            GlFailureCategory.FATAL_DRIVER_OR_INIT -> {
                copy(
                    lifecycleState = IslandGlLifecycleState.FATAL_FALLBACK,
                    fallbackReason = IslandFallbackReason.FATAL_GL_ERROR,
                    lastDiagnosticMessage = detail,
                    eglInitResult = "FAILED_GL_ERROR"
                ) to RecoveryAction.ENTER_FATAL_FALLBACK
            }
        }
    }

    /**
     * Advances to the next generation during an in-place recovery rebuild while preserving
     * [consecutiveRecoveryAttempts] so an infinite GPU failure loop still terminates cleanly.
     */
    fun beginRecoveryGeneration(nextGenerationId: Long): IslandHostFailureState =
        IslandHostFailureState(
            generationId = nextGenerationId,
            lifecycleState = IslandGlLifecycleState.RESTORING_CONTEXT,
            consecutiveRecoveryAttempts = consecutiveRecoveryAttempts,
            maxRecoveryAttempts = maxRecoveryAttempts,
            fallbackReason = IslandFallbackReason.NONE,
            lastDiagnosticMessage = lastDiagnosticMessage,
            eglInitResult = "RESTORING",
            firstFrameTimestampMs = null
        )

    companion object {
        const val DEFAULT_MAX_RECOVERY_ATTEMPTS = 3
    }
}

enum class RecoveryAction {
    NONE,
    RETIRE_UNTIL_NEXT_ATTACH,
    RECREATE_HOST,
    ENTER_FATAL_FALLBACK
}

/**
 * Progress-based rendering watchdog (H5).
 *
 * Unlike a wall-clock timeout from screen entry:
 * - Pauses completely while the Island is hidden/paused or while EGL is initializing/restoring
 *   (with a generous separate ceiling for EGL init hang if `onSurfaceChanged` never arrives).
 * - Measures actual frames drawn (`renderedFrameCount` delta) once the EGL surface is ready.
 * - Resets its stall timer immediately whenever rendering makes frame progress.
 * - Distinguishes slow initialization from a true post-init render stall.
 */
class IslandRenderWatchdog(
    private val eglInitGraceMs: Long = DEFAULT_EGL_INIT_GRACE_MS,
    private val activeRenderStallMs: Long = DEFAULT_ACTIVE_RENDER_STALL_MS
) {
    private var lastObservedFrames: Long = 0L
    private var eglInitElapsedMs: Long = 0L
    private var noFrameProgressElapsedMs: Long = 0L
    private var hasRenderedAnyFrame: Boolean = false

    fun reset(initialFrameCount: Long = 0L) {
        lastObservedFrames = initialFrameCount
        eglInitElapsedMs = 0L
        noFrameProgressElapsedMs = 0L
        hasRenderedAnyFrame = initialFrameCount > 0L
    }

    /**
     * Evaluates one watchdog polling tick of [deltaMs] milliseconds.
     *
     * @param isVisibleAndResumed True only while the Island screen is foreground & resumed.
     * @param isSurfaceReady True once `onSurfaceChanged` with valid dimensions has fired on this context.
     * @param isRestoringContext True while a recoverable context rebuild is in progress (pauses stall timer).
     * @param currentFrameCount Monotonic frames drawn by the current host generation.
     * @param expectContinuousFrames True if frames are actively expected (e.g. before first frame or while animating).
     */
    fun evaluateTick(
        deltaMs: Long,
        isVisibleAndResumed: Boolean,
        isSurfaceReady: Boolean,
        isRestoringContext: Boolean,
        currentFrameCount: Long,
        expectContinuousFrames: Boolean = !hasRenderedAnyFrame
    ): WatchdogVerdict {
        val safeDelta = deltaMs.coerceAtLeast(0L)

        // Pause completely when off-screen, backgrounded, or mid-recovery rebuild
        if (!isVisibleAndResumed || isRestoringContext) {
            return WatchdogVerdict.PAUSED
        }

        // Frame progress immediately clears any pending stall accumulation
        if (currentFrameCount > lastObservedFrames) {
            lastObservedFrames = currentFrameCount
            hasRenderedAnyFrame = true
            eglInitElapsedMs = 0L
            noFrameProgressElapsedMs = 0L
            return WatchdogVerdict.HEALTHY_PROGRESS
        }

        // Still waiting for EGL context creation / onSurfaceChanged: do NOT apply the post-init render stall timer;
        // only guard against a genuinely hung EGL driver with a much longer grace window.
        if (!isSurfaceReady) {
            eglInitElapsedMs += safeDelta
            return if (eglInitElapsedMs >= eglInitGraceMs) {
                WatchdogVerdict.STALLED_NO_PROGRESS
            } else {
                WatchdogVerdict.WAITING_FOR_EGL_INIT
            }
        }

        // Surface is ready and at least one frame already rendered while idle/static (e.g. Reduce Motion)
        if (hasRenderedAnyFrame && !expectContinuousFrames) {
            noFrameProgressElapsedMs = 0L
            return WatchdogVerdict.HEALTHY_IDLE
        }

        // Surface is ready and we expect rendering progress, yet frame count has not advanced
        noFrameProgressElapsedMs += safeDelta
        return if (noFrameProgressElapsedMs >= activeRenderStallMs) {
            WatchdogVerdict.STALLED_NO_PROGRESS
        } else {
            WatchdogVerdict.WAITING_FOR_FRAME
        }
    }

    companion object {
        /** Generous grace window while EGL context / surface initializes before first `onSurfaceChanged`. */
        const val DEFAULT_EGL_INIT_GRACE_MS = 12_000L

        /** Post-init window with zero frame progress before triggering recoverable stall handling. */
        const val DEFAULT_ACTIVE_RENDER_STALL_MS = 6_500L
    }
}

enum class WatchdogVerdict {
    PAUSED,
    WAITING_FOR_EGL_INIT,
    WAITING_FOR_FRAME,
    HEALTHY_PROGRESS,
    HEALTHY_IDLE,
    STALLED_NO_PROGRESS
}

/**
 * Pure diagnostic event record emitted once per launch/transition for manual & automated verification.
 */
data class IslandLaunchDiagnostic(
    val launchNumber: Long,
    val hostGenerationId: Long,
    val selectedRenderer: SelectedIslandRenderer,
    val highGraphicPref: Boolean,
    val supportsOpenGlEs3: Boolean,
    val lifecycleState: IslandGlLifecycleState,
    val eglInitResult: String,
    val firstFrameTimestampMs: Long?,
    val firstFrameLatencyMs: Long?,
    val fallbackReason: IslandFallbackReason,
    val detail: String? = null
) {
    fun formatLogLine(event: String): String =
        "event=$event launch=$launchNumber gen=$hostGenerationId " +
            "renderer=$selectedRenderer highGraphic=$highGraphicPref es3=$supportsOpenGlEs3 " +
            "state=$lifecycleState eglInit=$eglInitResult " +
            "firstFrameTsMs=${firstFrameTimestampMs ?: -1L} " +
            "firstFrameLatencyMs=${firstFrameLatencyMs ?: -1L} " +
            "fallback=$fallbackReason" +
            (if (!detail.isNullOrBlank()) " detail=$detail" else "")
}
