package com.slu.campus.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.slu.campus.BuildConfig
import com.slu.campus.online.AppUpdateApi
import com.slu.campus.online.UpdateSource
import com.slu.campus.ui.AppUpdateUiState
import java.io.File

@Composable
fun AppUpdateDialog(
    state: AppUpdateUiState,
    onDismiss: () -> Unit,
    onIgnoreVersion: () -> Unit,
    onDownloadAndInstall: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    val info = state.info ?: return
    val colors = MaterialTheme.colorScheme
    val hasDownloadedApk = state.downloadedApkPath?.let { File(it).exists() } == true

    AlertDialog(
        onDismissRequest = { if (!state.downloading) onDismiss() },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    modifier = Modifier.size(36.dp),
                    shape = RoundedCornerShape(11.dp),
                    color = colors.primaryContainer,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SystemUpdate,
                        contentDescription = null,
                        tint = colors.onPrimaryContainer,
                        modifier = Modifier.padding(8.dp),
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = if (info.hasUpdate) "发现新版本 v${info.latestVersionName}" else "版本检查",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    )
                    Text(
                        text = "当前 v${BuildConfig.VERSION_NAME} → 最新 v${info.latestVersionName}" +
                            (info.pgyerBuildNumber?.let { " (Build $it)" }.orEmpty()),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusBadge(
                        text = info.source.label,
                        containerColor = if (info.source == UpdateSource.PGYER) {
                            colors.tertiaryContainer
                        } else {
                            colors.secondaryContainer
                        },
                        contentColor = if (info.source == UpdateSource.PGYER) {
                            colors.onTertiaryContainer
                        } else {
                            colors.onSecondaryContainer
                        },
                    )
                    val meta = listOf(info.fileSizeText, info.publishedAt)
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                    if (meta.isNotBlank()) {
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }

                if (info.fallbackUsed) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = colors.secondaryContainer.copy(alpha = 0.55f),
                    ) {
                        Text(
                            text = "蒲公英更新源暂时无法连接，已自动切换至 GitHub 备用源。",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    }
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = colors.surfaceContainerLow,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp),
                    ) {
                        Text(
                            text = "更新说明",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.onSurface,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = info.releaseNotes.ifBlank { "包含体验优化与问题修复，建议更新至最新版本。" },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }

                if (state.downloading) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val progress = state.downloadProgress
                        if (progress != null) {
                            LinearProgressIndicator(
                                progress = { progress.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        val progressLabel = buildString {
                            append("正在下载安装包")
                            if (progress != null) {
                                append(" ${(progress * 100f).toInt()}%")
                            }
                            if (state.downloadedBytes > 0L) {
                                append(" · ${AppUpdateApi.formatBytes(state.downloadedBytes)}")
                                if (state.totalBytes > 0L) {
                                    append(" / ${AppUpdateApi.formatBytes(state.totalBytes)}")
                                }
                            }
                        }
                        Text(
                            text = progressLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.primary,
                        )
                    }
                }

                if (!state.downloadError.isNullOrBlank()) {
                    Text(
                        text = state.downloadError,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.error,
                    )
                }

                // Secondary browser fallback / mirror button
                if (info.directApkUrl != null) {
                    OutlinedButton(
                        onClick = { onOpenUrl(info.downloadPageUrl) },
                        enabled = !state.downloading,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("浏览器打开下载页")
                    }
                } else {
                    OutlinedButton(
                        onClick = { onOpenUrl(AppUpdateApi.GITHUB_RELEASES_PAGE_URL) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("GitHub Releases 备用下载")
                    }
                }
            }
        },
        confirmButton = {
            if (state.downloading) {
                TextButton(onClick = onCancelDownload) {
                    Text("取消下载", color = colors.error)
                }
            } else if (info.directApkUrl != null) {
                Button(
                    onClick = onDownloadAndInstall,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(if (hasDownloadedApk) "立即安装" else "立即下载安装")
                }
            } else {
                Button(
                    onClick = { onOpenUrl(info.downloadPageUrl) },
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("前往蒲公英更新")
                }
            }
        },
        dismissButton = {
            if (!state.downloading) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (info.hasUpdate) {
                        TextButton(onClick = onIgnoreVersion) { Text("忽略此版") }
                    }
                    TextButton(onClick = onDismiss) { Text("稍后") }
                }
            }
        },
    )
}
