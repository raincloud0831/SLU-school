package com.slu.campus.ui.screens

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slu.campus.domain.libraryDueStatus
import com.slu.campus.online.LibraryHistoryItem
import com.slu.campus.online.LibraryLoan
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.DetailRoute
import com.slu.campus.ui.LibraryUiState
import com.slu.campus.ui.components.CampusCard
import com.slu.campus.ui.components.ChoicePill
import com.slu.campus.ui.components.DetailScaffold
import com.slu.campus.ui.components.EmptyState
import com.slu.campus.ui.components.HeroCardContainer
import com.slu.campus.ui.components.InfoNote
import com.slu.campus.ui.components.LoadingRow
import com.slu.campus.ui.components.PagePadding
import com.slu.campus.ui.components.PrimaryActionButton
import com.slu.campus.ui.components.SecondaryActionButton
import com.slu.campus.ui.components.StatusBadge
import com.slu.campus.ui.theme.heroTealBlueGradient
import java.time.LocalDate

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

    LaunchedEffect(Unit) {
        val current = viewModel.uiState.value.library
        if (current.hasSavedSession && !current.sessionChecked) {
            viewModel.loadLibraryLoans(force = true, announce = false)
        } else if (current.sessionValid && !current.loansLoaded) {
            viewModel.loadLibraryLoans(force = true, announce = false)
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
                    IconButton(onClick = { viewModel.loadLibraryLoans(force = true, announce = true) }) {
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
                LibraryLoginRequiredCard(
                    expired = library.hasSavedSession && library.sessionChecked,
                    error = library.loansError,
                    onLogin = { viewModel.openDetail(DetailRoute.LibraryLogin) },
                    onRetry = { viewModel.loadLibraryLoans(force = true, announce = true) },
                )
                InfoNote("图书馆公共查询系统只对校内网开放，本应用通过学校官方 WebVPN 直接访问。账号与密码使用系统 Keystore 加密保存在本机，仅用于登录和自动续期；登录 Cookie 只保留在应用内存中。")
            } else if (library.sessionValid) {
                LibraryHeroCard(
                    library = library,
                    onSearch = { viewModel.openDetail(DetailRoute.LibrarySearch) },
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
                InfoNote("到期提醒基于最近一次同步的借阅数据：每天上午 9 点左右在本机检查一次，图书到期前 3 天内或已超期时通知（需开启通知权限）。借阅状态、续借次数与续借结果均以学校图书馆服务器为准。")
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
    if (library.historyLoading) {
        CampusCard(contentPadding = PaddingValues(16.dp)) {
            LoadingRow("正在同步借阅历史…")
        }
    } else if (library.history.isEmpty()) {
        if (library.historyError.isNullOrBlank()) {
            CampusCard {
                EmptyState(
                    icon = Icons.Rounded.MenuBook,
                    title = "暂无借阅历史",
                    description = "图书馆返回的历史记录会显示在这里，包含借阅时间与归还时间。",
                )
            }
        }
    } else {
        library.history.forEach { item -> HistoryCard(item) }
    }
}

@Composable
private fun HistoryCard(item: LibraryHistoryItem) {
    val colors = MaterialTheme.colorScheme
    val rightLabel = if (item.currentlyBorrowed) {
        if (item.renewDate.isNotBlank()) "续借时间" else "状态"
    } else {
        "归还时间"
    }
    val rightValue = when {
        item.currentlyBorrowed && item.renewDate.isNotBlank() -> item.renewDate
        item.currentlyBorrowed -> "当前借阅中"
        else -> item.returnDate.ifBlank { "—" }
    }
    CampusCard(contentPadding = PaddingValues(16.dp)) {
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
                    color = if (item.currentlyBorrowed) colors.primary else colors.onSurface,
                )
            }
        }
    }
}
