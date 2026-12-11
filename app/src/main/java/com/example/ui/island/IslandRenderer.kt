package com.example.ui.island

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Outline
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.domain.IslandItemSpec
import com.example.domain.IslandMapEngine
import com.example.domain.TimeOfDay
import com.example.domain.WeatherState
import com.example.ui.FadeOutAnimEvent
import com.example.ui.PopInAnimEvent
import com.example.ui.island.effects.IslandCompassButton
import com.example.ui.island.effects.IslandEffectsEngine
import com.example.ui.island.effects.IslandEffectsOverlay
import com.example.ui.island.voxel.IslandRenderWatchdog
import com.example.ui.island.voxel.IslandRendererSelector
import com.example.ui.island.voxel.KoolHostController
import com.example.ui.island.voxel.KoolIslandHost
import com.example.ui.island.voxel.SelectedIslandRenderer
import com.example.ui.island.voxel.VoxelRenderSnapshot
import com.example.ui.island.voxel.VoxelSceneBuilder
import com.example.ui.island.voxel.VoxelVec3
import com.example.ui.island.voxel.WatchdogVerdict
import com.example.ui.theme.LocalIsleDesign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Selects between the 3D Kool voxel island renderer (layered with Compose 2D effects + compass)
 * and the 2D isometric sprite fallback renderer.
 */
enum class IslandRendererKind {
    KOOL_VOXEL,
    SPRITE
}

/**
 * Active renderer selector: prefers Kool OpenGL ES 3 when supported and silently falls back
 * to [SpriteIslandRenderer] if OpenGL ES 3 is unavailable or initialization/rendering fails.
 */
val ISLAND_RENDERER: IslandRendererKind = IslandRendererKind.KOOL_VOXEL

/**
 * Unified island renderer interface separating three distinct layers:
 * 1. **KoolWorld** ([KoolIslandHost] — sole OpenGL ES 3 3D surface)
 * 2. **EffectsOverlay** ([IslandEffectsOverlay] & [IslandCompassButton] — transparent Compose overlay)
 * 3. **Sprite2D** ([SpriteIslandRenderer] — offline 2D fallback with compass rotation)
 */
interface IslandRenderer {
    @Composable
    fun RenderBuilder(
        occupancyIndex: IslandMapEngine.OccupancyIndex,
        catalogById: Map<String, IslandItemSpec>,
        sprites: Map<String, LoadedSprite>,
        terrainRefWidthPx: Float,
        expansionRing: Int,
        weather: WeatherState,
        timeOfDay: TimeOfDay,
        showGrid: Boolean,
        selectedCell: SelectedCellState?,
        ghostItem: IslandItemSpec?,
        ghostFlipped: Boolean,
        popInEvent: PopInAnimEvent?,
        fadeOutEvent: FadeOutAnimEvent?,
        onTapCell: (gx: Int, gy: Int) -> Unit,
        onCacheTileWidthChanged: (Int) -> Unit,
        modifier: Modifier,
        islandLevel: Int = 1,
        refundCoins: Int = 0,
        refundTick: Int = 0,
        externallyHosted: Boolean = false,
        isRouteActive: Boolean = true
    )
}

/**
 * Layer 3 (Sprite2D): 2D isometric sprite fallback renderer wrapped cleanly behind [IslandRenderer],
 * complete with 90-degree compass rotation and long-press reset.
 */
