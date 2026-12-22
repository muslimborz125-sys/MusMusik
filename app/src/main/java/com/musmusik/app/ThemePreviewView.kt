package com.musmusik.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * A miniature, fully composed player preview used by the theme gallery and the
 * live theme editor. It renders the actual procedural background, cover
 * treatment, player layout, progress bar style, visualizer mode, card language
 * and typography accent of an [AppTheme] at any size.
 */
class ThemePreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var theme: AppTheme = defaultTheme()
    private var seedText: String = "Midnight Drive"
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rect = RectF()
    private val path = Path()

    fun setTheme(t: AppTheme) {
        if (theme == t) return
        theme = t
        invalidate()
    }

    fun setSeedText(text: String) {
        if (seedText == text) return
        seedText = text
        invalidate()
    }

    private fun dp(v: Float): Float = v * resources.displayMetrics.density

    private fun alpha(color: Int, a: Int): Int =
        Color.argb(a.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    private fun blend(a: Int, b: Int, r: Float): Int = ThemeUi.blend(a, b, r)

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val t = theme
        val radius = min(w, h) * 0.075f
        val clip = Path().apply {
            addRoundRect(RectF(0f, 0f, w, h), radius, radius, Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(clip)

        // Render the background at a bounded resolution: previews are small, so a
        // capped bitmap keeps the shared cache dense and scrolling smooth.
        val longSide = maxOf(w, h)
        val scale = if (longSide > 420f) 420f / longSide else 1f
        val bw = (w * scale).toInt().coerceAtLeast(64)
        val bh = (h * scale).toInt().coerceAtLeast(64)
        val bmp = ArtRenderer.getBitmap(context, t, bw, bh)
        canvas.drawBitmap(bmp, null, RectF(0f, 0f, w, h), paint)

        val margin = w * 0.065f
        val topY = h * 0.042f
        val layout = t.playerLayout

        val coverSize = when (layout) {
            AppTheme.LAYOUT_HERO -> min(w * 0.72f, h * 0.43f)
            AppTheme.LAYOUT_CINEMATIC -> min(w * 0.86f, h * 0.47f)
            AppTheme.LAYOUT_VINYL -> min(w * 0.68f, h * 0.41f)
            AppTheme.LAYOUT_CIRCLE -> min(w * 0.58f, h * 0.36f)
            AppTheme.LAYOUT_SPLIT -> min(w * 0.47f, h * 0.31f)
            AppTheme.LAYOUT_COMPACT -> min(w * 0.34f, h * 0.23f)
            AppTheme.LAYOUT_POSTER -> min(w * 0.62f, h * 0.37f)
            AppTheme.LAYOUT_MAGAZINE -> min(w * 0.62f, h * 0.37f)
            AppTheme.LAYOUT_GLASS -> min(w * 0.60f, h * 0.36f)
            AppTheme.LAYOUT_CASSETTE -> min(w * 0.56f, h * 0.33f)
            AppTheme.LAYOUT_MINIMAL -> min(w * 0.46f, h * 0.28f)
            else -> min(w * 0.58f, h * 0.36f)
        }
        val coverTop = when (layout) {
            AppTheme.LAYOUT_SPLIT, AppTheme.LAYOUT_COMPACT -> topY + h * 0.075f
            AppTheme.LAYOUT_POSTER, AppTheme.LAYOUT_MAGAZINE -> topY + h * 0.085f
            AppTheme.LAYOUT_MINIMAL -> topY + h * 0.09f
            AppTheme.LAYOUT_CINEMATIC -> topY + h * 0.065f
            else -> topY + h * 0.085f
        }
        val coverCx = when (layout) {
            AppTheme.LAYOUT_SPLIT, AppTheme.LAYOUT_COMPACT -> margin + coverSize / 2f
            AppTheme.LAYOUT_POSTER -> margin + coverSize / 2f + w * 0.035f
            AppTheme.LAYOUT_MAGAZINE -> margin + coverSize / 2f + w * 0.085f
            else -> w / 2f
        }
        val coverCy = coverTop + coverSize / 2f
        val coverLeft = coverCx - coverSize / 2f
        val coverBottom = coverTop + coverSize

        val cardTop = when (layout) {
            AppTheme.LAYOUT_SPLIT, AppTheme.LAYOUT_COMPACT -> coverTop + coverSize * 0.08f
            AppTheme.LAYOUT_POSTER, AppTheme.LAYOUT_MAGAZINE -> topY + h * 0.045f
            AppTheme.LAYOUT_CINEMATIC -> coverTop + coverSize * 0.55f
            AppTheme.LAYOUT_HERO -> coverBottom - coverSize * 0.10f
            else -> coverBottom + h * 0.018f
        }
        val cardBottom = h - h * 0.03f
        drawSurfaceCard(canvas, t, margin, cardTop, w - margin, cardBottom)

        drawTopBar(canvas, t, w, h, margin, topY)

        // Circular stage visualizer behind/around the cover.
        if (t.visualizer != AppTheme.VIS_OFF && !isLinearVis(t.visualizer)) {
            drawCircularVisualizer(canvas, t, coverCx, coverCy, coverSize * 0.56f, w, h)
        }

        drawCover(canvas, t, layout, coverLeft, coverTop, coverSize)

        val sideText = layout == AppTheme.LAYOUT_SPLIT || layout == AppTheme.LAYOUT_COMPACT
        val infoLeft: Float
        val infoRight: Float
        val infoY: Float
        val titleW: Float
        if (sideText) {
            infoLeft = coverLeft + coverSize + w * 0.05f
            infoRight = w - margin
            infoY = coverTop + coverSize * 0.18f
            titleW = (infoRight - infoLeft)
        } else if (layout == AppTheme.LAYOUT_POSTER || layout == AppTheme.LAYOUT_MAGAZINE) {
            infoLeft = margin + w * 0.02f
            infoRight = w - margin - w * 0.02f
            infoY = topY + h * 0.065f
            titleW = (infoRight - infoLeft) * 0.72f
        } else {
            infoLeft = margin + w * 0.02f
            infoRight = w - margin - w * 0.02f
            infoY = if (layout == AppTheme.LAYOUT_CINEMATIC) cardTop + h * 0.03f else coverBottom + h * 0.03f
            titleW = (infoRight - infoLeft) * 0.68f
        }
        val centerText = !sideText && layout != AppTheme.LAYOUT_POSTER && layout != AppTheme.LAYOUT_MAGAZINE &&
            layout != AppTheme.LAYOUT_MINIMAL
        drawInfo(canvas, t, infoLeft, infoY, infoRight - infoLeft, titleW, centerText, sideText)

        val titleBlockBottom = infoY + h * 0.072f
        val progressY = if (sideText) {
            maxOf(coverBottom, titleBlockBottom) + h * 0.045f
        } else if (layout == AppTheme.LAYOUT_POSTER || layout == AppTheme.LAYOUT_MAGAZINE) {
            maxOf(coverBottom, titleBlockBottom) + h * 0.035f
        } else {
            titleBlockBottom + h * 0.025f
        }
        val progressLeft = margin + w * 0.025f
        val progressRight = w - margin - w * 0.025f
        drawProgress(canvas, t, progressLeft, progressRight, progressY, coverCx, coverCy, coverSize, h)

        val controlsY = progressY + h * 0.085f
        val linearVis = isLinearVis(t.visualizer)
        val visY = controlsY + h * 0.085f
        if (linearVis) {
            val visH = min(h * 0.085f, (h * 0.94f - visY).coerceAtLeast(h * 0.045f))
            drawLinearVisualizer(canvas, t, progressLeft, visY, progressRight, visY + visH)
        }
        drawControls(canvas, t, w, controlsY, margin, h)

        // subtle glass sheen for the entire preview
        val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
        sheen.shader = LinearGradient(0f, 0f, 0f, h * 0.45f,
            intArrayOf(alpha(0xFFFFFFFF.toInt(), 16), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h * 0.45f, sheen)

        canvas.restore()

        stroke.color = alpha(t.accent, 110)
        stroke.strokeWidth = dp(1.2f).coerceAtLeast(1f)
        canvas.drawRoundRect(RectF(0.5f, 0.5f, w - 0.5f, h - 0.5f), radius, radius, stroke)
    }

    private fun isLinearVis(mode: String): Boolean = when (mode) {
        AppTheme.VIS_BARS, AppTheme.VIS_MIRROR, AppTheme.VIS_WAVE,
        AppTheme.VIS_LINES, AppTheme.VIS_SPECTRUM_WAVE -> true
        else -> false
    }

    private fun drawSurfaceCard(canvas: Canvas, t: AppTheme, left: Float, top: Float, right: Float, bottom: Float) {
        if (right <= left || bottom <= top) return
        val style = t.cardStyle
        val r = when (style) {
            AppTheme.CARD_SHARP -> dp(2f)
            AppTheme.CARD_PILL -> (bottom - top) * 0.42f
            AppTheme.CARD_MAGAZINE -> dp(1f)
            AppTheme.CARD_TICKET -> dp(6f)
            else -> dp(14f) * t.cornerScale.coerceIn(0.4f, 1.6f)
        }
        rect.set(left, top, right, bottom)
        when (style) {
            AppTheme.CARD_FLAT, AppTheme.CARD_MAGAZINE -> {
                fill.color = alpha(t.background, 80)
                canvas.drawRoundRect(rect, r, r, fill)
            }
            AppTheme.CARD_OUTLINE -> {
                fill.color = alpha(t.surface, 50)
                canvas.drawRoundRect(rect, r, r, fill)
                stroke.color = alpha(t.accent, 120)
                stroke.strokeWidth = dp(1f).coerceAtLeast(1f)
                canvas.drawRoundRect(rect, r, r, stroke)
            }
            AppTheme.CARD_SOLID -> {
                fill.color = alpha(t.surface, 235)
                canvas.drawRoundRect(rect, r, r, fill)
                stroke.color = alpha(t.textPrimary, 25)
                stroke.strokeWidth = 1f
                canvas.drawRoundRect(rect, r, r, stroke)
            }
            AppTheme.CARD_ELEVATED -> {
                fill.color = alpha(0xFF000000.toInt(), 55)
                canvas.drawRoundRect(RectF(left, top + dp(2f), right, bottom + dp(3f)), r, r, fill)
                fill.color = alpha(t.surface, 230)
                canvas.drawRoundRect(rect, r, r, fill)
            }
            AppTheme.CARD_TICKET -> {
                fill.color = alpha(t.surface, 190)
                canvas.drawRoundRect(rect, r, r, fill)
                stroke.color = alpha(t.accent, 90)
                stroke.strokeWidth = dp(1f).coerceAtLeast(1f)
                stroke.pathEffect = android.graphics.DashPathEffect(floatArrayOf(dp(4f), dp(3f)), 0f)
                canvas.drawRoundRect(rect, r, r, stroke)
                stroke.pathEffect = null
            }
            else -> { // glass and unknown
                fill.color = alpha(t.surface, 130)
                canvas.drawRoundRect(rect, r, r, fill)
                stroke.color = alpha(0xFFFFFFFF.toInt(), 45)
                stroke.strokeWidth = dp(1f).coerceAtLeast(1f)
                canvas.drawRoundRect(rect, r, r, stroke)
            }
        }
    }

    private fun drawTopBar(canvas: Canvas, t: AppTheme, w: Float, h: Float, margin: Float, topY: Float) {
        val barH = h * 0.055f
        val cy = topY + barH / 2f
        // back arrow
        stroke.color = alpha(t.textPrimary, 190)
        stroke.strokeWidth = dp(1.4f).coerceAtLeast(1f)
        stroke.strokeCap = Paint.Cap.ROUND
        val ax = margin + dp(3f)
        canvas.drawLine(ax + dp(4f), cy - dp(4f), ax, cy, stroke)
        canvas.drawLine(ax, cy, ax + dp(4f), cy + dp(4f), stroke)
        // header label
        fill.color = alpha(t.accent, 220)
        canvas.drawRoundRect(RectF(ax + dp(13f), cy - dp(2.2f), ax + dp(13f) + w * 0.20f, cy + dp(2.2f)),
            dp(2f), dp(2f), fill)
        // right icons (theme + queue)
        val iconR = dp(6.5f)
        for (i in 0..1) {
            val ix = w - margin - iconR - i * dp(20f)
            fill.color = alpha(t.textSecondary, 55)
            canvas.drawCircle(ix, cy, iconR, fill)
            fill.color = alpha(t.textPrimary, 190)
            if (i == 0) {
                canvas.drawCircle(ix, cy, iconR * 0.42f, fill)
            } else {
                canvas.drawRoundRect(RectF(ix - iconR * 0.45f, cy - dp(2f), ix + iconR * 0.45f, cy + dp(2f)),
                    dp(1f), dp(1f), fill)
            }
        }
    }

    private fun drawCover(canvas: Canvas, t: AppTheme, layout: String, left: Float, top: Float, size: Float) {
        if (size <= 0f) return
        val cx = left + size / 2f
        val cy = top + size / 2f
        val style = when (layout) {
            AppTheme.LAYOUT_VINYL -> AppTheme.COVER_STYLE_VINYL
            AppTheme.LAYOUT_CIRCLE -> AppTheme.COVER_STYLE_CIRCLE
            AppTheme.LAYOUT_CASSETTE -> AppTheme.COVER_STYLE_FRAME
            else -> t.coverStyle
        }
        val r = size * 0.46f
        val box = RectF(cx - r, cy - r, cx + r, cy + r)

        // glow / floating shadow
        if (t.glow || style == AppTheme.COVER_STYLE_FLOATING || style == AppTheme.COVER_STYLE_GLASS) {
            val glow = Paint(Paint.ANTI_ALIAS_FLAG)
            glow.shader = RadialGradient(cx, cy, r * 1.55f,
                intArrayOf(alpha(t.accent, 80), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
            canvas.drawCircle(cx, cy, r * 1.55f, glow)
        }
        if (style == AppTheme.COVER_STYLE_FLOATING) {
            fill.color = alpha(0xFF000000.toInt(), 70)
            canvas.drawOval(RectF(cx - r * 0.85f, box.bottom + r * 0.02f, cx + r * 0.85f, box.bottom + r * 0.22f), fill)
        }

        if (style == AppTheme.COVER_STYLE_VINYL) {
            // vinyl record
            fill.color = 0xFF0C0C0E.toInt()
            canvas.drawCircle(cx, cy, r, fill)
            stroke.color = alpha(0xFFFFFFFF.toInt(), 28)
            stroke.strokeWidth = dp(0.8f).coerceAtLeast(0.6f)
            for (i in 1..4) canvas.drawCircle(cx, cy, r * (0.32f + i * 0.14f), stroke)
            val labelR = r * 0.34f
            fill.shader = LinearGradient(cx - labelR, cy - labelR, cx + labelR, cy + labelR,
                intArrayOf(t.accent, t.accentSecondary), null, Shader.TileMode.CLAMP)
            canvas.drawCircle(cx, cy, labelR, fill)
            fill.shader = null
            fill.color = alpha(t.background, 220)
            canvas.drawCircle(cx, cy, labelR * 0.20f, fill)
            fill.color = alpha(0xFFFFFFFF.toInt(), 120)
            canvas.drawArc(RectF(cx - r * 0.82f, cy - r * 0.82f, cx + r * 0.82f, cy + r * 0.82f),
                205f, 55f, false, stroke)
            return
        }

        // Clip path by cover style
        val clip = Path()
        when (style) {
            AppTheme.COVER_STYLE_CIRCLE -> clip.addCircle(cx, cy, r, Path.Direction.CW)
            AppTheme.COVER_STYLE_HEX -> clip.addPath(polygon(cx, cy, r * 1.02f, 6, 0f))
            AppTheme.COVER_STYLE_GEM -> clip.addPath(polygon(cx, cy, r * 1.02f, 8, 22.5f))
            AppTheme.COVER_STYLE_MASK -> {
                val cut = r * 0.42f
                clip.moveTo(box.left + cut, box.top)
                clip.lineTo(box.right, box.top)
                clip.lineTo(box.right, box.bottom - cut)
                clip.lineTo(box.right - cut, box.bottom)
                clip.lineTo(box.left, box.bottom)
                clip.lineTo(box.left, box.top + cut)
                clip.close()
            }
            AppTheme.COVER_STYLE_PLAIN, AppTheme.COVER_STYLE_CINEMA -> clip.addRect(box, Path.Direction.CW)
            else -> {
                val cr = when (style) {
                    AppTheme.COVER_STYLE_FRAME -> size * 0.05f
                    AppTheme.COVER_STYLE_METAL -> size * 0.10f
                    AppTheme.COVER_STYLE_GLASS -> size * 0.18f
                    AppTheme.COVER_STYLE_FLOATING -> size * 0.20f
                    else -> size * 0.14f
                }
                clip.addRoundRect(box, cr, cr, Path.Direction.CW)
            }
        }
        canvas.save()
        canvas.clipPath(clip)
        val art = PlaceholderArtDrawable(t, seedText)
        art.bounds = box.left.toInt().let { android.graphics.Rect(it, box.top.toInt(), box.right.toInt(), box.bottom.toInt()) }
        art.draw(canvas)
        canvas.restore()

        // style finishing
        when (style) {
            AppTheme.COVER_STYLE_FRAME -> {
                stroke.color = t.accent
                stroke.strokeWidth = dp(2.2f).coerceAtLeast(1.4f)
                canvas.drawRoundRect(box, size * 0.05f, size * 0.05f, stroke)
                stroke.color = alpha(t.textPrimary, 120)
                stroke.strokeWidth = dp(0.8f).coerceAtLeast(0.7f)
                canvas.drawRoundRect(RectF(box.left + dp(5f), box.top + dp(5f), box.right - dp(5f), box.bottom - dp(5f)),
                    size * 0.03f, size * 0.03f, stroke)
            }
            AppTheme.COVER_STYLE_METAL -> {
                val metal = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.STROKE
                    strokeWidth = dp(3.2f).coerceAtLeast(2f)
                    shader = LinearGradient(box.left, box.top, box.right, box.bottom,
                        intArrayOf(0xFFF5F7FA.toInt(), 0xFF7A828E.toInt(), 0xFFE8ECF2.toInt(), 0xFF6B7380.toInt()),
                        floatArrayOf(0f, 0.4f, 0.65f, 1f), Shader.TileMode.CLAMP)
                }
                canvas.drawRoundRect(box, size * 0.10f, size * 0.10f, metal)
                metal.shader = null
                metal.strokeWidth = dp(1f).coerceAtLeast(0.8f)
                metal.color = alpha(0xFFFFFFFF.toInt(), 110)
                canvas.drawRoundRect(box, size * 0.10f, size * 0.10f, metal)
            }
            AppTheme.COVER_STYLE_GLASS -> {
                fill.color = alpha(0xFFFFFFFF.toInt(), 30)
                canvas.drawRoundRect(box, size * 0.18f, size * 0.18f, fill)
                stroke.color = alpha(0xFFFFFFFF.toInt(), 140)
                stroke.strokeWidth = dp(1.2f).coerceAtLeast(1f)
                canvas.drawRoundRect(box, size * 0.18f, size * 0.18f, stroke)
                val hl = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(box.left, box.top, box.right, box.top + size * 0.5f,
                        intArrayOf(alpha(0xFFFFFFFF.toInt(), 90), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
                }
                canvas.save()
                canvas.clipPath(clip)
                canvas.drawRect(box.left, box.top, box.right, box.top + size * 0.5f, hl)
                canvas.restore()
            }
            AppTheme.COVER_STYLE_FLOATING -> {
                stroke.color = alpha(0xFFFFFFFF.toInt(), 70)
                stroke.strokeWidth = dp(1f).coerceAtLeast(0.8f)
                canvas.drawRoundRect(box, size * 0.20f, size * 0.20f, stroke)
            }
            AppTheme.COVER_STYLE_CINEMA -> {
                fill.color = alpha(0x000000, 210)
                canvas.drawRect(box.left, box.top, box.right, box.top + size * 0.11f, fill)
                canvas.drawRect(box.left, box.bottom - size * 0.11f, box.right, box.bottom, fill)
            }
            AppTheme.COVER_STYLE_CIRCLE -> {
                stroke.color = alpha(t.accent, 170)
                stroke.strokeWidth = dp(1.8f).coerceAtLeast(1.2f)
                canvas.drawCircle(cx, cy, r, stroke)
                stroke.color = alpha(t.textPrimary, 60)
                stroke.strokeWidth = dp(1f)
                canvas.drawCircle(cx, cy, r * 1.08f, stroke)
            }
            AppTheme.COVER_STYLE_ROUNDED -> {
                stroke.color = alpha(0xFFFFFFFF.toInt(), 60)
                stroke.strokeWidth = dp(1f).coerceAtLeast(0.8f)
                canvas.drawRoundRect(box, size * 0.14f, size * 0.14f, stroke)
            }
            AppTheme.COVER_STYLE_HEX, AppTheme.COVER_STYLE_GEM -> {
                stroke.color = alpha(t.accent, 170)
                stroke.strokeWidth = dp(1.4f).coerceAtLeast(1f)
                canvas.drawPath(clip, stroke)
            }
            AppTheme.COVER_STYLE_MASK -> {
                stroke.color = alpha(t.accent, 130)
                stroke.strokeWidth = dp(1.2f).coerceAtLeast(1f)
                canvas.drawPath(clip, stroke)
            }
            else -> {}
        }

        // Cassette shell around the cover
        if (layout == AppTheme.LAYOUT_CASSETTE) {
            val shell = RectF(left - size * 0.05f, top - size * 0.04f, left + size * 1.05f, top + size * 1.16f)
            stroke.color = alpha(t.accent, 190)
            stroke.strokeWidth = dp(1.6f).coerceAtLeast(1.2f)
            canvas.drawRoundRect(shell, dp(5f), dp(5f), stroke)
            fill.color = alpha(t.accent, 170)
            val rr = size * 0.035f
            canvas.drawCircle(left + size * 0.25f, top + size * 1.10f, rr, fill)
            canvas.drawCircle(left + size * 0.75f, top + size * 1.10f, rr, fill)
        }
    }

    private fun polygon(cx: Float, cy: Float, r: Float, sides: Int, startDeg: Float): Path {
        val p = Path()
        for (i in 0 until sides) {
            val a = ((startDeg + i * 360f / sides) * PI / 180.0)
            val x = cx + cos(a).toFloat() * r
            val y = cy + sin(a).toFloat() * r
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.close()
        return p
    }

    private fun drawInfo(canvas: Canvas, t: AppTheme, left: Float, y: Float, width: Float,
                         titleW: Float, center: Boolean, leftAligned: Boolean) {
        val titleH = maxOf(dp(4.5f), width * 0.035f).coerceAtMost(dp(9f))
        val subH = titleH * 0.62f
        val gap = titleH * 0.7f
        val titleLeft = if (center) left + (width - titleW) / 2f else left
        fill.color = t.textPrimary
        canvas.drawRoundRect(RectF(titleLeft, y, titleLeft + titleW, y + titleH), titleH / 2f, titleH / 2f, fill)
        val subW = titleW * 0.62f
        val subLeft = if (center) left + (width - subW) / 2f else left
        fill.color = alpha(t.textSecondary, 230)
        canvas.drawRoundRect(RectF(subLeft, y + titleH + gap, subLeft + subW, y + titleH + gap + subH),
            subH / 2f, subH / 2f, fill)
        if (t.playerLayout == AppTheme.LAYOUT_MAGAZINE || t.playerLayout == AppTheme.LAYOUT_POSTER) {
            fill.color = alpha(t.accent, 220)
            canvas.drawRoundRect(RectF(left, y + titleH + gap + subH + gap * 0.9f,
                left + width * 0.24f, y + titleH + gap + subH + gap * 0.9f + dp(2f)), dp(1f), dp(1f), fill)
        }
        // favorite dot at right of title row
        if (!leftAligned) {
            val hx = left + width - dp(5f)
            val hy = y + titleH / 2f
            fill.color = alpha(t.playing, 200)
            canvas.drawCircle(hx, hy, dp(3.2f), fill)
        }
    }

    private fun drawProgress(canvas: Canvas, t: AppTheme, left: Float, right: Float, y: Float,
                             coverCx: Float, coverCy: Float, coverSize: Float, h: Float) {
        val width = right - left
        if (width <= 0f) return
        val frac = 0.62f
        val style = t.progressStyle
        val trackColor = alpha(t.textSecondary, 75)
        val active = t.accent
        val secondary = t.accentSecondary

        if (style == AppTheme.PROGRESS_RING) {
            val rr = coverSize * 0.56f
            stroke.color = alpha(t.textSecondary, 60)
            stroke.strokeWidth = dp(2f).coerceAtLeast(1.2f)
            canvas.drawCircle(coverCx, coverCy, rr, stroke)
            stroke.color = active
            stroke.strokeWidth = dp(2.6f).coerceAtLeast(1.6f)
            canvas.drawArc(RectF(coverCx - rr, coverCy - rr, coverCx + rr, coverCy + rr), -90f, 360f * frac, false, stroke)
            val a = (-90f + 360f * frac) * PI / 180.0
            fill.color = t.playing
            canvas.drawCircle(coverCx + cos(a).toFloat() * rr, coverCy + sin(a).toFloat() * rr, dp(3f), fill)
        }

        when (style) {
            AppTheme.PROGRESS_WAVE -> {
                val amp = dp(3.4f).coerceAtMost(h * 0.012f)
                val steps = 48
                val activePath = Path()
                val inactivePath = Path()
                val activeEnd = (steps * frac).toInt()
                for (i in 0..steps) {
                    val x = left + width * i / steps
                    val ph = i * 0.55f
                    val dy = sin(ph) * amp
                    if (i == 0) {
                        activePath.moveTo(x, y + dy)
                        inactivePath.moveTo(x, y + dy)
                    } else {
                        if (i <= activeEnd) activePath.lineTo(x, y + dy) else inactivePath.lineTo(x, y + dy)
                    }
                }
                stroke.strokeWidth = dp(1.8f).coerceAtLeast(1.2f)
                stroke.color = trackColor
                canvas.drawPath(inactivePath, stroke)
                stroke.color = active
                canvas.drawPath(activePath, stroke)
            }
            AppTheme.PROGRESS_SPECTRUM -> {
                val bars = 22
                val gap = width / bars * 0.35f
                val bw = width / bars - gap
                for (i in 0 until bars) {
                    val x = left + i * width / bars
                    val activeBar = i < bars * frac
                    val amp = (0.35f + 0.65f * kotlin.math.abs(sin(i * 0.9f + 0.4f))) *
                        if (activeBar) 1f else 0.35f
                    val bh = dp(9f).coerceAtMost(h * 0.028f) * amp
                    fill.color = if (activeBar) blend(active, secondary, i / bars.toFloat()) else trackColor
                    canvas.drawRoundRect(RectF(x, y - bh / 2f, x + bw, y + bh / 2f), bw / 2f, bw / 2f, fill)
                }
            }
            AppTheme.PROGRESS_BLOCKS -> {
                val blocks = 14
                val gap = width / blocks * 0.28f
                val bw = width / blocks - gap
                val activeEnd = (blocks * frac).toInt()
                for (i in 0 until blocks) {
                    val x = left + i * width / blocks
                    fill.color = if (i < activeEnd) blend(active, secondary, i / blocks.toFloat()) else trackColor
                    canvas.drawRoundRect(RectF(x, y - dp(1.6f), x + bw, y + dp(1.6f)), dp(1.5f), dp(1.5f), fill)
                }
            }
            else -> {
                val thick = when (style) {
                    AppTheme.PROGRESS_THIN -> dp(1.4f)
                    AppTheme.PROGRESS_THICK -> dp(5f)
                    else -> dp(2.6f)
                }
                val half = thick / 2f
                if (style == AppTheme.PROGRESS_GLOW || style == AppTheme.PROGRESS_NEON) {
                    val glow = Paint(Paint.ANTI_ALIAS_FLAG)
                    glow.color = alpha(active, if (style == AppTheme.PROGRESS_NEON) 110 else 75)
                    glow.strokeWidth = thick * 3.2f
                    glow.strokeCap = Paint.Cap.ROUND
                    canvas.drawLine(left, y, left + width * frac, y, glow)
                }
                fill.color = trackColor
                canvas.drawRoundRect(RectF(left, y - half, right, y + half), half, half, fill)
                val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                fillPaint.shader = LinearGradient(left, 0f, left + width * frac, 0f,
                    intArrayOf(active, secondary), null, Shader.TileMode.CLAMP)
                canvas.drawRoundRect(RectF(left, y - half, left + width * frac, y + half), half, half, fillPaint)
                if (style == AppTheme.PROGRESS_MOVING) {
                    fill.color = alpha(0xFFFFFFFF.toInt(), 180)
                    canvas.drawCircle(left + width * frac * 0.55f, y, half * 0.85f, fill)
                }
                val thumbX = left + width * frac
                if (style == AppTheme.PROGRESS_GLOW || style == AppTheme.PROGRESS_NEON) {
                    fill.color = alpha(active, 90)
                    canvas.drawCircle(thumbX, y, half * 3.2f, fill)
                }
                fill.color = if (style == AppTheme.PROGRESS_THIN) active else t.playing
                canvas.drawCircle(thumbX, y, if (style == AppTheme.PROGRESS_THIN) dp(1.8f) else dp(2.8f), fill)
            }
        }
    }

    private fun drawLinearVisualizer(canvas: Canvas, t: AppTheme, left: Float, top: Float, right: Float, bottom: Float) {
        val w = right - left
        val h = bottom - top
        if (w <= 0f || h <= 0f) return
        val mode = t.visualizer
        val bars = when (mode) {
            AppTheme.VIS_LINES -> 18
            AppTheme.VIS_SPECTRUM_WAVE -> 26
            else -> 22
        }
        val gap = w / bars * 0.32f
        val bw = w / bars - gap
        val midY = (top + bottom) / 2f
        for (i in 0 until bars) {
            val x = left + i * w / bars
            val v = 0.22f + 0.78f * kotlin.math.abs(sin(i * 0.63f + 0.7f) * cos(i * 0.21f))
            val col = blend(t.accent, t.accentSecondary, i / bars.toFloat())
            when (mode) {
                AppTheme.VIS_WAVE, AppTheme.VIS_SPECTRUM_WAVE -> {
                    val p = Path()
                    val steps = 24
                    for (j in 0..steps) {
                        val px = left + w * j / steps
                        val py = midY + sin(j * 0.65f + i * 0.1f) * h * 0.32f * v
                        if (j == 0) p.moveTo(px, py) else p.lineTo(px, py)
                    }
                    stroke.color = alpha(col, 220)
                    stroke.strokeWidth = dp(1.4f).coerceAtLeast(1f)
                    canvas.drawPath(p, stroke)
                }
                AppTheme.VIS_LINES -> {
                    val lh = h * 0.8f * v
                    stroke.color = alpha(col, 200)
                    stroke.strokeWidth = dp(1.2f).coerceAtLeast(0.9f)
                    canvas.drawLine(x + bw / 2f, midY - lh / 2f, x + bw / 2f, midY + lh / 2f, stroke)
                }
                AppTheme.VIS_MIRROR -> {
                    val bh = h * 0.5f * v
                    fill.color = alpha(col, 220)
                    canvas.drawRoundRect(RectF(x, midY - bh, x + bw, midY), bw / 2f, bw / 2f, fill)
                    fill.color = alpha(col, 120)
                    canvas.drawRoundRect(RectF(x, midY, x + bw, midY + bh * 0.7f), bw / 2f, bw / 2f, fill)
                }
                else -> {
                    val bh = h * 0.85f * v
                    fill.color = alpha(col, 220)
                    canvas.drawRoundRect(RectF(x, bottom - bh, x + bw, bottom), bw / 2f, bw / 2f, fill)
                }
            }
        }
    }

    private fun drawCircularVisualizer(canvas: Canvas, t: AppTheme, cx: Float, cy: Float, baseR: Float, w: Float, h: Float) {
        val mode = t.visualizer
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        when (mode) {
            AppTheme.VIS_CIRCLE, AppTheme.VIS_RADIAL -> {
                val count = 44
                for (i in 0 until count) {
                    val a = i * 2.0 * PI / count
                    val v = 0.25f + 0.75f * kotlin.math.abs(sin(i * 0.7f) * cos(i * 0.23f))
                    val len = baseR * (if (mode == AppTheme.VIS_RADIAL) 0.34f else 0.22f) * v
                    val x1 = cx + cos(a).toFloat() * (baseR * 1.05f)
                    val y1 = cy + sin(a).toFloat() * (baseR * 1.05f)
                    val x2 = cx + cos(a).toFloat() * (baseR * 1.05f + len)
                    val y2 = cy + sin(a).toFloat() * (baseR * 1.05f + len)
                    p.color = alpha(blend(t.accent, t.accentSecondary, i / count.toFloat()), 190)
                    p.strokeWidth = dp(1.5f).coerceAtLeast(1f)
                    p.strokeCap = Paint.Cap.ROUND
                    canvas.drawLine(x1, y1, x2, y2, p)
                }
            }
            AppTheme.VIS_RINGS -> {
                for (i in 0..2) {
                    p.style = Paint.Style.STROKE
                    p.color = alpha(blend(t.accent, t.accentSecondary, i / 3f), 150 - i * 35)
                    p.strokeWidth = dp(1.8f).coerceAtLeast(1f)
                    val rr = baseR * (1.12f + i * 0.10f)
                    canvas.drawArc(RectF(cx - rr, cy - rr, cx + rr, cy + rr), -70f + i * 40f, 220f, false, p)
                }
            }
            AppTheme.VIS_LIQUID -> {
                p.style = Paint.Style.STROKE
                p.color = alpha(t.accent, 190)
                p.strokeWidth = dp(2f).coerceAtLeast(1.2f)
                val path = Path()
                val steps = 60
                for (i in 0..steps) {
                    val a = i * 2.0 * PI / steps
                    val rr = baseR * (1.16f + 0.06f * sin(i * 0.45f))
                    val x = cx + cos(a).toFloat() * rr
                    val y = cy + sin(a).toFloat() * rr
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                canvas.drawPath(path, p)
            }
            AppTheme.VIS_PARTICLES -> {
                for (i in 0 until 28) {
                    val a = i * 2.0 * PI / 28 + 0.3
                    val rr = baseR * (1.14f + 0.16f * kotlin.math.abs(sin(i * 1.3f)))
                    p.color = alpha(if (i % 2 == 0) t.accent else t.accentSecondary, 170)
                    canvas.drawCircle(cx + cos(a).toFloat() * rr, cy + sin(a).toFloat() * rr,
                        dp(1.6f + (i % 3) * 0.7f), p)
                }
            }
            AppTheme.VIS_SHAPES -> {
                for (i in 0 until 16) {
                    val a = i * 2.0 * PI / 16
                    val rr = baseR * 1.22f
                    val x = cx + cos(a).toFloat() * rr
                    val y = cy + sin(a).toFloat() * rr
                    p.color = alpha(blend(t.accent, t.accentSecondary, i / 16f), 170)
                    if (i % 3 == 0) {
                        canvas.drawPath(polygon(x, y, dp(3.4f), 4, i * 20f), p)
                    } else if (i % 3 == 1) {
                        canvas.drawCircle(x, y, dp(2.4f), p)
                    } else {
                        canvas.drawPath(polygon(x, y, dp(3f), 3, i * 30f), p)
                    }
                }
            }
            AppTheme.VIS_AMBIENT -> {
                val glow = Paint(Paint.ANTI_ALIAS_FLAG)
                glow.shader = RadialGradient(cx, cy, baseR * 1.7f,
                    intArrayOf(alpha(t.accent, 80), alpha(t.accentSecondary, 35), Color.TRANSPARENT),
                    floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
                canvas.drawCircle(cx, cy, baseR * 1.7f, glow)
                p.style = Paint.Style.STROKE
                p.color = alpha(t.accent, 90)
                p.strokeWidth = dp(1.2f)
                for (i in 1..2) {
                    val rr = baseR * (1.10f + i * 0.12f)
                    canvas.drawCircle(cx, cy, rr, p)
                }
            }
            else -> {}
        }
    }

    private fun drawControls(canvas: Canvas, t: AppTheme, w: Float, y: Float, margin: Float, h: Float) {
        val r = maxOf(dp(9f), min(w * 0.085f, h * 0.055f))
        val sideR = r * 0.58f
        val spacing = r * 2.55f
        val total = spacing * 4f + r * 2f
        val startX = when (t.controlsAlign) {
            AppTheme.ALIGN_START -> margin + r + dp(4f)
            AppTheme.ALIGN_END -> w - margin - total + r
            else -> (w - total) / 2f + r
        }
        val cy = y.coerceAtMost(h - h * 0.07f)
        // Play button
        val playX = startX + spacing * 2f
        fill.color = alpha(0x000000, 70)
        if (t.glow) {
            val glow = Paint(Paint.ANTI_ALIAS_FLAG)
            glow.color = alpha(t.accent, 70)
            canvas.drawCircle(playX, cy, r * 1.55f, glow)
        }
        fill.color = t.buttonBg
        when (t.buttonShape) {
            AppTheme.SHAPE_CIRCLE -> canvas.drawCircle(playX, cy, r, fill)
            AppTheme.SHAPE_SQUARE -> canvas.drawRoundRect(RectF(playX - r, cy - r, playX + r, cy + r), dp(3f), dp(3f), fill)
            else -> canvas.drawRoundRect(RectF(playX - r, cy - r, playX + r, cy + r), r * 0.42f, r * 0.42f, fill)
        }
        val icon = t.buttonIcon
        val tri = Path().apply {
            moveTo(playX - r * 0.28f, cy - r * 0.38f)
            lineTo(playX + r * 0.42f, cy)
            lineTo(playX - r * 0.28f, cy + r * 0.38f)
            close()
        }
        fill.color = icon
        canvas.drawPath(tri, fill)

        // Side controls
        val xs = floatArrayOf(startX, startX + spacing, startX + spacing * 3f, startX + spacing * 4f)
        for ((idx, x) in xs.withIndex()) {
            fill.color = alpha(t.textPrimary, 30)
            canvas.drawCircle(x, cy, sideR, fill)
            stroke.color = alpha(t.textPrimary, if (idx == 0) 200 else 160)
            stroke.strokeWidth = dp(1.3f).coerceAtLeast(1f)
            stroke.strokeCap = Paint.Cap.ROUND
            when (idx) {
                0, 3 -> { // shuffle / repeat: crossed arrows simplified
                    val s = sideR * 0.45f
                    canvas.drawLine(x - s, cy - s * 0.5f, x + s, cy + s * 0.5f, stroke)
                    canvas.drawLine(x - s, cy + s * 0.5f, x + s, cy - s * 0.5f, stroke)
                }
                1 -> { // prev
                    val s = sideR * 0.42f
                    canvas.drawLine(x - s * 0.6f, cy, x + s * 0.7f, cy, stroke)
                    canvas.drawLine(x - s * 0.7f, cy - s * 0.7f, x - s * 0.7f, cy + s * 0.7f, stroke)
                    canvas.drawLine(x - s * 0.5f, cy, x - s * 1.2f, cy, stroke)
                }
                else -> { // next
                    val s = sideR * 0.42f
                    canvas.drawLine(x - s * 0.7f, cy, x + s * 0.6f, cy, stroke)
                    canvas.drawLine(x + s * 0.7f, cy - s * 0.7f, x + s * 0.7f, cy + s * 0.7f, stroke)
                    canvas.drawLine(x + s * 0.5f, cy, x + s * 1.2f, cy, stroke)
                }
            }
        }
    }
}
