package com.slu.campus.online

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object Http {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(22, TimeUnit.SECONDS)
        .writeTimeout(22, TimeUnit.SECONDS)
        .callTimeout(35, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    suspend fun execute(request: Request, client: OkHttpClient = this.client): String = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(
            object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (!continuation.isActive) return
                    val mapped = when (e) {
                        is SocketTimeoutException -> OnlineException("请求超时，请检查网络后重试")
                        else -> OnlineException("网络连接失败，请检查网络后重试")
                    }
                    continuation.resumeWithException(mapped)
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        response.use { resp ->
                            val body = resp.body?.string().orEmpty()
                            if (!resp.isSuccessful) {
                                val error = if (resp.code == 401 || resp.code == 403) {
                                    OnlineException("登录状态已失效，请重新登录", code = resp.code, sessionExpired = true)
                                } else {
                                    OnlineException("服务暂时不可用（HTTP ${resp.code}）", code = resp.code)
                                }
                                if (continuation.isActive) continuation.resumeWithException(error)
                                return
                            }
                            if (continuation.isActive) continuation.resume(body)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: OnlineException) {
                        if (continuation.isActive) continuation.resumeWithException(e)
                    } catch (e: SocketTimeoutException) {
                        if (continuation.isActive) {
                            continuation.resumeWithException(OnlineException("请求超时，请检查网络后重试"))
                        }
                    } catch (e: IOException) {
                        if (continuation.isActive) {
                            continuation.resumeWithException(OnlineException("网络连接失败，请检查网络后重试"))
                        }
                    }
                }
            },
        )
    }
}
