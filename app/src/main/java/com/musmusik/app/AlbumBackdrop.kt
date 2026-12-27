package com.musmusik.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.musmusik.app.ThemeUi.blend
import com.musmusik.app.ThemeUi.withAlpha
import java.util.Random
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Local, reproducible artwork for full-bleed players. A low-resolution album
 * contributes its palette instead of being enlarged until it breaks up.
 * The view owns just one bounded raster, independent of the scene atlas.
 */
internal class AlbumBackdrop {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val bounds = RectF()
    private var raster: Bitmap? = null
    private var palette: AppTheme? = null
    private var seed = 0

    fun clear() { raster = null; palette = null }

    fun draw(c: Canvas, t: AppTheme, album: Bitmap?, key: Int, w: Int, h: Int, limit: Int = 960) {
        val photo = album?.takeUnless { it.isRecycled }
        val field = t.backgroundStyle == AppTheme.BG_MESH && t.dynamicCover
        if (photo != null && !field && min(photo.width, photo.height) >= min(w, h) / 4) {
            clear()
            SceneArt.drawPhoto(c, photo, w.toFloat(), h.toFloat(), t)
            return
        }
        val scale = min(1f, limit.toFloat() / max(w, h))
        val rw = max(1, (w * scale).toInt())
        val rh = max(1, (h * scale).toInt())
        val last = raster
        val image = if (last == null || last.width != rw || last.height != rh || key != seed || palette != t) {
            val next = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
            render(Canvas(next), t, key, rw.toFloat(), rh.toFloat())
            palette = t
            seed = key
            raster = next
            next
        } else last
        bounds.set(0f, 0f, w.toFloat(), h.toFloat())
        c.drawBitmap(image, null, bounds, paint)
    }

    private fun render(c: Canvas, t: AppTheme, key: Int, w: Float, h: Float) {
        val rng = Random(key * 1559L + t.backgroundStyle.hashCode())
        val mono = t.backgroundStyle == AppTheme.BG_BLACK
        val stone = t.backgroundStyle == AppTheme.BG_MONOLITH
        val first = if (mono) Color.WHITE else t.accent
        val second = if (mono) 0xff828282.toInt() else t.accentSecondary
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        c.drawColor(t.background)
        if(t.controlFinish=="pigment" && t.backgroundStyle==AppTheme.BG_MESH) {
            // Reserve a quiet base for the metadata. Album colours come from the resolved theme.
            val cx=w*(.21f+.43f*rng.nextFloat())
            val cy=h*(.23f+.16f*rng.nextFloat())
            c.save()
            c.rotate(-14f+rng.nextFloat()*28f,cx,cy)
            p.color=blend(0xff143ddb.toInt(),second,.47f)
            c.drawRect(-w,-h,w*2,h*.67f,p)
            p.color=blend(0xffff492e.toInt(),first,.62f)
            c.drawCircle(cx,cy,w*.57f,p)
            p.color=withAlpha(0xffffcb82.toInt(),210)
            c.drawRect(cx-w*.08f,cy-w*.39f,w*1.35f,cy+w*.16f,p)
            p.color=withAlpha(0xff0f1b94.toInt(),191)
            c.drawCircle(cx+w*.47f,cy+w*.18f,w*.34f,p)
            c.restore()
            p.shader=LinearGradient(0f,h*.34f,0f,h*.62f,withAlpha(t.background,0),t.background,Shader.TileMode.CLAMP)
            c.drawRect(0f,0f,w,h,p)
            SceneArt.shade(c,t,w,h,p)
            return
        }
        for (i in 0..4) {
            val x = rng.nextFloat() * w
            val y = h * (.12f + rng.nextFloat() * .46f)
            val color = if (i % 2 == 0) first else second
            p.shader = RadialGradient(x, y, w * (.5f + rng.nextFloat() * .46f),
                withAlpha(color, if (stone || mono) 72 else 162), withAlpha(color, 0), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p)
        }
        c.save()
        val tilt = rng.nextFloat() * 46f - 23f
        c.rotate(tilt, w * .5f, h * .38f)
        if (stone) {
            for (i in -1..6) {
                val x = w * i * .235f
                val y = h * (.19f + rng.nextFloat() * .28f)
                p.shader = LinearGradient(x, y, x + w * .2f, y + h * .13f, blend(t.surface, second, .36f),
                    t.backgroundEnd, Shader.TileMode.CLAMP)
                c.drawRect(x, y, x + w * .225f, h * 1.25f, p)
                p.shader = null
                p.color = withAlpha(first, 136)
                c.drawLine(x, y, x + w * .225f, y, p)
            }
        } else {
            val path = Path()
            val peak = rng.nextFloat() * .38f
            val phase = rng.nextFloat() * 6.28f
            for (i in 0..63) {
                val f = i / 63f
                val y = h * (.18f + f * .42f)
                path.rewind()
                path.moveTo(-w * .7f, y)
                path.cubicTo(w * (.03f + peak), y - h * .42f * sin(f * 3f + phase),
                    w * (.9f - peak), y + h * .36f * sin(f * 4f + phase), w * 1.65f, y - h * .08f)
                p.shader = LinearGradient(0f, y, w, y,
                    intArrayOf(withAlpha(second, 30), withAlpha(blend(first, second, f), if (mono) 195 else 235),
                        withAlpha(t.textPrimary, 104), withAlpha(first, 45)),
                    floatArrayOf(0f, .32f, .63f, 1f), Shader.TileMode.CLAMP)
                p.style = Paint.Style.STROKE
                p.strokeWidth = w * if (mono) .0026f else .008f
                c.drawPath(path, p)
            }
        }
        c.restore()
        SceneArt.shade(c, t, w, h, p)
    }
}
