package com.slu.campus.ui.components

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slu.campus.data.Accent
import com.slu.campus.domain.formatCentsYuan
import com.slu.campus.online.formatCacheTimestamp
import com.slu.campus.ui.YktUiState

/**
 * Entry card for the school's 智慧校园一卡通 account. Independent from the Quzhi
 * project wallets; tapping opens the one-card login / balance / recharge page.
 */
@Composable
fun YktSummaryCard(
    ykt: YktUiState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showBreakdown: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    CampusCard(
        onClick = onClick,
        modifier = modifier,
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AccentIconBox(
                icon = Icons.Rounded.CreditCard,
                accent = Accent.ORANGE,
                size = 42.dp,
                iconSize = 21.dp,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "校园一卡通",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurface,
                )
                Spacer(modifier = Modifier.height(2.dp))
                val cacheStamp = formatCacheTimestamp(ykt.balanceUpdatedAtMs)
                val showingCache = ykt.isLoggedIn && ykt.balance != null && ykt.balanceFromCache
                Text(
                    text = when {
                        !ykt.isLoggedIn -> "查询余额 · 一卡通充值"
                        showingCache -> buildString {
                            append("离线缓存")
                            if (cacheStamp.isNotBlank()) append(" · $cacheStamp")
                            if (ykt.balanceError != null) append(" · 联网失败")
                        }
                        ykt.balanceError != null -> ykt.balanceError
                        !ykt.balanceLoaded -> "正在同步一卡通余额…"
                        ykt.balance == null -> "暂未获取到余额，点击查看"
                        else -> listOfNotNull(
                            ykt.session?.userName?.takeIf { it.isNotBlank() },
                            ykt.session?.workNo?.takeIf { it.isNotBlank() },
                        ).joinToString(" · ").ifBlank { "已登录 · 点击查看余额" }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (ykt.balanceError != null && !showingCache) colors.error else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (ykt.isLoggedIn) {
                Spacer(modifier = Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    val loading = "balance" in ykt.loading
                    val value = ykt.balance?.wallet0Cents
                    Text(
                        text = when {
                            loading && value == null -> "…"
                            value != null -> formatCentsYuan(value)
                            else -> "—"
                        },
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 20.sp,
                            fontFeatureSettings = "tnum",
                        ),
                        color = colors.onSurface,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                    Text(
                        text = if (ykt.balanceFromCache && value != null) "大钱包 · 缓存" else "大钱包",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = colors.primaryContainer.copy(alpha = 0.7f),
                ) {
                    Text(
                        text = "去登录",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = colors.onSurfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.size(18.dp),
            )
        }
        if (showBreakdown && ykt.isLoggedIn) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                YktMiniBalance("大钱包", ykt.balance?.wallet0Cents, Modifier.weight(1f))
                YktMiniBalance("补助钱包", ykt.balance?.wallet1Cents, Modifier.weight(1f))
                YktMiniBalance("促销钱包", ykt.balance?.wallet2Cents, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun YktMiniBalance(label: String, cents: Long?, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceContainerLow,
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = colors.onSurfaceVariant,
                maxLines = 1,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = cents?.let(::formatCentsYuan) ?: "—",
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                color = colors.onSurface,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}
