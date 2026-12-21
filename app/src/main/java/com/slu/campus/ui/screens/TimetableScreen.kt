package com.slu.campus.ui.screens

import android.app.TimePickerDialog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slu.campus.data.AppearanceConfig
import com.slu.campus.data.BackgroundImageStore
import com.slu.campus.data.TimetableAppearance
import com.slu.campus.data.TimetableViewMode
import com.slu.campus.domain.CourseTimeOverride
import com.slu.campus.domain.SluBellSchedule
import com.slu.campus.online.DEFAULT_XQE_PERIODS
import com.slu.campus.online.XqeCourse
import com.slu.campus.online.XqePeriodTime
import com.slu.campus.online.XqeTeacherRef
import com.slu.campus.online.XqeTerm
import com.slu.campus.online.XqeWeek
import com.slu.campus.online.dateForXqeWeekday
import com.slu.campus.online.formatCacheTimestamp
import com.slu.campus.online.weekdayLabel
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.DetailRoute
import com.slu.campus.ui.components.AccentIconBox
import com.slu.campus.ui.components.CampusCard
import com.slu.campus.ui.components.CampusMotion
import com.slu.campus.ui.components.ChoicePill
import com.slu.campus.ui.components.DetailLabeledRow
import com.slu.campus.ui.components.EmptyState
import com.slu.campus.ui.components.HeroCardContainer
import com.slu.campus.ui.components.InfoNote
import com.slu.campus.ui.components.LoadingRow
import com.slu.campus.ui.components.PagePadding
import com.slu.campus.ui.components.PhotoBackdropLayer
import com.slu.campus.ui.components.PrimaryActionButton
import com.slu.campus.ui.components.SectionHeader
import com.slu.campus.ui.components.pressScale
import com.slu.campus.ui.theme.accentColors
import com.slu.campus.ui.theme.heroBlueGradient
import com.slu.campus.ui.theme.LocalAppearanceConfig
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val TimeColumnWidth: Dp = 34.dp
private val GridCellHeight: Dp = 56.dp
private val PERIOD_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("H:mm")

private data class CourseCluster(
    val startSection: Int,
    val endSection: Int,
    val courses: List<XqeCourse>,
) {
    val span: Int get() = (endSection - startSection + 1).coerceAtLeast(1)
}

/**
 * Groups courses that overlap on the same weekday into one visible block. Course blocks in
 * mainstream timetable apps keep one card per occupied time slot; when two classes collide
 * we show the first one with a "+N" badge and let the user pick the exact course on tap.
 */
private fun clusterDayCourses(courses: List<XqeCourse>): List<CourseCluster> {
    if (courses.isEmpty()) return emptyList()
    val sorted = courses
        .filter { it.startSection >= 1 && it.endSection >= it.startSection }
        .sortedWith(compareBy({ it.startSection }, { it.endSection }, { it.name }))
    if (sorted.isEmpty()) return emptyList()
    val result = mutableListOf<CourseCluster>()
    var group = mutableListOf(sorted.first())
    var groupStart = sorted.first().startSection
    var groupEnd = sorted.first().endSection
    for (course in sorted.drop(1)) {
        if (course.startSection <= groupEnd) {
            group.add(course)
            groupEnd = maxOf(groupEnd, course.endSection)
        } else {
            result.add(CourseCluster(groupStart, groupEnd, group.toList()))
            group = mutableListOf(course)
            groupStart = course.startSection
            groupEnd = course.endSection
        }
    }
    result.add(CourseCluster(groupStart, groupEnd, group.toList()))
    return result
}

private fun findCurrentSection(periods: Map<Int, XqePeriodTime>, now: LocalTime): Int? {
    for ((section, period) in periods) {
        val start = runCatching { LocalTime.parse(period.start.trim(), PERIOD_TIME_FORMATTER) }.getOrNull() ?: continue
        val end = runCatching { LocalTime.parse(period.end.trim(), PERIOD_TIME_FORMATTER) }.getOrNull() ?: continue
        if (!now.isBefore(start) && now.isBefore(end)) return section
    }
    return null
}

