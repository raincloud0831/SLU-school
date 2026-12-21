package com.slu.campus.ui

import com.slu.campus.data.MainTab
import com.slu.campus.data.AppearanceConfig
import com.slu.campus.data.ReminderSettings
import com.slu.campus.data.ThemeMode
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
import com.slu.campus.online.WasherLastOrder
import com.slu.campus.online.WasherMode
import com.slu.campus.online.WasherStatus
import com.slu.campus.online.XqePeriodTime
import com.slu.campus.online.XqeSchool
import com.slu.campus.online.XqeSession
import com.slu.campus.online.XqeTerm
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
    val ownStatus: WasherStatus? = null,
    val lastOrder: WasherLastOrder? = null,
    val modes: List<WasherMode> = emptyList(),
    val modesDeviceKey: String? = null,
    val refreshedAtMs: Long? = null,
    /** "refresh", "modes" or "start" while a washer operation is running. */
    val busy: String? = null,
)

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
)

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
) {
    val isLoggedIn: Boolean get() = session != null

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
) {
    val detail: DetailRoute? get() = detailStack.lastOrNull()
    val detailDepth: Int get() = detailStack.size
    val today: LocalDate get() = LocalDate.now()

    val isHomeRefreshing: Boolean
        get() = "sync" in qzxy.loading ||
            "project_wallets" in qzxy.loading ||
            "timetable" in xqe.loading ||
            "balance" in ykt.loading ||
            library.loansLoading ||
            library.loggingIn
}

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
