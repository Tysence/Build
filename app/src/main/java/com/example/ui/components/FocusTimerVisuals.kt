package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.FocusBackgroundPreset
import com.example.domain.FocusSessionPolicy
import com.example.domain.FocusTimerStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal enum class FocusOptionsTab { BACKGROUND, TIMER_STYLE }

/**
 * Loads a locally imported custom background image from app-private storage off the main thread.
 */
@Composable
internal fun rememberFocusCustomImageBitmap(path: String): ImageBitmap? {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = path) {
        value = if (path.isBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    val file = File(path)
                    if (!file.exists() || !file.isFile) return@runCatching null
                    BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
                }.getOrNull()
            }
        }
    }
    return bitmap
}

/**
 * Renders the full-bleed Focus Time background layer: solid theme color for [FocusBackgroundPreset.DEFAULT],
 * or bundled / user-picked artwork with a soft vignette scrim for photo backgrounds.
 */
@Composable
internal fun FocusBackgroundLayer(
    preset: FocusBackgroundPreset,
    customPath: String,
    defaultBgColor: Color,
    modifier: Modifier = Modifier
) {
    val customBitmap = rememberFocusCustomImageBitmap(customPath)
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(defaultBgColor)
    ) {
        val showPhoto = when (preset) {
            FocusBackgroundPreset.DEFAULT -> false
            FocusBackgroundPreset.NIGHT_CITY -> {
                Image(
                    painter = painterResource(id = R.drawable.focus_bg_night_city),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                true
            }
            FocusBackgroundPreset.FOREST_CABIN -> {
                Image(
                    painter = painterResource(id = R.drawable.focus_bg_forest_cabin),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                true
            }
            FocusBackgroundPreset.CUSTOM -> {
                if (customBitmap != null) {
                    Image(
                        bitmap = customBitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    true
                } else {
                    false
                }
            }
        }

        if (showPhoto) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Black.copy(alpha = 0.42f),
                                0.35f to Color.Black.copy(alpha = 0.16f),
                                0.72f to Color.Black.copy(alpha = 0.22f),
                                1.0f to Color.Black.copy(alpha = 0.54f)
                            )
                        )
                    )
            )
        }
    }
}

/**
 * Renders the Focus Time centerpiece in the active [FocusTimerStyle], seamlessly switching
 * between the default opaque presentation and a transparent frosted style when a photo
 * background is active.
 */
@Composable
internal fun FocusTimerDisplay(
    timerStyle: FocusTimerStyle,
    sweepFraction: Float,
    formattedTime: String,
    subtitle: String,
    subtitleIsHighlight: Boolean,
    isFlowtimeIdle: Boolean,
    interactive: Boolean,
    isTransparent: Boolean,
    primaryColor: Color,
    trackColor: Color,
    tickColor: Color,
    centerBgColor: Color,
    onDragMinutesChanged: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        val dialSize = (maxWidth * 0.74f).coerceIn(220.dp, 286.dp)
        val displayText = if (isFlowtimeIdle) "∞" else formattedTime

        when (timerStyle) {
            FocusTimerStyle.CIRCLE -> {
                FocusCircularDial(
                    sweepFraction = sweepFraction,
                    formattedTime = displayText,
                    subtitle = subtitle,
                    subtitleIsHighlight = subtitleIsHighlight,
                    isFlowtimeIdle = isFlowtimeIdle,
                    interactive = interactive && !isFlowtimeIdle,
                    isTransparent = isTransparent,
                    primaryColor = primaryColor,
                    trackColor = trackColor,
                    tickColor = tickColor,
                    centerBgColor = centerBgColor,
                    onDragMinutesChanged = onDragMinutesChanged,
                    modifier = Modifier.size(dialSize)
                )
            }
            FocusTimerStyle.FLIP -> {
                FocusFlipTimer(
                    formattedTime = displayText,
                    subtitle = subtitle,
                    subtitleIsHighlight = subtitleIsHighlight,
                    isFlowtimeIdle = isFlowtimeIdle,
                    isTransparent = isTransparent,
                    primaryColor = primaryColor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(dialSize * 0.86f)
                )
            }
            FocusTimerStyle.DOTS -> {
                FocusDotMatrixTimer(
                    formattedTime = displayText,
                    subtitle = subtitle,
                    subtitleIsHighlight = subtitleIsHighlight,
                    isTransparent = isTransparent,
                    primaryColor = primaryColor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(dialSize * 0.86f)
                )
            }
            FocusTimerStyle.SIMPLE -> {
                FocusSimpleTimer(
                    formattedTime = displayText,
                    subtitle = subtitle,
                    subtitleIsHighlight = subtitleIsHighlight,
                    isFlowtimeIdle = isFlowtimeIdle,
                    isTransparent = isTransparent,
                    primaryColor = primaryColor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(dialSize * 0.86f)
                )
            }
        }
    }
}

