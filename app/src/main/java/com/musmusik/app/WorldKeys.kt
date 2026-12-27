package com.musmusik.app

import android.graphics.*
import kotlin.math.*

/** The transport may be a physical object, light cast on the scene or just a free symbol.
 * Drawings use the same local coordinates in the player, the mini-player and the catalogue. */
internal fun KeyPainter.worldPalette(mounted:Boolean, light:Boolean):IntArray? {
    val filled = res==R.drawable.heart_filled
    val deep = intArrayOf(0x182338,0x101421)
    val milk = intArrayOf(0xfff8df,0xfffcf8)
    val warm = intArrayOf(0xffe6be,0xfffcda,0xe29d4e,0xffe59d)
    val silver = intArrayOf(0xf5ffff,0xc0d6ed,0xffffff,0x899fbe)
    val cobalt = intArrayOf(0x153687,0x204db9,0x09245e)
    fun paper(vararg inks:Int) = if(light) inks else milk
    fun night(vararg inks:Int) = if(!light) inks else deep
    return when(t.controlFinish) {
        "plasma" -> night(0xa6fdff,0xe3edff,0xffabfa,0xff8181)
        "satellite" -> if(mounted || !light) silver else deep
        "starlight" -> night(0xdbf8ff,0xffffff)
        "frost" -> night(0xafffe2,0x70ffde,0xc9ffff,0xc2a2ff)
        "impasto" -> if(mounted) milk else night(0xfff5e3,0xffca7c,0xffefa8)
        "wash" -> if(mounted) deep else paper(0x073159,0x3c5172,0x114e65)
        "sumi" -> if(mounted) milk else if(filled) paper(0xbd2518,0x8e1215) else paper(0x181413,0x34201d)
        "lead" -> if(mounted) milk else night(0xfff69d,0x7dffed,0x41b6f9,0xffd697)
        "marble" -> if(mounted) deep else paper(0x654522,0x977342,0x55391c)
        "cement" -> if(mounted) intArrayOf(0x070806,0x282620) else if(light) deep else milk
        "cad" -> night(0xfffdfb,0x92eaff)
        "filigree" -> if(mounted || !light) intArrayOf(0xfff2d6,0xc59cff,0xe9efff) else deep
        "patina" -> if(mounted) intArrayOf(0x30200f,0x49301a) else if(light) deep else warm
        "dash" -> if(mounted) deep else night(0x98faff,0xffefff,0xfd70c9,0xffe1e9)
        "bakelite" -> if(mounted) intArrayOf(0xfff2cd,0xdddfd8) else if(light) deep else silver
        "pixel" -> when {
            mounted || light -> deep
            filled -> intArrayOf(0xff6f9c,0xff6f9c)
            res==R.drawable.ic_next -> intArrayOf(0x77ffcd,0x77ffcd)
            else -> intArrayOf(0xffefd6,0xffefd6)
        }
        "tunnel" -> night(0xffffff,0xb7edff,0xffdbff)
        "fiber" -> night(0xf5ffb5,0xc4ff4a,0x80e327)
        "uv" -> night(0xeed6ff,0xe8c5ff,0xba94ff)
        "sign" -> if(mounted) milk else night(0xffead9,0xff8291,0xffac86)
        "noir" -> night(0xffffff,0xeaeae9)
        "amber" -> if(mounted) intArrayOf(0x722608,0x601407) else night(0xfffece,0xffb359,0xffebc0)
        "pearl" -> if(mounted) intArrayOf(0x49307c,0x372446) else night(0xffffff,0xffdfff,0xc8f2ff)
        "horizon" -> night(0xffffff,0xaeeced)
        "crystal" -> if(mounted) milk else night(0xf8fdff,0xaff8ff,0xffffff)
        "prism" -> if(mounted) deep else night(0xffc9ff,0x99fcff,0xffffff,0xffaaed)
        "toffee" -> if(mounted) milk else paper(0x860843,0xef276a,0xa10130,0x6e0729)
        "pigment" -> if(mounted) intArrayOf(0x112877,0x112877) else if(light) deep else milk
        "leather" -> if(mounted || !light) warm else deep
        "album" -> if(mounted || light) intArrayOf(0x653c18,0x341e14) else warm
        "glaze" -> if(mounted || light) cobalt else milk
        "cashmere" -> if(mounted) milk else paper(0x693829,0x742f20,0x482522)
        "mercury" -> if(mounted) deep else if(light) deep else silver
        "obsidian" -> if(light && !mounted) deep else intArrayOf(0xffef99,0xffb820,0xfffdbc,0xff6713,0xffbe24)
        "glitch" -> night(0xffffff,0xdbfbff)
        else -> null
    }
}

