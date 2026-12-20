package com.slu.campus.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.slu.campus.online.QzxyDeviceInfo
import com.slu.campus.ui.QzxyUiState

/**
 * Shared rename / pin dialog. A blank or unchanged default name falls back to the server name.
 */
@Composable
fun DeviceAliasDialog(
    device: QzxyDeviceInfo,
    qzxy: QzxyUiState,
    onSave: (String) -> Unit,
    onTogglePin: () -> Unit,
    onDismiss: () -> Unit,
) {
    val mac = QzxyDeviceInfo.normalizeMac(device.macAddress)
    val existingAlias = qzxy.deviceAliases[mac].orEmpty()
    var input by remember(mac, existingAlias) { mutableStateOf(existingAlias) }
    val pinned = mac in qzxy.pinnedDeviceMacs
    val colors = MaterialTheme.colorScheme

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("设备备注") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.take(18) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("自定义备注") },
                    placeholder = { Text(device.displayName) },
                    supportingText = { Text("最多 18 个字；留空保存将恢复默认名称") },
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "原名：${device.displayName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = { onSave("") }) {
                        Text("恢复默认")
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    TextButton(onClick = onTogglePin) {
                        Icon(
                            imageVector = if (pinned) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (pinned) "取消置顶" else "置顶显示")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(input) }) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
    )
}
