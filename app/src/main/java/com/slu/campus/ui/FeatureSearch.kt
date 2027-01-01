package com.slu.campus.ui

import android.content.Context
import com.slu.campus.data.MainTab
import com.slu.campus.online.LifeCategory
import java.text.Normalizer

internal enum class FeatureGroup(val label: String, vararg keywords: String) {
    ACADEMIC("课表与教务", "教务"),
    LIFE("校园生活", "生活"),
    LIBRARY("图书馆"),
    SECOND("第二课堂", "二课"),
    PICKUP("快递取件", "取件", "快递"),
    PROFILE("账号与设置", "设置");

    val names = listOf(label, *keywords)
}

internal class CampusFeature(
    val group: FeatureGroup,
    val title: String,
    aliases: String,
    val requiresTap: Boolean = false,
    private val navigate: (CampusViewModel, Context) -> Unit,
) {
    private val keywords = aliases.split(' ')

    // Resolve the account and the selected device on tap, never while typing.
    fun open(vm: CampusViewModel, context: Context = vm.getApplication()) {
        val state = vm.uiState.value
        when {
            group == FeatureGroup.ACADEMIC && !state.xqe.isBound -> vm.openDetail(DetailRoute.BindXiqueer)
            group == FeatureGroup.SECOND && !state.secondClassroom.isLoggedIn ->
                vm.openDetail(DetailRoute.SecondClassroomLogin)
            else -> navigate(vm, context)
        }
    }

    private fun keywordRank(term: String): Int? = when {
        title == term || title == "我的$term" -> 0
        title.startsWith(term) -> 1
        term in title -> 2
        term in keywords -> 3
        keywords.any { it.startsWith(term) } -> 4
        term.first() !in 'a'..'z' && keywords.any { term in it } -> 5
        else -> null
    }

    fun rank(term: String): Int? {
        if (term in group.names) return if (term == title) 0 else 1
        keywordRank(term)?.let { return it }
        // A complete group name can qualify a lookup, with or without a space (二课综测).
        val prefix = group.names.firstOrNull { term.startsWith(it) } ?: return null
        return keywordRank(term.removePrefix(prefix))?.plus(6)
    }

    fun resembles(term: String): Boolean =
        oneEdit(term, title) || keywords.any { oneEdit(term, it) }

    fun subtitle(query: String): String {
        if (group == FeatureGroup.PICKUP) return "快递取件 · 打开外部应用"
        if (title == group.label) return "学时、成绩与排名"
        val term = query.trim()
        val alias = keywords.firstOrNull { term in it && term !in title && it.any { ch -> ch > '\u007f' } }
        return if (alias == null) group.label else "${group.label} · $alias"
    }
}

