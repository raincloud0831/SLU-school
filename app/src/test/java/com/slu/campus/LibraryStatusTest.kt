package com.slu.campus

import com.slu.campus.domain.libraryDueStatus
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
}
