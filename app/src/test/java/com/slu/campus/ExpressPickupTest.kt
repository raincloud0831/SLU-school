package com.slu.campus

import com.slu.campus.ui.ExpressPickupJump
import com.slu.campus.ui.ExpressPickupTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLDecoder

class ExpressPickupTest {

    @Test
    fun `only taobao pinduoduo and jd pending pickup entries are kept`() {
        assertEquals(
            listOf(ExpressPickupTarget.TAOBAO, ExpressPickupTarget.PINDUODUO, ExpressPickupTarget.JD),
            ExpressPickupTarget.entries,
        )
        assertEquals(
            listOf("新食堂快递", "老食堂快递", "京东身份码（新食堂）"),
            ExpressPickupJump.entries.map { it.title },
        )
        assertFalse(
            ExpressPickupJump.entries.any { entry ->
                val text = entry.title + entry.chains.joinToString { it.packageName + it.uris.joinToString() }
                listOf("抖音", "douyin", "菜鸟", "cainiao", "ID_CODE")
                    .any { text.contains(it, ignoreCase = true) } ||
                    (entry.target != ExpressPickupTarget.JD && text.contains("身份码"))
            },
        )
    }

    @Test
    fun `entries match quickjump deeplinks packages and web fallbacks`() {
        val h5 = "https%3A%2F%2Fpages-fast.m.taobao.com%2Fwow%2Fz%2Funiapp%2F1100333%2Flast-mile-fe%2Fm-end-school-tab%2Fhome"
        val taobao = ExpressPickupJump.entryFor(ExpressPickupTarget.TAOBAO)
        assertEquals("com.taobao.taobao", taobao.chains.single().packageName)
        assertEquals(
            listOf(
                "taobao://m.taobao.com/tbopen/index.html?h5Url=$h5",
                "tbopen://m.taobao.com/tbopen/index.html?h5Url=$h5",
            ),
            taobao.chains.single().uris,
        )
        assertEquals(
            "https://pages-fast.m.taobao.com/wow/z/uniapp/1100333/last-mile-fe/m-end-school-tab/home",
            taobao.webUri,
        )

        val pdd = ExpressPickupJump.entryFor(ExpressPickupTarget.PINDUODUO)
        assertEquals("com.xunmeng.pinduoduo", pdd.chains.single().packageName)
        assertEquals(
            listOf("pinduoduo://com.xunmeng.pinduoduo/mdkd/package"),
            pdd.chains.single().uris,
        )
        assertEquals(listOf("com.xunmeng.pinduoduo"), pdd.openAppPackages)
        assertEquals(
            "https://m.pinduoduo.net/mdkd/package?entry_source=18&extra_params=from_wx_jump%3D1&p_channel=0",
            pdd.webUri,
        )

        val jd = ExpressPickupJump.entryFor(ExpressPickupTarget.JD)
        assertEquals("com.jingdong.app.mall", jd.chains.single().packageName)
        val jdUri = jd.chains.single().uris.single()
        assertTrue(jdUri.startsWith("openapp.jdmobile://virtual?params="))
        val decoded = URLDecoder.decode(jdUri.substringAfter("params="), "UTF-8")
        assertTrue(decoded.contains("\"category\":\"jump\""))
        assertTrue(decoded.contains("\"des\":\"m\""))
        assertTrue(decoded.contains("\"url\":\"${ExpressPickupJump.JD_IDENTITY_CODE_URL}\""))
        assertEquals("https://convenient-h5.jd.com/identityCode?channel=xueshengjirukou", jd.webUri)
        assertEquals(listOf("com.jingdong.app.mall"), jd.openAppPackages)
        assertTrue(ExpressPickupJump.entries.all { it.webUri?.startsWith("https://") == true })
    }
}
