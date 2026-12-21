package com.slu.campus.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonSearch
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slu.campus.data.Accent
import com.slu.campus.data.TimetableAppearance
import com.slu.campus.online.XqeCourse
import com.slu.campus.online.XqeCourseSearchItem
import com.slu.campus.online.XqeTeacherRef
import com.slu.campus.online.XqeWeek
import com.slu.campus.online.dateForXqeWeekday
import com.slu.campus.online.formatCacheTimestamp
import com.slu.campus.online.weekdayLabel
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.components.AccentIconBox
import com.slu.campus.ui.components.CampusCard
import com.slu.campus.ui.components.DetailLabeledRow
import com.slu.campus.ui.components.EmptyState
import com.slu.campus.ui.components.InfoNote
import com.slu.campus.ui.components.LoadingRow
import com.slu.campus.ui.components.PagePadding
import com.slu.campus.ui.components.PrimaryActionButton
import com.slu.campus.ui.components.SectionHeader
import com.slu.campus.ui.components.StatusBadge
import com.slu.campus.ui.theme.accentColors
import com.slu.campus.ui.theme.isDarkSurface

private fun teacherBlockOpacityFactor(alpha: Float): Float {
    val value = alpha.coerceIn(0.45f, 1f)
    return if (value >= 0.92f) {
        1f + (value - 0.92f) / 0.08f * 0.5f
    } else {
        value / 0.92f
    }
}

private data class TeacherCourseSlot(
    val startSection: Int,
    val endSection: Int,
    val courses: List<XqeCourse>,
) {
    val span: Int get() = (endSection - startSection + 1).coerceAtLeast(1)
}

private fun clusterTeacherDayCourses(courses: List<XqeCourse>): List<TeacherCourseSlot> {
    if (courses.isEmpty()) return emptyList()
    val sorted = courses
        .filter { it.startSection >= 1 && it.endSection >= it.startSection }
        .sortedWith(compareBy({ it.startSection }, { it.endSection }, { it.name }))
    if (sorted.isEmpty()) return emptyList()
    val out = mutableListOf<TeacherCourseSlot>()
    var group = mutableListOf(sorted.first())
    var gStart = sorted.first().startSection
    var gEnd = sorted.first().endSection
    for (c in sorted.drop(1)) {
        if (c.startSection <= gEnd) {
            group.add(c)
            gEnd = maxOf(gEnd, c.endSection)
        } else {
            out += TeacherCourseSlot(gStart, gEnd, group.toList())
            group = mutableListOf(c)
            gStart = c.startSection
            gEnd = c.endSection
        }
    }
    out += TeacherCourseSlot(gStart, gEnd, group.toList())
    return out
}

/**
 * Integrated Teacher Timetable & Whole-School Course Search view embedded inside TimetableScreen.
 * Uses `oriCk/kc` for searching any teacher or course across the school and `getKb/kbdetail_bz`
 * (`usertype=TEA`, `userId=<schoolCode>_<jsdm>`) to render any teacher's weekly timetable.
 */
@Composable
internal fun TimetableTeacherView(
    state: CampusUiState,
    viewModel: CampusViewModel,
    hasBackground: Boolean = false,
    timetableStyle: TimetableAppearance = TimetableAppearance(),
) {
    val academic = state.xqe.academic
    val selectedTeacher = academic.selectedTeacher
    if (selectedTeacher != null) {
        TeacherWeeklyTimetablePane(
            state = state,
            teacher = selectedTeacher,
            viewModel = viewModel,
            hasBackground = hasBackground,
            timetableStyle = timetableStyle,
        )
    } else {
        TeacherSearchPane(
            state = state,
            viewModel = viewModel,
            hasBackground = hasBackground,
        )
    }
}

