package com.example.ui.island.voxel

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLContext
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import com.example.data.local.PlacedPieceEntity
import com.example.domain.IslandItemSpec
import com.example.domain.IslandMapEngine
import com.example.domain.TimeOfDay
import com.example.domain.WeatherState
import com.example.ui.PopInAnimEvent
import com.example.ui.island.IslandSnapshotStore
import com.example.ui.island.SelectedCellState
import de.fabmax.kool.Assets
import de.fabmax.kool.KoolConfigAndroid
import de.fabmax.kool.KoolSystem
import de.fabmax.kool.createKoolContext
import de.fabmax.kool.math.MutableMat4f
import de.fabmax.kool.math.Vec2f
import de.fabmax.kool.math.Vec3f
import de.fabmax.kool.math.Vec4f
import de.fabmax.kool.math.deg
import de.fabmax.kool.modules.gltf.GltfLoadConfig
import de.fabmax.kool.modules.gltf.loadGltfModel
import de.fabmax.kool.modules.ksl.KslBlinnPhongShader
import de.fabmax.kool.modules.ksl.KslUnlitShader
import de.fabmax.kool.pipeline.ClearColorFill
import de.fabmax.kool.platform.KoolContextAndroid
import de.fabmax.kool.scene.InstanceLayouts
import de.fabmax.kool.scene.Light
import de.fabmax.kool.scene.Mesh
import de.fabmax.kool.scene.MeshInstanceList
import de.fabmax.kool.scene.Model
import de.fabmax.kool.scene.Node
import de.fabmax.kool.scene.PerspectiveCamera
import de.fabmax.kool.scene.Scene
import de.fabmax.kool.scene.VertexLayouts
import de.fabmax.kool.scene.addColorMesh
import de.fabmax.kool.scene.geometry.MeshBuilder
import de.fabmax.kool.util.Color
import de.fabmax.kool.util.SimpleShadowMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Snapshot of reactive Compose inputs pushed into [KoolIslandHost] so the GL thread
 * only rebuilds meshes when island data, selection, or atmosphere actually changes.
 */
data class VoxelRenderSnapshot(
    val occupancyIndex: IslandMapEngine.OccupancyIndex,
    val catalogById: Map<String, IslandItemSpec>,
    val expansionRing: Int,
    val weather: WeatherState,
    val timeOfDay: TimeOfDay,
    val showGrid: Boolean,
    val selectedCell: SelectedCellState?,
    val ghostItem: IslandItemSpec?,
    val ghostFlipped: Boolean,
    val popInEvent: PopInAnimEvent?,
    val reduceMotion: Boolean
)

/**
 * Crash-safe [GLSurfaceView] used by [KoolIslandHost] to lock in a fallback-safe EGLConfigChooser
 * (preventing Kool's MSAA chooser from throwing `No config chosen` on mobile GPUs), detect
 * recoverable EGL context loss (triggering clean KoolContext + surface rebuild instead of
 * permanently latching 2D fallback), and guard GLThread callbacks against fatal driver faults.
 */
internal class SafeKoolSurfaceView(
    context: Context,
    private val onFrameTimeMs: (Float, Long) -> Unit,
    private val onSurfaceReady: () -> Unit,
    private val onRecoverableContextLost: (String) -> Unit,
    private val onFatalGlError: (Throwable) -> Unit
) : GLSurfaceView(context) {

    private var configChooserLocked = false

    init {
        setEGLContextClientVersion(3)
        preserveEGLContextOnPause = true
        super.setEGLConfigChooser(SafeEglConfigChooser())
        configChooserLocked = true
    }

    override fun setEGLConfigChooser(configChooser: EGLConfigChooser?) {
        if (!configChooserLocked) {
            super.setEGLConfigChooser(configChooser)
        }
    }

    override fun setEGLConfigChooser(needDepth: Boolean) {
        if (!configChooserLocked) {
            super.setEGLConfigChooser(needDepth)
        }
    }

    override fun setEGLConfigChooser(
        redSize: Int,
        greenSize: Int,
        blueSize: Int,
        alphaSize: Int,
        depthSize: Int,
        stencilSize: Int
    ) {
        if (!configChooserLocked) {
            super.setEGLConfigChooser(redSize, greenSize, blueSize, alphaSize, depthSize, stencilSize)
        }
    }

    override fun setRenderer(renderer: Renderer) {
        super.setRenderer(
            CrashGuardedRenderer(
                delegate = renderer,
                onFrameTimeMs = onFrameTimeMs,
                onSurfaceReady = onSurfaceReady,
                onRecoverableContextLost = onRecoverableContextLost,
                onFatalGlError = onFatalGlError
            )
        )
    }

    private class SafeEglConfigChooser : EGLConfigChooser {
        override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
            val attempts = arrayOf(
                // 1. Standard ES3 RGB888 + 24-bit depth (universal on modern phones & emulators)
                intArrayOf(
                    EGL10.EGL_RED_SIZE, 8,
                    EGL10.EGL_GREEN_SIZE, 8,
                    EGL10.EGL_BLUE_SIZE, 8,
                    EGL10.EGL_ALPHA_SIZE, 8,
                    EGL10.EGL_DEPTH_SIZE, 24,
                    EGL10.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
                    EGL10.EGL_NONE
                ),
                // 2. ES3 RGB888 + 16-bit depth
                intArrayOf(
                    EGL10.EGL_RED_SIZE, 8,
                    EGL10.EGL_GREEN_SIZE, 8,
                    EGL10.EGL_BLUE_SIZE, 8,
                    EGL10.EGL_DEPTH_SIZE, 16,
                    EGL10.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
                    EGL10.EGL_NONE
                ),
                // 3. ES3 RGB565 + 16-bit depth (budget GPUs)
                intArrayOf(
                    EGL10.EGL_RED_SIZE, 5,
                    EGL10.EGL_GREEN_SIZE, 6,
                    EGL10.EGL_BLUE_SIZE, 5,
                    EGL10.EGL_DEPTH_SIZE, 16,
                    EGL10.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
                    EGL10.EGL_NONE
                ),
                // 4. Any ES3 config
                intArrayOf(
                    EGL10.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
                    EGL10.EGL_NONE
                ),
                // 5. Ultimate fallback: any hardware config so chooseConfig never crashes GLThread
                intArrayOf(
                    EGL10.EGL_NONE
                )
            )

            val numConfig = IntArray(1)
            val configs = arrayOfNulls<EGLConfig>(1)
            for (spec in attempts) {
                val ok = runCatching {
                    egl.eglChooseConfig(display, spec, configs, 1, numConfig)
                }.getOrDefault(false)
                if (ok && numConfig[0] > 0 && configs[0] != null) {
                    return configs[0]!!
                }
            }
            throw IllegalStateException("No compatible EGLConfig available for OpenGL ES 3")
        }

        companion object {
            private const val EGL_OPENGL_ES3_BIT = 0x00000040
        }
    }

    private class CrashGuardedRenderer(
        private val delegate: Renderer,
        private val onFrameTimeMs: (Float, Long) -> Unit,
        private val onSurfaceReady: () -> Unit,
        private val onRecoverableContextLost: (String) -> Unit,
        private val onFatalGlError: (Throwable) -> Unit
    ) : Renderer {
        @Volatile
        private var failed = false

        @Volatile
        private var invalidatedByContextLoss = false

        @Volatile
        private var initialEglContext: EGLContext? = null

        override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
            if (failed || invalidatedByContextLoss) return
            try {
                val currentCtx = runCatching { EGL14.eglGetCurrentContext() }.getOrNull()
                val prevCtx = initialEglContext
                if (prevCtx != null &&
                    currentCtx != null &&
                    currentCtx != EGL14.EGL_NO_CONTEXT &&
                    currentCtx != prevCtx
                ) {
                    // Recoverable EGL context loss/recreation (e.g. background GPU reclaim or
                    // surface recreation). Kool 0.19.0's RenderBackendGlImpl caches isGlContextInitialized
                    // and GL object IDs from the dead context, so stop issuing draws against stale
                    // handles and ask KoolHostController to tear down & build a fresh KoolContext.
                    invalidatedByContextLoss = true
                    Log.i(TAG, "EGL context recreated; triggering recoverable Kool host rebuild")
                    onRecoverableContextLost("EGL context recreated while surface attached")
                    return
                }
                if (prevCtx == null && currentCtx != null && currentCtx != EGL14.EGL_NO_CONTEXT) {
                    initialEglContext = currentCtx
                }
                delegate.onSurfaceCreated(gl, config)
            } catch (t: Throwable) {
                handleFailure(t)
            }
        }

        override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
            if (failed || invalidatedByContextLoss) return
            if (width <= 0 || height <= 0) return
            try {
                delegate.onSurfaceChanged(gl, width, height)
                onSurfaceReady()
            } catch (t: Throwable) {
                handleFailure(t)
            }
        }

        override fun onDrawFrame(gl: GL10?) {
            if (failed || invalidatedByContextLoss) return
            val startNs = SystemClock.elapsedRealtimeNanos()
            try {
                delegate.onDrawFrame(gl)
                val elapsedMs = (SystemClock.elapsedRealtimeNanos() - startNs) / 1_000_000f
                onFrameTimeMs(elapsedMs, SystemClock.elapsedRealtime())
            } catch (t: Throwable) {
                handleFailure(t)
            }
        }

        private fun handleFailure(t: Throwable) {
            if (failed || invalidatedByContextLoss) return
            failed = true
            Log.w(TAG, "Kool GL renderer fatal error on active context", t)
            onFatalGlError(t)
        }
    }

    companion object {
        private const val TAG = "SafeKoolSurfaceView"
    }
}

