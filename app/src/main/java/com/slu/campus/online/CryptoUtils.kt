package com.slu.campus.online

import java.security.MessageDigest
import java.util.Locale

fun md5Hex(text: String): String {
    val digest = MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }
}

/** Quzhi Campus transmits the last 10 uppercase hex characters of MD5(password). */
fun qzxyPasswordHash(rawPassword: String): String =
    md5Hex(rawPassword).takeLast(10).uppercase(Locale.US)

/** Quzhi Campus SMS request secret, derived from the recipient phone number. */
fun qzxySmsSecret(telephone: String): String {
    val phone = telephone.trim()
    val prefix = phone.take(3)
    val suffix = phone.takeLast(4)
    return md5Hex(prefix + suffix + "klcx")
}

fun maskPhone(phone: String): String =
    if (phone.length >= 7) "${phone.take(3)}****${phone.takeLast(4)}" else phone
