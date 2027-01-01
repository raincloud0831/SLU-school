package com.slu.campus.ui

import com.slu.campus.data.MainTab
import com.slu.campus.data.AppearanceConfig
import com.slu.campus.data.ReminderSettings
import com.slu.campus.data.ThemeMode
import com.slu.campus.online.AppUpdateInfo
import com.slu.campus.online.DormCampusOption
import com.slu.campus.online.DormCaptchaChallenge
import com.slu.campus.online.DormLeaveRecord
import com.slu.campus.online.DormLeaveType
import com.slu.campus.online.DormSession
import com.slu.campus.online.EvaluateApplyDetail
import com.slu.campus.online.EvaluateProjectDetail
import com.slu.campus.online.EvaluateProjectItem
import com.slu.campus.online.EvaluateRequestRecord
import com.slu.campus.online.LifeCategory
import com.slu.campus.online.HairdryerOrder
import com.slu.campus.online.LibraryBookDetail
import com.slu.campus.online.LibraryBookResult
import com.slu.campus.online.LibraryHistoryItem
import com.slu.campus.online.LibraryLoan
import com.slu.campus.online.LibraryWebSession
import com.slu.campus.online.QzxyBill
import com.slu.campus.online.QzxyDeviceInfo
import com.slu.campus.online.QzxySession
import com.slu.campus.online.QzxyProject
import com.slu.campus.online.QzxyUsingOrder
import com.slu.campus.online.QzxyWallet
import com.slu.campus.online.QzxyCampusCardInfo
import com.slu.campus.online.QzxyRechargeChannel
import com.slu.campus.online.QzxyRechargePackage
import com.slu.campus.online.SecondClassroomAcademicYear
import com.slu.campus.online.SecondClassroomAchievementDetail
import com.slu.campus.online.SecondClassroomActivity
import com.slu.campus.online.SecondClassroomActivityDetail
import com.slu.campus.online.SecondClassroomAnnouncement
import com.slu.campus.online.SecondClassroomAssignRecord
import com.slu.campus.online.SecondClassroomBanner
import com.slu.campus.online.SecondClassroomClassifyScore
import com.slu.campus.online.SecondClassroomClockTask
import com.slu.campus.online.SecondClassroomCreditRecord
import com.slu.campus.online.SecondClassroomCreditSummary
import com.slu.campus.online.SecondClassroomDeclareDetail
import com.slu.campus.online.SecondClassroomDeclareProject
import com.slu.campus.online.SecondClassroomDynamicPost
import com.slu.campus.online.SecondClassroomExamItem
import com.slu.campus.online.SecondClassroomFaqItem
import com.slu.campus.online.SecondClassroomFilterOption
import com.slu.campus.online.SecondClassroomModuleFlags
import com.slu.campus.online.SecondClassroomModules
import com.slu.campus.online.SecondClassroomNoticeItem
import com.slu.campus.online.SecondClassroomOrgDetail
import com.slu.campus.online.SecondClassroomOrgItem
import com.slu.campus.online.SecondClassroomOrgNature
import com.slu.campus.online.SecondClassroomPlatformConfig
import com.slu.campus.online.SecondClassroomRankItem
import com.slu.campus.online.SecondClassroomReportPop
import com.slu.campus.online.SecondClassroomRewardPenalty
import com.slu.campus.online.SecondClassroomSelfRank
import com.slu.campus.online.SecondClassroomSession
import com.slu.campus.online.SecondClassroomSiteApply
import com.slu.campus.online.SecondClassroomSiteItem
import com.slu.campus.online.SecondClassroomSpecialItem
import com.slu.campus.online.SecondClassroomTermScore
import com.slu.campus.online.SecondClassroomTodoSummary
import com.slu.campus.online.SecondClassroomWaysConvert
import com.slu.campus.online.WasherLastOrder
import com.slu.campus.online.WasherMode
import com.slu.campus.online.WasherStatus
import com.slu.campus.online.XqeBuildingFreeRoomsResult
import com.slu.campus.online.XqeClassroomBuilding
import com.slu.campus.online.XqeCourseSearchItem
import com.slu.campus.online.XqeCustomExam
import com.slu.campus.online.XqeEvaluationForm
import com.slu.campus.online.XqeEvaluationTask
import com.slu.campus.online.XqeExamItem
import com.slu.campus.online.XqeTeacherRef
import com.slu.campus.online.XqeExamRound
import com.slu.campus.online.XqeFreeClassroom
import com.slu.campus.online.XqeGradeFlag
import com.slu.campus.online.XqeGradeSummary
import com.slu.campus.online.XqeJwBellPeriod
import com.slu.campus.online.XqeLevelExamItem
import com.slu.campus.online.XqePeriodTime
import com.slu.campus.online.XqeSchool
import com.slu.campus.online.XqeSchoolCalendar
import com.slu.campus.online.XqeSession
import com.slu.campus.online.XqeTerm
import com.slu.campus.online.XqeTrainingPlan
import com.slu.campus.online.XqeWeek
import com.slu.campus.online.YktBalance
import com.slu.campus.online.YktPayChannel
import com.slu.campus.online.YktProtocol
import com.slu.campus.online.YktSession
import com.slu.campus.online.YktTrade
import com.slu.campus.online.ble.BleStoredSession
import java.time.LocalDate

