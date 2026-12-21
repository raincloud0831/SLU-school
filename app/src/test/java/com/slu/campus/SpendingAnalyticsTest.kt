package com.slu.campus

import com.slu.campus.domain.QzxySpendingEntry
import com.slu.campus.domain.SpendingAnalytics
import com.slu.campus.domain.SpendingPeriod
import com.slu.campus.domain.SpendingSourceFilter
import com.slu.campus.online.QzxyBill
import com.slu.campus.online.YktTrade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SpendingAnalyticsTest {

    private val today = LocalDate.of(2026, 12, 20)

    private fun qzxy(
        id: String,
        date: String,
        yuan: Double,
        description: String,
        deviceDescription: String = "",
    ) = QzxySpendingEntry(
        bill = QzxyBill(
            orderId = id,
            orderNo = "O-$id",
            consumeDate = date,
            amountYuan = yuan,
            description = description,
            deviceDescription = deviceDescription,
        ),
        projectName = "测试项目",
    )

    private fun ykt(
        no: String,
        date: String,
        cents: Long,
        desc: String,
        devName: String = "",
    ) = YktTrade(
        tradeNo = no,
        desc = desc,
        amountCents = cents,
        tradeTime = date,
        devName = devName,
    )

    private val qzxyEntries = listOf(
        qzxy("S1", "2026-12-20 12:20:00", 8.00, "热水器:东区 3 号楼 512"),
        qzxy("D1", "2026-12-10 08:00:00", 2.50, "直饮水机:教学楼 1 楼"),
        qzxy("W1", "2026-11-30 20:00:00", 4.00, "洗衣机:洗衣房 2 号机"),
        qzxy("H1", "2026-11-10 21:00:00", 3.00, "吹风机:3 号楼 1 号"),
        qzxy("O1", "2026-09-01 10:00:00", 10.00, "自助打印:图书馆 1 楼"),
    )

    private val yktTrades = listOf(
        ykt("Y1", "2026-12-20 12:30:00", -1500, "食堂消费", "食堂一楼 3 号窗"),
        ykt("Y2", "2026-12-15 18:00:00", -800, "超市购物", "校园超市"),
        ykt("Y3", "2026-12-20 09:00:00", 5000, "充值", "支付宝充值"),
        ykt("Y4", "2026-11-10 12:00:00", -2000, "消费", "水吧"),
    )

    @Test
    fun `two sources aggregate by 7 30 and 90 day windows`() {
        val week = SpendingAnalytics.summarize(
            qzxyEntries, yktTrades, SpendingSourceFilter.ALL, SpendingPeriod.WEEK, today,
        )
        assertEquals(3100L, week.totalExpenseCents)
        assertEquals(5000L, week.totalIncomeCents)
        assertEquals(4, week.transactionCount)
        assertEquals(3100L / 7, week.avgDailyExpenseCents)
        assertEquals(1500L, week.maxSingleExpenseCents)
        assertEquals(7, week.dailyPoints.size)
        assertEquals(week.totalExpenseCents, week.dailyPoints.sumOf { it.expenseCents })

        val month = SpendingAnalytics.summarize(
            qzxyEntries, yktTrades, SpendingSourceFilter.ALL, SpendingPeriod.MONTH, today,
        )
        assertEquals(3750L, month.totalExpenseCents)
        assertEquals(6, month.transactionCount)
        assertEquals(setOf("洗澡", "喝水", "洗衣", "食堂餐饮", "校园超市"), month.categories.map { it.label }.toSet())
        assertEquals(30, month.dailyPoints.size)

        val quarter = SpendingAnalytics.summarize(
            qzxyEntries, yktTrades, SpendingSourceFilter.ALL, SpendingPeriod.QUARTER, today,
        )
        assertEquals(6050L, quarter.totalExpenseCents)
        assertEquals(8, quarter.transactionCount)
        assertEquals(90, quarter.dailyPoints.size)
        assertEquals(6050L, quarter.dailyPoints.sumOf { it.expenseCents })
        // 100+ days old bill is outside the 90-day window.
        assertTrue(quarter.categories.none { it.id == "qzxy_other" })
        assertEquals(quarter.totalExpenseCents, quarter.categories.sumOf { it.amountCents })
    }

    @Test
    fun `source filters keep wallets separate and ykt recharge is income only`() {
        val yktOnly = SpendingAnalytics.summarize(
            qzxyEntries, yktTrades, SpendingSourceFilter.YKT, SpendingPeriod.QUARTER, today,
        )
        assertEquals(4300L, yktOnly.totalExpenseCents)
        assertEquals(5000L, yktOnly.totalIncomeCents)
        assertEquals(setOf("食堂餐饮", "校园超市"), yktOnly.categories.map { it.label }.toSet())
        assertTrue(yktOnly.categories.none { it.label.contains("充值") || it.label.contains("收入") })

        val qzxyOnly = SpendingAnalytics.summarize(
            qzxyEntries, yktTrades, SpendingSourceFilter.QZXY, SpendingPeriod.QUARTER, today,
        )
        assertEquals(1750L, qzxyOnly.totalExpenseCents)
        assertEquals(0L, qzxyOnly.totalIncomeCents)
        assertEquals(4, qzxyOnly.categories.size)
        assertEquals(4300L + 1750L, yktOnly.totalExpenseCents + qzxyOnly.totalExpenseCents)
    }

    @Test
    fun `keyword classification covers quzhi categories and ykt venues`() {
        val entries = listOf(
            qzxy("1", "2026-12-20 10:00:00", 1.00, "热水器:东区"),
            qzxy("2", "2026-12-20 10:00:00", 1.00, "直饮水机:教学楼"),
            qzxy("3", "2026-12-20 10:00:00", 1.00, "洗衣机:洗衣房"),
            qzxy("4", "2026-12-20 10:00:00", 1.00, "吹风机:3 号楼"),
            qzxy("5", "2026-12-20 10:00:00", 1.00, "自助复印:图书馆"),
        )
        val trades = listOf(
            ykt("a", "2026-12-20 10:00:00", -100, "食堂午饭"),
            ykt("b", "2026-12-20 10:00:00", -200, "超市购物", "便利超市"),
            ykt("c", "2026-12-20 10:00:00", -300, "校医院挂号"),
        )
        val summary = SpendingAnalytics.summarize(
            entries, trades, SpendingSourceFilter.ALL, SpendingPeriod.WEEK, today,
        )
        val byLabel = summary.categories.associateBy { it.label }
        assertEquals(setOf("洗澡", "喝水", "洗衣", "吹风", "其他生活", "食堂餐饮", "校园超市", "其他一卡通消费"), byLabel.keys)
        assertEquals(300L, byLabel.getValue("其他一卡通消费").amountCents)
        assertEquals(200L, byLabel.getValue("校园超市").amountCents)
        assertEquals(100L, byLabel.getValue("其他生活").amountCents)
        assertEquals("校医院挂号" to 300L, summary.topMerchantsOrDevices.first())
        assertEquals(5, summary.topMerchantsOrDevices.size)
    }

    @Test
    fun `top merchants merge labels and keep top five sorted by expense`() {
        val entries = listOf(
            qzxy("1", "2026-12-20 10:00:00", 2.00, "热水器:东区", "东区浴室"),
            qzxy("2", "2026-12-19 10:00:00", 1.00, "热水器:东区", "东区浴室"),
            qzxy("3", "2026-12-18 10:00:00", 5.00, "洗衣机:洗衣房", "洗衣房 2 号机"),
            qzxy("4", "2026-12-17 10:00:00", 0.50, "直饮水机:教学楼", "教学楼饮水机"),
        )
        val summary = SpendingAnalytics.summarize(
            entries, emptyList(), SpendingSourceFilter.QZXY, SpendingPeriod.WEEK, today,
        )
        assertEquals(listOf("洗衣房 2 号机" to 500L, "东区浴室" to 300L, "教学楼饮水机" to 50L), summary.topMerchantsOrDevices)
        assertEquals(850L, summary.totalExpenseCents)
    }

    @Test
    fun `budget uses calendar month and never crashes with empty data`() {
        val budget = SpendingAnalytics.monthlyBudgetProgress(qzxyEntries, yktTrades, 50, today)
        assertNotNull(budget)
        // December expense: 800 + 1500 + 800 + 250 = 3350 cents; November bills are excluded.
        assertEquals(3350L, budget!!.spentCents)
        assertEquals(5000L, budget.budgetCents)
        assertEquals(1650L, budget.remainingCents)
        assertEquals(1650L / 12, budget.remainingDailyCents)
        assertEquals(12, budget.daysLeft)
        assertFalse(budget.isOverBudget)

        val over = SpendingAnalytics.monthlyBudgetProgress(qzxyEntries, yktTrades, 20, today)
        assertTrue(over!!.isOverBudget)
        assertEquals(0L, over.remainingCents)

        assertNull(SpendingAnalytics.monthlyBudgetProgress(qzxyEntries, yktTrades, null, today))
        assertNull(SpendingAnalytics.monthlyBudgetProgress(qzxyEntries, yktTrades, 0, today))

        val empty = SpendingAnalytics.summarize(
            emptyList(), emptyList(), SpendingSourceFilter.ALL, SpendingPeriod.WEEK, today,
        )
        assertEquals(0L, empty.totalExpenseCents)
        assertEquals(0L, empty.avgDailyExpenseCents)
        assertEquals(0, empty.transactionCount)
        assertTrue(empty.categories.isEmpty())
        assertTrue(empty.topMerchantsOrDevices.isEmpty())
        assertEquals(7, empty.dailyPoints.size)
    }

    @Test
    fun `invalid dates and zero amounts are ignored and chart buckets preserve sums`() {
        val dirty = listOf(
            qzxy("bad-date", "not-a-date", 5.00, "热水器:东区"),
            qzxy("zero", "2026-12-20", 0.0, "热水器:东区"),
            qzxy("future", "2026-12-21", 5.00, "热水器:东区"),
            qzxy("ok", "20261220", 1.25, "热水器:东区"),
        )
        val summary = SpendingAnalytics.summarize(
            dirty, emptyList(), SpendingSourceFilter.ALL, SpendingPeriod.WEEK, today,
        )
        assertEquals(125L, summary.totalExpenseCents)
        assertEquals(1, summary.transactionCount)
        assertEquals(LocalDate.of(2026, 12, 20), SpendingAnalytics.parseSpendingDate("20261220120000"))
        assertEquals(LocalDate.of(2026, 12, 20), SpendingAnalytics.parseSpendingDate("2026/12/20 12:00"))
        assertNull(SpendingAnalytics.parseSpendingDate(""))

        val month = SpendingAnalytics.summarize(
            qzxyEntries, yktTrades, SpendingSourceFilter.ALL, SpendingPeriod.MONTH, today,
        )
        val weekly = SpendingAnalytics.chartBuckets(month.dailyPoints, SpendingPeriod.MONTH)
        assertEquals(month.dailyPoints.sumOf { it.expenseCents }, weekly.sumOf { it.expenseCents })
        assertTrue(weekly.size in 4..6)
        val quarter = SpendingAnalytics.summarize(
            qzxyEntries, yktTrades, SpendingSourceFilter.ALL, SpendingPeriod.QUARTER, today,
        )
        val monthly = SpendingAnalytics.chartBuckets(quarter.dailyPoints, SpendingPeriod.QUARTER)
        assertEquals(quarter.dailyPoints.sumOf { it.expenseCents }, monthly.sumOf { it.expenseCents })
        assertEquals(quarter.dailyPoints.sumOf { it.incomeCents }, monthly.sumOf { it.incomeCents })
    }

    @Test
    fun `ykt water wallet transfers are excluded from spending summary and monthly budget`() {
        val tradesWithWaterTransfer = yktTrades + listOf(
            ykt("W-XFER-1", "2026-12-20 19:00:00", -3000, "用水支出", "一卡通水控"),
            ykt("W-XFER-2", "2026-12-18 20:30:00", -2000, "一卡通消费", "用水支出"),
        )
        val week = SpendingAnalytics.summarize(
            qzxyEntries, tradesWithWaterTransfer, SpendingSourceFilter.ALL, SpendingPeriod.WEEK, today,
        )
        // Must match baseline week summary (3100 cents expense, 4 transactions), ignoring the 5000 cents water transfers.
        assertEquals(3100L, week.totalExpenseCents)
        assertEquals(5000L, week.totalIncomeCents)
        assertEquals(4, week.transactionCount)
        assertTrue(week.topMerchantsOrDevices.none { (label, _) -> label.contains("水控") || label.contains("用水支出") })

        val yktOnly = SpendingAnalytics.summarize(
            qzxyEntries, tradesWithWaterTransfer, SpendingSourceFilter.YKT, SpendingPeriod.MONTH, today,
        )
        assertEquals(2300L, yktOnly.totalExpenseCents)

        val budget = SpendingAnalytics.monthlyBudgetProgress(qzxyEntries, tradesWithWaterTransfer, 50, today)
        assertNotNull(budget)
        assertEquals(3350L, budget!!.spentCents)
    }
}
