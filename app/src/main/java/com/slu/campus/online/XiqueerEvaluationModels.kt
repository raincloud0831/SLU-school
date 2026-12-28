package com.slu.campus.online

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.util.Locale

data class XqeEvaluationOption(
    val code: String,
    val label: String,
)

data class XqeEvaluationQuestion(
    val id: String,
    val text: String,
    val typeLabel: String,
    val required: Boolean,
    val options: List<XqeEvaluationOption>,
    val savedValue: String = "",
) {
    val supportedSingleChoice: Boolean
        get() = typeLabel.contains("单选") && options.isNotEmpty()
}

data class XqeEvaluationSection(
    val id: String,
    val title: String,
    val questions: List<XqeEvaluationQuestion>,
)

data class XqeEvaluationTask(
    val key: String,
    val courseCode: String,
    val courseName: String,
    val teacherName: String,
    val credits: String,
    val typeName: String,
    val actionLabel: String,
    val completed: Boolean,
    /** Raw hidekey values as returned by the gateway (including %uXXXX escapes). */
    val hideKey: Map<String, String>,
)

data class XqeEvaluationTaskList(
    val termTitle: String = "",
    val timeRange: String = "",
    val tasks: List<XqeEvaluationTask> = emptyList(),
)

data class XqeEvaluationForm(
    val sections: List<XqeEvaluationSection>,
    val submitWarning: String = "提交后将不可修改，确认提交吗？",
    val submitHideKey: Map<String, String> = emptyMap(),
) {
    val questions: List<XqeEvaluationQuestion>
        get() = sections.flatMap { it.questions }

    val allSupported: Boolean
        get() = questions.isNotEmpty() && questions.all { it.supportedSingleChoice }
}

data class XqeEvaluationSubmitResult(
    val success: Boolean,
    val message: String = "",
)

private val JS_UNICODE_REGEX = Regex("""%u([0-9a-fA-F]{4})""")
private val COURSE_CODE_REGEX = Regex("""^\[([^\]]+)]\s*(.*)$""")
private val TRAILING_CREDIT_REGEX = Regex("""[（(]\s*[0-9.]+\s*[)）]$""")

internal fun decodeXqeEvaluationText(raw: String): String {
    val unicode = JS_UNICODE_REGEX.replace(raw) { match ->
        match.groupValues[1].toInt(16).toChar().toString()
    }
    return runCatching { URLDecoder.decode(unicode, "UTF-8") }.getOrDefault(unicode)
}

private fun JSONObject.gridValues(): List<String> =
    optJSONArray("field_grid")?.objects()?.map { decodeXqeEvaluationText(it.string("value")) }.orEmpty()

private fun JSONObject.hideKeyMap(): Map<String, String> {
    val obj = optJSONObject("hidekey") ?: return emptyMap()
    return buildMap {
        obj.keys().forEach { key -> put(key, obj.optString(key)) }
    }
}

private fun generateSequence(section: JSONArray): List<XqeEvaluationSection> {
    val sections = mutableListOf<XqeEvaluationSection>()
    var currentTitle = "评教内容"
    var currentId = "default"
    var currentQuestions = mutableListOf<XqeEvaluationQuestion>()

    fun flush() {
        if (currentQuestions.isNotEmpty()) {
            sections += XqeEvaluationSection(currentId, currentTitle, currentQuestions)
            currentQuestions = mutableListOf()
        }
    }

    section.objects().forEach { row ->
        when (row.optString("field_ctr")) {
            "41" -> {
                flush()
                currentId = row.optString("field_ywid").ifBlank { "section-${sections.size}" }
                currentTitle = decodeXqeEvaluationText(
                    row.optString("field_lable").ifBlank { "评教内容" },
                )
            }
            "25" -> {
                val id = row.optString("field_ywid").trim()
                if (id.isNotBlank()) {
                    val options = row.optJSONArray("field_options")?.objects()?.mapNotNull { option ->
                        val code = option.optString("dm").trim()
                        if (code.isBlank()) null else XqeEvaluationOption(
                            code = code,
                            label = decodeXqeEvaluationText(option.optString("mc")),
                        )
                    }.orEmpty()
                    currentQuestions += XqeEvaluationQuestion(
                        id = id,
                        text = decodeXqeEvaluationText(row.optString("field_lable")),
                        typeLabel = decodeXqeEvaluationText(row.optString("field_gl")),
                        required = row.optString("field_need") == "1",
                        options = options,
                        savedValue = row.optString("field_value").trim().takeIf { it.isNotBlank() }.orEmpty(),
                    )
                }
            }
        }
    }
    flush()
    return sections
}

