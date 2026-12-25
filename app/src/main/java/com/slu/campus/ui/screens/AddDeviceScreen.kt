package com.slu.campus.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.slu.campus.online.ble.BleScanner
import com.slu.campus.online.ble.BleSignalStrength
import com.slu.campus.online.ble.NearbyBleDevice
import com.slu.campus.online.ble.mergeNearbyBleDevice
import com.slu.campus.online.QzxyDeviceInfo
import com.slu.campus.online.parseQzxyQrCode
import com.slu.campus.data.Accent
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.DetailRoute
import com.slu.campus.ui.components.AccentIconBox
import com.slu.campus.ui.components.CampusCard
import com.slu.campus.ui.components.CampusMotion
import com.slu.campus.ui.components.DetailScaffold
import com.slu.campus.ui.components.EmptyState
import com.slu.campus.ui.components.HeroCardContainer
import com.slu.campus.ui.components.InfoNote
import com.slu.campus.ui.components.LoadingRow
import com.slu.campus.ui.components.PagePadding
import com.slu.campus.ui.components.PrimaryActionButton
import com.slu.campus.ui.components.SecondaryActionButton
import com.slu.campus.ui.components.StatusBadge
import com.slu.campus.ui.components.pressScale
import com.slu.campus.ui.scan.PortraitCaptureActivity
import com.slu.campus.ui.theme.accentColors
import com.slu.campus.ui.theme.heroTealBlueGradient

