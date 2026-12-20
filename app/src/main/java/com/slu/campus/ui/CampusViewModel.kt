package com.slu.campus.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.slu.campus.data.MainTab
import com.slu.campus.data.AppearanceConfig
import com.slu.campus.data.ThemeMode
import com.slu.campus.data.ReminderPlanner
import com.slu.campus.data.ReminderSettings
import com.slu.campus.domain.formatMoney
import com.slu.campus.domain.formatCentsYuan
import com.slu.campus.domain.normalizeLibraryHistory
import com.slu.campus.online.LifeCategory
import com.slu.campus.online.LibraryApi
import com.slu.campus.online.LibraryAuthRequiredException
import com.slu.campus.online.LibraryBookDetail
import com.slu.campus.online.LibraryBookResult
import com.slu.campus.online.LibraryFirstLoginChallenge
import com.slu.campus.online.LibraryFirstLoginRequiredException
import com.slu.campus.online.LibraryHistoryItem
import com.slu.campus.online.LibraryLoan
import com.slu.campus.online.LibraryLoginException
import com.slu.campus.online.LibraryParseException
import com.slu.campus.online.LibraryRemote
import com.slu.campus.online.LibraryWebSession
import com.slu.campus.online.OnlineException
import com.slu.campus.online.OnlineStore
import com.slu.campus.online.QzxyApi
import com.slu.campus.online.QzxyAlipayResult
import com.slu.campus.online.QzxyBill
import com.slu.campus.online.QzxyCampusCardInfo
import com.slu.campus.online.QzxyController
import com.slu.campus.online.QzxyDeviceInfo
import com.slu.campus.online.HairdryerOrder
import com.slu.campus.online.QzxyProject
import com.slu.campus.online.QzxyRechargeChannel
import com.slu.campus.online.QzxyRechargeOrder
import com.slu.campus.online.QzxyRechargeProtocol
import com.slu.campus.online.QzxyRemote
import com.slu.campus.online.QzxySession
import com.slu.campus.online.QzxyUsingOrder
import com.slu.campus.online.StoredOnlineState
import com.slu.campus.online.WasherMode
import com.slu.campus.online.WasherStartOutcome
import com.slu.campus.online.WasherStatus
import com.slu.campus.online.XqeCourse
import com.slu.campus.online.XqePeriodTime
import com.slu.campus.online.XqeRemote
import com.slu.campus.online.XqeSchool
import com.slu.campus.online.XqeSession
import com.slu.campus.online.XqeTerm
import com.slu.campus.online.XqeWeek
import com.slu.campus.online.XiqueerApi
import com.slu.campus.online.YktApi
import com.slu.campus.online.YktBalance
import com.slu.campus.online.YktDefaults
import com.slu.campus.online.YktPayChannel
import com.slu.campus.online.YktProtocol
import com.slu.campus.online.YktRemote
import com.slu.campus.online.YktSession
import com.slu.campus.online.YktTrade
import com.slu.campus.widget.DeviceKind
import com.slu.campus.widget.LibraryReminderScheduler
import com.slu.campus.widget.ReminderNotifications
import com.slu.campus.widget.ReminderScheduler
import com.slu.campus.online.dateForXqeWeekday
import com.slu.campus.online.parseQzxyDeviceCode
import com.slu.campus.online.userMessage
import com.slu.campus.online.weekOfTerm
import com.slu.campus.online.ble.AndroidBleClient
import com.slu.campus.online.ble.BleClient
import com.slu.campus.online.ble.BleOpenOutcome
import com.slu.campus.online.ble.BleRefreshOutcome
import com.slu.campus.online.ble.BleSettleOutcome
import com.slu.campus.online.ble.BleShowerController
import com.slu.campus.online.ble.BleStoredSession
import com.slu.campus.online.ble.MacFormat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicBoolean

