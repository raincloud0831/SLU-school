package com.slu.campus.online

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal

enum class QzxyRechargeChannel(val payWay: String, val label: String) {
    CAMPUS("36", "校园卡"),
    ALIPAY("2", "支付宝"),
    JUHE("26", "聚合收银台"),
    ;

    companion object {
        /** Preserve the display order above so schools with campus card enabled default to it. */
        fun fromPayWays(payWays: List<String>?): List<QzxyRechargeChannel> {
            if (payWays.isNullOrEmpty()) return emptyList()
            val enabled = payWays.map { it.trim() }.toSet()
            return entries.filter { it.payWay in enabled }
        }
    }
}

data class QzxyRechargeOptions(
    val payWays: List<String> = emptyList(),
    val notice: String? = null,
) {
    val channels: List<QzxyRechargeChannel> get() = QzxyRechargeChannel.fromPayWays(payWays)
}

data class QzxyRechargePackage(
    val typeId: Long,
    val amount: String,
    val givenMoney: Double = 0.0,
) {
    val amountYuan: Double get() = amount.toDoubleOrNull() ?: 0.0
}

data class QzxyCampusCardInfo(
    val studentNumber: String = "",
    val studentName: String = "",
    val amountYuan: Double? = null,
    val signStatus: Int = 0,
) {
    val signed: Boolean get() = signStatus == 1
    val hasAmount: Boolean get() = amountYuan != null
}

sealed interface QzxyRechargeOrder {
    data class Alipay(val orderInfo: String) : QzxyRechargeOrder
    data class Browser(val url: String, val channel: QzxyRechargeChannel) : QzxyRechargeOrder
}

enum class QzxyAlipayResult(val notice: String) {
    SUCCESS("支付宝支付成功，正在刷新余额"),
    PROCESSING("支付处理中，请稍后刷新余额确认到账"),
    CANCELLED("已取消支付"),
    NETWORK_ERROR("网络异常，支付结果尚未确认，请刷新余额核实"),
    FAILED("支付未完成，可查看支付宝账单后重试"),
    REPEAT("重复的支付请求，请先刷新余额确认是否到账"),
    UNKNOWN("支付结果尚未确认，请刷新余额或查看支付宝账单"),
    ;

    companion object {
        fun fromCode(code: String?): QzxyAlipayResult = when (code?.trim()) {
            "9000" -> SUCCESS
            "8000" -> PROCESSING
            "6001" -> CANCELLED
            "6002" -> NETWORK_ERROR
            "4000" -> FAILED
            "5000" -> REPEAT
            else -> UNKNOWN
        }
    }
}

/**
 * Pure recharge protocol helpers. The endpoints and signing scheme are taken from
 * the public Muguang (MIT) / LinYu client notes for Quzhi Campus v3.
 */
object QzxyRechargeProtocol {
    const val SIGN_SUFFIX = "sign-kailu="
    private val amountPattern = Regex("""\d{1,7}(\.\d{1,2})?""")
    private val minAmount = BigDecimal("0.01")
    private val maxAmount = BigDecimal("10000")

