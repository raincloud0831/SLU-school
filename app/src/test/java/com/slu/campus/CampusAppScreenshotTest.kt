package com.slu.campus

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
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
import com.slu.campus.data.TimetableViewMode
import com.slu.campus.online.LifeCategory
import com.slu.campus.online.LibraryFirstLoginChallenge
import com.slu.campus.online.LibraryFirstLoginRequiredException
import com.slu.campus.online.OnlineStore
import com.slu.campus.online.QzxyProject
import com.slu.campus.online.QzxyRechargeOptions
import com.slu.campus.online.QzxyWallet
import com.slu.campus.online.YktTrade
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
