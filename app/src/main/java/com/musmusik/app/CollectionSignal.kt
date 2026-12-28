package com.musmusik.app

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.*

/** Render existing analyzer data. No additional capture session, ticker or per-frame bitmaps. */
internal class CollectionSignal {
    private val path = Path()
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap=Paint.Cap.ROUND }
    private val arc = RectF()
    private val petal = Path().apply {
        moveTo(0f,-1f)
        cubicTo(.72f,-.5f,.47f,.46f,0f,1f)
        cubicTo(-.56f,.44f,-.28f,-.6f,0f,-1f)
    }
    private val peak = FloatArray(2)
    private val times = LongArray(2)
    fun filaments(c:Canvas,x:Float,y:Float,r:Float,limit:Float,bands:FloatArray,bass:Float,
                  time:Float,a:Int,b:Int) {
        ink.style=Paint.Style.STROKE
        ink.strokeWidth=max(1.1f,r*.008f)
        val room=(limit-r).coerceAtLeast(0f)
        for(strand in 0..10) {
            path.rewind()
            for(j in 0..96) {
                val angle=(2*PI*j/96).toFloat()
                val amp=bands[(j%96)*bands.size/96]
                val flutter=sin(angle*3+time*.89f+strand*.35f)
                val radius=r+room*(.09f+.035f*strand+.17f*flutter+.32f*amp+.13f*bass).coerceIn(.02f,.99f)
                val u=x+radius*cos(angle)
                val v=y+radius*sin(angle)
                if(j==0) path.moveTo(u,v) else path.lineTo(u,v)
            }
            ink.color=ThemeUi.blend(a,b,strand*.095f)
            ink.alpha=(88+76*bass+23*cos(time*2+strand)).toInt().coerceIn(0,255)
            c.drawPath(path,ink)
        }
    }

    fun clear() { peak.fill(0f); times.fill(0L) }

    fun needle(i: Int, value: Float, time: Long, steady: Boolean): Float {
        val target = value.coerceIn(0f,1f)
        val dt = (time-times[i]).coerceIn(0,100)
        val speed = if (target > peak[i]) 53f else 238f
        peak[i] = if (steady || times[i] == 0L) target
            else peak[i] + (target-peak[i]) * (1f-exp(-dt/speed))
        times[i] = time
        return peak[i]
    }

    private fun pen(color: Int, opacity: Int, width: Float = 0f) = ink.apply {
        this.color = color
        alpha = opacity.coerceIn(0,255)
        style = if (width==0f) Paint.Style.FILL else Paint.Style.STROKE
        strokeWidth = width
    }

    fun threads(c: Canvas, w: Float, h: Float, bands: FloatArray, samples: FloatArray,
                a: Int, b: Int, reflection: Boolean) {
        for (j in 0..4) {
            path.rewind()
            val color = ThemeUi.blend(a,b,j*.25f)
            for (i in 0..63) {
                val x = i*w/63
                val energy = sqrt(bands[(i+j*7)%64])
                val y = if (reflection) {
                    h*(.47f+(j-2)*(.05f+.13f*energy)+samples[i]*.12f)
                } else {
                    val y0=.16f+j*.17f
                    h*(y0+.115f*samples[i]+energy*.16f*sin(i*.36f+j*.94f))
                }
                if (i==0) path.moveTo(x,y) else path.lineTo(x,y)
                if (i%7==j && energy>.1f) c.drawCircle(x,y,h*.022f,pen(color,215))
            }
            c.drawPath(path,pen(color,if (j==2) 245 else 164,max(1.25f,h*.026f)))
        }
    }

    fun crown(c: Canvas, mode: String, x: Float, y: Float, inner: Float, outer: Float,
              bands: FloatArray, bass: Float, mid: Float, high: Float, t: Float, a: Int, b: Int) {
        val span=(outer-inner).coerceAtLeast(0f)
        if (span==0f) return
        c.save()
        c.translate(x,y)
        for (i in 0..31) {
            val region = when(i%3) { 0 -> bass; 1 -> mid; else -> high }
            val level = sqrt(.36f*region+.64f*max(bands[2*i],bands[2*i+1]))
            c.rotate(11.25f)
            if (level<.004f) continue
            val radius=inner+span*level*.92f
            val color=ThemeUi.blend(a,b,abs(sin(i*.23f+t*.42f)))
            val dx = inner*.093f
            when(mode) {
                "facets" -> {
                    path.rewind()
                    path.moveTo(-dx,-inner)
                    path.lineTo(dx*.52f,-radius)
                    path.lineTo(dx,-inner)
                    path.close()
                    c.drawPath(path,pen(color,170))
                    c.drawLine(-dx,-inner,dx*.52f,-radius,pen(0xffffffff.toInt(),204,1.8f))
                }
                "jets" -> {
                    val offset=dx*sin(i*1.6f+t*2)
                    path.rewind()
                    path.moveTo(0f,-inner)
                    path.quadTo(offset,-inner-(radius-inner)*.6f,offset,-radius)
                    c.drawPath(path,pen(color,185,dx*.27f))
                    c.drawCircle(offset,-radius,dx*(.19f+level*.4f),pen(color,240))
                }
                else -> {
                    arc.set(-radius,-radius,radius,radius)
                    c.drawArc(arc,-96f,9f+level*5f,false,pen(color,188,dx*.46f))
                    c.drawArc(arc,-95f,6f,false,pen(0xffffffff.toInt(),225,dx*.12f))
                }
            }
        }
        c.restore()
    }

    fun tide(c: Canvas, w: Float, h: Float, bands: FloatArray, wave: FloatArray, t: Float, color: Int) {
        for (row in 0..1) {
            path.rewind()
            var last = h*.5f
            val dx = w / bands.lastIndex
            for (i in bands.indices) {
                val crest = sin(i*.32f+t*(if(row==0) 1.7f else -.82f)+row)
                val u = (wave[i]+wave[(i+1).coerceAtMost(wave.lastIndex)]+wave[(i-1).coerceAtLeast(0)]) / 3f
                val y = h*(.42f+.16f*row+.17f*u+crest*(.044f+bands[i]*.17f))
                if (i==0) path.moveTo(0f,y)
                else path.quadTo((i-1)*dx,last,(i-.5f)*dx,(y+last)*.5f)
                if (row==0 && i%4==0 && bands[i]>.38f)
                    c.drawCircle(i*dx,y-h*.09f*bands[i],h*.024f,pen(0xffefffff.toInt(),160))
                last=y
            }
            path.lineTo(w,last)
            c.drawPath(path,pen(color,if (row==0) 228 else 135,max(1.45f,h*.032f)))
            path.lineTo(w,h*.84f)
            path.lineTo(0f,h*.84f)
            path.close()
            c.drawPath(path,pen(color,if(row==0) 29 else 20))
        }
    }

    fun wind(c: Canvas, w: Float, h: Float, bands: FloatArray, t: Float, color: Int, level: Float) {
        for (i in 0..8) {
            val energy = bands[i*7]
            val x = w*((i+.5f)/9f+.024f*sin(.83f*t+2.7f*i))
            val y = h*(.68f-.39f*energy+.09f*cos(1.42f*t+i*2.9f))
            val r = h*(.067f+.124f*energy)
            c.save()
            c.translate(x,y)
            c.rotate(41f+36f*sin(t+i*1.72f)+level*41f)
            c.scale(r,r)
            c.drawPath(petal,pen(if(i%3==0) 0xffffac28.toInt() else color,98+(energy*152).toInt()))
            c.restore()
        }
    }

    fun fan(c: Canvas, w: Float, h: Float, bands: FloatArray, color: Int) {
        for(i in 0..16) {
            val amp = (bands[3*i]+bands[3*i+1]+bands[3*i+2])/3
            val start = w*.5f
            val dx = i*w*.028f
            val top = h*(.84f-amp*.72f)*(1f-i*.009f)
            for(j in 0..1) {
                if(i==0 && j==1) continue
                val s = if(j==0) -1 else 1
                val x = start+dx*s
                val width = if(i%4==0) 2.4f else 1.35f
                c.drawLine(start+dx*.53f*s,h*.94f,x,top,pen(color,81+(amp*164).toInt(),width))
                if (i%2==0) c.drawCircle(x,top,1.1f+amp*1.75f,pen(0xffffebad.toInt(),215))
            }
        }
    }

    fun festival(c: Canvas, cx: Float, cy: Float, r: Float, maxR: Float, bands: FloatArray, t: Float, color: Int) {
        val gap = (maxR-r).coerceAtLeast(0f)
        for(i in 0..7) {
            val power = max(bands[i*8],bands[i*8+4])
            if (power < .07f) continue
            val angle = (i+.5f)*PI.toFloat()*.25f
            val radius = r+gap*.55f
            val burst = gap*(.16f+.33f*power)
            val x = cx+radius*cos(angle)
            val y = cy+radius*sin(angle)
            val shade = if(i%2==0) color else 0xffffdd9f.toInt()
            for(j in 0..10) {
                val ray = j*.5712f+i*.65f+.2f*sin(t*1.4f)
                val dx = burst*cos(ray)
                val dy = burst*sin(ray)
                c.drawLine(x+dx*.27f,y+dy*.27f,x+dx,y+dy,pen(shade, (237*power).toInt(),max(1.2f,gap*.026f)))
                if(j%2==0) c.drawCircle(x+dx,y+dy,1f+power,pen(0xffffedaa.toInt(),(242*power).toInt()))
            }
        }
    }

    fun velvet(c: Canvas, cx: Float, cy: Float, r: Float, maxR: Float, low: Float, high: Float, color: Int) {
        val gap = (maxR-r).coerceAtLeast(0f)
        for (i in 0..2) {
            val reach = r+gap*(.18f+.27f*i+.14f*low)
            val weight = max(1.2f,r*.012f)
            c.drawCircle(cx,cy,reach,pen(color,26+((1-i*.22f)*82f*low).toInt(),weight))
            arc.set(cx-reach,cy-reach,cx+reach,cy+reach)
            for(j in 0..3) c.drawArc(arc,16f+j*90f,12f+36f*high,false,pen(color,105-i*23,weight*1.36f))
        }
    }

    fun mineral(c: Canvas, cx: Float, cy: Float, r: Float, maxR: Float, bands: FloatArray, color: Int, detail: Int) {
        val gap = (maxR-r).coerceAtLeast(0f)
        for (i in 0..2) {
            path.rewind()
            for(j in 0..63) {
                val a = j*.09817477f
                val energy = bands[j]
                val reach = r+gap*(.10f+i*.24f+energy*.24f+.064f*sin(7f*a))
                val x = cx+reach*cos(a)
                val y = cy+reach*sin(a)
                if(j==0) path.moveTo(x,y) else path.lineTo(x,y)
                if(i==2 && j%5==1 && energy>.38f)
                    c.drawLine(x,y,cx+(reach+.15f*gap)*cos(a+.05f),cy+(reach+.15f*gap)*sin(a+.05f),pen(detail,168,1.6f))
            }
            path.close()
            c.drawPath(path,pen(if(i==1) detail else color,if(i==1) 146 else 91,max(1.2f,gap*.025f)))
        }
    }

    fun silver(c: Canvas, w: Float, h: Float, wave: FloatArray, level: Float, t: Float, color: Int) {
        for (k in -2..2) {
            path.rewind()
            for(i in 0..63) {
                val x=i/63f
                val pulse=(wave[i]+wave[(i+2).coerceAtMost(63)]+wave[(i-2).coerceAtLeast(0)])/3
                val y=h*(.50f + k*.054f + sin(x*PI.toFloat()) *
                    (.16f*pulse + (.045f+level*.135f)*sin(9f*x+.31f*k+t*.61f)))
                if(i==0) path.moveTo(0f,y) else path.lineTo(x*w,y)
            }
            c.drawPath(path,pen(color,172-51*abs(k),max(1.05f,h*.016f)))
        }
    }

    fun sand(c: Canvas, x: Float, y: Float, inner: Float, outer: Float,
             bass: Float, mid: Float, t: Float, color: Int) {
        val width=(outer-inner).coerceAtLeast(0f)
        for(i in 0..3) {
            val r=inner+width*(.12f+.21f*i+.097f*bass)
            val dx=width*.048f*sin(t*.4f+i)
            arc.set(x-r+dx,y-r,x+r+dx,y+r)
            c.drawArc(arc,22f*i-87f,112f+mid*74,false,pen(color,98-i*12,max(1.25f,r*.008f)))
            arc.offset(0f,1.3f)
            c.drawArc(arc,22f*i-87f,112f+mid*74,false,pen(0xfffff8dd.toInt(),110-i*12,1.24f))
        }
    }

    fun mist(c: Canvas, w: Float, h: Float, bands: FloatArray, t: Float, color: Int, light: Int) {
        for(j in 0..4) {
            val phase=j*1.72f+t*.75f
            val v=bands[j*11]
            path.rewind()
            path.moveTo(-.07f*w,h*(.42f+.18f*cos(phase)))
            path.cubicTo(.26f*w,h*(.85f+.31f*v),.64f*w,
                h*(.19f+.27f*sin(phase)-.34f*v),1.09f*w,h*(.57f+.13f*cos(phase)))
            c.drawPath(path,pen(light,16+(v*26).toInt(),h*(.09f+.26f*v)))
            c.drawPath(path,pen(color,56+(v*48).toInt(),max(1f,h*.016f)))
        }
        for(i in 0..15) {
            val v=bands[4*i]
            val x=w*((i+.5f)/16+.016f*sin(t+i*1.2f))
            val y=h*(.67f-.49f*v+.17f*cos(t+i))
            c.drawCircle(x,y,.8f+v*h*.035f,pen(light,76+(v*141).toInt()))
        }
    }

    fun depth(c: Canvas,x: Float,y: Float, inner: Float, outer: Float,
              bands: FloatArray, bass: Float, t: Float, color: Int) {
        val gap=(outer-inner).coerceAtLeast(0f)
        for(i in 0..63) {
            val phase=(i-16)*.09817477f
            val amp=(bands[i]*.80f+bass*.20f)
            val bend=.04f*sin(3*phase+t*.67f)
            val r=inner+gap*.065f
            val reach=inner+gap*(.14f+amp*.76f)
            val dx=cos(phase+bend)
            val dy=sin(phase+bend)
            c.drawLine(x+r*dx,y+r*dy,x+reach*dx,y+reach*dy,
                pen(color,63+(183*amp).toInt(),max(1.6f,gap*.034f)))
            if(i%5==1 && amp>.28f)
                c.drawCircle(x+reach*dx,y+reach*dy,1.3f+amp*gap*.035f,pen(0xffd5ffff.toInt(),188,1.35f))
        }
        // Caustic glints run along the rim, independently from the radial spectrum.
        val q=inner+.04f*gap
        arc.set(x-q,y-q,x+q,y+q)
        for(i in 0..4) c.drawArc(arc,72f*i+11f*sin(t*.49f+i),27f+24f*bass,
            false,pen(0xffc7fffc.toInt(),125,1.8f))
    }

    fun blossom(c: Canvas,w: Float,h: Float,bands: FloatArray,t: Float,color: Int) {
        for(i in 0..12) {
            val v=bands[i*5]
            if (v < .002f) continue
            val fall=.88f-.72f*sqrt(v)
            c.save()
            c.translate(w*((i+.5f)/13f+.021f*cos(i+t)),h*(.1f+.79f*fall))
            c.rotate(i*131f+46f*t+28f*v)
            val r=h*(.062f+.069f*v)
            c.scale(r*(.4f+.55f*abs(cos(t+i))),r)
            c.drawPath(petal,pen(if(i%2==0) color else 0xffb23262.toInt(),
                (75+v*180).toInt()))
            c.restore()
        }
    }

    fun dunes(c: Canvas,w: Float,h: Float,bands: FloatArray,t: Float,color: Int,light: Int) {
        for(i in 0..2) {
            path.rewind()
            var last=0f
            for(j in 0..63) {
                val x=j/63f
                val v=(bands[j]+bands[(j+1).coerceAtMost(63)]+bands[(j+2).coerceAtMost(63)])/3
                val y=h*(.42f+i*.155f-.176f*v+.14f*sin(x*11+t*.46f+i))
                if (j==0) path.moveTo(0f,y) else path.quadTo(w*(j-1)/63,last,w*(j-.5f)/63,(y+last)*.5f)
                last=y
            }
            path.lineTo(w,last)
            c.drawPath(path,pen(if(i==1) light else color,173-i*28,max(1f,h*.021f)))
            path.lineTo(w,h)
            path.lineTo(0f,h)
            c.drawPath(path,pen(color,17))
        }
    }

    fun sprouts(c: Canvas,w: Float,h: Float,bands: FloatArray,t: Float,color: Int,light: Int) {
        for (i in 0..8) {
            val amp=bands[i*7]
            val x=w*(i+.48f)/9f
            val y=h*(.77f-.58f*amp)
            val bend=sin(t*.72f+1.55f*i)*w*.024f
            path.rewind()
            path.moveTo(x,h*.94f)
            path.quadTo(x-bend*.42f,h*.64f,x+bend,y)
            c.drawPath(path,pen(light,171,max(1f,h*.019f)))
            val size=min(w*.031f,h*(.069f+.094f*amp))
            for(side in -1..1 step 2) {
                c.save()
                c.translate(x+bend,y)
                c.rotate(side*(23f+42f*amp))
                c.translate(0f,-size*.83f)
                c.scale(size,size)
                c.drawPath(petal,pen(if(side<0) color else light,203))
                c.restore()
            }
        }
    }
}
