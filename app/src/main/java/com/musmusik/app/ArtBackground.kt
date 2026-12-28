package com.musmusik.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.util.LruCache
import android.view.View
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Bounded, shared cache for the procedural art, offline WebP scenes and user photos.
 */
object ArtRenderer {
    // Size is measured in kilobytes, not entries, so memory stays bounded.
    private val cache = object : LruCache<String, Bitmap>(12 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.byteCount / 1024).coerceAtLeast(1)
    }
    private val imageCache = object : LruCache<String, Bitmap>(4 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.byteCount / 1024).coerceAtLeast(1)
    }

    fun clearCache() {
        SceneArt.clear()
        cache.evictAll()
        imageCache.evictAll()
    }

    fun getBitmap(context: Context?, theme: AppTheme, w: Int, h: Int): Bitmap {
        val scale = min(1f, 1600f / max(w, h).coerceAtLeast(1))
        val width = (w * scale).toInt().coerceAtLeast(1)
        val height = (h * scale).toInt().coerceAtLeast(1)
        val key = buildString {
            append(context != null).append('|').append(theme.id).append('|').append(theme.backgroundStyle).append('|')
            append(theme.texture).append('|').append(theme.textureStrength).append('|').append(theme.decoration).append('|')
            append(theme.background).append('|').append(theme.backgroundEnd).append('|')
            append(theme.surface).append('|').append(theme.accent).append('|')
            append(theme.accentSecondary).append('|').append(theme.playing).append('|')
            append(theme.playerLayout).append('|').append(theme.controlsPosition).append('|')
            append(theme.textPrimary).append('|').append(theme.darken).append('|')
            append(theme.imageUri.hashCode()).append('|').append(theme.imageBlur).append('|').append(theme.imageOpacity).append('|')
            append(theme.showDecorations).append('|').append(width).append('x').append(height)
        }
        cache.get(key)?.let { if (!it.isRecycled) return it }
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        render(canvas, theme, width.toFloat(), height.toFloat(), context)
        cache.put(key, bmp)
        return bmp
    }

    fun render(canvas: Canvas, theme: AppTheme, w: Float, h: Float, context: Context? = null) {
        if (w <= 0f || h <= 0f) return
        canvas.save()
        canvas.clipRect(0f, 0f, w, h)
        val imageDrawn = if (theme.imageUri.isNotBlank() && context != null) {
            drawUserImage(canvas, context, theme, w, h)
        } else false
        val isScene = !imageDrawn && context != null && SceneArt.paint(canvas, context, theme, w, h)
        if (!imageDrawn) {
            if (!isScene) drawBase(canvas, theme, w, h)
        } else {
            // Blend a tinted gradient over the photo so the theme stays cohesive.
            val p = Paint()
            p.shader = LinearGradient(
                0f, 0f, 0f, h,
                intArrayOf(withAlpha(theme.background, 110), withAlpha(theme.backgroundEnd, 185)),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, p)
        }
        if (theme.imageOpacity < 100) {
            val a = ((100 - theme.imageOpacity) * 2.55f + .5f).toInt().coerceIn(0, 255)
            val wash = Paint()
            wash.shader = LinearGradient(0f, 0f, 0f, h, withAlpha(theme.background, a),
                withAlpha(theme.backgroundEnd, a), Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, h, wash)
        }
        drawTexture(canvas, theme, w, h)
        if (theme.showDecorations) drawDecoration(canvas, theme, w, h)
        if (theme.darken > 0f) {
            canvas.drawColor(Color.argb((theme.darken * 255).toInt().coerceIn(0, 230), 0, 0, 0))
        }
        if (isScene || theme.isStandard || ThemeCustomization.luminance(theme.textPrimary) < .48) {
            canvas.restore()
            return
        }
        // Soft readability scrim + vignette.
        val scrim = Paint()
        scrim.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(Color.argb(70, 0, 0, 0), Color.TRANSPARENT, Color.argb(105, 0, 0, 0)),
            floatArrayOf(0f, 0.42f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, scrim)
        val vig = Paint()
        vig.shader = RadialGradient(
            w * 0.5f, h * 0.42f, max(w, h) * 0.78f,
            intArrayOf(Color.TRANSPARENT, Color.argb(95, 0, 0, 0)), null, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, vig)
        canvas.restore()
    }

    private fun drawUserImage(canvas: Canvas, context: Context, theme: AppTheme, w: Float, h: Float): Boolean {
        return try {
            val uri = Uri.parse(theme.imageUri)
            val blur = theme.imageBlur.coerceIn(0f, 40f)
            val key = theme.imageUri + "|" + blur
            var bmp = imageCache.get(key)
            if (bmp == null || bmp.isRecycled) {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                opts.inJustDecodeBounds = false
                opts.inSampleSize = 1
                while (max(opts.outWidth, opts.outHeight) / opts.inSampleSize > 1800) opts.inSampleSize *= 2
                bmp = context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, opts)
                } ?: return false
                if (blur > 0.5f) {
                    bmp = fastBlur(bmp, blur)
                }
                imageCache.put(key, bmp)
            }
            val scale = max(w / bmp.width, h / bmp.height)
            val dw = bmp.width * scale
            val dh = bmp.height * scale
            val left = (w - dw) / 2f
            val top = (h - dh) / 2f
            val p = Paint(Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(bmp, null, RectF(left, top, left + dw, top + dh), p)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun fastBlur(source: Bitmap, radius: Float): Bitmap {
        val scale = 1f / (1f + radius * .62f)
        val sw = (source.width * scale).toInt().coerceAtLeast(2)
        val sh = (source.height * scale).toInt().coerceAtLeast(2)
        return Bitmap.createScaledBitmap(source, sw, sh, true)
    }

    private fun drawBase(c: Canvas, t: AppTheme, w: Float, h: Float) {
        when (t.backgroundStyle) {
            "neutral" -> fillV(c,t.background,t.backgroundEnd,w,h)
            "silver_lines" -> AlbumBackdrop().draw(c, t.copy(backgroundStyle = AppTheme.BG_BLACK), null, 73, w.toInt(), h.toInt())
            "vaults" -> Cathedral.background(c, t, w, h)
            AppTheme.BG_MESH -> drawMesh(c, t, w, h)
            AppTheme.BG_NEBULA -> drawNebula(c, t, w, h)
            AppTheme.BG_STARS -> drawStarsBg(c, t, w, h)
            AppTheme.BG_AURORA -> drawAurora(c, t, w, h)
            AppTheme.BG_MARBLE -> drawMarble(c, t, w, h)
            AppTheme.BG_DECO -> drawDeco(c, t, w, h)
            AppTheme.BG_INK -> drawInk(c, t, w, h)
            AppTheme.BG_SAKURA -> drawSakura(c, t, w, h)
            AppTheme.BG_FOREST -> drawForest(c, t, w, h)
            AppTheme.BG_OCEAN -> drawOcean(c, t, w, h)
            AppTheme.BG_RAIN -> drawRainBg(c, t, w, h)
            AppTheme.BG_NEON_CITY -> drawNeonCity(c, t, w, h)
            AppTheme.BG_VINYL -> drawVinylBg(c, t, w, h)
            AppTheme.BG_FILM -> drawFilm(c, t, w, h)
            AppTheme.BG_BLUEPRINT -> drawBlueprint(c, t, w, h)
            AppTheme.BG_CONCRETE -> drawConcrete(c, t, w, h)
            AppTheme.BG_LIBRARY -> drawLibrary(c, t, w, h)
            AppTheme.BG_PAPER -> drawPaper(c, t, w, h)
            AppTheme.BG_LIQUID -> drawLiquid(c, t, w, h)
            AppTheme.BG_SYNTH -> drawSynth(c, t, w, h)
            AppTheme.BG_PIXEL -> drawPixel(c, t, w, h)
            AppTheme.BG_GOTHIC -> drawGothic(c, t, w, h)
            AppTheme.BG_OIL -> drawOil(c, t, w, h)
            AppTheme.BG_WATERCOLOR -> drawWatercolor(c, t, w, h)
            AppTheme.BG_DESERT -> drawDesert(c, t, w, h)
            AppTheme.BG_SNOW -> drawSnow(c, t, w, h)
            AppTheme.BG_CASSETTE -> drawCassetteBg(c, t, w, h)
            AppTheme.BG_STUDIO -> drawStudio(c, t, w, h)
            AppTheme.BG_BAROQUE -> drawBaroque(c, t, w, h)
            AppTheme.BG_ZEN -> drawZen(c, t, w, h)
            AppTheme.BG_COSMOS -> drawCosmos(c, t, w, h)
            AppTheme.BG_FIRE -> drawFire(c, t, w, h)
            AppTheme.BG_CANDY -> drawCandy(c, t, w, h)
            AppTheme.BG_SWISS -> drawSwiss(c, t, w, h)
            AppTheme.BG_BLACK -> drawBlack(c, t, w, h)
            AppTheme.BG_HOLO -> drawHolo(c, t, w, h)
            AppTheme.BG_CERAMIC -> drawCeramic(c, t, w, h)
            AppTheme.BG_WOOD -> drawWood(c, t, w, h)
            AppTheme.BG_TEXTILE -> drawTextile(c, t, w, h)
            AppTheme.BG_CHROME -> drawChrome(c, t, w, h)
            AppTheme.BG_STAINED -> drawStained(c, t, w, h)
            AppTheme.BG_BOTANICAL -> drawBotanical(c, t, w, h)
            AppTheme.BG_MONOLITH -> drawMonolith(c, t, w, h)
            AppTheme.BG_GEOMETRIC -> drawGeometric(c, t, w, h)
            AppTheme.BG_NOISE -> drawNoiseBg(c, t, w, h)
            else -> drawGradientBg(c, t, w, h)
        }
    }

    // ───────────────────────── helpers ─────────────────────────
    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    private fun blend(a: Int, b: Int, r: Float): Int {
        val f = r.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(a) + (Color.red(b) - Color.red(a)) * f).toInt().coerceIn(0, 255),
            (Color.green(a) + (Color.green(b) - Color.green(a)) * f).toInt().coerceIn(0, 255),
            (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f).toInt().coerceIn(0, 255)
        )
    }

    private fun seedOf(t: AppTheme): Long = (t.id.hashCode() * 31L + t.backgroundStyle.hashCode()).toLong()

    private fun fillV(c: Canvas, top: Int, bottom: Int, w: Float, h: Float) {
        val p = Paint()
        p.shader = LinearGradient(0f, 0f, 0f, h, top, bottom, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
    }

    private fun fillDiag(c: Canvas, a: Int, b: Int, w: Float, h: Float) {
        val p = Paint()
        p.shader = LinearGradient(0f, 0f, w, h, a, b, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
    }

    private fun blob(c: Canvas, cx: Float, cy: Float, r: Float, color: Int, alpha: Int, edge: Int = 0) {
        if (r <= 0f) return
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(
            cx, cy, r,
            intArrayOf(withAlpha(color, alpha), withAlpha(color, (alpha * 0.45f).toInt()), withAlpha(color, edge)),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
        c.drawCircle(cx, cy, r, p)
    }

    private fun stars(c: Canvas, w: Float, h: Float, count: Int, seed: Long, color: Int, maxR: Float = 1.8f) {
        val rnd = Random(seed)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until count) {
            val x = rnd.nextFloat() * w
            val y = rnd.nextFloat() * h
            val r = 0.4f + rnd.nextFloat() * maxR
            p.color = withAlpha(color, 80 + rnd.nextInt(170))
            c.drawCircle(x, y, r, p)
        }
    }

    private fun grain(c: Canvas, w: Float, h: Float, seed: Long, count: Int, color: Int, alphaMax: Int) {
        val rnd = Random(seed)
        val p = Paint()
        for (i in 0 until count) {
            val x = rnd.nextFloat() * w
            val y = rnd.nextFloat() * h
            val r = 0.5f + rnd.nextFloat() * 1.2f
            p.color = withAlpha(color, rnd.nextInt(alphaMax).coerceAtLeast(4))
            c.drawCircle(x, y, r, p)
        }
    }

    private fun drawGradientBg(c: Canvas, t: AppTheme, w: Float, h: Float) {
        if (t.isStandard) {
            fillV(c, t.background, t.backgroundEnd, w, h)
            return
        }
        fillDiag(c, blend(t.background, t.accent, 0.12f), t.backgroundEnd, w, h)
        blob(c, w * 0.82f, h * 0.12f, w * 0.7f, t.accent, 55)
        blob(c, w * 0.1f, h * 0.85f, w * 0.6f, t.accentSecondary, 40)
    }

    private fun drawMesh(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        blob(c, w * 0.18f, h * 0.18f, w * 0.72f, t.accent, 125)
        blob(c, w * 0.86f, h * 0.28f, w * 0.62f, t.accentSecondary, 105)
        blob(c, w * 0.52f, h * 0.78f, w * 0.85f, t.playing, 85)
        blob(c, w * 0.05f, h * 0.62f, w * 0.5f, blend(t.accent, t.background, 0.4f), 110)
    }

    private fun drawNebula(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        blob(c, w * 0.25f, h * 0.32f, w * 0.75f, t.accent, 115)
        blob(c, w * 0.75f, h * 0.24f, w * 0.65f, t.accentSecondary, 105)
        blob(c, w * 0.55f, h * 0.62f, w * 0.8f, t.playing, 85)
        blob(c, w * 0.12f, h * 0.72f, w * 0.5f, blend(t.accent, t.background, 0.35f), 120)
        stars(c, w, h, (w * h / 5200f).toInt().coerceIn(40, 260), seedOf(t), 0xFFFFFFFF.toInt())
        blob(c, w * 0.62f, h * 0.34f, w * 0.12f, 0xFFFFFFFF.toInt(), 45)
    }

    private fun drawStarsBg(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        blob(c, w * 0.3f, h * 0.25f, w * 0.6f, t.accent, 45)
        blob(c, w * 0.8f, h * 0.7f, w * 0.55f, t.accentSecondary, 35)
        stars(c, w, h, (w * h / 3800f).toInt().coerceIn(60, 340), seedOf(t), 0xFFFFFFFF.toInt(), 2.1f)
        // a few bright flares
        val rnd = Random(seedOf(t) + 7)
        for (i in 0 until 6) {
            val x = rnd.nextFloat() * w
            val y = rnd.nextFloat() * h
            blob(c, x, y, 26f, t.playing, 90)
        }
    }

    private fun drawAurora(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        val rnd = Random(seedOf(t))
        for (i in 0 until 7) {
            val path = Path()
            val yBase = h * (0.12f + i * 0.09f)
            path.moveTo(-w * 0.1f, yBase)
            var x = -w * 0.1f
            while (x < w * 1.1f) {
                val y = yBase + sin((x / w) * (2.2f + i * 0.4f) + i) * h * 0.07f
                path.lineTo(x, y)
                x += w / 22f
            }
            val col = if (i % 2 == 0) t.accent else t.accentSecondary
            p.color = withAlpha(col, 30 + rnd.nextInt(40))
            p.strokeWidth = h * (0.05f + rnd.nextFloat() * 0.07f)
            p.maskFilter = BlurMaskFilter(h * 0.035f, BlurMaskFilter.Blur.NORMAL)
            c.drawPath(path, p)
        }
        p.maskFilter = null
        stars(c, w, h, 70, seedOf(t) + 3, 0xFFFFFFFF.toInt(), 1.3f)
        blob(c, w * 0.8f, h * 0.85f, w * 0.5f, t.accent, 55)
    }

    private fun drawMarble(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillDiag(c, blend(t.background, 0xFFFFFFFF.toInt(), 0.10f), t.backgroundEnd, w, h)
        val rnd = Random(seedOf(t))
        val vein = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        for (i in 0 until 12) {
            val path = Path()
            var x = -w * 0.2f + rnd.nextFloat() * w * 0.4f
            var y = rnd.nextFloat() * h
            path.moveTo(x, y)
            val steps = 7
            for (s in 0 until steps) {
                val nx = x + w / steps * (0.9f + rnd.nextFloat() * 0.5f)
                val ny = y + (rnd.nextFloat() - 0.5f) * h * 0.22f
                val cx = (x + nx) / 2f + (rnd.nextFloat() - 0.5f) * w * 0.15f
                val cy = (y + ny) / 2f
                path.quadTo(cx, cy, nx, ny)
                x = nx; y = ny
            }
            vein.color = withAlpha(if (i % 3 == 0) t.accent else blend(t.textPrimary, t.background, 0.35f),
                if (i % 3 == 0) 55 + rnd.nextInt(55) else 22 + rnd.nextInt(35))
            vein.strokeWidth = 0.8f + rnd.nextFloat() * 3.2f
            if (i % 4 == 0) vein.maskFilter = BlurMaskFilter(5f, BlurMaskFilter.Blur.NORMAL) else vein.maskFilter = null
            c.drawPath(path, vein)
        }
        vein.maskFilter = null
        blob(c, w * 0.8f, h * 0.15f, w * 0.5f, 0xFFFFFFFF.toInt(), 35)
    }

    private fun drawDeco(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        blob(c, w * 0.5f, h * 0.34f, w * 0.85f, t.accent, 38)
        val gold = t.accent
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = withAlpha(gold, 150)
            strokeWidth = max(1.2f, w * 0.004f)
        }
        val cx = w * 0.5f
        val cy = h * 0.22f
        // sunburst fan
        for (i in 0..24) {
            val a = PI * (0.12 + i * 0.76 / 24.0)
            val x2 = cx + cos(a).toFloat() * w * 1.2f
            val y2 = cy + sin(a).toFloat() * h * 0.9f
            line.color = withAlpha(gold, 28 + (i % 2) * 22)
            line.strokeWidth = if (i % 2 == 0) w * 0.004f else w * 0.002f
            c.drawLine(cx, cy, x2, y2, line)
        }
        // concentric arcs
        for (r in 1..4) {
            line.color = withAlpha(gold, 110 - r * 15)
            line.strokeWidth = max(1f, w * 0.003f)
            c.drawCircle(cx, cy, w * 0.16f * r, line)
        }
        // chevron steps
        val step = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = withAlpha(gold, 85)
            strokeWidth = max(1.2f, w * 0.004f)
        }
        for (i in 0..6) {
            val y = h * 0.62f + i * h * 0.05f
            val path = Path()
            path.moveTo(-w * 0.1f, y)
            path.lineTo(cx, y - h * 0.06f)
            path.lineTo(w * 1.1f, y)
            c.drawPath(path, step)
        }
        // corner ornaments
        val corner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = withAlpha(gold, 190)
            strokeWidth = max(1.5f, w * 0.005f)
        }
        val m = w * 0.06f
        val arm = w * 0.16f
        for ((sx, sy) in listOf(1f to 1f, -1f to 1f, 1f to -1f, -1f to -1f)) {
            val ox = if (sx > 0) m else w - m
            val oy = if (sy > 0) m else h - m
            c.drawLine(ox, oy, ox + sx * arm, oy, corner)
            c.drawLine(ox, oy, ox, oy + sy * arm, corner)
            c.drawCircle(ox + sx * arm * 0.35f, oy + sy * arm * 0.35f, arm * 0.12f, corner)
        }
        // gold dust
        grain(c, w, h, seedOf(t), 180, gold, 70)
    }

    private fun drawInk(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        val ink = t.textPrimary
        val rnd = Random(seedOf(t))
        // dark ink washes
        for (i in 0 until 8) {
            blob(c, rnd.nextFloat() * w, h * (0.35f + rnd.nextFloat() * 0.6f),
                w * (0.18f + rnd.nextFloat() * 0.35f), ink, 16 + rnd.nextInt(30))
        }
        // red sun
        blob(c, w * 0.72f, h * 0.2f, w * 0.15f, t.accent, 200, 160)
        // mountain silhouettes
        val mount = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(ink, 150) }
        val path = Path()
        path.moveTo(0f, h)
        path.lineTo(0f, h * 0.78f)
        path.lineTo(w * 0.18f, h * 0.62f)
        path.lineTo(w * 0.34f, h * 0.76f)
        path.lineTo(w * 0.52f, h * 0.55f)
        path.lineTo(w * 0.72f, h * 0.78f)
        path.lineTo(w * 0.88f, h * 0.66f)
        path.lineTo(w, h * 0.78f)
        path.lineTo(w, h)
        path.close()
        c.drawPath(path, mount)
        val mist = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 5) {
            mist.color = withAlpha(t.background, 55 + i * 10)
            c.drawOval(RectF(-w * 0.1f, h * (0.5f + i * 0.1f), w * 1.1f, h * (0.62f + i * 0.1f)), mist)
        }
        // brush circle
        val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = withAlpha(t.accent, 130)
            strokeWidth = w * 0.014f
            strokeCap = Paint.Cap.ROUND
            maskFilter = BlurMaskFilter(2f, BlurMaskFilter.Blur.NORMAL)
        }
        c.drawArc(RectF(w * 0.10f, h * 0.12f, w * 0.34f, h * 0.34f), 30f, 310f, false, brush)
    }

    private fun drawSakura(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        blob(c, w * 0.78f, h * 0.18f, w * 0.6f, t.accent, 45)
        blob(c, w * 0.15f, h * 0.78f, w * 0.55f, t.accentSecondary, 50)
        // branch
        val branch = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = withAlpha(blend(t.textPrimary, t.background, 0.45f), 120)
            strokeWidth = max(2f, w * 0.009f)
            strokeCap = Paint.Cap.ROUND
        }
        val bpath = Path().apply {
            moveTo(w * 1.05f, -h * 0.02f)
            cubicTo(w * 0.78f, h * 0.10f, w * 0.72f, h * 0.20f, w * 0.52f, h * 0.26f)
            cubicTo(w * 0.36f, h * 0.31f, w * 0.30f, h * 0.42f, w * 0.12f, h * 0.46f)
        }
        c.drawPath(bpath, branch)
        val petal = Paint(Paint.ANTI_ALIAS_FLAG)
        val rnd = Random(seedOf(t))
        for (i in 0 until 34) {
            val x = rnd.nextFloat() * w
            val y = rnd.nextFloat() * h
            val r = w * (0.012f + rnd.nextFloat() * 0.022f)
            petal.color = withAlpha(if (i % 3 == 0) t.accent else t.accentSecondary, 120 + rnd.nextInt(90))
            c.save()
            c.translate(x, y)
            c.rotate(rnd.nextFloat() * 360f)
            c.drawOval(RectF(-r, -r * 0.55f, r, r * 0.55f), petal)
            c.restore()
        }
        // soft sun
        blob(c, w * 0.2f, h * 0.16f, w * 0.2f, 0xFFFFFFFF.toInt(), 90)
    }

    private fun drawForest(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        blob(c, w * 0.68f, h * 0.16f, w * 0.5f, t.accent, 70)
        // mist
        val mist = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 4) {
            mist.color = withAlpha(t.accentSecondary, 18 + i * 7)
            c.drawOval(RectF(-w * 0.2f, h * (0.25f + i * 0.12f), w * 1.2f, h * (0.38f + i * 0.12f)), mist)
        }
        // layered pines
        val rnd = Random(seedOf(t))
        for (layer in 0 until 3) {
            val baseY = h * (0.70f + layer * 0.12f)
            val col = blend(t.backgroundEnd, t.background, 0.25f + layer * 0.28f)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(col, 210) }
            var x = -w * 0.05f
            while (x < w * 1.05f) {
                val treeH = h * (0.22f + rnd.nextFloat() * 0.18f)
                val treeW = w * (0.05f + rnd.nextFloat() * 0.05f)
                val path = Path()
                path.moveTo(x, baseY)
                path.lineTo(x + treeW * 0.5f, baseY - treeH)
                path.lineTo(x + treeW, baseY)
                path.close()
                c.drawPath(path, p)
                // second tier
                val path2 = Path()
                path2.moveTo(x - treeW * 0.1f, baseY - treeH * 0.35f)
                path2.lineTo(x + treeW * 0.5f, baseY - treeH * 1.05f)
                path2.lineTo(x + treeW * 1.1f, baseY - treeH * 0.35f)
                path2.close()
                c.drawPath(path2, p)
                x += treeW * 0.85f
            }
        }
        // light rays
        val ray = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 5) {
            ray.color = withAlpha(t.accent, 16)
            val path = Path()
            path.moveTo(w * 0.72f, h * 0.08f)
            path.lineTo(w * (0.30f + i * 0.10f), h)
            path.lineTo(w * (0.38f + i * 0.10f), h)
            path.close()
            c.drawPath(path, ray)
        }
    }

    private fun drawOcean(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        blob(c, w * 0.74f, h * 0.16f, w * 0.24f, 0xFFFFFFFF.toInt(), 75)
        blob(c, w * 0.74f, h * 0.16f, w * 0.5f, t.accent, 65)
        val rnd = Random(seedOf(t))
        for (layer in 0 until 5) {
            val base = h * (0.48f + layer * 0.10f)
            val path = Path()
            path.moveTo(-w * 0.05f, h)
            path.lineTo(-w * 0.05f, base)
            var x = -w * 0.05f
            while (x <= w * 1.05f) {
                val y = base + sin(x / w * (3.5f + layer) + layer * 1.3f) * h * 0.025f
                path.lineTo(x, y)
                x += w / 30f
            }
            path.lineTo(w * 1.05f, h)
            path.close()
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.shader = LinearGradient(0f, base, 0f, h,
                blend(t.backgroundEnd, t.accent, 0.12f + layer * 0.08f),
                blend(t.background, t.backgroundEnd, 0.35f), Shader.TileMode.CLAMP)
            p.color = withAlpha(p.color, 255)
            c.drawPath(path, p)
            // crest highlights
            val crest = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = withAlpha(t.accent, 45 + layer * 12)
                strokeWidth = max(1f, w * 0.003f)
            }
            c.drawPath(path, crest)
            if (layer == 0) {
                // moon path reflection
                for (i in 0 until 8) {
                    val y = base + i * h * 0.035f
                    val half = w * (0.08f - i * 0.006f) * (0.7f + rnd.nextFloat() * 0.6f)
                    c.drawLine(w * 0.74f - half, y, w * 0.74f + half, y,
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = withAlpha(0xFFFFFFFF.toInt(), 45 - i * 4)
                            strokeWidth = max(1.5f, w * 0.004f)
                        })
                }
            }
        }
    }

    private fun drawRainBg(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        // bokeh city lights
        val rnd = Random(seedOf(t))
        for (i in 0 until 16) {
            val col = if (i % 2 == 0) t.accent else t.accentSecondary
            blob(c, rnd.nextFloat() * w, h * (0.25f + rnd.nextFloat() * 0.55f),
                w * (0.05f + rnd.nextFloat() * 0.14f), col, 30 + rnd.nextInt(50))
        }
        // wet street reflection
        val street = Paint()
        street.shader = LinearGradient(0f, h * 0.68f, 0f, h,
            intArrayOf(Color.TRANSPARENT, withAlpha(t.background, 220)), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, h * 0.68f, w, h, street)
        // rain streaks
        val rain = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = max(1f, w * 0.0022f)
            strokeCap = Paint.Cap.ROUND
        }
        for (i in 0 until 150) {
            val x = rnd.nextFloat() * w
            val y = rnd.nextFloat() * h
            val len = h * (0.02f + rnd.nextFloat() * 0.05f)
            rain.color = withAlpha(0xFFFFFFFF.toInt(), 18 + rnd.nextInt(55))
            c.drawLine(x, y, x - len * 0.16f, y + len, rain)
        }
        // reflections
        for (i in 0 until 8) {
            val x = rnd.nextFloat() * w
            val col = if (i % 2 == 0) t.accent else t.accentSecondary
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.shader = LinearGradient(x, h * 0.75f, x, h, withAlpha(col, 60), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            c.drawRect(x - w * 0.015f, h * 0.75f, x + w * 0.015f, h, p)
        }
    }

    private fun drawNeonCity(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        blob(c, w * 0.5f, h * 0.55f, w * 0.75f, t.accent, 75)
        blob(c, w * 0.82f, h * 0.30f, w * 0.45f, t.accentSecondary, 60)
        val rnd = Random(seedOf(t))
        // skyline in two layers
        for (layer in 0 until 2) {
            val base = h * (0.78f + layer * 0.08f)
            val col = blend(t.background, t.backgroundEnd, 0.35f + layer * 0.2f)
            var x = -w * 0.02f
            while (x < w * 1.02f) {
                val bw = w * (0.06f + rnd.nextFloat() * 0.08f)
                val bh = h * (0.12f + rnd.nextFloat() * 0.28f) * (1f - layer * 0.15f)
                val p = Paint().apply { color = withAlpha(col, 245) }
                c.drawRect(x, base - bh, x + bw, base, p)
                // windows
                val wc = if (rnd.nextBoolean()) t.accent else t.accentSecondary
                val win = Paint().apply { color = withAlpha(wc, 110 + rnd.nextInt(100)) }
                val rows = (bh / (h * 0.035f)).toInt().coerceAtMost(10)
                val cols = 3
                for (r in 0 until rows) {
                    for (cc in 0 until cols) {
                        if (rnd.nextFloat() > 0.45f) continue
                        val wx = x + bw * (0.15f + cc * 0.28f)
                        val wy = base - bh + h * 0.02f + r * h * 0.032f
                        c.drawRect(wx, wy, wx + bw * 0.12f, wy + h * 0.012f, win)
                    }
                }
                // neon roofline
                val roof = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = withAlpha(if (rnd.nextBoolean()) t.accent else t.accentSecondary, 150)
                    strokeWidth = max(1.5f, w * 0.004f)
                    maskFilter = BlurMaskFilter(3f, BlurMaskFilter.Blur.NORMAL)
                }
                c.drawLine(x, base - bh, x + bw, base - bh, roof)
                x += bw + w * 0.012f
            }
        }
        // wet reflection
        val refl = Paint()
        refl.shader = LinearGradient(0f, h * 0.86f, 0f, h,
            intArrayOf(Color.TRANSPARENT, withAlpha(t.accent, 40)), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, h * 0.86f, w, h, refl)
    }

    private fun drawVinylBg(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillDiag(c, blend(t.background, t.accent, 0.10f), t.backgroundEnd, w, h)
        blob(c, w * 0.25f, h * 0.12f, w * 0.65f, t.accent, 60)
        val cx = w * 0.85f
        val cy = h * 0.25f
        val groove = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        for (i in 1..18) {
            groove.color = withAlpha(0xFF000000.toInt(), 60 + (i % 3) * 18)
            groove.strokeWidth = 1.2f
            c.drawCircle(cx, cy, w * 0.10f + i * w * 0.035f, groove)
            if (i % 4 == 0) {
                groove.color = withAlpha(t.accent, 32)
                c.drawCircle(cx, cy, w * 0.10f + i * w * 0.035f, groove)
            }
        }
        val rnd = Random(seedOf(t))
        grain(c, w, h, seedOf(t), 420, 0xFF000000.toInt(), 60)
        // warm dust specks
        for (i in 0 until 60) {
            c.drawCircle(rnd.nextFloat() * w, rnd.nextFloat() * h, 1f + rnd.nextFloat() * 1.5f,
                Paint().apply { color = withAlpha(t.accent, 30 + rnd.nextInt(50)) })
        }
    }

    private fun drawFilm(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        blob(c, w * 0.5f, h * 0.35f, w * 0.75f, blend(t.accent, t.background, 0.55f), 110)
        blob(c, w * 0.2f, h * 0.7f, w * 0.5f, blend(t.accentSecondary, t.background, 0.65f), 70)
        val rnd = Random(seedOf(t))
        // scratches
        val sc = Paint().apply { strokeWidth = 1f }
        for (i in 0 until 14) {
            val x = rnd.nextFloat() * w
            sc.color = withAlpha(0xFFF4E8D4.toInt(), 12 + rnd.nextInt(30))
            c.drawLine(x, 0f, x + (rnd.nextFloat() - 0.5f) * w * 0.03f, h, sc)
        }
        // dust
        grain(c, w, h, seedOf(t), 260, 0xFFF4E8D4.toInt(), 55)
        // letterbox / sprocket hints
        val bar = Paint().apply { color = withAlpha(0xFF000000.toInt(), 95) }
        c.drawRect(0f, 0f, w, h * 0.045f, bar)
        c.drawRect(0f, h * 0.955f, w, h, bar)
        val hole = Paint().apply { color = withAlpha(0xFF000000.toInt(), 70) }
        for (i in 0 until 10) {
            val x = w * (0.05f + i * 0.1f)
            c.drawRoundRect(x, h * 0.012f, x + w * 0.035f, h * 0.032f, 4f, 4f, hole)
            c.drawRoundRect(x, h * 0.968f, x + w * 0.035f, h * 0.988f, 4f, 4f, hole)
        }
    }

    private fun drawBlueprint(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        val grid = Paint().apply { color = withAlpha(0xFFFFFFFF.toInt(), 26); strokeWidth = 1f }
        val step = w / 12f
        var x = 0f
        while (x <= w) { c.drawLine(x, 0f, x, h, grid); x += step }
        var y = 0f
        while (y <= h) { c.drawLine(0f, y, w, y, grid); y += step }
        val major = Paint().apply { color = withAlpha(0xFFFFFFFF.toInt(), 58); strokeWidth = 1.4f }
        x = 0f
        while (x <= w) { c.drawLine(x, 0f, x, h, major); x += step * 4f }
        y = 0f
        while (y <= h) { c.drawLine(0f, y, w, y, major); y += step * 4f }
        val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = withAlpha(t.accent, 130)
            strokeWidth = max(1.2f, w * 0.004f)
        }
        c.drawCircle(w * 0.78f, h * 0.22f, w * 0.16f, mark)
        c.drawCircle(w * 0.78f, h * 0.22f, w * 0.07f, mark)
        c.drawLine(w * 0.78f - w * 0.22f, h * 0.22f, w * 0.78f + w * 0.22f, h * 0.22f, mark)
        c.drawLine(w * 0.78f, h * 0.22f - w * 0.22f, w * 0.78f, h * 0.22f + w * 0.22f, mark)
        c.drawRoundRect(w * 0.08f, h * 0.62f, w * 0.42f, h * 0.82f, 4f, 4f, mark)
        c.drawLine(w * 0.08f, h * 0.72f, w * 0.42f, h * 0.72f, mark)
        blob(c, w * 0.8f, h * 0.75f, w * 0.4f, t.accent, 35)
    }

    private fun drawConcrete(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillDiag(c, t.background, t.backgroundEnd, w, h)
        val rnd = Random(seedOf(t))
        // brutal slabs
        val slab = Paint()
        for (i in 0 until 5) {
            slab.color = withAlpha(if (i % 2 == 0) 0xFFFFFFFF.toInt() else 0xFF000000.toInt(), 10 + rnd.nextInt(16))
            val left = rnd.nextFloat() * w * 0.7f
            val top = rnd.nextFloat() * h * 0.7f
            c.drawRect(left, top, left + w * (0.15f + rnd.nextFloat() * 0.3f), top + h * (0.2f + rnd.nextFloat() * 0.5f), slab)
        }
        grain(c, w, h, seedOf(t), 900, 0xFF000000.toInt(), 45)
        grain(c, w, h, seedOf(t) + 5, 500, 0xFFFFFFFF.toInt(), 28)
        // shadow seam lines
        val seam = Paint().apply { color = withAlpha(0xFF000000.toInt(), 80); strokeWidth = 2f }
        c.drawLine(0f, h * 0.34f, w, h * 0.34f, seam)
        c.drawLine(w * 0.62f, 0f, w * 0.62f, h, seam)
    }

    private fun drawLibrary(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        blob(c, w * 0.72f, h * 0.18f, w * 0.5f, t.accent, 65)
        val rnd = Random(seedOf(t))
        // shelves with books
        val shelfCount = 4
        for (s in 0 until shelfCount) {
            val baseY = h * (0.34f + s * 0.18f)
            val board = Paint().apply { color = withAlpha(blend(t.background, t.accent, 0.28f), 235) }
            c.drawRect(0f, baseY, w, baseY + h * 0.018f, board)
            var x = w * 0.02f
            while (x < w * 0.98f) {
                val bw = w * (0.018f + rnd.nextFloat() * 0.026f)
                val bh = h * (0.08f + rnd.nextFloat() * 0.10f)
                val col = blend(if (rnd.nextBoolean()) t.accent else t.accentSecondary, t.background, 0.25f + rnd.nextFloat() * 0.4f)
                val p = Paint().apply { color = withAlpha(col, 175) }
                c.drawRect(x, baseY - bh, x + bw, baseY, p)
                val band = Paint().apply { color = withAlpha(t.accent, 80) }
                c.drawRect(x, baseY - bh * 0.75f, x + bw, baseY - bh * 0.70f, band)
                x += bw + w * 0.004f
            }
        }
        // warm lamp glow
        blob(c, w * 0.75f, h * 0.10f, w * 0.3f, t.accent, 60)
    }

    private fun drawPaper(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        blob(c, w * 0.8f, h * 0.15f, w * 0.5f, t.accent, 18)
        val rnd = Random(seedOf(t))
        val fiber = Paint().apply { strokeWidth = 1f }
        for (i in 0 until 160) {
            val x = rnd.nextFloat() * w
            val y = rnd.nextFloat() * h
            fiber.color = withAlpha(blend(t.textSecondary, t.background, 0.45f), 18 + rnd.nextInt(26))
            c.drawLine(x, y, x + rnd.nextFloat() * 14f, y + (rnd.nextFloat() - 0.5f) * 5f, fiber)
        }
        grain(c, w, h, seedOf(t), 420, blend(t.textSecondary, t.background, 0.5f), 30)
    }

    private fun drawLiquid(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        val rnd = Random(seedOf(t))
        for (i in 0 until 7) {
            val cx = w * (0.1f + rnd.nextFloat() * 0.8f)
            val cy = h * (0.1f + rnd.nextFloat() * 0.8f)
            val r = w * (0.14f + rnd.nextFloat() * 0.28f)
            val col = if (i % 2 == 0) t.accent else t.accentSecondary
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.shader = RadialGradient(cx - r * 0.3f, cy - r * 0.3f, r * 1.6f,
                intArrayOf(withAlpha(0xFFFFFFFF.toInt(), 55), withAlpha(col, 70), withAlpha(col, 12)),
                floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, r, p)
            // glass rim highlight
            val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = withAlpha(0xFFFFFFFF.toInt(), 45)
                strokeWidth = max(1.5f, w * 0.004f)
            }
            c.drawArc(RectF(cx - r, cy - r, cx + r, cy + r), 200f, 90f, false, rim)
        }
        blob(c, w * 0.8f, h * 0.15f, w * 0.45f, t.playing, 55)
    }

    private fun drawSynth(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        // striped sun
        val cx = w * 0.5f
        val cy = h * 0.34f
        val r = w * 0.24f
        val sun = Paint(Paint.ANTI_ALIAS_FLAG)
        sun.shader = LinearGradient(0f, cy - r, 0f, cy + r, t.accentSecondary, t.accent, Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r, sun)
        val cut = Paint().apply { color = withAlpha(t.backgroundEnd, 235) }
        for (i in 0 until 6) {
            val y = cy + r * (0.08f + i * 0.16f)
            c.drawRect(cx - r, y, cx + r, y + r * (0.025f + i * 0.012f), cut)
        }
        blob(c, cx, cy, r * 1.8f, t.accent, 45)
        // horizon glow
        val hz = Paint().apply {
            shader = LinearGradient(0f, h * 0.56f, 0f, h * 0.72f,
                intArrayOf(withAlpha(t.accentSecondary, 90), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, h * 0.56f, w, h * 0.72f, hz)
        // perspective grid
        val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(t.accent, 120)
            strokeWidth = max(1.2f, w * 0.003f)
        }
        val horizon = h * 0.64f
        for (i in -8..8) {
            val xTop = cx + i * w * 0.055f
            val xBot = cx + i * w * 0.24f
            c.drawLine(xTop, horizon, xBot, h, grid)
        }
        var yy = horizon
        var step = h * 0.02f
        while (yy < h) {
            c.drawLine(0f, yy, w, yy, grid)
            yy += step
            step *= 1.35f
        }
        stars(c, w, h * 0.55f, 80, seedOf(t), 0xFFFFFFFF.toInt(), 1.4f)
    }

    private fun drawPixel(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        val rnd = Random(seedOf(t))
        val size = max(8f, w / 26f)
        val cols = (w / size).toInt() + 1
        val rows = (h / size).toInt() + 1
        val p = Paint()
        for (r in 0 until rows) {
            for (col in 0 until cols) {
                val v = rnd.nextFloat()
                if (v > 0.86f) {
                    p.color = withAlpha(if (v > 0.95f) t.accent else t.accentSecondary, 35 + rnd.nextInt(70))
                    c.drawRect(col * size, r * size, (col + 1) * size - 1f, (r + 1) * size - 1f, p)
                }
            }
        }
        // pixel heart/note motif
        val motif = Paint().apply { color = withAlpha(t.accent, 60) }
        val bx = w * 0.72f
        val by = h * 0.18f
        val u = w * 0.025f
        val cells = listOf(
            0 to 0, 1 to 0, 2 to 0, 0 to 1, 1 to 1, 2 to 1, 3 to 1,
            0 to 2, 1 to 2, 2 to 2, 3 to 2, 1 to 3, 2 to 3, 2 to 4
        )
        for ((x, y) in cells) c.drawRect(bx + x * u, by + y * u, bx + (x + 1) * u - 1f, by + (y + 1) * u - 1f, motif)
    }

    private fun drawGothic(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        // stained rose window
        val cx = w * 0.5f
        val cy = h * 0.24f
        val r = w * 0.26f
        val colors = intArrayOf(t.accent, t.accentSecondary, t.playing, blend(t.accent, 0xFFFFFFFF.toInt(), 0.35f))
        val sweep = Paint(Paint.ANTI_ALIAS_FLAG)
        sweep.shader = SweepGradient(cx, cy, colors, null)
        c.save()
        c.clipPath(Path().apply { addCircle(cx, cy, r, Path.Direction.CW) })
        c.drawCircle(cx, cy, r, sweep)
        c.restore()
        val lead = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = withAlpha(0xFF000000.toInt(), 210)
            strokeWidth = max(2f, w * 0.007f)
        }
        for (i in 0 until 8) {
            val a = i * PI / 4.0
            c.drawLine(cx, cy, cx + cos(a).toFloat() * r, cy + sin(a).toFloat() * r, lead)
        }
        for (ring in listOf(0.35f, 0.65f, 1f)) {
            c.drawCircle(cx, cy, r * ring, lead)
        }
        // pointed arches
        val arch = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = withAlpha(t.accent, 75)
            strokeWidth = max(1.5f, w * 0.005f)
        }
        for (i in 0..3) {
            val ax = w * (0.12f + i * 0.25f)
            val top = h * 0.62f
            val path = Path()
            path.moveTo(ax, h)
            path.lineTo(ax, top)
            path.quadTo(ax + w * 0.09f, top - h * 0.10f, ax + w * 0.18f, top)
            path.lineTo(ax + w * 0.18f, h)
            c.drawPath(path, arch)
        }
        blob(c, cx, cy, r * 1.7f, t.accent, 35)
    }

    private fun drawOil(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillDiag(c, t.background, t.backgroundEnd, w, h)
        val rnd = Random(seedOf(t))
        val palette = intArrayOf(t.accent, t.accentSecondary, t.playing,
            blend(t.accent, t.background, 0.5f), blend(t.accentSecondary, 0xFFFFFFFF.toInt(), 0.2f))
        val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        for (i in 0 until 42) {
            val x1 = rnd.nextFloat() * w
            val y1 = rnd.nextFloat() * h
            val len = w * (0.15f + rnd.nextFloat() * 0.45f)
            val ang = rnd.nextFloat() * PI.toFloat() * 2f
            val x2 = x1 + cos(ang) * len
            val y2 = y1 + sin(ang) * len
            brush.color = withAlpha(palette[rnd.nextInt(palette.size)], 35 + rnd.nextInt(55))
            brush.strokeWidth = w * (0.02f + rnd.nextFloat() * 0.09f)
            val path = Path().apply {
                moveTo(x1, y1)
                quadTo((x1 + x2) / 2f + (rnd.nextFloat() - 0.5f) * w * 0.2f,
                    (y1 + y2) / 2f + (rnd.nextFloat() - 0.5f) * h * 0.2f, x2, y2)
            }
            c.drawPath(path, brush)
        }
        grain(c, w, h, seedOf(t), 500, 0xFF000000.toInt(), 35)
    }

    private fun drawWatercolor(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        val rnd = Random(seedOf(t))
        val colors = intArrayOf(t.accent, t.accentSecondary, t.playing)
        for (i in 0 until 10) {
            val cx = rnd.nextFloat() * w
            val cy = rnd.nextFloat() * h
            val r = w * (0.18f + rnd.nextFloat() * 0.3f)
            val col = colors[i % colors.size]
            blob(c, cx, cy, r, col, 38 + rnd.nextInt(35))
            // irregular edge
            for (j in 0 until 3) {
                blob(c, cx + (rnd.nextFloat() - 0.5f) * r, cy + (rnd.nextFloat() - 0.5f) * r,
                    r * (0.4f + rnd.nextFloat() * 0.4f), col, 25)
            }
        }
        grain(c, w, h, seedOf(t), 280, blend(t.textSecondary, t.background, 0.4f), 26)
    }

    private fun drawDesert(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        blob(c, w * 0.68f, h * 0.26f, w * 0.22f, 0xFFFFE0B0.toInt(), 210, 120)
        blob(c, w * 0.68f, h * 0.26f, w * 0.6f, t.accent, 85)
        for (layer in 0 until 3) {
            val base = h * (0.60f + layer * 0.12f)
            val path = Path()
            path.moveTo(0f, h)
            path.lineTo(0f, base)
            path.cubicTo(w * 0.25f, base - h * 0.10f, w * 0.42f, base + h * 0.08f, w * 0.65f, base - h * 0.03f)
            path.cubicTo(w * 0.82f, base - h * 0.10f, w * 0.92f, base + h * 0.02f, w, base - h * 0.02f)
            path.lineTo(w, h)
            path.close()
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.shader = LinearGradient(0f, base - h * 0.1f, 0f, h,
                blend(t.accent, t.background, 0.25f + layer * 0.18f),
                blend(t.background, t.backgroundEnd, 0.2f + layer * 0.25f), Shader.TileMode.CLAMP)
            c.drawPath(path, p)
        }
        grain(c, w, h, seedOf(t), 240, t.accent, 35)
    }

    private fun drawSnow(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        blob(c, w * 0.25f, h * 0.2f, w * 0.6f, 0xFFFFFFFF.toInt(), 55)
        val rnd = Random(seedOf(t))
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.4f }
        for (i in 0 until 14) {
            val cx = rnd.nextFloat() * w
            val cy = rnd.nextFloat() * h
            val r = w * (0.05f + rnd.nextFloat() * 0.12f)
            p.color = withAlpha(0xFFFFFFFF.toInt(), 28 + rnd.nextInt(40))
            val path = Path()
            for (k in 0 until 6) {
                val a = k * PI / 3.0
                path.moveTo(cx, cy)
                path.lineTo(cx + cos(a).toFloat() * r, cy + sin(a).toFloat() * r)
            }
            c.drawPath(path, p)
        }
        stars(c, w, h, 150, seedOf(t), 0xFFFFFFFF.toInt(), 1.8f)
    }

    private fun drawCassetteBg(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        val stripe = Paint()
        for (i in 0 until 14) {
            stripe.color = withAlpha(if (i % 2 == 0) t.accent else t.accentSecondary, 16)
            val y = h * i / 14f
            c.drawRect(0f, y, w, y + h * 0.018f, stripe)
        }
        // cassette silhouette
        val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(blend(t.surface, t.background, 0.3f), 210) }
        val rect = RectF(w * 0.14f, h * 0.55f, w * 0.86f, h * 0.86f)
        c.drawRoundRect(rect, w * 0.03f, w * 0.03f, body)
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; color = withAlpha(t.accent, 110); strokeWidth = 2f
        }
        c.drawRoundRect(rect, w * 0.03f, w * 0.03f, line)
        val win = RectF(w * 0.26f, h * 0.62f, w * 0.74f, h * 0.74f)
        c.drawRoundRect(win, w * 0.02f, w * 0.02f, Paint().apply { color = withAlpha(t.background, 230) })
        val reel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(t.accent, 130) }
        c.drawCircle(w * 0.38f, h * 0.68f, w * 0.055f, reel)
        c.drawCircle(w * 0.62f, h * 0.68f, w * 0.055f, reel)
        grain(c, w, h, seedOf(t), 280, 0xFF000000.toInt(), 40)
    }

    private fun drawStudio(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillDiag(c, t.background, t.backgroundEnd, w, h)
        val rnd = Random(seedOf(t))
        val brush = Paint().apply { strokeWidth = 1.2f }
        for (i in 0 until 90) {
            val y = rnd.nextFloat() * h
            brush.color = withAlpha(if (i % 2 == 0) 0xFFFFFFFF.toInt() else 0xFF000000.toInt(), 8 + rnd.nextInt(14))
            c.drawLine(0f, y, w, y, brush)
        }
        // VU meter arcs
        val cx = w * 0.5f
        val cy = h * 0.55f
        val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = max(2f, w * 0.006f); color = withAlpha(t.accent, 85)
        }
        for (i in 0..5) {
            c.drawArc(RectF(cx - w * (0.25f + i * 0.07f), cy - w * (0.25f + i * 0.07f),
                cx + w * (0.25f + i * 0.07f), cy + w * (0.25f + i * 0.07f)), 200f, 140f, false, arc)
        }
        val led = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 12) {
            led.color = withAlpha(if (i < 9) t.accent else t.accentSecondary, 120)
            val a = Math.toRadians((205 + i * 11).toDouble())
            val x = cx + cos(a).toFloat() * w * 0.42f
            val y = cy + sin(a).toFloat() * w * 0.42f
            c.drawCircle(x, y, w * 0.012f, led)
        }
    }

    private fun drawBaroque(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        blob(c, w * 0.5f, h * 0.35f, w * 0.7f, t.accent, 32)
        val orn = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = withAlpha(t.accent, 62)
            strokeWidth = max(1.2f, w * 0.0035f)
        }
        val step = w / 5f
        for (gy in 0..8) {
            for (gx in -1..6) {
                val cx = gx * step + (if (gy % 2 == 0) 0f else step / 2f)
                val cy = gy * step
                val r = step * 0.36f
                val path = Path()
                path.moveTo(cx, cy - r)
                path.cubicTo(cx + r * 0.8f, cy - r * 0.6f, cx + r, cy, cx, cy + r)
                path.cubicTo(cx - r, cy, cx - r * 0.8f, cy - r * 0.6f, cx, cy - r)
                path.moveTo(cx, cy - r * 0.55f)
                path.cubicTo(cx + r * 0.4f, cy - r * 0.2f, cx + r * 0.4f, cy + r * 0.3f, cx, cy + r * 0.55f)
                c.drawPath(path, orn)
                c.drawCircle(cx, cy - r * 0.1f, r * 0.12f, orn)
            }
        }
        blob(c, w * 0.15f, h * 0.85f, w * 0.5f, t.accentSecondary, 28)
    }

    private fun drawZen(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        val rake = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = withAlpha(blend(t.textSecondary, t.background, 0.4f), 70)
            strokeWidth = max(1f, w * 0.0025f)
        }
        val cx = w * 0.5f
        val cy = h * 0.42f
        for (i in 1..9) {
            c.drawCircle(cx, cy, w * 0.08f * i, rake)
        }
        for (i in 0 until 12) {
            val y = h * 0.68f + i * h * 0.03f
            val path = Path()
            path.moveTo(0f, y)
            var x = 0f
            while (x < w) {
                path.lineTo(x, y + sin(x / w * 7f + i) * h * 0.012f)
                x += w / 24f
            }
            c.drawPath(path, rake)
        }
        // Leave the centre free for the album and title.
        blob(c, w * 0.5f, h * 0.36f, w * 0.18f, 0xFFFFFFFF.toInt(), 35)
        grain(c, w, h, seedOf(t), 380, t.textSecondary, 35)
    }

    private fun drawCosmos(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        blob(c, w * 0.2f, h * 0.3f, w * 0.6f, t.accent, 45)
        blob(c, w * 0.8f, h * 0.7f, w * 0.5f, t.accentSecondary, 40)
        stars(c, w, h, (w * h / 4500f).toInt().coerceIn(50, 260), seedOf(t), 0xFFFFFFFF.toInt(), 1.9f)
        // ringed planet
        val px = w * 0.72f
        val py = h * 0.24f
        val pr = w * 0.13f
        val planet = Paint(Paint.ANTI_ALIAS_FLAG)
        planet.shader = RadialGradient(px - pr * 0.4f, py - pr * 0.4f, pr * 1.5f,
            intArrayOf(t.playing, t.accent, blend(t.accent, t.background, 0.5f)),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(px, py, pr, planet)
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = withAlpha(t.accentSecondary, 150)
            strokeWidth = max(2f, w * 0.006f)
        }
        c.save()
        c.rotate(-18f, px, py)
        c.drawOval(RectF(px - pr * 2f, py - pr * 0.42f, px + pr * 2f, py + pr * 0.42f), ring)
        c.restore()
        // orbit line
        val orbit = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = withAlpha(t.accent, 40)
            strokeWidth = 1.2f
        }
        c.drawCircle(w * 0.25f, h * 0.62f, w * 0.26f, orbit)
        c.drawCircle(w * 0.25f, h * 0.62f, w * 0.07f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(t.accentSecondary, 160) })
    }

    private fun drawFire(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        blob(c, w * 0.5f, h * 0.88f, w * 0.9f, t.accent, 140)
        blob(c, w * 0.5f, h * 1.0f, w * 0.6f, t.accentSecondary, 140)
        val rnd = Random(seedOf(t))
        for (i in 0 until 46) {
            val x = rnd.nextFloat() * w
            val y = h * (0.25f + rnd.nextFloat() * 0.75f)
            val r = w * (0.004f + rnd.nextFloat() * 0.012f)
            blob(c, x, y, r * 3.5f, if (i % 3 == 0) t.accentSecondary else t.accent, 120)
        }
        // ember streaks
        val streak = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
        for (i in 0 until 24) {
            val x = rnd.nextFloat() * w
            val y = rnd.nextFloat() * h
            streak.color = withAlpha(t.accentSecondary, 50 + rnd.nextInt(80))
            streak.strokeWidth = 1f + rnd.nextFloat() * 2f
            c.drawLine(x, y, x + (rnd.nextFloat() - 0.5f) * w * 0.04f, y - h * (0.03f + rnd.nextFloat() * 0.05f), streak)
        }
    }

    private fun drawCandy(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        val rnd = Random(seedOf(t))
        for (i in 0 until 12) {
            val col = if (i % 2 == 0) t.accent else t.accentSecondary
            blob(c, rnd.nextFloat() * w, rnd.nextFloat() * h, w * (0.12f + rnd.nextFloat() * 0.22f), col, 55)
        }
        val stripe = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = w * 0.035f
            strokeCap = Paint.Cap.ROUND
        }
        for (i in 0 until 6) {
            stripe.color = withAlpha(if (i % 2 == 0) t.accent else t.accentSecondary, 24)
            val path = Path()
            val y = h * (0.12f + i * 0.16f)
            path.moveTo(-w * 0.1f, y)
            path.cubicTo(w * 0.25f, y - h * 0.10f, w * 0.5f, y + h * 0.10f, w * 0.75f, y - h * 0.04f)
            path.cubicTo(w * 0.9f, y - h * 0.08f, w * 1.0f, y, w * 1.1f, y + h * 0.04f)
            c.drawPath(path, stripe)
        }
        for (i in 0 until 30) {
            val x = rnd.nextFloat() * w
            val y = rnd.nextFloat() * h
            c.drawCircle(x, y, w * (0.008f + rnd.nextFloat() * 0.018f),
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = withAlpha(if (i % 2 == 0) t.accent else t.accentSecondary, 80)
                })
        }
    }

    private fun drawSwiss(c: Canvas, t: AppTheme, w: Float, h: Float) {
        c.drawColor(t.background)
        val line = Paint().apply { color = withAlpha(t.textPrimary, 24); strokeWidth = 1f }
        for (i in 1..6) c.drawLine(w * i / 6f, 0f, w * i / 6f, h, line)
        for (i in 1..8) c.drawLine(0f, h * i / 8f, w, h * i / 8f, line)
        // Swiss accent block + circle
        val accent = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = t.accent }
        c.drawRect(w * 0.72f, 0f, w * 0.86f, h * 0.16f, accent)
        c.drawCircle(w * 0.12f, h * 0.86f, w * 0.10f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(t.accentSecondary, 190) })
        // oversized cropped numeral-like bars
        val bar = Paint().apply { color = withAlpha(t.textPrimary, 14) }
        c.drawRect(w * 0.08f, h * 0.28f, w * 0.10f, h * 0.58f, bar)
        c.drawRect(w * 0.14f, h * 0.28f, w * 0.16f, h * 0.58f, bar)
        c.drawRect(w * 0.08f, h * 0.42f, w * 0.20f, h * 0.44f, bar)
    }

    private fun drawBlack(c: Canvas, t: AppTheme, w: Float, h: Float) {
        c.drawColor(t.background)
        blob(c, w * 0.5f, h * 0.2f, w * 0.7f, blend(t.backgroundEnd, t.accent, 0.15f), 130)
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(t.accent, 110)
            strokeWidth = max(1.2f, w * 0.003f)
        }
        c.drawLine(w * 0.1f, h * 0.12f, w * 0.9f, h * 0.12f, line)
        c.drawCircle(w * 0.86f, h * 0.86f, w * 0.22f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = withAlpha(t.textPrimary, 26)
            strokeWidth = max(1f, w * 0.002f)
        })
    }

    private fun drawHolo(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c,t.background,t.backgroundEnd,w,h)
        val p=Paint(Paint.ANTI_ALIAS_FLAG)
        val colors=intArrayOf(t.accent,0xff784aff.toInt(),t.accentSecondary,0xff66efda.toInt(),t.playing)
        val cx=.47f*w
        val cy=.31f*h
        val edge=floatArrayOf(-.12f,-.2f,.37f,-.07f,.79f,-.17f,1.1f,.12f,1.1f,.42f,1.3f,.9f,
            .68f,.71f,.24f,.91f,-.12f,.46f,-.21f,.14f,-.12f,-.2f)
        for(i in 0 until 10) {
            val x=edge[i*2]*w
            val y=edge[i*2+1]*h
            val nextX=edge[i*2+2]*w
            val nextY=edge[i*2+3]*h
            val facet=Path().apply { moveTo(cx,cy); lineTo(x,y); lineTo(nextX,nextY); close() }
            val color=colors[i%colors.size]
            p.shader=LinearGradient(cx,cy,nextX,nextY,
                intArrayOf(withAlpha(color,204),withAlpha(color,if(i%2==0) 83 else 29),withAlpha(color,7)),
                null,Shader.TileMode.CLAMP)
            c.drawPath(facet,p)
            p.shader=null
            p.strokeWidth=w*.002f
            p.color=withAlpha(Color.WHITE,49)
            c.drawLine(cx,cy,x,y,p)
        }
        p.shader=LinearGradient(0f,h*.34f,0f,h*.76f,withAlpha(t.background,0),t.background,Shader.TileMode.CLAMP)
        c.drawRect(0f,0f,w,h,p)
    }

    private fun drawCeramic(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        blob(c, w * 0.25f, h * 0.2f, w * 0.65f, 0xFFFFFFFF.toInt(), 85)
        blob(c, w * 0.8f, h * 0.8f, w * 0.5f, t.accent, 35)
        val rnd = Random(seedOf(t))
        val crack = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = withAlpha(blend(t.textSecondary, t.background, 0.35f), 55)
            strokeWidth = 1.1f
        }
        for (i in 0 until 16) {
            var x = rnd.nextFloat() * w
            var y = rnd.nextFloat() * h
            val path = Path().apply { moveTo(x, y) }
            for (s in 0 until 5) {
                x += (rnd.nextFloat() - 0.5f) * w * 0.12f
                y += (rnd.nextFloat() - 0.5f) * h * 0.12f
                path.lineTo(x, y)
            }
            c.drawPath(path, crack)
        }
        // glaze ring
        c.drawCircle(w * 0.5f, h * 0.42f, w * 0.3f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = withAlpha(t.accent, 28)
            strokeWidth = w * 0.04f
        })
    }

    private fun drawWood(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        val rnd = Random(seedOf(t))
        val grainP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        for (i in 0 until 60) {
            grainP.color = withAlpha(if (i % 2 == 0) 0xFF000000.toInt() else t.accent, 14 + rnd.nextInt(20))
            grainP.strokeWidth = 1f + rnd.nextFloat() * 2.5f
            val y = rnd.nextFloat() * h
            val path = Path()
            path.moveTo(0f, y)
            path.cubicTo(w * 0.3f, y + (rnd.nextFloat() - 0.5f) * h * 0.06f,
                w * 0.65f, y + (rnd.nextFloat() - 0.5f) * h * 0.06f, w, y + (rnd.nextFloat() - 0.5f) * h * 0.04f)
            c.drawPath(path, grainP)
        }
        blob(c, w * 0.2f, h * 0.15f, w * 0.5f, t.accent, 35)
    }

    private fun drawTextile(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        val step = max(10f, w / 30f)
        val p = Paint().apply { strokeWidth = 1.4f }
        var i = 0
        var x = 0f
        while (x < w) {
            p.color = withAlpha(if (i % 2 == 0) t.accent else t.accentSecondary, 24)
            c.drawLine(x, 0f, x, h, p)
            x += step; i++
        }
        var y = 0f; i = 0
        while (y < h) {
            p.color = withAlpha(if (i % 2 == 0) t.accentSecondary else t.accent, 22)
            c.drawLine(0f, y, w, y, p)
            y += step; i++
        }
        grain(c, w, h, seedOf(t), 320, t.textSecondary, 30)
    }

    private fun drawChrome(c: Canvas, t: AppTheme, w: Float, h: Float) {
        val p = Paint()
        p.shader = LinearGradient(0f, 0f, w, h,
            intArrayOf(blend(t.background, 0xFFFFFFFF.toInt(), 0.12f), t.backgroundEnd,
                blend(t.background, t.textPrimary, 0.18f), t.background),
            floatArrayOf(0f, 0.35f, 0.62f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
        sheen.shader = LinearGradient(0f, 0f, w, h * 0.3f,
            intArrayOf(Color.TRANSPARENT, withAlpha(0xFFFFFFFF.toInt(), 42), Color.TRANSPARENT),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h * 0.5f, sheen)
        val line = Paint().apply { color = withAlpha(t.accent, 75); strokeWidth = max(1.2f, w * 0.003f) }
        for (i in 0..5) c.drawLine(0f, h * i / 5f, w, h * i / 5f, line)
        blob(c, w * 0.8f, h * 0.2f, w * 0.4f, t.accent, 30)
    }

    private fun drawStained(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        val rnd = Random(seedOf(t))
        val colors = intArrayOf(t.accent, t.accentSecondary, t.playing,
            blend(t.accent, 0xFFFFFFFF.toInt(), 0.4f), blend(t.accentSecondary, 0xFF000000.toInt(), 0.25f))
        val lead = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; color = withAlpha(0xFF000000.toInt(), 190)
            strokeWidth = max(2f, w * 0.006f)
        }
        val cell = w / 4.5f
        for (gy in 0..(h / cell).toInt() + 1) {
            for (gx in -1..5) {
                val ox = gx * cell + (if (gy % 2 == 0) 0f else cell / 2f)
                val oy = gy * cell
                val path = Path()
                path.moveTo(ox, oy)
                path.lineTo(ox + cell * 0.55f, oy + cell * 0.15f)
                path.lineTo(ox + cell * 0.85f, oy + cell * 0.65f)
                path.lineTo(ox + cell * 0.35f, oy + cell * 0.95f)
                path.lineTo(ox - cell * 0.12f, oy + cell * 0.5f)
                path.close()
                val p = Paint(Paint.ANTI_ALIAS_FLAG)
                p.color = withAlpha(colors[rnd.nextInt(colors.size)], 46 + rnd.nextInt(45))
                c.drawPath(path, p)
                c.drawPath(path, lead)
            }
        }
        blob(c, w * 0.5f, h * 0.25f, w * 0.55f, 0xFFFFFFFF.toInt(), 32)
    }

    private fun drawBotanical(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        blob(c, w * 0.75f, h * 0.2f, w * 0.55f, t.accent, 55)
        val rnd = Random(seedOf(t))
        val leaf = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 18) {
            val cx = rnd.nextFloat() * w
            val cy = rnd.nextFloat() * h
            val len = w * (0.08f + rnd.nextFloat() * 0.14f)
            val wid = len * 0.36f
            leaf.color = withAlpha(if (i % 3 == 0) t.accentSecondary else t.accent, 25 + rnd.nextInt(38))
            c.save()
            c.translate(cx, cy)
            c.rotate(rnd.nextFloat() * 360f)
            val path = Path()
            path.moveTo(0f, 0f)
            path.quadTo(len * 0.5f, -wid, len, 0f)
            path.quadTo(len * 0.5f, wid, 0f, 0f)
            c.drawPath(path, leaf)
            c.drawLine(0f, 0f, len, 0f, Paint().apply {
                color = withAlpha(t.accent, 55); strokeWidth = 1.5f
            })
            c.restore()
        }
        grain(c, w, h, seedOf(t), 240, t.accentSecondary, 24)
    }

    private fun drawMonolith(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillDiag(c, t.background, t.backgroundEnd, w, h)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // tall slabs with light edges
        val rnd = Random(seedOf(t))
        for (i in 0 until 4) {
            val left = w * (0.08f + i * 0.22f + rnd.nextFloat() * 0.05f)
            val top = h * (0.08f + rnd.nextFloat() * 0.2f)
            val bw = w * (0.10f + rnd.nextFloat() * 0.08f)
            p.color = withAlpha(if (i % 2 == 0) t.surface else blend(t.surface, t.background, 0.45f), 130)
            c.drawRect(left, top, left + bw, h, p)
            val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(t.accent, 65); strokeWidth = max(1.5f, w * 0.003f)
            }
            c.drawLine(left, top, left, h, edge)
            c.drawLine(left, top, left + bw, top, edge)
        }
        blob(c, w * 0.82f, h * 0.18f, w * 0.42f, t.accent, 55)
    }

    private fun drawGeometric(c: Canvas, t: AppTheme, w: Float, h: Float) {
        c.drawColor(t.background)
        val a = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(t.accent, 210) }
        val b = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(t.accentSecondary, 200) }
        val c1 = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(t.textPrimary, 30) }
        // The magazine layout puts the title at the upper left and the time
        // controls below the artwork. Keep saturated shapes in the art band.
        val editorial = t.playerLayout == AppTheme.LAYOUT_MAGAZINE
        if (editorial) {
            // Fixed shapes belong to the margins. The middle stays clear for the live orbits.
            c.drawCircle(-.051f*w,.425f*h,.158f*w,a)
            c.drawRect(.91f*w,.258f*h,w,.447f*h,b)
            c.drawRect(.86f*w,.46f*h,.955f*w,.46f*h+.095f*w,Paint().apply { color=0xffedb72f.toInt() })
            c.drawRect(.063f*w,.105f*h,.209f*w,.105f*h+.008f*w,c1)
            return
        }
        c.drawCircle(w * 0.18f, h * .20f, w * 0.16f, a)
        c.drawRect(w * 0.67f, h * 0.09f, w * 0.94f, h * 0.36f, b)
        val tri = Path().apply {
            moveTo(w * 0.5f, h * 0.72f); lineTo(w * 0.78f, h * 0.94f); lineTo(w * 0.24f, h * 0.94f); close()
        }
        c.drawPath(tri, c1)
        c.drawLine(0f, h * 0.5f, w, h * 0.5f, Paint().apply {
            color = withAlpha(t.textPrimary, 70); strokeWidth = max(2f, w * 0.006f)
        })
        c.drawRect(w * 0.08f, h * 0.56f, w * 0.2f, h * 0.68f, a)
    }

    private fun drawNoiseBg(c: Canvas, t: AppTheme, w: Float, h: Float) {
        fillV(c, t.background, t.backgroundEnd, w, h)
        grain(c, w, h, seedOf(t), 1600, 0xFFFFFFFF.toInt(), 38)
        grain(c, w, h, seedOf(t) + 9, 1000, 0xFF000000.toInt(), 50)
        // horizontal static bands
        val rnd = Random(seedOf(t))
        for (i in 0 until 12) {
            val y = rnd.nextFloat() * h
            c.drawRect(0f, y, w, y + 1.5f, Paint().apply {
                color = withAlpha(0xFFFFFFFF.toInt(), 18 + rnd.nextInt(30))
            })
        }
        blob(c, w * 0.7f, h * 0.25f, w * 0.5f, t.accent, 32)
    }

    // ───────────────────────── textures ─────────────────────────
    private fun drawTexture(c: Canvas, t: AppTheme, w: Float, h: Float) {
        if (t.textureStrength == 0) return
        fun opacity(v: Int) = (v * t.textureStrength / 100).coerceIn(0, 255)
        when (t.texture) {
            AppTheme.TEX_GRAIN -> grain(c, w, h, seedOf(t) + 1, (w * h / 1800f).toInt().coerceIn(200, 1400), 0xFFFFFFFF.toInt(), opacity(53))
            AppTheme.TEX_PAPER -> {
                val rnd = Random(seedOf(t) + 2)
                val p = Paint().apply { strokeWidth = 1f }
                for (i in 0 until 120) {
                    val x = rnd.nextFloat() * w; val y = rnd.nextFloat() * h
                    p.color = withAlpha(blend(t.textSecondary, t.background, 0.4f), opacity(45))
                    c.drawLine(x, y, x + 10f, y + (rnd.nextFloat() - 0.5f) * 4f, p)
                }
            }
            AppTheme.TEX_CANVAS -> {
                val step = max(4f, w / 70f)
                val p = Paint().apply { strokeWidth = 1f }
                var x = 0f
                while (x < w) { p.color = withAlpha(0xFFFFFFFF.toInt(), opacity(19)); c.drawLine(x, 0f, x, h, p); x += step }
                var y = 0f
                while (y < h) { p.color = withAlpha(0xFF000000.toInt(), opacity(21)); c.drawLine(0f, y, w, y, p); y += step }
            }
            AppTheme.TEX_SCANLINES -> {
                val p = Paint().apply { color = withAlpha(0xFF000000.toInt(), opacity(28)); strokeWidth = 1.5f }
                var y = 0f
                while (y < h) { c.drawLine(0f, y, w, y, p); y += 4f }
            }
            AppTheme.TEX_DOTS -> {
                val p = Paint().apply { color = withAlpha(t.accent, opacity(40)) }
                val step = max(12f, w / 24f)
                var y = step / 2f
                var row = 0
                while (y < h) {
                    var x = if (row % 2 == 0) step / 2f else step
                    while (x < w) { c.drawCircle(x, y, 1.6f, p); x += step }
                    y += step * 0.86f; row++
                }
            }
            AppTheme.TEX_GRID -> {
                val p = Paint().apply { color = withAlpha(t.accent, opacity(24)); strokeWidth = 1f }
                val step = max(18f, w / 14f)
                var x = 0f
                while (x < w) { c.drawLine(x, 0f, x, h, p); x += step }
                var y = 0f
                while (y < h) { c.drawLine(0f, y, w, y, p); y += step }
            }
            AppTheme.TEX_BRUSH -> {
                val rnd = Random(seedOf(t) + 4)
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
                for (i in 0 until 24) {
                    p.color = withAlpha(if (i % 2 == 0) 0xFFFFFFFF.toInt() else 0xFF000000.toInt(), opacity(14))
                    p.strokeWidth = w * (0.01f + rnd.nextFloat() * 0.04f)
                    val y = rnd.nextFloat() * h
                    c.drawLine(-w * 0.1f, y, w * 1.1f, y + (rnd.nextFloat() - 0.5f) * h * 0.1f, p)
                }
            }
            AppTheme.TEX_FIBER -> {
                val rnd = Random(seedOf(t) + 6)
                val p = Paint().apply { strokeWidth = 1f }
                for (i in 0 until 160) {
                    val x = rnd.nextFloat() * w; val y = rnd.nextFloat() * h
                    p.color = withAlpha(t.textSecondary, opacity(37))
                    c.drawLine(x, y, x + rnd.nextFloat() * 12f, y + (rnd.nextFloat() - 0.5f) * 4f, p)
                }
            }
        }
    }

    // ───────────────────────── decorations ─────────────────────────
    private fun drawDecoration(c: Canvas, t: AppTheme, w: Float, h: Float) {
        when (t.decoration) {
            AppTheme.DECO_FRAME -> {
                val m = w * 0.045f
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = withAlpha(t.accent, 130)
                    strokeWidth = max(1.2f, w * 0.0035f)
                }
                c.drawRect(m, m, w - m, h - m, p)
                val inner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = withAlpha(t.accent, 55)
                    strokeWidth = 1f
                }
                c.drawRect(m * 1.5f, m * 1.5f, w - m * 1.5f, h - m * 1.5f, inner)
            }
            AppTheme.DECO_BORDER_DOUBLE -> {
                val m = w * 0.05f
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = withAlpha(t.accent, 150)
                    strokeWidth = max(1.5f, w * 0.005f)
                }
                c.drawRect(m, m, w - m, h - m, p)
                val p2 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = withAlpha(t.accent, 90)
                    strokeWidth = max(1f, w * 0.0025f)
                }
                c.drawRect(m * 1.35f, m * 1.35f, w - m * 1.35f, h - m * 1.35f, p2)
                // corner diamonds
                val d = w * 0.018f
                val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(t.accent, 190) }
                for ((cx, cy) in listOf(m to m, w - m to m, m to h - m, w - m to h - m)) {
                    val path = Path().apply {
                        moveTo(cx, cy - d); lineTo(cx + d, cy); lineTo(cx, cy + d); lineTo(cx - d, cy); close()
                    }
                    c.drawPath(path, fill)
                }
            }
            AppTheme.DECO_DECO_CORNERS -> {
                val m = w * 0.05f
                val arm = w * 0.18f
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = withAlpha(t.accent, 185)
                    strokeWidth = max(1.5f, w * 0.0045f)
                }
                for ((sx, sy) in listOf(1f to 1f, -1f to 1f, 1f to -1f, -1f to -1f)) {
                    val ox = if (sx > 0) m else w - m
                    val oy = if (sy > 0) m else h - m
                    c.drawLine(ox, oy, ox + sx * arm, oy, p)
                    c.drawLine(ox, oy, ox, oy + sy * arm, p)
                    c.drawLine(ox + sx * arm * 0.4f, oy + sy * arm * 0.14f, ox + sx * arm * 0.14f, oy + sy * arm * 0.4f, p)
                }
            }
            AppTheme.DECO_STARS -> {
                stars(c, w, h, (w * h / 14000f).toInt().coerceIn(18, 90), seedOf(t) + 11, 0xFFFFFFFF.toInt(), 2.2f)
            }
            AppTheme.DECO_PETALS -> {
                val rnd = Random(seedOf(t) + 12)
                val p = Paint(Paint.ANTI_ALIAS_FLAG)
                for (i in 0 until 22) {
                    p.color = withAlpha(if (i % 2 == 0) t.accent else t.accentSecondary, 60 + rnd.nextInt(70))
                    val x = rnd.nextFloat() * w; val y = rnd.nextFloat() * h
                    val r = w * (0.008f + rnd.nextFloat() * 0.014f)
                    c.save(); c.translate(x, y); c.rotate(rnd.nextFloat() * 360f)
                    c.drawOval(RectF(-r, -r * 0.5f, r, r * 0.5f), p); c.restore()
                }
            }
            AppTheme.DECO_RAIN -> {
                val rnd = Random(seedOf(t) + 13)
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    strokeWidth = max(1f, w * 0.002f); strokeCap = Paint.Cap.ROUND
                }
                for (i in 0 until 80) {
                    val x = rnd.nextFloat() * w; val y = rnd.nextFloat() * h
                    val len = h * (0.015f + rnd.nextFloat() * 0.035f)
                    p.color = withAlpha(0xFFFFFFFF.toInt(), 14 + rnd.nextInt(35))
                    c.drawLine(x, y, x - len * 0.15f, y + len, p)
                }
            }
            AppTheme.DECO_ORNAMENT -> {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = withAlpha(t.accent, 60)
                    strokeWidth = max(1.2f, w * 0.003f)
                }
                val cx = w * 0.5f
                for (i in 1..3) {
                    c.drawCircle(cx, h * 0.18f, w * 0.07f * i, p)
                }
                for (i in 0..8) {
                    val a = PI * 2 * i / 8.0
                    c.drawLine(cx, h * 0.18f,
                        cx + cos(a).toFloat() * w * 0.22f,
                        h * 0.18f + sin(a).toFloat() * w * 0.22f, p)
                }
            }
            AppTheme.DECO_LINES -> {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = withAlpha(t.accent, 38); strokeWidth = max(1f, w * 0.0025f)
                }
                for (i in 1..5) {
                    val y = h * i / 6f
                    c.drawLine(w * 0.06f, y, w * 0.94f, y, p)
                }
                c.drawLine(w * 0.06f, h * 0.06f, w * 0.06f, h * 0.94f, p)
            }
            AppTheme.DECO_CIRCLES -> {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = withAlpha(t.accent, 40)
                    strokeWidth = max(1f, w * 0.0025f)
                }
                c.drawCircle(w * 0.85f, h * 0.2f, w * 0.22f, p)
                c.drawCircle(w * 0.85f, h * 0.2f, w * 0.32f, p)
                c.drawCircle(w * 0.12f, h * 0.82f, w * 0.26f, p)
            }
            AppTheme.DECO_VINES -> {
                val rnd = Random(seedOf(t) + 14)
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
                    color = withAlpha(t.accent, 55); strokeWidth = max(1.5f, w * 0.004f)
                }
                for (side in 0..1) {
                    val path = Path()
                    val baseX = if (side == 0) -w * 0.02f else w * 1.02f
                    val dir = if (side == 0) 1f else -1f
                    path.moveTo(baseX, 0f)
                    var y = 0f
                    var x = baseX
                    while (y < h) {
                        x += dir * (rnd.nextFloat() * w * 0.03f)
                        y += h * 0.08f
                        path.quadTo(x - dir * w * 0.04f, y - h * 0.04f, x, y)
                    }
                    c.drawPath(path, p)
                    val leaf = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(t.accent, 34) }
                    for (i in 0 until 8) {
                        val ly = h * (0.08f + i * 0.11f)
                        val lx = baseX + dir * w * 0.04f * (i % 3)
                        c.save(); c.translate(lx, ly); c.rotate(if (side == 0) 30f else 150f)
                        c.drawOval(RectF(0f, -w * 0.018f, w * 0.09f, w * 0.018f), leaf); c.restore()
                    }
                }
            }
            AppTheme.DECO_CIRCUIT -> {
                val rnd = Random(seedOf(t) + 15)
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE; color = withAlpha(t.accent, 45)
                    strokeWidth = max(1f, w * 0.0025f)
                }
                for (i in 0 until 14) {
                    var x = rnd.nextFloat() * w
                    var y = rnd.nextFloat() * h
                    val path = Path().apply { moveTo(x, y) }
                    repeat(3) {
                        if (rnd.nextBoolean()) x += (rnd.nextFloat() - 0.5f) * w * 0.25f
                        else y += (rnd.nextFloat() - 0.5f) * h * 0.12f
                        path.lineTo(x, y)
                    }
                    c.drawPath(path, p)
                    c.drawCircle(x, y, w * 0.007f, p)
                }
            }
            AppTheme.DECO_HALFTONE -> {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(t.accent, 34) }
                val step = max(10f, w / 28f)
                var y = 0f
                var row = 0
                while (y < h) {
                    var x = if (row % 2 == 0) 0f else step / 2f
                    while (x < w) {
                        val r = step * 0.22f * (0.4f + (1f - y / h))
                        c.drawCircle(x, y, r.coerceAtLeast(0.6f), p)
                        x += step
                    }
                    y += step * 0.86f; row++
                }
            }
            AppTheme.DECO_WAVES -> {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = withAlpha(t.accent, 45)
                    strokeWidth = max(1f, w * 0.0025f)
                }
                for (i in 0 until 5) {
                    val path = Path()
                    val yBase = h * (0.78f + i * 0.035f)
                    path.moveTo(0f, yBase)
                    var x = 0f
                    while (x < w) {
                        path.lineTo(x, yBase + sin(x / w * 9f + i) * h * 0.018f)
                        x += w / 24f
                    }
                    c.drawPath(path, p)
                }
            }
            AppTheme.DECO_CROSS -> {
                val p = Paint().apply { color = withAlpha(t.accent, 35); strokeWidth = max(1f, w * 0.002f) }
                val step = w / 10f
                var x = 0f
                while (x < w) { c.drawLine(x, 0f, x, h, p); x += step }
                var y = 0f
                while (y < h) { c.drawLine(0f, y, w, y, p); y += step }
            }
        }
    }
}

