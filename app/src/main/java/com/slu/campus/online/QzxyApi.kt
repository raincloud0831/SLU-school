package com.slu.campus.online


import com.slu.campus.online.ble.BleDeviceState
import com.slu.campus.online.ble.BleDownRateData
import com.slu.campus.online.ble.BleSignBuilder
import com.slu.campus.online.ble.BleUploadResult
import com.slu.campus.online.ble.parseBleDownRateData
import com.slu.campus.online.ble.parseBleUploadResult
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONObject

interface QzxyRemote {
    suspend fun login(telephone: String, rawPassword: String): QzxySession
    suspend fun requestSmsCode(telephone: String)
    suspend fun smsLogin(telephone: String, code: String): QzxySession
    suspend fun wallet(session: QzxySession): QzxyWallet
    suspend fun accountInfo(session: QzxySession): QzxyAccountInfo
    suspend fun projectInfo(session: QzxySession): String?
    suspend fun projects(session: QzxySession): List<QzxyProject>
    suspend fun switchProject(session: QzxySession, projectId: String): QzxyProjectSwitchResult
    suspend fun bills(session: QzxySession, month: String): List<QzxyBill>
    suspend fun deviceInfo(session: QzxySession, mac: String): QzxyDeviceInfo
    suspend fun queryUsing(session: QzxySession, snCode: String): QzxyUsingOrder?
    suspend fun startWater(session: QzxySession, snCode: String)
    suspend fun queryDownRateResult(session: QzxySession, snCode: String): QzxyDownRateResult?
    suspend fun closeOrder(session: QzxySession, snCode: String, orderNo: String): Boolean
    suspend fun consumeResult(session: QzxySession, snCode: String, orderNo: String): QzxyConsumeResult?
    suspend fun washerModes(session: QzxySession, smallTypeId: Int): List<WasherMode>
    suspend fun hairdryerModes(session: QzxySession, device: QzxyDeviceInfo): List<WasherMode>
    suspend fun startWasher(session: QzxySession, device: QzxyDeviceInfo, modeId: Int): WasherStartResponse
    suspend fun washerStatus(session: QzxySession, device: QzxyDeviceInfo): WasherStatus
    suspend fun lastOrderByMac(session: QzxySession, device: QzxyDeviceInfo): WasherLastOrder?
    suspend fun campusCardInfo(session: QzxySession): QzxyCampusCardInfo?
    suspend fun rechargeOptions(session: QzxySession): QzxyRechargeOptions
    suspend fun rechargePackages(session: QzxySession): List<QzxyRechargePackage>
    suspend fun createRecharge(
        session: QzxySession,
        channel: QzxyRechargeChannel,
        amount: String,
    ): QzxyRechargeOrder
    suspend fun bluetoothRateOrder(
        session: QzxySession,
        device: QzxyDeviceInfo,
        state: BleDeviceState,
        xfModel: String,
        signature: String,
    ): BleDownRateData?
    suspend fun bluetoothUploadData(
        session: QzxySession,
        protocolType: String,
        randomNumber: String,
        xfData: String,
        signature: String,
    ): BleUploadResult
    suspend fun bluetoothFailOrder(
        session: QzxySession,
        consumeDate: String,
        signature: String,
    )
}

/**
 * Client for the Quzhi Campus v3 API (showers, drinking-water machines and washers).
 * Protocol details were derived from the public reverse-engineering notes of
 * LinYu / Muguang; this client is not affiliated with the vendor.
 */
