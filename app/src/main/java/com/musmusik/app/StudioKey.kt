package com.musmusik.app

import android.graphics.Path
import kotlin.math.*

/** The ink on a physical key is different from the same symbol printed directly on the scene. */
internal fun KeyPainter.studioPalette(mounted: Boolean, light: Boolean): IntArray? {
    val filled = res == R.drawable.heart_filled
    val fallback = if(light) intArrayOf(0x12171d,0x28303a) else intArrayOf(0xffffff,0xe4f0fb)
    fun onLight(vararg colors: Int) = if(light) colors else fallback
    fun onDark(vararg colors: Int) = if(!light) colors else fallback
    return when(t.controlFinish) {
        "swiss" -> if(mounted) intArrayOf(0xffffff,0xffffff)
            else if(filled) onLight(0xe02d1b,0xe02d1b) else onLight(0x111111,0x111111)
        "matte" -> if(mounted) intArrayOf(0x030303,0x191919) else onDark(0xffffff,0xe8e8e8)
        "letterpress" -> if(mounted || filled) intArrayOf(0x16385c,0x346092,0x16426d)
            else onLight(0x21364f,0x16293d)
        "bauhaus" -> when {
            mounted -> intArrayOf(0xffffff,0xfffaeb)
            filled -> onLight(0xdd2c1f,0xb41f19)
            res==R.drawable.ic_next || res==R.drawable.ic_prev -> onLight(0x123e74,0x0d3866)
            else -> fallback
        }
        "pebble" -> if(mounted) intArrayOf(0xfff8e3,0xe3d7c0) else onLight(0x584936,0x221f19)
        "wood" -> if(mounted) intArrayOf(0xffedb5,0xfffdde,0xd4aa6d)
            else if(filled) onDark(0xeaffb0,0x98dfa7,0x389d74,0x73c195)
            else onDark(0xe4ffdd,0x9fe5b7,0xcbfff0)
        "bubble" -> if(mounted || !light) intArrayOf(0xffffff,0xc0fffe,0x51d5ff,0xa9ffff)
            else fallback
        "sakura" -> if(filled) onLight(0xff7c9a,0xd80c45,0x83062d,0xbd3252)
            else if(mounted) intArrayOf(0x610f33,0xa71b49,0x650e35) else onLight(0x4c1026,0x381622)
        "sandstone" -> if(mounted) intArrayOf(0x461906,0x270f05,0x6a2c15)
            else onDark(0xffe6bd,0xfab963,0xfff4db,0xd9914d)
        "leaf" -> if(mounted) intArrayOf(0xfff8d7,0xe4ffbd) else onDark(0xffffeb,0xcaf894,0x88d79a)
        else -> null
    }
}

internal fun KeyPainter.drawStudioSurface() {
    when(t.controlFinish) {
        "swiss" -> c.drawRect(8f,8f,92f,92f,solid(0xe02d1b))
        "matte" -> c.drawCircle(50f,50f,44f,ramp(0xfafafa,0xe4e4e4,tilt=36f))
        "letterpress" -> paper()
        "bauhaus" -> {
            // Three offset plates share a common registration edge.
            c.drawRect(12f,19f,94f,91f,solid(0x153f72))
            c.drawCircle(73f,27f,21f,solid(0xe9a60a))
            c.drawRect(6f,12f,84f,84f,solid(0xcc2821))
        }
        "pebble" -> riverStone()
        "wood" -> forest()
        "bubble" -> airPocket()
        "sakura" -> blossom()
        "sandstone" -> sediment()
        "leaf" -> botanical()
        else -> drawWorldSurface()
    }
}

internal fun KeyPainter.grain(count: Int, dark: Int, light: Int, roughness: Float, opacity: Int) {
    val rng=java.util.Random(541L)
    repeat(count) {
        c.drawCircle(rng.nextFloat()*100,rng.nextFloat()*100,roughness*(.35f+rng.nextFloat()),
            solid(if(it%2==0) dark else light,opacity))
    }
}

private fun KeyPainter.paper() {
    val plate=Path().apply { addRoundRect(7f,9f,93f,91f,10f,10f,Path.Direction.CW) }
    c.translate(0f,2f)
    c.drawPath(plate,ink(0xffffff,3f))
    c.translate(0f,-2f)
    c.drawPath(plate,ramp(0xd1cbbd,0xf2eee3,0xfffcf6,0xece5d8,tilt=9f))
    c.drawPath(plate,ink(0xa19784,1.3f,180))
    c.clipPath(plate)
    grain(1100,0x725d49,0xffffff,.53f,25)
    c.drawLine(18f,13f,82f,13f,ink(0x756554,1.2f,60))
}

