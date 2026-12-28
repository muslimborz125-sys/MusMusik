package com.musmusik.app

import android.graphics.*
import kotlin.math.*

/** Paint on a 100-unit tile, once per cache entry. No texture generation on animation frames. */
internal fun KeyPainter.drawWorldSurface() {
    when(t.controlFinish) {
        "plasma" -> {
            halo(38f,59f,38f,0x0295ff,223)
            halo(61f,40f,39f,0xff3764,224)
            for(i in 0..4) c.drawArc(9f+i,16f-i,87f+i,84f-i,195f+i*8,77f,false,ink(0xe99aff,1f,81))
        }
        "satellite" -> {
            c.drawCircle(50f,50f,37f,radial(29f,26f,68f,0x405278,0x121f3a,0x060b20))
            for(i in 0..2) {
                c.drawArc(7f,7f,93f,93f,4f+i*120f,96f,false,ramp(0xe8effa,0x6a7998,0xb7d2fa).apply {
                    style=Paint.Style.STROKE; strokeWidth=6f; strokeCap=Paint.Cap.BUTT
                })
            }
            c.drawCircle(91f,43f,4f,solid(0x54faff))
            c.drawArc(15f,15f,85f,85f,200f,92f,false,ink(0x7aeaff,2f))
        }
        "starlight" -> {
            for(i in 0..6) {
                val theta=i*2.39f
                val x=50f+cos(theta)*42
                val y=50f+sin(theta)*40
                halo(x,y,7f,0x60baff,166)
                c.drawCircle(x,y,if(i%3==0) 1.8f else .9f,solid(0xffffd6))
            }
        }
        "frost","uv" -> {
            val ice=t.controlFinish=="frost"
            halo(50f,50f,49f,if(ice) 0x008785 else 0x9b2eef,if (ice) 109 else 128)
            for(i in 0..6) {
                val wave=Path().apply {
                    moveTo(4f+i*.65f,75f-i*4)
                    cubicTo(30f,88f-i*4,68f,7f+i*5,97f-i,28f+i*4)
                }
                c.drawPath(wave,ink(if(ice) 0x78ffcd else 0xd989ff,1f,90-i*9))
            }
        }
        "impasto","sumi","wash" -> paintDab()
        "lead" -> roseGlass()
        "marble","cement","cad","filigree" -> masonry()
        "patina","dash","bakelite","pixel" -> consoleKey()
        "tunnel" -> for(i in 0..3) {
            val y=81f+i*4
            c.drawLine(18f+i*6,y,79f-i*6,y, ink(if(i%2==0) 0x42dbff else 0xff4ce3,2f,114-i*24))
        }
        "fiber" -> {
            c.drawPath(polygon(5f,63f,22f,16f,79f,9f,92f,48f,72f,88f,35f,91f),solid(0x112503,166))
            repeat(10) { i ->
                val path=Path().apply {
                    moveTo(7f+i*.9f,79f-i*4)
                    cubicTo(16f,3f,56f+i*3,2f+i*3,92f,28f+i)
                    moveTo(90f-i,42f+i*2)
                    cubicTo(95f,90f,42f,105f-i*3,14f,82f-i)
                }
                c.drawPath(path,ink(0xc8ff3b,1.1f,193-i*16))
            }
        }
        "sign" -> {
            val cyan=res==R.drawable.ic_next || res==R.drawable.ic_prev
            val h=if(cyan) 7f else 14f
            val color=if(cyan) 0x19e4ff else 0xff2553
            c.drawRoundRect(5f,h,95f,100-h,10f,10f,solid(0x191625,235))
            c.drawRoundRect(5f,h,95f,100-h,10f,10f,ink(color,7f,53))
            c.drawRoundRect(5f,h,95f,100-h,10f,10f,ink(color,2.1f,230))
            c.drawLine(17f,h+5f,50f,h+5f,ink(0xffe6df,1.4f,180))
            c.drawLine(56f,95f-h,84f,95f-h,ink(0x56dffc,1.4f,144))
        }
        "noir" -> {
            c.rotate(-27f,50f,50f)
            for(i in 0..3) c.drawRect(11f,27f+i*13,89f,33f+i*13,solid(0xffffff,40-i*7))
        }
        "amber","pearl","crystal","toffee","mercury" -> lens()
        "prism" -> {
            val outline=polygon(5f,47f,31f,8f,73f,8f,95f,38f,81f,76f,46f,96f,12f,75f)
            c.drawPath(outline,ramp(0xffa5fd,0x9cf7ff,0xfffff9,0xac99ff,0xfd8eb1,tilt=28f))
            c.save()
            c.clipPath(outline)
            for(i in 0..4) {
                c.drawPath(polygon(38f,67f,-4f,22f,58f,5f),solid(if(i%2==0) 0x673aff else 0xffefff,81))
                c.drawLine(38f,67f,58f,5f,ink(0xffffff,1.6f,177))
                c.rotate(72f,50f,50f)
            }
            c.restore()
            c.drawPath(outline,ink(0xffffff,2f,201))
        }
        "pigment" -> {
            c.drawCircle(40f,43f,36f,solid(0xff5042))
            c.drawRect(32f,26f,95f,90f,solid(0x253ebd))
            c.drawPath(polygon(18f,23f,85f,17f,81f,78f,15f,84f),solid(0xffedb5))
        }
        "leather","album","glaze","cashmere" -> handcraft()
        "obsidian" -> basalt()
        "glitch" -> {
            val face = polygon(7f,22f,18f,9f,92f,9f,92f,68f,80f,90f,7f,90f)
            c.drawPath(face,solid(0x161b23,232))
            c.drawLine(7f,22f,18f,9f,ink(0x8beef0,2.5f,210))
            c.drawLine(18f,9f,92f,9f,ink(0x8beef0,2f,165))
            c.drawLine(80f,90f,7f,90f,ink(0xe74475,2f,190))
            c.drawLine(92f,68f,80f,90f,ink(0xe74475,2.5f,210))
            c.drawRect(10f,76f,31f,82f,solid(0x90f7ef,150))
            c.drawRect(67f,17f,88f,22f,solid(0xfe7e9c,150))
        }
        "horizon" -> {
            c.drawCircle(50f,50f,44f,radial(29f,20f,72f,0x32596b,0x1d354a,0x142836))
            c.drawArc(6f,6f,94f,94f,195f,154f,false,ink(0xc5e9f4,1.8f,230))
            c.drawArc(6f,6f,94f,94f,8f,146f,false,ink(0x719ba9,1.5f,170))
            c.drawLine(19f,77f,81f,77f,ink(0x9bd5de,1.6f,175))
            c.drawLine(29f,82f,71f,82f,ink(0x9bd5de,1f,90))
        }
    }
}

