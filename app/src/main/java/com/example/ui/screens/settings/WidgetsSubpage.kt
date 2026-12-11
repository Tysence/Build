package com.example.ui.screens.settings

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddToHomeScreen
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.IsleUiState
import com.example.ui.components.SettingsSubpageHeader
import com.example.ui.theme.IsleCard
import com.example.ui.theme.LocalIsleDesign
import com.example.widget.AllWidgetCustomizations
import com.example.widget.BuildWidgetType
import com.example.widget.DailyActivityWidgetReceiver
import com.example.widget.DailyProgressWidgetReceiver
import com.example.widget.FocusTimeWidgetReceiver
import com.example.widget.WidgetContentStyle
import com.example.widget.WidgetCustomization
import com.example.widget.WidgetDataLoader
import com.example.widget.WidgetSnapshotData

/**
 * Widgets Hub inside Settings -> Appearance -> Widgets.
 * Displays live previews of all 3 Build home-screen widgets with one-tap Pin to Home & Customize.
 */
@Composable
fun WidgetsSubpage(
    state: IsleUiState,
    customizations: AllWidgetCustomizations,
    onCustomizeWidget: (BuildWidgetType) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current

    val topApp = remember(state.todayApps) {
        state.todayApps.firstOrNull { !it.isExcluded && it.minutes > 0 }
    }

    val dailyProgressSnap = remember(
        state.prefs, state.history, state.focusSessions, state.todayDate, state.todayMinutes, topApp
    ) {
        WidgetDataLoader.buildSnapshotFromData(
            prefs = state.prefs,
            history = state.history,
            focusSessions = state.focusSessions,
            today = state.todayDate,
            todayScreenTimeMinutes = state.todayMinutes,
            topAppLabel = topApp?.appLabel.orEmpty(),
            topAppMinutes = topApp?.minutes ?: 0,
            hasUsagePermission = state.hasUsagePermission
        )
    }

    val focusSnap = remember(
        state.prefs, state.history, state.focusSessions, state.todayDate, state.todayMinutes,
        customizations.focusTime.focusSessionFilter
    ) {
        WidgetDataLoader.buildSnapshotFromData(
            prefs = state.prefs,
            history = state.history,
            focusSessions = state.focusSessions,
            today = state.todayDate,
            todayScreenTimeMinutes = state.todayMinutes,
            focusSessionFilter = customizations.focusTime.focusSessionFilter
        )
    }

    val activitySnap = remember(
        state.prefs, state.history, state.focusSessions, state.todayDate, state.todayMinutes,
        customizations.dailyActivity.activityFilter,
        customizations.dailyActivity.contentStyle
    ) {
        WidgetDataLoader.buildSnapshotFromData(
            prefs = state.prefs,
            history = state.history,
            focusSessions = state.focusSessions,
            today = state.todayDate,
            todayScreenTimeMinutes = state.todayMinutes,
            activityFilter = customizations.dailyActivity.activityFilter,
            activityWeeks = if (customizations.dailyActivity.contentStyle == WidgetContentStyle.CARD) 20 else 18
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_widgets_subpage"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = tokens.screenGutter, vertical = 8.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            SettingsSubpageHeader(
                title = stringResource(R.string.appearance_widgets_title),
                subtitle = stringResource(R.string.appearance_widgets_subtitle),
                onBack = onBack
            )

            Spacer(modifier = Modifier.height(2.dp))

            WidgetShowcaseCard(
                title = stringResource(R.string.widget_daily_progress_title),
                subtitle = stringResource(R.string.widget_daily_progress_desc),
                widgetType = BuildWidgetType.DAILY_PROGRESS,
                customization = customizations.dailyProgress,
                snapshot = dailyProgressSnap,
                previewHeight = 148.dp,
                onCustomize = { onCustomizeWidget(BuildWidgetType.DAILY_PROGRESS) },
                onPinToHome = { pinWidgetToHomeScreen(context, BuildWidgetType.DAILY_PROGRESS) }
            )

            WidgetShowcaseCard(
                title = stringResource(R.string.widget_focus_time_title),
                subtitle = stringResource(R.string.widget_focus_time_desc),
                widgetType = BuildWidgetType.FOCUS_TIME,
                customization = customizations.focusTime,
                snapshot = focusSnap,
                previewHeight = 166.dp,
                onCustomize = { onCustomizeWidget(BuildWidgetType.FOCUS_TIME) },
                onPinToHome = { pinWidgetToHomeScreen(context, BuildWidgetType.FOCUS_TIME) }
            )

            WidgetShowcaseCard(
                title = stringResource(R.string.widget_daily_activity_title),
                subtitle = stringResource(R.string.widget_daily_activity_desc),
                widgetType = BuildWidgetType.DAILY_ACTIVITY,
                customization = customizations.dailyActivity,
                snapshot = activitySnap,
                previewHeight = 154.dp,
                onCustomize = { onCustomizeWidget(BuildWidgetType.DAILY_ACTIVITY) },
                onPinToHome = { pinWidgetToHomeScreen(context, BuildWidgetType.DAILY_ACTIVITY) }
            )

            Text(
                text = stringResource(R.string.widgets_footer_hint),
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
            )

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun WidgetShowcaseCard(
    title: String,
    subtitle: String,
    widgetType: BuildWidgetType,
    customization: WidgetCustomization,
    snapshot: WidgetSnapshotData,
    previewHeight: Dp,
    onCustomize: () -> Unit,
    onPinToHome: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val tagKey = widgetType.name.lowercase()

    IsleCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("widget_card_$tagKey")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = cs.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )
            }

            // Live preview stage matching the Customize Widget outer backdrop
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(cs.surfaceContainerHighest.copy(alpha = 0.55f))
                    .padding(12.dp)
            ) {
                BuildWidgetLivePreview(
                    type = widgetType,
                    customization = customization,
                    snapshot = snapshot,
                    modifier = Modifier.height(previewHeight)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onCustomize,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, cs.outlineVariant),
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .testTag("widget_customize_$tagKey")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.widget_action_customize),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1
                    )
                }

                Button(
                    onClick = onPinToHome,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = cs.primary,
                        contentColor = cs.onPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .testTag("widget_pin_$tagKey")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AddToHomeScreen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.widget_action_add_to_home),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

private fun pinWidgetToHomeScreen(context: Context, type: BuildWidgetType) {
    val receiverClass = when (type) {
        BuildWidgetType.DAILY_PROGRESS -> DailyProgressWidgetReceiver::class.java
        BuildWidgetType.FOCUS_TIME -> FocusTimeWidgetReceiver::class.java
        BuildWidgetType.DAILY_ACTIVITY -> DailyActivityWidgetReceiver::class.java
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val manager = AppWidgetManager.getInstance(context)
        if (manager.isRequestPinAppWidgetSupported) {
            val provider = ComponentName(context, receiverClass)
            val requested = runCatching {
                manager.requestPinAppWidget(provider, null, null)
            }.getOrDefault(false)
            if (requested) return
        }
    }
    Toast.makeText(
        context,
        context.getString(R.string.widget_pin_manual_hint),
        Toast.LENGTH_LONG
    ).show()
}
