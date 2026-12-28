package com.slu.campus.online

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLDecoder
import java.util.concurrent.TimeUnit

class XiqueerEvaluationProtocolTest {
    private val session = XqeSession(
        schoolCode = "109591",
        schoolName = "安徽三联学院",
        account = "2601011195",
        userId = "109591_2601011195",
        userType = "STU",
        uuid = "109591_2601011195",
        token = "token-test",
        name = "李程恩",
        cacheMd5 = "CACHE_MD5",
    )

    private val taskJson = """
        {
          "dataset": [
            {"field_ywid":"Xnxq","field_ctr":"xqerbtngrid","field_grid":[{"value":"2026-2027第一学期学生评教"}]},
            {"field_ywid":"Time","field_ctr":"xqerbtngrid","field_grid":[{"value":"2026-12-28 00:00-2027-01-04 23:59"}]},
            {"field_ywid":"Kcmc","field_ctr":"xqerbtngrid","field_grid":[{"value":"[180090]大学体育-1(1)"},{"value":"刘丽丽"}]},
            {"field_ywid":"Cz","field_ctr":"xqerbtngrid","field_grid":[{"value":"讲解"},{"value":"查看"}],
             "hidekey":{"pjztdm":"20","xnxqdm":"20260","pjfs":"kc","kcdm":"180090","jsdm":"0004024","skbjdm":"","pjztmc":"%u5B66%u751F","pjlxdm":"01","pjlxmc":"%u8BB2%u89E3","pjlcdm":"2026002","xf":"1","jsmc":"%u5218%u4E3D%u4E3D"}},
            {"field_ctr":"3"},
            {"field_ywid":"Kcmc","field_ctr":"xqerbtngrid","field_grid":[{"value":"[24210001]大学生心理健康教育-1(0.2)"},{"value":"陈思"}]},
            {"field_ywid":"Cz","field_ctr":"xqerbtngrid","field_grid":[{"value":"讲解"},{"value":"评价"}],
             "hidekey":{"pjztdm":"20","xnxqdm":"20260","pjfs":"kc","kcdm":"330003","jsdm":"0004530","skbjdm":"","pjztmc":"%u5B66%u751F","pjlxdm":"01","pjlxmc":"%u8BB2%u89E3","pjlcdm":"2026002","xf":"0.2","jsmc":"%u9648%u601D"}}
          ]
        }
    """.trimIndent()

    private val formJson = """
        {
          "flag":"0",
          "dataset":[
            {"field_ctr":"xqerbtngrid","field_ywid":"Ztmc","field_grid":[{"value":"0.2学分　讲解　陈思"}]},
            {"field_ctr":"xqerbtngrid","field_ywid":"Pjlc","field_grid":[{"value":"第一部分　指标式评价"}]},
            {"field_ctr":"41","field_ywid":"01","field_lable":"教学态度"},
            {"field_ctr":"25","field_gl":"单选题","field_need":"1","field_ywid":"01_01_0001_1","field_lable":"1、仪表端庄，举止大方，精神饱满，教学严格认真。","field_value":"",
             "field_options":[{"mc":"好","dm":"01"},{"mc":"较好","dm":"02"},{"mc":"一般","dm":"03"},{"mc":"差","dm":"04"}]},
            {"field_ctr":"25","field_gl":"单选题","field_need":"1","field_ywid":"01_01_0002_1","field_lable":"2、备课认真，有教案。","field_value":"",
             "field_options":[{"mc":"好","dm":"01"},{"mc":"较好","dm":"02"},{"mc":"一般","dm":"03"},{"mc":"差","dm":"04"}]},
            {"field_ctr":"xqerbtngrid","field_ywid":"xqergridHdmc","field_grid":[{"route":"submit:getTj:2:评价详情:0@@提交后将不可修改，确认提交吗？","value":"提交"}],
             "hidekey":{"pjztdm":"20","xnxqdm":"20260","pjfs":"kc","kcdm":"330003","jsdm":"0004530","skbjdm":"","pjztmc":"%u5B66%u751F","pjlxdm":"01","pjlxmc":"%u8BB2%u89E3","pjlcdm":"2026002","xf":"0.2","jsmc":"%u9648%u601D"}}
          ]
        }
    """.trimIndent()

    @Test
    fun `parses real-shape evaluation tasks with completed state and hidekey`() {
        val list = parseXqeEvaluationTasks(JSONObject(taskJson))
        assertEquals("2026-2027第一学期学生评教", list.termTitle)
        assertEquals("2026-12-28 00:00-2027-01-04 23:59", list.timeRange)
        assertEquals(2, list.tasks.size)
        val sports = list.tasks[0]
        assertEquals("大学体育-1", sports.courseName)
        assertEquals("刘丽丽", sports.teacherName)
        assertEquals("1", sports.credits)
        assertEquals("讲解", sports.typeName)
        assertTrue(sports.completed)
        assertEquals("20", sports.hideKey["pjztdm"])
        val psychology = list.tasks[1]
        assertEquals("陈思", psychology.teacherName)
        assertFalse(psychology.completed)
        assertEquals("评价", psychology.actionLabel)
    }

