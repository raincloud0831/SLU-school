package com.slu.campus.ui.screens

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.Apartment
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.FaceRetouchingNatural
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slu.campus.data.Accent
import com.slu.campus.online.DormApplyPayload
import com.slu.campus.online.DormDefaults
import com.slu.campus.online.DormLeaveRecord
import com.slu.campus.online.DormValidation
import com.slu.campus.online.formatCacheTimestamp
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.controllers.canWriteDorm
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.DetailRoute
import com.slu.campus.ui.DormLeaveUiState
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
import com.slu.campus.ui.components.StatusBadge
import com.slu.campus.ui.theme.accentColors
import com.slu.campus.ui.theme.heroTealBlueGradient
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DORM_DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
private val DORM_TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DormLeaveScreen(
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val dorm = state.dorm
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current

    var selectedTab by rememberSaveable(dorm.session?.account) { mutableIntStateOf(0) } // 0 = 发起报备, 1 = 我的记录
    val defaultWin = remember(dorm.session?.account) { DormValidation.defaultTimeWindow() }
    var selectedTypeId by rememberSaveable(dorm.session?.account) { mutableStateOf("") }
    var selectedCampusId by rememberSaveable(dorm.session?.account) { mutableStateOf("") }
    var startDate by rememberSaveable(dorm.session?.account) { mutableStateOf(defaultWin.startDate) }
    var startTime by rememberSaveable(dorm.session?.account) { mutableStateOf(defaultWin.startTime) }
    var endDate by rememberSaveable(dorm.session?.account) { mutableStateOf(defaultWin.endDate) }
    var endTime by rememberSaveable(dorm.session?.account) { mutableStateOf(defaultWin.endTime) }
    var reason by rememberSaveable(dorm.session?.account) { mutableStateOf("") }

    var showConfirmSubmit by remember(dorm.session?.account) { mutableStateOf(false) }
    var pendingCancelRecord by remember(dorm.session?.account) { mutableStateOf<DormLeaveRecord?>(null) }
    var pendingPassRecord by remember(dorm.session?.account) { mutableStateOf<DormLeaveRecord?>(null) }
    var showLogoutDialog by remember(dorm.session?.account) { mutableStateOf(false) }

    LaunchedEffect(dorm.isBound) {
        if (dorm.isBound && (!dorm.loaded || dorm.fromCache) && !dorm.overviewLoading) {
            viewModel.loadDormOverview(announce = false, force = false)
        }
    }

    // Default-select a sensible outing/report type once leaveTypes load.
    LaunchedEffect(dorm.leaveTypes) {
        if (selectedTypeId.isBlank() && dorm.leaveTypes.isNotEmpty()) {
            val preferred = dorm.leaveTypes.firstOrNull { it.typeName.contains("外出") }
                ?: dorm.leaveTypes.firstOrNull { it.typeName.contains("报备") }
                ?: dorm.leaveTypes.first()
            selectedTypeId = preferred.typeId
        }
    }
    LaunchedEffect(dorm.campuses, dorm.session?.campusId) {
        if (selectedCampusId.isBlank()) {
            selectedCampusId = dorm.campuses.firstOrNull()?.value
                ?: dorm.session?.campusId.orEmpty()
        }
    }

    val selectedType = dorm.leaveTypes.firstOrNull { it.typeId == selectedTypeId } ?: dorm.leaveTypes.firstOrNull()
    val selectedCampus = dorm.campuses.firstOrNull { it.value == selectedCampusId } ?: dorm.campuses.firstOrNull()

    fun openDatePicker(current: String, onPicked: (String) -> Unit) {
        val base = runCatching { LocalDate.parse(current, DORM_DATE_FMT) }.getOrElse { LocalDate.now() }
        val today = LocalDate.now()
        val maxDate = today.plusDays(DormDefaults.MAX_ADVANCE_DAYS)
        val dialog = DatePickerDialog(
            context,
            { _, year, month, day ->
                onPicked(String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, day))
            },
            base.year,
            base.monthValue - 1,
            base.dayOfMonth,
        )
        dialog.datePicker.minDate = today.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        dialog.datePicker.maxDate = maxDate.atTime(23, 59, 59).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        dialog.show()
    }

    fun openTimePicker(current: String, onPicked: (String) -> Unit) {
        val base = runCatching { LocalTime.parse(current, DORM_TIME_FMT) }.getOrElse { LocalTime.of(16, 10) }
        TimePickerDialog(
            context,
            { _, hour, minute ->
                onPicked(String.format(Locale.US, "%02d:%02d", hour, minute))
            },
            base.hour,
            base.minute,
            true,
        ).show()
    }

    DetailScaffold(
        title = "宿舍外出报备",
        onBack = viewModel::closeDetail,
        actions = {
            if (dorm.isBound) {
                IconButton(
                    enabled = !dorm.overviewLoading,
                    onClick = { viewModel.loadDormOverview(announce = true, force = true) },
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "刷新")
                }
                IconButton(onClick = { showLogoutDialog = true }) {
                    Icon(Icons.AutoMirrored.Rounded.ExitToApp, contentDescription = "退出账号")
                }
            }
        },
    ) {
        if (!dorm.isBound) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = PagePadding, vertical = 16.dp),
            ) {
                CampusCard {
                    EmptyState(
                        icon = Icons.Rounded.Apartment,
                        title = "尚未绑定智慧校园账号",
                        description = "绑定后可在线提交宿舍外出报备、查看请假记录与销假。",
                        actionLabel = "去绑定",
                        onAction = { viewModel.openDetail(DetailRoute.DormLogin) },
                    )
                }
            }
            return@DetailScaffold
        }

        val session = dorm.session!!
        val draftPayload = DormApplyPayload(
            leavingId = session.effectivePersonId,
            typeId = selectedType?.typeId.orEmpty(),
            typeName = selectedType?.typeName.orEmpty(),
            beginTime = DormValidation.formatDateTime(startDate, startTime),
            finishTime = DormValidation.formatDateTime(endDate, endTime),
            campusId = selectedCampus?.value ?: session.campusId,
            campusName = selectedCampus?.label ?: session.campusName,
            leavingReason = reason.trim(),
        )
        val liveValidationError = remember(
            draftPayload.leavingId,
            draftPayload.typeId,
            draftPayload.beginTime,
            draftPayload.finishTime,
            draftPayload.leavingReason,
        ) {
            if (draftPayload.leavingReason.isBlank()) null else DormValidation.validateApply(draftPayload)
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = PagePadding, end = PagePadding, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                DormHeroCard(dorm = dorm)
            }

            if (dorm.sessionExpired) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = colors.errorContainer.copy(alpha = 0.92f),
                        border = BorderStroke(1.dp, colors.error.copy(alpha = 0.35f)),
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
                                text = dorm.error ?: "智慧校园登录状态已失效，请重新验证。",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onErrorContainer,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { viewModel.openDetail(DetailRoute.DormLogin) }) {
                                Text("重新登录", color = colors.onErrorContainer, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            } else if (dorm.fromCache) {
                item {
                    val ts = formatCacheTimestamp(dorm.updatedAtMs)
                    val suffix = if (ts.isNotBlank()) "（更新于 $ts）" else ""
                    InfoNote("当前展示本地离线缓存$suffix，学校服务器恢复后点击右上角即可同步；提交与销假需联网。")
                }
            }
            if (!dorm.error.isNullOrBlank() && !dorm.sessionExpired) {
                item {
                    InfoNote(dorm.error)
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ChoicePill(
                        text = "发起报备",
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        leadingIcon = Icons.AutoMirrored.Rounded.Send,
                        modifier = Modifier.weight(1f),
                    )
                    ChoicePill(
                        text = "我的记录 (${dorm.totalCount})",
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        leadingIcon = Icons.AutoMirrored.Rounded.EventNote,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (dorm.overviewLoading && !dorm.loaded) {
                item {
                    CampusCard(contentPadding = PaddingValues(16.dp)) {
                        LoadingRow("正在同步宿舍外出报备信息…")
                    }
                }
            }

            if (selectedTab == 0) {
                item {
                    CampusCard(contentPadding = PaddingValues(16.dp)) {
                        // 1. Leave / Outing Type
                        RequiredFieldLabel(
                            text = "报备 / 请假类型",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.onSurface,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        if (dorm.leaveTypes.isEmpty()) {
                            Text(
                                text = "暂未加载到可选类型，请点击右上角刷新",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        } else {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                dorm.leaveTypes.forEach { item ->
                                    ChoicePill(
                                        text = item.typeName,
                                        selected = selectedType?.typeId == item.typeId,
                                        onClick = {
                                            selectedTypeId = item.typeId
                                            viewModel.clearDormActionError()
                                        },
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                        Spacer(modifier = Modifier.height(14.dp))

                        // 2. Quick Time Presets
                        Text(
                            text = "快捷时间",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            QuickPresetChip("今日 16:10–20:30") {
                                val todayStr = LocalDate.now().format(DORM_DATE_FMT)
                                val now = LocalDateTime.now()
                                val startT = if (now.hour < 16 || (now.hour == 16 && now.minute <= 10)) {
                                    "16:10"
                                } else {
                                    now.plusMinutes(2).toLocalTime().format(DORM_TIME_FMT)
                                }
                                startDate = todayStr
                                startTime = startT
                                endDate = todayStr
                                endTime = if (startT < "20:30") "20:30" else "23:59"
                            }
                            QuickPresetChip("现在–今晚 22:00") {
                                val now = LocalDateTime.now().plusMinutes(2)
                                val todayStr = now.toLocalDate().format(DORM_DATE_FMT)
                                val startT = now.toLocalTime().format(DORM_TIME_FMT)
                                startDate = todayStr
                                startTime = startT
                                endDate = todayStr
                                endTime = if (startT < "22:00") "22:00" else "23:59"
                            }
                            QuickPresetChip("明日 08:00–20:30") {
                                val tomorrowStr = LocalDate.now().plusDays(1).format(DORM_DATE_FMT)
                                startDate = tomorrowStr
                                startTime = "08:00"
                                endDate = tomorrowStr
                                endTime = "20:30"
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // 3. Start Date & Time
                        RequiredFieldLabel(
                            text = "开始时间",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.onSurface,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            PickerChipBox(
                                icon = Icons.Rounded.CalendarMonth,
                                text = startDate,
                                modifier = Modifier.weight(1.2f),
                                onClick = { openDatePicker(startDate) { startDate = it } },
                            )
                            PickerChipBox(
                                icon = Icons.Rounded.AccessTime,
                                text = startTime,
                                modifier = Modifier.weight(1f),
                                onClick = { openTimePicker(startTime) { startTime = it } },
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // 4. End Date & Time
                        RequiredFieldLabel(
                            text = "结束时间",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.onSurface,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            PickerChipBox(
                                icon = Icons.Rounded.CalendarMonth,
                                text = endDate,
                                modifier = Modifier.weight(1.2f),
                                onClick = { openDatePicker(endDate) { endDate = it } },
                            )
                            PickerChipBox(
                                icon = Icons.Rounded.AccessTime,
                                text = endTime,
                                modifier = Modifier.weight(1f),
                                onClick = { openTimePicker(endTime) { endTime = it } },
                            )
                        }

                        // 5. Campus selector
                        if (dorm.campuses.isNotEmpty() || session.campusName.isNotBlank()) {
                            Spacer(modifier = Modifier.height(14.dp))
                            RequiredFieldLabel(
                                text = "通行校区",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.onSurface,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            if (dorm.campuses.isNotEmpty()) {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    dorm.campuses.forEach { campus ->
                                        ChoicePill(
                                            text = campus.label,
                                            selected = selectedCampus?.value == campus.value,
                                            onClick = { selectedCampusId = campus.value },
                                            leadingIcon = Icons.Rounded.Place,
                                        )
                                    }
                                }
                            } else {
                                Text(
                                    text = session.campusName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.onSurface,
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RequiredFieldLabel(
                                text = "外出 / 请假事由",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "${reason.length}/${DormDefaults.MAX_REASON_LENGTH}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (reason.length > DormDefaults.MAX_REASON_LENGTH) colors.error else colors.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = reason,
                            onValueChange = { next ->
                                if (next.length <= DormDefaults.MAX_REASON_LENGTH) {
                                    reason = next
                                    viewModel.clearDormActionError()
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("例如：外出就医、参加校外活动、节假日离校等") },
                            minLines = 2,
                            maxLines = 4,
                            enabled = !dorm.submitting,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = colors.surface.copy(alpha = 0.92f),
                                unfocusedContainerColor = colors.surface.copy(alpha = 0.78f),
                            ),
                        )

                        val shownError = liveValidationError ?: dorm.actionError
                        if (!shownError.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = shownError,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.error,
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                        if (dorm.submitting) {
                            LoadingRow("正在提交外出报备…")
                        } else {
                            PrimaryActionButton(
                                text = "提交外出报备",
                                leadingIcon = Icons.AutoMirrored.Rounded.Send,
                                enabled = selectedType != null &&
                                    reason.trim().isNotBlank() &&
                                    liveValidationError == null &&
                                    dorm.canWriteDorm,
                                onClick = { showConfirmSubmit = true },
                            )
                        }
                    }
                }
                item {
                    InfoNote("已动态读取学校后台全部启用报备类型，提交后将进入辅导员与宿舍考勤审批流；审批状态以学校平台为准。")
                }
            } else {
                if (dorm.records.isEmpty() && !dorm.overviewLoading) {
                    item {
                        CampusCard {
                            EmptyState(
                                icon = Icons.AutoMirrored.Rounded.EventNote,
                                title = "近期暂无外出 / 请假记录",
                                description = "有外出或离校需求时，可切换到「发起报备」在线提交。",
                                actionLabel = "去发起报备",
                                onAction = { selectedTab = 0 },
                            )
                        }
                    }
                } else {
                    items(
                        items = dorm.records,
                        key = { it.id.ifBlank { "${it.flowId}_${it.beginTime}_${it.leavingReason}" } },
                    ) { record ->
                        DormRecordCard(
                            record = record,
                            busy = dorm.actingRecordId == record.id,
                            canAct = dorm.canWriteDorm,
                            onCancel = { pendingCancelRecord = record },
                            onRequestPass = { pendingPassRecord = record },
                        )
                    }
                    if (dorm.hasMoreRecords && (dorm.canWriteDorm || dorm.loadingMore)) {
                        item {
                            if (dorm.loadingMore) {
                                LoadingRow("正在加载更多记录…")
                            } else {
                                OutlinedButton(
                                    onClick = viewModel::loadMoreDormRecords,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                ) {
                                    Text("加载更多记录")
                                }
                            }
                        }
                    }
                }
            }

            // Reserved unobtrusive secondary entry for 换识别人脸 (rlcj.ahzhuke.cn)
            item {
                CampusCard(contentPadding = PaddingValues(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AccentIconBox(
                            icon = Icons.Rounded.FaceRetouchingNatural,
                            accent = Accent.INDIGO,
                            size = 38.dp,
                            iconSize = 20.dp,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "换识别人脸",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.onSurface,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "共用当前智慧校园账号（rlcj.ahzhuke.cn），接口补全后可在此直接更换门禁识别人脸",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        StatusBadge(
                            text = "待接入",
                            containerColor = colors.surfaceContainerHighest,
                            contentColor = colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    if (showConfirmSubmit && selectedType != null) {
        AlertDialog(
            onDismissRequest = { if (!dorm.submitting) showConfirmSubmit = false },
            title = { Text("确认提交外出报备？") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("将真实提交至学校宿舍考勤平台（sskq.ahzhuke.cn），请核对以下信息：", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    Text("类型：${selectedType.typeName}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text("开始：$startDate $startTime", style = MaterialTheme.typography.bodyMedium)
                    Text("结束：$endDate $endTime", style = MaterialTheme.typography.bodyMedium)
                    val campusLabel = selectedCampus?.label ?: dorm.session?.campusName.orEmpty()
                    if (campusLabel.isNotBlank()) {
                        Text("校区：$campusLabel", style = MaterialTheme.typography.bodyMedium)
                    }
                    Text("事由：${reason.trim()}", style = MaterialTheme.typography.bodyMedium)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !dorm.submitting,
                    onClick = {
                        showConfirmSubmit = false
                        viewModel.submitDormLeaveApply(
                            typeId = selectedType.typeId,
                            typeName = selectedType.typeName,
                            startDate = startDate,
                            startTime = startTime,
                            endDate = endDate,
                            endTime = endTime,
                            campusId = selectedCampus?.value ?: dorm.session?.campusId.orEmpty(),
                            campusName = selectedCampus?.label ?: dorm.session?.campusName.orEmpty(),
                            reason = reason.trim(),
                            onSubmitted = {
                                reason = ""
                                selectedTab = 1
                            },
                        )
                    },
                ) {
                    Text("确认提交", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmSubmit = false }) { Text("再检查一下") }
            },
        )
    }

    pendingCancelRecord?.let { rec ->
        AlertDialog(
            onDismissRequest = { pendingCancelRecord = null },
            title = { Text("确认销假？") },
            text = {
                Text("将对「${rec.typeName.ifBlank { "外出报备" }}（${DormValidation.displayTime(rec.beginTime)} ~ ${DormValidation.displayTime(rec.finishTime)}）」提交销假申请。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val id = rec.id
                        pendingCancelRecord = null
                        viewModel.cancelDormLeave(id)
                    },
                ) {
                    Text("确认销假", color = colors.error, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingCancelRecord = null }) { Text("取消") }
            },
        )
    }

    pendingPassRecord?.let { rec ->
        AlertDialog(
            onDismissRequest = { pendingPassRecord = null },
            title = { Text("刷新门禁通行权限？") },
            text = { Text("将请求学校平台重新下发该报备单的门禁通行权限，请勿频繁操作。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        val id = rec.id
                        pendingPassRecord = null
                        viewModel.requestDormPass(id)
                    },
                ) {
                    Text("确认刷新", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingPassRecord = null }) { Text("取消") }
            },
        )
    }

    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            title = { Text("退出智慧校园绑定？") },
            text = { Text("将清除本机加密保存的智慧校园账号凭据与离线报备缓存，不影响趣智校园、一卡通、喜鹊儿、图书馆与第二课堂。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLogoutDialog = false
                        viewModel.logoutDorm()
                    },
                ) {
                    Text("退出绑定", color = colors.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutDialog = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun DormHeroCard(dorm: DormLeaveUiState) {
    val session = dorm.session ?: return
    val white = Color.White
    HeroCardContainer(gradient = heroTealBlueGradient()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                modifier = Modifier.size(44.dp),
                shape = RoundedCornerShape(14.dp),
                color = white.copy(alpha = 0.2f),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Apartment,
                    contentDescription = null,
                    tint = white,
                    modifier = Modifier.padding(10.dp),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = session.personName.ifBlank { session.account },
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = white,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = listOfNotNull(
                        session.shortClassName.takeIf { it.isNotBlank() },
                        session.campusName.takeIf { it.isNotBlank() },
                    ).joinToString(" · ").ifBlank { session.schoolName },
                    style = MaterialTheme.typography.bodySmall,
                    color = white.copy(alpha = 0.88f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        val latest = dorm.latestRecord
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = white.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, white.copy(alpha = 0.18f)),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (latest != null) {
                            "最近一条：${latest.typeName.ifBlank { "外出报备" }} · ${latest.statusLabel}"
                        } else {
                            "近期暂无进行中的外出 / 请假"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = white,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (latest != null && latest.beginTime.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "${DormValidation.displayTime(latest.beginTime)} ~ ${DormValidation.displayTime(latest.finishTime)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = white.copy(alpha = 0.85f),
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "${dorm.totalCount} 条",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 18.sp),
                        color = white,
                    )
                    Text(
                        text = when {
                            dorm.sessionExpired -> "需重登"
                            dorm.fromCache -> "离线缓存"
                            else -> "在线"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = white.copy(alpha = 0.82f),
                    )
                }
            }
        }
    }
}

@Composable
private fun DormRecordCard(
    record: DormLeaveRecord,
    busy: Boolean,
    canAct: Boolean,
    onCancel: () -> Unit,
    onRequestPass: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val (badgeBg, badgeFg) = when (record.flowState) {
        0 -> accentColors(Accent.ORANGE).let { it.container to it.content }
        1 -> accentColors(Accent.GREEN).let { it.container to it.content }
        2 -> colors.errorContainer to colors.onErrorContainer
        else -> colors.surfaceContainerHighest to colors.onSurfaceVariant
    }

    CampusCard(contentPadding = PaddingValues(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = record.typeName.ifBlank { "外出报备" },
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            StatusBadge(text = record.statusLabel, containerColor = badgeBg, contentColor = badgeFg, showDot = true)
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "${DormValidation.displayTime(record.beginTime)}  至  ${DormValidation.displayTime(record.finishTime)}",
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = colors.onSurface,
        )
        if (record.leavingReason.isNotBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "事由：${record.leavingReason}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
        val meta = listOfNotNull(
            record.campusName.takeIf { it.isNotBlank() },
            record.flowId.takeIf { it.isNotBlank() }?.let { "单号 $it" },
            record.authorityLabel.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
        if (meta.isNotBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = meta,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant.copy(alpha = 0.85f),
            )
        }
        if (record.canCancel || record.canRequestPass) {
            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            ) {
                if (record.canRequestPass) {
                    FilledTonalButton(
                        enabled = canAct && !busy,
                        onClick = onRequestPass,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Text("刷新门禁", style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (record.canCancel) {
                    FilledTonalButton(
                        enabled = canAct && !busy,
                        onClick = onCancel,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = colors.errorContainer.copy(alpha = 0.72f),
                            contentColor = colors.onErrorContainer,
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Text(if (busy) "处理中…" else "销假", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickPresetChip(
    label: String,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = colors.surfaceContainerHigh,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.7f)),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurface,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun PickerChipBox(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.8f)),
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = colors.onSurface,
                maxLines = 1,
            )
        }
    }
}
