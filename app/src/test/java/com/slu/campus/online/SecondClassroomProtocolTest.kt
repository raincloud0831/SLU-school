package com.slu.campus.online

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.util.concurrent.TimeUnit

class SecondClassroomProtocolTest {

    private lateinit var server: MockWebServer
    private lateinit var api: SecondClassroomApi

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        api = SecondClassroomApi(
            baseUrl = server.url("/api/app/client/v1/").toString(),
            ossEndpointBaseUrl = server.url("/oss/").toString(),
            allowLiveWriteSubmit = true, // local MockWebServer only; production guard tested separately via prodApi
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `params codec matches exact captured submit wire bytes and decoded fixture`() {
        // Exact wire body from F:\SLU-2class-capture\deliverables\submit_request_wire.txt (631 bytes)
        val expectedWire =
            "params=%257B%2522projectId%2522%3A150%2C%2522optionId%2522%3A368%2C%2522startTime%2522%3A1797782400000%2C%2522relateActivityId%2522%3Anull%2C%2522relateActivityName%2522%3A%2522%2522%2C%2522endTime%2522%3A1797782400000%2C%2522report%2522%3A%2522Interface%2520capture%2520test%2520draft%2520not%2520submitted%2522%2C%2522joinNumber%2522%3A1%2C%2522urls%2522%3A%255B%257B%2522id%2522%3A0%2C%2522url%2522%3A%2522https%3A%2F%2Fgytx-2ketang.oss-cn-hangzhou.aliyuncs.com%2Factivity%2F1797849717000%2Fslu_capture_test.png%2522%2C%2522name%2522%3A%25221slu_capture_test.png%2522%2C%2522size%2522%3A30520%2C%2522type%2522%3A1%257D%255D%257D"

        val shanghaiMidnight = EvaluateApplyPayload.dateToShanghaiEpochMs(LocalDate.of(2026, 12, 21))
        assertEquals(1797782400000L, shanghaiMidnight)

        val payload = EvaluateApplyPayload(
            projectId = 150L,
            optionId = 368L,
            startTime = shanghaiMidnight,
            relateActivityId = null,
            relateActivityName = "",
            endTime = shanghaiMidnight,
            report = "Interface capture test draft not submitted",
            joinNumber = 1,
            urls = listOf(
                EvaluateAttachment(
                    id = 0L,
                    url = "https://gytx-2ketang.oss-cn-hangzhou.aliyuncs.com/activity/1797849717000/slu_capture_test.png",
                    name = "1slu_capture_test.png",
                    size = 30520L,
                    type = 1,
                ),
            ),
        )

        val actualWire = SecondClassroomCodec.encodeFormBody(payload.toOrderedMap())
        assertEquals(631, actualWire.toByteArray(Charsets.UTF_8).size)
        assertEquals(expectedWire, actualWire)

        val decodedJson = SecondClassroomCodec.decodeParamsValue(actualWire)
        val parsed = JSONObject(decodedJson)
        assertEquals(150, parsed.getInt("projectId"))
        assertEquals(368, parsed.getInt("optionId"))
        assertEquals(1797782400000L, parsed.getLong("startTime"))
        assertTrue(parsed.has("relateActivityId"))
        assertTrue(parsed.isNull("relateActivityId"))
        assertEquals("", parsed.getString("relateActivityName"))
        assertEquals(1, parsed.getInt("joinNumber"))
        assertEquals(1, parsed.getJSONArray("urls").length())
        assertEquals(
            "https://gytx-2ketang.oss-cn-hangzhou.aliyuncs.com/activity/1797849717000/slu_capture_test.png",
            parsed.getJSONArray("urls").getJSONObject(0).getString("url"),
        )
    }

    @Test
    fun `params codec preserves Chinese text null fields URLs arrays and nested objects`() {
        val complex = linkedMapOf<String, Any?>(
            "title" to "安徽三联学院 · 综合测评",
            "nullable" to null,
            "url" to "https://win.9xueqi.com/#/service/evaluate?a=1&b=2#top",
            "tags" to listOf("社会实践", null, 42),
            "nested" to linkedMapOf("empty" to "", "ok" to true),
        )
        val encoded = SecondClassroomCodec.encodeParamsValue(complex)
        assertEquals("%257B%257D", SecondClassroomCodec.encodeParamsValue(emptyMap<String, Any?>()))

        val decoded = SecondClassroomCodec.decodeParamsValue(encoded)
        val obj = JSONObject(decoded)
        assertEquals("安徽三联学院 · 综合测评", obj.getString("title"))
        assertTrue(obj.has("nullable") && obj.isNull("nullable"))
        assertEquals("https://win.9xueqi.com/#/service/evaluate?a=1&b=2#top", obj.getString("url"))
        assertEquals("社会实践", obj.getJSONArray("tags").getString(0))
        assertTrue(obj.getJSONArray("tags").isNull(1))
        assertEquals(42, obj.getJSONArray("tags").getInt(2))
        assertTrue(obj.getJSONObject("nested").getBoolean("ok"))
    }

    @Test
    fun `login sends encoded form body parses text-plain JSON and omits Bearer prefix`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/plain;charset=utf-8")
                .setBody("""{"code":0,"data":{"access_token":"tok-raw-value"},"msg":"ok","timestamp":1,"token":""}"""),
        )
        val token = api.login("10959", "20240001", "secret-pass")
        assertEquals("tok-raw-value", token)

