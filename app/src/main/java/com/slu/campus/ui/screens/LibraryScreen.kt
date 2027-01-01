package com.slu.campus.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slu.campus.data.Accent
import com.slu.campus.domain.MAX_LIBRARY_MONTHLY_GOAL
import com.slu.campus.domain.MIN_LIBRARY_MONTHLY_GOAL
import com.slu.campus.domain.MonthlyBorrowProgress
import com.slu.campus.domain.calculateMonthlyBorrowProgress
import com.slu.campus.domain.libraryDueStatus
import com.slu.campus.domain.mergeLibraryHistoryWithLoans
import com.slu.campus.online.LibraryHistoryItem
import com.slu.campus.online.LibraryLoan
import com.slu.campus.online.formatCacheTimestamp
import com.slu.campus.online.parseLibraryDate
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.DetailRoute
import com.slu.campus.ui.LibraryUiState
import com.slu.campus.ui.components.CampusCard
import com.slu.campus.ui.components.CampusMotion
import com.slu.campus.ui.components.ChoicePill
import com.slu.campus.ui.components.DetailScaffold
import com.slu.campus.ui.components.EmptyState
import com.slu.campus.ui.components.HeroCardContainer
import com.slu.campus.ui.components.InfoNote
import com.slu.campus.ui.components.LoadingRow
import com.slu.campus.ui.components.PagePadding
import com.slu.campus.ui.components.PrimaryActionButton
import com.slu.campus.ui.components.SecondaryActionButton
import com.slu.campus.ui.components.SectionTabs
import com.slu.campus.ui.components.StatusBadge
import com.slu.campus.ui.theme.accentColors
import com.slu.campus.ui.theme.heroTealBlueGradient
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun LibraryScreen(
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val colors = MaterialTheme.colorScheme
    val library = state.library
    var selectedTab by rememberSaveable { mutableStateOf(0) }
    var renewCandidate by remember { mutableStateOf<LibraryLoan?>(null) }
    var showLogoutDialog by remember { mutableStateOf(false) }
    var showGoalDialog by remember { mutableStateOf(false) }

    val hasHistoryBasis = library.historyLoaded || library.history.isNotEmpty()
    val monthlyProgress = remember(
        library.loans,
        library.history,
        library.monthlyBorrowGoal,
        hasHistoryBasis,
        library.goalIncludeUnreturned,
    ) {
        calculateMonthlyBorrowProgress(
            loans = library.loans,
            history = library.history,
            goal = library.monthlyBorrowGoal,
            includesHistory = hasHistoryBasis,
            includeAllUnreturned = library.goalIncludeUnreturned,
        )
    }

    LaunchedEffect(Unit) {
        val current = viewModel.uiState.value.library
        if (current.hasSavedSession && !current.sessionChecked) {
            viewModel.loadLibraryLoans(force = true, announce = false)
        } else if (current.sessionValid && !current.loansLoaded) {
            viewModel.loadLibraryLoans(force = true, announce = false)
        }
    }
    LaunchedEffect(library.sessionValid, library.loansLoaded) {
        val current = viewModel.uiState.value.library
        // Silently fetch history once logged in so monthly borrow count includes returned books from this month.
        if (current.sessionValid && !current.historyLoaded && !current.historyLoading) {
            viewModel.loadLibraryHistory()
        }
    }
    LaunchedEffect(selectedTab, library.sessionValid) {
        val current = viewModel.uiState.value.library
        if (selectedTab == 1 && current.sessionValid && !current.historyLoaded && !current.historyLoading) {
            viewModel.loadLibraryHistory()
        }
    }

    DetailScaffold(
        title = "图书馆借阅",
        onBack = viewModel::closeDetail,
        actions = {
            IconButton(onClick = { viewModel.openDetail(DetailRoute.LibrarySearch) }) {
                Icon(Icons.Rounded.Search, contentDescription = "馆藏检索")
            }
            if (library.sessionValid) {
                if (library.loansLoading) {
                    Box(modifier = Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                        androidx.compose.material3.CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                } else {
                    IconButton(
                        onClick = {
                            viewModel.loadLibraryLoans(force = true, announce = true)
                            viewModel.loadLibraryHistory(force = true, announce = false)
                        },
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "刷新借阅信息")
                    }
                }
                IconButton(onClick = { showLogoutDialog = true }) {
                    Icon(Icons.Rounded.Logout, contentDescription = "退出图书馆登录")
                }
            }
        },
    ) {
        val checking = library.loansLoading || (library.hasSavedSession && !library.sessionChecked)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = PagePadding)
                .padding(top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (checking) {
                CampusCard {
                    LoadingRow(
                        text = if (library.loansLoaded) "正在刷新借阅信息…" else "正在验证图书馆登录并同步借阅…",
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }
            if (!library.sessionValid && !checking) {
                if (library.loansFromCache && (library.loans.isNotEmpty() || library.history.isNotEmpty())) {
                    val cacheStamp = formatCacheTimestamp(library.loansUpdatedAtMs)
                    CampusCard(contentPadding = PaddingValues(16.dp)) {
                        InfoNote(
                            buildString {
                                append("当前处于离线缓存视图")
                                if (cacheStamp.isNotBlank()) append("（更新于 $cacheStamp）")
                                append("，仅可查看已同步的借阅记录；续借与馆藏检索需联网重新验证。")
                                if (!library.loansError.isNullOrBlank()) append("\n原因：${library.loansError}")
                            },
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PrimaryActionButton(
                                text = "重试同步",
                                onClick = { viewModel.loadLibraryLoans(force = true, announce = true) },
                                leadingIcon = Icons.Rounded.Refresh,
                                modifier = Modifier.weight(1f),
                            )
                            SecondaryActionButton(
                                text = "重新登录",
                                onClick = { viewModel.openDetail(DetailRoute.LibraryLogin) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    LibraryMonthlyGoalCard(
                        progress = monthlyProgress,
                        loadingHistory = false,
                        includeUnreturned = library.goalIncludeUnreturned,
                        onToggleIncludeUnreturned = viewModel::setLibraryGoalIncludeUnreturned,
                        onEditGoal = { showGoalDialog = true },
                    )
                    CurrentLoansSection(
                        library = library.copy(loansError = null),
                        onLogin = { viewModel.openDetail(DetailRoute.LibraryLogin) },
                        onRetry = { viewModel.loadLibraryLoans(force = true, announce = true) },
                        onRenew = { renewCandidate = it },
                    )
                } else {
                    LibraryLoginRequiredCard(
                        expired = library.hasSavedSession && library.sessionChecked,
                        error = library.loansError,
                        onLogin = { viewModel.openDetail(DetailRoute.LibraryLogin) },
                        onRetry = { viewModel.loadLibraryLoans(force = true, announce = true) },
                    )
                    InfoNote("图书馆公共查询系统只对校内网开放，本应用通过学校官方 WebVPN 直接访问。账号与密码使用系统 Keystore 加密保存在本机，仅用于登录和自动续期；登录 Cookie 只保留在应用内存中。")
                }
            } else if (library.sessionValid) {
                LibraryHeroCard(
                    library = library,
                    onSearch = { viewModel.openDetail(DetailRoute.LibrarySearch) },
                )
                LibraryMonthlyGoalCard(
                    progress = monthlyProgress,
                    loadingHistory = library.historyLoading,
                    includeUnreturned = library.goalIncludeUnreturned,
                    onToggleIncludeUnreturned = viewModel::setLibraryGoalIncludeUnreturned,
                    onEditGoal = { showGoalDialog = true },
                )
                if (library.loansLoading && !library.loansLoaded) {
                    CampusCard(contentPadding = PaddingValues(16.dp)) {
                        LoadingRow("正在同步当前借阅…")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoicePill(
                        text = "当前借阅 ${library.loans.size}",
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                    )
                    ChoicePill(
                        text = "借阅历史",
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                    )
                }
                if (selectedTab == 0) {
                    CurrentLoansSection(
                        library = library,
                        onLogin = { viewModel.openDetail(DetailRoute.LibraryLogin) },
                        onRetry = { viewModel.loadLibraryLoans(force = true, announce = true) },
                        onRenew = { renewCandidate = it },
                    )
                } else {
                    HistorySection(
                        library = library,
                        onRetry = { viewModel.loadLibraryHistory(force = true) },
                    )
                }
                InfoNote("到期提醒基于最近一次同步的借阅数据：可在「我的 → 提醒与通知」中开关并调整提前天数（当前提前 ${state.reminders.libraryLeadDays} 天），每天上午 9 点左右在本机检查一次。借阅状态、续借次数与续借结果均以学校图书馆服务器为准。")
            }
        }
    }

    renewCandidate?.let { loan ->
        AlertDialog(
            onDismissRequest = { renewCandidate = null },
            title = { Text("续借图书？") },
            text = {
                Text(
                    "《${loan.title}》\n当前应还日期：${loan.dueDate.ifBlank { "以图书馆为准" }}\n\n续借是否成功、可续借次数与新的应还日期以图书馆服务器结果为准。",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        renewCandidate = null
                        viewModel.renewLibraryLoan(loan)
                    },
                ) { Text("确认续借") }
            },
            dismissButton = {
                TextButton(onClick = { renewCandidate = null }) { Text("取消") }
            },
        )
    }
    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            title = { Text("退出图书馆登录？") },
            text = { Text("将清除本机加密保存的图书馆账号与密码、清理内存登录会话，并取消本机图书到期提醒；不会影响其他服务。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLogoutDialog = false
                        viewModel.logoutLibrary()
                    },
                ) { Text("退出登录", color = colors.error) }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutDialog = false }) { Text("取消") }
            },
        )
    }
    if (showGoalDialog) {
        LibraryMonthlyGoalDialog(
            currentGoal = library.monthlyBorrowGoal,
            includeUnreturned = library.goalIncludeUnreturned,
            onSave = { goal, includeUnreturned ->
                showGoalDialog = false
                if (goal != library.monthlyBorrowGoal) viewModel.setLibraryMonthlyGoal(goal)
                if (includeUnreturned != library.goalIncludeUnreturned) {
                    viewModel.setLibraryGoalIncludeUnreturned(includeUnreturned)
                }
            },
            onDismiss = { showGoalDialog = false },
        )
    }
}

