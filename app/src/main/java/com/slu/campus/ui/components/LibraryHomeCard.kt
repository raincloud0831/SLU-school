package com.slu.campus.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slu.campus.data.Accent
import com.slu.campus.domain.calculateMonthlyBorrowProgress
import com.slu.campus.domain.libraryDueStatus
import com.slu.campus.online.formatCacheTimestamp
import com.slu.campus.ui.LibraryUiState
import java.time.LocalDate

/**
 * Home dashboard card for the library: one compact summary row plus a secondary "馆藏检索"
 * action. Login is opened only when the user taps the card; no credentials are prefetched.
 */
@Composable
fun LibraryHomeCard(
    library: LibraryUiState,
    onOpen: () -> Unit,
    onSearch: () -> Unit,
    onLogin: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val today = LocalDate.now()
    val checking = library.loansLoading || (library.hasSavedSession && !library.sessionChecked)
    val expired = library.hasSavedSession && library.sessionChecked && !library.sessionValid
    val showingOfflineCache = !library.sessionValid && library.loansFromCache &&
        (library.loans.isNotEmpty() || library.history.isNotEmpty())
    val cacheStamp = formatCacheTimestamp(library.loansUpdatedAtMs)
    val nearest = library.loans.minByOrNull { it.dueLocalDate ?: LocalDate.MAX }
    val nearestStatus = nearest?.let { libraryDueStatus(it, today) }
    val hasHistoryBasis = library.historyLoaded || library.history.isNotEmpty()
    val monthlyProgress = calculateMonthlyBorrowProgress(
        loans = library.loans,
        history = library.history,
        goal = library.monthlyBorrowGoal,
        includesHistory = hasHistoryBasis,
        includeAllUnreturned = library.goalIncludeUnreturned,
    )
    val subtitle = when {
        checking -> "正在同步借阅信息…"
        library.sessionValid && library.loans.isEmpty() -> "当前没有借阅中的图书"
        library.sessionValid -> "馆藏检索 · 续借 · 到期提醒"
        showingOfflineCache -> "离线缓存${if (cacheStamp.isNotBlank()) " · $cacheStamp" else ""} · 仅查看"
        !library.loansError.isNullOrBlank() -> "借阅同步失败，可重试或重新登录"
        expired -> "登录已失效，点击重新登录"
        else -> "连接 WebVPN 后查看借阅、续借与到期提醒"
    }

    CampusCard(modifier = modifier) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AccentIconBox(
                    icon = Icons.Rounded.MenuBook,
                    accent = Accent.INDIGO,
                    size = 40.dp,
                    iconSize = 20.dp,
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "图书馆借阅",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onSurface,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (library.sessionValid) {
                    TextButton(
                        onClick = onSearch,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        Text("馆藏", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                color = colors.outlineVariant.copy(alpha = 0.65f),
            )
            when {
                checking -> Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(9.dp))
                    Text(
                        text = if (library.loansLoaded) "正在刷新借阅信息…" else "正在验证图书馆登录…",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                library.sessionValid || showingOfflineCache -> Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpen)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        if (library.loans.isEmpty()) {
                            Text(
                                text = "当前暂无未还图书",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = colors.onSurface,
                            )
                        } else {
                            val overdueCount = library.loans.count { (libraryDueStatus(it, today)?.overdue == true) }
                            Text(
                                text = buildString {
                                    append("当前借阅 ${library.loans.size} 本")
                                    if (showingOfflineCache) append("（缓存）")
                                    if (nearestStatus != null) append(" · ${nearestStatus.label}")
                                    if (overdueCount > 0 && nearestStatus?.overdue != true) append(" · $overdueCount 本超期")
                                },
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFeatureSettings = "tnum",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                ),
                                color = if (nearestStatus?.overdue == true || overdueCount > 0) colors.error else colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (nearest != null) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "最近应还 ${nearest.dueDate.ifBlank { "—" }} · 《${nearest.title}》",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        val progressText = when {
                            library.historyLoading && !hasHistoryBasis -> "正在汇总本月借阅进度…"
                            monthlyProgress.completed ->
                                "本月已借 ${monthlyProgress.borrowedCount}/${monthlyProgress.goal} 本 · 已达标"
                            else ->
                                "本月已借 ${monthlyProgress.borrowedCount}/${monthlyProgress.goal} 本 · 还差 ${monthlyProgress.remainingCount} 本未借"
                        }
                        Text(
                            text = progressText,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFeatureSettings = "tnum",
                                fontWeight = FontWeight.Medium,
                            ),
                            color = when {
                                library.historyLoading && !hasHistoryBasis -> colors.onSurfaceVariant
                                monthlyProgress.completed -> colors.primary
                                else -> colors.tertiary
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    if (showingOfflineCache) {
                        TextButton(
                            onClick = onRetry,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text("重试", style = MaterialTheme.typography.labelMedium)
                        }
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = colors.onSurfaceVariant.copy(alpha = 0.65f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                !library.loansError.isNullOrBlank() -> Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = library.loansError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onRetry) { Text("重试") }
                    TextButton(onClick = onLogin) { Text("登录") }
                }
                else -> Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onLogin)
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (expired) "需要重新验证图书馆登录" else "使用学校 WebVPN 登录图书馆",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = colors.primaryContainer,
                    ) {
                        Text(
                            text = if (expired) "重新登录" else "去登录",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
    }
}
