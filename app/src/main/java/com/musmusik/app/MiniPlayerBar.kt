package com.musmusik.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.widget.LinearLayout
import android.widget.TextView

/** The progress line is passive. Tapping the bar still opens the full player. */
class MiniPlayerBar @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val unit = resources.displayMetrics.density
    private var accent = 0
    private var rail = 0

    fun style(t: AppTheme) {
        accent = t.accent
        rail = ThemeUi.withAlpha(t.textPrimary, 42)
        findViewById<TextView>(R.id.nowPlayingArtist).apply {
            typeface = ThemeUi.typeface(t, false, context)
            setTextColor(t.textSecondary)
        }
        invalidate()
    }

    fun sync() {
        findViewById<TextView>(R.id.nowPlayingArtist).text =
            PlayerEngine.artist?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Неизвестный исполнитель"
        invalidate()
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (!isShown || windowVisibility != VISIBLE || !PlayerEngine.isPrepared) return
        val duration = PlayerEngine.duration()
        if (duration > 0) {
            val position = (PlayerEngine.position().toFloat() / duration).coerceIn(0f, 1f)
            val left = unit * 14
            val right = width - left
            val y = height - unit * 2
            paint.color = rail
            canvas.drawRoundRect(left, y, right, y + unit * 2, unit, unit, paint)
            paint.color = accent
            canvas.drawRoundRect(left, y, left + position * (right - left), y + unit * 2, unit, unit, paint)
        }
        if (PlayerEngine.isPlaying()) postInvalidateDelayed(500L)
    }
}
