package com.example.ui.screens.discipline

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.outlined.FilterBAndW
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.domain.discipline.DisciplineFocusSessionRecord
import com.example.domain.discipline.DisciplinePolicy
import com.example.domain.discipline.DisciplineUiState
import com.example.ui.components.formatDuration
import com.example.ui.components.motionStaggeredEntrance
import com.example.ui.components.premiumClickable
import com.example.ui.components.premiumFadeScaleTransform
import com.example.ui.components.rememberPremiumTick
import com.example.ui.theme.DesignStyle
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalIsleDesign
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Top-right action button shown on the Statistics screen ONLY while Discipline Mode is enabled.
 * Opens [DisciplineReportScreen].
 */
@Composable
fun DisciplineReportTopBarButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    val tick = rememberPremiumTick()

    val isMinimal = tokens.style == DesignStyle.MINIMAL
    val bgColor = if (isMinimal) cs.surfaceContainerHigh else cs.primaryContainer
    val fgColor = if (isMinimal) cs.onSurface else cs.onPrimaryContainer
    val border = if (isMinimal) BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.5f)) else null

    Surface(
        shape = CircleShape,
        color = bgColor,
        border = border,
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .premiumClickable(pressedScale = 0.90f) {
                tick()
                onClick()
            }
            .testTag("stats_discipline_report_button")
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Outlined.Shield,
                contentDescription = stringResource(R.string.discipline_report_open_cd),
                tint = fgColor,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

/**
 * Share-ready, real-time Discipline Report screen launched from the Statistics top bar
 * while Discipline Mode is active.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DisciplineReportScreen(
    disciplineState: DisciplineUiState,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val tick = rememberPremiumTick()
    val locale = LocalConfiguration.current.locales.get(0) ?: Locale.getDefault()

    var nowWallMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var isSharingReport by remember { mutableStateOf(false) }
    var screenEntered by remember { mutableStateOf(tokens.motion.reduceMotion) }

    // Immediately re-sync exact wall clock whenever the screen resumes from sleep/background.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                nowWallMs = System.currentTimeMillis()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Millisecond-aligned real-time 1-second ticker anchored strictly to disciplineStartedAtMs.
    LaunchedEffect(disciplineState.disciplineEnabled, disciplineState.disciplineStartedAtMs) {
        screenEntered = true
        while (true) {
            val now = System.currentTimeMillis()
            nowWallMs = now
            val anchor = disciplineState.disciplineStartedAtMs
            val nextStepDelayMs = if (anchor > 0L && now >= anchor) {
                1_000L - ((now - anchor) % 1_000L)
            } else {
                1_000L - (now % 1_000L)
            }
            delay(nextStepDelayMs.coerceIn(50L, 1_000L))
        }
    }

    val liveDotAlpha = if (!tokens.motion.reduceMotion) {
        val pulseTransition = rememberInfiniteTransition(label = "report_live_dot_pulse")
        pulseTransition.animateFloat(
            initialValue = 0.45f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200),
                repeatMode = RepeatMode.Reverse
            ),
            label = "report_live_dot_alpha"
        ).value
    } else {
        1f
    }

    val disciplineElapsedMs = if (disciplineState.disciplineStartedAtMs > 0L) {
        (nowWallMs - disciplineState.disciplineStartedAtMs).coerceAtLeast(0L)
    } else {
        0L
    }
    val obsessionElapsedMs = if (disciplineState.obsessionEnabled && disciplineState.obsessionStartedAtMs > 0L) {
        (nowWallMs - disciplineState.obsessionStartedAtMs).coerceAtLeast(0L)
    } else {
        0L
    }

    val dateTimeFormatter = remember(locale) {
        SimpleDateFormat("MMM d · h:mm a", locale)
    }
    val sortedSessions = remember(disciplineState.disciplineFocusSessions) {
        disciplineState.disciplineFocusSessions.sortedByDescending { it.endedAtMs }
    }
    val totalFocusSeconds = remember(sortedSessions) {
        sortedSessions.sumOf { it.durationSeconds.coerceAtLeast(0) }
    }

    val brandTitle = stringResource(R.string.app_name)
    val reportTitle = stringResource(R.string.discipline_report_title)
    val statusBadge = stringResource(R.string.discipline_status_active)
    val timeSpentLabel = stringResource(R.string.discipline_report_time_spent_label)
    val startedAtText = if (disciplineState.disciplineStartedAtMs > 0L) {
        stringResource(
            R.string.discipline_report_started_at,
            dateTimeFormatter.format(Date(disciplineState.disciplineStartedAtMs))
        )
    } else {
        null
    }
    val dailyUsageText = stringResource(
        R.string.discipline_daily_usage_progress,
        formatDuration(disciplineState.todayMinutes),
        formatDuration(disciplineState.dailyLimitMinutes)
    )
    val obsessionTitle = stringResource(R.string.obsession_mode_label)
    val obsessionStatusBadge = if (disciplineState.obsessionEnabled) {
        stringResource(R.string.discipline_report_obsession_on)
    } else {
        stringResource(R.string.discipline_report_obsession_off)
    }
    val obsessionDetailText = if (disciplineState.obsessionEnabled) {
        if (disciplineState.obsessionStartedAtMs > 0L) {
            DisciplinePolicy.formatDisciplineDuration(obsessionElapsedMs)
        } else {
            stringResource(R.string.discipline_report_obsession_on)
        }
    } else {
        stringResource(R.string.discipline_report_obsession_off_state)
    }
    val obsessionPills = if (disciplineState.obsessionEnabled) {
        listOf(
            stringResource(R.string.obsession_indicator_style_locked),
            stringResource(R.string.obsession_indicator_grayscale_active)
        )
    } else {
        emptyList()
    }
    val focusSectionTitle = stringResource(R.string.discipline_report_focus_section_title)
    val focusCountLabel = stringResource(R.string.discipline_report_focus_count_label)
    val focusTotalLabel = stringResource(R.string.discipline_report_focus_total_time_label)
    val defaultFocusName = stringResource(R.string.discipline_report_focus_default_name)
    val emptySessionsText = stringResource(R.string.discipline_report_focus_empty_title)
    val moreSessionsCount = (sortedSessions.size - 5).coerceAtLeast(0)
    val moreSessionsText = if (moreSessionsCount > 0) {
        stringResource(R.string.discipline_report_share_more_sessions, moreSessionsCount)
    } else {
        null
    }
    val shareFooterText = stringResource(
        R.string.discipline_report_share_footer,
        dateTimeFormatter.format(Date(nowWallMs))
    )
    val shareChooserTitle = stringResource(R.string.discipline_report_share_chooser)
    val shareErrorText = stringResource(R.string.discipline_report_share_error)

    val triggerShareReport: () -> Unit = {
        if (!isSharingReport) {
            tick()
            isSharingReport = true
            val snapshot = DisciplineReportShareSnapshot(
                brandTitle = brandTitle,
                reportTitle = reportTitle,
                statusBadge = statusBadge,
                timeSpentLabel = timeSpentLabel,
                durationFormatted = DisciplinePolicy.formatDisciplineDuration(disciplineElapsedMs),
                startedAtText = startedAtText,
                dailyUsageText = dailyUsageText,
                dailyUsagePercent = disciplineState.dailyUsagePercent.coerceAtMost(100),
                isDailyLimitEnforced = disciplineState.isDailyLimitEnforced,
                obsessionTitle = obsessionTitle,
                obsessionEnabled = disciplineState.obsessionEnabled,
                obsessionStatusBadge = obsessionStatusBadge,
                obsessionDetailText = obsessionDetailText,
                obsessionPills = obsessionPills,
                focusSectionTitle = focusSectionTitle,
                focusCountLabel = focusCountLabel,
                focusCountValue = sortedSessions.size.toString(),
                focusTotalLabel = focusTotalLabel,
                focusTotalValue = formatSessionDurationSeconds(totalFocusSeconds),
                sessions = sortedSessions.map { session ->
                    DisciplineReportShareSessionItem(
                        title = session.sessionName.ifBlank { defaultFocusName },
                        formattedTime = dateTimeFormatter.format(Date(session.endedAtMs)),
                        formattedDuration = formatSessionDurationSeconds(session.durationSeconds)
                    )
                },
                emptySessionsText = emptySessionsText,
                moreSessionsText = moreSessionsText,
                footerText = shareFooterText,
                palette = DisciplineReportSharePalette(
                    background = cs.background.toArgb(),
                    cardBackground = cs.surfaceContainer.toArgb(),
                    cardBorder = cs.outlineVariant.copy(alpha = 0.50f).toArgb(),
                    pillBackground = cs.surfaceContainerHigh.toArgb(),
                    primary = cs.primary.toArgb(),
                    primaryContainer = cs.primaryContainer.toArgb(),
                    onPrimaryContainer = cs.onPrimaryContainer.toArgb(),
                    error = cs.error.toArgb(),
                    onSurface = cs.onSurface.toArgb(),
                    onSurfaceVariant = cs.onSurfaceVariant.toArgb(),
                    trackColor = cs.surfaceContainerHigh.toArgb()
                )
            )
            coroutineScope.launch {
                val ok = runCatching {
                    DisciplineReportShareHelper.shareReport(
                        context = context,
                        snapshot = snapshot,
                        chooserTitle = shareChooserTitle
                    )
                }.getOrDefault(false)
                isSharingReport = false
                if (!ok) {
                    Toast.makeText(context, shareErrorText, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val isMinimal = tokens.style == DesignStyle.MINIMAL
    val isExpress = tokens.style == DesignStyle.EXPRESS
    val cardRadius = if (isExpress) 28.dp else 22.dp
    val tileRadius = if (isExpress) 24.dp else 20.dp
    val cardBorder = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = if (tokens.isDark) 0.34f else 0.55f))

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("discipline_report_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = tokens.screenGutter, vertical = 8.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Single clean top bar: Back on left, crisp title, ONE Share button on top-right
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = if (isExpress) tokens.smallTileShape else CircleShape,
                    color = if (isExpress) cs.surfaceContainer else Color.Transparent,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(if (isExpress) tokens.smallTileShape else CircleShape)
                        .premiumClickable(pressedScale = 0.88f) {
                            tick()
                            onBack()
                        }
                        .testTag("settings_subpage_back")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_navigate_back),
                            tint = cs.onBackground,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Text(
                    text = reportTitle,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontSize = 23.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.5).sp
                    ),
                    color = cs.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                // Single Share button inside the screen on the right top bar
                Surface(
                    shape = CircleShape,
                    color = if (isMinimal) cs.surfaceContainerHigh else cs.primaryContainer,
                    border = if (isMinimal) BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.55f)) else null,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 40.dp)
                        .clip(CircleShape)
                        .premiumClickable(pressedScale = 0.92f, onClick = triggerShareReport)
                        .testTag("discipline_report_share_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val shareContentColor = if (isMinimal) cs.onSurface else cs.onPrimaryContainer
                        AnimatedContent(
                            targetState = isSharingReport,
                            transitionSpec = {
                                premiumFadeScaleTransform(
                                    reduceMotion = tokens.motion.reduceMotion,
                                    motion = tokens.motion
                                )
                            },
                            label = "report_top_share_icon"
                        ) { sharing ->
                            if (sharing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = shareContentColor
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Share,
                                    contentDescription = stringResource(R.string.discipline_report_share_cd),
                                    tint = shareContentColor,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                        Text(
                            text = stringResource(R.string.discipline_report_share_label),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = shareContentColor
                        )
                    }
                }
            }

            // 1. Hero Timepiece Panel with atmospheric radial glow & exact live seconds counter
            val glowColor = cs.primary
            val ringStrokeColor = cs.primary.copy(alpha = if (tokens.isDark) 0.12f else 0.09f)
            Surface(
                shape = RoundedCornerShape(cardRadius),
                color = cs.surfaceContainerLow,
                border = cardBorder,
                modifier = Modifier
                    .fillMaxWidth()
                    .motionStaggeredEntrance(index = 0, visible = screenEntered)
                    .animateContentSize(animationSpec = tokens.motion.spatialSizeSpring)
                    .testTag("discipline_report_duration_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawBehind {
                            val glowOrigin = Offset(size.width * 0.90f, size.height * 0.12f)
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        glowColor.copy(alpha = if (tokens.isDark) 0.18f else 0.11f),
                                        glowColor.copy(alpha = 0.03f),
                                        Color.Transparent
                                    ),
                                    center = glowOrigin,
                                    radius = size.width * 0.72f
                                ),
                                center = glowOrigin,
                                radius = size.width * 0.72f
                            )
                            drawCircle(
                                color = ringStrokeColor,
                                radius = size.width * 0.24f,
                                center = glowOrigin,
                                style = Stroke(width = 1.2.dp.toPx())
                            )
                            drawCircle(
                                color = ringStrokeColor.copy(alpha = ringStrokeColor.alpha * 0.6f),
                                radius = size.width * 0.38f,
                                center = glowOrigin,
                                style = Stroke(width = 1.dp.toPx())
                            )
                        }
                        .padding(20.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = cs.primary.copy(alpha = if (tokens.isDark) 0.16f else 0.11f),
                            border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.28f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .graphicsLayer { alpha = liveDotAlpha }
                                        .clip(CircleShape)
                                        .background(cs.primary)
                                )
                                Text(
                                    text = stringResource(R.string.discipline_report_live_badge),
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    letterSpacing = 1.1.sp,
                                    color = cs.primary
                                )
                            }
                        }

                        if (startedAtText != null) {
                            Text(
                                text = startedAtText,
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 11.sp,
                                color = cs.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(22.dp))

                    Text(
                        text = timeSpentLabel.uppercase(),
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        letterSpacing = 1.2.sp,
                        color = cs.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = DisciplinePolicy.formatDisciplineDuration(disciplineElapsedMs),
                            style = MaterialTheme.typography.displayLarge.copy(
                                fontSize = 35.sp,
                                lineHeight = 40.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-1.0).sp,
                                fontFeatureSettings = "tnum"
                            ),
                            color = cs.onSurface,
                            maxLines = 2,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .testTag("discipline_report_duration_value")
                        )

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = cs.primary.copy(alpha = if (tokens.isDark) 0.16f else 0.11f),
                            border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.25f)),
                            modifier = Modifier.padding(bottom = 4.dp)
                        ) {
                            Text(
                                text = ":${DisciplinePolicy.formatSecondsRemainder(disciplineElapsedMs)}",
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = cs.primary,
                                modifier = Modifier
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                    .testTag("discipline_report_live_seconds")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.30f))
                    Spacer(modifier = Modifier.height(14.dp))

                    val usageColor = if (disciplineState.isDailyLimitEnforced) cs.error else cs.primary
                    val clampedPercent = disciplineState.dailyUsagePercent.coerceIn(0, 100)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.discipline_report_daily_budget_label),
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant
                            )
                            Text(
                                text = "${formatDuration(disciplineState.todayMinutes)} / ${formatDuration(disciplineState.dailyLimitMinutes)}",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = cs.onSurface
                            )
                        }

                        Text(
                            text = "$clampedPercent%",
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                            color = usageColor
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    val progress = if (disciplineState.dailyLimitMinutes > 0) {
                        (disciplineState.todayMinutes.toFloat() / disciplineState.dailyLimitMinutes.toFloat())
                            .coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    val animatedProgress by animateFloatAsState(
                        targetValue = if (screenEntered) progress else 0f,
                        animationSpec = tokens.motion.mediumFloatTween,
                        label = "discipline_report_daily_progress"
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(CircleShape)
                            .background(cs.surfaceContainerHighest)
                    ) {
                        if (animatedProgress > 0f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(fraction = animatedProgress.coerceIn(0.02f, 1f))
                                    .clip(CircleShape)
                                    .background(usageColor)
                            )
                        }
                    }
                }
            }

            // 2. Asymmetric 2-Column Bento Row: Focus Summary + Obsession Status
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max)
                    .motionStaggeredEntrance(index = 1, visible = screenEntered),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Left Bento Tile: Focus Metrics
                Surface(
                    shape = RoundedCornerShape(tileRadius),
                    color = cs.surfaceContainer,
                    border = cardBorder,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = focusCountLabel.uppercase(),
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.sp,
                                letterSpacing = 0.9.sp,
                                color = cs.onSurfaceVariant
                            )
                            Icon(
                                imageVector = Icons.Outlined.Timer,
                                contentDescription = null,
                                tint = cs.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = sortedSessions.size.toString(),
                            style = MaterialTheme.typography.displayMedium.copy(
                                fontSize = 34.sp,
                                lineHeight = 38.sp,
                                fontWeight = FontWeight.ExtraBold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = cs.onSurface,
                            modifier = Modifier.testTag("discipline_report_focus_count")
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = focusTotalLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant
                            )
                            Text(
                                text = formatSessionDurationSeconds(totalFocusSeconds),
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = cs.primary,
                                modifier = Modifier.testTag("discipline_report_focus_total_time")
                            )
                        }
                    }
                }

                // Right Bento Tile: Obsession Mode Status (clean, ZERO navigation guides)
                val obsessionActive = disciplineState.obsessionEnabled
                val obsessionContainerColor = if (obsessionActive) {
                    cs.primaryContainer.copy(alpha = if (tokens.isDark) 0.36f else 0.48f)
                } else {
                    cs.surfaceContainer
                }
                val obsessionBorderColor = if (obsessionActive) {
                    BorderStroke(1.dp, cs.primary.copy(alpha = 0.45f))
                } else {
                    cardBorder
                }

                Surface(
                    shape = RoundedCornerShape(tileRadius),
                    color = obsessionContainerColor,
                    border = obsessionBorderColor,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .testTag("discipline_report_obsession_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FilterBAndW,
                                contentDescription = null,
                                tint = if (obsessionActive) cs.primary else cs.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )

                            Surface(
                                shape = CircleShape,
                                color = if (obsessionActive) cs.primary else cs.surfaceContainerHigh,
                                modifier = Modifier.testTag("discipline_report_obsession_status")
                            ) {
                                Text(
                                    text = obsessionStatusBadge,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp,
                                    color = if (obsessionActive) cs.onPrimary else cs.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = obsessionTitle,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = cs.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            if (obsessionActive) {
                                val durationText = if (disciplineState.obsessionStartedAtMs > 0L) {
                                    "${DisciplinePolicy.formatDisciplineDuration(obsessionElapsedMs)} :${DisciplinePolicy.formatSecondsRemainder(obsessionElapsedMs)}"
                                } else {
                                    stringResource(R.string.discipline_report_obsession_on)
                                }
                                Text(
                                    text = durationText,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                    color = cs.primary
                                )
                            } else {
                                Text(
                                    text = stringResource(R.string.discipline_report_obsession_off_state),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant
                                )
                            }
                        }

                        if (obsessionActive && obsessionPills.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                obsessionPills.forEach { label ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = cs.surface.copy(alpha = 0.65f)
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            color = cs.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                        } else {
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }
                }
            }

            // 3. Editorial Focus Sessions Ledger
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .motionStaggeredEntrance(index = 2, visible = screenEntered)
                    .testTag("discipline_report_focus_sessions_section"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = focusSectionTitle,
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        letterSpacing = 1.2.sp,
                        color = cs.onSurfaceVariant
                    )
                    if (sortedSessions.isNotEmpty()) {
                        Text(
                            text = "${sortedSessions.size} · ${formatSessionDurationSeconds(totalFocusSeconds)}",
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            color = cs.onSurfaceVariant
                        )
                    }
                }

                if (sortedSessions.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(tileRadius),
                        color = cs.surfaceContainerLow,
                        border = cardBorder,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("discipline_report_focus_empty")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Timer,
                                contentDescription = null,
                                tint = cs.onSurfaceVariant.copy(alpha = 0.72f),
                                modifier = Modifier.size(19.dp)
                            )
                            Text(
                                text = emptySessionsText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(tileRadius),
                        color = cs.surfaceContainer,
                        border = cardBorder,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            sortedSessions.forEachIndexed { idx, session ->
                                if (idx > 0) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                        thickness = 0.5.dp,
                                        color = cs.outlineVariant.copy(alpha = 0.4f)
                                    )
                                }
                                DisciplineFocusSessionRow(
                                    session = session,
                                    formattedTime = dateTimeFormatter.format(Date(session.endedAtMs))
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun DisciplineFocusSessionRow(
    session: DisciplineFocusSessionRecord,
    formattedTime: String
) {
    val cs = MaterialTheme.colorScheme
    val title = session.sessionName.ifBlank {
        stringResource(R.string.discipline_report_focus_default_name)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag("discipline_report_focus_session_${session.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(26.dp)
                .clip(CircleShape)
                .background(cs.primary)
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = cs.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = formattedTime,
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 11.sp,
                color = cs.onSurfaceVariant
            )
        }

        Surface(
            shape = RoundedCornerShape(10.dp),
            color = cs.surfaceContainerHigh
        ) {
            Text(
                text = formatSessionDurationSeconds(session.durationSeconds),
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = cs.onSurface,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }
    }
}

private fun formatSessionDurationSeconds(totalSeconds: Int): String {
    val safeSec = totalSeconds.coerceAtLeast(0)
    if (safeSec == 0) return "0m"
    val totalMinutes = safeSec / 60
    if (totalMinutes == 0) return "${safeSec}s"
    val hours = totalMinutes / 60
    val mins = totalMinutes % 60
    return when {
        hours > 0 && mins > 0 -> "${hours}h ${mins}m"
        hours > 0 -> "${hours}h"
        else -> "${mins}m"
    }
}
