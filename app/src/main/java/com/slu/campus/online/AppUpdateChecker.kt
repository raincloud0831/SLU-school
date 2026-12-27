package com.slu.campus.online

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.jsoup.Jsoup
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

enum class UpdateSource(val label: String) {
    PGYER("蒲公英更新源"),
    GITHUB("GitHub 备用源"),
}

data class AppUpdateInfo(
    val source: UpdateSource,
    val latestVersionName: String,
    val latestVersionCode: Int? = null,
    val pgyerBuildNumber: Int? = null,
    val buildKey: String = "",
    val releaseNotes: String = "",
    val fileSizeText: String = "",
    val fileSizeBytes: Long? = null,
    val publishedAt: String = "",
    val downloadPageUrl: String,
    val directApkUrl: String? = null,
    val hasUpdate: Boolean,
    val fallbackUsed: Boolean = false,
    val primaryError: String? = null,
)

sealed interface AppInstallLaunchResult {
    data object LaunchedInstaller : AppInstallLaunchResult
    data object NeedsInstallPermission : AppInstallLaunchResult
    data class Failed(val message: String) : AppInstallLaunchResult
}

interface AppUpdateRemote {
    suspend fun check(currentVersionName: String, currentVersionCode: Int): AppUpdateInfo
    suspend fun downloadApk(
        url: String,
        destination: File,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    )
}

object AppVersionComparator {
    private val VERSION_EXTRACT_REGEX = Regex("""v?(\d+(?:\.\d+){0,3})""", RegexOption.IGNORE_CASE)

    fun normalizeVersionName(raw: String): String {
        val trimmed = raw.trim()
        val match = VERSION_EXTRACT_REGEX.find(trimmed)
        return match?.groupValues?.getOrNull(1) ?: trimmed.removePrefix("v").removePrefix("V")
    }

    fun parseSemver(raw: String): List<Int> {
        val normalized = normalizeVersionName(raw)
        if (normalized.isBlank()) return emptyList()
        return normalized.split('.').mapNotNull { it.trim().toIntOrNull() }
    }

