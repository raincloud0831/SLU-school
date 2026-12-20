package com.slu.campus.domain

import com.slu.campus.online.LibraryLoan
import com.slu.campus.online.LibraryHistoryItem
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

/**
 * The OPAC history page's "归还时间" column also serves as the latest renewal timestamp for
 * copies that are still checked out. Cross-check the current loan list so a renewal time is
 * never presented as a return time.
 */
fun normalizeLibraryHistory(
    items: List<LibraryHistoryItem>,
    activeLoans: List<LibraryLoan>,
): List<LibraryHistoryItem> {
    if (items.isEmpty() || activeLoans.isEmpty()) return items
    val currentIndices = mutableSetOf<Int>()
    for (loan in activeLoans) {
        // After a renewal Borrowing.aspx's "借书时间" becomes the renewal time, which matches
        // the last timestamp in the history row. For a never-renewed active loan, the original
        // borrow date matches directly. A returned-then-reborrowed older copy has neither match
        // and must stay classified as returned.
        val chosen = items.indices.firstOrNull { index ->
            val item = items[index]
            val identityMatches =
                (item.callNumber.isNotBlank() && item.callNumber.trim() == loan.callNumber.trim()) ||
                    (
                        item.title.isNotBlank() && item.title.trim() == loan.title.trim() &&
                            (item.callNumber.isBlank() || loan.callNumber.isBlank())
                        )
            if (!identityMatches) return@firstOrNull false
            val loanTime = loan.borrowDate.trim()
            val lastTime = item.renewDate.ifBlank { item.returnDate }.trim()
            val itemBorrowTime = item.borrowDate.trim()
            if (!loanTime.isNotBlank()) return@firstOrNull false
            if ((loan.renewCount ?: 0) > 0) {
                // Borrowing.aspx updates "借书时间" to the renewal timestamp, which is the same
                // timestamp the history page places in the "归还时间" column for this copy.
                lastTime.isNotBlank() && lastTime == loanTime
            } else {
                // A never-renewed active loan is only the same transaction when the borrow time
                // matches. An older returned record of a returned-then-reborrowed copy differs.
                itemBorrowTime == loanTime
            }
        }
        if (chosen != null) currentIndices += chosen
    }
    return items.mapIndexed { index, item ->
        if (index in currentIndices) {
            item.copy(
                renewDate = item.renewDate.ifBlank { item.returnDate },
                returnDate = "",
                currentlyBorrowed = true,
            )
        } else {
            item
        }
    }
}
