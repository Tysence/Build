package com.example.ui.island.voxel

import kotlin.math.abs

/**
 * Pure-Kotlin 3D vector and RGBA color structs used by the voxel scene builder,
 * orbit camera, and ray picker so all geometry & picking tests run cleanly on JVM without GL.
 */
data class VoxelVec3(val x: Float, val y: Float, val z: Float)

data class VoxelRgba(val r: Float, val g: Float, val b: Float, val a: Float = 1f) {
    companion object {
        fun fromRgb(hex: Int, alpha: Float = 1f): VoxelRgba = VoxelRgba(
            r = ((hex ushr 16) and 0xFF) / 255f,
            g = ((hex ushr 8) and 0xFF) / 255f,
            b = (hex and 0xFF) / 255f,
            a = alpha
        )
    }
}

/**
 * Packed indexed triangle geometry (position XYZ + normal XYZ + color RGBA per vertex).
 * Directly uploaded into Kool MeshBuilders with zero extra allocations.
 */
class VoxelMeshData(
    val positions: FloatArray,
    val normals: FloatArray,
    val colors: FloatArray,
    val indices: IntArray
) {
    val vertexCount: Int get() = positions.size / 3
    val triangleCount: Int get() = indices.size / 3
    val isEmpty: Boolean get() = indices.isEmpty()

    companion object {
        val EMPTY = VoxelMeshData(FloatArray(0), FloatArray(0), FloatArray(0), IntArray(0))
    }
}

/**
 * Dynamic builder for packed [VoxelMeshData] that appends axis-aligned quads and boxes
 * with deterministic per-voxel color jitter and neighbor-aware face culling.
 */
class VoxelMeshBuilder(initialQuads: Int = 256) {
    private var posBuf = FloatArray(initialQuads * 4 * 3)
    private var nrmBuf = FloatArray(initialQuads * 4 * 3)
    private var colBuf = FloatArray(initialQuads * 4 * 4)
    private var idxBuf = IntArray(initialQuads * 6)
    private var vCount = 0
    private var iCount = 0

    private fun ensureVertices(extra: Int) {
        val needed = vCount + extra
        if (needed * 3 > posBuf.size) {
            val nextCap = (posBuf.size * 2).coerceAtLeast(needed * 3)
            posBuf = posBuf.copyOf(nextCap)
            nrmBuf = nrmBuf.copyOf(nextCap)
        }
        if (needed * 4 > colBuf.size) {
            val nextCap = (colBuf.size * 2).coerceAtLeast(needed * 4)
            colBuf = colBuf.copyOf(nextCap)
        }
    }

    private fun ensureIndices(extra: Int) {
        val needed = iCount + extra
        if (needed > idxBuf.size) {
            val nextCap = (idxBuf.size * 2).coerceAtLeast(needed)
            idxBuf = idxBuf.copyOf(nextCap)
        }
    }

    fun addQuad(
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        x3: Float, y3: Float, z3: Float,
        nx: Float, ny: Float, nz: Float,
        color: VoxelRgba
    ) {
        ensureVertices(4)
        ensureIndices(6)
        val baseV = vCount

        fun putV(x: Float, y: Float, z: Float) {
            val p = vCount * 3
            val c = vCount * 4
            posBuf[p] = x
            posBuf[p + 1] = y
            posBuf[p + 2] = z
            nrmBuf[p] = nx
            nrmBuf[p + 1] = ny
            nrmBuf[p + 2] = nz
            colBuf[c] = color.r
            colBuf[c + 1] = color.g
            colBuf[c + 2] = color.b
            colBuf[c + 3] = color.a
            vCount++
        }

        putV(x0, y0, z0)
        putV(x1, y1, z1)
        putV(x2, y2, z2)
        putV(x3, y3, z3)

        idxBuf[iCount++] = baseV
        idxBuf[iCount++] = baseV + 1
        idxBuf[iCount++] = baseV + 2
        idxBuf[iCount++] = baseV
        idxBuf[iCount++] = baseV + 2
        idxBuf[iCount++] = baseV + 3
    }

