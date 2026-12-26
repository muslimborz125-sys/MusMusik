package com.musmusik.app

import android.content.Context
import android.graphics.*
import android.text.TextPaint
import android.text.TextUtils
import android.util.AttributeSet
import android.view.View
import kotlin.math.min

/** Detached player widgets share one bounded demo clock, without an audio session. */
class ThemePreviewView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {
    private var spec = defaultTheme()
    private var seed = "After the Rain"
    private val scene = SceneFrame(this)
    private val album = AlbumBackdrop()
    private val ink = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val cover by lazy { ArtworkView(context).also { it.setAnimateAllowed(false) } }
    private val slider by lazy { WaveSeekBar(context).also { it.setAnimateAllowed(false) } }
    private val analyzer by lazy { VisualizerView(context).also { it.setReducedMotion(true) } }
    private var playDemo = false
    private var started = 0L
    private var reusableFace: android.graphics.drawable.Drawable? = null
    private var reusableSide: android.graphics.drawable.Drawable? = null

    fun demo(selected: Boolean) {
        playDemo = selected && Motion.enabled(context, spec)
        started = android.os.SystemClock.uptimeMillis()
        invalidate()
    }

    var component = ""
        set(value) { field = value; invalidate() }

    fun setTheme(t: AppTheme) {
        if (spec == t) return
        spec = t
        album.clear()
        reusableFace = null
        reusableSide = null
        invalidate()
    }
    fun setSeedText(text: String) {
        seed = text
        invalidate()
    }
    override fun onDetachedFromWindow() {
        album.clear()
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
        val running = playDemo && isShown && windowVisibility == VISIBLE
        val phase = if (running) ((android.os.SystemClock.uptimeMillis() - started) % 60000) * .001f else .3f
        if (running) postInvalidateDelayed(50)
        val fraction = if (running) (.42f + .38f * kotlin.math.sin(phase * 1.4f)) else .42f
        val w = 360f
        val h = height * w / width
        val portrait = h > 405f
        val layout = t.playerLayout
        val wide = !portrait && whole
        val outer = min(width, height) * .067f
        c.save()
        c.clipPath(Path().apply { addRoundRect(0f, 0f, width.toFloat(), height.toFloat(), outer, outer, Path.Direction.CW) })
        if (whole && layout == StudioCollection.IMMERSIVE && t.imageUri.isBlank()) {
            val identity = PlayerEngine.currentUri() ?: t.id
            album.draw(c, t, PlayerEngine.cover, identity.hashCode(), width, height, 430)
        } else if (component !in listOf("coverStyle", "visualizer", "progressStyle", "typography", "buttonShape", "controlFinish")) {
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
            ink.typeface = ThemeUi.typeface(t, bold, context)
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
            cover.setPlaybackFraction(fraction)
            if (t.hasDial && whole && style == t.coverStyle) {
                val diameter = side * t.dialCoverFraction()
                val pad = (side - diameter) * .5f
                widget(c, cover, x + pad, y + pad, diameter, diameter)
                slider.setTheme(t)
                slider.setMaxDuration(100)
                slider.setProgressMs((fraction * 100).toInt())
                widget(c, slider, x, y, side, side)
            } else widget(c, cover, x, y, side, side)
        }
        fun seek(x: Float, y: Float, width: Float, height: Float) {
            slider.setTheme(t)
            slider.showSample(phase)
            slider.setMaxDuration(100)
            slider.setProgressMs((fraction * 100).toInt())
            widget(c, slider, x, y, width, height)
        }
        fun vis(x: Float, y: Float, width: Float, height: Float) {
            if (t.visualizer == AppTheme.VIS_OFF) return
            analyzer.setTheme(t)
            analyzer.setMode(t.visualizer)
            analyzer.setPreviewSample(phase)
            if (t.visualizerOpacity < 100) c.saveLayerAlpha(x, y, x + width, y + height, t.visualizerOpacity * 255 / 100)
            widget(c, analyzer, x, y, width, height)
            if (t.visualizerOpacity < 100) c.restore()
        }
        fun material(bg: android.graphics.drawable.Drawable, x: Float, y: Float, w: Float, h: Float, d: Float) {
            c.save()
            c.translate(x, y)
            c.scale(1/d, 1/d)
            bg.setBounds(0, 0, (w*d).toInt(), (h*d).toInt())
            bg.draw(c)
            c.restore()
        }
        fun controls(cx: Float, cy: Float, scale: Float) {
            val r = 30f * scale
            val main = reusableFace ?: Transport.face(t, true, 1f).also { reusableFace = it }
            val other = reusableSide ?: Transport.face(t, false, 1f).also { reusableSide = it }
            fun key(res: Int, x: Float, size: Float, symbol: Float) {
                val primary = res == R.drawable.ic_play
                material(if (primary) main else other, x-size/2f, cy-size/2f, size, size, 1f)
                icon(res, x, cy, symbol, if (Atelier.custom(t.controlFinish)) MaterialFace.symbol(t, primary) else if (primary) ThemeUi.readable(t.buttonIcon, t.buttonBg) else t.textPrimary)
            }
            key(R.drawable.ic_play, cx, r*2, r)
            key(R.drawable.ic_prev, cx - 62*scale, 46*scale, 24*scale)
            key(R.drawable.ic_next, cx + 62*scale, 46*scale, 24*scale)
            key(R.drawable.ic_shuffle, cx - 113*scale, 42*scale, 19*scale)
            key(R.drawable.ic_repeat, cx + 113*scale, 42*scale, 19*scale)
        }
        val list = component == "libraryLayout"
        val linear = t.visualizer in Atelier.linear || t.visualizer in listOf("bars", "mirror", "wave", "lines", "spectrum_wave",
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
            } else {
                val vh = if (t.visualizer == "meter") min(h - 14f, 100f) else h - 20f
                vis(12f, (h - vh) / 2f, 336f, vh)
            }
            component == "buttonShape" || component == "controlsAlign" || component == "controlFinish" -> {
                val cx = when (t.controlsAlign) { "start" -> 139f; "end" -> 221f; else -> 180f }
                controls(cx, h * .5f, 1f)
            }
            component == "typography" -> {
                text("Музыка", 20f, h * .51f, 320f, 58f, true, t.textPrimary)
                text("After the Rain", 22f, h * .75f, 320f, 31f, false, t.textSecondary)
            }
            component == "cardStyle" -> {
                val top = h * .21f
                val ch = h * .58f
                val outline = ThemeUi.glassCard(t, 22f, 85)
                if (t.cardStyle == "elevated") box(26f, top+9, 316f, ch, 22f, 0x66000000)
                material(outline, 22f, top, 316f, ch, resources.displayMetrics.density)
                val side = min(ch - 20, 98f)
                art(34f, (h-side)/2, side)
                text("Музыка", 44+side, h*.49f, 260-side, 30f, true, t.textPrimary)
                text("Альбом", 44+side, h*.49f + 30, 260-side, 22f, false, t.textSecondary)
            }
            component == "miniStyle" -> {
                val mh = when (t.miniStyle) { "strip" -> 54f; "sleeve" -> 94f; else -> 75f }
                val top = (h - mh) * .5f
                material(ThemeUi.miniBackground(t), 8f, top, 344f, mh, resources.displayMetrics.density)
                art(15f, top + 5, mh - 10)
                val pulse = t.miniStyle == "pulse"
                text("Nocturne", mh + 10f, h * .5f + 7, (if (pulse) 170f else 225f) - mh, 23f, true, t.textPrimary)
                if (pulse) {
                    analyzer.setTheme(t)
                    analyzer.setMode("mini")
                    analyzer.setPreviewSample(phase)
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
                val rightHandArt = !wide && (layout == StudioCollection.IMMERSIVE ||
                    (layout == StudioCollection.SCENE && t.backgroundStyle in rightAlignedScenes))
                val baseSide = when {
                    wide -> min(h*.66f, 137f)
                    sideText -> if (deck || layout == "split") 99f else 77f
                    layout == StudioCollection.GALLERY -> 104f
                    reactor -> 70f
                    layout == "minimal" -> 130f
                    else -> min(h*.40f, 246f)
                }
                val sizeFactor = when (t.coverSize) { "small" -> .76f; "medium" -> .9f; "large" -> 1.12f; else -> 1f }
                val densityFactor = when (t.density) { "compact" -> .86f; "spacious" -> 1.08f; else -> 1f }
                val side = (baseSide * t.coverScale / 100f * densityFactor * sizeFactor)
                    .coerceAtMost(if (wide) min(130f, h*.85f) else if (sideText) 107f else min(h*.45f, 297f))
                val cx = if (wide) 242f else when (t.controlsAlign) { "start" -> 153f; "end" -> 207f; else -> 180f }
                val cy = if (wide) h*.78f else if (t.controlsPosition == "top") 86f else h - 80f
                val ty = when {
                    wide -> h*.35f
                    print || reactor -> 92f
                    layout == "split" || layout == "compact" -> h*.355f
                    else -> h - 226f
                }
                val left = when {
                    wide -> 13f
                    rightHandArt -> w - 20 - side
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
                if (wide || layout == "glass") {
                    val l = if (wide) 142f else 11f
                    val y = if (wide) 8f else if (layout == "glass") 55f else ty - 50
                    box(l, y, w-l-10, h-y-12, 21f, ThemeUi.withAlpha(t.surface, if (wide) 190 else 96))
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
                val tx = if (wide) 153f else if (sideText && !rightHandArt) left+side+10 else 23f
                val available = if (rightHandArt) left - tx - 8f else w - tx - 20f
                val label = PlayerEngine.title.ifBlank { if (seed == t.name) "After the Rain" else seed }
                text(label, tx, ty, available, if (wide) 19f else if (print) 32f else 23f, true, t.textPrimary)
                text(PlayerEngine.artist ?: "MusMusik", tx, ty+23, available, if (wide) 13f else 16f, false, t.textSecondary)
                if (!wide) {
                    icon(R.drawable.heart_empty, 105f, h-22f, 19f)
                    text("Таймер", 151f, h-17f, 67f, 14f, true, t.textSecondary)
                    icon(R.drawable.ic_stop, 255f, h-22f, 18f)
                }
                if (linear && !wide) {
                    if (reactor) vis(104f, h-238f, 226f, 56f)
                    else vis(25f, h-191f, w-50, if (t.visualizer == "meter") 49f else 36f)
                }
                if (!t.hasDial) seek(if (wide) 148f else 12f, if (wide) h*.47f else h-155, if (wide) 196f else 336f, if (wide) 32f else 39f)
                controls(cx, cy, (if (wide) .68f else 1f) * densityFactor.coerceAtMost(1.05f))
            }
        }
        c.restore()
    }
}
