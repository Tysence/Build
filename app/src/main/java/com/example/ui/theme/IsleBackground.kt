package com.example.ui.theme

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Renders the user-selected surface background: Solid, Gradient, Dots, or True-Black OLED.
 */
@Composable
fun IsleSurfaceBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(if (tokens.backgroundStyle == BackgroundStyle.OLED_BLACK) Color.Black else cs.background)
    ) {
        Crossfade(
            targetState = tokens.backgroundStyle,
            animationSpec = tween(
                durationMillis = tokens.motion.themeColorMs,
                easing = tokens.motion.emphasizedDecel
            ),
            label = "isle_surface_backdrop_style"
        ) { style ->
            when (style) {
                BackgroundStyle.SOLID -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(cs.background)
                    )
                }
                BackgroundStyle.OLED_BLACK -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black)
                    )
                }
                BackgroundStyle.GRADIENT -> {
                    val topTint = cs.primaryContainer.copy(alpha = if (tokens.isDark) 0.36f else 0.42f)
                    val midTint = cs.background
                    val bottomTint = cs.primaryContainer.copy(alpha = if (tokens.isDark) 0.16f else 0.20f)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to topTint,
                                    0.48f to midTint,
                                    1.0f to bottomTint
                                )
                            )
                    )
                }
                BackgroundStyle.DOTS -> {
                    val bg = cs.background
                    val dotColor = cs.onBackground.copy(alpha = if (tokens.isDark) 0.08f else 0.085f)
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(bg)
                    ) {
                        val spacing = 22.dp.toPx()
                        val radius = 1.35.dp.toPx()
                        var y = spacing * 0.5f
                        while (y < size.height) {
                            var x = spacing * 0.5f
                            while (x < size.width) {
                                drawCircle(
                                    color = dotColor,
                                    radius = radius,
                                    center = Offset(x, y)
                                )
                                x += spacing
                            }
                            y += spacing
                        }
                    }
                }
            }
        }
        content()
    }
}

/**
 * Flat tonal surface card matching Express (26dp default corners, 22dp rows, 30dp grid cards,
 * zero shadows) while adapting cleanly to Classic and Minimal.
 */
@Composable
fun IsleCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    shape: androidx.compose.ui.graphics.Shape = MaterialTheme.shapes.large,
    content: @Composable () -> Unit
) {
    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    val showBorder = tokens.cardBorderWidth > 0.dp ||
        (tokens.backgroundStyle == BackgroundStyle.OLED_BLACK && tokens.style != DesignStyle.EXPRESS)
    val border = if (showBorder) {
        BorderStroke(
            width = if (tokens.cardBorderWidth > 0.dp) tokens.cardBorderWidth else 1.dp,
            color = cs.outlineVariant.copy(alpha = if (tokens.style == DesignStyle.MINIMAL) 0.72f else 0.55f)
        )
    } else null

    Card(
        modifier = modifier,
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = border
    ) {
        content()
    }
}
