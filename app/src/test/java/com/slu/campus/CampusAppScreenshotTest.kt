package com.slu.campus

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import com.slu.campus.data.MainTab
import com.slu.campus.data.GlassStyle
import com.slu.campus.data.ThemeMode
import com.slu.campus.data.ThemePalette
import com.slu.campus.data.TimetableViewMode
import com.slu.campus.online.AliyunStsCredentials
import com.slu.campus.online.AppUpdateInfo
import com.slu.campus.online.AppUpdateRemote
import com.slu.campus.online.EvaluateApplyPayload
import com.slu.campus.online.EvaluateApplyResult
import com.slu.campus.online.EvaluateOption
import com.slu.campus.online.EvaluateProjectDetail
import com.slu.campus.online.EvaluateProjectItem
import com.slu.campus.online.EvaluateRequestRecord
import com.slu.campus.online.LifeCategory
import com.slu.campus.online.LibraryFirstLoginChallenge
import com.slu.campus.online.LibraryFirstLoginRequiredException
import com.slu.campus.online.OnlineStore
import com.slu.campus.online.QzxyProject
import com.slu.campus.online.QzxyRechargeOptions
import com.slu.campus.online.QzxyWallet
import com.slu.campus.online.SecondClassroomAchievementDetail
import com.slu.campus.online.SecondClassroomAchievementTag
import com.slu.campus.online.SecondClassroomActivity
import com.slu.campus.online.SecondClassroomAnnouncement
import com.slu.campus.online.SecondClassroomBanner
import com.slu.campus.online.SecondClassroomClassifyScore
import com.slu.campus.online.SecondClassroomCreditSummary
import com.slu.campus.online.SecondClassroomExamItem
import com.slu.campus.online.SecondClassroomModuleEntry
import com.slu.campus.online.SecondClassroomModuleFlags
import com.slu.campus.online.SecondClassroomModules
import com.slu.campus.online.SecondClassroomOrgItem
import com.slu.campus.online.SecondClassroomPage
import com.slu.campus.online.SecondClassroomRankItem
import com.slu.campus.online.SecondClassroomRemote
import com.slu.campus.online.SecondClassroomReportPop
import com.slu.campus.online.SecondClassroomRewardPenalty
import com.slu.campus.online.SecondClassroomSchool
import com.slu.campus.online.SecondClassroomSelfRank
import com.slu.campus.online.SecondClassroomSession
import com.slu.campus.online.SecondClassroomSiteApply
import com.slu.campus.online.SecondClassroomTermScore
import com.slu.campus.online.SecondClassroomWaysConvert
import com.slu.campus.online.UpdateSource
import com.slu.campus.online.XqeBuildingFreeRoomsResult
import com.slu.campus.online.XqeClassroomBuilding
import com.slu.campus.online.XqeClassroomSchedule
import com.slu.campus.online.XqeCourse
import com.slu.campus.online.XqeCourseSearchItem
import com.slu.campus.online.XqeFreeClassroom
import com.slu.campus.online.XqeGradeFlag
import com.slu.campus.online.XqeGradeItem
import com.slu.campus.online.XqeGradePassStatus
import com.slu.campus.online.XqeGradeSummary
import com.slu.campus.online.XqeJwBellPeriod
import com.slu.campus.online.XqeJwRemote
import com.slu.campus.online.XqeLevelExamItem
import com.slu.campus.online.XqePeriodTime
import com.slu.campus.online.XqeRemote
import com.slu.campus.online.XqeSchool
import com.slu.campus.online.XqeSchoolCalendar
import com.slu.campus.online.XqeSession
import com.slu.campus.online.XqeSlotStatus
import com.slu.campus.online.XqeTeacherRef
import com.slu.campus.online.XqeTerm
import com.slu.campus.online.XqeTrainingPlan
import com.slu.campus.online.XqeWeek
import com.slu.campus.online.YktTrade
import com.slu.campus.online.summarizeXqeGrades
import com.slu.campus.ui.CampusApp
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.DetailRoute
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate

