package com.slu.campus.ui.screens

import android.app.DatePickerDialog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VolunteerActivism
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slu.campus.data.Accent
import com.slu.campus.online.EvaluateApplyPayload
import com.slu.campus.online.EvaluateAttachment
import com.slu.campus.online.EvaluateProjectItem
import com.slu.campus.online.EvaluateRequestRecord
import com.slu.campus.online.SecondClassroomAchievementTag
import com.slu.campus.online.SecondClassroomDefaults
import com.slu.campus.online.SecondClassroomDraftAttachment
import com.slu.campus.online.SecondClassroomModuleEntry
import com.slu.campus.online.SecondClassroomStatItem
import com.slu.campus.online.formatSecondClassroomScore
import com.slu.campus.online.formatSecondClassroomTotalScore
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.DetailRoute
import com.slu.campus.ui.SecondClassroomHubSection
import com.slu.campus.ui.SecondClassroomUiState
import com.slu.campus.ui.components.AccentIconBox
import com.slu.campus.ui.components.CampusCard
import com.slu.campus.ui.components.ChoicePill
import com.slu.campus.ui.components.DetailScaffold
import com.slu.campus.ui.components.EmptyState
import com.slu.campus.ui.components.HeroCardContainer
import com.slu.campus.ui.components.InfoNote
import com.slu.campus.ui.components.LoadingRow
import com.slu.campus.ui.components.PagePadding
import com.slu.campus.ui.components.PrimaryActionButton
import com.slu.campus.ui.components.SectionHeader
import com.slu.campus.ui.components.StatusBadge
import com.slu.campus.ui.components.pressScale
import com.slu.campus.ui.theme.accentColors
import com.slu.campus.ui.theme.heroBlueGradient
import com.slu.campus.ui.theme.isDarkSurface
import java.time.LocalDate
import java.util.Locale

