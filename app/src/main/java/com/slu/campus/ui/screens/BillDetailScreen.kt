package com.slu.campus.ui.screens

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slu.campus.data.Accent
import com.slu.campus.domain.formatYuan
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.DetailRoute
import com.slu.campus.ui.billIcon
import com.slu.campus.ui.components.AccentIconBox
import com.slu.campus.ui.components.CampusCard
import com.slu.campus.ui.components.DetailScaffold
import com.slu.campus.ui.components.InfoNote
import com.slu.campus.ui.components.PagePadding
import com.slu.campus.ui.components.SectionHeader
import com.slu.campus.ui.lifeCategoryAccent

@Composable
fun BillDetailScreen(
    route: DetailRoute.BillDetail,
    viewModel: CampusViewModel,
) {
    val colors = MaterialTheme.colorScheme
    val clipboard = LocalClipboardManager.current
    val bill = route.bill
    val category = bill.category
    val accent = category?.let(::lifeCategoryAccent) ?: Accent.ORANGE
    DetailScaffold(
        title = "账单详情",
        onBack = viewModel::closeDetail,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = PagePadding)
                .padding(top = 8.dp, bottom = 28.dp),
        ) {
            CampusCard(contentPadding = PaddingValues(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AccentIconBox(
                        icon = billIcon(category),
                        accent = accent,
                        size = 48.dp,
                        iconSize = 24.dp,
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "消费金额",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = formatYuan(bill.amountYuan),
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontSize = 30.sp,
                                fontFeatureSettings = "tnum",
                            ),
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = bill.displayDescription.ifBlank { "校园消费" },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            SectionHeader(title = "消费记录详情")
            Spacer(modifier = Modifier.height(8.dp))
            CampusCard(contentPadding = PaddingValues(0.dp)) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    DetailInfoRow(
                        label = "所属项目",
                        value = route.projectName.ifBlank { "未标注" },
                    )
                    DetailInfoDivider()
                    DetailInfoRow(
                        label = "消费类型",
                        value = category?.label ?: "其他消费",
                    )
                    if (bill.deviceTypeName.isNotBlank()) {
                        DetailInfoDivider()
                        DetailInfoRow(label = "设备类型", value = bill.deviceTypeName)
                    }
                    if (bill.deviceDescription.isNotBlank()) {
                        DetailInfoDivider()
                        DetailInfoRow(label = "设备 / 地点", value = bill.deviceDescription)
                    }
                    DetailInfoDivider()
                    DetailInfoRow(
                        label = "交易时间",
                        value = bill.consumeDate.ifBlank { "未知时间" },
                    )
                    if (bill.description.isNotBlank()) {
                        DetailInfoDivider()
                        DetailInfoRow(label = "消费说明", value = bill.description)
                    }
                    DetailInfoDivider()
                    DetailInfoRow(
                        label = "订单号",
                        value = bill.orderNo.ifBlank { "—" },
                        onCopy = bill.orderNo.takeIf { it.isNotBlank() }?.let { orderNo ->
                            {
                                clipboard.setText(AnnotatedString(orderNo))
                                viewModel.notify("已复制订单号")
                            }
                        },
                    )
                    DetailInfoDivider()
                    DetailInfoRow(
                        label = "账单编号",
                        value = bill.orderId,
                        onCopy = bill.orderId.takeIf { it.isNotBlank() }?.let { orderId ->
                            {
                                clipboard.setText(AnnotatedString(orderId))
                                viewModel.notify("已复制账单编号")
                            }
                        },
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            InfoNote("以上为该笔消费记录在趣智校园账单接口中返回的详情。金额与扣款结果以服务端账单为准；项目钱包余额与校园一卡通余额相互独立。")
        }
    }
}

@Composable
private fun DetailInfoRow(
    label: String,
    value: String,
    onCopy: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onCopy != null) Modifier.clickable(onClick = onCopy) else Modifier)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                color = colors.onSurface,
            )
        }
        if (onCopy != null) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Rounded.ContentCopy,
                contentDescription = "复制$label",
                tint = colors.primary.copy(alpha = 0.8f),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun DetailInfoDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
    )
}