@Composable
private fun FocusCircularDial(
    sweepFraction: Float,
    formattedTime: String,
    subtitle: String,
    subtitleIsHighlight: Boolean,
    isFlowtimeIdle: Boolean,
    interactive: Boolean,
    isTransparent: Boolean,
    primaryColor: Color,
    trackColor: Color,
    tickColor: Color,
    centerBgColor: Color,
    onDragMinutesChanged: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val hasHours = formattedTime.count { it == ':' } >= 2

    fun offsetToSnappedMinutes(pos: Offset, size: Size): Int {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val angleRad = atan2((pos.y - cy).toDouble(), (pos.x - cx).toDouble())
        var deg = Math.toDegrees(angleRad) + 90.0
        if (deg < 0.0) deg += 360.0
        val rawMinutes = ((deg / 360.0) * 60.0).roundToInt()
        val snapped = ((rawMinutes + 2) / 5) * 5
        return snapped.coerceIn(5, 60)
    }

    val gestureModifier = if (interactive) {
        Modifier
            .pointerInput(Unit) {
                detectTapGestures { pos ->
                    onDragMinutesChanged(
                        offsetToSnappedMinutes(pos, Size(size.width.toFloat(), size.height.toFloat()))
                    )
                }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    onDragMinutesChanged(
                        offsetToSnappedMinutes(
                            change.position,
                            Size(size.width.toFloat(), size.height.toFloat())
                        )
                    )
                }
            }
    } else {
        Modifier
    }

    val effectiveTrack = if (isTransparent) Color.White.copy(alpha = 0.14f) else trackColor
    val effectiveTicks = if (isTransparent) Color.White.copy(alpha = 0.22f) else tickColor
    val effectiveArc = if (isTransparent) Color.White.copy(alpha = 0.44f) else primaryColor
    val effectiveDigitsColor = if (isTransparent) Color.White.copy(alpha = 0.62f) else cs.onSurface
    val effectiveSubtitleColor = when {
        isTransparent && subtitleIsHighlight -> Color.White.copy(alpha = 0.78f)
        isTransparent -> Color.White.copy(alpha = 0.48f)
        subtitleIsHighlight -> primaryColor
        else -> cs.onSurfaceVariant
    }

    val tokens = com.example.ui.theme.LocalIsleDesign.current
    val isLifecycleResumed = com.example.ui.theme.rememberIsLifecycleResumed()
    val flowOrbitDeg = if (isFlowtimeIdle && isLifecycleResumed && !tokens.reduceMotion) {
        val infiniteTransition = rememberInfiniteTransition(label = "flowtime_orbit")
        val deg by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 6_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "flowtime_orbit_deg"
        )
        deg
    } else {
        0f
    }

    Box(
        modifier = modifier.then(gestureModifier),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = if (isTransparent) 13.dp.toPx() else 15.dp.toPx()
            val inset = strokePx / 2f + 10.dp.toPx()
            val arcDiameter = (size.minDimension - inset * 2f).coerceAtLeast(1f)
            val topLeft = Offset((size.width - arcDiameter) / 2f, (size.height - arcDiameter) / 2f)
            val arcSize = Size(arcDiameter, arcDiameter)
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = arcDiameter / 2f

            // Inner dark face only on solid default background; completely clear on photo background
            if (!isTransparent) {
                drawCircle(
                    color = trackColor.copy(alpha = 0.42f),
                    radius = radius - strokePx * 0.45f,
                    center = center
                )
            }

            // Full background ring track
            drawArc(
                color = effectiveTrack,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )

            // 36 radial tick marks inside the ring (major ticks every 90°)
            val tickOuterR = radius - strokePx * 0.95f
            for (i in 0 until 36) {
                val angleRad = ((i * 10.0) - 90.0) * PI / 180.0
                val isMajor = i % 9 == 0
                val tickLen = if (isMajor) 10.dp.toPx() else 5.dp.toPx()
                val tickStroke = if (isMajor) 2.2.dp.toPx() else 1.4.dp.toPx()
                val innerR = tickOuterR - tickLen
                val start = Offset(
                    x = center.x + (cos(angleRad) * innerR).toFloat(),
                    y = center.y + (sin(angleRad) * innerR).toFloat()
                )
                val end = Offset(
                    x = center.x + (cos(angleRad) * tickOuterR).toFloat(),
                    y = center.y + (sin(angleRad) * tickOuterR).toFloat()
                )
                drawLine(
                    color = if (isMajor) effectiveTicks.copy(alpha = if (isTransparent) 0.24f else 0.85f)
                    else effectiveTicks.copy(alpha = if (isTransparent) 0.14f else 0.55f),
                    start = start,
                    end = end,
                    strokeWidth = tickStroke,
                    cap = StrokeCap.Round
                )
            }

            // Flowtime idle decorative soft gradient sweep + clockwise orbiting green dot at stable speed
            if (isFlowtimeIdle) {
                val flowBrush = Brush.sweepGradient(
                    0.0f to effectiveArc.copy(alpha = if (isTransparent) 0.16f else 0.22f),
                    0.38f to effectiveArc.copy(alpha = if (isTransparent) 0.12f else 0.16f),
                    0.62f to effectiveArc.copy(alpha = if (isTransparent) 0.34f else 0.56f),
                    0.75f to effectiveArc.copy(alpha = if (isTransparent) 0.52f else 0.92f),
                    0.76f to effectiveArc.copy(alpha = if (isTransparent) 0.18f else 0.24f),
                    1.0f to effectiveArc.copy(alpha = if (isTransparent) 0.16f else 0.22f),
                    center = center
                )
                withTransform({
                    rotate(degrees = flowOrbitDeg, pivot = center)
                }) {
                    drawArc(
                        brush = flowBrush,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                    )
                }
                val dotRad = ((flowOrbitDeg - 90.0) * PI / 180.0)
                val dotCenter = Offset(
                    x = center.x + (cos(dotRad) * radius).toFloat(),
                    y = center.y + (sin(dotRad) * radius).toFloat()
                )
                drawCircle(
                    color = effectiveArc.copy(alpha = 0.30f),
                    radius = strokePx * 1.1f,
                    center = dotCenter
                )
                drawCircle(
                    color = effectiveArc,
                    radius = strokePx * 0.65f,
                    center = dotCenter
                )
            } else {
                val sweepDeg = (sweepFraction * 360f).coerceIn(0f, 360f)
                if (sweepDeg > 0.5f) {
                    drawArc(
                        color = effectiveArc,
                        startAngle = -90f,
                        sweepAngle = sweepDeg,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                    )

                    val tipRad = ((sweepDeg - 90f) * PI / 180.0)
                    val tipCenter = Offset(
                        x = center.x + (cos(tipRad) * radius).toFloat(),
                        y = center.y + (sin(tipRad) * radius).toFloat()
                    )
                    drawCircle(
                        color = effectiveArc.copy(alpha = if (isTransparent) 0.22f else 0.28f),
                        radius = strokePx * 1.15f,
                        center = tipCenter
                    )
                    drawCircle(
                        color = effectiveArc,
                        radius = strokePx * 0.72f,
                        center = tipCenter
                    )
                    if (!isTransparent) {
                        drawCircle(
                            color = centerBgColor,
                            radius = strokePx * 0.32f,
                            center = tipCenter
                        )
                    }
                }
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = if (formattedTime.length >= 8) 26.dp else 36.dp)
        ) {
            Text(
                text = formattedTime,
                style = MaterialTheme.typography.displayLarge.copy(
                    fontSize = when {
                        isFlowtimeIdle -> 68.sp
                        hasHours && formattedTime.length >= 8 -> 32.sp
                        hasHours -> 38.sp
                        else -> 52.sp
                    },
                    fontWeight = if (isFlowtimeIdle) FontWeight.Medium else FontWeight.ExtraBold,
                    letterSpacing = (-1).sp,
                    fontFeatureSettings = "tnum"
                ),
                color = effectiveDigitsColor,
                maxLines = 1,
                modifier = Modifier.testTag("focus_dial_time")
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.SemiBold
                ),
                color = effectiveSubtitleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("focus_dial_subtitle")
            )
        }
    }
}

