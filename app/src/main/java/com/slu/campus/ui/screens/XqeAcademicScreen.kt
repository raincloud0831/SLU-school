package com.slu.campus.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Grade
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slu.campus.online.XqeGradeFlag
import com.slu.campus.online.XqeGradePassStatus
import com.slu.campus.online.XqeCustomExam
import com.slu.campus.online.XqeEvaluationQuestion
import com.slu.campus.online.XqeEvaluationTask
import com.slu.campus.online.formatCacheTimestamp
import com.slu.campus.ui.CampusUiState
import com.slu.campus.ui.CampusViewModel
import com.slu.campus.ui.DetailRoute
import com.slu.campus.ui.XqeEvaluationUiState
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
import com.slu.campus.ui.components.SecondaryActionButton
import com.slu.campus.ui.components.StatusBadge
import com.slu.campus.ui.theme.heroBlueGradient
import java.util.Locale

private enum class AcademicCenterTab(val label: String) {
    GRADES("学业成绩"),
    EXAMS("考试安排"),
    EVALUATION("学生评教"),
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
    val evaluation = academic.evaluation
    val colors = MaterialTheme.colorScheme
    var selectedTab by rememberSaveable(initialSection) {
        mutableIntStateOf(initialSection.coerceIn(0, AcademicCenterTab.entries.lastIndex))
    }
    var planQuery by rememberSaveable { mutableStateOf("") }
    var selectedPlanTerm by rememberSaveable { mutableStateOf("ALL") }
    var customExamEditor by remember { mutableStateOf<XqeCustomExam?>(null) }
    var showCustomExamEditor by remember { mutableStateOf(false) }
    var customExamDeleteCandidate by remember { mutableStateOf<XqeCustomExam?>(null) }
    var evaluationFilter by rememberSaveable { mutableStateOf("pending") }

    val tab = AcademicCenterTab.entries[selectedTab]

    if (evaluation.selectedTask != null) {
        XqeEvaluationFormScreen(state = state, viewModel = viewModel)
        return
    }