private fun KeyPainter.paintDab() {
    val ink=t.controlFinish=="sumi"
    val wash=t.controlFinish=="wash"
    val rng=java.util.Random(1881)
    if(wash) {
        for(i in 0..5) {
            val path=Path()
            val center=42f+i*3
            for(j in 0..40) {
                val a=j*.15708f
                val r=30+5*sin(3*a+i)+rng.nextFloat()*4
                val x=center+r*cos(a)
                val y=53f+r*sin(a)-i*1.1f
                if(j==0) path.moveTo(x,y) else path.lineTo(x,y)
            }
            path.close()
            val color=listOf(0x10bfc3,0x53c9ca,0x73c2ef,0xfc9466,0xffd26a,0xec6a73)[i]
            c.drawPath(path,solid(color,70))
            c.drawPath(path,ink(color,.9f,118))
        }
        return
    }
    c.rotate(if(ink) -7f else -21f,50f,50f)
    val color=if(ink) 0xbd2013 else 0x123c73
    if(ink) {
        c.drawRect(16f,16f,84f,84f,solid(color))
        c.drawRect(11f,11f,89f,89f,ink(color,4f))
    } else c.drawRoundRect(15f,21f,83f,79f,13f,13f,ramp(0x005586,0x252155,0x236c96))
    repeat(106) { i ->
        val y=16f+i*.64f
        val left=if(ink) 13f+rng.nextFloat()*5 else 6f+rng.nextFloat()*17f
        val right=if(ink) 81f+rng.nextFloat()*5 else 76f+rng.nextFloat()*17f
        val path=Path().apply { moveTo(left,y); quadTo(41f,y+(if(ink) 2f else 14f),right,y-4) }
        val highlight=if(ink) 0xff9267 else if(i<14 || i>94) 0xffae33 else 0x76ceff
        c.drawPath(path,ink(if(i%4==0) highlight else color,1.4f,if(ink) 62 else 191))
    }
    if(ink) repeat(28) {
        c.drawCircle(17+rng.nextFloat()*65,18+rng.nextFloat()*63,rng.nextFloat()*1.5f,solid(0xfff0d7,123))
    }
}