private val SplitFlapEasing = CubicBezierEasing(0.24f, 0.84f, 0.36f, 1.0f)

private fun createSplitFlapShape(isTop: Boolean, cornerRadiusPx: Float): Shape = GenericShape { size, _ ->
    val full = Path().apply {
        addRoundRect(
            RoundRect(
                left = 0f,
                top = 0f,
                right = size.width,
                bottom = size.height,
                cornerRadius = CornerRadius(cornerRadiusPx, cornerRadiusPx)
            )
        )
    }
    val half = Path().apply {
        addRect(
            Rect(
                left = 0f,
                top = if (isTop) 0f else size.height / 2f,
                right = size.width,
                bottom = if (isTop) size.height / 2f else size.height
            )
        )
    }
    op(full, half, PathOperation.Intersect)
}

@Composable
private fun FocusFlipTimer(
    formattedTime: String,
    subtitle: String,
    subtitleIsHighlight: Boolean,
    isFlowtimeIdle: Boolean,
    isTransparent: Boolean,
    primaryColor: Color,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val tokens = com.example.ui.theme.LocalIsleDesign.current
    val density = LocalDensity.current
    val segments = remember(formattedTime, isFlowtimeIdle) {
        if (isFlowtimeIdle) listOf("∞") else formattedTime.split(":")
    }
    val tileBg = if (isTransparent) Color.Black.copy(alpha = 0.26f) else cs.surfaceContainerHigh
    val tileBorder = if (isTransparent) Color.White.copy(alpha = 0.16f) else cs.outlineVariant.copy(alpha = 0.45f)
    val digitColor = if (isTransparent) Color.White.copy(alpha = 0.68f) else cs.onSurface
    val hingeColor = if (isTransparent) Color.Black.copy(alpha = 0.36f) else cs.background.copy(alpha = 0.82f)
    val subtitleColor = when {
        isTransparent && subtitleIsHighlight -> Color.White.copy(alpha = 0.78f)
        isTransparent -> Color.White.copy(alpha = 0.48f)
        subtitleIsHighlight -> primaryColor
        else -> cs.onSurfaceVariant
    }

    val tileWidth = when {
        isFlowtimeIdle -> 148.dp
        segments.size >= 3 -> 86.dp
        else -> 114.dp
    }
    val tileHeight = if (segments.size >= 3) 108.dp else 128.dp
    val fontSize = when {
        isFlowtimeIdle -> 68.sp
        segments.size >= 3 -> 42.sp
        else -> 58.sp
    }
    val digitStyle = MaterialTheme.typography.displayLarge.copy(
        fontSize = fontSize,
        fontWeight = FontWeight.Bold,
        fontFeatureSettings = "tnum"
    )
    val cornerRadius = 20.dp
    val cornerRadiusPx = with(density) { cornerRadius.toPx() }
    val topHalfShape = remember(cornerRadiusPx) {
        createSplitFlapShape(isTop = true, cornerRadiusPx = cornerRadiusPx)
    }
    val bottomHalfShape = remember(cornerRadiusPx) {
        createSplitFlapShape(isTop = false, cornerRadiusPx = cornerRadiusPx)
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.testTag("focus_dial_time")
        ) {
            segments.forEachIndexed { index, part ->
                val unitKey = if (isFlowtimeIdle) -1 else segments.size - 1 - index
                val paddedPart = part.padStart(if (isFlowtimeIdle) 1 else 2, '0')
                key(unitKey) {
                    FlipDigitTile(
                        targetText = paddedPart,
                        tileWidth = tileWidth,
                        tileHeight = tileHeight,
                        cornerRadius = cornerRadius,
                        topHalfShape = topHalfShape,
                        bottomHalfShape = bottomHalfShape,
                        tileBg = tileBg,
                        tileBorder = tileBorder,
                        digitColor = digitColor,
                        digitStyle = digitStyle,
                        hingeColor = hingeColor,
                        reduceMotion = tokens.reduceMotion
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = subtitleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("focus_dial_subtitle")
        )
    }
}

@Composable
private fun FlipDigitTile(
    targetText: String,
    tileWidth: Dp,
    tileHeight: Dp,
    cornerRadius: Dp,
    topHalfShape: Shape,
    bottomHalfShape: Shape,
    tileBg: Color,
    tileBorder: Color,
    digitColor: Color,
    digitStyle: TextStyle,
    hingeColor: Color,
    reduceMotion: Boolean
) {
    var fromText by remember { mutableStateOf(targetText) }
    var toText by remember { mutableStateOf(targetText) }
    val flipProgress = remember { Animatable(1f) }

    LaunchedEffect(targetText, reduceMotion) {
        if (targetText == toText) return@LaunchedEffect
        if (reduceMotion) {
            fromText = targetText
            toText = targetText
            flipProgress.snapTo(1f)
            return@LaunchedEffect
        }
        fromText = toText
        toText = targetText
        flipProgress.snapTo(0f)
        flipProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = 420,
                easing = SplitFlapEasing
            )
        )
        fromText = toText
    }

    val p = flipProgress.value.coerceIn(0f, 1f)
    val isFlipping = fromText != toText && p < 1f
    val cardShape = RoundedCornerShape(cornerRadius)

    Box(
        modifier = Modifier
            .size(width = tileWidth, height = tileHeight)
            .semantics(mergeDescendants = false) {
                text = AnnotatedString(targetText)
            },
        contentAlignment = Alignment.Center
    ) {
        if (!isFlipping) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(cardShape)
                    .background(tileBg)
                    .border(1.dp, tileBorder, cardShape)
                    .clearAndSetSemantics {},
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = toText,
                    style = digitStyle,
                    color = digitColor,
                    maxLines = 1
                )
            }
        } else if (p <= 0.5f) {
            val angleDeg = -180f * p
            val cosProj = cos(angleDeg * PI / 180.0).toFloat().coerceIn(0f, 1f)
            val revealBottomFraction = 0.5f * (1f - cosProj)
            val castShadeAlpha = (1f - p * 2f) * 0.18f
            val flapShadeAlpha = (p * 2f) * 0.28f

            // Revealed upper strip of new digit behind falling flap
            FlipHalfFace(
                digit = toText,
                digitColor = digitColor,
                digitStyle = digitStyle,
                halfBg = tileBg,
                shadeAlpha = castShadeAlpha,
                halfShape = topHalfShape,
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        clipRect(bottom = size.height * revealBottomFraction) {
                            this@drawWithContent.drawContent()
                        }
                    }
            )

            // Stationary lower half of old digit
            FlipHalfFace(
                digit = fromText,
                digitColor = digitColor,
                digitStyle = digitStyle,
                halfBg = tileBg,
                shadeAlpha = 0f,
                halfShape = bottomHalfShape,
                modifier = Modifier.fillMaxSize()
            )

            // Falling top flap of old digit folding toward the hinge
            FlipHalfFace(
                digit = fromText,
                digitColor = digitColor,
                digitStyle = digitStyle,
                halfBg = tileBg,
                shadeAlpha = flapShadeAlpha,
                halfShape = topHalfShape,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        cameraDistance = 14f * density
                        transformOrigin = TransformOrigin(0.5f, 0.5f)
                        rotationX = angleDeg
                    }
            )

            // Outer frame border stays crisp during 3D flap motion
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(1.dp, tileBorder, cardShape)
                    .clearAndSetSemantics {}
            )
        } else {
            val angleDeg = 180f * (1f - p)
            val cosProj = cos(angleDeg * PI / 180.0).toFloat().coerceIn(0f, 1f)
            val revealTopFraction = 0.5f * (1f + cosProj)
            val flapShadeAlpha = ((1f - p) * 2f) * 0.24f

            // Stationary upper half of new digit
            FlipHalfFace(
                digit = toText,
                digitColor = digitColor,
                digitStyle = digitStyle,
                halfBg = tileBg,
                shadeAlpha = 0f,
                halfShape = topHalfShape,
                modifier = Modifier.fillMaxSize()
            )

            // Remaining uncovered lower strip of old digit below unfolding flap
            FlipHalfFace(
                digit = fromText,
                digitColor = digitColor,
                digitStyle = digitStyle,
                halfBg = tileBg,
                shadeAlpha = 0f,
                halfShape = bottomHalfShape,
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        clipRect(top = size.height * revealTopFraction) {
                            this@drawWithContent.drawContent()
                        }
                    }
            )

            // Unfolding bottom flap of new digit landing onto the lower card
            FlipHalfFace(
                digit = toText,
                digitColor = digitColor,
                digitStyle = digitStyle,
                halfBg = tileBg,
                shadeAlpha = flapShadeAlpha,
                halfShape = bottomHalfShape,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        cameraDistance = 14f * density
                        transformOrigin = TransformOrigin(0.5f, 0.5f)
                        rotationX = angleDeg
                    }
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(1.dp, tileBorder, cardShape)
                    .clearAndSetSemantics {}
            )
        }

        // Center split-flap hinge line
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(hingeColor)
                .clearAndSetSemantics {}
        )
    }
}

