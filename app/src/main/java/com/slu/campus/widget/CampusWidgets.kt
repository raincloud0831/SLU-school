package com.slu.campus.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.slu.campus.MainActivity
import com.slu.campus.R
import com.slu.campus.domain.CourseTimeOverride
import com.slu.campus.domain.SluBellSchedule
import com.slu.campus.domain.formatCentsYuan
import com.slu.campus.domain.formatYuan
import com.slu.campus.online.CachedXqeTimetable
import com.slu.campus.online.OfflineCacheStore
import com.slu.campus.online.OnlineStore
import com.slu.campus.online.XqeCourse
import com.slu.campus.online.formatCacheTimestamp
import com.slu.campus.online.rawWeekOfTerm
import com.slu.campus.online.weekdayLabel
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val WIDGET_CLOCK_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("H:mm")

internal data class TimetableWidgetModel(
    val title: String,
    val meta: String,
    val badge: String,
    val primaryName: String,
    val primaryDetail: String,
    val extraLines: List<String>,
)

internal object CampusWidgetFormatter {
    fun buildTimetableModel(
        cache: CachedXqeTimetable?,
        today: LocalDate = LocalDate.now(),
        now: LocalTime = LocalTime.now(),
        customRooms: Map<String, String> = emptyMap(),
        customTimes: Map<String, CourseTimeOverride> = emptyMap(),
    ): TimetableWidgetModel {
        val dateText = "${today.monthValue}月${today.dayOfMonth}日 ${weekdayLabel(today.dayOfWeek.value)}"
        if (cache == null || cache.weeks.isEmpty()) {
            return TimetableWidgetModel(
                title = "今日课表",
                meta = dateText,
                badge = "离线课表",
                primaryName = "打开 SLU 校园通同步课表",
                primaryDetail = "同步后断网也能在桌面查看课程与教室",
                extraLines = emptyList(),
            )
        }
        val currentTerm = cache.terms.firstOrNull { it.isCurrent }
            ?: cache.terms.firstOrNull { it.code == cache.selectedTermCode }
            ?: cache.terms.firstOrNull()
        val termCode = currentTerm?.code ?: cache.selectedTermCode.orEmpty()
        val anyWeek = cache.weeks.values.firstOrNull { it.termCode == termCode }
        if (anyWeek == null) {
            return TimetableWidgetModel(
                title = "今日课表",
                meta = dateText,
                badge = "需要同步",
                primaryName = "当前学期课表尚未缓存",
                primaryDetail = "点击打开应用自动同步最新课表",
                extraLines = emptyList(),
            )
        }
        val maxWeek = maxOf(cache.maxWeek, anyWeek.maxWeek, 1)
        val rawWeekNo = rawWeekOfTerm(anyWeek.firstMonday, today)
        if (rawWeekNo != null && (rawWeekNo < 1 || rawWeekNo > maxWeek)) {
            return TimetableWidgetModel(
                title = "今日课表",
                meta = dateText,
                badge = "非教学周",
                primaryName = if (rawWeekNo < 1) "本学期尚未开课" else "本学期课程已结束",
                primaryDetail = "点击打开应用查看或切换学期",
                extraLines = emptyList(),
            )
        }
        val currentWeekNo = (rawWeekNo ?: 1).coerceIn(1, maxWeek)
        val rawCurrentWeek = cache.weekFor(termCode, currentWeekNo)
        val meta = "$dateText · 第${currentWeekNo}周"
        if (rawCurrentWeek == null) {
            return TimetableWidgetModel(
                title = "今日课表",
                meta = meta,
                badge = "需要同步",
                primaryName = "第${currentWeekNo}周课表尚未缓存",
                primaryDetail = "点击打开应用自动同步最新课表",
                extraLines = emptyList(),
            )
        }
        val currentWeek = if (customRooms.isNotEmpty() || customTimes.isNotEmpty()) {
            SluBellSchedule.applyToWeek(rawCurrentWeek, customRooms, cache.periodTimes, customTimes)
        } else {
            rawCurrentWeek
        }

        val todayWeekday = today.dayOfWeek.value
        val todayCourses = SluBellSchedule.sortByEffectiveStartTime(currentWeek.coursesFor(todayWeekday))
        val ongoing = todayCourses.firstOrNull { isOngoing(it, now) }
        val upcoming = todayCourses.filter { isUpcoming(it, now) }

        if (ongoing != null) {
            val rest = upcoming.take(2).map { formatCompactCourse(it) }
            return TimetableWidgetModel(
                title = "今日课表",
                meta = meta,
                badge = "正在上课 · ${courseTimeLabel(ongoing)}",
                primaryName = ongoing.name,
                primaryDetail = ongoing.room.ifBlank { "地点以教务为准" } +
                    (ongoing.teacher.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                extraLines = rest,
            )
        }
        if (upcoming.isNotEmpty()) {
            val next = upcoming.first()
            val rest = upcoming.drop(1).take(2).map { formatCompactCourse(it) }
            return TimetableWidgetModel(
                title = "今日课表",
                meta = meta,
                badge = "下一节课 · ${courseTimeLabel(next)}",
                primaryName = next.name,
                primaryDetail = next.room.ifBlank { "地点以教务为准" } +
                    (next.teacher.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                extraLines = rest,
            )
        }

        // All courses ended (or none today): preview tomorrow's earliest class from cache.
        val tomorrow = today.plusDays(1)
        val tomorrowWeekNo = if (todayWeekday == 7) currentWeekNo + 1 else currentWeekNo
        val rawTomorrowWeek = if (todayWeekday == 7) {
            if (tomorrowWeekNo <= maxWeek) cache.weekFor(termCode, tomorrowWeekNo) else null
        } else {
            rawCurrentWeek
        }
        val tomorrowWeek = rawTomorrowWeek?.let { week ->
            if (customRooms.isNotEmpty() || customTimes.isNotEmpty()) {
                SluBellSchedule.applyToWeek(week, customRooms, cache.periodTimes, customTimes)
            } else {
                week
            }
        }
        val tomorrowCourses = SluBellSchedule.sortByEffectiveStartTime(
            tomorrowWeek?.coursesFor(tomorrow.dayOfWeek.value).orEmpty(),
        )
        val earliestTomorrow = tomorrowCourses.firstOrNull()
        val todayStatus = if (todayCourses.isEmpty()) "今天没有课程安排" else "今日 ${todayCourses.size} 节课已全部结束"
        return if (earliestTomorrow != null) {
            TimetableWidgetModel(
                title = "今日课表",
                meta = meta,
                badge = "明日早课预告 · ${weekdayLabel(tomorrow.dayOfWeek.value)}",
                primaryName = earliestTomorrow.name,
                primaryDetail = "${courseTimeLabel(earliestTomorrow)} · ${earliestTomorrow.room.ifBlank { "地点待定" }}",
                extraLines = listOf("$todayStatus · 明天共 ${tomorrowCourses.size} 节课"),
            )
        } else {
            val cacheStamp = formatCacheTimestamp(cache.updatedAtMs)
            TimetableWidgetModel(
                title = "今日课表",
                meta = meta,
                badge = "课表状态",
                primaryName = todayStatus,
                primaryDetail = if (cacheStamp.isNotBlank()) "缓存于 $cacheStamp · 点击查看完整课表" else "点击查看完整课表",
                extraLines = emptyList(),
            )
        }
    }

    private fun parseTime(raw: String): LocalTime? =
        raw.trim().takeIf { it.isNotBlank() }?.let { runCatching { LocalTime.parse(it, WIDGET_CLOCK_FMT) }.getOrNull() }

    private fun isOngoing(course: XqeCourse, now: LocalTime): Boolean {
        val start = parseTime(course.startTime) ?: return false
        val end = parseTime(course.endTime) ?: return false
        return !now.isBefore(start) && now.isBefore(end)
    }

    private fun isUpcoming(course: XqeCourse, now: LocalTime): Boolean {
        val start = parseTime(course.startTime) ?: return true
        return now.isBefore(start)
    }

    private fun courseTimeLabel(course: XqeCourse): String = when {
        course.startTime.isNotBlank() && course.endTime.isNotBlank() -> "${course.startTime}-${course.endTime}"
        course.startTime.isNotBlank() -> course.startTime
        else -> course.sectionLabel
    }

    private fun formatCompactCourse(course: XqeCourse): String {
        val time = course.startTime.ifBlank { course.sectionLabel }
        val room = course.room.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""
        return "后续 $time ${course.name}$room"
    }
}

object CampusWidgets {
    const val ACTION_WIDGET_REFRESH = "com.slu.campus.action.WIDGET_REFRESH"

    fun refreshAll(context: Context) {
        runCatching {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext) ?: return
            val timetableIds = manager.getAppWidgetIds(ComponentName(appContext, TimetableAppWidgetProvider::class.java))
            if (timetableIds.isNotEmpty()) {
                TimetableAppWidgetProvider.updateAll(appContext, manager, timetableIds)
            }
            val quickIds = manager.getAppWidgetIds(ComponentName(appContext, CampusQuickAppWidgetProvider::class.java))
            if (quickIds.isNotEmpty()) {
                CampusQuickAppWidgetProvider.updateAll(appContext, manager, quickIds)
            }
        }
    }

    internal fun navPendingIntent(context: Context, requestCode: Int, target: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(ReminderNotifications.EXTRA_NAV_TARGET, target)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    internal fun refreshPendingIntent(context: Context, providerClass: Class<out AppWidgetProvider>, requestCode: Int): PendingIntent {
        val intent = Intent(context, providerClass).setAction(ACTION_WIDGET_REFRESH)
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

class TimetableAppWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateAll(context, appWidgetManager, appWidgetIds)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == CampusWidgets.ACTION_WIDGET_REFRESH) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, TimetableAppWidgetProvider::class.java))
            if (ids.isNotEmpty()) updateAll(context, manager, ids)
        }
    }

    companion object {
        fun updateAll(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val cache = OfflineCacheStore(context).loadXqeTimetable(null)
            val store = OnlineStore(context)
            val termCode = (cache?.terms?.firstOrNull { it.isCurrent }?.code ?: cache?.selectedTermCode).orEmpty()
            val scopeKey = if (cache != null && cache.userId.isNotBlank() && termCode.isNotBlank()) {
                SluBellSchedule.scheduleScopeKey(cache.schoolCode, cache.userId, termCode)
            } else {
                null
            }
            val customRooms = scopeKey?.let(store::loadScopedCourseCustomRooms).orEmpty()
            val customTimes = scopeKey?.let(store::loadScopedCourseCustomTimes).orEmpty()
            val model = CampusWidgetFormatter.buildTimetableModel(
                cache = cache,
                customRooms = customRooms,
                customTimes = customTimes,
            )
            val openTimetable = CampusWidgets.navPendingIntent(context, 9101, ReminderNotifications.NAV_TIMETABLE)
            val refreshIntent = CampusWidgets.refreshPendingIntent(context, TimetableAppWidgetProvider::class.java, 9102)
            ids.forEach { appWidgetId ->
                val views = RemoteViews(context.packageName, R.layout.widget_timetable).apply {
                    setTextViewText(R.id.widget_tt_title, model.title)
                    setTextViewText(R.id.widget_tt_meta, model.meta)
                    setTextViewText(R.id.widget_tt_badge, model.badge)
                    setTextViewText(R.id.widget_tt_primary_name, model.primaryName)
                    setTextViewText(R.id.widget_tt_primary_detail, model.primaryDetail)
                    val line2 = model.extraLines.getOrNull(0)
                    setViewVisibility(R.id.widget_tt_line2, if (line2 != null) View.VISIBLE else View.GONE)
                    if (line2 != null) setTextViewText(R.id.widget_tt_line2, line2)
                    val line3 = model.extraLines.getOrNull(1)
                    setViewVisibility(R.id.widget_tt_line3, if (line3 != null) View.VISIBLE else View.GONE)
                    if (line3 != null) setTextViewText(R.id.widget_tt_line3, line3)
                    setOnClickPendingIntent(R.id.widget_timetable_root, openTimetable)
                    setOnClickPendingIntent(R.id.widget_tt_refresh, refreshIntent)
                }
                manager.updateAppWidget(appWidgetId, views)
            }
        }
    }
}

class CampusQuickAppWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateAll(context, appWidgetManager, appWidgetIds)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == CampusWidgets.ACTION_WIDGET_REFRESH) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, CampusQuickAppWidgetProvider::class.java))
            if (ids.isNotEmpty()) updateAll(context, manager, ids)
        }
    }

    companion object {
        fun updateAll(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val cache = OfflineCacheStore(context)
            val yktCache = cache.loadYktBalance(null)
            val qzxyCache = cache.loadQzxyWallets(null)
            val latestTs = maxOf(yktCache?.updatedAtMs ?: 0L, qzxyCache?.updatedAtMs ?: 0L)
                .takeIf { it > 0L }
            val updatedLabel = formatCacheTimestamp(latestTs).let {
                if (it.isNotBlank()) "缓存 $it" else "点击同步"
            }
            val yktText = yktCache?.balance?.wallet0Cents?.let(::formatCentsYuan) ?: "点击查看"
            val qzxyWallet = qzxyCache?.wallet ?: qzxyCache?.projectWallets?.values?.firstOrNull()
            val qzxyText = qzxyWallet?.balance?.let(::formatYuan) ?: "点击查看"

            val openYkt = CampusWidgets.navPendingIntent(context, 9201, ReminderNotifications.NAV_YKT)
            val openLife = CampusWidgets.navPendingIntent(context, 9202, ReminderNotifications.NAV_LIFE)
            val openTimetable = CampusWidgets.navPendingIntent(context, 9203, ReminderNotifications.NAV_TIMETABLE)
            val openShower = CampusWidgets.navPendingIntent(context, 9204, ReminderNotifications.NAV_SHOWER)
            val openScan = CampusWidgets.navPendingIntent(context, 9205, ReminderNotifications.NAV_ADD_DEVICE)
            val openLibrary = CampusWidgets.navPendingIntent(context, 9206, ReminderNotifications.NAV_LIBRARY)
            val refreshIntent = CampusWidgets.refreshPendingIntent(context, CampusQuickAppWidgetProvider::class.java, 9207)

            ids.forEach { appWidgetId ->
                val views = RemoteViews(context.packageName, R.layout.widget_campus_quick).apply {
                    setTextViewText(R.id.widget_quick_updated, updatedLabel)
                    setTextViewText(R.id.widget_ykt_balance, yktText)
                    setTextViewText(R.id.widget_qzxy_balance, qzxyText)
                    setOnClickPendingIntent(R.id.widget_tile_ykt, openYkt)
                    setOnClickPendingIntent(R.id.widget_tile_qzxy, openLife)
                    setOnClickPendingIntent(R.id.widget_btn_timetable, openTimetable)
                    setOnClickPendingIntent(R.id.widget_btn_shower, openShower)
                    setOnClickPendingIntent(R.id.widget_btn_scan, openScan)
                    setOnClickPendingIntent(R.id.widget_btn_library, openLibrary)
                    setOnClickPendingIntent(R.id.widget_quick_refresh, refreshIntent)
                }
                manager.updateAppWidget(appWidgetId, views)
            }
        }
    }
}
