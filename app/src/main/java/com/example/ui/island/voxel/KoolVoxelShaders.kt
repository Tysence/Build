package com.example.ui.island.voxel

import com.example.domain.TimeOfDay
import com.example.domain.WeatherState
import de.fabmax.kool.math.Vec3f
import de.fabmax.kool.math.Vec4f
import de.fabmax.kool.modules.ksl.KslBlinnPhongShader
import de.fabmax.kool.modules.ksl.KslShader
import de.fabmax.kool.modules.ksl.KslUnlitShader
import de.fabmax.kool.modules.ksl.blocks.cameraData
import de.fabmax.kool.modules.ksl.blocks.mvpMatrix
import de.fabmax.kool.modules.ksl.lang.KslProgram
import de.fabmax.kool.modules.ksl.lang.div
import de.fabmax.kool.modules.ksl.lang.minus
import de.fabmax.kool.modules.ksl.lang.plus
import de.fabmax.kool.modules.ksl.lang.times
import de.fabmax.kool.modules.ksl.lang.w
import de.fabmax.kool.modules.ksl.lang.x
import de.fabmax.kool.modules.ksl.lang.xyz
import de.fabmax.kool.modules.ksl.lang.y
import de.fabmax.kool.modules.ksl.lang.z
import de.fabmax.kool.pipeline.Attribute
import de.fabmax.kool.pipeline.BlendMode
import de.fabmax.kool.pipeline.CullMethod
import de.fabmax.kool.pipeline.PipelineConfig
import de.fabmax.kool.pipeline.Texture2d
import de.fabmax.kool.pipeline.shading.AlphaMode
import de.fabmax.kool.scene.InstanceLayouts
import de.fabmax.kool.util.Color
import de.fabmax.kool.util.ShadowMap

/**
 * Atmosphere & lighting palette derived purely from the existing [TimeOfDay] and [WeatherState].
 */
data class VoxelAtmosphere(
    val sunDirection: Vec3f,
    val sunColor: Color,
    val sunIntensity: Float,
    val ambientColor: Color,
    val skyZenith: Color,
    val skyHorizon: Color,
    val fogColor: Color,
    val waterShallow: Color,
    val waterMid: Color,
    val waterDeep: Color,
    val foamColor: Color,
    val cloudColor: Color,
    val cloudOpacity: Float,
    val cloudSpeed: Float,
    val windStrength: Float,
    val starsVisible: Boolean,
    val windowsGlow: Boolean
)

object VoxelAtmospherePalette {

