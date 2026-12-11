package com.example.ui.island

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.example.data.local.PlacedPieceEntity
import com.example.domain.IslandCategory
import com.example.domain.IslandItemSpec
import com.example.domain.IslandMapEngine
import com.example.domain.PlacementLayer
import com.example.domain.TimeOfDay
import com.example.domain.WeatherState
import com.example.ui.FadeOutAnimEvent
import com.example.ui.PopInAnimEvent
import com.example.ui.theme.LocalIsleDesign
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

data class SelectedCellState(
    val gx: Int,
    val gy: Int,
    val isValid: Boolean,
    val footprintW: Int = 1,
    val footprintH: Int = 1
)

private data class CachedIslandRender(
    val bitmap: ImageBitmap,
    val metrics: IsoMetrics
)

/**
 * Interactive 16x16 isometric sprite builder canvas:
 * - Dynamically sizes the static ImageBitmap cache to ~2x on-screen width (capped at 2560px / < 20 MB)
 * - Scales the existing cached bitmap smoothly while pinching and re-renders once zoom settles
 * - Draws terrain (ordered by gx+gy) anchored by opaque top-center on each cell's top vertex,
 *   and objects (ordered by (gx+fw-1)+(gy+fh-1)) anchored by opaque bottom-center on each footprint's
 *   front vertex using uniform scale = TILE_W / medianTerrainOpaqueWidth
 * - When Grid tool is active, also renders every piece's footprint diamond and anchor dot
 * - Applies Day/Night and Weather purely via ColorFilter / overlay on top of the cached ImageBitmap
 */
