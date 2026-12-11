package com.example.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.ContentScale
import androidx.glance.layout.fillMaxSize
import com.example.R

internal fun Context.isSystemInDarkMode(): Boolean {
    val uiMode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
    return uiMode == Configuration.UI_MODE_NIGHT_YES
}

/**
 * Shared Glance widget outer frame supporting customizable solid color + opacity,
 * optional downsampled background photo (passed as an already-hoisted Bitmap),
 * and optional crisp rounded stroke-only border.
 *
 * Uses appWidgetBackground() on the root container so launchers snap all widgets
 * edge-to-edge without extra outer margin. When opacityPercent <= 0, no background
 * fill, photo, or scrim is drawn so the widget renders genuinely transparent.
 */
@Composable
internal fun BuildWidgetFrame(
    customization: WidgetCustomization,
    theme: ResolvedWidgetTheme,
    backgroundBitmap: Bitmap?,
    onWidgetClick: Action,
    content: @Composable () -> Unit
) {
    val isTransparentBackground = customization.opacityPercent <= 0

    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(24.dp)
            .clickable(onWidgetClick)
    ) {
        if (!isTransparentBackground) {
            if (backgroundBitmap != null) {
                Box(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .cornerRadius(24.dp)
                ) {
                    Image(
                        provider = ImageProvider(backgroundBitmap),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = GlanceModifier
                            .fillMaxSize()
                            .cornerRadius(24.dp)
                    )
                    // Subtle dark readability scrim scaled gently by user's opacity setting
                    val scrimAlpha = (0.36f + (customization.opacityPercent / 100f) * 0.28f).coerceIn(0.28f, 0.70f)
                    Box(
                        modifier = GlanceModifier
                            .fillMaxSize()
                            .cornerRadius(24.dp)
                            .background(Color.Black.copy(alpha = scrimAlpha))
                    ) {}
                }
            } else {
                Box(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .cornerRadius(24.dp)
                        .background(theme.containerColor)
                ) {}
            }
        }

        if (customization.showBorder) {
            val borderRes = if (theme.isDarkSurface) {
                R.drawable.widget_frame_border_dark
            } else {
                R.drawable.widget_frame_border_light
            }
            Box(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(ImageProvider(borderRes))
            ) {}
        }

        Box(
            modifier = GlanceModifier.fillMaxSize(),
            contentAlignment = Alignment.TopStart
        ) {
            content()
        }
    }
}
