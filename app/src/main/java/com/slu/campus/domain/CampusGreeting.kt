package com.slu.campus.domain

import com.slu.campus.data.AppearanceConfig
import com.slu.campus.data.Vacation
import java.time.DayOfWeek
import java.time.LocalDate

// State Council holiday schedules, 2026 and 2027. MMDD ranges include the days off
// around the festival. Never extrapolate lunar dates from another Gregorian year.
private fun festival(year: Int, day: Int): String? = when {
    day == 101 -> "元旦快乐"
    year in 2026..2027 && day in 102..103 -> "新年好"
    year == 2026 && day == 216 || year == 2027 && day == 205 -> "除夕安康"
    year == 2026 && day in 215..223 || year == 2027 && day in 206..213 -> "新春快乐"
    year == 2026 && day in 404..406 || year == 2027 && day in 403..405 -> "清明安康"
    day in 501..502 || year in 2026..2027 && day in 503..505 -> "五一快乐"
    year == 2026 && day in 619..621 || year == 2027 && day == 609 -> "端午安康"
    year == 2026 && day in 925..927 || year == 2027 && day == 915 -> "中秋快乐"
    day in 1001..1003 || year in 2026..2027 && day in 1004..1007 -> "国庆快乐"
    else -> null
}

private val makeupDays = setOf(
    20260104, 20260214, 20260228, 20260509, 20260920, 20261010,
    20270131, 20270214, 20270508, 20270926, 20271009,
)

// SLU 2026–27 calendar. Summer ends here conservatively pending the next registration notice.
internal val defaultWinter = Vacation(LocalDate.of(2027, 1, 18), LocalDate.of(2027, 2, 20))
internal val defaultSummer = Vacation(LocalDate.of(2027, 7, 12), LocalDate.of(2027, 8, 25))

internal fun campusGreeting(date: LocalDate, hour: Int, hasClass: Boolean, appearance: AppearanceConfig): String {
    val day = date.monthValue * 100 + date.dayOfMonth
    festival(date.year, day)?.let { return it }
    val ordinary = when (hour) {
        in 6..8 -> "早上好"
        in 11..12 -> "中午好"
        in 22..23 -> "晚安"
        else -> greetingForHour(hour)
    }
    if (appearance.winterBreak?.contains(date) == true) return "寒假愉快"
    if (appearance.summerBreak?.contains(date) == true) return "暑假愉快"
    if (hasClass) return ordinary
    if (appearance.winterBreak == null && date in defaultWinter) return "寒假愉快"
    if (appearance.summerBreak == null && date in defaultSummer) return "暑假愉快"
    if (date.year * 10000 + day in makeupDays) return ordinary
    return when (date.dayOfWeek) {
        DayOfWeek.SATURDAY -> "周六快乐"
        DayOfWeek.SUNDAY -> "周日愉快"
        else -> ordinary
    }
}
