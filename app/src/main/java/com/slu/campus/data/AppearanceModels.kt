package com.slu.campus.data

import org.json.JSONObject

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
    LIQUID_GLASS("液态玻璃", "高透折射质感 + 顶部镜面高光描边 + 背景柔焦"),
}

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

data class AppearanceConfig(
    val palette: ThemePalette = ThemePalette.COBALT,
    val glassStyle: GlassStyle = GlassStyle.SOLID,

    // Global background configuration
    val globalBgImagePath: String? = null,
    val globalScrimAlpha: Float = 0.28f,
    val globalBgBlurDp: Float = 0f,

    // Glass / card surface parameters
    val cardOpacity: Float = 1.0f,
    val glassSpecularStrength: Float = 0.7f,
    val cardCornerRadiusDp: Int = 22,
    val bottomBarGlassEnabled: Boolean = true,

    // Timetable-specific appearance
    val timetable: TimetableAppearance = TimetableAppearance(),
) {
    fun normalized(): AppearanceConfig = copy(
        globalBgImagePath = globalBgImagePath?.trim()?.takeIf { it.isNotEmpty() },
        globalScrimAlpha = globalScrimAlpha.coerceIn(0f, 0.85f),
        globalBgBlurDp = globalBgBlurDp.coerceIn(0f, 24f),
        cardOpacity = cardOpacity.coerceIn(0.35f, 1f),
        glassSpecularStrength = glassSpecularStrength.coerceIn(0f, 1f),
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

        /** Missing or malformed data always falls back to the historical default appearance. */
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
                timetable = timetable,
            ).normalized()
        }
    }
}

private fun JSONObject.putNullable(key: String, value: Any?): JSONObject =
    put(key, value ?: JSONObject.NULL)