    fun resolve(timeOfDay: TimeOfDay, weather: WeatherState): VoxelAtmosphere {
        val base = when (timeOfDay) {
            TimeOfDay.DAWN -> VoxelAtmosphere(
                sunDirection = Vec3f(-0.78f, -0.45f, -0.42f),
                sunColor = Color(1.0f, 0.84f, 0.68f, 1f),
                sunIntensity = 1.46f,
                ambientColor = Color(0.58f, 0.49f, 0.54f, 1f),
                skyZenith = Color(0.44f, 0.56f, 0.78f, 1f),
                skyHorizon = Color(0.84f, 0.74f, 0.76f, 1f),
                fogColor = Color(0.84f, 0.74f, 0.76f, 1f),
                waterShallow = Color(0.42f, 0.78f, 0.80f, 1f),
                waterMid = Color(0.54f, 0.68f, 0.79f, 1f),
                waterDeep = Color(0.70f, 0.71f, 0.78f, 1f),
                foamColor = Color(1.0f, 0.94f, 0.90f, 1f),
                cloudColor = Color(1.0f, 0.91f, 0.85f, 1f),
                cloudOpacity = 0.86f,
                cloudSpeed = 0.40f,
                windStrength = 0.085f,
                starsVisible = false,
                windowsGlow = false
            )
            TimeOfDay.DAY -> VoxelAtmosphere(
                sunDirection = Vec3f(-0.52f, -0.78f, -0.35f),
                sunColor = Color(1.0f, 0.98f, 0.92f, 1f),
                sunIntensity = 1.76f,
                ambientColor = Color(0.54f, 0.60f, 0.68f, 1f),
                skyZenith = Color(0.32f, 0.66f, 0.92f, 1f),
                skyHorizon = Color(0.56f, 0.82f, 0.95f, 1f),
                fogColor = Color(0.56f, 0.82f, 0.95f, 1f),
                waterShallow = Color(0.24f, 0.82f, 0.84f, 1f),
                waterMid = Color(0.28f, 0.68f, 0.88f, 1f),
                waterDeep = Color(0.44f, 0.75f, 0.92f, 1f),
                foamColor = Color(0.96f, 1.0f, 1.0f, 1f),
                cloudColor = Color(0.99f, 0.99f, 1.0f, 1f),
                cloudOpacity = 0.84f,
                cloudSpeed = 0.34f,
                windStrength = 0.09f,
                starsVisible = false,
                windowsGlow = false
            )
            TimeOfDay.DUSK -> VoxelAtmosphere(
                sunDirection = Vec3f(0.75f, -0.42f, 0.48f),
                sunColor = Color(1.0f, 0.68f, 0.44f, 1f),
                sunIntensity = 1.50f,
                ambientColor = Color(0.52f, 0.44f, 0.56f, 1f),
                skyZenith = Color(0.24f, 0.28f, 0.50f, 1f),
                skyHorizon = Color(0.58f, 0.46f, 0.58f, 1f),
                fogColor = Color(0.58f, 0.46f, 0.58f, 1f),
                waterShallow = Color(0.32f, 0.58f, 0.68f, 1f),
                waterMid = Color(0.38f, 0.45f, 0.62f, 1f),
                waterDeep = Color(0.49f, 0.46f, 0.60f, 1f),
                foamColor = Color(0.98f, 0.86f, 0.80f, 1f),
                cloudColor = Color(0.96f, 0.72f, 0.64f, 1f),
                cloudOpacity = 0.80f,
                cloudSpeed = 0.30f,
                windStrength = 0.08f,
                starsVisible = true,
                windowsGlow = true
            )
            TimeOfDay.NIGHT -> VoxelAtmosphere(
                sunDirection = Vec3f(0.42f, -0.74f, 0.52f),
                sunColor = Color(0.68f, 0.82f, 1.0f, 1f),
                sunIntensity = 0.76f,
                ambientColor = Color(0.22f, 0.29f, 0.44f, 1f),
                skyZenith = Color(0.06f, 0.11f, 0.22f, 1f),
                skyHorizon = Color(0.11f, 0.20f, 0.35f, 1f),
                fogColor = Color(0.11f, 0.20f, 0.35f, 1f),
                waterShallow = Color(0.13f, 0.36f, 0.52f, 1f),
                waterMid = Color(0.11f, 0.25f, 0.41f, 1f),
                waterDeep = Color(0.11f, 0.20f, 0.35f, 1f),
                foamColor = Color(0.68f, 0.84f, 0.96f, 1f),
                cloudColor = Color(0.28f, 0.36f, 0.52f, 1f),
                cloudOpacity = 0.60f,
                cloudSpeed = 0.24f,
                windStrength = 0.06f,
                starsVisible = true,
                windowsGlow = true
            )
        }

        return when (weather) {
            WeatherState.SUNNY -> base
            WeatherState.BREEZY -> base.copy(
                sunIntensity = base.sunIntensity * 0.94f,
                cloudOpacity = (base.cloudOpacity + 0.08f).coerceAtMost(0.95f),
                cloudSpeed = base.cloudSpeed * 1.45f,
                windStrength = base.windStrength * 1.65f
            )
            WeatherState.MISTY -> {
                val mistyHorizon = blendColor(base.skyHorizon, Color(0.70f, 0.79f, 0.84f, 1f), 0.50f)
                base.copy(
                    sunIntensity = base.sunIntensity * 0.76f,
                    ambientColor = blendColor(base.ambientColor, Color(0.55f, 0.62f, 0.68f, 1f), 0.38f),
                    skyZenith = blendColor(base.skyZenith, Color(0.48f, 0.58f, 0.68f, 1f), 0.44f),
                    skyHorizon = mistyHorizon,
                    fogColor = mistyHorizon,
                    waterMid = blendColor(base.waterMid, mistyHorizon, 0.36f),
                    waterDeep = blendColor(base.waterDeep, mistyHorizon, 0.52f),
                    cloudColor = blendColor(base.cloudColor, Color(0.86f, 0.90f, 0.94f, 1f), 0.45f),
                    cloudOpacity = 0.90f,
                    cloudSpeed = base.cloudSpeed * 1.15f,
                    windStrength = base.windStrength * 1.10f
                )
            }
            WeatherState.CLOUDY -> {
                val cloudyHorizon = blendColor(base.skyHorizon, Color(0.46f, 0.56f, 0.66f, 1f), 0.52f)
                base.copy(
                    sunIntensity = base.sunIntensity * 0.64f,
                    ambientColor = blendColor(base.ambientColor, Color(0.42f, 0.48f, 0.56f, 1f), 0.45f),
                    skyZenith = blendColor(base.skyZenith, Color(0.30f, 0.40f, 0.50f, 1f), 0.52f),
                    skyHorizon = cloudyHorizon,
                    fogColor = cloudyHorizon,
                    waterShallow = blendColor(base.waterShallow, Color(0.28f, 0.54f, 0.64f, 1f), 0.34f),
                    waterMid = blendColor(base.waterMid, cloudyHorizon, 0.42f),
                    waterDeep = blendColor(base.waterDeep, cloudyHorizon, 0.56f),
                    cloudColor = blendColor(base.cloudColor, Color(0.64f, 0.70f, 0.78f, 1f), 0.56f),
                    cloudOpacity = 0.94f,
                    cloudSpeed = base.cloudSpeed * 1.60f,
                    windStrength = base.windStrength * 1.80f,
                    starsVisible = false
                )
            }
            WeatherState.VACATION -> base.copy(
                sunColor = Color(1.0f, 0.94f, 0.80f, 1f),
                sunIntensity = base.sunIntensity * 1.06f,
                waterShallow = Color(0.22f, 0.88f, 0.86f, 1f),
                waterMid = Color(0.28f, 0.72f, 0.89f, 1f),
                cloudSpeed = base.cloudSpeed * 0.85f,
                windStrength = base.windStrength * 0.95f
            )
        }
    }