/** Drawable backed by [ArtRenderer], safe for any View background. */
class ArtBackgroundDrawable(
    private val context: Context?,
    private val theme: AppTheme
) : Drawable() {
    private var alphaValue = 255
    private var colorFilter: ColorFilter? = null
    private var cached: Bitmap? = null
    private var cachedW = 0
    private var cachedH = 0

    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width()
        val h = b.height()
        if (w <= 0 || h <= 0) return
        if (cached == null || cachedW != w || cachedH != h) {
            cached = ArtRenderer.getBitmap(context, theme, w, h)
            cachedW = w; cachedH = h
        }
        val bmp = cached ?: return
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        paint.alpha = alphaValue
        paint.colorFilter = colorFilter
        canvas.drawBitmap(bmp, null, Rect(b.left, b.top, b.right, b.bottom), paint)
    }

    override fun setAlpha(alpha: Int) { alphaValue = alpha; invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) { this.colorFilter = colorFilter; invalidateSelf() }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/**
 * Live background layer for the player screen. Draws the cached art bitmap and
 * optionally animates ambient particles/rain/light according to the theme and
 * animation preferences. Never fakes audio — particles are purely decorative.
 */
class BackgroundView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {
    private var theme: AppTheme = defaultTheme()
    internal val sceneFrame = SceneFrame(this)
    private var resolution = 1440
    private var backdrop: Bitmap? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val generated = AlbumBackdrop()
    private var albumKey: Int? = null
    fun setAlbumBackground(bitmap: Bitmap?, identity: String? = null) {
        val key = identity?.hashCode()
        if (backdrop === bitmap && albumKey == key) return
        backdrop = bitmap
        albumKey = key
        generated.clear()
        invalidate()
    }
    private var dynamicAccent: Int? = null
    private var dynamicBg: Int? = null
    private var dynamicBgEnd: Int? = null
    private var playing = false
    private var animateAllowed = true
    private var attached = false
    private var windowVisible = true
    private val handler = Handler(Looper.getMainLooper())
    private var timeMs = 0L
    private val ticker = object : Runnable {
        override fun run() {
            if (!attached || !windowVisible || !animateAllowed || !needsTicker()) return
            timeMs = android.os.SystemClock.uptimeMillis()
            invalidate()
            handler.nextPlayerFrame(this, 50L)
        }
    }

