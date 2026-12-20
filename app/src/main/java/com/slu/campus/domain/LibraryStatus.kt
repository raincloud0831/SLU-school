package com.slu.campus.domain

import com.slu.campus.online.LibraryLoan
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class LibraryDueStatus(
    val daysUntilDue: Long,
    val label: String,
    val urgent: Boolean,
    val overdue: Boolean,
)

fun libraryDueStatus(loan: LibraryLoan, today: LocalDate = LocalDate.now()): LibraryDueStatus? {
    val due = loan.dueLocalDate ?: return null
    val days = ChronoUnit.DAYS.between(today, due)
    val label = when {
        days < 0L -> "已超期 ${-days} 天"
        days == 0L -> "今天到期"
        days == 1L -> "明天到期"
        else -> "还有 $days 天到期"
    }
    return LibraryDueStatus(
        daysUntilDue = days,
        label = label,
        urgent = days <= 3L,
        overdue = days < 0L,
    )
}
