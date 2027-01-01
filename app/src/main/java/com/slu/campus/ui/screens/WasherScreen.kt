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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.LocalLaundryService
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.slu.campus.domain.formatClock
import com.slu.campus.domain.formatMoney
import com.slu.campus.domain.formatYuan
import com.slu.campus.online.LifeCategory
import com.slu.campus.online.QzxyDeviceInfo
import com.slu.campus.online.WasherLastOrder
import com.slu.campus.online.WasherMode
import com.slu.campus.online.WasherStatus
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.DetailRoute
import com.slu.campus.ui.DeviceActivity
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
import com.slu.campus.ui.theme.heroWasherGradient
import com.slu.campus.ui.theme.occupiedBadgeColors
import com.slu.campus.ui.theme.occupiedStatusColor
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WasherScreen(
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val colors = MaterialTheme.colorScheme
    val occupiedBadge = occupiedBadgeColors()
    val occupiedText = occupiedStatusColor()
    val qzxy = state.qzxy
    val session = qzxy.session
    val devices = qzxy.orderedDevicesFor(LifeCategory.WASHER)
    val device = qzxy.selectedDevice(LifeCategory.WASHER)
    val washer = qzxy.washer
    val ownStatus = washer.ownStatus
    val lastOrder = washer.lastOrder
    val ownRunning = washer.activity == DeviceActivity.RUNNING
    val othersRunning = washer.activity == DeviceActivity.OCCUPIED
    val available = device?.isOnline == true && washer.activity == DeviceActivity.IDLE
    val otherOrder = lastOrder?.takeIf { it.isRunning } ?: ownStatus?.takeIf { it.isOtherRunning }?.let { status ->
        WasherLastOrder(
            orderKey = status.orderKey,
            typeName = status.modeName,
            modeTimeSeconds = status.modeTimeSeconds,
            liquidOrderStatus = status.liquidOrderStatus,
            liquidOrderStatusDisplay = status.statusDisplay,
            accountId = status.accountId.takeIf { it.isNotBlank() },
        )
    }

    var selectedModeId by rememberSaveable { mutableStateOf<Int?>(null) }
    var confirmMode by remember(device?.statusKey) { mutableStateOf<WasherMode?>(null) }
    var showUnbindDialog by remember { mutableStateOf(false) }
    var renameCandidate by remember { mutableStateOf<QzxyDeviceInfo?>(null) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, device?.statusKey, session?.userId) {
        if (device != null && session != null) {
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                viewModel.refreshWasher()
                viewModel.loadWasherModes()
                while (true) {
                    delay(60_000L)
                    viewModel.refreshWasher()
                }
            }
        }
    }
    LaunchedEffect(lifecycleOwner, ownRunning, othersRunning, washer.refreshedAtMs) {
        if (ownRunning || (othersRunning && (otherOrder?.consumeDate != null || otherOrder?.remainingSeconds != null || (ownStatus?.remainingSeconds ?: 0) > 0))) {
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    nowMs = System.currentTimeMillis()
                    delay(1000)
                }
            }
        }
    }
    LaunchedEffect(available, washer.busy) {
        if (!available && washer.busy == null) {
            confirmMode = null
        }
    }
    LaunchedEffect(washer.modes) {
        if (washer.modes.isNotEmpty() && washer.modes.none { it.modeId == selectedModeId }) {
            selectedModeId = washer.modes.first().modeId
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
        title = "洗衣",
        onBack = viewModel::closeDetail,
        actions = {
            if (session != null && device != null) {
                if (washer.busy == "refresh") {
                    Box(modifier = Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    }
                } else {
                    IconButton(onClick = { viewModel.refreshWasher(true) }, enabled = washer.busy == null) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "刷新洗衣机状态")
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
                        icon = Icons.Rounded.LocalLaundryService,
                        title = "请先登录趣智校园",
                        description = "登录后可绑定洗衣机、读取洗衣模式并启动。",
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
                        title = "还没有绑定洗衣机",
                        description = "扫描洗衣机上的趣智校园二维码，或输入 12 位设备编码，即可读取洗衣模式并启动。",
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
                                onClick = { viewModel.selectDevice(LifeCategory.WASHER, item.macAddress) },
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
                    WasherHeroCard(
                        device = device,
                        label = qzxy.deviceLabel(device),
                        onEdit = { renameCandidate = device },
                    )
                    Spacer(modifier = Modifier.height(14.dp))

                    if (device.needsBluetoothControl) {
                        InfoNote("该设备被标记为蓝牙设备，云端启动可能不可用；如启动失败请使用趣智校园官方 App。")
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    val visualPhase = if (!device.isOnline && !ownRunning) DeviceActivity.PENDING else washer.activity
                    CampusCard(
                        modifier = Modifier.animateContentSize(
                            animationSpec = tween(CampusMotion.STANDARD_MS, easing = CampusMotion.EaseOut),
                        ),
                        contentPadding = PaddingValues(18.dp),
                    ) {
                        AnimatedContent(
                            targetState = visualPhase,
                            transitionSpec = { CampusMotion.stateCrossfade() },
                            label = "washerPhase",
                        ) { phase ->
                            Column(modifier = Modifier.fillMaxWidth()) {
                                when (phase) {
                                    DeviceActivity.RUNNING -> if (ownStatus != null) {
                                        WasherRunningContent(
                                            status = ownStatus,
                                            refreshedAtMs = washer.refreshedAtMs,
                                            nowMs = nowMs,
                                        )
                                        Spacer(modifier = Modifier.height(16.dp))
                                        SecondaryActionButton(
                                            text = if (washer.busy == "refresh") "正在刷新…" else "刷新洗衣机状态",
                                            onClick = { viewModel.refreshWasher(true) },
                                            enabled = washer.busy == null,
                                            leadingIcon = Icons.Rounded.Refresh,
                                        )
                                    }
                                    DeviceActivity.OCCUPIED -> if (otherOrder != null) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = "设备占用中",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = occupiedText,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.weight(1f),
                                            )
                                            StatusBadge(
                                                text = "他人使用中",
                                                containerColor = occupiedBadge.container,
                                                contentColor = occupiedBadge.content,
                                                showDot = true,
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = "正在被他人使用",
                                            style = MaterialTheme.typography.titleLarge,
                                            color = occupiedText,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "请稍后再来，当前无法启动新的洗衣订单。",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onSurfaceVariant,
                                        )
                                        Spacer(modifier = Modifier.height(14.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            WasherMetric(
                                                label = "使用模式",
                                                value = otherOrder.typeName?.takeIf { it.isNotBlank() } ?: otherOrder.stageText,
                                                modifier = Modifier.weight(1f),
                                            )
                                            val seconds = otherOrder.remainingSeconds ?: ownStatus?.takeIf { it.isOtherRunning }?.remainingSeconds
                                            val estimate = if (seconds != null && seconds > 0) {
                                                val elapsed = ((nowMs - (washer.refreshedAtMs ?: nowMs)) / 1000L).coerceAtLeast(0)
                                                (seconds - elapsed).coerceAtLeast(0).toInt()
                                            } else otherOrder.estimateRemainingSeconds(nowMs)
                                            WasherMetric(
                                                label = "预计剩余",
                                                value = if (estimate > 0) formatClock(estimate) else "以设备为准",
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(16.dp))
                                        SecondaryActionButton(
                                            text = if (washer.busy == "refresh") "正在刷新…" else "刷新洗衣机状态",
                                            onClick = { viewModel.refreshWasher(true) },
                                            enabled = washer.busy == null,
                                            leadingIcon = Icons.Rounded.Refresh,
                                        )
                                    }
                                    DeviceActivity.IDLE -> {
                                        val modes = washer.modes
                                        val selectedMode = modes.firstOrNull { it.modeId == selectedModeId }
                                        StatusBadge(
                                            text = "空闲",
                                            containerColor = colors.tertiaryContainer,
                                            contentColor = colors.onTertiaryContainer,
                                            showDot = true,
                                        )
                                        Spacer(Modifier.height(8.dp))
                                        Text("空闲，可开始洗衣", style = MaterialTheme.typography.titleLarge, color = colors.tertiary)
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            "选择学校下发的洗衣模式并确认后启动；确认启动前会再次核对设备状态。",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onSurfaceVariant,
                                        )
                                        Spacer(modifier = Modifier.height(16.dp))
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = "洗衣模式",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = colors.onSurface,
                                                modifier = Modifier.weight(1f),
                                            )
                                            if (washer.busy == "modes") {
                                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                        when {
                                            washer.busy == "modes" && modes.isEmpty() -> {
                                                LoadingRow(text = "正在读取洗衣模式…")
                                            }
                                            modes.isEmpty() -> {
                                                Text(
                                                    text = "暂未获取到洗衣模式；请点击「刷新套餐」重试，或使用趣智校园官方 App。",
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
                                                        label = "washerModeBg",
                                                    )
                                                    val borderColor by animateColorAsState(
                                                        targetValue = if (selected) colors.primary else colors.outlineVariant.copy(alpha = 0.7f),
                                                        animationSpec = tween(CampusMotion.QUICK_MS, easing = CampusMotion.EaseOut),
                                                        label = "washerModeBorder",
                                                    )
                                                    Surface(
                                                        onClick = { if (washer.busy == null) selectedModeId = mode.modeId },
                                                        enabled = washer.busy == null,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(bottom = 8.dp)
                                                            .pressScale(interactionSource, enabled = washer.busy == null, pressedScale = 0.985f),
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
                                        Spacer(modifier = Modifier.height(8.dp))
                                        PrimaryActionButton(
                                            text = if (selectedMode != null) {
                                                "确认启动 · ${selectedMode.name} · ${formatYuan(selectedMode.priceYuan)}"
                                            } else {
                                                "请先选择洗衣模式"
                                            },
                                            enabled = available && washer.busy == null && !device.needsBluetoothControl && selectedMode != null,
                                            onClick = { if (selectedMode != null) confirmMode = selectedMode },
                                            leadingIcon = Icons.Rounded.LocalLaundryService,
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            SecondaryActionButton(
                                                text = if (washer.busy == "modes") "刷新中…" else "刷新套餐",
                                                enabled = washer.busy == null,
                                                onClick = { viewModel.loadWasherModes() },
                                                leadingIcon = Icons.Rounded.Refresh,
                                                modifier = Modifier.weight(1f),
                                            )
                                            SecondaryActionButton(
                                                text = if (washer.busy == "refresh") "刷新中…" else "刷新状态",
                                                enabled = washer.busy == null,
                                                onClick = { viewModel.refreshWasher(true) },
                                                leadingIcon = Icons.Rounded.Refresh,
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                    }
                                    else -> when (washer.busy) {
                                        "refresh" -> LoadingRow("正在读取洗衣机状态…")
                                        "start" -> LoadingRow("正在核对设备并确认订单…")
                                        else -> {
                                            Text(
                                                if (device.isOnline) DeviceActivity.PENDING.label else "设备离线",
                                                style = MaterialTheme.typography.titleLarge,
                                                color = colors.onSurface,
                                            )
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                washer.refreshFailure ?: "暂时无法确认洗衣机是否空闲，请刷新后再试。",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = colors.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                                if (phase == DeviceActivity.PENDING) {
                                    Spacer(Modifier.height(10.dp))
                                    SecondaryActionButton(
                                        text = "刷新状态",
                                        onClick = { viewModel.refreshWasher(true) },
                                        enabled = washer.busy == null,
                                        leadingIcon = Icons.Rounded.Refresh,
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    InfoNote("洗衣机启动与订单状态均以趣智校园服务端为准。部分学校机型（尤其蓝牙或海尔机型）可能只能使用官方 App，启动失败时请以机器面板为准，本应用不会自动重复下单。")
                    Spacer(modifier = Modifier.height(10.dp))
                    val canUnbind = washer.busy == null && ownStatus?.isRunning != true
                    TextButton(
                        onClick = { showUnbindDialog = true },
                        enabled = canUnbind,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LinkOff,
                            contentDescription = null,
                            tint = if (canUnbind) colors.error else colors.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "解绑此设备",
                            color = if (canUnbind) colors.error else colors.onSurfaceVariant.copy(alpha = 0.5f),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        }
    }

    val pendingMode = confirmMode
    if (pendingMode != null && device != null) {
        AlertDialog(
            onDismissRequest = { confirmMode = null },
            title = { Text("启动洗衣机？") },
            text = {
                Column {
                    Text("设备：${qzxy.deviceLabel(device)}")
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("模式：${pendingMode.name}")
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "价格：¥${formatMoney(pendingMode.priceYuan)}" +
                            if (pendingMode.durationMinutes > 0) " · 约 ${pendingMode.durationMinutes} 分钟" else "",
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "启动后将按所选模式在设备上运行，请确认机器内衣物已放好。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = available && washer.busy == null,
                    onClick = {
                        confirmMode = null
                        viewModel.startWasher(pendingMode)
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
            title = { Text("解绑此设备？") },
            text = { Text("解绑后需要重新扫码才能在本机控制「${qzxy.deviceLabel(device)}」。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showUnbindDialog = false
                        viewModel.unbindDevice(device)
                    },
                ) {
                    Text(text = "解绑", color = colors.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showUnbindDialog = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun WasherHeroCard(
    device: QzxyDeviceInfo,
    label: String,
    onEdit: () -> Unit,
) {
    val white = Color.White
    HeroCardContainer(
        gradient = heroWasherGradient(),
        contentPadding = PaddingValues(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                modifier = Modifier.size(52.dp),
                shape = RoundedCornerShape(17.dp),
                color = white.copy(alpha = 0.18f),
                border = BorderStroke(1.dp, white.copy(alpha = 0.24f)),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.LocalLaundryService,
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
                        color = white.copy(alpha = 0.16f),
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
                    color = white.copy(alpha = 0.86f),
                )
            }
            Surface(
                shape = RoundedCornerShape(50),
                color = white.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, white.copy(alpha = 0.22f)),
            ) {
                Text(
                    text = "预扣 ¥${formatMoney(device.withholdMoney)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = white,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "SN ${device.snCode} · 编码 ${device.macAddress.take(6)}…${device.macAddress.takeLast(4)}",
            style = MaterialTheme.typography.labelSmall,
            color = white.copy(alpha = 0.74f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun WasherRunningContent(
    status: WasherStatus,
    refreshedAtMs: Long?,
    nowMs: Long,
) {
    val colors = MaterialTheme.colorScheme
    Text(
        text = "我的洗衣订单 · 运行中",
        style = MaterialTheme.typography.labelMedium,
        color = colors.primary,
    )
    Spacer(modifier = Modifier.height(6.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = status.modeName?.takeIf { it.isNotBlank() } ?: status.stageText,
            style = MaterialTheme.typography.titleLarge,
            color = colors.onSurface,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.width(8.dp))
        StatusBadge(
            text = "运行中",
            containerColor = colors.primaryContainer,
            contentColor = colors.onPrimaryContainer,
            showDot = true,
        )
    }
    Spacer(modifier = Modifier.height(12.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf("洗涤", "漂洗", "脱水").forEach { stage ->
            val active = status.stageText.contains(stage)
            val stageBg by animateColorAsState(
                targetValue = if (active) colors.primaryContainer else colors.surfaceContainerLow,
                animationSpec = tween(CampusMotion.QUICK_MS, easing = CampusMotion.EaseOut),
                label = "washerStageBg",
            )
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                color = stageBg,
                border = BorderStroke(1.dp, if (active) colors.primary.copy(alpha = 0.35f) else colors.outlineVariant.copy(alpha = 0.45f)),
            ) {
                Text(
                    text = stage,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (active) colors.primary else colors.onSurfaceVariant,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                )
            }
        }
    }
    Spacer(modifier = Modifier.height(14.dp))
    val elapsedSinceRefresh = if (refreshedAtMs != null) {
        ((nowMs - refreshedAtMs) / 1000L).toInt().coerceAtLeast(0)
    } else {
        0
    }
    val remainingNow = if (status.remainingSeconds > 0) {
        (status.remainingSeconds - elapsedSinceRefresh).coerceAtLeast(0)
    } else {
        0
    }
    val remainingText = when {
        status.remainingSeconds > 0 && remainingNow > 0 -> formatClock(remainingNow)
        status.remainingSeconds > 0 -> "即将结束，请刷新"
        else -> "以设备为准"
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        WasherMetric(
            label = "预计剩余",
            value = remainingText,
            modifier = Modifier.weight(1f),
        )
        WasherMetric(
            label = "模式时长",
            value = if (status.modeTimeSeconds > 0) formatClock(status.modeTimeSeconds) else "—",
            modifier = Modifier.weight(1f),
        )
    }
    Spacer(modifier = Modifier.height(10.dp))
    Text(
        text = "状态：${status.stageText} · 订单 ${status.orderKey.ifBlank { "—" }}",
        style = MaterialTheme.typography.labelSmall,
        color = colors.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    Spacer(modifier = Modifier.height(4.dp))
    Text(
        text = "返回首页不会结束订单，请在洗衣结束后及时取衣。倒计时为估算值，以设备实际状态为准。",
        style = MaterialTheme.typography.labelSmall,
        color = colors.onSurfaceVariant,
    )
}

@Composable
private fun WasherMetric(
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
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
