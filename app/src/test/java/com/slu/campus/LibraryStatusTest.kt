package com.slu.campus

import com.slu.campus.domain.libraryDueStatus
import com.slu.campus.domain.calculateMonthlyBorrowProgress
import com.slu.campus.domain.mergeLibraryHistoryWithLoans
import com.slu.campus.domain.normalizeLibraryHistory
import com.slu.campus.online.LibraryHistoryItem
import com.slu.campus.online.LibraryLoan
import com.slu.campus.online.parseLibraryDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class LibraryStatusTest {
    private val today = LocalDate.of(2026, 12, 20)

    private fun loan(due: String, overdue: String = "") = LibraryLoan(
        key = "k",
        title = "t",
        dueDate = due,
        overdueText = overdue,
    )

    @Test
    fun `due status labels overdue today tomorrow and far future`() {
        val overdue = libraryDueStatus(loan("2026-12-17", "3 天"), today)!!
        assertEquals(-3, overdue.daysUntilDue)
        assertTrue(overdue.overdue)
        assertTrue(overdue.urgent)
        assertEquals("已超期 3 天", overdue.label)

        val todayStatus = libraryDueStatus(loan("2026-12-20"), today)!!
        assertEquals(0, todayStatus.daysUntilDue)
        assertTrue(todayStatus.urgent)
        assertFalse(todayStatus.overdue)
        assertEquals("今天到期", todayStatus.label)

        val tomorrow = libraryDueStatus(loan("2026-12-21"), today)!!
        assertTrue(tomorrow.urgent)
        assertEquals("明天到期", tomorrow.label)

        val far = libraryDueStatus(loan("2027-01-13"), today)!!
        assertEquals(24, far.daysUntilDue)
        assertFalse(far.urgent)
        assertFalse(far.overdue)
        assertEquals("还有 24 天到期", far.label)
    }

    @Test
    fun `missing or malformed due date yields null status`() {
        assertNull(libraryDueStatus(loan(""), today))
        assertNull(libraryDueStatus(loan("not-a-date"), today))
        assertNull(libraryDueStatus(loan("2026-13-99"), today))
    }

    @Test
    fun `history renewal timestamp is reclassified for a currently borrowed copy`() {
        val active = LibraryLoan(
            key = "row-1",
            title = "当前借阅图书",
            callNumber = "1494333",
            borrowDate = "2026-12-14 10:12:03",
            dueDate = "2027-02-12",
        )
        val history = listOf(
            LibraryHistoryItem(
                title = "当前借阅图书",
                callNumber = "1494333",
                borrowDate = "2026-12-14 10:12:03",
                returnDate = "2026-12-20 23:11:59",
            ),
            LibraryHistoryItem(
                title = "已归还图书",
                callNumber = "584389",
                borrowDate = "2026-12-07 10:14:53",
                returnDate = "2026-12-14 10:10:37",
            ),
        )

        val normalized = normalizeLibraryHistory(history, listOf(active))

        assertTrue(normalized[0].currentlyBorrowed)
        assertEquals("2026-12-20 23:11:59", normalized[0].renewDate)
        assertEquals("", normalized[0].returnDate)
        assertFalse(normalized[1].currentlyBorrowed)
        assertEquals("", normalized[1].renewDate)
        assertEquals("2026-12-14 10:10:37", normalized[1].returnDate)
    }

    @Test
    fun `older returned record of same copy stays returned after a renewal`() {
        val activeAfterRenewal = LibraryLoan(
            key = "row-2",
            title = "同一馆藏图书",
            callNumber = "642469",
            borrowDate = "2026-12-20 23:11:59",
            dueDate = "2027-02-12",
            renewCount = 1,
        )
        val history = listOf(
            LibraryHistoryItem(
                title = "同一馆藏图书",
                callNumber = "642469",
                borrowDate = "2026-12-14 10:00:00",
                returnDate = "2026-12-20 23:11:59",
            ),
            LibraryHistoryItem(
                title = "同一馆藏图书",
                callNumber = "642469",
                borrowDate = "2026-12-07 09:58:23",
                returnDate = "2026-12-14 09:58:23",
            ),
        )

        val normalized = normalizeLibraryHistory(history, listOf(activeAfterRenewal))

        assertTrue(normalized[0].currentlyBorrowed)
        assertEquals("2026-12-20 23:11:59", normalized[0].renewDate)
        assertFalse(normalized[1].currentlyBorrowed)
        assertEquals("2026-12-14 09:58:23", normalized[1].returnDate)
        assertEquals("", normalized[1].renewDate)
    }

    @Test
    fun `returned then reborrowed copy does not mark the old return as a renewal`() {
        val reborrowedActive = LibraryLoan(
            key = "row-3",
            title = "零基础学单片机C语言程序设计",
            callNumber = "642469",
            borrowDate = "2026-12-14 09:58:23",
            dueDate = "2027-01-13",
            renewCount = 0,
        )
        val history = listOf(
            LibraryHistoryItem(
                title = "零基础学单片机C语言程序设计",
                callNumber = "642469",
                borrowDate = "2026-12-07 10:08:24",
                returnDate = "2026-12-14 09:58:23",
            ),
        )

        val normalized = normalizeLibraryHistory(history, listOf(reborrowedActive))

        assertFalse(normalized[0].currentlyBorrowed)
        assertEquals("2026-12-14 09:58:23", normalized[0].returnDate)
        assertEquals("", normalized[0].renewDate)
    }

    @Test
    fun `merge includes missing active loans pinned first without duplicating active history rows`() {
        val activeOnlyInLoans = LibraryLoan(
            key = "loan-new",
            title = "操作系统概念",
            callNumber = "TP316 10",
            borrowDate = "2026/12/18 14:20:00",
            dueDate = "2027-01-18",
        )
        val activeAlsoInHistory = LibraryLoan(
            key = "loan-renewed",
            title = "数据结构",
            callNumber = "TP311 5",
            borrowDate = "2026-12-10 09:00:00",
            dueDate = "2027-01-10",
            renewCount = 1,
        )
        val rawHistory = listOf(
            LibraryHistoryItem(
                title = "数据结构",
                callNumber = "TP311 5",
                borrowDate = "2026-11-20 08:30:00",
                returnDate = "2026-12-10 09:00:00",
            ),
            LibraryHistoryItem(
                title = "计算机网络",
                callNumber = "TP393 2",
                borrowDate = "2026-10-01",
                returnDate = "2026-10-20",
            ),
        )

        val merged = mergeLibraryHistoryWithLoans(rawHistory, listOf(activeOnlyInLoans, activeAlsoInHistory))
        assertEquals(3, merged.size)
        // Unreturned loans appear first, sorted by borrow date descending.
        assertEquals("操作系统概念", merged[0].title)
        assertTrue(merged[0].currentlyBorrowed)
        assertEquals("2027-01-18", merged[0].dueDate)

        assertEquals("数据结构", merged[1].title)
        assertTrue(merged[1].currentlyBorrowed)
        assertEquals("2026-12-10 09:00:00", merged[1].renewDate)
        assertEquals("2027-01-10", merged[1].dueDate)

        assertEquals("计算机网络", merged[2].title)
        assertFalse(merged[2].currentlyBorrowed)
        assertEquals("2026-10-20", merged[2].returnDate)

        // parseLibraryDate handles slash, single-digit month/day, dot and Chinese date separators.
        assertEquals(LocalDate.of(2026, 12, 5), parseLibraryDate("2026/12/5 09:15:00"))
        assertEquals(LocalDate.of(2026, 4, 8), parseLibraryDate("2026-4-8"))
        assertEquals(LocalDate.of(2026, 12, 1), parseLibraryDate("2026年12月1日"))
    }

    @Test
    fun `merge collapses OPAC chained renewal rows into a single history card`() {
        // Mirrors real school OPAC data: book 1494333 borrowed 12-14, renewed 12-20 23:11:59, returned 12-21.
        val rawHistory = listOf(
            LibraryHistoryItem(
                title = "临床疼痛与麻醉医学",
                callNumber = "1494333",
                borrowDate = "2026-12-20 23:11:59",
                returnDate = "2026-12-21 10:28:55",
            ),
            LibraryHistoryItem(
                title = "临床疼痛与麻醉医学",
                callNumber = "1494333",
                borrowDate = "2026-12-14 10:12:03",
                returnDate = "2026-12-20 23:11:59",
            ),
            LibraryHistoryItem(
                title = "生物研究寻古",
                callNumber = "1172920",
                borrowDate = "2026-12-14 10:12:02",
                returnDate = "2026-12-21 10:28:55",
            ),
        )
        val merged = mergeLibraryHistoryWithLoans(rawHistory, emptyList())
        assertEquals(2, merged.size)
        val anesthesia = merged.first { it.callNumber == "1494333" }
        assertFalse(anesthesia.currentlyBorrowed)
        assertEquals("2026-12-14 10:12:03", anesthesia.borrowDate)
        assertEquals("2026-12-21 10:28:55", anesthesia.returnDate)
        assertEquals("2026-12-20 23:11:59", anesthesia.renewDate)
        assertEquals(1, anesthesia.renewCount)
    }

    @Test
    fun `month only count excludes cross-month renewed loan when OPAC shifted borrow date to renewal`() {
        val month = YearMonth.of(2026, 12)
        // Borrowing.aspx keeps the latest renewal timestamp in its "借书时间" field.
        // Without the corroborating BorrowHistory chain, that timestamp must not be
        // mistaken for the original borrow date in the strict "本月新借" mode.
        val renewedFromLastMonth = LibraryLoan(
            key = "renewed-cross-month",
            title = "跨月续借未还",
            callNumber = "TP1 3",
            renewCount = 1,
            borrowDate = "2026-12-12 09:30:00",
            dueDate = "2027-01-12",
        )
        val includeUnreturned = calculateMonthlyBorrowProgress(
            loans = listOf(renewedFromLastMonth),
            history = emptyList(),
            goal = 12,
            targetMonth = month,
            includesHistory = false,
            includeAllUnreturned = true,
        )
        val strictMonthOnly = calculateMonthlyBorrowProgress(
            loans = listOf(renewedFromLastMonth),
            history = emptyList(),
            goal = 12,
            targetMonth = month,
            includesHistory = false,
            includeAllUnreturned = false,
        )
        assertEquals(1, includeUnreturned.borrowedCount)
        assertEquals(0, strictMonthOnly.borrowedCount)
        assertEquals(1, includeUnreturned.countedUnreturnedCount)
        assertEquals(0, strictMonthOnly.countedUnreturnedCount)
        assertEquals(1, strictMonthOnly.activeUnreturnedCount)
    }

    @Test
    fun `switch off excludes same-month active loan while switch on counts it once`() {
        val month = YearMonth.of(2026, 12)
        val renewedThisMonth = LibraryLoan(
            key = "renewed-this-month",
            title = "本月续借未还",
            callNumber = "O13 1",
            renewCount = 2,
            borrowDate = "2026-12-18 10:00:00",
            dueDate = "2027-02-18",
        )
        val history = listOf(
            LibraryHistoryItem(
                title = "本月续借未还",
                callNumber = "O13 1",
                borrowDate = "2026-12-01 08:00:00",
                returnDate = "2026-12-10 09:00:00",
            ),
            LibraryHistoryItem(
                title = "本月续借未还",
                callNumber = "O13 1",
                borrowDate = "2026-12-10 09:00:00",
                returnDate = "2026-12-18 10:00:00",
            ),
        )
        val includeUnreturned = calculateMonthlyBorrowProgress(
            loans = listOf(renewedThisMonth),
            history = history,
            goal = 12,
            targetMonth = month,
            includesHistory = true,
            includeAllUnreturned = true,
        )
        val strictMonthOnly = calculateMonthlyBorrowProgress(
            loans = listOf(renewedThisMonth),
            history = history,
            goal = 12,
            targetMonth = month,
            includesHistory = true,
            includeAllUnreturned = false,
        )
        assertEquals(1, includeUnreturned.borrowedCount)
        assertEquals(0, strictMonthOnly.borrowedCount)
        assertEquals(1, strictMonthOnly.activeUnreturnedCount)
        assertEquals(0, strictMonthOnly.countedUnreturnedCount)
        assertEquals(0, strictMonthOnly.returnedThisMonthCount)
    }

    @Test
    fun `returned book from stale cached active history is demoted when absent from fresh loans`() {
        val staleCachedHistory = listOf(
            LibraryHistoryItem(
                title = "已归还但缓存仍标记在借",
                callNumber = "TP9 1",
                borrowDate = "2026-11-02 09:00:00",
                renewDate = "",
                returnDate = "",
                currentlyBorrowed = true,
                dueDate = "2026-12-02",
            ),
        )
        val normalized = normalizeLibraryHistory(staleCachedHistory, emptyList())
        assertFalse(normalized.single().currentlyBorrowed)
        val progress = calculateMonthlyBorrowProgress(
            loans = emptyList(),
            history = staleCachedHistory,
            goal = 12,
            targetMonth = YearMonth.of(2026, 12),
            includesHistory = true,
            includeAllUnreturned = true,
        )
        assertEquals(0, progress.activeUnreturnedCount)
        assertEquals(0, progress.borrowedCount)
    }

    @Test
    fun `monthly goal groups returned history by borrow month not by return month`() {
        val month = YearMonth.of(2026, 12)
        val history = buildList {
            repeat(12) { index ->
                add(
                    LibraryHistoryItem(
                        title = "12月借阅图书$index",
                        callNumber = "D12-$index",
                        borrowDate = "2026-12-${(index + 1).toString().padStart(2, '0')} 09:00:00",
                        returnDate = "2026-12-${(index + 15).toString().padStart(2, '0')} 10:00:00",
                    ),
                )
            }
            // Real phone data: these three were borrowed on Nov 3 but returned on Dec 7.
            listOf(
                "基督山伯爵" to "1343519",
                "数据结构" to "1628543",
                "Python常用算法手册" to "1493990",
            ).forEach { (title, call) ->
                add(
                    LibraryHistoryItem(
                        title = title,
                        callNumber = call,
                        borrowDate = "2026-11-03 11:20:00",
                        returnDate = "2026-12-07 09:56:00",
                    ),
                )
            }
        }

        val progress = calculateMonthlyBorrowProgress(
            loans = emptyList(),
            history = history,
            goal = 12,
            targetMonth = month,
            includesHistory = true,
            includeAllUnreturned = true,
        )

        assertEquals(12, progress.borrowedCount)
        assertEquals(12, progress.returnedThisMonthCount)
        assertEquals(0, progress.remainingCount)
        assertTrue(progress.completed)
        // November's three returns are not silently added to December's target.
        val november = calculateMonthlyBorrowProgress(
            loans = emptyList(),
            history = history,
            goal = 12,
            targetMonth = YearMonth.of(2026, 11),
            includesHistory = true,
            includeAllUnreturned = false,
        )
        assertEquals(3, november.borrowedCount)
    }

    @Test
    fun `cross-month renewal still active is excluded from month-only goal`() {
        val month = YearMonth.of(2026, 12)
        val active = LibraryLoan(
            key = "renew-cross-month",
            title = "跨月续借未还书",
            callNumber = "TP1 3",
            borrowDate = "2026-12-12 09:30:00",
            dueDate = "2027-01-12",
            renewCount = 1,
        )
        val history = listOf(
            LibraryHistoryItem(
                title = "跨月续借未还书",
                callNumber = "TP1 3",
                borrowDate = "2026-11-12 08:00:00",
                returnDate = "2026-12-12 09:30:00",
            ),
        )
        val normalized = normalizeLibraryHistory(history, listOf(active))
        assertTrue(normalized.single().currentlyBorrowed)
        assertEquals("", normalized.single().returnDate)
        assertEquals("2026-12-12 09:30:00", normalized.single().renewDate)

        val off = calculateMonthlyBorrowProgress(
            loans = listOf(active),
            history = history,
            targetMonth = month,
            includesHistory = true,
            includeAllUnreturned = false,
        )
        val on = calculateMonthlyBorrowProgress(
            loans = listOf(active),
            history = history,
            targetMonth = month,
            includesHistory = true,
            includeAllUnreturned = true,
        )
        assertEquals(0, off.borrowedCount)
        assertEquals(0, off.returnedThisMonthCount)
        assertEquals(1, off.activeUnreturnedCount)
        assertEquals(1, on.borrowedCount)
        assertEquals(1, on.countedUnreturnedCount)
    }
}