fun parseXqeEvaluationTasks(json: JSONObject): XqeEvaluationTaskList {
    val dataset = json.optJSONArray("dataset") ?: return XqeEvaluationTaskList()
    var termTitle = ""
    var timeRange = ""
    val tasks = mutableListOf<XqeEvaluationTask>()
    dataset.objects().forEachIndexed { index, row ->
        when (row.optString("field_ywid")) {
            "Xnxq" -> termTitle = row.gridValues().firstOrNull().orEmpty()
            "Time" -> timeRange = row.gridValues().firstOrNull().orEmpty()
            "Kcmc" -> {
                val next = dataset.optJSONObject(index + 1) ?: return@forEachIndexed
                if (next.optString("field_ywid") != "Cz") return@forEachIndexed
                val courseGrid = row.gridValues()
                val statusGrid = next.gridValues()
                val hide = next.hideKeyMap()
                val rawCourse = courseGrid.firstOrNull().orEmpty()
                val match = COURSE_CODE_REGEX.find(rawCourse)
                val courseCode = match?.groupValues?.getOrNull(1).orEmpty()
                val courseName = (match?.groupValues?.getOrNull(2) ?: rawCourse)
                    .replace(TRAILING_CREDIT_REGEX, "")
                    .trim()
                val teacher = decodeXqeEvaluationText(hide["jsmc"].orEmpty())
                    .ifBlank { courseGrid.getOrNull(1).orEmpty() }
                val typeName = decodeXqeEvaluationText(hide["pjlxmc"].orEmpty())
                    .ifBlank { statusGrid.getOrNull(0).orEmpty() }
                val actionLabel = statusGrid.getOrNull(1).orEmpty().ifBlank { "评价" }
                val completed = actionLabel.contains("查看") || actionLabel.contains("已评")
                val key = listOf(
                    hide["xnxqdm"].orEmpty(),
                    hide["kcdm"].orEmpty().ifBlank { courseCode },
                    hide["jsdm"].orEmpty(),
                    hide["pjlcdm"].orEmpty(),
                    hide["pjlxdm"].orEmpty(),
                    hide["pjztdm"].orEmpty(),
                ).joinToString("|")
                if (courseName.isNotBlank() && key.isNotBlank()) {
                    tasks += XqeEvaluationTask(
                        key = key,
                        courseCode = courseCode,
                        courseName = courseName,
                        teacherName = teacher,
                        credits = hide["xf"].orEmpty(),
                        typeName = typeName,
                        actionLabel = actionLabel,
                        completed = completed,
                        hideKey = hide,
                    )
                }
            }
        }
    }
    return XqeEvaluationTaskList(
        termTitle = termTitle,
        timeRange = timeRange,
        tasks = tasks.distinctBy { it.key },
    )
}

fun parseXqeEvaluationForm(json: JSONObject): XqeEvaluationForm {
    val dataset = json.optJSONArray("dataset") ?: JSONArray()
    var warning = "提交后将不可修改，确认提交吗？"
    var submitHide = emptyMap<String, String>()
    dataset.objects().forEach { row ->
        if (row.optString("field_ctr") == "xqerbtngrid") {
            row.optJSONArray("field_grid")?.objects()?.forEach { grid ->
                val route = grid.optString("route")
                if (route.contains("@@")) {
                    warning = route.substringAfter("@@").ifBlank { warning }
                }
            }
            row.hideKeyMap().takeIf { it.isNotEmpty() }?.let { submitHide = it }
        }
    }
    return XqeEvaluationForm(
        sections = generateSequence(dataset),
        submitWarning = warning,
        submitHideKey = submitHide,
    )
}

fun parseXqeEvaluationSubmitResult(json: JSONObject): XqeEvaluationSubmitResult {
    val flag = json.optString("flag")
    val success = flag == "1" || json.optBoolean("success", false)
    val message = json.stringOrNull("msg") ?: json.stringOrNull("errorMessage").orEmpty()
    return XqeEvaluationSubmitResult(success = success, message = message)
}

internal fun encodeXqeEvaluationHideKey(hide: Map<String, String>): String {
    // Keep the captured gateway order stable; Chinese values stay in the original %uXXXX form.
    val orderedKeys = listOf(
        "pjztdm", "xnxqdm", "pjfs", "kcdm", "jsdm", "skbjdm", "pjztmc",
        "pjlxdm", "pjlxmc", "pjlcdm", "xf", "jsmc",
    )
    val json = JSONObject()
    orderedKeys.forEach { key -> if (hide.containsKey(key)) json.put(key, hide.getValue(key)) }
    hide.keys.filterNot { it in orderedKeys }.forEach { key -> json.put(key, hide.getValue(key)) }
    return JSONObject().put("hidekey", json).toString()
}

internal fun encodeXqeEvaluationDataset(answers: Map<String, String>): String =
    JSONObject()
        .put("dataset", JSONObject().apply { answers.forEach { (key, value) -> put(key, value) } })
        .toString()

internal fun encodeXqeEvaluationForm(answers: Map<String, String>): String {
    val body = JSONObject().put("dataset", JSONObject().apply {
        answers.forEach { (key, value) -> put(key, value) }
    })
    return java.net.URLEncoder.encode(body.toString(), "UTF-8")
        .replace("+", "%20")
}