@Composable
private fun LibraryMonthlyGoalCard(
    progress: MonthlyBorrowProgress,
    loadingHistory: Boolean,
    includeUnreturned: Boolean,
    onToggleIncludeUnreturned: (Boolean) -> Unit,
    onEditGoal: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val greenAccent = accentColors(Accent.GREEN)
    val orangeAccent = accentColors(Accent.ORANGE)
    val animatedProgress by animateFloatAsState(
        targetValue = progress.progressFraction,
        animationSpec = tween(CampusMotion.STANDARD_MS, easing = CampusMotion.EaseOut),
        label = "libraryGoalProgress",
    )
    CampusCard(contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.Flag,
                contentDescription = null,
                tint = if (progress.completed) greenAccent.content else colors.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "${progress.month.monthValue}月借阅目标",
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onEditGoal,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text("自定义目标", style = MaterialTheme.typography.labelMedium)
            }
        }
        val waitingFirstHistory = loadingHistory && !progress.includesHistory
        Spacer(modifier = Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (waitingFirstHistory) "正在汇总本月借阅…" else "已借 ${progress.borrowedCount} / ${progress.goal} 本",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFeatureSettings = "tnum",
                    fontWeight = FontWeight.Bold,
                ),
                color = colors.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (!waitingFirstHistory) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (progress.completed) greenAccent.container else orangeAccent.container,
                ) {
                    Text(
                        text = if (progress.completed) "本月已达标" else "还差 ${progress.remainingCount} 本未借",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFeatureSettings = "tnum",
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = if (progress.completed) greenAccent.content else orangeAccent.content,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(50))
                .background(colors.surfaceContainerHighest),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animatedProgress)
                    .height(8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (progress.completed) greenAccent.content else colors.primary),
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "统计含当前已借未还",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurface,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = when {
                        waitingFirstHistory -> "正在汇总本月借阅历史…"
                        includeUnreturned ->
                            "当前口径：本月借阅且已归还 ${progress.returnedThisMonthCount} 本 + 当前未还 ${progress.countedUnreturnedCount} 本 = ${progress.borrowedCount} 本（按借阅月份归属、按图书去重，续借只计 1 次）"
                        else ->
                            "当前口径：仅统计本月借阅且已归还 ${progress.returnedThisMonthCount} 本，上个月借阅本月归还的书不重复计入，当前未还 ${progress.activeUnreturnedCount} 本不计入（按图书去重，续借只计 1 次）"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = includeUnreturned,
                onCheckedChange = onToggleIncludeUnreturned,
            )
        }
    }
}