@Composable
fun AddDeviceScreen(
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var input by rememberSaveable { mutableStateOf("") }
    val adding = "device" in state.qzxy.loading
    var scanError by remember { mutableStateOf<String?>(null) }
    var bleScanning by remember { mutableStateOf(false) }
    var bleScanCompleted by remember { mutableStateOf(false) }
    var bleError by remember { mutableStateOf<String?>(null) }
    var nearbyDevices by remember { mutableStateOf<List<NearbyBleDevice>>(emptyList()) }
    var scanner by remember { mutableStateOf<BleScanner?>(null) }

    DisposableEffect(Unit) {
        onDispose { scanner?.stop() }
    }

    fun beginBleScan() {
        bleError = null
        scanError = null
        nearbyDevices = emptyList()
        bleScanning = true
        bleScanCompleted = false
        viewModel.clearNearbyBleHints()
        scanner?.stop()
        val created = BleScanner(
            context = context.applicationContext,
            onDeviceFound = { device ->
                nearbyDevices = mergeNearbyBleDevice(nearbyDevices, device)
                viewModel.resolveNearbyBleDeviceLabel(device.normalizedMac)
            },
            onFinished = {
                nearbyDevices = com.slu.campus.online.ble.sortNearbyBleDevices(nearbyDevices)
                bleScanning = false
                bleScanCompleted = true
            },
            onError = {
                bleScanning = false
                bleScanCompleted = true
                bleError = it
            },
        )
        scanner = created
        created.start()
    }

    val blePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        if (grants.isNotEmpty() && grants.values.all { it }) {
            beginBleScan()
        } else {
            bleError = "需要蓝牙权限才能扫描附近设备，可继续使用扫码或手动输入"
        }
    }

    fun requestBleScan() {
        val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        val missing = permissions.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) beginBleScan() else blePermissionLauncher.launch(missing.toTypedArray())
    }

    val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val contents = result.contents
        if (!contents.isNullOrBlank()) {
            val mac = parseQzxyQrCode(contents)
            if (mac == null) {
                scanError = "不是趣智校园设备二维码（应以 KLCXKJ-Water 开头，第三段为 12 位设备 MAC）"
            } else {
                scanError = null
                input = contents
                viewModel.clearQzxyDeviceError()
                viewModel.submitDeviceCode(contents)
            }
        }
    }

    fun launchScan() {
        scanError = null
        val options = ScanOptions()
            .setCaptureActivity(PortraitCaptureActivity::class.java)
            .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            .setPrompt("扫描趣智校园设备二维码")
            .setBeepEnabled(false)
            .setOrientationLocked(true)
        scanLauncher.launch(options)
    }

    fun submitInput() {
        if (input.isNotBlank() && !adding) {
            keyboardController?.hide()
            viewModel.submitDeviceCode(input)
        }
    }

    DetailScaffold(title = "添加设备", onBack = viewModel::closeDetail) {
        if (!state.qzxy.isLoggedIn) {
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = PagePadding).padding(top = 40.dp),
            ) {
                EmptyState(
                    icon = Icons.Rounded.QrCodeScanner,
                    title = "请先登录趣智校园",
                    description = "登录后才能查询并绑定洗澡、喝水、洗衣和吹风设备。",
                    actionLabel = "去登录",
                    onAction = { viewModel.openDetail(DetailRoute.BindQzxy) },
                )
            }
            return@DetailScaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = PagePadding)
                .padding(top = 8.dp, bottom = 28.dp),
        ) {
            HeroCardContainer(
                gradient = heroTealBlueGradient(),
                cornerRadius = 24.dp,
                contentPadding = PaddingValues(18.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        modifier = Modifier.size(48.dp),
                        shape = RoundedCornerShape(16.dp),
                        color = Color.White.copy(alpha = 0.18f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.QrCodeScanner,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "扫码绑定设备",
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "支持洗澡热水器、直饮水机、洗衣机与联网吹风机",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.86f),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))

            CampusCard(contentPadding = PaddingValues(16.dp)) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Surface(
                        modifier = Modifier.size(72.dp),
                        shape = RoundedCornerShape(24.dp),
                        color = colors.primaryContainer.copy(alpha = 0.72f),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.QrCodeScanner,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(36.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "扫描设备机身上的趣智校园二维码",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "二维码通常在热水器、水控器或洗衣机侧面，识别为趣智校园设备码后会自动查询并绑定；失败时可手动重试。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    PrimaryActionButton(
                        text = "打开相机扫码",
                        onClick = { launchScan() },
                        leadingIcon = Icons.Rounded.QrCodeScanner,
                    )
                    scanError?.let { error ->
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.error,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))

            CampusCard(
                modifier = Modifier.animateContentSize(
                    animationSpec = tween(CampusMotion.STANDARD_MS, easing = CampusMotion.EaseOut),
                ),
                contentPadding = PaddingValues(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AccentIconBox(
                        icon = Icons.Rounded.Bluetooth,
                        accent = Accent.CYAN,
                        size = 40.dp,
                        iconSize = 20.dp,
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "附近蓝牙设备",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.onSurface,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "扫描结束后按信号由强到弱排序 · 仅发现趣智校园水控广播",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "数值越大越靠前、信号越强：≥-70 dBm 为绿，-71～-85 dBm 为黄，≤-86 dBm 为红。位置优先显示已绑定备注或服务端设备名称（通常含楼栋、楼层、房间）；广播不含定位信息，未查询到的会标为位置未知。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BleSignalLegendItem("信号强", accentColors(Accent.GREEN).content)
                    BleSignalLegendItem("信号中等", accentColors(Accent.ORANGE).content)
                    BleSignalLegendItem("信号弱", accentColors(Accent.RED).content)
                }
                Spacer(modifier = Modifier.height(12.dp))
                SecondaryActionButton(
                    text = if (bleScanning) "正在扫描附近设备…" else "扫描附近蓝牙设备",
                    enabled = !bleScanning && !adding,
                    onClick = { requestBleScan() },
                    leadingIcon = Icons.AutoMirrored.Rounded.Sort,
                )
                if (bleScanning) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LoadingRow(text = "正在扫描附近蓝牙设备（约 8 秒）…")
                }
                bleError?.let { error ->
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.error,
                    )
                }
                AnimatedVisibility(
                    visible = nearbyDevices.isNotEmpty(),
                    enter = CampusMotion.expandVertical(),
                    exit = CampusMotion.shrinkVertical(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                        nearbyDevices.forEach { device ->
                            val bound = state.qzxy.devices.firstOrNull {
                                QzxyDeviceInfo.normalizeMac(it.macAddress) == device.normalizedMac
                            }
                            NearbyBleDeviceRow(
                                device = device,
                                boundLabel = bound?.let { state.qzxy.deviceLabel(it) },
                                serverLabel = state.qzxy.nearbyBleLabels[device.normalizedMac],
                                binding = adding,
                                onClick = {
                                    scanner?.stop()
                                    bleScanning = false
                                    bleScanCompleted = true
                                    input = device.normalizedMac
                                    bleError = null
                                    viewModel.clearQzxyDeviceError()
                                    viewModel.submitDeviceCode(device.normalizedMac, fromBle = true)
                                },
                            )
                        }
                    }
                }
                if (bleScanCompleted && nearbyDevices.isEmpty() && bleError == null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "扫描完成，附近暂未发现趣智校园水控设备。可靠近设备重试，或使用上方扫码 / 下方手动输入。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))

            CampusCard(contentPadding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AccentIconBox(
                        icon = Icons.Rounded.Link,
                        accent = Accent.INDIGO,
                        size = 40.dp,
                        iconSize = 20.dp,
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "手动输入设备编码",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.onSurface,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "支持 12 位 MAC 或趣智校园二维码内容",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = input,
                    onValueChange = {
                        input = it
                        scanError = null
                        viewModel.clearQzxyDeviceError()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("设备编码或二维码") },
                    placeholder = { Text("如 KLCXKJ-Water,M,AABBCCDDEEFF") },
                    supportingText = { Text("支持 12 位 MAC 或 KLCXKJ-Water,M,<MAC> 格式") },
                    minLines = 1,
                    maxLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    leadingIcon = { Icon(Icons.Rounded.WaterDrop, contentDescription = null) },
                    trailingIcon = {
                        if (input.isNotEmpty()) {
                            IconButton(onClick = {
                                input = ""
                                scanError = null
                                viewModel.clearQzxyDeviceError()
                            }) {
                                Icon(Icons.Rounded.Close, contentDescription = "清除输入")
                            }
                        } else {
                            IconButton(onClick = {
                                val pasted = clipboard.getText()?.text?.trim().orEmpty()
                                if (pasted.isNotEmpty()) {
                                    input = pasted
                                    scanError = null
                                    viewModel.clearQzxyDeviceError()
                                } else {
                                    viewModel.notify("剪贴板为空")
                                }
                            }) {
                                Icon(Icons.Rounded.ContentPaste, contentDescription = "从剪贴板粘贴")
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submitInput() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.primary,
                        unfocusedBorderColor = colors.outlineVariant,
                        focusedContainerColor = colors.surface,
                        unfocusedContainerColor = colors.surface,
                    ),
                )
                val error = state.qzxy.deviceError
                if (error != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.error,
                    )
                }
                if (adding) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LoadingRow(text = "正在向趣智校园查询设备信息…")
                }
                Spacer(modifier = Modifier.height(12.dp))
                SecondaryActionButton(
                    text = if (adding) "正在查询…" else "查询并绑定",
                    enabled = input.isNotBlank() && !adding,
                    onClick = { submitInput() },
                    leadingIcon = Icons.Rounded.Link,
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            InfoNote("设备需要属于当前登录账号所在学校项目。扫码与附近蓝牙设备都会先向趣智校园查询设备信息，以服务端返回的设备类型和序列号为准；支持蓝牙直连的洗澡热水器会自动使用手机蓝牙通道，失败时会提示并切回云端。")
        }
    }
}

@Composable
private fun BleSignalLegendItem(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(modifier = Modifier.size(7.dp), shape = CircleShape, color = color) {}
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun NearbyBleDeviceRow(
    device: NearbyBleDevice,
    boundLabel: String?,
    serverLabel: String?,
    binding: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val signal = device.signalStrength
    val signalAccent = when (signal) {
        BleSignalStrength.STRONG -> accentColors(Accent.GREEN)
        BleSignalStrength.MEDIUM -> accentColors(Accent.ORANGE)
        BleSignalStrength.WEAK -> accentColors(Accent.RED)
    }
    val locationText = when {
        boundLabel != null -> "已绑定 · $boundLabel"
        serverLabel != null -> "位置参考 · $serverLabel"
        else -> "位置未知 · 广播不包含位置，绑定后显示服务端设备名"
    }
    val hasLocation = boundLabel != null || serverLabel != null

    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .pressScale(interactionSource, pressedScale = 0.98f),
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.65f)),
        interactionSource = interactionSource,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier.size(42.dp),
                shape = RoundedCornerShape(14.dp),
                color = signalAccent.container,
                border = BorderStroke(1.dp, signalAccent.content.copy(alpha = 0.28f)),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Bluetooth,
                        contentDescription = null,
                        tint = signalAccent.content,
                        modifier = Modifier.size(21.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(11.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = device.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.onSurface,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = if (binding) "查询中…" else "查询并绑定",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.primary,
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.LocationOn,
                        contentDescription = null,
                        tint = if (hasLocation) colors.primary else colors.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = locationText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hasLocation) colors.onSurface else colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.height(5.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusBadge(
                        text = "${signal.label} · ${device.rssi} dBm",
                        containerColor = signalAccent.container,
                        contentColor = signalAccent.content,
                        showDot = true,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = device.normalizedMac,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
