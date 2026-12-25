package com.slu.campus.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Apartment
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slu.campus.BuildConfig
import com.slu.campus.data.Accent
import com.slu.campus.data.ClassReminderMode
import com.slu.campus.data.ReminderPlanner
import com.slu.campus.data.ThemeMode
import com.slu.campus.online.maskPhone
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.DetailRoute
import com.slu.campus.ui.components.AccentIconBox
import com.slu.campus.ui.components.CampusCard
import com.slu.campus.ui.components.HeroCardContainer
import com.slu.campus.ui.components.InfoNote
import com.slu.campus.ui.components.PagePadding
import com.slu.campus.ui.components.SectionHeader
import com.slu.campus.ui.theme.heroProfileGradient

@Composable
fun ProfileScreen(
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val colors = MaterialTheme.colorScheme
    val qzxy = state.qzxy
    val xqe = state.xqe
    val ykt = state.ykt
    val library = state.library
    val secondClassroom = state.secondClassroom
    val dorm = state.dorm
    val libraryBound = library.hasSavedSession || (library.sessionValid && library.account.isNotBlank())
    var showAboutDialog by remember { mutableStateOf(false) }
    var showLogoutQzxyDialog by remember { mutableStateOf(false) }
    var showLogoutXqeDialog by remember { mutableStateOf(false) }
    var showLogoutYktDialog by remember { mutableStateOf(false) }
    var showLogoutLibraryDialog by remember { mutableStateOf(false) }
    var showLogoutSecondClassroomDialog by remember { mutableStateOf(false) }
    var showLogoutDormDialog by remember { mutableStateOf(false) }
    var showLibraryGoalDialog by remember { mutableStateOf(false) }
    var showConfigBackupDialog by remember { mutableStateOf(false) }
    val displayName = qzxy.accountName?.takeIf { it.isNotBlank() }
        ?: qzxy.session?.name?.takeIf { it.isNotBlank() }
        ?: xqe.session?.name?.takeIf { it.isNotBlank() }
        ?: secondClassroom.session?.userName?.takeIf { it.isNotBlank() }
        ?: ykt.session?.userName?.takeIf { it.isNotBlank() }
        ?: dorm.session?.personName?.takeIf { it.isNotBlank() }
        ?: "同学"
    val boundServices = listOf(
        qzxy.isLoggedIn,
        xqe.isBound,
        ykt.isLoggedIn,
        libraryBound,
        secondClassroom.isLoggedIn,
        dorm.isBound,
    ).count { it }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = PagePadding, end = PagePadding, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                text = "我的",
                style = MaterialTheme.typography.headlineMedium,
                color = colors.onBackground,
            )
        }
        item {
            ProfileHeroCard(
                displayName = displayName,
                subtitle = listOfNotNull(
                    qzxy.schoolName?.takeIf { it.isNotBlank() },
                    xqe.session?.schoolName?.takeIf { it.isNotBlank() },
                    secondClassroom.session?.schoolName?.takeIf { it.isNotBlank() },
                    ykt.session?.schoolName?.takeIf { it.isNotBlank() },
                ).distinct().joinToString(" · ").ifBlank { "尚未绑定校园服务" },
                boundServices = boundServices,
                deviceCount = qzxy.devices.size,
            )
        }
        item {
            SectionHeader(title = "账号与绑定", modifier = Modifier.padding(top = 4.dp))
        }
        item {
            CampusCard {
                AccountRow(
                    icon = Icons.Rounded.WaterDrop,
                    accent = Accent.BLUE,
                    title = "趣智校园",
                    subtitle = if (qzxy.isLoggedIn) {
                        listOfNotNull(
                            qzxy.schoolName?.takeIf { it.isNotBlank() },
                            qzxy.session?.telephone?.let { maskPhone(it) },
                        ).joinToString(" · ").ifBlank { "已登录" }
                    } else {
                        "未登录，绑定后可管理洗澡、喝水、洗衣与吹风"
                    },
                    actionLabel = if (qzxy.isLoggedIn) "退出" else "去登录",
                    actionIsDestructive = qzxy.isLoggedIn,
                    onAction = {
                        if (qzxy.isLoggedIn) showLogoutQzxyDialog = true
                        else viewModel.openDetail(DetailRoute.BindQzxy)
                    },
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    color = colors.outlineVariant.copy(alpha = 0.65f),
                )
                AccountRow(
                    icon = Icons.Rounded.CreditCard,
                    accent = Accent.TEAL,
                    title = "校园一卡通",
                    subtitle = if (ykt.isLoggedIn) {
                        listOfNotNull(
                            ykt.session?.userName?.takeIf { it.isNotBlank() },
                            ykt.session?.workNo?.takeIf { it.isNotBlank() },
                        ).joinToString(" · ").ifBlank { "已登录" }
                    } else {
                        "未登录，登录后可查余额、账单与充值"
                    },
                    actionLabel = if (ykt.isLoggedIn) "退出" else "去登录",
                    actionIsDestructive = ykt.isLoggedIn,
                    onRowClick = { viewModel.openDetail(DetailRoute.Ykt) },
                    onAction = {
                        if (ykt.isLoggedIn) showLogoutYktDialog = true
                        else viewModel.openDetail(DetailRoute.Ykt)
                    },
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    color = colors.outlineVariant.copy(alpha = 0.65f),
                )
                AccountRow(
                    icon = Icons.Rounded.CalendarMonth,
                    accent = Accent.INDIGO,
                    title = "喜鹊儿",
                    subtitle = if (xqe.isBound) {
                        listOfNotNull(
                            xqe.session?.schoolName?.takeIf { it.isNotBlank() },
                            xqe.session?.account,
                        ).joinToString(" · ")
                    } else {
                        "未绑定，绑定后同步真实课表"
                    },
                    actionLabel = if (xqe.isBound) "解除" else "去绑定",
                    actionIsDestructive = xqe.isBound,
                    onAction = {
                        if (xqe.isBound) showLogoutXqeDialog = true
                        else viewModel.openDetail(DetailRoute.BindXiqueer)
                    },
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    color = colors.outlineVariant.copy(alpha = 0.65f),
                )
                AccountRow(
                    icon = Icons.AutoMirrored.Rounded.MenuBook,
                    accent = Accent.GREEN,
                    title = "图书馆",
                    subtitle = when {
                        !libraryBound -> "未登录，连接 WebVPN 后查看借阅、续借与馆藏检索"
                        library.sessionChecked && !library.sessionValid -> listOfNotNull(
                            library.account.takeIf { it.isNotBlank() },
                            "登录已失效，点击重新验证",
                        ).joinToString(" · ")
                        library.sessionValid -> listOfNotNull(
                            "WebVPN · OPAC",
                            library.account.takeIf { it.isNotBlank() },
                            "${library.loans.size} 本在借",
                        ).joinToString(" · ")
                        else -> listOfNotNull(
                            "WebVPN · OPAC",
                            library.account.takeIf { it.isNotBlank() },
                        ).joinToString(" · ").ifBlank { "已登录" }
                    },
                    actionLabel = if (libraryBound) "退出" else "去登录",
                    actionIsDestructive = libraryBound,
                    onRowClick = {
                        if (libraryBound) viewModel.openDetail(DetailRoute.Library)
                        else viewModel.openDetail(DetailRoute.LibraryLogin)
                    },
                    onAction = {
                        if (libraryBound) showLogoutLibraryDialog = true
                        else viewModel.openDetail(DetailRoute.LibraryLogin)
                    },
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    color = colors.outlineVariant.copy(alpha = 0.65f),
                )
                AccountRow(
                    icon = Icons.Rounded.School,
                    accent = Accent.ORANGE,
                    title = "第二课堂",
                    subtitle = if (secondClassroom.isLoggedIn) {
                        listOfNotNull(
                            secondClassroom.session?.userName?.takeIf { it.isNotBlank() },
                            secondClassroom.session?.account?.takeIf { it.isNotBlank() },
                            secondClassroom.achievement?.totalValue?.let {
                                "${com.slu.campus.online.formatSecondClassroomTotalScore(it)} ${secondClassroom.scoreUnit}"
                            },
                        ).joinToString(" · ").ifBlank { "已登录" }
                    } else if (secondClassroom.sessionExpired) {
                        "令牌已失效，请重新登录"
                    } else {
                        "未登录，查看二课学时、活动与综合测评"
                    },
                    actionLabel = if (secondClassroom.isLoggedIn) "退出" else "去登录",
                    actionIsDestructive = secondClassroom.isLoggedIn,
                    onRowClick = {
                        if (secondClassroom.isLoggedIn) viewModel.openDetail(DetailRoute.SecondClassroom)
                        else viewModel.openDetail(DetailRoute.SecondClassroomLogin)
                    },
                    onAction = {
                        if (secondClassroom.isLoggedIn) showLogoutSecondClassroomDialog = true
                        else viewModel.openDetail(DetailRoute.SecondClassroomLogin)
                    },
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    color = colors.outlineVariant.copy(alpha = 0.65f),
                )
                AccountRow(
                    icon = Icons.Rounded.Apartment,
                    accent = Accent.TEAL,
                    title = "智慧校园(宿舍外出报备、换识别人脸)",
                    subtitle = if (dorm.isBound) {
                        if (dorm.sessionExpired) {
                            "登录状态已失效，点击重新验证"
                        } else {
                            listOfNotNull(
                                dorm.session?.personName?.takeIf { it.isNotBlank() },
                                dorm.session?.account?.takeIf { it.isNotBlank() },
                                if (dorm.loaded) "外出报备 ${dorm.totalCount} 条" else "已绑定，点击进入宿舍外出报备",
                            ).joinToString(" · ").ifBlank { "已绑定" }
                        }
                    } else {
                        "未绑定，绑定后可办理宿舍外出报备（换识别人脸待接入）"
                    },
                    actionLabel = if (dorm.isBound) "退出" else "去绑定",
                    actionIsDestructive = dorm.isBound,
                    onRowClick = {
                        if (dorm.isBound) viewModel.openDetail(DetailRoute.DormLeave)
                        else viewModel.openDetail(DetailRoute.DormLogin)
                    },
                    onAction = {
                        if (dorm.isBound) showLogoutDormDialog = true
                        else viewModel.openDetail(DetailRoute.DormLogin)
                    },
                )
            }
        }
        item {
            SectionHeader(title = "校园工具与统计", modifier = Modifier.padding(top = 4.dp))
        }
        item {
            CampusCard {
                MenuRow(
                    icon = Icons.Rounded.BarChart,
                    accent = Accent.INDIGO,
                    title = "消费统计",
                    subtitle = "汇总趣智生活与一卡通账单，查看趋势、分类与预算",
                    trailingText = "看板",
                    onClick = { viewModel.openDetail(DetailRoute.SpendingStats) },
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    color = colors.outlineVariant.copy(alpha = 0.65f),
                )
                MenuRow(
                    icon = Icons.Rounded.Flag,
                    accent = Accent.GREEN,
                    title = "每月借阅目标",
                    subtitle = if (state.library.goalIncludeUnreturned) {
                        "统计口径：含当前已借未还（续借只计 1 次）"
                    } else {
                        "统计口径：仅本月已归还图书，不含当前未还（续借只计 1 次）"
                    },
                    trailingText = "${state.library.monthlyBorrowGoal} 本",
                    onClick = { showLibraryGoalDialog = true },
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    color = colors.outlineVariant.copy(alpha = 0.65f),
                )
                MenuRow(
                    icon = Icons.Rounded.Apartment,
                    accent = Accent.TEAL,
                    title = "宿舍外出报备",
                    subtitle = if (dorm.isBound) {
                        "外出报备提交、请假记录与销假（换识别人脸预留入口）"
                    } else {
                        "低频校园服务，绑定智慧校园账号后使用"
                    },
                    trailingText = if (dorm.isBound) "进入" else "去绑定",
                    onClick = {
                        if (dorm.isBound) viewModel.openDetail(DetailRoute.DormLeave)
                        else viewModel.openDetail(DetailRoute.DormLogin)
                    },
                )
            }
        }
        item {
            SectionHeader(title = "提醒与外观", modifier = Modifier.padding(top = 4.dp))
        }
        item {
            CampusCard {
                MenuRow(
                    icon = Icons.Rounded.Notifications,
                    accent = Accent.ORANGE,
                    title = "提醒与通知",
                    subtitle = buildList {
                        if (state.reminders.classReminderEnabled) {
                            add(
                                if (state.reminders.classReminderMode == ClassReminderMode.SINGLE) {
                                    "上课提前 ${ReminderPlanner.formatClassLead(state.reminders.classLeadMinutes)}"
                                } else {
                                    "上课提醒 ${state.reminders.classLeadOffsetsMinutes.size} 次"
                                },
                            )
                        }
                        if (state.reminders.deviceReminderEnabled) add("设备结束提醒")
                        if (state.reminders.lowBalanceReminderEnabled) {
                            add("一卡通低于 ¥${state.reminders.lowBalanceThresholdYuan}")
                        }
                    }.joinToString(" · ").ifBlank { "全部关闭" },
                    trailingText = "设置",
                    onClick = { viewModel.openDetail(DetailRoute.Alerts) },
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    color = colors.outlineVariant.copy(alpha = 0.65f),
                )
                MenuRow(
                    icon = Icons.Rounded.Palette,
                    accent = Accent.PURPLE,
                    title = "外观与个性化",
                    subtitle = "深浅模式、主题配色、背景照片、液态玻璃与课表外观",
                    trailingText = state.appearance.palette.label,
                    onClick = { viewModel.openDetail(DetailRoute.Personalization) },
                )
            }
        }
        item {
            SectionHeader(title = "应用与关于", modifier = Modifier.padding(top = 4.dp))
        }
        item {
            CampusCard {
                MenuRow(
                    icon = Icons.Rounded.Backup,
                    accent = Accent.BLUE,
                    title = "配置备份与导入",
                    subtitle = "导出或恢复主题外观、自定义作息、设备备注与提醒（不含密码）",
                    trailingText = "备份",
                    onClick = { showConfigBackupDialog = true },
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    color = colors.outlineVariant.copy(alpha = 0.65f),
                )
                MenuRow(
                    icon = Icons.Rounded.SystemUpdate,
                    accent = Accent.GREEN,
                    title = "在线更新",
                    subtitle = when {
                        state.appUpdate.checking -> "正在检查更新（优先蒲公英，失败自动切换 GitHub）…"
                        state.appUpdate.info?.hasUpdate == true ->
                            "发现新版本 v${state.appUpdate.info.latestVersionName}（${state.appUpdate.info.source.label}）"
                        state.appUpdate.info != null ->
                            "已是最新 v${BuildConfig.VERSION_NAME}（来源：${state.appUpdate.info.source.label}）"
                        !state.appUpdate.error.isNullOrBlank() -> "上次检查失败，点击重试"
                        else -> "优先蒲公英更新源，连接失败自动切换 GitHub 源"
                    },
                    trailingText = when {
                        state.appUpdate.checking -> "检查中"
                        state.appUpdate.info?.hasUpdate == true -> "v${state.appUpdate.info.latestVersionName}"
                        else -> "检查更新"
                    },
                    onClick = { viewModel.checkForAppUpdate(manual = true) },
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    color = colors.outlineVariant.copy(alpha = 0.65f),
                )
                MenuRow(
                    icon = Icons.Rounded.Info,
                    accent = Accent.TEAL,
                    title = "关于与数据说明",
                    subtitle = "版本信息、数据来源与安全说明",
                    trailingText = "v${BuildConfig.VERSION_NAME}",
                    onClick = { showAboutDialog = true },
                )
            }
        }
        item {
            InfoNote("本应用为第三方工具，与趣智校园、喜鹊儿官方均无隶属关系。账号凭据使用系统 Keystore 加密保存在本机，仅用于向对应官方服务登录与续期；生活和课表数据直接请求对应服务，接口可能随官方更新而变化。")
        }
        item {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "SLU 校园通 · 生活与课表",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "在线版 ${BuildConfig.VERSION_NAME} · 课表、生活、图书馆、教务只读与第二课堂",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant.copy(alpha = 0.8f),
                )
            }
        }
    }

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        modifier = Modifier.size(36.dp),
                        shape = RoundedCornerShape(11.dp),
                        color = colors.primary,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.School,
                                contentDescription = null,
                                tint = colors.onPrimary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("SLU 校园通")
                }
            },
            text = {
                Column {
                    Text(
                        text = "在线版 ${BuildConfig.VERSION_NAME} · 生活、一卡通与课表",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.primary,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "已接入趣智校园（洗澡、喝水、洗衣、吹风、蓝牙热水器、项目钱包余额、账单与充值）、智慧校园一卡通（余额查询、充值、账单统计与低余额提醒）、喜鹊儿（课表同步、实时空教室、全校教师课表及成绩/考试/校历/培养方案查询，全面支持本地离线缓存兜底）、图书馆、第二课堂（成绩统计、活动/组织/公告、综合测评与奖项在线申报管理）以及智慧校园宿舍外出报备，并支持蒲公英优先、GitHub 备用自动在线更新。",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "趣智校园与喜鹊儿账号凭据使用 Android Keystore 加密存储；一卡通密码不保存，仅保存学校下发的登录令牌。本应用不是官方客户端，充值由学校官方支付页面完成，到账以学校系统为准。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showAboutDialog = false }) { Text("知道了") }
            },
        )
    }
    if (showLogoutQzxyDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutQzxyDialog = false },
            title = { Text("退出趣智校园登录？") },
            text = { Text("退出后，本机保存的趣智校园登录凭据、余额、账单与已绑定的洗澡/喝水/洗衣/吹风设备都会被清除，需要重新登录并扫码绑定。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLogoutQzxyDialog = false
                        viewModel.logoutQzxy()
                    },
                ) {
                    Text(text = "退出", color = colors.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutQzxyDialog = false }) { Text("取消") }
            },
        )
    }
    if (showLogoutYktDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutYktDialog = false },
            title = { Text("退出一卡通登录？") },
            text = { Text("退出后将清除本机保存的一卡通登录令牌和余额缓存，趣智校园与喜鹊儿登录不受影响。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLogoutYktDialog = false
                        viewModel.logoutYkt()
                    },
                ) {
                    Text(text = "退出", color = colors.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutYktDialog = false }) { Text("取消") }
            },
        )
    }
    if (showLibraryGoalDialog) {
        LibraryMonthlyGoalDialog(
            currentGoal = state.library.monthlyBorrowGoal,
            includeUnreturned = state.library.goalIncludeUnreturned,
            onSave = { goal, includeUnreturned ->
                showLibraryGoalDialog = false
                if (goal != state.library.monthlyBorrowGoal) viewModel.setLibraryMonthlyGoal(goal)
                if (includeUnreturned != state.library.goalIncludeUnreturned) {
                    viewModel.setLibraryGoalIncludeUnreturned(includeUnreturned)
                }
            },
            onDismiss = { showLibraryGoalDialog = false },
        )
    }
    if (showConfigBackupDialog) {
        ConfigBackupDialog(
            state = state,
            viewModel = viewModel,
            onDismiss = { showConfigBackupDialog = false },
        )
    }
    if (showLogoutXqeDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutXqeDialog = false },
            title = { Text("解除喜鹊儿绑定？") },
            text = { Text("解除后，本机保存的喜鹊儿账号凭据、学期列表与课表缓存都会被清除。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLogoutXqeDialog = false
                        viewModel.logoutXqe()
                    },
                ) {
                    Text(text = "解除绑定", color = colors.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutXqeDialog = false }) { Text("取消") }
            },
        )
    }
    if (showLogoutLibraryDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutLibraryDialog = false },
            title = { Text("退出图书馆登录？") },
            text = { Text("将清除本机加密保存的图书馆账号与密码、清理内存登录会话，并取消本机图书到期提醒；不会影响其他服务。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLogoutLibraryDialog = false
                        viewModel.logoutLibrary()
                    },
                ) {
                    Text(text = "退出登录", color = colors.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutLibraryDialog = false }) { Text("取消") }
            },
        )
    }
    if (showLogoutSecondClassroomDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutSecondClassroomDialog = false },
            title = { Text("退出第二课堂登录？") },
            text = { Text("将清除本机加密保存的第二课堂登录令牌，不影响喜鹊儿、趣智校园、一卡通或图书馆账号。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLogoutSecondClassroomDialog = false
                        viewModel.logoutSecondClassroom()
                    },
                ) {
                    Text(text = "退出登录", color = colors.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutSecondClassroomDialog = false }) { Text("取消") }
            },
        )
    }
    if (showLogoutDormDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDormDialog = false },
            title = { Text("退出智慧校园绑定？") },
            text = { Text("将清除本机加密保存的智慧校园（宿舍外出报备、换识别人脸）账号凭据与离线缓存，不影响其他校园服务。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLogoutDormDialog = false
                        viewModel.logoutDorm()
                    },
                ) {
                    Text(text = "退出绑定", color = colors.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutDormDialog = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun ProfileHeroCard(
    displayName: String,
    subtitle: String,
    boundServices: Int,
    deviceCount: Int,
) {
    val white = Color.White
    HeroCardContainer(gradient = heroProfileGradient()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                modifier = Modifier.size(62.dp),
                shape = CircleShape,
                color = white.copy(alpha = 0.18f),
                border = BorderStroke(1.dp, white.copy(alpha = 0.28f)),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = displayName.take(1),
                        style = MaterialTheme.typography.headlineSmall.copy(fontSize = 25.sp),
                        color = white,
                    )
                }
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.headlineSmall.copy(fontSize = 22.sp),
                    color = white,
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = white.copy(alpha = 0.86f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(modifier = Modifier.height(18.dp))
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = white.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, white.copy(alpha = 0.18f)),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProfileStat("已绑定服务", "$boundServices/6", Modifier.weight(1f))
                ProfileStat("已绑定设备", deviceCount.toString(), Modifier.weight(1f))
                ProfileStat("服务状态", if (boundServices > 0) "在线" else "待绑定", Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ProfileStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = 20.sp,
                fontFeatureSettings = "tnum",
            ),
            color = Color.White,
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.82f),
        )
    }
}

