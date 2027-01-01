package com.slu.campus.ui.controllers

import com.slu.campus.data.MainTab
import com.slu.campus.domain.CourseTimeOverride
import com.slu.campus.domain.SluBellSchedule
import com.slu.campus.online.OnlineException
import com.slu.campus.online.XiqueerJwApi
import com.slu.campus.online.XqeCourse
import com.slu.campus.online.XqeCustomExam
import com.slu.campus.online.XqeEvaluationTask
import com.slu.campus.online.XqeExamRound
import com.slu.campus.online.XqeGradeFlag
import com.slu.campus.online.XqeJwRemote
import com.slu.campus.online.XqePeriodTime
import com.slu.campus.online.XqeRemote
import com.slu.campus.online.XqeSchool
import com.slu.campus.online.XqeSession
import com.slu.campus.online.XqeTeacherRef
import com.slu.campus.online.XqeTerm
import com.slu.campus.online.XqeWeek
import com.slu.campus.online.userMessage
import com.slu.campus.online.weekOfTerm
import com.slu.campus.ui.XqeAcademicUiState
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
import java.util.UUID

/**
 * Domain controller for 喜鹊儿 timetable: school search, auth + auto-relogin,
 * multi-week offline caching, Sunday next-week prefetch, and SLU building-specific bell schedules
 * with user-editable fallback classroom locations.
 */
