package com.example.ui.screens.notes

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.DailyThoughtEntity
import com.example.data.local.NoteType
import com.example.data.local.UserNoteEntity
import com.example.domain.IsleDate
import com.example.ui.IsleUiState
import com.example.ui.components.premiumClickable
import com.example.ui.components.premiumVerticalTickTransform
import com.example.ui.components.rememberPremiumTick
import com.example.ui.theme.DesignStyle
import com.example.ui.theme.IsleCard
import com.example.ui.theme.LocalIsleDesign
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun NotesScreen(
    state: IsleUiState,
    selectedDate: IsleDate,
    onSelectDate: (IsleDate) -> Unit,
    onSaveThought: (dateIso: String, content: String) -> Unit,
    onDeleteThought: (dateIso: String) -> Unit,
    onOpenAddNote: () -> Unit,
    onOpenEditNote: (UserNoteEntity) -> Unit,
    onDeleteNote: (UserNoteEntity) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val context = LocalContext.current
    val tick = rememberPremiumTick()
    val locale = LocalConfiguration.current.locales.get(0) ?: Locale.getDefault()
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }

    val today = state.todayDate
    val selectedIso = selectedDate.toIso()
    val thoughtForSelectedDay: DailyThoughtEntity? = state.dailyThoughts[selectedIso]

    var isEditingThought by remember { mutableStateOf(false) }
    var thoughtDraft by remember { mutableStateOf("") }
    var activeTypeFilter by remember { mutableStateOf<NoteType?>(null) }

    // Keep thought editor cleanly synced whenever the user switches days in the week strip
    LaunchedEffect(selectedIso, thoughtForSelectedDay?.content) {
        isEditingThought = false
        thoughtDraft = thoughtForSelectedDay?.content.orEmpty()
    }

    val formattedSelectedDate = remember(selectedDate, locale) {
        val fmt = SimpleDateFormat("EEEE, d MMM", locale)
        fmt.format(selectedDate.toCalendar().time)
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
    }

    val shortDayBadge = remember(selectedDate, today, locale) {
        if (selectedDate == today) null
        else SimpleDateFormat("d MMM", locale).format(selectedDate.toCalendar().time)
    }

    // Normal notes list (not filtered by selectedDate — thoughts are day-specific, notes are normal)
    val visibleNotes = remember(state.userNotes, activeTypeFilter) {
        if (activeTypeFilter == null) state.userNotes
        else state.userNotes.filter { it.noteType == activeTypeFilter }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = tokens.screenGutter, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Top Header: Back arrow + "Notes" + optional "Today" jump chip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .premiumClickable(pressedScale = 0.88f) {
                            tick()
                            onBack()
                        }
                        .testTag("notes_back_button"),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_navigate_back),
                        tint = cs.onBackground,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Text(
                    text = stringResource(R.string.notes_screen_title),
                    style = MaterialTheme.typography.headlineLarge,
                    color = cs.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                if (selectedDate != today) {
                    Surface(
                        shape = CircleShape,
                        color = cs.primaryContainer,
                        modifier = Modifier
                            .heightIn(min = 36.dp)
                            .clip(CircleShape)
                            .premiumClickable(pressedScale = 0.92f) {
                                tick()
                                onSelectDate(today)
                            }
                            .testTag("notes_jump_today_button")
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.notes_today_chip),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = cs.onPrimaryContainer
                            )
                        }
                    }
                }
            }

            // 2. Days Strip (matching the Trend page week strip)
            NotesWeekStripRow(
                today = today,
                selectedDate = selectedDate,
                weekStartsMonday = state.prefs.weekStartsMonday,
                thoughtDates = state.dailyThoughts.keys,
                onSelectDate = onSelectDate
            )

            // Selected date subtitle + prev/next week chevrons
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                AnimatedContent(
                    targetState = formattedSelectedDate,
                    transitionSpec = { premiumVerticalTickTransform(reduceMotion = tokens.reduceMotion) },
                    modifier = Modifier.weight(1f),
                    label = "notes_date_subtitle"
                ) { dateLabel ->
                    Text(
                        text = dateLabel,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("notes_selected_date_label")
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(
                        onClick = {
                            tick()
                            onSelectDate(selectedDate.minusDays(7))
                        },
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("notes_prev_week_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                            contentDescription = stringResource(R.string.notes_prev_week_cd),
                            tint = cs.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = {
                            tick()
                            onSelectDate(selectedDate.plusDays(7))
                        },
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("notes_next_week_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.notes_next_week_cd),
                            tint = cs.onSurfaceVariant
                        )
                    }
                }
            }

            // 3. Thought of the Day (below date; specific to selectedDate)
            ThoughtOfTheDaySection(
                dateBadge = shortDayBadge ?: stringResource(R.string.notes_today_chip),
                thought = thoughtForSelectedDay,
                isEditing = isEditingThought,
                draftText = thoughtDraft,
                onStartEdit = {
                    thoughtDraft = thoughtForSelectedDay?.content.orEmpty()
                    isEditingThought = true
                },
                onDraftChange = { next ->
                    thoughtDraft = next.take(UserNoteEntity.MAX_CONTENT_LENGTH)
                },
                onCancelEdit = {
                    isEditingThought = false
                    thoughtDraft = thoughtForSelectedDay?.content.orEmpty()
                },
                onSaveThought = {
                    onSaveThought(selectedIso, thoughtDraft)
                    isEditingThought = false
                },
                onDeleteThought = {
                    onDeleteThought(selectedIso)
                    isEditingThought = false
                    thoughtDraft = ""
                }
            )

            // 4. Notes Section (below Thought of the Day; normal list across days)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.notes_section_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = cs.onBackground
                    )
                    if (state.userNotes.isNotEmpty()) {
                        Surface(
                            shape = CircleShape,
                            color = cs.surfaceContainerHigh
                        ) {
                            Text(
                                text = state.userNotes.size.toString(),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = cs.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = cs.primary,
                    modifier = Modifier
                        .heightIn(min = 38.dp)
                        .clip(CircleShape)
                        .premiumClickable(pressedScale = 0.93f) {
                            tick()
                            onOpenAddNote()
                        }
                        .testTag("notes_add_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = cs.onPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.notes_add_button),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = cs.onPrimary
                        )
                    }
                }
            }

            // Optional compact filter chips when user has notes
            if (state.userNotes.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NoteFilterPill(
                        label = stringResource(R.string.notes_filter_all),
                        dotColor = null,
                        selected = activeTypeFilter == null,
                        onClick = {
                            tick()
                            activeTypeFilter = null
                        },
                        modifier = Modifier.testTag("notes_filter_all")
                    )
                    NoteType.entries.forEach { type ->
                        NoteFilterPill(
                            label = noteTypeLabel(type),
                            dotColor = noteTypeAccentColor(type),
                            selected = activeTypeFilter == type,
                            onClick = {
                                tick()
                                activeTypeFilter = if (activeTypeFilter == type) null else type
                            },
                            modifier = Modifier.testTag("notes_filter_${type.name.lowercase()}")
                        )
                    }
                }
            }

            if (visibleNotes.isEmpty()) {
                IsleCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("notes_empty_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = cs.primaryContainer.copy(alpha = 0.65f),
                            modifier = Modifier.size(48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.EditNote,
                                    contentDescription = null,
                                    tint = cs.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                        Text(
                            text = stringResource(R.string.notes_empty_title),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = cs.onSurface
                        )
                        Text(
                            text = stringResource(R.string.notes_empty_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onSurfaceVariant
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    visibleNotes.forEach { note ->
                        UserNoteCard(
                            note = note,
                            is24Hour = is24Hour,
                            locale = locale,
                            onClick = {
                                tick()
                                onOpenEditNote(note)
                            },
                            onDelete = {
                                tick()
                                onDeleteNote(note)
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun NotesWeekStripRow(
    today: IsleDate,
    selectedDate: IsleDate,
    weekStartsMonday: Boolean,
    thoughtDates: Set<String>,
    onSelectDate: (IsleDate) -> Unit
) {
    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val tick = rememberPremiumTick()
    val latestSelected by rememberUpdatedState(selectedDate)
    val latestOnSelect by rememberUpdatedState(onSelectDate)
    val swipeThresholdPx = with(density) { 36.dp.toPx() }

    val weekStart = remember(selectedDate, weekStartsMonday) {
        val offset = if (weekStartsMonday) {
            selectedDate.dayOfWeekMon1() - 1
        } else {
            selectedDate.dayOfWeekMon1() % 7
        }
        selectedDate.minusDays(offset)
    }
    val days = remember(weekStart) { (0..6).map { weekStart.plusDays(it) } }
    val weekdayLabels = if (weekStartsMonday) {
        listOf(
            R.string.weekday_short_mon, R.string.weekday_short_tue, R.string.weekday_short_wed,
            R.string.weekday_short_thu, R.string.weekday_short_fri, R.string.weekday_short_sat,
            R.string.weekday_short_sun
        )
    } else {
        listOf(
            R.string.weekday_short_sun, R.string.weekday_short_mon, R.string.weekday_short_tue,
            R.string.weekday_short_wed, R.string.weekday_short_thu, R.string.weekday_short_fri,
            R.string.weekday_short_sat
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(swipeThresholdPx) {
                var totalDragX = 0f
                detectHorizontalDragGestures(
                    onDragStart = { totalDragX = 0f },
                    onHorizontalDrag = { _, dragAmount -> totalDragX += dragAmount },
                    onDragCancel = { totalDragX = 0f },
                    onDragEnd = {
                        when {
                            totalDragX > swipeThresholdPx -> {
                                tick()
                                latestOnSelect(latestSelected.minusDays(1))
                            }
                            totalDragX < -swipeThresholdPx -> {
                                tick()
                                latestOnSelect(latestSelected.plusDays(1))
                            }
                        }
                        totalDragX = 0f
                    }
                )
            }
            .testTag("notes_week_strip"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        val isClassicStyle = tokens.style == DesignStyle.CLASSIC
        days.forEachIndexed { idx, date ->
            val iso = date.toIso()
            val isToday = date == today
            val isSelected = date == selectedDate
            val hasThought = iso in thoughtDates

            val circleBg by animateColorAsState(
                targetValue = when {
                    isSelected -> cs.primary
                    isToday -> cs.primaryContainer
                    isClassicStyle -> Color.Transparent
                    else -> cs.surfaceContainerLow
                },
                label = "notes_day_bg_$idx"
            )
            val numberColor = when {
                isSelected -> cs.onPrimary
                isToday -> cs.onPrimaryContainer
                else -> cs.onSurface
            }
            val borderStroke = when {
                isSelected -> null
                isToday -> BorderStroke(1.5.dp, cs.primary)
                isClassicStyle -> BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.8f))
                else -> null
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = tokens.touchTargetMin)
                    .clip(RoundedCornerShape(14.dp))
                    .premiumClickable(pressedScale = 0.90f) {
                        tick()
                        onSelectDate(date)
                    }
                    .padding(vertical = 3.dp)
                    .testTag("notes_week_day_$iso"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(weekdayLabels[idx]),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = if (isToday || isSelected) cs.onBackground else cs.onSurfaceVariant
                )

                Surface(
                    shape = CircleShape,
                    color = circleBg,
                    border = borderStroke,
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = date.day.toString(),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = numberColor
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(if (hasThought) cs.primary else Color.Transparent)
                )
            }
        }
    }
}

@Composable
private fun ThoughtOfTheDaySection(
    dateBadge: String,
    thought: DailyThoughtEntity?,
    isEditing: Boolean,
    draftText: String,
    onStartEdit: () -> Unit,
    onDraftChange: (String) -> Unit,
    onCancelEdit: () -> Unit,
    onSaveThought: () -> Unit,
    onDeleteThought: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val tick = rememberPremiumTick()

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = cs.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.thought_of_day_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = cs.onBackground
                )
            }

            Surface(
                shape = CircleShape,
                color = cs.primaryContainer.copy(alpha = 0.72f)
            ) {
                Text(
                    text = dateBadge,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = cs.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        IsleCard(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize()
                .testTag("thought_of_day_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isEditing) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = cs.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 96.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp)
                        ) {
                            BasicTextField(
                                value = draftText,
                                onValueChange = onDraftChange,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = cs.onSurface,
                                    lineHeight = 22.sp
                                ),
                                cursorBrush = SolidColor(cs.primary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 66.dp)
                                    .padding(bottom = 18.dp)
                                    .testTag("thought_of_day_input"),
                                decorationBox = { inner ->
                                    if (draftText.isEmpty()) {
                                        Text(
                                            text = stringResource(R.string.thought_of_day_placeholder),
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = cs.onSurfaceVariant.copy(alpha = 0.7f)
                                        )
                                    }
                                    inner()
                                }
                            )
                            Text(
                                text = "${draftText.length}/${UserNoteEntity.MAX_CONTENT_LENGTH}",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant,
                                modifier = Modifier.align(Alignment.BottomEnd)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = {
                                tick()
                                onCancelEdit()
                            },
                            modifier = Modifier.testTag("thought_of_day_cancel")
                        ) {
                            Text(text = stringResource(R.string.action_cancel))
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Button(
                            onClick = {
                                tick()
                                onSaveThought()
                            },
                            shape = CircleShape,
                            contentPadding = ButtonDefaults.ContentPadding,
                            modifier = Modifier.testTag("thought_of_day_save")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = stringResource(R.string.add_note_save))
                        }
                    }
                } else if (thought != null && thought.content.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = thought.content,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontStyle = FontStyle.Italic,
                                lineHeight = 23.sp
                            ),
                            color = cs.onSurface,
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    tick()
                                    onStartEdit()
                                }
                                .testTag("thought_of_day_text")
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            IconButton(
                                onClick = {
                                    tick()
                                    onStartEdit()
                                },
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("thought_of_day_edit_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Edit,
                                    contentDescription = stringResource(R.string.thought_of_day_edit_cd),
                                    tint = cs.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    tick()
                                    onDeleteThought()
                                },
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("thought_of_day_delete_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = stringResource(R.string.thought_of_day_delete_cd),
                                    tint = cs.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .premiumClickable(pressedScale = 0.98f) {
                                tick()
                                onStartEdit()
                            }
                            .padding(vertical = 4.dp)
                            .testTag("thought_of_day_empty_trigger"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.thought_of_day_placeholder),
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onSurfaceVariant,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 10.dp)
                        )
                        Surface(
                            shape = CircleShape,
                            color = cs.primaryContainer
                        ) {
                            Text(
                                text = stringResource(R.string.thought_of_day_write_cta),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = cs.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NoteFilterPill(
    label: String,
    dotColor: Color?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val accent = dotColor ?: cs.primary
    Surface(
        shape = CircleShape,
        color = if (selected) accent.copy(alpha = 0.16f) else cs.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) accent else cs.outlineVariant.copy(alpha = 0.6f)
        ),
        modifier = modifier
            .heightIn(min = 36.dp)
            .clip(CircleShape)
            .premiumClickable(pressedScale = 0.94f, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (dotColor != null) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) accent else cs.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun UserNoteCard(
    note: UserNoteEntity,
    is24Hour: Boolean,
    locale: Locale,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val type = note.noteType
    val accent = noteTypeAccentColor(type)
    val dateLabel = remember(note.dateIso, locale) {
        val parsed = IsleDate.parse(note.dateIso)
        if (parsed != null) {
            SimpleDateFormat("d MMM", locale).format(parsed.toCalendar().time)
        } else {
            note.dateIso
        }
    }

    IsleCard(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(LocalIsleDesign.current.cardCornerRadius))
            .premiumClickable(pressedScale = 0.985f, onClick = onClick)
            .testTag("user_note_card_${note.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Type badge
                Surface(
                    shape = CircleShape,
                    color = accent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(accent)
                        )
                        Text(
                            text = noteTypeLabel(type),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = accent
                        )
                    }
                }

                if (note.timeMinutesOfDay in 0..1439) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AccessTime,
                            contentDescription = null,
                            tint = cs.onSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = formatNoteTimeMinutes(note.timeMinutesOfDay, is24Hour),
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                }

                if (dateLabel.isNotBlank()) {
                    Text(
                        text = dateLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant.copy(alpha = 0.8f)
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .size(32.dp)
                        .testTag("user_note_delete_${note.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.notes_delete_cd),
                        tint = cs.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (note.content.isNotBlank()) {
                Text(
                    text = note.content,
                    style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 22.sp),
                    color = cs.onSurface
                )
            }
        }
    }
}
