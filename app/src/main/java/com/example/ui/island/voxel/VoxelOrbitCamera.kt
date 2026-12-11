package com.example.ui.island.voxel

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Pure-Kotlin 3D orbit camera controller starting at an isometric-style angle (azimuth 45 deg,
 * elevation ~35.26 deg) with clamped zoom & pan limits, 90-degree step swipe rotation,
 * double-tap reset, and perspective ray unprojection. Zero GL dependencies.
 */
class VoxelOrbitCamera(
    azimuthDeg: Float = DEFAULT_AZIMUTH_DEG,
    elevationDeg: Float = DEFAULT_ELEVATION_DEG,
    distance: Float = DEFAULT_DISTANCE,
    targetX: Float = DEFAULT_TARGET,
    targetZ: Float = DEFAULT_TARGET
) {
    @Volatile
    var azimuthDeg: Float = azimuthDeg
        private set

    @Volatile
    var targetAzimuthDeg: Float = azimuthDeg
        private set

    @Volatile
    var elevationDeg: Float = elevationDeg.coerceIn(MIN_ELEVATION_DEG, MAX_ELEVATION_DEG)
        private set

    @Volatile
    var targetElevationDeg: Float = this.elevationDeg
        private set

    @Volatile
    var distance: Float = distance.coerceIn(MIN_DISTANCE, MAX_DISTANCE)
        private set

    @Volatile
    var targetDistance: Float = this.distance
        private set

    @Volatile
    var targetX: Float = targetX.coerceIn(MIN_PAN, MAX_PAN)
        private set

    @Volatile
    var targetZ: Float = targetZ.coerceIn(MIN_PAN, MAX_PAN)
        private set

    @Volatile
    var desiredTargetX: Float = this.targetX
        private set

    @Volatile
    var desiredTargetZ: Float = this.targetZ
        private set

    val isAnimating: Boolean
        @Synchronized
        get() = abs(targetAzimuthDeg - azimuthDeg) > 0.05f ||
            abs(targetElevationDeg - elevationDeg) > 0.05f ||
            abs(targetDistance - distance) > 0.02f ||
            abs(desiredTargetX - targetX) > 0.01f ||
            abs(desiredTargetZ - targetZ) > 0.01f

    /** Pinch zoom with strict [MIN_DISTANCE]..[MAX_DISTANCE] clamp. */
    @Synchronized
    fun zoomBy(scaleFactor: Float) {
        if (!scaleFactor.isFinite() || scaleFactor <= 0.01f) return
        val next = (targetDistance / scaleFactor).coerceIn(MIN_DISTANCE, MAX_DISTANCE)
        targetDistance = next
        distance = next
    }

    /** Adjust elevation with strict [MIN_ELEVATION_DEG]..[MAX_ELEVATION_DEG] clamp. */
    @Synchronized
    fun setElevation(deg: Float) {
        val clamped = deg.coerceIn(MIN_ELEVATION_DEG, MAX_ELEVATION_DEG)
        targetElevationDeg = clamped
        elevationDeg = clamped
    }

    /** Pan along the camera's ground-projected right/forward plane, clamped inside island bounds. */
    @Synchronized
    fun panBy(screenDx: Float, screenDy: Float, viewportHeight: Float) {
        val vh = viewportHeight.coerceAtLeast(1f)
        val worldUnitsPerPixel = (distance * 0.95f) / vh
        val azRad = azimuthDeg * DEG_TO_RAD
        val rightX = cos(azRad)
        val rightZ = -sin(azRad)
        val fwdX = -sin(azRad)
        val fwdZ = -cos(azRad)

        val moveRight = -screenDx * worldUnitsPerPixel
        val moveFwd = screenDy * worldUnitsPerPixel

        val nextX = (desiredTargetX + rightX * moveRight + fwdX * moveFwd).coerceIn(MIN_PAN, MAX_PAN)
        val nextZ = (desiredTargetZ + rightZ * moveRight + fwdZ * moveFwd).coerceIn(MIN_PAN, MAX_PAN)
        desiredTargetX = nextX
        desiredTargetZ = nextZ
        targetX = nextX
        targetZ = nextZ
    }

    /** Rotates the orbit camera in crisp 90-degree isometric steps (used by swipe and compass). */
    @Synchronized
    fun rotateQuarterTurn(direction: Int) {
        val step = if (direction >= 0) 90f else -90f
        targetAzimuthDeg += step
    }

    /** Smoothly recenters the orbit target on a grid coordinate. */
    @Synchronized
    fun centerOnGrid(gx: Float, gy: Float, immediate: Boolean = false) {
        val clampedX = gx.coerceIn(MIN_PAN, MAX_PAN)
        val clampedZ = gy.coerceIn(MIN_PAN, MAX_PAN)
        desiredTargetX = clampedX
        desiredTargetZ = clampedZ
        if (immediate) {
            targetX = clampedX
            targetZ = clampedZ
        }
    }

    /** Double-tap resets zoom & pan while preserving current compass heading (only compass rotates). */
    @Synchronized
    fun resetPanAndZoom(immediate: Boolean = false) {
        targetElevationDeg = DEFAULT_ELEVATION_DEG
        targetDistance = DEFAULT_DISTANCE
        desiredTargetX = DEFAULT_TARGET
        desiredTargetZ = DEFAULT_TARGET
        if (immediate) {
            elevationDeg = targetElevationDeg
            distance = targetDistance
            targetX = desiredTargetX
            targetZ = desiredTargetZ
        }
    }

    /** Compass long-press smoothly resets camera rotation, zoom, and pan to default North vantage. */
    @Synchronized
    fun reset(immediate: Boolean = false) {
        targetAzimuthDeg = DEFAULT_AZIMUTH_DEG
        targetElevationDeg = DEFAULT_ELEVATION_DEG
        targetDistance = DEFAULT_DISTANCE
        desiredTargetX = DEFAULT_TARGET
        desiredTargetZ = DEFAULT_TARGET
        if (immediate) {
            azimuthDeg = targetAzimuthDeg
            elevationDeg = targetElevationDeg
            distance = targetDistance
            targetX = desiredTargetX
            targetZ = desiredTargetZ
        }
    }

    /** Returns compass heading relative to default North vantage (`0..360`). */
    @Synchronized
    fun compassHeadingDeg(): Float {
        val raw = (targetAzimuthDeg - DEFAULT_AZIMUTH_DEG) % 360f
        return if (raw < 0f) raw + 360f else raw
    }

    /** Returns quarter-turn index (`0 = N, 1 = E, 2 = S, 3 = W`). */
    @Synchronized
    fun quarterTurnIndex(): Int = ((kotlin.math.round(compassHeadingDeg() / 90f).toInt()) % 4 + 4) % 4

    /** Returns cardinal compass label (`N`, `E`, `S`, `W`). */
    fun cardinalDirection(): String = when (quarterTurnIndex()) {
        1 -> "E"
        2 -> "S"
        3 -> "W"
        else -> "N"
    }

    /** Advances smooth spring/lerp interpolation; returns true if camera moved. */
    @Synchronized
    fun stepAnimation(dtSec: Float): Boolean {
        if (!isAnimating) return false
        val t = (dtSec.coerceIn(0.001f, 0.1f) * 10f).coerceIn(0f, 1f)
        azimuthDeg = lerpSnap(azimuthDeg, targetAzimuthDeg, t, 0.05f)
        elevationDeg = lerpSnap(elevationDeg, targetElevationDeg, t, 0.05f)
        distance = lerpSnap(distance, targetDistance, t, 0.02f)
        targetX = lerpSnap(targetX, desiredTargetX, t, 0.01f)
        targetZ = lerpSnap(targetZ, desiredTargetZ, t, 0.01f)
        return true
    }

    @Synchronized
    fun computeLookAt(): VoxelVec3 = VoxelVec3(targetX, TARGET_Y, targetZ)

    @Synchronized
    fun computeEyePosition(): VoxelVec3 {
        val az = azimuthDeg * DEG_TO_RAD
        val el = elevationDeg * DEG_TO_RAD
        val horiz = distance * cos(el)
        val eyeX = targetX + horiz * sin(az)
        val eyeY = TARGET_Y + distance * sin(el)
        val eyeZ = targetZ + horiz * cos(az)
        return VoxelVec3(eyeX, eyeY, eyeZ)
    }

    /**
     * Converts a screen-space tap `(screenX, screenY)` into a normalized world-space picking ray.
     */
    @Synchronized
    fun screenToRay(
        screenX: Float,
        screenY: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        fovYDeg: Float = DEFAULT_FOV_Y_DEG
    ): VoxelRay {
        val w = viewportWidth.coerceAtLeast(1f)
        val h = viewportHeight.coerceAtLeast(1f)
        val aspect = w / h
        val ndcX = (2f * screenX / w) - 1f
        val ndcY = 1f - (2f * screenY / h)

        val eye = computeEyePosition()
        val lookAt = computeLookAt()
        val fwd = normalize(VoxelVec3(lookAt.x - eye.x, lookAt.y - eye.y, lookAt.z - eye.z))
        val worldUp = VoxelVec3(0f, 1f, 0f)
        val right = normalize(cross(fwd, worldUp))
        val up = cross(right, fwd)

        val tanHalfFov = tan((fovYDeg * 0.5f) * DEG_TO_RAD)
        val rayDir = normalize(
            VoxelVec3(
                x = fwd.x + right.x * (ndcX * aspect * tanHalfFov) + up.x * (ndcY * tanHalfFov),
                y = fwd.y + right.y * (ndcX * aspect * tanHalfFov) + up.y * (ndcY * tanHalfFov),
                z = fwd.z + right.z * (ndcX * aspect * tanHalfFov) + up.z * (ndcY * tanHalfFov)
            )
        )
        return VoxelRay(origin = eye, direction = rayDir)
    }

    /**
     * Projects a 3D world position onto screen pixel coordinates `(x, y)` using the exact same
     * perspective basis as [screenToRay]. Returns `null` if behind the camera's near plane.
     */
    @Synchronized
    fun worldToScreen(
        worldPos: VoxelVec3,
        viewportWidth: Float,
        viewportHeight: Float,
        fovYDeg: Float = DEFAULT_FOV_Y_DEG
    ): Pair<Float, Float>? {
        val w = viewportWidth.coerceAtLeast(1f)
        val h = viewportHeight.coerceAtLeast(1f)
        val aspect = w / h

        val eye = computeEyePosition()
        val lookAt = computeLookAt()
        val fwd = normalize(VoxelVec3(lookAt.x - eye.x, lookAt.y - eye.y, lookAt.z - eye.z))
        val worldUp = VoxelVec3(0f, 1f, 0f)
        val right = normalize(cross(fwd, worldUp))
        val up = cross(right, fwd)

        val rx = worldPos.x - eye.x
        val ry = worldPos.y - eye.y
        val rz = worldPos.z - eye.z

        val viewZ = rx * fwd.x + ry * fwd.y + rz * fwd.z
        if (viewZ <= 0.1f) return null

        val viewX = rx * right.x + ry * right.y + rz * right.z
        val viewY = rx * up.x + ry * up.y + rz * up.z

        val tanHalfFov = tan((fovYDeg * 0.5f) * DEG_TO_RAD)
        val ndcX = viewX / (viewZ * aspect * tanHalfFov)
        val ndcY = viewY / (viewZ * tanHalfFov)

        val screenX = (ndcX + 1f) * 0.5f * w
        val screenY = (1f - ndcY) * 0.5f * h
        return screenX to screenY
    }

    private fun lerpSnap(cur: Float, target: Float, alpha: Float, eps: Float): Float {
        val next = cur + (target - cur) * alpha
        return if (abs(target - next) <= eps) target else next
    }

    companion object {
        const val DEFAULT_AZIMUTH_DEG = 45f
        const val DEFAULT_ELEVATION_DEG = 35.264f
        const val DEFAULT_DISTANCE = 21f
        const val DEFAULT_TARGET = 8f
        const val TARGET_Y = 0.6f
        const val DEFAULT_FOV_Y_DEG = 38f

        const val MIN_DISTANCE = 9f
        const val MAX_DISTANCE = 36f
        const val MIN_ELEVATION_DEG = 20f
        const val MAX_ELEVATION_DEG = 72f
        const val MIN_PAN = 2f
        const val MAX_PAN = 14f

        private const val DEG_TO_RAD = (PI / 180.0).toFloat()

        internal fun cross(a: VoxelVec3, b: VoxelVec3): VoxelVec3 = VoxelVec3(
            x = a.y * b.z - a.z * b.y,
            y = a.z * b.x - a.x * b.z,
            z = a.x * b.y - a.y * b.x
        )

        internal fun normalize(v: VoxelVec3): VoxelVec3 {
            val len = sqrt(v.x * v.x + v.y * v.y + v.z * v.z).coerceAtLeast(1e-6f)
            return VoxelVec3(v.x / len, v.y / len, v.z / len)
        }
    }
}

