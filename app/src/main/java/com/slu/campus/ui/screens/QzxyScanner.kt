package com.slu.campus.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.slu.campus.online.parseQzxyQrCode
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.scan.PortraitCaptureActivity

/**
 * One-tap Quzhi device scanner for top-right header buttons. A valid QR payload is sent
 * straight to the same device-info/binding flow used by the "添加设备" screen.
 */
@Composable
fun rememberQzxyScanAction(viewModel: CampusViewModel): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val contents = result.contents
        if (!contents.isNullOrBlank()) {
            val mac = parseQzxyQrCode(contents)
            if (mac == null) {
                viewModel.notify("不是趣智校园设备二维码（应以 KLCXKJ-Water 开头，第三段为 12 位设备 MAC）")
            } else {
                viewModel.clearQzxyDeviceError()
                viewModel.submitDeviceCode(contents)
            }
        }
    }
    return remember(launcher) {
        {
            launcher.launch(
                ScanOptions()
                    .setCaptureActivity(PortraitCaptureActivity::class.java)
                    .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                    .setPrompt("扫描趣智校园设备二维码")
                    .setBeepEnabled(false)
                    .setOrientationLocked(true),
            )
        }
    }
}
