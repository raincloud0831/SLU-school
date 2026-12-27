package com.slu.campus.ui.controllers

import android.net.Uri
import com.slu.campus.online.EvaluateApplyPayload
import com.slu.campus.online.EvaluateAttachment
import com.slu.campus.online.EvaluateUpdatePayload
import com.slu.campus.online.SecondClassroomApiException
import com.slu.campus.online.SecondClassroomDefaults
import com.slu.campus.online.SecondClassroomDraftAttachment
import com.slu.campus.online.SecondClassroomPlatformConfig
import com.slu.campus.online.SecondClassroomRemote
import com.slu.campus.online.SecondClassroomSession
import com.slu.campus.online.userMessage
import com.slu.campus.ui.DetailRoute
import com.slu.campus.ui.SecondClassroomHubSection
import com.slu.campus.ui.SecondClassroomUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * Domain controller for 安徽三联学院第二课堂 (win.9xueqi.com).
 *
 * Key design choices (following REPORT §4, §5, §6, §7):
 * - Completely isolated from Xiqueer/Qzxy/YKT/Library sessions and tokens.
 * - Stores only the encrypted access token (via [OnlineStore]/[CredentialVault]); never persists plaintext password.
 * - Handles `code == 10001` by clearing local session and prompting re-login, guarded by `authGeneration`.
 * - Throttles high-frequency config/badge endpoints (`user/modules`, `decimal`, `un-read-count`).
 * - Degrades gracefully on partial endpoint failure so one broken widget never crashes the page.
 * - Never triggers live write requests to school servers.
 */
