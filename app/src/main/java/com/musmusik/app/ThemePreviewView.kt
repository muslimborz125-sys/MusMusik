package com.musmusik.app

import android.content.Context
import android.graphics.*
import android.text.TextPaint
import android.text.TextUtils
import android.util.AttributeSet
import android.view.View
import kotlin.math.min

/** Static miniature using the real cover, seek and visualizer views.
 * None is attached to a window or starts an audio session or animation timer. */
class ThemePreviewView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {
    private var spec = defaultTheme()
    private var seed = "After the Rain"
    private val scene = SceneFrame(this)
    private val ink = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val cover by lazy { ArtworkView(context).also { it.setAnimateAllowed(false) } }
    private val slider by lazy { WaveSeekBar(context).also { it.setAnimateAllowed(false) } }
    private val analyzer by lazy { VisualizerView(context).also { it.setReducedMotion(true) } }
    var component = ""
        set(value) { field = value; invalidate() }

    fun setTheme(t: AppTheme) {
        if (spec == t) return
        spec = t
        invalidate()
    }
    fun setSeedText(text: String) {
        seed = text
        invalidate()
    }
    override fun onDetachedFromWindow() {
        scene.clear()
        super.onDetachedFromWindow()
    }

    private fun widget(c: Canvas, v: View, l: Float, y: Float, w: Float, h: Float) {
        val scale = resources.displayMetrics.density
        val widthPx = (w * scale).toInt().coerceAtLeast(1)
        val heightPx = (h * scale).toInt().coerceAtLeast(1)
        v.layout(0, 0, widthPx, heightPx)
        c.save()
        c.translate(l, y)
        c.scale(1f / scale, 1f / scale)
        v.draw(c)
        c.restore()
    }

