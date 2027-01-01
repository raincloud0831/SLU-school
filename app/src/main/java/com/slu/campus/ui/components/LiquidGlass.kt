package com.slu.campus.ui.components

import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.ui.unit.dp
import com.slu.campus.data.BackgroundImageStore
import com.slu.campus.data.GlassStyle
import com.slu.campus.data.rememberBackgroundBitmap
import com.slu.campus.ui.theme.LocalAppearanceConfig
import com.slu.campus.ui.theme.isDarkSurface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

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


private val NoTouch = Offset(-1f, -1f)

/** Draw only behind the content. Glyphs, icons, buttons and their touch bounds remain untouched. */
@Composable
fun Modifier.liquidGlassSurface(
    shape: Shape = RoundedCornerShape(22.dp),
    solidColor: Color = MaterialTheme.colorScheme.surface,
    solidBorderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    control: Boolean = true,
    tintOpacity: Float? = null,
    panel: Boolean = false,
): Modifier {
    val appearance = LocalAppearanceConfig.current
    val opacity = appearance.cardOpacity
    when (appearance.glassStyle) {
        GlassStyle.SOLID -> return this
        GlassStyle.FROSTED -> return background(solidColor.copy(alpha = opacity.coerceIn(0.45f, 0.94f)), shape)
            .border(1.dp, solidBorderColor.copy(alpha = 0.64f), shape)
        GlassStyle.LIQUID_GLASS -> Unit
    }

    val scene = LocalGlassScene.current
    val page = LocalGlassPage.current
    val optics = appearance.glass
    val specular = appearance.glassSpecularStrength
    // No fixed white base: the setting scales the tint down as well as up.
    val concentration = tintOpacity ?: (opacity * if (control) 0.54f else 0.72f)
    val tint = solidColor.copy(alpha = concentration * solidColor.alpha)
    val refract = scene != null && scene.tier != GlassTier.LIGHT
    val samplePanel = panel && scene != null
    val trackTouch = refract && optics.touchLight && optics.glare > 0f
    // Live sampling reuses the exact global shader, only fed by the page below the control.
    val live = page != null && scene != null && scene.tier != GlassTier.LIGHT &&
        scene.lens != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val liveLayer: GraphicsLayer? = if (live) rememberGraphicsLayer() else null
    val liveLens = if (live) remember(scene.tier == GlassTier.DETAILED) {
        LiveGlassLens(scene.tier == GlassTier.DETAILED)
    } else null
    val elevation = if (control && refract) Modifier.shadow(
        6.dp, shape, clip = false,
        ambientColor = Color(0x4D121E37), spotColor = Color(0x61111B31),
    ) else Modifier
    var origin by remember { mutableStateOf(Offset.Zero) }
    var touch by remember(trackTouch) { mutableStateOf(NoTouch) }
    var pressed by remember(trackTouch) { mutableStateOf(false) }
    // Hold the last touch location during release. Read the animated value in the draw
    // pass only, so the page and its cached geometry stay out of the animation loop.
    val contact = if (trackTouch) animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = tween(if (pressed) 80 else 160),
        label = "touchLight",
    ) else null
    val position = if (refract || samplePanel) Modifier.onGloballyPositioned { origin = it.positionInRoot() } else Modifier
    val touchModifier = if (!trackTouch) Modifier else Modifier.pointerInput(Unit) {
        // Observe without consuming input or interfering with scrolling and text selection.
        awaitEachGesture {
            try {
                touch = awaitFirstDown(requireUnconsumed = false).position
                pressed = true
                do {
                    val point = awaitPointerEvent().changes.firstOrNull() ?: break
                    if (!point.pressed || point.isConsumed) break
                    touch = point.position
                } while (true)
            } finally {
                pressed = false
            }
        }
    }
    return then(position).then(touchModifier).then(elevation).clip(shape).drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val corner = (outline as? Outline.Rounded)?.roundRect?.topLeftCornerRadius?.x ?: 0f
        val radians = Math.toRadians(optics.lightAngle.toDouble())
        val light = Offset(cos(radians).toFloat(), sin(radians).toFloat())
        val ray = Offset(light.x * size.width, light.y * size.height) * 0.6f
        val center = Offset(size.width * 0.5f, size.height * 0.5f)
        val white = Color.White
        val rim = Brush.linearGradient(
            listOf(white.copy(alpha = specular), white.copy(alpha = 0.45f * specular),
                white.copy(alpha = 0.08f * specular), white.copy(alpha = 0.26f * specular),
                white.copy(alpha = 0.82f * specular)),
            center + ray, center - ray,
        )
        val sheen = Brush.linearGradient(
            listOf(white.copy(alpha = optics.glare * 0.21f), Color.Transparent, white.copy(alpha = optics.glare * 0.08f)),
            center + ray, center - ray,
        )
        val mask = if (scene == null) tint else tint.compositeOver(scene.scrim)
        val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        // Hardware rendering on 33+ never allocates mesh buffers.
        val mesh by lazy(LazyThreadSafetyMode.NONE) {
            scene?.let { GlassMesh(it.image, size, corner, optics.edgeWidthDp * density, optics.refraction) }
        }
        val stroke = Stroke(1.65.dp.toPx())
        onDrawBehind {
            val native = drawContext.canvas.nativeCanvas
            val glow = contact?.value ?: 0f
            val sample = scene != null && (refract || samplePanel) && !scene.bounds.isEmpty && !size.isEmpty()
            val livePage = page
            val glassScene = scene
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                sample && native.isHardwareAccelerated && livePage != null &&
                liveLayer != null && liveLens != null) {
                liveLens.update(size, corner, density, mask, specular, optics, light, touch, glow)
                liveLayer.renderEffect = liveLens.composeEffect
                liveLayer.record {
                    val image = glassScene.image
                    val scale = max(
                        glassScene.bounds.width / image.width,
                        glassScene.bounds.height / image.height,
                    )
                    val left = glassScene.bounds.center.x - image.width * scale / 2f - origin.x
                    val top = glassScene.bounds.center.y - image.height * scale / 2f - origin.y
                    drawContext.canvas.nativeCanvas.drawBitmap(
                        image,
                        null,
                        RectF(left, top, left + image.width * scale, top + image.height * scale),
                        bitmapPaint,
                    )
                    val offset = livePage.origin - origin
                    translate(offset.x, offset.y) { drawLayer(livePage.layer) }
                }
                drawLayer(liveLayer)
            } else if (sample && native.isHardwareAccelerated && scene.lens != null) {
                scene.lens.draw(native, scene.bounds, origin, size, corner, density, mask,
                    specular, optics, light, touch, glow)
            } else {
                if (sample && !refract) {
                    // A dialog has its own window. Copy the wallpaper once to hide underlying grid text.
                    val scale = maxOf(scene.bounds.width / scene.image.width, scene.bounds.height / scene.image.height)
                    val x = scene.bounds.center.x - origin.x - scene.image.width * scale / 2
                    val y = scene.bounds.center.y - origin.y - scene.image.height * scale / 2
                    native.drawBitmap(scene.image, null, android.graphics.RectF(x, y,
                        x + scene.image.width * scale, y + scene.image.height * scale), null)
                } else if (sample) mesh?.draw(native, scene.bounds, origin)
                drawRect(if (sample) mask else tint)
                drawRect(sheen)
                drawOutline(outline, brush = rim, style = stroke)
                if (glow > 0f && touch != NoTouch) {
                    drawRect(Brush.radialGradient(listOf(white.copy(alpha = optics.glare * glow * 0.26f),
                        Color.Transparent), center = touch, radius = 80.dp.toPx()))
                }
            }
        }
    }
}
