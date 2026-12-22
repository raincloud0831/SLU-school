package com.slu.campus.ui.controllers

import com.slu.campus.online.DormApplyPayload
import com.slu.campus.online.DormCaptchaRequiredException
import com.slu.campus.online.DormLeaveRecord
import com.slu.campus.online.DormLeaveRemote
import com.slu.campus.online.DormSession
import com.slu.campus.online.DormValidation
import com.slu.campus.online.OnlineException
import com.slu.campus.online.userMessage
import com.slu.campus.ui.DetailRoute
import com.slu.campus.ui.DormLeaveUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Domain controller for 智慧校园 · 宿舍外出报备 (`sskq.ahzhuke.cn`).
 *
 * - Credentials (`account` + `dormPassword`) are encrypted in Android Keystore via `OnlineStore`
 *   so cold-start cookie renewal is automatic unless the server challenges with a graphic captcha.
 * - Falls back to `OfflineCacheStore.loadDormLeave()` whenever the school server is unreachable.
 * - Never logs passwords, tokens, cookies, or personal identifiers.
 */
internal class DormLeaveFeatureController(
    private val host: CampusFeatureHost,
    private val remote: DormLeaveRemote,
) {
    var dormPassword: String? = null
    private var sessionWarmedInProcess: Boolean = false
    private var authGeneration: Long = 0L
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

    fun clearAuthError() {
        host.updateState { it.copy(dorm = it.dorm.copy(authError = null)) }
    }

    fun clearActionError() {
        host.updateState { it.copy(dorm = it.dorm.copy(actionError = null)) }
    }

    fun submitLogin(accountInput: String, passwordInput: String, verifyCodeInput: String = "") {
        val account = accountInput.trim()
        if (account.isBlank()) {
            host.updateState { it.copy(dorm = it.dorm.copy(authError = "请输入学号 / 账号")) }
            return
        }
        if (passwordInput.isBlank()) {
            host.updateState { it.copy(dorm = it.dorm.copy(authError = "请输入智慧校园密码")) }
            return
        }
        if (host.state.dorm.authLoading) return
        val generation = ++authGeneration
        host.updateState {
            it.copy(
                dorm = it.dorm.copy(
                    loading = it.dorm.loading + "auth",
                    authError = null,
                    lastAccount = account,
                ),
            )
        }
        launchTracked {
            try {
                val session = remote.login(
                    account = account,
                    password = passwordInput,
                    verifyCode = verifyCodeInput.trim().takeIf { it.isNotBlank() },
                )
                if (authGeneration != generation) return@launchTracked
                dormPassword = passwordInput
                sessionWarmedInProcess = true
                host.updateState { current ->
                    val replacedStack = current.detailStack
                        .filterNot { it == DetailRoute.DormLogin }
                        .let { stack -> host.pushDetail(stack, DetailRoute.DormLeave) }
                    current.copy(
                        detailStack = replacedStack,
                        dorm = current.dorm.copy(
                            session = session,
                            hasStoredPassword = true,
                            lastAccount = account,
                            loading = current.dorm.loading - "auth",
                            authError = null,
                            sessionExpired = false,
                            captcha = null,
                        ),
                    )
                }
                host.persistOnline()
                host.emitMessage("智慧校园账号绑定成功")
                loadAll(announce = false, force = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: DormCaptchaRequiredException) {
                if (authGeneration != generation) return@launchTracked
                host.updateState {
                    it.copy(
                        dorm = it.dorm.copy(
                            loading = it.dorm.loading - "auth",
                            authError = e.message ?: "请输入图形验证码后再登录",
                            captcha = e.challenge,
                        ),
                    )
                }
            } catch (e: Throwable) {
                if (authGeneration != generation) return@launchTracked
                host.updateState {
                    it.copy(
                        dorm = it.dorm.copy(
                            loading = it.dorm.loading - "auth",
                            authError = e.userMessage("智慧校园登录失败，请检查账号和密码"),
                        ),
                    )
                }
            }
        }
    }

    fun refreshCaptcha(accountInput: String) {
        val account = accountInput.trim().ifBlank { host.state.dorm.lastAccount }
        if (account.isBlank() || "captcha" in host.state.dorm.loading) return
        host.updateState { it.copy(dorm = it.dorm.copy(loading = it.dorm.loading + "captcha")) }
        launchTracked {
            try {
                val challenge = remote.fetchCaptcha(account)
                host.updateState {
                    it.copy(
                        dorm = it.dorm.copy(
                            loading = it.dorm.loading - "captcha",
                            captcha = challenge,
                            authError = null,
                        ),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                host.updateState {
                    it.copy(
                        dorm = it.dorm.copy(
                            loading = it.dorm.loading - "captcha",
                            authError = e.userMessage("刷新验证码失败"),
                        ),
                    )
                }
            }
        }
    }

    fun loadAll(announce: Boolean = false, force: Boolean = false) {
        val dorm = host.state.dorm
        val session = dorm.session ?: return
        if (!force && dorm.loaded && !dorm.fromCache && "overview" !in dorm.loading) return
        if ("overview" in dorm.loading) return
        val generation = authGeneration
        host.updateState {
            it.copy(
                dorm = it.dorm.copy(
                    loading = it.dorm.loading + "overview",
                    error = null,
                ),
            )
        }
        launchTracked {
            try {
                val (overview, page) = withAutoRelogin(session) { activeSession ->
                    val ov = remote.fetchOverview(activeSession)
                    val pg = runCatching { remote.fetchRecords(pageNo = 1, pageSize = 15, type = "1") }
                        .getOrElse {
                            val fallbackList = listOfNotNull(ov.latestRecord)
                            com.slu.campus.online.DormLeavePageResult(
                                records = fallbackList,
                                total = maxOf(ov.totalCount, fallbackList.size),
                                pageNo = 1,
                                totalPages = if (fallbackList.isEmpty()) 0 else 1,
                            )
                        }
                    ov to pg
                }
                if (authGeneration != generation) return@launchTracked
                val mergedRecords = mergeRecords(overview.latestRecord, page.records)
                val total = maxOf(overview.totalCount, page.total, mergedRecords.size)
                val nowMs = System.currentTimeMillis()
                host.offlineCache.saveDormLeave(
                    account = overview.session.account,
                    leaveTypes = overview.leaveTypes,
                    campuses = overview.campuses,
                    latestRecord = overview.latestRecord,
                    records = mergedRecords,
                    totalCount = total,
                    nowMs = nowMs,
                )
                host.updateState {
                    it.copy(
                        dorm = it.dorm.copy(
                            session = overview.session,
                            loading = it.dorm.loading - "overview",
                            leaveTypes = overview.leaveTypes,
                            campuses = overview.campuses,
                            latestRecord = overview.latestRecord,
                            records = mergedRecords,
                            totalCount = total,
                            recordsPage = page.pageNo,
                            recordsTotalPages = page.totalPages,
                            loaded = true,
                            fromCache = false,
                            updatedAtMs = nowMs,
                            error = null,
                            sessionExpired = false,
                        ),
                    )
                }
                host.persistOnline()
                if (announce) host.emitMessage("宿舍外出报备信息已更新")
            } catch (e: CancellationException) {
                throw e
            } catch (e: DormCaptchaRequiredException) {
                if (authGeneration != generation) return@launchTracked
                sessionWarmedInProcess = false
                host.updateState {
                    it.copy(
                        dorm = it.dorm.copy(
                            loading = it.dorm.loading - "overview",
                            sessionExpired = true,
                            captcha = e.challenge,
                            authError = "登录会话已过期，请输入图形验证码重新验证",
                            error = "会话已过期，需要重新输入验证码登录",
                        ),
                    )
                }
            } catch (e: OnlineException) {
                if (authGeneration != generation) return@launchTracked
                if (e.sessionExpired) {
                    sessionWarmedInProcess = false
                    host.updateState {
                        it.copy(
                            dorm = it.dorm.copy(
                                loading = it.dorm.loading - "overview",
                                sessionExpired = true,
                                error = e.message ?: "智慧校园会话已过期，请重新登录",
                            ),
                        )
                    }
                } else {
                    applyOfflineFallback(session.account, e.userMessage("宿舍考勤服务暂不可用"))
                }
            } catch (e: Throwable) {
                if (authGeneration != generation) return@launchTracked
                applyOfflineFallback(session.account, e.userMessage("宿舍考勤服务暂不可用"))
            }
        }
    }

    fun loadMoreRecords() {
        val dorm = host.state.dorm
        val session = dorm.session ?: return
        if ("records_more" in dorm.loading || dorm.recordsPage >= dorm.recordsTotalPages) return
        val nextPage = dorm.recordsPage + 1
        val generation = authGeneration
        host.updateState { it.copy(dorm = it.dorm.copy(loading = it.dorm.loading + "records_more")) }
        launchTracked {
            try {
                val page = withAutoRelogin(session) {
                    remote.fetchRecords(pageNo = nextPage, pageSize = 15, type = "1")
                }
                if (authGeneration != generation) return@launchTracked
                val combined = (host.state.dorm.records + page.records)
                    .distinctBy { it.id.ifBlank { "${it.flowId}|${it.beginTime}|${it.leavingReason}" } }
                host.updateState {
                    it.copy(
                        dorm = it.dorm.copy(
                            loading = it.dorm.loading - "records_more",
                            records = combined,
                            totalCount = maxOf(it.dorm.totalCount, page.total, combined.size),
                            recordsPage = page.pageNo,
                            recordsTotalPages = page.totalPages,
                        ),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (authGeneration != generation) return@launchTracked
                host.updateState { it.copy(dorm = it.dorm.copy(loading = it.dorm.loading - "records_more")) }
                host.emitMessage(e.userMessage("加载更多记录失败"))
            }
        }
    }

    fun submitLeaveApply(
        typeId: String,
        typeName: String,
        startDate: String,
        startTime: String,
        endDate: String,
        endTime: String,
        campusId: String,
        campusName: String,
        reason: String,
        onSubmitted: () -> Unit = {},
    ) {
        val dorm = host.state.dorm
        val session = dorm.session
        if (session == null) {
            host.emitMessage("请先绑定智慧校园账号")
            host.openDetail(DetailRoute.DormLogin)
            return
        }
        if (dorm.submitting) return
        val payload = DormApplyPayload(
            leavingId = session.effectivePersonId,
            typeId = typeId.trim(),
            typeName = typeName.trim(),
            beginTime = DormValidation.formatDateTime(startDate, startTime),
            finishTime = DormValidation.formatDateTime(endDate, endTime),
            campusId = campusId.trim().ifBlank { session.campusId },
            campusName = campusName.trim().ifBlank { session.campusName },
            leavingReason = reason.trim(),
            flowNeedApproval = 1,
        )
        val validationError = DormValidation.validateApply(payload)
        if (validationError != null) {
            host.updateState { it.copy(dorm = it.dorm.copy(actionError = validationError)) }
            host.emitMessage(validationError)
            return
        }
        val generation = authGeneration
        host.updateState {
            it.copy(
                dorm = it.dorm.copy(
                    loading = it.dorm.loading + "submit",
                    actionError = null,
                ),
            )
        }
        launchTracked {
            try {
                withAutoRelogin(session) { activeSession ->
                    remote.submitLeaveApply(payload.copy(leavingId = activeSession.effectivePersonId))
                }
                if (authGeneration != generation) return@launchTracked
                host.updateState {
                    it.copy(
                        dorm = it.dorm.copy(
                            loading = it.dorm.loading - "submit",
                            actionError = null,
                        ),
                    )
                }
                host.emitMessage("外出报备已提交")
                onSubmitted()
                loadAll(announce = false, force = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: DormCaptchaRequiredException) {
                if (authGeneration != generation) return@launchTracked
                sessionWarmedInProcess = false
                host.updateState {
                    it.copy(
                        dorm = it.dorm.copy(
                            loading = it.dorm.loading - "submit",
                            sessionExpired = true,
                            captcha = e.challenge,
                            authError = "登录会话已过期，请输入图形验证码重新登录",
                            actionError = "会话已过期，请重新登录后再提交",
                        ),
                    )
                }
                host.emitMessage("登录会话已过期，请先重新验证")
            } catch (e: Throwable) {
                if (authGeneration != generation) return@launchTracked
                val msg = e.userMessage("提交外出报备失败")
                host.updateState {
                    it.copy(
                        dorm = it.dorm.copy(
                            loading = it.dorm.loading - "submit",
                            actionError = msg,
                        ),
                    )
                }
                host.emitMessage(msg)
            }
        }
    }

    fun cancelLeave(recordId: String) {
        val session = host.state.dorm.session ?: return
        if (host.state.dorm.actingRecordId != null) return
        val generation = authGeneration
        host.updateState { it.copy(dorm = it.dorm.copy(actingRecordId = recordId, actionError = null)) }
        launchTracked {
            try {
                withAutoRelogin(session) { remote.cancelLeave(recordId) }
                if (authGeneration != generation) return@launchTracked
                host.updateState { it.copy(dorm = it.dorm.copy(actingRecordId = null)) }
                host.emitMessage("销假成功")
                loadAll(announce = false, force = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (authGeneration != generation) return@launchTracked
                val msg = e.userMessage("销假失败")
                host.updateState { it.copy(dorm = it.dorm.copy(actingRecordId = null, actionError = msg)) }
                host.emitMessage(msg)
            }
        }
    }

    fun requestPass(recordId: String) {
        val session = host.state.dorm.session ?: return
        if (host.state.dorm.actingRecordId != null) return
        val generation = authGeneration
        host.updateState { it.copy(dorm = it.dorm.copy(actingRecordId = recordId, actionError = null)) }
        launchTracked {
            try {
                withAutoRelogin(session) { remote.requestPass(recordId) }
                if (authGeneration != generation) return@launchTracked
                host.updateState { it.copy(dorm = it.dorm.copy(actingRecordId = null)) }
                host.emitMessage("已请求刷新门禁通行权限")
                loadAll(announce = false, force = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (authGeneration != generation) return@launchTracked
                val msg = e.userMessage("请求刷新通行权限失败")
                host.updateState { it.copy(dorm = it.dorm.copy(actingRecordId = null, actionError = msg)) }
                host.emitMessage(msg)
            }
        }
    }

    fun logout() {
        authGeneration++
        cancelInFlightJobs()
        dormPassword = null
        sessionWarmedInProcess = false
        remote.clearSession()
        host.offlineCache.clearDormLeave()
        val lastAccount = host.state.dorm.lastAccount.ifBlank { host.state.dorm.session?.account.orEmpty() }
        host.updateState { current ->
            val cleanedStack = current.detailStack.filterNot {
                it == DetailRoute.DormLeave || it == DetailRoute.DormLogin
            }
            current.copy(
                detailStack = cleanedStack,
                dorm = DormLeaveUiState(lastAccount = lastAccount),
            )
        }
        host.persistOnline()
        host.emitMessage("已退出智慧校园账号")
    }

    private suspend fun <T> withAutoRelogin(
        session: DormSession,
        block: suspend (DormSession) -> T,
    ): T {
        val storedPwd = dormPassword
        if (!sessionWarmedInProcess && !storedPwd.isNullOrBlank()) {
            val fresh = remote.login(session.account, storedPwd, verifyCode = null)
            sessionWarmedInProcess = true
            return block(fresh)
        }
        return try {
            block(session)
        } catch (e: OnlineException) {
            if (e.sessionExpired && !storedPwd.isNullOrBlank()) {
                val fresh = remote.login(session.account, storedPwd, verifyCode = null)
                sessionWarmedInProcess = true
                block(fresh)
            } else {
                throw e
            }
        }
    }

    private fun applyOfflineFallback(account: String, errorMsg: String) {
        val cached = host.offlineCache.loadDormLeave(account)
        if (cached != null) {
            host.updateState {
                it.copy(
                    dorm = it.dorm.copy(
                        loading = it.dorm.loading - "overview",
                        leaveTypes = cached.leaveTypes.ifEmpty { it.dorm.leaveTypes },
                        campuses = cached.campuses.ifEmpty { it.dorm.campuses },
                        latestRecord = cached.latestRecord ?: it.dorm.latestRecord,
                        records = cached.records.ifEmpty { it.dorm.records },
                        totalCount = maxOf(cached.totalCount, cached.records.size),
                        loaded = true,
                        fromCache = true,
                        updatedAtMs = cached.updatedAtMs,
                        error = errorMsg,
                    ),
                )
            }
        } else {
            host.updateState {
                it.copy(
                    dorm = it.dorm.copy(
                        loading = it.dorm.loading - "overview",
                        error = errorMsg,
                    ),
                )
            }
        }
    }

    private fun mergeRecords(latest: DormLeaveRecord?, list: List<DormLeaveRecord>): List<DormLeaveRecord> {
        if (latest == null) return list
        val exists = list.any {
            (latest.id.isNotBlank() && it.id == latest.id) ||
                (latest.flowId.isNotBlank() && it.flowId == latest.flowId)
        }
        return if (exists) list else listOf(latest) + list
    }
}
