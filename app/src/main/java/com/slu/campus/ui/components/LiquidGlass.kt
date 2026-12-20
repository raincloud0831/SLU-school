package com.slu.campus.ui.components

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.slu.campus.data.BackgroundImageStore
import com.slu.campus.data.GlassStyle
import com.slu.campus.data.rememberBackgroundBitmap
import com.slu.campus.ui.theme.LocalAppearanceConfig
import com.slu.campus.ui.theme.isDarkSurface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reusable photo backdrop: base colour + optional private background photo + scrim + soft top
 * gradient. API 31+ blurs directly with RenderEffect; API 26–30 crossfades a cached low-resolution
 * blurred copy so old devices get the same visual language without heavy libraries.
 */
@Composable
fun PhotoBackdropLayer(
    path: String?,
    scrimAlpha: Float,
    blurDp: Float,
    modifier: Modifier = Modifier,
    baseColor: Color = MaterialTheme.colorScheme.background,
    topScrim: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val dark = isDarkSurface()
    val scrim = (if (dark) Color(0xFF060A14) else colors.background).copy(alpha = scrimAlpha.coerceIn(0f, 0.85f))
    Box(modifier = modifier.background(baseColor)) {
        if (path != null) {
            val image = rememberBackgroundBitmap(path)
            if (image != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Image(
                        bitmap = image,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .matchParentSize()
                            .blur(blurDp.coerceIn(0f, 24f).dp, BlurredEdgeTreatment.Rectangle),
                    )
                } else {
                    Image(
                        bitmap = image,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize(),
                    )
                    if (blurDp > 0f) {
                        val blurred = rememberBlurredBitmap(path)
                        if (blurred != null) {
                            Image(
                                bitmap = blurred,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                alpha = (blurDp / 24f).coerceIn(0f, 1f),
                                modifier = Modifier.matchParentSize(),
                            )
                        }
                    }
                }
                Box(modifier = Modifier.matchParentSize().background(scrim))
                if (topScrim) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .height(80.dp)
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        if (dark) Color.Black.copy(alpha = 0.30f)
                                        else colors.background.copy(alpha = 0.34f),
                                        Color.Transparent,
                                    ),
                                ),
                            ),
                    )
                }
            }
        }
    }
}

@Composable
private fun rememberBlurredBitmap(path: String): ImageBitmap? {
    val state by produceState<ImageBitmap?>(initialValue = null, key1 = path) {
        value = withContext(Dispatchers.IO) { BackgroundImageStore.blurredVariant(path) }
    }
    return state
}

/** Root application backdrop placed behind all tabs and detail pages. */
@Composable
fun BoxScope.CampusBackdropSurface() {
    val appearance = LocalAppearanceConfig.current
    val context = LocalContext.current.applicationContext
    val usable = if (BackgroundImageStore.isUsablePath(context, appearance.globalBgImagePath)) {
        appearance.globalBgImagePath
    } else {
        null
    }
    PhotoBackdropLayer(
        path = usable,
        scrimAlpha = appearance.globalScrimAlpha,
        blurDp = appearance.globalBgBlurDp,
        modifier = Modifier.matchParentSize(),
        baseColor = MaterialTheme.colorScheme.background,
    )
}

/**
 * Applies the user's selected material to any rounded surface. SOLID keeps the existing opaque
 * surface untouched; FROSTED and LIQUID_GLASS draw translucent backgrounds, specular rims and a
 * gentle top sheen directly with Compose primitives.
 */
@Composable
fun Modifier.liquidGlassSurface(
    shape: Shape = RoundedCornerShape(22.dp),
    solidColor: Color = MaterialTheme.colorScheme.surface,
    solidBorderColor: Color = MaterialTheme.colorScheme.outlineVariant,
): Modifier {
    val appearance = LocalAppearanceConfig.current
    val colors = MaterialTheme.colorScheme
    val dark = isDarkSurface()
    val style = appearance.glassStyle
    if (style == GlassStyle.SOLID) return this
    val opacity = appearance.cardOpacity.coerceIn(0.35f, 1f)
    val glassModifier = when (style) {
        GlassStyle.FROSTED -> {
            val fill = solidColor.copy(alpha = opacity.coerceIn(0.45f, 0.94f))
            val border = colors.outlineVariant.copy(alpha = if (dark) 0.68f else 0.62f)
            Modifier.background(fill, shape).border(1.dp, border, shape)
        }
        GlassStyle.LIQUID_GLASS -> {
            val spec = appearance.glassSpecularStrength.coerceIn(0f, 1f)
            val baseBrush = if (dark) {
                Brush.linearGradient(
                    listOf(
                        Color(0xFF1A2438).copy(alpha = 0.62f * opacity),
                        colors.primary.copy(alpha = 0.20f * opacity),
                    ),
                )
            } else {
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.62f * opacity),
                        colors.primaryContainer.copy(alpha = 0.38f * opacity),
                    ),
                )
            }
            val rim = Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = (if (dark) 0.38f else 0.72f) * spec),
                    Color.White.copy(alpha = 0.16f * spec),
                    colors.primary.copy(alpha = 0.35f * spec),
                ),
            )
            val sheenPx = with(LocalDensity.current) { 18.dp.toPx() }
            val sheen = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (dark) 0.13f * spec else 0.26f * spec),
                    Color.Transparent,
                ),
                startY = 0f,
                endY = sheenPx,
            )
            Modifier
                .background(baseBrush, shape)
                .background(sheen, shape)
                .border(BorderStroke(1.25.dp, rim), shape)
        }
        GlassStyle.SOLID -> Modifier
    }
    // Deliberately no Surface/graphicsLayer shadow here: Material3's transparent Surface +
    // shadowElevation produced rectangular light patches inside translucent cards on device.
    // The specular rim and sheen provide the visible edge; CampusCard keeps its historical
    // shadow only for the opaque SOLID style.
    return glassModifier
}
