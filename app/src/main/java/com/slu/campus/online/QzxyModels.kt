package com.slu.campus.online

import org.json.JSONObject
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil

enum class LifeCategory(val label: String) {
    SHOWER("洗澡"),
    DRINKING("喝水"),
    WASHER("洗衣"),
    HAIR_DRYER("吹风"),
}

data class QzxySession(
    val loginCode: String,
    val userId: String,
    val accountId: String,
    val projectId: String,
    val telephone: String,
    val name: String = "",
    val schoolName: String = "",
)

data class QzxyProject(
    val projectId: String,
    val projectName: String,
    val description: String = "",
    val groupId: String? = null,
) {
    val displayName: String get() = projectName.ifBlank { "项目 $projectId" }
}

data class QzxyProjectSwitchResult(
    val session: QzxySession,
    val projectName: String = "",
)

fun parseQzxyProjects(data: Any?): List<QzxyProject> =
    data.asObjectList().mapNotNull { row ->
        val id = row.stringOrNull("projectId") ?: row.stringOrNull("id") ?: return@mapNotNull null
        if (id.isBlank() || id == "0") return@mapNotNull null
        QzxyProject(
            projectId = id,
            projectName = (row.stringOrNull("projectName") ?: row.stringOrNull("name").orEmpty()).trim(),
            description = (row.stringOrNull("projectDescript")
                ?: row.stringOrNull("projectDescription")
                ?: row.stringOrNull("description").orEmpty()).trim(),
            groupId = row.stringOrNull("groupId"),
        )
    }.distinctBy { it.projectId }

data class QzxyWallet(
    val balance: Double,
    /** Basic (top-up) part of the Quzhi life wallet in yuan; null when the server omitted it. */
    val basicMoney: Double? = null,
    /** Bonus part of the Quzhi life wallet in yuan; null when the server omitted it. */
    val givenMoney: Double? = null,
)

private fun JSONObject.yuanNumber(vararg keys: String): Double? {
    for (key in keys) {
        val value = opt(key) ?: continue
        if (value == JSONObject.NULL) continue
        val parsed = when (value) {
            is Number -> value.toDouble()
            is String -> value.trim().removePrefix("¥").replace(",", "").toDoubleOrNull()
            else -> null
        }
        if (parsed != null && parsed.isFinite()) return parsed
    }
    return null
}

/**
 * Parses `/account/wallet`.
 *
 * The vendor mixes units across endpoints/schools:
 * - `accountRealMoneyStr` / `accountGivenMoneyStr` (and similar string fields) are in yuan.
 * - Numeric `accountRealMoney` / `accountGivenMoney` are in milli-yuan (厘), as used by the
 *   reference clients' balance parser. Some mock/legacy payloads put yuan in those numeric fields;
 *   when `money` is present we detect that case so a correct total is not scaled down by 1000.
 * - `money` / `balance` is the total life-wallet balance in yuan.
 */
fun parseQzxyWallet(data: JSONObject): QzxyWallet {
    val total = data.yuanNumber("money", "balance")
    val basicStr = data.yuanNumber(
        "accountRealMoneyStr",
        "accountMoneyStr",
        "balanceMoneyStr",
        "realMoneyStr",
        "basicMoneyStr",
    )
    val givenStr = data.yuanNumber(
        "accountGivenMoneyStr",
        "givenMoneyStr",
        "accountGivenStr",
    )
    val basicRaw = if (basicStr == null) {
        data.doubleOrNull("accountRealMoney") ?: data.doubleOrNull("accountMoney")
    } else {
        null
    }
    val givenRaw = if (givenStr == null) {
        data.doubleOrNull("accountGivenMoney") ?: data.doubleOrNull("givenMoney")
    } else {
        null
    }
    var basic = basicStr ?: basicRaw
    var given = givenStr ?: givenRaw
    val hasRawNumeric = (basicStr == null && basicRaw != null) || (givenStr == null && givenRaw != null)
    if (hasRawNumeric) {
        val rawSum = (basicRaw ?: 0.0) + (givenRaw ?: 0.0)
        val looksLikeYuan = total != null &&
            kotlin.math.abs(rawSum - total) <= 0.02 &&
            kotlin.math.abs(rawSum / 1000.0 - total) > 0.02
        if (!looksLikeYuan) {
            if (basicStr == null && basicRaw != null) basic = basicRaw / 1000.0
            if (givenStr == null && givenRaw != null) given = givenRaw / 1000.0
        }
    }
    val balance = total ?: if (basic != null || given != null) {
        (basic ?: 0.0) + (given ?: 0.0)
    } else {
        null
    } ?: throw OnlineException("余额响应缺少数据")
    return QzxyWallet(
        balance = balance,
        basicMoney = basic,
        givenMoney = given,
    )
}

