package com.slu.campus.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

/** Battery-optimization and OEM background-permission helpers used by the Alerts screen. */
object KeepAliveHelper {
    /** ROM-specific steps that genuinely matter because some vendors treat recents-swipe as force-stop. */
    fun backgroundPolicyHint(context: Context): String = when (Build.MANUFACTURER.orEmpty().lowercase()) {
        "oneplus", "oppo", "realme" ->
            "OnePlus / OPPO / realme：系统会把上滑移除最近任务当作强行停止，提醒闹钟可能被清除。请打开最近任务锁定本应用，并在「自启动 / 后台运行」中允许本应用。"
        "xiaomi", "redmi", "poco" ->
            "小米 / Redmi / POCO：在最近任务中长按本应用卡片并锁定，在「自启动」中允许本应用，并将省电策略设为「无限制」。"
        "huawei", "honor" ->
            "华为 / 荣耀：在最近任务中下拉或长按本应用卡片锁定，并在「应用启动管理」中关闭自动管理，允许自启动和后台活动。"
        "vivo", "iqoo" ->
            "vivo / iQOO：在最近任务中点击本应用卡片菜单并锁定，在「后台耗电管理」中允许后台高耗电运行。"
        else ->
            "请在系统设置中允许本应用自启动与后台运行，并在最近任务中锁定本应用，避免系统把移除任务视为强行停止。"
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val manager = context.getSystemService(PowerManager::class.java) ?: return false
        return runCatching { manager.isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(false)
    }

    fun requestIgnoreBatteryOptimizations(context: Context): Boolean {
        if (isIgnoringBatteryOptimizations(context)) {
            val list = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            return startFirst(context, listOf(list))
        }
        val direct = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}"),
        )
        return startFirst(context, listOf(direct)) || openAppDetails(context)
    }

    /**
     * Opens the vendor's auto-start / background-management screen when it is publicly resolvable.
     * Different ROM versions move these activities frequently, so every lookup falls back to the
     * standard app-details page which is available on every device.
     */
    fun openManufacturerBackgroundSettings(context: Context): Boolean {
        val candidates = when (Build.MANUFACTURER.orEmpty().lowercase()) {
            "xiaomi", "redmi", "poco" -> listOf(
                component("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
                component("com.miui.securitycenter", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity"),
            )
            "huawei", "honor" -> listOf(
                component("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                component("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
                component("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            )
            "oppo", "realme", "oneplus" -> listOf(
                component("com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity"),
                component("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
                component("com.oplus.safecenter", "com.oplus.safecenter.powermanager.BatterySettings"),
                component("com.coloros.safecenter", "com.coloros.powermanager.fuelgaue.PowerUsageModelActivity"),
            )
            "vivo", "iqoo" -> listOf(
                component("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
                component("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
                component("com.iqoo.secure", "com.iqoo.secure.MainActivity"),
            )
            "meizu" -> listOf(
                component("com.meizu.safe", "com.meizu.safe.security.SHOW_APPSEC"),
            )
            "samsung" -> listOf(
                component("com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity"),
                component("com.samsung.android.sm", "com.samsung.android.sm.ui.battery.BatteryActivity"),
            )
            else -> emptyList()
        }
        return startFirst(context, candidates) || openAppDetails(context)
    }

    fun openAppDetails(context: Context): Boolean = startFirst(
        context,
        listOf(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))),
    )

    private fun component(packageName: String, className: String): Intent =
        Intent().setComponent(ComponentName(packageName, className))

    private fun startFirst(context: Context, intents: List<Intent>): Boolean {
        for (intent in intents) {
            val started = runCatching {
                if (intent.resolveActivity(context.packageManager) == null) return@runCatching false
                context.startActivity(Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            }.getOrDefault(false)
            if (started) return true
        }
        return false
    }
}

/** One-time cleanup for the perpetual keep-alive service/alarms shipped in v1.3.0 and earlier. */
object LegacyKeepAliveCleanup {
    private const val OLD_SERVICE = "com.slu.campus.widget.CampusKeepAliveService"
    private const val OLD_RECEIVER = "com.slu.campus.widget.KeepAliveReceiver"

    fun cancel(context: Context) {
        val appContext = context.applicationContext
        ReminderNotifications.removeLegacyKeepAliveNotification(appContext)
        runCatching { appContext.stopService(Intent().setClassName(appContext.packageName, OLD_SERVICE)) }
        runCatching {
            val manager = appContext.getSystemService(AlarmManager::class.java) ?: return@runCatching
            listOf(
                "com.slu.campus.action.KEEP_ALIVE_HEARTBEAT" to 7901,
                "com.slu.campus.action.KEEP_ALIVE_RESTART" to 7902,
            ).forEach { (action, requestCode) ->
                val pending = PendingIntent.getBroadcast(
                    appContext,
                    requestCode,
                    Intent().setClassName(appContext.packageName, OLD_RECEIVER).setAction(action),
                    PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
                ) ?: return@forEach
                manager.cancel(pending)
                pending.cancel()
            }
        }
    }
}
