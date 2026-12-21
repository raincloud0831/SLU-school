package com.slu.campus.online

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException

class AppUpdateCheckerTest {

    @Test
    fun semverAndVersionCodeComparisonWorksAcrossEdgeCases() {
        assertTrue(AppVersionComparator.isNewer("1.1.0", 29, "1.2.0", null))
        assertTrue(AppVersionComparator.isNewer("1.2.0", 30, "v1.10.0", null))
        assertFalse(AppVersionComparator.isNewer("1.2.0", 30, "1.2.0", null))
        assertFalse(AppVersionComparator.isNewer("1.2.0", 30, "1.1.9", null))
        assertTrue(AppVersionComparator.isNewer("1.2.0", 30, "1.2.0", 31))
        assertFalse(AppVersionComparator.isNewer("1.2.0", 30, "1.2.1", 29))
    }

    @Test
    fun pgyerPrimaryFailoverAcrossHostsParsesLiveHtmlShape() {
        val failingHost = MockWebServer()
        val healthyHost = MockWebServer()
        failingHost.start()
        healthyHost.start()
        try {
            failingHost.enqueue(MockResponse().setResponseCode(503).setBody("unavailable"))
            healthyHost.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    <html><body>
                    <script>
                    aType = 'android',
                    aKey = 'abcdef1234567890abcdef1234567890',
                    aVersion = '1.2.0',
                    </script>
                    <li>版本：1.2.0 (build 2)</li>
                    <li>大小：18.3 MB</li>
                    <li>更新时间 ：2026-12-21 23:30</li>
                    <div class="update-description">1. 新增第二课堂全功能<br>2. 新增在线更新</div>
                    </body></html>
                    """.trimIndent(),
                ),
            )
            val api = AppUpdateApi(
                pgyerShortcut = "sluxiaoyuantong",
                pgyerHosts = listOf(
                    failingHost.url("/").toString().trimEnd('/'),
                    healthyHost.url("/").toString().trimEnd('/'),
                ),
                githubLatestReleaseUrl = failingHost.url("/should-not-hit").toString(),
            )

            val info = runBlocking { api.check(currentVersionName = "1.1.0", currentVersionCode = 29) }
            assertEquals(UpdateSource.PGYER, info.source)
            assertFalse(info.fallbackUsed)
            assertTrue(info.hasUpdate)
            assertEquals("1.2.0", info.latestVersionName)
            assertEquals(2, info.pgyerBuildNumber)
            assertEquals("abcdef1234567890abcdef1234567890", info.buildKey)
            assertEquals("18.3 MB", info.fileSizeText)
            assertEquals("2026-12-21 23:30", info.publishedAt)
            assertTrue(info.releaseNotes.contains("新增第二课堂全功能"))
            assertTrue(info.releaseNotes.contains("新增在线更新"))
            assertTrue(info.downloadPageUrl.endsWith("/abcdef1234567890abcdef1234567890"))
            assertNull(info.directApkUrl)
            assertEquals(1, failingHost.requestCount)
            assertEquals(1, healthyHost.requestCount)
        } finally {
            failingHost.shutdown()
            healthyHost.shutdown()
        }
    }

    @Test
    fun fallsBackToGitHubReleaseWhenAllPgyerHostsFail() {
        val pgyerServer = MockWebServer()
        val githubServer = MockWebServer()
        pgyerServer.start()
        githubServer.start()
        try {
            pgyerServer.enqueue(MockResponse().setResponseCode(502))
            pgyerServer.enqueue(MockResponse().setResponseCode(500))
            githubServer.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "tag_name": "v1.3.0",
                      "name": "SLU 校园通 v1.3.0",
                      "html_url": "https://github.com/zsnmsl/SLU-school/releases/tag/v1.3.0",
                      "published_at": "2026-12-22T10:00:00Z",
                      "body": "- 蒲公英挂了也能从 GitHub 顺利更新",
                      "assets": [
                        {
                          "name": "SLU-Campus-v1.3.0-release.apk",
                          "size": 19123456,
                          "browser_download_url": "https://github.com/zsnmsl/SLU-school/releases/download/v1.3.0/SLU-Campus-v1.3.0-release.apk"
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
            )
            val api = AppUpdateApi(
                pgyerShortcut = "sluxiaoyuantong",
                pgyerHosts = listOf(
                    pgyerServer.url("/").toString().trimEnd('/'),
                    pgyerServer.url("/").toString().trimEnd('/'),
                ),
                githubLatestReleaseUrl = githubServer.url("/releases/latest").toString(),
            )

            val info = runBlocking { api.check(currentVersionName = "1.2.0", currentVersionCode = 30) }
            assertEquals(UpdateSource.GITHUB, info.source)
            assertTrue(info.fallbackUsed)
            assertNotNull(info.primaryError)
            assertTrue(info.hasUpdate)
            assertEquals("1.3.0", info.latestVersionName)
            assertEquals("2026-12-22", info.publishedAt)
            assertEquals("18.2 MB", info.fileSizeText)
            assertEquals(
                "https://github.com/zsnmsl/SLU-school/releases/download/v1.3.0/SLU-Campus-v1.3.0-release.apk",
                info.directApkUrl,
            )
            assertEquals("https://github.com/zsnmsl/SLU-school/releases/tag/v1.3.0", info.downloadPageUrl)
        } finally {
            pgyerServer.shutdown()
            githubServer.shutdown()
        }
    }

    @Test
    fun throwsClearChineseErrorWhenBothSourcesFail() {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(502))
            server.enqueue(MockResponse().setResponseCode(404))
            val api = AppUpdateApi(
                pgyerShortcut = "sluxiaoyuantong",
                pgyerHosts = listOf(server.url("/").toString().trimEnd('/')),
                githubLatestReleaseUrl = server.url("/releases/latest").toString(),
            )
            val err = runCatching {
                runBlocking { api.check("1.2.0", 30) }
            }.exceptionOrNull()
            assertTrue(err is IOException)
            assertTrue(err!!.message!!.contains("蒲公英"))
            assertTrue(err.message!!.contains("GitHub"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun downloadApkRejectsNonHttpsUrl() {
        val api = AppUpdateApi()
        val tmp = File.createTempFile("slu_test_update", ".apk")
        try {
            val err = runCatching {
                runBlocking {
                    api.downloadApk("http://example.com/a.apk", tmp) { _, _ -> }
                }
            }.exceptionOrNull()
            assertTrue(err is IllegalArgumentException)
        } finally {
            tmp.delete()
        }
    }
}