    private fun blendColor(a: Color, b: Color, t: Float): Color {
        val k = t.coerceIn(0f, 1f)
        return Color(
            a.r + (b.r - a.r) * k,
            a.g + (b.g - a.g) * k,
            a.b + (b.b - a.b) * k,
            1f
        )
    }
}

/**
 * Unified atmospheric KSL ocean shader:
 * - Seamless lagoon-to-horizon transition: shallow turquoise near the beach smoothly melts into
 *   sky-reflecting mid-sea and then invisibly into the exact sky horizon color (`uFogColor`).
 * - Strictly spotlight-free: uses only ultra-gentle, continuous parallel ocean swells (zero
 *   thresholded specular blobs, caustic dots, or `sin*cos` shadow grids).
 * - Soft coastal surf ribbon hugging the island shoreline.
 */
class VoxelWaterShader : KslShader(
    program = buildWaterProgram(),
    pipelineConfig = PipelineConfig(
        blendMode = BlendMode.BLEND_PREMULTIPLIED_ALPHA,
        cullMethod = CullMethod.NO_CULLING,
        isWriteDepth = false
    )
) {
    var time by uniform1f("uTime", 0f)
    var shallowColor by uniformColor("uShallowColor", Color(0.24f, 0.82f, 0.84f, 1f))
    var midColor by uniformColor("uMidColor", Color(0.28f, 0.68f, 0.88f, 1f))
    var deepColor by uniformColor("uDeepColor", Color(0.44f, 0.75f, 0.92f, 1f))
    var foamColor by uniformColor("uFoamColor", Color(0.96f, 1.0f, 1.0f, 1f))
    var fogColor by uniformColor("uFogColor", Color(0.56f, 0.82f, 0.95f, 1f))
    var sunColor by uniformColor("uSunColor", Color(1.0f, 0.98f, 0.92f, 1f))
    var sunDirection by uniform3f("uSunDir", Vec3f(-0.52f, -0.78f, -0.35f))
    var islandBounds by uniform4f("uIslandBounds", Vec4f(6f, 6f, 10f, 10f))

    companion object {
        internal fun buildWaterProgram(): KslProgram = KslProgram("voxel-water-shader").apply {
            val worldPosInter = interStageFloat3()
            val uTime = uniformFloat1("uTime")
            val uShallow = uniformFloat4("uShallowColor")
            val uMid = uniformFloat4("uMidColor")
            val uDeep = uniformFloat4("uDeepColor")
            val uFoam = uniformFloat4("uFoamColor")
            val uFog = uniformFloat4("uFogColor")
            val uSun = uniformFloat4("uSunColor")
            val uSunDir = uniformFloat3("uSunDir")
            val uBounds = uniformFloat4("uIslandBounds")

            vertexStage {
                main {
                    val mvp = mvpMatrix().matrix
                    val pos = float3Var(vertexAttribFloat3(Attribute.POSITIONS.name))
                    val swell = sin(pos.x * 0.28f.const + pos.z * 0.18f.const + uTime * 1.05f.const) * 0.022f.const
                    val displaced = float3Var(float3Value(pos.x, pos.y + swell, pos.z))
                    worldPosInter.input set displaced
                    outPosition set mvp * float4Value(displaced, 1f.const)
                }
            }
            fragmentStage {
                main {
                    val wp = worldPosInter.output

                    // Rounded organic lagoon distance from placed island footprint
                    val cx = clamp(wp.x, uBounds.x, uBounds.z)
                    val cz = clamp(wp.z, uBounds.y, uBounds.w)
                    val boxDist = float1Var(length(float2Value(wp.x - cx, wp.z - cz)))
                    val midX = (uBounds.x + uBounds.z) * 0.5f.const
                    val midZ = (uBounds.y + uBounds.w) * 0.5f.const
                    val halfSpan = max((uBounds.z - uBounds.x) * 0.5f.const, (uBounds.w - uBounds.y) * 0.5f.const)
                    val radDist = float1Var(max(0f.const, length(float2Value(wp.x - midX, wp.z - midZ)) - halfSpan * 0.88f.const))
                    val organicWarp = float1Var(
                        sin(wp.x * 0.34f.const + wp.z * 0.22f.const + uTime * 0.45f.const) * 0.18f.const
                    )
                    val shoreDist = float1Var(max(0f.const, boxDist * 0.65f.const + radDist * 0.35f.const + organicWarp))

                    // Smooth three-band ocean depth gradient that harmonizes directly with the sky
                    val shallowToMid = float1Var(smoothStep(0.30f.const, 4.4f.const, shoreDist))
                    val midToDeep = float1Var(smoothStep(3.4f.const, 12.0f.const, shoreDist))
                    val lagoonCol = float3Var(mix(uShallow.xyz, uMid.xyz, shallowToMid))
                    val baseWater = float3Var(mix(lagoonCol, uDeep.xyz, midToDeep))

                    // Gentle, continuous 1D parallel ocean swells (zero threshold peaks, zero circular blobs/spotlights)
                    val swellAxisA = wp.x * 0.42f.const + wp.z * 0.24f.const
                    val swellAxisB = wp.x * 0.20f.const + wp.z * 0.46f.const
                    val gentleSwell = float1Var(
                        sin(swellAxisA + uTime * 0.95f.const) * 0.015f.const +
                            sin(swellAxisB - uTime * 0.70f.const) * 0.010f.const
                    )
                    // Fade swell modulation out smoothly toward the horizon so distant sea stays glassy & unified with sky
                    val centerDist = float1Var(length(float2Value(wp.x - 8f.const, wp.z - 8f.const)))
                    val nearFade = float1Var(1f.const - smoothStep(8f.const, 24f.const, centerDist))
                    val sunTintWeight = float1Var(clamp(0.45f.const - uSunDir.y * 0.30f.const, 0.30f.const, 0.85f.const))
                    val swellShift = float3Var(
                        uSun.xyz * (gentleSwell * nearFade * sunTintWeight)
                    )
                    val litOcean = float3Var(
                        clamp(
                            baseWater + swellShift,
                            float3Value(0f.const, 0f.const, 0f.const),
                            float3Value(1f.const, 1f.const, 1f.const)
                        )
                    )

                    // Soft coastal surf ring lapping gently right beside the island beach
                    val surfPulse = float1Var(0.55f.const + 0.45f.const * sin(shoreDist * 4.2f.const - uTime * 1.85f.const))
                    val surfMask = float1Var(
                        smoothStep(0.02f.const, 0.16f.const, shoreDist) *
                            (1f.const - smoothStep(0.22f.const, 0.92f.const, shoreDist))
                    )
                    val surfFoam = float1Var(clamp(surfMask * surfPulse * 0.42f.const, 0f.const, 0.48f.const))
                    val withSurf = float3Var(mix(litOcean, uFoam.xyz, surfFoam))

                    // Wide, seamless atmospheric mist dissolving distant water directly into the sky horizon
                    val fogFactor = float1Var(smoothStep(10f.const, 34f.const, centerDist))
                    val finalRgb = float3Var(mix(withSurf, uFog.xyz, fogFactor))

                    // Translucent lagoon near the beach sand, smooth unified sky-water opacity offshore
                    val finalAlpha = float1Var(clamp(mix(0.84f.const, 1.0f.const, shallowToMid) + surfFoam * 0.14f.const, 0.84f.const, 1f.const))
                    colorOutput(finalRgb * finalAlpha, finalAlpha)
                }
            }
        }
    }
}

