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
    private val atmosphere by lazy { Atmosphere() }
    private val visibleArea = Rect()
    private val mask = Path()
    private var playDemo = false
    private var started = 0L
    private var reusableFace: android.graphics.drawable.Drawable? = null
    private var reusableSide: android.graphics.drawable.Drawable? = null
    private var scrimTheme: AppTheme? = null
    private var scrimHeight = 0f
    private val scrimInk = Paint()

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
        val running = playDemo && isShown && windowVisibility == VISIBLE && getLocalVisibleRect(visibleArea)
        val phase = if (running) ((android.os.SystemClock.uptimeMillis() - started) % 60000) * .001f else .3f
        if (running) postInvalidateDelayed(83)
        val fraction = if (running) (.42f + phase / 225f) else .42f
        val w = 360f
        // Preserve the portrait composition in landscape editor slots. The space
        // beside it shows the selected components enlarged for easier inspection.
        val wide = whole && height * w / width < 525f
        val sceneWidth = if (wide) (height/2).coerceAtLeast(1) else width
        val h = height * w / sceneWidth
        val layout = t.playerLayout
        val outer = min(width, height) * .067f
        c.save()
        c.clipPath(mask.apply { rewind(); addRoundRect(0f, 0f, width.toFloat(), height.toFloat(), outer, outer, Path.Direction.CW) })
        if (wide) c.drawColor(t.background)
        c.save()
        c.clipRect(0,0,sceneWidth,height)
        if (whole && layout == StudioCollection.IMMERSIVE && t.imageUri.isBlank()) {
            val identity = PlayerEngine.currentUri() ?: t.id
            album.draw(c, t, PlayerEngine.cover, identity.hashCode(), sceneWidth, height, 430)
        } else if (component !in listOf("coverStyle", "visualizer", "progressStyle", "typography", "buttonShape", "controlFinish")) {
            scene.draw(c, t, sceneWidth, height, if (width > height) 640 else 430)
            if (running && t.showParticles && t.motionIntensity > 0) {
                val kind = Atmosphere.kind(t)
                if (kind.isNotEmpty()) atmosphere.draw(c,t,kind,(phase*1000).toLong(),sceneWidth,height)
            }
        } else c.drawColor(t.background)
        c.restore()
        c.save()
        c.clipRect(0,0,sceneWidth,height)
        c.scale(sceneWidth / w, sceneWidth / w)
        if (whole) {
            if (scrimTheme != t || scrimHeight != h) {
                scrimTheme = t
                scrimHeight = h
                scrimInk.shader = PlayerSceneScrim.gradient(t,h)
            }
            if (scrimInk.shader != null) c.drawRect(0f,0f,w,h,scrimInk)
        }

        fun box(x: Float, y: Float, bw: Float, bh: Float, radius: Float, color: Int) {
            ink.color = color
            c.drawRoundRect(x, y, x + bw, y + bh, radius, radius, ink)
        }
        fun text(str: String, x: Float, y: Float, max: Float, size: Float, bold: Boolean, color: Int) {
            ink.color = color
            ink.textSize = size
            ink.typeface = ThemeUi.typeface(t, bold, context)
            val label = TextUtils.ellipsize(str, ink, max.coerceAtLeast(1f), TextUtils.TruncateAt.END).toString()
            c.drawText(label, if (ink.textAlign == Paint.Align.CENTER) x + max*.5f else x, y, ink)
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
            val artworkLabel = PlayerEngine.title.ifBlank { if (seed == t.name) "After the Rain" else seed }
            cover.setCover(PlayerEngine.cover, artworkLabel)
            cover.setPlaybackFraction(fraction)
            if (t.hasDial && whole && style == t.coverStyle) {
                val diameter = side * t.dialCoverFraction()
                val pad = (side - diameter) * .5f
                widget(c, cover, x + pad, y + pad, diameter, diameter)
                slider.setTheme(t)
                slider.setMaxDuration(225000)
                slider.setProgressMs((fraction * 225000).toInt())
                widget(c, slider, x, y, side, side)
            } else widget(c, cover, x, y, side, side)
        }
        fun seek(x: Float, y: Float, width: Float, height: Float) {
            slider.setTheme(t)
            slider.showSample(phase)
            slider.setMaxDuration(225000)
            slider.setProgressMs((fraction * 225000).toInt())
            widget(c, slider, x, y, width, height)
        }
        fun vis(x: Float, y: Float, width: Float, height: Float) {
            if (t.visualizer == AppTheme.VIS_OFF) return
            analyzer.setTheme(t)
            analyzer.setMode(t.visualizer)
            analyzer.setReducedMotion(!running)
            analyzer.setPreviewSample(phase)
            if (whole && !linearVis(t.visualizer)) {
                val d = resources.displayMetrics.density
                val radius = if(t.hasDial) .78f*.455f else PlayerSceneScrim.radialCoverFraction(t)*.477f
                analyzer.setStage(width*d*.5f,height*d*.5f,min(width,height)*d*radius)
            } else analyzer.clearStage()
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
        val transport = transportGeometry(t, 360, h < 700f ||
            layout == StudioCollection.TYPE || (layout == StudioCollection.SCENE &&
                t.backgroundStyle in setOf("silver_lines","scene_e4","scene_d2")))
        fun controls(cx: Float, cy: Float, scale: Float) {
            val main = reusableFace ?: Transport.face(t, true, 1f).also { reusableFace = it }
            val other = reusableSide ?: Transport.face(t, false, 1f).also { reusableSide = it }
            fun key(res: Int, x: Float, size: Float, symbol: Float) {
                if (KeyArt.supports(t)) {
                    KeyArt.draw(c,context,t,res,x,cy,size)
                    return
                }
                val primary = res == R.drawable.ic_play || res == R.drawable.ic_pause ||
                    (!t.isStandard && (res == R.drawable.ic_prev || res == R.drawable.ic_next))
                material(if (primary) main else other, x-size/2f, cy-size/2f, size, size, 1f)
                icon(res, x, cy, symbol, if (primary) ThemeUi.readable(t.buttonIcon, t.buttonBg) else t.textPrimary)
            }
            key(if (running && KeyArt.supports(t)) R.drawable.ic_pause else R.drawable.ic_play,
                cx, transport.play*scale, transport.play*.5f*scale)
            val skipOffset = transport.skipOffset*scale
            key(R.drawable.ic_prev, cx-skipOffset, transport.skip*scale, transport.skip*.5f*scale)
            key(R.drawable.ic_next, cx+skipOffset, transport.skip*scale, transport.skip*.5f*scale)
            val utilityOffset = transport.utilityOffset*scale
            key(R.drawable.ic_shuffle, cx-utilityOffset, transport.utility*scale, transport.utility*.46f*scale)
            key(R.drawable.ic_repeat, cx+utilityOffset, transport.utility*scale, transport.utility*.46f*scale)
        }
        fun controlCenter(): Float {
            val edge = when (layout) {
                AppTheme.LAYOUT_GLASS, AppTheme.LAYOUT_VINYL, AppTheme.LAYOUT_CASSETTE -> 26f
                AppTheme.LAYOUT_COMPACT -> 24f
                StudioCollection.STATION -> 18f
                else -> 12f
            }
            return when(t.controlsAlign) {
                AppTheme.ALIGN_START -> edge + transport.width/2f
                AppTheme.ALIGN_END -> w - edge - transport.width/2f
                else -> w/2f
            }
        }
        val list = component == "libraryLayout"
        val linear = linearVis(t.visualizer)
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
                val cx = controlCenter()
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
                val textWidth = (if (pulse) 170f else 225f) - mh
                text("Nocturne", mh + 10f, h * .5f - 3, textWidth, 19f, true, t.textPrimary)
                text("MusMusik", mh + 10f, h * .5f + 16, textWidth, 14f, false, t.textSecondary)
                box(24f, top + mh - 3, 312f, 3f, 1f, ThemeUi.withAlpha(t.textPrimary, 42))
                box(24f, top + mh - 3, 124f, 3f, 1f, t.accent)
                if (pulse) {
                    analyzer.setTheme(t)
                    analyzer.setMode("mini")
                    analyzer.setReducedMotion(!running)
                    analyzer.setPreviewSample(phase)
                    widget(c, analyzer, 188f, h * .5f - 19, 42f, 38f)
                }
                if (KeyArt.supports(t)) {
                    KeyArt.draw(c,context,t,R.drawable.ic_prev,249f,h*.5f,36f)
                    KeyArt.draw(c,context,t,R.drawable.ic_play,289f,h*.5f,38f)
                    KeyArt.draw(c,context,t,R.drawable.ic_next,329f,h*.5f,36f)
                } else {
                    icon(R.drawable.ic_prev, 250f, h * .5f, 22f)
                    icon(R.drawable.ic_play, 290f, h * .5f, 27f, t.accent)
                    icon(R.drawable.ic_next, 328f, h * .5f, 22f)
                }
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
                val reactor = layout == StudioCollection.REACTOR
                val gallery = layout == StudioCollection.GALLERY
                val print = layout in listOf(StudioCollection.TYPE, "poster", "magazine")
                val sideText = !t.hifiDeck && layout in listOf(StudioCollection.SCENE, StudioCollection.IMMERSIVE,
                    "compact","split",StudioCollection.DECK,StudioCollection.STATION)
                val right = layout == StudioCollection.IMMERSIVE ||
                    (layout == StudioCollection.SCENE && t.backgroundStyle in rightAlignedScenes)
                val galleryEnd = gallery && t.backgroundStyle in listOf("scene_b1","scene_g6","scene_c2")
                val radial = !linear && t.visualizer != "off"
                val subjectFirst = layout == StudioCollection.SCENE &&
                    t.backgroundStyle in setOf("silver_lines","scene_e4","scene_d2")
                val area = if(t.botanicalSplit || t.stoneSplit) 164f
                    else if (subjectFirst) 114f
                    else if (sideText || reactor) 328f * PlayerSceneScrim.sideCoverFraction(t,1f)
                    else if (layout==StudioCollection.SLEEVE) 210f else 322f
                val natural = coverPixels(t,w,h,1f).toFloat()
                val room = when {
                    t.hasDial && !sideText -> h-338f
                    layout == AppTheme.LAYOUT_HERO -> h-363f
                    print -> h-345f
                    else -> h-322f
                }
                val maxSide = min(area,room.coerceAtLeast(92f))
                val stage = min(maxSide,when {
                    t.hasDial -> natural*if(radial) 1.52f else 1.23f
                    radial -> natural*1.32f
                    else -> natural+6f
                })
                val side = when {
                    t.hasDial && radial -> stage*.78f
                    t.hasDial -> stage
                    radial -> stage*PlayerSceneScrim.radialCoverFraction(t)
                    else -> min(natural,stage)
                }
                val topControls = t.controlsPosition == "top"
                val cx = controlCenter()
                val cy = when {
                    topControls -> 96f
                    reactor || layout==StudioCollection.TYPE -> h-168
                    else -> h-106
                }
                val seekY = if (reactor || layout==StudioCollection.TYPE || topControls) h-121 else h-191
                val textFirst = print || reactor
                val topStart = if(topControls) 162f else 88f
                val titleY = when {
                    textFirst -> topStart+14
                    layout==StudioCollection.DECK && !t.hifiDeck -> h*.39f
                    layout=="compact" || layout=="split" -> (h-160f)*.58f
                    t.hasDial && !sideText -> h-188f
                    t.backgroundStyle=="silver_lines" && sideText -> seekY - 59f
                    else -> seekY - if(linear) 81f else 56f
                }
                val x = when {
                    right || galleryEnd || layout==StudioCollection.TYPE || layout==StudioCollection.SLEEVE -> w-stage-19
                    sideText || reactor || gallery -> 18f
                    else -> (w-stage)/2
                }
                val y = when {
                    t.hifiDeck -> maxOf(54f,titleY-stage-28f)
                    sideText -> titleY-stage*.5f+6
                    t.hasDial -> maxOf(54f,titleY-stage-47f)
                    layout==AppTheme.LAYOUT_HERO -> maxOf(56f,titleY-stage-32f)
                    t.submerged -> 60f
                    reactor -> cy-stage-42f
                    gallery -> titleY-stage-40
                    print -> topStart+65f
                    else -> maxOf(topStart,(titleY-stage-35f)*.52f)
                }
                val sideFace = reusableSide ?: Transport.face(t,false,1f).also { reusableSide=it }
                val sideTint = t.textPrimary
                fun secondary(res: Int, x: Float, y: Float) {
                    if (KeyArt.supports(t)) {
                        KeyArt.draw(c,context,t,res,x,y,40f)
                        return
                    }
                    material(sideFace,x-19,y-19,38f,38f,1f)
                    icon(res,x,y,21f,sideTint)
                }
                secondary(R.drawable.ic_arrow_back,31f,31f)
                text(if (t.isStandard) "Сейчас играет" else if (t.controlFinish=="swiss" && print) "SWISS GRID" else if (t.hifiDeck) "MUS / HI-FI" else if(t.controlFinish=="ivory" && print) "MUSMUSIK / LP" else t.name,58f,38f,191f,16f,true,t.textPrimary)
                secondary(R.drawable.ic_palette,282f,31f)
                secondary(R.drawable.ic_queue,330f,31f)
                if (radial) vis(x,y,stage,stage)
                val gap = (stage-side)/2
                if (layout==StudioCollection.SLEEVE && t.hasDial) art(16f,y+side*.05f,side*.8f,"plain")
                art(x+gap,y+gap,side)
                if (layout==StudioCollection.SLEEVE && !t.hasDial) art(16f,y+side*.05f,side*.89f,"plain")
                val tx = if(sideText && !right) x+stage+12f else 20f
                val titleHeart = t.isStandard && layout == AppTheme.LAYOUT_HERO
                val available = if (titleHeart) w-tx-60f else if(right) x-tx-8f else w-tx-20f
                val label = PlayerEngine.title.ifBlank { if(seed==t.name) "After the Rain" else seed }
                val centered = t.hifiDeck || (KeyArt.supports(t) && layout in listOf(
                    StudioCollection.ORBIT,AppTheme.LAYOUT_HERO,AppTheme.LAYOUT_CIRCLE,AppTheme.LAYOUT_GLASS))
                if (centered) ink.textAlign = Paint.Align.CENTER
                if (KeyArt.supports(t) && t.backgroundStyle.startsWith("scene_"))
                    ink.setShadowLayer(4f,0f,1f,if(ThemeCustomization.luminance(t.textPrimary)<.48) 0xfaffffff.toInt() else 0xd9000000.toInt())
                text(label,tx,titleY,available,if(print) 32f else 24f,true,ThemeUi.readable(t.textPrimary,t.background,4.5))
                text(PlayerEngine.artist ?: "MusMusik",tx,titleY+24,available,15f,false,ThemeUi.readable(t.textSecondary,t.background,4.5))
                ink.textAlign = Paint.Align.LEFT
                ink.clearShadowLayer()
                if (titleHeart) secondary(R.drawable.heart_empty, w-36f, titleY+6)
                else secondary(R.drawable.heart_empty,97f,h-34f)
                icon(R.drawable.ic_sleep_timer,149f,h-34f,16f,sideTint)
                text("Таймер",161f,h-30f,62f,12f,false,sideTint)
                secondary(R.drawable.ic_stop,262f,h-34f)
                if (linear) {
                    val vh = when(t.visualizer) { "meter" -> 49f; "tape_levels" -> 42f; else -> 32f }
                    when {
                        reactor -> vis(x+stage+12,y+stage*.22f,w-x-stage-29f,vh)
                        t.backgroundStyle=="silver_lines" && sideText -> vis(23f,y-vh-2f,w-46,vh)
                        layout=="split" -> vis(tx,titleY+29,available,vh)
                        layout==StudioCollection.TYPE -> vis(23f,cy-78f,w-46,vh)
                        else -> vis(23f,seekY-vh-2f,w-46,vh)
                    }
                }
                if (!t.hasDial) seek(12f,seekY,336f,46f)
                val clockY = if(t.hasDial) y+stage+14f else seekY+52
                val clockX = if(t.hasDial) (w-maxOf(stage,199f))/2 else 22f
                val seconds = (225*fraction).toInt()
                text("${seconds/60}:${(seconds%60).toString().padStart(2,'0')}",clockX,clockY,47f,13f,false,t.textPrimary)
                text("3:45",w-clockX-31f,clockY,47f,13f,false,t.textPrimary)
                controls(cx,cy,1f)
            }
        }
        c.restore()
        if (wide) {
            val scale = min((width-sceneWidth)/346f,height/220f)
            c.translate((width+sceneWidth)/2f-173f*scale,height/2f-110f*scale)
            c.scale(scale,scale)
            text(t.name,26f,32f,305f,25f,true,t.textPrimary)
            text(ThemeChoices.label(ThemeChoices.finishes,t.controlFinish),26f,58f,298f,16f,false,t.textSecondary)
            if(t.hasDial) {
                val diameter = 122f
                art(16f,79f,diameter)
                controls(240f,142f,min(.68f,194f/transport.width))
            } else {
                seek(14f,69f,318f,50f)
                controls(173f,167f,min(1.04f,318f/transport.width))
            }
        }
        c.restore()
    }
}
