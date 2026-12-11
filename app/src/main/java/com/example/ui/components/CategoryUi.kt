package com.example.ui.components

import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.WorkOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.AppCategory
import com.example.ui.theme.DesignStyle
import com.example.ui.theme.LocalIsleDesign

val WarningOrange = Color(0xFFFF9F43)

@Composable
fun warningAccentColor(): Color =
    if (LocalIsleDesign.current.isDark) WarningOrange else Color(0xFFD97706)

fun readableAppTint(rawArgb: Long, isDark: Boolean): Color {
    val base = Color(rawArgb)
    return if (isDark) base else lerp(base, Color(0xFF141815), 0.24f)
}

@StringRes
fun categoryLabelRes(category: AppCategory): Int = when (category) {
    AppCategory.ALL -> R.string.cat_all
    AppCategory.SOCIAL -> R.string.cat_social
    AppCategory.VIDEO -> R.string.cat_video
    AppCategory.GAMES -> R.string.cat_games
    AppCategory.AUDIO -> R.string.cat_audio
    AppCategory.PRODUCTIVITY -> R.string.cat_productivity
    AppCategory.NEWS -> R.string.cat_news
    AppCategory.MAPS -> R.string.cat_maps
    AppCategory.OTHER -> R.string.cat_other
}

fun categoryIcon(category: AppCategory): ImageVector = when (category) {
    AppCategory.ALL -> Icons.Rounded.Layers
    AppCategory.SOCIAL -> Icons.Rounded.Forum
    AppCategory.VIDEO -> Icons.Rounded.PlayCircle
    AppCategory.GAMES -> Icons.Rounded.SportsEsports
    AppCategory.AUDIO -> Icons.Rounded.Headphones
    AppCategory.PRODUCTIVITY -> Icons.Rounded.WorkOutline
    AppCategory.NEWS -> Icons.Rounded.MenuBook
    AppCategory.MAPS -> Icons.Rounded.Map
    AppCategory.OTHER -> Icons.Rounded.Apps
}

fun categoryAccentColor(category: AppCategory): Color = when (category) {
    AppCategory.ALL -> Color(0xFF2ECC71)
    AppCategory.SOCIAL -> Color(0xFF60A5FA)
    AppCategory.VIDEO -> Color(0xFFF43F5E)
    AppCategory.GAMES -> Color(0xFFA78BFA)
    AppCategory.AUDIO -> Color(0xFF2DD4BF)
    AppCategory.PRODUCTIVITY -> Color(0xFF84CC16)
    AppCategory.NEWS -> Color(0xFFF59E0B)
    AppCategory.MAPS -> Color(0xFF38BDF8)
    AppCategory.OTHER -> Color(0xFF94A3B8)
}

/**
 * Horizontal row of pill category chips with colored icons matching the Streak screenshots.
 */
