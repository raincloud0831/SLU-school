package com.slu.campus.data

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Rect
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.scale
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.Base64
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Retain the selected file verbatim in private storage. Only the visible, screen-sized
 * pixels are kept in memory. Legacy JPEG backgrounds use the same reader.
 */
object BackgroundImageStore {
    const val SLOT_GLOBAL = "global"
    const val SLOT_TIMETABLE = "timetable"
    private const val MAX_FILE_BYTES = 64L * 1024 * 1024
    private const val BLUR_MAX_EDGE = 360
    private const val MAX_PIXELS = 4 * 1024 * 1024
    private const val MAX_EDGE = 4096

    private data class Request(val path: String, val viewport: IntSize, val pixels: Int)
    private val cacheBudget = (Runtime.getRuntime().maxMemory() / 8)
        .coerceIn(4L * 1024 * 1024, 28L * 1024 * 1024).toInt()
    private val imageCache = object : LruCache<Request, Bitmap>(cacheBudget) {
        override fun sizeOf(key: Request, value: Bitmap) = value.allocationByteCount
    }
    private val blurCache = LruCache<String, ImageBitmap>(2)
    private val decodeLock = Any()

    internal fun pixelBudget(context: Context): Int {
        val lowRam = context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true
        return minOf(cacheBudget / 4, if (lowRam) MAX_PIXELS / 2 else MAX_PIXELS)
    }

    internal fun displaySize(context: Context): IntSize {
        val metrics = context.resources.displayMetrics
        return IntSize(metrics.widthPixels.coerceAtLeast(1), metrics.heightPixels.coerceAtLeast(1))
    }

    internal fun cached(path: String, size: IntSize, pixels: Int): ImageBitmap? =
        imageCache.get(Request(path, size, pixels))?.asImageBitmap()

    internal fun loadBitmap(path: String, size: IntSize, pixels: Int): ImageBitmap? {
        val request = Request(path, size, pixels)
        // Shared by the preview, page and glass. Never hold the LRU lock during I/O.
        return synchronized(decodeLock) {
            imageCache.get(request) ?: runCatching {
                decode(File(path), size, pixels)?.also { imageCache.put(request, it) }
            }.getOrNull()
        }?.asImageBitmap()
    }

    suspend fun importImage(context: Context, uri: Uri, slot: String): String? = withContext(Dispatchers.IO) {
        store(context, slot) { context.contentResolver.openInputStream(uri) }
    }

    suspend fun importImageBytes(context: Context, rawBytes: ByteArray, slot: String): String? =
        withContext(Dispatchers.IO) {
            if (rawBytes.isEmpty() || rawBytes.size > 3_000_000) return@withContext null
            store(context, slot) { rawBytes.inputStream() }
        }

