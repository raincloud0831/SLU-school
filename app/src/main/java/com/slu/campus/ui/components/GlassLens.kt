package com.slu.campus.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.toArgb
import com.slu.campus.data.GlassMode
import com.slu.campus.data.GlassOptics
import kotlin.math.max

internal enum class GlassTier { LIGHT, MESH, BALANCED, DETAILED }

internal fun glassTier(mode: GlassMode, sdk: Int, powerSaver: Boolean, lowRam: Boolean): GlassTier = when {
    sdk < 29 || powerSaver || mode == GlassMode.LITE -> GlassTier.LIGHT
    lowRam && mode == GlassMode.AUTO -> GlassTier.LIGHT
    sdk < 33 -> GlassTier.MESH
    mode == GlassMode.DETAIL -> GlassTier.DETAILED
    else -> GlassTier.BALANCED
}

// Keep all API 33 types behind this interface. Older devices use a mesh or the light material.
internal interface GlassLens {
    fun draw(
        canvas: Canvas,
        bounds: Rect,
        origin: Offset,
        size: Size,
        corner: Float,
        density: Float,
        tint: Color,
        specular: Float,
        optics: GlassOptics,
        light: Offset,
        touch: Offset,
        contact: Float = 1f,
    )
}

/** Shared lens uniforms so every sampling source uses the exact same global optics. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun RuntimeShader.bindGlassUniforms(
    sourceX: Float,
    sourceY: Float,
    sourceScale: Float,
    size: Size,
    corner: Float,
    density: Float,
    tint: Color,
    specular: Float,
    optics: GlassOptics,
    light: Offset,
    touch: Offset,
    contact: Float,
    detailed: Boolean,
) {
    setFloatUniform("source", sourceX, sourceY, sourceScale)
    setFloatUniform("geometry", size.width * 0.5f, size.height * 0.5f, corner, density)
    setFloatUniform("optics", optics.refraction, optics.edgeWidthDp * density, specular, optics.glare)
    setFloatUniform("lighting", light.x, light.y, touch.x, touch.y)
    setFloatUniform("contact", contact)
    setFloatUniform("prism", if (detailed) optics.dispersion else 0f)
    setColorUniform("tint", tint.toArgb())
}

/** One shader and one wallpaper sampler per backdrop. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class AndroidGlassLens(
    private val image: Bitmap,
    private val detailed: Boolean,
) : GlassLens {
    private val lens = RuntimeShader(LENS_SHADER).apply {
        val sampler = BitmapShader(image, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setFilterMode(BitmapShader.FILTER_MODE_LINEAR)
        }
        setInputShader("scene", sampler)
    }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = lens }

    override fun draw(
        canvas: Canvas,
        bounds: Rect,
        origin: Offset,
        size: Size,
        corner: Float,
        density: Float,
        tint: Color,
        specular: Float,
        optics: GlassOptics,
        light: Offset,
        touch: Offset,
        contact: Float,
    ) {
        // Same centre-crop transform as ContentScale.Crop, including scrolling and insets.
        val scale = max(bounds.width / image.width, bounds.height / image.height)
        val start = origin - bounds.center
        lens.bindGlassUniforms(
            sourceX = start.x / scale + image.width * 0.5f,
            sourceY = start.y / scale + image.height * 0.5f,
            sourceScale = 1f / scale,
            size = size,
            corner = corner,
            density = density,
            tint = tint,
            specular = specular,
            optics = optics,
            light = light,
            touch = touch,
            contact = contact,
            detailed = detailed,
        )
        // The caller clips to the exact Compose shape, including square bottom corners.
        canvas.drawRect(0f, 0f, size.width, size.height, paint)
    }
}

/**
 * The same global lens shader fed by the live content below a floating control instead of a
 * static wallpaper bitmap. The RenderEffect supplies that content as the shader's `scene` input.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class LiveGlassLens(private val detailed: Boolean) {
    private val shader = RuntimeShader(LENS_SHADER)
    private var applied: LiveUniforms? = null
    private var softFocus: RenderEffect? = null
    lateinit var composeEffect: androidx.compose.ui.graphics.RenderEffect
        private set

    fun update(
        size: Size,
        corner: Float,
        density: Float,
        tint: Color,
        specular: Float,
        optics: GlassOptics,
        light: Offset,
        touch: Offset,
        contact: Float,
    ) {
        val next = LiveUniforms(size, corner, density, tint, specular, optics, light, touch, contact)
        if (next == applied) return
        // Only soften the live source within the bar. Keep the rim, glyphs and icons
        // at full resolution, and reuse the filter across touch-light updates.
        if (applied?.density != density) {
            val radius = LIVE_FOCUS_DP * density
            softFocus = RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
        }
        applied = next
        shader.bindGlassUniforms(
            sourceX = 0f,
            sourceY = 0f,
            sourceScale = 1f,
            size = size,
            corner = corner,
            density = density,
            tint = tint,
            specular = specular,
            optics = optics,
            light = light,
            touch = touch,
            contact = contact,
            detailed = detailed,
        )
        // A fresh effect makes the current uniforms visible to the live content layer.
        composeEffect = RenderEffect.createChainEffect(
            RenderEffect.createRuntimeShaderEffect(shader, "scene"),
            checkNotNull(softFocus),
        ).asComposeRenderEffect()
    }

    private data class LiveUniforms(
        val size: Size,
        val corner: Float,
        val density: Float,
        val tint: Color,
        val specular: Float,
        val optics: GlassOptics,
        val light: Offset,
        val touch: Offset,
        val contact: Float,
    )
}

private const val LIVE_FOCUS_DP = 2.25f

// The rounded-rectangle distance field gives the local normal of the bevel. The inner face
// is almost flat. The edge looks further into the image and splits colour only in detail mode.
internal const val LENS_SHADER = """
    uniform shader scene;
    uniform float3 source;
    uniform float4 geometry;
    uniform float4 optics;
    uniform float4 lighting;
    uniform float contact;
    uniform float prism;
    layout(color) uniform half4 tint;

    half4 main(float2 p) {
        float2 h = geometry.xy;
        float r = geometry.z;
        float dp = geometry.w;
        float2 d = p - h;
        float2 q = abs(d) - h + r;
        float2 outer = max(q, float2(0.0));
        float len = length(outer);
        float inside = max(0.0, r - len - min(max(q.x, q.y), 0.0));
        float2 n = sign(d) * (len > 0.001 ? outer / len :
            (q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0)));
        float width = min(optics.y, min(h.x,h.y) * 0.92);
        float edge = 1.0 - smoothstep(0.0, max(width, 0.5), inside);
        // Keep the sampling curve monotone. The maximum slope of smoothstep is 1.5.
        float bend = 0.64 * optics.x * width * edge;
        // Preserve 1:1 sampling on the flat face. Only the bevel displaces texels.
        float2 uv = source.xy + (p - n * bend) * source.z;
        half4 color = scene.eval(uv);
        if (prism > 0.0 && bend > 0.1) {
            float2 shift = n * (bend * source.z * prism * 0.32);
            color.r = scene.eval(uv + shift).r;
            color.b = scene.eval(uv - shift).b;
        }
        float2 light = lighting.xy;
        float shine = 0.0;
        if (contact > 0.0 && lighting.z >= 0.0) {
            float2 delta = lighting.zw - p;
            float falloff = 1.0 / (1.0 + dot(delta, delta) / (1800.0 * dp * dp));
            shine = falloff * contact * 0.36;
            float2 v = lighting.zw - h;
            light = mix(light, v / max(length(v), 1.0), 0.78 * contact);
        }
        // A broad, quiet face and two travelling highlights on the actual silhouette.
        // The position term keeps straight edges from turning into uniform white rails.
        float2 at = d / max(h, float2(1.0));
        float facing = dot(n, light) * 0.74 + dot(at, light) * 0.26;
        float glint = smoothstep(0.24, 1.0, facing) + 0.74 * smoothstep(0.32, 1.0, -facing);
        float rim = 1.0 - smoothstep(0.25 * dp, 1.35 * dp, inside);
        float shoulder = 1.0 - smoothstep(0.0, min(width, 4.0 * dp), inside);
        float spec = optics.z * rim * (0.17 + 0.96 * glint);
        float glare = optics.w * (glint * (0.29 * shoulder + 0.08 * edge) + shine);
        half veil = tint.a * half(1.0 - 0.34 * optics.x * edge);
        half3 rgb = mix(color.rgb, tint.rgb, veil);
        return half4(mix(rgb, half3(1.0), half(clamp(spec + glare, 0.0, 1.0))), 1.0);
    }
"""
