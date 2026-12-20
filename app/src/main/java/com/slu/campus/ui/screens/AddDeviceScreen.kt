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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Link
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
import com.slu.campus.online.ble.NearbyBleDevice
import com.slu.campus.online.parseQzxyQrCode
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.DetailRoute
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
import com.slu.campus.ui.components.pressScale
import com.slu.campus.ui.scan.PortraitCaptureActivity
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
        scanner?.stop()
        val created = BleScanner(
            context = context.applicationContext,
            onDeviceFound = { device ->
                if (nearbyDevices.none { it.normalizedMac == device.normalizedMac }) {
                    nearbyDevices = nearbyDevices + device
                }
            },
            onFinished = { bleScanning = false },
            onError = {
                bleScanning = false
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

            CampusCard(contentPadding = PaddingValues(18.dp)) {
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
                contentPadding = PaddingValues(18.dp),
            ) {
                Text(
                    text = "附近蓝牙设备",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurface,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "打开手机蓝牙，扫描附近广播 KLCXKJ-Water 的热水器。点击设备后会按趣智校园流程查询并绑定；设备是否使用蓝牙直连由服务端设备信息和你的选择决定。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(12.dp))
                SecondaryActionButton(
                    text = if (bleScanning) "正在扫描附近设备…" else "扫描附近蓝牙设备",
                    enabled = !bleScanning && !adding,
                    onClick = { requestBleScan() },
                    leadingIcon = Icons.Rounded.Bluetooth,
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
                            val interactionSource = remember { MutableInteractionSource() }
                            Surface(
                                onClick = {
                                    scanner?.stop()
                                    bleScanning = false
                                    input = device.normalizedMac
                                    bleError = null
                                    viewModel.clearQzxyDeviceError()
                                    viewModel.submitDeviceCode(device.normalizedMac, fromBle = true)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp)
                                    .pressScale(interactionSource, pressedScale = 0.98f),
                                shape = RoundedCornerShape(14.dp),
                                color = colors.surfaceContainerLow,
                                border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
                                interactionSource = interactionSource,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = device.displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = colors.onSurface,
                                        )
                                        Text(
                                            text = "${device.normalizedMac} · 信号 ${device.rssi} dBm",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onSurfaceVariant,
                                        )
                                    }
                                    Text(
                                        text = if (adding) "查询中…" else "连接",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.primary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))

            CampusCard(contentPadding = PaddingValues(18.dp)) {
                Text(
                    text = "手动输入设备编码",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurface,
                )
                Spacer(modifier = Modifier.height(8.dp))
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