private fun KeyPainter.roseGlass() {
    val pane=Path().apply {
        moveTo(50f,45f); quadTo(30f,20f,50f,3f); quadTo(70f,20f,50f,45f)
    }
    val hues=intArrayOf(0x34ffc9,0x279aea,0x4fe9ee,0x6c62fd,0xffcb38,0xe5395b)
    c.save()
    repeat(12) {
        c.drawPath(pane,ramp(hues[it%6],0x105195,0x130731,to=44f))
        c.drawPath(pane,ink(0x0c172c,2f))
        c.drawArc(44f,9f,56f,27f,195f,100f,false,ink(0xffffff,1.6f,148))
        c.rotate(30f,50f,50f)
    }
    c.restore()
    c.drawCircle(50f,50f,28f,radial(44f,35f,44f,0x145e77,0x081b42))
    c.drawCircle(50f,50f,28f,ink(0xf6d362,2f))
}

private fun KeyPainter.masonry() {
    when(t.controlFinish) {
        "marble" -> {
            val slab=Path().apply {
                moveTo(10f,92f); lineTo(10f,45f)
                cubicTo(10f,20f,33f,7f,50f,7f)
                cubicTo(67f,7f,90f,20f,90f,45f)
                lineTo(90f,92f); close()
            }
            c.save()
            c.translate(0f,5f)
            c.drawPath(slab,solid(0x907453))
            c.restore()
            c.drawPath(slab,ramp(0xbcb8b2,0xfffffa,0xdedbd4,0xfffdfb,tilt=31f))
            c.clipPath(slab)
            for(i in 0..6) {
                val x=i*17f
                val vein=Path().apply {
                    moveTo(x,100f); lineTo(x+7,80f); lineTo(x+18,75f); lineTo(x+12,69f); lineTo(x+48,0f)
                }
                c.drawPath(vein,ink(0x817059,6f,30))
                c.drawPath(vein,ink(0xb08036,1.15f,115))
            }
            c.drawPath(slab,ink(0xa58b62,2.1f))
            c.drawLine(10f,86f,90f,86f,ink(0xb29b74,1.6f))
        }
        "cement" -> {
            c.drawRect(13f,16f,96f,95f,solid(0x0a0a09))
            c.drawRect(5f,8f,88f,87f,ramp(0xc4c2b9,0x8c8a83,tilt=30f))
            c.clipRect(5f,8f,88f,87f)
            grain(1220,0x332917,0xfefefa,.89f,83)
            c.drawRect(13f,10f,17f,85f,solid(0x484742))
            c.drawLine(18f,9f,18f,86f,ink(0xf0f0ee,1.5f))
            c.drawRect(64f,75f,89f,82f,solid(0xe33911))
        }
        "cad" -> {
            for(i in 0..1) {
                c.drawLine(2f,50f,98f,50f,ink(0x99ecff,1f,98))
                c.drawLine(28f,11f,81f,11f,ink(0xaff6ff,1.3f))
                for(x in listOf(28f,81f)) c.drawLine(x,7f,x,21f,ink(0xaff6ff,1f))
                c.rotate(90f,50f,50f)
            }
            c.drawCircle(50f,50f,37f,ink(0xadf1ff,1f,121))
        }
        "filigree" -> {
            val arch=Path().apply {
                moveTo(16f,92f); lineTo(16f,53f)
                quadTo(16f,23f,50f,3f); quadTo(84f,23f,84f,53f)
                lineTo(84f,92f); close()
            }
            c.drawPath(arch,radial(50f,29f,70f,0x692e98,0x211432,0x050212))
            repeat(2) {
                c.drawPath(arch,ramp(0xffefbf,0x8f7695,0xc3b9c9,0x705876,0xe4c577).apply {
                    style=Paint.Style.STROKE; strokeWidth=if(it==0) 4f else 1.4f
                })
                c.scale(.86f,.86f,50f,53f)
            }
            for(i in 0..5) {
                c.drawOval(46f,4f,54f,19f,ink(0xe2c6fc,1.8f))
                c.rotate(60f,50f,18f)
            }
        }
    }
}