data class QzxyAccountInfo(
    val name: String? = null,
    val studentNumber: String? = null,
    val telephone: String? = null,
    val schoolName: String? = null,
)

data class QzxyBill(
    val orderId: String,
    val orderNo: String = "",
    val consumeDate: String = "",
    val amountYuan: Double = 0.0,
    val description: String = "",
    val deviceTypeName: String = "",
    val deviceDescription: String = "",
) {
    val displayDescription: String
        get() = description.substringAfter(":", description).ifBlank { description }.trim()

    val category: LifeCategory?
        get() {
            val text = "$description $deviceTypeName $deviceDescription"
            return when {
                text.contains("洗衣") || text.contains("洗烘") -> LifeCategory.WASHER
                text.contains("吹风") || text.contains("烘手") -> LifeCategory.HAIR_DRYER
                QzxyDeviceInfo.looksLikeDrinkingWater(text) -> LifeCategory.DRINKING
                else -> LifeCategory.SHOWER
            }
        }
}

data class QzxyDeviceInfo(
    /** Normalised 12-character uppercase hex MAC without colons. */
    val macAddress: String,
    val snCode: String,
    val deviceId: Long = 0L,
    val deviceName: String,
    val bigTypeId: Int? = null,
    val bigTypeName: String? = null,
    val smallTypeId: Int? = null,
    val smallTypeName: String? = null,
    val withholdMoney: Double = 0.0,
    val onlineStatusId: Int = 1,
    val projectId: String? = null,
    val isBle: Boolean? = null,
    val devTypeStatus: Int? = null,
    val communicationTypeId: Int? = null,
    /** Address returned by the server for Bluetooth connection (if any). */
    val realMac: String? = null,
    /** null = follow server hint, true = force Bluetooth, false = force cloud. */
    val blePreference: Boolean? = null,
) {
    val isDrinkingWater: Boolean
        get() = bigTypeId == 5 || bigTypeName?.contains("饮") == true || looksLikeDrinkingWater(deviceName)

    val isWasher: Boolean
        get() = bigTypeId == 6 || deviceName.contains("洗衣机") || deviceName.contains("洗烘")

    val isHairDryer: Boolean
        get() = bigTypeId == 7 || deviceName.contains("吹风") || deviceName.contains("烘手")

    val category: LifeCategory?
        get() = when {
            isWasher -> LifeCategory.WASHER
            isDrinkingWater -> LifeCategory.DRINKING
            isHairDryer -> LifeCategory.HAIR_DRYER
            else -> LifeCategory.SHOWER
        }

    val isHaier: Boolean
        get() = (devTypeStatus ?: communicationTypeId) == 7

    val needsBluetoothControl: Boolean
        get() = isBle == true

    /** Showers can use either the cloud channel or direct BLE; the user may override the hint. */
    val shouldUseBluetooth: Boolean
        get() = category == LifeCategory.SHOWER &&
            (blePreference ?: (isBle == true || !realMac.isNullOrBlank()))

    val bluetoothAddress: String
        get() = realMac?.takeIf { it.isNotBlank() }?.let(::normalizeMac)
            ?: macAddress

    val isOnline: Boolean
        get() = onlineStatusId != 0

    val displayName: String
        get() = formatDeviceName(deviceName)

    val typeLabel: String
        get() = when (category) {
            LifeCategory.SHOWER -> if (deviceName.startsWith("洗手台")) "洗手台热水器" else "淋浴热水器"
            LifeCategory.DRINKING -> if (deviceName.contains("热") || deviceName.contains("开")) "直饮水机 · 热水" else "直饮水机"
            LifeCategory.WASHER -> "洗衣机"
            LifeCategory.HAIR_DRYER -> "吹风机"
            null -> "暂不支持的设备"
        }

    fun normalizedForProject(projectId: String?): QzxyDeviceInfo = copy(
        projectId = projectId?.takeIf { it.isNotBlank() && it != "0" },
    )

    fun belongsToProject(projectId: String): Boolean =
        this.projectId.isNullOrBlank() || this.projectId == projectId

    companion object {
        private val DRINKING_KEYWORDS = listOf("饮水", "直饮", "开水机", "开水器", "冷水")
        private val NAME_PREFIX_REGEXES = listOf(
            Regex("^热水[器表变][- ]*"),
            Regex("^直饮[- ]*(开水|冷水|热水|温水)[- ]*"),
            Regex("^(开水|冷水|温水)[- ]*"),
            Regex("^(平衡|直饮水?机?)[- ]*"),
            Regex("^洗手台\\d*[- ]*"),
            Regex("^洗衣机[- ]+"),
            Regex("^洗烘机[- ]+"),
            Regex("^吹风机[- ]+"),
        )
        private val MULTI_SPACE_REGEX = Regex("\\s+")

        fun normalizeMac(raw: String): String =
            raw.replace(":", "").replace("-", "").replace(" ", "").uppercase(Locale.US)

        fun looksLikeDrinkingWater(text: String): Boolean =
            DRINKING_KEYWORDS.any { text.contains(it) }

        fun formatDeviceName(rawName: String): String {
            val cleaned = rawName.trim()
            var name = cleaned
            for (pattern in NAME_PREFIX_REGEXES) {
                name = name.replace(pattern, "")
            }
            name = name.trim().replace("-", " ").replace(MULTI_SPACE_REGEX, " ").trim()
            return name.ifBlank { cleaned }
        }
    }
}