private fun KeyPainter.riverStone() {
    val stone=Path().apply {
        moveTo(4f,56f)
        cubicTo(4f,26f,42f,2f,71f,11f)
        cubicTo(97f,19f,103f,58f,85f,78f)
        cubicTo(63f,101f,4f,93f,4f,56f)
        close()
    }
    c.translate(1f,3f)
    c.drawPath(stone,solid(0x443626,62))
    c.translate(-1f,-3f)
    c.drawPath(stone,radial(33f,21f,77f,0x908679,0x655f57,0x383731,0x191d1b))
    c.clipPath(stone)
    grain(1750,0x1e1a15,0xfff7dc,.64f,49)
    for (i in 0..2) {
        val band=Path().apply {
            moveTo(66f,99f)
            cubicTo(65f+i*4,68f,93f+i*3,40f,54f+i*8,2f)
        }
        c.drawPath(band,ink(0xeee7d2,if(i==1) 1.7f else .62f,92))
    }
}

private fun KeyPainter.forest() {
    val ring = Path().apply {
        moveTo(15f,18f)
        cubicTo(31f,8f,54f,-4f,78f,14f)
        cubicTo(102f,27f,99f,67f,82f,82f)
        cubicTo(52f,108f,18f,91f,8f,69f)
        cubicTo(1f,53f,4f,30f,15f,18f)
        close()
    }
    c.drawPath(ring,ramp(0xdfad75,0x926340,0x382315,0x835434,tilt=14f))
    c.clipPath(ring)
    for (i in 0..15) {
        val ringLine=Path()
        val r=9f+i*3.1f
        for(j in 0..74) {
            val a=j*.08491f
            val radius=r+.95f*sin(5*a+i*.26f)+1.55f*sin(3*a)+.45f*sin(8*a+i)
            val x=44f+radius*cos(a)
            val y=55f+.95f*radius*sin(a)
            if(j==0) ringLine.moveTo(x,y) else ringLine.lineTo(x,y)
        }
        c.drawPath(ringLine,ink(0x391609,if(i%3==0) 1.9f else 1.1f,151))
    }
    c.drawCircle(50f,50f,34f,radial(36f,30f,52f,0x36715c,0x124735,0x052a21,0x427960))
    c.drawCircle(50f,50f,34f,ink(0x150d09,2.1f,203))
    c.drawArc(16f,16f,84f,84f,9f,145f,false,ink(0xf8ce92,1.3f,202))
    grain(600,0x263615,0xbdfdc2,.57f,32)
}

private fun KeyPainter.airPocket() {
    c.drawCircle(50f,50f,46f,radial(49f,46f,49f,0x08203a,0x02385a,0x045c78,0x0a8fbc,0x95f6ff).apply { alpha=193 })
    c.drawCircle(50f,50f,46f,ink(0x9ffbff,1.1f,213))
    c.drawArc(8f,8f,92f,92f,203f,71f,false,ink(0xebffff,2.2f,238))
    c.drawArc(12f,13f,88f,89f,43f,63f,false,ink(0x5dfff5,3.8f,118))
    c.rotate(-33f,50f,50f)
    c.drawOval(34f,11f,62f,17f,solid(0xffffff,202))
    c.drawCircle(69f,17f,2.15f,solid(0xffffff,232))
    c.drawArc(4f,4f,96f,96f,46f,41f,false,ink(0xe9feff,2.4f,218))
}

private fun KeyPainter.blossom() {
    // Scalloped porcelain, with a notch and a fine seam in each petal.
    val flower = Path()
    repeat(5) { i ->
        val a = i * 72f
        val petal=Path().apply {
            moveTo(50f,52f)
            cubicTo(19f,33f,27f,-6f,50f,8f)
            cubicTo(73f,-6f,81f,33f,50f,52f)
            close()
            transform(android.graphics.Matrix().apply { setRotate(a,50f,50f) })
        }
        flower.op(petal,Path.Op.UNION)
    }
    c.translate(0f,2f)
    c.drawPath(flower,ink(0x943452,3f,128))
    c.translate(0f,-2f)
    c.drawPath(flower,radial(42f,37f,59f,0xfffffa,0xfff5f2,0xfac7cf,0xda698d))
    c.drawPath(flower,ink(0xa7274b,1.05f,162))
    repeat(5) {
        c.drawArc(34f,9f,64f,49f,195f,58f,false,ink(0xffffff,2.6f,205))
        c.drawLine(50f,12f,50f,20f,ink(0xd65884,1f,110))
        c.rotate(72f,50f,50f)
    }
}