@Composable
fun IslandBuilderCanvas(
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
    onCacheTileWidthChanged: (Int) -> Unit = {},
    modifier: Modifier = Modifier,
    quarterTurns: Int = 0,
    resetCameraTick: Int = 0
) {
    val normQuarterTurns = ((quarterTurns % 4) + 4) % 4
    val rotatedOccupancy = remember(occupancyIndex, normQuarterTurns) {
        if (normQuarterTurns == 0) {
            occupancyIndex
        } else {
            val rotatedPieces = occupancyIndex.pieces.map { p ->
                val r = rotateGridForward(p.gx, p.gy, p.footprintW.coerceAtLeast(1), p.footprintH.coerceAtLeast(1), normQuarterTurns)
                p.copy(
                    gx = r[0],
                    gy = r[1],
                    footprintW = r[2],
                    footprintH = r[3],
                    flipped = if (normQuarterTurns % 2 == 1) !p.flipped else p.flipped
                )
            }
            IslandMapEngine.OccupancyIndex(rotatedPieces)
        }
    }
    val rotatedSelectedCell = remember(selectedCell, normQuarterTurns) {
        if (selectedCell == null || normQuarterTurns == 0) {
            selectedCell
        } else {
            val r = rotateGridForward(
                selectedCell.gx,
                selectedCell.gy,
                selectedCell.footprintW.coerceAtLeast(1),
                selectedCell.footprintH.coerceAtLeast(1),
                normQuarterTurns
            )
            selectedCell.copy(gx = r[0], gy = r[1], footprintW = r[2], footprintH = r[3])
        }
    }
    val effectiveGhostFlipped = if (normQuarterTurns % 2 == 1) !ghostFlipped else ghostFlipped

    val density = LocalDensity.current
    var viewportSize by remember { mutableStateOf(IntSize(1, 1)) }
    var zoom by remember { mutableFloatStateOf(1.15f) }
    var settledZoom by remember { mutableFloatStateOf(1.15f) }
    var pan by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(resetCameraTick) {
        if (resetCameraTick > 0) {
            zoom = 1.15f
            settledZoom = 1.15f
            pan = Offset.Zero
        }
    }

    // Debounce zoom changes so we scale the old bitmap while pinching and re-render once settled
    LaunchedEffect(zoom) {
        delay(220L)
        settledZoom = zoom
    }

    val targetMetrics = remember(viewportSize, settledZoom) {
        IsoMetrics.forViewport(
            viewportW = viewportSize.width.toFloat(),
            viewportH = viewportSize.height.toFloat(),
            settledZoom = settledZoom
        )
    }

    // Request sprite decoding/upgrading at the current cache tile width
    val targetTileWInt = targetMetrics.tileW.roundToInt()
    LaunchedEffect(targetTileWInt) {
        if (viewportSize.width > 1 && viewportSize.height > 1) {
            onCacheTileWidthChanged(targetTileWInt)
        }
    }

    // Elastic pop-in scale & dust puff animation for newly placed piece
    val popProgress = remember { Animatable(1f) }
    var activePopPiece by remember { mutableStateOf<PlacedPieceEntity?>(null) }
    LaunchedEffect(popInEvent?.timestampMs) {
        if (popInEvent != null) {
            activePopPiece = popInEvent.piece
            popProgress.snapTo(0.05f)
            popProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.48f,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
            activePopPiece = null
        }
    }

    // Fade-out animation for erased piece
    val fadeProgress = remember { Animatable(1f) }
    var activeFadePiece by remember { mutableStateOf<PlacedPieceEntity?>(null) }
    LaunchedEffect(fadeOutEvent?.timestampMs) {
        if (fadeOutEvent != null) {
            activeFadePiece = fadeOutEvent.piece
            fadeProgress.snapTo(0f)
            fadeProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 320, easing = LinearEasing)
            )
            activeFadePiece = null
        }
    }

    // Ambient animation clock for water shimmer, clouds, offshore boats, and building smoke.
    // Never runs when reduced motion is enabled or when the app is paused/backgrounded.
    val tokens = LocalIsleDesign.current
    val isLifecycleResumed = com.example.ui.theme.rememberIsLifecycleResumed()
    val showAmbient = !tokens.reduceMotion && isLifecycleResumed
    val (effectiveAmbientPhase, effectiveShimmerPhase) = if (showAmbient) {
        val infinite = rememberInfiniteTransition(label = "island_ambient")
        val ambientPhase by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 16000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "ambient_phase"
        )
        val shimmerPhase by infinite.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "shimmer_phase"
        )
        ambientPhase to shimmerPhase
    } else {
        0.15f to 0f
    }

    // Swaying nature/tree sprites in the 2D fallback (drawn live with gentle wind sway when ambient motion is on)
    val swayingTreePieces = remember(rotatedOccupancy, catalogById, showAmbient, activePopPiece?.id) {
        if (!showAmbient) {
            emptyList()
        } else {
            rotatedOccupancy.objectList.filter { piece ->
                if (piece.id == activePopPiece?.id) return@filter false
                val spec = catalogById[piece.itemId]
                val id = piece.itemId.lowercase()
                spec?.category == IslandCategory.NATURE &&
                    (id.contains("tree") || id.contains("palm") || id.contains("cypress") ||
                        id.contains("olive") || id.contains("pine") || id.contains("flower") ||
                        id.contains("bougainvillea"))
            }
        }
    }
    val swayingTreeIds = remember(swayingTreePieces) {
        swayingTreePieces.mapTo(HashSet(swayingTreePieces.size)) { it.id }
    }

    // Static island cache: re-renders ONLY when placements, sprites, ref width, ring, grid, pop piece, or settled targetMetrics change.
    val excludedPopId = activePopPiece?.id
    val cachedRender = remember(
        rotatedOccupancy,
        catalogById,
        sprites,
        terrainRefWidthPx,
        expansionRing,
        showGrid,
        excludedPopId,
        swayingTreeIds,
        targetMetrics
    ) {
        CachedIslandRender(
            bitmap = renderStaticIslandCache(
                occupancyIndex = rotatedOccupancy,
                catalogById = catalogById,
                sprites = sprites,
                terrainRefWidthPx = terrainRefWidthPx,
                expansionRing = expansionRing,
                showGrid = showGrid,
                excludeObjectId = excludedPopId,
                excludeObjectIds = swayingTreeIds,
                metrics = targetMetrics,
                density = density
            ),
            metrics = targetMetrics
        )
    }

    val activeMetrics = cachedRender.metrics

    // Collect building anchor positions for subtle chimney smoke
    val buildingAnchors = remember(rotatedOccupancy, catalogById, activeMetrics) {
        rotatedOccupancy.objectList.mapNotNull { piece ->
            val spec = catalogById[piece.itemId]
            if (spec?.category == IslandCategory.BUILDINGS) {
                activeMetrics.footprintFrontVertex(piece.gx, piece.gy, piece.footprintW, piece.footprintH)
            } else null
        }
    }

    val colorFilter = remember(timeOfDay, weather) {
        buildAtmosphereColorFilter(timeOfDay, weather)
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { viewportSize = it }
            .pointerInput(Unit) {
                detectTransformGestures { _, panChange, zoomChange, _ ->
                    val newZoom = (zoom * zoomChange).coerceIn(0.65f, 2.75f)
                    zoom = newZoom
                    val maxPanX = viewportSize.width * 0.58f * newZoom
                    val maxPanY = viewportSize.height * 0.52f * newZoom
                    pan = Offset(
                        x = (pan.x + panChange.x).coerceIn(-maxPanX, maxPanX),
                        y = (pan.y + panChange.y).coerceIn(-maxPanY, maxPanY)
                    )
                }
            }
            .pointerInput(viewportSize, activeMetrics, normQuarterTurns) {
                detectTapGestures(
                    onDoubleTap = {
                        zoom = 1.15f
                        settledZoom = 1.15f
                        pan = Offset.Zero
                    },
                    onTap = { tapOffset ->
                        val (totalScale, drawOrigin) = computeViewportTransform(
                            viewportW = viewportSize.width.toFloat(),
                            viewportH = viewportSize.height.toFloat(),
                            zoom = zoom,
                            pan = pan,
                            metrics = activeMetrics
                        )
                        if (totalScale > 0f) {
                            val cacheX = (tapOffset.x - drawOrigin.x) / totalScale
                            val cacheY = (tapOffset.y - drawOrigin.y) / totalScale
                            val gridHit = activeMetrics.screenToGrid(cacheX, cacheY)
                            if (gridHit != null) {
                                val (origX, origY) = rotateGridInverseCell(
                                    gridHit.first,
                                    gridHit.second,
                                    normQuarterTurns
                                )
                                onTapCell(origX, origY)
                            }
                        }
                    }
                )
            }
    ) {
        // 1. Aegean Sea backdrop + live shimmer ripples
        drawAegeanSeaBackdrop(
            timeOfDay = timeOfDay,
            weather = weather,
            shimmerPhase = effectiveShimmerPhase
        )

        val (totalScale, drawOrigin) = computeViewportTransform(
            viewportW = size.width,
            viewportH = size.height,
            zoom = zoom,
            pan = pan,
            metrics = activeMetrics
        )
        val uniformScale = IslandSpriteCalibrator.computeUniformScale(activeMetrics.tileW, terrainRefWidthPx)
        val unit = activeMetrics.strokeUnit

        withTransform({
            translate(left = drawOrigin.x, top = drawOrigin.y)
            scale(scaleX = totalScale, scaleY = totalScale, pivot = Offset.Zero)
        }) {
            // 2. Offshore animated boats gliding around the island perimeter
            if (showAmbient) {
                drawAmbientBoats(phase = effectiveAmbientPhase, timeOfDay = timeOfDay, metrics = activeMetrics)
            }

            // 3. Single GPU blit of the cached static island with day/night + weather ColorFilter
            drawImage(
                image = cachedRender.bitmap,
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(cachedRender.bitmap.width, cachedRender.bitmap.height),
                colorFilter = colorFilter,
                filterQuality = FilterQuality.High
            )

            // 3b. Gently swaying trees & flora in 2D fallback (pivoted at footprint base)
            if (showAmbient && swayingTreePieces.isNotEmpty()) {
                val swayAmpDeg = when (weather) {
                    WeatherState.BREEZY, WeatherState.CLOUDY -> 3.6f
                    else -> 2.1f
                }
                for (tree in swayingTreePieces) {
                    val anchor = activeMetrics.footprintFrontVertex(
                        tree.gx, tree.gy, tree.footprintW, tree.footprintH
                    )
                    val seed = tree.gx * 0.71f + tree.gy * 1.13f
                    val swayDeg = sin(effectiveShimmerPhase + seed) * swayAmpDeg
                    withTransform({
                        rotate(degrees = swayDeg, pivot = anchor)
                    }) {
                        drawSinglePiece(
                            piece = tree,
                            spec = catalogById[tree.itemId],
                            sprite = sprites[tree.itemId],
                            uniformScale = uniformScale,
                            metrics = activeMetrics,
                            alpha = 1f,
                            colorFilter = colorFilter
                        )
                    }
                }
            }

            // 4. Selected cell highlight diamond + footprint outline + anchor dot + ghost preview
            if (rotatedSelectedCell != null) {
                drawSelectionHighlight(
                    selected = rotatedSelectedCell,
                    ghostItem = ghostItem,
                    ghostFlipped = effectiveGhostFlipped,
                    sprites = sprites,
                    uniformScale = uniformScale,
                    metrics = activeMetrics,
                    showAnchorDot = showGrid
                )
            }

            // 5. Newly placed piece elastic pop-in + dust puff
            val rawPopPiece = activePopPiece
            val popPiece = if (rawPopPiece != null && normQuarterTurns != 0) {
                val r = rotateGridForward(
                    rawPopPiece.gx,
                    rawPopPiece.gy,
                    rawPopPiece.footprintW.coerceAtLeast(1),
                    rawPopPiece.footprintH.coerceAtLeast(1),
                    normQuarterTurns
                )
                rawPopPiece.copy(
                    gx = r[0],
                    gy = r[1],
                    footprintW = r[2],
                    footprintH = r[3],
                    flipped = if (normQuarterTurns % 2 == 1) !rawPopPiece.flipped else rawPopPiece.flipped
                )
            } else {
                rawPopPiece
            }
            if (popPiece != null) {
                val p = popProgress.value
                val spec = catalogById[popPiece.itemId]
                val anchor = if (popPiece.layer == PlacementLayer.TERRAIN.name) {
                    activeMetrics.terrainTopVertex(popPiece.gx, popPiece.gy)
                } else {
                    activeMetrics.footprintFrontVertex(popPiece.gx, popPiece.gy, popPiece.footprintW, popPiece.footprintH)
                }

                // Expanding radial dust puff rings
                val puffT = p.coerceIn(0f, 1f)
                val puffAlpha = (1f - puffT).coerceIn(0f, 1f) * 0.58f
                if (puffAlpha > 0.02f) {
                    val dustCenter = if (popPiece.layer == PlacementLayer.TERRAIN.name) {
                        activeMetrics.cellCenter(popPiece.gx.toFloat(), popPiece.gy.toFloat())
                    } else {
                        anchor
                    }
                    for (i in 0 until 7) {
                        val angle = (i / 7f) * (2f * PI).toFloat()
                        val dist = (8f + 26f * puffT) * unit
                        val px = dustCenter.x + cos(angle) * dist
                        val py = dustCenter.y + sin(angle) * (dist * 0.5f)
                        drawCircle(
                            color = Color(0xFFF3E7CE).copy(alpha = puffAlpha),
                            radius = (7f * (1f - puffT * 0.45f) * unit).coerceAtLeast(2f * unit),
                            center = Offset(px, py)
                        )
                    }
                }

                withTransform({
                    scale(scaleX = p, scaleY = p, pivot = anchor)
                }) {
                    drawSinglePiece(
                        piece = popPiece,
                        spec = spec,
                        sprite = sprites[popPiece.itemId],
                        uniformScale = uniformScale,
                        metrics = activeMetrics,
                        alpha = 1f,
                        colorFilter = colorFilter
                    )
                }
            }

            // 6. Erased piece fade-out animation
            val rawFadePiece = activeFadePiece
            val fadePiece = if (rawFadePiece != null && normQuarterTurns != 0) {
                val r = rotateGridForward(
                    rawFadePiece.gx,
                    rawFadePiece.gy,
                    rawFadePiece.footprintW.coerceAtLeast(1),
                    rawFadePiece.footprintH.coerceAtLeast(1),
                    normQuarterTurns
                )
                rawFadePiece.copy(
                    gx = r[0],
                    gy = r[1],
                    footprintW = r[2],
                    footprintH = r[3],
                    flipped = if (normQuarterTurns % 2 == 1) !rawFadePiece.flipped else rawFadePiece.flipped
                )
            } else {
                rawFadePiece
            }
            if (fadePiece != null) {
                val t = fadeProgress.value.coerceIn(0f, 1f)
                val alpha = (1f - t).coerceIn(0f, 1f)
                if (alpha > 0.02f) {
                    withTransform({
                        translate(left = 0f, top = -14f * unit * t)
                    }) {
                        drawSinglePiece(
                            piece = fadePiece,
                            spec = catalogById[fadePiece.itemId],
                            sprite = sprites[fadePiece.itemId],
                            uniformScale = uniformScale,
                            metrics = activeMetrics,
                            alpha = alpha,
                            colorFilter = colorFilter
                        )
                    }
                }
            }

            // 7. Soft chimney smoke curls rising from placed buildings
            if (showAmbient) {
                drawChimneySmoke(
                    anchors = buildingAnchors,
                    phase = effectiveAmbientPhase,
                    timeOfDay = timeOfDay,
                    unit = unit
                )
            }
        }

        // 8. Drifting ambient clouds & atmospheric weather/day-night overlay on top of the cache
        if (showAmbient) {
            drawDriftingClouds(weather = weather, timeOfDay = timeOfDay, phase = effectiveAmbientPhase)
        }
        drawAtmosphereOverlay(timeOfDay = timeOfDay, weather = weather, phase = effectiveShimmerPhase)
    }
}

