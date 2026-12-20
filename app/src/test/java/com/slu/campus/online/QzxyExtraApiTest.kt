package com.slu.campus.online

import com.slu.campus.online.ble.BleDeviceState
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

class QzxyExtraApiTest {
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

    private fun enqueue(body: String, code: Int = 200) {
        server.enqueue(MockResponse().setResponseCode(code).setBody(body))
    }

    @Test
    fun `campus card info sends both phone fields and parses balance`() = runBlocking {
        enqueue(
            """{"success":true,"errorCode":0,"data":{"studentNumber":"2023123456","studentName":"林知夏","amount":"88.60","signStatus":1}}""",
        )
        val card = api.campusCardInfo(session)!!
        assertEquals("2023123456", card.studentNumber)
        assertEquals(88.60, card.amountYuan!!, 0.001)
        assertTrue(card.signed)
        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/settlement/campus/userInfo", request.requestUrl!!.encodedPath)
        val url = request.requestUrl!!
        assertEquals("login-token", url.queryParameter("loginCode"))
        assertEquals("13800001111", url.queryParameter("telephone"))
        assertEquals("13800001111", url.queryParameter("telPhone"))
        assertEquals("905", request.getHeader("Config-Project"))
    }

    @Test
    fun `recharge modes and packages use documented GET endpoints`() = runBlocking {
        enqueue("""{"success":true,"errorCode":0,"data":{"payWay":["36","2","26"],"noSaveMessage":"测试说明"}}""")
        val options = api.rechargeOptions(session)
        assertEquals(listOf("36", "2", "26"), options.payWays)
        assertEquals("测试说明", options.notice)
        assertEquals(
            listOf(QzxyRechargeChannel.CAMPUS, QzxyRechargeChannel.ALIPAY, QzxyRechargeChannel.JUHE),
            options.channels,
        )
        val optionsRequest = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/settlement/recharge/pay/mode", optionsRequest.requestUrl!!.encodedPath)
        assertEquals("13800001111", optionsRequest.requestUrl!!.queryParameter("telPhone"))

        enqueue(
            """{"success":true,"errorCode":0,"data":[{"typeId":101,"amount":10.0,"givenMoney":0},{"typeId":102,"amount":"20.00","givenMoney":1.0}]}""",
        )
        val packages = api.rechargePackages(session)
        assertEquals(2, packages.size)
        assertEquals("10", packages[0].amount)
        assertEquals("20", packages[1].amount)
        assertEquals(1.0, packages[1].givenMoney, 0.0)
        val pkgRequest = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/settlement/recharge/package/list", pkgRequest.requestUrl!!.encodedPath)
    }

    @Test
    fun `campus recharge posts signed payWay 36 form and returns browser url`() = runBlocking {
        enqueue("""{"success":true,"errorCode":0,"data":{"campusRechargeUrl":"https://card.school.edu.cn/recharge?x=1"}}""")
        val order = api.createRecharge(session, QzxyRechargeChannel.CAMPUS, "10.0")
        val browser = order as QzxyRechargeOrder.Browser
        assertEquals("https://card.school.edu.cn/recharge?x=1", browser.url)
        assertEquals(QzxyRechargeChannel.CAMPUS, browser.channel)
        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("POST", request.method)
        assertEquals("/settlement/campus/jump/address", request.path)
        val body = request.body.readUtf8()
        val sig = QzxyRechargeProtocol.sign("login-token", "36", "10", "13800001111")
        assertTrue(body.contains("payWay=36"))
        assertTrue(body.contains("rechargeMoney=10"))
        assertTrue(body.contains("signature=$sig"))
        assertTrue(body.contains("loginCode=login-token"))
        assertTrue(body.contains("projectId=905"))
        assertTrue(body.contains("telephone=13800001111"))
        assertTrue(body.contains("telPhone=13800001111"))
    }

