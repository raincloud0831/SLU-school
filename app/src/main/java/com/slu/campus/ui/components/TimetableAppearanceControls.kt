package com.slu.campus.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.slu.campus.data.AppearanceConfig
import com.slu.campus.data.TimetableAppearance
import com.slu.campus.data.TimetableViewMode
import kotlin.math.roundToInt

/**
 * Shared timetable appearance editor used both by the in-timetable bottom sheet and by the
 * "外观与个性化" detail page. Sliders update the live view while dragging and persist on release.
 */
@Composable
fun TimetableAppearanceControls(
    appearance: AppearanceConfig,
    importing: Boolean,
    onPickBackground: () -> Unit,
    onClearBackground: () -> Unit,
    onUpdate: (TimetableAppearance) -> Unit,
    onPreview: (TimetableAppearance) -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tt = appearance.timetable
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "视图模式",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurface,
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TimetableViewMode.entries.forEach { mode ->
                ChoicePill(
                    text = mode.label,
                    selected = tt.viewMode == mode,
                    onClick = { onUpdate(tt.copy(viewMode = mode)) },
                )
            }
        }
        Text(
            text = if (tt.viewMode == TimetableViewMode.WEEK_GRID) {
                "周网格：完整一周总览，支持左右滑动切换周次"
            } else {
                "日列表：大字显示当天课程的起止时间、节次、地点、教师与周次，适合单手快速浏览"
            },
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )

        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = "课表背景",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurface,
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryActionButton(
                text = if (importing) "正在导入…" else "选择课表背景",
                onClick = onPickBackground,
                enabled = !importing,
                leadingIcon = Icons.Rounded.PhotoLibrary,
                modifier = Modifier.weight(1f),
            )
            if (tt.customBgImagePath != null) {
                SecondaryActionButton(
                    text = "清除独立背景",
                    onClick = onClearBackground,
                    enabled = !importing,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        val backgroundSource = when {
            tt.customBgImagePath?.endsWith(".jpg", ignoreCase = true) == true ->
                "当前使用旧版压缩课表背景，重新选择原图可提高清晰度。"
            tt.customBgImagePath != null -> "当前使用独立课表背景（优先于全局背景）"
            tt.inheritGlobalBg && appearance.globalBgImagePath != null -> "当前继承全局背景照片"
            else -> "当前未使用背景照片，保留课表纯色底色"
        }
        Text(
            text = backgroundSource,
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
        AppearanceSwitchRow(
            title = "继承全局背景照片",
            subtitle = if (appearance.globalBgImagePath == null) {
                "全局尚未设置背景；设置后会自动继承"
            } else {
                "没有独立课表背景时使用「外观与个性化」中的全局照片"
            },
            checked = tt.inheritGlobalBg,
            onCheckedChange = { onUpdate(tt.copy(inheritGlobalBg = it)) },
        )
        AppearanceSliderRow(
            label = "背景遮罩强度",
            valueText = "${(tt.bgScrimAlpha * 100).roundToInt()}%",
            value = tt.bgScrimAlpha,
            valueRange = 0f..0.85f,
            onValueChangeFinished = onFinish,
            onValueChange = { onPreview(tt.copy(bgScrimAlpha = it)) },
        )
        AppearanceSliderRow(
            label = "背景模糊强度",
            valueText = "${tt.bgBlurDp.roundToInt()} dp",
            value = tt.bgBlurDp,
            valueRange = 0f..24f,
            onValueChangeFinished = onFinish,
            onValueChange = { onPreview(tt.copy(bgBlurDp = it)) },
        )

        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = "课程方块",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurface,
        )
        AppearanceSliderRow(
            label = "课程方块不透明度",
            valueText = "${(tt.courseCardAlpha * 100).roundToInt()}%",
            value = tt.courseCardAlpha,
            valueRange = 0.45f..1f,
            onValueChangeFinished = onFinish,
            onValueChange = { onPreview(tt.copy(courseCardAlpha = it)) },
        )
        AppearanceSliderRow(
            label = "课程方块圆角",
            valueText = "${tt.courseCornerRadiusDp} dp",
            value = tt.courseCornerRadiusDp.toFloat(),
            valueRange = 6f..16f,
            onValueChangeFinished = onFinish,
            onValueChange = { onPreview(tt.copy(courseCornerRadiusDp = it.roundToInt())) },
        )
        AppearanceSliderRow(
            label = "每节高度",
            valueText = "${tt.gridCellHeightDp} dp · ${gridDensityLabel(tt.gridCellHeightDp)}",
            value = tt.gridCellHeightDp.toFloat(),
            valueRange = 46f..72f,
            onValueChangeFinished = onFinish,
            onValueChange = { onPreview(tt.copy(gridCellHeightDp = it.roundToInt())) },
        )
        AppearanceSwitchRow(
            title = "显示网格线",
            checked = tt.showGridLines,
            onCheckedChange = { onUpdate(tt.copy(showGridLines = it)) },
        )
        AppearanceSwitchRow(
            title = "课程方块显示教师名",
            subtitle = "有教室时在教室下方同时显示教师",
            checked = tt.showTeacherOnBlock,
            onCheckedChange = { onUpdate(tt.copy(showTeacherOnBlock = it)) },
        )
        AppearanceSwitchRow(
            title = "显示周六与周日",
            subtitle = "关闭后仅显示周一至周五；周末有课时会自动临时显示",
            checked = tt.showWeekend,
            onCheckedChange = { onUpdate(tt.copy(showWeekend = it)) },
        )
        AppearanceSwitchRow(
            title = "液态玻璃课程方块",
            subtitle = "为课程方块增加镜面高光描边",
            checked = tt.useGlassCourseBlock,
            onCheckedChange = { onUpdate(tt.copy(useGlassCourseBlock = it)) },
        )
    }
}

private fun gridDensityLabel(heightDp: Int): String = when {
    heightDp <= 52 -> "紧凑"
    heightDp >= 64 -> "舒展"
    else -> "标准"
}
