package com.slu.campus

import com.slu.campus.online.LifeCategory
import com.slu.campus.online.LibraryBookDetail
import com.slu.campus.online.LibraryBookResult
import com.slu.campus.online.LibraryHistoryItem
import com.slu.campus.online.LibraryFirstLoginChallenge
import com.slu.campus.online.LibraryHolding
import com.slu.campus.online.LibraryLoan
import com.slu.campus.online.LibraryRemote
import com.slu.campus.online.LibrarySearchPage
import com.slu.campus.online.LibraryWebSession
import com.slu.campus.online.OnlineException
import com.slu.campus.online.QzxyAccountInfo
import com.slu.campus.online.QzxyBill
import com.slu.campus.online.QzxyConsumeResult
import com.slu.campus.online.QzxyDeviceInfo
import com.slu.campus.online.QzxyDownRateResult
import com.slu.campus.online.QzxyRemote
import com.slu.campus.online.QzxyCampusCardInfo
import com.slu.campus.online.QzxyRechargeChannel
import com.slu.campus.online.QzxyRechargeOptions
import com.slu.campus.online.QzxyRechargeOrder
import com.slu.campus.online.QzxyRechargePackage
import com.slu.campus.online.QzxyProject
import com.slu.campus.online.QzxyProjectSwitchResult
import com.slu.campus.online.QzxySession
import com.slu.campus.online.QzxyUsingOrder
import com.slu.campus.online.QzxyWallet
import com.slu.campus.online.WasherLastOrder
import com.slu.campus.online.WasherMode
import com.slu.campus.online.WasherStartData
import com.slu.campus.online.WasherStartResponse
import com.slu.campus.online.WasherStatus
import com.slu.campus.online.XqePeriodTime
import com.slu.campus.online.XqeRemote
import com.slu.campus.online.XqeSchool
import com.slu.campus.online.XqeSession
import com.slu.campus.online.XqeTerm
import com.slu.campus.online.XqeWeek
import com.slu.campus.online.YktBalance
import com.slu.campus.online.YktDefaults
import com.slu.campus.online.YktPayChannel
import com.slu.campus.online.YktRemote
import com.slu.campus.online.YktSession
import com.slu.campus.online.YktTrade
import com.slu.campus.online.YktTradePage
import com.slu.campus.online.parseXqeWeek
import com.slu.campus.online.ble.BleDeviceState
import com.slu.campus.online.ble.BleClient
import com.slu.campus.online.ble.BleConnectResult
import com.slu.campus.online.ble.BleDownRateData
import com.slu.campus.online.ble.BleUploadResult
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

internal val TEST_PERIODS: Map<Int, XqePeriodTime> = listOf(
    1 to XqePeriodTime(1, "08:00", "08:45"),
    2 to XqePeriodTime(2, "08:50", "09:35"),
    3 to XqePeriodTime(3, "09:50", "10:35"),
    4 to XqePeriodTime(4, "10:40", "11:25"),
    5 to XqePeriodTime(5, "14:00", "14:45"),
    6 to XqePeriodTime(6, "14:50", "15:35"),
    7 to XqePeriodTime(7, "16:10", "16:55"),
    8 to XqePeriodTime(8, "17:00", "17:45"),
    9 to XqePeriodTime(9, "19:00", "19:45"),
    10 to XqePeriodTime(10, "19:50", "20:35"),
).toMap()

internal class FakeQzxyRemoteForTests : QzxyRemote {
    var loginCalls = 0
    var lastLoginPhone: String = ""
    var lastLoginPassword: String = ""
    var smsRequestCount = 0
    var startWaterCalls = 0
    var closeOrderCalls = 0
    var consumeResultCalls = 0
    var queryUsingCalls = 0
    var startWasherCalls = 0
    var lastWasherModeId: Int? = null
    var rechargeOrderCalls = 0
    var lastRechargeChannel: QzxyRechargeChannel? = null
    var lastRechargeAmount: String? = null
    var lastRechargeOptionsProjectId: String? = null
    var lastRechargePackagesProjectId: String? = null
    var lastRechargeOrderProjectId: String? = null
    var lastQueryUsingProjectId: String? = null
    var lastWasherStatusProjectId: String? = null
    var lastStartWasherProjectId: String? = null
    var lastHairdryerModesProjectId: String? = null