sealed interface LifeUsageState {
    data object Unknown : LifeUsageState
    data object Idle : LifeUsageState

    data class Mine(
        val order: QzxyUsingOrder,
        val startedAtMs: Long? = null,
        val preDeductMoneyRaw: Double? = null,
        val autoDisConSeconds: Int? = null,
    ) : LifeUsageState

    data class Occupied(
        val message: String = "设备正在被他人使用",
        val order: QzxyUsingOrder? = null,
    ) : LifeUsageState
}

data class WasherUiState(
    val refreshFailure: String? = null,
    val ownStatus: WasherStatus? = null,
    val lastOrder: WasherLastOrder? = null,
    val modes: List<WasherMode> = emptyList(),
    val modesDeviceKey: String? = null,
    val refreshedAtMs: Long? = null,
    /** "refresh", "modes" or "start" while a washer operation is running. */
    val busy: String? = null,
) {
    val activity: DeviceActivity
        get() = when {
            // The previous own order may still anchor an alarm after a failed read.
            refreshFailure != null -> DeviceActivity.PENDING
            ownStatus?.isRunning == true -> DeviceActivity.RUNNING
            ownStatus?.isOtherRunning == true || lastOrder?.isRunning == true -> DeviceActivity.OCCUPIED
            lastOrder != null && !lastOrder.isFinished -> DeviceActivity.PENDING
            busy == "refresh" || busy == "start" || refreshedAtMs == null -> DeviceActivity.PENDING
            else -> DeviceActivity.IDLE
        }
}

sealed interface QzxyPaymentLaunch {
    val requestId: Long

    data class Alipay(
        override val requestId: Long,
        val orderInfo: String,
    ) : QzxyPaymentLaunch

    data class Browser(
        override val requestId: Long,
        val url: String,
        val campusChannel: Boolean,
    ) : QzxyPaymentLaunch
}

data class QzxyRechargeUiState(
    /** Project this recharge page targets; independent from the active wallet/project session. */
    val targetProjectId: String? = null,
    val targetProjectName: String = "",
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val channels: List<QzxyRechargeChannel> = emptyList(),
    val packages: List<QzxyRechargePackage> = emptyList(),
    val selectedChannel: QzxyRechargeChannel? = null,
    val selectedPackageId: Long? = null,
    val placing: Boolean = false,
    val paying: Boolean = false,
    val awaitingConfirmation: Boolean = false,
    val noSaveMessage: String? = null,
    val error: String? = null,
    val notice: String? = null,
    val paymentLaunch: QzxyPaymentLaunch? = null,
) {
    val selectedPackage: QzxyRechargePackage?
        get() = packages.firstOrNull { it.typeId == selectedPackageId }

    val busy: Boolean get() = loading || placing || paying

    val canSubmit: Boolean
        get() = !busy && !awaitingConfirmation && selectedChannel != null && selectedPackage != null
}

/**
 * State for the school's "智慧校园一卡通" (ykt.slu.edu.cn) account.
 * Completely independent from Quzhi project wallets: the token, balance, channels
 * and pending payment belong to this one-card session only.
 */
data class YktUiState(
    val session: YktSession? = null,
    /** Last student/staff number used to log in, kept for prefill; the password is never stored. */
    val lastAccount: String = "",
    val loading: Set<String> = emptySet(),
    val authError: String? = null,
    val balance: YktBalance? = null,
    val balanceLoaded: Boolean = false,
    val balanceError: String? = null,
    val balanceUpdatedAtMs: Long? = null,
    /** True when the displayed balance came from the local offline cache and has not yet been refreshed online. */
    val balanceFromCache: Boolean = false,
    val channels: List<YktPayChannel> = emptyList(),
    val channelsLoaded: Boolean = false,
    val channelsError: String? = null,
    val selectedChannelName: String? = null,
    val amountInput: String = "10",
    val placing: Boolean = false,
    /** True after the payment WebView was left before the balance refresh confirmed success. */
    val awaitingPayment: Boolean = false,
    /** Non-null while the in-app official payment WebView should be shown for this order. */
    val paymentUrl: String? = null,
    val paymentChannelName: String? = null,
    /** Requested recharge amount in cents for the current pending order; null when no order is pending. */
    val pendingRechargeAmountCents: Long? = null,
    /** Confirmed server wallet0 balance before the pending recharge order was created. */
    val pendingRechargeBaseWalletCents: Long? = null,
    val error: String? = null,
    val notice: String? = null,
    val sessionExpired: Boolean = false,
    /** 一卡通消费/充值记录（/api/user/tradeinfolist），默认近 30 天。 */
    val trades: List<YktTrade> = emptyList(),
    val tradesTotal: Int = 0,
    val tradesLoaded: Boolean = false,
    /** Requested window in days selected by the user. */
    val tradesDays: Int = 30,
    /** Actual coverage window in days of the currently held [trades] list. */
    val tradesDataDays: Int = 30,
    val tradesError: String? = null,
    val tradesUpdatedAtMs: Long? = null,
    val tradesFromCache: Boolean = false,
) {
    val isLoggedIn: Boolean get() = session != null

    val selectedChannel: YktPayChannel?
        get() = channels.firstOrNull { it.channelName == selectedChannelName } ?: channels.firstOrNull()

    val amountCents: Long? get() = YktProtocol.parseAmountCents(amountInput)

    val busy: Boolean
        get() = "auth" in loading || "balance" in loading || "channels" in loading || placing

    val canSubmit: Boolean
        get() = isLoggedIn && !busy && !awaitingPayment && paymentUrl == null &&
            selectedChannel != null && amountCents != null

    val tradesLoading: Boolean get() = "trades" in loading
}

