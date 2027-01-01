package com.slu.campus.data

import com.slu.campus.domain.CourseTimeOverride
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigBackupCodecTest {

    @Test
    fun roundTripPreservesPreferencesAndStripsPathsAndPii() {
        val original = LocalConfigBackup(
            appVersionName = "1.3.0",
            exportedAtMs = 1_797_868_800_000L,
            themeMode = ThemeMode.DARK,
            appearance = AppearanceConfig(
                palette = ThemePalette.EMERALD,
                glassStyle = GlassStyle.LIQUID_GLASS,
                glass = GlassOptics(GlassMode.DETAIL, 0.78f, 18f, 0.21f, 70f, 0.59f, false),
                globalBgImagePath = "/data/user/0/com.slu.campus/files/backgrounds/global_123.jpg",
                globalScrimAlpha = 0.42f,
                globalBgBlurDp = 12f,
                cardOpacity = 0.85f,
                glassSpecularStrength = 0.65f,
                cardCornerRadiusDp = 24,
                bottomBarGlassEnabled = false,
                timetable = TimetableAppearance(
                    viewMode = TimetableViewMode.DAY_AGENDA,
                    customBgImagePath = "/data/user/0/com.slu.campus/files/backgrounds/tt_456.jpg",
                    inheritGlobalBg = false,
                    bgScrimAlpha = 0.35f,
                    bgBlurDp = 6f,
                    courseCardAlpha = 0.88f,
                    courseCornerRadiusDp = 12,
                    gridCellHeightDp = 62,
                    showGridLines = false,
                    showTeacherOnBlock = true,
                    showWeekend = false,
                    useGlassCourseBlock = true,
                ),
            ),
            reminders = ReminderSettings(
                classReminderEnabled = true,
                classLeadMinutes = 15,
                classReminderMode = ClassReminderMode.MULTIPLE,
                classReminderOffsetsMinutes = listOf(60, 15, 5),
                deviceReminderEnabled = false,
                lowBalanceReminderEnabled = true,
                lowBalanceThresholdYuan = 50,
                libraryReminderEnabled = true,
                libraryLeadDays = 5,
            ),
            deviceAliases = mapOf("aa-bb-cc-dd-ee-ff" to "3号楼5楼洗澡"),
            pinnedDeviceMacs = setOf("aa:bb:cc:dd:ee:ff"),
            monthlyBudgetYuan = 1200,
            libraryMonthlyGoal = 15,
            libraryGoalIncludeUnreturned = false,
            librarySearchHistory = listOf("数据结构", "日语语法", "数据结构"),
            courseCustomRooms = mapOf("高等数学|1|1-2" to "A204"),
            courseCustomTimes = mapOf("高等数学|1|1-2" to CourseTimeOverride("08:15", "09:50")),
            courseCustomRoomsByTerm = mapOf("10001|2026000001|2026-2027-1" to mapOf("体育|3|3-4" to "南操场")),
            courseCustomTimesByTerm = mapOf(
                "10001|2026000001|2026-2027-1" to mapOf("体育|3|3-4" to CourseTimeOverride("10:10", "11:40")),
            ),
        )

        val encoded = ConfigBackupCodec.encode(original)
        // Must NEVER leak local file paths or composite school/student scope keys.
        assertFalse(encoded.contains("/data/user/0"))
        assertFalse(encoded.contains("global_123.jpg"))
        assertFalse(encoded.contains("tt_456.jpg"))
        assertFalse(encoded.contains("2026000001"))
        assertFalse(encoded.contains("backgroundKeepAliveEnabled"))

        val root = JSONObject(encoded)
        assertEquals(ConfigBackupCodec.BACKUP_FORMAT, root.getString("format"))
        assertEquals(ConfigBackupCodec.CURRENT_SCHEMA_VERSION, root.getInt("schemaVersion"))
        assertFalse(root.getBoolean("includesWallpapers"))
        assertFalse(root.has("wallpapers"))

        val decoded = ConfigBackupCodec.decode(encoded).getOrThrow()
        assertEquals(ThemeMode.DARK, decoded.themeMode)
        assertEquals(ThemePalette.EMERALD, decoded.appearance.palette)
        assertEquals(GlassStyle.LIQUID_GLASS, decoded.appearance.glassStyle)
        assertEquals(original.appearance.glass, decoded.appearance.glass)
        assertNull(decoded.appearance.globalBgImagePath)
        assertNull(decoded.appearance.timetable.customBgImagePath)
        assertEquals(TimetableViewMode.DAY_AGENDA, decoded.appearance.timetable.viewMode)
        assertTrue(decoded.reminders.classReminderEnabled)
        assertEquals(ClassReminderMode.MULTIPLE, decoded.reminders.classReminderMode)
        assertEquals(listOf(5, 15, 60), decoded.reminders.classLeadOffsetsMinutes)
        assertEquals(5, decoded.reminders.classLeadMinutes)
        assertEquals(50, decoded.reminders.lowBalanceThresholdYuan)
        assertEquals(mapOf("AABBCCDDEEFF" to "3号楼5楼洗澡"), decoded.deviceAliases)
        assertEquals(setOf("AABBCCDDEEFF"), decoded.pinnedDeviceMacs)
        assertEquals(1200, decoded.monthlyBudgetYuan)
        assertEquals(15, decoded.libraryMonthlyGoal)
        assertFalse(decoded.libraryGoalIncludeUnreturned)
        assertEquals(listOf("数据结构", "日语语法"), decoded.librarySearchHistory)
        assertEquals(mapOf("2026-2027-1" to mapOf("体育|3|3-4" to "南操场")), decoded.courseCustomRoomsByTerm)
        assertEquals(
            mapOf("2026-2027-1" to mapOf("体育|3|3-4" to CourseTimeOverride("10:10", "11:40"))),
            decoded.courseCustomTimesByTerm,
        )
    }

    @Test
    fun mergeModeKeepsLocalAppearanceAndCombinesCollections() {
        val current = LocalConfigBackup(
            themeMode = ThemeMode.LIGHT,
            appearance = AppearanceConfig(palette = ThemePalette.ROSE),
            deviceAliases = mapOf("AA:BB:CC:DD:EE:01" to "本机备注"),
            pinnedDeviceMacs = setOf("AA:BB:CC:DD:EE:01"),
            monthlyBudgetYuan = 800,
            librarySearchHistory = listOf("本机搜索"),
            courseCustomRoomsByTerm = mapOf("2026-1" to mapOf("课A" to "A101")),
        )
        val incoming = LocalConfigBackup(
            themeMode = ThemeMode.DARK,
            appearance = AppearanceConfig(palette = ThemePalette.SLATE),
            deviceAliases = mapOf(
                "AA:BB:CC:DD:EE:01" to "旧备注不应覆盖",
                "AA:BB:CC:DD:EE:02" to "新增饮水机",
            ),
            pinnedDeviceMacs = setOf("AA:BB:CC:DD:EE:02"),
            monthlyBudgetYuan = 1500,
            librarySearchHistory = listOf("备份搜索", "本机搜索"),
            courseCustomRoomsByTerm = mapOf(
                "2026-1" to mapOf("课A" to "B202", "课B" to "D303"),
                "2026-2" to mapOf("课C" to "F105"),
            ),
        )

        val merged = ConfigBackupCodec.merge(current, incoming, ConfigImportMode.MERGE)
        assertEquals(ThemeMode.LIGHT, merged.themeMode)
        assertEquals(ThemePalette.ROSE, merged.appearance.palette)
        assertEquals(800, merged.monthlyBudgetYuan)
        assertEquals("本机备注", merged.deviceAliases["AABBCCDDEE01"])
        assertEquals("新增饮水机", merged.deviceAliases["AABBCCDDEE02"])
        assertEquals(setOf("AABBCCDDEE01", "AABBCCDDEE02"), merged.pinnedDeviceMacs)
        assertEquals(listOf("本机搜索", "备份搜索"), merged.librarySearchHistory)
        assertEquals("A101", merged.courseCustomRoomsByTerm["2026-1"]?.get("课A"))
        assertEquals("D303", merged.courseCustomRoomsByTerm["2026-1"]?.get("课B"))
        assertEquals("F105", merged.courseCustomRoomsByTerm["2026-2"]?.get("课C"))

        val overwritten = ConfigBackupCodec.merge(current, incoming, ConfigImportMode.OVERWRITE)
        assertEquals(ThemeMode.DARK, overwritten.themeMode)
        assertEquals(ThemePalette.SLATE, overwritten.appearance.palette)
        assertEquals(1500, overwritten.monthlyBudgetYuan)
        assertEquals("旧备注不应覆盖", overwritten.deviceAliases["AABBCCDDEE01"])
    }

    @Test
    fun decodeRejectsInvalidFormatAndUnsupportedFutureVersion() {
        assertTrue(ConfigBackupCodec.decode("").isFailure)
        assertTrue(ConfigBackupCodec.decode("{not-json").isFailure)
        assertTrue(ConfigBackupCodec.decode("""{"format":"other","schemaVersion":1,"data":{}}""").isFailure)
        assertTrue(
            ConfigBackupCodec.decode(
                """{"format":"slu-campus-config-backup","schemaVersion":99,"data":{}}""",
            ).isFailure,
        )
    }

    @Test
    fun embeddedWallpapersRoundTripWhenPresent() {
        val sampleB64 = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+X2dIAAAAASUVORK5CYII="
        val encoded = ConfigBackupCodec.encode(
            LocalConfigBackup(globalBgBase64 = sampleB64, timetableBgBase64 = null),
        )
        val decoded = ConfigBackupCodec.decode(encoded).getOrThrow()
        assertTrue(decoded.includesWallpapers)
        assertEquals(sampleB64, decoded.globalBgBase64)
        assertNull(decoded.timetableBgBase64)
    }

    @Test
    fun legacyBackupWithoutMultiSlotFieldsDecodesAsSingleCustomLead() {
        val legacy = """
            {
              "format": "slu-campus-config-backup",
              "schemaVersion": 1,
              "data": {
                "reminders": {
                  "classReminderEnabled": true,
                  "classLeadMinutes": 13,
                  "deviceReminderEnabled": true
                }
              }
            }
        """.trimIndent()
        val decoded = ConfigBackupCodec.decode(legacy).getOrThrow()
        assertEquals(ClassReminderMode.SINGLE, decoded.reminders.classReminderMode)
        assertEquals(13, decoded.reminders.classLeadMinutes)
        assertEquals(listOf(13), decoded.reminders.classLeadOffsetsMinutes)
    }
}
