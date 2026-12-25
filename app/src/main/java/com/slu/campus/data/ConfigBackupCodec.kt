package com.slu.campus.data

import com.slu.campus.domain.CourseTimeOverride
import com.slu.campus.domain.DEFAULT_LIBRARY_MONTHLY_GOAL
import com.slu.campus.domain.SluBellSchedule
import com.slu.campus.domain.normalizeLibraryMonthlyGoal
import com.slu.campus.online.QzxyDeviceInfo
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class ConfigImportMode(val label: String, val description: String) {
    OVERWRITE("覆盖导入", "使用备份文件完整替换当前界面外观、提醒与偏好设置"),
    MERGE("增量合并", "保留本机已有外观与提醒，合并补齐设备备注、课表自定义与搜索历史"),
}

/**
 * Pure non-secret local preference backup snapshot.
 *
 * Security invariant: NEVER contains passwords, tokens, cookies, BLE sessions,
 * student IDs, names, cached timetables, grades, or bills.
 */
data class LocalConfigBackup(
    val schemaVersion: Int = ConfigBackupCodec.CURRENT_SCHEMA_VERSION,
    val appVersionName: String = "",
    val exportedAtMs: Long = System.currentTimeMillis(),
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val appearance: AppearanceConfig = AppearanceConfig(),
    val reminders: ReminderSettings = ReminderSettings(),
    val deviceAliases: Map<String, String> = emptyMap(),
    val pinnedDeviceMacs: Set<String> = emptySet(),
    val monthlyBudgetYuan: Int? = null,
    val libraryMonthlyGoal: Int = DEFAULT_LIBRARY_MONTHLY_GOAL,
    val libraryGoalIncludeUnreturned: Boolean = true,
    val librarySearchHistory: List<String> = emptyList(),
    val courseCustomRooms: Map<String, String> = emptyMap(),
    val courseCustomTimes: Map<String, CourseTimeOverride> = emptyMap(),
    /** Anonymized by termCode only (never contains schoolCode or student userId). */
    val courseCustomRoomsByTerm: Map<String, Map<String, String>> = emptyMap(),
    /** Anonymized by termCode only (never contains schoolCode or student userId). */
    val courseCustomTimesByTerm: Map<String, Map<String, CourseTimeOverride>> = emptyMap(),
    val globalBgBase64: String? = null,
    val timetableBgBase64: String? = null,
) {
    val includesWallpapers: Boolean
        get() = !globalBgBase64.isNullOrBlank() || !timetableBgBase64.isNullOrBlank()

    val customCourseOverrideCount: Int
        get() = courseCustomRooms.size +
            courseCustomTimes.size +
            courseCustomRoomsByTerm.values.sumOf { it.size } +
            courseCustomTimesByTerm.values.sumOf { it.size }

    fun formattedExportTime(): String = runCatching {
        if (exportedAtMs <= 0L) "" else EXPORT_TIME_FMT.format(
            Instant.ofEpochMilli(exportedAtMs).atZone(ZoneId.systemDefault()),
        )
    }.getOrDefault("")

    private companion object {
        val EXPORT_TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    }
}

/**
 * Pure JSON encoder/decoder & merger for [LocalConfigBackup].
 * Strips all local file paths so raw device paths are never leaked across devices.
 */
object ConfigBackupCodec {
    const val BACKUP_FORMAT = "slu-campus-config-backup"
    const val CURRENT_SCHEMA_VERSION = 1
    const val MAX_BACKUP_JSON_BYTES = 6 * 1024 * 1024
    const val MAX_WALLPAPER_BASE64_CHARS = 2_400_000
    private const val MAX_DEVICE_ALIAS_LENGTH = 18
    private const val MAX_CUSTOM_ROOM_LENGTH = 36
    private const val MAX_SEARCH_HISTORY = 10