object SpriteIslandRenderer : IslandRenderer {
    @Composable
    override fun RenderBuilder(
        occupancyIndex: IslandMapEngine.OccupancyIndex,
        catalogById: Map<String, IslandItemSpec>,
        sprites: Map<String, LoadedSprite>,
        terrainRefWidthPx: Float,
        expansionRing: Int,
        weather: WeatherState,
        timeOfDay: TimeOfDay,
        showGrid: Boolean,
        selectedCell: SelectedCellState?,
        ghostItem: IslandItemSpec?,
        ghostFlipped: Boolean,
        popInEvent: PopInAnimEvent?,
        fadeOutEvent: FadeOutAnimEvent?,
        onTapCell: (gx: Int, gy: Int) -> Unit,
        onCacheTileWidthChanged: (Int) -> Unit,
        modifier: Modifier,
        islandLevel: Int,
        refundCoins: Int,
        refundTick: Int,
        externallyHosted: Boolean,
        isRouteActive: Boolean
    ) {
        val tokens = LocalIsleDesign.current
        val lifecycleOwner = LocalLifecycleOwner.current
        var quarterTurns by remember { mutableIntStateOf(0) }
        var resetTick by remember { mutableIntStateOf(0) }
        var viewportSize by remember { mutableStateOf(IntSize(1, 1)) }
        var isVisibleAndResumed by remember { mutableStateOf(false) }
        val overlayCamera = remember { com.example.ui.island.voxel.VoxelOrbitCamera() }
        val effectsEngine = remember {
            IslandEffectsEngine(initialBirdsEnabled = !tokens.reduceMotion)
        }
        var effectsTriggerSignal by remember { mutableIntStateOf(0) }

        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> isVisibleAndResumed = true
                    Lifecycle.Event.ON_PAUSE,
                    Lifecycle.Event.ON_STOP -> isVisibleAndResumed = false
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            isVisibleAndResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            onDispose {
                isVisibleAndResumed = false
                lifecycleOwner.lifecycle.removeObserver(observer)
            }
        }

        // Sync 2D Effects Overlay projection camera with compass rotation
        LaunchedEffect(quarterTurns) {
            overlayCamera.reset(immediate = true)
            val steps = ((quarterTurns % 4) + 4) % 4
            repeat(steps) { overlayCamera.rotateQuarterTurn(1) }
            overlayCamera.stepAnimation(0.1f)
        }

        LaunchedEffect(popInEvent?.timestampMs) {
            val ev = popInEvent ?: return@LaunchedEffect
            val spec = catalogById[ev.piece.itemId]
            val anchor = VoxelVec3(
                x = ev.piece.gx + ev.piece.footprintW * 0.5f,
                y = 0.35f,
                z = ev.piece.gy + ev.piece.footprintH * 0.5f
            )
            effectsEngine.triggerPlacement(
                worldAnchor = anchor,
                coinCost = spec?.coinCost ?: 0,
                energyCost = spec?.energyCost ?: 0
            )
            effectsTriggerSignal++
        }

        LaunchedEffect(refundTick) {
            if (refundTick > 0 && refundCoins > 0) {
                val piece = fadeOutEvent?.piece
                val anchor = if (piece != null) {
                    VoxelVec3(
                        x = piece.gx + piece.footprintW * 0.5f,
                        y = 0.35f,
                        z = piece.gy + piece.footprintH * 0.5f
                    )
                } else {
                    VoxelVec3(8f, 0.5f, 8f)
                }
                effectsEngine.triggerRefund(worldAnchor = anchor, coinsRefunded = refundCoins)
                effectsTriggerSignal++
            }
        }

        var prevIslandLevel by remember { mutableIntStateOf(islandLevel) }
        LaunchedEffect(islandLevel) {
            if (islandLevel > prevIslandLevel) {
                effectsEngine.triggerLevelUp(VoxelVec3(8f, 1.0f, 8f))
                effectsTriggerSignal++
            }
            prevIslandLevel = islandLevel
        }

        val cardinal = when (((quarterTurns % 4) + 4) % 4) {
            0 -> "N"
            1 -> "E"
            2 -> "S"
            else -> "W"
        }

