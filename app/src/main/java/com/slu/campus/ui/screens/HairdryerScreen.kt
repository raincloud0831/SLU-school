package com.slu.campus.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.slu.campus.domain.formatClock
import com.slu.campus.domain.formatMoney
import com.slu.campus.domain.formatYuan
import com.slu.campus.online.HairdryerOrder
import com.slu.campus.online.LifeCategory
import com.slu.campus.online.QzxyDeviceInfo
import com.slu.campus.online.WasherMode
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.DetailRoute
import com.slu.campus.ui.components.CampusCard
import com.slu.campus.ui.components.CampusMotion
import com.slu.campus.ui.components.ChoicePill
import com.slu.campus.ui.components.DetailScaffold
import com.slu.campus.ui.components.DeviceAliasDialog
import com.slu.campus.ui.components.EmptyState
import com.slu.campus.ui.components.HeroCardContainer
import com.slu.campus.ui.components.InfoNote
import com.slu.campus.ui.components.LoadingRow
import com.slu.campus.ui.components.PagePadding
import com.slu.campus.ui.components.PrimaryActionButton
import com.slu.campus.ui.components.SecondaryActionButton
import com.slu.campus.ui.components.StatusBadge
import com.slu.campus.ui.components.pressScale
import com.slu.campus.ui.statusKey
import com.slu.campus.ui.theme.heroHairdryerGradient
import kotlinx.coroutines.delay

