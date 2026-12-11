package com.example.widget

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.PreviewSizeMode
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Native Jetpack Glance Daily Progress widget showing today's screen time vs daily limit,
 * remaining/over-limit status, progress bar, and instant refresh button.
 */
class DailyProgressGlanceWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override val previewSizeMode: PreviewSizeMode =
        SizeMode.Responsive(setOf(DpSize(240.dp, 140.dp)))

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
        val initialCustomization = prefsStore.getCustomization(BuildWidgetType.DAILY_PROGRESS)
        val initialSnapshot = WidgetDataLoader.loadSnapshot(context)
        val initialBgBitmap: Bitmap? = decodeBackgroundIfNeeded(context, initialCustomization)

        // Shared hoisted state across SizeMode.Exact portrait/landscape passes
        val customizationState = mutableStateOf(initialCustomization)
        val snapshotState = mutableStateOf(initialSnapshot)
        val bgBitmapState = mutableStateOf(initialBgBitmap)
        val loadedRevisionState = mutableIntStateOf(Int.MIN_VALUE)

        provideContent {
            val prefs = currentState<Preferences>()
            val revision = prefs[BuildWidgetStateKeys.KEY_REVISION] ?: 0

            LaunchedEffect(revision) {
                if (loadedRevisionState.intValue == Int.MIN_VALUE) {
                    loadedRevisionState.intValue = revision
                } else if (loadedRevisionState.intValue != revision) {
                    loadedRevisionState.intValue = revision
                    val freshCustom = prefsStore.getCustomization(BuildWidgetType.DAILY_PROGRESS)
                    val freshSnap = WidgetDataLoader.loadSnapshot(context)
                    val freshBg = withContext(Dispatchers.IO) {
                        decodeBackgroundIfNeeded(context, freshCustom)
                    }
                    customizationState.value = freshCustom
                    snapshotState.value = freshSnap
                    bgBitmapState.value = freshBg
                }
            }

            DailyProgressWidgetContent(
                context = context,
                customization = customizationState.value,
                snapshot = snapshotState.value,
                backgroundBitmap = bgBitmapState.value
            )
        }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val sampleCustomization = WidgetPreviewSamples.dailyProgressCustomization()
        val sampleSnapshot = WidgetPreviewSamples.dailyProgressSnapshot()
        provideContent {
            DailyProgressWidgetContent(
                context = context,
                customization = sampleCustomization,
                snapshot = sampleSnapshot,
                backgroundBitmap = null
            )
        }
    }

    private fun decodeBackgroundIfNeeded(
        context: Context,
        customization: WidgetCustomization
    ): Bitmap? {
        if (customization.backgroundMode != WidgetBackgroundMode.IMAGE ||
            customization.backgroundImagePath.isBlank()
        ) {
            return null
        }
        return WidgetBitmapUtils.decodeDownsampledWidgetBitmap(
            context = context,
            filePath = customization.backgroundImagePath,
            maxWidthDp = 340f,
            maxHeightDp = 220f,
            distinctImageCount = 1,
            config = Bitmap.Config.RGB_565
        )
    }
}