/**
 * Process-scoped holder for the Kool Android OpenGL ES 3 context and sole [GLSurfaceView].
 *
 * Lifecycle, stability & performance guarantees:
 * - Created ONCE and retained across tab switches (never runs two GL surfaces at once).
 * - Uses [SafeKoolSurfaceView] with fallback EGL config selection and GLThread crash guard:
 *   any GL/shader/driver failure silently switches [hasFatalGlError] to `true` so
 *   [com.example.ui.island.KoolVoxelIslandRenderer] swaps to `SpriteIslandRenderer` with zero error UI.
 * - Dynamically selects [VoxelQualityTier] (`HIGH`, `MEDIUM`, `LOW`) from measured frame time
 *   at startup and re-checks every 60 seconds (`HIGH`: shadows + SSAO + sway, `MEDIUM`: shadows + sway,
 *   `LOW`: drops shadows, SSAO, and sway).
 * - Instanced palms, pines, grass tufts, and flowers with vertex-shader wind sway; analytic boat bobbing;
 *   optional `.glb` loading from `assets/island3d/` when present.
 * - Uses `RENDERMODE_WHEN_DIRTY`, throttles idle ticks to <= 30 fps, and stops completely when
 *   hidden, paused, or screen is off.
 */
class KoolIslandHost internal constructor(
    private val appContext: Context,
    val generationId: Long,
    val koolContext: KoolContextAndroid,
    val orbitCamera: VoxelOrbitCamera,
    private val errorState: MutableStateFlow<Boolean>,
    private val onSurfaceReadyCallback: () -> Unit,
    private val onFirstFrameCallback: (Long) -> Unit,
    private val onFatalErrorCallback: (Throwable) -> Unit
) {
    val surfaceView: GLSurfaceView get() = koolContext.surfaceView
    val qualityController: VoxelQualityController = VoxelQualityController()

    val hasFatalGlError: StateFlow<Boolean> = errorState.asStateFlow()

    @Volatile
    var isSurfaceReady: Boolean = false
        private set

    @Volatile
    var isRetired: Boolean = false
        private set

    private val firstFrameReported = AtomicBoolean(false)

    private val _qualityTier = MutableStateFlow(VoxelQualityTier.MEDIUM)
    val qualityTier: StateFlow<VoxelQualityTier> = _qualityTier.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())
    private val assetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val powerManager: PowerManager? =
        appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager

    private lateinit var scene: Scene
    private lateinit var camera: PerspectiveCamera
    private lateinit var sunLight: Light.Directional
    private lateinit var shadowMap: SimpleShadowMap

    // Single stable lit shader across quality tiers (never mutated mid-session;
    // LOW tier disables shadowMap + casting + wind sway cleanly without recompiling pipelines).
    private lateinit var litShader: KslBlinnPhongShader

    private lateinit var vegetationShader: VoxelInstancedVegetationShader
    private lateinit var windowGlowShader: KslUnlitShader
    private lateinit var waterShader: VoxelWaterShader
    private lateinit var skyShader: VoxelSkyGradientShader
    private lateinit var cloudShader: VoxelCloudShader
    private lateinit var starShader: KslUnlitShader
    private lateinit var alphaVertexShader: KslUnlitShader

    private val renderedFramesCounter = AtomicLong(0L)
    val renderedFrameCount: Long get() = renderedFramesCounter.get()

    @Volatile
    private var activeOwnerToken: Any? = null

    @Volatile
    var isExternallyHosted: Boolean = false
        private set

    private lateinit var terrainMesh: Mesh<VertexLayouts.PositionNormalColor>
    private lateinit var foamMesh: Mesh<VertexLayouts.PositionNormalColor>
    private lateinit var objectsMesh: Mesh<VertexLayouts.PositionNormalColor>
    private lateinit var glowWindowsMesh: Mesh<VertexLayouts.PositionNormalColor>
    private lateinit var gridMesh: Mesh<VertexLayouts.PositionNormalColor>
    private lateinit var selectionMesh: Mesh<VertexLayouts.PositionNormalColor>
    private lateinit var ghostMesh: Mesh<VertexLayouts.PositionNormalColor>
    private lateinit var popPieceMesh: Mesh<VertexLayouts.PositionNormalColor>
    private lateinit var dustPuffMesh: Mesh<VertexLayouts.PositionNormalColor>
    private lateinit var cloudMesh: Mesh<VertexLayouts.PositionNormalColor>
    private lateinit var starMesh: Mesh<VertexLayouts.PositionNormalColor>

    // GPU-instanced swaying flora + analytically bobbing boats (zero physics engine)
    private lateinit var palmInstancesList: MeshInstanceList<InstanceLayouts.ModelMat>
    private lateinit var pineInstancesList: MeshInstanceList<InstanceLayouts.ModelMat>
    private lateinit var grassInstancesList: MeshInstanceList<InstanceLayouts.ModelMat>
    private lateinit var flowerInstancesList: MeshInstanceList<InstanceLayouts.ModelMat>
    private lateinit var palmMesh: Mesh<VertexLayouts.PositionNormalColor>
    private lateinit var pineMesh: Mesh<VertexLayouts.PositionNormalColor>
    private lateinit var grassMesh: Mesh<VertexLayouts.PositionNormalColor>
    private lateinit var flowerMesh: Mesh<VertexLayouts.PositionNormalColor>

    private lateinit var boatsGroup: Node
    private var boatMeshes: MutableList<Pair<Mesh<VertexLayouts.PositionNormalColor>, VoxelInstanceTransform>> = mutableListOf()
    private val boatPrototypeData: VoxelMeshData by lazy {
        VoxelSceneBuilder.buildPrefabPrototypeMesh(VoxelPrefabs.BOAT)
    }

    // Optional .glb asset overrides discovered under app/src/main/assets/island3d/
    private val availableGlbFiles: Map<String, String> = discoverOptionalGlbAssets(appContext)
    private val loadedGlbModels = LinkedHashMap<Long, Model>()
    private val pendingGlbLoads = HashSet<Long>()
    private val pendingGlbAttaches = ConcurrentLinkedQueue<Pair<VoxelGlbPlacement, Model>>()
    private lateinit var glbGroup: Node

    @Volatile
    var latestColumnHeights: IntArray = IntArray(VoxelSceneBuilder.GRID_SIZE * VoxelSceneBuilder.GRID_SIZE)
        private set

    @Volatile
    var latestPickTopHeights: FloatArray = FloatArray(VoxelSceneBuilder.GRID_SIZE * VoxelSceneBuilder.GRID_SIZE)
        private set

    @Volatile
    private var pendingSnapshot: VoxelRenderSnapshot? = null

    @Volatile
    private var pendingQualityTier: VoxelQualityTier? = null

    @Volatile
    private var lastAppliedPiecesKey: Any? = null
    private var lastAppliedSelectionKey: Any? = null
    private var lastAppliedGridKey: Any? = null
    private var lastAppliedAtmosphereKey: Pair<TimeOfDay, WeatherState>? = null
    private var lastPopTimestampMs: Long = 0L

    private var popActivePiece: PlacedPieceEntity? = null
    private var popStartMs: Long = 0L
    private var popCenterX: Float = 8f
    private var popCenterY: Float = 0.5f
    private var popCenterZ: Float = 8f

    private var simTimeSec: Float = 0f
    private var lastFrameWallMs: Long = SystemClock.elapsedRealtime()
    private var isVisibleAndResumed: Boolean = false
    private var reduceMotion: Boolean = false
    private var currentAtmosphere: VoxelAtmosphere = VoxelAtmospherePalette.resolve(TimeOfDay.DAY, WeatherState.SUNNY)
    private var pendingSnapshotCaptureAtMs: Long = 0L

    @Volatile
    private var tickerScheduled: Boolean = false

    private val frameTicker = object : Runnable {
        override fun run() {
            tickerScheduled = false
            if (!shouldRenderNow()) return
            runCatching { surfaceView.requestRender() }
            val animating = orbitCamera.isAnimating || popActivePiece != null
            if (animating || !reduceMotion) {
                val delayMs = if (animating) {
                    ACTIVE_INTERACTION_INTERVAL_MS
                } else {
                    IDLE_WATER_INTERVAL_MS
                }
                tickerScheduled = true
                mainHandler.postDelayed(this, delayMs)
            }
        }
    }

    private fun ensureTickerRunning(immediate: Boolean = false) {
        if (!shouldRenderNow()) return
        val animating = orbitCamera.isAnimating || popActivePiece != null
        if (!animating && reduceMotion) return
        if (immediate) {
            mainHandler.removeCallbacks(frameTicker)
            tickerScheduled = true
            mainHandler.postDelayed(
                frameTicker,
                if (animating) ACTIVE_INTERACTION_INTERVAL_MS else IDLE_WATER_INTERVAL_MS
            )
        } else if (!tickerScheduled) {
            tickerScheduled = true
            mainHandler.postDelayed(
                frameTicker,
                if (animating) ACTIVE_INTERACTION_INTERVAL_MS else IDLE_WATER_INTERVAL_MS
            )
        }
    }

    init {
        surfaceView.renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
        setupScene()
    }

    internal fun onMeasuredFrameTime(frameMs: Float, nowMs: Long) {
        val nextTier = qualityController.recordFrameTimeMs(frameMs, nowMs)
        if (nextTier != null) {
            pendingQualityTier = nextTier
            _qualityTier.value = nextTier
        }
    }

    private fun setupScene() {
        scene = Scene("build-voxel-island").apply {
            clearColor = ClearColorFill(Color(0.68f, 0.86f, 0.96f, 1f))
            camera = PerspectiveCamera().apply {
                fovY = VoxelOrbitCamera.DEFAULT_FOV_Y_DEG.deg
                clipNear = 0.5f
                clipFar = 200f
                this@KoolIslandHost.camera = this
            }

            lighting.clear()
            sunLight = lighting.addDirectionalLight {
                setup(Vec3f(-0.52f, -0.78f, -0.35f))
                setColor(Color(1.0f, 0.98f, 0.92f, 1f), 1.75f)
            }
            shadowMap = SimpleShadowMap(this, sunLight, mapSize = 1024).apply {
                setDefaultDepthOffset(true)
            }

            litShader = KoolVoxelShaders.createLitVoxelShader(shadowMap = shadowMap, ssaoMap = null)

            vegetationShader = VoxelInstancedVegetationShader()
            windowGlowShader = KoolVoxelShaders.createUnlitTintShader(Color(0.58f, 0.72f, 0.86f, 1f))
            waterShader = VoxelWaterShader()
            skyShader = VoxelSkyGradientShader()
            cloudShader = VoxelCloudShader()
            starShader = KoolVoxelShaders.createUnlitTintShader(Color(1f, 0.98f, 0.88f, 0.92f), alphaBlended = true)
            alphaVertexShader = KoolVoxelShaders.createAlphaVertexShader()

            // 1. Sky dome gradient (1 draw call)
            addColorMesh(name = "sky-dome") {
                isCastingShadow = false
                isFrustumChecked = false
                generate {
                    uvSphere {
                        radius = 85f
                        center.set(8f, 0f, 8f)
                        steps = 16
                    }
                }
                shader = skyShader
            }

            // 2. Merged terrain + smooth beach slopes + cliffs + underwater seabed (rendered BEFORE translucent water!)
            terrainMesh = addColorMesh(name = "island-terrain") {
                isCastingShadow = true
                isFrustumChecked = false
                isVisible = false
                shader = litShader
            }

            // 3. Translucent animated water plane with depth color, foam, and soft shore (1 draw call)
            addColorMesh(name = "water-plane") {
                isCastingShadow = false
                isFrustumChecked = false
                generate {
                    grid {
                        sizeX = 136f
                        sizeY = 136f
                        stepsX = 40
                        stepsY = 40
                        center.set(8f, 0f, 8f)
                    }
                }
                shader = waterShader
            }

            // 4. Merged shoreline foam mesh (1 draw call)
            foamMesh = addColorMesh(name = "shoreline-foam") {
                isCastingShadow = false
                isFrustumChecked = false
                isVisible = false
                shader = alphaVertexShader
            }

            // 5. Merged static objects mesh (1 draw call)
            objectsMesh = addColorMesh(name = "island-objects") {
                isCastingShadow = true
                isFrustumChecked = false
                isVisible = false
                shader = litShader
            }

            // 6. Merged glowing windows & lanterns mesh (1 draw call)
            glowWindowsMesh = addColorMesh(name = "island-windows") {
                isCastingShadow = false
                isFrustumChecked = false
                isVisible = false
                shader = windowGlowShader
            }

            // 7. Instanced vegetation with vertex-shader wind sway (4 draw calls max when non-empty)
            palmInstancesList = MeshInstanceList(InstanceLayouts.ModelMat)
            palmMesh = addColorMesh(name = "instanced-palms", instances = palmInstancesList) {
                isCastingShadow = false
                isFrustumChecked = false
                isVisible = false
                generate { uploadPackedMesh(VoxelSceneBuilder.buildPrefabPrototypeMesh(VoxelPrefabs.PALM_TREE)) }
                shader = vegetationShader
            }

            pineInstancesList = MeshInstanceList(InstanceLayouts.ModelMat)
            pineMesh = addColorMesh(name = "instanced-pines", instances = pineInstancesList) {
                isCastingShadow = false
                isFrustumChecked = false
                isVisible = false
                generate { uploadPackedMesh(VoxelSceneBuilder.buildPrefabPrototypeMesh(VoxelPrefabs.PINE_TREE)) }
                shader = vegetationShader
            }

            grassInstancesList = MeshInstanceList(InstanceLayouts.ModelMat)
            grassMesh = addColorMesh(name = "instanced-grass", instances = grassInstancesList) {
                isCastingShadow = false
                isFrustumChecked = false
                isVisible = false
                generate { uploadPackedMesh(VoxelSceneBuilder.buildPrefabPrototypeMesh(VoxelPrefabs.GRASS_TUFT)) }
                shader = vegetationShader
            }

            flowerInstancesList = MeshInstanceList(InstanceLayouts.ModelMat)
            flowerMesh = addColorMesh(name = "instanced-flowers", instances = flowerInstancesList) {
                isCastingShadow = false
                isFrustumChecked = false
                isVisible = false
                generate { uploadPackedMesh(VoxelSceneBuilder.buildPrefabPrototypeMesh(VoxelPrefabs.FLOWERS)) }
                shader = vegetationShader
            }

            // 8. Analytic bobbing boats group (zero physics engine)
            boatsGroup = Node("analytic-boats")
            addNode(boatsGroup)

            // 9. Optional .glb override models container (empty unless .glb files exist under assets/island3d/)
            glbGroup = Node("optional-glb-models")
            addNode(glbGroup)

            // 10. Chunky 3D stepped voxel clouds hovering & drifting directly above the island (1 draw call)
            cloudMesh = addColorMesh(name = "voxel-clouds") {
                isCastingShadow = false
                isFrustumChecked = false
                isVisible = true
                generate { uploadPackedMesh(buildProceduralCloudsMesh()) }
                shader = cloudShader
            }

            // 11. Night stars (1 draw call, hidden during day)
            starMesh = addColorMesh(name = "night-stars") {
                isCastingShadow = false
                isFrustumChecked = false
                isVisible = false
                generate { uploadPackedMesh(buildProceduralStarsMesh()) }
                shader = starShader
            }

            // 12. Optional build grid overlay (1 draw call)
            gridMesh = addColorMesh(name = "build-grid") {
                isCastingShadow = false
                isFrustumChecked = false
                isVisible = false
                shader = alphaVertexShader
            }

            // 13. Selection highlight (green valid / red invalid, 1 draw call)
            selectionMesh = addColorMesh(name = "selection-highlight") {
                isCastingShadow = false
                isFrustumChecked = false
                isVisible = false
                shader = alphaVertexShader
            }

            // 14. Translucent build ghost (1 draw call)
            ghostMesh = addColorMesh(name = "placement-ghost") {
                isCastingShadow = false
                isFrustumChecked = false
                isVisible = false
                shader = alphaVertexShader
            }

            // 15. Spring pop-in newly placed piece + dust puff (only visible while animating)
            popPieceMesh = addColorMesh(name = "pop-in-piece") {
                isCastingShadow = true
                isFrustumChecked = false
                isVisible = false
                shader = litShader
            }
            dustPuffMesh = addColorMesh(name = "pop-dust-puff") {
                isCastingShadow = false
                isFrustumChecked = false
                isVisible = false
                generate { uploadPackedMesh(buildDustPuffMesh()) }
                shader = alphaVertexShader
            }

            onUpdate {
                try {
                    onSceneFrameUpdate()
                } catch (t: Throwable) {
                    markFatalGlError(t)
                }
            }
        }

        koolContext.addScene(scene)
        syncCameraTransform()
    }

    fun updateState(snapshot: VoxelRenderSnapshot) {
        if (isRetired) return
        reduceMotion = snapshot.reduceMotion
        pendingSnapshot = snapshot
        KoolHostController.rememberLatestSnapshot(snapshot)
        requestFrameNow()
    }

    fun requestFrameNow() {
        if (shouldRenderNow()) {
            runCatching { surfaceView.requestRender() }
            ensureTickerRunning(immediate = orbitCamera.isAnimating || popActivePiece != null)
        }
    }

    private fun markFatalGlError(t: Throwable) {
        if (isRetired) return
        Log.w("KoolIslandHost", "Fatal GL error on host gen=$generationId", t)
        errorState.value = true
        tickerScheduled = false
        mainHandler.removeCallbacks(frameTicker)
        onFatalErrorCallback(t)
    }

    internal fun onSurfaceReadyFromGl() {
        if (isRetired) return
        isSurfaceReady = true
        onSurfaceReadyCallback()
        mainHandler.post {
            if (!isRetired && !errorState.value && isVisibleAndResumed) {
                runCatching { surfaceView.requestRender() }
            }
        }
    }

    /**
     * Cleanly retires this host generation without issuing GL `glDelete*` calls against an
     * already-destroyed or detaching EGL context. Runs Kool's official `onDestroy()` shutdown
     * hooks (which clear `KoolSystem.initConfig`, `isInitialized`, and `BackendStats`).
     */
    internal fun retireWithoutDeadGlCalls() {
        if (isRetired) return
        isRetired = true
        isVisibleAndResumed = false
        isSurfaceReady = false
        activeOwnerToken = null
        tickerScheduled = false
        mainHandler.removeCallbacksAndMessages(null)
        assetScope.cancel()
        runCatching { koolContext.onPause() }
        runCatching {
            val parent = surfaceView.parent as? ViewGroup
            parent?.removeView(surfaceView)
        }
        runCatching { koolContext.onDestroy() }
    }

    fun setExternallyHosted(hosted: Boolean) {
        isExternallyHosted = hosted
    }

    fun setSurfaceVisible(visible: Boolean) {
        if (isRetired || errorState.value) {
            runCatching { surfaceView.visibility = View.GONE }
            return
        }
        // Keep GLSurfaceView VISIBLE while mounted by KoolPersistentSurfaceHost (which shifts the
        // container offscreen on other tabs) so Android never tears down the Surface / EGLContext.
        if (surfaceView.visibility != View.VISIBLE) {
            runCatching { surfaceView.visibility = View.VISIBLE }
        }
        if (visible && isVisibleAndResumed) {
            runCatching { surfaceView.requestRender() }
        }
    }

    fun setActive(active: Boolean, owner: Any? = null) {
        if (isRetired) return
        if (active) {
            if (owner != null) activeOwnerToken = owner
        } else if (owner != null && activeOwnerToken != null && activeOwnerToken !== owner) {
            // An outgoing NavHost composable disposed after a newer IslandScreen took ownership; ignore.
            return
        } else if (owner != null && activeOwnerToken === owner) {
            activeOwnerToken = null
        }

        if (isVisibleAndResumed == active) {
            if (active && !errorState.value) {
                runCatching { surfaceView.requestRender() }
                ensureTickerRunning()
            }
            return
        }
        isVisibleAndResumed = active
        tickerScheduled = false
        mainHandler.removeCallbacks(frameTicker)
        if (active && !errorState.value) {
            lastFrameWallMs = SystemClock.elapsedRealtime()
            runCatching { koolContext.onResume() }
            runCatching { surfaceView.requestRender() }
            // Guarantee a follow-up draw once surface layout settles, even under Reduce Motion.
            mainHandler.postDelayed({
                if (shouldRenderNow()) {
                    runCatching { surfaceView.requestRender() }
                    ensureTickerRunning()
                }
            }, 140L)
            ensureTickerRunning(immediate = true)
        } else {
            runCatching { koolContext.onPause() }
        }
    }

    fun attachTo(parent: ViewGroup) {
        if (isRetired || errorState.value) return
        runCatching {
            val currentParent = surfaceView.parent as? ViewGroup
            if (currentParent === parent) return
            currentParent?.removeView(surfaceView)
            parent.addView(
                surfaceView,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        }.onFailure { markFatalGlError(it) }
    }

    fun detachFrom(parent: ViewGroup) {
        runCatching {
            if (surfaceView.parent === parent) {
                parent.removeView(surfaceView)
            }
        }
    }

    fun pickCellAt(screenX: Float, screenY: Float, viewW: Float, viewH: Float): Pair<Int, Int>? {
        val ray = orbitCamera.screenToRay(
            screenX = screenX,
            screenY = screenY,
            viewportWidth = viewW,
            viewportHeight = viewH
        )
        return VoxelRayPicker.pickCell(ray, latestColumnHeights, latestPickTopHeights)
    }

    private fun shouldRenderNow(): Boolean {
        if (isRetired || errorState.value || !isVisibleAndResumed) return false
        val pm = powerManager
        if (pm != null && !pm.isInteractive) return false
        return true
    }

    private fun onSceneFrameUpdate() {
        val nowMs = SystemClock.elapsedRealtime()
        val dtSec = ((nowMs - lastFrameWallMs).coerceIn(1L, 100L)) / 1000f
        lastFrameWallMs = nowMs

        if (!reduceMotion) {
            simTimeSec += dtSec
        }

        // Apply any quality tier transition decided by frame-time monitor
        val newTier = pendingQualityTier
        if (newTier != null) {
            pendingQualityTier = null
            applyQualityTierOnGlThread(newTier)
        }

        // Attach any asynchronously loaded optional .glb models on the GL thread
        while (true) {
            val item = pendingGlbAttaches.poll() ?: break
            val (placement, model) = item
            if (!loadedGlbModels.containsKey(placement.pieceId)) {
                model.transform.setIdentity()
                    .translate(placement.x, placement.y, placement.z)
                    .rotate(placement.rotYDeg.deg, Vec3f.Y_AXIS)
                    .scale(placement.scale)
                glbGroup.addNode(model)
                loadedGlbModels[placement.pieceId] = model
            }
        }

        // Apply latest Compose snapshot on the GL thread safely
        val snap = pendingSnapshot
        if (snap != null) {
            applySnapshotOnGlThread(snap, nowMs)
        }

        // Advance camera orbit animation & sync PerspectiveCamera
        orbitCamera.stepAnimation(dtSec)
        syncCameraTransform()

        // Animate water ripples & vegetation wind sway
        waterShader.time = simTimeSec
        val qualitySettings = qualityController.currentSettings
        vegetationShader.windTime = simTimeSec
        vegetationShader.windStrength = if (qualitySettings.windSwayEnabled && !reduceMotion) {
            currentAtmosphere.windStrength
        } else {
            0f
        }

        // Analytic boat bobbing & gentle wave rock (zero physics engine)
        if (boatMeshes.isNotEmpty()) {
            for ((mesh, tr) in boatMeshes) {
                val bobY = if (reduceMotion) 0f else sin(simTimeSec * 2.1f + tr.phaseSeed) * 0.045f
                val rollDeg = if (reduceMotion) 0f else sin(simTimeSec * 1.6f + tr.phaseSeed * 1.3f) * 3.5f
                val pitchDeg = if (reduceMotion) 0f else cos(simTimeSec * 1.3f + tr.phaseSeed) * 2.2f
                mesh.transform.setIdentity()
                    .translate(tr.x, tr.y + bobY, tr.z)
                    .rotate(tr.rotYDeg.deg, Vec3f.Y_AXIS)
                    .rotate(rollDeg.deg, Vec3f.Z_AXIS)
                    .rotate(pitchDeg.deg, Vec3f.X_AXIS)
                    .scale(tr.scale)
            }
        }

        // Drift 3D voxel clouds smoothly across the island sky with a subtle buoyant bob
        val driftSpeed = currentAtmosphere.cloudSpeed
        val cloudAngleDeg = if (reduceMotion) 0f else (simTimeSec * driftSpeed * 3.6f) % 360f
        val cloudBobY = if (reduceMotion) 0f else sin(simTimeSec * 0.65f) * 0.14f
        cloudMesh.transform.setIdentity()
            .translate(8f, cloudBobY, 8f)
            .rotate(cloudAngleDeg.deg, Vec3f.Y_AXIS)
            .translate(-8f, 0f, -8f)

        // Advance newly placed piece spring pop-in & dust puff
        updatePopInAnimation(nowMs)

        // Trigger delayed PixelCopy snapshot after scene changes settle
        if (pendingSnapshotCaptureAtMs in 1L..nowMs) {
            pendingSnapshotCaptureAtMs = 0L
            schedulePixelCopySnapshot()
        }

        val count = renderedFramesCounter.incrementAndGet()
        if (count == 1L && firstFrameReported.compareAndSet(false, true)) {
            onFirstFrameCallback(nowMs)
        }
    }

    private fun applyQualityTierOnGlThread(tier: VoxelQualityTier) {
        val settings = VoxelQualityController.settingsFor(tier)
        shadowMap.isShadowMapEnabled = settings.shadowsEnabled

        terrainMesh.isCastingShadow = settings.shadowsEnabled
        objectsMesh.isCastingShadow = settings.shadowsEnabled
        popPieceMesh.isCastingShadow = settings.shadowsEnabled
        for ((boatMesh, _) in boatMeshes) {
            boatMesh.isCastingShadow = settings.shadowsEnabled
        }
    }

    private fun applySnapshotOnGlThread(snap: VoxelRenderSnapshot, nowMs: Long) {
        // 1. Check for new pop-in event
        val popEv = snap.popInEvent
        if (popEv != null && popEv.timestampMs != lastPopTimestampMs) {
            lastPopTimestampMs = popEv.timestampMs
            if (!snap.reduceMotion && nowMs - popEv.timestampMs < 2000L) {
                startPopInAnimation(popEv.piece, snap, nowMs)
            }
        }

        // 2. Rebuild merged terrain/object meshes + instanced flora ONLY when pieces changed
        val piecesKey = Triple(snap.occupancyIndex.pieces, popActivePiece?.id, snap.catalogById.size)
        if (piecesKey != lastAppliedPiecesKey) {
            lastAppliedPiecesKey = piecesKey
            val geom = VoxelSceneBuilder.buildScene(
                occupancyIndex = snap.occupancyIndex,
                catalogById = snap.catalogById,
                excludedPieceId = popActivePiece?.id,
                availableGlbIds = availableGlbFiles.keys
            )
            latestColumnHeights = geom.columnHeights
            latestPickTopHeights = geom.pickTopHeights

            uploadOrHideMesh(terrainMesh, geom.terrainMesh)
            uploadOrHideMesh(foamMesh, geom.shorelineFoamMesh)
            uploadOrHideMesh(objectsMesh, geom.objectsMesh)
            uploadOrHideMesh(glowWindowsMesh, geom.glowWindowsMesh)

            uploadInstances(palmMesh, palmInstancesList, geom.palmInstances)
            uploadInstances(pineMesh, pineInstancesList, geom.pineInstances)
            uploadInstances(grassMesh, grassInstancesList, geom.grassTuftInstances)
            uploadInstances(flowerMesh, flowerInstancesList, geom.flowerInstances)

            rebuildBoatMeshes(geom.boatInstances)
            syncOptionalGlbModels(geom.glbOverrides)

            // Compute water shallow-depth bounds from ACTUAL placed terrain tiles (not empty unlocked sea)
            val terrainList = snap.occupancyIndex.terrainList
            if (terrainList.isNotEmpty()) {
                var minGx = VoxelSceneBuilder.GRID_SIZE
                var minGy = VoxelSceneBuilder.GRID_SIZE
                var maxGx = 0
                var maxGy = 0
                for (t in terrainList) {
                    if (t.gx < minGx) minGx = t.gx
                    if (t.gy < minGy) minGy = t.gy
                    if (t.gx + 1 > maxGx) maxGx = t.gx + 1
                    if (t.gy + 1 > maxGy) maxGy = t.gy + 1
                }
                waterShader.islandBounds = Vec4f(
                    minGx.toFloat(),
                    minGy.toFloat(),
                    maxGx.toFloat(),
                    maxGy.toFloat()
                )
            } else {
                waterShader.islandBounds = Vec4f(6f, 6f, 10f, 10f)
            }

            // Queue snapshot capture for Stats & Onboarding cards once GL renders this updated island
            pendingSnapshotCaptureAtMs = nowMs + 320L
        }

        // 3. Atmosphere / lighting / sky / weather
        val atmoKey = snap.timeOfDay to snap.weather
        if (atmoKey != lastAppliedAtmosphereKey) {
            lastAppliedAtmosphereKey = atmoKey
            val atmo = VoxelAtmospherePalette.resolve(snap.timeOfDay, snap.weather)
            currentAtmosphere = atmo
            sunLight.setup(atmo.sunDirection)
            sunLight.setColor(atmo.sunColor, atmo.sunIntensity)
            litShader.ambientFactor = atmo.ambientColor

            vegetationShader.sunDirection = atmo.sunDirection
            vegetationShader.sunColor = atmo.sunColor
            vegetationShader.sunIntensity = atmo.sunIntensity
            vegetationShader.ambientColor = atmo.ambientColor
            vegetationShader.fogColor = atmo.fogColor

            skyShader.zenithColor = atmo.skyZenith
            skyShader.horizonColor = atmo.skyHorizon
            scene.clearColor = ClearColorFill(atmo.fogColor)
            waterShader.shallowColor = atmo.waterShallow
            waterShader.midColor = atmo.waterMid
            waterShader.deepColor = atmo.waterDeep
            waterShader.foamColor = atmo.foamColor
            waterShader.fogColor = atmo.fogColor
            waterShader.sunColor = atmo.sunColor
            waterShader.sunDirection = atmo.sunDirection
            cloudShader.cloudColor = Color(atmo.cloudColor.r, atmo.cloudColor.g, atmo.cloudColor.b, atmo.cloudOpacity.coerceAtLeast(0.84f))
            starMesh.isVisible = atmo.starsVisible
            windowGlowShader.color = if (atmo.windowsGlow) {
                Color(1.0f, 0.86f, 0.42f, 1f) // Warm golden night glow
            } else {
                Color(0.56f, 0.72f, 0.86f, 1f) // Soft daytime sky-reflecting glass
            }
            pendingSnapshotCaptureAtMs = nowMs + 320L
        }

        // 4. Grid overlay
        val gridKey = Triple(snap.showGrid, snap.expansionRing, lastAppliedPiecesKey)
        if (gridKey != lastAppliedGridKey) {
            lastAppliedGridKey = gridKey
            if (snap.showGrid) {
                val gridData = VoxelSceneBuilder.buildGridOverlayMesh(snap.expansionRing, latestColumnHeights)
                uploadOrHideMesh(gridMesh, gridData)
            } else {
                gridMesh.isVisible = false
            }
        }

        // 5. Selection highlight & translucent ghost item
        val selKey = listOf(
            snap.selectedCell,
            snap.ghostItem?.id,
            snap.ghostFlipped,
            lastAppliedPiecesKey
        )
        if (selKey != lastAppliedSelectionKey) {
            lastAppliedSelectionKey = selKey
            val sel = snap.selectedCell
            if (sel == null) {
                selectionMesh.isVisible = false
                ghostMesh.isVisible = false
            } else {
                val selData = VoxelSceneBuilder.buildSelectionMesh(sel, latestColumnHeights)
                uploadOrHideMesh(selectionMesh, selData)

                val ghost = snap.ghostItem
                if (ghost != null) {
                    val tint = if (sel.isValid) null else 0xFFE84A4A.toInt()
                    val ghostData = VoxelSceneBuilder.buildSinglePieceMesh(
                        spec = ghost,
                        footprintW = sel.footprintW,
                        footprintH = sel.footprintH,
                        flipped = snap.ghostFlipped,
                        alpha = 0.56f,
                        tintRgbOverride = tint
                    )
                    uploadOrHideMesh(ghostMesh, ghostData)
                    if (!ghostData.isEmpty) {
                        val baseY = VoxelSceneBuilder.resolveObjectBaseY(
                            latestColumnHeights, sel.gx, sel.gy, sel.footprintW, sel.footprintH
                        )
                        ghostMesh.transform.setIdentity().translate(
                            sel.gx + sel.footprintW * 0.5f,
                            baseY + 0.04f,
                            sel.gy + sel.footprintH * 0.5f
                        )
                    }
                } else {
                    ghostMesh.isVisible = false
                }
            }
        }
    }

    private fun uploadOrHideMesh(mesh: Mesh<VertexLayouts.PositionNormalColor>, data: VoxelMeshData) {
        if (data.isEmpty) {
            mesh.isVisible = false
            return
        }
        mesh.generate { uploadPackedMesh(data) }
        mesh.isVisible = true
    }

    private fun uploadInstances(
        mesh: Mesh<VertexLayouts.PositionNormalColor>,
        list: MeshInstanceList<InstanceLayouts.ModelMat>,
        transforms: List<VoxelInstanceTransform>
    ) {
        list.clear()
        if (transforms.isEmpty()) {
            mesh.isVisible = false
            return
        }
        val mat = MutableMat4f()
        for (tr in transforms) {
            mat.setIdentity()
                .translate(tr.x, tr.y, tr.z)
                .rotate(tr.rotYDeg.deg, Vec3f.Y_AXIS)
                .scale(tr.scale)
            list.addInstance {
                set(it.modelMat, mat)
            }
        }
        mesh.isVisible = list.numInstances > 0
    }

    private fun rebuildBoatMeshes(boats: List<VoxelInstanceTransform>) {
        for ((oldMesh, _) in boatMeshes) {
            runCatching { oldMesh.release() }
        }
        boatsGroup.clearChildren()
        boatMeshes.clear()
        if (boats.isEmpty() || boatPrototypeData.isEmpty) return
        val castShadow = qualityController.currentSettings.shadowsEnabled
        for ((idx, tr) in boats.withIndex()) {
            val mesh = boatsGroup.addColorMesh(name = "bobbing-boat-$idx") {
                isCastingShadow = castShadow
                isFrustumChecked = false
                generate { uploadPackedMesh(boatPrototypeData) }
                shader = litShader
            }
            mesh.transform.setIdentity()
                .translate(tr.x, tr.y, tr.z)
                .rotate(tr.rotYDeg.deg, Vec3f.Y_AXIS)
                .scale(tr.scale)
            boatMeshes += (mesh to tr)
        }
    }

    private fun syncOptionalGlbModels(placements: List<VoxelGlbPlacement>) {
        if (availableGlbFiles.isEmpty()) return
        val activeIds = placements.map { it.pieceId }.toSet()
        // Remove erased glb pieces
        val toRemove = loadedGlbModels.keys.filter { it !in activeIds }
        for (id in toRemove) {
            loadedGlbModels.remove(id)?.let { glbGroup.removeNode(it) }
        }
        for (placement in placements) {
            val existing = loadedGlbModels[placement.pieceId]
            if (existing != null) {
                existing.transform.setIdentity()
                    .translate(placement.x, placement.y, placement.z)
                    .rotate(placement.rotYDeg.deg, Vec3f.Y_AXIS)
                    .scale(placement.scale)
                continue
            }
            val fileName = availableGlbFiles[placement.itemId] ?: continue
            if (!pendingGlbLoads.add(placement.pieceId)) continue
            assetScope.launch {
                val res = runCatching {
                    Assets.loadGltfModel("island3d/$fileName", GltfLoadConfig())
                }.getOrNull()
                val model = res?.getOrNull()
                if (model != null) {
                    pendingGlbAttaches.add(placement to model)
                    requestFrameNow()
                }
                pendingGlbLoads.remove(placement.pieceId)
            }
        }
    }

    private fun startPopInAnimation(piece: PlacedPieceEntity, snap: VoxelRenderSnapshot, nowMs: Long) {
        val spec = snap.catalogById[piece.itemId] ?: return
        popActivePiece = piece
        popStartMs = nowMs
        popCenterX = piece.gx + piece.footprintW * 0.5f
        popCenterZ = piece.gy + piece.footprintH * 0.5f
        popCenterY = if (piece.layer == "TERRAIN") {
            0f
        } else {
            VoxelSceneBuilder.resolveObjectBaseY(
                latestColumnHeights, piece.gx, piece.gy, piece.footprintW, piece.footprintH
            )
        }
        val meshData = VoxelSceneBuilder.buildSinglePieceMesh(
            spec = spec,
            footprintW = piece.footprintW,
            footprintH = piece.footprintH,
            flipped = piece.flipped,
            alpha = 1f
        )
        uploadOrHideMesh(popPieceMesh, meshData)
        dustPuffMesh.isVisible = !meshData.isEmpty
        // Force static mesh rebuild excluding the popping piece until animation completes
        lastAppliedPiecesKey = null
    }

    private fun updatePopInAnimation(nowMs: Long) {
        if (popActivePiece == null) return
        val elapsedSec = (nowMs - popStartMs) / 1000f
        if (elapsedSec >= POP_ANIM_DURATION_SEC) {
            popActivePiece = null
            popPieceMesh.isVisible = false
            dustPuffMesh.isVisible = false
            lastAppliedPiecesKey = null // Re-merge piece into static mesh
            return
        }
        // Underdamped spring curve overshooting smoothly (~1.14x -> 1.0x)
        val t = (elapsedSec / POP_ANIM_DURATION_SEC).coerceIn(0f, 1f)
        val springScale = (1f - exp(-7.5f * t) * cos(11.5f * t)).coerceIn(0.05f, 1.25f)
        popPieceMesh.transform.setIdentity()
            .translate(popCenterX, popCenterY, popCenterZ)
            .scale(springScale)

        // Dust puff expands outward and rises slightly then vanishes
        val puffScale = 0.55f + t * 1.35f
        val puffRise = t * 0.45f
        dustPuffMesh.isVisible = t < 0.85f
        dustPuffMesh.transform.setIdentity()
            .translate(popCenterX, popCenterY + 0.08f + puffRise, popCenterZ)
            .scale(puffScale)
    }

    private fun syncCameraTransform() {
        val eye = orbitCamera.computeEyePosition()
        val look = orbitCamera.computeLookAt()
        camera.setupCamera(
            position = Vec3f(eye.x, eye.y, eye.z),
            lookAt = Vec3f(look.x, look.y, look.z),
            up = Vec3f.Y_AXIS
        )
    }

    private fun schedulePixelCopySnapshot() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || errorState.value) return
        mainHandler.post {
            val view = surfaceView
            if (errorState.value ||
                !view.isAttachedToWindow ||
                view.holder?.surface?.isValid != true ||
                view.width <= 4 ||
                view.height <= 4
            ) return@post
            val targetW = min(480, view.width).coerceAtLeast(64)
            val targetH = ((targetW.toFloat() / view.width.toFloat()) * view.height.toFloat())
                .toInt()
                .coerceIn(64, 480)
            val bmp = runCatching {
                Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
            }.getOrNull() ?: return@post
            runCatching {
                PixelCopy.request(
                    view,
                    bmp,
                    { copyResult ->
                        if (copyResult == PixelCopy.SUCCESS) {
                            IslandSnapshotStore.saveSnapshotAsync(appContext, bmp)
                        } else {
                            bmp.recycle()
                        }
                    },
                    mainHandler
                )
            }.onFailure {
                bmp.recycle()
            }
        }
    }

    private fun MeshBuilder<VertexLayouts.PositionNormalColor>.uploadPackedMesh(data: VoxelMeshData) {
        val vCount = data.vertexCount
        if (vCount <= 0 || data.indices.isEmpty()) return
        val base = geometry.numVertices
        val pos = data.positions
        val nrm = data.normals
        val col = data.colors
        for (i in 0 until vCount) {
            val p3 = i * 3
            val c4 = i * 4
            color = Color(col[c4], col[c4 + 1], col[c4 + 2], col[c4 + 3])
            vertex(
                Vec3f(pos[p3], pos[p3 + 1], pos[p3 + 2]),
                Vec3f(nrm[p3], nrm[p3 + 1], nrm[p3 + 2]),
                Vec2f.ZERO
            )
        }
        val idx = data.indices
        var i = 0
        while (i + 2 < idx.size) {
            addTriIndices(base + idx[i], base + idx[i + 1], base + idx[i + 2])
            i += 3
        }
    }

    private fun buildProceduralCloudsMesh(): VoxelMeshData {
        val b = VoxelMeshBuilder(initialQuads = 160)
        val col = VoxelRgba(1f, 1f, 1f, 1f)
        // Chunky multi-tiered 3D isometric voxel clouds floating directly above and around the island
        // (y = 5.4..6.9 clears all island landmarks while staying cleanly framed beneath default eyeY = 12.7).
        data class CloudSpec(
            val cx: Float,
            val cy: Float,
            val cz: Float,
            val sx: Float,
            val sy: Float,
            val sz: Float
        )
        val specs = listOf(
            CloudSpec(cx = 5.2f, cy = 5.8f, cz = 3.8f, sx = 4.8f, sy = 0.86f, sz = 3.2f),
            CloudSpec(cx = 12.6f, cy = 6.2f, cz = 6.2f, sx = 4.2f, sy = 0.80f, sz = 2.8f),
            CloudSpec(cx = 3.6f, cy = 5.5f, cz = 12.4f, sx = 4.5f, sy = 0.82f, sz = 3.0f),
            CloudSpec(cx = 11.4f, cy = 6.5f, cz = 13.0f, sx = 3.6f, sy = 0.74f, sz = 2.5f),
            CloudSpec(cx = 8.4f, cy = 6.1f, cz = 0.8f, sx = 5.0f, sy = 0.88f, sz = 3.3f)
        )
        for (c in specs) {
            // Broad main voxel cloud deck
            b.addBox(
                c.cx - c.sx * 0.50f, c.cy, c.cz - c.sz * 0.50f,
                c.cx + c.sx * 0.50f, c.cy + c.sy, c.cz + c.sz * 0.50f,
                col
            )
            // Elevated stepped crown puff
            b.addBox(
                c.cx - c.sx * 0.32f, c.cy + c.sy, c.cz - c.sz * 0.34f,
                c.cx + c.sx * 0.24f, c.cy + c.sy * 1.72f, c.cz + c.sz * 0.30f,
                col
            )
            // Offset secondary lobe for crisp stepped isometric silhouette
            b.addBox(
                c.cx + c.sx * 0.12f, c.cy + c.sy * 0.38f, c.cz - c.sz * 0.22f,
                c.cx + c.sx * 0.44f, c.cy + c.sy * 1.32f, c.cz + c.sz * 0.26f,
                col
            )
        }
        return b.build()
    }

    private fun buildProceduralStarsMesh(): VoxelMeshData {
        val b = VoxelMeshBuilder(initialQuads = 96)
        val col = VoxelRgba(1f, 0.98f, 0.86f, 0.94f)
        for (i in 0 until 42) {
            val theta = (i * 2.3999632f) // Golden angle spiral
            val elev = 0.28f + VoxelMeshBuilder.hash01(i, 3, 7) * 0.95f
            val r = 64f
            val sx = 8f + r * cos(elev) * cos(theta)
            val sy = r * sin(elev)
            val sz = 8f + r * cos(elev) * sin(theta)
            val s = 0.22f + VoxelMeshBuilder.hash01(i, 11, 17) * 0.16f
            b.addBox(sx - s, sy - s, sz - s, sx + s, sy + s, sz + s, col)
        }
        return b.build()
    }

    private fun buildDustPuffMesh(): VoxelMeshData {
        val b = VoxelMeshBuilder(initialQuads = 48)
        val col = VoxelRgba(0.95f, 0.93f, 0.86f, 0.55f)
        val count = 8
        for (i in 0 until count) {
            val a = (i.toFloat() / count) * (2f * PI).toFloat()
            val px = cos(a) * 0.42f
            val pz = sin(a) * 0.42f
            val py = (i % 2) * 0.08f
            val r = 0.11f
            b.addBox(px - r, py, pz - r, px + r, py + r * 2f, pz + r, col)
        }
        return b.build()
    }

    companion object {
        private const val IDLE_WATER_INTERVAL_MS = 34L // <= 30 fps while only water/clouds/sway animate
        private const val ACTIVE_INTERACTION_INTERVAL_MS = 16L
        private const val POP_ANIM_DURATION_SEC = 0.48f

        fun discoverOptionalGlbAssets(context: Context): Map<String, String> {
            val entries = runCatching { context.assets.list("island3d") }.getOrNull() ?: return emptyMap()
            val map = LinkedHashMap<String, String>()
            for (name in entries) {
                if (name.lowercase().endsWith(".glb")) {
                    val stem = name.substringBeforeLast('.').trim().lowercase()
                    if (stem.isNotEmpty()) {
                        map[stem] = name
                    }
                }
            }
            return map
        }

        fun supportsOpenGlEs3(context: Context): Boolean {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
            val info = am.deviceConfigurationInfo ?: return false
            return info.reqGlEsVersion >= 0x30000
        }
    }
}