    var walletValue = QzxyWallet(268.50, 200.0, 68.50)
    var walletByProject: MutableMap<String, QzxyWallet> = mutableMapOf()
    var projectsValue: List<QzxyProject> = listOf(QzxyProject("905", "测试大学"))
    var switchProjectFailure: OnlineException? = null
    var switchProjectCalls = 0
    var lastSwitchProjectId: String? = null
    var accountInfoValue = QzxyAccountInfo("林知夏", "2023123456")
    var projectName: String = "测试大学"
    var modes: List<WasherMode> = listOf(
        WasherMode(modeId = 29, name = "标准洗", priceYuan = 4.0, durationSeconds = 2400, description = "日常衣物"),
        WasherMode(modeId = 30, name = "快速洗", priceYuan = 2.5, durationSeconds = 1200, description = "轻度脏污"),
    )
    var startWasherResponse: WasherStartResponse = WasherStartResponse(false, WasherStartData(orderKey = "W-1"), "成功")
    var hairdryerModesValue: List<WasherMode> = listOf(
        WasherMode(modeId = 29, name = "电吹风模式一", priceYuan = 0.10, durationSeconds = 60),
        WasherMode(modeId = 30, name = "电吹风模式二", priceYuan = 0.50, durationSeconds = 300),
    )
    var lastOrderValue: WasherLastOrder? = null
    var projectInfoFailure: OnlineException? = null
    var walletFailure: OnlineException? = null
    var campusCardInfoValue: QzxyCampusCardInfo? = QzxyCampusCardInfo(
        studentNumber = "2023123456",
        studentName = "林知夏",
        amountYuan = 88.60,
        signStatus = 1,
    )
    var campusInfoFailure: OnlineException? = null
    var rechargeOptionsValue: QzxyRechargeOptions = QzxyRechargeOptions(
        payWays = listOf("36", "2", "26"),
        notice = "充值到账以学校一卡通系统为准",
    )
    var rechargePackagesValue: List<QzxyRechargePackage> = listOf(
        QzxyRechargePackage(101, "10", 0.0),
        QzxyRechargePackage(102, "20", 1.0),
        QzxyRechargePackage(103, "50", 5.0),
    )
    var rechargeOrderFactory: (QzxyRechargeChannel, String) -> QzxyRechargeOrder = { channel, _ ->
        when (channel) {
            QzxyRechargeChannel.ALIPAY -> QzxyRechargeOrder.Alipay(
                "app_id=2021000000000000&biz_content=%7B%22out_trade_no%22%3A%22R1%22%7D&sign=TEST-SIGN",
            )
            QzxyRechargeChannel.JUHE -> QzxyRechargeOrder.Browser(
                "https://cashier.example.test/juhe?order=R1",
                channel,
            )
            QzxyRechargeChannel.CAMPUS -> QzxyRechargeOrder.Browser(
                "https://campus.example.test/recharge?order=R1",
                channel,
            )
        }
    }
    var rechargeOptionsFailure: OnlineException? = null
    var rechargePackagesFailure: OnlineException? = null
    var rechargeOrderFailure: OnlineException? = null
    var bluetoothRateCalls = 0
    var bluetoothUploadCalls = 0
    var bluetoothFailCalls = 0
    var lastBleSignature: String? = null
    var lastBleXfData: String? = null
    var bluetoothRateData: BleDownRateData? = BleDownRateData(
        downData = "80010203",
        consumeDate = "20261219170000",
        orderNo = "BLE-ORDER-1",
    )
    var bluetoothUploadResult: BleUploadResult = BleUploadResult(upMoneyRaw = 40)
    var bluetoothRateFailure: OnlineException? = null

    val deviceByMac = mutableMapOf<String, QzxyDeviceInfo>()
    val usingQueue = ArrayDeque<QzxyUsingOrder?>()
    val downResultQueue = ArrayDeque<QzxyDownRateResult?>()
    val consumeQueue = ArrayDeque<QzxyConsumeResult?>()
    val washerStatusQueue = ArrayDeque<WasherStatus>()

