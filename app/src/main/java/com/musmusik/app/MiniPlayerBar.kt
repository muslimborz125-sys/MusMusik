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
    private var finish = ""
    private var second = 0

    fun style(t: AppTheme) {
        finish = t.controlFinish
        second = ThemeUi.readable(t.accentSecondary, t.surface, 3.0)
        accent = ThemeUi.readable(t.accent, t.surface, 3.0)
        rail = ThemeUi.withAlpha(ThemeUi.readable(t.textPrimary, t.surface, 4.5), 56)
        findViewById<TextView>(R.id.nowPlayingArtist).apply {
            typeface = ThemeUi.typeface(t, false, context)
            setTextColor(ThemeUi.readable(t.textSecondary, t.surface, 5.5))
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
        if (!isShown || windowVisibility != VISIBLE || !PlayerEngine.isPrepared || width <= unit * 30f) return
        val duration = PlayerEngine.duration()
        if (duration > 0) {
            val position = (PlayerEngine.position().toFloat() / duration).coerceIn(0f, 1f)
            val left = unit * 14
            val right = width - left
            val y = height - unit * 5
            val end = left + position * (right-left)
            paint.color = rail
            canvas.drawRoundRect(left, y, right, y + unit * 2, unit, unit, paint)
            paint.color = accent
            when(finish) {
                "sakura","petals","leaf","wood" -> {
                    paint.strokeWidth = unit*1.6f
                    canvas.drawLine(left,y,end,y,paint)
                    var x = left+unit*6
                    while (x+unit*6 < end) {
                        canvas.drawOval(x,y-unit*3,x+unit*6,y,paint)
                        x += unit*14
                    }
                    canvas.drawCircle(end,y,unit*3.3f,paint)
                }
                "obsidian","tunnel","dash","sign" -> {
                    paint.color = second
                    canvas.drawRect(left,y,end,y+2*unit,paint)
                    paint.color = accent
                    canvas.drawRect(end-unit,y-unit*4,end+unit,y+unit*3,paint)
                }
                "pixel","cement","glitch","cashmere","lead" -> {
                    val count = if(finish=="cashmere") 44 else 29
                    val step = (right-left)/count
                    for(i in 0 until count) {
                        val x=left+i*step
                        if(x>=end) break
                        paint.color=if((finish=="pixel" || finish=="lead") && i%3==0) second else accent
                        canvas.drawRect(x,y,minOf(end,x+step-unit),y + unit * 2,paint)
                    }
                }
                else -> {
                    canvas.drawRoundRect(left, y, end, y + unit * 2, unit, unit, paint)
                    when(finish) {
                        "cad","lathe","bakelite" -> {
                            paint.strokeWidth=unit
                            for(i in 0..28) {
                                val x=left+i*(right-left)/28
                                paint.color=if(x<=end) accent else rail
                                canvas.drawLine(x,y,x,y-unit*if(i%4==0) 3 else 1,paint)
                            }
                        }
                        "satellite","pearl","bubble","glaze","crystal","toffee" -> {
                            canvas.drawCircle(end,y,unit*2.7f,paint)
                            paint.color=0xddffffff.toInt()
                            canvas.drawCircle(end-unit*.7f,y-unit,unit*.85f,paint)
                        }
                        "deco","malachite","marble","prism","filigree" -> {
                            paint.color=second
                            canvas.save()
                            canvas.rotate(45f,end,y)
                            canvas.drawRect(end-unit*2.5f,y-unit*2.5f,end+unit*2.5f,y+unit*2.5f,paint)
                            canvas.restore()
                        }
                    }
                }
            }
        }
        if (PlayerEngine.isPlaying()) postInvalidateDelayed(500L)
    }
}