    @Test
    fun `parses sections questions and confirmation warning with saved answers`() {
        val form = parseXqeEvaluationForm(JSONObject(formJson))
        assertEquals(1, form.sections.size)
        assertEquals("教学态度", form.sections.single().title)
        assertEquals(2, form.questions.size)
        assertTrue(form.allSupported)
        val q = form.questions.first()
        assertEquals("01_01_0001_1", q.id)
        assertTrue(q.required)
        assertEquals(listOf("01" to "好", "02" to "较好", "03" to "一般", "04" to "差"), q.options.map { it.code to it.label })
        assertEquals("提交后将不可修改，确认提交吗？", form.submitWarning)
        assertEquals("330003", form.submitHideKey["kcdm"])
    }

    @Test
    fun `form loading performs getQjxz precheck then getXq and submission signs captured dataset shape`() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            val api = XiqueerApi(server.url("/manager/wap/wapController.jsp").toString())
            val task = parseXqeEvaluationTasks(JSONObject(taskJson)).tasks[1]
            server.enqueue(MockResponse().setBody("""{"flag":"1","time":"","msg":"","url":"https://jwxt.slu.edu.cn:4060/ahsljw/"}"""))
            server.enqueue(MockResponse().setBody(formJson))
            server.enqueue(MockResponse().setBody("""{"msg":"","flag":"1","uploadsuccess":""}"""))

            val form = api.studentEvaluationForm(session, task)
            assertEquals(2, form.questions.size)
            val precheckReq = server.takeRequest(2, TimeUnit.SECONDS)!!
            val xqReq = server.takeRequest(2, TimeUnit.SECONDS)!!
            val decodeForm = fun(body: String): Map<String, String> = body.split("&").mapNotNull { pair ->
                val p = pair.split("=", limit = 2)
                if (p.size == 2) URLDecoder.decode(p[0], "UTF-8") to URLDecoder.decode(p[1], "UTF-8") else null
            }.toMap()
            val precheckForm = decodeForm(precheckReq.body.readUtf8())
            val xqForm = decodeForm(xqReq.body.readUtf8())
            val hide = encodeXqeEvaluationHideKey(task.hideKey)
            val commonRaw = "hidekey=$hide&usertype=STU&action=xspj&userId=${session.userId}&systemsource=jw"
            val authSuffix = "&xqerxm=${XiqueerCrypto.jsEscape(session.name)}&uuid=${session.uuid}&md5=${session.cacheMd5}"
            val expectedPrecheckRaw = "$commonRaw&step=getQjxz&dataset=%7B%7D$authSuffix"
            val expectedXqRaw = "$commonRaw&step=getXq&dataset=$authSuffix"
            assertEquals(XiqueerCrypto.encodeParam(expectedPrecheckRaw), precheckForm["param"])
            assertEquals(XiqueerCrypto.encodeParam2(expectedPrecheckRaw), precheckForm["param2"])
            assertEquals(XiqueerCrypto.encodeParam(expectedXqRaw), xqForm["param"])
            assertEquals(XiqueerCrypto.encodeParam2(expectedXqRaw), xqForm["param2"])

            val result = api.submitStudentEvaluation(session, task, linkedMapOf("01_01_0001_1" to "01", "01_01_0002_1" to "02"))
            assertTrue(result.success)
            val submitForm = decodeForm(server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8())
            val expectedRaw = "hidekey=${encodeXqeEvaluationHideKey(task.hideKey)}" +
                "&usertype=STU&action=xspj&step=submitgetTj&userId=${session.userId}" +
                "&dataset=${encodeXqeEvaluationForm(linkedMapOf("01_01_0001_1" to "01", "01_01_0002_1" to "02"))}" +
                "&systemsource=jw&xqerxm=${XiqueerCrypto.jsEscape(session.name)}&uuid=${session.uuid}&md5=${session.cacheMd5}"
            assertEquals(XiqueerCrypto.encodeParam(expectedRaw), submitForm["param"])
            assertEquals(XiqueerCrypto.encodeParam2(expectedRaw), submitForm["param2"])
            assertTrue(expectedRaw.contains("01_01_0001_1%22%3A%2201"))
            assertTrue(expectedRaw.contains("01_01_0002_1%22%3A%2202"))
        } finally {
            server.shutdown()
        }
    }
}
