package com.slu.campus.domain

import com.slu.campus.data.Accent
import com.slu.campus.online.QzxyBill
import com.slu.campus.online.QzxyDeviceInfo
import com.slu.campus.online.YktProtocol
import com.slu.campus.online.YktTrade
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.ceil
import kotlin.math.roundToLong

enum class SpendingSourceFilter(val label: String) {
    ALL("全部"),
    YKT("一卡通"),
    QZXY("趣智生活"),
}

enum class SpendingPeriod(val label: String, val days: Int) {
    WEEK("近 7 天", 7),
    MONTH("近 30 天", 30),
    QUARTER("近 90 天", 90),
}

data class SpendingCategorySlice(
    val id: String,
    val label: String,
    val amountCents: Long,
    val count: Int,
    val ratio: Float,
    val accent: Accent,
)

data class DailySpendingPoint(
    val date: LocalDate,
    val label: String,
    val expenseCents: Long,
    val incomeCents: Long,
)

data class SpendingSummary(
    val totalExpenseCents: Long,
    val totalIncomeCents: Long,
    val avgDailyExpenseCents: Long,
    val transactionCount: Int,
    val maxSingleExpenseCents: Long,
    val categories: List<SpendingCategorySlice>,
    val dailyPoints: List<DailySpendingPoint>,
    val topMerchantsOrDevices: List<Pair<String, Long>>,
)

/** A Quzhi bill together with the project it belongs to (the project name is optional metadata). */
data class QzxySpendingEntry(
    val bill: QzxyBill,
    val projectName: String = "",
)

/** Local monthly budget progress; only present when the user has configured a positive budget. */
data class MonthlyBudgetProgress(
    val budgetCents: Long,
    val spentCents: Long,
    val remainingCents: Long,
    val remainingDailyCents: Long,
    val spentRatio: Float,
    val daysLeft: Int,
    val isOverBudget: Boolean,
)

private enum class SpendingSource { QZXY, YKT }

private data class SpendingTransaction(
    val source: SpendingSource,
    val date: LocalDate?,
    val expenseCents: Long,
    val incomeCents: Long,
    val categoryId: String,
    val categoryLabel: String,
    val accent: Accent,
    val merchantLabel: String,
)

/**
 * Pure aggregation of the two real bill sources. Amounts stay in integer cents and no balance is
 * ever fabricated. Quzhi project wallets and the school one-card are independent systems.
 */
object SpendingAnalytics {

    fun summarize(
        qzxyEntries: List<QzxySpendingEntry>,
        yktTrades: List<YktTrade>,
        sourceFilter: SpendingSourceFilter,
        period: SpendingPeriod,
        today: LocalDate = LocalDate.now(),
    ): SpendingSummary {
        val start = today.minusDays((period.days - 1).toLong())
        val transactions = buildTransactions(qzxyEntries, yktTrades).filter { tx ->
            val inSource = when (sourceFilter) {
                SpendingSourceFilter.ALL -> true
                SpendingSourceFilter.YKT -> tx.source == SpendingSource.YKT
                SpendingSourceFilter.QZXY -> tx.source == SpendingSource.QZXY
            }
            val date = tx.date
            inSource && date != null && !date.isBefore(start) && !date.isAfter(today)
        }
        val expenses = transactions.filter { it.expenseCents > 0 }
        val totalExpense = expenses.sumOf { it.expenseCents }
        val totalIncome = transactions.sumOf { it.incomeCents }
        val transactionCount = transactions.count { it.expenseCents > 0 || it.incomeCents > 0 }
        val maxSingle = expenses.maxOfOrNull { it.expenseCents } ?: 0L

        val categories = expenses.groupBy { it.categoryId }.values.map { rows ->
            val first = rows.first()
            val amount = rows.sumOf { it.expenseCents }
            SpendingCategorySlice(
                id = first.categoryId,
                label = first.categoryLabel,
                amountCents = amount,
                count = rows.size,
                ratio = if (totalExpense > 0) amount.toFloat() / totalExpense.toFloat() else 0f,
                accent = first.accent,
            )
        }.sortedWith(compareByDescending<SpendingCategorySlice> { it.amountCents }.thenBy { it.label })

        val byDate = transactions.groupBy { it.date }
        val dailyPoints = (0 until period.days).map { offset ->
            val date = start.plusDays(offset.toLong())
            val rows = byDate[date].orEmpty()
            DailySpendingPoint(
                date = date,
                label = "${date.monthValue}/${date.dayOfMonth}",
                expenseCents = rows.sumOf { it.expenseCents },
                incomeCents = rows.sumOf { it.incomeCents },
            )
        }

        val top = expenses
            .filter { it.merchantLabel.isNotBlank() }
            .groupBy { it.merchantLabel }
            .mapValues { (_, rows) -> rows.sumOf { it.expenseCents } }
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Long>> { it.value }.thenBy { it.key })
            .take(5)
            .map { it.key to it.value }

