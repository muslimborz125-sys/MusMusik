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
            c.drawCircle(cx,cy,reach,pen(color,44+((1-i*.22f)*75f*low).toInt(),weight))
            arc.set(cx-reach,cy-reach,cx+reach,cy+reach)
            for(j in 0..3) c.drawArc(arc,16f+j*90f,12f+36f*high,false,pen(color,127-i*24,weight*1.48f))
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
            c.drawPath(path,pen(if(i==1) detail else color,145-i*20,max(1.2f,gap*.025f)))
        }
    }
}
