package com.slu.campus.online

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QzxyRechargeProtocolTest {

    @Test
    fun `amount normalization accepts only valid package amounts`() {
        assertEquals("10", QzxyRechargeProtocol.normalizeAmount("10.0"))
        assertEquals("10.5", QzxyRechargeProtocol.normalizeAmount("010.50"))
        assertEquals("0.01", QzxyRechargeProtocol.normalizeAmount("0.01"))
        assertNull(QzxyRechargeProtocol.normalizeAmount("0"))
        assertNull(QzxyRechargeProtocol.normalizeAmount("abc"))
        assertNull(QzxyRechargeProtocol.normalizeAmount("1e3"))
        assertNull(QzxyRechargeProtocol.normalizeAmount("10000.01"))
        assertNull(QzxyRechargeProtocol.normalizeAmount("1.234"))
    }

    @Test
    fun `recharge signature uses only four sorted fields and the official suffix`() {
        val signature = QzxyRechargeProtocol.sign(
            loginCode = "L",
            payWay = "36",
            rechargeMoney = "10",
            telPhone = "13800001111",
        )
        // md5("loginCodeLpayWay36rechargeMoney10telPhone13800001111sign-kailu="), no separators.
        assertEquals("601cf156caf235c9667e349b40fb9cd0", signature)
    }

    @Test
    fun `pay modes map to supported channels in campus-first order`() {
        val options = QzxyRechargeProtocol.parseOptions(
            JSONObject("""{"payWay":["2","36",26,"99"],"noSaveMessage":"充值说明"}"""),
        )
        assertEquals("充值说明", options.notice)
        assertEquals(
            listOf(QzxyRechargeChannel.CAMPUS, QzxyRechargeChannel.ALIPAY, QzxyRechargeChannel.JUHE),
            options.channels,
        )
        assertTrue(
            QzxyRechargeProtocol.parseOptions(JSONObject("""{"payWay":[2]}""")).channels
                .contains(QzxyRechargeChannel.ALIPAY),
        )
        assertFalse(
            QzxyRechargeProtocol.parseOptions(JSONObject("""{"payWay":["2"]}""")).channels
                .contains(QzxyRechargeChannel.CAMPUS),
        )
    }

    @Test
    fun `packages parse numeric and string amounts and skip invalid entries`() {
        val packages = QzxyRechargeProtocol.parsePackages(
            JSONObject(
                """{"data":[
                    {"typeId":1,"amount":10.0,"givenMoney":0},
                    {"typeId":2,"amount":"20.00","givenMoney":"1.0"},
                    {"typeId":3,"amount":null},
                    {"typeId":4,"amount":"abc"}
                ]}""",
            ),
        )
        assertEquals(2, packages.size)
        assertEquals("10", packages[0].amount)
        assertEquals("20", packages[1].amount)
        assertEquals(1.0, packages[1].givenMoney, 0.0)
    }

    @Test
    fun `order parser handles alipay orderInfo and campus recharge url`() {
        val alipay = QzxyRechargeProtocol.parseOrder(
            QzxyRechargeChannel.ALIPAY,
            "app_id=2021&biz_content=%7B%7D&sign=ABC",
        )
        assertTrue(alipay is QzxyRechargeOrder.Alipay)
        val badAlipay = runCatching {
            QzxyRechargeProtocol.parseOrder(QzxyRechargeChannel.ALIPAY, "https://pay.example.test/order")
        }.exceptionOrNull()
        assertTrue(badAlipay is OnlineException)

        val campus = QzxyRechargeProtocol.parseOrder(
            QzxyRechargeChannel.CAMPUS,
            JSONObject("""{"campusRechargeUrl":"https://card.school.edu.cn/pay?x=1"}"""),
        )
        val browser = campus as QzxyRechargeOrder.Browser
        assertEquals("https://card.school.edu.cn/pay?x=1", browser.url)
        assertEquals(QzxyRechargeChannel.CAMPUS, browser.channel)

        val invalid = runCatching {
            QzxyRechargeProtocol.parseOrder(QzxyRechargeChannel.JUHE, JSONObject("""{"cashierUrl":"javascript:alert(1)"}"""))
        }.exceptionOrNull()
        assertTrue(invalid is OnlineException)
    }

    @Test
    fun `campus card info accepts string amount and missing balance`() {
        val card = QzxyRechargeProtocol.parseCampusCardInfo(
            JSONObject("""{"studentNumber":"2024001","studentName":"张三","amount":"16.76","signStatus":1}"""),
        )
        assertNotNull(card)
        assertEquals(16.76, card!!.amountYuan!!, 0.001)
        assertTrue(card.signed)
        assertEquals("2024001", card.studentNumber)

        val unsigned = QzxyRechargeProtocol.parseCampusCardInfo(
            JSONObject("""{"studentNumber":"2024001","studentName":"张三","signStatus":0}"""),
        )
        assertFalse(unsigned!!.signed)
        assertFalse(unsigned.hasAmount)
        assertNull(QzxyRechargeProtocol.parseCampusCardInfo(null))
    }

}