@Composable
private fun DailyProgressWidgetContent(
    context: Context,
    customization: WidgetCustomization,
    snapshot: WidgetSnapshotData,
    backgroundBitmap: Bitmap?
) {
    val size = LocalSize.current
    val isCompactHeight = size.height < 130.dp
    val isWide = size.width >= 240.dp
    val theme = resolveWidgetTheme(customization, systemIsDark = context.isSystemInDarkMode())

    val usedMins = snapshot.todayScreenTimeMinutes.coerceAtLeast(0)
    val limitMins = snapshot.dailyLimitMinutes.coerceAtLeast(1)
    val ratio = (usedMins.toFloat() / limitMins.toFloat()).coerceIn(0f, 1f)
    val isOverLimit = usedMins > limitMins && !snapshot.isVacationToday
    val barColor = if (isOverLimit) Color(0xFFFF6B6B) else theme.accentColor

    val statusText = when {
        snapshot.isVacationToday -> context.getString(R.string.widget_status_vacation)
        isOverLimit -> context.getString(
            R.string.widget_over_limit_by,
            WidgetFormatters.formatScreenTimeCompact(usedMins - limitMins)
        )
        else -> context.getString(
            R.string.widget_remaining_today,
            WidgetFormatters.formatScreenTimeCompact((limitMins - usedMins).coerceAtLeast(0))
        )
    }

    val openTodayAction = actionStartActivity(
        WidgetIntentHelper.createOpenAppIntent(context, WidgetIntentHelper.DEST_TODAY)
    )
    val refreshAction = actionRunCallback<RefreshBuildWidgetsAction>(
        actionParametersOf(BuildWidgetStateKeys.PARAM_WIDGET_TYPE to BuildWidgetType.DAILY_PROGRESS.name)
    )

    BuildWidgetFrame(
        customization = customization,
        theme = theme,
        backgroundBitmap = backgroundBitmap,
        onWidgetClick = openTodayAction
    ) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = if (isCompactHeight) 10.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Header row: title + refresh button
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = context.getString(R.string.widget_daily_progress_title),
                    style = TextStyle(
                        color = ColorProvider(theme.secondaryTextColor),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    maxLines = 1,
                    modifier = GlanceModifier.defaultWeight()
                )

                Box(
                    modifier = GlanceModifier
                        .size(26.dp)
                        .cornerRadius(13.dp)
                        .background(theme.mutedTrackColor.copy(alpha = 0.65f))
                        .clickable(refreshAction),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_refresh),
                        contentDescription = context.getString(R.string.widget_refresh_cd),
                        colorFilter = ColorFilter.tint(ColorProvider(theme.primaryTextColor)),
                        modifier = GlanceModifier.size(14.dp)
                    )
                }
            }

            Spacer(modifier = GlanceModifier.height(if (isCompactHeight) 4.dp else 6.dp))

            // Hero screen-time value + daily limit readout
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = WidgetFormatters.formatScreenTimeCompact(usedMins),
                    style = TextStyle(
                        color = ColorProvider(theme.primaryTextColor),
                        fontSize = if (isCompactHeight) 28.sp else 34.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                Spacer(modifier = GlanceModifier.width(8.dp))
                Text(
                    text = context.getString(
                        R.string.widget_of_daily_limit,
                        WidgetFormatters.formatScreenTimeCompact(limitMins)
                    ),
                    style = TextStyle(
                        color = ColorProvider(theme.secondaryTextColor),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    maxLines = 1,
                    modifier = GlanceModifier.padding(bottom = 4.dp)
                )
            }

            Spacer(modifier = GlanceModifier.height(if (isCompactHeight) 6.dp else 10.dp))

            // Native Glance progress bar using exact dp width from LocalSize.current
            val barTrackWidthDp = (size.width.value - 28f).coerceAtLeast(100f)
            val fillWidthDp = if (ratio <= 0f) 0f else (barTrackWidthDp * ratio).coerceIn(8f, barTrackWidthDp)
            Box(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .cornerRadius(4.dp)
                    .background(theme.mutedTrackColor),
                contentAlignment = Alignment.CenterStart
            ) {
                if (fillWidthDp > 0f) {
                    Box(
                        modifier = GlanceModifier
                            .width(fillWidthDp.dp)
                            .height(8.dp)
                            .cornerRadius(4.dp)
                            .background(barColor)
                    ) {}
                }
            }

            Spacer(modifier = GlanceModifier.height(if (isCompactHeight) 5.dp else 8.dp))

            // Bottom status row (Classic = clean status + streak; Card = extra top app pill)
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = statusText,
                    style = TextStyle(
                        color = ColorProvider(if (isOverLimit) barColor else theme.secondaryTextColor),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    maxLines = 1,
                    modifier = GlanceModifier.defaultWeight()
                )

                if (isWide) {
                    val rightBadge = if (customization.contentStyle == WidgetContentStyle.CARD &&
                        snapshot.topAppLabel.isNotBlank()
                    ) {
                        "${snapshot.topAppLabel} · ${WidgetFormatters.formatScreenTimeCompact(snapshot.topAppMinutes)}"
                    } else {
                        val pct = (ratio * 100f).roundToInt().coerceIn(0, 999)
                        "$pct%"
                    }
                    Text(
                        text = rightBadge,
                        style = TextStyle(
                            color = ColorProvider(theme.primaryTextColor),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

class DailyProgressWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DailyProgressGlanceWidget()
}