        Box(
            modifier = modifier.onSizeChanged { viewportSize = it }
        ) {
            IslandBuilderCanvas(
                occupancyIndex = occupancyIndex,
                catalogById = catalogById,
                sprites = sprites,
                terrainRefWidthPx = terrainRefWidthPx,
                expansionRing = expansionRing,
                weather = weather,
                timeOfDay = timeOfDay,
                showGrid = showGrid,
                selectedCell = selectedCell,
                ghostItem = ghostItem,
                ghostFlipped = ghostFlipped,
                popInEvent = popInEvent,
                fadeOutEvent = fadeOutEvent,
                onTapCell = onTapCell,
                onCacheTileWidthChanged = onCacheTileWidthChanged,
                quarterTurns = quarterTurns,
                resetCameraTick = resetTick,
                modifier = Modifier.fillMaxSize()
            )

            // Compose-native 2D Effects Overlay (Kubriko fallback) layered over 2D Sprite Island
            // when High Graphic Island is turned off
            IslandEffectsOverlay(
                engine = effectsEngine,
                orbitCamera = overlayCamera,
                viewportSize = viewportSize,
                timeOfDay = timeOfDay,
                weather = weather,
                ambientEnabled = !tokens.reduceMotion,
                isVisibleAndResumed = isVisibleAndResumed && isRouteActive,
                triggerSignal = effectsTriggerSignal,
                modifier = Modifier.fillMaxSize()
            )

            IslandCompassButton(
                headingDeg = (quarterTurns * 90).toFloat(),
                cardinalLabel = cardinal,
                contentDescriptionText = stringResource(R.string.cd_island_compass, cardinal),
                onRotateClick = { quarterTurns += 1 },
                onResetLongClick = {
                    quarterTurns = 0
                    resetTick += 1
                },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 112.dp, end = 14.dp)
                    .zIndex(10f)
            )
        }
    }
}

/**
 * Single authoritative outer host for the sole Kool [android.opengl.GLSurfaceView], kept mounted in
 * [com.example.ui.IsleApp] across tab switches while High Graphic Island is ON so tab changes keep
 * the OpenGL ES 3 context alive, and cleanly retiring the host via [KoolHostController.releaseOwner]
 * when the Activity is destroyed or High Graphics is turned OFF so the next launch starts fresh.
 */
@Composable
fun KoolPersistentSurfaceHost(
    isIslandVisible: Boolean,
    modifier: Modifier = Modifier
) {
    if (ISLAND_RENDERER != IslandRendererKind.KOOL_VOXEL) return
    val context = LocalContext.current
    val ownerToken = remember { Any() }

    // Synchronously acquire once for this owner; ordinary recompositions never recreate the host.
    remember(ownerToken) {
        KoolHostController.acquireForOwner(context, ownerToken)
    }

    val session by KoolHostController.session.collectAsState()
    val host = session.host
    val isFatalFallback = session.failureState.shouldUseEmergency2dFallback
    val tokens = LocalIsleDesign.current
    val cornerRadiusPx = with(LocalDensity.current) { tokens.cardCornerRadius.toPx() }
    val showSurface = isIslandVisible && !isFatalFallback

    var containerRef by remember { mutableStateOf<FrameLayout?>(null) }

    LaunchedEffect(ownerToken, host?.generationId, showSurface) {
        KoolHostController.updateSurfaceVisibility(ownerToken, showSurface)
        containerRef?.let { frame ->
            if (host != null && !isFatalFallback) {
                KoolHostController.attachContainer(ownerToken, frame, showSurface)
            }
        }
    }

    DisposableEffect(ownerToken) {
        onDispose {
            KoolHostController.releaseOwner(ownerToken, containerRef)
            containerRef = null
        }
    }

    if (!isFatalFallback) {
        AndroidView(
            factory = { ctx ->
                FrameLayout(ctx).apply {
                    clipToOutline = true
                    outlineProvider = object : ViewOutlineProvider() {
                        override fun getOutline(view: View, outline: Outline) {
                            outline.setRoundRect(0, 0, view.width, view.height, cornerRadiusPx)
                        }
                    }
                    // Keep visibility VISIBLE and shift offscreen when another tab is active so
                    // SurfaceView never destroys its Surface / EGLContext during tab switches.
                    visibility = View.VISIBLE
                    translationX = if (showSurface) 0f else OFFSCREEN_TRANSLATION_PX
                    containerRef = this
                    KoolHostController.attachContainer(ownerToken, this, showSurface)
                }
            },
            update = { frame ->
                frame.outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, cornerRadiusPx)
                    }
                }
                frame.invalidateOutline()
                if (frame.visibility != View.VISIBLE) {
                    frame.visibility = View.VISIBLE
                }
                val targetTx = if (showSurface) 0f else OFFSCREEN_TRANSLATION_PX
                if (frame.translationX != targetTx) {
                    frame.translationX = targetTx
                }
                if (host != null) {
                    KoolHostController.attachContainer(ownerToken, frame, showSurface)
                }
            },
            modifier = modifier
        )
    }
}