    @Test
    fun `alipay recharge returns orderInfo and never accepts an http url`() = runBlocking {
        enqueue(
            """{"success":true,"errorCode":0,"data":"app_id=2021000000&biz_content=%7B%22x%22%3A1%7D&sign=ALIPAY-SIGN"}""",
        )
        val order = api.createRecharge(session, QzxyRechargeChannel.ALIPAY, "20")
        val alipay = order as QzxyRechargeOrder.Alipay
        assertTrue(alipay.orderInfo.contains("sign=ALIPAY-SIGN"))
        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/settlement/alipay/recharge/balance", request.path)
        val body = request.body.readUtf8()
        assertTrue(body.contains("payWay=2"))
        assertTrue(body.contains("rechargeMoney=20"))
        assertTrue(body.contains("signature=" + QzxyRechargeProtocol.sign("login-token", "2", "20", "13800001111")))

        enqueue("""{"success":true,"errorCode":0,"data":"https://evil.example.test/pay"}""")
        val error = runCatching { api.createRecharge(session, QzxyRechargeChannel.ALIPAY, "20") }.exceptionOrNull()
        assertTrue(error is OnlineException)
    }

    @Test
    fun `bluetooth rate order sends signed fields and parses rate packet`() = runBlocking {
        enqueue(
            """{"success":true,"errorCode":0,"data":{"downData":"80010203","consumeDate":"20261219170000","orderNo":"BLE-1","perMoney":"5"}}""",
        )
        val device = QzxyDeviceInfo(
            macAddress = "00158304D300",
            snCode = "00158304D300",
            deviceId = 3145,
            deviceName = "热水器-测试",
            bigTypeId = 4,
            smallTypeId = 1,
            isBle = true,
        )
        val state = BleDeviceState("10", "1A2B3C4D", 0, 4, 5)
        val rate = api.bluetoothRateOrder(session, device, state, "0", "SIGNATURE")!!
        assertEquals("80010203", rate.downData)
        assertEquals("BLE-1", rate.orderNo)
        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/order/downRate/bluetooth/rateOrder", request.path)
        assertEquals("POST", request.method)
        val body = request.body.readUtf8()
        assertTrue(body.contains("deviceId=3145"))
        assertTrue(body.contains("macAddress=00158304D300"))
        assertTrue(body.contains("macType=0405"))
        assertTrue(body.contains("bigTypeId=4"))
        assertTrue(body.contains("smallTypeId=1"))
        assertTrue(body.contains("protocolType=10"))
        assertTrue(body.contains("randomNumber=1a2b3c4d"))
        assertTrue(body.contains("xfModel=0"))
        assertTrue(body.contains("signature=SIGNATURE"))
        assertTrue(body.contains("loginCode=login-token"))
    }

    @Test
    fun `bluetooth upload accepts code 206 only when settlement data exists`() = runBlocking {
        enqueue("""{"success":false,"errorCode":206,"errorMessage":"已处理","data":{"upMoney":40,"clData":""}}""")
        val accepted = api.bluetoothUploadData(session, "10", "1A2B3C4D", "80AA", "SIG")
        assertTrue(accepted.accepted)
        assertEquals(40, accepted.upMoneyRaw)
        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/order/upload/bluetooth/data", request.path)
        val body = request.body.readUtf8()
        assertTrue(body.contains("protocolType=10"))
        assertTrue(body.contains("randomNumber=1a2b3c4d"))
        assertTrue(body.contains("xfData=80aa"))
        assertTrue(body.contains("signature=SIG"))

        enqueue("""{"success":false,"errorCode":206,"data":null}""")
        val missing = api.bluetoothUploadData(session, "10", "1A2B3C4D", "80AA", "SIG")
        assertFalse(missing.accepted)

        enqueue("""{"success":false,"errorCode":170,"errorMessage":"签名错误","data":null}""")
        val rejected = runCatching { api.bluetoothUploadData(session, "10", "1A2B3C4D", "80AA", "BAD") }.exceptionOrNull()
        assertTrue(rejected is OnlineException)
    }

    @Test
    fun `bluetooth fail order posts consumeDate and signature`() = runBlocking {
        enqueue("""{"success":true,"errorCode":0,"data":null}""")
        api.bluetoothFailOrder(session, "20261219170000", "FAIL-SIG")
        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/order/upload/bluetooth/fail", request.path)
        val body = request.body.readUtf8()
        assertTrue(body.contains("consumeDate=20261219170000"))
        assertTrue(body.contains("signature=FAIL-SIG"))
        assertNotNull(request.getHeader("Config-Project"))
    }

