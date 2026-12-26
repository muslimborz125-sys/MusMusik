package com.musmusik.app

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.widget.ImageButton
import com.musmusik.app.ThemeUi.blend
import com.musmusik.app.ThemeUi.withAlpha
import kotlin.math.roundToInt

/** A single material recipe for the real controls and the mixer's scaled samples. */
internal object Transport {
    fun material(t: AppTheme) = if (t.controlFinish != "auto") t.controlFinish else when (t.playerLayout) {
        StudioCollection.DECK, "cassette" -> "metal"
        StudioCollection.REACTOR -> "neon"
        StudioCollection.STATION, "glass" -> "lens"
        StudioCollection.SLEEVE, "vinyl" -> "vinyl"
        StudioCollection.ORBIT -> "opal"
        else -> "ink"
    }

    fun face(t: AppTheme, primary: Boolean, density: Float): Drawable {
        val finish = material(t)
        if (Atelier.custom(finish)) return MaterialFace(t, primary)
        val ink = if (primary) t.buttonBg else t.surface
        val accent = if (primary) t.accent else t.textPrimary
        fun px(dp: Float) = (dp * density).roundToInt().coerceAtLeast(1)
        fun shape() = GradientDrawable().apply {
            when (t.buttonShape) {
                "circle" -> shape = GradientDrawable.OVAL
                "square" -> cornerRadius = density * 3f * t.cornerScale
                else -> cornerRadius = density * (if (primary) 19f else 13f) * t.cornerScale
            }
        }
        fun light(k: Float) = blend(ink, Color.WHITE, k)
        fun dark(k: Float) = blend(ink, Color.BLACK, k)
        val base = shape()
        val rim = shape()
        var inset = if (primary) 4f else 2f
        base.orientation = GradientDrawable.Orientation.TL_BR
        when (finish) {
            "metal", "brass" -> {
                val warm = finish == "brass"
                val highlight = blend(ink, if (warm) 0xffffe0a1.toInt() else Color.WHITE, if (primary) .57f else .26f)
                base.setColors(intArrayOf(highlight, dark(.18f), light(.14f), ink, dark(.32f)))
                base.orientation = if (warm) GradientDrawable.Orientation.BL_TR else GradientDrawable.Orientation.TOP_BOTTOM
                base.setStroke(px(1f), withAlpha(highlight, 199))
                rim.setStroke(px(if (primary) 1.4f else .7f), withAlpha(if (warm) t.accent else Color.BLACK, 154))
            }
            "lens", "opal" -> {
                val opal = finish == "opal"
                val refraction = blend(ink, t.accentSecondary, if (primary) .35f else .22f)
                base.setColors(intArrayOf(withAlpha(light(.51f), 210),
                    withAlpha(ink, if (primary) 225 else 110), withAlpha(refraction, if (primary) 233 else 80),
                    withAlpha(light(.33f), 192)))
                base.setStroke(px(1f), withAlpha(if (opal) t.accentSecondary else Color.WHITE, 154))
                rim.setStroke(px(.75f), withAlpha(if (opal) t.accent else Color.WHITE, if (primary) 112 else 46))
                inset = if (opal) 4f else 2f
            }
            "enamel" -> {
                base.setColors(intArrayOf(light(.6f), light(.15f), ink, dark(.18f)))
                base.setStroke(px(1f), dark(.12f))
                rim.setStroke(px(1f), withAlpha(Color.WHITE, 165))
            }
            "arcade" -> {
                base.orientation = GradientDrawable.Orientation.TOP_BOTTOM
                base.setColors(intArrayOf(light(.12f), ink, ink, dark(.33f)))
                base.setStroke(px(2f), if (primary) t.textPrimary else t.accentSecondary)
                rim.setStroke(px(1f), withAlpha(t.background, 183))
            }
            "neon" -> {
                base.setColors(if (primary) intArrayOf(ink, blend(ink, t.accentSecondary, .42f))
                    else intArrayOf(withAlpha(t.surface, 152), withAlpha(t.background, 120)))
                base.setStroke(px(1.2f), if (primary) light(.79f) else withAlpha(t.accent, 173))
                rim.setStroke(px(.8f), withAlpha(t.accentSecondary, 146))
                inset = 2.5f
            }
            "thread" -> {
                base.setColor(ink)
                base.setStroke(px(.8f), withAlpha(accent, 80))
                rim.setStroke(px(1.2f), withAlpha(if (primary) t.buttonIcon else t.accent, 154), 3f * density, 3f * density)
                inset = 4f
            }
            "vinyl" -> {
                base.setColor(if (primary) ink else withAlpha(ink, 142))
                base.setStroke(px(1f), withAlpha(accent, 155))
                rim.setStroke(px(1f), withAlpha(if (primary) t.surface else accent, 130))
                inset = 3f
            }
            else -> {
                base.setColor(if (primary) ink else Color.TRANSPARENT)
                return base
            }
        }
        return LayerDrawable(arrayOf(base, rim)).apply {
            val amount = px(inset)
            setLayerInset(1, amount, amount, amount, amount)
        }
    }

    fun apply(button: ImageButton, t: AppTheme, primary: Boolean) {
        if (button.id == R.id.barPlay || button.id == R.id.barPrev || button.id == R.id.barNext) button.isSoundEffectsEnabled = false
        if (button is PlayerButton) {
            button.finish = t.takeIf { KeyArt.supports(it) }
            if (button.finish != null) {
                button.backgroundTintList = null
                button.background = null
                button.elevation = 0f
                return
            }
        }
        val d = button.resources.displayMetrics.density
        if (Atelier.custom(t.controlFinish)) {
            val tint = MaterialFace.symbol(t, primary)
            button.imageTintList = ColorStateList.valueOf(tint)
            button.backgroundTintList = null
            val stone = if (t.controlFinish in listOf("malachite","wood","cement","velvet","sandstone","obsidian"))
                button.id.takeIf { it != -1 } ?: button.contentDescription?.hashCode() ?: 0 else 0
            button.background = RippleDrawable(ColorStateList.valueOf(withAlpha(tint, 53)),
                MaterialFace(t, primary, stone),null)
            button.elevation = 0f
            return
        }
        val face = face(t, primary, d)
        val mask = GradientDrawable().apply {
            setColor(Color.WHITE)
            if (t.buttonShape == "circle") shape = GradientDrawable.OVAL
            else cornerRadius = (if (t.buttonShape == "square") 3f else 15f) * d * t.cornerScale
        }
        val tint = if (primary) ThemeUi.readable(t.buttonIcon, t.buttonBg) else t.textPrimary
        button.imageTintList = ColorStateList.valueOf(tint)
        button.background = RippleDrawable(ColorStateList.valueOf(withAlpha(tint, 75)), face, mask)
        button.elevation = if (material(t) in listOf("metal", "enamel", "arcade")) 2f * d else 0f
    }
}
