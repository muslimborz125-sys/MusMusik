package com.musmusik.app

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Bitmap
import android.graphics.RectF
import android.graphics.Rect
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.widget.TextView

/** The local wash follows the printed lines, including ellipsis and centering.
 * Keep its edge outside the glyphs even when the title takes the entire width. */
internal class SceneLabels(color: Int, opacity: Int, private vararg val labels: TextView, private val followLines: Boolean = false) : Drawable() {
    // A single, reusable alpha mask also feathers the short ends of a long line.
    private companion object {
        val mask = Bitmap.createBitmap(96, 48, Bitmap.Config.ALPHA_8).apply {
            val pixels = ByteArray(width * height) { index ->
                val x = index % width
                val y = index / width
                val dx = (minOf(x, width - x - 1) / 9f).coerceAtMost(1f)
                val dy = (minOf(y, height - y - 1) / 10f).coerceAtMost(1f)
                val v = dx * dy
                (v * v * (3f - 2f * v) * 255).toInt().toByte()
            }
            copyPixelsFromBuffer(java.nio.ByteBuffer.wrap(pixels))
        }
    }
    private val area = RectF()
    private val src = Rect()
    private val column = RectF()
    private val feather = 7f * labels.first().resources.displayMetrics.density
    private val strength = opacity
    private var drawableAlpha = 255
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        this.color = ThemeUi.withAlpha(color, opacity)
    }

    // On very high-contrast scenes the fade must stay outside the letters.
    // Stretch just the middle, feathering the ends into the space still available.
    private fun line(canvas: Canvas, left: Float, top: Float, right: Float, bottom: Float) {
        val radius = feather * 3f
        val spread = (bottom - top) * .34f
        area.set(maxOf(0f, left - radius), maxOf(0f, top - spread),
            minOf(bounds.right.toFloat(), right + radius), minOf(bounds.bottom.toFloat(), bottom + spread))
        fun slice(start: Int, end: Int, x: Float, stop: Float) {
            src.set(start, 0, end, mask.height)
            column.set(x, area.top, stop, area.bottom)
            canvas.drawBitmap(mask, src, column, paint)
        }
        slice(0, 10, area.left, left)
        slice(10, mask.width - 10, left, right)
        slice(mask.width - 10, mask.width, right, area.right)
    }

    override fun draw(canvas: Canvas) {
        val tintAlpha = strength * drawableAlpha / 255
        var left = bounds.width().toFloat()
        var right = 0f
        for (label in labels) {
            val layout = label.layout ?: continue
            val offset = label.left + label.compoundPaddingLeft
            for (i in 0 until layout.lineCount) {
                val l = offset + maxOf(0f, layout.getLineLeft(i))
                val r = offset + minOf(layout.width.toFloat(), layout.getLineRight(i))
                if (r <= l) continue
                left = minOf(left, l)
                right = maxOf(right, r)
                if (followLines) {
                    val y = label.top + label.compoundPaddingTop
                    paint.alpha = tintAlpha * 7 / 10
                    line(canvas, l, y + layout.getLineTop(i).toFloat(), r, y + layout.getLineBottom(i).toFloat())
                }
            }
        }
        if (right <= left) return
        if (followLines) paint.alpha = tintAlpha * 2 / 5
        val extra = (right - left) * .12f + bounds.height() * .1f
        area.set(maxOf(0f, left - extra), 0f, minOf(bounds.right.toFloat(), right + extra), bounds.bottom.toFloat())
        canvas.drawBitmap(mask, null, area, paint)
    }

    override fun setAlpha(alpha: Int) {
        drawableAlpha = alpha
        paint.alpha = strength * alpha / 255
        invalidateSelf()
    }
    override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

// Scene keys survive material swaps and JSON copies. Only apply a wash to busy areas.
internal fun AppTheme.labelOpacity() = when (backgroundStyle) {
    "scene_f1", "scene_d5", "scene_f6" -> 211
    "scene_b1" -> 221
    "scene_g5" -> 182
    "scene_f2" -> 183
    "scene_e2", "scene_d6", "scene_e3", "scene_g6" -> 165
    else -> if (controlFinish == "pebble") 115 else 0
}