/**
 * Compact read-only preview of the user's actual sprite-based island for Onboarding
 * and the Stats "My island" card.
 */
@Composable
fun IslandPreviewCanvas(
    occupancyIndex: IslandMapEngine.OccupancyIndex,
    catalogById: Map<String, IslandItemSpec>,
    sprites: Map<String, LoadedSprite>,
    terrainRefWidthPx: Float = 64f,
    expansionRing: Int,
    weather: WeatherState,
    timeOfDay: TimeOfDay,
    modifier: Modifier = Modifier,
    cropZoom: Float = 1.45f
) {
    val density = LocalDensity.current
    var viewportSize by remember { mutableStateOf(IntSize(1, 1)) }
    val previewMetrics = remember(viewportSize, cropZoom) {
        IsoMetrics.forViewport(
            viewportW = viewportSize.width.toFloat(),
            viewportH = viewportSize.height.toFloat(),
            settledZoom = cropZoom,
            maxWidthCap = 1664
        )
    }

    val tokens = LocalIsleDesign.current
    val isLifecycleResumed = com.example.ui.theme.rememberIsLifecycleResumed()
    val showAmbient = !tokens.reduceMotion && isLifecycleResumed
    val (effShimmer, effCloud) = if (showAmbient) {
        val infinite = rememberInfiniteTransition(label = "island_preview_ambient")
        val shimmerPhase by infinite.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "preview_shimmer"
        )
        val cloudPhase by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 20000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "preview_cloud"
        )
        shimmerPhase to cloudPhase
    } else {
        0f to 0.15f
    }

    val staticBitmap = remember(occupancyIndex, catalogById, sprites, terrainRefWidthPx, expansionRing, previewMetrics) {
        renderStaticIslandCache(
            occupancyIndex = occupancyIndex,
            catalogById = catalogById,
            sprites = sprites,
            terrainRefWidthPx = terrainRefWidthPx,
            expansionRing = expansionRing,
            showGrid = false,
            excludeObjectId = null,
            metrics = previewMetrics,
            density = density
        )
    }
    val colorFilter = remember(timeOfDay, weather) {
        buildAtmosphereColorFilter(timeOfDay, weather)
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { viewportSize = it }
    ) {
        drawAegeanSeaBackdrop(
            timeOfDay = timeOfDay,
            weather = weather,
            shimmerPhase = effShimmer
        )
        val (scale, origin) = computeViewportTransform(
            viewportW = size.width,
            viewportH = size.height,
            zoom = cropZoom,
            pan = Offset.Zero,
            metrics = previewMetrics
        )
        withTransform({
            translate(left = origin.x, top = origin.y)
            scale(scaleX = scale, scaleY = scale, pivot = Offset.Zero)
        }) {
            if (showAmbient) {
                drawAmbientBoats(phase = effCloud, timeOfDay = timeOfDay, metrics = previewMetrics)
            }
            drawImage(
                image = staticBitmap,
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(staticBitmap.width, staticBitmap.height),
                colorFilter = colorFilter,
                filterQuality = FilterQuality.High
            )
        }
        if (showAmbient) {
            drawDriftingClouds(weather = weather, timeOfDay = timeOfDay, phase = effCloud)
        }
        drawAtmosphereOverlay(timeOfDay = timeOfDay, weather = weather, phase = effShimmer)
    }
}

