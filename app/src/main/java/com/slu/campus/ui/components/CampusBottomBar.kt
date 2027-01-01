package com.slu.campus.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slu.campus.data.AppearanceConfig
import com.slu.campus.data.GlassStyle
import com.slu.campus.data.MainTab
import com.slu.campus.ui.theme.LocalAppearanceConfig
import com.slu.campus.ui.theme.isDarkSurface
import kotlin.math.abs

internal val LocalFloatingBarInset = compositionLocalOf { 0.dp }

/** Single glass decision shared by the bar renderer and the page's floating-bar layout. */
internal fun AppearanceConfig.bottomBarGlassActive(timetableHasBackground: Boolean): Boolean =
    bottomBarGlassEnabled && glassStyle != GlassStyle.SOLID &&
        (glassStyle == GlassStyle.LIQUID_GLASS || timetableHasBackground || globalBgImagePath != null)

@Composable
fun CampusBottomBar(
    selectedTab: MainTab,
    onSelect: (MainTab) -> Unit,
    floatingGlass: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val isDark = isDarkSurface()
    val appearance = LocalAppearanceConfig.current
    val liquid = appearance.glassStyle == GlassStyle.LIQUID_GLASS
    val glassActive = appearance.bottomBarGlassActive(floatingGlass)
    val shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)

    if (glassActive) {
        val glassShape = if (liquid) CircleShape else RoundedCornerShape(28.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = if (liquid) 16.dp else 12.dp)
                .padding(bottom = if (liquid) 10.dp else 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier
                    .then(if (liquid) Modifier.widthIn(max = 480.dp).testTag("glassNavigation") else Modifier)
                    .fillMaxWidth()
                    .liquidGlassSurface(
                        shape = glassShape,
                        solidColor = colors.surface,
                        solidBorderColor = colors.outlineVariant,
                    ),
                shape = glassShape,
                color = Color.Transparent,
                shadowElevation = 0.dp,
                tonalElevation = 0.dp,
                border = null,
            ) {
                BottomBarRow(
                    selectedTab = selectedTab,
                    onSelect = onSelect,
                    liquid = liquid,
                    modifier = if (liquid) Modifier.padding(5.dp)
                        else Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    } else {
        Surface(
            shape = shape,
            color = colors.surface,
            shadowElevation = if (isDark) 0.dp else 10.dp,
            tonalElevation = 0.dp,
            border = BorderStroke(
                width = 1.dp,
                color = colors.outlineVariant.copy(alpha = if (isDark) 0.65f else 0.55f),
            ),
        ) {
            BottomBarRow(
                selectedTab = selectedTab,
                onSelect = onSelect,
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun BottomBarRow(
    selectedTab: MainTab,
    onSelect: (MainTab) -> Unit,
    modifier: Modifier = Modifier,
    liquid: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val tabs = MainTab.entries
    val selectedIndex = selectedTab.ordinal.coerceIn(0, tabs.lastIndex)
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        if (liquid) {
            LiquidSelectionSlider(selectedIndex, tabs.size)
        } else {
            val slotWidth = maxWidth / tabs.size
            val pillWidth = 58.dp.coerceAtMost((slotWidth - 8.dp).coerceAtLeast(36.dp))
            val targetOffset = slotWidth * selectedIndex + (slotWidth - pillWidth) / 2
            val indicatorOffset by animateDpAsState(
                targetValue = targetOffset,
                animationSpec = tween(CampusMotion.STANDARD_MS, easing = CampusMotion.EaseOut),
                label = "tabIndicatorOffset",
            )
            Surface(
                modifier = Modifier
                    .padding(top = 4.dp)
                    .offset(x = indicatorOffset)
                    .width(pillWidth)
                    .height(30.dp),
                shape = RoundedCornerShape(15.dp),
                color = colors.primaryContainer,
            ) {}
        }
        Row(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEach { tab ->
                val selected = tab == selectedTab
                val icon = tabIcon(tab)
                val interactionSource = remember { MutableInteractionSource() }
                val contentTint by animateColorAsState(
                    targetValue = when {
                        selected -> colors.primary
                        liquid -> colors.onSurface.copy(alpha = 0.84f)
                        else -> colors.onSurfaceVariant
                    },
                    animationSpec = tween(CampusMotion.QUICK_MS, easing = CampusMotion.EaseOut),
                    label = "tabTint",
                )
                val iconScale by animateFloatAsState(
                    targetValue = if (selected) 1.12f else 1f,
                    animationSpec = spring(dampingRatio = 0.48f, stiffness = 520f),
                    label = "tabScale",
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .pressScale(interactionSource, pressedScale = 0.94f)
                        .heightIn(min = 50.dp)
                        .clip(if (liquid) CircleShape else RoundedCornerShape(16.dp))
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = { onSelect(tab) },
                        )
                        .padding(vertical = if (liquid) 5.dp else 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(if (liquid) 26.dp else 30.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = contentTint,
                            modifier = Modifier
                                .size(if (liquid) 24.dp else 22.dp)
                                .graphicsLayer {
                                    scaleX = iconScale
                                    scaleY = iconScale
                                },
                        )
                    }
                    Spacer(modifier = Modifier.height(if (liquid) 1.dp else 4.dp))
                    Text(
                        text = tab.label,
                        style = if (liquid) MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp)
                            else MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = contentTint,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * Independent liquid-glass selection capsule. The leading edge moves first (front spring),
 * the trailing edge lags (back spring), so the pill visibly stretches, squashes and rebounds.
 */
@Composable
private fun BoxScope.LiquidSelectionSlider(index: Int, count: Int) {
    val dark = isDarkSurface()
    val colors = MaterialTheme.colorScheme
    val front by animateFloatAsState(
        targetValue = index.toFloat(),
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 460f),
        label = "liquidFront",
    )
    val back by animateFloatAsState(
        targetValue = index.toFloat(),
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 250f),
        label = "liquidBack",
    )
    Spacer(
        Modifier.matchParentSize().drawBehind {
            val slot = size.width / count
            val frontClamped = front.coerceIn(0f, (count - 1).toFloat())
            val backClamped = back.coerceIn(0f, (count - 1).toFloat())
            val stretch = abs(frontClamped - backClamped).coerceAtMost(0.62f)
            val baseWidth = (slot - 3.dp.toPx()).coerceAtLeast(1f)
            val pillWidth = (baseWidth * (1f + stretch * 0.42f)).coerceAtMost(size.width)
            val center = slot * ((frontClamped + backClamped) * 0.5f + 0.5f)
            val left = (center - pillWidth * 0.5f).coerceIn(0f, size.width - pillWidth)
            val top = 1.5.dp.toPx()
            val fullHeight = size.height - top * 2f
            val pillHeight = fullHeight * (1f - stretch * 0.07f)
            val pillTop = top + (fullHeight - pillHeight) * 0.5f
            val radius = pillHeight * 0.5f
            val corner = CornerRadius(radius, radius)
            // Keep the contact shadow inside the capsule instead of stacking two
            // offset silhouettes which harden the lower edge on bright backgrounds.
            drawRoundRect(
                color = Color.Black.copy(alpha = if (dark) 0.19f else 0.095f),
                topLeft = Offset(left, pillTop + 1.5.dp.toPx()),
                size = Size(pillWidth, pillHeight),
                cornerRadius = corner,
            )
            // Bright liquid glass body.
            val fill = Brush.verticalGradient(
                colors = if (dark) listOf(
                    Color.White.copy(alpha = 0.28f),
                    Color.White.copy(alpha = 0.12f),
                    Color.White.copy(alpha = 0.07f),
                ) else listOf(
                    Color.White.copy(alpha = 0.60f),
                    Color.White.copy(alpha = 0.30f),
                    Color.White.copy(alpha = 0.16f),
                ),
                startY = pillTop,
                endY = pillTop + pillHeight,
            )
            drawRoundRect(fill, Offset(left, pillTop), Size(pillWidth, pillHeight), corner)
            val tint = Brush.horizontalGradient(
                colors = listOf(
                    colors.primary.copy(alpha = 0.16f),
                    colors.primary.copy(alpha = 0.03f),
                    Color.Transparent,
                ),
                startX = left,
                endX = left + pillWidth,
            )
            drawRoundRect(tint, Offset(left, pillTop), Size(pillWidth, pillHeight), corner)
            // Top gloss pool.
            val gloss = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (dark) 0.32f else 0.66f),
                    Color.White.copy(alpha = 0.08f),
                    Color.Transparent,
                ),
                center = Offset(left + pillWidth * 0.34f, pillTop + pillHeight * 0.16f),
                radius = pillWidth * 0.62f,
            )
            drawRoundRect(gloss, Offset(left, pillTop), Size(pillWidth, pillHeight), corner)
            // Bottom inner shade for dimension.
            val shade = Brush.verticalGradient(
                colors = listOf(Color.Transparent, Color.Black.copy(alpha = if (dark) 0.18f else 0.07f)),
                startY = pillTop + pillHeight * 0.45f,
                endY = pillTop + pillHeight,
            )
            drawRoundRect(
                shade,
                Offset(left + 1.dp.toPx(), pillTop + 1.dp.toPx()),
                Size(pillWidth - 2.dp.toPx(), pillHeight - 2.dp.toPx()),
                CornerRadius(radius - 1.dp.toPx(), radius - 1.dp.toPx()),
            )
            // Stretching liquid highlight that follows the spring velocity.
            if (stretch > 0.015f) {
                val blobWidth = pillWidth * (0.30f + stretch * 0.34f)
                val blobHeight = pillHeight * (0.42f - stretch * 0.08f)
                drawOval(
                    color = Color.White.copy(alpha = (if (dark) 0.10f else 0.18f) + stretch * 0.18f),
                    topLeft = Offset(center - blobWidth * 0.5f, pillTop + pillHeight * 0.20f),
                    size = Size(blobWidth, blobHeight),
                )
            }
            // Directional rim.
            val rim = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (dark) 0.58f else 0.96f),
                    Color.White.copy(alpha = 0.30f),
                    Color.White.copy(alpha = 0.06f),
                    Color.White.copy(alpha = 0.38f),
                ),
                start = Offset(left, pillTop),
                end = Offset(left + pillWidth, pillTop + pillHeight),
            )
            drawRoundRect(
                rim,
                Offset(left, pillTop),
                Size(pillWidth, pillHeight),
                corner,
                style = Stroke(1.35.dp.toPx()),
            )
        },
    )
}

private fun tabIcon(tab: MainTab): ImageVector = when (tab) {
    MainTab.HOME -> Icons.Rounded.Home
    MainTab.LIFE -> Icons.Rounded.WaterDrop
    MainTab.TIMETABLE -> Icons.Rounded.CalendarMonth
    MainTab.PROFILE -> Icons.Rounded.Person
}
