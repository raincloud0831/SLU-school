package com.slu.campus.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.slu.campus.data.AppearanceConfig
import com.slu.campus.data.MainTab
import com.slu.campus.data.ReminderPlanner
import com.slu.campus.data.ReminderSettings
import com.slu.campus.data.ThemeMode
import com.slu.campus.domain.SluBellSchedule
import com.slu.campus.online.LibraryApi
import com.slu.campus.online.LibraryLoan
import com.slu.campus.online.LibraryRemote
import com.slu.campus.online.LifeCategory
import com.slu.campus.online.OfflineCacheStore
import com.slu.campus.online.OnlineStore
import com.slu.campus.online.QzxyApi
import com.slu.campus.online.QzxyDeviceInfo
import com.slu.campus.online.QzxyProject
import com.slu.campus.online.QzxyRechargeChannel
import com.slu.campus.online.QzxyRemote
import com.slu.campus.online.StoredOnlineState
import com.slu.campus.online.WasherMode
import com.slu.campus.online.XiqueerApi
import com.slu.campus.online.XqeCourse
import com.slu.campus.online.XqeRemote
import com.slu.campus.online.XqeSchool
import com.slu.campus.online.XqeTerm
import com.slu.campus.online.XqeWeek
import com.slu.campus.online.YktApi
import com.slu.campus.online.YktPayChannel
import com.slu.campus.online.YktRemote
import com.slu.campus.online.ble.AndroidBleClient
import com.slu.campus.online.ble.BleClient
import com.slu.campus.online.dateForXqeWeekday
import com.slu.campus.online.weekOfTerm
import com.slu.campus.ui.controllers.CampusFeatureHost
import com.slu.campus.ui.controllers.LibraryFeatureController
import com.slu.campus.ui.controllers.QzxyFeatureController
import com.slu.campus.ui.controllers.XqeFeatureController
import com.slu.campus.ui.controllers.YktFeatureController
import com.slu.campus.widget.CampusWidgets
import com.slu.campus.widget.DeviceKind
import com.slu.campus.widget.LibraryReminderScheduler
import com.slu.campus.widget.ReminderNotifications
import com.slu.campus.widget.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * Facade ViewModel assembling domain controllers ([QzxyFeatureController], [YktFeatureController],
 * [XqeFeatureController], [LibraryFeatureController]) plus navigation, theme/appearance,
 * local reminders, ongoing live device status notifications, and home-screen widgets.
 */
