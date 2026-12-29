package com.musmusik.app

import android.graphics.*
import kotlin.math.*

/** A small, deterministic foreground pass. Geometry is in 400-wide scene space.
 * It knows nothing about FFT, queue position or album decoding. */
internal class Atmosphere {
    companion object {
        // Follow the background when the user mixes it with a different keyboard.
        fun kind(t: AppTheme): String {
            if (t.imageUri.isNotEmpty()) return ""
            val sceneDecoration = when (t.backgroundStyle) {
                "scene_b1" -> "petals"
                "scene_a1","scene_e2","scene_g3" -> "rain"
                "scene_b0","scene_c1","scene_c2","scene_g4","scene_g7" -> "stars"
                else -> ""
            }
            // An explicitly mixed decorative layer remains independent.
            if (t.decoration in setOf("rain","stars","petals") && t.decoration != sceneDecoration)
                return t.decoration
            if (t.backgroundStyle == "scene_a1") return "rain" // keep cached refracting droplets
            if (SceneAtmosphere.owns(t.backgroundStyle)) return t.backgroundStyle
            return when (t.decoration) {
                "rain", "stars", "petals" -> t.decoration
                else -> when (t.backgroundStyle) {
                    "scene_f7" -> "embers"
                    "scene_b1",AppTheme.BG_SAKURA -> "petals"
                    "scene_a2","scene_e1","scene_e4",AppTheme.BG_RAIN,AppTheme.BG_NEON_CITY -> "rain"
                    AppTheme.BG_NEBULA,AppTheme.BG_STARS,AppTheme.BG_COSMOS -> "stars"
                    "scene_e3","scene_e5","scene_d0","scene_c0","scene_a0" -> "water"
                    "scene_e7","scene_d2","scene_e6","scene_d4","scene_g5","scene_d1" -> "mist"
                    "scene_d5","scene_g6" -> "leaves"
                    "scene_d6","scene_b2","scene_g0","scene_g1" -> "motes"
                    "scene_f0","scene_f1","scene_f2","scene_f3","scene_f4","scene_f5","scene_f6",
                    "scene_d3","scene_d7","scene_g2","scene_e0","vaults" -> "beam"
                    else -> ""
                }
            }
        }
    }

    private val scenes = SceneAtmosphere()
    private val mist = RadialGradient(0f,0f,1f,0x8bf6f6ff.toInt(),0x00ecebff,Shader.TileMode.CLAMP)
    private val beam = LinearGradient(-1f,0f,1f,0f,intArrayOf(0x00ffffff,0x53fff0c8,0x00ffffff),null,Shader.TileMode.CLAMP)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val curve = Path()
    private val petal = Path().apply {
        moveTo(0f,5f)
        cubicTo(-6f,1f,-4f,-6f,-1f,-5f)
        lineTo(0f,-3f)
        cubicTo(4f,-8f,6f,2f,0f,5f)
        close()
    }
    private val seeds = FloatArray(64) { ((it*173 + 71) % 307) / 307f }
    private val glow = RadialGradient(0f,0f,1f,0x68ffbb53,0x00ff5610,Shader.TileMode.CLAMP)
    private var intensity = 1f
    private fun ink(rgb: Int, alpha: Float, width: Float = 0f) = paint.apply {
        shader = null
        color = rgb or Color.BLACK
        this.alpha = (alpha*intensity).toInt().coerceIn(0,255)
        strokeWidth = width
        style = if (width > 0) Paint.Style.STROKE else Paint.Style.FILL
    }

