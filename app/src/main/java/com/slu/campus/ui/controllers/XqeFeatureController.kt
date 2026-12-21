package com.slu.campus.ui.controllers

import com.slu.campus.data.MainTab
import com.slu.campus.domain.CourseTimeOverride
import com.slu.campus.domain.SluBellSchedule
import com.slu.campus.online.OnlineException
import com.slu.campus.online.XqeCourse
import com.slu.campus.online.XqePeriodTime
import com.slu.campus.online.XqeRemote
import com.slu.campus.online.XqeSchool
import com.slu.campus.online.XqeSession
import com.slu.campus.online.XqeTerm
import com.slu.campus.online.XqeWeek
import com.slu.campus.online.userMessage
import com.slu.campus.online.weekOfTerm
import com.slu.campus.ui.XqeUiState
import com.slu.campus.widget.CampusWidgets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * Domain controller for 喜鹊儿 timetable: school search, auth + auto-relogin,
 * multi-week offline caching, Sunday next-week prefetch, and SLU building-specific bell schedules
 * with user-editable fallback classroom locations.
 */
internal class XqeFeatureController(
    private val host: CampusFeatureHost,
    private val xqeRemote: XqeRemote,
) {
    var xqePassword: String? = null
    private var nextWeekPrefetchKey: String? = null
    private var rawCurrentWeek: XqeWeek? = null
    private var rawNextWeek: XqeWeek? = null

    fun seedInitialWeeks(week: XqeWeek?, nextWeek: XqeWeek?) {
        rawCurrentWeek = week
        rawNextWeek = nextWeek
    }

    private fun resolveWeek(raw: XqeWeek, periods: Map<Int, XqePeriodTime>): XqeWeek =
        SluBellSchedule.applyToWeek(
            week = raw,
            customRooms = host.state.xqe.courseCustomRooms,
            fallbackPeriods = periods,
            customTimes = host.state.xqe.courseCustomTimes,
        )

    private fun saveTimetableCache() {
        val xqe = host.state.xqe
        val session = xqe.session ?: return
        if (xqe.terms.isEmpty() && xqe.week == null) return
        val ts = xqe.timetableUpdatedAtMs ?: System.currentTimeMillis()
        host.offlineCache.saveXqeTimetable(
            userId = session.userId,
            terms = xqe.terms,
            selectedTermCode = xqe.selectedTerm?.code,
            periodTimes = xqe.periodTimes,
            week = xqe.week,
            nextWeek = xqe.nextWeekCache,
            maxWeek = xqe.maxWeek,
            updatedAtMs = ts,
        )
        CampusWidgets.refreshAll(host.appContext)
    }

    fun clearBindError() {
        host.updateXqe { it.copy(bindError = null) }
    }

    fun loadSchools(force: Boolean = false) {
        val current = host.state.xqe
        if ("schools" in current.loading) return
        if (!force && current.schools.isNotEmpty()) return
        host.updateXqe { it.copy(loading = it.loading + "schools") }
        host.scope.launch {
            try {
                val schools = xqeRemote.schools()
                host.updateXqe { it.copy(schools = schools, loading = it.loading - "schools") }
                if (schools.isEmpty()) host.emitMessage("未获取到学校列表，请稍后重试")
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                host.updateXqe { it.copy(loading = it.loading - "schools") }
                host.emitMessage("学校列表加载失败：${e.userMessage()}")
            }
        }
    }

    fun updateSchoolQuery(query: String) {
        host.updateXqe { state ->
            val keepSelection = state.selectedSchool?.let { query.trim() == it.name || query.trim() == it.code } == true
            state.copy(
                schoolQuery = query,
                selectedSchool = if (keepSelection) state.selectedSchool else null,
                bindError = null,
            )
        }
    }

    fun selectSchool(school: XqeSchool) {
        host.updateXqe { it.copy(selectedSchool = school, schoolQuery = school.name, bindError = null) }
    }

    fun submitLogin(accountInput: String, password: String) {
        val current = host.state.xqe
        val school = current.selectedSchool
        val account = accountInput.trim()
        if (school == null) {
            host.updateXqe { it.copy(bindError = "请先搜索并选择学校") }
            return
        }
        if (account.isBlank() || password.isBlank()) {
            host.updateXqe { it.copy(bindError = "请输入喜鹊儿账号和密码") }
            return
        }
        if ("bind" in current.loading) return
        host.updateXqe { it.copy(loading = it.loading + "bind", bindError = null) }
        host.scope.launch {
            try {
                val rawSession = xqeRemote.login(school.code, account, password)
                val session = if (rawSession.schoolName.isBlank()) rawSession.copy(schoolName = school.name) else rawSession
                val (terms, periods) = coroutineScope {
                    val termsDeferred = async { xqeRemote.terms(session) }
                    val periodsDeferred = async { xqeRemote.periodTimes(session) }
                    termsDeferred.await() to periodsDeferred.await()
                }
                if (terms.isEmpty()) throw OnlineException("未获取到学期列表，请确认账号已绑定教务课表")
                val selectedTerm = terms.firstOrNull { it.isCurrent } ?: terms.first()
                val firstWeek = xqeRemote.weekTimetable(session, selectedTerm.code, 1, periods)
                val maxWeek = firstWeek.maxWeek.coerceAtLeast(1)
                val currentWeek = weekOfTerm(firstWeek.firstMonday, LocalDate.now(), maxWeek)
                val targetWeek = if (selectedTerm.isCurrent) currentWeek else 1
                val rawWeek = if (targetWeek == 1) firstWeek else xqeRemote.weekTimetable(session, selectedTerm.code, targetWeek, periods)
                val week = resolveWeek(rawWeek, periods)
                xqePassword = password
                nextWeekPrefetchKey = null
                rawCurrentWeek = rawWeek
                rawNextWeek = null
                val now = System.currentTimeMillis()
                host.updateState { state ->
                    state.copy(
                        tab = MainTab.TIMETABLE,
                        detailStack = emptyList(),
                        xqe = state.xqe.copy(
                            session = session,
                            hasStoredPassword = true,
                            loading = emptySet(),
                            bindError = null,
                            sessionExpired = false,
                            terms = terms,
                            selectedTerm = selectedTerm,
                            week = week,
                            selectedWeek = targetWeek,
                            currentWeek = currentWeek,
                            maxWeek = maxWeek,
                            selectedDay = LocalDate.now().dayOfWeek.value,
                            periodTimes = periods,
                            timetableUpdatedAtMs = now,
                            timetableFromCache = false,
                        ),
                    )
                }
                saveTimetableCache()
                host.persistOnline()
                host.emitMessage("喜鹊儿课表已同步")
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                host.updateXqe {
                    it.copy(
                        loading = it.loading - "bind",
                        bindError = e.userMessage("绑定失败，请检查学校、账号和密码"),
                    )
                }
            }
        }
    }

    private suspend fun <T> withRelogin(block: suspend (XqeSession) -> T): T {
        val current = host.state.xqe.session ?: throw OnlineException("请先绑定喜鹊儿")
        val result = try {
            block(current)
        } catch (e: OnlineException) {
            if (!e.sessionExpired) throw e
            val password = xqePassword
            if (password.isNullOrEmpty()) throw e
            val renewed = try {
                xqeRemote.login(current.schoolCode, current.account, password)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                throw OnlineException("喜鹊儿登录已过期，请重新绑定", sessionExpired = true)
            }
            val updated = if (renewed.schoolName.isBlank()) renewed.copy(schoolName = current.schoolName) else renewed
            host.updateXqe { it.copy(session = updated) }
            host.persistOnline()
            block(updated)
        }
        host.state.xqe.session?.let { latest ->
            runCatching { xqeRemote.refreshedCacheMd5(latest) }.getOrNull()?.let { md5 ->
                if (md5 != latest.cacheMd5) {
                    host.updateXqe { it.copy(session = it.session?.copy(cacheMd5 = md5)) }
                    host.persistOnline()
                }
            }
        }
        return result
    }

    private fun expireSession() {
        xqePassword = null
        nextWeekPrefetchKey = null
        rawCurrentWeek = null
        rawNextWeek = null
        host.updateXqe {
            it.copy(
                session = null,
                hasStoredPassword = false,
                loading = emptySet(),
                terms = emptyList(),
                selectedTerm = null,
                week = null,
                periodTimes = emptyMap(),
                selectedWeek = 1,
                currentWeek = 1,
                maxWeek = 20,
                nextWeekCache = null,
                timetableUpdatedAtMs = null,
                timetableFromCache = false,
                sessionExpired = true,
                bindError = null,
            )
        }
        host.offlineCache.clearXqeTimetable()
        CampusWidgets.refreshAll(host.appContext)
        host.persistOnline()
    }

    fun refreshTimetable(announce: Boolean = true) {
        val current = host.state.xqe
        if (current.session == null) return
        if ("timetable" in current.loading) return
        host.updateXqe { it.copy(loading = it.loading + "timetable") }
        host.scope.launch {
            try {
                val snapshot = host.state.xqe
                val result = withRelogin { session ->
                    val (terms, periods) = coroutineScope {
                        val termsDeferred = async { snapshot.terms.ifEmpty { xqeRemote.terms(session) } }
                        val periodsDeferred = async { snapshot.periodTimes.ifEmpty { xqeRemote.periodTimes(session) } }
                        termsDeferred.await() to periodsDeferred.await()
                    }
                    val currentTerm = terms.firstOrNull { it.isCurrent } ?: terms.firstOrNull()
                    val selectedTerm = snapshot.selectedTerm ?: currentTerm
                        ?: throw OnlineException("未获取到学期列表")
                    val initialCurrentLoad = snapshot.selectedTerm == null || snapshot.week == null
                    val week = if (initialCurrentLoad) {
                        val first = xqeRemote.weekTimetable(session, selectedTerm.code, 1, periods)
                        val maxWeek = first.maxWeek.coerceAtLeast(1)
                        val currentWeek = weekOfTerm(first.firstMonday, LocalDate.now(), maxWeek)
                        if (currentWeek == 1) {
                            first
                        } else {
                            xqeRemote.weekTimetable(session, selectedTerm.code, currentWeek, periods)
                        }
                    } else {
                        val maxWeek = snapshot.maxWeek.coerceAtLeast(1)
                        val weekNo = snapshot.selectedWeek.coerceIn(1, maxWeek)
                        xqeRemote.weekTimetable(session, selectedTerm.code, weekNo, periods)
                    }
                    XqeRefreshResult(terms, periods, selectedTerm, week)
                }
                if (host.state.xqe.session == null) return@launch
                rawCurrentWeek = result.week
                val resolvedWeek = resolveWeek(result.week, result.periods)
                val now = System.currentTimeMillis()
                host.updateXqe { state ->
                    state.copy(
                        terms = result.terms,
                        periodTimes = result.periods,
                        selectedTerm = result.term,
                        week = resolvedWeek,
                        selectedWeek = resolvedWeek.week,
                        maxWeek = resolvedWeek.maxWeek.coerceAtLeast(1),
                        currentWeek = weekOfTerm(resolvedWeek.firstMonday, LocalDate.now(), resolvedWeek.maxWeek.coerceAtLeast(1)),
                        timetableUpdatedAtMs = now,
                        timetableFromCache = false,
                    )
                }
                saveTimetableCache()
                host.persistOnline()
                nextWeekPrefetchKey = null
                prefetchNextWeekForPreview()
                if (announce) host.emitMessage("课表已刷新")
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (host.isSessionExpired(e)) {
                    expireSession()
                    host.emitMessage("喜鹊儿登录已过期，请重新绑定")
                } else {
                    val latest = host.state.xqe
                    if (announce || latest.week == null) {
                        host.emitMessage("课表刷新失败：${e.userMessage()}")
                    }
                }
            } finally {
                host.updateXqe { it.copy(loading = it.loading - "timetable") }
            }
        }
    }

    fun prefetchNextWeekForPreview() {
        val state = host.state.xqe
        val session = state.session ?: return
        val today = LocalDate.now()
        if (today.dayOfWeek.value != 7) return
        val term = state.selectedTerm ?: return
        val currentTerm = state.terms.firstOrNull { it.isCurrent } ?: return
        if (term.code != currentTerm.code) return
        val week = state.week ?: return
        val maxWeek = state.maxWeek.coerceAtLeast(1)
        val currentWeek = weekOfTerm(week.firstMonday, today, maxWeek)
        if (week.week != currentWeek || currentWeek >= maxWeek) return
        val targetWeek = currentWeek + 1
        val cached = state.nextWeekCache?.takeIf { it.week == targetWeek && it.termCode == term.code }
        if (cached != null) return
        val key = "${session.userId}:${term.code}:$targetWeek"
        if (nextWeekPrefetchKey == key) return
        nextWeekPrefetchKey = key
        val periods = state.periodTimes
        host.scope.launch {
            try {
                val rawNext = withRelogin { s -> xqeRemote.weekTimetable(s, term.code, targetWeek, periods) }
                val latest = host.state.xqe
                if (latest.session?.userId == session.userId && latest.selectedTerm?.code == term.code) {
                    rawNextWeek = rawNext
                    host.updateXqe { it.copy(nextWeekCache = resolveWeek(rawNext, periods)) }
                    saveTimetableCache()
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
            }
        }
    }

    fun openTimetableDay(week: Int, day: Int) {
        host.selectTab(MainTab.TIMETABLE)
        val current = host.state.xqe
        if (current.session == null) return
        val targetWeek = week.coerceIn(1, current.maxWeek.coerceAtLeast(1))
        selectDay(day)
        val currentTerm = current.terms.firstOrNull { it.isCurrent }
        if (currentTerm != null && current.selectedTerm?.code != currentTerm.code) {
            selectTerm(currentTerm, preferCurrentWeek = true)
            return
        }
        if (host.state.xqe.selectedWeek != targetWeek) {
            selectWeek(targetWeek)
        }
    }

    fun focusCurrentWeek() {
        val current = host.state.xqe
        if (current.session == null || "timetable" in current.loading) return
        if (current.terms.isEmpty()) {
            refreshTimetable(announce = false)
            return
        }
        val currentTerm = current.terms.firstOrNull { it.isCurrent } ?: current.terms.firstOrNull()
        if (currentTerm == null) {
            refreshTimetable(announce = false)
            return
        }
        if (current.selectedTerm?.code != currentTerm.code) {
            selectTerm(currentTerm, preferCurrentWeek = true)
            return
        }
        val targetWeek = (
            current.week?.firstMonday?.let {
                weekOfTerm(it, LocalDate.now(), current.maxWeek.coerceAtLeast(1))
            } ?: current.currentWeek
            ).coerceIn(1, current.maxWeek.coerceAtLeast(1))
        if (current.selectedWeek != targetWeek) {
            selectWeek(targetWeek)
            return
        }
        if (current.week?.termCode != currentTerm.code || current.week?.week != targetWeek || current.timetableFromCache) {
            refreshTimetable(announce = false)
        }
    }

    fun selectTerm(term: XqeTerm, preferCurrentWeek: Boolean = false) {
        val current = host.state.xqe
        if (current.session == null || "timetable" in current.loading) return
        val before = current
        val beforeRaw = rawCurrentWeek
        host.updateXqe { it.copy(selectedTerm = term, week = null, loading = it.loading + "timetable") }
        host.scope.launch {
            try {
                val result = withRelogin { session ->
                    val periods = before.periodTimes.ifEmpty { xqeRemote.periodTimes(session) }
                    val first = xqeRemote.weekTimetable(session, term.code, 1, periods)
                    val maxWeek = first.maxWeek.coerceAtLeast(1)
                    val currentWeek = weekOfTerm(first.firstMonday, LocalDate.now(), maxWeek)
                    val targetWeek = if (term.isCurrent || preferCurrentWeek) currentWeek else 1
                    val week = if (targetWeek == 1) first else xqeRemote.weekTimetable(session, term.code, targetWeek, periods)
                    XqeTermResult(periods, week, currentWeek, maxWeek, targetWeek)
                }
                if (host.state.xqe.session == null) return@launch
                rawCurrentWeek = result.week
                val resolvedWeek = resolveWeek(result.week, result.periods)
                val now = System.currentTimeMillis()
                host.updateXqe { state ->
                    state.copy(
                        selectedTerm = term,
                        week = resolvedWeek,
                        periodTimes = result.periods,
                        selectedWeek = result.targetWeek,
                        currentWeek = result.currentWeek,
                        maxWeek = result.maxWeek,
                        nextWeekCache = state.nextWeekCache?.takeIf { it.termCode == term.code },
                        timetableUpdatedAtMs = now,
                        timetableFromCache = false,
                    )
                }
                saveTimetableCache()
                host.persistOnline()
                nextWeekPrefetchKey = null
                prefetchNextWeekForPreview()
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (host.state.xqe.session == null) return@launch
                rawCurrentWeek = beforeRaw
                host.updateXqe {
                    it.copy(
                        selectedTerm = before.selectedTerm,
                        week = before.week,
                        selectedWeek = before.selectedWeek,
                        currentWeek = before.currentWeek,
                        maxWeek = before.maxWeek,
                    )
                }
                if (host.isSessionExpired(e)) {
                    expireSession()
                    host.emitMessage("喜鹊儿登录已过期，请重新绑定")
                } else {
                    host.emitMessage("切换学期失败：${e.userMessage()}")
                }
            } finally {
                host.updateXqe { it.copy(loading = it.loading - "timetable") }
            }
        }
    }

    fun selectWeek(week: Int) {
        val current = host.state.xqe
        val session = current.session ?: return
        val term = current.selectedTerm ?: return
        if ("timetable" in current.loading) return
        val target = week.coerceIn(1, current.maxWeek.coerceAtLeast(1))
        if (target == current.selectedWeek && current.week?.week == target && current.week?.termCode == term.code) return
        val previousWeek = current.selectedWeek
        val previousData = current.week
        val previousRaw = rawCurrentWeek
        host.updateXqe {
            it.copy(
                selectedWeek = target,
                week = null,
                loading = it.loading + "timetable",
                selectedTerm = term,
            )
        }
        host.scope.launch {
            try {
                val periodTimes = current.periodTimes
                val rawWeekData = withRelogin { s -> xqeRemote.weekTimetable(s, term.code, target, periodTimes) }
                if (host.state.xqe.session == null) return@launch
                rawCurrentWeek = rawWeekData
                val weekData = resolveWeek(rawWeekData, periodTimes)
                val now = System.currentTimeMillis()
                host.updateXqe { state ->
                    state.copy(
                        week = weekData,
                        selectedWeek = target,
                        maxWeek = weekData.maxWeek.coerceAtLeast(1),
                        timetableUpdatedAtMs = now,
                        timetableFromCache = false,
                    )
                }
                saveTimetableCache()
                if (target == host.state.xqe.currentWeek) {
                    nextWeekPrefetchKey = null
                    prefetchNextWeekForPreview()
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (host.state.xqe.session == null) return@launch
                if (host.isSessionExpired(e)) {
                    rawCurrentWeek = previousRaw
                    host.updateXqe { it.copy(selectedWeek = previousWeek, week = previousData) }
                    expireSession()
                    host.emitMessage("喜鹊儿登录已过期，请重新绑定")
                } else {
                    val cachedTarget = host.offlineCache.loadXqeTimetable(session.userId)?.weekFor(term.code, target)
                    if (cachedTarget != null) {
                        rawCurrentWeek = cachedTarget
                        host.updateXqe {
                            it.copy(
                                selectedWeek = target,
                                week = resolveWeek(cachedTarget, it.periodTimes),
                                timetableFromCache = true,
                            )
                        }
                        host.emitMessage("网络不可用，已展示第${target}周离线缓存")
                    } else {
                        rawCurrentWeek = previousRaw
                        host.updateXqe { it.copy(selectedWeek = previousWeek, week = previousData) }
                        host.emitMessage("切换周次失败：${e.userMessage()}")
                    }
                }
            } finally {
                host.updateXqe { it.copy(loading = it.loading - "timetable") }
            }
        }
    }

    fun selectDay(day: Int) {
        host.updateXqe { it.copy(selectedDay = day.coerceIn(1, 7)) }
    }

    /**
     * Saves or clears a manual classroom/building location for a course, immediately re-resolving
     * building-specific bell times across the timetable, home preview, alarms, and desktop widget.
     */
    fun setCourseCustomRoom(course: XqeCourse, rawRoom: String) {
        val key = SluBellSchedule.courseRoomKey(course)
        val existingTime = host.state.xqe.courseCustomTimes[key]
        setCourseCustomSchedule(
            course = course,
            rawRoom = rawRoom,
            rawStartTime = existingTime?.startTime.orEmpty(),
            rawEndTime = existingTime?.endTime.orEmpty(),
        )
    }

    /**
     * Saves or clears both custom classroom/building location and optional custom start/end times
     * for a course. Custom start/end times override building-based bell tables when provided.
     */
    fun setCourseCustomSchedule(
        course: XqeCourse,
        rawRoom: String,
        rawStartTime: String,
        rawEndTime: String,
    ): Boolean {
        val key = SluBellSchedule.courseRoomKey(course)
        val trimmedRoom = rawRoom.trim().take(36)
        val startBlank = rawStartTime.isBlank()
        val endBlank = rawEndTime.isBlank()
        val customTime: CourseTimeOverride? = when {
            startBlank && endBlank -> null
            startBlank || endBlank -> {
                host.emitMessage("请同时填写上课与下课时间，或全部留空以按楼栋自动计算")
                return false
            }
            else -> {
                val parsed = SluBellSchedule.parseTimeOverride(rawStartTime, rawEndTime)
                if (parsed == null) {
                    host.emitMessage("请填写有效的 24 小时制时间，且下课时间需晚于上课时间")
                    return false
                }
                parsed
            }
        }

        val nextRooms = host.state.xqe.courseCustomRooms.toMutableMap()
        if (trimmedRoom.isBlank()) nextRooms.remove(key) else nextRooms[key] = trimmedRoom

        val nextTimes = host.state.xqe.courseCustomTimes.toMutableMap()
        if (customTime == null) nextTimes.remove(key) else nextTimes[key] = customTime

        host.store.saveCourseCustomRooms(nextRooms)
        host.store.saveCourseCustomTimes(nextTimes)
        host.updateXqe { state ->
            val periods = state.periodTimes
            val baseWeek = rawCurrentWeek ?: state.week
            val updatedWeek = baseWeek?.let { SluBellSchedule.applyToWeek(it, nextRooms, periods, nextTimes) }
            val baseNext = rawNextWeek ?: state.nextWeekCache
            val updatedNext = baseNext?.let { SluBellSchedule.applyToWeek(it, nextRooms, periods, nextTimes) }
            state.copy(
                courseCustomRooms = nextRooms,
                courseCustomTimes = nextTimes,
                week = updatedWeek,
                nextWeekCache = updatedNext,
            )
        }
        saveTimetableCache()
        val group = if (trimmedRoom.isNotBlank()) SluBellSchedule.detectBuildingGroup(trimmedRoom) else null
        host.emitMessage(
            when {
                customTime != null && trimmedRoom.isNotBlank() ->
                    "已保存地点「$trimmedRoom」与自定义时间 ${customTime.startTime}-${customTime.endTime}"
                customTime != null ->
                    "已保存自定义上课时间 ${customTime.startTime}-${customTime.endTime}"
                trimmedRoom.isBlank() ->
                    "已恢复默认上课地点与时间"
                group != null ->
                    "已保存地点「$trimmedRoom」，自动匹配 ${group.label} 上课时间"
                else ->
                    "已保存地点「$trimmedRoom」（未匹配特定教学楼，沿用默认作息）"
            },
        )
        return true
    }

    fun logout() {
        xqePassword = null
        nextWeekPrefetchKey = null
        rawCurrentWeek = null
        rawNextWeek = null
        host.updateXqe { state ->
            XqeUiState(
                schools = state.schools,
                schoolQuery = "",
                selectedSchool = null,
                selectedDay = LocalDate.now().dayOfWeek.value,
                courseCustomRooms = state.courseCustomRooms,
                courseCustomTimes = state.courseCustomTimes,
            )
        }
        host.offlineCache.clearXqeTimetable()
        CampusWidgets.refreshAll(host.appContext)
        host.persistOnline()
        host.emitMessage("已解除喜鹊儿绑定")
    }

    private data class XqeRefreshResult(
        val terms: List<XqeTerm>,
        val periods: Map<Int, XqePeriodTime>,
        val term: XqeTerm,
        val week: XqeWeek,
    )

    private data class XqeTermResult(
        val periods: Map<Int, XqePeriodTime>,
        val week: XqeWeek,
        val currentWeek: Int,
        val maxWeek: Int,
        val targetWeek: Int,
    )
}
