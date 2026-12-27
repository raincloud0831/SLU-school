package com.slu.campus.widget

import com.slu.campus.online.WasherStatus

/** All data needed to render one ongoing device notification at a point in time. */
data class LiveDeviceNotificationSpec(
    val kind: DeviceKind,
    val title: String,
    val subtitle: String,
    val anchorTimeMs: Long,
    val countDown: Boolean,
    val totalSeconds: Int,
    val remainingSeconds: Int,
    val navTarget: String,
) {
    val safeTotalSeconds: Int get() = totalSeconds.coerceAtLeast(0)
    val safeRemainingSeconds: Int get() = remainingSeconds.coerceIn(0, safeTotalSeconds.coerceAtLeast(0))

    /** Countdown reached zero: render a static pending state instead of a negative Chronometer. */
    val expired: Boolean get() = countDown && safeTotalSeconds > 0 && remainingSeconds <= 0

    /** Unknown durations and already-finished orders can be shown, but never host the service. */
    fun canHostCountdown(nowMs: Long): Boolean =
        countDown && safeRemainingSeconds > 0 && anchorTimeMs > nowMs

    /** Progress is elapsed time, so it grows from 0 to total as the countdown approaches zero. */
    val progressElapsedSeconds: Int
        get() {
            val total = safeTotalSeconds
            if (!countDown || total <= 0) return 0
            return (total - safeRemainingSeconds).coerceIn(0, total)
        }
}

/** Whole seconds shown by the countdown/progress; never negative even after the deadline. */
internal fun remainingSecondsUntil(endAtMs: Long, nowMs: Long): Int {
    val remainingMs = endAtMs - nowMs
    if (remainingMs <= 0L) return 0
    return ((remainingMs + 999L) / 1000L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
}

/**
 * Only the owner's active washer order may drive a live countdown. Non-owner or finished orders
 * return null so another student's wash can never be shown as "my" remaining time.
 */
internal fun washerLiveEndAtMs(status: WasherStatus?, refreshedAtMs: Long?): Long? {
    if (status == null || !status.isRunning || status.remainingSeconds <= 0 || refreshedAtMs == null) return null
    return refreshedAtMs + status.remainingSeconds * 1000L
}

/** Align progress redraws with the deadline. System chronometers handle the seconds in between. */
internal fun nextLiveStatusTickDelayMs(
    deadlines: List<Long>,
    nowMs: Long,
    intervalMs: Long = 1_000L,
): Long? {
    val soonest = deadlines.filter { it > nowMs }.minOrNull() ?: return null
    val toBoundary = (soonest - nowMs) % intervalMs
    return (if (toBoundary == 0L) intervalMs else toBoundary) + 20L
}