private fun computeViewportTransform(
    viewportW: Float,
    viewportH: Float,
    zoom: Float,
    pan: Offset,
    metrics: IsoMetrics
): Pair<Float, Offset> {
    if (viewportW <= 1f || viewportH <= 1f) return 1f to Offset.Zero
    val onScreenW = IsoMetrics.onScreenIslandWidth(viewportW, viewportH, zoom)
    val totalScale = onScreenW / metrics.cacheW.toFloat()
    val centerOffsetX = (viewportW - metrics.cacheW * totalScale) * 0.5f + pan.x
    val centerOffsetY = (viewportH - metrics.cacheH * totalScale) * 0.5f + pan.y
    return totalScale to Offset(centerOffsetX, centerOffsetY)
}

/**
 * Renders the static 16x16 island into a dynamically-sized cached [ImageBitmap]:
 * 1. Terrain sorted by (gx + gy), top-center opaque pixel anchored at cell top vertex
 * 2. Optional isometric grid lines over the 16x16 cells
 * 3. Objects sorted by (gx + fw - 1) + (gy + fh - 1), bottom-center opaque pixel anchored at footprint front vertex
 * 4. When [showGrid] is on, draws each piece's footprint diamond and anchor dot for alignment inspection
 */
private fun renderStaticIslandCache(
    occupancyIndex: IslandMapEngine.OccupancyIndex,
    catalogById: Map<String, IslandItemSpec>,
    sprites: Map<String, LoadedSprite>,
    terrainRefWidthPx: Float,
    expansionRing: Int,
    showGrid: Boolean,
    excludeObjectId: Long?,
    excludeObjectIds: Set<Long> = emptySet(),
    metrics: IsoMetrics,
    density: Density
): ImageBitmap {
    val bmp = ImageBitmap(metrics.cacheW, metrics.cacheH)
    val composeCanvas = ComposeCanvas(bmp)
    val drawScope = CanvasDrawScope()
    val uniformScale = IslandSpriteCalibrator.computeUniformScale(metrics.tileW, terrainRefWidthPx)
    val unit = metrics.strokeUnit

    drawScope.draw(
        density = density,
        layoutDirection = LayoutDirection.Ltr,
        canvas = composeCanvas,
        size = Size(metrics.cacheW.toFloat(), metrics.cacheH.toFloat())
    ) {
        // Subtle coastal shallow-water foam halo under terrain tiles
        for (tile in occupancyIndex.terrainList) {
            val c = metrics.cellCenter(tile.gx.toFloat(), tile.gy.toFloat())
            drawIsoDiamond(
                center = Offset(c.x, c.y + 6f * unit),
                halfW = metrics.halfW * 1.14f,
                halfH = metrics.halfH * 1.14f,
                fill = Color(0x3D6BE5F5)
            )
        }

        // 1. Draw all terrain tiles sorted by (gx + gy)
        for (tile in occupancyIndex.terrainList) {
            if (tile.id == excludeObjectId) continue
            drawSinglePiece(
                piece = tile,
                spec = catalogById[tile.itemId],
                sprite = sprites[tile.itemId],
                uniformScale = uniformScale,
                metrics = metrics,
                alpha = 1f,
                colorFilter = null
            )
        }

        // 2. Optional 16x16 grid overlay (subtle 2:1 diamonds on unlocked land & faint outer sea guide)
        if (showGrid) {
            val minU = IslandMapEngine.unlockedMin(expansionRing)
            val maxU = IslandMapEngine.unlockedMax(expansionRing)
            for (gy in 0 until IslandMapEngine.GRID_SIZE) {
                for (gx in 0 until IslandMapEngine.GRID_SIZE) {
                    val unlocked = gx in minU..maxU && gy in minU..maxU
                    val c = metrics.cellCenter(gx.toFloat(), gy.toFloat())
                    drawIsoDiamondOutline(
                        center = c,
                        halfW = metrics.halfW,
                        halfH = metrics.halfH,
                        color = if (unlocked) Color(0x66FFFFFF) else Color(0x2299C9E0),
                        strokeWidth = (if (unlocked) 1.3f else 0.8f) * unit
                    )
                }
            }
        }

        // 3. Draw all objects sorted by (gx + fw - 1) + (gy + fh - 1)
        for (obj in occupancyIndex.objectList) {
            if (obj.id == excludeObjectId || obj.id in excludeObjectIds) continue
            drawSinglePiece(
                piece = obj,
                spec = catalogById[obj.itemId],
                sprite = sprites[obj.itemId],
                uniformScale = uniformScale,
                metrics = metrics,
                alpha = 1f,
                colorFilter = null
            )
        }

        // 4. Grid alignment verification overlay: footprint diamonds & anchor dots
        if (showGrid) {
            val dotRadius = 3.2f * unit
            val ringRadius = 4.6f * unit

            // Terrain top-vertex anchor dots
            for (tile in occupancyIndex.terrainList) {
                if (tile.id == excludeObjectId) continue
                val topAnchor = metrics.terrainTopVertex(tile.gx, tile.gy)
                drawCircle(
                    color = Color(0xCC0A1C26),
                    radius = ringRadius * 0.78f,
                    center = topAnchor
                )
                drawCircle(
                    color = Color(0xFF38BDF8),
                    radius = dotRadius * 0.78f,
                    center = topAnchor
                )
            }

            // Object footprint base diamonds + front-vertex anchor dots
            for (obj in occupancyIndex.objectList) {
                if (obj.id == excludeObjectId) continue
                val corners = metrics.footprintCorners(obj.gx, obj.gy, obj.footprintW, obj.footprintH)
                drawPolygonOutline(
                    corners = corners,
                    color = Color(0xDD2ECC71),
                    strokeWidth = 2.0f * unit
                )
                val frontAnchor = metrics.footprintFrontVertex(obj.gx, obj.gy, obj.footprintW, obj.footprintH)
                drawCircle(
                    color = Color(0xDD0B1F14),
                    radius = ringRadius,
                    center = frontAnchor
                )
                drawCircle(
                    color = Color(0xFFFFD54F),
                    radius = dotRadius,
                    center = frontAnchor
                )
            }
        }
    }
    return bmp
}

