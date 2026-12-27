package com.slu.campus.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.slu.campus.data.ReminderPlanner
import com.slu.campus.online.LifeCategory
import com.slu.campus.online.OnlineStore
import com.slu.campus.online.QzxyBackgroundSettlements
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class ClassReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val course = intent.getStringExtra(EXTRA_COURSE).orEmpty().ifBlank { "课程" }
        val room = intent.getStringExtra(EXTRA_ROOM).orEmpty()
        val start = intent.getStringExtra(EXTRA_START).orEmpty()
        val end = intent.getStringExtra(EXTRA_END).orEmpty()
        val lead = intent.getIntExtra(EXTRA_LEAD, 10)
        val date = intent.getStringExtra(EXTRA_DATE).orEmpty()
        val time = when {
            start.isNotBlank() && end.isNotBlank() -> "$start–$end"
            start.isNotBlank() -> start
            else -> ""
        }
        val detail = listOf(date, time, room.ifBlank { "教室以学校通知为准" })
            .filter { it.isNotBlank() }
            .joinToString(" · ")
        ReminderNotifications.showClassReminder(
            context = context,
            requestCode = intent.getIntExtra(EXTRA_REQUEST_CODE, 0),
            title = if (lead > 0) "${ReminderPlanner.formatClassLead(lead)}后上课：$course" else "即将上课：$course",
            text = detail,
        )
    }

    companion object {
        const val ACTION_CLASS_REMINDER = "com.slu.campus.action.CLASS_REMINDER"
        const val EXTRA_REQUEST_CODE = "request_code"
        const val EXTRA_COURSE = "course"
        const val EXTRA_ROOM = "room"
        const val EXTRA_START = "start"
        const val EXTRA_END = "end"
        const val EXTRA_LEAD = "lead"
        const val EXTRA_DATE = "date"
    }
}

class DeviceReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val kindKey = intent.getStringExtra(EXTRA_DEVICE_KIND).orEmpty()
        val modeName = intent.getStringExtra(EXTRA_MODE_NAME).orEmpty()
        val deviceSn = intent.getStringExtra(EXTRA_DEVICE_SN).orEmpty()
        val orderId = intent.getStringExtra(EXTRA_ORDER_ID).orEmpty()
        val accountId = intent.getStringExtra(EXTRA_ACCOUNT_ID).orEmpty()
        val projectId = intent.getStringExtra(EXTRA_PROJECT_ID).orEmpty()
        val store = OnlineStore(context.applicationContext)
        fun sameAccount(): Boolean = accountId.isNotBlank() &&
            runCatching { store.loadOnlineState().qzxySession?.userId }.getOrNull() == accountId
        // A delayed broadcast must not clear a newer user's timer or query their wallet.
        if (!sameAccount()) return
        val retryAttempt = intent.getIntExtra(EXTRA_RETRY_ATTEMPT, 0)
        val isRetry = intent.action == ACTION_WATER_SETTLEMENT_RETRY || retryAttempt > 0
        val kind = DeviceKind.entries.firstOrNull { it.key == kindKey } ?: return
        if (!isRetry) {
            if (!ReminderScheduler.matchesDevicePlan(context, intent, kind)) return
            ReminderScheduler.clearFiredDevicePlan(context, kindKey)
            ReminderNotifications.cancelOngoingDeviceStatusByKey(context, kindKey)
        }
        if ((kind == DeviceKind.SHOWER || kind == DeviceKind.DRINKING) &&
            deviceSn.isNotBlank() && orderId.isNotBlank()
        ) {
            val pendingResult = goAsync()
            val appContext = context.applicationContext
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                try {
                    val category = if (kind == DeviceKind.DRINKING) LifeCategory.DRINKING else LifeCategory.SHOWER
                    val amount = withTimeoutOrNull(8_000L) {
                        QzxyBackgroundSettlements.awaitConfirmedAmount(
                            context = appContext,
                            accountId = accountId,
                            projectId = projectId,
                            snCode = deviceSn,
                            orderNo = orderId,
                            attempts = if (isRetry) 3 else 2,
                            delayMs = 1_000L,
                        )
                    }
                    if (!sameAccount()) return@launch
                    if (amount != null) {
                        ReminderNotifications.showWaterFinished(
                            context = appContext,
                            category = category,
                            deviceLabel = modeName.ifBlank { kind.label },
                            amountYuan = amount,
                            orderNo = orderId,
                        )
                    } else if (retryAttempt < MAX_WATER_SETTLEMENT_RETRIES) {
                        scheduleWaterSettlementRetry(
                            context = appContext,
                            kind = kind,
                            displayName = modeName,
                            deviceSn = deviceSn,
                            orderId = orderId,
                            accountId = accountId,
                            projectId = projectId,
                            nextAttempt = retryAttempt + 1,
                        )
                    } else {
                        ReminderNotifications.showWaterAmountPending(
                            context = appContext,
                            category = category,
                            deviceLabel = modeName.ifBlank { kind.label },
                            orderNo = orderId,
                        )
                    }
                } finally {
                    pendingResult.finish()
                }
            }
            return
        }
        ReminderNotifications.showDeviceReminder(
            context = context,
            kindKey = kindKey,
            modeName = modeName,
        )
    }

    private fun scheduleWaterSettlementRetry(
        context: Context,
        kind: DeviceKind,
        displayName: String,
        deviceSn: String,
        orderId: String,
        accountId: String,
        projectId: String,
        nextAttempt: Int,
    ) {
        runCatching {
            val manager = context.getSystemService(AlarmManager::class.java) ?: return
            val intent = Intent(context, DeviceReminderReceiver::class.java).apply {
                action = ACTION_WATER_SETTLEMENT_RETRY
                putExtra(EXTRA_DEVICE_KIND, kind.key)
                putExtra(EXTRA_MODE_NAME, displayName)
                putExtra(EXTRA_DEVICE_SN, deviceSn)
                putExtra(EXTRA_ORDER_ID, orderId)
                putExtra(EXTRA_ACCOUNT_ID, accountId)
                putExtra(EXTRA_PROJECT_ID, projectId)
                putExtra(EXTRA_RETRY_ATTEMPT, nextAttempt)
            }
            val pending = PendingIntent.getBroadcast(
                context,
                WATER_RETRY_REQUEST_BASE + kind.requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            ReminderScheduler.scheduleAlarm(manager, System.currentTimeMillis() + 12_000L, pending)
        }
    }

    companion object {
        const val ACTION_DEVICE_REMINDER = "com.slu.campus.action.DEVICE_REMINDER"
        const val ACTION_WATER_SETTLEMENT_RETRY = "com.slu.campus.action.WATER_SETTLEMENT_RETRY"
        const val EXTRA_DEVICE_KIND = "device_kind"
        const val EXTRA_MODE_NAME = "mode_name"
        const val EXTRA_ACCOUNT_ID = "account_id"
        const val EXTRA_PROJECT_ID = "project_id"
        const val EXTRA_DEVICE_SN = "device_sn"
        const val EXTRA_ORDER_ID = "order_id"
        const val EXTRA_TRIGGER_AT = "trigger_at"
        const val EXTRA_RETRY_ATTEMPT = "retry_attempt"
        const val WATER_RETRY_REQUEST_BASE = 73_000
        const val MAX_WATER_SETTLEMENT_RETRIES = 8
    }
}

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            ReminderNotifications.ensureChannels(context)
            LegacyKeepAliveCleanup.cancel(context)
            ReminderScheduler.restoreAll(context)
            CampusWidgets.refreshAll(context)
        }
    }
}
