package com.slu.campus.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Base64
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Stores picked background photos as downsampled JPEG files inside the app's private
 * `files/backgrounds` directory. Only paths inside that directory are ever decoded, so a
 * stale or tampered preference can never make the app read arbitrary files.
 */
object BackgroundImageStore {
    const val SLOT_GLOBAL = "global"
    const val SLOT_TIMETABLE = "timetable"
    const val MAX_EDGE = 1800
    private const val BLUR_MAX_EDGE = 360

    private val imageCache = LruCache<String, ImageBitmap>(3)
    private val blurCache = LruCache<String, ImageBitmap>(2)

    fun cached(path: String): ImageBitmap? = runCatching { imageCache.get(path) }.getOrNull()

    /**
     * Decodes a picked image with EXIF/rotation handled, limits its long edge to 1800px, writes a
     * quality-88 JPEG and removes the previous file for the same slot. Returns the new absolute path.
     */
    suspend fun importImage(context: Context, uri: Uri, slot: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val safeSlot = slot.filter { it.isLetterOrDigit() || it == '_' }.ifBlank { SLOT_GLOBAL }
            val bitmap = decodePickedBitmap(context, uri) ?: return@runCatching null
            val dir = File(context.filesDir, "backgrounds").apply { mkdirs() }
            val target = File(dir, "${safeSlot}_${System.currentTimeMillis()}.jpg")
            val saved = FileOutputStream(target).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }
            if (!bitmap.isRecycled) runCatching { bitmap.recycle() }
            if (!saved) {
                target.delete()
                return@runCatching null
            }
            dir.listFiles()?.forEach { old ->
                if (old.name != target.name && old.name.startsWith("${safeSlot}_") &&
                    old.extension.equals("jpg", ignoreCase = true)
                ) {
                    old.delete()
                }
            }
            target.absolutePath
        }.getOrNull()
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
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(cleanPath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / sample > maxEdge) sample *= 2
            val decoded = BitmapFactory.decodeFile(
                cleanPath,
                BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                },
            ) ?: return@runCatching null
            val scaled = if (max(decoded.width, decoded.height) > maxEdge) {
                val factor = maxEdge.toFloat() / max(decoded.width, decoded.height)
                Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * factor).roundToInt().coerceAtLeast(1),
                    (decoded.height * factor).roundToInt().coerceAtLeast(1),
                    true,
                ).also { if (it !== decoded && !decoded.isRecycled) decoded.recycle() }
            } else {
                decoded
            }
            val bytes = ByteArrayOutputStream().use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(50, 92), out)
                out.toByteArray()
            }
            if (!scaled.isRecycled) runCatching { scaled.recycle() }
            if (bytes.isEmpty() || bytes.size > 1_600_000) return@runCatching null
            Base64.getEncoder().encodeToString(bytes)
        }.getOrNull()
    }

    /**
     * Safely decodes raw image bytes from a config backup into the private `files/backgrounds`
     * sandbox, rejecting non-image payloads and removing older files for the same slot.
     */
    suspend fun importImageBytes(
        context: Context,
        rawBytes: ByteArray,
        slot: String,
    ): String? = withContext(Dispatchers.IO) {
        if (rawBytes.isEmpty() || rawBytes.size > 3_000_000) return@withContext null
        runCatching {
            val safeSlot = slot.filter { it.isLetterOrDigit() || it == '_' }.ifBlank { SLOT_GLOBAL }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / sample > MAX_EDGE) sample *= 2
            val decoded = BitmapFactory.decodeByteArray(
                rawBytes,
                0,
                rawBytes.size,
                BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                },
            ) ?: return@runCatching null
            val scaled = if (max(decoded.width, decoded.height) > MAX_EDGE) {
                val factor = MAX_EDGE.toFloat() / max(decoded.width, decoded.height)
                Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * factor).roundToInt().coerceAtLeast(1),
                    (decoded.height * factor).roundToInt().coerceAtLeast(1),
                    true,
                ).also { if (it !== decoded && !decoded.isRecycled) decoded.recycle() }
            } else {
                decoded
            }
            val dir = File(context.filesDir, "backgrounds").apply { mkdirs() }
            val target = File(dir, "${safeSlot}_${System.currentTimeMillis()}.jpg")
            val saved = FileOutputStream(target).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }
            if (!scaled.isRecycled) runCatching { scaled.recycle() }
            if (!saved) {
                target.delete()
                return@runCatching null
            }
            dir.listFiles()?.forEach { old ->
                if (old.name != target.name && old.name.startsWith("${safeSlot}_") &&
                    old.extension.equals("jpg", ignoreCase = true)
                ) {
                    old.delete()
                }
            }
            target.absolutePath
        }.getOrNull()
    }

    /** Decodes (and caches) a stored background; call from a background coroutine or rememberBackgroundBitmap. */
    fun loadBitmap(path: String): ImageBitmap? {
        cached(path)?.let { return it }
        return runCatching {
            val options = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bitmap = BitmapFactory.decodeFile(path, options) ?: return null
            val image = bitmap.asImageBitmap()
            imageCache.put(path, image)
            image
        }.getOrNull()
    }

    /** Low-resolution blurred copy used only on API 26–30 where Modifier.blur is not available. */
    fun blurredVariant(path: String): ImageBitmap? {
        val key = "blur:$path"
        blurCache.get(key)?.let { return it }
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / sample > BLUR_MAX_EDGE) sample *= 2
            val decoded = BitmapFactory.decodeFile(
                path,
                BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                },
            ) ?: return null
            val scaled = if (max(decoded.width, decoded.height) > BLUR_MAX_EDGE) {
                val factor = BLUR_MAX_EDGE.toFloat() / max(decoded.width, decoded.height)
                Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * factor).roundToInt().coerceAtLeast(1),
                    (decoded.height * factor).roundToInt().coerceAtLeast(1),
                    true,
                ).also { if (it !== decoded) decoded.recycle() }
            } else {
                decoded
            }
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

    private fun decodePickedBitmap(context: Context, uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                val source = ImageDecoder.createSource(resolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val maxDim = max(info.size.width, info.size.height).coerceAtLeast(1)
                    if (maxDim > MAX_EDGE) {
                        val factor = MAX_EDGE.toFloat() / maxDim
                        decoder.setTargetSize(
                            (info.size.width * factor).roundToInt().coerceAtLeast(1),
                            (info.size.height * factor).roundToInt().coerceAtLeast(1),
                        )
                    }
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            }.getOrNull()
        } else {
            decodeLegacy(context, uri)
        }
    }

    /** API 26–27 fallback: BitmapFactory + ExifInterface rotation + long-edge scaling. */
    private fun decodeLegacy(context: Context, uri: Uri): Bitmap? = runCatching {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val opened = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
            true
        } ?: false
        if (!opened || bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > MAX_EDGE) sample *= 2
        val decoded = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(
                stream,
                null,
                BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                },
            )
        } ?: return null
        val orientation = runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val oriented = applyExifOrientation(decoded, orientation)
        val maxDim = max(oriented.width, oriented.height)
        if (maxDim <= MAX_EDGE) return oriented
        val factor = MAX_EDGE.toFloat() / maxDim
        val scaled = Bitmap.createScaledBitmap(
            oriented,
            (oriented.width * factor).roundToInt().coerceAtLeast(1),
            (oriented.height * factor).roundToInt().coerceAtLeast(1),
            true,
        )
        if (scaled !== oriented) oriented.recycle()
        scaled
    }.getOrNull()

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
    val usable = if (BackgroundImageStore.isUsablePath(context, path)) path else null
    val state by produceState<ImageBitmap?>(
        initialValue = usable?.let { BackgroundImageStore.cached(it) },
        key1 = usable,
    ) {
        value = if (usable == null) null else withContext(Dispatchers.IO) {
            BackgroundImageStore.loadBitmap(usable)
        }
    }
    return state
}