private const val OFFSCREEN_TRANSLATION_PX = 100_000f

/**
 * Layers 1 & 2 (KoolWorld + EffectsOverlay):
 * - Single Kool OpenGL ES 3 surface with orbit camera, quality tiers, instanced swaying flora,
 *   and analytic bobbing boats.
 * - Single transparent Compose 2D vector effects & compass overlay above Kool (never a second GL surface).
 * - Consumes the single host owned by [KoolHostController]; never silently switches selection to 2D
 *   during temporary EGL initialization or context recovery. Only falls back to [SpriteIslandRenderer]
 *   on a confirmed fatal GPU/driver failure for this host generation.
 */
object KoolVoxelIslandRenderer : IslandRenderer {
    @Composable
    override fun RenderBuilder(
        occupancyIndex: IslandMapEngine.OccupancyIndex,
        catalogById: Map<String, IslandItemSpec>,
        sprites: Map<String, LoadedSprite>,
        terrainRefWidthPx: Float,
        expansionRing: Int,
        weather: WeatherState,
        timeOfDay: TimeOfDay,
        showGrid: Boolean,
        selectedCell: SelectedCellState?,
        ghostItem: IslandItemSpec?,
        ghostFlipped: Boolean,
        popInEvent: PopInAnimEvent?,
        fadeOutEvent: FadeOutAnimEvent?,
        onTapCell: (gx: Int, gy: Int) -> Unit,
        onCacheTileWidthChanged: (Int) -> Unit,
        modifier: Modifier,
        islandLevel: Int,
        refundCoins: Int,
        refundTick: Int,
        externallyHosted: Boolean,
        isRouteActive: Boolean
    ) {
        val context = LocalContext.current
        val lifecycleOwner = LocalLifecycleOwner.current
        val tokens = LocalIsleDesign.current

        // Only acquire inline when not owned by KoolPersistentSurfaceHost
        val inlineOwnerToken = remember { Any() }
        var inlineContainerRef by remember { mutableStateOf<FrameLayout?>(null) }
        if (!externallyHosted) {
            remember(inlineOwnerToken) {
                KoolHostController.acquireForOwner(context, inlineOwnerToken)
            }
            DisposableEffect(inlineOwnerToken) {
                onDispose {
                    KoolHostController.releaseOwner(inlineOwnerToken, inlineContainerRef)
                    inlineContainerRef = null
                }
            }
        }

        val session by KoolHostController.session.collectAsState()
        val host = session.host
        val failureState = session.failureState

        // Emergency 2D fallback ONLY on confirmed fatal GPU/driver failure (never during init/restore)
        if (failureState.shouldUseEmergency2dFallback) {
            SpriteIslandRenderer.RenderBuilder(
                occupancyIndex = occupancyIndex,
                catalogById = catalogById,
                sprites = sprites,
                terrainRefWidthPx = terrainRefWidthPx,
                expansionRing = expansionRing,
                weather = weather,
                timeOfDay = timeOfDay,
                showGrid = showGrid,
                selectedCell = selectedCell,
                ghostItem = ghostItem,
                ghostFlipped = ghostFlipped,
                popInEvent = popInEvent,
                fadeOutEvent = fadeOutEvent,
                onTapCell = onTapCell,
                onCacheTileWidthChanged = onCacheTileWidthChanged,
                modifier = modifier,
                islandLevel = islandLevel,
                refundCoins = refundCoins,
                refundTick = refundTick,
                isRouteActive = isRouteActive
            )
            return
        }

        // Brief transition while EGL host is initializing or restoring context:
        // keep 3D renderer selected instead of flashing/switching to 2D sprites.
        if (host == null) {
            Box(modifier = modifier)
            return
        }

        val latestOnTapCell by rememberUpdatedState(onTapCell)
        val activeRenderToken = remember { Any() }
        var viewportSize by remember { mutableStateOf(IntSize(1, 1)) }
        var isVisibleAndResumed by remember { mutableStateOf(false) }
        var compassHeadingDeg by remember(host.generationId) {
            mutableFloatStateOf(
                host.orbitCamera.targetAzimuthDeg - com.example.ui.island.voxel.VoxelOrbitCamera.DEFAULT_AZIMUTH_DEG
            )
        }
        var compassCardinal by remember(host.generationId) {
            mutableStateOf(host.orbitCamera.cardinalDirection())
        }

        fun syncCompassState() {
            compassHeadingDeg =
                host.orbitCamera.targetAzimuthDeg - com.example.ui.island.voxel.VoxelOrbitCamera.DEFAULT_AZIMUTH_DEG
            compassCardinal = host.orbitCamera.cardinalDirection()
        }

        val effectsEngine = remember {
            IslandEffectsEngine(initialBirdsEnabled = !tokens.reduceMotion)
        }
        var effectsTriggerSignal by remember { mutableIntStateOf(0) }

        // Progress-based watchdog (H5): pauses during EGL init / context recovery and tracks
        // actual frames drawn on the active generation before requesting recoverable rebuild.
        LaunchedEffect(host.generationId, isVisibleAndResumed, tokens.reduceMotion) {
            if (!isVisibleAndResumed) return@LaunchedEffect
            val watchdog = IslandRenderWatchdog()
            watchdog.reset(initialFrameCount = host.renderedFrameCount)
            val pollStepMs = 500L
            while (isVisibleAndResumed && !host.isRetired) {
                delay(pollStepMs)
                val currentSession = KoolHostController.session.value
                val isRestoring = currentSession.failureState.lifecycleState ==
                    com.example.ui.island.voxel.IslandGlLifecycleState.RESTORING_CONTEXT
                val frames = host.renderedFrameCount
                val verdict = watchdog.evaluateTick(
                    deltaMs = pollStepMs,
                    isVisibleAndResumed = isVisibleAndResumed,
                    isSurfaceReady = host.isSurfaceReady,
                    isRestoringContext = isRestoring,
                    currentFrameCount = frames,
                    expectContinuousFrames = (frames == 0L) || !tokens.reduceMotion
                )
                if (verdict == WatchdogVerdict.STALLED_NO_PROGRESS) {
                    KoolHostController.onWatchdogStall(
                        host = host,
                        detail = "Zero frame progress (surfaceReady=${host.isSurfaceReady}, frames=$frames)"
                    )
                    break
                }
            }
        }

        // Trigger 2D dust, coin/energy sparkles, and bouncing coins on piece placement
        LaunchedEffect(popInEvent?.timestampMs) {
            val ev = popInEvent ?: return@LaunchedEffect
            val spec = catalogById[ev.piece.itemId]
            val baseY = VoxelSceneBuilder.resolveObjectBaseY(
                host.latestColumnHeights,
                ev.piece.gx,
                ev.piece.gy,
                ev.piece.footprintW,
                ev.piece.footprintH
            )
            val anchor = VoxelVec3(
                x = ev.piece.gx + ev.piece.footprintW * 0.5f,
                y = baseY + 0.15f,
                z = ev.piece.gy + ev.piece.footprintH * 0.5f
            )
            effectsEngine.triggerPlacement(
                worldAnchor = anchor,
                coinCost = spec?.coinCost ?: 0,
                energyCost = spec?.energyCost ?: 0
            )
            effectsTriggerSignal++
        }

        // Trigger bouncing refund coins when erasing a piece
        LaunchedEffect(refundTick) {
            if (refundTick > 0 && refundCoins > 0) {
                val piece = fadeOutEvent?.piece
                val anchor = if (piece != null) {
                    val baseY = VoxelSceneBuilder.resolveObjectBaseY(
                        host.latestColumnHeights,
                        piece.gx,
                        piece.gy,
                        piece.footprintW,
                        piece.footprintH
                    )
                    VoxelVec3(
                        x = piece.gx + piece.footprintW * 0.5f,
                        y = baseY + 0.2f,
                        z = piece.gy + piece.footprintH * 0.5f
                    )
                } else {
                    VoxelVec3(host.orbitCamera.targetX, 0.8f, host.orbitCamera.targetZ)
                }
                effectsEngine.triggerRefund(anchor, refundCoins)
                effectsTriggerSignal++
            }
        }

        // Trigger level-up celebration burst when islandLevel increases
        var lastSeenLevel by remember { mutableIntStateOf(islandLevel) }
        LaunchedEffect(islandLevel) {
            if (islandLevel > lastSeenLevel) {
                effectsEngine.triggerLevelUp(
                    VoxelVec3(host.orbitCamera.targetX, 1.4f, host.orbitCamera.targetZ)
                )
                effectsTriggerSignal++
            }
            lastSeenLevel = islandLevel
        }

        // Push state snapshot to the active GL host whenever island data, selection, or host generation changes
        LaunchedEffect(
            host.generationId,
            occupancyIndex,
            catalogById,
            expansionRing,
            weather,
            timeOfDay,
            showGrid,
            selectedCell,
            ghostItem,
            ghostFlipped,
            popInEvent?.timestampMs,
            tokens.reduceMotion
        ) {
            host.updateState(
                VoxelRenderSnapshot(
                    occupancyIndex = occupancyIndex,
                    catalogById = catalogById,
                    expansionRing = expansionRing,
                    weather = weather,
                    timeOfDay = timeOfDay,
                    showGrid = showGrid,
                    selectedCell = selectedCell,
                    ghostItem = ghostItem,
                    ghostFlipped = ghostFlipped,
                    popInEvent = popInEvent,
                    reduceMotion = tokens.reduceMotion
                )
            )
        }

        // Stop GL & 2D effects rendering when Island tab leaves composition OR Activity is paused
        DisposableEffect(lifecycleOwner, host.generationId, activeRenderToken) {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> {
                        isVisibleAndResumed = true
                        host.setActive(true, activeRenderToken)
                    }
                    Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                        isVisibleAndResumed = false
                        host.setActive(false, activeRenderToken)
                    }
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                isVisibleAndResumed = true
                host.setActive(true, activeRenderToken)
            }
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                isVisibleAndResumed = false
                host.setActive(false, activeRenderToken)
            }
        }

        var lastTapTimeMs by remember { mutableStateOf(0L) }
        var lastTapPos by remember { mutableStateOf(Offset.Zero) }

        Box(
            modifier = modifier.onSizeChanged { viewportSize = it }
        ) {
            // LAYER 1: Inline Kool 3D World only when not already mounted by KoolPersistentSurfaceHost
            if (!externallyHosted) {
                AndroidView(
                    factory = { ctx ->
                        FrameLayout(ctx).also { frame ->
                            inlineContainerRef = frame
                            KoolHostController.attachContainer(inlineOwnerToken, frame, surfaceVisible = true)
                        }
                    },
                    update = { frame ->
                        KoolHostController.attachContainer(inlineOwnerToken, frame, surfaceVisible = true)
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            // LAYER 1.5: Dedicated gesture catcher (pan, pinch-zoom, tap, double-tap pan/zoom reset).
            // Rotation is strictly disabled here — ONLY the Compass button rotates the island.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(host) {
                        val density = this.density
                        val tapSlopPx = 14f * density
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = true)
                            val startPos = down.position
                            var totalDrag = Offset.Zero
                            var maxPointers = 1
                            var movedPastSlop = false

                            while (true) {
                                val event = awaitPointerEvent()
                                val activeChanges = event.changes.filter { it.pressed }
                                if (activeChanges.size > maxPointers) {
                                    maxPointers = activeChanges.size
                                }
                                if (activeChanges.isEmpty()) break

                                if (activeChanges.size >= 2) {
                                    // Two-finger pinch zoom & pan (no touch rotation)
                                    val zoom = event.calculateZoom()
                                    val pan = event.calculatePan()
                                    if (abs(zoom - 1f) > 0.002f) {
                                        host.orbitCamera.zoomBy(zoom)
                                        movedPastSlop = true
                                    }
                                    if (pan != Offset.Zero) {
                                        host.orbitCamera.panBy(pan.x, pan.y, viewportSize.height.toFloat())
                                        movedPastSlop = true
                                    }
                                    if (movedPastSlop) {
                                        activeChanges.forEach { if (it.positionChanged()) it.consume() }
                                        host.requestFrameNow()
                                    }
                                } else {
                                    // Single-finger drag pans smoothly without ever rotating the island
                                    val change = activeChanges.first()
                                    val delta = change.position - change.previousPosition
                                    totalDrag += delta
                                    val dist = hypot(totalDrag.x, totalDrag.y)
                                    if (dist > tapSlopPx) {
                                        movedPastSlop = true
                                    }
                                    if (movedPastSlop && maxPointers == 1 && delta != Offset.Zero) {
                                        host.orbitCamera.panBy(delta.x, delta.y, viewportSize.height.toFloat())
                                        change.consume()
                                        host.requestFrameNow()
                                    }
                                }
                            }

                            // Single tap picks a grid cell; double-tap recenters pan & zoom (keeps compass direction)
                            if (!movedPastSlop && maxPointers == 1) {
                                val now = android.os.SystemClock.uptimeMillis()
                                val isDoubleTap = (now - lastTapTimeMs) <= 280L &&
                                    hypot(startPos.x - lastTapPos.x, startPos.y - lastTapPos.y) <= 44f * density
                                if (isDoubleTap) {
                                    lastTapTimeMs = 0L
                                    host.orbitCamera.resetPanAndZoom(immediate = tokens.reduceMotion)
                                    host.requestFrameNow()
                                } else {
                                    lastTapTimeMs = now
                                    lastTapPos = startPos
                                    val picked = host.pickCellAt(
                                        screenX = startPos.x,
                                        screenY = startPos.y,
                                        viewW = viewportSize.width.toFloat(),
                                        viewH = viewportSize.height.toFloat()
                                    )
                                    if (picked != null) {
                                        latestOnTapCell(picked.first, picked.second)
                                    }
                                }
                            }
                        }
                    }
            )

            // LAYER 2: Transparent Compose 2D Island Birds & Effects Overlay
            // (twinkling stars, 3D-projected soaring island birds, placement sparkles, bouncing coins)
            IslandEffectsOverlay(
                engine = effectsEngine,
                orbitCamera = host.orbitCamera,
                viewportSize = viewportSize,
                timeOfDay = timeOfDay,
                weather = weather,
                ambientEnabled = !tokens.reduceMotion,
                isVisibleAndResumed = isVisibleAndResumed && isRouteActive,
                triggerSignal = effectsTriggerSignal,
                modifier = Modifier.fillMaxSize()
            )

            // LAYER 2 HUD: Compass dial ABOVE gesture catcher (the sole rotation control for the island)
            IslandCompassButton(
                headingDeg = compassHeadingDeg,
                cardinalLabel = compassCardinal,
                contentDescriptionText = stringResource(R.string.cd_island_compass, compassCardinal),
                onRotateClick = {
                    host.orbitCamera.rotateQuarterTurn(1)
                    syncCompassState()
                    host.requestFrameNow()
                },
                onResetLongClick = {
                    host.orbitCamera.reset(immediate = tokens.reduceMotion)
                    syncCompassState()
                    host.requestFrameNow()
                },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 112.dp, end = 14.dp)
                    .zIndex(10f)
            )
        }
    }
}

