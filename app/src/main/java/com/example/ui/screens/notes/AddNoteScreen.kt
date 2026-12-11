package com.example.ui.screens.notes

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.NoteType
import com.example.data.local.UserNoteEntity
import com.example.ui.NoteDraftState
import com.example.ui.components.premiumClickable
import com.example.ui.components.rememberPremiumTick
import com.example.ui.theme.LocalIsleDesign
import java.util.Calendar
import java.util.Locale

internal val NoteBlueAccent = Color(0xFF3B82F6)
internal val NoteAmberAccent = Color(0xFFF59E0B)
internal val NoteGreenAccent = Color(0xFF22C55E)

@Composable
internal fun noteTypeAccentColor(type: NoteType): Color = when (type) {
    NoteType.NOTE -> NoteBlueAccent
    NoteType.PLANNED -> NoteAmberAccent
    NoteType.COMPLETED -> NoteGreenAccent
}

@Composable
internal fun noteTypeLabel(type: NoteType): String = when (type) {
    NoteType.NOTE -> stringResource(R.string.add_note_type_note)
    NoteType.PLANNED -> stringResource(R.string.add_note_type_planned)
    NoteType.COMPLETED -> stringResource(R.string.add_note_type_completed)
}

internal fun formatNoteTimeMinutes(minutesOfDay: Int, is24Hour: Boolean): String {
    if (minutesOfDay !in 0..1439) return ""
    val hour24 = minutesOfDay / 60
    val minute = minutesOfDay % 60
    return if (is24Hour) {
        String.format(Locale.getDefault(), "%02d:%02d", hour24, minute)
    } else {
        val amPm = if (hour24 < 12) "AM" else "PM"
        val hour12 = when (val h = hour24 % 12) {
            0 -> 12
            else -> h
        }
        String.format(Locale.getDefault(), "%d:%02d %s", hour12, minute, amPm)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddNoteScreen(
    draft: NoteDraftState,
    onBack: () -> Unit,
    onSelectType: (NoteType) -> Unit,
    onContentChange: (String) -> Unit,
    onTimeChange: (Int) -> Unit,
    onSave: () -> Unit
) {
    BackHandler(onBack = onBack)

    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val isDark = tokens.isDark
    val context = LocalContext.current
    val tick = rememberPremiumTick()
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }

    var showTimePicker by remember { mutableStateOf(false) }

    val canSave = draft.content.isNotBlank()
    val fieldSurfaceColor = if (isDark) Color(0xFF333333) else cs.surfaceContainerHigh
    val sectionLabelColor = cs.primary

    Box(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .imePadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .padding(horizontal = tokens.screenGutter)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(top = 10.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                // Top-left rounded square back button (matching reference layout)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isDark) Color(0xFF262626) else cs.surfaceContainerHigh,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .premiumClickable(pressedScale = 0.90f) {
                            tick()
                            onBack()
                        }
                        .testTag("add_note_back_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_navigate_back),
                            tint = cs.onBackground,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Bold headline: "Add note" / "Edit note"
                Text(
                    text = stringResource(
                        if (draft.editingNoteId > 0L) R.string.edit_note_title else R.string.add_note_title
                    ),
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.5).sp
                    ),
                    color = cs.onBackground,
                    modifier = Modifier.testTag("add_note_header_title")
                )

                // 1. Type selector (Note / Planned / Completed)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.add_note_type_label),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = sectionLabelColor
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NoteType.entries.forEach { type ->
                            val selected = draft.type == type
                            val dotColor = noteTypeAccentColor(type)
                            val targetBg = when {
                                selected && isDark -> dotColor.copy(alpha = 0.16f)
                                selected -> dotColor.copy(alpha = 0.13f)
                                else -> fieldSurfaceColor
                            }
                            val bg by animateColorAsState(
                                targetValue = targetBg,
                                animationSpec = if (tokens.reduceMotion) snap() else tween(180),
                                label = "note_type_bg_${type.name}"
                            )
                            val textColor = when {
                                selected && isDark -> dotColor.copy(alpha = 0.95f)
                                selected -> dotColor
                                else -> cs.onSurface.copy(alpha = 0.78f)
                            }
                            val border = if (selected) {
                                BorderStroke(1.5.dp, dotColor)
                            } else {
                                null
                            }

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = bg,
                                border = border,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .premiumClickable(pressedScale = 0.94f) {
                                        tick()
                                        onSelectType(type)
                                    }
                                    .testTag("add_note_type_${type.name.lowercase()}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(dotColor)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = noteTypeLabel(type),
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                            fontSize = 13.5.sp
                                        ),
                                        color = textColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // 2. Notes multiline editor with 0/500 counter
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.add_note_notes_label),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = sectionLabelColor
                    )

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = fieldSurfaceColor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 176.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 176.dp)
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                        ) {
                            BasicTextField(
                                value = draft.content,
                                onValueChange = onContentChange,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = cs.onSurface,
                                    lineHeight = 23.sp
                                ),
                                cursorBrush = SolidColor(cs.primary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 132.dp)
                                    .padding(bottom = 22.dp)
                                    .testTag("add_note_content_input"),
                                decorationBox = { innerTextField ->
                                    if (draft.content.isEmpty()) {
                                        Text(
                                            text = stringResource(R.string.add_note_notes_placeholder),
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = cs.onSurfaceVariant.copy(alpha = 0.72f)
                                        )
                                    }
                                    innerTextField()
                                }
                            )

                            Text(
                                text = "${draft.content.length}/${UserNoteEntity.MAX_CONTENT_LENGTH}",
                                style = MaterialTheme.typography.labelMedium,
                                color = cs.onSurfaceVariant.copy(alpha = 0.8f),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .testTag("add_note_char_counter")
                            )
                        }
                    }
                }

                // 3. Time (optional)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.add_note_time_label),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = sectionLabelColor
                    )

                    val hasTime = draft.timeMinutesOfDay in 0..1439
                    val timeDisplay = if (hasTime) {
                        formatNoteTimeMinutes(draft.timeMinutesOfDay, is24Hour)
                    } else {
                        stringResource(R.string.add_note_time_placeholder)
                    }

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = fieldSurfaceColor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .premiumClickable(pressedScale = 0.98f) {
                                tick()
                                showTimePicker = true
                            }
                            .testTag("add_note_time_button")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AccessTime,
                                contentDescription = null,
                                tint = if (hasTime) cs.primary else cs.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = timeDisplay,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontWeight = if (hasTime) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = if (hasTime) cs.onSurface else cs.onSurfaceVariant.copy(alpha = 0.78f),
                                modifier = Modifier.weight(1f)
                            )
                            if (hasTime) {
                                IconButton(
                                    onClick = {
                                        tick()
                                        onTimeChange(-1)
                                    },
                                    modifier = Modifier
                                        .size(32.dp)
                                        .testTag("add_note_clear_time_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.add_note_clear_time_cd),
                                        tint = cs.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Centered bottom "✓ Save" pill button (matching reference screenshot)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 18.dp),
                contentAlignment = Alignment.Center
            ) {
                val saveBg by animateColorAsState(
                    targetValue = if (canSave) cs.primary else fieldSurfaceColor,
                    animationSpec = if (tokens.reduceMotion) snap() else tween(180),
                    label = "add_note_save_bg"
                )
                val saveFg by animateColorAsState(
                    targetValue = if (canSave) cs.onPrimary else cs.onSurfaceVariant.copy(alpha = 0.72f),
                    animationSpec = if (tokens.reduceMotion) snap() else tween(180),
                    label = "add_note_save_fg"
                )

                Surface(
                    shape = CircleShape,
                    color = saveBg,
                    modifier = Modifier
                        .height(54.dp)
                        .widthIn(min = 152.dp)
                        .clip(CircleShape)
                        .premiumClickable(enabled = canSave, pressedScale = 0.94f) {
                            tick()
                            onSave()
                        }
                        .testTag("add_note_save_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 28.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = saveFg,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.add_note_save),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold
                            ),
                            color = saveFg
                        )
                    }
                }
            }
        }
    }

    if (showTimePicker) {
        val cal = remember { Calendar.getInstance() }
        val initHour = if (draft.timeMinutesOfDay in 0..1439) {
            draft.timeMinutesOfDay / 60
        } else {
            cal.get(Calendar.HOUR_OF_DAY)
        }
        val initMin = if (draft.timeMinutesOfDay in 0..1439) {
            draft.timeMinutesOfDay % 60
        } else {
            cal.get(Calendar.MINUTE)
        }
        val pickerState = rememberTimePickerState(
            initialHour = initHour,
            initialMinute = initMin,
            is24Hour = is24Hour
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = {
                Text(
                    text = stringResource(R.string.add_note_time_picker_title),
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    TimePicker(state = pickerState)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onTimeChange(pickerState.hour * 60 + pickerState.minute)
                        showTimePicker = false
                    },
                    modifier = Modifier.testTag("add_note_time_confirm")
                ) {
                    Text(text = stringResource(R.string.add_note_save))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showTimePicker = false },
                    modifier = Modifier.testTag("add_note_time_cancel")
                ) {
                    Text(text = stringResource(R.string.action_cancel))
                }
            }
        )
    }
}
