package com.slu.campus.ui.screens

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slu.campus.data.AppearanceConfig
import com.slu.campus.data.BackgroundImageStore
import com.slu.campus.data.GlassStyle
import com.slu.campus.data.ThemePalette
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.components.AppearanceSectionTitle
import com.slu.campus.ui.components.AppearanceSliderRow
import com.slu.campus.ui.components.AppearanceSwitchRow
import com.slu.campus.ui.components.CampusMotion
import com.slu.campus.ui.components.ChoicePill
import com.slu.campus.ui.components.DetailScaffold
import com.slu.campus.ui.components.InfoNote
import com.slu.campus.ui.components.PagePadding
import com.slu.campus.ui.components.PhotoBackdropLayer
import com.slu.campus.ui.components.SecondaryActionButton
import com.slu.campus.ui.components.TimetableAppearanceControls
import com.slu.campus.ui.components.liquidGlassSurface
import com.slu.campus.ui.theme.heroBlueGradient
import com.slu.campus.ui.theme.isDarkSurface
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun PersonalizationScreen(
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val appearance = state.appearance
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var importing by remember { mutableStateOf(false) }
    var importingTimetable by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            importing = true
            scope.launch {
                val path = BackgroundImageStore.importImage(context, uri, BackgroundImageStore.SLOT_GLOBAL)
                importing = false
                if (path != null) {
                    viewModel.setGlobalBackground(path)
                } else {
                    viewModel.notify("图片导入失败，请换一张图片重试")
                }
            }
        }
    }
    val timetablePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            importingTimetable = true
            scope.launch {
                val path = BackgroundImageStore.importImage(context, uri, BackgroundImageStore.SLOT_TIMETABLE)
                importingTimetable = false
                if (path != null) {
                    viewModel.setTimetableBackground(path)
                } else {
                    viewModel.notify("课表背景导入失败，请换一张图片重试")
                }
            }
        }
    }

    DetailScaffold(
        title = "外观与个性化",
        onBack = viewModel::closeDetail,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            AppearancePreviewStage(
                appearance = appearance,
                modifier = Modifier
                    .padding(horizontal = PagePadding)
                    .padding(top = 8.dp, bottom = 8.dp),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .testTag("personalizationScroll")
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = PagePadding)
                    .padding(top = 4.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Appearance mode
                Column {
                    AppearanceSectionTitle("深浅模式")
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        com.slu.campus.data.ThemeMode.entries.forEach { mode ->
                            ChoicePill(
                                text = mode.label,
                                selected = state.themeMode == mode,
                                onClick = { viewModel.setThemeMode(mode) },
                            )
                        }
                    }
                }

                // Theme palette
                Column {
                    AppearanceSectionTitle("主题配色")
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "当前：${appearance.palette.label} · 卡片、按钮与首页渐变会同步使用主题色",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ThemePalette.entries.forEach { palette ->
                            PaletteSwatch(
                                palette = palette,
                                selected = appearance.palette == palette,
                                enabled = palette != ThemePalette.DYNAMIC || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
                                onClick = { viewModel.updateAppearance(appearance.copy(palette = palette)) },
                            )
                        }
                    }
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                        Spacer(modifier = Modifier.height(6.dp))
                        InfoNote("壁纸取色需要 Android 12 及以上系统；当前系统将自动使用校园钴蓝。")
                    }
                }

                // Card material
                Column {
                    AppearanceSectionTitle("卡片质感")
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        GlassStyle.entries.forEach { style ->
                            ChoicePill(
                                text = style.label,
                                selected = appearance.glassStyle == style,
                                onClick = { viewModel.updateAppearance(appearance.copy(glassStyle = style)) },
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = appearance.glassStyle.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    AnimatedVisibility(visible = appearance.glassStyle == GlassStyle.FROSTED) {
                        val frostedOpacity = appearance.cardOpacity.coerceIn(0.45f, 0.94f)
                        AppearanceSliderRow(
                            label = "卡片不透明度",
                            valueText = "${(frostedOpacity * 100).roundToInt()}%",
                            value = frostedOpacity,
                            valueRange = 0.45f..0.94f,
                            onValueChange = { viewModel.updateAppearance(appearance.copy(cardOpacity = it)) },
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    AnimatedVisibility(visible = appearance.glassStyle == GlassStyle.LIQUID_GLASS) {
                        Column(modifier = Modifier.padding(top = 6.dp)) {
                            AppearanceSliderRow(
                                label = "卡片不透明度",
                                valueText = "${(appearance.cardOpacity * 100).roundToInt()}%",
                                value = appearance.cardOpacity,
                                valueRange = 0.35f..1f,
                                onValueChange = { viewModel.updateAppearance(appearance.copy(cardOpacity = it)) },
                            )
                            AppearanceSliderRow(
                                label = "镜面高光强度",
                                valueText = "${(appearance.glassSpecularStrength * 100).roundToInt()}%",
                                value = appearance.glassSpecularStrength,
                                valueRange = 0f..1f,
                                onValueChange = { viewModel.updateAppearance(appearance.copy(glassSpecularStrength = it)) },
                            )
                            AppearanceSliderRow(
                                label = "卡片圆角",
                                valueText = "${appearance.cardCornerRadiusDp} dp",
                                value = appearance.cardCornerRadiusDp.toFloat(),
                                valueRange = 14f..28f,
                                onValueChange = {
                                    viewModel.updateAppearance(appearance.copy(cardCornerRadiusDp = it.roundToInt()))
                                },
                            )
                            AppearanceSwitchRow(
                                title = "底栏同步玻璃",
                                subtitle = "底部导航栏随卡片质感浮动并透出背景",
                                checked = appearance.bottomBarGlassEnabled,
                                onCheckedChange = {
                                    viewModel.updateAppearance(appearance.copy(bottomBarGlassEnabled = it))
                                },
                            )
                        }
                    }
                }

                // Background photo
                Column {
                    AppearanceSectionTitle("全局背景照片")
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        SecondaryActionButton(
                            text = if (importing) "正在导入…" else "选择照片",
                            onClick = {
                                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            enabled = !importing,
                            leadingIcon = Icons.Rounded.PhotoLibrary,
                            modifier = Modifier.weight(1f),
                        )
                        if (appearance.globalBgImagePath != null) {
                            SecondaryActionButton(
                                text = "清除背景",
                                onClick = { viewModel.setGlobalBackground(null) },
                                enabled = !importing,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (appearance.globalBgImagePath != null) {
                            "已设置自定义背景照片（仅保存在本机应用私有目录）"
                        } else {
                            "未设置背景照片，保留原有纯色背景"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    AppearanceSliderRow(
                        label = "背景遮罩强度",
                        valueText = "${(appearance.globalScrimAlpha * 100).roundToInt()}%",
                        value = appearance.globalScrimAlpha,
                        valueRange = 0f..0.85f,
                        onValueChange = { viewModel.updateAppearance(appearance.copy(globalScrimAlpha = it)) },
                    )
                    AppearanceSliderRow(
                        label = "背景模糊强度",
                        valueText = "${appearance.globalBgBlurDp.roundToInt()} dp",
                        value = appearance.globalBgBlurDp,
                        valueRange = 0f..24f,
                        onValueChange = { viewModel.updateAppearance(appearance.copy(globalBgBlurDp = it)) },
                    )
                    Text(
                        text = "Android 12 及以上使用系统硬件模糊；旧版本使用本机生成的柔焦副本叠加。照片会降采样到最长边 1800px。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }

                if (appearance.globalBgImagePath != null &&
                    appearance.glassStyle != GlassStyle.SOLID &&
                    appearance.globalScrimAlpha < 0.15f &&
                    appearance.cardOpacity < 0.5f
                ) {
                    InfoNote("当前背景较亮/透明，建议适当调高遮罩或卡片不透明度以保证阅读清晰。")
                }

                Column {
                    AppearanceSectionTitle("课表外观")
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "课表也可以使用独立背景、遮罩与模糊，并调整课程方块和视图；这些设置与全局外观一起保存在本机。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    TimetableAppearanceControls(
                        appearance = appearance,
                        importing = importingTimetable,
                        onPickBackground = {
                            timetablePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        onClearBackground = { viewModel.setTimetableBackground(null) },
                        onUpdate = { updated ->
                            viewModel.updateAppearance(appearance.copy(timetable = updated))
                        },
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    InfoNote("以上课表外观也可在课表页右上角的调色板按钮中实时调整；外观配置只保存在本机，不会上传，也不会修改账号或账单数据。")
                }

                SecondaryActionButton(
                    text = "一键恢复默认外观",
                    onClick = { showResetDialog = true },
                    leadingIcon = Icons.Rounded.RestartAlt,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("恢复默认外观？") },
            text = {
                Text("深浅模式、主题配色、卡片质感、背景照片与课表外观将恢复默认；已保存的账号、账单、设备与提醒设置不受影响。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetDialog = false
                        viewModel.resetAppearance()
                    },
                ) {
                    Text("恢复默认", color = colors.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun PaletteSwatch(
    palette: ThemePalette,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val scale by animateFloatAsState(
        targetValue = if (selected) 1.08f else 1f,
        animationSpec = tween(CampusMotion.QUICK_MS, easing = CampusMotion.EaseOut),
        label = "paletteSwatchScale",
    )
    Column(
        modifier = Modifier
            .width(58.dp)
            .alpha(if (enabled) 1f else 0.42f)
            .clickable(enabled = enabled, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(CircleShape)
                .background(
                    if (palette == ThemePalette.DYNAMIC) {
                        Brush.sweepGradient(
                            listOf(
                                Color(0xFF4285F4),
                                Color(0xFFEA4335),
                                Color(0xFFFBBC05),
                                Color(0xFF34A853),
                                Color(0xFF4285F4),
                            ),
                        )
                    } else {
                        Brush.linearGradient(listOf(Color(palette.seedColorHex), Color(palette.seedColorHex)))
                    },
                )
                .border(
                    width = if (selected) 2.5.dp else 1.dp,
                    color = if (selected) colors.onSurface else colors.outlineVariant.copy(alpha = 0.8f),
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = palette.label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp),
            color = if (selected) colors.primary else colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

@Composable
private fun AppearancePreviewStage(
    appearance: AppearanceConfig,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val previewShape = RoundedCornerShape(26.dp)
    val previewGradient = Brush.linearGradient(
        listOf(
            colors.primaryContainer.copy(alpha = 0.95f),
            colors.secondaryContainer.copy(alpha = 0.82f),
            colors.background,
        ),
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(204.dp)
            .clip(previewShape)
            .background(previewGradient),
    ) {
        if (appearance.globalBgImagePath != null) {
            PhotoBackdropLayer(
                path = appearance.globalBgImagePath,
                scrimAlpha = appearance.globalScrimAlpha,
                blurDp = appearance.globalBgBlurDp,
                modifier = Modifier.matchParentSize(),
                baseColor = Color.Transparent,
                topScrim = false,
            )
        }
        Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
            Surface(
                shape = RoundedCornerShape(50),
                color = colors.surface.copy(alpha = 0.76f),
            ) {
                Text(
                    text = "实时预览 · 拖动下方滑块立即生效",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Mini hero capsule
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Brush.linearGradient(heroBlueGradient()))
                        .padding(11.dp),
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Text(
                            text = "SLU 校园通",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.86f),
                        )
                        Spacer(modifier = Modifier.height(5.dp))
                        Text(
                            text = "今日 2 节课",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "下一节 10:40 · 高等数学",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                            color = Color.White.copy(alpha = 0.86f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Box(
                            modifier = Modifier
                                .width(58.dp)
                                .height(5.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color.White.copy(alpha = 0.42f)),
                        )
                    }
                }
                // Mini preview card
                val cardShape = RoundedCornerShape(appearance.cardCornerRadiusDp.dp)
                val solidCard = appearance.glassStyle == GlassStyle.SOLID
                val cardModifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .then(
                        if (solidCard) {
                            Modifier
                                .clip(cardShape)
                                .background(colors.surface.copy(alpha = 0.94f))
                                .border(1.dp, colors.outlineVariant.copy(alpha = 0.7f), cardShape)
                        } else {
                            Modifier.liquidGlassSurface(
                                shape = cardShape,
                                solidColor = colors.surface,
                                solidBorderColor = colors.outlineVariant,
                            )
                        },
                    )
                Column(
                    modifier = cardModifier.padding(12.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = "示例玻璃卡片",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "圆角 ${appearance.cardCornerRadiusDp}dp · 透明度 ${(appearance.cardOpacity * 100).roundToInt()}%",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.5.sp),
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = colors.primary.copy(alpha = 0.9f),
                    ) {
                        Text(
                            text = "示例按钮",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            // Mini bottom navigation
            val barShape = RoundedCornerShape(20.dp)
            val solidBar = appearance.glassStyle == GlassStyle.SOLID || !appearance.bottomBarGlassEnabled
            val barModifier = if (solidBar) {
                Modifier
                    .fillMaxWidth()
                    .clip(barShape)
                    .background(colors.surface.copy(alpha = 0.94f))
                    .border(1.dp, colors.outlineVariant.copy(alpha = 0.65f), barShape)
            } else {
                Modifier
                    .fillMaxWidth()
                    .liquidGlassSurface(
                        shape = barShape,
                        solidColor = colors.surface,
                        solidBorderColor = colors.outlineVariant,
                    )
            }
            Row(
                modifier = barModifier.padding(horizontal = 12.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf(
                    Triple(Icons.Rounded.Home, "首页", true),
                    Triple(Icons.Rounded.WaterDrop, "生活", false),
                    Triple(Icons.Rounded.CalendarMonth, "课表", false),
                    Triple(Icons.Rounded.Person, "我的", false),
                ).forEach { (icon, label, selected) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (selected) colors.primary else colors.onSurfaceVariant,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, lineHeight = 10.sp),
                            color = if (selected) colors.primary else colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