    private val currentMonth: String = YearMonth.now().format(DateTimeFormatter.ofPattern("yyyy-MM"))
    private val previousMonth: String = YearMonth.now().minusMonths(1).format(DateTimeFormatter.ofPattern("yyyy-MM"))
    var allBills: List<QzxyBill> = listOf(
        QzxyBill("B-1001", "O-1001", "$currentMonth-19 12:20:00", 0.08, "热水器:东区 3 号楼 512"),
        QzxyBill("B-1002", "O-1002", "$currentMonth-18 08:10:00", 0.03, "直饮水机:教学楼 1 楼"),
        QzxyBill("B-1003", "O-1003", "$previousMonth-28 20:15:00", 4.00, "洗衣机:洗衣房 2 号机"),
    )
    var billsByProject: MutableMap<String, List<QzxyBill>> = mutableMapOf()

    override suspend fun login(telephone: String, rawPassword: String): QzxySession {
        loginCalls++
        lastLoginPhone = telephone
        lastLoginPassword = rawPassword
        return QzxySession(
            loginCode = "login-code-$loginCalls",
            userId = "12345678",
            accountId = "10001",
            projectId = "905",
            telephone = telephone,
            name = "林知夏",
        )
    }

    override suspend fun requestSmsCode(telephone: String) {
        smsRequestCount++
    }

    override suspend fun smsLogin(telephone: String, code: String): QzxySession {
        loginCalls++
        lastLoginPhone = telephone
        return QzxySession(
            loginCode = "sms-login-code-$loginCalls",
            userId = "12345678",
            accountId = "10001",
            projectId = "905",
            telephone = telephone,
            name = "林知夏",
        )
    }

    override suspend fun wallet(session: QzxySession): QzxyWallet {
        walletFailure?.let { throw it }
        return walletByProject[session.projectId] ?: walletValue
    }

    override suspend fun accountInfo(session: QzxySession): QzxyAccountInfo =
        accountInfoValue.copy(telephone = session.telephone)

    override suspend fun projectInfo(session: QzxySession): String? {
        projectInfoFailure?.let { throw it }
        return projectsValue.firstOrNull { it.projectId == session.projectId }?.projectName ?: projectName
    }

    override suspend fun projects(session: QzxySession): List<QzxyProject> = projectsValue

    override suspend fun switchProject(session: QzxySession, projectId: String): QzxyProjectSwitchResult {
        switchProjectCalls++
        lastSwitchProjectId = projectId
        switchProjectFailure?.let { throw it }
        val project = projectsValue.firstOrNull { it.projectId == projectId }
            ?: throw OnlineException("项目不存在")
        return QzxyProjectSwitchResult(
            session = session.copy(
                loginCode = "login-$projectId",
                accountId = "acct-$projectId",
                projectId = projectId,
                schoolName = project.projectName,
            ),
            projectName = project.projectName,
        )
    }

    override suspend fun bills(session: QzxySession, month: String): List<QzxyBill> =
        (billsByProject[session.projectId] ?: allBills).filter { it.consumeDate.startsWith(month) }

    override suspend fun deviceInfo(session: QzxySession, mac: String): QzxyDeviceInfo {
        val key = QzxyDeviceInfo.normalizeMac(mac)
        return deviceByMac[key] ?: throw OnlineException("未找到该设备")
    }

    override suspend fun queryUsing(session: QzxySession, snCode: String): QzxyUsingOrder? {
        queryUsingCalls++
        lastQueryUsingProjectId = session.projectId
        return usingQueue.removeFirstOrNull()
    }

    override suspend fun startWater(session: QzxySession, snCode: String) {
        startWaterCalls++
    }

    override suspend fun queryDownRateResult(session: QzxySession, snCode: String): QzxyDownRateResult? =
        downResultQueue.removeFirstOrNull()

    override suspend fun closeOrder(session: QzxySession, snCode: String, orderNo: String): Boolean {
        closeOrderCalls++
        return true
    }

