package com.slu.campus.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.slu.campus.data.ClassReminderPlan
import com.slu.campus.data.ReminderPlanner
import com.slu.campus.data.ReminderSettings
import com.slu.campus.online.XqePeriodTime
import com.slu.campus.online.XqeWeek
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

data class ReminderScheduleSnapshot(
    val upcomingClassCount: Int = 0,
    val nextClassSummary: String? = null,
    val activeDeviceSummary: String? = null,
)

/** AlarmManager-based local reminders (no server push). Alarms are best-effort and survive reboot via BootCompletedReceiver. */
object ReminderScheduler {
    private const val PREFS = "slu_reminder_prefs"
    private const val KEY_CLASS_CODES = "class_codes"
    private const val KEY_CLASS_PLANS = "class_plans"
    private const val KEY_DEVICE_PLANS = "device_plans"
    private const val KEY_LOW_BALANCE_LAST_DAY = "low_balance_last_day"
    private val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    fun applyClassReminders(
        context: Context,
        settings: ReminderSettings,
        week: XqeWeek?,
        periods: Map<Int, XqePeriodTime>,
        now: ZonedDateTime = ZonedDateTime.now(),
        nextWeek: XqeWeek? = null,
    ) {
        runCatching {
            ReminderNotifications.ensureChannels(context)
            val plans = if (settings.classReminderEnabled) {
                ReminderPlanner.planClassReminders(week, periods, settings.classLeadOffsetsMinutes, now, nextWeek)
            } else {
                emptyList()
            }
            cancelSavedClassAlarms(context)
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val planArray = JSONArray()
            val codeArray = JSONArray()
            val alarmManager = context.getSystemService(AlarmManager::class.java)
            plans.forEach { plan ->
                val pending = classPendingIntent(context, plan.requestCode, plan)
                if (alarmManager != null) scheduleAlarm(alarmManager, plan.triggerAtMs, pending)
                codeArray.put(plan.requestCode)
                planArray.put(
                    JSONObject()
                        .put("requestCode", plan.requestCode)
                        .put("triggerAtMs", plan.triggerAtMs)
                        .put("courseName", plan.courseName)
                        .put("room", plan.room)
                        .put("startTime", plan.startTime)
                        .put("endTime", plan.endTime)
                        .put("leadMinutes", plan.leadMinutes)
                        .put("dateLabel", plan.dateLabel),
                )
            }
            prefs.edit()
                .putString(KEY_CLASS_CODES, codeArray.toString())
                .putString(KEY_CLASS_PLANS, planArray.toString())
                .apply()
        }
    }

