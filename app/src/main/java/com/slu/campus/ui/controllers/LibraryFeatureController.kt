package com.slu.campus.ui.controllers

import com.slu.campus.domain.normalizeLibraryHistory
import com.slu.campus.domain.normalizeLibraryMonthlyGoal
import com.slu.campus.online.LibraryAuthRequiredException
import com.slu.campus.online.LibraryFirstLoginChallenge
import com.slu.campus.online.LibraryFirstLoginRequiredException
import com.slu.campus.online.LibraryLoan
import com.slu.campus.online.LibraryLoginException
import com.slu.campus.online.LibraryParseException
import com.slu.campus.online.LibraryRemote
import com.slu.campus.online.LibraryWebSession
import com.slu.campus.online.userMessage
import com.slu.campus.ui.DetailRoute
import com.slu.campus.ui.LibraryUiState
import com.slu.campus.widget.LibraryReminderScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Domain controller for 图书馆 (WebVPN + OPAC): native login & first-login password change,
 * current loans with offline cache, renewals, history, server-paginated catalog search,
 * search history, batch availability check, and monthly borrowing goal (default 12/month).
 */
internal class LibraryFeatureController(
    private val host: CampusFeatureHost,
    private val libraryRemote: LibraryRemote,
) {
    var webVpnPassword: String? = null
    var opacPassword: String? = null
    private var pendingFirstLogin: PendingLibraryFirstLogin? = null
    private var authGeneration: Long = 0L
    private var bookRequestSeq: Long = 0L
    private val inFlightJobs = mutableSetOf<Job>()

    private fun launchTracked(block: suspend () -> Unit): Job {
        val job = host.scope.launch(start = CoroutineStart.LAZY) {
            block()
        }
        synchronized(inFlightJobs) { inFlightJobs.add(job) }
        job.invokeOnCompletion {
            synchronized(inFlightJobs) { inFlightJobs.remove(job) }
        }
        job.start()
        return job
    }

    private fun cancelInFlightJobs() {
        val snapshot = synchronized(inFlightJobs) {
            inFlightJobs.toList().also { inFlightJobs.clear() }
        }
        snapshot.forEach { it.cancel() }
    }

    private data class PendingLibraryFirstLogin(
        val challenge: LibraryFirstLoginChallenge,
        val account: String,
        val opacPassword: String,
    )

    private fun errorMessage(error: Throwable, fallback: String): String = when (error) {
        is LibraryParseException, is LibraryLoginException, is LibraryFirstLoginRequiredException -> error.message ?: fallback
        else -> error.userMessage(fallback)
    }

    private fun enrichLoginError(raw: String): String {
        val firstLoginPattern = Regex(
            """首次|第一次|初始密码|默认密码|修改密码|密码过期|密码已过期|未修改|强制修改|请修改|密码需修改|需修改密码|首次登录""",
        )
        if (!firstLoginPattern.containsMatchIn(raw)) return raw
        return "检测到可能需要先完成首次登录或修改默认密码。请先在手机浏览器中登录学校图书馆官网 WebVPN 并修改默认密码，再回到应用内登录。\n\n服务器提示：$raw"
    }

    private fun isCurrentSession(account: String, generation: Long = authGeneration): Boolean {
        val library = host.state.library
        return authGeneration == generation && library.account == account && library.sessionValid
    }

    private fun isSameAuthAccount(account: String, generation: Long): Boolean =
        authGeneration == generation && host.state.library.account == account

    fun setMonthlyBorrowGoal(goal: Int) {
        val normalized = normalizeLibraryMonthlyGoal(goal)
        host.store.saveLibraryMonthlyGoal(normalized)
        host.updateState { it.copy(library = it.library.copy(monthlyBorrowGoal = normalized)) }
        host.emitMessage("已更新每月借阅目标：$normalized 本")
    }

    fun setGoalIncludeUnreturned(include: Boolean) {
        host.store.saveLibraryGoalIncludeUnreturned(include)
        host.updateState { it.copy(library = it.library.copy(goalIncludeUnreturned = include)) }
        host.emitMessage(
            if (include) "统计口径已切换：含当前已借未还（续借不重复计）"
            else "统计口径已切换：仅统计本月新借（续借不重复计）",
        )
    }

    fun removeSearchHistory(keyword: String) {
        val next = host.state.library.searchHistory.filterNot { it == keyword }
        host.store.saveLibrarySearchHistory(next)
        host.updateState { it.copy(library = it.library.copy(searchHistory = next)) }
    }

    fun clearSearchHistory() {
        host.store.saveLibrarySearchHistory(emptyList())
        host.updateState { it.copy(library = it.library.copy(searchHistory = emptyList())) }
    }

    private fun recordSearchHistory(keyword: String) {
        val clean = keyword.trim()
        if (clean.isBlank()) return
        val next = (listOf(clean) + host.state.library.searchHistory.filterNot { it == clean }).take(10)
        host.store.saveLibrarySearchHistory(next)
        host.updateState { it.copy(library = it.library.copy(searchHistory = next)) }
    }

    fun submitLogin(account: String, webVpnPasswordInput: String, opacPasswordInput: String) {
        val loginAccount = account.trim()
        val webPwd = webVpnPasswordInput
        val opacPwd = opacPasswordInput.ifBlank { loginAccount }
        if (loginAccount.isBlank()) {
            host.updateState { it.copy(library = it.library.copy(loginError = "请输入学号")) }
            return
        }
        if (webPwd.isBlank()) {
            host.updateState { it.copy(library = it.library.copy(loginError = "请输入 WebVPN 密码")) }
            return
        }
        if (opacPwd.isBlank()) {
            host.updateState { it.copy(library = it.library.copy(loginError = "请输入图书馆密码")) }
            return
        }
        if (host.state.library.loggingIn) return
        val previousAccount = host.state.library.account
        val loginGen = ++authGeneration
        cancelInFlightJobs()
        pendingFirstLogin = null
        host.updateState {
            it.copy(
                library = it.library.copy(
                    loggingIn = true,
                    loginError = null,
                    sessionChecked = true,
                    firstLoginPasswordChangeRequired = false,
                ),
            )
        }
        launchTracked {
            try {
                val session = libraryRemote.login(loginAccount, webPwd, opacPwd)
                if (authGeneration != loginGen) return@launchTracked
                webVpnPassword = webPwd
                opacPassword = opacPwd
                val accountChanged = previousAccount.isNotBlank() && previousAccount != loginAccount
                if (accountChanged || !host.state.library.sessionValid) {
                    LibraryReminderScheduler.clear(host.appContext)
                    if (accountChanged) host.offlineCache.clearLibraryLoans()
                }
                host.updateState { state ->
                    val shouldResetData = accountChanged || state.library.loansFromCache || !state.library.sessionValid
                    state.copy(
                        library = state.library.copy(
                            account = loginAccount,
                            hasStoredCredentials = true,
                            loggingIn = false,
                            loginError = null,
                            sessionValid = true,
                            sessionChecked = true,
                            loading = emptySet(),
                            renewingLoanKey = null,
                            loans = if (shouldResetData) emptyList() else state.library.loans,
                            loansLoaded = if (shouldResetData) false else state.library.loansLoaded,
                            loansUpdatedAtMs = if (shouldResetData) null else state.library.loansUpdatedAtMs,
                            loansFromCache = if (shouldResetData) false else state.library.loansFromCache,
                            loansError = null,
                            history = if (shouldResetData) emptyList() else state.library.history,
                            historyLoaded = if (shouldResetData) false else state.library.historyLoaded,
                            historyError = null,
                            searchResults = if (accountChanged) emptyList() else state.library.searchResults,
                            searchPage = if (accountChanged) 1 else state.library.searchPage,
                            searchTotalPages = if (accountChanged) 1 else state.library.searchTotalPages,
                            searchPerformed = if (accountChanged) false else state.library.searchPerformed,
                            searchError = null,
                            selectedBookId = if (accountChanged) null else state.library.selectedBookId,
                            selectedBook = if (accountChanged) null else state.library.selectedBook,
                            bookError = null,
                            bookAvailability = if (accountChanged) emptyMap() else state.library.bookAvailability,
                            checkingAvailability = false,
                        ),
                    )
                }
                host.persistOnline()
                if (host.state.detail == DetailRoute.LibraryLogin) host.closeDetail()
                host.emitMessage("图书馆登录成功")
                launchLoansRequest(session, loginAccount, loginGen, announce = false)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (authGeneration != loginGen) return@launchTracked
                if (e is LibraryFirstLoginRequiredException) {
                    pendingFirstLogin = PendingLibraryFirstLogin(e.challenge, loginAccount, opacPwd)
                    host.updateState { state ->
                        state.copy(
                            library = state.library.copy(
                                account = loginAccount,
                                loggingIn = false,
                                loginError = null,
                                sessionChecked = true,
                                firstLoginPasswordChangeRequired = true,
                                firstLoginPasswordLength = e.challenge.passwordLength,
                            ),
                        )
                    }
                    return@launchTracked
                }
                val message = enrichLoginError(errorMessage(e, "图书馆登录失败"))
                host.updateState { state ->
                    state.copy(
                        library = state.library.copy(
                            loggingIn = false,
                            loginError = message,
                            sessionChecked = true,
                        ),
                    )
                }
                host.emitMessage(message)
            }
        }
    }

    fun clearLoginError() {
        if (host.state.library.loginError != null) {
            host.updateState { it.copy(library = it.library.copy(loginError = null)) }
        }
    }

    fun cancelFirstLoginPasswordChange() {
        pendingFirstLogin = null
        host.updateState {
            it.copy(
                library = it.library.copy(
                    firstLoginPasswordChangeRequired = false,
                    loginError = null,
                ),
            )
        }
    }

    fun submitPasswordChange(oldPassword: String, newPassword: String, confirmPassword: String) {
        val pending = pendingFirstLogin
        if (pending == null) {
            host.updateState {
                it.copy(
                    library = it.library.copy(
                        firstLoginPasswordChangeRequired = false,
                        loginError = "首次登录信息已失效，请返回重新登录",
                    ),
                )
            }
            return
        }
        val minLength = pending.challenge.passwordLength.coerceAtLeast(6)
        val validation = when {
            oldPassword.isBlank() -> "请输入原密码"
            newPassword.isBlank() -> "请输入新密码"
            confirmPassword.isBlank() -> "请再次输入新密码"
            newPassword != confirmPassword -> "两次输入的新密码不一致"
            newPassword == oldPassword -> "新密码不能与原密码相同"
            newPassword.length < minLength -> "新密码长度至少为 $minLength 位"
            Regex("""[\u4e00-\u9fa5]""").containsMatchIn(newPassword) -> "新密码不能包含中文"
            else -> null
        }
        if (validation != null) {
            host.updateState { it.copy(library = it.library.copy(loginError = validation)) }
            return
        }
        if (host.state.library.loggingIn) return
        val previousAccount = host.state.library.account
        val changeGen = ++authGeneration
        cancelInFlightJobs()
        host.updateState {
            it.copy(library = it.library.copy(loggingIn = true, loginError = null, sessionChecked = true))
        }
        launchTracked {
            var passwordChanged = false
            try {
                libraryRemote.changeFirstLoginPassword(pending.challenge, oldPassword, newPassword)
                passwordChanged = true
                val session = libraryRemote.login(pending.account, newPassword, pending.opacPassword)
                if (authGeneration != changeGen) return@launchTracked
                pendingFirstLogin = null
                webVpnPassword = newPassword
                opacPassword = pending.opacPassword
                val accountChanged = previousAccount.isNotBlank() && previousAccount != pending.account
                LibraryReminderScheduler.clear(host.appContext)
                if (accountChanged) host.offlineCache.clearLibraryLoans()
                host.updateState { state ->
                    state.copy(
                        library = state.library.copy(
                            account = pending.account,
                            hasStoredCredentials = true,
                            loggingIn = false,
                            loginError = null,
                            firstLoginPasswordChangeRequired = false,
                            sessionValid = true,
                            sessionChecked = true,
                            loading = emptySet(),
                            renewingLoanKey = null,
                            loans = emptyList(),
                            loansLoaded = false,
                            loansUpdatedAtMs = null,
                            loansFromCache = false,
                            loansError = null,
                            history = emptyList(),
                            historyLoaded = false,
                            historyError = null,
                            searchResults = if (accountChanged) emptyList() else state.library.searchResults,
                            searchPerformed = if (accountChanged) false else state.library.searchPerformed,
                            selectedBookId = if (accountChanged) null else state.library.selectedBookId,
                            selectedBook = if (accountChanged) null else state.library.selectedBook,
                            bookAvailability = if (accountChanged) emptyMap() else state.library.bookAvailability,
                            checkingAvailability = false,
                        ),
                    )
                }
                host.persistOnline()
                if (host.state.detail == DetailRoute.LibraryLogin) host.closeDetail()
                host.emitMessage("WebVPN 密码修改成功，已登录图书馆")
                launchLoansRequest(session, pending.account, changeGen, announce = false)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (authGeneration != changeGen) return@launchTracked
                if (passwordChanged) {
                    pendingFirstLogin = null
                    webVpnPassword = newPassword
                    opacPassword = pending.opacPassword
                    LibraryReminderScheduler.clear(host.appContext)
                    host.offlineCache.clearLibraryLoans()
                    val message = "WebVPN 新密码已修改并保存，但图书馆登录/借阅同步未完成：${errorMessage(e, "请检查图书馆密码后重新登录")}"
                    host.updateState { state ->
                        state.copy(
                            library = state.library.copy(
                                account = pending.account,
                                hasStoredCredentials = true,
                                loggingIn = false,
                                firstLoginPasswordChangeRequired = false,
                                sessionValid = false,
                                loans = emptyList(),
                                loansLoaded = false,
                                loansFromCache = false,
                                history = emptyList(),
                                historyLoaded = false,
                                loginError = message,
                                sessionChecked = true,
                            ),
                        )
                    }
                    host.persistOnline()
                    host.emitMessage(message)
                } else {
                    val message = enrichLoginError(errorMessage(e, "修改密码失败"))
                    host.updateState { state ->
                        state.copy(
                            library = state.library.copy(
                                loggingIn = false,
                                loginError = message,
                                sessionChecked = true,
                                firstLoginPasswordChangeRequired = true,
                            ),
                        )
                    }
                    host.emitMessage(message)
                }
            }
        }
    }

    private suspend fun ensureSession(expectedGeneration: Long, expectedAccount: String): LibraryWebSession {
        val current = host.state.library
        if (authGeneration != expectedGeneration || current.account != expectedAccount || !current.hasSavedSession) {
            throw CancellationException("Library session changed")
        }
        if (current.sessionValid) return LibraryWebSession()
        val account = current.account
        val webPwd = webVpnPassword
        val opacPwd = opacPassword
        if (account.isBlank() || webPwd.isNullOrBlank() || opacPwd.isNullOrBlank()) {
            throw LibraryAuthRequiredException("请先登录图书馆")
        }
        val session = libraryRemote.login(account, webPwd, opacPwd)
        val latest = host.state.library
        if (authGeneration != expectedGeneration || latest.account != expectedAccount || !latest.hasSavedSession) {
            throw CancellationException("Library session logged out during silent login")
        }
        host.updateState { state ->
            if (authGeneration != expectedGeneration || state.library.account != expectedAccount || !state.library.hasSavedSession) {
                state
            } else {
                state.copy(library = state.library.copy(sessionValid = true, sessionChecked = true, loginError = null))
            }
        }
        return session
    }

    fun logout() {
        authGeneration++
        cancelInFlightJobs()
        libraryRemote.clearSession()
        pendingFirstLogin = null
        webVpnPassword = null
        opacPassword = null
        LibraryReminderScheduler.clear(host.appContext)
        host.offlineCache.clearLibraryLoans()
        host.store.clearLibrarySession()
        val keptGoal = host.state.library.monthlyBorrowGoal
        val keptIncludeUnreturned = host.state.library.goalIncludeUnreturned
        val keptHistory = host.state.library.searchHistory
        host.updateState {
            it.copy(
                library = LibraryUiState(
                    monthlyBorrowGoal = keptGoal,
                    goalIncludeUnreturned = keptIncludeUnreturned,
                    searchHistory = keptHistory,
                ),
            )
        }
        host.persistOnline()
        host.emitMessage("已退出图书馆登录")
    }

    private fun markLoginRequired(announce: Boolean, errorMessage: String? = null) {
        LibraryReminderScheduler.clear(host.appContext)
        host.offlineCache.clearLibraryLoans()
        host.updateState { state ->
            state.copy(
                library = state.library.copy(
                    sessionValid = false,
                    sessionChecked = true,
                    loggingIn = false,
                    firstLoginPasswordChangeRequired = false,
                    loading = emptySet(),
                    renewingLoanKey = null,
                    loans = emptyList(),
                    loansLoaded = false,
                    loansUpdatedAtMs = null,
                    loansFromCache = false,
                    loansError = errorMessage,
                    history = emptyList(),
                    historyLoaded = false,
                    historyError = null,
                    searchResults = emptyList(),
                    searchPage = 1,
                    searchTotalPages = 1,
                    searchPerformed = false,
                    searchError = null,
                    selectedBookId = null,
                    selectedBook = null,
                    bookError = null,
                    bookAvailability = emptyMap(),
                    checkingAvailability = false,
                ),
            )
        }
        if (announce) host.emitMessage(errorMessage ?: "图书馆登录已失效，请重新登录")
    }

    private fun expireSession(announce: Boolean) = markLoginRequired(announce)

    private fun applyLoans(loans: List<LibraryLoan>, account: String) {
        val now = System.currentTimeMillis()
        host.updateState { state ->
            val refreshedHistory = if (state.library.history.isNotEmpty()) {
                normalizeLibraryHistory(state.library.history, loans)
            } else {
                state.library.history
            }
            state.copy(
                library = state.library.copy(
                    loading = state.library.loading - "loans",
                    loans = loans,
                    loansLoaded = true,
                    loansError = null,
                    loansUpdatedAtMs = now,
                    loansFromCache = false,
                    history = refreshedHistory,
                    sessionValid = true,
                    sessionChecked = true,
                ),
            )
        }
        host.offlineCache.saveLibraryLoans(account, loans, now)
        runCatching { LibraryReminderScheduler.saveCachedLoans(host.appContext, loans, account) }
    }

    fun loadLoans(force: Boolean = false, announce: Boolean = true) {
        val current = host.state.library
        if ("loans" in current.loading) return
        if (!current.hasSavedSession) {
            host.updateState { it.copy(library = it.library.copy(sessionChecked = true, sessionValid = false)) }
            if (announce) host.emitMessage("请先登录图书馆")
            return
        }
        if (!force && current.loansLoaded && current.sessionValid) return
        val requestAccount = current.account
        val requestGen = authGeneration
        host.updateState { it.copy(library = it.library.copy(loading = it.library.loading + "loans", loansError = null)) }
        launchTracked {
            try {
                val session = ensureSession(requestGen, requestAccount)
                if (!isCurrentSession(requestAccount, requestGen)) return@launchTracked
                launchLoansRequest(session, requestAccount, requestGen, announce, alreadyMarkedLoading = true)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isSameAuthAccount(requestAccount, requestGen)) return@launchTracked
                if (e is LibraryFirstLoginRequiredException) {
                    pendingFirstLogin = PendingLibraryFirstLogin(
                        challenge = e.challenge,
                        account = requestAccount,
                        opacPassword = opacPassword.orEmpty(),
                    )
                    markLoginRequired(announce = false)
                    host.updateState { state ->
                        state.copy(
                            library = state.library.copy(
                                firstLoginPasswordChangeRequired = true,
                                firstLoginPasswordLength = e.challenge.passwordLength,
                                loginError = null,
                            ),
                        )
                    }
                    if (announce) host.emitMessage(e.message ?: "首次登录，请先修改 WebVPN 默认密码")
                    return@launchTracked
                }
                if (e is LibraryAuthRequiredException || e is LibraryLoginException) {
                    val message = if (e is LibraryLoginException) {
                        enrichLoginError(e.message ?: "图书馆登录失败")
                    } else {
                        null
                    }
                    markLoginRequired(
                        announce = announce || e is LibraryLoginException,
                        errorMessage = message,
                    )
                } else {
                    host.updateState { state ->
                        state.copy(
                            library = state.library.copy(
                                loading = state.library.loading - "loans",
                                loansError = errorMessage(e, "借阅信息加载失败"),
                                sessionChecked = true,
                            ),
                        )
                    }
                    if (announce) host.emitMessage(errorMessage(e, "借阅信息加载失败"))
                }
            }
        }
    }

    private fun launchLoansRequest(
        session: LibraryWebSession,
        requestAccount: String,
        requestGen: Long,
        announce: Boolean,
        alreadyMarkedLoading: Boolean = false,
    ) {
        if (!alreadyMarkedLoading) {
            host.updateState {
                it.copy(library = it.library.copy(loading = it.library.loading + "loans", loansError = null))
            }
        }
        launchTracked {
            try {
                val loans = libraryRemote.loans(session)
                if (!isCurrentSession(requestAccount, requestGen)) return@launchTracked
                applyLoans(loans, requestAccount)
                if (announce) host.emitMessage("借阅信息已更新")
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isSameAuthAccount(requestAccount, requestGen)) return@launchTracked
                if (e is LibraryAuthRequiredException) {
                    expireSession(announce)
                } else {
                    host.updateState { state ->
                        state.copy(
                            library = state.library.copy(
                                loading = state.library.loading - "loans",
                                loansError = errorMessage(e, "借阅信息加载失败"),
                                sessionChecked = true,
                            ),
                        )
                    }
                    if (announce) host.emitMessage(errorMessage(e, "借阅信息加载失败"))
                }
            }
        }
    }

    fun loadHistory(force: Boolean = false, announce: Boolean = false) {
        val current = host.state.library
        val requestAccount = current.account
        val requestGen = authGeneration
        if ("history" in current.loading) return
        val session = current.session
        if (session == null || !current.sessionValid) {
            host.updateState { it.copy(library = it.library.copy(historyError = "请先登录图书馆")) }
            return
        }
        if (!force && current.historyLoaded) return
        host.updateState { it.copy(library = it.library.copy(loading = it.library.loading + "history", historyError = null)) }
        launchTracked {
            try {
                val rawHistory = libraryRemote.history(session)
                if (!isCurrentSession(requestAccount, requestGen)) return@launchTracked
                val knownLoans = host.state.library.loans
                val activeLoans = if (host.state.library.loansLoaded) {
                    knownLoans
                } else {
                    runCatching { libraryRemote.loans(session) }.getOrDefault(knownLoans)
                }
                val history = normalizeLibraryHistory(rawHistory, activeLoans)
                if (!isCurrentSession(requestAccount, requestGen)) return@launchTracked
                host.updateState { state ->
                    state.copy(
                        library = state.library.copy(
                            loading = state.library.loading - "history",
                            history = history,
                            historyLoaded = true,
                            historyError = null,
                        ),
                    )
                }
                host.offlineCache.saveLibraryHistory(requestAccount, history)
                if (announce) host.emitMessage("借阅历史已更新")
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isCurrentSession(requestAccount, requestGen)) return@launchTracked
                if (e is LibraryAuthRequiredException) {
                    expireSession(announce = true)
                } else {
                    host.updateState { state ->
                        state.copy(
                            library = state.library.copy(
                                loading = state.library.loading - "history",
                                historyError = errorMessage(e, "借阅历史加载失败"),
                            ),
                        )
                    }
                }
            }
        }
    }

    fun renewLoan(loan: LibraryLoan) {
        val current = host.state.library
        val requestAccount = current.account
        val requestGen = authGeneration
        if (current.renewingLoanKey != null) return
        if (!loan.renewable || loan.checkboxName.isNullOrBlank()) {
            host.emitMessage("该图书当前不可续借")
            return
        }
        val session = current.session
        if (session == null || !current.sessionValid) {
            host.emitMessage("请先登录图书馆")
            return
        }
        host.updateState {
            it.copy(library = it.library.copy(renewingLoanKey = loan.key, loansError = null))
        }
        launchTracked {
            try {
                val alert = libraryRemote.renew(session, loan)
                if (!isCurrentSession(requestAccount, requestGen)) return@launchTracked
                var refreshed: List<LibraryLoan>? = null
                var refreshError: String? = null
                try {
                    refreshed = libraryRemote.loans(session)
                } catch (e: Throwable) {
                    if (e is CancellationException) throw e
                    if (e is LibraryAuthRequiredException) throw e
                    refreshError = errorMessage(e, "续借后刷新借阅信息失败")
                }
                if (!isCurrentSession(requestAccount, requestGen)) return@launchTracked
                val beforeLoan = current.loans.firstOrNull { it.key == loan.key }
                val afterLoan = refreshed?.firstOrNull { it.key == loan.key }
                val changed = afterLoan != null && beforeLoan != null && (
                    afterLoan.dueDate != beforeLoan.dueDate ||
                        afterLoan.renewCount != beforeLoan.renewCount
                    )
                if (refreshed != null) applyLoans(refreshed, requestAccount)
                host.updateState { state ->
                    state.copy(
                        library = state.library.copy(
                            renewingLoanKey = null,
                            loansError = refreshError ?: state.library.loansError,
                        ),
                    )
                }
                val message = when {
                    changed && afterLoan.dueDate.isNotBlank() ->
                        alert.ifBlank { "续借成功，应还日期已更新为 ${afterLoan.dueDate}" }
                    alert.isNotBlank() -> alert
                    changed -> "续借成功"
                    refreshError != null -> "已提交续借请求，但刷新借阅信息失败：$refreshError"
                    else -> "续借请求已提交，请以刷新后的借阅信息为准"
                }
                host.emitMessage(message)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isCurrentSession(requestAccount, requestGen)) return@launchTracked
                host.updateState { it.copy(library = it.library.copy(renewingLoanKey = null)) }
                if (e is LibraryAuthRequiredException) {
                    expireSession(announce = true)
                } else {
                    host.emitMessage("续借失败：${errorMessage(e, "请稍后重试")}")
                }
            }
        }
    }

    fun searchBooks(query: String) {
        val keyword = query.trim()
        host.updateState { it.copy(library = it.library.copy(searchQuery = keyword)) }
        if (keyword.isBlank()) {
            host.updateState {
                it.copy(
                    library = it.library.copy(
                        searchError = "请输入书名、作者或其他关键词",
                        searchResults = emptyList(),
                        searchPage = 1,
                        searchTotalPages = 1,
                        searchPerformed = false,
                    ),
                )
            }
            return
        }
        val current = host.state.library
        val requestAccount = current.account
        val requestGen = authGeneration
        if ("search" in current.loading) return
        val session = current.session
        if (session == null || !current.sessionValid) {
            host.updateState {
                it.copy(library = it.library.copy(searchError = "请先登录图书馆", searchPerformed = false))
            }
            return
        }
        recordSearchHistory(keyword)
        host.updateState {
            it.copy(
                library = it.library.copy(
                    loading = it.library.loading + "search",
                    searchError = null,
                    searchPage = 1,
                    searchTotalPages = 1,
                ),
            )
        }
        launchTracked {
            try {
                val pageResult = libraryRemote.searchPage(session, keyword, 1)
                if (!isCurrentSession(requestAccount, requestGen)) return@launchTracked
                host.updateState { state ->
                    state.copy(
                        library = state.library.copy(
                            loading = state.library.loading - "search",
                            searchQuery = keyword,
                            searchResults = pageResult.items,
                            searchPage = pageResult.page,
                            searchTotalPages = pageResult.totalPages,
                            searchPerformed = true,
                            searchError = null,
                        ),
                    )
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isCurrentSession(requestAccount, requestGen)) return@launchTracked
                if (e is LibraryAuthRequiredException) {
                    expireSession(announce = true)
                } else {
                    host.updateState { state ->
                        state.copy(
                            library = state.library.copy(
                                loading = state.library.loading - "search",
                                searchPerformed = true,
                                searchResults = emptyList(),
                                searchPage = 1,
                                searchTotalPages = 1,
                                searchError = errorMessage(e, "馆藏检索失败"),
                            ),
                        )
                    }
                }
            }
        }
    }

    fun loadSearchPage(page: Int) {
        val current = host.state.library
        val keyword = current.searchQuery.trim()
        if (keyword.isBlank() || "search" in current.loading) return
        val targetPage = page.coerceIn(1, current.searchTotalPages.coerceAtLeast(1))
        if (targetPage == current.searchPage && current.searchPerformed && current.searchError == null) return
        val requestAccount = current.account
        val requestGen = authGeneration
        val session = current.session
        if (session == null || !current.sessionValid) {
            host.updateState {
                it.copy(library = it.library.copy(searchError = "请先登录图书馆", searchPerformed = false))
            }
            return
        }
        host.updateState { it.copy(library = it.library.copy(loading = it.library.loading + "search", searchError = null)) }
        launchTracked {
            try {
                val pageResult = libraryRemote.searchPage(session, keyword, targetPage)
                if (!isCurrentSession(requestAccount, requestGen)) return@launchTracked
                if (host.state.library.searchQuery.trim() != keyword) return@launchTracked
                host.updateState { state ->
                    state.copy(
                        library = state.library.copy(
                            loading = state.library.loading - "search",
                            searchResults = pageResult.items,
                            searchPage = pageResult.page,
                            searchTotalPages = pageResult.totalPages,
                            searchPerformed = true,
                            searchError = null,
                        ),
                    )
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isCurrentSession(requestAccount, requestGen)) return@launchTracked
                if (e is LibraryAuthRequiredException) {
                    expireSession(announce = true)
                } else {
                    host.updateState { state ->
                        state.copy(
                            library = state.library.copy(
                                loading = state.library.loading - "search",
                                searchError = errorMessage(e, "加载第${targetPage}页失败"),
                            ),
                        )
                    }
                }
            }
        }
    }

    /** Checks on-shelf holding availability for all books on the current search page in parallel. */
    fun checkCurrentPageAvailability() {
        val current = host.state.library
        if (current.checkingAvailability || current.searchResults.isEmpty()) return
        val session = current.session ?: return
        if (!current.sessionValid) return
        val requestAccount = current.account
        val requestGen = authGeneration
        val pendingIds = current.searchResults.map { it.id }.filter { it !in current.bookAvailability }
        if (pendingIds.isEmpty()) return
        host.updateState { it.copy(library = it.library.copy(checkingAvailability = true)) }
        launchTracked {
            val authExpired = AtomicBoolean(false)
            val failedCount = AtomicInteger(0)
            try {
                val results = coroutineScope {
                    pendingIds.map { id ->
                        async {
                            try {
                                val detail = libraryRemote.book(session, id)
                                id to (detail.availableCount to detail.holdings.size)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: LibraryAuthRequiredException) {
                                authExpired.set(true)
                                null
                            } catch (_: Throwable) {
                                failedCount.incrementAndGet()
                                null
                            }
                        }
                    }.awaitAll().filterNotNull().toMap()
                }
                if (!isCurrentSession(requestAccount, requestGen)) return@launchTracked
                if (authExpired.get()) {
                    expireSession(announce = true)
                    return@launchTracked
                }
                host.updateState { state ->
                    state.copy(
                        library = state.library.copy(
                            bookAvailability = state.library.bookAvailability + results,
                            checkingAvailability = false,
                        ),
                    )
                }
                val failed = failedCount.get()
                if (failed > 0) {
                    host.emitMessage(
                        if (results.isEmpty()) "在馆状态查询失败，请重试"
                        else "已查询 ${results.size} 本在馆状态，另有 $failed 本查询失败，可点击重试",
                    )
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isCurrentSession(requestAccount, requestGen)) return@launchTracked
                if (e is LibraryAuthRequiredException) {
                    expireSession(announce = true)
                } else {
                    host.updateState { it.copy(library = it.library.copy(checkingAvailability = false)) }
                    host.emitMessage(errorMessage(e, "在馆状态查询失败"))
                }
            }
        }
    }

    fun loadBook(id: String) {
        val cleanId = id.trim()
        if (cleanId.isBlank()) return
        val current = host.state.library
        val requestAccount = current.account
        val requestGen = authGeneration
        val requestSeq = ++bookRequestSeq
        val session = current.session
        host.updateState {
            it.copy(
                library = it.library.copy(
                    selectedBookId = cleanId,
                    selectedBook = if (it.library.selectedBookId == cleanId) it.library.selectedBook else null,
                    bookError = null,
                ),
            )
        }
        if (session == null || !current.sessionValid) {
            host.updateState { it.copy(library = it.library.copy(bookError = "请先登录图书馆")) }
            return
        }
        host.updateState { it.copy(library = it.library.copy(loading = it.library.loading + "book", bookError = null)) }
        launchTracked {
            try {
                val detail = libraryRemote.book(session, cleanId)
                if (!isCurrentSession(requestAccount, requestGen)) return@launchTracked
                if (bookRequestSeq != requestSeq || host.state.library.selectedBookId != cleanId) return@launchTracked
                host.updateState { state ->
                    state.copy(
                        library = state.library.copy(
                            loading = state.library.loading - "book",
                            selectedBook = detail,
                            bookError = null,
                            bookAvailability = state.library.bookAvailability + (cleanId to (detail.availableCount to detail.holdings.size)),
                        ),
                    )
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isCurrentSession(requestAccount, requestGen)) return@launchTracked
                if (e is LibraryAuthRequiredException) {
                    expireSession(announce = true)
                } else if (bookRequestSeq == requestSeq && host.state.library.selectedBookId == cleanId) {
                    host.updateState { state ->
                        state.copy(
                            library = state.library.copy(
                                loading = state.library.loading - "book",
                                bookError = errorMessage(e, "图书详情加载失败"),
                            ),
                        )
                    }
                }
            }
        }
    }
}