data class BleUiState(
    val connecting: Boolean = false,
    val connected: Boolean = false,
    val error: String? = null,
)

data class ProjectWalletSummary(
    val projectId: String,
    val projectName: String = "",
    val wallet: QzxyWallet? = null,
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
)

data class QzxyProjectBill(
    val projectId: String,
    val projectName: String,
    val bill: QzxyBill,
)

data class HairdryerUiState(
    val order: HairdryerOrder? = null,
    val modes: List<WasherMode> = emptyList(),
    val modesDeviceKey: String? = null,
    val refreshedAtMs: Long? = null,
    val busy: String? = null,
    /** Non-null when the device is occupied by another user or ownership is not yet confirmed. */
    val occupiedMessage: String? = null,
    val ownershipUncertain: Boolean = false,
    /** Display only. A foreign order never becomes a personal alarm or control target. */
    val occupiedUntilMs: Long? = null,
)

/** A secondary binding has no controls or alarms until selected. */
enum class DeviceActivity(val label: String) {
    IDLE("空闲"), RUNNING("运行中"), MINE("使用中"), OCCUPIED("他人使用中"), PENDING("状态待确认"),
}

internal val QzxyDeviceInfo.statusKey: String
    get() = "${projectId.orEmpty()}|${snCode}|${QzxyDeviceInfo.normalizeMac(macAddress)}"

data class QzxyUiState(
    val session: QzxySession? = null,
    val hasStoredPassword: Boolean = false,
    val loading: Set<String> = emptySet(),
    val authError: String? = null,
    val deviceError: String? = null,
    val smsRequestId: Long = 0L,
    val schoolName: String? = null,
    val accountName: String? = null,
    val studentNumber: String? = null,
    val wallet: QzxyWallet? = null,
    val walletUpdatedAtMs: Long? = null,
    val walletFromCache: Boolean = false,
    val bills: List<QzxyBill> = emptyList(),
    val billsLoaded: Boolean = false,
    val billsUpdatedAtMs: Long? = null,
    val billsFromCache: Boolean = false,
    val devices: List<QzxyDeviceInfo> = emptyList(),
    val selectedDevices: Map<LifeCategory, String> = emptyMap(),
    val usage: Map<LifeCategory, LifeUsageState> = emptyMap(),
    val secondaryActivity: Map<String, DeviceActivity> = emptyMap(),
    val refreshingDevices: Set<String> = emptySet(),
    val washer: WasherUiState = WasherUiState(),
    val hairdryer: HairdryerUiState = HairdryerUiState(),
    val campusCard: QzxyCampusCardInfo? = null,
    val campusCardLoaded: Boolean = false,
    val campusCardError: String? = null,
    val recharge: QzxyRechargeUiState = QzxyRechargeUiState(),
    val projects: List<QzxyProject> = emptyList(),
    val projectsLoaded: Boolean = false,
    val projectError: String? = null,
    val projectWallets: Map<String, ProjectWalletSummary> = emptyMap(),
    /** All accessible projects' bills merged for display (a recharge/device context switch does not hide other projects). */
    val projectBills: List<QzxyProjectBill> = emptyList(),
    val projectBillProjectsLoaded: Set<String> = emptySet(),
    val projectBillErrors: Map<String, String> = emptyMap(),
    val bleSessions: Map<String, BleStoredSession> = emptyMap(),
    val ble: BleUiState = BleUiState(),
    val sessionExpired: Boolean = false,
    /** User-defined short device names keyed by normalised uppercase MAC; kept across logout/unbind. */
    val deviceAliases: Map<String, String> = emptyMap(),
    /** Favourite devices pinned to the top of their category's switcher. */
    val pinnedDeviceMacs: Set<String> = emptySet(),
    /** Read-only server device names used as location hints for nearby Bluetooth scan results. */
    val nearbyBleLabels: Map<String, String> = emptyMap(),
) {
    val isLoggedIn: Boolean get() = session != null

    val refreshingStatuses: Boolean
        get() = refreshingDevices.isNotEmpty() || loading.any { it.startsWith("usage_") } ||
            washer.busy == "refresh" || hairdryer.busy == "refresh"

    val currentProject: QzxyProject?
        get() = projects.firstOrNull { it.projectId == session?.projectId }

    val currentProjectName: String
        get() = currentProject?.displayName?.takeIf { it.isNotBlank() }
            ?: schoolName?.takeIf { it.isNotBlank() }
            ?: session?.schoolName?.takeIf { it.isNotBlank() }
            ?: "未命名项目"

    fun devicesFor(category: LifeCategory): List<QzxyDeviceInfo> =
        devices.filter { it.category == category }

    fun deviceLabel(device: QzxyDeviceInfo): String =
        deviceAliases[QzxyDeviceInfo.normalizeMac(device.macAddress)]
            ?.takeIf { it.isNotBlank() }
            ?: device.displayName

    fun orderedDevicesFor(category: LifeCategory): List<QzxyDeviceInfo> =
        devicesFor(category).sortedByDescending { QzxyDeviceInfo.normalizeMac(it.macAddress) in pinnedDeviceMacs }

    fun selectedDevice(category: LifeCategory): QzxyDeviceInfo? {
        val candidates = devicesFor(category)
        val selectedMac = selectedDevices[category]
        return candidates.firstOrNull { it.macAddress == selectedMac } ?: candidates.firstOrNull()
    }
}

