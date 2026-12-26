package com.slu.campus.widget

import android.app.Service
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationManagerCompat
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
    private var currentSpec: LiveDeviceNotificationSpec? = null
    private var foregroundKindKey: String? = null

    private val ticker = object : Runnable {
        override fun run() {
            val spec = currentSpec ?: return
            if (!spec.countDown || spec.safeTotalSeconds <= 0) return
            val now = System.currentTimeMillis()
            val remaining = remainingSecondsUntil(spec.anchorTimeMs, now)
            if (remaining <= 0) {
                // Never repost a Chronometer with a past deadline (which would count into negatives).
                runCatching { NotificationManagerCompat.from(this@DeviceLiveStatusService).cancel(spec.kind.ongoingId) }
                stopSelf()
                return
            }
            val updated = spec.copy(remainingSeconds = remaining)
            currentSpec = updated
            val notification = ReminderNotifications.buildOngoingDeviceStatus(this@DeviceLiveStatusService, updated)
            val canPost = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    this@DeviceLiveStatusService,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED
            if (notification != null && canPost) {
                runCatching {
                    NotificationManagerCompat.from(this@DeviceLiveStatusService).notify(spec.kind.ongoingId, notification)
                }
            }
            val delayMs = nextLiveStatusTickDelayMs(listOf(spec.anchorTimeMs), now) ?: return
            handler.postDelayed(this, delayMs)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val spec = intent?.let(::readSpec)
        if (intent == null || intent.action == ACTION_STOP || spec == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        val notification = ReminderNotifications.buildOngoingDeviceStatus(this, spec)
        if (notification == null) {
            runningKindKey = null
            stopSelf()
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
            runningKindKey = null
            stopSelf()
            return START_NOT_STICKY
        }
        handler.removeCallbacks(ticker)
        currentSpec = spec
        foregroundKindKey = spec.kind.key
        runningKindKey = spec.kind.key
        if (spec.countDown && spec.safeTotalSeconds > 0 && spec.remainingSeconds > 0) {
            val delayMs = nextLiveStatusTickDelayMs(listOf(spec.anchorTimeMs), System.currentTimeMillis()) ?: 1000L
            handler.postDelayed(ticker, delayMs)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        currentSpec = null
        if (runningKindKey == foregroundKindKey) runningKindKey = null
        foregroundKindKey = null
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun readSpec(intent: Intent): LiveDeviceNotificationSpec? {
        if (intent.action != ACTION_START) return null
        val kind = DeviceKind.entries.firstOrNull { it.key == intent.getStringExtra(EXTRA_KIND) } ?: return null
        return LiveDeviceNotificationSpec(
            kind = kind,
            title = intent.getStringExtra(EXTRA_TITLE).orEmpty(),
            subtitle = intent.getStringExtra(EXTRA_SUBTITLE).orEmpty(),
            anchorTimeMs = intent.getLongExtra(EXTRA_ANCHOR, 0L),
            countDown = intent.getBooleanExtra(EXTRA_COUNT_DOWN, false),
            totalSeconds = intent.getIntExtra(EXTRA_TOTAL, 0),
            remainingSeconds = intent.getIntExtra(EXTRA_REMAINING, 0),
            navTarget = intent.getStringExtra(EXTRA_NAV).orEmpty(),
        )
    }

    companion object {
        private const val ACTION_START = "com.slu.campus.action.DEVICE_LIVE_START"
        private const val ACTION_STOP = "com.slu.campus.action.DEVICE_LIVE_STOP"
        private const val EXTRA_KIND = "kind"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_SUBTITLE = "subtitle"
        private const val EXTRA_ANCHOR = "anchor"
        private const val EXTRA_COUNT_DOWN = "count_down"
        private const val EXTRA_TOTAL = "total"
        private const val EXTRA_REMAINING = "remaining"
        private const val EXTRA_NAV = "nav"

        @Volatile
        private var runningKindKey: String? = null

        /** Promotes the currently active device notification to foreground, or stops if none. */
        fun sync(context: Context, host: LiveDeviceNotificationSpec?) {
            val appContext = context.applicationContext
            if (host == null) {
                stop(appContext)
                return
            }
            if (runningKindKey == host.kind.key) return
            val intent = Intent(appContext, DeviceLiveStatusService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_KIND, host.kind.key)
                putExtra(EXTRA_TITLE, host.title)
                putExtra(EXTRA_SUBTITLE, host.subtitle)
                putExtra(EXTRA_ANCHOR, host.anchorTimeMs)
                putExtra(EXTRA_COUNT_DOWN, host.countDown)
                putExtra(EXTRA_TOTAL, host.totalSeconds)
                putExtra(EXTRA_REMAINING, host.remainingSeconds)
                putExtra(EXTRA_NAV, host.navTarget)
            }
            runCatching { ContextCompat.startForegroundService(appContext, intent) }
        }

        fun stop(context: Context) {
            runningKindKey = null
            runCatching {
                context.applicationContext.stopService(Intent(context.applicationContext, DeviceLiveStatusService::class.java))
            }
        }
    }
}
