package com.slu.campus.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Receipt
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slu.campus.domain.formatYuan
import com.slu.campus.online.LifeCategory
import com.slu.campus.online.formatCacheTimestamp
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.DetailRoute
import com.slu.campus.ui.QzxyProjectBill
import com.slu.campus.ui.components.BillRow
import com.slu.campus.ui.components.CampusCard
import com.slu.campus.ui.components.CampusMotion
import com.slu.campus.ui.components.ChoicePill
import com.slu.campus.ui.components.DetailScaffold
import com.slu.campus.ui.components.EmptyState
import com.slu.campus.ui.components.HeroCardContainer
import com.slu.campus.ui.components.InfoNote
import com.slu.campus.ui.components.LoadingRow
import com.slu.campus.ui.components.PagePadding
import com.slu.campus.ui.lifeCategoryIcon
import com.slu.campus.ui.theme.heroTealBlueGradient

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BillsScreen(
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val colors = MaterialTheme.colorScheme
    val qzxy = state.qzxy
    val syncing = "sync" in qzxy.loading
    val loadingBills = syncing || "project_bills" in qzxy.loading
    var selectedCategory by remember { mutableStateOf<LifeCategory?>(null) }

    LaunchedEffect(Unit) {
        if (qzxy.isLoggedIn && qzxy.projectBills.isEmpty() && !loadingBills) {
            if (qzxy.projects.isNotEmpty()) viewModel.loadAllProjectBills(force = true)
            if (!qzxy.billsLoaded) viewModel.refreshQzxy()
        }
    }

    DetailScaffold(
        title = "全部账单",
        onBack = viewModel::closeDetail,
        actions = {
            IconButton(onClick = { viewModel.openDetail(DetailRoute.SpendingStats) }) {
                Icon(Icons.Rounded.BarChart, contentDescription = "消费统计")
            }
            if (qzxy.isLoggedIn) {
                if (loadingBills) {
                    CircularProgressIndicator(
                        modifier = Modifier.padding(end = 12.dp).size(18.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    IconButton(onClick = { viewModel.refreshQzxy() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "刷新账单")
                    }
                }
            }
        },
    ) {
        if (!qzxy.isLoggedIn) {
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = PagePadding).padding(top = 40.dp),
            ) {
                EmptyState(
                    icon = Icons.Rounded.Receipt,
                    title = "请先登录趣智校园",
                    description = "登录后可查看近三个月的洗澡、饮水、洗衣和吹风账单。",
                    actionLabel = "去登录",
                    onAction = { viewModel.openDetail(DetailRoute.BindQzxy) },
                )
            }
            return@DetailScaffold
        }

        val allEntries: List<QzxyProjectBill> = if (qzxy.projectBills.isNotEmpty() ||
            qzxy.session?.projectId in qzxy.projectBillProjectsLoaded
        ) {
            qzxy.projectBills
        } else {
            qzxy.bills.map { QzxyProjectBill("", "", it) }
        }
        val filteredEntries = remember(allEntries, selectedCategory) {
            if (selectedCategory == null) allEntries else allEntries.filter { it.bill.category == selectedCategory }
        }

        PullToRefreshBox(
            isRefreshing = loadingBills,
            onRefresh = { viewModel.refreshQzxy() },
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = PagePadding)
                    .padding(top = 8.dp, bottom = 28.dp)
                    .animateContentSize(
                        animationSpec = tween(CampusMotion.STANDARD_MS, easing = CampusMotion.EaseOut),
                    ),
            ) {
                val incomplete = qzxy.projectBillErrors.isNotEmpty()
                if (incomplete) {
                    InfoNote("部分项目账单同步失败，以下仅显示已获取的数据。${qzxy.projectBillErrors.values.distinct().joinToString("、")}")
                    androidx.compose.material3.TextButton(
                        onClick = { viewModel.loadAllProjectBills(force = true) },
                        enabled = !loadingBills,
                    ) { Text("重新同步账单") }
                }
                HeroCardContainer(
                    gradient = heroTealBlueGradient(),
                    contentPadding = PaddingValues(18.dp),
                ) {
                    val billsStamp = if (qzxy.billsFromCache) formatCacheTimestamp(qzxy.billsUpdatedAtMs) else ""
                    Text(
                        text = buildString {
                            append(if (selectedCategory == null) "近三个月消费汇总" else "近三个月 · ${selectedCategory!!.label}")
                            if (incomplete) append(" · 数据不完整")
                            if (qzxy.billsFromCache) {
                                append(" · 离线缓存")
                                if (billsStamp.isNotBlank()) append(" $billsStamp")
                            }
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.84f),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = if (allEntries.isEmpty() && (incomplete || loadingBills)) "—"
                                else formatYuan(filteredEntries.sumOf { it.bill.amountYuan }),
                            style = MaterialTheme.typography.displayMedium.copy(
                                fontSize = 32.sp,
                                lineHeight = 38.sp,
                                fontFeatureSettings = "tnum",
                            ),
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = "共 ${filteredEntries.size} 笔",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.84f),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ChoicePill(
                        text = "全部 (${allEntries.size})",
                        selected = selectedCategory == null,
                        onClick = { selectedCategory = null },
                    )
                    LifeCategory.entries.forEach { category ->
                        ChoicePill(
                            text = category.label,
                            selected = selectedCategory == category,
                            leadingIcon = lifeCategoryIcon(category),
                            onClick = {
                                selectedCategory = if (selectedCategory == category) null else category
                            },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))

                when {
                    allEntries.isEmpty() && loadingBills -> {
                        CampusCard {
                            LoadingRow(text = "正在同步账单…", modifier = Modifier.padding(vertical = 16.dp))
                        }
                    }
                    allEntries.isEmpty() && incomplete -> Unit
                    allEntries.isEmpty() -> {
                        CampusCard {
                            EmptyState(
                                icon = Icons.Rounded.Receipt,
                                title = "暂无账单记录",
                                description = "完成一次洗澡、饮水、洗衣或吹风后，消费记录会自动出现在这里。",
                            )
                        }
                    }
                    filteredEntries.isEmpty() -> {
                        CampusCard {
                            EmptyState(
                                icon = Icons.Rounded.Receipt,
                                title = "暂无${selectedCategory?.label ?: ""}消费记录",
                                description = "近三个月没有匹配该分类的账单。",
                                actionLabel = "查看全部账单",
                                onAction = { selectedCategory = null },
                            )
                        }
                    }
                    else -> {
                        val grouped = filteredEntries.groupBy { it.bill.consumeDate.take(7).ifBlank { "未知日期" } }
                        grouped.forEach { (month, monthBills) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = monthLabel(month),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = "${monthBills.size} 笔 · ${formatYuan(monthBills.sumOf { it.bill.amountYuan })}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = colors.onSurfaceVariant,
                                )
                            }
                            CampusCard {
                                monthBills.forEachIndexed { index, bill ->
                                    BillRow(
                                        bill = bill.bill,
                                        projectName = bill.projectName.takeIf { it.isNotBlank() },
                                        onClick = {
                                            viewModel.openDetail(
                                                DetailRoute.BillDetail(
                                                    bill = bill.bill,
                                                    projectName = bill.projectName.ifBlank { qzxy.currentProjectName },
                                                ),
                                            )
                                        },
                                    )
                                    if (index != monthBills.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(horizontal = 14.dp),
                                            color = colors.outlineVariant.copy(alpha = 0.65f),
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                InfoNote("此处显示当前账号最近三个月成功同步的项目账单，金额以趣智校园服务端为准。")
            }
        }
    }
}

private fun monthLabel(key: String): String {
    val parts = key.split("-")
    if (parts.size >= 2) {
        val month = parts[1].toIntOrNull()
        if (month != null) return "${parts[0]}年${month}月"
    }
    return if (key == "未知日期") "未知日期" else key
}