    // Two small glass stamps per palette. Only their opacity, dimensions and
    // position change while sliding. Keep a separate stretchable meniscus.
    private val lensPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val lensBox = RectF()
    private class Drop(val rgb: Int) {
        val lens = Bitmap.createBitmap(40,48,Bitmap.Config.ARGB_8888)
        val trail = Bitmap.createBitmap(16,96,Bitmap.Config.ARGB_8888)
        init {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x510b1026 }
            val c = Canvas(lens)
            c.drawOval(3f,3f,37f,45f,p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 5f
            p.color = rgb or Color.BLACK
            p.alpha = 192
            c.drawArc(3f,3f,37f,45f,10f,124f,false,p)
            p.style = Paint.Style.FILL
            p.color = 0xe7ffffff.toInt()
            c.drawCircle(15f,18f,4.7f,p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 8f
            p.strokeCap = Paint.Cap.ROUND
            p.color = rgb or Color.BLACK
            p.alpha = 62
            Canvas(trail).drawPath(Path().apply {
                moveTo(5f,5f)
                cubicTo(14f,24f,1f,71f,8f,96f)
            },p)
        }
    }
    private var clear: Drop? = null
    private var tinted: Drop? = null

    private fun rain(c: Canvas, h: Float, t: Float, theme: AppTheme) {
        val window = theme.backgroundStyle == "scene_a1"
        val cold = theme.backgroundStyle == "scene_a2"
        val rgb = if (window) 0xffd49f else 0xc3eeff
        val glass = clear?.takeIf { it.rgb == rgb } ?: Drop(rgb).also { clear = it }
        val color = tinted?.takeIf { it.rgb == theme.accent } ?: Drop(theme.accent).also { tinted = it }
        // The Tokyo scene is a room with a window on the right, not a wet
        // camera lens across the bookshelves. Place its foreground rain on
        // the glass. Sparse near/far drops produce depth without a screenful
        // of animated white dashes competing with the album and track text.
        val count = if (window) 22 else 28
        for (i in 0 until count) {
            val near = i % 4 == 0
            val r = (if (near) 2.2f else .65f) + seeds[i] * (if (near) 1.4f else .95f)
            val x = if (window) 156f+239f*seeds[31+i] else 396f*seeds[31+i]
            val u = (seeds[i+5] + t*(.035f+.048f*seeds[i]) *
                (if (window) .65f else 1.35f))%1
            val v = u*u*(3-2*u)
            val y = h*(.028f+.56f*v)
            val a = sin(u*PI.toFloat())
            val drop = if (near && i%3==0) color else glass
            val opacity = if (near) .76f else .46f
            lensPaint.alpha = (255*a*intensity*opacity).toInt().coerceIn(0,255)
            if (near) {
                val start = y-r*(if (cold) 15f else 11f)*a
                lensBox.set(x-.51f*r,start,x+.51f*r,y)
                c.drawBitmap(drop.trail,null,lensBox,lensPaint)
            }
            lensBox.set(x-1.06f*r,y-1.68f*r,x+1.06f*r,y+1.18f*r)
            c.drawBitmap(drop.lens,null,lensBox,lensPaint)
        }
    }

    private fun water(c: Canvas, h: Float, t: Float, theme: AppTheme) {
        val deep = theme.backgroundStyle == "scene_c0"
        val waterfall = theme.backgroundStyle == "scene_a0"
        val y = h*when {
            deep -> .14f
            waterfall -> .45f
            theme.backgroundStyle=="scene_d0" -> .4f
            theme.backgroundStyle=="scene_e5" -> .34f
            else -> .49f
        }
        for (i in 0..22) {
            val x = (seeds[i]*500f + t*(7f+i%6))%500-60
            val v = sin(i+t*1.5f)
            val top = y+seeds[27+i]*h*.104f + v*3
            val len = 17f+seeds[i]*56f
            curve.rewind()
            curve.moveTo(x,top)
            curve.cubicTo(x+len*.33f,top+7*v,x+len*.7f,top-6*v,x+len,top+v)
            c.drawPath(curve,ink(if(i%2==0) theme.accent else 0xfff9e9,62f+v*46,1.35f))
            if (deep && i%4==0) {
                val u=(seeds[i]+.071f*t)%1
                c.drawCircle(38f+seeds[i]*320f+sin(t+i)*4,h*(.57f-.42f*u),1.2f+3*seeds[i],
                    ink(0xcbffff,155*sin(u*PI.toFloat()),.94f))
            }
        }
    }

