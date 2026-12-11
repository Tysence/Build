package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.LocalIsleDesign
import com.example.ui.theme.contrastingOnColor
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

private enum class AccentPickerTab { COLORS, CUSTOM }

/**
 * Curated 35-color preset swatch grid matching the Accent color picker reference screenshots
 * (plus the first default/sparkle tile = 36 tiles in an 8-column grid).
 */
val CuratedAccentSwatches: List<Int> = listOf(
    // Row 1 (after sparkle default tile): reds, corals, pinks, oranges
    0xFFFF453A.toInt(), 0xFFFF6E68.toInt(), 0xFFC0392B.toInt(), 0xFFFF3366.toInt(),
    0xFFFF2D95.toInt(), 0xFFFF9500.toInt(), 0xFFFF6A00.toInt(),
    // Row 2: peach, ochre, yellows, limes, emerald
    0xFFFF964F.toInt(), 0xFFE68A2E.toInt(), 0xFFFFCC00.toInt(), 0xFFFFD60A.toInt(),
    0xFFF6D55C.toInt(), 0xFFAEE268.toInt(), 0xFF7ED321.toInt(), 0xFF34C759.toInt(),
    // Row 3: greens, emerald (#2ECC71), teals, cyans
    0xFF28CD41.toInt(), 0xFF00C853.toInt(), 0xFF2ECC71.toInt(), 0xFF1ABC9C.toInt(),
    0xFF4CD3C2.toInt(), 0xFF007791.toInt(), 0xFF1CC5DC.toInt(), 0xFF00B8D4.toInt(),
    // Row 4: sky, blues, indigo, violet, lavender
    0xFF64D2FF.toInt(), 0xFF0A84FF.toInt(), 0xFF007AFF.toInt(), 0xFF2693FF.toInt(),
    0xFF3F9BF6.toInt(), 0xFF5E5CE6.toInt(), 0xFF7C4DFF.toInt(), 0xFFA78BFA.toInt(),
    // Row 5: soft lavender, plum, orchid, magenta, pink, earth tones, neutrals
    0xFFC4B5FD.toInt(), 0xFF6C3483.toInt(), 0xFFBF5AF2.toInt(), 0xFFD81B60.toInt(),
    0xFFFF69B4.toInt(), 0xFF8E5538.toInt(), 0xFF9E7B1C.toInt(), 0xFF9E9E9E.toInt(),
    // Row 6: gray, slate, pure white, obsidian
    0xFF757575.toInt(), 0xFF545658.toInt(), 0xFFFFFFFF.toInt(), 0xFF262626.toInt()
)

