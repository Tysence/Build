package com.example.ui.island.effects

import android.content.Context
import android.os.PowerManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.domain.TimeOfDay
import com.example.domain.WeatherState
import com.example.ui.island.voxel.VoxelOrbitCamera
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Transparent Compose-native 2D atmospheric sky & effects overlay layered above the Kool 3D surface.
 *
 * - Never creates a second OpenGL surface.
 * - Never intercepts touch events (all taps, pinch zoom, and pan stay on the camera).
 * - Renders upper-sky atmospheric glow, twinkling night/dusk stars, drifting stylized multi-puff
 *   clouds reacting to [timeOfDay] & [weather], crisp dp-scaled soaring sea birds, and world-projected
 *   dust puffs, coin/energy sparkles, level-up starbursts, and gravity-bouncing golden coins.
 * - Synchronized to Android's Choreographer VSync via [withFrameNanos] for frame-rate-independent
 *   motion across 60Hz/90Hz/120Hz displays, and pauses completely when no effect is active,
 *   Island tab is hidden, Build is not resumed, or the screen is off.
 */
@Composable
fun IslandEffectsOverlay(
    engine: IslandEffectsEngine,
    orbitCamera: VoxelOrbitCamera,
    viewportSize: IntSize,
    timeOfDay: TimeOfDay,
    weather: WeatherState = WeatherState.SUNNY,
    ambientEnabled: Boolean,
    isVisibleAndResumed: Boolean,
    triggerSignal: Int,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val powerManager = remember(context) {
        context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    }

    // Reusable draw-phase scratch objects so bird rendering performs zero Path/Stroke/projection churn per frame
    val birdWingPath = remember { Path() }
    val birdProjection = remember { BirdCameraProjection() }
    val birdStrokeCache = remember { BirdStrokeCache() }

    var frameTimestampNanos by remember { mutableLongStateOf(0L) }

    // Key avoids cancelling/restarting the VSync loop on transient triggerSignal pulses while ambient birds
    // are already running, while still waking the loop immediately when ambientEnabled is false.
    val wakeKey = if (ambientEnabled) 0 else triggerSignal

    // VSync-aligned frame loop running ONLY when visible, resumed, screen on, AND effects/birds are active
    LaunchedEffect(ambientEnabled, isVisibleAndResumed, wakeKey) {
        if (!isVisibleAndResumed) {
            engine.setAmbientBirdsEnabled(ambientEnabled)
            return@LaunchedEffect
        }
        engine.onIslandSessionOpened(
            ambientEnabled = ambientEnabled,
            cameraAzimuthDeg = orbitCamera.azimuthDeg
        )

        var screenOn = powerManager?.isInteractive != false
        if (!engine.shouldTick(ambientEnabled, isVisibleAndResumed, screenOn)) {
            return@LaunchedEffect
        }

        var lastFrameNanos = 0L
        var lastPowerCheckNanos = 0L

        while (isActive) {
            val frameTimeNanos = withFrameNanos { it }

            // Throttle PowerManager Binder IPC to ~2 Hz; ON_PAUSE/ON_STOP already stops the loop immediately on screen off.
            if (lastPowerCheckNanos == 0L || (frameTimeNanos - lastPowerCheckNanos) >= POWER_CHECK_INTERVAL_NANOS) {
                screenOn = powerManager?.isInteractive != false
                lastPowerCheckNanos = frameTimeNanos
            }
            if (!engine.shouldTick(ambientEnabled, isVisibleAndResumed, screenOn)) {
                break
            }

            if (lastFrameNanos == 0L) {
                // Anchor clock on first VSync after start/resume without injecting a synthetic position jump
                lastFrameNanos = frameTimeNanos
                frameTimestampNanos = frameTimeNanos
                continue
            }

            val deltaNanos = frameTimeNanos - lastFrameNanos
            lastFrameNanos = frameTimeNanos
            if (deltaNanos > 0L) {
                val dtSec = (deltaNanos * NANOS_TO_SECONDS).toFloat()
                    .coerceAtMost(IslandEffectsEngine.MAX_STEP_DT_SEC)
                engine.step(dtSec, ambientEnabled, orbitCamera.azimuthDeg)
                frameTimestampNanos = frameTimeNanos
            }
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        // Read frameTimestampNanos exclusively in Draw phase so Compose skips recomposition/layout on every frame
        @Suppress("UNUSED_VARIABLE")
        val drawFrameNanos = frameTimestampNanos

        val vw = if (viewportSize.width > 1) viewportSize.width.toFloat() else size.width
        val vh = if (viewportSize.height > 1) viewportSize.height.toFloat() else size.height
        if (vw <= 1f || vh <= 1f) return@Canvas
        val clockSec = if (ambientEnabled) engine.ambientClockSec else 6f

        // 0. Twinkling night / dusk stars in the upper sky (hidden when cloudy)
        if ((timeOfDay == TimeOfDay.NIGHT || timeOfDay == TimeOfDay.DUSK) && weather != WeatherState.CLOUDY) {
            drawUpperSkyStars(
                timeOfDay = timeOfDay,
                clockSec = clockSec,
                vw = vw,
                vh = vh
            )
        }

        // 1. World-projected soaring sea birds circling directly above the 3D island.
        // Guarded on isVisibleAndResumed so birds vanish immediately when leaving Island
        // and no stale bird frames can draw during navigation exit transitions.
        if (isVisibleAndResumed && ambientEnabled && engine.birds.isNotEmpty()) {
            val (birdStroke, birdRim) = when (timeOfDay) {
                TimeOfDay.NIGHT -> Color(0xCCD4E8FF) to Color(0x55FFFFFF)
                TimeOfDay.DUSK -> Color(0xE02E1D34) to Color(0x70FFBE92)
                TimeOfDay.DAWN -> Color(0xE03A2838) to Color(0x70FFE0BD)
                TimeOfDay.DAY -> Color(0xE816324B) to Color(0xAAFFFFFF)
            }
            val zoomScale = (VoxelOrbitCamera.DEFAULT_DISTANCE / orbitCamera.distance.coerceAtLeast(6f))
                .coerceIn(0.65f, 1.55f)
            birdProjection.updateFrom(orbitCamera, vw, vh)
            birdStrokeCache.update(
                rimWidthPx = (3.0f * zoomScale).coerceIn(2f, 4f).dp.toPx(),
                bodyWidthPx = (1.75f * zoomScale).coerceIn(1.3f, 2.5f).dp.toPx()
            )
            val birds = engine.birds
            for (i in 0 until birds.size) {
                val bird = birds[i]
                val wx = bird.worldX()
                val wy = bird.worldY()
                val wz = bird.worldZ()
                if (!birdProjection.project(wx, wy, wz)) continue
                val screenX = birdProjection.outX
                val screenY = birdProjection.outY

                // Project small look-ahead point along analytic velocity for smooth turn banking
                val bankRad = if (
                    birdProjection.project(
                        wx + bird.velocityX() * BIRD_TANGENT_LOOKAHEAD_SEC,
                        wy + bird.velocityY() * BIRD_TANGENT_LOOKAHEAD_SEC,
                        wz + bird.velocityZ() * BIRD_TANGENT_LOOKAHEAD_SEC
                    )
                ) {
                    val svx = birdProjection.outX - screenX
                    val svy = birdProjection.outY - screenY
                    val speedSq = svx * svx + svy * svy
                    if (speedSq > 1e-4f) ((svx * svy) / speedSq) * MAX_BIRD_BANK_RAD else 0f
                } else {
                    0f
                }

                val hasShadow = birdProjection.project(wx, 0.08f, wz)
                val shadowX = birdProjection.outX
                val shadowY = birdProjection.outY

                drawProjectedIslandBird(
                    screenX = screenX,
                    screenY = screenY,
                    hasShadow = hasShadow,
                    shadowX = shadowX,
                    shadowY = shadowY,
                    bankRad = bankRad,
                    bird = bird,
                    zoomScale = zoomScale,
                    color = birdStroke,
                    rimColor = birdRim,
                    wingPath = birdWingPath,
                    rimStroke = birdStrokeCache.rimStroke,
                    bodyStroke = birdStrokeCache.bodyStroke
                )
            }
        }

        // 2. World-projected dust puffs, coin/energy sparkles, and level-up stars
        for (p in engine.particles) {
            val screenAnchor = orbitCamera.worldToScreen(p.anchorWorld, vw, vh) ?: continue
            val px = screenAnchor.first + p.offsetX
            val py = screenAnchor.second + p.offsetY
            val alpha = (1f - p.progress).coerceIn(0f, 1f)
            if (alpha <= 0.02f) continue

            when (p.kind) {
                EffectParticleKind.DUST_PUFF -> {
                    val radius = p.baseSizePx * (0.65f + p.progress * 0.85f)
                    drawCircle(
                        color = Color(p.colorArgb).copy(alpha = alpha * 0.62f),
                        radius = radius,
                        center = Offset(px, py)
                    )
                }
                EffectParticleKind.COIN_SPARKLE -> {
                    drawFourPointStar(
                        center = Offset(px, py),
                        outerRadius = p.baseSizePx * (1.05f - p.progress * 0.35f),
                        color = Color(p.colorArgb).copy(alpha = alpha)
                    )
                }
                EffectParticleKind.ENERGY_SPARKLE -> {
                    drawEnergyDiamond(
                        center = Offset(px, py),
                        radius = p.baseSizePx * (1.0f - p.progress * 0.3f),
                        color = Color(p.colorArgb).copy(alpha = alpha)
                    )
                }
                EffectParticleKind.LEVEL_UP_STAR -> {
                    drawFourPointStar(
                        center = Offset(px, py),
                        outerRadius = p.baseSizePx * (1.15f - p.progress * 0.35f),
                        color = Color(p.colorArgb).copy(alpha = alpha)
                    )
                }
            }
        }

        // 3. Falling coins with 2D gravity & ground bounce shadows
        for (coin in engine.fallingCoins) {
            val screenAnchor = orbitCamera.worldToScreen(coin.anchorWorld, vw, vh) ?: continue
            val groundX = screenAnchor.first + coin.offsetX
            val groundY = screenAnchor.second
            val coinY = groundY + coin.offsetY
            val lifeFrac = (coin.ageSec / coin.maxAgeSec).coerceIn(0f, 1f)
            val fadeAlpha = if (lifeFrac > 0.72f) {
                ((1f - lifeFrac) / 0.28f).coerceIn(0f, 1f)
            } else {
                1f
            }
            if (fadeAlpha <= 0.02f) continue

            // Soft ground shadow shrinking slightly with altitude
            val altFactor = (1f - (abs(coin.offsetY) / 140f)).coerceIn(0.35f, 1f)
            drawOval(
                color = Color.Black.copy(alpha = 0.24f * fadeAlpha * altFactor),
                topLeft = Offset(groundX - coin.radiusPx * altFactor, groundY - 2.2f),
                size = Size(coin.radiusPx * 2f * altFactor, 4.4f)
            )

            // Spinning golden coin vector disc
            val widthScale = (0.32f + 0.68f * abs(cos(coin.spinRad)))
            val rx = coin.radiusPx * widthScale
            val ry = coin.radiusPx
            drawOval(
                color = Color(0xFFE09F1F).copy(alpha = fadeAlpha),
                topLeft = Offset(groundX - rx, coinY - ry),
                size = Size(rx * 2f, ry * 2f)
            )
            drawOval(
                color = Color(0xFFFFE066).copy(alpha = fadeAlpha),
                topLeft = Offset(groundX - rx * 0.72f, coinY - ry * 0.72f),
                size = Size(rx * 1.44f, ry * 1.44f)
            )
        }
    }
}

private fun DrawScope.drawUpperSkyStars(
    timeOfDay: TimeOfDay,
    clockSec: Float,
    vw: Float,
    vh: Float
) {
    val baseAlpha = if (timeOfDay == TimeOfDay.NIGHT) 0.88f else 0.42f
    val starCount = 18
    for (i in 0 until starCount) {
        val nx = ((i * 0.193f + 0.06f) % 0.92f) + 0.04f
        val ny = 0.03f + ((i * 0.087f) % 0.16f)
        val twinkle = 0.55f + 0.45f * sin(clockSec * (1.8f + (i % 4) * 0.6f) + i * 1.7f)
        val r = (1.1f + (i % 3) * 0.55f).dp.toPx()
        drawCircle(
            color = Color(0xFFFFF8DC).copy(alpha = (baseAlpha * twinkle).coerceIn(0f, 1f)),
            radius = r,
            center = Offset(nx * vw, ny * vh)
        )
    }
}

private fun DrawScope.drawProjectedIslandBird(
    screenX: Float,
    screenY: Float,
    hasShadow: Boolean,
    shadowX: Float,
    shadowY: Float,
    bankRad: Float,
    bird: SkyBird,
    zoomScale: Float,
    color: Color,
    rimColor: Color,
    wingPath: Path,
    rimStroke: Stroke,
    bodyStroke: Stroke
) {
    val span = (bird.wingSpanDp * zoomScale).dp.toPx()

    // Soft tiny gliding shadow directly on the island/water beneath each soaring bird
    if (hasShadow) {
        val sr = span * 0.42f
        drawOval(
            color = Color.Black.copy(alpha = 0.13f),
            topLeft = Offset(shadowX - sr, shadowY - sr * 0.42f),
            size = Size(sr * 2f, sr * 0.84f)
        )
    }

    val cx = screenX
    val cy = screenY + sin(bird.flapPhaseRad * 0.5f) * (2.2f * zoomScale).dp.toPx()
    val flapLift = sin(bird.flapPhaseRad) * (span * 0.44f)
    val tipRelY = -flapLift - (1.0f * zoomScale).dp.toPx()
    val archRelY = -(3.2f * zoomScale).dp.toPx() - flapLift * 0.25f

    val cosB = cos(bankRad)
    val sinB = sin(bankRad)
    val halfSpanCtrl = span * 0.44f

    val leftTipX = cx + (-span * cosB - tipRelY * sinB)
    val leftTipY = cy + (-span * sinB + tipRelY * cosB)
    val leftCtrlX = cx + (-halfSpanCtrl * cosB - archRelY * sinB)
    val leftCtrlY = cy + (-halfSpanCtrl * sinB + archRelY * cosB)
    val rightCtrlX = cx + (halfSpanCtrl * cosB - archRelY * sinB)
    val rightCtrlY = cy + (halfSpanCtrl * sinB + archRelY * cosB)
    val rightTipX = cx + (span * cosB - tipRelY * sinB)
    val rightTipY = cy + (span * sinB + tipRelY * cosB)

    wingPath.reset()
    wingPath.moveTo(leftTipX, leftTipY)
    wingPath.quadraticTo(leftCtrlX, leftCtrlY, cx, cy)
    wingPath.quadraticTo(rightCtrlX, rightCtrlY, rightTipX, rightTipY)

    // Subtle sunlit top rim for crisp readability over both bright island tiles and sea
    drawPath(
        path = wingPath,
        color = rimColor,
        style = rimStroke
    )
    drawPath(
        path = wingPath,
        color = color,
        style = bodyStroke
    )
}

/**
 * Reusable per-frame camera projection cache matching [VoxelOrbitCamera.worldToScreen]
 * identically while avoiding repeated lock acquisitions, trig calls, and heap allocations per bird.
 */
private class BirdCameraProjection {
    private var eyeX = 0f
    private var eyeY = 0f
    private var eyeZ = 0f
    private var fwdX = 0f
    private var fwdY = 0f
    private var fwdZ = -1f
    private var rightX = 1f
    private var rightY = 0f
    private var rightZ = 0f
    private var upX = 0f
    private var upY = 1f
    private var upZ = 0f
    private var halfW = 0.5f
    private var halfH = 0.5f
    private var scale = 1f

    var outX = 0f
        private set
    var outY = 0f
        private set

    fun updateFrom(camera: VoxelOrbitCamera, viewportWidth: Float, viewportHeight: Float) {
        val w = viewportWidth.coerceAtLeast(1f)
        val h = viewportHeight.coerceAtLeast(1f)
        val eye = camera.computeEyePosition()
        val lookAt = camera.computeLookAt()

        eyeX = eye.x
        eyeY = eye.y
        eyeZ = eye.z

        val dx = lookAt.x - eye.x
        val dy = lookAt.y - eye.y
        val dz = lookAt.z - eye.z
        val fwdLen = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-6f)
        fwdX = dx / fwdLen
        fwdY = dy / fwdLen
        fwdZ = dz / fwdLen

        // right = normalize(cross(fwd, worldUp(0, 1, 0))) = normalize(-fwdZ, 0, fwdX)
        val rLen = sqrt(fwdZ * fwdZ + fwdX * fwdX).coerceAtLeast(1e-6f)
        rightX = -fwdZ / rLen
        rightY = 0f
        rightZ = fwdX / rLen

        // up = cross(right, fwd)
        upX = -rightZ * fwdY
        upY = rightZ * fwdX - rightX * fwdZ
        upZ = rightX * fwdY

        halfW = w * 0.5f
        halfH = h * 0.5f
        scale = halfH * INV_TAN_HALF_FOV
    }

    fun project(wx: Float, wy: Float, wz: Float): Boolean {
        val rx = wx - eyeX
        val ry = wy - eyeY
        val rz = wz - eyeZ

        val viewZ = rx * fwdX + ry * fwdY + rz * fwdZ
        if (viewZ <= 0.1f) return false

        val invZ = 1f / viewZ
        val viewX = rx * rightX + ry * rightY + rz * rightZ
        val viewY = rx * upX + ry * upY + rz * upZ

        outX = halfW + (viewX * invZ) * scale
        outY = halfH - (viewY * invZ) * scale
        return true
    }

    companion object {
        private val INV_TAN_HALF_FOV: Float =
            1f / tan((VoxelOrbitCamera.DEFAULT_FOV_Y_DEG * 0.5f) * (PI / 180.0).toFloat())
    }
}