/**
 * Resolves the active [IslandRenderer] purely from [highGraphicEnabled], [ISLAND_RENDERER],
 * and device OpenGL ES 3 support (H4). When High Graphic Island is turned off, uses
 * [SpriteIslandRenderer] layered with the Compose-native 2D Effects Overlay.
 */
fun resolveIslandRenderer(
    context: Context,
    highGraphicEnabled: Boolean = true
): IslandRenderer {
    if (ISLAND_RENDERER == IslandRendererKind.SPRITE) return SpriteIslandRenderer
    return when (
        IslandRendererSelector.select(
            highGraphicIslandEnabled = highGraphicEnabled,
            supportsOpenGlEs3 = KoolIslandHost.supportsOpenGlEs3(context)
        )
    ) {
        SelectedIslandRenderer.KOOL_3D -> KoolVoxelIslandRenderer
        SelectedIslandRenderer.SPRITE_2D -> SpriteIslandRenderer
    }
}

/**
 * Stores and serves the cached 3D scene snapshot (`filesDir/island_preview_snapshot.jpg`)
 * captured via PixelCopy on API 26+, so Stats "My island" and Onboarding render instantly
 * with zero extra GL surfaces.
 */
object IslandSnapshotStore {

    private const val SNAPSHOT_FILE_NAME = "island_preview_snapshot.jpg"
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    @Volatile
    private var cachedBitmap: Bitmap? = null

