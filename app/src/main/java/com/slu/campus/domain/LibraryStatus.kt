package com.slu.campus.domain

import com.slu.campus.online.LibraryLoan
import com.slu.campus.online.LibraryHistoryItem
import com.slu.campus.online.parseLibraryDate
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

const val DEFAULT_LIBRARY_MONTHLY_GOAL = 12
const val MIN_LIBRARY_MONTHLY_GOAL = 1
const val MAX_LIBRARY_MONTHLY_GOAL = 50

data class MonthlyBorrowProgress(
    val month: YearMonth,
    val goal: Int,
    val borrowedCount: Int,
    val remainingCount: Int,
    val includesHistory: Boolean,
    /** Every currently unreturned copy, independent of the selected counting mode. */
    val activeUnreturnedCount: Int = 0,
    val includeAllUnreturned: Boolean = true,
    /** Currently unreturned copies that are actually included in [borrowedCount]. */
    val countedUnreturnedCount: Int = 0,
    /** Returned copies originally borrowed in [month] and not overlapping an active copy. */
    val returnedThisMonthCount: Int = 0,
) {
    val completed: Boolean get() = remainingCount <= 0
    val progressFraction: Float
        get() = if (goal <= 0) 1f else (borrowedCount.toFloat() / goal.toFloat()).coerceIn(0f, 1f)
}

fun normalizeLibraryMonthlyGoal(goal: Int): Int =
    goal.coerceIn(MIN_LIBRARY_MONTHLY_GOAL, MAX_LIBRARY_MONTHLY_GOAL)

private fun bookCopyIdentity(callNumber: String, title: String): String {
    val normalizedCall = callNumber.trim().replace(Regex("""\s+"""), " ").uppercase()
    if (normalizedCall.isNotBlank()) return "call:$normalizedCall"
    val normalizedTitle = title.trim().replace(Regex("""\s+"""), " ")
    return if (normalizedTitle.isNotBlank()) "title:$normalizedTitle" else ""
}

private val CLOCK_HM_REGEX = Regex("""(\d{1,2}):(\d{2})""")

private fun sameLibraryTimestamp(a: String, b: String): Boolean {
    val ta = a.trim().replace(Regex("""\s+"""), " ")
    val tb = b.trim().replace(Regex("""\s+"""), " ")
    if (ta.isBlank() || tb.isBlank()) return false
    if (ta == tb) return true
    val da = parseLibraryDate(ta) ?: return false
    val db = parseLibraryDate(tb) ?: return false
    if (da != db) return false
    val hma = CLOCK_HM_REGEX.find(ta)
    val hmb = CLOCK_HM_REGEX.find(tb)
    if (hma == null || hmb == null) return true
    return hma.groupValues[1].toIntOrNull() == hmb.groupValues[1].toIntOrNull() &&
        hma.groupValues[2].toIntOrNull() == hmb.groupValues[2].toIntOrNull()
}

/**
 * Counts distinct books toward the monthly reading target (school default: 12 books/month).
 *
 * Deduplication guarantees a renewed book is always counted **at most once** even when the OPAC
 * splits renewals into multiple history rows or shifts Borrowing.aspx's borrow date to the renewal
 * timestamp.
 *
 * Two configurable modes, literally matching the UI switch "统计含当前已借未还":
 * - [includeAllUnreturned] = `true` (default): returned copies originally borrowed in
 *   [targetMonth] **plus every currently unreturned copy** (regardless of borrow month).
 * - [includeAllUnreturned] = `false`: only returned copies originally borrowed in [targetMonth];
 *   currently unreturned copies are excluded entirely. Turning the switch on therefore always
 *   adds exactly the current unreturned book count (deduplicated once per copy).
 */
