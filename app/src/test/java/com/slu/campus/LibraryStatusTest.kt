package com.slu.campus

import com.slu.campus.domain.libraryDueStatus
import com.slu.campus.domain.normalizeLibraryHistory
import com.slu.campus.online.LibraryHistoryItem
import com.slu.campus.online.LibraryLoan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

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
}
