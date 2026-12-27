package com.slu.campus.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slu.campus.data.Accent
import com.slu.campus.data.MainTab
import com.slu.campus.domain.formatYuan
import com.slu.campus.domain.greetingForHour
import com.slu.campus.domain.TomorrowPreview
import com.slu.campus.domain.buildTomorrowPreview
import com.slu.campus.online.LifeCategory
import com.slu.campus.online.XqeCourse
import com.slu.campus.online.XqeTerm
import com.slu.campus.online.formatCacheTimestamp
import com.slu.campus.online.weekdayLabel
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.DetailRoute
import com.slu.campus.ui.ExpressJumpResult
import com.slu.campus.ui.ExpressPickupJump
import com.slu.campus.ui.ExpressPickupTarget
import com.slu.campus.ui.QzxyUiState
import com.slu.campus.ui.XqeUiState
import com.slu.campus.ui.components.AccentIconBox
import com.slu.campus.ui.components.BillRow
import com.slu.campus.ui.components.CampusCard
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
    val now = remember { LocalTime.now() }
    val displayName = qzxy.accountName
        ?: qzxy.session?.name?.takeIf { it.isNotBlank() }
        ?: xqe.session?.name?.takeIf { it.isNotBlank() }
        ?: "同学"
    val neitherBound = !qzxy.isLoggedIn && !xqe.isBound

    val currentTerm: XqeTerm? = xqe.terms.firstOrNull { it.isCurrent } ?: xqe.selectedTerm
    val timetableLoading = "timetable" in xqe.loading
    val currentWeekLoaded = xqe.isBound && !timetableLoading && xqe.week != null &&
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
    val needsNextWeekPrefetch = currentWeekLoaded &&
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

    PullToRefreshBox(
        isRefreshing = state.isHomeRefreshing,
        onRefresh = viewModel::refreshHome,
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("homeScroll"),
            contentPadding = PaddingValues(bottom = 28.dp),
        ) {
            item {
                val schoolHint = xqe.session?.schoolName?.takeIf { it.isNotBlank() }
                    ?: state.secondClassroom.session?.schoolName?.takeIf { it.isNotBlank() }
                    ?: state.ykt.session?.schoolName?.takeIf { it.isNotBlank() }
                    ?: qzxy.schoolName?.takeIf { it.isNotBlank() }
                val classHint = state.secondClassroom.session?.className?.takeIf { it.isNotBlank() }
                    ?: xqe.session?.className?.takeIf { it.isNotBlank() }
                HomeHeader(
                    displayName = displayName,
                    today = today,
                    nowHour = now.hour,
                    schoolHint = schoolHint,
                    classHint = classHint,
                    showScan = qzxy.isLoggedIn,
                    onScan = scanQr,
                    onOpenProfile = { viewModel.selectTab(MainTab.PROFILE) },
                )
            }
            item {
                if (neitherBound) {
                    OnboardingHero(
                        onBindQzxy = { viewModel.openDetail(DetailRoute.BindQzxy) },
                        onBindXqe = { viewModel.openDetail(DetailRoute.BindXiqueer) },
                    )
                } else {
                    TodayHero(
                        today = today,
                        todayWeekday = todayWeekday,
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
                LibraryHomeCard(
                    library = state.library,
                    onOpen = { viewModel.openDetail(DetailRoute.Library) },
                    onSearch = { viewModel.openDetail(DetailRoute.LibrarySearch) },
                    onLogin = { viewModel.openDetail(DetailRoute.LibraryLogin) },
                    onRetry = { viewModel.loadLibraryLoans(force = true, announce = true) },
                    modifier = Modifier.padding(horizontal = PagePadding).padding(top = 12.dp),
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
                    onOpenAcademic = {
                        if (state.xqe.isBound) viewModel.openDetail(DetailRoute.XqeAcademic())
                        else viewModel.openDetail(DetailRoute.BindXiqueer)
                    },
                    modifier = Modifier.padding(horizontal = PagePadding).padding(top = 12.dp),
                )
            }
            item {
                ExpressPickupQuickRow(viewModel)
            }
            item {
                SectionHeader(
                    title = "校园生活",
                    modifier = Modifier.padding(horizontal = PagePadding).padding(top = 22.dp, bottom = 10.dp),
                    supporting = if (!qzxy.isLoggedIn) "登录趣智校园后同步余额、账单与设备" else null,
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
                                        otherDevices = qzxy.devicesFor(category).filter { it != device }.map { other ->
                                            qzxy.deviceLabel(other) to lifeDeviceActivityLabel(qzxy, other).orEmpty()
                                        },
                                        onClick = {
                                            when {
                                                !qzxy.isLoggedIn -> viewModel.openDetail(DetailRoute.BindQzxy)
                                                device == null -> viewModel.openDetail(DetailRoute.AddDevice)
                                                category == LifeCategory.WASHER -> viewModel.openDetail(DetailRoute.Washer)
                                                category == LifeCategory.HAIR_DRYER -> viewModel.openDetail(DetailRoute.HairDryer)
                                                else -> viewModel.openDetail(DetailRoute.LifeDevice(category))
                                            }
                                        },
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
    nowHour: Int,
    schoolHint: String?,
    classHint: String?,
    showScan: Boolean,
    onScan: () -> Unit,
    onOpenProfile: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val appearance = LocalAppearanceConfig.current
    val hasPhoto = appearance.globalBgImagePath != null
    val scanInteraction = remember { MutableInteractionSource() }
    val avatarInteraction = remember { MutableInteractionSource() }
    val subtitle = listOfNotNull(
        "${today.monthValue}月${today.dayOfMonth}日 ${weekdayLabel(today.dayOfWeek.value)}",
        schoolHint?.takeIf { it.isNotBlank() },
        classHint?.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PagePadding)
            .padding(top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${greetingForHour(nowHour)}，$displayName",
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
            Surface(
                onClick = onScan,
                modifier = Modifier.size(40.dp).pressScale(scanInteraction, pressedScale = 0.94f),
                shape = CircleShape,
                color = if (hasPhoto) colors.surface.copy(alpha = 0.78f) else colors.surface,
                border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = if (hasPhoto) 0.58f else 0.78f)),
                interactionSource = scanInteraction,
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
            text = "SLU 校园通 · 在线版",
            style = MaterialTheme.typography.labelMedium,
            color = white.copy(alpha = 0.84f),
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "一个 App，搞定校园日常",
            style = MaterialTheme.typography.headlineSmall.copy(fontSize = 23.sp, lineHeight = 30.sp),
            color = white,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "趣智校园管理洗澡、喝水、洗衣与吹风；喜鹊儿同步真实课表。绑定后数据直接来自官方服务。",
            style = MaterialTheme.typography.bodySmall,
            color = white.copy(alpha = 0.86f),
            lineHeight = 18.sp,
        )
        Spacer(modifier = Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
                maxLines = 1,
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
    today: LocalDate,
    todayWeekday: Int,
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
    val eyebrow = "${today.monthValue}月${today.dayOfMonth}日 · ${weekdayLabel(todayWeekday)}"
    val title: String
    val subtitle: String
    val actionLabel: String
    val action: () -> Unit
    when {
        xqe.isBound && currentWeekLoaded && todayCourses != null -> {
            if (todayCourses.isEmpty()) {
                title = "今天没有课程安排"
                subtitle = "第${xqe.currentWeek}周 · 可以切换到课表查看本周其他安排"
            } else {
                val (tag, featured) = pickFeaturedTodayCourse(todayCourses, now)
                if (featured == null) {
                    title = "今日 ${todayCourses.size} 节课已结束"
                    subtitle = "第${xqe.currentWeek}周 · 可以在课表中提前查看明日安排"
                } else {
                    title = if (tag == "正在上课") "正在上课 · ${featured.name}" else "今天有 ${todayCourses.size} 节课"
                    val prefix = if (tag == "下一节") "下一节 " else ""
                    subtitle = "$prefix${featured.startTime.ifBlank { "时间以学校作息为准" }} · ${featured.name} · ${featured.room.ifBlank { "地点待定" }}"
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

    val actionInteraction = remember { MutableInteractionSource() }
    HeroCardContainer(
        gradient = heroBlueGradient(),
        modifier = Modifier.padding(horizontal = PagePadding).padding(top = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = eyebrow,
                    style = MaterialTheme.typography.labelMedium,
                    color = white.copy(alpha = 0.84f),
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall.copy(fontSize = 22.sp, lineHeight = 28.sp),
                    color = white,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = white.copy(alpha = 0.86f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = white.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, white.copy(alpha = 0.24f)),
            ) {
                Column(
                    modifier = Modifier.width(62.dp).padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "${today.monthValue}月",
                        style = MaterialTheme.typography.labelSmall,
                        color = white.copy(alpha = 0.84f),
                    )
                    Text(
                        text = today.dayOfMonth.toString(),
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontSize = 28.sp,
                            lineHeight = 34.sp,
                            fontFeatureSettings = "tnum",
                        ),
                        color = white,
                    )
                    Text(
                        text = weekdayLabel(todayWeekday),
                        style = MaterialTheme.typography.labelSmall,
                        color = white.copy(alpha = 0.88f),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        Surface(
            onClick = action,
            modifier = Modifier.pressScale(actionInteraction, pressedScale = 0.96f),
            shape = RoundedCornerShape(50),
            color = white.copy(alpha = 0.18f),
            border = BorderStroke(1.dp, white.copy(alpha = 0.24f)),
            interactionSource = actionInteraction,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = white,
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = white,
                    modifier = Modifier.size(16.dp),
                )
            }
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
                    shape = RoundedCornerShape(50),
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
                            maxLines = 1,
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
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PagePadding)
            .padding(top = 12.dp),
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
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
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
                    onClick = {
                        when (val result = ExpressPickupJump.jump(context, target)) {
                            is ExpressJumpResult.OpenedApp -> viewModel.notify(result.message)
                            is ExpressJumpResult.Failed ->
                                viewModel.notify("无法打开「${result.title}」：请确认已安装${result.appName}，或稍后重试")
                            else -> {}
                        }
                    },
                    modifier = Modifier.weight(1f).pressScale(interactionSource, pressedScale = 0.96f),
                    shape = RoundedCornerShape(50),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.78f)),
                    interactionSource = interactionSource,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 3.dp, vertical = 8.dp),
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
                        Text(
                            text = target.title,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                            fontWeight = FontWeight.Medium,
                            color = colors.onSurface,
                            maxLines = 1,
                            softWrap = false,
                        )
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
    onOpenAcademic: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val sc = state.secondClassroom
    val xqe = state.xqe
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
                                append("总成绩 ${com.slu.campus.online.formatSecondClassroomTotalScore(totalVal)} $unit")
                                sc.selfRank?.rank?.let { append(" · 第 $it 名") }
                                if (tagsWithReq.isNotEmpty()) append(" · 达标 $metCount/${tagsWithReq.size}")
                            }
                            sc.isLoggedIn -> "查看二课总成绩、维度进度与活动"
                            sc.sessionExpired -> "登录已失效，点击重新登录"
                            else -> "登录后查看二课总成绩、排名与综合测评"
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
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
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                color = colors.outlineVariant.copy(alpha = 0.65f),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenAcademic)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (xqe.isBound) "学业与考务 · 成绩 / 考试 / 培养方案" else "绑定喜鹊儿后查看成绩、考试与培养方案",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