data class XqeUiState(
    val session: XqeSession? = null,
    val hasStoredPassword: Boolean = false,
    val loading: Set<String> = emptySet(),
    val bindError: String? = null,
    val schoolQuery: String = "",
    val schools: List<XqeSchool> = emptyList(),
    val selectedSchool: XqeSchool? = null,
    val terms: List<XqeTerm> = emptyList(),
    val selectedTerm: XqeTerm? = null,
    val week: XqeWeek? = null,
    val selectedWeek: Int = 1,
    val currentWeek: Int = 1,
    val maxWeek: Int = 20,
    val selectedDay: Int = 1,
    val periodTimes: Map<Int, XqePeriodTime> = emptyMap(),
    val timetableUpdatedAtMs: Long? = null,
    val timetableFromCache: Boolean = false,
    val sessionExpired: Boolean = false,
    /** Quietly prefetched next week; used only by the Sunday "tomorrow" preview. */
    val nextWeekCache: XqeWeek? = null,
    /** User-supplied room overrides keyed by SluBellSchedule.courseRoomKey(), used to auto-match building schedules. */
    val courseCustomRooms: Map<String, String> = emptyMap(),
    /** User-supplied start/end time overrides keyed by SluBellSchedule.courseRoomKey(); takes priority over building schedules. */
    val courseCustomTimes: Map<String, com.slu.campus.domain.CourseTimeOverride> = emptyMap(),
    /** Read-only Xiqueer academic inquiry state (training plan, grades, exams, calendar, free rooms). */
    val academic: XqeAcademicUiState = XqeAcademicUiState(),
) {
    val isBound: Boolean get() = session != null

    fun isLoading(key: String): Boolean = key in loading

    /** School picker results. Blank queries intentionally return nothing to keep the list manageable. */
    fun filteredSchools(): List<XqeSchool> {
        val query = schoolQuery.trim().lowercase()
        if (query.isEmpty()) return emptyList()
        return schools.filter { school ->
            school.name.lowercase().contains(query) ||
                school.code.lowercase().contains(query) ||
                school.pinyin.lowercase().contains(query)
        }.take(30)
    }
}

data class XqeEvaluationUiState(
    val tasksLoaded: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val termTitle: String = "",
    val timeRange: String = "",
    val tasks: List<XqeEvaluationTask> = emptyList(),
    val selectedTask: XqeEvaluationTask? = null,
    val formLoading: Boolean = false,
    val formError: String? = null,
    val form: XqeEvaluationForm? = null,
    /** Local single-choice answers keyed by question field_ywid. Never uploaded until user confirms. */
    val answers: Map<String, String> = emptyMap(),
    val submitting: Boolean = false,
    val submitError: String? = null,
    val submitSuccess: Boolean = false,
)

