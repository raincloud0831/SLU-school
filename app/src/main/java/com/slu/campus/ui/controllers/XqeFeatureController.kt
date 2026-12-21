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
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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
    private var authGeneration: Long = 0L
    private var termsSyncedOnline: Boolean = false
    private var nextWeekPrefetchKey: String? = null
    private var rawCurrentWeek: XqeWeek? = null
    private var rawNextWeek: XqeWeek? = null
    private val inFlightJobs = mutableSetOf<Job>()

    private fun launchTracked(block: suspend () -> Unit): Job {
        val job = host.scope.launch(start = CoroutineStart.LAZY) {
            block()
        }
        synchronized(inFlightJobs) { inFlightJobs.add(job) }
        job.invokeOnCompletion {
            synchronized(inFlightJobs) { inFlightJobs.remove(job) }
        }
        job.start()
        return job
    }

    private fun cancelInFlightJobs() {
        val snapshot = synchronized(inFlightJobs) {
            inFlightJobs.toList().also { inFlightJobs.clear() }
        }
        snapshot.forEach { it.cancel() }
    }

    private fun isSameAuth(generation: Long, session: XqeSession): Boolean {
        val current = host.state.xqe.session ?: return false
        return authGeneration == generation &&
            current.userId == session.userId &&
            current.account == session.account &&
            current.schoolCode == session.schoolCode
    }

    private fun scopeKeyFor(session: XqeSession?, termCode: String?): String? {
        if (session == null) return null
        val term = termCode?.trim().orEmpty()
        if (session.userId.isBlank() || term.isBlank()) return null
        return SluBellSchedule.scheduleScopeKey(session.schoolCode, session.userId, term)
    }

    private fun loadScopedOverrides(session: XqeSession?, termCode: String?): Pair<Map<String, String>, Map<String, CourseTimeOverride>> {
        val scope = scopeKeyFor(session, termCode) ?: return emptyMap<String, String>() to emptyMap()
        return host.store.loadScopedCourseCustomRooms(scope) to host.store.loadScopedCourseCustomTimes(scope)
    }

    fun seedInitialWeeks(week: XqeWeek?, nextWeek: XqeWeek?) {
        rawCurrentWeek = week
        rawNextWeek = nextWeek
    }

    private fun resolveWeek(
        raw: XqeWeek,
        periods: Map<Int, XqePeriodTime>,
        customRooms: Map<String, String> = host.state.xqe.courseCustomRooms,
        customTimes: Map<String, CourseTimeOverride> = host.state.xqe.courseCustomTimes,
    ): XqeWeek =
        SluBellSchedule.applyToWeek(
            week = raw,
            customRooms = customRooms,
            fallbackPeriods = periods,
            customTimes = customTimes,
        )

    private fun saveTimetableCache() {
        val xqe = host.state.xqe
        val session = xqe.session ?: return
        val rawWeekToSave = rawCurrentWeek?.takeIf {
            xqe.week == null || (it.termCode == xqe.week.termCode && it.week == xqe.week.week)
        } ?: xqe.week
        val rawNextToSave = rawNextWeek?.takeIf {
            xqe.nextWeekCache == null || (it.termCode == xqe.nextWeekCache.termCode && it.week == xqe.nextWeekCache.week)
        } ?: xqe.nextWeekCache
        if (xqe.terms.isEmpty() && rawWeekToSave == null) return
        val ts = xqe.timetableUpdatedAtMs ?: System.currentTimeMillis()
        host.offlineCache.saveXqeTimetable(
            userId = session.userId,
            terms = xqe.terms,
            selectedTermCode = xqe.selectedTerm?.code,
            periodTimes = xqe.periodTimes,
            week = rawWeekToSave,
            nextWeek = rawNextToSave,
            maxWeek = xqe.maxWeek,
            updatedAtMs = ts,
            schoolCode = session.schoolCode,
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
        val bindGen = ++authGeneration
        cancelInFlightJobs()
        host.updateXqe { it.copy(loading = it.loading + "bind", bindError = null) }
        launchTracked {
            try {
                val rawSession = xqeRemote.login(school.code, account, password)
                if (authGeneration != bindGen) return@launchTracked
                val session = if (rawSession.schoolName.isBlank()) rawSession.copy(schoolName = school.name) else rawSession
                val (terms, periods) = coroutineScope {
                    val termsDeferred = async { xqeRemote.terms(session) }
                    val periodsDeferred = async { xqeRemote.periodTimes(session) }
                    termsDeferred.await() to periodsDeferred.await()
                }
                if (authGeneration != bindGen) return@launchTracked
                if (terms.isEmpty()) throw OnlineException("未获取到学期列表，请确认账号已绑定教务课表")
                val selectedTerm = terms.firstOrNull { it.isCurrent } ?: terms.first()
                val firstWeek = xqeRemote.weekTimetable(session, selectedTerm.code, 1, periods)
                val maxWeek = firstWeek.maxWeek.coerceAtLeast(1)
                val currentWeek = weekOfTerm(firstWeek.firstMonday, LocalDate.now(), maxWeek)
                val targetWeek = if (selectedTerm.isCurrent) currentWeek else 1
                val rawWeek = if (targetWeek == 1) firstWeek else xqeRemote.weekTimetable(session, selectedTerm.code, targetWeek, periods)
                if (authGeneration != bindGen) return@launchTracked
                val (scopedRooms, scopedTimes) = loadScopedOverrides(session, selectedTerm.code)
                val week = resolveWeek(rawWeek, periods, scopedRooms, scopedTimes)
                xqePassword = password
                termsSyncedOnline = true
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
                            courseCustomRooms = scopedRooms,
                            courseCustomTimes = scopedTimes,
                        ),
                    )
                }
                saveTimetableCache()
                host.persistOnline()
                host.emitMessage("喜鹊儿课表已同步")
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (authGeneration != bindGen) return@launchTracked
                host.updateXqe {
                    it.copy(
                        loading = it.loading - "bind",
                        bindError = e.userMessage("绑定失败，请检查学校、账号和密码"),
                    )
                }
            }
        }
    }

    private suspend fun <T> withRelogin(expectedGeneration: Long, block: suspend (XqeSession) -> T): T {
        val current = host.state.xqe.session ?: throw OnlineException("请先绑定喜鹊儿")
        if (authGeneration != expectedGeneration) throw CancellationException("XQE auth batch invalidated")
        val result = try {
            block(current)
        } catch (e: OnlineException) {
            if (!e.sessionExpired) throw e
            if (!isSameAuth(expectedGeneration, current)) throw CancellationException("XQE unbound before relogin")
            val password = xqePassword
            if (password.isNullOrEmpty()) throw e
            val renewed = try {
                xqeRemote.login(current.schoolCode, current.account, password)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                throw OnlineException("喜鹊儿登录已过期，请重新绑定", sessionExpired = true)
            }
            if (!isSameAuth(expectedGeneration, current)) {
                throw CancellationException("XQE unbound during relogin")
            }
            val updated = if (renewed.schoolName.isBlank()) renewed.copy(schoolName = current.schoolName) else renewed
            host.updateXqe { state ->
                if (!isSameAuth(expectedGeneration, current)) state else state.copy(session = updated)
            }
            if (!isSameAuth(expectedGeneration, current)) {
                throw CancellationException("XQE unbound before persist")
            }
            host.persistOnline()
            block(updated)
        }
        if (isSameAuth(expectedGeneration, current)) {
            host.state.xqe.session?.let { latest ->
                runCatching { xqeRemote.refreshedCacheMd5(latest) }.getOrNull()?.let { md5 ->
                    if (md5 != latest.cacheMd5 && isSameAuth(expectedGeneration, current)) {
                        host.updateXqe { it.copy(session = it.session?.copy(cacheMd5 = md5)) }
                        host.persistOnline()
                    }
                }
            }
        }
        return result
    }

    private fun expireSession() {
        authGeneration++
        cancelInFlightJobs()
        xqePassword = null
        termsSyncedOnline = false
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
                courseCustomRooms = emptyMap(),
                courseCustomTimes = emptyMap(),
            )
        }
        host.offlineCache.clearXqeTimetable()
        CampusWidgets.refreshAll(host.appContext)
        host.persistOnline()
    }

    fun refreshTimetable(announce: Boolean = true) {
        val current = host.state.xqe
        val session = current.session ?: return
        if ("timetable" in current.loading) return
        val gen = authGeneration
        host.updateXqe { it.copy(loading = it.loading + "timetable") }
        launchTracked {
            try {
                val snapshot = host.state.xqe
                val shouldRefreshMeta = announce || !termsSyncedOnline || snapshot.timetableFromCache ||
                    snapshot.terms.isEmpty() || snapshot.periodTimes.isEmpty()
                val result = withRelogin(gen) { activeSession ->
                    val (terms, periods) = coroutineScope {
                        val termsDeferred = async {
                            if (shouldRefreshMeta) {
                                xqeRemote.terms(activeSession).ifEmpty { snapshot.terms }
                            } else {
                                snapshot.terms
                            }
                        }
                        val periodsDeferred = async {
                            if (shouldRefreshMeta) {
                                xqeRemote.periodTimes(activeSession).ifEmpty { snapshot.periodTimes }
                            } else {
                                snapshot.periodTimes
                            }
                        }
                        termsDeferred.await() to periodsDeferred.await()
                    }
                    val newCurrentTerm = terms.firstOrNull { it.isCurrent } ?: terms.firstOrNull()
                    val oldCurrentTerm = snapshot.terms.firstOrNull { it.isCurrent }
                    val wasOnOldCurrent = snapshot.selectedTerm == null ||
                        snapshot.selectedTerm.code == oldCurrentTerm?.code ||
                        terms.none { it.code == snapshot.selectedTerm.code }
                    val selectedTerm = when {
                        wasOnOldCurrent && newCurrentTerm != null -> newCurrentTerm
                        snapshot.selectedTerm != null -> terms.firstOrNull { it.code == snapshot.selectedTerm.code } ?: newCurrentTerm
                        else -> newCurrentTerm
                    } ?: throw OnlineException("未获取到学期列表")
                    val termChanged = snapshot.selectedTerm?.code != selectedTerm.code
                    val initialCurrentLoad = termChanged || snapshot.week == null
                    val week = if (initialCurrentLoad) {
                        val first = xqeRemote.weekTimetable(activeSession, selectedTerm.code, 1, periods)
                        val maxWeek = first.maxWeek.coerceAtLeast(1)
                        val currentWeek = weekOfTerm(first.firstMonday, LocalDate.now(), maxWeek)
                        if (currentWeek == 1) {
                            first
                        } else {
                            xqeRemote.weekTimetable(activeSession, selectedTerm.code, currentWeek, periods)
                        }
                    } else {
                        val maxWeek = snapshot.maxWeek.coerceAtLeast(1)
                        val weekNo = snapshot.selectedWeek.coerceIn(1, maxWeek)
                        xqeRemote.weekTimetable(activeSession, selectedTerm.code, weekNo, periods)
                    }
                    XqeRefreshResult(terms, periods, selectedTerm, week)
                }
                if (!isSameAuth(gen, session)) return@launchTracked
                val activeSession = host.state.xqe.session ?: return@launchTracked
                val (scopedRooms, scopedTimes) = loadScopedOverrides(activeSession, result.term.code)
                termsSyncedOnline = true
                rawCurrentWeek = result.week
                val resolvedWeek = resolveWeek(result.week, result.periods, scopedRooms, scopedTimes)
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
                        nextWeekCache = state.nextWeekCache?.takeIf { it.termCode == result.term.code },
                        timetableUpdatedAtMs = now,
                        timetableFromCache = false,
                        courseCustomRooms = scopedRooms,
                        courseCustomTimes = scopedTimes,
                    )
                }
                saveTimetableCache()
                host.persistOnline()
                nextWeekPrefetchKey = null
                prefetchNextWeekForPreview()
                if (announce) host.emitMessage("课表已刷新")
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isSameAuth(gen, session)) return@launchTracked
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
                if (authGeneration == gen) {
                    host.updateXqe { it.copy(loading = it.loading - "timetable") }
                }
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
        val gen = authGeneration
        launchTracked {
            try {
                val rawNext = withRelogin(gen) { s -> xqeRemote.weekTimetable(s, term.code, targetWeek, periods) }
                val latest = host.state.xqe
                if (isSameAuth(gen, session) && latest.selectedTerm?.code == term.code) {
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
        if (current.currentWeek != targetWeek) {
            host.updateXqe { it.copy(currentWeek = targetWeek) }
        }
        if (current.selectedWeek != targetWeek) {
            selectWeek(targetWeek)
            return
        }
        if (current.week?.termCode != currentTerm.code || current.week.week != targetWeek || current.timetableFromCache) {
            refreshTimetable(announce = false)
        }
    }

    fun selectTerm(term: XqeTerm, preferCurrentWeek: Boolean = false) {
        val current = host.state.xqe
        val session = current.session ?: return
        if ("timetable" in current.loading) return
        val before = current
        val beforeRaw = rawCurrentWeek
        val gen = authGeneration
        host.updateXqe { it.copy(selectedTerm = term, week = null, loading = it.loading + "timetable") }
        launchTracked {
            try {
                val result = withRelogin(gen) { activeSession ->
                    val periods = before.periodTimes.ifEmpty { xqeRemote.periodTimes(activeSession) }
                    val first = xqeRemote.weekTimetable(activeSession, term.code, 1, periods)
                    val maxWeek = first.maxWeek.coerceAtLeast(1)
                    val currentWeek = weekOfTerm(first.firstMonday, LocalDate.now(), maxWeek)
                    val targetWeek = if (term.isCurrent || preferCurrentWeek) currentWeek else 1
                    val week = if (targetWeek == 1) first else xqeRemote.weekTimetable(activeSession, term.code, targetWeek, periods)
                    XqeTermResult(periods, week, currentWeek, maxWeek, targetWeek)
                }
                if (!isSameAuth(gen, session)) return@launchTracked
                val activeSession = host.state.xqe.session ?: return@launchTracked
                val (scopedRooms, scopedTimes) = loadScopedOverrides(activeSession, term.code)
                rawCurrentWeek = result.week
                val resolvedWeek = resolveWeek(result.week, result.periods, scopedRooms, scopedTimes)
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
                        courseCustomRooms = scopedRooms,
                        courseCustomTimes = scopedTimes,
                    )
                }
                saveTimetableCache()
                host.persistOnline()
                nextWeekPrefetchKey = null
                prefetchNextWeekForPreview()
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isSameAuth(gen, session)) return@launchTracked
                rawCurrentWeek = beforeRaw
                host.updateXqe {
                    it.copy(
                        selectedTerm = before.selectedTerm,
                        week = before.week,
                        selectedWeek = before.selectedWeek,
                        currentWeek = before.currentWeek,
                        maxWeek = before.maxWeek,
                        courseCustomRooms = before.courseCustomRooms,
                        courseCustomTimes = before.courseCustomTimes,
                    )
                }
                if (host.isSessionExpired(e)) {
                    expireSession()
                    host.emitMessage("喜鹊儿登录已过期，请重新绑定")
                } else {
                    host.emitMessage("切换学期失败：${e.userMessage()}")
                }
            } finally {
                if (authGeneration == gen) {
                    host.updateXqe { it.copy(loading = it.loading - "timetable") }
                }
            }
        }
    }

    fun selectWeek(week: Int) {
        val current = host.state.xqe
        val session = current.session ?: return
        val term = current.selectedTerm ?: return
        if ("timetable" in current.loading) return
        val target = week.coerceIn(1, current.maxWeek.coerceAtLeast(1))
        if (target == current.selectedWeek && current.week?.week == target && current.week.termCode == term.code) {
            val recomputed = current.week.firstMonday?.let {
                weekOfTerm(it, LocalDate.now(), current.maxWeek.coerceAtLeast(1))
            }
            if (recomputed != null && recomputed != current.currentWeek) {
                host.updateXqe { it.copy(currentWeek = recomputed) }
            }
            return
        }
        val previousWeek = current.selectedWeek
        val previousData = current.week
        val previousRaw = rawCurrentWeek
        val gen = authGeneration
        host.updateXqe {
            it.copy(
                selectedWeek = target,
                week = null,
                loading = it.loading + "timetable",
                selectedTerm = term,
            )
        }
        launchTracked {
            try {
                val periodTimes = current.periodTimes
                val rawWeekData = withRelogin(gen) { s -> xqeRemote.weekTimetable(s, term.code, target, periodTimes) }
                if (!isSameAuth(gen, session)) return@launchTracked
                rawCurrentWeek = rawWeekData
                val weekData = resolveWeek(rawWeekData, periodTimes)
                val computedMax = weekData.maxWeek.coerceAtLeast(1)
                val computedCurrent = weekOfTerm(weekData.firstMonday, LocalDate.now(), computedMax)
                val now = System.currentTimeMillis()
                host.updateXqe { state ->
                    state.copy(
                        week = weekData,
                        selectedWeek = target,
                        currentWeek = computedCurrent,
                        maxWeek = computedMax,
                        timetableUpdatedAtMs = now,
                        timetableFromCache = false,
                    )
                }
                saveTimetableCache()
                if (target == computedCurrent) {
                    nextWeekPrefetchKey = null
                    prefetchNextWeekForPreview()
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isSameAuth(gen, session)) return@launchTracked
                if (host.isSessionExpired(e)) {
                    rawCurrentWeek = previousRaw
                    host.updateXqe { it.copy(selectedWeek = previousWeek, week = previousData) }
                    expireSession()
                    host.emitMessage("喜鹊儿登录已过期，请重新绑定")
                } else {
                    val cachedTarget = host.offlineCache.loadXqeTimetable(session.userId)?.weekFor(term.code, target)
                    if (cachedTarget != null) {
                        rawCurrentWeek = cachedTarget
                        val computedMax = cachedTarget.maxWeek.coerceAtLeast(1)
                        val computedCurrent = weekOfTerm(cachedTarget.firstMonday, LocalDate.now(), computedMax)
                        host.updateXqe {
                            it.copy(
                                selectedWeek = target,
                                currentWeek = computedCurrent,
                                maxWeek = computedMax,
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
                if (authGeneration == gen) {
                    host.updateXqe { it.copy(loading = it.loading - "timetable") }
                }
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

        val xqe = host.state.xqe
        val scope = scopeKeyFor(xqe.session, xqe.selectedTerm?.code ?: xqe.week?.termCode)
        if (scope != null) {
            host.store.saveScopedCourseCustomRooms(scope, nextRooms)
            host.store.saveScopedCourseCustomTimes(scope, nextTimes)
        } else {
            host.store.saveCourseCustomRooms(nextRooms)
            host.store.saveCourseCustomTimes(nextTimes)
        }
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
        authGeneration++
        cancelInFlightJobs()
        xqePassword = null
        termsSyncedOnline = false
        nextWeekPrefetchKey = null
        rawCurrentWeek = null
        rawNextWeek = null
        host.updateXqe { state ->
            XqeUiState(
                schools = state.schools,
                schoolQuery = "",
                selectedSchool = null,
                selectedDay = LocalDate.now().dayOfWeek.value,
                courseCustomRooms = emptyMap(),
                courseCustomTimes = emptyMap(),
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
