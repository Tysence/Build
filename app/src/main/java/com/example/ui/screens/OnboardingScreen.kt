package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.IslandMapEngine
import com.example.domain.TimeOfDay
import com.example.domain.WeatherState
import com.example.ui.IsleUiState
import com.example.ui.components.PremiumMotion
import com.example.ui.components.premiumFadeScaleTransform
import com.example.ui.island.IslandSnapshotOrPreview
import com.example.ui.theme.IsleCard
import com.example.ui.theme.LocalIsleDesign

@Composable
fun OnboardingScreen(
    state: IsleUiState,
    hasUsagePermission: Boolean,
    hasAccessibilityPermission: Boolean,
    onOpenUsageSettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onContinue: () -> Unit
) {
    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    val catalogById = remember(state.islandCatalog) { state.islandCatalog.associateBy { it.id } }
    val previewOccupancy = remember(state.occupancyIndex, state.islandCatalog) {
        if (state.occupancyIndex.pieces.isNotEmpty()) {
            state.occupancyIndex
        } else {
            val starterId = state.islandCatalog.firstOrNull {
                it.category.name == "TERRAIN" && it.id.contains("sand", ignoreCase = true)
            }?.id ?: state.islandCatalog.firstOrNull { it.category.name == "TERRAIN" }?.id
                ?: com.example.domain.IslandCatalog.STARTER_SAND_ID
            IslandMapEngine.OccupancyIndex(IslandMapEngine.createStarterSandPatch(starterId))
        }
    }

    val allRequiredGranted = hasUsagePermission && hasAccessibilityPermission
    val enterScale by animateFloatAsState(
        targetValue = if (allRequiredGranted) 1f else 0.985f,
        animationSpec = if (tokens.reduceMotion) snap() else PremiumMotion.FluidSpring,
        label = "onboarding_enter_scale"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = tokens.screenGutter, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(tokens.rowSpacing)
        ) {
            // Cached 3D snapshot if available, otherwise 2D preview
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .clip(RoundedCornerShape(tokens.cardCornerRadius))
            ) {
                IslandSnapshotOrPreview(
                    occupancyIndex = previewOccupancy,
                    catalogById = catalogById,
                    sprites = state.loadedSprites,
                    terrainRefWidthPx = state.terrainRefWidthPx,
                    expansionRing = state.prefs.islandExpansionRing,
                    weather = WeatherState.SUNNY,
                    timeOfDay = TimeOfDay.DAY,
                    cropZoom = 1.45f,
                    contentDescription = stringResource(R.string.stats_my_island),
                    modifier = Modifier.fillMaxSize()
                )
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(14.dp),
                    shape = RoundedCornerShape(tokens.pillCornerRadius),
                    color = cs.primaryContainer.copy(alpha = 0.92f)
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.onboarding_title),
                    style = MaterialTheme.typography.headlineLarge,
                    color = cs.onBackground
                )
                Text(
                    text = stringResource(R.string.onboarding_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(tokens.cardSpacing)
            ) {
                OnboardingPointCard(
                    icon = Icons.Rounded.CloudOff,
                    title = stringResource(R.string.onboarding_point_privacy_title),
                    description = stringResource(R.string.onboarding_point_privacy_desc)
                )
                OnboardingPointCard(
                    icon = Icons.Rounded.Spa,
                    title = stringResource(R.string.onboarding_point_gentle_title),
                    description = stringResource(R.string.onboarding_point_gentle_desc)
                )
            }

            // Required permissions gate before entering Build
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(tokens.cardSpacing)
            ) {
                Text(
                    text = stringResource(R.string.onboarding_permissions_title),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = cs.onBackground,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                )

                OnboardingPermissionCard(
                    icon = Icons.Rounded.QueryStats,
                    title = stringResource(R.string.onboarding_perm_usage_title),
                    description = stringResource(R.string.onboarding_perm_usage_desc),
                    isGranted = hasUsagePermission,
                    onEnableClick = onOpenUsageSettings,
                    actionTag = "onboarding_grant_access_button"
                )

                OnboardingPermissionCard(
                    icon = Icons.Rounded.Shield,
                    title = stringResource(R.string.onboarding_perm_accessibility_title),
                    description = stringResource(R.string.onboarding_perm_accessibility_desc),
                    isGranted = hasAccessibilityPermission,
                    onEnableClick = onOpenAccessibilitySettings,
                    actionTag = "onboarding_grant_accessibility_button"
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick = onContinue,
                enabled = allRequiredGranted,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(tokens.primaryButtonHeight)
                    .graphicsLayer {
                        scaleX = enterScale
                        scaleY = enterScale
                    }
                    .testTag("onboarding_enter_button"),
                shape = RoundedCornerShape(tokens.pillCornerRadius)
            ) {
                Text(
                    text = stringResource(R.string.onboarding_continue),
                    style = MaterialTheme.typography.labelLarge
                )
            }

            if (!allRequiredGranted) {
                Text(
                    text = stringResource(R.string.onboarding_permissions_required_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .testTag("onboarding_permissions_hint")
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun OnboardingPermissionCard(
    icon: ImageVector,
    title: String,
    description: String,
    isGranted: Boolean,
    onEnableClick: () -> Unit,
    actionTag: String
) {
    val tokens = LocalIsleDesign.current
    val cs = MaterialTheme.colorScheme
    val badgeBg by animateColorAsState(
        targetValue = if (isGranted) cs.primaryContainer else cs.surfaceContainerHighest,
        label = "onboarding_perm_bg"
    )
    val badgeFg by animateColorAsState(
        targetValue = if (isGranted) cs.onPrimaryContainer else cs.onSurfaceVariant,
        label = "onboarding_perm_fg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isGranted) cs.primary.copy(alpha = 0.55f) else cs.outlineVariant,
        label = "onboarding_perm_border"
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(tokens.rowCardCornerRadius),
        color = cs.surfaceContainer,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(tokens.cardPadding),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(tokens.cookieBadgeSize)
                    .clip(tokens.badgeShape)
                    .background(badgeBg),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = isGranted,
                    transitionSpec = { premiumFadeScaleTransform(tokens.reduceMotion) },
                    label = "onboarding_perm_icon"
                ) { granted ->
                    Icon(
                        imageVector = if (granted) Icons.Rounded.CheckCircle else icon,
                        contentDescription = null,
                        tint = badgeFg,
                        modifier = Modifier.size(tokens.iconSize)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = cs.onSurface
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )
            }

            if (isGranted) {
                Surface(
                    shape = RoundedCornerShape(tokens.pillCornerRadius),
                    color = cs.primaryContainer
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_perm_status_granted),
                        style = MaterialTheme.typography.labelMedium,
                        color = cs.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            } else {
                FilledTonalButton(
                    onClick = onEnableClick,
                    shape = RoundedCornerShape(tokens.pillCornerRadius),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.testTag(actionTag)
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_perm_enable_cta),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
private fun OnboardingPointCard(
    icon: ImageVector,
    title: String,
    description: String
) {
    val tokens = LocalIsleDesign.current

    IsleCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(tokens.rowCardCornerRadius)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(tokens.cardPadding),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(tokens.cookieBadgeSize)
                    .clip(tokens.badgeShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(tokens.iconSize)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
