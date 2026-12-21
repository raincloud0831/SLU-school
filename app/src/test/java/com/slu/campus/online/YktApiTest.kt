package com.slu.campus.online

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class YktApiTest {
    private lateinit var server: MockWebServer
    private lateinit var api: YktApi
    private val session = YktSession(token = "tok-1", workNo = "2023123456", userName = "林知夏")

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        api = YktApi(server.url("/").toString())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun enqueue(body: String, code: Int = 200) {
        server.enqueue(MockResponse().setResponseCode(code).addHeader("Content-Type", "application/json").setBody(body))
    }

    @Test
    fun `login posts captured envelope and parses one card session`() = runBlocking {
        enqueue(
            """{"code":200,"msg":"","data":{"token":"tok-1","user_name":"林知夏","work_no":"2023123456","school_no":"200116312722","school_name":"安徽三联学院","cust_code":"TEST-CUST-001","backUrl":"ignored"}}""",
        )
        val result = api.login(YktDefaults.SCHOOL_NO, "2023123456", "123456")
        assertEquals("tok-1", result.token)
        assertEquals("2023123456", result.workNo)
        assertEquals("林知夏", result.userName)
        assertEquals("安徽三联学院", result.schoolName)
        assertEquals("TEST-CUST-001", result.custCode)

        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("POST", request.method)
        assertEquals("/api/user/login", request.requestUrl!!.encodedPath)
        val body = JSONObject(request.body.readUtf8())
        assertEquals("", body.getString("appid"))
        assertEquals(4, body.getInt("from"))
        assertEquals("", body.getString("token"))
        val data = body.getJSONObject("data")
        assertEquals("200116312722", data.getString("school_no"))
        assertEquals("2023123456", data.getString("work_no"))
        assertEquals("123456", data.getString("password"))
    }

    @Test
    fun `balance parses captured cents fields and sends token only`() = runBlocking {
        enqueue("""{"msg":"","code":200,"data":{"card_status":0,"wallet2_amount":0,"amount":0,"wallet1_amount":0,"wallet0_amount":5000,"card_type":1,"isLiuZhongAddWallet":false}}""")
        val balance = api.balance(session)!!
        assertEquals(5000L, balance.wallet0Cents)
        assertEquals(0L, balance.wallet1Cents)
        assertEquals(0L, balance.wallet2Cents)
        assertEquals(0L, balance.amountCents)
        assertEquals(0, balance.cardStatus)
        assertEquals(1, balance.cardType)

        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/api/user/querycardinfo", request.requestUrl!!.encodedPath)
        val body = JSONObject(request.body.readUtf8())
        assertEquals("tok-1", body.getString("token"))
        assertFalse(body.has("data"))
    }

    @Test
    fun `expired token code 300 is marked session expired for balance and recharge`() = runBlocking {
        enqueue("""{"code":300,"msg":"登录已失效","data":null}""")
        try {
            api.balance(session)
            fail("expected OnlineException")
        } catch (e: OnlineException) {
            assertEquals(300, e.code)
            assertTrue(e.sessionExpired)
            assertEquals("登录已失效", e.message)
        }
        server.takeRequest(2, TimeUnit.SECONDS)

        enqueue("""{"code":200,"msg":"","data":null}""")
        assertNull(api.balance(session))
    }

    @Test
    fun `pay channels parse wechat and alipay and discard unsafe pay paths`() = runBlocking {
        enqueue(
            """{"code":200,"msg":"","data":[{"id":2,"schoolNo":"200116312722","channelName":"BOC_GATEWAY_ALI_PAY","payName":"统一支付支付宝支付","iconUrl":"/extra/icon/icon_alipay.png","status":0,"sort":2,"payUrl":"/bocGateway/recharge"},{"id":1,"channelName":"BOC_GATEWAY_PAY","payName":"统一支付微信支付","status":0,"sort":1,"payUrl":"/bocGateway/recharge"},{"id":3,"channelName":"BAD","payName":"bad","payUrl":"https://evil.example/pay"},{"id":4,"channelName":"BAD2","payName":"bad2","payUrl":"//evil.example/pay"}]}""",
        )
        val channels = api.payChannels(session)
        assertEquals(listOf("BOC_GATEWAY_PAY", "BOC_GATEWAY_ALI_PAY"), channels.map { it.channelName })
        assertTrue(channels[0].isWechat)
        assertFalse(channels[0].isAlipay)
        assertTrue(channels[1].isAlipay)
        assertEquals("统一支付微信支付", channels[0].label)

        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/api/payChannel/getChannelListByChannelName", request.requestUrl!!.encodedPath)
        val body = JSONObject(request.body.readUtf8())
        assertEquals("H5_PAY", body.getJSONObject("data").getString("channelName"))
        assertEquals("tok-1", body.getString("token"))
    }

    @Test
    fun `create recharge posts cents and returns the official https url`() = runBlocking {
        enqueue("""{"code":200,"msg":"","data":"https://epay.slu.edu.cn:1228/zhifu/payAccept.aspx?prePayId=abc"}""")
        val channel = YktPayChannel(
            id = 1,
            channelName = "BOC_GATEWAY_PAY",
            payName = "统一支付微信支付",
            payUrl = "/bocGateway/recharge",
        )
        val url = api.createRecharge(session, channel, 1000)
        assertEquals("https://epay.slu.edu.cn:1228/zhifu/payAccept.aspx?prePayId=abc", url)
        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("POST", request.method)
        assertEquals("/api/bocGateway/recharge", request.requestUrl!!.encodedPath)
        val body = JSONObject(request.body.readUtf8())
        val data = body.getJSONObject("data")
        assertEquals(1000L, data.getLong("amount"))
        assertTrue(data.isNull("openId"))
        assertEquals(server.url("/recharge").toString(), data.getString("webReturnUrl"))
        assertEquals("tok-1", body.getString("token"))
    }

    @Test
    fun `recharge rejects unsafe channel path and non https payment url`() = runBlocking {
        val evil = YktPayChannel(id = 9, channelName = "EVIL", payName = "evil", payUrl = "https://evil.example/pay")
        try {
            api.createRecharge(session, evil, 1000)
            fail("expected OnlineException")
        } catch (e: OnlineException) {
            assertTrue(e.message!!.contains("通道配置无效"))
        }
        assertEquals(0, server.requestCount)

        assertEquals("https://epay.slu.edu.cn/pay", YktProtocol.parsePayUrl("https://epay.slu.edu.cn/pay"))
        for (bad in listOf("http://epay.slu.edu.cn/pay", "javascript:alert(1)", "not a url", "")) {
            try {
                YktProtocol.parsePayUrl(bad)
                fail("expected OnlineException for $bad")
            } catch (_: OnlineException) {
                // expected
            }
        }
    }

    @Test
    fun `amount filters payment hosts and session parsing edge cases`() {
        assertEquals(1000L, YktProtocol.parseAmountCents("10"))
        assertEquals(1L, YktProtocol.parseAmountCents("0.01"))
        assertEquals(1234L, YktProtocol.parseAmountCents("12.34"))
        assertEquals(99999999L, YktProtocol.parseAmountCents("999999.99"))
        for (bad in listOf(null, "", "0", "0.00", "-5", "1.234", "1000000", "abc", "1,000")) {
            assertNull(bad, YktProtocol.parseAmountCents(bad))
        }
        assertEquals("12.34", YktProtocol.filterAmountInput("a12.345b"))
        assertEquals("0.", YktProtocol.filterAmountInput("."))
        assertTrue(YktProtocol.isAllowedPaymentHost("epay.slu.edu.cn"))
        assertTrue(YktProtocol.isAllowedPaymentHost("yunpay.ahrcu.com"))
        assertTrue(YktProtocol.isAllowedPaymentHost("qr.95516.com"))
        assertFalse(YktProtocol.isAllowedPaymentHost("evil-slu.edu.cn"))
        assertFalse(YktProtocol.isAllowedPaymentHost("slu.edu.cn.evil.com"))
        assertFalse(YktProtocol.isAllowedPaymentHost(null))
        assertTrue(YktProtocol.isYunpayHost("yunpay.ahrcu.com"))
        assertFalse(YktProtocol.isYunpayHost("epay.ahrcu.com"))
        assertTrue(YktProtocol.isYunpayShellUrl("https://yunpay.ahrcu.com:8443/app/index.html#/payMoney"))
        assertFalse(YktProtocol.isYunpayShellUrl("https://epay.slu.edu.cn:1228/zhifu/mpay.aspx?pid=1"))
        assertFalse(YktProtocol.isYunpayShellUrl("https://yunpay.ahrcu.com:8443/sendAndForward"))
        assertNull(YktProtocol.parseLogin("not-an-object"))
        assertNull(YktProtocol.parseBalance(JSONObject()))
    }

    @Test
    fun `trade list posts school bill filters and summarizes signed cents`() = runBlocking {
        enqueue(
            """{"code":200,"msg":"","data":{"all_count":3,"list":[{"trade_no":"T1","desc":"食堂消费","trade_amount":-1200,"trade_time":"2026-12-20 12:10:00","is_recharge":0,"pay_way":2,"dev_name":"一食堂"},{"trade_no":"T2","desc":"一卡通充值","trade_amount":10000,"trade_time":"2026-12-19 18:00:00","is_recharge":1,"pay_way":4},{"trade_no":"T3","desc":"直饮水","trade_amount":-250,"trade_time":"2026-12-19 09:30:00","is_recharge":0,"pay_way":2,"dev_name":"教学楼"}]}}""",
        )
        val page = api.tradeList(session, days = 30, pageNum = 1, pageSize = 100)
        assertEquals(3, page.total)
        assertEquals(3, page.items.size)
        assertEquals(-1200L, page.items[0].amountCents)
        assertEquals("食堂消费", page.items[0].desc)
        assertEquals("一食堂", page.items[0].devName)
        assertEquals(10000L, page.items[1].amountCents)
        assertEquals("微信充值", YktProtocol.tradeMethodLabel(page.items[1].isRecharge, page.items[1].payWay))
        assertEquals("扫码", YktProtocol.tradeMethodLabel(0, 2))
        val stats = YktProtocol.summarizeTrades(page.items)
        assertEquals(1450L, stats.expenseCents)
        assertEquals(10000L, stats.incomeCents)
        assertEquals(3, stats.tradeCount)

        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/api/user/tradeinfolist", request.requestUrl!!.encodedPath)
        val body = JSONObject(request.body.readUtf8())
        assertEquals("tok-1", body.getString("token"))
        val data = body.getJSONObject("data")
        assertEquals(1, data.getInt("pageNum"))
        assertEquals(100, data.getInt("pageSize"))
        assertEquals("30", data.getString("day_num"))
        assertFalse(data.has("trade_type"))

        enqueue("""{"code":300,"msg":"登录失效","data":null}""")
        try {
            api.tradeList(session, 7)
            fail("expected OnlineException")
        } catch (e: OnlineException) {
            assertTrue(e.sessionExpired)
            assertEquals(300, e.code)
        }
    }

    @Test
    fun `water wallet transfer is excluded from ykt expense stats while real spending stays counted`() {
        val trades = listOf(
            YktTrade(tradeNo = "T1", desc = "食堂消费", amountCents = -1200, devName = "一食堂"),
            YktTrade(tradeNo = "T2", desc = "用水支出", amountCents = -2000, devName = "洗浴划转"),
            YktTrade(tradeNo = "T3", desc = "直饮水", amountCents = -250, devName = "教学楼"),
            YktTrade(tradeNo = "T4", desc = "一卡通充值", amountCents = 10000, isRecharge = 1, payWay = 4),
            YktTrade(tradeNo = "T5", desc = "消费", amountCents = -1500, remark = "用水支出划转"),
        )
        assertFalse(YktProtocol.isWaterWalletTransfer(trades[0]))
        assertTrue(YktProtocol.isWaterWalletTransfer(trades[1]))
        assertFalse(YktProtocol.isWaterWalletTransfer(trades[2]))
        assertFalse(YktProtocol.isWaterWalletTransfer(trades[3]))
        assertTrue(YktProtocol.isWaterWalletTransfer(trades[4]))

        val stats = YktProtocol.summarizeTrades(trades)
        assertEquals(1450L, stats.expenseCents)
        assertEquals(10000L, stats.incomeCents)
        assertEquals(5, stats.tradeCount)
        assertEquals(2, stats.excludedTransferCount)
        assertEquals(3500L, stats.excludedTransferCents)
    }
}