private fun DrawScope.drawSinglePiece(
    piece: PlacedPieceEntity,
    spec: IslandItemSpec?,
    sprite: LoadedSprite?,
    uniformScale: Float,
    metrics: IsoMetrics,
    alpha: Float,
    colorFilter: ColorFilter?
) {
    val isTerrain = piece.layer == PlacementLayer.TERRAIN.name
    val bmp = sprite?.bitmap
    val bounds = sprite?.bounds
    if (bmp != null && bounds != null && !sprite.isPlaceholder) {
        val placement = if (isTerrain) {
            val topVertex = metrics.terrainTopVertex(piece.gx, piece.gy)
            IslandSpriteCalibrator.computeTerrainPlacementRect(
                bounds = bounds,
                scale = uniformScale,
                cellTopVertexX = topVertex.x,
                cellTopVertexY = topVertex.y
            )
        } else {
            val frontVertex = metrics.footprintFrontVertex(piece.gx, piece.gy, piece.footprintW, piece.footprintH)
            IslandSpriteCalibrator.computeObjectPlacementRect(
                bounds = bounds,
                scale = uniformScale,
                footprintFrontVertexX = frontVertex.x,
                footprintFrontVertexY = frontVertex.y
            )
        }

        val dstLeft = placement.dstLeft.roundToInt()
        val dstTop = placement.dstTop.roundToInt()
        val dstW = placement.drawW.roundToInt().coerceAtLeast(1)
        val dstH = placement.drawH.roundToInt().coerceAtLeast(1)
        val pivot = Offset(placement.anchorX, placement.anchorY)

        withTransform({
            if (piece.flipped) {
                scale(scaleX = -1f, scaleY = 1f, pivot = pivot)
            }
        }) {
            drawImage(
                image = bmp,
                dstOffset = IntOffset(dstLeft, dstTop),
                dstSize = IntSize(dstW, dstH),
                alpha = alpha,
                colorFilter = colorFilter,
                filterQuality = FilterQuality.High
            )
        }
    } else {
        // Missing PNG file: draw clean, labeled isometric placeholder tile/block
        drawPlaceholderPiece(
            piece = piece,
            spec = spec,
            metrics = metrics,
            alpha = alpha
        )
    }
}

private fun DrawScope.drawPlaceholderPiece(
    piece: PlacedPieceEntity,
    spec: IslandItemSpec?,
    metrics: IsoMetrics,
    alpha: Float
) {
    val baseColor = Color(spec?.placeholderColorArgb ?: 0xFFE6CE9AL)
    val isTerrain = piece.layer == PlacementLayer.TERRAIN.name
    val unit = metrics.strokeUnit

    if (isTerrain) {
        val c = metrics.cellCenter(piece.gx.toFloat(), piece.gy.toFloat())
        val thickness = 10f * unit
        drawIsoBlock(
            center = c,
            halfW = metrics.halfW,
            halfH = metrics.halfH,
            height = thickness,
            topColor = baseColor.copy(alpha = alpha),
            leftColor = darkenColor(baseColor, 0.22f).copy(alpha = alpha),
            rightColor = darkenColor(baseColor, 0.36f).copy(alpha = alpha)
        )
        if (!piece.isStarter) {
            drawPlaceholderLabel(
                text = (spec?.displayName ?: piece.itemId).take(8),
                center = Offset(c.x, c.y + 3f * unit),
                textSizePx = 9.5f * unit,
                alpha = alpha * 0.85f
            )
        }
    } else {
        val fw = piece.footprintW.coerceAtLeast(1)
        val fh = piece.footprintH.coerceAtLeast(1)
        val corners = metrics.footprintCorners(piece.gx, piece.gy, fw, fh)
        val center = Offset(
            x = (corners[0].x + corners[2].x) * 0.5f,
            y = (corners[0].y + corners[2].y) * 0.5f
        )
        val span = (fw + fh) * 0.5f
        val blockH = when (spec?.category) {
            IslandCategory.BUILDINGS -> 34f * span.coerceAtMost(1.8f) * unit
            IslandCategory.NATURE -> 26f * unit
            IslandCategory.WATER -> 10f * unit
            else -> 18f * unit
        }

        // Inset footprint slightly for clean placeholder prism
        val insetCorners = corners.map { corner ->
            Offset(
                x = center.x + (corner.x - center.x) * 0.84f,
                y = center.y + (corner.y - center.y) * 0.84f
            )
        }

        // Soft ground shadow
        drawPolygonFill(
            corners = insetCorners.map { Offset(it.x + 3f * unit, it.y + 3f * unit) },
            color = Color(0x36000000).copy(alpha = 0.22f * alpha)
        )

        drawIsoPrism(
            baseCorners = insetCorners,
            height = blockH,
            topColor = baseColor.copy(alpha = alpha),
            leftColor = darkenColor(baseColor, 0.16f).copy(alpha = alpha),
            rightColor = darkenColor(baseColor, 0.30f).copy(alpha = alpha)
        )

        if (spec?.category == IslandCategory.BUILDINGS) {
            val roofCorners = insetCorners.map { corner ->
                Offset(
                    x = center.x + (corner.x - center.x) * 0.65f,
                    y = center.y - blockH + (corner.y - center.y) * 0.65f - 1f * unit
                )
            }
            drawPolygonFill(
                corners = roofCorners,
                color = Color(0xFF1E88E5).copy(alpha = alpha)
            )
        }

        val label = (spec?.displayName ?: piece.itemId).take(10)
        drawPlaceholderLabel(
            text = label,
            center = Offset(center.x, center.y - blockH - 6f * unit),
            textSizePx = 10.5f * unit,
            alpha = alpha
        )
    }
}

