package com.slu.campus

import com.slu.campus.ui.FeatureGroup
import com.slu.campus.ui.searchFeatures
import com.slu.campus.ui.searchShortcut
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureSearchTest {
    @Test
    fun blankQueryShowsUniqueDirectoryAndEveryTitleFindsItselfFirst() {
        val entries = searchFeatures("   ")
        assertTrue(entries.isNotEmpty())
        assertEquals(entries.size, entries.distinctBy { it.title }.size)
        entries.forEach { assertEquals(it, searchFeatures(it.title).first()) }
    }

    @Test
    fun ranksTitlesBeforeAliasesAndAcceptsPinyinInitialsAndSynonyms() {
        for ((input, title) in listOf(
            "考试" to "考试安排",
            "　ＫＳＡＰ " to "考试安排",
            "空 教 室" to "空教室",
            "自习室" to "空教室",
            "查分" to "学业成绩",
            "XSPJ" to "学生评教",
            "饭卡" to "校园一卡通",
            "洗衣机" to "洗衣",
            "宿舍 请假" to "宿舍外出报备",
            "二课" to "第二课堂",
            "深色模式" to "外观与个性化",
            "导出" to "配置备份与导入",
            "考试时间" to "考试安排",
            "查成绩" to "学业成绩",
            "图书查询" to "馆藏检索",
            "二课 综测" to "综合测评",
            "二课志愿" to "志愿公益",
            "教师 课表" to "教师课表",
            "教务 评教" to "学生评教",
            "XYCJ" to "学业成绩",
            "设置 通知" to "提醒与通知",
            "查更新" to "在线更新",
            "京东" to "京东身份码（新食堂）",
            "新食堂" to "新食堂快递",
            "老食堂" to "老食堂快递",
        )) {
            assertEquals(input, title, searchFeatures(input).firstOrNull()?.title)
        }
        assertTrue(searchFeatures("不存在的功能").isEmpty())
        assertTrue(searchFeatures("考试 洗衣").isEmpty())
    }

    @Test
    fun shortQueriesAvoidUnrelatedGroupAndPinyinMatches() {
        val timetable = searchFeatures("课表").map { it.title }
        assertEquals("我的课表", timetable.first())
        assertTrue("教师课表" in timetable)
        assertTrue("考试安排" !in timetable)
        assertTrue("学生评教" !in timetable)
        assertEquals(listOf("空教室"), searchFeatures("KJS").map { it.title })
        val directory = searchFeatures("")
        assertEquals(directory.filter { it.group == FeatureGroup.SECOND }.toSet(), searchFeatures("二课").toSet())
        assertEquals(3, searchFeatures("取件").size)
    }

    @Test
    fun keyboardOnlyOpensClearInAppDestinations() {
        fun shortcut(query: String) = searchShortcut(query, searchFeatures(query))?.title
        assertEquals("考试安排", shortcut("考试"))
        assertEquals("学业成绩", shortcut("成绩"))
        assertEquals("空教室", shortcut("KJS"))
        assertEquals("背景照片", shortcut("我想换个壁纸"))
        assertEquals("课表外观", shortcut("课表背景"))
        assertEquals(null, shortcut("余额"))
        for (input in listOf("", "课表", "洗", "教务", "生活", "不存在", "京东", "在线更新", "查更新")) {
            assertEquals(input, null, shortcut(input))
        }
        assertEquals("课表与教务 · 等级考试", searchFeatures("考试").first { it.title == "学业成绩" }.subtitle("考试"))
    }

    @Test
    fun fullInitialsResolveEveryDirectoryEntry() {
        val initials = listOf(
            "wdkb", "ksap", "xycj", "xspj", "kjs", "jskb", "xl", "pyfa",
            "xz", "hs", "xy", "cf", "bdsb", "qbcz", "shzd", "xyykt", "xftj", "sswcbb",
            "tsjy", "gcjs", "jymb",
            "dekt", "zhcp", "hdgc", "zzgc", "jxsb", "jwff", "cjwt", "ybyxx", "xydt", "mrdk",
            "cdcx", "szjy", "cxcy", "zygy", "shsj", "gjhd",
            "tbdqkd", "pdddqkd", "jdsfm",
            "zhybd", "txytz", "wgygxh", "ytbl", "bjzp", "kbwg", "pzbfydr", "zxgx", "gyysjsm",
        )
        val resolved = initials.map { searchFeatures(it).firstOrNull()?.title }.toSet()
        assertEquals(searchFeatures("").map { it.title }.toSet(), resolved)
    }

    @Test
    fun understandsCommonQuestionsPinyinAndMinorMistakesWithoutLaunchingGuesses() {
        for ((input, expected) in listOf(
            "我想查一下明天几点考试？" to "考试安排",
            "哪里有空教室" to "空教室",
            "今天有没有课" to "我的课表",
            "帮我查下绩点" to "学业成绩",
            "我想换个壁纸" to "背景照片",
            "我想换一张课表背景" to "课表外观",
            "今天有课吗" to "我的课表",
            "下周考试" to "考试安排",
            "我的成绩在哪里" to "学业成绩",
            "哪里能洗衣服" to "洗衣",
            "洗衣机是否空闲" to "洗衣",
            "明天几点上课" to "我的课表",
            "在哪里自习" to "空教室",
            "我想调整玻璃眩光" to "液态玻璃",
            "chuangxinchuangye" to "创新创业",
            "玻璃折射度" to "液态玻璃",
            "眩光" to "液态玻璃",
            "Kao Shi An Pai" to "考试安排",
            "Ｋ－Ｊ－Ｓ" to "空教室",
            "kaoshianpi" to "考试安排",
            "洗衣几" to "洗衣",
            "空教示" to "空教室",
            "考式安排" to "考试安排",
            "图书馆续借" to "图书借阅",
            "图书馆怎么找书" to "馆藏检索",
            "二课活动报名" to "活动广场",
            "校历" to "校历",
        )) {
            assertEquals(input, expected, searchFeatures(input).firstOrNull()?.title)
        }
        for (input in listOf("洗衣几", "空教示", "kaoshianpi", "考式安排", "教务", "快递", "设置", "我的", "q", "洗")) {
            assertEquals(input, null, searchShortcut(input, searchFeatures(input)))
        }
        for (input in listOf("课程 洗衣", "我想", "???", "xyzxyz", "搜索不存在的功能")) {
            assertTrue(input, searchFeatures(input).isEmpty())
        }
    }
}
