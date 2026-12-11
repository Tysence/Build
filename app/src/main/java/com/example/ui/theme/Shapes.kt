package com.example.ui.theme

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/**
 * Smooth scalloped "cookie" shape matching Material 3 Expressive Cookie9Sided / Cookie12Sided
 * silhouettes used for icon badges, profile avatar, and Express FAB.
 */
class CookieShape(
    private val lobes: Int = 12,
    private val amplitudeFraction: Float = 0.085f
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val path = Path()
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val maxR = minOf(size.width, size.height) * 0.5f
        val amp = maxR * amplitudeFraction
        val baseR = maxR - amp
        val steps = lobes * 12

        for (i in 0..steps) {
            val theta = (2.0 * PI * i / steps) - (PI / 2.0)
            val r = baseR + amp * cos(lobes * theta).toFloat()
            val x = cx + r * cos(theta).toFloat()
            val y = cy + r * sin(theta).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return Outline.Generic(path)
    }
}

val Cookie9Shape: Shape = CookieShape(lobes = 9, amplitudeFraction = 0.085f)
val Cookie12Shape: Shape = CookieShape(lobes = 12, amplitudeFraction = 0.075f)
val SoftScallop6Shape: Shape = CookieShape(lobes = 6, amplitudeFraction = 0.105f)
val Clover4Shape: Shape = CookieShape(lobes = 4, amplitudeFraction = 0.145f)

/**
 * Superellipse / soft squircle silhouette (n ≈ 3.4) used for Best streak, Active days,
 * Activity heatmap, and Focus time badges in Express style.
 */
class SoftSquircleShape(
    private val exponent: Double = 3.2
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val path = Path()
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val rx = size.width * 0.48f
        val ry = size.height * 0.48f
        val steps = 72
        val invExp = 2.0 / exponent
        for (i in 0..steps) {
            val theta = 2.0 * PI * i / steps
            val c = cos(theta)
            val s = sin(theta)
            val x = cx + (rx * sign(c) * abs(c).pow(invExp)).toFloat()
            val y = cy + (ry * sign(s) * abs(s).pow(invExp)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return Outline.Generic(path)
    }
}

val ExpressSquircleShape: Shape = SoftSquircleShape()
