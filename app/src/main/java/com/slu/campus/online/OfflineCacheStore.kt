package com.slu.campus.online

import android.content.Context
import com.slu.campus.ui.ProjectWalletSummary
import com.slu.campus.ui.QzxyProjectBill
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class CachedQzxyWallets(
    val userId: String,
    val activeProjectId: String,
    val wallet: QzxyWallet?,
    val projectWallets: Map<String, QzxyWallet>,
    val updatedAtMs: Long,
)

data class CachedYktBalance(
    val workNo: String,
    val balance: YktBalance,
    val updatedAtMs: Long,
)

data class CachedXqeTimetable(
    val userId: String,
    val terms: List<XqeTerm>,
    val selectedTermCode: String?,
    val periodTimes: Map<Int, XqePeriodTime>,
    val weeks: Map<String, XqeWeek>,
    val maxWeek: Int,
    val updatedAtMs: Long,
    val schoolCode: String = "",
) {
    fun weekFor(termCode: String, weekNumber: Int): XqeWeek? = weeks["$termCode:$weekNumber"]
}

data class CachedLibraryLoansSnapshot(
    val account: String,
    val loans: List<LibraryLoan>,
    val updatedAtMs: Long,
)

data class CachedLibraryHistorySnapshot(
    val account: String,
    val history: List<LibraryHistoryItem>,
    val updatedAtMs: Long,
)

data class CachedQzxyBillsSnapshot(
    val userId: String,
    val projectBills: List<QzxyProjectBill>,
    val updatedAtMs: Long,
)

data class CachedYktTradesSnapshot(
    val workNo: String,
    val days: Int,
    val total: Int,
    val trades: List<YktTrade>,
    val updatedAtMs: Long,
)

/**
 * Plain read-only offline display cache so balances, timetable, and library loans remain
 * readable when the school network or portals are unavailable.
 *
 * Never stores credentials or tokens (those stay exclusively in [CredentialVault]).
 * Cached entries are scoped by account/userId and cleared on logout or session expiry.
 */
class OfflineCacheStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // ---------------------------------------------------------------------
    // Quzhi wallets
    // ---------------------------------------------------------------------

    fun saveQzxyWallets(
        userId: String,
        activeProjectId: String,
        wallet: QzxyWallet?,
        projectWallets: Map<String, ProjectWalletSummary>,
        updatedAtMs: Long = System.currentTimeMillis(),
    ) {
        if (userId.isBlank()) return
        val walletsMap = buildMap<String, QzxyWallet> {
            projectWallets.forEach { (projectId, summary) ->
                summary.wallet?.let { put(projectId, it) }
            }
            if (activeProjectId.isNotBlank() && wallet != null) {
                put(activeProjectId, wallet)
            }
        }
        if (wallet == null && walletsMap.isEmpty()) return
        runCatching {
            val root = JSONObject()
                .put("userId", userId)
                .put("activeProjectId", activeProjectId)
                .put("updatedAtMs", updatedAtMs)
            wallet?.let { root.put("wallet", encodeQzxyWallet(it)) }
            root.put(
                "projectWallets",
                JSONObject().apply {
                    walletsMap.forEach { (pid, w) -> put(pid, encodeQzxyWallet(w)) }
                },
            )
            prefs.edit().putString(KEY_QZXY_WALLETS, root.toString()).apply()
        }
    }

    fun loadQzxyWallets(expectedUserId: String?): CachedQzxyWallets? {
        val raw = prefs.getString(KEY_QZXY_WALLETS, null) ?: return null
        return runCatching {
            val root = JSONObject(raw)
            val userId = root.string("userId")
            if (userId.isBlank()) return null
            if (!expectedUserId.isNullOrBlank() && userId != expectedUserId) return null
            val wallet = root.optJSONObject("wallet")?.let(::decodeQzxyWallet)
            val projectWallets = buildMap<String, QzxyWallet> {
                root.optJSONObject("projectWallets")?.let { obj ->
                    obj.keys().forEach { pid ->
                        obj.optJSONObject(pid)?.let(::decodeQzxyWallet)?.let { put(pid, it) }
                    }
                }
            }
            if (wallet == null && projectWallets.isEmpty()) return null
            CachedQzxyWallets(
                userId = userId,
                activeProjectId = root.string("activeProjectId"),
                wallet = wallet,
                projectWallets = projectWallets,
                updatedAtMs = root.long("updatedAtMs"),
            )
        }.getOrNull()
    }

    fun clearQzxyWallets() {
        prefs.edit().remove(KEY_QZXY_WALLETS).apply()
    }

    // ---------------------------------------------------------------------
    // YKT balance
    // ---------------------------------------------------------------------

    fun saveYktBalance(
        workNo: String,
        balance: YktBalance,
        updatedAtMs: Long = System.currentTimeMillis(),
    ) {
        if (workNo.isBlank()) return
        runCatching {
            val root = JSONObject()
                .put("workNo", workNo)
                .put("updatedAtMs", updatedAtMs)
                .put("wallet0Cents", balance.wallet0Cents ?: JSONObject.NULL)
                .put("wallet1Cents", balance.wallet1Cents ?: JSONObject.NULL)
                .put("wallet2Cents", balance.wallet2Cents ?: JSONObject.NULL)
                .put("amountCents", balance.amountCents ?: JSONObject.NULL)
                .put("cardStatus", balance.cardStatus ?: JSONObject.NULL)
                .put("cardType", balance.cardType ?: JSONObject.NULL)
            prefs.edit().putString(KEY_YKT_BALANCE, root.toString()).apply()
        }
    }

    fun loadYktBalance(expectedWorkNo: String?): CachedYktBalance? {
        val raw = prefs.getString(KEY_YKT_BALANCE, null) ?: return null
        return runCatching {
            val root = JSONObject(raw)
            val workNo = root.string("workNo")
            if (workNo.isBlank()) return null
            if (!expectedWorkNo.isNullOrBlank() && workNo != expectedWorkNo) return null
            val balance = YktBalance(
                wallet0Cents = if (root.isNull("wallet0Cents")) null else root.optLong("wallet0Cents"),
                wallet1Cents = if (root.isNull("wallet1Cents")) null else root.optLong("wallet1Cents"),
                wallet2Cents = if (root.isNull("wallet2Cents")) null else root.optLong("wallet2Cents"),
                amountCents = if (root.isNull("amountCents")) null else root.optLong("amountCents"),
                cardStatus = if (root.isNull("cardStatus")) null else root.optInt("cardStatus"),
                cardType = if (root.isNull("cardType")) null else root.optInt("cardType"),
            )
            if (!balance.hasAnyValue) return null
            CachedYktBalance(
                workNo = workNo,
                balance = balance,
                updatedAtMs = root.long("updatedAtMs"),
            )
        }.getOrNull()
    }

    fun clearYktBalance() {
        prefs.edit().remove(KEY_YKT_BALANCE).apply()
    }

    // ---------------------------------------------------------------------
    // Xique'er timetable
    // ---------------------------------------------------------------------

    fun saveXqeTimetable(
        userId: String,
        terms: List<XqeTerm>,
        selectedTermCode: String?,
        periodTimes: Map<Int, XqePeriodTime>,
        week: XqeWeek?,
        nextWeek: XqeWeek? = null,
        maxWeek: Int = 20,
        updatedAtMs: Long = System.currentTimeMillis(),
        schoolCode: String = "",
    ) {
        if (userId.isBlank()) return
        runCatching {
            val existing = loadXqeTimetable(userId)
            val mergedWeeks = LinkedHashMap<String, XqeWeek>()
            existing?.weeks?.forEach { (key, value) -> mergedWeeks[key] = value }
            week?.let { mergedWeeks["${it.termCode}:${it.week}"] = it }
            nextWeek?.let { mergedWeeks["${it.termCode}:${it.week}"] = it }
            // Keep at most 12 cached weeks to bound prefs size.
            while (mergedWeeks.size > MAX_CACHED_WEEKS) {
                val oldestKey = mergedWeeks.keys.firstOrNull() ?: break
                mergedWeeks.remove(oldestKey)
            }
            val effectiveTerms = terms.ifEmpty { existing?.terms.orEmpty() }
            val effectivePeriods = periodTimes.ifEmpty { existing?.periodTimes.orEmpty() }
            val effectiveSchoolCode = schoolCode.trim().ifBlank { existing?.schoolCode.orEmpty() }
            val root = JSONObject()
                .put("userId", userId)
                .put("schoolCode", effectiveSchoolCode)
                .put("selectedTermCode", selectedTermCode ?: existing?.selectedTermCode.orEmpty())
                .put("maxWeek", maxOf(maxWeek, week?.maxWeek ?: 1, existing?.maxWeek ?: 1))
                .put("updatedAtMs", updatedAtMs)
                .put(
                    "terms",
                    JSONArray().apply {
                        effectiveTerms.forEach { t ->
                            put(
                                JSONObject()
                                    .put("code", t.code)
                                    .put("name", t.name)
                                    .put("isCurrent", t.isCurrent),
                            )
                        }
                    },
                )
                .put(
                    "periods",
                    JSONArray().apply {
                        effectivePeriods.values.sortedBy { it.section }.forEach { p ->
                            put(
                                JSONObject()
                                    .put("section", p.section)
                                    .put("start", p.start)
                                    .put("end", p.end),
                            )
                        }
                    },
                )
                .put(
                    "weeks",
                    JSONObject().apply {
                        mergedWeeks.forEach { (k, w) -> put(k, encodeXqeWeek(w)) }
                    },
                )
            prefs.edit().putString(KEY_XQE_TIMETABLE, root.toString()).apply()
        }
    }

    fun loadXqeTimetable(expectedUserId: String?): CachedXqeTimetable? {
        val raw = prefs.getString(KEY_XQE_TIMETABLE, null) ?: return null
        return runCatching {
            val root = JSONObject(raw)
            val userId = root.string("userId")
            if (userId.isBlank()) return null
            if (!expectedUserId.isNullOrBlank() && userId != expectedUserId) return null
            val terms = root.optJSONArray("terms")?.objects().orEmpty().mapNotNull { obj ->
                val code = obj.string("code")
                if (code.isBlank()) null
                else XqeTerm(code = code, name = obj.string("name"), isCurrent = obj.optBoolean("isCurrent", false))
            }
            val periods = buildMap<Int, XqePeriodTime> {
                root.optJSONArray("periods")?.objects().orEmpty().forEach { obj ->
                    val sec = obj.int("section")
                    if (sec > 0) {
                        put(sec, XqePeriodTime(sec, obj.string("start"), obj.string("end")))
                    }
                }
            }
            val weeks = LinkedHashMap<String, XqeWeek>()
            root.optJSONObject("weeks")?.let { weeksObj ->
                weeksObj.keys().forEach { key ->
                    weeksObj.optJSONObject(key)?.let(::decodeXqeWeek)?.let { weeks[key] = it }
                }
            }
            if (terms.isEmpty() && weeks.isEmpty()) return null
            CachedXqeTimetable(
                userId = userId,
                terms = terms,
                selectedTermCode = root.stringOrNull("selectedTermCode"),
                periodTimes = periods,
                weeks = weeks,
                maxWeek = root.int("maxWeek", 20).coerceAtLeast(1),
                updatedAtMs = root.long("updatedAtMs"),
                schoolCode = root.string("schoolCode"),
            )
        }.getOrNull()
    }

    fun clearXqeTimetable() {
        prefs.edit().remove(KEY_XQE_TIMETABLE).apply()
    }

    // ---------------------------------------------------------------------
    // Library loans
    // ---------------------------------------------------------------------

    fun saveLibraryLoans(
        account: String,
        loans: List<LibraryLoan>,
        updatedAtMs: Long = System.currentTimeMillis(),
    ) {
        if (account.isBlank()) return
        runCatching {
            val root = JSONObject()
                .put("account", account)
                .put("updatedAtMs", updatedAtMs)
                .put(
                    "loans",
                    JSONArray().apply {
                        loans.forEach { loan ->
                            put(
                                JSONObject()
                                    .put("key", loan.key)
                                    .put("title", loan.title)
                                    .put("callNumber", loan.callNumber)
                                    .put("location", loan.location)
                                    .put("renewCount", loan.renewCount ?: -1)
                                    .put("borrowDate", loan.borrowDate)
                                    .put("dueDate", loan.dueDate)
                                    .put("overdueText", loan.overdueText)
                                    .put("renewable", false), // Offline snapshot cannot trigger renew
                            )
                        }
                    },
                )
            prefs.edit().putString(KEY_LIBRARY_LOANS, root.toString()).apply()
        }
    }

    fun loadLibraryLoans(expectedAccount: String?): CachedLibraryLoansSnapshot? {
        val raw = prefs.getString(KEY_LIBRARY_LOANS, null) ?: return null
        return runCatching {
            val root = JSONObject(raw)
            val account = root.string("account")
            if (account.isBlank()) return null
            if (!expectedAccount.isNullOrBlank() && account != expectedAccount) return null
            val loans = root.optJSONArray("loans")?.objects().orEmpty().map { obj ->
                val rc = obj.int("renewCount", -1)
                LibraryLoan(
                    key = obj.string("key"),
                    title = obj.string("title").ifBlank { "未命名图书" },
                    callNumber = obj.string("callNumber"),
                    location = obj.string("location"),
                    renewCount = if (rc >= 0) rc else null,
                    borrowDate = obj.string("borrowDate"),
                    dueDate = obj.string("dueDate"),
                    overdueText = obj.string("overdueText"),
                    renewable = false,
                    checkboxName = null,
                )
            }
            CachedLibraryLoansSnapshot(
                account = account,
                loans = loans,
                updatedAtMs = root.long("updatedAtMs"),
            )
        }.getOrNull()
    }

    fun saveLibraryHistory(
        account: String,
        history: List<LibraryHistoryItem>,
        updatedAtMs: Long = System.currentTimeMillis(),
    ) {
        if (account.isBlank()) return
        runCatching {
            val root = JSONObject()
                .put("account", account)
                .put("updatedAtMs", updatedAtMs)
                .put(
                    "history",
                    JSONArray().apply {
                        history.take(MAX_CACHED_BILLS).forEach { item ->
                            put(
                                JSONObject()
                                    .put("title", item.title)
                                    .put("callNumber", item.callNumber)
                                    .put("borrowDate", item.borrowDate)
                                    .put("returnDate", item.returnDate)
                                    .put("renewDate", item.renewDate)
                                    .put("currentlyBorrowed", item.currentlyBorrowed)
                                    .put("dueDate", item.dueDate)
                                    .put("renewCount", item.renewCount),
                            )
                        }
                    },
                )
            prefs.edit().putString(KEY_LIBRARY_HISTORY, root.toString()).apply()
        }
    }

    fun loadLibraryHistory(expectedAccount: String?): CachedLibraryHistorySnapshot? {
        val raw = prefs.getString(KEY_LIBRARY_HISTORY, null) ?: return null
        return runCatching {
            val root = JSONObject(raw)
            val account = root.string("account")
            if (account.isBlank()) return null
            if (!expectedAccount.isNullOrBlank() && account != expectedAccount) return null
            val items = root.optJSONArray("history")?.objects().orEmpty().map { obj ->
                LibraryHistoryItem(
                    title = obj.string("title").ifBlank { "未命名图书" },
                    callNumber = obj.string("callNumber"),
                    borrowDate = obj.string("borrowDate"),
                    returnDate = obj.string("returnDate"),
                    renewDate = obj.string("renewDate"),
                    currentlyBorrowed = obj.optBoolean("currentlyBorrowed", false),
                    dueDate = obj.string("dueDate"),
                    renewCount = obj.int("renewCount", 0),
                )
            }
            CachedLibraryHistorySnapshot(
                account = account,
                history = items,
                updatedAtMs = root.long("updatedAtMs"),
            )
        }.getOrNull()
    }

    fun clearLibraryLoans() {
        prefs.edit()
            .remove(KEY_LIBRARY_LOANS)
            .remove(KEY_LIBRARY_HISTORY)
            .apply()
    }

    // ---------------------------------------------------------------------
    // Spending analytics offline bill snapshots (Quzhi + YKT)
    // ---------------------------------------------------------------------

    fun saveQzxyBills(
        userId: String,
        projectBills: List<QzxyProjectBill>,
        updatedAtMs: Long = System.currentTimeMillis(),
    ) {
        if (userId.isBlank()) return
        runCatching {
            val array = JSONArray()
            projectBills.take(MAX_CACHED_BILLS).forEach { entry ->
                val b = entry.bill
                array.put(
                    JSONObject()
                        .put("projectId", entry.projectId)
                        .put("projectName", entry.projectName)
                        .put("orderId", b.orderId)
                        .put("orderNo", b.orderNo)
                        .put("consumeDate", b.consumeDate)
                        .put("amountYuan", b.amountYuan)
                        .put("description", b.description)
                        .put("deviceTypeName", b.deviceTypeName)
                        .put("deviceDescription", b.deviceDescription),
                )
            }
            val root = JSONObject()
                .put("userId", userId)
                .put("updatedAtMs", updatedAtMs)
                .put("bills", array)
            prefs.edit().putString(KEY_QZXY_BILLS, root.toString()).apply()
        }
    }

    fun loadQzxyBills(expectedUserId: String?): CachedQzxyBillsSnapshot? {
        val raw = prefs.getString(KEY_QZXY_BILLS, null) ?: return null
        return runCatching {
            val root = JSONObject(raw)
            val userId = root.string("userId")
            if (userId.isBlank()) return null
            if (!expectedUserId.isNullOrBlank() && userId != expectedUserId) return null
            val list = root.optJSONArray("bills")?.objects().orEmpty().map { obj ->
                QzxyProjectBill(
                    projectId = obj.string("projectId"),
                    projectName = obj.string("projectName"),
                    bill = QzxyBill(
                        orderId = obj.string("orderId"),
                        orderNo = obj.string("orderNo"),
                        consumeDate = obj.string("consumeDate"),
                        amountYuan = obj.double("amountYuan"),
                        description = obj.string("description"),
                        deviceTypeName = obj.string("deviceTypeName"),
                        deviceDescription = obj.string("deviceDescription"),
                    ),
                )
            }
            CachedQzxyBillsSnapshot(
                userId = userId,
                projectBills = list,
                updatedAtMs = root.long("updatedAtMs"),
            )
        }.getOrNull()
    }

    fun clearQzxyBills() {
        prefs.edit().remove(KEY_QZXY_BILLS).apply()
    }

    fun saveYktTrades(
        workNo: String,
        days: Int,
        total: Int,
        trades: List<YktTrade>,
        updatedAtMs: Long = System.currentTimeMillis(),
    ) {
        if (workNo.isBlank()) return
        runCatching {
            val array = JSONArray()
            trades.take(MAX_CACHED_BILLS).forEach { t ->
                array.put(
                    JSONObject()
                        .put("tradeNo", t.tradeNo)
                        .put("desc", t.desc)
                        .put("amountCents", t.amountCents)
                        .put("tradeTime", t.tradeTime)
                        .put("isRecharge", t.isRecharge ?: JSONObject.NULL)
                        .put("payWay", t.payWay ?: JSONObject.NULL)
                        .put("devName", t.devName)
                        .put("remark", t.remark)
                        .put("wallet0AfterCents", t.wallet0AfterCents ?: JSONObject.NULL),
                )
            }
            val root = JSONObject()
                .put("workNo", workNo)
                .put("days", days)
                .put("total", total)
                .put("updatedAtMs", updatedAtMs)
                .put("trades", array)
            prefs.edit().putString(KEY_YKT_TRADES, root.toString()).apply()
        }
    }

    fun loadYktTrades(expectedWorkNo: String?): CachedYktTradesSnapshot? {
        val raw = prefs.getString(KEY_YKT_TRADES, null) ?: return null
        return runCatching {
            val root = JSONObject(raw)
            val workNo = root.string("workNo")
            if (workNo.isBlank()) return null
            if (!expectedWorkNo.isNullOrBlank() && workNo != expectedWorkNo) return null
            val list = root.optJSONArray("trades")?.objects().orEmpty().map { obj ->
                YktTrade(
                    tradeNo = obj.string("tradeNo"),
                    desc = obj.string("desc"),
                    amountCents = obj.long("amountCents"),
                    tradeTime = obj.string("tradeTime"),
                    isRecharge = if (obj.isNull("isRecharge")) null else obj.optInt("isRecharge"),
                    payWay = if (obj.isNull("payWay")) null else obj.optInt("payWay"),
                    devName = obj.string("devName"),
                    remark = obj.string("remark"),
                    wallet0AfterCents = if (obj.isNull("wallet0AfterCents")) null else obj.optLong("wallet0AfterCents"),
                )
            }
            CachedYktTradesSnapshot(
                workNo = workNo,
                days = root.int("days", 30),
                total = root.int("total", list.size),
                trades = list,
                updatedAtMs = root.long("updatedAtMs"),
            )
        }.getOrNull()
    }

    fun clearYktTrades() {
        prefs.edit().remove(KEY_YKT_TRADES).apply()
    }

    private fun encodeQzxyWallet(w: QzxyWallet): JSONObject = JSONObject()
        .put("balance", w.balance)
        .put("basicMoney", w.basicMoney ?: JSONObject.NULL)
        .put("givenMoney", w.givenMoney ?: JSONObject.NULL)

    private fun decodeQzxyWallet(obj: JSONObject): QzxyWallet = QzxyWallet(
        balance = obj.double("balance"),
        basicMoney = if (obj.isNull("basicMoney")) null else obj.optDouble("basicMoney").takeIf { !it.isNaN() },
        givenMoney = if (obj.isNull("givenMoney")) null else obj.optDouble("givenMoney").takeIf { !it.isNaN() },
    )

    private fun encodeXqeWeek(week: XqeWeek): JSONObject = JSONObject()
        .put("termCode", week.termCode)
        .put("week", week.week)
        .put("firstMonday", week.firstMonday?.toString() ?: "")
        .put("maxWeek", week.maxWeek)
        .put(
            "days",
            JSONObject().apply {
                week.days.forEach { (weekday, courses) ->
                    put(
                        weekday.toString(),
                        JSONArray().apply {
                            courses.forEach { c ->
                                put(
                                    JSONObject()
                                        .put("id", c.id)
                                        .put("name", c.name)
                                        .put("teacher", c.teacher)
                                        .put("room", c.room)
                                        .put("weekday", c.weekday)
                                        .put("startSection", c.startSection)
                                        .put("endSection", c.endSection)
                                        .put("sectionsText", c.sectionsText)
                                        .put("startTime", c.startTime)
                                        .put("endTime", c.endTime)
                                        .put("weeksText", c.weeksText)
                                        .put("teachingClass", c.teachingClass)
                                        .put("courseCode", c.courseCode)
                                        .put("teacherCode", c.teacherCode)
                                        .put("studentCount", c.studentCount),
                                )
                            }
                        },
                    )
                }
            },
        )

    private fun decodeXqeWeek(obj: JSONObject): XqeWeek {
        val days = buildMap<Int, List<XqeCourse>> {
            val daysObj = obj.optJSONObject("days")
            for (day in 1..7) {
                val list = daysObj?.optJSONArray(day.toString())?.objects().orEmpty().map { c ->
                    XqeCourse(
                        id = c.string("id"),
                        name = c.string("name"),
                        teacher = c.string("teacher"),
                        room = c.string("room"),
                        weekday = c.int("weekday", day),
                        startSection = c.int("startSection", 1),
                        endSection = c.int("endSection", 1),
                        sectionsText = c.string("sectionsText"),
                        startTime = c.string("startTime"),
                        endTime = c.string("endTime"),
                        weeksText = c.string("weeksText"),
                        teachingClass = c.string("teachingClass"),
                        courseCode = c.string("courseCode"),
                        teacherCode = c.string("teacherCode"),
                        studentCount = c.string("studentCount"),
                    )
                }
                put(day, list)
            }
        }
        val firstMonday = obj.string("firstMonday").takeIf { it.isNotBlank() }?.let {
            runCatching { LocalDate.parse(it) }.getOrNull()
        }
        return XqeWeek(
            termCode = obj.string("termCode"),
            week = obj.int("week", 1),
            firstMonday = firstMonday,
            maxWeek = obj.int("maxWeek", 20).coerceAtLeast(1),
            days = days,
        )
    }

    companion object {
        const val PREFS_NAME = "slu_offline_cache"
        private const val KEY_QZXY_WALLETS = "qzxy_wallets"
        private const val KEY_YKT_BALANCE = "ykt_balance"
        private const val KEY_XQE_TIMETABLE = "xqe_timetable"
        private const val KEY_LIBRARY_LOANS = "library_loans"
        private const val KEY_LIBRARY_HISTORY = "library_history"
        private const val KEY_QZXY_BILLS = "qzxy_bills"
        private const val KEY_YKT_TRADES = "ykt_trades"
        private const val MAX_CACHED_WEEKS = 12
        private const val MAX_CACHED_BILLS = 300
    }
}

private val CACHE_TIME_TODAY_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val CACHE_TIME_OTHER_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm")

fun formatCacheTimestamp(updatedAtMs: Long?): String {
    if (updatedAtMs == null || updatedAtMs <= 0L) return ""
    return runCatching {
        val zone = ZoneId.systemDefault()
        val dt = Instant.ofEpochMilli(updatedAtMs).atZone(zone)
        if (dt.toLocalDate() == LocalDate.now(zone)) {
            "今天 ${dt.format(CACHE_TIME_TODAY_FMT)}"
        } else {
            dt.format(CACHE_TIME_OTHER_FMT)
        }
    }.getOrDefault("")
}
