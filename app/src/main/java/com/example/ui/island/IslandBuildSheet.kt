package com.example.ui.island

import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MonetizationOn
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.ExpansionSpec
import com.example.domain.IslandCategory
import com.example.domain.IslandItemSpec
import com.example.domain.IslandMapEngine
import com.example.ui.components.MotionSheetContent
import com.example.ui.components.motionButtonPress
import com.example.ui.theme.IsleCard
import com.example.ui.theme.LocalIsleDesign

@StringRes
fun islandCategoryLabelRes(category: IslandCategory): Int = when (category) {
    IslandCategory.TERRAIN -> R.string.builder_tab_terrain
    IslandCategory.NATURE -> R.string.builder_tab_nature
    IslandCategory.PROPS -> R.string.builder_tab_props
    IslandCategory.WATER -> R.string.builder_tab_water
    IslandCategory.BUILDINGS -> R.string.builder_tab_buildings
}

/**
 * Express-styled Build Sheet with 5 category tabs (Terrain, Nature, Props, Water, Buildings),
 * item sprite previews, coin & energy cost badges, unlock levels, and the "Expand island" action.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IslandBuildSheet(
    catalog: List<IslandItemSpec>,
    sprites: Map<String, LoadedSprite>,
    selectedItemId: String?,
    islandLevel: Int,
    coins: Int,
    bankedEnergy: Int,
    nextExpansion: ExpansionSpec?,
    onSelectItem: (IslandItemSpec) -> Unit,
    onExpandIsland: () -> Unit,
    onInsufficientFunds: () -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    var selectedCategory by remember { mutableStateOf(IslandCategory.TERRAIN) }

    val itemsInTab = remember(catalog, selectedCategory) {
        catalog.filter { it.category == selectedCategory }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = cs.background
    ) {
        MotionSheetContent {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = tokens.screenGutter)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
            // Header + balance pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.builder_sheet_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = cs.onBackground
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CostMiniPill(
                        icon = Icons.Rounded.MonetizationOn,
                        text = coins.toString(),
                        containerColor = cs.primaryContainer,
                        contentColor = cs.onPrimaryContainer
                    )
                    CostMiniPill(
                        icon = Icons.Rounded.Bolt,
                        text = bankedEnergy.toString(),
                        containerColor = cs.primaryContainer,
                        contentColor = cs.onPrimaryContainer
                    )
                }
            }

            // Expand Island Card
            ExpandIslandBannerCard(
                nextExpansion = nextExpansion,
                islandLevel = islandLevel,
                coins = coins,
                bankedEnergy = bankedEnergy,
                onExpandClick = {
                    if (nextExpansion != null) {
                        if (islandLevel >= nextExpansion.requiredLevel &&
                            (coins < nextExpansion.coinCost || bankedEnergy < nextExpansion.energyCost)
                        ) {
                            onInsufficientFunds()
                            onDismiss()
                        } else if (islandLevel >= nextExpansion.requiredLevel) {
                            onExpandIsland()
                            onDismiss()
                        }
                    }
                }
            )

            // 5 Category Tabs: Terrain, Nature, Props, Water, Buildings (38dp visual chip inside 44dp touch target)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IslandCategory.entries.forEach { cat ->
                    val selected = cat == selectedCategory
                    val chipBg by animateColorAsState(
                        targetValue = if (selected) cs.primary else cs.surfaceContainerLow,
                        animationSpec = tokens.motion.colorSpec,
                        label = "build_cat_bg_${cat.name}"
                    )
                    val chipFg by animateColorAsState(
                        targetValue = if (selected) cs.onPrimary else cs.onSurfaceVariant,
                        animationSpec = tokens.motion.colorSpec,
                        label = "build_cat_fg_${cat.name}"
                    )
                    Box(
                        modifier = Modifier
                            .heightIn(min = tokens.touchTargetMin)
                            .clip(RoundedCornerShape(tokens.pillCornerRadius))
                            .clickable { selectedCategory = cat }
                            .padding(vertical = 3.dp)
                            .testTag("build_tab_${cat.folderName}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(tokens.pillCornerRadius),
                            color = chipBg,
                            modifier = Modifier.height(tokens.filterChipHeight)
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = stringResource(islandCategoryLabelRes(cat)),
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold
                                    ),
                                    color = chipFg
                                )
                            }
                        }
                    }
                }
            }

            // Grid of items for the active category
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(320.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 8.dp)
            ) {
                items(itemsInTab, key = { it.id }) { spec ->
                    val locked = islandLevel < spec.unlockLevel
                    val affordable = coins >= spec.coinCost && bankedEnergy >= spec.energyCost
                    val isSelected = spec.id == selectedItemId
                    BuildCatalogItemCard(
                        spec = spec,
                        sprite = sprites[spec.id],
                        isSelected = isSelected,
                        isLocked = locked,
                        canAfford = affordable,
                        onClick = {
                            if (!locked) {
                                onSelectItem(spec)
                                onDismiss()
                            }
                        }
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun ExpandIslandBannerCard(
    nextExpansion: ExpansionSpec?,
    islandLevel: Int,
    coins: Int,
    bankedEnergy: Int,
    onExpandClick: () -> Unit
) {
    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme

    IsleCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = cs.primaryContainer,
        shape = RoundedCornerShape(tokens.rowCardCornerRadius)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = tokens.cardPadding, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(tokens.cookieBadgeSize)
                    .clip(tokens.badgeShape)
                    .background(cs.primary.copy(alpha = 0.20f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.OpenInFull,
                    contentDescription = null,
                    tint = cs.onPrimaryContainer,
                    modifier = Modifier.size(tokens.iconSize)
                )
            }

            if (nextExpansion == null) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.builder_expand_max_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = cs.onPrimaryContainer
                    )
                    Text(
                        text = stringResource(R.string.builder_expand_max_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onPrimaryContainer.copy(alpha = 0.80f)
                    )
                }
            } else {
                val side = IslandMapEngine.unlockedMax(nextExpansion.ringIndex) -
                    IslandMapEngine.unlockedMin(nextExpansion.ringIndex) + 1
                val levelLocked = islandLevel < nextExpansion.requiredLevel

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.builder_expand_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = cs.onPrimaryContainer
                    )
                    Text(
                        text = if (levelLocked) {
                            stringResource(R.string.builder_unlocks_level, nextExpansion.requiredLevel)
                        } else {
                            stringResource(
                                R.string.builder_expand_cost_desc,
                                side,
                                side,
                                nextExpansion.coinCost,
                                nextExpansion.energyCost
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onPrimaryContainer.copy(alpha = 0.85f)
                    )
                }

                val expandInteraction = remember { MutableInteractionSource() }
                Button(
                    onClick = onExpandClick,
                    enabled = !levelLocked,
                    interactionSource = expandInteraction,
                    shape = RoundedCornerShape(tokens.pillCornerRadius),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .motionButtonPress(expandInteraction, enabled = !levelLocked)
                        .testTag("builder_expand_button")
                ) {
                    if (levelLocked) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.builder_level_short, nextExpansion.requiredLevel))
                    } else {
                        Text(
                            text = "${nextExpansion.coinCost}c · ${nextExpansion.energyCost}e",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BuildCatalogItemCard(
    spec: IslandItemSpec,
    sprite: LoadedSprite?,
    isSelected: Boolean,
    isLocked: Boolean,
    canAfford: Boolean,
    onClick: () -> Unit
) {
    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme

    Surface(
        shape = RoundedCornerShape(tokens.rowCardCornerRadius),
        color = if (isSelected) cs.primaryContainer else cs.surfaceContainerLow,
        border = if (isSelected) BorderStroke(2.dp, cs.primary) else null,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(tokens.rowCardCornerRadius))
            .clickable(enabled = !isLocked, onClick = onClick)
            .alpha(if (isLocked) 0.62f else 1f)
            .testTag("build_item_${spec.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Sprite preview box
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(66.dp)
                    .clip(RoundedCornerShape(tokens.iconTileCornerRadius))
                    .background(cs.surfaceContainerHigh.copy(alpha = 0.7f)),
                contentAlignment = Alignment.Center
            ) {
                val bmp = sprite?.bitmap
                if (bmp != null && !sprite.isPlaceholder) {
                    Image(
                        bitmap = bmp,
                        contentDescription = spec.displayName,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(6.dp)
                    )
                } else {
                    PlaceholderTilePreview(
                        color = Color(spec.placeholderColorArgb),
                        isBuilding = spec.category == IslandCategory.BUILDINGS,
                        modifier = Modifier.size(56.dp)
                    )
                }

                // Footprint chip top-right if larger than 1x1
                if (spec.footprintW > 1 || spec.footprintH > 1) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp),
                        shape = RoundedCornerShape(tokens.pillCornerRadius),
                        color = cs.background.copy(alpha = 0.80f)
                    ) {
                        Text(
                            text = "${spec.footprintW}×${spec.footprintH}",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onBackground,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                if (isLocked) {
                    Surface(
                        shape = RoundedCornerShape(tokens.pillCornerRadius),
                        color = cs.background.copy(alpha = 0.88f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = cs.onSurfaceVariant,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = stringResource(R.string.builder_level_short, spec.unlockLevel),
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurface
                            )
                        }
                    }
                }
            }

            Text(
                text = spec.displayName,
                style = MaterialTheme.typography.titleSmall,
                color = if (isSelected) cs.onPrimaryContainer else cs.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val chipBg = if (canAfford || isLocked) cs.surfaceContainerHighest else cs.error.copy(alpha = 0.18f)
                val chipFg = if (canAfford || isLocked) cs.onSurface else cs.error
                CostMiniPill(
                    icon = Icons.Rounded.MonetizationOn,
                    text = "${spec.coinCost}",
                    containerColor = chipBg,
                    contentColor = chipFg
                )
                CostMiniPill(
                    icon = Icons.Rounded.Bolt,
                    text = "${spec.energyCost}",
                    containerColor = chipBg,
                    contentColor = chipFg
                )
            }
        }
    }
}

@Composable
private fun CostMiniPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    containerColor: Color,
    contentColor: Color
) {
    val tokens = LocalIsleDesign.current
    Surface(
        shape = RoundedCornerShape(tokens.pillCornerRadius),
        color = containerColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = contentColor
            )
        }
    }
}

@Composable
private fun PlaceholderTilePreview(
    color: Color,
    isBuilding: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height * 0.44f
        val hw = size.width * 0.40f
        val hh = hw * 0.5f
        val h = if (isBuilding) size.height * 0.34f else size.height * 0.22f

        val top = Path().apply {
            moveTo(cx, cy - hh)
            lineTo(cx + hw, cy)
            lineTo(cx, cy + hh)
            lineTo(cx - hw, cy)
            close()
        }
        val left = Path().apply {
            moveTo(cx - hw, cy)
            lineTo(cx, cy + hh)
            lineTo(cx, cy + hh + h)
            lineTo(cx - hw, cy + h)
            close()
        }
        val right = Path().apply {
            moveTo(cx + hw, cy)
            lineTo(cx, cy + hh)
            lineTo(cx, cy + hh + h)
            lineTo(cx + hw, cy + h)
            close()
        }
        drawPath(left, color.copy(red = color.red * 0.82f, green = color.green * 0.82f, blue = color.blue * 0.82f))
        drawPath(right, color.copy(red = color.red * 0.68f, green = color.green * 0.68f, blue = color.blue * 0.68f))
        drawPath(top, color)
        if (isBuilding) {
            val dome = Path().apply {
                moveTo(cx, cy - hh * 0.6f)
                lineTo(cx + hw * 0.6f, cy)
                lineTo(cx, cy + hh * 0.6f)
                lineTo(cx - hw * 0.6f, cy)
                close()
            }
            drawPath(dome, Color(0xFF1E88E5))
        }
    }
}
