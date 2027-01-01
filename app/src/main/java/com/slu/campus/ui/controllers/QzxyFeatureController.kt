package com.slu.campus.ui.controllers

import com.slu.campus.data.MainTab
import com.slu.campus.domain.formatMoney
import com.slu.campus.online.HairdryerOrder
import com.slu.campus.online.LifeCategory
import com.slu.campus.online.OnlineException
import com.slu.campus.online.QzxyAlipayResult
import com.slu.campus.online.QzxyBill
import com.slu.campus.online.QzxyController
import com.slu.campus.online.QzxyDeviceInfo
import com.slu.campus.online.QzxyProject
import com.slu.campus.online.QzxyRechargeChannel
import com.slu.campus.online.QzxyRechargeOrder
import com.slu.campus.online.QzxyRechargeProtocol
import com.slu.campus.online.QzxyRemote
import com.slu.campus.online.QzxySession
import com.slu.campus.online.QzxySettlement
import com.slu.campus.online.QzxyUsingOrder
import com.slu.campus.online.WasherMode
import com.slu.campus.online.WasherStartOutcome
import com.slu.campus.ui.DeviceActivity
import com.slu.campus.ui.statusKey
import com.slu.campus.online.ble.BleClient
import com.slu.campus.online.ble.BleOpenOutcome
import com.slu.campus.online.ble.BleRefreshOutcome
import com.slu.campus.online.ble.BleSettleOutcome
import com.slu.campus.online.ble.BleShowerController
import com.slu.campus.online.ble.BleStoredSession
import com.slu.campus.online.ble.MacFormat
import com.slu.campus.online.parseQzxyDeviceCode
import com.slu.campus.online.userMessage
import com.slu.campus.ui.BleUiState
import com.slu.campus.ui.DetailRoute
import com.slu.campus.ui.HairdryerUiState
import com.slu.campus.ui.LifeUsageState
import com.slu.campus.ui.ProjectWalletSummary
import com.slu.campus.ui.QzxyPaymentLaunch
import com.slu.campus.ui.QzxyProjectBill
import com.slu.campus.ui.QzxyRechargeUiState
import com.slu.campus.ui.QzxyUiState
import com.slu.campus.ui.WasherUiState
import com.slu.campus.widget.CampusWidgets
import com.slu.campus.widget.ReminderNotifications
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Domain controller for 趣智校园: authentication, multi-project wallet/bill sync & offline cache,
 * QR/BLE device binding, aliases/pinning, cloud & BLE shower/drinking water, washer, hairdryer,
 * and project wallet recharge.
 */