private val featureDirectory = buildList {
    fun feature(
        group: FeatureGroup,
        title: String,
        aliases: String,
        requiresTap: Boolean = false,
        open: (CampusViewModel) -> Unit,
    ) {
        add(CampusFeature(group, title, aliases, requiresTap) { vm, _ -> open(vm) })
    }

    fun academic(tab: AcademicCenterTab, aliases: String) {
        feature(FeatureGroup.ACADEMIC, tab.label, aliases) {
            it.openDetail(DetailRoute.XqeAcademic(tab.ordinal))
        }
    }
    fun timetable(panel: TimetablePanel, aliases: String) {
        feature(FeatureGroup.ACADEMIC, panel.label, aliases) {
            it.selectTab(MainTab.TIMETABLE)
            it.selectTimetablePanel(panel)
        }
    }
    timetable(TimetablePanel.COURSES, "课程表 我的课程 课程安排 有没有课 上什么课 有什么课 什么时候上课 几点上课 有课 的课 今天课表 查课表 上课时间 喜鹊儿 kb wdkb kebiao wodekebiao kechengbiao")
    academic(AcademicCenterTab.EXAMS, "考试安排 考试科目 期末考试 补考 排考 考场查询 座位 自定义考试 考务 考试时间 哪天考试 考试地点 考试查询 查考试 几点考试 什么时候考试 在哪考试 考试在哪 考试在哪儿 ksap kaoshi kaoshianpai")
    academic(AcademicCenterTab.GRADES, "查成绩 成绩单 成绩查询 课程成绩 查分 分数 绩点 学分 四六级 四级 六级 等级考试 cj xycj chengji xueyechengji gpa cet")
    academic(AcademicCenterTab.EVALUATION, "评课 评教问卷 评价老师 教学评价 教师评价 xspj pj pingjiao xueshengpingjiao")
    timetable(TimetablePanel.ROOMS, "自习室 空闲教室 空余教室 找教室 查教室 自习教室 哪里自习 适合自习 自习 找空教室 kjs zxs kongjiaoshi zixishi")
    timetable(TimetablePanel.TEACHERS, "老师课表 查老师 教师查询 教师课程 jskb jiaoshikebiao")
    feature(FeatureGroup.ACADEMIC, "校历", "学校日历 学期 周次 第几周 放假 什么时候放假 节假日 xl xiaoli") {
        it.openDetail(DetailRoute.SchoolCalendar)
    }
    academic(AcademicCenterTab.TRAINING_PLAN, "毕业学分 必修 选修 pyfa peiyangfangan")

    fun service(category: LifeCategory, aliases: String) {
        feature(FeatureGroup.LIFE, category.label, aliases) { it.openDetail(it.uiState.value.qzxy.serviceRoute(category)) }
    }
    service(LifeCategory.SHOWER, "热水 淋浴 浴室 洗浴 蓝牙 洗澡设备 洗澡热水 xz xizao")
    service(LifeCategory.DRINKING, "饮水 直饮水 饮水机 打水 接水 饮水设备 hs heshui yinshuiji")
    service(LifeCategory.WASHER, "洗衣机 洗衣服 洗涤 洗衣设备 xy xyj xiyi xiyiji")
    service(LifeCategory.HAIR_DRYER, "吹风机 电吹风 吹头发 吹风设备 cf cfj chuifeng chuifengji")
    feature(FeatureGroup.LIFE, "绑定设备", "添加设备 扫码 设备管理 绑设备 bdsb bangdingshebei") {
        it.openDetail(if (it.uiState.value.qzxy.isLoggedIn) DetailRoute.AddDevice else DetailRoute.BindQzxy)
    }
    feature(FeatureGroup.LIFE, "钱包充值", "趣智校园 趣智生活 余额 钱包余额 洗澡充值 充钱 充水费 充余额 充钱包 qianbaochongzhi cz qzxy qbcz") { it.openCampusCard() }
    feature(FeatureGroup.LIFE, "生活账单", "消费记录 交易明细 趣智账单 zd shzd shenghuozhangdan") {
        it.openDetail(if (it.uiState.value.qzxy.isLoggedIn) DetailRoute.Bills else DetailRoute.BindQzxy)
    }
    feature(FeatureGroup.LIFE, "校园一卡通", "饭卡 校园卡 一卡通充值 饭卡余额 校园卡余额 一卡通余额 余额 账单 ykt xyykt yikatong xiaoyuanyikatong") { it.openDetail(DetailRoute.Ykt) }
    feature(FeatureGroup.LIFE, "消费统计", "支出 开销 预算 月报 账单统计 花了多少钱 xftj xiaofeitongji") { it.openDetail(DetailRoute.SpendingStats) }
    feature(FeatureGroup.LIFE, "宿舍外出报备", "宿舍报备 智慧校园 请假 离校 销假 门禁 晚归 ssbb wcbb 外出请假 sswcbb sushewaichubaobei") {
        it.openDetail(if (it.uiState.value.dorm.isBound) DetailRoute.DormLeave else DetailRoute.DormLogin)
    }

    feature(FeatureGroup.LIBRARY, "图书借阅", "图书馆 借书 续借 还书 借阅历史 到期 tsg tsjy tushuguan tushujieyue") { it.openDetail(DetailRoute.Library) }
    feature(FeatureGroup.LIBRARY, "馆藏检索", "查书 找书 搜书 图书搜索 图书查询 书籍 isbn gcjs guancangjiansuo") { it.openDetail(DetailRoute.LibrarySearch) }
    feature(FeatureGroup.LIBRARY, "借阅目标", "每月借阅目标 读书目标 月度目标 阅读计划 jymb jieyuemubiao") { it.openProfileDialog(ProfileDialog.LIBRARY_GOAL) }

    fun second(title: String, aliases: String, route: DetailRoute) {
        feature(FeatureGroup.SECOND, title, aliases) { it.openDetail(route) }
    }
    second("第二课堂", "二课 学时 成绩 学分 排名 dekt erke dierketang", DetailRoute.SecondClassroom)
    second("综合测评", "综测 综评 zc zhcp zongce zongheceping", DetailRoute.SecondClassroomEvaluate)
    second("活动广场", "活动报名 报名活动 hdgc huodongguangchang", DetailRoute.SecondClassroomActivityPlaza)
    second("组织广场", "社团 学生组织 zzgc zuzhiguangchang", DetailRoute.SecondClassroomOrgPlaza)
    second("奖项申报", "获奖 奖励 申报管理 jxsb jiangxiangshenbao", DetailRoute.SecondClassroomDeclare)
    second("教务赋分", "赋分明细 jwff jiaowufufen", DetailRoute.SecondClassroomAssign)
    second("常见问题", "帮助 faq cjwt changjianwenti", DetailRoute.SecondClassroomFaq)
    SecondClassroomHubSection.entries.forEach { section ->
        val aliases = when (section) {
            SecondClassroomHubSection.INBOX -> "收件箱 通知 ybyxx yuebanyuxiaoxi"
            SecondClassroomHubSection.SQUARE -> "xydt xiaoyuandongtai"
            SecondClassroomHubSection.CLOCK -> "签到 mrdk meiridaka"
            SecondClassroomHubSection.SITE -> "cdcx changdichaxun"
            SecondClassroomHubSection.IDEOLOGY -> "szjy sizhengjiaoyu"
            SecondClassroomHubSection.INNOVATION -> "cxcy chuangxinchuangye"
            SecondClassroomHubSection.VOLUNTEER -> "志愿者 zygy zhiyuangongyi"
            SecondClassroomHubSection.PRACTICE -> "shsj shehuishijian"
            SecondClassroomHubSection.BUILD -> "gjhd gongjianhuodong"
        }
        second(section.title, aliases, DetailRoute.SecondClassroomHub(section))
    }
    ExpressPickupTarget.entries.forEach { target ->
        val aliases = when (target) {
            ExpressPickupTarget.TAOBAO -> "淘宝快递 取件码 菜鸟 tb tbdqkd taobaodaiqukuaidi"
            ExpressPickupTarget.PINDUODUO -> "拼多多快递 取件码 pdd pdddqkd pinduoduodaiqukuaidi"
            ExpressPickupTarget.JD -> "京东快递 取件码 jd jdsfm jingdongshenfenma"
        }
        add(CampusFeature(FeatureGroup.PICKUP, target.title, aliases, requiresTap = true) { vm, context ->
            ExpressPickupJump.open(context, target, vm::notify)
        })
    }

    feature(FeatureGroup.PROFILE, "账号与绑定", "我的 个人中心 登录 解绑 喜鹊儿 趣智校园 账号管理 zhybd zhanghaoyubangding") { it.selectTab(MainTab.PROFILE) }
    feature(FeatureGroup.PROFILE, "提醒与通知", "上课提醒 设备提醒 消息 通知设置 tx tz txytz tixingyutongzhi") { it.openDetail(DetailRoute.Alerts) }
    feature(FeatureGroup.PROFILE, "外观与个性化", "主题 配色 颜色 调色 深色模式 暗色 夜间模式 浅色模式 磨砂 纯净实体 wg wgygxh waiguanyugexinghua") {
        it.openDetail(DetailRoute.Personalization())
    }
    feature(FeatureGroup.PROFILE, "液态玻璃", "玻璃折射度 玻璃折射 眩光强度 玻璃眩光 光源角度 色散强度 触摸高光 镜面高光 透明度 卡片圆角 边缘宽度 功耗 省电 ytbl yetaiboli boli zheshe xuanguang") {
        it.openDetail(DetailRoute.Personalization(AppearanceTab.GLASS))
    }
    feature(FeatureGroup.PROFILE, "背景照片", "壁纸 背景图 换壁纸 换背景 背景模糊 背景遮罩 bjzp beijingtupian beijingzhaopian bizhi") {
        it.openDetail(DetailRoute.Personalization(AppearanceTab.BACKGROUND))
    }
    feature(FeatureGroup.PROFILE, "课表外观", "课程颜色 课表背景 课表壁纸 课表样式 课程方块 课表视图 隐藏周末 kbwg kebiaowaiguan") {
        it.openDetail(DetailRoute.Personalization(AppearanceTab.TIMETABLE))
    }
    feature(FeatureGroup.PROFILE, "配置备份与导入", "导出 恢复 设置迁移 备份配置 bf pzbfydr peizhibeifenyudaoru") { it.openProfileDialog(ProfileDialog.BACKUP) }
    feature(FeatureGroup.PROFILE, "在线更新", "版本更新 升级 检查更新 查更新 gx zxgx zaixiangengxin", requiresTap = true) {
        it.selectTab(MainTab.PROFILE)
        it.checkForAppUpdate(manual = true)
    }
    feature(FeatureGroup.PROFILE, "关于与数据说明", "关于我们 版本信息 隐私 gy gyysjsm guanyuyushujushuoming") { it.openProfileDialog(ProfileDialog.ABOUT) }
}

