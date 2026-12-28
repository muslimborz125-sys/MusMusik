package com.musmusik.app

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Bitmap
import android.graphics.RectF
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.widget.TextView

/** The local wash follows the printed lines, including ellipsis and centering.
 * Keep its edge outside the glyphs even when the title takes the entire width. */
internal class SceneLabels(color: Int, opacity: Int, private vararg val labels: TextView) : Drawable() {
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
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        this.color = ThemeUi.withAlpha(color, opacity)
    }

    override fun draw(canvas: Canvas) {
        var left = bounds.width().toFloat()
        var right = 0f
        for (label in labels) {
            val layout = label.layout ?: continue
            val offset = label.left + label.compoundPaddingLeft
            for (i in 0 until layout.lineCount) {
                left = minOf(left, offset + layout.getLineLeft(i))
                right = maxOf(right, offset + layout.getLineRight(i))
            }
        }
        if (right <= left) return
        val extra = (right - left) * .12f + bounds.height() * .1f
        area.set(maxOf(0f, left - extra), 0f, minOf(bounds.right.toFloat(), right + extra), bounds.bottom.toFloat())
        canvas.drawBitmap(mask, null, area, paint)
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

// Scene keys survive material swaps and JSON copies. Only apply a wash to busy areas.
internal fun AppTheme.labelOpacity() = when (backgroundStyle) {
    "scene_f1", "scene_d5", "scene_f6" -> 211
    "scene_b1", "scene_g5" -> 182
    "scene_f2" -> 155
    "scene_e2", "scene_d6", "scene_e3", "scene_g6" -> 165
    else -> if (controlFinish == "pebble") 115 else 0
}
