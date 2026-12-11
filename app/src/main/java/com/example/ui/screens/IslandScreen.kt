package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddLocationAlt
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Construction
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MonetizationOn
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.IslandEconomy
import com.example.domain.IslandItemSpec
import com.example.domain.IslandMapEngine
import com.example.domain.TimeOfDayOverride
import com.example.ui.IsleUiState
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.example.ui.components.motionButtonPress
import com.example.ui.components.motionStaggeredEntrance
import com.example.ui.components.premiumClickable
import com.example.ui.components.premiumSelectionScale
import com.example.ui.components.warningAccentColor
import com.example.ui.components.weatherIcon
import com.example.ui.components.weatherLabelRes
import com.example.ui.island.IslandBuildSheet
import com.example.ui.island.IslandBuilderCanvas
import com.example.ui.island.SelectedCellState
import com.example.ui.theme.DesignStyle
import com.example.ui.theme.LocalIsleDesign
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private enum class BuilderTool {
    PLACE,
    ERASE
}

@Composable
fun IslandScreen(
    state: IsleUiState,
    onPlacePiece: (spec: IslandItemSpec, gx: Int, gy: Int, flipped: Boolean) -> Unit,
    onErasePieceAt: (gx: Int, gy: Int) -> Unit,
    onExpandIsland: () -> Unit,
    onInsufficientFunds: () -> Unit,
    onCycleTimeOverride: (TimeOfDayOverride) -> Unit,
    onCacheTileWidthChanged: (Int) -> Unit = {},
    onBack: (() -> Unit)? = null,
    externallyHosted: Boolean = false,
    isRouteActive: Boolean = true
) {
    if (onBack != null) {
        BackHandler(onBack = onBack)
    }
    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    val warnColor = warningAccentColor()

    val catalogById = remember(state.islandCatalog) {
        state.islandCatalog.associateBy { it.id }
    }

    var activeTool by remember { mutableStateOf(BuilderTool.PLACE) }
    var selectedItemId by remember(state.islandCatalog) {
        mutableStateOf(
            state.islandCatalog.firstOrNull { it.unlockLevel <= state.islandLevel }?.id
                ?: state.islandCatalog.firstOrNull()?.id
        )
    }
    val isFlipped = false
    val showGrid = false
    var showBuildSheet by remember { mutableStateOf(false) }
    var selectedGridCell by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    val activeItemSpec: IslandItemSpec? = selectedItemId?.let { catalogById[it] }
        ?: state.islandCatalog.firstOrNull()

    // Animate ONLY surrounding HUD controls (never the 3D SurfaceView container) when Island opens.
    var hudVisible by remember { mutableStateOf(tokens.reduceMotion) }
    LaunchedEffect(Unit) {
        hudVisible = true
    }

    // Shake animation for Coins & Energy chips when insufficient funds occurs
    val chipShakeOffset = remember { Animatable(0f) }
    var showInsufficientBanner by remember { mutableStateOf(false) }
    LaunchedEffect(state.islandFeedback.insufficientFundsTick) {
        if (state.islandFeedback.insufficientFundsTick > 0) {
            showInsufficientBanner = true
            val steps = listOf(-12f, 12f, -9f, 9f, -5f, 5f, 0f)
            for (target in steps) {
                chipShakeOffset.animateTo(target, animationSpec = tween(durationMillis = 42))
            }
            delay(2400L)
            showInsufficientBanner = false
        }
    }

    // Brief calm refund banner when erasing a piece
    var showRefundBanner by remember { mutableStateOf(false) }
    LaunchedEffect(state.islandFeedback.lastRefundTick) {
        if (state.islandFeedback.lastRefundTick > 0 && state.islandFeedback.lastRefundCoins > 0) {
            showRefundBanner = true
            delay(1800L)
            showRefundBanner = false
        }
    }

    // Compute validity of currently selected cell using O(1) OccupancyIndex
    val selectedCellState: SelectedCellState? = remember(
        selectedGridCell,
        activeTool,
        activeItemSpec,
        isFlipped,
        state.occupancyIndex,
        state.prefs.islandExpansionRing,
        state.islandLevel
    ) {
        val cell = selectedGridCell ?: return@remember null
        val (gx, gy) = cell
        if (activeTool == BuilderTool.PLACE) {
            val spec = activeItemSpec ?: return@remember null
            val (fw, fh) = IslandMapEngine.effectiveFootprint(spec, isFlipped)
            val valid = IslandMapEngine.validatePlacement(
                index = state.occupancyIndex,
                spec = spec,
                gx = gx,
                gy = gy,
                flipped = isFlipped,
                expansionRing = state.prefs.islandExpansionRing,
                islandLevel = state.islandLevel
            ) == IslandMapEngine.PlacementValidation.VALID
            SelectedCellState(gx = gx, gy = gy, isValid = valid, footprintW = fw, footprintH = fh)
        } else {
            val target = IslandMapEngine.findEraseTarget(state.occupancyIndex, gx, gy)
            if (target != null) {
                SelectedCellState(
                    gx = target.gx,
                    gy = target.gy,
                    isValid = true,
                    footprintW = target.footprintW,
                    footprintH = target.footprintH
                )
            } else {
                SelectedCellState(gx = gx, gy = gy, isValid = false, footprintW = 1, footprintH = 1)
            }
        }
    }

    val eraseTargetAtSelected = remember(selectedGridCell, activeTool, state.occupancyIndex) {
        if (activeTool == BuilderTool.ERASE && selectedGridCell != null) {
            val (gx, gy) = selectedGridCell!!
            IslandMapEngine.findEraseTarget(state.occupancyIndex, gx, gy)
        } else null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                start = tokens.screenGutter,
                end = tokens.screenGutter,
                top = 8.dp,
                bottom = if (tokens.useFloatingNavBar) 84.dp else 12.dp
            )
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        // Full-height rounded card housing the 3D voxel (or 2D sprite + Compose effects overlay) builder
        val context = androidx.compose.ui.platform.LocalContext.current
        val islandRenderer = remember(context, state.prefs.highGraphicIslandEnabled) {
            com.example.ui.island.resolveIslandRenderer(
                context = context,
                highGraphicEnabled = state.prefs.highGraphicIslandEnabled
            )
        }
        Box(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize()
                .clip(RoundedCornerShape(tokens.cardCornerRadius))
                .testTag("island_builder_card")
        ) {
            islandRenderer.RenderBuilder(
                occupancyIndex = state.occupancyIndex,
                catalogById = catalogById,
                sprites = state.loadedSprites,
                terrainRefWidthPx = state.terrainRefWidthPx,
                expansionRing = state.prefs.islandExpansionRing,
                weather = state.weather,
                timeOfDay = state.timeOfDay,
                showGrid = showGrid,
                selectedCell = selectedCellState,
                ghostItem = if (activeTool == BuilderTool.PLACE) activeItemSpec else null,
                ghostFlipped = isFlipped,
                popInEvent = state.islandFeedback.lastPopIn,
                fadeOutEvent = state.islandFeedback.lastFadeOut,
                onTapCell = { gx, gy ->
                    val alreadySelected = selectedGridCell == (gx to gy)
                    if (alreadySelected && selectedCellState?.isValid == true) {
                        if (activeTool == BuilderTool.PLACE && activeItemSpec != null) {
                            if (state.prefs.coins < activeItemSpec.coinCost ||
                                state.prefs.bankedEnergy < activeItemSpec.energyCost
                            ) {
                                onInsufficientFunds()
                            } else {
                                onPlacePiece(activeItemSpec, gx, gy, isFlipped)
                                selectedGridCell = null
                            }
                        } else if (activeTool == BuilderTool.ERASE) {
                            onErasePieceAt(gx, gy)
                            selectedGridCell = null
                        }
                    } else {
                        selectedGridCell = gx to gy
                    }
                },
                onCacheTileWidthChanged = onCacheTileWidthChanged,
                islandLevel = state.islandLevel,
                refundCoins = state.islandFeedback.lastRefundCoins,
                refundTick = state.islandFeedback.lastRefundTick,
                externallyHosted = externallyHosted,
                isRouteActive = isRouteActive,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("isometric_island_canvas")
            )

            // TOP FLOATING BAR: Coins, Energy, Level chips on left; Weather + Time-of-day toggle on right
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .motionStaggeredEntrance(index = 0, visible = hudVisible, slideDistanceDp = (-10).dp)
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                // Coins, Energy (shaking on insufficient funds), and Level chips (with optional Minimal back pill)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onBack != null) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xCC0E0F0F),
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .premiumClickable(pressedScale = 0.88f, onClick = onBack)
                                .testTag("minimal_island_back")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = stringResource(R.string.cd_navigate_back),
                                    tint = Color.White,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.offset { IntOffset(chipShakeOffset.value.roundToInt(), 0) },
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FloatingMetricChip(
                            icon = Icons.Rounded.MonetizationOn,
                            text = state.prefs.coins.toString(),
                            iconTint = if (showInsufficientBanner) warnColor else cs.primary,
                            testTag = "island_coins_chip"
                        )
                        FloatingMetricChip(
                            icon = Icons.Rounded.Bolt,
                            text = state.prefs.bankedEnergy.toString(),
                            iconTint = if (showInsufficientBanner) warnColor else cs.primary,
                            testTag = "island_energy_chip"
                        )
                    }

                    FloatingMetricChip(
                        icon = Icons.Rounded.Star,
                        text = stringResource(R.string.builder_level_badge, state.islandLevel),
                        iconTint = cs.primary,
                        testTag = "island_level_chip"
                    )
                }

                // Weather + Time-of-Day Auto/Dawn/Day/Dusk/Night cycler
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val nextOverride = when (state.prefs.timeOverride) {
                        TimeOfDayOverride.AUTO -> TimeOfDayOverride.DAWN
                        TimeOfDayOverride.DAWN -> TimeOfDayOverride.DAY
                        TimeOfDayOverride.DAY -> TimeOfDayOverride.DUSK
                        TimeOfDayOverride.DUSK -> TimeOfDayOverride.NIGHT
                        TimeOfDayOverride.NIGHT -> TimeOfDayOverride.AUTO
                    }
                    val timeLabel = when (state.prefs.timeOverride) {
                        TimeOfDayOverride.AUTO -> stringResource(R.string.time_auto)
                        TimeOfDayOverride.DAWN -> stringResource(R.string.time_dawn)
                        TimeOfDayOverride.DAY -> stringResource(R.string.time_day)
                        TimeOfDayOverride.DUSK -> stringResource(R.string.time_dusk)
                        TimeOfDayOverride.NIGHT -> stringResource(R.string.time_night)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(tokens.pillCornerRadius))
                            .premiumClickable(pressedScale = 0.92f) { onCycleTimeOverride(nextOverride) }
                            .padding(vertical = 4.dp)
                            .testTag("island_time_toggle"),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(tokens.pillCornerRadius),
                            color = cs.surfaceContainerLow.copy(alpha = 0.88f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = if (state.prefs.timeOverride == TimeOfDayOverride.NIGHT) {
                                        Icons.Rounded.NightsStay
                                    } else {
                                        Icons.Rounded.WbTwilight
                                    },
                                    contentDescription = timeLabel,
                                    tint = cs.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = timeLabel,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = cs.onSurface
                                )
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(tokens.pillCornerRadius),
                        color = cs.surfaceContainerLow.copy(alpha = 0.84f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = weatherIcon(state.weather),
                                contentDescription = null,
                                tint = cs.primary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = stringResource(weatherLabelRes(state.weather)),
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurface
                            )
                        }
                    }
                }
            }

            // GENTLE FEEDBACK BANNERS: "Use your phone less to earn more" or coin refund notice
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 92.dp, start = 16.dp, end = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AnimatedVisibility(
                    visible = showInsufficientBanner,
                    enter = fadeIn() + slideInVertically { -it / 2 },
                    exit = fadeOut() + slideOutVertically { -it / 2 }
                ) {
                    Surface(
                        shape = RoundedCornerShape(tokens.pillCornerRadius),
                        color = cs.surfaceContainerHigh.copy(alpha = 0.96f),
                        modifier = Modifier.testTag("island_insufficient_banner")
                    ) {
                        Text(
                            text = stringResource(R.string.island_insufficient_funds),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = warnColor,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }
                }

                AnimatedVisibility(
                    visible = showRefundBanner && !showInsufficientBanner,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Surface(
                        shape = RoundedCornerShape(tokens.pillCornerRadius),
                        color = cs.primaryContainer.copy(alpha = 0.94f)
                    ) {
                        Text(
                            text = stringResource(
                                R.string.builder_refund_notice,
                                state.islandFeedback.lastRefundCoins
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            // BOTTOM FLOATING CONTROLS: Contextual Place/Erase confirm pill + Tool Dock + Cookie Build Button
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .motionStaggeredEntrance(index = 1, visible = hudVisible, slideDistanceDp = 12.dp)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Contextual confirm pill when a cell is tapped on the isometric grid
                val sel = selectedCellState
                AnimatedVisibility(
                    visible = sel != null,
                    enter = if (tokens.reduceMotion) {
                        fadeIn(tween(tokens.motion.instantMs))
                    } else {
                        fadeIn(tween(tokens.motion.fastMs, easing = tokens.motion.emphasizedDecel)) +
                            slideInVertically(animationSpec = tokens.motion.spatialOffsetSpring) { it / 2 }
                    },
                    exit = if (tokens.reduceMotion) {
                        fadeOut(tween(tokens.motion.instantMs))
                    } else {
                        fadeOut(tween(tokens.motion.fastMs, easing = tokens.motion.emphasizedAccel)) +
                            slideOutVertically(animationSpec = tokens.motion.spatialOffsetSpring) { it / 2 }
                    },
                    label = "island_confirm_pill_visibility"
                ) {
                    if (sel != null) {
                        if (activeTool == BuilderTool.PLACE && activeItemSpec != null) {
                            val canAfford = state.prefs.coins >= activeItemSpec.coinCost &&
                                state.prefs.bankedEnergy >= activeItemSpec.energyCost
                            val placeInteraction = remember { MutableInteractionSource() }
                            Button(
                                onClick = {
                                    if (!sel.isValid) return@Button
                                    if (!canAfford) {
                                        onInsufficientFunds()
                                    } else {
                                        onPlacePiece(activeItemSpec, sel.gx, sel.gy, isFlipped)
                                        selectedGridCell = null
                                    }
                                },
                                enabled = sel.isValid,
                                interactionSource = placeInteraction,
                                shape = RoundedCornerShape(tokens.pillCornerRadius),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (sel.isValid) cs.primary else cs.error,
                                    contentColor = if (sel.isValid) cs.onPrimary else cs.onError
                                ),
                                modifier = Modifier
                                    .motionButtonPress(placeInteraction, enabled = sel.isValid)
                                    .testTag("island_confirm_place_button")
                            ) {
                                Text(
                                    text = if (sel.isValid) {
                                        stringResource(
                                            R.string.builder_place_action,
                                            activeItemSpec.displayName,
                                            activeItemSpec.coinCost,
                                            activeItemSpec.energyCost
                                        )
                                    } else {
                                        stringResource(R.string.builder_cannot_place_here)
                                    },
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        } else if (activeTool == BuilderTool.ERASE) {
                            val refund = eraseTargetAtSelected?.let {
                                IslandEconomy.calculateEraseCoinRefund(it.coinCostPaid)
                            } ?: 0
                            val eraseInteraction = remember { MutableInteractionSource() }
                            Button(
                                onClick = {
                                    if (sel.isValid) {
                                        onErasePieceAt(sel.gx, sel.gy)
                                        selectedGridCell = null
                                    }
                                },
                                enabled = sel.isValid,
                                interactionSource = eraseInteraction,
                                shape = RoundedCornerShape(tokens.pillCornerRadius),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = cs.error,
                                    contentColor = cs.onError
                                ),
                                modifier = Modifier
                                    .motionButtonPress(eraseInteraction, enabled = sel.isValid)
                                    .testTag("island_confirm_erase_button")
                            ) {
                                Text(
                                    text = if (sel.isValid) {
                                        stringResource(R.string.builder_erase_action, refund)
                                    } else {
                                        stringResource(R.string.builder_nothing_to_erase)
                                    },
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }

                // Bottom row: Floating tool bar (Place, Erase) + Cookie Build button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Tool dock pill: Place, Erase
                    Surface(
                        shape = RoundedCornerShape(tokens.pillCornerRadius),
                        color = cs.surfaceContainerLow.copy(alpha = 0.92f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ToolIconButton(
                                icon = Icons.Rounded.AddLocationAlt,
                                contentDescription = stringResource(R.string.builder_tool_place),
                                active = activeTool == BuilderTool.PLACE,
                                testTag = "island_tool_place",
                                onClick = {
                                    activeTool = BuilderTool.PLACE
                                }
                            )
                            ToolIconButton(
                                icon = Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.builder_tool_erase),
                                active = activeTool == BuilderTool.ERASE,
                                testTag = "island_tool_erase",
                                onClick = {
                                    activeTool = BuilderTool.ERASE
                                }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    // Build / tool action button
                    val buildButtonShape = if (tokens.style == DesignStyle.CLASSIC) {
                        RoundedCornerShape(16.dp)
                    } else {
                        tokens.fabShape
                    }
                    Surface(
                        shape = buildButtonShape,
                        color = cs.primary,
                        modifier = Modifier
                            .size(tokens.fabSize)
                            .clip(buildButtonShape)
                            .premiumClickable(pressedScale = 0.88f) { showBuildSheet = true }
                            .testTag("island_build_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Construction,
                                contentDescription = stringResource(R.string.builder_sheet_title),
                                tint = cs.onPrimary,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showBuildSheet) {
        IslandBuildSheet(
            catalog = state.islandCatalog,
            sprites = state.loadedSprites,
            selectedItemId = activeItemSpec?.id,
            islandLevel = state.islandLevel,
            coins = state.prefs.coins,
            bankedEnergy = state.prefs.bankedEnergy,
            nextExpansion = state.nextExpansion,
            onSelectItem = { spec ->
                selectedItemId = spec.id
                activeTool = BuilderTool.PLACE
            },
            onExpandIsland = onExpandIsland,
            onInsufficientFunds = onInsufficientFunds,
            onDismiss = { showBuildSheet = false }
        )
    }
}

@Composable
private fun FloatingMetricChip(
    icon: ImageVector,
    text: String,
    iconTint: Color,
    testTag: String
) {
    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(tokens.pillCornerRadius),
        color = cs.surfaceContainerLow.copy(alpha = 0.90f),
        modifier = Modifier.testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = cs.onSurface
            )
        }
    }
}

@Composable
private fun ToolIconButton(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    val bgColor by animateColorAsState(
        targetValue = if (active) cs.primary else Color.Transparent,
        animationSpec = tokens.motion.colorSpec,
        label = "island_tool_bg_$testTag"
    )
    val iconColor by animateColorAsState(
        targetValue = if (active) cs.onPrimary else cs.onSurface,
        animationSpec = tokens.motion.colorSpec,
        label = "island_tool_fg_$testTag"
    )
    Box(
        modifier = Modifier
            .size(tokens.actionButtonSize)
            .premiumSelectionScale(active, selectedScale = 1.06f)
            .clip(CircleShape)
            .background(bgColor)
            .premiumClickable(pressedScale = 0.88f, onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconColor,
            modifier = Modifier.size(tokens.iconSize)
        )
    }
}