    private fun ambientKind(t: AppTheme): String = when (t.decoration) {
        AppTheme.DECO_STARS, AppTheme.DECO_PETALS, AppTheme.DECO_RAIN -> t.decoration
        else -> when (t.backgroundStyle) {
            AppTheme.BG_NEBULA, AppTheme.BG_STARS, AppTheme.BG_COSMOS -> AppTheme.DECO_STARS
            AppTheme.BG_SAKURA -> AppTheme.DECO_PETALS
            AppTheme.BG_RAIN, AppTheme.BG_NEON_CITY -> AppTheme.DECO_RAIN
            else -> ""
        }
    }

    private var signalAvailable = false

    fun setSignalAvailable(active: Boolean) {
        if (active == signalAvailable) return
        signalAvailable = active
        updateTicker()
        invalidate()
    }

    private fun soundField(t: AppTheme) = signalAvailable && t.controlFinish=="pigment" &&
        t.backgroundStyle==AppTheme.BG_MESH && t.visualizer==AppTheme.VIS_AMBIENT &&
        t.imageUri.isEmpty() && t.motionIntensity>0 && t.visualizerOpacity>0

    private fun needsTicker(): Boolean = animateAllowed && playing && isShown &&
        (theme.showParticles && ambientKind(theme).isNotEmpty() || soundField(theme))

