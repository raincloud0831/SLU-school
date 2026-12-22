package com.slu.campus.online

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.time.LocalDateTime
import java.util.Base64

class DormLeaveProtocolTest {

    @Test
    fun `rsa codec encrypts with spki public key and decrypts ephemeral gc payload`() {
        val gen = KeyPairGenerator.getInstance("RSA")
        gen.initialize(2048)
        val kp = gen.generateKeyPair()
        val spkiBase64 = Base64.getEncoder().encodeToString(kp.public.encoded)

        val cipherText = DormRsaCodec.encryptWithSpkiPublicKey("2026000001", spkiBase64)
        assertTrue(cipherText.length > 100)
        assertEquals("2026000001", DormRsaCodec.decryptOrRaw(cipherText, kp))

        val gcPair = DormRsaCodec.generateEphemeralKeyPair()
        val gcPub = DormRsaCodec.encodePublicKeyBase64(gcPair)
        assertTrue(gcPub.length > 100)
        val encMobile = DormRsaCodec.encryptWithSpkiPublicKey("13800000000", gcPub)
        assertEquals("13800000000", DormRsaCodec.decryptOrRaw(encMobile, gcPair))
        assertEquals("plain-value", DormRsaCodec.decryptOrRaw("plain-value", gcPair))
    }

    @Test
    fun `default time window matches official clpcs breakpoints`() {
        val morning = DormValidation.defaultTimeWindow(LocalDateTime.of(2026, 12, 22, 10, 30))
        assertEquals("2026-12-22", morning.startDate)
        assertEquals("16:10", morning.startTime)
        assertEquals("20:30", morning.endTime)

        val evening = DormValidation.defaultTimeWindow(LocalDateTime.of(2026, 12, 22, 18, 15))
        assertEquals("18:16", evening.startTime)
        assertEquals("20:30", evening.endTime)

        val late = DormValidation.defaultTimeWindow(LocalDateTime.of(2026, 12, 22, 21, 5))
        assertEquals("21:06", late.startTime)
        assertEquals("23:59", late.endTime)
    }

    @Test
    fun `validateApply checks required fields, time order, and 30 day window`() {
        val now = LocalDateTime.of(2026, 12, 22, 12, 0, 0)
        val valid = DormApplyPayload(
            leavingId = "2026000001",
            typeId = "type-out",
            typeName = "活动外出",
            beginTime = "2026-12-22 16:10:00",
            finishTime = "2026-12-22 20:30:00",
            leavingReason = "参加校外学术讲座",
        )
        assertNull(DormValidation.validateApply(valid, now))

        assertNotNull(DormValidation.validateApply(valid.copy(leavingId = ""), now))
        assertNotNull(DormValidation.validateApply(valid.copy(typeId = ""), now))
        assertNotNull(DormValidation.validateApply(valid.copy(leavingReason = "   "), now))
        assertNotNull(DormValidation.validateApply(valid.copy(leavingReason = "a".repeat(51)), now))
        assertNotNull(DormValidation.validateApply(valid.copy(beginTime = "2026-12-22 11:00:00"), now))
        assertNotNull(DormValidation.validateApply(valid.copy(finishTime = "2026-12-22 16:10:00"), now))
        assertNotNull(DormValidation.validateApply(valid.copy(finishTime = "2027-02-01 20:30:00"), now))
    }

