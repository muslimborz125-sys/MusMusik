package com.musmusik.app

import android.graphics.*
import com.musmusik.app.ThemeUi.blend
import com.musmusik.app.ThemeUi.withAlpha
import kotlin.math.*

internal object Cathedral {
    fun arch(x: Float, y: Float, r: Float, floor: Float) = Path().apply {
        moveTo(x-r,floor)
        lineTo(x-r,y+1.54f*r)
        cubicTo(x-r,y+r*.82f,x-.43f*r,y+r*.24f,x,y)
        cubicTo(x+.43f*r,y+r*.24f,x+r,y+r*.82f,x+r,y+1.54f*r)
        lineTo(x+r,floor)
        close()
    }

    fun background(c: Canvas,t: AppTheme,w: Float,h: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        c.drawColor(t.background)
        p.shader = RadialGradient(w/2,h*.33f,w*.69f,blend(t.accentSecondary,t.surface,.4f),t.background,Shader.TileMode.CLAMP)
        c.drawRect(0f,0f,w,h,p)
        p.shader = null
        // Cold stained light between the pillars, warm tracery in the rose above the sleeve.
        for(side in listOf(-1,1)) for(j in 0..2) {
            val x=w*(.5f+side*(.29f+j*.094f))
            val y=h*(.24f-j*.065f)
            val window=arch(x,y,w*.036f,h*.55f)
            p.shader=LinearGradient(x,y,x,h*.53f,withAlpha(0xff9a83ff.toInt(),183),
                withAlpha(0xff501489.toInt(),38),Shader.TileMode.CLAMP)
            c.drawPath(window,p)
            p.shader=null
            p.color=withAlpha(t.accent,112)
            p.strokeWidth=w*.003f
            c.drawLine(x,y+w*.034f,x,h*.55f,p)
            c.drawLine(x-w*.035f,y+w*.095f,x+w*.035f,y+w*.095f,p)
        }
        c.save()
        c.translate(w*.50f,h*.136f)
        for(i in 0..11) {
            p.color=withAlpha(if(i%2==0) 0xffc692fc.toInt() else 0xff7896ff.toInt(),184)
            c.drawOval(-w*.012f,-w*.069f,w*.012f,-w*.016f,p)
            c.rotate(30f)
        }
        p.style=Paint.Style.STROKE
        p.color=withAlpha(t.accent,162)
        p.strokeWidth=w*.004f
        c.drawCircle(0f,0f,w*.076f,p)
        c.restore()
        for (i in 0..6) {
            val r = w*(.22f+i*.056f)
            val crown = h*(.18f-.037f*i)
            val rib = arch(w/2,crown,r,h*.78f)
            p.strokeWidth = w*.041f
            p.color = withAlpha(t.background,204)
            c.drawPath(rib,p)
            p.strokeWidth = w*.017f
            p.color = withAlpha(t.accentSecondary,76)
            c.drawPath(rib,p)
            p.strokeWidth = w*.0024f
            p.color = withAlpha(t.accent,116)
            c.drawPath(rib,p)
            for (sign in listOf(-1,1)) {
                val x = w/2+r*sign
                val y = crown+1.54f*r
                for (j in 0..3) {
                    val span=w*(.022f-.002f*j)
                    c.drawLine(x-span,y+j*w*.008f,x+span,y+j*w*.008f,p)
                }
            }
        }
        p.style=Paint.Style.FILL
        p.shader=LinearGradient(0f,.4f*h,0f,.76f*h,withAlpha(t.background,0),t.background,Shader.TileMode.CLAMP)
        c.drawRect(0f,0f,w,h,p)
        p.shader=null
        val random=java.util.Random(27)
        repeat(100) {
            p.color=withAlpha(t.accent,random.nextInt(117))
            c.drawCircle(random.nextFloat()*w,random.nextFloat()*h*.56f,w*.002f,p)
        }
    }
}

/** Draw the jacket in a normalised 200 × 200 workspace. */
internal class ArtFrames {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val path = Path()
    private fun fill(color: Int): Paint {
        p.color=color
        p.style=Paint.Style.FILL
        p.pathEffect=null
        return p
    }
    private fun stroke(color: Int,width: Float): Paint {
        fill(color)
        p.style=Paint.Style.STROKE
        p.strokeWidth=width
        return p
    }

