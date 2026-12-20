package com.slu.campus.online.ble

import org.bouncycastle.crypto.engines.AESEngine
import org.bouncycastle.crypto.params.KeyParameter
import java.security.MessageDigest
import java.util.Base64

object KlcxkjSigner {
    private const val OUTER_KEY = "&key=sign-kailu-855c74a88b8b494187c99b08b8c9a744"

    fun signParams(sessionKey: String, raw: String): String? {
        if (sessionKey.isEmpty()) return null
        return runCatching {
            val inner = md5Hex(raw + "&key=" + sessionKey)
            md5Hex(inner + OUTER_KEY)
        }.getOrNull()
    }

    fun md5Hex(text: String): String = MessageDigest.getInstance("MD5")
        .digest(text.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
}

/**
 * Signature builders for the Bluetooth endpoints. Field sets differ per endpoint:
 * rateOrder -> telephone/deviceId/xfModel/randomNumber; upload -> loginCode/telephone/xfData;
 * fail -> consumeDate/loginCode/telephone. Keys are sorted lexicographically and concatenated
 * as key+value with no separator. xfData and randomNumber are lowercased before signing.
 */
object BleSignBuilder {
    private fun rawOf(params: Map<String, String?>): String =
        params.keys.sorted().joinToString("") { key ->
            val value = params[key]
            if (value == null) "" else key + value
        }

    fun macType(type: Int, a1: Int): String = String.format("%02x%02x", type and 0xFF, a1 and 0xFF)

    fun signRateOrder(
        loginCode: String,
        telephone: String,
        deviceId: String,
        xfModel: String,
        randomNumber: String,
    ): String? = KlcxkjSigner.signParams(
        loginCode,
        rawOf(
            mapOf(
                "telephone" to telephone,
                "deviceId" to deviceId,
                "xfModel" to xfModel,
                "randomNumber" to randomNumber.lowercase(),
            ),
        ),
    )

    fun signUpload(loginCode: String, telephone: String, xfData: String): String? =
        KlcxkjSigner.signParams(
            loginCode,
            rawOf(
                mapOf(
                    "loginCode" to loginCode,
                    "telephone" to telephone,
                    "xfData" to xfData.lowercase(),
                ),
            ),
        )

    fun signFail(loginCode: String, telephone: String, consumeDate: String): String? =
        KlcxkjSigner.signParams(
            loginCode,
            rawOf(
                mapOf(
                    "consumeDate" to consumeDate,
                    "loginCode" to loginCode,
                    "telephone" to telephone,
                ),
            ),
        )
}

/**
 * Maps between BLE air addresses and the ledger MAC stored by the server.
 * Only the top two bits of the first byte differ; this is not a universal MAC normalizer.
 */
object MacFormat {
    fun normalize(mac: String): String? {
        val hex = mac.filter { it.isLetterOrDigit() }
        if (hex.length != 12) return null
        if (!hex.all { it.isDigit() || it.uppercaseChar() in 'A'..'F' }) return null
        return hex.uppercase()
    }

    /** Original first, then the derived public address in lowercase. */
    fun lookupVariants(mac: String): List<String> {
        val canon = normalize(mac)
        if (canon == null) return listOf(mac)
        val out = mutableListOf(canon)
        publicAddressOf(canon)?.let { derived ->
            if (derived.lowercase() != canon.lowercase()) out.add(derived.lowercase())
        }
        return out
    }

    fun publicAddressOf(mac: String): String? {
        val canon = normalize(mac) ?: return null
        val first = canon.substring(0, 2).toIntOrNull(16) ?: return null
        if (first and 0xC0 == 0) return null
        return (first and 0x3F).toString(16).uppercase().padStart(2, '0') + canon.substring(2)
    }

    fun connectAddressFor(ledgerMac: String): String {
        val canon = normalize(ledgerMac) ?: return ledgerMac
        val first = canon.substring(0, 2).toIntOrNull(16) ?: return ledgerMac
        if (first and 0xC0 != 0) return canon
        return (first or 0xC0).toString(16).uppercase().padStart(2, '0') + canon.substring(2)
    }
}

/** AES-128-ECB decryption for the device write-back blob (`clData`). Key from public LinYu/Muguang notes. */
object KlcxkjCrypto {
    private const val AES_KEY = "20210118klcx@002"

    fun decryptByAes(cipherText: String): String? {
        if (cipherText.isBlank()) return null
        return runCatching {
            val data = Base64.getMimeDecoder().decode(cipherText.trim())
            if (data.isEmpty() || data.size % 16 != 0) return null
            val engine = AESEngine.newInstance()
            engine.init(false, KeyParameter(AES_KEY.toByteArray(Charsets.US_ASCII)))
            val out = ByteArray(data.size)
            var offset = 0
            while (offset + 16 <= data.size) {
                engine.processBlock(data, offset, out, offset)
                offset += 16
            }
            val decrypted = out.copyOf(offset)
            stripPaddingToText(decrypted).takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    /** clData plaintext is `<prefix>-<hex>`; only the part after '-' goes back to the device via 0x86. */
    fun extractWriteBackHex(clData: String?): String? {
        val plain = decryptByAes(clData.orEmpty()) ?: return null
        return plain.substringAfter("-", "").trim().takeIf { it.isNotEmpty() }
    }

    private fun stripPaddingToText(decrypted: ByteArray): String {
        val n = decrypted.size
        if (n == 0) return ""
        val last = decrypted[n - 1].toInt() and 0xFF
        var effective = decrypted
        if (last in 1..n) {
            val start = n - last
            for (i in n - 1 downTo start) {
                if ((decrypted[i].toInt() and 0xFF) != last) return ""
            }
            effective = decrypted.copyOf(n - last)
        }
        val zeroIndex = effective.indexOfFirst { it.toInt() == 0 }
        val end = if (zeroIndex >= 0) zeroIndex else effective.size
        return String(effective, 0, end, Charsets.UTF_8)
    }
}
