package com.example.ui.screens.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.PremiumMotion
import com.example.ui.components.SettingsSubpageHeader
import com.example.ui.components.premiumClickable
import com.example.ui.components.premiumSelectionScale
import com.example.ui.theme.DesignStyle
import com.example.ui.theme.LocalIsleDesign

private val AppStyleDisplayOrder = listOf(
    DesignStyle.CLASSIC,
    DesignStyle.MINIMAL,
    DesignStyle.EXPRESS
)

/**
 * Full-screen App Style selector matching the visual preview layout:
 * 3 clickable miniature phone previews across the top (Classic, Minimal, Express)
 * paired with 3 clickable description cards below that immediately switch the active style.
 */
@Composable
fun AppStyleSubpage(
    selectedStyle: DesignStyle,
    isLockedToMinimal: Boolean = false,
    onSelectStyle: (DesignStyle) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    val effectiveSelectedStyle = if (isLockedToMinimal) DesignStyle.MINIMAL else selectedStyle

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_app_style_subpage"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = tokens.screenGutter, vertical = 8.dp)
                .navigationBarsPadding()
        ) {
            SettingsSubpageHeader(
                title = stringResource(R.string.settings_app_style_row),
                subtitle = stringResource(R.string.app_style_subtitle),
                onBack = onBack
            )

            if (isLockedToMinimal) {
                Spacer(modifier = Modifier.height(14.dp))
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = cs.primaryContainer.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("app_style_obsession_lock_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = cs.primary,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(18.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = stringResource(R.string.app_style_obsession_locked_banner_title),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = cs.onSurface
                            )
                            Text(
                                text = stringResource(R.string.app_style_obsession_locked_banner_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            // 1. 3-column Interactive Phone Preview Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AppStyleDisplayOrder.forEach { style ->
                    val isSelected = effectiveSelectedStyle == style
                    val lockedOut = isLockedToMinimal && style != DesignStyle.MINIMAL
                    AppStylePhonePreviewColumn(
                        style = style,
                        selected = isSelected,
                        lockedOut = lockedOut,
                        onClick = { if (!lockedOut) onSelectStyle(style) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // 2. 3 Stacked Interactive Description Cards
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AppStyleDisplayOrder.forEach { style ->
                    val isSelected = effectiveSelectedStyle == style
                    val lockedOut = isLockedToMinimal && style != DesignStyle.MINIMAL
                    AppStyleDetailCard(
                        style = style,
                        selected = isSelected,
                        lockedOut = lockedOut,
                        onClick = { if (!lockedOut) onSelectStyle(style) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(28.dp))
        }
    }
}

@Composable
private fun AppStylePhonePreviewColumn(
    style: DesignStyle,
    selected: Boolean,
    lockedOut: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val borderColor by animateColorAsState(
        targetValue = if (selected) cs.primary else cs.outlineVariant.copy(alpha = 0.72f),
        label = "style_preview_border_${style.name}"
    )
    val borderWidth by animateDpAsState(
        targetValue = if (selected) 2.2.dp else 1.dp,
        animationSpec = if (tokens.reduceMotion) snap() else PremiumMotion.FluidDpSpring,
        label = "style_preview_border_w_${style.name}"
    )
    val indicatorWidth by animateDpAsState(
        targetValue = if (selected) 24.dp else 0.dp,
        animationSpec = if (tokens.reduceMotion) snap() else PremiumMotion.FluidDpSpring,
        label = "style_preview_ind_w_${style.name}"
    )
    val labelColor by animateColorAsState(
        targetValue = if (selected) cs.primary else cs.onSurfaceVariant,
        label = "style_preview_label_${style.name}"
    )
    val frameShape = RoundedCornerShape(20.dp)
    val frameBg = if (tokens.isDark) Color(0xFF141516) else cs.surfaceContainerLow

    Column(
        modifier = modifier
            .alpha(if (lockedOut) 0.42f else 1f)
            .premiumSelectionScale(selected, selectedScale = 1.025f)
            .clip(RoundedCornerShape(22.dp))
            .then(if (!lockedOut) Modifier.premiumClickable(pressedScale = 0.94f, onClick = onClick) else Modifier)
            .testTag("style_preview_${style.name.lowercase()}"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.56f)
                .clip(frameShape)
                .background(frameBg)
                .border(
                    width = borderWidth,
                    color = borderColor,
                    shape = frameShape
                )
                .padding(8.dp)
        ) {
            when (style) {
                DesignStyle.CLASSIC -> ClassicMiniMockup(accent = cs.primary, isDark = tokens.isDark)
                DesignStyle.MINIMAL -> MinimalMiniMockup(accent = cs.primary, isDark = tokens.isDark)
                DesignStyle.EXPRESS -> ExpressMiniMockup(accent = cs.primary, isDark = tokens.isDark)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = stringResource(style.labelRes),
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                fontSize = 15.sp
            ),
            color = labelColor,
            maxLines = 1
        )

        Spacer(modifier = Modifier.height(5.dp))

        Box(
            modifier = Modifier
                .width(indicatorWidth)
                .height(3.dp)
                .clip(CircleShape)
                .background(cs.primary)
        )
    }
}

@Composable
private fun ClassicMiniMockup(accent: Color, isDark: Boolean) {
    val cardBg = if (isDark) Color(0xFF212325) else Color(0xFFE7EAE8)
    val mutedBar = if (isDark) Color(0xFF5A5E60) else Color(0xFFB4BBB6)
    val subtleBar = if (isDark) Color(0xFF393C3E) else Color(0xFFD0D5D2)
    val softAccent = accent.copy(alpha = if (isDark) 0.32f else 0.25f)

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            // Top bar: title pill + accent CTA button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(24.dp)
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(mutedBar)
                )
                Box(
                    modifier = Modifier
                        .width(20.dp)
                        .height(9.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
            }

            // Summary progress card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(7.dp))
                    .background(cardBg)
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(18.dp)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(mutedBar)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(subtleBar)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.62f)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(accent)
                    )
                }
            }

            // 3 stacked classic cards
            repeat(3) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(7.dp))
                        .background(cardBg)
                        .padding(horizontal = 5.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(11.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(softAccent)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.75f)
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(mutedBar)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.48f)
                                .height(2.5.dp)
                                .clip(CircleShape)
                                .background(subtleBar)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(softAccent)
                    )
                }
            }
        }

        // Bottom full-width capsule bar with 3 dots
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .clip(CircleShape)
                .background(cardBg),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(accent))
            Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(mutedBar))
            Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(mutedBar))
        }
    }
}