    LaunchedEffect(xqe.isBound, tab) {
        if (!xqe.isBound) return@LaunchedEffect
        when (tab) {
            AcademicCenterTab.TRAINING_PLAN -> viewModel.loadXqeTrainingPlan()
            AcademicCenterTab.GRADES -> viewModel.loadXqeGrades()
            AcademicCenterTab.EXAMS -> viewModel.loadXqeExams()
            AcademicCenterTab.EVALUATION -> viewModel.loadXqeEvaluations()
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
                            AcademicCenterTab.EVALUATION -> viewModel.loadXqeEvaluations(force = true)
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

                AcademicCenterTab.EVALUATION -> {
                    item {
                        EvaluationHeroCard(evaluation = evaluation)
                    }
                    if (evaluation.loading && !evaluation.tasksLoaded) {
                        item { LoadingRow("正在查询学生评教任务…") }
                    }
                    if (!evaluation.error.isNullOrBlank()) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                InfoNote(evaluation.error)
                                SecondaryActionButton(
                                    text = "重新加载评教任务",
                                    onClick = { viewModel.loadXqeEvaluations(force = true) },
                                    leadingIcon = Icons.Rounded.Refresh,
                                )
                            }
                        }
                    }
                    if (evaluation.tasksLoaded && evaluation.error.isNullOrBlank()) {
                        val pendingCount = evaluation.tasks.count { !it.completed }
                        val doneCount = evaluation.tasks.count { it.completed }
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ChoicePill(
                                    text = "待评 $pendingCount",
                                    selected = evaluationFilter == "pending",
                                    onClick = { evaluationFilter = "pending" },
                                )
                                ChoicePill(
                                    text = "已评 $doneCount",
                                    selected = evaluationFilter == "done",
                                    onClick = { evaluationFilter = "done" },
                                )
                                ChoicePill(
                                    text = "全部 ${evaluation.tasks.size}",
                                    selected = evaluationFilter == "all",
                                    onClick = { evaluationFilter = "all" },
                                )
                            }
                        }
                        val filteredTasks = when (evaluationFilter) {
                            "pending" -> evaluation.tasks.filterNot { it.completed }
                            "done" -> evaluation.tasks.filter { it.completed }
                            else -> evaluation.tasks
                        }
                        if (filteredTasks.isEmpty()) {
                            item {
                                EmptyState(
                                    icon = Icons.Rounded.CheckCircle,
                                    title = when {
                                        evaluation.tasks.isEmpty() -> "当前没有评教任务"
                                        evaluationFilter == "pending" -> "待评任务已全部完成"
                                        evaluationFilter == "done" -> "还没有已完成的评教"
                                        else -> "暂无评教记录"
                                    },
                                    description = if (evaluation.tasks.isEmpty()) {
                                        "学校当前未开放学生评教，或本学期没有需要评价的课程。"
                                    } else {
                                        "评教状态与任务排序以学校教务系统为准。"
                                    },
                                    actionLabel = "刷新评教任务",
                                    onAction = { viewModel.loadXqeEvaluations(force = true) },
                                )
                            }
                        } else {
                            val grouped = filteredTasks.groupBy { it.courseCode to it.courseName }
                            grouped.forEach { (course, tasks) ->
                                item(key = "evaluation-course-${course.first}-${course.second}") {
                                    EvaluationCourseCard(
                                        courseCode = course.first,
                                        courseName = course.second,
                                        tasks = tasks,
                                        onOpen = viewModel::openXqeEvaluation,
                                    )
                                }
                            }
                        }
                    }
                }

                AcademicCenterTab.EXAMS -> {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "自定义考试",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "手动添加的考试仅保存在当前账号本机，不提交学校系统。",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            SecondaryActionButton(
                                text = "新增",
                                leadingIcon = Icons.Rounded.Add,
                                onClick = {
                                    customExamEditor = null
                                    showCustomExamEditor = true
                                },
                            )
                        }
                    }
                    if (academic.customExams.isNotEmpty()) {
                        items(academic.customExams, key = { "custom-exam-${it.id}" }) { exam ->
                            CustomExamCard(
                                exam = exam,
                                onEdit = {
                                    customExamEditor = exam
                                    showCustomExamEditor = true
                                },
                                onDelete = { customExamDeleteCandidate = exam },
                            )
                        }
                    }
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

    if (showCustomExamEditor) {
        CustomExamEditDialog(
            initial = customExamEditor,
            onDismiss = { showCustomExamEditor = false },
            onSave = { course, time, location, seat, mode ->
                if (
                    viewModel.saveXqeCustomExam(
                        existingId = customExamEditor?.id,
                        courseName = course,
                        timeText = time,
                        location = location,
                        seatNumber = seat,
                        examMode = mode,
                    )
                ) {
                    showCustomExamEditor = false
                    customExamEditor = null
                }
            },
        )
    }

    customExamDeleteCandidate?.let { target ->
        AlertDialog(
            onDismissRequest = { customExamDeleteCandidate = null },
            title = { Text("删除自定义考试") },
            text = { Text("确定删除「${target.courseName}」吗？官方教务排考不会受影响。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteXqeCustomExam(target.id)
                        customExamDeleteCandidate = null
                    },
                ) {
                    Text("删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { customExamDeleteCandidate = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun CustomExamEditDialog(
    initial: XqeCustomExam?,
    onDismiss: () -> Unit,
    onSave: (course: String, time: String, location: String, seat: String, mode: String) -> Unit,
) {
    var course by remember(initial?.id) { mutableStateOf(initial?.courseName.orEmpty()) }
    var time by remember(initial?.id) { mutableStateOf(initial?.timeText.orEmpty()) }
    var location by remember(initial?.id) { mutableStateOf(initial?.location.orEmpty()) }
    var seat by remember(initial?.id) { mutableStateOf(initial?.seatNumber.orEmpty()) }
    var mode by remember(initial?.id) { mutableStateOf(initial?.examMode.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "新增自定义考试" else "编辑自定义考试") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "仅保存在当前喜鹊儿账号的本机，不会提交到学校系统，也不影响官方排考。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = course,
                    onValueChange = { course = it.take(80) },
                    label = { Text("课程名称 *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = time,
                    onValueChange = { time = it.take(120) },
                    label = { Text("考试时间") },
                    placeholder = { Text("如 2026-12-30 09:00-11:00") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it.take(80) },
                    label = { Text("考试地点") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = seat,
                    onValueChange = { seat = it.take(30) },
                    label = { Text("座位号") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = mode,
                    onValueChange = { mode = it.take(30) },
                    label = { Text("考试形式") },
                    placeholder = { Text("闭卷 / 开卷 / 机考等") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = course.isNotBlank(),
                onClick = { onSave(course, time, location, seat, mode) },
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun CustomExamCard(
    exam: XqeCustomExam,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    CampusCard(contentPadding = PaddingValues(15.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Text(
                text = exam.courseName,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                modifier = Modifier.weight(1f),
            )
            StatusBadge("自定义", colors.tertiaryContainer, colors.onTertiaryContainer)
            IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.Edit, contentDescription = "编辑 ${exam.courseName}", modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.Delete, contentDescription = "删除 ${exam.courseName}", tint = colors.error, modifier = Modifier.size(18.dp))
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
        val detail = buildList {
            exam.location.takeIf { it.isNotBlank() }?.let(::add)
            exam.seatNumber.takeIf { it.isNotBlank() }?.let { add("座位 $it") }
            exam.examMode.takeIf { it.isNotBlank() }?.let(::add)
        }.joinToString(" · ")
        if (detail.isNotBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(detail, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        }
    }
}

private fun formatCredit(value: Double): String =
    if (value == value.toLong().toDouble()) value.toLong().toString()
    else String.format(Locale.US, "%.1f", value)

@Composable
private fun EvaluationProgressBar(
    fraction: Float,
    color: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(trackColor),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(color),
        )
    }
}

@Composable
private fun EvaluationHeroCard(evaluation: XqeEvaluationUiState) {
    val white = Color.White
    val total = evaluation.tasks.size
    val done = evaluation.tasks.count { it.completed }
    val pending = total - done
    HeroCardContainer(gradient = heroBlueGradient()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "学生评教",
                style = MaterialTheme.typography.labelMedium,
                color = white.copy(alpha = 0.84f),
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = evaluation.termTitle.ifBlank { "本学期学生评教" },
                style = MaterialTheme.typography.titleMedium,
                color = white,
                fontWeight = FontWeight.Bold,
            )
            if (evaluation.timeRange.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "评教时间：${evaluation.timeRange}",
                    style = MaterialTheme.typography.bodySmall,
                    color = white.copy(alpha = 0.86f),
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            EvaluationProgressBar(
                fraction = if (total > 0) done.toFloat() / total.toFloat() else 0f,
                color = white,
                trackColor = white.copy(alpha = 0.24f),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "已评 $done / $total",
                    style = MaterialTheme.typography.labelMedium,
                    color = white,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.weight(1f))
                StatusBadge(
                    text = "待评 $pending",
                    containerColor = white.copy(alpha = 0.18f),
                    contentColor = white,
                )
                Spacer(modifier = Modifier.width(6.dp))
                StatusBadge(
                    text = "已评 $done",
                    containerColor = white.copy(alpha = 0.18f),
                    contentColor = white,
                )
            }
        }
    }
}

@Composable
private fun EvaluationCourseCard(
    courseCode: String,
    courseName: String,
    tasks: List<XqeEvaluationTask>,
    onOpen: (XqeEvaluationTask) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val credits = tasks.firstOrNull()?.credits.orEmpty()
    CampusCard(contentPadding = PaddingValues(16.dp)) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = courseName.ifBlank { "评教课程" },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "课程代码 ${courseCode.ifBlank { "—" }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                if (credits.isNotBlank()) {
                    StatusBadge(
                        text = "$credits 学分",
                        containerColor = colors.primaryContainer,
                        contentColor = colors.onPrimaryContainer,
                    )
                }
            }
            tasks.forEachIndexed { index, task ->
                if (index == 0) {
                    Spacer(modifier = Modifier.height(10.dp))
                } else {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 8.dp),
                        color = colors.outlineVariant.copy(alpha = 0.55f),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = task.teacherName.ifBlank { "任课教师" },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            StatusBadge(
                                text = if (task.completed) "已评" else "待评",
                                containerColor = if (task.completed) {
                                    colors.tertiaryContainer
                                } else {
                                    colors.secondaryContainer
                                },
                                contentColor = if (task.completed) {
                                    colors.onTertiaryContainer
                                } else {
                                    colors.onSecondaryContainer
                                },
                                showDot = true,
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = buildString {
                                if (task.typeName.isNotBlank()) append(task.typeName)
                                if (task.typeName.isNotBlank()) append(" · ")
                                append(if (task.completed) "已完成，可查看" else "等待评价")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { onOpen(task) }) {
                        Text(if (task.completed) "查看" else "评价")
                    }
                }
            }
        }
    }
}

@Composable
private fun XqeEvaluationFormScreen(
    state: CampusUiState,
    viewModel: CampusViewModel,
) {
    val colors = MaterialTheme.colorScheme
    val evaluation = state.xqe.academic.evaluation
    val task = evaluation.selectedTask ?: return
    val form = evaluation.form
    val readOnly = task.completed
    val questions = form?.questions.orEmpty()
    val total = questions.size
    val answered = questions.count { question ->
        evaluation.answers[question.id]?.let { code -> question.options.any { it.code == code } } == true
    }
    val missingRequired = questions.count { it.required && it.id !in evaluation.answers }
    var showSubmitConfirm by remember { mutableStateOf(false) }
    var showExitConfirm by remember { mutableStateOf(false) }

    val requestBack: () -> Unit = {
        if (!evaluation.submitting) {
            if (!readOnly && !evaluation.submitSuccess && evaluation.answers.isNotEmpty()) {
                showExitConfirm = true
            } else {
                viewModel.closeXqeEvaluation()
            }
        }
    }
    BackHandler { requestBack() }

    DetailScaffold(
        title = if (readOnly) "评价详情" else "学生评教",
        onBack = requestBack,
    ) {
        when {
            evaluation.formLoading -> {
                Box(modifier = Modifier.fillMaxSize().padding(PagePadding), contentAlignment = Alignment.Center) {
                    LoadingRow("正在加载评教问卷…")
                }
            }
            !evaluation.formError.isNullOrBlank() -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(PagePadding),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    InfoNote(evaluation.formError)
                    SecondaryActionButton(
                        text = "重新加载问卷",
                        onClick = { viewModel.openXqeEvaluation(task) },
                        leadingIcon = Icons.Rounded.Refresh,
                    )
                    SecondaryActionButton(
                        text = "返回评教列表",
                        onClick = viewModel::closeXqeEvaluation,
                    )
                }
            }
            form == null || total == 0 -> {
                Box(modifier = Modifier.fillMaxSize().padding(PagePadding), contentAlignment = Alignment.Center) {
                    EmptyState(
                        icon = Icons.AutoMirrored.Rounded.EventNote,
                        title = "问卷没有可用题目",
                        description = "学校返回的评教问卷为空，请稍后刷新任务列表重试。",
                        actionLabel = "返回列表",
                        onAction = viewModel::closeXqeEvaluation,
                    )
                }
            }
            else -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(start = PagePadding, end = PagePadding, top = 8.dp, bottom = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        item { EvaluationTaskSummaryCard(task = task, readOnly = readOnly) }
                        if (readOnly && answered == 0) {
                            item { InfoNote("该评教任务已完成，学校未返回可查看的历史选项。") }
                        }
                        if (!readOnly) {
                            item {
                                SecondaryActionButton(
                                    text = "一键预填全部为「好」",
                                    onClick = viewModel::fillXqeEvaluationAllGood,
                                    enabled = !evaluation.submitting,
                                    leadingIcon = Icons.Rounded.AutoAwesome,
                                )
                            }
                            item {
                                InfoNote("快捷预填只会填写本机当前问卷，不会自动提交。你可以逐题修改，只有手动点击“提交评价”并在确认框中确认后才会发送给学校。")
                            }
                        }
                        if (!evaluation.submitError.isNullOrBlank()) {
                            item { InfoNote(evaluation.submitError) }
                        }
                        form.sections.forEachIndexed { sectionIndex, section ->
                            item(key = "eval-section-${section.id}") {
                                EvaluationSectionHeader(
                                    index = sectionIndex + 1,
                                    title = section.title,
                                    count = section.questions.size,
                                )
                            }
                            items(section.questions, key = { it.id }) { question ->
                                EvaluationQuestionCard(
                                    question = question,
                                    number = questions.indexOf(question) + 1,
                                    selectedCode = evaluation.answers[question.id],
                                    readOnly = readOnly,
                                    enabled = !evaluation.submitting,
                                    onSelect = { code ->
                                        viewModel.selectXqeEvaluationAnswer(question.id, code)
                                    },
                                )
                            }
                        }
                    }
                    if (!readOnly) {
                        EvaluationSubmitBar(
                            answered = answered,
                            total = total,
                            missingRequired = missingRequired,
                            allSupported = form.allSupported,
                            submitting = evaluation.submitting,
                            onSubmit = { showSubmitConfirm = true },
                        )
                    }
                }
            }
        }
    }

    if (showSubmitConfirm) {
        AlertDialog(
            onDismissRequest = { showSubmitConfirm = false },
            title = { Text("确认提交评教") },
            text = {
                Column {
                    Text("课程：${task.courseName}")
                    Text("教师：${task.teacherName}")
                    Text("已选择：$answered / $total 题")
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(form?.submitWarning ?: "提交后将不可修改，确认提交吗？")
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSubmitConfirm = false
                        viewModel.submitXqeEvaluation()
                    },
                ) {
                    Text("确认提交")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSubmitConfirm = false }) { Text("再检查一下") }
            },
        )
    }

    if (showExitConfirm) {
        AlertDialog(
            onDismissRequest = { showExitConfirm = false },
            title = { Text("退出填写") },
            text = { Text("当前评教答案尚未提交，退出后本次已选答案将不会保存。确定退出吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showExitConfirm = false
                        viewModel.closeXqeEvaluation()
                    },
                ) {
                    Text("退出填写")
                }
            },
            dismissButton = {
                TextButton(onClick = { showExitConfirm = false }) { Text("继续填写") }
            },
        )
    }

    if (evaluation.submitSuccess) {
        AlertDialog(
            onDismissRequest = { viewModel.closeXqeEvaluation() },
            title = { Text("评价提交成功") },
            text = { Text("已成功提交对 ${task.teacherName} 的评教，本页答案已提交且不可修改。") },
            confirmButton = {
                TextButton(onClick = viewModel::closeXqeEvaluation) { Text("返回列表") }
            },
        )
    }
}