@Composable
fun TimetableScreen(
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val xqe = state.xqe
    val session = xqe.session
    if (session == null) {
        UnboundTimetable(
            expired = xqe.sessionExpired,
            onBind = { viewModel.openDetail(DetailRoute.BindXiqueer) },
        )
        return
    }

    val colors = MaterialTheme.colorScheme
    val appearance = LocalAppearanceConfig.current
    val timetableStyle = appearance.timetable
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var importingTimetableBg by remember { mutableStateOf(false) }
    var showAppearanceSheet by remember { mutableStateOf(false) }
    val rawEffectiveBgPath = timetableStyle.customBgImagePath
        ?: if (timetableStyle.inheritGlobalBg) appearance.globalBgImagePath else null
    val effectiveBgPath = rawEffectiveBgPath?.takeIf { BackgroundImageStore.isUsablePath(context, it) }
    val hasBackground = effectiveBgPath != null
    val backgroundPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            importingTimetableBg = true
            scope.launch {
                val path = BackgroundImageStore.importImage(context, uri, BackgroundImageStore.SLOT_TIMETABLE)
                importingTimetableBg = false
                if (path != null) {
                    viewModel.setTimetableBackground(path)
                } else {
                    viewModel.notify("课表背景导入失败，请换一张图片重试")
                }
            }
        }
    }
    val today = LocalDate.now()
    val todayWeekday = today.dayOfWeek.value
    val now = remember { LocalTime.now() }
    val loading = "timetable" in xqe.loading
    val week = xqe.week
    val selectedTerm = xqe.selectedTerm
    val currentTerm = xqe.terms.firstOrNull { it.isCurrent } ?: xqe.terms.firstOrNull()
    val isCurrentTerm = selectedTerm?.code == currentTerm?.code
    val selectedWeek = xqe.selectedWeek
    val selectedDay = xqe.selectedDay
    val weekReady = week != null && week.week == selectedWeek
    val visibleWeek = week?.takeIf { weekReady }
    val weekCourses = remember(visibleWeek) { visibleWeek?.days.orEmpty() }
    val periods = remember(xqe.periodTimes) { xqe.periodTimes.ifEmpty { DEFAULT_XQE_PERIODS } }
    val maxCourseSection = remember(visibleWeek) {
        visibleWeek?.allCourses?.maxOfOrNull { it.endSection } ?: 0
    }
    val configuredMax = periods.keys.maxOrNull() ?: 12
    val sectionCount = maxOf(12, maxCourseSection, minOf(configuredMax, 14))
    val cellHeight = timetableStyle.gridCellHeightDp.dp
    val gridHeight = cellHeight * sectionCount + 8.dp
    val weekendHasCourses = visibleWeek?.coursesFor(6)?.isNotEmpty() == true ||
        visibleWeek?.coursesFor(7)?.isNotEmpty() == true
    val visibleDays = if (!timetableStyle.showWeekend && !weekendHasCourses) 1..5 else 1..7
    val agendaDay = if (selectedDay in visibleDays) selectedDay else visibleDays.last
    val controlSurface = if (hasBackground) colors.surface.copy(alpha = 0.72f) else colors.surface
    val controlBorder = colors.outlineVariant.copy(alpha = if (hasBackground) 0.58f else 0.8f)
    val canReturnCurrent = !loading && (!isCurrentTerm || selectedWeek != xqe.currentWeek)
    val isViewingCurrentWeek = isCurrentTerm && selectedWeek == xqe.currentWeek
    val activeSection = remember(periods, now, isViewingCurrentWeek) {
        if (isViewingCurrentWeek) findCurrentSection(periods, now) else null
    }
    val headerMonth = remember(weekReady, visibleWeek?.firstMonday, selectedWeek, today) {
        if (weekReady) dateForXqeWeekday(visibleWeek?.firstMonday, selectedWeek, 1)?.monthValue ?: today.monthValue
        else today.monthValue
    }
    val gridLineColor = colors.outlineVariant.copy(alpha = 0.45f)
    val verticalLineColor = colors.outlineVariant.copy(alpha = 0.34f)
    val selectedColumnColor = colors.primary.copy(alpha = 0.05f)
    val activeRowTint = colors.primary.copy(alpha = 0.08f)

    var lastWeek by remember { mutableIntStateOf(selectedWeek) }
    var weekSlideDirection by remember { mutableIntStateOf(1) }
    if (selectedWeek != lastWeek) {
        weekSlideDirection = if (selectedWeek > lastWeek) 1 else -1
        lastWeek = selectedWeek
    }
    val gridScrollState = rememberScrollState()
    val agendaScrollState = rememberScrollState()
    val swipeThresholdPx = with(LocalDensity.current) { 72.dp.toPx() }

    var selectedCourseId by remember { mutableStateOf<String?>(null) }
    var conflictCourses by remember { mutableStateOf<List<XqeCourse>>(emptyList()) }
    var showWeekPicker by remember { mutableStateOf(false) }
    var showTermPicker by remember { mutableStateOf(false) }
    var timetablePanel by remember { mutableIntStateOf(0) } // 0 = 我的课表, 1 = 空教室, 2 = 教师课表, 3 = 校历
    val selectedCourse = remember(visibleWeek, selectedCourseId) {
        visibleWeek?.allCourses?.firstOrNull { it.id == selectedCourseId }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (effectiveBgPath != null) {
            PhotoBackdropLayer(
                path = effectiveBgPath,
                scrimAlpha = timetableStyle.bgScrimAlpha,
                blurDp = timetableStyle.bgBlurDp,
                modifier = Modifier.matchParentSize(),
                baseColor = colors.background,
                topScrim = true,
            )
        } else {
            Box(modifier = Modifier.matchParentSize().background(colors.background))
        }
        Column(modifier = Modifier.fillMaxSize()) {
        // Header: title + account, refresh
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "课程表",
                    style = MaterialTheme.typography.headlineMedium.copy(fontSize = 24.sp),
                    fontWeight = FontWeight.Bold,
                    color = colors.onBackground,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = listOfNotNull(
                        session.schoolName.ifBlank { "喜鹊儿" },
                        session.name.takeIf { it.isNotBlank() },
                        session.account.takeIf { it.isNotBlank() },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val academicInteraction = remember { MutableInteractionSource() }
            Surface(
                onClick = { viewModel.openDetail(DetailRoute.XqeAcademic()) },
                modifier = Modifier.size(40.dp).pressScale(academicInteraction, pressedScale = 0.94f),
                shape = CircleShape,
                color = controlSurface,
                border = BorderStroke(1.dp, controlBorder),
                interactionSource = academicInteraction,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                        contentDescription = "学业与考务",
                        tint = colors.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            val paletteInteraction = remember { MutableInteractionSource() }
            Surface(
                onClick = { showAppearanceSheet = true },
                modifier = Modifier.size(40.dp).pressScale(paletteInteraction, pressedScale = 0.94f),
                shape = CircleShape,
                color = controlSurface,
                border = BorderStroke(1.dp, controlBorder),
                interactionSource = paletteInteraction,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Palette,
                        contentDescription = "课表外观设置",
                        tint = colors.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            val panelLoading = when (timetablePanel) {
                1 -> xqe.academic.freeClassroomsLoading
                2 -> xqe.academic.teacherWeekLoading || xqe.academic.teacherSearchLoading
                3 -> xqe.academic.calendarLoading
                else -> loading
            }
            val refreshInteraction = remember { MutableInteractionSource() }
            Surface(
                onClick = {
                    when (timetablePanel) {
                        1 -> viewModel.loadXqeFreeClassrooms(force = true)
                        2 -> {
                            val t = xqe.academic.selectedTeacher
                            if (t != null) {
                                viewModel.openXqeTeacherTimetable(t, force = true)
                            } else if (xqe.academic.teacherSearchQuery.isNotBlank()) {
                                viewModel.searchXqeTeachersAndCourses(xqe.academic.teacherSearchQuery, page = 1)
                            }
                        }
                        3 -> viewModel.loadXqeSchoolCalendar(force = true)
                        else -> if (!loading) viewModel.refreshXqeTimetable(true)
                    }
                },
                enabled = !panelLoading,
                modifier = Modifier.size(40.dp).pressScale(refreshInteraction, enabled = !panelLoading, pressedScale = 0.94f),
                shape = CircleShape,
                color = controlSurface,
                border = BorderStroke(1.dp, controlBorder),
                interactionSource = refreshInteraction,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (panelLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "刷新",
                            tint = colors.onSurface,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }

        // Integrated 4-panel segmented switcher: 我的课表 · 空教室 · 教师课表 · 校历
        // (学业与考务入口位于顶栏右上角书本图标，避免 5 颗胶囊在窄屏右侧裁切)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 8.dp),
            shape = RoundedCornerShape(16.dp),
            color = controlSurface,
            border = BorderStroke(1.dp, controlBorder),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf("我的课表", "空教室", "教师课表", "校历").forEachIndexed { idx, label ->
                    val selected = timetablePanel == idx
                    Surface(
                        onClick = { timetablePanel = idx },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) colors.primary else Color.Transparent,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = if (selected) colors.onPrimary else colors.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            maxLines = 1,
                            modifier = Modifier.padding(vertical = 7.dp, horizontal = 4.dp),
                        )
                    }
                }
            }
        }

        if (timetablePanel == 1) {
            Spacer(modifier = Modifier.height(6.dp))
            TimetableFreeRoomsView(
                state = state,
                viewModel = viewModel,
                hasBackground = hasBackground,
            )
            return@Column
        }
        if (timetablePanel == 2) {
            Spacer(modifier = Modifier.height(6.dp))
            TimetableTeacherView(
                state = state,
                viewModel = viewModel,
                hasBackground = hasBackground,
                timetableStyle = timetableStyle,
            )
            return@Column
        }
        if (timetablePanel == 3) {
            Spacer(modifier = Modifier.height(6.dp))
            TimetableCalendarView(
                state = state,
                viewModel = viewModel,
                onJumpToWeek = { weekNo ->
                    viewModel.selectXqeWeek(weekNo)
                    timetablePanel = 0
                },
            )
            return@Column
        }

        // Term picker + return-to-current-week + week stepper
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val termInteraction = remember { MutableInteractionSource() }
            Surface(
                onClick = { if (!loading && xqe.terms.isNotEmpty()) showTermPicker = true },
                enabled = !loading && xqe.terms.isNotEmpty(),
                modifier = Modifier.pressScale(termInteraction, enabled = !loading && xqe.terms.isNotEmpty(), pressedScale = 0.96f),
                shape = RoundedCornerShape(12.dp),
                color = controlSurface,
                border = BorderStroke(1.dp, controlBorder),
                interactionSource = termInteraction,
            ) {
                Row(
                    modifier = Modifier
                        .height(36.dp)
                        .padding(start = 10.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CalendarMonth,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = selectedTerm?.shortLabel ?: "选择学期",
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 98.dp),
                    )
                    Spacer(modifier = Modifier.width(1.dp))
                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            AnimatedVisibility(visible = canReturnCurrent) {
                Row {
                    val backInteraction = remember { MutableInteractionSource() }
                    Surface(
                        onClick = {
                            val target = currentTerm ?: return@Surface
                            if (selectedTerm?.code != target.code) {
                                viewModel.selectXqeTerm(target)
                            } else {
                                viewModel.selectXqeWeek(xqe.currentWeek)
                            }
                        },
                        modifier = Modifier.pressScale(backInteraction, pressedScale = 0.95f),
                        shape = RoundedCornerShape(50),
                        color = colors.primaryContainer,
                        interactionSource = backInteraction,
                    ) {
                        Text(
                            text = "回到本周",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            maxLines = 1,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                }
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = controlSurface,
                border = BorderStroke(1.dp, controlBorder),
            ) {
                Row(
                    modifier = Modifier.height(36.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = { viewModel.selectXqeWeek(selectedWeek - 1) },
                        enabled = !loading && selectedWeek > 1,
                        modifier = Modifier.size(30.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronLeft,
                            contentDescription = "上一周",
                            tint = if (!loading && selectedWeek > 1) colors.onSurface else colors.onSurfaceVariant.copy(alpha = 0.35f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .height(36.dp)
                            .clickable(enabled = !loading) { showWeekPicker = true }
                            .padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "第${selectedWeek}周",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 13.sp,
                                fontFeatureSettings = "tnum",
                            ),
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                            maxLines = 1,
                        )
                        Spacer(modifier = Modifier.width(1.dp))
                        Icon(
                            imageVector = Icons.Rounded.ExpandMore,
                            contentDescription = "选择周次",
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                    IconButton(
                        onClick = { viewModel.selectXqeWeek(selectedWeek + 1) },
                        enabled = !loading && selectedWeek < xqe.maxWeek,
                        modifier = Modifier.size(30.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "下一周",
                            tint = if (!loading && selectedWeek < xqe.maxWeek) colors.onSurface else colors.onSurfaceVariant.copy(alpha = 0.35f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        if (xqe.timetableFromCache && weekReady) {
            val cacheStamp = formatCacheTimestamp(xqe.timetableUpdatedAtMs)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 8.dp),
                shape = RoundedCornerShape(10.dp),
                color = colors.secondaryContainer.copy(alpha = if (hasBackground) 0.82f else 0.72f),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = colors.onSecondaryContainer,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = buildString {
                            append("当前展示离线缓存课表")
                            if (cacheStamp.isNotBlank()) append("（更新于 $cacheStamp）")
                            append("，联网后点右上角可刷新")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSecondaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Fixed weekday/date header, aligned with the grid below
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = if (hasBackground) colors.surface.copy(alpha = 0.64f) else colors.surface,
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .padding(top = 4.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.width(TimeColumnWidth).height(50.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = "${headerMonth}月",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 11.sp,
                                fontFeatureSettings = "tnum",
                            ),
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "第${selectedWeek}周",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    for (day in visibleDays) {
                        val date = if (weekReady) {
                            dateForXqeWeekday(visibleWeek?.firstMonday, selectedWeek, day)
                        } else {
                            null
                        }
                        val isToday = isViewingCurrentWeek &&
                            day == todayWeekday && (date == null || date == today)
                        val selected = day == selectedDay
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { viewModel.selectXqeDay(day) },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                text = weekdayLabel(day),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = if (isToday || selected) colors.primary else colors.onSurfaceVariant,
                                fontWeight = if (isToday || selected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            isToday -> colors.primary
                                            selected -> colors.primaryContainer
                                            else -> Color.Transparent
                                        },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = date?.dayOfMonth?.toString() ?: "·",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontSize = 13.sp,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = when {
                                        isToday -> colors.onPrimary
                                        selected -> colors.onPrimaryContainer
                                        else -> colors.onSurface
                                    },
                                    fontWeight = if (isToday || selected) FontWeight.Bold else FontWeight.Normal,
                                )
                            }
                        }
                    }
                }
                if (!timetableStyle.showWeekend && weekendHasCourses) {
                    Text(
                        text = "周六 / 周日有课程，已临时显示周末",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.primary,
                        modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 6.dp),
                    )
                }
                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.55f))
            }
        }

        // Timetable grid with horizontal week swipe + slide transition
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(if (hasBackground) colors.surface.copy(alpha = 0.56f) else colors.surface)
                .pointerInput(selectedWeek, xqe.maxWeek, loading) {
                    var totalDrag = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { totalDrag = 0f },
                        onHorizontalDrag = { _, dragAmount -> totalDrag += dragAmount },
                        onDragEnd = {
                            if (!loading) {
                                if (totalDrag > swipeThresholdPx && selectedWeek > 1) {
                                    viewModel.selectXqeWeek(selectedWeek - 1)
                                } else if (totalDrag < -swipeThresholdPx && selectedWeek < xqe.maxWeek) {
                                    viewModel.selectXqeWeek(selectedWeek + 1)
                                }
                            }
                            totalDrag = 0f
                        },
                        onDragCancel = { totalDrag = 0f },
                    )
                },
        ) {
            val gridSnapshot = TimetableGridSnapshot(
                selectedWeek = selectedWeek,
                termCode = selectedTerm?.code,
                weekReady = weekReady,
                visibleWeek = visibleWeek,
                weekCourses = weekCourses,
            )
            AnimatedContent(
                targetState = gridSnapshot,
                contentKey = { Triple(it.selectedWeek, it.termCode, it.weekReady) },
                transitionSpec = { CampusMotion.weekSlideTransition(weekSlideDirection) },
                label = "timetableGrid",
                modifier = Modifier.fillMaxSize(),
            ) { snapshot ->
                AnimatedContent(
                    targetState = timetableStyle.viewMode,
                    transitionSpec = { CampusMotion.stateCrossfade() },
                    label = "timetableMode",
                    modifier = Modifier.fillMaxSize(),
                ) { viewMode ->
                    if (viewMode == TimetableViewMode.DAY_AGENDA) {
                        DayAgendaContent(
                            weekCourses = snapshot.weekCourses,
                            selectedWeek = snapshot.selectedWeek,
                            firstMonday = snapshot.visibleWeek?.firstMonday,
                            displayDay = agendaDay,
                            style = timetableStyle,
                            scrollState = agendaScrollState,
                            onCourseClick = { selectedCourseId = it.id },
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(gridScrollState),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp)
                            .height(gridHeight),
                    ) {
                        // Time axis
                        Column(
                            modifier = Modifier
                                .width(TimeColumnWidth)
                                .height(gridHeight)
                                .drawBehind {
                                    val rowHeight = cellHeight.toPx()
                                    if (!timetableStyle.showGridLines) return@drawBehind
                                    for (index in 0..sectionCount) {
                                        val y = (index * rowHeight).coerceAtMost(size.height - 1f)
                                        drawLine(
                                            color = gridLineColor,
                                            start = Offset(0f, y),
                                            end = Offset(size.width, y),
                                            strokeWidth = 1f,
                                        )
                                    }
                                },
                        ) {
                            for (section in 1..sectionCount) {
                                val isCurrentSection = activeSection == section
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(cellHeight)
                                        .background(if (isCurrentSection) activeRowTint else Color.Transparent),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    if (isCurrentSection) {
                                        Box(
                                            modifier = Modifier
                                                .size(20.dp)
                                                .clip(CircleShape)
                                                .background(colors.primary),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = section.toString(),
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontSize = 11.sp,
                                                    fontFeatureSettings = "tnum",
                                                ),
                                                fontWeight = FontWeight.Bold,
                                                color = colors.onPrimary,
                                                maxLines = 1,
                                            )
                                        }
                                    } else {
                                        Text(
                                            text = section.toString(),
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontSize = 13.sp,
                                                fontFeatureSettings = "tnum",
                                            ),
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }

                        // Seven day columns with absolutely placed course cards
                        for (day in visibleDays) {
                            val clusters = remember(snapshot.weekCourses, day) {
                                clusterDayCourses(snapshot.weekCourses[day].orEmpty())
                            }
                            val highlightNowRow = activeSection != null && isViewingCurrentWeek && day == todayWeekday
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(gridHeight)
                                    .drawBehind {
                                        val rowHeight = cellHeight.toPx()
                                        if (snapshot.weekReady && day == selectedDay) {
                                            drawRect(color = selectedColumnColor, size = size)
                                        }
                                        if (highlightNowRow && activeSection != null) {
                                            drawRect(
                                                color = activeRowTint,
                                                topLeft = Offset(0f, (activeSection - 1) * rowHeight),
                                                size = androidx.compose.ui.geometry.Size(size.width, rowHeight),
                                            )
                                        }
                                        if (timetableStyle.showGridLines) {
                                            for (index in 0..sectionCount) {
                                                val y = (index * rowHeight).coerceAtMost(size.height - 1f)
                                                drawLine(
                                                    color = gridLineColor,
                                                    start = Offset(0f, y),
                                                    end = Offset(size.width, y),
                                                    strokeWidth = 1f,
                                                )
                                            }
                                            drawLine(
                                                color = verticalLineColor,
                                                start = Offset(0f, 0f),
                                                end = Offset(0f, size.height),
                                                strokeWidth = 1f,
                                            )
                                        }
                                    },
                            ) {
                                clusters.forEach { cluster ->
                                    val top = cellHeight * (cluster.startSection - 1) + 2.dp
                                    val cardHeight = (cellHeight * cluster.span) - 4.dp
                                    CourseBlock(
                                        cluster = cluster,
                                        appearance = timetableStyle,
                                        narrowColumn = visibleDays.last > 5,
                                        onClick = {
                                            if (cluster.courses.size == 1) {
                                                selectedCourseId = cluster.courses.first().id
                                            } else {
                                                conflictCourses = cluster.courses
                                            }
                                        },
                                        modifier = Modifier
                                            .offset(y = top)
                                            .padding(horizontal = 1.5.dp)
                                            .height(cardHeight)
                                            .fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }
                    }
                }
            }

            when {
                loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (hasBackground) colors.surface.copy(alpha = 0.9f) else colors.surface,
                            shadowElevation = 4.dp,
                            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.7f)),
                        ) {
                            LoadingRow(
                                text = "正在同步第${selectedWeek}周课表…",
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                            )
                        }
                    }
                }
                !weekReady -> {
                    CampusCard(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 28.dp),
                    ) {
                        EmptyState(
                            icon = Icons.Rounded.CalendarMonth,
                            title = "课表尚未加载",
                            description = "课表可能还未同步成功，点击下方按钮重新同步本周课表。",
                            actionLabel = "刷新课表",
                            onAction = { viewModel.refreshXqeTimetable(true) },
                        )
                    }
                }
                weekCourses.values.all { it.isEmpty() } -> {
                    Surface(
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 24.dp),
                        shape = RoundedCornerShape(50),
                        color = colors.surfaceVariant.copy(alpha = 0.92f),
                        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.5f)),
                    ) {
                        Text(
                            text = if (isCurrentTerm) "本周暂无课程安排" else "该学期暂无课程安排",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        )
                    }
                }
            }
        }
    }

    if (selectedCourse != null) {
        val roomKey = SluBellSchedule.courseRoomKey(selectedCourse)
        val hasCustomRoom = xqe.courseCustomRooms.containsKey(roomKey)
        val customTime = xqe.courseCustomTimes[roomKey]
        XqeCourseSheet(
            course = selectedCourse,
            periodTimes = periods,
            hasCustomRoom = hasCustomRoom,
            customTime = customTime,
            onSaveCustomSchedule = { room, start, end ->
                viewModel.setCourseCustomSchedule(selectedCourse, room, start, end)
            },
            onViewTeacherTimetable = selectedCourse.teacher.trim().takeIf { it.isNotBlank() }?.let { teacherName ->
                {
                    val code = selectedCourse.teacherCode.trim()
                    selectedCourseId = null
                    timetablePanel = 2
                    if (code.isNotBlank()) {
                        viewModel.openXqeTeacherTimetable(
                            XqeTeacherRef(code = code, name = teacherName, sampleCourses = listOf(selectedCourse.name)),
                        )
                    } else {
                        viewModel.clearSelectedXqeTeacher()
                        viewModel.searchXqeTeachersAndCourses(teacherName, page = 1)
                    }
                }
            },
            onDismiss = { selectedCourseId = null },
        )
    }
    if (conflictCourses.isNotEmpty()) {
        ConflictCoursesSheet(
            courses = conflictCourses,
            onSelect = { course ->
                conflictCourses = emptyList()
                selectedCourseId = course.id
            },
            onDismiss = { conflictCourses = emptyList() },
        )
    }
    if (showTermPicker && xqe.terms.isNotEmpty()) {
        TermPickerSheet(
            terms = xqe.terms,
            selectedCode = selectedTerm?.code,
            schoolName = session.schoolName.ifBlank { "喜鹊儿" },
            onSelect = { term ->
                showTermPicker = false
                if (term.code != selectedTerm?.code) viewModel.selectXqeTerm(term)
            },
            onDismiss = { showTermPicker = false },
        )
    }
    if (showWeekPicker) {
        WeekPickerSheet(
            selectedWeek = selectedWeek,
            currentWeek = xqe.currentWeek,
            maxWeek = xqe.maxWeek,
            isCurrentTerm = isCurrentTerm,
            termName = selectedTerm?.name ?: selectedTerm?.shortLabel.orEmpty(),
            onSelect = { weekNumber ->
                showWeekPicker = false
                viewModel.selectXqeWeek(weekNumber)
            },
            onDismiss = { showWeekPicker = false },
        )
    }
    if (showAppearanceSheet) {
        TimetableAppearanceSheet(
            appearance = appearance,
            importing = importingTimetableBg,
            onPickBackground = {
                backgroundPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            },
            onClearBackground = { viewModel.setTimetableBackground(null) },
            onUpdate = { updated ->
                viewModel.updateAppearance(appearance.copy(timetable = updated))
            },
            onDismiss = { showAppearanceSheet = false },
        )
    }
    }
}