private fun DrawScope.drawPlaceholderLabel(
    text: String,
    center: Offset,
    textSizePx: Float,
    alpha: Float
) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.argb((235 * alpha).toInt().coerceIn(0, 255), 248, 252, 250)
        textSize = textSizePx
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        setShadowLayer(3f, 0f, 1f, android.graphics.Color.argb((190 * alpha).toInt(), 10, 20, 28))
    }
    drawContext.canvas.nativeCanvas.drawText(text, center.x, center.y, paint)
}

private fun DrawScope.drawSelectionHighlight(
    selected: SelectedCellState,
    ghostItem: IslandItemSpec?,
    ghostFlipped: Boolean,
    sprites: Map<String, LoadedSprite>,
    uniformScale: Float,
    metrics: IsoMetrics,
    showAnchorDot: Boolean
) {
    val highlightColor = if (selected.isValid) Color(0xFF2ECC71) else Color(0xFFFF5252)
    val unit = metrics.strokeUnit

    for (dy in 0 until selected.footprintH) {
        for (dx in 0 until selected.footprintW) {
            val c = metrics.cellCenter((selected.gx + dx).toFloat(), (selected.gy + dy).toFloat())
            drawIsoDiamond(
                center = c,
                halfW = metrics.halfW * 0.98f,
                halfH = metrics.halfH * 0.98f,
                fill = highlightColor.copy(alpha = 0.28f)
            )
        }
    }

    val fpCorners = metrics.footprintCorners(selected.gx, selected.gy, selected.footprintW, selected.footprintH)
    drawPolygonOutline(
        corners = fpCorners,
        color = highlightColor,
        strokeWidth = 2.4f * unit
    )

    if (ghostItem != null) {
        val ghostPiece = PlacedPieceEntity(
            itemId = ghostItem.id,
            layer = ghostItem.layer.name,
            gx = selected.gx,
            gy = selected.gy,
            footprintW = selected.footprintW,
            footprintH = selected.footprintH,
            flipped = ghostFlipped,
            isStarter = false
        )
        drawSinglePiece(
            piece = ghostPiece,
            spec = ghostItem,
            sprite = sprites[ghostItem.id],
            uniformScale = uniformScale,
            metrics = metrics,
            alpha = if (selected.isValid) 0.72f else 0.38f,
            colorFilter = if (!selected.isValid) ColorFilter.tint(Color(0x99FF5252), BlendMode.SrcAtop) else null
        )
    }

    if (showAnchorDot) {
        val anchor = if (ghostItem?.layer == PlacementLayer.TERRAIN) {
            metrics.terrainTopVertex(selected.gx, selected.gy)
        } else {
            metrics.footprintFrontVertex(selected.gx, selected.gy, selected.footprintW, selected.footprintH)
        }
        drawCircle(color = Color(0xDD0B1F14), radius = 5.0f * unit, center = anchor)
        drawCircle(color = highlightColor, radius = 3.4f * unit, center = anchor)
    }
}

private fun DrawScope.drawAegeanSeaBackdrop(
    timeOfDay: TimeOfDay,
    weather: WeatherState,
    shimmerPhase: Float
) {
    val seaStops = when (timeOfDay) {
        TimeOfDay.DAWN -> listOf(Color(0xFF397DA4), Color(0xFF205884), Color(0xFF13365D))
        TimeOfDay.DAY -> listOf(Color(0xFF1BB3C9), Color(0xFF1079B4), Color(0xFF0A437E))
        TimeOfDay.DUSK -> listOf(Color(0xFF2E6B98), Color(0xFF1E4478), Color(0xFF10244D))
        TimeOfDay.NIGHT -> listOf(Color(0xFF103152), Color(0xFF0A1F3B), Color(0xFF051022))
    }
    drawRect(
        brush = Brush.verticalGradient(seaStops),
        size = size
    )

    // Soft central turquoise lagoon glow behind the island
    val lagoonGlow = when (timeOfDay) {
        TimeOfDay.NIGHT -> Color(0x2A2D87B8)
        TimeOfDay.DUSK -> Color(0x3647B8CC)
        TimeOfDay.DAWN -> Color(0x3D55D6DC)
        TimeOfDay.DAY -> Color(0x4A3CE8E4)
    }
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(lagoonGlow, Color.Transparent),
            center = Offset(size.width * 0.5f, size.height * 0.54f),
            radius = size.minDimension * 0.62f
        ),
        topLeft = Offset.Zero,
        size = size
    )

    val shimmerAlpha = when {
        timeOfDay == TimeOfDay.NIGHT -> 0.16f
        weather == WeatherState.CLOUDY -> 0.14f
        else -> 0.28f
    }
    val shimmerColor = when (timeOfDay) {
        TimeOfDay.DAWN -> Color(0xFFFFDFBA).copy(alpha = shimmerAlpha)
        TimeOfDay.DUSK -> Color(0xFFFFB784).copy(alpha = shimmerAlpha)
        TimeOfDay.NIGHT -> Color(0xFFA8D4FF).copy(alpha = shimmerAlpha)
        TimeOfDay.DAY -> Color(0xFFD2FAFF).copy(alpha = shimmerAlpha)
    }

    val rows = 12
    val cols = 6
    for (r in 0 until rows) {
        for (c in 0 until cols) {
            val seed = r * 13 + c * 7
            val fx = ((c + 0.5f + ((r % 2) * 0.45f)) / cols.toFloat())
            val fy = (r + 0.5f) / rows.toFloat()
            val wave = sin(shimmerPhase + seed * 0.7f)
            val cx = size.width * fx + wave * 14f
            val cy = size.height * fy
            val len = 22f + (wave + 1f) * 12f
            drawLine(
                color = shimmerColor,
                start = Offset(cx - len * 0.5f, cy),
                end = Offset(cx + len * 0.5f, cy),
                strokeWidth = 2.4f
            )
        }
    }
}