data class XqeAcademicUiState(
    val loading: Set<String> = emptySet(),
    // Training plan (pyfa/list - verified non-empty)
    val trainingPlan: XqeTrainingPlan? = null,
    val trainingPlanLoaded: Boolean = false,
    val trainingPlanError: String? = null,
    val trainingPlanFromCache: Boolean = false,
    val trainingPlanUpdatedAtMs: Long? = null,
    // Grades (getStucj + djkscj)
    val gradeTerms: List<XqeTerm> = emptyList(),
    val selectedGradeTermCode: String? = null,
    val gradeFlag: XqeGradeFlag = XqeGradeFlag.RAW,
    val gradeSummary: XqeGradeSummary? = null,
    val gradesLoaded: Boolean = false,
    val gradesError: String? = null,
    val gradesFromCache: Boolean = false,
    val gradesUpdatedAtMs: Long? = null,
    val levelExams: List<XqeLevelExamItem> = emptyList(),
    val levelExamsLoaded: Boolean = false,
    val levelExamsError: String? = null,
    // Exams (oriKsap)
    val examRounds: List<XqeExamRound> = emptyList(),
    val selectedExamRound: XqeExamRound? = null,
    val exams: List<XqeExamItem> = emptyList(),
    val examsLoaded: Boolean = false,
    val examsError: String? = null,
    val examsFromCache: Boolean = false,
    val examsUpdatedAtMs: Long? = null,
    /** Locally added exam entries shown independently of the official exam rounds. */
    val customExams: List<XqeCustomExam> = emptyList(),
    val evaluation: XqeEvaluationUiState = XqeEvaluationUiState(),
    // School calendar & bell schedule (xlcx + zxsj)
    val calendar: XqeSchoolCalendar? = null,
    val calendarLoaded: Boolean = false,
    val calendarError: String? = null,
    val calendarFromCache: Boolean = false,
    val calendarUpdatedAtMs: Long? = null,
    val jwBellPeriods: List<XqeJwBellPeriod> = emptyList(),
    val jwBellLoaded: Boolean = false,
    // Live free classrooms (wapController.jsp: oriKxjs/jxl + oriKxjs/detail)
    val freeRoomBuildings: List<XqeClassroomBuilding> = emptyList(),
    val freeRoomBuildingsLoaded: Boolean = false,
    val selectedFreeRoomBuildingCode: String? = null,
    val selectedFreeRoomDate: String = LocalDate.now().toString(),
    val buildingFreeRooms: XqeBuildingFreeRoomsResult? = null,
    val freeRoomMatrixCache: Map<String, XqeBuildingFreeRoomsResult> = emptyMap(),
    // Legacy jwApi snapshot fallback (kxjs/detail)
    val freeClassrooms: List<XqeFreeClassroom> = emptyList(),
    val freeClassroomsLoaded: Boolean = false,
    val freeClassroomsError: String? = null,
    val freeClassroomsFromCache: Boolean = false,
    val freeClassroomsUpdatedAtMs: Long? = null,
    // Teacher timetable & whole-school course search (oriCk/kc + getKb usertype=TEA)
    val teacherSearchQuery: String = "",
    val teacherSearchResults: List<XqeCourseSearchItem> = emptyList(),
    val teacherSearchPage: Int = 1,
    val teacherSearchHasMore: Boolean = false,
    val teacherSearchLoaded: Boolean = false,
    val teacherSearchError: String? = null,
    val selectedTeacher: XqeTeacherRef? = null,
    val teacherTermCode: String? = null,
    val teacherWeekNumber: Int = 1,
    val teacherMaxWeek: Int = 20,
    val teacherWeek: XqeWeek? = null,
    val teacherWeekCache: Map<String, XqeWeek> = emptyMap(),
    val teacherWeekError: String? = null,
    val teacherWeekFromCache: Boolean = false,
    val teacherWeekUpdatedAtMs: Long? = null,
) {
    val trainingPlanLoading: Boolean get() = "pyfa" in loading
    val gradesLoading: Boolean get() = "grades" in loading
    val examsLoading: Boolean get() = "exams" in loading
    val calendarLoading: Boolean get() = "calendar" in loading
    val freeClassroomsLoading: Boolean get() = "kxjs" in loading
    val teacherSearchLoading: Boolean get() = "teacher_search" in loading
    val teacherWeekLoading: Boolean get() = "teacher_week" in loading

    val selectedFreeRoomBuilding: XqeClassroomBuilding?
        get() = freeRoomBuildings.firstOrNull { it.code == selectedFreeRoomBuildingCode }
            ?: freeRoomBuildings.firstOrNull()
}

data class AppUpdateUiState(
    val checking: Boolean = false,
    val info: AppUpdateInfo? = null,
    val error: String? = null,
    val dialogVisible: Boolean = false,
    val downloading: Boolean = false,
    val downloadProgress: Float? = null,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val downloadedApkPath: String? = null,
    val downloadError: String? = null,
    val ignoredVersion: String = "",
    val lastCheckedAtMs: Long? = null,
)

data class DormLeaveUiState(
    val session: DormSession? = null,
    val hasStoredPassword: Boolean = false,
    val lastAccount: String = "",
    val loading: Set<String> = emptySet(),
    val authError: String? = null,
    val sessionExpired: Boolean = false,
    val captcha: DormCaptchaChallenge? = null,
    val leaveTypes: List<DormLeaveType> = emptyList(),
    val campuses: List<DormCampusOption> = emptyList(),
    val latestRecord: DormLeaveRecord? = null,
    val records: List<DormLeaveRecord> = emptyList(),
    val totalCount: Int = 0,
    val recordsPage: Int = 1,
    val recordsTotalPages: Int = 0,
    val loaded: Boolean = false,
    val fromCache: Boolean = false,
    val updatedAtMs: Long? = null,
    val error: String? = null,
    val actionError: String? = null,
    val actingRecordId: String? = null,
) {
    val isBound: Boolean get() = session != null
    val authLoading: Boolean get() = "auth" in loading
    val captchaLoading: Boolean get() = "captcha" in loading
    val overviewLoading: Boolean get() = "overview" in loading
    val submitting: Boolean get() = "submit" in loading
    val loadingMore: Boolean get() = "records_more" in loading
    val hasMoreRecords: Boolean get() = recordsPage < recordsTotalPages && records.size < totalCount
}