/**
 * Custom KSL instanced vegetation shader with vertex-shader wind sway (anchored at `y = 0`,
 * bending smoothly higher up the canopy) and directional sun + ambient lighting.
 * Set [windStrength] to `0f` on the LOW quality tier or when Reduce Motion is enabled.
 */
class VoxelInstancedVegetationShader : KslShader(
    program = buildInstancedVegetationProgram(),
    pipelineConfig = PipelineConfig(
        cullMethod = CullMethod.CULL_BACK_FACES,
        isWriteDepth = true
    )
) {
    var windTime by uniform1f("uWindTime", 0f)
    var windStrength by uniform1f("uWindStrength", 0.09f)
    var sunDirection by uniform3f("uSunDir", Vec3f(-0.52f, -0.78f, -0.35f))
    var sunColor by uniformColor("uSunColor", Color(1.0f, 0.98f, 0.92f, 1f))
    var sunIntensity by uniform1f("uSunIntensity", 1.15f)
    var ambientColor by uniformColor("uAmbientColor", Color(0.50f, 0.56f, 0.64f, 1f))
    var fogColor by uniformColor("uFogColor", Color(0.68f, 0.86f, 0.96f, 1f))

    companion object {
        internal fun buildInstancedVegetationProgram(): KslProgram = KslProgram("voxel-instanced-vegetation").apply {
            val vColorInter = interStageFloat4()
            val vNormalInter = interStageFloat3()
            val vWorldPosInter = interStageFloat3()

            val uWindTime = uniformFloat1("uWindTime")
            val uWindStrength = uniformFloat1("uWindStrength")
            val uSunDir = uniformFloat3("uSunDir")
            val uSunColor = uniformFloat4("uSunColor")
            val uSunIntensity = uniformFloat1("uSunIntensity")
            val uAmbient = uniformFloat4("uAmbientColor")
            val uFog = uniformFloat4("uFogColor")

            vertexStage {
                main {
                    val cam = cameraData()
                    val modelMat = instanceAttribMat4(InstanceLayouts.ModelMat.modelMat.name)
                    val localPos = float3Var(vertexAttribFloat3(Attribute.POSITIONS.name))
                    val localNrm = float3Var(vertexAttribFloat3(Attribute.NORMALS.name))
                    val vertCol = vertexAttribFloat4(Attribute.COLORS.name)

                    // Instance origin in world space provides per-plant wind phase offset
                    val instOrigin = float4Var(modelMat * float4Value(0f.const, 0f.const, 0f.const, 1f.const))
                    val phase = float1Var(instOrigin.x * 0.65f.const + instOrigin.z * 0.92f.const)

                    // Height-weighted vertex sway (rooted at y=0, curves naturally toward tree/tuft top)
                    val heightFrac = float1Var(clamp(localPos.y * 0.72f.const, 0f.const, 1.4f.const))
                    val bendWeight = float1Var(heightFrac * heightFrac * uWindStrength)
                    val swayX = sin(uWindTime * 2.15f.const + phase) * bendWeight
                    val swayZ = cos(uWindTime * 1.65f.const + phase * 1.3f.const) * bendWeight * 0.75f.const
                    val swayedLocal = float3Var(float3Value(localPos.x + swayX, localPos.y, localPos.z + swayZ))

                    val worldPos = float4Var(modelMat * float4Value(swayedLocal, 1f.const))
                    val worldNrm = float3Var(normalize((modelMat * float4Value(localNrm, 0f.const)).xyz))

                    vColorInter.input set vertCol
                    vNormalInter.input set worldNrm
                    vWorldPosInter.input set worldPos.xyz
                    outPosition set cam.viewProjMat * worldPos
                }
            }
            fragmentStage {
                main {
                    val n = float3Var(normalize(vNormalInter.output))
                    val lightDir = float3Var(normalize(uSunDir * (-1f).const))
                    val ndl = float1Var(max(dot(n, lightDir), 0f.const))
                    val diffuse = float3Var(uSunColor.xyz * (ndl * uSunIntensity * 0.62f.const))
                    val lit = float3Var(vColorInter.output.xyz * (uAmbient.xyz + diffuse))

                    // Subtle distance fog matching sky/water horizon
                    val wp = vWorldPosInter.output
                    val dist = float1Var(length(float2Value(wp.x - 8f.const, wp.z - 8f.const)))
                    val fogFac = float1Var(smoothStep(26f.const, 64f.const, dist))
                    val outRgb = float3Var(mix(lit, uFog.xyz, fogFac))
                    colorOutput(outRgb, 1f.const)
                }
            }
        }
    }
}