private enum class WheelDragTarget { NONE, RING, SQUARE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccentColorPickerSheet(
    currentColor: Color,
    isDefaultSelected: Boolean,
    onSelectDefault: () -> Unit,
    onSelectColorArgb: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var selectedTab by remember { mutableStateOf(AccentPickerTab.COLORS) }

    val initialHsv = remember(currentColor) {
        val arr = FloatArray(3)
        android.graphics.Color.colorToHSV(currentColor.toArgb(), arr)
        arr
    }
    var hue by remember { mutableFloatStateOf(initialHsv[0]) }
    var sat by remember { mutableFloatStateOf(initialHsv[1]) }
    var value by remember { mutableFloatStateOf(initialHsv[2]) }
    var hexDraft by remember { mutableStateOf(formatRgbHex(currentColor.toArgb())) }

    // Keep HSV wheel & hex synchronized if user switches from Colors tab to Custom tab
    LaunchedEffect(currentColor) {
        val argb = currentColor.toArgb()
        val arr = FloatArray(3)
        android.graphics.Color.colorToHSV(argb, arr)
        hue = arr[0]
        sat = arr[1]
        value = arr[2]
        val formatted = formatRgbHex(argb)
        if (!hexDraft.equals(formatted, ignoreCase = true)) {
            hexDraft = formatted
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = cs.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        MotionSheetContent {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp)
                    .navigationBarsPadding()
                    .testTag("accent_color_picker_sheet"),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = stringResource(R.string.settings_accent_label),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = cs.onSurface
                    )
                    Text(
                        text = stringResource(R.string.accent_picker_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant
                    )
                }

                // Segmented Switcher: Colors | Custom with silky sliding pill indicator
                val tokens = LocalIsleDesign.current
                val motion = tokens.motion
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = cs.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                ) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(3.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        val gap = 4.dp
                        val segWidth = ((maxWidth - gap) / 2f).coerceAtLeast(1.dp)
                        val indicatorOffset by animateDpAsState(
                            targetValue = if (selectedTab == AccentPickerTab.COLORS) 0.dp else (segWidth + gap),
                            animationSpec = motion.spatialDpSpring,
                            label = "accent_tab_slide"
                        )
                        Box(
                            modifier = Modifier
                                .offset(x = indicatorOffset)
                                .width(segWidth)
                                .height(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(cs.primary)
                        )
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(gap)
                        ) {
                            listOf(
                                AccentPickerTab.COLORS to stringResource(R.string.accent_tab_colors),
                                AccentPickerTab.CUSTOM to stringResource(R.string.accent_tab_custom)
                            ).forEach { (tab, label) ->
                                val active = selectedTab == tab
                                val fg by animateColorAsState(
                                    targetValue = if (active) cs.onPrimary else cs.onSurfaceVariant,
                                    animationSpec = motion.colorSpec,
                                    label = "accent_tab_fg_${tab.name}"
                                )
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(38.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .premiumClickable(pressedScale = 0.95f) { selectedTab = tab }
                                        .testTag("accent_tab_${tab.name.lowercase()}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold
                                        ),
                                        color = fg
                                    )
                                }
                            }
                        }
                    }
                }

                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = {
                        motion.screenPushPopTransform(forward = targetState == AccentPickerTab.CUSTOM)
                    },
                    label = "accent_picker_tab_content"
                ) { activeTab ->
            when (activeTab) {
                AccentPickerTab.COLORS -> {
                    val currentOpaqueRgb = currentColor.toArgb() or (0xFF shl 24)
                    // Build grid entries: null = sparkle default tile, Int = preset ARGB swatch
                    val gridItems: List<Int?> = buildList {
                        add(null)
                        addAll(CuratedAccentSwatches)
                    }
                    val rows = gridItems.chunked(8)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rows.forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowItems.forEach { swatchArgb ->
                                    if (swatchArgb == null) {
                                        // First tile: Default / Sparkle tile (Lavender default)
                                        val defaultColor = Color(0xFFA78BFA)
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .aspectRatio(1f)
                                                .premiumSelectionScale(isDefaultSelected, selectedScale = 1.07f)
                                                .clip(RoundedCornerShape(11.dp))
                                                .background(defaultColor)
                                                .then(
                                                    if (isDefaultSelected) {
                                                        Modifier.border(2.5.dp, Color.White, RoundedCornerShape(11.dp))
                                                    } else Modifier
                                                )
                                                .premiumClickable(pressedScale = 0.86f) { onSelectDefault() }
                                                .testTag("accent_swatch_default"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.AutoAwesome,
                                                contentDescription = stringResource(R.string.accent_default_desc),
                                                tint = contrastingOnColor(defaultColor),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    } else {
                                        val swatchColor = Color(swatchArgb)
                                        val isSelected = !isDefaultSelected &&
                                            ((swatchArgb or (0xFF shl 24)) == currentOpaqueRgb)
                                        val checkTint = contrastingOnColor(swatchColor)
                                        val borderColor = if (swatchColor == Color.White) cs.outline else Color.White
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .aspectRatio(1f)
                                                .premiumSelectionScale(isSelected, selectedScale = 1.07f)
                                                .clip(RoundedCornerShape(11.dp))
                                                .background(swatchColor)
                                                .then(
                                                    if (isSelected) {
                                                        Modifier.border(2.5.dp, borderColor, RoundedCornerShape(11.dp))
                                                    } else if (swatchArgb == 0xFF262626.toInt()) {
                                                        Modifier.border(1.dp, cs.outline.copy(alpha = 0.7f), RoundedCornerShape(11.dp))
                                                    } else Modifier
                                                )
                                                .premiumClickable(pressedScale = 0.86f) { onSelectColorArgb(swatchArgb) }
                                                .testTag("accent_swatch_${formatRgbHex(swatchArgb).removePrefix("#")}"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            androidx.compose.animation.AnimatedVisibility(
                                                visible = isSelected,
                                                enter = scaleIn(animationSpec = motion.popSpring) + fadeIn(animationSpec = motion.fastFloatTween),
                                                exit = scaleOut(animationSpec = motion.fastFloatTween) + fadeOut(animationSpec = motion.fastFloatTween),
                                                label = "accent_swatch_check_$swatchArgb"
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = checkTint,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                repeat(8 - rowItems.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                AccentPickerTab.CUSTOM -> {
                    val liveColor = remember(hue, sat, value) {
                        Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, value)))
                    }

                    fun commitHsv(newH: Float, newS: Float, newV: Float) {
                        hue = newH.coerceIn(0f, 360f)
                        sat = newS.coerceIn(0f, 1f)
                        value = newV.coerceIn(0f, 1f)
                        val argb = android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, value))
                        hexDraft = formatRgbHex(argb)
                        onSelectColorArgb(argb)
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            HsvColorWheelPicker(
                                hue = hue,
                                saturation = sat,
                                value = value,
                                onHsvChanged = { h, s, v -> commitHsv(h, s, v) },
                                modifier = Modifier
                                    .size(236.dp)
                                    .testTag("accent_hsv_wheel")
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(24.dp)
                        ) {
                            // Circular live preview swatch
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(liveColor)
                                    .border(1.5.dp, cs.outline.copy(alpha = 0.8f), CircleShape)
                                    .testTag("accent_custom_preview")
                            )

                            // Hex input with underline matching the reference screenshot
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.accent_hex_label),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = cs.onSurfaceVariant
                                )
                                BasicTextField(
                                    value = hexDraft,
                                    onValueChange = { raw ->
                                        val cleaned = raw.uppercase().filter { it == '#' || it in '0'..'9' || it in 'A'..'F' }.take(7)
                                        hexDraft = cleaned
                                        parseHexToArgb(cleaned)?.let { parsedArgb ->
                                            val hsv = FloatArray(3)
                                            android.graphics.Color.colorToHSV(parsedArgb, hsv)
                                            hue = hsv[0]
                                            sat = hsv[1]
                                            value = hsv[2]
                                            onSelectColorArgb(parsedArgb)
                                        }
                                    },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.titleMedium.copy(
                                        color = cs.onSurface,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    cursorBrush = SolidColor(cs.primary),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("accent_hex_input")
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(1.dp)
                                        .background(cs.outlineVariant)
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
}

@Composable
private fun HsvColorWheelPicker(
    hue: Float,
    saturation: Float,
    value: Float,
    onHsvChanged: (Float, Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var activeTarget by remember { mutableStateOf(WheelDragTarget.NONE) }
    var currentHue by remember { mutableFloatStateOf(hue) }
    var currentSat by remember { mutableFloatStateOf(saturation) }
    var currentVal by remember { mutableFloatStateOf(value) }
    currentHue = hue
    currentSat = saturation
    currentVal = value

    val hueSweepColors = remember {
        listOf(
            Color(0xFFFF0000), // 0°
            Color(0xFFFFFF00), // 60°
            Color(0xFF00FF00), // 120°
            Color(0xFF00FFFF), // 180°
            Color(0xFF0000FF), // 240°
            Color(0xFFFF00FF), // 300°
            Color(0xFFFF0000)  // 360°
        )
    }

    Canvas(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val w = size.width.toFloat()
                    val h = size.height.toFloat()
                    val cx = w / 2f
                    val cy = h / 2f
                    val outerRadius = minOf(w, h) / 2f - 6.dp.toPx()
                    val ringStroke = 20.dp.toPx()
                    val innerRadius = outerRadius - ringStroke
                    val sqHalf = innerRadius * (sqrt(2f) / 2f) * 0.86f
                    val dx = offset.x - cx
                    val dy = offset.y - cy
                    val dist = hypot(dx, dy)

                    if (dist >= innerRadius - 8.dp.toPx()) {
                        val deg = ((atan2(dy, dx) * 180.0 / PI) + 360.0) % 360.0
                        onHsvChanged(deg.toFloat(), currentSat, currentVal)
                    } else {
                        val newS = ((offset.x - (cx - sqHalf)) / (sqHalf * 2f)).coerceIn(0f, 1f)
                        val newV = (1f - (offset.y - (cy - sqHalf)) / (sqHalf * 2f)).coerceIn(0f, 1f)
                        onHsvChanged(currentHue, newS, newV)
                    }
                }
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset ->
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        val cx = w / 2f
                        val cy = h / 2f
                        val outerRadius = minOf(w, h) / 2f - 6.dp.toPx()
                        val ringStroke = 20.dp.toPx()
                        val innerRadius = outerRadius - ringStroke
                        val dist = hypot(offset.x - cx, offset.y - cy)
                        activeTarget = if (dist >= innerRadius - 6.dp.toPx()) {
                            WheelDragTarget.RING
                        } else {
                            WheelDragTarget.SQUARE
                        }
                    },
                    onDragEnd = { activeTarget = WheelDragTarget.NONE },
                    onDragCancel = { activeTarget = WheelDragTarget.NONE },
                    onDrag = { change, _ ->
                        change.consume()
                        val pos = change.position
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        val cx = w / 2f
                        val cy = h / 2f
                        val outerRadius = minOf(w, h) / 2f - 6.dp.toPx()
                        val ringStroke = 20.dp.toPx()
                        val innerRadius = outerRadius - ringStroke
                        val sqHalf = innerRadius * (sqrt(2f) / 2f) * 0.86f

                        when (activeTarget) {
                            WheelDragTarget.RING -> {
                                val deg = ((atan2(pos.y - cy, pos.x - cx) * 180.0 / PI) + 360.0) % 360.0
                                onHsvChanged(deg.toFloat(), currentSat, currentVal)
                            }
                            WheelDragTarget.SQUARE -> {
                                val newS = ((pos.x - (cx - sqHalf)) / (sqHalf * 2f)).coerceIn(0f, 1f)
                                val newV = (1f - (pos.y - (cy - sqHalf)) / (sqHalf * 2f)).coerceIn(0f, 1f)
                                onHsvChanged(currentHue, newS, newV)
                            }
                            WheelDragTarget.NONE -> Unit
                        }
                    }
                )
            }
    ) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val ringStroke = 20.dp.toPx()
        val outerRadius = minOf(size.width, size.height) / 2f - 6.dp.toPx()
        val midRadius = outerRadius - ringStroke / 2f
        val innerRadius = outerRadius - ringStroke

        // 1. Outer rainbow hue ring
        drawCircle(
            brush = Brush.sweepGradient(
                colors = hueSweepColors,
                center = Offset(cx, cy)
            ),
            radius = midRadius,
            center = Offset(cx, cy),
            style = Stroke(width = ringStroke)
        )

        // 2. Inner Saturation/Value square
        val sqHalf = innerRadius * (sqrt(2f) / 2f) * 0.86f
        val sqLeft = cx - sqHalf
        val sqTop = cy - sqHalf
        val sqSize = sqHalf * 2f
        val pureHueColor = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 1f, 1f)))

        drawRoundRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.White, pureHueColor),
                startX = sqLeft,
                endX = sqLeft + sqSize
            ),
            topLeft = Offset(sqLeft, sqTop),
            size = Size(sqSize, sqSize),
            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
        )
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Transparent, Color.Black),
                startY = sqTop,
                endY = sqTop + sqSize
            ),
            topLeft = Offset(sqLeft, sqTop),
            size = Size(sqSize, sqSize),
            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
        )

        // 3. Hue ring thumb indicator
        val hueRad = Math.toRadians(hue.toDouble())
        val thumbX = cx + midRadius * cos(hueRad).toFloat()
        val thumbY = cy + midRadius * sin(hueRad).toFloat()
        drawCircle(
            color = pureHueColor,
            radius = 9.dp.toPx(),
            center = Offset(thumbX, thumbY)
        )
        drawCircle(
            color = Color.White,
            radius = 9.dp.toPx(),
            center = Offset(thumbX, thumbY),
            style = Stroke(width = 2.5.dp.toPx())
        )

        // 4. SV square thumb indicator
        val svX = sqLeft + saturation.coerceIn(0f, 1f) * sqSize
        val svY = sqTop + (1f - value.coerceIn(0f, 1f)) * sqSize
        val selectedColor = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, value)))
        val svRingColor = contrastingOnColor(selectedColor)
        drawCircle(
            color = svRingColor,
            radius = 6.5.dp.toPx(),
            center = Offset(svX, svY),
            style = Stroke(width = 2.dp.toPx())
        )
    }
}

fun formatRgbHex(argb: Int): String = String.format("#%06X", argb and 0xFFFFFF)

fun parseHexToArgb(raw: String): Int? {
    val clean = raw.trim().removePrefix("#")
    if (clean.length != 6) return null
    val rgb = clean.toIntOrNull(16) ?: return null
    return (0xFF shl 24) or rgb
}