data class CampusUiState(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val tab: MainTab = MainTab.HOME,
    val detailStack: List<DetailRoute> = emptyList(),
    val qzxy: QzxyUiState = QzxyUiState(),
    val xqe: XqeUiState = XqeUiState(),
    val ykt: YktUiState = YktUiState(),
    val reminders: ReminderSettings = ReminderSettings(),
    val monthlyBudgetYuan: Int? = null,
    val appearance: AppearanceConfig = AppearanceConfig(),
    val library: LibraryUiState = LibraryUiState(),
    val secondClassroom: SecondClassroomUiState = SecondClassroomUiState(),
    val dorm: DormLeaveUiState = DormLeaveUiState(),
    val appUpdate: AppUpdateUiState = AppUpdateUiState(),
    val timetablePanel: TimetablePanel = TimetablePanel.COURSES,
    val profileDialog: ProfileDialog? = null,
) {
    val detail: DetailRoute? get() = detailStack.lastOrNull()
    val detailDepth: Int get() = detailStack.size
    val today: LocalDate get() = LocalDate.now()

    internal val displayName: String
        get() = qzxy.accountName?.takeIf { it.isNotBlank() }
            ?: qzxy.session?.name?.takeIf { it.isNotBlank() }
            ?: xqe.session?.name?.takeIf { it.isNotBlank() }
            ?: secondClassroom.session?.userName?.takeIf { it.isNotBlank() }
            ?: ykt.session?.userName?.takeIf { it.isNotBlank() }
            ?: dorm.session?.personName?.takeIf { it.isNotBlank() }
            ?: "同学"

    // The life-service provider may include a project name (e.g. 洗浴) in its school field.
    internal val schoolName: String?
        get() = xqe.session?.schoolName?.takeIf { it.isNotBlank() }
            ?: secondClassroom.session?.schoolName?.takeIf { it.isNotBlank() }
            ?: ykt.session?.schoolName?.takeIf { it.isNotBlank() }
            ?: qzxy.schoolName?.takeIf { it.isNotBlank() }

    internal val className: String?
        get() = secondClassroom.session?.className?.takeIf { it.isNotBlank() }
            ?: xqe.session?.className?.takeIf { it.isNotBlank() }

    val isHomeRefreshing: Boolean
        get() = qzxy.refreshingStatuses || "sync" in qzxy.loading ||
            "project_wallets" in qzxy.loading ||
            "timetable" in xqe.loading ||
            "balance" in ykt.loading ||
            library.loansLoading ||
            library.loggingIn ||
            secondClassroom.homeLoading
}

/**
 * Independent UI state for 安徽三联学院第二课堂 (win.9xueqi.com).
 * Never shares sessions, tokens, or school IDs with Xiqueer/Qzxy/YKT/Library.
 */