    override suspend fun consumeResult(session: QzxySession, snCode: String, orderNo: String): QzxyConsumeResult? {
        consumeResultCalls++
        return consumeQueue.removeFirstOrNull()
    }

    override suspend fun washerModes(session: QzxySession, smallTypeId: Int): List<WasherMode> = modes

    override suspend fun hairdryerModes(session: QzxySession, device: QzxyDeviceInfo): List<WasherMode> =
        hairdryerModesValue.also { lastHairdryerModesProjectId = session.projectId }

    override suspend fun startWasher(session: QzxySession, device: QzxyDeviceInfo, modeId: Int): WasherStartResponse {
        startWasherCalls++
        lastWasherModeId = modeId
        lastStartWasherProjectId = session.projectId
        return startWasherResponse
    }

    override suspend fun washerStatus(session: QzxySession, device: QzxyDeviceInfo): WasherStatus {
        lastWasherStatusProjectId = session.projectId
        return washerStatusQueue.removeFirstOrNull() ?: WasherStatus(isOwner = true)
    }

    override suspend fun lastOrderByMac(session: QzxySession, device: QzxyDeviceInfo): WasherLastOrder? =
        lastOrderValue

    override suspend fun campusCardInfo(session: QzxySession): QzxyCampusCardInfo? {
        campusInfoFailure?.let { throw it }
        return campusCardInfoValue
    }

    override suspend fun rechargeOptions(session: QzxySession): QzxyRechargeOptions {
        lastRechargeOptionsProjectId = session.projectId
        rechargeOptionsFailure?.let { throw it }
        return rechargeOptionsValue
    }

    override suspend fun rechargePackages(session: QzxySession): List<QzxyRechargePackage> {
        lastRechargePackagesProjectId = session.projectId
        rechargePackagesFailure?.let { throw it }
        return rechargePackagesValue
    }

    override suspend fun createRecharge(
        session: QzxySession,
        channel: QzxyRechargeChannel,
        amount: String,
    ): QzxyRechargeOrder {
        rechargeOrderCalls++
        lastRechargeChannel = channel
        lastRechargeAmount = amount
        lastRechargeOrderProjectId = session.projectId
        rechargeOrderFailure?.let { throw it }
        return rechargeOrderFactory(channel, amount)
    }

    override suspend fun bluetoothRateOrder(
        session: QzxySession,
        device: QzxyDeviceInfo,
        state: BleDeviceState,
        xfModel: String,
        signature: String,
    ): BleDownRateData? {
        bluetoothRateCalls++
        lastBleSignature = signature
        bluetoothRateFailure?.let { throw it }
        return bluetoothRateData
    }

    override suspend fun bluetoothUploadData(
        session: QzxySession,
        protocolType: String,
        randomNumber: String,
        xfData: String,
        signature: String,
    ): BleUploadResult {
        bluetoothUploadCalls++
        lastBleXfData = xfData
        return bluetoothUploadResult
    }

    override suspend fun bluetoothFailOrder(
        session: QzxySession,
        consumeDate: String,
        signature: String,
    ) {
        bluetoothFailCalls++
    }
}

internal class FakeXqeRemoteForTests : XqeRemote {
    var loginCalls = 0
    var lastLoginPassword: String = ""
    var expireNextWeek = false
    val weekRequests = mutableListOf<Pair<String, Int>>()
    var schoolsList: List<XqeSchool> = listOf(
        XqeSchool("12623", "测试学院", "ceshi"),
        XqeSchool("12624", "另一所学院", "lingyisuo"),
    )
    var termsList: List<XqeTerm> = listOf(
        XqeTerm("20261", "2026-2027学年第二学期", isCurrent = false),
        XqeTerm("20260", "2026-2027学年第一学期", isCurrent = true),
    )
    var periodTimes: Map<Int, XqePeriodTime> = TEST_PERIODS

    override suspend fun schools(): List<XqeSchool> = schoolsList

