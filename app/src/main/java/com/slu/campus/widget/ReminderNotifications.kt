package com.slu.campus.widget

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.slu.campus.MainActivity
import com.slu.campus.R
import com.slu.campus.domain.formatCentsYuan
import com.slu.campus.domain.formatMoney
import com.slu.campus.online.LifeCategory

enum class DeviceKind(
    val key: String,
    val requestCode: Int,
    val notificationId: Int,
    val ongoingId: Int,
    val label: String,
) {
    WASHER("washer", 7201, 7301, 7601, "洗衣机"),
    HAIRDRYER("hairdryer", 7202, 7302, 7602, "吹风机"),
    SHOWER("shower", 7203, 7303, 7603, "热水器"),
    DRINKING("drinking", 7204, 7304, 7604, "饮水机"),
}

/** Local notification channels and posts. All notification failures are swallowed (best effort). */
object ReminderNotifications {
    const val CHANNEL_CLASS = "slu_class_reminders"
    const val CHANNEL_DEVICE = "slu_device_reminders"
    const val CHANNEL_DEVICE_LIVE = "slu_device_live_status"
    const val CHANNEL_BALANCE = "slu_balance_reminders"
    const val CHANNEL_LIBRARY = "slu_library_reminders"
    const val CHANNEL_WATER_FINISHED = "slu_water_finished"
    const val CHANNEL_KEEP_ALIVE = "slu_keep_alive"

    const val EXTRA_NAV_TARGET = "slu_nav_target"
    const val NAV_TIMETABLE = "timetable"
    const val NAV_WASHER = "washer"
    const val NAV_HAIRDRYER = "hairdryer"
    const val NAV_SHOWER = "shower"
    const val NAV_DRINKING = "drinking"
    const val NAV_LIFE = "life"
    const val NAV_ADD_DEVICE = "add_device"
    const val NAV_YKT = "ykt"
    const val NAV_LIBRARY = "library"
    const val NAV_ALERTS = "alerts"
    const val NAV_EXAMS = "exams"
    const val NAV_GRADES = "grades"
    const val NAV_DORM = "dorm"