    fun compareSemver(a: String, b: String): Int {
        val pa = parseSemver(a)
        val pb = parseSemver(b)
        val len = maxOf(pa.size, pb.size)
        for (i in 0 until len) {
            val va = pa.getOrElse(i) { 0 }
            val vb = pb.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }

    fun isNewer(
        currentVersionName: String,
        currentVersionCode: Int,
        latestVersionName: String,
        latestVersionCode: Int? = null,
    ): Boolean {
        if (latestVersionCode != null && latestVersionCode > 0 && latestVersionCode != currentVersionCode) {
            return latestVersionCode > currentVersionCode
        }
        return compareSemver(latestVersionName, currentVersionName) > 0
    }
}

/**
 * Online update client:
 * 1) Primary source: PGYER public download page across official failover domains
 *    (`www.pgyer.com` -> `www.xcxwo.com` -> `www.pgyerapp.com`) — zero API secrets required.
 * 2) Automatic fallback: GitHub Releases latest API (`raincloud0831/SLU-school`) when all PGYER hosts fail.
 */
class AppUpdateApi(
    private val pgyerShortcut: String = DEFAULT_PGYER_SHORTCUT,
    private val pgyerHosts: List<String> = DEFAULT_PGYER_HOSTS,
    private val githubLatestReleaseUrl: String = DEFAULT_GITHUB_LATEST_RELEASE_URL,
    private val client: OkHttpClient = defaultHttpClient(),
) : AppUpdateRemote {

    override suspend fun check(currentVersionName: String, currentVersionCode: Int): AppUpdateInfo =
        withContext(Dispatchers.IO) {
            var lastPgyerError: String? = null
            for (rawHost in pgyerHosts) {
                coroutineContext.ensureActive()
                val host = rawHost.trimEnd('/')
                val url = "$host/$pgyerShortcut"
                try {
                    val html = fetchText(
                        url = url,
                        headers = mapOf(
                            "User-Agent" to MOBILE_USER_AGENT,
                            "Accept" to "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8",
                            "Accept-Language" to "zh-CN,zh;q=0.9",
                        ),
                    )
                    val parsed = parsePgyerShortcutHtml(
                        html = html,
                        host = host,
                        shortcut = pgyerShortcut,
                        currentVersionName = currentVersionName,
                        currentVersionCode = currentVersionCode,
                    )
                    if (parsed != null) return@withContext parsed
                    lastPgyerError = "蒲公英页面未包含有效版本信息"
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    lastPgyerError = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
                }
            }

            // Primary PGYER source failed across all hosts -> automatically fall back to GitHub Releases.
            try {
                val jsonBody = fetchText(
                    url = githubLatestReleaseUrl,
                    headers = mapOf(
                        "User-Agent" to GITHUB_USER_AGENT,
                        "Accept" to "application/vnd.github+json",
                        "X-GitHub-Api-Version" to "2022-11-28",
                    ),
                )
                return@withContext parseGitHubReleaseJson(
                    body = jsonBody,
                    currentVersionName = currentVersionName,
                    currentVersionCode = currentVersionCode,
                    primaryError = lastPgyerError,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (ghError: Throwable) {
                val ghMsg = ghError.message?.takeIf { it.isNotBlank() } ?: ghError.javaClass.simpleName
                throw IOException("蒲公英更新源连接失败（${lastPgyerError ?: "网络异常"}），GitHub 备用源也无法连接（$ghMsg）", ghError)
            }
        }

    override suspend fun downloadApk(
        url: String,
        destination: File,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val trimmed = url.trim()
        require(trimmed.startsWith("https://", ignoreCase = true)) { "仅支持 HTTPS 更新包下载地址" }
        destination.parentFile?.mkdirs()
        val partFile = File.createTempFile("${destination.name}.", ".part", destination.parentFile)

        val downloadClient = client.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        val req = Request.Builder()
            .url(trimmed)
            .header("User-Agent", GITHUB_USER_AGENT)
            .get()
            .build()

        try {
            downloadClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IOException("安装包下载失败（HTTP ${resp.code}）")
                }
                val body = resp.body ?: throw IOException("安装包响应为空")
                val total = body.contentLength()
                var downloaded = 0L
                val buffer = ByteArray(16 * 1024)
                val header = ByteArray(4)
                var headerFilled = 0

                body.byteStream().use { input ->
                    partFile.outputStream().use { output ->
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            if (headerFilled < 4) {
                                val take = minOf(4 - headerFilled, read)
                                System.arraycopy(buffer, 0, header, headerFilled, take)
                                headerFilled += take
                            }
                            output.write(buffer, 0, read)
                            downloaded += read
                            onProgress(downloaded, total)
                        }
                        output.flush()
                    }
                }

                // Every valid Android APK is a ZIP archive starting with PK\x03\x04.
                val validZipHeader = headerFilled == 4 &&
                    header[0] == 0x50.toByte() &&
                    header[1] == 0x4B.toByte() &&
                    header[2] == 0x03.toByte() &&
                    header[3] == 0x04.toByte()
                if (!validZipHeader || downloaded < 100_000L) {
                    partFile.delete()
                    throw IOException("下载的内容不是有效的 APK 安装包，请改用浏览器下载")
                }
            }
            coroutineContext.ensureActive()
            if (destination.exists()) destination.delete()
            if (!partFile.renameTo(destination)) {
                partFile.copyTo(destination, overwrite = true)
                partFile.delete()
            }
        } catch (e: Throwable) {
            partFile.delete()
            throw e
        }
    }

