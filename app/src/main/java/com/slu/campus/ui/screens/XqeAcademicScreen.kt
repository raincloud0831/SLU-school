package com.slu.campus.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Grade
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.School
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
import com.slu.campus.online.XqeGradeFlag
import com.slu.campus.online.XqeGradePassStatus
import com.slu.campus.online.formatCacheTimestamp
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.DetailRoute
import com.slu.campus.ui.components.CampusCard
import com.slu.campus.ui.components.ChoicePill
import com.slu.campus.ui.components.DetailScaffold
import com.slu.campus.ui.components.EmptyState
import com.slu.campus.ui.components.HeroCardContainer
import com.slu.campus.ui.components.InfoNote
import com.slu.campus.ui.components.LoadingRow
import com.slu.campus.ui.components.PagePadding
import com.slu.campus.ui.components.SectionHeader
import com.slu.campus.ui.components.StatusBadge
import com.slu.campus.ui.theme.heroBlueGradient
import java.util.Locale

private enum class AcademicCenterTab(val label: String) {
    GRADES("学业成绩"),
    EXAMS("考试安排"),
    TRAINING_PLAN("培养方案"),
}

/**
 * Focused academic & exam center (学业成绩 · 考试安排 · 培养方案).
 * Free classrooms and school calendar live directly inside TimetableScreen where students expect them.
 */
