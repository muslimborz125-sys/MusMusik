package com.musmusik.app

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.util.LruCache
import androidx.appcompat.widget.AppCompatImageButton
import kotlin.math.*

/** Keep ImageButton semantics, focus, selected states and the real resource for accessibility.
 * Only the painted pixels change. The mini player shares the same silhouettes at a smaller scale. */
class PlayerButton @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : AppCompatImageButton(context, attrs) {
    private var symbol = attrs?.getAttributeResourceValue(
        "http://schemas.android.com/apk/res/android", "src", 0) ?: 0
    internal var finish: AppTheme? = null
        set(value) {
            if (value != field) {
                KeyResponse.stop(this)
                field = value
                invalidate()
            }
        }

    override fun setImageResource(resId: Int) {
        symbol = resId
        super.setImageResource(resId)
    }

    private val selectedInk = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val theme = finish
        if (theme == null || symbol == 0) {
            super.onDraw(canvas)
            if (isSelected && (id == R.id.btnRepeat || id == R.id.btnShuffle)) {
                val d = resources.displayMetrics.density
                canvas.drawCircle(width * .5f, height - 5f*d, 2f*d, selectedInk.apply {
                    color = imageTintList?.defaultColor ?: Color.GRAY
                })
            }
            return
        }
        val side = min(width, height).toFloat()
        canvas.save()
        val x = width * .5f
        val y = height * .5f
        if (isPressed && Motion.enabled(context, theme)) {
            val (sx, sy) = Atelier.pressScale(theme.controlFinish)
            val intensity = theme.motionIntensity.coerceIn(0, 100) / 100f
            when (Atelier.profile(theme.controlFinish)?.cap) {
                Cap.SWITCH,Cap.DECK,Cap.TYPE,Cap.PIXEL -> canvas.translate(0f, side*.05f*intensity)
                Cap.LEAF,Cap.LACQUER,Cap.FOLD -> canvas.rotate(if (symbol==R.drawable.ic_prev) -5f*intensity else 5f*intensity,x,y)
                Cap.VELVET,Cap.PATCH,Cap.DROP -> canvas.scale(1f+.045f*intensity,1f,x,y)
                else -> Unit
            }
            canvas.scale(1f - (1f - sx) * intensity, 1f - (1f - sy) * intensity, x, y)
        }
        if (isFocused && !isInTouchMode) {
            canvas.drawCircle(x,y,side * .49f, KeyArt.focusRing(theme.textPrimary, side))
        }
        val effect = getTag(R.id.keyResponse) as? KeyResponse
        if (effect?.hasFinishLight == true) {
            // Light is composited into the key itself, including cut-outs in the glyph.
            val layer = canvas.saveLayer(0f,0f,width.toFloat(),height.toFloat(),null)
            KeyArt.draw(canvas,context,theme,symbol,x,y,side,isSelected)
            canvas.translate(x,y)
            canvas.scale(side/100f,side/100f)
            effect.surface(canvas)
            canvas.restoreToCount(layer)
        } else KeyArt.draw(canvas, context, theme, symbol, x, y, side, isSelected)
        if (isPressed && !Motion.enabled(context, theme)) {
            // A static visual response, not a scale animation, for reduced motion.
            canvas.drawCircle(x,y,side * .46f, KeyArt.focusRing(ThemeUi.readable(theme.accent, theme.background, 3.0), side))
        }
        canvas.restore()
    }
}

/** Cache final, antialiased key images. Never retain a Context or a View. */
internal object KeyArt {
    fun supports(t: AppTheme) = Atelier.custom(t.controlFinish)

    fun timer(t: AppTheme, active: Boolean, d: Float) = android.graphics.drawable.GradientDrawable().apply {
        cornerRadius = d * if (t.buttonShape == "square") 3f else 18f
        setColor(if(active) t.accent else Color.TRANSPARENT)
    }

    private data class Tile(val theme: AppTheme, val res: Int, val selected: Boolean, val side: Int)
    private val tiles = object : LruCache<Tile, Bitmap>(3 * 1024 * 1024) {
        override fun sizeOf(key: Tile, value: Bitmap) = value.allocationByteCount
    }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dest = RectF()
    private val focus = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    fun focusRing(ink: Int, size: Float) = focus.apply { color = ink; strokeWidth = size * .022f }