/**
 * Reuses bird wing [Stroke] instances across frames while zoom level is steady.
 */
private class BirdStrokeCache {
    private var lastRimWidthPx = -1f
    private var lastBodyWidthPx = -1f
    var rimStroke: Stroke = Stroke(width = 3f, cap = StrokeCap.Round)
        private set
    var bodyStroke: Stroke = Stroke(width = 1.75f, cap = StrokeCap.Round)
        private set

    fun update(rimWidthPx: Float, bodyWidthPx: Float) {
        if (abs(rimWidthPx - lastRimWidthPx) > 0.05f) {
            lastRimWidthPx = rimWidthPx
            rimStroke = Stroke(width = rimWidthPx, cap = StrokeCap.Round)
        }
        if (abs(bodyWidthPx - lastBodyWidthPx) > 0.05f) {
            lastBodyWidthPx = bodyWidthPx
            bodyStroke = Stroke(width = bodyWidthPx, cap = StrokeCap.Round)
        }
    }
}

private fun DrawScope.drawFourPointStar(
    center: Offset,
    outerRadius: Float,
    color: Color
) {
    val inner = outerRadius * 0.34f
    val p = Path().apply {
        moveTo(center.x, center.y - outerRadius)
        lineTo(center.x + inner, center.y - inner)
        lineTo(center.x + outerRadius, center.y)
        lineTo(center.x + inner, center.y + inner)
        lineTo(center.x, center.y + outerRadius)
        lineTo(center.x - inner, center.y + inner)
        lineTo(center.x - outerRadius, center.y)
        lineTo(center.x - inner, center.y - inner)
        close()
    }
    drawPath(p, color)
}

