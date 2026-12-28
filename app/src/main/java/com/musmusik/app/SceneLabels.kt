package com.musmusik.app

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.PorterDuff
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.widget.TextView

/** The local wash follows the printed lines, including ellipsis and centering.
 * Keep its edge outside the glyphs even when the title takes the entire width. */
internal class SceneLabels(color: Int, opacity: Int, private vararg val labels: TextView) : Drawable() {
    private val paint = Paint().apply {
        val tint = RadialGradient(0f, 0f, 1f, intArrayOf(
            ThemeUi.withAlpha(color, opacity), ThemeUi.withAlpha(color, opacity),
            ThemeUi.withAlpha(color, opacity / 2), ThemeUi.withAlpha(color, 0)
        ), floatArrayOf(0f, .56f, .79f, 1f), Shader.TileMode.CLAMP)
        val fade = LinearGradient(0f, -.5f, 0f, .5f,
            intArrayOf(0, -1, -1, 0), floatArrayOf(0f, .19f, .81f, 1f), Shader.TileMode.CLAMP)
        shader = ComposeShader(tint, fade, PorterDuff.Mode.DST_IN)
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
        val h = bounds.height().toFloat()
        canvas.save()
        canvas.translate((left + right) * .5f, h * .5f)
        canvas.scale((right - left) * .91f + h * .18f, h)
        canvas.drawCircle(0f, 0f, 1f, paint)
        canvas.restore()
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
