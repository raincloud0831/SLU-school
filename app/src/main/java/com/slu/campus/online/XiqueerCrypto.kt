package com.slu.campus.online

import org.bouncycastle.crypto.engines.AESEngine
import org.bouncycastle.crypto.modes.CBCBlockCipher
import org.bouncycastle.crypto.paddings.PKCS7Padding
import org.bouncycastle.crypto.paddings.PaddedBufferedBlockCipher
import org.bouncycastle.crypto.params.KeyParameter
import org.bouncycastle.crypto.params.ParametersWithIV
import java.util.Base64
import java.util.Locale
import kotlin.math.ceil

/**
 * Request envelope used by the Xique'er (Qingguo) gateway. The algorithm mirrors
 * the official Android client and the public notes of the kingosoft_api / XiQueEr2ICS projects.
 */
object XiqueerCrypto {
    const val ENC_KEY = "yt6n78"
    private val LOGIN_AES_KEY = "loginkeyapp93214".toByteArray(Charsets.UTF_8)
    private val LOGIN_AES_IV = "12fg45gpsdfz34ab".toByteArray(Charsets.UTF_8)

    private const val SAFE_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_.!~*'()"

    /** JavaScript escape() equivalent used for the password field. */
    fun jsEscape(text: String): String {
        val out = StringBuilder(text.length + 16)
        for (ch in text) {
            val code = ch.code
            when {
                ch in SAFE_CHARS -> out.append(ch)
                code < 256 -> out.append('%').append(code.toString(16).uppercase(Locale.US).padStart(2, '0'))
                else -> out.append("%u").append(code.toString(16).uppercase(Locale.US).padStart(4, '0'))
            }
        }
        return out.toString()
    }

    private fun toBase36(value: Long): String {
        if (value == 0L) return "0"
        val chars = "0123456789abcdefghijklmnopqrstuvwxyz"
        var v = value
        val out = StringBuilder()
        while (v > 0) {
            out.append(chars[(v % 36).toInt()])
            v /= 36
        }
        return out.reverse().toString()
    }

    /** First envelope parameter (`param`). */
    fun encodeParam(raw: String, key: String = ENC_KEY): String {
        if (raw.isEmpty() || key.isEmpty()) return raw
        val keyLen = key.length
        val rawLen = raw.length
        val rounds = ceil(rawLen.toDouble() / keyLen).toInt()
        val offset = (ceil(rawLen * 3.0 * 6.0 / 9.0 / 6.0).toInt() * 6) % keyLen
        val stream = StringBuilder()
        for (i in 0 until rounds) {
            for (j in 1..keyLen) {
                val idx = i * keyLen + j
                val chunk = "000" + (raw[idx - 1].code + key[j - 1].code + offset)
                stream.append(chunk.takeLast(3))
                if (idx == rawLen) break
            }
        }
        val out = StringBuilder()
        var pos = 0
        while (pos < stream.length) {
            val end = minOf(pos + 9, stream.length)
            val segment = stream.substring(pos, end)
            pos = end
            out.append(("000000" + toBase36(segment.toLong())).takeLast(6))
        }
        return out.toString()
    }

    /** Second envelope parameter (`param2`), an MD5 with four characters removed and re-hashed. */
    fun encodeParam2(raw: String): String {
        val md5 = md5Hex(raw)
        val compact = buildString {
            md5.forEachIndexed { index, ch ->
                if (index != 2 && index != 9 && index != 16 && index != 24) append(ch)
            }
        }
        return md5Hex(compact)
    }

    fun signedForm(
        raw: String,
        token: String,
        appVersion: String,
        timestampSeconds: Long,
        echo: String,
    ): Map<String, String> = linkedMapOf(
        "param" to encodeParam(raw),
        "param2" to encodeParam2(raw),
        "timestamp" to timestampSeconds.toString(),
        "echo" to echo,
        "encrptSecretKey" to "x".repeat(64),
        "xqerSign" to md5Hex(raw),
        "token" to token,
        "appinfo" to "Android$appVersion",
        "appsjxh" to "MI 8",
    )

    /**
     * H5 signature for `wap/jwApi.jsp` (REPORT §9.4):
     * - Plain text contains ONLY `user` and `usertype` (no uuid/md5/xqerxm).
     * - Encoding key for `encodeParam` is school code `xxdm` (`userId.substringBefore('_')`), NOT `ENC_KEY`.
     */
    fun jwApiSign(
        userId: String,
        userType: String = "STU",
        schoolCode: String? = null,
    ): String {
        val xxdm = schoolCode?.trim()?.takeIf { it.isNotEmpty() }
            ?: userId.substringBefore('_').trim()
        val plain = "user=$userId&usertype=$userType"
        return "param=${encodeParam(plain, xxdm)}&param2=${encodeParam2(plain)}&xxdm=$xxdm"
    }

    /** Builds the exact form body map required by `POST {serviceUrl}wap/jwApi.jsp`. */
    fun jwApiForm(
        userId: String,
        userType: String,
        type: String,
        step: String,
        extra: Map<String, String> = emptyMap(),
        timestampSeconds: Long = System.currentTimeMillis() / 1000L,
        schoolCode: String? = null,
    ): Map<String, String> = linkedMapOf<String, String>().apply {
        put("head[us]", userId)
        put("head[version]", "1.0.0")
        put("head[ct]", "3")
        put("head[time]", timestampSeconds.toString())
        put("head[sign]", "")
        put("sign", jwApiSign(userId = userId, userType = userType, schoolCode = schoolCode))
        put("action", "jw_apply")
        put("type", type)
        put("step", step)
        extra.forEach { (k, v) -> put(k, v) }
    }

    private fun percentDecode(text: String): String {
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (ch == '%' && i + 2 < text.length) {
                val hex = text.substring(i + 1, i + 3)
                val value = hex.toIntOrNull(16)
                if (value != null) {
                    out.append(value.toChar())
                    i += 3
                    continue
                }
            }
            out.append(ch)
            i++
        }
        return out.toString()
    }

    /** Login responses are AES/CBC encrypted and URL-encoded base64. */
    fun decryptLoginResponse(body: String): String {
        val decoded = percentDecode(body.trim())
        val encrypted = Base64.getDecoder().decode(decoded)
        val cipher = PaddedBufferedBlockCipher(
            CBCBlockCipher.newInstance(AESEngine.newInstance()),
            PKCS7Padding(),
        )
        cipher.init(false, ParametersWithIV(KeyParameter(LOGIN_AES_KEY), LOGIN_AES_IV))
        val output = ByteArray(cipher.getOutputSize(encrypted.size))
        val processed = cipher.processBytes(encrypted, 0, encrypted.size, output, 0)
        val finalBytes = cipher.doFinal(output, processed)
        return String(output, 0, processed + finalBytes, Charsets.UTF_8)
    }
}