@Composable
private fun FlipHalfFace(
    digit: String,
    digitColor: Color,
    digitStyle: TextStyle,
    halfBg: Color,
    shadeAlpha: Float,
    halfShape: Shape,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(halfShape)
            .background(halfBg)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = digit,
            style = digitStyle,
            color = digitColor,
            maxLines = 1
        )
        if (shadeAlpha > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = shadeAlpha))
            )
        }
    }
}

@Composable
private fun FocusDotMatrixTimer(
    formattedTime: String,
    subtitle: String,
    subtitleIsHighlight: Boolean,
    isTransparent: Boolean,
    primaryColor: Color,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val dotColor = if (isTransparent) Color.White.copy(alpha = 0.64f) else cs.onSurface
    val ghostDotColor = if (isTransparent) Color.White.copy(alpha = 0.08f) else cs.onSurface.copy(alpha = 0.08f)
    val subtitleColor = when {
        isTransparent && subtitleIsHighlight -> Color.White.copy(alpha = 0.78f)
        isTransparent -> Color.White.copy(alpha = 0.48f)
        subtitleIsHighlight -> primaryColor
        else -> cs.onSurfaceVariant
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        DotMatrixClockCanvas(
            text = formattedTime,
            dotColor = dotColor,
            ghostDotColor = ghostDotColor,
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .height(92.dp)
                .testTag("focus_dial_time")
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = subtitleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("focus_dial_subtitle")
        )
    }
}