/**
 * Renders the real Compose tree with fake online remotes and Robolectric native
 * graphics, saving PNG screenshots for documentation and visual review.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class CampusAppScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var viewModel: CampusViewModel
    private lateinit var qzxy: FakeQzxyRemoteForTests
    private lateinit var xqe: FakeXqeRemoteForTests
    private lateinit var ykt: FakeYktRemoteForTests
    private lateinit var library: FakeLibraryRemoteForTests

    private val screenshotDir: File by lazy {
        val dir = File(System.getenv("SLU_SCREENSHOT_DIR") ?: "../docs/screenshots")
        dir.mkdirs()
        dir
    }

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        listOf("slu_online_prefs", "slu_secure_store", "slu_campus_prefs").forEach { name ->
            app.getSharedPreferences(name, 0).edit().clear().commit()
        }
        qzxy = FakeQzxyRemoteForTests().apply {
            deviceByMac["AABBCCDDEE01"] = sampleShowerDevice()
            deviceByMac["AABBCCDDEE02"] = sampleDrinkingDevice()
            deviceByMac["AABBCCDDEE03"] = sampleWasherDevice()
            deviceByMac["AABBCCDDEE04"] = sampleHairdryerDevice()
        }
        xqe = FakeXqeRemoteForTests()
        ykt = FakeYktRemoteForTests()
        library = FakeLibraryRemoteForTests()
        viewModel = CampusViewModel(app, qzxy, xqe, OnlineStore(app), autoSync = false, yktRemote = ykt, libraryRemote = library)
    }

    @Test
    fun homeCardsExposeTheSameDeviceStatusesAsLife() {
        viewModel.submitQzxyLogin("13800001111", "sample")
        val devices = listOf(
            sampleShowerDevice(),
            sampleDrinkingDevice("AABBCCDDEE15").copy(snCode = "SECOND-DRINK", deviceName = "东区一楼"),
            sampleDrinkingDevice().copy(onlineStatusId = 0),
            sampleWasherDevice(),
            sampleHairdryerDevice(),
        )
        devices.forEach { device ->
            qzxy.deviceByMac[device.macAddress] = device
            viewModel.submitDeviceCode(device.macAddress)
            viewModel.closeDetail()
        }
        qzxy.washerStatusQueue.add(
            com.slu.campus.online.WasherStatus(isOwner = false, remainingSeconds = 120, orderKey = "other"),
        )
        viewModel.selectTab(MainTab.HOME)
        composeRule.setContent { CampusApp(viewModel) }
        composeRule.onNodeWithTag("homeScroll").performScrollToNode(hasText("他人使用中"))
        composeRule.onNodeWithText("他人使用中").assertIsDisplayed()
        composeRule.onNodeWithText("离线").assertIsDisplayed()
        composeRule.onAllNodes(hasText("空闲"), useUnmergedTree = true).fetchSemanticsNodes().also { check(it.size == 3) }
        snap("05b-home-life-status")
    }

    @Test
    fun captureOnlineAppFlow() {
        qzxy.projectsValue = listOf(
            QzxyProject("905", "安徽三联学院洗浴", "洗浴"),
            QzxyProject("906", "安徽三联学院洗衣饮水吹风", "洗衣饮水吹风"),
        )
        qzxy.walletByProject["905"] = QzxyWallet(12.40, 10.40, 2.00)
        qzxy.walletByProject["906"] = QzxyWallet(26.32, 26.32, 0.0)
        qzxy.billsByProject["905"] = listOf(qzxy.allBills[0])
        qzxy.billsByProject["906"] = listOf(qzxy.allBills[1], qzxy.allBills[2])
        qzxy.rechargeOptionsValue = QzxyRechargeOptions(payWays = listOf("2"), notice = null)
        composeRule.setContent { CampusApp(viewModel) }
        snap("01-home-unbound")

        act { viewModel.openDetail(DetailRoute.BindQzxy) }
        snap("02-bind-qzxy")

        act {
            viewModel.closeDetail()
            viewModel.openDetail(DetailRoute.BindXiqueer)
            viewModel.loadXqeSchools()
            viewModel.updateXqeSchoolQuery("测试")
            val school = viewModel.uiState.value.xqe.filteredSchools().firstOrNull()
            if (school != null) viewModel.selectXqeSchool(school)
        }
        snap("03-bind-xiqueer")

        // Bind both services and three devices through the real ViewModel flows.
        act { viewModel.closeDetail() }
        act { viewModel.submitQzxyLogin("13800001111", "secret") }
        act { viewModel.submitDeviceCode("KLCXKJ-Water,M,AABBCCDDEE01") }
        act { viewModel.closeDetail() }
        act { viewModel.submitDeviceCode("AA:BB:CC:DD:EE:02") }
        act { viewModel.closeDetail() }
        act { viewModel.submitDeviceCode("AABBCCDDEE03") }
        act { viewModel.closeDetail() }
        act { viewModel.submitDeviceCode("AABBCCDDEE04") }
        act { viewModel.closeDetail() }
        act {
            val school = viewModel.uiState.value.xqe.filteredSchools().first()
            viewModel.selectXqeSchool(school)
            viewModel.submitXqeLogin("2024001", "xqe-secret")
            viewModel.selectXqeDay(1)
        }

        snap("04-timetable")

        act { viewModel.selectTab(MainTab.HOME) }
        snap("05-home-bound")

        act { viewModel.selectTab(MainTab.LIFE) }
        snap("06-life-hub")

        act { viewModel.openDetail(DetailRoute.LifeDevice(LifeCategory.SHOWER)) }
        snap("07-shower-control")

        act { viewModel.openDetail(DetailRoute.LifeDevice(LifeCategory.DRINKING)) }
        snap("08-drinking-control")

        act { viewModel.openDetail(DetailRoute.Washer) }
        snap("09-washer")

        act { viewModel.openDetail(DetailRoute.HairDryer) }
        snap("16-hairdryer")

        act { viewModel.openDetail(DetailRoute.AddDevice) }
        snap("10-add-device")

        act { viewModel.openDetail(DetailRoute.Bills) }
        snap("11-bills")

        act {
            val entries = viewModel.uiState.value.qzxy.projectBills
            val entry = entries.firstOrNull { it.bill.orderId == "B-W1" } ?: entries.first()
            viewModel.openDetail(DetailRoute.BillDetail(entry.bill, entry.projectName))
        }
        snap("17-bill-detail")

        act { viewModel.openDetail(DetailRoute.CampusCard) }
        snap("14-wallet-recharge")

        act { viewModel.openDetail(DetailRoute.Ykt) }
        snap("18-ykt-login")
        act { viewModel.submitYktLogin("2023123456", "onecard-secret") }
        snap("19-ykt-center")
        act {
            viewModel.selectYktAmount("50")
            viewModel.submitYktRecharge()
            viewModel.dismissYktPayment()
        }
        snap("20-ykt-awaiting")
        act {
            ykt.balanceValue = ykt.balanceValue?.copy(wallet0Cents = 10000)
            viewModel.refreshYktAfterPayment()
        }

        act { viewModel.openDetail(DetailRoute.Alerts) }
        snap("21-alerts")

        act { viewModel.selectTab(MainTab.PROFILE) }
        snap("12-profile")

        act {
            viewModel.selectTab(MainTab.HOME)
            viewModel.setThemeMode(ThemeMode.DARK)
        }
        snap("13-home-dark")

        // ---- 2.10 feature screenshots: spending analytics + appearance/personalization ----
        act { viewModel.setThemeMode(ThemeMode.LIGHT) }
        val today = LocalDate.now()
        fun day(offset: Long): String = today.minusDays(offset).toString() + " 12:00:00"
        ykt.tradesValue = listOf(
            YktTrade("T-1", "食堂消费", -1200, day(0), isRecharge = 0, payWay = 2, devName = "一食堂 3 号窗"),
            YktTrade("T-2", "一卡通充值", 10000, day(1), isRecharge = 1, payWay = 4),
            YktTrade("T-3", "直饮水", -250, day(1), isRecharge = 0, payWay = 2, devName = "教学楼"),
            YktTrade("T-4", "超市购物", -680, day(3), isRecharge = 0, payWay = 2, devName = "校园超市"),
            YktTrade("T-5", "食堂消费", -1580, day(5), isRecharge = 0, payWay = 2, devName = "二食堂"),
            YktTrade("T-6", "食堂消费", -1100, day(8), isRecharge = 0, payWay = 2, devName = "一食堂 3 号窗"),
            YktTrade("T-7", "超市购物", -450, day(12), isRecharge = 0, payWay = 2, devName = "校园超市"),
            YktTrade("T-8", "食堂消费", -1320, day(16), isRecharge = 0, payWay = 2, devName = "二食堂"),
            YktTrade("T-9", "食堂消费", -980, day(24), isRecharge = 0, payWay = 2, devName = "一食堂 3 号窗"),
        )
        act {
            viewModel.setMonthlyBudget(300)
            viewModel.openDetail(DetailRoute.SpendingStats)
        }
        settleImages()
        snap("22-spending-stats")
        act {
            composeRule.onNodeWithTag("spendingScroll").performTouchInput { swipeUp() }
        }
        settleImages()
        snap("22b-spending-stats-details")

        val bgPath = createScreenshotBackground()
        act {
            val current = viewModel.uiState.value.appearance
            viewModel.updateAppearance(
                current.copy(
                    glassStyle = GlassStyle.LIQUID_GLASS,
                    globalBgImagePath = bgPath,
                    globalScrimAlpha = 0.32f,
                    globalBgBlurDp = 6f,
                    cardOpacity = 0.72f,
                    glassSpecularStrength = 0.8f,
                    cardCornerRadiusDp = 24,
                    bottomBarGlassEnabled = true,
                    timetable = current.timetable.copy(
                        customBgImagePath = bgPath,
                        inheritGlobalBg = false,
                        bgScrimAlpha = 0.34f,
                        bgBlurDp = 6f,
                        courseCardAlpha = 0.82f,
                        courseCornerRadiusDp = 12,
                        gridCellHeightDp = 58,
                        showWeekend = false,
                        useGlassCourseBlock = true,
                    ),
                ),
            )
            viewModel.openDetail(DetailRoute.Personalization)
        }
        settleImages()
        snap("23-personalization-glass")
        act {
            composeRule.onNodeWithTag("personalizationScroll").performTouchInput { swipeUp() }
        }
        settleImages()
        snap("23b-personalization-controls")
        act {
            composeRule.onNodeWithTag("personalizationScroll").performTouchInput { swipeUp() }
        }
        settleImages()
        snap("23c-personalization-timetable")

        act {
            viewModel.closeDetail()
            viewModel.selectTab(MainTab.HOME)
        }
        settleImages()
        snap("24-home-glass-light")

        act { viewModel.selectTab(MainTab.TIMETABLE) }
        settleImages()
        snap("25-timetable-glass-light")

        act {
            viewModel.setThemeMode(ThemeMode.DARK)
            viewModel.selectTab(MainTab.HOME)
        }
        settleImages()
        snap("26-home-glass-dark")

        act { viewModel.selectTab(MainTab.TIMETABLE) }
        settleImages()
        snap("27-timetable-glass-dark")

        act {
            val current = viewModel.uiState.value.appearance
            viewModel.updateAppearance(
                current.copy(
                    timetable = current.timetable.copy(viewMode = TimetableViewMode.DAY_AGENDA),
                ),
            )
            viewModel.selectXqeDay(1)
        }
        settleImages()
        snap("28-timetable-agenda-dark")
    }

    @Test
    fun captureLibraryFlow() {
        composeRule.setContent { CampusApp(viewModel) }
        act {
            viewModel.submitLibraryLogin("20240001", "vpn-pass", "opac-pass")
        }
        settleImages()
        snap("29-home-library")

        act { viewModel.openDetail(DetailRoute.Library) }
        settleImages()
        snap("30-library-loans")

        act { composeRule.onNodeWithText("借阅历史").performClick() }
        settleImages()
        snap("31-library-history")

        act {
            viewModel.closeDetail()
            library.searchPagesValue = mapOf(
                1 to listOf(
                    com.slu.campus.online.LibraryBookResult(
                        "0121593034",
                        "高等数学（上册·第八版）",
                        "O13 679",
                        "同济大学数学科学学院",
                        "高等教育出版社",
                        "2023",
                    ),
                    com.slu.campus.online.LibraryBookResult(
                        "0121593035",
                        "高等数学同步辅导与习题全解",
                        "O13 680",
                        "张宇 / 王建国",
                        "清华大学出版社",
                        "2022",
                    ),
                ),
                2 to listOf(
                    com.slu.campus.online.LibraryBookResult(
                        "0121593036",
                        "高等数学（下册）",
                        "O13 681",
                        "同济大学数学科学学院",
                        "高等教育出版社",
                        "2023",
                    ),
                ),
                3 to listOf(
                    com.slu.campus.online.LibraryBookResult(
                        "0121593037",
                        "高等数学竞赛教程",
                        "O13 682",
                        "陈仲",
                        "南京大学出版社",
                        "2021",
                    ),
                ),
            )
            viewModel.searchLibraryBooks("高等数学")
            viewModel.openDetail(DetailRoute.LibrarySearch)
        }
        settleImages()
        snap("32-library-search")

        act { viewModel.openDetail(DetailRoute.LibraryBook("0121593034")) }
        settleImages()
        snap("33-library-book-detail")

        act {
            while (viewModel.uiState.value.detail != null) viewModel.closeDetail()
            viewModel.logoutLibrary()
            viewModel.openDetail(DetailRoute.Library)
        }
        settleImages()
        snap("34-library-login-required")

        act { viewModel.openDetail(DetailRoute.LibraryLogin) }
        settleImages()
        snap("35-library-login")

        act {
            library.loginFailure = LibraryFirstLoginRequiredException(
                LibraryFirstLoginChallenge(
                    enToken = "enclient-20261220-1234567890abcdef",
                    aesKey = "1234567890abcdef",
                    passwordLength = 8,
                    strengthLevel = 3,
                ),
            )
            viewModel.submitLibraryLogin("20240001", "AHslxy@12345", "")
        }
        settleImages()
        snap("36-library-first-login")
    }

    @Test
    fun captureV12FeaturesFlow() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val v12Xqe = object : XqeRemote {
            private val base = FakeXqeRemoteForTests().apply {
                schoolsList = listOf(XqeSchool("109591", "安徽三联学院", "ahslxy"))
                termsList = listOf(
                    XqeTerm("20260", "2026-2027学年第一学期", isCurrent = true),
                    XqeTerm("20251", "2025-2026学年第二学期", isCurrent = false),
                )
            }
            override suspend fun schools(): List<XqeSchool> = base.schools()
            override suspend fun login(schoolCode: String, account: String, rawPassword: String): XqeSession =
                base.login(schoolCode, account, rawPassword).copy(
                    schoolName = "安徽三联学院",
                    className = "2024级计算机科学与技术1班",
                )
            override suspend fun terms(session: XqeSession): List<XqeTerm> = base.terms(session)
            override suspend fun periodTimes(session: XqeSession): Map<Int, XqePeriodTime> = base.periodTimes(session)
            override suspend fun weekTimetable(session: XqeSession, termCode: String, week: Int, periods: Map<Int, XqePeriodTime>): XqeWeek =
                base.weekTimetable(session, termCode, week, periods)
            override suspend fun freeRoomBuildings(session: XqeSession): List<XqeClassroomBuilding> = listOf(
                XqeClassroomBuilding("01", "A楼", "1", "主校区"),
                XqeClassroomBuilding("02", "B楼", "1", "主校区"),
                XqeClassroomBuilding("06", "F楼", "1", "主校区"),
                XqeClassroomBuilding("11", "实验实训楼", "1", "主校区"),
            )
            override suspend fun buildingFreeRooms(
                session: XqeSession,
                date: String,
                buildingCode: String,
            ): XqeBuildingFreeRoomsResult = XqeBuildingFreeRoomsResult(
                date = date,
                buildingCode = buildingCode,
                maxPeriods = 12,
                rooms = listOf(
                    XqeClassroomSchedule("A101", 90, "90", "01", "多媒体教室", listOf(
                        XqeSlotStatus.FREE, XqeSlotStatus.FREE, XqeSlotStatus.OCCUPIED, XqeSlotStatus.OCCUPIED,
                        XqeSlotStatus.FREE, XqeSlotStatus.FREE, XqeSlotStatus.FREE, XqeSlotStatus.FREE,
                        XqeSlotStatus.FREE, XqeSlotStatus.FREE, XqeSlotStatus.FREE, XqeSlotStatus.FREE,
                    )),
                    XqeClassroomSchedule("A102", 90, "90", "01", "多媒体教室", listOf(
                        XqeSlotStatus.OCCUPIED, XqeSlotStatus.OCCUPIED, XqeSlotStatus.FREE, XqeSlotStatus.FREE,
                        XqeSlotStatus.OCCUPIED, XqeSlotStatus.OCCUPIED, XqeSlotStatus.FREE, XqeSlotStatus.FREE,
                        XqeSlotStatus.FREE, XqeSlotStatus.FREE, XqeSlotStatus.FREE, XqeSlotStatus.FREE,
                    )),
                    XqeClassroomSchedule("A201", 120, "120", "01", "阶梯教室", listOf(
                        XqeSlotStatus.FREE, XqeSlotStatus.FREE, XqeSlotStatus.FREE, XqeSlotStatus.FREE,
                        XqeSlotStatus.EVENT, XqeSlotStatus.EVENT, XqeSlotStatus.FREE, XqeSlotStatus.FREE,
                        XqeSlotStatus.OCCUPIED, XqeSlotStatus.OCCUPIED, XqeSlotStatus.FREE, XqeSlotStatus.FREE,
                    )),
                    XqeClassroomSchedule("A203", 60, "60", "02", "智慧教室", listOf(
                        XqeSlotStatus.OCCUPIED, XqeSlotStatus.OCCUPIED, XqeSlotStatus.OCCUPIED, XqeSlotStatus.OCCUPIED,
                        XqeSlotStatus.FREE, XqeSlotStatus.FREE, XqeSlotStatus.OCCUPIED, XqeSlotStatus.OCCUPIED,
                        XqeSlotStatus.FREE, XqeSlotStatus.FREE, XqeSlotStatus.FREE, XqeSlotStatus.FREE,
                    )),
                    XqeClassroomSchedule("A305", 72, "72", "01", "多媒体教室", listOf(
                        XqeSlotStatus.FREE, XqeSlotStatus.FREE, XqeSlotStatus.OCCUPIED, XqeSlotStatus.OCCUPIED,
                        XqeSlotStatus.FREE, XqeSlotStatus.FREE, XqeSlotStatus.FREE, XqeSlotStatus.FREE,
                        XqeSlotStatus.FREE, XqeSlotStatus.FREE, XqeSlotStatus.FREE, XqeSlotStatus.FREE,
                    )),
                    XqeClassroomSchedule("A402", 64, "64", "01", "多媒体教室", listOf(
                        XqeSlotStatus.FREE, XqeSlotStatus.FREE, XqeSlotStatus.FREE, XqeSlotStatus.FREE,
                        XqeSlotStatus.FREE, XqeSlotStatus.FREE, XqeSlotStatus.OCCUPIED, XqeSlotStatus.OCCUPIED,
                        XqeSlotStatus.FREE, XqeSlotStatus.FREE, XqeSlotStatus.FREE, XqeSlotStatus.FREE,
                    )),
                ),
            )
            override suspend fun searchCoursesAndTeachers(
                session: XqeSession,
                termCode: String,
                keyword: String,
                page: Int,
            ): List<XqeCourseSearchItem> = listOf(
                XqeCourseSearchItem("081070", "周明", "公共外语（英语）1", "601536", "601536-006", "F408", "周一 1-2节", "计科2401-2402", "82"),
            )
            override suspend fun teacherWeekTimetable(
                session: XqeSession,
                teacherCode: String,
                termCode: String,
                week: Int,
                periods: Map<Int, XqePeriodTime>,
            ): XqeWeek = XqeWeek(
                termCode = termCode,
                week = week,
                firstMonday = LocalDate.now().minusDays((LocalDate.now().dayOfWeek.value - 1).toLong()).minusWeeks((week - 1).toLong()),
                maxWeek = 18,
                days = mapOf(
                    1 to listOf(
                        XqeCourse("t1", 1, "公共外语（英语）1", "周明", "F408", "1-2", 1, 2, "8:15", "9:50", "1-18周", "601536-006", "601536", teacherCode, "44"),
                        XqeCourse("t2", 1, "英语演讲与辩论", "周明", "C102", "3-4", 3, 4, "10:05", "11:45", "1-18周", "601540-001", "601540", teacherCode, "36"),
                    ),
                    3 to listOf(
                        XqeCourse("t3", 3, "公共外语（英语）1", "周明", "G304", "1-2", 1, 2, "8:15", "9:50", "1-18周", "601536-008", "601536", teacherCode, "46"),
                        XqeCourse("t4", 3, "学术英语写作", "周明", "A205", "5-6", 5, 6, "13:35", "15:10", "1-18周", "601552-002", "601552", teacherCode, "40"),
                    ),
                    4 to listOf(
                        XqeCourse("t5", 4, "公共外语（英语）1", "周明", "G304", "5-6", 5, 6, "13:40", "15:15", "1-18周", "601536-009", "601536", teacherCode, "42"),
                    ),
                ),
            )
            override suspend fun gradeTerms(session: XqeSession): List<XqeTerm> = base.terms(session)
            override suspend fun grades(session: XqeSession, termCode: String, flag: XqeGradeFlag): XqeGradeSummary =
                summarizeXqeGrades(
                    termCode = termCode,
                    flag = flag,
                    items = listOf(
                        XqeGradeItem("CS201", "数据结构与算法", "专业必修", 4.0, "94", "4.4", "考试", "", "初修", XqeGradePassStatus.PASSED),
                        XqeGradeItem("MA102", "高等数学 A2", "公共基础", 4.5, "91", "4.1", "考试", "", "初修", XqeGradePassStatus.PASSED),
                        XqeGradeItem("CS205", "操作系统原理", "专业必修", 3.5, "89", "3.9", "考试", "", "初修", XqeGradePassStatus.PASSED),
                        XqeGradeItem("EN104", "大学英语 IV", "公共基础", 2.0, "92", "4.2", "考查", "", "初修", XqeGradePassStatus.PASSED),
                    ),
                )
        }

        val v12Sc = object : SecondClassroomRemote {
            override suspend fun loginBanner(schoolId: String): String = ""
            override suspend fun searchSchools(name: String): List<SecondClassroomSchool> =
                listOf(SecondClassroomSchool("10959", "安徽三联学院", "三联"))
            override suspend fun login(schoolCode: String, account: String, rawPassword: String): String = "tok-v12"
            override suspend fun myInfo(token: String, current: SecondClassroomSession): SecondClassroomSession =
                current.copy(
                    schoolName = "安徽三联学院",
                    userId = "9001",
                    userName = "林知夏",
                    studentNo = "20240001",
                    collegeName = "计算机工程学院",
                    majorName = "计算机科学与技术",
                    className = "2024级计算机科学与技术1班",
                )
            override suspend fun myInfoMine(token: String, current: SecondClassroomSession): SecondClassroomSession = current
            override suspend fun getUserId(token: String): String = "9001"
            override suspend fun hasMobile(token: String): Boolean = true
            override suspend fun userModules(token: String): SecondClassroomModules = SecondClassroomModules(
                schoolServiceTitle = "校园服务",
                schoolServices = listOf(
                    SecondClassroomModuleEntry(1, "综合测评", "/service/evaluate"),
                    SecondClassroomModuleEntry(2, "奖项申报", "/service/declare"),
                    SecondClassroomModuleEntry(3, "活动广场", "/service/activity"),
                    SecondClassroomModuleEntry(4, "组织广场", "/service/org"),
                ),
            )
            override suspend fun decimal(token: String): String = "{}"
            override suspend fun unreadNoticeCount(token: String): Int = 2
            override suspend fun dynamicUnreadCount(token: String): Int = 0
            override suspend fun banners(token: String): List<SecondClassroomBanner> = emptyList()
            override suspend fun announcements(token: String): List<SecondClassroomAnnouncement> = listOf(
                SecondClassroomAnnouncement("1", "关于2026-2027学年第一学期综合测评申报的通知", "2026-12-18"),
            )
            override suspend fun finalReportPop(token: String): SecondClassroomReportPop = SecondClassroomReportPop()
            override suspend fun waysConvert(token: String): List<SecondClassroomWaysConvert> = emptyList()
            override suspend fun homeActivities(token: String, pageNum: Int, pageSize: Int): SecondClassroomPage<SecondClassroomActivity> =
                SecondClassroomPage(
                    total = 2,
                    pageNum = 1,
                    pageSize = 10,
                    list = listOf(
                        SecondClassroomActivity(601, "冬至校园文化游园会", "文体素质活动", "报名中", "2026-12-21 14:00", "2026-12-21 17:00", "大学生活动中心", 0.25, "学分", "校学生会", enrollCount = 68, peopleLimit = 120, statusCode = 5),
                        SecondClassroomActivity(602, "算法竞赛冬训营专题讲座", "创新创业教育", "报名中", "2026-12-23 18:30", "2026-12-23 20:30", "A201报告厅", 0.30, "学分", "计算机学院科协", enrollCount = 95, peopleLimit = 150, statusCode = 5),
                    ),
                )
            override suspend fun myActivities(token: String, pageNum: Int, pageSize: Int): SecondClassroomPage<SecondClassroomActivity> = SecondClassroomPage()
            override suspend fun achievementDetail(token: String): SecondClassroomAchievementDetail =
                SecondClassroomAchievementDetail(
                    totalValue = 2.625,
                    unit = "学分",
                    tags = listOf(
                        SecondClassroomAchievementTag("思想成长", 0.850, 0.500, unit = "学分"),
                        SecondClassroomAchievementTag("创新创业", 0.925, 0.600, unit = "学分"),
                        SecondClassroomAchievementTag("志愿公益", 0.500, 0.400, unit = "学分"),
                        SecondClassroomAchievementTag("文体素质", 0.350, 0.300, unit = "学分"),
                    ),
                )
            override suspend fun achievementRank(token: String, pageNum: Int, pageSize: Int, level: Int): SecondClassroomPage<SecondClassroomRankItem> =
                SecondClassroomPage(1, 1, 10, listOf(SecondClassroomRankItem(3, "林知夏", "2024级计算机1班", 2.625, "学分")))
            override suspend fun achievementSelfRank(token: String, level: Int): SecondClassroomSelfRank =
                SecondClassroomSelfRank(rank = 3, totalCount = 128, value = 2.625, unit = "学分")
            override suspend fun achievementByClassify(token: String): List<SecondClassroomClassifyScore> = emptyList()
            override suspend fun achievementByTerm(token: String): List<SecondClassroomTermScore> = emptyList()
            override suspend fun rewardsPenalties(token: String, userId: String): List<SecondClassroomRewardPenalty> = emptyList()
            override suspend fun moduleFlags(token: String): SecondClassroomModuleFlags = SecondClassroomModuleFlags()
            override suspend fun myOrganizations(token: String, pageNum: Int, pageSize: Int): SecondClassroomPage<SecondClassroomOrgItem> = SecondClassroomPage()
            override suspend fun myCreatedOrganizations(token: String, pageNum: Int, pageSize: Int): SecondClassroomPage<SecondClassroomOrgItem> = SecondClassroomPage()
            override suspend fun myExaminations(token: String, pageNum: Int, pageSize: Int): SecondClassroomPage<SecondClassroomExamItem> = SecondClassroomPage()
            override suspend fun homeExaminations(token: String, pageNum: Int, pageSize: Int): SecondClassroomPage<SecondClassroomExamItem> = SecondClassroomPage()
            override suspend fun mySiteApplies(token: String, pageNum: Int, pageSize: Int): SecondClassroomPage<SecondClassroomSiteApply> = SecondClassroomPage()
            override suspend fun creditUserDetail(token: String): SecondClassroomCreditSummary = SecondClassroomCreditSummary("98", "信用极好", creditValue = 98.0)
            override suspend fun evaluateProjects(token: String, search: String, classifyId: String, pageNum: Int, pageSize: Int): SecondClassroomPage<EvaluateProjectItem> =
                SecondClassroomPage(1, 1, 10, listOf(EvaluateProjectItem(147, "学科竞赛与创新创业奖项", "创新创业", 128, 4)))
            override suspend fun evaluateRequests(token: String, search: String, classifyId: String, pageNum: Int, pageSize: Int): SecondClassroomPage<EvaluateRequestRecord> =
                SecondClassroomPage(
                    total = 2,
                    pageNum = 1,
                    pageSize = 10,
                    list = listOf(
                        EvaluateRequestRecord(1001L, "蓝桥杯省赛二等奖", "省级二等奖", "创新创业", 0.5, 0.5, "学分", status = 1, startTime = "2026-11-10", endTime = "2026-11-12"),
                        EvaluateRequestRecord(1002L, "校园志愿服务先进个人", "校级荣誉", "志愿公益", 0.3, 0.3, "学分", status = 2, startTime = "2026-10-08", endTime = "2026-10-09"),
                    ),
                )
            override suspend fun evaluateProjectDetail(token: String, projectId: Long): EvaluateProjectDetail =
                EvaluateProjectDetail(
                    id = 147,
                    name = "学科竞赛与创新创业奖项",
                    explains = "请如实填报获奖起止日期、个人总结报告，并上传加盖公章的获奖证书原件照片或 PDF。",
                    optionList = listOf(
                        EvaluateOption(361, "国家级学科竞赛二等奖", 1.0, "学分", "创新创业", applyCount = 12, applyNumber = 50),
                        EvaluateOption(362, "省级学科竞赛一等奖", 0.8, "学分", "创新创业", applyCount = 24, applyNumber = 80),
                        EvaluateOption(363, "省级学科竞赛二等奖", 0.5, "学分", "创新创业", applyCount = 46, applyNumber = 120),
                    ),
                )
            override suspend fun searchRelateActivities(token: String, keyword: String): List<SecondClassroomActivity> = emptyList()
            override suspend fun assumeOssRole(token: String): AliyunStsCredentials = AliyunStsCredentials("ak", "sk", "st")
            override suspend fun uploadAttachmentToOss(sts: AliyunStsCredentials, fileName: String, mimeType: String, bytes: ByteArray, timestampMs: Long): String =
                "https://example.test/$fileName"
            override suspend fun submitEvaluateApply(token: String, payload: EvaluateApplyPayload): EvaluateApplyResult = EvaluateApplyResult(id = 1L)
        }

        var updateAvailable = false
        val v12Updater = object : AppUpdateRemote {
            override suspend fun check(currentVersionName: String, currentVersionCode: Int): AppUpdateInfo = AppUpdateInfo(
                source = UpdateSource.PGYER,
                latestVersionName = if (updateAvailable) "1.2.1" else currentVersionName,
                latestVersionCode = if (updateAvailable) 31 else currentVersionCode,
                pgyerBuildNumber = 4,
                buildKey = "2477691721c35926811709f5b8161095",
                releaseNotes = "1. 新增第二课堂全模块与综测必填红星标注\n2. 新增喜鹊儿实时空教室矩阵与教师课表检索\n3. 优化壁纸模式下课程块与卡片配色对比度\n4. 支持蒲公英优先、GitHub 备用自动在线更新",
                fileSizeText = "18.2 MB",
                publishedAt = "2026-12-21 23:36",
                downloadPageUrl = "https://www.pgyer.com/sluxiaoyuantong",
                directApkUrl = null,
                hasUpdate = updateAvailable,
                fallbackUsed = false,
            )
            override suspend fun downloadApk(url: String, destination: File, onProgress: (Long, Long) -> Unit) = Unit
        }

        val v12Jw = object : XqeJwRemote {
            override suspend fun trainingPlan(session: XqeSession): XqeTrainingPlan = XqeTrainingPlan()
            override suspend fun levelExams(session: XqeSession): List<XqeLevelExamItem> = listOf(
                XqeLevelExamItem("全国大学英语四级（CET-4）", "2026-06", "548", "合格"),
            )
            override suspend fun schoolCalendar(session: XqeSession, termCode: String): XqeSchoolCalendar = XqeSchoolCalendar(termCode = termCode)
            override suspend fun bellSchedule(session: XqeSession): List<XqeJwBellPeriod> = emptyList()
            override suspend fun freeClassrooms(session: XqeSession): List<XqeFreeClassroom> = emptyList()
        }

        val v12Vm = CampusViewModel(
            application = app,
            qzxyRemote = qzxy,
            xqeRemote = v12Xqe,
            store = OnlineStore(app),
            autoSync = false,
            yktRemote = ykt,
            libraryRemote = library,
            secondClassroomRemote = v12Sc,
            xqeJwRemote = v12Jw,
            appUpdateRemote = v12Updater,
        )
        composeRule.setContent { CampusApp(v12Vm) }

        act {
            v12Vm.updateAppearance(v12Vm.uiState.value.appearance.copy(palette = ThemePalette.EMERALD))
            v12Vm.loadXqeSchools()
            v12Vm.selectXqeSchool(XqeSchool("109591", "安徽三联学院", "ahslxy"))
            v12Vm.submitXqeLogin("20240001", "xqe-secret")
            v12Vm.submitSecondClassroomLogin("20240001", "sc-secret")
            v12Vm.submitLibraryLogin("20240001", "vpn-pass", "opac-pass")
            v12Vm.selectTab(MainTab.HOME)
        }
        settleImages()
        snap("43-home-v12")

        // Second Classroom overview
        act { v12Vm.openDetail(DetailRoute.SecondClassroom) }
        settleImages()
        snap("37-second-classroom")

        // Second Classroom Comprehensive Evaluation form (with red required *)
        act {
            v12Vm.openDetail(DetailRoute.SecondClassroomEvaluateDetail(147L))
            v12Vm.loadSecondClassroomEvaluateDetail(147L, force = true)
        }
        settleImages()
        snap("38-second-classroom-evaluate")

        // Timetable -> Real-time Free Classrooms matrix
        act {
            while (v12Vm.uiState.value.detail != null) v12Vm.closeDetail()
            v12Vm.selectTab(MainTab.TIMETABLE)
            v12Vm.loadXqeFreeClassrooms(force = true)
        }
        act { composeRule.onNodeWithText("空教室").performClick() }
        settleImages()
        snap("39-timetable-freerooms")

        // Timetable -> Teacher Timetable (grid view with harmonized pastel blocks)
        act {
            composeRule.onNodeWithText("教师课表").performClick()
            v12Vm.openXqeTeacherTimetable(XqeTeacherRef("081070", "周明", listOf("公共外语（英语）1")), termCode = "20260", week = 5, force = true)
        }
        settleImages()
        snap("40-timetable-teacher")

        // Academic Grades (section 0 = 学业成绩; 培养方案已调整至末页 section 2)
        act {
            v12Vm.openDetail(DetailRoute.XqeAcademic(0))
            v12Vm.loadXqeGrades(force = true)
        }
        settleImages()
        snap("41-academic-grades")

        // Profile + Online Update Dialog
        act {
            while (v12Vm.uiState.value.detail != null) v12Vm.closeDetail()
            v12Vm.selectTab(MainTab.PROFILE)
            updateAvailable = true
            v12Vm.checkForAppUpdate(manual = true)
        }
        settleImages()
        snap("42-app-update-dialog")
    }

    private fun settleImages() {
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(400)
        Thread.sleep(500)
        composeRule.waitForIdle()
    }

    private fun createScreenshotBackground(): String {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dir = File(app.filesDir, "backgrounds").apply { mkdirs() }
        val file = File(dir, "global_screenshot_test.jpg")
        if (!file.exists()) {
            val width = 360
            val height = 640
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val pixels = IntArray(width * height)
            for (y in 0 until height) {
                for (x in 0 until width) {
                    val fx = x.toFloat() / (width - 1)
                    val fy = y.toFloat() / (height - 1)
                    val r = ((0.24f + 0.42f * fx + 0.22f * fy).coerceIn(0f, 1f) * 255).toInt()
                    val g = ((0.36f + 0.22f * (1f - fy) + 0.10f * fx).coerceIn(0f, 1f) * 255).toInt()
                    val b = ((0.74f + 0.18f * (1f - fx) - 0.16f * fy).coerceIn(0f, 1f) * 255).toInt()
                    pixels[y * width + x] = AndroidColor.rgb(r, g, b)
                }
            }
            bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
            FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        }
        return file.absolutePath
    }

    private fun act(block: () -> Unit) {
        block()
        composeRule.waitForIdle()
        composeRule.waitForIdle()
    }

    private fun snap(name: String) {
        // Let queued snackbars expire so they do not cover the captured page.
        composeRule.mainClock.advanceTimeBy(60_000)
        composeRule.waitForIdle()
        val bitmap = composeRule.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(File(screenshotDir, "$name.png")).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
    }
}
