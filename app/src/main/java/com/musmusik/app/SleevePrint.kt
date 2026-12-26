package com.musmusik.app

import android.graphics.*
import kotlin.math.*

/** A small edition of local sleeve prints. Draw in the same square coordinate space for a
 * record label, a grid cell or the player. Geometry and inks depend only on the song and finish. */
internal class SleevePrint(t: AppTheme, title: String) {
    private val finish = t.controlFinish
    private val seed = (title.hashCode() xor (title.hashCode() ushr 16)) and Int.MAX_VALUE
    private val edition = (seed / 103) % 4
    private val a = ((seed % 89) / 89f)
    private val b = (((seed / 89) % 67) / 67f)
    private val x = 25f+a*50f
    private val y = 22f+b*21f
    private val path = Path()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val foil = when(edition) {
        0 -> 0xffc257
        1 -> 0xf0c7a6
        2 -> 0xffe78a
        else -> 0xc98d52
    }
    private val tint = when(edition) {
        0 -> 0x185397
        1 -> 0x621645
        2 -> 0xff9f40
        else -> 0x21574a
    } or Color.BLACK
    private val sky = when (finish) {
        "lamplight" -> intArrayOf(0x101944,0x394b8c,0xed8a66,0xffcf91)
        "seafoam" -> intArrayOf(0x1b679e,0x80e0f6,0xfff0cc,0xa9d6c3)
        "petals" -> intArrayOf(0x2d819b,0x91cdd0,0xffe6a3,0xe99624)
        "washi" -> intArrayOf(0x080e28,0x352152,0x882c58,0xff8a4c)
        "deco" -> intArrayOf(0x06080a,0x42321e,0x0b0a09)
        "lathe" -> intArrayOf(0x2b313c,0x111823,0x70849a)
        "velvet" -> intArrayOf(0x260612,0x841d3c,0x410a22)
        "malachite" -> intArrayOf(0x001d18,0x0d6044,0x042f22)
        else -> intArrayOf(0xfaf3e3,0xfff9f0,0xdec197)
    }.let { palette ->
        LinearGradient(0f,0f,(a-.5f)*36f,if(palette.size==4) 64f else 100f,
            IntArray(palette.size) {
                val base = ThemeUi.blend(palette[it] or Color.BLACK,t.accentSecondary,b*.14f)
                ThemeUi.blend(base,tint,if(palette.size==4) .32f else .12f)
            },
            null,Shader.TileMode.CLAMP)
    }
    private var opacity = 255
    private fun ink(color: Int, line: Float = 0f, alpha: Int = 255) = p.apply {
        shader = null
        this.color = color or Color.BLACK
        this.alpha = alpha * opacity / 255
        style = if(line>0) Paint.Style.STROKE else Paint.Style.FILL
        strokeWidth = line
    }