@Composable
private fun FocusSimpleTimer(
    formattedTime: String,
    subtitle: String,
    subtitleIsHighlight: Boolean,
    isFlowtimeIdle: Boolean,
    isTransparent: Boolean,
    primaryColor: Color,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val hasHours = formattedTime.count { it == ':' } >= 2
    val digitColor = if (isTransparent) Color.White.copy(alpha = 0.66f) else cs.onSurface
    val subtitleColor = when {
        isTransparent && subtitleIsHighlight -> Color.White.copy(alpha = 0.78f)
        isTransparent -> Color.White.copy(alpha = 0.48f)
        subtitleIsHighlight -> primaryColor
        else -> cs.onSurfaceVariant
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = formattedTime,
            style = MaterialTheme.typography.displayLarge.copy(
                fontSize = when {
                    isFlowtimeIdle -> 88.sp
                    hasHours && formattedTime.length >= 8 -> 48.sp
                    hasHours -> 56.sp
                    else -> 76.sp
                },
                fontWeight = FontWeight.Light,
                letterSpacing = (-1.5).sp,
                fontFeatureSettings = "tnum"
            ),
            color = digitColor,
            maxLines = 1,
            modifier = Modifier.testTag("focus_dial_time")
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = subtitleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("focus_dial_subtitle")
        )
    }
}

/**
 * Draws crisp 5x7 dot-matrix glyphs for digits 0-9, ':', and '∞'.
 */
@Composable
internal fun DotMatrixClockCanvas(
    text: String,
    dotColor: Color,
    ghostDotColor: Color = Color.Transparent,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val glyphs = text.map { ch -> DOT_GLYPHS[ch] ?: DOT_GLYPHS['0']!! }
        val totalCols = glyphs.sumOf { it.first().size } + (glyphs.size - 1).coerceAtLeast(0) * 1
        val totalRows = 7
        if (totalCols <= 0) return@Canvas

        val cellW = size.width / totalCols.toFloat()
        val cellH = size.height / totalRows.toFloat()
        val pitch = minOf(cellW, cellH)
        val dotRadius = pitch * 0.34f
        val contentW = totalCols * pitch
        val contentH = totalRows * pitch
        val startX = (size.width - contentW) / 2f
        val startY = (size.height - contentH) / 2f

        var colCursor = 0
        glyphs.forEachIndexed { glyphIdx, grid ->
            val cols = grid.first().size
            for (r in 0 until totalRows) {
                val row = grid[r]
                for (c in 0 until cols) {
                    val on = row[c] == 1
                    val cx = startX + (colCursor + c + 0.5f) * pitch
                    val cy = startY + (r + 0.5f) * pitch
                    if (on) {
                        drawCircle(color = dotColor, radius = dotRadius, center = Offset(cx, cy))
                    } else if (ghostDotColor.alpha > 0f) {
                        drawCircle(color = ghostDotColor, radius = dotRadius * 0.72f, center = Offset(cx, cy))
                    }
                }
            }
            colCursor += cols
            if (glyphIdx < glyphs.lastIndex) {
                colCursor += 1
            }
        }
    }
}