@Composable
private fun EvaluationTaskSummaryCard(
    task: XqeEvaluationTask,
    readOnly: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    CampusCard(contentPadding = PaddingValues(16.dp)) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.courseName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "任课教师：${task.teacherName}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
                StatusBadge(
                    text = if (readOnly) "已评" else "待评",
                    containerColor = if (readOnly) colors.tertiaryContainer else colors.secondaryContainer,
                    contentColor = if (readOnly) colors.onTertiaryContainer else colors.onSecondaryContainer,
                    showDot = true,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = listOfNotNull(
                    task.courseCode.takeIf { it.isNotBlank() }?.let { "课程 $it" },
                    task.credits.takeIf { it.isNotBlank() }?.let { "$it 学分" },
                    task.typeName.takeIf { it.isNotBlank() },
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EvaluationSectionHeader(
    index: Int,
    title: String,
    count: Int,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(22.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(colors.primary),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "第 $index 部分",
                style = MaterialTheme.typography.labelSmall,
                color = colors.primary,
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Text(
            text = "$count 题",
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun EvaluationQuestionCard(
    question: XqeEvaluationQuestion,
    number: Int,
    selectedCode: String?,
    readOnly: Boolean,
    enabled: Boolean,
    onSelect: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    CampusCard(contentPadding = PaddingValues(14.dp)) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "第 $number 题",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.primary,
                    fontWeight = FontWeight.SemiBold,
                )
                if (question.required) {
                    Text(
                        text = " · 必答",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.error,
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                if (selectedCode != null) {
                    StatusBadge(
                        text = if (readOnly) "已保存" else "已选",
                        containerColor = colors.tertiaryContainer,
                        contentColor = colors.onTertiaryContainer,
                    )
                }
            }
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = question.text,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurface,
            )
            Spacer(modifier = Modifier.height(10.dp))
            if (!question.supportedSingleChoice) {
                InfoNote("当前版本仅支持单选题，此题为「${question.typeLabel.ifBlank { "未知类型" }}」，请使用官方 App 完成。")
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    question.options.forEach { option ->
                        val selected = option.code == selectedCode
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = enabled && !readOnly) { onSelect(option.code) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) colors.primary else colors.surfaceVariant.copy(alpha = 0.6f),
                            border = BorderStroke(
                                1.dp,
                                if (selected) colors.primary else colors.outlineVariant,
                            ),
                        ) {
                            Text(
                                text = option.label,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) colors.onPrimary else colors.onSurface,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EvaluationSubmitBar(
    answered: Int,
    total: Int,
    missingRequired: Int,
    allSupported: Boolean,
    submitting: Boolean,
    onSubmit: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        tonalElevation = 3.dp,
        shadowElevation = 10.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PagePadding, vertical = 10.dp),
        ) {
            EvaluationProgressBar(
                fraction = if (total > 0) answered.toFloat() / total.toFloat() else 0f,
                color = colors.primary,
                trackColor = colors.outlineVariant.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "已完成 $answered / $total",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = when {
                            !allSupported -> "含有暂不支持的题型"
                            missingRequired > 0 -> "还有 $missingRequired 道必答题未完成"
                            else -> "已填完，请核对后手动提交"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (!allSupported || missingRequired > 0) colors.error else colors.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                PrimaryActionButton(
                    text = when {
                        submitting -> "提交中…"
                        missingRequired > 0 -> "还差 $missingRequired 题"
                        else -> "提交评价"
                    },
                    enabled = !submitting && total > 0 && missingRequired == 0 && allSupported,
                    modifier = Modifier.width(146.dp),
                    onClick = onSubmit,
                )
            }
        }
    }
}