class CampusViewModel @JvmOverloads constructor(
    application: Application,
    private val qzxyRemote: QzxyRemote = QzxyApi(),
    private val xqeRemote: XqeRemote = XiqueerApi(),
    private val store: OnlineStore = OnlineStore(application),
    autoSync: Boolean = true,
    bleClient: BleClient? = null,
    private val yktRemote: YktRemote = YktApi(),
    private val libraryRemote: LibraryRemote = LibraryApi(),
) : AndroidViewModel(application) {

    private val bleTransport: BleClient by lazy { bleClient ?: AndroidBleClient(application) }
    private val appContext: Context get() = getApplication<Application>().applicationContext
    private var qzxyPassword: String? = null
    private var xqePassword: String? = null
    private var libraryWebVpnPassword: String? = null
    private var libraryOpacPassword: String? = null
    private var pendingLibraryFirstLogin: PendingLibraryFirstLogin? = null
    private data class PendingLibraryFirstLogin(
        val challenge: LibraryFirstLoginChallenge,
        val account: String,
        val opacPassword: String,
    )
    private var paymentRequestSeq: Long = 0L
    private var activePaymentRequestId: Long? = null
    private val devicesByProject = mutableMapOf<String, List<QzxyDeviceInfo>>()
    private val selectedByProject = mutableMapOf<String, Map<LifeCategory, String>>()
    private val bleSessionsByProject = mutableMapOf<String, Map<String, BleStoredSession>>()
    private val projectSessions = mutableMapOf<String, QzxySession>()
    private var pendingDetailAfterProjectSwitch: DetailRoute? = null
    private var nextWeekPrefetchKey: String? = null

    private val _uiState = MutableStateFlow(buildInitialState())
    val uiState: StateFlow<CampusUiState> = _uiState.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        if (autoSync) {
            val state = _uiState.value
            if (state.qzxy.isLoggedIn) {
                loadQzxyProjects()
                loadProjectWalletSummaries()
                loadAllProjectBills()
                viewModelScope.launch { syncQzxyData(announceSuccess = false, silent = true) }
            }
            if (state.xqe.isBound) {
                focusXqeCurrentWeek()
            }
            if (state.ykt.isLoggedIn) {
                refreshYktBalance(announce = false)
            }
        }
    }

    private fun buildInitialState(): CampusUiState {
        val persisted = store.loadOnlineState()
        qzxyPassword = persisted.qzxyPassword
        xqePassword = persisted.xqePassword
        libraryWebVpnPassword = persisted.libraryWebVpnPassword
        libraryOpacPassword = persisted.libraryOpacPassword
        val qzxySession = persisted.qzxySession?.let { session ->
            persisted.qzxySchoolName?.takeIf { it.isNotBlank() }?.let { session.copy(schoolName = it) } ?: session
        }
        val activeProjectId = qzxySession?.projectId
        devicesByProject.putAll(persisted.projectDevices)
        selectedByProject.putAll(persisted.projectSelectedDevices)
        bleSessionsByProject.putAll(persisted.projectBleSessions)
        if (!activeProjectId.isNullOrBlank()) {
            if (qzxySession != null) projectSessions[activeProjectId] = qzxySession
            if (!devicesByProject.containsKey(activeProjectId) && persisted.devices.isNotEmpty()) {
                devicesByProject[activeProjectId] = persisted.devices
            }
            if (!selectedByProject.containsKey(activeProjectId) && persisted.selectedDevices.isNotEmpty()) {
                selectedByProject[activeProjectId] = persisted.selectedDevices
            }
            if (!bleSessionsByProject.containsKey(activeProjectId) && persisted.bleSessions.isNotEmpty()) {
                bleSessionsByProject[activeProjectId] = persisted.bleSessions
            }
        }
        val activeDevices = activeProjectId?.let { devicesByProject[it] } ?: persisted.devices
        val activeSelected = activeProjectId?.let { selectedByProject[it] } ?: persisted.selectedDevices
        val activeBleSessions = activeProjectId?.let { bleSessionsByProject[it] } ?: persisted.bleSessions
        return CampusUiState(
            themeMode = store.loadThemeMode(),
            qzxy = QzxyUiState(
                session = qzxySession,
                hasStoredPassword = !persisted.qzxyPassword.isNullOrEmpty(),
                schoolName = persisted.qzxySchoolName ?: qzxySession?.schoolName,
                accountName = persisted.qzxyAccountName ?: qzxySession?.name?.takeIf { it.isNotBlank() },
                studentNumber = persisted.qzxyStudentNumber,
                devices = activeDevices,
                selectedDevices = activeSelected,
                bleSessions = activeBleSessions,
                projects = persisted.qzxyProjects,
                projectsLoaded = persisted.qzxyProjects.isNotEmpty(),
                deviceAliases = store.loadDeviceAliases(),
                pinnedDeviceMacs = store.loadPinnedDeviceMacs(),
            ),
            xqe = XqeUiState(
                session = persisted.xqeSession,
                hasStoredPassword = !persisted.xqePassword.isNullOrEmpty(),
                selectedDay = LocalDate.now().dayOfWeek.value,
            ),
            ykt = YktUiState(
                session = persisted.yktSession,
                lastAccount = persisted.yktLastAccount ?: persisted.yktSession?.workNo.orEmpty(),
            ),
            reminders = store.loadReminderSettings(),
            monthlyBudgetYuan = store.loadMonthlyBudgetYuan(),
            appearance = store.loadAppearance(),
            library = LibraryUiState(
                account = persisted.libraryAccount.orEmpty(),
                hasStoredCredentials = !persisted.libraryAccount.isNullOrBlank() &&
                    !persisted.libraryWebVpnPassword.isNullOrBlank() &&
                    !persisted.libraryOpacPassword.isNullOrBlank(),
            ),
        )
    }

    private fun persistOnline() {
        val state = _uiState.value
        val qzxy = state.qzxy
        val xqe = state.xqe
        val ykt = state.ykt
        val projectId = qzxy.session?.projectId
        if (!projectId.isNullOrBlank()) {
            devicesByProject[projectId] = qzxy.devices
            selectedByProject[projectId] = qzxy.selectedDevices
            bleSessionsByProject[projectId] = qzxy.bleSessions
        }
        val hasSession = qzxy.session != null
        store.saveOnlineState(
            StoredOnlineState(
                qzxySession = qzxy.session?.copy(schoolName = qzxy.schoolName ?: qzxy.session.schoolName),
                qzxyPassword = qzxyPassword,
                qzxyAccountName = qzxy.accountName,
                qzxyStudentNumber = qzxy.studentNumber,
                qzxySchoolName = qzxy.schoolName ?: qzxy.session?.schoolName,
                devices = qzxy.devices,
                selectedDevices = qzxy.selectedDevices,
                bleSessions = qzxy.bleSessions,
                qzxyProjects = qzxy.projects,
                projectDevices = if (hasSession) devicesByProject.toMap() else emptyMap(),
                projectSelectedDevices = if (hasSession) selectedByProject.toMap() else emptyMap(),
                projectBleSessions = if (hasSession) bleSessionsByProject.toMap() else emptyMap(),
                xqeSession = xqe.session,
                xqePassword = xqePassword,
                yktSession = ykt.session,
                yktLastAccount = ykt.lastAccount.ifBlank { ykt.session?.workNo.orEmpty() }.takeIf { it.isNotBlank() },
                libraryAccount = state.library.account.takeIf { state.library.hasStoredCredentials && it.isNotBlank() },
                libraryWebVpnPassword = libraryWebVpnPassword.takeIf { state.library.hasStoredCredentials },
                libraryOpacPassword = libraryOpacPassword.takeIf { state.library.hasStoredCredentials },
            ),
        )
    }

    private fun rememberCurrentProjectData() {
        val qzxy = _uiState.value.qzxy
        val projectId = qzxy.session?.projectId ?: return
        devicesByProject[projectId] = qzxy.devices
        selectedByProject[projectId] = qzxy.selectedDevices
        bleSessionsByProject[projectId] = qzxy.bleSessions
    }

    private fun clearProjectScopedData() {
        devicesByProject.clear()
        selectedByProject.clear()
        bleSessionsByProject.clear()
        projectSessions.clear()
        pendingDetailAfterProjectSwitch = null
    }

    private fun updateState(transform: (CampusUiState) -> CampusUiState) {
        _uiState.update(transform)
    }

    private fun updateQzxy(transform: (QzxyUiState) -> QzxyUiState) {
        _uiState.update { it.copy(qzxy = transform(it.qzxy)) }
    }

    private fun updateXqe(transform: (XqeUiState) -> XqeUiState) {
        _uiState.update { it.copy(xqe = transform(it.xqe)) }
    }

    private fun updateYkt(transform: (YktUiState) -> YktUiState) {
        _uiState.update { it.copy(ykt = transform(it.ykt)) }
    }

    private fun emitMessage(text: String) {
        _messages.tryEmit(text)
    }

    fun notify(text: String) = emitMessage(text)

    private fun isSessionExpired(error: Throwable): Boolean =
        error is OnlineException && error.sessionExpired

    private fun isCurrentQzxySession(session: QzxySession): Boolean {
        val current = _uiState.value.qzxy.session
        return current != null && current.loginCode == session.loginCode && current.userId == session.userId
    }

    // ---------------------------------------------------------------------
    // Navigation & theme
    // ---------------------------------------------------------------------

    private fun pushDetail(stack: List<DetailRoute>, route: DetailRoute): List<DetailRoute> {
        if (stack.lastOrNull() == route) return stack
        return stack.filterNot { it == route } + route
    }

    fun selectTab(tab: MainTab) {
        pendingDetailAfterProjectSwitch = null
        if (_uiState.value.detail != null || _uiState.value.qzxy.ble.connected) disconnectBleTransport()
        updateState { it.copy(tab = tab, detailStack = emptyList()) }
        if (tab == MainTab.TIMETABLE) focusXqeCurrentWeek()
    }

    fun openDetail(route: DetailRoute) {
        pendingDetailAfterProjectSwitch = null
        updateState { it.copy(detailStack = pushDetail(it.detailStack, route)) }
    }

    fun closeDetail() {
        val state = _uiState.value
        val current = state.detail ?: return
        if (current == DetailRoute.Ykt && state.ykt.paymentUrl != null) {
            dismissYktPayment()
            return
        }
        if (current is DetailRoute.LifeDevice && current.category == LifeCategory.SHOWER || state.qzxy.ble.connected) {
            disconnectBleTransport()
        }
        updateState { it.copy(detailStack = it.detailStack.dropLast(1)) }
    }

    /** Routes local reminder notification taps directly to the relevant tab or detail page. */
    fun handleNotificationTarget(target: String) {
        when (target) {
            ReminderNotifications.NAV_TIMETABLE -> selectTab(MainTab.TIMETABLE)
            ReminderNotifications.NAV_WASHER -> {
                val qzxy = _uiState.value.qzxy
                if (qzxy.isLoggedIn && qzxy.selectedDevice(LifeCategory.WASHER) != null) {
                    updateState { it.copy(tab = MainTab.LIFE, detailStack = listOf(DetailRoute.Washer)) }
                    refreshWasher()
                } else {
                    selectTab(MainTab.LIFE)
                }
            }
            ReminderNotifications.NAV_HAIRDRYER -> {
                val qzxy = _uiState.value.qzxy
                if (qzxy.isLoggedIn && qzxy.selectedDevice(LifeCategory.HAIR_DRYER) != null) {
                    updateState { it.copy(tab = MainTab.LIFE, detailStack = listOf(DetailRoute.HairDryer)) }
                    refreshHairdryer()
                } else {
                    selectTab(MainTab.LIFE)
                }
            }
            ReminderNotifications.NAV_YKT -> {
                updateState { it.copy(detailStack = pushDetail(it.detailStack, DetailRoute.Ykt)) }
                if (_uiState.value.ykt.isLoggedIn) refreshYktBalance(announce = false)
            }
            ReminderNotifications.NAV_LIBRARY -> {
                updateState { it.copy(detailStack = pushDetail(it.detailStack, DetailRoute.Library)) }
                val library = _uiState.value.library
                if (library.session != null && !library.loansLoaded) {
                    loadLibraryLoans(force = true, announce = false)
                }
            }
        }
    }

    /** Pull-to-refresh on the Home tab: refreshes all connected services in parallel. */
    fun refreshHome() {
        val state = _uiState.value
        if (!state.qzxy.isLoggedIn && !state.xqe.isBound && !state.ykt.isLoggedIn && !state.library.hasSavedSession) {
            emitMessage("请先绑定趣智校园、喜鹊儿、校园一卡通或图书馆")
            return
        }
        if (state.qzxy.isLoggedIn) refreshQzxy()
        if (state.xqe.isBound) refreshXqeTimetable(announce = false)
        if (state.ykt.isLoggedIn) refreshYktBalance(announce = false)
        if (state.library.hasSavedSession) loadLibraryLoans(force = true, announce = false)
    }

    private fun disconnectBleTransport() {
        runCatching { bleTransport.disconnect() }
        updateQzxy { it.copy(ble = it.ble.copy(connecting = false, connected = false)) }
    }

    fun setThemeMode(mode: ThemeMode) {
        updateState { it.copy(themeMode = mode) }
        store.saveThemeMode(mode)
    }

    fun setMonthlyBudget(yuan: Int?) {
        val normalized = yuan?.takeIf { it > 0 }
        updateState { it.copy(monthlyBudgetYuan = normalized) }
        store.saveMonthlyBudgetYuan(normalized)
    }

    // ---------------------------------------------------------------------
    // Appearance (palette, glass, background photos, timetable style)
    // ---------------------------------------------------------------------

    fun updateAppearance(config: AppearanceConfig) {
        val normalized = config.normalized()
        updateState { it.copy(appearance = normalized) }
        store.saveAppearance(normalized)
    }

    fun resetAppearance() {
        updateState {
            it.copy(
                appearance = AppearanceConfig(),
                themeMode = ThemeMode.SYSTEM,
            )
        }
        store.saveAppearance(AppearanceConfig())
        store.saveThemeMode(ThemeMode.SYSTEM)
    }

    fun setGlobalBackground(path: String?) {
        updateAppearance(_uiState.value.appearance.copy(globalBgImagePath = path))
    }

    fun setTimetableBackground(path: String?) {
        updateAppearance(
            _uiState.value.appearance.copy(
                timetable = _uiState.value.appearance.timetable.copy(customBgImagePath = path),
            ),
        )
    }

    // ---------------------------------------------------------------------
    // Device aliases and pinning (kept across logout / unbind / re-binding)
    // ---------------------------------------------------------------------

    fun renameDevice(device: QzxyDeviceInfo, alias: String) {
        val mac = QzxyDeviceInfo.normalizeMac(device.macAddress)
        if (mac.isBlank()) return
        val normalizedAlias = alias.trim().replace(Regex("\\s+"), " ").take(18).trim()
        val next = _uiState.value.qzxy.deviceAliases.toMutableMap()
        if (normalizedAlias.isBlank() || normalizedAlias == device.displayName) {
            next.remove(mac)
        } else {
            next[mac] = normalizedAlias
        }
        updateQzxy { it.copy(deviceAliases = next) }
        store.saveDeviceAliases(next)
        emitMessage("已更新设备备注")
    }

    fun togglePinDevice(device: QzxyDeviceInfo) {
        val mac = QzxyDeviceInfo.normalizeMac(device.macAddress)
        if (mac.isBlank()) return
        val current = _uiState.value.qzxy.pinnedDeviceMacs
        val next = if (mac in current) current - mac else current + mac
        updateQzxy { it.copy(pinnedDeviceMacs = next) }
        store.savePinnedDeviceMacs(next)
        val label = _uiState.value.qzxy.deviceLabel(device)
        emitMessage(if (mac in next) "已置顶设备：$label" else "已取消置顶：$label")
    }

    // ---------------------------------------------------------------------
    // Quzhi Campus authentication
    // ---------------------------------------------------------------------

    private fun isValidPhone(phone: String): Boolean = phone.length == 11 && phone.all { it.isDigit() }

    fun clearQzxyAuthError() {
        updateQzxy { it.copy(authError = null, sessionExpired = false) }
    }

    fun clearQzxyDeviceError() {
        updateQzxy { it.copy(deviceError = null) }
    }

    fun submitQzxyLogin(phoneInput: String, password: String) {
        val phone = phoneInput.trim()
        if (!isValidPhone(phone)) {
            updateQzxy { it.copy(authError = "请输入 11 位手机号") }
            return
        }
        if (password.isBlank()) {
            updateQzxy { it.copy(authError = "请输入趣智校园登录密码") }
            return
        }
        if ("auth" in _uiState.value.qzxy.loading) return
        updateQzxy { it.copy(loading = it.loading + "auth", authError = null) }
        viewModelScope.launch {
            try {
                val session = qzxyRemote.login(phone, password)
                onQzxyAuthenticated(session, password)
                loadQzxyProjects(force = true)
                syncQzxyData(announceSuccess = false, silent = true)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                updateQzxy {
                    it.copy(
                        loading = it.loading - "auth",
                        authError = e.userMessage("登录失败，请检查手机号和密码"),
                    )
                }
            }
        }
    }

    fun requestQzxySmsCode(phoneInput: String) {
        val phone = phoneInput.trim()
        if (!isValidPhone(phone)) {
            updateQzxy { it.copy(authError = "请输入 11 位手机号") }
            return
        }
        if ("sms" in _uiState.value.qzxy.loading) return
        updateQzxy { it.copy(loading = it.loading + "sms", authError = null) }
        viewModelScope.launch {
            try {
                qzxyRemote.requestSmsCode(phone)
                updateQzxy {
                    it.copy(
                        loading = it.loading - "sms",
                        authError = null,
                        smsRequestId = it.smsRequestId + 1,
                    )
                }
                emitMessage("验证码已发送，请注意查收短信")
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                updateQzxy {
                    it.copy(loading = it.loading - "sms", authError = e.userMessage("验证码发送失败"))
                }
            }
        }
    }

    fun submitQzxySmsLogin(phoneInput: String, code: String) {
        val phone = phoneInput.trim()
        if (!isValidPhone(phone)) {
            updateQzxy { it.copy(authError = "请输入 11 位手机号") }
            return
        }
        if (code.trim().length < 4) {
            updateQzxy { it.copy(authError = "请输入短信验证码") }
            return
        }
        if ("auth" in _uiState.value.qzxy.loading) return
        updateQzxy { it.copy(loading = it.loading + "auth", authError = null) }
        viewModelScope.launch {
            try {
                val session = qzxyRemote.smsLogin(phone, code.trim())
                onQzxyAuthenticated(session, rawPassword = null)
                loadQzxyProjects(force = true)
                syncQzxyData(announceSuccess = false, silent = true)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                updateQzxy {
                    it.copy(
                        loading = it.loading - "auth",
                        authError = e.userMessage("验证码登录失败"),
                    )
                }
            }
        }
    }

    private fun onQzxyAuthenticated(session: QzxySession, rawPassword: String?) {
        val old = _uiState.value.qzxy
        val oldPhone = old.session?.telephone
        val sameAccount = oldPhone != null && oldPhone == session.telephone
        if (sameAccount) {
            rememberCurrentProjectData()
            old.session?.let { projectSessions[it.projectId] = it }
        } else {
            clearProjectScopedData()
        }
        pendingDetailAfterProjectSwitch = null
        activePaymentRequestId = null
        runCatching { bleTransport.disconnect() }
        qzxyPassword = rawPassword
        val newProjectId = session.projectId
        val targetDevices = devicesByProject[newProjectId].orEmpty()
        val targetSelected = selectedByProject[newProjectId].orEmpty()
        val targetBleSessions = bleSessionsByProject[newProjectId].orEmpty()
        val keepSchool = if (sameAccount && old.session?.projectId == newProjectId) old.schoolName else session.schoolName
        projectSessions[newProjectId] = session.copy(schoolName = keepSchool ?: session.schoolName)
        updateState { state ->
            val current = state.qzxy
            val fresh = if (sameAccount) {
                QzxyUiState(projects = current.projects, projectsLoaded = current.projectsLoaded)
            } else {
                QzxyUiState()
            }
            state.copy(
                tab = MainTab.LIFE,
                detailStack = emptyList(),
                qzxy = fresh.copy(
                    session = session.copy(
                        schoolName = keepSchool ?: session.schoolName,
                    ),
                    hasStoredPassword = rawPassword != null,
                    loading = emptySet(),
                    authError = null,
                    deviceError = null,
                    sessionExpired = false,
                    accountName = (if (sameAccount) current.accountName else null) ?: session.name.takeIf { it.isNotBlank() },
                    studentNumber = if (sameAccount && old.session?.projectId == newProjectId) current.studentNumber else null,
                    schoolName = keepSchool,
                    devices = targetDevices,
                    selectedDevices = targetSelected,
                    bleSessions = targetBleSessions,
                ),
            )
        }
        persistOnline()
        emitMessage("趣智校园登录成功")
    }

    fun logoutQzxy() {
        qzxyPassword = null
        activePaymentRequestId = null
        runCatching { bleTransport.disconnect() }
        clearProjectScopedData()
        updateState { state ->
            val keptAliases = state.qzxy.deviceAliases
            val keptPinned = state.qzxy.pinnedDeviceMacs
            state.copy(
                detailStack = state.detailStack.filterNot {
                    it is DetailRoute.LifeDevice || it is DetailRoute.Washer || it is DetailRoute.HairDryer || it is DetailRoute.Bills ||
                        it is DetailRoute.BillDetail ||
                        it is DetailRoute.AddDevice || it is DetailRoute.CampusCard
                },
                qzxy = QzxyUiState(
                    deviceAliases = keptAliases,
                    pinnedDeviceMacs = keptPinned,
                ),
            )
        }
        cancelDeviceReminders()
        persistOnline()
        emitMessage("已退出趣智校园登录")
    }

    private fun expireQzxySession() {
        qzxyPassword = null
        updateQzxy {
            it.copy(
                session = null,
                hasStoredPassword = false,
                loading = emptySet(),
                wallet = null,
                bills = emptyList(),
                billsLoaded = false,
                devices = emptyList(),
                selectedDevices = emptyMap(),
                usage = emptyMap(),
                washer = WasherUiState(),
                hairdryer = HairdryerUiState(),
                campusCard = null,
                campusCardLoaded = false,
                campusCardError = null,
                recharge = QzxyRechargeUiState(),
                projects = emptyList(),
                projectsLoaded = false,
                projectError = null,
                projectWallets = emptyMap(),
                projectBills = emptyList(),
                projectBillProjectsLoaded = emptySet(),
                projectBillErrors = emptyMap(),
                bleSessions = emptyMap(),
                ble = BleUiState(),
                sessionExpired = true,
                authError = null,
            )
        }
        activePaymentRequestId = null
        runCatching { bleTransport.disconnect() }
        clearProjectScopedData()
        cancelDeviceReminders()
        persistOnline()
    }

    // ---------------------------------------------------------------------
    // Quzhi Campus data sync
    // ---------------------------------------------------------------------

    fun refreshQzxy() {
        val qzxy = _uiState.value.qzxy
        if (!qzxy.isLoggedIn) return
        if ("sync" in qzxy.loading) return
        viewModelScope.launch { syncQzxyData(announceSuccess = true, silent = false) }
        if (qzxy.projects.isEmpty()) {
            loadQzxyProjects(force = true)
        } else {
            loadProjectWalletSummaries(force = true)
            loadAllProjectBills(force = true)
        }
    }

    fun loadQzxyProjects(force: Boolean = false) {
        val state = _uiState.value.qzxy
        val session = state.session ?: return
        if ("projects" in state.loading) return
        if (!force && state.projectsLoaded && state.projects.isNotEmpty()) return
        updateQzxy { it.copy(loading = it.loading + "projects", projectError = null) }
        viewModelScope.launch {
            try {
                val list = qzxyRemote.projects(session)
                if (!isCurrentQzxySession(session)) return@launch
                updateQzxy { old ->
                    val current = list.firstOrNull { it.projectId == old.session?.projectId }
                    val name = current?.displayName?.takeIf { it.isNotBlank() } ?: old.schoolName
                    val updatedSession = old.session?.let { s -> if (name != null) s.copy(schoolName = name) else s }
                    updatedSession?.let { projectSessions[it.projectId] = it }
                    old.copy(
                        projects = list,
                        projectsLoaded = true,
                        schoolName = name ?: old.schoolName,
                        session = updatedSession,
                        loading = old.loading - "projects",
                        projectError = null,
                    )
                }
                persistOnline()
                loadProjectWalletSummaries(force = true)
                loadAllProjectBills(force = true)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (isSessionExpired(e)) {
                    expireQzxySession()
                    emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    updateQzxy {
                        it.copy(
                            loading = it.loading - "projects",
                            projectError = e.userMessage("项目列表加载失败"),
                        )
                    }
                }
            }
        }
    }

    fun switchQzxyProject(project: QzxyProject): Boolean {
        val state = _uiState.value.qzxy
        val session = state.session ?: return false
        val targetId = project.projectId.trim()
        if (targetId.isEmpty() || targetId == session.projectId) return false
        if ("switch_project" in state.loading) return false
        if (state.loading.any {
                it == "projects" || it == "sync" || it == "auth" || it == "device" || it == "campus" ||
                    it.startsWith("start_") || it.startsWith("stop_")
            } ||
            state.washer.busy != null || state.recharge.busy || state.recharge.awaitingConfirmation
        ) {
            emitMessage("当前有操作进行中，请稍后再为其他项目充值或切换")
            return false
        }
        if (state.usage.values.any { it is LifeUsageState.Mine } || state.bleSessions.isNotEmpty() ||
            state.washer.ownStatus?.isRunning == true || state.hairdryer.order?.isActive == true
        ) {
            emitMessage("当前仍有进行中的用水、洗衣或吹风订单，请先结束后再为其他项目充值或切换")
            return false
        }
        val detailAfterSwitch = pendingDetailAfterProjectSwitch
        pendingDetailAfterProjectSwitch = null
        rememberCurrentProjectData()
        runCatching { bleTransport.disconnect() }
        updateQzxy { it.copy(loading = it.loading + "switch_project", projectError = null) }
        viewModelScope.launch {
            var switchedSession: QzxySession? = null
            var switchedName: String? = null
            try {
                val result = qzxyRemote.switchProject(session, targetId)
                if (!isCurrentQzxySession(session)) return@launch
                val newSession = result.session
                val targetProjectName = result.projectName.ifBlank { project.displayName }
                val targetDevices = devicesByProject[newSession.projectId].orEmpty()
                val targetSelected = selectedByProject[newSession.projectId].orEmpty()
                val targetBle = bleSessionsByProject[newSession.projectId].orEmpty()
                activePaymentRequestId = null
                projectSessions[newSession.projectId] = newSession.copy(schoolName = targetProjectName)
                switchedSession = newSession
                switchedName = targetProjectName
                updateState { st ->
                    val old = st.qzxy
                    val updatedProjects = old.projects.map { p ->
                        if (p.projectId == newSession.projectId && result.projectName.isNotBlank()) {
                            p.copy(projectName = result.projectName)
                        } else {
                            p
                        }
                    }
                    st.copy(
                        detailStack = if (detailAfterSwitch != null) {
                            pushDetail(st.detailStack, detailAfterSwitch)
                        } else {
                            st.detailStack
                        },
                        qzxy = old.copy(
                            session = newSession.copy(schoolName = targetProjectName),
                            schoolName = targetProjectName,
                            accountName = newSession.name.takeIf { it.isNotBlank() } ?: old.accountName,
                            projects = updatedProjects,
                            projectsLoaded = true,
                            projectError = null,
                            loading = old.loading - "switch_project",
                            wallet = null,
                            bills = emptyList(),
                            billsLoaded = false,
                            devices = targetDevices,
                            selectedDevices = targetSelected,
                            bleSessions = targetBle,
                            usage = emptyMap(),
                            washer = WasherUiState(),
                            hairdryer = HairdryerUiState(),
                            campusCard = null,
                            campusCardLoaded = false,
                            campusCardError = null,
                            recharge = QzxyRechargeUiState(),
                            ble = BleUiState(),
                            deviceError = null,
                        ),
                    )
                }
                persistOnline()
                emitMessage("已切换到项目：$targetProjectName")
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (isCurrentQzxySession(session)) {
                    if (isSessionExpired(e)) {
                        expireQzxySession()
                        emitMessage("趣智校园登录已失效，请重新登录")
                    } else {
                        val text = e.userMessage("切换项目失败")
                        updateQzxy { it.copy(projectError = text) }
                        emitMessage(text)
                    }
                }
            } finally {
                updateQzxy { it.copy(loading = it.loading - "switch_project") }
            }
            val target = switchedSession
            if (target != null && switchedName != null &&
                _uiState.value.qzxy.session?.projectId == target.projectId &&
                _uiState.value.qzxy.session?.loginCode == target.loginCode
            ) {
                syncQzxyData(announceSuccess = false, silent = true)
                loadProjectWalletSummaries()
                loadAllProjectBills()
            }
        }
        return true
    }

    /** Row-level recharge button: switches to that project first if needed, then opens recharge. */
    fun rechargeProject(project: QzxyProject) {
        val session = _uiState.value.qzxy.session
        if (session == null) {
            openDetail(DetailRoute.BindQzxy)
            return
        }
        if (project.projectId == session.projectId) {
            openDetail(DetailRoute.CampusCard)
            return
        }
        pendingDetailAfterProjectSwitch = DetailRoute.CampusCard
        if (!switchQzxyProject(project)) {
            pendingDetailAfterProjectSwitch = null
        }
    }

    private fun isSameAccountActive(phone: String, userId: String): Boolean {
        val current = _uiState.value.qzxy.session ?: return false
        return current.telephone == phone && current.userId == userId
    }

    /**
     * Reads each accessible project's wallet in parallel with the UI's active project. Contexts
     * for other projects are obtained lazily via /user/info and cached per account; active wallet
     * state is never overwritten by a secondary project's result.
     */
    fun loadProjectWalletSummaries(force: Boolean = false) {
        val state = _uiState.value.qzxy
        val activeSession = state.session ?: return
        val projects = state.projects
        if (projects.isEmpty()) return
        if ("project_wallets" in state.loading) return
        if (!force && projects.all { state.projectWallets[it.projectId]?.loaded == true }) return
        updateQzxy { old ->
            val summaries = old.projectWallets.toMutableMap()
            projects.forEach { project ->
                val existing = summaries[project.projectId]
                summaries[project.projectId] = (existing ?: ProjectWalletSummary(project.projectId, project.displayName)).copy(
                    projectName = project.displayName,
                    loading = true,
                    error = null,
                )
            }
            old.copy(projectWallets = summaries, loading = old.loading + "project_wallets")
        }
        viewModelScope.launch {
            val accountPhone = activeSession.telephone
            val accountUserId = activeSession.userId
            try {
                val contexts = mutableMapOf<String, QzxySession>()
                contexts[activeSession.projectId] = activeSession
                for (project in projects) {
                    if (project.projectId == activeSession.projectId) continue
                    val cached = projectSessions[project.projectId]
                    if (cached != null && cached.telephone == accountPhone && cached.userId == accountUserId) {
                        contexts[project.projectId] = cached
                        continue
                    }
                    try {
                        val result = qzxyRemote.switchProject(activeSession, project.projectId)
                        if (!isSameAccountActive(accountPhone, accountUserId)) return@launch
                        projectSessions[project.projectId] = result.session
                        contexts[project.projectId] = result.session
                    } catch (e: Throwable) {
                        if (e is CancellationException) throw e
                        if (!isSameAccountActive(accountPhone, accountUserId)) return@launch
                        updateQzxy { old ->
                            val summary = old.projectWallets[project.projectId]
                                ?: ProjectWalletSummary(project.projectId, project.displayName)
                            old.copy(
                                projectWallets = old.projectWallets + (
                                    project.projectId to summary.copy(
                                        loading = false,
                                        loaded = true,
                                        error = e.userMessage("余额读取失败"),
                                    )
                                ),
                            )
                        }
                    }
                }
                coroutineScope {
                    projects.mapNotNull { project ->
                        val context = contexts[project.projectId] ?: return@mapNotNull null
                        async {
                            try {
                                val wallet = qzxyRemote.wallet(context)
                                if (!isSameAccountActive(accountPhone, accountUserId)) return@async
                                updateQzxy { old ->
                                    val summary = ProjectWalletSummary(
                                        projectId = project.projectId,
                                        projectName = project.displayName,
                                        wallet = wallet,
                                        loading = false,
                                        loaded = true,
                                        error = null,
                                    )
                                    old.copy(
                                        projectWallets = old.projectWallets + (project.projectId to summary),
                                        wallet = if (old.session?.projectId == project.projectId) wallet else old.wallet,
                                    )
                                }
                            } catch (e: Throwable) {
                                if (e is CancellationException) throw e
                                if (!isSameAccountActive(accountPhone, accountUserId)) return@async
                                updateQzxy { old ->
                                    val summary = old.projectWallets[project.projectId]
                                        ?: ProjectWalletSummary(project.projectId, project.displayName)
                                    old.copy(
                                        projectWallets = old.projectWallets + (
                                            project.projectId to summary.copy(
                                                loading = false,
                                                loaded = true,
                                                error = e.userMessage("余额读取失败"),
                                            )
                                        ),
                                    )
                                }
                            }
                        }
                    }.awaitAll()
                }
            } finally {
                updateQzxy { old ->
                    old.copy(
                        loading = old.loading - "project_wallets",
                        projectWallets = old.projectWallets.mapValues { (_, summary) ->
                            summary.copy(loading = false)
                        },
                    )
                }
            }
        }
    }

    /**
     * Loads the last three months of bills for every accessible project and merges them for the
     * recent/all bills screens. Switching the active project (for recharge or device control)
     * never clears this aggregate, so bills from 洗浴 and 洗衣饮水吹风 stay visible together.
     */
    fun loadAllProjectBills(force: Boolean = false) {
        val state = _uiState.value.qzxy
        val activeSession = state.session ?: return
        val projects = state.projects
        if (projects.isEmpty()) return
        if ("project_bills" in state.loading) return
        val targets = if (force) projects else projects.filter { it.projectId !in state.projectBillProjectsLoaded }
        if (targets.isEmpty()) return
        updateQzxy {
            it.copy(
                loading = it.loading + "project_bills",
                projectBillErrors = it.projectBillErrors - targets.map { target -> target.projectId }.toSet(),
            )
        }
        viewModelScope.launch {
            val phone = activeSession.telephone
            val userId = activeSession.userId
            try {
                val resolvedContexts = mutableListOf<Pair<QzxyProject, QzxySession>>()
                for (project in targets) {
                    val projectId = project.projectId
                    val context: QzxySession = if (projectId == activeSession.projectId) {
                        activeSession
                    } else {
                        val cached = projectSessions[projectId]
                        if (cached != null && cached.telephone == phone && cached.userId == userId) {
                            cached
                        } else {
                            try {
                                val switched = qzxyRemote.switchProject(activeSession, projectId)
                                if (!isSameAccountActive(phone, userId)) return@launch
                                projectSessions[projectId] = switched.session
                                switched.session
                            } catch (e: Throwable) {
                                if (e is CancellationException) throw e
                                if (!isSameAccountActive(phone, userId)) return@launch
                                updateQzxy { old ->
                                    old.copy(
                                        projectBillProjectsLoaded = old.projectBillProjectsLoaded + projectId,
                                        projectBillErrors = old.projectBillErrors + (projectId to e.userMessage("账单读取失败")),
                                    )
                                }
                                continue
                            }
                        }
                    }
                    resolvedContexts += project to context
                }
                coroutineScope {
                    resolvedContexts.map { (project, context) ->
                        async {
                            val projectId = project.projectId
                            try {
                                val bills = loadRecentBills(context)
                                if (!isSameAccountActive(phone, userId)) return@async
                                updateQzxy { old ->
                                    val others = old.projectBills.filterNot { it.projectId == projectId }
                                    val merged = others + bills.map { QzxyProjectBill(projectId, project.displayName, it) }
                                    old.copy(
                                        projectBills = merged.sortedByDescending { it.bill.consumeDate },
                                        projectBillProjectsLoaded = old.projectBillProjectsLoaded + projectId,
                                        projectBillErrors = old.projectBillErrors - projectId,
                                    )
                                }
                            } catch (e: Throwable) {
                                if (e is CancellationException) throw e
                                if (!isSameAccountActive(phone, userId)) return@async
                                updateQzxy { old ->
                                    old.copy(
                                        projectBillProjectsLoaded = old.projectBillProjectsLoaded + projectId,
                                        projectBillErrors = old.projectBillErrors + (projectId to e.userMessage("账单读取失败")),
                                    )
                                }
                            }
                        }
                    }.awaitAll()
                }
            } finally {
                updateQzxy { it.copy(loading = it.loading - "project_bills") }
            }
        }
    }

    private suspend fun syncQzxyData(announceSuccess: Boolean, silent: Boolean) {
        val session = _uiState.value.qzxy.session ?: return
        if ("sync" in _uiState.value.qzxy.loading) return
        updateQzxy { it.copy(loading = it.loading + "sync") }
        val expiredOnce = AtomicBoolean(false)
        fun handleExpired() {
            if (expiredOnce.compareAndSet(false, true)) {
                expireQzxySession()
                emitMessage("趣智校园登录已失效，请重新登录")
            }
        }
        try {
            val errors = coroutineScope {
                val walletJob = async {
                    try {
                        val wallet = qzxyRemote.wallet(session)
                        if (!isCurrentQzxySession(session)) return@async null
                        updateQzxy { old ->
                            val summary = (old.projectWallets[session.projectId]
                                ?: ProjectWalletSummary(session.projectId, old.currentProjectName)).copy(
                                projectName = old.currentProjectName,
                                wallet = wallet,
                                loading = false,
                                loaded = true,
                                error = null,
                            )
                            old.copy(
                                wallet = wallet,
                                projectWallets = old.projectWallets + (session.projectId to summary),
                            )
                        }
                        null
                    } catch (e: Throwable) {
                        if (e is CancellationException) throw e
                        if (!isCurrentQzxySession(session)) return@async null
                        if (isSessionExpired(e)) {
                            handleExpired()
                            return@async null
                        }
                        e.userMessage("余额同步失败")
                    }
                }

                val infoJob = async {
                    try {
                        val info = qzxyRemote.accountInfo(session)
                        if (!isCurrentQzxySession(session)) return@async null
                        updateQzxy {
                            it.copy(
                                accountName = info.name?.takeIf { name -> name.isNotBlank() } ?: it.accountName,
                                studentNumber = info.studentNumber?.takeIf { number -> number.isNotBlank() } ?: it.studentNumber,
                            )
                        }
                        null
                    } catch (e: Throwable) {
                        if (e is CancellationException) throw e
                        if (!isCurrentQzxySession(session)) return@async null
                        if (isSessionExpired(e)) {
                            handleExpired()
                            return@async null
                        }
                        e.userMessage("账号信息同步失败")
                    }
                }

                val schoolJob = async {
                    try {
                        val school = qzxyRemote.projectInfo(session)
                        if (!isCurrentQzxySession(session)) return@async null
                        if (!school.isNullOrBlank()) {
                            updateState { state ->
                                state.copy(
                                    qzxy = state.qzxy.copy(
                                        schoolName = school,
                                        session = state.qzxy.session?.copy(schoolName = school),
                                    ),
                                )
                            }
                        }
                        null
                    } catch (e: Throwable) {
                        if (e is CancellationException) throw e
                        if (!isCurrentQzxySession(session)) return@async null
                        if (isSessionExpired(e)) {
                            handleExpired()
                            return@async null
                        }
                        e.userMessage("学校信息同步失败")
                    }
                }

                val billsJob = async {
                    try {
                        val bills = loadRecentBills(session)
                        if (!isCurrentQzxySession(session)) return@async null
                        updateQzxy { old ->
                            val projectId = session.projectId
                            val projectName = old.projects.firstOrNull { it.projectId == projectId }?.displayName
                                ?: old.schoolName?.takeIf { it.isNotBlank() }
                                ?: old.currentProjectName
                            val merged = old.projectBills.filterNot { it.projectId == projectId } +
                                bills.map { QzxyProjectBill(projectId, projectName, it) }
                            old.copy(
                                bills = bills,
                                billsLoaded = true,
                                projectBills = merged.sortedByDescending { it.bill.consumeDate },
                                projectBillProjectsLoaded = old.projectBillProjectsLoaded + projectId,
                                projectBillErrors = old.projectBillErrors - projectId,
                            )
                        }
                        null
                    } catch (e: Throwable) {
                        if (e is CancellationException) throw e
                        if (!isCurrentQzxySession(session)) return@async null
                        if (isSessionExpired(e)) {
                            handleExpired()
                            return@async null
                        }
                        e.userMessage("账单同步失败")
                    }
                }

                val campusJob = async {
                    try {
                        val card = qzxyRemote.campusCardInfo(session)
                        if (!isCurrentQzxySession(session)) return@async null
                        updateQzxy {
                            it.copy(
                                campusCard = card,
                                campusCardLoaded = true,
                                campusCardError = null,
                            )
                        }
                        null
                    } catch (e: Throwable) {
                        if (e is CancellationException) throw e
                        if (!isCurrentQzxySession(session)) return@async null
                        if (isSessionExpired(e)) {
                            handleExpired()
                            return@async null
                        }
                        updateQzxy {
                            it.copy(
                                campusCardLoaded = true,
                                campusCardError = e.userMessage("一卡通余额同步失败"),
                            )
                        }
                        null
                    }
                }

                listOf(walletJob, infoJob, schoolJob, billsJob, campusJob).awaitAll().filterNotNull()
            }

            if (expiredOnce.get() || !isCurrentQzxySession(session)) return
            persistOnline()
            val firstError = errors.firstOrNull()
            if (announceSuccess && !silent) {
                emitMessage(if (firstError == null) "已同步趣智校园数据" else "部分数据同步失败：$firstError")
            }
        } finally {
            updateQzxy { it.copy(loading = it.loading - "sync") }
        }
    }

    private suspend fun loadRecentBills(session: QzxySession): List<QzxyBill> {
        val formatter = DateTimeFormatter.ofPattern("yyyy-MM")
        val months = (0..2).map { YearMonth.now().minusMonths(it.toLong()).format(formatter) }
        val results = coroutineScope {
            months.map { month ->
                async {
                    try {
                        Result.success(qzxyRemote.bills(session, month))
                    } catch (e: Throwable) {
                        if (e is CancellationException) throw e
                        Result.failure(e)
                    }
                }
            }.awaitAll()
        }
        val collected = mutableListOf<QzxyBill>()
        var lastError: Throwable? = null
        var successCount = 0
        results.forEach { result ->
            result.onSuccess {
                collected += it
                successCount++
            }.onFailure { error ->
                if (isSessionExpired(error)) throw error
                lastError = error
            }
        }
        if (successCount == 0 && lastError != null) throw lastError!!
        return collected.distinctBy { it.orderId }.sortedByDescending { it.consumeDate }
    }

    // ---------------------------------------------------------------------
    // Devices
    // ---------------------------------------------------------------------

    private fun looksLikeDeviceNotFound(error: Throwable): Boolean {
        if (error !is OnlineException) return false
        if (error.code == 4004) return true
        val text = error.message.orEmpty()
        return listOf("未找到", "不存在", "没有找到", "设备码").any { text.contains(it) }
    }

    fun submitDeviceCode(raw: String, fromBle: Boolean = false) {
        val mac = parseQzxyDeviceCode(raw)
        if (mac == null) {
            updateQzxy { it.copy(deviceError = "无法识别设备码，请扫描趣智校园设备二维码或输入 12 位设备 MAC") }
            return
        }
        val session = _uiState.value.qzxy.session
        if (session == null) {
            updateQzxy { it.copy(deviceError = "请先登录趣智校园") }
            return
        }
        if ("device" in _uiState.value.qzxy.loading) return
        updateQzxy { it.copy(loading = it.loading + "device", deviceError = null) }
        viewModelScope.launch {
            try {
                // A BLE air address may differ from the ledger MAC in the top two bits of its first byte.
                // Try the original first, then the derived public address (reference: Muguang MacFormat).
                var found: QzxyDeviceInfo? = null
                var lastError: Throwable? = null
                for (variant in MacFormat.lookupVariants(mac)) {
                    try {
                        val candidate = qzxyRemote.deviceInfo(session, variant)
                        if (candidate.snCode.isBlank()) {
                            throw OnlineException("该设备未返回有效序列号，无法绑定")
                        }
                        found = candidate
                        break
                    } catch (e: Throwable) {
                        if (isSessionExpired(e)) throw e
                        lastError = e
                        if (!looksLikeDeviceNotFound(e)) throw e
                    }
                }
                val rawDevice = found ?: throw (lastError ?: OnlineException("未找到该设备"))
                val device = if (rawDevice.category == LifeCategory.SHOWER && fromBle) {
                    rawDevice.copy(blePreference = true)
                } else {
                    rawDevice
                }
                val category = device.category
                    ?: throw OnlineException("暂不支持该类型设备，目前仅支持联网热水器、直饮水机、洗衣机与联网吹风机")
                if (category == LifeCategory.HAIR_DRYER && device.isBle == true) {
                    throw OnlineException("蓝牙直连吹风机暂未验证，请使用官方 App 或联网吹风机设备")
                }
                var activeSession = session
                var autoSwitched = false
                val currentQzxy = _uiState.value.qzxy
                val projects = currentQzxy.projects
                val explicitTarget = device.projectId?.takeIf { it.isNotBlank() && it != "0" }
                    ?.let { id -> projects.firstOrNull { it.projectId == id } }
                val preferredTarget = explicitTarget ?: preferredProjectForCategory(category, projects)
                val needProjectSwitch = !device.belongsToProject(activeSession.projectId) ||
                    (preferredTarget != null && preferredTarget.projectId != activeSession.projectId)
                if (needProjectSwitch) {
                    // Project switching is no longer exposed in the UI; scanning a device should
                    // silently adopt the target project's context. /device/info/mac often has no
                    // projectId, so pick the accessible project matching the device category
                    // (washer -> 洗衣/洗烘, shower -> 洗浴/热水, etc.) when no explicit id is given.
                    val targetProject = preferredTarget
                        ?: throw OnlineException("该设备属于其他校园项目，暂未识别所属项目，请刷新余额后重试")
                    val targetProjectId = targetProject.projectId
                    if (currentQzxy.usage.values.any { it is LifeUsageState.Mine } ||
                        currentQzxy.bleSessions.isNotEmpty() ||
                        currentQzxy.washer.busy != null || currentQzxy.washer.ownStatus?.isRunning == true ||
                        currentQzxy.hairdryer.order?.isActive == true
                    ) {
                        throw OnlineException("当前仍有进行中的用水、洗衣或吹风订单，请结束后再绑定其他项目设备")
                    }
                    rememberCurrentProjectData()
                    runCatching { bleTransport.disconnect() }
                    val switched = qzxyRemote.switchProject(activeSession, targetProjectId)
                    if (!isCurrentQzxySession(activeSession)) return@launch
                    val newSession = switched.session
                    val targetName = switched.projectName.ifBlank { targetProject.displayName }
                    activeSession = newSession.copy(schoolName = targetName)
                    projectSessions[newSession.projectId] = activeSession
                    autoSwitched = true
                    updateState { st ->
                        val old = st.qzxy
                        st.copy(
                            qzxy = old.copy(
                                session = activeSession,
                                schoolName = targetName,
                                accountName = newSession.name.takeIf { it.isNotBlank() } ?: old.accountName,
                                devices = devicesByProject[newSession.projectId].orEmpty(),
                                selectedDevices = selectedByProject[newSession.projectId].orEmpty(),
                                bleSessions = bleSessionsByProject[newSession.projectId].orEmpty(),
                                wallet = old.projectWallets[newSession.projectId]?.wallet,
                                usage = emptyMap(),
                                washer = WasherUiState(),
                                hairdryer = HairdryerUiState(),
                                ble = BleUiState(),
                                deviceError = null,
                                campusCard = null,
                                campusCardLoaded = false,
                                campusCardError = null,
                                recharge = QzxyRechargeUiState(),
                                bills = emptyList(),
                                billsLoaded = false,
                            ),
                        )
                    }
                    if (!device.belongsToProject(activeSession.projectId)) {
                        throw OnlineException("该设备所属项目与账号当前项目不一致，可能属于其他校园项目，无法绑定")
                    }
                }
                val targetDetail = when (category) {
                    LifeCategory.WASHER -> DetailRoute.Washer
                    LifeCategory.HAIR_DRYER -> DetailRoute.HairDryer
                    else -> DetailRoute.LifeDevice(category)
                }
                runCatching { bleTransport.disconnect() }
                updateState { state ->
                    val old = state.qzxy
                    val devices = old.devices.filterNot {
                        it.macAddress == device.macAddress || it.snCode == device.snCode
                    } + device
                    state.copy(
                        detailStack = pushDetail(
                            state.detailStack.dropLastWhile { it == DetailRoute.AddDevice },
                            targetDetail,
                        ),
                        qzxy = old.copy(
                            loading = old.loading - "device",
                            deviceError = null,
                            devices = devices,
                            selectedDevices = old.selectedDevices + (category to device.macAddress),
                            usage = old.usage - category,
                            washer = if (category == LifeCategory.WASHER) WasherUiState() else old.washer,
                            hairdryer = if (category == LifeCategory.HAIR_DRYER) HairdryerUiState() else old.hairdryer,
                            ble = old.ble.copy(connecting = false, connected = false, error = null),
                        ),
                    )
                }
                persistOnline()
                emitMessage(
                    "已绑定${category.label}设备：${device.displayName}" +
                        if (device.shouldUseBluetooth) "（蓝牙直连）" else "",
                )
                if (autoSwitched) {
                    syncQzxyData(announceSuccess = false, silent = true)
                    loadProjectWalletSummaries()
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (isSessionExpired(e)) {
                    expireQzxySession()
                    updateQzxy { it.copy(deviceError = "登录已失效，请重新登录趣智校园", loading = it.loading - "device") }
                } else {
                    updateQzxy { it.copy(loading = it.loading - "device", deviceError = e.userMessage("设备查询失败")) }
                }
            }
        }
    }

    private fun preferredProjectForCategory(
        category: LifeCategory,
        projects: List<QzxyProject>,
    ): QzxyProject? {
        if (projects.size <= 1) return projects.firstOrNull()
        val keywords = when (category) {
            LifeCategory.WASHER -> listOf("洗衣", "洗烘")
            LifeCategory.HAIR_DRYER -> listOf("吹风", "洗衣")
            LifeCategory.DRINKING -> listOf("饮水", "直饮", "开水", "洗衣")
            LifeCategory.SHOWER -> listOf("洗浴", "洗澡", "热水", "淋浴")
        }
        return projects.firstOrNull { project ->
            val text = project.displayName + " " + project.description
            keywords.any { text.contains(it) }
        }
    }

    fun selectDevice(category: LifeCategory, macAddress: String) {
        val current = _uiState.value.qzxy
        val currentSelected = current.selectedDevice(category)
        if (currentSelected?.macAddress == macAddress) return
        val busyOrActive = when (category) {
            LifeCategory.WASHER -> current.washer.busy != null || current.washer.ownStatus?.isRunning == true
            LifeCategory.HAIR_DRYER -> current.hairdryer.busy != null || current.hairdryer.order?.isActive == true
            LifeCategory.SHOWER -> current.loading.any { it == "start_SHOWER" || it == "stop_SHOWER" } ||
                current.usage[category] is LifeUsageState.Mine ||
                (currentSelected != null && current.bleSessions.containsKey(currentSelected.snCode))
            LifeCategory.DRINKING -> current.loading.any { it == "start_DRINKING" || it == "stop_DRINKING" } ||
                current.usage[category] is LifeUsageState.Mine
        }
        if (busyOrActive) {
            emitMessage("当前设备有进行中的订单或操作，请先结束再切换设备")
            return
        }
        runCatching { bleTransport.disconnect() }
        updateState { state ->
            val old = state.qzxy
            state.copy(
                qzxy = old.copy(
                    selectedDevices = old.selectedDevices + (category to macAddress),
                    usage = if (category == LifeCategory.WASHER) old.usage else old.usage - category,
                    washer = if (category == LifeCategory.WASHER) WasherUiState() else old.washer,
                    hairdryer = if (category == LifeCategory.HAIR_DRYER) HairdryerUiState() else old.hairdryer,
                    ble = old.ble.copy(connecting = false, connected = false, error = null),
                ),
            )
        }
        persistOnline()
    }

    fun unbindDevice(device: QzxyDeviceInfo) {
        val category = device.category
        val current = _uiState.value.qzxy
        if (category == LifeCategory.HAIR_DRYER) {
            if (current.selectedDevice(category)?.snCode == device.snCode && current.hairdryer.order?.isActive == true) {
                emitMessage("吹风机正在使用中，请先结束吹风再解绑")
                return
            }
        }
        if (category == LifeCategory.WASHER) {
            if (current.selectedDevice(category)?.snCode == device.snCode && current.washer.ownStatus?.isRunning == true) {
                emitMessage("洗衣机正在运行中，请等待洗衣结束后再解绑")
                return
            }
        }
        if (category == LifeCategory.DRINKING) {
            if (current.selectedDevice(category)?.snCode == device.snCode && current.usage[category] is LifeUsageState.Mine) {
                emitMessage("直饮水机正在使用中，请先结束接水再解绑")
                return
            }
        }
        if (category == LifeCategory.SHOWER) {
            val inUse = current.bleSessions.containsKey(device.snCode) ||
                (current.selectedDevice(category)?.snCode == device.snCode &&
                    current.usage[category] is LifeUsageState.Mine)
            if (inUse) {
                emitMessage("设备正在使用中，请先结束用水再解绑")
                return
            }
            runCatching { bleTransport.disconnect() }
        }
        updateState { state ->
            val old = state.qzxy
            val remaining = old.devices.filterNot { it.macAddress == device.macAddress }
            val selected = old.selectedDevices.toMutableMap()
            if (selected[category] == device.macAddress) selected.remove(category)
            state.copy(
                qzxy = old.copy(
                    devices = remaining,
                    selectedDevices = selected,
                    usage = if (category != null) old.usage - category else old.usage,
                    washer = if (category == LifeCategory.WASHER) WasherUiState() else old.washer,
                    hairdryer = if (category == LifeCategory.HAIR_DRYER) HairdryerUiState() else old.hairdryer,
                    bleSessions = old.bleSessions - device.snCode,
                    ble = if (category == LifeCategory.SHOWER) {
                        old.ble.copy(connecting = false, connected = false, error = null)
                    } else {
                        old.ble
                    },
                ),
            )
        }
        syncDeviceReminders()
        persistOnline()
        emitMessage("已解绑设备：${_uiState.value.qzxy.deviceLabel(device)}")
    }

    // ---------------------------------------------------------------------
    // Showers and drinking-water machines
    // ---------------------------------------------------------------------

    private fun updateUsage(category: LifeCategory, deviceMac: String, usage: LifeUsageState) {
        updateQzxy { old ->
            if (old.selectedDevice(category)?.macAddress != deviceMac) old else old.copy(usage = old.usage + (category to usage))
        }
    }

    fun refreshLifeUsage(category: LifeCategory, announce: Boolean = false) {
        if (category == LifeCategory.WASHER) {
            refreshWasher(announce)
            return
        }
        if (category == LifeCategory.HAIR_DRYER) {
            refreshHairdryer(announce)
            return
        }
        val state = _uiState.value
        val session = state.qzxy.session ?: return
        val device = state.qzxy.selectedDevice(category) ?: return
        if (category == LifeCategory.SHOWER && device.shouldUseBluetooth) {
            refreshBleShowerUsage(device, session, announce)
            return
        }
        val key = "usage_${category.name}"
        if (key in state.qzxy.loading) return
        updateQzxy { it.copy(loading = it.loading + key) }
        viewModelScope.launch {
            try {
                val using = qzxyRemote.queryUsing(session, device.snCode)
                val previous = _uiState.value.qzxy.usage[category]
                val next = usageFromOrder(using, previous)
                updateUsage(category, device.macAddress, next)
                if (announce) emitMessage("设备状态已更新")
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (isSessionExpired(e)) {
                    expireQzxySession()
                    emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    emitMessage(e.userMessage("状态查询失败"))
                }
            } finally {
                updateQzxy { it.copy(loading = it.loading - key) }
            }
        }
    }

    private fun usageFromOrder(using: QzxyUsingOrder?, previous: LifeUsageState?): LifeUsageState {
        if (using == null) return LifeUsageState.Idle
        if (using.orderNo != null && using.isOwner == true) {
            val prev = previous as? LifeUsageState.Mine
            val sameOrder = prev?.order?.orderNo == using.orderNo
            return LifeUsageState.Mine(
                order = using,
                startedAtMs = if (sameOrder) prev?.startedAtMs else null,
                preDeductMoneyRaw = using.preDeductMoneyRaw ?: if (sameOrder) prev?.preDeductMoneyRaw else null,
                autoDisConSeconds = if (sameOrder) prev?.autoDisConSeconds else null,
            )
        }
        return LifeUsageState.Occupied(
            message = if (using.isOwner == false) "设备正在被他人使用" else "设备使用中，订单归属待确认",
            order = using,
        )
    }

    fun setShowerChannel(device: QzxyDeviceInfo, useBluetooth: Boolean) {
        val category = LifeCategory.SHOWER
        if (device.category != category) return
        val current = _uiState.value.qzxy
        if (current.usage[category] is LifeUsageState.Mine || current.bleSessions.containsKey(device.snCode)) {
            emitMessage("请先结束当前用水再切换控制方式")
            return
        }
        if (current.loading.any { it == "start_SHOWER" || it == "stop_SHOWER" || it == "usage_SHOWER" }) {
            emitMessage("正在查询设备状态，请稍后再切换")
            return
        }
        val updated = device.copy(blePreference = useBluetooth)
        runCatching { bleTransport.disconnect() }
        updateQzxy { old ->
            old.copy(
                devices = old.devices.map { if (it.snCode == updated.snCode) updated else it },
                usage = old.usage - category,
                ble = old.ble.copy(connecting = false, connected = false, error = null),
            )
        }
        persistOnline()
        refreshLifeUsage(category)
    }

    private fun bleMineUsage(device: QzxyDeviceInfo, stored: BleStoredSession): LifeUsageState.Mine =
        LifeUsageState.Mine(
            order = QzxyUsingOrder(
                orderNo = stored.orderNo.takeIf { it.isNotBlank() },
                state = 1,
                snCode = device.snCode,
                isOwner = true,
            ),
            startedAtMs = stored.startedAtMs.takeIf { it > 0 } ?: System.currentTimeMillis(),
            autoDisConSeconds = null,
        )

    private fun refreshBleShowerUsage(device: QzxyDeviceInfo, session: QzxySession, announce: Boolean) {
        val category = LifeCategory.SHOWER
        val key = "usage_SHOWER"
        if (key in _uiState.value.qzxy.loading) return
        updateQzxy {
            it.copy(
                loading = it.loading + key,
                ble = it.ble.copy(connecting = true, error = null),
            )
        }
        viewModelScope.launch {
            var fallbackCloud = false
            try {
                val stored = _uiState.value.qzxy.bleSessions[device.snCode]
                when (val outcome = BleShowerController.refresh(bleTransport, qzxyRemote, device, session, stored)) {
                    BleRefreshOutcome.Idle -> {
                        if (!isCurrentQzxySession(session) || _uiState.value.qzxy.selectedDevice(category)?.snCode != device.snCode) return@launch
                        if (stored != null) {
                            updateQzxy { it.copy(bleSessions = it.bleSessions - device.snCode) }
                            persistOnline()
                        }
                        updateUsage(category, device.macAddress, LifeUsageState.Idle)
                        updateQzxy { it.copy(ble = it.ble.copy(connected = bleTransport.isReady, error = null)) }
                        if (announce) emitMessage("蓝牙设备空闲，可开始用水")
                    }
                    is BleRefreshOutcome.InUse -> {
                        if (!isCurrentQzxySession(session) || _uiState.value.qzxy.selectedDevice(category)?.snCode != device.snCode) return@launch
                        val active = outcome.session
                        updateQzxy {
                            it.copy(
                                bleSessions = it.bleSessions + (device.snCode to active),
                                ble = it.ble.copy(connected = bleTransport.isReady, error = null),
                            )
                        }
                        persistOnline()
                        updateUsage(category, device.macAddress, bleMineUsage(device, active))
                        if (announce) emitMessage("已恢复进行中的蓝牙用水")
                    }
                    BleRefreshOutcome.OccupiedByOthers -> {
                        if (!isCurrentQzxySession(session)) return@launch
                        updateUsage(category, device.macAddress, LifeUsageState.Occupied("设备正在被他人使用（蓝牙直连）"))
                        updateQzxy { it.copy(ble = it.ble.copy(connected = false, error = null)) }
                        if (announce) emitMessage("设备正在被他人使用")
                    }
                    is BleRefreshOutcome.SettledPending -> {
                        if (!isCurrentQzxySession(session)) return@launch
                        updateUsage(category, device.macAddress, LifeUsageState.Idle)
                        updateQzxy { it.copy(ble = it.ble.copy(connected = false, error = null)) }
                        emitMessage(outcome.message)
                        viewModelScope.launch { syncQzxyData(announceSuccess = false, silent = true) }
                    }
                    is BleRefreshOutcome.NotBleDevice -> {
                        if (!isCurrentQzxySession(session)) return@launch
                        val updated = device.copy(blePreference = false)
                        updateQzxy { old ->
                            old.copy(
                                devices = old.devices.map { if (it.snCode == updated.snCode) updated else it },
                                usage = old.usage - category,
                                ble = old.ble.copy(connected = false, error = null),
                            )
                        }
                        persistOnline()
                        emitMessage("${outcome.message}，已切换为云端控制")
                        fallbackCloud = true
                    }
                    is BleRefreshOutcome.Failed -> {
                        if (!isCurrentQzxySession(session)) return@launch
                        if (_uiState.value.qzxy.usage[category] !is LifeUsageState.Mine) {
                            updateUsage(category, device.macAddress, LifeUsageState.Unknown)
                        }
                        updateQzxy { it.copy(ble = it.ble.copy(connected = false, error = outcome.message)) }
                        if (announce) emitMessage(outcome.message)
                    }
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (isSessionExpired(e)) {
                    expireQzxySession()
                    emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    if (_uiState.value.qzxy.usage[category] !is LifeUsageState.Mine) {
                        updateUsage(category, device.macAddress, LifeUsageState.Unknown)
                    }
                    val text = e.userMessage("蓝牙设备状态查询失败")
                    updateQzxy { it.copy(ble = it.ble.copy(connected = false, error = text)) }
                    if (announce) emitMessage(text)
                }
            } finally {
                updateQzxy {
                    it.copy(
                        loading = it.loading - key,
                        ble = it.ble.copy(connecting = false, connected = bleTransport.isReady),
                    )
                }
            }
            if (fallbackCloud && _uiState.value.qzxy.session?.loginCode == session.loginCode &&
                _uiState.value.qzxy.selectedDevice(category)?.snCode == device.snCode
            ) {
                refreshLifeUsage(category, announce)
            }
        }
    }

    private fun applyBleOpened(
        device: QzxyDeviceInfo,
        session: QzxySession,
        stored: BleStoredSession,
        resumed: Boolean,
    ) {
        if (!isCurrentQzxySession(session)) return
        if (_uiState.value.qzxy.selectedDevice(LifeCategory.SHOWER)?.snCode != device.snCode) return
        updateQzxy {
            it.copy(
                bleSessions = it.bleSessions + (device.snCode to stored),
                ble = it.ble.copy(connected = bleTransport.isReady, error = null),
            )
        }
        persistOnline()
        updateUsage(LifeCategory.SHOWER, device.macAddress, bleMineUsage(device, stored))
        emitMessage(if (resumed) "已恢复进行中的蓝牙用水订单" else "蓝牙设备已开启，按实际用量计费")
    }

    private fun startBleShower(device: QzxyDeviceInfo, session: QzxySession) {
        val category = LifeCategory.SHOWER
        if (_uiState.value.qzxy.loading.any { it.startsWith("start_") || it.startsWith("stop_") } ||
            "usage_SHOWER" in _uiState.value.qzxy.loading
        ) return
        val key = "start_SHOWER"
        updateQzxy { it.copy(loading = it.loading + key, ble = it.ble.copy(error = null)) }
        viewModelScope.launch {
            var fallbackCloud = false
            try {
                val stored = _uiState.value.qzxy.bleSessions[device.snCode]
                when (val outcome = BleShowerController.openValve(bleTransport, qzxyRemote, device, session, stored)) {
                    is BleOpenOutcome.Opened -> applyBleOpened(device, session, outcome.session, resumed = false)
                    is BleOpenOutcome.Resumed -> applyBleOpened(device, session, outcome.session, resumed = true)
                    is BleOpenOutcome.Recovered -> {
                        updateUsage(category, device.macAddress, LifeUsageState.Idle)
                        updateQzxy { it.copy(ble = it.ble.copy(connected = false, error = null)) }
                        emitMessage(outcome.message)
                        viewModelScope.launch { syncQzxyData(announceSuccess = false, silent = true) }
                    }
                    is BleOpenOutcome.Unconfirmed -> {
                        if (isCurrentQzxySession(session)) {
                            // Keep the provisional session so a later refresh can resume/close if the valve did open.
                            updateQzxy {
                                it.copy(
                                    bleSessions = it.bleSessions + (device.snCode to outcome.session),
                                    ble = it.ble.copy(connected = false, error = outcome.message),
                                )
                            }
                            persistOnline()
                        }
                        emitMessage(outcome.message)
                    }
                    is BleOpenOutcome.Failed -> {
                        updateQzxy { it.copy(ble = it.ble.copy(connected = false, error = outcome.message)) }
                        emitMessage(outcome.message)
                    }
                    is BleOpenOutcome.NotBleDevice -> {
                        if (!isCurrentQzxySession(session)) return@launch
                        val updated = device.copy(blePreference = false)
                        updateQzxy { old ->
                            old.copy(
                                devices = old.devices.map { if (it.snCode == updated.snCode) updated else it },
                                usage = old.usage - category,
                                ble = old.ble.copy(connected = false, error = null),
                            )
                        }
                        persistOnline()
                        emitMessage("${outcome.message}，已切换为云端控制")
                        fallbackCloud = true
                    }
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (isSessionExpired(e)) {
                    expireQzxySession()
                    emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    val text = e.userMessage("蓝牙开阀失败")
                    updateQzxy { it.copy(ble = it.ble.copy(connected = false, error = text)) }
                    emitMessage(text)
                }
            } finally {
                updateQzxy {
                    it.copy(
                        loading = it.loading - key,
                        ble = it.ble.copy(connecting = false, connected = bleTransport.isReady),
                    )
                }
            }
            if (fallbackCloud && _uiState.value.qzxy.session?.loginCode == session.loginCode) {
                refreshLifeUsage(category)
            }
        }
    }

    private fun stopBleShower(device: QzxyDeviceInfo, mine: LifeUsageState.Mine) {
        val session = _uiState.value.qzxy.session ?: return
        val category = LifeCategory.SHOWER
        if (_uiState.value.qzxy.loading.any { it.startsWith("start_") || it.startsWith("stop_") }) return
        val key = "stop_SHOWER"
        updateQzxy { it.copy(loading = it.loading + key, ble = it.ble.copy(error = null)) }
        viewModelScope.launch {
            try {
                val stored = _uiState.value.qzxy.bleSessions[device.snCode]
                    ?: BleStoredSession(
                        snCode = device.snCode,
                        mac = BleShowerController.connectionMac(device),
                        protocolType = "",
                        randomNumber = "",
                        consumeDate = "",
                        orderNo = mine.order.orderNo.orEmpty(),
                        startedAtMs = mine.startedAtMs ?: System.currentTimeMillis(),
                    )
                when (val outcome = BleShowerController.closeAndSettle(bleTransport, qzxyRemote, stored, session)) {
                    is BleSettleOutcome.Completed -> {
                        runCatching { bleTransport.disconnect() }
                        if (!isCurrentQzxySession(session)) return@launch
                        updateQzxy {
                            it.copy(
                                bleSessions = it.bleSessions - device.snCode,
                                ble = it.ble.copy(connected = false, error = null),
                            )
                        }
                        persistOnline()
                        updateUsage(category, device.macAddress, LifeUsageState.Idle)
                        emitMessage("蓝牙洗澡已结束，本次消费以账单为准")
                        viewModelScope.launch { syncQzxyData(announceSuccess = false, silent = true) }
                    }
                    is BleSettleOutcome.PartialSettlement -> {
                        runCatching { bleTransport.disconnect() }
                        if (!isCurrentQzxySession(session)) return@launch
                        updateQzxy {
                            it.copy(
                                bleSessions = it.bleSessions - device.snCode,
                                ble = it.ble.copy(connected = false, error = null),
                            )
                        }
                        persistOnline()
                        updateUsage(category, device.macAddress, LifeUsageState.Idle)
                        emitMessage(outcome.message)
                        viewModelScope.launch { syncQzxyData(announceSuccess = false, silent = true) }
                    }
                    is BleSettleOutcome.CloseFailed -> {
                        if (!isCurrentQzxySession(session)) return@launch
                        updateQzxy { it.copy(ble = it.ble.copy(connected = bleTransport.isReady, error = outcome.message)) }
                        emitMessage(outcome.message)
                    }
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (isSessionExpired(e)) {
                    expireQzxySession()
                    emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    val text = e.userMessage("结束蓝牙用水失败，请重试")
                    updateQzxy { it.copy(ble = it.ble.copy(error = text)) }
                    emitMessage(text)
                }
            } finally {
                updateQzxy {
                    it.copy(
                        loading = it.loading - key,
                        ble = it.ble.copy(connected = bleTransport.isReady),
                    )
                }
            }
        }
    }

    fun startLifeWater(category: LifeCategory) {
        val state = _uiState.value
        val session = state.qzxy.session ?: return
        val device = state.qzxy.selectedDevice(category) ?: return
        if (state.qzxy.loading.any { it.startsWith("start_") || it.startsWith("stop_") } || "start_${category.name}" in state.qzxy.loading) return
        if (!device.belongsToProject(session.projectId)) {
            emitMessage("该设备属于其他校园项目，请重新扫码该设备以自动切换项目后重试")
            return
        }
        if (category == LifeCategory.SHOWER && device.shouldUseBluetooth) {
            startBleShower(device, session)
            return
        }
        val key = "start_${category.name}"
        updateQzxy { it.copy(loading = it.loading + key) }
        viewModelScope.launch {
            try {
                val existing = qzxyRemote.queryUsing(session, device.snCode)
                if (existing != null) {
                    updateUsage(category, device.macAddress, usageFromOrder(existing, _uiState.value.qzxy.usage[category]))
                    emitMessage(
                        if (existing.orderNo != null && existing.isOwner == true) "设备已有进行中的订单，未重复开阀"
                        else "设备正在被他人使用，未开阀",
                    )
                    return@launch
                }
                val result = QzxyController.startWaterAndConfirm(qzxyRemote, session, device.snCode)
                val mine = LifeUsageState.Mine(
                    order = QzxyUsingOrder(
                        orderNo = result.orderNo,
                        state = result.state,
                        snCode = device.snCode,
                        isOwner = true,
                        preDeductMoneyRaw = result.preDeductMoneyRaw,
                    ),
                    startedAtMs = System.currentTimeMillis(),
                    preDeductMoneyRaw = result.preDeductMoneyRaw,
                    autoDisConSeconds = result.autoDisConSeconds,
                )
                updateUsage(category, device.macAddress, mine)
                emitMessage("${category.label}已开启，订单号 ${result.orderNo}")
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (isSessionExpired(e)) {
                    expireQzxySession()
                    emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    emitMessage(e.userMessage("开启失败"))
                }
            } finally {
                updateQzxy { it.copy(loading = it.loading - key) }
            }
        }
    }

    fun stopLifeWater(category: LifeCategory) {
        val state = _uiState.value
        val session = state.qzxy.session ?: return
        val device = state.qzxy.selectedDevice(category) ?: return
        val mine = state.qzxy.usage[category] as? LifeUsageState.Mine
        if (mine == null) {
            emitMessage("没有可结束的订单，请先刷新状态")
            refreshLifeUsage(category)
            return
        }
        if (category == LifeCategory.SHOWER && device.shouldUseBluetooth) {
            stopBleShower(device, mine)
            return
        }
        val orderNo = mine.order.orderNo
        if (orderNo.isNullOrBlank()) {
            emitMessage("缺少订单号，已刷新设备状态")
            refreshLifeUsage(category)
            return
        }
        if (state.qzxy.loading.any { it.startsWith("start_") || it.startsWith("stop_") }) return
        val key = "stop_${category.name}"
        updateQzxy { it.copy(loading = it.loading + key) }
        viewModelScope.launch {
            try {
                val outcome = QzxyController.stopAndSettle(qzxyRemote, session, device.snCode, orderNo)
                if (outcome.closedConfirmed) {
                    updateUsage(category, device.macAddress, LifeUsageState.Idle)
                    val consume = outcome.consume
                    val message = when {
                        consume == null -> "${category.label}已结束，结算结果同步中"
                        consume.amountYuan > 0.0 -> "${category.label}已结束，本次消费 ¥${formatMoney(consume.amountYuan)}"
                        else -> "${category.label}已结束，结算金额待服务端确认"
                    }
                    emitMessage(message)
                    viewModelScope.launch { syncQzxyData(announceSuccess = false, silent = true) }
                } else {
                    emitMessage("关阀请求已发送，但设备状态尚未确认，请稍后重试，勿直接离开")
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (isSessionExpired(e)) {
                    expireQzxySession()
                    emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    emitMessage(e.userMessage("结束用水失败，请重试"))
                }
            } finally {
                updateQzxy { it.copy(loading = it.loading - key) }
            }
        }
    }

    // ---------------------------------------------------------------------
    // Washers
    // ---------------------------------------------------------------------

    private fun finishWasherBusy(tag: String) {
        updateQzxy { old ->
            old.copy(washer = if (old.washer.busy == tag) old.washer.copy(busy = null) else old.washer)
        }
        syncDeviceReminders()
    }

    fun refreshWasher(announce: Boolean = false) {
        val state = _uiState.value
        val session = state.qzxy.session ?: return
        val device = state.qzxy.selectedDevice(LifeCategory.WASHER) ?: return
        if (state.qzxy.washer.busy != null) return
        updateQzxy { it.copy(washer = it.washer.copy(busy = "refresh")) }
        viewModelScope.launch {
            try {
                val snapshot = QzxyController.refreshWasher(qzxyRemote, session, device)
                updateQzxy { old ->
                    if (old.selectedDevice(LifeCategory.WASHER)?.macAddress != device.macAddress) old
                    else old.copy(
                        washer = old.washer.copy(
                            ownStatus = snapshot.ownStatus,
                            lastOrder = snapshot.lastOrder,
                            refreshedAtMs = System.currentTimeMillis(),
                        ),
                    )
                }
                if (announce) emitMessage("洗衣机状态已更新")
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (isSessionExpired(e)) {
                    expireQzxySession()
                    emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    emitMessage(e.userMessage("洗衣机状态查询失败"))
                }
            } finally {
                finishWasherBusy("refresh")
            }
        }
    }

    fun loadWasherModes() {
        val state = _uiState.value
        val session = state.qzxy.session ?: return
        val device = state.qzxy.selectedDevice(LifeCategory.WASHER) ?: return
        if (state.qzxy.washer.busy != null) return
        val smallTypeId = device.smallTypeId
        if (smallTypeId == null || smallTypeId <= 0) {
            emitMessage("该洗衣机缺少机型信息，无法读取洗衣模式")
            return
        }
        updateQzxy { it.copy(washer = it.washer.copy(busy = "modes")) }
        viewModelScope.launch {
            try {
                val modes = qzxyRemote.washerModes(session, smallTypeId)
                updateQzxy { old ->
                    if (old.selectedDevice(LifeCategory.WASHER)?.macAddress != device.macAddress) old
                    else old.copy(washer = old.washer.copy(modes = modes, modesDeviceKey = device.macAddress))
                }
                if (modes.isEmpty()) emitMessage("未获取到可用洗衣模式，该机型可能需要使用官方 App")
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (isSessionExpired(e)) {
                    expireQzxySession()
                    emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    emitMessage(e.userMessage("洗衣模式加载失败"))
                }
            } finally {
                finishWasherBusy("modes")
            }
        }
    }

    fun startWasher(mode: WasherMode) {
        val state = _uiState.value
        val session = state.qzxy.session ?: return
        val device = state.qzxy.selectedDevice(LifeCategory.WASHER) ?: return
        if (state.qzxy.washer.busy != null) return
        updateQzxy { it.copy(washer = it.washer.copy(busy = "start")) }
        viewModelScope.launch {
            try {
                when (val outcome = QzxyController.startWasherAndConfirm(qzxyRemote, session, device, mode)) {
                    is WasherStartOutcome.OccupiedByOthers -> emitMessage(outcome.message)
                    is WasherStartOutcome.Started -> {
                        val now = System.currentTimeMillis()
                        val status = outcome.status?.takeIf { it.looksActive } ?: WasherStatus(
                            isOwner = true,
                            modeName = mode.name,
                            modeTimeSeconds = mode.durationSeconds,
                            remainingSeconds = mode.durationSeconds,
                            orderKey = outcome.orderKey,
                            liquidOrderStatus = 0,
                        )
                        updateQzxy { old ->
                            old.copy(
                                washer = old.washer.copy(
                                    ownStatus = status,
                                    lastOrder = null,
                                    refreshedAtMs = now,
                                ),
                            )
                        }
                        emitMessage(if (outcome.confirmed) "洗衣机已启动" else "启动请求已提交，请稍后刷新确认")
                    }
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (isSessionExpired(e)) {
                    expireQzxySession()
                    emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    emitMessage(e.userMessage("启动洗衣机失败"))
                }
            } finally {
                finishWasherBusy("start")
            }
        }
    }

    // ---------------------------------------------------------------------
    // Hairdryer (cloud-only, modeOrder + downRateResult + consumeResult)
    // ---------------------------------------------------------------------

    private fun finishHairdryerBusy(tag: String) {
        updateQzxy { old ->
            if (old.hairdryer.busy == tag) old.copy(hairdryer = old.hairdryer.copy(busy = null)) else old
        }
        syncDeviceReminders()
    }

    fun refreshHairdryer(announce: Boolean = false) {
        val state = _uiState.value
        val session = state.qzxy.session ?: return
        val device = state.qzxy.selectedDevice(LifeCategory.HAIR_DRYER) ?: return
        if (state.qzxy.hairdryer.busy != null) return
        if (device.isBle == true) {
            if (announce) emitMessage("蓝牙直连吹风机暂未验证，请使用联网吹风机")
            return
        }
        val existing = state.qzxy.hairdryer.order
        val hadLocalOrder = existing?.isActive == true
        updateQzxy { it.copy(hairdryer = it.hairdryer.copy(busy = "refresh")) }
        viewModelScope.launch {
            try {
                val now = System.currentTimeMillis()
                val snapshot = QzxyController.refreshHairdryer(
                    remote = qzxyRemote,
                    session = session,
                    device = device,
                    existing = existing,
                    nowMs = now,
                )
                if (!isCurrentQzxySession(session) ||
                    _uiState.value.qzxy.selectedDevice(LifeCategory.HAIR_DRYER)?.snCode != device.snCode
                ) {
                    return@launch
                }
                // queryUsing may legitimately return null for hairdryers; never drop a locally known
                // active order merely because the server did not report one.
                val nextOrder = snapshot.order ?: if (snapshot.completedConsume == null && hadLocalOrder) {
                    existing?.copy(refreshedAtMs = now)
                } else {
                    null
                }
                updateQzxy { old ->
                    old.copy(
                        hairdryer = old.hairdryer.copy(
                            order = nextOrder,
                            refreshedAtMs = now,
                        ),
                    )
                }
                val consume = snapshot.completedConsume
                if (consume != null && hadLocalOrder) {
                    emitMessage("吹风已结束，本次消费 ¥${formatMoney(consume.amountYuan)}")
                } else if (announce) {
                    emitMessage(
                        when {
                            nextOrder != null -> "吹风机状态已更新"
                            snapshot.completedConsume != null -> "吹风机空闲"
                            else -> "吹风机空闲，可开始吹风"
                        },
                    )
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (isSessionExpired(e)) {
                    expireQzxySession()
                    emitMessage("趣智校园登录已失效，请重新登录")
                } else if (announce) {
                    emitMessage(e.userMessage("吹风机状态查询失败"))
                }
            } finally {
                finishHairdryerBusy("refresh")
            }
        }
    }

    fun loadHairdryerModes(force: Boolean = false) {
        val state = _uiState.value
        val session = state.qzxy.session ?: return
        val device = state.qzxy.selectedDevice(LifeCategory.HAIR_DRYER) ?: return
        if (state.qzxy.hairdryer.busy != null) return
        if (device.isBle == true) {
            emitMessage("蓝牙直连吹风机暂未验证，请使用联网吹风机")
            return
        }
        val key = "${device.snCode}|${device.deviceId}|${device.smallTypeId}"
        val hairdryer = state.qzxy.hairdryer
        if (!force && hairdryer.modesDeviceKey == key && hairdryer.modes.isNotEmpty()) return
        updateQzxy { it.copy(hairdryer = it.hairdryer.copy(busy = "modes")) }
        viewModelScope.launch {
            try {
                val modes = qzxyRemote.hairdryerModes(session, device)
                if (!isCurrentQzxySession(session) ||
                    _uiState.value.qzxy.selectedDevice(LifeCategory.HAIR_DRYER)?.snCode != device.snCode
                ) {
                    return@launch
                }
                updateQzxy { old ->
                    old.copy(
                        hairdryer = old.hairdryer.copy(
                            modes = modes,
                            modesDeviceKey = key,
                        ),
                    )
                }
                if (modes.isEmpty()) emitMessage("未获取到可用吹风套餐，该机型可能需要使用官方 App")
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (isSessionExpired(e)) {
                    expireQzxySession()
                    emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    emitMessage(e.userMessage("吹风套餐加载失败"))
                }
            } finally {
                finishHairdryerBusy("modes")
            }
        }
    }

    fun startHairdryer(mode: WasherMode) {
        val state = _uiState.value
        val session = state.qzxy.session ?: return
        val device = state.qzxy.selectedDevice(LifeCategory.HAIR_DRYER) ?: return
        if (state.qzxy.hairdryer.busy != null) return
        if (state.qzxy.hairdryer.order?.isActive == true) {
            emitMessage("已有进行中的吹风订单，请先结束或刷新状态")
            return
        }
        if (device.isBle == true) {
            emitMessage("蓝牙直连吹风机暂未验证，请使用联网吹风机")
            return
        }
        updateQzxy { it.copy(hairdryer = it.hairdryer.copy(busy = "start")) }
        viewModelScope.launch {
            try {
                val outcome = QzxyController.startHairdryerAndConfirm(qzxyRemote, session, device, mode)
                if (!isCurrentQzxySession(session) ||
                    _uiState.value.qzxy.selectedDevice(LifeCategory.HAIR_DRYER)?.snCode != device.snCode
                ) {
                    return@launch
                }
                val now = System.currentTimeMillis()
                val order = HairdryerOrder(
                    orderNo = outcome.orderNo,
                    modeName = outcome.status?.modeName?.takeIf { it.isNotBlank() } ?: mode.name,
                    modeId = mode.modeId,
                    modeTimeSeconds = mode.durationSeconds,
                    priceYuan = mode.priceYuan,
                    preDeductMoneyRaw = outcome.status?.preDeductMoneyRaw,
                    startedAtMs = now,
                    refreshedAtMs = now,
                    confirmed = outcome.confirmed,
                )
                updateQzxy { old ->
                    old.copy(
                        hairdryer = old.hairdryer.copy(
                            order = order,
                            refreshedAtMs = now,
                        ),
                    )
                }
                emitMessage(
                    if (outcome.confirmed) {
                        "吹风机已启动：${order.modeName}"
                    } else {
                        "启动请求已提交，但尚未确认订单；请稍后刷新状态，勿重复下单"
                    },
                )
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (isSessionExpired(e)) {
                    expireQzxySession()
                    emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    emitMessage(e.userMessage("启动吹风机失败"))
                }
            } finally {
                finishHairdryerBusy("start")
            }
        }
    }

    fun stopHairdryer() {
        val state = _uiState.value
        val session = state.qzxy.session ?: return
        val device = state.qzxy.selectedDevice(LifeCategory.HAIR_DRYER) ?: return
        val order = state.qzxy.hairdryer.order ?: return
        if (state.qzxy.hairdryer.busy != null) return
        if (device.isBle == true) {
            emitMessage("蓝牙直连吹风机暂未验证，请使用联网吹风机")
            return
        }
        if (order.orderNo.isBlank()) {
            emitMessage("订单号尚未确认，请先刷新状态，勿重复操作")
            refreshHairdryer(announce = true)
            return
        }
        updateQzxy { it.copy(hairdryer = it.hairdryer.copy(busy = "stop")) }
        viewModelScope.launch {
            try {
                // Do not treat query/rateOrder/using as stop confirmation for hairdryers; consumeResult is authoritative.
                val outcome = QzxyController.stopHairdryerAndConfirm(
                    remote = qzxyRemote,
                    session = session,
                    device = device,
                    orderNo = order.orderNo,
                )
                if (!isCurrentQzxySession(session) ||
                    _uiState.value.qzxy.selectedDevice(LifeCategory.HAIR_DRYER)?.snCode != device.snCode
                ) {
                    return@launch
                }
                if (outcome.closedConfirmed) {
                    updateQzxy { old ->
                        old.copy(
                            hairdryer = old.hairdryer.copy(
                                order = null,
                                refreshedAtMs = System.currentTimeMillis(),
                            ),
                        )
                    }
                    val amount = outcome.consume?.amountYuan
                    emitMessage(
                        if (amount != null) {
                            "吹风已结束，本次消费 ¥${formatMoney(amount)}"
                        } else {
                            "吹风已结束"
                        },
                    )
                    refreshQzxy()
                } else {
                    emitMessage("关停请求已提交，但尚未确认结算；请稍后刷新状态，勿重复操作")
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (isSessionExpired(e)) {
                    expireQzxySession()
                    emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    emitMessage(e.userMessage("结束吹风失败"))
                }
            } finally {
                finishHairdryerBusy("stop")
            }
        }
    }

    // ---------------------------------------------------------------------
    // Campus card (一卡通) and recharge
    // ---------------------------------------------------------------------

    fun openCampusCard() {
        if (_uiState.value.qzxy.session == null) {
            openDetail(DetailRoute.BindQzxy)
        } else {
            openDetail(DetailRoute.CampusCard)
        }
    }

    fun refreshCampusCardIfNeeded() {
        val qzxy = _uiState.value.qzxy
        if (qzxy.isLoggedIn && !qzxy.campusCardLoaded && "campus" !in qzxy.loading && "sync" !in qzxy.loading) {
            refreshCampusCard(announce = false)
        }
    }

    fun refreshCampusCard(announce: Boolean = false) {
        val state = _uiState.value
        val session = state.qzxy.session ?: return
        if ("campus" in state.qzxy.loading) return
        updateQzxy { it.copy(loading = it.loading + "campus") }
        viewModelScope.launch {
            try {
                val card = qzxyRemote.campusCardInfo(session)
                if (!isCurrentQzxySession(session)) return@launch
                updateQzxy {
                    it.copy(campusCard = card, campusCardLoaded = true, campusCardError = null)
                }
                if (announce) emitMessage("一卡通余额已更新")
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isCurrentQzxySession(session)) return@launch
                if (isSessionExpired(e)) {
                    expireQzxySession()
                    emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    updateQzxy {
                        it.copy(
                            campusCardLoaded = true,
                            campusCardError = e.userMessage("一卡通余额查询失败"),
                        )
                    }
                    if (announce) emitMessage(e.userMessage("一卡通余额查询失败"))
                }
            } finally {
                updateQzxy { it.copy(loading = it.loading - "campus") }
            }
        }
    }

    fun loadRechargeOptions(force: Boolean = false) {
        val state = _uiState.value
        val session = state.qzxy.session ?: return
        val recharge = state.qzxy.recharge
        if (recharge.loading) return
        if (recharge.loaded && !force) return
        updateQzxy { it.copy(recharge = it.recharge.copy(loading = true, error = null)) }
        viewModelScope.launch {
            try {
                val (options, packages) = coroutineScope {
                    val optionsDeferred = async { qzxyRemote.rechargeOptions(session) }
                    val packagesDeferred = async { qzxyRemote.rechargePackages(session) }
                    optionsDeferred.await() to packagesDeferred.await()
                }
                if (!isCurrentQzxySession(session)) return@launch
                val channels = options.channels
                val previous = _uiState.value.qzxy.recharge
                val selectedChannel = previous.selectedChannel?.takeIf { it in channels }
                    ?: channels.firstOrNull { it == QzxyRechargeChannel.CAMPUS }
                    ?: channels.firstOrNull { it == QzxyRechargeChannel.ALIPAY }
                    ?: channels.firstOrNull()
                val selectedPackageId = previous.selectedPackageId
                    ?.takeIf { id -> packages.any { it.typeId == id } }
                    ?: packages.firstOrNull()?.typeId
                updateQzxy {
                    it.copy(
                        recharge = it.recharge.copy(
                            loaded = true,
                            loading = false,
                            channels = channels,
                            packages = packages,
                            selectedChannel = selectedChannel,
                            selectedPackageId = selectedPackageId,
                            noSaveMessage = options.notice,
                            error = when {
                                channels.isEmpty() -> "本校暂未在趣智校园开通可用的在线充值通道"
                                packages.isEmpty() -> "暂时没有可选充值金额，请稍后重试"
                                else -> null
                            },
                        ),
                    )
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isCurrentQzxySession(session)) return@launch
                if (isSessionExpired(e)) {
                    expireQzxySession()
                    emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    updateQzxy {
                        it.copy(
                            recharge = it.recharge.copy(
                                loaded = true,
                                loading = false,
                                error = e.userMessage("读取充值信息失败"),
                            ),
                        )
                    }
                }
            }
        }
    }

    fun selectRechargeChannel(channel: QzxyRechargeChannel) {
        updateQzxy { old ->
            val r = old.recharge
            if (r.busy || r.awaitingConfirmation || channel !in r.channels) old
            else old.copy(recharge = r.copy(selectedChannel = channel, error = null, notice = null))
        }
    }

    fun selectRechargePackage(typeId: Long) {
        updateQzxy { old ->
            val r = old.recharge
            if (r.busy || r.awaitingConfirmation || r.packages.none { it.typeId == typeId }) old
            else old.copy(recharge = r.copy(selectedPackageId = typeId, error = null, notice = null))
        }
    }

    fun submitRecharge() {
        val state = _uiState.value
        val session = state.qzxy.session ?: return
        val r = state.qzxy.recharge
        if (!r.canSubmit) return
        val channel = r.selectedChannel ?: return
        val pkg = r.selectedPackage ?: return
        val amount = QzxyRechargeProtocol.normalizeAmount(pkg.amount)
            ?: run {
                updateQzxy { it.copy(recharge = it.recharge.copy(error = "充值金额无效，请重新选择")) }
                return
            }
        updateQzxy { it.copy(recharge = it.recharge.copy(placing = true, error = null, notice = null)) }
        viewModelScope.launch {
            try {
                val order = qzxyRemote.createRecharge(session, channel, amount)
                if (!isCurrentQzxySession(session)) return@launch
                val id = ++paymentRequestSeq
                when (order) {
                    is QzxyRechargeOrder.Alipay -> {
                        activePaymentRequestId = id
                        updateQzxy {
                            it.copy(
                                recharge = it.recharge.copy(
                                    placing = false,
                                    paying = true,
                                    awaitingConfirmation = false,
                                    notice = "正在打开支付宝…",
                                    paymentLaunch = QzxyPaymentLaunch.Alipay(id, order.orderInfo),
                                ),
                            )
                        }
                    }
                    is QzxyRechargeOrder.Browser -> {
                        updateQzxy {
                            it.copy(
                                recharge = it.recharge.copy(
                                    placing = false,
                                    paying = false,
                                    awaitingConfirmation = true,
                                    notice = if (channel == QzxyRechargeChannel.CAMPUS) {
                                        "已打开校园卡充值页，完成支付后返回并刷新余额"
                                    } else {
                                        "已打开聚合收银台，完成支付后返回并刷新余额"
                                    },
                                    paymentLaunch = QzxyPaymentLaunch.Browser(
                                        requestId = id,
                                        url = order.url,
                                        campusChannel = channel == QzxyRechargeChannel.CAMPUS,
                                    ),
                                ),
                            )
                        }
                    }
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isCurrentQzxySession(session)) return@launch
                if (isSessionExpired(e)) {
                    expireQzxySession()
                    emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    updateQzxy {
                        it.copy(
                            recharge = it.recharge.copy(
                                placing = false,
                                error = e.userMessage("创建充值订单失败"),
                            ),
                        )
                    }
                }
            }
        }
    }

    fun ackPaymentLaunch(requestId: Long) {
        updateQzxy { old ->
            if (old.recharge.paymentLaunch?.requestId == requestId) {
                old.copy(recharge = old.recharge.copy(paymentLaunch = null))
            } else {
                old
            }
        }
    }

    fun notifyPaymentOpenFailed(requestId: Long, message: String) {
        if (activePaymentRequestId == requestId) activePaymentRequestId = null
        updateQzxy { old ->
            val r = old.recharge
            if (r.paymentLaunch?.requestId == requestId || r.paying || r.awaitingConfirmation) {
                old.copy(
                    recharge = r.copy(
                        paymentLaunch = null,
                        paying = false,
                        awaitingConfirmation = false,
                        placing = false,
                        error = message,
                        notice = null,
                    ),
                )
            } else {
                old
            }
        }
    }

    fun completeAlipayPayment(requestId: Long, resultStatus: String?) {
        if (activePaymentRequestId != requestId) return
        activePaymentRequestId = null
        val result = QzxyAlipayResult.fromCode(resultStatus)
        updateQzxy { old ->
            old.copy(
                recharge = old.recharge.copy(
                    paying = false,
                    placing = false,
                    awaitingConfirmation = false,
                    paymentLaunch = old.recharge.paymentLaunch?.takeUnless { it.requestId == requestId },
                    notice = result.notice,
                    error = if (result == QzxyAlipayResult.FAILED) result.notice else old.recharge.error,
                ),
            )
        }
        refreshAfterRecharge()
    }

    /** Never credits a local balance: just asks the server for the real numbers again. */
    fun refreshAfterRecharge() {
        activePaymentRequestId = null
        updateQzxy { old ->
            val r = old.recharge
            if (!r.paying && !r.awaitingConfirmation && !r.placing) old
            else old.copy(
                recharge = r.copy(
                    paying = false,
                    awaitingConfirmation = false,
                    placing = false,
                    paymentLaunch = null,
                ),
            )
        }
        if (_uiState.value.qzxy.session != null) refreshQzxy()
    }

    // ---------------------------------------------------------------------
    // 智慧校园一卡通（ykt.slu.edu.cn）：独立账号、余额与充值
    // ---------------------------------------------------------------------

    private fun Throwable.isYktSessionExpired(): Boolean =
        this is OnlineException && sessionExpired

    fun clearYktAuthError() {
        updateYkt { it.copy(authError = null, sessionExpired = false) }
    }

    private fun expireYktSession() {
        val old = _uiState.value.ykt
        val account = old.lastAccount.ifBlank { old.session?.workNo.orEmpty() }
        updateState {
            it.copy(
                ykt = YktUiState(
                    lastAccount = account,
                    sessionExpired = true,
                    authError = "一卡通登录已失效，请重新登录",
                ),
            )
        }
        runCatching { ReminderScheduler.resetLowBalanceDay(appContext) }
        persistOnline()
    }

    /** Logs in with the school's 智慧校园一卡通 account. The password is never persisted. */
    fun submitYktLogin(accountInput: String, password: String) {
        val account = accountInput.trim()
        if (account.isEmpty()) {
            updateYkt { it.copy(authError = "请输入学号 / 工号") }
            return
        }
        if (password.isBlank()) {
            updateYkt { it.copy(authError = "请输入一卡通登录密码") }
            return
        }
        if ("auth" in _uiState.value.ykt.loading) return
        updateYkt {
            it.copy(
                loading = it.loading + "auth",
                authError = null,
                error = null,
                notice = null,
                sessionExpired = false,
            )
        }
        viewModelScope.launch {
            try {
                val session = yktRemote.login(YktDefaults.SCHOOL_NO, account, password)
                updateState { state ->
                    state.copy(
                        ykt = YktUiState(
                            session = session,
                            lastAccount = session.workNo.ifBlank { account },
                        ),
                    )
                }
                persistOnline()
                emitMessage("一卡通登录成功")
                refreshYktBalance(announce = false)
                loadYktChannels()
                loadYktTrades()
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                updateYkt {
                    it.copy(
                        loading = it.loading - "auth",
                        authError = e.userMessage("登录失败，请检查学号和密码"),
                    )
                }
            }
        }
    }

    fun logoutYkt() {
        val old = _uiState.value.ykt
        val account = old.lastAccount.ifBlank { old.session?.workNo.orEmpty() }
        updateState { it.copy(ykt = YktUiState(lastAccount = account)) }
        runCatching { ReminderScheduler.resetLowBalanceDay(appContext) }
        persistOnline()
        emitMessage("已退出一卡通登录")
    }

    /**
     * Re-reads the real wallet balances. Never edits balances locally.
     * When a pending payment is visible, a higher 大钱包 balance confirms arrival
     * and closes the payment WebView / waiting banner.
     */
    fun refreshYktBalance(announce: Boolean = false, afterPayment: Boolean = false) {
        val state = _uiState.value
        val session = state.ykt.session ?: return
        if ("balance" in state.ykt.loading) return
        val previousWallet = state.ykt.balance?.wallet0Cents
        updateYkt { it.copy(loading = it.loading + "balance", balanceError = null) }
        viewModelScope.launch {
            try {
                val balance = yktRemote.balance(session)
                if (_uiState.value.ykt.session?.token != session.token) return@launch
                val newWallet = balance?.wallet0Cents
                val increased = previousWallet != null && newWallet != null && newWallet > previousWallet
                updateYkt {
                    it.copy(
                        loading = it.loading - "balance",
                        balance = balance ?: it.balance,
                        balanceLoaded = true,
                        balanceError = if (balance == null) "暂未获取到一卡通余额数据" else null,
                        balanceUpdatedAtMs = System.currentTimeMillis(),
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
                maybeNotifyYktLowBalance((_uiState.value.ykt.balance ?: balance)?.wallet0Cents)
                if (increased) loadYktTrades(force = true)
                if (increased) {
                    emitMessage("充值已到账，大钱包余额 ${newWallet?.let(::formatCentsYuan)}")
                } else if (announce) {
                    emitMessage(
                        when {
                            balance == null -> "暂未获取到一卡通余额"
                            afterPayment -> "已刷新余额，暂未看到余额变化"
                            else -> "一卡通余额已更新"
                        },
                    )
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (_uiState.value.ykt.session?.token != session.token) return@launch
                if (e.isYktSessionExpired()) {
                    expireYktSession()
                    emitMessage("一卡通登录已失效，请重新登录")
                } else {
                    updateYkt {
                        it.copy(
                            loading = it.loading - "balance",
                            balanceLoaded = true,
                            balanceError = e.userMessage("一卡通余额查询失败"),
                        )
                    }
                    if (announce) emitMessage(e.userMessage("一卡通余额查询失败"))
                }
            }
        }
    }

    fun loadYktChannels(force: Boolean = false) {
        val state = _uiState.value
        val session = state.ykt.session ?: return
        val y = state.ykt
        if ("channels" in y.loading) return
        if (y.channelsLoaded && !force) return
        updateYkt { it.copy(loading = it.loading + "channels", channelsError = null) }
        viewModelScope.launch {
            try {
                val channels = yktRemote.payChannels(session)
                if (_uiState.value.ykt.session?.token != session.token) return@launch
                updateYkt {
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
                if (_uiState.value.ykt.session?.token != session.token) return@launch
                if (e.isYktSessionExpired()) {
                    expireYktSession()
                    emitMessage("一卡通登录已失效，请重新登录")
                } else {
                    updateYkt {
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

    fun selectYktAmount(raw: String) {
        updateYkt { y ->
            if (y.busy || y.awaitingPayment) y
            else y.copy(amountInput = YktProtocol.filterAmountInput(raw), error = null, notice = null)
        }
    }

    fun selectYktChannel(channel: YktPayChannel) {
        updateYkt { y ->
            if (y.busy || y.awaitingPayment || y.channels.none { it.channelName == channel.channelName }) y
            else y.copy(selectedChannelName = channel.channelName, error = null, notice = null)
        }
    }

    /** Creates an official school recharge order; the returned URL is opened in our in-app payment WebView. */
    fun submitYktRecharge() {
        val state = _uiState.value
        val session = state.ykt.session ?: return
        val y = state.ykt
        if (y.busy || y.awaitingPayment || y.paymentUrl != null) return
        val channel = y.selectedChannel
        if (channel == null) {
            updateYkt { it.copy(error = "请选择充值方式") }
            return
        }
        val cents = y.amountCents
        if (cents == null) {
            updateYkt { it.copy(error = "请输入正确的充值金额，最多两位小数") }
            return
        }
        updateYkt { it.copy(placing = true, error = null, notice = "正在创建充值订单…") }
        viewModelScope.launch {
            try {
                val url = yktRemote.createRecharge(session, channel, cents)
                if (_uiState.value.ykt.session?.token != session.token) return@launch
                updateYkt {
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
                if (_uiState.value.ykt.session?.token != session.token) return@launch
                if (e.isYktSessionExpired()) {
                    expireYktSession()
                    emitMessage("一卡通登录已失效，请重新登录")
                } else {
                    updateYkt {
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

    /** Back from the in-app payment WebView: keep waiting for confirmation without creating another order. */
    fun dismissYktPayment() {
        val y = _uiState.value.ykt
        if (y.paymentUrl == null) return
        updateYkt {
            it.copy(
                paymentUrl = null,
                awaitingPayment = true,
                notice = "支付完成后请点击「我已完成支付，刷新余额」确认到账",
            )
        }
    }

    /** Alipay is handed off to the official Alipay app: stop showing the in-app payment WebView and wait for the server balance. */
    fun markYktPaymentHandedOff(notice: String) {
        updateYkt { y ->
            if (y.paymentUrl == null) y
            else y.copy(
                paymentUrl = null,
                awaitingPayment = true,
                notice = notice,
                error = null,
            )
        }
    }

    fun dismissYktAwaitingPayment() {
        updateYkt { y ->
            if (y.paymentUrl != null) y
            else y.copy(awaitingPayment = false, paymentChannelName = null, notice = null, error = null)
        }
    }

    fun refreshYktAfterPayment() {
        refreshYktBalance(announce = true, afterPayment = true)
    }

    /** Called from the Activity lifecycle ON_RESUME to re-check a pending one-card payment. */
    fun onYktAppResumed() {
        val y = _uiState.value.ykt
        if (y.isLoggedIn && (y.awaitingPayment || y.paymentUrl != null) && "balance" !in y.loading) {
            refreshYktBalance(announce = false, afterPayment = false)
        }
    }

    /** Loads `/api/user/tradeinfolist` for the chosen window (7/30/90 days) and aggregates spending/recharge. */
    fun loadYktTrades(force: Boolean = false) {
        val state = _uiState.value
        val session = state.ykt.session ?: return
        val y = state.ykt
        if ("trades" in y.loading) return
        if (!force && y.tradesLoaded) return
        val days = y.tradesDays
        updateYkt { it.copy(loading = it.loading + "trades", tradesError = null, tradesLoaded = false) }
        viewModelScope.launch {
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
                if (_uiState.value.ykt.session?.token != session.token) return@launch
                updateYkt {
                    it.copy(
                        loading = it.loading - "trades",
                        trades = all,
                        tradesTotal = total,
                        tradesLoaded = true,
                        tradesError = null,
                    )
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (_uiState.value.ykt.session?.token != session.token) return@launch
                if (e.isYktSessionExpired()) {
                    expireYktSession()
                    emitMessage("一卡通登录已失效，请重新登录")
                } else {
                    updateYkt {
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

    fun selectYktTradeDays(days: Int) {
        val normalized = days.takeIf { it in listOf(7, 30, 90, 180) } ?: 30
        val y = _uiState.value.ykt
        if ("trades" in y.loading) return
        if (y.tradesDays == normalized && y.tradesLoaded && y.tradesError == null) return
        updateYkt {
            it.copy(
                tradesDays = normalized,
                trades = emptyList(),
                tradesTotal = 0,
                tradesLoaded = false,
                tradesError = null,
            )
        }
        loadYktTrades(force = true)
    }

    // ---------------------------------------------------------------------
    // 本地提醒（上课 / 设备结束 / 一卡通低余额）
    // ---------------------------------------------------------------------

    fun updateReminderSettings(settings: ReminderSettings) {
        val normalized = ReminderPlanner.normalize(settings)
        updateState { it.copy(reminders = normalized) }
        store.saveReminderSettings(normalized)
        syncPeriodicFeatures()
        if (normalized.lowBalanceReminderEnabled) {
            maybeNotifyYktLowBalance(_uiState.value.ykt.balance?.wallet0Cents)
        }
    }

    /** Called by Compose when timetable/balances/preferences change and once on app start. */
    fun syncPeriodicFeatures() {
        val state = _uiState.value
        runCatching {
            val currentWeek = state.xqe.week?.takeIf { it.week == state.xqe.currentWeek }
            ReminderScheduler.applyClassReminders(appContext, state.reminders, currentWeek, state.xqe.periodTimes)
        }
        syncDeviceReminders()
    }

    private fun syncDeviceReminders() {
        val state = _uiState.value
        runCatching {
            val settings = state.reminders
            val washer = state.qzxy.washer.ownStatus?.takeIf { it.isRunning }
            if (settings.deviceReminderEnabled && washer != null) {
                val endAt = (state.qzxy.washer.refreshedAtMs ?: System.currentTimeMillis()) +
                    washer.remainingSeconds.coerceAtLeast(0) * 1000L
                ReminderScheduler.scheduleDeviceReminder(
                    appContext,
                    settings,
                    DeviceKind.WASHER,
                    endAt,
                    washer.modeName ?: "洗衣",
                )
            } else {
                ReminderScheduler.cancelDeviceReminder(appContext, DeviceKind.WASHER)
            }
            val order = state.qzxy.hairdryer.order?.takeIf { it.isActive }
            if (settings.deviceReminderEnabled && order != null) {
                val started = order.startedAtMs ?: order.refreshedAtMs ?: System.currentTimeMillis()
                val endAt = started + order.modeTimeSeconds.coerceAtLeast(0) * 1000L
                ReminderScheduler.scheduleDeviceReminder(appContext, settings, DeviceKind.HAIRDRYER, endAt, order.modeName)
            } else {
                ReminderScheduler.cancelDeviceReminder(appContext, DeviceKind.HAIRDRYER)
            }
        }
    }

    private fun cancelDeviceReminders() {
        runCatching {
            ReminderScheduler.cancelDeviceReminder(appContext, DeviceKind.WASHER)
            ReminderScheduler.cancelDeviceReminder(appContext, DeviceKind.HAIRDRYER)
        }
    }

    private fun maybeNotifyYktLowBalance(walletCents: Long?) {
        val settings = _uiState.value.reminders
        if (!settings.lowBalanceReminderEnabled || walletCents == null) return
        runCatching {
            ReminderScheduler.maybeNotifyLowBalance(appContext, walletCents, settings.lowBalanceThresholdYuan)
        }
    }

    // ---------------------------------------------------------------------
    // Library OPAC (through the official school WebVPN session)
    // ---------------------------------------------------------------------

    private fun libraryErrorMessage(error: Throwable, fallback: String): String = when (error) {
        is LibraryParseException, is LibraryLoginException, is LibraryFirstLoginRequiredException -> error.message ?: fallback
        else -> error.userMessage(fallback)
    }

    /** Best-effort detection of first-login / default-password restrictions from server messages. */
    private fun enrichLibraryLoginError(raw: String): String {
        val firstLoginPattern = Regex(
            """首次|第一次|初始密码|默认密码|修改密码|密码过期|密码已过期|未修改|强制修改|请修改|密码需修改|需修改密码|首次登录""",
        )
        if (!firstLoginPattern.containsMatchIn(raw)) return raw
        return "检测到可能需要先完成首次登录或修改默认密码。请先在手机浏览器中登录学校图书馆官网 WebVPN 并修改默认密码，再回到应用内登录。\n\n服务器提示：$raw"
    }

    private fun isCurrentLibrarySession(account: String): Boolean {
        val library = _uiState.value.library
        return library.account == account && library.sessionValid
    }

    /**
     * Native login form submit: WebVPN account/password + OPAC reader number/password.
     * Credentials are saved only after both logins succeed, encrypted by OnlineStore's Keystore vault.
     */
    fun submitLibraryLogin(account: String, webVpnPassword: String, opacPassword: String) {
        val loginAccount = account.trim()
        val webPwd = webVpnPassword
        val opacPwd = opacPassword.ifBlank { loginAccount }
        if (loginAccount.isBlank()) {
            updateState { it.copy(library = it.library.copy(loginError = "请输入学号")) }
            return
        }
        if (webPwd.isBlank()) {
            updateState { it.copy(library = it.library.copy(loginError = "请输入 WebVPN 密码")) }
            return
        }
        if (opacPwd.isBlank()) {
            updateState { it.copy(library = it.library.copy(loginError = "请输入图书馆密码")) }
            return
        }
        if (_uiState.value.library.loggingIn) return
        pendingLibraryFirstLogin = null
        updateState {
            it.copy(
                library = it.library.copy(
                    loggingIn = true,
                    loginError = null,
                    sessionChecked = true,
                    firstLoginPasswordChangeRequired = false,
                ),
            )
        }
        viewModelScope.launch {
            try {
                val session = libraryRemote.login(loginAccount, webPwd, opacPwd)
                libraryWebVpnPassword = webPwd
                libraryOpacPassword = opacPwd
                updateState { state ->
                    state.copy(
                        library = state.library.copy(
                            account = loginAccount,
                            hasStoredCredentials = true,
                            loggingIn = false,
                            loginError = null,
                            sessionValid = true,
                            sessionChecked = true,
                            loansError = null,
                            historyError = null,
                        ),
                    )
                }
                persistOnline()
                if (_uiState.value.detail == DetailRoute.LibraryLogin) closeDetail()
                emitMessage("图书馆登录成功")
                // The login call already proved the session; load current loans right away.
                launchLibraryLoansRequest(session, loginAccount, announce = false)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (e is LibraryFirstLoginRequiredException) {
                    pendingLibraryFirstLogin = PendingLibraryFirstLogin(e.challenge, loginAccount, opacPwd)
                    updateState { state ->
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
                    return@launch
                }
                val message = enrichLibraryLoginError(libraryErrorMessage(e, "图书馆登录失败"))
                updateState { state ->
                    state.copy(
                        library = state.library.copy(
                            loggingIn = false,
                            loginError = message,
                            sessionChecked = true,
                        ),
                    )
                }
                emitMessage(message)
            }
        }
    }

    fun clearLibraryLoginError() {
        if (_uiState.value.library.loginError != null) {
            updateState { it.copy(library = it.library.copy(loginError = null)) }
        }
    }

    fun cancelFirstLoginPasswordChange() {
        pendingLibraryFirstLogin = null
        updateState {
            it.copy(
                library = it.library.copy(
                    firstLoginPasswordChangeRequired = false,
                    loginError = null,
                ),
            )
        }
    }

    /**
     * First-login forced WebVPN password change (login code 2040). After the server accepts the
     * new password, immediately re-login with it and continue the normal OPAC flow.
     */
    fun submitLibraryPasswordChange(oldPassword: String, newPassword: String, confirmPassword: String) {
        val pending = pendingLibraryFirstLogin
        if (pending == null) {
            updateState {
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
            updateState { it.copy(library = it.library.copy(loginError = validation)) }
            return
        }
        if (_uiState.value.library.loggingIn) return
        updateState {
            it.copy(library = it.library.copy(loggingIn = true, loginError = null, sessionChecked = true))
        }
        viewModelScope.launch {
            var passwordChanged = false
            try {
                libraryRemote.changeFirstLoginPassword(pending.challenge, oldPassword, newPassword)
                passwordChanged = true
                val session = libraryRemote.login(pending.account, newPassword, pending.opacPassword)
                pendingLibraryFirstLogin = null
                libraryWebVpnPassword = newPassword
                libraryOpacPassword = pending.opacPassword
                updateState { state ->
                    state.copy(
                        library = state.library.copy(
                            account = pending.account,
                            hasStoredCredentials = true,
                            loggingIn = false,
                            loginError = null,
                            firstLoginPasswordChangeRequired = false,
                            sessionValid = true,
                            sessionChecked = true,
                            loansError = null,
                            historyError = null,
                        ),
                    )
                }
                persistOnline()
                if (_uiState.value.detail == DetailRoute.LibraryLogin) closeDetail()
                emitMessage("WebVPN 密码修改成功，已登录图书馆")
                launchLibraryLoansRequest(session, pending.account, announce = false)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (passwordChanged) {
                    pendingLibraryFirstLogin = null
                    libraryWebVpnPassword = newPassword
                    libraryOpacPassword = pending.opacPassword
                    val message = "WebVPN 新密码已修改并保存，但图书馆登录/借阅同步未完成：${libraryErrorMessage(e, "请检查图书馆密码后重新登录")}"
                    updateState { state ->
                        state.copy(
                            library = state.library.copy(
                                account = pending.account,
                                hasStoredCredentials = true,
                                loggingIn = false,
                                firstLoginPasswordChangeRequired = false,
                                sessionValid = false,
                                loginError = message,
                                sessionChecked = true,
                            ),
                        )
                    }
                    persistOnline()
                    emitMessage(message)
                } else {
                    val message = enrichLibraryLoginError(libraryErrorMessage(e, "修改密码失败"))
                    updateState { state ->
                        state.copy(
                            library = state.library.copy(
                                loggingIn = false,
                                loginError = message,
                                sessionChecked = true,
                                firstLoginPasswordChangeRequired = true,
                            ),
                        )
                    }
                    emitMessage(message)
                }
            }
        }
    }

    /** Logs in again with saved encrypted credentials when the in-memory session is absent. */
    private suspend fun ensureLibrarySession(): LibraryWebSession {
        val current = _uiState.value.library
        if (current.sessionValid) return LibraryWebSession()
        val account = current.account
        val webPwd = libraryWebVpnPassword
        val opacPwd = libraryOpacPassword
        if (account.isBlank() || webPwd.isNullOrBlank() || opacPwd.isNullOrBlank()) {
            throw LibraryAuthRequiredException("请先登录图书馆")
        }
        val session = libraryRemote.login(account, webPwd, opacPwd)
        updateState { state ->
            state.copy(library = state.library.copy(sessionValid = true, sessionChecked = true, loginError = null))
        }
        return session
    }

    fun logoutLibrary() {
        libraryRemote.clearSession()
        pendingLibraryFirstLogin = null
        libraryWebVpnPassword = null
        libraryOpacPassword = null
        LibraryReminderScheduler.clear(appContext)
        store.clearLibrarySession()
        updateState { it.copy(library = LibraryUiState()) }
        persistOnline()
        emitMessage("已退出图书馆登录")
    }

    private fun markLibraryLoginRequired(announce: Boolean, errorMessage: String? = null) {
        updateState { state ->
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
                    loansError = errorMessage,
                    history = emptyList(),
                    historyLoaded = false,
                    historyError = null,
                    searchResults = emptyList(),
                    searchPerformed = false,
                    searchError = null,
                    selectedBookId = null,
                    selectedBook = null,
                    bookError = null,
                ),
            )
        }
        if (announce) emitMessage(errorMessage ?: "图书馆登录已失效，请重新登录")
    }

    private fun expireLibrarySession(announce: Boolean) = markLibraryLoginRequired(announce)

    private fun applyLibraryLoans(loans: List<LibraryLoan>) {
        updateState { state ->
            state.copy(
                library = state.library.copy(
                    loading = state.library.loading - "loans",
                    loans = loans,
                    loansLoaded = true,
                    loansError = null,
                    loansUpdatedAtMs = System.currentTimeMillis(),
                    sessionValid = true,
                    sessionChecked = true,
                ),
            )
        }
        runCatching { LibraryReminderScheduler.saveCachedLoans(appContext, loans) }
    }

    fun loadLibraryLoans(force: Boolean = false, announce: Boolean = true) {
        val current = _uiState.value.library
        if ("loans" in current.loading) return
        if (!current.hasSavedSession) {
            updateState { it.copy(library = it.library.copy(sessionChecked = true, sessionValid = false)) }
            if (announce) emitMessage("请先登录图书馆")
            return
        }
        if (!force && current.loansLoaded && current.sessionValid) return
        val requestAccount = current.account
        updateState { it.copy(library = it.library.copy(loading = it.library.loading + "loans", loansError = null)) }
        viewModelScope.launch {
            try {
                val session = ensureLibrarySession()
                if (!isCurrentLibrarySession(requestAccount)) return@launch
                launchLibraryLoansRequest(session, requestAccount, announce, alreadyMarkedLoading = true)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (_uiState.value.library.account != requestAccount) return@launch
                if (e is LibraryFirstLoginRequiredException) {
                    pendingLibraryFirstLogin = PendingLibraryFirstLogin(
                        challenge = e.challenge,
                        account = requestAccount,
                        opacPassword = libraryOpacPassword.orEmpty(),
                    )
                    markLibraryLoginRequired(announce = false)
                    updateState { state ->
                        state.copy(
                            library = state.library.copy(
                                firstLoginPasswordChangeRequired = true,
                                firstLoginPasswordLength = e.challenge.passwordLength,
                                loginError = null,
                            ),
                        )
                    }
                    if (announce) emitMessage(e.message ?: "首次登录，请先修改 WebVPN 默认密码")
                    return@launch
                }
                if (e is LibraryAuthRequiredException || e is LibraryLoginException) {
                    val message = if (e is LibraryLoginException) {
                        enrichLibraryLoginError(e.message ?: "图书馆登录失败")
                    } else {
                        null
                    }
                    markLibraryLoginRequired(
                        announce = announce || e is LibraryLoginException,
                        errorMessage = message,
                    )
                } else {
                    updateState { state ->
                        state.copy(
                            library = state.library.copy(
                                loading = state.library.loading - "loans",
                                loansError = libraryErrorMessage(e, "借阅信息加载失败"),
                                sessionChecked = true,
                            ),
                        )
                    }
                    if (announce) emitMessage(libraryErrorMessage(e, "借阅信息加载失败"))
                }
            }
        }
    }

    private fun launchLibraryLoansRequest(
        session: LibraryWebSession,
        requestAccount: String,
        announce: Boolean,
        alreadyMarkedLoading: Boolean = false,
    ) {
        if (!alreadyMarkedLoading) {
            updateState {
                it.copy(library = it.library.copy(loading = it.library.loading + "loans", loansError = null))
            }
        }
        viewModelScope.launch {
            try {
                val loans = libraryRemote.loans(session)
                if (!isCurrentLibrarySession(requestAccount)) return@launch
                applyLibraryLoans(loans)
                if (announce) emitMessage("借阅信息已更新")
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (_uiState.value.library.account != requestAccount) return@launch
                if (e is LibraryAuthRequiredException) {
                    expireLibrarySession(announce)
                } else {
                    updateState { state ->
                        state.copy(
                            library = state.library.copy(
                                loading = state.library.loading - "loans",
                                loansError = libraryErrorMessage(e, "借阅信息加载失败"),
                                sessionChecked = true,
                            ),
                        )
                    }
                    if (announce) emitMessage(libraryErrorMessage(e, "借阅信息加载失败"))
                }
            }
        }
    }

    fun loadLibraryHistory(force: Boolean = false, announce: Boolean = false) {
        val current = _uiState.value.library
        val requestAccount = current.account
        if ("history" in current.loading) return
        val session = current.session
        if (session == null || !current.sessionValid) {
            updateState { it.copy(library = it.library.copy(historyError = "请先登录图书馆")) }
            return
        }
        if (!force && current.historyLoaded) return
        updateState { it.copy(library = it.library.copy(loading = it.library.loading + "history", historyError = null)) }
        viewModelScope.launch {
            try {
                val rawHistory = libraryRemote.history(session)
                val knownLoans = _uiState.value.library.loans
                val activeLoans = if (_uiState.value.library.loansLoaded) {
                    knownLoans
                } else {
                    runCatching { libraryRemote.loans(session) }.getOrDefault(knownLoans)
                }
                val history = normalizeLibraryHistory(rawHistory, activeLoans)
                if (!isCurrentLibrarySession(requestAccount)) return@launch
                updateState { state ->
                    state.copy(
                        library = state.library.copy(
                            loading = state.library.loading - "history",
                            history = history,
                            historyLoaded = true,
                            historyError = null,
                        ),
                    )
                }
                if (announce) emitMessage("借阅历史已更新")
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isCurrentLibrarySession(requestAccount)) return@launch
                if (e is LibraryAuthRequiredException) {
                    expireLibrarySession(announce = true)
                } else {
                    updateState { state ->
                        state.copy(
                            library = state.library.copy(
                                loading = state.library.loading - "history",
                                historyError = libraryErrorMessage(e, "借阅历史加载失败"),
                            ),
                        )
                    }
                }
            }
        }
    }

    fun renewLibraryLoan(loan: LibraryLoan) {
        val current = _uiState.value.library
        val requestAccount = current.account
        if (current.renewingLoanKey != null) return
        if (!loan.renewable || loan.checkboxName.isNullOrBlank()) {
            emitMessage("该图书当前不可续借")
            return
        }
        val session = current.session
        if (session == null || !current.sessionValid) {
            emitMessage("请先登录图书馆")
            return
        }
        updateState {
            it.copy(library = it.library.copy(renewingLoanKey = loan.key, loansError = null))
        }
        viewModelScope.launch {
            try {
                val alert = libraryRemote.renew(session, loan)
                if (!isCurrentLibrarySession(requestAccount)) return@launch
                var refreshed: List<LibraryLoan>? = null
                var refreshError: String? = null
                try {
                    refreshed = libraryRemote.loans(session)
                } catch (e: Throwable) {
                    if (e is CancellationException) throw e
                    if (e is LibraryAuthRequiredException) throw e
                    refreshError = libraryErrorMessage(e, "续借后刷新借阅信息失败")
                }
                if (!isCurrentLibrarySession(requestAccount)) return@launch
                val beforeLoan = current.loans.firstOrNull { it.key == loan.key }
                val afterLoan = refreshed?.firstOrNull { it.key == loan.key }
                val changed = afterLoan != null && beforeLoan != null && (
                    afterLoan.dueDate != beforeLoan.dueDate ||
                        afterLoan.renewCount != beforeLoan.renewCount
                    )
                if (refreshed != null) applyLibraryLoans(refreshed)
                updateState { state ->
                    state.copy(
                        library = state.library.copy(
                            renewingLoanKey = null,
                            loansError = refreshError ?: state.library.loansError,
                        ),
                    )
                }
                val message = when {
                    changed && afterLoan?.dueDate.orEmpty().isNotBlank() ->
                        alert.ifBlank { "续借成功，应还日期已更新为 ${afterLoan?.dueDate}" }
                    alert.isNotBlank() -> alert
                    changed -> "续借成功"
                    refreshError != null -> "已提交续借请求，但刷新借阅信息失败：$refreshError"
                    else -> "续借请求已提交，请以刷新后的借阅信息为准"
                }
                emitMessage(message)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isCurrentLibrarySession(requestAccount)) return@launch
                updateState { it.copy(library = it.library.copy(renewingLoanKey = null)) }
                if (e is LibraryAuthRequiredException) {
                    expireLibrarySession(announce = true)
                } else {
                    emitMessage("续借失败：${libraryErrorMessage(e, "请稍后重试")}")
                }
            }
        }
    }

    fun searchLibraryBooks(query: String) {
        val keyword = query.trim()
        updateState { it.copy(library = it.library.copy(searchQuery = keyword)) }
        if (keyword.isBlank()) {
            updateState {
                it.copy(
                    library = it.library.copy(
                        searchError = "请输入书名、作者或其他关键词",
                        searchResults = emptyList(),
                        searchPerformed = false,
                    ),
                )
            }
            return
        }
        val current = _uiState.value.library
        val requestAccount = current.account
        if ("search" in current.loading) return
        val session = current.session
        if (session == null || !current.sessionValid) {
            updateState {
                it.copy(library = it.library.copy(searchError = "请先登录图书馆", searchPerformed = false))
            }
            return
        }
        updateState { it.copy(library = it.library.copy(loading = it.library.loading + "search", searchError = null)) }
        viewModelScope.launch {
            try {
                val results = libraryRemote.search(session, keyword)
                if (!isCurrentLibrarySession(requestAccount)) return@launch
                updateState { state ->
                    state.copy(
                        library = state.library.copy(
                            loading = state.library.loading - "search",
                            searchQuery = keyword,
                            searchResults = results,
                            searchPerformed = true,
                            searchError = null,
                        ),
                    )
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isCurrentLibrarySession(requestAccount)) return@launch
                if (e is LibraryAuthRequiredException) {
                    expireLibrarySession(announce = true)
                } else {
                    updateState { state ->
                        state.copy(
                            library = state.library.copy(
                                loading = state.library.loading - "search",
                                searchPerformed = true,
                                searchResults = emptyList(),
                                searchError = libraryErrorMessage(e, "馆藏检索失败"),
                            ),
                        )
                    }
                }
            }
        }
    }

    fun loadLibraryBook(id: String) {
        val cleanId = id.trim()
        if (cleanId.isBlank()) return
        val current = _uiState.value.library
        val requestAccount = current.account
        val session = current.session
        updateState {
            it.copy(
                library = it.library.copy(
                    selectedBookId = cleanId,
                    selectedBook = if (it.library.selectedBookId == cleanId) it.library.selectedBook else null,
                    bookError = null,
                ),
            )
        }
        if (session == null || !current.sessionValid) {
            updateState { it.copy(library = it.library.copy(bookError = "请先登录图书馆")) }
            return
        }
        updateState { it.copy(library = it.library.copy(loading = it.library.loading + "book", bookError = null)) }
        viewModelScope.launch {
            try {
                val detail = libraryRemote.book(session, cleanId)
                if (!isCurrentLibrarySession(requestAccount)) return@launch
                if (_uiState.value.library.selectedBookId != cleanId) return@launch
                updateState { state ->
                    state.copy(
                        library = state.library.copy(
                            loading = state.library.loading - "book",
                            selectedBook = detail,
                            bookError = null,
                        ),
                    )
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isCurrentLibrarySession(requestAccount)) return@launch
                if (e is LibraryAuthRequiredException) {
                    expireLibrarySession(announce = true)
                } else {
                    updateState { state ->
                        state.copy(
                            library = state.library.copy(
                                loading = state.library.loading - "book",
                                bookError = libraryErrorMessage(e, "图书详情加载失败"),
                            ),
                        )
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------------
    // Xique'er timetable
    // ---------------------------------------------------------------------

    fun clearXqeBindError() {
        updateXqe { it.copy(bindError = null) }
    }

    fun loadXqeSchools(force: Boolean = false) {
        val current = _uiState.value.xqe
        if ("schools" in current.loading) return
        if (!force && current.schools.isNotEmpty()) return
        updateXqe { it.copy(loading = it.loading + "schools") }
        viewModelScope.launch {
            try {
                val schools = xqeRemote.schools()
                updateXqe { it.copy(schools = schools, loading = it.loading - "schools") }
                if (schools.isEmpty()) emitMessage("未获取到学校列表，请稍后重试")
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                updateXqe { it.copy(loading = it.loading - "schools") }
                emitMessage("学校列表加载失败：${e.userMessage()}")
            }
        }
    }

    fun updateXqeSchoolQuery(query: String) {
        updateXqe { state ->
            val keepSelection = state.selectedSchool?.let { query.trim() == it.name || query.trim() == it.code } == true
            state.copy(
                schoolQuery = query,
                selectedSchool = if (keepSelection) state.selectedSchool else null,
                bindError = null,
            )
        }
    }

    fun selectXqeSchool(school: XqeSchool) {
        updateXqe { it.copy(selectedSchool = school, schoolQuery = school.name, bindError = null) }
    }

    fun submitXqeLogin(accountInput: String, password: String) {
        val current = _uiState.value.xqe
        val school = current.selectedSchool
        val account = accountInput.trim()
        if (school == null) {
            updateXqe { it.copy(bindError = "请先搜索并选择学校") }
            return
        }
        if (account.isBlank() || password.isBlank()) {
            updateXqe { it.copy(bindError = "请输入喜鹊儿账号和密码") }
            return
        }
        if ("bind" in current.loading) return
        updateXqe { it.copy(loading = it.loading + "bind", bindError = null) }
        viewModelScope.launch {
            try {
                val rawSession = xqeRemote.login(school.code, account, password)
                val session = if (rawSession.schoolName.isBlank()) rawSession.copy(schoolName = school.name) else rawSession
                val (terms, periods) = coroutineScope {
                    val termsDeferred = async { xqeRemote.terms(session) }
                    val periodsDeferred = async { xqeRemote.periodTimes(session) }
                    termsDeferred.await() to periodsDeferred.await()
                }
                if (terms.isEmpty()) throw OnlineException("未获取到学期列表，请确认账号已绑定教务课表")
                val selectedTerm = terms.firstOrNull { it.isCurrent } ?: terms.first()
                val firstWeek = xqeRemote.weekTimetable(session, selectedTerm.code, 1, periods)
                val maxWeek = firstWeek.maxWeek.coerceAtLeast(1)
                val currentWeek = weekOfTerm(firstWeek.firstMonday, LocalDate.now(), maxWeek)
                val targetWeek = if (selectedTerm.isCurrent) currentWeek else 1
                val week = if (targetWeek == 1) firstWeek else xqeRemote.weekTimetable(session, selectedTerm.code, targetWeek, periods)
                xqePassword = password
                nextWeekPrefetchKey = null
                updateState { state ->
                    state.copy(
                        tab = MainTab.TIMETABLE,
                        detailStack = emptyList(),
                        xqe = state.xqe.copy(
                            session = session,
                            hasStoredPassword = true,
                            loading = emptySet(),
                            bindError = null,
                            sessionExpired = false,
                            terms = terms,
                            selectedTerm = selectedTerm,
                            week = week,
                            selectedWeek = targetWeek,
                            currentWeek = currentWeek,
                            maxWeek = maxWeek,
                            selectedDay = LocalDate.now().dayOfWeek.value,
                            periodTimes = periods,
                        ),
                    )
                }
                persistOnline()
                emitMessage("喜鹊儿课表已同步")
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                updateXqe {
                    it.copy(
                        loading = it.loading - "bind",
                        bindError = e.userMessage("绑定失败，请检查学校、账号和密码"),
                    )
                }
            }
        }
    }

    private suspend fun <T> withXqeRelogin(block: suspend (XqeSession) -> T): T {
        val current = _uiState.value.xqe.session ?: throw OnlineException("请先绑定喜鹊儿")
        val result = try {
            block(current)
        } catch (e: OnlineException) {
            if (!e.sessionExpired) throw e
            val password = xqePassword
            if (password.isNullOrEmpty()) throw e
            val renewed = try {
                xqeRemote.login(current.schoolCode, current.account, password)
            } catch (e: CancellationException) {
                throw e
            } catch (loginError: Throwable) {
                throw OnlineException("喜鹊儿登录已过期，请重新绑定", sessionExpired = true)
            }
            val updated = if (renewed.schoolName.isBlank()) renewed.copy(schoolName = current.schoolName) else renewed
            updateXqe { it.copy(session = updated) }
            persistOnline()
            block(updated)
        }
        // errcode=-3 responses carry a refreshed cache.md5. Persist it so later launches start
        // with the current gateway cache instead of hitting one extra cache-update round-trip.
        _uiState.value.xqe.session?.let { latest ->
            runCatching { xqeRemote.refreshedCacheMd5(latest) }.getOrNull()?.let { md5 ->
                if (md5 != latest.cacheMd5) {
                    updateXqe { it.copy(session = it.session?.copy(cacheMd5 = md5)) }
                    persistOnline()
                }
            }
        }
        return result
    }

    private fun expireXqeSession() {
        xqePassword = null
        nextWeekPrefetchKey = null
        updateXqe {
            it.copy(
                session = null,
                hasStoredPassword = false,
                loading = emptySet(),
                terms = emptyList(),
                selectedTerm = null,
                week = null,
                periodTimes = emptyMap(),
                selectedWeek = 1,
                currentWeek = 1,
                maxWeek = 20,
                nextWeekCache = null,
                sessionExpired = true,
                bindError = null,
            )
        }
        persistOnline()
    }

    fun refreshXqeTimetable(announce: Boolean = true) {
        val current = _uiState.value.xqe
        if (current.session == null) return
        if ("timetable" in current.loading) return
        updateXqe { it.copy(loading = it.loading + "timetable") }
        viewModelScope.launch {
            try {
                val snapshot = _uiState.value.xqe
                val result = withXqeRelogin { session ->
                    val (terms, periods) = coroutineScope {
                        val termsDeferred = async { snapshot.terms.ifEmpty { xqeRemote.terms(session) } }
                        val periodsDeferred = async { snapshot.periodTimes.ifEmpty { xqeRemote.periodTimes(session) } }
                        termsDeferred.await() to periodsDeferred.await()
                    }
                    val currentTerm = terms.firstOrNull { it.isCurrent } ?: terms.firstOrNull()
                    val selectedTerm = snapshot.selectedTerm ?: currentTerm
                        ?: throw OnlineException("未获取到学期列表")
                    // First load after login/app start: locate to the current week of the current
                    // term instead of defaulting to week 1. Manual refreshes keep the viewed week.
                    val initialCurrentLoad = snapshot.selectedTerm == null
                    val week = if (initialCurrentLoad) {
                        val first = xqeRemote.weekTimetable(session, selectedTerm.code, 1, periods)
                        val maxWeek = first.maxWeek.coerceAtLeast(1)
                        val currentWeek = weekOfTerm(first.firstMonday, LocalDate.now(), maxWeek)
                        if (currentWeek == 1) {
                            first
                        } else {
                            xqeRemote.weekTimetable(session, selectedTerm.code, currentWeek, periods)
                        }
                    } else {
                        val maxWeek = snapshot.maxWeek.coerceAtLeast(1)
                        val weekNo = snapshot.selectedWeek.coerceIn(1, maxWeek)
                        xqeRemote.weekTimetable(session, selectedTerm.code, weekNo, periods)
                    }
                    XqeRefreshResult(terms, periods, selectedTerm, week)
                }
                if (_uiState.value.xqe.session == null) return@launch
                updateXqe { state ->
                    state.copy(
                        terms = result.terms,
                        periodTimes = result.periods,
                        selectedTerm = result.term,
                        week = result.week,
                        selectedWeek = result.week.week,
                        maxWeek = result.week.maxWeek.coerceAtLeast(1),
                        currentWeek = weekOfTerm(result.week.firstMonday, LocalDate.now(), result.week.maxWeek.coerceAtLeast(1)),
                    )
                }
                persistOnline()
                nextWeekPrefetchKey = null
                prefetchNextWeekForPreview()
                if (announce) emitMessage("课表已刷新")
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (isSessionExpired(e)) {
                    expireXqeSession()
                    emitMessage("喜鹊儿登录已过期，请重新绑定")
                } else {
                    emitMessage("课表刷新失败：${e.userMessage()}")
                }
            } finally {
                updateXqe { it.copy(loading = it.loading - "timetable") }
            }
        }
    }

    /**
     * On Sunday (and only after an already-loaded current week) quietly loads next week for
     * the home preview. Failures are ignored and never surface as an error or touch the
     * currently viewed timetable.
     */
    fun prefetchNextWeekForPreview() {
        val state = _uiState.value.xqe
        val session = state.session ?: return
        val today = LocalDate.now()
        if (today.dayOfWeek.value != 7) return
        val term = state.selectedTerm ?: return
        val currentTerm = state.terms.firstOrNull { it.isCurrent } ?: return
        if (term.code != currentTerm.code) return
        val week = state.week ?: return
        val maxWeek = state.maxWeek.coerceAtLeast(1)
        val currentWeek = weekOfTerm(week.firstMonday, today, maxWeek)
        if (week.week != currentWeek || currentWeek >= maxWeek) return
        val targetWeek = currentWeek + 1
        val cached = state.nextWeekCache?.takeIf { it.week == targetWeek && it.termCode == term.code }
        if (cached != null) return
        val key = "${session.userId}:${term.code}:$targetWeek"
        if (nextWeekPrefetchKey == key) return
        nextWeekPrefetchKey = key
        val periods = state.periodTimes
        viewModelScope.launch {
            try {
                val next = withXqeRelogin { s -> xqeRemote.weekTimetable(s, term.code, targetWeek, periods) }
                val latest = _uiState.value.xqe
                if (latest.session?.userId == session.userId && latest.selectedTerm?.code == term.code) {
                    updateXqe { it.copy(nextWeekCache = next) }
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                // Silent prefetch: the preview simply stays in its "not loaded" state.
            }
        }
    }

    /** Opens the timetable at a specific week/day (used by the tomorrow preview). */
    fun openTimetableDay(week: Int, day: Int) {
        selectTab(MainTab.TIMETABLE)
        val current = _uiState.value.xqe
        if (current.session == null) return
        val targetWeek = week.coerceIn(1, current.maxWeek.coerceAtLeast(1))
        selectXqeDay(day)
        val currentTerm = current.terms.firstOrNull { it.isCurrent }
        if (currentTerm != null && current.selectedTerm?.code != currentTerm.code) {
            selectXqeTerm(currentTerm, preferCurrentWeek = true)
            return
        }
        if (_uiState.value.xqe.selectedWeek != targetWeek) {
            selectXqeWeek(targetWeek)
        }
    }

    /**
     * Jumps the timetable to the current term's current week. Called when the app starts,
     * resumes, or the user opens the timetable tab; manual week browsing inside the tab is
     * still allowed until the tab/app is opened again.
     */
    fun focusXqeCurrentWeek() {
        val current = _uiState.value.xqe
        if (current.session == null || "timetable" in current.loading) return
        if (current.terms.isEmpty()) {
            // Cold start: refreshXqeTimetable loads week 1 once to read firstMonday/maxWeek,
            // computes the real current week, then fetches that week.
            refreshXqeTimetable(announce = false)
            return
        }
        val currentTerm = current.terms.firstOrNull { it.isCurrent } ?: current.terms.firstOrNull()
        if (currentTerm == null) {
            refreshXqeTimetable(announce = false)
            return
        }
        if (current.selectedTerm?.code != currentTerm.code) {
            // Opening the timetable must always land on the current week, even if the server's
            // current-term flag is missing/unexpected; only manual selection of a non-current
            // term starts from week 1.
            selectXqeTerm(currentTerm, preferCurrentWeek = true)
            return
        }
        val targetWeek = (
            current.week?.firstMonday?.let {
                weekOfTerm(it, LocalDate.now(), current.maxWeek.coerceAtLeast(1))
            } ?: current.currentWeek
            ).coerceIn(1, current.maxWeek.coerceAtLeast(1))
        if (current.selectedWeek != targetWeek) {
            selectXqeWeek(targetWeek)
            return
        }
        if (current.week?.termCode != currentTerm.code || current.week?.week != targetWeek) {
            refreshXqeTimetable(announce = false)
        }
    }

    fun selectXqeTerm(term: XqeTerm, preferCurrentWeek: Boolean = false) {
        val current = _uiState.value.xqe
        if (current.session == null || "timetable" in current.loading) return
        val before = current
        updateXqe { it.copy(selectedTerm = term, week = null, loading = it.loading + "timetable") }
        viewModelScope.launch {
            try {
                val result = withXqeRelogin { session ->
                    val periods = before.periodTimes.ifEmpty { xqeRemote.periodTimes(session) }
                    val first = xqeRemote.weekTimetable(session, term.code, 1, periods)
                    val maxWeek = first.maxWeek.coerceAtLeast(1)
                    val currentWeek = weekOfTerm(first.firstMonday, LocalDate.now(), maxWeek)
                    val targetWeek = if (term.isCurrent || preferCurrentWeek) currentWeek else 1
                    val week = if (targetWeek == 1) first else xqeRemote.weekTimetable(session, term.code, targetWeek, periods)
                    XqeTermResult(periods, week, currentWeek, maxWeek, targetWeek)
                }
                if (_uiState.value.xqe.session == null) return@launch
                updateXqe { state ->
                    state.copy(
                        selectedTerm = term,
                        week = result.week,
                        periodTimes = result.periods,
                        selectedWeek = result.targetWeek,
                        currentWeek = result.currentWeek,
                        maxWeek = result.maxWeek,
                        nextWeekCache = state.nextWeekCache?.takeIf { it.termCode == term.code },
                    )
                }
                persistOnline()
                nextWeekPrefetchKey = null
                prefetchNextWeekForPreview()
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (_uiState.value.xqe.session == null) return@launch
                updateXqe {
                    it.copy(
                        selectedTerm = before.selectedTerm,
                        week = before.week,
                        selectedWeek = before.selectedWeek,
                        currentWeek = before.currentWeek,
                        maxWeek = before.maxWeek,
                    )
                }
                if (isSessionExpired(e)) {
                    expireXqeSession()
                    emitMessage("喜鹊儿登录已过期，请重新绑定")
                } else {
                    emitMessage("切换学期失败：${e.userMessage()}")
                }
            } finally {
                updateXqe { it.copy(loading = it.loading - "timetable") }
            }
        }
    }

    fun selectXqeWeek(week: Int) {
        val current = _uiState.value.xqe
        val session = current.session ?: return
        val term = current.selectedTerm ?: return
        if ("timetable" in current.loading) return
        val target = week.coerceIn(1, current.maxWeek.coerceAtLeast(1))
        if (target == current.selectedWeek && current.week?.week == target && current.week?.termCode == term.code) return
        val previousWeek = current.selectedWeek
        val previousData = current.week
        updateXqe {
            it.copy(
                selectedWeek = target,
                week = null,
                loading = it.loading + "timetable",
                selectedTerm = term,
            )
        }
        viewModelScope.launch {
            try {
                val periodTimes = current.periodTimes
                val weekData = withXqeRelogin { s -> xqeRemote.weekTimetable(s, term.code, target, periodTimes) }
                if (_uiState.value.xqe.session == null) return@launch
                updateXqe { state ->
                    state.copy(
                        week = weekData,
                        selectedWeek = target,
                        maxWeek = weekData.maxWeek.coerceAtLeast(1),
                    )
                }
                if (target == _uiState.value.xqe.currentWeek) {
                    nextWeekPrefetchKey = null
                    prefetchNextWeekForPreview()
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (_uiState.value.xqe.session == null) return@launch
                updateXqe { it.copy(selectedWeek = previousWeek, week = previousData) }
                if (isSessionExpired(e)) {
                    expireXqeSession()
                    emitMessage("喜鹊儿登录已过期，请重新绑定")
                } else {
                    emitMessage("切换周次失败：${e.userMessage()}")
                }
            } finally {
                updateXqe { it.copy(loading = it.loading - "timetable") }
            }
        }
    }

    fun selectXqeDay(day: Int) {
        updateXqe { it.copy(selectedDay = day.coerceIn(1, 7)) }
    }

    fun logoutXqe() {
        xqePassword = null
        nextWeekPrefetchKey = null
        updateXqe { state ->
            XqeUiState(
                schools = state.schools,
                schoolQuery = "",
                selectedSchool = null,
                selectedDay = LocalDate.now().dayOfWeek.value,
            )
        }
        persistOnline()
        emitMessage("已解除喜鹊儿绑定")
    }

    private data class XqeRefreshResult(
        val terms: List<XqeTerm>,
        val periods: Map<Int, XqePeriodTime>,
        val term: XqeTerm,
        val week: XqeWeek,
    )

    private data class XqeTermResult(
        val periods: Map<Int, XqePeriodTime>,
        val week: XqeWeek,
        val currentWeek: Int,
        val maxWeek: Int,
        val targetWeek: Int,
    )
}

/** Convenience used by the timetable UI. */
fun XqeWeek.coursesOn(day: Int): List<XqeCourse> = coursesFor(day)

fun XqeWeek.dateFor(day: Int): LocalDate? = dateForXqeWeekday(firstMonday, week, day)
