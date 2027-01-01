package com.slu.campus.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Apartment
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.MeetingRoom
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Grade
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.slu.campus.ui.components.CampusRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slu.campus.data.Accent
import com.slu.campus.data.MainTab
import com.slu.campus.domain.formatYuan
import com.slu.campus.domain.campusGreeting
import com.slu.campus.domain.TomorrowPreview
import com.slu.campus.domain.buildTomorrowPreview
import com.slu.campus.online.LifeCategory
import com.slu.campus.online.XqeCourse
import com.slu.campus.online.XqeTerm
import com.slu.campus.online.formatCacheTimestamp
import com.slu.campus.online.weekdayLabel
import com.slu.campus.ui.AcademicCenterTab
import com.slu.campus.ui.TimetablePanel
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.DetailRoute
import com.slu.campus.ui.serviceRoute
import com.slu.campus.ui.ExpressPickupJump
import com.slu.campus.ui.ExpressPickupTarget
import com.slu.campus.ui.QzxyUiState
import com.slu.campus.ui.XqeUiState
import com.slu.campus.ui.components.HeaderAction
import com.slu.campus.ui.components.HeaderActions
import com.slu.campus.ui.components.LocalFloatingBarInset
import com.slu.campus.ui.components.AccentIconBox
import com.slu.campus.ui.components.BillRow
import com.slu.campus.ui.components.CampusCard
import com.slu.campus.ui.components.liquidGlassSurface
import com.slu.campus.data.GlassStyle
import com.slu.campus.ui.components.HeroCardContainer
import com.slu.campus.ui.components.LibraryHomeCard
import com.slu.campus.ui.components.LoadingRow
import com.slu.campus.ui.components.PagePadding
import com.slu.campus.ui.components.SectionHeader
import com.slu.campus.ui.components.StatusBadge
import com.slu.campus.ui.components.YktSummaryCard
import com.slu.campus.ui.components.pressScale
import com.slu.campus.ui.lifeCategoryAccent
import com.slu.campus.ui.lifeCategoryIcon
import com.slu.campus.ui.theme.LocalAppearanceConfig
import com.slu.campus.ui.theme.accentColors
import com.slu.campus.ui.theme.heroBlueGradient
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val COURSE_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("H:mm")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val colors = MaterialTheme.colorScheme
    val scanQr = rememberQzxyScanAction(viewModel)
    val today = LocalDate.now()
    val todayWeekday = today.dayOfWeek.value
    val qzxy = state.qzxy
    val xqe = state.xqe
    val now = LocalTime.now()
    val neitherBound = !qzxy.isLoggedIn && !xqe.isBound

    val currentTerm: XqeTerm? = xqe.terms.firstOrNull { it.isCurrent } ?: xqe.selectedTerm
    val timetableLoading = "timetable" in xqe.loading
    // A refresh keeps the existing week until its replacement arrives. Changing
    // term/week clears it, so never substitute a different hero during a sync.
    val currentWeekLoaded = xqe.isBound && xqe.week != null &&
        xqe.week.week == xqe.currentWeek && xqe.selectedWeek == xqe.currentWeek &&
        xqe.selectedTerm?.code == currentTerm?.code
    val todayCourses: List<XqeCourse>? = if (currentWeekLoaded) {
        xqe.week.coursesFor(todayWeekday).let(com.slu.campus.domain.SluBellSchedule::sortByEffectiveStartTime)
    } else {
        null
    }
    val tomorrowPreview = buildTomorrowPreview(
        today = today,
        now = now,
        isBound = xqe.isBound,
        currentWeek = xqe.currentWeek,
        maxWeek = xqe.maxWeek,
        currentTermCode = currentTerm?.code,
        currentWeekLoaded = currentWeekLoaded,
        currentWeekData = xqe.week,
        nextWeekCache = xqe.nextWeekCache,
    )
    val needsNextWeekPrefetch = currentWeekLoaded && !timetableLoading &&
        todayWeekday == 7 && xqe.currentWeek < xqe.maxWeek &&
        xqe.nextWeekCache?.week != xqe.currentWeek + 1
    LaunchedEffect(needsNextWeekPrefetch, xqe.session?.userId, xqe.selectedTerm?.code) {
        if (needsNextWeekPrefetch) viewModel.prefetchNextWeekForPreview()
    }
    LaunchedEffect(qzxy.isLoggedIn) {
        if (qzxy.isLoggedIn && qzxy.projects.isNotEmpty() &&
            qzxy.projects.any { it.projectId !in qzxy.projectBillProjectsLoaded } &&
            "project_bills" !in qzxy.loading
        ) {
            viewModel.loadAllProjectBills()
        }
    }
    LaunchedEffect(state.library.hasSavedSession, state.library.sessionChecked) {
        val library = state.library
        if (library.hasSavedSession && !library.sessionChecked && !library.loansLoading) {
            viewModel.loadLibraryLoans(force = true, announce = false)
        }
    }
    LaunchedEffect(state.library.sessionValid, state.library.loansLoaded, state.library.historyLoaded) {
        val library = state.library
        // Keep borrow history synced on the home dashboard too so monthly m/n progress includes
        // returned books from this month instead of showing only active unreturned loans.
        if (library.sessionValid && !library.historyLoaded && !library.historyLoading) {
            viewModel.loadLibraryHistory(force = false, announce = false)
        }
    }

    CampusRefreshBox(
        isRefreshing = state.isHomeRefreshing,
        onRefresh = viewModel::refreshHome,
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("homeScroll"),
            contentPadding = PaddingValues(bottom = 28.dp + LocalFloatingBarInset.current),
        ) {
            item {
                HomeHeader(
                    displayName = state.displayName,
                    today = today,
                    greeting = campusGreeting(today, now.hour, !todayCourses.isNullOrEmpty(), state.appearance),
                    schoolHint = state.schoolName,
                    classHint = state.className,
                    showScan = qzxy.isLoggedIn,
                    onScan = scanQr,
                    onOpenProfile = { viewModel.selectTab(MainTab.PROFILE) },
                )
            }
            item {
                CampusCard(
                    onClick = { viewModel.openDetail(DetailRoute.FeatureSearch) },
                    glassControl = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = PagePadding).padding(top = 6.dp),
                ) {
                    Row(
                        modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.primary, modifier = Modifier.size(21.dp))
                        Text("搜索校园功能", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    }
                }
            }
            item {
                if (neitherBound) {
                    OnboardingHero(
                        onBindQzxy = { viewModel.openDetail(DetailRoute.BindQzxy) },
                        onBindXqe = { viewModel.openDetail(DetailRoute.BindXiqueer) },
                    )
                } else {
                    TodayHero(
                        now = now,
                        xqe = xqe,
                        qzxy = qzxy,
                        currentWeekLoaded = currentWeekLoaded,
                        todayCourses = todayCourses,
                        onOpenTimetable = { viewModel.selectTab(MainTab.TIMETABLE) },
                        tomorrowPreview = tomorrowPreview,
                        onOpenTomorrow = tomorrowPreview?.let { preview ->
                            { viewModel.openTimetableDay(preview.targetWeek, preview.weekday) }
                        },
                        onOpenLife = { viewModel.selectTab(MainTab.LIFE) },
                    )
                }
            }
            item {
                HomeShortcuts(
                    onAcademic = { tab ->
                        viewModel.openDetail(
                            if (xqe.isBound) DetailRoute.XqeAcademic(tab.ordinal) else DetailRoute.BindXiqueer,
                        )
                    },
                    onCampus = {
                        viewModel.openDetail(if (state.dorm.isBound && !state.dorm.sessionExpired) {
                            DetailRoute.DormLeave
                        } else DetailRoute.DormLogin)
                    },
                    onTimetable = { panel ->
                        viewModel.selectTab(MainTab.TIMETABLE)
                        viewModel.selectTimetablePanel(panel)
                    },
                    onAll = { viewModel.openDetail(DetailRoute.FeatureSearch) },
                )
            }
            item {
                LibraryHomeCard(
                    library = state.library,
                    onOpen = { viewModel.openDetail(DetailRoute.Library) },
                    onSearch = { viewModel.openDetail(DetailRoute.LibrarySearch) },
                    onLogin = { viewModel.openDetail(DetailRoute.LibraryLogin) },
                    onRetry = { viewModel.loadLibraryLoans(force = true, announce = true) },
                    modifier = Modifier.padding(horizontal = PagePadding).padding(top = 6.dp),
                )
            }
            item {
                SecondClassroomHomeCard(
                    state = state,
                    onOpenSecondClassroom = {
                        if (state.secondClassroom.isLoggedIn) viewModel.openDetail(DetailRoute.SecondClassroom)
                        else viewModel.openDetail(DetailRoute.SecondClassroomLogin)
                    },
                    onOpenEvaluate = {
                        if (state.secondClassroom.isLoggedIn) viewModel.openDetail(DetailRoute.SecondClassroomEvaluate)
                        else viewModel.openDetail(DetailRoute.SecondClassroomLogin)
                    },
                    modifier = Modifier.padding(horizontal = PagePadding).padding(top = 6.dp),
                )
            }
            item {
                ExpressPickupQuickRow(viewModel)
            }
            item {
                SectionHeader(
                    title = "校园生活",
                    modifier = Modifier.padding(horizontal = PagePadding).padding(top = 8.dp, bottom = 6.dp),
                    supporting = if (!qzxy.isLoggedIn) "登录趣智校园后管理设备和余额" else null,
                    actionLabel = if (qzxy.isLoggedIn) "全部服务" else null,
                    onAction = if (qzxy.isLoggedIn) ({ viewModel.selectTab(MainTab.LIFE) }) else null,
                )
            }
            item {
                BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = PagePadding)) {
                    val badgeWidth = 56.dp * LocalDensity.current.fontScale
                    val columns = if (maxWidth >= (96.dp + badgeWidth) * 2 + 10.dp) 2 else 1
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        LifeCategory.entries.chunked(columns).forEach { rowCategories ->
                            Row(
                                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                rowCategories.forEach { category ->
                                    val device = qzxy.selectedDevice(category)
                                    val badge = device?.let { lifeBadge(qzxy, category) }
                                    val subtitle = when {
                                        !qzxy.isLoggedIn -> "去登录"
                                        device == null -> "点击绑定"
                                        else -> qzxy.deviceLabel(device)
                                    }
                                    QuickLifeCard(
                                        category = category,
                                        subtitle = subtitle,
                                        badge = badge,
                                        dryerDeadline = qzxy.dryerDeadline(category),
                                        otherDevices = qzxy.devicesFor(category).filter { it != device }.map { other ->
                                            qzxy.deviceLabel(other) to lifeDeviceActivityLabel(qzxy, other).orEmpty()
                                        },
                                        onClick = { viewModel.openDetail(qzxy.serviceRoute(category)) },
                                        modifier = Modifier.weight(1f).fillMaxHeight(),
                                    )
                                }
                                if (rowCategories.size < columns) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
            item {
                if (qzxy.isLoggedIn) {
                    CampusCard(
                        onClick = { viewModel.selectTab(MainTab.LIFE) },
                        modifier = Modifier.padding(horizontal = PagePadding).padding(top = 12.dp),
                        contentPadding = PaddingValues(14.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AccentIconBox(
                                icon = Icons.Rounded.AccountBalanceWallet,
                                accent = Accent.GREEN,
                                size = 40.dp,
                                iconSize = 20.dp,
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                val balanceProjects = orderProjectsForBalance(qzxy.projects)
                                val walletCacheStamp = if (qzxy.walletFromCache) {
                                    formatCacheTimestamp(qzxy.walletUpdatedAtMs)
                                } else {
                                    ""
                                }
                                Text(
                                    text = if (qzxy.walletFromCache) {
                                        "项目钱包余额 · 离线缓存${if (walletCacheStamp.isNotBlank()) " $walletCacheStamp" else ""}"
                                    } else {
                                        "项目钱包余额"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                if (balanceProjects.size >= 2) {
                                    Row(verticalAlignment = Alignment.Bottom) {
                                        balanceProjects.take(2).forEachIndexed { index, project ->
                                            if (index > 0) Spacer(modifier = Modifier.width(16.dp))
                                            val summary = qzxy.projectWallets[project.projectId]
                                            val active = project.projectId == qzxy.session?.projectId
                                            val wallet = summary?.wallet ?: if (active) qzxy.wallet else null
                                            Column {
                                                Text(
                                                    text = balanceProjectLabel(project),
                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                    color = colors.onSurfaceVariant,
                                                    maxLines = 1,
                                                )
                                                Text(
                                                    text = wallet?.let { formatYuan(it.balance) }
                                                        ?: if ("sync" in qzxy.loading || "project_wallets" in qzxy.loading) "…" else "—",
                                                    style = MaterialTheme.typography.titleMedium.copy(
                                                        fontSize = 16.sp,
                                                        fontFeatureSettings = "tnum",
                                                    ),
                                                    color = colors.onSurface,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    val onlyProject = balanceProjects.firstOrNull()
                                    val wallet = onlyProject?.let {
                                        qzxy.projectWallets[it.projectId]?.wallet
                                            ?: if (it.projectId == qzxy.session?.projectId) qzxy.wallet else null
                                    } ?: qzxy.wallet
                                    Text(
                                        text = wallet?.let { formatYuan(it.balance) }
                                            ?: if ("sync" in qzxy.loading || "project_wallets" in qzxy.loading) "同步中…" else "点击查看",
                                        style = MaterialTheme.typography.titleLarge.copy(
                                            fontSize = 20.sp,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = colors.onSurface,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = colors.onSurfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                } else {
                    CampusCard(
                        onClick = { viewModel.openDetail(DetailRoute.BindQzxy) },
                        modifier = Modifier.padding(horizontal = PagePadding).padding(top = 12.dp),
                        contentPadding = PaddingValues(14.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AccentIconBox(
                                icon = lifeCategoryIcon(LifeCategory.SHOWER),
                                accent = Accent.BLUE,
                                size = 40.dp,
                                iconSize = 20.dp,
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "登录趣智校园",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colors.onSurface,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "同步余额、账单并绑定洗澡 / 喝水 / 洗衣 / 吹风设备",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = colors.onSurfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
            item {
                YktSummaryCard(
                    ykt = state.ykt,
                    onClick = { viewModel.openDetail(DetailRoute.Ykt) },
                    modifier = Modifier.padding(horizontal = PagePadding).padding(top = 10.dp),
                )
            }
            item {
                val ttCacheStamp = if (xqe.timetableFromCache && xqe.week != null) {
                    formatCacheTimestamp(xqe.timetableUpdatedAtMs)
                } else {
                    ""
                }
                val ttSupporting = xqe.session?.let {
                    val base = "${it.schoolName.ifBlank { "喜鹊儿" }} · ${it.name.ifBlank { it.account }}"
                    if (xqe.timetableFromCache && xqe.week != null) {
                        "$base · 离线缓存${if (ttCacheStamp.isNotBlank()) " $ttCacheStamp" else ""}"
                    } else {
                        base
                    }
                }
                SectionHeader(
                    title = "今日课表",
                    modifier = Modifier.padding(horizontal = PagePadding).padding(top = 22.dp, bottom = 10.dp),
                    supporting = ttSupporting,
                    actionLabel = if (xqe.isBound) "完整课表" else null,
                    onAction = if (xqe.isBound) ({ viewModel.selectTab(MainTab.TIMETABLE) }) else null,
                )
            }
            item {
                if (!xqe.isBound) {
                    CampusCard(
                        onClick = { viewModel.openDetail(DetailRoute.BindXiqueer) },
                        modifier = Modifier.padding(horizontal = PagePadding),
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AccentIconBox(
                                icon = Icons.Rounded.CalendarMonth,
                                accent = Accent.INDIGO,
                                size = 44.dp,
                                iconSize = 22.dp,
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "绑定喜鹊儿，同步真实课表",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colors.onSurface,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "按周同步、自动识别当前周，支持多学期切换",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = colors.onSurfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                } else if (timetableLoading && xqe.week == null) {
                    CampusCard(modifier = Modifier.padding(horizontal = PagePadding)) {
                        LoadingRow(text = "正在同步课表…", modifier = Modifier.padding(vertical = 14.dp))
                    }
                } else if (xqe.week == null) {
                    CampusCard(
                        onClick = { viewModel.refreshXqeTimetable(true) },
                        modifier = Modifier.padding(horizontal = PagePadding),
                    ) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            AccentIconBox(Icons.Rounded.CalendarMonth, Accent.INDIGO, size = 44.dp, iconSize = 22.dp)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("课表尚未加载", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "点击重新同步本周课表",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colors.onSurfaceVariant)
                        }
                    }
                } else if (currentWeekLoaded && todayCourses != null) {
                    if (todayCourses.isEmpty()) {
                        CampusCard(modifier = Modifier.padding(horizontal = PagePadding)) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AccentIconBox(
                                    icon = Icons.Rounded.CalendarMonth,
                                    accent = Accent.TEAL,
                                    size = 44.dp,
                                    iconSize = 22.dp,
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "今天没有课程安排",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = colors.onSurface,
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "${today.monthValue}月${today.dayOfMonth}日 ${weekdayLabel(todayWeekday)} · 第${xqe.currentWeek}周",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    } else {
                        CampusCard(modifier = Modifier.padding(horizontal = PagePadding)) {
                            val visible = todayCourses.take(3)
                            visible.forEachIndexed { index, course ->
                                TodayCourseRow(
                                    course = course,
                                    statusTag = courseTimeTag(course, now),
                                    onClick = { viewModel.selectTab(MainTab.TIMETABLE) },
                                )
                                if (index != visible.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                        color = colors.outlineVariant.copy(alpha = 0.65f),
                                    )
                                }
                            }
                            if (todayCourses.size > 3) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    color = colors.outlineVariant.copy(alpha = 0.65f),
                                )
                                Text(
                                    text = "还有 ${todayCourses.size - 3} 节课，点击查看完整课表",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.primary,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { viewModel.selectTab(MainTab.TIMETABLE) }
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                )
                            }
                        }
                    }
                } else {
                    CampusCard(modifier = Modifier.padding(horizontal = PagePadding)) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AccentIconBox(
                                icon = Icons.Rounded.CalendarMonth,
                                accent = Accent.INDIGO,
                                size = 44.dp,
                                iconSize = 22.dp,
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "当前查看：${xqe.selectedTerm?.name ?: "课表"} · 第${xqe.selectedWeek}周",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "与今天不在同一周，可回到本周查看今日课程。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                            TextButton(
                                onClick = {
                                    if (currentTerm != null && xqe.selectedTerm?.code != currentTerm.code) {
                                        viewModel.selectXqeTerm(currentTerm)
                                    } else if (xqe.selectedWeek != xqe.currentWeek) {
                                        viewModel.selectXqeWeek(xqe.currentWeek)
                                    }
                                    viewModel.selectTab(MainTab.TIMETABLE)
                                },
                            ) {
                                Text("回到本周")
                            }
                        }
                    }
                }
            }
            if (tomorrowPreview != null && !tomorrowPreview.isNextWeekNotLoaded && tomorrowPreview.courses.isNotEmpty()) {
                item {
                    TomorrowPreviewGroup(
                        preview = tomorrowPreview,
                        onOpenDay = { viewModel.openTimetableDay(tomorrowPreview.targetWeek, tomorrowPreview.weekday) },
                        modifier = Modifier.padding(horizontal = PagePadding).padding(top = 10.dp),
                    )
                }
            }
            if (qzxy.isLoggedIn && (qzxy.projectBills.isNotEmpty() || qzxy.bills.isNotEmpty())) {
                item {
                    SectionHeader(
                        title = "最近账单",
                        modifier = Modifier.padding(horizontal = PagePadding).padding(top = 22.dp, bottom = 10.dp),
                        supporting = if (qzxy.projectBills.isNotEmpty()) {
                            "近三个月 · 共 ${qzxy.projectBills.size} 笔 · 全部项目"
                        } else {
                            "近三个月 · 共 ${qzxy.bills.size} 笔"
                        },
                        actionLabel = "全部账单",
                        onAction = { viewModel.openDetail(DetailRoute.Bills) },
                    )
                }
                item {
                    CampusCard(modifier = Modifier.padding(horizontal = PagePadding)) {
                        if (qzxy.projectBills.isNotEmpty()) {
                            val recent = qzxy.projectBills.take(3)
                            recent.forEachIndexed { index, entry ->
                                BillRow(
                                    bill = entry.bill,
                                    projectName = entry.projectName,
                                    onClick = {
                                        viewModel.openDetail(DetailRoute.BillDetail(entry.bill, entry.projectName))
                                    },
                                )
                                if (index != recent.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 14.dp),
                                        color = colors.outlineVariant.copy(alpha = 0.65f),
                                    )
                                }
                            }
                        } else {
                            val recent = qzxy.bills.take(3)
                            recent.forEachIndexed { index, bill ->
                                BillRow(
                                    bill = bill,
                                    projectName = qzxy.currentProjectName,
                                    onClick = {
                                        viewModel.openDetail(DetailRoute.BillDetail(bill, qzxy.currentProjectName))
                                    },
                                )
                                if (index != recent.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 14.dp),
                                        color = colors.outlineVariant.copy(alpha = 0.65f),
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

@Composable
private fun HomeHeader(
    displayName: String,
    today: LocalDate,
    greeting: String,
    schoolHint: String?,
    classHint: String?,
    showScan: Boolean,
    onScan: () -> Unit,
    onOpenProfile: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val appearance = LocalAppearanceConfig.current
    val hasPhoto = appearance.globalBgImagePath != null
    val avatarInteraction = remember { MutableInteractionSource() }
    val subtitle = listOfNotNull(
        "${today.monthValue}月${today.dayOfMonth}日 ${weekdayLabel(today.dayOfWeek.value)}",
        schoolHint,
    ).joinToString(" · ") + classHint?.let { "\n$it" }.orEmpty()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PagePadding)
            .padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "$greeting，$displayName",
                style = MaterialTheme.typography.headlineMedium,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (showScan) {
            HeaderActions {
                HeaderAction(
                    onClick = onScan,
                    color = if (hasPhoto) colors.surface.copy(alpha = 0.78f) else colors.surface,
                    borderColor = colors.outlineVariant.copy(alpha = if (hasPhoto) 0.58f else 0.78f),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.QrCodeScanner,
                            contentDescription = "扫码绑定设备",
                            tint = colors.onSurface,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
        } else {
            Spacer(modifier = Modifier.width(10.dp))
        }
        Surface(
            onClick = onOpenProfile,
            modifier = Modifier.size(42.dp).pressScale(avatarInteraction, pressedScale = 0.94f),
            shape = CircleShape,
            color = colors.primaryContainer,
            border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.22f)),
            interactionSource = avatarInteraction,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = displayName.take(1),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onPrimaryContainer,
                )
            }
        }
    }
}

@Composable
private fun OnboardingHero(
    onBindQzxy: () -> Unit,
    onBindXqe: () -> Unit,
) {
    val white = Color.White
    HeroCardContainer(
        gradient = heroBlueGradient(),
        modifier = Modifier.padding(horizontal = PagePadding).padding(top = 14.dp),
    ) {
        Text(
            text = "绑定校园服务",
            style = MaterialTheme.typography.headlineSmall,
            color = white,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "趣智校园管理生活设备\n喜鹊儿同步课表、考试与成绩",
            style = MaterialTheme.typography.bodySmall,
            color = white.copy(alpha = 0.86f),
            lineHeight = 18.sp,
        )
        Spacer(modifier = Modifier.height(16.dp))
        val label = MaterialTheme.typography.labelMedium
        AdaptiveActionRow(2, with(LocalDensity.current) { label.fontSize.toDp() } * 6 + 22.dp, 10.dp) {
            HeroActionButton(
                text = "绑定趣智校园",
                onClick = onBindQzxy,
                modifier = Modifier.weight(1f),
            )
            HeroActionButton(
                text = "绑定喜鹊儿",
                onClick = onBindXqe,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AdaptiveActionRow(
    count: Int,
    itemWidth: Dp,
    gap: Dp,
    content: @Composable RowScope.() -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
            maxItemsInEachRow = if (itemWidth * count + gap * (count - 1) <= maxWidth) count else 1,
        ) {
            content()
        }
    }
}

@Composable
private fun HeroActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        modifier = modifier.pressScale(interactionSource, pressedScale = 0.96f),
        shape = RoundedCornerShape(50),
        color = Color.White.copy(alpha = 0.18f),
        contentColor = Color.White,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
        interactionSource = interactionSource,
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 10.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
            )
        }
    }
}

private enum class CourseSlotState { ONGOING, UPCOMING, ENDED }

private fun parseClockTime(raw: String): LocalTime? =
    raw.trim().takeIf { it.isNotBlank() }?.let { runCatching { LocalTime.parse(it, COURSE_TIME_FORMATTER) }.getOrNull() }

private fun courseSlotState(course: XqeCourse, now: LocalTime): CourseSlotState? {
    val start = parseClockTime(course.startTime) ?: return null
    val end = parseClockTime(course.endTime)
    return when {
        end != null && !now.isBefore(start) && now.isBefore(end) -> CourseSlotState.ONGOING
        now.isBefore(start) -> CourseSlotState.UPCOMING
        end != null && !now.isBefore(end) -> CourseSlotState.ENDED
        else -> null
    }
}

private fun courseTimeTag(course: XqeCourse, now: LocalTime): String? = when (courseSlotState(course, now)) {
    CourseSlotState.ONGOING -> "进行中"
    CourseSlotState.ENDED -> "已结束"
    else -> null
}

private fun pickFeaturedTodayCourse(courses: List<XqeCourse>, now: LocalTime): Pair<String, XqeCourse?> {
    if (courses.isEmpty()) return "" to null
    val ordered = com.slu.campus.domain.SluBellSchedule.sortByEffectiveStartTime(courses)
    val ongoing = ordered.firstOrNull { courseSlotState(it, now) == CourseSlotState.ONGOING }
    if (ongoing != null) return "正在上课" to ongoing
    val upcoming = ordered.firstOrNull { courseSlotState(it, now) == CourseSlotState.UPCOMING }
    if (upcoming != null) return "下一节" to upcoming
    val allEnded = ordered.all { courseSlotState(it, now) == CourseSlotState.ENDED }
    if (allEnded) return "已全部结束" to null
    return "" to ordered.first()
}

@Composable
private fun TodayHero(
    now: LocalTime,
    xqe: XqeUiState,
    qzxy: QzxyUiState,
    currentWeekLoaded: Boolean,
    todayCourses: List<XqeCourse>?,
    onOpenTimetable: () -> Unit,
    tomorrowPreview: TomorrowPreview?,
    onOpenTomorrow: (() -> Unit)?,
    onOpenLife: () -> Unit,
) {
    val white = Color.White
    val title: String
    val subtitle: String
    var courseStatus: String? = null
    val actionLabel: String
    val action: () -> Unit
    when {
        xqe.isBound && currentWeekLoaded && todayCourses != null -> {
            if (todayCourses.isEmpty()) {
                title = "今天没有课程安排"
                subtitle = "第${xqe.currentWeek}周 · 查看本周课表"
            } else {
                val (tag, featured) = pickFeaturedTodayCourse(todayCourses, now)
                if (featured == null) {
                    title = "今日 ${todayCourses.size} 节课已结束"
                    subtitle = "第${xqe.currentWeek}周 · 查看完整课表"
                } else {
                    courseStatus = listOfNotNull(tag.takeIf { it.isNotBlank() }, "今日 ${todayCourses.size} 节课")
                        .joinToString(" · ")
                    title = featured.name
                    val time = featured.startTime.ifBlank { "时间待定" }
                    val place = featured.room.ifBlank { "地点待定" }
                    subtitle = "$time · $place"
                }
            }
            actionLabel = "查看完整课表"
            action = onOpenTimetable
        }
        qzxy.isLoggedIn -> {
            title = "校园生活服务已连接"
            subtitle = (qzxy.schoolName?.takeIf { it.isNotBlank() } ?: "趣智校园") +
                " · 余额 " + (qzxy.wallet?.let { formatYuan(it.balance) } ?: if ("sync" in qzxy.loading) "同步中" else "点击查看")
            actionLabel = "查看生活服务"
            action = onOpenLife
        }
        else -> {
            title = "课表已同步"
            subtitle = "${xqe.selectedTerm?.name ?: "喜鹊儿课表"} · 第${xqe.selectedWeek}周"
            actionLabel = "查看完整课表"
            action = onOpenTimetable
        }
    }

    HeroCardContainer(
        gradient = heroBlueGradient(),
        modifier = Modifier.padding(horizontal = PagePadding).padding(top = 6.dp),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClickLabel = actionLabel, onClick = action)
                .heightIn(min = 52.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                courseStatus?.let {
                    Text(it, style = MaterialTheme.typography.labelMedium, color = white.copy(alpha = 0.88f))
                    Spacer(Modifier.height(4.dp))
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = white,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = white.copy(alpha = 0.92f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = white)
        }
        if (xqe.isBound && currentWeekLoaded && todayCourses != null && tomorrowPreview != null && onOpenTomorrow != null) {
            Spacer(modifier = Modifier.height(10.dp))
            val earliest = tomorrowPreview.earliestCourse
            val previewText = when {
                tomorrowPreview.isNextWeekNotLoaded -> "明日课表尚未加载 · 点击查看课表"
                earliest != null -> "明日首节 ${earliest.startTime.ifBlank { "时间待定" }} · ${earliest.name}" +
                    if (earliest.room.isNotBlank()) " · ${earliest.room}" else ""
                else -> null
            }
            if (previewText != null) {
                val previewInteraction = remember { MutableInteractionSource() }
                Surface(
                    onClick = onOpenTomorrow,
                    modifier = Modifier.fillMaxWidth().pressScale(previewInteraction, pressedScale = 0.97f),
                    shape = RoundedCornerShape(16.dp),
                    color = white.copy(alpha = 0.15f),
                    border = BorderStroke(1.dp, white.copy(alpha = 0.24f)),
                    interactionSource = previewInteraction,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CalendarMonth,
                            contentDescription = null,
                            tint = white.copy(alpha = 0.9f),
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = previewText,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFeatureSettings = "tnum",
                                fontWeight = FontWeight.Medium,
                            ),
                            color = white,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = white.copy(alpha = 0.86f),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TomorrowPreviewGroup(
    preview: TomorrowPreview,
    onOpenDay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val earliest = preview.earliestCourse ?: return
    val visible = preview.courses.take(2)
    CampusCard(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenDay)
                .padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AccentIconBox(
                icon = Icons.Rounded.CalendarMonth,
                accent = Accent.ORANGE,
                size = 34.dp,
                iconSize = 17.dp,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "明日早课预告",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurface,
                )
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = "明天共 ${preview.courses.size} 节课 · 首节 ${earliest.startTime.ifBlank { "时间待定" }}",
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 16.dp),
            color = colors.outlineVariant.copy(alpha = 0.65f),
        )
        visible.forEachIndexed { index, course ->
            TodayCourseRow(course = course, statusTag = null, onClick = onOpenDay)
            if (index != visible.lastIndex) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = colors.outlineVariant.copy(alpha = 0.65f),
                )
            }
        }
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 16.dp),
            color = colors.outlineVariant.copy(alpha = 0.65f),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenDay)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (preview.courses.size > 2) "还有 ${preview.courses.size - 2} 节课 · 查看完整课表" else "查看完整课表",
                style = MaterialTheme.typography.labelMedium,
                color = colors.primary,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun QuickLifeCard(
    category: LifeCategory,
    subtitle: String,
    badge: Pair<String, Pair<Color, Color>>?,
    dryerDeadline: Long?,
    otherDevices: List<Pair<String, String>>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val accent = lifeCategoryAccent(category)
    CampusCard(
        onClick = onClick,
        modifier = modifier.heightIn(min = 132.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(13.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                AccentIconBox(
                    icon = lifeCategoryIcon(category),
                    accent = accent,
                    size = 36.dp,
                    iconSize = 20.dp,
                )
                Spacer(modifier = Modifier.weight(1f))
                if (badge != null) {
                    StatusBadge(
                        text = badge.first,
                        containerColor = badge.second.first,
                        contentColor = badge.second.second,
                        showDot = badge.first != "刷新中",
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = category.label,
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 16.sp),
                color = colors.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (dryerDeadline != null) OccupiedHairdryerTime(dryerDeadline, compact = true)
            otherDevices.forEach { (name, status) ->
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = name,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(status, style = MaterialTheme.typography.labelSmall, color = colors.onSurface)
                }
            }
        }
    }
}

@Composable
private fun ExpressPickupQuickRow(viewModel: CampusViewModel) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val glass = LocalAppearanceConfig.current.glassStyle != GlassStyle.SOLID
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PagePadding)
            .padding(top = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.LocalShipping,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = "快递取件",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurfaceVariant,
                maxLines = 1,
            )
        }
        Spacer(modifier = Modifier.height(7.dp))
        val label = MaterialTheme.typography.labelSmall
        // The two canteen names are five glyphs; the longer JD label may wrap to a second line
        // inside its chip, so three chips still sit side by side on a phone-width screen.
        val width = with(LocalDensity.current) { label.fontSize.toDp() } * 5 + 24.dp
        AdaptiveActionRow(ExpressPickupTarget.entries.size, width, 6.dp) {
            ExpressPickupTarget.entries.forEach { target ->
                val interactionSource = remember { MutableInteractionSource() }
                val icon = if (target == ExpressPickupTarget.TAOBAO) {
                    Icons.Rounded.ShoppingCart
                } else {
                    Icons.Rounded.LocalShipping
                }
                val tintAccent = when (target) {
                    ExpressPickupTarget.TAOBAO -> Accent.ORANGE
                    ExpressPickupTarget.PINDUODUO -> Accent.RED
                    ExpressPickupTarget.JD -> Accent.BLUE
                }
                Surface(
                    onClick = { ExpressPickupJump.open(context, target, viewModel::notify) },
                    modifier = Modifier.weight(1f).pressScale(interactionSource, pressedScale = 0.96f)
                        .liquidGlassSurface(shape),
                    shape = shape,
                    color = if (glass) Color.Transparent else colors.surface,
                    border = if (glass) null else BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.78f)),
                    interactionSource = interactionSource,
                ) {
                    Row(
                        modifier = Modifier.heightIn(min = 44.dp).padding(horizontal = 3.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = accentColors(tintAccent).content,
                            modifier = Modifier.size(13.dp),
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        if (target == ExpressPickupTarget.JD) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "京东身份码",
                                    style = label,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.onSurface,
                                    maxLines = 1,
                                )
                                Text(
                                    text = "（新食堂）",
                                    style = label,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.onSurface,
                                    maxLines = 1,
                                )
                            }
                        } else {
                            Text(
                                text = target.title,
                                style = label,
                                fontWeight = FontWeight.Medium,
                                color = colors.onSurface,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TodayCourseRow(
    course: XqeCourse,
    statusTag: String?,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val accent = accentColors(courseAccent(course))
    val ended = statusTag == "已结束"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.width(48.dp)) {
            Text(
                text = course.startTime.ifBlank { "—" },
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                color = if (ended) colors.onSurfaceVariant else colors.onSurface,
            )
            Text(
                text = course.endTime,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = colors.onSurfaceVariant.copy(alpha = if (ended) 0.7f else 1f),
            )
        }
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(40.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (ended) colors.outlineVariant else accent.content),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = course.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp),
                    color = if (ended) colors.onSurfaceVariant else colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (statusTag == "进行中") {
                    Spacer(modifier = Modifier.width(8.dp))
                    StatusBadge(
                        text = "进行中",
                        containerColor = colors.primaryContainer,
                        contentColor = colors.onPrimaryContainer,
                        showDot = true,
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.LocationOn,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(13.dp),
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = course.room.ifBlank { "上课地点待定" },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

fun courseAccent(course: XqeCourse): Accent {
    val palette = listOf(
        Accent.BLUE,
        Accent.ORANGE,
        Accent.TEAL,
        Accent.PURPLE,
        Accent.INDIGO,
        Accent.GREEN,
        Accent.RED,
        Accent.CYAN,
    )
    return palette[(course.name.hashCode() and 0x7fffffff) % palette.size]
}

@Composable
private fun SecondClassroomHomeCard(
    state: CampusUiState,
    onOpenSecondClassroom: () -> Unit,
    onOpenEvaluate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val sc = state.secondClassroom
    val achievement = sc.achievement
    val unit = sc.scoreUnit
    val totalVal = achievement?.totalValue
    val tagsWithReq = achievement?.tags.orEmpty().filter { (it.minHours ?: 0.0) > 0.0 }
    val metCount = tagsWithReq.count { it.userValue >= (it.minHours ?: 0.0) }

    CampusCard(modifier = modifier) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenSecondClassroom)
                    .padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AccentIconBox(
                    icon = Icons.Rounded.School,
                    accent = Accent.ORANGE,
                    size = 40.dp,
                    iconSize = 20.dp,
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "第二课堂",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onSurface,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = when {
                            sc.isLoggedIn && totalVal != null -> buildString {
                                append("${com.slu.campus.online.formatSecondClassroomTotalScore(totalVal)} $unit")
                                sc.selfRank?.rank?.let { append(" · 第${it}名") }
                                if (tagsWithReq.isNotEmpty()) append(" · 达标$metCount/${tagsWithReq.size}")
                            }
                            sc.isLoggedIn -> "查看二课总成绩、维度进度与活动"
                            sc.sessionExpired -> "登录已失效，点击重新登录"
                            else -> "成绩、排名与综合测评"
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = colors.onSurfaceVariant,
                    )
                }
                if (sc.isLoggedIn) {
                    TextButton(
                        onClick = onOpenEvaluate,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text("综测", style = MaterialTheme.typography.labelMedium)
                    }
                } else {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

private data class HomeShortcut(val label: String, val icon: ImageVector, val accent: Accent, val open: () -> Unit)

@Composable
private fun HomeShortcuts(
    onAcademic: (AcademicCenterTab) -> Unit,
    onCampus: () -> Unit,
    onTimetable: (TimetablePanel) -> Unit,
    onAll: () -> Unit,
) {
    val shortcuts = AcademicCenterTab.entries.map { tab ->
        val (icon, accent) = when (tab) {
            AcademicCenterTab.GRADES -> Icons.Rounded.Grade to Accent.INDIGO
            AcademicCenterTab.EXAMS -> Icons.AutoMirrored.Rounded.Assignment to Accent.BLUE
            AcademicCenterTab.EVALUATION -> Icons.AutoMirrored.Rounded.FactCheck to Accent.TEAL
            AcademicCenterTab.TRAINING_PLAN -> Icons.AutoMirrored.Rounded.MenuBook to Accent.ORANGE
        }
        HomeShortcut(tab.label, icon, accent) { onAcademic(tab) }
    } + listOf(
        HomeShortcut("智慧校园", Icons.Rounded.Apartment, Accent.TEAL, onCampus),
        HomeShortcut("空教室", Icons.Rounded.MeetingRoom, Accent.BLUE) { onTimetable(TimetablePanel.ROOMS) },
        HomeShortcut("教师课表", Icons.Rounded.School, Accent.PURPLE) { onTimetable(TimetablePanel.TEACHERS) },
        HomeShortcut("全部功能", Icons.Rounded.Apps, Accent.INDIGO, onAll),
    )
    CampusCard(modifier = Modifier.padding(horizontal = PagePadding).padding(top = 8.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(2.dp)) {
            val style = MaterialTheme.typography.labelMedium
            val columns = if (maxWidth >= (with(LocalDensity.current) { style.fontSize.toDp() } * 4 + 10.dp) * 4) 4 else 2
            Column {
                shortcuts.chunked(columns).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { (label, icon, accent, open) ->
                            Column(
                                modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                                    .clickable(onClick = open).padding(vertical = 2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                AccentIconBox(icon, accent, size = 34.dp, iconSize = 19.dp)
                                Text(label, style = style, color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
            }
        }
    }
}