/**
 * Snapshot of the sole active 3D host session managed by [KoolHostController].
 */
data class KoolHostSession(
    val launchNumber: Long = 0L,
    val host: KoolIslandHost? = null,
    val failureState: IslandHostFailureState = IslandHostFailureState()
)

/**
 * Single authoritative owner of the process's sole [KoolIslandHost] and [KoolContextAndroid] (H1, H2, H3).
 *
 * Guarantees:
 * - Exactly ONE host owner (`KoolPersistentSurfaceHost`, or inline host when unmounted) owns creation
 *   and disposal at any time. `KoolVoxelIslandRenderer` observes [session] instead of racing on its own.
 * - Ordinary recompositions NEVER recreate the host or EGL surface.
 * - Activity destruction / host disposal cleanly retires the old `KoolContextAndroid` via `onDestroy()`
 *   without touching dead GL handles, so the next Activity launch starts a genuinely fresh host & EGLContext.
 * - In-place EGL context loss (background GPU reclaim while surface remains attached) triggers a
 *   recoverable host rebuild (preserving camera & latest island snapshot) instead of latching 2D fallback.
 * - Failure state lives per host generation and resets on every genuinely new host creation.
 */
object KoolHostController {
    const val DIAG_TAG = "IslandRendererDiag"

    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()