@Composable
fun XqeAcademicScreen(
    initialSection: Int,
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val xqe = state.xqe
    val academic = xqe.academic
    val colors = MaterialTheme.colorScheme
    var selectedTab by rememberSaveable(initialSection) {
        mutableIntStateOf(initialSection.coerceIn(0, AcademicCenterTab.entries.lastIndex))
    }
    var planQuery by rememberSaveable { mutableStateOf("") }
    var selectedPlanTerm by rememberSaveable { mutableStateOf("ALL") }

    val tab = AcademicCenterTab.entries[selectedTab]

    LaunchedEffect(xqe.isBound, tab) {
        if (!xqe.isBound) return@LaunchedEffect
        when (tab) {
            AcademicCenterTab.TRAINING_PLAN -> viewModel.loadXqeTrainingPlan()
            AcademicCenterTab.GRADES -> viewModel.loadXqeGrades()
            AcademicCenterTab.EXAMS -> viewModel.loadXqeExams()
        }
    }

    DetailScaffold(
        title = "学业与考务",
        onBack = viewModel::closeDetail,
        actions = {
            if (xqe.isBound) {
                IconButton(
                    onClick = {
                        when (tab) {
                            AcademicCenterTab.TRAINING_PLAN -> viewModel.loadXqeTrainingPlan(force = true)
                            AcademicCenterTab.GRADES -> viewModel.loadXqeGrades(force = true)
                            AcademicCenterTab.EXAMS -> viewModel.loadXqeExams(force = true)
                        }
                    },
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "刷新")
                }
            }
        },
    ) {
        if (!xqe.isBound) {
            Box(modifier = Modifier.fillMaxSize().padding(PagePadding), contentAlignment = Alignment.Center) {
                EmptyState(
                    icon = Icons.Rounded.School,
                    title = "尚未绑定喜鹊儿教务",
                    description = "绑定喜鹊儿账号后即可只读查看学业成绩、考试安排与培养方案计划学分。",
                    actionLabel = "去绑定喜鹊儿",
                    onAction = { viewModel.openDetail(DetailRoute.BindXiqueer) },
                )
            }
            return@DetailScaffold
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = PagePadding, end = PagePadding, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surface.copy(alpha = 0.82f),
                    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        AcademicCenterTab.entries.forEachIndexed { idx, item ->
                            val selected = idx == selectedTab
                            Surface(
                                onClick = { selectedTab = idx },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) colors.primary else Color.Transparent,
                            ) {
                                Text(
                                    text = item.label,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    ),
                                    color = if (selected) colors.onPrimary else colors.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(vertical = 9.dp),
                                )
                            }
                        }
                    }
                }
            }

            when (tab) {
                AcademicCenterTab.TRAINING_PLAN -> {
                    val plan = academic.trainingPlan
                    item {
                        HeroCardContainer(gradient = heroBlueGradient()) {
                            Text(
                                text = "培养方案 · 计划学分",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White.copy(alpha = 0.85f),
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Bottom,
                            ) {
                                Text(
                                    text = plan?.let { formatCredit(it.totalPlanCredits) } ?: "—",
                                    style = MaterialTheme.typography.displaySmall.copy(
                                        fontSize = 36.sp,
                                        lineHeight = 40.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = Color.White,
                                )
                                if (plan != null) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "计划学分",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = Color.White.copy(alpha = 0.86f),
                                        modifier = Modifier.padding(bottom = 5.dp),
                                    )
                                }
                                Spacer(modifier = Modifier.weight(1f))
                                if (plan != null) {
                                    Text(
                                        text = "理论 ${plan.theoryCourseCount} 门 · 实践 ${plan.practiceItemCount} 项",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White.copy(alpha = 0.9f),
                                        modifier = Modifier.padding(bottom = 5.dp),
                                    )
                                }
                            }
                            if (plan != null && plan.totalPlanCredits > 0.0) {
                                val theoryRatio = (plan.totalTheoryCredits / plan.totalPlanCredits).toFloat().coerceIn(0f, 1f)
                                Spacer(modifier = Modifier.height(14.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(Color.White.copy(alpha = 0.24f)),
                                ) {
                                    if (theoryRatio > 0f) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(theoryRatio)
                                                .fillMaxHeight()
                                                .background(Color.White),
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "理论课 ${formatCredit(plan.totalTheoryCredits)} 学分",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = Color.White.copy(alpha = 0.9f),
                                    )
                                    Text(
                                        text = "实践环节 ${formatCredit(plan.totalPracticeCredits)} 学分（非已获学分）",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = Color.White.copy(alpha = 0.82f),
                                    )
                                }
                            }
                        }
                    }
                    if (academic.trainingPlanLoading) {
                        item { LoadingRow("正在加载培养方案…") }
                    }
                    if (academic.trainingPlanFromCache) {
                        val ts = formatCacheTimestamp(academic.trainingPlanUpdatedAtMs)
                        item { InfoNote("当前展示本地离线缓存的培养方案${if (ts.isNotBlank()) "（更新于 $ts）" else ""}，学校网络恢复后点右上角刷新。") }
                    }
                    if (!academic.trainingPlanError.isNullOrBlank()) {
                        item { InfoNote(academic.trainingPlanError) }
                    } else if (plan != null && plan.isEmpty && academic.trainingPlanLoaded) {
                        item {
                            EmptyState(
                                icon = Icons.AutoMirrored.Rounded.MenuBook,
                                title = "暂无培养方案数据",
                                description = "教务接口未返回理论课或实践环节记录。",
                            )
                        }
                    } else if (plan != null) {
                        item {
                            OutlinedTextField(
                                value = planQuery,
                                onValueChange = { planQuery = it },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("搜索课程名称或类别") },
                                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = colors.surface.copy(alpha = 0.88f),
                                    unfocusedContainerColor = colors.surface.copy(alpha = 0.78f),
                                ),
                            )
                        }
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ChoicePill(
                                    text = "全部",
                                    selected = selectedPlanTerm == "ALL",
                                    onClick = { selectedPlanTerm = "ALL" },
                                )
                                plan.theoryGroups.forEach { g ->
                                    ChoicePill(
                                        text = g.termLabel,
                                        selected = selectedPlanTerm == g.termLabel,
                                        onClick = { selectedPlanTerm = g.termLabel },
                                    )
                                }
                                if (plan.practiceGroups.isNotEmpty()) {
                                    ChoicePill(
                                        text = "实践环节",
                                        selected = selectedPlanTerm == "PRACTICE",
                                        onClick = { selectedPlanTerm = "PRACTICE" },
                                    )
                                }
                            }
                        }
                        val q = planQuery.trim().lowercase(Locale.US)
                        val visibleTheory = plan.theoryGroups.filter {
                            selectedPlanTerm == "ALL" || selectedPlanTerm == it.termLabel
                        }.mapNotNull { g ->
                            val courses = if (q.isEmpty()) g.courses else g.courses.filter {
                                it.name.lowercase(Locale.US).contains(q) || it.category.lowercase(Locale.US).contains(q)
                            }
                            if (courses.isEmpty()) null else g.copy(courses = courses)
                        }
                        val visiblePractice = if (selectedPlanTerm == "ALL" || selectedPlanTerm == "PRACTICE") {
                            plan.practiceGroups.mapNotNull { g ->
                                val items = if (q.isEmpty()) g.items else g.items.filter {
                                    it.name.lowercase(Locale.US).contains(q) || it.category.lowercase(Locale.US).contains(q)
                                }
                                if (items.isEmpty()) null else g.copy(items = items)
                            }
                        } else {
                            emptyList()
                        }

                        visibleTheory.forEach { group ->
                            item(key = "pyfa-hdr-${group.termLabel}") {
                                SectionHeader(
                                    title = group.termLabel,
                                    supporting = "${group.courses.size} 门理论课 · ${formatCredit(group.totalCredits)} 学分",
                                )
                            }
                            item(key = "pyfa-grp-${group.termLabel}") {
                                CampusCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                                    group.courses.forEachIndexed { idx, course ->
                                        if (idx > 0) {
                                            HorizontalDivider(
                                                modifier = Modifier.padding(horizontal = 16.dp),
                                                color = colors.outlineVariant.copy(alpha = 0.5f),
                                            )
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = course.name,
                                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                    color = colors.onSurface,
                                                )
                                                Spacer(modifier = Modifier.height(4.dp))
                                                val hoursParts = listOfNotNull(
                                                    course.totalHours.takeIf { it.isNotBlank() }?.let { "总$it" },
                                                    course.lectureHours.takeIf { it.isNotBlank() && it != "0" }?.let { "讲$it" },
                                                    course.labHours.takeIf { it.isNotBlank() && it != "0" }?.let { "实$it" },
                                                    course.computerHours.takeIf { it.isNotBlank() && it != "0" }?.let { "机$it" },
                                                ).joinToString("/")
                                                Text(
                                                    text = listOfNotNull(
                                                        course.category.takeIf { it.isNotBlank() },
                                                        course.examMode.takeIf { it.isNotBlank() },
                                                        hoursParts.takeIf { it.isNotBlank() }?.let { "学时 $it" },
                                                    ).joinToString(" · "),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = colors.onSurfaceVariant,
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(10.dp))
                                            StatusBadge(
                                                text = "${formatCredit(course.credits)} 分",
                                                containerColor = colors.primaryContainer,
                                                contentColor = colors.onPrimaryContainer,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        visiblePractice.forEach { group ->
                            item(key = "pyfa-prac-hdr-${group.groupLabel}") {
                                SectionHeader(
                                    title = "实践环节 · ${group.groupLabel}",
                                    supporting = "${group.items.size} 项 · ${formatCredit(group.totalCredits)} 学分",
                                )
                            }
                            item(key = "pyfa-prac-grp-${group.groupLabel}") {
                                CampusCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                                    group.items.forEachIndexed { idx, item ->
                                        if (idx > 0) {
                                            HorizontalDivider(
                                                modifier = Modifier.padding(horizontal = 16.dp),
                                                color = colors.outlineVariant.copy(alpha = 0.5f),
                                            )
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = item.name,
                                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                )
                                                val meta = listOfNotNull(
                                                    item.category.takeIf { it.isNotBlank() },
                                                    item.examMode.takeIf { it.isNotBlank() },
                                                    item.totalHours.takeIf { it.isNotBlank() }?.let { "总学时 $it" },
                                                ).joinToString(" · ")
                                                if (meta.isNotBlank()) {
                                                    Spacer(modifier = Modifier.height(3.dp))
                                                    Text(meta, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(10.dp))
                                            StatusBadge(
                                                text = "${formatCredit(item.credits)} 分",
                                                containerColor = colors.tertiaryContainer,
                                                contentColor = colors.onTertiaryContainer,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                AcademicCenterTab.GRADES -> {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            XqeGradeFlag.entries.forEach { flag ->
                                ChoicePill(
                                    text = flag.label,
                                    selected = academic.gradeFlag == flag,
                                    onClick = { viewModel.loadXqeGrades(flag = flag, force = true) },
                                )
                            }
                        }
                    }
                    if (academic.gradeTerms.isNotEmpty()) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                academic.gradeTerms.take(12).forEach { term ->
                                    ChoicePill(
                                        text = term.shortLabel,
                                        selected = academic.selectedGradeTermCode == term.code,
                                        onClick = { viewModel.loadXqeGrades(termCode = term.code, force = true) },
                                    )
                                }
                            }
                        }
                    }
                    if (academic.gradesLoading) {
                        item { LoadingRow("正在查询学业成绩与等级考试…") }
                    }
                    if (academic.gradesFromCache) {
                        val ts = formatCacheTimestamp(academic.gradesUpdatedAtMs)
                        item { InfoNote("当前展示本地离线缓存的成绩记录${if (ts.isNotBlank()) "（更新于 $ts）" else ""}，学校网络恢复后点右上角刷新。") }
                    }
                    if (!academic.gradesError.isNullOrBlank()) {
                        item { InfoNote(academic.gradesError) }
                    } else {
                        val summary = academic.gradeSummary
                        if (summary != null && summary.items.isNotEmpty()) {
                            item {
                                HeroCardContainer(gradient = heroBlueGradient()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column {
                                            Text("本学期已获学分", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.85f))
                                            Text(
                                                text = summary.earnedCredits?.let(::formatCredit) ?: "待统计",
                                                style = MaterialTheme.typography.headlineMedium.copy(
                                                    fontWeight = FontWeight.Bold,
                                                    fontFeatureSettings = "tnum",
                                                ),
                                                color = Color.White,
                                            )
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = "通过 ${summary.passedCount} · 未过 ${summary.failedCount}",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = Color.White,
                                            )
                                            summary.averageGpa?.let {
                                                Text(
                                                    text = "加权均绩 ${String.format(Locale.US, "%.2f", it)}",
                                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                                    color = Color.White.copy(alpha = 0.88f),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            items(summary.items.indices.toList(), key = { "grade-$it" }) { idx ->
                                val item = summary.items[idx]
                                CampusCard(contentPadding = PaddingValues(15.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(item.courseName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                            val meta = listOfNotNull(
                                                item.credits?.let { "${formatCredit(it)} 学分" },
                                                item.category.takeIf { it.isNotBlank() },
                                                item.studyType.takeIf { it.isNotBlank() },
                                                item.gpaText.takeIf { it.isNotBlank() }?.let { "绩点 $it" },
                                                item.remark.takeIf { it.isNotBlank() },
                                            ).joinToString(" · ")
                                            if (meta.isNotBlank()) {
                                                Spacer(modifier = Modifier.height(4.dp))
                                                Text(meta, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        StatusBadge(
                                            text = item.scoreText.ifBlank { "—" },
                                            containerColor = when (item.passStatus) {
                                                XqeGradePassStatus.PASSED -> colors.tertiaryContainer
                                                XqeGradePassStatus.FAILED -> colors.errorContainer
                                                XqeGradePassStatus.UNKNOWN -> colors.surfaceContainerHigh
                                            },
                                            contentColor = when (item.passStatus) {
                                                XqeGradePassStatus.PASSED -> colors.onTertiaryContainer
                                                XqeGradePassStatus.FAILED -> colors.onErrorContainer
                                                XqeGradePassStatus.UNKNOWN -> colors.onSurfaceVariant
                                            },
                                        )
                                    }
                                }
                            }
                        } else if (academic.gradesLoaded) {
                            item {
                                CampusCard(contentPadding = PaddingValues(18.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.Grade, contentDescription = null, tint = colors.primary, modifier = Modifier.size(22.dp))
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("当前学期暂无已公布成绩", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                "教务系统返回空列表，未公布成绩不会计作 0 学分；出分后点击右上角刷新即可。",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item { SectionHeader(title = "等级考试成绩") }
                    if (!academic.levelExamsError.isNullOrBlank()) {
                        item { InfoNote(academic.levelExamsError) }
                    } else if (academic.levelExams.isEmpty() && academic.levelExamsLoaded) {
                        item { InfoNote("当前账号暂无已公布的等级考试成绩（CET / 计算机等级等）。") }
                    } else {
                        items(academic.levelExams.indices.toList(), key = { "lvl-$it" }) { idx ->
                            val item = academic.levelExams[idx]
                            CampusCard(contentPadding = PaddingValues(15.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        val meta = listOfNotNull(
                                            item.category.takeIf { it.isNotBlank() },
                                            item.examYearMonth.takeIf { it.isNotBlank() },
                                            item.writtenScore.takeIf { it.isNotBlank() }?.let { "笔试 $it" },
                                            item.practicalScore.takeIf { it.isNotBlank() }?.let { "实操 $it" },
                                        ).joinToString(" · ")
                                        if (meta.isNotBlank()) {
                                            Spacer(modifier = Modifier.height(3.dp))
                                            Text(meta, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                                        }
                                    }
                                    if (item.totalScore.isNotBlank()) {
                                        Text(
                                            text = item.totalScore,
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontFeatureSettings = "tnum",
                                            ),
                                            color = colors.primary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                AcademicCenterTab.EXAMS -> {
                    if (academic.examRounds.isNotEmpty()) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                academic.examRounds.forEach { round ->
                                    ChoicePill(
                                        text = round.roundName,
                                        selected = academic.selectedExamRound == round,
                                        onClick = { viewModel.selectXqeExamRound(round) },
                                    )
                                }
                            }
                        }
                    }
                    if (academic.examsLoading) {
                        item { LoadingRow("正在查询考试安排…") }
                    }
                    if (academic.examsFromCache) {
                        val ts = formatCacheTimestamp(academic.examsUpdatedAtMs)
                        item { InfoNote("当前展示本地离线缓存的考试安排${if (ts.isNotBlank()) "（更新于 $ts）" else ""}，学校网络恢复后点右上角刷新。") }
                    }
                    if (!academic.examsError.isNullOrBlank()) {
                        item { InfoNote(academic.examsError) }
                    } else if (academic.examsLoaded && academic.exams.isEmpty()) {
                        item {
                            EmptyState(
                                icon = Icons.AutoMirrored.Rounded.EventNote,
                                title = "暂无考试安排",
                                description = buildString {
                                    val r = academic.selectedExamRound
                                    if (r != null) append("轮次「${r.roundName}（${r.termCode}）」未返回排考记录。")
                                    else append("教务系统当前未返回已发布的考试安排。")
                                    append("正式排考以学校教务处通知为准。")
                                },
                                actionLabel = "刷新考试安排",
                                onAction = { viewModel.loadXqeExams(force = true) },
                            )
                        }
                    } else {
                        items(academic.exams.indices.toList(), key = { "exam-$it" }) { idx ->
                            val exam = academic.exams[idx]
                            CampusCard(contentPadding = PaddingValues(15.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                                    Text(
                                        text = exam.courseName,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (exam.seatNumber.isNotBlank()) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        StatusBadge("座位 ${exam.seatNumber}", colors.primaryContainer, colors.onPrimaryContainer)
                                    }
                                }
                                if (exam.timeText.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(14.dp), tint = colors.primary)
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(exam.timeText, style = MaterialTheme.typography.bodySmall, color = colors.primary)
                                    }
                                }
                                if (exam.location.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.LocationOn, contentDescription = null, modifier = Modifier.size(14.dp), tint = colors.onSurfaceVariant)
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = listOf(exam.location, exam.examMode).filter { it.isNotBlank() }.joinToString(" · "),
                                            style = MaterialTheme.typography.labelSmall,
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
    }
}

private fun formatCredit(value: Double): String =
    if (value == value.toLong().toDouble()) value.toLong().toString()
    else String.format(Locale.US, "%.1f", value)