    fun normalizeAmount(raw: String?): String? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty() || !amountPattern.matches(text)) return null
        val value = text.toBigDecimalOrNull() ?: return null
        if (value < minAmount || value > maxAmount) return null
        return value.stripTrailingZeros().toPlainString()
    }

    /**
     * signature = md5(sorted "key+value" of loginCode/payWay/rechargeMoney/telPhone + "sign-kailu=")
     * Only those four fields take part, even though the request also carries the auth fields.
     */
    fun sign(loginCode: String, payWay: String, rechargeMoney: String, telPhone: String): String {
        val signed = sortedMapOf(
            "loginCode" to loginCode,
            "payWay" to payWay,
            "rechargeMoney" to rechargeMoney,
            "telPhone" to telPhone,
        )
        val raw = signed.entries.joinToString("") { it.key + it.value } + SIGN_SUFFIX
        return md5Hex(raw)
    }

    fun parseOptions(data: JSONObject?): QzxyRechargeOptions {
        val ways = data?.optJSONArray("payWay")?.let { array ->
            (0 until array.length()).mapNotNull { index ->
                when (val value = array.opt(index)) {
                    null, JSONObject.NULL -> null
                    is String -> value.trim().takeIf { it.isNotEmpty() }
                    is Number -> value.toInt().toString()
                    else -> value.toString().trim().takeIf { it.isNotEmpty() }
                }
            }
        }.orEmpty()
        val notice = (data?.opt("noSaveMessage") as? String)?.trim()?.takeIf { it.isNotEmpty() }
        return QzxyRechargeOptions(payWays = ways, notice = notice)
    }

    fun parsePackages(data: Any?): List<QzxyRechargePackage> {
        val array: JSONArray = when (data) {
            is JSONArray -> data
            is JSONObject -> data.optJSONArray("data") ?: JSONArray()
            else -> JSONArray()
        }
        return (0 until array.length()).mapNotNull { index ->
            val row = array.optJSONObject(index) ?: return@mapNotNull null
            val typeId = row.longOrNull("typeId") ?: row.longOrNull("id") ?: return@mapNotNull null
            val amount = normalizeAmount(row.stringOrNull("amount")) ?: return@mapNotNull null
            val given = row.doubleOrNull("givenMoney")
                ?: normalizeAmount(row.stringOrNull("givenMoney"))?.toDoubleOrNull()
                ?: 0.0
            QzxyRechargePackage(typeId = typeId, amount = amount, givenMoney = given)
        }.distinctBy { it.typeId }
    }

    fun parseCampusCardInfo(data: JSONObject?): QzxyCampusCardInfo? {
        if (data == null) return null
        val studentNumber = data.stringOrNull("studentNumber")
            ?: data.stringOrNull("idCardNumber").orEmpty()
        val studentName = data.stringOrNull("studentName")
            ?: data.stringOrNull("name").orEmpty()
        val amount = data.doubleOrNull("amount")
            ?: data.stringOrNull("amount")?.toDoubleOrNull()
        return QzxyCampusCardInfo(
            studentNumber = studentNumber,
            studentName = studentName,
            amountYuan = amount,
            signStatus = data.intOrNull("signStatus") ?: 0,
        )
    }

    fun parseOrder(
        channel: QzxyRechargeChannel,
        data: Any?,
    ): QzxyRechargeOrder {
        if (channel == QzxyRechargeChannel.ALIPAY) {
            val info = when (data) {
                is String -> data
                is JSONObject -> data.stringOrNull("orderInfo")
                else -> null
            }?.trim().orEmpty()
            if (info.isEmpty()) throw OnlineException("服务端未返回支付宝订单，请稍后再试")
            if (info.startsWith("http", ignoreCase = true) || !info.contains("sign=")) {
                throw OnlineException("服务端返回的支付宝订单无效，已停止拉起支付")
            }
            return QzxyRechargeOrder.Alipay(info)
        }
        val candidateKeys = if (channel == QzxyRechargeChannel.CAMPUS) {
            listOf("campusRechargeUrl", "rechargeUrl", "cashierUrl", "payUrl", "url", "jumpUrl", "h5Url")
        } else {
            listOf("cashierUrl", "payUrl", "url", "jumpUrl", "h5Url")
        }
        val url = when (data) {
            is String -> data.trim()
            is JSONObject -> candidateKeys.firstNotNullOfOrNull { key ->
                data.stringOrNull(key)?.trim()?.takeIf { it.isNotEmpty() }
            }
            else -> null
        }.orEmpty()
        if (url.isEmpty() || !url.startsWith("http://", ignoreCase = true) &&
            !url.startsWith("https://", ignoreCase = true)
        ) {
            throw OnlineException("服务端未返回有效的充值页面地址，请稍后再试")
        }
        return QzxyRechargeOrder.Browser(url = url, channel = channel)
    }
}