data class QzxyUsingOrder(
    val orderNo: String? = null,
    val state: Int? = null,
    val snCode: String? = null,
    val isOwner: Boolean? = null,
    val preDeductMoneyRaw: Double? = null,
    val remainingSeconds: Int? = null,
    val durationSeconds: Int? = null,
    val consumeDate: String? = null,
)

data class QzxyDownRateResult(
    val orderNo: String? = null,
    val state: Int? = null,
    val result: Int? = null,
    val preDeductMoneyRaw: Double? = null,
    val autoDisConSeconds: Int? = null,
    val consumeDate: String? = null,
    val deviceSnCode: String? = null,
    val modeName: String? = null,
    val isOwner: Boolean? = null,
    val remainingSeconds: Int? = null,
    val pending: Boolean = false,
)

data class QzxyConsumeResult(
    val amountYuan: Double,
    val consumeTime: String? = null,
    val orderNo: String? = null,
    val preDeductAfterRaw: Double? = null,
    /** False when the server omitted consumeMoney instead of explicitly settling at zero. */
    val amountConfirmed: Boolean = true,
)

enum class WasherStage {
    IDLE,
    RUNNING,
    UNKNOWN,
}

data class WasherMode(
    val modeId: Int,
    val name: String,
    val priceYuan: Double,
    val durationSeconds: Int = 0,
    val description: String? = null,
    val isMain: Boolean = true,
) {
    val durationMinutes: Int get() = if (durationSeconds > 0) ceil(durationSeconds / 60.0).toInt() else 0
}

data class HairdryerOrder(
    val orderNo: String = "",
    val modeName: String = "",
    val modeId: Int = 0,
    val modeTimeSeconds: Int = 0,
    val priceYuan: Double = 0.0,
    val preDeductMoneyRaw: Double? = null,
    /** Local time when this app confirmed the start; null when restored from a server refresh. */
    val startedAtMs: Long? = null,
    val refreshedAtMs: Long? = null,
    val confirmed: Boolean = true,
    /** Explicit ownership flag; non-owner orders must never be treated as controllable own orders. */
    val isOwner: Boolean = true,
    /** Device serial number this order belongs to, verified before stopping. */
    val deviceSnCode: String = "",
) {
    val isActive: Boolean
        get() = isOwner && (orderNo.isNotBlank() || !confirmed || modeTimeSeconds > 0)

    val hasReliableEndTime: Boolean
        get() = startedAtMs != null && modeTimeSeconds > 0

    fun remainingSeconds(nowMs: Long): Int {
        if (modeTimeSeconds <= 0) return 0
        val base = startedAtMs ?: refreshedAtMs ?: return modeTimeSeconds
        val elapsed = ((nowMs - base) / 1000L).coerceAtLeast(0L)
        return (modeTimeSeconds - elapsed).coerceAtLeast(0L).toInt()
    }
}

data class WasherStartData(
    val orderKey: String = "",
    val isOwner: Boolean = true,
    val preDeductMoneyRaw: Double? = null,
)

data class WasherStartResponse(
    val occupied: Boolean,
    val data: WasherStartData?,
    val message: String?,
)

data class WasherStatus(
    val isOwner: Boolean = true,
    /** Account that owns the active order when the server exposes it; empty when omitted. */
    val accountId: String = "",
    val modeName: String? = null,
    val modeTimeSeconds: Int = 0,
    val remainingSeconds: Int = 0,
    val orderKey: String = "",
    val liquidOrderNo: String? = null,
    /** 0 = running, 1 = finished, 2 = error (as used by the official client). */
    val liquidOrderStatus: Int = 0,
    val statusDisplay: String? = null,
    val preDeductMoneyRaw: Double? = null,
) {
    val looksActive: Boolean
        get() = orderKey.isNotBlank() || remainingSeconds > 0 || modeTimeSeconds > 0

    val stageText: String
        get() = statusDisplay?.takeIf { it.isNotBlank() }
            ?: modeName?.takeIf { it.isNotBlank() }
            ?: "设备运行中"

    val isRunning: Boolean
        get() = isOwner && looksActive && liquidOrderStatus != 1 && liquidOrderStatus != 2

    /** The occupied response may omit both the other user's order ID and the countdown. */
    val isOtherRunning: Boolean
        get() = !isOwner && liquidOrderStatus != 1 && liquidOrderStatus != 2
}