    @Synchronized
    private fun store(context: Context, slot: String, open: () -> InputStream?): String? {
        if (slot != SLOT_GLOBAL && slot != SLOT_TIMETABLE) return null
        val dir = File(context.filesDir, "backgrounds")
        val target = runCatching {
            dir.mkdirs()
            File.createTempFile(slot + "_", ".img", dir)
        }.getOrNull() ?: return null
        var committed = false
        try {
            val input = open() ?: return null
            input.use {
                target.outputStream().buffered().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > MAX_FILE_BYTES) return null
                        output.write(buffer, 0, count)
                    }
                    if (total == 0L) return null
                }
            }
            val path = target.absolutePath
            loadBitmap(path, displaySize(context), pixelBudget(context)) ?: return null
            committed = true
            dir.listFiles()?.forEach { old ->
                if (old != target && old.name.startsWith(slot + "_") &&
                    (old.extension == "jpg" || old.extension == "img") && old.delete()
                ) {
                    imageCache.snapshot().keys.filter { it.path == old.absolutePath }.forEach { imageCache.remove(it) }
                    blurCache.remove("blur:" + old.absolutePath)
                }
            }
            return path
        } catch (_: Exception) {
            return null
        } finally {
            if (!committed) target.delete()
        }
    }

    fun isUsablePath(context: Context, path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        return runCatching {
            val root = File(context.filesDir, "backgrounds").canonicalFile
            val file = File(path).canonicalFile
            file.path.startsWith(root.path + File.separator) && file.isFile && file.length() > 0L
        }.getOrDefault(false)
    }

    /**
     * Reads a validated private background photo, downsamples to [maxEdge] if needed, and
     * encodes as JPEG Base64 for optional inclusion in a local config backup file.
     */
    suspend fun encodeBackgroundAsBase64(
        context: Context,
        path: String?,
        maxEdge: Int = 1440,
        quality: Int = 80,
    ): String? = withContext(Dispatchers.IO) {
        if (!isUsablePath(context, path)) return@withContext null
        runCatching {
            val cleanPath = path ?: return@runCatching null
            // Backups remain size-limited and re-encoded without source metadata.
            val edge = maxEdge.coerceIn(1, 2048)
            val scaled = decode(File(cleanPath), IntSize(edge, edge), edge * edge, edge)
                ?: return@runCatching null
            val bytes = ByteArrayOutputStream().use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(50, 92), out)
                out.toByteArray()
            }
            if (!scaled.isRecycled) runCatching { scaled.recycle() }
            if (bytes.isEmpty() || bytes.size > 1_600_000) return@runCatching null
            Base64.getEncoder().encodeToString(bytes)
        }.getOrNull()
    }

    /** Reuse the orientation-aware decoder on Android 8–11 for the small blurred layer. */
    fun blurredVariant(path: String): ImageBitmap? {
        val key = "blur:$path"
        blurCache.get(key)?.let { return it }
        return runCatching {
            val edge = BLUR_MAX_EDGE
            val scaled = decode(File(path), IntSize(edge, edge), edge * edge, edge) ?: return null
            val width = scaled.width
            val height = scaled.height
            val pixels = IntArray(width * height)
            scaled.getPixels(pixels, 0, width, 0, 0, width, height)
            if (!scaled.isRecycled) runCatching { scaled.recycle() }
            val blurred = boxBlur(pixels, width, height, 10)
            val output = Bitmap.createBitmap(blurred, width, height, Bitmap.Config.ARGB_8888)
            val image = output.asImageBitmap()
            blurCache.put(key, image)
            image
        }.getOrNull()
    }

    internal data class DecodePlan(val scaled: IntSize, val crop: Rect)

    /** Center-crop in the decoder, without upscaling or retaining off-screen pixels. */
    internal fun plan(width: Int, height: Int, viewport: IntSize, pixels: Int): DecodePlan {
        require(width > 0 && height > 0 && viewport.width > 0 && viewport.height > 0 && pixels > 0)
        val w = viewport.width.toDouble()
        val h = viewport.height.toDouble()
        val budget = minOf(1.0, sqrt(pixels / (w * h)), MAX_EDGE / max(w, h))
        val scale = minOf(
            1.0, max(w / width, h / height) * budget,
            // Bound the intermediate size for extreme aspect ratios and older codecs.
            8192.0 / max(width, height), sqrt(3.0 * pixels / width / height),
        )
        val sw = (width * scale).roundToInt().coerceAtLeast(1)
        val sh = (height * scale).roundToInt().coerceAtLeast(1)
        val cropWidth = minOf(sw, (sh * w / h).roundToInt(), (w * budget + 1e-6).toInt()).coerceAtLeast(1)
        val cropHeight = minOf(sh, (sw * h / w).roundToInt(), (h * budget + 1e-6).toInt()).coerceAtLeast(1)
        val left = (sw - cropWidth) / 2
        val top = (sh - cropHeight) / 2
        return DecodePlan(IntSize(sw, sh), Rect(left, top, left + cropWidth, top + cropHeight))
    }

    private fun decode(file: File, viewport: IntSize, pixels: Int, fitEdge: Int? = null): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                val width = info.size.width
                val height = info.size.height
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
                if (fitEdge == null) {
                    val target = plan(width, height, viewport, pixels)
                    decoder.setTargetSize(target.scaled.width, target.scaled.height)
                    decoder.setCrop(target.crop)
                } else {
                    val scale = minOf(1.0, fitEdge.toDouble() / max(width, height))
                    decoder.setTargetSize((width * scale).roundToInt().coerceAtLeast(1),
                        (height * scale).roundToInt().coerceAtLeast(1))
                }
            }
        }

        return decodeLegacy(file, viewport, pixels, fitEdge)
    }

    /**
     * Android 8–9 path: downsample before allocating, then apply EXIF orientation and scale.
     * Kept internal so regression tests can exercise it on a modern Robolectric runtime.
     */
    internal fun decodeLegacy(file: File, viewport: IntSize, pixels: Int, fitEdge: Int? = null): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) return null
        var sample = 1
        val edge = fitEdge ?: max(viewport.width, viewport.height)
        while (w.toLong() / sample * (h / sample) > pixels ||
            max(w, h) / sample > MAX_EDGE || max(w, h) / sample / 2 >= edge
        ) sample *= 2
        val decoded = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }) ?: return null
        val orientation = runCatching {
            ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val oriented = applyExifOrientation(decoded, orientation)
        val width = oriented.width
        val height = oriented.height
        val scale = if (fitEdge != null) fitEdge.toFloat() / max(width, height)
            else max(viewport.width.toFloat() / width, viewport.height.toFloat() / height)
        if (scale >= 1f) return oriented
        return oriented.scale((width * scale).roundToInt().coerceAtLeast(1),
            (height * scale).roundToInt().coerceAtLeast(1), filter = true).also {
            if (it !== oriented) oriented.recycle()
        }
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                .also { if (it !== bitmap && !bitmap.isRecycled) bitmap.recycle() }
        }.getOrDefault(bitmap)
    }

    // One reusable, bounded background for both the image and its lenses. Never modify the
    // decoded image in imageCache. This runs on a worker only when the backdrop or blur changes.
    internal fun glassBlur(source: Bitmap, blurDp: Int): Bitmap {
        if (blurDp <= 0) return source
        val scale = minOf(1f, 560f / max(source.width, source.height))
        val w = (source.width * scale).roundToInt().coerceAtLeast(1)
        val h = (source.height * scale).roundToInt().coerceAtLeast(1)
        val small = source.scale(w, h, filter = true)
        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)
        val radius = (blurDp * max(w, h) / 800f).roundToInt().coerceIn(1, 18)
        return Bitmap.createBitmap(boxBlur(pixels, w, h, radius), w, h, Bitmap.Config.ARGB_8888)
    }

    private fun boxBlur(source: IntArray, width: Int, height: Int, radius: Int): IntArray {
        val count = radius * 2 + 1
        var input = source
        var output = IntArray(source.size)
        repeat(3) {
            blurHorizontal(input, output, width, height, radius, count)
            blurVertical(output, input, width, height, radius, count)
        }
        return input
    }

    private fun blurHorizontal(
        src: IntArray,
        dst: IntArray,
        width: Int,
        height: Int,
        radius: Int,
        count: Int,
    ) {
        for (y in 0 until height) {
            var a = 0L
            var r = 0L
            var g = 0L
            var b = 0L
            val row = y * width
            for (i in -radius..radius) {
                val pixel = src[row + i.coerceIn(0, width - 1)]
                a += (pixel ushr 24) and 0xFF
                r += (pixel shr 16) and 0xFF
                g += (pixel shr 8) and 0xFF
                b += pixel and 0xFF
            }
            for (x in 0 until width) {
                dst[row + x] = ((a / count).toInt() shl 24) or
                    ((r / count).toInt() shl 16) or
                    ((g / count).toInt() shl 8) or
                    (b / count).toInt()
                val remove = src[row + (x - radius).coerceIn(0, width - 1)]
                val add = src[row + (x + radius + 1).coerceIn(0, width - 1)]
                a += ((add ushr 24) and 0xFF) - ((remove ushr 24) and 0xFF)
                r += ((add shr 16) and 0xFF) - ((remove shr 16) and 0xFF)
                g += ((add shr 8) and 0xFF) - ((remove shr 8) and 0xFF)
                b += (add and 0xFF) - (remove and 0xFF)
            }
        }
    }

    private fun blurVertical(
        src: IntArray,
        dst: IntArray,
        width: Int,
        height: Int,
        radius: Int,
        count: Int,
    ) {
        for (x in 0 until width) {
            var a = 0L
            var r = 0L
            var g = 0L
            var b = 0L
            for (i in -radius..radius) {
                val pixel = src[i.coerceIn(0, height - 1) * width + x]
                a += (pixel ushr 24) and 0xFF
                r += (pixel shr 16) and 0xFF
                g += (pixel shr 8) and 0xFF
                b += pixel and 0xFF
            }
            for (y in 0 until height) {
                dst[y * width + x] = ((a / count).toInt() shl 24) or
                    ((r / count).toInt() shl 16) or
                    ((g / count).toInt() shl 8) or
                    (b / count).toInt()
                val remove = src[(y - radius).coerceIn(0, height - 1) * width + x]
                val add = src[(y + radius + 1).coerceIn(0, height - 1) * width + x]
                a += ((add ushr 24) and 0xFF) - ((remove ushr 24) and 0xFF)
                r += ((add shr 16) and 0xFF) - ((remove shr 16) and 0xFF)
                g += ((add shr 8) and 0xFF) - ((remove shr 8) and 0xFF)
                b += (add and 0xFF) - (remove and 0xFF)
            }
        }
    }
}

/** Loads a validated private background photo off the main thread and caches it. */
@Composable
fun rememberBackgroundBitmap(path: String?): ImageBitmap? {
    val context = LocalContext.current.applicationContext
    val usable = remember(context, path) { path?.takeIf { BackgroundImageStore.isUsablePath(context, it) } }
    val window = LocalWindowInfo.current.containerSize
    val viewport = if (window.width > 0 && window.height > 0) window else BackgroundImageStore.displaySize(context)
    val pixels = remember(context) { BackgroundImageStore.pixelBudget(context) }
    return key(usable, viewport, pixels) {
        val state by produceState<ImageBitmap?>(
            initialValue = usable?.let { BackgroundImageStore.cached(it, viewport, pixels) },
        ) {
            if (usable != null && value == null) {
                value = withContext(Dispatchers.IO) { BackgroundImageStore.loadBitmap(usable, viewport, pixels) }
            }
        }
        state
    }
}
