package com.slu.campus.online

/**
 * A user-facing failure from an upstream API. [sessionExpired] tells the caller
 * that the stored login token is no longer valid and should be renewed.
 */
class OnlineException(
    message: String,
    val code: Int? = null,
    val sessionExpired: Boolean = false,
) : Exception(message)

fun Throwable.userMessage(default: String = "操作失败，请稍后重试"): String =
    message?.takeIf { it.isNotBlank() } ?: default
