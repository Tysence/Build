package com.example.ui.canvas

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import com.example.ui.theme.CompletionEffect
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private data class ConfettiPiece(
    val startXFrac: Float,
    val velocityX: Float,
    val startYFrac: Float,
    val fallSpeed: Float,
    val sizeDp: Float,
    val rotationSpeed: Float,
    val phase: Float,
    val color: Color,
    val isCircle: Boolean
)

/**
 * Calm celebratory completion effect drawn in pure Compose Canvas (Confetti or Sparkles).
 */
@Composable
fun ConfettiOverlay(
    triggerKey: Int,
    effect: CompletionEffect = CompletionEffect.CONFETTI,
    reduceMotion: Boolean = false,
    modifier: Modifier = Modifier
) {
    if (triggerKey <= 0 || effect == CompletionEffect.NONE || reduceMotion) return

    val progress = remember(triggerKey) { Animatable(0f) }
    val pieces = remember(triggerKey, effect) {
        val rng = Random(triggerKey * 7919)
        val palette = if (effect == CompletionEffect.SPARKLES) {
            listOf(
                Color(0xFF2ECC71),
                Color(0xFFF2CC8F),
                Color(0xFFFFFFFF),
                Color(0xFF7BE8A6),
                Color(0xFFF7B267)
            )
        } else {
            listOf(
                Color(0xFF2ECC71),
                Color(0xFF4ECDC4),
                Color(0xFFF7B267),
                Color(0xFF81B29A),
                Color(0xFFE07A5F),
                Color(0xFFF2CC8F),
                Color(0xFF9FB7E5)
            )
        }
        val count = if (effect == CompletionEffect.SPARKLES) 42 else 72
        List(count) {
            ConfettiPiece(
                startXFrac = if (effect == CompletionEffect.SPARKLES) 0.12f + rng.nextFloat() * 0.76f else rng.nextFloat(),
                velocityX = (rng.nextFloat() - 0.5f) * (if (effect == CompletionEffect.SPARKLES) 0.22f else 0.35f),
                startYFrac = if (effect == CompletionEffect.SPARKLES) 0.16f + rng.nextFloat() * 0.55f else -0.08f - rng.nextFloat() * 0.35f,
                fallSpeed = if (effect == CompletionEffect.SPARKLES) -0.18f - rng.nextFloat() * 0.22f else 0.75f + rng.nextFloat() * 0.65f,
                sizeDp = if (effect == CompletionEffect.SPARKLES) 7f + rng.nextFloat() * 8f else 6f + rng.nextFloat() * 6f,
                rotationSpeed = (rng.nextFloat() - 0.5f) * 520f,
                phase = rng.nextFloat() * 6.28f,
                color = palette[rng.nextInt(palette.size)],
                isCircle = rng.nextFloat() < 0.3f
            )
        }
    }

    LaunchedEffect(triggerKey, effect) {
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = if (effect == CompletionEffect.SPARKLES) 1800 else 3200,
                easing = LinearEasing
            )
        )
    }

    val t = progress.value
    if (t >= 1f) return

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val alpha = if (effect == CompletionEffect.SPARKLES) {
            val fadeIn = (t / 0.22f).coerceIn(0f, 1f)
            val fadeOut = ((1f - t) / 0.45f).coerceIn(0f, 1f)
            (fadeIn * fadeOut).coerceIn(0f, 1f)
        } else {
            if (t > 0.72f) ((1f - t) / 0.28f).coerceIn(0f, 1f) else 1f
        }

        for (p in pieces) {
            val sway = sin(t * 9f + p.phase) * if (effect == CompletionEffect.SPARKLES) 10f else 24f
            val x = w * (p.startXFrac + p.velocityX * t) + sway
            val y = h * (p.startYFrac + p.fallSpeed * t * 1.15f)
            if (y < -40f || y > h + 40f) continue

            val px = p.sizeDp * density
            val pieceColor = p.color.copy(alpha = alpha)

            if (effect == CompletionEffect.SPARKLES) {
                val twinkle = 0.55f + 0.45f * kotlin.math.abs(sin(t * 14f + p.phase))
                val arm = px * 0.65f * twinkle
                val stroke = (px * 0.18f).coerceAtLeast(2f)
                drawLine(
                    color = pieceColor,
                    start = Offset(x - arm, y),
                    end = Offset(x + arm, y),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = pieceColor,
                    start = Offset(x, y - arm),
                    end = Offset(x, y + arm),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = Color.White.copy(alpha = alpha * 0.85f),
                    radius = stroke * 0.75f,
                    center = Offset(x, y)
                )
            } else if (p.isCircle) {
                drawCircle(
                    color = pieceColor,
                    radius = px * 0.45f,
                    center = Offset(x, y)
                )
            } else {
                val wobbleScale = (0.4f + 0.6f * kotlin.math.abs(cos(t * 10f + p.phase)))
                rotate(degrees = p.rotationSpeed * t, pivot = Offset(x, y)) {
                    drawRect(
                        color = pieceColor,
                        topLeft = Offset(x - px * 0.5f, y - px * 0.3f * wobbleScale),
                        size = Size(px, px * 0.6f * wobbleScale)
                    )
                }
            }
        }
    }
}