        return SpendingSummary(
            totalExpenseCents = totalExpense,
            totalIncomeCents = totalIncome,
            avgDailyExpenseCents = totalExpense / period.days.coerceAtLeast(1),
            transactionCount = transactionCount,
            maxSingleExpenseCents = maxSingle,
            categories = categories,
            dailyPoints = dailyPoints,
            topMerchantsOrDevices = top,
        )
    }

    fun monthlyBudgetProgress(
        qzxyEntries: List<QzxySpendingEntry>,
        yktTrades: List<YktTrade>,
        budgetYuan: Int?,
        today: LocalDate = LocalDate.now(),
    ): MonthlyBudgetProgress? {
        val yuan = budgetYuan?.takeIf { it > 0 } ?: return null
        val month = YearMonth.from(today)
        val spent = buildTransactions(qzxyEntries, yktTrades)
            .filter { tx ->
                val date = tx.date
                tx.expenseCents > 0 && date != null &&
                    YearMonth.from(date) == month && !date.isAfter(today)
            }
            .sumOf { it.expenseCents }
        val budgetCents = yuan.toLong() * 100L
        val remaining = (budgetCents - spent).coerceAtLeast(0L)
        val daysLeft = (month.lengthOfMonth() - today.dayOfMonth + 1).coerceAtLeast(1)
        return MonthlyBudgetProgress(
            budgetCents = budgetCents,
            spentCents = spent,
            remainingCents = remaining,
            remainingDailyCents = remaining / daysLeft,
            spentRatio = (spent.toFloat() / budgetCents.toFloat()).coerceAtLeast(0f),
            daysLeft = daysLeft,
            isOverBudget = spent > budgetCents,
        )
    }

    /** Chart buckets: 7 daily points for a week, weekly buckets for 30 days, monthly buckets for 90 days. */
    fun chartBuckets(points: List<DailySpendingPoint>, period: SpendingPeriod): List<DailySpendingPoint> {
        if (points.isEmpty()) return emptyList()
        return when (period) {
            SpendingPeriod.WEEK -> points
            SpendingPeriod.MONTH -> {
                val chunks = points.chunked(7).toMutableList()
                if (chunks.size >= 2 && chunks.last().size < 4) {
                    val tail = chunks.removeAt(chunks.lastIndex)
                    val previous = chunks.removeAt(chunks.lastIndex)
                    chunks.add(previous + tail)
                }
                chunks.map { bucket ->
                    val first = bucket.first()
                    DailySpendingPoint(
                        date = first.date,
                        label = "${first.date.monthValue}/${first.date.dayOfMonth}",
                        expenseCents = bucket.sumOf { it.expenseCents },
                        incomeCents = bucket.sumOf { it.incomeCents },
                    )
                }
            }
            SpendingPeriod.QUARTER -> points
                .groupBy { YearMonth.from(it.date) }
                .values
                .map { bucket ->
                    val first = bucket.first()
                    DailySpendingPoint(
                        date = first.date,
                        label = "${first.date.monthValue}月",
                        expenseCents = bucket.sumOf { it.expenseCents },
                        incomeCents = bucket.sumOf { it.incomeCents },
                    )
                }
        }
    }

    fun parseSpendingDate(raw: String?): LocalDate? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        val separated = Regex("""(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})""").find(text)
        if (separated != null) {
            return runCatching {
                LocalDate.of(
                    separated.groupValues[1].toInt(),
                    separated.groupValues[2].toInt(),
                    separated.groupValues[3].toInt(),
                )
            }.getOrNull()
        }
        val compact = Regex("""^(\d{4})(\d{2})(\d{2})""").find(text)
        if (compact != null) {
            return runCatching {
                LocalDate.of(
                    compact.groupValues[1].toInt(),
                    compact.groupValues[2].toInt(),
                    compact.groupValues[3].toInt(),
                )
            }.getOrNull()
        }
        return null
    }

    private fun buildTransactions(
        qzxyEntries: List<QzxySpendingEntry>,
        yktTrades: List<YktTrade>,
    ): List<SpendingTransaction> {
        val qzxyRows = qzxyEntries.mapNotNull { entry ->
            val bill = entry.bill
            if (bill.amountYuan <= 0.0 || !bill.amountYuan.isFinite()) return@mapNotNull null
            val cents = (bill.amountYuan * 100.0).roundToLong()
            if (cents <= 0) return@mapNotNull null
            val (id, label, accent) = classifyQzxy(bill)
            val merchant = bill.deviceDescription.trim().ifBlank {
                bill.displayDescription.trim().ifBlank {
                    bill.description.trim().ifBlank { label }
                }
            }.take(32)
            SpendingTransaction(
                source = SpendingSource.QZXY,
                date = parseSpendingDate(bill.consumeDate),
                expenseCents = cents,
                incomeCents = 0L,
                categoryId = id,
                categoryLabel = label,
                accent = accent,
                merchantLabel = merchant,
            )
        }
        val yktRows = yktTrades.mapNotNull { trade ->
            if (YktProtocol.isWaterWalletTransfer(trade)) return@mapNotNull null
            val (id, label, accent) = classifyYkt(trade)
            val isExpense = trade.amountCents < 0
            val merchant = trade.devName.trim().ifBlank {
                trade.desc.trim().ifBlank { "一卡通消费" }
            }.take(32)
            SpendingTransaction(
                source = SpendingSource.YKT,
                date = parseSpendingDate(trade.tradeTime),
                expenseCents = if (isExpense) -trade.amountCents else 0L,
                incomeCents = if (trade.amountCents > 0) trade.amountCents else 0L,
                categoryId = id,
                categoryLabel = label,
                accent = accent,
                merchantLabel = merchant,
            )
        }
        return qzxyRows + yktRows
    }

    private fun classifyQzxy(bill: QzxyBill): Triple<String, String, Accent> {
        val text = "${bill.description} ${bill.deviceTypeName} ${bill.deviceDescription}"
        return when {
            text.containsAny("洗衣", "洗烘", "烘干") -> Triple("washer", "洗衣", Accent.PURPLE)
            text.containsAny("吹风", "烘手") -> Triple("hairdryer", "吹风", Accent.ORANGE)
            QzxyDeviceInfo.looksLikeDrinkingWater(text) -> Triple("drinking", "喝水", Accent.CYAN)
            text.containsAny("洗澡", "淋浴", "洗浴", "热水", "洗手台", "水控", "水表") ->
                Triple("shower", "洗澡", Accent.BLUE)
            else -> Triple("qzxy_other", "其他生活", Accent.GREEN)
        }
    }

    private fun classifyYkt(trade: YktTrade): Triple<String, String, Accent> {
        val text = "${trade.devName} ${trade.desc} ${trade.remark}"
        return when {
            text.containsAny("食堂", "餐", "饭", "饮", "面", "粉", "烧烤", "咖啡") ->
                Triple("ykt_canteen", "食堂餐饮", Accent.ORANGE)
            text.containsAny("超市", "商店", "便利", "百货", "水吧") ->
                Triple("ykt_market", "校园超市", Accent.GREEN)
            else -> Triple("ykt_other", "其他一卡通消费", Accent.INDIGO)
        }
    }

    private fun String.containsAny(vararg keywords: String): Boolean = keywords.any { contains(it) }
}