data class VoxelRay(
    val origin: VoxelVec3,
    val direction: VoxelVec3
)

/**
 * Pure-Kotlin ray-to-cell picker casting against all 16x16 island columns (including voxel heights
 * and optional object top heights) plus the y=0 sea plane for open-water cells.
 */
object VoxelRayPicker {

    fun pickCell(
        ray: VoxelRay,
        columnHeights: IntArray,
        pickTopHeights: FloatArray? = null
    ): Pair<Int, Int>? {
        var bestT = Float.POSITIVE_INFINITY
        var bestCell: Pair<Int, Int>? = null

        val gridSize = VoxelSceneBuilder.GRID_SIZE
        for (gy in 0 until gridSize) {
            for (gx in 0 until gridSize) {
                val idx = gy * gridSize + gx
                val colH = columnHeights.getOrElse(idx) { 0 }
                val topY = pickTopHeights?.getOrElse(idx) { VoxelSceneBuilder.columnTopWorldY(colH) }
                    ?: VoxelSceneBuilder.columnTopWorldY(colH)
                if (topY <= 0.001f) continue

                val hitT = intersectRayAabb(
                    ray = ray,
                    minX = gx.toFloat(),
                    minY = 0f,
                    minZ = gy.toFloat(),
                    maxX = gx + 1f,
                    maxY = topY,
                    maxZ = gy + 1f
                )
                if (hitT != null && hitT < bestT) {
                    bestT = hitT
                    bestCell = gx to gy
                }
            }
        }

        // Also test sea plane y = 0 inside [0..16] x [0..16] so open-water cells (boats/piers) can be picked!
        if (abs(ray.direction.y) > 1e-5f) {
            val seaT = (0f - ray.origin.y) / ray.direction.y
            if (seaT > 0f && seaT < bestT) {
                val hitX = ray.origin.x + ray.direction.x * seaT
                val hitZ = ray.origin.z + ray.direction.z * seaT
                val gx = kotlin.math.floor(hitX).toInt()
                val gy = kotlin.math.floor(hitZ).toInt()
                if (gx in 0 until gridSize && gy in 0 until gridSize) {
                    bestCell = gx to gy
                }
            }
        }

        return bestCell
    }

    /** Slab-method ray-AABB intersection returning nearest positive hit distance `t`, or null. */
    fun intersectRayAabb(
        ray: VoxelRay,
        minX: Float, minY: Float, minZ: Float,
        maxX: Float, maxY: Float, maxZ: Float
    ): Float? {
        var tMin = 0f
        var tMax = Float.POSITIVE_INFINITY

        fun slab(origin: Float, dir: Float, bMin: Float, bMax: Float): Boolean {
            if (abs(dir) < 1e-6f) {
                return origin in bMin..bMax
            }
            val inv = 1f / dir
            var t1 = (bMin - origin) * inv
            var t2 = (bMax - origin) * inv
            if (t1 > t2) {
                val tmp = t1
                t1 = t2
                t2 = tmp
            }
            if (t1 > tMin) tMin = t1
            if (t2 < tMax) tMax = t2
            return tMin <= tMax
        }

        if (!slab(ray.origin.x, ray.direction.x, minX, maxX)) return null
        if (!slab(ray.origin.y, ray.direction.y, minY, maxY)) return null
        if (!slab(ray.origin.z, ray.direction.z, minZ, maxZ)) return null
        return if (tMax >= 0f) tMin else null
    }
}