    /** Re-applies previously scheduled class plans after reboot / app update. */
    fun restoreClassAlarms(context: Context) {
        runCatching {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val array = runCatching { JSONArray(prefs.getString(KEY_CLASS_PLANS, "[]")) }.getOrDefault(JSONArray())
            val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
            val now = System.currentTimeMillis()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val triggerAt = obj.optLong("triggerAtMs", 0L)
                if (triggerAt <= now) continue
                val plan = ClassReminderPlan(
                    requestCode = obj.optInt("requestCode", 0),
                    triggerAtMs = triggerAt,
                    courseName = obj.optString("courseName"),
                    room = obj.optString("room"),
                    startTime = obj.optString("startTime"),
                    endTime = obj.optString("endTime"),
                    leadMinutes = obj.optInt("leadMinutes", 10),
                    dateLabel = obj.optString("dateLabel"),
                )
                scheduleAlarm(alarmManager, plan.triggerAtMs, classPendingIntent(context, plan.requestCode, plan))
            }
        }
    }

    /** Re-arms every persisted local reminder after boot, process restart, or keep-alive recovery. */
    fun restoreAll(context: Context) {
        restoreClassAlarms(context)
        restoreDeviceAlarms(context)
        LibraryReminderScheduler.restore(context)
    }

    fun scheduleDeviceReminder(
        context: Context,
        settings: ReminderSettings,
        kind: DeviceKind,
        endAtMs: Long,
        modeName: String,
        displayName: String = modeName,
        accountId: String = "",
        deviceSn: String = "",
        orderId: String = "",
        requireUserSetting: Boolean = true,
        projectId: String = "",
        durationSeconds: Int = 0,
    ) {
        runCatching {
            ReminderNotifications.ensureChannels(context)
            val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
            if (requireUserSetting && !settings.deviceReminderEnabled) {
                cancelDeviceReminder(context, kind)
                return
            }
            val now = System.currentTimeMillis()
            if (endAtMs <= now) {
                cancelDeviceReminder(context, kind)
                return
            }
            val triggerAt = maxOf(endAtMs, now + 1_500L)
            val pending = devicePendingIntent(context, kind, displayName, accountId, deviceSn, orderId, projectId, triggerAt)
            scheduleAlarm(alarmManager, triggerAt, pending)
            saveDevicePlan(
                context, kind, triggerAt, modeName, displayName, accountId, deviceSn, orderId,
                projectId, endAtMs, durationSeconds,
            )
        }
    }

    fun cancelDeviceReminder(context: Context, kind: DeviceKind, cancelRetry: Boolean = true) {
        runCatching {
            removeDevicePlan(context, kind)
            val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
            val intent = Intent(context, DeviceReminderReceiver::class.java).setAction(DeviceReminderReceiver.ACTION_DEVICE_REMINDER)
            val pending = PendingIntent.getBroadcast(
                context,
                kind.requestCode,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            )
            if (pending != null) {
                alarmManager.cancel(pending)
                pending.cancel()
            }

            if (!cancelRetry) return
            val retryIntent = Intent(context, DeviceReminderReceiver::class.java)
                .setAction(DeviceReminderReceiver.ACTION_WATER_SETTLEMENT_RETRY)
            val retryPending = PendingIntent.getBroadcast(
                context,
                DeviceReminderReceiver.WATER_RETRY_REQUEST_BASE + kind.requestCode,
                retryIntent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            )
            if (retryPending != null) {
                alarmManager.cancel(retryPending)
                retryPending.cancel()
            }
        }
    }

    /** Restores active washer / hairdryer finish alarms after a device reboot or app update. */
    fun restoreDeviceAlarms(context: Context) {
        runCatching {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val root = runCatching { JSONObject(prefs.getString(KEY_DEVICE_PLANS, "{}") ?: "{}") }
                .getOrDefault(JSONObject())
            val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
            val now = System.currentTimeMillis()
            var changed = false
            val expiredKeys = mutableListOf<String>()
            root.keys().forEach { key ->
                val kind = DeviceKind.entries.firstOrNull { it.key == key }
                val entry = root.optJSONObject(key)
                val triggerAt = entry?.optLong("triggerAtMs", 0L) ?: 0L
                val modeName = entry?.optString("modeName").orEmpty()
                val displayName = entry?.optString("displayName").orEmpty().ifBlank { modeName }
                val accountId = entry?.optString("accountId").orEmpty()
                val projectId = entry?.optString("projectId").orEmpty()
                val deviceSn = entry?.optString("deviceSn").orEmpty()
                val orderId = entry?.optString("orderId").orEmpty()
                if (kind == null || triggerAt <= now) {
                    expiredKeys += key
                } else {
                    scheduleAlarm(
                        alarmManager,
                        triggerAt,
                        devicePendingIntent(context, kind, displayName, accountId, deviceSn, orderId, projectId, triggerAt),
                    )
                }
            }
            expiredKeys.forEach {
                root.remove(it)
                changed = true
            }
            if (changed) {
                prefs.edit().putString(KEY_DEVICE_PLANS, root.toString()).apply()
            }
        }
    }

    internal data class SavedCountdown(val endAtMs: Long, val durationSeconds: Int)

    private fun devicePlan(context: Context, kind: DeviceKind): JSONObject? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return runCatching { JSONObject(prefs.getString(KEY_DEVICE_PLANS, "{}") ?: "{}").optJSONObject(kind.key) }
            .getOrNull()
    }

    internal fun ownsCountdown(
        context: Context,
        spec: LiveDeviceNotificationSpec,
        accountId: String,
        deviceSn: String,
    ): Boolean {
        if (accountId.isBlank() || deviceSn.isBlank()) return false
        val entry = devicePlan(context, spec.kind) ?: return false
        return entry.optString("accountId") == accountId && entry.optString("deviceSn") == deviceSn &&
            entry.optLong("endAtMs", entry.optLong("triggerAtMs")) == spec.anchorTimeMs
    }

    /** After a process restart an active cloud order can lack its original start time. */
    internal fun savedCountdown(
        context: Context,
        kind: DeviceKind,
        accountId: String,
        deviceSn: String,
        orderId: String,
        projectId: String,
    ): SavedCountdown? {
        if (accountId.isBlank() || deviceSn.isBlank() || orderId.isBlank()) return null
        val entry = devicePlan(context, kind) ?: return null
        if (entry.optString("accountId") != accountId || entry.optString("orderId") != orderId ||
            entry.optString("deviceSn") != deviceSn || entry.optString("projectId").let { it.isNotBlank() && it != projectId }
        ) return null
        val deadline = entry.optLong("endAtMs", entry.optLong("triggerAtMs"))
        return SavedCountdown(deadline, entry.optInt("durationSeconds")).takeIf { deadline > 0L }
    }

    /** A new order or a corrected deadline may have superseded a queued broadcast. */
    internal fun matchesDevicePlan(context: Context, intent: Intent, kind: DeviceKind): Boolean {
        val entry = devicePlan(context, kind) ?: return false
        val trigger = intent.getLongExtra(DeviceReminderReceiver.EXTRA_TRIGGER_AT, 0L)
        return (trigger == 0L || trigger == entry.optLong("triggerAtMs")) &&
            entry.optString("accountId") == intent.getStringExtra(DeviceReminderReceiver.EXTRA_ACCOUNT_ID).orEmpty() &&
            entry.optString("deviceSn") == intent.getStringExtra(DeviceReminderReceiver.EXTRA_DEVICE_SN).orEmpty() &&
            entry.optString("orderId") == intent.getStringExtra(DeviceReminderReceiver.EXTRA_ORDER_ID).orEmpty() &&
            entry.optString("projectId") == intent.getStringExtra(DeviceReminderReceiver.EXTRA_PROJECT_ID).orEmpty()
    }

    /** Clears a persisted device plan once its broadcast receiver fires. */
    fun clearFiredDevicePlan(context: Context, kindKey: String) {
        DeviceKind.entries.firstOrNull { it.key == kindKey }?.let { removeDevicePlan(context, it) }
    }

    /** Summarizes currently pending local class and device alarms for the Alerts UI. */
    fun loadScheduleSnapshot(context: Context, nowMs: Long = System.currentTimeMillis()): ReminderScheduleSnapshot {
        return runCatching {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val classArray = runCatching { JSONArray(prefs.getString(KEY_CLASS_PLANS, "[]")) }.getOrDefault(JSONArray())
            var upcomingCount = 0
            var earliestTrigger = Long.MAX_VALUE
            var earliestLabel: String? = null
            for (i in 0 until classArray.length()) {
                val obj = classArray.optJSONObject(i) ?: continue
                val triggerAt = obj.optLong("triggerAtMs", 0L)
                if (triggerAt <= nowMs) continue
                upcomingCount++
                if (triggerAt < earliestTrigger) {
                    earliestTrigger = triggerAt
                    val date = obj.optString("dateLabel")
                    val start = obj.optString("startTime")
                    val course = obj.optString("courseName")
                    earliestLabel = listOf(date, start, course).filter { it.isNotBlank() }.joinToString(" · ")
                }
            }

            val deviceRoot = runCatching { JSONObject(prefs.getString(KEY_DEVICE_PLANS, "{}") ?: "{}") }
                .getOrDefault(JSONObject())
            val activeDevices = mutableListOf<String>()
            val zone = ZoneId.systemDefault()
            deviceRoot.keys().forEach { key ->
                val kind = DeviceKind.entries.firstOrNull { it.key == key } ?: return@forEach
                val obj = deviceRoot.optJSONObject(key) ?: return@forEach
                val triggerAt = obj.optLong("triggerAtMs", 0L)
                if (triggerAt > nowMs) {
                    val clock = Instant.ofEpochMilli(triggerAt).atZone(zone).format(TIME_FMT)
                    activeDevices += "${kind.label}（预计 $clock 提醒）"
                }
            }
            ReminderScheduleSnapshot(
                upcomingClassCount = upcomingCount,
                nextClassSummary = earliestLabel,
                activeDeviceSummary = activeDevices.joinToString("、").takeIf { it.isNotBlank() },
            )
        }.getOrDefault(ReminderScheduleSnapshot())
    }

    /** Once-per-day low balance notification; only called after a fresh server balance is known. */
    fun maybeNotifyLowBalance(context: Context, walletCents: Long, thresholdYuan: Int) {
        runCatching {
            val thresholdCents = thresholdYuan * 100L
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (walletCents >= thresholdCents) {
                prefs.edit().remove(KEY_LOW_BALANCE_LAST_DAY).apply()
                return
            }
            val today = LocalDate.now().toString()
            if (prefs.getString(KEY_LOW_BALANCE_LAST_DAY, null) == today) return
            if (ReminderNotifications.showLowBalance(context, walletCents, thresholdYuan)) {
                prefs.edit().putString(KEY_LOW_BALANCE_LAST_DAY, today).apply()
            }
        }
    }

    fun resetLowBalanceDay(context: Context) {
        runCatching {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_LOW_BALANCE_LAST_DAY).apply()
        }
    }

    internal fun scheduleAlarm(alarmManager: AlarmManager, triggerAtMs: Long, pending: PendingIntent) {
        if (triggerAtMs <= System.currentTimeMillis()) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && alarmManager.canScheduleExactAlarms()) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pending)
            } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pending)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pending)
            }
        } catch (_: SecurityException) {
            runCatching { alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pending) }
        }
    }

    private fun saveDevicePlan(
        context: Context,
        kind: DeviceKind,
        triggerAtMs: Long,
        modeName: String,
        displayName: String? = null,
        accountId: String = "",
        deviceSn: String = "",
        orderId: String = "",
        projectId: String = "",
        endAtMs: Long,
        durationSeconds: Int,
    ) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val root = runCatching { JSONObject(prefs.getString(KEY_DEVICE_PLANS, "{}") ?: "{}") }
            .getOrDefault(JSONObject())
        root.put(
            kind.key,
            JSONObject()
                .put("triggerAtMs", triggerAtMs)
                .put("endAtMs", endAtMs)
                .put("durationSeconds", durationSeconds)
                .put("modeName", modeName)
                .put("displayName", displayName ?: modeName)
                .put("accountId", accountId)
                .put("projectId", projectId)
                .put("deviceSn", deviceSn)
                .put("orderId", orderId),
        )
        prefs.edit().putString(KEY_DEVICE_PLANS, root.toString()).apply()
    }

    private fun removeDevicePlan(context: Context, kind: DeviceKind) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val root = runCatching { JSONObject(prefs.getString(KEY_DEVICE_PLANS, "{}") ?: "{}") }
            .getOrDefault(JSONObject())
        if (root.has(kind.key)) {
            root.remove(kind.key)
            prefs.edit().putString(KEY_DEVICE_PLANS, root.toString()).apply()
        }
    }

    private fun classPendingIntent(context: Context, requestCode: Int, plan: ClassReminderPlan): PendingIntent {
        val intent = Intent(context, ClassReminderReceiver::class.java).apply {
            action = ClassReminderReceiver.ACTION_CLASS_REMINDER
            putExtra(ClassReminderReceiver.EXTRA_REQUEST_CODE, plan.requestCode)
            putExtra(ClassReminderReceiver.EXTRA_COURSE, plan.courseName)
            putExtra(ClassReminderReceiver.EXTRA_ROOM, plan.room)
            putExtra(ClassReminderReceiver.EXTRA_START, plan.startTime)
            putExtra(ClassReminderReceiver.EXTRA_END, plan.endTime)
            putExtra(ClassReminderReceiver.EXTRA_LEAD, plan.leadMinutes)
            putExtra(ClassReminderReceiver.EXTRA_DATE, plan.dateLabel)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun devicePendingIntent(
        context: Context,
        kind: DeviceKind,
        displayName: String,
        accountId: String = "",
        deviceSn: String = "",
        orderId: String = "",
        projectId: String = "",
        triggerAt: Long,
    ): PendingIntent {
        val intent = Intent(context, DeviceReminderReceiver::class.java).apply {
            action = DeviceReminderReceiver.ACTION_DEVICE_REMINDER
            putExtra(DeviceReminderReceiver.EXTRA_DEVICE_KIND, kind.key)
            putExtra(DeviceReminderReceiver.EXTRA_MODE_NAME, displayName)
            putExtra(DeviceReminderReceiver.EXTRA_ACCOUNT_ID, accountId)
            putExtra(DeviceReminderReceiver.EXTRA_PROJECT_ID, projectId)
            putExtra(DeviceReminderReceiver.EXTRA_DEVICE_SN, deviceSn)
            putExtra(DeviceReminderReceiver.EXTRA_ORDER_ID, orderId)
            putExtra(DeviceReminderReceiver.EXTRA_TRIGGER_AT, triggerAt)
        }
        return PendingIntent.getBroadcast(
            context,
            kind.requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun cancelSavedClassAlarms(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val codes = runCatching { JSONArray(prefs.getString(KEY_CLASS_CODES, "[]")) }.getOrDefault(JSONArray())
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        for (i in 0 until codes.length()) {
            val intent = Intent(context, ClassReminderReceiver::class.java).setAction(ClassReminderReceiver.ACTION_CLASS_REMINDER)
            val pending = PendingIntent.getBroadcast(
                context,
                codes.optInt(i, 0),
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            ) ?: continue
            alarmManager.cancel(pending)
            pending.cancel()
        }
    }
}