    override fun onDraw(c: Canvas) {
        if (width <= 0 || height <= 0) return
        val t = spec
        val whole = component.isEmpty()
        val w = 360f
        val h = height * w / width
        val portrait = h > 405f
        val layout = t.playerLayout
        val wide = !portrait && whole
        val outer = min(width, height) * .067f
        c.save()
        c.clipPath(Path().apply { addRoundRect(0f, 0f, width.toFloat(), height.toFloat(), outer, outer, Path.Direction.CW) })
        if (component !in listOf("coverStyle", "visualizer", "progressStyle", "miniStyle", "typography", "buttonShape")) {
            scene.draw(c, t, width, height, if (width > height) 640 else 430)
        } else c.drawColor(t.background)
        c.scale(width / w, width / w)

        fun box(x: Float, y: Float, bw: Float, bh: Float, radius: Float, color: Int) {
            ink.color = color
            c.drawRoundRect(x, y, x + bw, y + bh, radius, radius, ink)
        }
        fun text(str: String, x: Float, y: Float, max: Float, size: Float, bold: Boolean, color: Int) {
            ink.color = color
            ink.textSize = size
            ink.typeface = ThemeUi.typeface(t, bold)
            c.drawText(TextUtils.ellipsize(str, ink, max.coerceAtLeast(1f), TextUtils.TruncateAt.END).toString(), x, y, ink)
        }
        fun icon(res: Int, x: Float, y: Float, size: Float, tint: Int = t.textPrimary) {
            val drawable = context.getDrawable(res)?.mutate() ?: return
            drawable.setTint(tint)
            drawable.setBounds((x - size / 2).toInt(), (y - size / 2).toInt(), (x + size / 2).toInt(), (y + size / 2).toInt())
            drawable.draw(c)
        }
        fun art(x: Float, y: Float, side: Float, style: String = t.coverStyle) {
            cover.setTheme(t)
            cover.setForcedStyle(style)
            cover.setCover(PlayerEngine.cover, seed)
            if (t.hasDial && whole && style == t.coverStyle) {
                val diameter = side * t.dialCoverFraction()
                val pad = (side - diameter) * .5f
                widget(c, cover, x + pad, y + pad, diameter, diameter)
                slider.setTheme(t)
                slider.setMaxDuration(100)
                slider.setProgressMs(42)
                widget(c, slider, x, y, side, side)
            } else widget(c, cover, x, y, side, side)
        }
        fun seek(x: Float, y: Float, width: Float, height: Float) {
            slider.setTheme(t)
            slider.setMaxDuration(100)
            slider.setProgressMs(42)
            widget(c, slider, x, y, width, height)
        }
        fun vis(x: Float, y: Float, width: Float, height: Float) {
            if (t.visualizer == AppTheme.VIS_OFF) return
            analyzer.setTheme(t)
            analyzer.setMode(t.visualizer)
            analyzer.setPreviewSample()
            widget(c, analyzer, x, y, width, height)
        }
        fun controls(cx: Float, cy: Float, scale: Float) {
            val r = 28f * scale
            val radius = when (t.buttonShape) { "square" -> r * .12f; "circle" -> r; else -> r * .52f }
            box(cx-r, cy-r, r*2, r*2, radius, t.buttonBg)
            icon(R.drawable.ic_play, cx, cy, r, ThemeCustomization.contrastText(t.buttonBg))
            icon(R.drawable.ic_prev, cx - 66*scale, cy, 29*scale)
            icon(R.drawable.ic_next, cx + 66*scale, cy, 29*scale)
            icon(R.drawable.ic_shuffle, cx - 119*scale, cy, 20*scale, t.textSecondary)
            icon(R.drawable.ic_repeat, cx + 119*scale, cy, 20*scale, t.textSecondary)
        }
        val list = component == "libraryLayout" || component == "cardStyle"
        val linear = t.visualizer in listOf("bars", "mirror", "wave", "lines", "spectrum_wave",
            "wave_particle", "frequency_band", "spatial_3d", "heart_beat", "meter")
        when {
            component == "coverStyle" || component == "coverSize" -> {
                val side = min(w, h) * when (t.coverSize) { "small" -> .54f; "medium" -> .7f; "large" -> .99f; else -> .89f }
                art((w - side) * .5f, (h - side) * .5f, side)
            }
            component == "progressStyle" -> if (t.hasDial) {
                val side = min(w, h) * .97f
                val inner = side * t.dialCoverFraction()
                art((w-inner)/2, (h-inner)/2, inner)
                seek((w-side)/2, (h-side)/2, side, side)
            } else seek(12f, h * .33f, 336f, h * .34f)
            component == "visualizer" -> if (t.visualizer == "off") {
                text("Выкл.", 118f, h * .56f, 190f, 40f, true, t.textPrimary)
            } else vis(12f, 10f, 336f, h - 20)
            component == "buttonShape" || component == "controlsAlign" -> {
                val cx = when (t.controlsAlign) { "start" -> 135f; "end" -> 225f; else -> 180f }
                controls(cx, h * .5f, 1f)
            }
            component == "typography" -> {
                text("Музыка", 20f, h * .51f, 320f, 58f, true, t.textPrimary)
                text("After the Rain", 22f, h * .75f, 320f, 31f, false, t.textSecondary)
            }
            component == "miniStyle" -> {
                val mh = when (t.miniStyle) { "strip" -> 54f; "sleeve" -> 94f; else -> 75f }
                val top = (h - mh) * .5f
                val fill = when (t.miniStyle) {
                    "glass" -> ThemeUi.withAlpha(t.surface, 170)
                    "gradient" -> ThemeUi.blend(t.accent, t.surface, .66f)
                    else -> t.surface
                }
                box(8f, top, 344f, mh, if (t.miniStyle == "float") mh * .46f else mh * .15f, fill)
                art(15f, top + 5, mh - 10)
                val pulse = t.miniStyle == "pulse"
                text("Nocturne", mh + 10f, h * .5f + 7, (if (pulse) 170f else 225f) - mh, 23f, true, t.textPrimary)
                if (pulse) {
                    analyzer.setTheme(t)
                    analyzer.setMode("mini")
                    analyzer.setPreviewSample()
                    widget(c, analyzer, 188f, h * .5f - 19, 42f, 38f)
                }
                icon(R.drawable.ic_prev, 250f, h * .5f, 22f)
                icon(R.drawable.ic_play, 290f, h * .5f, 27f, t.accent)
                icon(R.drawable.ic_next, 328f, h * .5f, 22f)
            }
            list -> {
                val n = if (t.libraryLayout == "gallery") 3 else 2
                if (t.libraryLayout in listOf("grid", "gallery")) {
                    for (i in 0 until n) {
                        val side = 330f/n
                        art(12f+i*side, 8f, side)
                        text(if (i == 0) "Amber" else "Radio", 20f+i*side, side+30, side-10, 21f, true, t.textPrimary)
                    }
                } else {
                    val count = when (t.libraryLayout) { "compact" -> 4; "art" -> 2; else -> 3 }
                    val rowH = (h - 16)/count
                    for (i in 0 until count) {
                        val top = 8f + i*rowH
                        box(10f, top, 340f, rowH - 5, ThemeUi.cornerRadius(t, 16f),
                            if (i == 0) ThemeUi.blend(t.surface, t.accent, .2f) else t.surface)
                        if (t.libraryLayout != "minimal") art(14f, top, rowH - 5)
                        text(if (i == 0) "After the Rain" else "Midnight", if (t.libraryLayout == "minimal") 28f else rowH + 19,
                            top + rowH*.59f, 198f, 22f, true, t.textPrimary)
                        icon(R.drawable.ic_more_vert, 323f, top + rowH*.46f, 23f)
                    }
                }
            }
            component in listOf("backgroundStyle", "texture", "decoration") -> Unit
            else -> {
                val station = layout == StudioCollection.STATION
                val deck = layout == StudioCollection.DECK
                val reactor = layout == StudioCollection.REACTOR
                val print = layout in listOf(StudioCollection.TYPE, "poster", "magazine")
                val sideText = layout in listOf(StudioCollection.SCENE, StudioCollection.IMMERSIVE, "compact", "split", StudioCollection.DECK) || station
                val side = when {
                    wide -> min(h*.66f, 137f)
                    sideText -> if (deck || layout == "split") 99f else 77f
                    layout == StudioCollection.GALLERY -> 104f
                    reactor -> 70f
                    layout == "minimal" -> 130f
                    else -> min(h*.40f, 246f)
                }
                val cx = if (wide) 242f else 180f
                val cy = if (wide) h*.78f else if (t.controlsPosition == "top") 86f else h - 80f
                val ty = when {
                    wide -> h*.35f
                    print || reactor -> 92f
                    layout == "split" || layout == "compact" -> h*.355f
                    else -> h - 226f
                }
                val left = when {
                    wide -> 13f
                    sideText || layout == StudioCollection.GALLERY || reactor -> 18f
                    layout == StudioCollection.TYPE || layout == StudioCollection.SLEEVE -> w - 24 - side
                    else -> (w-side)/2
                }
                val top = when {
                    wide -> (h-side)/2f
                    sideText -> ty-32f
                    reactor -> h-245f
                    layout == StudioCollection.GALLERY -> ty-side-6
                    print -> 144f
                    else -> (h-side-212f)*.51f + 24
                }
                if (wide || station || deck || layout == "glass") {
                    val l = if (wide) 142f else 11f
                    val y = if (wide) 8f else if (layout == "glass") 55f else ty - 50
                    box(l, y, w-l-10, h-y-12, 21f, ThemeUi.withAlpha(t.surface, if (wide) 221 else 189))
                }
                if (!wide) {
                    icon(R.drawable.ic_arrow_back, 30f, 31f, 25f)
                    text(t.name, 58f, 38f, 191f, 17f, true, t.textPrimary)
                    icon(R.drawable.ic_palette, 283f, 31f, 24f)
                    icon(R.drawable.ic_queue, 330f, 31f, 25f)
                }
                if (!linear) vis(left-side*.26f, top-side*.26f, side*1.52f, side*1.52f)
                art(left, top, side)
                if (layout == StudioCollection.SLEEVE && !wide) art(16f, top + side*.05f, side*.89f, "plain")
                val tx = if (wide) 153f else if (sideText) left+side+10 else 23f
                val available = w - tx - if (wide) 20f else 64f
                val label = PlayerEngine.title.ifBlank { if (seed == t.name) "After the Rain" else seed }
                text(label, tx, ty, available, if (wide) 19f else if (print) 32f else 23f, true, t.textPrimary)
                text(PlayerEngine.artist ?: "MusMusik", tx, ty+23, available, if (wide) 13f else 16f, false, t.textSecondary)
                if (!wide) icon(R.drawable.heart_empty, w-39, ty+3, 26f)
                if (linear && !wide) {
                    if (reactor) vis(104f, h-238f, 226f, 56f)
                    else vis(25f, h-191f, w-50, if (t.visualizer == "meter") 49f else 36f)
                }
                if (!t.hasDial) seek(if (wide) 148f else 12f, if (wide) h*.47f else h-155, if (wide) 196f else 336f, if (wide) 32f else 39f)
                controls(cx, cy, if (wide) .68f else 1f)
            }
        }
        c.restore()
    }
}
