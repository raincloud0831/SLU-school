package com.slu.campus

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RenderNode
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import com.slu.campus.data.AppearanceConfig
import com.slu.campus.data.BackgroundImageStore
import com.slu.campus.data.GlassMode
import com.slu.campus.data.GlassOptics
import com.slu.campus.ui.components.AndroidGlassLens
import com.slu.campus.ui.components.GlassMesh
import com.slu.campus.ui.components.GlassTier
import com.slu.campus.ui.components.glassTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GlassOpticsTest {
    @Test
    fun settingsRoundTripAndOldBackupsStillWork() {
        val optics = GlassOptics(GlassMode.DETAIL, 0.81f, 21f, 0.9f, 180f, 0.37f, false)
        val config = AppearanceConfig(glass = optics)
        assertEquals(config, AppearanceConfig.fromJson(config.toJsonString()))
        assertEquals(GlassOptics(), AppearanceConfig.fromJson("""{"glassStyle":"LIQUID_GLASS"}""").glass)
        val invalid = AppearanceConfig.fromJson("""{"glass":{"mode":"other","refraction":2,"edgeWidthDp":0,"glare":"NaN","dispersion":-2,"lightAngle":489}}""")
        assertEquals(GlassOptics(refraction = 1f, edgeWidthDp = 4f, lightAngle = 360f, dispersion = 0f), invalid.glass)
    }

    @Test
    fun systemSaverAlwaysWinsAndOlderPlatformsAvoidShader() {
        GlassMode.entries.forEach {
            assertEquals(GlassTier.LIGHT, glassTier(it, 28, false, false))
            assertEquals(GlassTier.LIGHT, glassTier(it, 35, true, false))
        }
        assertEquals(GlassTier.MESH, glassTier(GlassMode.AUTO, 32, false, false))
        assertEquals(GlassTier.LIGHT, glassTier(GlassMode.AUTO, 35, false, true))
        assertEquals(GlassTier.LIGHT, glassTier(GlassMode.LITE, 35, false, false))
        assertEquals(GlassTier.DETAILED, glassTier(GlassMode.DETAIL, 33, false, false))
        assertEquals(GlassTier.BALANCED, glassTier(GlassMode.AUTO, 35, false, false))
    }

    @Test
    fun api33ShaderCompilesAndRecordsAColoredLens() {
        val image = Bitmap.createBitmap(256, 160, Bitmap.Config.ARGB_8888)
        val lens = AndroidGlassLens(image, true)
        val node = RenderNode("glass")
        val canvas = node.beginRecording(150, 100)
        try {
            lens.draw(canvas, Rect(0f, 0f, 256f, 160f), Offset(50f, 30f), Size(150f, 100f),
                22f, 1f, Color.White.copy(alpha = 0.42f), 0.8f, GlassOptics(), Offset(-0.707f, -0.707f), Offset(15f, 5f))
        } finally {
            node.endRecording()
        }
    }

    @Test
    fun lensSamplesMoveAtEdgesAndTrackScrollWithoutShiftingTheCenter() {
        val source = Bitmap.createBitmap(256, 160, Bitmap.Config.ARGB_8888)
        for (x in 0 until 256) for (y in 0 until 160) {
            source.setPixel(x, y, android.graphics.Color.rgb(x, y, (x * 7) % 255))
        }
        fun render(optics: GlassOptics, x: Float = 50f): Bitmap {
            val out = Bitmap.createBitmap(150, 100, Bitmap.Config.ARGB_8888)
            val mesh = GlassMesh(source, Size(150f, 100f), 22f, 14f, optics.refraction)
            mesh.draw(Canvas(out), Rect(0f, 0f, 256f, 160f), Offset(x, 30f))
            return out
        }
        val flat = GlassOptics(refraction = 0f, glare = 0f, dispersion = 0f)
        val curves = flat.copy(refraction = 1f)
        val simple = render(flat)
        val bent = render(curves)
        assertEquals(source.getPixel(125, 80), simple.getPixel(75, 50))
        // Flat portions of the lens must not magnify or interpolate the source.
        for (x in 30..120 step 5) {
            assertEquals(simple.getPixel(x, 50), bent.getPixel(x, 50))
        }
        assertTrue(android.graphics.Color.red(bent.getPixel(3, 50)) > android.graphics.Color.red(simple.getPixel(3, 50)) + 5)
        // A ramp must never double back on itself across the edge, even at full refraction.
        val ramp = (0..24).map { android.graphics.Color.red(bent.getPixel(it, 50)) }
        assertTrue("Folded lens at left edge $ramp", ramp.zipWithNext().all { (a, b) -> b >= a })
        assertEquals(source.getPixel(145, 80), render(flat, x = 70f).getPixel(75, 50))
        assertSame(source, BackgroundImageStore.glassBlur(source, 0))
        assertTrue(!BackgroundImageStore.glassBlur(source, 12).sameAs(source))
    }
}
