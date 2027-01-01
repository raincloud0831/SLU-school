package com.slu.campus.ui.screens

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.slu.campus.data.AppearanceConfig
import com.slu.campus.data.BackgroundImageStore
import com.slu.campus.data.GlassMode
import com.slu.campus.data.GlassStyle
import com.slu.campus.data.ThemeMode
import com.slu.campus.data.ThemePalette
import com.slu.campus.ui.AppearanceTab
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.components.AppearanceSectionTitle
import com.slu.campus.ui.components.AppearanceSliderRow
import com.slu.campus.ui.components.AppearanceSwitchRow
import com.slu.campus.ui.components.CampusCard
import com.slu.campus.ui.components.CampusMotion
import com.slu.campus.ui.components.DetailScaffold
import com.slu.campus.ui.components.GlassScene
import com.slu.campus.ui.components.GlassSceneImage
import com.slu.campus.ui.components.GlassTier
import com.slu.campus.ui.components.InfoNote
import com.slu.campus.ui.components.LocalGlassScene
import com.slu.campus.ui.components.PagePadding
import com.slu.campus.ui.components.PhotoBackdropLayer
import com.slu.campus.ui.components.PrimaryActionButton
import com.slu.campus.ui.components.SecondaryActionButton
import com.slu.campus.ui.components.SectionTabs
import com.slu.campus.ui.components.TimetableAppearanceControls
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Composable
fun PersonalizationScreen(
    state: CampusUiState,
    viewModel: CampusViewModel,
    initialTab: AppearanceTab,
) {
    val appearance = state.appearance
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var importing by remember { mutableStateOf(false) }
    var importingTimetable by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }

    var page by rememberSaveable(initialTab) { mutableStateOf(initialTab) }
    DisposableEffect(viewModel) {
        onDispose { viewModel.commitAppearance() }
    }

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
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = PagePadding)) {
            // Keep controls reachable in landscape and in split screen.
            val pinPreview = maxHeight >= 480.dp && page != AppearanceTab.TIMETABLE
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionTabs(
                    labels = AppearanceTab.entries.map { it.label },
                    selectedTab = page.ordinal,
                    onSelect = { page = AppearanceTab.entries[it] },
                    modifier = Modifier.padding(top = 8.dp),
                )
                if (pinPreview) AppearancePreviewStage(appearance)
                key(page) {
                    Column(
                        modifier = Modifier.weight(1f)
                            .testTag("personalizationScroll")
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (!pinPreview && page != AppearanceTab.TIMETABLE) AppearancePreviewStage(appearance)
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = colors.surface.copy(alpha = 0.88f),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                when (page) {
                                    AppearanceTab.THEME -> {
                                        ThemeOptions(state, viewModel, onGlass = { page = AppearanceTab.GLASS })
                                        VacationOptions(appearance, viewModel::updateAppearance)
                                    }
                                    AppearanceTab.GLASS -> GlassOptions(appearance, viewModel)
                                    AppearanceTab.BACKGROUND -> BackgroundOptions(appearance, viewModel, importing) {
                                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    }
                                    AppearanceTab.TIMETABLE -> TimetableOptions(appearance, viewModel, importingTimetable) {
                                        timetablePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    }
                                }
                            }
                        }
                        if (page == AppearanceTab.THEME) {
                            SecondaryActionButton(
                                text = "一键恢复默认外观",
                                onClick = { showResetDialog = true },
                                leadingIcon = Icons.Rounded.RestartAlt,
                            )
                        }
                    }
                }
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
            .widthIn(min = 58.dp)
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
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) colors.primary else colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}


@Composable
private fun ThemeOptions(state: CampusUiState, viewModel: CampusViewModel, onGlass: () -> Unit) {
    val appearance = state.appearance
    val colors = MaterialTheme.colorScheme
    // Appearance mode
    Column {
        AppearanceSectionTitle("深浅模式")
        Spacer(modifier = Modifier.height(8.dp))
        SectionTabs(
            labels = ThemeMode.entries.map { it.label },
            selectedTab = state.themeMode.ordinal,
            onSelect = { viewModel.setThemeMode(ThemeMode.entries[it]) },
            optionRole = Role.RadioButton,
        )
    }

    // Theme palette
    Column {
        AppearanceSectionTitle("主题配色")
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "${appearance.palette.label} · 滑动查看更多配色",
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
        SectionTabs(
            labels = GlassStyle.entries.map { it.label },
            selectedTab = appearance.glassStyle.ordinal,
            onSelect = { viewModel.updateAppearance(appearance.copy(glassStyle = GlassStyle.entries[it])) },
            optionRole = Role.RadioButton,
        )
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
                onValueChange = { viewModel.previewAppearance(appearance.copy(cardOpacity = it)) },
                onValueChangeFinished = viewModel::commitAppearance,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        if (appearance.glassStyle == GlassStyle.LIQUID_GLASS) {
            TextButton(onClick = onGlass) { Text("调节玻璃效果") }
        }
    }
}

