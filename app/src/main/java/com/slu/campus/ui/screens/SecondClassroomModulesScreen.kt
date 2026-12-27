package com.slu.campus.ui.screens

import android.app.DatePickerDialog
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slu.campus.data.Accent
import com.slu.campus.online.EvaluateApplyPayload
import com.slu.campus.online.EvaluateAttachment
import com.slu.campus.online.SecondClassroomActivity
import com.slu.campus.online.SecondClassroomDeclareDetail
import com.slu.campus.online.SecondClassroomDefaults
import com.slu.campus.online.SecondClassroomDraftAttachment
import com.slu.campus.online.formatSecondClassroomScore
import com.slu.campus.online.formatSecondClassroomTotalScore
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.DetailRoute
import com.slu.campus.ui.SecondClassroomHubSection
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
import com.slu.campus.ui.theme.heroBlueGradient
import java.time.LocalDate

internal fun readLocalDraftAttachment(
    context: Context,
    uri: Uri,
): Pair<String?, SecondClassroomDraftAttachment?> {
    var displayName = "attachment.bin"
    var sizeBytes = 0L
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                    if (sizeIdx >= 0) sizeBytes = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                }
            }
    }
    if (EvaluateAttachment.isForbiddenFileName(displayName)) {
        return "不支持选择该扩展名的文件：$displayName" to null
    }
    if (sizeBytes > SecondClassroomDefaults.MAX_ATTACHMENT_BYTES) {
        return "文件大小超过 3MB 上限，请压缩后再选择" to null
    }
    val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
        .ifBlank { "application/octet-stream" }
    val attachment = SecondClassroomDraftAttachment(
        displayName = displayName,
        sizeBytes = if (sizeBytes > 0L) sizeBytes else 1024L,
        type = EvaluateAttachment.inferType(displayName, mime),
        mimeType = mime,
        localUriString = uri.toString(),
        uploaded = null,
    )
    return null to attachment
}