    override suspend fun login(schoolCode: String, account: String, rawPassword: String): XqeSession {
        loginCalls++
        lastLoginPassword = rawPassword
        val schoolName = schoolsList.firstOrNull { it.code == schoolCode }?.name.orEmpty()
        return XqeSession(
            schoolCode = schoolCode,
            schoolName = schoolName,
            account = account,
            userId = "${schoolCode}_$account",
            userType = "STU",
            uuid = "uuid-$loginCalls",
            token = "token-$loginCalls",
            name = "林知夏",
            cacheMd5 = "cafe",
        )
    }

    override suspend fun terms(session: XqeSession): List<XqeTerm> = termsList

    override suspend fun periodTimes(session: XqeSession): Map<Int, XqePeriodTime> = periodTimes

    override suspend fun weekTimetable(
        session: XqeSession,
        termCode: String,
        week: Int,
        periods: Map<Int, XqePeriodTime>,
    ): XqeWeek {
        weekRequests += termCode to week
        if (expireNextWeek) {
            expireNextWeek = false
            throw OnlineException("口令失败", sessionExpired = true)
        }
        return sampleWeek(termCode, week, periods.ifEmpty { periodTimes }, LocalDate.now())
    }
}

internal fun sampleWeek(
    termCode: String,
    week: Int,
    periods: Map<Int, XqePeriodTime>,
    today: LocalDate,
    weekOffsetFromCurrent: Long = 4,
): XqeWeek {
    val currentMonday = today.minusDays((today.dayOfWeek.value - 1).toLong())
    val firstMonday = currentMonday.minusWeeks(weekOffsetFromCurrent)
    val root = JSONObject()
        // Simulate the real gateway: qssj is the Monday of the requested week.
        .put("qssj", firstMonday.plusWeeks((week - 1).coerceAtLeast(0).toLong()).toString())
        .put("maxzc", "18")
    fun course(name: String, teacher: String, room: String, sections: String, weeks: String): JSONObject =
        JSONObject()
            .put("kcmc", name)
            .put("rkjs", teacher)
            .put("skdd", room)
            .put("jcxx", sections)
            .put("skzs", weeks)
            .put("kcdm", "CODE-${name.hashCode()}")
            .put("skbj", "BJ-${name.hashCode()}")
            .put("skbjmc", "$name 教学班")

    val monday = JSONArray()
        .put(course("高等数学 A2", "王建国", "博学楼 B203", "1-2节", "1-16周"))
        .put(course("数据结构与算法", "李敏", "信息楼 A305", "3-4节", "1-16周"))
        .put(course("大学英语 IV", "陈思雨", "明德楼 C108", "5-6节", "1-16周"))
    val wednesday = JSONArray()
        .put(course("操作系统", "赵磊", "信息楼 A210", "1-2节", "1-16周"))
        .put(course("马克思主义基本原理", "刘芳", "明德楼 D301", "3-4节", "1-16周"))
    val friday = JSONArray()
        .put(course("概率论与数理统计", "周明", "博学楼 B105", "3-4节", "1-16周"))
    root.put("week1", monday)
    root.put("week2", JSONArray())
    root.put("week3", wednesday)
    root.put("week4", JSONArray())
    root.put("week5", friday)
    root.put("week6", JSONArray())
    root.put("week7", JSONArray())
    val todayWeekday = today.dayOfWeek.value
    if (todayWeekday !in setOf(1, 3, 5)) {
        root.put(
            "week$todayWeekday",
            JSONArray().put(course("创新创业讲座", "林晓", "博学楼 A101", "7-8节", "1-16周")),
        )
    }
    return parseXqeWeek(root, termCode, week, periods)
}

internal fun sampleShowerDevice(mac: String = "AABBCCDDEE01"): QzxyDeviceInfo = QzxyDeviceInfo(
    macAddress = mac,
    snCode = "SN-SHOWER-001",
    deviceId = 18224,
    deviceName = "热水器-东区-3号楼-5层-512",
    withholdMoney = 2.0,
    onlineStatusId = 1,
    projectId = "905",
)

