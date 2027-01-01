package com.slu.campus.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sqrt

/** A fixed, edge-dense mesh for API 29–32 and software canvases. Only the texture matrix
 * changes on scroll. Coordinates, indices and the crop transform are reused between draws. */
internal class GlassMesh(
    private val image: Bitmap,
    private val size: Size,
    radius: Float,
    edgeWidth: Float,
    strength: Float,
) {
    private val texture = BitmapShader(image, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { shader = texture }
    private val transform = Matrix()
    private val points = FloatArray(SIDE * SIDE * 2)
    private val samples = FloatArray(points.size)

    init {
        val width = min(edgeWidth, size.minDimension * 0.46f).coerceAtLeast(0.1f)
        val span = max(radius, width)
        fun coordinate(index: Int, length: Float): Float {
            val fraction = min(index, SIDE - 1 - index).toFloat() / (SIDE / 2 - 1)
            val v = min(span, length * 0.5f) * fraction
            return if (index < SIDE / 2) v else length - v
        }
        for (j in 0 until SIDE) for (i in 0 until SIDE) {
            val x = coordinate(i, size.width)
            val y = coordinate(j, size.height)
            val dx = x - size.width * 0.5f
            val dy = y - size.height * 0.5f
            val qx = abs(dx) - size.width * 0.5f + radius
            val qy = abs(dy) - size.height * 0.5f + radius
            val ox = max(qx, 0f)
            val oy = max(qy, 0f)
            val len = sqrt(ox * ox + oy * oy)
            val inside = radius - len - min(max(qx, qy), 0f)
            val f = (inside / width).coerceIn(0f, 1f)
            val edge = 1f - f * f * (3f - 2f * f)
            // Same monotone lens profile as LENS_SHADER, including at maximum strength.
            val bend = 0.64f * width * strength * edge
            val nx = if (len > 0.001f) ox / len else if (qx > qy) 1f else 0f
            val ny = if (len > 0.001f) oy / len else if (qy >= qx) 1f else 0f
            val k = (j * SIDE + i) * 2
            points[k] = x
            points[k + 1] = y
            samples[k] = x - sign(dx) * nx * bend
            samples[k + 1] = y - sign(dy) * ny * bend
        }
    }

    fun draw(canvas: Canvas, bounds: Rect, origin: Offset) {
        if (bounds.isEmpty || size.isEmpty()) return
        val scale = max(bounds.width / image.width, bounds.height / image.height)
        transform.setScale(scale, scale)
        transform.postTranslate(bounds.center.x - origin.x - image.width * scale / 2f,
            bounds.center.y - origin.y - image.height * scale / 2f)
        texture.setLocalMatrix(transform)
        canvas.drawVertices(Canvas.VertexMode.TRIANGLES, points.size, points, 0, samples, 0, null, 0,
            indices, 0, indices.size, paint)
    }

    companion object {
        private const val SIDE = 16
        private val indices = ShortArray((SIDE - 1) * (SIDE - 1) * 6).apply {
            var index = 0
            for (y in 0 until SIDE - 1) for (x in 0 until SIDE - 1) {
                val p = y * SIDE + x
                this[index++] = p.toShort()
                this[index++] = (p + 1).toShort()
                this[index++] = (p + SIDE).toShort()
                this[index++] = (p + 1).toShort()
                this[index++] = (p + SIDE + 1).toShort()
                this[index++] = (p + SIDE).toShort()
            }
        }
    }
}
