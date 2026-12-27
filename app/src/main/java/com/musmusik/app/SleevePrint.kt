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
        "letterpress" -> intArrayOf(0xfaf8ef,0xe5e8e4)
        "pebble" -> intArrayOf(0xebe1c9,0xc8bc9c)
        "wood" -> intArrayOf(0xf4dfa3,0xaccfa1,0x347768,0x052a2c)
        "bubble" -> intArrayOf(0x99f4e3,0x017a9b,0x05366d,0x021938)
        "sakura" -> intArrayOf(0xffefd6,0xffb8c5,0xec6b99)
        "sandstone" -> intArrayOf(0x863143,0xf17e48,0xffcf73,0xf39a61)
        "leaf" -> intArrayOf(0x102422,0x124b41,0x0d1e22)
        "malachite" -> intArrayOf(0x001d18,0x0d6044,0x042f22)
        "ivory","album","sumi","wash","glaze" -> intArrayOf(0xfaf3e3,0xfff9f0,0xdec197)
        "plasma" -> intArrayOf(0x110b40,0x743c9d,0xc34077)
        "satellite","starlight" -> intArrayOf(0x020d25,0x163456,0x72669a)
        "frost","horizon" -> intArrayOf(0x06304f,0x549898,0x91e4bf)
        "filigree","lead" -> intArrayOf(0x0b081f,0x3f1561,0x15032b)
        "impasto","amber" -> intArrayOf(0x332250,0xe6744a,0xffc674)
        "patina","leather" -> intArrayOf(0x291713,0x7d4726,0x2d0e08)
        "dash","pixel","tunnel","uv","sign" -> intArrayOf(0x161858,0x9d37ad,0xf95691)
        "noir" -> intArrayOf(0x201e21,0x666569,0x070604)
        "toffee" -> intArrayOf(0xfce693,0xf77894,0x850463)
        "obsidian" -> intArrayOf(0x320a03,0xda4017,0x28061a)
        else -> intArrayOf(t.surface, t.accentSecondary, t.background)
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
            "swiss" -> {
                c.drawRect(0f,0f,100f,100f,ink(0xf2eee6))
                val d = 13f+12*a
                c.drawCircle(62f,42f,42f,ink(0xe82f17))
                c.rotate(41f+15f*b,46f,47f)
                for(i in 0..3) {
                    val left = d+i*14
                    c.drawRect(left,10f+i*8,left+9f,140f,ink(0x101010))
                }
            }
            "matte" -> {
                c.drawRect(0f,0f,100f,100f,ink(0x1b1b1b))
                for(i in 0..20) {
                    val radius=8f+i*2.7f
                    c.drawCircle(x,y+i*1.6f,radius,ink(0xf6f6f6,1.05f))
                }
                c.drawCircle(x,y,7f,ink(0xf0f0f0))
            }
            "letterpress" -> {
                c.drawCircle(68f,y,15f,ink(0xfff6df))
                for(i in 0..22) {
                    val z=29f+i*3.4f
                    path.rewind()
                    path.moveTo(-2f,z+14)
                    path.cubicTo(x,z+7+i*.36f,55f,z-38+i*2.4f,107f,z-5)
                    c.drawPath(path,ink(0x173969,1.6f,242))
                }
            }
            "bauhaus" -> {
                c.drawRect(0f,0f,100f,100f,ink(0xf5ebce))
                c.rotate(90f*edition,50f,50f)
                c.drawCircle(48f,37f,23f+a*8,ink(0xd02523))
                c.drawRect(12f,51f,86f,88f,ink(0x153f72))
                c.drawCircle(64f,52f,15f,ink(0xf8bf1e))
                for(i in 0..2) c.drawRect(26f+i*6,7f,29f+i*6,90f,ink(0x171719))
            }
            "pebble" -> {
                val cx=42f+a*13
                val cy=44f+b*12
                for(i in 0..9) {
                    val r=28f+i*4
                    c.drawOval(cx-r,cy-r*.78f,cx+r,cy+r*.78f,ink(0x5d523d,.85f,151))
                }
                c.rotate(22f*a-17f,cx,cy)
                c.drawOval(cx-22,cy-14,cx+15,cy+13,ink(0x433e38))
                c.drawOval(cx+6,cy-13,cx+24,cy+1,ink(0xf5f2e7))
            }
            "wood" -> {
                c.drawCircle(x,y,12f,ink(0xfff6cf))
                hills(c,0x4b8376,0x26554d,48f)
                for(i in 0..15) {
                    val xx=6.9f*i
                    val top=36f+35f*abs(sin(i*1.7f+6*a))
                    path.rewind()
                    path.moveTo(xx,top)
                    path.lineTo(xx+10,100f)
                    path.lineTo(xx-10,100f)
                    path.close()
                    c.drawPath(path,ink(if(i%2==0) 0x112f33 else 0x073f3c))
                }
            }
            "bubble" -> {
                c.drawCircle(x,y,12f,ink(0x9ffff6,0f,176))
                for(i in 0..5) {
                    val u=16f*i+4f
                    path.rewind()
                    path.moveTo(u,-2f)
                    path.lineTo(u+4+5*a,0f)
                    path.lineTo(u-14,84f)
                    path.close()
                    c.drawPath(path,ink(0xe2fff8,0f,77))
                }
                for(i in 0..12) {
                    val xx=(x+i*31)%88+6
                    val yy=(b*70+i*11)%72+14
                    val r=1.1f+i%4*.85f
                    c.drawCircle(xx,yy,r,ink(0xc3fcff,.65f,185))
                    c.drawCircle(xx-r*.3f,yy-r*.3f,r*.32f,ink(0xffffff))
                }
                hills(c,0x0a3551,0x072342,72f)
            }
            "sakura" -> {
                c.drawCircle(x,40f,22f,ink(0xfff7e1))
                hills(c,0xb56173,0x522a49,69f)
                path.rewind()
                path.moveTo(-3f,57f)
                path.quadTo(33f,39f,79f,9f)
                c.drawPath(path,ink(0x643343,3f))
                for(i in 0..8) {
                    c.save()
                    c.translate(10f+i*8,50f-5*i+5*sin(i*2.8f))
                    for(j in 0..4) {
                        c.rotate(72f)
                        c.drawOval(-2.2f,-6f,2.2f,0f,ink(if(i%2==0) 0xffeff2 else 0xee7499))
                    }
                    c.drawCircle(0f,0f,1.35f,ink(0x8e1c4c))
                    c.restore()
                }
            }
            "sandstone" -> {
                c.drawCircle(x,y,14f,ink(0xfff4b4))
                for(i in 0..4) {
                    val z=45f+i*11
                    path.rewind()
                    path.moveTo(-2f,z+4)
                    path.cubicTo(32f,z-31f*sin(i*2f+a),64f,z+19f*cos(i*2f+b),102f,z-8)
                    path.lineTo(102f,101f)
                    path.lineTo(-2f,101f)
                    c.drawPath(path,ink(if(i%2==0) 0x762821 else 0xffba57,0f,186+i*16))
                    c.drawPath(path,ink(0xffd07e,.91f))
                }
            }
            "leaf" -> {
                c.drawCircle(x,y,18f,ink(0xffe6a8))
                c.rotate(16f+a*25,50f,50f)
                c.drawLine(50f,112f,50f,17f,ink(0xa6c962,1.7f))
                for(i in 0..6) {
                    val u=31f+11*i
                    val v=18f+18f*sin(i*.5f)
                    for(side in -1..1 step 2) {
                        path.rewind()
                        path.moveTo(50f,u)
                        path.quadTo(50f+v*.63f*side,u-24,50f+v*side,u-20)
                        path.quadTo(50f+v*.87f*side,u+6,50f,u)
                        c.drawPath(path,ink(if(side<0) 0x75b16f else 0x289170))
                        c.drawLine(50f,u,50f+v*side,u-20,ink(0xeaffb0,.7f,158))
                    }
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
            else -> editionPrint(c)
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

    private fun editionPrint(c:Canvas) {
        when(finish) {
            "plasma","satellite","starlight","frost" -> {
                for(i in 0..50) {
                    val u=(38.18f*i+100*b)%100
                    val v=(i*i*3.94f+x)%100
                    c.drawCircle(u,v,if(i%8==0) .94f else .41f,ink(0xe5faff))
                }
                when(finish) {
                    "frost" -> {
                        for(i in 0..54) {
                            val u=i*2f
                            val v=43+15*sin(a*7+i*.16f)+3*cos(b*6+i*.34f)
                            c.drawLine(u,v,u+10,v-26-12*cos(i*.4f),ink(if(i<28) 0x86ffbe else 0xc98fff,2.1f,147))
                        }
                        hills(c,0x296571,0x0d293e,62f)
                    }
                    "starlight" -> {
                        c.drawCircle(x,y,7f,ink(0xf9eece))
                        c.drawCircle(x+3,y-2,6f,ink(0x1e2d56))
                        hills(c,0x403373,0x0b1638,67f)
                        for(i in 1..7) c.drawLine(18f+i*8,y+5*cos(a+i),27f+i*8,y+6*cos(a+i+1),ink(0xbde5ff,.53f))
                    }
                    "plasma" -> {
                        c.rotate(a*80-40,50f,50f)
                        for(i in 0..38) {
                            val r=8+i*.8f
                            c.drawOval(50f-r*2,53f-r,50f+r*2,53f+r,ink(if(i<18) 0xffcaec else 0x75edff,.75f,215-i*5))
                        }
                        c.drawCircle(49f,52f,10f+b*9,ink(0x2d0b42))
                    }
                    else -> {
                        c.drawCircle(50f,49f,26+a*8,ink(0x84b9df))
                        c.drawCircle(42f,44f,27+a*8,ink(0x102541))
                        c.rotate(-47f+b*63,50f,50f)
                        c.drawOval(1f,37f,99f,63f,ink(0xffdea6,1.3f))
                        c.drawCircle(10f,57f,4f,ink(foil))
                    }
                }
            }
            "impasto","wash","sumi","noir","amber","horizon","album","pearl" -> {
                val inks=when(finish) {
                    "sumi" -> intArrayOf(0xc01810,0x706f6d,0x11151d)
                    "noir" -> intArrayOf(0xfffef0,0x4a4b51,0x050405)
                    "wash" -> intArrayOf(0xff9a73,0x77bcb0,0x44879f)
                    "horizon" -> intArrayOf(0xffedb5,0x346080,0x0b3854)
                    "pearl" -> intArrayOf(0xfff4ff,0xd3caff,0x86679e)
                    "album" -> intArrayOf(0xc68047,0xa08366,0x57301c)
                    "amber" -> intArrayOf(0xffda73,0xb6443e,0x551732)
                    else -> intArrayOf(0xffbc53,0x575dab,0x132257)
                }
                c.drawCircle(x,y+5f,if(finish=="amber") 28f else 16f+6*a,ink(inks[0]))
                hills(c,inks[1],inks[2],54+15*b)
                if(finish=="impasto" || finish=="wash") {
                    for(i in 0..97) {
                        val u=i*7.61f%100
                        val v=i*13.81f%100
                        c.drawLine(u,v,u+9,v+4*cos(i+a),ink(inks[i%3],if(finish=="wash") 9f else 2f,if(finish=="wash") 34 else 117))
                    }
                } else if(finish=="sumi" || finish=="noir") {
                    for(i in 0..7) {
                        val u=(x+i*8.95f)%100
                        val v=37f+20f*sin(i+b*8)
                        c.drawLine(u,90f,u,v,ink(inks[2],1.6f))
                        if(finish=="sumi") {
                            for(j in 0..6) c.drawLine(u-2-j,v+4*j+4,u+3+j,v+3*j,ink(inks[2],1.8f))
                        } else c.drawLine(u,v,u+8,v-3,ink(inks[2],1.8f))
                    }
                } else for(i in 0..12) {
                    val r=2+i*.92f
                    c.drawLine(x-r,72f+2*i,x+r,72f+2*i,ink(inks[0],.9f,222-i*13))
                }
            }
            "marble" -> {
                c.drawRect(0f,0f,100f,100f,ink(0xf6efde))
                c.drawCircle(x,y,15f,ink(0xedb34c))
                for(i in 0..5) {
                    val left=-21f+i*18f
                    val top=32f+13f*b-3*i
                    c.drawRect(left,top,left+9f,100f,ink(0xc8bcad))
                    c.drawRect(left,top,left+4,100f,ink(0xfcf7e8))
                    c.drawLine(left+9f,top,left+9f,91f,ink(0x684d38,.87f))
                    c.drawLine(left-2,top,left+12,top,ink(0x9c6e38,2f))
                }
            }
            "cement","cad","leather","filigree" -> {
                val stone=finish=="cement"
                val gold=if(finish=="cad") 0xabf9ff else if(stone) 0x272623 else foil
                val left=19f+28f*b
                val top=12f+24*a
                c.drawCircle(82f-left,top+3,12f+a*6,ink(if(stone) 0xd97a3a else 0xf3cb87))
                for(i in 0..5) {
                    val u=left+5*i
                    val v=top+4*i
                    if(finish=="filigree" || finish=="leather") {
                        c.drawPath(Cathedral.arch(50f,v,37f-4f*i,95f),ink(gold,if(i==0) 3f else 1.1f))
                    } else {
                        c.drawLine(u,105f,u,v,ink(gold,if(stone) 4f else .94f))
                        c.drawLine(u,v,u+32,v-14,ink(gold,if(stone) 4f else .94f))
                        c.drawLine(u,v,u-39,v-15,ink(gold,.85f))
                    }
                }
                if(finish=="leather") c.drawRect(5f,5f,95f,95f,ink(gold,1f))
            }
            "lead","glaze","cashmere" -> {
                val pattern=when(finish) { "lead" -> 0x35efd4; "glaze" -> 0x104688; else -> 0xa94422 }
                val n=8+2*edition
                c.rotate(30*a,50f,50f)
                repeat(n) {
                    path.rewind()
                    path.moveTo(50f,43f)
                    path.quadTo(31f,16f,50f,4f+8*b)
                    path.quadTo(69f,16f,50f,43f)
                    c.drawPath(path,ink(if(it%2==0) pattern else if(finish=="glaze") 0x5773aa else foil))
                    c.drawPath(path,ink(if(finish=="lead") 0x2c1120 else 0xfff7dc,1.2f))
                    c.rotate(360f/n,50f,50f)
                }
                c.drawCircle(50f,50f,12f,ink(pattern))
                c.drawCircle(50f,50f,7f,ink(0xfff1cc))
                if(finish=="cashmere") for(i in 1..38) c.drawLine(0f,i*2.6f,100f,i*2.6f,ink(0x331104,.68f,91))
            }
            "patina" -> {
                c.drawCircle(x,y,24f,ink(foil))
                c.drawRect(0f,63f,100f,100f,ink(0x152936))
                c.rotate(23+a*20,50f,50f)
                repeat(9) { i ->
                    val u=i*10f
                    val v=35f+25*sin(i*.69f+b*3)
                    c.drawRect(u,v,u+6,115f,ink(if(i%2==0) 0xf0bc58 else 0xd46739))
                    c.drawCircle(u+3,v,3f,ink(0xffde9d))
                }
            }
            "bakelite" -> {
                c.drawRect(0f,0f,100f,32f+16*b,ink(0xf06942))
                c.drawCircle(x,58f,41f,ink(0x121314))
                for(i in 0..7) c.drawCircle(x,58f,17f+i*3,ink(0xcab08b,.67f,130))
                c.drawCircle(x,58f,14f,ink(foil))
                c.drawCircle(x,58f,3.8f,ink(0x1d1b17))
                c.drawRect(0f,51f,100f,65f,ink(0xfdeacb))
                for(i in 0..9) c.drawLine(12f+i*8,51f,12f+i*8,57f,ink(0x341e21,1f))
            }
            "tunnel" -> {
                c.drawRect(0f,0f,100f,100f,ink(0x0f0b2f))
                for(i in 0..7) {
                    val r=8f+i*11
                    path.rewind()
                    path.moveTo(x-r,y+19+r)
                    path.lineTo(x,y+15-r)
                    path.lineTo(x+r,y+19+r)
                    c.drawPath(path,ink(if(i%2==0) 0xff56b6 else 0x56cdea,2f))
                }
                c.drawLine(0f,72f,100f,72f,ink(0xffffff,.8f))
            }
            "sign" -> {
                c.drawRect(0f,35f,100f,100f,ink(0x181730))
                for(i in 0..4) {
                    val u=4f+i*19f
                    val v=8f+22f*abs(sin(i+5*b))
                    c.drawRoundRect(u,v,u+13,v+30,2f,2f,ink(if(i%2==0) 0xfc4065 else 0x239fd1))
                    repeat(3) { c.drawLine(u+3,v+7+it*7,u+10,v+7+it*7,ink(0xfffdfa,2f)) }
                    c.drawLine(u+7,v+34,u+7,80+18*sin(i+a),ink(0xffad86,1.3f,142))
                }
            }
            "pixel","dash","glitch" -> {
                c.drawCircle(x,y,24f,ink(if(finish=="glitch") 0x04f2f8 else 0xffb565))
                for(i in 0..19) {
                    val top=43f+13f*sin(3*i+a*7)
                    c.drawRect(5f*i,top,5f*i+5,100f,ink(0x161236))
                    if(i%3==0) c.drawRect(5f*i,top+2,5f*i+2,top+11,ink(if(i%2==0) 0xff3d6c else 0x96edff))
                }
                if(finish=="pixel") for(i in 0..5) c.drawRect(0f,12f*i,100f,12f*i+2,ink(0x250841,0f,81))
                if(finish=="dash") for(i in -4..4) {
                    c.drawLine(x,65f,50f+21*i,100f,ink(0xfe56f3,.84f))
                    c.drawLine(0f,65f+i*i*2,100f,65f+i*i*2,ink(0x72ffff,.78f))
                }
                if(finish=="glitch") for(i in 0..7) c.drawRect(i*b*15,12f*i,100f,12f*i+2,ink(0xff1d41))
            }
            "prism","pigment","obsidian" -> {
                val hot=finish=="obsidian"
                val flat=finish=="pigment"
                val n=if(flat) 5 else 14
                c.drawCircle(x,y,38f,ink(if(hot) 0xffac20 else 0xff4a59))
                for(i in 0..n) {
                    path.rewind()
                    path.moveTo(x,56f)
                    path.lineTo(120f,-25f); path.lineTo(119f,45f+27*b)
                    c.drawPath(path,ink(when {
                        hot -> if(i%2==0) 0x26171b else 0x7d1b00
                        flat -> if(i%2==0) 0x1045d2 else 0xfcaf4a
                        else -> if(i%2==0) 0x7be6ff else 0xffa6ff
                    },0f,if(flat) 232 else 171))
                    if(!flat) c.drawPath(path,ink(if(hot) 0xffab28 else 0xffffff,.8f,156))
                    c.rotate(360f/n,x,56f)
                }
            }
            "uv","toffee","crystal" -> {
                val candy=finish=="toffee"
                val neon=finish=="uv"
                val color=if(candy) 0xffdfaf else if(neon) 0xe7a6ff else 0xcafaff
                for(i in 0..12) {
                    val r=9f+10*abs(cos(i+a*2))
                    val u=if(neon) 50f+15*sin(i*.31f+b*6) else (x+i*41.7f)%100
                    val v=if(neon) 5f+i*7 else (y+i*36.6f)%100
                    if(neon) c.drawOval(u-r*1.6f,v-12,u+r*1.6f,v+12,ink(color,1.86f))
                    else {
                        c.drawCircle(u,v,r,ink(if(candy && i%2==0) 0xbe053e else color,0f,if(candy) 197 else 58))
                        c.drawCircle(u,v,r,ink(color,1.1f,193))
                        c.drawArc(u-r*.73f,v-r*.73f,u+r*.73f,v+r*.73f,205f,69f,false,ink(0xffffff,2f,213))
                    }
                }
            }
            "fiber","mercury" -> {
                val color=if(finish=="fiber") 0xc3ff42 else 0xe9f1fc
                c.rotate(80f*a-40f,50f,50f)
                for(i in 0..24) {
                    path.rewind()
                    path.moveTo(-20f,i*3f)
                    path.cubicTo(x,99f+i,77f,-20f+i*5,122f,26f+i*3)
                    c.drawPath(path,ink(if(finish=="mercury" && i%4==0) 0x17253b else color,if(finish=="fiber") .8f else 1.7f,211))
                }
                c.drawCircle(x,y,11f+8*b,ink(color,0f,189))
                c.drawCircle(x-4,y-5,3f,ink(0xffffff))
            }
        }
    }
}