private fun DrawScope.drawEnergyDiamond(
    center: Offset,
    radius: Float,
    color: Color
) {
    val p = Path().apply {
        moveTo(center.x, center.y - radius * 1.25f)
        lineTo(center.x + radius * 0.75f, center.y)
        lineTo(center.x, center.y + radius * 1.25f)
        lineTo(center.x - radius * 0.75f, center.y)
        close()
    }
    drawPath(p, color)
}

/**
 * Interactive floating Compass dial for rotating the island camera direction in 90-degree steps.
 * - Tap: rotates clockwise by 90 degrees (N -> E -> S -> W -> N).
 * - Long press: resets camera direction, pan, and zoom back to the default North view.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun IslandCompassButton(
    headingDeg: Float,
    cardinalLabel: String,
    contentDescriptionText: String,
    onRotateClick: () -> Unit,
    onResetLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val animatedNeedleDeg by animateFloatAsState(
        targetValue = -headingDeg,
        animationSpec = spring(
            dampingRatio = 0.72f,
            stiffness = 380f
        ),
        label = "island_compass_needle"
    )

    Box(
        modifier = modifier
            .size(50.dp)
            .clip(CircleShape)
            .background(cs.surfaceContainerLow.copy(alpha = 0.92f))
            .border(1.dp, cs.outlineVariant.copy(alpha = 0.55f), CircleShape)
            .semantics { contentDescription = contentDescriptionText }
            .combinedClickable(
                onClick = onRotateClick,
                onLongClick = onResetLongClick
            )
            .testTag("island_compass_button"),
        contentAlignment = Alignment.Center
    ) {
        val northColor = Color(0xFFE5534B)
        val southColor = cs.onSurfaceVariant.copy(alpha = 0.45f)
        val ringTickColor = cs.onSurfaceVariant.copy(alpha = 0.28f)
        val centerPinColor = cs.onSurface

        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val r = size.minDimension * 0.40f

            // Subtle cardinal tick marks around compass bezel
            for (i in 0 until 4) {
                val angle = i * (PI / 2.0)
                val cosA = cos(angle).toFloat()
                val sinA = sin(angle).toFloat()
                drawLine(
                    color = ringTickColor,
                    start = Offset(cx + cosA * (r * 0.78f), cy + sinA * (r * 0.78f)),
                    end = Offset(cx + cosA * r, cy + sinA * r),
                    strokeWidth = 1.6f,
                    cap = StrokeCap.Round
                )
            }

            // Rotating North/South compass needle
            val rad = (animatedNeedleDeg * PI / 180.0).toFloat()
            val nx = sin(rad)
            val ny = -cos(rad)
            val px = cos(rad)
            val py = sin(rad)
            val tipLen = r * 0.76f
            val halfBase = r * 0.22f

            val northPath = Path().apply {
                moveTo(cx + nx * tipLen, cy + ny * tipLen)
                lineTo(cx + px * halfBase, cy + py * halfBase)
                lineTo(cx - px * halfBase, cy - py * halfBase)
                close()
            }
            val southPath = Path().apply {
                moveTo(cx - nx * tipLen, cy - ny * tipLen)
                lineTo(cx + px * halfBase, cy + py * halfBase)
                lineTo(cx - px * halfBase, cy - py * halfBase)
                close()
            }
            drawPath(northPath, color = northColor)
            drawPath(southPath, color = southColor)
            drawCircle(color = centerPinColor, radius = 2.6f, center = Offset(cx, cy))
        }

        // Crisp cardinal direction badge at the bottom rim
        Text(
            text = cardinalLabel,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold
            ),
            color = cs.onSurface,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 2.dp)
        )
    }
}

private const val NANOS_TO_SECONDS = 1e-9
private const val POWER_CHECK_INTERVAL_NANOS = 500_000_000L
private const val BIRD_TANGENT_LOOKAHEAD_SEC = 0.10f
private const val MAX_BIRD_BANK_RAD = 0.36f