private val separators = Regex("[^a-z0-9一-龥]+")
private val filler = Regex(
    "请问|麻烦|请帮我|帮我|我想要|我想|我要|查一下|看一下|查下|找一下|想换个|换个|换一张|一下" +
        "|在哪[里儿]可以|哪[里儿]可以|哪[里儿]有|在哪[里儿]能|哪[里儿]能|在[哪那][里儿]|怎么查|怎么看|怎么",
)
private val questionPrefix = Regex("^(今天|明天|后天|本周|下周|这周|现在|查询|查看|打开|切换到|更换|设置成|调节|调整|修改|查|找|看)+(?=.{2})")
private val ending = Regex("(是否空闲|有没有空位|有空位|有没有空闲|空闲吗|能用吗|在哪里|在哪儿|怎么查|呢|啊|吗|呀)+$")

private fun termsOf(input: String): List<String> {
    val normalized = Normalizer.normalize(input.take(100), Normalizer.Form.NFKC).lowercase()
    val clean = separators.replace(normalized, " ").trim()
    if (clean.isEmpty()) return emptyList()
    // Joined pinyin, spaced syllables and punctuated initials are equivalent.
    if (clean.all { it in 'a'..'z' || it == ' ' }) return listOf(clean.replace(" ", ""))
    return clean.split(' ').mapNotNull { part ->
        val word = filler.replace(ending.replace(part, ""), "")
        val term = questionPrefix.replaceFirst(word, "").let {
            if (it.length >= 4 && it != "我的课表") it.removePrefix("我的") else it
        }
        term.takeIf { it.isNotEmpty() }
    }.distinct()
}