fun calculateMonthlyBorrowProgress(
    loans: List<LibraryLoan>,
    history: List<LibraryHistoryItem>,
    goal: Int = DEFAULT_LIBRARY_MONTHLY_GOAL,
    targetMonth: YearMonth = YearMonth.now(),
    includesHistory: Boolean = false,
    includeAllUnreturned: Boolean = true,
): MonthlyBorrowProgress {
    val safeGoal = normalizeLibraryMonthlyGoal(goal)
    val merged = mergeLibraryHistoryWithLoans(history, loans)
    val allActiveCopies = LinkedHashSet<String>()
    val returnedTargetMonth = LinkedHashSet<String>()

    // Resolve earliest original borrow date for chained renewal rows of the same copy.
    val historyByCopy = merged.groupBy { bookCopyIdentity(it.callNumber, it.title) }
    fun originalBorrowDateOf(item: LibraryHistoryItem): LocalDate? {
        val copyKey = bookCopyIdentity(item.callNumber, item.title)
        val ownDate = parseLibraryDate(item.borrowDate) ?: return null
        val siblings = historyByCopy[copyKey].orEmpty()
        if (siblings.size <= 1) return ownDate
        var cursor = item
        val visited = mutableSetOf(item)
        while (true) {
            val prev = siblings.firstOrNull { candidate ->
                candidate !in visited &&
                    sameLibraryTimestamp(candidate.renewDate.ifBlank { candidate.returnDate }, cursor.borrowDate)
            } ?: break
            visited += prev
            cursor = prev
        }
        return parseLibraryDate(cursor.borrowDate) ?: ownDate
    }

    merged.forEach { item ->
        val identity = bookCopyIdentity(item.callNumber, item.title)
        if (identity.isBlank()) return@forEach
        if (item.currentlyBorrowed) {
            allActiveCopies.add(identity)
        } else {
            // A stale cached active row is demoted by normalizeLibraryHistory without inventing
            // a return timestamp; only rows with a real return/renewal timestamp count as returned.
            if (item.returnDate.isBlank() && item.renewDate.isBlank()) return@forEach
            val date = originalBorrowDateOf(item) ?: return@forEach
            if (YearMonth.from(date) == targetMonth) returnedTargetMonth.add(identity)
        }
    }

    // Keep the two sides disjoint so ON minus OFF is exactly the number of current unreturned
    // copies, even for a copy that was returned and borrowed again in the same month.
    val returnedOnly = returnedTargetMonth.filterTo(LinkedHashSet()) { it !in allActiveCopies }
    val countedCopies = if (includeAllUnreturned) {
        LinkedHashSet<String>().apply {
            addAll(allActiveCopies)
            addAll(returnedOnly)
        }
    } else {
        returnedOnly
    }
    val count = countedCopies.size
    return MonthlyBorrowProgress(
        month = targetMonth,
        goal = safeGoal,
        borrowedCount = count,
        remainingCount = (safeGoal - count).coerceAtLeast(0),
        includesHistory = includesHistory,
        activeUnreturnedCount = allActiveCopies.size,
        includeAllUnreturned = includeAllUnreturned,
        countedUnreturnedCount = if (includeAllUnreturned) allActiveCopies.size else 0,
        returnedThisMonthCount = returnedOnly.size,
    )
}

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
    if (items.isEmpty()) return items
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
                lastTime.isNotBlank() && sameLibraryTimestamp(lastTime, loanTime)
            } else {
                // A never-renewed active loan is only the same transaction when the borrow time
                // matches. An older returned record of a returned-then-reborrowed copy differs.
                sameLibraryTimestamp(itemBorrowTime, loanTime)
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
            // Cached history rows may still carry currentlyBorrowed=true from an earlier sync.
            // When a fresh active-loan list no longer contains that copy, it must be demoted so a
            // returned book is not counted as unreturned forever until history is re-fetched.
            if (item.currentlyBorrowed) item.copy(currentlyBorrowed = false) else item
        }
    }
}

/**
 * Combines OPAC borrow history with currently checked-out [activeLoans] so unreturned books
 * always appear in the history list (deduplicated against copies already flagged as active in
 * [history]), ordered with unreturned books pinned at the top followed by returned history.
 */