private fun KeyPainter.consoleKey() {
    when(t.controlFinish) {
        "patina" -> {
            c.drawCircle(50f,50f,47f,ramp(0x2a1209,0x904727,0x3e2418,tilt=23f))
            c.drawCircle(50f,50f,41f,ramp(0xffcc79,0x865222,0x412712))
            repeat(56) {
                c.drawLine(50f,8f,50f,14f,ink(0x411f0a,1.7f))
                c.rotate(360f/56,50f,50f)
            }
            c.drawCircle(50f,50f,36f,solid(0xfde9a4).apply {
                shader=SweepGradient(50f,50f,intArrayOf(0xffda963c.toInt(),0xffffefa9.toInt(),
                    0xffb77934.toInt(),0xfffae8a1.toInt(),0xffda963c.toInt()),null)
            })
            c.drawCircle(50f,50f,32f,ink(0x754b2d,1f))
            c.drawLine(50f,18f,50f,24f,ink(0x3b1807,3f))
        }
        "dash" -> {
            val face=polygon(5f,81f,23f,19f,95f,19f,78f,81f)
            c.save()
            c.translate(-3f,7f)
            c.drawPath(face,solid(0xfa038c))
            c.restore()
            c.drawPath(face,ramp(0x2e48ff,0x64efff,0xffffff,0x8c86eb,0xff75af,0xffefb5,from=15f,to=92f,tilt=10f))
            c.drawPath(face,ink(0xa6fffd,2f))
            for(i in 0..2) c.drawLine(62f+i*5,75f,65f+i*5,65f,ink(0x610d6d,2f))
        }
        "bakelite" -> {
            c.drawRoundRect(2f,20f,98f,87f,7f,7f,solid(0x08070b))
            c.drawRoundRect(3f,14f,97f,76f,6f,6f,ramp(0xece0b9,0x415461,0x111515,0x232e37,0x887763))
            c.drawRoundRect(4f,14f,96f,76f,5f,5f,ink(0xfff9cd,1.3f,152))
            c.drawLine(16f,20f,85f,20f,ink(if(res==R.drawable.ic_play || res==R.drawable.ic_pause) 0xf46d32 else 0xc6beb0,3f))
            for(i in 0..9) c.drawLine(19f+i*7,78f,19f+i*7,84f,ink(0xa9a498,1f,151))
        }
        "pixel" -> {
            val sprite=polygon(8f,22f,16f,22f,16f,14f,84f,14f,84f,22f,92f,22f,92f,78f,84f,78f,84f,86f,16f,86f,16f,78f,8f,78f)
            c.save(); c.translate(0f,9f); c.drawPath(sprite,solid(0xc3417d)); c.restore()
            c.drawPath(sprite,solid(0xffdc5d))
            c.drawRect(17f,15f,53f,21f,solid(0xfff8cf))
        }
    }
}