@Composable
fun LibraryMonthlyGoalDialog(
    currentGoal: Int,
    includeUnreturned: Boolean = true,
    onSave: (goal: Int, includeUnreturned: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var input by remember(currentGoal) { mutableStateOf(currentGoal.toString()) }
    var includeDraft by remember(includeUnreturned) { mutableStateOf(includeUnreturned) }
    val parsed = input.trim().toIntOrNull()
    val valid = parsed != null && parsed in MIN_LIBRARY_MONTHLY_GOAL..MAX_LIBRARY_MONTHLY_GOAL
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("自定义每月借阅目标") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "每月默认 12 本，可设为 $MIN_LIBRARY_MONTHLY_GOAL–$MAX_LIBRARY_MONTHLY_GOAL 本。续借不重复计数。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                val presets = listOf(8, 12, 15, 20)
                SectionTabs(
                    labels = presets.map { "${it}本" },
                    selectedTab = presets.indexOf(parsed),
                    onSelect = { input = presets[it].toString() },
                    optionRole = Role.RadioButton,
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = { raw -> input = raw.filter { it.isDigit() }.take(2) },
                    singleLine = true,
                    label = { Text("每月目标（本）") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = input.isNotBlank() && !valid,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "计入在借图书",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = colors.onSurface,
                        )
                        Text(
                            text = if (includeDraft) {
                                "本月借出且已还的书，加上全部在借图书"
                            } else {
                                "仅统计本月借出且已归还的书"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = includeDraft,
                        onCheckedChange = { includeDraft = it },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = { parsed?.let { onSave(it, includeDraft) } },
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
fun LibraryLoginRequiredCard(
    expired: Boolean,
    error: String?,
    onLogin: () -> Unit,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    CampusCard(modifier = modifier) {
        EmptyState(
            icon = Icons.Rounded.MenuBook,
            title = when {
                !error.isNullOrBlank() -> "借阅信息加载失败"
                expired -> "图书馆登录已失效"
                else -> "连接学校图书馆"
            },
            description = when {
                !error.isNullOrBlank() -> error
                expired -> "请重新登录 WebVPN 与「我的图书馆」，登录成功后自动同步借阅。"
                else -> "通过学校 WebVPN 登录后，可查看当前借阅、自动到期提醒、在线续借与馆藏检索。"
            },
        )
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PrimaryActionButton(
                text = if (expired) "重新登录图书馆" else "登录图书馆",
                onClick = onLogin,
                leadingIcon = Icons.Rounded.MenuBook,
            )
            if (onRetry != null && !error.isNullOrBlank()) {
                SecondaryActionButton(
                    text = "重试同步",
                    onClick = onRetry,
                    leadingIcon = Icons.Rounded.Refresh,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Text(
                text = "应用内登录需要：学号、WebVPN 密码，以及图书馆密码（默认为学号）。登录和同步均在应用内完成。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            Text(
                text = "首次登录时学校会要求修改 WebVPN 默认密码：应用会自动识别并切换为「原密码 / 新密码 / 确认密码」页面，在应用内改完即可自动登录，无需跳转网页。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.error,
            )
        }
    }
}

@Composable
private fun LibraryHeroCard(
    library: LibraryUiState,
    onSearch: () -> Unit,
) {
    val white = Color.White
    val today = LocalDate.now()
    val overdue = library.loans.count { (libraryDueStatus(it, today)?.overdue == true) }
    val nearest = library.loans.minByOrNull { it.dueLocalDate ?: LocalDate.MAX }
    val nearestStatus = nearest?.let { libraryDueStatus(it, today) }
    HeroCardContainer(
        gradient = heroTealBlueGradient(),
        contentPadding = PaddingValues(18.dp),
    ) {
        Text(
            text = "当前借阅",
            style = MaterialTheme.typography.labelMedium,
            color = white.copy(alpha = 0.84f),
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = "${library.loans.size}",
                style = MaterialTheme.typography.displaySmall.copy(
                    fontSize = 32.sp,
                    lineHeight = 38.sp,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                ),
                color = white,
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = "本",
                style = MaterialTheme.typography.titleMedium,
                color = white.copy(alpha = 0.92f),
                modifier = Modifier.padding(bottom = 4.dp),
            )
            Spacer(modifier = Modifier.weight(1f))
            if (overdue > 0) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color(0xFFFFDAD9).copy(alpha = 0.92f),
                ) {
                    Text(
                        text = "已超期 $overdue 本",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = Color(0xFF7A1515),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = when {
                nearest == null -> "当前没有借阅中的图书"
                nearestStatus == null -> "最近应还日期以图书馆页面为准"
                else -> "最近应还 ${nearest.dueDate} · ${nearestStatus.label}"
            },
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            color = white.copy(alpha = 0.86f),
        )
        Spacer(modifier = Modifier.height(12.dp))
        Surface(
            onClick = onSearch,
            shape = RoundedCornerShape(50),
            color = white.copy(alpha = 0.16f),
            border = androidx.compose.foundation.BorderStroke(1.dp, white.copy(alpha = 0.24f)),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = white, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = "馆藏检索",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = white,
                )
            }
        }
    }
}

@Composable
private fun CurrentLoansSection(
    library: LibraryUiState,
    onLogin: () -> Unit,
    onRetry: () -> Unit,
    onRenew: (LibraryLoan) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val today = LocalDate.now()
    val renewing = library.renewingLoanKey != null
    if (!library.loansError.isNullOrBlank()) {
        CampusCard(contentPadding = PaddingValues(16.dp)) {
            InfoNote("借阅刷新失败：${library.loansError}")
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryActionButton(
                    text = "重试",
                    onClick = onRetry,
                    leadingIcon = Icons.Rounded.Refresh,
                    modifier = Modifier.weight(1f),
                )
                if (!library.sessionValid) {
                    SecondaryActionButton(
                        text = "登录",
                        onClick = onLogin,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
    if (library.loansLoading) {
        CampusCard(contentPadding = PaddingValues(16.dp)) {
            LoadingRow("正在同步当前借阅…")
        }
    } else if (library.loans.isEmpty()) {
        if (library.loansError.isNullOrBlank()) {
            CampusCard {
                EmptyState(
                    icon = Icons.Rounded.MenuBook,
                    title = "当前没有借阅中的图书",
                    description = "续借、借阅历史和馆藏检索仍可继续使用。",
                )
            }
        }
    } else {
        library.loans.forEach { loan ->
            val status = libraryDueStatus(loan, today)
            CampusCard(contentPadding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = loan.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.onSurface,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = listOf(loan.location, loan.callNumber)
                                .filter { it.isNotBlank() }
                                .joinToString(" · ")
                                .ifBlank { "馆藏信息以图书馆为准" },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    if (status != null) {
                        StatusBadge(
                            text = status.label,
                            containerColor = if (status.overdue) colors.errorContainer else if (status.urgent) colors.secondaryContainer else colors.primaryContainer,
                            contentColor = if (status.overdue) colors.onErrorContainer else if (status.urgent) colors.onSecondaryContainer else colors.onPrimaryContainer,
                            showDot = true,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("借书时间", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = loan.borrowDate.ifBlank { "—" },
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = colors.onSurface,
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("应还日期", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = loan.dueDate.ifBlank { "—" },
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFeatureSettings = "tnum",
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = if (status?.overdue == true) colors.error else colors.onSurface,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "已续借 ${loan.renewCount ?: 0} 次",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (loan.renewable) {
                        SecondaryActionButton(
                            text = if (library.renewingLoanKey == loan.key) "续借中…" else "续借",
                            onClick = { onRenew(loan) },
                            enabled = !renewing,
                            leadingIcon = Icons.Rounded.Autorenew,
                            modifier = Modifier.width(116.dp),
                        )
                    } else {
                        Text(
                            text = "当前不可续借",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HistorySection(
    library: LibraryUiState,
    onRetry: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var keyword by rememberSaveable { mutableStateOf("") }
    // 0 = 全部, 1 = 未还, 2 = 已归还
    var statusFilter by rememberSaveable { mutableIntStateOf(0) }
    // "" = 全部月份, 否则为 YearMonth 字符串（如 "2026-12"）
    var selectedMonthKey by rememberSaveable { mutableStateOf("") }
    val mergedHistory = remember(library.history, library.loans) {
        mergeLibraryHistoryWithLoans(library.history, library.loans)
    }
    val availableMonths = remember(mergedHistory) {
        mergedHistory
            .mapNotNull { item -> parseLibraryDate(item.borrowDate)?.let { YearMonth.from(it) } }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.key }
    }
    val selectedMonth = remember(selectedMonthKey, availableMonths) {
        selectedMonthKey.takeIf { it.isNotBlank() }
            ?.let { raw -> runCatching { YearMonth.parse(raw) }.getOrNull() }
            ?.takeIf { ym -> availableMonths.any { it.key == ym } }
    }

    if (!library.historyError.isNullOrBlank()) {
        CampusCard(contentPadding = PaddingValues(16.dp)) {
            InfoNote("借阅历史加载失败：${library.historyError}")
            Spacer(modifier = Modifier.height(8.dp))
            SecondaryActionButton(
                text = "重试",
                onClick = onRetry,
                leadingIcon = Icons.Rounded.Refresh,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
    if (library.historyLoading && mergedHistory.isEmpty()) {
        CampusCard(contentPadding = PaddingValues(16.dp)) {
            LoadingRow("正在同步借阅历史…")
        }
    } else if (mergedHistory.isEmpty()) {
        if (library.historyError.isNullOrBlank()) {
            CampusCard {
                EmptyState(
                    icon = Icons.Rounded.MenuBook,
                    title = "暂无借阅历史",
                    description = "当前在借与历次借阅记录会显示在这里，未还图书会标明「未还」。",
                )
            }
        }
    } else {
        if (library.historyLoading) {
            CampusCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
                LoadingRow("正在同步更多已归还记录…")
            }
        }
        val trimmed = keyword.trim().lowercase()
        val unreturnedCount = remember(mergedHistory) { mergedHistory.count { it.currentlyBorrowed } }
        val filtered = remember(mergedHistory, trimmed, statusFilter, selectedMonth) {
            mergedHistory.filter { item ->
                val statusOk = when (statusFilter) {
                    1 -> item.currentlyBorrowed
                    2 -> !item.currentlyBorrowed
                    else -> true
                }
                val monthOk = selectedMonth == null ||
                    parseLibraryDate(item.borrowDate)?.let { YearMonth.from(it) == selectedMonth } == true
                val textOk = trimmed.isEmpty() ||
                    item.title.lowercase().contains(trimmed) ||
                    item.callNumber.lowercase().contains(trimmed)
                statusOk && monthOk && textOk
            }
        }
        CampusCard(contentPadding = PaddingValues(12.dp)) {
            OutlinedTextField(
                value = keyword,
                onValueChange = { keyword = it.take(60) },
                singleLine = true,
                placeholder = { Text("筛选借阅历史（书名 / 馆藏号）") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                trailingIcon = if (keyword.isNotEmpty()) {
                    {
                        IconButton(onClick = { keyword = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "清除筛选", modifier = Modifier.size(18.dp))
                        }
                    }
                } else {
                    null
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ChoicePill(text = "全部", selected = statusFilter == 0, onClick = { statusFilter = 0 })
                ChoicePill(
                    text = if (unreturnedCount > 0) "未还 $unreturnedCount" else "未还",
                    selected = statusFilter == 1,
                    onClick = { statusFilter = 1 },
                )
                ChoicePill(text = "已归还", selected = statusFilter == 2, onClick = { statusFilter = 2 })
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "${filtered.size} 本",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = colors.onSurfaceVariant,
                )
            }
            if (availableMonths.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChoicePill(
                        text = "全部月份",
                        selected = selectedMonth == null,
                        onClick = { selectedMonthKey = "" },
                    )
                    availableMonths.forEach { (ym, count) ->
                        val label = if (ym.year == LocalDate.now().year) {
                            "${ym.monthValue}月 ($count)"
                        } else {
                            "${ym.year}年${ym.monthValue}月 ($count)"
                        }
                        ChoicePill(
                            text = label,
                            selected = selectedMonth == ym,
                            onClick = { selectedMonthKey = ym.toString() },
                        )
                    }
                }
            }
        }
        if (filtered.isEmpty()) {
            CampusCard {
                EmptyState(
                    icon = Icons.Rounded.Search,
                    title = "没有匹配的借阅历史",
                    description = "可尝试清空关键词或切换筛选状态。",
                )
            }
        } else {
            filtered.forEach { item -> HistoryCard(item) }
        }
    }
}

@Composable
private fun HistoryCard(item: LibraryHistoryItem) {
    val colors = MaterialTheme.colorScheme
    val orangeAccent = accentColors(Accent.ORANGE)
    val rightLabel = when {
        item.currentlyBorrowed && item.renewDate.isNotBlank() -> "续借时间"
        item.currentlyBorrowed && item.dueDate.isNotBlank() -> "应还日期"
        item.currentlyBorrowed -> "归还状态"
        else -> "归还时间"
    }
    val rightValue = when {
        item.currentlyBorrowed && item.renewDate.isNotBlank() -> item.renewDate
        item.currentlyBorrowed && item.dueDate.isNotBlank() -> item.dueDate
        item.currentlyBorrowed -> "尚未归还"
        else -> item.returnDate.ifBlank { "—" }
    }
    CampusCard(contentPadding = PaddingValues(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.callNumber.isNotBlank()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "馆藏号 ${item.callNumber}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            if (item.currentlyBorrowed) {
                Spacer(modifier = Modifier.width(8.dp))
                StatusBadge(
                    text = "未还",
                    containerColor = orangeAccent.container,
                    contentColor = orangeAccent.content,
                    showDot = true,
                )
            } else if (item.renewCount > 0) {
                Spacer(modifier = Modifier.width(8.dp))
                val blueAccent = accentColors(Accent.BLUE)
                StatusBadge(
                    text = "续借 ${item.renewCount} 次",
                    containerColor = blueAccent.container,
                    contentColor = blueAccent.content,
                    showDot = false,
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                Text("借阅时间", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = item.borrowDate.ifBlank { "—" },
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = colors.onSurface,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(rightLabel, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = rightValue,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = if (item.currentlyBorrowed) orangeAccent.content else colors.onSurface,
                )
            }
        }
        if (!item.currentlyBorrowed && item.renewDate.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (item.renewCount > 1) {
                    "已合并 ${item.renewCount} 次续借记录 · 最近续借 ${item.renewDate}"
                } else {
                    "已合并续借记录 · 续借于 ${item.renewDate}"
                },
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = colors.onSurfaceVariant,
            )
        }
    }
}
