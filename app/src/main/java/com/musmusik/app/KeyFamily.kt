package com.musmusik.app

import android.graphics.Color
import android.graphics.DashPathEffect
import com.musmusik.app.ThemeUi.blend

/**
 * Material vocabulary for the two navigation keys. A secondary control is not
 * a miniature copy of Play: its glyph is the action, the contour only a quiet
 * piece of the surrounding world. Utilities remain unboxed.
 */
internal fun KeyPainter.family(selected: Boolean, skip: Boolean): IntArray? {
    if (!skip) return null
    val finish = Atelier.profile(t.controlFinish) ?: return null
    val customShape = Atelier.defaultShape(t.controlFinish) != t.buttonShape
    val rim = ThemeUi.readable(blend(t.textPrimary, t.accent, .62f), t.background, 3.0)
    val faint = blend(t.background, t.textPrimary, .09f)
    val mirror = res == R.drawable.ic_prev
    c.save()
    if (mirror) c.scale(-1f, 1f, 50f, 50f)
    if (customShape) {
        // A user-selected silhouette is independent from the material.
        val radius = when(t.buttonShape) {
            "square" -> 3f
            "circle" -> 38f
            else -> 18f * t.cornerScale
        }
        c.drawRoundRect(12f,12f,88f,88f,radius,radius,solid(faint,136))
        c.drawRoundRect(12f,12f,88f,88f,radius,radius,ink(rim,1.3f,150))
    } else when (finish.cap) {
        // Real hardware: a quiet rectangular key, not another jewel.
        Cap.SWITCH, Cap.DECK -> {
            c.drawRoundRect(11f,14f,89f,86f,7f,7f,solid(faint,165))
            c.drawRoundRect(11f,14f,89f,86f,7f,7f,ink(rim,1.7f,150))
            c.drawLine(23f,79f,77f,79f,ink(rim,1.3f,105))
        }
        Cap.FACET, Cap.ARCH -> {
            c.drawLine(14f,31f,14f,19f,ink(rim,1.9f,170))
            c.drawLine(14f,19f,31f,19f,ink(rim,1.9f,170))
            c.drawLine(69f,81f,86f,81f,ink(rim,1.9f,170))
            c.drawLine(86f,81f,86f,69f,ink(rim,1.9f,170))
        }
        Cap.LENS, Cap.ORBIT, Cap.RECORD, Cap.STONE -> {
            c.drawArc(12f,12f,88f,88f,207f,49f,false,ink(rim,1.8f,170))
            c.drawArc(12f,12f,88f,88f,27f,49f,false,ink(rim,1.8f,130))
        }
        Cap.LEAF, Cap.GRAIN -> {
            c.drawLine(19f,79f,76f,79f,ink(rim,1.5f,160))
            c.drawOval(68f,73f,83f,78f,solid(rim,150))
        }
        Cap.PATCH, Cap.VELVET -> {
            val seam = ink(rim,1.6f,158)
            seam.pathEffect = DashPathEffect(floatArrayOf(4f,4f),0f)
            c.drawLine(17f,81f,83f,81f,seam)
            seam.pathEffect = null
        }
        Cap.NEON, Cap.PIXEL, Cap.COAL -> {
            c.drawLine(13f,76f,34f,76f,ink(rim,1.7f,180))
            c.drawLine(66f,24f,87f,24f,ink(rim,1.7f,180))
            if (finish.cap == Cap.PIXEL) {
                c.drawRect(13f,68f,17f,76f,solid(rim,180))
                c.drawRect(83f,24f,87f,32f,solid(rim,180))
            }
        }
        Cap.LACQUER, Cap.DROP, Cap.LAMP -> {
            c.drawArc(13f,13f,87f,87f,54f,72f,false,ink(rim,1.6f,170))
        }
        // In editorial and painterly worlds the surrounding art is enough.
        Cap.TYPE, Cap.FOLD, Cap.DAUB -> Unit
    }
    c.restore()
    return null
}
