package com.slu.campus.online

import android.content.Context
import com.slu.campus.data.AppearanceConfig
import com.slu.campus.data.ClassReminderMode
import com.slu.campus.data.ThemeMode
import com.slu.campus.data.ConfigBackupCodec
import com.slu.campus.data.LocalConfigBackup
import com.slu.campus.data.ReminderPlanner
import com.slu.campus.data.ReminderSettings
import com.slu.campus.online.ble.BleStoredSession
import org.json.JSONArray
import org.json.JSONObject

data class StoredOnlineState(
    val qzxySession: QzxySession? = null,
    val qzxyPassword: String? = null,
    val qzxyAccountName: String? = null,
    val qzxyStudentNumber: String? = null,
    val qzxySchoolName: String? = null,
    /** Legacy active-project fields, kept for migration and compatibility. */
    val devices: List<QzxyDeviceInfo> = emptyList(),
    val selectedDevices: Map<LifeCategory, String> = emptyMap(),
    val bleSessions: Map<String, BleStoredSession> = emptyMap(),
    val qzxyProjects: List<QzxyProject> = emptyList(),
    /** Devices / selections / active BLE sessions isolated by projectId. */
    val projectDevices: Map<String, List<QzxyDeviceInfo>> = emptyMap(),
    val projectSelectedDevices: Map<String, Map<LifeCategory, String>> = emptyMap(),
    val projectBleSessions: Map<String, Map<String, BleStoredSession>> = emptyMap(),
    val xqeSession: XqeSession? = null,
    val xqePassword: String? = null,
    /** 校园一卡通（ykt.slu.edu.cn）会话令牌与账号展示信息；一卡通密码从不保存。 */
    val yktSession: YktSession? = null,
    val yktLastAccount: String? = null,
    /** 图书馆 WebVPN 账号与两个密码，只在 Keystore 加密的在线状态中保存。 */
    val libraryAccount: String? = null,
    val libraryWebVpnPassword: String? = null,
    val libraryOpacPassword: String? = null,
    /** 安徽三联学院第二课堂（win.9xueqi.com）令牌与展示信息；仅存加密存储，不存明文密码。 */
    val secondClassroomSession: SecondClassroomSession? = null,
    val secondClassroomLastAccount: String? = null,
    /** 智慧校园（宿舍外出报备 sskq.ahzhuke.cn / 换识别人脸 rlcj.ahzhuke.cn 共用账号）；加密保存在 Keystore。 */
    val dormSession: DormSession? = null,
    val dormPassword: String? = null,
    val dormLastAccount: String? = null,
)

class OnlineStore(context: Context) {

    private val prefs = context.getSharedPreferences("slu_online_prefs", Context.MODE_PRIVATE)
    private val vault = CredentialVault(context)

