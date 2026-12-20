package com.slu.campus.domain

import java.util.Locale
import java.math.BigDecimal
import kotlin.math.abs

fun formatMoney(value: Double): String = String.format(Locale.CHINA, "%.2f", value)

fun formatYuan(value: Double): String = "¥${formatMoney(value)}"

/** Formats integer cents (as returned by the campus-card API) without floating point rounding. */
fun formatCentsYuan(cents: Long): String = "¥${BigDecimal.valueOf(cents, 2).toPlainString()}"

fun formatSignedMoney(value: Double): String {
    val sign = if (value >= 0) "+" else "-"
    return sign + formatMoney(abs(value))
}

fun formatClock(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    val hours = safe / 3600
    val minutes = (safe % 3600) / 60
    val seconds = safe % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(Locale.US, hours, minutes, seconds)
    } else {
        "%02d:%02d".format(Locale.US, minutes, seconds)
    }
}

fun greetingForHour(hour: Int): String = when {
    hour < 6 -> "夜深了"
    hour < 12 -> "上午好"
    hour < 18 -> "下午好"
    else -> "晚上好"
}

fun formatMonthDay(month: Int, day: Int): String = "${month}月${day}日"