private fun KeyPainter.lens() {
    when(t.controlFinish) {
        "amber" -> {
            halo(50f,50f,50f,0xd65b22,138)
            c.drawCircle(50f,50f,39f,ramp(0xffedb5,0xf6c382,0xe6884c,0xa44b2a,from=15f,to=85f))
            c.drawArc(11f,11f,89f,89f,190f,145f,false,ink(0xfffbd7,2.3f))
            for(i in 0..3) c.drawLine(11f+i*6,71f+i*5,89f-i*6,71f+i*5,ink(0x6a2a19,1.5f+i*.54f,205))
        }
        "pearl" -> {
            halo(40f,40f,40f,0xffceff,164)
            halo(58f,58f,42f,0x9cdbff,142)
            for(i in 3 downTo 0) c.drawCircle(50f,50f,34f+i*3,ramp(0xffdaff,0xe3fbff,0xd398ff,tilt=18f).apply {
                alpha=if(i==0) 228 else (7-i)*7
            })
            c.drawOval(27f,23f,62f,36f,solid(0xffffff,96))
        }
        "crystal" -> {
            c.drawCircle(50f,50f,44f,ramp(0xe5ffff,0xc0eaff,0x2755a2,0xa6ffff,tilt=27f).apply { alpha=103 })
            c.drawCircle(50f,50f,43f,ramp(0xffffff,0x5bddff,0x1e4294,0xfaffff,tilt=24f).apply {
                style=Paint.Style.STROKE; strokeWidth=3.2f; alpha=198
            })
            c.drawArc(9f,9f,91f,91f,201f,72f,false,ink(0xffffff,2.4f,229))
            c.drawArc(16f,16f,84f,84f,8f,75f,false,ink(0xa8ffff,1.8f,142))
        }
        "toffee" -> {
            val bean=Path().apply {
                moveTo(36f,8f); cubicTo(89f,0f,109f,53f,77f,80f)
                cubicTo(28f,119f,1f,71f,9f,37f); quadTo(14f,13f,36f,8f)
            }
            bean.close()
            c.drawPath(bean,radial(33f,22f,73f,0xf7a4bd,0xe4507b,0xb91d4e,0xa92e56,0xda7094))
            c.drawPath(bean,ink(0xcc4570,1.4f,183))
            c.drawArc(17f,16f,69f,70f,200f,59f,false,ink(0xffe6f4,2.7f,174))
            c.drawArc(18f,17f,86f,84f,44f,66f,false,ink(0xff9cb7,1.8f,180))
        }
        "mercury" -> {
            val drop=Path().apply {
                moveTo(19f,33f); cubicTo(29f,13f,46f,23f,65f,9f)
                cubicTo(83f,-1f,100f,32f,87f,51f); cubicTo(74f,69f,84f,98f,41f,93f)
                cubicTo(7f,89f,1f,55f,19f,33f)
            }
            c.drawPath(drop,ramp(0x1f2737,0xffffff,0xc1dbff,0xffffff,0x6c7788,0x1c1d26,0xffffff,from=16f,to=95f,tilt=15f))
            c.drawPath(drop,ink(0xe2faff,2f,176))
            c.drawArc(15f,26f,78f,84f,161f,91f,false,ink(0xffffff,2.4f,192))
            c.drawCircle(88f,79f,6f,radial(86f,77f,8f,0xffffff,0x3a4659,0xffffff))
        }
    }
}