    fun snapshotFile(context: Context): File =
        File(context.applicationContext.filesDir, SNAPSHOT_FILE_NAME)

    fun saveSnapshotAsync(context: Context, bitmap: Bitmap) {
        val appCtx = context.applicationContext
        ioScope.launch {
            runCatching {
                val target = snapshotFile(appCtx)
                val tmp = File(appCtx.filesDir, "${SNAPSHOT_FILE_NAME}.tmp")
                FileOutputStream(tmp).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 86, out)
                    out.flush()
                }
                if (tmp.exists() && tmp.length() > 0L) {
                    if (target.exists()) target.delete()
                    tmp.renameTo(target)
                    cachedBitmap = bitmap
                    _version.value = _version.value + 1
                } else {
                    tmp.delete()
                    bitmap.recycle()
                }
            }.onFailure {
                bitmap.recycle()
            }
        }
    }

    suspend fun loadCachedSnapshot(context: Context): Bitmap? = withContext(Dispatchers.IO) {
        cachedBitmap?.takeIf { !it.isRecycled }?.let { return@withContext it }
        val file = snapshotFile(context)
        if (!file.exists() || file.length() <= 0L) return@withContext null
        runCatching { BitmapFactory.decodeFile(file.absolutePath) }
            .getOrNull()
            ?.also { cachedBitmap = it }
    }
}

