package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.AppLimitEntity
import com.example.data.local.DailyUsageEntity
import com.example.data.local.NoteType
import com.example.data.local.PlannedBlockEntity
import com.example.data.local.UserNoteEntity
import com.example.domain.IsleDate
import com.example.domain.StreakCalculator
import com.example.ui.IsleUiState
import com.example.ui.IsleViewModel
import com.example.ui.NoteDraftState
import androidx.compose.foundation.ScrollState
import androidx.compose.ui.graphics.graphicsLayer
import com.example.ui.components.MotionSheetContent
import com.example.ui.components.PremiumMotion
import com.example.ui.components.formatDuration
import com.example.ui.components.motionButtonPress
import com.example.ui.components.premiumClickable
import com.example.ui.components.premiumPressScale
import com.example.ui.components.premiumSelectionScale
import com.example.ui.components.premiumVerticalTickTransform
import com.example.ui.components.rememberPremiumTick
import com.example.ui.screens.notes.AddNoteScreen
import com.example.ui.screens.notes.NotesScreen
import com.example.ui.theme.DesignStyle
import com.example.ui.theme.IsleCard
import com.example.ui.theme.LocalIsleDesign
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun PlanScreen(
    state: IsleUiState,
    viewModel: IsleViewModel,
    onAddBlock: (title: String, dateIso: String, startMinutesOfDay: Int, durationMinutes: Int, categoryName: String) -> Unit,
    onToggleBlock: (PlannedBlockEntity, String) -> Unit,
    onDeleteBlock: (Long) -> Unit,
    onOpenFocusSheet: () -> Unit,
    onSubpageActiveChange: (Boolean) -> Unit = {},
    onBack: (() -> Unit)? = null
) {
    val isNotesOpen by viewModel.isNotesOpen.collectAsStateWithLifecycle()
    val notesSelectedDate by viewModel.notesSelectedDate.collectAsStateWithLifecycle()
    val noteDraft by viewModel.noteDraft.collectAsStateWithLifecycle()

    LaunchedEffect(isNotesOpen) {
        onSubpageActiveChange(isNotesOpen)
    }

    val tokens = LocalIsleDesign.current
    val planScrollState = rememberScrollState()
    val activeDepth = when {
        isNotesOpen && noteDraft.isOpen -> 2
        isNotesOpen -> 1
        else -> 0
    }

    AnimatedContent(
        targetState = activeDepth,
        transitionSpec = {
            tokens.motion.containerSwapTransform(forward = targetState > initialState)
        },
        label = "plan_notes_container_swap"
    ) { depth ->
        when (depth) {
            2 -> AddNoteScreen(
                draft = noteDraft,
                onBack = { viewModel.cancelNoteDraft() },
                onSelectType = { viewModel.updateNoteDraftType(it) },
                onContentChange = { viewModel.updateNoteDraftContent(it) },
                onTimeChange = { viewModel.updateNoteDraftTime(it) },
                onSave = { viewModel.saveNoteDraft() }
            )
            1 -> NotesScreen(
                state = state,
                selectedDate = notesSelectedDate,
                onSelectDate = { viewModel.selectNotesDate(it) },
                onSaveThought = { iso, text -> viewModel.saveDailyThought(iso, text) },
                onDeleteThought = { iso -> viewModel.deleteDailyThought(iso) },
                onOpenAddNote = { viewModel.openAddNote(notesSelectedDate.toIso()) },
                onOpenEditNote = { note -> viewModel.openEditNote(note) },
                onDeleteNote = { note -> viewModel.deleteUserNote(note) },
                onBack = { viewModel.closeNotes() }
            )
            else -> PlanRootContent(
                state = state,
                viewModel = viewModel,
                scrollState = planScrollState,
                onAddBlock = onAddBlock,
                onToggleBlock = onToggleBlock,
                onDeleteBlock = onDeleteBlock,
                onOpenFocusSheet = onOpenFocusSheet,
                onBack = onBack
            )
        }
    }
}