    private val _session = MutableStateFlow(KoolHostSession())
    val session: StateFlow<KoolHostSession> = _session.asStateFlow()

    private var launchCounter: Long = 0L
    private var generationCounter: Long = 0L
    private var activeOwnerToken: Any? = null
    private var activeHost: KoolIslandHost? = null
    private var activeContainer: ViewGroup? = null
    private var appContextRef: Context? = null
    private var failureState: IslandHostFailureState = IslandHostFailureState()
    private var hostStartedAtMs: Long = 0L
    private var lastSurfaceVisible: Boolean = false

    private val sharedOrbitCamera = VoxelOrbitCamera()

    @Volatile
    private var latestSnapshot: VoxelRenderSnapshot? = null

    internal fun rememberLatestSnapshot(snapshot: VoxelRenderSnapshot) {
        latestSnapshot = snapshot
    }

    fun logSelectionDecision(
        highGraphicPref: Boolean,
        supportsOpenGlEs3: Boolean
    ) {
        val selected = IslandRendererSelector.select(highGraphicPref, supportsOpenGlEs3)
        val fallback = IslandRendererSelector.fallbackReasonForSelection(highGraphicPref, supportsOpenGlEs3)
        val snap = _session.value
        val diag = IslandLaunchDiagnostic(
            launchNumber = snap.launchNumber,
            hostGenerationId = snap.failureState.generationId,
            selectedRenderer = selected,
            highGraphicPref = highGraphicPref,
            supportsOpenGlEs3 = supportsOpenGlEs3,
            lifecycleState = snap.failureState.lifecycleState,
            eglInitResult = snap.failureState.eglInitResult,
            firstFrameTimestampMs = snap.failureState.firstFrameTimestampMs,
            firstFrameLatencyMs = snap.failureState.firstFrameTimestampMs?.let { ts ->
                if (hostStartedAtMs > 0L) (ts - hostStartedAtMs).coerceAtLeast(0L) else null
            },
            fallbackReason = if (fallback != IslandFallbackReason.NONE) fallback else snap.failureState.fallbackReason
        )
        Log.i(DIAG_TAG, diag.formatLogLine("RENDERER_SELECTED"))
    }