/**
 * Simple KSL zenith-to-horizon sky gradient shader for the surrounding sky dome.
 */
class VoxelSkyGradientShader : KslShader(
    program = buildSkyProgram(),
    pipelineConfig = PipelineConfig(
        cullMethod = CullMethod.NO_CULLING,
        isWriteDepth = false
    )
) {
    var zenithColor by uniformColor("uZenithColor", Color(0.22f, 0.58f, 0.92f, 1f))
    var horizonColor by uniformColor("uHorizonColor", Color(0.68f, 0.88f, 0.98f, 1f))

    companion object {
        internal fun buildSkyProgram(): KslProgram = KslProgram("voxel-sky-gradient").apply {
            val normHeight = interStageFloat1()
            val uZenith = uniformFloat4("uZenithColor")
            val uHorizon = uniformFloat4("uHorizonColor")

            vertexStage {
                main {
                    val mvp = mvpMatrix().matrix
                    val pos = vertexAttribFloat3(Attribute.POSITIONS.name)
                    normHeight.input set clamp((pos.y + 12f.const) / 60f.const, 0f.const, 1f.const)
                    outPosition set mvp * float4Value(pos, 1f.const)
                }
            }
            fragmentStage {
                main {
                    val t = smoothStep(0.08f.const, 0.82f.const, normHeight.output)
                    val skyRgb = mix(uHorizon.xyz, uZenith.xyz, t)
                    colorOutput(skyRgb, 1f.const)
                }
            }
        }
    }
}