// -------------------------------------------------------------------------
// 1. Activity Plaza & Activity Detail (活动广场 & 详情 + 报名/取消本地预演)
// -------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecondClassroomActivityPlazaScreen(
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val sc = state.secondClassroom
    val extra = sc.extra
    var query by rememberSaveable { mutableStateOf(extra.plazaSearch) }

    LaunchedEffect(sc.isLoggedIn) {
        if (sc.isLoggedIn && !extra.plazaLoaded && !sc.plazaLoading) {
            viewModel.loadSecondClassroomActivityPlaza()
        }
    }

    DetailScaffold(
        title = "活动广场",
        onBack = viewModel::closeDetail,
        actions = {
            IconButton(onClick = { viewModel.loadSecondClassroomActivityPlaza(search = query, force = true) }) {
                Icon(Icons.Rounded.Refresh, contentDescription = "刷新")
            }
        },
    ) {
        PullToRefreshBox(
            isRefreshing = sc.plazaLoading,
            onRefresh = { viewModel.loadSecondClassroomActivityPlaza(search = query, force = true) },
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = PagePadding, end = PagePadding, top = 8.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("搜索校园活动名称") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            TextButton(onClick = { viewModel.loadSecondClassroomActivityPlaza(search = query, force = true) }) {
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
                if (extra.plazaFilters.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            extra.plazaFilters.forEach { opt ->
                                val idLong = opt.id.toLongOrNull() ?: 0L
                                ChoicePill(
                                    text = opt.name,
                                    selected = extra.plazaClassifyId == idLong,
                                    onClick = {
                                        viewModel.loadSecondClassroomActivityPlaza(
                                            search = query,
                                            classifyId = idLong,
                                            force = true,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
                item {
                    SectionHeader(
                        title = "全部校园活动",
                        supporting = if (extra.plazaLoaded) "共 ${extra.plazaTotal} 项 · 点击查看详情" else null,
                    )
                }
                if (sc.plazaLoading && extra.plazaActivities.isEmpty()) {
                    item { LoadingRow("正在加载校园活动…") }
                }
                if (!extra.plazaError.isNullOrBlank()) {
                    item { InfoNote(extra.plazaError) }
                } else if (extra.plazaLoaded && extra.plazaActivities.isEmpty()) {
                    item {
                        EmptyState(
                            icon = Icons.Rounded.Event,
                            title = "暂无匹配活动",
                            description = "请切换分类或清空关键词后刷新查看。",
                        )
                    }
                } else {
                    items(extra.plazaActivities, key = { "plaza-act-${it.id}" }) { activity ->
                        PlazaActivityCard(
                            activity = activity,
                            scoreUnit = sc.scoreUnit,
                            onClick = { viewModel.openDetail(DetailRoute.SecondClassroomActivityDetail(activity.id)) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun PlazaActivityCard(
    activity: SecondClassroomActivity,
    scoreUnit: String,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val unit = activity.scoreUnit.ifBlank { scoreUnit }
    val shownScore = activity.grantHours ?: activity.hours
    CampusCard(onClick = onClick, contentPadding = PaddingValues(15.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Text(
                text = activity.name,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (activity.statusText.isNotBlank()) {
                Spacer(modifier = Modifier.width(8.dp))
                StatusBadge(activity.statusText, colors.primaryContainer, colors.onPrimaryContainer)
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (activity.classifyName.isNotBlank()) {
                StatusBadge(activity.classifyName, colors.surfaceContainerHighest, colors.onSurfaceVariant)
            }
            shownScore?.let { h ->
                StatusBadge(
                    text = "+${formatSecondClassroomScore(h)} $unit",
                    containerColor = colors.tertiaryContainer,
                    contentColor = colors.onTertiaryContainer,
                )
            }
            if (activity.peopleLimit > 0) {
                Text(
                    text = "${activity.enrollCount}/${activity.peopleLimit} 人",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = colors.onSurfaceVariant,
                )
            }
        }
        if (activity.organizationName.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "主办：${activity.organizationName}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val hasTime = activity.startTime.isNotBlank()
        val hasAddr = activity.address.isNotBlank()
        if (hasTime || hasAddr) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (hasTime) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(14.dp), tint = colors.onSurfaceVariant)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(activity.startTime, style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = colors.onSurfaceVariant)
                    }
                }
                if (hasAddr) {
                    Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.LocationOn, contentDescription = null, modifier = Modifier.size(14.dp), tint = colors.onSurfaceVariant)
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(activity.address, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
fun SecondClassroomActivityDetailScreen(
    activityId: Long,
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val sc = state.secondClassroom
    val colors = MaterialTheme.colorScheme
    var showConfirmEnroll by remember { mutableStateOf(false) }
    var showCancelInput by remember { mutableStateOf(false) }
    var cancelReason by rememberSaveable(activityId) { mutableStateOf("") }

    LaunchedEffect(activityId) {
        viewModel.loadSecondClassroomActivityDetail(activityId)
    }

    val detail = sc.extra.selectedActivityDetail?.takeIf { it.id == activityId }

    DetailScaffold(
        title = "活动详情",
        onBack = viewModel::closeDetail,
        actions = {
            IconButton(onClick = { viewModel.loadSecondClassroomActivityDetail(activityId, force = true) }) {
                Icon(Icons.Rounded.Refresh, contentDescription = "刷新")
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
            if (sc.activityDetailLoading && detail == null) {
                LoadingRow("正在加载活动详情…")
                return@DetailScaffold
            }
            if (!sc.extra.activityDetailError.isNullOrBlank() && detail == null) {
                EmptyState(
                    icon = Icons.Rounded.WarningAmber,
                    title = "活动详情加载失败",
                    description = sc.extra.activityDetailError,
                    actionLabel = "重试",
                    onAction = { viewModel.loadSecondClassroomActivityDetail(activityId, force = true) },
                )
                return@DetailScaffold
            }
            if (detail == null) return@DetailScaffold

            HeroCardContainer(gradient = heroBlueGradient()) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Text(
                        text = detail.name,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        modifier = Modifier.weight(1f),
                    )
                    if (detail.statusText.isNotBlank()) {
                        Spacer(modifier = Modifier.width(8.dp))
                        StatusBadge(detail.statusText, Color.White.copy(alpha = 0.22f), Color.White)
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    detail.hours?.let { h ->
                        StatusBadge("+${formatSecondClassroomScore(h)} ${sc.scoreUnit}", Color.White.copy(alpha = 0.2f), Color.White)
                    }
                    if (detail.classifyName.isNotBlank()) {
                        StatusBadge(detail.classifyName, Color.White.copy(alpha = 0.16f), Color.White)
                    }
                    if (detail.peopleLimit > 0) {
                        Text(
                            text = "${detail.joinMemberCount} / ${detail.peopleLimit} 人",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = Color.White.copy(alpha = 0.92f),
                        )
                    }
                }
            }

            CampusCard(contentPadding = PaddingValues(16.dp)) {
                DetailInfoRow("主办组织", detail.organizationName.ifBlank { "—" })
                DetailInfoRow("活动时间", listOf(detail.startTime, detail.endTime).filter { it.isNotBlank() }.joinToString(" ~ ").ifBlank { "—" })
                if (detail.enrollStartTime.isNotBlank() || detail.enrollEndTime.isNotBlank()) {
                    DetailInfoRow("报名时间", listOf(detail.enrollStartTime, detail.enrollEndTime).filter { it.isNotBlank() }.joinToString(" ~ "))
                }
                DetailInfoRow("活动地点", detail.address.ifBlank { "—" })
                if (detail.guidanceTeachers.isNotEmpty()) {
                    DetailInfoRow("指导老师", detail.guidanceTeachers.joinToString("、"))
                }
                DetailInfoRow("报名审核", if (detail.signAuditRequired) "需要审核" else "免审核")
                DetailInfoRow("作业要求", if (detail.submitWorkRequired) "需要提交作业" else "无需提交作业")
                if (detail.courseName.isNotBlank()) {
                    DetailInfoRow("关联课程", detail.courseName)
                }
            }

            if (detail.introduce.isNotBlank()) {
                SectionHeader(title = "活动简介")
                CampusCard(contentPadding = PaddingValues(16.dp)) {
                    Text(detail.introduce, style = MaterialTheme.typography.bodyMedium, color = colors.onSurface)
                }
            }

            if (detail.notices.isNotEmpty()) {
                SectionHeader(title = "活动通知")
                CampusCard(contentPadding = PaddingValues(16.dp)) {
                    detail.notices.forEachIndexed { idx, notice ->
                        if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                        Text(notice.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        if (notice.content.isNotBlank()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(notice.content, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        }
                    }
                }
            }

            SectionHeader(title = "报名操作", supporting = "确认后直接同步至学校第二课堂")
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryActionButton(
                    text = if (sc.submitting) "提交中…" else "立即报名",
                    enabled = !sc.submitting,
                    modifier = Modifier.weight(1f),
                    onClick = { showConfirmEnroll = true },
                )
                OutlinedButton(
                    enabled = !sc.submitting,
                    onClick = { showCancelInput = true },
                    modifier = Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text("取消报名")
                }
            }
        }
    }

    if (showConfirmEnroll && detail != null) {
        AlertDialog(
            onDismissRequest = { showConfirmEnroll = false },
            title = { Text("确认报名该活动") },
            text = { Text("确认报名「${detail.name}」吗？报名成功后请按要求准时签到，避免产生失约记录。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showConfirmEnroll = false
                        viewModel.enrollSecondClassroomActivity(detail.id)
                    },
                ) { Text("确认报名") }
            },
            dismissButton = { TextButton(onClick = { showConfirmEnroll = false }) { Text("取消") } },
        )
    }

    if (showCancelInput) {
        AlertDialog(
            onDismissRequest = { showCancelInput = false },
            title = { Text("确认取消活动报名") },
            text = {
                OutlinedTextField(
                    value = cancelReason,
                    onValueChange = { cancelReason = it },
                    label = { Text("取消原因（可选）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showCancelInput = false
                        viewModel.cancelSecondClassroomActivityEnroll(activityId, cancelReason)
                    },
                ) { Text("确认取消", color = colors.error) }
            },
            dismissButton = { TextButton(onClick = { showCancelInput = false }) { Text("返回") } },
        )
    }
}

// -------------------------------------------------------------------------
// 2. Assign Credits (教务赋分 /service/assign)
// -------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecondClassroomAssignScreen(
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val sc = state.secondClassroom
    val extra = sc.extra
    val colors = MaterialTheme.colorScheme

    LaunchedEffect(sc.isLoggedIn) {
        if (sc.isLoggedIn && !extra.assignLoaded && !sc.assignLoading) {
            viewModel.loadSecondClassroomAssign()
        }
    }

    DetailScaffold(
        title = "教务赋分",
        onBack = viewModel::closeDetail,
        actions = {
            IconButton(onClick = { viewModel.loadSecondClassroomAssign(force = true) }) {
                Icon(Icons.Rounded.Refresh, contentDescription = "刷新")
            }
        },
    ) {
        PullToRefreshBox(
            isRefreshing = sc.assignLoading,
            onRefresh = { viewModel.loadSecondClassroomAssign(force = true) },
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = PagePadding, end = PagePadding, top = 8.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    HeroCardContainer(gradient = heroBlueGradient()) {
                        Text("当前筛选赋分合计", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.85f))
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = extra.assignTotalScore?.let(::formatSecondClassroomTotalScore) ?: "—",
                                style = MaterialTheme.typography.displaySmall.copy(
                                    fontSize = 32.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = Color.White,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "共 ${extra.assignRecords.size} 条赋分明细",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.88f),
                                modifier = Modifier.padding(bottom = 5.dp),
                            )
                        }
                    }
                }
                if (extra.assignCategories.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ChoicePill(
                                text = "全部分类",
                                selected = extra.assignSelectedClassifyId.isBlank(),
                                onClick = { viewModel.loadSecondClassroomAssign(classifyId = "", force = true) },
                            )
                            extra.assignCategories.forEach { cat ->
                                ChoicePill(
                                    text = cat.name.substringBefore("-"),
                                    selected = extra.assignSelectedClassifyId == cat.id,
                                    onClick = { viewModel.loadSecondClassroomAssign(classifyId = cat.id, force = true) },
                                )
                            }
                        }
                    }
                }
                if (extra.assignYears.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ChoicePill(
                                text = "全部学年",
                                selected = extra.assignSelectedYearId.isBlank(),
                                onClick = { viewModel.loadSecondClassroomAssign(yearId = "", force = true) },
                            )
                            extra.assignYears.forEach { yr ->
                                ChoicePill(
                                    text = yr.name,
                                    selected = extra.assignSelectedYearId == yr.id,
                                    onClick = { viewModel.loadSecondClassroomAssign(yearId = yr.id, force = true) },
                                )
                            }
                        }
                    }
                }
                if (sc.assignLoading && extra.assignRecords.isEmpty()) {
                    item { LoadingRow("正在同步教务赋分记录…") }
                }
                if (!extra.assignError.isNullOrBlank()) {
                    item { InfoNote(extra.assignError) }
                } else if (extra.assignLoaded && extra.assignRecords.isEmpty()) {
                    item {
                        EmptyState(
                            icon = Icons.Rounded.School,
                            title = "暂无赋分明细",
                            description = "当前筛选条件下没有教务赋分记录。",
                        )
                    }
                } else {
                    items(extra.assignRecords, key = { "assign-${it.id}" }) { row ->
                        CampusCard(contentPadding = PaddingValues(15.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                                Text(
                                    text = row.projectName,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    modifier = Modifier.weight(1f),
                                )
                                row.classHours?.let { ch ->
                                    Spacer(modifier = Modifier.width(8.dp))
                                    StatusBadge("+${formatSecondClassroomScore(ch)} ${sc.scoreUnit}", colors.tertiaryContainer, colors.onTertiaryContainer)
                                }
                            }
                            if (row.activityName.isNotBlank() && row.activityName != row.projectName) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("来源活动：${row.activityName}", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            val meta = listOfNotNull(
                                row.typeName.takeIf { it.isNotBlank() },
                                row.activityClassifyName.takeIf { it.isNotBlank() },
                                row.identityName.takeIf { it.isNotBlank() },
                                row.time.takeIf { it.isNotBlank() },
                            ).joinToString(" · ")
                            if (meta.isNotBlank()) {
                                Text(meta, style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = colors.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

// -------------------------------------------------------------------------
// 3. Award Declaration (奖项申报 /service/declare + 详情与草稿预演)
// -------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecondClassroomDeclareScreen(
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val sc = state.secondClassroom
    val extra = sc.extra
    val colors = MaterialTheme.colorScheme
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var search by rememberSaveable { mutableStateOf(extra.declareSearch) }
    var activeProjectId by remember { mutableStateOf<Long?>(null) }
    var confirmDeclareAction by remember { mutableStateOf<Pair<Long, Boolean>?>(null) }

    LaunchedEffect(sc.isLoggedIn) {
        if (sc.isLoggedIn && !extra.declareLoaded && !sc.declareLoading) {
            viewModel.loadSecondClassroomDeclare()
        }
    }

    DetailScaffold(
        title = "奖项申报",
        onBack = viewModel::closeDetail,
        actions = {
            IconButton(onClick = { viewModel.loadSecondClassroomDeclare(search = search, force = true) }) {
                Icon(Icons.Rounded.Refresh, contentDescription = "刷新")
            }
        },
    ) {
        PullToRefreshBox(
            isRefreshing = sc.declareLoading,
            onRefresh = { viewModel.loadSecondClassroomDeclare(search = search, force = true) },
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = PagePadding, end = PagePadding, top = 8.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("搜索奖项申报项目") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            TextButton(onClick = { viewModel.loadSecondClassroomDeclare(search = search, force = true) }) {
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
                            text = "可申报项目 (${extra.declareProjectsTotal})",
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                        )
                        ChoicePill(
                            text = "我的申报 (${extra.declareRequestsTotal})",
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                        )
                    }
                }
                if (selectedTab == 0 && extra.declareFilters.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            extra.declareFilters.forEach { opt ->
                                val idLong = opt.id.toLongOrNull() ?: 0L
                                ChoicePill(
                                    text = opt.name,
                                    selected = extra.declareClassifyId == idLong,
                                    onClick = {
                                        viewModel.loadSecondClassroomDeclare(search = search, classifyId = idLong, force = true)
                                    },
                                )
                            }
                        }
                    }
                }
                if (sc.declareLoading && extra.declareProjects.isEmpty()) {
                    item { LoadingRow("正在加载奖项申报项目…") }
                }
                if (!extra.declareError.isNullOrBlank()) {
                    item { InfoNote(extra.declareError) }
                }
                if (selectedTab == 0) {
                    if (extra.declareLoaded && extra.declareProjects.isEmpty()) {
                        item { EmptyState(Icons.Rounded.Description, "暂无可申报项目", "请尝试切换分类或清空搜索词。") }
                    } else {
                        items(extra.declareProjects, key = { "decl-proj-${it.id}" }) { proj ->
                            CampusCard(
                                onClick = {
                                    activeProjectId = proj.id
                                    viewModel.loadSecondClassroomDeclareDetail(proj.id)
                                },
                                contentPadding = PaddingValues(15.dp),
                            ) {
                                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(proj.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Spacer(modifier = Modifier.height(5.dp))
                                        Text(
                                            text = listOfNotNull(
                                                proj.classifyName.takeIf { it.isNotBlank() },
                                                proj.optionsCount.takeIf { it > 0 }?.let { "$it 个选项" },
                                                proj.applyMembers.takeIf { it > 0 }?.let { "已申报 $it 人" },
                                            ).joinToString(" · "),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.onSurfaceVariant,
                                        )
                                    }
                                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colors.onSurfaceVariant)
                                }
                            }
                        }
                    }
                } else {
                    if (extra.declareLoaded && extra.declareRequests.isEmpty()) {
                        item { EmptyState(Icons.Rounded.Description, "暂无奖项申报记录", "你提交过的普通奖项申报会显示在这里。") }
                    } else {
                        items(extra.declareRequests, key = { "decl-req-${it.id}" }) { rec ->
                            CampusCard(contentPadding = PaddingValues(15.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                                    Text(rec.projectName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    StatusBadge(
                                        text = rec.statusLabel,
                                        containerColor = when (rec.status) {
                                            2 -> colors.tertiaryContainer
                                            3 -> colors.errorContainer
                                            1 -> colors.secondaryContainer
                                            else -> colors.surfaceContainerHighest
                                        },
                                        contentColor = when (rec.status) {
                                            2 -> colors.onTertiaryContainer
                                            3 -> colors.onErrorContainer
                                            1 -> colors.onSecondaryContainer
                                            else -> colors.onSurfaceVariant
                                        },
                                    )
                                }
                                if (rec.optionName.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(rec.optionName, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                }
                                val canRepeal = rec.status == 1
                                val canDelete = rec.status == 0 || rec.status == 3
                                if (canRepeal || canDelete) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (canRepeal) {
                                            TextButton(
                                                enabled = !sc.submitting,
                                                onClick = { confirmDeclareAction = rec.id to false },
                                            ) { Text("撤销申报") }
                                        }
                                        if (canDelete) {
                                            TextButton(
                                                enabled = !sc.submitting,
                                                onClick = { confirmDeclareAction = rec.id to true },
                                            ) { Text("删除申报", color = colors.error) }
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

    if (activeProjectId != null) {
        DeclareDraftDialog(
            loading = sc.declareDetailLoading,
            submitting = sc.submitting,
            detail = extra.selectedDeclareDetail?.takeIf { it.id == activeProjectId },
            error = extra.declareDetailError,
            scoreUnit = sc.scoreUnit,
            viewModel = viewModel,
            onDismiss = {
                activeProjectId = null
                viewModel.clearSecondClassroomDeclareDetail()
            },
            onSubmitted = {
                activeProjectId = null
                viewModel.clearSecondClassroomDeclareDetail()
                selectedTab = 1
            },
        )
    }

    confirmDeclareAction?.let { (applyId, isDelete) ->
        AlertDialog(
            onDismissRequest = { confirmDeclareAction = null },
            title = { Text(if (isDelete) "确认删除奖项申报" else "确认撤销奖项申报") },
            text = { Text(if (isDelete) "删除后不可恢复，确定继续吗？" else "确定撤销这条奖项申报记录吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDeclareAction = null
                        if (isDelete) viewModel.deleteSecondClassroomDeclareApply(applyId)
                        else viewModel.repealSecondClassroomDeclareApply(applyId)
                    },
                ) { Text(if (isDelete) "确认删除" else "确认撤销", color = if (isDelete) colors.error else colors.primary) }
            },
            dismissButton = { TextButton(onClick = { confirmDeclareAction = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun DeclareDraftDialog(
    loading: Boolean,
    submitting: Boolean,
    detail: SecondClassroomDeclareDetail?,
    error: String?,
    scoreUnit: String,
    viewModel: CampusViewModel,
    onDismiss: () -> Unit,
    onSubmitted: () -> Unit,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    var selectedOptId by remember(detail?.id) { mutableStateOf<Long?>(null) }
    var startDateStr by remember(detail?.id) { mutableStateOf(LocalDate.now().toString()) }
    var endDateStr by remember(detail?.id) { mutableStateOf(LocalDate.now().toString()) }
    var reportText by remember(detail?.id) { mutableStateOf("") }
    val attachments = remember(detail?.id) { mutableStateListOf<SecondClassroomDraftAttachment>() }
    var validationError by remember(detail?.id) { mutableStateOf<String?>(null) }
    var confirmSubmit by remember(detail?.id) { mutableStateOf(false) }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val (err, att) = readLocalDraftAttachment(context, uri)
            if (err != null) validationError = err
            else if (att != null) {
                validationError = null
                attachments.add(att)
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        title = { Text(detail?.name ?: "奖项申报", maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when {
                    loading -> LoadingRow("正在加载奖项选项…")
                    !error.isNullOrBlank() -> Text(error, color = colors.error, style = MaterialTheme.typography.bodySmall)
                    detail != null -> {
                        if (detail.explains.isNotBlank()) {
                            InfoNote(detail.explains)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            RequiredFieldLabel(
                                text = "可选奖项",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.onSurface,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            RequiredFieldLabel(
                                text = "为必填项",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        detail.options.forEach { opt ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                RadioButton(selected = selectedOptId == opt.id, onClick = { selectedOptId = opt.id })
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(opt.name, style = MaterialTheme.typography.bodySmall)
                                    Text(
                                        "${formatSecondClassroomScore(opt.hours)} $scoreUnit · 已报 ${opt.applyCount}/${opt.applyNumber}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                RequiredFieldLabel(
                                    text = "开始日期",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                )
                                OutlinedButton(
                                    onClick = {
                                        val init = runCatching { LocalDate.parse(startDateStr) }.getOrDefault(LocalDate.now())
                                        DatePickerDialog(context, { _, y, m, d -> startDateStr = LocalDate.of(y, m + 1, d).toString() }, init.year, init.monthValue - 1, init.dayOfMonth).show()
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text(startDateStr, fontSize = 11.sp) }
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                RequiredFieldLabel(
                                    text = "结束日期",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                )
                                OutlinedButton(
                                    onClick = {
                                        val init = runCatching { LocalDate.parse(endDateStr) }.getOrDefault(LocalDate.now())
                                        DatePickerDialog(context, { _, y, m, d -> endDateStr = LocalDate.of(y, m + 1, d).toString() }, init.year, init.monthValue - 1, init.dayOfMonth).show()
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text(endDateStr, fontSize = 11.sp) }
                            }
                        }
                        OutlinedTextField(
                            value = reportText,
                            onValueChange = { if (it.length <= SecondClassroomDefaults.MAX_REPORT_LENGTH) reportText = it },
                            label = { RequiredFieldLabel("总结报告（${reportText.length}/300）") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RequiredFieldLabel(
                                text = "证明材料 ${attachments.size} 项（≤3MB）",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(enabled = !submitting, onClick = { filePicker.launch(arrayOf("*/*")) }) { Text("选择文件") }
                        }
                        attachments.forEachIndexed { idx, att ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "${idx + 1}. ${att.displayName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(enabled = !submitting, onClick = { attachments.removeAt(idx) }) { Text("移除") }
                            }
                        }
                        validationError?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = colors.error) }
                    }
                }
            }
        },
        confirmButton = {
            if (detail != null) {
                TextButton(
                    enabled = !submitting,
                    onClick = {
                        val previewAtts = attachments.mapIndexed { idx, d ->
                            d.uploaded ?: EvaluateAttachment(0L, "pending://$idx", d.displayName, d.sizeBytes, d.type)
                        }
                        val err = EvaluateApplyPayload.validateDraft(
                            optionId = selectedOptId,
                            startDate = runCatching { LocalDate.parse(startDateStr) }.getOrNull(),
                            endDate = runCatching { LocalDate.parse(endDateStr) }.getOrNull(),
                            report = reportText,
                            attachments = previewAtts,
                        )
                        if (err != null) validationError = err
                        else {
                            validationError = null
                            confirmSubmit = true
                        }
                    },
                ) { Text(if (submitting) "提交中…" else "提交申报") }
            }
        },
        dismissButton = { TextButton(enabled = !submitting, onClick = onDismiss) { Text("关闭") } },
    )

    if (confirmSubmit && detail != null) {
        AlertDialog(
            onDismissRequest = { confirmSubmit = false },
            title = { Text("确认提交奖项申报") },
            text = { Text("将上传 ${attachments.size} 份证明材料并提交「${detail.name}」至学校第二课堂审核，确定提交吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmSubmit = false
                        viewModel.submitSecondClassroomDeclareApply(
                            projectId = detail.id,
                            optionId = selectedOptId,
                            startDate = runCatching { LocalDate.parse(startDateStr) }.getOrNull(),
                            endDate = runCatching { LocalDate.parse(endDateStr) }.getOrNull(),
                            report = reportText,
                            draftAttachments = attachments.toList(),
                        ) { err ->
                            if (err != null) validationError = err
                            else onSubmitted()
                        }
                    },
                ) { Text("确认提交") }
            },
            dismissButton = { TextButton(onClick = { confirmSubmit = false }) { Text("取消") } },
        )
    }
}

// -------------------------------------------------------------------------
// 4. Organization Plaza & Detail (学生组织广场 58 个组织 + 详情 + 加入/退出预演)
// -------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecondClassroomOrgPlazaScreen(
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val sc = state.secondClassroom
    val extra = sc.extra
    val colors = MaterialTheme.colorScheme
    var search by rememberSaveable { mutableStateOf(extra.orgSearch) }

    LaunchedEffect(sc.isLoggedIn) {
        if (sc.isLoggedIn && !extra.orgPlazaLoaded && !sc.orgPlazaLoading) {
            viewModel.loadSecondClassroomOrgPlaza()
        }
    }

    DetailScaffold(
        title = "学生组织",
        onBack = viewModel::closeDetail,
        actions = {
            IconButton(onClick = { viewModel.loadSecondClassroomOrgPlaza(search = search, force = true) }) {
                Icon(Icons.Rounded.Refresh, contentDescription = "刷新")
            }
        },
    ) {
        PullToRefreshBox(
            isRefreshing = sc.orgPlazaLoading,
            onRefresh = { viewModel.loadSecondClassroomOrgPlaza(search = search, force = true) },
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = PagePadding, end = PagePadding, top = 8.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("搜索学生组织或社团") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            TextButton(onClick = { viewModel.loadSecondClassroomOrgPlaza(search = search, force = true) }) {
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
                if (extra.orgNatures.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            extra.orgNatures.forEach { nature ->
                                ChoicePill(
                                    text = nature.name,
                                    selected = extra.orgSelectedNature == nature.orgType,
                                    onClick = {
                                        viewModel.loadSecondClassroomOrgPlaza(search = search, nature = nature.orgType, force = true)
                                    },
                                )
                            }
                        }
                    }
                }
                item {
                    SectionHeader(
                        title = "校园组织名录",
                        supporting = if (extra.orgPlazaLoaded) "共 ${extra.orgPlazaTotal} 个组织" else null,
                    )
                }
                if (sc.orgPlazaLoading && extra.orgPlazaList.isEmpty()) {
                    item { LoadingRow("正在加载学生组织…") }
                }
                if (!extra.orgPlazaError.isNullOrBlank()) {
                    item { InfoNote(extra.orgPlazaError) }
                } else if (extra.orgPlazaLoaded && extra.orgPlazaList.isEmpty()) {
                    item { EmptyState(Icons.Rounded.Groups, "暂无组织", "请切换分类或更换关键词。") }
                } else {
                    items(extra.orgPlazaList, key = { "org-plaza-${it.id}" }) { org ->
                        val idLong = org.id.toLongOrNull()
                        CampusCard(
                            onClick = if (idLong != null) ({ viewModel.openDetail(DetailRoute.SecondClassroomOrgDetail(idLong)) }) else null,
                            contentPadding = PaddingValues(15.dp),
                        ) {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                AccentIconBox(Icons.Rounded.Groups, Accent.TEAL, size = 40.dp, iconSize = 20.dp)
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(org.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    val meta = listOfNotNull(
                                        org.memberCount?.let { "$it 名成员" },
                                        org.energy?.let { "活力值 ${formatSecondClassroomScore(it)}" },
                                    ).joinToString(" · ")
                                    if (meta.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(meta, style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = colors.onSurfaceVariant)
                                    }
                                    if (org.introduce.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(org.introduce, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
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

@Composable
fun SecondClassroomOrgDetailScreen(
    orgId: Long,
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val sc = state.secondClassroom
    var showReasonDialog by remember { mutableStateOf<Boolean?>(null) } // true=join, false=quit
    var reasonInput by rememberSaveable(orgId) { mutableStateOf("") }

    LaunchedEffect(orgId) {
        viewModel.loadSecondClassroomOrgDetail(orgId)
    }

    val detail = sc.extra.selectedOrgDetail?.takeIf { it.id == orgId }

    DetailScaffold(
        title = "组织详情",
        onBack = viewModel::closeDetail,
        actions = {
            IconButton(onClick = { viewModel.loadSecondClassroomOrgDetail(orgId, force = true) }) {
                Icon(Icons.Rounded.Refresh, contentDescription = "刷新")
            }
        },
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = PagePadding, end = PagePadding, top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (sc.orgDetailLoading && detail == null) {
                item { LoadingRow("正在加载组织详情…") }
                return@LazyColumn
            }
            if (!sc.extra.orgDetailError.isNullOrBlank() && detail == null) {
                item {
                    EmptyState(
                        icon = Icons.Rounded.WarningAmber,
                        title = "加载失败",
                        description = sc.extra.orgDetailError,
                        actionLabel = "重试",
                        onAction = { viewModel.loadSecondClassroomOrgDetail(orgId, force = true) },
                    )
                }
                return@LazyColumn
            }
            if (detail == null) return@LazyColumn

            item {
                HeroCardContainer(gradient = heroBlueGradient()) {
                    Text(detail.name, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = Color.White)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = listOf(detail.natureName, detail.affiliationName, detail.campusName).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.88f),
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text("成员 ${detail.memberCount} 人", style = MaterialTheme.typography.labelMedium, color = Color.White)
                        Text("活动 ${detail.activityCount} 场", style = MaterialTheme.typography.labelMedium, color = Color.White)
                        detail.energy?.let {
                            Text("活力值 ${formatSecondClassroomScore(it)}", style = MaterialTheme.typography.labelMedium, color = Color.White)
                        }
                    }
                }
            }
            item {
                CampusCard(contentPadding = PaddingValues(16.dp)) {
                    DetailInfoRow("归属单位", detail.affiliationName.ifBlank { "—" })
                    DetailInfoRow("负责人", detail.chairmanName.ifBlank { "—" })
                    DetailInfoRow("指导老师", detail.guiderName.ifBlank { "—" })
                    if (detail.foundTime.isNotBlank()) DetailInfoRow("成立时间", detail.foundTime.substringBefore(" "))
                    if (detail.introduce.isNotBlank()) DetailInfoRow("组织简介", detail.introduce)
                }
            }
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryActionButton(
                        text = if (sc.submitting) "提交中…" else "申请加入",
                        enabled = !sc.submitting,
                        modifier = Modifier.weight(1f),
                        onClick = { showReasonDialog = true },
                    )
                    OutlinedButton(
                        enabled = !sc.submitting,
                        onClick = { showReasonDialog = false },
                        modifier = Modifier.weight(1f).height(50.dp),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text("申请退出")
                    }
                }
            }
            if (detail.recentActivities.isNotEmpty()) {
                item { SectionHeader(title = "组织近期活动", supporting = "共 ${detail.activityCount} 场") }
                items(detail.recentActivities, key = { "org-act-${it.id}" }) { act ->
                    PlazaActivityCard(
                        activity = act,
                        scoreUnit = sc.scoreUnit,
                        onClick = { viewModel.openDetail(DetailRoute.SecondClassroomActivityDetail(act.id)) },
                    )
                }
            }
        }
    }

    showReasonDialog?.let { isJoin ->
        AlertDialog(
            onDismissRequest = { showReasonDialog = null },
            title = { Text(if (isJoin) "确认申请加入组织" else "确认申请退出组织") },
            text = {
                OutlinedTextField(
                    value = reasonInput,
                    onValueChange = { reasonInput = it },
                    label = { Text(if (isJoin) "加入理由" else "退出说明") },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showReasonDialog = null
                        if (isJoin) viewModel.applyJoinSecondClassroomOrg(orgId, reasonInput)
                        else viewModel.applyQuitSecondClassroomOrg(orgId, reasonInput)
                    },
                ) { Text("确认提交") }
            },
            dismissButton = { TextButton(onClick = { showReasonDialog = null }) { Text("取消") } },
        )
    }
}

// -------------------------------------------------------------------------
// 5. Evaluate Apply Detail (我的综测申报详情 + 审批流程 + 修改/撤销/删除本地预演)
// -------------------------------------------------------------------------

@Composable
fun SecondClassroomEvaluateApplyDetailScreen(
    applyId: Long,
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val sc = state.secondClassroom
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current

    LaunchedEffect(applyId) {
        viewModel.loadSecondClassroomEvaluateApplyDetail(applyId)
    }

    val detail = sc.extra.selectedApplyDetail?.takeIf { it.id == applyId }
    var editing by rememberSaveable(applyId) { mutableStateOf(false) }
    var editStart by rememberSaveable(applyId, detail?.startTime) { mutableStateOf(detail?.startTime?.ifBlank { LocalDate.now().toString() } ?: LocalDate.now().toString()) }
    var editEnd by rememberSaveable(applyId, detail?.endTime) { mutableStateOf(detail?.endTime?.ifBlank { LocalDate.now().toString() } ?: LocalDate.now().toString()) }
    var editReport by rememberSaveable(applyId, detail?.report) { mutableStateOf(detail?.report.orEmpty()) }
    val editAttachments = remember(applyId, detail?.attachments) {
        mutableStateListOf<SecondClassroomDraftAttachment>().apply {
            detail?.attachments.orEmpty().forEach { att ->
                add(
                    SecondClassroomDraftAttachment(
                        displayName = att.name,
                        sizeBytes = att.size,
                        type = att.type,
                        uploaded = att,
                    ),
                )
            }
        }
    }
    var editError by remember { mutableStateOf<String?>(null) }
    var confirmAction by remember { mutableStateOf<String?>(null) }

    val editFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val (err, att) = readLocalDraftAttachment(context, uri)
            if (err != null) editError = err
            else if (att != null) {
                editError = null
                editAttachments.add(att)
            }
        }
    }

    DetailScaffold(
        title = "申报详情",
        onBack = viewModel::closeDetail,
        actions = {
            IconButton(onClick = { viewModel.loadSecondClassroomEvaluateApplyDetail(applyId, force = true) }) {
                Icon(Icons.Rounded.Refresh, contentDescription = "刷新")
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
            if (sc.applyDetailLoading && detail == null) {
                LoadingRow("正在加载申报详情与审批流…")
                return@DetailScaffold
            }
            if (!sc.extra.applyDetailError.isNullOrBlank() && detail == null) {
                EmptyState(
                    icon = Icons.Rounded.WarningAmber,
                    title = "加载失败",
                    description = sc.extra.applyDetailError,
                    actionLabel = "重试",
                    onAction = { viewModel.loadSecondClassroomEvaluateApplyDetail(applyId, force = true) },
                )
                return@DetailScaffold
            }
            if (detail == null) return@DetailScaffold

            CampusCard(contentPadding = PaddingValues(16.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Text(detail.projectName, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f))
                    Spacer(modifier = Modifier.width(8.dp))
                    StatusBadge(
                        text = detail.statusLabel,
                        containerColor = when (detail.status) {
                            2 -> colors.tertiaryContainer
                            3 -> colors.errorContainer
                            1 -> colors.secondaryContainer
                            else -> colors.surfaceContainerHighest
                        },
                        contentColor = when (detail.status) {
                            2 -> colors.onTertiaryContainer
                            3 -> colors.onErrorContainer
                            1 -> colors.onSecondaryContainer
                            else -> colors.onSurfaceVariant
                        },
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                DetailInfoRow("申报奖项", detail.optionName.ifBlank { "—" })
                DetailInfoRow("所属类别", detail.classifyName.ifBlank { "—" })
                detail.hours?.let { DetailInfoRow("预计分值", "${formatSecondClassroomScore(it)} ${detail.scoreUnit}") }
                DetailInfoRow("起止日期", listOf(detail.startTime, detail.endTime).filter { it.isNotBlank() }.joinToString(" ~ ").ifBlank { "—" })
                if (detail.submitTime.isNotBlank()) DetailInfoRow("提交时间", detail.submitTime)
                if (detail.report.isNotBlank()) DetailInfoRow("总结报告", detail.report)
                if (detail.auditRemark.isNotBlank()) DetailInfoRow("审核意见", detail.auditRemark)
            }

            if (detail.attachments.isNotEmpty()) {
                SectionHeader(title = "已提交材料", supporting = "${detail.attachments.size} 项")
                CampusCard(contentPadding = PaddingValues(14.dp)) {
                    detail.attachments.forEachIndexed { idx, att ->
                        if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp), tint = colors.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(att.name, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${(att.size / 1024L).coerceAtLeast(1L)} KB", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                        }
                    }
                }
            }

            if (detail.auditSteps.isNotEmpty()) {
                SectionHeader(title = "审批流程")
                CampusCard(contentPadding = PaddingValues(14.dp)) {
                    detail.auditSteps.forEachIndexed { idx, step ->
                        if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = when (step.auditStatus) {
                                    2 -> Icons.Rounded.CheckCircle
                                    3 -> Icons.Rounded.WarningAmber
                                    else -> Icons.Rounded.Schedule
                                },
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = when (step.auditStatus) {
                                    2 -> colors.tertiary
                                    3 -> colors.error
                                    1 -> colors.secondary
                                    else -> colors.onSurfaceVariant
                                },
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(step.auditUser, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                val sub = listOf(step.statusLabel, step.time, step.auditRemark).filter { it.isNotBlank() }.joinToString(" · ")
                                Text(sub, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            SectionHeader(title = "申报管理", supporting = "修改、撤销或删除均需二次确认")
            if (editing) {
                CampusCard(contentPadding = PaddingValues(16.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "编辑申报内容",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        RequiredFieldLabel(
                            text = "为必填项",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            RequiredFieldLabel(
                                text = "开始日期",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                            )
                            OutlinedButton(
                                onClick = {
                                    val init = runCatching { LocalDate.parse(editStart) }.getOrDefault(LocalDate.now())
                                    DatePickerDialog(context, { _, y, m, d -> editStart = LocalDate.of(y, m + 1, d).toString() }, init.year, init.monthValue - 1, init.dayOfMonth).show()
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(editStart, fontSize = 11.sp)
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            RequiredFieldLabel(
                                text = "结束日期",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                            )
                            OutlinedButton(
                                onClick = {
                                    val init = runCatching { LocalDate.parse(editEnd) }.getOrDefault(LocalDate.now())
                                    DatePickerDialog(context, { _, y, m, d -> editEnd = LocalDate.of(y, m + 1, d).toString() }, init.year, init.monthValue - 1, init.dayOfMonth).show()
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(editEnd, fontSize = 11.sp)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = editReport,
                        onValueChange = { if (it.length <= SecondClassroomDefaults.MAX_REPORT_LENGTH) editReport = it },
                        label = { RequiredFieldLabel("总结报告（${editReport.length}/300）") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RequiredFieldLabel(
                            text = "证明材料（${editAttachments.size} 项）",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(enabled = !sc.submitting, onClick = { editFilePicker.launch(arrayOf("*/*")) }) {
                            Text("追加文件")
                        }
                    }
                    editAttachments.forEachIndexed { idx, att ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${idx + 1}. ${att.displayName}${if (att.isLocalPendingUpload) "（待上传）" else ""}",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(enabled = !sc.submitting, onClick = { editAttachments.removeAt(idx) }) { Text("移除") }
                        }
                    }
                    editError?.let {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(it, style = MaterialTheme.typography.labelSmall, color = colors.error)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrimaryActionButton(
                            text = if (sc.submitting) "提交中…" else "保存并提交修改",
                            enabled = !sc.submitting,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val sDate = runCatching { LocalDate.parse(editStart) }.getOrNull()
                                val eDate = runCatching { LocalDate.parse(editEnd) }.getOrNull()
                                val previewAtts = editAttachments.mapIndexed { idx, d ->
                                    d.uploaded ?: EvaluateAttachment(0L, "pending://$idx", d.displayName, d.sizeBytes, d.type)
                                }
                                val err = EvaluateApplyPayload.validateDraft(
                                    optionId = detail.optionId.takeIf { it > 0L },
                                    startDate = sDate,
                                    endDate = eDate,
                                    report = editReport,
                                    attachments = previewAtts,
                                )
                                if (err != null) {
                                    editError = err
                                } else {
                                    editError = null
                                    confirmAction = "update"
                                }
                            },
                        )
                        OutlinedButton(
                            enabled = !sc.submitting,
                            onClick = { editing = false },
                            modifier = Modifier.height(50.dp),
                            shape = RoundedCornerShape(14.dp),
                        ) { Text("收起") }
                    }
                }
            }
            if (detail.canEdit || detail.canRepeal || detail.canDelete) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (detail.canEdit) {
                        OutlinedButton(
                            enabled = !sc.submitting,
                            onClick = { editing = !editing },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (detail.status == 3) "重新编辑" else "修改", fontSize = 12.sp)
                        }
                    }
                    if (detail.canRepeal) {
                        OutlinedButton(
                            enabled = !sc.submitting,
                            onClick = { confirmAction = "repeal" },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("撤销", fontSize = 12.sp)
                        }
                    }
                    if (detail.canDelete) {
                        OutlinedButton(
                            enabled = !sc.submitting,
                            onClick = { confirmAction = "delete" },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp), tint = colors.error)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("删除", fontSize = 12.sp, color = colors.error)
                        }
                    }
                }
            } else if (detail.status == 2) {
                InfoNote("该申报已审核通过，无需修改或撤销。")
            }
        }
    }

    if (confirmAction != null && detail != null) {
        val action = confirmAction
        AlertDialog(
            onDismissRequest = { confirmAction = null },
            title = {
                Text(
                    when (action) {
                        "update" -> "确认提交修改"
                        "repeal" -> "确认撤销申报"
                        else -> "确认删除申报"
                    },
                )
            },
            text = {
                Text(
                    when (action) {
                        "update" -> "将保存修改后的日期、总结报告与 ${editAttachments.size} 份证明材料并重新提交至学校第二课堂，确定继续吗？"
                        "repeal" -> "确定撤销「${detail.projectName}」这条申报记录吗？"
                        else -> "删除「${detail.projectName}」后不可恢复，确定删除吗？"
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmAction = null
                        when (action) {
                            "update" -> viewModel.updateSecondClassroomEvaluateApply(
                                applyId = detail.id,
                                projectId = detail.projectId,
                                optionId = detail.optionId,
                                startDate = runCatching { LocalDate.parse(editStart) }.getOrNull(),
                                endDate = runCatching { LocalDate.parse(editEnd) }.getOrNull(),
                                report = editReport,
                                joinNumber = detail.joinNumber,
                                relateActivityId = detail.relateActivityId,
                                relateActivityName = detail.relateActivityName,
                                draftAttachments = editAttachments.toList(),
                            ) { err ->
                                if (err != null) editError = err
                                else editing = false
                            }
                            "repeal" -> viewModel.repealSecondClassroomEvaluateApply(detail.id)
                            "delete" -> viewModel.deleteSecondClassroomEvaluateApply(detail.id) {
                                viewModel.closeDetail()
                            }
                        }
                    },
                ) {
                    Text(
                        text = when (action) {
                            "update" -> "确认修改"
                            "repeal" -> "确认撤销"
                            else -> "确认删除"
                        },
                        color = if (action == "delete") colors.error else colors.primary,
                    )
                }
            },
            dismissButton = { TextButton(onClick = { confirmAction = null }) { Text("取消") } },
        )
    }
}

// -------------------------------------------------------------------------
// 6. Systempal FAQ (帮助反馈 /systempal · 57 条学校官方问答)
// -------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecondClassroomFaqScreen(
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val sc = state.secondClassroom
    val extra = sc.extra
    val colors = MaterialTheme.colorScheme
    var search by rememberSaveable { mutableStateOf(extra.faqSearch) }
    var expandedId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(sc.isLoggedIn) {
        if (sc.isLoggedIn && !extra.faqLoaded && !sc.faqLoading) {
            viewModel.loadSecondClassroomFaq()
        }
    }

    DetailScaffold(
        title = "帮助与系统助手",
        onBack = viewModel::closeDetail,
        actions = {
            IconButton(onClick = { viewModel.loadSecondClassroomFaq(search = search, force = true) }) {
                Icon(Icons.Rounded.Refresh, contentDescription = "刷新")
            }
        },
    ) {
        PullToRefreshBox(
            isRefreshing = sc.faqLoading,
            onRefresh = { viewModel.loadSecondClassroomFaq(search = search, force = true) },
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = PagePadding, end = PagePadding, top = 8.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("搜索二课常见问题，如签到、失约、学分…") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            TextButton(onClick = { viewModel.loadSecondClassroomFaq(search = search, force = true) }) {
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
                if (extra.faqCategories.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ChoicePill(
                                text = "全部",
                                selected = extra.faqSelectedType == 0,
                                onClick = { viewModel.loadSecondClassroomFaq(type = 0, search = search, force = true) },
                            )
                            extra.faqCategories.forEach { cat ->
                                val t = cat.id.toIntOrNull() ?: 0
                                ChoicePill(
                                    text = cat.name.substringBefore("-"),
                                    selected = extra.faqSelectedType == t,
                                    onClick = { viewModel.loadSecondClassroomFaq(type = t, search = search, force = true) },
                                )
                            }
                        }
                    }
                }
                if (sc.faqLoading && extra.faqItems.isEmpty()) {
                    item { LoadingRow("正在加载系统助手问答…") }
                }
                if (!extra.faqError.isNullOrBlank()) {
                    item { InfoNote(extra.faqError) }
                } else if (extra.faqLoaded && extra.faqItems.isEmpty()) {
                    item { EmptyState(Icons.AutoMirrored.Rounded.HelpOutline, "暂无匹配问答", "请尝试更换关键词。") }
                } else {
                    items(extra.faqItems, key = { "faq-${it.id}" }) { faq ->
                        val expanded = expandedId == faq.id
                        CampusCard(
                            onClick = { expandedId = if (expanded) null else faq.id },
                            contentPadding = PaddingValues(14.dp),
                        ) {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                if (faq.typeName.isNotBlank()) {
                                    StatusBadge(faq.typeName, colors.primaryContainer, colors.onPrimaryContainer)
                                    Spacer(modifier = Modifier.width(8.dp))
                                }
                                Text(
                                    text = faq.title,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = null,
                                    tint = colors.onSurfaceVariant,
                                )
                            }
                            if (expanded && faq.answer.isNotBlank()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(faq.answer, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

// -------------------------------------------------------------------------
// 7. Unified Hub Screen (阅办消息 / 校园动态 / 打卡 / 场地 / 思政 / 双创 / 志愿 / 实践 / 共建)
// -------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecondClassroomHubScreen(
    section: SecondClassroomHubSection,
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val sc = state.secondClassroom
    val extra = sc.extra
    val colors = MaterialTheme.colorScheme
    var confirmMarkAllRead by remember { mutableStateOf(false) }

    LaunchedEffect(sc.isLoggedIn, section) {
        if (sc.isLoggedIn) viewModel.loadSecondClassroomHub(section)
    }

    DetailScaffold(
        title = section.title,
        onBack = viewModel::closeDetail,
        actions = {
            IconButton(onClick = { viewModel.loadSecondClassroomHub(section, force = true) }) {
                Icon(Icons.Rounded.Refresh, contentDescription = "刷新")
            }
        },
    ) {
        PullToRefreshBox(
            isRefreshing = sc.hubLoading,
            onRefresh = { viewModel.loadSecondClassroomHub(section, force = true) },
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = PagePadding, end = PagePadding, top = 8.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (sc.hubLoading) {
                    item { LoadingRow("正在同步${section.title}…") }
                }
                when (section) {
                    SecondClassroomHubSection.INBOX -> {
                        val todo = extra.todoSummary
                        item {
                            CampusCard(contentPadding = PaddingValues(16.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    AccentIconBox(Icons.Rounded.Notifications, Accent.BLUE, size = 40.dp, iconSize = 20.dp)
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("待办与消息概览", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "待办 ${todo.totalPending} 项 · 未读消息 ${sc.unreadNoticeCount} 条",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.onSurfaceVariant,
                                        )
                                    }
                                    TextButton(
                                        enabled = !sc.submitting,
                                        onClick = { confirmMarkAllRead = true },
                                    ) { Text("全部已读") }
                                }
                            }
                        }
                        if (!extra.inboxError.isNullOrBlank()) {
                            item { InfoNote(extra.inboxError) }
                        }
                        if (todo.items.isNotEmpty()) {
                            item { SectionHeader(title = "待办事项") }
                            items(todo.items, key = { "todo-${it.id}" }) { t ->
                                CampusCard(contentPadding = PaddingValues(14.dp)) {
                                    Text(t.title, style = MaterialTheme.typography.titleSmall)
                                    if (t.content.isNotBlank()) Text(t.content, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                }
                            }
                        }
                        item { SectionHeader(title = "系统消息", supporting = "共 ${extra.notices.size} 条") }
                        if (extra.inboxLoaded && extra.notices.isEmpty()) {
                            item { EmptyState(Icons.Rounded.Notifications, "暂无待办与系统消息", "学校端返回空列表，有新通知时会实时显示。") }
                        } else {
                            items(extra.notices, key = { "notice-${it.id}" }) { n ->
                                CampusCard(contentPadding = PaddingValues(14.dp)) {
                                    Text(n.title, style = MaterialTheme.typography.titleSmall)
                                    if (n.content.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(3.dp))
                                        Text(n.content, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                    }
                                    if (n.time.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(3.dp))
                                        Text(n.time, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }

                    SecondClassroomHubSection.SQUARE -> {
                        if (!extra.dynamicError.isNullOrBlank()) {
                            item { InfoNote(extra.dynamicError) }
                        } else if (extra.dynamicLoaded && extra.dynamicPosts.isEmpty()) {
                            item { EmptyState(Icons.Rounded.Forum, "暂无校园动态", "当前没有可展示的校园动态。") }
                        } else {
                            item { SectionHeader(title = "校园动态", supporting = "共 ${extra.dynamicTotal} 条") }
                            items(extra.dynamicPosts, key = { "dyn-${it.id}" }) { post ->
                                CampusCard(contentPadding = PaddingValues(15.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(post.authorName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                                            val orgMeta = listOf(post.collegeName, post.majorName).filter { it.isNotBlank() }.joinToString(" · ")
                                            if (orgMeta.isNotBlank()) {
                                                Text(orgMeta, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                        if (post.topicName.isNotBlank()) {
                                            StatusBadge("#${post.topicName}", colors.primaryContainer, colors.onPrimaryContainer)
                                        }
                                    }
                                    if (post.content.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(post.content, style = MaterialTheme.typography.bodyMedium, color = colors.onSurface)
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = listOfNotNull(
                                            post.time.takeIf { it.isNotBlank() },
                                            "赞 ${post.likeCount}",
                                            "评论 ${post.commentCount}",
                                        ).joinToString(" · "),
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = colors.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    SecondClassroomHubSection.CLOCK -> {
                        if (!extra.clockError.isNullOrBlank()) {
                            item { InfoNote(extra.clockError) }
                        } else if (extra.clockLoaded && extra.clockTasks.isEmpty()) {
                            item { EmptyState(Icons.Rounded.Schedule, "今日暂无打卡任务", "已接入 sign/task/list 实时查询，当前无待打卡任务。") }
                        } else {
                            items(extra.clockTasks, key = { "clk-${it.id}" }) { task ->
                                CampusCard(contentPadding = PaddingValues(15.dp)) {
                                    Text(task.title, style = MaterialTheme.typography.titleSmall)
                                    if (task.timeRange.isNotBlank()) Text(task.timeRange, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                                    if (task.detail.isNotBlank()) Text(task.detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                }
                            }
                        }
                    }

                    SecondClassroomHubSection.SITE -> {
                        if (!extra.sitesError.isNullOrBlank()) {
                            item { InfoNote(extra.sitesError) }
                        } else if (extra.sitesLoaded && extra.sites.isEmpty()) {
                            item { EmptyState(Icons.Rounded.Place, "今日暂无开放场地", "已接入 site/list 实时查询，当前日期无可预约场地。") }
                        } else {
                            items(extra.sites, key = { "site-${it.id}" }) { s ->
                                CampusCard(contentPadding = PaddingValues(15.dp)) {
                                    Text(s.name, style = MaterialTheme.typography.titleSmall)
                                    val sub = listOf(s.address, s.capacity.takeIf { it.isNotBlank() }?.let { "容纳 $it 人" }, s.statusText)
                                        .filterNotNull().filter { it.isNotBlank() }.joinToString(" · ")
                                    if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                                }
                            }
                        }
                    }

                    SecondClassroomHubSection.BUILD -> {
                        if (!extra.buildError.isNullOrBlank()) {
                            item { InfoNote(extra.buildError) }
                        } else if (extra.buildLoaded && extra.buildActivities.isEmpty()) {
                            item { EmptyState(Icons.Rounded.Event, "暂无共建活动", "已接入 buildActivity/list 实时查询，学校当前暂无共建活动。") }
                        } else {
                            items(extra.buildActivities, key = { "bld-${it.id}" }) { act ->
                                PlazaActivityCard(
                                    activity = act,
                                    scoreUnit = sc.scoreUnit,
                                    onClick = { viewModel.openDetail(DetailRoute.SecondClassroomActivityDetail(act.id)) },
                                )
                            }
                        }
                    }

                    SecondClassroomHubSection.IDEOLOGY,
                    SecondClassroomHubSection.INNOVATION,
                    SecondClassroomHubSection.VOLUNTEER,
                    SecondClassroomHubSection.PRACTICE -> {
                        val err = extra.specialErrors[section]
                        val itemsList = extra.specialItems[section].orEmpty()
                        val loaded = section in extra.specialLoaded
                        if (!err.isNullOrBlank()) {
                            item { InfoNote(err) }
                        } else if (loaded && itemsList.isEmpty()) {
                            item {
                                EmptyState(
                                    icon = Icons.Rounded.School,
                                    title = "当前暂无${section.title}项目",
                                    description = "已接入学校第二课堂实时接口，当前账号下暂无开放中的${section.title}记录。",
                                )
                            }
                        } else {
                            items(itemsList, key = { "sp-${section.name}-${it.id}" }) { sp ->
                                CampusCard(contentPadding = PaddingValues(15.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(sp.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                        if (sp.tag.isNotBlank()) {
                                            StatusBadge(sp.tag, colors.primaryContainer, colors.onPrimaryContainer)
                                        }
                                    }
                                    if (sp.subtitle.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(sp.subtitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                    }
                                    if (sp.time.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(sp.time, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmMarkAllRead) {
        AlertDialog(
            onDismissRequest = { confirmMarkAllRead = false },
            title = { Text("确认全部标为已读") },
            text = { Text("确定将所有未读系统消息标为已读吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmMarkAllRead = false
                        viewModel.markSecondClassroomNoticesRead()
                    },
                ) { Text("确认") }
            },
            dismissButton = { TextButton(onClick = { confirmMarkAllRead = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun DetailInfoRow(label: String, value: String) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
            modifier = Modifier.width(76.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}