private fun KeyPainter.sediment() {
    val shard=polygon(5f,56f,17f,26f,59f,6f,87f,18f,97f,61f,74f,89f,36f,94f,9f,82f)
    c.drawPath(shard,ramp(0xffdd9b,0xf5b86d,0xe69d55,0xb96333,tilt=10f))
    c.clipPath(shard)
    for(i in 0 until 16) {
        val y=i*5f
        val layer=Path().apply {
            moveTo(0f,y+14f)
            cubicTo(30f,y-19f,57f,y+37f,102f,y-11f)
        }
        c.drawPath(layer,ink(if(i%2==0) 0x8c370f else 0xffedc4,1f+i%3,90))
    }
    grain(1150,0x792609,0xffeec5,.66f,68)
    c.drawPath(polygon(5f,56f,9f,82f,36f,94f,74f,89f,97f,61f,63f,81f,22f,78f),solid(0x7d2d17,143))
    c.drawPath(shard,ink(0xffd68d,3f,210))
}

private fun KeyPainter.botanical() {
    if(res==R.drawable.ic_prev) c.scale(-1f,1f,50f,50f)
    val leaf=Path().apply {
        moveTo(9f,90f)
        cubicTo(1f,40f,12f,4f,92f,6f)
        cubicTo(98f,76f,68f,99f,9f,90f)
        close()
    }
    c.drawPath(leaf,ramp(0x479455,0x206a3b,0x0b3826,tilt=25f))
    c.drawPath(leaf,ink(0xaff581,1.5f,190))
    c.clipPath(leaf)
    c.drawPath(polygon(8f,90f,92f,6f,105f,82f,42f,107f),solid(0x051b17,69))
    for(i in 0..4) {
        val z=17f+i*15
        c.drawPath(Path().apply {
            moveTo(z,98f-z)
            quadTo(z+3,75f-z,z-7,37f-z)
            moveTo(z,98f-z)
            quadTo(z+23,96f-z,z+53,100f-z)
        },ink(0xc5f397,1.2f,99))
    }
    c.drawLine(6f,94f,92f,6f,ink(0xecffae,1.8f,153))
    c.drawArc(11f,12f,127f,119f,189f,59f,false,ink(0xc2ff99,2.5f,125))
}

/** Details belong inside the actual icon. The transparent centre of an empty heart stays empty. */
internal fun KeyPainter.detailStudioMark(mark: Path) {
    val favorite = res==R.drawable.heart_filled
    when(t.controlFinish) {
        "bubble" -> {
            c.save()
            c.clipPath(mark)
            val line=Path().apply { moveTo(16f,55f); cubicTo(33f,29f,60f,68f,85f,40f) }
            c.drawPath(line,ink(0xffffff,2.4f,239))
            line.lineTo(85f,78f); line.lineTo(16f,78f); line.close()
            c.drawPath(line,solid(0x009ce6,123))
            c.drawArc(27f,29f,44f,49f,181f,69f,false,ink(0xffffff,3f))
            c.drawCircle(58f,56f,3.3f,ink(0xf8ffff,1.35f,232))
            c.drawCircle(51f,61f,1.9f,solid(0xffffff,214))
            c.restore()
            c.drawPath(mark,ink(0xd9ffff,1.45f,232))
        }
        "sakura" -> if (favorite) {
            c.drawArc(27f,30f,46f,48f,190f,73f,false,ink(0xfff7f5,3.2f,229))
            c.drawCircle(44f,31f,1.6f,solid(0xfff7ef))
            c.drawPath(mark,ink(0x8d123a,1.35f))
        }
        "wood","leaf" -> if (favorite) {
            c.save()
            c.clipPath(mark)
            c.drawLine(50f,80f,50f,38f,ink(0x00512f,1.45f,154))
            for(i in 0..2) {
                val y=51f+10*i
                c.drawLine(50f,y,25f,y-17f,ink(0xe1ffc5,1.65f,179))
                c.drawLine(50f,y,76f,y-20f,ink(0xe1ffc5,1.65f,179))
            }
            c.restore()
        }
        "pebble","letterpress" -> {
            c.save()
            c.clipPath(mark)
            c.translate(.8f,1.7f)
            c.drawPath(mark,ink(0x211810,2.8f,106))
            c.restore()
        }
        "bauhaus" -> if (favorite) {
            c.save()
            c.clipPath(mark)
            c.drawCircle(35f,33f,13f,solid(0xffbf22))
            c.drawRect(51f,50f,77f,75f,solid(0x143469))
            c.restore()
        }
    }
}