private val DOT_GLYPHS: Map<Char, Array<IntArray>> = mapOf(
    '0' to arrayOf(
        intArrayOf(0, 1, 1, 1, 0),
        intArrayOf(1, 0, 0, 0, 1),
        intArrayOf(1, 0, 0, 1, 1),
        intArrayOf(1, 0, 1, 0, 1),
        intArrayOf(1, 1, 0, 0, 1),
        intArrayOf(1, 0, 0, 0, 1),
        intArrayOf(0, 1, 1, 1, 0)
    ),
    '1' to arrayOf(
        intArrayOf(0, 0, 1, 0, 0),
        intArrayOf(0, 1, 1, 0, 0),
        intArrayOf(0, 0, 1, 0, 0),
        intArrayOf(0, 0, 1, 0, 0),
        intArrayOf(0, 0, 1, 0, 0),
        intArrayOf(0, 0, 1, 0, 0),
        intArrayOf(0, 1, 1, 1, 0)
    ),
    '2' to arrayOf(
        intArrayOf(0, 1, 1, 1, 0),
        intArrayOf(1, 0, 0, 0, 1),
        intArrayOf(0, 0, 0, 0, 1),
        intArrayOf(0, 0, 1, 1, 0),
        intArrayOf(0, 1, 0, 0, 0),
        intArrayOf(1, 0, 0, 0, 0),
        intArrayOf(1, 1, 1, 1, 1)
    ),
    '3' to arrayOf(
        intArrayOf(0, 1, 1, 1, 0),
        intArrayOf(1, 0, 0, 0, 1),
        intArrayOf(0, 0, 0, 0, 1),
        intArrayOf(0, 0, 1, 1, 0),
        intArrayOf(0, 0, 0, 0, 1),
        intArrayOf(1, 0, 0, 0, 1),
        intArrayOf(0, 1, 1, 1, 0)
    ),
    '4' to arrayOf(
        intArrayOf(0, 0, 0, 1, 0),
        intArrayOf(0, 0, 1, 1, 0),
        intArrayOf(0, 1, 0, 1, 0),
        intArrayOf(1, 0, 0, 1, 0),
        intArrayOf(1, 1, 1, 1, 1),
        intArrayOf(0, 0, 0, 1, 0),
        intArrayOf(0, 0, 0, 1, 0)
    ),
    '5' to arrayOf(
        intArrayOf(1, 1, 1, 1, 1),
        intArrayOf(1, 0, 0, 0, 0),
        intArrayOf(1, 1, 1, 1, 0),
        intArrayOf(0, 0, 0, 0, 1),
        intArrayOf(0, 0, 0, 0, 1),
        intArrayOf(1, 0, 0, 0, 1),
        intArrayOf(0, 1, 1, 1, 0)
    ),
    '6' to arrayOf(
        intArrayOf(0, 1, 1, 1, 0),
        intArrayOf(1, 0, 0, 0, 0),
        intArrayOf(1, 1, 1, 1, 0),
        intArrayOf(1, 0, 0, 0, 1),
        intArrayOf(1, 0, 0, 0, 1),
        intArrayOf(1, 0, 0, 0, 1),
        intArrayOf(0, 1, 1, 1, 0)
    ),
    '7' to arrayOf(
        intArrayOf(1, 1, 1, 1, 1),
        intArrayOf(0, 0, 0, 0, 1),
        intArrayOf(0, 0, 0, 1, 0),
        intArrayOf(0, 0, 1, 0, 0),
        intArrayOf(0, 1, 0, 0, 0),
        intArrayOf(0, 1, 0, 0, 0),
        intArrayOf(0, 1, 0, 0, 0)
    ),
    '8' to arrayOf(
        intArrayOf(0, 1, 1, 1, 0),
        intArrayOf(1, 0, 0, 0, 1),
        intArrayOf(1, 0, 0, 0, 1),
        intArrayOf(0, 1, 1, 1, 0),
        intArrayOf(1, 0, 0, 0, 1),
        intArrayOf(1, 0, 0, 0, 1),
        intArrayOf(0, 1, 1, 1, 0)
    ),
    '9' to arrayOf(
        intArrayOf(0, 1, 1, 1, 0),
        intArrayOf(1, 0, 0, 0, 1),
        intArrayOf(1, 0, 0, 0, 1),
        intArrayOf(0, 1, 1, 1, 1),
        intArrayOf(0, 0, 0, 0, 1),
        intArrayOf(0, 0, 0, 1, 0),
        intArrayOf(0, 1, 1, 0, 0)
    ),
    ':' to arrayOf(
        intArrayOf(0, 0),
        intArrayOf(0, 0),
        intArrayOf(1, 0),
        intArrayOf(0, 0),
        intArrayOf(1, 0),
        intArrayOf(0, 0),
        intArrayOf(0, 0)
    ),
    '∞' to arrayOf(
        intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0),
        intArrayOf(0, 1, 1, 0, 0, 0, 1, 1, 0),
        intArrayOf(1, 0, 0, 1, 0, 1, 0, 0, 1),
        intArrayOf(1, 0, 0, 0, 1, 0, 0, 0, 1),
        intArrayOf(1, 0, 0, 1, 0, 1, 0, 0, 1),
        intArrayOf(0, 1, 1, 0, 0, 0, 1, 1, 0),
        intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0)
    )
)

/**
 * In-Dialog bottom sheet for Focus Time customization: Background & Timer style.
 * Matches the provided reference screens with live preview visible behind the sheet.
 */