    private fun updateTicker() {
        handler.removeCallbacks(ticker)
        if (attached && windowVisible && visibility == View.VISIBLE && needsTicker()) {
            timeMs = android.os.SystemClock.uptimeMillis()
            handler.post(ticker)
        }
    }

    fun setTheme(t: AppTheme) {
        theme = t
        resolution = if (AppearanceSettings.performanceMode(context)) 960 else 1440
        updateTicker()
        invalidate()
    }

    fun setDynamicColors(accent: Int?, background: Int?, backgroundEnd: Int?) {
        if (dynamicAccent == accent && dynamicBg == background && dynamicBgEnd == backgroundEnd) return
        dynamicAccent = accent
        dynamicBg = background
        dynamicBgEnd = backgroundEnd
        invalidate()
    }

    fun setPlaying(playing: Boolean) {
        if (this.playing == playing) return
        this.playing = playing
        updateTicker()
        invalidate()
    }

    fun setAnimateAllowed(allowed: Boolean) {
        animateAllowed = allowed
        updateTicker()
        invalidate()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        windowVisible = visibility == View.VISIBLE
        updateTicker()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        updateTicker()
    }

    private fun effectiveTheme(): AppTheme {
        var t = theme
        dynamicAccent?.let { t = t.copy(accent = it, playing = blendColor(it, 0xFFFFFFFF.toInt(), 0.35f)) }
        dynamicBg?.let { t = t.copy(background = it, backgroundEnd = dynamicBgEnd ?: blendColor(it, 0x00000000, 0.3f)) }
        return t
    }