@Composable
private fun PlanRootContent(
    state: IsleUiState,
    viewModel: IsleViewModel,
    scrollState: ScrollState,
    onAddBlock: (title: String, dateIso: String, startMinutesOfDay: Int, durationMinutes: Int, categoryName: String) -> Unit,
    onToggleBlock: (PlannedBlockEntity, String) -> Unit,
    onDeleteBlock: (Long) -> Unit,
    onOpenFocusSheet: () -> Unit,
    onBack: (() -> Unit)? = null
) {
    if (onBack != null) {
        BackHandler(onBack = onBack)
    }
    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    val locale = LocalConfiguration.current.locales.get(0) ?: Locale.getDefault()
    val today = state.todayDate
    val historyByIso = remember(state.history) { state.history.associateBy { it.dateIso } }

    var selectedDate by remember { mutableStateOf(today) }
    var visibleMonth by remember { mutableStateOf(today.firstOfMonth()) }
    var calendarCollapsed by remember { mutableStateOf(false) }
    var showFabMenu by remember { mutableStateOf(false) }
    var showAddTodoSheet by remember { mutableStateOf(false) }

    BackHandler(enabled = showFabMenu) {
        showFabMenu = false
    }

    val selectedIso = selectedDate.toIso()
    val monthHeader = remember(visibleMonth, locale) { visibleMonth.formatMonthYear(locale) }
    val selectedDateFormatted = remember(selectedDate, locale) {
        val fmt = SimpleDateFormat("EEEE, MMMM d", locale)
        fmt.format(selectedDate.toCalendar().time)
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
    }

    // Daily to-do items matching the selected date (plus any legacy recurring items)
    val todosForDay = remember(state.plannedBlocks, selectedIso) {
        state.plannedBlocks.filter { it.dateIso.isBlank() || it.dateIso == selectedIso }
    }

    val completedOnDay = remember(todosForDay, selectedIso) {
        todosForDay.count { it.isCompletedOn(selectedIso) }
    }
    val totalOnDay = todosForDay.size

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = tokens.screenGutter, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Month Header + optional Minimal back arrow
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (onBack != null) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .premiumClickable(pressedScale = 0.88f, onClick = onBack)
                                .testTag("minimal_plan_back"),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.cd_navigate_back),
                                tint = cs.onBackground,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    AnimatedContent(
                        targetState = monthHeader,
                        transitionSpec = { premiumVerticalTickTransform(reduceMotion = tokens.reduceMotion) },
                        modifier = Modifier.weight(1f),
                        label = "plan_month_header_anim"
                    ) { headerText ->
                        Text(
                            text = headerText,
                            style = if (tokens.style == DesignStyle.CLASSIC || tokens.style == DesignStyle.MINIMAL) {
                                MaterialTheme.typography.headlineLarge
                            } else {
                                MaterialTheme.typography.displayMedium
                            },
                            color = cs.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("plan_month_header")
                        )
                    }
                }

                // Top-right Notes pill button
                Surface(
                    shape = CircleShape,
                    color = cs.surfaceContainerLow,
                    border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.75f)),
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .clip(CircleShape)
                        .premiumClickable(pressedScale = 0.92f) {
                            viewModel.openNotes(selectedDate)
                        }
                        .testTag("plan_open_notes_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.EditNote,
                            contentDescription = stringResource(R.string.plan_notes_button),
                            tint = cs.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.plan_notes_button),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = cs.onSurface,
                            maxLines = 1
                        )
                    }
                }
            }

            // 2. Date subtitle + completion count + collapse / prev / next controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AnimatedContent(
                    targetState = selectedDateFormatted,
                    transitionSpec = { premiumVerticalTickTransform(reduceMotion = tokens.reduceMotion) },
                    modifier = Modifier.weight(1f),
                    label = "plan_selected_date_anim"
                ) { dateText ->
                    Text(
                        text = dateText,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (totalOnDay > 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(end = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = cs.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "$completedOnDay/$totalOnDay",
                            style = MaterialTheme.typography.labelLarge,
                            color = cs.onSurfaceVariant
                        )
                    }
                }

                val collapseChevronRotation by animateFloatAsState(
                    targetValue = if (calendarCollapsed) 180f else 0f,
                    animationSpec = tokens.motion.spatialFloatSpring,
                    label = "plan_calendar_chevron_rotation"
                )
                SmallCalendarActionButton(
                    icon = Icons.Rounded.KeyboardArrowUp,
                    contentDescription = stringResource(R.string.plan_toggle_calendar),
                    testTag = "plan_collapse_calendar",
                    iconRotationDeg = collapseChevronRotation,
                    onClick = { calendarCollapsed = !calendarCollapsed }
                )
                SmallCalendarActionButton(
                    icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                    contentDescription = stringResource(R.string.stats_prev_month),
                    testTag = "plan_prev_month",
                    onClick = {
                        if (calendarCollapsed) {
                            selectedDate = selectedDate.minusDays(7)
                            visibleMonth = selectedDate.firstOfMonth()
                        } else {
                            visibleMonth = visibleMonth.plusMonths(-1)
                        }
                    }
                )
                SmallCalendarActionButton(
                    icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.stats_next_month),
                    testTag = "plan_next_month",
                    onClick = {
                        if (calendarCollapsed) {
                            selectedDate = selectedDate.plusDays(7)
                            visibleMonth = selectedDate.firstOfMonth()
                        } else {
                            visibleMonth = visibleMonth.plusMonths(1)
                        }
                    }
                )
            }

            // 3. 6-Week Rounded-Square Calendar (or 1-Week collapsed strip)
            PlanCalendarGrid(
                visibleMonth = visibleMonth,
                selectedDate = selectedDate,
                today = today,
                collapsed = calendarCollapsed,
                weekStartsMonday = state.prefs.weekStartsMonday,
                connectTheDays = state.prefs.connectTheDays,
                historyByIso = historyByIso,
                plannedBlocks = state.plannedBlocks,
                onSelectDate = { picked ->
                    selectedDate = picked
                    visibleMonth = picked.firstOfMonth()
                }
            )

            Spacer(modifier = Modifier.height(4.dp))

            // 4. Daily "To-do" Section
            val todoLabel = stringResource(R.string.plan_todo_header)
            if (tokens.style == DesignStyle.CLASSIC) {
                Text(
                    text = todoLabel.uppercase(locale),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp
                    ),
                    color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp, start = 2.dp)
                )
            } else {
                Text(
                    text = todoLabel,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = cs.primary,
                    modifier = Modifier.padding(top = 6.dp, start = 2.dp)
                )
            }

            if (todosForDay.isEmpty() && state.appLimits.isEmpty()) {
                IsleCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(tokens.cardPadding),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.plan_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = cs.onSurface
                        )
                        Text(
                            text = stringResource(R.string.plan_empty_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onSurfaceVariant
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(tokens.cardSpacing)) {
                    todosForDay.forEach { todo ->
                        TodoItemRow(
                            todo = todo,
                            completed = todo.isCompletedOn(selectedIso),
                            onToggle = { onToggleBlock(todo, selectedIso) },
                            onDelete = { onDeleteBlock(todo.id) }
                        )
                    }

                    // Active per-app limits shown cleanly as daily guardrails
                    state.appLimits.values.sortedBy { it.appLabel.lowercase() }.forEach { limit ->
                        val usedMins = state.todayApps.firstOrNull { it.packageName == limit.packageName }?.minutes ?: 0
                        AppLimitPlanRow(
                            limit = limit,
                            usedMinutes = if (selectedDate == today) usedMins else null
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(if (tokens.useFloatingNavBar) 144.dp else 84.dp))
        }

        // Translucent scrim while the "+" action menu is open
        AnimatedVisibility(
            visible = showFabMenu,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(120)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = if (tokens.isDark) 0.56f else 0.28f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { showFabMenu = false }
            )
        }

        // "+" FAB + speed-dial menu offering Focus Timer and New To-do
        val fabBottomPad = if (tokens.useFloatingNavBar) 82.dp else 16.dp
        val fabRotation by animateFloatAsState(
            targetValue = if (showFabMenu) 45f else 0f,
            animationSpec = if (tokens.reduceMotion) snap() else tokens.floatSpring,
            label = "plan_fab_rotation"
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = tokens.screenGutter, bottom = fabBottomPad),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AnimatedVisibility(
                visible = showFabMenu,
                enter = fadeIn(tween(160)) + slideInVertically(
                    animationSpec = if (tokens.reduceMotion) snap() else PremiumMotion.FluidIntOffsetSpring
                ) { it / 2 } + scaleIn(
                    initialScale = 0.92f,
                    transformOrigin = TransformOrigin(1f, 1f),
                    animationSpec = tween(160)
                ),
                exit = fadeOut(tween(110)) + slideOutVertically(tween(110)) { it / 3 } + scaleOut(
                    targetScale = 0.94f,
                    transformOrigin = TransformOrigin(1f, 1f),
                    animationSpec = tween(110)
                )
            ) {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(bottom = 4.dp)
                ) {
                    PlanFabMenuOption(
                        icon = Icons.Outlined.Timer,
                        title = stringResource(R.string.focus_sheet_title),
                        subtitle = stringResource(R.string.plan_fab_focus_subtitle),
                        highlight = true,
                        testTag = "plan_fab_focus_timer",
                        onClick = {
                            showFabMenu = false
                            onOpenFocusSheet()
                        }
                    )
                    PlanFabMenuOption(
                        icon = Icons.Outlined.EditNote,
                        title = stringResource(R.string.plan_add_todo_title),
                        subtitle = stringResource(R.string.plan_fab_todo_subtitle),
                        highlight = false,
                        testTag = "plan_fab_add_block",
                        onClick = {
                            showFabMenu = false
                            showAddTodoSheet = true
                        }
                    )
                }
            }

            val planFabShape = if (tokens.style == DesignStyle.CLASSIC) {
                RoundedCornerShape(16.dp)
            } else {
                tokens.fabShape
            }
            Surface(
                shape = planFabShape,
                color = cs.primary,
                modifier = Modifier
                    .size(tokens.fabSize)
                    .clip(planFabShape)
                    .premiumClickable(pressedScale = 0.88f) {
                        if (state.prefs.focusEnabled) {
                            showFabMenu = !showFabMenu
                        } else {
                            showAddTodoSheet = true
                        }
                    }
                    .testTag("plan_add_block_fab")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.plan_add_todo_title),
                        tint = cs.onPrimary,
                        modifier = Modifier
                            .size(26.dp)
                            .rotate(fabRotation)
                    )
                }
            }
        }
    }

    if (showAddTodoSheet) {
        AddTodoSheet(
            selectedDateLabel = selectedDateFormatted,
            onSave = { noteText ->
                onAddBlock(noteText, selectedIso, -1, 30, "OTHER")
                showAddTodoSheet = false
            },
            onDismiss = { showAddTodoSheet = false }
        )
    }
}