    private fun addQuadVGrad(
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        x3: Float, y3: Float, z3: Float,
        nx: Float, ny: Float, nz: Float,
        bottomColor: VoxelRgba,
        topColor: VoxelRgba
    ) {
        ensureVertices(4)
        ensureIndices(6)
        val baseV = vCount

        fun putV(x: Float, y: Float, z: Float, c: VoxelRgba) {
            val p = vCount * 3
            val ci = vCount * 4
            posBuf[p] = x
            posBuf[p + 1] = y
            posBuf[p + 2] = z
            nrmBuf[p] = nx
            nrmBuf[p + 1] = ny
            nrmBuf[p + 2] = nz
            colBuf[ci] = c.r
            colBuf[ci + 1] = c.g
            colBuf[ci + 2] = c.b
            colBuf[ci + 3] = c.a
            vCount++
        }

        putV(x0, y0, z0, bottomColor)
        putV(x1, y1, z1, bottomColor)
        putV(x2, y2, z2, topColor)
        putV(x3, y3, z3, topColor)

        idxBuf[iCount++] = baseV
        idxBuf[iCount++] = baseV + 1
        idxBuf[iCount++] = baseV + 2
        idxBuf[iCount++] = baseV
        idxBuf[iCount++] = baseV + 2
        idxBuf[iCount++] = baseV + 3
    }

    /**
     * Emits visible faces of an axis-aligned box `[minX..maxX] x [minY..maxY] x [minZ..maxZ]`.
     * Winding is counter-clockwise when viewed from outside (standard OpenGL front-face),
     * with subtle baked directional + vertical ambient-occlusion shading for crisp voxel depth.
     */
    fun addBox(
        minX: Float, minY: Float, minZ: Float,
        maxX: Float, maxY: Float, maxZ: Float,
        color: VoxelRgba,
        drawTop: Boolean = true,
        drawBottom: Boolean = true,
        drawNorth: Boolean = true, // -Z
        drawSouth: Boolean = true, // +Z
        drawWest: Boolean = true,  // -X
        drawEast: Boolean = true   // +X
    ) {
        if (drawTop) {
            addQuad(
                minX, maxY, maxZ,
                maxX, maxY, maxZ,
                maxX, maxY, minZ,
                minX, maxY, minZ,
                0f, 1f, 0f,
                shadeColor(color, 1.03f)
            )
        }
        if (drawBottom) {
            addQuad(
                minX, minY, minZ,
                maxX, minY, minZ,
                maxX, minY, maxZ,
                minX, minY, maxZ,
                0f, -1f, 0f,
                shadeColor(color, 0.74f)
            )
        }
        if (drawSouth) {
            val topC = shadeColor(color, 0.96f)
            addQuadVGrad(
                minX, minY, maxZ,
                maxX, minY, maxZ,
                maxX, maxY, maxZ,
                minX, maxY, maxZ,
                0f, 0f, 1f,
                bottomColor = shadeColor(topC, 0.89f),
                topColor = topC
            )
        }
        if (drawNorth) {
            val topC = shadeColor(color, 0.88f)
            addQuadVGrad(
                maxX, minY, minZ,
                minX, minY, minZ,
                minX, maxY, minZ,
                maxX, maxY, minZ,
                0f, 0f, -1f,
                bottomColor = shadeColor(topC, 0.89f),
                topColor = topC
            )
        }
        if (drawEast) {
            val topC = shadeColor(color, 0.93f)
            addQuadVGrad(
                maxX, minY, maxZ,
                maxX, minY, minZ,
                maxX, maxY, minZ,
                maxX, maxY, maxZ,
                1f, 0f, 0f,
                bottomColor = shadeColor(topC, 0.89f),
                topColor = topC
            )
        }
        if (drawWest) {
            val topC = shadeColor(color, 0.85f)
            addQuadVGrad(
                minX, minY, minZ,
                minX, minY, maxZ,
                minX, maxY, maxZ,
                minX, maxY, minZ,
                -1f, 0f, 0f,
                bottomColor = shadeColor(topC, 0.89f),
                topColor = topC
            )
        }
    }

    fun build(): VoxelMeshData = VoxelMeshData(
        positions = posBuf.copyOf(vCount * 3),
        normals = nrmBuf.copyOf(vCount * 3),
        colors = colBuf.copyOf(vCount * 4),
        indices = idxBuf.copyOf(iCount)
    )

