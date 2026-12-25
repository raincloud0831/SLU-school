package com.slu.campus.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.slu.campus.data.ClassReminderMode
import com.slu.campus.data.ReminderPlanner
import com.slu.campus.data.ReminderSettings
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.components.CampusCard
import com.slu.campus.ui.components.CampusMotion
import com.slu.campus.ui.components.ChoicePill
import com.slu.campus.ui.components.DetailScaffold
import com.slu.campus.ui.components.InfoNote
import com.slu.campus.ui.components.PagePadding
import com.slu.campus.ui.components.PrimaryActionButton
import com.slu.campus.ui.components.SecondaryActionButton
import com.slu.campus.ui.components.SectionHeader
import com.slu.campus.widget.LibraryReminderScheduler
import com.slu.campus.widget.KeepAliveHelper
import com.slu.campus.widget.ReminderNotifications
import com.slu.campus.widget.ReminderScheduler

@Composable
fun AlertsScreen(
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val context = LocalContext.current
    val settings = state.reminders
    val xqe = state.xqe
    var notificationsEnabled by remember { mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled()) }
    var exactAlarmAllowed by remember { mutableStateOf(ReminderNotifications.canScheduleExactAlarms(context)) }
    var batteryOptimizationIgnored by remember { mutableStateOf(KeepAliveHelper.isIgnoringBatteryOptimizations(context)) }
    var customSingleInput by remember(settings.classLeadMinutes) { mutableStateOf(settings.classLeadMinutes.toString()) }
    var customMultiInput by remember { mutableStateOf("") }
    var customMultiInvalid by remember { mutableStateOf(false) }
    var refreshTick by remember { mutableIntStateOf(0) }
    val scheduleSnapshot = remember(
        refreshTick,
        settings,
        xqe.week,
        xqe.currentWeek,
        state.qzxy.washer.ownStatus,
        state.qzxy.hairdryer.order,
    ) {
        ReminderScheduler.loadScheduleSnapshot(context)
    }
    val cachedLibraryCount = remember(refreshTick, state.library.loans) {
        maxOf(state.library.loans.size, LibraryReminderScheduler.loadCachedLoans(context).size)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        if (!granted && !notificationsEnabled) {
            viewModel.notify("通知权限未开启，提醒暂时不会弹出；可在系统设置中为本应用开启通知")
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
                exactAlarmAllowed = ReminderNotifications.canScheduleExactAlarms(context)
                batteryOptimizationIgnored = KeepAliveHelper.isIgnoringBatteryOptimizations(context)
                refreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun openNotificationSettings() {
        runCatching {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
            }
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { viewModel.notify("无法打开系统通知设置") }
    }

    fun openExactAlarmSettings() {
        runCatching {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
            }
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { viewModel.notify("无法打开精确闹钟设置，请在系统应用权限中手动允许") }
    }

    fun requestPermission() {
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !granted) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            openNotificationSettings()
        }
    }

    fun update(next: ReminderSettings, turningOn: Boolean = false) {
        if (turningOn) requestPermission()
        viewModel.updateReminderSettings(next)
    }

    fun applySingleLead() {
        val minutes = customSingleInput.trim().toIntOrNull()
        if (minutes == null || minutes !in ReminderPlanner.MIN_CLASS_LEAD_MINUTES..ReminderPlanner.MAX_CLASS_LEAD_MINUTES) {
            viewModel.notify("请输入 1–1440 之间的提前分钟数")
            return
        }
        update(settings.copy(classLeadMinutes = minutes, classReminderOffsetsMinutes = emptyList()))
    }

    fun updateMultipleOffsets(offsets: List<Int>) {
        val cleaned = ReminderPlanner.normalizeClassLeadOffsets(offsets)
        if (cleaned.isEmpty()) {
            viewModel.notify("多次提醒至少保留一个提前时间")
            return
        }
        update(
            settings.copy(
                classReminderMode = ClassReminderMode.MULTIPLE,
                classReminderOffsetsMinutes = cleaned,
            ),
        )
    }

    fun toggleMultipleOffset(minutes: Int) {
        val current = settings.classLeadOffsetsMinutes
        if (minutes in current) {
            if (current.size <= 1) {
                viewModel.notify("多次提醒至少保留一个提前时间")
            } else {
                updateMultipleOffsets(current - minutes)
            }
        } else if (current.size >= ReminderPlanner.MAX_CLASS_REMINDER_SLOTS) {
            viewModel.notify("最多设置 ${ReminderPlanner.MAX_CLASS_REMINDER_SLOTS} 个提醒时间")
        } else {
            updateMultipleOffsets(current + minutes)
        }
    }

    fun addCustomMultipleOffset() {
        val minutes = customMultiInput.trim().toIntOrNull()
        val current = settings.classLeadOffsetsMinutes
        when {
            minutes == null || minutes !in ReminderPlanner.MIN_CLASS_LEAD_MINUTES..ReminderPlanner.MAX_CLASS_LEAD_MINUTES -> {
                customMultiInvalid = true
                viewModel.notify("请输入 1–1440 之间的提前分钟数")
            }
            minutes in current -> {
                customMultiInvalid = false
                viewModel.notify("已包含提前 ${ReminderPlanner.formatClassLead(minutes)}的提醒")
            }
            current.size >= ReminderPlanner.MAX_CLASS_REMINDER_SLOTS -> {
                customMultiInvalid = false
                viewModel.notify("最多设置 ${ReminderPlanner.MAX_CLASS_REMINDER_SLOTS} 个提醒时间")
            }
            else -> {
                customMultiInvalid = false
                customMultiInput = ""
                updateMultipleOffsets(current + minutes)
            }
        }
    }

    DetailScaffold(title = "提醒与通知", onBack = viewModel::closeDetail) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = PagePadding)
                .padding(top = 8.dp, bottom = 28.dp),
        ) {
            if (!notificationsEnabled) {
                CampusCard(contentPadding = PaddingValues(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Notifications,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("系统通知未开启", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "提醒不会弹出。请允许本应用发送通知。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    PrimaryActionButton(
                        text = "开启通知权限",
                        onClick = ::requestPermission,
                        leadingIcon = Icons.Rounded.Notifications,
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
            } else {
                CampusCard(contentPadding = PaddingValues(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "本地通知通道已就绪",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = buildString {
                                    if (scheduleSnapshot.upcomingClassCount > 0) {
                                        append("本周已排期 ${scheduleSnapshot.upcomingClassCount} 次上课提醒")
                                        scheduleSnapshot.nextClassSummary?.let { append("（下一条：$it）") }
                                    } else {
                                        append("当前暂无待触发的上课提醒")
                                    }
                                    scheduleSnapshot.activeDeviceSummary?.let {
                                        append("\n进行中设备提醒：$it")
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    SecondaryActionButton(
                        text = "发送测试通知",
                        onClick = viewModel::sendTestNotification,
                        leadingIcon = Icons.Rounded.NotificationsActive,
                    )
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !exactAlarmAllowed) {
                Spacer(modifier = Modifier.height(10.dp))
                CampusCard(contentPadding = PaddingValues(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Alarm,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("未开启精确闹钟权限", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "开启后可保证上课与洗衣结束提醒按分钟准时送达，否则可能被系统延迟。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    SecondaryActionButton(
                        text = "前往开启精确闹钟",
                        onClick = ::openExactAlarmSettings,
                        leadingIcon = Icons.Rounded.Alarm,
                    )
                }
            }
            Spacer(modifier = Modifier.height(18.dp))

            SectionHeader(
                title = "后台保活与提醒可靠性",
                supporting = "前台常驻服务 + 系统闹钟 + 重启恢复",
            )
            Spacer(modifier = Modifier.height(10.dp))
            CampusCard(contentPadding = PaddingValues(16.dp)) {
                SettingSwitchRow(
                    title = "后台常驻保活服务",
                    subtitle = "划掉最近任务后仍尽量保持提醒进程；状态栏会有一条低优先级常驻通知",
                    checked = settings.backgroundKeepAliveEnabled,
                    onCheckedChange = { checked ->
                        update(settings.copy(backgroundKeepAliveEnabled = checked), turningOn = checked)
                    },
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (batteryOptimizationIgnored) {
                        "已允许忽略电池优化。建议同时在厂商的「自启动 / 后台运行」页面将本应用设为允许。"
                    } else {
                        "系统可能仍限制电池优化下的后台进程。请允许忽略电池优化，并在厂商的「自启动 / 后台管理」中允许本应用后台运行。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!exactAlarmAllowed && settings.backgroundKeepAliveEnabled) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "尚未开启精确闹钟权限：常驻服务若被系统清理，后台自动拉回可能被 Android 12+ 拦截。请开启上方的「精确闹钟」权限以提升恢复成功率。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "保活建议：${KeepAliveHelper.backgroundPolicyHint(context)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!batteryOptimizationIgnored) {
                    Spacer(modifier = Modifier.height(10.dp))
                    SecondaryActionButton(
                        text = "允许忽略电池优化",
                        onClick = {
                            if (!KeepAliveHelper.requestIgnoreBatteryOptimizations(context)) {
                                viewModel.notify("无法打开电池优化设置，请在系统应用设置中手动允许后台运行")
                            }
                        },
                        leadingIcon = Icons.Rounded.Alarm,
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                SecondaryActionButton(
                    text = "打开自启动 / 后台管理",
                    onClick = {
                        batteryOptimizationIgnored = KeepAliveHelper.isIgnoringBatteryOptimizations(context)
                        if (!KeepAliveHelper.openManufacturerBackgroundSettings(context)) {
                            viewModel.notify("无法打开厂商后台设置，请在系统应用设置中手动允许自启动与后台运行")
                        }
                    },
                    leadingIcon = Icons.Rounded.NotificationsActive,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "提示：手动在系统设置里「强行停止」应用后，Android 会清除闹钟并禁止应用自行恢复，需要再次打开本应用。部分厂商系统还需在最近任务中锁定本应用。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.height(18.dp))

            SectionHeader(
                title = "上课提醒",
                supporting = if (xqe.isBound) "按已同步的当前周课表提醒" else "绑定喜鹊儿并同步课表后生效",
            )
            Spacer(modifier = Modifier.height(10.dp))
            CampusCard(
                modifier = Modifier.animateContentSize(
                    animationSpec = tween(CampusMotion.STANDARD_MS, easing = CampusMotion.EaseOut),
                ),
                contentPadding = PaddingValues(16.dp),
            ) {
                SettingSwitchRow(
                    title = "课前提醒",
                    subtitle = "在课程开始前通过本地通知提醒",
                    checked = settings.classReminderEnabled,
                    onCheckedChange = { checked ->
                        update(settings.copy(classReminderEnabled = checked), turningOn = checked)
                    },
                )
                AnimatedVisibility(
                    visible = settings.classReminderEnabled,
                    enter = CampusMotion.expandVertical(),
                    exit = CampusMotion.shrinkVertical(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "提醒方式",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ClassReminderMode.entries.forEach { mode ->
                                ChoicePill(
                                    text = mode.label,
                                    selected = settings.classReminderMode == mode,
                                    onClick = {
                                        if (settings.classReminderMode != mode) {
                                            if (mode == ClassReminderMode.SINGLE) {
                                                update(
                                                    settings.copy(
                                                        classReminderMode = ClassReminderMode.SINGLE,
                                                        classReminderOffsetsMinutes = emptyList(),
                                                    ),
                                                )
                                            } else {
                                                updateMultipleOffsets(settings.classLeadOffsetsMinutes)
                                            }
                                        }
                                    },
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        if (settings.classReminderMode == ClassReminderMode.SINGLE) {
                            Text(
                                text = "单次提醒 · 提前时间",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ReminderPlanner.CLASS_SINGLE_PRESETS.forEach { minutes ->
                                    ChoicePill(
                                        text = ReminderPlanner.formatClassLead(minutes),
                                        selected = settings.classLeadMinutes == minutes,
                                        onClick = { update(settings.copy(classLeadMinutes = minutes)) },
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val singleValue = customSingleInput.trim().toIntOrNull()
                                val singleValid = singleValue != null && singleValue in ReminderPlanner.MIN_CLASS_LEAD_MINUTES..ReminderPlanner.MAX_CLASS_LEAD_MINUTES
                                OutlinedTextField(
                                    value = customSingleInput,
                                    onValueChange = { raw -> customSingleInput = raw.filter { it.isDigit() }.take(4) },
                                    modifier = Modifier.weight(1f),
                                    singleLine = true,
                                    isError = customSingleInput.isNotBlank() && !singleValid,
                                    label = { Text("自定义提前分钟（1–1440）") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                TextButton(enabled = singleValid, onClick = ::applySingleLead) {
                                    Text("应用")
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "当前：每节课提前 ${ReminderPlanner.formatClassLead(settings.classLeadMinutes)}提醒 1 次，可自由输入 1–1440 分钟。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Text(
                                text = "多次提醒 · 提前时间（可自由组合，最多 ${ReminderPlanner.MAX_CLASS_REMINDER_SLOTS} 个）",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ReminderPlanner.CLASS_MULTI_PRESETS.forEach { minutes ->
                                    ChoicePill(
                                        text = ReminderPlanner.formatClassLead(minutes),
                                        selected = minutes in settings.classLeadOffsetsMinutes,
                                        onClick = { toggleMultipleOffset(minutes) },
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = customMultiInput,
                                    onValueChange = { raw ->
                                        customMultiInput = raw.filter { it.isDigit() }.take(4)
                                        customMultiInvalid = false
                                    },
                                    modifier = Modifier.weight(1f),
                                    singleLine = true,
                                    isError = customMultiInvalid,
                                    label = { Text("自定义提前分钟（1–1440）") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                TextButton(
                                    enabled = customMultiInput.isNotBlank(),
                                    onClick = ::addCustomMultipleOffset,
                                ) {
                                    Text("添加")
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "已选 ${settings.classLeadOffsetsMinutes.size} 次：" +
                                    settings.classLeadOffsetsMinutes.joinToString("、") { ReminderPlanner.formatClassLead(it) } +
                                    "。每节课会在这些时间点分别提醒。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = when {
                                !xqe.isBound -> "尚未绑定喜鹊儿：绑定并同步课表后才会安排提醒。"
                                xqe.week == null -> "当前还没有已同步的周课表：打开课表或刷新成功后会安排提醒。"
                                xqe.week?.week != xqe.currentWeek -> "当前查看的不是本周课表：回到本周后会重新安排提醒。"
                                else -> "已为当前周剩余的课程安排提醒；打开 App 同步课表时会自动刷新。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(18.dp))

            SectionHeader(
                title = "洗衣、吹风与热水实时提醒",
                supporting = "进行中状态栏常驻实时倒计时 + 结束提醒",
            )
            Spacer(modifier = Modifier.height(10.dp))
            CampusCard(contentPadding = PaddingValues(16.dp)) {
                SettingSwitchRow(
                    title = "设备运行倒计时与结束提醒",
                    subtitle = "洗衣、吹风或热水进行中时在状态栏常驻计时，预计结束时响铃提醒",
                    checked = settings.deviceReminderEnabled,
                    onCheckedChange = { checked ->
                        update(settings.copy(deviceReminderEnabled = checked), turningOn = checked)
                    },
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "提醒基于套餐时长估算并在重启后自动保留，不代表机器已停止或已结算；请以 App 内查询到的状态与扣费为准。提前结束或退出账号后会自动清除状态栏通知。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.height(18.dp))

            SectionHeader(
                title = "一卡通余额提醒",
                supporting = "刷新校园一卡通余额时检查大钱包",
            )
            Spacer(modifier = Modifier.height(10.dp))
            CampusCard(
                modifier = Modifier.animateContentSize(
                    animationSpec = tween(CampusMotion.STANDARD_MS, easing = CampusMotion.EaseOut),
                ),
                contentPadding = PaddingValues(16.dp),
            ) {
                SettingSwitchRow(
                    title = "低余额提醒",
                    subtitle = "大钱包低于设定金额时每天最多提醒一次",
                    checked = settings.lowBalanceReminderEnabled,
                    onCheckedChange = { checked ->
                        update(settings.copy(lowBalanceReminderEnabled = checked), turningOn = checked)
                    },
                )
                AnimatedVisibility(
                    visible = settings.lowBalanceReminderEnabled,
                    enter = CampusMotion.expandVertical(),
                    exit = CampusMotion.shrinkVertical(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "余额低于",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ReminderPlanner.LOW_BALANCE_THRESHOLDS.forEach { threshold ->
                                ChoicePill(
                                    text = "¥$threshold",
                                    selected = settings.lowBalanceThresholdYuan == threshold,
                                    onClick = { update(settings.copy(lowBalanceThresholdYuan = threshold)) },
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = when {
                                !state.ykt.isLoggedIn -> "登录校园一卡通并刷新余额后开始检查。"
                                state.ykt.balance == null -> "登录后尚未获取到余额，刷新成功后会检查。"
                                else -> "会在每次余额刷新、充值到账核对后检查；同一天只提醒一次。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(18.dp))

            SectionHeader(
                title = "图书到期提醒",
                supporting = "每天上午 9 点左右检查最近一次同步的借阅",
            )
            Spacer(modifier = Modifier.height(10.dp))
            CampusCard(
                modifier = Modifier.animateContentSize(
                    animationSpec = tween(CampusMotion.STANDARD_MS, easing = CampusMotion.EaseOut),
                ),
                contentPadding = PaddingValues(16.dp),
            ) {
                SettingSwitchRow(
                    title = "借阅到期提醒",
                    subtitle = "图书即将到期或已超期时每天最多提醒一次",
                    checked = settings.libraryReminderEnabled,
                    onCheckedChange = { checked ->
                        update(settings.copy(libraryReminderEnabled = checked), turningOn = checked)
                    },
                )
                AnimatedVisibility(
                    visible = settings.libraryReminderEnabled,
                    enter = CampusMotion.expandVertical(),
                    exit = CampusMotion.shrinkVertical(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "提前天数",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ReminderPlanner.LIBRARY_LEAD_OPTIONS.forEach { days ->
                                ChoicePill(
                                    text = "$days 天",
                                    selected = settings.libraryLeadDays == days,
                                    onClick = { update(settings.copy(libraryLeadDays = days)) },
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = when {
                                !state.library.hasSavedSession -> "登录图书馆并同步借阅后生效；点击提醒可直达借阅页。"
                                cachedLibraryCount == 0 -> "当前未检测到在借图书；有借阅记录后会自动开启每日检查。"
                                else -> "已监听 $cachedLibraryCount 本在借图书的应还日期；无需后台联网即可在到期前提醒。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            InfoNote("以上提醒均为本机定时、重启自动恢复，并由后台常驻保活服务尽量维持：上课提醒支持任意单次或多次提前时间，设备提醒按套餐时长估算，用水结束会提示实际消费，低余额与图书到期提醒均每日去重。")
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