/**
 * Chunky 3D stepped voxel cloud shader with crisp isometric face shading (bright sunlit top,
 * softly shaded sides & underside) and smooth camera-proximity mist fade so clouds hovering
 * directly over the island never harshly clip the lens when zoomed in.
 */
class VoxelCloudShader : KslShader(
    program = buildCloudProgram(),
    pipelineConfig = PipelineConfig(
        blendMode = BlendMode.BLEND_PREMULTIPLIED_ALPHA,
        cullMethod = CullMethod.CULL_BACK_FACES,
        isWriteDepth = true
    )
) {
    var cloudColor by uniformColor("uCloudColor", Color(0.99f, 0.99f, 1.0f, 0.92f))

    companion object {
        internal fun buildCloudProgram(): KslProgram = KslProgram("voxel-cloud-shader").apply {
            val vNormalInter = interStageFloat3()
            val vViewDepthInter = interStageFloat1()
            val uCloudColor = uniformFloat4("uCloudColor")

            vertexStage {
                main {
                    val mvp = mvpMatrix().matrix
                    val pos = vertexAttribFloat3(Attribute.POSITIONS.name)
                    val nrm = vertexAttribFloat3(Attribute.NORMALS.name)
                    val clipPos = float4Var(mvp * float4Value(pos, 1f.const))
                    vNormalInter.input set nrm
                    vViewDepthInter.input set clipPos.w
                    outPosition set clipPos
                }
            }
            fragmentStage {
                main {
                    val n = float3Var(normalize(vNormalInter.output))
                    val topBoost = float1Var(max(n.y, 0f.const) * 0.10f.const)
                    val bottomShade = float1Var(max(n.y * (-1f).const, 0f.const) * 0.18f.const)
                    val sideShade = float1Var(abs(n.x) * 0.05f.const + abs(n.z) * 0.11f.const)
                    val shade = float1Var(clamp(0.96f.const + topBoost - bottomShade - sideShade, 0.74f.const, 1.04f.const))
                    val rgb = float3Var(
                        clamp(
                            uCloudColor.xyz * shade,
                            float3Value(0f.const, 0f.const, 0f.const),
                            float3Value(1f.const, 1f.const, 1f.const)
                        )
                    )
                    // Softly dissolve clouds only if the camera zooms directly inside them
                    val nearFade = float1Var(smoothStep(2.6f.const, 6.2f.const, vViewDepthInter.output))
                    val alpha = float1Var(clamp(uCloudColor.w * nearFade, 0f.const, 0.96f.const))
                    colorOutput(rgb * alpha, alpha)
                }
            }
        }
    }
}