internal fun sampleDrinkingDevice(mac: String = "AABBCCDDEE02"): QzxyDeviceInfo = QzxyDeviceInfo(
    macAddress = mac,
    snCode = "SN-DRINK-001",
    deviceId = 18225,
    deviceName = "直饮水机-教学楼-1层-大厅",
    bigTypeId = 5,
    withholdMoney = 1.0,
    onlineStatusId = 1,
    projectId = "905",
)

internal fun sampleWasherDevice(mac: String = "AABBCCDDEE03"): QzxyDeviceInfo = QzxyDeviceInfo(
    macAddress = mac,
    snCode = "SN-WASH-001",
    deviceId = 18226,
    deviceName = "洗衣机-洗衣房-2号机",
    bigTypeId = 6,
    smallTypeId = 58,
    withholdMoney = 4.0,
    onlineStatusId = 1,
    projectId = "905",
)

internal fun sampleHairdryerDevice(mac: String = "AABBCCDDEE04"): QzxyDeviceInfo = QzxyDeviceInfo(
    macAddress = mac,
    snCode = "SN-HAIR-001",
    deviceId = 18227,
    deviceName = "吹风机-3号楼-1号",
    bigTypeId = 7,
    smallTypeId = 58,
    withholdMoney = 0.10,
    onlineStatusId = 1,
    projectId = "905",
    communicationTypeId = 5,
)

internal class FakeBleClientForTests : BleClient {
    override var isReady: Boolean = false
    var connectResult: BleConnectResult = BleConnectResult.Ready
    val queryStates = ArrayDeque<BleDeviceState>()
    var writeRateResult: Boolean = true
    var closeResult: Boolean = true
    var collectPayload: ByteArray? = ByteArray(42).also { it[0] = 0x80.toByte() }
    var writeBackResult: Boolean = true
    var connectCalls = 0
    var disconnectCalls = 0
    var queryCalls = 0
    var writeRateCalls = 0
    var closeCalls = 0
    var collectCalls = 0
    var writeBackCalls = 0
    var lastDownData: ByteArray? = null
    var lastWriteBack: ByteArray? = null

    override suspend fun connect(mac: String, timeoutMs: Long): BleConnectResult {
        connectCalls++
        if (connectResult is BleConnectResult.Ready) isReady = true
        return connectResult
    }

    override fun disconnect() {
        disconnectCalls++
        isReady = false
    }

    override suspend fun query(timeoutMs: Long): BleDeviceState? {
        queryCalls++
        return queryStates.removeFirstOrNull()
    }

    override suspend fun writeRate(downData: ByteArray, timeoutMs: Long): Boolean {
        writeRateCalls++
        lastDownData = downData
        return writeRateResult
    }

    override suspend fun closeValve(timeoutMs: Long): Boolean {
        closeCalls++
        return closeResult
    }

    override suspend fun collect(timeoutMs: Long): ByteArray? {
        collectCalls++
        return collectPayload
    }

    override suspend fun writeBack(data: ByteArray, timeoutMs: Long): Boolean {
        writeBackCalls++
        lastWriteBack = data
        return writeBackResult
    }
}

internal class FakeYktRemoteForTests : YktRemote {
    var loginCalls = 0
    var lastAccount = ""
    var lastPassword = ""
    var balanceCalls = 0
    var channelCalls = 0
    var rechargeCalls = 0
    var lastAmountCents: Long? = null
    var lastChannel: YktPayChannel? = null
    var tradeCalls = 0
    var lastTradeDays: Int? = null
    var tradeFailure: OnlineException? = null

