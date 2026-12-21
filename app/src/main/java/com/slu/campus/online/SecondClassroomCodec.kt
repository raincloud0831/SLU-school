package com.slu.campus.online

import org.bouncycastle.crypto.digests.SHA1Digest
import org.bouncycastle.crypto.macs.HMac
import org.bouncycastle.crypto.params.KeyParameter
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Locale

/**
 * Transport codec for the Second Classroom platform (win.9xueqi.com).
 *
 * Wire contract (verified against real capture submit_request_wire.txt):
 *   1. JSON.stringify(payload) — preserving explicit `null` values and unescaped `/`
 *   2. JS encodeURI(json) — keeps RFC 3986 unreserved + URI reserved chars `!*\'();,/?:@&=+$#`
 *   3. Form percent-encoding — keeps RFC 3986 unreserved `A-Za-z0-9-._~`, encoding everything else
 *      so GET uses `?params=<value>` and POST uses `application/x-www-form-urlencoded` body `params=<value>`.
 *
 * Completely independent from Xiqueer/Qzxy/YKT crypto and tokens.
 */
object SecondClassroomCodec {

    private val FORM_UNRESERVED: Set<Char> =
        ("ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~").toSet()

    // Exact JS encodeURI unescaped set: unreserved + URI reserved characters.
    private val JS_ENCODE_URI_KEEP: Set<Char> =
        ("ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~!*'();,/?:@&=+\$#").toSet()

    private const val HEX_UPPER = "0123456789ABCDEF"

    /**
     * Deterministic JSON serializer that preserves Map insertion order, keeps explicit `null`
     * fields (required e.g. for `relateActivityId: null`), and never escapes `/`.
     */
    fun toStrictJson(value: Any?): String {
        val sb = StringBuilder()
        appendJsonValue(sb, value)
        return sb.toString()
    }

    private fun appendJsonValue(sb: StringBuilder, value: Any?) {
        when (value) {
            null -> sb.append("null")
            is Boolean -> sb.append(if (value) "true" else "false")
            is Int, is Long, is Short, is Byte -> sb.append(value.toString())
            is Double -> {
                if (value.isNaN() || value.isInfinite()) sb.append("null") else sb.append(value.toString())
            }
            is Float -> {
                if (value.isNaN() || value.isInfinite()) sb.append("null") else sb.append(value.toString())
            }
            is Number -> sb.append(value.toString())
            is String -> appendJsonString(sb, value)
            is Map<*, *> -> {
                sb.append('{')
                var first = true
                for ((k, v) in value) {
                    if (k == null) continue
                    if (!first) sb.append(',')
                    first = false
                    appendJsonString(sb, k.toString())
                    sb.append(':')
                    appendJsonValue(sb, v)
                }
                sb.append('}')
            }
            is Iterable<*> -> {
                sb.append('[')
                var first = true
                for (item in value) {
                    if (!first) sb.append(',')
                    first = false
                    appendJsonValue(sb, item)
                }
                sb.append(']')
            }
            is Array<*> -> {
                sb.append('[')
                for (i in value.indices) {
                    if (i > 0) sb.append(',')
                    appendJsonValue(sb, value[i])
                }
                sb.append(']')
            }
            else -> appendJsonString(sb, value.toString())
        }
    }

