package com.slu.campus

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.slu.campus.data.AppearanceConfig
import com.slu.campus.data.GlassStyle
import com.slu.campus.data.GlassOptics
import com.slu.campus.data.GlassMode
import com.slu.campus.data.ThemeMode
import com.slu.campus.data.ThemePalette
import com.slu.campus.data.TimetableAppearance
import com.slu.campus.data.TimetableViewMode
import com.slu.campus.online.OnlineStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppearanceStoreTest {

    private lateinit var app: Application
    private lateinit var store: OnlineStore

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        listOf("slu_online_prefs", "slu_secure_store", "slu_campus_prefs").forEach { name ->
            app.getSharedPreferences(name, 0).edit().clear().commit()
        }
        store = OnlineStore(app)
    }

    @Test
    fun `fresh installs and missing settings use automatic liquid glass`() {
        val config = AppearanceConfig()
        assertEquals(ThemePalette.COBALT, config.palette)
        assertEquals(GlassStyle.LIQUID_GLASS, config.glassStyle)
        assertEquals(GlassOptics(), config.glass)
        assertEquals(GlassMode.AUTO, config.glass.mode)
        assertEquals(null, config.globalBgImagePath)
        assertEquals(0.28f, config.globalScrimAlpha, 0.0001f)
        assertEquals(0f, config.globalBgBlurDp, 0.0001f)
        assertEquals(1.0f, config.cardOpacity, 0.0001f)
        assertEquals(0.7f, config.glassSpecularStrength, 0.0001f)
        assertEquals(22, config.cardCornerRadiusDp)
        assertTrue(config.bottomBarGlassEnabled)
        assertEquals(TimetableAppearance(), config.timetable)
        assertEquals(TimetableViewMode.WEEK_GRID, config.timetable.viewMode)
        assertEquals(AppearanceConfig(), store.loadAppearance())
        assertEquals(AppearanceConfig(), AppearanceConfig.fromJson(null))
        assertEquals(AppearanceConfig(), AppearanceConfig.fromJson("{not-json"))
        assertEquals(AppearanceConfig(), AppearanceConfig.fromJson("{}"))
    }

    @Test
    fun savedMaterialChoicesSurviveTheNewDefault() {
        val prefs = app.getSharedPreferences("slu_online_prefs", 0)
        for (style in GlassStyle.entries) {
            val legacy = """{"glassStyle":"${style.name}","palette":"IRIS","bottomBarGlassEnabled":false,"cardOpacity":0.76}"""
            prefs.edit().putString("appearance_config_json", legacy).commit()
            val restored = OnlineStore(app).loadAppearance()
            assertEquals(style, restored.glassStyle)
            assertEquals(ThemePalette.IRIS, restored.palette)
            assertFalse(restored.bottomBarGlassEnabled)
            assertEquals(0.76f, restored.cardOpacity, 0.0001f)
            assertEquals(legacy, prefs.getString("appearance_config_json", null))
        }
        val missing = AppearanceConfig.fromJson("""{"palette":"ROSE","glass":{"mode":"LITE"}}""")
        assertEquals(GlassStyle.LIQUID_GLASS, missing.glassStyle)
        assertEquals(ThemePalette.ROSE, missing.palette)
        assertEquals(GlassMode.LITE, missing.glass.mode)
    }

    @Test
    fun `appearance and timetable round trip through plain prefs`() {
        val custom = AppearanceConfig(
            palette = ThemePalette.IRIS,
            glassStyle = GlassStyle.LIQUID_GLASS,
            glass = GlassOptics(GlassMode.DETAIL, 0.6f, 22f, 0.8f, 120f, 0.2f, false),
            globalBgImagePath = "/data/user/0/com.slu.campus/files/backgrounds/global_1.jpg",
            globalScrimAlpha = 0.4f,
            globalBgBlurDp = 12f,
            cardOpacity = 0.72f,
            glassSpecularStrength = 0.55f,
            cardCornerRadiusDp = 24,
            bottomBarGlassEnabled = false,
            timetable = TimetableAppearance(
                viewMode = TimetableViewMode.DAY_AGENDA,
                customBgImagePath = "/data/user/0/com.slu.campus/files/backgrounds/timetable_2.jpg",
                inheritGlobalBg = false,
                bgScrimAlpha = 0.5f,
                bgBlurDp = 8f,
                courseCardAlpha = 0.68f,
                courseCornerRadiusDp = 14,
                gridCellHeightDp = 64,
                showGridLines = false,
                showTeacherOnBlock = true,
                showWeekend = false,
                useGlassCourseBlock = true,
            ),
        )
        store.saveAppearance(custom)
        assertEquals(custom, store.loadAppearance())
        assertEquals(custom, AppearanceConfig.fromJson(custom.toJsonString()))
        val prefs = app.getSharedPreferences("slu_online_prefs", 0)
        assertTrue(prefs.contains("appearance_config_json"))
        // UI appearance never goes through the encrypted credential vault.
        assertFalse(prefs.contains("slu_secure_store"))
    }

    @Test
    fun `out of range values normalize and unknown enum names fall back`() {
        val extreme = AppearanceConfig(
            globalScrimAlpha = 9f,
            globalBgBlurDp = -4f,
            cardOpacity = 0.01f,
            glassSpecularStrength = 3f,
            cardCornerRadiusDp = 99,
            timetable = TimetableAppearance(
                bgScrimAlpha = -2f,
                bgBlurDp = 99f,
                courseCardAlpha = 9f,
                courseCornerRadiusDp = 1,
                gridCellHeightDp = 999,
            ),
        ).normalized()
        assertEquals(0.85f, extreme.globalScrimAlpha, 0.0001f)
        assertEquals(0f, extreme.globalBgBlurDp, 0.0001f)
        assertEquals(0.35f, extreme.cardOpacity, 0.0001f)
        assertEquals(1f, extreme.glassSpecularStrength, 0.0001f)
        assertEquals(28, extreme.cardCornerRadiusDp)
        assertEquals(0f, extreme.timetable.bgScrimAlpha, 0.0001f)
        assertEquals(24f, extreme.timetable.bgBlurDp, 0.0001f)
        assertEquals(1f, extreme.timetable.courseCardAlpha, 0.0001f)
        assertEquals(6, extreme.timetable.courseCornerRadiusDp)
        assertEquals(72, extreme.timetable.gridCellHeightDp)

        val low = AppearanceConfig(
            globalScrimAlpha = -2f,
            globalBgBlurDp = 99f,
            cardOpacity = 5f,
            cardCornerRadiusDp = 1,
            timetable = TimetableAppearance(bgScrimAlpha = 4f, bgBlurDp = -1f, courseCardAlpha = 0.1f),
        ).normalized()
        assertEquals(0f, low.globalScrimAlpha, 0.0001f)
        assertEquals(24f, low.globalBgBlurDp, 0.0001f)
        assertEquals(1f, low.cardOpacity, 0.0001f)
        assertEquals(14, low.cardCornerRadiusDp)
        assertEquals(0.85f, low.timetable.bgScrimAlpha, 0.0001f)
        assertEquals(0f, low.timetable.bgBlurDp, 0.0001f)
        assertEquals(0.45f, low.timetable.courseCardAlpha, 0.0001f)

        val unknown = AppearanceConfig.fromJson(
            """{"palette":"UNKNOWN","glassStyle":"UNKNOWN","timetable":{"viewMode":"UNKNOWN","gridCellHeightDp":60}}""",
        )
        assertEquals(ThemePalette.COBALT, unknown.palette)
        assertEquals(GlassStyle.LIQUID_GLASS, unknown.glassStyle)
        assertEquals(TimetableViewMode.WEEK_GRID, unknown.timetable.viewMode)
        assertEquals(60, unknown.timetable.gridCellHeightDp)

        store.saveAppearance(extreme)
        assertEquals(extreme, store.loadAppearance())
    }

    @Test
    fun `existing theme and reminder prefs stay compatible`() {
        store.saveThemeMode(ThemeMode.DARK)
        // Simulate a legacy install that only had theme/reminder keys.
        app.getSharedPreferences("slu_online_prefs", 0).edit()
            .putBoolean("reminder_device_enabled", false)
            .apply()
        assertEquals(ThemeMode.DARK, store.loadThemeMode())
        assertFalse(store.loadReminderSettings().deviceReminderEnabled)
        assertEquals(AppearanceConfig(), store.loadAppearance())

        store.saveAppearance(AppearanceConfig(palette = ThemePalette.ROSE))
        assertEquals(ThemeMode.DARK, store.loadThemeMode())
        assertFalse(store.loadReminderSettings().deviceReminderEnabled)
        assertEquals(ThemePalette.ROSE, store.loadAppearance().palette)
    }
}