    fun sanitizeForExport(backup: LocalConfigBackup): LocalConfigBackup {
        val cleanAppearance = backup.appearance
            .normalized()
            .copy(
                globalBgImagePath = null,
                timetable = backup.appearance.timetable.normalized().copy(customBgImagePath = null),
            )
        return backup.copy(
            schemaVersion = CURRENT_SCHEMA_VERSION,
            appearance = cleanAppearance,
            reminders = ReminderPlanner.normalize(backup.reminders),
            deviceAliases = normalizeAliases(backup.deviceAliases),
            pinnedDeviceMacs = normalizeMacs(backup.pinnedDeviceMacs),
            monthlyBudgetYuan = backup.monthlyBudgetYuan?.takeIf { it > 0 },
            libraryMonthlyGoal = normalizeLibraryMonthlyGoal(backup.libraryMonthlyGoal),
            librarySearchHistory = normalizeSearchHistory(backup.librarySearchHistory),
            courseCustomRooms = normalizeRooms(backup.courseCustomRooms),
            courseCustomTimes = normalizeTimes(backup.courseCustomTimes),
            courseCustomRoomsByTerm = normalizeScopedRooms(backup.courseCustomRoomsByTerm),
            courseCustomTimesByTerm = normalizeScopedTimes(backup.courseCustomTimesByTerm),
            globalBgBase64 = backup.globalBgBase64?.trim()?.takeIf {
                it.isNotEmpty() && it.length <= MAX_WALLPAPER_BASE64_CHARS
            },
            timetableBgBase64 = backup.timetableBgBase64?.trim()?.takeIf {
                it.isNotEmpty() && it.length <= MAX_WALLPAPER_BASE64_CHARS
            },
        )
    }

    fun encode(backup: LocalConfigBackup): String {
        val clean = sanitizeForExport(backup)
        val appearanceJson = clean.appearance.toJson().apply {
            put("globalBgImagePath", JSONObject.NULL)
            optJSONObject("timetable")?.put("customBgImagePath", JSONObject.NULL)
        }
        val remindersJson = JSONObject()
            .put("classReminderEnabled", clean.reminders.classReminderEnabled)
            .put("classLeadMinutes", clean.reminders.classLeadMinutes)
            .put("classReminderMode", clean.reminders.classReminderMode.name)
            .put("classReminderOffsetsMinutes", JSONArray(clean.reminders.classReminderOffsetsMinutes))
            .put("deviceReminderEnabled", clean.reminders.deviceReminderEnabled)
            .put("lowBalanceReminderEnabled", clean.reminders.lowBalanceReminderEnabled)
            .put("lowBalanceThresholdYuan", clean.reminders.lowBalanceThresholdYuan)
            .put("libraryReminderEnabled", clean.reminders.libraryReminderEnabled)
            .put("libraryLeadDays", clean.reminders.libraryLeadDays)
            .put("backgroundKeepAliveEnabled", clean.reminders.backgroundKeepAliveEnabled)

        val dataJson = JSONObject()
            .put("themeMode", clean.themeMode.name)
            .put("appearance", appearanceJson)
            .put("reminders", remindersJson)
            .put("deviceAliases", encodeStringMap(clean.deviceAliases))
            .put("pinnedDeviceMacs", JSONArray(clean.pinnedDeviceMacs.sorted()))
            .put("monthlyBudgetYuan", clean.monthlyBudgetYuan ?: JSONObject.NULL)
            .put("libraryMonthlyGoal", clean.libraryMonthlyGoal)
            .put("libraryGoalIncludeUnreturned", clean.libraryGoalIncludeUnreturned)
            .put("librarySearchHistory", JSONArray(clean.librarySearchHistory))
            .put("courseCustomRooms", encodeStringMap(clean.courseCustomRooms))
            .put("courseCustomTimes", encodeTimeMap(clean.courseCustomTimes))
            .put("courseCustomRoomsByTerm", encodeNestedRooms(clean.courseCustomRoomsByTerm))
            .put("courseCustomTimesByTerm", encodeNestedTimes(clean.courseCustomTimesByTerm))

        val root = JSONObject()
            .put("format", BACKUP_FORMAT)
            .put("schemaVersion", CURRENT_SCHEMA_VERSION)
            .put("appVersionName", clean.appVersionName)
            .put("exportedAtMs", clean.exportedAtMs)
            .put("includesWallpapers", clean.includesWallpapers)
            .put("data", dataJson)

        if (clean.includesWallpapers) {
            root.put(
                "wallpapers",
                JSONObject()
                    .put("globalBgBase64", clean.globalBgBase64 ?: JSONObject.NULL)
                    .put("timetableBgBase64", clean.timetableBgBase64 ?: JSONObject.NULL),
            )
        }
        return root.toString(2)
    }