@Composable
fun CategoryChipsRow(
    categories: List<AppCategory>,
    selectedCategory: AppCategory,
    onSelectCategory: (AppCategory) -> Unit,
    modifier: Modifier = Modifier,
    showIcons: Boolean = true,
    trailingContent: (@Composable () -> Unit)? = null
) {
    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(tokens.rowSpacing)
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(if (tokens.style == DesignStyle.MINIMAL) 8.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            categories.forEach { category ->
                val selected = category == selectedCategory
                val isClassic = tokens.style == DesignStyle.CLASSIC
                val isMinimal = tokens.style == DesignStyle.MINIMAL
                val unselectedBg = if (isMinimal) cs.surfaceContainer else cs.surfaceContainerLow
                val bg by animateColorAsState(
                    targetValue = if (selected) cs.primary else unselectedBg,
                    label = "cat_chip_bg_${category.name}"
                )
                val fg by animateColorAsState(
                    targetValue = when {
                        selected -> cs.onPrimary
                        isMinimal -> cs.onSurfaceVariant
                        else -> cs.onSurface
                    },
                    label = "cat_chip_fg_${category.name}"
                )
                val rawCatColor = categoryAccentColor(category)
                val iconTint = when {
                    selected -> cs.onPrimary
                    tokens.isDark -> rawCatColor
                    else -> lerp(rawCatColor, Color(0xFF141815), 0.20f)
                }

                val chipShape = if (isClassic || isMinimal) {
                    RoundedCornerShape(12.dp)
                } else {
                    RoundedCornerShape(tokens.pillCornerRadius)
                }
                val chipBorder = if (isClassic && !selected) {
                    BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.75f))
                } else null

                // Visual 36-38dp chip wrapped in a >=44dp touch target via invisible vertical padding
                Box(
                    modifier = Modifier
                        .heightIn(min = tokens.touchTargetMin)
                        .premiumSelectionScale(selected, selectedScale = 1.03f)
                        .clip(chipShape)
                        .premiumClickable(pressedScale = 0.93f) { onSelectCategory(category) }
                        .padding(vertical = 3.dp)
                        .testTag("category_chip_${category.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = chipShape,
                        color = bg,
                        border = chipBorder,
                        modifier = Modifier.height(tokens.filterChipHeight)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = if (isMinimal) 15.dp else 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (showIcons && !isClassic && !isMinimal) {
                                Icon(
                                    imageVector = categoryIcon(category),
                                    contentDescription = null,
                                    tint = iconTint,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Text(
                                text = stringResource(categoryLabelRes(category)),
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold
                                ),
                                color = fg,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        if (trailingContent != null) {
            trailingContent()
        }
    }
}

/**
 * Express flat progress bar with a subtle trailing end-dot matching Screenshot 3.
 */
@Composable
fun ExpressDotProgressBar(
    progress: Float,
    fillColor: Color,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    height: Dp = LocalIsleDesign.current.progressBarHeight,
    modifier: Modifier = Modifier
) {
    val tokens = LocalIsleDesign.current
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = if (tokens.reduceMotion) snap() else tokens.floatSpring,
        label = "dot_progress_fill"
    )
    val animatedFillColor by animateColorAsState(
        targetValue = fillColor,
        label = "dot_progress_color"
    )
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
    ) {
        val clamped = animatedProgress.coerceIn(0f, 1f)
        val barH = size.height
        val radius = barH / 2f
        val dotRadius = barH * 0.48f
        val gap = barH * 0.9f
        val barWidth = (size.width - dotRadius * 2f - gap).coerceAtLeast(12f)

        // Track
        drawRoundRect(
            color = trackColor,
            topLeft = Offset.Zero,
            size = Size(barWidth, barH),
            cornerRadius = CornerRadius(radius, radius)
        )

        // Active fill
        if (clamped > 0.01f) {
            val fillW = (barWidth * clamped).coerceAtLeast(barH)
            drawRoundRect(
                color = animatedFillColor,
                topLeft = Offset.Zero,
                size = Size(fillW, barH),
                cornerRadius = CornerRadius(radius, radius)
            )
        }

        // Trailing end dot
        drawCircle(
            color = if (clamped >= 0.99f) animatedFillColor else trackColor,
            radius = dotRadius,
            center = Offset(size.width - dotRadius, barH / 2f)
        )
    }
}

/**
 * Reusable pill segmented tab switch (e.g. Week|Month|Year or Overview|Activity).
 * 46dp total height with a 36dp selected pill while keeping the full 46dp touch target.
 */
@Composable
fun <T> ExpressSegmentedPill(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    tagPrefix: String,
    modifier: Modifier = Modifier
) {
    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    val isBordered = tokens.style == DesignStyle.CLASSIC || tokens.style == DesignStyle.MINIMAL
    val outerShape = if (isBordered) RoundedCornerShape(14.dp) else RoundedCornerShape(tokens.pillCornerRadius)
    val innerShape = if (isBordered) RoundedCornerShape(11.dp) else RoundedCornerShape(tokens.pillCornerRadius)

    val selectedIndex = options.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    val count = options.size.coerceAtLeast(1)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(tokens.segmentedControlHeight),
        shape = outerShape,
        color = cs.surfaceContainerLow,
        border = if (isBordered) BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.75f)) else null
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 5.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            val gap = 4.dp
            val totalGap = gap * (count - 1)
            val segmentWidth = ((maxWidth - totalGap) / count).coerceAtLeast(1.dp)
            val indicatorOffset by animateDpAsState(
                targetValue = (segmentWidth + gap) * selectedIndex,
                animationSpec = if (tokens.reduceMotion) snap() else PremiumMotion.FluidDpSpring,
                label = "seg_indicator_offset_$tagPrefix"
            )

            // Smooth sliding active pill behind the segment labels
            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(segmentWidth)
                    .height(tokens.segmentedPillHeight)
                    .clip(innerShape)
                    .background(cs.primary)
            )

            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalAlignment = Alignment.CenterVertically
            ) {
                options.forEach { (value, label) ->
                    val isSelected = value == selected
                    val fg by animateColorAsState(
                        targetValue = if (isSelected) cs.onPrimary else cs.onSurfaceVariant,
                        label = "seg_fg_${tagPrefix}_$value"
                    )
                    // Full 46dp touch area around the 36dp visual pill
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(tokens.segmentedControlHeight)
                            .clip(innerShape)
                            .premiumClickable(pressedScale = 0.95f) { onSelect(value) }
                            .testTag("${tagPrefix}_${value.toString().lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold
                            ),
                            color = fg,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
