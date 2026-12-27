package com.slu.campus.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.slu.campus.MainActivity
import com.slu.campus.R
import com.slu.campus.data.ReminderSettings
import com.slu.campus.domain.CourseTimeOverride
import com.slu.campus.domain.SluBellSchedule
import com.slu.campus.domain.calculateMonthlyBorrowProgress
import com.slu.campus.domain.formatCentsYuan
import com.slu.campus.domain.formatYuan
import com.slu.campus.online.CachedDormLeaveSnapshot
import com.slu.campus.online.CachedLibraryHistorySnapshot
import com.slu.campus.online.CachedLibraryLoansSnapshot
import com.slu.campus.online.CachedQzxyWallets
import com.slu.campus.online.CachedXqeExams
import com.slu.campus.online.CachedXqeTimetable
import com.slu.campus.online.CachedYktBalance
import com.slu.campus.online.DormValidation
import com.slu.campus.online.OfflineCacheStore
import com.slu.campus.online.OnlineStore
import com.slu.campus.online.XqeCourse
import com.slu.campus.online.XqeExamItem
import com.slu.campus.online.formatCacheTimestamp
import com.slu.campus.online.rawWeekOfTerm
import com.slu.campus.online.weekdayLabel
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private val WIDGET_CLOCK_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("H:mm")
private val EXAM_DATE_REGEX = Regex("""(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})""")
private val EXAM_TIME_REGEX = Regex("""(\d{1,2}):(\d{2})""")

internal data class TimetableWidgetModel(
    val title: String,
    val meta: String,
    val badge: String,
    val primaryName: String,
    val primaryDetail: String,
    val extraLines: List<String>,
    val compactCountdown: String = "今日课表",
    val compactDetail: String = primaryDetail,
)

internal data class QuickWalletTile(
    val label: String,
    val balanceText: String,
)

internal data class QuickWidgetModel(
    val updatedLabel: String,
    val yktText: String,
    val yktLowBalance: Boolean,
    val primaryQzxy: QuickWalletTile,
    val secondaryQzxy: QuickWalletTile?,
)