    fun decode(rawJson: String): Result<LocalConfigBackup> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("备份文件内容为空"))
        }
        if (trimmed.toByteArray(Charsets.UTF_8).size > MAX_BACKUP_JSON_BYTES) {
            return Result.failure(IllegalArgumentException("备份文件超过 6 MB 大小限制"))
        }
        return runCatching {
            val root = JSONObject(trimmed)
            val format = root.optString("format").trim()
            if (format != BACKUP_FORMAT) {
                throw IllegalArgumentException("不是有效的 SLU 校园通配置备份文件")
            }
            val schemaVersion = root.optInt("schemaVersion", -1)
            if (schemaVersion !in 1..CURRENT_SCHEMA_VERSION) {
                throw IllegalArgumentException("不支持的备份格式版本（v$schemaVersion），请更新应用后再导入")
            }
            val data = root.optJSONObject("data")
                ?: throw IllegalArgumentException("备份文件缺少配置数据段")

            val themeMode = runCatching {
                ThemeMode.valueOf(data.optString("themeMode", ThemeMode.SYSTEM.name))
            }.getOrDefault(ThemeMode.SYSTEM)

            val rawAppearance = data.optJSONObject("appearance")?.let {
                AppearanceConfig.fromJson(it.toString())
            } ?: AppearanceConfig()
            val cleanAppearance = rawAppearance.normalized().copy(
                globalBgImagePath = null,
                timetable = rawAppearance.timetable.normalized().copy(customBgImagePath = null),
            )

            val remObj = data.optJSONObject("reminders")
            val rawOffsets = remObj?.optJSONArray("classReminderOffsetsMinutes")?.let { array ->
                ReminderPlanner.normalizeClassLeadOffsets(
                    buildList { for (index in 0 until array.length()) add(array.optInt(index, -1)) },
                )
            }.orEmpty()
            val rawMode = runCatching {
                ClassReminderMode.valueOf(
                    remObj?.optString("classReminderMode", "").orEmpty()
                        .ifBlank { if (rawOffsets.size > 1) ClassReminderMode.MULTIPLE.name else ClassReminderMode.SINGLE.name },
                )
            }.getOrDefault(ClassReminderMode.SINGLE)
            val reminders = ReminderPlanner.normalize(
                ReminderSettings(
                    classReminderEnabled = remObj?.optBoolean("classReminderEnabled", false) ?: false,
                    classLeadMinutes = remObj?.optInt("classLeadMinutes", 10) ?: 10,
                    classReminderMode = rawMode,
                    classReminderOffsetsMinutes = rawOffsets,
                    deviceReminderEnabled = remObj?.optBoolean("deviceReminderEnabled", true) ?: true,
                    lowBalanceReminderEnabled = remObj?.optBoolean("lowBalanceReminderEnabled", false) ?: false,
                    lowBalanceThresholdYuan = remObj?.optInt("lowBalanceThresholdYuan", 20) ?: 20,
                    libraryReminderEnabled = remObj?.optBoolean("libraryReminderEnabled", true) ?: true,
                    libraryLeadDays = remObj?.optInt("libraryLeadDays", 3) ?: 3,
                    backgroundKeepAliveEnabled = remObj?.optBoolean("backgroundKeepAliveEnabled", true) ?: true,
                ),
            )

            val monthlyBudget = if (!data.has("monthlyBudgetYuan") || data.isNull("monthlyBudgetYuan")) {
                null
            } else {
                data.optInt("monthlyBudgetYuan", 0).takeIf { it > 0 }
            }

            val wallpapersObj = root.optJSONObject("wallpapers")
            val globalBgB64 = wallpapersObj?.takeIf { !it.isNull("globalBgBase64") }
                ?.optString("globalBgBase64")?.trim()
                ?.takeIf { it.isNotEmpty() && it.length <= MAX_WALLPAPER_BASE64_CHARS }
            val timetableBgB64 = wallpapersObj?.takeIf { !it.isNull("timetableBgBase64") }
                ?.optString("timetableBgBase64")?.trim()
                ?.takeIf { it.isNotEmpty() && it.length <= MAX_WALLPAPER_BASE64_CHARS }

            LocalConfigBackup(
                schemaVersion = schemaVersion,
                appVersionName = root.optString("appVersionName").trim(),
                exportedAtMs = root.optLong("exportedAtMs", 0L),
                themeMode = themeMode,
                appearance = cleanAppearance,
                reminders = reminders,
                deviceAliases = decodeAliases(data.optJSONObject("deviceAliases")),
                pinnedDeviceMacs = decodeMacs(data.optJSONArray("pinnedDeviceMacs")),
                monthlyBudgetYuan = monthlyBudget,
                libraryMonthlyGoal = normalizeLibraryMonthlyGoal(
                    data.optInt("libraryMonthlyGoal", DEFAULT_LIBRARY_MONTHLY_GOAL),
                ),
                libraryGoalIncludeUnreturned = data.optBoolean("libraryGoalIncludeUnreturned", true),
                librarySearchHistory = decodeSearchHistory(data.optJSONArray("librarySearchHistory")),
                courseCustomRooms = decodeRooms(data.optJSONObject("courseCustomRooms")),
                courseCustomTimes = decodeTimes(data.optJSONObject("courseCustomTimes")),
                courseCustomRoomsByTerm = decodeNestedRooms(data.optJSONObject("courseCustomRoomsByTerm")),
                courseCustomTimesByTerm = decodeNestedTimes(data.optJSONObject("courseCustomTimesByTerm")),
                globalBgBase64 = globalBgB64,
                timetableBgBase64 = timetableBgB64,
            )
        }
    }

    /**
     * Merges [incoming] into [current] according to [mode].
     * In [ConfigImportMode.MERGE], existing local theme/appearance/reminders/budget stay intact
     * while aliases, pinned devices, search history, and custom schedule overrides are merged.
     */
    fun merge(
        current: LocalConfigBackup,
        incoming: LocalConfigBackup,
        mode: ConfigImportMode,
    ): LocalConfigBackup {
        if (mode == ConfigImportMode.OVERWRITE) {
            return sanitizeForExport(incoming)
        }
        val mergedRoomsByTerm = LinkedHashMap<String, Map<String, String>>()
        current.courseCustomRoomsByTerm.forEach { (term, map) -> mergedRoomsByTerm[term] = map }
        incoming.courseCustomRoomsByTerm.forEach { (term, map) ->
            val existing = mergedRoomsByTerm[term].orEmpty()
            // Keep existing local values on conflict; fill missing entries from backup.
            mergedRoomsByTerm[term] = map + existing
        }

        val mergedTimesByTerm = LinkedHashMap<String, Map<String, CourseTimeOverride>>()
        current.courseCustomTimesByTerm.forEach { (term, map) -> mergedTimesByTerm[term] = map }
        incoming.courseCustomTimesByTerm.forEach { (term, map) ->
            val existing = mergedTimesByTerm[term].orEmpty()
            mergedTimesByTerm[term] = map + existing
        }

        return sanitizeForExport(
            current.copy(
                deviceAliases = incoming.deviceAliases + current.deviceAliases,
                pinnedDeviceMacs = current.pinnedDeviceMacs + incoming.pinnedDeviceMacs,
                monthlyBudgetYuan = current.monthlyBudgetYuan ?: incoming.monthlyBudgetYuan,
                librarySearchHistory = (current.librarySearchHistory + incoming.librarySearchHistory)
                    .distinct()
                    .take(MAX_SEARCH_HISTORY),
                courseCustomRooms = incoming.courseCustomRooms + current.courseCustomRooms,
                courseCustomTimes = incoming.courseCustomTimes + current.courseCustomTimes,
                courseCustomRoomsByTerm = mergedRoomsByTerm,
                courseCustomTimesByTerm = mergedTimesByTerm,
                globalBgBase64 = current.globalBgBase64 ?: incoming.globalBgBase64,
                timetableBgBase64 = current.timetableBgBase64 ?: incoming.timetableBgBase64,
            ),
        )
    }

    private fun normalizeAliases(raw: Map<String, String>): Map<String, String> =
        raw.entries.mapNotNull { (k, v) ->
            val mac = QzxyDeviceInfo.normalizeMac(k)
            val alias = v.trim().take(MAX_DEVICE_ALIAS_LENGTH)
            if (mac.isBlank() || alias.isBlank()) null else mac to alias
        }.toMap()

    private fun normalizeMacs(raw: Set<String>): Set<String> =
        raw.map(QzxyDeviceInfo::normalizeMac).filter { it.isNotBlank() }.toSet()

    private fun normalizeSearchHistory(raw: List<String>): List<String> =
        raw.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(MAX_SEARCH_HISTORY)

    private fun normalizeRooms(raw: Map<String, String>): Map<String, String> =
        raw.entries.mapNotNull { (k, v) ->
            val key = k.trim()
            val room = v.trim().take(MAX_CUSTOM_ROOM_LENGTH)
            if (key.isBlank() || room.isBlank()) null else key to room
        }.toMap()

    private fun normalizeTimes(raw: Map<String, CourseTimeOverride>): Map<String, CourseTimeOverride> =
        raw.entries.mapNotNull { (k, v) ->
            val key = k.trim()
            val parsed = SluBellSchedule.parseTimeOverride(v.startTime, v.endTime)
            if (key.isBlank() || parsed == null) null else key to parsed
        }.toMap()

    private fun normalizeScopedRooms(raw: Map<String, Map<String, String>>): Map<String, Map<String, String>> =
        raw.entries.mapNotNull { (term, rooms) ->
            val cleanTerm = sanitizeTermKey(term)
            val cleanRooms = normalizeRooms(rooms)
            if (cleanTerm.isBlank() || cleanRooms.isEmpty()) null else cleanTerm to cleanRooms
        }.toMap()

    private fun normalizeScopedTimes(
        raw: Map<String, Map<String, CourseTimeOverride>>,
    ): Map<String, Map<String, CourseTimeOverride>> =
        raw.entries.mapNotNull { (term, times) ->
            val cleanTerm = sanitizeTermKey(term)
            val cleanTimes = normalizeTimes(times)
            if (cleanTerm.isBlank() || cleanTimes.isEmpty()) null else cleanTerm to cleanTimes
        }.toMap()

    /** Extract only the trailing termCode segment if a legacy composite key is encountered. */
    internal fun sanitizeTermKey(rawKey: String): String {
        val trimmed = rawKey.trim()
        if (trimmed.isBlank()) return ""
        return trimmed.substringAfterLast('|').trim()
    }

    private fun encodeStringMap(map: Map<String, String>): JSONObject =
        JSONObject().apply { map.forEach { (k, v) -> put(k, v) } }

    private fun encodeTimeMap(map: Map<String, CourseTimeOverride>): JSONObject =
        JSONObject().apply {
            map.forEach { (k, v) ->
                put(k, JSONObject().put("start", v.startTime).put("end", v.endTime))
            }
        }

    private fun encodeNestedRooms(map: Map<String, Map<String, String>>): JSONObject =
        JSONObject().apply { map.forEach { (term, inner) -> put(term, encodeStringMap(inner)) } }

    private fun encodeNestedTimes(map: Map<String, Map<String, CourseTimeOverride>>): JSONObject =
        JSONObject().apply { map.forEach { (term, inner) -> put(term, encodeTimeMap(inner)) } }

    private fun decodeAliases(obj: JSONObject?): Map<String, String> =
        if (obj == null) emptyMap() else normalizeAliases(
            buildMap { obj.keys().forEach { key -> put(key, obj.optString(key)) } },
        )

    private fun decodeMacs(array: JSONArray?): Set<String> =
        if (array == null) emptySet() else normalizeMacs(
            buildSet { for (i in 0 until array.length()) add(array.optString(i)) },
        )

    private fun decodeSearchHistory(array: JSONArray?): List<String> =
        if (array == null) emptyList() else normalizeSearchHistory(
            buildList { for (i in 0 until array.length()) add(array.optString(i)) },
        )

    private fun decodeRooms(obj: JSONObject?): Map<String, String> =
        if (obj == null) emptyMap() else normalizeRooms(
            buildMap { obj.keys().forEach { key -> put(key, obj.optString(key)) } },
        )

    private fun decodeTimes(obj: JSONObject?): Map<String, CourseTimeOverride> =
        if (obj == null) emptyMap() else buildMap {
            obj.keys().forEach { key ->
                val row = obj.optJSONObject(key) ?: return@forEach
                val parsed = SluBellSchedule.parseTimeOverride(row.optString("start"), row.optString("end"))
                if (key.isNotBlank() && parsed != null) put(key.trim(), parsed)
            }
        }

    private fun decodeNestedRooms(obj: JSONObject?): Map<String, Map<String, String>> =
        if (obj == null) emptyMap() else normalizeScopedRooms(
            buildMap {
                obj.keys().forEach { term ->
                    obj.optJSONObject(term)?.let { put(term, decodeRooms(it)) }
                }
            },
        )

    private fun decodeNestedTimes(obj: JSONObject?): Map<String, Map<String, CourseTimeOverride>> =
        if (obj == null) emptyMap() else normalizeScopedTimes(
            buildMap {
                obj.keys().forEach { term ->
                    obj.optJSONObject(term)?.let { put(term, decodeTimes(it)) }
                }
            },
        )
}