@Composable
private fun GlassOptions(appearance: AppearanceConfig, viewModel: CampusViewModel) {
    val colors = MaterialTheme.colorScheme
    val glass = appearance.glass
    val tier = LocalGlassScene.current?.tier
    if (appearance.glassStyle != GlassStyle.LIQUID_GLASS) {
        AppearanceSectionTitle("液态玻璃")
        Text(
            "当前使用「${appearance.glassStyle.label}」。开启后可调节折射、眩光和触摸高光，背景照片可选。",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
        PrimaryActionButton(
            text = "启用液态玻璃",
            onClick = { viewModel.updateAppearance(appearance.copy(glassStyle = GlassStyle.LIQUID_GLASS)) },
            leadingIcon = Icons.Rounded.WaterDrop,
        )
        return
    }
    val canRefract = tier != null && tier != GlassTier.LIGHT
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AppearanceSectionTitle("渲染模式")
        SectionTabs(
            labels = GlassMode.entries.map { it.label },
            selectedTab = glass.mode.ordinal,
            onSelect = { viewModel.updateAppearance(appearance.copy(glass = glass.copy(mode = GlassMode.entries[it]))) },
            optionRole = Role.RadioButton,
        )
        Text(
            text = when (tier) {
                GlassTier.DETAILED -> "精细模式开启彩色边缘。系统省电时自动切换为轻量。"
                GlassTier.BALANCED -> "自动模式保留折射和触摸高光。选择精细可开启色散。"
                GlassTier.MESH -> "当前设备使用网格折射。色散需要 Android 13 或更高版本及硬件支持。"
                else -> if (glass.mode == GlassMode.LITE) "保留静态光泽，关闭折射、色散和触摸高光以节省电量。"
                    else "系统省电或设备性能受限，当前仅显示静态光泽。已保留你的参数。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
    }
    Column {
        GlassSlider("玻璃折射度", glass.refraction, viewModel, enabled = canRefract) {
            appearance.copy(glass = glass.copy(refraction = it))
        }
        GlassSlider("边缘宽度", glass.edgeWidthDp, viewModel, 4f..32f, " dp", canRefract) {
            appearance.copy(glass = glass.copy(edgeWidthDp = it))
        }
        GlassSlider("眩光强度", glass.glare, viewModel) {
            appearance.copy(glass = glass.copy(glare = it))
        }
        GlassSlider("光源角度", glass.lightAngle, viewModel, 0f..360f, "°") {
            appearance.copy(glass = glass.copy(lightAngle = it))
        }
        GlassSlider("镜面高光", appearance.glassSpecularStrength, viewModel) {
            appearance.copy(glassSpecularStrength = it)
        }
        GlassSlider("色散强度", glass.dispersion, viewModel, enabled = tier == GlassTier.DETAILED) {
            appearance.copy(glass = glass.copy(dispersion = it))
        }
        AppearanceSwitchRow(
            title = "触摸高光",
            subtitle = "按住卡片时，光斑跟随指尖移动",
            checked = glass.touchLight,
            enabled = canRefract && glass.glare > 0f,
            onCheckedChange = { viewModel.updateAppearance(appearance.copy(glass = glass.copy(touchLight = it))) },
        )
    }
    Column {
        GlassSlider("卡片底色浓度", appearance.cardOpacity, viewModel, 0.35f..1f) {
            appearance.copy(cardOpacity = it)
        }
        GlassSlider("卡片圆角", appearance.cardCornerRadiusDp.toFloat(), viewModel, 14f..28f, " dp") {
            appearance.copy(cardCornerRadiusDp = it.roundToInt())
        }
        AppearanceSwitchRow(
            title = "底栏同步玻璃",
            checked = appearance.bottomBarGlassEnabled,
            onCheckedChange = { viewModel.updateAppearance(appearance.copy(bottomBarGlassEnabled = it)) },
        )
    }
    SecondaryActionButton(
        text = "重置玻璃参数",
        leadingIcon = Icons.Rounded.RestartAlt,
        onClick = {
            val defaults = AppearanceConfig()
            viewModel.updateAppearance(appearance.copy(
                glass = defaults.glass,
                glassSpecularStrength = defaults.glassSpecularStrength,
                cardCornerRadiusDp = defaults.cardCornerRadiusDp,
                cardOpacity = defaults.cardOpacity,
                bottomBarGlassEnabled = defaults.bottomBarGlassEnabled,
            ))
        },
    )
}

@Composable
private fun GlassSlider(
    label: String,
    value: Float,
    viewModel: CampusViewModel,
    range: ClosedFloatingPointRange<Float> = 0f..1f,
    unit: String = "%",
    enabled: Boolean = true,
    change: (Float) -> AppearanceConfig,
) {
    val scale = if (unit == "%") 100f else 1f
    AppearanceSliderRow(
        label = label,
        valueText = "${(value * scale).roundToInt()}$unit",
        value = value,
        valueRange = range,
        enabled = enabled,
        onValueChange = { viewModel.previewAppearance(change((it * scale).roundToInt() / scale)) },
        onValueChangeFinished = viewModel::commitAppearance,
    )
}

@Composable
private fun AppearancePreviewStage(appearance: AppearanceConfig) {
    val colors = MaterialTheme.colorScheme
    // Share the texture and shader, but keep independent bounds for this crop.
    val source = LocalGlassScene.current
    val preview = remember(source) {
        source?.let { GlassScene(it.image, it.scrim, it.lens, it.tier, it.blurDp) }
    }
    CompositionLocalProvider(LocalGlassScene provides preview) {
        Box(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                .background(Brush.linearGradient(listOf(colors.primaryContainer, colors.tertiaryContainer))),
        ) {
            if (preview != null) {
                GlassSceneImage(preview, Modifier.matchParentSize())
            } else if (appearance.globalBgImagePath != null) {
                PhotoBackdropLayer(
                    appearance.globalBgImagePath, appearance.globalScrimAlpha, appearance.globalBgBlurDp,
                    Modifier.matchParentSize(),
                )
            }
            CampusCard(
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 18.dp).testTag("appearancePreview"),
                glassControl = true,
                contentPadding = PaddingValues(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(shape = CircleShape, color = colors.primary, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.padding(9.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text("高等数学", style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                        Text("10:00 · A301", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    }
                    if (LocalDensity.current.fontScale <= 1.2f) {
                        Text("预览", style = MaterialTheme.typography.labelMedium, color = colors.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun BackgroundOptions(
    appearance: AppearanceConfig,
    viewModel: CampusViewModel,
    importing: Boolean,
    onPick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column {
        AppearanceSectionTitle("全局背景照片")
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            SecondaryActionButton(
                text = if (importing) "正在导入…" else "选择照片",
                onClick = onPick,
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
                if (appearance.globalBgImagePath.endsWith(".jpg", ignoreCase = true)) {
                    "当前使用旧版压缩背景，重新选择原图可提高清晰度。"
                } else {
                    "已在本机保存背景，按屏幕尺寸加载。"
                }
            } else if (appearance.glassStyle == GlassStyle.LIQUID_GLASS) {
                "正在使用随主题配色变化的内置背景"
            } else {
                "未设置照片，使用纯色背景"
            },
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
        AppearanceSliderRow(
            label = "背景遮罩强度",
            valueText = "${(appearance.globalScrimAlpha * 100).roundToInt()}%",
            value = appearance.globalScrimAlpha,
            enabled = appearance.globalBgImagePath != null || appearance.glassStyle == GlassStyle.LIQUID_GLASS,
            valueRange = 0f..0.85f,
            onValueChange = { viewModel.previewAppearance(appearance.copy(globalScrimAlpha = it)) },
            onValueChangeFinished = viewModel::commitAppearance,
        )
        AppearanceSliderRow(
            label = "背景模糊强度",
            valueText = "${appearance.globalBgBlurDp.roundToInt()} dp",
            value = appearance.globalBgBlurDp,
            enabled = appearance.globalBgImagePath != null || appearance.glassStyle == GlassStyle.LIQUID_GLASS,
            valueRange = 0f..24f,
            onValueChange = { viewModel.previewAppearance(appearance.copy(globalBgBlurDp = it)) },
            onValueChangeFinished = viewModel::commitAppearance,
        )
        Text(
            text = if (appearance.glassStyle == GlassStyle.LIQUID_GLASS) {
                "页面和玻璃共用同一张背景。降低模糊强度，边缘折射会更明显。"
            } else "照片仅保存在本机，最长边会缩放至 1800 像素以内。",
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
}

@Composable
private fun TimetableOptions(
    appearance: AppearanceConfig,
    viewModel: CampusViewModel,
    importing: Boolean,
    onPick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column {
        AppearanceSectionTitle("课表外观")
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "在课表页右上角点调色板，也可以边查看课表边调整。",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(8.dp))
        TimetableAppearanceControls(
            appearance = appearance,
            importing = importing,
            onPickBackground = onPick,
            onClearBackground = { viewModel.setTimetableBackground(null) },
            onUpdate = { viewModel.updateAppearance(appearance.copy(timetable = it)) },
            onPreview = { viewModel.previewAppearance(appearance.copy(timetable = it)) },
            onFinish = viewModel::commitAppearance,
        )
    }
}
