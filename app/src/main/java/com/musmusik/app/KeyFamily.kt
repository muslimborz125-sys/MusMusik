package com.musmusik.app

import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Path
import com.musmusik.app.ThemeUi.blend

/** In the cached 100-unit tile, the cap, recess and glyph have separate contours.
 * The smaller stations leave the centre open, including the inside of a hollow heart. */
internal fun KeyPainter.family(selected: Boolean, skip: Boolean): IntArray? {
    val profile = Atelier.profile(t.controlFinish) ?: return null
    val cap = profile.cap
    val base = profile.base or Color.BLACK
    val edge = profile.rim or Color.BLACK
    val back = res == R.drawable.ic_arrow_back
    val nav = back || res == R.drawable.ic_settings || res == R.drawable.ic_palette || res == R.drawable.ic_queue
    val utility = res == R.drawable.heart_empty || res == R.drawable.heart_filled || res == R.drawable.ic_stop
    val pressed = selected || res == R.drawable.heart_filled
    val solidKey = skip || (!nav && !utility && (pressed || cap !in openKeys))
    val light = ThemeCustomization.luminance(base) > .43
    val highlight = blend(base,Color.WHITE,.36f)
    val shadow = blend(base,Color.BLACK,.36f)
    val contour = Path()
    fun rect(x: Float, y: Float, radius: Float) =
        contour.addRoundRect(x,y,100-x,100-y,radius,radius,Path.Direction.CW)
    c.save()
    if (res == R.drawable.ic_prev || back) c.scale(-1f,1f,50f,50f)
    val scale = when { skip -> 1f; nav -> .96f; utility -> .98f; else -> .88f }
    c.scale(scale,scale,50f,50f)
    when (cap) {
        Cap.LEAF -> {
            contour.moveTo(7f,75f)
            contour.cubicTo(7f,22f,42f,11f,93f,20f)
            contour.cubicTo(86f,83f,61f,94f,7f,75f)
            contour.close()
            if (!skip) { contour.rewind(); contour.addOval(15f,8f,85f,92f,Path.Direction.CW) }
        }
        Cap.FACET -> {
            val cut = if (skip && t.controlFinish == "deco") 17f else 29f
            contour.set(polygon(7f,cut,cut,10f,100-cut,10f,93f,cut,93f,100-cut,100-cut,90f,cut,90f,7f,100-cut))
        }
        Cap.LENS, Cap.STONE -> {
            contour.moveTo(13f,34f)
            contour.cubicTo(25f,5f,76f,if(cap==Cap.LENS) 3f else 18f,90f,40f)
            contour.cubicTo(112f,90f,-13f,110f,13f,34f)
            contour.close()
        }
        Cap.DROP -> rect(9f,15f,32f)
        Cap.RECORD, Cap.ORBIT -> contour.addCircle(50f,50f,39f,Path.Direction.CW)
        Cap.ARCH -> {
            contour.moveTo(14f,86f)
            contour.lineTo(14f,46f)
            if(t.controlFinish=="filigree") {
                contour.quadTo(14f,25f,50f,5f)
                contour.quadTo(86f,25f,86f,46f)
            } else contour.arcTo(14f,10f,86f,82f,180f,180f,false)
            contour.lineTo(86f,86f)
            contour.close()
        }
        Cap.FOLD -> contour.set(polygon(10f,13f,71f,13f,90f,32f,90f,87f,10f,87f))
        Cap.NEON -> contour.set(polygon(6f,71f,18f,16f,94f,16f,82f,84f,6f,84f))
        Cap.PIXEL -> contour.set(polygon(10f,23f,22f,23f,22f,12f,78f,12f,78f,23f,90f,23f,
            90f,77f,78f,77f,78f,88f,22f,88f,22f,77f,10f,77f))
        Cap.DAUB -> for (i in 0..10) {
            val x=9f+i*7.4f
            contour.addRect(x,18f-i*.7f-(i*7%5),x+7.5f,88f-i*.7f+(i*3%5),Path.Direction.CW)
        }
        Cap.TYPE, Cap.DECK -> rect(9f,14f,if (cap==Cap.TYPE) 0f else 6f)
        Cap.GRAIN, Cap.PATCH -> rect(9f,14f,15f)
        Cap.VELVET, Cap.LAMP -> rect(if(skip) 6f else 13f,if(skip) 17f else 7f,26f)
        Cap.LACQUER -> if (skip) {
            contour.moveTo(12f,19f)
            contour.cubicTo(53f,13f,91f,20f,91f,50f)
            contour.cubicTo(91f,80f,53f,87f,12f,81f)
            contour.quadTo(4f,50f,12f,19f)
            contour.close()
        } else {
            c.rotate(if (utility) 7f else -6f,50f,50f)
            rect(12f,12f,12f)
        }
        Cap.COAL -> contour.set(polygon(8f,29f,29f,12f,70f,17f,93f,39f,84f,76f,60f,87f,18f,79f))
        Cap.SWITCH -> rect(if(skip) 6f else 10f, if(skip) 18f else 16f, if(skip) 15f else 30f)
    }
    if (solidKey) {
        c.save()
        c.translate(0f,4f)
        c.drawPath(contour,solid(shadow,220))
        c.restore()
        c.drawPath(contour,ink(0x100b12,6f,103))
        val enamel = when (cap) {
            Cap.TYPE -> solid(base)
            Cap.LENS -> radial(32f,17f,73f,edge,base,shadow,base,edge).apply { alpha=205 }
            Cap.NEON -> solid(base,214)
            else -> ramp(highlight,base,shadow,base,tilt=14f,from=13f,to=88f)
        }
        c.drawPath(contour,enamel)
        c.save()
        c.clipPath(contour)
        when (cap) {
            Cap.FACET -> {
                c.drawPath(polygon(5f,8f,64f,8f,21f,33f,6f,62f),solid(edge,111))
                c.drawPath(polygon(46f,94f,87f,66f,88f,95f),solid(edge,92))
                c.scale(.83f,.83f,50f,50f)
                c.drawPath(contour,ink(edge,1.8f,172))
                if (t.controlFinish=="malachite") for(i in 0..3)
                    c.drawArc(9f+i*4,-29f,109f,77f+i*6,110f,97f,false,ink(edge,2f,94))
            }
            Cap.LENS, Cap.DROP -> {
                c.drawOval(19f,19f,79f,45f,solid(0xffffff,54))
                c.drawArc(14f,16f,88f,81f,204f,80f,false,ink(0xffffff,3.8f,220))
                c.drawArc(11f,10f,90f,76f,38f,55f,false,ink(edge,3f))
                if (cap == Cap.LENS) c.drawCircle(78f,49f,4f,ink(0xffffff,1.7f,196))
                if (t.controlFinish=="glaze") for (i in 0..4)
                    c.drawOval(15f+i*15,66f,24f+i*15,81f,ink(edge,2f))
            }
            Cap.PATCH, Cap.VELVET -> {
                for(i in 0..25) c.drawLine(-20f+i*5,0f,9f+i*5,100f,ink(edge,1.3f,46))
                c.scale(.85f,.81f,50f,50f)
                val seam=ink(edge,2.4f)
                if (cap==Cap.PATCH) seam.pathEffect=DashPathEffect(floatArrayOf(5f,4f),0f)
                c.drawPath(contour,seam)
                seam.pathEffect=null
            }
            Cap.GRAIN, Cap.LEAF -> {
                for (i in 0..4) {
                    if(cap==Cap.LEAF) c.drawLine(18f+i*14,71f-i*7,33f+i*14,77f-i*5,ink(edge,1.8f,152))
                    else c.drawArc(-6f,18f+12*i,111f,43f+10*i,104f,139f,false,ink(edge,2f,86))
                }
                c.drawArc(-98f,11f,98f,92f,6f,85f,false,ink(edge,2.7f))
            }
            Cap.ARCH, Cap.LAMP -> {
                if(cap==Cap.ARCH) for(i in 0..2) c.drawLine(18f+i*3,20f,18f+i*3,88f,ink(edge,1.3f,166))
                else for(i in 0..4) c.drawLine(5f,21f+i*14,95f,21f+i*14,ink(edge,2f,98))
                c.drawLine(0f,79f,100f,79f,ink(edge,4f))
                c.drawLine(6f,21f,94f,21f,ink(edge,2f))
            }
            Cap.DECK, Cap.TYPE, Cap.PIXEL -> {
                c.drawRect(5f,74f,97f,90f,solid(0,115))
                c.drawRect(10f,14f,if(cap==Cap.TYPE) 28f else 90f,20f,solid(edge))
                if (cap==Cap.DECK) for(i in 0..7) c.drawRect(14f+i*10,74f,18f+i*10,79f,solid(edge,160))
            }
            Cap.FOLD -> {
                c.drawPath(polygon(70f,12f,70f,32f,91f,32f),solid(edge,214))
                c.drawLine(19f,16f,19f,90f,ink(edge,2f,140))
            }
            Cap.STONE, Cap.DAUB -> for(i in 0..115) {
                val x=i*31%97f
                val y=i*43%87f
                c.drawLine(x,y,x+if(cap==Cap.STONE) 0f else 30f,y-2f,ink(edge,1.6f,62))
            }
            Cap.NEON -> {
                c.drawLine(11f,24f,52f,24f,ink(edge,3.5f))
                c.drawLine(48f,76f,85f,76f,ink(t.accentSecondary,3.5f))
            }
            Cap.ORBIT, Cap.RECORD -> {
                for(i in 0..2) c.drawArc(14f+i*3,14f+i*3,86f-i*3,86f-i*3,20f,
                    if (cap==Cap.ORBIT) 108f+i*56 else 360f,false,ink(edge,1.4f,173))
                if(cap==Cap.ORBIT) c.drawCircle(74f,25f,4.2f,solid(edge))
            }
            Cap.LACQUER -> {
                c.drawArc(6f,22f,82f,70f,220f,78f,false,ink(0xffddd6,3f,209))
                for(i in 0..2) c.drawCircle(72f+i*5,68f-i*4,1.9f,solid(edge))
            }
            Cap.COAL -> {
                c.drawPath(polygon(4f,11f,62f,13f,20f,38f),solid(edge,118))
                c.drawPath(polygon(69f,89f,95f,39f,72f,64f),solid(0xf45212,193))
                c.drawLine(18f,76f,30f,64f,ink(edge,1.6f))
                c.drawLine(30f,64f,28f,55f,ink(0xfa4312,1.3f))
                for(i in 0..74) c.drawCircle(i*31%93f,i*47%89f,1f,solid(edge,60))
            }
            Cap.SWITCH -> {
                c.drawRect(0f,0f,100f,100f,ramp(0x586371,0xffffff,base,0x8496ab,0xe3eaf2,tilt=4f))
                for(i in 18..82 step 3) c.drawLine(0f,i.toFloat(),100f,i.toFloat(),ink(0x26354b,.7f,53))
                if (skip) for (i in 0..2) c.drawLine(13f+4*i,39f,13f+4*i,61f,ink(0x212830,1.9f,149))
                else c.drawCircle(50f,23f,4f,solid(if (pressed) 0xf25f19 else 0x384459))
            }
        }
        c.restore()
        if (cap != Cap.DAUB && cap != Cap.TYPE)
            c.drawPath(contour,ink(edge,if(skip) 2.4f else 1.8f,221))
    } else {
        // An open setting around utility glyphs keeps the hierarchy below the transport.
        val rim = ThemeUi.readable(edge,t.background,2.4)
        val weight = if(pressed) 4.2f else 2.5f
        if (!nav && cap !in openKeys) c.drawPath(contour,ink(rim,weight,if(pressed) 225 else 134))
        else when (cap) {
            Cap.LENS,Cap.RECORD,Cap.STONE,Cap.ORBIT,Cap.DROP,Cap.LEAF,Cap.VELVET ->
                c.drawArc(11f,11f,89f,89f,if(nav) 180f else 36f,82f,false,ink(rim,weight,176))
            Cap.DAUB -> for (i in 0..5) c.drawLine(32f+i*3,83f+i,75f,77f+i,ink(rim,1.5f,96))
            else -> {
                c.drawLine(15f,35f,15f,18f,ink(rim,weight,173))
                c.drawLine(15f,18f,32f,18f,ink(rim,weight,173))
                if (!nav) c.drawLine(64f,82f,85f,82f,ink(rim,weight,180))
            }
        }
    }
    c.restore()
    if (!solidKey) return null
    val ink = if(light) 0x111828 else 0xfff8ee
    return intArrayOf(ink,blend(ink or Color.BLACK,edge,.24f),ink)
}

private val openKeys = setOf(Cap.TYPE, Cap.DAUB, Cap.FOLD, Cap.ORBIT, Cap.NEON, Cap.STONE)
