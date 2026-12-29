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
        val x = width * fraction.coerceIn(0f,1f)
        val a = ThemeUi.readable(theme.accent, theme.background, 2.7)
        val b = ThemeUi.readable(theme.accentSecondary, theme.background, 2.7)
        val white = Color.WHITE
        val fg = theme.textPrimary
        val bg = theme.background
        val muted = withAlpha(fg, if (key == "level" || key == "signal") 68 else 90)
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
                    "inlay","foil" -> intArrayOf(0xffae6c23.toInt(),0xffffde79.toInt(),0xffb67931.toInt(),0xffffef9e.toInt())
                    "cobalt" -> intArrayOf(0xff163493.toInt(),0xff639ee0.toInt(),0xff163493.toInt())
                    "sunset" -> intArrayOf(0xffc0541e.toInt(),0xffffcd66.toInt(),0xffff7531.toInt())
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
        c.drawLine(0f,0f,width,0f,line(withAlpha(bg,148),5.2f))
        c.drawLine(0f,0f,width,0f,line(muted,3.2f))
        when (key) {
            "gothic_rail" -> {
                // Three fine tracery ribs and pointed window arches; neutral ahead of the needle.
                val n = (width/18f).toInt().coerceAtLeast(4)
                val step=width/n
                for(i in 0 until n) {
                    val u=i*step
                    path.rewind()
                    path.moveTo(u,-1f)
                    path.quadTo(u+step*.11f,-6f,u+step*.5f,-8f)
                    path.quadTo(u+step*.89f,-6f,u+step,-1f)
                    c.drawPath(path,line(muted,.9f))
                }
                line(a,2.1f).shader=gradient
                c.drawLine(0f,0f,x,0f,p)
                c.save()
                c.clipRect(0f,-10f,x,9f)
                for(i in 0 until n) {
                    val u=i*step
                    path.rewind()
                    path.moveTo(u,0f)
                    path.quadTo(u+step*.06f,-6f,u+step*.5f,-8f)
                    path.quadTo(u+step*.94f,-6f,u+step,0f)
                    c.drawPath(path,line(withAlpha(fg,205),.87f))
                    c.drawLine(u,3f,u+step,3f,line(a,.65f))
                }
                c.restore()
            }
            "cad_measure" -> {
                // Dimension line under the drafting scale, with a precise cursor above it.
                for (i in 0..40) {
                    val u=width*i/40f
                    c.drawLine(u,-4f,u,if(i%5==0) -10f else -6.5f,
                        line(if(u<=x) a else muted,if(i%5==0) 1.05f else .65f))
                }
                c.drawLine(0f,3.8f,width,3.8f,line(muted,.7f))
                c.drawLine(0f,0f,x,0f,line(a,2f))
            }
            "fiber_line" -> {
                c.drawLine(0f,-1.7f,width,-1.7f,line(muted,1.3f))
                c.drawLine(0f,1.7f,width,1.7f,line(muted,1.3f))
                c.save(); c.clipRect(0f,-10f,x,10f)
                c.drawLine(0f,-1.7f,width,-1.7f,line(a,1.6f))
                c.drawLine(0f,1.7f,width,1.7f,line(b,1.6f))
                for(i in 0..15) {
                    val u=(i*41f+t*28f)%width
                    c.drawLine(u-8f,-1.7f,u,-1.7f,line(white,.95f))
                    c.drawLine(u-8f,1.7f,u,1.7f,line(withAlpha(white,173),.95f))
                }
                c.restore()
            }
            "violet_drop" -> {
                // Condensed droplets in a narrow illuminated glass channel.
                c.drawRoundRect(0f,-4f,width,4f,4f,4f,line(withAlpha(a,94),.85f))
                c.save(); c.clipRect(0f,-8f,x,8f)
                fill(white).shader=gradient
                c.drawRoundRect(0f,-3.3f,width,3.3f,3f,3f,p)
                val n=(width/17f).toInt().coerceAtLeast(3)
                for(i in 0..n) {
                    val u=(i*17f+t*3.2f)%width
                    c.drawOval(u-1.6f,-2.3f,u+1.6f,.7f,fill(withAlpha(fg,82)))
                    c.drawCircle(u-.7f,-1.6f,.6f,fill(withAlpha(white,219)))
                }
                c.restore()
            }
            "dream_cloud" -> {
                c.save(); c.clipRect(0f,-9f,x,9f)
                val n=(width/14f).toInt().coerceAtLeast(3)
                for(i in 0..n) {
                    val u=i*14f
                    val y=sin(i*1.41f+t*.6f)*1.8f
                    val radius=5f+2.6f*sin(i*.88f+t*.42f)
                    c.drawOval(u-10f,y-radius*.65f,u+10f,y+radius*.65f,fill(withAlpha(a,174)))
                    c.drawOval(u-6f,y-radius*.75f,u+8f,y+radius*.15f,fill(withAlpha(white,106)))
                }
                c.restore()
            }
            "bookmark" -> {
                // Book cloth with a gold seam and fine horizontal leather grain.
                c.drawRoundRect(0f,-4f,width,4f,1f,1f,fill(withAlpha(bg,230)))
                c.drawRoundRect(0f,-3.5f,width,3.5f,1f,1f,line(muted,.6f))
                c.save(); c.clipRect(0f,-7f,x,7f)
                c.drawRect(0f,-3.3f,width,3.3f,fill(blend(bg,a,.52f)))
                for(i in 0..(width/7).toInt()) {
                    val u=i*7f
                    c.drawLine(u,-2.4f,u+3f,-2.4f,line(withAlpha(a,210),.9f))
                    c.drawLine(u,2.4f,u+3f,2.4f,p)
                }
                c.restore()
            }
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
            "sunset","fluid","jet","silver","candy","tube","lanes" -> {
                val glass = key=="fluid" || key=="silver"
                val neon = key=="tube" || key=="lanes"
                c.drawRoundRect(0f,-4f,width,4f,4f,4f,fill(withAlpha(fg,32)))
                c.save()
                c.clipRect(0f,-16f,x,16f)
                when {
                    glass -> {
                        path.rewind()
                        path.moveTo(0f,4f)
                        for (i in 0..72) {
                            val u=width*i/72
                            path.lineTo(u,-3.6f+1.55f*sin(u*.072f+t*2))
                        }
                        path.lineTo(width,4f)
                        path.close()
                        fill(white).shader=gradient
                        c.drawPath(path,p)
                        c.drawPath(path,line(0xbcffffff.toInt(),1.1f))
                        for (i in 0..9) c.drawOval((t*26+i*59)%width-12f,0f,(t*26+i*59)%width,1.3f,fill(0xc7ffffff.toInt()))
                    }
                    neon -> for (i in 0..(width/13).toInt()) {
                        val u=i*13f
                        val color=if (i%4==0) b else a
                        c.drawLine(u,0f,u+8f,0f,line(withAlpha(color,70),9f))
                        c.drawLine(u,-2f,u+8f,-2f,line(color,2.4f))
                        c.drawLine(u,2f,u+if(key=="lanes") 4f else 8f,2f,line(b,1.5f))
                    }
                    key=="candy" -> {
                        c.drawRoundRect(0f,-4f,width,4f,4f,4f,fill(a))
                        for (i in 1..(width/10).toInt()) c.drawLine(i*10f,-3f,i*10f-4f,3f,line(0xffffb3ca.toInt(),4f))
                        c.drawLine(0f,-2f,width,-2f,line(0xaaffffff.toInt(),1.3f))
                    }
                    else -> {
                        line(a,3.4f).shader=gradient
                        c.drawLine(0f,0f,width,0f,p)
                        for(i in 0..19) {
                            val u=x-(i*37f+t*9)%width
                            val y=sin(i*1.72f+t)*if(key=="jet") 4f else 8f
                            c.drawLine(u-12f,y,u,y,line(withAlpha(if(i%2==0) a else b,154),1f))
                        }
                    }
                }
                c.restore()
            }
            "vine","bloom","fern","sunflower" -> {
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
                if (key=="bloom") {
                    for (i in 0 until (x / 54f).toInt()) {
                        val u = i * 54f + 7f
                        val y = if (i%2==0) -10f else 10f
                        c.drawLine(u,1.8f*sin(u*.06f),u+16f,y,line(0xff733148.toInt(),1.5f))
                        flower(c,u+16f,y,4.2f,5,0xffe96994.toInt(),white)
                    }
                }
                val step = if (key=="fern") 6 else 15
                for (i in 1..(width/step).toInt()) {
                    val u = i*step.toFloat()
                    c.save()
                    c.translate(u, 1.8f*sin(u*.06f))
                    c.scale(1f, if (i%2==0) 1f else -1f)
                    c.rotate(-47f)
                    c.drawOval(0f,-2.1f,10f,2.1f,fill(if (key=="bloom") b else blend(a,b,.42f)))
                    // Keep the large blossom at the real playhead. The rail is a stem.
                    c.restore()
                }
                c.restore()
            }
            "slab","field","cobalt","level","bau","panes","signal","stitch" -> {
                val n = (width / when(key) { "bau","slab" -> 22f; "field" -> 57f; else -> 9f }).toInt().coerceAtLeast(4)
                val step = width/n
                for (i in 0 until n) {
                    val l = i*step
                    // Glitch only the completed segments. Leave the playhead and the future still.
                    val dy = if (key=="signal" && l + step < x) sin(i*1.92f+t*3f)*3f else 0f
                    val color = when {
                        key=="bau" && i%3==0 -> 0xffe6a51a.toInt()
                        key=="cobalt" -> 0xff244796.toInt()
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
                    "column","tape","film" -> 9f
                    "highway","spectrum_light","emerald","fader" -> 5f
                    else -> 3.6f
                }
                if (key=="inlay" || key=="cord" || key=="groove") {
                    for (dy in floatArrayOf(-3.9f,3.9f)) c.drawLine(0f,dy,width,dy,line(withAlpha(a,145),.8f))
                }
                if (key=="fader" || key=="ruler" || key=="photo" || key=="summit") {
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
                    "inlay","column","foil" -> for (i in 0..(width/19).toInt()) {
                        val u=i*19f
                        c.drawLine(u,-3f,u+3f,3f,line(withAlpha(fg,132),.9f))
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
            "gothic_rail" -> {
                path.rewind()
                path.moveTo(0f,-11f)
                path.quadTo(-8f,-4f,-7f,8f)
                path.lineTo(7f,8f)
                path.quadTo(8f,-4f,0f,-11f)
                path.close()
                c.drawPath(path,fill(blend(bg,a,.22f)))
                c.drawPath(path,line(fg,1.3f))
                c.drawLine(0f,-8f,0f,8f,line(a,.9f))
                c.drawArc(-4f,-4f,4f,4f,190f,160f,false,line(b,1.1f))
            }
            "cad_measure" -> {
                c.drawLine(0f,-11f,0f,11f,line(fg,1.35f))
                c.drawRect(-6f,-5f,6f,5f,line(a,.9f))
                path.rewind()
                path.moveTo(-2.8f,-10f);path.lineTo(2.8f,-10f);path.lineTo(0f,-6f);path.close()
                c.drawPath(path,fill(a))
                c.drawLine(-10f,0f,-4f,0f,line(fg,.8f))
                c.drawLine(4f,0f,10f,0f,p)
            }
            "fiber_line" -> {
                c.drawCircle(0f,0f,9f,fill(withAlpha(a,63)))
                c.drawRoundRect(-3.8f,-10f,3.8f,10f,3.8f,3.8f,fill(bg))
                c.drawRoundRect(-3.8f,-10f,3.8f,10f,3.8f,3.8f,line(a,1.3f))
                c.drawLine(0f,-6f,0f,6f,line(white,1.5f))
            }
            "violet_drop" -> {
                path.rewind()
                path.moveTo(0f,-10f)
                path.cubicTo(4f,-5f,8f,1f,6f,5f)
                path.cubicTo(3f,12f,-6f,9f,-7f,3f)
                path.cubicTo(-8f,0f,-4f,-7f,0f,-10f)
                c.drawPath(path,fill(blend(a,b,.55f)))
                c.drawPath(path,line(withAlpha(white,219),1.1f))
                c.drawOval(-4.6f,-2.8f,-2.2f,1f,fill(withAlpha(white,218)))
            }
            "dream_cloud" -> {
                c.drawCircle(0f,0f,8.5f,fill(blend(a,b,.55f)))
                c.drawCircle(0f,0f,8.5f,line(withAlpha(white,230),1f))
                c.drawOval(-4.7f,-5.7f,2.3f,-.5f,fill(withAlpha(white,205)))
                c.drawArc(-6f,-5f,6f,7f,14f,105f,false,line(withAlpha(b,170),1.2f))
            }
            "bookmark" -> {
                path.rewind()
                path.moveTo(-5f,-10f);path.lineTo(5f,-10f);path.lineTo(5f,11f)
                path.lineTo(0f,7f);path.lineTo(-5f,11f);path.close()
                c.drawPath(path,fill(blend(bg,a,.55f)))
                c.drawPath(path,line(a,1.1f))
                c.drawLine(-2.8f,-8f,-2.8f,6.4f,line(withAlpha(fg,175),.8f))
                c.drawLine(2.8f,-8f,2.8f,6.4f,p)
            }
            "fluid","silver","candy","current" -> {
                val metal = key=="silver"
                val color = when(key) {
                    "silver" -> 0xffcbdcea.toInt()
                    "candy" -> 0xffda145d.toInt()
                    "current" -> 0xff0099be.toInt()
                    else -> blend(a,b,.5f)
                }
                path.rewind()
                path.moveTo(0f,if(key=="current") -14f else -9f)
                path.cubicTo(5f,-7f,9f,-3f,8f,3f)
                path.cubicTo(6f,12f,-6f,12f,-8f,3f)
                path.cubicTo(-9f,-3f,-5f,-7f,0f,if(key=="current") -14f else -9f)
                c.drawPath(path,line(0xff182940.toInt(),3f))
                if (metal) fill(white).shader=gradient else fill(color)
                c.drawPath(path,p)
                c.drawPath(path,line(white,1.3f))
                c.drawOval(-5f,-5f,-1f,-1f,fill(white))
                c.drawArc(-6f,-6f,6f,7f,26f,78f,false,line(white,1.5f))
            }
            "tube","lanes","jet","highway","curtain" -> {
                for (i in 4 downTo 1) c.drawLine(0f,-9f,0f,9f,line(withAlpha(a,50),4f*i))
                c.drawLine(-3f,8f,1f,-8f,line(b,5f))
                c.drawLine(0f,-11f,0f,11f,line(white,2.4f))
            }
            "splice","nib","foil","summit","slab","field","column","cobalt","stitch" -> {
                val needle = key=="stitch" || key=="nib" || key=="summit"
                if (needle) {
                    path.rewind()
                    path.moveTo(0f,-11f)
                    path.lineTo(5f,-3f)
                    path.lineTo(0f,11f)
                    path.lineTo(-5f,-3f)
                    path.close()
                    c.drawPath(path,line(bg,3f))
                    c.drawPath(path,fill(fg))
                    c.drawOval(-1.6f,-6f,1.6f,-1f,fill(bg))
                    c.drawLine(0f,1f,0f,8f,line(a,1f))
                } else {
                    val tile=key=="cobalt"
                    val size=if(tile) 8f else if(key=="splice") 3f else 6f
                    c.drawRect(-size,-10f,size,10f,fill(if(tile) white else fg))
                    c.drawRect(-size,-10f,size,10f,line(if(tile) 0xff204b9b.toInt() else bg,1.4f))
                    if (tile) flower(c,0f,0f,6f,6,0xff204b9b.toInt(),white)
                    else {
                        c.drawRect(-size,-9f,size,-6f,fill(a))
                        c.drawRect(-size,6f,size,9f,fill(a))
                        c.drawLine(0f,-6f,0f,6f,line(bg,1.5f))
                    }
                }
            }
            "sunset","dunes" -> {
                for(i in 0..11) {
                    c.rotate(30f)
                    c.drawLine(0f,8f,0f,10f,line(0xffffcc61.toInt(),1.1f))
                }
                c.drawCircle(0f,0f,6.6f,fill(0xffffa620.toInt()))
                c.drawCircle(0f,0f,5.1f,fill(0xfffff2b1.toInt()))
                c.drawLine(-6f,2f,6f,2f,line(0xffcb6608.toInt(),1.2f))
            }
            "groove" -> {
                c.drawCircle(0f,0f,8.5f,fill(0xff191715.toInt()))
                c.drawCircle(0f,0f,8.5f,line(a,1.3f))
                c.drawCircle(0f,0f,4f,fill(b))
                c.drawCircle(0f,0f,1.6f,fill(white))
            }
            "oil" -> {
                c.rotate(33f)
                c.drawRoundRect(-3.3f,-2f,3.3f,10f,1.5f,1.5f,fill(0xffc28e43.toInt()))
                c.drawRect(-3.6f,-5f,3.6f,-1.2f,fill(0xffb3a28a.toInt()))
                path.rewind()
                path.moveTo(-3.6f,-4f); path.quadTo(-5.4f,-6f,-2.4f,-11f)
                path.quadTo(5.2f,-10f,3.6f,-4f); path.close()
                c.drawPath(path,fill(a));c.drawPath(path,line(withAlpha(fg,211),.8f))
                c.drawLine(-1.6f,-8.8f,-.3f,-4.8f,line(b,.9f))
            }
            "wash" -> {
                path.rewind()
                for(i in 0..36) {
                    val z=2*PI.toFloat()*i/36f
                    val r=7.6f+1.1f*sin(3*z)+.8f*cos(5*z)
                    if(i==0) path.moveTo(r*cos(z),r*sin(z)) else path.lineTo(r*cos(z),r*sin(z))
                }
                path.close()
                c.drawPath(path,fill(withAlpha(a,212)))
                c.drawPath(path,line(withAlpha(fg,148),.85f))
                c.drawOval(-5f,-5.2f,1f,.1f,fill(withAlpha(white,170)))
            }
            "fern" -> {
                c.rotate(-42f)
                c.drawLine(0f,-10f,0f,10f,line(fg,1.2f))
                for(i in 0..3) {
                    val y=-7f+i*4f
                    val size=3.1f+i*.65f
                    c.drawOval(-size,y-1.5f,0f,y+1.5f,fill(a))
                    c.drawOval(0f,y-1.5f,size,y+1.5f,fill(b))
                }
            }
            "vine" -> {
                c.rotate(-36f)
                c.drawOval(-9f,-5f,9f,5f,fill(a))
                c.drawOval(-9f,-5f,9f,5f,line(fg,1.4f))
                c.drawLine(-8f,0f,6f,0f,line(ThemeCustomization.contrastText(a),1.6f))
            }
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
                path.rewind()
                path.moveTo(0f,-13f)
                path.lineTo(6f,-2f)
                path.lineTo(0f,12f)
                path.lineTo(-7f,3f)
                path.close()
                c.drawPath(path,line(0xff3d1205.toInt(),4f))
                c.drawPath(path,fill(0xffff5a0a.toInt()))
                c.drawPath(path,line(0xffffbc45.toInt(),1.7f))
                c.drawLine(0f,-11f,0f,11f,line(0xfffff8ba.toInt(),2.6f))
                if (dragging && motion) for(i in 1..6)
                    c.drawCircle(-i*2.7f,-10f-7f*sin(i*1.4f+t),1.3f,fill(0xffffbf52.toInt()))
            }
            "lantern" -> {
                c.drawOval(-7f,-10f,7f,8f,fill(0xffff593e.toInt()))
                for (i in -2..2) c.drawLine(-6f,i*3f,6f,i*3f,line(0x8c792a1c.toInt(),.8f))
                c.drawRect(-4f,-11f,4f,-8f,fill(fg))
                c.drawLine(0f,8f,0f,13f,line(a,2f))
            }
            "bloom","sunflower" -> flower(c,0f,0f,10f,if(key=="bloom") 5 else 11,
                if(key=="bloom") 0xffff9bb6.toInt() else 0xffffc522.toInt(), if(key=="bloom") white else 0xff744623.toInt())
            "fader" -> {
                c.drawRoundRect(-8f,-12f,8f,12f,2f,2f,fill(0xff0f1721.toInt()))
                c.drawRoundRect(-7f,-11f,7f,11f,2f,2f,fill(0xffb3c2d3.toInt()))
                for (i in -2..2) c.drawLine(-6f,i*4f,6f,i*4f,line(if(i<0) white else 0xff6a798a.toInt(),1.3f))
                c.drawRect(-2f,-11f,2f,11f,fill(0xff25303e.toInt()))
                c.drawRect(-.8f,-11f,.8f,11f,fill(0xffffa45a.toInt()))
            }
            "tape","film","photo","ruler","sumi","signal" -> {
                c.drawRoundRect(-6.5f,-11f,6.5f,11f,1.8f,1.8f,fill(bg))
                c.drawRoundRect(-5f,-10f,5f,10f,1.2f,1.2f,fill(if (key=="sumi") 0xffc3261c.toInt() else a))
                c.drawLine(0f,-7f,0f,7f,line(ThemeCustomization.contrastText(p.color),if (key=="film") 2.4f else 1.6f))
            }
            "inlay" -> {
                c.rotate(45f)
                c.drawRect(-7.3f,-7.3f,7.3f,7.3f,fill(bg))
                c.drawRect(-6.3f,-6.3f,6.3f,6.3f,fill(0xfff9d68e.toInt()))
                path.rewind();path.moveTo(-5.6f,-5.6f);path.lineTo(5.6f,-5.6f)
                path.lineTo(0f,0f);path.close();c.drawPath(path,fill(0xfffff6d5.toInt()))
                path.rewind();path.moveTo(5.6f,5.6f);path.lineTo(-5.6f,5.6f)
                path.lineTo(0f,0f);path.close();c.drawPath(path,fill(0xffae6d28.toInt()))
                c.drawRect(-6f,-6f,6f,6f,line(0xffffecc3.toInt(),.7f))
            }
            "emerald","cord","panes","spectrum_light","bau" -> {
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
            if (size>8f) c.drawOval(-size*.36f,-size,size*.36f,0f,line(if(count==5) 0xff951842.toInt() else 0xff673a10.toInt(),1.1f))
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
