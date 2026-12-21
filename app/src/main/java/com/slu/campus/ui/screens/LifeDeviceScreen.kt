package com.slu.campus.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.rounded.Bluetooth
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.slu.campus.domain.formatClock
import com.slu.campus.domain.formatMoney
import com.slu.campus.online.LifeCategory
import com.slu.campus.online.QzxyDeviceInfo
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.DetailRoute
import com.slu.campus.ui.LifeUsageState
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
import com.slu.campus.ui.hasBlePermissions
import com.slu.campus.ui.lifeCategoryActionLabel
import com.slu.campus.ui.lifeCategoryIcon
import com.slu.campus.ui.requiredBlePermissions
import com.slu.campus.ui.theme.heroBlueGradient
import com.slu.campus.ui.theme.heroDrinkingGradient
import kotlinx.coroutines.delay

@Composable
fun LifeDeviceScreen(
    state: CampusUiState,
    viewModel: CampusViewModel,
    category: LifeCategory,
) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    var blePermissionsGranted by remember { mutableStateOf(context.hasBlePermissions()) }
    val blePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val granted = grants.isNotEmpty() && grants.values.all { it }
        blePermissionsGranted = granted
        if (granted) {
            viewModel.refreshLifeUsage(category)
        } else {
            viewModel.notify("需要蓝牙权限才能使用蓝牙直连")
        }
    }
    val qzxy = state.qzxy
    val session = qzxy.session
    val devices = qzxy.orderedDevicesFor(category)
    val device = qzxy.selectedDevice(category)
    val loading = qzxy.loading
    val usageKey = "usage_${category.name}"
    val startKey = "start_${category.name}"
    val stopKey = "stop_${category.name}"
    val loadingUsage = usageKey in loading
    val busyStart = startKey in loading
    val busyStop = stopKey in loading
    val controlBusy = busyStart || busyStop
    val isShower = category == LifeCategory.SHOWER
    val useBle = isShower && device?.shouldUseBluetooth == true
    val bleBusy = useBle && qzxy.ble.connecting
    val bleUnsupported = device?.needsBluetoothControl == true && !isShower
    val usage = qzxy.usage[category] ?: LifeUsageState.Unknown
    val mine = usage as? LifeUsageState.Mine

    var showStartDialog by remember { mutableStateOf(false) }
    var showStopDialog by remember { mutableStateOf(false) }
    var showUnbindDialog by remember { mutableStateOf(false) }
    var renameCandidate by remember { mutableStateOf<QzxyDeviceInfo?>(null) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(device?.macAddress, session?.loginCode, device?.shouldUseBluetooth) {
        if (session != null && device != null) {
            viewModel.refreshLifeUsage(category)
        }
    }
    LaunchedEffect(mine?.order?.orderNo) {
        if (mine != null) {
            while (true) {
                nowMs = System.currentTimeMillis()
                delay(1000)
            }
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
        title = category.label,
        onBack = viewModel::closeDetail,
        actions = {
            if (session != null && device != null) {
                if (loadingUsage) {
                    Box(modifier = Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    }
                } else {
                    IconButton(onClick = { viewModel.refreshLifeUsage(category, announce = true) }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "刷新设备状态")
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
                        icon = lifeCategoryIcon(category),
                        title = "请先登录趣智校园",
                        description = "登录后可绑定设备并远程控制${category.label}。",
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
                        title = "还没有绑定${category.label}设备",
                        description = "扫描设备上的趣智校园二维码，或输入 12 位设备编码，即可在这里远程开关。",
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
                                onClick = { viewModel.selectDevice(category, item.macAddress) },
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

                    if (isShower) {
                        CampusCard(contentPadding = PaddingValues(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "控制方式",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = colors.onSurface,
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = if (useBle) "蓝牙直连 · 手机直接连接设备" else "云端控制 · 通过趣智服务端下发",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant,
                                    )
                                }
                                if (bleBusy) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            val channelLocked = controlBusy || usage is LifeUsageState.Mine || bleBusy
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ChoicePill(
                                    text = "云端控制",
                                    selected = !useBle,
                                    enabled = !channelLocked,
                                    onClick = { viewModel.setShowerChannel(device, useBluetooth = false) },
                                )
                                ChoicePill(
                                    text = "蓝牙直连",
                                    selected = useBle,
                                    enabled = !channelLocked,
                                    onClick = { viewModel.setShowerChannel(device, useBluetooth = true) },
                                )
                            }
                            if (useBle && !blePermissionsGranted) {
                                Spacer(modifier = Modifier.height(10.dp))
                                SecondaryActionButton(
                                    text = "授权蓝牙权限",
                                    onClick = { blePermissionLauncher.launch(requiredBlePermissions().toTypedArray()) },
                                    leadingIcon = Icons.Rounded.Bluetooth,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    DeviceHeroCard(
                        device = device,
                        category = category,
                        label = qzxy.deviceLabel(device),
                        onEdit = { renameCandidate = device },
                    )
                    Spacer(modifier = Modifier.height(14.dp))

                    if (bleUnsupported) {
                        InfoNote("该设备被标记为蓝牙设备，当前仅支持蓝牙直连洗澡热水器；请在趣智校园官方 App 中操作。")
                        Spacer(modifier = Modifier.height(10.dp))
                    } else if (!device.belongsToProject(session.projectId)) {
                        InfoNote("该设备属于其他校园项目，请重新扫码该设备以自动切换项目后重试。")
                        Spacer(modifier = Modifier.height(10.dp))
                    } else if (useBle) {
                        InfoNote("当前使用蓝牙直连：请保持手机蓝牙开启并靠近设备。开阀与关阀由手机连接设备完成，费率包和结算数据由趣智校园服务端下发。")
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                    if (useBle && !qzxy.ble.error.isNullOrBlank()) {
                        InfoNote("蓝牙提示：${qzxy.ble.error}")
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    CampusCard(
                        modifier = Modifier.animateContentSize(
                            animationSpec = tween(CampusMotion.STANDARD_MS, easing = CampusMotion.EaseOut),
                        ),
                        contentPadding = PaddingValues(18.dp),
                    ) {
                        AnimatedContent(
                            targetState = usage,
                            contentKey = { it::class },
                            transitionSpec = { CampusMotion.stateCrossfade() },
                            label = "lifeUsageState",
                        ) { currentUsage ->
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "设备状态",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.onSurfaceVariant,
                                        modifier = Modifier.weight(1f),
                                    )
                                    when (currentUsage) {
                                        is LifeUsageState.Idle -> StatusBadge(
                                            text = "空闲",
                                            containerColor = colors.tertiaryContainer,
                                            contentColor = colors.onTertiaryContainer,
                                            showDot = true,
                                        )
                                        is LifeUsageState.Mine -> StatusBadge(
                                            text = "使用中",
                                            containerColor = colors.primaryContainer,
                                            contentColor = colors.onPrimaryContainer,
                                            showDot = true,
                                        )
                                        is LifeUsageState.Occupied -> StatusBadge(
                                            text = "占用中",
                                            containerColor = colors.secondaryContainer,
                                            contentColor = colors.onSecondaryContainer,
                                            showDot = true,
                                        )
                                        LifeUsageState.Unknown -> Unit
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                when (currentUsage) {
                                    LifeUsageState.Unknown -> {
                                        Text(
                                            text = if (bleBusy || loadingUsage) {
                                                if (useBle) "正在连接蓝牙设备…" else "正在查询设备状态…"
                                            } else {
                                                "状态待确认"
                                            },
                                            style = MaterialTheme.typography.titleLarge,
                                            color = colors.onSurface,
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "请刷新设备状态，确认设备空闲后再开始${category.label}。",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onSurfaceVariant,
                                        )
                                    }
                                    LifeUsageState.Idle -> {
                                        Text(
                                            text = "空闲，可使用",
                                            style = MaterialTheme.typography.titleLarge,
                                            color = colors.tertiary,
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "开始后将下发开阀指令，并按实际用量计费。",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onSurfaceVariant,
                                        )
                                    }
                                    is LifeUsageState.Occupied -> {
                                        Text(
                                            text = "设备占用中",
                                            style = MaterialTheme.typography.titleLarge,
                                            color = colors.secondary,
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = currentUsage.message + "，请稍后再来。",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onSurfaceVariant,
                                        )
                                    }
                                    is LifeUsageState.Mine -> {
                                        Text(
                                            text = "使用中",
                                            style = MaterialTheme.typography.titleLarge,
                                            color = colors.primary,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        val startedAt = currentUsage.startedAtMs
                                        val elapsed = startedAt?.let { ((nowMs - it) / 1000L).toInt().coerceAtLeast(0) }
                                        val remaining = currentUsage.autoDisConSeconds?.let { auto ->
                                            (auto - (elapsed ?: 0)).coerceAtLeast(0)
                                        }
                                        Text(
                                            text = "订单号 ${currentUsage.order.orderNo ?: "—"}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Spacer(modifier = Modifier.height(12.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            UsageMetric(
                                                label = "已用时",
                                                value = elapsed?.let { formatClock(it) } ?: "—",
                                                modifier = Modifier.weight(1f),
                                            )
                                            UsageMetric(
                                                label = "自动关停剩余",
                                                value = remaining?.let { formatClock(it) } ?: "以设备为准",
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                        if (elapsed == null) {
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(
                                                text = "该订单是在其他入口开启的，无法准确计算已用时长，请以订单号与服务端结算为准。",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(16.dp))

                                when (currentUsage) {
                                    is LifeUsageState.Idle -> {
                                        PrimaryActionButton(
                                            text = if (busyStart) "正在开阀并确认…" else lifeCategoryActionLabel(category),
                                            enabled = !controlBusy && !loadingUsage && !bleBusy && !bleUnsupported &&
                                                device.belongsToProject(session.projectId),
                                            onClick = { showStartDialog = true },
                                            leadingIcon = lifeCategoryIcon(category),
                                        )
                                        if (busyStart) {
                                            Spacer(modifier = Modifier.height(6.dp))
                                            LoadingRow(text = "正在下发开阀指令并确认订单…")
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                        SecondaryActionButton(
                                            text = "刷新设备状态",
                                            onClick = { viewModel.refreshLifeUsage(category, announce = true) },
                                            enabled = !controlBusy && !loadingUsage,
                                            leadingIcon = Icons.Rounded.Refresh,
                                        )
                                    }
                                    is LifeUsageState.Mine -> {
                                        PrimaryActionButton(
                                            text = if (busyStop) "正在关阀并确认…" else "结束${category.label}",
                                            enabled = !controlBusy,
                                            onClick = { showStopDialog = true },
                                            containerColor = colors.error,
                                            contentColor = colors.onError,
                                        )
                                        if (busyStop) {
                                            Spacer(modifier = Modifier.height(6.dp))
                                            LoadingRow(text = "正在关阀并等待设备状态确认…")
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                        SecondaryActionButton(
                                            text = "刷新设备状态",
                                            onClick = { viewModel.refreshLifeUsage(category, announce = true) },
                                            enabled = !controlBusy && !loadingUsage,
                                            leadingIcon = Icons.Rounded.Refresh,
                                        )
                                    }
                                    else -> {
                                        PrimaryActionButton(
                                            text = if (loadingUsage) "正在查询…" else "刷新设备状态",
                                            enabled = !controlBusy && !loadingUsage,
                                            onClick = { viewModel.refreshLifeUsage(category, announce = true) },
                                            leadingIcon = Icons.Rounded.Refresh,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    InfoNote(
                        if (useBle) {
                            "蓝牙通道的费率与结算数据来自趣智校园服务端。关阀后会自动采集消费数据并上传；如结算未完成，下次靠近设备刷新时会自动结清。请勿在未确认关阀时直接离开。"
                        } else {
                            "费用与订单以趣智校园服务端为准。若关阀后状态未确认，请停留在本页并点击“刷新设备状态”，不要重复开阀。"
                        },
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    val canUnbind = !controlBusy && mine == null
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

    if (showStartDialog && device != null) {
        AlertDialog(
            onDismissRequest = { showStartDialog = false },
            title = { Text("开始${category.label}？") },
            text = {
                Text("将在「${qzxy.deviceLabel(device)}」上下发开阀指令。开启后按实际用量计费，请确认设备已连接好再开始。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showStartDialog = false
                        viewModel.startLifeWater(category)
                    },
                ) {
                    Text("确认开启")
                }
            },
            dismissButton = {
                TextButton(onClick = { showStartDialog = false }) { Text("取消") }
            },
        )
    }
    if (showStopDialog && device != null) {
        AlertDialog(
            onDismissRequest = { showStopDialog = false },
            title = { Text("结束${category.label}？") },
            text = {
                Text(
                    if (useBle) {
                        "将通过蓝牙关闭设备，并采集消费数据上传趣智校园结算；请保持手机靠近设备，结算结果以服务端为准。"
                    } else {
                        "关阀后将按实际用量结算，结算结果可能需要几秒钟同步。"
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showStopDialog = false
                        viewModel.stopLifeWater(category)
                    },
                ) {
                    Text(text = "确认结束", color = colors.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showStopDialog = false }) { Text("取消") }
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
private fun DeviceHeroCard(
    device: QzxyDeviceInfo,
    category: LifeCategory,
    label: String,
    onEdit: () -> Unit,
) {
    val white = Color.White
    val gradient = when (category) {
        LifeCategory.DRINKING -> heroDrinkingGradient()
        else -> heroBlueGradient()
    }
    HeroCardContainer(
        gradient = gradient,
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
                        imageVector = lifeCategoryIcon(category),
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
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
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
private fun UsageMetric(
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
            )
        }
    }
}