    fun canScheduleExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val manager = context.getSystemService(AlarmManager::class.java) ?: return false
        return runCatching { manager.canScheduleExactAlarms() }.getOrDefault(false)
    }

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
                NotificationChannel(CHANNEL_DEVICE, "洗衣与吹风提醒", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "洗衣或吹风预计结束时提醒打开 App 确认"
                },
            )
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_DEVICE_LIVE, "设备运行实时倒计时", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "洗衣机、吹风机或热水器进行中时，在状态栏静默常驻显示剩余/已用时间"
                    setSound(null, null)
                    enableVibration(false)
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
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_WATER_FINISHED, "用水结束与消费提醒", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "洗澡或喝水结束后，提示本次实际消费金额"
                },
            )
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_KEEP_ALIVE, "后台提醒服务", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "保持课前提醒与设备结束提醒在后台可靠送达"
                    setShowBadge(false)
                    setSound(null, null)
                    enableVibration(false)
                },
            )
        }
    }

    fun showClassReminder(context: Context, requestCode: Int, title: String, text: String): Boolean =
        post(
            context = context,
            id = 8000 + (requestCode and 0x0fffffff),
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
            DeviceKind.SHOWER -> NAV_SHOWER
            DeviceKind.DRINKING -> NAV_DRINKING
        }
        return post(
            context = context,
            id = kind.notificationId,
            channel = CHANNEL_DEVICE,
            title = "${kind.label}预计已结束",
            text = "「$mode」按套餐时长预计已结束，请打开 SLU 校园通查看设备状态和实际扣费。",
            navTarget = navTarget,
            highPriority = true,
        )
    }

    fun showWaterFinished(
        context: Context,
        category: LifeCategory,
        deviceLabel: String,
        amountYuan: Double,
        orderNo: String = "",
    ): Boolean {
        val categoryLabel = when (category) {
            LifeCategory.SHOWER -> "洗澡"
            LifeCategory.DRINKING -> "喝水"
            LifeCategory.WASHER -> "洗衣"
            LifeCategory.HAIR_DRYER -> "吹风"
        }
        val navTarget = when (category) {
            LifeCategory.SHOWER -> NAV_SHOWER
            LifeCategory.DRINKING -> NAV_DRINKING
            LifeCategory.WASHER -> NAV_WASHER
            LifeCategory.HAIR_DRYER -> NAV_HAIRDRYER
        }
        val amountText = "¥${formatMoney(amountYuan)}"
        val where = deviceLabel.trim().ifBlank { "趣智校园设备" }
        val orderText = orderNo.trim().takeIf { it.isNotBlank() }?.let { " · 订单 $it" }.orEmpty()
        val notificationId = if (category == LifeCategory.DRINKING) 7351 else 7350
        return post(
            context = context,
            id = notificationId,
            channel = CHANNEL_WATER_FINISHED,
            title = "${categoryLabel}已结束 · 本次消费 $amountText",
            text = "$where 实际扣费 $amountText$orderText，金额以趣智校园账单为准。",
            navTarget = navTarget,
            highPriority = true,
        )
    }

    /** Used only after automatic-stop amount retries are exhausted; never claims a fake ¥0.00. */
    fun showWaterAmountPending(
        context: Context,
        category: LifeCategory,
        deviceLabel: String,
    ): Boolean {
        val categoryLabel = if (category == LifeCategory.DRINKING) "喝水" else "洗澡"
        val navTarget = if (category == LifeCategory.DRINKING) NAV_DRINKING else NAV_SHOWER
        val where = deviceLabel.trim().ifBlank { "趣智校园设备" }
        return post(
            context = context,
            id = if (category == LifeCategory.DRINKING) 7351 else 7350,
            channel = CHANNEL_WATER_FINISHED,
            title = "${categoryLabel}已结束 · 金额待同步",
            text = "$where 的消费记录仍在结算，请打开应用下拉刷新账单查看实际扣费。",
            navTarget = navTarget,
            highPriority = true,
        )
    }

    /** Persistent low-priority notification required by the foreground keep-alive service. */
    fun buildKeepAliveNotification(context: Context): android.app.Notification {
        ensureChannels(context)
        val launch = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_NAV_TARGET, NAV_ALERTS)
        }
        val pending = PendingIntent.getActivity(
            context,
            7090,
            launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(context, CHANNEL_KEEP_ALIVE)
            .setSmallIcon(R.drawable.ic_stat_slu)
            .setContentTitle("SLU 校园通后台提醒运行中")
            .setContentText("正在守护课前、设备结束与用水消费提醒，点击管理后台保活")
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(pending)
            .build()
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

    fun cancelLibraryDue(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(7501) }
    }

    fun showTestNotification(context: Context): Boolean =
        post(
            context = context,
            id = 7999,
            channel = CHANNEL_CLASS,
            title = "SLU 校园通 · 通知测试正常",
            text = "本地提醒通道工作正常，点击本通知可直接回到应用。",
            navTarget = NAV_ALERTS,
            highPriority = true,
        )

    /**
     * Posts a silent ongoing status-bar notification with native system Chronometer countdown
     * (or elapsed timer for open-ended shower sessions) and optional progress bar.
     */
    fun showOngoingDeviceStatus(
        context: Context,
        kind: DeviceKind,
        title: String,
        subtitle: String,
        anchorTimeMs: Long,
        countDown: Boolean,
        totalSeconds: Int,
        remainingSeconds: Int,
        navTarget: String,
    ): Boolean = runCatching {
        ensureChannels(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return@runCatching false
        }
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return@runCatching false
        val launch = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_NAV_TARGET, navTarget)
        }
        val pending = PendingIntent.getActivity(
            context,
            kind.ongoingId,
            launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_DEVICE_LIVE)
            .setSmallIcon(R.drawable.ic_stat_slu)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setAutoCancel(false)
            .setSilent(true)
            .setShowWhen(true)
            .setWhen(anchorTimeMs)
            .setUsesChronometer(true)
            .setContentIntent(pending)
            .setPriority(NotificationCompat.PRIORITY_LOW)
        if (countDown && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            builder.setChronometerCountDown(true)
        }
        if (countDown && totalSeconds > 0) {
            val elapsed = (totalSeconds - remainingSeconds).coerceIn(0, totalSeconds)
            builder.setProgress(totalSeconds, elapsed, false)
        }
        manager.notify(kind.ongoingId, builder.build())
        true
    }.getOrDefault(false)

    fun cancelOngoingDeviceStatus(context: Context, kind: DeviceKind) {
        runCatching { NotificationManagerCompat.from(context).cancel(kind.ongoingId) }
    }

    fun cancelOngoingDeviceStatusByKey(context: Context, kindKey: String) {
        DeviceKind.entries.firstOrNull { it.key == kindKey }?.let { cancelOngoingDeviceStatus(context, it) }
    }

    fun cancelAllOngoingDeviceStatuses(context: Context) {
        DeviceKind.entries.forEach { cancelOngoingDeviceStatus(context, it) }
    }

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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return@runCatching false
        }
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
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .setPriority(if (highPriority) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .build()
        manager.notify(id, notification)
        true
    }.getOrDefault(false)
}