internal data class CampusDigestWidgetModel(
    val meta: String,
    val examBadge: String,
    val examTitle: String,
    val examDetail: String,
    val examUrgent: Boolean,
    val libraryLabel: String,
    val libraryValue: String,
    val libraryCompleted: Boolean,
    val dormLabel: String,
    val dormValue: String,
    val dormActive: Boolean,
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
                compactCountdown = "未同步",
                compactDetail = "点击打开应用同步课表",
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
                compactCountdown = "待同步",
                compactDetail = "点击打开应用刷新本学期课表",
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
                compactCountdown = "假期中",
                compactDetail = "$dateText · 点击查看课表",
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
                compactCountdown = "待同步",
                compactDetail = "第${currentWeekNo}周课表尚未缓存",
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
            val remainMin = remainingMinutes(now, ongoing.endTime)
            val badge = if (remainMin != null) {
                "正在上课 · 剩余 ${formatDurationLong(remainMin)}"
            } else {
                "正在上课 · ${courseTimeLabel(ongoing)}"
            }
            val roomText = ongoing.room.ifBlank { "地点以教务为准" }
            val detail = roomText + (ongoing.teacher.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")
            val compactDetail = listOf(courseTimeLabel(ongoing), roomText).filter { it.isNotBlank() }.joinToString(" · ")
            return TimetableWidgetModel(
                title = "今日课表",
                meta = meta,
                badge = badge,
                primaryName = ongoing.name,
                primaryDetail = detail,
                extraLines = rest,
                compactCountdown = remainMin?.let { "余${formatDurationShort(it)}" } ?: "上课中",
                compactDetail = compactDetail,
            )
        }
        if (upcoming.isNotEmpty()) {
            val next = upcoming.first()
            val rest = upcoming.drop(1).take(2).map { formatCompactCourse(it) }
            val untilMin = remainingMinutes(now, next.startTime)
            val badge = if (untilMin != null) {
                "下一节课 · ${formatDurationLong(untilMin)}后 · ${courseTimeLabel(next)}"
            } else {
                "下一节课 · ${courseTimeLabel(next)}"
            }
            val roomText = next.room.ifBlank { "地点以教务为准" }
            val detail = roomText + (next.teacher.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")
            val compactDetail = listOf(courseTimeLabel(next), roomText).filter { it.isNotBlank() }.joinToString(" · ")
            return TimetableWidgetModel(
                title = "今日课表",
                meta = meta,
                badge = badge,
                primaryName = next.name,
                primaryDetail = detail,
                extraLines = rest,
                compactCountdown = untilMin?.let { "${formatDurationShort(it)}后" } ?: "下一节",
                compactDetail = compactDetail,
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
            val detail = "${courseTimeLabel(earliestTomorrow)} · ${earliestTomorrow.room.ifBlank { "地点待定" }}"
            TimetableWidgetModel(
                title = "今日课表",
                meta = meta,
                badge = "明日早课预告 · ${weekdayLabel(tomorrow.dayOfWeek.value)}",
                primaryName = earliestTomorrow.name,
                primaryDetail = detail,
                extraLines = listOf("$todayStatus · 明天共 ${tomorrowCourses.size} 节课"),
                compactCountdown = "明日早课",
                compactDetail = detail,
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
                compactCountdown = "今日无课",
                compactDetail = "$meta · 点击查看完整课表",
            )
        }
    }

    fun buildQuickModel(
        yktCache: CachedYktBalance?,
        qzxyCache: CachedQzxyWallets?,
        reminders: ReminderSettings,
    ): QuickWidgetModel {
        val latestTs = maxOf(yktCache?.updatedAtMs ?: 0L, qzxyCache?.updatedAtMs ?: 0L)
            .takeIf { it > 0L }
        val updatedLabel = formatCacheTimestamp(latestTs).let {
            if (it.isNotBlank()) "缓存 $it" else "点击同步"
        }
        val wallet0Cents = yktCache?.balance?.wallet0Cents
        val yktText = wallet0Cents?.let(::formatCentsYuan) ?: "点击查看"
        val yktLowBalance = reminders.lowBalanceReminderEnabled &&
            wallet0Cents != null &&
            wallet0Cents < reminders.lowBalanceThresholdYuan * 100L

        val orderedProjects = buildList {
            if (qzxyCache != null) {
                val activeId = qzxyCache.activeProjectId
                if (activeId.isNotBlank() && qzxyCache.projectWallets.containsKey(activeId)) {
                    add(activeId to qzxyCache.projectWallets.getValue(activeId))
                }
                qzxyCache.projectWallets.entries.forEach { (pid, w) ->
                    if (pid != activeId) add(pid to w)
                }
                if (isEmpty() && qzxyCache.wallet != null) {
                    add(activeId to qzxyCache.wallet)
                }
            }
        }

        val primaryQzxy = orderedProjects.getOrNull(0)?.let { (pid, w) ->
            QuickWalletTile(
                label = shortProjectWalletLabel(qzxyCache?.projectNames?.get(pid), fallback = "生活项目钱包"),
                balanceText = formatYuan(w.balance),
            )
        } ?: QuickWalletTile(label = "生活项目钱包", balanceText = "点击查看")

        val secondaryQzxy = orderedProjects.getOrNull(1)?.let { (pid, w) ->
            QuickWalletTile(
                label = shortProjectWalletLabel(qzxyCache?.projectNames?.get(pid), fallback = "其他钱包"),
                balanceText = formatYuan(w.balance),
            )
        }

        return QuickWidgetModel(
            updatedLabel = updatedLabel,
            yktText = yktText,
            yktLowBalance = yktLowBalance,
            primaryQzxy = primaryQzxy,
            secondaryQzxy = secondaryQzxy,
        )
    }

    fun buildDigestModel(
        examsCache: CachedXqeExams?,
        loansCache: CachedLibraryLoansSnapshot?,
        historyCache: CachedLibraryHistorySnapshot?,
        dormCache: CachedDormLeaveSnapshot?,
        monthlyLibraryGoal: Int,
        includeUnreturned: Boolean,
        today: LocalDate = LocalDate.now(),
        now: LocalTime = LocalTime.now(),
    ): CampusDigestWidgetModel {
        val dateText = "${today.monthValue}月${today.dayOfMonth}日 ${weekdayLabel(today.dayOfWeek.value)}"
        val upcomingExam = pickNearestUpcomingExam(examsCache, today, now)

        val examBadge: String
        val examTitle: String
        val examDetail: String
        val examUrgent: Boolean
        if (upcomingExam != null) {
            val (exam, examDate) = upcomingExam
            val days = ChronoUnit.DAYS.between(today, examDate)
            examBadge = when {
                days <= 0L -> "今天开考"
                days == 1L -> "明天开考"
                else -> "距开考 $days 天"
            }
            examTitle = exam.courseName.ifBlank { "考试科目" }
            examDetail = listOf(
                exam.timeText.trim(),
                exam.location.trim(),
                exam.seatNumber.trim().takeIf { it.isNotBlank() }?.let { "座号 $it" }.orEmpty(),
            ).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "点击查看考场与时间" }
            examUrgent = days <= 3L
        } else {
            examBadge = "考试安排"
            examTitle = if (examsCache == null) "点击同步考试安排" else "近期暂无未开考科目"
            examDetail = if (examsCache == null) "绑定喜鹊儿后离线查看考场与倒计时" else "可点击查看成绩与考试轮次"
            examUrgent = false
        }

        val hasLibraryData = loansCache != null || historyCache != null
        val libraryLabel: String
        val libraryValue: String
        val libraryCompleted: Boolean
        if (hasLibraryData) {
            val progress = calculateMonthlyBorrowProgress(
                loans = loansCache?.loans.orEmpty(),
                history = historyCache?.history.orEmpty(),
                goal = monthlyLibraryGoal,
                targetMonth = YearMonth.from(today),
                includesHistory = historyCache != null,
                includeAllUnreturned = includeUnreturned,
            )
            libraryCompleted = progress.remainingCount == 0
            libraryLabel = if (libraryCompleted) {
                "${today.monthValue}月借阅 · 已达标"
            } else {
                "${today.monthValue}月借阅 · 差 ${progress.remainingCount} 本"
            }
            libraryValue = "${progress.borrowedCount} / ${progress.goal} 本"
        } else {
            libraryCompleted = false
            libraryLabel = "本月借阅目标"
            libraryValue = "点击同步"
        }

        val activeDorm = dormCache?.records?.firstOrNull { it.flowState == 0 || it.flowState == 1 }
            ?: dormCache?.latestRecord?.takeIf { it.flowState == 0 || it.flowState == 1 }
            ?: dormCache?.latestRecord
            ?: dormCache?.records?.firstOrNull()
        val dormLabel: String
        val dormValue: String
        val dormActive: Boolean
        if (activeDorm != null) {
            dormActive = activeDorm.flowState == 0 || activeDorm.flowState == 1
            val typeTag = activeDorm.typeName.trim().ifBlank { "外出" }
            dormLabel = "报备 · $typeTag"
            val timeShort = DormValidation.displayTime(activeDorm.beginTime)
                .takeIf { it.length >= 16 }
                ?.substring(5)
                .orEmpty()
            dormValue = if (timeShort.isNotBlank()) "${activeDorm.statusLabel} $timeShort" else activeDorm.statusLabel
        } else {
            dormActive = false
            dormLabel = "宿舍外出报备"
            dormValue = if (dormCache == null) "点击绑定" else "暂无报备"
        }

        return CampusDigestWidgetModel(
            meta = dateText,
            examBadge = examBadge,
            examTitle = examTitle,
            examDetail = examDetail,
            examUrgent = examUrgent,
            libraryLabel = libraryLabel,
            libraryValue = libraryValue,
            libraryCompleted = libraryCompleted,
            dormLabel = dormLabel,
            dormValue = dormValue,
            dormActive = dormActive,
        )
    }

    internal fun pickNearestUpcomingExam(
        cache: CachedXqeExams?,
        today: LocalDate,
        now: LocalTime,
    ): Pair<XqeExamItem, LocalDate>? {
        val all = cache?.examsByRound?.values?.flatten().orEmpty()
        if (all.isEmpty()) return null
        val candidates = all.mapNotNull { item ->
            val date = parseExamDate(item.timeText) ?: return@mapNotNull null
            if (date.isBefore(today)) return@mapNotNull null
            val times = parseExamTimes(item.timeText)
            val endTime = times.getOrNull(1) ?: times.getOrNull(0)
            if (date == today && endTime != null && !now.isBefore(endTime)) {
                return@mapNotNull null
            }
            Triple(item, date, times.getOrNull(0) ?: LocalTime.MIN)
        }
        val nearest = candidates.minWithOrNull(compareBy<Triple<XqeExamItem, LocalDate, LocalTime>> { it.second }.thenBy { it.third })
            ?: return null
        return nearest.first to nearest.second
    }

    private fun parseExamDate(raw: String): LocalDate? {
        val m = EXAM_DATE_REGEX.find(raw) ?: return null
        val y = m.groupValues[1].toIntOrNull() ?: return null
        val mo = m.groupValues[2].toIntOrNull() ?: return null
        val d = m.groupValues[3].toIntOrNull() ?: return null
        return runCatching { LocalDate.of(y, mo, d) }.getOrNull()
    }

    private fun parseExamTimes(raw: String): List<LocalTime> =
        EXAM_TIME_REGEX.findAll(raw).mapNotNull { m ->
            val h = m.groupValues[1].toIntOrNull() ?: return@mapNotNull null
            val mi = m.groupValues[2].toIntOrNull() ?: return@mapNotNull null
            runCatching { LocalTime.of(h, mi) }.getOrNull()
        }.toList()

    private fun shortProjectWalletLabel(rawName: String?, fallback: String): String {
        val clean = rawName?.trim().orEmpty()
        if (clean.isBlank()) return fallback
        return when {
            clean.contains("浴") || clean.contains("热水") -> "洗浴钱包"
            clean.contains("饮") || clean.contains("直饮") || clean.contains("开水") -> "饮水钱包"
            clean.contains("洗衣") -> "洗衣钱包"
            clean.contains("吹风") -> "吹风钱包"
            clean.length <= 6 -> clean
            else -> clean.take(5) + "…"
        }
    }

    private fun parseTime(raw: String): LocalTime? =
        raw.trim().takeIf { it.isNotBlank() }?.let { runCatching { LocalTime.parse(it, WIDGET_CLOCK_FMT) }.getOrNull() }

    private fun remainingMinutes(now: LocalTime, targetClock: String): Long? {
        val target = parseTime(targetClock) ?: return null
        val diff = ChronoUnit.MINUTES.between(now, target)
        return diff.takeIf { it > 0L }
    }

    private fun formatDurationLong(minutes: Long): String {
        val h = minutes / 60L
        val m = minutes % 60L
        return when {
            h <= 0L -> "${m} 分钟"
            m == 0L -> "${h} 小时"
            else -> "${h} 小时 ${m} 分"
        }
    }

    private fun formatDurationShort(minutes: Long): String {
        val h = minutes / 60L
        val m = minutes % 60L
        return when {
            h <= 0L -> "${m}分"
            m == 0L -> "${h}时"
            else -> "${h}时${m}分"
        }
    }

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
            val compactIds = manager.getAppWidgetIds(ComponentName(appContext, NextClassCompactWidgetProvider::class.java))
            if (compactIds.isNotEmpty()) {
                NextClassCompactWidgetProvider.updateAll(appContext, manager, compactIds)
            }
            val quickIds = manager.getAppWidgetIds(ComponentName(appContext, CampusQuickAppWidgetProvider::class.java))
            if (quickIds.isNotEmpty()) {
                CampusQuickAppWidgetProvider.updateAll(appContext, manager, quickIds)
            }
            refreshDigest(appContext)
        }
    }

    internal fun refreshDigest(context: Context) {
        runCatching {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext) ?: return
            val digestIds = manager.getAppWidgetIds(ComponentName(appContext, CampusDigestWidgetProvider::class.java))
            if (digestIds.isNotEmpty()) {
                CampusDigestWidgetProvider.updateAll(appContext, manager, digestIds)
            }
        }
    }

    internal fun buildTimetableModelForContext(context: Context): TimetableWidgetModel {
        val cache = OfflineCacheStore(context).loadXqeTimetable(null)
        val store = OnlineStore(context)
        val termCode = (cache?.terms?.firstOrNull { it.isCurrent }?.code ?: cache?.selectedTermCode).orEmpty()
        val scopeKey = if (cache != null && cache.userId.isNotBlank() && termCode.isNotBlank()) {
            SluBellSchedule.scheduleScopeKey(cache.schoolCode, cache.userId, termCode)
        } else {
            null
        }
        val customRooms = scopeKey?.let(store::loadScopedCourseCustomRooms)
            ?: store.loadCourseCustomRooms()
        val customTimes = scopeKey?.let(store::loadScopedCourseCustomTimes)
            ?: store.loadCourseCustomTimes()
        return CampusWidgetFormatter.buildTimetableModel(
            cache = cache,
            customRooms = customRooms,
            customTimes = customTimes,
        )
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
            val model = CampusWidgets.buildTimetableModelForContext(context)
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

class NextClassCompactWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateAll(context, appWidgetManager, appWidgetIds)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == CampusWidgets.ACTION_WIDGET_REFRESH) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, NextClassCompactWidgetProvider::class.java))
            if (ids.isNotEmpty()) updateAll(context, manager, ids)
        }
    }

    companion object {
        fun updateAll(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val model = CampusWidgets.buildTimetableModelForContext(context)
            val openTimetable = CampusWidgets.navPendingIntent(context, 9301, ReminderNotifications.NAV_TIMETABLE)
            val refreshIntent = CampusWidgets.refreshPendingIntent(context, NextClassCompactWidgetProvider::class.java, 9302)
            ids.forEach { appWidgetId ->
                val views = RemoteViews(context.packageName, R.layout.widget_next_class_compact).apply {
                    setTextViewText(R.id.widget_compact_countdown, model.compactCountdown)
                    setTextViewText(R.id.widget_compact_name, model.primaryName)
                    setTextViewText(R.id.widget_compact_detail, model.compactDetail)
                    setOnClickPendingIntent(R.id.widget_compact_root, openTimetable)
                    setOnClickPendingIntent(R.id.widget_compact_refresh, refreshIntent)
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
            val reminders = OnlineStore(context).loadReminderSettings()
            val model = CampusWidgetFormatter.buildQuickModel(
                yktCache = cache.loadYktBalance(null),
                qzxyCache = cache.loadQzxyWallets(null),
                reminders = reminders,
            )

            val yktTextColor = ContextCompat.getColor(
                context,
                if (model.yktLowBalance) R.color.widget_warning else R.color.widget_text_primary,
            )
            val openYkt = CampusWidgets.navPendingIntent(context, 9201, ReminderNotifications.NAV_YKT)
            val openLife = CampusWidgets.navPendingIntent(context, 9202, ReminderNotifications.NAV_LIFE)
            val openTimetable = CampusWidgets.navPendingIntent(context, 9203, ReminderNotifications.NAV_TIMETABLE)
            val openShower = CampusWidgets.navPendingIntent(context, 9204, ReminderNotifications.NAV_SHOWER)
            val openScan = CampusWidgets.navPendingIntent(context, 9205, ReminderNotifications.NAV_ADD_DEVICE)
            val openLibrary = CampusWidgets.navPendingIntent(context, 9206, ReminderNotifications.NAV_LIBRARY)
            val refreshIntent = CampusWidgets.refreshPendingIntent(context, CampusQuickAppWidgetProvider::class.java, 9207)

            ids.forEach { appWidgetId ->
                val views = RemoteViews(context.packageName, R.layout.widget_campus_quick).apply {
                    setTextViewText(R.id.widget_quick_updated, model.updatedLabel)
                    setTextViewText(R.id.widget_ykt_balance, model.yktText)
                    setTextColor(R.id.widget_ykt_balance, yktTextColor)
                    setTextViewText(R.id.widget_qzxy_label, model.primaryQzxy.label)
                    setTextViewText(R.id.widget_qzxy_balance, model.primaryQzxy.balanceText)
                    if (model.secondaryQzxy != null) {
                        setViewVisibility(R.id.widget_tile_qzxy2, View.VISIBLE)
                        setTextViewText(R.id.widget_qzxy2_label, model.secondaryQzxy.label)
                        setTextViewText(R.id.widget_qzxy2_balance, model.secondaryQzxy.balanceText)
                        setOnClickPendingIntent(R.id.widget_tile_qzxy2, openLife)
                    } else {
                        setViewVisibility(R.id.widget_tile_qzxy2, View.GONE)
                    }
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

class CampusDigestWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateAll(context, appWidgetManager, appWidgetIds)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == CampusWidgets.ACTION_WIDGET_REFRESH) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, CampusDigestWidgetProvider::class.java))
            if (ids.isNotEmpty()) updateAll(context, manager, ids)
        }
    }

    companion object {
        fun updateAll(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val cache = OfflineCacheStore(context)
            val store = OnlineStore(context)
            val account = store.loadOnlineState().dormSession?.account?.takeIf { it.isNotBlank() }
            val model = CampusWidgetFormatter.buildDigestModel(
                examsCache = cache.loadXqeExams(null),
                loansCache = cache.loadLibraryLoans(null),
                historyCache = cache.loadLibraryHistory(null),
                dormCache = account?.let { cache.loadDormLeave(it) },
                monthlyLibraryGoal = store.loadLibraryMonthlyGoal(),
                includeUnreturned = store.loadLibraryGoalIncludeUnreturned(),
            )

            val examBadgeColor = ContextCompat.getColor(
                context,
                if (model.examUrgent) R.color.widget_warning else R.color.widget_primary,
            )
            val libraryColor = ContextCompat.getColor(
                context,
                if (model.libraryCompleted) R.color.widget_success else R.color.widget_text_primary,
            )
            val dormColor = ContextCompat.getColor(
                context,
                if (model.dormActive) R.color.widget_primary else R.color.widget_text_primary,
            )

            val openExams = CampusWidgets.navPendingIntent(context, 9401, ReminderNotifications.NAV_EXAMS)
            val openLibrary = CampusWidgets.navPendingIntent(context, 9402, ReminderNotifications.NAV_LIBRARY)
            val openDorm = CampusWidgets.navPendingIntent(context, 9403, ReminderNotifications.NAV_DORM)
            val refreshIntent = CampusWidgets.refreshPendingIntent(context, CampusDigestWidgetProvider::class.java, 9404)

            ids.forEach { appWidgetId ->
                val views = RemoteViews(context.packageName, R.layout.widget_campus_digest).apply {
                    setTextViewText(R.id.widget_digest_meta, model.meta)
                    setTextViewText(R.id.widget_digest_exam_badge, model.examBadge)
                    setTextColor(R.id.widget_digest_exam_badge, examBadgeColor)
                    setTextViewText(R.id.widget_digest_exam_title, model.examTitle)
                    setTextViewText(R.id.widget_digest_exam_detail, model.examDetail)
                    setTextViewText(R.id.widget_digest_library_label, model.libraryLabel)
                    setTextViewText(R.id.widget_digest_library_value, model.libraryValue)
                    setTextColor(R.id.widget_digest_library_value, libraryColor)
                    setTextViewText(R.id.widget_digest_dorm_label, model.dormLabel)
                    setTextViewText(R.id.widget_digest_dorm_value, model.dormValue)
                    setTextColor(R.id.widget_digest_dorm_value, dormColor)
                    setOnClickPendingIntent(R.id.widget_digest_exam_card, openExams)
                    setOnClickPendingIntent(R.id.widget_digest_library_tile, openLibrary)
                    setOnClickPendingIntent(R.id.widget_digest_dorm_tile, openDorm)
                    setOnClickPendingIntent(R.id.widget_digest_refresh, refreshIntent)
                }
                manager.updateAppWidget(appWidgetId, views)
            }
        }
    }
}