    /**
     * Acquires or returns the single active [KoolIslandHost] for [ownerToken].
     *
     * - Same [ownerToken] with a healthy host: returns existing host (recomposition safe).
     * - New [ownerToken] (e.g. Activity relaunch or High Graphics toggled OFF -> ON): cleanly
     *   retires any stale host from a prior Activity, resets failure state, and creates a fresh host.
     */
    fun acquireForOwner(
        context: Context,
        ownerToken: Any
    ): KoolIslandHost? = synchronized(lock) {
        val appCtx = context.applicationContext
        appContextRef = appCtx

        // Same live owner: never recreate on ordinary recomposition
        if (activeOwnerToken === ownerToken) {
            val current = activeHost
            if (current != null && !current.isRetired && !failureState.shouldUseEmergency2dFallback) {
                return current
            }
            if (failureState.shouldUseEmergency2dFallback) {
                return null
            }
        }

        // Genuinely new owner (new launch or re-mount after High Graphics toggle)
        val es3Supported = KoolIslandHost.supportsOpenGlEs3(appCtx)
        launchCounter += 1L
        activeOwnerToken = ownerToken

        // Cleanly retire any leftover host from a previous Activity / owner
        retireCurrentHostLocked()

        if (!es3Supported) {
            val (nextState, _) = failureState.startFreshGeneration(++generationCounter)
                .onEvent(GlFailureCategory.FATAL_UNSUPPORTED_ES3, "Device does not report OpenGL ES 3")
            failureState = nextState
            _session.value = KoolHostSession(
                launchNumber = launchCounter,
                host = null,
                failureState = failureState
            )
            emitDiagLocked("HOST_UNSUPPORTED_ES3", highGraphicPref = true, supportsEs3 = false)
            return null
        }

        val nextGen = ++generationCounter
        failureState = failureState.startFreshGeneration(nextGen)
        return createAndInstallHostLocked(
            appCtx = appCtx,
            generationId = nextGen,
            eventName = "HOST_ACQUIRED"
        )
    }