private fun KeyPainter.handcraft() {
    when(t.controlFinish) {
        "leather" -> {
            c.drawRoundRect(9f,4f,91f,96f,7f,7f,ramp(0x743c1f,0x341506,0x724220,tilt=37f))
            c.save()
            c.clipRect(10f,6f,90f,93f)
            grain(1776,0x16110b,0xf7ba79,.74f,52)
            c.restore()
            c.drawRoundRect(18f,12f,83f,87f,4f,4f,ink(0xe8c08a,1.2f))
            c.drawLine(14f,12f,14f,89f,ink(0x280e01,2.5f))
            repeat(2) {
                for(x in listOf(18f,83f)) {
                    c.drawPath(polygon(x,12f,if(x<50f) x+15 else x-15,12f,x,27f),ramp(0xffecad,0xb8894b))
                }
                c.rotate(180f,50f,50f)
            }
        }
        "album" -> {
            c.rotate(-8f,50f,50f)
            c.drawRect(13f,15f,93f,92f,solid(0x241006,94))
            c.drawRect(10f,11f,90f,88f,solid(0xfff8df))
            c.drawRect(16f,17f,84f,76f,ramp(0xc39a6f,0xffefce,0xcda77e))
            c.drawLine(48f,82f,77f,82f,ink(0x7d5531,1.5f))
            repeat(2) {
                c.drawPath(polygon(8f,9f,28f,9f,8f,29f),solid(0x503320))
                c.rotate(180f,50f,50f)
            }
        }
        "glaze" -> {
            c.drawCircle(50f,50f,46f,radial(34f,29f,68f,0xffffff,0xebeeec,0xb3c2d1,0x465887))
            c.drawCircle(50f,50f,41f,ink(0x153992,2.8f))
            c.drawCircle(50f,50f,30f,ink(0x21428b,1.3f))
            repeat(20) {
                c.drawOval(47f,10f,53f,18f,solid(if(it%2==0) 0x2545a6 else 0x637fc7))
                c.rotate(18f,50f,50f)
            }
            c.drawArc(7f,7f,93f,93f,200f,93f,false,ink(0xffffff,3f,154))
        }
        "cashmere" -> {
            val patch=Path().apply { addRoundRect(5f,12f,95f,88f,18f,18f,Path.Direction.CW) }
            c.save(); c.translate(0f,3f); c.drawPath(patch,solid(0x4b2b21,160)); c.restore()
            c.drawPath(patch,ramp(0x8a5141,0xa76550,0x75463b,tilt=-27f))
            c.clipPath(patch)
            for(i in -18..32) {
                c.drawLine(4f*i,0f,4f*i+46f,100f,ink(0xffe5c4,1.2f,52))
                c.drawLine(4f*i+46f,0f,4f*i,100f,ink(0x38211b,1.1f,80))
            }
            c.drawRoundRect(11f,18f,89f,82f,14f,14f,ink(0xffebc8,1.9f).apply {
                pathEffect=DashPathEffect(floatArrayOf(4f,4f),0f)
            })
        }
    }
}

private fun KeyPainter.basalt() {
    val fracture=polygon(6f,37f,35f,7f,64f,12f,80f,8f,94f,47f,84f,80f,54f,96f,36f,88f,9f,79f)
    c.drawPath(fracture,ramp(0x464145,0x141219,0x2c1814,0x080507,tilt=30f))
    c.drawPath(fracture,ink(0xdd4b12,1.6f))
    c.clipPath(fracture)
    grain(505,0x0e0b0c,0xfffee6,.81f,39)
    val rng=java.util.Random(820)
    repeat(8) {
        val x=40f+rng.nextFloat()*18
        val y=17+rng.nextFloat()*13
        val crack=Path().apply {
            moveTo(35f,0f); lineTo(x,12f); lineTo(x-3,y-3); lineTo(x+7,y+6)
            moveTo(x-3,y-3); lineTo(x-18,y)
        }
        c.drawPath(crack,ink(0xff3100,6f,92))
        c.drawPath(crack,ink(0xff920d,1.7f))
        c.drawLine(x,11f,x-3,y-3,ink(0xffeb8c,.9f))
        c.rotate(43f,50f,50f)
    }
}
