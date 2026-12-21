package com.slu.campus.online

import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** WebVPN OPAC proxy prefix observed on the official portal; used as the initial login URL. */
object LibraryDefaults {
    const val BASE_URL = "https://vpn.slu.edu.cn:5879"
    const val DEFAULT_OPAC_PREFIX = "/http/webvpn6411f8c8e20abdd7f997f1c96dfc6614"
    const val LOGIN_URL = "$BASE_URL$DEFAULT_OPAC_PREFIX/login.aspx"
    const val VPN_HOME_URL = "$BASE_URL/"
    const val WEBVPN_HOST = "vpn.slu.edu.cn"
    const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 15; PLQ110) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/159.0.0.0 Mobile Safari/537.36"
}

/** Native API session metadata; cookies live only in the in-memory OkHttp cookie jar. */
data class LibraryWebSession(
    val prefix: String = LibraryDefaults.DEFAULT_OPAC_PREFIX,
    val userAgent: String = LibraryDefaults.USER_AGENT,
)

data class LibraryLoan(
    val key: String,
    val title: String,
    val callNumber: String = "",
    val location: String = "",
    val renewCount: Int? = null,
    val borrowDate: String = "",
    val dueDate: String = "",
    val overdueText: String = "",
    val renewable: Boolean = false,
    val checkboxName: String? = null,
) {
    val dueLocalDate: LocalDate? get() = parseLibraryDate(dueDate)
    val overdueDays: Int? get() = Regex("""-?\d+""").find(overdueText)?.value?.toIntOrNull()
}

data class LibraryHistoryItem(
    val title: String,
    val callNumber: String = "",
    val borrowDate: String = "",
    val returnDate: String = "",
    /** For a still-borrowed copy the OPAC "归还时间" column may actually hold its latest renewal time. */
    val renewDate: String = "",
    val currentlyBorrowed: Boolean = false,
    /** Populated from the active loan list when this copy is currently unreturned. */
    val dueDate: String = "",
    /** Number of chained renewal records collapsed into this single borrow entry. */
    val renewCount: Int = 0,
)

data class LibraryBookResult(
    val id: String,
    val title: String,
    val callNumber: String = "",
    val author: String = "",
    val publisher: String = "",
    val publishDate: String = "",
)

data class LibraryHolding(
    val location: String = "",
    val callNumber: String = "",
    val barcode: String = "",
    val denseRack: String = "",
    val borrowTime: String = "",
    val dueDate: String = "",
) {
    /** The OPAC leaves both loan timestamps blank for copies that are not currently checked out. */
    val isAvailable: Boolean get() = borrowTime.isBlank() && dueDate.isBlank()
}

data class LibraryBookDetail(
    val id: String,
    val title: String,
    val author: String = "",
    val seriesName: String = "",
    val isbn: String = "",
    val callNumber: String = "",
    val clc: String = "",
    val price: String = "",
    val publisher: String = "",
    val publishDate: String = "",
    val subject: String = "",
    val language: String = "",
    val docType: String = "",
    val holdings: List<LibraryHolding> = emptyList(),
) {
    val availableCount: Int get() = holdings.count { it.isAvailable }
}

/** Thrown when OPAC returns its login page or WebVPN asks for SSO again. */
class LibraryAuthRequiredException(message: String = "图书馆登录已失效，请重新登录") : Exception(message)

/** Thrown when the native WebVPN or OPAC login form rejects the supplied credentials. */
class LibraryLoginException(message: String) : Exception(message)

/** WebVPN login response code 2040: the account must change its initial/default WebVPN password first. */
data class LibraryFirstLoginChallenge(
    val enToken: String,
    val aesKey: String,
    val passwordLength: Int = 8,
    val strengthLevel: Int? = null,
    val message: String = "",
)

class LibraryFirstLoginRequiredException(
    val challenge: LibraryFirstLoginChallenge,
    message: String = challenge.message.ifBlank { "首次登录，请先修改 WebVPN 默认密码" },
) : Exception(message)

/** Thrown when a library page cannot be parsed into the expected structure. */
class LibraryParseException(message: String) : Exception(message)

data class LibrarySearchPage(
    val query: String,
    val page: Int,
    val totalPages: Int,
    val items: List<LibraryBookResult>,
)

interface LibraryRemote {
    /** Logs into WebVPN (account + WebVPN password) and OPAC (reader account + library password). */
    suspend fun login(account: String, webVpnPassword: String, opacPassword: String): LibraryWebSession
    /** Completes the WebVPN first-login (code 2040) password change using the challenge token. */
    suspend fun changeFirstLoginPassword(
        challenge: LibraryFirstLoginChallenge,
        oldPassword: String,
        newPassword: String,
    ): String
    /** Drops the in-memory WebVPN/OPAC cookies. */
    fun clearSession()
    suspend fun loans(session: LibraryWebSession): List<LibraryLoan>
    /** Returns any server alert text; an empty string means the page returned without an alert. */
    suspend fun renew(session: LibraryWebSession, loan: LibraryLoan): String
    suspend fun history(session: LibraryWebSession): List<LibraryHistoryItem>
    suspend fun search(session: LibraryWebSession, query: String): List<LibraryBookResult>
    /**
     * Fetches a single OPAC quick-search result page. Default implementation slices [search]
     * into fixed-size pages so existing test fakes work without boilerplate.
     */
    suspend fun searchPage(session: LibraryWebSession, query: String, page: Int = 1): LibrarySearchPage {
        val all = search(session, query)
        val pageSize = 20
        val totalPages = if (all.isEmpty()) 1 else ((all.size - 1) / pageSize) + 1
        val target = page.coerceIn(1, totalPages)
        val from = (target - 1) * pageSize
        val to = minOf(from + pageSize, all.size)
        return LibrarySearchPage(
            query = query.trim(),
            page = target,
            totalPages = totalPages,
            items = if (from < to) all.subList(from, to) else emptyList(),
        )
    }
    suspend fun book(session: LibraryWebSession, id: String): LibraryBookDetail
}

private val LIBRARY_DATE_REGEX: Regex = Regex("""(\d{4})[-/.年](\d{1,2})[-/.月](\d{1,2})""")

fun parseLibraryDate(raw: String): LocalDate? {
    val match = LIBRARY_DATE_REGEX.find(raw.trim()) ?: return null
    val year = match.groupValues[1].toIntOrNull() ?: return null
    val month = match.groupValues[2].toIntOrNull() ?: return null
    val day = match.groupValues[3].toIntOrNull() ?: return null
    return runCatching { LocalDate.of(year, month, day) }.getOrNull()
}