internal class SecondClassroomFeatureController(
    private val host: CampusFeatureHost,
    private val remote: SecondClassroomRemote,
) {
    private var activityRequestSeq = 0L
    private var orgRequestSeq = 0L
    private var applyRequestSeq = 0L
    private var declareRequestSeq = 0L
    private var relatedRequestSeq = 0L
    private var authGeneration: Long = 0L
    private val inFlightJobs = mutableSetOf<Job>()
    private var lastConfigSyncMs: Long = 0L
    private var lastUnreadSyncMs: Long = 0L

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

    private fun isCurrentSession(token: String, gen: Long): Boolean {
        val active = host.state.secondClassroom.session ?: return false
        return authGeneration == gen && active.token == token
    }

    private fun handleError(error: Throwable, token: String, gen: Long, fallback: String): String? {
        if (error is CancellationException) throw error
        if (!isCurrentSession(token, gen)) return null
        if (error is SecondClassroomApiException && error.tokenExpired) {
            expireSession(announce = true)
            return null
        }
        return error.userMessage(fallback)
    }

    fun clearAuthError() {
        if (host.state.secondClassroom.authError != null) {
            host.updateSecondClassroom { it.copy(authError = null) }
        }
    }

    fun loadLoginBanner() {
        if (host.state.secondClassroom.loginBannerUrl != null) return
        host.scope.launch {
            runCatching { remote.loginBanner(SecondClassroomDefaults.SCHOOL_ID) }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?.let { url ->
                    host.updateSecondClassroom { it.copy(loginBannerUrl = url) }
                }
        }
    }

    fun submitLogin(
        accountInput: String,
        password: String,
        schoolId: String = SecondClassroomDefaults.SCHOOL_ID,
    ) {
        val account = accountInput.trim()
        if (account.isBlank()) {
            host.updateSecondClassroom { it.copy(authError = "请输入第二课堂账号（一般为学号）") }
            return
        }
        if (password.isBlank()) {
            host.updateSecondClassroom { it.copy(authError = "请输入第二课堂密码") }
            return
        }
        if ("auth" in host.state.secondClassroom.loading) return
        val gen = ++authGeneration
        cancelInFlightJobs()
        lastConfigSyncMs = 0L
        lastUnreadSyncMs = 0L
        host.updateSecondClassroom {
            it.copy(loading = it.loading + "auth", authError = null, sessionExpired = false)
        }
        launchTracked {
            try {
                val token = remote.login(schoolId, account, password)
                if (authGeneration != gen) return@launchTracked
                val baseSession = SecondClassroomSession(
                    token = token,
                    account = account,
                    schoolId = schoolId,
                    schoolName = SecondClassroomDefaults.SCHOOL_NAME,
                )
                val hydrated = runCatching { remote.myInfo(token, baseSession) }
                    .getOrElse { err ->
                        if (err is CancellationException) throw err
                        if (err is SecondClassroomApiException && err.tokenExpired) throw err
                        baseSession
                    }
                if (authGeneration != gen) return@launchTracked
                val hasMobile = runCatching { remote.hasMobile(token) }.getOrNull()
                val dynamicUnread = runCatching { remote.dynamicUnreadCount(token) }.getOrDefault(0)
                val finalSession = hydrated.copy(hasMobile = hasMobile ?: hydrated.hasMobile)
                host.updateState { state ->
                    val nextStack = if (state.detail == DetailRoute.SecondClassroomLogin) {
                        state.detailStack.dropLast(1).let { stack ->
                            if (stack.lastOrNull() == DetailRoute.SecondClassroom) stack
                            else host.pushDetail(stack, DetailRoute.SecondClassroom)
                        }
                    } else {
                        state.detailStack
                    }
                    state.copy(
                        detailStack = nextStack,
                        secondClassroom = SecondClassroomUiState(
                            session = finalSession,
                            lastAccount = account,
                            dynamicUnreadCount = dynamicUnread,
                            loginBannerUrl = state.secondClassroom.loginBannerUrl,
                        ),
                    )
                }
                host.persistOnline()
                host.emitMessage("第二课堂登录成功")
                loadHome(force = true)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (authGeneration != gen) return@launchTracked
                host.updateSecondClassroom {
                    it.copy(
                        loading = it.loading - "auth",
                        authError = e.userMessage("第二课堂登录失败，请检查账号和密码"),
                    )
                }
            }
        }
    }

    fun expireSession(announce: Boolean = true) {
        authGeneration++
        cancelInFlightJobs()
        lastConfigSyncMs = 0L
        lastUnreadSyncMs = 0L
        val old = host.state.secondClassroom
        val keepAccount = old.lastAccount.ifBlank { old.session?.account.orEmpty() }
        host.updateSecondClassroom {
            SecondClassroomUiState(
                lastAccount = keepAccount,
                sessionExpired = true,
                loginBannerUrl = old.loginBannerUrl,
            )
        }
        host.persistOnline()
        if (announce) host.emitMessage("第二课堂登录已失效，请重新登录")
    }

    fun logout() {
        authGeneration++
        cancelInFlightJobs()
        lastConfigSyncMs = 0L
        lastUnreadSyncMs = 0L
        val old = host.state.secondClassroom
        val keepAccount = old.lastAccount.ifBlank { old.session?.account.orEmpty() }
        host.updateState { state ->
            val cleanedStack = state.detailStack.filterNot { route ->
                route == DetailRoute.SecondClassroom ||
                    route == DetailRoute.SecondClassroomEvaluate ||
                    route is DetailRoute.SecondClassroomEvaluateDetail ||
                    route is DetailRoute.SecondClassroomEvaluateApplyDetail ||
                    route == DetailRoute.SecondClassroomActivityPlaza ||
                    route is DetailRoute.SecondClassroomActivityDetail ||
                    route == DetailRoute.SecondClassroomAssign ||
                    route == DetailRoute.SecondClassroomDeclare ||
                    route == DetailRoute.SecondClassroomOrgPlaza ||
                    route is DetailRoute.SecondClassroomOrgDetail ||
                    route == DetailRoute.SecondClassroomFaq ||
                    route is DetailRoute.SecondClassroomHub
            }
            state.copy(
                detailStack = cleanedStack,
                secondClassroom = SecondClassroomUiState(
                    lastAccount = keepAccount,
                    loginBannerUrl = old.loginBannerUrl,
                ),
            )
        }
        host.persistOnline()
        host.emitMessage("已退出第二课堂账号")
    }

    /**
     * Loads home aggregation concurrently with partial-failure degradation and throttling for
     * high-frequency endpoints (`user/modules`, `decimal`, `message/notice/un-read-count`).
     */
    fun loadHome(force: Boolean = false, announce: Boolean = false) {
        val sc = host.state.secondClassroom
        val session = sc.session ?: return
        if ("home" in sc.loading) return
        if (sc.homeLoaded && !force) return
        val gen = authGeneration
        val token = session.token
        val now = System.currentTimeMillis()
        val shouldFetchConfig = force || sc.modules.schoolServices.isEmpty() || (now - lastConfigSyncMs) > CONFIG_TTL_MS
        val shouldFetchUnread = force || (now - lastUnreadSyncMs) > UNREAD_TTL_MS

        host.updateSecondClassroom { it.copy(loading = it.loading + "home", homePartialErrors = emptyList()) }
        launchTracked {
            val partialErrors = mutableListOf<String>()
            var expired = false

            suspend fun <T> safeCall(label: String, block: suspend () -> T): T? {
                return try {
                    block()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: SecondClassroomApiException) {
                    if (e.tokenExpired) {
                        expired = true
                    } else {
                        synchronized(partialErrors) { partialErrors.add("$label：${e.message}") }
                    }
                    null
                } catch (e: Throwable) {
                    synchronized(partialErrors) { partialErrors.add("$label：${e.userMessage()}") }
                    null
                }
            }

            try {
                val bundle = coroutineScope {
                    val infoDeferred = async { safeCall("个人信息") { remote.myInfo(token, session) } }
                    val modulesDeferred = if (shouldFetchConfig) async { safeCall("动态模块") { remote.userModules(token) } } else null
                    val configDeferred = if (shouldFetchConfig) async { safeCall("平台配置") { remote.platformConfig(token) } } else null
                    val unreadDeferred = if (shouldFetchUnread) async { safeCall("未读消息") { remote.unreadNoticeCount(token) } } else null
                    val bannersDeferred = async { safeCall("首页轮播") { remote.banners(token) } }
                    val noticesDeferred = async { safeCall("校园公告") { remote.announcements(token) } }
                    val popDeferred = async { safeCall("成绩弹窗") { remote.finalReportPop(token) } }
                    val achievementDeferred = async { safeCall("二课成绩") { remote.achievementDetail(token) } }
                    val waysDeferred = async { safeCall("换算方式") { remote.waysConvert(token) } }
                    val activitiesDeferred = async { safeCall("推荐活动") { remote.homeActivities(token) } }
                    val selfRankDeferred = async { safeCall("个人排名") { remote.achievementSelfRank(token) } }
                    val creditDeferred = async { runCatching { remote.creditUserDetail(token) }.getOrNull() }

                    HomeBundle(
                        session = infoDeferred.await(),
                        modules = modulesDeferred?.await(),
                        config = configDeferred?.await(),
                        unread = unreadDeferred?.await(),
                        banners = bannersDeferred.await(),
                        notices = noticesDeferred.await(),
                        pop = popDeferred.await(),
                        achievement = achievementDeferred.await(),
                        ways = waysDeferred.await(),
                        activities = activitiesDeferred.await()?.list,
                        selfRank = selfRankDeferred.await(),
                        credit = creditDeferred.await(),
                    )
                }
                if (!isCurrentSession(token, gen)) return@launchTracked
                if (expired) {
                    expireSession(announce = true)
                    return@launchTracked
                }
                val doneMs = System.currentTimeMillis()
                if (bundle.modules != null || bundle.config != null) lastConfigSyncMs = doneMs
                if (bundle.unread != null) lastUnreadSyncMs = doneMs
                val updatedSession = bundle.session ?: host.state.secondClassroom.session
                val mergedConfig = bundle.config ?: host.state.secondClassroom.platformConfig
                val preferredUnit = mergedConfig.scoreUnit.ifBlank { "学分" }
                val adjustedAchievement = bundle.achievement?.let { ach ->
                    ach.copy(
                        unit = preferredUnit,
                        tags = ach.tags.map { it.copy(unit = preferredUnit) },
                    )
                }
                host.updateSecondClassroom { state ->
                    state.copy(
                        session = updatedSession,
                        loading = state.loading - "home",
                        modules = bundle.modules ?: state.modules,
                        platformConfig = mergedConfig,
                        decimalRaw = bundle.config?.rawJson ?: state.decimalRaw,
                        unreadNoticeCount = bundle.unread ?: state.unreadNoticeCount,
                        banners = bundle.banners ?: state.banners,
                        announcements = bundle.notices ?: state.announcements,
                        reportPop = bundle.pop ?: state.reportPop,
                        achievement = adjustedAchievement ?: state.achievement,
                        waysConvert = bundle.ways ?: state.waysConvert,
                        homeActivities = bundle.activities ?: state.homeActivities,
                        selfRank = bundle.selfRank?.copy(unit = preferredUnit) ?: state.selfRank,
                        creditSummary = bundle.credit ?: state.creditSummary,
                        creditLoaded = state.creditLoaded || bundle.credit != null,
                        homeLoaded = true,
                        homePartialErrors = partialErrors.toList(),
                    )
                }
                if (bundle.session != null && bundle.session != session) host.persistOnline()
                if (announce) {
                    if (partialErrors.isEmpty()) host.emitMessage("第二课堂数据已刷新")
                    else host.emitMessage("部分模块加载失败（${partialErrors.size} 项），其余内容已更新")
                }
            } finally {
                if (authGeneration == gen) {
                    host.updateSecondClassroom { it.copy(loading = it.loading - "home") }
                }
            }
        }
    }

    fun loadAchievement(force: Boolean = false) {
        val sc = host.state.secondClassroom
        val session = sc.session ?: return
        if ("achievement" in sc.loading) return
        if (sc.achievementLoaded && !force) return
        val gen = authGeneration
        val token = session.token
        host.updateSecondClassroom { it.copy(loading = it.loading + "achievement", achievementError = null) }
        launchTracked {
            var expired = false
            val errors = mutableListOf<String>()
            suspend fun <T> safe(label: String, block: suspend () -> T): T? = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: SecondClassroomApiException) {
                if (e.tokenExpired) expired = true else synchronized(errors) { errors.add("$label：${e.message}") }
                null
            } catch (e: Throwable) {
                synchronized(errors) { errors.add("$label：${e.userMessage()}") }
                null
            }
            try {
                val (detail, ways, rank, selfRank, byClassify, byTerm) = coroutineScope {
                    val d1 = async { safe("成绩详情") { remote.achievementDetail(token) } }
                    val d2 = async { safe("换算方式") { remote.waysConvert(token) } }
                    val d3 = async { safe("排行榜") { remote.achievementRank(token) } }
                    val d4 = async { safe("我的排名") { remote.achievementSelfRank(token) } }
                    val d5 = async { safe("分类统计") { remote.achievementByClassify(token) } }
                    val d6 = async { safe("学期统计") { remote.achievementByTerm(token) } }
                    AchievementBundle(d1.await(), d2.await(), d3.await()?.list, d4.await(), d5.await(), d6.await())
                }
                if (!isCurrentSession(token, gen)) return@launchTracked
                if (expired) {
                    expireSession(announce = true)
                    return@launchTracked
                }
                host.updateSecondClassroom { state ->
                    state.copy(
                        loading = state.loading - "achievement",
                        achievement = detail ?: state.achievement,
                        waysConvert = ways ?: state.waysConvert,
                        rankList = rank ?: state.rankList,
                        selfRank = selfRank ?: state.selfRank,
                        classifyScores = byClassify ?: state.classifyScores,
                        termScores = byTerm ?: state.termScores,
                        achievementLoaded = true,
                        achievementError = errors.firstOrNull(),
                    )
                }
            } finally {
                if (authGeneration == gen) {
                    host.updateSecondClassroom { it.copy(loading = it.loading - "achievement") }
                }
            }
        }
    }

    fun loadMyActivities(force: Boolean = false) {
        val sc = host.state.secondClassroom
        val session = sc.session ?: return
        if ("my_activities" in sc.loading) return
        if (sc.myActivitiesLoaded && !force) return
        val gen = authGeneration
        val token = session.token
        host.updateSecondClassroom { it.copy(loading = it.loading + "my_activities", myActivitiesError = null) }
        launchTracked {
            try {
                val (page, flags) = coroutineScope {
                    val acts = async { remote.myActivities(token, pageNum = 1, pageSize = 20) }
                    val mod = async { runCatching { remote.moduleFlags(token) }.getOrNull() }
                    acts.await() to mod.await()
                }
                if (!isCurrentSession(token, gen)) return@launchTracked
                host.updateSecondClassroom { state ->
                    state.copy(
                        loading = state.loading - "my_activities",
                        myActivities = page.list,
                        myActivitiesTotal = page.total,
                        myActivitiesLoaded = true,
                        myActivitiesError = null,
                        moduleFlags = flags ?: state.moduleFlags,
                    )
                }
            } catch (e: Throwable) {
                val msg = handleError(e, token, gen, "加载我的活动失败") ?: return@launchTracked
                host.updateSecondClassroom {
                    it.copy(loading = it.loading - "my_activities", myActivitiesLoaded = true, myActivitiesError = msg)
                }
            } finally {
                if (authGeneration == gen) {
                    host.updateSecondClassroom { it.copy(loading = it.loading - "my_activities") }
                }
            }
        }
    }

    fun loadRewardsPenalties(force: Boolean = false) {
        val sc = host.state.secondClassroom
        val session = sc.session ?: return
        if ("rewards" in sc.loading) return
        if (sc.rewardsLoaded && !force) return
        val gen = authGeneration
        val token = session.token
        host.updateSecondClassroom { it.copy(loading = it.loading + "rewards", rewardsError = null) }
        launchTracked {
            try {
                val userId = session.userId.ifBlank { remote.getUserId(token).orEmpty() }
                if (!isCurrentSession(token, gen)) return@launchTracked
                if (userId.isBlank()) {
                    host.updateSecondClassroom {
                        it.copy(loading = it.loading - "rewards", rewardsLoaded = true, rewardsError = "未获取到用户编号")
                    }
                    return@launchTracked
                }
                val items = remote.rewardsPenalties(token, userId)
                if (!isCurrentSession(token, gen)) return@launchTracked
                val updatedSession = if (session.userId.isBlank()) session.copy(userId = userId) else session
                host.updateSecondClassroom { state ->
                    state.copy(
                        session = updatedSession,
                        loading = state.loading - "rewards",
                        rewardsPenalties = items,
                        rewardsLoaded = true,
                        rewardsError = null,
                    )
                }
                if (updatedSession != session) host.persistOnline()
            } catch (e: Throwable) {
                val msg = handleError(e, token, gen, "加载我的奖惩失败") ?: return@launchTracked
                host.updateSecondClassroom {
                    it.copy(loading = it.loading - "rewards", rewardsLoaded = true, rewardsError = msg)
                }
            } finally {
                if (authGeneration == gen) {
                    host.updateSecondClassroom { it.copy(loading = it.loading - "rewards") }
                }
            }
        }
    }

    fun loadExaminations(force: Boolean = false) {
        val sc = host.state.secondClassroom
        val session = sc.session ?: return
        if ("exams" in sc.loading) return
        if (sc.examsLoaded && !force) return
        val gen = authGeneration
        val token = session.token
        host.updateSecondClassroom { it.copy(loading = it.loading + "exams", examsError = null) }
        launchTracked {
            try {
                val (myPage, homePage) = coroutineScope {
                    val m = async { remote.myExaminations(token, pageNum = 1, pageSize = 20) }
                    val h = async { runCatching { remote.homeExaminations(token, pageNum = 1, pageSize = 50) }.getOrNull() }
                    m.await() to h.await()
                }
                if (!isCurrentSession(token, gen)) return@launchTracked
                host.updateSecondClassroom { state ->
                    state.copy(
                        loading = state.loading - "exams",
                        myExaminations = myPage.list,
                        homeExaminations = homePage?.list ?: state.homeExaminations,
                        examsLoaded = true,
                        examsError = null,
                    )
                }
            } catch (e: Throwable) {
                val msg = handleError(e, token, gen, "加载答题记录失败") ?: return@launchTracked
                host.updateSecondClassroom {
                    it.copy(loading = it.loading - "exams", examsLoaded = true, examsError = msg)
                }
            } finally {
                if (authGeneration == gen) {
                    host.updateSecondClassroom { it.copy(loading = it.loading - "exams") }
                }
            }
        }
    }

    fun loadSiteApplies(force: Boolean = false) {
        val sc = host.state.secondClassroom
        val session = sc.session ?: return
        if ("sites" in sc.loading) return
        if (sc.siteAppliesLoaded && !force) return
        val gen = authGeneration
        val token = session.token
        host.updateSecondClassroom { it.copy(loading = it.loading + "sites", siteAppliesError = null) }
        launchTracked {
            try {
                val page = remote.mySiteApplies(token, pageNum = 1, pageSize = 20)
                if (!isCurrentSession(token, gen)) return@launchTracked
                host.updateSecondClassroom { state ->
                    state.copy(
                        loading = state.loading - "sites",
                        siteApplies = page.list,
                        siteAppliesLoaded = true,
                        siteAppliesError = null,
                    )
                }
            } catch (e: Throwable) {
                val msg = handleError(e, token, gen, "加载场地申请失败") ?: return@launchTracked
                host.updateSecondClassroom {
                    it.copy(loading = it.loading - "sites", siteAppliesLoaded = true, siteAppliesError = msg)
                }
            } finally {
                if (authGeneration == gen) {
                    host.updateSecondClassroom { it.copy(loading = it.loading - "sites") }
                }
            }
        }
    }

    fun loadOrganizations(force: Boolean = false) {
        val sc = host.state.secondClassroom
        val session = sc.session ?: return
        if ("orgs" in sc.loading) return
        if (sc.orgsLoaded && !force) return
        val gen = authGeneration
        val token = session.token
        host.updateSecondClassroom { it.copy(loading = it.loading + "orgs", orgsError = null) }
        launchTracked {
            try {
                val (joined, created) = coroutineScope {
                    val j = async { remote.myOrganizations(token) }
                    val c = async { runCatching { remote.myCreatedOrganizations(token) }.getOrNull() }
                    j.await() to c.await()
                }
                if (!isCurrentSession(token, gen)) return@launchTracked
                host.updateSecondClassroom { state ->
                    state.copy(
                        loading = state.loading - "orgs",
                        joinedOrgs = joined.list,
                        createdOrgs = created?.list ?: state.createdOrgs,
                        orgsLoaded = true,
                        orgsError = null,
                    )
                }
            } catch (e: Throwable) {
                val msg = handleError(e, token, gen, "加载我的组织失败") ?: return@launchTracked
                host.updateSecondClassroom {
                    it.copy(loading = it.loading - "orgs", orgsLoaded = true, orgsError = msg)
                }
            } finally {
                if (authGeneration == gen) {
                    host.updateSecondClassroom { it.copy(loading = it.loading - "orgs") }
                }
            }
        }
    }

    fun loadCredit(force: Boolean = false, recordType: Int = host.state.secondClassroom.extra.creditRecordType) {
        val sc = host.state.secondClassroom
        val session = sc.session ?: return
        if ("credit" in sc.loading) return
        if (sc.creditLoaded && !force && recordType == sc.extra.creditRecordType) return
        val gen = authGeneration
        val token = session.token
        host.updateSecondClassroom {
            it.copy(
                loading = it.loading + "credit",
                creditError = null,
                extra = it.extra.copy(creditRecordType = recordType),
            )
        }
        launchTracked {
            try {
                val (summary, records, rules) = coroutineScope {
                    val s = async { remote.creditUserDetail(token) }
                    val r = async { runCatching { remote.creditUserRecords(token, type = recordType) }.getOrNull() }
                    val b = async { runCatching { remote.systemParaList(token, fieldType = "blackList") }.getOrNull() }
                    Triple(s.await(), r.await(), b.await())
                }
                if (!isCurrentSession(token, gen)) return@launchTracked
                host.updateSecondClassroom { state ->
                    state.copy(
                        loading = state.loading - "credit",
                        creditSummary = summary,
                        creditLoaded = true,
                        creditError = null,
                        extra = state.extra.copy(
                            creditRecords = records?.list ?: state.extra.creditRecords,
                            creditBlacklistRules = rules ?: state.extra.creditBlacklistRules,
                        ),
                    )
                }
            } catch (e: Throwable) {
                val msg = handleError(e, token, gen, "加载诚信信息失败") ?: return@launchTracked
                host.updateSecondClassroom {
                    it.copy(loading = it.loading - "credit", creditLoaded = true, creditError = msg)
                }
            } finally {
                if (authGeneration == gen) {
                    host.updateSecondClassroom { it.copy(loading = it.loading - "credit") }
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // M3: Comprehensive Evaluation (综合测评只读 & 表单本地校验)
    // -------------------------------------------------------------------------

    fun loadEvaluateOverview(search: String = host.state.secondClassroom.evaluateSearch, force: Boolean = false) {
        val sc = host.state.secondClassroom
        val session = sc.session ?: return
        if ("evaluate" in sc.loading) return
        val trimmed = search.trim()
        if (sc.evaluateLoaded && !force && trimmed == sc.evaluateSearch) return
        val gen = authGeneration
        val token = session.token
        host.updateSecondClassroom {
            it.copy(loading = it.loading + "evaluate", evaluateSearch = trimmed, evaluateError = null)
        }
        launchTracked {
            try {
                val (projects, requests) = coroutineScope {
                    val p = async { remote.evaluateProjects(token, search = trimmed, pageNum = 1, pageSize = 20) }
                    val r = async { remote.evaluateRequests(token, search = trimmed, pageNum = 1, pageSize = 20) }
                    p.await() to r.await()
                }
                if (!isCurrentSession(token, gen)) return@launchTracked
                host.updateSecondClassroom { state ->
                    state.copy(
                        loading = state.loading - "evaluate",
                        evaluateProjects = projects.list,
                        evaluateProjectsTotal = projects.total,
                        evaluateRequests = requests.list,
                        evaluateRequestsTotal = requests.total,
                        evaluateLoaded = true,
                        evaluateError = null,
                    )
                }
            } catch (e: Throwable) {
                val msg = handleError(e, token, gen, "加载综合测评列表失败") ?: return@launchTracked
                host.updateSecondClassroom {
                    it.copy(loading = it.loading - "evaluate", evaluateLoaded = true, evaluateError = msg)
                }
            } finally {
                if (authGeneration == gen) {
                    host.updateSecondClassroom { it.copy(loading = it.loading - "evaluate") }
                }
            }
        }
    }

    fun loadEvaluateProjectDetail(projectId: Long, force: Boolean = false) {
        val sc = host.state.secondClassroom
        val session = sc.session ?: return
        if ("evaluate_detail" in sc.loading && sc.selectedEvaluateProjectId == projectId) return
        if (!force && sc.selectedEvaluateProjectId == projectId && sc.selectedEvaluateDetail != null) return
        val gen = authGeneration
        val token = session.token
        host.updateSecondClassroom {
            it.copy(
                selectedEvaluateProjectId = projectId,
                selectedEvaluateDetail = if (it.selectedEvaluateProjectId == projectId) it.selectedEvaluateDetail else null,
                evaluateDetailError = null,
                loading = it.loading + "evaluate_detail",
            )
        }
        launchTracked {
            try {
                val detail = remote.evaluateProjectDetail(token, projectId)
                if (!isCurrentSession(token, gen)) return@launchTracked
                if (host.state.secondClassroom.selectedEvaluateProjectId != projectId) return@launchTracked
                host.updateSecondClassroom {
                    it.copy(
                        loading = it.loading - "evaluate_detail",
                        selectedEvaluateDetail = detail,
                        evaluateDetailError = null,
                    )
                }
            } catch (e: Throwable) {
                val msg = handleError(e, token, gen, "加载项目详情失败") ?: return@launchTracked
                if (host.state.secondClassroom.selectedEvaluateProjectId == projectId) {
                    host.updateSecondClassroom {
                        it.copy(loading = it.loading - "evaluate_detail", evaluateDetailError = msg)
                    }
                }
            } finally {
                if (authGeneration == gen) {
                    host.updateSecondClassroom { it.copy(loading = it.loading - "evaluate_detail") }
                }
            }
        }
    }

    fun searchEvaluateRelateActivities(keyword: String) {
        val session = host.state.secondClassroom.session ?: return
        val request = ++relatedRequestSeq
        val clean = keyword.trim()
        if (clean.isBlank()) {
            host.updateSecondClassroom { it.copy(relateActivitySearchResults = emptyList()) }
            return
        }
        val gen = authGeneration
        val token = session.token
        launchTracked {
            try {
                val items = remote.searchRelateActivities(token, clean)
                if (request != relatedRequestSeq || !isCurrentSession(token, gen)) return@launchTracked
                host.updateSecondClassroom { it.copy(relateActivitySearchResults = items) }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (request != relatedRequestSeq) return@launchTracked
                handleError(e, token, gen, "搜索关联活动失败")
            }
        }
    }

    /**
     * Validates a comprehensive evaluation draft locally per REPORT §6.3 without issuing any
     * write call to school servers. Returns either a validation error or a ready-to-encode payload.
     */
    fun validateEvaluateDraftLocally(
        projectId: Long,
        optionId: Long?,
        startDate: LocalDate?,
        endDate: LocalDate?,
        report: String,
        joinNumber: Int,
        relateActivityId: Long?,
        relateActivityName: String,
        attachments: List<EvaluateAttachment>,
    ): Pair<String?, EvaluateApplyPayload?> {
        val err = EvaluateApplyPayload.validateDraft(
            optionId = optionId,
            startDate = startDate,
            endDate = endDate,
            report = report,
            attachments = attachments,
        )
        if (err != null) return err to null
        val payload = EvaluateApplyPayload(
            projectId = projectId,
            optionId = optionId!!,
            startTime = EvaluateApplyPayload.dateToShanghaiEpochMs(startDate!!),
            relateActivityId = relateActivityId,
            relateActivityName = relateActivityName,
            endTime = EvaluateApplyPayload.dateToShanghaiEpochMs(endDate!!),
            report = report.trim(),
            joinNumber = joinNumber.coerceAtLeast(1),
            urls = attachments,
        )
        return null to payload
    }

    /**
     * Builds a strictly local dry-run preview for any Second Classroom write/modification action.
     * NEVER dispatches a network request to win.9xueqi.com or OSS.
     */
    fun previewMutationLocally(
        actionLabel: String,
        endpointPath: String,
        payload: Map<String, Any?>,
    ): com.slu.campus.online.SecondClassroomMutationPreview {
        val json = com.slu.campus.online.SecondClassroomCodec.toStrictJson(payload)
        val wire = com.slu.campus.online.SecondClassroomCodec.encodeFormBody(payload)
        return com.slu.campus.online.SecondClassroomMutationPreview(
            actionLabel = actionLabel,
            endpointPath = endpointPath.trimStart('/'),
            decodedPayloadJson = json,
            wireBytes = wire.toByteArray(Charsets.UTF_8).size,
        )
    }

    // -------------------------------------------------------------------------
    // User-confirmed live write operations (STS/OSS upload + CRUD mutations)
    // Invoked ONLY after explicit two-step confirmation in the UI; unit tests
    // always inject FakeSecondClassroomRemote or MockWebServer.
    // -------------------------------------------------------------------------

    private suspend fun resolveDraftAttachmentsForUpload(
        token: String,
        drafts: List<SecondClassroomDraftAttachment>,
    ): List<EvaluateAttachment> {
        val needsUpload = drafts.any { it.isLocalPendingUpload }
        val sts = if (needsUpload) remote.assumeOssRole(token) else null
        val out = mutableListOf<EvaluateAttachment>()
        drafts.forEachIndexed { idx, draft ->
            val existing = draft.uploaded
            if (existing != null) {
                out.add(existing)
            } else {
                val uriStr = draft.localUriString
                    ?: throw SecondClassroomApiException("附件「${draft.displayName}」缺少本地文件路径")
                val bytes = withContext(Dispatchers.IO) {
                    val uri = Uri.parse(uriStr)
                    host.appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                } ?: throw SecondClassroomApiException("无法读取附件「${draft.displayName}」，请重新选择")
                if (bytes.isEmpty()) {
                    throw SecondClassroomApiException("附件「${draft.displayName}」内容为空")
                }
                if (bytes.size.toLong() > SecondClassroomDefaults.MAX_ATTACHMENT_BYTES) {
                    throw SecondClassroomApiException("附件「${draft.displayName}」超过 3MB 上限")
                }
                val ts = System.currentTimeMillis() + idx
                val ossUrl = remote.uploadAttachmentToOss(
                    sts = sts ?: throw SecondClassroomApiException("未获取到上传临时凭证"),
                    fileName = draft.displayName,
                    mimeType = draft.mimeType.ifBlank { "application/octet-stream" },
                    bytes = bytes,
                    timestampMs = ts,
                )
                out.add(
                    EvaluateAttachment(
                        id = 0L,
                        url = ossUrl,
                        name = EvaluateAttachment.formatIndexedName(idx + 1, draft.displayName),
                        size = bytes.size.toLong(),
                        type = draft.type,
                    ),
                )
            }
        }
        return out
    }

    fun submitEvaluateApply(
        projectId: Long,
        optionId: Long?,
        startDate: LocalDate?,
        endDate: LocalDate?,
        report: String,
        joinNumber: Int,
        relateActivityId: Long?,
        relateActivityName: String,
        draftAttachments: List<SecondClassroomDraftAttachment>,
        onResult: (error: String?, newApplyId: Long?) -> Unit = { _, _ -> },
    ) {
        val sc = host.state.secondClassroom
        val session = sc.session ?: return
        if ("submit" in sc.loading) return
        val placeholderAtts = draftAttachments.mapIndexed { idx, d ->
            d.uploaded ?: EvaluateAttachment(0L, "pending://$idx", d.displayName, d.sizeBytes, d.type)
        }
        val validationErr = EvaluateApplyPayload.validateDraft(
            optionId = optionId,
            startDate = startDate,
            endDate = endDate,
            report = report,
            attachments = placeholderAtts,
        )
        if (validationErr != null) {
            onResult(validationErr, null)
            return
        }
        val gen = authGeneration
        val token = session.token
        host.updateSecondClassroom { it.copy(loading = it.loading + "submit") }
        launchTracked {
            try {
                val uploadedAttachments = resolveDraftAttachmentsForUpload(token, draftAttachments)
                if (!isCurrentSession(token, gen)) return@launchTracked
                val payload = EvaluateApplyPayload(
                    projectId = projectId,
                    optionId = optionId!!,
                    startTime = EvaluateApplyPayload.dateToShanghaiEpochMs(startDate!!),
                    relateActivityId = relateActivityId,
                    relateActivityName = relateActivityName,
                    endTime = EvaluateApplyPayload.dateToShanghaiEpochMs(endDate!!),
                    report = report.trim(),
                    joinNumber = joinNumber.coerceAtLeast(1),
                    urls = uploadedAttachments,
                )
                val res = remote.submitEvaluateApply(token, payload)
                if (!isCurrentSession(token, gen)) return@launchTracked
                host.updateSecondClassroom { it.copy(loading = it.loading - "submit") }
                host.emitMessage("综合测评申报已提交")
                loadEvaluateOverview(force = true)
                loadHome(force = true)
                onResult(null, res.id)
            } catch (e: Throwable) {
                val msg = handleError(e, token, gen, "提交综合测评申报失败") ?: return@launchTracked
                host.emitMessage(msg)
                onResult(msg, null)
            } finally {
                if (authGeneration == gen) host.updateSecondClassroom { it.copy(loading = it.loading - "submit") }
            }
        }
    }

    fun updateEvaluateApply(
        applyId: Long,
        projectId: Long,
        optionId: Long,
        startDate: LocalDate?,
        endDate: LocalDate?,
        report: String,
        joinNumber: Int,
        relateActivityId: Long?,
        relateActivityName: String,
        draftAttachments: List<SecondClassroomDraftAttachment>,
        onResult: (error: String?) -> Unit = {},
    ) {
        val sc = host.state.secondClassroom
        val session = sc.session ?: return
        if ("submit" in sc.loading) return
        val placeholderAtts = draftAttachments.mapIndexed { idx, d ->
            d.uploaded ?: EvaluateAttachment(0L, "pending://$idx", d.displayName, d.sizeBytes, d.type)
        }
        val validationErr = EvaluateApplyPayload.validateDraft(
            optionId = optionId.takeIf { it > 0L },
            startDate = startDate,
            endDate = endDate,
            report = report,
            attachments = placeholderAtts,
        )
        if (validationErr != null) {
            onResult(validationErr)
            return
        }
        val gen = authGeneration
        val token = session.token
        host.updateSecondClassroom { it.copy(loading = it.loading + "submit") }
        launchTracked {
            try {
                val uploadedAttachments = resolveDraftAttachmentsForUpload(token, draftAttachments)
                if (!isCurrentSession(token, gen)) return@launchTracked
                val applyPayload = EvaluateApplyPayload(
                    projectId = projectId,
                    optionId = optionId,
                    startTime = EvaluateApplyPayload.dateToShanghaiEpochMs(startDate!!),
                    relateActivityId = relateActivityId,
                    relateActivityName = relateActivityName,
                    endTime = EvaluateApplyPayload.dateToShanghaiEpochMs(endDate!!),
                    report = report.trim(),
                    joinNumber = joinNumber.coerceAtLeast(1),
                    urls = uploadedAttachments,
                )
                remote.updateEvaluateApply(token, EvaluateUpdatePayload(applyId, applyPayload))
                if (!isCurrentSession(token, gen)) return@launchTracked
                host.updateSecondClassroom { it.copy(loading = it.loading - "submit") }
                host.emitMessage("综合测评申报修改已提交")
                loadEvaluateApplyDetail(applyId, force = true)
                loadEvaluateOverview(force = true)
                onResult(null)
            } catch (e: Throwable) {
                val msg = handleError(e, token, gen, "修改综合测评申报失败") ?: return@launchTracked
                host.emitMessage(msg)
                onResult(msg)
            } finally {
                if (authGeneration == gen) host.updateSecondClassroom { it.copy(loading = it.loading - "submit") }
            }
        }
    }

    fun repealEvaluateApply(applyId: Long, onSuccess: () -> Unit = {}) {
        runSimpleMutation(
            actionError = "撤销综合测评申报失败",
            successToast = "已撤销该综合测评申报",
            block = { token -> remote.repealEvaluateApply(token, applyId) },
            afterSuccess = {
                loadEvaluateApplyDetail(applyId, force = true)
                loadEvaluateOverview(force = true)
                onSuccess()
            },
        )
    }

    fun deleteEvaluateApply(applyId: Long, onSuccess: () -> Unit = {}) {
        runSimpleMutation(
            actionError = "删除综合测评申报失败",
            successToast = "已删除该综合测评申报",
            block = { token -> remote.deleteEvaluateApply(token, applyId) },
            afterSuccess = {
                loadEvaluateOverview(force = true)
                onSuccess()
            },
        )
    }

    fun submitDeclareApply(
        projectId: Long,
        optionId: Long?,
        startDate: LocalDate?,
        endDate: LocalDate?,
        report: String,
        draftAttachments: List<SecondClassroomDraftAttachment>,
        onResult: (error: String?) -> Unit = {},
    ) {
        val sc = host.state.secondClassroom
        val session = sc.session ?: return
        if ("submit" in sc.loading) return
        val placeholderAtts = draftAttachments.mapIndexed { idx, d ->
            d.uploaded ?: EvaluateAttachment(0L, "pending://$idx", d.displayName, d.sizeBytes, d.type)
        }
        val validationErr = EvaluateApplyPayload.validateDraft(
            optionId = optionId,
            startDate = startDate,
            endDate = endDate,
            report = report,
            attachments = placeholderAtts,
        )
        if (validationErr != null) {
            onResult(validationErr)
            return
        }
        val gen = authGeneration
        val token = session.token
        host.updateSecondClassroom { it.copy(loading = it.loading + "submit") }
        launchTracked {
            try {
                val uploadedAttachments = resolveDraftAttachmentsForUpload(token, draftAttachments)
                if (!isCurrentSession(token, gen)) return@launchTracked
                val payload = EvaluateApplyPayload(
                    projectId = projectId,
                    optionId = optionId!!,
                    startTime = EvaluateApplyPayload.dateToShanghaiEpochMs(startDate!!),
                    relateActivityId = null,
                    relateActivityName = "",
                    endTime = EvaluateApplyPayload.dateToShanghaiEpochMs(endDate!!),
                    report = report.trim(),
                    joinNumber = 1,
                    urls = uploadedAttachments,
                )
                remote.submitDeclareApply(token, payload)
                if (!isCurrentSession(token, gen)) return@launchTracked
                host.updateSecondClassroom { it.copy(loading = it.loading - "submit") }
                host.emitMessage("奖项申报已提交")
                loadDeclareOverview(force = true)
                loadHome(force = true)
                onResult(null)
            } catch (e: Throwable) {
                val msg = handleError(e, token, gen, "提交奖项申报失败") ?: return@launchTracked
                host.emitMessage(msg)
                onResult(msg)
            } finally {
                if (authGeneration == gen) host.updateSecondClassroom { it.copy(loading = it.loading - "submit") }
            }
        }
    }

    fun repealDeclareApply(applyId: Long) {
        runSimpleMutation(
            actionError = "撤销奖项申报失败",
            successToast = "已撤销该奖项申报",
            block = { token -> remote.repealDeclareApply(token, applyId) },
            afterSuccess = { loadDeclareOverview(force = true) },
        )
    }

    fun deleteDeclareApply(applyId: Long) {
        runSimpleMutation(
            actionError = "删除奖项申报失败",
            successToast = "已删除该奖项申报",
            block = { token -> remote.deleteDeclareApply(token, applyId) },
            afterSuccess = { loadDeclareOverview(force = true) },
        )
    }

    fun enrollActivity(activityId: Long) {
        runSimpleMutation(
            actionError = "活动报名失败",
            successToast = "已提交活动报名",
            block = { token -> remote.enrollActivity(token, activityId) },
            afterSuccess = {
                loadActivityDetail(activityId, force = true)
                loadMyActivities(force = true)
                loadActivityPlaza(force = true)
            },
        )
    }

    fun cancelActivityEnroll(activityId: Long, reason: String) {
        runSimpleMutation(
            actionError = "取消活动报名失败",
            successToast = "已取消活动报名",
            block = { token -> remote.cancelActivityEnroll(token, activityId, reason) },
            afterSuccess = {
                loadActivityDetail(activityId, force = true)
                loadMyActivities(force = true)
                loadActivityPlaza(force = true)
            },
        )
    }

    fun applyJoinOrganization(orgId: Long, reason: String) {
        runSimpleMutation(
            actionError = "申请加入组织失败",
            successToast = "已提交加入组织申请",
            block = { token -> remote.applyJoinOrganization(token, orgId, reason) },
            afterSuccess = {
                loadOrgDetail(orgId, force = true)
                loadOrganizations(force = true)
            },
        )
    }

    fun applyQuitOrganization(orgId: Long, reason: String) {
        runSimpleMutation(
            actionError = "申请退出组织失败",
            successToast = "已提交退出组织申请",
            block = { token -> remote.applyQuitOrganization(token, orgId, reason) },
            afterSuccess = {
                loadOrgDetail(orgId, force = true)
                loadOrganizations(force = true)
            },
        )
    }

    fun markAllNoticesRead() {
        runSimpleMutation(
            actionError = "标记消息已读失败",
            successToast = "已将全部消息标为已读",
            block = { token -> remote.markAllNoticesRead(token) },
            afterSuccess = {
                host.updateSecondClassroom { it.copy(unreadNoticeCount = 0) }
                loadHubSection(SecondClassroomHubSection.INBOX, force = true)
            },
        )
    }

    private fun runSimpleMutation(
        actionError: String,
        successToast: String,
        block: suspend (token: String) -> Unit,
        afterSuccess: () -> Unit,
    ) {
        val sc = host.state.secondClassroom
        val session = sc.session ?: return
        if ("submit" in sc.loading) return
        val gen = authGeneration
        val token = session.token
        host.updateSecondClassroom { it.copy(loading = it.loading + "submit") }
        launchTracked {
            try {
                block(token)
                if (!isCurrentSession(token, gen)) return@launchTracked
                host.updateSecondClassroom { it.copy(loading = it.loading - "submit") }
                host.emitMessage(successToast)
                afterSuccess()
            } catch (e: Throwable) {
                val msg = handleError(e, token, gen, actionError) ?: return@launchTracked
                host.emitMessage(msg)
            } finally {
                if (authGeneration == gen) host.updateSecondClassroom { it.copy(loading = it.loading - "submit") }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Extended read-only modules (verified live against win.9xueqi.com)
    // -------------------------------------------------------------------------

    fun loadActivityPlaza(
        search: String = host.state.secondClassroom.extra.plazaSearch,
        classifyId: Long = host.state.secondClassroom.extra.plazaClassifyId,
        force: Boolean = false,
    ) {
        val sc = host.state.secondClassroom
        val session = sc.session ?: return
        if ("plaza" in sc.loading) return
        val trimmed = search.trim()
        if (sc.extra.plazaLoaded && !force && trimmed == sc.extra.plazaSearch && classifyId == sc.extra.plazaClassifyId) return
        val gen = authGeneration
        val token = session.token
        host.updateSecondClassroom {
            it.copy(
                loading = it.loading + "plaza",
                extra = it.extra.copy(plazaSearch = trimmed, plazaClassifyId = classifyId, plazaError = null),
            )
        }
        launchTracked {
            try {
                val (choices, page) = coroutineScope {
                    val c = if (sc.extra.plazaFilters.isEmpty() || force) {
                        async { runCatching { remote.activityChoiceConfig(token) }.getOrNull() }
                    } else null
                    val p = async { remote.activityPlazaList(token, search = trimmed, classifyId = classifyId, pageSize = 20) }
                    c?.await() to p.await()
                }
                if (!isCurrentSession(token, gen)) return@launchTracked
                host.updateSecondClassroom { state ->
                    state.copy(
                        loading = state.loading - "plaza",
                        extra = state.extra.copy(
                            plazaFilters = choices?.classifyOptions?.takeIf { it.isNotEmpty() } ?: state.extra.plazaFilters,
                            plazaActivities = page.list,
                            plazaTotal = page.total,
                            plazaLoaded = true,
                            plazaError = null,
                        ),
                    )
                }
            } catch (e: Throwable) {
                val msg = handleError(e, token, gen, "加载活动广场失败") ?: return@launchTracked
                host.updateSecondClassroom {
                    it.copy(loading = it.loading - "plaza", extra = it.extra.copy(plazaLoaded = true, plazaError = msg))
                }
            } finally {
                if (authGeneration == gen) host.updateSecondClassroom { it.copy(loading = it.loading - "plaza") }
            }
        }
    }

    fun loadActivityDetail(activityId: Long, force: Boolean = false) {
        val sc = host.state.secondClassroom
        val session = sc.session ?: return
        if ("activity_detail" in sc.loading && sc.extra.selectedActivityId == activityId) return
        if (!force && sc.extra.selectedActivityId == activityId && sc.extra.selectedActivityDetail != null) return
        val request = ++activityRequestSeq
        val gen = authGeneration
        val token = session.token
        host.updateSecondClassroom {
            it.copy(
                loading = it.loading + "activity_detail",
                extra = it.extra.copy(
                    selectedActivityId = activityId,
                    selectedActivityDetail = if (it.extra.selectedActivityId == activityId) it.extra.selectedActivityDetail else null,
                    activityDetailError = null,
                ),
            )
        }
        launchTracked {
            try {
                val detail = remote.activityDetail(token, activityId)
                if (request != activityRequestSeq || !isCurrentSession(token, gen)) return@launchTracked
                if (host.state.secondClassroom.extra.selectedActivityId != activityId) return@launchTracked
                host.updateSecondClassroom {
                    it.copy(
                        loading = it.loading - "activity_detail",
                        extra = it.extra.copy(selectedActivityDetail = detail, activityDetailError = null),
                    )
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (request != activityRequestSeq) return@launchTracked
                val msg = handleError(e, token, gen, "加载活动详情失败") ?: return@launchTracked
                if (host.state.secondClassroom.extra.selectedActivityId == activityId) {
                    host.updateSecondClassroom {
                        it.copy(loading = it.loading - "activity_detail", extra = it.extra.copy(activityDetailError = msg))
                    }
                }
            } finally {
                if (authGeneration == gen && request == activityRequestSeq) {
                    host.updateSecondClassroom { it.copy(loading = it.loading - "activity_detail") }
                }
            }
        }
    }

    fun loadAssignCredits(
        classifyId: String = host.state.secondClassroom.extra.assignSelectedClassifyId,
        yearId: String = host.state.secondClassroom.extra.assignSelectedYearId,
        force: Boolean = false,
    ) {
        val sc = host.state.secondClassroom
        val session = sc.session ?: return
        if ("assign" in sc.loading) return
        if (sc.extra.assignLoaded && !force && classifyId == sc.extra.assignSelectedClassifyId && yearId == sc.extra.assignSelectedYearId) return
        val gen = authGeneration
        val token = session.token
        host.updateSecondClassroom {
            it.copy(
                loading = it.loading + "assign",
                extra = it.extra.copy(assignSelectedClassifyId = classifyId, assignSelectedYearId = yearId, assignError = null),
            )
        }
        launchTracked {
            try {
                val userId = session.userId.ifBlank { remote.getUserId(token).orEmpty() }
                if (!isCurrentSession(token, gen)) return@launchTracked
                if (userId.isBlank()) {
                    host.updateSecondClassroom {
                        it.copy(loading = it.loading - "assign", extra = it.extra.copy(assignLoaded = true, assignError = "未获取到用户编号"))
                    }
                    return@launchTracked
                }
                val (cats, years, total, records) = coroutineScope {
                    val c = if (sc.extra.assignCategories.isEmpty() || force) {
                        async { runCatching { remote.systemParaList(token, "evaluate", "classify_type") }.getOrDefault(emptyList()) }
                    } else null
                    val y = if (sc.extra.assignYears.isEmpty() || force) {
                        async { runCatching { remote.assignYears(token) }.getOrDefault(emptyList()) }
                    } else null
                    val t = async { runCatching { remote.assignTotalScore(token, userId, yearId = yearId, classifyId = classifyId) }.getOrNull() }
                    val r = async { remote.assignScoreRecords(token, userId, yearId = yearId, classifyId = classifyId) }
                    AssignBundle(c?.await(), y?.await(), t.await(), r.await())
                }
                if (!isCurrentSession(token, gen)) return@launchTracked
                val updatedSession = if (session.userId.isBlank()) session.copy(userId = userId) else session
                host.updateSecondClassroom { state ->
                    state.copy(
                        session = updatedSession,
                        loading = state.loading - "assign",
                        extra = state.extra.copy(
                            assignCategories = cats?.takeIf { it.isNotEmpty() } ?: state.extra.assignCategories,
                            assignYears = years?.takeIf { it.isNotEmpty() } ?: state.extra.assignYears,
                            assignTotalScore = total,
                            assignRecords = records,
                            assignLoaded = true,
                            assignError = null,
                        ),
                    )
                }
                if (updatedSession != session) host.persistOnline()
            } catch (e: Throwable) {
                val msg = handleError(e, token, gen, "加载教务赋分失败") ?: return@launchTracked
                host.updateSecondClassroom {
                    it.copy(loading = it.loading - "assign", extra = it.extra.copy(assignLoaded = true, assignError = msg))
                }
            } finally {
                if (authGeneration == gen) host.updateSecondClassroom { it.copy(loading = it.loading - "assign") }
            }
        }
    }

    fun loadDeclareOverview(
        search: String = host.state.secondClassroom.extra.declareSearch,
        classifyId: Long = host.state.secondClassroom.extra.declareClassifyId,
        force: Boolean = false,
    ) {
        val sc = host.state.secondClassroom
        val session = sc.session ?: return
        if ("declare" in sc.loading) return
        val trimmed = search.trim()
        if (sc.extra.declareLoaded && !force && trimmed == sc.extra.declareSearch && classifyId == sc.extra.declareClassifyId) return
        val gen = authGeneration
        val token = session.token
        host.updateSecondClassroom {
            it.copy(
                loading = it.loading + "declare",
                extra = it.extra.copy(declareSearch = trimmed, declareClassifyId = classifyId, declareError = null),
            )
        }
        launchTracked {
            try {
                val (choices, projects, requests) = coroutineScope {
                    val c = if (sc.extra.declareFilters.isEmpty() || force) {
                        async { runCatching { remote.declareChoiceConfig(token) }.getOrNull() }
                    } else null
                    val p = async { remote.declareProjects(token, search = trimmed, classifyId = classifyId, pageSize = 25) }
                    val r = async { runCatching { remote.declareRequests(token, pageSize = 20) }.getOrNull() }
                    Triple(c?.await(), p.await(), r.await())
                }
                if (!isCurrentSession(token, gen)) return@launchTracked
                host.updateSecondClassroom { state ->
                    state.copy(
                        loading = state.loading - "declare",
                        extra = state.extra.copy(
                            declareFilters = choices?.classifyOptions?.takeIf { it.isNotEmpty() } ?: state.extra.declareFilters,
                            declareProjects = projects.list,
                            declareProjectsTotal = projects.total,
                            declareRequests = requests?.list ?: state.extra.declareRequests,
                            declareRequestsTotal = requests?.total ?: state.extra.declareRequestsTotal,
                            declareLoaded = true,
                            declareError = null,
                        ),
                    )
                }
            } catch (e: Throwable) {
                val msg = handleError(e, token, gen, "加载奖项申报失败") ?: return@launchTracked
                host.updateSecondClassroom {
                    it.copy(loading = it.loading - "declare", extra = it.extra.copy(declareLoaded = true, declareError = msg))
                }
            } finally {
                if (authGeneration == gen) host.updateSecondClassroom { it.copy(loading = it.loading - "declare") }
            }
        }
    }

    fun loadDeclareProjectDetail(projectId: Long) {
        val session = host.state.secondClassroom.session ?: return
        val request = ++declareRequestSeq
        val gen = authGeneration
        val token = session.token
        host.updateSecondClassroom {
            it.copy(
                loading = it.loading + "declare_detail",
                extra = it.extra.copy(selectedDeclareDetail = null, declareDetailError = null),
            )
        }
        launchTracked {
            try {
                val detail = remote.declareProjectDetail(token, projectId)
                if (request != declareRequestSeq || !isCurrentSession(token, gen)) return@launchTracked
                host.updateSecondClassroom {
                    it.copy(
                        loading = it.loading - "declare_detail",
                        extra = it.extra.copy(selectedDeclareDetail = detail, declareDetailError = null),
                    )
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (request != declareRequestSeq) return@launchTracked
                val msg = handleError(e, token, gen, "加载奖项详情失败") ?: return@launchTracked
                host.updateSecondClassroom {
                    it.copy(loading = it.loading - "declare_detail", extra = it.extra.copy(declareDetailError = msg))
                }
            } finally {
                if (authGeneration == gen && request == declareRequestSeq) {
                    host.updateSecondClassroom { it.copy(loading = it.loading - "declare_detail") }
                }
            }
        }
    }

    fun clearSelectedDeclareDetail() {
        declareRequestSeq++
        host.updateSecondClassroom {
            it.copy(
                loading = it.loading - "declare_detail",
                extra = it.extra.copy(selectedDeclareDetail = null, declareDetailError = null),
            )
        }
    }

    fun loadOrgPlaza(
        search: String = host.state.secondClassroom.extra.orgSearch,
        nature: Int = host.state.secondClassroom.extra.orgSelectedNature,
        force: Boolean = false,
    ) {
        val sc = host.state.secondClassroom
        val session = sc.session ?: return
        if ("org_plaza" in sc.loading) return
        val trimmed = search.trim()
        if (sc.extra.orgPlazaLoaded && !force && trimmed == sc.extra.orgSearch && nature == sc.extra.orgSelectedNature) return
        val gen = authGeneration
        val token = session.token
        host.updateSecondClassroom {
            it.copy(
                loading = it.loading + "org_plaza",
                extra = it.extra.copy(orgSearch = trimmed, orgSelectedNature = nature, orgPlazaError = null),
            )
        }
        launchTracked {
            try {
                val (natures, page) = coroutineScope {
                    val n = if (sc.extra.orgNatures.isEmpty() || force) {
                        async { runCatching { remote.orgNatures(token) }.getOrDefault(emptyList()) }
                    } else null
                    val p = async { remote.orgPlazaList(token, search = trimmed, nature = nature, pageSize = 30) }
                    n?.await() to p.await()
                }
                if (!isCurrentSession(token, gen)) return@launchTracked
                host.updateSecondClassroom { state ->
                    state.copy(
                        loading = state.loading - "org_plaza",
                        extra = state.extra.copy(
                            orgNatures = natures?.takeIf { it.isNotEmpty() } ?: state.extra.orgNatures,
                            orgPlazaList = page.list,
                            orgPlazaTotal = page.total,
                            orgPlazaLoaded = true,
                            orgPlazaError = null,
                        ),
                    )
                }
            } catch (e: Throwable) {
                val msg = handleError(e, token, gen, "加载学生组织广场失败") ?: return@launchTracked
                host.updateSecondClassroom {
                    it.copy(loading = it.loading - "org_plaza", extra = it.extra.copy(orgPlazaLoaded = true, orgPlazaError = msg))
                }
            } finally {
                if (authGeneration == gen) host.updateSecondClassroom { it.copy(loading = it.loading - "org_plaza") }
            }
        }
    }

    fun loadOrgDetail(orgId: Long, force: Boolean = false) {
        val sc = host.state.secondClassroom
        val session = sc.session ?: return
        if ("org_detail" in sc.loading && sc.extra.selectedOrgId == orgId) return
        if (!force && sc.extra.selectedOrgId == orgId && sc.extra.selectedOrgDetail != null) return
        val request = ++orgRequestSeq
        val gen = authGeneration
        val token = session.token
        host.updateSecondClassroom {
            it.copy(
                loading = it.loading + "org_detail",
                extra = it.extra.copy(
                    selectedOrgId = orgId,
                    selectedOrgDetail = if (it.extra.selectedOrgId == orgId) it.extra.selectedOrgDetail else null,
                    orgDetailError = null,
                ),
            )
        }
        launchTracked {
            try {
                val detail = remote.orgDetail(token, orgId)
                if (request != orgRequestSeq || !isCurrentSession(token, gen)) return@launchTracked
                if (host.state.secondClassroom.extra.selectedOrgId != orgId) return@launchTracked
                host.updateSecondClassroom {
                    it.copy(
                        loading = it.loading - "org_detail",
                        extra = it.extra.copy(selectedOrgDetail = detail, orgDetailError = null),
                    )
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (request != orgRequestSeq) return@launchTracked
                val msg = handleError(e, token, gen, "加载组织详情失败") ?: return@launchTracked
                if (host.state.secondClassroom.extra.selectedOrgId == orgId) {
                    host.updateSecondClassroom {
                        it.copy(loading = it.loading - "org_detail", extra = it.extra.copy(orgDetailError = msg))
                    }
                }
            } finally {
                if (authGeneration == gen && request == orgRequestSeq) {
                    host.updateSecondClassroom { it.copy(loading = it.loading - "org_detail") }
                }
            }
        }
    }

    fun loadEvaluateApplyDetail(applyId: Long, force: Boolean = false) {
        val sc = host.state.secondClassroom
        val session = sc.session ?: return
        if ("apply_detail" in sc.loading && sc.extra.selectedApplyId == applyId) return
        if (!force && sc.extra.selectedApplyId == applyId && sc.extra.selectedApplyDetail != null) return
        val request = ++applyRequestSeq
        val gen = authGeneration
        val token = session.token
        host.updateSecondClassroom {
            it.copy(
                loading = it.loading + "apply_detail",
                extra = it.extra.copy(
                    selectedApplyId = applyId,
                    selectedApplyDetail = if (it.extra.selectedApplyId == applyId) it.extra.selectedApplyDetail else null,
                    applyDetailError = null,
                ),
            )
        }
        launchTracked {
            try {
                val detail = remote.evaluateApplyDetail(token, applyId)
                if (request != applyRequestSeq || !isCurrentSession(token, gen)) return@launchTracked
                if (host.state.secondClassroom.extra.selectedApplyId != applyId) return@launchTracked
                host.updateSecondClassroom {
                    it.copy(
                        loading = it.loading - "apply_detail",
                        extra = it.extra.copy(selectedApplyDetail = detail, applyDetailError = null),
                    )
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (request != applyRequestSeq) return@launchTracked
                val msg = handleError(e, token, gen, "加载申报详情失败") ?: return@launchTracked
                if (host.state.secondClassroom.extra.selectedApplyId == applyId) {
                    host.updateSecondClassroom {
                        it.copy(loading = it.loading - "apply_detail", extra = it.extra.copy(applyDetailError = msg))
                    }
                }
            } finally {
                if (authGeneration == gen && request == applyRequestSeq) {
                    host.updateSecondClassroom { it.copy(loading = it.loading - "apply_detail") }
                }
            }
        }
    }

    fun loadFaq(
        type: Int = host.state.secondClassroom.extra.faqSelectedType,
        search: String = host.state.secondClassroom.extra.faqSearch,
        force: Boolean = false,
    ) {
        val sc = host.state.secondClassroom
        val session = sc.session ?: return
        if ("faq" in sc.loading) return
        val trimmed = search.trim()
        if (sc.extra.faqLoaded && !force && type == sc.extra.faqSelectedType && trimmed == sc.extra.faqSearch) return
        val gen = authGeneration
        val token = session.token
        host.updateSecondClassroom {
            it.copy(
                loading = it.loading + "faq",
                extra = it.extra.copy(faqSelectedType = type, faqSearch = trimmed, faqError = null),
            )
        }
        launchTracked {
            try {
                val (cats, page) = coroutineScope {
                    val c = if (sc.extra.faqCategories.isEmpty() || force) {
                        async { runCatching { remote.systemParaList(token, "systempal") }.getOrDefault(emptyList()) }
                    } else null
                    val p = async { remote.faqList(token, type = type, keyWord = trimmed, pageSize = 40) }
                    c?.await() to p.await()
                }
                if (!isCurrentSession(token, gen)) return@launchTracked
                host.updateSecondClassroom { state ->
                    state.copy(
                        loading = state.loading - "faq",
                        extra = state.extra.copy(
                            faqCategories = cats?.takeIf { it.isNotEmpty() } ?: state.extra.faqCategories,
                            faqItems = page.list,
                            faqTotal = page.total,
                            faqLoaded = true,
                            faqError = null,
                        ),
                    )
                }
            } catch (e: Throwable) {
                val msg = handleError(e, token, gen, "加载帮助中心失败") ?: return@launchTracked
                host.updateSecondClassroom {
                    it.copy(loading = it.loading - "faq", extra = it.extra.copy(faqLoaded = true, faqError = msg))
                }
            } finally {
                if (authGeneration == gen) host.updateSecondClassroom { it.copy(loading = it.loading - "faq") }
            }
        }
    }

    fun loadHubSection(section: SecondClassroomHubSection, force: Boolean = false) {
        val sc = host.state.secondClassroom
        val session = sc.session ?: return
        if ("hub" in sc.loading) return
        val alreadyLoaded = when (section) {
            SecondClassroomHubSection.INBOX -> sc.extra.inboxLoaded
            SecondClassroomHubSection.SQUARE -> sc.extra.dynamicLoaded
            SecondClassroomHubSection.CLOCK -> sc.extra.clockLoaded
            SecondClassroomHubSection.SITE -> sc.extra.sitesLoaded
            SecondClassroomHubSection.BUILD -> sc.extra.buildLoaded
            else -> section in sc.extra.specialLoaded
        }
        if (alreadyLoaded && !force) return
        val gen = authGeneration
        val token = session.token
        host.updateSecondClassroom { it.copy(loading = it.loading + "hub") }
        launchTracked {
            try {
                when (section) {
                    SecondClassroomHubSection.INBOX -> {
                        val (todo, noticePage) = coroutineScope {
                            val t = async { remote.todoSummary(token) }
                            val n = async { remote.noticeList(token, pageSize = 20) }
                            t.await() to n.await()
                        }
                        if (!isCurrentSession(token, gen)) return@launchTracked
                        host.updateSecondClassroom { state ->
                            state.copy(
                                loading = state.loading - "hub",
                                extra = state.extra.copy(
                                    todoSummary = todo,
                                    notices = noticePage.list,
                                    inboxLoaded = true,
                                    inboxError = null,
                                ),
                            )
                        }
                    }
                    SecondClassroomHubSection.SQUARE -> {
                        val page = remote.dynamicFeed(token, pageSize = 20)
                        if (!isCurrentSession(token, gen)) return@launchTracked
                        host.updateSecondClassroom { state ->
                            state.copy(
                                loading = state.loading - "hub",
                                extra = state.extra.copy(
                                    dynamicPosts = page.list,
                                    dynamicTotal = page.total,
                                    dynamicLoaded = true,
                                    dynamicError = null,
                                ),
                            )
                        }
                    }
                    SecondClassroomHubSection.CLOCK -> {
                        val tasks = remote.clockTasks(token, System.currentTimeMillis())
                        if (!isCurrentSession(token, gen)) return@launchTracked
                        host.updateSecondClassroom { state ->
                            state.copy(
                                loading = state.loading - "hub",
                                extra = state.extra.copy(clockTasks = tasks, clockLoaded = true, clockError = null),
                            )
                        }
                    }
                    SecondClassroomHubSection.SITE -> {
                        val todayMs = EvaluateApplyPayload.dateToShanghaiEpochMs(LocalDate.now())
                        val page = remote.siteList(token, useDateMs = todayMs, pageSize = 20)
                        if (!isCurrentSession(token, gen)) return@launchTracked
                        host.updateSecondClassroom { state ->
                            state.copy(
                                loading = state.loading - "hub",
                                extra = state.extra.copy(sites = page.list, sitesLoaded = true, sitesError = null),
                            )
                        }
                    }
                    SecondClassroomHubSection.BUILD -> {
                        val page = remote.buildActivities(token, pageSize = 20)
                        if (!isCurrentSession(token, gen)) return@launchTracked
                        host.updateSecondClassroom { state ->
                            state.copy(
                                loading = state.loading - "hub",
                                extra = state.extra.copy(buildActivities = page.list, buildLoaded = true, buildError = null),
                            )
                        }
                    }
                    SecondClassroomHubSection.IDEOLOGY,
                    SecondClassroomHubSection.INNOVATION,
                    SecondClassroomHubSection.VOLUNTEER,
                    SecondClassroomHubSection.PRACTICE -> {
                        val items = when (section) {
                            SecondClassroomHubSection.IDEOLOGY -> remote.ideologyStudios(token)
                            SecondClassroomHubSection.INNOVATION -> remote.innovationContests(token)
                            SecondClassroomHubSection.VOLUNTEER -> remote.volunteerStatus(token)
                            SecondClassroomHubSection.PRACTICE -> remote.practiceTopics(token)
                            else -> emptyList()
                        }
                        if (!isCurrentSession(token, gen)) return@launchTracked
                        host.updateSecondClassroom { state ->
                            state.copy(
                                loading = state.loading - "hub",
                                extra = state.extra.copy(
                                    specialItems = state.extra.specialItems + (section to items),
                                    specialLoaded = state.extra.specialLoaded + section,
                                    specialErrors = state.extra.specialErrors - section,
                                ),
                            )
                        }
                    }
                }
            } catch (e: Throwable) {
                val msg = handleError(e, token, gen, "加载${section.title}失败") ?: return@launchTracked
                host.updateSecondClassroom { state ->
                    val nextExtra = when (section) {
                        SecondClassroomHubSection.INBOX -> state.extra.copy(inboxLoaded = true, inboxError = msg)
                        SecondClassroomHubSection.SQUARE -> state.extra.copy(dynamicLoaded = true, dynamicError = msg)
                        SecondClassroomHubSection.CLOCK -> state.extra.copy(clockLoaded = true, clockError = msg)
                        SecondClassroomHubSection.SITE -> state.extra.copy(sitesLoaded = true, sitesError = msg)
                        SecondClassroomHubSection.BUILD -> state.extra.copy(buildLoaded = true, buildError = msg)
                        else -> state.extra.copy(
                            specialLoaded = state.extra.specialLoaded + section,
                            specialErrors = state.extra.specialErrors + (section to msg),
                        )
                    }
                    state.copy(loading = state.loading - "hub", extra = nextExtra)
                }
            } finally {
                if (authGeneration == gen) host.updateSecondClassroom { it.copy(loading = it.loading - "hub") }
            }
        }
    }

    private data class AssignBundle(
        val categories: List<com.slu.campus.online.SecondClassroomFilterOption>?,
        val years: List<com.slu.campus.online.SecondClassroomAcademicYear>?,
        val total: Double?,
        val records: List<com.slu.campus.online.SecondClassroomAssignRecord>,
    )

    private data class HomeBundle(
        val session: SecondClassroomSession?,
        val modules: com.slu.campus.online.SecondClassroomModules?,
        val config: SecondClassroomPlatformConfig?,
        val unread: Int?,
        val banners: List<com.slu.campus.online.SecondClassroomBanner>?,
        val notices: List<com.slu.campus.online.SecondClassroomAnnouncement>?,
        val pop: com.slu.campus.online.SecondClassroomReportPop?,
        val achievement: com.slu.campus.online.SecondClassroomAchievementDetail?,
        val ways: List<com.slu.campus.online.SecondClassroomWaysConvert>?,
        val activities: List<com.slu.campus.online.SecondClassroomActivity>?,
        val selfRank: com.slu.campus.online.SecondClassroomSelfRank?,
        val credit: com.slu.campus.online.SecondClassroomCreditSummary?,
    )

    private data class AchievementBundle(
        val detail: com.slu.campus.online.SecondClassroomAchievementDetail?,
        val ways: List<com.slu.campus.online.SecondClassroomWaysConvert>?,
        val rank: List<com.slu.campus.online.SecondClassroomRankItem>?,
        val selfRank: com.slu.campus.online.SecondClassroomSelfRank?,
        val byClassify: List<com.slu.campus.online.SecondClassroomClassifyScore>?,
        val byTerm: List<com.slu.campus.online.SecondClassroomTermScore>?,
    )

    private companion object {
        const val CONFIG_TTL_MS = 60_000L
        const val UNREAD_TTL_MS = 30_000L
    }
}
