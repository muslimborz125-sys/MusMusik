package com.musmusik.app

import android.graphics.*
import android.graphics.drawable.Drawable
import android.util.LruCache
import com.musmusik.app.ThemeUi.blend
import com.musmusik.app.ThemeUi.withAlpha
import kotlin.math.*

/** Cache bounded swatches, not Views, Activities or track images. A new size or
 * palette gets a new raster. Pressed relief is drawn live over the material. */
internal class MaterialFace(private val t: AppTheme, private val primary: Boolean, private val variant: Int = 0) : Drawable() {
    private val k = t.controlFinish
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        if (k=="crystal" && t.playerLayout == "glass") alpha=if (primary) 215 else 166
    }
    private var tile: Bitmap? = null
    private var down = false

    companion object {
        private data class Key(val theme: AppTheme, val main: Boolean, val variant: Int, val w: Int, val h: Int)
        private val cache = object : LruCache<Key,Bitmap>(4*1024*1024) {
            override fun sizeOf(key: Key,value: Bitmap) = value.allocationByteCount
        }
        fun base(t: AppTheme, primary: Boolean) : Int {
            val face = t.controlFinish
            val normal = if (primary) t.buttonBg else t.surface
            return when(face) {
                "malachite" -> blend(if (primary) 0xff095b40.toInt() else 0xff073729.toInt(),normal,.13f)
                "obsidian" -> if (primary) 0xff4a2017.toInt() else 0xff221b1d.toInt()
                "velvet" -> if (primary) 0xff811937.toInt() else 0xff471226.toInt()
                "leaf" -> if(primary) 0xff22633d.toInt() else 0xff16492e.toInt()
                "wood" -> if (primary) 0xff466357.toInt() else 0xff463126.toInt()
                "washi" -> if (primary) 0xffc63528.toInt() else 0xff522326.toInt()
                "seafoam" -> if(primary) 0xffa4efff.toInt() else 0xffd6f1fa.toInt()
                "petals" -> if(primary) 0xffffc34f.toInt() else 0xfffff0cc.toInt()
                "sakura" -> if(primary) 0xfff9adc8.toInt() else 0xfffbe6eb.toInt()
                "sumi" -> if(primary) 0xffb52c1a.toInt() else 0xff211e1a.toInt()
                "mercury" -> if(primary) 0xffb8cce1.toInt() else 0xffa2b3c2.toInt()
                "filigree" -> if(primary) 0xff464250.toInt() else t.surface
                "satellite" -> if(primary) 0xffd69453.toInt() else 0xff272938.toInt()
                else -> normal
            }
        }
        fun symbol(t: AppTheme, main: Boolean, requested: Int? = null): Int {
            val preferred = requested ?: when(t.controlFinish) {
                "velvet","malachite","wood","filigree","washi","leaf" -> 0xffffedc2.toInt()
                "obsidian" -> 0xffffc384.toInt()
                "seafoam" -> 0xff123d65.toInt()
                "petals","sakura" -> 0xff63341c.toInt()
                "mercury" -> 0xff0f233e.toInt()
                else -> if(main) t.buttonIcon else t.textPrimary
            }
            return ThemeUi.readable(preferred,base(t,main),5.0)
        }
    }

    override fun onBoundsChange(bounds: Rect) { tile = null }
    override fun isStateful() = true
    override fun onStateChange(state: IntArray): Boolean {
        val next = android.R.attr.state_pressed in state || android.R.attr.state_focused in state
        if(next==down) return false
        down=next
        invalidateSelf()
        return true
    }
    override fun setAlpha(alpha: Int) { paint.alpha=alpha; invalidateSelf() }
    override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter=filter; invalidateSelf() }
    @Deprecated("Compatibility with pre-29 Android")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    override fun draw(canvas: Canvas) {
        if(bounds.isEmpty) return
        val image = tile ?: run {
            val scale = min(1f, 400f/max(bounds.width(),bounds.height()))
            val w = max(1,(bounds.width()*scale).roundToInt())
            val h = max(1,(bounds.height()*scale).roundToInt())
            val key=Key(t,primary,variant,w,h)
            (cache.get(key) ?: Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888).also {
                render(Canvas(it),w.toFloat(),h.toFloat())
                cache.put(key,it)
            }).also { tile=it }
        }
        if(down) {
            canvas.save()
            canvas.scale(.955f,.93f,bounds.exactCenterX(),bounds.exactCenterY())
            canvas.translate(0f,bounds.height()*.024f)
        }
        canvas.drawBitmap(image,null,bounds,paint)
        if(down) canvas.restore()
    }

    private fun render(c: Canvas, width: Float, height: Float) {
        val u=min(width,height)/100f
        c.scale(u,u)
        val w=width/u
        val h=height/u
        val x=w/2
        val y=h/2
        val main=base(t,primary)
        val dark=blend(main,Color.BLACK,.46f)
        val bright=blend(main,Color.WHITE,.46f)
        val gold=0xffefcf85.toInt()
        val p=Paint(Paint.ANTI_ALIAS_FLAG)
        val path=Path()
        val outline=Path()
        val rect=RectF(4f,4f,w-4f,h-4f)
        val paper=k in setOf("ivory","letterpress","swiss","matte","bauhaus","album","sumi","cad")
        val wet=k in setOf("seafoam","bubble","uv","crystal","plasma","frost","amber","glaze","toffee","pearl","sakura")
        val neon=k in setOf("tunnel","fiber","dash","sign","glitch","prism","horizon")
        val rim=when(k) {
            "deco","velvet","malachite","patina","leather","marble" -> gold
            "obsidian" -> 0xffff6324.toInt()
            "filigree","lathe","mercury","noir" -> 0xffd6dbe0.toInt()
            else -> if(neon || k=="cad") t.accent else bright
        }
        fun color(v: Int): Paint {
            p.shader=null
            p.style=Paint.Style.FILL
            p.color=v
            return p
        }
        fun stroke(v: Int,b: Float): Paint {
            color(v)
            p.style=Paint.Style.STROKE
            p.strokeWidth=b
            return p
        }
        fun ramp(vararg colors: Int) = LinearGradient(0f,0f,w*.24f,h,colors,null,Shader.TileMode.CLAMP)
        fun inset(scale: Float, brush: Paint) {
            c.save()
            c.scale((w-100f*(1-scale))/w,(h-100f*(1-scale))/h,x,y)
            c.drawPath(outline,brush)
            c.restore()
        }
        when {
            t.buttonShape=="square" && k in setOf("deco","fiber","dash","sumi","glitch") ||
                    t.buttonShape=="rounded" && k in setOf("tunnel","lead","prism","obsidian") -> {
                val cut=if(k=="sumi") 5f else 15f
                outline.moveTo(cut+4f,4f)
                outline.lineTo(w-4-cut,4f)
                outline.lineTo(w-4f,cut+4f)
                outline.lineTo(w-4f,h-cut-4)
                outline.lineTo(w-cut-4,h-4)
                outline.lineTo(cut+4,h-4)
                outline.lineTo(4f,h-cut-4)
                outline.lineTo(4f,cut+4)
                outline.close()
            }
            w < 112 && t.buttonShape!="square" && k in setOf("pebble","mercury","pigment","wash","leaf","uv") -> {
                outline.moveTo(7f,53f)
                outline.cubicTo(5f,18f,39f,2f,if(k=="leaf") 89f else 62f,6f)
                outline.cubicTo(102f,14f,104f,68f,73f,88f)
                outline.cubicTo(43f,104f,7f,87f,7f,53f)
                outline.close()
            }
            else -> {
                val r=when(t.buttonShape) {
                    "circle" -> 46f
                    "square" -> 2f
                    else -> 24f*t.cornerScale
                }
                outline.addRoundRect(rect,r,r,Path.Direction.CW)
            }
        }
        val minimal = k in setOf("swiss","matte","bauhaus","letterpress","ivory")
        if(minimal && !primary) {
            if(k!="swiss" && k!="bauhaus") c.drawPath(outline,stroke(withAlpha(t.textPrimary,55),1.25f))
            return
        }
        if(!paper) {
            c.save()
            c.translate(0f,if (k=="pixel" || k=="bakelite") 4f else 2f)
            c.drawPath(outline,color(withAlpha(dark,216)))
            c.restore()
        }
        c.save()
        c.clipPath(outline)
        color(main).shader=when {
            paper -> null
            k=="mercury" -> ramp(Color.WHITE,dark,bright,0xffd5e0ed.toInt(),0xffcad8ed.toInt(),0xff344456.toInt(),Color.WHITE)
            k=="lathe" || k=="patina" || k=="noir" || k=="deco" && primary ->
                SweepGradient(x,y,intArrayOf(main,bright,main,dark,bright,main,bright,main),null)
            wet || k=="satellite" -> RadialGradient(x*.71f,23f,86f,intArrayOf(bright,main,main,dark,bright),
                floatArrayOf(0f,.35f,.59f,.87f,1f),Shader.TileMode.CLAMP)
            k=="velvet" -> ramp(dark,main,blend(main,0xffd04c6f.toInt(),.29f),main,dark)
            k=="pigment" || k=="prism" -> ramp(blend(t.accentSecondary,main,.53f),main,blend(main,t.accent,.39f))
            else -> ramp(bright,main,main,dark)
        }
        c.drawPath(outline,p)
        val rng=java.util.Random(k.hashCode()*31L+variant)
        when(k) {
            "malachite","wood","marble","sandstone" -> {
                val green=k=="malachite"
                val tone=if(green) 0xff67e9ae.toInt() else if(k=="wood") 0xffca915e.toInt() else bright
                val phase=rng.nextFloat()*6.28f
                for(i in 0..55) {
                    path.rewind()
                    val r=4f+i*2.35f
                    for(j in 0..88) {
                        val a=j*.0714f
                        val ripple=sin(a*4f+phase+r*.045f)*3.2f+1.6f*sin(a*7f+r*.08f)+sin(a*13f)
                        val xx=if(green) x-39+(r+ripple)*cos(a)*1.48f else w*j/88
                        val yy=if(green) 15f+(r+ripple)*sin(a) else r-14+ripple+sin(phase+a)*7+i%2
                        if(j==0) path.moveTo(xx,yy) else path.lineTo(xx,yy)
                    }
                    val pigment=if(i%5==0 && green) gold else if(i%3==0) tone else dark
                    c.drawPath(path,stroke(withAlpha(pigment,33+rng.nextInt(if(green) 130 else 70)),.45f+rng.nextFloat()*2))
                }
            }
            "velvet","cashmere","leather","album","letterpress","ivory","pebble","cement","bakelite","sumi" -> {
                val pile=k=="velvet" || k=="cashmere"
                repeat(if(pile) 800 else 360) {
                    val l=rng.nextFloat()*w
                    val top=rng.nextFloat()*h
                    val ink=if(rng.nextBoolean()) bright else dark
                    if(pile) c.drawLine(l,top,l+2,top+if(k=="velvet") -5f else 2f,stroke(withAlpha(ink,42),.9f))
                    else c.drawCircle(l,top,rng.nextFloat()*if(k=="cement") 2f else .94f,color(withAlpha(ink,64)))
                }
                if(k=="bakelite") for(i in 0..2) c.drawLine(18f,81f+3*i,w-18f,81f+3*i,stroke(dark,1.7f))
                if(k=="cashmere" || k=="leather") {
                    stroke(if(k=="leather") gold else t.textPrimary,1.5f).pathEffect=DashPathEffect(floatArrayOf(5f,4f),0f)
                    inset(.89f,p)
                    p.pathEffect=null
                }
            }
            "obsidian","lead","prism" -> {
                for(i in 0..12) {
                    val a=i*.483f
                    val r=if(k=="obsidian") 21+rng.nextFloat()*19 else 30f
                    path.rewind()
                    path.moveTo(x+cos(a)*r,y+sin(a)*r)
                    path.lineTo(x+cos(a+.13f)*38f,y+sin(a+.13f)*38f)
                    path.lineTo(x+cos(a-.09f)*58f,y+sin(a-.09f)*58f)
                    if(k=="obsidian") {
                        c.drawPath(path,stroke(0x99cc2a0a.toInt(),4f))
                        c.drawPath(path,stroke(0xffffa43a.toInt(),1.15f))
                    } else {
                        path.lineTo(x+cos(a+.49f)*56f,y+sin(a+.49f)*56f)
                        path.close()
                        c.drawPath(path,color(withAlpha(blend(t.accent,t.accentSecondary,rng.nextFloat()),173)))
                        c.drawPath(path,stroke(if(k=="lead") Color.BLACK else Color.WHITE,if(k=="lead") 2.4f else .6f))
                    }
                }
            }
            "washi","lathe","satellite","patina","noir" -> {
                if(k=="washi") {
                    for(i in 0..11) c.drawLine(4f,i*8f+5f,w-4f,i*8f+5f,stroke(withAlpha(dark,145),1.5f))
                    c.drawRect(x-14,4f,x+14,11f,color(dark))
                    c.drawRect(x-14,h-11,x+14,h-4,color(dark))
                } else {
                    for(i in 0..20) c.drawCircle(x,y,6f+1.85f*i,stroke(withAlpha(dark,if(k=="lathe") 65 else 28),.75f))
                    if(k=="satellite") c.drawArc(6f,6f,w-6,h-6,-60f,90f,false,stroke(0xffffb670.toInt(),3f))
                }
            }
            "petals","sakura","filigree" -> {
                val count=if(k=="sakura") 5 else if(k=="petals") 16 else 8
                c.save()
                for(i in 1..count) {
                    c.rotate(360f/count,x,y)
                    val rx=if(count==5) 12f else 5f
                    c.drawOval(x-rx,7f,x+rx,25f,if(k=="filigree") stroke(rim,1f)
                        else color(if(k=="petals") 0xffffa728.toInt() else 0xcafff9f6.toInt()))
                }
                c.restore()
            }
            "leaf" -> {
                c.drawLine(14f,h-14,w-13,12f,stroke(withAlpha(bright,150),1.85f))
                for(i in 0..3) {
                    val dx=i*14f
                    c.drawLine(24f+dx,75f-dx,22f+dx,30f-dx,stroke(withAlpha(bright,105),1f))
                    c.drawLine(24f+dx,75f-dx,78f+dx,70f-dx,stroke(withAlpha(bright,105),1f))
                }
            }
            "wash","impasto" -> {
                for(i in 0..35) {
                    val l=rng.nextFloat()*w
                    val top=rng.nextFloat()*h
                    if(k=="wash") c.drawCircle(l,top,10f+rng.nextFloat()*15f,color(withAlpha(t.accentSecondary,28)))
                    else c.drawLine(l,top,l+12,top-23,stroke(withAlpha(if(i%2==0) bright else dark,116),1f+rng.nextFloat()*6f))
                }
            }
            "cad","pixel","glitch","fiber","dash","tunnel" -> {
                for(i in 0..8) {
                    val l=10f+i*10
                    when(k) {
                        "cad" -> {
                            c.drawLine(l,4f,l,h-4,stroke(withAlpha(t.textPrimary,61),.65f))
                            c.drawLine(4f,l,w-4,l,p)
                        }
                        "pixel" -> c.drawRect(l,9f,l+9f,16f,color(if(i<4) bright else main))
                        "glitch" -> {
                            val start=rng.nextFloat()*(w-27f)
                            c.drawRect(start,l,start+20f,l+2,color(withAlpha(if(i%2==0) t.accent else t.accentSecondary,160)))
                        }
                        else -> c.drawLine(l,82f,l+4f,87f,stroke(if(i<6) t.accent else t.accentSecondary,1.9f))
                    }
                }
            }
        }
        // Reserve a quiet centre for glyphs and long text (timer, tabs and dialogs).
        if (w>125f) {
            c.drawRoundRect(9f,10f,w-9f,h-10f,32f,32f,color(withAlpha(main,218)))
        }
        if(!paper && !neon) {
            color(Color.WHITE).shader=RadialGradient(x,y,39f,withAlpha(main,174),withAlpha(main,0),Shader.TileMode.CLAMP)
            c.drawCircle(x,y,39f,p)
        }
        if(wet || k=="malachite" || k=="lamplight" || k=="mercury" || k=="deco") {
            val gloss=if(wet) 136 else 80
            color(Color.WHITE).shader=LinearGradient(0f,0f,0f,39f,withAlpha(Color.WHITE,gloss),0x00ffffff,Shader.TileMode.CLAMP)
            c.drawOval(8f,6f,w-8f,47f,p)
            c.drawArc(11f,10f,w-11f,h-10f,210f,36f,false,stroke(withAlpha(Color.WHITE,200),2.3f))
            c.drawCircle(w*.29f,20f,2.4f,color(0xcaffffff.toInt()))
        }
        c.restore()
        if(!minimal) {
            stroke(rim,if(neon) 2.4f else 1.7f)
            if(!neon && k!="cad") p.shader=ramp(bright,rim,dark,rim,bright)
            c.drawPath(outline,p)
            if(k in setOf("deco","velvet","malachite","filigree","marble","album","sumi","sakura","mercury","patina","noir"))
                inset(.898f,stroke(withAlpha(if(k=="sumi") Color.WHITE else rim,154),1.15f))
        }
    }
}
