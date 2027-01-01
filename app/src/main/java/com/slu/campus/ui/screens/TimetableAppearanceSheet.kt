package com.slu.campus.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.slu.campus.data.AppearanceConfig
import com.slu.campus.data.TimetableAppearance
import com.slu.campus.ui.components.PrimaryActionButton
import com.slu.campus.ui.components.TimetableAppearanceControls

@Composable
fun TimetableAppearanceSheet(
    appearance: AppearanceConfig,
    importing: Boolean,
    onPickBackground: () -> Unit,
    onClearBackground: () -> Unit,
    onUpdate: (TimetableAppearance) -> Unit,
    onPreview: (TimetableAppearance) -> Unit,
    onFinish: () -> Unit,
    onDismiss: () -> Unit,
) {
    DisposableEffect(onFinish) { onDispose { onFinish() } }
    val colors = MaterialTheme.colorScheme
    TimetableSheet(onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = 14.dp, bottom = 28.dp),
        ) {
            Text(
                text = "课表外观",
                style = MaterialTheme.typography.titleLarge,
                color = colors.onSurface,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = "调整会实时应用到课表，设置自动保存在本机",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(12.dp))
            TimetableAppearanceControls(
                appearance = appearance,
                importing = importing,
                onPickBackground = onPickBackground,
                onClearBackground = onClearBackground,
                onUpdate = onUpdate,
                onPreview = onPreview,
                onFinish = onFinish,
            )
            Spacer(modifier = Modifier.height(14.dp))
            PrimaryActionButton(
                text = "完成",
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
