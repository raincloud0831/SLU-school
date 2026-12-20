package com.slu.campus.online

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.slu.campus.data.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OnlineStoreTest {

    @Test
    fun `encrypted online state round-trips through a fresh store instance`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val store = OnlineStore(app)
        val state = StoredOnlineState(
            qzxySession = QzxySession("code", "uid", "aid", "pid", "13800001111", "张三", "测试大学"),
            qzxyPassword = "qzxy-password",
            qzxyAccountName = "张三",
            qzxyStudentNumber = "2024001",
            qzxySchoolName = "测试大学",
            devices = listOf(
                QzxyDeviceInfo(
                    macAddress = "AABBCCDDEEFF",
                    snCode = "SN-1",
                    deviceName = "热水器-东区-3号楼-512",
                    bigTypeId = 6,
                    devTypeStatus = 7,
                ),
            ),
            selectedDevices = mapOf(LifeCategory.WASHER to "AABBCCDDEEFF"),
            xqeSession = XqeSession("12623", "测试学院", "2024001", "12623_2024001", "STU", "uuid", "token", "测试同学", "md5"),
            xqePassword = "xqe-password",
        )
        store.saveOnlineState(state)
        store.saveThemeMode(ThemeMode.DARK)

        // Raw SharedPreferences must not contain the plaintext password or token.
        val rawSecure = app.getSharedPreferences("slu_secure_store", 0).getString("payload", "").orEmpty()
        assertTrue(rawSecure.isNotBlank())
        assertTrue(!rawSecure.contains("qzxy-password"))
        assertTrue(!rawSecure.contains("token"))

        val reloaded = OnlineStore(app).loadOnlineState()
        assertEquals(state, reloaded)
        assertEquals(ThemeMode.DARK, OnlineStore(app).loadThemeMode())
    }
}
