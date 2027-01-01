package com.slu.campus.ui.components

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Build
import android.os.PowerManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.toSize
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import com.slu.campus.data.BackgroundImageStore
import com.slu.campus.data.GlassStyle
import com.slu.campus.data.rememberBackgroundBitmap
import com.slu.campus.ui.theme.LocalAppearanceConfig
import com.slu.campus.ui.theme.isDarkSurface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal class GlassScene(
    val image: Bitmap,
    val scrim: Color,
    val lens: GlassLens?,
    val tier: GlassTier,
    val blurDp: Int,
) {
    var bounds by mutableStateOf(Rect.Zero)
}

internal val LocalGlassScene = compositionLocalOf<GlassScene?> { null }

@Composable
private fun rememberPowerSaver(): Boolean {
    val app = LocalContext.current.applicationContext
    val manager = remember(app) { app.getSystemService(PowerManager::class.java) }
    var saver by remember(manager) { mutableStateOf(manager?.isPowerSaveMode == true) }
    DisposableEffect(app, manager) {
        val observer = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                saver = manager?.isPowerSaveMode == true
            }
        }
        ContextCompat.registerReceiver(app, observer, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        saver = manager?.isPowerSaveMode == true
        onDispose { app.unregisterReceiver(observer) }
    }
    return saver
}