private fun DrawScope.drawAmbientBoats(phase: Float, timeOfDay: TimeOfDay, metrics: IsoMetrics) {
    val hullColor = if (timeOfDay == TimeOfDay.NIGHT) Color(0xFF5D6B7A) else Color(0xFFEFECE6)
    val sailColor = if (timeOfDay == TimeOfDay.NIGHT) Color(0xFF8FA8C8) else Color(0xFFFFFFFF)
    val wakeColor = Color(0x45B3F0FF)
    val u = metrics.strokeUnit

    val boats = listOf(
        Triple(phase, 1.8f, 14.5f),
        Triple((phase + 0.52f) % 1f, 14.2f, 2.2f)
    )
    boats.forEachIndexed { idx, (t, baseGx, baseGy) ->
        val angle = t * (2f * PI).toFloat()
        val gx = baseGx + cos(angle) * 1.1f
        val gy = baseGy + sin(angle) * 1.1f
        val pos = metrics.cellCenter(gx, gy)
        val bob = sin(angle * 4f + idx) * 2.5f * u
        val bx = pos.x
        val by = pos.y + bob

        drawOval(
            color = wakeColor,
            topLeft = Offset(bx - 16f * u, by + 2f * u),
            size = Size(32f * u, 9f * u)
        )
        val hull = Path().apply {
            moveTo(bx - 11f * u, by + 2f * u)
            lineTo(bx + 11f * u, by + 2f * u)
            lineTo(bx + 7f * u, by + 7f * u)
            lineTo(bx - 7f * u, by + 7f * u)
            close()
        }
        drawPath(hull, hullColor)
        val sail = Path().apply {
            moveTo(bx, by - 14f * u)
            lineTo(bx + 8f * u, by + 1f * u)
            lineTo(bx, by + 1f * u)
            close()
        }
        drawPath(sail, sailColor)
    }
}

private fun DrawScope.drawChimneySmoke(
    anchors: List<Offset>,
    phase: Float,
    timeOfDay: TimeOfDay,
    unit: Float
) {
    if (anchors.isEmpty()) return
    val smokeBase = if (timeOfDay == TimeOfDay.NIGHT) Color(0xFFB6C6DC) else Color(0xFFF5F7FA)
    anchors.take(10).forEachIndexed { idx, anchor ->
        for (p in 0 until 3) {
            val t = (phase * 2.5f + idx * 0.27f + p * 0.33f) % 1f
            val alpha = sin(t * PI).toFloat().coerceIn(0f, 1f) * 0.36f
            val driftX = (sin(t * 5f + idx) * 6f + t * 9f) * unit
            val riseY = (46f + t * 34f) * unit
            drawCircle(
                color = smokeBase.copy(alpha = alpha),
                radius = (4f + t * 6f) * unit,
                center = Offset(anchor.x + driftX, anchor.y - riseY)
            )
        }
    }
}

private fun DrawScope.drawDriftingClouds(
    weather: WeatherState,
    timeOfDay: TimeOfDay,
    phase: Float
) {
    val cloudCount = when (weather) {
        WeatherState.SUNNY, WeatherState.VACATION -> 2
        WeatherState.BREEZY -> 3
        WeatherState.MISTY -> 5
        WeatherState.CLOUDY -> 7
    }
    val cloudAlpha = when (weather) {
        WeatherState.SUNNY, WeatherState.VACATION -> 0.14f
        WeatherState.BREEZY -> 0.20f
        WeatherState.MISTY -> 0.32f
        WeatherState.CLOUDY -> 0.44f
    }
    val cloudTint = when (timeOfDay) {
        TimeOfDay.DAWN -> Color(0xFFFFD6C2)
        TimeOfDay.DUSK -> Color(0xFFE6B0B8)
        TimeOfDay.NIGHT -> Color(0xFF4B6288)
        TimeOfDay.DAY -> Color(0xFFFFFFFF)
    }.copy(alpha = cloudAlpha)

    for (i in 0 until cloudCount) {
        val speed = 0.7f + (i % 3) * 0.25f
        val fracX = ((phase * speed + i * 0.23f) % 1.35f) - 0.18f
        val cx = size.width * fracX
        val cy = size.height * (0.10f + (i % 4) * 0.13f)
        val r = 28f + (i % 3) * 14f
        drawCircle(cloudTint, radius = r, center = Offset(cx, cy))
        drawCircle(cloudTint, radius = r * 0.78f, center = Offset(cx + r * 0.75f, cy + 4f))
        drawCircle(cloudTint, radius = r * 0.72f, center = Offset(cx - r * 0.72f, cy + 5f))
    }
}

private fun buildAtmosphereColorFilter(timeOfDay: TimeOfDay, weather: WeatherState): ColorFilter? {
    val matrix = ColorMatrix()
    when (timeOfDay) {
        TimeOfDay.DAY -> Unit
        TimeOfDay.DAWN -> matrix.setToScale(1.06f, 0.96f, 0.90f, 1f)
        TimeOfDay.DUSK -> matrix.setToScale(0.98f, 0.80f, 0.78f, 1f)
        TimeOfDay.NIGHT -> matrix.setToScale(0.56f, 0.64f, 0.86f, 1f)
    }
    if (weather == WeatherState.CLOUDY || weather == WeatherState.MISTY) {
        val sat = ColorMatrix().apply {
            setToSaturation(if (weather == WeatherState.CLOUDY) 0.76f else 0.88f)
        }
        matrix.timesAssign(sat)
    }
    return if (timeOfDay == TimeOfDay.DAY && weather != WeatherState.CLOUDY && weather != WeatherState.MISTY) {
        null
    } else {
        ColorFilter.colorMatrix(matrix)
    }
}