fun mergeLibraryHistoryWithLoans(
    history: List<LibraryHistoryItem>,
    activeLoans: List<LibraryLoan>,
): List<LibraryHistoryItem> {
    val normalized = normalizeLibraryHistory(history, activeLoans)
    val matchedLoanIndices = mutableSetOf<Int>()

    fun loanMatchesItem(loan: LibraryLoan, item: LibraryHistoryItem): Boolean {
        val loanCall = loan.callNumber.trim()
        val itemCall = item.callNumber.trim()
        if (loanCall.isNotBlank() && itemCall.isNotBlank()) return loanCall == itemCall
        return loan.title.isNotBlank() && loan.title.trim() == item.title.trim()
    }

    val enrichedHistory = normalized.map { item ->
        if (!item.currentlyBorrowed) {
            item
        } else {
            val matchIndex = activeLoans.indices.firstOrNull { idx ->
                idx !in matchedLoanIndices && loanMatchesItem(activeLoans[idx], item)
            }
            if (matchIndex != null) {
                matchedLoanIndices += matchIndex
                val loan = activeLoans[matchIndex]
                item.copy(
                    dueDate = item.dueDate.ifBlank { loan.dueDate },
                    renewCount = maxOf(item.renewCount, loan.renewCount ?: 0),
                )
            } else {
                item
            }
        }
    }

    val missingActiveItems = activeLoans.mapIndexedNotNull { idx, loan ->
        if (idx in matchedLoanIndices) {
            null
        } else {
            LibraryHistoryItem(
                title = loan.title,
                callNumber = loan.callNumber,
                borrowDate = loan.borrowDate,
                returnDate = "",
                renewDate = "",
                currentlyBorrowed = true,
                dueDate = loan.dueDate,
                renewCount = loan.renewCount ?: 0,
            )
        }
    }

    val collapsed = collapseChainedRenewals(missingActiveItems + enrichedHistory)
    val unreturned = collapsed
        .filter { it.currentlyBorrowed }
        .sortedWith(
            compareByDescending<LibraryHistoryItem> { parseLibraryDate(it.borrowDate) ?: LocalDate.MIN }
                .thenByDescending { it.borrowDate },
        )
    val returned = collapsed
        .filterNot { it.currentlyBorrowed }
        .sortedWith(
            compareByDescending<LibraryHistoryItem> { parseLibraryDate(it.returnDate.ifBlank { it.borrowDate }) ?: LocalDate.MIN }
                .thenByDescending { it.returnDate.ifBlank { it.borrowDate } },
        )
    return unreturned + returned
}

/**
 * The school OPAC writes a separate history row every time a copy is renewed (where the earlier
 * row's "归还时间" equals the renewed row's "借阅时间" down to the second). Collapse chained
 * renewal rows for the same copy into one clean borrow entry with original borrowDate, final
 * returnDate, latest renewDate, and renewCount.
 */
private fun collapseChainedRenewals(items: List<LibraryHistoryItem>): List<LibraryHistoryItem> {
    if (items.size <= 1) return items
    val groups = LinkedHashMap<String, MutableList<LibraryHistoryItem>>()
    items.forEachIndexed { idx, item ->
        val key = bookCopyIdentity(item.callNumber, item.title).ifBlank { "row:$idx" }
        groups.getOrPut(key) { mutableListOf() }.add(item)
    }
    val out = mutableListOf<LibraryHistoryItem>()
    for (group in groups.values) {
        if (group.size == 1) {
            out += group.first()
            continue
        }
        val sorted = group.sortedWith(
            compareBy<LibraryHistoryItem> { parseLibraryDate(it.borrowDate) ?: LocalDate.MAX }
                .thenBy { it.borrowDate.trim() }
                .thenBy { it.currentlyBorrowed },
        )
        val mergedGroup = mutableListOf<LibraryHistoryItem>()
        for (item in sorted) {
            val prevIndex = mergedGroup.indexOfLast { prev ->
                val prevEnd = prev.returnDate.ifBlank { prev.renewDate }
                prevEnd.isNotBlank() &&
                    sameLibraryTimestamp(prevEnd, item.borrowDate) &&
                    (!item.currentlyBorrowed || item.renewCount > 0 || prev.renewDate.isNotBlank())
            }
            if (prevIndex >= 0) {
                val prev = mergedGroup[prevIndex]
                val renewalStamp = item.renewDate.ifBlank { item.borrowDate }
                mergedGroup[prevIndex] = prev.copy(
                    returnDate = if (item.currentlyBorrowed) "" else item.returnDate,
                    renewDate = renewalStamp,
                    currentlyBorrowed = item.currentlyBorrowed,
                    dueDate = item.dueDate.ifBlank { prev.dueDate },
                    renewCount = maxOf(prev.renewCount + 1, item.renewCount),
                )
            } else {
                mergedGroup += item
            }
        }
        out += mergedGroup
    }
    return out
}
