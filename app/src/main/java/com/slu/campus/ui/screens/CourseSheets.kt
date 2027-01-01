package com.slu.campus.ui.screens

import android.app.TimePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.slu.campus.domain.CourseTimeOverride
import com.slu.campus.domain.SluBellSchedule
import com.slu.campus.online.XqeCourse
import com.slu.campus.online.XqePeriodTime
import com.slu.campus.online.weekdayLabel
import com.slu.campus.ui.components.AccentIconBox
import com.slu.campus.ui.components.CampusCard
import com.slu.campus.ui.components.ChoicePill
import com.slu.campus.ui.components.LocalGlassScene
import com.slu.campus.ui.components.liquidGlassSurface
import com.slu.campus.ui.theme.LocalAppearanceConfig
import com.slu.campus.ui.theme.accentColors

/** Keep the window's full constraints for the bottom anchor. The content, including
 * the header and bottom inset, is drawn through one lens and limited before scrolling. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimetableSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    heightFraction: Float = 0.85f,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val radius = (LocalAppearanceConfig.current.cardCornerRadiusDp + 6).dp
    val shape = RoundedCornerShape(topStart = radius, topEnd = radius)
    val glass = LocalGlassScene.current != null
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        shape = shape,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        containerColor = if (glass) Color.Transparent else colors.background,
        contentColor = colors.onBackground,
        dragHandle = null,
    ) {
        Column(
            Modifier.fillMaxWidth().layout { measurable, constraints ->
                val limit = minOf(640.dp.roundToPx(), (constraints.maxHeight * heightFraction).toInt())
                val body = measurable.measure(constraints.copy(minHeight = 0, maxHeight = limit))
                layout(body.width, body.height) { body.placeRelative(0, 0) }
            }.then(modifier)
                .then(if (glass) Modifier.liquidGlassSurface(shape, control = false, panel = true) else Modifier)
                .navigationBarsPadding(),
        ) {
            Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                Spacer(Modifier.width(36.dp).height(4.dp).background(colors.onSurface.copy(alpha = 0.32f), CircleShape))
            }
            content()
        }
    }
}

@Composable
private fun CourseSheet(
    title: String,
    onDismiss: () -> Unit,
    onCancel: (() -> Unit)? = null,
    onSave: (() -> Unit)? = null,
    canSave: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    TimetableSheet(onDismiss, Modifier.testTag("courseSheet"), heightFraction = 0.75f) {
        if (onCancel != null) BackHandler(onBack = onCancel)
        Row(
            Modifier.fillMaxWidth().padding(start = if (onCancel == null) 20.dp else 8.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onCancel != null) TextButton(onClick = onCancel) { Text("取消") }
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold, color = colors.onBackground,
                textAlign = if (onCancel == null) TextAlign.Start else TextAlign.Center)
            if (onSave != null) {
                TextButton(onClick = onSave, enabled = canSave) { Text("保存") }
            } else {
                IconButton(onClick = onDismiss) {
                    Box(Modifier.size(32.dp).background(colors.onSurface.copy(alpha = 0.07f), CircleShape),
                        contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Close, contentDescription = "关闭$title",
                            tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
        key(title) {
            Column(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()).testTag("courseBody")
                    .padding(horizontal = 16.dp).padding(top = 2.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content,
            )
        }
    }
}

// A single lens covers the header, gutters, actions and insets. Only solid and
// frosted sheets need separate card backgrounds.
@Composable
private fun CourseGroup(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    if (LocalGlassScene.current == null) {
        CampusCard(modifier = modifier, onClick = onClick, contentPadding = contentPadding, content = content)
    } else {
        Column(
            modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(contentPadding),
            content = content,
        )
    }
}

@Composable
internal fun ConflictCoursesSheet(
    courses: List<XqeCourse>,
    onSelect: (XqeCourse) -> Unit,
    onDismiss: () -> Unit,
) {
    CourseSheet("该时段有多门课程", onDismiss) {
        courses.forEachIndexed { index, course ->
            if (index > 0 && LocalGlassScene.current != null) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            CourseGroup(onClick = { onSelect(course) }, contentPadding = PaddingValues(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AccentIconBox(Icons.Rounded.CalendarMonth, courseAccent(course), size = 38.dp, iconSize = 20.dp)
                    Column(Modifier.weight(1f)) {
                        Text(course.name, style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface)
                        Text(listOf(course.sectionLabel, course.room.ifBlank { "地点待定" },
                            course.teacher.ifBlank { "教师待定" }).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

private data class CourseScheduleDraft(
    val room: String,
    val start: String,
    val end: String,
) {
    val anyTime = start.isNotBlank() || end.isNotBlank()
    val parsed = SluBellSchedule.parseTimeOverride(start, end)
    val error = when {
        !anyTime || parsed != null -> null
        start.isBlank() || end.isBlank() -> "请同时填写上课与下课时间，或全部留空"
        SluBellSchedule.normalizeClockTime(start) == null ||
            SluBellSchedule.normalizeClockTime(end) == null -> "请按 24 小时制输入时间，例如 08:30"
        else -> "下课时间需要晚于上课时间"
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun XqeCourseSheet(
    course: XqeCourse,
    onDismiss: () -> Unit,
    teacherCode: String = course.teacherCode,
    periodTimes: Map<Int, XqePeriodTime> = emptyMap(),
    hasCustomRoom: Boolean = false,
    customTime: CourseTimeOverride? = null,
    onSaveCustomSchedule: ((room: String, startTime: String, endTime: String) -> Boolean)? = null,
    onViewTeacherTimetable: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val accent = accentColors(courseAccent(course))
    val building = remember(course.room) { SluBellSchedule.detectBuildingGroup(course.room) }
    val canEdit = onSaveCustomSchedule != null
    var draft by remember(course.id) { mutableStateOf<CourseScheduleDraft?>(null) }
    val editor = draft

    fun save(room: String, start: String, end: String) {
        if (onSaveCustomSchedule?.invoke(room, start, end) == true) draft = null
    }

    CourseSheet(
        title = if (editor != null) "地点与时间" else "课程详情",
        onDismiss = onDismiss,
        onCancel = if (editor != null) ({ draft = null }) else null,
        onSave = if (editor != null) ({ save(editor.room, editor.start, editor.end) }) else null,
        canSave = editor?.error == null,
    ) {
        if (editor != null) {
            CourseScheduleEditor(
                course = course,
                periodTimes = periodTimes,
                draft = editor,
                onChange = { draft = it },
                onReset = if (hasCustomRoom || customTime != null) ({ save("", "", "") }) else null,
            )
            return@CourseSheet
        }
        CourseGroup(modifier = Modifier.testTag("courseSummary"), contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AccentIconBox(Icons.Rounded.CalendarMonth, courseAccent(course), size = 42.dp, iconSize = 22.dp)
                Text(course.name, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                    color = colors.onSurface, fontWeight = FontWeight.Bold)
            }
            FlowRow(
                Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(course.timeRange, Modifier.alignByBaseline(), style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                    color = lerp(accent.content, colors.onSurface, 0.4f), fontWeight = FontWeight.SemiBold)
                Text("${weekdayLabel(course.weekday)} · ${course.sectionLabel}",
                    Modifier.alignByBaseline(), style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
            }
            HorizontalDivider(Modifier.padding(vertical = 10.dp), color = colors.outlineVariant.copy(alpha = 0.7f))
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                CourseField("地点", course.room.ifBlank { "地点待定" } + if (hasCustomRoom) "（手动）" else "")
                CourseField("教师", course.teacher.ifBlank { "教师待定" })
                CourseField("教学周", course.weeksText.ifBlank { "以教务为准" })
                if (canEdit) {
                    CourseField("作息来源", when {
                        customTime != null && building != null -> "自定义时间（覆盖${building.shortLabel}）"
                        customTime != null -> "自定义时间"
                        else -> building?.label ?: "默认作息"
                    })
                }
                if (course.teachingClass.isNotBlank()) CourseField("教学班", course.teachingClass)
                if (course.courseCode.isNotBlank()) CourseField("课程代码", course.courseCode)
                if (teacherCode.isNotBlank()) CourseField("教师工号", teacherCode)
                if (course.studentCount.isNotBlank()) CourseField("选课人数", "${course.studentCount} 人")
            }
        }
        if (canEdit || onViewTeacherTimetable != null) {
            CourseGroup(modifier = Modifier.testTag("courseActions")) {
                if (LocalGlassScene.current != null) HorizontalDivider(color = colors.onSurface.copy(alpha = 0.16f))
                if (canEdit) {
                    CourseAction(Icons.Rounded.Edit, "自定义上课地点与时间") {
                        draft = CourseScheduleDraft(
                            course.room, customTime?.startTime.orEmpty(), customTime?.endTime.orEmpty(),
                        )
                    }
                }
                if (canEdit && onViewTeacherTimetable != null) {
                    HorizontalDivider(Modifier.padding(start = 48.dp, end = 16.dp), color = colors.outlineVariant)
                }
                if (onViewTeacherTimetable != null) {
                    CourseAction(Icons.Rounded.Person, "查看教师课表", onViewTeacherTimetable)
                }
            }
        }
        Text("调停课安排以教务系统为准", modifier = Modifier.padding(horizontal = 4.dp),
            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CourseField(label: String, value: String) {
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.bodyMedium
    val em = with(LocalDensity.current) { style.fontSize.toDp() }
    // Values that do not fit beside a label get the full next line, including at large font scales.
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(label, Modifier.width(em * 4 + 2.dp), style = style, color = lerp(colors.onSurfaceVariant, colors.onSurface, 0.5f))
        Text(value, style = style, color = colors.onSurface, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun CourseAction(icon: ImageVector, title: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 52.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
        Text(title, Modifier.weight(1f), color = colors.onSurface, style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium)
        Icon(Icons.Rounded.ChevronRight, contentDescription = null,
            tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
    }
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CourseScheduleEditor(
    course: XqeCourse,
    periodTimes: Map<Int, XqePeriodTime>,
    draft: CourseScheduleDraft,
    onChange: (CourseScheduleDraft) -> Unit,
    onReset: (() -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    val roomDraft = draft.room
    val building = remember(roomDraft) { SluBellSchedule.detectBuildingGroup(roomDraft) }
    val displayRoom = remember(roomDraft) { SluBellSchedule.formatRoomDisplay(roomDraft) }
    val autoRange = remember(course, roomDraft, periodTimes) {
        SluBellSchedule.previewBuildingTimeRange(course, roomDraft, periodTimes)
    }
    CourseGroup(contentPadding = PaddingValues(14.dp)) {
        OutlinedTextField(
            value = roomDraft,
            onValueChange = { onChange(draft.copy(room = it.take(36))) },
            modifier = Modifier.fillMaxWidth().testTag("courseRoom"),
            singleLine = true,
            label = { Text("上课教室 / 楼栋") },
            placeholder = { Text("例如 B203") },
            shape = RoundedCornerShape(14.dp),
        )
        FlowRow(
            Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SluBellSchedule.QUICK_BUILDING_PRESETS.forEach { (label, value) ->
                ChoicePill(
                    text = label,
                    selected = building == SluBellSchedule.detectBuildingGroup(value),
                    onClick = { onChange(draft.copy(room = value)) },
                )
            }
        }
        Text(
            listOfNotNull(displayRoom.takeIf { it.isNotBlank() && it != roomDraft.trim() },
                building?.shortLabel ?: "默认作息", autoRange.takeIf { it.isNotBlank() }).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
    }
    CourseGroup(contentPadding = PaddingValues(14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("自定义时间（选填）", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface)
            TextButton(
                onClick = { onChange(draft.copy(start = "", end = "")) },
                enabled = draft.anyTime,
            ) { Text("清空") }
        }
        CourseTimeField("上课", "courseStart", draft.start, course.startTime, draft.error != null) {
            onChange(draft.copy(start = it))
        }
        CourseTimeField("下课", "courseEnd", draft.end, course.endTime, draft.error != null) {
            onChange(draft.copy(end = it))
        }
        Text(
            draft.error ?: draft.parsed?.let { "将使用自定义时间 ${it.startTime}–${it.endTime}" }
                ?: "时间留空时，按楼栋自动匹配作息",
            modifier = Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = if (draft.error == null) colors.onSurfaceVariant else colors.error,
        )
    }
    if (onReset != null) {
        TextButton(onClick = onReset, modifier = Modifier.fillMaxWidth()) { Text("恢复默认") }
    }
}

@Composable
private fun CourseTimeField(
    label: String,
    tag: String,
    value: String,
    fallback: String,
    isError: Boolean,
    onChange: (String) -> Unit,
) {
    val context = LocalContext.current
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.take(5)) },
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp).testTag(tag),
        singleLine = true,
        label = { Text("${label}时间") },
        placeholder = { Text(fallback) },
        shape = RoundedCornerShape(14.dp),
        isError = isError,
        trailingIcon = {
            IconButton(onClick = {
                val base = SluBellSchedule.normalizeClockTime(value)
                    ?: SluBellSchedule.normalizeClockTime(fallback) ?: "08:15"
                val (hour, minute) = base.split(':')
                TimePickerDialog(
                    context,
                    { _, h, m -> onChange("%02d:%02d".format(h, m)) },
                    hour.toInt(), minute.toInt(), true,
                ).show()
            }) {
                Icon(Icons.Rounded.Schedule, contentDescription = "点选$label")
            }
        },
    )
}