    private fun appendJsonString(sb: StringBuilder, text: String) {
        sb.append('"')
        for (ch in text) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) {
                    sb.append("\\u%04x".format(Locale.US, ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        sb.append('"')
    }

    private fun percentEncode(input: String, keep: Set<Char>): String {
        val bytes = input.toByteArray(StandardCharsets.UTF_8)
        val out = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val code = b.toInt() and 0xFF
            val ch = code.toChar()
            if (code < 128 && ch in keep) {
                out.append(ch)
            } else {
                out.append('%')
                out.append(HEX_UPPER[code ushr 4])
                out.append(HEX_UPPER[code and 0x0F])
            }
        }
        return out.toString()
    }

    /** Single-pass UTF-8 percent-decode (preserves `+` literally unless `decodePlus` is true). */
    fun percentDecode(input: String, decodePlus: Boolean = false): String {
        val out = ByteArrayOutputStream(input.length)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (ch == '%' && i + 2 < input.length) {
                val hi = Character.digit(input[i + 1], 16)
                val lo = Character.digit(input[i + 2], 16)
                if (hi >= 0 && lo >= 0) {
                    out.write((hi shl 4) or lo)
                    i += 3
                    continue
                }
            }
            if (decodePlus && ch == '+') {
                out.write(' '.code)
            } else {
                val utf8 = ch.toString().toByteArray(StandardCharsets.UTF_8)
                out.write(utf8, 0, utf8.size)
            }
            i++
        }
        return String(out.toByteArray(), StandardCharsets.UTF_8)
    }

    /** Simulates JS `encodeURI(json)`. */
    fun encodeUriJs(json: String): String = percentEncode(json, JS_ENCODE_URI_KEEP)

    /** Simulates outer `qs.stringify` percent-encoding. */
    fun encodeFormComponent(value: String): String = percentEncode(value, FORM_UNRESERVED)

    /** Encodes a raw JSON string into the final double-encoded `params` value. */
    fun encodeParamsJson(rawJson: String): String = encodeFormComponent(encodeUriJs(rawJson))

    /** Serializes [payload] (Map/List/primitives, preserving explicit nulls) and double-encodes it. */
    fun encodeParamsValue(payload: Any?): String = encodeParamsJson(toStrictJson(payload))

    /** Builds the exact `application/x-www-form-urlencoded` body: `params=<double-encoded>`. */
    fun encodeFormBody(payload: Any?): String = "params=" + encodeParamsValue(payload)

    /** Decodes a double-encoded `params` value (with or without leading `params=`) back to plain JSON. */
    fun decodeParamsValue(wire: String): String {
        val rawValue = wire.removePrefix("params=")
        val once = percentDecode(rawValue, decodePlus = true)
        return percentDecode(once, decodePlus = false)
    }
}

/**
 * Aliyun OSS V1 request signer for temporary STS uploads (`PUT /activity/<ms>/<filename>`).
 * Credentials live only in memory for the duration of a single upload and are never logged or stored.
 */
object AliyunOssSigner {

    private val GMT_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US).withZone(ZoneOffset.UTC)

    fun formatHttpDate(nowMs: Long = System.currentTimeMillis()): String =
        GMT_FORMATTER.format(Instant.ofEpochMilli(nowMs))

    /**
     * Computes `OSS <accessKeyId>:<signature>` using HMAC-SHA1 over the canonicalized OSS V1 string.
     */
    fun signPut(
        accessKeyId: String,
        accessKeySecret: String,
        securityToken: String,
        bucket: String,
        objectKey: String,
        contentType: String,
        xOssDate: String,
        xOssUserAgent: String,
    ): String {
        val cleanKey = objectKey.trimStart('/')
        val canonicalHeaders = buildString {
            append("x-oss-date:").append(xOssDate).append('\n')
            append("x-oss-security-token:").append(securityToken).append('\n')
            append("x-oss-user-agent:").append(xOssUserAgent).append('\n')
        }
        val canonicalResource = "/$bucket/$cleanKey"
        val stringToSign = buildString {
            append("PUT\n")
            append('\n') // Content-MD5
            append(contentType).append('\n')
            append(xOssDate).append('\n')
            append(canonicalHeaders)
            append(canonicalResource)
        }
        val hmac = HMac(SHA1Digest())
        hmac.init(KeyParameter(accessKeySecret.toByteArray(StandardCharsets.UTF_8)))
        val payloadBytes = stringToSign.toByteArray(StandardCharsets.UTF_8)
        hmac.update(payloadBytes, 0, payloadBytes.size)
        val digest = ByteArray(hmac.macSize)
        hmac.doFinal(digest, 0)
        val signature = Base64.getEncoder().encodeToString(digest)
        return "OSS $accessKeyId:$signature"
    }
}
