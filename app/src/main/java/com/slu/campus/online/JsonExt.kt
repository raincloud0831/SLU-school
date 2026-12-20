package com.slu.campus.online

import org.json.JSONArray
import org.json.JSONObject

/**
 * Small, defensive JSON helpers. School and vendor APIs mix strings, numbers and
 * JSON null for the same field; these helpers keep parsing code readable.
 */
fun JSONObject.stringOrNull(key: String): String? {
    if (!has(key) || isNull(key)) return null
    val value = opt(key) ?: return null
    if (value == JSONObject.NULL) return null
    val text = value.toString().trim()
    return if (text.isEmpty() || text.equals("null", ignoreCase = true)) null else text
}

fun JSONObject.string(key: String, default: String = ""): String = stringOrNull(key) ?: default

fun JSONObject.doubleOrNull(key: String): Double? {
    if (!has(key) || isNull(key)) return null
    return when (val value = opt(key)) {
        is Number -> value.toDouble()
        is String -> value.trim().toDoubleOrNull()
        else -> null
    }
}

fun JSONObject.double(key: String, default: Double = 0.0): Double = doubleOrNull(key) ?: default

fun JSONObject.intOrNull(key: String): Int? {
    if (!has(key) || isNull(key)) return null
    return when (val value = opt(key)) {
        is Number -> value.toInt()
        is String -> value.trim().toDoubleOrNull()?.toInt()
        is Boolean -> if (value) 1 else 0
        else -> null
    }
}

fun JSONObject.int(key: String, default: Int = 0): Int = intOrNull(key) ?: default

fun JSONObject.longOrNull(key: String): Long? {
    if (!has(key) || isNull(key)) return null
    return when (val value = opt(key)) {
        is Number -> value.toLong()
        is String -> value.trim().toLongOrNull() ?: value.trim().toDoubleOrNull()?.toLong()
        else -> null
    }
}

fun JSONObject.long(key: String, default: Long = 0L): Long = longOrNull(key) ?: default

fun JSONObject.boolOrNull(key: String): Boolean? {
    if (!has(key) || isNull(key)) return null
    return when (val value = opt(key)) {
        is Boolean -> value
        is Number -> value.toInt() != 0
        is String -> when (value.trim().lowercase()) {
            "true", "1", "yes", "y" -> true
            "false", "0", "no", "n" -> false
            else -> null
        }
        else -> null
    }
}

fun JSONObject.bool(key: String, default: Boolean = false): Boolean = boolOrNull(key) ?: default

fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }

fun JSONObject.objectsOrEmpty(key: String): List<JSONObject> = optJSONArray(key)?.objects().orEmpty()

/** Accepts `data` being an array, an object wrapping a list, or a JSON string containing an array. */
fun Any?.asObjectList(): List<JSONObject> = when (this) {
    is JSONArray -> objects()
    is JSONObject -> {
        val directKeys = listOf("list", "records", "rows", "items", "consumeBillList", "data")
        directKeys.firstNotNullOfOrNull { key ->
            optJSONArray(key)?.objects()?.takeIf { it.isNotEmpty() }
        } ?: emptyList()
    }
    is String -> runCatching { JSONArray(this).objects() }
        .recoverCatching { JSONObject(this).asObjectList() }
        .getOrDefault(emptyList())
    else -> emptyList()
}
