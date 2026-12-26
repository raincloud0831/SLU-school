package com.slu.campus.ui.theme

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.slu.campus.data.Accent
import com.slu.campus.data.ThemePalette

val BrandBlue = Color(0xFF1F54D8)
val BrandBlueLight = Color(0xFF3E76FF)
val BrandIndigo = Color(0xFF4754C8)
val WarmOrange = Color(0xFFD9661F)

@Composable
fun isDarkSurface(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

@Composable
fun heroBlueGradient(): List<Color> {
    val palette = LocalAppearanceConfig.current.palette
    val dark = isDarkSurface()
    if (palette == ThemePalette.COBALT ||
        (palette == ThemePalette.DYNAMIC && Build.VERSION.SDK_INT < Build.VERSION_CODES.S)
    ) {
        return if (dark) {
            listOf(Color(0xFF193C9E), Color(0xFF2352C4), Color(0xFF333D96))
        } else {
            listOf(Color(0xFF1E50D2), Color(0xFF356FF7), Color(0xFF4B56CC))
        }
    }
    if (palette == ThemePalette.DYNAMIC) {
        val p = MaterialTheme.colorScheme.primary
        return if (dark) {
            listOf(lerp(p, Color.Black, 0.66f), lerp(p, Color.Black, 0.52f), lerp(p, Color(0xFF3B2E86), 0.55f))
        } else {
            listOf(lerp(p, Color.Black, 0.26f), lerp(p, Color.Black, 0.10f), lerp(p, Color(0xFF4B56CC), 0.35f))
        }
    }
    return if (dark) {
        when (palette) {
            ThemePalette.EMERALD -> listOf(Color(0xFF0A4B40), Color(0xFF0E5A50), Color(0xFF173D6E))
            ThemePalette.CORAL -> listOf(Color(0xFF6E3213), Color(0xFF83401A), Color(0xFF5C3147))
            ThemePalette.IRIS -> listOf(Color(0xFF2F1E78), Color(0xFF3B288C), Color(0xFF33245E))
            ThemePalette.ROSE -> listOf(Color(0xFF641A31), Color(0xFF7A243D), Color(0xFF4B2548))
            ThemePalette.SLATE -> listOf(Color(0xFF1F2A3A), Color(0xFF2B3749), Color(0xFF1B2532))
            else -> listOf(Color(0xFF193C9E), Color(0xFF2352C4), Color(0xFF333D96))
        }
    } else {
        when (palette) {
            ThemePalette.EMERALD -> listOf(Color(0xFF0A6B58), Color(0xFF0F7B68), Color(0xFF1A5686))
            ThemePalette.CORAL -> listOf(Color(0xFFB04A12), Color(0xFFC25E1F), Color(0xFFA6473F))
            ThemePalette.IRIS -> listOf(Color(0xFF5237C3), Color(0xFF6450D6), Color(0xFF4A3F9F))
            ThemePalette.ROSE -> listOf(Color(0xFFAA2C4D), Color(0xFFC0405E), Color(0xFF8A3867))
            ThemePalette.SLATE -> listOf(Color(0xFF303F52), Color(0xFF435267), Color(0xFF2C3949))
            else -> listOf(Color(0xFF1E50D2), Color(0xFF356FF7), Color(0xFF4B56CC))
        }
    }
}

@Composable
fun heroTealBlueGradient(): List<Color> = if (isDarkSurface()) {
    listOf(Color(0xFF0A6156), Color(0xFF164A9E), Color(0xFF2E3B8A))
} else {
    listOf(Color(0xFF0C7B6E), Color(0xFF1A61CE), Color(0xFF3E4EB8))
}

@Composable
fun heroDrinkingGradient(): List<Color> = if (isDarkSurface()) {
    listOf(Color(0xFF0A5F72), Color(0xFF174EA2), Color(0xFF323E8E))
} else {
    listOf(Color(0xFF0B8098), Color(0xFF1C65D4), Color(0xFF4352C0))
}

@Composable
fun heroWasherGradient(): List<Color> = if (isDarkSurface()) {
    listOf(Color(0xFF432FA0), Color(0xFF2F3E9B), Color(0xFF1B459E))
} else {
    listOf(Color(0xFF5A3DD4), Color(0xFF4150BF), Color(0xFF245BD6))
}

@Composable
fun heroHairdryerGradient(): List<Color> = if (isDarkSurface()) {
    listOf(Color(0xFF9C4618), Color(0xFFB5561F), Color(0xFF7D3A58))
} else {
    listOf(Color(0xFFD9641E), Color(0xFFE67A2E), Color(0xFFC94B4B))
}

@Composable
fun heroProfileGradient(): List<Color> {
    val palette = LocalAppearanceConfig.current.palette
    val dark = isDarkSurface()
    if (palette == ThemePalette.COBALT ||
        (palette == ThemePalette.DYNAMIC && Build.VERSION.SDK_INT < Build.VERSION_CODES.S)
    ) {
        return if (dark) {
            listOf(Color(0xFF193B97), Color(0xFF2D3C8F), Color(0xFF4A3D9E))
        } else {
            listOf(Color(0xFF2051D1), Color(0xFF4252C2), Color(0xFF6655D4))
        }
    }
    if (palette == ThemePalette.DYNAMIC) {
        val p = MaterialTheme.colorScheme.primary
        return if (dark) {
            listOf(lerp(p, Color.Black, 0.68f), lerp(p, Color(0xFF3A2F86), 0.55f), lerp(p, Color(0xFF4A3D9E), 0.55f))
        } else {
            listOf(lerp(p, Color.Black, 0.25f), lerp(p, Color(0xFF4252C2), 0.4f), lerp(p, Color(0xFF6655D4), 0.35f))
        }
    }
    return if (dark) {
        when (palette) {
            ThemePalette.EMERALD -> listOf(Color(0xFF0A4B40), Color(0xFF0E5068), Color(0xFF2D3C8F))
            ThemePalette.CORAL -> listOf(Color(0xFF6E3213), Color(0xFF7D3E1C), Color(0xFF4D3040))
            ThemePalette.IRIS -> listOf(Color(0xFF2F1E78), Color(0xFF3B2C8C), Color(0xFF4A3D9E))
            ThemePalette.ROSE -> listOf(Color(0xFF641A31), Color(0xFF75243F), Color(0xFF443068))
            ThemePalette.SLATE -> listOf(Color(0xFF1F2A3A), Color(0xFF2D3A4E), Color(0xFF3A3958))
            else -> listOf(Color(0xFF193B97), Color(0xFF2D3C8F), Color(0xFF4A3D9E))
        }
    } else {
        when (palette) {
            ThemePalette.EMERALD -> listOf(Color(0xFF0B6F5B), Color(0xFF0E6C7B), Color(0xFF3E4EB8))
            ThemePalette.CORAL -> listOf(Color(0xFFB54A10), Color(0xFFC76027), Color(0xFF8F3F55))
            ThemePalette.IRIS -> listOf(Color(0xFF5439C7), Color(0xFF6050CF), Color(0xFF6955D4))
            ThemePalette.ROSE -> listOf(Color(0xFFAF2D50), Color(0xFFBB4160), Color(0xFF7A4AA0))
            ThemePalette.SLATE -> listOf(Color(0xFF334155), Color(0xFF46566E), Color(0xFF5A5B76))
            else -> listOf(Color(0xFF2051D1), Color(0xFF4252C2), Color(0xFF6655D4))
        }
    }
}

data class AccentColors(
    val content: Color,
    val container: Color,
)

@Composable
fun accentColors(accent: Accent): AccentColors {
    val isDark = isDarkSurface()
    val content = when (accent) {
        Accent.BLUE -> if (isDark) Color(0xFFAFC6FF) else Color(0xFF1F54D8)
        Accent.ORANGE -> if (isDark) Color(0xFFFFB783) else Color(0xFFD45F16)
        Accent.TEAL -> if (isDark) Color(0xFF6FD8BE) else Color(0xFF0B836A)
        Accent.PURPLE -> if (isDark) Color(0xFFC7B5FF) else Color(0xFF653FC7)
        Accent.RED -> if (isDark) Color(0xFFFFA8B0) else Color(0xFFC43B4B)
        Accent.GREEN -> if (isDark) Color(0xFF8FD9A0) else Color(0xFF207A43)
        Accent.INDIGO -> if (isDark) Color(0xFFB5C1FF) else Color(0xFF3A4DB5)
        Accent.CYAN -> if (isDark) Color(0xFF7DD8EA) else Color(0xFF0B7B96)
    }
    return AccentColors(
        content = content,
        container = content.copy(alpha = if (isDark) 0.22f else 0.12f),
    )
}

/** High-contrast amber/orange reserved for "someone else is using this device" warnings. */
@Composable
fun occupiedBadgeColors(): AccentColors {
    return if (isDarkSurface()) {
        AccentColors(
            content = Color(0xFF321600),
            container = Color(0xFFFFB020),
        )
    } else {
        AccentColors(
            content = Color(0xFF3A1500),
            container = Color(0xFFFF9500),
        )
    }
}

/** Strong warning text color paired with [occupiedBadgeColors]. */
@Composable
fun occupiedStatusColor(): Color = if (isDarkSurface()) Color(0xFFFFB74D) else Color(0xFFD84315)
