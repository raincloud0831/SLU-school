package com.slu.campus.widget

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * Lightweight foreground service that keeps the app process alive for local class/device alarms.
 * It does not hold a wake lock and performs no polling; all timing still comes from AlarmManager.
 * Swiping the task away or swiping the notification does not stop it. Disabling the setting or an
 * explicit Android "Force stop" does.
 */
class CampusKeepAliveService : Service() {
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!KeepAliveHelper.isKeepAliveEnabled(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        val started = runCatching {
            ReminderNotifications.ensureChannels(this)
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            }
            ServiceCompat.startForeground(
                this,
                KEEP_ALIVE_NOTIFICATION_ID,
                ReminderNotifications.buildKeepAliveNotification(this),
                type,
            )
            true
        }.getOrDefault(false)
        if (!started) {
            stopSelf()
            return START_NOT_STICKY
        }
        // The OS may have killed the process since the last foreground start; rebuild alarms from
        // the persisted plans before returning sticky.
        runCatching { ReminderScheduler.restoreAll(this) }
        KeepAliveScheduler.scheduleHeartbeat(this)
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (KeepAliveHelper.isKeepAliveEnabled(this)) {
            KeepAliveScheduler.scheduleRestart(this, 1_500L)
            KeepAliveScheduler.scheduleHeartbeat(this)
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        if (KeepAliveHelper.isKeepAliveEnabled(this)) {
            KeepAliveScheduler.scheduleRestart(this, 2_000L)
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val KEEP_ALIVE_NOTIFICATION_ID = 7090

        fun sync(context: Context, enabled: Boolean) {
            val appContext = context.applicationContext
            if (!enabled) {
                KeepAliveScheduler.cancelAll(appContext)
                runCatching { appContext.stopService(Intent(appContext, CampusKeepAliveService::class.java)) }
                return
            }
            KeepAliveScheduler.scheduleHeartbeat(appContext)
            runCatching {
                ContextCompat.startForegroundService(appContext, Intent(appContext, CampusKeepAliveService::class.java))
            }
        }

        fun startIfEnabled(context: Context) {
            sync(context, KeepAliveHelper.isKeepAliveEnabled(context))
        }
    }
}