data class SecondClassroomUiState(
    val session: SecondClassroomSession? = null,
    val lastAccount: String = "",
    val loading: Set<String> = emptySet(),
    val authError: String? = null,
    val sessionExpired: Boolean = false,
    val loginBannerUrl: String? = null,
    // Home & dynamic modules
    val modules: SecondClassroomModules = SecondClassroomModules(),
    val platformConfig: SecondClassroomPlatformConfig = SecondClassroomPlatformConfig(),
    val decimalRaw: String = "",
    val unreadNoticeCount: Int = 0,
    val dynamicUnreadCount: Int = 0,
    val banners: List<SecondClassroomBanner> = emptyList(),
    val announcements: List<SecondClassroomAnnouncement> = emptyList(),
    val reportPop: SecondClassroomReportPop = SecondClassroomReportPop(),
    val waysConvert: List<SecondClassroomWaysConvert> = emptyList(),
    val homeActivities: List<SecondClassroomActivity> = emptyList(),
    val homeLoaded: Boolean = false,
    val homePartialErrors: List<String> = emptyList(),
    // Achievement & ranking
    val achievement: SecondClassroomAchievementDetail? = null,
    val rankList: List<SecondClassroomRankItem> = emptyList(),
    val selfRank: SecondClassroomSelfRank? = null,
    val classifyScores: List<SecondClassroomClassifyScore> = emptyList(),
    val termScores: List<SecondClassroomTermScore> = emptyList(),
    val achievementLoaded: Boolean = false,
    val achievementError: String? = null,
    // Personal read-only sections
    val myActivities: List<SecondClassroomActivity> = emptyList(),
    val myActivitiesTotal: Int = 0,
    val myActivitiesLoaded: Boolean = false,
    val myActivitiesError: String? = null,
    val moduleFlags: SecondClassroomModuleFlags = SecondClassroomModuleFlags(),
    val rewardsPenalties: List<SecondClassroomRewardPenalty> = emptyList(),
    val rewardsLoaded: Boolean = false,
    val rewardsError: String? = null,
    val myExaminations: List<SecondClassroomExamItem> = emptyList(),
    val homeExaminations: List<SecondClassroomExamItem> = emptyList(),
    val examsLoaded: Boolean = false,
    val examsError: String? = null,
    val siteApplies: List<SecondClassroomSiteApply> = emptyList(),
    val siteAppliesLoaded: Boolean = false,
    val siteAppliesError: String? = null,
    val joinedOrgs: List<SecondClassroomOrgItem> = emptyList(),
    val createdOrgs: List<SecondClassroomOrgItem> = emptyList(),
    val orgsLoaded: Boolean = false,
    val orgsError: String? = null,
    val creditSummary: SecondClassroomCreditSummary? = null,
    val creditLoaded: Boolean = false,
    val creditError: String? = null,
    // M3: Comprehensive Evaluation (read-only + local draft validation)
    val evaluateProjects: List<EvaluateProjectItem> = emptyList(),
    val evaluateProjectsTotal: Int = 0,
    val evaluateRequests: List<EvaluateRequestRecord> = emptyList(),
    val evaluateRequestsTotal: Int = 0,
    val evaluateSearch: String = "",
    val evaluateLoaded: Boolean = false,
    val evaluateError: String? = null,
    val selectedEvaluateProjectId: Long? = null,
    val selectedEvaluateDetail: EvaluateProjectDetail? = null,
    val evaluateDetailError: String? = null,
    val relateActivitySearchResults: List<SecondClassroomActivity> = emptyList(),
    // Extended read-only modules (live-verified endpoints)
    val extra: SecondClassroomExtraUiState = SecondClassroomExtraUiState(),
) {
    val isLoggedIn: Boolean get() = session != null
    val scoreUnit: String get() = platformConfig.scoreUnit.ifBlank { achievement?.unit?.ifBlank { "学分" } ?: "学分" }
    val authLoading: Boolean get() = "auth" in loading
    val homeLoading: Boolean get() = "home" in loading
    val achievementLoading: Boolean get() = "achievement" in loading
    val myActivitiesLoading: Boolean get() = "my_activities" in loading
    val rewardsLoading: Boolean get() = "rewards" in loading
    val examsLoading: Boolean get() = "exams" in loading
    val siteAppliesLoading: Boolean get() = "sites" in loading
    val orgsLoading: Boolean get() = "orgs" in loading
    val creditLoading: Boolean get() = "credit" in loading
    val evaluateLoading: Boolean get() = "evaluate" in loading
    val evaluateDetailLoading: Boolean get() = "evaluate_detail" in loading
    val plazaLoading: Boolean get() = "plaza" in loading
    val activityDetailLoading: Boolean get() = "activity_detail" in loading
    val assignLoading: Boolean get() = "assign" in loading
    val declareLoading: Boolean get() = "declare" in loading
    val declareDetailLoading: Boolean get() = "declare_detail" in loading
    val orgPlazaLoading: Boolean get() = "org_plaza" in loading
    val orgDetailLoading: Boolean get() = "org_detail" in loading
    val applyDetailLoading: Boolean get() = "apply_detail" in loading
    val faqLoading: Boolean get() = "faq" in loading
    val hubLoading: Boolean get() = "hub" in loading
    val submitting: Boolean get() = "submit" in loading
}

