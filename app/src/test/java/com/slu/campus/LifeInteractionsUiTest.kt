package com.slu.campus

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.slu.campus.data.MainTab
import com.slu.campus.online.LifeCategory
import com.slu.campus.online.OnlineStore
import com.slu.campus.online.QzxyConsumeResult
import com.slu.campus.online.QzxyDownRateResult
import com.slu.campus.ui.CampusApp
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.LifeUsageState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class LifeInteractionsUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var qzxy: FakeQzxyRemoteForTests
    private lateinit var ykt: FakeYktRemoteForTests
    private lateinit var viewModel: CampusViewModel

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        listOf("slu_online_prefs", "slu_secure_store", "slu_campus_prefs", "slu_offline_cache").forEach { name ->
            app.getSharedPreferences(name, 0).edit().clear().commit()
        }
        qzxy = FakeQzxyRemoteForTests()
        ykt = FakeYktRemoteForTests()
        viewModel = CampusViewModel(
            app,
            qzxy,
            FakeXqeRemoteForTests(),
            OnlineStore(app),
            autoSync = false,
            bleClient = FakeBleClientForTests(),
            yktRemote = ykt,
            libraryRemote = FakeLibraryRemoteForTests(),
        )
    }

    @Test
    fun `life header refresh also refreshes campus card balance`() {
        viewModel.submitQzxyLogin("13800001111", "secret")
        viewModel.submitYktLogin("2023123456", "onecard-secret")
        viewModel.selectTab(MainTab.LIFE)
        composeRule.setContent { CampusApp(viewModel) }
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            "sync" !in viewModel.uiState.value.qzxy.loading &&
                "balance" !in viewModel.uiState.value.ykt.loading
        }

        ykt.balanceCalls = 0
        composeRule.onNodeWithContentDescription("刷新校园生活数据（趣智校园与一卡通）").performClick()
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 5_000) { ykt.balanceCalls > 0 }
        assertTrue(ykt.balanceCalls > 0)
    }

    @Test
    fun `ending shower starts immediately without confirmation dialog`() {
        viewModel.submitQzxyLogin("13800001111", "secret")
        qzxy.deviceByMac["AABBCCDDEE01"] = sampleShowerDevice()
        viewModel.submitDeviceCode("AABBCCDDEE01")
        qzxy.usingQueue.add(null)
        composeRule.setContent { CampusApp(viewModel) }
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.uiState.value.qzxy.usage[LifeCategory.SHOWER] == LifeUsageState.Idle
        }

        composeRule.runOnUiThread {
            qzxy.usingQueue.add(null)
            qzxy.downResultQueue.add(
                QzxyDownRateResult(
                    orderNo = "ORDER-UI-1",
                    state = 1,
                    result = 0,
                    preDeductMoneyRaw = 0.0,
                    autoDisConSeconds = 600,
                    deviceSnCode = "SN-SHOWER-001",
                ),
            )
            viewModel.startLifeWater(LifeCategory.SHOWER)
        }
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.uiState.value.qzxy.usage[LifeCategory.SHOWER] is LifeUsageState.Mine
        }

        qzxy.closeOrderCalls = 0
        qzxy.consumeQueue.clear()
        qzxy.usingQueue.clear()
        qzxy.usingQueue.add(null)
        qzxy.consumeQueue.add(QzxyConsumeResult(0.04, "2026-12-25 21:30:00", "ORDER-UI-1"))
        composeRule.onNodeWithText("结束洗澡").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("确认结束").assertDoesNotExist()
        composeRule.waitUntil(timeoutMillis = 5_000) { qzxy.closeOrderCalls == 1 }
        assertEquals(1, qzxy.closeOrderCalls)
        assertTrue(viewModel.uiState.value.qzxy.usage[LifeCategory.SHOWER] == LifeUsageState.Idle)
    }
}