    fun attachContainer(ownerToken: Any, container: ViewGroup, surfaceVisible: Boolean) {
        synchronized(lock) {
            if (activeOwnerToken !== ownerToken) return
            activeContainer = container
            lastSurfaceVisible = surfaceVisible
            val host = activeHost ?: return
            if (!host.isRetired && !failureState.shouldUseEmergency2dFallback) {
                host.attachTo(container)
                host.setSurfaceVisible(surfaceVisible)
                if (surfaceVisible) {
                    host.requestFrameNow()
                }
            }
        }
    }

    fun updateSurfaceVisibility(ownerToken: Any, surfaceVisible: Boolean) {
        synchronized(lock) {
            if (activeOwnerToken !== ownerToken) return
            lastSurfaceVisible = surfaceVisible
            val host = activeHost ?: return
            if (!host.isRetired) {
                host.setSurfaceVisible(surfaceVisible)
            }
        }
    }

    /**
     * Called when the sole surface owner leaves composition (Activity destruction or user turned
     * High Graphic Island OFF). Cleanly retires the KoolContext so no dead-context `GLSurfaceView`
     * survives into the next launch.
     */
    fun releaseOwner(ownerToken: Any, container: ViewGroup?) {
        synchronized(lock) {
            if (activeOwnerToken !== ownerToken) return
            if (container != null && activeContainer === container) {
                activeContainer = null
            }
            activeOwnerToken = null
            val hadHost = activeHost != null
            retireCurrentHostLocked()
            if (hadHost) {
                val (nextState, _) = failureState.onEvent(
                    GlFailureCategory.RECOVERABLE_SURFACE_DETACHED,
                    "Host owner disposed (Activity close or High Graphics turned off)"
                )
                failureState = nextState
                _session.value = KoolHostSession(
                    launchNumber = launchCounter,
                    host = null,
                    failureState = failureState
                )
                emitDiagLocked("HOST_RETIRED_ON_DISPOSE", highGraphicPref = true, supportsEs3 = true)
            }
        }
    }