@Composable
private fun PlanFabMenuOption(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    highlight: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val tick = rememberPremiumTick()
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = {
            tick()
            onClick()
        },
        interactionSource = interaction,
        shape = RoundedCornerShape(20.dp),
        color = if (highlight) {
            if (tokens.isDark) cs.surfaceContainerHigh else cs.surfaceContainerLowest
        } else {
            cs.surfaceContainerLow
        },
        border = BorderStroke(
            width = if (highlight) 1.2.dp else 1.dp,
            color = if (highlight) cs.primary.copy(alpha = 0.55f) else cs.outlineVariant.copy(alpha = 0.75f)
        ),
        shadowElevation = 6.dp,
        modifier = Modifier
            .widthIn(min = 216.dp, max = 280.dp)
            .heightIn(min = 56.dp)
            .premiumPressScale(interaction, pressedScale = 0.95f)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (highlight) cs.primaryContainer else cs.surfaceContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (highlight) cs.primary else cs.onSurface,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f, fill = false)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SmallCalendarActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    testTag: String,
    iconRotationDeg: Float = 0f,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val isClassic = tokens.style == DesignStyle.CLASSIC
    val tick = rememberPremiumTick()
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = {
            tick()
            onClick()
        },
        interactionSource = interaction,
        shape = if (isClassic) CircleShape else RoundedCornerShape(12.dp),
        color = if (isClassic) cs.surfaceContainerLow else cs.surfaceContainer,
        border = if (isClassic) BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.8f)) else null,
        modifier = Modifier
            .size(36.dp)
            .premiumPressScale(interaction, pressedScale = 0.88f)
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = cs.onSurfaceVariant,
                modifier = Modifier
                    .size(18.dp)
                    .graphicsLayer { rotationZ = iconRotationDeg }
            )
        }
    }
}