    fun draw(c: Canvas, width: Float, height: Float, alpha: Int) {
        c.save()
        val side = max(width,height)
        c.translate((width-side)/2,(height-side)/2)
        c.scale(side/100f,side/100f)
        opacity = alpha
        c.drawRect(0f,0f,100f,100f,ink(0xffffff).apply { shader=sky })
        when (finish) {
            "lamplight" -> {
                c.drawCircle(x,y,9f+6*a,ink(0xffdfad))
                if (edition==0 || edition==1) c.drawCircle(x+5,y-3,8f+6*a,ink(0x302658))
                for (i in 0..15) {
                    val left = i*6.6f
                    val top = 38f+23f*abs(sin(i*12.01f+x))
                    c.drawRect(left,top,left+6.9f,100f,ink(if(i%2==0) 0x141c3e else 0x202c55))
                    for(j in 1..8) if((i*3+j+seed)%5<2)
                        c.drawRect(left+1,top+j*4,left+3,top+j*4+1.6f,ink(0xffbd81))
                }
                c.drawRect(0f,76f,100f,100f,ink(0x080d20))
                c.drawLine(0f,85f,100f,85f,ink(0xef986a,1f))
                c.drawLine(0f,71f,100f,59f,ink(0x0c1423,1.8f))
            }
            "seafoam" -> {
                c.drawCircle(x,y,11f,ink(0xfff6d2))
                c.drawRect(0f,51f,100f,100f,ink(0x15769a))
                for(i in 0..13) {
                    val w = 3f+i*.96f
                    val cx=x+sin(i*2.7f+y)*w*.65f
                    c.drawLine(cx-w,52f+i*3,cx+w,52f+i*3,ink(0xfff4b0,1.5f,202))
                }
                hills(c,0x0c455f,0x072444,79f)
                for(i in 0..2) {
                    val cx = 83f-x*.57f+i*7
                    val cy = 27f+8f*sin(i*2f)
                    c.drawLine(cx-3,cy-2,cx,cy,ink(0x104862,1.1f))
                    c.drawLine(cx,cy,cx+3,cy-2,ink(0x104862,1.1f))
                }
            }
            "petals" -> {
                c.drawCircle(x,y,17f,ink(0xffeda4))
                hills(c,0x507359,0x254933,50f)
                for(i in 0..17) {
                    val size = 1.8f+(i%6)*.8f
                    val px = (i*37f+x)%100
                    val py = 60f+(i%6)*6+5f*cos(i*3.1f+y)
                    c.drawLine(px,py,px-4f,100f,ink(0x143e33,1.4f))
                    c.drawCircle(px,py,size,ink(if(i%2==0) 0xffc526 else 0xffac20))
                    c.drawCircle(px,py,size*.51f,ink(0x592c11))
                }
            }
            "washi" -> {
                for (j in 0..2) {
                    val cx = when(j) { 0-> x; 1-> 86f; else -> 11f }
                    val cy = if(j==0) y else 54f+j*7f
                    val r = if(j==0) 29f else 19f
                    c.save()
                    c.translate(cx,cy)
                    for (i in 0..25) {
                        c.rotate(360f/26)
                        val reach = r*if(i%2==0) 1f else .78f
                        c.drawLine(0f,-reach,0f,-r*.43f,ink(if(j==0) 0xffb367 else 0xff8573,1.4f))
                        c.drawCircle(0f,-reach-3f,1.1f,ink(0xffedb5))
                    }
                    c.restore()
                }
                hills(c,0x39132b,0x120e22,78f)
            }
            "deco" -> {
                c.save()
                c.rotate(edition*90f,50f,50f)
                for(i in -12..12) {
                    c.drawLine(x,110f,50f+i*(8f+4f*a),0f,ink(foil,if(i%3==0) 1.7f else .6f))
                }
                for (i in 0..3) {
                    val r = 11f+i*8f
                    c.drawCircle(x,78f,r,ink(foil,.9f))
                }
                c.drawCircle(x,78f,9f,ink(foil))
                c.restore()
                c.drawRect(5f,5f,95f,95f,ink(0xffd884,1f))
            }
            "lathe" -> {
                c.rotate(-28f+edition*43f,50f,50f)
                for(i in -5..20) {
                    val yy = i*6f
                    val x2 = 36f+20f*sin(i*.57f+a*4)
                    c.drawRect(-30f,yy,x2,yy+3f,ink(0x9caec2))
                    c.drawRect(x2+8f,yy,130f,yy+1.3f,ink(0xd0dfea))
                }
                c.drawCircle(x,51f,20f,ink(0x0d1b2b))
                c.drawCircle(x,51f,15f,ink(0xbcd0e5,1.5f))
                c.drawCircle(x,51f,4f+5f*b,ink(if (edition==0) 0xff8a68 else if(edition==1) 0x8ac9ff else foil))
            }
            "velvet" -> {
                c.translate(x*.52f+24f,49f)
                for(i in 0..35) {
                    c.rotate(10f)
                    c.drawOval(-8f-4f*edition,-34f-10f*b,10f+4f*edition,4f,ink(foil,if(i%3==0) .93f else .44f,199))
                }
                c.drawCircle(0f,0f,11f,ink(0x31031a))
                c.drawCircle(0f,0f,7f,ink(0xffdfa6,1.1f))
            }
            "malachite" -> {
                c.rotate(90f*edition,50f,50f)
                for (i in 0..40) {
                    val d = i*3.6f-36f
                    path.rewind()
                    path.moveTo(-2f,d+38)
                    path.cubicTo(x,110f+d,x,10f+d,36f+d*.37f,15f+d)
                    path.cubicTo(22f,12f+d,86f,d-37f,108f,d)
                    c.drawPath(path,when(i%7) {
                        0 -> ink(0xebc982,1.05f)
                        2,3 -> ink(0x00241f,3.8f)
                        else -> ink(0x37a577,1.6f,180)
                    })
                }
            }
            "ivory" -> {
                c.drawCircle(x,y+3f,22f,ink(0xd6974f))
                c.drawCircle(x+9f,y-7f,16f,ink(0xffedc9,0f,156))
                for(i in 0..10) {
                    path.rewind()
                    val floor = 53f+i*4
                    path.moveTo(0f,floor)
                    path.cubicTo(48f,88f+i*3,46f,27f+i*5,100f,floor-12)
                    c.drawPath(path,ink(0x764828,.8f))
                }
            }
        }
        c.restore()
    }

    private fun hills(c: Canvas, far: Int, near: Int, start: Float) {
        for(j in 0..1) {
            path.rewind()
            path.moveTo(0f,100f)
            for(i in 0..25) path.lineTo(i*4f,start+j*9+6f*sin(i*.34f+j+a*6)+3f*cos(i*.55f+b*7))
            path.lineTo(100f,100f)
            c.drawPath(path,ink(if(j==0) far else near))
        }
    }
}