@Composable
fun HairdryerScreen(
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val colors = MaterialTheme.colorScheme
    val qzxy = state.qzxy
    val session = qzxy.session
    val devices = qzxy.orderedDevicesFor(LifeCategory.HAIR_DRYER)
    val device = qzxy.selectedDevice(LifeCategory.HAIR_DRYER)
    val hairdryer = qzxy.hairdryer
    val order = hairdryer.order
    val busy = hairdryer.busy
    val active = order?.isActive == true
    val bleUnsupported = device?.isBle == true

    var selectedModeId by rememberSaveable { mutableStateOf<Int?>(null) }
    var confirmMode by remember(device?.statusKey) { mutableStateOf<WasherMode?>(null) }
    var showUnbindDialog by remember { mutableStateOf(false) }
    var renameCandidate by remember { mutableStateOf<QzxyDeviceInfo?>(null) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, device?.statusKey, session?.userId, bleUnsupported) {
        if (session != null && device != null && !bleUnsupported) {
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                viewModel.refreshHairdryer()
                viewModel.loadHairdryerModes()
            }
        }
    }
    LaunchedEffect(lifecycleOwner, active, order?.orderNo) {
        if (active) {
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    nowMs = System.currentTimeMillis()
                    delay(1000)
                }
            }
        }
    }
    LaunchedEffect(hairdryer.occupiedMessage, active, hairdryer.refreshedAtMs, device?.isOnline) {
        if (active || hairdryer.occupiedMessage != null || hairdryer.refreshedAtMs == null || device?.isOnline != true) confirmMode = null
    }
    LaunchedEffect(hairdryer.modes) {
        val modes = hairdryer.modes
        if (modes.isNotEmpty() && modes.none { it.modeId == selectedModeId }) {
            selectedModeId = modes.first().modeId
        }
    }

    renameCandidate?.let { target ->
        DeviceAliasDialog(
            device = target,
            qzxy = qzxy,
            onSave = { alias ->
                viewModel.renameDevice(target, alias)
                renameCandidate = null
            },
            onTogglePin = { viewModel.togglePinDevice(target) },
            onDismiss = { renameCandidate = null },
        )
    }

    DetailScaffold(
        title = "吹风",
        onBack = viewModel::closeDetail,
        actions = {
            if (session != null && device != null && !bleUnsupported) {
                if (busy == "refresh") {
                    Box(modifier = Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    }
                } else {
                    IconButton(onClick = { viewModel.refreshHairdryer(true) }, enabled = busy == null) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "刷新吹风机状态")
                    }
                }
            }
        },
    ) {
        when {
            session == null -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(horizontal = PagePadding).padding(top = 40.dp),
                ) {
                    EmptyState(
                        icon = Icons.Rounded.Air,
                        title = "请先登录趣智校园",
                        description = "登录后可绑定联网吹风机、读取吹风套餐并启动。",
                        actionLabel = "去登录",
                        onAction = { viewModel.openDetail(DetailRoute.BindQzxy) },
                    )
                }
            }
            device == null -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(horizontal = PagePadding).padding(top = 40.dp),
                ) {
                    EmptyState(
                        icon = Icons.Rounded.QrCodeScanner,
                        title = "还没有绑定吹风机",
                        description = "扫描吹风机机身上的趣智校园二维码（KLCXKJ-Water,W,…），或输入 12 位设备 MAC，即可读取吹风套餐并启动。",
                        actionLabel = "添加设备",
                        onAction = { viewModel.openDetail(DetailRoute.AddDevice) },
                    )
                }
            }
            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = PagePadding)
                        .padding(top = 8.dp, bottom = 28.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        devices.forEach { item ->
                            ChoicePill(
                                text = qzxy.deviceLabel(item),
                                selected = item.macAddress == device.macAddress,
                                onClick = { viewModel.selectDevice(LifeCategory.HAIR_DRYER, item.macAddress) },
                            )
                        }
                        ChoicePill(
                            text = "添加设备",
                            selected = false,
                            leadingIcon = Icons.Rounded.Add,
                            onClick = { viewModel.openDetail(DetailRoute.AddDevice) },
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))

                    HairdryerHeroCard(
                        device = device,
                        label = qzxy.deviceLabel(device),
                        onEdit = { renameCandidate = device },
                    )
                    Spacer(modifier = Modifier.height(14.dp))

                    if (bleUnsupported) {
                        InfoNote("这台吹风机被标记为蓝牙直连设备。蓝牙直连吹风机暂未验证支持，请使用联网吹风机或趣智校园官方 App。")
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    if (!bleUnsupported) {
                        CampusCard(
                            modifier = Modifier.animateContentSize(
                                animationSpec = tween(CampusMotion.STANDARD_MS, easing = CampusMotion.EaseOut),
                            ),
                            contentPadding = PaddingValues(18.dp),
                        ) {
                            AnimatedContent(
                                targetState = order != null && active,
                                transitionSpec = { CampusMotion.stateCrossfade() },
                                label = "hairdryerActiveState",
                            ) { isRunning ->
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    if (isRunning && order != null) {
                                        HairdryerRunningContent(order = order, nowMs = nowMs)
                                        if (!order.confirmed) {
                                            Spacer(modifier = Modifier.height(10.dp))
                                            InfoNote("启动请求已提交，但尚未确认到订单；请先刷新状态，切勿重复下单。")
                                        }
                                        Spacer(modifier = Modifier.height(16.dp))
                                        PrimaryActionButton(
                                            text = when {
                                                busy == "stop" -> "正在结束并确认结算…"
                                                order.orderNo.isBlank() -> "订单待确认，请先刷新"
                                                else -> "结束吹风"
                                            },
                                            enabled = busy == null && order.orderNo.isNotBlank(),
                                            onClick = { viewModel.stopHairdryer() },
                                            leadingIcon = Icons.Rounded.Air,
                                            containerColor = colors.error,
                                            contentColor = colors.onError,
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        SecondaryActionButton(
                                            text = if (busy == "refresh") "正在刷新…" else "刷新吹风机状态",
                                            enabled = busy == null,
                                            onClick = { viewModel.refreshHairdryer(true) },
                                            leadingIcon = Icons.Rounded.Refresh,
                                        )
                                    } else if (!hairdryer.occupiedMessage.isNullOrBlank()) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = "设备状态",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = colors.onSurfaceVariant,
                                                modifier = Modifier.weight(1f),
                                            )
                                            StatusBadge(
                                                text = "占用中",
                                                containerColor = colors.secondaryContainer,
                                                contentColor = colors.onSecondaryContainer,
                                                showDot = true,
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        if (hairdryer.ownershipUncertain) {
                                            Text(hairdryer.occupiedMessage, style = MaterialTheme.typography.bodyMedium)
                                        } else {
                                            Text(
                                                "他人使用中",
                                                style = MaterialTheme.typography.titleLarge,
                                                color = colors.onSurface,
                                            )
                                            Spacer(Modifier.height(12.dp))
                                            OccupiedHairdryerTime(hairdryer.occupiedUntilMs)
                                        }
                                        Spacer(modifier = Modifier.height(14.dp))
                                        SecondaryActionButton(
                                            text = if (busy == "refresh") "正在刷新…" else "刷新吹风机状态",
                                            enabled = busy == null,
                                            onClick = { viewModel.refreshHairdryer(true) },
                                            leadingIcon = Icons.Rounded.Refresh,
                                        )
                                    } else if (hairdryer.refreshedAtMs == null || !device.isOnline) {
                                        if (busy == "refresh" || busy == "start") {
                                            LoadingRow("正在核对吹风机状态…")
                                        } else {
                                            Text(
                                                if (device.isOnline) "状态待确认" else "设备离线",
                                                style = MaterialTheme.typography.titleLarge,
                                                color = colors.onSurface,
                                            )
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                "暂时无法确认吹风机是否空闲，请刷新后再试。",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = colors.onSurfaceVariant,
                                            )
                                            Spacer(Modifier.height(14.dp))
                                            SecondaryActionButton(
                                                text = "刷新吹风机状态",
                                                enabled = busy == null,
                                                onClick = { viewModel.refreshHairdryer(true) },
                                                leadingIcon = Icons.Rounded.Refresh,
                                            )
                                        }
                                    } else {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = "设备状态",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = colors.onSurfaceVariant,
                                                modifier = Modifier.weight(1f),
                                            )
                                            if (busy != "refresh") {
                                                StatusBadge(
                                                    text = "空闲",
                                                    containerColor = colors.tertiaryContainer,
                                                    contentColor = colors.onTertiaryContainer,
                                                    showDot = true,
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = if (busy == "refresh") "正在读取状态…" else "空闲，可开始吹风",
                                            style = MaterialTheme.typography.titleLarge,
                                            color = colors.tertiary,
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "选择学校下发的吹风套餐并确认后启动；启动结果与结算以服务端订单为准。",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onSurfaceVariant,
                                        )

                                        Spacer(modifier = Modifier.height(16.dp))
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = "吹风套餐",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = colors.onSurface,
                                                modifier = Modifier.weight(1f),
                                            )
                                            if (busy == "modes") {
                                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                        val modes = hairdryer.modes
                                        when {
                                            busy == "modes" && modes.isEmpty() -> {
                                                LoadingRow(text = "正在读取吹风套餐…")
                                            }
                                            modes.isEmpty() -> {
                                                Text(
                                                    text = "暂未获取到吹风套餐；请点击「刷新套餐」重试，或使用趣智校园官方 App。",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = colors.onSurfaceVariant,
                                                )
                                            }
                                            else -> {
                                                modes.forEach { mode ->
                                                    val selected = selectedModeId == mode.modeId
                                                    val interactionSource = remember { MutableInteractionSource() }
                                                    val bgColor by animateColorAsState(
                                                        targetValue = if (selected) colors.primaryContainer.copy(alpha = 0.55f) else colors.surfaceContainerLow,
                                                        animationSpec = tween(CampusMotion.QUICK_MS, easing = CampusMotion.EaseOut),
                                                        label = "hairdryerModeBg",
                                                    )
                                                    val borderColor by animateColorAsState(
                                                        targetValue = if (selected) colors.primary else colors.outlineVariant.copy(alpha = 0.7f),
                                                        animationSpec = tween(CampusMotion.QUICK_MS, easing = CampusMotion.EaseOut),
                                                        label = "hairdryerModeBorder",
                                                    )
                                                    Surface(
                                                        onClick = { if (busy == null) selectedModeId = mode.modeId },
                                                        enabled = busy == null,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(bottom = 8.dp)
                                                            .pressScale(interactionSource, enabled = busy == null, pressedScale = 0.985f),
                                                        shape = RoundedCornerShape(14.dp),
                                                        color = bgColor,
                                                        border = BorderStroke(1.dp, borderColor),
                                                        interactionSource = interactionSource,
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                        ) {
                                                            Column(modifier = Modifier.weight(1f)) {
                                                                Text(
                                                                    text = mode.name,
                                                                    style = MaterialTheme.typography.titleSmall,
                                                                    color = colors.onSurface,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis,
                                                                )
                                                                Spacer(modifier = Modifier.height(2.dp))
                                                                Text(
                                                                    text = buildString {
                                                                        append("时长 ")
                                                                        append(
                                                                            if (mode.durationSeconds > 0) {
                                                                                "${mode.durationMinutes} 分钟（${mode.durationSeconds} 秒）"
                                                                            } else {
                                                                                "以设备为准"
                                                                            },
                                                                        )
                                                                        mode.description?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
                                                                    },
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = colors.onSurfaceVariant,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis,
                                                                )
                                                            }
                                                            Spacer(modifier = Modifier.width(10.dp))
                                                            Text(
                                                                text = formatYuan(mode.priceYuan),
                                                                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                                                fontWeight = FontWeight.Bold,
                                                                color = if (selected) colors.primary else colors.onSurface,
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        if (busy == "start") {
                                            Spacer(modifier = Modifier.height(4.dp))
                                            LoadingRow(text = "正在启动并查询订单结果…")
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                        val selectedMode = modes.firstOrNull { it.modeId == selectedModeId }
                                        PrimaryActionButton(
                                            text = when {
                                                busy == "start" -> "正在启动…"
                                                selectedMode != null ->
                                                    "确认启动 · ${selectedMode.name} · ${formatYuan(selectedMode.priceYuan)}"
                                                else -> "请先选择吹风套餐"
                                            },
                                            enabled = busy == null && selectedMode != null,
                                            onClick = { confirmMode = selectedMode },
                                            leadingIcon = Icons.Rounded.Air,
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            SecondaryActionButton(
                                                text = if (busy == "modes") "刷新中…" else "刷新套餐",
                                                enabled = busy == null,
                                                onClick = { viewModel.loadHairdryerModes(force = true) },
                                                leadingIcon = Icons.Rounded.Refresh,
                                                modifier = Modifier.weight(1f),
                                            )
                                            SecondaryActionButton(
                                                text = if (busy == "refresh") "刷新中…" else "刷新状态",
                                                enabled = busy == null,
                                                onClick = { viewModel.refreshHairdryer(true) },
                                                leadingIcon = Icons.Rounded.Refresh,
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    InfoNote(
                        "联网吹风机的剩余时间仅供参考。使用结束后请刷新确认，结算以平台账单为准。暂不支持蓝牙直连吹风机和独立烘干机。",
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    val canUnbind = busy == null && !active
                    TextButton(
                        onClick = { showUnbindDialog = true },
                        enabled = canUnbind,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LinkOff,
                            contentDescription = null,
                            tint = if (canUnbind) colors.error else colors.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "解绑吹风机",
                            color = if (canUnbind) colors.error else colors.onSurfaceVariant.copy(alpha = 0.5f),
                        )
                    }
                }
            }
        }
    }

    confirmMode?.let { mode ->
        AlertDialog(
            onDismissRequest = { confirmMode = null },
            title = { Text("确认启动吹风机") },
            text = {
                Column {
                    Text("套餐：${mode.name}")
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("价格：${formatYuan(mode.priceYuan)}")
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "时长：" + if (mode.durationSeconds > 0) {
                            "${mode.durationMinutes} 分钟（${mode.durationSeconds} 秒）"
                        } else {
                            "以设备为准"
                        },
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "将向当前设备提交一次启动请求；提交后请等待确认，不要重复点击。套餐到期或点击结束后，以服务端结算结果为准。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmMode = null
                        viewModel.startHairdryer(mode)
                    },
                ) {
                    Text("确认启动")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmMode = null }) { Text("取消") }
            },
        )
    }

    if (showUnbindDialog && device != null) {
        AlertDialog(
            onDismissRequest = { showUnbindDialog = false },
            title = { Text("解绑吹风机") },
            text = { Text("解绑后需要重新扫码绑定才能继续使用，确定解绑「${qzxy.deviceLabel(device)}」吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showUnbindDialog = false
                        viewModel.unbindDevice(device)
                    },
                ) {
                    Text("解绑", color = colors.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showUnbindDialog = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun HairdryerHeroCard(
    device: QzxyDeviceInfo,
    label: String,
    onEdit: () -> Unit,
) {
    val white = Color.White
    HeroCardContainer(
        gradient = heroHairdryerGradient(),
        contentPadding = PaddingValues(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                modifier = Modifier.size(52.dp),
                shape = RoundedCornerShape(17.dp),
                color = white.copy(alpha = 0.2f),
                border = BorderStroke(1.dp, white.copy(alpha = 0.26f)),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Air,
                        contentDescription = null,
                        tint = white,
                        modifier = Modifier.size(27.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleLarge,
                        color = white,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        onClick = onEdit,
                        shape = CircleShape,
                        color = white.copy(alpha = 0.18f),
                        border = BorderStroke(1.dp, white.copy(alpha = 0.24f)),
                    ) {
                        Box(modifier = Modifier.size(26.dp), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "编辑设备备注",
                                tint = white,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "${device.typeLabel} · ${if (device.isOnline) "设备在线" else "设备离线"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = white.copy(alpha = 0.88f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (device.withholdMoney > 0.0) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = white.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, white.copy(alpha = 0.24f)),
                ) {
                    Text(
                        text = "预扣 ¥${formatMoney(device.withholdMoney)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = white,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "SN ${device.snCode} · 编码 ${device.macAddress.take(6)}…${device.macAddress.takeLast(4)}",
            style = MaterialTheme.typography.labelSmall,
            color = white.copy(alpha = 0.78f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun HairdryerRunningContent(order: HairdryerOrder, nowMs: Long) {
    val colors = MaterialTheme.colorScheme
    val remaining = order.remainingSeconds(nowMs)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "吹风中",
            style = MaterialTheme.typography.labelMedium,
            color = colors.primary,
            modifier = Modifier.weight(1f),
        )
        StatusBadge(
            text = "使用中",
            containerColor = colors.primaryContainer,
            contentColor = colors.onPrimaryContainer,
            showDot = true,
        )
    }
    Spacer(modifier = Modifier.height(6.dp))
    Text(
        text = order.modeName.ifBlank { "吹风套餐" },
        style = MaterialTheme.typography.titleLarge,
        color = colors.onSurface,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    Spacer(modifier = Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        HairdryerMetric(
            label = if (order.startedAtMs != null) "预计剩余" else "套餐时长",
            value = when {
                order.modeTimeSeconds <= 0 -> "以设备为准"
                remaining > 0 -> formatClock(remaining)
                else -> "时间已到，请刷新"
            },
            modifier = Modifier.weight(1f),
        )
        HairdryerMetric(
            label = "套餐价格",
            value = if (order.priceYuan > 0.0) formatYuan(order.priceYuan) else "以服务端为准",
            modifier = Modifier.weight(1f),
        )
    }
    Spacer(modifier = Modifier.height(10.dp))
    Text(
        text = "订单 ${order.orderNo.ifBlank { "待确认" }}" +
            if (order.priceYuan > 0.0) " · 预扣 ¥${formatMoney(order.priceYuan)}" else "",
        style = MaterialTheme.typography.labelSmall,
        color = colors.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    if (order.modeTimeSeconds > 0 && remaining <= 0) {
        Spacer(modifier = Modifier.height(8.dp))
        InfoNote("本地预计套餐时间已到，设备可能已自动停机；请点击「刷新吹风机状态」确认结算，不要重复下单。")
    }
}

@Composable
private fun HairdryerMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 17.sp,
                    fontFeatureSettings = "tnum",
                ),
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** This timer only redraws its own text while the detail page is in the foreground. */
@Composable
internal fun OccupiedHairdryerTime(untilMs: Long?, compact: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    if (untilMs == null) {
        Text("设备未提供剩余时间", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        return
    }
    val owner = LocalLifecycleOwner.current
    fun secondsLeft() = ((untilMs - System.currentTimeMillis() + 999) / 1_000).coerceAtLeast(0).toInt()
    var seconds by remember(untilMs) { mutableIntStateOf(secondsLeft()) }
    LaunchedEffect(owner, untilMs, compact) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                seconds = secondsLeft()
                if (seconds == 0) break
                // Overview cards change only when the rounded minute changes.
                val step = if (compact) (seconds - 1) % 60 + 1 else 1
                delay(step * 1000L)
            }
        }
    }
    if (compact) {
        Text(
            text = if (seconds > 0) "预计剩余 ${(seconds + 59) / 60} 分钟" else "已到预计时间，请刷新",
            style = MaterialTheme.typography.labelMedium,
            color = colors.primary,
        )
    } else if (seconds > 0) {
        Text("预计剩余", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Text(
            formatClock(seconds),
            style = MaterialTheme.typography.headlineLarge.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Bold,
            color = colors.primary,
        )
        Text("实际结束时间以设备为准", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    } else {
        Text("预计时间已到，请刷新确认设备状态", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
    }
}
