package com.musmusik.app

import android.graphics.*
import com.musmusik.app.ThemeUi.blend
import com.musmusik.app.ThemeUi.withAlpha
import kotlin.math.*

/** Coordinates in dp with zero at the centre of the track. Only the active
 * part is clipped. Markers stay centred on the same coordinate used for touch. */
internal class ArtTrack {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val foam = Path()
    private val path = Path()
    private val rect = RectF()
    private var gradient: Shader? = null
    private var prevWidth = 0f
    private var prevTheme: AppTheme? = null
    private var prevKey = ""
    private fun fill(color: Int): Paint {
        p.shader = null
        p.color = color
        p.style = Paint.Style.FILL
        return p
    }
    private fun line(color: Int, weight: Float): Paint {
        fill(color)
        p.strokeWidth = weight
        p.style = Paint.Style.STROKE
        return p
    }

    fun draw(c: Canvas, key: String, theme: AppTheme, w: Float, h: Float, unit: Float, fraction: Float,
             seconds: Float, dragging: Boolean, motion: Boolean) {
        val width = (w / unit - 20f).coerceAtLeast(1f)
        val x = width * fraction
        val a = theme.accent
        val b = theme.accentSecondary
        val white = Color.WHITE
        val fg = theme.textPrimary
        val bg = theme.background
        val muted = withAlpha(fg, if (key == "level" || key == "signal") 60 else 90)
        val t = if (motion) seconds * theme.motionSpeed / 100f else 0f
        if (prevWidth != width || prevTheme != theme || key != prevKey) {
            prevWidth = width
            prevTheme = theme
            prevKey = key
            gradient = if (key == "lava" || key == "silver") {
                val colors = if (key == "lava") intArrayOf(0xff982012.toInt(),0xffff7722.toInt(),0xffffe369.toInt(),
                    0xffff5c08.toInt(),0xff8a1305.toInt()) else intArrayOf(0xff586879.toInt(),white,
                    0xffbccde1.toInt(),0xff273849.toInt(),white)
                LinearGradient(0f,-6f,0f,6f,colors,null,Shader.TileMode.CLAMP)
            } else {
                val colors = when (key) {
                    "sail" -> intArrayOf(0xff1166b1.toInt(),0xff27bcda.toInt(),0xff6ff8ef.toInt())
                    "emerald" -> intArrayOf(0xff00a572.toInt(),0xff67e8b6.toInt(),0xff0a9f7b.toInt())
                    "spectrum_light" -> intArrayOf(0xff71deff.toInt(),0xffac7cff.toInt(),0xffff99c9.toInt(),0xffffcf73.toInt(),0xff93ffcb.toInt())
                    "sumi" -> intArrayOf(fg,blend(fg,bg,.32f),fg)
                    else -> intArrayOf(a,blend(a,b,.65f),a)
                }
                LinearGradient(0f,0f,width,0f,colors,null,Shader.TileMode.CLAMP)
            }
        }
        c.save()
        c.translate(10f*unit, h*.5f)
        c.scale(unit, unit)
        p.strokeCap = Paint.Cap.ROUND
        c.drawLine(0f,0f,width,0f,line(withAlpha(bg,148),4.4f))
        c.drawLine(0f,0f,width,0f,line(muted,2.6f))
        when (key) {
            "sail", "current", "curtain", "lava", "dunes" -> {
                val fire = key == "lava"
                val sea = key == "sail"
                val crest = if (fire) 5f else if (key == "curtain") 2f else 4f
                if (fire || sea) c.drawRoundRect(0f,-5f,width,7f,4f,4f,fill(withAlpha(fg,42)))
                c.save()
                c.clipRect(-1f,-18f,x,18f)
                for (layer in 0..1) {
                    path.rewind()
                    val steps = (width / 2f).toInt().coerceIn(18,240)
                    for (i in 0..steps) {
                        val u = width * i / steps
                        val phase = if (layer==0) -t*2.7f else t*1.8f
                        val y = -crest + layer*3.1f + when {
                            fire -> 1.4f*sin(u*.18f+phase)+.8f*sin(u*.41f-t*2f)
                            key=="dunes" -> 3.8f*sin(u*.087f)+1.4f*sin(u*.052f)
                            else -> 2.2f*sin(u*.16f+phase)+1.1f*cos(u*.071f-phase)
                        }
                        if (i==0) path.moveTo(u,y) else path.lineTo(u,y)
                    }
                    val edge = when {
                        fire -> 0xffffb636.toInt()
                        sea -> white
                        else -> blend(a,white,.43f)
                    }
                    if (!sea) c.drawPath(path,line(withAlpha(edge, if (layer==0) 245 else 170),2f))
                    if (sea) foam.set(path)
                    path.lineTo(width,6f)
                    path.lineTo(0f,6f)
                    path.close()
                    fill(white).shader = gradient
                    p.alpha = if (layer==0) 203 else 255
                    c.drawPath(path,p)
                    if (sea) c.drawPath(foam,line(withAlpha(white,if (layer==0) 240 else 154),1.25f))
                }
                for (i in 0..24) {
                    val u = (i*37f + t*8f) % width
                    val f = (i*.713f+t*.47f)%1f
                    if (fire) {
                        c.drawOval(u-4f,2f+sin(i+t)*1.5f,u+2f,5.5f,fill(0x966d160a.toInt()))
                        c.drawCircle(u,-4f-12f*f,.45f+1.1f*(1-f),fill(withAlpha(0xffffb32f.toInt(),(235*(1-f)).toInt())))
                    } else if (sea || key=="current") {
                        c.drawCircle(u,1.3f+2.8f*sin(u*.12f+t),.6f+f,fill(0xaaffffff.toInt()))
                    }
                }
                c.restore()
            }
            "vine","bloom","fern" -> {
                path.rewind()
                path.moveTo(0f,0f)
                for (i in 1..96) {
                    val u = i * width / 96f
                    path.lineTo(u, 1.8f*sin(u*.06f))
                }
                c.drawPath(path,line(muted,1f))
                c.save()
                c.clipRect(0f,-16f,x,16f)
                c.drawPath(path,line(a,2.4f))
                val step = if (key=="fern") 6 else 15
                for (i in 1..(width/step).toInt()) {
                    val u = i*step.toFloat()
                    c.save()
                    c.translate(u, 1.8f*sin(u*.06f))
                    c.scale(1f, if (i%2==0) 1f else -1f)
                    c.rotate(-47f)
                    c.drawOval(0f,-2.1f,10f,2.1f,fill(if (key=="bloom") b else blend(a,b,.42f)))
                    if (key=="bloom" && i%3==0) flower(c,10f,0f,4f,5,0xffffa4bc.toInt(),white)
                    c.restore()
                }
                c.restore()
            }
            "level","bau","panes","signal","stitch" -> {
                val n = (width / if (key=="bau") 22f else 9f).toInt().coerceAtLeast(4)
                val step = width/n
                for (i in 0 until n) {
                    val l = i*step
                    // Glitch only the completed segments. Leave the playhead and the future still.
                    val dy = if (key=="signal" && l + step < x) sin(i*1.92f+t*3f)*3f else 0f
                    val color = when {
                        key=="bau" && i%3==0 -> 0xffe6a51a.toInt()
                        key=="panes" -> blend(a,b,(i*7%11)/10f)
                        i%2==0 -> b
                        else -> a
                    }
                    val ht = if (key=="panes") 6f else if (key=="stitch") 1.3f else 3.6f
                    c.drawRoundRect(l,dy-ht,l+step-2f,dy+ht,1f,1f,fill(muted))
                    if (x>l) c.drawRoundRect(l,dy-ht,min(x,l+step-2f),dy+ht,1f,1f,fill(color))
                }
            }
            "sumi","wash","oil" -> {
                for (i in 0..12) {
                    val dy = (i-6)*.68f
                    val color = if (key=="sumi") fg else blend(a,b,i/24f)
                    val l = (i*7%9)*.74f
                    if (x>l) c.drawLine(l,dy*1.4f,x,dy*.55f+sin(i*2f),
                        line(withAlpha(color,if (key=="wash") 65 else 177),if (key=="wash") 3f else 1.05f))
                }
            }
            else -> {
                val thickness = when (key) {
                    "fluid","candy","silver","tape","film" -> 9f
                    "highway","spectrum_light","emerald","fader" -> 5f
                    else -> 2.3f
                }
                if (key=="inlay" || key=="cord" || key=="groove") {
                    for (dy in floatArrayOf(-3.9f,3.9f)) c.drawLine(0f,dy,width,dy,line(withAlpha(a,145),.8f))
                }
                if (key=="fader" || key=="ruler" || key=="photo") {
                    for (i in 0..50) {
                        val u=width*i/50f
                        c.drawLine(u,-4f,u,if (i%5==0) -12f else -7f,line(if(u<=x) a else muted,1f))
                    }
                }
                if (key=="stars") {
                    for (i in 0..14) {
                        val u = width*i/14f
                        val y = sin(i*3.85f)*6f
                        c.drawLine(u,0f,u,y,line(muted,.8f))
                        c.drawCircle(u,y,1.5f,fill(if (u<=x) white else muted))
                    }
                }
                c.drawRoundRect(0f,-thickness/2,width,thickness/2,2f,2f,fill(withAlpha(fg,60)))
                c.save()
                c.clipRect(0f,-13f,x,13f)
                fill(white).shader = gradient
                c.drawRoundRect(0f,-thickness/2,width,thickness/2,2f,2f,p)
                when (key) {
                    "fluid","silver","candy" -> {
                        c.drawLine(0f,-2.5f,width,-2.5f,line(0x98ffffff.toInt(),1.4f))
                        for (i in 0..8) c.drawCircle((t*15+i*44)%width,sin(t+i),1.2f,fill(0xbaffffff.toInt()))
                    }
                    "highway","film","tape" -> for (i in 0..35) {
                        val u=i*width/35
                        c.drawRect(u,-1f,u+4f,1f,fill(bg))
                    }
                    "cord" -> for (i in 0..(width/4).toInt()) c.drawLine(i*4f,-1.7f,i*4f+2f,1.7f,line(fg,.8f))
                }
                c.restore()
            }
        }
        val thumbY = if (key == "dunes") -4f + 3.8f*sin(x*.087f) + 1.4f*sin(x*.052f) else 0f
        c.translate(x,thumbY)
        val scale = if (dragging && motion) 1.16f else 1f
        c.scale(scale,scale)
        when(key) {
            "level" -> {
                c.drawRect(-5f,-9f,5f,9f,fill(bg))
                c.drawRect(-4f,-8f,4f,8f,fill(fg))
                c.drawRect(-2f,-6f,2f,6f,fill(a))
            }
            "lamp" -> {
                val pulse = .9f + .1f*cos(t*2.7f)
                c.drawCircle(0f,1f,11f*pulse,fill(withAlpha(a,57)))
                path.rewind()
                path.moveTo(0f,-10f)
                path.cubicTo(2f,-5f,6f,-3f,6f,1f)
                path.cubicTo(6f,9f,-6f,9f,-6f,1f)
                path.quadTo(-6f,-2f,0f,-10f)
                c.drawPath(path,fill(a))
                c.drawPath(path,line(0xffffebbd.toInt(),1f))
                c.drawCircle(-2f,1.4f,1.45f,fill(white))
            }
            "sail" -> boat(c,t,dragging)
            "lava" -> {
                c.drawCircle(0f,0f,9f,fill(0xff341306.toInt()))
                c.drawCircle(0f,0f,7.8f,fill(0xffffefb8.toInt()))
                c.drawCircle(0f,0f,6.6f,fill(0xffff7023.toInt()))
                c.drawCircle(-.7f,-.5f,4f,fill(0xffffec93.toInt()))
                if (dragging && motion) for(i in 1..6)
                    c.drawCircle(-i*2.7f,-10f-7f*sin(i*1.4f+t),1.3f,fill(0xffffbf52.toInt()))
            }
            "lantern" -> {
                c.drawOval(-7f,-10f,7f,8f,fill(0xffff593e.toInt()))
                for (i in -2..2) c.drawLine(-6f,i*3f,6f,i*3f,line(0x8c792a1c.toInt(),.8f))
                c.drawRect(-4f,-11f,4f,-8f,fill(fg))
                c.drawLine(0f,8f,0f,13f,line(a,2f))
            }
            "bloom","sunflower" -> flower(c,0f,0f,8.5f,if(key=="bloom") 5 else 11,
                if(key=="bloom") 0xffff9bb6.toInt() else 0xffffc522.toInt(), if(key=="bloom") white else 0xff744623.toInt())
            "fader","tape","film","photo","ruler","sumi","signal" -> {
                c.drawRoundRect(-6.5f,-11f,6.5f,11f,1.8f,1.8f,fill(bg))
                c.drawRoundRect(-5f,-10f,5f,10f,1.2f,1.2f,fill(if (key=="sumi") 0xffc3261c.toInt() else a))
                c.drawLine(0f,-7f,0f,7f,line(ThemeCustomization.contrastText(p.color),if (key=="film") 2.4f else 1.6f))
            }
            "emerald","inlay","cord","panes","stitch","spectrum_light","bau" -> {
                c.rotate(45f)
                c.drawRect(-6.8f,-6.8f,6.8f,6.8f,fill(bg))
                c.drawRect(-6f,-6f,6f,6f,fill(fg))
                c.drawRect(-4.3f,-4.3f,4.3f,4.3f,fill(if (key=="emerald") 0xff007854.toInt() else b))
                c.drawLine(-4f,-4f,4f,-4f,line(white,1.4f))
                c.drawLine(-4f,-4f,3f,3f,line(withAlpha(white,140),1f))
            }
            "stars" -> {
                c.drawCircle(0f,0f,6f,fill(bg))
                for(i in 0..3) {
                    c.drawOval(-1.8f,-10f,1.8f,10f,fill(if(i%2==0) white else a))
                    c.rotate(45f)
                }
            }
            else -> {
                val size = if (key=="sand") 4.4f else 6.4f
                c.drawOval(-6.4f,-size,6.4f,size,fill(if (key=="dunes") 0xffffbf55.toInt() else a))
                c.drawOval(-6.4f,-size,6.4f,size,line(withAlpha(fg,200),1.1f))
                c.drawOval(-4.5f,-size*.78f,.8f,-size*.19f,fill(0xc5ffffff.toInt()))
            }
        }
        c.restore()
    }

