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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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
import com.slu.campus.ui.components.SectionHeader

@Composable
fun AlertsScreen(
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val context = LocalContext.current
    val settings = state.reminders
    val xqe = state.xqe
    var notificationsEnabled by remember { mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled()) }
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
                InfoNote("系统通知权限已开启。以下提醒都由本机定时触发，点击通知可直接跳转对应页面。")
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
                            text = "提前时间",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ReminderPlanner.CLASS_LEAD_OPTIONS.forEach { minutes ->
                                ChoicePill(
                                    text = "$minutes 分钟",
                                    selected = settings.classLeadMinutes == minutes,
                                    onClick = { update(settings.copy(classLeadMinutes = minutes)) },
                                )
                            }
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
                title = "洗衣与吹风",
                supporting = "按套餐时长估算，实际结束以设备状态为准",
            )
            Spacer(modifier = Modifier.height(10.dp))
            CampusCard(contentPadding = PaddingValues(16.dp)) {
                SettingSwitchRow(
                    title = "设备预计结束提醒",
                    subtitle = "开始洗衣或吹风后，在预计结束时提醒打开 App 确认",
                    checked = settings.deviceReminderEnabled,
                    onCheckedChange = { checked ->
                        update(settings.copy(deviceReminderEnabled = checked), turningOn = checked)
                    },
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "提醒只是本地时间估算，不代表机器已停止或已结算；请以 App 内查询到的状态与扣费为准。提前结束或切换项目后会自动更新/取消。",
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
            Spacer(modifier = Modifier.height(14.dp))
            InfoNote("以上提醒均为本机功能：上课提醒需要已同步当前周课表并允许通知；设备提醒按套餐时长估算，实际状态以 App 内查询为准；低余额提醒需已登录一卡通并在刷新余额后检查。")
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