@Composable
private fun AccountRow(
    icon: ImageVector,
    accent: Accent,
    title: String,
    subtitle: String,
    actionLabel: String,
    actionIsDestructive: Boolean,
    onAction: () -> Unit,
    onRowClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onRowClick != null) Modifier.clickable(onClick = onRowClick) else Modifier)
            .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AccentIconBox(icon = icon, accent = accent, size = 42.dp, iconSize = 21.dp)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TextButton(onClick = onAction) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelMedium,
                color = if (actionIsDestructive) colors.error else colors.primary,
            )
        }
    }
}

@Composable
private fun MenuRow(
    icon: ImageVector,
    accent: Accent,
    title: String,
    subtitle: String,
    trailingText: String? = null,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AccentIconBox(icon = icon, accent = accent, size = 40.dp, iconSize = 20.dp)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        if (trailingText != null) {
            Text(
                text = trailingText,
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.width(4.dp))
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = colors.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun ThemeModeDialog(
    currentMode: ThemeMode,
    onSelect: (ThemeMode) -> Unit,
    onDismiss: () -> Unit,
) {
    val descriptions = mapOf(
        ThemeMode.SYSTEM to "跟随手机系统的深色模式设置",
        ThemeMode.LIGHT to "始终使用浅色界面",
        ThemeMode.DARK to "始终使用深色界面",
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("外观模式") },
        text = {
            Column {
                ThemeMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelect(mode) }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = currentMode == mode,
                            onClick = { onSelect(mode) },
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(text = mode.label, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = descriptions.getValue(mode),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("完成") }
        },
    )
}