    private fun flower(c: Canvas, x: Float, y: Float, size: Float, count: Int, color: Int, center: Int) {
        c.save()
        c.translate(x,y)
        for(i in 1..count) {
            c.rotate(360f/count)
            c.drawOval(-size*.32f,-size,size*.32f,0f,fill(color))
        }
        if (size > 8f) {
            c.drawCircle(0f,0f,size*.6f,fill(if (count == 5) 0xff88224b.toInt() else Color.WHITE))
        }
        c.drawCircle(0f,0f,size*.4f,fill(center))
        c.restore()
    }

    private fun boat(c: Canvas,t: Float,dragging: Boolean) {
        val navy = 0xff164269.toInt()
        c.translate(0f,1.3f*sin(t*2.5f))
        c.rotate(4f*sin(t*2.1f))
        if (dragging) for (i in 1..6) c.drawLine(-3f*i,4f+i%2,-3f*i-1.6f,4f+i%2,line(Color.WHITE,1.4f))
        c.drawLine(0f,-17f,0f,0f,line(navy,1.4f))
        path.rewind()
        path.moveTo(-1f,-16f)
        path.quadTo(-8f,-9f,-8f,-3f)
        path.lineTo(-1f,-3f)
        path.close()
        path.moveTo(1f,-12f)
        path.lineTo(7.5f,-3f)
        path.lineTo(1f,-3f)
        path.close()
        c.drawPath(path,fill(Color.WHITE))
        c.drawPath(path,line(navy,.8f))
        path.rewind()
        path.moveTo(-9f,-1f)
        path.lineTo(9f,-1f)
        path.lineTo(5f,4f)
        path.lineTo(-5f,4f)
        path.close()
        c.drawPath(path,fill(navy))
        c.drawLine(-7f,0f,7f,0f,line(0xffffac54.toInt(),1.5f))
        c.drawLine(0f,-17f,4f,-16f,line(0xffdd3e25.toInt(),2f))
    }
}
