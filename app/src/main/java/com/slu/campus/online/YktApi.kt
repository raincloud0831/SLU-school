package com.slu.campus.online

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal

/**
 * Protocol constants for the school's "智慧校园一卡通" frontend (ykt.slu.edu.cn:8123).
 * Captured from the real login, balance, channel and recharge flow on 2026-12-20.
 */
object YktDefaults {
    const val SCHOOL_NO = "200116312722"
    const val SCHOOL_NAME = "安徽三联学院"
    const val BASE_URL = "http://ykt.slu.edu.cn:8123/"
    const val PAY_CHANNEL_NAME = "H5_PAY"
    const val WEB_RETURN_URL = "http://ykt.slu.edu.cn:8123/recharge"
}

data class YktSession(
    val token: String,
    val workNo: String,
    val userName: String = "",
    val schoolNo: String = YktDefaults.SCHOOL_NO,
    val schoolName: String = YktDefaults.SCHOOL_NAME,
    val custCode: String = "",
)

/** Balance fields are integer cents exactly as returned by `/api/user/querycardinfo`. */
data class YktBalance(
    val wallet0Cents: Long? = null, // 大钱包
    val wallet1Cents: Long? = null, // 补助钱包
    val wallet2Cents: Long? = null, // 促销钱包
    val amountCents: Long? = null, // raw `amount` field; not used by the official balance dialog
    val cardStatus: Int? = null,
    val cardType: Int? = null,
) {
    val hasAnyValue: Boolean
        get() = wallet0Cents != null || wallet1Cents != null || wallet2Cents != null || amountCents != null
}

data class YktPayChannel(
    val id: Long,
    val schoolNo: String = "",
    val channelName: String,
    val payName: String,
    val iconUrl: String? = null,
    val status: Int = 0,
    val sort: Int = 0,
    val payUrl: String,
) {
    val label: String get() = payName.ifBlank { channelName }

    val isAlipay: Boolean
        get() = channelName.contains("ALI", ignoreCase = true) || payName.contains("支付宝")

    val isWechat: Boolean
        get() = channelName.contains("WEIXIN", ignoreCase = true) ||
            channelName.contains("WECHAT", ignoreCase = true) ||
            channelName.contains("WX", ignoreCase = true) ||
            payName.contains("微信")
}

/** One row of `/api/user/tradeinfolist`. Amounts are signed integer cents: negative = spending, positive = recharge/income. */
data class YktTrade(
    val tradeNo: String = "",
    val desc: String = "",
    val amountCents: Long = 0,
    val tradeTime: String = "",
    val isRecharge: Int? = null,
    val payWay: Int? = null,
    val devName: String = "",
    val remark: String = "",
    val wallet0AfterCents: Long? = null,
)

data class YktTradePage(
    val items: List<YktTrade> = emptyList(),
    val total: Int = 0,
)

data class YktTradeStats(
    val expenseCents: Long = 0,
    val incomeCents: Long = 0,
    val tradeCount: Int = 0,
    val excludedTransferCount: Int = 0,
    val excludedTransferCents: Long = 0,
)

interface YktRemote {
    suspend fun login(schoolNo: String, workNo: String, password: String): YktSession
    suspend fun balance(session: YktSession): YktBalance?
    suspend fun payChannels(session: YktSession): List<YktPayChannel>
    suspend fun createRecharge(session: YktSession, channel: YktPayChannel, amountCents: Long): String
    suspend fun tradeList(session: YktSession, days: Int, pageNum: Int = 1, pageSize: Int = 100): YktTradePage
}

object YktProtocol {
    private val amountPattern = Regex("""\d{1,6}(\.\d{1,2})?""")
    private val payPathPattern = Regex("""/[A-Za-z0-9_\-/]+""")