internal class QzxyFeatureController(
    private val host: CampusFeatureHost,
    private val qzxyRemote: QzxyRemote,
    private val bleTransportProvider: () -> BleClient,
) {
    private val bleTransport: BleClient get() = bleTransportProvider()

    var qzxyPassword: String? = null
    private var authGeneration: Long = 0L
    private val usageVersion = mutableMapOf<LifeCategory, Long>()
    private var paymentRequestSeq: Long = 0L
    private var activePaymentRequestId: Long? = null
    val devicesByProject = mutableMapOf<String, List<QzxyDeviceInfo>>()
    val selectedByProject = mutableMapOf<String, Map<LifeCategory, String>>()
    val bleSessionsByProject = mutableMapOf<String, Map<String, BleStoredSession>>()
    val projectSessions = mutableMapOf<String, QzxySession>()
    private val nearbyBleLookupInFlight = mutableSetOf<String>()
    private var loadWasherModesAfterRefresh = false
    private var loadHairdryerModesAfterRefresh = false

    private fun clearBleSession(snCode: String) {
        host.updateQzxy { it.copy(bleSessions = it.bleSessions - snCode) }
        syncProjectMapsFromState()
        host.persistOnline()
    }

    private fun isCategoryBusyOrActive(state: QzxyUiState, category: LifeCategory): Boolean {
        val currentSelected = state.selectedDevice(category)
        return when (category) {
            LifeCategory.WASHER -> state.washer.busy != null || state.washer.ownStatus?.isRunning == true
            LifeCategory.HAIR_DRYER -> state.hairdryer.busy != null || state.hairdryer.order?.isActive == true
            LifeCategory.SHOWER -> state.loading.any { it == "start_SHOWER" || it == "stop_SHOWER" } ||
                state.usage[category] is LifeUsageState.Mine ||
                (currentSelected != null && state.bleSessions.containsKey(currentSelected.snCode))
            LifeCategory.DRINKING -> state.loading.any { it == "start_DRINKING" || it == "stop_DRINKING" } ||
                state.usage[category] is LifeUsageState.Mine
        }
    }

    fun rememberCurrentProjectData() {
        syncProjectMapsFromState()
    }

    /**
     * Rebuilds the per-project maps persisted by OnlineStore from the aggregated UI state.
     * State.qzxy.devices is the single in-memory source of truth so devices from all projects
     * remain visible and controllable together.
     */
    fun syncProjectMapsFromState() {
        val qzxy = host.state.qzxy
        val fallbackProjectId = qzxy.session?.projectId
        devicesByProject.clear()
        selectedByProject.clear()
        bleSessionsByProject.clear()
        val allDevices = qzxy.devices.map { device ->
            val pid = device.projectId?.takeIf { it.isNotBlank() && it != "0" }
                ?: fallbackProjectId
            if (pid != null && device.projectId != pid) device.copy(projectId = pid) else device
        }
        allDevices.groupBy { it.projectId.orEmpty() }.forEach { (projectId, devices) ->
            if (projectId.isNotBlank()) devicesByProject[projectId] = devices
        }
        qzxy.selectedDevices.forEach { (category, mac) ->
            val normalizedMac = QzxyDeviceInfo.normalizeMac(mac)
            val device = allDevices.firstOrNull { QzxyDeviceInfo.normalizeMac(it.macAddress) == normalizedMac }
            val projectId = device?.projectId?.takeIf { it.isNotBlank() } ?: fallbackProjectId ?: return@forEach
            selectedByProject[projectId] = (selectedByProject[projectId].orEmpty() + (category to mac))
        }
        qzxy.bleSessions.forEach { (snCode, stored) ->
            val device = allDevices.firstOrNull { it.snCode == snCode }
            val projectId = device?.projectId?.takeIf { it.isNotBlank() } ?: fallbackProjectId
            if (!projectId.isNullOrBlank()) {
                bleSessionsByProject[projectId] = (bleSessionsByProject[projectId].orEmpty() + (snCode to stored))
            }
        }
    }

    private fun allProjectDevices(): List<QzxyDeviceInfo> {
        val byMac = LinkedHashMap<String, QzxyDeviceInfo>()
        devicesByProject.values.flatten().forEach { device ->
            val key = QzxyDeviceInfo.normalizeMac(device.macAddress).ifBlank { device.snCode }
            if (key.isNotBlank()) byMac[key] = device
        }
        return byMac.values.toList()
    }

    private fun deviceProjectId(device: QzxyDeviceInfo): String =
        device.projectId?.takeIf { it.isNotBlank() && it != "0" }
            ?: host.state.qzxy.session?.projectId.orEmpty()

    private fun clearProjectScopedData() {
        devicesByProject.clear()
        selectedByProject.clear()
        bleSessionsByProject.clear()
        projectSessions.clear()
        nearbyBleLookupInFlight.clear()
        loadWasherModesAfterRefresh = false
        loadHairdryerModesAfterRefresh = false
    }

    private fun saveWalletsCache() {
        val qzxy = host.state.qzxy
        val session = qzxy.session ?: return
        if (qzxy.wallet == null && qzxy.projectWallets.values.none { it.wallet != null }) return
        val ts = qzxy.walletUpdatedAtMs ?: System.currentTimeMillis()
        host.offlineCache.saveQzxyWallets(
            userId = session.userId,
            activeProjectId = session.projectId,
            wallet = qzxy.wallet,
            projectWallets = qzxy.projectWallets,
            updatedAtMs = ts,
        )
        CampusWidgets.refreshAll(host.appContext)
    }

    private fun saveBillsCache() {
        val qzxy = host.state.qzxy
        val session = qzxy.session ?: return
        if (!qzxy.billsLoaded && qzxy.projectBillProjectsLoaded.isEmpty()) return
        val bills = qzxy.projectBills
        val ts = qzxy.billsUpdatedAtMs ?: System.currentTimeMillis()
        host.offlineCache.saveQzxyBills(session.userId, bills, ts)
    }

    /**
     * True for any project-scoped session belonging to the currently logged-in Quzhi account.
     * Interactive and background operations may target a non-active project session without
     * changing the active wallet project; logout/relogin still invalidates them via authGeneration.
     */
    private fun isCurrentSession(session: QzxySession, generation: Long = authGeneration): Boolean {
        val current = host.state.qzxy.session ?: return false
        return authGeneration == generation &&
            current.userId == session.userId &&
            current.telephone == session.telephone &&
            session.projectId.isNotBlank()
    }

    private fun isAccountSession(session: QzxySession, generation: Long = authGeneration): Boolean =
        isCurrentSession(session, generation)

    private fun verifyProjectSession(session: QzxySession, projectId: String, generation: Long) {
        if (generation != authGeneration) throw CancellationException()
        if (projectId.isBlank() || projectId == "0" || session.projectId != projectId ||
            !isAccountSession(session, generation)
        ) {
            projectSessions.remove(projectId)
            throw OnlineException("项目或账号与当前选择不一致，请刷新项目后重试")
        }
    }

    private suspend fun sessionForProject(projectId: String, generation: Long): QzxySession {
        if (generation != authGeneration) throw CancellationException()
        val active = host.state.qzxy.session ?: throw OnlineException("请先登录趣智校园")
        val session = when (projectId) {
            active.projectId -> active
            else -> projectSessions[projectId] ?: qzxyRemote.switchProject(active, projectId).session
        }
        verifyProjectSession(session, projectId, generation)
        projectSessions[projectId] = session
        return session
    }

    private fun isSameAccountActive(phone: String, userId: String, generation: Long = authGeneration): Boolean {
        val current = host.state.qzxy.session ?: return false
        return authGeneration == generation && current.telephone == phone && current.userId == userId
    }

    fun disconnectBleTransport() {
        runCatching { bleTransport.disconnect() }
        host.updateQzxy { it.copy(ble = it.ble.copy(connecting = false, connected = false)) }
    }

    // ---------------------------------------------------------------------
    // Device aliases & pinning
    // ---------------------------------------------------------------------

    fun renameDevice(device: QzxyDeviceInfo, alias: String) {
        val mac = QzxyDeviceInfo.normalizeMac(device.macAddress)
        if (mac.isBlank()) return
        val normalizedAlias = alias.trim().replace(Regex("\\s+"), " ").take(18).trim()
        val next = host.state.qzxy.deviceAliases.toMutableMap()
        if (normalizedAlias.isBlank() || normalizedAlias == device.displayName) {
            next.remove(mac)
        } else {
            next[mac] = normalizedAlias
        }
        host.updateQzxy { it.copy(deviceAliases = next) }
        host.store.saveDeviceAliases(next)
        host.emitMessage("已更新设备备注")
    }

    fun togglePinDevice(device: QzxyDeviceInfo) {
        val mac = QzxyDeviceInfo.normalizeMac(device.macAddress)
        if (mac.isBlank()) return
        val current = host.state.qzxy.pinnedDeviceMacs
        val next = if (mac in current) current - mac else current + mac
        host.updateQzxy { it.copy(pinnedDeviceMacs = next) }
        host.store.savePinnedDeviceMacs(next)
        val label = host.state.qzxy.deviceLabel(device)
        host.emitMessage(if (mac in next) "已置顶设备：$label" else "已取消置顶：$label")
    }

    // ---------------------------------------------------------------------
    // Authentication
    // ---------------------------------------------------------------------

    private fun isValidPhone(phone: String): Boolean = phone.length == 11 && phone.all { it.isDigit() }

    fun clearAuthError() {
        host.updateQzxy { it.copy(authError = null, sessionExpired = false) }
    }

    fun clearDeviceError() {
        host.updateQzxy { it.copy(deviceError = null) }
    }

    fun submitLogin(phoneInput: String, password: String) {
        val phone = phoneInput.trim()
        if (!isValidPhone(phone)) {
            host.updateQzxy { it.copy(authError = "请输入 11 位手机号") }
            return
        }
        if (password.isBlank()) {
            host.updateQzxy { it.copy(authError = "请输入趣智校园登录密码") }
            return
        }
        if ("auth" in host.state.qzxy.loading) return
        host.updateQzxy { it.copy(loading = it.loading + "auth", authError = null) }
        host.scope.launch {
            try {
                val session = qzxyRemote.login(phone, password)
                onAuthenticated(session, password)
                loadProjects(force = true)
                syncData(announceSuccess = false, silent = true)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                host.updateQzxy {
                    it.copy(
                        loading = it.loading - "auth",
                        authError = e.userMessage("登录失败，请检查手机号和密码"),
                    )
                }
            }
        }
    }

    fun requestSmsCode(phoneInput: String) {
        val phone = phoneInput.trim()
        if (!isValidPhone(phone)) {
            host.updateQzxy { it.copy(authError = "请输入 11 位手机号") }
            return
        }
        if ("sms" in host.state.qzxy.loading) return
        host.updateQzxy { it.copy(loading = it.loading + "sms", authError = null) }
        host.scope.launch {
            try {
                qzxyRemote.requestSmsCode(phone)
                host.updateQzxy {
                    it.copy(
                        loading = it.loading - "sms",
                        authError = null,
                        smsRequestId = it.smsRequestId + 1,
                    )
                }
                host.emitMessage("验证码已发送，请注意查收短信")
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                host.updateQzxy {
                    it.copy(loading = it.loading - "sms", authError = e.userMessage("验证码发送失败"))
                }
            }
        }
    }

    fun submitSmsLogin(phoneInput: String, code: String) {
        val phone = phoneInput.trim()
        if (!isValidPhone(phone)) {
            host.updateQzxy { it.copy(authError = "请输入 11 位手机号") }
            return
        }
        if (code.trim().length < 4) {
            host.updateQzxy { it.copy(authError = "请输入短信验证码") }
            return
        }
        if ("auth" in host.state.qzxy.loading) return
        host.updateQzxy { it.copy(loading = it.loading + "auth", authError = null) }
        host.scope.launch {
            try {
                val session = qzxyRemote.smsLogin(phone, code.trim())
                onAuthenticated(session, rawPassword = null)
                loadProjects(force = true)
                syncData(announceSuccess = false, silent = true)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                host.updateQzxy {
                    it.copy(
                        loading = it.loading - "auth",
                        authError = e.userMessage("验证码登录失败"),
                    )
                }
            }
        }
    }

    private fun onAuthenticated(session: QzxySession, rawPassword: String?) {
        authGeneration++
        projectSessions.clear()
        val old = host.state.qzxy
        val oldPhone = old.session?.telephone
        val sameAccount = oldPhone == session.telephone && old.session?.userId == session.userId
        if (sameAccount) {
            rememberCurrentProjectData()
        } else {
            if (old.session != null) host.cancelDeviceReminders()
            clearProjectScopedData()
        }
        activePaymentRequestId = null
        runCatching { bleTransport.disconnect() }
        qzxyPassword = rawPassword
        loadWasherModesAfterRefresh = false
        loadHairdryerModesAfterRefresh = false
        val newProjectId = session.projectId
        val allDevices = if (sameAccount) old.devices else allProjectDevices()
        val allSelected = if (sameAccount) old.selectedDevices else selectedByProject.values
            .fold(mutableMapOf<LifeCategory, String>()) { acc, map -> acc.apply { map.forEach { (c, m) -> putIfAbsent(c, m) } } }
        val allBleSessions = if (sameAccount) old.bleSessions else bleSessionsByProject.values
            .fold(mutableMapOf<String, com.slu.campus.online.ble.BleStoredSession>()) { acc, map -> acc.apply { putAll(map) } }
        val keepSchool = if (sameAccount && old.session?.projectId == newProjectId) old.schoolName else session.schoolName
        projectSessions[newProjectId] = session.copy(schoolName = keepSchool ?: session.schoolName)
        host.updateState { state ->
            val current = state.qzxy
            val fresh = if (sameAccount) {
                QzxyUiState(
                    projects = current.projects,
                    projectsLoaded = current.projectsLoaded,
                    deviceAliases = current.deviceAliases,
                    pinnedDeviceMacs = current.pinnedDeviceMacs,
                )
            } else {
                QzxyUiState(
                    deviceAliases = current.deviceAliases,
                    pinnedDeviceMacs = current.pinnedDeviceMacs,
                )
            }
            state.copy(
                tab = MainTab.LIFE,
                detailStack = emptyList(),
                qzxy = fresh.copy(
                    session = session.copy(schoolName = keepSchool ?: session.schoolName),
                    hasStoredPassword = rawPassword != null,
                    loading = emptySet(),
                    authError = null,
                    deviceError = null,
                    sessionExpired = false,
                    accountName = (if (sameAccount) current.accountName else null) ?: session.name.takeIf { it.isNotBlank() },
                    studentNumber = if (sameAccount && old.session?.projectId == newProjectId) current.studentNumber else null,
                    schoolName = keepSchool,
                    devices = allDevices,
                    selectedDevices = allSelected,
                    bleSessions = allBleSessions,
                ),
            )
        }
        host.persistOnline()
        host.emitMessage("趣智校园登录成功")
    }

    fun logout() {
        authGeneration++
        qzxyPassword = null
        activePaymentRequestId = null
        runCatching { bleTransport.disconnect() }
        clearProjectScopedData()
        host.updateState { state ->
            val keptAliases = state.qzxy.deviceAliases
            val keptPinned = state.qzxy.pinnedDeviceMacs
            state.copy(
                detailStack = state.detailStack.filterNot {
                    it is DetailRoute.LifeDevice || it is DetailRoute.Washer || it is DetailRoute.HairDryer ||
                        it is DetailRoute.Bills || it is DetailRoute.BillDetail ||
                        it is DetailRoute.AddDevice || it is DetailRoute.CampusCard
                },
                qzxy = QzxyUiState(
                    deviceAliases = keptAliases,
                    pinnedDeviceMacs = keptPinned,
                ),
            )
        }
        host.cancelDeviceReminders()
        host.offlineCache.clearQzxyWallets()
        host.offlineCache.clearQzxyBills()
        CampusWidgets.refreshAll(host.appContext)
        host.persistOnline()
        host.emitMessage("已退出趣智校园登录")
    }

    private fun expireSession() {
        authGeneration++
        qzxyPassword = null
        host.updateQzxy {
            it.copy(
                session = null,
                hasStoredPassword = false,
                loading = emptySet(),
                wallet = null,
                walletUpdatedAtMs = null,
                walletFromCache = false,
                bills = emptyList(),
                billsLoaded = false,
                billsUpdatedAtMs = null,
                billsFromCache = false,
                devices = emptyList(),
                selectedDevices = emptyMap(),
                usage = emptyMap(),
                refreshingDevices = emptySet(),
                secondaryActivity = emptyMap(),
                nearbyBleLabels = emptyMap(),
                washer = WasherUiState(),
                hairdryer = HairdryerUiState(),
                campusCard = null,
                campusCardLoaded = false,
                campusCardError = null,
                recharge = QzxyRechargeUiState(),
                projects = emptyList(),
                projectsLoaded = false,
                projectError = null,
                projectWallets = emptyMap(),
                projectBills = emptyList(),
                projectBillProjectsLoaded = emptySet(),
                projectBillErrors = emptyMap(),
                bleSessions = emptyMap(),
                ble = BleUiState(),
                sessionExpired = true,
                authError = null,
            )
        }
        activePaymentRequestId = null
        runCatching { bleTransport.disconnect() }
        clearProjectScopedData()
        host.cancelDeviceReminders()
        host.offlineCache.clearQzxyWallets()
        host.offlineCache.clearQzxyBills()
        CampusWidgets.refreshAll(host.appContext)
        host.persistOnline()
    }

    // ---------------------------------------------------------------------
    // Data sync, projects, wallets & cross-project bills
    // ---------------------------------------------------------------------

    fun refresh() {
        val qzxy = host.state.qzxy
        if (!qzxy.isLoggedIn) return
        if ("sync" in qzxy.loading) return
        host.scope.launch { syncData(announceSuccess = true, silent = false) }
        if (qzxy.projects.isEmpty()) {
            loadProjects(force = true)
        } else {
            loadProjectWalletSummaries(force = true)
            loadAllProjectBills(force = true)
        }
    }

    fun loadProjects(force: Boolean = false) {
        val state = host.state.qzxy
        val session = state.session ?: return
        if ("projects" in state.loading) return
        if (!force && state.projectsLoaded && state.projects.isNotEmpty()) return
        val gen = authGeneration
        host.updateQzxy { it.copy(loading = it.loading + "projects", projectError = null) }
        host.scope.launch {
            try {
                val list = qzxyRemote.projects(session)
                if (!isCurrentSession(session, gen)) return@launch
                host.updateQzxy { old ->
                    val current = list.firstOrNull { it.projectId == old.session?.projectId }
                    val name = current?.displayName?.takeIf { it.isNotBlank() } ?: old.schoolName
                    val updatedSession = old.session?.let { s -> if (name != null) s.copy(schoolName = name) else s }
                    updatedSession?.let { projectSessions[it.projectId] = it }
                    old.copy(
                        projects = list,
                        projectsLoaded = true,
                        schoolName = name ?: old.schoolName,
                        session = updatedSession,
                        loading = old.loading - "projects",
                        projectError = null,
                    )
                }
                host.persistOnline()
                loadProjectWalletSummaries(force = true)
                loadAllProjectBills(force = true)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isCurrentSession(session, gen)) return@launch
                if (host.isSessionExpired(e)) {
                    expireSession()
                    host.emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    host.updateQzxy {
                        it.copy(
                            loading = it.loading - "projects",
                            projectError = e.userMessage("项目列表加载失败"),
                        )
                    }
                }
            }
        }
    }

    fun switchProject(project: QzxyProject): Boolean {
        val state = host.state.qzxy
        val session = state.session ?: return false
        val targetId = project.projectId.trim()
        if (targetId.isEmpty() || targetId == session.projectId) return false
        if ("switch_project" in state.loading) return false
        if (state.loading.any {
                it == "projects" || it == "sync" || it == "auth" || it == "device" || it == "campus" ||
                    it.startsWith("start_") || it.startsWith("stop_")
            } ||
            state.washer.busy != null || state.hairdryer.busy != null ||
            state.recharge.busy || state.recharge.awaitingConfirmation
        ) {
            host.emitMessage("当前有操作进行中，请稍后再为其他项目充值或切换")
            return false
        }
        if (state.usage.values.any { it is LifeUsageState.Mine } || state.bleSessions.isNotEmpty() ||
            state.washer.ownStatus?.isRunning == true || state.hairdryer.order?.isActive == true
        ) {
            host.emitMessage("当前仍有进行中的用水、洗衣或吹风订单，请先结束后再为其他项目充值或切换")
            return false
        }
        val gen = authGeneration
        rememberCurrentProjectData()
        runCatching { bleTransport.disconnect() }
        host.updateQzxy { it.copy(loading = it.loading + "switch_project", projectError = null) }
        host.scope.launch {
            var switchedSession: QzxySession? = null
            var switchedName: String? = null
            try {
                val result = qzxyRemote.switchProject(session, targetId)
                if (!isCurrentSession(session, gen)) return@launch
                val newSession = result.session
                verifyProjectSession(newSession, targetId, gen)
                val targetProjectName = result.projectName.ifBlank { project.displayName }
                activePaymentRequestId = null
                projectSessions[newSession.projectId] = newSession.copy(schoolName = targetProjectName)
                switchedSession = newSession
                switchedName = targetProjectName
                host.updateState { st ->
                    val old = st.qzxy
                    val updatedProjects = old.projects.map { p ->
                        if (p.projectId == newSession.projectId && result.projectName.isNotBlank()) {
                            p.copy(projectName = result.projectName)
                        } else {
                            p
                        }
                    }
                    st.copy(
                        qzxy = old.copy(
                            session = newSession.copy(schoolName = targetProjectName),
                            schoolName = targetProjectName,
                            accountName = newSession.name.takeIf { it.isNotBlank() } ?: old.accountName,
                            projects = updatedProjects,
                            projectsLoaded = true,
                            projectError = null,
                            loading = old.loading - "switch_project",
                            wallet = null,
                            bills = emptyList(),
                            billsLoaded = false,
                            campusCard = null,
                            campusCardLoaded = false,
                            campusCardError = null,
                            recharge = QzxyRechargeUiState(),
                        ),
                    )
                }
                host.persistOnline()
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (isCurrentSession(session, gen)) {
                    if (host.isSessionExpired(e)) {
                        expireSession()
                        host.emitMessage("趣智校园登录已失效，请重新登录")
                    } else {
                        val text = e.userMessage("切换项目失败")
                        host.updateQzxy { it.copy(projectError = text) }
                        host.emitMessage(text)
                    }
                }
            } finally {
                if (authGeneration == gen) {
                    host.updateQzxy { it.copy(loading = it.loading - "switch_project") }
                }
            }
            val target = switchedSession
            if (target != null && switchedName != null &&
                authGeneration == gen &&
                host.state.qzxy.session?.projectId == target.projectId &&
                host.state.qzxy.session?.loginCode == target.loginCode
            ) {
                syncData(announceSuccess = false, silent = true)
                loadProjectWalletSummaries()
                loadAllProjectBills()
            }
        }
        return true
    }

    fun rechargeProject(project: QzxyProject) {
        val state = host.state.qzxy
        val session = state.session
        if (session == null) {
            host.openDetail(DetailRoute.BindQzxy)
            return
        }
        val targetId = project.projectId.trim()
        if (targetId.isBlank()) return
        val current = state.recharge
        if (current.targetProjectId != null && current.targetProjectId != targetId &&
            (current.placing || current.paying || current.awaitingConfirmation)
        ) {
            host.emitMessage("当前充值订单尚未完成，请先完成或刷新确认后再为其他项目充值")
            return
        }
        val keepExisting = current.targetProjectId == targetId
        if (!keepExisting) {
            host.updateQzxy { old ->
                old.copy(
                    recharge = QzxyRechargeUiState(
                        targetProjectId = targetId,
                        targetProjectName = project.displayName,
                    ),
                )
            }
        }
        host.openDetail(DetailRoute.CampusCard)
    }

    fun loadProjectWalletSummaries(force: Boolean = false) {
        val state = host.state.qzxy
        val activeSession = state.session ?: return
        val projects = state.projects
        if (projects.isEmpty()) return
        if ("project_wallets" in state.loading) return
        if (!force && projects.all { state.projectWallets[it.projectId]?.loaded == true }) return
        host.updateQzxy { old ->
            val summaries = old.projectWallets.toMutableMap()
            projects.forEach { project ->
                val existing = summaries[project.projectId]
                summaries[project.projectId] = (existing ?: ProjectWalletSummary(project.projectId, project.displayName)).copy(
                    projectName = project.displayName,
                    loading = true,
                    error = null,
                )
            }
            old.copy(projectWallets = summaries, loading = old.loading + "project_wallets")
        }
        val gen = authGeneration
        host.scope.launch {
            val accountPhone = activeSession.telephone
            val accountUserId = activeSession.userId
            try {
                val contexts = mutableMapOf<String, QzxySession>()
                contexts[activeSession.projectId] = activeSession
                for (project in projects) {
                    if (project.projectId == activeSession.projectId) continue
                    try {
                        contexts[project.projectId] = sessionForProject(project.projectId, gen)
                    } catch (e: Throwable) {
                        if (e is CancellationException) throw e
                        if (!isSameAccountActive(accountPhone, accountUserId, gen)) return@launch
                        host.updateQzxy { old ->
                            val summary = old.projectWallets[project.projectId]
                                ?: ProjectWalletSummary(project.projectId, project.displayName)
                            old.copy(
                                projectWallets = old.projectWallets + (
                                    project.projectId to summary.copy(
                                        loading = false,
                                        loaded = true,
                                        error = e.userMessage("余额读取失败"),
                                    )
                                ),
                            )
                        }
                    }
                }
                val anyWalletUpdated = AtomicBoolean(false)
                coroutineScope {
                    projects.mapNotNull { project ->
                        val context = contexts[project.projectId] ?: return@mapNotNull null
                        async {
                            try {
                                val wallet = qzxyRemote.wallet(context)
                                if (!isSameAccountActive(accountPhone, accountUserId, gen)) return@async
                                val now = System.currentTimeMillis()
                                anyWalletUpdated.set(true)
                                host.updateQzxy { old ->
                                    val summary = ProjectWalletSummary(
                                        projectId = project.projectId,
                                        projectName = project.displayName,
                                        wallet = wallet,
                                        loading = false,
                                        loaded = true,
                                        error = null,
                                    )
                                    old.copy(
                                        projectWallets = old.projectWallets + (project.projectId to summary),
                                        wallet = if (old.session?.projectId == project.projectId) wallet else old.wallet,
                                        walletUpdatedAtMs = now,
                                        walletFromCache = false,
                                    )
                                }
                            } catch (e: Throwable) {
                                if (e is CancellationException) throw e
                                if (!isSameAccountActive(accountPhone, accountUserId, gen)) return@async
                                host.updateQzxy { old ->
                                    val summary = old.projectWallets[project.projectId]
                                        ?: ProjectWalletSummary(project.projectId, project.displayName)
                                    old.copy(
                                        projectWallets = old.projectWallets + (
                                            project.projectId to summary.copy(
                                                loading = false,
                                                loaded = true,
                                                error = e.userMessage("余额读取失败"),
                                            )
                                        ),
                                    )
                                }
                            }
                        }
                    }.awaitAll()
                }
                if (anyWalletUpdated.get() && isSameAccountActive(accountPhone, accountUserId, gen)) {
                    saveWalletsCache()
                }
            } finally {
                if (authGeneration == gen) {
                    host.updateQzxy { old ->
                        old.copy(
                            loading = old.loading - "project_wallets",
                            projectWallets = old.projectWallets.mapValues { (_, summary) ->
                                summary.copy(loading = false)
                            },
                        )
                    }
                }
            }
        }
    }

    fun loadAllProjectBills(force: Boolean = false) {
        val state = host.state.qzxy
        val activeSession = state.session ?: return
        val projects = state.projects
        if (projects.isEmpty()) return
        if ("project_bills" in state.loading) return
        val targets = if (force) projects else projects.filter { it.projectId !in state.projectBillProjectsLoaded }
        if (targets.isEmpty()) return
        host.updateQzxy {
            it.copy(
                loading = it.loading + "project_bills",
                projectBillErrors = it.projectBillErrors - targets.map { target -> target.projectId }.toSet(),
            )
        }
        val gen = authGeneration
        host.scope.launch {
            val phone = activeSession.telephone
            val userId = activeSession.userId
            try {
                val resolvedContexts = mutableListOf<Pair<QzxyProject, QzxySession>>()
                for (project in targets) {
                    val projectId = project.projectId
                    val context = try {
                        sessionForProject(projectId, gen)
                    } catch (e: Throwable) {
                        if (e is CancellationException) throw e
                        if (!isSameAccountActive(phone, userId, gen)) return@launch
                        host.updateQzxy { old ->
                            old.copy(
                                projectBillProjectsLoaded = old.projectBillProjectsLoaded + projectId,
                                projectBillErrors = old.projectBillErrors + (projectId to e.userMessage("账单读取失败")),
                            )
                        }
                        continue
                    }
                    resolvedContexts += project to context
                }
                val anyUpdated = AtomicBoolean(false)
                coroutineScope {
                    resolvedContexts.map { (project, context) ->
                        async {
                            val projectId = project.projectId
                            try {
                                val billsResult = loadRecentBills(context)
                                if (!isSameAccountActive(phone, userId, gen)) return@async
                                val now = System.currentTimeMillis()
                                anyUpdated.set(true)
                                host.updateQzxy { old ->
                                    val merged = mergeProjectBillsByMonth(
                                        existingAll = old.projectBills,
                                        projectId = projectId,
                                        projectName = project.displayName,
                                        result = billsResult,
                                    )
                                    val partialError = billsResult.partialErrorSummary()
                                    val nextErrors = if (partialError != null) {
                                        old.projectBillErrors + (projectId to partialError)
                                    } else {
                                        old.projectBillErrors - projectId
                                    }
                                    old.copy(
                                        projectBills = merged,
                                        bills = if (old.session?.projectId == projectId) {
                                            merged.filter { it.projectId == projectId }.map { it.bill }
                                        } else old.bills,
                                        billsLoaded = old.billsLoaded || old.session?.projectId == projectId,
                                        projectBillProjectsLoaded = old.projectBillProjectsLoaded + projectId,
                                        projectBillErrors = nextErrors,
                                        billsUpdatedAtMs = now,
                                        billsFromCache = false,
                                    )
                                }
                            } catch (e: Throwable) {
                                if (e is CancellationException) throw e
                                if (!isSameAccountActive(phone, userId, gen)) return@async
                                host.updateQzxy { old ->
                                    old.copy(
                                        projectBillProjectsLoaded = old.projectBillProjectsLoaded + projectId,
                                        projectBillErrors = old.projectBillErrors + (projectId to e.userMessage("账单读取失败")),
                                    )
                                }
                            }
                        }
                    }.awaitAll()
                }
                if (anyUpdated.get() && isSameAccountActive(phone, userId, gen)) {
                    saveBillsCache()
                }
            } finally {
                if (authGeneration == gen) {
                    host.updateQzxy { it.copy(loading = it.loading - "project_bills") }
                }
            }
        }
    }

    suspend fun syncData(announceSuccess: Boolean, silent: Boolean) {
        val session = host.state.qzxy.session ?: return
        if ("sync" in host.state.qzxy.loading) return
        val gen = authGeneration
        host.updateQzxy { it.copy(loading = it.loading + "sync") }
        val expiredOnce = AtomicBoolean(false)
        fun handleExpired() {
            if (isCurrentSession(session, gen) && expiredOnce.compareAndSet(false, true)) {
                expireSession()
                host.emitMessage("趣智校园登录已失效，请重新登录")
            }
        }
        try {
            val errors = coroutineScope {
                val walletJob = async {
                    try {
                        val wallet = qzxyRemote.wallet(session)
                        if (!isCurrentSession(session, gen)) return@async null
                        val now = System.currentTimeMillis()
                        host.updateQzxy { old ->
                            val summary = (old.projectWallets[session.projectId]
                                ?: ProjectWalletSummary(session.projectId, old.currentProjectName)).copy(
                                projectName = old.currentProjectName,
                                wallet = wallet,
                                loading = false,
                                loaded = true,
                                error = null,
                            )
                            old.copy(
                                wallet = wallet,
                                walletUpdatedAtMs = now,
                                walletFromCache = false,
                                projectWallets = old.projectWallets + (session.projectId to summary),
                            )
                        }
                        null
                    } catch (e: Throwable) {
                        if (e is CancellationException) throw e
                        if (!isCurrentSession(session, gen)) return@async null
                        if (host.isSessionExpired(e)) {
                            handleExpired()
                            return@async null
                        }
                        e.userMessage("余额同步失败")
                    }
                }

                val infoJob = async {
                    try {
                        val info = qzxyRemote.accountInfo(session)
                        if (!isCurrentSession(session, gen)) return@async null
                        host.updateQzxy {
                            it.copy(
                                accountName = info.name?.takeIf { name -> name.isNotBlank() } ?: it.accountName,
                                studentNumber = info.studentNumber?.takeIf { number -> number.isNotBlank() } ?: it.studentNumber,
                            )
                        }
                        null
                    } catch (e: Throwable) {
                        if (e is CancellationException) throw e
                        if (!isCurrentSession(session, gen)) return@async null
                        if (host.isSessionExpired(e)) {
                            handleExpired()
                            return@async null
                        }
                        e.userMessage("账号信息同步失败")
                    }
                }

                val schoolJob = async {
                    try {
                        val school = qzxyRemote.projectInfo(session)
                        if (!isCurrentSession(session, gen)) return@async null
                        if (!school.isNullOrBlank()) {
                            host.updateState { state ->
                                state.copy(
                                    qzxy = state.qzxy.copy(
                                        schoolName = school,
                                        session = state.qzxy.session?.copy(schoolName = school),
                                    ),
                                )
                            }
                        }
                        null
                    } catch (e: Throwable) {
                        if (e is CancellationException) throw e
                        if (!isCurrentSession(session, gen)) return@async null
                        if (host.isSessionExpired(e)) {
                            handleExpired()
                            return@async null
                        }
                        e.userMessage("学校信息同步失败")
                    }
                }

                val billsJob = async {
                    try {
                        val billsResult = loadRecentBills(session)
                        if (!isCurrentSession(session, gen)) return@async null
                        val now = System.currentTimeMillis()
                        val partialError = billsResult.partialErrorSummary()
                        host.updateQzxy { old ->
                            val projectId = session.projectId
                            val projectName = old.projects.firstOrNull { it.projectId == projectId }?.displayName
                                ?: old.schoolName?.takeIf { it.isNotBlank() }
                                ?: old.currentProjectName
                            val mergedProjectBills = mergeProjectBillsByMonth(
                                existingAll = old.projectBills,
                                projectId = projectId,
                                projectName = projectName,
                                result = billsResult,
                            )
                            val mergedCurrentBills = mergedProjectBills
                                .filter { it.projectId == projectId }
                                .map { it.bill }
                            val nextErrors = if (partialError != null) {
                                old.projectBillErrors + (projectId to partialError)
                            } else {
                                old.projectBillErrors - projectId
                            }
                            old.copy(
                                bills = mergedCurrentBills,
                                billsLoaded = true,
                                billsUpdatedAtMs = now,
                                billsFromCache = false,
                                projectBills = mergedProjectBills,
                                projectBillProjectsLoaded = old.projectBillProjectsLoaded + projectId,
                                projectBillErrors = nextErrors,
                            )
                        }
                        partialError
                    } catch (e: Throwable) {
                        if (e is CancellationException) throw e
                        if (!isCurrentSession(session, gen)) return@async null
                        if (host.isSessionExpired(e)) {
                            handleExpired()
                            return@async null
                        }
                        e.userMessage("账单同步失败")
                    }
                }

                val campusJob = async {
                    try {
                        val card = qzxyRemote.campusCardInfo(session)
                        if (!isCurrentSession(session, gen)) return@async null
                        host.updateQzxy {
                            it.copy(
                                campusCard = card,
                                campusCardLoaded = true,
                                campusCardError = null,
                            )
                        }
                        null
                    } catch (e: Throwable) {
                        if (e is CancellationException) throw e
                        if (!isCurrentSession(session, gen)) return@async null
                        if (host.isSessionExpired(e)) {
                            handleExpired()
                            return@async null
                        }
                        host.updateQzxy {
                            it.copy(
                                campusCardLoaded = true,
                                campusCardError = e.userMessage("一卡通余额同步失败"),
                            )
                        }
                        null
                    }
                }

                listOf(walletJob, infoJob, schoolJob, billsJob, campusJob).awaitAll().filterNotNull()
            }

            if (expiredOnce.get() || !isCurrentSession(session, gen)) return
            if (!host.state.qzxy.walletFromCache) saveWalletsCache()
            if (!host.state.qzxy.billsFromCache) saveBillsCache()
            host.persistOnline()
            val firstError = errors.firstOrNull()
            if (announceSuccess && !silent) {
                host.emitMessage(if (firstError == null) "已同步趣智校园数据" else "部分数据同步失败：$firstError")
            }
        } finally {
            if (authGeneration == gen) {
                host.updateQzxy { it.copy(loading = it.loading - "sync") }
            }
        }
    }

    private data class RecentBillsResult(
        val billsByMonth: Map<String, List<QzxyBill>>,
        val failedMonths: List<String>,
        val firstErrorMessage: String?,
    ) {
        fun partialErrorSummary(): String? {
            if (failedMonths.isEmpty()) return null
            val monthsText = failedMonths.joinToString("、")
            return "${monthsText} 账单同步失败（已保留旧记录）"
        }
    }

    private fun mergeProjectBillsByMonth(
        existingAll: List<QzxyProjectBill>,
        projectId: String,
        projectName: String,
        result: RecentBillsResult,
    ): List<QzxyProjectBill> {
        val others = existingAll.filterNot { it.projectId == projectId }
        val existingThisProject = existingAll.filter { it.projectId == projectId }
        val succeededMonths = result.billsByMonth.keys
        val preserved = existingThisProject.filter { entry ->
            val monthPrefix = entry.bill.consumeDate.trim().take(7)
            monthPrefix !in succeededMonths
        }
        val fresh = result.billsByMonth.values.flatten().map { QzxyProjectBill(projectId, projectName, it) }
        val dedupedThisProject = (fresh + preserved)
            .distinctBy { entry ->
                entry.bill.orderId.takeIf { it.isNotBlank() }
                    ?: "${entry.bill.orderNo}|${entry.bill.consumeDate}|${entry.bill.amountYuan}"
            }
        return (others + dedupedThisProject).sortedByDescending { it.bill.consumeDate }
    }

    private suspend fun loadRecentBills(session: QzxySession): RecentBillsResult {
        val months = recentBillMonths()
        val results = coroutineScope {
            months.map { month ->
                async {
                    month to try {
                        Result.success(qzxyRemote.bills(session, month))
                    } catch (e: Throwable) {
                        if (e is CancellationException) throw e
                        Result.failure(e)
                    }
                }
            }.awaitAll()
        }
        val byMonth = LinkedHashMap<String, List<QzxyBill>>()
        val failedMonths = mutableListOf<String>()
        var lastError: Throwable? = null
        results.forEach { (month, result) ->
            result.onSuccess { list ->
                byMonth[month] = list
            }.onFailure { error ->
                if (host.isSessionExpired(error)) throw error
                failedMonths += month
                lastError = error
            }
        }
        if (byMonth.isEmpty() && lastError != null) throw lastError!!
        return RecentBillsResult(
            billsByMonth = byMonth,
            failedMonths = failedMonths,
            firstErrorMessage = lastError?.userMessage("部分月份账单同步失败"),
        )
    }

    // ---------------------------------------------------------------------
    // Devices
    // ---------------------------------------------------------------------

    private fun looksLikeDeviceNotFound(error: Throwable): Boolean {
        if (error !is OnlineException) return false
        if (error.code == 4004) return true
        val text = error.message.orEmpty()
        return listOf("未找到", "不存在", "没有找到", "设备码").any { text.contains(it) }
    }

    private suspend fun lookupDeviceByMac(session: QzxySession, mac: String): QzxyDeviceInfo {
        var lastError: Throwable? = null
        for (variant in MacFormat.lookupVariants(mac)) {
            try {
                val candidate = qzxyRemote.deviceInfo(session, variant)
                if (candidate.snCode.isBlank()) {
                    throw OnlineException("该设备未返回有效序列号，无法绑定")
                }
                return candidate
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (host.isSessionExpired(e)) throw e
                lastError = e
                if (!looksLikeDeviceNotFound(e)) throw e
            }
        }
        throw lastError ?: OnlineException("未找到该设备")
    }

    fun clearNearbyBleHints() {
        if (host.state.qzxy.nearbyBleLabels.isNotEmpty()) {
            host.updateQzxy { it.copy(nearbyBleLabels = emptyMap()) }
        }
    }

    /**
     * Resolves a scanned MAC to its server-side device name (usually containing building/floor/
     * room) without binding it or switching projects. Network access stays in the normal
     * ViewModel/controller flow so failures and logout races are handled consistently.
     */
    fun resolveNearbyBleDeviceLabel(macAddress: String) {
        val normalized = MacFormat.normalize(macAddress) ?: return
        val current = host.state.qzxy
        val session = current.session ?: return
        if (current.nearbyBleLabels.containsKey(normalized) || !nearbyBleLookupInFlight.add(normalized)) return
        val gen = authGeneration
        val loginCode = session.loginCode
        host.scope.launch {
            try {
                val device = lookupDeviceByMac(session, normalized)
                if (!isCurrentSession(session, gen)) return@launch
                val label = device.displayName.trim()
                if (label.isNotBlank()) {
                    host.updateQzxy { state ->
                        if (state.session?.loginCode != loginCode || authGeneration != gen) state
                        else state.copy(nearbyBleLabels = state.nearbyBleLabels + (normalized to label))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (isCurrentSession(session, gen) && host.isSessionExpired(e)) {
                    expireSession()
                    host.emitMessage("趣智校园登录已失效，请重新登录")
                }
            } finally {
                nearbyBleLookupInFlight.remove(normalized)
            }
        }
    }

    fun submitDeviceCode(raw: String, fromBle: Boolean = false) {
        val mac = parseQzxyDeviceCode(raw)
        if (mac == null) {
            host.updateQzxy { it.copy(deviceError = "无法识别设备码，请扫描趣智校园设备二维码或输入 12 位设备 MAC") }
            return
        }
        val activeSession = host.state.qzxy.session
        if (activeSession == null) {
            host.updateQzxy { it.copy(deviceError = "请先登录趣智校园") }
            return
        }
        if ("device" in host.state.qzxy.loading) return
        val gen = authGeneration
        host.updateQzxy { it.copy(loading = it.loading + "device", deviceError = null) }
        host.scope.launch {
            try {
                if (!isAccountSession(activeSession, gen)) return@launch
                val rawDevice = lookupDeviceByMac(activeSession, mac)
                val device = if (rawDevice.category == LifeCategory.SHOWER && fromBle) {
                    rawDevice.copy(blePreference = true)
                } else {
                    rawDevice
                }
                val category = device.category
                    ?: throw OnlineException("暂不支持该类型设备，目前仅支持联网热水器、直饮水机、洗衣机与联网吹风机")
                if (category == LifeCategory.HAIR_DRYER && device.isBle == true) {
                    throw OnlineException("蓝牙直连吹风机暂未验证，请使用官方 App 或联网吹风机设备")
                }
                val currentQzxy = host.state.qzxy
                val projects = currentQzxy.projects
                val explicitProjectId = device.projectId?.takeIf { it.isNotBlank() && it != "0" }
                if (explicitProjectId != null && projects.none { it.projectId == explicitProjectId }) {
                    throw OnlineException("该设备属于其他校园项目或当前账号未开通该项目，无法绑定")
                }
                val preferredTarget = explicitProjectId?.let { id -> projects.firstOrNull { it.projectId == id } }
                    ?: preferredProjectForCategory(category, projects)
                val targetProjectId = explicitProjectId
                    ?: preferredTarget?.projectId?.takeIf { it.isNotBlank() }
                    ?: activeSession.projectId
                val targetProjectName = projects.firstOrNull { it.projectId == targetProjectId }?.displayName
                    ?.takeIf { it.isNotBlank() }
                    ?: targetProjectId
                val boundDevice = device.copy(projectId = targetProjectId)

                val existingSelected = currentQzxy.selectedDevice(category)
                val switchingToOther = existingSelected != null &&
                    existingSelected.macAddress != boundDevice.macAddress &&
                    existingSelected.snCode != boundDevice.snCode
                if (switchingToOther && isCategoryBusyOrActive(currentQzxy, category)) {
                    throw OnlineException("当前${category.label}设备有进行中的订单或操作，请先结束再扫码切换")
                }
                // Obtain/caches the owning project's session without changing the active wallet project.
                sessionForProject(targetProjectId, gen)
                if (!isAccountSession(activeSession, gen)) return@launch
                val targetDetail = when (category) {
                    LifeCategory.WASHER -> DetailRoute.Washer
                    LifeCategory.HAIR_DRYER -> DetailRoute.HairDryer
                    else -> DetailRoute.LifeDevice(category)
                }
                val latestBeforeUpdate = host.state.qzxy
                val sameSelectedDevice = latestBeforeUpdate.selectedDevice(category)?.let {
                    it.macAddress == boundDevice.macAddress || it.snCode == boundDevice.snCode
                } == true
                if (!sameSelectedDevice) {
                    runCatching { bleTransport.disconnect() }
                }
                host.updateState { state ->
                    val old = state.qzxy
                    val devices = old.devices.filterNot {
                        it.macAddress == boundDevice.macAddress || it.snCode == boundDevice.snCode
                    } + boundDevice
                    state.copy(
                        detailStack = host.pushDetail(
                            state.detailStack.dropLastWhile { it == DetailRoute.AddDevice },
                            targetDetail,
                        ),
                        qzxy = old.copy(
                            loading = old.loading - "device",
                            deviceError = null,
                            devices = devices,
                            selectedDevices = old.selectedDevices + (category to boundDevice.macAddress),
                            usage = if (sameSelectedDevice) old.usage else old.usage - category,
                            washer = if (category == LifeCategory.WASHER && !sameSelectedDevice) WasherUiState() else old.washer,
                            hairdryer = if (category == LifeCategory.HAIR_DRYER && !sameSelectedDevice) HairdryerUiState() else old.hairdryer,
                            ble = if (sameSelectedDevice) old.ble else old.ble.copy(connecting = false, connected = false, error = null),
                        ),
                    )
                }
                syncProjectMapsFromState()
                host.persistOnline()
                host.emitMessage(
                    buildString {
                        append("已绑定${category.label}设备：${boundDevice.displayName}")
                        if (boundDevice.shouldUseBluetooth) append("（蓝牙直连）")
                        if (targetProjectId != activeSession.projectId) append("（归属项目：$targetProjectName）")
                    },
                )
                loadProjectWalletSummaries()
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isAccountSession(activeSession, gen)) return@launch
                if (host.isSessionExpired(e)) {
                    expireSession()
                    host.updateQzxy { it.copy(deviceError = "登录已失效，请重新登录趣智校园", loading = it.loading - "device") }
                } else {
                    host.updateQzxy { it.copy(loading = it.loading - "device", deviceError = e.userMessage("设备查询失败")) }
                }
            }
        }
    }

    private fun preferredProjectForCategory(
        category: LifeCategory,
        projects: List<QzxyProject>,
    ): QzxyProject? {
        if (projects.size <= 1) return projects.firstOrNull()
        val keywords = when (category) {
            LifeCategory.WASHER -> listOf("洗衣", "洗烘")
            LifeCategory.HAIR_DRYER -> listOf("吹风", "洗衣")
            LifeCategory.DRINKING -> listOf("饮水", "直饮", "开水", "洗衣")
            LifeCategory.SHOWER -> listOf("洗浴", "洗澡", "热水", "淋浴")
        }
        return projects.firstOrNull { project ->
            val text = project.displayName + " " + project.description
            keywords.any { text.contains(it) }
        }
    }

    fun selectDevice(category: LifeCategory, macAddress: String) {
        val current = host.state.qzxy
        val currentSelected = current.selectedDevice(category)
        if (currentSelected?.macAddress == macAddress) return
        if (isCategoryBusyOrActive(current, category)) {
            host.emitMessage("当前设备有进行中的订单或操作，请先结束再切换设备")
            return
        }
        runCatching { bleTransport.disconnect() }
        host.updateState { state ->
            val old = state.qzxy
            state.copy(
                qzxy = old.copy(
                    selectedDevices = old.selectedDevices + (category to macAddress),
                    usage = if (category == LifeCategory.WASHER) old.usage else old.usage - category,
                    washer = if (category == LifeCategory.WASHER) WasherUiState() else old.washer,
                    hairdryer = if (category == LifeCategory.HAIR_DRYER) HairdryerUiState() else old.hairdryer,
                    ble = old.ble.copy(connecting = false, connected = false, error = null),
                ),
            )
        }
        host.persistOnline()
    }

    fun unbindDevice(device: QzxyDeviceInfo) {
        val category = device.category
        val current = host.state.qzxy
        val wasSelected = category != null && current.selectedDevice(category)?.let {
            it.macAddress == device.macAddress || it.snCode == device.snCode
        } == true
        if (category == LifeCategory.HAIR_DRYER && wasSelected && isCategoryBusyOrActive(current, category)) {
            host.emitMessage("吹风机正在使用中，请先结束吹风再解绑")
            return
        }
        if (category == LifeCategory.WASHER && wasSelected && isCategoryBusyOrActive(current, category)) {
            host.emitMessage("洗衣机正在运行中，请等待洗衣结束后再解绑")
            return
        }
        if (category == LifeCategory.DRINKING && wasSelected && isCategoryBusyOrActive(current, category)) {
            host.emitMessage("直饮水机正在使用中，请先结束接水再解绑")
            return
        }
        if (category == LifeCategory.SHOWER) {
            val inUse = current.bleSessions.containsKey(device.snCode) ||
                (wasSelected && isCategoryBusyOrActive(current, category))
            if (inUse) {
                host.emitMessage("设备正在使用中，请先结束用水再解绑")
                return
            }
            if (wasSelected) runCatching { bleTransport.disconnect() }
        }
        host.updateState { state ->
            val old = state.qzxy
            val remaining = old.devices.filterNot { it.macAddress == device.macAddress }
            val selected = old.selectedDevices.toMutableMap()
            if (selected[category] == device.macAddress) selected.remove(category)
            state.copy(
                qzxy = old.copy(
                    devices = remaining,
                    secondaryActivity = old.secondaryActivity - device.statusKey,
                    selectedDevices = selected,
                    usage = if (wasSelected && category != null) old.usage - category else old.usage,
                    washer = if (wasSelected && category == LifeCategory.WASHER) WasherUiState() else old.washer,
                    hairdryer = if (wasSelected && category == LifeCategory.HAIR_DRYER) HairdryerUiState() else old.hairdryer,
                    bleSessions = old.bleSessions - device.snCode,
                    ble = if (wasSelected && category == LifeCategory.SHOWER) {
                        old.ble.copy(connecting = false, connected = false, error = null)
                    } else {
                        old.ble
                    },
                ),
            )
        }
        host.syncDeviceReminders()
        host.persistOnline()
        host.emitMessage("已解绑设备：${host.state.qzxy.deviceLabel(device)}")
    }

    // ---------------------------------------------------------------------
    // Showers & drinking water
    // ---------------------------------------------------------------------

    private fun updateUsage(category: LifeCategory, deviceMac: String, usage: LifeUsageState) {
        host.updateQzxy { old ->
            if (old.selectedDevice(category)?.macAddress != deviceMac) old else old.copy(usage = old.usage + (category to usage))
        }
        if (category == LifeCategory.SHOWER || category == LifeCategory.DRINKING) host.syncDeviceReminders()
    }

    private fun refreshAfterWaterSettlement(session: QzxySession) {
        val state = host.state.qzxy
        when {
            session.projectId == state.session?.projectId ->
                host.scope.launch { syncData(announceSuccess = false, silent = true) }
            state.projects.none { it.projectId == session.projectId } -> loadProjects(force = true)
            else -> {
                loadProjectWalletSummaries(force = true)
                loadAllProjectBills(force = true)
            }
        }
    }

    private fun notifyWaterFinished(
        category: LifeCategory,
        device: QzxyDeviceInfo,
        amountYuan: Double,
        orderNo: String,
    ) {
        runCatching {
            ReminderNotifications.showWaterFinished(
                context = host.appContext,
                category = category,
                deviceLabel = host.state.qzxy.deviceLabel(device),
                amountYuan = amountYuan,
                orderNo = orderNo,
            )
        }
    }

    /**
     * When closure is confirmed but the vendor has not produced the consumption record yet,
     * keep polling quietly for a short window so the finished notification still carries the
     * actual amount rather than a misleading ¥0.00.
     */
    private fun awaitWaterSettlementAmount(
        category: LifeCategory,
        device: QzxyDeviceInfo,
        session: QzxySession,
        orderNo: String,
        generation: Long,
    ) {
        if (orderNo.isBlank()) return
        host.scope.launch {
            val amount = try {
                QzxySettlement.awaitConfirmedAmount(
                    remote = qzxyRemote,
                    session = session,
                    snCode = device.snCode,
                    orderNo = orderNo,
                    attempts = 20,
                    delayMs = 2_500L,
                    isStillCurrent = { isCurrentSession(session, generation) },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (host.isSessionExpired(e)) return@launch
                null
            }
            if (amount != null && isCurrentSession(session, generation)) {
                notifyWaterFinished(category, device, amount, orderNo)
            }
        }
    }

    fun refreshLifeUsage(category: LifeCategory, announce: Boolean = false) {
        if (category == LifeCategory.WASHER) {
            refreshWasher(announce)
            return
        }
        if (category == LifeCategory.HAIR_DRYER) {
            refreshHairdryer(announce)
            return
        }
        val state = host.state
        val accountSession = state.qzxy.session ?: return
        val device = state.qzxy.selectedDevice(category) ?: return
        if (category == LifeCategory.SHOWER && device.shouldUseBluetooth) {
            refreshBleShowerUsage(device, accountSession, announce)
            return
        }
        val key = "usage_${category.name}"
        if (state.qzxy.loading.any { it == key || it == "start_${category.name}" || it == "stop_${category.name}" }) return
        val gen = authGeneration
        val version = usageVersion[category]
        fun stillSelected() = version == usageVersion[category] &&
            host.state.qzxy.selectedDevice(category)?.statusKey == device.statusKey
        host.updateQzxy { it.copy(loading = it.loading + key) }
        host.scope.launch {
            try {
                val session = sessionForProject(deviceProjectId(device), gen)
                val using = QzxyController.refreshWater(qzxyRemote, session, device.snCode) {
                    isCurrentSession(session, gen) && stillSelected()
                }
                if (!isCurrentSession(session, gen)) return@launch
                if (!stillSelected()) return@launch
                val previous = host.state.qzxy.usage[category]
                val next = usageFromOrder(using, previous, device.snCode)
                updateUsage(category, device.macAddress, next)
                if (announce) host.emitMessage("设备状态已更新")
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isCurrentSession(accountSession, gen) || !stillSelected()) return@launch
                if (host.isSessionExpired(e)) {
                    expireSession()
                    host.emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    markStatusUnavailable(device)
                    if (announce) host.emitMessage(e.userMessage("状态查询失败"))
                }
            } finally {
                if (authGeneration == gen) {
                    host.updateQzxy { it.copy(loading = it.loading - key) }
                }
            }
        }
    }

    /** Only the selected device can change the order and reminders for its category. */
    fun refreshBoundDeviceStatuses(washersOnly: Boolean = false) {
        val state = host.state.qzxy
        val account = state.session ?: return
        val gen = authGeneration
        for (device in state.devices) {
            val category = device.category ?: continue
            if (washersOnly && category != LifeCategory.WASHER) continue
            if (device.shouldUseBluetooth || category == LifeCategory.HAIR_DRYER && device.isBle == true) continue
            val key = device.statusKey
            if (key in host.state.qzxy.refreshingDevices) continue
            host.updateQzxy { it.copy(refreshingDevices = it.refreshingDevices + key) }
            host.scope.launch {
                try {
                    val session = sessionForProject(deviceProjectId(device), gen)
                    val info = if (washersOnly && device.isOnline) null else try {
                        qzxyRemote.deviceInfo(session, device.macAddress)
                    } catch (e: Exception) {
                        if (e is CancellationException || host.isSessionExpired(e)) throw e
                        null // The order endpoint may still be available.
                    }
                    if (!isCurrentSession(session, gen)) return@launch
                    val returnedProject = info?.projectId?.takeUnless { it.isBlank() || it == "0" }
                    if ((info != null && info.snCode != device.snCode) ||
                        (returnedProject != null && returnedProject != session.projectId)
                    ) throw OnlineException("设备信息与绑定记录不一致")
                    val current = host.state.qzxy.devices.firstOrNull { it.statusKey == key } ?: return@launch
                    if (current.shouldUseBluetooth) return@launch
                    if (info != null) {
                        host.updateQzxy { old ->
                            old.copy(devices = old.devices.map {
                                if (it.statusKey == key) it.copy(onlineStatusId = info.onlineStatusId) else it
                            })
                        }
                        if (!info.isOnline) return@launch
                    }
                    if (host.state.qzxy.selectedDevice(category)?.statusKey == key) {
                        refreshLifeUsage(category)
                    } else {
                        val activity = readSecondaryActivity(session, device, category, gen)
                        if (isCurrentSession(session, gen)) updateSecondary(device, activity)
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    if (!isCurrentSession(account, gen)) return@launch
                    if (host.isSessionExpired(e)) expireSession() else markStatusUnavailable(device, e)
                } finally {
                    if (gen == authGeneration) host.updateQzxy { it.copy(refreshingDevices = it.refreshingDevices - key) }
                }
            }
        }
    }

    private fun markStatusUnavailable(device: QzxyDeviceInfo, failure: Throwable? = null) {
        val category = device.category ?: return
        if (host.state.qzxy.selectedDevice(category)?.statusKey != device.statusKey) {
            updateSecondary(device, DeviceActivity.PENDING)
            return
        }
        // A failed read cannot finish an existing order or move its deadline.
        host.updateQzxy { old ->
            when (category) {
                LifeCategory.WASHER -> {
                    val message = when {
                        failure is OnlineException && failure.message == "设备订单状态不明确，请稍后刷新" ->
                            "最近的订单没有标明是否已结束，暂时无法启动。稍后会自动刷新。"
                        failure is OnlineException && failure.code != null ->
                            "洗衣机查询未成功（错误码 ${failure.code}），请稍后重试。"
                        else -> "确认洗衣机空闲后才能启动。稍后会自动刷新，也可以手动刷新。"
                    }
                    val washer = old.washer
                    val keepTimer = washer.ownStatus?.isRunning == true
                    old.copy(washer = washer.copy(
                        ownStatus = washer.ownStatus.takeIf { keepTimer },
                        lastOrder = null,
                        refreshedAtMs = washer.refreshedAtMs.takeIf { keepTimer },
                        refreshFailure = message,
                    ))
                }
                LifeCategory.HAIR_DRYER -> if (old.hairdryer.order?.isActive == true) old else {
                    old.copy(hairdryer = old.hairdryer.copy(
                        occupiedMessage = null, occupiedUntilMs = null, refreshedAtMs = null, ownershipUncertain = false,
                    ))
                }
                else -> if (old.usage[category] is LifeUsageState.Mine) old else {
                    old.copy(usage = old.usage + (category to LifeUsageState.Unknown))
                }
            }
        }
    }

    private fun updateSecondary(device: QzxyDeviceInfo, activity: DeviceActivity) {
        val key = device.statusKey
        val category = device.category ?: return
        host.updateQzxy { old ->
            if (old.selectedDevice(category)?.statusKey == key || old.devices.none { it.statusKey == key }) old
            else old.copy(secondaryActivity = old.secondaryActivity + (key to activity))
        }
    }

    private suspend fun readSecondaryActivity(
        session: QzxySession,
        device: QzxyDeviceInfo,
        category: LifeCategory,
        generation: Long,
    ): DeviceActivity {
        fun stillBound() = isCurrentSession(session, generation) &&
            host.state.qzxy.selectedDevice(category)?.statusKey != device.statusKey &&
            host.state.qzxy.devices.any { it.statusKey == device.statusKey }
        return when (category) {
            LifeCategory.WASHER -> with(readWasher(session, device, generation, selected = false)) {
                when {
                    ownRunning -> DeviceActivity.RUNNING
                    othersRunning -> DeviceActivity.OCCUPIED
                    else -> DeviceActivity.IDLE
                }
            }
            LifeCategory.HAIR_DRYER -> with(QzxyController.refreshHairdryer(
                qzxyRemote, session, device, includeTiming = false, stillCurrent = ::stillBound,
            )) {
                when {
                    order?.isActive == true -> DeviceActivity.MINE
                    occupiedByOthers -> DeviceActivity.OCCUPIED
                    ownershipUncertain -> DeviceActivity.PENDING
                    else -> DeviceActivity.IDLE
                }
            }
            else -> when (usageFromOrder(QzxyController.refreshWater(qzxyRemote, session, device.snCode, ::stillBound), null, device.snCode)) {
                LifeUsageState.Idle -> DeviceActivity.IDLE
                is LifeUsageState.Occupied -> DeviceActivity.OCCUPIED
                is LifeUsageState.Mine -> DeviceActivity.MINE
                LifeUsageState.Unknown -> DeviceActivity.PENDING
            }
        }
    }

    private fun usageFromOrder(using: QzxyUsingOrder?, previous: LifeUsageState?, expectedSn: String): LifeUsageState {
        if (using == null) return LifeUsageState.Idle
        if (!using.snCode.isNullOrBlank() && using.snCode != expectedSn) throw OnlineException("订单设备不匹配，请刷新状态")
        if (!using.orderNo.isNullOrBlank() && using.isOwner == true) {
            val prev = previous as? LifeUsageState.Mine
            val sameOrder = prev?.order?.orderNo == using.orderNo
            return LifeUsageState.Mine(
                order = using,
                startedAtMs = if (sameOrder) prev.startedAtMs else null,
                preDeductMoneyRaw = using.preDeductMoneyRaw ?: if (sameOrder) prev.preDeductMoneyRaw else null,
                autoDisConSeconds = if (sameOrder) prev.autoDisConSeconds else null,
            )
        }
        return LifeUsageState.Occupied(
            message = if (using.isOwner == false) "设备正在被他人使用" else "设备使用中，订单归属待确认",
            order = using,
        )
    }

    fun setShowerChannel(device: QzxyDeviceInfo, useBluetooth: Boolean) {
        val category = LifeCategory.SHOWER
        if (device.category != category) return
        val current = host.state.qzxy
        if (current.usage[category] is LifeUsageState.Mine || current.bleSessions.containsKey(device.snCode)) {
            host.emitMessage("请先结束当前用水再切换控制方式")
            return
        }
        if (current.loading.any { it == "start_SHOWER" || it == "stop_SHOWER" || it == "usage_SHOWER" }) {
            host.emitMessage("正在查询设备状态，请稍后再切换")
            return
        }
        val updated = device.copy(blePreference = useBluetooth)
        runCatching { bleTransport.disconnect() }
        host.updateQzxy { old ->
            old.copy(
                devices = old.devices.map { if (it.snCode == updated.snCode) updated else it },
                usage = old.usage - category,
                ble = old.ble.copy(connecting = false, connected = false, error = null),
            )
        }
        host.persistOnline()
        refreshLifeUsage(category)
    }

    private fun bleMineUsage(device: QzxyDeviceInfo, stored: BleStoredSession): LifeUsageState.Mine =
        LifeUsageState.Mine(
            order = QzxyUsingOrder(
                orderNo = stored.orderNo.takeIf { it.isNotBlank() },
                state = 1,
                snCode = device.snCode,
                isOwner = true,
            ),
            startedAtMs = stored.startedAtMs.takeIf { it > 0 } ?: System.currentTimeMillis(),
            autoDisConSeconds = null,
        )

    private fun refreshBleShowerUsage(device: QzxyDeviceInfo, accountSession: QzxySession, announce: Boolean) {
        val category = LifeCategory.SHOWER
        val key = "usage_SHOWER"
        if (key in host.state.qzxy.loading) return
        val gen = authGeneration
        host.updateQzxy {
            it.copy(
                loading = it.loading + key,
                ble = it.ble.copy(connecting = true, error = null),
            )
        }
        host.scope.launch {
            var fallbackCloud = false
            try {
                val session = sessionForProject(deviceProjectId(device), gen)
                val stored = host.state.qzxy.bleSessions[device.snCode]
                when (val outcome = BleShowerController.refresh(bleTransport, qzxyRemote, device, session, stored)) {
                    BleRefreshOutcome.Idle -> {
                        if (!isCurrentSession(session, gen) || host.state.qzxy.selectedDevice(category)?.snCode != device.snCode) return@launch
                        if (stored != null) {
                            clearBleSession(device.snCode)
                        }
                        updateUsage(category, device.macAddress, LifeUsageState.Idle)
                        host.updateQzxy { it.copy(ble = it.ble.copy(connected = bleTransport.isReady, error = null)) }
                        if (announce) host.emitMessage("蓝牙设备空闲，可开始用水")
                    }
                    is BleRefreshOutcome.InUse -> {
                        if (!isCurrentSession(session, gen) || host.state.qzxy.selectedDevice(category)?.snCode != device.snCode) return@launch
                        val active = outcome.session
                        host.updateQzxy {
                            it.copy(
                                bleSessions = it.bleSessions + (device.snCode to active),
                                ble = it.ble.copy(connected = bleTransport.isReady, error = null),
                            )
                        }
                        host.persistOnline()
                        updateUsage(category, device.macAddress, bleMineUsage(device, active))
                        if (announce) host.emitMessage("已恢复进行中的蓝牙用水")
                    }
                    BleRefreshOutcome.OccupiedByOthers -> {
                        if (!isCurrentSession(session, gen)) return@launch
                        updateUsage(category, device.macAddress, LifeUsageState.Occupied("设备正在被他人使用（蓝牙直连）"))
                        host.updateQzxy { it.copy(ble = it.ble.copy(connected = false, error = null)) }
                        if (announce) host.emitMessage("设备正在被他人使用")
                    }
                    is BleRefreshOutcome.SettledPending -> {
                        if (!isCurrentSession(session, gen)) return@launch
                        if (host.state.qzxy.bleSessions.containsKey(device.snCode)) {
                            clearBleSession(device.snCode)
                        }
                        updateUsage(category, device.macAddress, LifeUsageState.Idle)
                        host.updateQzxy { it.copy(ble = it.ble.copy(connected = false, error = null)) }
                        host.emitMessage(outcome.message)
                        refreshAfterWaterSettlement(session)
                    }
                    is BleRefreshOutcome.NotBleDevice -> {
                        if (!isCurrentSession(session, gen)) return@launch
                        val updated = device.copy(blePreference = false)
                        host.updateQzxy { old ->
                            old.copy(
                                devices = old.devices.map { if (it.snCode == updated.snCode) updated else it },
                                usage = old.usage - category,
                                ble = old.ble.copy(connected = false, error = null),
                            )
                        }
                        host.persistOnline()
                        host.emitMessage("${outcome.message}，已切换为云端控制")
                        fallbackCloud = true
                    }
                    is BleRefreshOutcome.Failed -> {
                        if (!isCurrentSession(session, gen)) return@launch
                        if (host.state.qzxy.usage[category] !is LifeUsageState.Mine) {
                            updateUsage(category, device.macAddress, LifeUsageState.Unknown)
                        }
                        host.updateQzxy { it.copy(ble = it.ble.copy(connected = false, error = outcome.message)) }
                        if (announce) host.emitMessage(outcome.message)
                    }
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isCurrentSession(accountSession, gen)) return@launch
                if (host.isSessionExpired(e)) {
                    expireSession()
                    host.emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    if (host.state.qzxy.usage[category] !is LifeUsageState.Mine) {
                        updateUsage(category, device.macAddress, LifeUsageState.Unknown)
                    }
                    val text = e.userMessage("蓝牙设备状态查询失败")
                    host.updateQzxy { it.copy(ble = it.ble.copy(connected = false, error = text)) }
                    if (announce) host.emitMessage(text)
                }
            } finally {
                if (authGeneration == gen) {
                    host.updateQzxy {
                        it.copy(
                            loading = it.loading - key,
                            ble = it.ble.copy(connecting = false, connected = bleTransport.isReady),
                        )
                    }
                }
            }
            if (fallbackCloud && isCurrentSession(accountSession, gen) &&
                host.state.qzxy.selectedDevice(category)?.snCode == device.snCode
            ) {
                refreshLifeUsage(category, announce)
            }
        }
    }

    private fun applyBleOpened(
        device: QzxyDeviceInfo,
        session: QzxySession,
        generation: Long,
        stored: BleStoredSession,
        resumed: Boolean,
    ) {
        if (!isCurrentSession(session, generation)) return
        if (host.state.qzxy.selectedDevice(LifeCategory.SHOWER)?.snCode != device.snCode) return
        host.updateQzxy {
            it.copy(
                bleSessions = it.bleSessions + (device.snCode to stored),
                ble = it.ble.copy(connected = bleTransport.isReady, error = null),
            )
        }
        host.persistOnline()
        updateUsage(LifeCategory.SHOWER, device.macAddress, bleMineUsage(device, stored))
        host.emitMessage(if (resumed) "已恢复进行中的蓝牙用水订单" else "蓝牙设备已开启，按实际用量计费")
    }

    private fun startBleShower(device: QzxyDeviceInfo, accountSession: QzxySession) {
        val category = LifeCategory.SHOWER
        if (host.state.qzxy.loading.any { it.startsWith("start_") || it.startsWith("stop_") } ||
            "usage_SHOWER" in host.state.qzxy.loading
        ) return
        val key = "start_SHOWER"
        val gen = authGeneration
        host.updateQzxy { it.copy(loading = it.loading + key, ble = it.ble.copy(error = null)) }
        host.scope.launch {
            var fallbackCloud = false
            try {
                val session = sessionForProject(deviceProjectId(device), gen)
                val stored = host.state.qzxy.bleSessions[device.snCode]
                when (val outcome = BleShowerController.openValve(bleTransport, qzxyRemote, device, session, stored)) {
                    is BleOpenOutcome.Opened -> applyBleOpened(device, session, gen, outcome.session, resumed = false)
                    is BleOpenOutcome.Resumed -> applyBleOpened(device, session, gen, outcome.session, resumed = true)
                    is BleOpenOutcome.Recovered -> {
                        if (!isCurrentSession(session, gen)) return@launch
                        if (host.state.qzxy.bleSessions.containsKey(device.snCode)) {
                            clearBleSession(device.snCode)
                        }
                        updateUsage(category, device.macAddress, LifeUsageState.Idle)
                        host.updateQzxy { it.copy(ble = it.ble.copy(connected = false, error = null)) }
                        host.emitMessage(outcome.message)
                        refreshAfterWaterSettlement(session)
                    }
                    is BleOpenOutcome.Unconfirmed -> {
                        if (isCurrentSession(session, gen)) {
                            host.updateQzxy {
                                it.copy(
                                    bleSessions = it.bleSessions + (device.snCode to outcome.session),
                                    ble = it.ble.copy(connected = false, error = outcome.message),
                                )
                            }
                            host.persistOnline()
                            host.emitMessage(outcome.message)
                        }
                    }
                    is BleOpenOutcome.Failed -> {
                        if (!isCurrentSession(session, gen)) return@launch
                        host.updateQzxy { it.copy(ble = it.ble.copy(connected = false, error = outcome.message)) }
                        host.emitMessage(outcome.message)
                    }
                    is BleOpenOutcome.NotBleDevice -> {
                        if (!isCurrentSession(session, gen)) return@launch
                        val updated = device.copy(blePreference = false)
                        host.updateQzxy { old ->
                            old.copy(
                                devices = old.devices.map { if (it.snCode == updated.snCode) updated else it },
                                usage = old.usage - category,
                                ble = old.ble.copy(connected = false, error = null),
                            )
                        }
                        host.persistOnline()
                        host.emitMessage("${outcome.message}，已切换为云端控制")
                        fallbackCloud = true
                    }
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isCurrentSession(accountSession, gen)) return@launch
                if (host.isSessionExpired(e)) {
                    expireSession()
                    host.emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    val text = e.userMessage("蓝牙开阀失败")
                    host.updateQzxy { it.copy(ble = it.ble.copy(connected = false, error = text)) }
                    host.emitMessage(text)
                }
            } finally {
                if (authGeneration == gen) {
                    host.updateQzxy {
                        it.copy(
                            loading = it.loading - key,
                            ble = it.ble.copy(connecting = false, connected = bleTransport.isReady),
                        )
                    }
                }
            }
            if (fallbackCloud && isCurrentSession(accountSession, gen)) {
                refreshLifeUsage(category)
            }
        }
    }

    private fun stopBleShower(device: QzxyDeviceInfo, mine: LifeUsageState.Mine) {
        val accountSession = host.state.qzxy.session ?: return
        val category = LifeCategory.SHOWER
        if (host.state.qzxy.loading.any { it.startsWith("start_") || it.startsWith("stop_") }) return
        val key = "stop_SHOWER"
        val gen = authGeneration
        host.updateQzxy { it.copy(loading = it.loading + key, ble = it.ble.copy(error = null)) }
        host.scope.launch {
            try {
                val session = sessionForProject(deviceProjectId(device), gen)
                val stored = host.state.qzxy.bleSessions[device.snCode]
                    ?: BleStoredSession(
                        snCode = device.snCode,
                        mac = BleShowerController.connectionMac(device),
                        protocolType = "",
                        randomNumber = "",
                        consumeDate = "",
                        orderNo = mine.order.orderNo.orEmpty(),
                        startedAtMs = mine.startedAtMs ?: System.currentTimeMillis(),
                    )
                when (val outcome = BleShowerController.closeAndSettle(bleTransport, qzxyRemote, stored, session)) {
                    is BleSettleOutcome.Completed -> {
                        runCatching { bleTransport.disconnect() }
                        if (!isCurrentSession(session, gen)) return@launch
                        clearBleSession(device.snCode)
                        host.updateQzxy {
                            it.copy(ble = it.ble.copy(connected = false, error = null))
                        }
                        updateUsage(category, device.macAddress, LifeUsageState.Idle)
                        val amount = outcome.rawUpMoney?.let { it / 1000.0 }
                        val orderNo = stored.orderNo.ifBlank { mine.order.orderNo.orEmpty() }
                        if (amount != null) {
                            notifyWaterFinished(category, device, amount, orderNo)
                        } else {
                            awaitWaterSettlementAmount(category, device, session, orderNo, gen)
                        }
                        host.emitMessage(
                            if (amount != null) {
                                "蓝牙洗澡已结束，本次消费 ¥${formatMoney(amount)}"
                            } else if (outcome.writeBackConfirmed) {
                                "蓝牙洗澡已结束，消费金额同步中"
                            } else {
                                "蓝牙账单已上传结算，但设备清零包未确认；下次连接会自动同步"
                            },
                        )
                        refreshAfterWaterSettlement(session)
                    }
                    is BleSettleOutcome.PartialSettlement -> {
                        runCatching { bleTransport.disconnect() }
                        if (!isCurrentSession(session, gen)) return@launch
                        clearBleSession(device.snCode)
                        host.updateQzxy {
                            it.copy(ble = it.ble.copy(connected = false, error = null))
                        }
                        updateUsage(category, device.macAddress, LifeUsageState.Idle)
                        host.emitMessage(outcome.message)
                        refreshAfterWaterSettlement(session)
                    }
                    is BleSettleOutcome.CloseFailed -> {
                        if (!isCurrentSession(session, gen)) return@launch
                        host.updateQzxy { it.copy(ble = it.ble.copy(connected = bleTransport.isReady, error = outcome.message)) }
                        host.emitMessage(outcome.message)
                    }
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isCurrentSession(accountSession, gen)) return@launch
                if (host.isSessionExpired(e)) {
                    expireSession()
                    host.emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    val text = e.userMessage("结束蓝牙用水失败，请重试")
                    host.updateQzxy { it.copy(ble = it.ble.copy(error = text)) }
                    host.emitMessage(text)
                }
            } finally {
                if (authGeneration == gen) {
                    host.updateQzxy {
                        it.copy(
                            loading = it.loading - key,
                            ble = it.ble.copy(connected = bleTransport.isReady),
                        )
                    }
                }
            }
        }
    }

    fun startLifeWater(category: LifeCategory) {
        val state = host.state
        val accountSession = state.qzxy.session ?: return
        val device = state.qzxy.selectedDevice(category) ?: return
        if (state.qzxy.loading.any { it.startsWith("start_") || it.startsWith("stop_") } || "start_${category.name}" in state.qzxy.loading) return
        val projectId = deviceProjectId(device)
        if (category == LifeCategory.SHOWER && device.shouldUseBluetooth) {
            startBleShower(device, accountSession)
            return
        }
        if (category != LifeCategory.SHOWER && category != LifeCategory.DRINKING) return
        if (!device.isOnline || device.needsBluetoothControl || state.qzxy.usage[category] != LifeUsageState.Idle) {
            host.emitMessage("请先刷新并确认设备空闲")
            return
        }
        usageVersion[category] = (usageVersion[category] ?: 0L) + 1
        val key = "start_${category.name}"
        val gen = authGeneration
        host.updateQzxy { it.copy(loading = it.loading + key) }
        host.scope.launch {
            try {
                val session = sessionForProject(projectId, gen)
                val existing = QzxyController.readWaterOnce(qzxyRemote, session, device.snCode)
                if (!isCurrentSession(session, gen) ||
                    host.state.qzxy.selectedDevice(category)?.statusKey != device.statusKey
                ) return@launch
                if (existing != null) {
                    updateUsage(category, device.macAddress, usageFromOrder(existing, host.state.qzxy.usage[category], device.snCode))
                    host.emitMessage(
                        if (existing.orderNo != null && existing.isOwner == true) "设备已有进行中的订单，未重复开阀"
                        else "设备正在被他人使用，未开阀",
                    )
                    return@launch
                }
                val result = QzxyController.startWaterAndConfirm(qzxyRemote, session, device.snCode)
                if (!isCurrentSession(session, gen)) return@launch
                val mine = LifeUsageState.Mine(
                    order = QzxyUsingOrder(
                        orderNo = result.orderNo,
                        state = result.state,
                        snCode = device.snCode,
                        isOwner = true,
                        preDeductMoneyRaw = result.preDeductMoneyRaw,
                    ),
                    startedAtMs = System.currentTimeMillis(),
                    preDeductMoneyRaw = result.preDeductMoneyRaw,
                    autoDisConSeconds = result.autoDisConSeconds,
                )
                updateUsage(category, device.macAddress, mine)
                host.emitMessage("${category.label}已开启，订单号 ${result.orderNo}")
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isCurrentSession(accountSession, gen)) return@launch
                if (host.isSessionExpired(e)) {
                    expireSession()
                    host.emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    markStatusUnavailable(device)
                    host.emitMessage(e.userMessage("开启失败"))
                }
            } finally {
                if (authGeneration == gen) {
                    host.updateQzxy { it.copy(loading = it.loading - key) }
                }
            }
        }
    }

    fun stopLifeWater(category: LifeCategory) {
        val state = host.state
        val accountSession = state.qzxy.session ?: return
        val device = state.qzxy.selectedDevice(category) ?: return
        val projectId = deviceProjectId(device)
        val mine = state.qzxy.usage[category] as? LifeUsageState.Mine
        if (mine == null) {
            host.emitMessage("没有可结束的订单，请先刷新状态")
            refreshLifeUsage(category)
            return
        }
        if (category == LifeCategory.SHOWER && device.shouldUseBluetooth) {
            stopBleShower(device, mine)
            return
        }
        val orderNo = mine.order.orderNo
        if (orderNo.isNullOrBlank() || !mine.order.snCode.isNullOrBlank() && mine.order.snCode != device.snCode) {
            host.emitMessage("订单信息不匹配，已刷新设备状态")
            refreshLifeUsage(category)
            return
        }
        if (state.qzxy.loading.any { it.startsWith("start_") || it.startsWith("stop_") }) return
        usageVersion[category] = (usageVersion[category] ?: 0L) + 1
        val key = "stop_${category.name}"
        val gen = authGeneration
        host.updateQzxy { it.copy(loading = it.loading + key) }
        host.scope.launch {
            try {
                val session = sessionForProject(projectId, gen)
                val outcome = QzxyController.stopAndSettle(qzxyRemote, session, device.snCode, orderNo)
                if (!isCurrentSession(session, gen)) return@launch
                if (outcome.closedConfirmed) {
                    updateUsage(category, device.macAddress, LifeUsageState.Idle)
                    val consume = outcome.consume
                    val consumedAmount = consume?.takeIf { it.amountConfirmed }?.amountYuan
                    if (consumedAmount != null) {
                        notifyWaterFinished(category, device, consumedAmount, orderNo)
                    } else {
                        awaitWaterSettlementAmount(category, device, session, orderNo, gen)
                    }
                    val message = when {
                        consume == null -> "${category.label}已结束，结算结果同步中"
                        consume.amountYuan > 0.0 -> "${category.label}已结束，本次消费 ¥${formatMoney(consume.amountYuan)}"
                        else -> "${category.label}已结束，结算金额待服务端确认"
                    }
                    host.emitMessage(message)
                    refreshAfterWaterSettlement(session)
                } else {
                    host.emitMessage("关阀请求已发送，但设备状态尚未确认，请稍后重试，勿直接离开")
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isCurrentSession(accountSession, gen)) return@launch
                if (host.isSessionExpired(e)) {
                    expireSession()
                    host.emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    host.emitMessage(e.userMessage("结束用水失败，请重试"))
                }
            } finally {
                if (authGeneration == gen) {
                    host.updateQzxy { it.copy(loading = it.loading - key) }
                }
            }
        }
    }

    // ---------------------------------------------------------------------
    // Washers
    // ---------------------------------------------------------------------

    private suspend fun readWasher(
        session: QzxySession,
        device: QzxyDeviceInfo,
        generation: Long,
        selected: Boolean,
    ) = QzxyController.refreshWasher(qzxyRemote, session, device) {
        val state = host.state.qzxy
        val isSelected = state.selectedDevice(LifeCategory.WASHER)?.statusKey == device.statusKey
        isCurrentSession(session, generation) && isSelected == selected &&
            state.devices.any { it.statusKey == device.statusKey }
    }

    private fun finishWasherBusy(tag: String, generation: Long) {
        if (authGeneration != generation) return
        val loadModesAfter = tag == "refresh" && loadWasherModesAfterRefresh
        if (tag == "refresh") loadWasherModesAfterRefresh = false
        host.updateQzxy { old ->
            old.copy(washer = if (old.washer.busy == tag) old.washer.copy(busy = null) else old.washer)
        }
        host.syncDeviceReminders()
        if (loadModesAfter) loadWasherModes()
    }

    fun refreshWasher(announce: Boolean = false) {
        val state = host.state
        val accountSession = state.qzxy.session ?: return
        val device = state.qzxy.selectedDevice(LifeCategory.WASHER) ?: return
        if (state.qzxy.washer.busy != null) return
        val gen = authGeneration
        host.updateQzxy { it.copy(washer = it.washer.copy(busy = "refresh")) }
        host.scope.launch {
            try {
                val session = sessionForProject(deviceProjectId(device), gen)
                val snapshot = readWasher(session, device, gen, selected = true)
                if (!isCurrentSession(session, gen)) return@launch
                host.updateQzxy { old ->
                    if (old.selectedDevice(LifeCategory.WASHER)?.statusKey != device.statusKey) old
                    else old.copy(
                        washer = old.washer.copy(
                            refreshFailure = null,
                            ownStatus = snapshot.ownStatus,
                            lastOrder = snapshot.lastOrder,
                            refreshedAtMs = System.currentTimeMillis(),
                        ),
                    )
                }
                if (announce) host.emitMessage("洗衣机状态已更新")
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isCurrentSession(accountSession, gen)) return@launch
                if (host.isSessionExpired(e)) {
                    expireSession()
                    host.emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    markStatusUnavailable(device, e)
                    if (announce) host.emitMessage("洗衣机状态待确认，请稍后再试")
                }
            } finally {
                finishWasherBusy("refresh", gen)
            }
        }
    }

    fun loadWasherModes() {
        val state = host.state
        val accountSession = state.qzxy.session ?: return
        val device = state.qzxy.selectedDevice(LifeCategory.WASHER) ?: return
        if (state.qzxy.washer.busy != null) {
            if (state.qzxy.washer.busy == "refresh") loadWasherModesAfterRefresh = true
            return
        }
        val smallTypeId = device.smallTypeId
        if (smallTypeId == null || smallTypeId <= 0) {
            host.emitMessage("该洗衣机缺少机型信息，无法读取洗衣模式")
            return
        }
        val gen = authGeneration
        host.updateQzxy { it.copy(washer = it.washer.copy(busy = "modes")) }
        host.scope.launch {
            try {
                val session = sessionForProject(deviceProjectId(device), gen)
                val modes = qzxyRemote.washerModes(session, smallTypeId)
                if (!isCurrentSession(session, gen)) return@launch
                host.updateQzxy { old ->
                    if (old.selectedDevice(LifeCategory.WASHER)?.statusKey != device.statusKey) old
                    else old.copy(washer = old.washer.copy(modes = modes, modesDeviceKey = device.macAddress))
                }
                if (modes.isEmpty()) host.emitMessage("未获取到可用洗衣模式，该机型可能需要使用官方 App")
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isCurrentSession(accountSession, gen)) return@launch
                if (host.isSessionExpired(e)) {
                    expireSession()
                    host.emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    host.emitMessage(e.userMessage("洗衣模式加载失败"))
                }
            } finally {
                finishWasherBusy("modes", gen)
            }
        }
    }

    fun startWasher(mode: WasherMode) {
        val state = host.state
        val accountSession = state.qzxy.session ?: return
        val device = state.qzxy.selectedDevice(LifeCategory.WASHER) ?: return
        if (state.qzxy.washer.busy != null) return
        if (!device.isOnline || state.qzxy.washer.activity != DeviceActivity.IDLE) {
            host.emitMessage("洗衣机当前不可用，请刷新状态")
            return
        }
        val gen = authGeneration
        host.updateQzxy { it.copy(washer = it.washer.copy(busy = "start")) }
        host.scope.launch {
            try {
                val session = sessionForProject(deviceProjectId(device), gen)
                // A machine can become occupied while the mode picker is open. Recheck before
                // sending the single chargeable request, and never retry that request here.
                val availability = QzxyController.readWasherOnce(qzxyRemote, session, device)
                if (!isCurrentSession(session, gen) ||
                    host.state.qzxy.selectedDevice(LifeCategory.WASHER)?.statusKey != device.statusKey
                ) return@launch
                if (availability.ownRunning || availability.othersRunning) {
                    host.updateQzxy { old ->
                        old.copy(washer = old.washer.copy(
                            ownStatus = availability.ownStatus,
                            lastOrder = availability.lastOrder,
                            refreshedAtMs = System.currentTimeMillis(),
                        ))
                    }
                    host.emitMessage("洗衣机已在使用中，未重复下单")
                    return@launch
                }
                when (val outcome = QzxyController.startWasherAndConfirm(qzxyRemote, session, device, mode)) {
                    is WasherStartOutcome.OccupiedByOthers -> {
                        if (!isCurrentSession(session, gen)) return@launch
                        host.updateQzxy { old ->
                            if (old.selectedDevice(LifeCategory.WASHER)?.statusKey != device.statusKey) old
                            else old.copy(washer = old.washer.copy(
                                ownStatus = outcome.snapshot?.ownStatus,
                                lastOrder = outcome.snapshot?.lastOrder,
                                refreshedAtMs = System.currentTimeMillis(),
                            ))
                        }
                        host.emitMessage(outcome.message)
                    }
                    is WasherStartOutcome.Started -> {
                        if (!isCurrentSession(session, gen)) return@launch
                        val now = System.currentTimeMillis()
                        val status = outcome.status?.takeIf { outcome.confirmed && it.isRunning }
                        host.updateQzxy { old ->
                            if (old.selectedDevice(LifeCategory.WASHER)?.statusKey != device.statusKey) old
                            else old.copy(
                                washer = old.washer.copy(
                                    ownStatus = status,
                                    lastOrder = null,
                                    refreshedAtMs = now.takeIf { status != null },
                                ),
                            )
                        }
                        host.emitMessage(if (outcome.confirmed) "洗衣机已启动" else "启动请求已提交，请稍后刷新确认")
                    }
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isCurrentSession(accountSession, gen)) return@launch
                if (host.isSessionExpired(e)) {
                    expireSession()
                    host.emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    markStatusUnavailable(device)
                    host.emitMessage(e.userMessage("启动洗衣机失败，请先刷新状态"))
                }
            } finally {
                finishWasherBusy("start", gen)
            }
        }
    }

    // ---------------------------------------------------------------------
    // Hairdryer
    // ---------------------------------------------------------------------

    private fun finishHairdryerBusy(tag: String, generation: Long) {
        if (authGeneration != generation) return
        val loadModesAfter = tag == "refresh" && loadHairdryerModesAfterRefresh
        if (tag == "refresh") loadHairdryerModesAfterRefresh = false
        host.updateQzxy { old ->
            if (old.hairdryer.busy == tag) old.copy(hairdryer = old.hairdryer.copy(busy = null)) else old
        }
        host.syncDeviceReminders()
        if (loadModesAfter) loadHairdryerModes()
    }

    fun refreshHairdryer(announce: Boolean = false) {
        val state = host.state
        val accountSession = state.qzxy.session ?: return
        val device = state.qzxy.selectedDevice(LifeCategory.HAIR_DRYER) ?: return
        if (state.qzxy.hairdryer.busy != null) return
        if (device.isBle == true) {
            if (announce) host.emitMessage("蓝牙直连吹风机暂未验证，请使用联网吹风机")
            return
        }
        val existing = state.qzxy.hairdryer.order
        val hadLocalOrder = existing?.isActive == true
        val gen = authGeneration
        host.updateQzxy { it.copy(hairdryer = it.hairdryer.copy(busy = "refresh")) }
        host.scope.launch {
            try {
                val session = sessionForProject(deviceProjectId(device), gen)
                val now = System.currentTimeMillis()
                val snapshot = QzxyController.refreshHairdryer(
                    remote = qzxyRemote,
                    session = session,
                    device = device,
                    existing = existing,
                    nowMs = now,
                    stillCurrent = {
                        isCurrentSession(session, gen) &&
                            host.state.qzxy.selectedDevice(LifeCategory.HAIR_DRYER)?.statusKey == device.statusKey
                    },
                )
                if (!isCurrentSession(session, gen) ||
                    host.state.qzxy.selectedDevice(LifeCategory.HAIR_DRYER)?.statusKey != device.statusKey
                ) {
                    return@launch
                }
                if (snapshot.ownershipUncertain) {
                    markStatusUnavailable(device)
                    if (announce) host.emitMessage("吹风机状态待确认，请稍后刷新")
                    return@launch
                }
                val occupiedNotice = if (snapshot.occupiedByOthers) {
                    snapshot.message ?: "吹风机正在使用中"
                } else {
                    null
                }
                val nextOrder = when {
                    snapshot.order != null -> snapshot.order
                    snapshot.occupiedByOthers -> null
                    snapshot.completedConsume == null && hadLocalOrder -> existing.copy(refreshedAtMs = now)
                    else -> null
                }
                host.updateQzxy { old ->
                    old.copy(
                        hairdryer = old.hairdryer.copy(
                            order = nextOrder,
                            occupiedMessage = occupiedNotice,
                            occupiedUntilMs = snapshot.occupiedUntilMs,
                            ownershipUncertain = snapshot.ownershipUncertain,
                            refreshedAtMs = now,
                        ),
                    )
                }
                val consume = snapshot.completedConsume
                if (consume != null && hadLocalOrder) {
                    host.emitMessage("吹风已结束，本次消费 ¥${formatMoney(consume.amountYuan)}")
                } else if (announce) {
                    host.emitMessage(
                        when {
                            occupiedNotice != null -> occupiedNotice
                            nextOrder != null -> "吹风机状态已更新"
                            snapshot.completedConsume != null -> "吹风机空闲"
                            else -> "吹风机空闲，可开始吹风"
                        },
                    )
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isCurrentSession(accountSession, gen)) return@launch
                if (host.isSessionExpired(e)) {
                    expireSession()
                    host.emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    markStatusUnavailable(device)
                    if (announce) host.emitMessage(e.userMessage("吹风机状态查询失败"))
                }
            } finally {
                finishHairdryerBusy("refresh", gen)
            }
        }
    }

    fun loadHairdryerModes(force: Boolean = false) {
        val state = host.state
        val accountSession = state.qzxy.session ?: return
        val device = state.qzxy.selectedDevice(LifeCategory.HAIR_DRYER) ?: return
        if (state.qzxy.hairdryer.busy != null) {
            if (state.qzxy.hairdryer.busy == "refresh") loadHairdryerModesAfterRefresh = true
            return
        }
        if (device.isBle == true) {
            host.emitMessage("蓝牙直连吹风机暂未验证，请使用联网吹风机")
            return
        }
        val key = "${device.snCode}|${device.deviceId}|${device.smallTypeId}"
        val hairdryer = state.qzxy.hairdryer
        if (!force && hairdryer.modesDeviceKey == key && hairdryer.modes.isNotEmpty()) return
        val gen = authGeneration
        host.updateQzxy { it.copy(hairdryer = it.hairdryer.copy(busy = "modes")) }
        host.scope.launch {
            try {
                val session = sessionForProject(deviceProjectId(device), gen)
                val modes = qzxyRemote.hairdryerModes(session, device)
                if (!isCurrentSession(session, gen) ||
                    host.state.qzxy.selectedDevice(LifeCategory.HAIR_DRYER)?.statusKey != device.statusKey
                ) {
                    return@launch
                }
                host.updateQzxy { old ->
                    old.copy(
                        hairdryer = old.hairdryer.copy(
                            modes = modes,
                            modesDeviceKey = key,
                        ),
                    )
                }
                if (modes.isEmpty()) host.emitMessage("未获取到可用吹风套餐，该机型可能需要使用官方 App")
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isCurrentSession(accountSession, gen)) return@launch
                if (host.isSessionExpired(e)) {
                    expireSession()
                    host.emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    host.emitMessage(e.userMessage("吹风套餐加载失败"))
                }
            } finally {
                finishHairdryerBusy("modes", gen)
            }
        }
    }

    fun startHairdryer(mode: WasherMode) {
        val state = host.state
        val accountSession = state.qzxy.session ?: return
        val device = state.qzxy.selectedDevice(LifeCategory.HAIR_DRYER) ?: return
        if (state.qzxy.hairdryer.busy != null) return
        if (!device.isOnline || state.qzxy.hairdryer.refreshedAtMs == null || state.qzxy.hairdryer.ownershipUncertain ||
            state.qzxy.hairdryer.occupiedMessage != null || state.qzxy.hairdryer.order?.isActive == true
        ) {
            host.emitMessage("请先刷新并确认吹风机空闲")
            return
        }
        if (device.isBle == true) {
            host.emitMessage("蓝牙直连吹风机暂未验证，请使用联网吹风机")
            return
        }
        val gen = authGeneration
        host.updateQzxy { it.copy(hairdryer = it.hairdryer.copy(busy = "start", occupiedMessage = null, occupiedUntilMs = null)) }
        host.scope.launch {
            try {
                val session = sessionForProject(deviceProjectId(device), gen)
                // Verify once at confirmation time. A failed read must never schedule a later start.
                val check = QzxyController.readHairdryerOnce(qzxyRemote, session, device)
                if (!isCurrentSession(session, gen) ||
                    host.state.qzxy.selectedDevice(LifeCategory.HAIR_DRYER)?.statusKey != device.statusKey
                ) return@launch
                if (check.occupiedByOthers || check.order != null) {
                    host.updateQzxy { old -> old.copy(hairdryer = old.hairdryer.copy(
                        order = check.order, occupiedMessage = check.message,
                        occupiedUntilMs = check.occupiedUntilMs, refreshedAtMs = System.currentTimeMillis(),
                    )) }
                    host.emitMessage("吹风机已在使用中，未重复下单")
                    return@launch
                }
                val outcome = QzxyController.startHairdryerAndConfirm(qzxyRemote, session, device, mode)
                if (!isCurrentSession(session, gen) ||
                    host.state.qzxy.selectedDevice(LifeCategory.HAIR_DRYER)?.statusKey != device.statusKey
                ) {
                    return@launch
                }
                val now = System.currentTimeMillis()
                val order = HairdryerOrder(
                    orderNo = outcome.orderNo,
                    modeName = outcome.status?.modeName?.takeIf { it.isNotBlank() } ?: mode.name,
                    modeId = mode.modeId,
                    modeTimeSeconds = mode.durationSeconds,
                    priceYuan = mode.priceYuan,
                    preDeductMoneyRaw = outcome.status?.preDeductMoneyRaw,
                    startedAtMs = now,
                    refreshedAtMs = now,
                    confirmed = outcome.confirmed,
                    isOwner = true,
                    deviceSnCode = device.snCode,
                )
                host.updateQzxy { old ->
                    old.copy(
                        hairdryer = old.hairdryer.copy(
                            order = order,
                            occupiedMessage = null,
                            occupiedUntilMs = null,
                            refreshedAtMs = now,
                        ),
                    )
                }
                host.emitMessage(
                    if (outcome.confirmed) {
                        "吹风机已启动：${order.modeName}"
                    } else {
                        "启动请求已提交，但尚未确认订单；请稍后刷新状态，勿重复下单"
                    },
                )
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isCurrentSession(accountSession, gen)) return@launch
                if (host.isSessionExpired(e)) {
                    expireSession()
                    host.emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    markStatusUnavailable(device)
                    host.emitMessage(e.userMessage("启动吹风机失败"))
                }
            } finally {
                finishHairdryerBusy("start", gen)
            }
        }
    }

    fun stopHairdryer() {
        val state = host.state
        val accountSession = state.qzxy.session ?: return
        val device = state.qzxy.selectedDevice(LifeCategory.HAIR_DRYER) ?: return
        val order = state.qzxy.hairdryer.order ?: return
        if (state.qzxy.hairdryer.busy != null) return
        if (device.isBle == true) {
            host.emitMessage("蓝牙直连吹风机暂未验证，请使用联网吹风机")
            return
        }
        if (!order.isOwner || (order.deviceSnCode.isNotBlank() && order.deviceSnCode != device.snCode)) {
            host.emitMessage("订单归属未确认或与当前设备不匹配，请先刷新状态")
            refreshHairdryer(announce = true)
            return
        }
        if (order.orderNo.isBlank()) {
            host.emitMessage("订单号尚未确认，请先刷新状态，勿重复操作")
            refreshHairdryer(announce = true)
            return
        }
        val gen = authGeneration
        host.updateQzxy { it.copy(hairdryer = it.hairdryer.copy(busy = "stop")) }
        host.scope.launch {
            try {
                val session = sessionForProject(deviceProjectId(device), gen)
                val outcome = QzxyController.stopHairdryerAndConfirm(
                    remote = qzxyRemote,
                    session = session,
                    device = device,
                    orderNo = order.orderNo,
                )
                if (!isCurrentSession(session, gen) ||
                    host.state.qzxy.selectedDevice(LifeCategory.HAIR_DRYER)?.statusKey != device.statusKey
                ) {
                    return@launch
                }
                if (outcome.closedConfirmed) {
                    host.updateQzxy { old ->
                        old.copy(
                            hairdryer = old.hairdryer.copy(
                                order = null,
                                occupiedMessage = null,
                                occupiedUntilMs = null,
                                refreshedAtMs = System.currentTimeMillis(),
                            ),
                        )
                    }
                    val amount = outcome.consume?.amountYuan
                    host.emitMessage(
                        if (amount != null) {
                            "吹风已结束，本次消费 ¥${formatMoney(amount)}"
                        } else {
                            "吹风已结束"
                        },
                    )
                    refresh()
                } else {
                    host.emitMessage("关停请求已提交，但尚未确认结算；请稍后刷新状态，勿重复操作")
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isCurrentSession(accountSession, gen)) return@launch
                if (host.isSessionExpired(e)) {
                    expireSession()
                    host.emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    host.emitMessage(e.userMessage("结束吹风失败"))
                }
            } finally {
                finishHairdryerBusy("stop", gen)
            }
        }
    }

    // ---------------------------------------------------------------------
    // Campus card (Quzhi proxy) & project wallet recharge
    // ---------------------------------------------------------------------

    fun openCampusCard() {
        val qzxy = host.state.qzxy
        val session = qzxy.session
        if (session == null) {
            host.openDetail(DetailRoute.BindQzxy)
        } else {
            val project = qzxy.projects.firstOrNull { it.projectId == session.projectId }
                ?: QzxyProject(session.projectId, qzxy.currentProjectName)
            rechargeProject(project)
        }
    }

    fun refreshCampusCardIfNeeded() {
        val qzxy = host.state.qzxy
        if (qzxy.isLoggedIn && !qzxy.campusCardLoaded && "campus" !in qzxy.loading && "sync" !in qzxy.loading) {
            refreshCampusCard(announce = false)
        }
    }

    fun refreshCampusCard(announce: Boolean = false) {
        val state = host.state
        val session = state.qzxy.session ?: return
        if ("campus" in state.qzxy.loading) return
        val gen = authGeneration
        host.updateQzxy { it.copy(loading = it.loading + "campus") }
        host.scope.launch {
            try {
                val card = qzxyRemote.campusCardInfo(session)
                if (!isCurrentSession(session, gen)) return@launch
                host.updateQzxy {
                    it.copy(campusCard = card, campusCardLoaded = true, campusCardError = null)
                }
                if (announce) host.emitMessage("一卡通余额已更新")
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isCurrentSession(session, gen)) return@launch
                if (host.isSessionExpired(e)) {
                    expireSession()
                    host.emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    host.updateQzxy {
                        it.copy(
                            campusCardLoaded = true,
                            campusCardError = e.userMessage("一卡通余额查询失败"),
                        )
                    }
                    if (announce) host.emitMessage(e.userMessage("一卡通余额查询失败"))
                }
            } finally {
                if (authGeneration == gen) {
                    host.updateQzxy { it.copy(loading = it.loading - "campus") }
                }
            }
        }
    }

    fun loadRechargeOptions(force: Boolean = false) {
        val state = host.state
        val active = state.qzxy.session ?: return
        val recharge = state.qzxy.recharge
        val targetId = recharge.targetProjectId?.takeIf { it.isNotBlank() } ?: active.projectId
        if (recharge.loading) return
        if (recharge.loaded && !force) return
        val gen = authGeneration
        host.updateQzxy { it.copy(recharge = it.recharge.copy(loading = true, error = null)) }
        host.scope.launch {
            try {
                val session = sessionForProject(targetId, gen)
                val (options, packages) = coroutineScope {
                    val optionsDeferred = async { qzxyRemote.rechargeOptions(session) }
                    val packagesDeferred = async { qzxyRemote.rechargePackages(session) }
                    optionsDeferred.await() to packagesDeferred.await()
                }
                if (!isAccountSession(session, gen)) return@launch
                if ((host.state.qzxy.recharge.targetProjectId ?: active.projectId) != targetId) return@launch
                val channels = options.channels
                val previous = host.state.qzxy.recharge
                val selectedChannel = previous.selectedChannel?.takeIf { it in channels }
                    ?: channels.firstOrNull { it == QzxyRechargeChannel.CAMPUS }
                    ?: channels.firstOrNull { it == QzxyRechargeChannel.ALIPAY }
                    ?: channels.firstOrNull()
                val selectedPackageId = previous.selectedPackageId
                    ?.takeIf { id -> packages.any { it.typeId == id } }
                    ?: packages.firstOrNull()?.typeId
                host.updateQzxy {
                    it.copy(
                        recharge = it.recharge.copy(
                            loaded = true,
                            loading = false,
                            channels = channels,
                            packages = packages,
                            selectedChannel = selectedChannel,
                            selectedPackageId = selectedPackageId,
                            noSaveMessage = options.notice,
                            error = when {
                                channels.isEmpty() -> "本校暂未在趣智校园开通可用的在线充值通道"
                                packages.isEmpty() -> "暂时没有可选充值金额，请稍后重试"
                                else -> null
                            },
                        ),
                    )
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isAccountSession(active, gen)) return@launch
                if ((host.state.qzxy.recharge.targetProjectId ?: active.projectId) != targetId) return@launch
                if (host.isSessionExpired(e)) {
                    expireSession()
                    host.emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    host.updateQzxy {
                        it.copy(
                            recharge = it.recharge.copy(
                                loaded = true,
                                loading = false,
                                error = e.userMessage("读取充值信息失败"),
                            ),
                        )
                    }
                }
            }
        }
    }

    fun selectRechargeChannel(channel: QzxyRechargeChannel) {
        host.updateQzxy { old ->
            val r = old.recharge
            if (r.busy || r.awaitingConfirmation || channel !in r.channels) old
            else old.copy(recharge = r.copy(selectedChannel = channel, error = null, notice = null))
        }
    }

    fun selectRechargePackage(typeId: Long) {
        host.updateQzxy { old ->
            val r = old.recharge
            if (r.busy || r.awaitingConfirmation || r.packages.none { it.typeId == typeId }) old
            else old.copy(recharge = r.copy(selectedPackageId = typeId, error = null, notice = null))
        }
    }

    fun submitRecharge() {
        val state = host.state
        val active = state.qzxy.session ?: return
        val r = state.qzxy.recharge
        val targetId = r.targetProjectId?.takeIf { it.isNotBlank() } ?: active.projectId
        if (!r.canSubmit) return
        val channel = r.selectedChannel ?: return
        val pkg = r.selectedPackage ?: return
        val amount = QzxyRechargeProtocol.normalizeAmount(pkg.amount)
            ?: run {
                host.updateQzxy { it.copy(recharge = it.recharge.copy(error = "充值金额无效，请重新选择")) }
                return
            }
        val gen = authGeneration
        host.updateQzxy { it.copy(recharge = it.recharge.copy(placing = true, error = null, notice = null)) }
        host.scope.launch {
            try {
                val session = sessionForProject(targetId, gen)
                if ((host.state.qzxy.recharge.targetProjectId ?: active.projectId) != targetId) return@launch
                verifyProjectSession(session, targetId, gen)
                val order = qzxyRemote.createRecharge(session, channel, amount)
                if (!isAccountSession(session, gen)) return@launch
                if ((host.state.qzxy.recharge.targetProjectId ?: active.projectId) != targetId) return@launch
                val id = ++paymentRequestSeq
                when (order) {
                    is QzxyRechargeOrder.Alipay -> {
                        activePaymentRequestId = id
                        host.updateQzxy {
                            it.copy(
                                recharge = it.recharge.copy(
                                    placing = false,
                                    paying = true,
                                    awaitingConfirmation = false,
                                    notice = "正在打开支付宝…",
                                    paymentLaunch = QzxyPaymentLaunch.Alipay(id, order.orderInfo),
                                ),
                            )
                        }
                    }
                    is QzxyRechargeOrder.Browser -> {
                        host.updateQzxy {
                            it.copy(
                                recharge = it.recharge.copy(
                                    placing = false,
                                    paying = false,
                                    awaitingConfirmation = true,
                                    notice = if (channel == QzxyRechargeChannel.CAMPUS) {
                                        "已打开校园卡充值页，完成支付后返回并刷新余额"
                                    } else {
                                        "已打开聚合收银台，完成支付后返回并刷新余额"
                                    },
                                    paymentLaunch = QzxyPaymentLaunch.Browser(
                                        requestId = id,
                                        url = order.url,
                                        campusChannel = channel == QzxyRechargeChannel.CAMPUS,
                                    ),
                                ),
                            )
                        }
                    }
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                if (!isAccountSession(active, gen)) return@launch
                if ((host.state.qzxy.recharge.targetProjectId ?: active.projectId) != targetId) return@launch
                if (host.isSessionExpired(e)) {
                    expireSession()
                    host.emitMessage("趣智校园登录已失效，请重新登录")
                } else {
                    host.updateQzxy {
                        it.copy(
                            recharge = it.recharge.copy(
                                placing = false,
                                error = e.userMessage("创建充值订单失败"),
                            ),
                        )
                    }
                }
            }
        }
    }

    fun ackPaymentLaunch(requestId: Long) {
        host.updateQzxy { old ->
            if (old.recharge.paymentLaunch?.requestId == requestId) {
                old.copy(recharge = old.recharge.copy(paymentLaunch = null))
            } else {
                old
            }
        }
    }

    fun notifyPaymentOpenFailed(requestId: Long, message: String) {
        if (activePaymentRequestId == requestId) activePaymentRequestId = null
        host.updateQzxy { old ->
            val r = old.recharge
            if (r.paymentLaunch?.requestId == requestId || r.paying || r.awaitingConfirmation) {
                old.copy(
                    recharge = r.copy(
                        paymentLaunch = null,
                        paying = false,
                        awaitingConfirmation = false,
                        placing = false,
                        error = message,
                        notice = null,
                    ),
                )
            } else {
                old
            }
        }
    }

    fun completeAlipayPayment(requestId: Long, resultStatus: String?) {
        if (activePaymentRequestId != requestId) return
        activePaymentRequestId = null
        val result = QzxyAlipayResult.fromCode(resultStatus)
        host.updateQzxy { old ->
            old.copy(
                recharge = old.recharge.copy(
                    paying = false,
                    placing = false,
                    awaitingConfirmation = false,
                    paymentLaunch = old.recharge.paymentLaunch?.takeUnless { it.requestId == requestId },
                    notice = result.notice,
                    error = if (result == QzxyAlipayResult.FAILED) result.notice else old.recharge.error,
                ),
            )
        }
        refreshAfterRecharge()
    }

    fun refreshAfterRecharge() {
        activePaymentRequestId = null
        val targetId = host.state.qzxy.recharge.targetProjectId
            ?: host.state.qzxy.session?.projectId
        host.updateQzxy { old ->
            val r = old.recharge
            if (!r.paying && !r.awaitingConfirmation && !r.placing) old
            else old.copy(
                recharge = r.copy(
                    paying = false,
                    awaitingConfirmation = false,
                    placing = false,
                    paymentLaunch = null,
                ),
            )
        }
        val activeProjectId = host.state.qzxy.session?.projectId
        if (activeProjectId != null) {
            if (targetId == null || targetId == activeProjectId) {
                refresh()
            } else {
                loadProjectWalletSummaries(force = true)
                loadAllProjectBills(force = true)
            }
        }
    }

    companion object {
        /**
         * Derives every natural calendar month ("yyyy-MM") overlapping the inclusive [windowDays]
         * window ending on [today], ordered newest-first. Handles 4-month spans (e.g. 90 days),
         * year boundaries, and leap years identically.
         */
        internal fun recentBillMonths(
            today: LocalDate = LocalDate.now(),
            windowDays: Int = 90,
        ): List<String> {
            val formatter = DateTimeFormatter.ofPattern("yyyy-MM")
            val startDate = today.minusDays((windowDays - 1).coerceAtLeast(0).toLong())
            val startYm = YearMonth.from(startDate)
            val endYm = YearMonth.from(today)
            val months = mutableListOf<String>()
            var cursor = endYm
            while (!cursor.isBefore(startYm)) {
                months += cursor.format(formatter)
                cursor = cursor.minusMonths(1)
            }
            return months
        }
    }
}
