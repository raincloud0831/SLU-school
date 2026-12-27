package com.slu.campus.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slu.campus.domain.DailySpendingPoint
import com.slu.campus.domain.MonthlyBudgetProgress
import com.slu.campus.domain.QzxySpendingEntry
import com.slu.campus.domain.SpendingAnalytics
import com.slu.campus.domain.SpendingPeriod
import com.slu.campus.domain.SpendingSourceFilter
import com.slu.campus.domain.SpendingSummary
import com.slu.campus.domain.formatCentsYuan
import com.slu.campus.online.formatCacheTimestamp
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.DetailRoute
import com.slu.campus.ui.components.CampusCard
import com.slu.campus.ui.components.CampusMotion
import com.slu.campus.ui.components.ChoicePill
import com.slu.campus.ui.components.DetailScaffold
import com.slu.campus.ui.components.EmptyState
import com.slu.campus.ui.components.HeroCardContainer
import com.slu.campus.ui.components.InfoNote
import com.slu.campus.ui.components.PagePadding
import com.slu.campus.ui.theme.accentColors
import com.slu.campus.ui.theme.heroTealBlueGradient
import com.slu.campus.ui.theme.isDarkSurface
import java.time.LocalDate
import java.util.Locale

@Composable
fun SpendingStatsScreen(
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val colors = MaterialTheme.colorScheme
    val dark = isDarkSurface()
    val qzxy = state.qzxy
    val ykt = state.ykt
    val today = LocalDate.now()

    val qzxyEntries = remember(qzxy.projectBills, qzxy.bills, qzxy.currentProjectName, qzxy.session?.projectId, qzxy.projectBillProjectsLoaded) {
        if (qzxy.projectBills.isNotEmpty() || qzxy.session?.projectId in qzxy.projectBillProjectsLoaded) {
            qzxy.projectBills.map { QzxySpendingEntry(it.bill, it.projectName) }
        } else {
            qzxy.bills.map { QzxySpendingEntry(it, qzxy.currentProjectName) }
        }
    }

    LaunchedEffect(qzxy.isLoggedIn, qzxy.projectsLoaded, ykt.isLoggedIn, ykt.session?.token) {
        if (qzxy.isLoggedIn) {
            if (!qzxy.projectsLoaded) viewModel.loadQzxyProjects()
            if (qzxy.projects.isNotEmpty() && qzxy.projectBills.isEmpty() && "project_bills" !in qzxy.loading) {
                viewModel.loadAllProjectBills(force = true)
            }
            if (qzxy.bills.isEmpty() && qzxy.wallet == null && "sync" !in qzxy.loading) {
                viewModel.refreshQzxy()
            }
        }
        if (ykt.isLoggedIn) {
            if (ykt.tradesDays < SpendingPeriod.QUARTER.days) {
                viewModel.selectYktTradeDays(SpendingPeriod.QUARTER.days)
            } else {
                viewModel.loadYktTrades()
            }
        }
    }

    val sourceOptions = remember(ykt.isLoggedIn, qzxy.isLoggedIn) {
        buildList {
            add(SpendingSourceFilter.ALL)
            if (ykt.isLoggedIn) add(SpendingSourceFilter.YKT)
            if (qzxy.isLoggedIn) add(SpendingSourceFilter.QZXY)
        }
    }
    var periodName by rememberSaveable { mutableStateOf(SpendingPeriod.MONTH.name) }
    var sourceName by rememberSaveable { mutableStateOf(SpendingSourceFilter.ALL.name) }
    val period = runCatching { SpendingPeriod.valueOf(periodName) }.getOrDefault(SpendingPeriod.MONTH)
    val requestedSource = runCatching { SpendingSourceFilter.valueOf(sourceName) }.getOrDefault(SpendingSourceFilter.ALL)
    val source = if (requestedSource in sourceOptions) requestedSource else SpendingSourceFilter.ALL
    val summary = remember(qzxyEntries, ykt.trades, source, period, today) {
        SpendingAnalytics.summarize(
            qzxyEntries = qzxyEntries,
            yktTrades = ykt.trades,
            sourceFilter = source,
            period = period,
            today = today,
        )
    }
    val budget = remember(qzxyEntries, ykt.trades, state.monthlyBudgetYuan, today) {
        SpendingAnalytics.monthlyBudgetProgress(qzxyEntries, ykt.trades, state.monthlyBudgetYuan, today)
    }
    var showBudgetDialog by remember { mutableStateOf(false) }
    var selectedBarIndex by remember { mutableIntStateOf(-1) }
    var selectedCategoryId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(period, source) {
        selectedBarIndex = -1
        selectedCategoryId = null
    }
    val yktLoading = "trades" in ykt.loading
    val qzxyLoading = "project_bills" in qzxy.loading || "sync" in qzxy.loading
    val rangeIncomplete = ykt.tradesDataDays < ykt.tradesDays
    val yktIncomplete = ykt.isLoggedIn && (
        rangeIncomplete || ykt.tradesError != null || ykt.tradesTotal > ykt.trades.size ||
            (yktLoading && ykt.tradesUpdatedAtMs == null)
        )
    val qzxyIncomplete = qzxy.isLoggedIn && qzxy.projectBillErrors.isNotEmpty()
    val summaryIncomplete = (source != SpendingSourceFilter.QZXY && yktIncomplete) ||
        (source != SpendingSourceFilter.YKT && qzxyIncomplete)
    val noReliableRows = summaryIncomplete && summary.transactionCount == 0

    DetailScaffold(
        title = "消费统计",
        onBack = viewModel::closeDetail,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .testTag("spendingScroll")
                .verticalScroll(rememberScrollState())
                .padding(horizontal = PagePadding)
                .padding(top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if ((qzxy.billsFromCache && qzxyEntries.isNotEmpty()) || (ykt.tradesFromCache && ykt.trades.isNotEmpty())) {
                val latestTs = maxOf(
                    if (qzxy.billsFromCache) qzxy.billsUpdatedAtMs ?: 0L else 0L,
                    if (ykt.tradesFromCache) ykt.tradesUpdatedAtMs ?: 0L else 0L,
                ).takeIf { it > 0L }
                val stamp = formatCacheTimestamp(latestTs)
                InfoNote(
                    buildString {
                        append("当前展示包含离线账单快照")
                        if (stamp.isNotBlank()) append("（更新于 $stamp）")
                        append("，联网后进入账单页或下拉刷新可同步最新消费。")
                    },
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SpendingPeriod.entries.forEach { option ->
                    ChoicePill(
                        text = option.label,
                        selected = option == period,
                        onClick = { periodName = option.name },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                sourceOptions.forEach { option ->
                    ChoicePill(
                        text = option.label,
                        selected = option == source,
                        onClick = { sourceName = option.name },
                    )
                }
            }
            if (qzxyLoading || yktLoading) {
                Text(
                    text = "正在同步账单数据…",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            if (ykt.isLoggedIn && (ykt.tradesError != null || rangeIncomplete)) {
                CampusCard(contentPadding = PaddingValues(14.dp)) {
                    InfoNote(
                        buildString {
                            ykt.tradesError?.let { append("一卡通账单同步失败（$it）。") }
                            if (ykt.tradesUpdatedAtMs == null) {
                                append("暂无可用的一卡通账单。")
                            } else {
                                append("一卡通暂时只统计上次同步的近 ${ykt.tradesDataDays} 天记录。")
                            }
                            append("合计和预算可能不完整。")
                        },
                    )
                    TextButton(
                        onClick = { viewModel.loadYktTrades(force = true) },
                        enabled = !yktLoading,
                    ) {
                        Text(if (yktLoading) "正在同步…" else "重试同步一卡通账单")
                    }
                }
            }
            if (ykt.isLoggedIn && ykt.tradesTotal > ykt.trades.size) {
                CampusCard(contentPadding = PaddingValues(14.dp)) {
                    InfoNote(
                        "一卡通已加载 ${ykt.trades.size}/${ykt.tradesTotal} 笔记录（仍有 ${ykt.tradesTotal - ykt.trades.size} 笔未加载），当前合计与月度预算仅覆盖已加载数据。",
                    )
                    if (!ykt.tradesFromCache) {
                        Spacer(modifier = Modifier.height(6.dp))
                        TextButton(
                            onClick = viewModel::loadMoreYktTrades,
                            enabled = !yktLoading,
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                        ) {
                            Text(if (yktLoading) "正在继续加载…" else "继续加载剩余账单")
                        }
                    }
                }
            }
            if (qzxy.isLoggedIn && qzxy.projectBillErrors.isNotEmpty()) {
                CampusCard(contentPadding = PaddingValues(14.dp)) {
                    InfoNote(
                        "趣智校园部分账单同步未完成：${qzxy.projectBillErrors.values.distinct().joinToString("；")}",
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(
                        onClick = { viewModel.loadAllProjectBills(force = true) },
                        enabled = !qzxyLoading,
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                    ) {
                        Text(if (qzxyLoading) "正在重试…" else "重试同步缺失月份")
                    }
                }
            }

            if (noReliableRows) {
                InfoNote("所选范围的账单尚未同步完整，暂不显示支出和预算统计。")
            } else {
                StatsHero(
                    summary = summary,
                    period = period,
                    source = source,
                    budget = budget,
                    partial = summaryIncomplete,
                    budgetIncomplete = yktIncomplete || qzxyIncomplete,
                    onEditBudget = { showBudgetDialog = true },
                )
            }

            if (!qzxy.isLoggedIn || !ykt.isLoggedIn) {
                if (!qzxy.isLoggedIn) {
                    LoginGuideCard(
                        title = "登录趣智校园",
                        subtitle = "登录后统计洗澡 / 喝水 / 洗衣 / 吹风消费",
                        onClick = { viewModel.openDetail(DetailRoute.BindQzxy) },
                    )
                }
                if (!ykt.isLoggedIn) {
                    LoginGuideCard(
                        title = "登录校园一卡通",
                        subtitle = "登录后统计食堂 / 超市等一卡通消费",
                        onClick = { viewModel.openDetail(DetailRoute.Ykt) },
                    )
                }
            }

            if (!qzxy.isLoggedIn && !ykt.isLoggedIn) {
                CampusCard {
                    EmptyState(
                        icon = Icons.Rounded.BarChart,
                        title = "还没有可统计的账单",
                        description = "请先登录趣智校园或校园一卡通。看板只展示已同步的真实记录，不会估算或伪造消费。",
                    )
                }
            } else if (!noReliableRows) {
                TrendChartCard(
                    summary = summary,
                    period = period,
                    selectedIndex = selectedBarIndex,
                    onSelectIndex = { selectedBarIndex = it },
                )
                CategoryRingCard(
                    summary = summary,
                    selectedId = selectedCategoryId,
                    onSelectCategory = { id ->
                        selectedCategoryId = if (selectedCategoryId == id) null else id
                    },
                )
                TopPlacesCard(summary)
            }

            InfoNote(
                "数据统计自已同步的趣智校园与校园一卡通记录；两大钱包余额相互独立，一卡通中的「用水支出」属于划转至洗浴钱包，已自动排除以避免重复统计。切换来源只影响看板筛选，月度预算始终统计两类已同步记录的自然月支出；金额以官方账单为准。",
            )
        }
    }

    if (showBudgetDialog) {
        BudgetDialog(
            currentYuan = state.monthlyBudgetYuan,
            onSave = { yuan ->
                viewModel.setMonthlyBudget(yuan)
                showBudgetDialog = false
            },
            onDismiss = { showBudgetDialog = false },
        )
    }
}

@Composable
private fun StatsHero(
    summary: SpendingSummary,
    period: SpendingPeriod,
    source: SpendingSourceFilter,
    budget: MonthlyBudgetProgress?,
    partial: Boolean,
    budgetIncomplete: Boolean,
    onEditBudget: () -> Unit,
) {
    val white = Color.White
    HeroCardContainer(
        gradient = heroTealBlueGradient(),
        contentPadding = PaddingValues(18.dp),
    ) {
        Text(
            text = "${period.label}${if (partial) "已同步支出" else "总支出"} · ${source.label}",
            style = MaterialTheme.typography.labelMedium,
            color = white.copy(alpha = 0.84f),
        )
        Spacer(modifier = Modifier.height(5.dp))
        Text(
            text = formatCentsYuan(summary.totalExpenseCents),
            style = MaterialTheme.typography.displaySmall.copy(
                fontSize = 31.sp,
                lineHeight = 38.sp,
                fontFeatureSettings = "tnum",
            ),
            color = white,
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            HeroStat("日均支出", if (partial) "—" else formatCentsYuan(summary.avgDailyExpenseCents), Modifier.weight(1f))
            HeroStat("交易笔数", "${summary.transactionCount}", Modifier.weight(1f))
            HeroStat("单笔最高", formatCentsYuan(summary.maxSingleExpenseCents), Modifier.weight(1f))
        }
        if (summary.totalIncomeCents > 0) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "充值 / 收入 ${formatCentsYuan(summary.totalIncomeCents)}（不计入支出）",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = white.copy(alpha = 0.82f),
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        if (budget == null) {
            Surface(
                onClick = onEditBudget,
                shape = RoundedCornerShape(50),
                color = white.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, white.copy(alpha = 0.24f)),
            ) {
                Text(
                    text = "设置月度预算",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = white,
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                )
            }
        } else if (budgetIncomplete) {
            TextButton(onClick = onEditBudget) {
                Text("本月预算 ${formatCentsYuan(budget.budgetCents)} · 账单补齐后更新进度", color = white)
            }
        } else {
            val animatedRatio by animateFloatAsState(
                targetValue = budget.spentRatio.coerceIn(0f, 1f),
                animationSpec = tween(CampusMotion.MEDIUM_MS, easing = CampusMotion.EaseOut),
                label = "budgetProgress",
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "本月预算 ${formatCentsYuan(budget.budgetCents)}",
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = white.copy(alpha = 0.9f),
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    onClick = onEditBudget,
                    shape = RoundedCornerShape(50),
                    color = white.copy(alpha = 0.16f),
                ) {
                    Text(
                        text = "调整",
                        style = MaterialTheme.typography.labelSmall,
                        color = white,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(7.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(white.copy(alpha = 0.22f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedRatio)
                        .height(8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (budget.isOverBudget) Color(0xFFFFC08A) else white),
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (budget.isOverBudget) {
                    "本月已用 ${formatCentsYuan(budget.spentCents)} · 已超出 ${formatCentsYuan(budget.spentCents - budget.budgetCents)}"
                } else {
                    "已用 ${formatCentsYuan(budget.spentCents)} · 剩余 ${formatCentsYuan(budget.remainingCents)} · 剩余日均 ${formatCentsYuan(budget.remainingDailyCents)}（${budget.daysLeft} 天）"
                },
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = white.copy(alpha = 0.88f),
                lineHeight = 16.sp,
            )
        }
    }
}

@Composable
private fun HeroStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.copy(
                fontSize = 14.sp,
                fontFeatureSettings = "tnum",
            ),
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(1.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = Color.White.copy(alpha = 0.78f),
        )
    }
}

@Composable
private fun LoginGuideCard(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    CampusCard(onClick = onClick, contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.BarChart,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun TrendChartCard(
    summary: SpendingSummary,
    period: SpendingPeriod,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val dark = isDarkSurface()
    val points = remember(summary.dailyPoints, period) {
        SpendingAnalytics.chartBuckets(summary.dailyPoints, period)
    }
    val bucketNote = when (period) {
        SpendingPeriod.WEEK -> "逐日汇总"
        SpendingPeriod.MONTH -> "按周汇总"
        SpendingPeriod.QUARTER -> "按月汇总"
    }
    val animatedValues = points.mapIndexed { index, point ->
        key(period, points.size, index) {
            animateFloatAsState(
                targetValue = point.expenseCents.toFloat(),
                animationSpec = tween(CampusMotion.MEDIUM_MS, easing = CampusMotion.EaseOut),
                label = "spendBar$index",
            ).value
        }
    }
    val maxValue = (points.maxOfOrNull { it.expenseCents } ?: 0L).coerceAtLeast(1L).toFloat()
    val selected = points.getOrNull(selectedIndex)
    val barColor = colors.primary
    val selectedColor = colors.secondary
    val trackColor = if (dark) Color.White.copy(alpha = 0.07f) else colors.surfaceVariant.copy(alpha = 0.55f)

    CampusCard(contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "支出趋势",
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${period.label} · $bucketNote",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        val bubbleText = if (selected != null) {
            val dateLabel = when (period) {
                SpendingPeriod.WEEK -> "${selected.date.monthValue}月${selected.date.dayOfMonth}日"
                SpendingPeriod.MONTH -> "${selected.date.monthValue}/${selected.date.dayOfMonth} 起"
                SpendingPeriod.QUARTER -> "${selected.date.monthValue}月"
            }
            buildString {
                append("$dateLabel · 支出 ${formatCentsYuan(selected.expenseCents)}")
                if (selected.incomeCents > 0) append(" · 收入 ${formatCentsYuan(selected.incomeCents)}")
            }
        } else {
            "点击柱子查看金额"
        }
        Surface(
            shape = RoundedCornerShape(50),
            color = if (selected != null) colors.primaryContainer.copy(alpha = 0.72f) else colors.surfaceContainerLow,
        ) {
            Text(
                text = bubbleText,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = if (selected != null) colors.onPrimaryContainer else colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp)
                .pointerInput(points) {
                    val widthPx = size.width.toFloat().coerceAtLeast(1f)
                    detectTapGestures { offset ->
                        if (points.isNotEmpty()) {
                            val index = (offset.x / widthPx * points.size).toInt().coerceIn(0, points.lastIndex)
                            onSelectIndex(if (index == selectedIndex) -1 else index)
                        }
                    }
                },
        ) {
            if (points.isEmpty()) return@Canvas
            val slot = size.width / points.size
            val barWidth = slot * 0.46f
            val corner = CornerRadius(barWidth.coerceAtMost(14.dp.toPx()) / 2f, barWidth.coerceAtMost(14.dp.toPx()) / 2f)
            val baseline = size.height - 2.dp.toPx()
            val usable = size.height - 6.dp.toPx()
            drawLine(
                color = colors.outlineVariant.copy(alpha = 0.55f),
                start = Offset(0f, baseline),
                end = Offset(size.width, baseline),
                strokeWidth = 1.dp.toPx(),
            )
            points.forEachIndexed { index, point ->
                val centerX = slot * index + slot / 2f
                val left = centerX - barWidth / 2f
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(left, baseline - usable),
                    size = Size(barWidth, usable),
                    cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
                )
                val animated = animatedValues.getOrNull(index) ?: 0f
                val fraction = (animated / maxValue).coerceIn(0f, 1f)
                val height = (usable * fraction).coerceAtLeast(if (point.expenseCents > 0) 3.dp.toPx() else 0f)
                if (height > 0f) {
                    val path = Path().apply {
                        addRoundRect(
                            RoundRect(
                                rect = Rect(
                                    left = left,
                                    top = baseline - height,
                                    right = left + barWidth,
                                    bottom = baseline,
                                ),
                                topLeft = corner,
                                topRight = corner,
                                bottomRight = CornerRadius.Zero,
                                bottomLeft = CornerRadius.Zero,
                            ),
                        )
                    }
                    drawPath(
                        path = path,
                        color = if (index == selectedIndex) selectedColor else barColor,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            points.forEach { point ->
                Text(
                    text = point.label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.5.sp,
                        fontFeatureSettings = "tnum",
                    ),
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun CategoryRingCard(
    summary: SpendingSummary,
    selectedId: String?,
    onSelectCategory: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val dark = isDarkSurface()
    val selected = summary.categories.firstOrNull { it.id == selectedId }
    val sliceColors = summary.categories.map { accentColors(it.accent).content }
    CampusCard(contentPadding = PaddingValues(16.dp)) {
        Text(
            text = "分类占比",
            style = MaterialTheme.typography.titleMedium,
            color = colors.onSurface,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = if (summary.categories.isEmpty()) "当前筛选范围内暂无支出" else "点击图例可查看单项金额",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
        if (summary.categories.isEmpty()) return@CampusCard
        Spacer(modifier = Modifier.height(10.dp))
        Box(
            modifier = Modifier.fillMaxWidth().height(184.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.size(176.dp)) {
                val strokeWidth = 22.dp.toPx()
                val inset = strokeWidth / 2f + 1.dp.toPx()
                val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                val topLeft = Offset(inset, inset)
                drawArc(
                    color = if (dark) Color.White.copy(alpha = 0.07f) else colors.surfaceVariant.copy(alpha = 0.7f),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Butt),
                )
                var start = -90f
                summary.categories.forEachIndexed { index, slice ->
                    val fullSweep = slice.ratio * 360f
                    val sweep = (fullSweep - 2f).coerceAtLeast(0f)
                    val dimmed = selectedId != null && selectedId != slice.id
                    drawArc(
                        color = (sliceColors.getOrNull(index) ?: colors.primary).copy(alpha = if (dimmed) 0.32f else 1f),
                        startAngle = start,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Butt),
                    )
                    start += fullSweep
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 46.dp)) {
                Text(
                    text = selected?.label ?: "总支出",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = formatCentsYuan(selected?.amountCents ?: summary.totalExpenseCents),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 17.sp,
                        fontFeatureSettings = "tnum",
                    ),
                    color = colors.onSurface,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
                if (selected != null) {
                    Text(
                        text = "${selected.count} 笔 · ${percentLabel(selected.ratio)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        summary.categories.forEachIndexed { index, slice ->
            val isSelected = slice.id == selectedId
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isSelected) colors.primaryContainer.copy(alpha = 0.4f) else Color.Transparent)
                    .clickable { onSelectCategory(slice.id) }
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(sliceColors.getOrNull(index) ?: colors.primary),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = slice.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${slice.count} 笔",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = colors.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = percentLabel(slice.ratio),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFeatureSettings = "tnum",
                        fontSize = 10.5.sp,
                    ),
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.width(42.dp),
                    textAlign = TextAlign.End,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = formatCentsYuan(slice.amountCents),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFeatureSettings = "tnum",
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = colors.onSurface,
                    modifier = Modifier.width(68.dp),
                    textAlign = TextAlign.End,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun TopPlacesCard(summary: SpendingSummary) {
    val colors = MaterialTheme.colorScheme
    CampusCard(contentPadding = PaddingValues(16.dp)) {
        Text(
            text = "高频去处 Top 5",
            style = MaterialTheme.typography.titleMedium,
            color = colors.onSurface,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = "按消费金额排序 · 来自账单中的设备或窗口名称",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(8.dp))
        if (summary.topMerchantsOrDevices.isEmpty()) {
            Text(
                text = "当前筛选范围内暂无消费记录",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 6.dp),
            )
        } else {
            summary.topMerchantsOrDevices.forEachIndexed { index, (label, cents) ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(
                                if (index == 0) colors.primary else colors.surfaceVariant,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "${index + 1}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFeatureSettings = "tnum",
                                fontWeight = FontWeight.Bold,
                            ),
                            color = if (index == 0) colors.onPrimary else colors.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurface,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = formatCentsYuan(cents),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontFeatureSettings = "tnum",
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = colors.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun BudgetDialog(
    currentYuan: Int?,
    onSave: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    var input by remember(currentYuan) { mutableStateOf(currentYuan?.toString().orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("月度预算") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "预算只保存在本机，用于统计页的月度进度与剩余日均提示；账单和余额不会因此改变。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = input,
                    onValueChange = { raw ->
                        input = raw.filter { it.isDigit() }.take(7)
                        error = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("每月预算（元）") },
                    isError = error != null,
                    supportingText = { Text(error ?: "留空或填 0 可清除预算") },
                )
                if (currentYuan != null) {
                    TextButton(onClick = { onSave(null) }) {
                        Text("清除预算", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val raw = input.trim()
                    if (raw.isEmpty()) {
                        onSave(null)
                    } else {
                        val yuan = raw.toIntOrNull()
                        if (yuan == null) {
                            error = "请输入正确的金额"
                        } else if (yuan <= 0) {
                            onSave(null)
                        } else {
                            onSave(yuan)
                        }
                    }
                },
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

private fun percentLabel(ratio: Float): String {
    val safe = ratio.coerceAtLeast(0f)
    return if (safe > 0f && safe < 0.001f) "<0.1%" else String.format(Locale.US, "%.1f%%", safe * 100f)
}