    fun draw(c: Canvas,theme: AppTheme, kind: String, ms: Long, w: Int = c.width, height: Int = c.height) {
        if (w <= 0 || height <= 0) return
        val scale = w / 400f
        val h = height / scale
        val t = (ms % 3600000L) * .00001f * theme.motionSpeed
        intensity = theme.motionIntensity.coerceIn(0,100) * .01f
        c.save()
        c.scale(scale,scale)
        c.clipRect(0f,0f,400f,h*.63f)
        if (scenes.draw(c,kind,h,t,theme)) { c.restore(); return }
        when(kind) {
            "rain" -> rain(c,h,t,theme)
            "water" -> water(c,h,t,theme)
            "beam" -> {
                val angle = when(theme.backgroundStyle) {
                    "scene_f6","scene_f0" -> 28f
                    "scene_f2","vaults" -> 6f
                    "scene_g2","scene_e0" -> -52f
                    else -> -23f
                }
                c.translate(193f+221f*sin(t*.24f),h*.27f)
                c.rotate(angle)
                c.scale(if (theme.backgroundStyle=="scene_d7") 46f else 91f,h*.39f)
                c.drawRect(-1f,-1f,1f,1f,ink(0xffffff,145f).apply { shader=beam })
                c.translate(.94f,0f)
                c.scale(.16f,1f)
                c.drawRect(-1f,-1f,1f,1f,ink(0xffffff,90f).apply { shader=beam })
            }
            "mist" -> for (i in 0..4) {
                c.save()
                c.translate((seeds[i]*690f+t*(4+i))%690f-145f,h*(.24f+.19f*seeds[i+12]+.04f*sin(t*.22f+i)))
                c.scale(166f,22f+seeds[i]*55)
                c.drawCircle(0f,0f,1f,ink(0xffffff,130f).apply { shader=mist })
                c.restore()
            }
            "stars","motes" -> {
                val stars = kind=="stars"
                for(i in 0..31) {
                    val u=(seeds[i]+.014f*t)%1
                    val v=(seeds[i+31]+.011f*t)%1
                    val a=(.6f+.36f*sin(t+i*4f))*sin(u*PI.toFloat())
                    c.drawCircle(if(stars) u*400 else seeds[i]*400+sin(i+t)*10,h*.57f*(1-v),
                        if (stars) .6f+seeds[i] else .9f+seeds[i]*2,ink(if(stars) 0xf1ffff else 0xffc167,a*216))
                }
                val streak=t%17f
                if(stars && streak<1f && theme.backgroundStyle!="scene_g7") {
                    val x=365-204*streak
                    val y=h*(.12f+.21f*streak)
                    c.drawLine(x,y,x+51f,y-h*.0525f,ink(0xfff9df,156*sin(PI.toFloat()*streak),1.2f))
                }
            }
            "petals","leaves" -> for (i in 0..15) {
                val u = (seeds[i]+t*(.03f+.034f*seeds[i+16]))%1
                val x = seeds[i+28]*390f+22f*cos(t*.81f+i)+u*24
                c.save()
                c.translate(x,(.02f+u*.58f)*h)
                c.rotate(43*t+97*i)
                c.scale(.27f+abs(cos(t+i))*.83f,.62f+seeds[i]*.78f)
                c.drawPath(petal,ink(if (kind=="leaves") theme.accent else if (i%2==0) 0xffbddb else 0xfff1de,237*sin(u*PI.toFloat())))
                c.restore()
            }
            "embers" -> {
                c.save()
                c.translate(209f,.344f*h)
                c.scale(108f,123f)
                c.drawCircle(0f,0f,1f,ink(0xffffff,180+60*sin(t*4)).apply { shader=glow })
                c.restore()
                for(i in 0..23) {
                    val u = (seeds[i]+t*(.13f+.1f*seeds[25+i]))%1f
                    val x = 20f+seeds[32+i]*355+u*18*sin(i+t*2f)
                    val y = (.53f-.41f*u)*h
                    c.drawLine(x,y,x+1f,y-2-4*seeds[i],ink(if(i%2==0) 0xff8530 else 0xffda73,
                        241*sin(u*PI.toFloat()),.8f+seeds[i]))
                }
            }
        }
        c.restore()
    }
}