internal class XqeFeatureController(
    private val host: CampusFeatureHost,
    private val xqeRemote: XqeRemote,
    private val xqeJwRemote: XqeJwRemote = XiqueerJwApi(),
) {
    var xqePassword: String? = null
    private var authGeneration: Long = 0L
    private var termsSyncedOnline: Boolean = false
    private var nextWeekPrefetchKey: String? = null
    private var rawCurrentWeek: XqeWeek? = null
    private var rawNextWeek: XqeWeek? = null
    private var freeRoomsJob: Job? = null
    private var freeRoomsRequestSeq: Long = 0L
    private var teacherSearchJob: Job? = null
    private var teacherSearchSeq: Long = 0L
    private var teacherWeekJob: Job? = null
    private var teacherWeekSeq: Long = 0L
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

    private fun customExamScopeFor(session: XqeSession?): String? {
        if (session == null) return null
        if (session.schoolCode.isBlank() || session.userId.isBlank()) return null
        return "${session.schoolCode.trim()}:${session.userId.trim()}"
    }

    private fun loadScopedOverrides(session: XqeSession?, termCode: String?): Pair<Map<String, String>, Map<String, CourseTimeOverride>> {
        val scope = scopeKeyFor(session, termCode) ?: return emptyMap<String, String>() to emptyMap()
        return host.store.loadScopedCourseCustomRooms(scope) to host.store.loadScopedCourseCustomTimes(scope)
    }

    fun seedInitialWeeks(week: XqeWeek?, nextWeek: XqeWeek?) {
        rawCurrentWeek = week
        rawNextWeek = nextWeek
    }

    /** Reloads custom classroom/time overrides for the active term (e.g. after config import). */
    fun reloadCustomScheduleOverrides() {
        val xqe = host.state.xqe
        val termCode = xqe.selectedTerm?.code ?: xqe.week?.termCode
        val scope = scopeKeyFor(xqe.session, termCode)
        val rooms = if (scope != null) host.store.loadScopedCourseCustomRooms(scope) else host.store.loadCourseCustomRooms()
        val times = if (scope != null) host.store.loadScopedCourseCustomTimes(scope) else host.store.loadCourseCustomTimes()
        host.updateXqe { state ->
            val periods = state.periodTimes
            val baseWeek = rawCurrentWeek ?: state.week
            val updatedWeek = baseWeek?.let { SluBellSchedule.applyToWeek(it, rooms, periods, times) }
            val baseNext = rawNextWeek ?: state.nextWeekCache
            val updatedNext = baseNext?.let { SluBellSchedule.applyToWeek(it, rooms, periods, times) }
            state.copy(
                courseCustomRooms = rooms,
                courseCustomTimes = times,
                week = updatedWeek,
                nextWeekCache = updatedNext,
            )
        }
        saveTimetableCache()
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
                val session = rawSession.copy(
                    schoolName = rawSession.schoolName.ifBlank { school.name },
                    serviceUrl = rawSession.serviceUrl.ifBlank { school.serviceUrl },
                )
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
                            academic = XqeAcademicUiState(
                                customExams = customExamScopeFor(session)
                                    ?.let(host.store::loadCustomXqeExams).orEmpty(),
                            ),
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
        freeRoomsJob = null
        freeRoomsRequestSeq++
        teacherSearchJob = null
        teacherSearchSeq++
        teacherWeekJob = null
        teacherWeekSeq++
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
                academic = XqeAcademicUiState(),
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
                    if (latest.week != null) {
                        host.updateXqe { it.copy(timetableFromCache = true) }
                        if (announce) {
                            host.emitMessage("学校服务器暂不可连接，继续展示本地缓存课表")
                        }
                    } else {
                        val cached = host.offlineCache.loadXqeTimetable(session.userId)
                        val cachedTerm = cached?.terms?.firstOrNull { it.isCurrent }
                            ?: cached?.terms?.firstOrNull { it.code == cached.selectedTermCode }
                            ?: cached?.terms?.firstOrNull()
                        val termCode = cachedTerm?.code ?: cached?.selectedTermCode.orEmpty()
                        val anyWeek = cached?.weeks?.values?.firstOrNull { it.termCode == termCode }
                            ?: cached?.weeks?.values?.firstOrNull()
                        val computedMax = maxOf(cached?.maxWeek ?: 20, anyWeek?.maxWeek ?: 1).coerceAtLeast(1)
                        val computedCurrent = anyWeek?.let { weekOfTerm(it.firstMonday, LocalDate.now(), computedMax) } ?: 1
                        val rawFallback = cached?.weekFor(termCode, computedCurrent) ?: anyWeek
                        if (cached != null && rawFallback != null) {
                            val (scopedRooms, scopedTimes) = loadScopedOverrides(session, rawFallback.termCode)
                            rawCurrentWeek = rawFallback
                            val resolved = resolveWeek(rawFallback, cached.periodTimes, scopedRooms, scopedTimes)
                            host.updateXqe { state ->
                                state.copy(
                                    terms = cached.terms.ifEmpty { state.terms },
                                    periodTimes = cached.periodTimes.ifEmpty { state.periodTimes },
                                    selectedTerm = cachedTerm ?: state.selectedTerm,
                                    week = resolved,
                                    selectedWeek = resolved.week,
                                    currentWeek = computedCurrent,
                                    maxWeek = computedMax,
                                    timetableUpdatedAtMs = cached.updatedAtMs,
                                    timetableFromCache = true,
                                    courseCustomRooms = scopedRooms,
                                    courseCustomTimes = scopedTimes,
                                )
                            }
                            host.emitMessage("学校服务器无法连接，已加载本地缓存课表")
                        } else if (announce || latest.week == null) {
                            host.emitMessage("课表刷新失败：${e.userMessage()}")
                        }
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
            selectTerm(currentTerm, requestedWeek = week)
            return
        }
        if (current.selectedTerm == null) focusCurrentWeek() else selectWeek(targetWeek)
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

    fun selectTerm(term: XqeTerm, preferCurrentWeek: Boolean = false, requestedWeek: Int? = null) {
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
                    val targetWeek = requestedWeek?.coerceIn(1, maxWeek)
                        ?: if (term.isCurrent || preferCurrentWeek) currentWeek else 1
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
                if (host.isSessionExpired(e)) {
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
                    expireSession()
                    host.emitMessage("喜鹊儿登录已过期，请重新绑定")
                } else {
                    val cached = host.offlineCache.loadXqeTimetable(session.userId)
                    val termWeeks = cached?.weeks?.values?.filter { it.termCode == term.code }.orEmpty()
                    val sample = termWeeks.firstOrNull()
                    if (cached != null && sample != null) {
                        val computedMax = maxOf(cached.maxWeek, sample.maxWeek).coerceAtLeast(1)
                        val computedCurrent = weekOfTerm(sample.firstMonday, LocalDate.now(), computedMax)
                        val targetWeek = requestedWeek?.coerceIn(1, computedMax)
                            ?: if (term.isCurrent || preferCurrentWeek) computedCurrent else 1
                        val rawCached = cached.weekFor(term.code, targetWeek) ?: sample
                        val (scopedRooms, scopedTimes) = loadScopedOverrides(session, term.code)
                        rawCurrentWeek = rawCached
                        val periods = before.periodTimes.ifEmpty { cached.periodTimes }
                        val resolved = resolveWeek(rawCached, periods, scopedRooms, scopedTimes)
                        host.updateXqe {
                            it.copy(
                                selectedTerm = term,
                                week = resolved,
                                periodTimes = periods,
                                selectedWeek = resolved.week,
                                currentWeek = computedCurrent,
                                maxWeek = computedMax,
                                timetableUpdatedAtMs = cached.updatedAtMs,
                                timetableFromCache = true,
                                courseCustomRooms = scopedRooms,
                                courseCustomTimes = scopedTimes,
                            )
                        }
                        host.emitMessage("学校服务器无法连接，已展示该学期离线缓存课表")
                    } else {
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
                        host.emitMessage("切换学期失败：${e.userMessage()}")
                    }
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
        freeRoomsJob = null
        freeRoomsRequestSeq++
        teacherSearchJob = null
        teacherSearchSeq++
        teacherWeekJob = null
        teacherWeekSeq++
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

    // -------------------------------------------------------------------------
    // M2: Read-only Academic Queries (pyfa / getStucj / djkscj / oriKsap / xlcx / zxsj / kxjs)
    // -------------------------------------------------------------------------

    private fun updateAcademic(transform: (XqeAcademicUiState) -> XqeAcademicUiState) {
        host.updateXqe { it.copy(academic = transform(it.academic)) }
    }

    fun loadTrainingPlan(force: Boolean = false) {
        val xqe = host.state.xqe
        val session = xqe.session ?: return
        if (xqe.academic.trainingPlanLoading) return
        if (xqe.academic.trainingPlanLoaded && !force) return
        val gen = authGeneration
        updateAcademic { it.copy(loading = it.loading + "pyfa", trainingPlanError = null) }
        launchTracked {
            try {
                val plan = withRelogin(gen) { activeSession -> xqeJwRemote.trainingPlan(activeSession) }
                if (!isSameAuth(gen, session)) return@launchTracked
                val now = System.currentTimeMillis()
                host.offlineCache.saveXqeTrainingPlan(session.userId, plan, now)
                updateAcademic {
                    it.copy(
                        loading = it.loading - "pyfa",
                        trainingPlan = plan,
                        trainingPlanLoaded = true,
                        trainingPlanError = null,
                        trainingPlanFromCache = false,
                        trainingPlanUpdatedAtMs = now,
                    )
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isSameAuth(gen, session)) return@launchTracked
                if (host.isSessionExpired(e)) {
                    expireSession()
                    host.emitMessage("喜鹊儿登录已过期，请重新绑定")
                } else {
                    val cached = host.offlineCache.loadXqeTrainingPlan(session.userId)
                    val fallbackPlan = cached?.plan ?: host.state.xqe.academic.trainingPlan
                    if (fallbackPlan != null) {
                        updateAcademic {
                            it.copy(
                                loading = it.loading - "pyfa",
                                trainingPlan = fallbackPlan,
                                trainingPlanLoaded = true,
                                trainingPlanError = null,
                                trainingPlanFromCache = true,
                                trainingPlanUpdatedAtMs = cached?.updatedAtMs ?: it.trainingPlanUpdatedAtMs,
                            )
                        }
                        host.emitMessage("学校服务器无法连接，已展示本地缓存的培养方案")
                    } else {
                        updateAcademic {
                            it.copy(
                                loading = it.loading - "pyfa",
                                trainingPlanLoaded = true,
                                trainingPlanError = e.userMessage("培养方案加载失败"),
                            )
                        }
                    }
                }
            } finally {
                if (authGeneration == gen) updateAcademic { it.copy(loading = it.loading - "pyfa") }
            }
        }
    }

    fun loadGrades(
        termCode: String? = null,
        flag: XqeGradeFlag = host.state.xqe.academic.gradeFlag,
        force: Boolean = false,
    ) {
        val xqe = host.state.xqe
        val session = xqe.session ?: return
        if (xqe.academic.gradesLoading) return
        val requestedTerm = termCode?.takeIf { it.isNotBlank() } ?: xqe.academic.selectedGradeTermCode
        if (!force && xqe.academic.gradesLoaded && requestedTerm == xqe.academic.selectedGradeTermCode &&
            flag == xqe.academic.gradeFlag
        ) {
            return
        }
        val gen = authGeneration
        updateAcademic {
            it.copy(
                loading = it.loading + "grades",
                gradeFlag = flag,
                selectedGradeTermCode = requestedTerm ?: it.selectedGradeTermCode,
                gradesError = null,
                levelExamsError = null,
            )
        }
        launchTracked {
            try {
                val result = withRelogin(gen) { activeSession ->
                    val availableTerms = if (xqe.academic.gradeTerms.isNotEmpty() && !force) {
                        xqe.academic.gradeTerms
                    } else {
                        xqeRemote.gradeTerms(activeSession)
                    }
                    val targetTerm = requestedTerm?.takeIf { code -> availableTerms.isEmpty() || availableTerms.any { it.code == code } }
                        ?: availableTerms.firstOrNull { it.isCurrent }?.code
                        ?: availableTerms.firstOrNull()?.code
                        ?: xqe.selectedTerm?.code
                        ?: ""
                    val (summary, levelExams, levelError) = coroutineScope {
                        val gradesDeferred = async {
                            if (targetTerm.isBlank()) null else xqeRemote.grades(activeSession, targetTerm, flag)
                        }
                        val levelDeferred = async {
                            runCatching { xqeJwRemote.levelExams(activeSession) }
                        }
                        val levelRes = levelDeferred.await()
                        Triple(
                            gradesDeferred.await(),
                            levelRes.getOrNull(),
                            levelRes.exceptionOrNull()?.let { err ->
                                if (err is CancellationException) throw err
                                err.userMessage("等级考试成绩查询失败")
                            },
                        )
                    }
                    XqeGradeLoadResult(availableTerms, targetTerm.takeIf { it.isNotBlank() }, summary, levelExams, levelError)
                }
                if (!isSameAuth(gen, session)) return@launchTracked
                val now = System.currentTimeMillis()
                val mergedLevels = result.levelExams ?: host.state.xqe.academic.levelExams
                host.offlineCache.saveXqeGrades(
                    userId = session.userId,
                    gradeTerms = result.terms,
                    summary = result.summary,
                    levelExams = result.levelExams,
                    updatedAtMs = now,
                )
                updateAcademic {
                    it.copy(
                        loading = it.loading - "grades",
                        gradeTerms = result.terms,
                        selectedGradeTermCode = result.selectedTermCode,
                        gradeFlag = flag,
                        gradeSummary = result.summary,
                        gradesLoaded = true,
                        gradesError = null,
                        gradesFromCache = false,
                        gradesUpdatedAtMs = now,
                        levelExams = mergedLevels,
                        levelExamsLoaded = true,
                        levelExamsError = if (result.levelExams != null) null else result.levelError,
                    )
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isSameAuth(gen, session)) return@launchTracked
                if (host.isSessionExpired(e)) {
                    expireSession()
                    host.emitMessage("喜鹊儿登录已过期，请重新绑定")
                } else {
                    val cached = host.offlineCache.loadXqeGrades(session.userId)
                    val cachedSummary = cached?.summaryFor(requestedTerm, flag)
                    if (cached != null && (cachedSummary != null || cached.levelExams.isNotEmpty())) {
                        updateAcademic {
                            it.copy(
                                loading = it.loading - "grades",
                                gradeTerms = cached.gradeTerms.ifEmpty { it.gradeTerms },
                                selectedGradeTermCode = cachedSummary?.termCode ?: requestedTerm ?: it.selectedGradeTermCode,
                                gradeFlag = cachedSummary?.flag ?: flag,
                                gradeSummary = cachedSummary ?: it.gradeSummary,
                                gradesLoaded = true,
                                gradesError = null,
                                gradesFromCache = true,
                                gradesUpdatedAtMs = cached.updatedAtMs,
                                levelExams = cached.levelExams.ifEmpty { it.levelExams },
                                levelExamsLoaded = true,
                                levelExamsError = null,
                            )
                        }
                        host.emitMessage("学校服务器无法连接，已展示本地缓存的成绩记录")
                    } else {
                        updateAcademic {
                            it.copy(
                                loading = it.loading - "grades",
                                gradesLoaded = true,
                                gradesError = e.userMessage("学业成绩查询失败"),
                            )
                        }
                    }
                }
            } finally {
                if (authGeneration == gen) updateAcademic { it.copy(loading = it.loading - "grades") }
            }
        }
    }

    fun loadExams(force: Boolean = false) {
        val xqe = host.state.xqe
        val session = xqe.session ?: return
        if (xqe.academic.examsLoading) return
        if (xqe.academic.examsLoaded && !force) return
        val reqTerm = xqe.terms.firstOrNull { it.isCurrent }?.code
            ?: xqe.selectedTerm?.code
            ?: ""
        val gen = authGeneration
        updateAcademic { it.copy(loading = it.loading + "exams", examsError = null) }
        launchTracked {
            try {
                val (rounds, chosenRound, examItems) = withRelogin(gen) { activeSession ->
                    val roundList = xqeRemote.examRounds(activeSession, reqTerm)
                    val first = roundList.firstOrNull()
                    // IMPORTANT (REPORT §9.5): always pass `first.termCode` (`dm` returned by oriKsap/list),
                    // NOT the requested term, because the server's list response may return a different term.
                    val items = if (first != null) {
                        xqeRemote.examDetail(activeSession, first.termCode, first.roundCode)
                    } else {
                        emptyList()
                    }
                    Triple(roundList, first, items)
                }
                if (!isSameAuth(gen, session)) return@launchTracked
                val now = System.currentTimeMillis()
                host.offlineCache.saveXqeExams(session.userId, rounds, chosenRound, examItems, now)
                updateAcademic {
                    it.copy(
                        loading = it.loading - "exams",
                        examRounds = rounds,
                        selectedExamRound = chosenRound,
                        exams = examItems,
                        examsLoaded = true,
                        examsError = null,
                        examsFromCache = false,
                        examsUpdatedAtMs = now,
                    )
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isSameAuth(gen, session)) return@launchTracked
                if (host.isSessionExpired(e)) {
                    expireSession()
                    host.emitMessage("喜鹊儿登录已过期，请重新绑定")
                } else {
                    val cached = host.offlineCache.loadXqeExams(session.userId)
                    if (cached != null) {
                        val round = cached.rounds.firstOrNull { cached.examsFor(it) != null }
                        val cachedItems = round?.let { cached.examsFor(it) }.orEmpty()
                        updateAcademic {
                            it.copy(
                                loading = it.loading - "exams",
                                examRounds = cached.rounds.ifEmpty { it.examRounds },
                                selectedExamRound = round,
                                exams = cachedItems,
                                examsLoaded = true,
                                examsError = null,
                                examsFromCache = true,
                                examsUpdatedAtMs = cached.updatedAtMs,
                            )
                        }
                        host.emitMessage("学校服务器无法连接，已展示本地缓存的考试安排")
                    } else {
                        updateAcademic {
                            it.copy(
                                loading = it.loading - "exams",
                                examsLoaded = true,
                                examsError = e.userMessage("考试安排查询失败"),
                            )
                        }
                    }
                }
            } finally {
                if (authGeneration == gen) updateAcademic { it.copy(loading = it.loading - "exams") }
            }
        }
    }

    fun selectExamRound(round: XqeExamRound) {
        val xqe = host.state.xqe
        val session = xqe.session ?: return
        if (xqe.academic.examsLoading) return
        val gen = authGeneration
        updateAcademic {
            it.copy(
                loading = it.loading + "exams",
                selectedExamRound = round,
                exams = emptyList(),
                examsLoaded = false,
                examsError = null,
                examsFromCache = false,
                examsUpdatedAtMs = null,
            )
        }
        launchTracked {
            try {
                val items = withRelogin(gen) { activeSession ->
                    xqeRemote.examDetail(activeSession, round.termCode, round.roundCode)
                }
                if (!isSameAuth(gen, session)) return@launchTracked
                val now = System.currentTimeMillis()
                host.offlineCache.saveXqeExams(session.userId, host.state.xqe.academic.examRounds, round, items, now)
                updateAcademic {
                    it.copy(
                        loading = it.loading - "exams",
                        selectedExamRound = round,
                        exams = items,
                        examsLoaded = true,
                        examsError = null,
                        examsFromCache = false,
                        examsUpdatedAtMs = now,
                    )
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isSameAuth(gen, session)) return@launchTracked
                if (host.isSessionExpired(e)) {
                    expireSession()
                    host.emitMessage("喜鹊儿登录已过期，请重新绑定")
                } else {
                    val cached = host.offlineCache.loadXqeExams(session.userId)
                    val cachedRoundItems = cached?.examsFor(round)
                    if (cached != null && cachedRoundItems != null) {
                        updateAcademic {
                            it.copy(
                                loading = it.loading - "exams",
                                selectedExamRound = round,
                                exams = cachedRoundItems,
                                examsLoaded = true,
                                examsError = null,
                                examsFromCache = true,
                                examsUpdatedAtMs = cached.updatedAtMs,
                            )
                        }
                        host.emitMessage("学校服务器无法连接，已展示该轮次离线缓存")
                    } else {
                        updateAcademic {
                            it.copy(loading = it.loading - "exams", examsError = e.userMessage("考试轮次明细查询失败"))
                        }
                    }
                }
            } finally {
                if (authGeneration == gen) updateAcademic { it.copy(loading = it.loading - "exams") }
            }
        }
    }

    fun saveCustomExam(
        existingId: String?,
        courseNameInput: String,
        timeTextInput: String,
        locationInput: String,
        seatNumberInput: String,
        examModeInput: String,
    ): Boolean {
        val session = host.state.xqe.session ?: return false
        val scope = customExamScopeFor(session) ?: return false
        val courseName = courseNameInput.trim()
        if (courseName.isBlank()) {
            host.emitMessage("请填写考试课程名称")
            return false
        }
        val current = host.state.xqe.academic.customExams
        val cleanExisting = existingId?.trim()?.takeIf { id -> current.any { it.id == id } }
        val item = XqeCustomExam(
            id = cleanExisting ?: "custom-${UUID.randomUUID()}",
            courseName = courseName.take(80),
            timeText = timeTextInput.trim().take(120),
            location = locationInput.trim().take(80),
            seatNumber = seatNumberInput.trim().take(30),
            examMode = examModeInput.trim().take(30),
        )
        val updated = if (cleanExisting == null) {
            current + item
        } else {
            current.map { if (it.id == cleanExisting) item else it }
        }
        host.store.saveCustomXqeExams(scope, updated)
        updateAcademic { it.copy(customExams = updated) }
        host.emitMessage(if (cleanExisting == null) "已添加自定义考试" else "已更新自定义考试")
        return true
    }

    fun deleteCustomExam(id: String) {
        val session = host.state.xqe.session ?: return
        val scope = customExamScopeFor(session) ?: return
        val updated = host.state.xqe.academic.customExams.filterNot { it.id == id }
        host.store.saveCustomXqeExams(scope, updated)
        updateAcademic { it.copy(customExams = updated) }
        host.emitMessage("已删除自定义考试")
    }

    fun loadEvaluations(force: Boolean = false) {
        val xqe = host.state.xqe
        val session = xqe.session ?: return
        val evaluation = xqe.academic.evaluation
        if (evaluation.loading) return
        if (evaluation.tasksLoaded && !force) return
        val gen = authGeneration
        updateAcademic { it.copy(evaluation = it.evaluation.copy(loading = true, error = null)) }
        launchTracked {
            try {
                val result = withRelogin(gen) { activeSession ->
                    xqeRemote.studentEvaluationTasks(activeSession)
                }
                if (!isSameAuth(gen, session)) return@launchTracked
                updateAcademic {
                    it.copy(
                        evaluation = it.evaluation.copy(
                            tasksLoaded = true,
                            loading = false,
                            error = null,
                            termTitle = result.termTitle,
                            timeRange = result.timeRange,
                            tasks = result.tasks,
                        ),
                    )
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isSameAuth(gen, session)) return@launchTracked
                if (host.isSessionExpired(e)) {
                    expireSession()
                    host.emitMessage("喜鹊儿登录已过期，请重新绑定")
                } else {
                    updateAcademic {
                        it.copy(
                            evaluation = it.evaluation.copy(
                                loading = false,
                                error = e.userMessage("学生评教任务加载失败"),
                            ),
                        )
                    }
                }
            }
        }
    }

    fun openEvaluation(task: XqeEvaluationTask) {
        val session = host.state.xqe.session ?: return
        if (host.state.xqe.academic.evaluation.submitting) return
        val gen = authGeneration
        updateAcademic {
            it.copy(
                evaluation = it.evaluation.copy(
                    selectedTask = task,
                    form = null,
                    formLoading = true,
                    formError = null,
                    answers = emptyMap(),
                    submitting = false,
                    submitError = null,
                    submitSuccess = false,
                ),
            )
        }
        launchTracked {
            try {
                val form = withRelogin(gen) { activeSession ->
                    xqeRemote.studentEvaluationForm(activeSession, task)
                }
                if (!isSameAuth(gen, session)) return@launchTracked
                if (host.state.xqe.academic.evaluation.selectedTask?.key != task.key) return@launchTracked
                val initialAnswers = form.questions.mapNotNull { question ->
                    question.savedValue.takeIf { saved ->
                        saved.isNotBlank() && question.options.any { it.code == saved }
                    }?.let { question.id to it }
                }.toMap()
                updateAcademic {
                    it.copy(
                        evaluation = it.evaluation.copy(
                            formLoading = false,
                            formError = null,
                            form = form,
                            answers = initialAnswers,
                        ),
                    )
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isSameAuth(gen, session)) return@launchTracked
                if (host.state.xqe.academic.evaluation.selectedTask?.key != task.key) return@launchTracked
                if (host.isSessionExpired(e)) {
                    expireSession()
                    host.emitMessage("喜鹊儿登录已过期，请重新绑定")
                } else {
                    updateAcademic {
                        it.copy(
                            evaluation = it.evaluation.copy(
                                formLoading = false,
                                formError = e.userMessage("评教问卷加载失败"),
                            ),
                        )
                    }
                }
            }
        }
    }

    fun selectEvaluationAnswer(questionId: String, optionCode: String) {
        val evaluation = host.state.xqe.academic.evaluation
        val task = evaluation.selectedTask ?: return
        val form = evaluation.form ?: return
        if (task.completed || evaluation.submitting) return
        val question = form.questions.firstOrNull { it.id == questionId } ?: return
        if (!question.supportedSingleChoice || question.options.none { it.code == optionCode }) return
        updateAcademic {
            it.copy(
                evaluation = it.evaluation.copy(
                    answers = it.evaluation.answers + (questionId to optionCode),
                    submitError = null,
                ),
            )
        }
    }

    /**
     * Local-only shortcut: fills supported questions in the in-memory form with the "好" option.
     * It deliberately does not schedule or invoke submitStudentEvaluation; the user reviews,
     * edits any answer, and triggers the real submission only from the confirmation dialog.
     */
    fun fillEvaluationAllGood() {
        val evaluation = host.state.xqe.academic.evaluation
        val task = evaluation.selectedTask ?: return
        val form = evaluation.form ?: return
        if (task.completed || evaluation.submitting) return
        val updated = evaluation.answers.toMutableMap()
        form.questions.forEach { question ->
            if (!question.supportedSingleChoice) {
                return@forEach
            }
            val best = question.options.firstOrNull { it.label.trim() == "好" }
                ?: question.options.firstOrNull()
            if (best != null) {
                updated[question.id] = best.code
            }
        }
        updateAcademic {
            it.copy(
                evaluation = it.evaluation.copy(
                    answers = updated,
                    submitError = null,
                ),
            )
        }
    }

    fun submitEvaluation() {
        val session = host.state.xqe.session ?: return
        val evaluation = host.state.xqe.academic.evaluation
        val task = evaluation.selectedTask ?: return
        val form = evaluation.form ?: return
        if (task.completed || evaluation.submitting) return
        val questions = form.questions
        if (questions.isEmpty()) {
            host.emitMessage("评教问卷没有可提交的题目")
            return
        }
        val unsupported = questions.count { !it.supportedSingleChoice }
        if (unsupported > 0) {
            host.emitMessage("该问卷含有 $unsupported 道暂不支持的题型，请使用官方 App 完成")
            return
        }
        val requiredMissing = questions.filter { it.required && it.id !in evaluation.answers }
        if (requiredMissing.isNotEmpty()) {
            host.emitMessage("还有 ${requiredMissing.size} 道必答题未完成")
            return
        }
        val submittedAnswers = questions.mapNotNull { question ->
            evaluation.answers[question.id]?.takeIf { code -> question.options.any { it.code == code } }
                ?.let { question.id to it }
        }.toMap()
        val gen = authGeneration
        updateAcademic {
            it.copy(
                evaluation = it.evaluation.copy(
                    submitting = true,
                    submitError = null,
                    submitSuccess = false,
                ),
            )
        }
        launchTracked {
            try {
                val result = withRelogin(gen) { activeSession ->
                    xqeRemote.submitStudentEvaluation(activeSession, task, submittedAnswers)
                }
                if (!isSameAuth(gen, session)) return@launchTracked
                if (host.state.xqe.academic.evaluation.selectedTask?.key != task.key) return@launchTracked
                if (!result.success) {
                    updateAcademic {
                        it.copy(
                            evaluation = it.evaluation.copy(
                                submitting = false,
                                submitError = result.message.ifBlank { "提交失败，请稍后重试" },
                            ),
                        )
                    }
                    return@launchTracked
                }
                updateAcademic {
                    it.copy(
                        evaluation = it.evaluation.copy(
                            submitting = false,
                            submitError = null,
                            submitSuccess = true,
                        ),
                    )
                }
                loadEvaluations(force = true)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isSameAuth(gen, session)) return@launchTracked
                if (host.state.xqe.academic.evaluation.selectedTask?.key != task.key) return@launchTracked
                if (host.isSessionExpired(e)) {
                    expireSession()
                    host.emitMessage("喜鹊儿登录已过期，请重新绑定")
                } else {
                    updateAcademic {
                        it.copy(
                            evaluation = it.evaluation.copy(
                                submitting = false,
                                submitError = e.userMessage("提交评教失败，请稍后重试"),
                            ),
                        )
                    }
                }
            }
        }
    }

    fun closeEvaluation() {
        if (host.state.xqe.academic.evaluation.submitting) return
        updateAcademic {
            it.copy(
                evaluation = it.evaluation.copy(
                    selectedTask = null,
                    formLoading = false,
                    formError = null,
                    form = null,
                    answers = emptyMap(),
                    submitting = false,
                    submitError = null,
                    submitSuccess = false,
                ),
            )
        }
    }

    fun loadSchoolCalendar(force: Boolean = false) {
        val xqe = host.state.xqe
        val session = xqe.session ?: return
        if (xqe.academic.calendarLoading) return
        if (xqe.academic.calendarLoaded && !force) return
        val termCode = xqe.terms.firstOrNull { it.isCurrent }?.code
            ?: xqe.selectedTerm?.code
            ?: ""
        if (termCode.isBlank()) {
            updateAcademic { it.copy(calendarLoaded = true, calendarError = "请先刷新课表以获取当前学期编号") }
            return
        }
        val gen = authGeneration
        updateAcademic { it.copy(loading = it.loading + "calendar", calendarError = null) }
        launchTracked {
            try {
                val (cal, bells) = withRelogin(gen) { activeSession ->
                    coroutineScope {
                        val calDeferred = async { xqeJwRemote.schoolCalendar(activeSession, termCode) }
                        val bellDeferred = async { runCatching { xqeJwRemote.bellSchedule(activeSession) }.getOrNull() }
                        calDeferred.await() to bellDeferred.await()
                    }
                }
                if (!isSameAuth(gen, session)) return@launchTracked
                val now = System.currentTimeMillis()
                host.offlineCache.saveXqeCalendar(session.userId, cal, bells, now)
                updateAcademic {
                    it.copy(
                        loading = it.loading - "calendar",
                        calendar = cal,
                        calendarLoaded = true,
                        calendarError = null,
                        calendarFromCache = false,
                        calendarUpdatedAtMs = now,
                        jwBellPeriods = bells ?: it.jwBellPeriods,
                        jwBellLoaded = bells != null || it.jwBellLoaded,
                    )
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isSameAuth(gen, session)) return@launchTracked
                if (host.isSessionExpired(e)) {
                    expireSession()
                    host.emitMessage("喜鹊儿登录已过期，请重新绑定")
                } else {
                    val cached = host.offlineCache.loadXqeCalendar(session.userId)
                    val fallbackCal = cached?.calendarFor(termCode) ?: host.state.xqe.academic.calendar
                    if (fallbackCal != null) {
                        updateAcademic {
                            it.copy(
                                loading = it.loading - "calendar",
                                calendar = fallbackCal,
                                calendarLoaded = true,
                                calendarError = null,
                                calendarFromCache = true,
                                calendarUpdatedAtMs = cached?.updatedAtMs ?: it.calendarUpdatedAtMs,
                                jwBellPeriods = cached?.bellPeriods?.ifEmpty { it.jwBellPeriods } ?: it.jwBellPeriods,
                                jwBellLoaded = it.jwBellLoaded || cached?.bellPeriods?.isNotEmpty() == true,
                            )
                        }
                        host.emitMessage("学校服务器无法连接，已展示本地缓存的校历")
                    } else {
                        updateAcademic {
                            it.copy(
                                loading = it.loading - "calendar",
                                calendarLoaded = true,
                                calendarError = e.userMessage("校历加载失败"),
                            )
                        }
                    }
                }
            } finally {
                if (authGeneration == gen) updateAcademic { it.copy(loading = it.loading - "calendar") }
            }
        }
    }

    fun loadFreeClassrooms(
        date: String? = null,
        buildingCode: String? = null,
        force: Boolean = false,
    ) {
        val xqe = host.state.xqe
        val session = xqe.session ?: return
        val academic = xqe.academic
        val targetDate = date?.trim()?.takeIf { it.isNotBlank() }
            ?: academic.selectedFreeRoomDate.ifBlank { LocalDate.now().toString() }
        val requestedBuilding = buildingCode?.trim()?.takeIf { it.isNotBlank() }
            ?: academic.selectedFreeRoomBuildingCode

        // Serve from in-memory cache immediately when switching back to a previously queried (date, building).
        if (!force && academic.freeRoomBuildingsLoaded && academic.freeRoomBuildings.isNotEmpty() && requestedBuilding != null) {
            val cacheKey = "$targetDate|$requestedBuilding"
            val cached = academic.freeRoomMatrixCache[cacheKey]
            if (cached != null) {
                freeRoomsJob?.cancel()
                freeRoomsJob = null
                freeRoomsRequestSeq++
                updateAcademic {
                    it.copy(
                        loading = it.loading - "kxjs",
                        selectedFreeRoomDate = targetDate,
                        selectedFreeRoomBuildingCode = requestedBuilding,
                        buildingFreeRooms = cached,
                        freeClassroomsLoaded = true,
                        freeClassroomsError = null,
                    )
                }
                return
            }
        }

        // Avoid redundant initial load when data for the same (date, building) is already present.
        if (!force && academic.freeClassroomsLoaded &&
            academic.freeClassroomsError == null &&
            academic.selectedFreeRoomDate == targetDate &&
            (requestedBuilding == null || requestedBuilding == academic.selectedFreeRoomBuildingCode) &&
            (academic.buildingFreeRooms != null || academic.freeClassrooms.isNotEmpty())
        ) {
            return
        }

        val gen = authGeneration
        val seq = ++freeRoomsRequestSeq
        freeRoomsJob?.cancel()
        updateAcademic {
            it.copy(
                loading = it.loading + "kxjs",
                selectedFreeRoomDate = targetDate,
                selectedFreeRoomBuildingCode = requestedBuilding ?: it.selectedFreeRoomBuildingCode,
                buildingFreeRooms = it.buildingFreeRooms?.takeIf { matrix ->
                    matrix.date == targetDate && matrix.buildingCode == requestedBuilding
                },
                freeClassroomsError = null,
            )
        }
        freeRoomsJob = launchTracked {
            try {
                val result = withRelogin(gen) { activeSession ->
                    val currentAcademic = host.state.xqe.academic
                    val buildings = if (!force && currentAcademic.freeRoomBuildingsLoaded && currentAcademic.freeRoomBuildings.isNotEmpty()) {
                        currentAcademic.freeRoomBuildings
                    } else {
                        runCatching { xqeRemote.freeRoomBuildings(activeSession) }
                            .onFailure { if (it is CancellationException) throw it }
                            .getOrElse { err ->
                                if (host.isSessionExpired(err)) throw err
                                currentAcademic.freeRoomBuildings
                            }
                    }
                    if (buildings.isNotEmpty()) {
                        val chosenCode = requestedBuilding?.takeIf { code -> buildings.any { it.code == code } }
                            ?: buildings.firstOrNull { it.code == "A01" }?.code
                            ?: buildings.first().code
                        val matrix = xqeRemote.buildingFreeRooms(activeSession, targetDate, chosenCode)
                        XqeFreeRoomsLoadResult(
                            buildings = buildings,
                            buildingCode = chosenCode,
                            matrix = matrix,
                            fallbackRooms = null,
                        )
                    } else {
                        // Fallback to jwApi snapshot when oriKxjs building list is unavailable.
                        val snapshot = xqeJwRemote.freeClassrooms(activeSession)
                        XqeFreeRoomsLoadResult(
                            buildings = emptyList(),
                            buildingCode = null,
                            matrix = null,
                            fallbackRooms = snapshot,
                        )
                    }
                }
                if (!isSameAuth(gen, session) || freeRoomsRequestSeq != seq) return@launchTracked
                val now = System.currentTimeMillis()
                host.offlineCache.saveXqeFreeRooms(
                    userId = session.userId,
                    buildings = result.buildings,
                    matrix = result.matrix,
                    fallbackRooms = result.fallbackRooms,
                    updatedAtMs = now,
                )
                updateAcademic { state ->
                    val nextCache = if (result.matrix != null && result.buildingCode != null) {
                        val base = if (force) emptyMap() else state.freeRoomMatrixCache
                        base + ("$targetDate|${result.buildingCode}" to result.matrix)
                    } else {
                        state.freeRoomMatrixCache
                    }
                    state.copy(
                        loading = state.loading - "kxjs",
                        freeRoomBuildings = if (result.buildings.isNotEmpty()) result.buildings else state.freeRoomBuildings,
                        freeRoomBuildingsLoaded = result.buildings.isNotEmpty() || state.freeRoomBuildingsLoaded,
                        selectedFreeRoomDate = targetDate,
                        selectedFreeRoomBuildingCode = result.buildingCode ?: state.selectedFreeRoomBuildingCode,
                        buildingFreeRooms = result.matrix,
                        freeRoomMatrixCache = nextCache,
                        freeClassrooms = result.fallbackRooms ?: state.freeClassrooms,
                        freeClassroomsLoaded = true,
                        freeClassroomsError = null,
                        freeClassroomsFromCache = false,
                        freeClassroomsUpdatedAtMs = now,
                    )
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isSameAuth(gen, session) || freeRoomsRequestSeq != seq) return@launchTracked
                if (host.isSessionExpired(e)) {
                    expireSession()
                    host.emitMessage("喜鹊儿登录已过期，请重新绑定")
                } else {
                    val cached = host.offlineCache.loadXqeFreeRooms(session.userId)
                    val cachedMatrix = cached?.matrixFor(targetDate, requestedBuilding)
                    if (cached != null && (cachedMatrix != null || cached.fallbackRooms.isNotEmpty())) {
                        updateAcademic { state ->
                            state.copy(
                                loading = state.loading - "kxjs",
                                freeRoomBuildings = cached.buildings.ifEmpty { state.freeRoomBuildings },
                                freeRoomBuildingsLoaded = cached.buildings.isNotEmpty() || state.freeRoomBuildingsLoaded,
                                selectedFreeRoomDate = cachedMatrix?.date ?: targetDate,
                                selectedFreeRoomBuildingCode = cachedMatrix?.buildingCode ?: requestedBuilding ?: state.selectedFreeRoomBuildingCode,
                                buildingFreeRooms = cachedMatrix,
                                freeRoomMatrixCache = state.freeRoomMatrixCache + cached.matrices,
                                freeClassrooms = cached.fallbackRooms.ifEmpty { state.freeClassrooms },
                                freeClassroomsLoaded = true,
                                freeClassroomsError = null,
                                freeClassroomsFromCache = true,
                                freeClassroomsUpdatedAtMs = cached.updatedAtMs,
                            )
                        }
                        host.emitMessage("学校服务器无法连接，已展示本地缓存的空教室记录")
                    } else {
                        updateAcademic {
                            it.copy(
                                loading = it.loading - "kxjs",
                                freeClassroomsLoaded = true,
                                freeClassroomsError = e.userMessage("空闲教室查询失败"),
                            )
                        }
                    }
                }
            } finally {
                if (authGeneration == gen && freeRoomsRequestSeq == seq) {
                    updateAcademic { it.copy(loading = it.loading - "kxjs") }
                }
            }
        }
    }

    fun selectFreeRoomDate(date: String) {
        val clean = date.trim()
        if (clean.isBlank()) return
        loadFreeClassrooms(
            date = clean,
            buildingCode = host.state.xqe.academic.selectedFreeRoomBuildingCode,
            force = false,
        )
    }

    fun selectFreeRoomBuilding(buildingCode: String) {
        val clean = buildingCode.trim()
        if (clean.isBlank()) return
        loadFreeClassrooms(
            date = host.state.xqe.academic.selectedFreeRoomDate,
            buildingCode = clean,
            force = false,
        )
    }

    // -------------------------------------------------------------------------
    // Teacher Timetable & Whole-School Course Search (oriCk/kc + getKb usertype=TEA)
    // -------------------------------------------------------------------------

    fun searchTeachersAndCourses(query: String, page: Int = 1) {
        val xqe = host.state.xqe
        val session = xqe.session ?: return
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            teacherSearchJob?.cancel()
            teacherSearchJob = null
            teacherSearchSeq++
            updateAcademic {
                it.copy(
                    loading = it.loading - "teacher_search",
                    teacherSearchQuery = "",
                    teacherSearchResults = emptyList(),
                    teacherSearchPage = 1,
                    teacherSearchHasMore = false,
                    teacherSearchLoaded = false,
                    teacherSearchError = null,
                )
            }
            return
        }
        val targetPage = page.coerceAtLeast(1)
        val termCode = xqe.academic.teacherTermCode?.takeIf { it.isNotBlank() }
            ?: xqe.terms.firstOrNull { it.isCurrent }?.code
            ?: xqe.selectedTerm?.code
            ?: ""
        if (termCode.isBlank()) {
            updateAcademic { it.copy(teacherSearchError = "请先刷新课表以获取当前学期") }
            return
        }
        val gen = authGeneration
        val seq = ++teacherSearchSeq
        teacherSearchJob?.cancel()
        updateAcademic {
            it.copy(
                loading = it.loading + "teacher_search",
                teacherSearchQuery = trimmed,
                teacherSearchError = null,
                teacherSearchResults = if (targetPage == 1) emptyList() else it.teacherSearchResults,
            )
        }
        teacherSearchJob = launchTracked {
            try {
                val items = withRelogin(gen) { activeSession ->
                    xqeRemote.searchCoursesAndTeachers(activeSession, termCode, trimmed, targetPage)
                }
                if (!isSameAuth(gen, session) || teacherSearchSeq != seq) return@launchTracked
                updateAcademic { state ->
                    val merged = if (targetPage == 1) {
                        items
                    } else {
                        val seen = state.teacherSearchResults.mapTo(HashSet()) {
                            "${it.teacherCode}|${it.courseCode}|${it.teachingClassCode}|${it.scheduleText}|${it.location}"
                        }
                        state.teacherSearchResults + items.filter {
                            seen.add("${it.teacherCode}|${it.courseCode}|${it.teachingClassCode}|${it.scheduleText}|${it.location}")
                        }
                    }
                    state.copy(
                        loading = state.loading - "teacher_search",
                        teacherSearchQuery = trimmed,
                        teacherSearchResults = merged,
                        teacherSearchPage = targetPage,
                        teacherSearchHasMore = items.size >= 10,
                        teacherSearchLoaded = true,
                        teacherSearchError = null,
                    )
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isSameAuth(gen, session) || teacherSearchSeq != seq) return@launchTracked
                if (host.isSessionExpired(e)) {
                    expireSession()
                    host.emitMessage("喜鹊儿登录已过期，请重新绑定")
                } else {
                    updateAcademic {
                        it.copy(
                            loading = it.loading - "teacher_search",
                            teacherSearchLoaded = true,
                            teacherSearchError = e.userMessage("搜索教师或课程失败"),
                        )
                    }
                }
            } finally {
                if (authGeneration == gen && teacherSearchSeq == seq) {
                    updateAcademic { it.copy(loading = it.loading - "teacher_search") }
                }
            }
        }
    }

    fun openTeacherTimetable(
        teacher: XqeTeacherRef,
        termCode: String? = null,
        week: Int? = null,
        force: Boolean = false,
    ) {
        val xqe = host.state.xqe
        val session = xqe.session ?: return
        val cleanCode = teacher.code.trim()
        if (cleanCode.isBlank()) {
            // Fallback: if teacherCode wasn't present (e.g. old offline cache), run a search by teacher name.
            if (teacher.name.isNotBlank()) searchTeachersAndCourses(teacher.name, page = 1)
            return
        }
        val academic = xqe.academic
        val targetTerm = termCode?.trim()?.takeIf { it.isNotBlank() }
            ?: academic.teacherTermCode?.takeIf { it.isNotBlank() }
            ?: xqe.terms.firstOrNull { it.isCurrent }?.code
            ?: xqe.selectedTerm?.code
            ?: ""
        if (targetTerm.isBlank()) {
            updateAcademic { it.copy(teacherWeekError = "请先刷新课表以获取当前学期") }
            return
        }
        val sameTeacherAndTerm = academic.selectedTeacher?.code == cleanCode && academic.teacherTermCode == targetTerm
        val targetWeek = (week ?: if (sameTeacherAndTerm) academic.teacherWeekNumber else xqe.currentWeek)
            .coerceIn(1, academic.teacherMaxWeek.coerceAtLeast(20))
        val cacheKey = "$cleanCode|$targetTerm|$targetWeek"
        if (!force) {
            val cached = academic.teacherWeekCache[cacheKey]
            if (cached != null) {
                teacherWeekJob?.cancel()
                teacherWeekJob = null
                teacherWeekSeq++
                updateAcademic {
                    it.copy(
                        loading = it.loading - "teacher_week",
                        selectedTeacher = teacher.copy(code = cleanCode),
                        teacherTermCode = targetTerm,
                        teacherWeekNumber = targetWeek,
                        teacherMaxWeek = cached.maxWeek.coerceAtLeast(1),
                        teacherWeek = cached,
                        teacherWeekError = null,
                    )
                }
                return
            }
        }

        val gen = authGeneration
        val seq = ++teacherWeekSeq
        teacherWeekJob?.cancel()
        updateAcademic {
            it.copy(
                loading = it.loading + "teacher_week",
                selectedTeacher = teacher.copy(code = cleanCode),
                teacherTermCode = targetTerm,
                teacherWeekNumber = targetWeek,
                teacherWeek = if (sameTeacherAndTerm && it.teacherWeekNumber == targetWeek) it.teacherWeek else null,
                teacherWeekError = null,
            )
        }
        teacherWeekJob = launchTracked {
            try {
                val periods = xqe.periodTimes
                val rawWeek = withRelogin(gen) { activeSession ->
                    xqeRemote.teacherWeekTimetable(activeSession, cleanCode, targetTerm, targetWeek, periods)
                }
                if (!isSameAuth(gen, session) || teacherWeekSeq != seq) return@launchTracked
                val resolved = SluBellSchedule.applyToWeek(
                    week = rawWeek,
                    customRooms = emptyMap(),
                    fallbackPeriods = periods,
                    customTimes = emptyMap(),
                )
                val now = System.currentTimeMillis()
                host.offlineCache.saveXqeTeacherWeek(
                    userId = session.userId,
                    teacher = teacher.copy(code = cleanCode),
                    week = rawWeek,
                    updatedAtMs = now,
                )
                updateAcademic { state ->
                    val baseCache = if (force) state.teacherWeekCache - cacheKey else state.teacherWeekCache
                    state.copy(
                        loading = state.loading - "teacher_week",
                        selectedTeacher = teacher.copy(code = cleanCode),
                        teacherTermCode = targetTerm,
                        teacherWeekNumber = targetWeek,
                        teacherMaxWeek = resolved.maxWeek.coerceAtLeast(1),
                        teacherWeek = resolved,
                        teacherWeekCache = baseCache + (cacheKey to resolved),
                        teacherWeekError = null,
                        teacherWeekFromCache = false,
                        teacherWeekUpdatedAtMs = now,
                    )
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isSameAuth(gen, session) || teacherWeekSeq != seq) return@launchTracked
                if (host.isSessionExpired(e)) {
                    expireSession()
                    host.emitMessage("喜鹊儿登录已过期，请重新绑定")
                } else {
                    val disk = host.offlineCache.loadXqeTeacherWeeks(session.userId)
                    val diskRaw = disk?.weekFor(cleanCode, targetTerm, targetWeek)
                    val memFallback = host.state.xqe.academic.teacherWeekCache[cacheKey]
                    val fallbackResolved = diskRaw?.let {
                        SluBellSchedule.applyToWeek(
                            week = it,
                            customRooms = emptyMap(),
                            fallbackPeriods = host.state.xqe.periodTimes,
                            customTimes = emptyMap(),
                        )
                    } ?: memFallback
                    if (fallbackResolved != null) {
                        updateAcademic { state ->
                            state.copy(
                                loading = state.loading - "teacher_week",
                                selectedTeacher = teacher.copy(code = cleanCode),
                                teacherTermCode = targetTerm,
                                teacherWeekNumber = targetWeek,
                                teacherMaxWeek = fallbackResolved.maxWeek.coerceAtLeast(1),
                                teacherWeek = fallbackResolved,
                                teacherWeekCache = state.teacherWeekCache + (cacheKey to fallbackResolved),
                                teacherWeekError = null,
                                teacherWeekFromCache = true,
                                teacherWeekUpdatedAtMs = disk?.updatedAtMs ?: state.teacherWeekUpdatedAtMs,
                            )
                        }
                        host.emitMessage("学校服务器无法连接，已展示教师课表本地缓存")
                    } else {
                        updateAcademic {
                            it.copy(
                                loading = it.loading - "teacher_week",
                                teacherWeekError = e.userMessage("教师课表加载失败"),
                            )
                        }
                    }
                }
            } finally {
                if (authGeneration == gen && teacherWeekSeq == seq) {
                    updateAcademic { it.copy(loading = it.loading - "teacher_week") }
                }
            }
        }
    }

    fun selectTeacherWeek(week: Int) {
        val teacher = host.state.xqe.academic.selectedTeacher ?: return
        val maxW = host.state.xqe.academic.teacherMaxWeek.coerceAtLeast(1)
        openTeacherTimetable(teacher = teacher, week = week.coerceIn(1, maxW), force = false)
    }

    fun selectTeacherTerm(termCode: String) {
        val clean = termCode.trim()
        if (clean.isBlank()) return
        val academic = host.state.xqe.academic
        val teacher = academic.selectedTeacher
        if (teacher != null) {
            val isCurrent = host.state.xqe.terms.firstOrNull { it.code == clean }?.isCurrent == true
            val targetWeek = if (isCurrent) host.state.xqe.currentWeek else 1
            openTeacherTimetable(teacher = teacher, termCode = clean, week = targetWeek, force = false)
        } else {
            updateAcademic { it.copy(teacherTermCode = clean) }
            if (academic.teacherSearchQuery.isNotBlank()) {
                searchTeachersAndCourses(academic.teacherSearchQuery, page = 1)
            }
        }
    }

    fun clearSelectedTeacher() {
        teacherWeekJob?.cancel()
        teacherWeekJob = null
        teacherWeekSeq++
        updateAcademic {
            it.copy(
                loading = it.loading - "teacher_week",
                selectedTeacher = null,
                teacherWeek = null,
                teacherWeekError = null,
            )
        }
    }

    private data class XqeFreeRoomsLoadResult(
        val buildings: List<com.slu.campus.online.XqeClassroomBuilding>,
        val buildingCode: String?,
        val matrix: com.slu.campus.online.XqeBuildingFreeRoomsResult?,
        val fallbackRooms: List<com.slu.campus.online.XqeFreeClassroom>?,
    )

    private data class XqeGradeLoadResult(
        val terms: List<XqeTerm>,
        val selectedTermCode: String?,
        val summary: com.slu.campus.online.XqeGradeSummary?,
        val levelExams: List<com.slu.campus.online.XqeLevelExamItem>?,
        val levelError: String?,
    )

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