    @Test
    fun `parsers decode leaveTypes, campuses, leavingOne, leavingPage, and apply body`() {
        val typesJson = JSONObject(
            """
            {
              "code": "0",
              "data": [
                {"typeId": "t3", "typeName": "活动外出", "enable": "1", "isDel": "0", "sort": 3},
                {"typeId": "t1", "typeName": "病假", "enable": "1", "isDel": "0", "sort": 1},
                {"typeId": "t9", "typeName": "禁用项", "enable": "0", "isDel": "0", "sort": 2},
                {"typeId": "t8", "typeName": "已删除", "enable": "1", "isDel": "1", "sort": 4}
              ]
            }
            """.trimIndent(),
        )
        val types = DormLeaveApi.parseLeaveTypes(typesJson)
        assertEquals(2, types.size)
        assertEquals("病假", types[0].typeName)
        assertEquals("活动外出", types[1].typeName)

        val regionsJson = JSONObject(
            """
            {
              "code": "0",
              "data": {
                "selected": "c2",
                "list": [
                  {"label": "东校区", "value": "c1"},
                  {"label": "三联学院校区", "value": "c2"}
                ]
              }
            }
            """.trimIndent(),
        )
        val campuses = DormLeaveApi.parseCampuses(regionsJson)
        assertEquals("c2", campuses.first().value)
        assertEquals("三联学院校区", campuses.first().label)

        val emptyOne = JSONObject("""{"code":"0","data":{"id":null,"count":0}}""")
        val (noneRec, zeroCount) = DormLeaveApi.parseLeavingOne(emptyOne)
        assertNull(noneRec)
        assertEquals(0, zeroCount)

        val pageJson = JSONObject(
            """
            {
              "code": "0",
              "data": {
                "total": 2,
                "current": 1,
                "pages": 1,
                "records": [
                  {
                    "id": "rec-1",
                    "flowId": "QJ20261222000001",
                    "typeName": "活动外出",
                    "beginTime": "2026-12-22 16:10:00",
                    "finishTime": "2026-12-22 20:30:00",
                    "leavingReason": "外出参加比赛",
                    "campusName": "三联学院校区",
                    "flowState": 1,
                    "authorityStatus": 3
                  },
                  {
                    "id": "rec-2",
                    "flowId": "QJ20261220000002",
                    "typeName": "节假日离校报备",
                    "beginTime": "2026-12-20 08:00:00",
                    "finishTime": "2026-12-20 20:00:00",
                    "leavingReason": "周末回家",
                    "flowState": 3,
                    "authorityStatus": 1
                  }
                ]
              }
            }
            """.trimIndent(),
        )
        val page = DormLeaveApi.parseLeavingPage(pageJson)
        assertEquals(2, page.total)
        assertEquals(2, page.records.size)
        assertTrue(page.records[0].canCancel)
        assertTrue(page.records[0].canRequestPass)
        assertEquals("已通过", page.records[0].statusLabel)
        assertFalse(page.records[1].canCancel)
        assertFalse(page.records[1].canRequestPass)
        assertEquals("已销假", page.records[1].statusLabel)

        val applyBody = DormLeaveApi.buildApplyRequestBody(
            DormApplyPayload(
                leavingId = "2026000001",
                typeId = "t3",
                typeName = "活动外出",
                beginTime = "2026-12-22 16:10:00",
                finishTime = "2026-12-22 20:30:00",
                leavingReason = "外出参加比赛",
            ),
        )
        assertEquals("2026000001", applyBody.getString("leavingId"))
        assertEquals("t3", applyBody.getString("typeId"))
        assertEquals(1, applyBody.getInt("flowNeedApproval"))
    }

    @Test
    fun `default DormLeaveApi blocks live write calls locally`() = runBlocking {
        val api = DormLeaveApi() // allowLiveWriteSubmit defaults to false
        val futureStart = LocalDateTime.now().plusHours(2)
        val futureEnd = futureStart.plusHours(3)
        val payload = DormApplyPayload(
            leavingId = "2026000001",
            typeId = "t3",
            typeName = "活动外出",
            beginTime = DormValidation.formatDateTime(futureStart.toLocalDate().toString(), "%02d:%02d".format(futureStart.hour, futureStart.minute)),
            finishTime = DormValidation.formatDateTime(futureEnd.toLocalDate().toString(), "%02d:%02d".format(futureEnd.hour, futureEnd.minute)),
            leavingReason = "本地测试拦截",
        )
        val submitErr = runCatching { api.submitLeaveApply(payload) }.exceptionOrNull()
        assertNotNull(submitErr)
        assertTrue(submitErr!!.message.orEmpty().contains("本地拦截"))

        val cancelErr = runCatching { api.cancelLeave("rec-1") }.exceptionOrNull()
        assertNotNull(cancelErr)
        assertTrue(cancelErr!!.message.orEmpty().contains("本地拦截"))

        val passErr = runCatching { api.requestPass("rec-1") }.exceptionOrNull()
        assertNotNull(passErr)
        assertTrue(passErr!!.message.orEmpty().contains("本地拦截"))
    }
}
