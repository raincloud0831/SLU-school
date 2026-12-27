package com.slu.campus.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.slu.campus.data.BackgroundImageStore
import com.slu.campus.data.ConfigBackupCodec
import com.slu.campus.data.ConfigImportMode
import com.slu.campus.data.LocalConfigBackup
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.components.ChoicePill
import com.slu.campus.ui.components.PrimaryActionButton
import com.slu.campus.ui.components.SecondaryActionButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val BACKUP_FILE_DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd")

@Composable
fun ConfigBackupDialog(
    state: CampusUiState,
    viewModel: CampusViewModel,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme

    val hasLocalWallpaper = remember(state.appearance.globalBgImagePath, state.appearance.timetable.customBgImagePath) {
        BackgroundImageStore.isUsablePath(context, state.appearance.globalBgImagePath) ||
            BackgroundImageStore.isUsablePath(context, state.appearance.timetable.customBgImagePath)
    }

    var includeWallpapers by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var pendingImport by remember { mutableStateOf<LocalConfigBackup?>(null) }
    var importMode by remember { mutableStateOf(ConfigImportMode.OVERWRITE) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            errorMessage = null
            val result = runCatching {
                val json = viewModel.exportConfigBackupJson(includeWallpapers = includeWallpapers && hasLocalWallpaper)
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                        out.flush()
                    } ?: error("无法写入所选文件")
                }
            }
            busy = false
            result.onSuccess {
                viewModel.notify(
                    if (includeWallpapers && hasLocalWallpaper) "已导出配置与背景图片备份"
                    else "已导出本地配置备份（JSON）",
                )
                onDismiss()
            }.onFailure { err ->
                errorMessage = "导出失败：${err.message ?: "无法写入文件"}"
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            errorMessage = null
            val parsed = runCatching {
                val rawJson = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            total += read
                            if (total > ConfigBackupCodec.MAX_BACKUP_JSON_BYTES) {
                                error("备份文件过大（超过 6 MB 限制）")
                            }
                            out.write(buf, 0, read)
                        }
                        out.toString(Charsets.UTF_8.name())
                    } ?: error("无法读取所选文件")
                }
                viewModel.parseConfigBackupJson(rawJson).getOrThrow()
            }
            busy = false
            parsed.onSuccess { backup ->
                pendingImport = backup
                importMode = ConfigImportMode.OVERWRITE
            }.onFailure { err ->
                errorMessage = err.message ?: "解析备份文件失败，请确认文件格式正确"
            }
        }
    }

    val preview = pendingImport
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Backup,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (preview != null) "确认恢复配置备份" else "配置备份与导入")
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (preview == null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.primaryContainer.copy(alpha = 0.45f),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VerifiedUser,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "备份包含外观、课表自定义教室和时间、设备备注与置顶、提醒、预算和借阅目标。账号凭据、成绩、原始课表和图书检索历史不参与导入导出。分学期设置仅作用于当前喜鹊儿账号，未登录时可暂存和导出，登录目标账号后请重新导入。",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurface,
                            )
                        }
                    }

                    if (hasLocalWallpaper) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "同时打包背景图片",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "将自定义壁纸压缩内嵌到备份中，换机可一键还原",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Switch(
                                checked = includeWallpapers,
                                onCheckedChange = { includeWallpapers = it },
                                enabled = !busy,
                            )
                        }
                    }

                    PrimaryActionButton(
                        text = if (busy) "正在处理…" else "导出配置 JSON",
                        enabled = !busy,
                        leadingIcon = Icons.Rounded.FileUpload,
                        onClick = {
                            val dateTag = LocalDate.now().format(BACKUP_FILE_DATE_FMT)
                            exportLauncher.launch("SLU-Campus-Config-$dateTag.json")
                        },
                    )
                    SecondaryActionButton(
                        text = "从本地文件导入恢复",
                        enabled = !busy,
                        leadingIcon = Icons.Rounded.FileDownload,
                        onClick = {
                            importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                        },
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.surfaceVariant.copy(alpha = 0.55f),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            val timeText = preview.formattedExportTime().ifBlank { "未知时间" }
                            val versionText = preview.appVersionName.ifBlank { "未知版本" }
                            Text(
                                text = "备份摘要（v$versionText · $timeText）",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.primary,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "· 主题配色：${preview.appearance.palette.label} / ${preview.appearance.glassStyle.label}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                text = "· 设备备注 ${preview.deviceAliases.size} 条 · 置顶设备 ${preview.pinnedDeviceMacs.size} 台",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                text = "· 课表自定义教室/时间 ${preview.customCourseOverrideCount} 项",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                text = "· 借阅目标 ${preview.libraryMonthlyGoal} 本/月" +
                                    (preview.monthlyBudgetYuan?.let { " · 月消费预算 ¥$it" } ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                text = if (preview.includesWallpapers) {
                                    "· 内嵌背景图片：包含（将安全恢复到应用私有目录）"
                                } else {
                                    "· 内嵌背景图片：不含（保留本机当前壁纸不变）"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }

                    HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.6f))

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "导入模式",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ConfigImportMode.entries.forEach { mode ->
                                ChoicePill(
                                    text = mode.label,
                                    selected = importMode == mode,
                                    onClick = { importMode = mode },
                                )
                            }
                        }
                        Text(
                            text = importMode.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }

                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.error,
                    )
                }
            }
        },
        confirmButton = {
            if (preview != null) {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        scope.launch {
                            busy = true
                            errorMessage = null
                            val res = runCatching {
                                viewModel.applyConfigBackup(preview, importMode)
                            }
                            busy = false
                            res.onSuccess {
                                onDismiss()
                            }.onFailure { err ->
                                errorMessage = "恢复失败：${err.message ?: "请稍后重试"}"
                            }
                        }
                    },
                ) {
                    Text(if (busy) "正在恢复…" else "确认恢复")
                }
            }
        },
        dismissButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    if (preview != null) {
                        pendingImport = null
                        errorMessage = null
                    } else {
                        onDismiss()
                    }
                },
            ) {
                Text(if (preview != null) "返回" else "关闭")
            }
        },
    )
}