@Composable
internal fun FocusOptionsBottomSheet(
    visible: Boolean,
    activeTab: FocusOptionsTab,
    onSelectTab: (FocusOptionsTab) -> Unit,
    selectedBackground: FocusBackgroundPreset,
    customBackgroundPath: String,
    selectedTimerStyle: FocusTimerStyle,
    defaultBgPreviewColor: Color,
    onSelectBackground: (FocusBackgroundPreset) -> Unit,
    onPickCustomBackground: () -> Unit,
    onSelectTimerStyle: (FocusTimerStyle) -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val sheetBg = Color(0xFF171819)
    val tileSurface = Color(0xFF0E0F10)

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val sheetBottomClearance = (maxHeight * 0.08f).coerceIn(52.dp, 88.dp)
        val sheetMaxHeight = maxHeight * 0.86f

        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.36f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            )
        }

        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Surface(
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = sheetBg,
                tonalElevation = 0.dp,
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .heightIn(max = sheetMaxHeight)
                    .testTag("focus_options_sheet")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(
                            start = 20.dp,
                            end = 20.dp,
                            top = 12.dp,
                            bottom = sheetBottomClearance
                        ),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    // Drag handle
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .size(width = 40.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.32f))
                    )

                    // Top segmented switcher: Background | Timer style
                    Surface(
                        shape = CircleShape,
                        color = Color(0xFF232527),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf(
                                FocusOptionsTab.BACKGROUND to Pair(
                                    stringResource(R.string.focus_options_background),
                                    "focus_options_tab_background"
                                ),
                                FocusOptionsTab.TIMER_STYLE to Pair(
                                    stringResource(R.string.focus_options_timer_style),
                                    "focus_options_tab_style"
                                )
                            ).forEach { (tab, meta) ->
                                val selected = activeTab == tab
                                Surface(
                                    onClick = { onSelectTab(tab) },
                                    shape = CircleShape,
                                    color = if (selected) cs.primary else Color.Transparent,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(42.dp)
                                        .testTag(meta.second)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = meta.first,
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = if (selected) cs.onPrimary else Color.White.copy(alpha = 0.72f),
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }

                    when (activeTab) {
                        FocusOptionsTab.BACKGROUND -> {
                            Text(
                                text = stringResource(R.string.focus_options_background),
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontWeight = FontWeight.ExtraBold
                                ),
                                color = Color.White
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                // 1. Default solid background
                                FocusBackgroundCard(
                                    selected = selectedBackground == FocusBackgroundPreset.DEFAULT,
                                    label = stringResource(R.string.focus_bg_default),
                                    onClick = { onSelectBackground(FocusBackgroundPreset.DEFAULT) },
                                    modifier = Modifier.testTag("focus_bg_option_default")
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(defaultBgPreviewColor),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .border(
                                                    width = 2.5.dp,
                                                    color = cs.primary.copy(alpha = 0.75f),
                                                    shape = CircleShape
                                                )
                                        )
                                    }
                                }

                                // 2. Night City preset photo
                                FocusBackgroundCard(
                                    selected = selectedBackground == FocusBackgroundPreset.NIGHT_CITY,
                                    label = stringResource(R.string.focus_bg_night_city),
                                    onClick = { onSelectBackground(FocusBackgroundPreset.NIGHT_CITY) },
                                    modifier = Modifier.testTag("focus_bg_option_night_city")
                                ) {
                                    Image(
                                        painter = painterResource(id = R.drawable.focus_bg_night_city),
                                        contentDescription = stringResource(R.string.focus_bg_night_city),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }

                                // 3. Forest Cabin preset photo
                                FocusBackgroundCard(
                                    selected = selectedBackground == FocusBackgroundPreset.FOREST_CABIN,
                                    label = stringResource(R.string.focus_bg_forest_cabin),
                                    onClick = { onSelectBackground(FocusBackgroundPreset.FOREST_CABIN) },
                                    modifier = Modifier.testTag("focus_bg_option_forest_cabin")
                                ) {
                                    Image(
                                        painter = painterResource(id = R.drawable.focus_bg_forest_cabin),
                                        contentDescription = stringResource(R.string.focus_bg_forest_cabin),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }

                                // 4. Add custom from gallery card (custom photos are never saved as options;
                                //    picking a new one automatically deletes the previous custom file)
                                val customActive = selectedBackground == FocusBackgroundPreset.CUSTOM &&
                                    customBackgroundPath.isNotBlank()
                                Box(
                                    modifier = Modifier
                                        .size(width = 104.dp, height = 148.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(Color(0xFF333537))
                                        .border(
                                            width = if (customActive) 2.5.dp else 1.dp,
                                            color = if (customActive) Color.White else Color.White.copy(alpha = 0.14f),
                                            shape = RoundedCornerShape(18.dp)
                                        )
                                        .clickable(onClick = onPickCustomBackground)
                                        .testTag("focus_bg_pick_gallery")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.AddPhotoAlternate,
                                        contentDescription = stringResource(R.string.focus_bg_pick_gallery_cd),
                                        tint = Color.White.copy(alpha = 0.78f),
                                        modifier = Modifier
                                            .size(28.dp)
                                            .align(Alignment.Center)
                                    )
                                    if (customActive) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(8.dp)
                                                .size(24.dp)
                                                .clip(CircleShape)
                                                .background(Color.White),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                tint = Color(0xFF111214),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        FocusOptionsTab.TIMER_STYLE -> {
                            Text(
                                text = stringResource(R.string.focus_options_timer_style),
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontWeight = FontWeight.ExtraBold
                                ),
                                color = Color.White
                            )

                            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    TimerStylePreviewCard(
                                        title = stringResource(R.string.focus_style_circle),
                                        selected = selectedTimerStyle == FocusTimerStyle.CIRCLE,
                                        primaryColor = cs.primary,
                                        tileSurface = tileSurface,
                                        onClick = { onSelectTimerStyle(FocusTimerStyle.CIRCLE) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("focus_style_option_circle")
                                    ) {
                                        Box(
                                            modifier = Modifier.size(72.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Canvas(modifier = Modifier.fillMaxSize()) {
                                                val stroke = 3.dp.toPx()
                                                val inset = stroke / 2f + 2.dp.toPx()
                                                val d = size.minDimension - inset * 2f
                                                drawArc(
                                                    color = Color.White.copy(alpha = 0.20f),
                                                    startAngle = -90f,
                                                    sweepAngle = 360f,
                                                    useCenter = false,
                                                    topLeft = Offset((size.width - d) / 2f, (size.height - d) / 2f),
                                                    size = Size(d, d),
                                                    style = Stroke(width = stroke)
                                                )
                                                val topCenter = Offset(size.width / 2f, (size.height - d) / 2f)
                                                drawCircle(
                                                    color = Color.White.copy(alpha = 0.35f),
                                                    radius = 6.dp.toPx(),
                                                    center = topCenter
                                                )
                                                drawCircle(
                                                    color = Color.White,
                                                    radius = 2.8.dp.toPx(),
                                                    center = topCenter
                                                )
                                            }
                                            Text(
                                                text = "24:42",
                                                style = MaterialTheme.typography.labelLarge.copy(
                                                    fontWeight = FontWeight.ExtraBold,
                                                    fontFeatureSettings = "tnum"
                                                ),
                                                color = Color.White
                                            )
                                        }
                                    }

                                    TimerStylePreviewCard(
                                        title = stringResource(R.string.focus_style_flip),
                                        selected = selectedTimerStyle == FocusTimerStyle.FLIP,
                                        primaryColor = cs.primary,
                                        tileSurface = tileSurface,
                                        onClick = { onSelectTimerStyle(FocusTimerStyle.FLIP) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("focus_style_option_flip")
                                    ) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            listOf("24", "42").forEach { digits ->
                                                Box(
                                                    modifier = Modifier
                                                        .size(width = 58.dp, height = 68.dp)
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .background(Color(0xFF191B1D)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = digits,
                                                        style = MaterialTheme.typography.headlineMedium.copy(
                                                            fontWeight = FontWeight.ExtraBold,
                                                            fontFeatureSettings = "tnum"
                                                        ),
                                                        color = Color.White
                                                    )
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .height(1.5.dp)
                                                            .background(Color.Black.copy(alpha = 0.65f))
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    TimerStylePreviewCard(
                                        title = stringResource(R.string.focus_style_dots),
                                        selected = selectedTimerStyle == FocusTimerStyle.DOTS,
                                        primaryColor = cs.primary,
                                        tileSurface = tileSurface,
                                        onClick = { onSelectTimerStyle(FocusTimerStyle.DOTS) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("focus_style_option_dots")
                                    ) {
                                        DotMatrixClockCanvas(
                                            text = "24:42",
                                            dotColor = Color.White,
                                            modifier = Modifier
                                                .fillMaxWidth(0.84f)
                                                .height(42.dp)
                                        )
                                    }

                                    TimerStylePreviewCard(
                                        title = stringResource(R.string.focus_style_simple),
                                        selected = selectedTimerStyle == FocusTimerStyle.SIMPLE,
                                        primaryColor = cs.primary,
                                        tileSurface = tileSurface,
                                        onClick = { onSelectTimerStyle(FocusTimerStyle.SIMPLE) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("focus_style_option_simple")
                                    ) {
                                        Text(
                                            text = "24:42",
                                            style = MaterialTheme.typography.headlineLarge.copy(
                                                fontSize = 36.sp,
                                                fontWeight = FontWeight.Light,
                                                fontFeatureSettings = "tnum"
                                            ),
                                            color = Color.White
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                }
            }
        }
    }
}

@Composable
private fun FocusBackgroundCard(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val cardShape = RoundedCornerShape(18.dp)
    Box(
        modifier = modifier
            .size(width = 104.dp, height = 148.dp)
            .clip(cardShape)
            .border(
                width = if (selected) 2.5.dp else 1.dp,
                color = if (selected) Color.White else Color.White.copy(alpha = 0.14f),
                shape = cardShape
            )
            .clickable(onClick = onClick)
    ) {
        content()
        // Subtle bottom label scrim
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))
                    )
                )
                .padding(horizontal = 8.dp, vertical = 7.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = Color(0xFF111214),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun TimerStylePreviewCard(
    title: String,
    selected: Boolean,
    primaryColor: Color,
    tileSurface: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    previewHeight: Dp = 104.dp,
    previewContent: @Composable () -> Unit
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(20.dp),
            color = tileSurface,
            border = if (selected) {
                BorderStroke(2.dp, primaryColor)
            } else {
                BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(previewHeight)
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                previewContent()
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            ),
            color = if (selected) primaryColor else Color.White.copy(alpha = 0.76f)
        )
    }
}

/**
 * Clean Material 3 dialog for customizing or resetting the Focus Time motivational quote.
 */
@Composable
internal fun FocusQuoteEditDialog(
    initialQuote: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var draft by remember(initialQuote) { mutableStateOf(initialQuote) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = stringResource(R.string.focus_quote_edit_title))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { raw ->
                        draft = raw.take(FocusSessionPolicy.MAX_FOCUS_QUOTE_LENGTH)
                    },
                    placeholder = {
                        Text(text = stringResource(R.string.focus_quote_placeholder))
                    },
                    maxLines = 3,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            onSave(FocusSessionPolicy.sanitizeQuote(draft))
                            onDismiss()
                        }
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("focus_quote_input")
                )
                Text(
                    text = "${draft.length}/${FocusSessionPolicy.MAX_FOCUS_QUOTE_LENGTH}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(FocusSessionPolicy.sanitizeQuote(draft))
                    onDismiss()
                },
                modifier = Modifier.testTag("focus_quote_save_button")
            ) {
                Text(text = stringResource(R.string.focus_quote_save))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = {
                        onSave(FocusSessionPolicy.DEFAULT_FOCUS_QUOTE)
                        onDismiss()
                    },
                    modifier = Modifier.testTag("focus_quote_reset_button")
                ) {
                    Text(text = stringResource(R.string.focus_quote_reset))
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("focus_quote_cancel_button")
                ) {
                    Text(text = stringResource(R.string.action_cancel))
                }
            }
        }
    )
}