    fun draw(c: Canvas, t: AppTheme, style: String, size: Float, f: Float, angle: Float,
             image: (Canvas,RectF) -> Unit): Boolean {
        when(style) {
            "tape_deck","print","lancet","enso","stitched" -> Unit
            else -> return false
        }
        c.save()
        c.scale(size/200f,size/200f)
        when(style) {
            "tape_deck" -> {
                c.drawRoundRect(2f,23f,198f,177f,9f,9f,fill(0xff17191c.toInt()))
                c.drawRoundRect(4f,25f,196f,175f,7f,7f,stroke(0xff9c9b8c.toInt(),1.5f))
                c.drawRoundRect(12f,34f,188f,145f,3f,3f,fill(0xffeee0c0.toInt()))
                rect.set(19f,39f,75f,95f)
                image(c,rect)
                c.drawRect(82f,42f,109f,69f,fill(t.surface))
                p.textSize=21f
                p.typeface=Typeface.DEFAULT_BOLD
                c.drawText("A",88f,63f,fill(t.textPrimary))
                for(i in 0..3) c.drawRect(114f,43f+i*7f,181f,48f+i*7f,fill(blend(t.accent,t.background,i*.24f)))
                for(i in 0..2) c.drawLine(82f,76f+7*i,181f,76f+7*i,stroke(0xff755538.toInt(),.9f))
                c.drawRoundRect(27f,99f,173f,140f,18f,18f,fill(0xff20201f.toInt()))
                val supply = sqrt(92f + 276f * (1f - f))
                val takeUp = sqrt(92f + 276f * f)
                // Common outer tangent follows the changing pack radii.
                val nx = (supply - takeUp) / 82f
                val ny = sqrt(1f - nx*nx)
                c.drawLine(59f + supply*nx,119f + supply*ny,141f + takeUp*nx,119f + takeUp*ny,
                    stroke(0xffac7c54.toInt(),1.7f))
                for (i in 0..1) {
                    val x=if (i==0) 59f else 141f
                    val radius=if(i==0) supply else takeUp
                    c.drawCircle(x,119f,19f,fill(0xff9d6943.toInt()))
                    c.drawCircle(x,119f,radius,fill(0xff161418.toInt()))
                    c.drawCircle(x,119f,9f,fill(0xffeee3c5.toInt()))
                    c.drawCircle(x,119f,5.9f,fill(0xff27232a.toInt()))
                    c.save()
                    c.rotate(if (i == 0) angle else angle * 4f / 3f, x, 119f)
                    repeat(6) {
                        c.rotate(60f,x,119f)
                        c.drawRect(x-1f,111f,x+1f,115.5f,fill(0xffeee3c5.toInt()))
                    }
                    c.restore()
                }
                for(i in 0..3) {
                    val x=if(i%2==0) 11f else 189f
                    val y=if(i<2) 32f else 166f
                    c.drawCircle(x,y,3.8f,fill(Color.GRAY))
                    c.drawLine(x-2f,y,x+2f,y,stroke(Color.BLACK,1f))
                }
                c.drawRoundRect(37f,151f,163f,172f,4f,4f,fill(0xff333333.toInt()))
                for(i in 0..3) c.drawCircle(54f+i*31f,162f,4f,fill(Color.BLACK))
            }
            "print" -> {
                if (t.controlFinish=="album") {
                    c.scale(.965f,.965f,100f,100f)
                    c.rotate(-4f,100f,100f)
                }
                c.drawRect(12f,14f,194f,197f,fill(0x65000000))
                c.drawRect(9f,9f,191f,192f,fill(0xfff9f1df.toInt()))
                rect.set(16f,16f,184f,174f)
                image(c,rect)
                c.drawLine(22f,182f,72f,182f,stroke(0xffa69079.toInt(),.8f))
                repeat(6) { i -> c.drawCircle(155f+i*5,182f,.9f,fill(0xff927961.toInt())) }
            }
            "stitched" -> {
                c.drawRoundRect(4f,4f,196f,196f,14f,14f,fill(t.surface))
                rect.set(13f,13f,187f,187f)
                image(c,rect)
                stroke(t.accent,2f).pathEffect=DashPathEffect(floatArrayOf(5f,3f),0f)
                c.drawRoundRect(9f,9f,191f,191f,9f,9f,p)
            }
            "lancet" -> {
                val arch=Cathedral.arch(100f,13f,74f,184f)
                c.save()
                c.clipPath(arch)
                rect.set(26f,13f,174f,184f)
                image(c,rect)
                c.restore()
                for(i in 0..3) {
                    val rib=Cathedral.arch(100f,13f-3f*i,74f+3*i,184f+i*3)
                    c.drawPath(rib,stroke(if(i%2==0) t.accent else t.surface,if(i==0) 3.2f else 1.6f))
                }
                for(x in listOf(22f,178f)) repeat(3) { j ->
                    c.drawLine(x-7,120f+j*4,x+7,120f+j*4,stroke(t.accent,1.3f))
                }
            }
            "enso" -> {
                c.save()
                path.rewind()
                path.addCircle(100f,100f,82f,Path.Direction.CW)
                c.clipPath(path)
                rect.set(18f,18f,182f,182f)
                image(c,rect)
                c.restore()
                for(i in 0..8) {
                    val pad=6f+1.42f*i
                    c.drawArc(pad,pad,200-pad,200-pad,26f+i*2,309f+28f*sin(i.toFloat()),false,
                        stroke(withAlpha(t.textPrimary,165+i*10),1f+i*.26f))
                }
                c.drawRect(157f,146f,179f,172f,fill(0xffb72815.toInt()))
                c.drawRect(161f,150f,175f,168f,stroke(Color.WHITE,1.4f))
            }
        }
        c.restore()
        return true
    }

    fun arm(c: Canvas, cx: Float, cy: Float, r: Float, f: Float, accent: Int) {
        val x=cx+.86f*r
        val y=cy-.79f*r
        c.save()
        c.rotate(17f*f-3f,x,y)
        for(i in 0..1) {
            val weight=if (i==0) .049f else .024f
            val color=if (i==0) Color.BLACK else accent
            c.drawLine(x,y,x-.05f*r,y+.82f*r,stroke(color,r*weight))
            c.drawLine(x-.05f*r,y+.82f*r,x-.17f*r,y+.96f*r,p)
            c.drawCircle(x,y,r*(.053f+weight),fill(color))
        }
        c.drawRect(x-.205f*r,y+.90f*r,x-.108f*r,y+1.03f*r,fill(accent))
        c.restore()
    }
}