    private fun fetchText(url: String, headers: Map<String, String>): String {
        val builder = Request.Builder().url(url).get()
        headers.forEach { (k, v) -> builder.header(k, v) }
        client.newCall(builder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("HTTP ${resp.code}")
            }
            return resp.body?.string().orEmpty()
        }
    }

    companion object {
        const val DEFAULT_PGYER_SHORTCUT = "sluxiaoyuantong"
        const val DEFAULT_PGYER_APP_KEY = "3bc74889c3f7fddb87939a8477d08c1a"
        const val GITHUB_RELEASES_PAGE_URL = "https://github.com/raincloud0831/SLU-school/releases/latest"
        const val DEFAULT_GITHUB_LATEST_RELEASE_URL = "https://api.github.com/repos/raincloud0831/SLU-school/releases/latest"
        val DEFAULT_PGYER_HOSTS: List<String> = listOf(
            "https://www.pgyer.com",
            "https://www.xcxwo.com",
            "https://www.pgyerapp.com",
        )

        private const val MOBILE_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
        private const val GITHUB_USER_AGENT = "SLU-Campus-Android-Updater"

        private val A_VERSION_REGEX = Regex("""\baVersion\s*=\s*['"]([^'"]+)['"]""")
        private val A_KEY_REGEX = Regex("""\baKey\s*=\s*['"]([a-fA-F0-9]{16,64})['"]""")
        private val REPORT_APP_KEY_REGEX = Regex("""\breportAppKey\s*=\s*['"]([a-fA-F0-9]{16,64})['"]""")
        private val VERSION_TEXT_REGEX = Regex("""版本[：:]\s*v?(\d+(?:\.\d+){1,3})(?:\s*\(\s*build\s*(\d+)\s*\))?""", RegexOption.IGNORE_CASE)
        private val BUILD_NUM_REGEX = Regex("""\(\s*build\s*(\d+)\s*\)""", RegexOption.IGNORE_CASE)
        private val SIZE_TEXT_REGEX = Regex("""大小[：:]\s*([0-9.]+\s*[KMGT]?B)""", RegexOption.IGNORE_CASE)
        private val UPDATED_TEXT_REGEX = Regex("""更新时间\s*[：:]\s*([^\r\n<]+)""")
        private val VERSION_CODE_HINT_REGEX = Regex("""(?:\bversionCode\b|\bbuildVersionNo\b)\s*[:=]\s*['"]?(\d+)['"]?""", RegexOption.IGNORE_CASE)

        private fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        internal fun parsePgyerShortcutHtml(
            html: String,
            host: String,
            shortcut: String,
            currentVersionName: String,
            currentVersionCode: Int,
        ): AppUpdateInfo? {
            if (html.isBlank()) return null
            val versionMatch = VERSION_TEXT_REGEX.find(html)
            val rawVersion = A_VERSION_REGEX.find(html)?.groupValues?.getOrNull(1)?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: versionMatch?.groupValues?.getOrNull(1)?.trim()
                ?: return null
            val normalizedVersion = AppVersionComparator.normalizeVersionName(rawVersion)
            if (AppVersionComparator.parseSemver(normalizedVersion).isEmpty()) return null

            val buildKey = A_KEY_REGEX.find(html)?.groupValues?.getOrNull(1)?.trim()
                ?: REPORT_APP_KEY_REGEX.find(html)?.groupValues?.getOrNull(1)?.trim()
                ?: ""
            val pgyerBuildNumber = versionMatch?.groupValues?.getOrNull(2)?.toIntOrNull()
                ?: BUILD_NUM_REGEX.find(html)?.groupValues?.getOrNull(1)?.toIntOrNull()
            val versionCodeHint = VERSION_CODE_HINT_REGEX.find(html)?.groupValues?.getOrNull(1)?.toIntOrNull()
            val sizeText = SIZE_TEXT_REGEX.find(html)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            val updatedAt = UPDATED_TEXT_REGEX.find(html)?.groupValues?.getOrNull(1)?.trim().orEmpty()

            val releaseNotes = runCatching {
                val doc = Jsoup.parse(html)
                val descEl = doc.selectFirst(".update-description")
                if (descEl != null) {
                    descEl.select("br").append("\\n")
                    descEl.text().replace("\\n", "\n").lines()
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .joinToString("\n")
                } else {
                    ""
                }
            }.getOrDefault("")

            val cleanHost = host.trimEnd('/')
            val downloadPageUrl = if (buildKey.isNotBlank()) "$cleanHost/$buildKey" else "$cleanHost/$shortcut"
            val hasUpdate = AppVersionComparator.isNewer(
                currentVersionName = currentVersionName,
                currentVersionCode = currentVersionCode,
                latestVersionName = normalizedVersion,
                latestVersionCode = versionCodeHint,
            )
            return AppUpdateInfo(
                source = UpdateSource.PGYER,
                latestVersionName = normalizedVersion,
                latestVersionCode = versionCodeHint,
                pgyerBuildNumber = pgyerBuildNumber,
                buildKey = buildKey,
                releaseNotes = releaseNotes,
                fileSizeText = sizeText,
                publishedAt = updatedAt,
                downloadPageUrl = downloadPageUrl,
                directApkUrl = null,
                hasUpdate = hasUpdate,
                fallbackUsed = false,
                primaryError = null,
            )
        }

        internal fun parseGitHubReleaseJson(
            body: String,
            currentVersionName: String,
            currentVersionCode: Int,
            primaryError: String? = null,
        ): AppUpdateInfo {
            val obj = JSONObject(body)
            val tagName = obj.optString("tag_name").trim()
            val releaseName = obj.optString("name").trim()
            val rawVersion = tagName.ifBlank { releaseName }
            val normalizedVersion = AppVersionComparator.normalizeVersionName(rawVersion)
            if (AppVersionComparator.parseSemver(normalizedVersion).isEmpty()) {
                throw IOException("GitHub Release 未返回有效版本号")
            }
            val htmlUrl = obj.optString("html_url").trim().ifBlank { GITHUB_RELEASES_PAGE_URL }
            val releaseBody = obj.optString("body").trim()
            val publishedAt = obj.optString("published_at").trim().take(10)

            var apkUrl: String? = null
            var apkSizeBytes: Long? = null
            val assets = obj.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name").trim()
                    val dl = asset.optString("browser_download_url").trim()
                    if (name.endsWith(".apk", ignoreCase = true) && dl.startsWith("https://", ignoreCase = true)) {
                        apkUrl = dl
                        apkSizeBytes = asset.optLong("size", -1L).takeIf { it > 0L }
                        break
                    }
                }
            }
            val sizeText = apkSizeBytes?.let { formatBytes(it) }.orEmpty()
            val hasUpdate = AppVersionComparator.isNewer(
                currentVersionName = currentVersionName,
                currentVersionCode = currentVersionCode,
                latestVersionName = normalizedVersion,
                latestVersionCode = null,
            )
            return AppUpdateInfo(
                source = UpdateSource.GITHUB,
                latestVersionName = normalizedVersion,
                latestVersionCode = null,
                pgyerBuildNumber = null,
                buildKey = "",
                releaseNotes = releaseBody,
                fileSizeText = sizeText,
                fileSizeBytes = apkSizeBytes,
                publishedAt = publishedAt,
                downloadPageUrl = htmlUrl,
                directApkUrl = apkUrl,
                hasUpdate = hasUpdate,
                fallbackUsed = primaryError != null,
                primaryError = primaryError,
            )
        }

        fun formatBytes(bytes: Long): String {
            if (bytes <= 0L) return ""
            val mb = bytes / (1024.0 * 1024.0)
            return if (mb >= 1.0) String.format(java.util.Locale.US, "%.1f MB", mb)
            else String.format(java.util.Locale.US, "%.0f KB", bytes / 1024.0)
        }
    }
}