    /** Normalizes a yuan string to integer cents; returns null for zero/negative/too-precise/absurd input. */
    fun parseAmountCents(raw: String?): Long? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty() || !amountPattern.matches(text)) return null
        val value = text.toBigDecimalOrNull() ?: return null
        if (value <= BigDecimal.ZERO) return null
        return runCatching { value.movePointRight(2).longValueExact() }.getOrNull()?.takeIf { it > 0 && it <= 99_999_999L }
    }

    /** Lets the amount field accept digits with at most one decimal point and two decimal places. */
    fun filterAmountInput(raw: String): String {
        val filtered = buildString {
            var dotSeen = false
            var decimals = 0
            raw.forEach { ch ->
                when {
                    ch.isDigit() -> {
                        if (dotSeen) {
                            if (decimals < 2) {
                                append(ch)
                                decimals++
                            }
                        } else if (length < 6) {
                            append(ch)
                        }
                    }
                    ch == '.' && !dotSeen -> {
                        append('.')
                        dotSeen = true
                    }
                }
            }
        }
        return if (filtered.startsWith(".")) "0$filtered" else filtered
    }

    fun parseLogin(data: Any?): YktSession? {
        val obj = data as? JSONObject ?: return null
        val token = obj.stringOrNull("token") ?: return null
        val workNo = obj.stringOrNull("work_no").orEmpty()
        return YktSession(
            token = token,
            workNo = workNo,
            userName = obj.stringOrNull("user_name").orEmpty(),
            schoolNo = obj.stringOrNull("school_no") ?: YktDefaults.SCHOOL_NO,
            schoolName = obj.stringOrNull("school_name")?.takeIf { it.isNotBlank() } ?: YktDefaults.SCHOOL_NAME,
            custCode = obj.stringOrNull("cust_code").orEmpty(),
        )
    }

    fun parseBalance(data: Any?): YktBalance? {
        val obj = data as? JSONObject ?: return null
        val balance = YktBalance(
            wallet0Cents = centsOrNull(obj, "wallet0_amount"),
            wallet1Cents = centsOrNull(obj, "wallet1_amount"),
            wallet2Cents = centsOrNull(obj, "wallet2_amount"),
            amountCents = centsOrNull(obj, "amount"),
            cardStatus = obj.intOrNull("card_status"),
            cardType = obj.intOrNull("card_type"),
        )
        return balance.takeIf { it.hasAnyValue }
    }

    fun parseChannels(data: Any?): List<YktPayChannel> {
        val array: JSONArray? = when (data) {
            is JSONArray -> data
            is JSONObject -> data.optJSONArray("list") ?: data.optJSONArray("data") ?: data.optJSONArray("records")
            else -> null
        }
        return array?.objects().orEmpty().mapNotNull { obj ->
            val channelName = obj.stringOrNull("channelName") ?: return@mapNotNull null
            val payUrl = obj.stringOrNull("payUrl") ?: return@mapNotNull null
            if (validatePayPath(payUrl) == null) return@mapNotNull null
            YktPayChannel(
                id = obj.long("id"),
                schoolNo = obj.stringOrNull("schoolNo").orEmpty(),
                channelName = channelName,
                payName = obj.stringOrNull("payName")?.takeIf { it.isNotBlank() } ?: channelName,
                iconUrl = obj.stringOrNull("iconUrl"),
                status = obj.int("status", 0),
                sort = obj.int("sort", 0),
                payUrl = payUrl,
            )
        }.distinctBy { it.channelName }.sortedWith(compareBy<YktPayChannel>({ it.sort }, { it.id }))
    }

    /** A channel-supplied pay path must stay a relative path under `/api` (never an arbitrary host). */
    fun validatePayPath(raw: String?): String? {
        val path = raw?.trim().orEmpty()
        if (path.startsWith("//") || !payPathPattern.matches(path) || path.contains("..")) return null
        return path
    }

    /**
     * `/api/bocGateway/recharge` returns the official payment URL as `data`.
     * It is opened inside the app's payment WebView, so only HTTPS URLs are accepted.
     */
    fun parsePayUrl(data: Any?): String {
        val raw = (data as? String)?.trim().orEmpty()
        val parsed = raw.toHttpUrlOrNull() ?: throw OnlineException("学校充值接口返回的支付地址无效")
        if (parsed.scheme != "https") throw OnlineException("学校充值接口返回的支付地址不是 HTTPS")
        return raw
    }

    /** Hosts reachable in the school's official payment chain; any other host is handed to the browser. */
    fun isAllowedPaymentHost(host: String?): Boolean {
        val value = host?.lowercase()?.trimEnd('.') ?: return false
        if (value.isEmpty()) return false
        return listOf("slu.edu.cn", "ahrcu.com", "95516.com", "unionpay.com", "chinaunionpay.com").any { domain ->
            value == domain || value.endsWith(".$domain")
        }
    }

    /** The 安徽农金云缴费 SPA; its Ionic layout needs the WebView compatibility fix in YktScreen. */
    fun isYunpayHost(host: String?): Boolean = host?.trim()?.lowercase() == "yunpay.ahrcu.com"

    /** Only the SPA shell is GET-safe to auto-reload after a stalled first load (never POST payment intermediates). */
    fun isYunpayShellUrl(url: String?): Boolean {
        val parsed = url?.toHttpUrlOrNull() ?: return false
        return isYunpayHost(parsed.host) && parsed.encodedPath.startsWith("/app/index.html")
    }

    fun parseTradePage(data: Any?): YktTradePage {
        val obj = data as? JSONObject ?: return YktTradePage()
        val array = obj.optJSONArray("list") ?: obj.optJSONArray("records") ?: JSONArray()
        val items = array.objects().map { item ->
            YktTrade(
                tradeNo = item.stringOrNull("trade_no") ?: item.stringOrNull("tradeNo") ?: item.stringOrNull("id").orEmpty(),
                desc = item.stringOrNull("desc") ?: item.stringOrNull("trade_desc") ?: item.stringOrNull("tradeDesc") ?: "一卡通交易",
                amountCents = centsOrNull(item, "trade_amount") ?: centsOrNull(item, "tradeAmount") ?: 0L,
                tradeTime = item.stringOrNull("trade_time") ?: item.stringOrNull("tradeTime") ?: item.stringOrNull("create_time").orEmpty(),
                isRecharge = item.intOrNull("is_recharge") ?: item.intOrNull("isRecharge"),
                payWay = item.intOrNull("pay_way") ?: item.intOrNull("payWay"),
                devName = item.stringOrNull("dev_name") ?: item.stringOrNull("devName").orEmpty(),
                remark = item.stringOrNull("remark").orEmpty(),
                wallet0AfterCents = centsOrNull(item, "wallet0_amount_after"),
            )
        }
        val total = obj.intOrNull("all_count") ?: obj.intOrNull("total") ?: obj.intOrNull("count") ?: items.size
        return YktTradePage(items = items, total = total.coerceAtLeast(items.size))
    }

    /**
     * True when a one-card debit is a transfer into the shower/water wallet ("用水支出"),
     * which should be excluded from expense totals to avoid double-counting with Quzhi water bills.
     */
    fun isWaterWalletTransfer(trade: YktTrade): Boolean {
        if (trade.amountCents >= 0) return false
        val text = "${trade.desc} ${trade.devName} ${trade.remark}"
        return text.contains("用水支出")
    }

    fun summarizeTrades(items: List<YktTrade>): YktTradeStats {
        var expense = 0L
        var income = 0L
        var excludedCount = 0
        var excludedCents = 0L
        items.forEach { trade ->
            when {
                isWaterWalletTransfer(trade) -> {
                    excludedCount += 1
                    excludedCents += -trade.amountCents
                }
                trade.amountCents < 0 -> expense += -trade.amountCents
                trade.amountCents > 0 -> income += trade.amountCents
            }
        }
        return YktTradeStats(
            expenseCents = expense,
            incomeCents = income,
            tradeCount = items.size,
            excludedTransferCount = excludedCount,
            excludedTransferCents = excludedCents,
        )
    }

    /** Mirrors the pay_way labels used by the school's bill detail page. */
    fun tradeMethodLabel(isRecharge: Int?, payWay: Int?): String {
        val way = payWay ?: return ""
        return when (isRecharge) {
            0 -> when (way) {
                1 -> "刷卡"
                2 -> "扫码"
                3 -> "刷脸"
                4 -> "平台代扣费"
                else -> "其他"
            }
            1 -> when (way) {
                1 -> "现金"
                2 -> "支付宝主扫"
                3 -> "支付宝被扫"
                4, 5 -> "微信充值"
                6 -> "银联主扫"
                7 -> "银联被扫"
                8 -> "银行卡"
                else -> "其他"
            }
            3 -> when (way) {
                0 -> "现金"
                1 -> "刷卡"
                2 -> "扫码"
                else -> "其他"
            }
            else -> ""
        }
    }

    private fun centsOrNull(obj: JSONObject, key: String): Long? {
        if (!obj.has(key) || obj.isNull(key)) return null
        return when (val value = obj.opt(key)) {
            is Number -> value.toLong()
            is String -> value.trim().toBigDecimalOrNull()?.toLong()
            else -> null
        }
    }
}