        val loginReq = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("POST", loginReq.method)
        assertEquals("/api/app/client/v1/token", loginReq.path)
        assertNull(loginReq.getHeader("Authorization"))
        val decodedLogin = JSONObject(SecondClassroomCodec.decodeParamsValue(loginReq.body.readUtf8()))
        assertEquals("10959", decodedLogin.getString("schoolCode"))
        assertEquals("20240001", decodedLogin.getString("code"))
        assertEquals("secret-pass", decodedLogin.getString("password"))
        assertEquals("", decodedLogin.getString("openId"))

        // Authenticated GET sends raw Authorization token (NO Bearer prefix)
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/plain;charset=utf-8")
                .setBody(
                    """{"code":0,"data":{"schoolRestFul":{"serviceName":"校园服务","list":[{"id":1,"name":"综合测评","router":"/service/evaluate"}]},"mine":[{"id":2,"name":"我的活动","router":"/myAcitivty/0"}],"tabBar":[{"id":0,"name":"首页","router":"/"}]},"msg":"ok"}""",
                ),
        )
        val modules = api.userModules(token)
        assertEquals("校园服务", modules.schoolServiceTitle)
        assertEquals(1, modules.schoolServices.size)
        assertEquals("/service/evaluate", modules.schoolServices.first().router)
        assertEquals(1, modules.mine.size)
        assertEquals(1, modules.tabBar.size)

        val modReq = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("tok-raw-value", modReq.getHeader("Authorization"))
        assertFalse(modReq.getHeader("Authorization").orEmpty().startsWith("Bearer "))
        assertEquals("/api/app/client/v1/user/modules?params=%257B%257D", modReq.path)
    }

    @Test
    fun `code 10001 marks tokenExpired and empty or HTTP errors throw cleanly`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/plain;charset=utf-8")
                .setBody("""{"code":10001,"data":null,"msg":"登录已过期"}"""),
        )
        val expiredErr = runCatching { api.achievementDetail("stale-token") }.exceptionOrNull()
        assertTrue(expiredErr is SecondClassroomApiException)
        assertTrue((expiredErr as SecondClassroomApiException).tokenExpired)
        assertEquals(10001, expiredErr.code)

        server.enqueue(MockResponse().setResponseCode(200).setBody("   "))
        val emptyErr = runCatching { api.achievementDetail("tok") }.exceptionOrNull()
        assertTrue(emptyErr is SecondClassroomApiException)
        assertFalse((emptyErr as SecondClassroomApiException).tokenExpired)

        server.enqueue(MockResponse().setResponseCode(502).setBody("Bad Gateway"))
        val httpErr = runCatching { api.achievementDetail("tok") }.exceptionOrNull()
        assertNotNull(httpErr)
    }

    @Test
    fun `live production write guard blocks submit and oss upload while mock server verifies contract`() = runBlocking {
        val prodApi = SecondClassroomApi(allowLiveWriteSubmit = false)
        val samplePayload = EvaluateApplyPayload(
            projectId = 150L,
            optionId = 368L,
            startTime = 1797782400000L,
            relateActivityId = null,
            relateActivityName = "",
            endTime = 1797782400000L,
            report = "Interface capture test draft not submitted",
            joinNumber = 1,
            urls = listOf(
                EvaluateAttachment(
                    id = 0L,
                    url = "https://gytx-2ketang.oss-cn-hangzhou.aliyuncs.com/activity/1797849717000/slu_capture_test.png",
                    name = "1slu_capture_test.png",
                    size = 30520L,
                    type = 1,
                ),
            ),
        )
        val blockedSubmit = runCatching { prodApi.submitEvaluateApply("tok", samplePayload) }.exceptionOrNull()
        assertTrue(blockedSubmit is SecondClassroomApiException)
        assertEquals(SecondClassroomApi.WRITE_BLOCKED_CODE, (blockedSubmit as SecondClassroomApiException).code)

        val dummySts = AliyunStsCredentials("ak", "sk", "sts-tok", "2026-12-21T20:00:00Z")
        val blockedUpload = runCatching {
            prodApi.uploadAttachmentToOss(dummySts, "proof.png", "image/png", byteArrayOf(1, 2, 3))
        }.exceptionOrNull()
        assertTrue(blockedUpload is SecondClassroomApiException)
        assertEquals(SecondClassroomApi.WRITE_BLOCKED_CODE, (blockedUpload as SecondClassroomApiException).code)

        // Against local MockWebServer: local mock 59999 fixture MUST be treated as business failure, never success
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"code":59999,"data":null,"msg":"抓包测试：提交请求已在本地拦截，未发送到服务器","timestamp":1797849882762,"token":""}"""),
        )
        val mockBlocked = runCatching { api.submitEvaluateApply("tok-mock", samplePayload) }.exceptionOrNull()
        assertTrue(mockBlocked is SecondClassroomApiException)
        assertEquals(59999, (mockBlocked as SecondClassroomApiException).code)
        val submitReq = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("POST", submitReq.method)
        assertEquals("/api/app/client/v1/evaluate/project/apply/add_3_0_1", submitReq.path)
        assertEquals("tok-mock", submitReq.getHeader("Authorization"))
        assertEquals(631, submitReq.body.readUtf8().toByteArray(Charsets.UTF_8).size)

        // Against local MockWebServer: OSS PUT includes STS headers and signature, rejects forbidden extension & >3MB
        server.enqueue(MockResponse().setResponseCode(200).setHeader("ETag", "\"ABC\""))
        val uploadedUrl = api.uploadAttachmentToOss(
            sts = dummySts,
            fileName = "slu_capture_test.png",
            mimeType = "image/png",
            bytes = byteArrayOf(1, 2, 3, 4),
            timestampMs = 1797849717000L,
        )
        assertTrue(uploadedUrl.endsWith("/activity/1797849717000/slu_capture_test.png"))
        val putReq = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("PUT", putReq.method)
        assertEquals("sts-tok", putReq.getHeader("x-oss-security-token"))
        assertTrue(putReq.getHeader("authorization").orEmpty().startsWith("OSS ak:"))

        assertTrue(
            runCatching {
                api.uploadAttachmentToOss(dummySts, "bad.apk", "application/vnd.android.package-archive", byteArrayOf(1))
            }.exceptionOrNull() is SecondClassroomApiException,
        )
        assertTrue(
            runCatching {
                api.uploadAttachmentToOss(
                    dummySts,
                    "huge.png",
                    "image/png",
                    ByteArray(SecondClassroomDefaults.MAX_ATTACHMENT_BYTES.toInt() + 1),
                )
            }.exceptionOrNull() is SecondClassroomApiException,
        )
    }

    @Test
    fun `evaluate draft validator enforces exact REPORT 6_3 order and attachment type mapping`() {
        val d1 = LocalDate.of(2026, 12, 21)
        val d0 = LocalDate.of(2026, 12, 20)
        val att = listOf(EvaluateAttachment(0, "https://example/a.png", "1a.png", 100, 1))

        assertEquals("请选择奖项名称", EvaluateApplyPayload.validateDraft(null, d1, d1, "ok", att))
        assertEquals("请选择项目开始日期", EvaluateApplyPayload.validateDraft(368L, null, d1, "ok", att))
        assertEquals("请选择项目结束日期", EvaluateApplyPayload.validateDraft(368L, d1, null, "ok", att))
        assertEquals("结束日期不能小于开始日期", EvaluateApplyPayload.validateDraft(368L, d1, d0, "ok", att))
        assertEquals("请输入总结报告", EvaluateApplyPayload.validateDraft(368L, d1, d1, "   ", att))
        assertEquals("请上传证明材料", EvaluateApplyPayload.validateDraft(368L, d1, d1, "总结报告", emptyList()))
        assertNull(EvaluateApplyPayload.validateDraft(368L, d1, d1, "总结报告", att))

        assertEquals(1, EvaluateAttachment.inferType("photo.png"))
        assertEquals(3, EvaluateAttachment.inferType("report.docx"))
        assertEquals(4, EvaluateAttachment.inferType("table.xlsx"))
        assertEquals(5, EvaluateAttachment.inferType("cert.pdf"))
        assertEquals(6, EvaluateAttachment.inferType("archive.zip"))
        assertTrue(EvaluateAttachment.isForbiddenFileName("shell.php"))
        assertFalse(EvaluateAttachment.isForbiddenFileName("proof.png"))

        assertEquals("24.000", formatSecondClassroomTotalScore(24.0))
        assertEquals("12.345", formatSecondClassroomTotalScore(12.3454))
        assertEquals("0.125", formatSecondClassroomScore(0.125))
    }

    @Test
    fun `live verified schemas parse decimal unit credit classify term records and detail endpoints`() = runBlocking {
        // 1) decimal -> hourUnitShow = 学分
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"code":0,"data":{"decimalPlaces":4,"hourUnit":2,"hourUnitShow":"学分","name":"安徽三联学院","waysConvert":1},"msg":"ok"}""",
            ),
        )
        val cfg = api.platformConfig("tok")
        assertEquals("学分", cfg.scoreUnit)
        assertEquals(4, cfg.decimalPlaces)

        // 2) credit/user/detail -> credit = 100.0
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"code":0,"data":{"faithUpdateTime":null,"blacklist":null,"credit":100.0},"msg":"ok"}""",
            ),
        )
        val credit = api.creditUserDetail("tok")
        assertEquals("100", credit.score)
        assertEquals("信用极好", credit.effectiveLevel)

        // 3) student/achievement/by-classify-list -> classifyScore & hoursRecordList
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"code":0,"data":[{"classifyId":6717,"classifyName":"劳动与社会实践","classifyHours":0.1,"classifyScore":0.1,"minHours":0.0,"hoursRecordList":[{"name":"开学第二课","hours":0.1,"time":1794285276000,"relationId":562661}]}],"msg":"ok"}""",
            ),
        )
        val classify = api.achievementByClassify("tok")
        assertEquals(1, classify.size)
        assertEquals(0.1, classify[0].value, 0.0001)
        assertEquals(1, classify[0].records.size)
        assertEquals("开学第二课", classify[0].records[0].name)

        // 4) student/achievement/by-term-list -> termHours & termNumber & hoursRecordList
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"code":0,"data":[{"termName":"2026-2027学年","termNumber":1,"termHours":0.525,"termHoursUnit":2,"hoursRecordList":[{"name":"心理游园会","hours":0.1,"classifyName":"菁英成长履历","time":1796822771000}]}],"msg":"ok"}""",
            ),
        )
        val terms = api.achievementByTerm("tok")
        assertEquals(1, terms.size)
        assertEquals("2026-2027学年 第1学期", terms[0].termName)
        assertEquals(0.525, terms[0].value, 0.0001)
        assertEquals(1, terms[0].records.size)

        // 5) evaluate/project/apply/info_3_0_1 -> audit flow, optionId & attachments
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"code":0,"data":{"id":160663,"projectId":147,"optionId":363,"projectName":"文体艺术","optionName":"群众性活动","classifyName":"社会责任教育活动","hours":4.0,"scoreUnit":"学时","status":1,"report":"总结内容","startTime":1794931200000,"endTime":1794931200000,"attachment":[{"id":191444,"name":"证明.pdf","size":159931,"type":5,"url":"https://example.test/a.pdf"}],"project":{"id":147,"name":"文体艺术","flowRecordList":[{"auditUser":"指导老师","auditStatus":1,"ltime":1796883902000}]}}}""",
            ),
        )
        val applyDetail = api.evaluateApplyDetail("tok", 160663L)
        assertEquals("待审核", applyDetail.statusLabel)
        assertTrue(applyDetail.canEdit)
        assertTrue(applyDetail.canRepeal)
        assertFalse(applyDetail.canDelete)
        assertEquals(363L, applyDetail.optionId)
        assertEquals(1, applyDetail.attachments.size)
        assertEquals(1, applyDetail.auditSteps.size)
        assertEquals("指导老师", applyDetail.auditSteps[0].auditUser)
        assertEquals("待审核", applyDetail.auditSteps[0].statusLabel)

        // Verify official win.9xueqi.com evaluate/declare status enum:
        // 0=已撤销, 1=待审核, 2=已通过, 3=已驳回; flow auditStatus: 0=待流转, 1=待审核, 2=审批通过, 3=审批驳回
        assertEquals("已撤销", EvaluateRequestRecord(id = 1L, projectName = "p", status = 0).statusLabel)
        assertEquals("待审核", EvaluateRequestRecord(id = 2L, projectName = "p", status = 1).statusLabel)
        assertEquals("已通过", EvaluateRequestRecord(id = 3L, projectName = "p", status = 2).statusLabel)
        assertEquals("已驳回", EvaluateRequestRecord(id = 4L, projectName = "p", status = 3).statusLabel)
        assertEquals("待流转", EvaluateAuditStep(auditUser = "a", auditStatus = 0).statusLabel)
        assertEquals("待审核", EvaluateAuditStep(auditUser = "a", auditStatus = 1).statusLabel)
        assertEquals("审批通过", EvaluateAuditStep(auditUser = "a", auditStatus = 2).statusLabel)
        assertEquals("审批驳回", EvaluateAuditStep(auditUser = "a", auditStatus = 3).statusLabel)
        val passedDetail = applyDetail.copy(status = 2)
        assertEquals("已通过", passedDetail.statusLabel)
        assertFalse(passedDetail.canEdit)
        assertFalse(passedDetail.canRepeal)
        assertFalse(passedDetail.canDelete)
        val rejectedDetail = applyDetail.copy(status = 3)
        assertEquals("已驳回", rejectedDetail.statusLabel)
        assertTrue(rejectedDetail.canEdit)
        assertFalse(rejectedDetail.canRepeal)
        assertTrue(rejectedDetail.canDelete)
        val repealedDetail = applyDetail.copy(status = 0)
        assertEquals("已撤销", repealedDetail.statusLabel)
        assertFalse(repealedDetail.canEdit)
        assertFalse(repealedDetail.canRepeal)
        assertTrue(repealedDetail.canDelete)

        // 6) activity/detail/non-member + notices
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"code":0,"data":{"id":621661,"name":"冬至包饺子","classifyName":"文体素质活动","activityStatus":5,"hours":0.1,"joinMemberCount":52,"peopleLimit":130,"organizationName":"自律委员会","address":"新食堂","guidanceList":[{"name":"张老师"}]}}""",
            ),
        )
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"code":0,"data":{"total":0,"list":[]}}"""))
        val actDetail = api.activityDetail("tok", 621661L)
        assertEquals("冬至包饺子", actDetail.name)
        assertEquals("报名中", actDetail.statusText)
        assertEquals(52, actDetail.joinMemberCount)
        assertEquals(listOf("张老师"), actDetail.guidanceTeachers)

        // 7) organization/detail + activity-list
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"code":0,"data":{"id":43460,"name":"青志协","natureName":"志愿组织","affiliationName":"文学部","memberCount":106,"activityCount":339,"energy":2739.0}}""",
            ),
        )
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"code":0,"data":{"total":1,"list":[{"id":622030,"name":"元旦晚会","hours":0.1}]}}"""))
        val orgDetail = api.orgDetail("tok", 43460L)
        assertEquals("青志协", orgDetail.name)
        assertEquals(106, orgDetail.memberCount)
        assertEquals(1, orgDetail.recentActivities.size)

        // 8) systempal/store/list & dynamic/list
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"code":0,"data":{"total":57,"pageNum":1,"pageSize":20,"list":[{"id":17028,"name":"签到何时开启？","typeName":"活动","answer":"活动前30分钟"}]}}""",
            ),
        )
        val faqs = api.faqList("tok")
        assertEquals(57, faqs.total)
        assertEquals("活动前30分钟", faqs.list[0].answer)
    }

    @Test
    fun `all guarded second classroom mutations are strictly blocked in production and encode accurately on mock`() = runBlocking {
        val prodApi = SecondClassroomApi(allowLiveWriteSubmit = false)
        val basePayload = EvaluateApplyPayload(
            projectId = 150L,
            optionId = 368L,
            startTime = 1797782400000L,
            endTime = 1797782400000L,
            report = "测试草稿",
            urls = listOf(EvaluateAttachment(0L, "https://example.test/a.png", "1a.png", 1024L, 1)),
        )
        val updatePayload = EvaluateUpdatePayload(160663L, basePayload)

        val blockedCalls: List<suspend () -> Any> = listOf(
            { prodApi.updateEvaluateApply("tok", updatePayload) },
            { prodApi.repealEvaluateApply("tok", 160663L) },
            { prodApi.deleteEvaluateApply("tok", 160663L) },
            { prodApi.submitDeclareApply("tok", basePayload) },
            { prodApi.updateDeclareApply("tok", updatePayload) },
            { prodApi.repealDeclareApply("tok", 1001L) },
            { prodApi.deleteDeclareApply("tok", 1001L) },
            { prodApi.enrollActivity("tok", 621661L) },
            { prodApi.cancelActivityEnroll("tok", 621661L, "临时有事") },
            { prodApi.applyJoinOrganization("tok", 43460L, "热爱志愿服务") },
            { prodApi.applyQuitOrganization("tok", 43460L, "毕业退出") },
            { prodApi.markAllNoticesRead("tok") },
        )
        blockedCalls.forEach { call ->
            val err = runCatching { call() }.exceptionOrNull()
            assertTrue("Expected SecondClassroomApiException", err is SecondClassroomApiException)
            assertEquals(SecondClassroomApi.WRITE_BLOCKED_CODE, (err as SecondClassroomApiException).code)
        }

        // Verify mock wire contract for update_3_0_1 & activity/enroll/person
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"code":0,"data":{"id":160663},"msg":"ok"}"""))
        val updRes = api.updateEvaluateApply("tok-m", updatePayload)
        assertEquals(160663L, updRes.id)
        val updReq = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("POST", updReq.method)
        assertEquals("/api/app/client/v1/evaluate/project/apply/update_3_0_1", updReq.path)
        val updJson = JSONObject(SecondClassroomCodec.decodeParamsValue(updReq.body.readUtf8()))
        assertEquals(160663L, updJson.getLong("id"))
        assertEquals(150L, updJson.getLong("projectId"))

        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"code":0,"data":null,"msg":"ok"}"""))
        api.enrollActivity("tok-m", 621661L)
        val enrollReq = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/api/app/client/v1/activity/enroll/person", enrollReq.path)
        assertEquals(621661L, JSONObject(SecondClassroomCodec.decodeParamsValue(enrollReq.body.readUtf8())).getLong("activityId"))
    }
}
