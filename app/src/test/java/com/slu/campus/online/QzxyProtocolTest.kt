package com.slu.campus.online

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class QzxyProtocolTest {

    private lateinit var server: MockWebServer
    private lateinit var api: QzxyApi

    private val session = QzxySession(
        loginCode = "login-token",
        userId = "12345678",
        accountId = "10001",
        projectId = "905",
        telephone = "13800001111",
        name = "张三",
        schoolName = "测试大学",
    )

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        api = QzxyApi(server.url("/").toString())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun enqueueJson(body: String, code: Int = 200) {
        server.enqueue(MockResponse().setResponseCode(code).setBody(body))
    }

    @Test
    fun `password hash and sms secret match published vectors`() {
        // MD5("mypassword") = 34819d7beeabb9260a5c854bc85b3e44 -> last 10 uppercase
        assertEquals("4BC85B3E44", qzxyPasswordHash("mypassword"))
        assertEquals("18cd336d35b00ab76974f7052d6732a6", qzxySmsSecret("13800000000"))
        assertEquals("138****1111", maskPhone("13800001111"))
    }

    @Test
    fun `login posts hashed password and parses account session`() = runBlocking {
        enqueueJson(
            """
            {"success":true,"errorCode":0,"errorMessage":"成功","data":{
              "userId":12345678,"telephone":"13800001111","loginCode":"session-code",
              "userAccount":{"projectId":905,"accountId":10001,"userId":12345678,"name":"张三"}
            }}
            """.trimIndent(),
        )
        val result = api.login("13800001111", "mypassword")
        assertEquals("session-code", result.loginCode)
        assertEquals("12345678", result.userId)
        assertEquals("10001", result.accountId)
        assertEquals("905", result.projectId)
        assertEquals("张三", result.name)

        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/user/login", request.path)
        assertEquals("POST", request.method)
        val body = request.body.readUtf8()
        assertTrue(body.contains("password=4BC85B3E44"))
        assertTrue(body.contains("telephone=13800001111"))
        assertTrue(body.contains("version=6.5.29"))
        assertTrue(body.contains("identifier="))
    }

    @Test
    fun `authenticated GET adds both phone fields and project headers`() = runBlocking {
        enqueueJson("""{"success":true,"errorCode":0,"data":{"money":"12.340","accountRealMoney":10.0,"accountGivenMoney":2.34}}""")
        val wallet = api.wallet(session)
        assertEquals(12.34, wallet.balance, 0.0001)
        // This fixture stores yuan in the numeric fields; the parser detects it from the total.
        assertEquals(10.0, wallet.basicMoney!!, 0.0001)
        assertEquals(2.34, wallet.givenMoney!!, 0.0001)

        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/account/wallet", request.requestUrl!!.encodedPath)
        val url = request.requestUrl!!
        assertEquals("login-token", url.queryParameter("loginCode"))
        assertEquals("13800001111", url.queryParameter("telephone"))
        assertEquals("13800001111", url.queryParameter("telPhone"))
        assertEquals("6.5.29", url.queryParameter("version"))
        assertEquals("905", request.getHeader("Config-Project"))
        assertNotNull(request.getHeader("Config-Keys"))
    }

    @Test
    fun `wallet parses numeric basic and given balances as milli yuan`() = runBlocking {
        // The live API stores accountRealMoney/accountGivenMoney in milli-yuan (1/1000 yuan).
        enqueueJson("""{"success":true,"errorCode":0,"data":{"money":"12.900","accountRealMoney":12340,"accountGivenMoney":560}}""")
        val wallet = api.wallet(session)
        assertEquals(12.90, wallet.balance, 0.0001)
        assertEquals(12.34, wallet.basicMoney!!, 0.0001)
        assertEquals(0.56, wallet.givenMoney!!, 0.0001)

        // String variants are already in yuan.
        enqueueJson("""{"success":true,"errorCode":0,"data":{"money":"30.500","accountRealMoneyStr":"28.00","accountGivenMoneyStr":"2.50"}}""")
        val stringWallet = api.wallet(session)
        assertEquals(30.50, stringWallet.balance, 0.0001)
        assertEquals(28.0, stringWallet.basicMoney!!, 0.0001)
        assertEquals(2.50, stringWallet.givenMoney!!, 0.0001)

        // If money is absent, fall back to the two milli-yuan parts.
        enqueueJson("""{"success":true,"errorCode":0,"data":{"accountRealMoney":12340,"accountGivenMoney":560}}""")
        val fallback = api.wallet(session)
        assertEquals(12.90, fallback.balance, 0.0001)
        assertEquals(12.34, fallback.basicMoney!!, 0.0001)
        assertEquals(0.56, fallback.givenMoney!!, 0.0001)
    }

    @Test
    fun `bills support nested DTO and string amounts`() = runBlocking {
        enqueueJson(
            """
            {"success":true,"errorCode":0,"data":[
              {"consumeBillDTO":{"orderId":"9564403","orderNo":"13200000000000000002","consumeDate":"2026-05-30 10:08:42","consumeMoney":"0.08","description":"热水器:学生公寓-1号楼-3层-301","deviceTypeName":"热水器"}},
              {"orderId":"9564404","consumeMoney":0.5,"consumeDate":"2026-05-31 08:00:00","description":"洗衣机:洗衣房-2号机"}
            ]}
            """.trimIndent(),
        )
        val bills = api.bills(session, "2026-05")
        assertEquals(2, bills.size)
        assertEquals("9564403", bills[0].orderId)
        assertEquals("13200000000000000002", bills[0].orderNo)
        assertEquals(0.08, bills[0].amountYuan, 0.0001)
        assertEquals("学生公寓-1号楼-3层-301", bills[0].displayDescription)
        assertEquals(LifeCategory.SHOWER, bills[0].category)
        assertEquals(0.5, bills[1].amountYuan, 0.0001)
        assertEquals(LifeCategory.WASHER, bills[1].category)

        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("2026-05", request.requestUrl!!.queryParameter("month"))
        assertEquals("2", request.requestUrl!!.queryParameter("billRequestType"))
    }

    @Test
    fun `device lookup uses compact MAC and classifies devices`() = runBlocking {
        enqueueJson(
            """
            {"success":true,"errorCode":0,"data":{
              "deviceId":18224,"deviceName":"热水器-东区-3号楼-5层-512","snCode":"SN-SHOWER-1",
              "macAddress":"aa:bb:cc:dd:ee:ff","withholdMoney":"2.0","onlineStatusId":1,"projectId":905
            }}
            """.trimIndent(),
        )
        val shower = api.deviceInfo(session, "AA-BB-CC-DD-EE-FF")
        assertEquals("AABBCCDDEEFF", shower.macAddress)
        assertEquals("SN-SHOWER-1", shower.snCode)
        assertEquals(LifeCategory.SHOWER, shower.category)
        assertEquals("东区 3号楼 5层 512", shower.displayName)
        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("AABBCCDDEEFF", request.requestUrl!!.queryParameter("macAddress"))
        assertEquals("1", request.requestUrl!!.queryParameter("isNew"))
    }

    @Test
    fun `device categories cover drinking water washers and hairdryers`() {
        val drinking = parseQzxyDevice(org.json.JSONObject("""{"macAddress":"AABBCCDDEE01","snCode":"1","deviceName":"直饮水机-1楼","bigTypeId":5}"""))
        val washer = parseQzxyDevice(org.json.JSONObject("""{"macAddress":"AABBCCDDEE02","snCode":"2","deviceName":"洗衣机-2号","bigTypeId":6,"devTypeStatus":7}"""))
        val dryer = parseQzxyDevice(org.json.JSONObject("""{"macAddress":"AABBCCDDEE03","snCode":"3","deviceName":"吹风机-3号","bigTypeId":7}"""))
        assertEquals(LifeCategory.DRINKING, drinking.category)
        assertEquals(LifeCategory.WASHER, washer.category)
        assertTrue(washer.isHaier)
        assertEquals(LifeCategory.HAIR_DRYER, dryer.category)
        assertEquals("吹风机", dryer.typeLabel)
    }

    @Test
    fun `using endpoint handles errorCode 307 with owner flags`() = runBlocking {
        enqueueJson(
            """{"success":false,"errorCode":307,"errorMessage":"设备使用中","data":{"orderNo":"ORDER-9","state":1,"snCode":"SN-1","isOwner":false,"preDeductMoney":20}}""",
        )
        val order = api.queryUsing(session, "SN-1")
        assertNotNull(order)
        assertEquals("ORDER-9", order!!.orderNo)
        assertFalse(order.isOwner!!)

        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        val body = request.body.readUtf8()
        assertTrue(body.contains("xfModel=0"))
        assertTrue(body.contains("snCode=SN-1"))
        assertTrue(body.contains("telPhone=13800001111"))
    }

    @Test
    fun `consume result converts milli-yuan to yuan`() = runBlocking {
        enqueueJson(
            """{"success":true,"errorCode":0,"data":{"consumeTime":"2026-09-18 15:06:27","consumeMoney":40,"orderNo":"ORDER-1"}}""",
        )
        val result = api.consumeResult(session, "SN-1", "ORDER-1")
        assertEquals(0.04, result!!.amountYuan, 0.0000001)
        assertEquals("ORDER-1", result.orderNo)
        assertTrue(result.amountConfirmed)

        enqueueJson("""{"success":true,"errorCode":0,"data":{}}""")
        val missingMoney = api.consumeResult(session, "SN-1", "ORDER-2")
        assertNotNull(missingMoney)
        assertEquals(0.0, missingMoney!!.amountYuan, 0.0)
        assertFalse(missingMoney.amountConfirmed)
    }

    @Test
    fun `busy washer replies without an owner do not create my own timer`() = runBlocking {
        val device = QzxyDeviceInfo(macAddress = "AABBCCDDEEFF", snCode = "washer", deviceName = "洗衣机")
        for (body in listOf("null", "{}", """{"expireTimes":120}""")) {
            enqueueJson("""{"success":false,"errorCode":307,"data":$body}""")
            val status = api.washerStatus(session, device)
            assertTrue(status.isOtherRunning)
            assertFalse(status.isRunning)
        }
    }

    @Test
    fun `washer modes and status parse aliases and busy responses`() = runBlocking {
        enqueueJson(
            """
            {"success":true,"errorCode":0,"data":[
              {"id":1,"typeId":17,"modeId":29,"modeName":"标准洗","modeMoney":4000,"modeTimeQuantity":2400,"modeTimeMinute":"40","positionId":0},
              {"typeId":30,"typeName":"快洗","money":2500,"times":1200,"descname":"快速","positionId":0},
              {"modeId":31,"modeName":"附加漂洗","modeMoney":500,"positionId":1}
            ]}
            """.trimIndent(),
        )
        val modes = api.washerModes(session, 58)
        assertEquals(2, modes.size)
        // Washer must prefer typeId (17) over a template/mode id (29).
        assertEquals(17, modes[0].modeId)
        assertEquals("标准洗", modes[0].name)
        assertEquals(4.0, modes[0].priceYuan, 0.0)
        assertEquals(40, modes[0].durationMinutes)
        assertEquals(30, modes[1].modeId)
        assertEquals(2.5, modes[1].priceYuan, 0.0)
        assertEquals(20, modes[1].durationMinutes)
        val modesRequest = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("58", modesRequest.requestUrl!!.queryParameter("smallTypeId"))

        val device = QzxyDeviceInfo(
            macAddress = "AABBCCDDEEFF",
            snCode = "SN-WASHER",
            deviceName = "洗衣机-2号",
            bigTypeId = 6,
            devTypeStatus = 7,
        )
        enqueueJson("""{"success":false,"errorCode":307,"errorMessage":"设备使用中","data":{"isOwner":false,"timeIds":"OLD-ORDER"}}""")
        val start = api.startWasher(session, device, modes[0].modeId)
        assertTrue(start.occupied)
        assertEquals(false, start.data!!.isOwner)
        assertEquals("OLD-ORDER", start.data!!.orderKey)
        val startBody = server.takeRequest(2, TimeUnit.SECONDS)!!.body.readUtf8()
        assertTrue(startBody.contains("xfModel=17"))
        assertTrue(startBody.contains("isHaier=1"))

        enqueueJson(
            """{"success":true,"errorCode":307,"data":{"modelName":"标准洗","modeTime":2400,"expireTimes":1234,"timeIds":"ORDER-W","liquidOrderNo":"ORDER-W","liquidOrderStatus":0,"liquidOrderStatusDisplay":"运行中","perMoney":4000}}""",
        )
        val status = api.washerStatus(session, device)
        assertTrue(status.looksActive)
        assertTrue(status.isRunning)
        assertEquals(1234, status.remainingSeconds)
        assertEquals("ORDER-W", status.orderKey)
        assertEquals("运行中", status.stageText)
        assertEquals(4000.0, status.preDeductMoneyRaw!!, 0.0)

        enqueueJson("""{"success":true,"errorCode":0,"data":null}""")
        val idle = api.washerStatus(session, device)
        assertFalse(idle.looksActive)
        assertEquals(4, server.requestCount)
    }

    @Test
    fun `business errors are surfaced even on HTTP 200 and session expiry is detected`() = runBlocking {
        enqueueJson("""{"success":false,"errorCode":13,"errorMessage":"账号已被暂时锁定"}""")
        val first = runCatching { api.login("13800001111", "bad") }.exceptionOrNull() as OnlineException
        assertEquals("账号已被暂时锁定", first.message)
        assertEquals(13, first.code)
        assertFalse(first.sessionExpired)

        enqueueJson("""{"success":false,"errorCode":401,"errorMessage":"登录已失效，请重新登录"}""")
        val second = runCatching { api.wallet(session) }.exceptionOrNull() as OnlineException
        assertTrue(second.sessionExpired)
    }

    @Test
    fun `http 401 marks the session expired`() = runBlocking {
        enqueueJson("""{"message":"unauthorized"}""", code = 401)
        val error = runCatching { api.accountInfo(session) }.exceptionOrNull() as OnlineException
        assertTrue(error.sessionExpired)
    }
}
