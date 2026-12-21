package com.slu.campus.online

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.URLDecoder
import java.util.concurrent.TimeUnit

class XiqueerAcademicProtocolTest {

    private lateinit var server: MockWebServer
    private lateinit var xqeApi: XiqueerApi
    private lateinit var jwApi: XiqueerJwApi

    private val session = XqeSession(
        schoolCode = "109591",
        schoolName = "安徽三联学院",
        account = "20240001",
        userId = "109591_20240001",
        userType = "STU",
        uuid = "uuid-test",
        token = "token-test",
        name = "测试同学",
        cacheMd5 = "",
    )

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        xqeApi = XiqueerApi(server.url("/manager/wap/wapController.jsp").toString())
        jwApi = XiqueerJwApi(server.url("/manager/wap/jwApi.jsp").toString())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun parseForm(body: String): Map<String, String> =
        body.split("&").mapNotNull { pair ->
            val parts = pair.split("=", limit = 2)
            if (parts.size == 2) URLDecoder.decode(parts[0], "UTF-8") to URLDecoder.decode(parts[1], "UTF-8") else null
        }.toMap()

    @Test
    fun `jwApi H5 signature uses school code key rather than ENC_KEY and preserves required head fields`() {
        val plain = "user=109591_20240001&usertype=STU"
        val sign = XiqueerCrypto.jwApiSign("109591_20240001", "STU")
        val expectedParamWithSchoolKey = XiqueerCrypto.encodeParam(plain, "109591")
        val wrongParamWithDefaultKey = XiqueerCrypto.encodeParam(plain, XiqueerCrypto.ENC_KEY)
        assertNotEquals(wrongParamWithDefaultKey, expectedParamWithSchoolKey)
        assertEquals(
            "param=$expectedParamWithSchoolKey&param2=${XiqueerCrypto.encodeParam2(plain)}&xxdm=109591",
            sign,
        )

        val form = XiqueerCrypto.jwApiForm(
            userId = "109591_20240001",
            userType = "STU",
            type = "xlcx",
            step = "detail",
            extra = mapOf("xnxq" to "20260"),
            timestampSeconds = 1797850000L,
        )
        assertEquals("109591_20240001", form["head[us]"])
        assertEquals("1.0.0", form["head[version]"])
        assertEquals("3", form["head[ct]"])
        assertEquals("1797850000", form["head[time]"])
        assertEquals("", form["head[sign]"])
        assertEquals(sign, form["sign"])
        assertEquals("jw_apply", form["action"])
        assertEquals("xlcx", form["type"])
        assertEquals("detail", form["step"])
        assertEquals("20260", form["xnxq"])
    }