class YktApi(
    baseUrl: String = YktDefaults.BASE_URL,
) : YktRemote {

    private val root = baseUrl.trimEnd('/').toHttpUrlOrNull()
        ?: throw IllegalArgumentException("Invalid YKT base url")
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    private class Envelope(val root: JSONObject) {
        val code: Int = root.intOrNull("code") ?: -1
        val message: String? = root.stringOrNull("msg")
        val data: Any? = if (root.has("data") && !root.isNull("data")) root.opt("data") else null
        val ok: Boolean get() = code == 200

        fun toException(fallback: String): OnlineException {
            val expired = code == 300 || code == 401 || code == 403
            return OnlineException(
                message?.takeIf { it.isNotBlank() } ?: fallback,
                code = code,
                sessionExpired = expired,
            )
        }
    }

    private fun endpoint(path: String): String =
        root.newBuilder().addPathSegments(path.trimStart('/')).build().toString()

    private fun authPayload(token: String, data: JSONObject? = null): JSONObject = JSONObject().apply {
        put("appid", "")
        put("from", 4)
        if (data != null) put("data", data)
        put("token", token)
    }

    private suspend fun post(path: String, payload: JSONObject, fallbackError: String): Envelope {
        val origin = "${root.scheme}://${root.host}:${root.port}"
        val request = Request.Builder()
            .url(endpoint(path))
            .post(payload.toString().toRequestBody(jsonType))
            .header("Accept", "application/json, text/plain, */*")
            .header("Content-Type", "application/json")
            .header("Origin", origin)
            .header("Referer", "$origin/")
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/159.0.0.0 Mobile Safari/537.36",
            )
            .build()
        val raw = Http.execute(request)
        val json = runCatching { JSONObject(raw) }.getOrElse {
            throw OnlineException("一卡通服务返回了无法解析的数据")
        }
        val envelope = Envelope(json)
        if (!envelope.ok) throw envelope.toException(fallbackError)
        return envelope
    }

    override suspend fun login(schoolNo: String, workNo: String, password: String): YktSession {
        val payload = JSONObject().apply {
            put("appid", "")
            put("from", 4)
            put(
                "data",
                JSONObject()
                    .put("school_no", schoolNo)
                    .put("work_no", workNo)
                    .put("password", password),
            )
            put("token", "")
        }
        val envelope = post("api/user/login", payload, "登录失败，请检查学号和密码")
        return YktProtocol.parseLogin(envelope.data)
            ?: throw OnlineException("登录返回缺少一卡通令牌")
    }

    override suspend fun balance(session: YktSession): YktBalance? {
        val envelope = post("api/user/querycardinfo", authPayload(session.token), "一卡通余额查询失败")
        return YktProtocol.parseBalance(envelope.data)
    }

    override suspend fun payChannels(session: YktSession): List<YktPayChannel> {
        val data = JSONObject().put("channelName", YktDefaults.PAY_CHANNEL_NAME)
        val envelope = post(
            "api/payChannel/getChannelListByChannelName",
            authPayload(session.token, data),
            "读取一卡通充值方式失败",
        )
        return YktProtocol.parseChannels(envelope.data)
    }

    override suspend fun createRecharge(
        session: YktSession,
        channel: YktPayChannel,
        amountCents: Long,
    ): String {
        if (amountCents <= 0) throw OnlineException("充值金额无效")
        val payPath = YktProtocol.validatePayPath(channel.payUrl)
            ?: throw OnlineException("学校下发的充值通道配置无效")
        val data = JSONObject().apply {
            put("amount", amountCents)
            put("openId", JSONObject.NULL)
            put("webReturnUrl", endpoint("recharge"))
        }
        val envelope = post("api$payPath", authPayload(session.token, data), "创建一卡通充值订单失败")
        return YktProtocol.parsePayUrl(envelope.data)
    }

    override suspend fun tradeList(session: YktSession, days: Int, pageNum: Int, pageSize: Int): YktTradePage {
        val data = JSONObject().apply {
            put("pageNum", pageNum.coerceAtLeast(1))
            put("pageSize", pageSize.coerceIn(1, 100))
            put("day_num", days.coerceIn(1, 365).toString())
        }
        val envelope = post("api/user/tradeinfolist", authPayload(session.token, data), "查询一卡通账单失败")
        return YktProtocol.parseTradePage(envelope.data)
    }
}
