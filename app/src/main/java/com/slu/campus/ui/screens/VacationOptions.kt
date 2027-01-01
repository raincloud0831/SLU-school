package com.slu.campus.ui.screens

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.slu.campus.data.AppearanceConfig
import com.slu.campus.data.Vacation
import com.slu.campus.domain.defaultSummer
import com.slu.campus.domain.defaultWinter
import java.time.LocalDate

@Composable
internal fun VacationOptions(config: AppearanceConfig, save: (AppearanceConfig) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("首页假期问候", style = MaterialTheme.typography.titleSmall)
        Text(
            "起止日期均包含在内，只影响问候语。法定节假日优先。",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        VacationField("寒假", config.winterBreak, defaultWinter, config.summerBreak ?: defaultSummer) {
            save(config.copy(winterBreak = it))
        }
        VacationField("暑假", config.summerBreak, defaultSummer, config.winterBreak ?: defaultWinter) {
            save(config.copy(summerBreak = it))
        }
        Text(
            "默认日期参考 2026–2027 学年校历，暑假结束日为预估。自定义日期可跨年，不按年重复。",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun VacationField(
    label: String, saved: Vacation?, fallback: Vacation, other: Vacation, onSave: (Vacation?) -> Unit,
) {
    val dates = saved ?: fallback
    var editing by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick = { editing = true }, modifier = Modifier.fillMaxWidth()) {
        Column {
            Text("$label · " + if (saved == null) "默认" else "自定义")
            Text("${dates.start} 至 ${dates.end}", style = MaterialTheme.typography.bodySmall)
        }
    }
    if (!editing) return
    var start by rememberSaveable { mutableStateOf(dates.start) }
    var end by rememberSaveable { mutableStateOf(dates.end) }
    var pickingStart by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val range = if (start <= end) Vacation(start, end) else null
    val error = when {
        range == null -> "结束日期不能早于开始日期"
        range.overlaps(other) -> "寒假和暑假的日期不能重叠"
        else -> null
    }
    AlertDialog(
        onDismissRequest = { editing = false },
        title = { Text("设置$label") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ pickingStart = true }, Modifier.fillMaxWidth()) { Text("开始日期  $start") }
                OutlinedButton({ pickingStart = false }, Modifier.fillMaxWidth()) { Text("结束日期  $end") }
                if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
                if (saved != null) TextButton(
                    onClick = { onSave(null); editing = false },
                    enabled = !fallback.overlaps(other),
                ) { Text("恢复默认日期") }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(range); editing = false }, enabled = error == null) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = { editing = false }) { Text("取消") } },
    )
    val isStart = pickingStart ?: return
    val context = LocalContext.current
    DisposableEffect(context, isStart) {
        val date = if (isStart) start else end
        val dialog = DatePickerDialog(context, { _, year, month, day ->
            val next = LocalDate.of(year, month + 1, day)
            if (isStart) start = next else end = next
        }, date.year, date.monthValue - 1, date.dayOfMonth)
        dialog.setOnDismissListener { pickingStart = null }
        dialog.show()
        onDispose { dialog.setOnDismissListener(null); dialog.dismiss() }
    }
}