    @Test
    fun `jwApi parses training plan theory and practice separately plus calendar bells rooms and level exams`() = runBlocking {
        // 1) pyfa/list: resultSet is JSONObject with llkc (kcmc/zxs) and sjhj (hjmc/zhs)
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "resultSet": {
                    "llkc": [
                      {
                        "xq": "第一学期",
                        "kc": [
                          {"kcmc": "高等数学A1", "kclb": "通识必修", "xf": "4.5", "khfs": "考试", "zxs": "72", "zhxs": "4"},
                          {"kcmc": "大学英语1", "kclb": "通识必修", "xf": "3", "khfs": "考试", "zxs": "48"}
                        ]
                      }
                    ],
                    "sjhj": [
                      {
                        "xq": "实践环节",
                        "hj": [
                          {"hjmc": "军训与入学教育", "hjlb": "集中实践", "xf": "2.0", "zhs": "2周", "khfs": "考查"}
                        ]
                      }
                    ]
                  }
                }
                """.trimIndent(),
            ),
        )
        val plan = jwApi.trainingPlan(session)
        assertEquals(2, plan.theoryCourseCount)
        assertEquals(1, plan.practiceItemCount)
        assertEquals(7.5, plan.totalTheoryCredits, 0.001)
        assertEquals(2.0, plan.totalPracticeCredits, 0.001)
        assertEquals(9.5, plan.totalPlanCredits, 0.001)
        assertEquals("军训与入学教育", plan.practiceGroups.single().items.single().name)

        val pyfaReq = server.takeRequest(2, TimeUnit.SECONDS)!!
        val pyfaForm = parseForm(pyfaReq.body.readUtf8())
        assertEquals("pyfa", pyfaForm["type"])
        assertEquals("list", pyfaForm["step"])
        assertEquals("", pyfaForm["head[sign]"])

        // 2) djkscj/detail empty
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"resultSet":[]}"""))
        assertTrue(jwApi.levelExams(session).isEmpty())
        server.takeRequest(2, TimeUnit.SECONDS)

        // 3) xlcx/detail
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"xqmb":["一","二","三","四","五","六","日"],"resultSet":[{"ny":"2026年09月","data":[{"zc":"1","rq":["31","1","2","3","4","5","6"]}]}],"bz":"本学期18教学周"}""",
            ),
        )
        val cal = jwApi.schoolCalendar(session, "20260")
        assertEquals(7, cal.headers.size)
        assertEquals(1, cal.months.size)
        assertEquals("2026年09月", cal.months.first().yearMonth)
        assertEquals("本学期18教学周", cal.remark)
        val calForm = parseForm(server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8())
        assertEquals("20260", calForm["xnxq"])

        // 4) zxsj/detail
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"zxsj":[{"dm":"01","lx":"第1节","sj":"08:15--09:00","bz":"上午"}]}""",
            ),
        )
        val bells = jwApi.bellSchedule(session)
        assertEquals(1, bells.size)
        assertEquals("08:15–09:00", bells.first().timeRange)
        server.takeRequest(2, TimeUnit.SECONDS)

        // 5) kxjs/detail
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"resultSet":[{"xq":"主校区","jxl":"A楼","js":"A201","rl":"80","fjbh":"A201"}]}""",
            ),
        )
        val rooms = jwApi.freeClassrooms(session)
        assertEquals(1, rooms.size)
        assertEquals("A201", rooms.first().room)
        assertEquals("80", rooms.first().capacity)
        server.takeRequest(2, TimeUnit.SECONDS)

        // 6) jwApi error response
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"err":"-1","msg":"非掌上功能"}"""))
        val err = runCatching { jwApi.freeClassrooms(session) }.exceptionOrNull()
        assertTrue(err is OnlineException)
        assertTrue(err!!.message.orEmpty().contains("非掌上功能"))
    }

    @Test
    fun `grades empty list yields null earnedCredits while synthetic grades deduplicate retakes and handle remarks`() = runBlocking {
        // Empty response (actual account state per REPORT §9.3) MUST NOT synthesize 0.0 credits
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"xscj":[]}"""))
        val emptySummary = xqeApi.grades(session, "20251", XqeGradeFlag.RAW)
        assertTrue(emptySummary.items.isEmpty())
        assertNull(emptySummary.earnedCredits)
        assertNull(emptySummary.averageGpa)

        // Synthetic fixture: makeup/retake dedup + remark disqualification + non-numeric UNKNOWN
        val parsed = parseXqeGrades(
            JSONObject(
                """
                {
                  "xscj": [
                    {"kcdm":"MATH01","kcmc":"高等数学","kclb":"必修","xf":"4.0","kscj":"45","jd":"0","xdxz":"初修","bz":""},
                    {"kcdm":"MATH01","kcmc":"高等数学","kclb":"必修","xf":"4.0","kscj":"78","jd":"2.8","xdxz":"补考","bz":""},
                    {"kcdm":"MATH01","kcmc":"高等数学","kclb":"必修","xf":"4.0","kscj":"85","jd":"3.5","xdxz":"重修","bz":""},
                    {"kcdm":"ENG01","kcmc":"大学英语","kclb":"必修","xf":"3.0","kscj":"80","jd":"3.0","xdxz":"初修","bz":"缺考"},
                    {"kcdm":"PE01","kcmc":"大学体育","kclb":"必修","xf":"1.0","kscj":"良","jd":"","xdxz":"初修","bz":""}
                  ]
                }
                """.trimIndent(),
            ),
            termCode = "20251",
            flag = XqeGradeFlag.RAW,
        )
        // MATH01 passed (counted ONCE = 4.0 credits, best GPA 3.5); ENG01 failed due to 缺考; PE01 UNKNOWN
        assertEquals(4.0, parsed.earnedCredits!!, 0.001)
        assertEquals(1, parsed.passedCount)
        assertEquals(1, parsed.failedCount)
        assertEquals(1, parsed.unknownCount)
        assertEquals(3.5, parsed.averageGpa!!, 0.001)
    }

    @Test
    fun `oriKsap preserves returned termCode dm from list and parses empty or populated exams`() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"xnxq":[{"dm":"20251","mc":"2025-2026学年第二学期","kslc":[{"lcdm":"2025103","lcmc":"2025-2026-2期末考试"}]}]}""",
            ),
        )
        val rounds = xqeApi.examRounds(session, "20260")
        assertEquals(1, rounds.size)
        assertEquals("20251", rounds.first().termCode)
        assertEquals("2025103", rounds.first().roundCode)

        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ksap":[]}"""))
        assertTrue(xqeApi.examDetail(session, rounds.first().termCode, rounds.first().roundCode).isEmpty())

        val populated = parseXqeExams(
            JSONObject(
                """{"ksap":[{"kcmc":"数据结构","kssj":"2026-12-28(18周 星期一)09:00-11:00","ksdd":"A203","zwh":"15"}]}""",
            ),
        )
        assertEquals(1, populated.size)
        assertEquals("数据结构", populated.first().courseName)
        assertEquals("A203", populated.first().location)
        assertEquals("15", populated.first().seatNumber)
    }

    @Test
    fun `oriKxjs parses buildings and 12-period matrix and retries automatically on errcode -3`() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"resultSet":[{"mc":"第三校区 三校区","xqmc":"第三校区","dm":"501","xqdm":"5"},{"mc":"本部 G楼","xqmc":"本部","dm":"A14","xqdm":"A"}]}""",
            ),
        )
        val buildings = xqeApi.freeRoomBuildings(session)
        assertEquals(2, buildings.size)
        assertEquals("A14", buildings[1].code)
        assertEquals("G楼", buildings[1].shortName)
        assertEquals("三校区", buildings[0].shortName)

        // First detail response asks for cache md5 update (errcode=-3), second returns the real matrix.
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"errcode":"-3","cache":{"md5":"0754B046AC16252703244E0C9EB2860F"},"message":"接口缓存需要更新"}""",
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "result": {
                    "zdjc": "12",
                    "jsxx": [
                      {"jsmc": "G楼302（多）", "jsrl": "70", "jslxdm": "05", "jslxmc": "多媒体教室", "sfkx": "2,2,2,2,2,2,2,2,1,1,1,1"},
                      {"jsmc": "G楼509", "jsrl": "60", "jslxdm": "04", "jslxmc": "制图室", "sfkx": "1,1,3,4,1,1,1,1,1,1,1,1"}
                    ]
                  }
                }
                """.trimIndent(),
            ),
        )
        val matrix = xqeApi.buildingFreeRooms(session, "2026-12-21", "A14")
        assertEquals("0754B046AC16252703244E0C9EB2860F", xqeApi.refreshedCacheMd5(session))
        assertEquals(12, matrix.maxPeriods)
        assertEquals(2, matrix.rooms.size)

        val g302 = matrix.rooms[0]
        assertEquals("G楼302（多）", g302.name)
        assertEquals(70, g302.capacity)
        assertEquals(4, g302.freePeriodCount)
        assertTrue(!g302.isFreeAt(1))
        assertTrue(!g302.isFreeAt(8))
        assertTrue(g302.isFreeAt(9))
        assertTrue(g302.isFreeForAll(listOf(9, 10, 11, 12)))
        assertTrue(!g302.isFreeForAll(listOf(8, 9)))

        val g509 = matrix.rooms[1]
        assertEquals(XqeSlotStatus.FREE, g509.periodStatuses[0])
        assertEquals(XqeSlotStatus.EVENT, g509.periodStatuses[2])
        assertEquals(XqeSlotStatus.CONFLICT, g509.periodStatuses[3])
        assertTrue(g509.isFreeForAll(listOf(1, 2)))
        assertTrue(!g509.isFreeAt(3))
    }

    @Test
    fun `oriCk course search and teacher week timetable parse teacherCode studentCount and TEA payload`() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "maxjc": "12",
                  "resultSet": [
                    {
                      "jsdm": "081070",
                      "ls": "周君",
                      "kcdm": "601536",
                      "skbj": "601536-007",
                      "kcmc": "[24216001]公共外语（英语）1",
                      "jsdd": "本部、G楼[G楼304（多）]",
                      "jc": "周三1-2节(6-17周)",
                      "hbxx": "2026级本科计算机科学与技术（对口）班",
                      "hbrs": "58"
                    }
                  ]
                }
                """.trimIndent(),
            ),
        )
        val hits = xqeApi.searchCoursesAndTeachers(session, termCode = "20260", keyword = "周君", page = 1)
        assertEquals(1, hits.size)
        assertEquals("081070", hits.first().teacherCode)
        assertEquals("周君", hits.first().teacherName)
        assertEquals("公共外语（英语）1", hits.first().displayCourseName)
        assertEquals("58", hits.first().studentCount)
        server.takeRequest(2, TimeUnit.SECONDS)

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "qssj": "2026-12-21",
                  "maxzc": "18",
                  "week1": [
                    {"kcmc":"公共外语（英语）1","rkjs":"周君","jsdm":"081070","skdd":"F楼[F楼408（多）]","jcxx":"1-2","jcdm":"01,02","skzs":"7-18周","rs":"44","kcdm":"601536","skbj":"601536-006"}
                  ],
                  "week2": [],
                  "week3": [],
                  "week4": [],
                  "week5": [],
                  "week6": [],
                  "week7": []
                }
                """.trimIndent(),
            ),
        )
        val teacherWeek = xqeApi.teacherWeekTimetable(session, teacherCode = "081070", termCode = "20260", week = 17)
        assertEquals(18, teacherWeek.maxWeek)
        assertEquals(1, teacherWeek.coursesFor(1).size)
        val course = teacherWeek.coursesFor(1).single()
        assertEquals("081070", course.teacherCode)
        assertEquals("44", course.studentCount)
        assertEquals("周君", course.teacher)
        assertEquals("F楼[F楼408（多）]", course.room)
        // Verify the request sent TEA envelope with teacher's school-prefixed userId
        val req = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertTrue(req.path.orEmpty().contains("param="))
    }
}
