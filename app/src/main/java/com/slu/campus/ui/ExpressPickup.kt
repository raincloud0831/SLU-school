package com.slu.campus.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

enum class ExpressPickupTarget(val title: String, val appName: String) {
    TAOBAO("新食堂快递", "淘宝"),
    PINDUODUO("老食堂快递", "拼多多"),
    JD("京东身份码（新食堂）", "京东"),
}

data class ExpressJumpChain(
    val packageName: String,
    val uris: List<String>,
)

data class ExpressPickupEntry(
    val target: ExpressPickupTarget,
    val title: String,
    val chains: List<ExpressJumpChain>,
    val openAppPackages: List<String> = emptyList(),
    val webUri: String? = null,
)

sealed interface ExpressJumpResult {
    /** A target-app deep link was accepted and the target page should have opened. */
    data object OpenedTarget : ExpressJumpResult

    /** The deep link failed, so the target app's launcher activity was opened instead. */
    data class OpenedApp(val message: String) : ExpressJumpResult

    data object OpenedWeb : ExpressJumpResult

    data class Failed(val title: String, val appName: String) : ExpressJumpResult
}

/**
 * Local quick-jump launcher derived from github.com/chuhe0719/QuickJump (QuickMax entries).
 * Only the two requested pending-pickup entries are kept: Taobao and Pinduoduo; JD and the
 * other identity-code/douyin entries are intentionally omitted. Every launch uses an
 * ACTION_VIEW Intent with setPackage + multi-level fallback (deep link -> app -> web).
 */
object ExpressPickupJump {
    const val PKG_TAOBAO = "com.taobao.taobao"
    const val PKG_PINDUODUO = "com.xunmeng.pinduoduo"
    const val PKG_JD = "com.jingdong.app.mall"

    const val JD_IDENTITY_CODE_URL = "https://convenient-h5.jd.com/identityCode?channel=xueshengjirukou"

    private const val TAOBAO_PENDING_URL =
        "https://pages-fast.m.taobao.com/wow/z/uniapp/1100333/last-mile-fe/m-end-school-tab/home"
    private const val TAOBAO_PENDING_H5_ENCODED =
        "https%3A%2F%2Fpages-fast.m.taobao.com%2Fwow%2Fz%2Funiapp%2F1100333%2Flast-mile-fe%2Fm-end-school-tab%2Fhome"
    private const val PDD_PENDING_WEB_URL =
        "https://m.pinduoduo.net/mdkd/package?entry_source=18&extra_params=from_wx_jump%3D1&p_channel=0"

    val entries: List<ExpressPickupEntry> = listOf(
        ExpressPickupEntry(
            target = ExpressPickupTarget.TAOBAO,
            title = ExpressPickupTarget.TAOBAO.title,
            chains = listOf(
                ExpressJumpChain(
                    packageName = PKG_TAOBAO,
                    uris = listOf(
                        "taobao://m.taobao.com/tbopen/index.html?h5Url=$TAOBAO_PENDING_H5_ENCODED",
                        "tbopen://m.taobao.com/tbopen/index.html?h5Url=$TAOBAO_PENDING_H5_ENCODED",
                    ),
                ),
            ),
            webUri = TAOBAO_PENDING_URL,
        ),
        ExpressPickupEntry(
            target = ExpressPickupTarget.PINDUODUO,
            title = ExpressPickupTarget.PINDUODUO.title,
            chains = listOf(
                ExpressJumpChain(
                    packageName = PKG_PINDUODUO,
                    uris = listOf("pinduoduo://com.xunmeng.pinduoduo/mdkd/package"),
                ),
            ),
            openAppPackages = listOf(PKG_PINDUODUO),
            webUri = PDD_PENDING_WEB_URL,
        ),
        ExpressPickupEntry(
            target = ExpressPickupTarget.JD,
            title = ExpressPickupTarget.JD.title,
            chains = listOf(
                ExpressJumpChain(
                    packageName = PKG_JD,
                    uris = listOf(
                        // JD App's public route for its built-in 京东快递「身份码」page.
                        // Verified on device: opens com.jingdong.app.mall/.WebActivity showing 身份码.
                        // params JSON must be percent-encoded; raw JSON is dropped by the JD router.
                        "openapp.jdmobile://virtual?params=" + java.net.URLEncoder.encode(
                            """{"category":"jump","des":"m","url":"$JD_IDENTITY_CODE_URL"}""",
                            "UTF-8",
                        ),
                    ),
                ),
            ),
            openAppPackages = listOf(PKG_JD),
            webUri = JD_IDENTITY_CODE_URL,
        ),
    )

    fun entryFor(target: ExpressPickupTarget): ExpressPickupEntry = entries.first { it.target == target }

    fun open(context: Context, target: ExpressPickupTarget, notify: (String) -> Unit) {
        when (val result = jump(context, target)) {
            is ExpressJumpResult.OpenedApp -> notify(result.message)
            is ExpressJumpResult.Failed ->
                notify("无法打开「${result.title}」：请确认已安装${result.appName}，或稍后重试")
            else -> Unit
        }
    }

    fun jump(
        context: Context,
        target: ExpressPickupTarget,
        clearTask: Boolean = false,
    ): ExpressJumpResult {
        val entry = entryFor(target)
        // 1) Try every app-specific deep link (scheme + setPackage).
        for (chain in entry.chains) {
            for (uri in chain.uris) {
                if (tryOpenUri(context, uri, chain.packageName, clearTask)) return ExpressJumpResult.OpenedTarget
            }
        }
        // 2) Try launching the target app itself (reference: PDD pending pickup).
        for (pkg in entry.openAppPackages) {
            if (tryOpenApp(context, pkg, clearTask)) {
                return ExpressJumpResult.OpenedApp(
                    "${target.appName}没有可用的直达链接，已打开官方 App，请在 App 内查看待取快递",
                )
            }
        }
        // 3) Web fallback: first let the target app handle its own App Link, then a browser.
        entry.webUri?.let { web ->
            for (chain in entry.chains) {
                if (tryOpenUri(context, web, chain.packageName, clearTask)) return ExpressJumpResult.OpenedWeb
            }
            if (tryOpenUri(context, web, null, clearTask)) return ExpressJumpResult.OpenedWeb
        }
        return ExpressJumpResult.Failed(entry.title, target.appName)
    }

    internal fun tryOpenUri(
        context: Context,
        uri: String,
        pkg: String?,
        clearTask: Boolean = false,
    ): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri))
        if (pkg != null) intent.setPackage(pkg)
        if (clearTask) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        } else {
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    internal fun tryOpenApp(
        context: Context,
        pkg: String,
        clearTask: Boolean = false,
    ): Boolean {
        val launch = context.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        launch.addFlags(
            Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP,
        )
        if (clearTask) launch.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK)
        if (context !is Activity) launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(launch)
            true
        } catch (_: Exception) {
            false
        }
    }
}
