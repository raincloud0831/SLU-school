package com.slu.campus.data

import org.json.JSONObject
import java.time.LocalDate

enum class ThemePalette(val label: String, val seedColorHex: Long) {
    COBALT("校园钴蓝", 0xFF1F54D8),
    DYNAMIC("壁纸取色", 0xFF1F54D8),
    EMERALD("松石青绿", 0xFF0B836A),
    CORAL("霞光暖橙", 0xFFD9641E),
    IRIS("暮光靛紫", 0xFF5A3DD4),
    ROSE("樱绯玫红", 0xFFC43B5C),
    SLATE("极简石墨", 0xFF334155),
}

enum class GlassStyle(val label: String, val description: String) {
    SOLID("纯净实体", "经典不透明卡片与轻微阴影，最省电清晰"),
    FROSTED("柔雾磨砂", "柔和半透明表面，隐约透出底层背景色"),
    LIQUID_GLASS("液态玻璃", "边缘折射背景，光泽随光源和触摸位置变化"),
}

enum class GlassMode(val label: String) {
    AUTO("自动"),
    DETAIL("精细"),
    LITE("轻量"),
}

data class GlassOptics(
    val mode: GlassMode = GlassMode.AUTO,
    val refraction: Float = 0.58f,
    val edgeWidthDp: Float = 14f,
    val glare: Float = 0.42f,
    val lightAngle: Float = 225f,
    val dispersion: Float = 0.18f,
    val touchLight: Boolean = true,
) {
    fun normalized(): GlassOptics = copy(
        refraction = refraction.limited(0f, 1f, 0.58f),
        edgeWidthDp = edgeWidthDp.limited(4f, 32f, 14f),
        glare = glare.limited(0f, 1f, 0.42f),
        lightAngle = lightAngle.limited(0f, 360f, 225f),
        dispersion = dispersion.limited(0f, 1f, 0.18f),
    )

    fun toJson(): JSONObject = JSONObject()
        .put("mode", mode.name)
        .put("refraction", refraction.toDouble())
        .put("edgeWidthDp", edgeWidthDp.toDouble())
        .put("glare", glare.toDouble())
        .put("lightAngle", lightAngle.toDouble())
        .put("dispersion", dispersion.toDouble())
        .put("touchLight", touchLight)

    companion object {
        fun fromJson(json: JSONObject?): GlassOptics {
            val d = GlassOptics()
            if (json == null) return d
            fun number(key: String, fallback: Float) = json.optDouble(key, fallback.toDouble()).toFloat()
            return GlassOptics(
                mode = GlassMode.entries.firstOrNull { it.name == json.optString("mode") } ?: d.mode,
                refraction = number("refraction", d.refraction),
                edgeWidthDp = number("edgeWidthDp", d.edgeWidthDp),
                glare = number("glare", d.glare),
                lightAngle = number("lightAngle", d.lightAngle),
                dispersion = number("dispersion", d.dispersion),
                touchLight = json.optBoolean("touchLight", d.touchLight),
            ).normalized()
        }
    }
}

private fun Float.limited(min: Float, max: Float, fallback: Float) = if (isFinite()) coerceIn(min, max) else fallback

enum class TimetableViewMode(val label: String) {
    WEEK_GRID("周网格"),
    DAY_AGENDA("日列表"),
}

data class TimetableAppearance(
    val viewMode: TimetableViewMode = TimetableViewMode.WEEK_GRID,
    val customBgImagePath: String? = null,
    val inheritGlobalBg: Boolean = true,
    val bgScrimAlpha: Float = 0.25f,
    val bgBlurDp: Float = 0f,
    val courseCardAlpha: Float = 0.92f,
    val courseCornerRadiusDp: Int = 10,
    val gridCellHeightDp: Int = 56,
    val showGridLines: Boolean = true,
    val showTeacherOnBlock: Boolean = false,
    val showWeekend: Boolean = true,
    val useGlassCourseBlock: Boolean = false,
) {
    fun normalized(): TimetableAppearance = copy(
        customBgImagePath = customBgImagePath?.trim()?.takeIf { it.isNotEmpty() },
        bgScrimAlpha = bgScrimAlpha.coerceIn(0f, 0.85f),
        bgBlurDp = bgBlurDp.coerceIn(0f, 24f),
        courseCardAlpha = courseCardAlpha.coerceIn(0.45f, 1f),
        courseCornerRadiusDp = courseCornerRadiusDp.coerceIn(6, 16),
        gridCellHeightDp = gridCellHeightDp.coerceIn(46, 72),
    )
}

