package com.slu.campus.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.slu.campus.data.GlassStyle
import com.slu.campus.data.MainTab
import com.slu.campus.ui.theme.LocalAppearanceConfig
import com.slu.campus.ui.theme.isDarkSurface

@Composable
fun CampusBottomBar(
    selectedTab: MainTab,
    onSelect: (MainTab) -> Unit,
    floatingGlass: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val isDark = isDarkSurface()
    val appearance = LocalAppearanceConfig.current
    val glassActive = appearance.glassStyle != GlassStyle.SOLID &&
        appearance.bottomBarGlassEnabled &&
        (floatingGlass || appearance.globalBgImagePath != null)
    val shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)

    if (glassActive) {
        val glassShape = RoundedCornerShape(26.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp)
                .padding(bottom = 8.dp),
        ) {
            Surface(
                modifier = Modifier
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
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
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
) {
    val colors = MaterialTheme.colorScheme
    val tabs = MainTab.entries
    val selectedIndex = selectedTab.ordinal.coerceIn(0, tabs.lastIndex)
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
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
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEach { tab ->
                val selected = tab == selectedTab
                val icon = tabIcon(tab)
                val interactionSource = remember { MutableInteractionSource() }
                val contentTint by animateColorAsState(
                    targetValue = if (selected) colors.primary else colors.onSurfaceVariant,
                    animationSpec = tween(CampusMotion.QUICK_MS, easing = CampusMotion.EaseOut),
                    label = "tabTint",
                )
                val iconScale by animateFloatAsState(
                    targetValue = if (selected) 1.08f else 1f,
                    animationSpec = tween(CampusMotion.STANDARD_MS, easing = CampusMotion.EaseOut),
                    label = "tabScale",
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .pressScale(interactionSource, pressedScale = 0.94f)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = { onSelect(tab) },
                        )
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier.width(pillWidth).height(30.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = tab.label,
                            tint = contentTint,
                            modifier = Modifier
                                .size(22.dp)
                                .graphicsLayer {
                                    scaleX = iconScale
                                    scaleY = iconScale
                                },
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = contentTint,
                    )
                }
            }
        }
    }
}

private fun tabIcon(tab: MainTab): ImageVector = when (tab) {
    MainTab.HOME -> Icons.Rounded.Home
    MainTab.LIFE -> Icons.Rounded.WaterDrop
    MainTab.TIMETABLE -> Icons.Rounded.CalendarMonth
    MainTab.PROFILE -> Icons.Rounded.Person
}
