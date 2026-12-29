package com.musmusik.app

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.*

/** Distinct preset-specific signal renderers. Only the signal supplied by
 * VisualizerView controls shape, opacity and lit elements. No time-based
 * generated music activity; reduced motion is handled by the shared ticker. */
internal class IndividualSignal {
    private val p=Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap=Paint.Cap.ROUND }
    private val path=Path()
    private fun pen(color:Int,opacity:Int=255,width:Float=0f)=p.apply {
        shader=null
        this.color=color or Color.BLACK
        alpha=opacity.coerceIn(0,255)
        strokeWidth=width
        style=if(width>0f) Paint.Style.STROKE else Paint.Style.FILL
    }
    private fun amp(bands:FloatArray,i:Int,n:Int):Float {
        val start=i*bands.size/n
        val end=((i+1)*bands.size/n).coerceIn(start+1,bands.size)
        var v=0f
        for(j in start until end) v+=bands[j]
        return (v/(end-start)).coerceIn(0f,1f)
    }

    fun draw(c:Canvas,mode:String,w:Float,h:Float,band:FloatArray,wave:FloatArray,accent:Int,second:Int):Boolean {
        val n=when(mode) {
            "champagne_bubbles" -> 24
            "impasto" -> 32
            "watercolour" -> 28
            "drafting" -> 32
            "book_pages" -> 20
            "rain_glass" -> 32
            "tape_levels" -> 16
            "ridge" -> 32
            "fan_rays" -> 32
            else -> return false
        }
        val dx=w/n
        val a=accent
        val b=second
        c.save()
        when(mode) {
            "champagne_bubbles" -> {
                // Inlaid stem and bubbles: sizes & varying heights respond to actual FFT.
                val base=h*.86f
                c.drawLine(dx*.5f,base,w-dx*.5f,base,pen(a,90,max(1f,h*.014f)))
                for(i in 0 until n) {
                    val v=amp(band,i,n); if(v<.009f) continue
                    val x=dx*(i+.5f)
                    val y=h*(.82f-.70f*sqrt(v))
                    val r=min(dx*.35f,h*.10f)*(.34f+.66f*v)
                    c.drawLine(x,base,x,y,pen(a,(40+100*v).toInt(),max(1f,dx*.10f)))
                    c.drawCircle(x,y,r,pen(a,(110+145*v).toInt(),max(1f,r*.25f)))
                    c.drawCircle(x-r*.32f,y-r*.32f,max(.8f,r*.23f),pen(Color.WHITE,(140+115*v).toInt()))
                }
            }
            "impasto" -> {
                // A thick, textured brushstroke where the recorded waveform bends and
                // the spectrum controls paint thickness. Warm ochre and charcoal edges.
                for(i in 0 until n-1) {
                    val v=amp(band,i,n);val next=amp(band,i+1,n)
                    val x=dx*i;val y=h*(.5f+.31f*wave[i*wave.size/n])
                    val y2=h*(.5f+.31f*wave[(i+1)*wave.size/n])
                    val weight=max(1.3f,h*(.05f+.12f*max(v,next)))
                    c.drawLine(x,y,x+dx*1.04f,y2,pen(ThemeUi.blend(a,b,.53f),(120+135*v).toInt(),weight))
                    c.drawLine(x,y-weight*.24f,x+dx,y2-weight*.24f,pen(a,(125+130*v).toInt(),weight*.43f))
                    if(v>.18f) c.drawLine(x+dx*.17f,y+weight*.21f,x+dx*.9f,y2+weight*.21f,
                        pen(0xffffd09a.toInt(),(140*v).toInt(),max(1f,weight*.14f)))
                }
            }
            "watercolour" -> {
                // Overlapping coloured washes, rather than the same thick ink trace.
                for(i in 0 until n) {
                    val v=amp(band,i,n);if(v<.012f) continue
                    val x=dx*(i+.5f)
                    val y=h*(.78f-.51f*sqrt(v))
                    val r=(.36f+v*.80f)*dx
                    val color=if(i%3==0) b else a
                    c.drawOval(x-r,y-r*.7f,x+r,y+r*.7f,pen(color,(48+84*v).toInt()))
                    c.drawOval(x-r*.68f,y-r*.39f,x+r*.55f,y+r*.48f,pen(color,(65+100*v).toInt()))
                    c.drawOval(x-r*.92f,y-r*.65f,x+r*.86f,y+r*.65f,pen(color,(65+72*v).toInt(),max(1f,r*.07f)))
                }
            }
            "drafting" -> {
                // Calibrated grid + frequency envelope. Do not mix it with Synthwave's terrain.
                val bottom=h*.90f
                for(i in 0..4) {
                    val y=h*(.14f+.19f*i)
                    c.drawLine(0f,y,w,y,pen(a,65,max(1f,h*.009f)))
                }
                for(i in 0..8) c.drawLine(w*i/8f,h*.14f,w*i/8f,bottom,pen(a,52,max(1f,h*.009f)))
                path.rewind()
                for(i in 0 until n) {
                    val v=amp(band,i,n);val x=dx*(i+.5f);val y=bottom-h*.68f*v
                    if(i==0) path.moveTo(x,y) else path.lineTo(x,y)
                    c.drawLine(x,bottom,x,y,pen(a,(60+90*v).toInt(),max(1f,h*.017f)))
                    if(i%4==0) c.drawRect(x-2f,y-2f,x+2f,y+2f,pen(b,206))
                }
                c.drawPath(path,pen(a,245,max(1.2f,h*.031f)))
            }
            "book_pages" -> {
                // Fanned book leaves as individually outlined pages. A higher band lifts each leaf.
                for(i in 0 until n) {
                    val v=amp(band,i,n);if(v<.013f)continue
                    val x=dx*(i+.5f);val y=h*(.88f-.68f*sqrt(v))
                    val shade=ThemeUi.blend(a,b,i.toFloat()/n)
                    path.rewind()
                    path.moveTo(x-dx*.46f,h*.91f)
                    path.quadTo(x-dx*.28f,y+h*.06f,x+dx*.04f,y)
                    path.quadTo(x+dx*.28f,y+h*.02f,x+dx*.5f,h*.91f)
                    path.close()
                    c.drawPath(path,pen(shade,(46+106*v).toInt()))
                    c.drawPath(path,pen(shade,(110+145*v).toInt(),max(1f,h*.019f)))
                }
            }
            "rain_glass" -> {
                // Window drops of different heights. Shape is driven by actual
                // frequency bands and individual recorded samples, no faux music signal.
                for(i in 0 until n) {
                    val v=amp(band,i,n);if(v<.008f)continue
                    val x=dx*(i+.5f)+dx*.25f*wave[i*wave.size/n]
                    val y=h*(.84f-.70f*v)
                    val r=max(1.1f,dx*(.11f+.18f*sqrt(v)))
                    c.drawLine(x,h*.90f,x,y,pen(if(i%4==0)a else b,(65+140*v).toInt(),max(1f,r*.58f)))
                    c.drawOval(x-r,y-r*1.45f,x+r,y+r*.83f,pen(a,(150+105*v).toInt()))
                    c.drawCircle(x-r*.24f,y-r*.48f,max(.65f,r*.24f),pen(Color.WHITE,(180+75*v).toInt()))
                }
            }
            "tape_levels" -> {
                // A cassette deck's LED strips are two frequency groups rather
                // than fabricated left/right levels. Leave their unlit segments in pause.
                val gap=w*.035f;val labelWidth=w*.14f
                val left=labelWidth;val right=w-gap*.4f
                val cell=(right-left)/n
                for(row in 0..1) {
                    val start=if(row==0) 0 else band.size/3
                    val end=if(row==0) band.size/3 else band.size
                    var peak=0f
                    for(i in start until end) peak=max(peak,band[i])
                    val cy=h*(.30f+row*.40f)
                    p.typeface=android.graphics.Typeface.MONOSPACE
                    p.textSize=min(h*.19f,w*.032f)
                    p.textAlign=Paint.Align.LEFT
                    c.drawText(if(row==0)"LOW" else "MID+",gap*.6f,cy+p.textSize*.33f,pen(a,207))
                    for(i in 0 until n) {
                        val x=left+i*cell
                        val lit=(peak*n-i).coerceIn(0f,1f)
                        val color=when { i>=13 -> 0xffff7550.toInt();i>=10 -> 0xffffd15a.toInt();else -> a }
                        c.drawRoundRect(x+cell*.09f,cy-h*.115f,x+cell*.82f,cy+h*.115f,
                            1f,1f,pen(color,(38+202*lit).toInt()))
                        if(lit>0f)c.drawLine(x+cell*.18f,cy-h*.081f,x+cell*.73f,cy-h*.081f,
                            pen(Color.WHITE,(135*lit).toInt(),1f))
                    }
                }
            }
            "ridge" -> {
                // Actual mountainous frequency skyline + faint reflected line.
                path.rewind()
                path.moveTo(0f,h*.90f)
                for(i in 0 until n) {
                    val v=amp(band,i,n)
                    path.lineTo(dx*(i+.5f),h*(.89f-v*.75f))
                }
                path.lineTo(w,h*.90f)
                path.close()
                c.drawPath(path,pen(a,69));c.drawPath(path,pen(a,212,max(1.2f,h*.026f)))
                path.rewind()
                for(i in 0 until n) {
                    val v=amp(band,i,n);val x=dx*(i+.5f);val y=h*(.94f-.17f*v)
                    if(i==0)path.moveTo(x,y)else path.lineTo(x,y)
                }
                c.drawPath(path,pen(b,157,max(1f,h*.018f)))
            }
            "fan_rays" -> {
                // Art Deco sunburst: fine paired gilded rays including ALL 64 bands
                // across the fan, with stepped points rather than a common spectrum.
                val mid=w*.5f
                for(i in 0 until n) {
                    val v=amp(band,i,n); if(v<.005f)continue
                    val signed=(i+.5f-n*.5f)/(n*.5f)
                    val x=mid+signed*w*.46f
                    val baseX=mid+signed*w*.18f
                    val cap=h*(.20f+.39f*abs(signed))
                    val y=h*.89f-(h*.89f-cap)*sqrt(v)
                    val color=ThemeUi.blend(a,0xfffff2bc.toInt(),.42f)
                    c.drawLine(baseX,h*.94f,x,y,pen(color,(95+160*v).toInt(),max(1.2f,h*.022f)))
                    if(i%3==0) {
                        val r=max(1.3f,h*(.017f+.023f*v))
                        c.drawCircle(x,y,r,pen(0xffffedb4.toInt(),(155+100*v).toInt()))
                    }
                }
            }
        }
        c.restore()
        return true
    }

    fun dream(c:Canvas,cx:Float,cy:Float,r:Float,limit:Float,bands:FloatArray,a:Int,b:Int) {
        val gap=(limit-r).coerceAtLeast(0f)
        if(gap<1f)return
        // Layered pearl crescent clouds. Arc length and outward displacement
        // follow bands. The region inside the album is untouched.
        for(i in 0 until 16) {
            val v=amp(bands,i,16)
            if(v<.018f)continue
            val radius=r+gap*(.15f+.66f*sqrt(v))
            val angle=i*22.5f
            val color=if(i%2==0)a else b
            val width=max(1.2f,gap*(.055f+.14f*v))
            c.drawArc(cx-radius,cy-radius,cx+radius,cy+radius,angle,9f+v*15f,false,
                pen(color,(105+140*v).toInt(),width))
            c.drawArc(cx-radius,cy-radius,cx+radius,cy+radius,angle+3f,3f+v*7f,false,
                pen(Color.WHITE,(100+155*v).toInt(),width*.39f))
        }
    }
}