    private fun blendColor(a: Int, b: Int, r: Float): Int = ThemeUi.blend(a, b, r)

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        attached = true
        updateTicker()
    }

    override fun onDetachedFromWindow() {
        attached = false
        sceneFrame.clear()
        generated.clear()
        handler.removeCallbacks(ticker)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return
        val t = effectiveTheme()
        val identity = albumKey
        if (identity == null || t.imageUri.isNotEmpty()) sceneFrame.draw(canvas, t, w, h, resolution)
        else generated.draw(canvas, t, backdrop, identity, w, h)
        if (!animateAllowed || !playing) return
        // Keep the text area still. Transform only the cached upper field with real audio data.
        if (identity!=null && soundField(t) && AudioVisualizerEngine.isActive) {
            val scale = .001f*t.motionIntensity*t.visualizerOpacity*.01f
            val pulse = AudioVisualizerEngine.bass*scale
            if (pulse>.0005f) {
                canvas.save()
                canvas.clipRect(0f,0f,w.toFloat(),h*.66f)
                canvas.scale(1+pulse,1+pulse*.54f,w*.37f,h*.62f)
                generated.draw(canvas,t,backdrop,identity,w,h)
                canvas.restore()
            }
        }
        // Decorative ambient motion (not audio-driven).
        val time = (timeMs % 3600000L) / 1000f
        val kind = ambientKind(t)
        if (kind.isEmpty() || !t.showParticles) return
        val rnd = Random((t.id.hashCode() * 17L + 3).toLong())
        val p = paint
        when (kind) {
            AppTheme.DECO_STARS -> {
                for (i in 0 until 34) {
                    val bx = rnd.nextFloat() * w
                    val by = rnd.nextFloat() * h
                    val phase = rnd.nextFloat() * 6.28f
                    val r = 1f + rnd.nextFloat() * 2.2f
                    val tw = 0.35f + 0.65f * (0.5f + 0.5f * sin(time * (0.8f + rnd.nextFloat()) + phase))
                    p.color = withAlphaSafe(0xFFFFFFFF.toInt(), (tw * 150).toInt())
                    canvas.drawCircle(bx, by, r, p)
                }
            }
            AppTheme.DECO_PETALS -> {
                for (i in 0 until 18) {
                    val speed = 0.25f + rnd.nextFloat() * 0.5f
                    val bx = (rnd.nextFloat() * w + sin(time * speed + i) * 40f)
                    val by = (rnd.nextFloat() * h + time * speed * 35f) % h
                    val r = 3f + rnd.nextFloat() * 5f
                    p.color = withAlphaSafe(if (i % 2 == 0) t.accent else t.accentSecondary, 90)
                    canvas.save()
                    canvas.translate(bx, by)
                    canvas.rotate(time * 30f + i * 40f)
                    canvas.drawOval(RectF(-r, -r * 0.5f, r, r * 0.5f), p)
                    canvas.restore()
                }
            }
            AppTheme.DECO_RAIN -> {
                p.strokeWidth = 1.2f
                p.strokeCap = Paint.Cap.ROUND
                for (i in 0 until 48) {
                    val speed = 300f + rnd.nextFloat() * 320f
                    val bx = rnd.nextFloat() * w
                    val by = (rnd.nextFloat() * h + time * speed) % (h + 40f) - 20f
                    val len = 14f + rnd.nextFloat() * 22f
                    p.color = withAlphaSafe(if (i % 5 == 0) t.accent else 0xFFFFFFFF.toInt(), 55)
                    canvas.drawLine(bx, by, bx - len * 0.18f, by + len, p)
                }
            }
        }
    }

    private fun withAlphaSafe(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
}