object KoolVoxelShaders {

    /**
     * Creates a lit Blinn-Phong voxel shader configured for the active [VoxelQualityTier]:
     * - HIGH: [shadowMap] + [ssaoMap]
     * - MEDIUM: [shadowMap] only
     * - LOW: unshadowed lightweight lit shader (`shadowMap = null, ssaoMap = null`)
     */
    fun createLitVoxelShader(
        shadowMap: ShadowMap? = null,
        ssaoMap: Texture2d? = null
    ): KslBlinnPhongShader = KslBlinnPhongShader {
        color { vertexColor() }
        lighting {
            if (shadowMap != null) {
                addShadowMap(shadowMap)
            }
            uniformAmbientLight(Color(0.50f, 0.56f, 0.64f, 1f))
        }
        if (ssaoMap != null) {
            enableSsao(ssaoMap)
        }
        shininess(10f)
        specularStrength(0.14f)
    }

    fun createUnlitOpaqueVertexShader(): KslUnlitShader = KslUnlitShader {
        color { vertexColor() }
    }

    fun createUnlitTintShader(initialColor: Color, alphaBlended: Boolean = false): KslUnlitShader = KslUnlitShader {
        color { uniformColor(initialColor) }
        if (alphaBlended) {
            alphaMode = AlphaMode.Blend
            pipeline {
                blendMode = BlendMode.BLEND_PREMULTIPLIED_ALPHA
                isWriteDepth = false
                cullMethod = CullMethod.NO_CULLING
            }
        }
    }

    fun createAlphaVertexShader(): KslUnlitShader = KslUnlitShader {
        color { vertexColor() }
        alphaMode = AlphaMode.Blend
        pipeline {
            blendMode = BlendMode.BLEND_PREMULTIPLIED_ALPHA
            isWriteDepth = false
            cullMethod = CullMethod.NO_CULLING
        }
    }
}
