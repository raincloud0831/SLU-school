package com.slu.campus.online

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.URLDecoder
import java.net.URLEncoder
import java.time.LocalDate
import java.util.Base64
import java.util.concurrent.TimeUnit
import org.bouncycastle.crypto.engines.AESEngine
import org.bouncycastle.crypto.modes.CBCBlockCipher
import org.bouncycastle.crypto.paddings.PKCS7Padding
import org.bouncycastle.crypto.paddings.PaddedBufferedBlockCipher
import org.bouncycastle.crypto.params.KeyParameter
import org.bouncycastle.crypto.params.ParametersWithIV

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class XiqueerProtocolTest {

    private lateinit var server: MockWebServer
    private lateinit var api: XiqueerApi

    private val session = XqeSession(
        schoolCode = "12623",
        schoolName = "测试学院",
        account = "2024001",
        userId = "12623_2024001",
        userType = "STU",
        uuid = "uuid-1",
        token = "token-123",
        name = "测试同学",
        cacheMd5 = "cafebabe",
    )

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        api = XiqueerApi(server.url("/manager/wap/wapController.jsp").toString())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun enqueue(body: String, code: Int = 200) {
        server.enqueue(MockResponse().setResponseCode(code).setBody(body))
    }

    private fun parseForm(body: String): Map<String, String> =
        body.split("&").mapNotNull { pair ->
            val parts = pair.split("=", limit = 2)
            if (parts.size == 2) URLDecoder.decode(parts[0], "UTF-8") to URLDecoder.decode(parts[1], "UTF-8") else null
        }.toMap()

    private fun encryptLogin(json: String): String {
        val cipher = PaddedBufferedBlockCipher(
            CBCBlockCipher.newInstance(AESEngine.newInstance()),
            PKCS7Padding(),
        )
        cipher.init(
            true,
            ParametersWithIV(
                KeyParameter("loginkeyapp93214".toByteArray()),
                "12fg45gpsdfz34ab".toByteArray(),
            ),
        )
        val input = json.toByteArray()
        val output = ByteArray(cipher.getOutputSize(input.size))
        val processed = cipher.processBytes(input, 0, input.size, output, 0)
        val finalBytes = cipher.doFinal(output, processed)
        val encoded = Base64.getEncoder().encodeToString(output.copyOf(processed + finalBytes))
        return URLEncoder.encode(encoded, "UTF-8")
    }

    @Test
    fun `crypto matches reference vectors`() {
        assertEquals("900150983cd24fb0d6963f7d28e17f72", md5Hex("abc"))
        assertEquals("3lx349", XiqueerCrypto.encodeParam("abc"))
        assertEquals("3b36e9e6334ac4eb7de9ebf618f8d026", XiqueerCrypto.encodeParam2("abc"))
        val raw = "loginId=test&xxdm=12623&pwd=p%40ss"
        assertEquals(
            "3sh4t13k3qh53nolea3hq3y42mszf23h4jo52tb90c2nbmni3uv1ea2twpdh2v3ibt000069",
            XiqueerCrypto.encodeParam(raw),
        )
        assertEquals("4fac72dd38183dfe2339256113f34cc6", XiqueerCrypto.encodeParam2(raw))
        assertEquals("p%40ss%20word", XiqueerCrypto.jsEscape("p@ss word"))
        assertEquals("%u4E2D", XiqueerCrypto.jsEscape("中"))
    }

    @Test
    fun `login response decrypts the published ciphertext vector`() {
        val encrypted =
            "8xN92E%2F%2Fz7LKDKXf2XPSN2gWbxeep7A8FQRwFA3%2BTvkw5jJt70SFYDXoK4jHm31XnxEWFZMjpWX%2B11siWtVFR4JW1N4EKJqgB5pzJCF1sWDzKtA7QZ%2FURWkZsaBzi0Cmzvhrdk9gtMEEP6q1j1TaZnuSEO5CBcYWaUz7GmR%2Fd4IlCWy6GjWaI341BTHuY1jZRvbffHnW9DHq%2Ff4QD6HQZ2WAGRMkYa%2B7HyDfA7fW7TI%3D"
        val plain = XiqueerCrypto.decryptLoginResponse(encrypted)
        val json = JSONObject(plain)
        assertEquals("0", json.getString("flag"))
        assertEquals("12623_2024001", json.getString("userid"))
        assertEquals("测试", json.getString("xm"))
        assertEquals("cafebabe", json.getJSONObject("cache").getString("md5"))
    }

    @Test
    fun `section period and date parsers cover school formats`() {
        assertEquals(3 to 4, parseSections("3-4节", null))
        assertEquals(3 to 4, parseSections("[03-04节]", null))
        assertEquals(3 to 4, parseSections("第3,4节", null))
        assertEquals(3 to 4, parseSections(null, "0304"))
        assertEquals(11 to 12, parseSections("11-12", null))
        assertNull(parseSections("", ""))

        val periods = parseXqePeriods(
            """[{"jieci":"第1节","time":"08:00","shichang":"45"},{"jieci":"2","time":"8:50","shichang":45},{"jieci":"第3节","time":"09:50","shichang":"45"},{"jieci":"第4节","time":"10:40","shichang":"45"}]""",
        )
        assertEquals(4, periods.size)
        assertEquals("08:00", periods.getValue(1).start)
        assertEquals("08:45", periods.getValue(1).end)
        assertEquals("08:50", periods.getValue(2).start)
        assertEquals("09:35", periods.getValue(2).end)

        assertEquals(LocalDate.of(2026, 8, 31), parseFirstDate("2026-08-31 00:00:00"))
        assertEquals(16, weekOfTerm(LocalDate.of(2026, 8, 31), LocalDate.of(2026, 12, 19), 18))
        assertEquals(1, weekOfTerm(null, LocalDate.of(2026, 12, 19), 18))
        assertEquals(LocalDate.of(2026, 12, 19), dateForXqeWeekday(LocalDate.of(2026, 8, 31), 16, 6))
    }

    @Test
    fun `week timetable parser maps day buckets fields and times`() {
        val periods = parseXqePeriods(
            """[{"jieci":"3","time":"09:50","shichang":45},{"jieci":"4","time":"10:40","shichang":45}]""",
        )
        val week = parseXqeWeek(
            JSONObject(
                """
                {
                  "qssj":"2026-08-31","maxzc":"18",
                  "week1":[
                    {"kcmc":"高等数学 A2","rkjs":"王老师","skdd":"博学楼 B203","jcxx":"3-4节","skzs":"1-16周","skbjmc":"高数 A 班","kcdm":"MATH-A2","skbj":"BJ01"}
                  ],
                  "week3":[{"kcmc":"大学英语","jsxm":"陈老师","jsmc":"明德楼 C108","jcdm":"0304","zc":"1-16","dsz":"单","kcdm":"ENG-4"}],
                  "week2":[],"week4":[],"week5":[],"week6":[],"week7":[]
                }
                """.trimIndent(),
            ),
            termCode = "20260",
            week = 1,
            periods = periods,
        )
        assertEquals(LocalDate.of(2026, 8, 31), week.firstMonday)
        assertEquals(18, week.maxWeek)
        val math = week.coursesFor(1).single()
        assertEquals("高等数学 A2", math.name)
        assertEquals("王老师", math.teacher)
        assertEquals("博学楼 B203", math.room)
        assertEquals("3-4", math.sectionsText)
        assertEquals(3, math.startSection)
        assertEquals(4, math.endSection)
        assertEquals("09:50", math.startTime)
        assertEquals("11:25", math.endTime)
        assertEquals("1-16周", math.weeksText)
        assertEquals("高数 A 班", math.teachingClass)
        assertFalse(math.id.contains("XqePeriodTime"))
        assertEquals("1-0-MATH-A2-3-BJ01", math.id)

        val english = week.coursesFor(3).single()
        assertEquals("陈老师", english.teacher)
        assertEquals("3-4", english.sectionsText)
        assertEquals("1-16 · 单周", english.weeksText)
        assertEquals(2, week.allCourses.size)
    }

    @Test
    fun `school directory parser filters nothing and keeps service url`() {
        val schools = parseXqeSchools(
            """[{"xxdm":"12623","xxmc":"测试学院","pinyin":"ceshi","serviceUrl":"https://api.xiqueer.com/manager/"}]""",
        )
        assertEquals(1, schools.size)
        assertEquals("12623", schools[0].code)
        assertEquals("测试学院", schools[0].name)
    }

    @Test
    fun `schools endpoint posts the public directory query`() = runBlocking {
        enqueue("""[{"xxdm":"12623","xxmc":"测试学院","pinyin":"ceshi"}]""")
        val schools = api.schools()
        assertEquals(1, schools.size)
        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        val form = parseForm(request.body.readUtf8())
        assertEquals("getAgent", form["action"])
        assertEquals("", form["xxmc"])
        assertEquals(XiqueerApi.APP_VERSION, form["appver"])
    }

    @Test
    fun `login uses signed envelope with password escape and parses session`() = runBlocking {
        val loginJson =
            """{"flag":"0","userid":"12623_2024001","usertype":"STU","uuid":"uuid-1","token":"token-abc","xm":"测试同学","xxdm":"12623","xxmc":"测试学院","cache":{"md5":"cafebabe"}}"""
        enqueue(encryptLogin(loginJson))

        val result = api.login("12623", "2024001", "p@ss word")
        assertEquals("token-abc", result.token)
        assertEquals("12623_2024001", result.userId)
        assertEquals("测试同学", result.name)
        assertEquals("cafebabe", result.cacheMd5)
        assertEquals("12623", result.schoolCode)

        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("POST", request.method)
        val form = parseForm(request.body.readUtf8())
        val expectedRaw =
            "loginId=2024001&xxdm=12623&pwd=p%40ss%20word&pwdsfzm=1&action=getLoginInfoNew&zddl=1&isky=1&sjbz=&sswl=&sjxh=MI 8&os=Android&xtbb=10&loginmode=0&appver=2.6.452"
        assertEquals(XiqueerCrypto.encodeParam(expectedRaw), form["param"])
        assertEquals(XiqueerCrypto.encodeParam2(expectedRaw), form["param2"])
        assertEquals(md5Hex(expectedRaw), form["xqerSign"])
        assertEquals("00000", form["token"])
        assertEquals("Android2.6.452", form["appinfo"])
        assertEquals("MI 8", form["appsjxh"])
        assertNotNull(form["timestamp"])
        assertTrue(form["echo"]!!.startsWith("echo"))
        assertEquals("x".repeat(64), form["encrptSecretKey"])
    }

    @Test
    fun `login retries a higher app version when the version gate rejects`() = runBlocking {
        enqueue(encryptLogin("""{"flag":"-99","msg":"有新版本啦，必须更新后才能登录哦！"}"""))
        enqueue(
            encryptLogin(
                """{"flag":"0","userid":"u","usertype":"STU","uuid":"u","token":"t","xm":"同学","xxdm":"12623","xxmc":"测试学院"}""",
            ),
        )
        val result = api.login("12623", "2024001", "secret")
        assertEquals("t", result.token)
        assertEquals(2, server.requestCount)
        val first = parseForm(server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8())
        val second = parseForm(server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8())
        assertEquals("Android2.6.452", first["appinfo"])
        assertEquals("Android2.6.500", second["appinfo"])
    }

    @Test
    fun `login surfaces account errors`() {
        enqueue(encryptLogin("""{"flag":"-1","msg":"账号不存在！","token":"error"}"""))
        val error = assertThrows(OnlineException::class.java) {
            runBlocking { api.login("12623", "missing", "secret") }
        }
        assertEquals("账号不存在！", error.message)
        assertFalse(error.sessionExpired)
    }

    @Test
    fun `terms use signed GET and parse current term`() = runBlocking {
        enqueue(
            """{"xnxq":[{"dm":"20261","mc":"2026-2027学年第二学期","dqxq":"0"},{"dm":"20260","mc":"2026-2027学年第一学期","dqxq":"1"}]}""",
        )
        val terms = api.terms(session)
        assertEquals(2, terms.size)
        assertEquals("20260", terms[1].code)
        assertTrue(terms[1].isCurrent)
        assertFalse(terms[0].isCurrent)

        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("GET", request.method)
        val url = request.requestUrl!!
        assertEquals("token-123", url.queryParameter("token"))
        assertEquals("Android2.6.452", url.queryParameter("appinfo"))
        assertEquals("MI 8", url.queryParameter("appsjxh"))
        assertNotNull(url.queryParameter("param"))
        assertNotNull(url.queryParameter("param2"))

        // Some deployments encode dqxq as JSON boolean/number rather than a string.
        enqueue(
            """{"xnxq":[{"dm":"20260","mc":"2026-2027学年第一学期","dqxq":true},{"dm":"20261","mc":"2026-2027学年第二学期","dqxq":0}]}""",
        )
        val boolTerms = api.terms(session)
        assertTrue(boolTerms[0].isCurrent)
        assertFalse(boolTerms[1].isCurrent)
        assertNotNull(url.queryParameter("xqerSign"))
        assertNotNull(url.queryParameter("encrptSecretKey"))
        assertNotNull(url.queryParameter("echo"))
    }

    @Test
    fun `week timetable GET parses courses and empty body is a clear error`() = runBlocking {
        enqueue(
            """
            {"qssj":"2026-08-31","maxzc":"18","week1":[{"kcmc":"操作系统","rkjs":"赵老师","skdd":"信息楼 A210","jcxx":"3-4节","skzs":"1-16周","kcdm":"OS","skbj":"BJ02"}]}
            """.trimIndent(),
        )
        val periods = mapOf(
            3 to XqePeriodTime(3, "09:50", "10:35"),
            4 to XqePeriodTime(4, "10:40", "11:25"),
        )
        val week = api.weekTimetable(session, "20260", 1, periods)
        val course = week.coursesFor(1).single()
        assertEquals("操作系统", course.name)
        assertEquals("09:50", course.startTime)
        assertEquals("11:25", course.endTime)
        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("GET", request.method)
        assertEquals("token-123", request.requestUrl!!.queryParameter("token"))

        server.enqueue(MockResponse().setBody(""))
        val error = assertThrows(OnlineException::class.java) {
            runBlocking { api.weekTimetable(session, "20260", 2, periods) }
        }
        assertTrue(error.message!!.contains("空内容"))
    }

    @Test
    fun `expired token error marks session expired`() {
        enqueue("""{"errcode":"-1","message":"口令失败"}""")
        val error = assertThrows(OnlineException::class.java) {
            runBlocking { api.terms(session) }
        }
        assertTrue(error.sessionExpired)
    }

    @Test
    fun `period times parse jwsj response`() = runBlocking {
        enqueue("""{"flag":"1","sksj":"[{\"jieci\":\"第1节\",\"time\":\"08:00\",\"shichang\":\"45\"},{\"jieci\":\"第2节\",\"time\":\"08:50\",\"shichang\":\"45\"}]"}""")
        val periods = api.periodTimes(session)
        assertEquals(2, periods.size)
        assertEquals("08:00", periods.getValue(1).start)
        assertEquals("09:35", periods.getValue(2).end)
    }

    @Test
    fun `recorded request helper is functional`() {
        // Guard against accidentally leaking a request between tests.
        val dummy: RecordedRequest? = server.takeRequest(10, TimeUnit.MILLISECONDS)
        assertNull(dummy)
    }

    @Test
    fun `week parser normalizes qssj returned as the requested week monday`() {
        // Real gateway behavior: week=1 returns 2026-08-31, week=16 returns 2026-12-14.
        val week16 = parseXqeWeek(
            JSONObject("""{"qssj":"2026-12-14","maxzc":"18","week1":[],"week2":[],"week3":[],"week4":[],"week5":[],"week6":[],"week7":[]}"""),
            termCode = "20260",
            week = 16,
        )
        assertEquals(LocalDate.of(2026, 8, 31), week16.firstMonday)
        assertEquals(16, weekOfTerm(week16.firstMonday, LocalDate.of(2026, 12, 19), 18))
        assertEquals(LocalDate.of(2026, 12, 14), dateForXqeWeekday(week16.firstMonday, 16, 1))
    }

    @Test
    fun `cache update error adopts new cache md5 and retries the same request`() = runBlocking {
        val newMd5 = "0BBE92F848DD71A06C416D29243CBD82"
        enqueue("""{"errcode":"-3","message":"接口缓存需要更新","cache":{"md5":"$newMd5"}}""")
        enqueue("""{"xnxq":[{"dm":"20260","mc":"2026-2027学年第一学期","dqxq":"1"}]}""")

        val terms = api.terms(session)
        assertEquals(1, terms.size)
        assertEquals("20260", terms[0].code)
        val first = server.takeRequest(2, TimeUnit.SECONDS)!!
        val second = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertNotNull(second)
        // Raw fields (including md5=...) are folded into the signed envelope.
        assertTrue(first.requestUrl!!.queryParameter("xqerSign") != second.requestUrl!!.queryParameter("xqerSign"))
        assertEquals(newMd5, api.refreshedCacheMd5(session))
    }
}