@Composable
private fun DayAgendaContent(
    weekCourses: Map<Int, List<XqeCourse>>,
    selectedWeek: Int,
    firstMonday: LocalDate?,
    displayDay: Int,
    style: TimetableAppearance,
    scrollState: ScrollState,
    onCourseClick: (XqeCourse) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val courses = remember(weekCourses, displayDay) {
        weekCourses[displayDay].orEmpty().sortedWith(
            compareBy<XqeCourse>({ it.startSection }, { it.startTime }, { it.name }),
        )
    }
    val date = dateForXqeWeekday(firstMonday, selectedWeek, displayDay)
    Column(
        modifier = modifier
            .verticalScroll(scrollState)
            .padding(horizontal = 12.dp)
            .padding(top = 10.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "${weekdayLabel(displayDay)} · 第${selectedWeek}周",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = date?.let { "${it.monthValue}月${it.dayOfMonth}日" }.orEmpty(),
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = colors.onSurfaceVariant,
            )
        }
        if (courses.isEmpty()) {
            CampusCard(contentPadding = PaddingValues(16.dp)) {
                EmptyState(
                    icon = Icons.Rounded.CalendarMonth,
                    title = "当天没有课程安排",
                    description = "点击上方星期可切换查看其他日期。",
                )
            }
        } else {
            courses.forEach { course ->
                val accent = accentColors(courseAccent(course))
                val shape = RoundedCornerShape((style.courseCornerRadiusDp + 4).dp)
                val cardColor = accent.container.copy(
                    alpha = (accent.container.alpha * courseOpacityFactor(style.courseCardAlpha)).coerceIn(0f, 1f),
                )
                val glass = style.useGlassCourseBlock
                val interaction = remember(course.id) { MutableInteractionSource() }
                val glassModifier = if (glass) {
                    Modifier
                        .background(cardColor, shape)
                        .background(
                            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.24f), Color.Transparent)),
                            shape,
                        )
                } else {
                    Modifier
                }
                Surface(
                    onClick = { onCourseClick(course) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .pressScale(interaction, pressedScale = 0.975f)
                        .then(glassModifier),
                    shape = shape,
                    color = if (glass) Color.Transparent else cardColor,
                    border = if (glass) {
                        BorderStroke(
                            1.dp,
                            Brush.linearGradient(
                                listOf(
                                    Color.White.copy(alpha = 0.72f),
                                    accent.content.copy(alpha = 0.36f),
                                    accent.content.copy(alpha = 0.20f),
                                ),
                            ),
                        )
                    } else {
                        BorderStroke(1.dp, accent.content.copy(alpha = 0.22f))
                    },
                    interactionSource = interaction,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        Column(modifier = Modifier.width(68.dp)) {
                            Text(
                                text = course.startTime.ifBlank { "—" },
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 20.sp,
                                    lineHeight = 24.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = accent.content,
                            )
                            Text(
                                text = course.endTime,
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = accent.content.copy(alpha = 0.78f),
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = course.sectionLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = accent.content.copy(alpha = 0.7f),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .width(4.dp)
                                .height(70.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(accent.content),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = course.name,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 17.sp,
                                    lineHeight = 23.sp,
                                ),
                                fontWeight = FontWeight.Bold,
                                color = accent.content,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(5.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.LocationOn,
                                    contentDescription = null,
                                    tint = accent.content.copy(alpha = 0.8f),
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = course.room.ifBlank { "上课地点待定" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = accent.content.copy(alpha = 0.86f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (course.teacher.isNotBlank()) {
                                Spacer(modifier = Modifier.height(3.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.Person,
                                        contentDescription = null,
                                        tint = accent.content.copy(alpha = 0.72f),
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = course.teacher,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = accent.content.copy(alpha = 0.82f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (course.weeksText.isNotBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = course.weeksText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent.content.copy(alpha = 0.68f),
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

@Composable
private fun CourseBlock(
    cluster: CourseCluster,
    appearance: TimetableAppearance,
    narrowColumn: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val course = cluster.courses.first()
    val accent = accentColors(courseAccent(course))
    val subtitle = course.room.ifBlank { course.teacher }
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(appearance.courseCornerRadiusDp.dp)
    val effectiveAlpha = (accent.container.alpha * courseOpacityFactor(appearance.courseCardAlpha)).coerceIn(0f, 1f)
    val cardColor = accent.container.copy(alpha = effectiveAlpha)
    val glass = appearance.useGlassCourseBlock
    val glassModifier = if (glass) {
        Modifier
            .background(cardColor, shape)
            .background(
                Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.24f), Color.Transparent),
                ),
                shape,
            )
    } else {
        Modifier
    }
    val glassBorder = Brush.linearGradient(
        listOf(
            Color.White.copy(alpha = 0.72f),
            accent.content.copy(alpha = 0.36f),
            accent.content.copy(alpha = 0.20f),
        ),
    )
    Surface(
        onClick = onClick,
        modifier = modifier.pressScale(interactionSource, pressedScale = 0.96f).then(glassModifier),
        shape = shape,
        color = if (glass) Color.Transparent else cardColor,
        border = if (glass) BorderStroke(1.dp, glassBorder) else BorderStroke(1.dp, accent.content.copy(alpha = 0.22f)),
        interactionSource = interactionSource,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(3.dp)
                    .fillMaxHeight()
                    .clip(
                        RoundedCornerShape(
                            topStart = appearance.courseCornerRadiusDp.dp,
                            bottomStart = appearance.courseCornerRadiusDp.dp,
                        ),
                    )
                    .background(accent.content),
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 5.dp, end = 3.dp, top = 3.dp, bottom = 2.5.dp),
            ) {
                Text(
                    text = course.name,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = if (cluster.span <= 1) 9.sp else 9.8.sp,
                        lineHeight = if (cluster.span <= 1) 10.8.sp else 12.sp,
                    ),
                    fontWeight = FontWeight.SemiBold,
                    color = accent.content,
                    maxLines = if (cluster.span <= 1) 1 else 3,
                    overflow = TextOverflow.Ellipsis,
                )
                val startShort = course.startTime.removePrefix("0").trim()
                val endShort = course.endTime.removePrefix("0").trim()
                val timeDisplay = when {
                    startShort.isBlank() -> ""
                    endShort.isBlank() -> startShort
                    narrowColumn && cluster.span >= 2 -> "$startShort-\n$endShort"
                    narrowColumn -> startShort
                    else -> "$startShort-$endShort"
                }
                if (timeDisplay.isNotBlank()) {
                    Spacer(modifier = Modifier.height(1.5.dp))
                    Text(
                        text = timeDisplay,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 7.8.sp,
                            lineHeight = 9.2.sp,
                            fontFeatureSettings = "tnum",
                            fontWeight = FontWeight.Medium,
                        ),
                        color = accent.content.copy(alpha = 0.88f),
                        maxLines = if (narrowColumn && cluster.span >= 2) 2 else 1,
                        overflow = TextOverflow.Clip,
                    )
                }
                Spacer(modifier = Modifier.height(1.dp))
                if (course.room.isNotBlank()) {
                    Text(
                        text = course.room,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 8.sp,
                            lineHeight = 9.5.sp,
                        ),
                        color = accent.content.copy(alpha = 0.82f),
                        maxLines = if (cluster.span <= 1) 1 else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Text(
                        text = if (subtitle.isNotBlank()) "$subtitle · 填地点" else "点击填地点",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 7.8.sp,
                            lineHeight = 9.2.sp,
                        ),
                        color = accent.content.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (appearance.showTeacherOnBlock && course.room.isNotBlank() && course.teacher.isNotBlank()) {
                    Text(
                        text = course.teacher,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 7.8.sp,
                            lineHeight = 9.2.sp,
                        ),
                        color = accent.content.copy(alpha = 0.74f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (cluster.span >= 3 && course.weeksText.isNotBlank()) {
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = course.weeksText,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, lineHeight = 10.sp),
                        color = accent.content.copy(alpha = 0.64f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (cluster.courses.size > 1) {
                Surface(
                    modifier = Modifier.align(Alignment.BottomEnd).padding(3.dp),
                    shape = CircleShape,
                    color = accent.content,
                ) {
                    Text(
                        text = "+${cluster.courses.size - 1}",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, lineHeight = 10.sp),
                        color = colors.surface,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                    )
                }
            }
        }
    }
}

/** Maps courseCardAlpha so the default 0.92 keeps the historical course block colour exactly. */
private fun courseOpacityFactor(alpha: Float): Float {
    val value = alpha.coerceIn(0.45f, 1f)
    return if (value >= 0.92f) {
        1f + (value - 0.92f) / 0.08f * 0.5f
    } else {
        value / 0.92f
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConflictCoursesSheet(
    courses: List<XqeCourse>,
    onSelect: (XqeCourse) -> Unit,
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
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
        ) {
            Text("该时段有多门课程", style = MaterialTheme.typography.titleLarge)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "当前周次下存在时间重叠的课程，选择要查看的课程：",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(14.dp))
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                courses.forEach { course ->
                    Surface(
                        onClick = { onSelect(course) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surfaceVariant.copy(alpha = 0.45f),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AccentIconBox(
                                icon = Icons.Rounded.CalendarMonth,
                                accent = courseAccent(course),
                                size = 40.dp,
                                iconSize = 20.dp,
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(course.name, style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = listOf(
                                        course.sectionLabel,
                                        course.room.ifBlank { "地点待定" },
                                        course.teacher.ifBlank { "教师待定" },
                                    ).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 2,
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TermPickerSheet(
    terms: List<XqeTerm>,
    selectedCode: String?,
    schoolName: String,
    onSelect: (XqeTerm) -> Unit,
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
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
        ) {
            Text("选择学期", style = MaterialTheme.typography.titleLarge)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "$schoolName · 共 ${terms.size} 个学期",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(12.dp))
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                terms.forEach { term ->
                    val selected = term.code == selectedCode
                    Surface(
                        onClick = { onSelect(term) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) colors.primaryContainer.copy(alpha = 0.6f) else colors.surfaceVariant.copy(alpha = 0.35f),
                        border = if (selected) BorderStroke(1.dp, colors.primary.copy(alpha = 0.55f)) else null,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = term.shortLabel,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = colors.onSurface,
                                    )
                                    if (term.isCurrent) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Surface(shape = RoundedCornerShape(50), color = colors.primary) {
                                            Text(
                                                text = "当前",
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                                color = colors.onPrimary,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = term.name,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "当前选择",
                                    tint = colors.primary,
                                    modifier = Modifier.size(20.dp),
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
private fun WeekPickerSheet(
    selectedWeek: Int,
    currentWeek: Int,
    maxWeek: Int,
    isCurrentTerm: Boolean,
    termName: String,
    onSelect: (Int) -> Unit,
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
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
        ) {
            Text("选择周次", style = MaterialTheme.typography.titleLarge)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = listOf(
                    termName.takeIf { it.isNotBlank() },
                    "共 ${maxWeek.coerceAtLeast(1)} 周",
                    if (isCurrentTerm) "当前第 ${currentWeek} 周" else null,
                ).filterNotNull().joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(14.dp))
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                (1..maxWeek.coerceAtLeast(1)).chunked(5).forEach { weekRow ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        weekRow.forEach { weekNumber ->
                            val selected = weekNumber == selectedWeek
                            val isCurrent = isCurrentTerm && weekNumber == currentWeek
                            Surface(
                                onClick = { onSelect(weekNumber) },
                                modifier = Modifier.weight(1f).height(44.dp),
                                shape = RoundedCornerShape(12.dp),
                                color = when {
                                    selected -> colors.primary
                                    isCurrent -> colors.primaryContainer.copy(alpha = 0.7f)
                                    else -> colors.surfaceVariant.copy(alpha = 0.45f)
                                },
                                border = BorderStroke(
                                    1.dp,
                                    when {
                                        selected -> Color.Transparent
                                        isCurrent -> colors.primary.copy(alpha = 0.45f)
                                        else -> Color.Transparent
                                    },
                                ),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "第${weekNumber}周",
                                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                                        color = when {
                                            selected -> colors.onPrimary
                                            isCurrent -> colors.primary
                                            else -> colors.onSurface
                                        },
                                        fontWeight = if (selected || isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                        repeat(5 - weekRow.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UnboundTimetable(
    expired: Boolean,
    onBind: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val white = Color.White
    val bindInteraction = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = PagePadding)
            .padding(top = 12.dp, bottom = 28.dp),
    ) {
        Text(
            text = "课程表",
            style = MaterialTheme.typography.headlineMedium,
            color = colors.onBackground,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "喜鹊儿 · 真实课表同步",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(16.dp))
        if (expired) {
            InfoNote("喜鹊儿登录已过期，本地缓存的课表已清除，请重新绑定。")
            Spacer(modifier = Modifier.height(12.dp))
        }
        HeroCardContainer(gradient = heroBlueGradient()) {
            Surface(
                modifier = Modifier.size(52.dp),
                shape = RoundedCornerShape(17.dp),
                color = white.copy(alpha = 0.18f),
                border = BorderStroke(1.dp, white.copy(alpha = 0.24f)),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.CalendarMonth,
                        contentDescription = null,
                        tint = white,
                        modifier = Modifier.size(27.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "绑定喜鹊儿，查看真实课表",
                style = MaterialTheme.typography.headlineSmall.copy(fontSize = 22.sp),
                color = white,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "选择学校并登录喜鹊儿账号，自动同步当前学期与当前周课表，支持按教学周浏览和课程详情。",
                style = MaterialTheme.typography.bodySmall,
                color = white.copy(alpha = 0.86f),
                lineHeight = 18.sp,
            )
            Spacer(modifier = Modifier.height(16.dp))
            Surface(
                onClick = onBind,
                modifier = Modifier.pressScale(bindInteraction, pressedScale = 0.96f),
                shape = RoundedCornerShape(50),
                color = white.copy(alpha = 0.18f),
                border = BorderStroke(1.dp, white.copy(alpha = 0.26f)),
                interactionSource = bindInteraction,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "立即绑定喜鹊儿",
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
        Spacer(modifier = Modifier.height(16.dp))
        SectionHeader(title = "绑定后可以做什么")
        Spacer(modifier = Modifier.height(10.dp))
        CampusCard(contentPadding = PaddingValues(16.dp)) {
            listOf(
                "按教学周同步教务实际下发的课表，包含调停课结果",
                "自动识别当前周，支持左右滑动切换与多学期浏览",
                "全周网格展示上课时间、地点、教师与实时节次",
                "登录过期时使用本机加密保存的账号自动续期",
            ).forEachIndexed { index, text ->
                Row(verticalAlignment = Alignment.Top) {
                    Box(
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(colors.primary),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (index != 3) Spacer(modifier = Modifier.height(10.dp))
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        InfoNote("本应用为第三方工具，与喜鹊儿官方无关；账号凭据使用系统 Keystore 加密保存在本机。")
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun XqeCourseSheet(
    course: XqeCourse,
    periodTimes: Map<Int, XqePeriodTime>,
    hasCustomRoom: Boolean,
    customTime: CourseTimeOverride?,
    onSaveCustomSchedule: (room: String, startTime: String, endTime: String) -> Boolean,
    onViewTeacherTimetable: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val accent = accentColors(courseAccent(course))
    val buildingGroup = remember(course.room) { SluBellSchedule.detectBuildingGroup(course.room) }
    val hasCustomTime = customTime != null
    var showScheduleEditor by remember { mutableStateOf(false) }
    var roomDraft by remember(course.id, course.room) { mutableStateOf(course.room) }
    var startDraft by remember(course.id, customTime) { mutableStateOf(customTime?.startTime.orEmpty()) }
    var endDraft by remember(course.id, customTime) { mutableStateOf(customTime?.endTime.orEmpty()) }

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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 26.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AccentIconBox(
                    icon = Icons.Rounded.CalendarMonth,
                    accent = courseAccent(course),
                    size = 52.dp,
                    iconSize = 26.dp,
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = course.name, style = MaterialTheme.typography.headlineSmall)
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = listOf(course.teacher, course.room)
                            .filter { it.isNotBlank() }
                            .joinToString(" · ")
                            .ifBlank { "暂无上课地点 · 点击下方补充地点或自定义时间" },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = accent.container,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                hasCustomTime -> "上课时间 · 自定义时间"
                                buildingGroup != null -> "上课时间 · 已匹配 ${buildingGroup.label}"
                                else -> "上课时间 · 默认作息"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = accent.content.copy(alpha = 0.78f),
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "${weekdayLabel(course.weekday)} ${course.sectionLabel} · ${course.timeRange}",
                            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                            color = accent.content,
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "教学周",
                            style = MaterialTheme.typography.labelSmall,
                            color = accent.content.copy(alpha = 0.75f),
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = course.weeksText.ifBlank { "以课表为准" },
                            style = MaterialTheme.typography.labelMedium,
                            color = accent.content,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            CampusCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
                DetailLabeledRow(Icons.Rounded.Person, "教师", course.teacher.ifBlank { "—" })
                DetailLabeledRow(
                    Icons.Rounded.LocationOn,
                    if (hasCustomRoom) "地点（手动）" else "地点",
                    course.room.ifBlank { "未安排地点（点击下方填写）" },
                )
                DetailLabeledRow(
                    Icons.Rounded.Schedule,
                    "作息来源",
                    when {
                        hasCustomTime && buildingGroup != null ->
                            "自定义时间 ${course.timeRange}（覆盖 ${buildingGroup.shortLabel}）"
                        hasCustomTime ->
                            "自定义时间 ${course.timeRange}"
                        buildingGroup != null ->
                            buildingGroup.label
                        else ->
                            "默认作息（未识别特定楼栋）"
                    },
                )
                DetailLabeledRow(Icons.Rounded.CalendarMonth, "节次", "${course.sectionLabel} · ${course.timeRange}")
                DetailLabeledRow(Icons.AutoMirrored.Rounded.Assignment, "周次", course.weeksText.ifBlank { "以课表为准" })
                DetailLabeledRow(Icons.AutoMirrored.Rounded.MenuBook, "教学班", course.teachingClass.ifBlank { "—" })
                DetailLabeledRow(Icons.Rounded.Info, "课程代码", course.courseCode.ifBlank { "—" })
            }
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                onClick = {
                    roomDraft = course.room
                    startDraft = customTime?.startTime.orEmpty()
                    endDraft = customTime?.endTime.orEmpty()
                    showScheduleEditor = true
                },
                shape = RoundedCornerShape(14.dp),
                color = colors.primaryContainer.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "自定义上课地点与时间",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "可输入教室自动匹配楼栋作息，或直接设置上课/下课时间",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            if (onViewTeacherTimetable != null && course.teacher.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    onClick = onViewTeacherTimetable,
                    shape = RoundedCornerShape(14.dp),
                    color = colors.secondaryContainer.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, colors.secondary.copy(alpha = 0.30f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = null,
                            tint = colors.secondary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "查看 ${course.teacher} 老师的课表",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.onSecondaryContainer,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = if (course.teacherCode.isNotBlank()) "直达该教师完整周课表（工号 ${course.teacherCode}）" else "在全校排课中检索该教师课表",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = colors.secondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            InfoNote("支持按学校分楼栋作息表自动解析（A楼、DEHK楼、BCFGQ楼、康养/实验实训楼，晚间 9–12 节统一），也支持为单门课程直接自定义上课与下课时间。调停课请以教务系统为准。")
            Spacer(modifier = Modifier.height(16.dp))
            PrimaryActionButton(text = "知道了", onClick = onDismiss)
        }
    }

    if (showScheduleEditor) {
        val detectedPreview = remember(roomDraft) { SluBellSchedule.detectBuildingGroup(roomDraft) }
        val formattedRoomPreview = remember(roomDraft) { SluBellSchedule.formatRoomDisplay(roomDraft) }
        val autoRangePreview = remember(course, roomDraft, periodTimes) {
            SluBellSchedule.previewBuildingTimeRange(course, roomDraft, periodTimes)
        }
        val startTrim = startDraft.trim()
        val endTrim = endDraft.trim()
        val anyTimeEntered = startTrim.isNotEmpty() || endTrim.isNotEmpty()
        val parsedStart = SluBellSchedule.normalizeClockTime(startTrim)
        val parsedEnd = SluBellSchedule.normalizeClockTime(endTrim)
        val parsedOverride = if (anyTimeEntered) SluBellSchedule.parseTimeOverride(startTrim, endTrim) else null
        val timeError: String? = when {
            !anyTimeEntered -> null
            startTrim.isEmpty() || endTrim.isEmpty() -> "请同时填写上课与下课时间，或全部留空"
            parsedStart == null || parsedEnd == null -> "格式示例：08:30 或 14:20（24 小时制）"
            parsedOverride == null -> "下课时间需要晚于上课时间"
            else -> null
        }
        val canSave = timeError == null

        fun openClockPicker(currentText: String, fallbackClock: String, onPicked: (String) -> Unit) {
            val base = SluBellSchedule.normalizeClockTime(currentText)
                ?: SluBellSchedule.normalizeClockTime(fallbackClock)
                ?: "08:15"
            val parts = base.split(':')
            val initHour = parts.getOrNull(0)?.toIntOrNull() ?: 8
            val initMin = parts.getOrNull(1)?.toIntOrNull() ?: 15
            TimePickerDialog(
                context,
                { _, hour, minute -> onPicked("%02d:%02d".format(hour, minute)) },
                initHour,
                initMin,
                true,
            ).show()
        }

        AlertDialog(
            onDismissRequest = { showScheduleEditor = false },
            title = { Text("自定义上课地点与时间") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "可填写教室自动按楼栋匹配作息，也可直接自定义上下课时间（留空则按楼栋/默认作息自动计算）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = roomDraft,
                        onValueChange = { roomDraft = it.take(36) },
                        singleLine = true,
                        label = { Text("上课教室 / 楼栋") },
                        placeholder = { Text("例如 A000、D02、B203、康养1号楼201") },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val displaySuffix = if (
                        formattedRoomPreview.isNotBlank() &&
                        formattedRoomPreview != roomDraft.trim()
                    ) {
                        "（显示为 $formattedRoomPreview）"
                    } else {
                        ""
                    }
                    Text(
                        text = when {
                            detectedPreview != null ->
                                "已识别：${detectedPreview.label}$displaySuffix" +
                                    if (autoRangePreview.isNotBlank()) " · $autoRangePreview" else ""
                            roomDraft.isBlank() ->
                                "留空将使用教务默认地点与作息" + if (autoRangePreview.isNotBlank()) "（$autoRangePreview）" else ""
                            else ->
                                "未识别特定楼栋$displaySuffix，自动沿用默认作息" +
                                    if (autoRangePreview.isNotBlank()) "（$autoRangePreview）" else ""
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (detectedPreview != null) colors.primary else colors.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SluBellSchedule.QUICK_BUILDING_PRESETS.take(2).forEach { (label, value) ->
                            ChoicePill(
                                text = label,
                                selected = detectedPreview == SluBellSchedule.detectBuildingGroup(value),
                                onClick = { roomDraft = value },
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SluBellSchedule.QUICK_BUILDING_PRESETS.drop(2).forEach { (label, value) ->
                            ChoicePill(
                                text = label,
                                selected = detectedPreview == SluBellSchedule.detectBuildingGroup(value),
                                onClick = { roomDraft = value },
                            )
                        }
                    }

                    HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.55f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "自定义上下课时间（选填）",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        if (anyTimeEntered) {
                            TextButton(
                                onClick = {
                                    startDraft = ""
                                    endDraft = ""
                                },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            ) {
                                Text("清空时间", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = startDraft,
                            onValueChange = { startDraft = it.take(5) },
                            singleLine = true,
                            label = { Text("上课时间") },
                            placeholder = { Text(course.startTime.ifBlank { "08:15" }) },
                            isError = timeError != null && anyTimeEntered,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = endDraft,
                            onValueChange = { endDraft = it.take(5) },
                            singleLine = true,
                            label = { Text("下课时间") },
                            placeholder = { Text(course.endTime.ifBlank { "09:50" }) },
                            isError = timeError != null && anyTimeEntered,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            onClick = {
                                openClockPicker(startDraft, course.startTime) { picked ->
                                    startDraft = picked
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            color = colors.surfaceContainerHigh,
                            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = null,
                                    tint = colors.primary,
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "点选上课",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurface,
                                    maxLines = 1,
                                )
                            }
                        }
                        Surface(
                            onClick = {
                                openClockPicker(endDraft, course.endTime) { picked ->
                                    endDraft = picked
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            color = colors.surfaceContainerHigh,
                            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = null,
                                    tint = colors.primary,
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "点选下课",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurface,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                    Text(
                        text = when {
                            timeError != null -> timeError
                            parsedOverride != null ->
                                "将优先使用自定义时间：${parsedOverride.startTime}-${parsedOverride.endTime}"
                            else ->
                                "可直接输入或点选时间；留空则按上方楼栋自动计算"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = when {
                            timeError != null -> colors.error
                            parsedOverride != null -> colors.primary
                            else -> colors.onSurfaceVariant
                        },
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = canSave,
                    onClick = {
                        if (onSaveCustomSchedule(roomDraft, startDraft, endDraft)) {
                            showScheduleEditor = false
                        }
                    },
                ) { Text("保存") }
            },
            dismissButton = {
                Row {
                    if (hasCustomRoom || hasCustomTime) {
                        TextButton(
                            onClick = {
                                if (onSaveCustomSchedule("", "", "")) {
                                    showScheduleEditor = false
                                }
                            },
                        ) { Text("恢复默认") }
                    }
                    TextButton(onClick = { showScheduleEditor = false }) { Text("取消") }
                }
            },
        )
    }
}

private data class TimetableGridSnapshot(
    val selectedWeek: Int,
    val termCode: String?,
    val weekReady: Boolean,
    val visibleWeek: XqeWeek?,
    val weekCourses: Map<Int, List<XqeCourse>>,
)