    /**
     * Invoked from the GL thread when `onSurfaceCreated` sees a brand-new `EGLContext` while the
     * surface is still attached (recoverable background GPU reclaim / display reconfiguration).
     */
    internal fun onRecoverableContextLost(host: KoolIslandHost, reason: String) {
        mainHandler.post {
            synchronized(lock) {
                if (host !== activeHost || host.isRetired) return@synchronized
                val (nextState, action) = failureState.onEvent(
                    GlFailureCategory.RECOVERABLE_CONTEXT_LOST,
                    reason
                )
                failureState = nextState
                handleRecoveryActionLocked(action, reason, recoveryEvent = "CONTEXT_RECOVERY_REBUILT")
            }
        }
    }

    /**
     * Invoked by the progress-based watchdog when no frames advance after EGL init completed.
     * Attempts a clean recoverable host rebuild first; only enters emergency 2D fallback if
     * recovery budget is exhausted.
     */
    fun onWatchdogStall(host: KoolIslandHost, detail: String) {
        mainHandler.post {
            synchronized(lock) {
                if (host !== activeHost || host.isRetired) return@synchronized
                val (nextState, action) = failureState.onEvent(
                    GlFailureCategory.RECOVERABLE_RENDER_STALL,
                    detail
                )
                failureState = nextState
                handleRecoveryActionLocked(action, detail, recoveryEvent = "WATCHDOG_RECOVERY_REBUILT")
            }
        }
    }