data class Vacation(val start: LocalDate, val end: LocalDate) {
    init { require(!end.isBefore(start)) }

    operator fun contains(date: LocalDate) = date in start..end
    fun overlaps(other: Vacation) = start <= other.end && end >= other.start
    fun toJson() = JSONObject().put("start", start.toString()).put("end", end.toString())

    companion object {
        fun fromJson(obj: JSONObject?): Vacation? = if (obj == null) null else runCatching {
            Vacation(LocalDate.parse(obj.getString("start")), LocalDate.parse(obj.getString("end")))
        }.getOrNull()
    }
}

data class AppearanceConfig(
    val palette: ThemePalette = ThemePalette.COBALT,
    val glassStyle: GlassStyle = GlassStyle.LIQUID_GLASS,

    // Global background configuration
    val globalBgImagePath: String? = null,
    val globalScrimAlpha: Float = 0.28f,
    val globalBgBlurDp: Float = 0f,

    // Glass / card surface parameters
    val cardOpacity: Float = 1.0f,
    val glassSpecularStrength: Float = 0.7f,
    val cardCornerRadiusDp: Int = 22,
    val bottomBarGlassEnabled: Boolean = true,
    val glass: GlassOptics = GlassOptics(),

    // Timetable-specific appearance
    val timetable: TimetableAppearance = TimetableAppearance(),
    val winterBreak: Vacation? = null,
    val summerBreak: Vacation? = null,
) {
    fun normalized(): AppearanceConfig = copy(
        globalBgImagePath = globalBgImagePath?.trim()?.takeIf { it.isNotEmpty() },
        globalScrimAlpha = globalScrimAlpha.limited(0f, 0.85f, 0.28f),
        globalBgBlurDp = globalBgBlurDp.limited(0f, 24f, 0f),
        cardOpacity = cardOpacity.limited(0.35f, 1f, 1f),
        glassSpecularStrength = glassSpecularStrength.limited(0f, 1f, 0.7f),
        glass = glass.normalized(),
        cardCornerRadiusDp = cardCornerRadiusDp.coerceIn(14, 28),
        timetable = timetable.normalized(),
    )

    fun toJson(): JSONObject = JSONObject()
        .put("palette", palette.name)
        .put("glassStyle", glassStyle.name)
        .putNullable("globalBgImagePath", globalBgImagePath)
        .put("globalScrimAlpha", globalScrimAlpha.toDouble())
        .put("globalBgBlurDp", globalBgBlurDp.toDouble())
        .put("cardOpacity", cardOpacity.toDouble())
        .put("glassSpecularStrength", glassSpecularStrength.toDouble())
        .put("cardCornerRadiusDp", cardCornerRadiusDp)
        .put("bottomBarGlassEnabled", bottomBarGlassEnabled)
        .put("winterBreak", winterBreak?.toJson())
        .put("summerBreak", summerBreak?.toJson())
        .put("glass", glass.normalized().toJson())
        .put(
            "timetable",
            JSONObject()
                .put("viewMode", timetable.viewMode.name)
                .putNullable("customBgImagePath", timetable.customBgImagePath)
                .put("inheritGlobalBg", timetable.inheritGlobalBg)
                .put("bgScrimAlpha", timetable.bgScrimAlpha.toDouble())
                .put("bgBlurDp", timetable.bgBlurDp.toDouble())
                .put("courseCardAlpha", timetable.courseCardAlpha.toDouble())
                .put("courseCornerRadiusDp", timetable.courseCornerRadiusDp)
                .put("gridCellHeightDp", timetable.gridCellHeightDp)
                .put("showGridLines", timetable.showGridLines)
                .put("showTeacherOnBlock", timetable.showTeacherOnBlock)
                .put("showWeekend", timetable.showWeekend)
                .put("useGlassCourseBlock", timetable.useGlassCourseBlock),
        )

    fun toJsonString(): String = toJson().toString()

    companion object {
        private fun JSONObject.pathOrNull(key: String): String? =
            if (!has(key) || isNull(key)) null else optString(key).trim().takeIf { it.isNotEmpty() }

        private fun JSONObject.enumOr(key: String, default: ThemePalette): ThemePalette =
            runCatching { ThemePalette.valueOf(optString(key, default.name)) }.getOrDefault(default)

        private fun JSONObject.enumOr(key: String, default: GlassStyle): GlassStyle =
            runCatching { GlassStyle.valueOf(optString(key, default.name)) }.getOrDefault(default)

        private fun JSONObject.enumOr(key: String, default: TimetableViewMode): TimetableViewMode =
            runCatching { TimetableViewMode.valueOf(optString(key, default.name)) }.getOrDefault(default)

        /** Use the current defaults only for absent or invalid settings. Keep explicit legacy choices. */
        fun fromJson(raw: String?): AppearanceConfig {
            if (raw.isNullOrBlank()) return AppearanceConfig()
            val root = runCatching { JSONObject(raw) }.getOrNull() ?: return AppearanceConfig()
            val defaults = AppearanceConfig()
            val timetableObj = root.optJSONObject("timetable")
            val timetableDefaults = TimetableAppearance()
            val timetable = timetableObj?.let { obj ->
                TimetableAppearance(
                    viewMode = obj.enumOr("viewMode", timetableDefaults.viewMode),
                    customBgImagePath = obj.pathOrNull("customBgImagePath"),
                    inheritGlobalBg = obj.optBoolean("inheritGlobalBg", timetableDefaults.inheritGlobalBg),
                    bgScrimAlpha = obj.optDouble("bgScrimAlpha", timetableDefaults.bgScrimAlpha.toDouble()).toFloat(),
                    bgBlurDp = obj.optDouble("bgBlurDp", timetableDefaults.bgBlurDp.toDouble()).toFloat(),
                    courseCardAlpha = obj.optDouble("courseCardAlpha", timetableDefaults.courseCardAlpha.toDouble()).toFloat(),
                    courseCornerRadiusDp = obj.optInt("courseCornerRadiusDp", timetableDefaults.courseCornerRadiusDp),
                    gridCellHeightDp = obj.optInt("gridCellHeightDp", timetableDefaults.gridCellHeightDp),
                    showGridLines = obj.optBoolean("showGridLines", timetableDefaults.showGridLines),
                    showTeacherOnBlock = obj.optBoolean("showTeacherOnBlock", timetableDefaults.showTeacherOnBlock),
                    showWeekend = obj.optBoolean("showWeekend", timetableDefaults.showWeekend),
                    useGlassCourseBlock = obj.optBoolean("useGlassCourseBlock", timetableDefaults.useGlassCourseBlock),
                )
            } ?: timetableDefaults
            return AppearanceConfig(
                palette = root.enumOr("palette", defaults.palette),
                glassStyle = root.enumOr("glassStyle", defaults.glassStyle),
                globalBgImagePath = root.pathOrNull("globalBgImagePath"),
                globalScrimAlpha = root.optDouble("globalScrimAlpha", defaults.globalScrimAlpha.toDouble()).toFloat(),
                globalBgBlurDp = root.optDouble("globalBgBlurDp", defaults.globalBgBlurDp.toDouble()).toFloat(),
                cardOpacity = root.optDouble("cardOpacity", defaults.cardOpacity.toDouble()).toFloat(),
                glassSpecularStrength = root.optDouble("glassSpecularStrength", defaults.glassSpecularStrength.toDouble()).toFloat(),
                cardCornerRadiusDp = root.optInt("cardCornerRadiusDp", defaults.cardCornerRadiusDp),
                bottomBarGlassEnabled = root.optBoolean("bottomBarGlassEnabled", defaults.bottomBarGlassEnabled),
                winterBreak = Vacation.fromJson(root.optJSONObject("winterBreak")),
                summerBreak = Vacation.fromJson(root.optJSONObject("summerBreak")),
                glass = GlassOptics.fromJson(root.optJSONObject("glass")),
                timetable = timetable,
            ).normalized()
        }
    }
}

private fun JSONObject.putNullable(key: String, value: Any?): JSONObject =
    put(key, value ?: JSONObject.NULL)
