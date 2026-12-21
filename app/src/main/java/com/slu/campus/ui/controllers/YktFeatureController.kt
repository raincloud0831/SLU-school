package com.slu.campus.ui.controllers

import com.slu.campus.domain.formatCentsYuan
import com.slu.campus.online.OnlineException
import com.slu.campus.online.YktDefaults
import com.slu.campus.online.YktPayChannel
import com.slu.campus.online.YktProtocol
import com.slu.campus.online.YktRemote
import com.slu.campus.online.YktTrade
import com.slu.campus.online.userMessage
import com.slu.campus.ui.YktUiState
import com.slu.campus.widget.CampusWidgets
import com.slu.campus.widget.ReminderScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Domain controller for 智慧校园一卡通 (`ykt.slu.edu.cn`): authentication, balance,
 * recharge order creation/confirmation, trade history, and offline balance/trade snapshots.
 */
internal class YktFeatureController(
    private val host: CampusFeatureHost,
    private val yktRemote: YktRemote,
) {
    private fun Throwable.isYktSessionExpired(): Boolean =
        this is OnlineException && sessionExpired

    fun clearAuthError() {
        host.updateYkt { it.copy(authError = null, sessionExpired = false) }
    }

    private fun expireSession() {
        val old = host.state.ykt
        val account = old.lastAccount.ifBlank { old.session?.workNo.orEmpty() }
        host.updateState {
            it.copy(
                ykt = YktUiState(
                    lastAccount = account,
                    sessionExpired = true,
                    authError = "一卡通登录已失效，请重新登录",
                ),
            )
        }
        runCatching { ReminderScheduler.resetLowBalanceDay(host.appContext) }
        host.offlineCache.clearYktBalance()
        host.offlineCache.clearYktTrades()
        CampusWidgets.refreshAll(host.appContext)
        host.persistOnline()
    }

    /** Logs in with the school's 智慧校园一卡通 account. The password is never persisted. */
    fun submitLogin(accountInput: String, password: String) {
        val account = accountInput.trim()
        if (account.isEmpty()) {
            host.updateYkt { it.copy(authError = "请输入学号 / 工号") }
            return
        }
        if (password.isBlank()) {
            host.updateYkt { it.copy(authError = "请输入一卡通登录密码") }
            return
        }
        if ("auth" in host.state.ykt.loading) return
        host.updateYkt {
            it.copy(
                loading = it.loading + "auth",
                authError = null,
                error = null,
                notice = null,
                sessionExpired = false,
            )
        }
        host.scope.launch {
            try {
                val session = yktRemote.login(YktDefaults.SCHOOL_NO, account, password)
                host.updateState { state ->
                    state.copy(
                        ykt = YktUiState(
                            session = session,
                            lastAccount = session.workNo.ifBlank { account },
                        ),
                    )
                }
                host.persistOnline()
                host.emitMessage("一卡通登录成功")
                refreshBalance(announce = false)
                loadChannels()
                loadTrades()
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                host.updateYkt {
                    it.copy(
                        loading = it.loading - "auth",
                        authError = e.userMessage("登录失败，请检查学号和密码"),
                    )
                }
            }
        }
    }

    fun logout() {
        val old = host.state.ykt
        val account = old.lastAccount.ifBlank { old.session?.workNo.orEmpty() }
        host.updateState { it.copy(ykt = YktUiState(lastAccount = account)) }
        runCatching { ReminderScheduler.resetLowBalanceDay(host.appContext) }
        host.offlineCache.clearYktBalance()
        host.offlineCache.clearYktTrades()
        CampusWidgets.refreshAll(host.appContext)
        host.persistOnline()
        host.emitMessage("已退出一卡通登录")
    }

    /**
     * Re-reads the real wallet balances. Never edits balances locally.
     * When a pending payment is visible, a higher 大钱包 balance confirms arrival
     * and closes the payment WebView / waiting banner.
     */
    fun refreshBalance(announce: Boolean = false, afterPayment: Boolean = false) {
        val state = host.state
        val session = state.ykt.session ?: return
        if ("balance" in state.ykt.loading) return
        val previousWallet = state.ykt.balance?.wallet0Cents
        val wasFromCache = state.ykt.balanceFromCache
        host.updateYkt { it.copy(loading = it.loading + "balance", balanceError = null) }
        host.scope.launch {
            try {
                val balance = yktRemote.balance(session)
                if (host.state.ykt.session?.token != session.token) return@launch
                val newWallet = balance?.wallet0Cents
                val increased = !wasFromCache && previousWallet != null && newWallet != null && newWallet > previousWallet
                val now = System.currentTimeMillis()
                host.updateYkt {
                    it.copy(
                        loading = it.loading - "balance",
                        balance = balance ?: it.balance,
                        balanceLoaded = true,
                        balanceError = if (balance == null) "暂未获取到一卡通余额数据" else null,
                        balanceUpdatedAtMs = if (balance != null) now else it.balanceUpdatedAtMs,
                        balanceFromCache = if (balance != null) false else it.balanceFromCache,
                        awaitingPayment = if (increased) false else it.awaitingPayment,
                        paymentUrl = if (increased) null else it.paymentUrl,
                        paymentChannelName = if (increased) null else it.paymentChannelName,
                        notice = when {
                            increased -> "充值已到账，大钱包余额 ${newWallet?.let(::formatCentsYuan)}"
                            afterPayment -> "已重新查询余额；若刚完成支付，到账可能有短暂延迟，请稍后刷新"
                            else -> it.notice
                        },
                        error = if (increased) null else it.error,
                    )
                }
                if (balance != null) {
                    host.offlineCache.saveYktBalance(session.workNo, balance, now)
                    CampusWidgets.refreshAll(host.appContext)
                }
                host.maybeNotifyYktLowBalance((host.state.ykt.balance ?: balance)?.wallet0Cents)
                if (increased) loadTrades(force = true)
                if (increased) {
                    host.emitMessage("充值已到账，大钱包余额 ${newWallet?.let(::formatCentsYuan)}")
                } else if (announce) {
                    host.emitMessage(
                        when {
                            balance == null -> "暂未获取到一卡通余额"
                            afterPayment -> "已刷新余额，暂未看到余额变化"
                            else -> "一卡通余额已更新"
                        },
                    )
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (host.state.ykt.session?.token != session.token) return@launch
                if (e.isYktSessionExpired()) {
                    expireSession()
                    host.emitMessage("一卡通登录已失效，请重新登录")
                } else {
                    host.updateYkt {
                        it.copy(
                            loading = it.loading - "balance",
                            balanceLoaded = true,
                            balanceError = e.userMessage("一卡通余额查询失败"),
                        )
                    }
                    if (announce) host.emitMessage(e.userMessage("一卡通余额查询失败"))
                }
            }
        }
    }

    fun loadChannels(force: Boolean = false) {
        val state = host.state
        val session = state.ykt.session ?: return
        val y = state.ykt
        if ("channels" in y.loading) return
        if (y.channelsLoaded && !force) return
        host.updateYkt { it.copy(loading = it.loading + "channels", channelsError = null) }
        host.scope.launch {
            try {
                val channels = yktRemote.payChannels(session)
                if (host.state.ykt.session?.token != session.token) return@launch
                host.updateYkt {
                    val selected = it.selectedChannelName
                        ?.takeIf { name -> channels.any { channel -> channel.channelName == name } }
                        ?: channels.firstOrNull()?.channelName
                    it.copy(
                        loading = it.loading - "channels",
                        channels = channels,
                        channelsLoaded = true,
                        channelsError = if (channels.isEmpty()) "学校暂未配置可用的一卡通充值方式" else null,
                        selectedChannelName = selected,
                        error = null,
                    )
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (host.state.ykt.session?.token != session.token) return@launch
                if (e.isYktSessionExpired()) {
                    expireSession()
                    host.emitMessage("一卡通登录已失效，请重新登录")
                } else {
                    host.updateYkt {
                        it.copy(
                            loading = it.loading - "channels",
                            channelsLoaded = true,
                            channelsError = e.userMessage("读取一卡通充值方式失败"),
                        )
                    }
                }
            }
        }
    }

    fun selectAmount(raw: String) {
        host.updateYkt { y ->
            if (y.busy || y.awaitingPayment) y
            else y.copy(amountInput = YktProtocol.filterAmountInput(raw), error = null, notice = null)
        }
    }

    fun selectChannel(channel: YktPayChannel) {
        host.updateYkt { y ->
            if (y.busy || y.awaitingPayment || y.channels.none { it.channelName == channel.channelName }) y
            else y.copy(selectedChannelName = channel.channelName, error = null, notice = null)
        }
    }

    fun submitRecharge() {
        val state = host.state
        val session = state.ykt.session ?: return
        val y = state.ykt
        if (y.busy || y.awaitingPayment || y.paymentUrl != null) return
        val channel = y.selectedChannel
        if (channel == null) {
            host.updateYkt { it.copy(error = "请选择充值方式") }
            return
        }
        val cents = y.amountCents
        if (cents == null) {
            host.updateYkt { it.copy(error = "请输入正确的充值金额，最多两位小数") }
            return
        }
        host.updateYkt { it.copy(placing = true, error = null, notice = "正在创建充值订单…") }
        host.scope.launch {
            try {
                val url = yktRemote.createRecharge(session, channel, cents)
                if (host.state.ykt.session?.token != session.token) return@launch
                host.updateYkt {
                    it.copy(
                        placing = false,
                        awaitingPayment = false,
                        paymentUrl = url,
                        paymentChannelName = channel.channelName,
                        notice = "已创建充值订单，请在支付页面完成支付",
                        error = null,
                    )
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (host.state.ykt.session?.token != session.token) return@launch
                if (e.isYktSessionExpired()) {
                    expireSession()
                    host.emitMessage("一卡通登录已失效，请重新登录")
                } else {
                    host.updateYkt {
                        it.copy(
                            placing = false,
                            error = e.userMessage("创建一卡通充值订单失败"),
                            notice = null,
                        )
                    }
                }
            }
        }
    }

    fun dismissPayment() {
        val y = host.state.ykt
        if (y.paymentUrl == null) return
        host.updateYkt {
            it.copy(
                paymentUrl = null,
                awaitingPayment = true,
                notice = "支付完成后请点击「我已完成支付，刷新余额」确认到账",
            )
        }
    }

    fun markPaymentHandedOff(notice: String) {
        host.updateYkt { y ->
            if (y.paymentUrl == null) y
            else y.copy(
                paymentUrl = null,
                awaitingPayment = true,
                notice = notice,
                error = null,
            )
        }
    }

    fun dismissAwaitingPayment() {
        host.updateYkt { y ->
            if (y.paymentUrl != null) y
            else y.copy(awaitingPayment = false, paymentChannelName = null, notice = null, error = null)
        }
    }

    fun refreshAfterPayment() {
        refreshBalance(announce = true, afterPayment = true)
    }

    fun onAppResumed() {
        val y = host.state.ykt
        if (y.isLoggedIn && (y.awaitingPayment || y.paymentUrl != null) && "balance" !in y.loading) {
            refreshBalance(announce = false, afterPayment = false)
        }
    }

    /** Loads `/api/user/tradeinfolist` for the chosen window and persists an offline snapshot for SpendingStats. */
    fun loadTrades(force: Boolean = false) {
        val state = host.state
        val session = state.ykt.session ?: return
        val y = state.ykt
        if ("trades" in y.loading) return
        if (!force && y.tradesLoaded && !y.tradesFromCache) return
        val days = y.tradesDays
        host.updateYkt { it.copy(loading = it.loading + "trades", tradesError = null, tradesLoaded = false) }
        host.scope.launch {
            try {
                val all = mutableListOf<YktTrade>()
                var total = 0
                var page = 1
                while (page <= 3) {
                    val result = yktRemote.tradeList(session, days, page, 100)
                    all += result.items
                    total = maxOf(total, result.total, all.size)
                    if (result.items.isEmpty() || all.size >= total || result.items.size < 100) break
                    page++
                }
                if (host.state.ykt.session?.token != session.token) return@launch
                val now = System.currentTimeMillis()
                host.updateYkt {
                    it.copy(
                        loading = it.loading - "trades",
                        trades = all,
                        tradesTotal = total,
                        tradesLoaded = true,
                        tradesError = null,
                        tradesUpdatedAtMs = now,
                        tradesFromCache = false,
                    )
                }
                if (all.isNotEmpty()) {
                    host.offlineCache.saveYktTrades(session.workNo, days, total, all, now)
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (host.state.ykt.session?.token != session.token) return@launch
                if (e.isYktSessionExpired()) {
                    expireSession()
                    host.emitMessage("一卡通登录已失效，请重新登录")
                } else {
                    host.updateYkt {
                        it.copy(
                            loading = it.loading - "trades",
                            tradesLoaded = true,
                            tradesError = e.userMessage("查询一卡通账单失败"),
                        )
                    }
                }
            }
        }
    }

    fun selectTradeDays(days: Int) {
        val normalized = days.takeIf { it in listOf(7, 30, 90, 180) } ?: 30
        val y = host.state.ykt
        if ("trades" in y.loading) return
        if (y.tradesDays == normalized && y.tradesLoaded && !y.tradesFromCache && y.tradesError == null) return
        host.updateYkt {
            it.copy(
                tradesDays = normalized,
                trades = if (it.tradesFromCache) it.trades else emptyList(),
                tradesTotal = if (it.tradesFromCache) it.tradesTotal else 0,
                tradesLoaded = false,
                tradesError = null,
            )
        }
        loadTrades(force = true)
    }
}