@Composable
private fun PlanCalendarGrid(
    visibleMonth: IsleDate,
    selectedDate: IsleDate,
    today: IsleDate,
    collapsed: Boolean,
    weekStartsMonday: Boolean,
    connectTheDays: Boolean,
    historyByIso: Map<String, DailyUsageEntity>,
    plannedBlocks: List<PlannedBlockEntity>,
    onSelectDate: (IsleDate) -> Unit
) {
    val cs = MaterialTheme.colorScheme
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

    val allGridDates = remember(visibleMonth, weekStartsMonday) {
        val leading = if (weekStartsMonday) {
            visibleMonth.dayOfWeekMon1() - 1
        } else {
            visibleMonth.dayOfWeekMon1() % 7
        }
        val gridStart = visibleMonth.minusDays(leading)
        (0 until 42).map { gridStart.plusDays(it) }
    }

    val rows = remember(allGridDates, collapsed, selectedDate) {
        val chunked = allGridDates.chunked(7)
        if (!collapsed) {
            chunked
        } else {
            val match = chunked.firstOrNull { row -> row.any { it == selectedDate } }
            listOf(match ?: chunked.first())
        }
    }

    val tokens = LocalIsleDesign.current
    Column(
        modifier = Modifier.animateContentSize(
            animationSpec = if (tokens.reduceMotion) snap() else PremiumMotion.FluidSizeSpring
        ),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            weekdayLabels.forEach { res ->
                Text(
                    text = stringResource(res),
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        rows.forEach { week ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(if (connectTheDays) 2.dp else 5.dp)
            ) {
                week.forEach { date ->
                    val iso = date.toIso()
                    val isSelected = date == selectedDate
                    val isToday = date == today
                    val inMonth = date.month == visibleMonth.month && date.year == visibleMonth.year
                    val rec = historyByIso[iso]
                    val completedHistory = rec != null &&
                        !rec.isVacation &&
                        StreakCalculator.isCompletedRecord(rec, today)
                    val dayTodos = plannedBlocks.filter { it.dateIso.isBlank() || it.dateIso == iso }
                    val blockProgress = if (dayTodos.isNotEmpty()) {
                        dayTodos.count { it.isCompletedOn(iso) }.toFloat() / dayTodos.size.toFloat()
                    } else if (completedHistory) {
                        if (rec!!.isUnderGoal) 1f else 0.35f
                    } else {
                        0f
                    }
                    val hasProgressTrack = date < today || dayTodos.isNotEmpty() || completedHistory

                    val tileBg by animateColorAsState(
                        targetValue = when {
                            isSelected -> cs.primary
                            inMonth -> cs.surfaceContainer
                            else -> cs.surfaceContainerLow.copy(alpha = 0.55f)
                        },
                        label = "plan_day_bg_$iso"
                    )
                    val textColor = when {
                        isSelected -> cs.onPrimary
                        inMonth -> cs.onSurface
                        else -> cs.onSurfaceVariant.copy(alpha = 0.45f)
                    }

                    val cornerRadius = if (connectTheDays && completedHistory && rec?.isUnderGoal == true && !isSelected) {
                        10.dp
                    } else {
                        14.dp
                    }
                    val tileShape = RoundedCornerShape(cornerRadius)

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(0.95f)
                            .premiumSelectionScale(isSelected, selectedScale = 1.05f)
                            .clip(tileShape)
                            .background(tileBg)
                            .then(
                                if (isToday && !isSelected) {
                                    Modifier.border(1.5.dp, cs.primary, tileShape)
                                } else Modifier
                            )
                            .premiumClickable(pressedScale = 0.90f) { onSelectDate(date) }
                            .testTag("plan_day_$iso")
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Spacer(modifier = Modifier.height(1.dp))
                            Text(
                                text = date.day.toString(),
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                                color = textColor
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.62f)
                                    .height(3.5.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (!hasProgressTrack) Color.Transparent
                                        else if (isSelected) cs.onPrimary.copy(alpha = 0.25f)
                                        else cs.primaryContainer.copy(alpha = if (inMonth) 0.9f else 0.35f)
                                    )
                            ) {
                                if (blockProgress > 0f) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(blockProgress.coerceIn(0.22f, 1f))
                                            .height(3.5.dp)
                                            .clip(CircleShape)
                                            .background(if (isSelected) cs.onPrimary else cs.primary)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TodoItemRow(
    todo: PlannedBlockEntity,
    completed: Boolean,
    onToggle: () -> Unit,
    onDelete: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current

    IsleCard(
        shape = RoundedCornerShape(tokens.rowCardCornerRadius),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(tokens.rowCardCornerRadius))
            .premiumClickable(pressedScale = 0.98f, onClick = onToggle)
            .testTag("plan_todo_${todo.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val checkBg by animateColorAsState(
                targetValue = if (completed) cs.primary else Color.Transparent,
                label = "plan_todo_check_bg_${todo.id}"
            )
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .premiumSelectionScale(completed, selectedScale = 1.08f)
                    .clip(tokens.checkButtonShape)
                    .background(checkBg)
                    .border(
                        width = 1.5.dp,
                        color = if (completed) cs.primary else cs.primary.copy(alpha = 0.75f),
                        shape = tokens.checkButtonShape
                    )
                    .premiumClickable(pressedScale = 0.85f, onClick = onToggle)
                    .testTag("plan_check_${todo.id}"),
                contentAlignment = Alignment.Center
            ) {
                if (completed) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = stringResource(R.string.plan_toggle_todo),
                        tint = cs.onPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Text(
                text = todo.title,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = if (completed) FontWeight.Normal else FontWeight.SemiBold,
                    textDecoration = if (completed) TextDecoration.LineThrough else TextDecoration.None
                ),
                color = if (completed) cs.onSurfaceVariant else cs.onSurface,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .size(40.dp)
                    .testTag("plan_delete_todo_${todo.id}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = stringResource(R.string.plan_delete_todo),
                    tint = cs.onSurfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

@Composable
private fun AppLimitPlanRow(
    limit: AppLimitEntity,
    usedMinutes: Int?
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val under = usedMinutes == null || usedMinutes <= limit.limitMinutes

    IsleCard(
        shape = RoundedCornerShape(tokens.rowCardCornerRadius),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(tokens.smallTileShape)
                    .background(cs.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Timer,
                    contentDescription = null,
                    tint = cs.primary,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = limit.appLabel,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (usedMinutes != null) {
                        stringResource(
                            R.string.trend_limit_usage_of,
                            formatDuration(usedMinutes),
                            formatDuration(limit.limitMinutes)
                        )
                    } else {
                        stringResource(R.string.plan_daily_limit_badge, formatDuration(limit.limitMinutes))
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (under) cs.onSurfaceVariant else cs.error
                )
            }

            Surface(
                shape = CircleShape,
                color = if (under) cs.primaryContainer else cs.errorContainer
            ) {
                Text(
                    text = formatDuration(limit.limitMinutes),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (under) cs.primary else cs.error,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddTodoSheet(
    selectedDateLabel: String,
    onSave: (noteText: String) -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var noteText by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = cs.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        MotionSheetContent {
            val saveInteraction = remember { MutableInteractionSource() }
            val tick = rememberPremiumTick()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = stringResource(R.string.plan_add_todo_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = cs.onSurface
                )

                Surface(
                    shape = CircleShape,
                    color = cs.primaryContainer
                ) {
                    Text(
                        text = stringResource(R.string.plan_todo_for_date, selectedDateLabel),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = cs.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }

                OutlinedTextField(
                    value = noteText,
                    onValueChange = { if (it.length <= 160) noteText = it },
                    label = { Text(stringResource(R.string.plan_todo_note_label)) },
                    placeholder = { Text(stringResource(R.string.plan_todo_note_placeholder)) },
                    minLines = 2,
                    maxLines = 5,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("plan_block_title_input")
                )

                val canSave = noteText.trim().isNotEmpty()
                Button(
                    onClick = {
                        val clean = noteText.trim()
                        if (clean.isNotEmpty()) {
                            tick()
                            onSave(clean)
                        }
                    },
                    enabled = canSave,
                    interactionSource = saveInteraction,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = cs.primary,
                        contentColor = cs.onPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .motionButtonPress(saveInteraction, enabled = canSave)
                        .testTag("plan_save_block_button")
                ) {
                    Text(
                        text = stringResource(R.string.plan_save_todo),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }
        }
    }
}