    companion object {
        fun shadeColor(c: VoxelRgba, factor: Float): VoxelRgba = VoxelRgba(
            r = (c.r * factor).coerceIn(0f, 1f),
            g = (c.g * factor).coerceIn(0f, 1f),
            b = (c.b * factor).coerceIn(0f, 1f),
            a = c.a
        )

        /** Deterministic subtle per-voxel brightness/tint variation so flat roofs & terrain feel alive. */
        fun variedColor(baseRgb: Int, vx: Int, vy: Int, vz: Int, strength: Float = 0.06f, alpha: Float = 1f): VoxelRgba {
            val base = VoxelRgba.fromRgb(baseRgb, alpha)
            var h = vx * 374761393 + vy * 668265263 + vz * 2147483647
            h = (h xor (h ushr 13)) * 1274126177
            val norm = ((h xor (h ushr 16)) and 0xFF) / 255f // 0..1
            val delta = (norm * 2f - 1f) * strength
            return VoxelRgba(
                r = (base.r + delta).coerceIn(0f, 1f),
                g = (base.g + delta * 0.95f).coerceIn(0f, 1f),
                b = (base.b + delta * 0.85f).coerceIn(0f, 1f),
                a = alpha
            )
        }

        fun hash01(x: Int, y: Int, z: Int): Float {
            var h = x * 73856093 xor y * 19349663 xor z * 83492791
            h = (h xor (h ushr 13)) * 1274126177
            return abs((h xor (h ushr 16)) and 0xFFFF) / 65535f
        }
    }
}

/**
 * World-space transform for an instanced vegetation mesh or analytically animated prop (e.g., boat).
 */
data class VoxelInstanceTransform(
    val x: Float,
    val y: Float,
    val z: Float,
    val scale: Float = 1f,
    val rotYDeg: Float = 0f,
    val phaseSeed: Float = 0f
)

/**
 * Complete merged procedural voxel scene built from [com.example.domain.IslandMapEngine.OccupancyIndex].
 * Keeps static geometry merged into a small set of meshes (terrain + seabed + foam, static objects,
 * emissive windows, plus instanced palms/pines/grass tufts/flowers and bobbing boats) so total
 * scene draw calls stay well under 50.
 */
data class VoxelSceneGeometry(
    val terrainMesh: VoxelMeshData,
    val shorelineFoamMesh: VoxelMeshData,
    val objectsMesh: VoxelMeshData,
    val glowWindowsMesh: VoxelMeshData,
    val columnHeights: IntArray,
    val pickTopHeights: FloatArray,
    val staticMeshCount: Int,
    val palmInstances: List<VoxelInstanceTransform> = emptyList(),
    val pineInstances: List<VoxelInstanceTransform> = emptyList(),
    val grassTuftInstances: List<VoxelInstanceTransform> = emptyList(),
    val flowerInstances: List<VoxelInstanceTransform> = emptyList(),
    val boatInstances: List<VoxelInstanceTransform> = emptyList(),
    val glbOverrides: List<VoxelGlbPlacement> = emptyList()
) {
    /** Total draw calls across static island meshes + instanced flora + water + sky + clouds + stars + overlays. */
    val totalEstimatedDrawCalls: Int
        get() {
            var instancedDraws = 0
            if (palmInstances.isNotEmpty()) instancedDraws++
            if (pineInstances.isNotEmpty()) instancedDraws++
            if (grassTuftInstances.isNotEmpty()) instancedDraws++
            if (flowerInstances.isNotEmpty()) instancedDraws++
            if (boatInstances.isNotEmpty()) instancedDraws++
            return staticMeshCount + instancedDraws + 6
        }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is VoxelSceneGeometry) return false
        return staticMeshCount == other.staticMeshCount &&
            columnHeights.contentEquals(other.columnHeights) &&
            pickTopHeights.contentEquals(other.pickTopHeights) &&
            palmInstances == other.palmInstances &&
            pineInstances == other.pineInstances &&
            grassTuftInstances == other.grassTuftInstances &&
            flowerInstances == other.flowerInstances &&
            boatInstances == other.boatInstances &&
            glbOverrides == other.glbOverrides
    }

    override fun hashCode(): Int {
        var result = columnHeights.contentHashCode()
        result = 31 * result + pickTopHeights.contentHashCode()
        result = 31 * result + staticMeshCount
        result = 31 * result + palmInstances.hashCode()
        result = 31 * result + pineInstances.hashCode()
        result = 31 * result + grassTuftInstances.hashCode()
        result = 31 * result + flowerInstances.hashCode()
        result = 31 * result + boatInstances.hashCode()
        result = 31 * result + glbOverrides.hashCode()
        return result
    }
}

/**
 * Placement descriptor for an optional `.glb` asset override discovered under `assets/island3d/`.
 */
data class VoxelGlbPlacement(
    val pieceId: Long,
    val itemId: String,
    val x: Float,
    val y: Float,
    val z: Float,
    val scale: Float,
    val rotYDeg: Float
)