data class SecondClassroomExtraUiState(
    // Activity plaza & detail
    val plazaFilters: List<SecondClassroomFilterOption> = emptyList(),
    val plazaActivities: List<SecondClassroomActivity> = emptyList(),
    val plazaTotal: Int = 0,
    val plazaSearch: String = "",
    val plazaClassifyId: Long = 0L,
    val plazaLoaded: Boolean = false,
    val plazaError: String? = null,
    val selectedActivityId: Long? = null,
    val selectedActivityDetail: SecondClassroomActivityDetail? = null,
    val activityDetailError: String? = null,
    // Assign credits (教务赋分)
    val assignCategories: List<SecondClassroomFilterOption> = emptyList(),
    val assignYears: List<SecondClassroomAcademicYear> = emptyList(),
    val assignSelectedClassifyId: String = "",
    val assignSelectedYearId: String = "",
    val assignTotalScore: Double? = null,
    val assignRecords: List<SecondClassroomAssignRecord> = emptyList(),
    val assignLoaded: Boolean = false,
    val assignError: String? = null,
    // Award declarations (奖项申报)
    val declareFilters: List<SecondClassroomFilterOption> = emptyList(),
    val declareProjects: List<SecondClassroomDeclareProject> = emptyList(),
    val declareProjectsTotal: Int = 0,
    val declareRequests: List<EvaluateRequestRecord> = emptyList(),
    val declareRequestsTotal: Int = 0,
    val declareSearch: String = "",
    val declareClassifyId: Long = 0L,
    val declareLoaded: Boolean = false,
    val declareError: String? = null,
    val selectedDeclareDetail: SecondClassroomDeclareDetail? = null,
    val declareDetailError: String? = null,
    // Organization plaza & detail
    val orgNatures: List<SecondClassroomOrgNature> = emptyList(),
    val orgPlazaList: List<SecondClassroomOrgItem> = emptyList(),
    val orgPlazaTotal: Int = 0,
    val orgSearch: String = "",
    val orgSelectedNature: Int = 0,
    val orgPlazaLoaded: Boolean = false,
    val orgPlazaError: String? = null,
    val selectedOrgId: Long? = null,
    val selectedOrgDetail: SecondClassroomOrgDetail? = null,
    val orgDetailError: String? = null,
    // Evaluate apply detail (audit flow)
    val selectedApplyId: Long? = null,
    val selectedApplyDetail: EvaluateApplyDetail? = null,
    val applyDetailError: String? = null,
    // Systempal FAQ
    val faqCategories: List<SecondClassroomFilterOption> = emptyList(),
    val faqItems: List<SecondClassroomFaqItem> = emptyList(),
    val faqTotal: Int = 0,
    val faqSearch: String = "",
    val faqSelectedType: Int = 0,
    val faqLoaded: Boolean = false,
    val faqError: String? = null,
    // Inbox (阅办/消息), Dynamic Square, Credit records, Clock, Sites, Special modules
    val todoSummary: SecondClassroomTodoSummary = SecondClassroomTodoSummary(),
    val notices: List<SecondClassroomNoticeItem> = emptyList(),
    val inboxLoaded: Boolean = false,
    val inboxError: String? = null,
    val dynamicPosts: List<SecondClassroomDynamicPost> = emptyList(),
    val dynamicTotal: Int = 0,
    val dynamicLoaded: Boolean = false,
    val dynamicError: String? = null,
    val creditRecords: List<SecondClassroomCreditRecord> = emptyList(),
    val creditRecordType: Int = 1,
    val creditBlacklistRules: List<SecondClassroomFilterOption> = emptyList(),
    val clockTasks: List<SecondClassroomClockTask> = emptyList(),
    val clockLoaded: Boolean = false,
    val clockError: String? = null,
    val sites: List<SecondClassroomSiteItem> = emptyList(),
    val sitesLoaded: Boolean = false,
    val sitesError: String? = null,
    val buildActivities: List<SecondClassroomActivity> = emptyList(),
    val buildLoaded: Boolean = false,
    val buildError: String? = null,
    val specialItems: Map<SecondClassroomHubSection, List<SecondClassroomSpecialItem>> = emptyMap(),
    val specialLoaded: Set<SecondClassroomHubSection> = emptySet(),
    val specialErrors: Map<SecondClassroomHubSection, String> = emptyMap(),
)

data class LibraryUiState(
    val account: String = "",
    val hasStoredCredentials: Boolean = false,
    val loggingIn: Boolean = false,
    val loginError: String? = null,
    val firstLoginPasswordChangeRequired: Boolean = false,
    val firstLoginPasswordLength: Int = 8,
    /** True only after a successful OPAC response in this app process (or right after in-app login). */
    val sessionValid: Boolean = false,
    val sessionChecked: Boolean = false,
    val loading: Set<String> = emptySet(),
    val loans: List<LibraryLoan> = emptyList(),
    val loansLoaded: Boolean = false,
    val loansError: String? = null,
    val loansUpdatedAtMs: Long? = null,
    val loansFromCache: Boolean = false,
    val history: List<LibraryHistoryItem> = emptyList(),
    val historyLoaded: Boolean = false,
    val historyError: String? = null,
    val searchQuery: String = "",
    val searchResults: List<LibraryBookResult> = emptyList(),
    val searchPage: Int = 1,
    val searchTotalPages: Int = 1,
    val searchPerformed: Boolean = false,
    val searchError: String? = null,
    val selectedBookId: String? = null,
    val selectedBook: LibraryBookDetail? = null,
    val bookError: String? = null,
    val renewingLoanKey: String? = null,
    /** Monthly borrowing goal (school default: 12 books/month). */
    val monthlyBorrowGoal: Int = 12,
    /** When true, monthly progress counts all currently unreturned books plus target-month returns (deduped). */
    val goalIncludeUnreturned: Boolean = true,
    /** Recent OPAC search keywords, most recent first. */
    val searchHistory: List<String> = emptyList(),
    /** Cached holding counts (availableCount to totalCount) populated from detail/batch availability checks. */
    val bookAvailability: Map<String, Pair<Int, Int>> = emptyMap(),
    val checkingAvailability: Boolean = false,
) {
    val hasSavedSession: Boolean get() = hasStoredCredentials && account.isNotBlank()
    val session: LibraryWebSession?
        get() = if (hasSavedSession) LibraryWebSession() else null
    val loansLoading: Boolean get() = "loans" in loading
    val historyLoading: Boolean get() = "history" in loading
    val searching: Boolean get() = "search" in loading
    val bookLoading: Boolean get() = "book" in loading
}