object AppUpdateInstaller {
    fun updateCacheFile(context: Context, versionName: String): File {
        val safeVer = versionName.replace(Regex("""[^0-9A-Za-z._-]"""), "_").ifBlank { "latest" }
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        // Clean stale APK files from previous update attempts.
        dir.listFiles()?.forEach { file ->
            val abandoned = file.name.endsWith(".part") && System.currentTimeMillis() - file.lastModified() > 86_400_000L
            if (abandoned || (file.name.endsWith(".apk") && file.name != "slu-campus-$safeVer.apk")) {
                file.delete()
            }
        }
        return File(dir, "slu-campus-$safeVer.apk")
    }

    fun launchApkInstall(context: Context, apkFile: File): AppInstallLaunchResult {
        if (!apkFile.exists() || apkFile.length() < 100_000L) {
            return AppInstallLaunchResult.Failed("安装包文件不存在或已损坏，请重新下载")
        }
        if (!context.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching {
                context.startActivity(permIntent)
                AppInstallLaunchResult.NeedsInstallPermission
            }.getOrElse {
                AppInstallLaunchResult.Failed("无法打开安装权限设置，请在系统设置中允许安装未知应用")
            }
        }
        return runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            AppInstallLaunchResult.LaunchedInstaller
        }.getOrElse {
            AppInstallLaunchResult.Failed("调起系统安装器失败：${it.message ?: "未知错误"}")
        }
    }

    fun openExternalUrl(context: Context, url: String): Boolean {
        val trimmed = url.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) return false
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(trimmed)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
