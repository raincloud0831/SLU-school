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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.MeetingRoom
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slu.campus.data.Accent
import com.slu.campus.online.DEFAULT_XQE_PERIODS
import com.slu.campus.online.XqeClassroomBuilding
import com.slu.campus.online.XqeClassroomSchedule
import com.slu.campus.online.XqeFreeClassroom
import com.slu.campus.online.XqePeriodTime
import com.slu.campus.online.XqeSlotStatus
import com.slu.campus.online.formatCacheTimestamp
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.components.LocalFloatingBarInset
import com.slu.campus.ui.components.CampusCard
import com.slu.campus.ui.components.DetailScaffold
import com.slu.campus.ui.components.ChoicePill
import com.slu.campus.ui.components.EmptyState
import com.slu.campus.ui.components.InfoNote
import com.slu.campus.ui.components.LoadingRow
import com.slu.campus.ui.components.PagePadding
import com.slu.campus.ui.components.SectionHeader
import com.slu.campus.ui.components.StatusBadge
import com.slu.campus.ui.theme.accentColors
import com.slu.campus.ui.theme.isDarkSurface
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val FLOOR_DIGIT_REGEX = Regex("""(\d)\d{2}\b""")
private val FREE_ROOM_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("H:mm")

private val QUICK_PERIOD_BLOCKS: List<Pair<String, Set<Int>>> = listOf(
    "1-2 节" to setOf(1, 2),
    "3-4 节" to setOf(3, 4),
    "5-6 节" to setOf(5, 6),
    "7-8 节" to setOf(7, 8),
    "9-10 节" to setOf(9, 10),
    "11-12 节" to setOf(11, 12),
)

private fun inferFloorLabel(room: XqeFreeClassroom): String {
    val text = "${room.room} ${room.roomCode}"
    val floor = FLOOR_DIGIT_REGEX.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
    return if (floor != null && floor in 1..9) "${floor} 层" else "其他楼层"
}

private fun sortBuildingsForPicker(buildings: List<XqeClassroomBuilding>): List<XqeClassroomBuilding> =
    buildings.sortedWith(
        compareBy<XqeClassroomBuilding>(
            { if (it.campusName.contains("本部")) 0 else 1 },
            { b ->
                val short = b.shortName
                when {
                    short.length == 2 && short[0] in 'A'..'Z' && short[1] == '楼' -> 0
                    else -> 1
                }
            },
            { it.shortName },
            { it.code },
        ),
    )

private fun sortRoomTypePriority(typeName: String): Int = when {
    typeName.contains("多媒体") -> 0
    typeName.contains("普通") || typeName.contains("阶梯") -> 1
    typeName.contains("语音") || typeName.contains("机房") -> 2
    typeName.contains("制图") || typeName.contains("画室") -> 3
    typeName.contains("实验") || typeName.contains("实训") -> 4
    else -> 5
}

private fun chineseWeekdayShort(dayOfWeek: DayOfWeek): String = when (dayOfWeek) {
    DayOfWeek.MONDAY -> "周一"
    DayOfWeek.TUESDAY -> "周二"
    DayOfWeek.WEDNESDAY -> "周三"
    DayOfWeek.THURSDAY -> "周四"
    DayOfWeek.FRIDAY -> "周五"
    DayOfWeek.SATURDAY -> "周六"
    DayOfWeek.SUNDAY -> "周日"
}

private fun findNowOrNextPeriod(periods: Map<Int, XqePeriodTime>, now: LocalTime): Int? {
    val active = periods.entries.sortedBy { it.key }
    for ((section, period) in active) {
        val start = runCatching { LocalTime.parse(period.start.trim(), FREE_ROOM_TIME_FORMATTER) }.getOrNull() ?: continue
        val end = runCatching { LocalTime.parse(period.end.trim(), FREE_ROOM_TIME_FORMATTER) }.getOrNull() ?: continue
        if (!now.isBefore(start) && now.isBefore(end)) return section
    }
    return null
}

private fun formatPeriodSelectionLabel(periods: Set<Int>): String {
    if (periods.isEmpty()) return "全部时段"
    val sorted = periods.sorted()
    val ranges = mutableListOf<String>()
    var start = sorted.first()
    var prev = start
    for (p in sorted.drop(1)) {
        if (p == prev + 1) {
            prev = p
        } else {
            ranges += if (start == prev) "$start" else "$start-$prev"
            start = p
            prev = p
        }
    }
    ranges += if (start == prev) "$start" else "$start-$prev"
    return "第 ${ranges.joinToString("、")} 节"
}