    fun loadThemeMode(): ThemeMode = runCatching {
        ThemeMode.valueOf(prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.name) ?: ThemeMode.SYSTEM.name)
    }.getOrDefault(ThemeMode.SYSTEM)

    fun saveThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
    }

    fun loadReminderSettings(): ReminderSettings = ReminderPlanner.normalize(
        ReminderSettings(
            classReminderEnabled = prefs.getBoolean(KEY_REMINDER_CLASS_ENABLED, false),
            classLeadMinutes = prefs.getInt(KEY_REMINDER_CLASS_LEAD, 10),
            classReminderMode = runCatching {
                ClassReminderMode.valueOf(
                    prefs.getString(KEY_REMINDER_CLASS_MODE, ClassReminderMode.SINGLE.name)
                        ?: ClassReminderMode.SINGLE.name,
                )
            }.getOrDefault(ClassReminderMode.SINGLE),
            classReminderOffsetsMinutes = runCatching {
                val raw = prefs.getString(KEY_REMINDER_CLASS_OFFSETS, null) ?: return@runCatching emptyList()
                val array = JSONArray(raw)
                val parsed = buildList {
                    for (index in 0 until array.length()) {
                        add(array.optInt(index, -1))
                    }
                }
                ReminderPlanner.normalizeClassLeadOffsets(parsed)
            }.getOrDefault(emptyList()),
            deviceReminderEnabled = prefs.getBoolean(KEY_REMINDER_DEVICE_ENABLED, true),
            lowBalanceReminderEnabled = prefs.getBoolean(KEY_REMINDER_LOW_BALANCE_ENABLED, false),
            lowBalanceThresholdYuan = prefs.getInt(KEY_REMINDER_LOW_BALANCE_THRESHOLD, 20),
            libraryReminderEnabled = prefs.getBoolean(KEY_REMINDER_LIBRARY_ENABLED, true),
            libraryLeadDays = prefs.getInt(KEY_REMINDER_LIBRARY_LEAD_DAYS, 3),
        ),
    )

    fun saveReminderSettings(settings: ReminderSettings) {
        val normalized = ReminderPlanner.normalize(settings)
        prefs.edit()
            .putBoolean(KEY_REMINDER_CLASS_ENABLED, normalized.classReminderEnabled)
            .putInt(KEY_REMINDER_CLASS_LEAD, normalized.classLeadMinutes)
            .putString(KEY_REMINDER_CLASS_MODE, normalized.classReminderMode.name)
            .putString(
                KEY_REMINDER_CLASS_OFFSETS,
                JSONArray(normalized.classReminderOffsetsMinutes).toString(),
            )
            .putBoolean(KEY_REMINDER_DEVICE_ENABLED, normalized.deviceReminderEnabled)
            .putBoolean(KEY_REMINDER_LOW_BALANCE_ENABLED, normalized.lowBalanceReminderEnabled)
            .putInt(KEY_REMINDER_LOW_BALANCE_THRESHOLD, normalized.lowBalanceThresholdYuan)
            .putBoolean(KEY_REMINDER_LIBRARY_ENABLED, normalized.libraryReminderEnabled)
            .putInt(KEY_REMINDER_LIBRARY_LEAD_DAYS, normalized.libraryLeadDays)
            .apply()
    }

    fun loadDeviceAliases(): Map<String, String> = runCatching {
        val raw = prefs.getString(KEY_DEVICE_ALIASES, null) ?: return emptyMap()
        val obj = JSONObject(raw)
        buildMap {
            obj.keys().forEach { key ->
                val mac = QzxyDeviceInfo.normalizeMac(key)
                val alias = obj.optString(key).trim()
                if (mac.isNotBlank() && alias.isNotBlank()) put(mac, alias.take(MAX_DEVICE_ALIAS_LENGTH))
            }
        }
    }.getOrDefault(emptyMap())

    fun saveDeviceAliases(aliases: Map<String, String>) {
        val normalized = aliases.entries.mapNotNull { (key, value) ->
            val mac = QzxyDeviceInfo.normalizeMac(key)
            val alias = value.trim().take(MAX_DEVICE_ALIAS_LENGTH)
            if (mac.isBlank() || alias.isBlank()) null else mac to alias
        }.toMap()
        val editor = prefs.edit()
        if (normalized.isEmpty()) {
            editor.remove(KEY_DEVICE_ALIASES)
        } else {
            editor.putString(
                KEY_DEVICE_ALIASES,
                JSONObject().apply { normalized.forEach { (mac, alias) -> put(mac, alias) } }.toString(),
            )
        }
        editor.apply()
    }

    fun loadPinnedDeviceMacs(): Set<String> = runCatching {
        val raw = prefs.getString(KEY_PINNED_DEVICES, null) ?: return emptySet()
        val array = JSONArray(raw)
        buildSet {
            for (index in 0 until array.length()) {
                val mac = QzxyDeviceInfo.normalizeMac(array.optString(index))
                if (mac.isNotBlank()) add(mac)
            }
        }
    }.getOrDefault(emptySet())

    fun savePinnedDeviceMacs(macs: Set<String>) {
        val normalized = macs.map(QzxyDeviceInfo::normalizeMac).filter { it.isNotBlank() }.distinct()
        val editor = prefs.edit()
        if (normalized.isEmpty()) {
            editor.remove(KEY_PINNED_DEVICES)
        } else {
            editor.putString(KEY_PINNED_DEVICES, JSONArray(normalized).toString())
        }
        editor.apply()
    }

    /** Local monthly spending budget in whole yuan; null means not configured. */
    fun loadMonthlyBudgetYuan(): Int? =
        prefs.getInt(KEY_MONTHLY_BUDGET_YUAN, 0).takeIf { it > 0 }

    fun saveMonthlyBudgetYuan(yuan: Int?) {
        val normalized = yuan?.takeIf { it > 0 }
        val editor = prefs.edit()
        if (normalized == null) editor.remove(KEY_MONTHLY_BUDGET_YUAN)
        else editor.putInt(KEY_MONTHLY_BUDGET_YUAN, normalized)
        editor.apply()
    }

    /** UI-only appearance configuration, stored as plain JSON in slu_online_prefs (never in the vault). */
    fun loadAppearance(): AppearanceConfig = runCatching {
        AppearanceConfig.fromJson(prefs.getString(KEY_APPEARANCE_CONFIG, null))
    }.getOrDefault(AppearanceConfig())

    fun saveAppearance(config: AppearanceConfig) {
        prefs.edit()
            .putString(KEY_APPEARANCE_CONFIG, config.normalized().toJsonString())
            .apply()
    }

    /** User-provided classroom/building overrides keyed by SluBellSchedule.courseRoomKey(). */
    fun loadCourseCustomRooms(): Map<String, String> = runCatching {
        val raw = prefs.getString(KEY_COURSE_CUSTOM_ROOMS, null) ?: return emptyMap()
        val obj = JSONObject(raw)
        buildMap {
            obj.keys().forEach { key ->
                val room = obj.optString(key).trim().take(MAX_CUSTOM_ROOM_LENGTH)
                if (key.isNotBlank() && room.isNotBlank()) put(key, room)
            }
        }
    }.getOrDefault(emptyMap())

    fun saveCourseCustomRooms(rooms: Map<String, String>) {
        val cleaned = rooms.entries.mapNotNull { (k, v) ->
            val key = k.trim()
            val room = v.trim().take(MAX_CUSTOM_ROOM_LENGTH)
            if (key.isBlank() || room.isBlank()) null else key to room
        }.toMap()
        val editor = prefs.edit()
        if (cleaned.isEmpty()) {
            editor.remove(KEY_COURSE_CUSTOM_ROOMS)
        } else {
            editor.putString(
                KEY_COURSE_CUSTOM_ROOMS,
                JSONObject().apply { cleaned.forEach { (k, v) -> put(k, v) } }.toString(),
            )
        }
        editor.apply()
    }

    /** User-provided custom start/end clock times keyed by SluBellSchedule.courseRoomKey(). */
    fun loadCourseCustomTimes(): Map<String, com.slu.campus.domain.CourseTimeOverride> = runCatching {
        val raw = prefs.getString(KEY_COURSE_CUSTOM_TIMES, null) ?: return emptyMap()
        val obj = JSONObject(raw)
        buildMap {
            obj.keys().forEach { key ->
                val row = obj.optJSONObject(key) ?: return@forEach
                val parsed = com.slu.campus.domain.SluBellSchedule.parseTimeOverride(
                    row.optString("start"),
                    row.optString("end"),
                )
                if (key.isNotBlank() && parsed != null) put(key, parsed)
            }
        }
    }.getOrDefault(emptyMap())

    fun saveCourseCustomTimes(times: Map<String, com.slu.campus.domain.CourseTimeOverride>) {
        val cleaned = times.entries.mapNotNull { (k, v) ->
            val key = k.trim()
            val parsed = com.slu.campus.domain.SluBellSchedule.parseTimeOverride(v.startTime, v.endTime)
            if (key.isBlank() || parsed == null) null else key to parsed
        }.toMap()
        val editor = prefs.edit()
        if (cleaned.isEmpty()) {
            editor.remove(KEY_COURSE_CUSTOM_TIMES)
        } else {
            val root = JSONObject()
            cleaned.forEach { (k, v) ->
                root.put(k, JSONObject().put("start", v.startTime).put("end", v.endTime))
            }
            editor.putString(KEY_COURSE_CUSTOM_TIMES, root.toString())
        }
        editor.apply()
    }

    /** Locally customised exam schedule, isolated by Xiqueer school + account. */
    fun loadCustomXqeExams(scopeKey: String): List<XqeCustomExam> = runCatching {
        val cleanScope = scopeKey.trim()
        if (cleanScope.isBlank()) return emptyList()
        val root = JSONObject(prefs.getString(KEY_CUSTOM_XQE_EXAMS_SCOPED, "{}") ?: "{}")
        val array = root.optJSONArray(cleanScope) ?: return emptyList()
        buildList {
            for (index in 0 until array.length()) {
                val row = array.optJSONObject(index) ?: continue
                val id = row.optString("id").trim().take(80)
                val course = row.optString("courseName").trim().take(80)
                if (id.isBlank() || course.isBlank()) continue
                add(
                    XqeCustomExam(
                        id = id,
                        courseName = course,
                        timeText = row.optString("timeText").trim().take(120),
                        location = row.optString("location").trim().take(80),
                        seatNumber = row.optString("seatNumber").trim().take(30),
                        examMode = row.optString("examMode").trim().take(30),
                    ),
                )
            }
        }.distinctBy { it.id }
    }.getOrDefault(emptyList())

    fun saveCustomXqeExams(scopeKey: String, exams: List<XqeCustomExam>) {
        val cleanScope = scopeKey.trim()
        if (cleanScope.isBlank()) return
        val cleaned = exams.mapNotNull { exam ->
            val id = exam.id.trim().take(80)
            val course = exam.courseName.trim().take(80)
            if (id.isBlank() || course.isBlank()) null else XqeCustomExam(
                id = id,
                courseName = course,
                timeText = exam.timeText.trim().take(120),
                location = exam.location.trim().take(80),
                seatNumber = exam.seatNumber.trim().take(30),
                examMode = exam.examMode.trim().take(30),
            )
        }.distinctBy { it.id }
        val root = runCatching {
            JSONObject(prefs.getString(KEY_CUSTOM_XQE_EXAMS_SCOPED, "{}") ?: "{}")
        }.getOrDefault(JSONObject())
        if (cleaned.isEmpty()) {
            root.remove(cleanScope)
        } else {
            val array = JSONArray()
            cleaned.forEach { exam ->
                array.put(
                    JSONObject()
                        .put("id", exam.id)
                        .put("courseName", exam.courseName)
                        .put("timeText", exam.timeText)
                        .put("location", exam.location)
                        .put("seatNumber", exam.seatNumber)
                        .put("examMode", exam.examMode),
                )
            }
            root.put(cleanScope, array)
        }
        val editor = prefs.edit()
        if (root.length() == 0) editor.remove(KEY_CUSTOM_XQE_EXAMS_SCOPED)
        else editor.putString(KEY_CUSTOM_XQE_EXAMS_SCOPED, root.toString())
        editor.apply()
    }

    /** Scoped classroom/building overrides isolated by school + userId + termCode. */
    fun loadScopedCourseCustomRooms(scopeKey: String): Map<String, String> = runCatching {
        val cleanScope = scopeKey.trim()
        if (cleanScope.isBlank()) return emptyMap()
        val raw = prefs.getString(KEY_COURSE_CUSTOM_ROOMS_SCOPED, null) ?: return emptyMap()
        val scopeObj = JSONObject(raw).optJSONObject(cleanScope) ?: return emptyMap()
        buildMap {
            scopeObj.keys().forEach { key ->
                val room = scopeObj.optString(key).trim().take(MAX_CUSTOM_ROOM_LENGTH)
                if (key.isNotBlank() && room.isNotBlank()) put(key, room)
            }
        }
    }.getOrDefault(emptyMap())

    fun saveScopedCourseCustomRooms(scopeKey: String, rooms: Map<String, String>) {
        val cleanScope = scopeKey.trim()
        if (cleanScope.isBlank()) return
        val cleaned = rooms.entries.mapNotNull { (k, v) ->
            val key = k.trim()
            val room = v.trim().take(MAX_CUSTOM_ROOM_LENGTH)
            if (key.isBlank() || room.isBlank()) null else key to room
        }.toMap()
        val root = runCatching {
            JSONObject(prefs.getString(KEY_COURSE_CUSTOM_ROOMS_SCOPED, "{}") ?: "{}")
        }.getOrDefault(JSONObject())
        if (cleaned.isEmpty()) {
            root.remove(cleanScope)
        } else {
            root.put(cleanScope, JSONObject().apply { cleaned.forEach { (k, v) -> put(k, v) } })
        }
        val editor = prefs.edit()
        if (root.length() == 0) editor.remove(KEY_COURSE_CUSTOM_ROOMS_SCOPED)
        else editor.putString(KEY_COURSE_CUSTOM_ROOMS_SCOPED, root.toString())
        editor.apply()
    }

    /** Scoped custom start/end clock times isolated by school + userId + termCode. */
    fun loadScopedCourseCustomTimes(scopeKey: String): Map<String, com.slu.campus.domain.CourseTimeOverride> = runCatching {
        val cleanScope = scopeKey.trim()
        if (cleanScope.isBlank()) return emptyMap()
        val raw = prefs.getString(KEY_COURSE_CUSTOM_TIMES_SCOPED, null) ?: return emptyMap()
        val scopeObj = JSONObject(raw).optJSONObject(cleanScope) ?: return emptyMap()
        buildMap {
            scopeObj.keys().forEach { key ->
                val row = scopeObj.optJSONObject(key) ?: return@forEach
                val parsed = com.slu.campus.domain.SluBellSchedule.parseTimeOverride(
                    row.optString("start"),
                    row.optString("end"),
                )
                if (key.isNotBlank() && parsed != null) put(key, parsed)
            }
        }
    }.getOrDefault(emptyMap())

    fun saveScopedCourseCustomTimes(scopeKey: String, times: Map<String, com.slu.campus.domain.CourseTimeOverride>) {
        val cleanScope = scopeKey.trim()
        if (cleanScope.isBlank()) return
        val cleaned = times.entries.mapNotNull { (k, v) ->
            val key = k.trim()
            val parsed = com.slu.campus.domain.SluBellSchedule.parseTimeOverride(v.startTime, v.endTime)
            if (key.isBlank() || parsed == null) null else key to parsed
        }.toMap()
        val root = runCatching {
            JSONObject(prefs.getString(KEY_COURSE_CUSTOM_TIMES_SCOPED, "{}") ?: "{}")
        }.getOrDefault(JSONObject())
        if (cleaned.isEmpty()) {
            root.remove(cleanScope)
        } else {
            val scopeObj = JSONObject()
            cleaned.forEach { (k, v) ->
                scopeObj.put(k, JSONObject().put("start", v.startTime).put("end", v.endTime))
            }
            root.put(cleanScope, scopeObj)
        }
        val editor = prefs.edit()
        if (root.length() == 0) editor.remove(KEY_COURSE_CUSTOM_TIMES_SCOPED)
        else editor.putString(KEY_COURSE_CUSTOM_TIMES_SCOPED, root.toString())
        editor.apply()
    }

    /** Portable term keys must come from exactly one school and user. */
    private fun accountScopes(key: String, prefix: String): List<String> {
        require(prefix.isNotEmpty() && prefix.endsWith('|'))
        val root = runCatching { JSONObject(prefs.getString(key, "{}") ?: "{}") }.getOrNull() ?: return emptyList()
        return root.keys().asSequence().filter {
            it.substringBeforeLast('|') == prefix.dropLast(1) && it.substringAfterLast('|').isNotBlank()
        }.toList()
    }

    fun loadCourseSettingsForBackup(prefix: String?): LocalConfigBackup {
        if (prefix == null) {
            val raw = prefs.getString(KEY_PENDING_TERM_SETTINGS, null) ?: return LocalConfigBackup()
            return ConfigBackupCodec.decode(raw).getOrNull() ?: LocalConfigBackup()
        }
        return LocalConfigBackup(
            courseCustomRoomsByTerm = accountScopes(KEY_COURSE_CUSTOM_ROOMS_SCOPED, prefix)
                .associate { it.removePrefix(prefix) to loadScopedCourseCustomRooms(it) },
            courseCustomTimesByTerm = accountScopes(KEY_COURSE_CUSTOM_TIMES_SCOPED, prefix)
                .associate { it.removePrefix(prefix) to loadScopedCourseCustomTimes(it) },
        )
    }

    fun restoreCourseSettings(prefix: String?, backup: LocalConfigBackup, overwrite: Boolean) {
        if (prefix == null) {
            // Keep unassigned settings separate. Signing into any account must not claim them.
            val pending = LocalConfigBackup(
                courseCustomRoomsByTerm = backup.courseCustomRoomsByTerm,
                courseCustomTimesByTerm = backup.courseCustomTimesByTerm,
            )
            prefs.edit().putString(KEY_PENDING_TERM_SETTINGS, ConfigBackupCodec.encode(pending)).apply()
            return
        }
        if (overwrite) {
            accountScopes(KEY_COURSE_CUSTOM_ROOMS_SCOPED, prefix).forEach { saveScopedCourseCustomRooms(it, emptyMap()) }
            accountScopes(KEY_COURSE_CUSTOM_TIMES_SCOPED, prefix).forEach { saveScopedCourseCustomTimes(it, emptyMap()) }
        }
        backup.courseCustomRoomsByTerm.forEach { (term, rooms) ->
            if (term.isNotBlank() && '|' !in term) saveScopedCourseCustomRooms(prefix + term, rooms)
        }
        backup.courseCustomTimesByTerm.forEach { (term, times) ->
            if (term.isNotBlank() && '|' !in term) saveScopedCourseCustomTimes(prefix + term, times)
        }
    }

    fun loadIgnoredUpdateVersion(): String =
        prefs.getString(KEY_IGNORED_UPDATE_VERSION, "").orEmpty().trim()

    fun saveIgnoredUpdateVersion(versionName: String) {
        val clean = versionName.trim()
        prefs.edit().apply {
            if (clean.isBlank()) remove(KEY_IGNORED_UPDATE_VERSION)
            else putString(KEY_IGNORED_UPDATE_VERSION, clean)
        }.apply()
    }

    fun loadLastAutoUpdateCheckMs(): Long =
        prefs.getLong(KEY_LAST_AUTO_UPDATE_CHECK_MS, 0L)

    fun saveLastAutoUpdateCheckMs(timestampMs: Long) {
        prefs.edit().putLong(KEY_LAST_AUTO_UPDATE_CHECK_MS, timestampMs).apply()
    }

    fun loadLibraryMonthlyGoal(): Int =
        com.slu.campus.domain.normalizeLibraryMonthlyGoal(
            prefs.getInt(KEY_LIBRARY_MONTHLY_GOAL, com.slu.campus.domain.DEFAULT_LIBRARY_MONTHLY_GOAL),
        )

    fun saveLibraryMonthlyGoal(goal: Int) {
        prefs.edit()
            .putInt(KEY_LIBRARY_MONTHLY_GOAL, com.slu.campus.domain.normalizeLibraryMonthlyGoal(goal))
            .apply()
    }

    /** Whether the monthly library goal also counts all currently unreturned books (default: true). */
    fun loadLibraryGoalIncludeUnreturned(): Boolean =
        prefs.getBoolean(KEY_LIBRARY_GOAL_INCLUDE_UNRETURNED, true)

    fun saveLibraryGoalIncludeUnreturned(include: Boolean) {
        prefs.edit()
            .putBoolean(KEY_LIBRARY_GOAL_INCLUDE_UNRETURNED, include)
            .apply()
    }

    /** Recent library search keywords (most recent first, up to 10 entries). */
    fun loadLibrarySearchHistory(): List<String> = runCatching {
        val raw = prefs.getString(KEY_LIBRARY_SEARCH_HISTORY, null) ?: return emptyList()
        val array = JSONArray(raw)
        buildList {
            for (i in 0 until array.length()) {
                val word = array.optString(i).trim()
                if (word.isNotBlank() && word !in this) add(word)
                if (size >= MAX_SEARCH_HISTORY) break
            }
        }
    }.getOrDefault(emptyList())

    fun saveLibrarySearchHistory(history: List<String>) {
        val cleaned = history.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(MAX_SEARCH_HISTORY)
        val editor = prefs.edit()
        if (cleaned.isEmpty()) {
            editor.remove(KEY_LIBRARY_SEARCH_HISTORY)
        } else {
            editor.putString(KEY_LIBRARY_SEARCH_HISTORY, JSONArray(cleaned).toString())
        }
        editor.apply()
    }

    /** Non-secret metadata for replaying the WebVPN-proxied OPAC session from a dedicated WebView. */
    fun loadLibraryPrefix(): String? =
        prefs.getString(KEY_LIBRARY_PREFIX, null)?.trim()?.takeIf { it.isNotEmpty() }

    fun loadLibraryUserAgent(): String? =
        prefs.getString(KEY_LIBRARY_USER_AGENT, null)?.takeIf { it.isNotBlank() }

    fun saveLibrarySession(prefix: String, userAgent: String) {
        prefs.edit()
            .putString(KEY_LIBRARY_PREFIX, prefix)
            .putString(KEY_LIBRARY_USER_AGENT, userAgent)
            .apply()
    }

    fun clearLibrarySession() {
        prefs.edit()
            .remove(KEY_LIBRARY_PREFIX)
            .remove(KEY_LIBRARY_USER_AGENT)
            .apply()
    }

    fun loadOnlineState(): StoredOnlineState {
        val raw = vault.load() ?: return StoredOnlineState()
        return runCatching { decodeState(JSONObject(raw)) }.getOrDefault(StoredOnlineState())
    }

    fun saveOnlineState(state: StoredOnlineState) {
        vault.save(encodeState(state).toString())
    }

    private fun encodeState(state: StoredOnlineState): JSONObject {
        val root = JSONObject()
        state.qzxySession?.let { session ->
            root.put(
                "qzxySession",
                JSONObject()
                    .put("loginCode", session.loginCode)
                    .put("userId", session.userId)
                    .put("accountId", session.accountId)
                    .put("projectId", session.projectId)
                    .put("telephone", session.telephone)
                    .put("name", session.name)
                    .put("schoolName", session.schoolName),
            )
        }
        state.qzxyPassword?.let { root.put("qzxyPassword", it) }
        state.qzxyAccountName?.let { root.put("qzxyAccountName", it) }
        state.qzxyStudentNumber?.let { root.put("qzxyStudentNumber", it) }
        state.qzxySchoolName?.let { root.put("qzxySchoolName", it) }
        root.put("devices", encodeDevices(state.devices))
        root.put("selectedDevices", encodeSelectedDevices(state.selectedDevices))
        root.put("bleSessions", encodeBleSessions(state.bleSessions))
        root.put(
            "qzxyProjects",
            JSONArray().apply {
                state.qzxyProjects.forEach { project ->
                    put(
                        JSONObject()
                            .put("projectId", project.projectId)
                            .put("projectName", project.projectName)
                            .put("description", project.description)
                            .putNullable("groupId", project.groupId),
                    )
                }
            },
        )
        root.put(
            "projectDevices",
            JSONObject().apply {
                state.projectDevices.forEach { (projectId, devices) ->
                    put(projectId, encodeDevices(devices))
                }
            },
        )
        root.put(
            "projectSelectedDevices",
            JSONObject().apply {
                state.projectSelectedDevices.forEach { (projectId, selected) ->
                    put(projectId, encodeSelectedDevices(selected))
                }
            },
        )
        root.put(
            "projectBleSessions",
            JSONObject().apply {
                state.projectBleSessions.forEach { (projectId, sessions) ->
                    put(projectId, encodeBleSessions(sessions))
                }
            },
        )
        state.xqeSession?.let { session ->
            root.put(
                "xqeSession",
                JSONObject()
                    .put("schoolCode", session.schoolCode)
                    .put("schoolName", session.schoolName)
                    .put("account", session.account)
                    .put("userId", session.userId)
                    .put("userType", session.userType)
                    .put("uuid", session.uuid)
                    .put("token", session.token)
                    .put("name", session.name)
                    .put("cacheMd5", session.cacheMd5)
                    .put("serviceUrl", session.serviceUrl)
                    .put("className", session.className),
            )
        }
        state.xqePassword?.let { root.put("xqePassword", it) }
        state.yktSession?.let { session ->
            root.put(
                "yktSession",
                JSONObject()
                    .put("token", session.token)
                    .put("workNo", session.workNo)
                    .put("userName", session.userName)
                    .put("schoolNo", session.schoolNo)
                    .put("schoolName", session.schoolName)
                    .put("custCode", session.custCode),
            )
        }
        state.yktLastAccount?.let { root.put("yktLastAccount", it) }
        state.libraryAccount?.let { root.put("libraryAccount", it) }
        state.libraryWebVpnPassword?.let { root.put("libraryWebVpnPassword", it) }
        state.libraryOpacPassword?.let { root.put("libraryOpacPassword", it) }
        state.secondClassroomSession?.let { sc ->
            root.put(
                "secondClassroomSession",
                JSONObject()
                    .put("token", sc.token)
                    .put("account", sc.account)
                    .put("schoolId", sc.schoolId)
                    .put("schoolName", sc.schoolName)
                    .put("schoolShortName", sc.schoolShortName)
                    .put("userId", sc.userId)
                    .put("userName", sc.userName)
                    .put("studentNo", sc.studentNo)
                    .put("collegeName", sc.collegeName)
                    .put("majorName", sc.majorName)
                    .put("className", sc.className)
                    .put("gradeName", sc.gradeName)
                    .putNullable("hasMobile", sc.hasMobile),
            )
        }
        state.secondClassroomLastAccount?.let { root.put("secondClassroomLastAccount", it) }
        state.dormSession?.let { dorm ->
            root.put(
                "dormSession",
                JSONObject()
                    .put("account", dorm.account)
                    .put("userId", dorm.userId)
                    .put("personId", dorm.personId)
                    .put("personName", dorm.personName)
                    .put("orgId", dorm.orgId)
                    .put("orgPathName", dorm.orgPathName)
                    .put("campusId", dorm.campusId)
                    .put("campusName", dorm.campusName)
                    .put("schoolName", dorm.schoolName),
            )
        }
        state.dormPassword?.let { root.put("dormPassword", it) }
        state.dormLastAccount?.let { root.put("dormLastAccount", it) }
        return root
    }

    private fun decodeState(root: JSONObject): StoredOnlineState {
        val qzxySession = root.optJSONObject("qzxySession")?.let { obj ->
            QzxySession(
                loginCode = obj.string("loginCode"),
                userId = obj.string("userId"),
                accountId = obj.string("accountId"),
                projectId = obj.string("projectId"),
                telephone = obj.string("telephone"),
                name = obj.string("name"),
                schoolName = obj.string("schoolName"),
            )
        }?.takeIf { it.loginCode.isNotBlank() }

        val devices = decodeDevices(root.optJSONArray("devices"))
        val selected = decodeSelectedDevices(root.optJSONObject("selectedDevices"))
        val bleSessions = decodeBleSessions(root.optJSONObject("bleSessions"))

        val qzxyProjects = parseQzxyProjects(root.optJSONArray("qzxyProjects"))

        val projectDevices = buildMap {
            root.optJSONObject("projectDevices")?.let { obj ->
                obj.keys().forEach { projectId ->
                    put(projectId, decodeDevices(obj.optJSONArray(projectId)))
                }
            }
        }
        val projectSelectedDevices = buildMap {
            root.optJSONObject("projectSelectedDevices")?.let { obj ->
                obj.keys().forEach { projectId ->
                    put(projectId, decodeSelectedDevices(obj.optJSONObject(projectId)))
                }
            }
        }
        val projectBleSessions = buildMap {
            root.optJSONObject("projectBleSessions")?.let { obj ->
                obj.keys().forEach { projectId ->
                    put(projectId, decodeBleSessions(obj.optJSONObject(projectId)))
                }
            }
        }

        val xqeSession = root.optJSONObject("xqeSession")?.let { obj ->
            XqeSession(
                schoolCode = obj.string("schoolCode"),
                schoolName = obj.string("schoolName"),
                account = obj.string("account"),
                userId = obj.string("userId"),
                userType = obj.string("userType", "STU"),
                uuid = obj.string("uuid"),
                token = obj.string("token"),
                name = obj.string("name"),
                cacheMd5 = obj.string("cacheMd5"),
                serviceUrl = obj.string("serviceUrl"),
                className = obj.string("className"),
            )
        }?.takeIf { it.token.isNotBlank() && it.userId.isNotBlank() }

        val yktSession = root.optJSONObject("yktSession")?.let { obj ->
            YktSession(
                token = obj.string("token"),
                workNo = obj.string("workNo"),
                userName = obj.string("userName"),
                schoolNo = obj.string("schoolNo", YktDefaults.SCHOOL_NO),
                schoolName = obj.string("schoolName", YktDefaults.SCHOOL_NAME),
                custCode = obj.string("custCode"),
            )
        }?.takeIf { it.token.isNotBlank() }

        val secondClassroomSession = root.optJSONObject("secondClassroomSession")?.let { obj ->
            SecondClassroomSession(
                token = obj.string("token"),
                account = obj.string("account"),
                schoolId = obj.string("schoolId", SecondClassroomDefaults.SCHOOL_ID),
                schoolName = obj.string("schoolName", SecondClassroomDefaults.SCHOOL_NAME),
                schoolShortName = obj.string("schoolShortName"),
                userId = obj.string("userId"),
                userName = obj.string("userName"),
                studentNo = obj.string("studentNo"),
                collegeName = obj.string("collegeName"),
                majorName = obj.string("majorName"),
                className = obj.string("className"),
                gradeName = obj.string("gradeName"),
                hasMobile = obj.boolOrNull("hasMobile"),
            )
        }?.takeIf { it.token.isNotBlank() }

        val dormSession = root.optJSONObject("dormSession")?.let { obj ->
            DormSession(
                account = obj.string("account"),
                userId = obj.string("userId"),
                personId = obj.string("personId"),
                personName = obj.string("personName"),
                orgId = obj.string("orgId"),
                orgPathName = obj.string("orgPathName"),
                campusId = obj.string("campusId"),
                campusName = obj.string("campusName"),
                schoolName = obj.string("schoolName", DormDefaults.SCHOOL_NAME),
            )
        }?.takeIf { it.account.isNotBlank() }

        return StoredOnlineState(
            qzxySession = qzxySession,
            qzxyPassword = root.stringOrNull("qzxyPassword"),
            qzxyAccountName = root.stringOrNull("qzxyAccountName"),
            qzxyStudentNumber = root.stringOrNull("qzxyStudentNumber"),
            qzxySchoolName = root.stringOrNull("qzxySchoolName"),
            devices = devices,
            selectedDevices = selected,
            bleSessions = bleSessions,
            qzxyProjects = qzxyProjects,
            projectDevices = projectDevices,
            projectSelectedDevices = projectSelectedDevices,
            projectBleSessions = projectBleSessions,
            xqeSession = xqeSession,
            xqePassword = root.stringOrNull("xqePassword"),
            yktSession = yktSession,
            yktLastAccount = root.stringOrNull("yktLastAccount"),
            libraryAccount = root.stringOrNull("libraryAccount"),
            libraryWebVpnPassword = root.stringOrNull("libraryWebVpnPassword"),
            libraryOpacPassword = root.stringOrNull("libraryOpacPassword"),
            secondClassroomSession = secondClassroomSession,
            secondClassroomLastAccount = root.stringOrNull("secondClassroomLastAccount"),
            dormSession = dormSession,
            dormPassword = root.stringOrNull("dormPassword"),
            dormLastAccount = root.stringOrNull("dormLastAccount"),
        )
    }

    private fun encodeDevices(devices: List<QzxyDeviceInfo>): JSONArray = JSONArray().apply {
        devices.forEach { device ->
            put(
                JSONObject()
                    .put("macAddress", device.macAddress)
                    .put("snCode", device.snCode)
                    .put("deviceId", device.deviceId)
                    .put("deviceName", device.deviceName)
                    .putNullable("bigTypeId", device.bigTypeId)
                    .putNullable("bigTypeName", device.bigTypeName)
                    .putNullable("smallTypeId", device.smallTypeId)
                    .putNullable("smallTypeName", device.smallTypeName)
                    .put("withholdMoney", device.withholdMoney)
                    .put("onlineStatusId", device.onlineStatusId)
                    .putNullable("projectId", device.projectId)
                    .putNullable("isBle", device.isBle)
                    .putNullable("devTypeStatus", device.devTypeStatus)
                    .putNullable("communicationTypeId", device.communicationTypeId)
                    .putNullable("realMac", device.realMac)
                    .putNullable("blePreference", device.blePreference),
            )
        }
    }

    private fun decodeDevices(array: JSONArray?): List<QzxyDeviceInfo> =
        array?.objects().orEmpty().mapNotNull { obj ->
            val mac = obj.stringOrNull("macAddress") ?: return@mapNotNull null
            val snCode = obj.stringOrNull("snCode") ?: return@mapNotNull null
            QzxyDeviceInfo(
                macAddress = mac,
                snCode = snCode,
                deviceId = obj.long("deviceId"),
                deviceName = obj.string("deviceName"),
                bigTypeId = obj.intOrNull("bigTypeId"),
                bigTypeName = obj.stringOrNull("bigTypeName"),
                smallTypeId = obj.intOrNull("smallTypeId"),
                smallTypeName = obj.stringOrNull("smallTypeName"),
                withholdMoney = obj.double("withholdMoney"),
                onlineStatusId = obj.int("onlineStatusId", 1),
                projectId = obj.stringOrNull("projectId"),
                isBle = obj.boolOrNull("isBle"),
                devTypeStatus = obj.intOrNull("devTypeStatus"),
                communicationTypeId = obj.intOrNull("communicationTypeId"),
                realMac = obj.stringOrNull("realMac"),
                blePreference = obj.boolOrNull("blePreference"),
            )
        }

    private fun encodeSelectedDevices(selected: Map<LifeCategory, String>): JSONObject =
        JSONObject().apply {
            selected.forEach { (category, mac) -> put(category.name, mac) }
        }

    private fun decodeSelectedDevices(obj: JSONObject?): Map<LifeCategory, String> = buildMap {
        obj?.let { selected ->
            LifeCategory.entries.forEach { category ->
                selected.stringOrNull(category.name)?.let { put(category, it) }
            }
        }
    }

    private fun encodeBleSessions(sessions: Map<String, BleStoredSession>): JSONObject =
        JSONObject().apply {
            sessions.forEach { (snCode, session) ->
                put(
                    snCode,
                    JSONObject()
                        .put("snCode", session.snCode)
                        .put("mac", session.mac)
                        .put("protocolType", session.protocolType)
                        .put("randomNumber", session.randomNumber)
                        .put("consumeDate", session.consumeDate)
                        .put("orderNo", session.orderNo)
                        .put("startedAtMs", session.startedAtMs),
                )
            }
        }

    private fun decodeBleSessions(obj: JSONObject?): Map<String, BleStoredSession> = buildMap {
        obj?.let { sessions ->
            sessions.keys().forEach { key ->
                val row = sessions.optJSONObject(key) ?: return@forEach
                val snCode = row.stringOrNull("snCode") ?: return@forEach
                val mac = row.stringOrNull("mac") ?: return@forEach
                put(
                    key,
                    BleStoredSession(
                        snCode = snCode,
                        mac = mac,
                        protocolType = row.string("protocolType"),
                        randomNumber = row.string("randomNumber"),
                        consumeDate = row.string("consumeDate"),
                        orderNo = row.string("orderNo"),
                        startedAtMs = row.long("startedAtMs"),
                    ),
                )
            }
        }
    }

    private fun JSONObject.putNullable(key: String, value: Any?): JSONObject =
        put(key, value ?: JSONObject.NULL)

    private companion object {
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_REMINDER_CLASS_ENABLED = "reminder_class_enabled"
        const val KEY_REMINDER_CLASS_LEAD = "reminder_class_lead_minutes"
        const val KEY_REMINDER_CLASS_MODE = "reminder_class_mode"
        const val KEY_REMINDER_CLASS_OFFSETS = "reminder_class_offsets_minutes"
        const val KEY_REMINDER_DEVICE_ENABLED = "reminder_device_enabled"
        const val KEY_REMINDER_LOW_BALANCE_ENABLED = "reminder_low_balance_enabled"
        const val KEY_REMINDER_LOW_BALANCE_THRESHOLD = "reminder_low_balance_threshold_yuan"
        const val KEY_REMINDER_LIBRARY_ENABLED = "reminder_library_enabled"
        const val KEY_REMINDER_LIBRARY_LEAD_DAYS = "reminder_library_lead_days"
        const val KEY_DEVICE_ALIASES = "device_aliases_json"
        const val KEY_PINNED_DEVICES = "pinned_devices_json"
        const val KEY_MONTHLY_BUDGET_YUAN = "monthly_budget_yuan"
        const val KEY_APPEARANCE_CONFIG = "appearance_config_json"
        const val KEY_LIBRARY_PREFIX = "library_webvpn_prefix"
        const val KEY_LIBRARY_USER_AGENT = "library_webview_user_agent"
        const val KEY_PENDING_TERM_SETTINGS = "pending_term_settings"
        const val KEY_COURSE_CUSTOM_ROOMS = "course_custom_rooms_json"
        const val KEY_COURSE_CUSTOM_TIMES = "course_custom_times_json"
        const val KEY_COURSE_CUSTOM_ROOMS_SCOPED = "course_custom_rooms_scoped_json"
        const val KEY_COURSE_CUSTOM_TIMES_SCOPED = "course_custom_times_scoped_json"
        const val KEY_CUSTOM_XQE_EXAMS_SCOPED = "xqe_custom_exams_scoped_json"
        const val KEY_LIBRARY_MONTHLY_GOAL = "library_monthly_goal"
        const val KEY_LIBRARY_GOAL_INCLUDE_UNRETURNED = "library_goal_include_unreturned"
        const val KEY_LIBRARY_SEARCH_HISTORY = "library_search_history_json"
        const val KEY_IGNORED_UPDATE_VERSION = "app_update_ignored_version"
        const val KEY_LAST_AUTO_UPDATE_CHECK_MS = "app_update_last_auto_check_ms"
        const val MAX_DEVICE_ALIAS_LENGTH = 18
        const val MAX_CUSTOM_ROOM_LENGTH = 36
        const val MAX_SEARCH_HISTORY = 10
    }
}
