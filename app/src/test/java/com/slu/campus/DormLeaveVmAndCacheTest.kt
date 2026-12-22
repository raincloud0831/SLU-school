package com.slu.campus

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.slu.campus.online.DormApplyPayload
import com.slu.campus.online.DormCampusOption
import com.slu.campus.online.DormCaptchaChallenge
import com.slu.campus.online.DormCaptchaRequiredException
import com.slu.campus.online.DormLeavePageResult
import com.slu.campus.online.DormLeaveRecord
import com.slu.campus.online.DormLeaveRemote
import com.slu.campus.online.DormLeaveType
import com.slu.campus.online.DormOverviewSnapshot
import com.slu.campus.online.DormSession
import com.slu.campus.online.OfflineCacheStore
import com.slu.campus.online.OnlineException
import com.slu.campus.online.OnlineStore
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.DetailRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DormLeaveVmAndCacheTest {

    private lateinit var app: Application
    private lateinit var fakeDorm: FakeDormLeaveRemote

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        app = ApplicationProvider.getApplicationContext()
        listOf("slu_online_prefs", "slu_secure_store", "slu_campus_prefs", OfflineCacheStore.PREFS_NAME).forEach { name ->
            app.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
        fakeDorm = FakeDormLeaveRemote()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun newVm(autoSync: Boolean = false): CampusViewModel = CampusViewModel(
        application = app,
        store = OnlineStore(app),
        autoSync = autoSync,
        dormRemote = fakeDorm,
    )

    @Test
    fun `captcha login flow succeeds, loads overview and writes offline cache`() {
        fakeDorm.requireCaptchaUntilCode = "AB12"
        val vm = newVm()
        vm.openDetail(DetailRoute.DormLogin)

        // First attempt triggers captcha challenge
        vm.submitDormLogin("2026000001", "Pass#1234")
        assertFalse(vm.uiState.value.dorm.isBound)
        assertNotNull(vm.uiState.value.dorm.captcha)
        assertEquals("img-base64", vm.uiState.value.dorm.captcha?.base64Image)

        // Second attempt with captcha code succeeds and navigates to DormLeave
        vm.submitDormLogin("2026000001", "Pass#1234", "AB12")
        val state = vm.uiState.value
        assertTrue(state.dorm.isBound)
        assertEquals(DetailRoute.DormLeave, state.detail)
        assertNull(state.dorm.captcha)
        assertEquals(2, state.dorm.leaveTypes.size)
        assertEquals("三联学院校区", state.dorm.campuses.first().label)
        assertEquals(1, state.dorm.records.size)
        assertFalse(state.dorm.fromCache)

        // Offline cache is populated and restores cleanly in a fresh VM when server is down
        fakeDorm.failOverviewWithNetworkError = true
        val offlineVm = newVm()
        assertTrue(offlineVm.uiState.value.dorm.isBound)
        assertTrue(offlineVm.uiState.value.dorm.fromCache)
        assertEquals(2, offlineVm.uiState.value.dorm.leaveTypes.size)
        assertEquals(1, offlineVm.uiState.value.dorm.records.size)

        offlineVm.loadDormOverview(force = true)
        assertTrue(offlineVm.uiState.value.dorm.fromCache)
        assertNotNull(offlineVm.uiState.value.dorm.error)
    }

    @Test
    fun `submit, cancel, requestPass, auto-relogin and logout work end to end`() {
        val vm = newVm()
        vm.submitDormLogin("2026000001", "Pass#1234")
        assertTrue(vm.uiState.value.dorm.isBound)

        val tomorrow = LocalDate.now().plusDays(1).toString()
        var callbackFired = false
        vm.submitDormLeaveApply(
            typeId = "t-out",
            typeName = "活动外出",
            startDate = tomorrow,
            startTime = "16:10",
            endDate = tomorrow,
            endTime = "20:30",
            campusId = "c-slu",
            campusName = "三联学院校区",
            reason = "校外学科竞赛",
            onSubmitted = { callbackFired = true },
        )
        assertTrue(callbackFired)
        assertEquals(1, fakeDorm.submittedPayloads.size)
        assertEquals("校外学科竞赛", fakeDorm.submittedPayloads.first().leavingReason)

        // Simulate expired cookie -> transparent auto-relogin via stored Keystore password
        fakeDorm.expireNextOverview = true
        val loginCountBefore = fakeDorm.loginCount
        vm.loadDormOverview(force = true)
        assertEquals(loginCountBefore + 1, fakeDorm.loginCount)
        assertFalse(vm.uiState.value.dorm.sessionExpired)

        // Cancel & RequestPass
        vm.cancelDormLeave("rec-1")
        assertEquals(listOf("rec-1"), fakeDorm.cancelledIds)
        vm.requestDormPass("rec-1")
        assertEquals(listOf("rec-1"), fakeDorm.requestedPassIds)

        // Logout clears session, password, and offline cache
        vm.logoutDorm()
        assertFalse(vm.uiState.value.dorm.isBound)
        assertFalse(vm.uiState.value.dorm.hasStoredPassword)
        assertTrue(fakeDorm.sessionCleared)
        assertNull(OfflineCacheStore(app).loadDormLeave("2026000001"))
    }
}

private class FakeDormLeaveRemote : DormLeaveRemote {
    var requireCaptchaUntilCode: String? = null
    var failOverviewWithNetworkError: Boolean = false
    var expireNextOverview: Boolean = false
    var loginCount: Int = 0
    var sessionCleared: Boolean = false
    val submittedPayloads = mutableListOf<DormApplyPayload>()
    val cancelledIds = mutableListOf<String>()
    val requestedPassIds = mutableListOf<String>()

    private val baseSession = DormSession(
        account = "2026000001",
        userId = "2026000001",
        personId = "2026000001",
        personName = "示例同学",
        orgId = "org-1",
        orgPathName = "三联学院/学生/示例学院/示例专业/2026/2026级示例1班",
        campusId = "c-slu",
        campusName = "三联学院校区",
    )

    private val sampleRecord = DormLeaveRecord(
        id = "rec-1",
        flowId = "QJ20261222000001",
        typeId = "t-out",
        typeName = "活动外出",
        beginTime = "2026-12-22 16:10:00",
        finishTime = "2026-12-22 20:30:00",
        leavingReason = "参加讲座",
        campusName = "三联学院校区",
        flowState = 1,
        authorityStatus = 3,
    )

    override suspend fun login(account: String, password: String, verifyCode: String?): DormSession {
        loginCount++
        val expected = requireCaptchaUntilCode
        if (expected != null && verifyCode != expected) {
            throw DormCaptchaRequiredException(
                "请输入图形验证码",
                DormCaptchaChallenge(base64Image = "img-base64", verifyCodeId = "vc-1"),
            )
        }
        return baseSession.copy(account = account)
    }

    override suspend fun fetchCaptcha(account: String): DormCaptchaChallenge =
        DormCaptchaChallenge(base64Image = "img-base64-refreshed", verifyCodeId = "vc-2")

    override suspend fun fetchOverview(sessionHint: DormSession): DormOverviewSnapshot {
        if (expireNextOverview) {
            expireNextOverview = false
            throw OnlineException("会话过期", sessionExpired = true)
        }
        if (failOverviewWithNetworkError) {
            throw OnlineException("无法连接宿舍考勤服务器")
        }
        return DormOverviewSnapshot(
            session = baseSession.copy(account = sessionHint.account),
            leaveTypes = listOf(
                DormLeaveType("t-out", "活动外出", sort = 1),
                DormLeaveType("t-holiday", "节假日离校报备", sort = 2),
            ),
            campuses = listOf(DormCampusOption("c-slu", "三联学院校区")),
            latestRecord = sampleRecord,
            totalCount = 1,
        )
    }

    override suspend fun fetchRecords(pageNo: Int, pageSize: Int, type: String): DormLeavePageResult {
        if (failOverviewWithNetworkError) throw OnlineException("网络断开")
        return DormLeavePageResult(
            records = listOf(sampleRecord),
            total = 1,
            pageNo = pageNo,
            totalPages = 1,
        )
    }

    override suspend fun submitLeaveApply(payload: DormApplyPayload) {
        submittedPayloads += payload
    }

    override suspend fun cancelLeave(recordId: String) {
        cancelledIds += recordId
    }

    override suspend fun requestPass(recordId: String) {
        requestedPassIds += recordId
    }

    override fun clearSession() {
        sessionCleared = true
    }
}