data class WasherLastOrder(
    val orderKey: String = "",
    val typeId: Int = 0,
    val typeName: String? = null,
    val priceYuan: Double = 0.0,
    val modeTimeSeconds: Int = 0,
    val liquidOrderStatus: Int? = null,
    val liquidOrderStatusDisplay: String? = null,
    val consumeDate: String? = null,
    val accountId: String? = null,
    val deviceName: String? = null,
    val remainingSeconds: Int? = null,
) {
    // The device endpoint may redact identifiers of another user's order.
    val isRunning: Boolean get() = liquidOrderStatus == 0
    val isFinished: Boolean get() = liquidOrderStatus == 1 || liquidOrderStatus == 2

    val stageText: String
        get() = liquidOrderStatusDisplay?.takeIf { it.isNotBlank() }
            ?: typeName?.takeIf { it.isNotBlank() }
            ?: "设备运行中"

    fun estimateRemainingSeconds(nowMs: Long): Int {
        if (modeTimeSeconds <= 0) return 0
        val startMs = parseServerTimeMs(consumeDate) ?: return 0
        val elapsed = ((nowMs - startMs) / 1000L).toInt().coerceAtLeast(0)
        return (modeTimeSeconds - elapsed).coerceAtLeast(0)
    }

    /**
     * Some devices return their latest historical order with null status fields. A missing
     * status stays unknown while the programme could still be running; only after the whole
     * programme plus a generous grace window can the record be treated as finished.
     */
    fun isClearlyHistorical(nowMs: Long): Boolean {
        if (liquidOrderStatus != null || modeTimeSeconds <= 0) return false
        val startMs = parseServerTimeMs(consumeDate) ?: return false
        return nowMs - startMs > (modeTimeSeconds + WASHER_HISTORICAL_GRACE_SECONDS) * 1000L
    }
}

private const val WASHER_HISTORICAL_GRACE_SECONDS = 15 * 60L

private val SHANGHAI_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")
private val SERVER_TIME_FORMATTERS: List<DateTimeFormatter> = listOf(
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.CHINA),
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.CHINA),
    DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss", Locale.CHINA),
)

fun parseServerTimeMs(raw: String?): Long? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return null
    for (formatter in SERVER_TIME_FORMATTERS) {
        val parsed = runCatching {
            LocalDateTime.parse(text, formatter).atZone(SHANGHAI_ZONE).toInstant().toEpochMilli()
        }.getOrNull()
        if (parsed != null) return parsed
    }
    return null
}

fun parseQzxyDevice(json: JSONObject): QzxyDeviceInfo {
    val mac = QzxyDeviceInfo.normalizeMac(
        json.stringOrNull("macAddress") ?: json.stringOrNull("realMac") ?: "",
    )
    val realMac = json.stringOrNull("realMac")?.let(QzxyDeviceInfo::normalizeMac)
    return QzxyDeviceInfo(
        macAddress = mac.ifBlank { realMac.orEmpty() },
        snCode = json.stringOrNull("snCode") ?: json.stringOrNull("deviceSnCode").orEmpty(),
        deviceId = json.long("deviceId"),
        deviceName = json.stringOrNull("deviceName") ?: "未命名设备",
        bigTypeId = json.intOrNull("bigTypeId") ?: json.intOrNull("Dsbtypeid"),
        bigTypeName = json.stringOrNull("bigTypeName") ?: json.stringOrNull("DsbName"),
        smallTypeId = json.intOrNull("smallTypeId") ?: json.intOrNull("DevTypeID"),
        smallTypeName = json.stringOrNull("smallTypeName") ?: json.stringOrNull("DevTypeName"),
        withholdMoney = json.double("withholdMoney"),
        onlineStatusId = json.int("onlineStatusId", 1),
        projectId = json.stringOrNull("projectId"),
        isBle = json.boolOrNull("isBle"),
        devTypeStatus = json.intOrNull("devTypeStatus"),
        communicationTypeId = json.intOrNull("communicationTypeId"),
        realMac = realMac?.takeIf { it.isNotBlank() },
    )
}