class CampusViewModel @JvmOverloads constructor(
    application: Application,
    qzxyRemote: QzxyRemote = QzxyApi(),
    xqeRemote: XqeRemote = XiqueerApi(),
    private val store: OnlineStore = OnlineStore(application),
    autoSync: Boolean = true,
    bleClient: BleClient? = null,
    yktRemote: YktRemote = YktApi(),
    libraryRemote: LibraryRemote = LibraryApi(),
) : AndroidViewModel(application) {

    private val bleTransport: BleClient by lazy { bleClient ?: AndroidBleClient(application) }
    private val appContext: Context get() = getApplication<Application>().applicationContext
    private val offlineCache: OfflineCacheStore = OfflineCacheStore(application)

    private val _uiState = MutableStateFlow(CampusUiState())
    val uiState: StateFlow<CampusUiState> = _uiState.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val featureHost = object : CampusFeatureHost {
        override val appContext: Context get() = this@CampusViewModel.appContext
        override val scope: CoroutineScope get() = viewModelScope
        override val store: OnlineStore get() = this@CampusViewModel.store
        override val offlineCache: OfflineCacheStore get() = this@CampusViewModel.offlineCache
        override val state: CampusUiState get() = _uiState.value
        override fun updateState(transform: (CampusUiState) -> CampusUiState) = _uiState.update(transform)
        override fun emitMessage(text: String) = this@CampusViewModel.emitMessage(text)
        override fun persistOnline() = this@CampusViewModel.persistOnline()
        override fun pushDetail(stack: List<DetailRoute>, route: DetailRoute): List<DetailRoute> =
            this@CampusViewModel.pushDetail(stack, route)
        override fun openDetail(route: DetailRoute) = this@CampusViewModel.openDetail(route)
        override fun closeDetail() = this@CampusViewModel.closeDetail()
        override fun selectTab(tab: MainTab) = this@CampusViewModel.selectTab(tab)
        override fun syncDeviceReminders() = this@CampusViewModel.syncDeviceReminders()
        override fun cancelDeviceReminders() = this@CampusViewModel.cancelDeviceReminders()
        override fun maybeNotifyYktLowBalance(walletCents: Long?) =
            this@CampusViewModel.maybeNotifyYktLowBalance(walletCents)
    }

    private val qzxyController = QzxyFeatureController(featureHost, qzxyRemote) { bleTransport }
    private val yktController = YktFeatureController(featureHost, yktRemote)
    private val xqeController = XqeFeatureController(featureHost, xqeRemote)
    private val libraryController = LibraryFeatureController(featureHost, libraryRemote)

    init {
        _uiState.value = buildInitialState()
        if (autoSync) {
            val state = _uiState.value
            if (state.qzxy.isLoggedIn) {
                loadQzxyProjects()
                loadProjectWalletSummaries()
                loadAllProjectBills()
                viewModelScope.launch { qzxyController.syncData(announceSuccess = false, silent = true) }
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
        qzxyController.qzxyPassword = persisted.qzxyPassword
        xqeController.xqePassword = persisted.xqePassword
        libraryController.webVpnPassword = persisted.libraryWebVpnPassword
        libraryController.opacPassword = persisted.libraryOpacPassword

        val qzxySession = persisted.qzxySession?.let { session ->
            persisted.qzxySchoolName?.takeIf { it.isNotBlank() }?.let { session.copy(schoolName = it) } ?: session
        }
        val activeProjectId = qzxySession?.projectId
        qzxyController.devicesByProject.putAll(persisted.projectDevices)
        qzxyController.selectedByProject.putAll(persisted.projectSelectedDevices)
        qzxyController.bleSessionsByProject.putAll(persisted.projectBleSessions)
        if (!activeProjectId.isNullOrBlank()) {
            if (qzxySession != null) qzxyController.projectSessions[activeProjectId] = qzxySession
            if (!qzxyController.devicesByProject.containsKey(activeProjectId) && persisted.devices.isNotEmpty()) {
                qzxyController.devicesByProject[activeProjectId] = persisted.devices
            }
            if (!qzxyController.selectedByProject.containsKey(activeProjectId) && persisted.selectedDevices.isNotEmpty()) {
                qzxyController.selectedByProject[activeProjectId] = persisted.selectedDevices
            }
            if (!qzxyController.bleSessionsByProject.containsKey(activeProjectId) && persisted.bleSessions.isNotEmpty()) {
                qzxyController.bleSessionsByProject[activeProjectId] = persisted.bleSessions
            }
        }
        val activeDevices = activeProjectId?.let { qzxyController.devicesByProject[it] } ?: persisted.devices
        val activeSelected = activeProjectId?.let { qzxyController.selectedByProject[it] } ?: persisted.selectedDevices
        val activeBleSessions = activeProjectId?.let { qzxyController.bleSessionsByProject[it] } ?: persisted.bleSessions

        val cachedQzxy = qzxySession?.let { offlineCache.loadQzxyWallets(it.userId) }
        val cachedQzxyProjectWallets = buildMap<String, ProjectWalletSummary> {
            cachedQzxy?.projectWallets?.forEach { (projectId, cachedWallet) ->
                val projectName = persisted.qzxyProjects.firstOrNull { it.projectId == projectId }?.displayName
                    ?: if (projectId == activeProjectId) {
                        (persisted.qzxySchoolName ?: qzxySession?.schoolName).orEmpty()
                    } else {
                        ""
                    }
                put(
                    projectId,
                    ProjectWalletSummary(
                        projectId = projectId,
                        projectName = projectName.ifBlank { "项目钱包" },
                        wallet = cachedWallet,
                        loading = false,
                        loaded = false,
                        error = null,
                    ),
                )
            }
        }
        val cachedActiveWallet = activeProjectId?.let { cachedQzxy?.projectWallets?.get(it) } ?: cachedQzxy?.wallet
        val cachedQzxyBills = qzxySession?.let { offlineCache.loadQzxyBills(it.userId) }

        val cachedYkt = persisted.yktSession?.let { offlineCache.loadYktBalance(it.workNo) }
        val cachedYktTrades = persisted.yktSession?.let { offlineCache.loadYktTrades(it.workNo) }

        val cachedXqe = persisted.xqeSession?.let { offlineCache.loadXqeTimetable(it.userId) }
        val cachedTerms = cachedXqe?.terms.orEmpty()
        val cachedSelectedTerm = cachedTerms.firstOrNull { it.isCurrent }
            ?: cachedTerms.firstOrNull { it.code == cachedXqe?.selectedTermCode }
            ?: cachedTerms.firstOrNull()
        val cachedTermCode = cachedSelectedTerm?.code ?: cachedXqe?.selectedTermCode.orEmpty()
        val scopeKey = persisted.xqeSession?.takeIf { it.userId.isNotBlank() && cachedTermCode.isNotBlank() }?.let {
            SluBellSchedule.scheduleScopeKey(it.schoolCode, it.userId, cachedTermCode)
        }
        val customCourseRooms = scopeKey?.let(store::loadScopedCourseCustomRooms).orEmpty()
        val customCourseTimes = scopeKey?.let(store::loadScopedCourseCustomTimes).orEmpty()
        val cachedAnyWeek = cachedXqe?.weeks?.values?.firstOrNull { it.termCode == cachedTermCode }
            ?: cachedXqe?.weeks?.values?.firstOrNull()
        val cachedMaxWeek = maxOf(cachedXqe?.maxWeek ?: 20, cachedAnyWeek?.maxWeek ?: 1).coerceAtLeast(1)
        val cachedCurrentWeek = if (cachedAnyWeek != null) {
            weekOfTerm(cachedAnyWeek.firstMonday, LocalDate.now(), cachedMaxWeek)
        } else {
            1
        }
        val rawCachedWeek = cachedXqe?.weekFor(cachedTermCode, cachedCurrentWeek) ?: cachedAnyWeek
        val rawCachedNextWeek = cachedXqe?.weekFor(cachedTermCode, cachedCurrentWeek + 1)
        xqeController.seedInitialWeeks(rawCachedWeek, rawCachedNextWeek)
        val cachedPeriods = cachedXqe?.periodTimes.orEmpty()
        val cachedWeek = rawCachedWeek?.let {
            SluBellSchedule.applyToWeek(it, customCourseRooms, cachedPeriods, customCourseTimes)
        }
        val cachedNextWeek = rawCachedNextWeek?.let {
            SluBellSchedule.applyToWeek(it, customCourseRooms, cachedPeriods, customCourseTimes)
        }
        val cachedSelectedWeek = cachedWeek?.week ?: cachedCurrentWeek

        val hasLibraryCreds = !persisted.libraryAccount.isNullOrBlank() &&
            !persisted.libraryWebVpnPassword.isNullOrBlank() &&
            !persisted.libraryOpacPassword.isNullOrBlank()
        val cachedLibraryLoans = if (hasLibraryCreds) {
            offlineCache.loadLibraryLoans(persisted.libraryAccount)
        } else {
            null
        }
        val cachedLibraryHistory = if (hasLibraryCreds) {
            offlineCache.loadLibraryHistory(persisted.libraryAccount)
        } else {
            null
        }

        return CampusUiState(
            themeMode = store.loadThemeMode(),
            qzxy = QzxyUiState(
                session = qzxySession,
                hasStoredPassword = !persisted.qzxyPassword.isNullOrEmpty(),
                schoolName = persisted.qzxySchoolName ?: qzxySession?.schoolName,
                accountName = persisted.qzxyAccountName ?: qzxySession?.name?.takeIf { it.isNotBlank() },
                studentNumber = persisted.qzxyStudentNumber,
                wallet = cachedActiveWallet,
                walletUpdatedAtMs = cachedQzxy?.updatedAtMs,
                walletFromCache = cachedActiveWallet != null || cachedQzxyProjectWallets.isNotEmpty(),
                projectBills = cachedQzxyBills?.projectBills.orEmpty(),
                billsUpdatedAtMs = cachedQzxyBills?.updatedAtMs,
                billsFromCache = cachedQzxyBills != null,
                devices = activeDevices,
                selectedDevices = activeSelected,
                bleSessions = activeBleSessions,
                projects = persisted.qzxyProjects,
                projectsLoaded = persisted.qzxyProjects.isNotEmpty(),
                projectWallets = cachedQzxyProjectWallets,
                deviceAliases = store.loadDeviceAliases(),
                pinnedDeviceMacs = store.loadPinnedDeviceMacs(),
            ),
            xqe = XqeUiState(
                session = persisted.xqeSession,
                hasStoredPassword = !persisted.xqePassword.isNullOrEmpty(),
                terms = cachedTerms,
                selectedTerm = cachedSelectedTerm,
                week = cachedWeek,
                periodTimes = cachedPeriods,
                selectedWeek = cachedSelectedWeek,
                currentWeek = cachedCurrentWeek,
                maxWeek = cachedMaxWeek,
                selectedDay = LocalDate.now().dayOfWeek.value,
                nextWeekCache = cachedNextWeek,
                timetableUpdatedAtMs = cachedXqe?.updatedAtMs,
                timetableFromCache = cachedXqe != null && (cachedWeek != null || cachedTerms.isNotEmpty()),
                courseCustomRooms = customCourseRooms,
                courseCustomTimes = customCourseTimes,
            ),
            ykt = YktUiState(
                session = persisted.yktSession,
                lastAccount = persisted.yktLastAccount ?: persisted.yktSession?.workNo.orEmpty(),
                balance = cachedYkt?.balance,
                balanceUpdatedAtMs = cachedYkt?.updatedAtMs,
                balanceFromCache = cachedYkt != null,
                trades = cachedYktTrades?.trades.orEmpty(),
                tradesTotal = cachedYktTrades?.total ?: 0,
                tradesDays = cachedYktTrades?.days ?: 30,
                tradesDataDays = cachedYktTrades?.days ?: 30,
                tradesUpdatedAtMs = cachedYktTrades?.updatedAtMs,
                tradesFromCache = cachedYktTrades != null,
            ),
            reminders = store.loadReminderSettings(),
            monthlyBudgetYuan = store.loadMonthlyBudgetYuan(),
            appearance = store.loadAppearance(),
            library = LibraryUiState(
                account = persisted.libraryAccount.orEmpty(),
                hasStoredCredentials = hasLibraryCreds,
                loans = cachedLibraryLoans?.loans.orEmpty(),
                loansUpdatedAtMs = cachedLibraryLoans?.updatedAtMs,
                loansFromCache = cachedLibraryLoans != null,
                history = cachedLibraryHistory?.history.orEmpty(),
                monthlyBorrowGoal = store.loadLibraryMonthlyGoal(),
                goalIncludeUnreturned = store.loadLibraryGoalIncludeUnreturned(),
                searchHistory = store.loadLibrarySearchHistory(),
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
            qzxyController.devicesByProject[projectId] = qzxy.devices
            qzxyController.selectedByProject[projectId] = qzxy.selectedDevices
            qzxyController.bleSessionsByProject[projectId] = qzxy.bleSessions
        }
        val hasSession = qzxy.session != null
        store.saveOnlineState(
            StoredOnlineState(
                qzxySession = qzxy.session?.copy(schoolName = qzxy.schoolName ?: qzxy.session.schoolName),
                qzxyPassword = qzxyController.qzxyPassword,
                qzxyAccountName = qzxy.accountName,
                qzxyStudentNumber = qzxy.studentNumber,
                qzxySchoolName = qzxy.schoolName ?: qzxy.session?.schoolName,
                devices = qzxy.devices,
                selectedDevices = qzxy.selectedDevices,
                bleSessions = qzxy.bleSessions,
                qzxyProjects = qzxy.projects,
                projectDevices = if (hasSession) qzxyController.devicesByProject.toMap() else emptyMap(),
                projectSelectedDevices = if (hasSession) qzxyController.selectedByProject.toMap() else emptyMap(),
                projectBleSessions = if (hasSession) qzxyController.bleSessionsByProject.toMap() else emptyMap(),
                xqeSession = xqe.session,
                xqePassword = xqeController.xqePassword,
                yktSession = ykt.session,
                yktLastAccount = ykt.lastAccount.ifBlank { ykt.session?.workNo.orEmpty() }.takeIf { it.isNotBlank() },
                libraryAccount = state.library.account.takeIf { state.library.hasStoredCredentials && it.isNotBlank() },
                libraryWebVpnPassword = libraryController.webVpnPassword.takeIf { state.library.hasStoredCredentials },
                libraryOpacPassword = libraryController.opacPassword.takeIf { state.library.hasStoredCredentials },
            ),
        )
    }

    private fun emitMessage(text: String) {
        _messages.tryEmit(text)
    }

    fun notify(text: String) = emitMessage(text)

    // ---------------------------------------------------------------------
    // Navigation, theme, budget & appearance
    // ---------------------------------------------------------------------

    private fun pushDetail(stack: List<DetailRoute>, route: DetailRoute): List<DetailRoute> {
        if (stack.lastOrNull() == route) return stack
        return stack.filterNot { it == route } + route
    }

    fun selectTab(tab: MainTab) {
        qzxyController.clearPendingDetailSwitch()
        if (_uiState.value.detail != null || _uiState.value.qzxy.ble.connected) qzxyController.disconnectBleTransport()
        _uiState.update { it.copy(tab = tab, detailStack = emptyList()) }
        if (tab == MainTab.TIMETABLE) focusXqeCurrentWeek()
    }

    fun openDetail(route: DetailRoute) {
        qzxyController.clearPendingDetailSwitch()
        _uiState.update { it.copy(detailStack = pushDetail(it.detailStack, route)) }
    }

    fun closeDetail() {
        val state = _uiState.value
        val current = state.detail ?: return
        if (current == DetailRoute.Ykt && state.ykt.paymentUrl != null) {
            dismissYktPayment()
            return
        }
        if (current is DetailRoute.LifeDevice && current.category == LifeCategory.SHOWER || state.qzxy.ble.connected) {
            qzxyController.disconnectBleTransport()
        }
        _uiState.update { it.copy(detailStack = it.detailStack.dropLast(1)) }
    }

    fun handleNotificationTarget(target: String) {
        when (target) {
            ReminderNotifications.NAV_TIMETABLE -> selectTab(MainTab.TIMETABLE)
            ReminderNotifications.NAV_LIFE -> selectTab(MainTab.LIFE)
            ReminderNotifications.NAV_SHOWER -> {
                val qzxy = _uiState.value.qzxy
                if (qzxy.isLoggedIn && qzxy.selectedDevice(LifeCategory.SHOWER) != null) {
                    _uiState.update { it.copy(tab = MainTab.LIFE, detailStack = listOf(DetailRoute.LifeDevice(LifeCategory.SHOWER))) }
                    refreshLifeUsage(LifeCategory.SHOWER)
                } else {
                    selectTab(MainTab.LIFE)
                }
            }
            ReminderNotifications.NAV_ADD_DEVICE -> {
                if (_uiState.value.qzxy.isLoggedIn) {
                    _uiState.update { it.copy(tab = MainTab.LIFE, detailStack = listOf(DetailRoute.AddDevice)) }
                } else {
                    _uiState.update { it.copy(tab = MainTab.LIFE, detailStack = listOf(DetailRoute.BindQzxy)) }
                }
            }
            ReminderNotifications.NAV_WASHER -> {
                val qzxy = _uiState.value.qzxy
                if (qzxy.isLoggedIn && qzxy.selectedDevice(LifeCategory.WASHER) != null) {
                    _uiState.update { it.copy(tab = MainTab.LIFE, detailStack = listOf(DetailRoute.Washer)) }
                    refreshWasher()
                } else {
                    selectTab(MainTab.LIFE)
                }
            }
            ReminderNotifications.NAV_HAIRDRYER -> {
                val qzxy = _uiState.value.qzxy
                if (qzxy.isLoggedIn && qzxy.selectedDevice(LifeCategory.HAIR_DRYER) != null) {
                    _uiState.update { it.copy(tab = MainTab.LIFE, detailStack = listOf(DetailRoute.HairDryer)) }
                    refreshHairdryer()
                } else {
                    selectTab(MainTab.LIFE)
                }
            }
            ReminderNotifications.NAV_YKT -> {
                _uiState.update { it.copy(detailStack = pushDetail(it.detailStack, DetailRoute.Ykt)) }
                if (_uiState.value.ykt.isLoggedIn) refreshYktBalance(announce = false)
            }
            ReminderNotifications.NAV_LIBRARY -> {
                _uiState.update { it.copy(detailStack = pushDetail(it.detailStack, DetailRoute.Library)) }
                val library = _uiState.value.library
                if (library.hasSavedSession && (!library.loansLoaded || library.loansFromCache)) {
                    loadLibraryLoans(force = true, announce = false)
                }
            }
            ReminderNotifications.NAV_ALERTS -> {
                _uiState.update { it.copy(detailStack = pushDetail(it.detailStack, DetailRoute.Alerts)) }
            }
        }
    }

    fun refreshHome() {
        val state = _uiState.value
        if (!state.qzxy.isLoggedIn && !state.xqe.isBound && !state.ykt.isLoggedIn && !state.library.hasSavedSession) {
            emitMessage("请先绑定趣智校园、喜鹊儿、校园一卡通或图书馆")
            return
        }
        if (state.qzxy.isLoggedIn) refreshQzxy()
        if (state.xqe.isBound) refreshXqeTimetable(announce = false)
        if (state.ykt.isLoggedIn) refreshYktBalance(announce = false)
        if (state.library.hasSavedSession) {
            loadLibraryLoans(force = true, announce = false)
            if (state.library.sessionValid) loadLibraryHistory(force = true, announce = false)
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        _uiState.update { it.copy(themeMode = mode) }
        store.saveThemeMode(mode)
    }

    fun setMonthlyBudget(yuan: Int?) {
        val normalized = yuan?.takeIf { it > 0 }
        _uiState.update { it.copy(monthlyBudgetYuan = normalized) }
        store.saveMonthlyBudgetYuan(normalized)
    }

    fun updateAppearance(config: AppearanceConfig) {
        val normalized = config.normalized()
        _uiState.update { it.copy(appearance = normalized) }
        store.saveAppearance(normalized)
    }

    fun resetAppearance() {
        _uiState.update {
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
    // Local reminders & live ongoing device countdown notifications
    // ---------------------------------------------------------------------

    fun updateReminderSettings(settings: ReminderSettings) {
        val normalized = ReminderPlanner.normalize(settings)
        _uiState.update { it.copy(reminders = normalized) }
        store.saveReminderSettings(normalized)
        runCatching { LibraryReminderScheduler.syncWithSettings(appContext, normalized) }
        syncPeriodicFeatures()
        if (normalized.lowBalanceReminderEnabled) {
            maybeNotifyYktLowBalance(_uiState.value.ykt.balance?.wallet0Cents)
        }
    }

    fun sendTestNotification() {
        val sent = ReminderNotifications.showTestNotification(appContext)
        emitMessage(
            if (sent) "已发送测试通知，请查看系统状态栏"
            else "未能发送通知，请先在系统设置中开启通知权限",
        )
    }

    private fun resolveActualCurrentWeekForReminders(state: CampusUiState): XqeWeek? {
        val xqe = state.xqe
        val session = xqe.session ?: return null
        val currentTerm = xqe.terms.firstOrNull { it.isCurrent } ?: xqe.selectedTerm
        val termCode = currentTerm?.code ?: xqe.week?.termCode ?: return null
        val today = LocalDate.now()
        val inMemoryCurrent = xqe.week?.takeIf { week ->
            week.termCode == termCode &&
                week.week == weekOfTerm(week.firstMonday, today, week.maxWeek.coerceAtLeast(1))
        }
        if (inMemoryCurrent != null) return inMemoryCurrent
        val cached = offlineCache.loadXqeTimetable(session.userId) ?: return null
        val anchor = cached.weeks.values.firstOrNull { it.termCode == termCode } ?: return null
        val maxWeek = maxOf(cached.maxWeek, anchor.maxWeek, 1)
        val actualWeekNo = weekOfTerm(anchor.firstMonday, today, maxWeek)
        val rawWeek = cached.weekFor(termCode, actualWeekNo) ?: return null
        val scope = SluBellSchedule.scheduleScopeKey(session.schoolCode, session.userId, termCode)
        val rooms = store.loadScopedCourseCustomRooms(scope)
        val times = store.loadScopedCourseCustomTimes(scope)
        return SluBellSchedule.applyToWeek(rawWeek, rooms, xqe.periodTimes.ifEmpty { cached.periodTimes }, times)
    }

    fun syncPeriodicFeatures() {
        val state = _uiState.value
        runCatching {
            if (!state.reminders.classReminderEnabled || !state.xqe.isBound) {
                ReminderScheduler.applyClassReminders(appContext, state.reminders, null, emptyMap())
            } else {
                val actualCurrentWeek = resolveActualCurrentWeekForReminders(state)
                if (actualCurrentWeek != null) {
                    ReminderScheduler.applyClassReminders(appContext, state.reminders, actualCurrentWeek, state.xqe.periodTimes)
                }
            }
        }
        runCatching { LibraryReminderScheduler.syncWithSettings(appContext, state.reminders) }
        syncDeviceReminders()
        CampusWidgets.refreshAll(appContext)
    }

    private fun syncDeviceReminders() {
        val state = _uiState.value
        runCatching {
            val settings = state.reminders
            val qzxy = state.qzxy
            val accountId = qzxy.session?.userId.orEmpty()
            val washer = qzxy.washer.ownStatus?.takeIf { it.isRunning }
            val washerDevice = qzxy.selectedDevice(LifeCategory.WASHER)
            val washerStateKnown = !qzxy.isLoggedIn || washerDevice == null || qzxy.washer.refreshedAtMs != null
            if (settings.deviceReminderEnabled && washer != null) {
                val now = System.currentTimeMillis()
                val remSec = washer.remainingSeconds.coerceAtLeast(0)
                val endAt = (qzxy.washer.refreshedAtMs ?: now) + remSec * 1000L
                val modeName = washer.modeName ?: "洗衣"
                if (endAt > now) {
                    ReminderScheduler.scheduleDeviceReminder(
                        context = appContext,
                        settings = settings,
                        kind = DeviceKind.WASHER,
                        endAtMs = endAt,
                        modeName = modeName,
                        accountId = accountId,
                        deviceSn = washerDevice?.snCode.orEmpty(),
                        orderId = washer.orderKey,
                    )
                }
                ReminderNotifications.showOngoingDeviceStatus(
                    context = appContext,
                    kind = DeviceKind.WASHER,
                    title = "洗衣机运行中 · $modeName",
                    subtitle = washerDevice?.let { qzxy.deviceLabel(it) }.orEmpty().ifBlank { "点击查看剩余时间与状态" },
                    anchorTimeMs = endAt,
                    countDown = true,
                    totalSeconds = washer.modeTimeSeconds.coerceAtLeast(remSec),
                    remainingSeconds = remSec,
                    navTarget = ReminderNotifications.NAV_WASHER,
                )
            } else if (!settings.deviceReminderEnabled || washerStateKnown) {
                ReminderScheduler.cancelDeviceReminder(appContext, DeviceKind.WASHER)
                ReminderNotifications.cancelOngoingDeviceStatus(appContext, DeviceKind.WASHER)
            }

            val order = qzxy.hairdryer.order?.takeIf { it.isActive }
            val dryerDevice = qzxy.selectedDevice(LifeCategory.HAIR_DRYER)
            val dryerStateKnown = !qzxy.isLoggedIn || dryerDevice == null || qzxy.hairdryer.refreshedAtMs != null
            if (settings.deviceReminderEnabled && order != null) {
                val now = System.currentTimeMillis()
                val hasReliableEnd = order.hasReliableEndTime
                if (hasReliableEnd) {
                    val started = order.startedAtMs!!
                    val totalSec = order.modeTimeSeconds
                    val endAt = started + totalSec * 1000L
                    val remSec = ((endAt - now) / 1000L).toInt().coerceAtLeast(0)
                    if (endAt > now) {
                        ReminderScheduler.scheduleDeviceReminder(
                            context = appContext,
                            settings = settings,
                            kind = DeviceKind.HAIRDRYER,
                            endAtMs = endAt,
                            modeName = order.modeName,
                            accountId = accountId,
                            deviceSn = dryerDevice?.snCode.orEmpty(),
                            orderId = order.orderNo,
                        )
                    } else {
                        ReminderScheduler.cancelDeviceReminder(appContext, DeviceKind.HAIRDRYER)
                    }
                    ReminderNotifications.showOngoingDeviceStatus(
                        context = appContext,
                        kind = DeviceKind.HAIRDRYER,
                        title = "吹风机运行中 · ${order.modeName}",
                        subtitle = dryerDevice?.let { qzxy.deviceLabel(it) }.orEmpty().ifBlank { "点击查看剩余时间或结束吹风" },
                        anchorTimeMs = endAt,
                        countDown = true,
                        totalSeconds = totalSec,
                        remainingSeconds = remSec,
                        navTarget = ReminderNotifications.NAV_HAIRDRYER,
                    )
                } else {
                    ReminderScheduler.cancelDeviceReminder(appContext, DeviceKind.HAIRDRYER)
                    ReminderNotifications.showOngoingDeviceStatus(
                        context = appContext,
                        kind = DeviceKind.HAIRDRYER,
                        title = "吹风机运行中 · ${order.modeName}",
                        subtitle = dryerDevice?.let { qzxy.deviceLabel(it) }.orEmpty().ifBlank { "点击查看状态或结束吹风" },
                        anchorTimeMs = order.refreshedAtMs ?: now,
                        countDown = false,
                        totalSeconds = 0,
                        remainingSeconds = 0,
                        navTarget = ReminderNotifications.NAV_HAIRDRYER,
                    )
                }
            } else if (!settings.deviceReminderEnabled || dryerStateKnown) {
                ReminderScheduler.cancelDeviceReminder(appContext, DeviceKind.HAIRDRYER)
                ReminderNotifications.cancelOngoingDeviceStatus(appContext, DeviceKind.HAIRDRYER)
            }

            val showerMine = qzxy.usage[LifeCategory.SHOWER] as? LifeUsageState.Mine
            val showerDevice = qzxy.selectedDevice(LifeCategory.SHOWER)
            if (settings.deviceReminderEnabled && showerMine != null) {
                val now = System.currentTimeMillis()
                val started = showerMine.startedAtMs ?: now
                val autoOff = showerMine.autoDisConSeconds?.takeIf { it > 0 }
                val isCountdown = autoOff != null
                val anchor = if (autoOff != null) started + autoOff * 1000L else started
                val remSec = if (autoOff != null) ((anchor - now) / 1000L).toInt().coerceAtLeast(0) else 0
                ReminderNotifications.showOngoingDeviceStatus(
                    context = appContext,
                    kind = DeviceKind.SHOWER,
                    title = "热水器使用中",
                    subtitle = showerDevice?.let { qzxy.deviceLabel(it) }.orEmpty().ifBlank { "点击进入热水控制页结算关闭" },
                    anchorTimeMs = anchor,
                    countDown = isCountdown,
                    totalSeconds = autoOff ?: 0,
                    remainingSeconds = remSec,
                    navTarget = ReminderNotifications.NAV_SHOWER,
                )
            } else {
                ReminderNotifications.cancelOngoingDeviceStatus(appContext, DeviceKind.SHOWER)
            }
        }
    }

    private fun cancelDeviceReminders() {
        runCatching {
            ReminderScheduler.cancelDeviceReminder(appContext, DeviceKind.WASHER)
            ReminderScheduler.cancelDeviceReminder(appContext, DeviceKind.HAIRDRYER)
            ReminderNotifications.cancelAllOngoingDeviceStatuses(appContext)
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
    // Delegated domain operations: Quzhi Campus
    // ---------------------------------------------------------------------

    fun renameDevice(device: QzxyDeviceInfo, alias: String) = qzxyController.renameDevice(device, alias)
    fun togglePinDevice(device: QzxyDeviceInfo) = qzxyController.togglePinDevice(device)
    fun clearQzxyAuthError() = qzxyController.clearAuthError()
    fun clearQzxyDeviceError() = qzxyController.clearDeviceError()
    fun submitQzxyLogin(phoneInput: String, password: String) = qzxyController.submitLogin(phoneInput, password)
    fun requestQzxySmsCode(phoneInput: String) = qzxyController.requestSmsCode(phoneInput)
    fun submitQzxySmsLogin(phoneInput: String, code: String) = qzxyController.submitSmsLogin(phoneInput, code)
    fun logoutQzxy() = qzxyController.logout()
    fun refreshQzxy() = qzxyController.refresh()
    fun loadQzxyProjects(force: Boolean = false) = qzxyController.loadProjects(force)
    fun switchQzxyProject(project: QzxyProject): Boolean = qzxyController.switchProject(project)
    fun rechargeProject(project: QzxyProject) = qzxyController.rechargeProject(project)
    fun loadProjectWalletSummaries(force: Boolean = false) = qzxyController.loadProjectWalletSummaries(force)
    fun loadAllProjectBills(force: Boolean = false) = qzxyController.loadAllProjectBills(force)
    fun submitDeviceCode(raw: String, fromBle: Boolean = false) = qzxyController.submitDeviceCode(raw, fromBle)
    fun selectDevice(category: LifeCategory, macAddress: String) = qzxyController.selectDevice(category, macAddress)
    fun unbindDevice(device: QzxyDeviceInfo) = qzxyController.unbindDevice(device)
    fun refreshLifeUsage(category: LifeCategory, announce: Boolean = false) = qzxyController.refreshLifeUsage(category, announce)
    fun setShowerChannel(device: QzxyDeviceInfo, useBluetooth: Boolean) = qzxyController.setShowerChannel(device, useBluetooth)
    fun startLifeWater(category: LifeCategory) = qzxyController.startLifeWater(category)
    fun stopLifeWater(category: LifeCategory) = qzxyController.stopLifeWater(category)
    fun refreshWasher(announce: Boolean = false) = qzxyController.refreshWasher(announce)
    fun loadWasherModes() = qzxyController.loadWasherModes()
    fun startWasher(mode: WasherMode) = qzxyController.startWasher(mode)
    fun refreshHairdryer(announce: Boolean = false) = qzxyController.refreshHairdryer(announce)
    fun loadHairdryerModes(force: Boolean = false) = qzxyController.loadHairdryerModes(force)
    fun startHairdryer(mode: WasherMode) = qzxyController.startHairdryer(mode)
    fun stopHairdryer() = qzxyController.stopHairdryer()
    fun openCampusCard() = qzxyController.openCampusCard()
    fun refreshCampusCardIfNeeded() = qzxyController.refreshCampusCardIfNeeded()
    fun refreshCampusCard(announce: Boolean = false) = qzxyController.refreshCampusCard(announce)
    fun loadRechargeOptions(force: Boolean = false) = qzxyController.loadRechargeOptions(force)
    fun selectRechargeChannel(channel: QzxyRechargeChannel) = qzxyController.selectRechargeChannel(channel)
    fun selectRechargePackage(typeId: Long) = qzxyController.selectRechargePackage(typeId)
    fun submitRecharge() = qzxyController.submitRecharge()
    fun ackPaymentLaunch(requestId: Long) = qzxyController.ackPaymentLaunch(requestId)
    fun notifyPaymentOpenFailed(requestId: Long, message: String) = qzxyController.notifyPaymentOpenFailed(requestId, message)
    fun completeAlipayPayment(requestId: Long, resultStatus: String?) = qzxyController.completeAlipayPayment(requestId, resultStatus)
    fun refreshAfterRecharge() = qzxyController.refreshAfterRecharge()

    // ---------------------------------------------------------------------
    // Delegated domain operations: 智慧校园一卡通
    // ---------------------------------------------------------------------

    fun clearYktAuthError() = yktController.clearAuthError()
    fun submitYktLogin(accountInput: String, password: String) = yktController.submitLogin(accountInput, password)
    fun logoutYkt() = yktController.logout()
    fun refreshYktBalance(announce: Boolean = false, afterPayment: Boolean = false) =
        yktController.refreshBalance(announce, afterPayment)
    fun loadYktChannels(force: Boolean = false) = yktController.loadChannels(force)
    fun selectYktAmount(raw: String) = yktController.selectAmount(raw)
    fun selectYktChannel(channel: YktPayChannel) = yktController.selectChannel(channel)
    fun submitYktRecharge() = yktController.submitRecharge()
    fun dismissYktPayment() = yktController.dismissPayment()
    fun markYktPaymentHandedOff(notice: String) = yktController.markPaymentHandedOff(notice)
    fun dismissYktAwaitingPayment() = yktController.dismissAwaitingPayment()
    fun refreshYktAfterPayment() = yktController.refreshAfterPayment()
    fun onYktAppResumed() = yktController.onAppResumed()
    fun loadYktTrades(force: Boolean = false) = yktController.loadTrades(force)
    fun loadMoreYktTrades() = yktController.loadMoreTrades()
    fun selectYktTradeDays(days: Int) = yktController.selectTradeDays(days)

    // ---------------------------------------------------------------------
    // Delegated domain operations: Library OPAC
    // ---------------------------------------------------------------------

    fun submitLibraryLogin(account: String, webVpnPassword: String, opacPassword: String) =
        libraryController.submitLogin(account, webVpnPassword, opacPassword)
    fun clearLibraryLoginError() = libraryController.clearLoginError()
    fun cancelFirstLoginPasswordChange() = libraryController.cancelFirstLoginPasswordChange()
    fun submitLibraryPasswordChange(oldPassword: String, newPassword: String, confirmPassword: String) =
        libraryController.submitPasswordChange(oldPassword, newPassword, confirmPassword)
    fun logoutLibrary() = libraryController.logout()
    fun loadLibraryLoans(force: Boolean = false, announce: Boolean = true) = libraryController.loadLoans(force, announce)
    fun loadLibraryHistory(force: Boolean = false, announce: Boolean = false) = libraryController.loadHistory(force, announce)
    fun renewLibraryLoan(loan: LibraryLoan) = libraryController.renewLoan(loan)
    fun searchLibraryBooks(query: String) = libraryController.searchBooks(query)
    fun loadLibrarySearchPage(page: Int) = libraryController.loadSearchPage(page)
    fun checkLibraryPageAvailability() = libraryController.checkCurrentPageAvailability()
    fun loadLibraryBook(id: String) = libraryController.loadBook(id)
    fun setLibraryMonthlyGoal(goal: Int) = libraryController.setMonthlyBorrowGoal(goal)
    fun setLibraryGoalIncludeUnreturned(include: Boolean) = libraryController.setGoalIncludeUnreturned(include)
    fun removeLibrarySearchHistory(keyword: String) = libraryController.removeSearchHistory(keyword)
    fun clearLibrarySearchHistory() = libraryController.clearSearchHistory()

    // ---------------------------------------------------------------------
    // Delegated domain operations: Xique'er timetable
    // ---------------------------------------------------------------------

    fun clearXqeBindError() = xqeController.clearBindError()
    fun loadXqeSchools(force: Boolean = false) = xqeController.loadSchools(force)
    fun updateXqeSchoolQuery(query: String) = xqeController.updateSchoolQuery(query)
    fun selectXqeSchool(school: XqeSchool) = xqeController.selectSchool(school)
    fun submitXqeLogin(accountInput: String, password: String) = xqeController.submitLogin(accountInput, password)
    fun refreshXqeTimetable(announce: Boolean = true) = xqeController.refreshTimetable(announce)
    fun prefetchNextWeekForPreview() = xqeController.prefetchNextWeekForPreview()
    fun openTimetableDay(week: Int, day: Int) = xqeController.openTimetableDay(week, day)
    fun focusXqeCurrentWeek() = xqeController.focusCurrentWeek()
    fun selectXqeTerm(term: XqeTerm, preferCurrentWeek: Boolean = false) = xqeController.selectTerm(term, preferCurrentWeek)
    fun selectXqeWeek(week: Int) = xqeController.selectWeek(week)
    fun selectXqeDay(day: Int) = xqeController.selectDay(day)
    fun setCourseCustomRoom(course: XqeCourse, rawRoom: String) {
        xqeController.setCourseCustomRoom(course, rawRoom)
        syncPeriodicFeatures()
    }
    fun setCourseCustomSchedule(
        course: XqeCourse,
        rawRoom: String,
        rawStartTime: String,
        rawEndTime: String,
    ): Boolean {
        val ok = xqeController.setCourseCustomSchedule(course, rawRoom, rawStartTime, rawEndTime)
        if (ok) syncPeriodicFeatures()
        return ok
    }
    fun logoutXqe() = xqeController.logout()
}

/** Convenience used by the timetable UI. */
fun XqeWeek.coursesOn(day: Int): List<XqeCourse> = coursesFor(day)

fun XqeWeek.dateFor(day: Int): LocalDate? = dateForXqeWeekday(firstMonday, week, day)