    var sessionValue = YktSession(
        token = "ykt-token-1",
        workNo = "2023123456",
        userName = "林知夏",
        custCode = "TEST-CUST-001",
    )
    var balanceValue: YktBalance? = YktBalance(
        wallet0Cents = 5000,
        wallet1Cents = 0,
        wallet2Cents = 0,
        amountCents = 0,
        cardStatus = 0,
        cardType = 1,
    )
    var channelsValue: List<YktPayChannel> = listOf(
        YktPayChannel(
            id = 1,
            schoolNo = YktDefaults.SCHOOL_NO,
            channelName = "BOC_GATEWAY_PAY",
            payName = "统一支付微信支付",
            iconUrl = "/extra/icon/icon_weixin.png",
            status = 0,
            sort = 1,
            payUrl = "/bocGateway/recharge",
        ),
        YktPayChannel(
            id = 2,
            schoolNo = YktDefaults.SCHOOL_NO,
            channelName = "BOC_GATEWAY_ALI_PAY",
            payName = "统一支付支付宝支付",
            iconUrl = "/extra/icon/icon_alipay.png",
            status = 0,
            sort = 2,
            payUrl = "/bocGateway/recharge",
        ),
    )
    var payUrlValue: String = "https://epay.slu.edu.cn:1228/zhifu/payAccept.aspx?prePayId=test-prepay"
    var tradesValue: List<YktTrade> = listOf(
        YktTrade("T-1", "食堂消费", -1200, "2026-12-20 12:10:00", isRecharge = 0, payWay = 2, devName = "一食堂"),
        YktTrade("T-2", "一卡通充值", 10000, "2026-12-19 18:00:00", isRecharge = 1, payWay = 4),
        YktTrade("T-3", "直饮水", -250, "2026-12-19 09:30:00", isRecharge = 0, payWay = 2, devName = "教学楼"),
    )

    var loginFailure: OnlineException? = null
    var balanceFailure: OnlineException? = null
    var channelsFailure: OnlineException? = null
    var rechargeFailure: OnlineException? = null

    override suspend fun login(schoolNo: String, workNo: String, password: String): YktSession {
        loginCalls++
        lastAccount = workNo
        lastPassword = password
        loginFailure?.let { throw it }
        return sessionValue.copy(workNo = workNo.ifBlank { sessionValue.workNo }, schoolNo = schoolNo)
    }

    override suspend fun balance(session: YktSession): YktBalance? {
        balanceCalls++
        balanceFailure?.let { throw it }
        return balanceValue
    }

    override suspend fun payChannels(session: YktSession): List<YktPayChannel> {
        channelCalls++
        channelsFailure?.let { throw it }
        return channelsValue
    }

    override suspend fun createRecharge(
        session: YktSession,
        channel: YktPayChannel,
        amountCents: Long,
    ): String {
        rechargeCalls++
        lastChannel = channel
        lastAmountCents = amountCents
        rechargeFailure?.let { throw it }
        return payUrlValue
    }

    override suspend fun tradeList(session: YktSession, days: Int, pageNum: Int, pageSize: Int): YktTradePage {
        tradeCalls++
        lastTradeDays = days
        tradeFailure?.let { throw it }
        if (pageNum > 1) return YktTradePage(emptyList(), tradesValue.size)
        val items = tradesValue.take(pageSize)
        return YktTradePage(items = items, total = tradesValue.size)
    }
}