    @Test
    fun `project list parses separate projects for the same account`() = runBlocking {
        enqueue(
            """{"success":true,"errorCode":0,"data":[
                {"projectId":905,"projectName":"安徽三联学院洗浴","projectDescript":"洗浴","groupId":1},
                {"projectId":906,"projectName":"安徽三联学院洗衣饮水吹风","projectDescript":"洗衣饮水吹风","groupId":1},
                {"projectId":0,"projectName":"无效项目"}
            ]}""",
        )
        val projects = api.projects(session)
        assertEquals(2, projects.size)
        assertEquals("905", projects[0].projectId)
        assertEquals("安徽三联学院洗浴", projects[0].projectName)
        assertEquals("洗浴", projects[0].description)
        assertEquals("906", projects[1].projectId)
        assertEquals("安徽三联学院洗衣饮水吹风", projects[1].projectName)
        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/project/group/list/v2", request.requestUrl!!.encodedPath)
        assertEquals("905", request.requestUrl!!.queryParameter("projectId"))
        assertEquals("905", request.getHeader("Config-Project"))
        assertEquals("login-token", request.requestUrl!!.queryParameter("loginCode"))
    }

    @Test
    fun `switch project calls user info in target project context and adopts new credentials`() = runBlocking {
        enqueue(
            """{"success":true,"errorCode":0,"data":{
                "userId":12345678,"accountId":20002,"projectId":906,
                "projectName":"安徽三联学院洗衣饮水吹风","loginCode":"switched-token",
                "telephone":"13800001111","name":"张三",
                "userAccount":{"projectId":906,"accountId":20002,"userId":12345678,"name":"张三","telephone":"13800001111"}
            }}""",
        )
        val result = api.switchProject(session, "906")
        assertEquals("906", result.session.projectId)
        assertEquals("switched-token", result.session.loginCode)
        assertEquals("20002", result.session.accountId)
        assertEquals("12345678", result.session.userId)
        assertEquals("张三", result.session.name)
        assertEquals("13800001111", result.session.telephone)
        assertEquals("安徽三联学院洗衣饮水吹风", result.projectName)

        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/user/info", request.requestUrl!!.encodedPath)
        assertEquals("GET", request.method)
        assertEquals("906", request.requestUrl!!.queryParameter("projectId"))
        assertEquals("login-token", request.requestUrl!!.queryParameter("loginCode"))
        assertEquals("906", request.getHeader("Config-Project"))
        assertEquals("13800001111", request.requestUrl!!.queryParameter("telPhone"))
    }

    @Test
    fun `hairdryer modes include small type and device id and start uses mode order`() = runBlocking {
        enqueue(
            """{"success":true,"errorCode":0,"data":[
                {"id":20001,"typeId":17,"modeId":29,"modeName":"电吹风模式一","modeMoney":100,"modeMoneyYuan":0.10,
                 "modeTimeMinute":"1","modeTimeQuantity":60,"positionId":0}
            ]}""",
        )
        val device = QzxyDeviceInfo(
            macAddress = "AABBCCDDEE04",
            snCode = "SN-HAIR-001",
            deviceId = 10001,
            deviceName = "吹风机-3号楼-1号",
            bigTypeId = 7,
            smallTypeId = 58,
            communicationTypeId = 5,
        )
        val modes = api.hairdryerModes(session, device)
        assertEquals(1, modes.size)
        assertEquals(29, modes[0].modeId)
        assertEquals("电吹风模式一", modes[0].name)
        assertEquals(0.10, modes[0].priceYuan, 0.001)
        assertEquals(60, modes[0].durationSeconds)
        val modesRequest = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/device/mode/list", modesRequest.requestUrl!!.encodedPath)
        assertEquals("58", modesRequest.requestUrl!!.queryParameter("smallTypeId"))
        assertEquals("10001", modesRequest.requestUrl!!.queryParameter("deviceId"))
        assertEquals("905", modesRequest.getHeader("Config-Project"))

        enqueue("""{"success":true,"errorCode":0,"data":null}""")
        api.startWasher(session, device, 29)
        val startRequest = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/order/tcpDevice/downRate/modeOrder", startRequest.requestUrl!!.encodedPath)
        val body = startRequest.body.readUtf8()
        assertTrue(body.contains("snCode=SN-HAIR-001"))
        assertTrue(body.contains("xfModel=29"))
    }
}