    fun draw(c: Canvas, context: Context, t: AppTheme, res: Int, x: Float, y: Float, size: Float, selected: Boolean = false) {
        if (size <= 0f) return
        val px = size.roundToInt().coerceIn(80, 352)
        val key = Tile(t, res, selected, px)
        val image = tiles.get(key) ?: Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).also {
            val paper = Canvas(it)
            paper.scale(px / 100f, px / 100f)
            KeyPainter(paper,t,res).render(context, selected)
            tiles.put(key,it)
        }
        dest.set(x-size/2,y-size/2,x+size/2,y+size/2)
        c.drawBitmap(image,null,dest,paint)
    }
}

internal class KeyPainter(val c: Canvas, val t: AppTheme, val res: Int) {
    private val material = t.controlFinish
    private val main = res == R.drawable.ic_play || res == R.drawable.ic_pause
    private val skip = res == R.drawable.ic_prev || res == R.drawable.ic_next
    private val heart = res == R.drawable.heart_filled || res == R.drawable.heart_empty
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clamp = Shader.TileMode.CLAMP
    private val gold = intArrayOf(0xffcb873c.toInt(),0xffffde88.toInt(),0xfffff8ce.toInt(),
        0xffdfaa58.toInt(),0xffffe8a7.toInt(),0xffb87531.toInt())
    private fun rgb(hex: Int) = hex or Color.BLACK
    fun solid(hex: Int, alpha: Int = 255) = paint.apply {
        shader = null
        color = rgb(hex)
        this.alpha = alpha
        style = Paint.Style.FILL
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    fun ink(hex: Int, w: Float, a: Int = 255) = solid(hex,a).apply {
        style = Paint.Style.STROKE
        strokeWidth = w
    }
    fun ramp(vararg stops: Int, from: Float = 2f, to: Float = 98f, tilt: Float = 0f): Paint =
        solid(0xffffff).apply {
            shader = LinearGradient(50f-tilt,from,50f+tilt,to,IntArray(stops.size) { rgb(stops[it]) },null,clamp)
        }
    fun radial(x: Float,y: Float,r: Float,vararg values: Int): Paint =
        solid(0xffffff).apply {
            shader = RadialGradient(x,y,r,IntArray(values.size) { rgb(values[it]) },null,clamp)
        }
    private fun frame(p: Path, w: Float) {
        c.drawPath(p,ramp(*gold,tilt = 26f).apply { style = Paint.Style.STROKE; strokeWidth = w })
    }
    fun circle(r: Float) = Path().apply { addCircle(50f,50f,r,Path.Direction.CW) }
    fun polygon(vararg points: Float) = Path().apply {
        moveTo(points[0],points[1])
        for (i in 2 until points.size step 2) lineTo(points[i],points[i+1])
        close()
    }

    fun render(context: Context, selected: Boolean) {
        val pigment = if (main) null else family(selected,skip)
        if (main) {
            c.save()
            val preset = Atelier.defaultShape(material)
            if (t.buttonShape != preset) {
                // A manual silhouette choice in the editor takes precedence.
                val r = when(t.buttonShape) { "square" -> 3f; "circle" -> 48f; else -> 22f * t.cornerScale }
                val mask = Path().apply { addRoundRect(3f,3f,97f,97f,r,r,Path.Direction.CW) }
                c.clipPath(mask)
                c.drawPath(mask,solid(t.buttonBg))
                c.scale(1.37f,1.37f,50f,50f)
            }
            when(material) {
                "lamplight" -> light()
                "seafoam" -> glass()
                "petals" -> sunflower()
                "washi" -> lantern()
                "deco" -> enamel()
                "lathe" -> lathe()
                "velvet" -> velvet()
                "malachite" -> stone()
                "ivory" -> porcelain()
                else -> drawStudioSurface()
            }
            c.restore()
        }
        glyph(context, selected, main || pigment != null, pigment)
    }

    private fun light() {
        // A soft pool of tungsten light with a matte, slightly irregular paper edge.
        c.drawCircle(50f,50f,49f,solid(0xffa758,32))
        c.drawCircle(50f,50f,42f,radial(41f,36f,62f,0xffe6bb,0xffc787,0xe68c47))
        val dust = java.util.Random(47L)
        repeat(770) {
            val x = dust.nextFloat()*84+8
            val y = dust.nextFloat()*84+8
            if ((x-50)*(x-50)+(y-50)*(y-50) < 1690) c.drawCircle(x,y,.49f,solid(0x753314,24))
        }
    }

    private fun glass() {
        val drop = Path().apply {
            moveTo(69f,4f)
            cubicTo(96f,15f,103f,60f,81f,82f)
            cubicTo(60f,104f,17f,97f,7f,65f)
            cubicTo(-6f,27f,43f,-6f,69f,4f)
            close()
        }
        c.drawPath(drop,radial(58f,25f,75f,0xf2ffff,0xc0f4ff,0x71d1eb,0x2081b9,0xc0fffe))
        c.save()
        c.clipPath(drop)
        val surf = Path().apply {
            moveTo(0f,61f); cubicTo(32f,84f,47f,38f,103f,53f)
        }
        c.drawPath(surf,ink(0xffffff,1.4f,196))
        surf.lineTo(100f,100f); surf.lineTo(0f,100f); surf.close()
        c.drawPath(surf,solid(0x00a7bf,48))
        c.drawArc(14f,11f,87f,89f,30f,75f,false,ink(0xbaffff,4.2f,165))
        c.drawOval(24f,18f,39f,24f,solid(0xffffff,195))
        c.drawCircle(79f,65f,3f,ink(0xffffff,1.5f,220))
        c.drawCircle(74f,73f,1.5f,solid(0xffffff))
        c.restore()
        c.drawPath(drop,ink(0xc0faff,1.6f))
    }

    private fun sunflower() {
        val petal = Path().apply {
            moveTo(50f,32f)
            cubicTo(36f,20f,45f,8f,52f,1f)
            cubicTo(54f,12f,65f,17f,50f,32f)
            close()
        }
        for (row in 0..1) {
            c.save()
            c.rotate(15f*row,50f,50f)
            repeat(12) {
                c.rotate(30f,50f,50f)
                c.drawPath(petal, if (row==0) ramp(0xffb300,0xb94a04,to=32f)
                    else ramp(0xfff499,0xffc112,0xed8003,to=30f))
                if (row==1) c.drawLine(51f,9f,49f,27f,ink(0xffed78,1.35f,154))
            }
            c.restore()
        }
        c.drawCircle(50f,50f,26.8f,radial(50f,50f,27f,0x4d291b,0x753615,0x3c1b10))
        for (i in 0..45) {
            val r = if(i%2==0) 23.8f else 21.7f
            c.drawCircle(50f+r*cos(i*.1366f),50f+r*sin(i*.1366f),.88f,solid(0xf7a331,155))
        }
    }

    private fun lantern() {
        c.drawRoundRect(34f,1f,66f,99f,4f,4f,ramp(0xeec47d,0x321620,0xefaf48))
        val paper = Path().apply {
            moveTo(34f,7f); lineTo(66f,7f)
            cubicTo(99f,10f,99f,89f,66f,93f); lineTo(34f,93f)
            cubicTo(1f,89f,1f,10f,34f,7f); close()
        }
        c.drawPath(paper,radial(48f,48f,49f,0xffa451,0xf5532c,0xc12327,0x6a1723))
        c.save()
        c.clipPath(paper)
        for(i in 0..9) {
            val y = 9f+9*i
            val rib = Path().apply { moveTo(9f,y); quadTo(50f,y+4,91f,y) }
            c.drawPath(rib,ink(0x501623,1.35f,120))
            c.translate(0f,1f)
            c.drawPath(rib,ink(0xffd489,.72f,119))
            c.translate(0f,-1f)
        }
        repeat(110) { i ->
            val x = (19*i % 78)+11f
            val y = (i*37 % 86)+7f
            c.drawLine(x,y,x+.8f,y+3f,ink(0xffde9c,.64f,52))
        }
        c.restore()
        c.drawPath(paper,ink(0xff9354,1.1f,216))
    }

    private fun enamel() {
        val rim = polygon(22f,5f,78f,5f,95f,22f,95f,78f,78f,95f,22f,95f,5f,78f,5f,22f)
        c.drawPath(rim,ramp(0x12100f,0x35312d,0x171411,0x090807,0x241e1a,tilt=28f))
        frame(rim,2.4f)
        c.save()
        c.scale(.89f,.89f,50f,50f)
        frame(rim,1f)
        c.restore()
        repeat(4) {
            c.rotate(90f,50f,50f)
            c.drawPath(polygon(50f,8f,54f,12f,50f,18f,46f,12f),solid(0xffda84))
            c.drawLine(18f,26f,26f,18f,ink(0xe4ac51,1.35f))
        }
    }

    private fun lathe() {
        c.drawCircle(50f,50f,48f,ramp(0x070b12,0x414959,0x10141b,0x59606c))
        for (i in -13..13) {
            c.save()
            c.rotate(i*9f,50f,50f)
            c.drawLine(50f,4f,50f,if(i%3==0) 10f else 7f,
                ink(if(i==0) 0xf87959 else 0xc3cfde,if(i%3==0) 1.8f else .95f))
            c.restore()
        }
        c.drawCircle(50f,51f,39f,solid(0x05080d))
        c.drawCircle(50f,49f,38f,solid(0xffffff).apply {
            val silver = intArrayOf(0xcfd9e7,0x7d899a,0xeaf0f9,0xacb5c3,0xfcffff,0x949eac,0xcfd9e7)
            shader = SweepGradient(50f,49f,IntArray(silver.size) { rgb(silver[it]) },null)
        })
        for (i in 0..21) c.drawCircle(50f,49f,4f+i*1.52f,ink(0x222c38,.46f,60))
        c.drawCircle(50f,49f,37.4f,ink(0xffffff,1.25f,230))
        c.drawLine(47f,16f,53f,16f,ink(0x1d2534,1.7f))
    }

    private fun velvet() {
        val rim = circle(46f)
        c.drawPath(rim,ramp(0x3e0917,0x8c1234,0xb3294e,0x780924,0x460118,tilt=-22f))
        c.save()
        c.clipPath(rim)
        val gen = java.util.Random(74L)
        repeat(2450) { i ->
            val x = gen.nextFloat()*100
            val y = gen.nextFloat()*100
            c.drawLine(x,y,x-1.6f,y+2.7f+1.6f*sin(x*.14f),ink(if (i%2==0) 0x370312 else 0xffb49a,.59f,36))
        }
        c.restore()
        frame(rim,2f)
        c.drawCircle(50f,50f,41f,ink(0xffb584,.9f,158))
    }

    private fun stone() {
        // Curved contour bands around two different cores, crossed by a split mineral vein.
        if (res == R.drawable.ic_prev) c.scale(-1f,1f,50f,50f)
        val cut = Path().apply {
            moveTo(7f,30f)
            quadTo(11f,13f,40f,6f); quadTo(68f,-4f,85f,18f)
            quadTo(98f,33f,95f,54f); quadTo(94f,70f,75f,86f)
            quadTo(53f,103f,29f,90f); quadTo(11f,83f,6f,68f)
            quadTo(1f,50f,7f,30f); close()
        }
        c.drawPath(cut,radial(4f,65f,95f,0x04271c,0x136647,0x003125,0x075238))
        c.save()
        c.clipPath(cut)
        val shades = intArrayOf(0x0b8554,0x03412f,0x43ab77,0x003e2d,0x07291b,0x1f9560,0x025138)
        for (i in 0..41) {
            val d = i*1.87f
            val vein = Path().apply {
                moveTo(-7f,86f-d)
                cubicTo(22f,111f-d,36f+d*.42f,86f-d,27f+d*.67f,72f-d)
                cubicTo(21f+d*.79f,44f-d,65f,55f-d,106f,33f-d)
            }
            c.drawPath(vein,ink(shades[i%7],if (i%3==0) 2.4f else 1.25f,if (i%5==0) 161 else 101))
        }
        for (i in 0..11) c.drawOval(62f+i*2,56f+i*2,132f-i*2,119f-i*2,ink(shades[i%7],1.2f,115))
        c.drawPath(cut,radial(50f,48f,48f,0x001d0e,0x002816,0x0e674a).apply { alpha = 73 })
        val fissure = Path().apply {
            moveTo(12f,105f); lineTo(26f,85f); lineTo(44f,80f); lineTo(52f,73f)
            lineTo(66f,71f); lineTo(79f,58f); lineTo(84f,47f); lineTo(100f,37f)
            moveTo(66f,71f); lineTo(78f,72f); lineTo(85f,68f)
        }
        frame(fissure,1.55f)
        c.drawArc(13f,12f,87f,76f,217f,64f,false,ink(0xcbffe6,2.3f,96))
        c.restore()
        frame(cut,2.25f)
    }

    private fun porcelain() {
        val tile = Path().apply {
            moveTo(13f,9f); lineTo(60f,9f); quadTo(94f,9f,94f,43f)
            lineTo(94f,83f); quadTo(94f,92f,85f,92f); lineTo(41f,92f)
            quadTo(6f,92f,6f,57f); lineTo(6f,17f); quadTo(6f,9f,13f,9f); close()
        }
        c.translate(0f,2f)
        c.drawPath(tile,ramp(0x9a7041,0xe6cc9e,0x906439))
        c.translate(0f,-2f)
        c.drawPath(tile,ramp(0xfffdf8,0xfffcf4,0xf5ebd6,0xe4ceb0,tilt=24f))
        c.drawPath(tile,ink(0xa98251,1.1f))
        c.drawLine(21f,15f,49f,15f,ink(0xffffff,2f))
    }
    private enum class GlyphStyle { INLAY, ORGANIC, EDITORIAL, LUMINOUS, STITCH, CARVED }

    /**
     * The controls share semantics, not an identical drawing. Materials affect
     * only the ink and, for skip, its recognisable triangle-and-bar silhouette.
     * No additional key body, bitmap or allocation in the animation loop.
     */
    private fun glyphStyle(): GlyphStyle = when (material) {
        "deco","lathe","malachite","marble","ivory","lead","filigree","patina","mercury" -> GlyphStyle.INLAY
        "seafoam","bubble","sakura","leaf","petals","crystal","pearl","toffee","amber",
        "lamplight","washi" -> GlyphStyle.ORGANIC
        "swiss","matte","bauhaus","cement","bakelite","noir","pixel","pigment" -> GlyphStyle.EDITORIAL
        "cad","plasma","satellite","starlight","tunnel","fiber","sign","dash","glitch","prism","horizon","uv","frost" -> GlyphStyle.LUMINOUS
        "velvet","cashmere","leather","album","letterpress","wood" -> GlyphStyle.STITCH
        else -> GlyphStyle.CARVED
    }

    private fun secondaryPalette(raw: IntArray, selected: Boolean): IntArray {
        val active = selected || res == R.drawable.heart_filled
        val primary = ThemeUi.readable(
            if (active) t.accent else ThemeUi.blend(t.textPrimary,rgb(raw.first()),.62f),
            t.background, 5.0
        )
        if (heart) return intArrayOf(primary,primary)
        val accentInk = ThemeUi.readable(
            if (active) ThemeUi.blend(t.accent, t.textPrimary, .30f)
            else ThemeUi.blend(t.accent, rgb(raw.last()), .4f),
            t.background, 5.0
        )
        return intArrayOf(primary,accentInk)
    }

    private fun secondaryInk(colors: IntArray, style: GlyphStyle): Paint {
        val body = colors.first()
        val edge = colors.last()
        return when(style) {
            GlyphStyle.INLAY -> ramp(edge,body,edge,from=27f,to=74f,tilt=18f)
            GlyphStyle.ORGANIC -> ramp(body,edge,from=24f,to=76f,tilt=-18f)
            GlyphStyle.EDITORIAL -> ramp(body,body,edge,from=30f,to=70f,tilt=20f)
            GlyphStyle.LUMINOUS -> ramp(edge,body,edge,from=27f,to=73f,tilt=26f)
            GlyphStyle.STITCH -> ramp(body,edge,body,from=24f,to=76f,tilt=30f)
            GlyphStyle.CARVED -> ramp(edge,body,from=24f,to=76f,tilt=-21f)
        }
    }

    private fun secondarySkip(mark: Path, bar: Path, style: GlyphStyle) {
        when(style) {
            GlyphStyle.INLAY -> {
                mark.set(polygon(28f,29f,32f,29f,62f,48f,62f,52f,32f,71f,28f,71f))
                bar.set(polygon(66f,29f,74f,32f,74f,68f,66f,71f))
            }
            GlyphStyle.ORGANIC -> {
                mark.moveTo(28f,36f)
                mark.cubicTo(28f,27f,31f,26f,37f,30f)
                mark.lineTo(59f,45f)
                mark.quadTo(67f,50f,59f,55f)
                mark.lineTo(37f,70f)
                mark.cubicTo(31f,74f,28f,73f,28f,64f)
                mark.quadTo(25f,50f,28f,36f)
                mark.close()
                bar.addRoundRect(66f,29f,75f,71f,4.5f,4.5f,Path.Direction.CW)
            }
            GlyphStyle.EDITORIAL -> {
                mark.set(polygon(28f,29f,63f,50f,28f,71f))
                bar.addRect(67f,29f,74f,71f,Path.Direction.CW)
            }
            GlyphStyle.LUMINOUS -> {
                mark.set(polygon(29f,30f,62f,50f,29f,70f))
                bar.addRoundRect(68f,28f,74f,72f,2.4f,2.4f,Path.Direction.CW)
            }
            GlyphStyle.STITCH -> {
                mark.moveTo(28f,32f); mark.quadTo(28f,28f,32f,30f)
                mark.lineTo(62f,48f); mark.quadTo(65f,50f,62f,52f)
                mark.lineTo(32f,70f); mark.quadTo(28f,72f,28f,68f)
                mark.close()
                bar.addRoundRect(66f,30f,74f,70f,1.8f,1.8f,Path.Direction.CW)
            }
            GlyphStyle.CARVED -> {
                mark.set(polygon(26f,33f,31f,28f,62f,47f,63f,52f,30f,72f,27f,67f))
                bar.set(polygon(67f,30f,74f,28f,75f,69f,68f,71f))
            }
        }
    }

    private fun glyph(context: Context, selected: Boolean, mounted: Boolean, keyInk: IntArray?) {
        val light = ThemeCustomization.luminance(t.background) > .43
        val darkInk = if (mounted) material in listOf("lamplight","seafoam","lathe","ivory") else light
        val rawPalette = keyInk ?: studioPalette(mounted,light) ?: worldPalette(mounted,light) ?: when {
            darkInk && material=="seafoam" -> intArrayOf(0x073363,0x075485,0x00264a)
            darkInk && material=="lathe" -> intArrayOf(0x020407,0x2a3344,0x10141b)
            darkInk && material=="ivory" -> intArrayOf(0x4c3019,0x855322,0x4a2d0b)
            darkInk -> intArrayOf(0x241815,0x523122)
            material=="lamplight" -> intArrayOf(0xffefd7,0xffd0a6)
            material=="washi" && mounted -> intArrayOf(0x461224,0x531221)
            material=="washi" && res==R.drawable.heart_filled -> intArrayOf(0xffdfb8,0xff6a4b,0xffaf7b)
            material=="washi" -> intArrayOf(0xfffbeb,0xffd0ab)
            material=="seafoam" -> intArrayOf(0xffffff,0x9fe5ff,0xdafbff,0x66ceec)
            material=="petals" -> intArrayOf(0xfffdf0,0xffeca3,0xffb43d)
            material=="lathe" -> intArrayOf(0xffffff,0xb7c7d9,0xf5f9ff)
            material=="velvet" -> intArrayOf(0xffd786,0xfff1d4,0xffd397,0xf1ad63)
            else -> gold
        }
        // Both stops of the restrained material treatment are checked against
        // the scene skin; selected controls keep their explicit accent marker.
        val style = glyphStyle()
        val palette = if (mounted) rawPalette else secondaryPalette(rawPalette,selected)
        val mark = Path()
        val skipBar = Path()
        val soft = material in listOf("lamplight","seafoam","petals","washi","velvet","bubble","leaf","sakura","pebble","wood","frost","mercury","pearl","crystal","uv","toffee","wash","fiber","plasma")
        val ocean = material=="seafoam"
        when {
            material=="pixel" && (heart || skip || main) -> pixelMark(mark)
            main || skip -> {
                if (main) {
                    val scale = when(material) {
                        "cad","starlight","plasma","frost","tunnel","uv","noir","horizon","glitch" -> 1.48f
                        "filigree" -> .83f
                        "bakelite" -> .8f
                        else -> 1f
                    }
                    c.scale(scale,scale,50f,50f)
                    if(material=="filigree") c.translate(0f,6f)
                }
                if (res==R.drawable.ic_prev) c.scale(-1f,1f,50f,50f)
                if (material=="petals" && main) c.scale(.72f,.72f,50f,50f)
                if (skip) c.scale(if(mounted) .98f else 1.18f,if(mounted) .98f else 1.18f,50f,50f)
                if (skip && !mounted) secondarySkip(mark,skipBar,style)
                else if (res==R.drawable.ic_pause) {
                    val r = if (soft) 4f else 1f
                    for(x in listOf(34f,55f)) mark.addRoundRect(x,31f,x+11f,69f,r,r,Path.Direction.CW)
                } else {
                    if (skip) mark.addRoundRect(65f,29f,73f,71f,3f,3f,Path.Direction.CW)
                    val x = if (skip) 28f else 36f
                    val end = if (skip) 59f else 68f
                    if (soft) {
                        mark.moveTo(x,34f)
                        mark.quadTo(x,27f,x+6f,30f)
                        mark.lineTo(end,46f)
                        mark.quadTo(end+6f,50f,end,54f)
                        mark.lineTo(x+6f,70f)
                        mark.quadTo(x,73f,x,66f)
                        mark.quadTo(if(ocean) x-2 else x,50f,x,34f)
                        mark.close()
                    } else mark.addPath(polygon(x,29f,end+4f,50f,x,71f))
                }
            }
            heart -> {
                c.scale(.98f,.98f,50f,50f)
                mark.moveTo(50f,77f)
                if (material=="malachite" || material=="deco" || material=="bauhaus") {
                    mark.set(polygon(50f,77f,22f,49f,22f,35f,32f,24f,42f,24f,50f,32f,
                        58f,24f,68f,24f,78f,35f,78f,49f))
                } else {
                    mark.cubicTo(41f,69f,21f,55f,21f,41f)
                    mark.cubicTo(21f,23f,40f,17f,50f,32f)
                    mark.cubicTo(60f,17f,79f,23f,79f,41f)
                    mark.cubicTo(79f,54f,60f,69f,50f,77f)
                }
                mark.close()
            }
        }
        val path = !mark.isEmpty
        val outline = res == R.drawable.heart_empty
        val pen = if(outline) 5.2f else 0f
        if (path) {
            val underInk = if (light && !mounted) 0xfaf8f2 else 0x100811
            val outlineSkip = skip && !mounted && style == GlyphStyle.LUMINOUS
            c.save()
            c.translate(0f,if(mounted) 1.9f else 1.1f)
            c.drawPath(mark,if (outline || outlineSkip) ink(underInk,if(outline) pen+2 else 5.5f,126) else solid(underInk,135))
            if (!skipBar.isEmpty) c.drawPath(skipBar,solid(underInk,135))
            c.restore()
            if (main) worldEdge(mark,outline)
            val pigment = if (mounted || heart) ramp(*palette,from=24f,to=76f,tilt=9f)
                else secondaryInk(palette,style)
            if (outline || outlineSkip || (main && material in listOf("cad","starlight","tunnel","uv","horizon"))) {
                pigment.style = Paint.Style.STROKE
                pigment.strokeWidth = if(outline) pen else if (main) 3.2f else 4.7f
                if(material=="pixel") pigment.strokeJoin=Paint.Join.MITER
            }
            c.drawPath(mark,pigment)
            if (!skipBar.isEmpty) c.drawPath(skipBar,solid(palette.last()))
            if (!mounted && skip && !skipBar.isEmpty) {
                // A single bevel or seam inside the action, never around it.
                c.save()
                c.clipPath(mark)
                when(style) {
                    GlyphStyle.INLAY -> c.drawLine(30f,33f,30f,67f,ink(palette.last(),2.1f))
                    GlyphStyle.STITCH -> {
                        val seam = ink(palette.last(),1.5f)
                        seam.pathEffect = DashPathEffect(floatArrayOf(3f,3f),0f)
                        c.drawLine(32f,35f,32f,65f,seam)
                        seam.pathEffect = null
                    }
                    else -> Unit
                }
                c.restore()
            }
            if (main && !outline) { detailStudioMark(mark); worldDetail(mark) }
            if (main && !outline && ocean) {
                c.save()
                c.clipPath(mark)
                if(ocean) {
                    val surface = Path().apply {
                        moveTo(10f,52f); cubicTo(36f,69f,53f,36f,92f,52f)
                    }
                    c.drawPath(surface,ink(0xffffff,2f,179))
                    surface.lineTo(91f,90f); surface.lineTo(10f,90f); surface.close()
                    c.drawPath(surface,solid(if (mounted) 0x13c5cf else 0x0070c8,113))
                    c.drawCircle(35f,57f,2.4f,ink(0xffffff,1.5f,210))
                    c.drawCircle(64f,52f,1.8f,solid(0xffffff,210))
                } else if (material=="malachite" || material=="deco") {
                    c.drawPath(polygon(50f,77f,22f,49f,50f,32f),solid(0x93511c,92))
                    c.drawPath(polygon(50f,77f,78f,49f,50f,32f),solid(0xffffff,82))
                }
                if (heart && material !in listOf("swiss","matte","pebble","letterpress","bauhaus","sakura","bubble","leaf")) c.drawArc(27f,30f,46f,49f,194f,65f,false,ink(0xffffff,3f,197))
                c.restore()
            }
        } else {
            // Use the canonical queue, shuffle, repeat-one, palette and stop silhouettes as a mask.
            val icon = androidx.appcompat.content.res.AppCompatResources.getDrawable(context,res)?.mutate() ?: return
            val radius = if (res == R.drawable.ic_stop) 26 else 31
            icon.setBounds(50-radius,50-radius,50+radius,50+radius)
            c.save()
            c.translate(0f,1f)
            icon.setTint(if(light) 0x53ffffff else 0x90000000.toInt())
            icon.draw(c)
            c.restore()
            val layer = c.saveLayer(0f,0f,100f,100f,null)
            icon.setTint(Color.WHITE)
            icon.draw(c)
            val pigment = secondaryInk(palette,style)
            pigment.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            c.drawRect(0f,0f,100f,100f,pigment)
            pigment.xfermode = null
            c.restoreToCount(layer)
        }
        if (selected) {
            val color = ThemeUi.readable(t.accent, t.background, 4.5)
            when (material) {
                "deco","malachite","filigree","marble","prism" -> c.drawPath(polygon(50f,81f,56f,87f,50f,93f,44f,87f),solid(color))
                "swiss","letterpress","matte","bauhaus","cad","pixel","cement" -> c.drawLine(39f,88f,61f,88f,ink(color,4f))
                "leaf","wood","sakura","petals","cashmere" -> c.drawArc(40f,83f,60f,92f,194f,146f,false,ink(color,2.7f))
                "glitch" -> {
                    c.drawLine(40f,86f,51f,86f,ink(color,2.5f))
                    c.drawLine(49f,91f,60f,91f,ink(color,2.5f))
                }
                else -> c.drawCircle(50f,87f,5f,solid(color))
            }
        }
    }

}