private enum class SecondClassroomTab(val label: String) {
    OVERVIEW("总览"),
    ACHIEVEMENT("成绩排名"),
    ACTIVITIES_EVAL("活动测评"),
    ARCHIVE("个人档案"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecondClassroomScreen(
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val sc = state.secondClassroom
    val colors = MaterialTheme.colorScheme
    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
    var showLogoutDialog by remember { mutableStateOf(false) }

    val tab = SecondClassroomTab.entries[selectedTabIndex.coerceIn(0, SecondClassroomTab.entries.lastIndex)]

    LaunchedEffect(sc.isLoggedIn) {
        if (sc.isLoggedIn && !sc.homeLoaded && !sc.homeLoading) {
            viewModel.loadSecondClassroomHome(force = false)
        }
    }
    LaunchedEffect(sc.isLoggedIn, tab) {
        if (!sc.isLoggedIn) return@LaunchedEffect
        when (tab) {
            SecondClassroomTab.OVERVIEW -> {
                if (!sc.homeLoaded) viewModel.loadSecondClassroomHome()
                if (!sc.evaluateLoaded) viewModel.loadSecondClassroomEvaluate()
            }
            SecondClassroomTab.ACHIEVEMENT -> viewModel.loadSecondClassroomAchievement()
            SecondClassroomTab.ACTIVITIES_EVAL -> {
                viewModel.loadSecondClassroomEvaluate()
                viewModel.loadSecondClassroomMyActivities()
            }
            SecondClassroomTab.ARCHIVE -> {
                viewModel.loadSecondClassroomRewards()
                viewModel.loadSecondClassroomExaminations()
                viewModel.loadSecondClassroomSiteApplies()
                viewModel.loadSecondClassroomOrganizations()
                viewModel.loadSecondClassroomCredit()
            }
        }
    }

    DetailScaffold(
        title = "第二课堂",
        onBack = viewModel::closeDetail,
        actions = {
            if (sc.isLoggedIn) {
                IconButton(
                    onClick = { viewModel.openDetail(DetailRoute.SecondClassroomHub(SecondClassroomHubSection.INBOX)) },
                ) {
                    Icon(Icons.Rounded.Notifications, contentDescription = "阅办与消息")
                }
                IconButton(
                    onClick = {
                        when (tab) {
                            SecondClassroomTab.OVERVIEW -> {
                                viewModel.loadSecondClassroomHome(force = true, announce = true)
                                viewModel.loadSecondClassroomEvaluate(force = true)
                            }
                            SecondClassroomTab.ACHIEVEMENT -> viewModel.loadSecondClassroomAchievement(force = true)
                            SecondClassroomTab.ACTIVITIES_EVAL -> {
                                viewModel.loadSecondClassroomEvaluate(force = true)
                                viewModel.loadSecondClassroomMyActivities(force = true)
                            }
                            SecondClassroomTab.ARCHIVE -> {
                                viewModel.loadSecondClassroomRewards(force = true)
                                viewModel.loadSecondClassroomExaminations(force = true)
                                viewModel.loadSecondClassroomSiteApplies(force = true)
                                viewModel.loadSecondClassroomOrganizations(force = true)
                                viewModel.loadSecondClassroomCredit(force = true)
                            }
                        }
                    },
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "刷新")
                }
                IconButton(onClick = { showLogoutDialog = true }) {
                    Icon(Icons.AutoMirrored.Rounded.ExitToApp, contentDescription = "退出第二课堂")
                }
            }
        },
    ) {
        if (!sc.isLoggedIn) {
            Box(modifier = Modifier.fillMaxSize().padding(PagePadding), contentAlignment = Alignment.Center) {
                EmptyState(
                    icon = Icons.Rounded.School,
                    title = if (sc.sessionExpired) "第二课堂登录已失效" else "尚未登录第二课堂",
                    description = "登录后可查看二课总成绩、毕业维度进度、排行榜、校园动态服务、活动与综合测评。",
                    actionLabel = if (sc.sessionExpired) "重新登录" else "去登录",
                    onAction = { viewModel.openDetail(DetailRoute.SecondClassroomLogin) },
                )
            }
            return@DetailScaffold
        }

        val dynamicEntries = remember(sc.modules) {
            val base = (sc.modules.schoolServices + sc.modules.mine)
                .filterNot { it.router.equals("/service/more", ignoreCase = true) || it.name.trim() == "更多" }
            val extra = listOf(
                SecondClassroomModuleEntry(id = -101L, name = "校园动态", router = "/Square"),
                SecondClassroomModuleEntry(id = -102L, name = "阅办消息", router = "/needDealt"),
            )
            (base + extra).distinctBy { "${it.name}:${it.router}" }
        }
        val featuredActivities = remember(sc.homeActivities, sc.modules.stuActivities) {
            (sc.modules.stuActivities + sc.homeActivities).distinctBy { it.id }
        }

        val isTabRefreshing = when (tab) {
            SecondClassroomTab.OVERVIEW -> sc.homeLoading
            SecondClassroomTab.ACHIEVEMENT -> sc.achievementLoading
            SecondClassroomTab.ACTIVITIES_EVAL -> sc.evaluateLoading || sc.myActivitiesLoading
            SecondClassroomTab.ARCHIVE -> sc.rewardsLoading || sc.examsLoading || sc.siteAppliesLoading || sc.orgsLoading || sc.creditLoading
        }

        PullToRefreshBox(
            isRefreshing = isTabRefreshing,
            onRefresh = {
                when (tab) {
                    SecondClassroomTab.OVERVIEW -> {
                        viewModel.loadSecondClassroomHome(force = true, announce = false)
                        viewModel.loadSecondClassroomEvaluate(force = true)
                    }
                    SecondClassroomTab.ACHIEVEMENT -> viewModel.loadSecondClassroomAchievement(force = true)
                    SecondClassroomTab.ACTIVITIES_EVAL -> {
                        viewModel.loadSecondClassroomEvaluate(force = true)
                        viewModel.loadSecondClassroomMyActivities(force = true)
                    }
                    SecondClassroomTab.ARCHIVE -> {
                        viewModel.loadSecondClassroomRewards(force = true)
                        viewModel.loadSecondClassroomExaminations(force = true)
                        viewModel.loadSecondClassroomSiteApplies(force = true)
                        viewModel.loadSecondClassroomOrganizations(force = true)
                        viewModel.loadSecondClassroomCredit(force = true)
                    }
                }
            },
            modifier = Modifier.fillMaxSize(),
        ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = PagePadding, end = PagePadding, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                SecondClassroomHeroDashboard(sc = sc)
            }
            if (sc.homePartialErrors.isNotEmpty()) {
                item {
                    PartialDegradeBanner(errors = sc.homePartialErrors)
                }
            }
            item {
                SecondClassroomSegmentedBar(
                    selectedIndex = selectedTabIndex,
                    onSelect = { selectedTabIndex = it },
                )
            }

            when (tab) {
                SecondClassroomTab.OVERVIEW -> {
                    if (sc.homeLoading && !sc.homeLoaded) {
                        item { LoadingRow("正在同步第二课堂数据…") }
                    }
                    if (sc.reportPop.hasPop) {
                        item {
                            ReportPopBanner(
                                title = sc.reportPop.title.ifBlank { "成绩报告提醒" },
                                content = sc.reportPop.content,
                            )
                        }
                    }
                    // 0) Student data strip from user/modules.stuData
                    if (sc.modules.stuData.isNotEmpty()) {
                        item {
                            SectionHeader(
                                title = sc.modules.stuDataTitle.ifBlank { "数据提醒" },
                                actionLabel = "教务赋分",
                                onAction = { viewModel.openDetail(DetailRoute.SecondClassroomAssign) },
                            )
                        }
                        item {
                            StuDataStripCard(
                                stats = sc.modules.stuData,
                                onStatClick = { stat ->
                                    when {
                                        stat.url.contains("score", ignoreCase = true) ->
                                            selectedTabIndex = SecondClassroomTab.ACHIEVEMENT.ordinal
                                        stat.url.contains("Acitivty", ignoreCase = true) || stat.url.contains("activity", ignoreCase = true) ->
                                            selectedTabIndex = SecondClassroomTab.ACTIVITIES_EVAL.ordinal
                                        stat.url.contains("Project", ignoreCase = true) ->
                                            viewModel.openDetail(DetailRoute.SecondClassroomDeclare)
                                        else -> viewModel.openDetail(DetailRoute.SecondClassroomAssign)
                                    }
                                },
                            )
                        }
                    }
                    // 1) Core clarity: Dimension Progress Bars directly on Overview
                    val tags = sc.achievement?.tags.orEmpty()
                    if (tags.isNotEmpty()) {
                        item {
                            SectionHeader(
                                title = "毕业维度进度",
                                supporting = buildDimensionSummary(tags),
                                actionLabel = "成绩详情",
                                onAction = { selectedTabIndex = SecondClassroomTab.ACHIEVEMENT.ordinal },
                            )
                        }
                        item {
                            DimensionProgressCard(tags = tags, fallbackUnit = sc.scoreUnit)
                        }
                    }
                    // 2) Dynamic user/modules rendered as clean 4-column visual icon grid (all wired!)
                    if (dynamicEntries.isNotEmpty()) {
                        item {
                            SectionHeader(
                                title = sc.modules.schoolServiceTitle.ifBlank { "校园服务" },
                                supporting = "已接入全部校园模块与申报管理",
                            )
                        }
                        item {
                            DynamicServiceGridCard(
                                entries = dynamicEntries,
                                onEntryClick = { entry ->
                                    routeDynamicModule(
                                        entry = entry,
                                        onSelectTab = { selectedTabIndex = it.ordinal },
                                        onOpenDetail = viewModel::openDetail,
                                    )
                                },
                            )
                        }
                    }
                    // 3) Quick Comprehensive Evaluation Hub Banner
                    item {
                        EvaluateHubBannerCard(
                            projectsTotal = sc.evaluateProjectsTotal,
                            requestsTotal = sc.evaluateRequestsTotal,
                            onClick = { viewModel.openDetail(DetailRoute.SecondClassroomEvaluate) },
                        )
                    }
                    // 4) Campus Announcements
                    if (sc.announcements.isNotEmpty()) {
                        item { SectionHeader(title = "通知公告") }
                        item {
                            CampusCard(contentPadding = PaddingValues(vertical = 6.dp)) {
                                sc.announcements.take(4).forEachIndexed { idx, notice ->
                                    if (idx > 0) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                            color = colors.outlineVariant.copy(alpha = 0.55f),
                                        )
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 11.dp),
                                        verticalAlignment = Alignment.Top,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .padding(top = 6.dp)
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(colors.primary),
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = notice.title,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                                color = colors.onSurface,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (notice.publishTime.isNotBlank()) {
                                                Spacer(modifier = Modifier.height(3.dp))
                                                Text(
                                                    text = notice.publishTime,
                                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                                    color = colors.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    // 5) Featured Activities (clickable to detail + jump to plaza)
                    if (featuredActivities.isNotEmpty()) {
                        item {
                            SectionHeader(
                                title = sc.modules.stuActivityTitle.ifBlank { "推荐活动" },
                                actionLabel = "活动广场",
                                onAction = { viewModel.openDetail(DetailRoute.SecondClassroomActivityPlaza) },
                            )
                        }
                        items(featuredActivities.take(6), key = { "home-act-${it.id}" }) { activity ->
                            PlazaActivityCard(
                                activity = activity,
                                scoreUnit = sc.scoreUnit,
                                onClick = { viewModel.openDetail(DetailRoute.SecondClassroomActivityDetail(activity.id)) },
                            )
                        }
                    }
                    // 6) Ways Convert
                    if (sc.waysConvert.isNotEmpty()) {
                        item { SectionHeader(title = "学时换算说明") }
                        item {
                            CampusCard(contentPadding = PaddingValues(14.dp)) {
                                sc.waysConvert.forEachIndexed { idx, way ->
                                    if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                                    Text(
                                        text = way.name.ifBlank { "换算规则 ${idx + 1}" },
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    if (way.description.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(3.dp))
                                        Text(
                                            text = way.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                SecondClassroomTab.ACHIEVEMENT -> {
                    if (sc.achievementLoading) {
                        item { LoadingRow("正在同步二课成绩与排名…") }
                    }
                    if (!sc.achievementError.isNullOrBlank()) {
                        item { InfoNote("部分成绩接口提示：${sc.achievementError}") }
                    }
                    val tags = sc.achievement?.tags.orEmpty()
                    if (tags.isNotEmpty()) {
                        item {
                            SectionHeader(
                                title = "维度达标明细",
                                supporting = buildDimensionSummary(tags),
                            )
                        }
                        item {
                            DimensionProgressCard(tags = tags, showSchoolAvg = true, fallbackUnit = sc.scoreUnit)
                        }
                    }
                    if (sc.classifyScores.isNotEmpty()) {
                        item { SectionHeader(title = "按分类分布", supporting = "点击有明细的分类可展开获分记录") }
                        item {
                            val maxVal = sc.classifyScores.maxOfOrNull { it.value }?.takeIf { it > 0.0 } ?: 1.0
                            var expandedClassify by remember { mutableStateOf<String?>(null) }
                            CampusCard(contentPadding = PaddingValues(16.dp)) {
                                sc.classifyScores.forEachIndexed { idx, row ->
                                    if (idx > 0) Spacer(modifier = Modifier.height(12.dp))
                                    val unitLabel = sc.scoreUnit
                                    val hasRecords = row.records.isNotEmpty()
                                    val expanded = expandedClassify == row.name
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(if (hasRecords) Modifier.clickable { expandedClassify = if (expanded) null else row.name } else Modifier),
                                    ) {
                                        ScoreBarRow(
                                            label = row.name + if (hasRecords) "（${row.records.size} 项）" else "",
                                            valueText = "${formatScoreNum(row.value)} $unitLabel",
                                            subText = row.minValue?.let { "最低要求 ${formatScoreNum(it)} $unitLabel" },
                                            progress = (row.value / (row.minValue?.takeIf { it > 0.0 } ?: maxVal)).toFloat().coerceIn(0f, 1f),
                                            met = row.minValue?.let { row.value >= it },
                                        )
                                        if (expanded && hasRecords) {
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = colors.surfaceContainerLow,
                                            ) {
                                                Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                                                    row.records.forEachIndexed { rIdx, rec ->
                                                        if (rIdx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = colors.outlineVariant.copy(alpha = 0.4f))
                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                            Column(modifier = Modifier.weight(1f)) {
                                                                Text(rec.name, style = MaterialTheme.typography.labelMedium, color = colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                                if (rec.time.isNotBlank()) {
                                                                    Text(rec.time, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                                                                }
                                                            }
                                                            Spacer(modifier = Modifier.width(8.dp))
                                                            Text(
                                                                "+${formatScoreNum(rec.hours)} $unitLabel",
                                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                                                                color = colors.primary,
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (sc.termScores.isNotEmpty()) {
                        item { SectionHeader(title = "历年学期统计", supporting = "点击学期可展开详细成绩单") }
                        item {
                            var expandedTerm by remember { mutableStateOf<String?>(null) }
                            CampusCard(contentPadding = PaddingValues(vertical = 6.dp)) {
                                sc.termScores.forEachIndexed { idx, row ->
                                    if (idx > 0) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                            color = colors.outlineVariant.copy(alpha = 0.55f),
                                        )
                                    }
                                    val expanded = expandedTerm == row.termName
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(if (row.records.isNotEmpty()) Modifier.clickable { expandedTerm = if (expanded) null else row.termName } else Modifier)
                                            .padding(horizontal = 16.dp, vertical = 11.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(row.termName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                                row.count?.let {
                                                    Text("参与 $it 项", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                                                }
                                            }
                                            Text(
                                                text = "${formatSecondClassroomTotalScore(row.value)} ${sc.scoreUnit}",
                                                style = MaterialTheme.typography.titleSmall.copy(
                                                    fontWeight = FontWeight.Bold,
                                                    fontFeatureSettings = "tnum",
                                                ),
                                                color = colors.primary,
                                            )
                                            if (row.records.isNotEmpty()) {
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Icon(
                                                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                                    contentDescription = null,
                                                    tint = colors.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                        if (expanded && row.records.isNotEmpty()) {
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = colors.surfaceContainerLow,
                                            ) {
                                                Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                                                    row.records.forEachIndexed { rIdx, rec ->
                                                        if (rIdx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = colors.outlineVariant.copy(alpha = 0.4f))
                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                            Column(modifier = Modifier.weight(1f)) {
                                                                Text(rec.name, style = MaterialTheme.typography.labelMedium, color = colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                                val meta = listOf(rec.classifyName, rec.time).filter { it.isNotBlank() }.joinToString(" · ")
                                                                if (meta.isNotBlank()) {
                                                                    Text(meta, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                                                                }
                                                            }
                                                            Spacer(modifier = Modifier.width(8.dp))
                                                            Text(
                                                                "+${formatScoreNum(rec.hours)} ${sc.scoreUnit}",
                                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                                                                color = colors.primary,
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    sc.selfRank?.takeIf { it.rank != null || it.value != null }?.let { self ->
                        item { SectionHeader(title = "我的排名") }
                        item {
                            CampusCard(
                                borderColor = colors.primary.copy(alpha = 0.32f),
                                contentPadding = PaddingValues(16.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    AccentIconBox(Icons.Rounded.EmojiEvents, Accent.ORANGE, size = 44.dp, iconSize = 22.dp)
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = self.rank?.let { "当前第 $it 名" } ?: "已进入统计",
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                            color = colors.onSurface,
                                        )
                                        val totalHint = self.totalCount?.takeIf { it > 0 }?.let { "共 $it 人参与排名" }
                                        if (totalHint != null) {
                                            Text(totalHint, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                                        }
                                    }
                                    self.value?.let { v ->
                                        Text(
                                            text = "${formatSecondClassroomTotalScore(v)} ${self.unit}",
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontFeatureSettings = "tnum",
                                            ),
                                            color = colors.primary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (sc.rankList.isNotEmpty()) {
                        item { SectionHeader(title = "校园排行榜") }
                        item {
                            CampusCard(contentPadding = PaddingValues(vertical = 6.dp)) {
                                sc.rankList.forEachIndexed { idx, item ->
                                    if (idx > 0) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                            color = colors.outlineVariant.copy(alpha = 0.55f),
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        RankMedalBadge(rank = item.rank)
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(item.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                            if (item.college.isNotBlank()) {
                                                Text(
                                                    item.college,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = colors.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        Text(
                                            text = "${formatSecondClassroomTotalScore(item.value)} ${item.unit}",
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontWeight = FontWeight.SemiBold,
                                                fontFeatureSettings = "tnum",
                                            ),
                                            color = colors.primary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (sc.achievementLoaded && tags.isEmpty() && sc.classifyScores.isEmpty() &&
                        sc.termScores.isEmpty() && sc.rankList.isEmpty()
                    ) {
                        item {
                            EmptyState(
                                icon = Icons.Rounded.EmojiEvents,
                                title = "暂无二课成绩明细",
                                description = "当前账号暂无已统计的二课学时明细或排名记录。",
                            )
                        }
                    }
                }

                SecondClassroomTab.ACTIVITIES_EVAL -> {
                    item {
                        EvaluateHubBannerCard(
                            projectsTotal = sc.evaluateProjectsTotal,
                            requestsTotal = sc.evaluateRequestsTotal,
                            onClick = { viewModel.openDetail(DetailRoute.SecondClassroomEvaluate) },
                        )
                    }
                    if (sc.evaluateLoading || sc.myActivitiesLoading) {
                        item { LoadingRow("正在加载综合测评与活动记录…") }
                    }
                    if (!sc.evaluateError.isNullOrBlank()) {
                        item { InfoNote(sc.evaluateError) }
                    }
                    if (sc.evaluateRequests.isNotEmpty()) {
                        item {
                            SectionHeader(
                                title = "我的综合测评申报",
                                supporting = "共 ${sc.evaluateRequestsTotal} 条 · 点击查看审批流与修改管理",
                                actionLabel = "全部",
                                onAction = { viewModel.openDetail(DetailRoute.SecondClassroomEvaluate) },
                            )
                        }
                        items(sc.evaluateRequests.take(6), key = { "req-${it.id}" }) { record ->
                            EvaluateRequestCard(
                                record = record,
                                onClick = { viewModel.openDetail(DetailRoute.SecondClassroomEvaluateApplyDetail(record.id)) },
                            )
                        }
                    }
                    item {
                        SectionHeader(
                            title = "我的活动记录",
                            supporting = if (sc.myActivitiesLoaded) "共 ${sc.myActivitiesTotal} 项 · 点击看详情" else null,
                            actionLabel = "活动广场",
                            onAction = { viewModel.openDetail(DetailRoute.SecondClassroomActivityPlaza) },
                        )
                    }
                    if (!sc.myActivitiesError.isNullOrBlank()) {
                        item { InfoNote(sc.myActivitiesError) }
                    } else if (sc.myActivitiesLoaded && sc.myActivities.isEmpty()) {
                        item {
                            CompactEmptyCard(
                                icon = Icons.Rounded.Event,
                                text = "暂无参与的活动记录（点击右上角去活动广场逛逛）",
                            )
                        }
                    } else {
                        items(sc.myActivities, key = { "my-act-${it.id}" }) { activity ->
                            PlazaActivityCard(
                                activity = activity,
                                scoreUnit = sc.scoreUnit,
                                onClick = { viewModel.openDetail(DetailRoute.SecondClassroomActivityDetail(activity.id)) },
                            )
                        }
                    }
                }

                SecondClassroomTab.ARCHIVE -> {
                    if (sc.rewardsLoading || sc.examsLoading || sc.siteAppliesLoading || sc.orgsLoading || sc.creditLoading) {
                        item { LoadingRow("正在加载个人二课档案…") }
                    }
                    // Credit Archive (with real credit value & type selector)
                    item {
                        val credit = sc.creditSummary
                        ArchiveSectionCard(
                            icon = Icons.Rounded.VerifiedUser,
                            accent = Accent.TEAL,
                            title = "诚信档案",
                            badge = credit?.score?.takeIf { it.isNotBlank() }?.let { "诚信分 $it" },
                            emptyText = sc.creditError ?: "当前未返回诚信明细",
                            isEmpty = credit == null || (credit.score.isBlank() && credit.effectiveLevel.isBlank()),
                        ) {
                            val c = credit ?: return@ArchiveSectionCard
                            Text(
                                text = listOfNotNull(
                                    c.score.takeIf { it.isNotBlank() }?.let { "当前诚信值：$it" },
                                    c.effectiveLevel.takeIf { it.isNotBlank() },
                                    c.faithUpdateTime.takeIf { it.isNotBlank() }?.let { "更新 $it" },
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(1 to "待守约", 2 to "已守约", 3 to "已失约").forEach { (typeId, label) ->
                                    ChoicePill(
                                        text = label,
                                        selected = sc.extra.creditRecordType == typeId,
                                        onClick = { viewModel.loadSecondClassroomCredit(force = true, recordType = typeId) },
                                    )
                                }
                            }
                            if (sc.extra.creditRecords.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                sc.extra.creditRecords.take(4).forEach { rec ->
                                    Text(
                                        "• ${rec.title} ${rec.statusText} ${rec.time}".trim(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.onSurfaceVariant,
                                    )
                                }
                            } else {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text("当前分类下暂无失约/履约记录", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                            }
                        }
                    }
                    // Organizations (plus quick link to 58-org plaza)
                    item {
                        val allOrgs = sc.joinedOrgs + sc.createdOrgs
                        ArchiveSectionCard(
                            icon = Icons.Rounded.Groups,
                            accent = Accent.INDIGO,
                            title = "学生组织",
                            badge = "${allOrgs.size} 个",
                            actionLabel = "组织广场",
                            onAction = { viewModel.openDetail(DetailRoute.SecondClassroomOrgPlaza) },
                            emptyText = sc.orgsError ?: "暂未加入或创建学生组织，可点击右上角浏览全校组织",
                            isEmpty = allOrgs.isEmpty(),
                        ) {
                            allOrgs.forEachIndexed { idx, org ->
                                if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            org.id.toLongOrNull()?.let { viewModel.openDetail(DetailRoute.SecondClassroomOrgDetail(it)) }
                                        },
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(org.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                        val sub = listOfNotNull(
                                            org.roleName.takeIf { it.isNotBlank() },
                                            org.memberCount?.let { "$it 人" },
                                        ).joinToString(" · ")
                                        if (sub.isNotBlank()) {
                                            Text(sub, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                                        }
                                    }
                                    if (org.statusText.isNotBlank()) {
                                        StatusBadge(org.statusText, colors.primaryContainer, colors.onPrimaryContainer)
                                    }
                                }
                            }
                        }
                    }
                    // Rewards & Penalties
                    item {
                        ArchiveSectionCard(
                            icon = Icons.Rounded.Star,
                            accent = Accent.ORANGE,
                            title = "我的奖惩",
                            badge = "${sc.rewardsPenalties.size} 条",
                            emptyText = sc.rewardsError ?: "暂无个人奖惩记录",
                            isEmpty = sc.rewardsPenalties.isEmpty(),
                        ) {
                            sc.rewardsPenalties.forEachIndexed { idx, item ->
                                if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                                Text(item.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                val sub = listOf(item.typeName, item.time, item.detail).filter { it.isNotBlank() }.joinToString(" · ")
                                if (sub.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(sub, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    // Examinations
                    item {
                        val allExams = sc.myExaminations + sc.homeExaminations
                        ArchiveSectionCard(
                            icon = Icons.Rounded.Quiz,
                            accent = Accent.BLUE,
                            title = "在线答题",
                            badge = "${allExams.size} 项",
                            emptyText = sc.examsError ?: "我的答题与在校答题列表均为空",
                            isEmpty = allExams.isEmpty(),
                        ) {
                            allExams.forEachIndexed { idx, exam ->
                                if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                                Text(exam.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                val sub = listOfNotNull(
                                    exam.statusText.takeIf { it.isNotBlank() },
                                    exam.scoreText.takeIf { it.isNotBlank() }?.let { "得分 $it" },
                                    exam.time.takeIf { it.isNotBlank() },
                                ).joinToString(" · ")
                                if (sub.isNotBlank()) {
                                    Text(sub, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    // Site Applies + Site Query entry
                    item {
                        ArchiveSectionCard(
                            icon = Icons.Rounded.Place,
                            accent = Accent.GREEN,
                            title = "场地申请",
                            badge = "${sc.siteApplies.size} 条",
                            actionLabel = "查场地",
                            onAction = { viewModel.openDetail(DetailRoute.SecondClassroomHub(SecondClassroomHubSection.SITE)) },
                            emptyText = sc.siteAppliesError ?: "暂无场地申请记录",
                            isEmpty = sc.siteApplies.isEmpty(),
                        ) {
                            sc.siteApplies.forEachIndexed { idx, site ->
                                if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(site.siteName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                        if (site.timeRange.isNotBlank()) {
                                            Text(site.timeRange, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                                        }
                                    }
                                    if (site.statusText.isNotBlank()) {
                                        StatusBadge(site.statusText, colors.primaryContainer, colors.onPrimaryContainer)
                                    }
                                }
                            }
                        }
                    }
                    // Help & Systempal FAQ entry
                    item {
                        CampusCard(
                            onClick = { viewModel.openDetail(DetailRoute.SecondClassroomFaq) },
                            contentPadding = PaddingValues(16.dp),
                        ) {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                AccentIconBox(Icons.AutoMirrored.Rounded.HelpOutline, Accent.BLUE, size = 38.dp, iconSize = 20.dp)
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("帮助反馈与系统助手", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text("查看签到、失约、奖项申报、学分计算等常见官方解答", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                                }
                                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colors.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
        }
    }

    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            title = { Text("退出第二课堂") },
            text = { Text("退出后会清除本机加密保存的第二课堂登录令牌，不影响喜鹊儿、趣智校园或图书馆账号。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLogoutDialog = false
                        viewModel.logoutSecondClassroom()
                    },
                ) { Text("退出", color = colors.error) }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutDialog = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun SecondClassroomHeroDashboard(sc: SecondClassroomUiState) {
    val session = sc.session ?: return
    val achievement = sc.achievement
    val unit = sc.scoreUnit
    val totalValue = achievement?.totalValue
    val requiredValue = achievement?.requiredValue?.takeIf { it > 0.0 }
    val tags = achievement?.tags.orEmpty()
    val tagsWithReq = tags.filter { (it.minHours ?: 0.0) > 0.0 }
    val metCount = tagsWithReq.count { it.userValue >= (it.minHours ?: 0.0) }

    HeroCardContainer(gradient = heroBlueGradient()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = session.userName.ifBlank { session.account },
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = listOf(session.schoolName, session.collegeName, session.className)
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                        .ifBlank { SecondClassroomDefaults.SCHOOL_NAME },
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.84f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (sc.unreadNoticeCount > 0) {
                StatusBadge(
                    text = "未读 ${sc.unreadNoticeCount}",
                    containerColor = Color.White.copy(alpha = 0.24f),
                    contentColor = Color.White,
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "二课总成绩",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.82f),
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = totalValue?.let(::formatSecondClassroomTotalScore) ?: "—",
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontSize = 34.sp,
                        lineHeight = 38.sp,
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false,
                )
                if (totalValue != null) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = unit,
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.88f),
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(bottom = 5.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                sc.creditSummary?.score?.takeIf { it.isNotBlank() }?.let { cScore ->
                    HeroCompactStat(label = "诚信分", value = cScore, modifier = Modifier.weight(1f))
                }
                HeroCompactStat(
                    label = "排名",
                    value = sc.selfRank?.rank?.let { "#$it" } ?: "—",
                    modifier = Modifier.weight(1f),
                )
                if (tagsWithReq.isNotEmpty()) {
                    HeroCompactStat(
                        label = "维度达标",
                        value = "$metCount/${tagsWithReq.size}",
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        if (totalValue != null && requiredValue != null) {
            val fraction = (totalValue / requiredValue).toFloat().coerceIn(0f, 1f)
            val remaining = (requiredValue - totalValue).coerceAtLeast(0.0)
            Spacer(modifier = Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.22f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                        .background(Color.White),
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "目标 ${formatSecondClassroomTotalScore(requiredValue)} $unit",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = Color.White.copy(alpha = 0.84f),
                )
                Text(
                    text = if (remaining <= 0.0) {
                        "已达成毕业总学时要求"
                    } else {
                        "还差 ${formatSecondClassroomTotalScore(remaining)} $unit"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
private fun HeroCompactStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = Color.White.copy(alpha = 0.16f),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f), maxLines = 1)
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                ),
                color = Color.White,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun SecondClassroomSegmentedBar(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.surface.copy(alpha = 0.82f),
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SecondClassroomTab.entries.forEachIndexed { idx, tab ->
                val selected = idx == selectedIndex
                Surface(
                    onClick = { onSelect(idx) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) colors.primary else Color.Transparent,
                ) {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        ),
                        color = if (selected) colors.onPrimary else colors.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier.padding(vertical = 9.dp, horizontal = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun StuDataStripCard(
    stats: List<SecondClassroomStatItem>,
    onStatClick: (SecondClassroomStatItem) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        stats.forEach { stat ->
            CampusCard(
                onClick = { onStatClick(stat) },
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Column(horizontalAlignment = Alignment.Start) {
                    Text(
                        text = if (stat.label.contains("成绩")) formatSecondClassroomTotalScore(stat.value) else formatScoreNum(stat.value),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = colors.primary,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stat.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun DimensionProgressCard(
    tags: List<SecondClassroomAchievementTag>,
    showSchoolAvg: Boolean = false,
    fallbackUnit: String = "学分",
) {
    val maxVal = tags.maxOfOrNull { maxOf(it.userValue, it.minHours ?: 0.0) }?.takeIf { it > 0.0 } ?: 1.0
    CampusCard(contentPadding = PaddingValues(16.dp)) {
        tags.forEachIndexed { idx, tag ->
            if (idx > 0) Spacer(modifier = Modifier.height(14.dp))
            val unitLabel = fallbackUnit.ifBlank { tag.unit }
            val min = tag.minHours?.takeIf { it > 0.0 }
            val progress = (tag.userValue / (min ?: maxVal)).toFloat().coerceIn(0f, 1f)
            val met = min?.let { tag.userValue >= it }
            val subText = buildList {
                if (min != null) {
                    if (tag.userValue >= min) {
                        add("要求 ${formatScoreNum(min)} $unitLabel · 已达标")
                    } else {
                        add("要求 ${formatScoreNum(min)} $unitLabel · 差 ${formatScoreNum(min - tag.userValue)}")
                    }
                }
                if (showSchoolAvg && tag.schoolValue != null) {
                    add("全校参考 ${formatScoreNum(tag.schoolValue)}")
                }
            }.joinToString(" · ").takeIf { it.isNotBlank() }

            ScoreBarRow(
                label = tag.name,
                valueText = "${formatScoreNum(tag.userValue)} $unitLabel",
                subText = subText,
                progress = progress,
                met = met,
            )
        }
    }
}

@Composable
private fun ScoreBarRow(
    label: String,
    valueText: String,
    subText: String?,
    progress: Float,
    met: Boolean?,
) {
    val colors = MaterialTheme.colorScheme
    val barColor = when (met) {
        true -> colors.tertiary
        false -> colors.primary
        null -> colors.primary
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.width(8.dp))
            if (met == true) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "已达标",
                    tint = colors.tertiary,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
            }
            Text(
                text = valueText,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                ),
                color = barColor,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(50))
                .background(colors.surfaceContainerHighest),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress.coerceAtLeast(if (progress > 0f) 0.03f else 0f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(barColor),
            )
        }
        if (subText != null) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subText,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DynamicServiceGridCard(
    entries: List<SecondClassroomModuleEntry>,
    onEntryClick: (SecondClassroomModuleEntry) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    CampusCard(contentPadding = PaddingValues(horizontal = 10.dp, vertical = 14.dp)) {
        entries.chunked(4).forEachIndexed { rowIdx, rowItems ->
            if (rowIdx > 0) Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                rowItems.forEach { entry ->
                    val (icon, accent) = moduleIconAndAccent(entry)
                    val interaction = remember { MutableInteractionSource() }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .pressScale(interaction, pressedScale = 0.95f)
                            .clickable(interactionSource = interaction, indication = null) { onEntryClick(entry) }
                            .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AccentIconBox(
                            icon = icon,
                            accent = accent,
                            size = 44.dp,
                            iconSize = 22.dp,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = entry.name,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = colors.onSurface,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                repeat(4 - rowItems.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

private fun moduleIconAndAccent(entry: SecondClassroomModuleEntry): Pair<ImageVector, Accent> {
    val router = entry.router.lowercase(Locale.US)
    val name = entry.name
    return when {
        router.contains("evaluate") || name.contains("测评") ->
            Icons.AutoMirrored.Rounded.Assignment to Accent.INDIGO
        router.contains("declare") || name.contains("奖项") ->
            Icons.Rounded.WorkspacePremium to Accent.ORANGE
        router.contains("assign") || name.contains("赋分") ->
            Icons.Rounded.AutoAwesome to Accent.TEAL
        router.contains("scorereport") || name.contains("成绩") ->
            Icons.Rounded.EmojiEvents to Accent.ORANGE
        router.contains("build") || name.contains("共建") ->
            Icons.Rounded.Event to Accent.PURPLE
        router.contains("activity") || router.contains("acitivty") || name.contains("活动") ->
            Icons.Rounded.Event to Accent.BLUE
        router.contains("clock") || name.contains("打卡") ->
            Icons.Rounded.Schedule to Accent.GREEN
        router.contains("reward") || name.contains("奖惩") ->
            Icons.Rounded.Star to Accent.ORANGE
        router.contains("question") || router.contains("exam") || name.contains("答题") || name.contains("问卷") ->
            Icons.Rounded.Quiz to Accent.PURPLE
        router.contains("site") || name.contains("场地") ->
            Icons.Rounded.Place to Accent.GREEN
        router.contains("organ") || name.contains("组织") ->
            Icons.Rounded.Groups to Accent.TEAL
        router.contains("honest") || name.contains("诚信") ->
            Icons.Rounded.VerifiedUser to Accent.CYAN
        router.contains("eduhome") || name.contains("思政") ->
            Icons.Rounded.School to Accent.RED
        router.contains("innovation") || name.contains("创新") ->
            Icons.Rounded.Lightbulb to Accent.ORANGE
        router.contains("volunteer") || name.contains("志愿") ->
            Icons.Rounded.VolunteerActivism to Accent.GREEN
        router.contains("practice") || name.contains("实践") ->
            Icons.Rounded.School to Accent.INDIGO
        router.contains("systempal") || name.contains("帮助") || name.contains("反馈") ->
            Icons.AutoMirrored.Rounded.HelpOutline to Accent.BLUE
        router.contains("square") || name.contains("动态") ->
            Icons.Rounded.Forum to Accent.CYAN
        router.contains("needdealt") || name.contains("阅办") || name.contains("消息") ->
            Icons.Rounded.Notifications to Accent.BLUE
        else -> Icons.Rounded.School to Accent.BLUE
    }
}

@Composable
private fun EvaluateHubBannerCard(
    projectsTotal: Int,
    requestsTotal: Int,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    CampusCard(onClick = onClick, contentPadding = PaddingValues(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AccentIconBox(Icons.AutoMirrored.Rounded.Assignment, Accent.INDIGO, size = 44.dp, iconSize = 22.dp)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "综合测评中心",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onSurface,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "可申报项目 $projectsTotal 项 · 我的申报 $requestsTotal 条 · 支持直接申报与管理",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun PartialDegradeBanner(errors: List<String>) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.errorContainer.copy(alpha = 0.85f),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = colors.onErrorContainer,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "部分模块降级：${errors.take(2).joinToString("；")}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onErrorContainer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ReportPopBanner(title: String, content: String) {
    val colors = MaterialTheme.colorScheme
    CampusCard(contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AccentIconBox(Icons.Rounded.Campaign, Accent.ORANGE, size = 38.dp, iconSize = 19.dp)
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleSmall)
                if (content.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(text = content, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun RankMedalBadge(rank: Int) {
    val isDark = isDarkSurface()
    val (bg, fg) = when (rank) {
        1 -> if (isDark) Color(0xFF4A3B12) to Color(0xFFFFD86B) else Color(0xFFFFF1C1) to Color(0xFF9A6700)
        2 -> if (isDark) Color(0xFF2B3442) to Color(0xFFD5DFEC) else Color(0xFFE7ECF3) to Color(0xFF475569)
        3 -> if (isDark) Color(0xFF4A2B18) to Color(0xFFFFBA8C) else Color(0xFFFFE4D2) to Color(0xFF9A4616)
        else -> MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        modifier = Modifier.size(30.dp),
        shape = CircleShape,
        color = bg,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = "$rank",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                ),
                color = fg,
            )
        }
    }
}

@Composable
private fun ArchiveSectionCard(
    icon: ImageVector,
    accent: Accent,
    title: String,
    badge: String?,
    emptyText: String,
    isEmpty: Boolean,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    CampusCard(contentPadding = PaddingValues(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AccentIconBox(icon = icon, accent = accent, size = 34.dp, iconSize = 18.dp)
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (!badge.isNullOrBlank()) {
                val ac = accentColors(accent)
                StatusBadge(text = badge, containerColor = ac.container, contentColor = ac.content)
            }
            if (!actionLabel.isNullOrBlank() && onAction != null) {
                Spacer(modifier = Modifier.width(4.dp))
                TextButton(onClick = onAction, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                    Text(actionLabel, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.55f))
        Spacer(modifier = Modifier.height(10.dp))
        if (isEmpty) {
            Text(
                text = emptyText,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        } else {
            content()
        }
    }
}

@Composable
private fun CompactEmptyCard(icon: ImageVector, text: String) {
    val colors = MaterialTheme.colorScheme
    CampusCard(contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(text, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}

private fun buildDimensionSummary(tags: List<SecondClassroomAchievementTag>): String {
    val withMin = tags.filter { (it.minHours ?: 0.0) > 0.0 }
    if (withMin.isEmpty()) return "共 ${tags.size} 个维度"
    val met = withMin.count { it.userValue >= (it.minHours ?: 0.0) }
    return "已达标 $met / ${withMin.size} 个维度"
}

private fun routeDynamicModule(
    entry: SecondClassroomModuleEntry,
    onSelectTab: (SecondClassroomTab) -> Unit,
    onOpenDetail: (DetailRoute) -> Unit,
) {
    val router = entry.router.lowercase(Locale.US)
    val name = entry.name
    when {
        router.contains("evaluate") || name.contains("测评") -> onOpenDetail(DetailRoute.SecondClassroomEvaluate)
        router.contains("assign") || name.contains("赋分") -> onOpenDetail(DetailRoute.SecondClassroomAssign)
        router.contains("declare") || name.contains("奖项") -> onOpenDetail(DetailRoute.SecondClassroomDeclare)
        router.contains("activity/build") || name.contains("共建") ->
            onOpenDetail(DetailRoute.SecondClassroomHub(SecondClassroomHubSection.BUILD))
        router.contains("/service/activity") || name == "活动" ->
            onOpenDetail(DetailRoute.SecondClassroomActivityPlaza)
        router.contains("myacitivty") || name.contains("我的活动") ->
            onSelectTab(SecondClassroomTab.ACTIVITIES_EVAL)
        router.contains("/service/organize") || name == "学生组织" ->
            onOpenDetail(DetailRoute.SecondClassroomOrgPlaza)
        router.contains("clock") || name.contains("打卡") ->
            onOpenDetail(DetailRoute.SecondClassroomHub(SecondClassroomHubSection.CLOCK))
        router.contains("eduhome") || name.contains("思政") ->
            onOpenDetail(DetailRoute.SecondClassroomHub(SecondClassroomHubSection.IDEOLOGY))
        router.contains("innovation") || name.contains("创新") ->
            onOpenDetail(DetailRoute.SecondClassroomHub(SecondClassroomHubSection.INNOVATION))
        router.contains("volunteer") || name.contains("志愿") ->
            onOpenDetail(DetailRoute.SecondClassroomHub(SecondClassroomHubSection.VOLUNTEER))
        router.contains("practice") || name.contains("实践") ->
            onOpenDetail(DetailRoute.SecondClassroomHub(SecondClassroomHubSection.PRACTICE))
        router.contains("/service/site") || name == "场地申请" ->
            onOpenDetail(DetailRoute.SecondClassroomHub(SecondClassroomHubSection.SITE))
        router.contains("systempal") || name.contains("帮助") || name.contains("反馈") ->
            onOpenDetail(DetailRoute.SecondClassroomFaq)
        router.contains("needdealt") || name.contains("阅办") || name.contains("消息") ->
            onOpenDetail(DetailRoute.SecondClassroomHub(SecondClassroomHubSection.INBOX))
        router.contains("square") || name.contains("动态") ->
            onOpenDetail(DetailRoute.SecondClassroomHub(SecondClassroomHubSection.SQUARE))
        router.contains("scorereport") || name.contains("成绩") ->
            onSelectTab(SecondClassroomTab.ACHIEVEMENT)
        else -> onSelectTab(SecondClassroomTab.ARCHIVE)
    }
}

@Composable
private fun EvaluateRequestCard(
    record: EvaluateRequestRecord,
    onClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    CampusCard(onClick = onClick, contentPadding = PaddingValues(15.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Text(
                text = record.projectName,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.width(8.dp))
            StatusBadge(
                text = record.statusLabel,
                containerColor = when (record.status) {
                    2 -> colors.tertiaryContainer
                    3 -> colors.errorContainer
                    1 -> colors.secondaryContainer
                    else -> colors.surfaceContainerHighest
                },
                contentColor = when (record.status) {
                    2 -> colors.onTertiaryContainer
                    3 -> colors.onErrorContainer
                    1 -> colors.onSecondaryContainer
                    else -> colors.onSurfaceVariant
                },
            )
        }
        if (record.optionName.isNotBlank()) {
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = record.optionName,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val scoreVal = record.hours ?: record.optionHours
        val meta = listOfNotNull(
            record.classifyName.takeIf { it.isNotBlank() },
            scoreVal?.let { "${formatScoreNum(it)} ${record.scoreUnit}" },
            listOf(record.startTime, record.endTime).filter { it.isNotBlank() }.joinToString(" ~ ").takeIf { it.isNotBlank() },
        ).joinToString(" · ")
        if (meta.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(meta, style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = colors.onSurfaceVariant)
        }
        if (record.remark.isNotBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text("备注：${record.remark}", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        }
    }
}

// -------------------------------------------------------------------------
// M3: Comprehensive Evaluation List & Detail/Draft Validator Screens
// -------------------------------------------------------------------------

@Composable
fun SecondClassroomEvaluateScreen(
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val sc = state.secondClassroom
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var searchQuery by rememberSaveable { mutableStateOf(sc.evaluateSearch) }

    LaunchedEffect(sc.isLoggedIn) {
        if (sc.isLoggedIn && !sc.evaluateLoaded && !sc.evaluateLoading) {
            viewModel.loadSecondClassroomEvaluate()
        }
    }

    DetailScaffold(
        title = "综合测评",
        onBack = viewModel::closeDetail,
        actions = {
            IconButton(onClick = { viewModel.loadSecondClassroomEvaluate(search = searchQuery, force = true) }) {
                Icon(Icons.Rounded.Refresh, contentDescription = "刷新")
            }
        },
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = PagePadding, end = PagePadding, top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("搜索综合测评项目或申报记录") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        TextButton(onClick = { viewModel.loadSecondClassroomEvaluate(search = searchQuery, force = true) }) {
                            Text("搜索")
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                    ),
                )
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoicePill(
                        text = "可申报项目 (${sc.evaluateProjectsTotal})",
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                    )
                    ChoicePill(
                        text = "我的申报 (${sc.evaluateRequestsTotal})",
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                    )
                }
            }
            if (sc.evaluateLoading) {
                item { LoadingRow("正在加载综合测评数据…") }
            }
            if (!sc.evaluateError.isNullOrBlank()) {
                item { InfoNote(sc.evaluateError) }
            }
            if (selectedTab == 0) {
                if (sc.evaluateLoaded && sc.evaluateProjects.isEmpty()) {
                    item {
                        EmptyState(
                            icon = Icons.Rounded.Description,
                            title = "暂无可申报项目",
                            description = "请尝试清空关键词或点击右上角刷新。",
                        )
                    }
                } else {
                    items(sc.evaluateProjects, key = { "eval-proj-${it.id}" }) { project ->
                        EvaluateProjectCard(
                            project = project,
                            onClick = { viewModel.openDetail(DetailRoute.SecondClassroomEvaluateDetail(project.id)) },
                        )
                    }
                }
            } else {
                if (sc.evaluateLoaded && sc.evaluateRequests.isEmpty()) {
                    item {
                        EmptyState(
                            icon = Icons.Rounded.Description,
                            title = "暂无申报记录",
                            description = "你已提交的综合测评申报记录会展示在这里。",
                        )
                    }
                } else {
                    items(sc.evaluateRequests, key = { "eval-req-${it.id}" }) { record ->
                        EvaluateRequestCard(
                            record = record,
                            onClick = { viewModel.openDetail(DetailRoute.SecondClassroomEvaluateApplyDetail(record.id)) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EvaluateProjectCard(
    project: EvaluateProjectItem,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    CampusCard(onClick = onClick, contentPadding = PaddingValues(15.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = project.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(5.dp))
                Text(
                    text = listOfNotNull(
                        project.classifyName.takeIf { it.isNotBlank() },
                        project.optionsCount.takeIf { it > 0 }?.let { "$it 个奖项" },
                        project.applyMembers.takeIf { it > 0 }?.let { "已申报 $it 人" },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
                if (project.closeApplyRemark.isNotBlank()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = project.closeApplyRemark,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.error,
                    )
                }
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colors.onSurfaceVariant)
        }
    }
}

@Composable
fun SecondClassroomEvaluateDetailScreen(
    projectId: Long,
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val sc = state.secondClassroom
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current

    var selectedOptionId by rememberSaveable(projectId) { mutableStateOf<Long?>(null) }
    var startDateStr by rememberSaveable(projectId) { mutableStateOf(LocalDate.now().toString()) }
    var endDateStr by rememberSaveable(projectId) { mutableStateOf(LocalDate.now().toString()) }
    var reportText by rememberSaveable(projectId) { mutableStateOf("") }
    var joinNumber by rememberSaveable(projectId) { mutableIntStateOf(1) }
    var relateKeyword by rememberSaveable(projectId) { mutableStateOf("") }
    var relateActivityId by rememberSaveable(projectId) { mutableStateOf<Long?>(null) }
    var relateActivityName by rememberSaveable(projectId) { mutableStateOf("") }
    val draftAttachments = remember(projectId) { mutableStateListOf<SecondClassroomDraftAttachment>() }
    var statusMessage by remember(projectId) { mutableStateOf<String?>(null) }
    var statusOk by remember(projectId) { mutableStateOf(false) }
    var showConfirmSubmit by remember(projectId) { mutableStateOf(false) }

    val realFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val (err, att) = readLocalDraftAttachment(context, uri)
            if (err != null) {
                statusOk = false
                statusMessage = err
            } else if (att != null) {
                draftAttachments.add(att)
                statusOk = true
                statusMessage = "已添加材料「${att.displayName}」（提交确认后上传至学校平台）"
            }
        }
    }

    LaunchedEffect(projectId) {
        viewModel.loadSecondClassroomEvaluateDetail(projectId)
    }

    val detail = sc.selectedEvaluateDetail?.takeIf { it.id == projectId }
    val selectedOption = detail?.optionList?.firstOrNull { it.id == selectedOptionId }

    fun pickDate(currentIso: String, onPicked: (LocalDate) -> Unit) {
        val initial = runCatching { LocalDate.parse(currentIso) }.getOrDefault(LocalDate.now())
        DatePickerDialog(
            context,
            { _, year, month, dayOfMonth -> onPicked(LocalDate.of(year, month + 1, dayOfMonth)) },
            initial.year,
            initial.monthValue - 1,
            initial.dayOfMonth,
        ).show()
    }

    DetailScaffold(
        title = "综合测评申报",
        onBack = viewModel::closeDetail,
        actions = {
            IconButton(onClick = { viewModel.loadSecondClassroomEvaluateDetail(projectId, force = true) }) {
                Icon(Icons.Rounded.Refresh, contentDescription = "刷新详情")
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = PagePadding)
                .padding(top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (sc.evaluateDetailLoading && detail == null) {
                LoadingRow("正在加载项目详情…")
                return@DetailScaffold
            }
            if (!sc.evaluateDetailError.isNullOrBlank() && detail == null) {
                EmptyState(
                    icon = Icons.Rounded.WarningAmber,
                    title = "加载失败",
                    description = sc.evaluateDetailError,
                    actionLabel = "重试",
                    onAction = { viewModel.loadSecondClassroomEvaluateDetail(projectId, force = true) },
                )
                return@DetailScaffold
            }
            if (detail == null) return@DetailScaffold

            CampusCard(contentPadding = PaddingValues(16.dp)) {
                Text(detail.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (detail.explains.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    InfoNote("申报说明：${detail.explains}")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RequiredFieldLabel(
                    text = "选择奖项",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onBackground,
                    fontWeight = FontWeight.Bold,
                )
                RequiredFieldLabel(
                    text = "为必填项",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            }
            CampusCard(contentPadding = PaddingValues(12.dp)) {
                if (detail.optionList.isEmpty()) {
                    Text("该项目暂未返回可选奖项", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                } else {
                    detail.optionList.forEachIndexed { idx, opt ->
                        if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = selectedOptionId == opt.id,
                                onClick = { selectedOptionId = opt.id },
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(opt.name, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = "${formatScoreNum(opt.hours)} ${opt.des} · ${opt.classify.ifBlank { "综合测评" }} · 已申报 ${opt.applyCount}/${opt.applyNumber}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            CampusCard(contentPadding = PaddingValues(16.dp)) {
                Text("项目日期与报告", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        RequiredFieldLabel(
                            text = "开始日期",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                        OutlinedButton(
                            onClick = { pickDate(startDateStr) { startDateStr = it.toString() } },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(startDateStr, fontSize = 12.sp)
                        }
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        RequiredFieldLabel(
                            text = "结束日期",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                        OutlinedButton(
                            onClick = { pickDate(endDateStr) { endDateStr = it.toString() } },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(endDateStr, fontSize = 12.sp)
                        }
                    }
                }
                if (selectedOption?.requiresJoinNumberStepper == true) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RequiredFieldLabel(
                            text = "参与次数",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { if (joinNumber > 1) joinNumber-- }) {
                            Icon(Icons.Rounded.Remove, contentDescription = "减少")
                        }
                        Text("$joinNumber", style = MaterialTheme.typography.titleSmall)
                        IconButton(onClick = { if (joinNumber < 99) joinNumber++ }) {
                            Icon(Icons.Rounded.Add, contentDescription = "增加")
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = relateKeyword,
                    onValueChange = { relateKeyword = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("关联活动（可选）") },
                    trailingIcon = {
                        TextButton(onClick = { viewModel.searchSecondClassroomRelateActivities(relateKeyword) }) {
                            Text("搜索")
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                )
                if (relateActivityName.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("已关联：$relateActivityName", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = {
                            relateActivityId = null
                            relateActivityName = ""
                        }) { Text("清除") }
                    }
                }
                if (sc.relateActivitySearchResults.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    sc.relateActivitySearchResults.take(3).forEach { act ->
                        TextButton(
                            onClick = {
                                relateActivityId = act.id
                                relateActivityName = act.name
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("关联「${act.name}」", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = reportText,
                    onValueChange = { if (it.length <= SecondClassroomDefaults.MAX_REPORT_LENGTH) reportText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { RequiredFieldLabel("总结报告（${reportText.length}/${SecondClassroomDefaults.MAX_REPORT_LENGTH}）") },
                    minLines = 3,
                    maxLines = 6,
                    shape = RoundedCornerShape(12.dp),
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp), tint = colors.primary)
                    Spacer(modifier = Modifier.width(6.dp))
                    RequiredFieldLabel(
                        text = "证明材料（当前 ${draftAttachments.size} 项，单文件 ≤ 3MB）",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        enabled = !sc.submitting,
                        onClick = { realFilePicker.launch(arrayOf("*/*")) },
                    ) {
                        Text("选择文件")
                    }
                }
                if (draftAttachments.isNotEmpty()) {
                    draftAttachments.forEachIndexed { idx, att ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${idx + 1}. ${att.displayName}（${(att.sizeBytes / 1024L).coerceAtLeast(1L)} KB）",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                enabled = !sc.submitting,
                                onClick = { draftAttachments.removeAt(idx) },
                            ) { Text("移除") }
                        }
                    }
                }
            }

            statusMessage?.let { msg ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = if (statusOk) colors.tertiaryContainer else colors.errorContainer,
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                        Icon(
                            imageVector = if (statusOk) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = if (statusOk) colors.onTertiaryContainer else colors.onErrorContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (statusOk) colors.onTertiaryContainer else colors.onErrorContainer,
                        )
                    }
                }
            }

            PrimaryActionButton(
                text = if (sc.submitting) "正在上传材料并提交…" else "提交综合测评申报",
                enabled = !sc.submitting,
                onClick = {
                    val startDate = runCatching { LocalDate.parse(startDateStr) }.getOrNull()
                    val endDate = runCatching { LocalDate.parse(endDateStr) }.getOrNull()
                    val previewAtts = draftAttachments.mapIndexed { idx, d ->
                        d.uploaded ?: EvaluateAttachment(0L, "pending://$idx", d.displayName, d.sizeBytes, d.type)
                    }
                    val err = EvaluateApplyPayload.validateDraft(
                        optionId = selectedOptionId,
                        startDate = startDate,
                        endDate = endDate,
                        report = reportText,
                        attachments = previewAtts,
                    )
                    if (err != null) {
                        statusOk = false
                        statusMessage = err
                    } else {
                        statusMessage = null
                        showConfirmSubmit = true
                    }
                },
            )

            InfoNote("提示：点击提交后将先弹出二次确认，确认无误后再上传证明材料并提交至学校第二课堂审核。")
        }
    }

    if (showConfirmSubmit && detail != null) {
        AlertDialog(
            onDismissRequest = { if (!sc.submitting) showConfirmSubmit = false },
            title = { Text("确认提交综合测评申报") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("项目：${detail.name}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                    selectedOption?.let { opt ->
                        Text("奖项：${opt.name}（${formatScoreNum(opt.hours)} ${opt.des}）", style = MaterialTheme.typography.bodySmall)
                    }
                    Text("时间：$startDateStr 至 $endDateStr", style = MaterialTheme.typography.bodySmall)
                    Text("材料：${draftAttachments.size} 个文件", style = MaterialTheme.typography.bodySmall)
                    Text(
                        "报告：${reportText.trim().take(80)}${if (reportText.trim().length > 80) "…" else ""}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !sc.submitting,
                    onClick = {
                        showConfirmSubmit = false
                        val startDate = runCatching { LocalDate.parse(startDateStr) }.getOrNull()
                        val endDate = runCatching { LocalDate.parse(endDateStr) }.getOrNull()
                        viewModel.submitSecondClassroomEvaluateApply(
                            projectId = projectId,
                            optionId = selectedOptionId,
                            startDate = startDate,
                            endDate = endDate,
                            report = reportText,
                            joinNumber = joinNumber,
                            relateActivityId = relateActivityId,
                            relateActivityName = relateActivityName,
                            draftAttachments = draftAttachments.toList(),
                        ) { err, newId ->
                            if (err != null) {
                                statusOk = false
                                statusMessage = err
                            } else {
                                viewModel.closeDetail()
                                if (newId != null && newId > 0L) {
                                    viewModel.openDetail(DetailRoute.SecondClassroomEvaluateApplyDetail(newId))
                                }
                            }
                        }
                    },
                ) { Text("确认提交") }
            },
            dismissButton = {
                TextButton(enabled = !sc.submitting, onClick = { showConfirmSubmit = false }) { Text("再检查一下") }
            },
        )
    }
}

@Composable
internal fun RequiredFieldLabel(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
) {
    val errorColor = MaterialTheme.colorScheme.error
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(color = errorColor, fontWeight = FontWeight.Bold)) {
                append("* ")
            }
            append(text)
        },
        modifier = modifier,
        style = style,
        color = color,
        fontWeight = fontWeight,
    )
}

private fun formatScoreNum(value: Double): String = formatSecondClassroomScore(value)