private fun DrawScope.drawAtmosphereOverlay(
    timeOfDay: TimeOfDay,
    weather: WeatherState,
    phase: Float
) {
    val overlayColor = when (timeOfDay) {
        TimeOfDay.DAWN -> Color(0x22FF9E7D)
        TimeOfDay.DUSK -> Color(0x2C7C4DFF)
        TimeOfDay.NIGHT -> Color(0x380A1432)
        TimeOfDay.DAY -> Color.Transparent
    }
    if (overlayColor != Color.Transparent) {
        drawRect(color = overlayColor, size = size)
    }

    if (timeOfDay == TimeOfDay.NIGHT) {
        for (i in 0 until 14) {
            val sx = size.width * (((i * 37 + 11) % 97) / 100f)
            val sy = size.height * (((i * 19 + 5) % 34) / 100f)
            val twinkle = 0.35f + 0.55f * ((sin(phase + i * 1.4f) + 1f) * 0.5f)
            drawCircle(
                color = Color(0xFFE8F1FF).copy(alpha = twinkle),
                radius = if (i % 3 == 0) 2.2f else 1.4f,
                center = Offset(sx, sy)
            )
        }
    }

    when (weather) {
        WeatherState.CLOUDY -> drawRect(color = Color(0x246A7C8E), size = size)
        WeatherState.MISTY -> drawRect(color = Color(0x16B0C4D8), size = size)
        WeatherState.VACATION -> drawRect(color = Color(0x14FFD54F), size = size)
        else -> Unit
    }
}

private fun DrawScope.drawIsoDiamond(
    center: Offset,
    halfW: Float,
    halfH: Float,
    fill: Color
) {
    val p = Path().apply {
        moveTo(center.x, center.y - halfH)
        lineTo(center.x + halfW, center.y)
        lineTo(center.x, center.y + halfH)
        lineTo(center.x - halfW, center.y)
        close()
    }
    drawPath(p, fill)
}

private fun DrawScope.drawIsoDiamondOutline(
    center: Offset,
    halfW: Float,
    halfH: Float,
    color: Color,
    strokeWidth: Float
) {
    val p = Path().apply {
        moveTo(center.x, center.y - halfH)
        lineTo(center.x + halfW, center.y)
        lineTo(center.x, center.y + halfH)
        lineTo(center.x - halfW, center.y)
        close()
    }
    drawPath(p, color, style = Stroke(width = strokeWidth))
}

private fun DrawScope.drawPolygonOutline(
    corners: List<Offset>,
    color: Color,
    strokeWidth: Float
) {
    if (corners.size < 3) return
    val p = Path().apply {
        moveTo(corners[0].x, corners[0].y)
        for (i in 1 until corners.size) {
            lineTo(corners[i].x, corners[i].y)
        }
        close()
    }
    drawPath(p, color, style = Stroke(width = strokeWidth))
}

private fun DrawScope.drawPolygonFill(
    corners: List<Offset>,
    color: Color
) {
    if (corners.size < 3) return
    val p = Path().apply {
        moveTo(corners[0].x, corners[0].y)
        for (i in 1 until corners.size) {
            lineTo(corners[i].x, corners[i].y)
        }
        close()
    }
    drawPath(p, color)
}

private fun DrawScope.drawIsoPrism(
    baseCorners: List<Offset>,
    height: Float,
    topColor: Color,
    leftColor: Color,
    rightColor: Color
) {
    if (baseCorners.size != 4) return
    val top = baseCorners.map { Offset(it.x, it.y - height) }
    val leftFace = listOf(top[3], top[2], baseCorners[2], baseCorners[3])
    val rightFace = listOf(top[1], top[2], baseCorners[2], baseCorners[1])
    drawPolygonFill(leftFace, leftColor)
    drawPolygonFill(rightFace, rightColor)
    drawPolygonFill(top, topColor)
}

private fun DrawScope.drawIsoBlock(
    center: Offset,
    halfW: Float,
    halfH: Float,
    height: Float,
    topColor: Color,
    leftColor: Color,
    rightColor: Color
) {
    val top = Path().apply {
        moveTo(center.x, center.y - halfH)
        lineTo(center.x + halfW, center.y)
        lineTo(center.x, center.y + halfH)
        lineTo(center.x - halfW, center.y)
        close()
    }
    val left = Path().apply {
        moveTo(center.x - halfW, center.y)
        lineTo(center.x, center.y + halfH)
        lineTo(center.x, center.y + halfH + height)
        lineTo(center.x - halfW, center.y + height)
        close()
    }
    val right = Path().apply {
        moveTo(center.x + halfW, center.y)
        lineTo(center.x, center.y + halfH)
        lineTo(center.x, center.y + halfH + height)
        lineTo(center.x + halfW, center.y + height)
        close()
    }
    drawPath(left, leftColor)
    drawPath(right, rightColor)
    drawPath(top, topColor)
}

private fun darkenColor(color: Color, factor: Float): Color {
    val keep = (1f - factor).coerceIn(0f, 1f)
    return Color(
        red = color.red * keep,
        green = color.green * keep,
        blue = color.blue * keep,
        alpha = color.alpha
    )
}

private fun rotateGridForward(gx: Int, gy: Int, fw: Int, fh: Int, quarterTurns: Int): IntArray {
    val g = IslandMapEngine.GRID_SIZE
    return when (((quarterTurns % 4) + 4) % 4) {
        1 -> intArrayOf(g - gy - fh, gx, fh, fw)
        2 -> intArrayOf(g - gx - fw, g - gy - fh, fw, fh)
        3 -> intArrayOf(gy, g - gx - fw, fh, fw)
        else -> intArrayOf(gx, gy, fw, fh)
    }
}

private fun rotateGridInverseCell(rx: Int, ry: Int, quarterTurns: Int): Pair<Int, Int> {
    val maxIdx = IslandMapEngine.GRID_SIZE - 1
    return when (((quarterTurns % 4) + 4) % 4) {
        1 -> ry to (maxIdx - rx)
        2 -> (maxIdx - rx) to (maxIdx - ry)
        3 -> (maxIdx - ry) to rx
        else -> rx to ry
    }
}