class QzxyApi(
    baseUrl: String = BASE_URL,
) : QzxyRemote {

    private val root: HttpUrl = baseUrl.trimEnd('/').toHttpUrl()

    private class Envelope(val root: JSONObject) {
        val success: Boolean = root.bool("success")
        val code: Int = root.int("errorCode", 0)
        val message: String? = root.stringOrNull("errorMessage") ?: root.stringOrNull("msg")
        val data: Any? = if (root.has("data") && !root.isNull("data")) root.opt("data") else null

        fun dataObject(): JSONObject? = data as? JSONObject

        fun toException(): OnlineException {
            val text = message ?: "请求失败（错误码 $code）"
            return OnlineException(text, code = code, sessionExpired = looksLikeSessionExpired(text))
        }
    }

    private fun endpoint(path: String): HttpUrl.Builder =
        root.newBuilder().addPathSegments(path.trimStart('/'))

    private fun authFields(session: QzxySession): List<Pair<String, String>> = listOf(
        "loginCode" to session.loginCode,
        "userId" to session.userId,
        "accountId" to session.accountId,
        "projectId" to session.projectId,
        "telephone" to session.telephone,
        "telPhone" to session.telephone,
        "phoneSystem" to "android",
        "version" to CLIENT_VERSION,
    )

    private fun Request.Builder.withProjectHeaders(session: QzxySession): Request.Builder = apply {
        if (session.projectId.isNotBlank() && session.projectId != "0") {
            header("Config-Project", session.projectId)
            header("Config-Keys", CONFIG_KEYS)
        }
        header("User-Agent", "okhttp/3.10.0")
        header("Accept", "application/json")
    }

    private suspend fun getEnvelope(
        path: String,
        query: List<Pair<String, String>> = emptyList(),
        session: QzxySession? = null,
    ): Envelope {
        val builder = endpoint(path)
        query.forEach { (key, value) -> builder.addQueryParameter(key, value) }
        val requestBuilder = Request.Builder().url(builder.build()).get()
        if (session != null) {
            authFields(session).forEach { (key, value) -> builder.setQueryParameter(key, value) }
            requestBuilder.url(builder.build()).withProjectHeaders(session)
        } else {
            requestBuilder.header("User-Agent", "okhttp/3.10.0")
        }
        return parseEnvelope(Http.execute(requestBuilder.build()))
    }

    private suspend fun postEnvelope(
        path: String,
        fields: List<Pair<String, String>>,
        session: QzxySession? = null,
    ): Envelope {
        val form = FormBody.Builder()
        val explicitKeys = fields.map { it.first }.toSet()
        fields.forEach { (key, value) -> form.add(key, value) }
        if (session != null) {
            authFields(session)
                .filterNot { it.first in explicitKeys }
                .forEach { (key, value) -> form.add(key, value) }
        }
        val request = Request.Builder()
            .url(endpoint(path).build())
            .post(form.build())
            .apply {
                if (session != null) withProjectHeaders(session) else header("User-Agent", "okhttp/3.10.0")
            }
            .build()
        return parseEnvelope(Http.execute(request))
    }

    private fun parseEnvelope(body: String): Envelope {
        if (body.isBlank()) throw OnlineException("服务返回空内容，请稍后重试")
        val json = runCatching { JSONObject(body) }.getOrElse {
            throw OnlineException("服务返回数据格式异常")
        }
        return Envelope(json)
    }

    private fun requireSuccess(envelope: Envelope) {
        if (!envelope.success) throw envelope.toException()
    }

    private fun parseSession(envelope: Envelope, telephone: String): QzxySession {
        requireSuccess(envelope)
        val data = envelope.dataObject() ?: throw OnlineException("登录响应缺少账号数据")
        val userAccount = data.optJSONObject("userAccount") ?: JSONObject()
        val loginCode = data.stringOrNull("loginCode") ?: throw OnlineException("登录响应缺少会话令牌")
        val userId = data.stringOrNull("userId") ?: throw OnlineException("登录响应缺少用户编号")
        return QzxySession(
            loginCode = loginCode,
            userId = userId,
            accountId = userAccount.stringOrNull("accountId") ?: data.stringOrNull("accountId").orEmpty(),
            projectId = userAccount.stringOrNull("projectId") ?: data.stringOrNull("projectId").orEmpty(),
            telephone = data.stringOrNull("telephone")?.takeIf { it.length >= 7 } ?: telephone,
            name = userAccount.stringOrNull("name").orEmpty(),
        )
    }

    override suspend fun login(telephone: String, rawPassword: String): QzxySession {
        val envelope = postEnvelope(
            path = "/user/login",
            fields = listOf(
                "telephone" to telephone.trim(),
                "password" to qzxyPasswordHash(rawPassword),
                "phoneSystem" to "android",
                "type" to "0",
                "identifier" to "",
                "version" to CLIENT_VERSION,
            ),
        )
        return parseSession(envelope, telephone.trim())
    }

    override suspend fun requestSmsCode(telephone: String) {
        val phone = telephone.trim()
        val envelope = getEnvelope(
            path = "/user/verification/code/get",
            query = listOf(
                "telephone" to phone,
                "typeId" to "3",
                "platform" to "1",
                "secret" to qzxySmsSecret(phone),
                "phoneSystem" to "android",
                "version" to CLIENT_VERSION,
            ),
        )
        requireSuccess(envelope)
    }

    override suspend fun smsLogin(telephone: String, code: String): QzxySession {
        val envelope = postEnvelope(
            path = "/user/registerAndLogin",
            fields = listOf(
                "telephone" to telephone.trim(),
                "smsCode" to code.trim(),
                "type" to "5",
                "phoneSystem" to "android",
                "version" to CLIENT_VERSION,
            ),
        )
        return parseSession(envelope, telephone.trim())
    }

    override suspend fun wallet(session: QzxySession): QzxyWallet {
        val envelope = getEnvelope("/account/wallet", session = session)
        requireSuccess(envelope)
        val data = envelope.dataObject() ?: throw OnlineException("余额响应缺少数据")
        return parseQzxyWallet(data)
    }

    override suspend fun accountInfo(session: QzxySession): QzxyAccountInfo {
        val envelope = getEnvelope("/account/info", session = session)
        requireSuccess(envelope)
        val data = envelope.dataObject() ?: JSONObject()
        return QzxyAccountInfo(
            name = data.stringOrNull("name"),
            studentNumber = data.stringOrNull("idCardNumber"),
            telephone = data.stringOrNull("telephone"),
        )
    }

    override suspend fun projectInfo(session: QzxySession): String? {
        val envelope = getEnvelope("/project/info/triple", session = session)
        requireSuccess(envelope)
        return envelope.dataObject()?.stringOrNull("projectName")
    }

    override suspend fun projects(session: QzxySession): List<QzxyProject> {
        val envelope = getEnvelope("/project/group/list/v2", session = session)
        requireSuccess(envelope)
        return parseQzxyProjects(envelope.data)
    }

    override suspend fun switchProject(session: QzxySession, projectId: String): QzxyProjectSwitchResult {
        val targetId = projectId.trim()
        if (targetId.isEmpty() || targetId == "0") throw OnlineException("项目编号无效")
        // /user/info must be called in the target project's context: its projectId is used both
        // in the query/body auth fields and in the Config-Project header.
        val targetSession = session.copy(projectId = targetId)
        val envelope = getEnvelope(
            path = "/user/info",
            query = listOf("projectId" to targetId),
            session = targetSession,
        )
        requireSuccess(envelope)
        val data = envelope.dataObject() ?: JSONObject()
        val account = data.optJSONObject("userAccount")
        fun pick(key: String): String? = account?.stringOrNull(key) ?: data.stringOrNull(key)
        val confirmedProjectId = pick("projectId")?.trim()
        if (confirmedProjectId != targetId) throw OnlineException("未能确认目标项目，请刷新后重试")
        val projectName = pick("projectName").orEmpty().trim()
        val loginCode = data.stringOrNull("loginCode")
            ?: data.stringOrNull("v3LoginCode")
            ?: session.loginCode
        return QzxyProjectSwitchResult(
            session = session.copy(
                loginCode = loginCode,
                userId = pick("userId") ?: session.userId,
                accountId = pick("accountId") ?: session.accountId,
                projectId = confirmedProjectId,
                telephone = pick("telephone") ?: session.telephone,
                name = pick("name") ?: session.name,
            ),
            projectName = projectName,
        )
    }

    override suspend fun bills(session: QzxySession, month: String): List<QzxyBill> {
        val envelope = getEnvelope(
            path = "/order/query/account/bill/list",
            query = listOf("month" to month, "billRequestType" to "2"),
            session = session,
        )
        requireSuccess(envelope)
        return envelope.data.asObjectList().mapNotNull { outer ->
            val dto = outer.optJSONObject("consumeBillDTO") ?: outer
            val orderId = dto.stringOrNull("orderId") ?: return@mapNotNull null
            QzxyBill(
                orderId = orderId,
                orderNo = dto.stringOrNull("orderNo").orEmpty(),
                consumeDate = dto.stringOrNull("consumeDate") ?: dto.stringOrNull("dealDate").orEmpty(),
                amountYuan = dto.doubleOrNull("consumeMoney") ?: 0.0,
                description = dto.stringOrNull("description").orEmpty(),
                deviceTypeName = dto.stringOrNull("deviceTypeName").orEmpty(),
                deviceDescription = dto.stringOrNull("deviceDescription").orEmpty(),
            )
        }
    }

    override suspend fun deviceInfo(session: QzxySession, mac: String): QzxyDeviceInfo {
        val normalizedMac = QzxyDeviceInfo.normalizeMac(mac)
        // MacFormat.lookupVariants() passes the derived ledger address in lowercase; keep the
        // caller's case for that form, while QR/manual input uses the normalized uppercase MAC.
        val rawInput = mac.trim()
        val queryMac = if (normalizedMac.length == 12 && rawInput == rawInput.lowercase()) {
            normalizedMac.lowercase()
        } else {
            normalizedMac
        }
        val envelope = getEnvelope(
            path = "/device/info/mac",
            query = listOf("macAddress" to queryMac, "isNew" to "1"),
            session = session,
        )
        requireSuccess(envelope)
        val data = envelope.dataObject() ?: throw OnlineException("未找到该设备（错误码 ${envelope.code}）")
        val device = parseQzxyDevice(data)
        if (device.macAddress.isBlank()) {
            return device.copy(macAddress = normalizedMac)
        }
        return device
    }

    override suspend fun queryUsing(session: QzxySession, snCode: String): QzxyUsingOrder? {
        val envelope = postEnvelope(
            path = "/order/tcpDevice/query/rateOrder/using",
            fields = listOf("xfModel" to "0", "snCode" to snCode),
            session = session,
        )
        val data = if (envelope.code == 307) envelope.dataObject()
            else envelope.deviceData("设备使用状态格式异常") ?: return null
        val orderNo = data?.stringOrNull("orderNo")
        val owner = data?.boolOrNull("isOwner") ?: if (envelope.code == 307) false else null
        if (orderNo == null && owner != false) throw OnlineException("使用中订单缺少订单号")
        return QzxyUsingOrder(
            orderNo = orderNo,
            state = data?.intOrNull("state"),
            snCode = data?.stringOrNull("snCode") ?: data?.stringOrNull("deviceSnCode"),
            isOwner = owner,
            preDeductMoneyRaw = data?.doubleOrNull("preDeductMoney"),
            remainingSeconds = data?.remainingSeconds(),
            durationSeconds = data?.durationSeconds(),
            consumeDate = data?.stringOrNull("consumeDate"),
        )
    }

    override suspend fun startWater(session: QzxySession, snCode: String) {
        val envelope = postEnvelope(
            path = "/order/tcpDevice/downRate/rateOrder",
            fields = listOf("xfModel" to "0", "snCode" to snCode),
            session = session,
        )
        requireSuccess(envelope)
    }

    override suspend fun queryDownRateResult(session: QzxySession, snCode: String): QzxyDownRateResult? {
        val envelope = postEnvelope(
            path = "/order/tcpDevice/query/downRateResult",
            fields = listOf("snCode" to snCode, "xfModel" to "0"),
            session = session,
        )
        // The server can send success=true with code 1 while the device is still reporting.
        // Keep that distinct from a successful empty lookup, including during startup polling.
        if (envelope.code == 1) {
            val failure = envelope.toException()
            if (failure.sessionExpired) throw failure
            if (envelope.root.has("data") && envelope.data == null) return QzxyDownRateResult(pending = true)
            if (envelope.dataObject()?.boolOrNull("isOwner") != false) throw failure
        }
        val data = if (envelope.code == 307 || envelope.code == 1) {
            envelope.dataObject() ?: return QzxyDownRateResult(isOwner = false)
        } else envelope.deviceData("设备下发状态格式异常") ?: return null
        val orderNo = data.stringOrNull("orderNo")
        val owner = data.boolOrNull("isOwner") ?: if (envelope.code == 307) false else null
        if (orderNo == null && owner != false) throw OnlineException("设备下发结果缺少订单号")
        return QzxyDownRateResult(
            orderNo = orderNo,
            state = data.intOrNull("state"),
            result = data.intOrNull("result"),
            preDeductMoneyRaw = data.doubleOrNull("preDeductMoney"),
            autoDisConSeconds = if (owner == false) data.durationSeconds() else data.intOrNull("autoDisConTime"),
            isOwner = owner,
            remainingSeconds = data.remainingSeconds(),
            consumeDate = data.stringOrNull("consumeDate"),
            deviceSnCode = data.stringOrNull("deviceSnCode") ?: data.stringOrNull("snCode"),
            modeName = data.stringOrNull("xfModelName") ?: data.stringOrNull("modeName"),
        )
    }

    override suspend fun closeOrder(session: QzxySession, snCode: String, orderNo: String): Boolean {
        val envelope = postEnvelope(
            path = "/order/tcpDevice/closeOrder",
            fields = listOf("snCode" to snCode, "orderNo" to orderNo),
            session = session,
        )
        if (envelope.success) return true
        val text = envelope.message.orEmpty()
        if (envelope.code == 307 || text.contains("已在") || text.contains("已关")) return true
        throw envelope.toException()
    }

    override suspend fun consumeResult(session: QzxySession, snCode: String, orderNo: String): QzxyConsumeResult? {
        val envelope = postEnvelope(
            path = "/order/consumeOrder/result/query",
            fields = listOf("snCode" to snCode, "orderNo" to orderNo),
            session = session,
        )
        if (!envelope.success) {
            val exception = envelope.toException()
            if (exception.sessionExpired) throw exception
            return null
        }
        val data = envelope.dataObject() ?: return null
        // consumeMoney is in 厘 (1/1000 yuan) for this endpoint, unlike the bill list.
        val rawMoney = data.doubleOrNull("consumeMoney")
            ?: data.stringOrNull("consumeMoney")?.trim()?.toDoubleOrNull()
        return QzxyConsumeResult(
            amountYuan = (rawMoney ?: 0.0) / 1000.0,
            consumeTime = data.stringOrNull("consumeTime") ?: data.stringOrNull("consumeDate"),
            orderNo = data.stringOrNull("orderNo") ?: orderNo,
            preDeductAfterRaw = data.doubleOrNull("preDeductMoneyAfter"),
            amountConfirmed = rawMoney != null,
        )
    }

    override suspend fun washerModes(session: QzxySession, smallTypeId: Int): List<WasherMode> {
        val envelope = getEnvelope(
            path = "/device/mode/list",
            query = listOf("smallTypeId" to smallTypeId.toString()),
            session = session,
        )
        requireSuccess(envelope)
        return envelope.data.asObjectList()
            .map { parseWasherMode(it, preferTypeId = true) }
            .filter { it.isMain && it.modeId > 0 }
            .distinctBy { it.modeId }
    }

    override suspend fun hairdryerModes(session: QzxySession, device: QzxyDeviceInfo): List<WasherMode> {
        val smallTypeId = device.smallTypeId ?: throw OnlineException("设备缺少小类 ID，无法读取吹风套餐")
        val query = buildList {
            add("smallTypeId" to smallTypeId.toString())
            if (device.deviceId > 0) add("deviceId" to device.deviceId.toString())
        }
        val envelope = getEnvelope(
            path = "/device/mode/list",
            query = query,
            session = session,
        )
        requireSuccess(envelope)
        return envelope.data.asObjectList()
            .map { parseWasherMode(it, preferTypeId = false) }
            .filter { it.isMain && it.modeId > 0 }
            .distinctBy { it.modeId }
    }

    override suspend fun startWasher(
        session: QzxySession,
        device: QzxyDeviceInfo,
        modeId: Int,
    ): WasherStartResponse {
        val envelope = postEnvelope(
            path = "/order/tcpDevice/downRate/modeOrder",
            fields = listOf(
                "snCode" to device.snCode,
                "xfModel" to modeId.toString(),
                "isHaier" to if (device.isHaier) "1" else "0",
            ),
            session = session,
        )
        val data = envelope.dataObject()
        val startData = data?.let {
            WasherStartData(
                orderKey = it.stringOrNull("timeIds") ?: it.stringOrNull("orderNo").orEmpty(),
                isOwner = it.boolOrNull("isOwner") ?: true,
                preDeductMoneyRaw = it.doubleOrNull("perMoney") ?: it.doubleOrNull("preDeductMoney"),
            )
        }
        if (envelope.success) {
            return WasherStartResponse(occupied = false, data = startData, message = envelope.message)
        }
        if (envelope.code == 307) {
            return WasherStartResponse(occupied = true, data = startData, message = envelope.message)
        }
        throw envelope.toException()
    }

    // Some washer replies omit "success" but provide an explicit zero code and data.
    // Never interpret an explicit failure or an unrecognised payload as a free machine.
    private fun Envelope.deviceData(message: String, legacyWasher: Boolean = false): JSONObject? {
        val legacy = legacyWasher && !root.has("success") && root.intOrNull("errorCode") == 0 &&
            root.has("data") && this.message.isNullOrBlank()
        if (code != 0 || (!success && !legacy)) throw toException()
        if (!root.has("data") || (root.has("errorCode") && root.stringOrNull("errorCode")?.toIntOrNull() == null)) {
            throw OnlineException(message)
        }
        if (data == null || (legacyWasher && data is org.json.JSONArray && data.length() == 0)) return null
        return dataObject() ?: throw OnlineException(message)
    }

    override suspend fun washerStatus(session: QzxySession, device: QzxyDeviceInfo): WasherStatus {
        val envelope = postEnvelope(
            path = "/order/tcpDevice/washer/status",
            fields = listOf(
                "snCode" to device.snCode,
                "isHaier" to if (device.isHaier) "1" else "0",
            ),
            session = session,
        )
        if (envelope.code == 307) {
            // A busy reply is authoritative even if data is redacted or carries a stale owner flag.
            // Preserve the legacy successful 307 with evidence of our own running order.
            val data = envelope.dataObject() ?: return WasherStatus(isOwner = false)
            val status = try {
                parseWasherStatus(data)
            } catch (_: OnlineException) {
                null // A contradictory payload cannot turn a 307 into an idle or owned order.
            }
            if (status != null && status.looksActive && (status.isRunning || status.isOtherRunning)) {
                val explicitOwner = data.boolOrNull("isOwner")
                val legacyOrder = envelope.success && status.orderKey.isNotBlank()
                return if (explicitOwner != null || legacyOrder) status else status.copy(isOwner = false)
            }
            return WasherStatus(isOwner = false)
        }
        val payload = envelope.deviceData("洗衣机状态格式异常", legacyWasher = true) ?: return WasherStatus()
        val state = payload.washerOrderState()
        if (state == null && payload.boolOrNull("isOwner") != false) {
            throw OnlineException("洗衣机状态缺少有效标记")
        }
        val status = parseWasherStatus(payload, state)
        // An explicit running state without an order or timer cannot start a personal timer.
        if (!status.looksActive && state == 0) return status.copy(isOwner = false)
        return status
    }

    override suspend fun lastOrderByMac(session: QzxySession, device: QzxyDeviceInfo): WasherLastOrder? {
        val envelope = getEnvelope(
            path = "/order/query/lastOrder/byMac",
            query = listOf(
                "macAddress" to device.macAddress,
                "isHaier" to if (device.isHaier) "1" else "0",
            ),
            session = session,
        )
        val data = envelope.deviceData("设备订单格式异常", legacyWasher = device.category == LifeCategory.WASHER) ?: return null
        if (data.length() == 0) throw OnlineException("设备订单缺少有效标记")
        val sn = data.stringOrNull("deviceSnCode") ?: data.stringOrNull("snCode")
        if (sn != null && sn != device.snCode) throw OnlineException("最近订单与当前设备不匹配")
        return WasherLastOrder(
            orderKey = data.stringOrNull("liquidOrderNo") ?: data.stringOrNull("orderNo")
                ?: data.stringOrNull("timeIds").orEmpty(),
            typeId = data.intOrNull("typeId") ?: data.intOrNull("xfModel") ?: 0,
            typeName = data.stringOrNull("typeName") ?: data.stringOrNull("modeName"),
            priceYuan = (data.doubleOrNull("money") ?: data.doubleOrNull("modeMoney") ?: 0.0) / 1000.0,
            modeTimeSeconds = data.intOrNull("modeTime") ?: 0,
            liquidOrderStatus = data.washerOrderState(),
            remainingSeconds = data.remainingSeconds(),
            liquidOrderStatusDisplay = data.stringOrNull("liquidOrderStatusDisplay") ?: data.stringOrNull("orderStatusDisplay"),
            consumeDate = data.stringOrNull("consumeDate"),
            accountId = data.stringOrNull("accountId") ?: data.stringOrNull("userId"),
            deviceName = data.stringOrNull("deviceName"),
        )
    }

    override suspend fun campusCardInfo(session: QzxySession): QzxyCampusCardInfo? {
        val envelope = getEnvelope("/settlement/campus/userInfo", session = session)
        requireSuccess(envelope)
        return QzxyRechargeProtocol.parseCampusCardInfo(envelope.dataObject())
    }

    override suspend fun rechargeOptions(session: QzxySession): QzxyRechargeOptions {
        val envelope = getEnvelope("/settlement/recharge/pay/mode", session = session)
        requireSuccess(envelope)
        return QzxyRechargeProtocol.parseOptions(envelope.dataObject())
    }

    override suspend fun rechargePackages(session: QzxySession): List<QzxyRechargePackage> {
        val envelope = getEnvelope("/settlement/recharge/package/list", session = session)
        requireSuccess(envelope)
        return QzxyRechargeProtocol.parsePackages(envelope.data)
    }

    override suspend fun createRecharge(
        session: QzxySession,
        channel: QzxyRechargeChannel,
        amount: String,
    ): QzxyRechargeOrder {
        val normalized = QzxyRechargeProtocol.normalizeAmount(amount)
            ?: throw OnlineException("请选择有效的充值金额")
        val signature = QzxyRechargeProtocol.sign(
            loginCode = session.loginCode,
            payWay = channel.payWay,
            rechargeMoney = normalized,
            telPhone = session.telephone,
        )
        val fields = listOf(
            "payWay" to channel.payWay,
            "rechargeMoney" to normalized,
            "signature" to signature,
            "telephone" to session.telephone,
            "telPhone" to session.telephone,
        )
        val path = when (channel) {
            QzxyRechargeChannel.ALIPAY -> "/settlement/alipay/recharge/balance"
            QzxyRechargeChannel.JUHE -> "/settlement/juhe/recharge/balance"
            QzxyRechargeChannel.CAMPUS -> "/settlement/campus/jump/address"
        }
        val envelope = postEnvelope(path, fields = fields, session = session)
        requireSuccess(envelope)
        return QzxyRechargeProtocol.parseOrder(channel, envelope.data)
    }

    override suspend fun bluetoothRateOrder(
        session: QzxySession,
        device: QzxyDeviceInfo,
        state: BleDeviceState,
        xfModel: String,
        signature: String,
    ): BleDownRateData? {
        val fields = listOf(
            "deviceId" to device.deviceId.toString(),
            "macAddress" to QzxyDeviceInfo.normalizeMac(
                device.realMac?.takeIf { it.isNotBlank() } ?: device.macAddress,
            ),
            "macType" to BleSignBuilder.macType(state.devType, state.a1),
            "bigTypeId" to (device.bigTypeId ?: 0).toString(),
            "smallTypeId" to (device.smallTypeId ?: 0).toString(),
            "protocolType" to state.protocolType,
            "randomNumber" to state.randomNumber.lowercase(),
            "xfModel" to xfModel,
            "signature" to signature,
        )
        val envelope = postEnvelope(
            path = "/order/downRate/bluetooth/rateOrder",
            fields = fields,
            session = session,
        )
        requireSuccess(envelope)
        return parseBleDownRateData(envelope.dataObject())
            ?: throw OnlineException("服务端未返回蓝牙费率包")
    }

    override suspend fun bluetoothUploadData(
        session: QzxySession,
        protocolType: String,
        randomNumber: String,
        xfData: String,
        signature: String,
    ): BleUploadResult {
        val fields = listOf(
            "protocolType" to protocolType,
            "randomNumber" to randomNumber.lowercase(),
            "xfData" to xfData.lowercase(),
            "signature" to signature,
        )
        val envelope = postEnvelope(
            path = "/order/upload/bluetooth/data",
            fields = fields,
            session = session,
        )
        if (envelope.code !in UPLOAD_OK_CODES) throw envelope.toException()
        val data = envelope.dataObject()
            ?: return BleUploadResult(
                accepted = false,
                errorCode = envelope.code,
                message = envelope.message ?: "服务端未返回蓝牙结算数据",
            )
        return parseBleUploadResult(
            json = data,
            accepted = true,
            errorCode = envelope.code,
            message = envelope.message,
        )
    }

    override suspend fun bluetoothFailOrder(
        session: QzxySession,
        consumeDate: String,
        signature: String,
    ) {
        val envelope = postEnvelope(
            path = "/order/upload/bluetooth/fail",
            fields = listOf("consumeDate" to consumeDate, "signature" to signature),
            session = session,
        )
        requireSuccess(envelope)
    }

    companion object {
        const val BASE_URL = "https://v3-api.china-qzxy.cn"
        const val CLIENT_VERSION = "6.5.29"
        private const val CONFIG_KEYS =
            "module_list,advertise_type,question_list,service_phone_list," +
                "banner_list_app,activity_list_app,aliCard_popup_config"
        private val UPLOAD_OK_CODES = setOf(0, 206, 209)

        private fun looksLikeSessionExpired(message: String): Boolean {
            val lower = message.lowercase()
            val keywords = listOf(
                "token", "失效", "过期", "未登录", "请重新登录", "重新登录",
                "挤号", "其他设备", "别处", "下线", "登录状态",
            )
            return keywords.any { lower.contains(it) }
        }
    }
}

