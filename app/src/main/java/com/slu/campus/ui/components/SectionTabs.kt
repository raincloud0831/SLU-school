package com.slu.campus.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.slu.campus.ui.theme.isDarkSurface

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SectionTabs(
    labels: List<String>,
    selectedTab: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.labelLarge,
    optionRole: Role = Role.Tab,
    containerColor: Color = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
) {
    val colors = MaterialTheme.colorScheme
    val gap = 4.dp
    // Standalone tabs sit above a page. Radio controls already live inside a surface.
    val liquid = LocalGlassScene.current != null
    val lens = liquid && optionRole == Role.Tab
    val shape = RoundedCornerShape(if (liquid) 28.dp else 16.dp)
    val selection = when {
        !liquid -> colors.primary
        isDarkSurface() -> Color.White.copy(alpha = 0.17f)
        else -> Color.White.copy(alpha = 0.90f)
    }
    Surface(
        modifier = modifier.fillMaxWidth().then(if (lens) Modifier.liquidGlassSurface(shape) else Modifier),
        shape = shape,
        color = when {
            lens -> Color.Transparent
            liquid -> colors.onSurface.copy(alpha = 0.075f)
            else -> containerColor
        },
        border = if (liquid) null else BorderStroke(1.dp, borderColor),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(gap)) {
            // Keep each Chinese label together when the system font size increases.
            val labelWidth = with(LocalDensity.current) { style.fontSize.toDp() } * labels.maxOf { it.length }
            val rowWidth = (labelWidth + 8.dp) * labels.size + gap * (labels.size - 1)
            FlowRow(
                modifier = Modifier.fillMaxWidth().selectableGroup(),
                maxItemsInEachRow = when {
                    rowWidth <= maxWidth -> labels.size
                    labels.size == 3 && maxWidth >= labelWidth * 3 + gap * 2 -> 3
                    else -> 2
                },
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                labels.forEachIndexed { index, label ->
                    val selected = index == selectedTab
                    Surface(
                        selected = selected,
                        onClick = { onSelect(index) },
                        modifier = Modifier.weight(1f).semantics { role = optionRole },
                        shape = if (liquid) CircleShape else RoundedCornerShape(12.dp),
                        color = if (selected) selection else Color.Transparent,
                    ) {
                        Text(
                            text = label,
                            style = style,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = when {
                                liquid && selected -> colors.primary
                                liquid -> colors.onSurface.copy(alpha = 0.86f)
                                selected -> colors.onPrimary
                                else -> colors.onSurfaceVariant
                            },
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 9.dp),
                        )
                    }
                }
            }
        }
    }
}
