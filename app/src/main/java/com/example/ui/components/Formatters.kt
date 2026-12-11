package com.example.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BeachAccess
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.FilterDrama
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.domain.WeatherState
import com.example.ui.CelebrationEvent

@Composable
fun formatDuration(minutes: Int): String {
    val safe = minutes.coerceAtLeast(0)
    val h = safe / 60
    val m = safe % 60
    return when {
        h > 0 && m > 0 -> stringResource(R.string.duration_hm, h, m)
        h > 0 -> stringResource(R.string.duration_h, h)
        else -> stringResource(R.string.duration_m, m)
    }
}

@StringRes
fun weatherLabelRes(weather: WeatherState): Int = when (weather) {
    WeatherState.SUNNY -> R.string.island_weather_sunny
    WeatherState.BREEZY -> R.string.island_weather_breezy
    WeatherState.MISTY -> R.string.island_weather_misty
    WeatherState.CLOUDY -> R.string.island_weather_cloudy
    WeatherState.VACATION -> R.string.island_weather_vacation
}

@StringRes
fun weatherMessageRes(weather: WeatherState): Int = when (weather) {
    WeatherState.SUNNY -> R.string.island_message_sunny
    WeatherState.BREEZY -> R.string.island_message_breezy
    WeatherState.MISTY -> R.string.island_message_misty
    WeatherState.CLOUDY -> R.string.island_message_cloudy
    WeatherState.VACATION -> R.string.island_message_vacation
}

fun weatherIcon(weather: WeatherState): ImageVector = when (weather) {
    WeatherState.SUNNY -> Icons.Rounded.WbSunny
    WeatherState.BREEZY -> Icons.Rounded.Air
    WeatherState.MISTY -> Icons.Rounded.FilterDrama
    WeatherState.CLOUDY -> Icons.Rounded.Cloud
    WeatherState.VACATION -> Icons.Rounded.BeachAccess
}

@Composable
fun CelebrationDialog(
    event: CelebrationEvent,
    onDismiss: () -> Unit
) {
    val tokens = com.example.ui.theme.LocalIsleDesign.current
    val dismissInteraction = remember { MutableInteractionSource() }
    Dialog(onDismissRequest = onDismiss) {
        MotionDialogSurface {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(tokens.rowSpacing)
                ) {
                    Surface(
                        shape = tokens.badgeShape,
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .padding(12.dp)
                                .size(26.dp)
                        )
                    }

                    when (event) {
                        is CelebrationEvent.DayFinishedUnderGoal -> {
                            Text(
                                text = stringResource(R.string.celebration_day_title),
                                style = MaterialTheme.typography.titleLarge,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = stringResource(
                                    R.string.celebration_day_desc,
                                    event.energyBanked,
                                    event.coinsEarned
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = onDismiss,
                        interactionSource = dismissInteraction,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(tokens.primaryButtonHeight)
                            .motionButtonPress(dismissInteraction)
                            .testTag("celebration_dismiss_button"),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Text(stringResource(R.string.celebration_dismiss))
                    }
                }
            }
        }
    }
}
