package com.slu.campus.widget

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * Short-lived foreground service that exists only while one of THIS account's devices is actively
 * running and has a live status notification. It updates that same notification (never adding a
 * second permanent "keep alive" notice) and stops itself as soon as the last countdown expires or
 * the device is ended. Idle devices, other users' orders, and logged-out states never start it.
 */
class DeviceLiveStatusService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var active = emptyList<LiveDeviceNotificationSpec>()

    private val ticker = object : Runnable {
        override fun run() {
            // A stop or logout may already have been requested on the main thread.
            if (running !== active) return
            val now = System.currentTimeMillis()
            val remaining = active.filter { it.canHostCountdown(now) }
            for (spec in active) {
                if (spec !in remaining) ReminderNotifications.cancelOngoingDeviceStatus(this@DeviceLiveStatusService, spec.kind)
            }
            if (remaining.isEmpty()) {
                stopSelf()
                return
            }
            active = remaining
            running = active
            for (spec in active) {
                val updated = spec.copy(remainingSeconds = remainingSecondsUntil(spec.anchorTimeMs, now))
                if (!ReminderNotifications.showOngoingDeviceStatus(this@DeviceLiveStatusService, updated)) {
                    stopSelf()
                    return
                }
            }
            scheduleProgressUpdate()
        }
    }

    private fun scheduleProgressUpdate() {
        // System chronometers update every second. Only redraw the progress bars periodically.
        val delay = nextLiveStatusTickDelayMs(active.map { it.anchorTimeMs }, System.currentTimeMillis(), PROGRESS_INTERVAL_MS)
        handler.postDelayed(ticker, delay ?: 1L)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        handler.removeCallbacks(ticker)
        val now = System.currentTimeMillis()
        val extras = intent?.takeIf { it.action == ACTION_START }?.extras
        val specs = buildList {
            extras?.let(::readSpec)?.let(::add)
            DeviceKind.entries.forEach { kind -> extras?.getBundle(kind.key)?.let(::readSpec)?.let(::add) }
        }.filter { it.canHostCountdown(now) }
        // The longest countdown remains the foreground host as shorter orders finish.
        val spec = specs.firstOrNull()
        val notification = spec?.let { ReminderNotifications.buildOngoingDeviceStatus(this, it) }
        if (spec == null || notification == null) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        val started = runCatching {
            ServiceCompat.startForeground(this, spec.kind.ongoingId, notification, type)
            true
        }.getOrDefault(false)
        if (!started) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        // Switching the foreground ID can remove the previous host notification.
        specs.drop(1).forEach { ReminderNotifications.showOngoingDeviceStatus(this, it) }
        active = specs
        running = active
        scheduleProgressUpdate()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        if (running === active) running = emptyList()
        active = emptyList()
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun readSpec(intent: Bundle): LiveDeviceNotificationSpec? {
        val kind = DeviceKind.entries.firstOrNull { it.key == intent.getString(EXTRA_KIND) } ?: return null
        return LiveDeviceNotificationSpec(
            kind = kind,
            title = intent.getString(EXTRA_TITLE).orEmpty(),
            subtitle = intent.getString(EXTRA_SUBTITLE).orEmpty(),
            anchorTimeMs = intent.getLong(EXTRA_ANCHOR, 0L),
            countDown = intent.getBoolean(EXTRA_COUNT_DOWN, false),
            totalSeconds = intent.getInt(EXTRA_TOTAL, 0),
            remainingSeconds = intent.getInt(EXTRA_REMAINING, 0),
            navTarget = intent.getString(EXTRA_NAV).orEmpty(),
        )
    }

    companion object {
        private const val ACTION_START = "com.slu.campus.action.DEVICE_LIVE_START"
        private const val PROGRESS_INTERVAL_MS = 15_000L
        private const val EXTRA_KIND = "kind"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_SUBTITLE = "subtitle"
        private const val EXTRA_ANCHOR = "anchor"
        private const val EXTRA_COUNT_DOWN = "count_down"
        private const val EXTRA_TOTAL = "total"
        private const val EXTRA_REMAINING = "remaining"
        private const val EXTRA_NAV = "nav"

        @Volatile
        private var running = emptyList<LiveDeviceNotificationSpec>()

        private fun LiveDeviceNotificationSpec.extras() = Bundle().apply {
            putString(EXTRA_KIND, kind.key)
            putString(EXTRA_TITLE, title)
            putString(EXTRA_SUBTITLE, subtitle)
            putLong(EXTRA_ANCHOR, anchorTimeMs)
            putBoolean(EXTRA_COUNT_DOWN, countDown)
            putInt(EXTRA_TOTAL, totalSeconds)
            putInt(EXTRA_REMAINING, remainingSeconds)
            putString(EXTRA_NAV, navTarget)
        }

        fun sync(context: Context, host: LiveDeviceNotificationSpec?) = syncActive(context, listOfNotNull(host))

        internal fun activeCountdown(kind: DeviceKind): LiveDeviceNotificationSpec? =
            running.firstOrNull { it.kind == kind && it.canHostCountdown(System.currentTimeMillis()) }

        internal fun syncActive(context: Context, specs: List<LiveDeviceNotificationSpec>) {
            val appContext = context.applicationContext
            val now = System.currentTimeMillis()
            val active = specs.filter { it.canHostCountdown(now) }.sortedByDescending { it.anchorTimeMs }
            val host = active.firstOrNull() ?: return stop(appContext)
            val current = running.filter { it.canHostCountdown(now) }
            val unchanged = current.size == active.size && current.zip(active).all { (old, next) ->
                old.copy(remainingSeconds = next.remainingSeconds) == next
            }
            if (unchanged) return
            val intent = Intent(appContext, DeviceLiveStatusService::class.java).apply {
                action = ACTION_START
                putExtras(host.extras())
                active.drop(1).forEach { putExtra(it.kind.key, it.extras()) }
            }
            runCatching { ContextCompat.startForegroundService(appContext, intent) }
        }

        fun stop(context: Context) {
            running = emptyList()
            runCatching {
                context.applicationContext.stopService(Intent(context.applicationContext, DeviceLiveStatusService::class.java))
            }
        }
    }
}