/**
 * Integrated live free-classroom finder embedded directly inside the Timetable tab.
 * Uses Xiqueer `wapController.jsp` `oriKxjs/jxl` + `oriKxjs/detail` to show per-date,
 * per-building, per-period (1..12) availability, falling back gracefully to `jwApi` room catalog
 * if `oriKxjs` returns no buildings.
 */
@Composable
internal fun TimetableFreeRoomsView(
    state: CampusUiState,
    viewModel: CampusViewModel,
    hasBackground: Boolean = false,
) {
    val academic = state.xqe.academic
    val colors = MaterialTheme.colorScheme
    val isDark = isDarkSurface()
    val today = remember { LocalDate.now() }
    val periodsMap = remember(state.xqe.periodTimes) { state.xqe.periodTimes.ifEmpty { DEFAULT_XQE_PERIODS } }
    val currentPeriod = remember(periodsMap) { findNowOrNextPeriod(periodsMap, LocalTime.now()) }

    var query by rememberSaveable { mutableStateOf("") }
    var selectedType by rememberSaveable { mutableStateOf("") }
    var minCapacity by rememberSaveable { mutableIntStateOf(0) }
    var selectedPeriodsRaw by rememberSaveable { mutableStateOf("") }
    // Legacy fallback building selector (used only when oriKxjs buildings are absent)
    var legacySelectedBuilding by rememberSaveable { mutableStateOf("") }

    val selectedPeriods: Set<Int> = remember(selectedPeriodsRaw) {
        selectedPeriodsRaw
            .split(",")
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 1..16 }
            .toSet()
    }
    fun updateSelectedPeriods(next: Set<Int>) {
        selectedPeriodsRaw = next.sorted().joinToString(",")
    }

    LaunchedEffect(state.xqe.isBound) {
        if (state.xqe.isBound && !academic.freeClassroomsLoaded && !academic.freeClassroomsLoading) {
            viewModel.loadXqeFreeClassrooms()
        }
    }

    val selectedDate = remember(academic.selectedFreeRoomDate, today) {
        runCatching { LocalDate.parse(academic.selectedFreeRoomDate) }.getOrDefault(today)
    }
    val dayOffset = remember(selectedDate, today) { ChronoUnit.DAYS.between(today, selectedDate).toInt() }
    val orderedBuildings = remember(academic.freeRoomBuildings) {
        sortBuildingsForPicker(academic.freeRoomBuildings)
    }
    val activeBuilding = academic.selectedFreeRoomBuilding
    val liveMatrix = academic.buildingFreeRooms
    val hasLiveMode = orderedBuildings.isNotEmpty() || liveMatrix != null

    // Reset room-type filter if switching building removes that type.
    val availableTypes = remember(liveMatrix) {
        liveMatrix?.rooms.orEmpty()
            .map { it.typeName.ifBlank { "未分类教室" } }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedWith(compareBy<Map.Entry<String, Int>>({ sortRoomTypePriority(it.key) }, { -it.value }, { it.key }))
    }
    LaunchedEffect(availableTypes) {
        if (selectedType.isNotBlank() && availableTypes.none { it.key == selectedType }) {
            selectedType = ""
        }
    }

    val maxPeriods = (liveMatrix?.maxPeriods ?: 12).coerceIn(1, 16)
    val totalRoomsInBuilding = liveMatrix?.rooms?.size ?: 0
    val filteredLiveRooms = remember(liveMatrix, query, selectedType, minCapacity, selectedPeriods) {
        val q = query.trim().lowercase(Locale.US)
        liveMatrix?.rooms.orEmpty().filter { room ->
            val typeLabel = room.typeName.ifBlank { "未分类教室" }
            val matchType = selectedType.isBlank() || typeLabel == selectedType
            val cap = room.capacity ?: 0
            val matchCap = minCapacity == 0 || cap >= minCapacity
            val matchPeriod = selectedPeriods.isEmpty() || room.isFreeForAll(selectedPeriods)
            val matchQ = q.isEmpty() ||
                room.name.lowercase(Locale.US).contains(q) ||
                typeLabel.lowercase(Locale.US).contains(q)
            matchType && matchCap && matchPeriod && matchQ
        }
    }
    val groupedLiveRooms = remember(filteredLiveRooms) {
        filteredLiveRooms
            .groupBy { it.typeName.ifBlank { "未分类教室" } }
            .entries
            .sortedWith(compareBy<Map.Entry<String, List<XqeClassroomSchedule>>>({ sortRoomTypePriority(it.key) }, { it.key }))
            .map { (type, rooms) ->
                type to rooms.sortedWith(compareByDescending<XqeClassroomSchedule> { it.freePeriodCount }.thenBy { it.name })
            }
    }

    val freeAccent = accentColors(Accent.GREEN)
    val occupiedAccent = accentColors(Accent.RED)
    val eventAccent = accentColors(Accent.ORANGE)
    val freeAccentBg = freeAccent.content.copy(alpha = if (isDark) 0.24f else 0.16f)
    val freeAccentText = freeAccent.content
    val occupiedAccentBg = occupiedAccent.content.copy(alpha = if (isDark) 0.22f else 0.13f)
    val occupiedAccentText = occupiedAccent.content
    val eventAccentBg = eventAccent.content.copy(alpha = if (isDark) 0.24f else 0.16f)
    val eventAccentText = eventAccent.content

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = PagePadding, end = PagePadding, top = 6.dp, bottom = 28.dp + LocalFloatingBarInset.current),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (hasLiveMode || academic.freeClassroomsLoading || !academic.freeClassroomsLoaded) {
            // 1) Date & Building switcher card
            item(key = "kxjs-controls") {
                CampusCard(contentPadding = PaddingValues(14.dp)) {
                    // Date navigation bar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = { viewModel.selectXqeFreeRoomDate(selectedDate.minusDays(1).toString()) },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(Icons.Rounded.ChevronLeft, contentDescription = "前一天", tint = colors.onSurface)
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = dayOffset != 0) {
                                    viewModel.selectXqeFreeRoomDate(today.toString())
                                }
                                .padding(vertical = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = "${selectedDate.monthValue}月${selectedDate.dayOfMonth}日 ${chineseWeekdayShort(selectedDate.dayOfWeek)}",
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = colors.onSurface,
                                )
                                val relTag = when (dayOffset) {
                                    0 -> "今天"
                                    1 -> "明天"
                                    2 -> "后天"
                                    -1 -> "昨天"
                                    else -> null
                                }
                                if (relTag != null) {
                                    StatusBadge(
                                        text = relTag,
                                        containerColor = if (dayOffset == 0) colors.primaryContainer else colors.surfaceContainerHighest,
                                        contentColor = if (dayOffset == 0) colors.onPrimaryContainer else colors.onSurfaceVariant,
                                    )
                                }
                            }
                            if (dayOffset != 0) {
                                Text(
                                    text = "点击回到今天",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                    color = colors.primary,
                                )
                            }
                        }
                        IconButton(
                            onClick = { viewModel.selectXqeFreeRoomDate(selectedDate.plusDays(1).toString()) },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(Icons.Rounded.ChevronRight, contentDescription = "后一天", tint = colors.onSurface)
                        }
                    }

                    // Building selector pills
                    if (orderedBuildings.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            orderedBuildings.forEach { bldg ->
                                val selected = activeBuilding?.code == bldg.code
                                ChoicePill(
                                    text = bldg.shortName,
                                    selected = selected,
                                    onClick = { viewModel.selectXqeFreeRoomBuilding(bldg.code) },
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.45f))
                    Spacer(modifier = Modifier.height(10.dp))

                    // Period filter header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "按节次查空闲",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        if (selectedPeriods.isNotEmpty()) {
                            Text(
                                text = "重置（${formatPeriodSelectionLabel(selectedPeriods)}）",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { updateSelectedPeriods(emptySet()) }
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        } else {
                            Text(
                                text = "可点选大节或单节多选",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    // Quick big-period pills
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ChoicePill(
                            text = "全部",
                            selected = selectedPeriods.isEmpty(),
                            onClick = { updateSelectedPeriods(emptySet()) },
                        )
                        if (dayOffset == 0 && currentPeriod != null && currentPeriod <= maxPeriods) {
                            val nowSet = setOf(currentPeriod)
                            ChoicePill(
                                text = "此刻 · 第${currentPeriod}节",
                                selected = selectedPeriods == nowSet,
                                onClick = {
                                    updateSelectedPeriods(if (selectedPeriods == nowSet) emptySet() else nowSet)
                                },
                            )
                        }
                        QUICK_PERIOD_BLOCKS.filter { (_, set) -> set.max() <= maxPeriods }.forEach { (label, blockSet) ->
                            val isExact = selectedPeriods == blockSet
                            ChoicePill(
                                text = label,
                                selected = isExact,
                                onClick = {
                                    updateSelectedPeriods(if (isExact) emptySet() else blockSet)
                                },
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    // 12-period individual toggle strip (morning 1-4 | afternoon 5-8 | evening 9-12)
                    PeriodToggleStrip(
                        maxPeriods = maxPeriods,
                        selectedPeriods = selectedPeriods,
                        onToggle = { p ->
                            val next = if (p in selectedPeriods) selectedPeriods - p else selectedPeriods + p
                            updateSelectedPeriods(next)
                        },
                    )
                }
            }

            // 2) Search & Room-type / Capacity filters
            if (liveMatrix != null && totalRoomsInBuilding > 0) {
                item(key = "kxjs-filters") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("搜索教室号或类型（如 302、多媒体、实验室）") },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = if (hasBackground) colors.surface.copy(alpha = 0.86f) else colors.surface,
                                unfocusedContainerColor = if (hasBackground) colors.surface.copy(alpha = 0.76f) else colors.surface,
                            ),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (availableTypes.size > 1) {
                                ChoicePill(
                                    text = "全部类型",
                                    selected = selectedType.isBlank(),
                                    onClick = { selectedType = "" },
                                )
                                availableTypes.forEach { (typeLabel, count) ->
                                    ChoicePill(
                                        text = "$typeLabel ($count)",
                                        selected = selectedType == typeLabel,
                                        onClick = { selectedType = if (selectedType == typeLabel) "" else typeLabel },
                                    )
                                }
                            }
                            ChoicePill(text = "不限座", selected = minCapacity == 0, onClick = { minCapacity = 0 })
                            ChoicePill(text = "≥ 60 座", selected = minCapacity == 60, onClick = { minCapacity = 60 })
                            ChoicePill(text = "≥ 100 座", selected = minCapacity == 100, onClick = { minCapacity = 100 })
                        }
                    }
                }

                // 3) Live count + status legend (frosted pill so it stays legible on bright wallpapers)
                item(key = "kxjs-legend") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = if (hasBackground) colors.surface.copy(alpha = 0.72f) else colors.surfaceContainerLow,
                        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.48f)),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val bldgTitle = activeBuilding?.name ?: liveMatrix.buildingCode
                            val summaryText = if (selectedPeriods.isNotEmpty()) {
                                "$bldgTitle · ${formatPeriodSelectionLabel(selectedPeriods)}空闲 ${filteredLiveRooms.size} / $totalRoomsInBuilding 间"
                            } else {
                                "$bldgTitle · 显示 ${filteredLiveRooms.size} / $totalRoomsInBuilding 间"
                            }
                            Text(
                                text = summaryText,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = colors.onSurface,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            LegendDot(color = freeAccentText, label = "空闲")
                            Spacer(modifier = Modifier.width(8.dp))
                            LegendDot(color = occupiedAccentText, label = "有课")
                            Spacer(modifier = Modifier.width(8.dp))
                            LegendDot(color = eventAccentText, label = "其他")
                        }
                    }
                }
            }

            if (academic.freeClassroomsLoading) {
                item(key = "kxjs-loading") { LoadingRow("正在查询实时教室空满状态…") }
            }
            if (academic.freeClassroomsFromCache) {
                val ts = formatCacheTimestamp(academic.freeClassroomsUpdatedAtMs)
                item(key = "kxjs-offline") {
                    InfoNote("学校服务器暂不可连接，当前展示本地缓存空教室${if (ts.isNotBlank()) "（更新于 $ts）" else ""}，网络恢复后可点右上角刷新。")
                }
            }
            if (!academic.freeClassroomsError.isNullOrBlank()) {
                item(key = "kxjs-error") { InfoNote(academic.freeClassroomsError) }
            } else if (liveMatrix != null) {
                if (groupedLiveRooms.isEmpty()) {
                    item(key = "kxjs-empty-filtered") {
                        EmptyState(
                            icon = Icons.Rounded.MeetingRoom,
                            title = if (selectedPeriods.isNotEmpty()) "所选时段暂无空闲教室" else "没有符合条件的教室",
                            description = if (selectedPeriods.isNotEmpty()) {
                                "可切换其他教学楼、调整筛选节次，或放宽容量与类型条件。"
                            } else {
                                "当前教学楼在该条件下无匹配教室。"
                            },
                        )
                    }
                } else {
                    items(groupedLiveRooms, key = { "live-grp-${it.first}" }) { (typeLabel, rooms) ->
                        CampusCard(contentPadding = PaddingValues(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = typeLabel,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = colors.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                StatusBadge(
                                    text = "${rooms.size} 间",
                                    containerColor = colors.primaryContainer,
                                    contentColor = colors.onPrimaryContainer,
                                )
                            }
                            rooms.forEachIndexed { idx, room ->
                                if (idx > 0) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(vertical = 10.dp),
                                        color = colors.outlineVariant.copy(alpha = 0.45f),
                                    )
                                } else {
                                    Spacer(modifier = Modifier.height(10.dp))
                                }
                                ClassroomMatrixRow(
                                    room = room,
                                    maxPeriods = maxPeriods,
                                    selectedPeriods = selectedPeriods,
                                    freeBg = freeAccentBg,
                                    freeText = freeAccentText,
                                    occupiedBg = occupiedAccentBg,
                                    occupiedText = occupiedAccentText,
                                    eventBg = eventAccentBg,
                                    eventText = eventAccentText,
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // Graceful fallback: legacy jwApi room catalog snapshot when oriKxjs returns no buildings
            val legacyBuildingCounts = academic.freeClassrooms
                .filter { it.building.isNotBlank() }
                .groupingBy { it.building }
                .eachCount()
                .entries
                .sortedByDescending { it.value }
            val q = query.trim().lowercase(Locale.US)
            val legacyFiltered = academic.freeClassrooms.filter { room ->
                val matchB = legacySelectedBuilding.isBlank() || room.building == legacySelectedBuilding
                val cap = room.capacity.trim().toIntOrNull() ?: 0
                val matchCap = minCapacity == 0 || cap >= minCapacity
                val matchQ = q.isEmpty() ||
                    room.room.lowercase(Locale.US).contains(q) ||
                    room.building.lowercase(Locale.US).contains(q) ||
                    room.campus.lowercase(Locale.US).contains(q)
                matchB && matchCap && matchQ
            }
            val legacyGrouped = legacyFiltered
                .groupBy { it.building.ifBlank { "未标注楼栋" } }
                .entries
                .sortedBy { it.key }
                .map { (building, rooms) ->
                    building to rooms.groupBy(::inferFloorLabel).entries.sortedBy { it.key }
                }

            item {
                InfoNote("当前展示教务教室目录（共 ${academic.freeClassrooms.size} 间），实时节次空满接口暂未返回楼栋列表。")
            }
            if (legacyBuildingCounts.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ChoicePill(
                            text = "全部楼栋 (${academic.freeClassrooms.size})",
                            selected = legacySelectedBuilding.isBlank(),
                            onClick = { legacySelectedBuilding = "" },
                        )
                        legacyBuildingCounts.take(14).forEach { (building, count) ->
                            ChoicePill(
                                text = "$building ($count)",
                                selected = legacySelectedBuilding == building,
                                onClick = { legacySelectedBuilding = building },
                            )
                        }
                    }
                }
            }
            if (!academic.freeClassroomsError.isNullOrBlank()) {
                item { InfoNote(academic.freeClassroomsError) }
            } else if (legacyGrouped.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Rounded.MeetingRoom,
                        title = "暂无教室数据",
                        description = "请稍后点击右上角刷新重试。",
                    )
                }
            } else {
                items(legacyGrouped, key = { "legacy-bldg-${it.first}" }) { (building, floors) ->
                    val totalInBuilding = floors.sumOf { it.value.size }
                    CampusCard(contentPadding = PaddingValues(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = building,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = colors.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            StatusBadge(
                                text = "$totalInBuilding 间",
                                containerColor = colors.primaryContainer,
                                contentColor = colors.onPrimaryContainer,
                            )
                        }
                        floors.forEach { (floorLabel, rooms) ->
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = floorLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            rooms.sortedBy { it.room }.chunked(3).forEachIndexed { rowIdx, rowRooms ->
                                if (rowIdx > 0) Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    rowRooms.forEach { room ->
                                        RoomCompactTile(room = room, modifier = Modifier.weight(1f))
                                    }
                                    repeat(3 - rowRooms.size) {
                                        Spacer(modifier = Modifier.weight(1f))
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
private fun PeriodToggleStrip(
    maxPeriods: Int,
    selectedPeriods: Set<Int>,
    onToggle: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        for (p in 1..maxPeriods) {
            if (p == 5 || p == 9) {
                Spacer(modifier = Modifier.width(3.dp))
            }
            val selected = p in selectedPeriods
            Surface(
                onClick = { onToggle(p) },
                modifier = Modifier.weight(1f).height(28.dp),
                shape = RoundedCornerShape(7.dp),
                color = if (selected) colors.primary else colors.surfaceContainerHigh,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (selected) colors.primary else colors.outlineVariant.copy(alpha = 0.55f),
                ),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "$p",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            fontFeatureSettings = "tnum",
                        ),
                        color = if (selected) colors.onPrimary else colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ClassroomMatrixRow(
    room: XqeClassroomSchedule,
    maxPeriods: Int,
    selectedPeriods: Set<Int>,
    freeBg: Color,
    freeText: Color,
    occupiedBg: Color,
    occupiedText: Color,
    eventBg: Color,
    eventText: Color,
) {
    val colors = MaterialTheme.colorScheme
    val totalSlots = maxOf(maxPeriods, room.periodStatuses.size).coerceAtMost(16)
    val freeCount = room.freePeriodCount
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = room.name,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (room.capacityText.isNotBlank()) {
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "${room.capacityText}座",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = colors.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            val (badgeText, badgeBg, badgeFg) = when {
                selectedPeriods.isNotEmpty() -> Triple("所选空闲", freeBg, freeText)
                freeCount >= totalSlots && totalSlots > 0 -> Triple("全天空闲", freeBg, freeText)
                freeCount == 0 -> Triple("全天有课", occupiedBg, occupiedText)
                else -> Triple("空 $freeCount/$totalSlots 节", colors.surfaceContainerHigh, colors.onSurfaceVariant)
            }
            StatusBadge(
                text = badgeText,
                containerColor = badgeBg,
                contentColor = badgeFg,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            for (p in 1..totalSlots) {
                if (p == 5 || p == 9) {
                    Spacer(modifier = Modifier.width(3.dp))
                }
                val status = room.periodStatuses.getOrNull(p - 1) ?: XqeSlotStatus.UNKNOWN
                val highlighted = p in selectedPeriods
                val (cellBg, cellFg) = when (status) {
                    XqeSlotStatus.FREE -> freeBg to freeText
                    XqeSlotStatus.OCCUPIED -> occupiedBg to occupiedText
                    XqeSlotStatus.EVENT, XqeSlotStatus.CONFLICT, XqeSlotStatus.UNKNOWN -> eventBg to eventText
                }
                Surface(
                    modifier = Modifier.weight(1f).height(24.dp),
                    shape = RoundedCornerShape(6.dp),
                    color = cellBg,
                    border = if (highlighted) {
                        BorderStroke(1.3.dp, freeText)
                    } else {
                        BorderStroke(0.6.dp, cellFg.copy(alpha = 0.24f))
                    },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "$p",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = if (status.isFree || highlighted) FontWeight.Bold else FontWeight.Normal,
                                fontFeatureSettings = "tnum",
                            ),
                            color = cellFg,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(color))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RoomCompactTile(
    room: XqeFreeClassroom,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceContainerHigh,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = room.room,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val capText = room.capacity.takeIf { it.isNotBlank() }?.let { "${it}座" } ?: room.campus.ifBlank { "—" }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = capText,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp, fontFeatureSettings = "tnum"),
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun SchoolCalendarScreen(state: CampusUiState, viewModel: CampusViewModel) {
    DetailScaffold(
        title = "校历",
        onBack = viewModel::closeDetail,
        actions = {
            IconButton(
                onClick = { viewModel.loadXqeSchoolCalendar(force = true) },
                enabled = !state.xqe.academic.calendarLoading,
            ) { Icon(Icons.Rounded.Refresh, contentDescription = "刷新校历") }
        },
    ) {
        TimetableCalendarView(state, viewModel) { week ->
            viewModel.openTimetableDay(week, state.xqe.selectedDay)
        }
    }
}

@Composable
private fun TimetableCalendarView(
    state: CampusUiState,
    viewModel: CampusViewModel,
    onJumpToWeek: (Int) -> Unit,
) {
    val academic = state.xqe.academic
    val currentWeek = state.xqe.currentWeek
    val colors = MaterialTheme.colorScheme

    LaunchedEffect(state.xqe.isBound) {
        if (state.xqe.isBound && !academic.calendarLoaded && !academic.calendarLoading) {
            viewModel.loadXqeSchoolCalendar()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = PagePadding, end = PagePadding, top = 6.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (academic.calendarLoading) {
            item { LoadingRow("正在加载学期校历与作息…") }
        }
        if (academic.calendarFromCache) {
            val ts = formatCacheTimestamp(academic.calendarUpdatedAtMs)
            item { InfoNote("当前展示本地离线缓存的校历${if (ts.isNotBlank()) "（更新于 $ts）" else ""}，学校网络恢复后点右上角刷新。") }
        }
        if (!academic.calendarError.isNullOrBlank()) {
            item { InfoNote(academic.calendarError) }
        }
        academic.calendar?.let { cal ->
            if (cal.remark.isNotBlank()) {
                item { InfoNote(cal.remark) }
            }
            if (cal.months.isEmpty() && academic.calendarLoaded) {
                item {
                    EmptyState(
                        icon = Icons.Rounded.CalendarMonth,
                        title = "暂无校历数据",
                        description = "当前学期未返回校历排期。",
                    )
                }
            } else {
                val dayHeaders = if (cal.headers.size >= 7) cal.headers.take(7) else listOf("一", "二", "三", "四", "五", "六", "日")
                items(cal.months, key = { "cal-m-${it.yearMonth}" }) { month ->
                    CampusCard(contentPadding = PaddingValues(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = month.yearMonth,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = colors.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "点击周次直达课表",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        // Header row: 周次 + 一..日
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "周",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.width(38.dp),
                            )
                            dayHeaders.forEach { d ->
                                Text(
                                    text = d.replace("星期", "").replace("周", ""),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        month.weeks.forEach { row ->
                            val weekNo = row.weekNumber.toIntOrNull()
                            val isCurrent = weekNo != null && weekNo == currentWeek
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isCurrent) colors.primaryContainer.copy(alpha = 0.65f) else colors.surface.copy(alpha = 0f))
                                    .then(
                                        if (weekNo != null && weekNo > 0) {
                                            Modifier.clickable { onJumpToWeek(weekNo) }
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .padding(vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier.width(38.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (weekNo != null) {
                                        Surface(
                                            shape = CircleShape,
                                            color = if (isCurrent) colors.primary else colors.surfaceContainerHighest,
                                        ) {
                                            Text(
                                                text = "$weekNo",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontWeight = FontWeight.Bold,
                                                    fontFeatureSettings = "tnum",
                                                ),
                                                color = if (isCurrent) colors.onPrimary else colors.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                            )
                                        }
                                    } else {
                                        Text("—", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                                    }
                                }
                                for (i in 0 until 7) {
                                    val cell = row.days.getOrNull(i).orEmpty()
                                    Text(
                                        text = cell.ifBlank { "·" },
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontWeight = if (isCurrent && cell.isNotBlank()) FontWeight.SemiBold else FontWeight.Normal,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = when {
                                            cell.isBlank() -> colors.onSurfaceVariant.copy(alpha = 0.35f)
                                            isCurrent -> colors.onPrimaryContainer
                                            else -> colors.onSurface
                                        },
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        if (academic.jwBellPeriods.isNotEmpty()) {
            item { SectionHeader(title = "学校官方作息时间") }
            item {
                CampusCard(contentPadding = PaddingValues(14.dp)) {
                    academic.jwBellPeriods.chunked(2).forEachIndexed { rowIdx, pair ->
                        if (rowIdx > 0) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 8.dp),
                                color = colors.outlineVariant.copy(alpha = 0.5f),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            pair.forEach { period ->
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        Icons.Rounded.Schedule,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                        tint = colors.primary,
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = period.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.onSurface,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = period.timeRange,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = colors.onSurfaceVariant,
                                    )
                                }
                            }
                            if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}