// Bounded one-edit comparison. Only used after exact, title, alias and category matching fail.
private fun oneEdit(input: String, candidate: String): Boolean {
    if (kotlin.math.abs(input.length - candidate.length) > 1) return false
    val pinyin = input.first() in 'a'..'z'
    if (pinyin != (candidate.first() in 'a'..'z') || candidate.length < (if (pinyin) 5 else 3)) return false
    val short = if (input.length <= candidate.length) input else candidate
    val long = if (input.length <= candidate.length) candidate else input
    val i = short.indices.firstOrNull { short[it] != long[it] } ?: return true
    if (short.length != long.length) return short.regionMatches(i, long, i + 1, short.length - i)
    if (short.regionMatches(i + 1, long, i + 1, short.length - i - 1)) return true
    return i + 1 < short.length && short[i] == long[i + 1] && short[i + 1] == long[i] &&
        short.regionMatches(i + 2, long, i + 2, short.length - i - 2)
}

internal fun isSearchSuggestion(input: String, results: List<CampusFeature>): Boolean {
    val first = results.firstOrNull() ?: return false
    return termsOf(input).any { first.rank(it) == null }
}

internal fun searchShortcut(input: String, results: List<CampusFeature>): CampusFeature? {
    if (input.isBlank() || isSearchSuggestion(input, results)) return null
    val query = termsOf(input).joinToString("")
    if (query.length < 2) return null
    val target = results.firstOrNull { it.title == query } ?: when {
        query == "我的" || FeatureGroup.entries.any { query in it.names } -> null
        results.size == 1 -> results.first()
        // An exact alias such as 壁纸 beats a partial keyword such as 课表壁纸.
        results.firstOrNull()?.rank(query) == 3 -> results.singleOrNull { it.rank(query) == 3 }
        else -> results.singleOrNull { query in it.title }
    }
    return target?.takeUnless { it.requiresTap }
}

internal fun searchFeatures(input: String): List<CampusFeature> {
    if (input.isBlank()) return featureDirectory
    val terms = termsOf(input)
    if (terms.isEmpty()) return emptyList()
    val matches = featureDirectory.mapNotNull { feature ->
        var score = 0
        for (term in terms) score += feature.rank(term) ?: return@mapNotNull null
        feature to score
    }.sortedBy { it.second }.map { it.first }
    if (matches.isNotEmpty()) return matches
    val term = terms.singleOrNull() ?: return emptyList()
    val minimum = if (term.first() in 'a'..'z') 5 else 3
    if (term.length !in minimum..30) return emptyList()
    return featureDirectory.filter { it.resembles(term) }.take(4)
}