    private fun onHostSurfaceReady(host: KoolIslandHost) {
        mainHandler.post {
            synchronized(lock) {
                if (host !== activeHost || host.isRetired) return@synchronized
                failureState = failureState.onEglSurfaceReady()
                _session.value = KoolHostSession(
                    launchNumber = launchCounter,
                    host = host,
                    failureState = failureState
                )
                emitDiagLocked("EGL_SURFACE_READY", highGraphicPref = true, supportsEs3 = true)
            }
        }
    }

    private fun onHostFirstFrameDrawn(host: KoolIslandHost, timestampMs: Long) {
        mainHandler.post {
            synchronized(lock) {
                if (host !== activeHost || host.isRetired) return@synchronized
                failureState = failureState.onFrameRendered(timestampMs)
                _session.value = KoolHostSession(
                    launchNumber = launchCounter,
                    host = host,
                    failureState = failureState
                )
                emitDiagLocked("FIRST_FRAME_DRAWN", highGraphicPref = true, supportsEs3 = true)
            }
        }
    }

    private fun onHostFatalError(host: KoolIslandHost, error: Throwable) {
        mainHandler.post {
            synchronized(lock) {
                if (host !== activeHost || host.isRetired) return@synchronized
                val detail = "${error.javaClass.simpleName}: ${error.message.orEmpty()}"
                val (nextState, _) = failureState.onEvent(
                    GlFailureCategory.FATAL_DRIVER_OR_INIT,
                    detail
                )
                failureState = nextState
                retireCurrentHostLocked()
                _session.value = KoolHostSession(
                    launchNumber = launchCounter,
                    host = null,
                    failureState = failureState
                )
                emitDiagLocked("FATAL_FALLBACK_ENTERED", highGraphicPref = true, supportsEs3 = true, detail = detail)
            }
        }
    }

    private fun handleRecoveryActionLocked(
        action: RecoveryAction,
        detail: String,
        recoveryEvent: String
    ) {
        when (action) {
            RecoveryAction.RECREATE_HOST -> {
                val appCtx = appContextRef
                val owner = activeOwnerToken
                val container = activeContainer
                retireCurrentHostLocked()
                if (appCtx == null || owner == null) {
                    _session.value = KoolHostSession(
                        launchNumber = launchCounter,
                        host = null,
                        failureState = failureState
                    )
                    return
                }
                val nextGen = ++generationCounter
                failureState = failureState.beginRecoveryGeneration(nextGen)
                val rebuilt = createAndInstallHostLocked(
                    appCtx = appCtx,
                    generationId = nextGen,
                    eventName = recoveryEvent
                )
                if (rebuilt != null && container != null) {
                    rebuilt.attachTo(container)
                    rebuilt.setSurfaceVisible(lastSurfaceVisible)
                    if (lastSurfaceVisible) {
                        rebuilt.requestFrameNow()
                    }
                }
            }

            RecoveryAction.ENTER_FATAL_FALLBACK -> {
                retireCurrentHostLocked()
                _session.value = KoolHostSession(
                    launchNumber = launchCounter,
                    host = null,
                    failureState = failureState
                )
                emitDiagLocked("FATAL_FALLBACK_ENTERED", highGraphicPref = true, supportsEs3 = true, detail = detail)
            }

            RecoveryAction.RETIRE_UNTIL_NEXT_ATTACH,
            RecoveryAction.NONE -> Unit
        }
    }

    private fun createAndInstallHostLocked(
        appCtx: Context,
        generationId: Long,
        eventName: String
    ): KoolIslandHost? {
        hostStartedAtMs = SystemClock.elapsedRealtime()
        // Guarantee no prior KoolContext remains registered before creating a fresh one.
        if (KoolSystem.isContextCreated) {
            runCatching { (KoolSystem.getContextOrNull() as? KoolContextAndroid)?.onDestroy() }
            clearKoolSystemDefaultContextAfterDestroy()
        }

        val created = runCatching {
            val errorFlow = MutableStateFlow(false)
            var hostRef: KoolIslandHost? = null
            val safeView = SafeKoolSurfaceView(
                context = appCtx,
                onFrameTimeMs = { ms, now -> hostRef?.onMeasuredFrameTime(ms, now) },
                onSurfaceReady = { hostRef?.onSurfaceReadyFromGl() },
                onRecoverableContextLost = { reason ->
                    hostRef?.let { onRecoverableContextLost(it, reason) }
                },
                onFatalGlError = { err ->
                    errorFlow.value = true
                    hostRef?.let { onHostFatalError(it, err) }
                }
            )
            val koolCtx = createKoolContext(
                KoolConfigAndroid(
                    appContext = appCtx,
                    numSamples = 1,
                    surfaceView = safeView
                )
            )
            KoolIslandHost(
                appContext = appCtx,
                generationId = generationId,
                koolContext = koolCtx,
                orbitCamera = sharedOrbitCamera,
                errorState = errorFlow,
                onSurfaceReadyCallback = { hostRef?.let { onHostSurfaceReady(it) } },
                onFirstFrameCallback = { ts -> hostRef?.let { onHostFirstFrameDrawn(it, ts) } },
                onFatalErrorCallback = { err -> hostRef?.let { onHostFatalError(it, err) } }
            ).also { host ->
                hostRef = host
                latestSnapshot?.let { host.updateState(it) }
            }
        }

        val newHost = created.getOrNull()
        if (newHost == null) {
            val err = created.exceptionOrNull() ?: IllegalStateException("Failed to create KoolIslandHost")
            Log.e(DIAG_TAG, "Failed to initialize KoolIslandHost gen=$generationId", err)
            val (nextState, _) = failureState.onEvent(
                GlFailureCategory.FATAL_DRIVER_OR_INIT,
                "${err.javaClass.simpleName}: ${err.message.orEmpty()}"
            )
            failureState = nextState
            activeHost = null
            _session.value = KoolHostSession(
                launchNumber = launchCounter,
                host = null,
                failureState = failureState
            )
            emitDiagLocked("HOST_CREATE_FAILED", highGraphicPref = true, supportsEs3 = true, detail = err.message)
            return null
        }

        activeHost = newHost
        _session.value = KoolHostSession(
            launchNumber = launchCounter,
            host = newHost,
            failureState = failureState
        )
        emitDiagLocked(eventName, highGraphicPref = true, supportsEs3 = true)
        return newHost
    }

    private fun retireCurrentHostLocked() {
        val old = activeHost
        activeHost = null
        if (old != null) {
            old.retireWithoutDeadGlCalls()
            clearKoolSystemDefaultContextAfterDestroy()
        }
    }

    /**
     * Kool 0.19.0's `KoolContextAndroid.onDestroy()` invokes `KoolSystem`'s shutdown listener
     * (clearing `initConfig`, `isInitialized`, and `BackendStats`), but omits clearing
     * `KoolSystem.defaultContext`, which otherwise causes `KoolContextAndroid.<init>` to throw
     * `"KoolContext was already created"` on subsequent launches/context-loss recoveries.
     *
     * MUST ONLY be invoked immediately after `koolContext.onDestroy()`.
     */
    private fun clearKoolSystemDefaultContextAfterDestroy() {
        runCatching {
            val field = KoolSystem::class.java.getDeclaredField("defaultContext")
            field.isAccessible = true
            field.set(null, null)
        }.onFailure { err ->
            Log.w(DIAG_TAG, "Unable to clear KoolSystem.defaultContext after onDestroy()", err)
        }
    }

    private fun emitDiagLocked(
        event: String,
        highGraphicPref: Boolean,
        supportsEs3: Boolean,
        detail: String? = null
    ) {
        val selected = IslandRendererSelector.select(highGraphicPref, supportsEs3)
        val firstTs = failureState.firstFrameTimestampMs
        val latency = if (firstTs != null && hostStartedAtMs > 0L) {
            (firstTs - hostStartedAtMs).coerceAtLeast(0L)
        } else {
            null
        }
        val diag = IslandLaunchDiagnostic(
            launchNumber = launchCounter,
            hostGenerationId = failureState.generationId,
            selectedRenderer = selected,
            highGraphicPref = highGraphicPref,
            supportsOpenGlEs3 = supportsEs3,
            lifecycleState = failureState.lifecycleState,
            eglInitResult = failureState.eglInitResult,
            firstFrameTimestampMs = firstTs,
            firstFrameLatencyMs = latency,
            fallbackReason = failureState.fallbackReason,
            detail = detail ?: failureState.lastDiagnosticMessage
        )
        if (failureState.shouldUseEmergency2dFallback) {
            Log.w(DIAG_TAG, diag.formatLogLine(event))
        } else {
            Log.i(DIAG_TAG, diag.formatLogLine(event))
        }
    }
}