internal fun parseWasherMode(json: JSONObject, preferTypeId: Boolean = true): WasherMode {
    // Washer mode list: typeId is the order id (xfModel), while modeId may be a different
    // template id. Hairdryer mode list is the opposite: modeId is authoritative.
    val typeId = json.intOrNull("typeId")?.takeIf { it > 0 }
    val modeIdField = json.intOrNull("modeId")?.takeIf { it > 0 }
    val modeId = if (preferTypeId) typeId ?: modeIdField ?: 0 else modeIdField ?: typeId ?: 0
    val name = json.stringOrNull("modeName") ?: json.stringOrNull("typeName") ?: "未命名模式"
    val rawMoney = json.doubleOrNull("modeMoney") ?: json.doubleOrNull("money") ?: 0.0
    val priceYuan = json.doubleOrNull("modeMoneyYuan") ?: (rawMoney / 1000.0)
    val seconds = json.intOrNull("modeTimeQuantity") ?: json.intOrNull("times") ?: 0
    val minutes = json.intOrNull("modeTimeMinute") ?: 0
    val durationSeconds = if (seconds > 0) seconds else minutes * 60
    return WasherMode(
        modeId = modeId,
        name = name,
        priceYuan = priceYuan,
        durationSeconds = durationSeconds,
        description = json.stringOrNull("modeDesc") ?: json.stringOrNull("descname"),
        isMain = (json.intOrNull("positionId") ?: 0) == 0,
    )
}