@Composable
private fun MinimalMiniMockup(accent: Color, isDark: Boolean) {
    val cardBg = if (isDark) Color(0xFF1A1C1D) else Color(0xFFE9ECEA)
    val cardBorder = if (isDark) Color(0xFF2D3032) else Color(0xFFD0D5D2)
    val mutedBar = if (isDark) Color(0xFF55595B) else Color(0xFFB4BBB6)
    val softAccent = accent.copy(alpha = if (isDark) 0.28f else 0.22f)
    val dimCell = accent.copy(alpha = if (isDark) 0.22f else 0.16f)

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Minimal top icon buttons
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(mutedBar.copy(alpha = 0.65f))
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(mutedBar.copy(alpha = 0.8f))
                    )
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(mutedBar.copy(alpha = 0.5f))
                    )
                }
            }

            // 3 compact bordered cards with 4-day mini square strips
            repeat(3) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(cardBg)
                        .border(0.8.dp, cardBorder, RoundedCornerShape(8.dp))
                        .padding(horizontal = 5.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(11.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(softAccent)
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(mutedBar)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        repeat(3) {
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .height(9.dp)
                                    .clip(RoundedCornerShape(1.5.dp))
                                    .background(dimCell)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .width(4.dp)
                                .height(9.dp)
                                .clip(RoundedCornerShape(1.5.dp))
                                .background(accent)
                        )
                    }
                }
            }
        }

        // Centered compact 3-icon floating pill
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier
                    .width(42.dp)
                    .height(12.dp)
                    .clip(CircleShape)
                    .background(cardBg)
                    .border(0.7.dp, cardBorder, CircleShape),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.size(4.5.dp).clip(CircleShape).background(accent))
                Box(modifier = Modifier.size(4.5.dp).clip(CircleShape).background(mutedBar))
                Box(modifier = Modifier.size(4.5.dp).clip(CircleShape).background(mutedBar))
            }
        }
    }
}