/**
 * Displays the cached 3D PixelCopy snapshot if one has been saved to `filesDir`,
 * or falls back cleanly to the 2D [IslandPreviewCanvas] if none exists yet.
 */
@Composable
fun IslandSnapshotOrPreview(
    occupancyIndex: IslandMapEngine.OccupancyIndex,
    catalogById: Map<String, IslandItemSpec>,
    sprites: Map<String, LoadedSprite>,
    terrainRefWidthPx: Float,
    expansionRing: Int,
    weather: WeatherState,
    timeOfDay: TimeOfDay,
    cropZoom: Float = 1.45f,
    contentDescription: String? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var snapshotVersion by remember { mutableIntStateOf(IslandSnapshotStore.version.value) }
    LaunchedEffect(Unit) {
        IslandSnapshotStore.version.collect { snapshotVersion = it }
    }
    val snapshotBitmap: ImageBitmap? by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = snapshotVersion
    ) {
        if (ISLAND_RENDERER == IslandRendererKind.KOOL_VOXEL) {
            value = IslandSnapshotStore.loadCachedSnapshot(context)?.asImageBitmap()
        } else {
            value = null
        }
    }

    val bmp = snapshotBitmap
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        IslandPreviewCanvas(
            occupancyIndex = occupancyIndex,
            catalogById = catalogById,
            sprites = sprites,
            terrainRefWidthPx = terrainRefWidthPx,
            expansionRing = expansionRing,
            weather = weather,
            timeOfDay = timeOfDay,
            cropZoom = cropZoom,
            modifier = modifier
        )
    }
}
