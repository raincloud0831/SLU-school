package com.slu.campus.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.slu.campus.data.ReminderSettings
import com.slu.campus.online.LibraryLoan
import com.slu.campus.online.OnlineStore
import com.slu.campus.online.parseLibraryDate
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

data class CachedLibraryLoan(
    val title: String,
    val dueDate: String,
)

/**
 * Daily best-effort local due-date check based on the most recently synced loans. No network or
 * credentials are needed in the background; the cached data is plain book titles and due dates.
 */
object LibraryReminderScheduler {
    private const val PREFS = "slu_library_reminder_prefs"
    private const val KEY_ACCOUNT = "cached_account"
    private const val KEY_LOANS = "cached_loans"
    private const val KEY_LAST_NOTIFIED_DAY = "last_notified_day"
    private const val REQUEST_CODE = 7601

    fun saveCachedLoans(context: Context, loans: List<LibraryLoan>, account: String = "") {
        runCatching {
            val array = JSONArray()
            loans.forEach { loan ->
                if (loan.dueDate.isBlank()) return@forEach
                array.put(
                    JSONObject()
                        .put("title", loan.title)
                        .put("dueDate", loan.dueDate),
                )
            }
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val normalizedAccount = account.trim()
            if (array.length() == 0) {
                prefs.edit().remove(KEY_ACCOUNT).remove(KEY_LOANS).remove(KEY_LAST_NOTIFIED_DAY).apply()
                cancel(context)
            } else {
                val previousAccount = prefs.getString(KEY_ACCOUNT, "").orEmpty().trim()
                val editor = prefs.edit()
                    .putString(KEY_ACCOUNT, normalizedAccount)
                    .putString(KEY_LOANS, array.toString())
                if (previousAccount != normalizedAccount) {
                    editor.remove(KEY_LAST_NOTIFIED_DAY)
                }
                editor.apply()
                val settings = OnlineStore(context).loadReminderSettings()
                if (settings.libraryReminderEnabled) {
                    scheduleNext(context)
                } else {
                    cancel(context)
                }
            }
        }
    }

    fun syncWithSettings(context: Context, settings: ReminderSettings) {
        if (!settings.libraryReminderEnabled) {
            cancel(context)
            return
        }
        if (loadCachedLoans(context).isNotEmpty()) {
            scheduleNext(context)
        } else {
            cancel(context)
        }
    }

    fun clear(context: Context) {
        runCatching {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_ACCOUNT)
                .remove(KEY_LOANS)
                .remove(KEY_LAST_NOTIFIED_DAY)
                .apply()
            cancel(context)
            ReminderNotifications.cancelLibraryDue(context)
        }
    }

    fun loadCachedAccount(context: Context): String = runCatching {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_ACCOUNT, "").orEmpty().trim()
    }.getOrDefault("")

    fun restore(context: Context) {
        val settings = runCatching { OnlineStore(context).loadReminderSettings() }.getOrDefault(ReminderSettings())
        if (settings.libraryReminderEnabled && loadCachedLoans(context).isNotEmpty()) {
            scheduleNext(context)
        }
    }

    fun loadCachedLoans(context: Context): List<CachedLibraryLoan> = runCatching {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LOANS, null)
            ?: return emptyList()
        val array = JSONArray(raw)
        buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val title = obj.optString("title").trim()
                val dueDate = obj.optString("dueDate").trim()
                if (title.isNotBlank() && dueDate.isNotBlank()) add(CachedLibraryLoan(title, dueDate))
            }
        }
    }.getOrDefault(emptyList())

    fun handleDueCheck(context: Context, today: LocalDate = LocalDate.now()) {
        val settings = runCatching { OnlineStore(context).loadReminderSettings() }.getOrDefault(ReminderSettings())
        if (!settings.libraryReminderEnabled) {
            cancel(context)
            return
        }
        val cachedAccount = loadCachedAccount(context)
        if (cachedAccount.isNotBlank()) {
            val storedAccount = runCatching { OnlineStore(context).loadOnlineState().libraryAccount.orEmpty().trim() }
                .getOrDefault("")
            if (storedAccount.isBlank() || storedAccount != cachedAccount) {
                clear(context)
                return
            }
        }
        val loans = loadCachedLoans(context)
        if (loans.isEmpty()) {
            cancel(context)
            return
        }
        val leadDays = settings.libraryLeadDays.toLong().coerceIn(1L, 14L)
        val dueSoon = loans.mapNotNull { loan ->
            val due = parseLibraryDate(loan.dueDate) ?: return@mapNotNull null
            if (due.isAfter(today.plusDays(leadDays))) return@mapNotNull null
            val days = ChronoUnit.DAYS.between(today, due)
            val whenText = when {
                days < 0L -> "已超期 ${-days} 天"
                days == 0L -> "今天到期"
                else -> "${days} 天后到期（${due.monthValue}月${due.dayOfMonth}日）"
            }
            "《${loan.title}》$whenText"
        }.sorted()
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val todayKey = today.toString()
        if (dueSoon.isNotEmpty() && prefs.getString(KEY_LAST_NOTIFIED_DAY, null) != todayKey) {
            val shown = dueSoon.take(4).joinToString("；")
            val suffix = if (dueSoon.size > 4) "；等共 ${dueSoon.size} 本" else ""
            if (ReminderNotifications.showLibraryDue(context, dueSoon.size, shown + suffix)) {
                prefs.edit().putString(KEY_LAST_NOTIFIED_DAY, todayKey).apply()
            }
        }
        scheduleNext(context)
    }

    private fun scheduleNext(context: Context) {
        runCatching {
            ReminderNotifications.ensureChannels(context)
            val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
            val pending = pendingIntent(context)
            val now = ZonedDateTime.now()
            var next = now.withHour(9).withMinute(0).withSecond(0).withNano(0)
            if (!next.isAfter(now)) next = next.plusDays(1)
            ReminderScheduler.scheduleAlarm(alarmManager, next.toInstant().toEpochMilli(), pending)
        }
    }

    private fun cancel(context: Context) {
        runCatching {
            val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
            val pending = PendingIntent.getBroadcast(
                context,
                REQUEST_CODE,
                Intent(context, LibraryDueReceiver::class.java).setAction(LibraryDueReceiver.ACTION_DUE_CHECK),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            ) ?: return
            alarmManager.cancel(pending)
            pending.cancel()
        }
    }

    private fun pendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQUEST_CODE,
        Intent(context, LibraryDueReceiver::class.java).setAction(LibraryDueReceiver.ACTION_DUE_CHECK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

class LibraryDueReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_DUE_CHECK) {
            LibraryReminderScheduler.handleDueCheck(context)
        }
    }

    companion object {
        const val ACTION_DUE_CHECK = "com.slu.campus.action.LIBRARY_DUE_CHECK"
    }
}