private fun JSONObject.remainingSeconds(): Int? =
    intOrNull("remainingSeconds") ?: intOrNull("expireTimes") ?: intOrNull("time")

private fun JSONObject.durationSeconds(): Int? =
    intOrNull("autoDisConTime") ?: intOrNull("modeTime") ?: intOrNull("modeTimeQuantity")

/** A missing numeric status is common for both historical and privacy-filtered orders. */
private fun JSONObject.washerOrderState(): Int? {
    val numeric = stringOrNull("liquidOrderStatus")?.let {
        it.toIntOrNull()?.takeIf { value -> value in 0..2 }
            ?: throw OnlineException("洗衣机订单状态码无法识别")
    }
    // Check each alias: a zero in one countdown field must not mask another positive one.
    var running = numeric == 0 || listOf("remainingSeconds", "expireTimes", "time").any { (intOrNull(it) ?: 0) > 0 }
    var ended = numeric == 1 || numeric == 2
    val labels = listOfNotNull(stringOrNull("liquidOrderStatusDisplay"), stringOrNull("orderStatusDisplay"))
    for (label in labels) {
        when (label) {
            "运行中", "使用中", "进行中", "洗衣中", "洗涤中", "漂洗中", "脱水中" -> running = true
            "已完成", "已结束", "已结算", "已取消", "空闲" -> ended = true
        }
    }
    if (running && ended) throw OnlineException("洗衣机订单状态与运行信息不一致")
    if (running) return 0
    if (ended) return numeric ?: 1
    if (labels.isNotEmpty()) throw OnlineException("洗衣机订单状态无法识别")
    return null
}

internal fun parseWasherStatus(json: JSONObject, state: Int? = json.washerOrderState()): WasherStatus {
    val orderKey = json.stringOrNull("timeIds")
        ?: json.stringOrNull("orderNo")
        ?: json.stringOrNull("liquidOrderNo").orEmpty()
    return WasherStatus(
        isOwner = json.boolOrNull("isOwner") ?: true,
        accountId = json.stringOrNull("accountId") ?: json.stringOrNull("userId").orEmpty(),
        modeName = json.stringOrNull("modelName")
            ?: json.stringOrNull("modeName")
            ?: json.stringOrNull("xfModelName"),
        modeTimeSeconds = json.intOrNull("modeTime") ?: 0,
        remainingSeconds = json.remainingSeconds() ?: 0,
        orderKey = orderKey,
        liquidOrderNo = json.stringOrNull("liquidOrderNo"),
        liquidOrderStatus = state ?: 0,
        statusDisplay = json.stringOrNull("liquidOrderStatusDisplay") ?: json.stringOrNull("orderStatusDisplay"),
        preDeductMoneyRaw = json.doubleOrNull("perMoney") ?: json.doubleOrNull("preDeductMoney"),
    )
}