@Composable
private fun ExpressMiniMockup(accent: Color, isDark: Boolean) {
    val cardBg = if (isDark) Color(0xFF232527) else Color(0xFFE7EAE8)
    val mutedBar = if (isDark) Color(0xFF5D6163) else Color(0xFFB4BBB6)
    val subtleBar = if (isDark) Color(0xFF393C3E) else Color(0xFFD0D5D2)
    val softAccent = accent.copy(alpha = if (isDark) 0.30f else 0.22f)

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            // Bold title pill left
            Box(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .width(30.dp)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(mutedBar)
            )

            // Rounded Express summary hero card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(cardBg)
                    .padding(vertical = 7.dp, horizontal = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(22.dp)
                        .height(10.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(accent)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.75f)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(subtleBar)
                )
            }

            // 3 stacked rounded Express cards with circle icons + bright right circles
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(3) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(cardBg)
                            .padding(horizontal = 6.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(softAccent)
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(mutedBar)
                        )
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(accent)
                        )
                    }
                }
            }
        }

        // Floating Express pill bar with elongated active accent pill + 2 dots
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier
                    .width(56.dp)
                    .height(14.dp)
                    .clip(CircleShape)
                    .background(cardBg)
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(18.dp)
                        .height(7.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
                Box(modifier = Modifier.size(5.dp).clip(CircleShape).background(mutedBar))
                Box(modifier = Modifier.size(5.dp).clip(CircleShape).background(mutedBar))
            }
        }
    }
}

@Composable
private fun AppStyleDetailCard(
    style: DesignStyle,
    selected: Boolean,
    lockedOut: Boolean = false,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val tokens = LocalIsleDesign.current
    val shape = RoundedCornerShape(20.dp)

    val containerColor by animateColorAsState(
        targetValue = if (selected) {
            cs.primaryContainer.copy(alpha = if (tokens.isDark) 0.44f else 0.58f)
        } else {
            cs.surfaceContainerLow
        },
        label = "style_card_bg_${style.name}"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) cs.primary.copy(alpha = 0.85f) else cs.outlineVariant.copy(alpha = 0.55f),
        label = "style_card_border_${style.name}"
    )

    val borderWidth by animateDpAsState(
        targetValue = if (selected) 1.6.dp else 1.dp,
        animationSpec = if (tokens.reduceMotion) snap() else PremiumMotion.FluidDpSpring,
        label = "style_card_border_w_${style.name}"
    )
    val titleColor by animateColorAsState(
        targetValue = if (selected) cs.primary else cs.onSurface,
        label = "style_card_title_${style.name}"
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (lockedOut) 0.46f else 1f)
            .clip(shape)
            .then(if (!lockedOut) Modifier.premiumClickable(pressedScale = 0.975f, onClick = onClick) else Modifier)
            .testTag("style_option_${style.name.lowercase()}"),
        shape = shape,
        color = containerColor,
        border = BorderStroke(borderWidth, borderColor),
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(style.labelRes),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    ),
                    color = titleColor
                )

                if (lockedOut) {
                    Surface(
                        shape = CircleShape,
                        color = cs.surfaceContainerHigh
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = cs.onSurfaceVariant,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = stringResource(R.string.app_style_locked_badge),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = cs.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    AnimatedVisibility(
                        visible = selected,
                        enter = scaleIn(animationSpec = if (tokens.reduceMotion) snap() else PremiumMotion.BouncyPopSpring) + fadeIn(),
                        exit = scaleOut() + fadeOut()
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(cs.primary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = cs.onPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }

            Text(
                text = stringResource(style.descRes),
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
                lineHeight = 20.sp
            )
        }
    }
}
