package com.example.widget

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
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
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.PreviewSizeMode
import androidx.glance.appwidget.SizeMode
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
import androidx.glance.layout.fillMaxHeight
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

/**
 * Native Jetpack Glance Focus Time widget matching the provided reference screenshot:
 * - Left column: Hero Focus Today total, Week & Month focus totals, and session label
 * - Right column: Focus streak days + circular Focus Timer play shortcut + 7-day vertical pill bars
 */
class FocusTimeGlanceWidget : GlanceAppWidget() {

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
        val initialCustomization = prefsStore.getCustomization(BuildWidgetType.FOCUS_TIME)
        val initialSnapshot = WidgetDataLoader.loadSnapshot(
            context = context,
            focusSessionFilter = initialCustomization.focusSessionFilter
        )
        val initialBgBitmap: Bitmap? = decodeBackgroundIfNeeded(context, initialCustomization)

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
                    val freshCustom = prefsStore.getCustomization(BuildWidgetType.FOCUS_TIME)
                    val freshSnap = WidgetDataLoader.loadSnapshot(
                        context = context,
                        focusSessionFilter = freshCustom.focusSessionFilter
                    )
                    val freshBg = withContext(Dispatchers.IO) {
                        decodeBackgroundIfNeeded(context, freshCustom)
                    }
                    customizationState.value = freshCustom
                    snapshotState.value = freshSnap
                    bgBitmapState.value = freshBg
                }
            }

            FocusTimeWidgetContent(
                context = context,
                customization = customizationState.value,
                snapshot = snapshotState.value,
                backgroundBitmap = bgBitmapState.value
            )
        }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val sampleCustomization = WidgetPreviewSamples.focusTimeCustomization()
        val sampleSnapshot = WidgetPreviewSamples.focusTimeSnapshot()
        provideContent {
            FocusTimeWidgetContent(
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
            maxWidthDp = 360f,
            maxHeightDp = 220f,
            distinctImageCount = 1,
            config = Bitmap.Config.RGB_565
        )
    }
}

