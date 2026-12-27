package com.slu.campus.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slu.campus.data.Accent
import com.slu.campus.domain.formatYuan
import com.slu.campus.online.LifeCategory
import com.slu.campus.online.QzxyDeviceInfo
import com.slu.campus.online.QzxyProject
import com.slu.campus.online.formatCacheTimestamp
import com.slu.campus.online.maskPhone
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.DetailRoute
import com.slu.campus.ui.LifeUsageState
import com.slu.campus.ui.QzxyUiState
import com.slu.campus.ui.statusKey
import com.slu.campus.ui.components.AccentIconBox
import com.slu.campus.ui.components.BillRow
import com.slu.campus.ui.components.CampusCard
import com.slu.campus.ui.components.DeviceAliasDialog
import com.slu.campus.ui.components.EmptyState
import com.slu.campus.ui.components.HeroCardContainer
import com.slu.campus.ui.components.InfoNote
import com.slu.campus.ui.components.LoadingRow
import com.slu.campus.ui.components.PagePadding
import com.slu.campus.ui.components.SectionHeader
import com.slu.campus.ui.components.StatusBadge
import com.slu.campus.ui.components.YktSummaryCard
import com.slu.campus.ui.components.pressScale
import com.slu.campus.ui.lifeCategoryAccent
import com.slu.campus.ui.lifeCategoryIcon
import com.slu.campus.ui.theme.heroTealBlueGradient
import com.slu.campus.ui.theme.occupiedBadgeColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LifeScreen(
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val colors = MaterialTheme.colorScheme
    val qzxy = state.qzxy
    val syncing = "sync" in qzxy.loading
    val refreshing = (qzxy.isLoggedIn && (syncing || qzxy.refreshingStatuses || "project_wallets" in qzxy.loading)) ||
        (state.ykt.isLoggedIn && "balance" in state.ykt.loading)
    val scanQr = rememberQzxyScanAction(viewModel)
    var unbindCandidate by remember { mutableStateOf<QzxyDeviceInfo?>(null) }
    var renameCandidate by remember { mutableStateOf<QzxyDeviceInfo?>(null) }

    LaunchedEffect(qzxy.isLoggedIn) {
        if (qzxy.isLoggedIn) {
            if (!qzxy.projectsLoaded) viewModel.loadQzxyProjects()
            if (qzxy.projects.isNotEmpty() && qzxy.projectWallets.isEmpty() && "project_wallets" !in qzxy.loading) {
                viewModel.loadProjectWalletSummaries()
            }
            if (qzxy.projects.isNotEmpty() &&
                qzxy.projects.any { it.projectId !in qzxy.projectBillProjectsLoaded } &&
                "project_bills" !in qzxy.loading
            ) {
                viewModel.loadAllProjectBills()
            }
            if (qzxy.wallet == null && !qzxy.billsLoaded && "sync" !in qzxy.loading) {
                viewModel.refreshQzxy()
            }
        }
    }


    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = viewModel::refreshLifeOverview,
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 28.dp),
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = PagePadding)
                        .padding(top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "校园生活",
                            style = MaterialTheme.typography.headlineMedium,
                            color = colors.onBackground,
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "趣智校园 · 洗澡 · 喝水 · 洗衣 · 吹风",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    if (qzxy.isLoggedIn) {
                        val scanInteraction = remember { MutableInteractionSource() }
                        Surface(
                            onClick = scanQr,
                            modifier = Modifier.size(40.dp).pressScale(scanInteraction, pressedScale = 0.94f),
                            shape = CircleShape,
                            color = colors.surface,
                            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.78f)),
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
                    }
                    if (qzxy.isLoggedIn || state.ykt.isLoggedIn) {
                        if (qzxy.isLoggedIn) Spacer(modifier = Modifier.width(8.dp))
                        val refreshInteraction = remember { MutableInteractionSource() }
                        Surface(
                            onClick = viewModel::refreshLifeOverview,
                            enabled = !refreshing,
                            modifier = Modifier.size(40.dp).pressScale(refreshInteraction, enabled = !refreshing, pressedScale = 0.94f),
                            shape = CircleShape,
                            color = colors.surface,
                            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.78f)),
                            interactionSource = refreshInteraction,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (refreshing) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "刷新校园生活数据（趣智校园与一卡通）",
                                        tint = colors.onSurface,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                YktSummaryCard(
                    ykt = state.ykt,
                    showBreakdown = true,
                    onClick = { viewModel.openDetail(DetailRoute.Ykt) },
                    modifier = Modifier.padding(horizontal = PagePadding).padding(bottom = 12.dp),
                )
            }

            if (!qzxy.isLoggedIn) {
                item {
                    LifeLoginHero(
                        expired = qzxy.sessionExpired,
                        onLogin = { viewModel.openDetail(DetailRoute.BindQzxy) },
                    )
                }
                items(LifeCategory.entries, key = { it.name }) { category ->
                    val description = when (category) {
                        LifeCategory.SHOWER -> "查看余额，远程开启 / 结束宿舍热水器并自动结算"
                        LifeCategory.DRINKING -> "直饮水机远程开关水，结束后按实际用量结算"
                        LifeCategory.WASHER -> "读取可用洗衣模式，选择后启动并查看剩余时间"
                        LifeCategory.HAIR_DRYER -> "读取可用吹风套餐，确认后启动并查看剩余时间"
                    }
                    CampusCard(
                        modifier = Modifier.padding(horizontal = PagePadding).padding(top = 10.dp),
                        contentPadding = PaddingValues(14.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AccentIconBox(
                                icon = lifeCategoryIcon(category),
                                accent = lifeCategoryAccent(category),
                                size = 44.dp,
                                iconSize = 22.dp,
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = category.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colors.onSurface,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                item {
                    InfoNote(
                        text = "登录趣智校园后即可同步余额、账单并绑定设备。本应用为第三方工具，不保存明文密码，账号凭据使用系统 Keystore 加密存储。",
                        modifier = Modifier.padding(horizontal = PagePadding).padding(top = 14.dp),
                    )
                }
                return@LazyColumn
            }

            item {
                ProjectBalancesCard(
                    qzxy = qzxy,
                    syncing = syncing,
                    onRecharge = viewModel::rechargeProject,
                    modifier = Modifier.padding(horizontal = PagePadding),
                )
            }
            if (!qzxy.projectError.isNullOrBlank()) {
                item {
                    InfoNote(
                        text = "项目列表：${qzxy.projectError}",
                        modifier = Modifier.padding(horizontal = PagePadding).padding(top = 10.dp),
                    )
                }
            }

            item {
                CampusCard(
                    modifier = Modifier.padding(horizontal = PagePadding).padding(top = 12.dp),
                    contentPadding = PaddingValues(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AccentIconBox(
                            icon = Icons.Rounded.VerifiedUser,
                            accent = Accent.GREEN,
                            size = 40.dp,
                            iconSize = 20.dp,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = qzxy.accountName?.takeIf { it.isNotBlank() } ?: "趣智校园用户",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = listOfNotNull(
                                    qzxy.schoolName?.takeIf { it.isNotBlank() },
                                    qzxy.studentNumber?.takeIf { it.isNotBlank() }?.let { "学号 $it" }
                                        ?: qzxy.session?.telephone?.let { maskPhone(it) },
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        StatusBadge(
                            text = "已登录",
                            containerColor = colors.tertiaryContainer,
                            contentColor = colors.onTertiaryContainer,
                            showDot = true,
                        )
                    }
                }
            }
            item {
                InfoNote(
                    text = "各项目钱包独立记账，余额并排展示；点对应项目下的「充值」可为该项目钱包充值（洗衣饮水仅有支付宝）。上方的校园一卡通余额来自一卡通系统，与项目钱包相互独立。",
                    modifier = Modifier.padding(horizontal = PagePadding).padding(top = 10.dp),
                )
            }
            item {
                SectionHeader(
                    title = "生活服务",
                    modifier = Modifier.padding(horizontal = PagePadding).padding(top = 22.dp, bottom = 10.dp),
                    supporting = "点击卡片管理设备与远程开关",
                )
            }
            items(LifeCategory.entries, key = { it.name }) { category ->
                val device = qzxy.selectedDevice(category)
                LifeServiceCard(
                    qzxy = qzxy,
                    category = category,
                    device = device,
                    onClick = {
                        when {
                            device == null -> viewModel.openDetail(DetailRoute.AddDevice)
                            category == LifeCategory.WASHER -> viewModel.openDetail(DetailRoute.Washer)
                            category == LifeCategory.HAIR_DRYER -> viewModel.openDetail(DetailRoute.HairDryer)
                            else -> viewModel.openDetail(DetailRoute.LifeDevice(category))
                        }
                    },
                    modifier = Modifier.padding(horizontal = PagePadding).padding(bottom = 10.dp),
                )
            }

            item {
                SectionHeader(
                    title = "已绑定设备",
                    modifier = Modifier.padding(horizontal = PagePadding).padding(top = 12.dp, bottom = 10.dp),
                    supporting = "共 ${qzxy.devices.size} 台 · 洗澡 / 喝水 / 洗衣 / 吹风",
                    actionLabel = "添加设备",
                    onAction = { viewModel.openDetail(DetailRoute.AddDevice) },
                )
            }
            if (qzxy.devices.isEmpty()) {
                item {
                    CampusCard(modifier = Modifier.padding(horizontal = PagePadding)) {
                        EmptyState(
                            icon = Icons.Rounded.QrCodeScanner,
                            title = "还没有绑定设备",
                            description = "扫描设备上的趣智校园二维码，或手动输入 12 位设备编码。",
                            actionLabel = "添加设备",
                            onAction = { viewModel.openDetail(DetailRoute.AddDevice) },
                        )
                    }
                }
            } else {
                items(qzxy.devices, key = { it.macAddress }) { device ->
                    BoundDeviceRow(
                        qzxy = qzxy,
                        device = device,
                        onOpen = {
                            val category = device.category
                            when {
                                category == LifeCategory.WASHER -> {
                                    viewModel.selectDevice(LifeCategory.WASHER, device.macAddress)
                                    viewModel.openDetail(DetailRoute.Washer)
                                }
                                category == LifeCategory.HAIR_DRYER -> {
                                    viewModel.selectDevice(LifeCategory.HAIR_DRYER, device.macAddress)
                                    viewModel.openDetail(DetailRoute.HairDryer)
                                }
                                category != null -> {
                                    viewModel.selectDevice(category, device.macAddress)
                                    viewModel.openDetail(DetailRoute.LifeDevice(category))
                                }
                            }
                        },
                        onEdit = { renameCandidate = device },
                        onUnbind = { unbindCandidate = device },
                        modifier = Modifier.padding(horizontal = PagePadding).padding(bottom = 10.dp),
                    )
                }
            }

            item {
                CampusCard(
                    onClick = { viewModel.openDetail(DetailRoute.SpendingStats) },
                    modifier = Modifier.padding(horizontal = PagePadding).padding(top = 12.dp),
                    contentPadding = PaddingValues(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AccentIconBox(
                            icon = Icons.Rounded.BarChart,
                            accent = Accent.INDIGO,
                            size = 40.dp,
                            iconSize = 20.dp,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "消费统计",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.onSurface,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "趋势、分类占比与月度预算",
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
            item {
                val billCount = if (qzxy.projectBills.isNotEmpty()) qzxy.projectBills.size else qzxy.bills.size
                SectionHeader(
                    title = "最近账单",
                    modifier = Modifier.padding(horizontal = PagePadding).padding(top = 12.dp, bottom = 10.dp),
                    supporting = if (billCount > 0) "近三个月共 $billCount 笔 · 含全部项目" else null,
                    actionLabel = "全部账单",
                    onAction = { viewModel.openDetail(DetailRoute.Bills) },
                )
            }
            item {
                val loadingBills = syncing || "project_bills" in qzxy.loading
                when {
                    qzxy.projectBills.isNotEmpty() -> {
                        CampusCard(modifier = Modifier.padding(horizontal = PagePadding)) {
                            val recent = qzxy.projectBills.take(4)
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
                        }
                    }
                    qzxy.bills.isNotEmpty() -> {
                        CampusCard(modifier = Modifier.padding(horizontal = PagePadding)) {
                            val recent = qzxy.bills.take(4)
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
                    loadingBills -> {
                        CampusCard(modifier = Modifier.padding(horizontal = PagePadding)) {
                            LoadingRow(text = "正在同步账单…", modifier = Modifier.padding(vertical = 12.dp))
                        }
                    }
                    else -> {
                        CampusCard(
                            modifier = Modifier.padding(horizontal = PagePadding),
                            contentPadding = PaddingValues(16.dp),
                        ) {
                            Text(
                                text = "暂无账单记录",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.onSurface,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "完成一次洗澡、饮水、洗衣或吹风后，消费记录会自动出现在这里。",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            item {
                InfoNote(
                    text = "账单与设备状态来自趣智校园服务端。如账号在其他设备登录（挤号），本机登录会失效，需要重新登录。本应用为第三方工具，与趣智校园官方无关。",
                    modifier = Modifier.padding(horizontal = PagePadding).padding(top = 14.dp),
                )
            }
        }
    }

    unbindCandidate?.let { device ->
        AlertDialog(
            onDismissRequest = { unbindCandidate = null },
            title = { Text("解绑设备") },
            text = {
                Text("确定要解绑「${qzxy.deviceLabel(device)}」吗？解绑后仅从本机列表移除，可随时重新扫码或输入编码绑定。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        unbindCandidate = null
                        viewModel.unbindDevice(device)
                    },
                ) {
                    Text("解绑", color = colors.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { unbindCandidate = null }) {
                    Text("取消")
                }
            },
        )
    }
    renameCandidate?.let { device ->
        DeviceAliasDialog(
            device = device,
            qzxy = qzxy,
            onSave = { alias ->
                viewModel.renameDevice(device, alias)
                renameCandidate = null
            },
            onTogglePin = { viewModel.togglePinDevice(device) },
            onDismiss = { renameCandidate = null },
        )
    }
}

@Composable
private fun ProjectBalancesCard(
    qzxy: QzxyUiState,
    syncing: Boolean,
    onRecharge: (QzxyProject) -> Unit,
    modifier: Modifier = Modifier,
) {
    val white = Color.White
    val loadingWallets = syncing || "project_wallets" in qzxy.loading || "projects" in qzxy.loading
    val ordered = orderProjectsForBalance(qzxy.projects)
    HeroCardContainer(
        gradient = heroTealBlueGradient(),
        modifier = modifier,
    ) {
        val walletCacheStamp = if (qzxy.walletFromCache) formatCacheTimestamp(qzxy.walletUpdatedAtMs) else ""
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (qzxy.walletFromCache) {
                    "项目钱包余额 · 离线缓存${if (walletCacheStamp.isNotBlank()) " $walletCacheStamp" else ""}"
                } else {
                    "项目钱包余额"
                },
                style = MaterialTheme.typography.labelMedium,
                color = white.copy(alpha = 0.86f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (loadingWallets) {
                CircularProgressIndicator(
                    modifier = Modifier.size(15.dp),
                    strokeWidth = 2.dp,
                    color = white.copy(alpha = 0.85f),
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        if (ordered.isEmpty()) {
            val wallet = qzxy.wallet
            Text(
                text = wallet?.let { formatYuan(it.balance) } ?: "—",
                style = MaterialTheme.typography.displayMedium.copy(
                    fontSize = 36.sp,
                    lineHeight = 42.sp,
                    fontFeatureSettings = "tnum",
                ),
                color = white,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = qzxy.currentProjectName + " · 与校园一卡通余额相互独立",
                style = MaterialTheme.typography.bodySmall,
                color = white.copy(alpha = 0.82f),
            )
            Spacer(modifier = Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                WalletMiniStat(
                    label = "基本账户余额",
                    value = wallet?.basicMoney?.let { formatYuan(it) } ?: "—",
                    modifier = Modifier.weight(1f),
                )
                WalletMiniStat(
                    label = "赠送账户余额",
                    value = wallet?.givenMoney?.let { formatYuan(it) } ?: "—",
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                ordered.chunked(2).forEach { rowProjects ->
                    if (rowProjects.size == 2) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ProjectBalanceColumn(
                                project = rowProjects[0],
                                qzxy = qzxy,
                                loadingWallets = loadingWallets,
                                onRecharge = onRecharge,
                                modifier = Modifier.weight(1f),
                            )
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 12.dp)
                                    .width(1.dp)
                                    .height(96.dp)
                                    .background(white.copy(alpha = 0.24f)),
                            )
                            ProjectBalanceColumn(
                                project = rowProjects[1],
                                qzxy = qzxy,
                                loadingWallets = loadingWallets,
                                onRecharge = onRecharge,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else {
                        ProjectBalanceColumn(
                            project = rowProjects[0],
                            qzxy = qzxy,
                            loadingWallets = loadingWallets,
                            onRecharge = onRecharge,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "各项目独立记账 · 与校园一卡通余额相互独立",
                style = MaterialTheme.typography.bodySmall,
                color = white.copy(alpha = 0.82f),
            )
        }
    }
}

@Composable
private fun ProjectBalanceColumn(
    project: QzxyProject,
    qzxy: QzxyUiState,
    loadingWallets: Boolean,
    onRecharge: (QzxyProject) -> Unit,
    modifier: Modifier = Modifier,
) {
    val white = Color.White
    val summary = qzxy.projectWallets[project.projectId]
    val active = qzxy.session?.projectId == project.projectId
    val wallet = summary?.wallet ?: if (active) qzxy.wallet else null
    val label = balanceProjectLabel(project)
    val enabled = "switch_project" !in qzxy.loading && "projects" !in qzxy.loading
    val interactionSource = remember { MutableInteractionSource() }
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = white.copy(alpha = 0.88f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = wallet?.let { formatYuan(it.balance) }
                ?: if (summary?.loading == true || loadingWallets) "…" else "—",
            style = MaterialTheme.typography.displayMedium.copy(
                fontSize = 30.sp,
                lineHeight = 36.sp,
                fontFeatureSettings = "tnum",
            ),
            color = white,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
        Spacer(modifier = Modifier.height(2.dp))
        val sub = when {
            wallet != null -> buildString {
                append("基本 ")
                append(wallet.basicMoney?.let { formatYuan(it) } ?: "—")
                append(" · 赠送 ")
                append(wallet.givenMoney?.let { formatYuan(it) } ?: "—")
            }
            summary?.error != null -> "余额读取失败"
            summary?.loading == true || loadingWallets -> "余额同步中…"
            else -> "暂无余额数据"
        }
        Text(
            text = sub,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontFeatureSettings = "tnum"),
            color = white.copy(alpha = 0.78f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Surface(
            onClick = { onRecharge(project) },
            enabled = enabled,
            modifier = Modifier.pressScale(interactionSource, enabled = enabled, pressedScale = 0.95f),
            shape = RoundedCornerShape(50),
            color = white.copy(alpha = 0.2f),
            border = BorderStroke(1.dp, white.copy(alpha = 0.28f)),
            interactionSource = interactionSource,
        ) {
            Text(
                text = "充值",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                fontWeight = FontWeight.SemiBold,
                color = white,
                modifier = Modifier.padding(horizontal = 13.dp, vertical = 5.dp),
            )
        }
    }
}

internal fun orderProjectsForBalance(projects: List<QzxyProject>): List<QzxyProject> {
    if (projects.size <= 1) return projects
    fun textOf(project: QzxyProject) = project.displayName + " " + project.description
    val laundry = projects.firstOrNull { project ->
        listOf("洗衣", "饮水", "吹风").any { textOf(project).contains(it) }
    }
    val shower = projects.firstOrNull { project ->
        project != laundry && textOf(project).contains("洗浴")
    }
    if (laundry != null && shower != null) {
        return listOf(laundry, shower) + projects.filter { it != laundry && it != shower }
    }
    return projects
}

internal fun balanceProjectLabel(project: QzxyProject): String = when {
    project.displayName.contains("洗浴") -> "洗浴"
    listOf("洗衣", "饮水", "吹风").any { (project.displayName + project.description).contains(it) } -> "洗衣饮水吹风"
    else -> project.displayName
}

@Composable
private fun LifeLoginHero(
    expired: Boolean,
    onLogin: () -> Unit,
) {
    val white = Color.White
    val interactionSource = remember { MutableInteractionSource() }
    HeroCardContainer(
        gradient = heroTealBlueGradient(),
        modifier = Modifier.padding(horizontal = PagePadding),
    ) {
        Surface(
            modifier = Modifier.size(52.dp),
            shape = RoundedCornerShape(17.dp),
            color = white.copy(alpha = 0.18f),
            border = BorderStroke(1.dp, white.copy(alpha = 0.24f)),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.WaterDrop,
                    contentDescription = null,
                    tint = white,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = if (expired) "趣智校园登录已失效" else "登录趣智校园",
            style = MaterialTheme.typography.headlineSmall.copy(fontSize = 22.sp),
            color = white,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "同步余额与账单，绑定宿舍热水器、直饮水机、洗衣机和吹风机。登录后即可在手机上远程控制并查看结算。",
            style = MaterialTheme.typography.bodySmall,
            color = white.copy(alpha = 0.86f),
            lineHeight = 18.sp,
        )
        Spacer(modifier = Modifier.height(16.dp))
        Surface(
            onClick = onLogin,
            modifier = Modifier.pressScale(interactionSource, pressedScale = 0.96f),
            shape = RoundedCornerShape(50),
            color = white.copy(alpha = 0.18f),
            border = BorderStroke(1.dp, white.copy(alpha = 0.26f)),
            interactionSource = interactionSource,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "登录 / 绑定账号",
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
    }
}

@Composable
private fun WalletMiniStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = Color.White.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.78f),
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                color = Color.White,
            )
        }
    }
}

@Composable
private fun LifeServiceCard(
    qzxy: QzxyUiState,
    category: LifeCategory,
    device: QzxyDeviceInfo?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val badge = device?.let { lifeBadge(qzxy, category) }
    CampusCard(onClick = onClick, modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AccentIconBox(
                icon = lifeCategoryIcon(category),
                accent = lifeCategoryAccent(category),
                size = 52.dp,
                iconSize = 26.dp,
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = category.label,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onSurface,
                    )
                    if (badge != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        StatusBadge(
                            text = badge.first,
                            containerColor = badge.second.first,
                            contentColor = badge.second.second,
                            showDot = badge.first != "刷新中",
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = device?.let(qzxy::deviceLabel) ?: "尚未绑定${category.label}设备",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (device != null) {
                        "${device.typeLabel} · ${device.macAddress.take(4)}…${device.macAddress.takeLast(4)}"
                    } else {
                        "点击扫描设备二维码或输入设备编码"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = colors.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
internal fun lifeBadge(qzxy: QzxyUiState, category: LifeCategory): Pair<String, Pair<Color, Color>>? {
    val text = lifeDeviceActivityLabel(qzxy, category) ?: return null
    return text to when (text) {
        "使用中", "运行中" -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        "空闲" -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        "离线" -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        "他人使用中" -> occupiedBadgeColors().let { it.container to it.content }
        else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
}

/**
 * Shared activity label for the Life service card and bound-device rows. Mirrors what the detail
 * screen knows after a successful refresh, so "空闲" does not disappear when returning to Life.
 */
internal fun lifeDeviceActivityLabel(qzxy: QzxyUiState, category: LifeCategory): String? {
    val device = qzxy.selectedDevice(category)
    if (device != null && !device.isOnline && !device.shouldUseBluetooth) return "离线"
    val text: String? = if (category == LifeCategory.WASHER) {
        val own = qzxy.washer.ownStatus
        val lastOrder = qzxy.washer.lastOrder
        when {
            own?.isRunning == true -> "运行中"
            own?.isOtherRunning == true || lastOrder?.isRunning == true -> "他人使用中"
            qzxy.washer.busy == "refresh" -> "刷新中"
            qzxy.washer.refreshedAtMs != null -> "空闲"
            else -> null
        }
    } else if (category == LifeCategory.HAIR_DRYER) {
        when {
            qzxy.hairdryer.order?.isActive == true -> "使用中"
            qzxy.hairdryer.busy == "refresh" -> "刷新中"
            qzxy.hairdryer.ownershipUncertain && qzxy.hairdryer.occupiedMessage != null -> "待刷新"
            !qzxy.hairdryer.occupiedMessage.isNullOrBlank() -> "他人使用中"
            qzxy.hairdryer.refreshedAtMs != null -> "空闲"
            else -> null
        }
    } else {
        when (qzxy.usage[category]) {
            is LifeUsageState.Mine -> "使用中"
            is LifeUsageState.Occupied -> "他人使用中"
            LifeUsageState.Idle -> "空闲"
            else -> null
        }
    }
    return text ?: when {
        device == null -> null
        device.shouldUseBluetooth -> "蓝牙直连"
        device.statusKey in qzxy.refreshingDevices || "usage_${category.name}" in qzxy.loading -> "刷新中"
        else -> "待刷新"
    }
}

internal fun lifeDeviceActivityLabel(qzxy: QzxyUiState, device: QzxyDeviceInfo): String? {
    val category = device.category ?: return null
    return when {
        qzxy.selectedDevice(category)?.statusKey == device.statusKey -> lifeDeviceActivityLabel(qzxy, category)
        device.shouldUseBluetooth -> "蓝牙直连"
        !device.isOnline -> "离线"
        device.statusKey in qzxy.refreshingDevices -> "刷新中"
        else -> qzxy.secondaryActivity[device.statusKey]?.label ?: "待刷新"
    }
}

@Composable
private fun BoundDeviceRow(
    qzxy: QzxyUiState,
    device: QzxyDeviceInfo,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onUnbind: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val category = device.category
    val mac = QzxyDeviceInfo.normalizeMac(device.macAddress)
    val label = qzxy.deviceLabel(device)
    val hasAlias = label != device.displayName
    val pinned = mac in qzxy.pinnedDeviceMacs
    val activity = lifeDeviceActivityLabel(qzxy, device)
    CampusCard(onClick = onOpen, modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AccentIconBox(
                icon = if (category != null) lifeCategoryIcon(category) else Icons.Rounded.WaterDrop,
                accent = category?.let(::lifeCategoryAccent) ?: Accent.BLUE,
                size = 40.dp,
                iconSize = 20.dp,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = buildString {
                        if (activity != null) append("$activity · ")
                        if (hasAlias) append("原名 ${device.displayName} · ")
                        append("${category?.label ?: "设备"} · ${device.typeLabel}")
                        if (pinned) append(" · 已置顶")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onEdit, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = "编辑设备备注",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
            TextButton(onClick = onUnbind) {
                Text(text = "解绑", color = colors.error, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