internal class FakeLibraryRemoteForTests : LibraryRemote {
    var loginValue: LibraryWebSession = LibraryWebSession()
    var loginFailure: Throwable? = null
    var loginCalls = 0
    var clearSessionCalls = 0
    var lastLoginAccount: String? = null
    var lastLoginWebVpnPassword: String? = null
    var lastLoginOpacPassword: String? = null
    var changePasswordValue: String = "密码修改成功，请重新登录"
    var changePasswordFailure: Throwable? = null
    var changePasswordCalls = 0
    var lastPasswordChallenge: LibraryFirstLoginChallenge? = null
    var lastOldPassword: String? = null
    var lastNewPassword: String? = null
    var loansValue: List<LibraryLoan> = listOf(
        LibraryLoan(
            key = "ctl00${'$'}ContentPlaceHolder1${'$'}GridView1${'$'}ctl02${'$'}CheckBox1",
            title = "测试图书甲",
            callNumber = "O13 679",
            location = "第三书库",
            renewCount = 0,
            borrowDate = "2026-12-14 10:12:03",
            dueDate = "2027-01-13",
            overdueText = "-24 天",
            renewable = true,
            checkboxName = "ctl00${'$'}ContentPlaceHolder1${'$'}GridView1${'$'}ctl02${'$'}CheckBox1",
        ),
        LibraryLoan(
            key = "loan-1-TP3",
            title = "测试图书乙",
            callNumber = "TP3 123",
            location = "第二书库",
            renewCount = 2,
            borrowDate = "2026-11-01",
            dueDate = "2026-12-01",
            overdueText = "3 天",
            renewable = false,
        ),
    )
    var loansFailure: Throwable? = null
    var renewResult: String = "续借成功！"
    var renewFailure: Throwable? = null
    var historyValue: List<LibraryHistoryItem> = listOf(
        LibraryHistoryItem("历史图书", "H1", "2025-09-01", "2025-10-01"),
    )
    var historyFailure: Throwable? = null
    var searchResultsValue: List<LibraryBookResult> = listOf(
        LibraryBookResult("0121593034", "检索结果图书", "O13 679", "测试作者", "测试出版社", "2021"),
    )
    var searchPagesValue: Map<Int, List<LibraryBookResult>> = emptyMap()
    var searchFailure: Throwable? = null
    var lastSearchPage: Int = 1
    var bookValue: LibraryBookDetail = LibraryBookDetail(
        id = "0121593034",
        title = "检索结果图书",
        author = "测试作者",
        isbn = "978-7-5170-2623-5",
        callNumber = "O13 679",
        clc = "O13",
        publisher = "测试出版社",
        publishDate = "2021",
        holdings = listOf(
            LibraryHolding(location = "第三书库", callNumber = "O13 679", barcode = "1494333"),
        ),
    )
    var bookFailure: Throwable? = null
    var loansCalls = 0
    var renewCalls = 0
    var historyCalls = 0
    var searchCalls = 0
    var bookCalls = 0
    var lastRenewLoan: LibraryLoan? = null
    var lastSearchQuery: String? = null
    var lastBookId: String? = null

    override suspend fun login(account: String, webVpnPassword: String, opacPassword: String): LibraryWebSession {
        loginCalls++
        lastLoginAccount = account
        lastLoginWebVpnPassword = webVpnPassword
        lastLoginOpacPassword = opacPassword
        loginFailure?.let { throw it }
        return loginValue
    }

    override suspend fun changeFirstLoginPassword(
        challenge: LibraryFirstLoginChallenge,
        oldPassword: String,
        newPassword: String,
    ): String {
        changePasswordCalls++
        lastPasswordChallenge = challenge
        lastOldPassword = oldPassword
        lastNewPassword = newPassword
        changePasswordFailure?.let { throw it }
        return changePasswordValue
    }

    override fun clearSession() {
        clearSessionCalls++
    }

    override suspend fun loans(session: LibraryWebSession): List<LibraryLoan> {
        loansCalls++
        loansFailure?.let { throw it }
        return loansValue
    }

    override suspend fun renew(session: LibraryWebSession, loan: LibraryLoan): String {
        renewCalls++
        lastRenewLoan = loan
        renewFailure?.let { throw it }
        return renewResult
    }

    override suspend fun history(session: LibraryWebSession): List<LibraryHistoryItem> {
        historyCalls++
        historyFailure?.let { throw it }
        return historyValue
    }

    override suspend fun search(session: LibraryWebSession, query: String): List<LibraryBookResult> {
        searchCalls++
        lastSearchQuery = query
        searchFailure?.let { throw it }
        return searchResultsValue
    }

    override suspend fun searchPage(session: LibraryWebSession, query: String, page: Int): LibrarySearchPage {
        if (searchPagesValue.isEmpty()) {
            lastSearchPage = page
            return super.searchPage(session, query, page)
        }
        searchCalls++
        lastSearchQuery = query
        lastSearchPage = page
        searchFailure?.let { throw it }
        val totalPages = searchPagesValue.keys.maxOrNull()?.coerceAtLeast(1) ?: 1
        val safePage = page.coerceIn(1, totalPages)
        return LibrarySearchPage(
            query = query,
            page = safePage,
            totalPages = totalPages,
            items = searchPagesValue[safePage].orEmpty(),
        )
    }

    override suspend fun book(session: LibraryWebSession, id: String): LibraryBookDetail {
        bookCalls++
        lastBookId = id
        bookFailure?.let { throw it }
        return bookValue.copy(id = id)
    }
}