@Composable
private fun FocusTimeWidgetContent(
    context: Context,
    customization: WidgetCustomization,
    snapshot: WidgetSnapshotData,
    backgroundBitmap: Bitmap?
) {
    val size = LocalSize.current
    val isCompact = size.height < 145.dp
    val theme = resolveWidgetTheme(customization, systemIsDark = context.isSystemInDarkMode())

    val openFocusAction = actionStartActivity(
        WidgetIntentHelper.createOpenAppIntent(context, WidgetIntentHelper.DEST_FOCUS_TIMER)
    )

    val bars = snapshot.focusLast7Days.ifEmpty {
        listOf("T", "F", "S", "S", "M", "T", "W").map {
            FocusWidgetDayBar("", it, 0, false)
        }
    }
    val maxDaySeconds = bars.maxOfOrNull { it.seconds }?.coerceAtLeast(1) ?: 1
    val barMaxHeightDp = if (isCompact) 44f else 56f
    val pillColor = theme.accentColor
    val pillTrackColor = if (theme.isDarkSurface) Color(0x554B5568) else Color(0x4464748B)
    val playBtnBg = if (theme.isDarkSurface) Color(0x664B5568) else Color(0x22141418)

    BuildWidgetFrame(
        customization = customization,
        theme = theme,
        backgroundBitmap = backgroundBitmap,
        onWidgetClick = openFocusAction
    ) {
        Row(
            modifier = GlanceModifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = if (isCompact) 10.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left column: Hero Focus Today + Week / Month / Label
            Column(
                modifier = GlanceModifier
                    .defaultWeight()
                    .fillMaxHeight(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = WidgetFormatters.formatFocusCompact(snapshot.focusTodaySeconds),
                    style = TextStyle(
                        color = ColorProvider(theme.primaryTextColor),
                        fontSize = if (isCompact) 32.sp else 38.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )

                Text(
                    text = context.getString(R.string.widget_focus_today),
                    style = TextStyle(
                        color = ColorProvider(theme.primaryTextColor),
                        fontSize = if (isCompact) 13.sp else 15.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )

                Spacer(modifier = GlanceModifier.height(if (isCompact) 6.dp else 10.dp))

                Text(
                    text = context.getString(
                        R.string.widget_focus_week_row,
                        WidgetFormatters.formatFocusCompact(snapshot.focusWeekSeconds)
                    ),
                    style = TextStyle(
                        color = ColorProvider(theme.secondaryTextColor),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    maxLines = 1
                )

                Spacer(modifier = GlanceModifier.height(2.dp))

                Text(
                    text = context.getString(
                        R.string.widget_focus_month_row,
                        WidgetFormatters.formatFocusCompact(snapshot.focusMonthSeconds)
                    ),
                    style = TextStyle(
                        color = ColorProvider(theme.secondaryTextColor),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    maxLines = 1
                )

                val footerLabel = snapshot.latestFocusSessionName.ifBlank {
                    context.getString(R.string.focus_default_session_name)
                }
                if (customization.contentStyle == WidgetContentStyle.CLASSIC || !isCompact) {
                    Spacer(modifier = GlanceModifier.height(2.dp))
                    Text(
                        text = footerLabel,
                        style = TextStyle(
                            color = ColorProvider(theme.secondaryTextColor),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = GlanceModifier.width(10.dp))

            // Right column: Streak days + circular Focus Timer shortcut button + 7 vertical pill bars
            Column(
                modifier = GlanceModifier
                    .defaultWeight()
                    .fillMaxHeight(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = GlanceModifier.defaultWeight()) {
                        Text(
                            text = snapshot.focusStreakDays.toString(),
                            style = TextStyle(
                                color = ColorProvider(theme.primaryTextColor),
                                fontSize = if (isCompact) 22.sp else 26.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                        Text(
                            text = context.getString(R.string.widget_streak_days),
                            style = TextStyle(
                                color = ColorProvider(theme.primaryTextColor),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                    }

                    // Circular Play Shortcut Button -> opens Focus Time directly
                    Box(
                        modifier = GlanceModifier
                            .size(38.dp)
                            .cornerRadius(19.dp)
                            .background(playBtnBg)
                            .clickable(openFocusAction),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            provider = ImageProvider(R.drawable.ic_widget_play),
                            contentDescription = context.getString(R.string.widget_start_focus_cd),
                            colorFilter = ColorFilter.tint(ColorProvider(theme.primaryTextColor)),
                            modifier = GlanceModifier.size(18.dp)
                        )
                    }
                }

                Spacer(modifier = GlanceModifier.height(if (isCompact) 8.dp else 10.dp))

                // 7 vertical rounded pill bars (7 direct children <= Glance's 10-child limit)
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom
                ) {
                    bars.take(7).forEach { bar ->
                        val hasActivity = bar.seconds > 0
                        val fillRatio = if (!hasActivity) {
                            0f
                        } else if (customization.contentStyle == WidgetContentStyle.CLASSIC) {
                            // Classic matches the screenshot: active days light up the full tall pill
                            // or proportional height when multiple days vary
                            val scaled = (bar.seconds.toFloat() / maxDaySeconds.toFloat()).coerceIn(0.35f, 1f)
                            if (bars.count { it.seconds > 0 } <= 1) 1f else scaled
                        } else {
                            (bar.seconds.toFloat() / maxDaySeconds.toFloat()).coerceIn(0.28f, 1f)
                        }
                        val fillHeightDp = (barMaxHeightDp * fillRatio).coerceIn(0f, barMaxHeightDp)

                        Column(
                            modifier = GlanceModifier.defaultWeight(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = GlanceModifier
                                    .width(10.dp)
                                    .height(barMaxHeightDp.dp)
                                    .cornerRadius(5.dp)
                                    .background(pillTrackColor),
                                contentAlignment = Alignment.BottomCenter
                            ) {
                                if (fillHeightDp > 0f) {
                                    Box(
                                        modifier = GlanceModifier
                                            .width(10.dp)
                                            .height(fillHeightDp.dp)
                                            .cornerRadius(5.dp)
                                            .background(pillColor)
                                    ) {}
                                }
                            }
                            Spacer(modifier = GlanceModifier.height(4.dp))
                            Text(
                                text = bar.dayLetter,
                                style = TextStyle(
                                    color = ColorProvider(
                                        if (bar.isToday) theme.primaryTextColor else theme.secondaryTextColor
                                    ),
                                    fontSize = 10.sp,
                                    fontWeight = if (bar.isToday) FontWeight.Bold else FontWeight.Medium
                                ),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

class FocusTimeWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = FocusTimeGlanceWidget()
}
