package com.slu.campus.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.slu.campus.BuildConfig
import com.slu.campus.data.AppearanceConfig
import com.slu.campus.data.BackgroundImageStore
import com.slu.campus.data.ConfigBackupCodec
import com.slu.campus.data.ConfigImportMode
import com.slu.campus.data.LocalConfigBackup
import com.slu.campus.data.MainTab
import com.slu.campus.data.ReminderPlanner
import com.slu.campus.data.ReminderSettings
import com.slu.campus.data.ThemeMode
import com.slu.campus.domain.SluBellSchedule
import com.slu.campus.online.AppInstallLaunchResult
import com.slu.campus.online.AppUpdateApi
import com.slu.campus.online.AppUpdateInstaller
import com.slu.campus.online.AppUpdateRemote
import com.slu.campus.online.DormLeaveApi
import com.slu.campus.online.DormLeaveRemote
import com.slu.campus.online.EvaluateApplyPayload
import com.slu.campus.online.EvaluateAttachment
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
import com.slu.campus.online.SecondClassroomApi
import com.slu.campus.online.SecondClassroomDefaults
import com.slu.campus.online.SecondClassroomRemote
import com.slu.campus.online.StoredOnlineState
import com.slu.campus.online.WasherMode
import com.slu.campus.online.XiqueerApi
import com.slu.campus.online.XiqueerJwApi
import com.slu.campus.online.XqeCourse
import com.slu.campus.online.XqeExamRound
import com.slu.campus.online.XqeGradeFlag
import com.slu.campus.online.XqeJwRemote
import com.slu.campus.online.XqeRemote
import com.slu.campus.online.XqeSchool
import com.slu.campus.online.XqeTeacherRef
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
import com.slu.campus.ui.controllers.DormLeaveFeatureController
import com.slu.campus.ui.controllers.LibraryFeatureController
import com.slu.campus.ui.controllers.QzxyFeatureController
import com.slu.campus.ui.controllers.SecondClassroomFeatureController
import com.slu.campus.ui.controllers.XqeFeatureController
import com.slu.campus.ui.controllers.YktFeatureController
import com.slu.campus.widget.CampusWidgets
import com.slu.campus.widget.DeviceKind
import com.slu.campus.widget.DeviceLiveStatusService
import com.slu.campus.widget.LibraryReminderScheduler
import com.slu.campus.widget.LiveDeviceNotificationSpec
import com.slu.campus.widget.ReminderNotifications
import com.slu.campus.widget.ReminderScheduler
import com.slu.campus.widget.remainingSecondsUntil
import com.slu.campus.widget.washerLiveEndAtMs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.Base64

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
    // Production app enables live user-confirmed submissions; unit tests always inject fakes or default-blocked SecondClassroomApi().
    secondClassroomRemote: SecondClassroomRemote = SecondClassroomApi(allowLiveWriteSubmit = true),
    xqeJwRemote: XqeJwRemote = XiqueerJwApi(),
    private val appUpdateRemote: AppUpdateRemote = AppUpdateApi(),
    dormRemote: DormLeaveRemote = DormLeaveApi(allowLiveWriteSubmit = true),
) : AndroidViewModel(application) {

    private val bleTransport: BleClient by lazy { bleClient ?: AndroidBleClient(application) }
    private val appContext: Context get() = getApplication<Application>().applicationContext
    private val offlineCache: OfflineCacheStore = OfflineCacheStore(application)
    private var updateCheckJob: Job? = null
    private var updateDownloadJob: Job? = null
    @Volatile private var updateDownloadGeneration = 0L
    private var liveStatusTickerJob: Job? = null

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
        override fun selectTab(tab: MainTab) = this@CampusViewModel.showTab(tab)
        override fun syncDeviceReminders() = this@CampusViewModel.syncDeviceReminders()
        override fun cancelDeviceReminders() = this@CampusViewModel.cancelDeviceReminders()
        override fun maybeNotifyYktLowBalance(walletCents: Long?) =
            this@CampusViewModel.maybeNotifyYktLowBalance(walletCents)
    }

    private val qzxyController = QzxyFeatureController(featureHost, qzxyRemote) { bleTransport }
    private val yktController = YktFeatureController(featureHost, yktRemote)
    private val xqeController = XqeFeatureController(featureHost, xqeRemote, xqeJwRemote)
    private val libraryController = LibraryFeatureController(featureHost, libraryRemote)
    private val secondClassroomController = SecondClassroomFeatureController(featureHost, secondClassroomRemote)
    private val dormController = DormLeaveFeatureController(featureHost, dormRemote)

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
            if (state.secondClassroom.isLoggedIn) {
                loadSecondClassroomHome(force = false)
            }
            viewModelScope.launch {
                delay(2500L)
                checkForAppUpdate(manual = false)
            }
        }
    }

    private fun buildInitialState(): CampusUiState {
        val persisted = store.loadOnlineState()
        qzxyController.qzxyPassword = persisted.qzxyPassword
        xqeController.xqePassword = persisted.xqePassword
        libraryController.webVpnPassword = persisted.libraryWebVpnPassword
        libraryController.opacPassword = persisted.libraryOpacPassword
        dormController.dormPassword = persisted.dormPassword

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
        // Migrate legacy rows that had no explicit projectId and aggregate every project so one
        // project's binding never hides devices bound under another project.
        qzxyController.devicesByProject.entries.forEach { entry ->
            val projectId = entry.key
            entry.setValue(entry.value.map { device ->
                if (device.projectId.isNullOrBlank() || device.projectId == "0") device.copy(projectId = projectId)
                else device
            })
        }
        val activeDevices = qzxyController.devicesByProject.values.flatten()
            .distinctBy { QzxyDeviceInfo.normalizeMac(it.macAddress).ifBlank { it.snCode } }
        val activeSelected = buildMap {
            qzxyController.selectedByProject.forEach { (projectId, selected) ->
                if (projectId != activeProjectId) selected.forEach { (category, mac) -> putIfAbsent(category, mac) }
            }
            val activeMap = activeProjectId?.let { qzxyController.selectedByProject[it] }
                ?: persisted.selectedDevices
            putAll(activeMap)
        }
        val activeBleSessions = buildMap {
            qzxyController.bleSessionsByProject.forEach { (projectId, sessions) ->
                if (projectId != activeProjectId) putAll(sessions)
            }
            val activeMap = activeProjectId?.let { qzxyController.bleSessionsByProject[it] }
                ?: persisted.bleSessions
            putAll(activeMap)
        }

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
        val cachedDorm = persisted.dormSession?.let { offlineCache.loadDormLeave(it.account) }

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
                academic = com.slu.campus.ui.XqeAcademicUiState(
                    customExams = persisted.xqeSession?.let { session ->
                        if (session.schoolCode.isBlank() || session.userId.isBlank()) emptyList()
                        else store.loadCustomXqeExams("${session.schoolCode.trim()}:${session.userId.trim()}")
                    }.orEmpty(),
                ),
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
            secondClassroom = SecondClassroomUiState(
                session = persisted.secondClassroomSession,
                lastAccount = persisted.secondClassroomLastAccount
                    ?: persisted.secondClassroomSession?.account.orEmpty(),
            ),
            dorm = DormLeaveUiState(
                session = persisted.dormSession,
                hasStoredPassword = !persisted.dormPassword.isNullOrBlank(),
                lastAccount = persisted.dormLastAccount
                    ?: persisted.dormSession?.account.orEmpty(),
                leaveTypes = cachedDorm?.leaveTypes.orEmpty(),
                campuses = cachedDorm?.campuses.orEmpty(),
                latestRecord = cachedDorm?.latestRecord,
                records = cachedDorm?.records.orEmpty(),
                totalCount = cachedDorm?.totalCount ?: 0,
                loaded = cachedDorm != null,
                fromCache = cachedDorm != null,
                updatedAtMs = cachedDorm?.updatedAtMs,
            ),
            appUpdate = AppUpdateUiState(
                ignoredVersion = store.loadIgnoredUpdateVersion(),
                lastCheckedAtMs = store.loadLastAutoUpdateCheckMs().takeIf { it > 0L },
            ),
        )
    }

    private fun persistOnline() {
        val state = _uiState.value
        val qzxy = state.qzxy
        val xqe = state.xqe
        val ykt = state.ykt
        val projectId = qzxy.session?.projectId
        if (!projectId.isNullOrBlank()) qzxyController.syncProjectMapsFromState()
        val hasSession = qzxy.session != null
        store.saveOnlineState(
            StoredOnlineState(
                qzxySession = qzxy.session?.copy(schoolName = qzxy.schoolName ?: qzxy.session.schoolName),
                qzxyPassword = qzxyController.qzxyPassword,
                qzxyAccountName = qzxy.accountName,
                qzxyStudentNumber = qzxy.studentNumber,
                qzxySchoolName = qzxy.schoolName ?: qzxy.session?.schoolName,
                devices = projectId?.let { qzxyController.devicesByProject[it] }.orEmpty(),
                selectedDevices = projectId?.let { qzxyController.selectedByProject[it] }.orEmpty(),
                bleSessions = projectId?.let { qzxyController.bleSessionsByProject[it] }.orEmpty(),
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
                secondClassroomSession = state.secondClassroom.session,
                secondClassroomLastAccount = state.secondClassroom.lastAccount
                    .ifBlank { state.secondClassroom.session?.account.orEmpty() }
                    .takeIf { it.isNotBlank() },
                dormSession = state.dorm.session,
                dormPassword = dormController.dormPassword.takeIf { state.dorm.session != null },
                dormLastAccount = state.dorm.lastAccount
                    .ifBlank { state.dorm.session?.account.orEmpty() }
                    .takeIf { it.isNotBlank() },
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
        // A search is transient. Back from a result should return to the original screen.
        return stack.filterNot { it == route || it == DetailRoute.FeatureSearch } + route
    }

    fun selectTab(tab: MainTab) {
        showTab(tab)
        if (tab == MainTab.TIMETABLE) focusXqeCurrentWeek()
    }

    // An explicit calendar or course link supplies its own target week.
    private fun showTab(tab: MainTab) {
        if (_uiState.value.detail != null || _uiState.value.qzxy.ble.connected) qzxyController.disconnectBleTransport()
        _uiState.update {
            it.copy(tab = tab, detailStack = emptyList(), timetablePanel = TimetablePanel.COURSES, profileDialog = null)
        }
    }

    fun selectTimetablePanel(panel: TimetablePanel) {
        _uiState.update { it.copy(timetablePanel = panel) }
    }

    fun openProfileDialog(dialog: ProfileDialog) {
        if (_uiState.value.tab != MainTab.PROFILE || _uiState.value.detail != null) selectTab(MainTab.PROFILE)
        _uiState.update { it.copy(profileDialog = dialog) }
    }

    fun dismissProfileDialog() {
        _uiState.update { it.copy(profileDialog = null) }
    }

    fun openDetail(route: DetailRoute) {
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
            ReminderNotifications.NAV_DRINKING -> {
                val qzxy = _uiState.value.qzxy
                if (qzxy.isLoggedIn && qzxy.selectedDevice(LifeCategory.DRINKING) != null) {
                    _uiState.update { it.copy(tab = MainTab.LIFE, detailStack = listOf(DetailRoute.LifeDevice(LifeCategory.DRINKING))) }
                    refreshLifeUsage(LifeCategory.DRINKING)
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
            ReminderNotifications.NAV_EXAMS -> {
                _uiState.update { it.copy(detailStack = pushDetail(it.detailStack, DetailRoute.XqeAcademic(initialSection = 1))) }
            }
            ReminderNotifications.NAV_GRADES -> {
                _uiState.update { it.copy(detailStack = pushDetail(it.detailStack, DetailRoute.XqeAcademic(initialSection = 0))) }
            }
            ReminderNotifications.NAV_DORM -> {
                val targetRoute = if (_uiState.value.dorm.isBound) DetailRoute.DormLeave else DetailRoute.DormLogin
                _uiState.update { it.copy(detailStack = pushDetail(it.detailStack, targetRoute)) }
            }
        }
    }

    fun refreshHome() {
        val state = _uiState.value
        if (!state.qzxy.isLoggedIn && !state.xqe.isBound && !state.ykt.isLoggedIn &&
            !state.library.hasSavedSession && !state.secondClassroom.isLoggedIn
        ) {
            emitMessage("请先绑定趣智校园、喜鹊儿、校园一卡通、图书馆或第二课堂")
            return
        }
        if (state.qzxy.isLoggedIn) {
            refreshQzxy()
            refreshBoundDeviceStatuses()
        }
        if (state.xqe.isBound) refreshXqeTimetable(announce = false)
        if (state.ykt.isLoggedIn) refreshYktBalance(announce = false)
        if (state.library.hasSavedSession) {
            loadLibraryLoans(force = true, announce = false)
            if (state.library.sessionValid) loadLibraryHistory(force = true, announce = false)
        }
        if (state.secondClassroom.isLoggedIn) {
            loadSecondClassroomHome(force = true, announce = false)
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

    // Slider gestures can update the preview many times. Persist only the final value.
    private var appearancePending = false

    fun previewAppearance(config: AppearanceConfig) {
        val normalized = config.normalized()
        if (normalized == _uiState.value.appearance) return
        _uiState.update { it.copy(appearance = normalized) }
        appearancePending = true
    }

    fun commitAppearance() {
        if (!appearancePending) return
        store.saveAppearance(_uiState.value.appearance)
        appearancePending = false
    }

    fun updateAppearance(config: AppearanceConfig) {
        previewAppearance(config)
        commitAppearance()
    }

    fun resetAppearance() {
        appearancePending = false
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
    // Local non-secret configuration backup & import (never touches CredentialVault)
    // ---------------------------------------------------------------------

    private fun courseAccountPrefix(): String? = _uiState.value.xqe.session
        ?.takeIf { it.userId.isNotBlank() }
        ?.let { SluBellSchedule.scheduleScopeKey(it.schoolCode, it.userId, "") }

    private suspend fun buildCurrentConfigBackup(
        includeWallpapers: Boolean,
        account: String? = courseAccountPrefix(),
    ): LocalConfigBackup =
        withContext(Dispatchers.IO) {
            val courses = store.loadCourseSettingsForBackup(account)
            val appearance = store.loadAppearance()
            val globalBgB64 = if (includeWallpapers) {
                BackgroundImageStore.encodeBackgroundAsBase64(appContext, appearance.globalBgImagePath)
            } else {
                null
            }
            val timetableBgB64 = if (includeWallpapers) {
                BackgroundImageStore.encodeBackgroundAsBase64(appContext, appearance.timetable.customBgImagePath)
            } else {
                null
            }
            LocalConfigBackup(
                schemaVersion = ConfigBackupCodec.CURRENT_SCHEMA_VERSION,
                appVersionName = BuildConfig.VERSION_NAME,
                exportedAtMs = System.currentTimeMillis(),
                themeMode = store.loadThemeMode(),
                appearance = appearance,
                reminders = store.loadReminderSettings(),
                deviceAliases = store.loadDeviceAliases(),
                pinnedDeviceMacs = store.loadPinnedDeviceMacs(),
                monthlyBudgetYuan = store.loadMonthlyBudgetYuan(),
                libraryMonthlyGoal = store.loadLibraryMonthlyGoal(),
                libraryGoalIncludeUnreturned = store.loadLibraryGoalIncludeUnreturned(),
                courseCustomRooms = if (account == null) store.loadCourseCustomRooms() else emptyMap(),
                courseCustomTimes = if (account == null) store.loadCourseCustomTimes() else emptyMap(),
                courseCustomRoomsByTerm = courses.courseCustomRoomsByTerm,
                courseCustomTimesByTerm = courses.courseCustomTimesByTerm,
                globalBgBase64 = globalBgB64,
                timetableBgBase64 = timetableBgB64,
            )
        }

    suspend fun exportConfigBackupJson(includeWallpapers: Boolean): String {
        val snapshot = buildCurrentConfigBackup(includeWallpapers = includeWallpapers)
        return ConfigBackupCodec.encode(snapshot)
    }

    fun parseConfigBackupJson(rawJson: String): Result<LocalConfigBackup> =
        ConfigBackupCodec.decode(rawJson)

    suspend fun applyConfigBackup(incoming: LocalConfigBackup, mode: ConfigImportMode) {
        val currentAppearance = store.loadAppearance()
        val account = courseAccountPrefix()
        val currentSnapshot = buildCurrentConfigBackup(includeWallpapers = false, account = account)
        val merged = ConfigBackupCodec.merge(currentSnapshot, incoming, mode)
        val overwrite = mode == ConfigImportMode.OVERWRITE
        val hasTerms = merged.courseCustomRoomsByTerm.isNotEmpty() || merged.courseCustomTimesByTerm.isNotEmpty()

        // Restore embedded wallpapers safely into app-private sandbox; otherwise preserve local wallpaper paths.
        val resolvedGlobalPath = if (!merged.globalBgBase64.isNullOrBlank() &&
            (overwrite || !BackgroundImageStore.isUsablePath(appContext, currentAppearance.globalBgImagePath))
        ) {
            val bytes = runCatching { Base64.getDecoder().decode(merged.globalBgBase64) }.getOrNull()
            bytes?.let { BackgroundImageStore.importImageBytes(appContext, it, BackgroundImageStore.SLOT_GLOBAL) }
                ?: currentAppearance.globalBgImagePath
        } else {
            currentAppearance.globalBgImagePath
        }
        val resolvedTimetablePath = if (!merged.timetableBgBase64.isNullOrBlank() &&
            (overwrite || !BackgroundImageStore.isUsablePath(appContext, currentAppearance.timetable.customBgImagePath))
        ) {
            val bytes = runCatching { Base64.getDecoder().decode(merged.timetableBgBase64) }.getOrNull()
            bytes?.let { BackgroundImageStore.importImageBytes(appContext, it, BackgroundImageStore.SLOT_TIMETABLE) }
                ?: currentAppearance.timetable.customBgImagePath
        } else {
            currentAppearance.timetable.customBgImagePath
        }
        val restoredAppearance = merged.appearance.copy(
            globalBgImagePath = resolvedGlobalPath,
            timetable = merged.appearance.timetable.copy(customBgImagePath = resolvedTimetablePath),
        ).normalized()

        withContext(Dispatchers.IO) {
            store.saveThemeMode(merged.themeMode)
            store.saveAppearance(restoredAppearance)
            store.saveReminderSettings(merged.reminders)
            store.saveDeviceAliases(merged.deviceAliases)
            store.savePinnedDeviceMacs(merged.pinnedDeviceMacs)
            store.saveMonthlyBudgetYuan(merged.monthlyBudgetYuan)
            store.saveLibraryMonthlyGoal(merged.libraryMonthlyGoal)
            store.saveLibraryGoalIncludeUnreturned(merged.libraryGoalIncludeUnreturned)
            if (account == null) {
                store.saveCourseCustomRooms(merged.courseCustomRooms)
                store.saveCourseCustomTimes(merged.courseCustomTimes)
            }
            store.restoreCourseSettings(account, merged, overwrite)
        }

        _uiState.update { state ->
            state.copy(
                themeMode = merged.themeMode,
                appearance = restoredAppearance,
                reminders = merged.reminders,
                monthlyBudgetYuan = merged.monthlyBudgetYuan,
                qzxy = state.qzxy.copy(
                    deviceAliases = merged.deviceAliases,
                    pinnedDeviceMacs = merged.pinnedDeviceMacs,
                ),
                library = state.library.copy(
                    monthlyBorrowGoal = merged.libraryMonthlyGoal,
                    goalIncludeUnreturned = merged.libraryGoalIncludeUnreturned,
                ),
            )
        }
        xqeController.reloadCustomScheduleOverrides()
        runCatching { LibraryReminderScheduler.syncWithSettings(appContext, merged.reminders) }
        syncPeriodicFeatures()
        CampusWidgets.refreshAll(appContext)
        emitMessage(
            when {
                account == null && hasTerms -> "分学期课表设置已暂存，可在未登录时导出。请登录目标喜鹊儿账号后重新导入。"
                overwrite -> "已恢复本地配置备份"
                else -> "已合并导入本地配置备份"
            },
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

    private fun resolveActualWeekForReminders(state: CampusUiState, weekOffset: Int = 0): XqeWeek? {
        val xqe = state.xqe
        val session = xqe.session ?: return null
        val currentTerm = xqe.terms.firstOrNull { it.isCurrent } ?: xqe.selectedTerm
        val termCode = currentTerm?.code ?: xqe.week?.termCode ?: return null
        val today = LocalDate.now()
        val anchorWeek = xqe.week ?: xqe.nextWeekCache
        if (anchorWeek != null && anchorWeek.termCode == termCode) {
            val maxWeek = maxOf(xqe.maxWeek, anchorWeek.maxWeek, 1)
            val targetWeekNo = weekOfTerm(anchorWeek.firstMonday, today, maxWeek) + weekOffset
            val inMemory = if (weekOffset == 0) {
                xqe.week?.takeIf { it.termCode == termCode && it.week == targetWeekNo }
            } else {
                xqe.nextWeekCache?.takeIf { it.termCode == termCode && it.week == targetWeekNo }
            }
            if (inMemory != null) return inMemory
        }
        val cached = offlineCache.loadXqeTimetable(session.userId) ?: return null
        val anchor = cached.weeks.values.firstOrNull { it.termCode == termCode } ?: return null
        val maxWeek = maxOf(cached.maxWeek, anchor.maxWeek, 1)
        val actualWeekNo = weekOfTerm(anchor.firstMonday, today, maxWeek) + weekOffset
        if (weekOffset != 0) {
            xqe.nextWeekCache?.takeIf { it.termCode == termCode && it.week == actualWeekNo }?.let { return it }
        }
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
                xqeController.prefetchNextWeekForPreview()
                val actualCurrentWeek = resolveActualWeekForReminders(state, 0)
                if (actualCurrentWeek != null) {
                    val actualNextWeek = resolveActualWeekForReminders(state, 1)
                    ReminderScheduler.applyClassReminders(
                        context = appContext,
                        settings = state.reminders,
                        week = actualCurrentWeek,
                        periods = state.xqe.periodTimes,
                        nextWeek = actualNextWeek,
                    )
                }
            }
        }
        runCatching { LibraryReminderScheduler.syncWithSettings(appContext, state.reminders) }
        syncDeviceReminders()
        CampusWidgets.refreshAll(appContext)
    }

    private fun syncDeviceReminders(updateAlarms: Boolean = true, fromTicker: Boolean = false) {
        val state = _uiState.value
        runCatching {
            val settings = state.reminders
            val qzxy = state.qzxy
            val accountId = qzxy.session?.userId.orEmpty()
            val liveHosts = mutableListOf<LiveDeviceNotificationSpec>()

            fun keepWhileLoading(kind: DeviceKind, device: QzxyDeviceInfo?) {
                if (!settings.deviceReminderEnabled || device == null) return
                val running = DeviceLiveStatusService.activeCountdown(kind) ?: return
                if (ReminderScheduler.ownsCountdown(appContext, running, accountId, device.snCode)) {
                    liveHosts += running
                }
            }

            fun showLive(spec: LiveDeviceNotificationSpec) {
                val shown = ReminderNotifications.showOngoingDeviceStatus(appContext, spec)
                if (shown && spec.canHostCountdown(System.currentTimeMillis())) liveHosts += spec
            }

            val now = System.currentTimeMillis()
            val washer = qzxy.washer.ownStatus?.takeIf { it.isRunning }
            val washerDevice = qzxy.selectedDevice(LifeCategory.WASHER)
            val washerStateKnown = !qzxy.isLoggedIn || washerDevice == null || qzxy.washer.refreshedAtMs != null
            if (settings.deviceReminderEnabled && washer != null) {
                val endAt = washerLiveEndAtMs(washer, qzxy.washer.refreshedAtMs)
                val modeName = washer.modeName ?: "洗衣"
                if (endAt != null) {
                    if (updateAlarms) {
                        ReminderScheduler.scheduleDeviceReminder(
                            context = appContext,
                            settings = settings,
                            kind = DeviceKind.WASHER,
                            endAtMs = endAt,
                            modeName = modeName,
                            accountId = accountId,
                            deviceSn = washerDevice?.snCode.orEmpty(),
                            orderId = washer.orderKey,
                            projectId = washerDevice?.projectId.orEmpty(),
                        )
                    }
                    val remSec = remainingSecondsUntil(endAt, now)
                    if (remSec <= 0) {
                        // The finish alarm takes over; remove the countdown at zero instead of
                        // letting Android's native Chronometer continue into negative values.
                        ReminderNotifications.cancelOngoingDeviceStatus(appContext, DeviceKind.WASHER)
                    } else {
                        val total = washer.modeTimeSeconds.coerceAtLeast(washer.remainingSeconds.coerceAtLeast(0))
                        showLive(
                            LiveDeviceNotificationSpec(
                                kind = DeviceKind.WASHER,
                                title = "洗衣机运行中 · $modeName",
                                subtitle = washerDevice?.let { qzxy.deviceLabel(it) }.orEmpty().ifBlank { "点击查看剩余时间与状态" },
                                anchorTimeMs = endAt,
                                countDown = true,
                                totalSeconds = total,
                                remainingSeconds = remSec,
                                navTarget = ReminderNotifications.NAV_WASHER,
                            ),
                        )
                    }
                } else if (!fromTicker) {
                    if (updateAlarms) ReminderScheduler.cancelDeviceReminder(appContext, DeviceKind.WASHER)
                    // A refreshed own order without a positive remainder is shown as pending, not
                    // as a running timer that could go negative.
                    showLive(
                        LiveDeviceNotificationSpec(
                            kind = DeviceKind.WASHER,
                            title = "洗衣机运行中 · $modeName",
                            subtitle = washerDevice?.let { qzxy.deviceLabel(it) }.orEmpty().ifBlank { "点击查看剩余时间与状态" },
                            anchorTimeMs = qzxy.washer.refreshedAtMs ?: now,
                            countDown = true,
                            totalSeconds = washer.modeTimeSeconds.coerceAtLeast(1),
                            remainingSeconds = 0,
                            navTarget = ReminderNotifications.NAV_WASHER,
                        ),
                    )
                }
            } else if (!settings.deviceReminderEnabled || washerStateKnown) {
                if (updateAlarms) ReminderScheduler.cancelDeviceReminder(appContext, DeviceKind.WASHER)
                ReminderNotifications.cancelOngoingDeviceStatus(appContext, DeviceKind.WASHER)
            } else {
                keepWhileLoading(DeviceKind.WASHER, washerDevice)
            }

            val order = qzxy.hairdryer.order?.takeIf { it.isActive }
            val dryerDevice = qzxy.selectedDevice(LifeCategory.HAIR_DRYER)
            val dryerStateKnown = !qzxy.isLoggedIn || dryerDevice == null || qzxy.hairdryer.refreshedAtMs != null
            if (settings.deviceReminderEnabled && order != null) {
                if (order.hasReliableEndTime) {
                    val totalSec = order.modeTimeSeconds
                    val endAt = order.startedAtMs!! + totalSec * 1000L
                    val remSec = remainingSecondsUntil(endAt, now)
                    if (updateAlarms) {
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
                                projectId = dryerDevice?.projectId.orEmpty(),
                            )
                        } else {
                            ReminderScheduler.cancelDeviceReminder(appContext, DeviceKind.HAIRDRYER)
                        }
                    }
                    if (remSec <= 0) {
                        ReminderNotifications.cancelOngoingDeviceStatus(appContext, DeviceKind.HAIRDRYER)
                    } else {
                        showLive(
                            LiveDeviceNotificationSpec(
                                kind = DeviceKind.HAIRDRYER,
                                title = "吹风机运行中 · ${order.modeName}",
                                subtitle = dryerDevice?.let { qzxy.deviceLabel(it) }.orEmpty().ifBlank { "点击查看剩余时间或结束吹风" },
                                anchorTimeMs = endAt,
                                countDown = true,
                                totalSeconds = totalSec,
                                remainingSeconds = remSec,
                                navTarget = ReminderNotifications.NAV_HAIRDRYER,
                            ),
                        )
                    }
                } else {
                    if (updateAlarms) ReminderScheduler.cancelDeviceReminder(appContext, DeviceKind.HAIRDRYER)
                    showLive(
                        LiveDeviceNotificationSpec(
                            kind = DeviceKind.HAIRDRYER,
                            title = "吹风机运行中 · ${order.modeName}",
                            subtitle = dryerDevice?.let { qzxy.deviceLabel(it) }.orEmpty().ifBlank { "点击查看状态或结束吹风" },
                            anchorTimeMs = order.refreshedAtMs ?: now,
                            countDown = false,
                            totalSeconds = 0,
                            remainingSeconds = 0,
                            navTarget = ReminderNotifications.NAV_HAIRDRYER,
                        ),
                    )
                }
            } else if (!settings.deviceReminderEnabled || dryerStateKnown) {
                if (updateAlarms) ReminderScheduler.cancelDeviceReminder(appContext, DeviceKind.HAIRDRYER)
                ReminderNotifications.cancelOngoingDeviceStatus(appContext, DeviceKind.HAIRDRYER)
            } else {
                keepWhileLoading(DeviceKind.HAIRDRYER, dryerDevice)
            }

            listOf(LifeCategory.SHOWER, LifeCategory.DRINKING).forEach { category ->
                val kind = if (category == LifeCategory.SHOWER) DeviceKind.SHOWER else DeviceKind.DRINKING
                val usage = qzxy.usage[category]
                val mine = usage as? LifeUsageState.Mine
                val device = qzxy.selectedDevice(category)
                val stateKnown = !qzxy.isLoggedIn || device == null ||
                    (usage != null && usage !is LifeUsageState.Unknown)
                if (mine != null) {
                    val projectId = device?.projectId?.takeIf { it.isNotBlank() && it != "0" }
                        ?: qzxy.session?.projectId.orEmpty()
                    val recovered = if (mine.startedAtMs == null || (mine.autoDisConSeconds ?: 0) <= 0) {
                        ReminderScheduler.savedCountdown(
                            appContext, kind, accountId, device?.snCode.orEmpty(), mine.order.orderNo.orEmpty(), projectId,
                        )
                    } else null
                    val autoOff = (recovered?.durationSeconds ?: mine.autoDisConSeconds ?: 0).coerceAtLeast(0)
                    val canCountdown = autoOff > 0 && (recovered != null || mine.startedAtMs != null)
                    val anchor = recovered?.endAtMs ?: ((mine.startedAtMs ?: now) + autoOff * 1000L)
                    if (canCountdown) {
                        if (updateAlarms) {
                            ReminderScheduler.scheduleDeviceReminder(
                                context = appContext,
                                settings = settings,
                                kind = kind,
                                endAtMs = anchor,
                                modeName = category.label,
                                displayName = device?.let { qzxy.deviceLabel(it) }.orEmpty().ifBlank { category.label },
                                accountId = accountId,
                                deviceSn = device?.snCode.orEmpty(),
                                orderId = mine.order.orderNo.orEmpty(),
                                projectId = projectId,
                                requireUserSetting = false,
                                durationSeconds = autoOff,
                            )
                        }
                    } else if (updateAlarms && recovered == null) {
                        ReminderScheduler.cancelDeviceReminder(appContext, kind, cancelRetry = false)
                    }
                    if (settings.deviceReminderEnabled) {
                        val remSec = if (canCountdown) remainingSecondsUntil(anchor, now) else 0
                        if (canCountdown && remSec <= 0) {
                            ReminderNotifications.cancelOngoingDeviceStatus(appContext, kind)
                        } else {
                            showLive(
                                LiveDeviceNotificationSpec(
                                    kind = kind,
                                    title = if (category == LifeCategory.SHOWER) "热水器使用中" else "直饮水机使用中",
                                    subtitle = device?.let { qzxy.deviceLabel(it) }.orEmpty().ifBlank {
                                        if (category == LifeCategory.SHOWER) "点击进入热水控制页结算关闭" else "点击进入饮水控制页结算关闭"
                                    },
                                    anchorTimeMs = anchor,
                                    countDown = canCountdown,
                                    totalSeconds = if (canCountdown) autoOff else 0,
                                    remainingSeconds = remSec,
                                    navTarget = if (category == LifeCategory.SHOWER) {
                                        ReminderNotifications.NAV_SHOWER
                                    } else {
                                        ReminderNotifications.NAV_DRINKING
                                    },
                                ),
                            )
                        }
                    } else {
                        ReminderNotifications.cancelOngoingDeviceStatus(appContext, kind)
                    }
                } else if (stateKnown) {
                    if (updateAlarms) ReminderScheduler.cancelDeviceReminder(appContext, kind, cancelRetry = !qzxy.isLoggedIn)
                    ReminderNotifications.cancelOngoingDeviceStatus(appContext, kind)
                } else if (settings.deviceReminderEnabled) {
                    keepWhileLoading(kind, device)
                } else {
                    ReminderNotifications.cancelOngoingDeviceStatus(appContext, kind)
                }
            }
            DeviceLiveStatusService.syncActive(appContext, liveHosts)
            // Only wake the ViewModel at the nearest deadline. The service also works without a UI.
            if (updateAlarms) liveStatusTickerJob?.cancel()
            val nextEnd = liveHosts.minOfOrNull { it.anchorTimeMs }
            liveStatusTickerJob = nextEnd?.let { endAt ->
                viewModelScope.launch {
                    delay((endAt - System.currentTimeMillis()).coerceAtLeast(0L) + 20L)
                    syncDeviceReminders(updateAlarms = false, fromTicker = true)
                }
            }
        }
    }

    private fun cancelDeviceReminders() {
        liveStatusTickerJob?.cancel()
        liveStatusTickerJob = null
        runCatching {
            ReminderScheduler.cancelDeviceReminder(appContext, DeviceKind.WASHER)
            ReminderScheduler.cancelDeviceReminder(appContext, DeviceKind.HAIRDRYER)
            ReminderScheduler.cancelDeviceReminder(appContext, DeviceKind.SHOWER)
            ReminderScheduler.cancelDeviceReminder(appContext, DeviceKind.DRINKING)
            ReminderNotifications.cancelAllOngoingDeviceStatuses(appContext)
            DeviceLiveStatusService.stop(appContext)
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
    /** Header / pull-to-refresh on 生活 refreshes both independent accounts when logged in. */
    fun refreshLifeOverview() {
        val state = _uiState.value
        if (state.qzxy.isLoggedIn) refreshQzxy()
        if (state.qzxy.isLoggedIn) qzxyController.refreshBoundDeviceStatuses()
        if (state.ykt.isLoggedIn) refreshYktBalance(announce = false)
    }
    fun refreshBoundDeviceStatuses() = qzxyController.refreshBoundDeviceStatuses()
    fun refreshVisibleWashers() = qzxyController.refreshBoundDeviceStatuses(washersOnly = true)
    fun loadQzxyProjects(force: Boolean = false) = qzxyController.loadProjects(force)
    fun switchQzxyProject(project: QzxyProject): Boolean = qzxyController.switchProject(project)
    fun rechargeProject(project: QzxyProject) = qzxyController.rechargeProject(project)
    fun loadProjectWalletSummaries(force: Boolean = false) = qzxyController.loadProjectWalletSummaries(force)
    fun loadAllProjectBills(force: Boolean = false) = qzxyController.loadAllProjectBills(force)
    fun submitDeviceCode(raw: String, fromBle: Boolean = false) = qzxyController.submitDeviceCode(raw, fromBle)
    fun clearNearbyBleHints() = qzxyController.clearNearbyBleHints()
    fun resolveNearbyBleDeviceLabel(macAddress: String) = qzxyController.resolveNearbyBleDeviceLabel(macAddress)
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
    fun loadXqeTrainingPlan(force: Boolean = false) = xqeController.loadTrainingPlan(force)
    fun loadXqeGrades(
        termCode: String? = null,
        flag: XqeGradeFlag = _uiState.value.xqe.academic.gradeFlag,
        force: Boolean = false,
    ) = xqeController.loadGrades(termCode, flag, force)
    fun loadXqeExams(force: Boolean = false) = xqeController.loadExams(force)
    fun saveXqeCustomExam(
        existingId: String?,
        courseName: String,
        timeText: String,
        location: String,
        seatNumber: String,
        examMode: String,
    ): Boolean = xqeController.saveCustomExam(
        existingId = existingId,
        courseNameInput = courseName,
        timeTextInput = timeText,
        locationInput = location,
        seatNumberInput = seatNumber,
        examModeInput = examMode,
    )
    fun deleteXqeCustomExam(id: String) = xqeController.deleteCustomExam(id)
    fun loadXqeEvaluations(force: Boolean = false) = xqeController.loadEvaluations(force)
    fun openXqeEvaluation(task: com.slu.campus.online.XqeEvaluationTask) = xqeController.openEvaluation(task)
    fun selectXqeEvaluationAnswer(questionId: String, optionCode: String) =
        xqeController.selectEvaluationAnswer(questionId, optionCode)
    fun fillXqeEvaluationAllGood() = xqeController.fillEvaluationAllGood()
    fun submitXqeEvaluation() = xqeController.submitEvaluation()
    fun closeXqeEvaluation() = xqeController.closeEvaluation()
    fun selectXqeExamRound(round: XqeExamRound) = xqeController.selectExamRound(round)
    fun loadXqeSchoolCalendar(force: Boolean = false) = xqeController.loadSchoolCalendar(force)
    fun loadXqeFreeClassrooms(
        date: String? = null,
        buildingCode: String? = null,
        force: Boolean = false,
    ) = xqeController.loadFreeClassrooms(date, buildingCode, force)
    fun selectXqeFreeRoomDate(date: String) = xqeController.selectFreeRoomDate(date)
    fun selectXqeFreeRoomBuilding(buildingCode: String) = xqeController.selectFreeRoomBuilding(buildingCode)
    fun searchXqeTeachersAndCourses(query: String, page: Int = 1) =
        xqeController.searchTeachersAndCourses(query, page)
    fun openXqeTeacherTimetable(
        teacher: XqeTeacherRef,
        termCode: String? = null,
        week: Int? = null,
        force: Boolean = false,
    ) = xqeController.openTeacherTimetable(teacher, termCode, week, force)
    fun selectXqeTeacherWeek(week: Int) = xqeController.selectTeacherWeek(week)
    fun selectXqeTeacherTerm(termCode: String) = xqeController.selectTeacherTerm(termCode)
    fun clearSelectedXqeTeacher() = xqeController.clearSelectedTeacher()

    // ---------------------------------------------------------------------
    // Delegated domain operations: Second Classroom (win.9xueqi.com)
    // ---------------------------------------------------------------------

    fun clearSecondClassroomAuthError() = secondClassroomController.clearAuthError()
    fun loadSecondClassroomLoginBanner() = secondClassroomController.loadLoginBanner()
    fun submitSecondClassroomLogin(
        accountInput: String,
        password: String,
        schoolId: String = SecondClassroomDefaults.SCHOOL_ID,
    ) = secondClassroomController.submitLogin(accountInput, password, schoolId)
    fun logoutSecondClassroom() = secondClassroomController.logout()
    fun loadSecondClassroomHome(force: Boolean = false, announce: Boolean = false) =
        secondClassroomController.loadHome(force, announce)
    fun loadSecondClassroomAchievement(force: Boolean = false) = secondClassroomController.loadAchievement(force)
    fun loadSecondClassroomMyActivities(force: Boolean = false) = secondClassroomController.loadMyActivities(force)
    fun loadSecondClassroomRewards(force: Boolean = false) = secondClassroomController.loadRewardsPenalties(force)
    fun loadSecondClassroomExaminations(force: Boolean = false) = secondClassroomController.loadExaminations(force)
    fun loadSecondClassroomSiteApplies(force: Boolean = false) = secondClassroomController.loadSiteApplies(force)
    fun loadSecondClassroomOrganizations(force: Boolean = false) = secondClassroomController.loadOrganizations(force)
    fun loadSecondClassroomCredit(
        force: Boolean = false,
        recordType: Int = _uiState.value.secondClassroom.extra.creditRecordType,
    ) = secondClassroomController.loadCredit(force, recordType)
    fun loadSecondClassroomEvaluate(
        search: String = _uiState.value.secondClassroom.evaluateSearch,
        force: Boolean = false,
    ) = secondClassroomController.loadEvaluateOverview(search, force)
    fun loadSecondClassroomEvaluateDetail(projectId: Long, force: Boolean = false) =
        secondClassroomController.loadEvaluateProjectDetail(projectId, force)
    fun loadSecondClassroomEvaluateApplyDetail(applyId: Long, force: Boolean = false) =
        secondClassroomController.loadEvaluateApplyDetail(applyId, force)
    fun loadSecondClassroomActivityPlaza(
        search: String = _uiState.value.secondClassroom.extra.plazaSearch,
        classifyId: Long = _uiState.value.secondClassroom.extra.plazaClassifyId,
        force: Boolean = false,
    ) = secondClassroomController.loadActivityPlaza(search, classifyId, force)
    fun loadSecondClassroomActivityDetail(activityId: Long, force: Boolean = false) =
        secondClassroomController.loadActivityDetail(activityId, force)
    fun loadSecondClassroomAssign(
        classifyId: String = _uiState.value.secondClassroom.extra.assignSelectedClassifyId,
        yearId: String = _uiState.value.secondClassroom.extra.assignSelectedYearId,
        force: Boolean = false,
    ) = secondClassroomController.loadAssignCredits(classifyId, yearId, force)
    fun loadSecondClassroomDeclare(
        search: String = _uiState.value.secondClassroom.extra.declareSearch,
        classifyId: Long = _uiState.value.secondClassroom.extra.declareClassifyId,
        force: Boolean = false,
    ) = secondClassroomController.loadDeclareOverview(search, classifyId, force)
    fun loadSecondClassroomDeclareDetail(projectId: Long) =
        secondClassroomController.loadDeclareProjectDetail(projectId)
    fun clearSecondClassroomDeclareDetail() = secondClassroomController.clearSelectedDeclareDetail()
    fun loadSecondClassroomOrgPlaza(
        search: String = _uiState.value.secondClassroom.extra.orgSearch,
        nature: Int = _uiState.value.secondClassroom.extra.orgSelectedNature,
        force: Boolean = false,
    ) = secondClassroomController.loadOrgPlaza(search, nature, force)
    fun loadSecondClassroomOrgDetail(orgId: Long, force: Boolean = false) =
        secondClassroomController.loadOrgDetail(orgId, force)
    fun loadSecondClassroomFaq(
        type: Int = _uiState.value.secondClassroom.extra.faqSelectedType,
        search: String = _uiState.value.secondClassroom.extra.faqSearch,
        force: Boolean = false,
    ) = secondClassroomController.loadFaq(type, search, force)
    fun loadSecondClassroomHub(section: SecondClassroomHubSection, force: Boolean = false) =
        secondClassroomController.loadHubSection(section, force)
    fun searchSecondClassroomRelateActivities(keyword: String) =
        secondClassroomController.searchEvaluateRelateActivities(keyword)
    fun validateSecondClassroomEvaluateDraft(
        projectId: Long,
        optionId: Long?,
        startDate: LocalDate?,
        endDate: LocalDate?,
        report: String,
        joinNumber: Int,
        relateActivityId: Long?,
        relateActivityName: String,
        attachments: List<EvaluateAttachment>,
    ): Pair<String?, EvaluateApplyPayload?> = secondClassroomController.validateEvaluateDraftLocally(
        projectId = projectId,
        optionId = optionId,
        startDate = startDate,
        endDate = endDate,
        report = report,
        joinNumber = joinNumber,
        relateActivityId = relateActivityId,
        relateActivityName = relateActivityName,
        attachments = attachments,
    )
    fun previewSecondClassroomMutation(
        actionLabel: String,
        endpointPath: String,
        payload: Map<String, Any?>,
    ): com.slu.campus.online.SecondClassroomMutationPreview =
        secondClassroomController.previewMutationLocally(actionLabel, endpointPath, payload)

    fun submitSecondClassroomEvaluateApply(
        projectId: Long,
        optionId: Long?,
        startDate: LocalDate?,
        endDate: LocalDate?,
        report: String,
        joinNumber: Int,
        relateActivityId: Long?,
        relateActivityName: String,
        draftAttachments: List<com.slu.campus.online.SecondClassroomDraftAttachment>,
        onResult: (error: String?, newApplyId: Long?) -> Unit = { _, _ -> },
    ) = secondClassroomController.submitEvaluateApply(
        projectId = projectId,
        optionId = optionId,
        startDate = startDate,
        endDate = endDate,
        report = report,
        joinNumber = joinNumber,
        relateActivityId = relateActivityId,
        relateActivityName = relateActivityName,
        draftAttachments = draftAttachments,
        onResult = onResult,
    )

    fun updateSecondClassroomEvaluateApply(
        applyId: Long,
        projectId: Long,
        optionId: Long,
        startDate: LocalDate?,
        endDate: LocalDate?,
        report: String,
        joinNumber: Int,
        relateActivityId: Long?,
        relateActivityName: String,
        draftAttachments: List<com.slu.campus.online.SecondClassroomDraftAttachment>,
        onResult: (error: String?) -> Unit = {},
    ) = secondClassroomController.updateEvaluateApply(
        applyId = applyId,
        projectId = projectId,
        optionId = optionId,
        startDate = startDate,
        endDate = endDate,
        report = report,
        joinNumber = joinNumber,
        relateActivityId = relateActivityId,
        relateActivityName = relateActivityName,
        draftAttachments = draftAttachments,
        onResult = onResult,
    )

    fun repealSecondClassroomEvaluateApply(applyId: Long, onSuccess: () -> Unit = {}) =
        secondClassroomController.repealEvaluateApply(applyId, onSuccess)

    fun deleteSecondClassroomEvaluateApply(applyId: Long, onSuccess: () -> Unit = {}) =
        secondClassroomController.deleteEvaluateApply(applyId, onSuccess)

    fun submitSecondClassroomDeclareApply(
        projectId: Long,
        optionId: Long?,
        startDate: LocalDate?,
        endDate: LocalDate?,
        report: String,
        draftAttachments: List<com.slu.campus.online.SecondClassroomDraftAttachment>,
        onResult: (error: String?) -> Unit = {},
    ) = secondClassroomController.submitDeclareApply(
        projectId = projectId,
        optionId = optionId,
        startDate = startDate,
        endDate = endDate,
        report = report,
        draftAttachments = draftAttachments,
        onResult = onResult,
    )

    fun repealSecondClassroomDeclareApply(applyId: Long) =
        secondClassroomController.repealDeclareApply(applyId)

    fun deleteSecondClassroomDeclareApply(applyId: Long) =
        secondClassroomController.deleteDeclareApply(applyId)

    fun enrollSecondClassroomActivity(activityId: Long) =
        secondClassroomController.enrollActivity(activityId)

    fun cancelSecondClassroomActivityEnroll(activityId: Long, reason: String) =
        secondClassroomController.cancelActivityEnroll(activityId, reason)

    fun applyJoinSecondClassroomOrg(orgId: Long, reason: String) =
        secondClassroomController.applyJoinOrganization(orgId, reason)

    fun applyQuitSecondClassroomOrg(orgId: Long, reason: String) =
        secondClassroomController.applyQuitOrganization(orgId, reason)

    fun markSecondClassroomNoticesRead() =
        secondClassroomController.markAllNoticesRead()

    // ---------------------------------------------------------------------
    // Online app update (PGYER primary -> GitHub Releases automatic fallback)
    // ---------------------------------------------------------------------

    fun checkForAppUpdate(manual: Boolean = false) {
        val current = _uiState.value.appUpdate
        if (current.checking) return
        val now = System.currentTimeMillis()
        if (!manual) {
            val lastMs = store.loadLastAutoUpdateCheckMs()
            if (lastMs > 0L && now - lastMs < AUTO_UPDATE_CHECK_INTERVAL_MS) return
        }
        updateCheckJob?.cancel()
        _uiState.update {
            it.copy(
                appUpdate = it.appUpdate.copy(
                    checking = true,
                    error = null,
                ),
            )
        }
        updateCheckJob = viewModelScope.launch {
            try {
                val info = appUpdateRemote.check(
                    currentVersionName = BuildConfig.VERSION_NAME,
                    currentVersionCode = BuildConfig.VERSION_CODE,
                )
                val checkedAt = System.currentTimeMillis()
                store.saveLastAutoUpdateCheckMs(checkedAt)
                val ignored = _uiState.value.appUpdate.ignoredVersion
                val shouldShowDialog = info.hasUpdate && (manual || info.latestVersionName != ignored)
                _uiState.update {
                    it.copy(
                        appUpdate = it.appUpdate.copy(
                            checking = false,
                            info = info,
                            error = null,
                            dialogVisible = shouldShowDialog,
                            downloadError = null,
                            downloadedApkPath = null,
                            lastCheckedAtMs = checkedAt,
                        ),
                    )
                }
                if (manual && !info.hasUpdate) {
                    val sourceNote = if (info.fallbackUsed) {
                        "蒲公英暂不可用，已通过 GitHub 备用源确认"
                    } else {
                        "来源：${info.source.label}"
                    }
                    emitMessage("当前已是最新版本 v${BuildConfig.VERSION_NAME}（$sourceNote）")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                val msg = e.message?.takeIf { it.isNotBlank() } ?: "检查更新失败，请稍后重试"
                _uiState.update {
                    it.copy(
                        appUpdate = it.appUpdate.copy(
                            checking = false,
                            error = msg,
                        ),
                    )
                }
                if (manual) emitMessage(msg)
            }
        }
    }

    fun dismissUpdateDialog() {
        if (_uiState.value.appUpdate.downloading) return
        _uiState.update { it.copy(appUpdate = it.appUpdate.copy(dialogVisible = false)) }
    }

    fun ignoreCurrentUpdateVersion() {
        val ver = _uiState.value.appUpdate.info?.latestVersionName?.trim().orEmpty()
        if (ver.isNotBlank()) store.saveIgnoredUpdateVersion(ver)
        _uiState.update {
            it.copy(
                appUpdate = it.appUpdate.copy(
                    ignoredVersion = ver,
                    dialogVisible = false,
                ),
            )
        }
        if (ver.isNotBlank()) emitMessage("已忽略 v$ver 的自动提醒，仍可在设置中手动检查")
    }

    fun openUpdateExternalUrl(url: String) {
        if (!AppUpdateInstaller.openExternalUrl(appContext, url)) {
            emitMessage("无法打开下载链接，请检查浏览器设置")
        }
    }

    fun downloadAndInstallUpdate() {
        val update = _uiState.value.appUpdate
        val info = update.info ?: return
        if (update.downloading) return

        val existingPath = update.downloadedApkPath
        if (!existingPath.isNullOrBlank()) {
            val existingFile = java.io.File(existingPath)
            if (existingFile.exists() && existingFile.length() >= 100_000L) {
                launchUpdateInstaller(existingFile)
                return
            }
        }

        val apkUrl = info.directApkUrl
        if (apkUrl.isNullOrBlank()) {
            openUpdateExternalUrl(info.downloadPageUrl)
            return
        }

        val request = ++updateDownloadGeneration
        val destFile = AppUpdateInstaller.updateCacheFile(appContext, info.latestVersionName)
        updateDownloadJob?.cancel()
        _uiState.update {
            it.copy(
                appUpdate = it.appUpdate.copy(
                    downloading = true,
                    downloadProgress = null,
                    downloadedBytes = 0L,
                    totalBytes = info.fileSizeBytes ?: -1L,
                    downloadError = null,
                ),
            )
        }
        updateDownloadJob = viewModelScope.launch {
            try {
                appUpdateRemote.downloadApk(apkUrl, destFile) { downloaded, total ->
                    val ratio = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null
                    _uiState.update {
                        if (request != updateDownloadGeneration || !it.appUpdate.downloading) return@update it
                        it.copy(
                            appUpdate = it.appUpdate.copy(
                                downloading = true,
                                downloadProgress = ratio,
                                downloadedBytes = downloaded,
                                totalBytes = if (total > 0L) total else it.appUpdate.totalBytes,
                            ),
                        )
                    }
                }
                if (request != updateDownloadGeneration) return@launch
                _uiState.update {
                    it.copy(
                        appUpdate = it.appUpdate.copy(
                            downloading = false,
                            downloadProgress = 1f,
                            downloadedApkPath = destFile.absolutePath,
                            downloadError = null,
                        ),
                    )
                }
                launchUpdateInstaller(destFile)
            } catch (e: CancellationException) {
                if (request != updateDownloadGeneration) throw e
                _uiState.update {
                    it.copy(
                        appUpdate = it.appUpdate.copy(
                            downloading = false,
                            downloadProgress = null,
                        ),
                    )
                }
                throw e
            } catch (e: Throwable) {
                if (request != updateDownloadGeneration) return@launch
                val msg = e.message?.takeIf { it.isNotBlank() } ?: "安装包下载失败，请改用浏览器下载"
                _uiState.update {
                    it.copy(
                        appUpdate = it.appUpdate.copy(
                            downloading = false,
                            downloadProgress = null,
                            downloadError = msg,
                        ),
                    )
                }
                emitMessage(msg)
            }
        }
    }

    fun cancelUpdateDownload() {
        updateDownloadGeneration++
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        _uiState.update {
            it.copy(
                appUpdate = it.appUpdate.copy(
                    downloading = false,
                    downloadProgress = null,
                ),
            )
        }
    }

    private fun launchUpdateInstaller(apkFile: java.io.File) {
        when (val result = AppUpdateInstaller.launchApkInstall(appContext, apkFile)) {
            AppInstallLaunchResult.LaunchedInstaller -> {
                emitMessage("已调起系统安装器")
            }
            AppInstallLaunchResult.NeedsInstallPermission -> {
                emitMessage("请先允许「安装未知应用」权限，返回后点击「立即安装」")
            }
            is AppInstallLaunchResult.Failed -> {
                _uiState.update { it.copy(appUpdate = it.appUpdate.copy(downloadError = result.message)) }
                emitMessage(result.message)
            }
        }
    }

    // ---------------------------------------------------------------------
    // 智慧校园 · 宿舍外出报备 (sskq.ahzhuke.cn)
    // ---------------------------------------------------------------------

    fun clearDormAuthError() = dormController.clearAuthError()
    fun clearDormActionError() = dormController.clearActionError()
    fun submitDormLogin(account: String, password: String, verifyCode: String = "") =
        dormController.submitLogin(account, password, verifyCode)
    fun refreshDormCaptcha(account: String) = dormController.refreshCaptcha(account)
    fun loadDormOverview(announce: Boolean = false, force: Boolean = false) =
        dormController.loadAll(announce = announce, force = force)
    fun loadMoreDormRecords() = dormController.loadMoreRecords()
    fun submitDormLeaveApply(
        typeId: String,
        typeName: String,
        startDate: String,
        startTime: String,
        endDate: String,
        endTime: String,
        campusId: String,
        campusName: String,
        reason: String,
        onSubmitted: () -> Unit = {},
    ) = dormController.submitLeaveApply(
        typeId = typeId,
        typeName = typeName,
        startDate = startDate,
        startTime = startTime,
        endDate = endDate,
        endTime = endTime,
        campusId = campusId,
        campusName = campusName,
        reason = reason,
        onSubmitted = onSubmitted,
    )
    fun cancelDormLeave(recordId: String) = dormController.cancelLeave(recordId)
    fun requestDormPass(recordId: String) = dormController.requestPass(recordId)
    fun logoutDorm() = dormController.logout()

    private companion object {
        const val AUTO_UPDATE_CHECK_INTERVAL_MS = 6L * 60L * 60L * 1000L
    }
}

/** Convenience used by the timetable UI. */
fun XqeWeek.coursesOn(day: Int): List<XqeCourse> = coursesFor(day)

fun XqeWeek.dateFor(day: Int): LocalDate? = dateForXqeWeekday(firstMonday, week, day)
