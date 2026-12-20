package com.slu.campus.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.slu.campus.data.AppearanceConfig
import com.slu.campus.data.TimetableAppearance
import com.slu.campus.ui.components.PrimaryActionButton
import com.slu.campus.ui.components.TimetableAppearanceControls

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimetableAppearanceSheet(
    appearance: AppearanceConfig,
    importing: Boolean,
    onPickBackground: () -> Unit,
    onClearBackground: () -> Unit,
    onUpdate: (TimetableAppearance) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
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