@Composable
private fun TeacherSearchPane(
    state: CampusUiState,
    viewModel: CampusViewModel,
    hasBackground: Boolean,
) {
    val xqe = state.xqe
    val academic = xqe.academic
    val colors = MaterialTheme.colorScheme
    val keyboard = LocalSoftwareKeyboardController.current
    var queryInput by rememberSaveable(academic.teacherSearchQuery) {
        mutableStateOf(academic.teacherSearchQuery)
    }
    val activeTermCode = academic.teacherTermCode
        ?: xqe.terms.firstOrNull { it.isCurrent }?.code
        ?: xqe.selectedTerm?.code
    val activeTermLabel = xqe.terms.firstOrNull { it.code == activeTermCode }?.shortLabel
        ?: activeTermCode.orEmpty()

    // Extract the student's own teachers from currently synced timetable for 1-tap lookup.
    val myTeachers = remember(xqe.week, xqe.nextWeekCache) {
        val all = buildList {
            xqe.week?.allCourses?.let(::addAll)
            xqe.nextWeekCache?.allCourses?.let(::addAll)
        }
        val grouped = linkedMapOf<String, Pair<String, MutableSet<String>>>()
        all.forEach { c ->
            val name = c.teacher.trim()
            if (name.isBlank()) return@forEach
            val key = c.teacherCode.trim().ifBlank { "name:$name" }
            val existing = grouped[key]
            if (existing == null) {
                grouped[key] = name to linkedSetOf(c.name)
            } else {
                existing.second.add(c.name)
            }
        }
        grouped.entries.map { (key, pair) ->
            XqeTeacherRef(
                code = if (key.startsWith("name:")) "" else key,
                name = pair.first,
                sampleCourses = pair.second.toList(),
            )
        }
    }

    // Deduplicate teachers returned by oriCk/kc search.
    val matchedTeachers = remember(academic.teacherSearchResults) {
        val grouped = linkedMapOf<String, Pair<String, MutableSet<String>>>()
        academic.teacherSearchResults.forEach { item ->
            val code = item.teacherCode.trim()
            val name = item.teacherName.trim()
            if (code.isBlank() || name.isBlank()) return@forEach
            val existing = grouped[code]
            if (existing == null) {
                grouped[code] = name to linkedSetOf(item.displayCourseName)
            } else {
                existing.second.add(item.displayCourseName)
            }
        }
        grouped.entries.map { (code, pair) ->
            XqeTeacherRef(code = code, name = pair.first, sampleCourses = pair.second.toList())
        }
    }

    fun submitSearch() {
        keyboard?.hide()
        viewModel.searchXqeTeachersAndCourses(queryInput, page = 1)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = PagePadding, end = PagePadding, top = 6.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "tea-search-bar") {
            CampusCard(contentPadding = PaddingValues(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "查教师课表 · 全校课程检索",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    if (activeTermLabel.isNotBlank()) {
                        StatusBadge(
                            text = activeTermLabel,
                            containerColor = colors.primaryContainer,
                            contentColor = colors.onPrimaryContainer,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = queryInput,
                        onValueChange = { queryInput = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("输入教师姓名或课程名（如 周君、高等数学）") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            if (queryInput.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        queryInput = ""
                                        viewModel.searchXqeTeachersAndCourses("")
                                    },
                                ) {
                                    Icon(Icons.Rounded.Clear, contentDescription = "清空")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = if (hasBackground) colors.surface.copy(alpha = 0.85f) else colors.surface,
                            unfocusedContainerColor = if (hasBackground) colors.surface.copy(alpha = 0.72f) else colors.surface,
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submitSearch() }),
                    )
                    Surface(
                        onClick = ::submitSearch,
                        enabled = queryInput.trim().isNotEmpty() && !academic.teacherSearchLoading,
                        shape = RoundedCornerShape(14.dp),
                        color = if (queryInput.trim().isNotEmpty()) colors.primary else colors.surfaceContainerHighest,
                    ) {
                        Text(
                            text = "搜索",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = if (queryInput.trim().isNotEmpty()) colors.onPrimary else colors.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        )
                    }
                }
            }
        }

        // Quick 1-tap access to student's own course teachers
        if (myTeachers.isNotEmpty()) {
            item(key = "tea-my-teachers") {
                CampusCard(contentPadding = PaddingValues(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "我的任课老师",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = colors.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "点击直达课表",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        myTeachers.forEach { teacher ->
                            Surface(
                                onClick = {
                                    if (teacher.code.isNotBlank()) {
                                        viewModel.openXqeTeacherTimetable(teacher)
                                    } else {
                                        queryInput = teacher.name
                                        viewModel.searchXqeTeachersAndCourses(teacher.name, page = 1)
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = colors.surfaceContainerHigh,
                                border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.55f)),
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                ) {
                                    Text(
                                        text = teacher.name,
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.onSurface,
                                    )
                                    val firstCourse = teacher.sampleCourses.firstOrNull().orEmpty()
                                    if (firstCourse.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = firstCourse,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                            color = colors.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (academic.teacherSearchLoading && academic.teacherSearchResults.isEmpty()) {
            item(key = "tea-search-loading") { LoadingRow("正在检索全校教师与课程…") }
        }
        if (!academic.teacherSearchError.isNullOrBlank()) {
            item(key = "tea-search-error") { InfoNote(academic.teacherSearchError) }
        }

        if (matchedTeachers.isNotEmpty()) {
            item(key = "tea-matched-hdr") {
                SectionHeader(
                    title = "匹配到的教师",
                    supporting = "${matchedTeachers.size} 位 · 点击查看完整周课表",
                )
            }
            items(matchedTeachers, key = { "tea-ref-${it.code}" }) { teacher ->
                CampusCard(
                    onClick = { viewModel.openXqeTeacherTimetable(teacher) },
                    contentPadding = PaddingValues(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AccentIconBox(
                            icon = Icons.Rounded.Person,
                            accent = Accent.BLUE,
                            size = 42.dp,
                            iconSize = 21.dp,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = teacher.name,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = colors.onSurface,
                                )
                                Text(
                                    text = "工号 ${teacher.code}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = colors.onSurfaceVariant,
                                )
                            }
                            if (teacher.sampleCourses.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = teacher.sampleCourses.take(3).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        StatusBadge(
                            text = "周课表",
                            containerColor = colors.primaryContainer,
                            contentColor = colors.onPrimaryContainer,
                        )
                    }
                }
            }
        }

        if (academic.teacherSearchResults.isNotEmpty()) {
            item(key = "tea-courses-hdr") {
                SectionHeader(
                    title = "全校排课明细（蹭课参考）",
                    supporting = "已加载 ${academic.teacherSearchResults.size} 条",
                )
            }
            items(
                academic.teacherSearchResults.indices.toList(),
                key = { idx -> "tea-course-$idx-${academic.teacherSearchResults[idx].teachingClassCode}" },
            ) { idx ->
                val item = academic.teacherSearchResults[idx]
                TeacherSearchCourseCard(
                    item = item,
                    onOpenTeacher = {
                        if (item.teacherCode.isNotBlank()) {
                            viewModel.openXqeTeacherTimetable(
                                XqeTeacherRef(
                                    code = item.teacherCode,
                                    name = item.teacherName.ifBlank { item.teacherCode },
                                    sampleCourses = listOf(item.displayCourseName),
                                ),
                            )
                        }
                    },
                )
            }
            if (academic.teacherSearchHasMore) {
                item(key = "tea-load-more") {
                    if (academic.teacherSearchLoading) {
                        LoadingRow("正在加载下一页…")
                    } else {
                        Surface(
                            onClick = {
                                viewModel.searchXqeTeachersAndCourses(
                                    academic.teacherSearchQuery,
                                    page = academic.teacherSearchPage + 1,
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = colors.surfaceContainerHigh,
                            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
                        ) {
                            Text(
                                text = "加载更多排课记录",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.primary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 12.dp),
                            )
                        }
                    }
                }
            }
        } else if (academic.teacherSearchLoaded && !academic.teacherSearchLoading && academic.teacherSearchError.isNullOrBlank()) {
            item(key = "tea-empty-search") {
                EmptyState(
                    icon = Icons.Rounded.PersonSearch,
                    title = "未找到匹配的教师或课程",
                    description = "可以尝试缩短关键字（例如只输入姓氏或课程简称）后重新搜索。",
                )
            }
        } else if (!academic.teacherSearchLoaded && myTeachers.isEmpty()) {
            item(key = "tea-hint") {
                EmptyState(
                    icon = Icons.Rounded.PersonSearch,
                    title = "搜索任意老师或全校课程",
                    description = "输入教师姓名或课程关键字即可查看排课地点、上课班次，并直接进入该老师的完整周课表。",
                )
            }
        }
    }
}

@Composable
private fun TeacherSearchCourseCard(
    item: XqeCourseSearchItem,
    onOpenTeacher: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    CampusCard(
        onClick = if (item.teacherCode.isNotBlank()) onOpenTeacher else null,
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) {
            Text(
                text = item.displayCourseName,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (item.teacherName.isNotBlank()) {
                Spacer(modifier = Modifier.width(8.dp))
                StatusBadge(
                    text = item.teacherName,
                    containerColor = colors.secondaryContainer,
                    contentColor = colors.onSecondaryContainer,
                )
            }
        }
        if (item.scheduleText.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(14.dp), tint = colors.primary)
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = item.scheduleText,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = colors.primary,
                )
            }
        }
        if (item.location.isNotBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.LocationOn, contentDescription = null, modifier = Modifier.size(14.dp), tint = colors.onSurfaceVariant)
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = item.location,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
        val classMeta = listOfNotNull(
            item.classNames.takeIf { it.isNotBlank() },
            item.studentCount.takeIf { it.isNotBlank() }?.let { "${it}人" },
        ).joinToString(" · ")
        if (classMeta.isNotBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Groups, contentDescription = null, modifier = Modifier.size(14.dp), tint = colors.onSurfaceVariant)
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = classMeta,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TeacherWeeklyTimetablePane(
    state: CampusUiState,
    teacher: XqeTeacherRef,
    viewModel: CampusViewModel,
    hasBackground: Boolean,
    timetableStyle: TimetableAppearance,
) {
    val xqe = state.xqe
    val academic = xqe.academic
    val colors = MaterialTheme.colorScheme
    val week = academic.teacherWeek
    val selectedWeek = academic.teacherWeekNumber
    val maxWeek = academic.teacherMaxWeek.coerceAtLeast(1)
    val currentTerm = xqe.terms.firstOrNull { it.isCurrent } ?: xqe.terms.firstOrNull()
    val activeTermCode = academic.teacherTermCode ?: currentTerm?.code.orEmpty()
    val activeTerm = xqe.terms.firstOrNull { it.code == activeTermCode }
    val isCurrentTerm = activeTermCode == currentTerm?.code
    val controlSurface = if (hasBackground) colors.surface.copy(alpha = 0.78f) else colors.surface
    val controlBorder = colors.outlineVariant.copy(alpha = if (hasBackground) 0.58f else 0.78f)

    var viewMode by rememberSaveable { mutableIntStateOf(0) } // 0 = 网格, 1 = 列表
    var showWeekSheet by remember { mutableStateOf(false) }
    var showTermSheet by remember { mutableStateOf(false) }
    var inspectedCourse by remember { mutableStateOf<XqeCourse?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        // Teacher header bar inside a soft translucent strip for legibility on custom wallpapers
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            shape = RoundedCornerShape(16.dp),
            color = controlSurface,
            border = BorderStroke(1.dp, controlBorder),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    onClick = viewModel::clearSelectedXqeTeacher,
                    shape = RoundedCornerShape(50),
                    color = colors.primaryContainer.copy(alpha = 0.75f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回搜索",
                            modifier = Modifier.size(15.dp),
                            tint = colors.onPrimaryContainer,
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "换老师",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.onPrimaryContainer,
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${teacher.name} 老师",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "工号 ${teacher.code}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colors.surfaceVariant.copy(alpha = 0.75f),
                    border = BorderStroke(1.dp, controlBorder),
                ) {
                    Row(modifier = Modifier.padding(2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        listOf("网格", "列表").forEachIndexed { idx, label ->
                            val selected = viewMode == idx
                            Surface(
                                onClick = { viewMode = idx },
                                shape = RoundedCornerShape(8.dp),
                                color = if (selected) colors.primary else Color.Transparent,
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    ),
                                    color = if (selected) colors.onPrimary else colors.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Term + Week stepper bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (xqe.terms.isNotEmpty()) {
                Surface(
                    onClick = { showTermSheet = true },
                    shape = RoundedCornerShape(12.dp),
                    color = controlSurface,
                    border = BorderStroke(1.dp, controlBorder),
                ) {
                    Text(
                        text = activeTerm?.shortLabel ?: "切换学期",
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            if (!isCurrentTerm || selectedWeek != xqe.currentWeek) {
                Surface(
                    onClick = {
                        val term = currentTerm?.code ?: activeTermCode
                        viewModel.openXqeTeacherTimetable(teacher, termCode = term, week = xqe.currentWeek)
                    },
                    shape = RoundedCornerShape(50),
                    color = colors.primaryContainer,
                ) {
                    Text(
                        text = "本周",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = controlSurface,
                border = BorderStroke(1.dp, controlBorder),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { if (selectedWeek > 1) viewModel.selectXqeTeacherWeek(selectedWeek - 1) },
                        enabled = selectedWeek > 1 && !academic.teacherWeekLoading,
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(Icons.Rounded.ChevronLeft, contentDescription = "上一周", modifier = Modifier.size(18.dp))
                    }
                    Text(
                        text = "第 $selectedWeek 周",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = colors.onSurface,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showWeekSheet = true }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                    IconButton(
                        onClick = { if (selectedWeek < maxWeek) viewModel.selectXqeTeacherWeek(selectedWeek + 1) },
                        enabled = selectedWeek < maxWeek && !academic.teacherWeekLoading,
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(Icons.Rounded.ChevronRight, contentDescription = "下一周", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        if (academic.teacherWeekFromCache && week != null) {
            val ts = formatCacheTimestamp(academic.teacherWeekUpdatedAtMs)
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                InfoNote("学校服务器暂不可连接，当前展示教师课表本地缓存${if (ts.isNotBlank()) "（更新于 $ts）" else ""}。")
            }
        }

        // Body
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                academic.teacherWeekLoading && week == null -> {
                    Box(modifier = Modifier.fillMaxSize().padding(PagePadding), contentAlignment = Alignment.TopCenter) {
                        CampusCard(contentPadding = PaddingValues(14.dp)) {
                            LoadingRow("正在加载 ${teacher.name} 老师第 $selectedWeek 周课表…")
                        }
                    }
                }
                !academic.teacherWeekError.isNullOrBlank() && week == null -> {
                    Box(modifier = Modifier.fillMaxSize().padding(PagePadding)) {
                        InfoNote(academic.teacherWeekError)
                    }
                }
                week != null && week.allCourses.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize().padding(PagePadding), contentAlignment = Alignment.Center) {
                        CampusCard(contentPadding = PaddingValues(16.dp)) {
                            EmptyState(
                                icon = Icons.Rounded.CalendarMonth,
                                title = "第 $selectedWeek 周暂无排课",
                                description = "可以切换其他教学周或学期查看 ${teacher.name} 老师的课程安排。",
                            )
                        }
                    }
                }
                week != null && viewMode == 0 -> {
                    TeacherWeekGrid(
                        week = week,
                        hasBackground = hasBackground,
                        timetableStyle = timetableStyle,
                        onInspect = { inspectedCourse = it },
                    )
                }
                week != null -> {
                    TeacherWeekAgendaList(
                        week = week,
                        onInspect = { inspectedCourse = it },
                    )
                }
            }
        }
    }

    inspectedCourse?.let { course ->
        TeacherCourseDetailSheet(
            course = course,
            teacherCode = teacher.code,
            onDismiss = { inspectedCourse = null },
        )
    }

    if (showWeekSheet) {
        ModalBottomSheet(
            onDismissRequest = { showWeekSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = colors.surface,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            dragHandle = { BottomSheetDefaults.DragHandle() },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 26.dp),
            ) {
                Text("选择教学周", style = MaterialTheme.typography.titleLarge)
                Spacer(modifier = Modifier.height(12.dp))
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    (1..maxWeek).chunked(5).forEach { rowWeeks ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            rowWeeks.forEach { wk ->
                                val selected = wk == selectedWeek
                                Surface(
                                    onClick = {
                                        showWeekSheet = false
                                        viewModel.selectXqeTeacherWeek(wk)
                                    },
                                    modifier = Modifier.weight(1f).height(42.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) colors.primary else colors.surfaceVariant.copy(alpha = 0.45f),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "第${wk}周",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (selected) colors.onPrimary else colors.onSurface,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        )
                                    }
                                }
                            }
                            repeat(5 - rowWeeks.size) { Spacer(modifier = Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }

    if (showTermSheet && xqe.terms.isNotEmpty()) {
        ModalBottomSheet(
            onDismissRequest = { showTermSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = colors.surface,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            dragHandle = { BottomSheetDefaults.DragHandle() },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 26.dp),
            ) {
                Text("选择学期", style = MaterialTheme.typography.titleLarge)
                Spacer(modifier = Modifier.height(12.dp))
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    xqe.terms.forEach { term ->
                        val selected = term.code == activeTermCode
                        Surface(
                            onClick = {
                                showTermSheet = false
                                if (term.code != activeTermCode) viewModel.selectXqeTeacherTerm(term.code)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) colors.primaryContainer.copy(alpha = 0.65f) else colors.surfaceVariant.copy(alpha = 0.35f),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(term.shortLabel, style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
                                    Text(term.name, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                }
                                if (term.isCurrent) {
                                    StatusBadge("当前", colors.primary, colors.onPrimary)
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
private fun TeacherWeekGrid(
    week: XqeWeek,
    hasBackground: Boolean,
    timetableStyle: TimetableAppearance,
    onInspect: (XqeCourse) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val isDark = isDarkSurface()
    val weekendHasCourses = week.coursesFor(6).isNotEmpty() || week.coursesFor(7).isNotEmpty()
    val visibleDays = if (weekendHasCourses) 1..7 else 1..5
    val maxCourseSec = week.allCourses.maxOfOrNull { it.endSection } ?: 0
    val sectionCount = maxOf(12, maxCourseSec)
    val cellHeight = timetableStyle.gridCellHeightDp.dp
    val gridHeight = cellHeight * sectionCount + 8.dp
    val gridLineColor = colors.outlineVariant.copy(alpha = 0.45f)
    val verticalLineColor = colors.outlineVariant.copy(alpha = 0.34f)
    val cornerRadius = timetableStyle.courseCornerRadiusDp.dp
    val blockShape = RoundedCornerShape(cornerRadius)

    Column(modifier = Modifier.fillMaxSize()) {
        // Frosted day header matching TimetableScreen
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = if (hasBackground) colors.surface.copy(alpha = 0.64f) else colors.surface,
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.width(34.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = "节",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    for (day in visibleDays) {
                        val date = dateForXqeWeekday(week.firstMonday, week.week, day)
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = weekdayLabel(day),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.onSurface,
                            )
                            if (date != null) {
                                Text(
                                    text = "${date.monthValue}/${date.dayOfMonth}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontFeatureSettings = "tnum"),
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.55f))
            }
        }

        // Scrollable 1..12 grid over frosted backdrop
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(if (hasBackground) colors.surface.copy(alpha = 0.56f) else colors.surface)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            // Left section column
            Column(modifier = Modifier.width(34.dp).height(gridHeight)) {
                for (sec in 1..sectionCount) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(cellHeight),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "$sec",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum",
                            ),
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }
            // Day columns
            for (day in visibleDays) {
                val slots = remember(week, day) { clusterTeacherDayCourses(week.coursesFor(day)) }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(gridHeight)
                        .drawBehind {
                            if (!timetableStyle.showGridLines) return@drawBehind
                            val rowH = cellHeight.toPx()
                            for (i in 0..sectionCount) {
                                val y = (i * rowH).coerceAtMost(size.height - 1f)
                                drawLine(gridLineColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                            }
                            drawLine(verticalLineColor, Offset(0f, 0f), Offset(0f, size.height), strokeWidth = 1f)
                        },
                ) {
                    slots.forEach { slot ->
                        val course = slot.courses.first()
                        val accent = accentColors(courseAccent(course))
                        val effectiveAlpha = (accent.container.alpha * teacherBlockOpacityFactor(timetableStyle.courseCardAlpha))
                            .coerceIn(0f, 0.34f)
                        // Layer subtle frosted base beneath pastel tint so text contrast stays high over any wallpaper
                        val surfaceBase = colors.surface.copy(alpha = if (hasBackground) (if (isDark) 0.56f else 0.72f) else 0f)
                        val tintColor = accent.container.copy(alpha = effectiveAlpha)
                        val glass = timetableStyle.useGlassCourseBlock
                        val top = cellHeight * (slot.startSection - 1) + 2.dp
                        val cardH = cellHeight * slot.span - 4.dp
                        val cardBgModifier = Modifier
                            .background(surfaceBase, blockShape)
                            .background(tintColor, blockShape)
                            .then(
                                if (glass) {
                                    Modifier.background(
                                        Brush.verticalGradient(
                                            listOf(Color.White.copy(alpha = if (isDark) 0.12f else 0.28f), Color.Transparent),
                                        ),
                                        blockShape,
                                    )
                                } else {
                                    Modifier
                                },
                            )
                        Surface(
                            onClick = { onInspect(course) },
                            modifier = Modifier
                                .offset(y = top)
                                .padding(horizontal = 1.5.dp)
                                .height(cardH)
                                .fillMaxWidth()
                                .then(cardBgModifier),
                            shape = blockShape,
                            color = Color.Transparent,
                            border = if (glass) {
                                BorderStroke(
                                    1.dp,
                                    Brush.linearGradient(
                                        listOf(
                                            Color.White.copy(alpha = if (isDark) 0.30f else 0.72f),
                                            accent.content.copy(alpha = 0.34f),
                                            accent.content.copy(alpha = 0.18f),
                                        ),
                                    ),
                                )
                            } else {
                                BorderStroke(0.8.dp, accent.content.copy(alpha = 0.24f))
                            },
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.CenterStart)
                                        .width(3.dp)
                                        .fillMaxHeight()
                                        .clip(
                                            RoundedCornerShape(
                                                topStart = cornerRadius,
                                                bottomStart = cornerRadius,
                                            ),
                                        )
                                        .background(accent.content),
                                )
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(start = 6.dp, end = 4.dp, top = 4.dp, bottom = 3.dp),
                                ) {
                                    Text(
                                        text = course.name,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 9.8.sp,
                                            lineHeight = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = accent.content,
                                        maxLines = if (slot.span <= 1) 1 else 3,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val timeShort = if (course.startTime.isNotBlank() && course.endTime.isNotBlank()) {
                                        "${course.startTime.removePrefix("0")}-${course.endTime.removePrefix("0")}"
                                    } else {
                                        ""
                                    }
                                    if (timeShort.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(1.5.dp))
                                        Text(
                                            text = timeShort,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 8.sp,
                                                lineHeight = 9.5.sp,
                                                fontFeatureSettings = "tnum",
                                                fontWeight = FontWeight.Medium,
                                            ),
                                            color = accent.content.copy(alpha = 0.88f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Clip,
                                        )
                                    }
                                    if (course.room.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(1.5.dp))
                                        Text(
                                            text = course.room,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 8.2.sp,
                                                lineHeight = 10.sp,
                                            ),
                                            color = accent.content.copy(alpha = 0.82f),
                                            maxLines = if (slot.span <= 1) 1 else 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                if (slot.courses.size > 1) {
                                    Surface(
                                        modifier = Modifier.align(Alignment.BottomEnd).padding(3.dp),
                                        shape = CircleShape,
                                        color = accent.content,
                                    ) {
                                        Text(
                                            text = "+${slot.courses.size - 1}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                                            color = colors.surface,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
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
}

@Composable
private fun TeacherWeekAgendaList(
    week: XqeWeek,
    onInspect: (XqeCourse) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val activeDays = remember(week) {
        (1..7).mapNotNull { day ->
            val list = week.coursesFor(day)
            if (list.isEmpty()) null else day to list
        }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = PagePadding, end = PagePadding, top = 6.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        activeDays.forEach { (day, courses) ->
            item(key = "tea-day-hdr-$day") {
                val date = dateForXqeWeekday(week.firstMonday, week.week, day)
                SectionHeader(
                    title = buildString {
                        append(weekdayLabel(day))
                        if (date != null) append(" · ${date.monthValue}月${date.dayOfMonth}日")
                    },
                    supporting = "${courses.size} 节课",
                )
            }
            item(key = "tea-day-card-$day") {
                CampusCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                    courses.forEachIndexed { idx, course ->
                        if (idx > 0) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                color = colors.outlineVariant.copy(alpha = 0.45f),
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onInspect(course) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AccentIconBox(
                                icon = Icons.Rounded.Schedule,
                                accent = courseAccent(course),
                                size = 40.dp,
                                iconSize = 19.dp,
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = course.name,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.onSurface,
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = listOfNotNull(
                                        course.sectionLabel,
                                        course.timeRange.takeIf { it.isNotBlank() },
                                        course.room.takeIf { it.isNotBlank() },
                                        course.studentCount.takeIf { it.isNotBlank() }?.let { "${it}人" },
                                    ).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TeacherCourseDetailSheet(
    course: XqeCourse,
    teacherCode: String,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = { BottomSheetDefaults.DragHandle() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 26.dp),
        ) {
            Text(text = course.name, style = MaterialTheme.typography.headlineSmall)
            Spacer(modifier = Modifier.height(12.dp))
            CampusCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
                DetailLabeledRow(
                    Icons.Rounded.Person,
                    "教师",
                    listOfNotNull(
                        course.teacher.takeIf { it.isNotBlank() },
                        teacherCode.takeIf { it.isNotBlank() }?.let { "工号 $it" },
                    ).joinToString(" · ").ifBlank { "—" },
                )
                DetailLabeledRow(Icons.Rounded.Schedule, "时间", "${weekdayLabel(course.weekday)} ${course.sectionLabel} · ${course.timeRange}")
                DetailLabeledRow(Icons.Rounded.LocationOn, "地点", course.room.ifBlank { "未标注地点" })
                DetailLabeledRow(Icons.AutoMirrored.Rounded.Assignment, "周次", course.weeksText.ifBlank { "以教务为准" })
                DetailLabeledRow(Icons.AutoMirrored.Rounded.MenuBook, "教学班", course.teachingClass.ifBlank { "—" })
                if (course.studentCount.isNotBlank()) {
                    DetailLabeledRow(Icons.Rounded.Groups, "选课人数", "${course.studentCount} 人")
                }
                DetailLabeledRow(Icons.Rounded.Info, "课程代码", course.courseCode.ifBlank { "—" })
            }
            Spacer(modifier = Modifier.height(16.dp))
            PrimaryActionButton(text = "知道了", onClick = onDismiss)
        }
    }
}
