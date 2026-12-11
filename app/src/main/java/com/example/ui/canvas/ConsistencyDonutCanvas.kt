package com.example.ui.canvas

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.DesignStyle
import com.example.ui.theme.LocalIsleDesign
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Thick rounded-cap consistency donut ring drawn in pure Compose Canvas.
 * In Express style, the active progress arc features the playful scalloped wave
 * matching the Streak Statistics screenshot; Classic & Minimal use a smooth arc.
 */
@Composable
fun ConsistencyDonutRing(
    percent: Int,
    size: Dp = LocalIsleDesign.current.consistencyDonutSize,
    strokeWidth: Dp = LocalIsleDesign.current.consistencyDonutStroke,
    modifier: Modifier = Modifier
) {
    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    val animatedFraction by animateFloatAsState(
        targetValue = (percent.coerceIn(0, 100) / 100f),
        animationSpec = tokens.floatSpring,
        label = "consistency_donut_sweep"
    )

    val trackColor = cs.surfaceContainerHighest
    val activeColor = cs.primary
    val wavyArc = tokens.style == DesignStyle.EXPRESS

    Box(
        modifier = modifier
            .size(size)
            .testTag("stats_consistency_donut"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val strokePx = strokeWidth.toPx()
            val waveAmp = if (wavyArc) 3.6.dp.toPx() else 0f
            val radius = (this.size.minDimension - strokePx) / 2f - waveAmp - 2.dp.toPx()
            val center = Offset(this.size.width / 2f, this.size.height / 2f)

            // Full background ring
            drawCircle(
                color = trackColor,
                radius = radius,
                center = center,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )

            val sweepDeg = animatedFraction * 360f
            if (sweepDeg > 1f) {
                if (!wavyArc) {
                    drawArc(
                        color = activeColor,
                        startAngle = -90f,
                        sweepAngle = sweepDeg,
                        useCenter = false,
                        topLeft = Offset(center.x - radius, center.y - radius),
                        size = Size(radius * 2f, radius * 2f),
                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                    )
                } else {
                    // Expressive scalloped wave along the active sweep arc
                    val steps = (sweepDeg * 1.4f).toInt().coerceAtLeast(24)
                    val waveCycles = 11f
                    val path = Path()
                    for (i in 0..steps) {
                        val t = i.toFloat() / steps.toFloat()
                        val angleDeg = -90f + sweepDeg * t
                        val angleRad = angleDeg * (PI / 180.0)
                        // Taper wave gently near start/end caps so rounded ends join cleanly
                        val capFade = sin(t * PI).toFloat().coerceIn(0f, 1f)
                        val r = radius + sin(angleRad * waveCycles).toFloat() * waveAmp * (0.35f + 0.65f * capFade)
                        val px = center.x + cos(angleRad).toFloat() * r
                        val py = center.y + sin(angleRad).toFloat() * r
                        if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                    }
                    drawPath(
                        path = path,
                        color = activeColor,
                        style = Stroke(
                            width = strokePx,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = "${percent.coerceIn(0, 100)}%",
                style = MaterialTheme.typography.displayLarge,
                color = cs.onSurface
            )
            Text(
                text = stringResource(R.string.stats_consistency_label),
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant
            )
        }
    }
}
