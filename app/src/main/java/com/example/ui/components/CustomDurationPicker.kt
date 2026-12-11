package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R

/**
 * Reusable Hours + Minutes custom duration picker supporting direct manual numeric typing
 * as well as tactile +/- steppers. Avoids overwriting text mid-keystroke while still keeping
 * external updates (presets / slider) cleanly synchronized.
 */
@Composable
fun CustomDurationPicker(
    totalMinutes: Int,
    minTotalMinutes: Int,
    maxTotalMinutes: Int,
    minuteStep: Int = 5,
    onTotalMinutesChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    testTagPrefix: String = "custom_duration"
) {
    val cs = MaterialTheme.colorScheme
    val safeTotal = totalMinutes.coerceIn(minTotalMinutes, maxTotalMinutes)
    val maxHours = maxTotalMinutes / 60

    var hoursText by remember { mutableStateOf((safeTotal / 60).toString()) }
    var minutesText by remember { mutableStateOf((safeTotal % 60).toString()) }
    var lastEmittedTotal by remember { mutableIntStateOf(safeTotal) }

    // Sync text inputs when parent updates totalMinutes externally (e.g., preset chip or slider).
    LaunchedEffect(safeTotal) {
        if (safeTotal != lastEmittedTotal) {
            hoursText = (safeTotal / 60).toString()
            minutesText = (safeTotal % 60).toString()
            lastEmittedTotal = safeTotal
        }
    }

    fun emitFromFields(hStr: String, mStr: String) {
        val h = (hStr.toIntOrNull() ?: 0).coerceIn(0, maxHours)
        val m = (mStr.toIntOrNull() ?: 0).coerceIn(0, 59)
        val combined = (h * 60 + m).coerceIn(minTotalMinutes, maxTotalMinutes)
        lastEmittedTotal = combined
        onTotalMinutesChange(combined)
    }

    fun emitFromStep(target: Int) {
        val clamped = target.coerceIn(minTotalMinutes, maxTotalMinutes)
        hoursText = (clamped / 60).toString()
        minutesText = (clamped % 60).toString()
        lastEmittedTotal = clamped
        onTotalMinutesChange(clamped)
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cs.surfaceContainerLow,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.pref_custom_duration_label),
                style = MaterialTheme.typography.labelLarge,
                color = cs.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                DurationUnitColumn(
                    label = stringResource(R.string.pref_custom_hours_label),
                    suffix = "h",
                    valueText = hoursText,
                    decreaseDescription = stringResource(R.string.pref_decrease_hours),
                    increaseDescription = stringResource(R.string.pref_increase_hours),
                    canDecrease = safeTotal > minTotalMinutes,
                    canIncrease = safeTotal < maxTotalMinutes,
                    onDecrease = { emitFromStep(safeTotal - 60) },
                    onIncrease = { emitFromStep(safeTotal + 60) },
                    onTextChange = { raw ->
                        val digits = raw.filter { it.isDigit() }.take(2)
                        val clampedDisplay = digits.toIntOrNull()?.let {
                            if (it > maxHours) maxHours.toString() else digits
                        } ?: digits
                        hoursText = clampedDisplay
                        emitFromFields(clampedDisplay, minutesText)
                    },
                    testTagPrefix = "${testTagPrefix}_hours",
                    modifier = Modifier.weight(1f)
                )

                DurationUnitColumn(
                    label = stringResource(R.string.pref_custom_minutes_label),
                    suffix = "m",
                    valueText = minutesText,
                    decreaseDescription = stringResource(R.string.pref_decrease_minutes),
                    increaseDescription = stringResource(R.string.pref_increase_minutes),
                    canDecrease = safeTotal > minTotalMinutes,
                    canIncrease = safeTotal < maxTotalMinutes,
                    onDecrease = { emitFromStep(safeTotal - minuteStep) },
                    onIncrease = { emitFromStep(safeTotal + minuteStep) },
                    onTextChange = { raw ->
                        val digits = raw.filter { it.isDigit() }.take(2)
                        val clampedDisplay = digits.toIntOrNull()?.let {
                            if (it > 59) "59" else digits
                        } ?: digits
                        minutesText = clampedDisplay
                        emitFromFields(hoursText, clampedDisplay)
                    },
                    testTagPrefix = "${testTagPrefix}_minutes",
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun DurationUnitColumn(
    label: String,
    suffix: String,
    valueText: String,
    decreaseDescription: String,
    increaseDescription: String,
    canDecrease: Boolean,
    canIncrease: Boolean,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    onTextChange: (String) -> Unit,
    testTagPrefix: String,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedTextField(
            value = valueText,
            onValueChange = onTextChange,
            label = { Text(label) },
            suffix = {
                Text(
                    text = suffix,
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant
                )
            },
            singleLine = true,
            textStyle = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            ),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("${testTagPrefix}_input")
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalIconButton(
                onClick = onDecrease,
                enabled = canDecrease,
                shape = RoundedCornerShape(14.dp),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = cs.surfaceContainerHigh,
                    contentColor = cs.onSurface
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("${testTagPrefix}_minus")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Remove,
                    contentDescription = decreaseDescription,
                    modifier = Modifier.size(18.dp)
                )
            }

            FilledTonalIconButton(
                onClick = onIncrease,
                enabled = canIncrease,
                shape = RoundedCornerShape(14.dp),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = cs.surfaceContainerHigh,
                    contentColor = cs.onSurface
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("${testTagPrefix}_plus")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = increaseDescription,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
