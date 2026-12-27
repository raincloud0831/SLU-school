package com.slu.campus.widget

import android.annotation.SuppressLint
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
    const val LEGACY_KEEP_ALIVE_CHANNEL = "slu_keep_alive"
    const val LEGACY_KEEP_ALIVE_NOTIFICATION_ID = 7090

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
        }
    }

    /** Removes the old perpetual keep-alive notification/channel left by previous versions. */
    fun removeLegacyKeepAliveNotification(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(LEGACY_KEEP_ALIVE_NOTIFICATION_ID) }
        runCatching {
            context.getSystemService(NotificationManager::class.java)
                ?.deleteNotificationChannel(LEGACY_KEEP_ALIVE_CHANNEL)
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
            tag = orderNo.trim().takeIf { it.isNotEmpty() },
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
        orderNo: String = "",
    ): Boolean {
        val categoryLabel = if (category == LifeCategory.DRINKING) "喝水" else "洗澡"
        val navTarget = if (category == LifeCategory.DRINKING) NAV_DRINKING else NAV_SHOWER
        val where = deviceLabel.trim().ifBlank { "趣智校园设备" }
        return post(
            context = context,
            id = if (category == LifeCategory.DRINKING) 7351 else 7350,
            channel = CHANNEL_WATER_FINISHED,
            tag = orderNo.trim().takeIf { it.isNotEmpty() },
            title = "${categoryLabel}已结束 · 金额待同步",
            text = "$where 的消费记录仍在结算，请打开应用下拉刷新账单查看实际扣费。",
            navTarget = navTarget,
            highPriority = true,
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
     * Builds a silent ongoing device notification. Countdown uses the native Chronometer while
     * remaining > 0; at zero it switches to a static pending state so it can never show negative
     * time. The progress bar is elapsed/total and is reposted by the live ticker every second.
     */
    fun buildOngoingDeviceStatus(
        context: Context,
        spec: LiveDeviceNotificationSpec,
    ): android.app.Notification? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return@runCatching null
        }
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return@runCatching null
        val channel = manager.getNotificationChannel(CHANNEL_DEVICE_LIVE)
        if (channel == null) ensureChannels(context)
        if (channel?.importance == NotificationManager.IMPORTANCE_NONE) return@runCatching null
        val kind = spec.kind
        val launch = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_NAV_TARGET, spec.navTarget)
        }
        val pending = PendingIntent.getActivity(
            context,
            kind.ongoingId,
            launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_DEVICE_LIVE)
            .setSmallIcon(R.drawable.ic_stat_slu)
            .setContentTitle(spec.title)
            .setContentText(if (spec.expired) "预计已结束，请打开应用刷新状态" else spec.subtitle)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setAutoCancel(false)
            .setSilent(true)
            .setContentIntent(pending)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        if (spec.countDown) {
            // Android owns the seconds display and can remove stale progress after process death.
            val timeout = if (spec.expired) 60_000L else (spec.anchorTimeMs - System.currentTimeMillis()).coerceAtLeast(1L)
            builder.setTimeoutAfter(timeout)
        }
        if (spec.expired) {
            builder.setShowWhen(false)
                .setUsesChronometer(false)
                .setProgress(spec.safeTotalSeconds, spec.safeTotalSeconds, false)
        } else {
            builder.setShowWhen(true)
                .setWhen(spec.anchorTimeMs)
                .setUsesChronometer(true)
            if (spec.countDown) {
                builder.setChronometerCountDown(true)
            }
            if (spec.countDown && spec.safeTotalSeconds > 0) {
                builder.setProgress(spec.safeTotalSeconds, spec.progressElapsedSeconds, false)
            }
        }
        builder.build()
    }.getOrNull()

    @SuppressLint("MissingPermission")
    fun showOngoingDeviceStatus(context: Context, spec: LiveDeviceNotificationSpec): Boolean = runCatching {
        val notification = buildOngoingDeviceStatus(context, spec) ?: return@runCatching false
        NotificationManagerCompat.from(context).notify(spec.kind.ongoingId, notification)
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
        tag: String? = null,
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
            .setOnlyAlertOnce(tag != null)
            .setContentIntent(pending)
            .setPriority(if (highPriority) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .build()
        manager.notify(tag, id, notification)
        true
    }.getOrDefault(false)
}
