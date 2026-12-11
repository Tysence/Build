package com.example.widget

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.PreviewSizeMode
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Native Jetpack Glance Daily Progress Activity widget showing the GitHub-style daily limit
 * completion contribution matrix (Classic with month headers, or Card with "Activity" title).
 *
 * Strictly adheres to glance-appwidget-updates-and-memory:
 * - SizeMode.Exact with hoisted, revision-cached memory-capped Bitmaps decoded ONCE before provideContent
 * - Distinct image count accounted for when both background photo and heatmap bitmap are active
 * - Zero-bitmap error fallback in onCompositionError
 */
class DailyActivityGlanceWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override val previewSizeMode: PreviewSizeMode =
        SizeMode.Responsive(setOf(DpSize(310.dp, 150.dp)))

    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override fun onCompositionError(
        context: Context,
        glanceId: GlanceId,
        appWidgetId: Int,
        throwable: Throwable
    ) {
        WidgetIntentHelper.applyZeroBitmapErrorFallback(context, appWidgetId)
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val prefsStore = WidgetPreferencesStore(context)
        val initialBundle = loadRenderBundle(context, prefsStore)

        val bundleState = mutableStateOf(initialBundle)
        val loadedRevisionState = mutableIntStateOf(Int.MIN_VALUE)

        provideContent {
            val prefs = currentState<Preferences>()
            val revision = prefs[BuildWidgetStateKeys.KEY_REVISION] ?: 0

            LaunchedEffect(revision) {
                if (loadedRevisionState.intValue == Int.MIN_VALUE) {
                    loadedRevisionState.intValue = revision
                } else if (loadedRevisionState.intValue != revision) {
                    loadedRevisionState.intValue = revision
                    bundleState.value = withContext(Dispatchers.IO) {
                        loadRenderBundle(context, prefsStore)
                    }
                }
            }

            DailyActivityWidgetContent(
                context = context,
                bundle = bundleState.value
            )
        }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val sampleCustomization = WidgetPreviewSamples.dailyActivityCustomization()
        val sampleSnapshot = WidgetPreviewSamples.dailyActivitySnapshot()
        val theme = resolveWidgetTheme(sampleCustomization, systemIsDark = context.isSystemInDarkMode())
        val heatmap = WidgetBitmapUtils.renderActivityHeatmapBitmap(
            context = context,
            cells = sampleSnapshot.activityCells,
            customization = sampleCustomization,
            theme = theme,
            widthDp = 360f,
            heightDp = 168f,
            distinctImageCount = 1
        )
        val previewBundle = ActivityWidgetRenderBundle(
            customization = sampleCustomization,
            theme = theme,
            snapshot = sampleSnapshot,
            backgroundBitmap = null,
            heatmapBitmap = heatmap
        )
        provideContent {
            DailyActivityWidgetContent(
                context = context,
                bundle = previewBundle
            )
        }
    }

    private suspend fun loadRenderBundle(
        context: Context,
        prefsStore: WidgetPreferencesStore
    ): ActivityWidgetRenderBundle {
        val customization = prefsStore.getCustomization(BuildWidgetType.DAILY_ACTIVITY)
        val weeks = if (customization.contentStyle == WidgetContentStyle.CARD) 20 else 18
        val snapshot = WidgetDataLoader.loadSnapshot(
            context = context,
            activityFilter = customization.activityFilter,
            activityWeeks = weeks
        )
        val theme = resolveWidgetTheme(customization, systemIsDark = context.isSystemInDarkMode())
        val hasBgPhoto = customization.backgroundMode == WidgetBackgroundMode.IMAGE &&
            customization.backgroundImagePath.isNotBlank()
        val distinctBitmaps = if (hasBgPhoto) 2 else 1

        val bgBitmap = if (hasBgPhoto) {
            WidgetBitmapUtils.decodeDownsampledWidgetBitmap(
                context = context,
                filePath = customization.backgroundImagePath,
                maxWidthDp = 360f,
                maxHeightDp = 180f,
                distinctImageCount = distinctBitmaps,
                config = Bitmap.Config.RGB_565
            )
        } else {
            null
        }

        val heatmapBitmap = WidgetBitmapUtils.renderActivityHeatmapBitmap(
            context = context,
            cells = snapshot.activityCells,
            customization = customization,
            theme = theme,
            widthDp = 360f,
            heightDp = if (customization.contentStyle == WidgetContentStyle.CARD) 144f else 168f,
            distinctImageCount = distinctBitmaps
        )

        return ActivityWidgetRenderBundle(
            customization = customization,
            theme = theme,
            snapshot = snapshot,
            backgroundBitmap = bgBitmap,
            heatmapBitmap = heatmapBitmap
        )
    }
}

private data class ActivityWidgetRenderBundle(
    val customization: WidgetCustomization,
    val theme: ResolvedWidgetTheme,
    val snapshot: WidgetSnapshotData,
    val backgroundBitmap: Bitmap?,
    val heatmapBitmap: Bitmap?
)

@Composable
private fun DailyActivityWidgetContent(
    context: Context,
    bundle: ActivityWidgetRenderBundle
) {
    val openStatsAction = actionStartActivity(
        WidgetIntentHelper.createOpenAppIntent(context, WidgetIntentHelper.DEST_STATS)
    )

    val isCardStyle = bundle.customization.contentStyle == WidgetContentStyle.CARD

    BuildWidgetFrame(
        customization = bundle.customization,
        theme = bundle.theme,
        backgroundBitmap = bundle.backgroundBitmap,
        onWidgetClick = openStatsAction
    ) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isCardStyle) {
                Text(
                    text = context.getString(R.string.widget_activity_card_title),
                    style = TextStyle(
                        color = ColorProvider(bundle.theme.primaryTextColor),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                Spacer(modifier = GlanceModifier.height(6.dp))
            }

            val heatmap = bundle.heatmapBitmap
            if (heatmap != null) {
                Image(
                    provider = ImageProvider(heatmap),
                    contentDescription = context.getString(R.string.widget_daily_activity_title),
                    contentScale = ContentScale.Fit,
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .defaultWeight()
                )
            } else {
                Text(
                    text = context.getString(R.string.widget_daily_activity_title),
                    style = TextStyle(
                        color = ColorProvider(bundle.theme.secondaryTextColor),
                        fontSize = 13.sp
                    )
                )
            }
        }
    }
}

class DailyActivityWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DailyActivityGlanceWidget()
}
