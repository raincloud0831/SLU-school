package com.slu.campus.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.LocalDrink
import androidx.compose.material.icons.rounded.LocalLaundryService
import androidx.compose.material.icons.rounded.Receipt
import androidx.compose.material.icons.rounded.Shower
import androidx.compose.ui.graphics.vector.ImageVector
import com.slu.campus.data.Accent
import com.slu.campus.online.LifeCategory

fun lifeCategoryIcon(category: LifeCategory): ImageVector = when (category) {
    LifeCategory.SHOWER -> Icons.Rounded.Shower
    LifeCategory.DRINKING -> Icons.Rounded.LocalDrink
    LifeCategory.WASHER -> Icons.Rounded.LocalLaundryService
    LifeCategory.HAIR_DRYER -> Icons.Rounded.Air
}

fun lifeCategoryAccent(category: LifeCategory): Accent = when (category) {
    LifeCategory.SHOWER -> Accent.BLUE
    LifeCategory.DRINKING -> Accent.CYAN
    LifeCategory.WASHER -> Accent.PURPLE
    LifeCategory.HAIR_DRYER -> Accent.ORANGE
}

fun lifeCategoryDescription(category: LifeCategory): String = when (category) {
    LifeCategory.SHOWER -> "宿舍热水器 · 云端开阀 · 按量计费"
    LifeCategory.DRINKING -> "直饮水机 · 接水即停 · 自动结算"
    LifeCategory.WASHER -> "洗衣房洗衣机 · 选择模式后启动"
    LifeCategory.HAIR_DRYER -> "联网吹风机 · 选择套餐后启动 · 自动结算"
}

fun lifeCategoryActionLabel(category: LifeCategory): String = when (category) {
    LifeCategory.SHOWER -> "开始洗澡"
    LifeCategory.DRINKING -> "开始接水"
    LifeCategory.WASHER -> "启动洗衣机"
    LifeCategory.HAIR_DRYER -> "开始吹风"
}

fun billIcon(category: LifeCategory?): ImageVector =
    if (category == null) Icons.Rounded.Receipt else lifeCategoryIcon(category)
