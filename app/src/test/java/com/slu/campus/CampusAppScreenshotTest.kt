package com.slu.campus

import android.app.Application
import android.content.Intent
import android.os.PowerManager
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assertTouchWidthIsEqualTo
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextReplacement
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
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.slu.campus.data.MainTab
import com.slu.campus.data.AppearanceConfig
import com.slu.campus.data.GlassStyle
import com.slu.campus.data.GlassMode
import com.slu.campus.data.GlassOptics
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
import com.slu.campus.online.XqeCustomExam
import com.slu.campus.online.XqeExamItem
import com.slu.campus.online.XqeExamRound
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
import com.slu.campus.ui.AppearanceTab
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.DetailRoute
import com.slu.campus.ui.ProfileDialog
import com.slu.campus.ui.TimetablePanel
import com.slu.campus.ui.XqeAcademicUiState
import com.slu.campus.ui.screens.XqeAcademicScreen
import com.slu.campus.ui.screens.XqeCourseSheet
import com.slu.campus.ui.searchFeatures
import com.slu.campus.ui.theme.SLUCampusTheme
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
    fun dryerRefreshFailureHidesTheOldTimeWithoutClaimingThatTheMachineIsIdle() {
        val dryer = sampleHairdryerDevice()
        var unavailable = false
        val remote = object : com.slu.campus.online.QzxyRemote by qzxy {
            override suspend fun queryUsing(session: com.slu.campus.online.QzxySession, snCode: String): com.slu.campus.online.QzxyUsingOrder {
                if (unavailable) throw com.slu.campus.online.OnlineException("unavailable")
                return com.slu.campus.online.QzxyUsingOrder(snCode = dryer.snCode, isOwner = false, remainingSeconds = 180)
            }
        }
        val vm = CampusViewModel(ApplicationProvider.getApplicationContext(), qzxyRemote = remote, autoSync = false)
        vm.submitQzxyLogin("13800001111", "sample")
        vm.submitDeviceCode(dryer.macAddress)
        composeRule.setContent { CampusApp(vm) }
        composeRule.onNodeWithText("预计剩余").assertIsDisplayed()
        unavailable = true
        act { vm.refreshHairdryer() }
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
            .idleFor(3, java.util.concurrent.TimeUnit.SECONDS)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("预计剩余").assertDoesNotExist()
        composeRule.onNodeWithText("空闲，可开始吹风").assertDoesNotExist()
        composeRule.onNodeWithText("状态待确认").assertIsDisplayed()
    }

    @Test
    fun dryerTimeVisibleOnBothOverviewCardsAndClearsWhenIdle() {
        viewModel.submitQzxyLogin("13800001111", "sample")
        val dryer = sampleHairdryerDevice()
        viewModel.submitDeviceCode(dryer.macAddress)
        viewModel.selectTab(MainTab.HOME)
        val using = com.slu.campus.online.QzxyUsingOrder(
            snCode = dryer.snCode, isOwner = false, remainingSeconds = 180,
        )
        qzxy.usingQueue.add(using)
        composeRule.setContent { CampusApp(viewModel) }
        val time = hasText("预计剩余", substring = true)
        composeRule.onNodeWithTag("homeScroll").performScrollToNode(time)
        composeRule.onNode(time).assertIsDisplayed()
        preview("dryer-home")
        qzxy.usingQueue.add(using)
        act { viewModel.selectTab(MainTab.LIFE) }
        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(time)
        composeRule.onNode(time).assertIsDisplayed()
        preview("dryer-life")
        act { viewModel.refreshHairdryer() }
        composeRule.onNode(time).assertDoesNotExist()
    }

    @Test
    fun dryerForeignTimeOnlyUsesTheCurrentOrderAndCannotControlIt() {
        viewModel.submitQzxyLogin("13800001111", "sample")
        val dryer = sampleHairdryerDevice()
        viewModel.submitDeviceCode(dryer.macAddress)
        val using = com.slu.campus.online.QzxyUsingOrder(orderNo = "foreign", snCode = dryer.snCode, isOwner = false)
        val recent = java.time.ZonedDateTime.now(java.time.ZoneId.of("Asia/Shanghai")).minusSeconds(30)
        qzxy.usingQueue.add(using)
        qzxy.lastOrderValue = com.slu.campus.online.WasherLastOrder(
            orderKey = "foreign", liquidOrderStatus = 0, modeTimeSeconds = 300,
            consumeDate = recent.format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")),
        )
        composeRule.setContent { CampusApp(viewModel) }
        composeRule.onNodeWithText("预计剩余").assertIsDisplayed()
        composeRule.onNodeWithText("结束吹风").assertDoesNotExist()
        check(viewModel.uiState.value.qzxy.hairdryer.order == null)
        check(qzxy.closeOrderCalls == 0)
        preview("dryer-occupied")
        qzxy.lastOrderValue = qzxy.lastOrderValue?.copy(orderKey = "old")
        qzxy.usingQueue.add(using)
        act { viewModel.refreshHairdryer() }
        composeRule.onNodeWithText("设备未提供剩余时间").assertIsDisplayed()
        composeRule.onNodeWithText("预计剩余").assertDoesNotExist()
        act { viewModel.refreshHairdryer() }
        composeRule.onNodeWithText("设备未提供剩余时间").assertDoesNotExist()
    }

    @Test
    fun washerUnavailableStatusNeverEnablesStartAndRecoversOnRefresh() {
        var failed = true
        val remote = object : com.slu.campus.online.QzxyRemote by qzxy {
            override suspend fun washerStatus(
                session: com.slu.campus.online.QzxySession,
                device: com.slu.campus.online.QzxyDeviceInfo,
            ): com.slu.campus.online.WasherStatus {
                if (failed) throw com.slu.campus.online.OnlineException("unavailable")
                return qzxy.washerStatus(session, device)
            }
        }
        val vm = CampusViewModel(ApplicationProvider.getApplicationContext(), qzxyRemote = remote, autoSync = false)
        vm.submitQzxyLogin("13800001111", "sample")
        vm.submitDeviceCode(sampleWasherDevice().macAddress)
        composeRule.setContent { CampusApp(vm) }
        // The status retry belongs to viewModelScope on Android's main looper.
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
            .idleFor(3, java.util.concurrent.TimeUnit.SECONDS)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("空闲，可开始洗衣").assertDoesNotExist()
        composeRule.onNodeWithText("状态待确认").assertIsDisplayed()
        composeRule.onNodeWithText("洗衣模式").assertDoesNotExist()
        // Advancing a full minute here would start a new automatic status query.
        preview("washer-unknown", settleMs = 500)
        failed = false
        qzxy.lastOrderValue = com.slu.campus.online.WasherLastOrder(liquidOrderStatus = 0, typeName = "快洗")
        act { vm.refreshWasher() }
        composeRule.onNodeWithText("正在被他人使用").assertIsDisplayed()
        composeRule.onNodeWithText("洗衣模式").assertDoesNotExist()
        preview("washer-occupied")
        qzxy.lastOrderValue = null
        act { vm.refreshWasher() }
        composeRule.onNodeWithText("空闲，可开始洗衣").assertIsDisplayed()
        composeRule.onNodeWithText("洗衣模式").assertIsDisplayed()
        composeRule.onNodeWithText("确认启动 · 标准洗 · ¥4.00").assertIsEnabled()
        preview("washer-idle")
    }

    @Test
    fun washerIdleListsModesInlineAndConfirmsSelectionWithoutAnotherStep() {
        viewModel.submitQzxyLogin("13800001111", "sample")
        viewModel.submitDeviceCode(sampleWasherDevice().macAddress)
        composeRule.setContent { CampusApp(viewModel) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("空闲，可开始洗衣").assertIsDisplayed()
        composeRule.onNodeWithText("下一步").assertDoesNotExist()
        // Both modes are already visible; selecting one updates the primary action to that mode.
        composeRule.onNodeWithText("快速洗").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("确认启动 · 快速洗 · ¥2.50").assertIsEnabled().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("启动洗衣机？").assertIsDisplayed()
        composeRule.onNodeWithText("模式：快速洗").assertIsDisplayed()
        composeRule.onNodeWithText("价格：¥2.50 · 约 20 分钟").assertIsDisplayed()
        composeRule.onNodeWithText("取消").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("启动洗衣机？").assertDoesNotExist()
        check(qzxy.startWasherCalls == 0)
    }

    @Test
    fun washerForegroundIdleStateIsRecheckedWithoutLeavingThePage() {
        viewModel.submitQzxyLogin("13800001111", "sample")
        viewModel.submitDeviceCode(sampleWasherDevice().macAddress)
        composeRule.setContent { CampusApp(viewModel) }
        composeRule.onNodeWithText("空闲，可开始洗衣").assertIsDisplayed()
        qzxy.lastOrderValue = com.slu.campus.online.WasherLastOrder(orderKey = "foreign", liquidOrderStatus = 0)
        composeRule.mainClock.advanceTimeBy(65_000)
        composeRule.onNodeWithText("正在被他人使用").assertIsDisplayed()
    }

    @Test
    fun washerHomeStopsRefreshingWhenSearchCoversIt() {
        viewModel.submitQzxyLogin("13800001111", "sample")
        viewModel.submitDeviceCode(sampleWasherDevice().macAddress)
        viewModel.selectTab(MainTab.HOME)
        composeRule.setContent { CampusApp(viewModel) }
        composeRule.waitForIdle()
        fun label() = com.slu.campus.ui.screens.lifeDeviceActivityLabel(viewModel.uiState.value.qzxy, LifeCategory.WASHER)
        check(label() == "空闲")
        qzxy.lastOrderValue = com.slu.campus.online.WasherLastOrder(orderKey = "foreign", liquidOrderStatus = 0)
        composeRule.mainClock.advanceTimeBy(65_000)
        composeRule.waitForIdle()
        check(label() == "他人使用中")
        act { viewModel.openDetail(DetailRoute.FeatureSearch) }
        qzxy.lastOrderValue = null
        composeRule.mainClock.advanceTimeBy(125_000)
        composeRule.waitForIdle()
        check(label() == "他人使用中")
        act { viewModel.closeDetail() }
        check(label() == "空闲")
    }

    @Test
    fun homeCampusShortcutOpensBindingAndDirectory() {
        composeRule.setContent { CampusApp(viewModel) }
        composeRule.onNodeWithText("智慧校园").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        check(viewModel.uiState.value.detail == DetailRoute.DormLogin)
        act { viewModel.closeDetail() }
        composeRule.onNodeWithText("全部功能").performClick()
        composeRule.waitForIdle()
        check(viewModel.uiState.value.detail == DetailRoute.FeatureSearch)
    }

    @Test
    fun homeShortcutsKeepCampusLifeEntryAboveTheFloatingBar() {
        composeRule.setContent { CampusApp(viewModel) }
        composeRule.waitForIdle()
        val shortcuts = listOf("学业成绩", "考试安排", "学生评教", "培养方案", "智慧校园", "空教室", "教师课表", "全部功能")
        val bounds = shortcuts.map { composeRule.onNodeWithText(it).fetchSemanticsNode().boundsInRoot }
        val rows = bounds.chunked(4)
        rows.forEach { row ->
            check(row.all { kotlin.math.abs(it.top - row.first().top) < 1f }) { "Expected four shortcuts on one row: $row" }
            check(row.zipWithNext().all { (left, right) -> right.left >= left.right - 1f }) { "Shortcut tiles overlap: $row" }
        }
        check(rows[1].first().top >= rows[0].first().bottom - 1f) { "Second shortcut row must sit below the first: ${rows[0]} then ${rows[1]}" }
        val header = composeRule.onNodeWithText("校园生活").fetchSemanticsNode().boundsInRoot
        val bar = composeRule.onNodeWithTag("glassNavigation").fetchSemanticsNode().boundsInRoot
        check(header.bottom <= bar.top) { "Campus life header $header is hidden by navigation $bar" }
        val firstLifeCard = composeRule.onNodeWithText("洗澡").fetchSemanticsNode().boundsInRoot
        check(firstLifeCard.top < bar.top) { "Campus life card $firstLifeCard does not peek above navigation $bar" }
    }

    @Test
    @Config(qualifiers = "w320dp-h680dp-xhdpi", fontScale = 1.5f)
    fun homeShortcutsCollapseToTwoColumnsForLargeText() {
        composeRule.setContent { CampusApp(viewModel) }
        composeRule.waitForIdle()
        val shortcuts = listOf("学业成绩", "考试安排", "学生评教", "培养方案", "智慧校园", "空教室", "教师课表", "全部功能")
        val bounds = shortcuts.map { composeRule.onNodeWithText(it).fetchSemanticsNode().boundsInRoot }
        val rows = bounds.chunked(2)
        rows.forEach { row ->
            check(kotlin.math.abs(row[0].top - row[1].top) < 1f) { "Expected two shortcuts on one row: $row" }
            check(row[1].left >= row[0].right - 1f) { "Two-column shortcut tiles overlap: $row" }
        }
        check(rows.zipWithNext().all { (above, below) -> below.first().top >= above.first().bottom - 1f }) {
            "Rows must not overlap: $rows"
        }
        check(rows.map { it.first().left }.distinct().size == 1) { "Both shortcut columns must share a left edge" }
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
        // snap advances the clock by one minute, including the foreground recheck.
        qzxy.washerStatusQueue.add(
            com.slu.campus.online.WasherStatus(isOwner = false, remainingSeconds = 60, orderKey = "other"),
        )
        snap("05b-home-life-status")
        composeRule.onNodeWithText("他人使用中").assertIsDisplayed()
    }

    private fun tapFirstCourse(
        dark: Boolean = false,
        background: String? = null,
        courses: (XqeCourse) -> List<XqeCourse> = { listOf(it) },
    ) {
        val remote = object : XqeRemote by xqe {
            override suspend fun weekTimetable(
                session: XqeSession, termCode: String, week: Int, periods: Map<Int, XqePeriodTime>,
            ): XqeWeek {
                val timetable = xqe.weekTimetable(session, termCode, week, periods)
                val monday = timetable.coursesFor(1)
                val updated = courses(monday.first()) + monday.drop(1)
                return timetable.copy(days = timetable.days + (1 to updated))
            }
        }
        val app = ApplicationProvider.getApplicationContext<Application>()
        viewModel = CampusViewModel(app, qzxy, remote, OnlineStore(app), autoSync = false,
            yktRemote = ykt, libraryRemote = library)
        viewModel.selectXqeSchool(xqe.schoolsList.first())
        viewModel.submitXqeLogin("student", "sample")
        viewModel.setThemeMode(if (dark) ThemeMode.DARK else ThemeMode.LIGHT)
        viewModel.selectTab(MainTab.TIMETABLE)
        composeRule.setContent { CampusApp(viewModel) }
        if (background != null) preview(background)
        val monday = viewModel.uiState.value.xqe.week!!.coursesFor(1).filter { it.startSection == 1 }
        val title = if (monday.size == 1) monday.single().name else "+${monday.size - 1}"
        composeRule.onNodeWithText(title).performClick()
        composeRule.waitForIdle()
    }

    private fun assertCourseSheetBounded(heightDp: Int = 800) {
        val bounds = composeRule.onNodeWithTag("courseSheet", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val height = with(composeRule.density) { heightDp.dp.toPx() }
        val maxHeight = height * 0.75f
        check(bounds.bottom >= height - 1 && bounds.bottom <= height + 1) { "Floating sheet $bounds in $height px" }
        check(bounds.height > 0 && bounds.height <= maxHeight + 1) {
            "Course sheet $bounds exceeds $maxHeight px"
        }
    }

    @Test
    fun courseSheetOpensFromTheWeekGrid() {
        tapFirstCourse(background = "course-timetable")
        preview("course-sheet", dialog = true)
        assertCourseSheetBounded()
        composeRule.onNodeWithText("自定义上课地点与时间").performScrollTo().performClick()
        composeRule.onNodeWithText("上课教室 / 楼栋").assertIsDisplayed()
        preview("course-editor", dialog = true)
        assertCourseSheetBounded()
        composeRule.onNodeWithText("取消").performClick()
        composeRule.onNodeWithContentDescription("关闭课程详情").assertIsDisplayed().performClick()
    }

    @Test
    @Config(qualifiers = "w320dp-h680dp-xhdpi", fontScale = 1.5f)
    fun courseSheetFitsLongWeeksAndTeachingClass() {
        val weeks = "第1、3、5、7、9、11、13、15周（单周），第16、17、18周"
        val group = "软件工程2026级1班、2班及人工智能2026级创新实验班"
        tapFirstCourse(dark = true, background = "course-timetable-narrow") {
            listOf(it.copy(name = "计算机网络原理与应用课程设计（双语教学）", weeksText = weeks,
                teacher = "李明、王伟、赵晓华", teachingClass = group, courseCode = "CS-NET-2026-102"))
        }
        preview("course-narrow", dialog = true)
        assertCourseSheetBounded(680)
        assertTextFits("08:15–09:50", maxLines = 1)
        val before = composeRule.onNodeWithTag("courseSheet").fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("courseBody").performTouchInput { swipeUp() }
        check(composeRule.onNodeWithTag("courseSheet").fetchSemanticsNode().boundsInRoot == before)
        composeRule.onNodeWithText(weeks).performScrollTo()
        assertTextFits(weeks)
        composeRule.onNodeWithText(group).performScrollTo()
        assertTextFits(group)
        assertCourseSheetBounded(680)
        composeRule.onNodeWithContentDescription("关闭课程详情").assertIsDisplayed()
    }

    @Test
    fun courseSheetEditsValidatesAndResetsInPlace() {
        tapFirstCourse()
        composeRule.onNodeWithText("自定义上课地点与时间").performScrollTo().performClick()
        composeRule.onNodeWithTag("courseRoom").performTextReplacement("A301")
        composeRule.onNodeWithTag("courseStart").performScrollTo().performTextReplacement("09:50")
        composeRule.onNodeWithText("保存").assertIsNotEnabled()
        composeRule.onNodeWithTag("courseEnd").performScrollTo().performTextReplacement("09:30")
        composeRule.onNodeWithText("下课时间需要晚于上课时间").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("保存").assertIsNotEnabled()
        composeRule.onNodeWithTag("courseEnd").performScrollTo().performTextReplacement("10:50")
        composeRule.onNodeWithText("保存").assertIsDisplayed().assertIsEnabled().performClick()
        assertCourseSheetBounded()
        composeRule.onNodeWithText("09:50–10:50").assertIsDisplayed()
        composeRule.onNodeWithText("A301（手动）").assertIsDisplayed()
        composeRule.onNodeWithText("自定义上课地点与时间").performScrollTo().performClick()
        composeRule.onNodeWithText("恢复默认").performScrollTo().performClick()
        composeRule.onNodeWithText("08:15–09:50").assertIsDisplayed()
        check(viewModel.uiState.value.xqe.courseCustomRooms.isEmpty())
        check(viewModel.uiState.value.xqe.courseCustomTimes.isEmpty())
    }

    @Test
    fun courseSheetConflictsOpenSelectedCourse() {
        tapFirstCourse { listOf(it, it.copy(id = "other", name = "第二门课", courseCode = "OTHER-2026")) }
        composeRule.onNodeWithText("该时段有多门课程").assertIsDisplayed()
        assertCourseSheetBounded()
        preview("course-conflict", dialog = true)
        composeRule.onNode(hasText("第二门课") and hasAnyAncestor(isDialog())).performClick()
        composeRule.onNodeWithText("OTHER-2026").assertIsDisplayed()
        assertCourseSheetBounded()
        composeRule.onNodeWithText("查看教师课表").performScrollTo().performClick()
        composeRule.waitForIdle()
        check(viewModel.uiState.value.timetablePanel == TimetablePanel.TEACHERS)
    }

    @Test
    @Config(qualifiers = "w720dp-h320dp-land-xhdpi")
    fun courseSheetLandscapeCanScrollToActions() {
        tapFirstCourse()
        assertCourseSheetBounded(320)
        composeRule.onNodeWithText("自定义上课地点与时间").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("关闭课程详情").assertIsDisplayed()
        assertCourseSheetBounded(320)
    }

    @Test
    fun courseSheetOpacityReachesTheHeaderAndGutters() {
        tapFirstCourse()
        val config = viewModel.uiState.value.appearance
        fun capture(opacity: Float): Bitmap {
            act { viewModel.updateAppearance(config.copy(cardOpacity = opacity,
                timetable = config.timetable.copy(bgBlurDp = 0f, bgScrimAlpha = 0f))) }
            return composeRule.onNodeWithTag("courseSheet").captureToImage().asAndroidBitmap()
        }
        val thin = capture(0.35f)
        val thick = capture(1f)
        check(thin.getPixel(thin.width / 2, 70) != thick.getPixel(thick.width / 2, 70)) {
            "Glass setting did not reach the header"
        }
        check(thin.getPixel(12, thin.height / 2) != thick.getPixel(12, thick.height / 2)) {
            "Opaque sheet behind transparent cards"
        }
    }

    @Test
    fun courseSheetCardsFollowAppearanceChanges() {
        tapFirstCourse()
        val original = viewModel.uiState.value.appearance
        val cards = listOf("courseSummary", "courseActions").map {
            composeRule.onNodeWithTag(it, useUnmergedTree = true)
        }
        fun capture() = cards.map { it.captureToImage().asAndroidBitmap() }
        val glass = capture()
        act { viewModel.updateAppearance(original.copy(glassStyle = GlassStyle.SOLID)) }
        val solid = capture()
        preview("course-solid", dialog = true)
        act { viewModel.updateAppearance(original.copy(glassStyle = GlassStyle.FROSTED, cardOpacity = 0.55f)) }
        val frosted = capture()
        preview("course-frosted", dialog = true)
        for (index in cards.indices) {
            check(!glass[index].sameAs(solid[index])) { "Course card $index ignored solid mode" }
            check(!solid[index].sameAs(frosted[index])) { "Course card $index ignored frosted mode" }
        }
        assertCourseSheetBounded()
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-xhdpi", fontScale = 2f)
    fun courseSheetLargestFontKeepsActionsReachable() {
        tapFirstCourse()
        preview("course-large", dialog = true)
        assertCourseSheetBounded(640)
        assertTextFits("08:15–09:50", maxLines = 1)
        composeRule.onNodeWithText("自定义上课地点与时间").performScrollTo().performClick()
        assertCourseSheetBounded(640)
        preview("course-editor-large", dialog = true)
        composeRule.onNodeWithTag("courseEnd").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("取消").assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription("关闭课程详情").assertIsDisplayed()
    }

    @Test
    fun courseSheetTeacherViewUsesReadOnlyDetails() {
        val course = sampleWeek("20261", 1, xqe.periodTimes, LocalDate.now()).coursesFor(1).first()
            .copy(studentCount = "48")
        var dismissed = false
        composeRule.setContent {
            SLUCampusTheme(darkTheme = false) {
                XqeCourseSheet(course = course, teacherCode = "T12345", onDismiss = { dismissed = true })
            }
        }
        assertCourseSheetBounded()
        composeRule.onNodeWithText("T12345").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("48 人").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("自定义上课地点与时间").assertDoesNotExist()
        composeRule.onNodeWithText("查看教师课表").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("关闭课程详情").performClick()
        check(dismissed)
    }

    private fun showExamSchedule(
        dark: Boolean = false,
        customize: (XqeAcademicUiState) -> XqeAcademicUiState = { it },
    ) {
        val round = XqeExamRound("20261", "2026-2027 学年第一学期", "01", "期末考试")
        val academic = XqeAcademicUiState(
            examRounds = listOf(round, round.copy(roundCode = "02", roundName = "补考")),
            selectedExamRound = round,
            examsLoaded = true,
            customExams = listOf(
                XqeCustomExam("local", "计算机网络原理与应用课程设计", "2026-12-30 09:00–11:00", "实验楼 A 区 302 机房", "18", "机考"),
            ),
            exams = listOf(
                XqeExamItem("高等数学（上）", "2027-01-04 09:00–11:00", "教学楼 2 栋 305", "26", "闭卷"),
                XqeExamItem("马克思主义基本原理与社会实践", "2027-01-06 14:00–16:00", examMode = "开卷"),
            ),
        )
        val base = viewModel.uiState.value
        val state = base.copy(
            xqe = base.xqe.copy(
                session = XqeSession("test", "测试学院", "sample", "student", "STU", "uuid", "fake", "同学"),
                academic = customize(academic),
            ),
        )
        composeRule.setContent {
            SLUCampusTheme(darkTheme = dark) {
                XqeAcademicScreen(initialSection = 1, state = state, viewModel = viewModel)
            }
        }
    }

    private fun assertTextFits(text: String, maxLines: Int = Int.MAX_VALUE) {
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText(text, useUnmergedTree = true)
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        // The paragraph can span the whole parent even when the Text node wraps its content.
        val fits = (0 until layout.lineCount).all { line ->
            !layout.isLineEllipsized(line) && layout.getLineRight(line) - layout.getLineLeft(line) <= layout.size.width + 1
        }
        check(fits && !layout.didOverflowHeight && layout.lineCount <= maxLines &&
            layout.getLineEnd(layout.lineCount - 1) == text.length) {
            "Clipped or over-wrapped label: $text (${layout.lineCount} lines, ${layout.size})"
        }
    }

    @Test
    fun examScheduleShowsBothSourcesAndModeWithoutLocation() {
        showExamSchedule()
        snap("44-exam-schedule")
        assertTextFits("自定义考试", maxLines = 1)
        composeRule.onNodeWithText("考试安排").assertIsSelected()
        composeRule.onNodeWithText("新增").assertIsDisplayed()
        composeRule.onNodeWithText("高等数学（上）").assertIsDisplayed()
        composeRule.onNodeWithText("座位 26").assertIsDisplayed()
        composeRule.onNodeWithText("开卷", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w320dp-h720dp-xhdpi", fontScale = 1.5f)
    fun examScheduleNarrowScreenKeepsActionsReachable() {
        showExamSchedule(dark = true)
        snap("45-exam-narrow")
        for (label in listOf("学业成绩", "考试安排", "学生评教", "培养方案", "自定义考试", "新增")) {
            assertTextFits(label, maxLines = 1)
        }
        assertTextFits("计算机网络原理与应用课程设计", maxLines = 2)
        assertTextFits("仅本机当前账号可见", maxLines = 1)
        for (action in listOf("编辑", "删除")) {
            composeRule.onNodeWithContentDescription("$action 计算机网络原理与应用课程设计")
                .assertIsDisplayed().assertTouchWidthIsEqualTo(48.dp).assertTouchHeightIsEqualTo(48.dp)
        }
        composeRule.onNodeWithText("新增").performClick()
        preview("exam-editor", dialog = true)
        composeRule.onNodeWithText("课程名称 *").assertIsDisplayed()
        composeRule.onNodeWithText("保存").assertIsNotEnabled()
        composeRule.onNodeWithText("考试形式").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("取消").performClick()
        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("开卷"))
        composeRule.onNodeWithText("开卷").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-xhdpi", fontScale = 2f)
    fun examScheduleLargeTextCanReachLocalActionsAndEmptyRound() {
        showExamSchedule { it.copy(exams = emptyList()) }
        preview("exam-large")
        assertTextFits("自定义考试", maxLines = 1)
        composeRule.onNodeWithContentDescription("编辑 计算机网络原理与应用课程设计")
            .performScrollTo().performClick()
        preview("exam-large-editor", dialog = true)
        composeRule.onNodeWithText("编辑自定义考试").assertIsDisplayed()
        composeRule.onNodeWithText("取消").performClick()
        composeRule.onNodeWithContentDescription("删除 计算机网络原理与应用课程设计")
            .performScrollTo().performClick()
        composeRule.onNodeWithText("删除自定义考试").assertIsDisplayed()
        composeRule.onNodeWithText("取消").performClick()
        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("暂无教务排考"))
        composeRule.onNodeWithText("暂无教务排考").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w720dp-h320dp-land-xhdpi")
    fun examScheduleLandscapeEditorScrollsToLastField() {
        showExamSchedule()
        preview("exam-landscape")
        composeRule.onNodeWithText("新增").performClick()
        preview("exam-land-editor", dialog = true)
        composeRule.onNodeWithText("考试形式").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("取消").performClick()
    }

    @Test
    @Config(qualifiers = "w760dp-h1024dp-xhdpi")
    fun examScheduleWideKeepsAllTabsOnOneRow() {
        showExamSchedule()
        preview("exam-wide")
        composeRule.onNodeWithText("考试安排").assertWidthIsAtLeast(160.dp)
        composeRule.onNodeWithText("培养方案").performClick().assertIsSelected()
        composeRule.onNodeWithText("考试安排").performClick().assertIsSelected()
        composeRule.onNodeWithText("新增").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w375dp-h812dp-xhdpi", fontScale = 1.3f)
    fun examScheduleLongTextAndSeatNumberShareNoSpaceWithCourseTitle() {
        val exam = XqeExamItem(
            courseName = "大学计算机基础与网络应用（理论与实践综合考核）",
            timeText = "2027-01-04 09:00–11:00",
            location = "计算机实训中心 2 号楼三层西侧综合实验室",
            seatNumber = "上机考试第 12 考场第 5 组 24 号工位",
            examMode = "上机实践与闭卷笔试",
        )
        showExamSchedule { it.copy(customExams = emptyList(), exams = listOf(exam)) }
        preview("exam-long")
        assertTextFits(exam.courseName, maxLines = 2)
        assertTextFits(exam.location)
        assertTextFits("座位 ${exam.seatNumber}")
        assertTextFits(exam.examMode)
    }

    @Test
    fun liquidGlassNavigationFollowsTheSelectedPageAndTheme() {
        viewModel.submitXqeLogin("student", "sample")
        viewModel.submitQzxyLogin("13800001111", "sample")
        viewModel.selectTab(MainTab.HOME)
        viewModel.setThemeMode(ThemeMode.LIGHT)
        val config = viewModel.uiState.value.appearance
        check(config.glassStyle == GlassStyle.LIQUID_GLASS)
        check(config.globalBgBlurDp == 0f)
        composeRule.setContent { CampusApp(viewModel) }
        composeRule.onNodeWithTag("glassNavigation").assertIsDisplayed()
        settleImages()
        preview("liquid-day")
        act { viewModel.setThemeMode(ThemeMode.DARK) }
        settleImages()
        preview("liquid-night")
        composeRule.onNodeWithText("生活").performClick()
        preview("liquid-life")
        composeRule.onNodeWithText("生活").assertIsSelected()
        val navigation = composeRule.onNodeWithTag("glassNavigation")
        val stable = navigation.captureToImage().asAndroidBitmap()
        composeRule.mainClock.advanceTimeBy(2_000)
        check(stable.sameAs(navigation.captureToImage().asAndroidBitmap())) { "Navigation did not settle" }
        check(viewModel.uiState.value.tab == MainTab.LIFE)
        composeRule.onNode(hasScrollToIndexAction()).performTouchInput { swipeUp() }
        composeRule.waitForIdle()
        val scrolled = navigation.captureToImage().asAndroidBitmap()
        check(!stable.sameAs(scrolled)) {
            "Changing content below the bar had no effect on the glass"
        }
        preview("liquid-life-scrolled")
        act { viewModel.updateAppearance(config.copy(bottomBarGlassEnabled = false)) }
        navigation.assertDoesNotExist()
        composeRule.onNodeWithText("首页").performClick()
        composeRule.onNodeWithText("搜索校园功能").assertIsDisplayed()
    }

    @Test
    fun liquidGlassBottomBarKeepsContentBehindItInLightweightMode() {
        val appearance = viewModel.uiState.value.appearance
        viewModel.updateAppearance(appearance.copy(glass = appearance.glass.copy(mode = GlassMode.LITE)))
        composeRule.setContent { CampusApp(viewModel) }
        composeRule.waitForIdle()
        val bar = composeRule.onNodeWithTag("glassNavigation").fetchSemanticsNode().boundsInRoot
        val content = composeRule.onNode(hasScrollToIndexAction()).fetchSemanticsNode().boundsInRoot
        check(content.bottom > bar.top) { "Page $content should extend behind floating bar $bar" }
        check(content.bottom >= bar.bottom - 1f) { "Floating bar must overlay the page canvas" }
    }

    @Test
    @Config(qualifiers = "w320dp-h680dp-xhdpi", fontScale = 1.5f)
    fun liquidGlassTabLabelsFitAtLargeFontScale() {
        viewModel.updateAppearance(viewModel.uiState.value.appearance.copy(glassStyle = GlassStyle.LIQUID_GLASS))
        composeRule.setContent { CampusApp(viewModel) }
        MainTab.entries.forEach { assertTextFits(it.label, maxLines = 1) }
        preview("liquid-small")
        val inBar = hasAnyAncestor(hasTestTag("glassNavigation"))
        composeRule.onNode(inBar and hasText("课表")).performClick().assertIsSelected()
        composeRule.onNode(inBar and hasText("我的")).performClick().assertIsSelected()
        val end = hasText("SLU 校园通 · 在线版", substring = true)
        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(end)
        val lastItem = composeRule.onNode(end).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val bar = composeRule.onNodeWithTag("glassNavigation").fetchSemanticsNode().boundsInRoot
        check(lastItem.bottom <= bar.top) { "Footer $lastItem hidden by $bar" }
        preview("liquid-profile-end")
    }

    @Test
    fun liquidGlassIsReadyOnFirstLaunchAndAfterReset() {
        val store = OnlineStore(ApplicationProvider.getApplicationContext<Application>())
        viewModel.openDetail(DetailRoute.Personalization(AppearanceTab.GLASS))
        composeRule.setContent { CampusApp(viewModel) }
        composeRule.onNodeWithText("自动").assertIsSelected()
        composeRule.onNodeWithText("玻璃折射度").assertIsDisplayed()
        composeRule.onNodeWithText("启用液态玻璃").assertDoesNotExist()
        composeRule.onNodeWithText("苹果风").assertDoesNotExist()
        settleImages()
        preview("default-glass")

        val custom = AppearanceConfig(
            glassStyle = GlassStyle.FROSTED,
            palette = ThemePalette.ROSE,
            bottomBarGlassEnabled = false,
            glass = GlassOptics(mode = GlassMode.LITE, glare = 0.8f, touchLight = false),
        )
        act { viewModel.updateAppearance(custom) }
        composeRule.onNodeWithText("启用液态玻璃").performScrollTo().performClick()
        check(store.loadAppearance() == custom.copy(glassStyle = GlassStyle.LIQUID_GLASS))
        composeRule.onNodeWithText("轻量").assertIsSelected()
        composeRule.onNodeWithText("重置玻璃参数").performScrollTo().performClick()
        check(store.loadAppearance() == AppearanceConfig(palette = ThemePalette.ROSE))

        act { viewModel.updateAppearance(custom) }
        composeRule.onNodeWithText("主题").performClick()
        composeRule.onNodeWithText("一键恢复默认外观").performScrollTo().performClick()
        composeRule.onNodeWithText("恢复默认").performClick()
        composeRule.onNodeWithText("液态玻璃").assertIsSelected()
        check(store.loadAppearance() == AppearanceConfig())
    }

    @Test
    fun liquidGlassPowerSaverSwitchesLiveWithoutOverwritingPreferences() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val power = requireNotNull(app.getSystemService(PowerManager::class.java))
        val store = OnlineStore(app)
        val config = viewModel.uiState.value.appearance.copy(
            glassStyle = GlassStyle.LIQUID_GLASS,
            glass = GlassOptics(mode = GlassMode.DETAIL),
        )
        viewModel.updateAppearance(config)
        viewModel.openDetail(DetailRoute.Personalization(AppearanceTab.GLASS))
        composeRule.setContent { CampusApp(viewModel) }
        val refraction = composeRule.onNodeWithContentDescription("玻璃折射度")
        fun savePower(enabled: Boolean) {
            org.robolectric.Shadows.shadowOf(power).setIsPowerSaveMode(enabled)
            app.sendBroadcast(Intent(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
            composeRule.waitForIdle()
        }
        refraction.assertIsEnabled()
        savePower(true)
        refraction.assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("色散强度").assertIsNotEnabled()
        check(store.loadAppearance() == config)
        preview("power-saver")
        savePower(false)
        refraction.assertIsEnabled()
        composeRule.onNodeWithContentDescription("色散强度").assertIsEnabled()
        for (width in 4..22) act { viewModel.previewAppearance(config.copy(glass = config.glass.copy(edgeWidthDp = width.toFloat()))) }
        check(store.loadAppearance() == config)
        act { viewModel.closeDetail() }
        check(store.loadAppearance().glass.edgeWidthDp == 22f)
    }

    @Test
    fun liquidGlassPreviewReflectsOpticsAndStaysStillWhenIdle() {
        val settings = viewModel.uiState.value.appearance.copy(
            palette = ThemePalette.IRIS,
            glassStyle = GlassStyle.LIQUID_GLASS,
            glass = GlassOptics(mode = GlassMode.DETAIL, refraction = 1f, glare = 1f, dispersion = 1f),
            cardOpacity = 0.48f,
        )
        viewModel.updateAppearance(settings)
        viewModel.openDetail(DetailRoute.Personalization(AppearanceTab.GLASS))
        composeRule.setContent { CampusApp(viewModel) }
        settleImages()
        val preview = composeRule.onNodeWithTag("appearancePreview")
        fun render(optics: GlassOptics): Bitmap {
            act { viewModel.updateAppearance(settings.copy(glass = optics)) }
            return preview.captureToImage().asAndroidBitmap()
        }
        val optics = settings.glass
        val reference = render(optics)
        composeRule.mainClock.advanceTimeBy(2_000)
        check(reference.sameAs(render(optics))) { "An idle lens changed without input" }
        check(!reference.sameAs(render(optics.copy(refraction = 0f)))) { "Refraction had no effect" }
        check(!reference.sameAs(render(optics.copy(glare = 0f)))) { "Glare had no effect" }
        check(!reference.sameAs(render(optics.copy(lightAngle = 45f)))) { "Light angle had no effect" }
        check(!reference.sameAs(render(optics.copy(dispersion = 0f)))) { "Detail mode did not disperse light" }
        render(optics)
        preview.performTouchInput { down(center) }
        composeRule.waitForIdle()
        val pressed = preview.captureToImage().asAndroidBitmap()
        preview.performTouchInput { up() }
        check(!reference.sameAs(pressed)) { "Touch light had no effect" }
        check(reference.sameAs(render(optics))) { "Highlight remained after release" }
        val light = optics.copy(mode = GlassMode.LITE)
        check(render(light).sameAs(render(light.copy(refraction = 0f, dispersion = 0f)))) {
            "Inactive optics affected the power saving path"
        }
    }

    @Test
    fun liquidGlassSearchAndControlsFollowThemeAndRetainSettings() {
        val store = OnlineStore(ApplicationProvider.getApplicationContext<Application>())
        val config = viewModel.uiState.value.appearance.copy(
            palette = ThemePalette.IRIS,
            glassStyle = GlassStyle.LIQUID_GLASS,
            glass = GlassOptics(mode = GlassMode.DETAIL),
            cardOpacity = 0.6f,
        )
        viewModel.updateAppearance(config)
        viewModel.setThemeMode(ThemeMode.LIGHT)
        viewModel.openDetail(DetailRoute.FeatureSearch)
        composeRule.setContent { CampusApp(viewModel) }
        val input = composeRule.onNodeWithTag("featureQuery")
        input.assertIsDisplayed()
        settleImages()
        snap("48-search-glass")
        input.performTextReplacement("空教示")
        input.performImeAction()
        composeRule.onNodeWithText("你可能想找").assertIsDisplayed()
        composeRule.onNodeWithText("空教室").assertIsDisplayed()
        check(viewModel.uiState.value.detail == DetailRoute.FeatureSearch)
        act { viewModel.setThemeMode(ThemeMode.DARK) }
        settleImages()
        snap("49-search-suggestion")
        // A transparent Scaffold and card still need light text on a dark backdrop.
        for (label in listOf("功能搜索", "空教室")) {
            val layouts = mutableListOf<TextLayoutResult>()
            composeRule.onNodeWithText(label, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            check(layouts.single().layoutInput.style.color.red > 0.65f) { "Unreadable dark text in $label" }
        }
        input.performTextReplacement("眩光")
        composeRule.onNodeWithText("液态玻璃").performClick()
        check(viewModel.uiState.value.detail == DetailRoute.Personalization(AppearanceTab.GLASS))
        composeRule.onNodeWithText("精细").assertIsSelected()
        val refraction = composeRule.onNodeWithContentDescription("玻璃折射度")
        refraction.performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(0.86f) }
        composeRule.waitForIdle()
        check(viewModel.uiState.value.appearance.glass.refraction == 0.86f)
        check(store.loadAppearance().glass.refraction == 0.86f)
        snap("50-glass-controls")
        composeRule.onNodeWithText("轻量").performScrollTo().performClick()
        refraction.assertIsNotEnabled()
        check(store.loadAppearance().glass.mode == GlassMode.LITE)
        composeRule.onNodeWithText("重置玻璃参数").performScrollTo().performClick()
        composeRule.waitForIdle()
        check(store.loadAppearance().glass == GlassOptics())
        check(store.loadAppearance().palette == ThemePalette.IRIS)
        check(store.loadAppearance().glassStyle == GlassStyle.LIQUID_GLASS)
        act { viewModel.openDetail(DetailRoute.FeatureSearch) }
        input.performTextReplacement("我想换个壁纸")
        input.performImeAction()
        composeRule.onNodeWithText("背景").assertIsSelected()
        composeRule.onNodeWithText("选择照片").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w320dp-h680dp-xhdpi", fontScale = 1.5f)
    fun liquidGlassEntryDoesNotChangeThemeUntilEnabled() {
        viewModel.updateAppearance(AppearanceConfig(glassStyle = GlassStyle.SOLID))
        viewModel.openDetail(DetailRoute.Personalization(AppearanceTab.GLASS))
        composeRule.setContent { CampusApp(viewModel) }
        check(viewModel.uiState.value.appearance.glassStyle == GlassStyle.SOLID)
        composeRule.onNodeWithText("启用液态玻璃").performScrollTo().performClick()
        composeRule.onNodeWithText("玻璃折射度").performScrollTo().assertIsDisplayed()
        for (label in listOf("主题", "背景", "玻璃", "自动", "精细", "轻量")) assertTextFits(label, maxLines = 1)
        preview("glass-narrow")
        composeRule.onNodeWithText("背景").performClick()
        composeRule.onNodeWithText("背景遮罩强度").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("主题").performClick()
        composeRule.onNodeWithText("卡片质感").performScrollTo().assertIsDisplayed()
        preview("theme-narrow")
    }

    @Test
    fun featureSearchOpensExamAndClassroomFromHome() {
        viewModel.selectXqeSchool(xqe.schoolsList.first())
        viewModel.submitXqeLogin("student", "sample")
        viewModel.selectTab(MainTab.HOME)
        composeRule.setContent { CampusApp(viewModel) }
        composeRule.onNodeWithText("搜索校园功能").performClick()
        val input = composeRule.onNodeWithTag("featureQuery")
        input.assertIsDisplayed()
        snap("46-feature-search")
        input.performTextReplacement("考试")
        snap("47-feature-results")
        composeRule.onNodeWithText("考试安排").performClick()
        composeRule.onNodeWithText("自定义考试").assertIsDisplayed()
        check(viewModel.uiState.value.detailStack == listOf(DetailRoute.XqeAcademic(1)))
        composeRule.onNodeWithContentDescription("返回").performClick()
        composeRule.onNodeWithText("搜索校园功能").performClick()
        input.performTextReplacement("KJS")
        input.performImeAction()
        composeRule.onNodeWithText("空教室").assertIsSelected()
        check(viewModel.uiState.value.timetablePanel == TimetablePanel.ROOMS)
        composeRule.onNodeWithText("校历").assertDoesNotExist()
        act { viewModel.selectTab(MainTab.HOME) }
        composeRule.onNodeWithText("搜索校园功能").performClick()
        input.performTextReplacement("校历")
        input.performImeAction()
        composeRule.onNodeWithContentDescription("刷新校历").assertIsDisplayed()
        check(viewModel.uiState.value.detail == DetailRoute.SchoolCalendar)
        composeRule.onNodeWithContentDescription("返回").performClick()
        check(viewModel.uiState.value.detail == null)
        act { viewModel.selectTab(MainTab.HOME) }
        composeRule.onNodeWithText("考试安排").performClick()
        composeRule.onNodeWithText("自定义考试").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w320dp-h740dp-xhdpi", fontScale = 1.5f)
    fun featureSearchCanRecoverFromNoMatchAndRoutesUnboundDevicesToLogin() {
        viewModel.setThemeMode(ThemeMode.DARK)
        composeRule.setContent { CampusApp(viewModel) }
        preview("home-narrow")
        act { viewModel.selectTab(MainTab.PROFILE) }
        preview("profile-narrow")
        composeRule.onNodeWithText("功能搜索").performClick()
        val input = composeRule.onNodeWithTag("featureQuery")
        preview("search-narrow")
        assertTextFits("名称或首字母", maxLines = 1)
        input.performTextReplacement("不存在的功能")
        composeRule.onNodeWithText("未找到相关功能").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("清空搜索").performClick()
        composeRule.onNodeWithText("考试安排").assertIsDisplayed()
        input.performTextReplacement("洗衣机")
        composeRule.onNodeWithText("洗衣").performClick()
        check(viewModel.uiState.value.detailStack == listOf(DetailRoute.BindQzxy))
        act { viewModel.closeDetail() }
        composeRule.onNodeWithText("功能搜索").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w320dp-h740dp-xhdpi", fontScale = 1.5f)
    fun featureSearchNarrowHostLabelsFitAndPickupIsReadable() {
        composeRule.setContent { CampusApp(viewModel) }
        for (label in listOf("绑定趣智校园", "绑定喜鹊儿")) assertTextFits(label, maxLines = 1)
        composeRule.onNodeWithTag("homeScroll").performScrollToNode(hasText("（新食堂）"))
        preview("pickup-narrow")
        assertTextFits("老食堂快递", maxLines = 1)
        act { viewModel.selectTab(MainTab.PROFILE) }
        for (label in listOf("已绑定服务", "已绑定设备")) assertTextFits(label, maxLines = 1)
    }

    @Test
    @Config(qualifiers = "w320dp-h660dp-xhdpi", fontScale = 1.5f)
    fun featureSearchKeepsSettingsDialogsUsableAndExternalResultsExplicit() {
        composeRule.setContent { CampusApp(viewModel) }
        composeRule.onNodeWithText("搜索校园功能").performClick()
        val input = composeRule.onNodeWithTag("featureQuery")
        input.performTextReplacement("京东")
        input.performImeAction()
        composeRule.onNodeWithText("快递取件 · 打开外部应用").assertIsDisplayed()
        input.performTextReplacement("检查更新")
        input.performImeAction()
        composeRule.onNodeWithText("在线更新").assertIsDisplayed()
        check(!viewModel.uiState.value.appUpdate.checking)
        input.performTextReplacement("每月借阅目标")
        composeRule.onNodeWithText("借阅目标").performClick()
        preview("goal-narrow", dialog = true)
        composeRule.onNodeWithText("20本").performScrollTo().assertIsDisplayed()
        assertTextFits("20本", maxLines = 1)
        composeRule.onNodeWithText("取消").performClick()
        composeRule.onNodeWithText("功能搜索").performClick()
        input.performTextReplacement("关于")
        composeRule.onNodeWithText("关于与数据说明").performClick()
        preview("about-narrow", dialog = true)
        composeRule.onNodeWithText("知道了").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("账号与绑定").assertIsDisplayed()
        check(viewModel.uiState.value.profileDialog == null)
    }

    @Test
    fun featureSearchResolvesCurrentSessionAndDeviceOnlyOnSelection() {
        val washer = searchFeatures("洗衣机").first()
        fun open(query: String) {
            viewModel.openDetail(DetailRoute.FeatureSearch)
            searchFeatures(query).first().open(viewModel)
        }
        open("考试安排")
        check(viewModel.uiState.value.detail == DetailRoute.BindXiqueer)
        viewModel.closeDetail()
        open("综合测评")
        check(viewModel.uiState.value.detail == DetailRoute.SecondClassroomLogin)
        viewModel.closeDetail()
        open("宿舍报备")
        check(viewModel.uiState.value.detail == DetailRoute.DormLogin)
        viewModel.closeDetail()
        viewModel.submitQzxyLogin("13800001111", "sample")
        washer.open(viewModel)
        check(viewModel.uiState.value.detail == DetailRoute.AddDevice)
        viewModel.submitDeviceCode(sampleWasherDevice().macAddress)
        viewModel.closeDetail()
        washer.open(viewModel)
        check(viewModel.uiState.value.detail == DetailRoute.Washer)
        viewModel.closeDetail()
        open("备份")
        check(viewModel.uiState.value.profileDialog == ProfileDialog.BACKUP)
        check(viewModel.uiState.value.tab == MainTab.PROFILE && viewModel.uiState.value.detail == null)
        viewModel.selectTab(MainTab.HOME)
        check(viewModel.uiState.value.profileDialog == null)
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
            viewModel.openDetail(DetailRoute.Personalization())
        }
        settleImages()
        snap("23-personalization-glass")
        act {
            composeRule.onNodeWithText("玻璃").performClick()
        }
        settleImages()
        snap("23b-personalization-controls")
        act {
            composeRule.onNodeWithText("课表").performClick()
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

    // Only generate extra layout diagnostics on explicit screenshot runs.
    private fun preview(name: String, dialog: Boolean = false, settleMs: Long = 60_000) {
        if (!System.getenv("SLU_SCREENSHOT_DIR").isNullOrBlank()) snap(name, dialog, settleMs)
    }

    private fun snap(name: String, dialog: Boolean = false, settleMs: Long = 60_000) {
        // Let queued snackbars expire so they do not cover the captured page.
        if (!dialog) composeRule.mainClock.advanceTimeBy(settleMs)
        composeRule.waitForIdle()
        val node = if (dialog) composeRule.onNode(isDialog()) else composeRule.onRoot()
        val bitmap = node.captureToImage().asAndroidBitmap()
        FileOutputStream(File(screenshotDir, "$name.png")).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
    }
}
