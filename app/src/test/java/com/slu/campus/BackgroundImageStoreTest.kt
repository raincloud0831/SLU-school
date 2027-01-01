package com.slu.campus

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.IntSize
import androidx.test.core.app.ApplicationProvider
import com.slu.campus.data.BackgroundImageStore
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BackgroundImageStoreTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun chart(): File {
        val file = File(context.cacheDir, "lines.png")
        val bitmap = Bitmap.createBitmap(1272, 2800, Bitmap.Config.ARGB_8888)
        val line = IntArray(bitmap.width) { if (it % 2 == 0) android.graphics.Color.BLACK else android.graphics.Color.WHITE }
        repeat(bitmap.height) { bitmap.setPixels(line, 0, line.size, 0, it, line.size, 1) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return file
    }

    @Test
    fun importingKeepsSourceBytesAndPreviousPhotoSurvivesBrokenImport() = runBlocking {
        val file = chart()
        val path = checkNotNull(BackgroundImageStore.importImage(context, Uri.fromFile(file), "global"))
        assertEquals(file.length(), File(path).length())
        assertArrayEquals(file.readBytes(), File(path).readBytes())
        assertNull(BackgroundImageStore.importImageBytes(context, byteArrayOf(1, 2, 3), "global"))
        assertTrue(BackgroundImageStore.isUsablePath(context, path))
    }

    @Test
    fun nativePixelsSurviveAndTheSameDecodeIsShared() = runBlocking {
        val path = checkNotNull(BackgroundImageStore.importImage(context, Uri.fromFile(chart()), "global"))
        val viewport = IntSize(1272, 2800)
        val budget = 4 * 1024 * 1024
        val bitmap = checkNotNull(BackgroundImageStore.loadBitmap(path, viewport, budget)).asAndroidBitmap()
        assertEquals(viewport.width, bitmap.width)
        assertEquals(viewport.height, bitmap.height)
        assertEquals(android.graphics.Color.BLACK, bitmap.getPixel(20, 300))
        assertEquals(android.graphics.Color.WHITE, bitmap.getPixel(21, 300))
        assertSame(bitmap, BackgroundImageStore.cached(path, viewport, budget)?.asAndroidBitmap())
        assertSame(bitmap, BackgroundImageStore.glassBlur(bitmap, 0))
        val landscape = checkNotNull(BackgroundImageStore.loadBitmap(path, IntSize(1200, 600), budget))
        assertEquals(1200, landscape.width)
        assertEquals(600, landscape.height)
    }

    @Test
    fun panoramasTabletsAndSmallSourcesStayWithinBounds() {
        val budget = 2 * 1024 * 1024
        for (src in listOf(IntSize(818, 1800), IntSize(14400, 2800), IntSize(4096, 4096), IntSize(1, 4))) {
            for (window in listOf(IntSize(1272, 2800), IntSize(600, 900), IntSize(4096, 3072))) {
                val (scaled, crop) = BackgroundImageStore.plan(src.width, src.height, window, budget)
                assertTrue(scaled.width <= src.width && scaled.height <= src.height)
                assertTrue(crop.width() in 1..window.width && crop.height() in 1..window.height)
                assertTrue(crop.width().toLong() * crop.height() <= budget)
                assertTrue(crop.left >= 0 && crop.right <= scaled.width)
                assertTrue(crop.top >= 0 && crop.bottom <= scaled.height)
            }
        }
    }

    @Test
    fun backupUsesBoundedJpegAndRestoresWithoutASecondRecompression() = runBlocking {
        val src = chart()
        val path = checkNotNull(BackgroundImageStore.importImage(context, Uri.fromFile(src), "global"))
        val encoded = checkNotNull(BackgroundImageStore.encodeBackgroundAsBase64(context, path))
        val raw = java.util.Base64.getDecoder().decode(encoded)
        val copy = checkNotNull(BackgroundImageStore.importImageBytes(context, raw, "timetable"))
        assertArrayEquals(raw, File(copy).readBytes())
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(copy, bounds)
        assertEquals(1440, bounds.outHeight)
        assertEquals("image/jpeg", bounds.outMimeType)
        assertArrayEquals(src.readBytes(), File(path).readBytes())
    }
}
