package com.slu.campus.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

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
            title = if (lead > 0) "$lead 分钟后上课：$course" else "即将上课：$course",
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
        ReminderScheduler.clearFiredDevicePlan(context, kindKey)
        ReminderNotifications.cancelOngoingDeviceStatusByKey(context, kindKey)
        ReminderNotifications.showDeviceReminder(
            context = context,
            kindKey = kindKey,
            modeName = intent.getStringExtra(EXTRA_MODE_NAME).orEmpty(),
        )
    }

    companion object {
        const val ACTION_DEVICE_REMINDER = "com.slu.campus.action.DEVICE_REMINDER"
        const val EXTRA_DEVICE_KIND = "device_kind"
        const val EXTRA_MODE_NAME = "mode_name"
    }
}

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            ReminderNotifications.ensureChannels(context)
            ReminderScheduler.restoreClassAlarms(context)
            ReminderScheduler.restoreDeviceAlarms(context)
            LibraryReminderScheduler.restore(context)
            CampusWidgets.refreshAll(context)
        }
    }
}