/** Generated cover art placeholder, unique per track/album name and themed. */
class PlaceholderArtDrawable(
    private val theme: AppTheme,
    private val seedText: String
) : Drawable() {
    private val print = if (theme.isStandard) RecordPrint(seedText) else null
    private val sleeve = if (!theme.isStandard && KeyArt.supports(theme)) SleevePrint(theme,seedText) else null
    private var alphaValue = 255

    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        if (w <= 0 || h <= 0) return
        canvas.save()
        canvas.translate(b.left.toFloat(), b.top.toFloat())
        canvas.clipRect(0f, 0f, w, h)
        if (sleeve != null) {
            sleeve.draw(canvas,w,h,alphaValue)
            canvas.restore()
            return
        }
        if (print != null) {
            print.draw(canvas, w, h, alphaValue)
            canvas.restore()
            return
        }
        val seed = (seedText.hashCode() xor theme.accent) and Int.MAX_VALUE
        val rnd = Random(seed.toLong())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, w, h,
            intArrayOf(theme.accent, theme.accentSecondary, theme.backgroundEnd),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        paint.alpha = alphaValue
        canvas.drawRect(0f, 0f, w, h, paint)
        val ink = Paint(Paint.ANTI_ALIAS_FLAG)
        val cx = w * (.12f + rnd.nextFloat() * .76f)
        val cy = h * (.22f + rnd.nextFloat() * .47f)
        when (if (theme.controlFinish == "glitch") 4 else seed % 4) {
            4 -> {
                canvas.drawColor(theme.background)
                for (i in 0..51) {
                    val y=h*i/52
                    val offset=rnd.nextFloat()*w*.42f
                    ink.color=withAlpha(if (i%2==0) theme.accentSecondary else theme.accent,50+rnd.nextInt(141))
                    canvas.drawRect(offset,y,offset+w*rnd.nextFloat()*.76f,y+h*.012f,ink)
                }
                ink.color = theme.textPrimary
                ink.typeface = android.graphics.Typeface.MONOSPACE
                ink.textSize = h*.42f
                ink.textAlign=Paint.Align.CENTER
                canvas.drawText(seedText.take(2).uppercase(),w*.5f,h*.65f,ink)
            }
            0 -> { // Screen-printed, layered landscape
                ink.color = withAlpha(theme.textPrimary, 200)
                canvas.drawCircle(cx, cy, w * .18f, ink)
                for (j in 0..3) {
                    val hill = Path()
                    hill.moveTo(0f, h)
                    for (i in 0..14) {
                        val y = .4f + .12f * j + .09f * sin(i * .49f + j) - rnd.nextFloat() * .06f
                        hill.lineTo(w * i / 14, h * y)
                    }
                    hill.lineTo(w, h)
                    hill.close()
                    ink.color = ThemeUi.blend(theme.accentSecondary, theme.background, .37f + j * .2f)
                    canvas.drawPath(hill, ink)
                }
            }
            1 -> {
                ink.style = Paint.Style.STROKE
                ink.strokeWidth = w * .014f
                for (i in 1..16) {
                    ink.color = withAlpha(if (i % 3 == 0) theme.background else theme.textPrimary, 148)
                    canvas.drawCircle(cx, cy, w * i * .058f, ink)
                }
            }
            2 -> {
                ink.color = withAlpha(theme.background, 160)
                canvas.rotate(if (seed % 8 == 2) 28f else -28f, cx, cy)
                for (i in -3..11) canvas.drawRect(w * i * .135f, -h, w * (i * .135f + .08f), cy, ink)
                ink.color = withAlpha(theme.textPrimary, 194)
                canvas.drawCircle(cx, cy, w * .21f, ink)
            }
            else -> {
                ink.color = withAlpha(theme.background, 148)
                canvas.drawOval(-w * .25f, cy, w * 1.3f, cy + h, ink)
                ink.typeface = ThemeUi.typeface(theme, true)
                ink.textSize = h * .72f
                ink.textAlign = Paint.Align.CENTER
                ink.color = withAlpha(theme.textPrimary, 230)
                canvas.drawText(seedText.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "M", w / 2f, h * .75f, ink)
            }
        }
        canvas.restore()
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    override fun setAlpha(alpha: Int) { alphaValue = alpha; invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