internal fun KeyPainter.pixelMark(mark:Path) {
    if(res==R.drawable.ic_prev) c.scale(-1f,1f,50f,50f)
    when(res) {
        R.drawable.heart_empty, R.drawable.heart_filled -> mark.set(polygon(
            20f,32f,26f,32f,26f,26f,44f,26f,44f,32f,56f,32f,56f,26f,74f,26f,
            74f,32f,80f,32f,80f,50f,74f,50f,74f,56f,68f,56f,68f,62f,62f,62f,
            62f,68f,56f,68f,56f,74f,44f,74f,44f,68f,38f,68f,38f,62f,32f,62f,
            32f,56f,26f,56f,26f,50f,20f,50f))
        R.drawable.ic_pause -> for(x in listOf(32f,56f)) mark.addRect(x,29f,x+12f,71f,Path.Direction.CW)
        else -> {
            val skip=res!=R.drawable.ic_play
            val x=if(skip) 26f else 35f
            for(i in -3..3) mark.addRect(x,47f+i*6,x+36f-9f*abs(i),53f+i*6,Path.Direction.CW)
            if(skip) mark.addRect(67f,29f,76f,71f,Path.Direction.CW)
        }
    }
}

internal fun KeyPainter.halo(x:Float,y:Float,r:Float,rgb:Int,alpha:Int) {
    val center = (alpha shl 24) or (rgb and 0xffffff)
    c.drawCircle(x,y,r,solid(0xffffff).apply {
        shader=RadialGradient(x,y,r,center,rgb and 0xffffff,Shader.TileMode.CLAMP)
    })
}

internal fun KeyPainter.worldEdge(mark:Path,outline:Boolean) {
    when(t.controlFinish) {
        "starlight","plasma","frost","uv","tunnel","fiber","obsidian" -> {
            val color=when(t.controlFinish) {
                "uv" -> 0x9a27ff
                "tunnel" -> 0xf909ef
                "fiber" -> 0xaaff0d
                "obsidian" -> 0xff4205
                else -> 0x3adcff
            }
            for(i in 3 downTo 1) c.drawPath(mark,ink(color,3f+i*if(outline) 2f else 3.5f,61-14*i))
        }
        "glitch" -> {
            c.save()
            c.translate(-3f,1f)
            c.drawPath(mark,if(outline) ink(0xff2259,5f) else solid(0xff2259))
            c.translate(6f,-2f)
            c.drawPath(mark,if(outline) ink(0x00eeff,5f) else solid(0x00eeff))
            c.restore()
        }
        "cement","album","sumi" -> if(!outline) c.drawPath(mark,ink(0xffffff,2f,79))
    }
}

internal fun KeyPainter.worldDetail(mark:Path) {
    when(t.controlFinish) {
        "starlight","cad" -> {
            val measure=PathMeasure(mark,true)
            val pos=FloatArray(2)
            val stars=t.controlFinish=="starlight"
            do {
                val n=max(3,(measure.length/21).toInt())
                for(i in 0 until n) {
                    measure.getPosTan(i*measure.length/n,pos,null)
                    if(stars) c.drawCircle(pos[0],pos[1],2.65f,solid(0xfff4bf))
                    else c.drawRect(pos[0]-1.7f,pos[1]-1.7f,pos[0]+1.7f,pos[1]+1.7f,solid(0x5ef7ff))
                }
            } while(measure.nextContour())
        }
        "impasto","sumi","wash","glaze","cashmere","prism","lead","marble","obsidian","frost","fiber","mercury" -> {
            c.save()
            c.clipPath(mark)
            when(t.controlFinish) {
                "prism","lead" -> for(i in 0..5) {
                    val left=14f+11*i
                    c.drawPath(polygon(51f,53f,left,21f,left+11,21f),solid(if(i%2==0) 0x69edff else 0xff77bc,116))
                    c.drawLine(51f,53f,left,77f,ink(0x27112a,1.3f,110))
                }
                "marble","obsidian" -> {
                    c.drawPath(polygon(18f,65f,39f,43f,43f,47f,59f,32f,52f,47f,43f,50f),
                        solid(if(t.controlFinish=="marble") 0xe7ca94 else 0xff4702,208))
                    c.drawLine(42f,47f,53f,69f,ink(0xffedcd,1.9f,180))
                }
                "wash","glaze","mercury" -> {
                    c.drawOval(18f,23f,69f,42f,solid(0xffffff,74))
                    c.drawArc(26f,35f,74f,71f,26f,101f,false,ink(0x93d4ff,2f,112))
                }
                else -> for(i in 0..13) {
                    val x=11f+5*i
                    c.drawLine(x,21f,x+20f,78f,ink(if(i%2==0) 0xffffff else 0x12091a,1.6f,55))
                }
            }
            c.restore()
        }
    }
}