/** A static theme-coloured surface gives the lens detail to bend even without a user photo. */
private fun themeArt(base: Color, accent: Color, dark: Boolean): Bitmap {
    val image = createBitmap(360, 780, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(image)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    canvas.drawColor(base.toArgb())
    fun glow(x: Float, y: Float, r: Float, color: Color, amount: Float) {
        paint.shader = RadialGradient(x, y, r, color.copy(alpha = amount).toArgb(),
            color.copy(alpha = 0f).toArgb(), Shader.TileMode.CLAMP)
        canvas.drawCircle(x, y, r, paint)
    }
    // Paint an original, static backdrop. The bright seams give the lens something to
    // bend, while the low-contrast areas behind headings keep the type readable.
    val blue = lerp(accent, Color(0xFF439BFC), if (dark) 0.65f else 0.36f)
    val lilac = lerp(accent, Color(0xFFAD76FA), 0.64f)
    val mint = Color(0xFF37CDD6)
    glow(285f, 12f, 330f, blue, if (dark) 0.55f else 0.48f)
    glow(-40f, 268f, 347f, lilac, if (dark) 0.44f else 0.40f)
    glow(320f, 477f, 347f, mint, if (dark) 0.34f else 0.46f)
    glow(90f, 812f, 360f, blue, if (dark) 0.57f else 0.54f)
    fun fold(path: Path, x: Float, y: Float, dx: Float, dy: Float, color: Color) {
        paint.shader = LinearGradient(x, y, x + dx, y + dy, intArrayOf(
            color.copy(alpha = if (dark) 0.50f else 0.59f).toArgb(),
            color.copy(alpha = 0.21f).toArgb(),
            color.copy(alpha = 0f).toArgb(),
        ), floatArrayOf(0f, 0.32f, 1f), Shader.TileMode.CLAMP)
        paint.alpha = 255
        paint.style = Paint.Style.FILL
        canvas.drawPath(path, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.35f
        paint.color = Color.White.copy(alpha = if (dark) 0.17f else 0.6f).toArgb()
        canvas.drawPath(path, paint)
    }
    fold(Path().apply {
        moveTo(-4f, 326f)
        cubicTo(116f, 118f, 223f, 208f, 337f, -6f)
        lineTo(-4f, -6f)
    }, 194f, 148f, -78f, -116f, blue)
    fold(Path().apply {
        moveTo(-4f, 309f)
        cubicTo(108f, 518f, 249f, 259f, 364f, 355f)
        lineTo(364f, 786f)
        lineTo(-4f, 786f)
    }, 164f, 376f, 39f, 220f, if (dark) Color(0xFF258EEE) else Color.White)
    fold(Path().apply {
        moveTo(47f, 786f)
        cubicTo(54f, 487f, 365f, 588f, 364f, 306f)
        lineTo(364f, 786f)
    }, 141f, 598f, 129f, 149f, mint)
    fold(Path().apply {
        moveTo(136f, 786f)
        cubicTo(220f, 682f, 308f, 728f, 364f, 547f)
        lineTo(364f, 786f)
    }, 244f, 700f, 60f, 108f, lilac)
    return image
}

@Composable
internal fun CampusBackdrop(
    timetable: Boolean,
    content: @Composable BoxScope.() -> Unit,
) {
    val appearance = LocalAppearanceConfig.current
    val liquid = appearance.glassStyle == GlassStyle.LIQUID_GLASS
    val useTimetable = liquid && timetable
    val style = appearance.timetable
    val path = if (useTimetable) {
        style.customBgImagePath ?: appearance.globalBgImagePath?.takeIf { style.inheritGlobalBg }
    } else appearance.globalBgImagePath
    val scrim = if (useTimetable) style.bgScrimAlpha else appearance.globalScrimAlpha
    val blur = if (useTimetable) style.bgBlurDp else appearance.globalBgBlurDp
    val colors = MaterialTheme.colorScheme
    val dark = isDarkSurface()
    val scene = if (liquid) {
        val context = LocalContext.current
        val lowRam = remember(context) { context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true }
        val tier = glassTier(appearance.glass.mode, Build.VERSION.SDK_INT, rememberPowerSaver(), lowRam)
        val photo = key(path) { rememberBackgroundBitmap(path) }?.asAndroidBitmap()
        val source = photo ?: remember(colors.background, colors.primary, dark) {
            themeArt(colors.background, colors.primary, dark)
        }
        val blurDp = blur.roundToInt()
        // Keep the old texture while dragging. Apply the final blur once after input settles.
        val blurred by key(source) {
            produceState(source, source, blurDp) {
                if (blurDp == 0) value = source else {
                    delay(110)
                    value = withContext(Dispatchers.Default) {
                        runCatching { BackgroundImageStore.glassBlur(source, blurDp) }.getOrDefault(source)
                    }
                }
            }
        }
        val image = if (blurDp == 0) source else blurred
        val mask = (if (dark) Color(0xFF060A14) else colors.background).copy(alpha = if (photo != null) scrim else scrim * 0.35f)
        // The lens and the page must sample the very same image, including at zero blur.
        val lens = remember(image, tier) {
            if (tier != GlassTier.LIGHT && Build.VERSION.SDK_INT >= 33) {
                runCatching { AndroidGlassLens(image, tier == GlassTier.DETAILED) }.getOrNull()
            } else null
        }
        remember(image, mask, lens, tier, blurDp) {
            val actual = if (lens == null && tier != GlassTier.LIGHT) GlassTier.MESH else tier
            GlassScene(image, mask, lens, actual, blurDp)
        }
    } else null

    // Keep the content at a stable position in the composition when the material changes.
    CompositionLocalProvider(LocalGlassScene provides scene) {
        Box(Modifier.fillMaxSize().background(colors.background)) {
            if (scene != null) {
                GlassSceneImage(scene, Modifier.matchParentSize())
            } else {
                PhotoBackdropLayer(path, scrim, blur, Modifier.matchParentSize())
            }
            content()
        }
    }
}

@Composable
internal fun GlassSceneImage(scene: GlassScene, modifier: Modifier = Modifier) {
    Box(modifier.onGloballyPositioned { scene.bounds = Rect(it.positionInRoot(), it.size.toSize()) }) {
        Image(remember(scene.image) { scene.image.asImageBitmap() }, null, Modifier.matchParentSize(),
            contentScale = ContentScale.Crop)
        Box(Modifier.matchParentSize().background(scene.scrim))
    }
}
