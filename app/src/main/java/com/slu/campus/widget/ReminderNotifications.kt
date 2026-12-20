package com.slu.campus.widget

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.slu.campus.MainActivity
import com.slu.campus.R
import com.slu.campus.domain.formatCentsYuan

enum class DeviceKind(
    val key: String,
    val requestCode: Int,
    val notificationId: Int,
    val label: String,
) {
    WASHER("washer", 7201, 7301, "洗衣机"),
    HAIRDRYER("hairdryer", 7202, 7302, "吹风机"),
}

/** Local notification channels and posts. All notification failures are swallowed (best effort). */
object ReminderNotifications {
    const val CHANNEL_CLASS = "slu_class_reminders"
    const val CHANNEL_DEVICE = "slu_device_reminders"
    const val CHANNEL_BALANCE = "slu_balance_reminders"
    const val CHANNEL_LIBRARY = "slu_library_reminders"

    const val EXTRA_NAV_TARGET = "slu_nav_target"
    const val NAV_TIMETABLE = "timetable"
    const val NAV_WASHER = "washer"
    const val NAV_HAIRDRYER = "hairdryer"
    const val NAV_YKT = "ykt"
    const val NAV_LIBRARY = "library"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_CLASS, "上课提醒", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "根据当前周课表，在课程开始前提醒"
                },
            )
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_DEVICE, "洗衣与吹风提醒", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "洗衣或吹风预计结束时提醒打开 App 确认"
                },
            )
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_BALANCE, "一卡通余额提醒", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "校园一卡通大钱包余额低于设定值时提醒"
                },
            )
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_LIBRARY, "图书到期提醒", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "图书即将到期或已超期时提醒（基于最近一次同步的借阅数据）"
                },
            )
        }
    }

    fun showClassReminder(context: Context, requestCode: Int, title: String, text: String): Boolean =
        post(
            context = context,
            id = 8000 + (requestCode and 0x3fff),
            channel = CHANNEL_CLASS,
            title = title,
            text = text,
            navTarget = NAV_TIMETABLE,
            highPriority = true,
        )

    fun showDeviceReminder(context: Context, kindKey: String, modeName: String): Boolean {
        val kind = DeviceKind.entries.firstOrNull { it.key == kindKey } ?: return false
        val mode = modeName.trim().ifBlank { "本次服务" }
        val navTarget = when (kind) {
            DeviceKind.WASHER -> NAV_WASHER
            DeviceKind.HAIRDRYER -> NAV_HAIRDRYER
        }
        return post(
            context = context,
            id = kind.notificationId,
            channel = CHANNEL_DEVICE,
            title = "${kind.label}预计已结束",
            text = "「$mode」按套餐时长预计已结束，请打开 SLU 校园通查看设备状态和实际扣费。",
            navTarget = navTarget,
        )
    }

    fun showLowBalance(context: Context, walletCents: Long, thresholdYuan: Int): Boolean =
        post(
            context = context,
            id = 7401,
            channel = CHANNEL_BALANCE,
            title = "一卡通余额偏低",
            text = "大钱包余额 ${formatCentsYuan(walletCents)}，低于设定的 ${formatCentsYuan(thresholdYuan * 100L)}，记得及时充值。",
            navTarget = NAV_YKT,
        )

    fun showLibraryDue(context: Context, count: Int, text: String): Boolean =
        post(
            context = context,
            id = 7501,
            channel = CHANNEL_LIBRARY,
            title = if (count == 1) "有 1 本图书即将到期或已超期" else "有 $count 本图书即将到期或已超期",
            text = text,
            navTarget = NAV_LIBRARY,
        )

    private fun post(
        context: Context,
        id: Int,
        channel: String,
        title: String,
        text: String,
        navTarget: String? = null,
        highPriority: Boolean = false,
    ): Boolean = runCatching {
        ensureChannels(context)
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return@runCatching false
        val launch = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (!navTarget.isNullOrBlank()) putExtra(EXTRA_NAV_TARGET, navTarget)
        }
        val pending = PendingIntent.getActivity(
            context,
            id,
            launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_slu)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(pending)
            .setPriority(if (highPriority) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .build()
        manager.notify(id, notification)
        true
    }.getOrDefault(false)
}
