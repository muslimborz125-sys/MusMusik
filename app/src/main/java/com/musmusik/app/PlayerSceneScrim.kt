package com.musmusik.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View

/**
 * One continuous exposure adjustment behind controls, not little labels drawn
 * as cards over the scenery. No extra bitmap, allocation or animation per frame.
 */
internal class PlayerSceneScrim(context: Context) : View(context) {
    private val ink = Paint()
    private var current: AppTheme? = null

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        isClickable = false
        setWillNotDraw(false)
    }

    fun setTheme(theme: AppTheme) {
        if (current == theme) return
        current = theme
        updateGradient()
    }
    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int) {
        super.onSizeChanged(w,h,oldw,oldh)
        updateGradient()
    }
    private fun updateGradient() {
        val theme = current
        ink.shader = if(theme != null && height > 0) gradient(theme,height.toFloat()) else null
        invalidate()
    }
    override fun onDraw(canvas: Canvas) {
        if (ink.shader != null) canvas.drawRect(0f,0f,width.toFloat(),height.toFloat(),ink)
    }

    companion object {
        fun supports(t: AppTheme): Boolean = !t.isStandard &&
            (t.backgroundStyle.startsWith("scene_") || t.imageUri.isNotEmpty() ||
                t.playerLayout == StudioCollection.IMMERSIVE)

        fun gradient(t: AppTheme, height: Float): LinearGradient? {
            if (!supports(t) || height <= 0f) return null
            val base = t.background
            return LinearGradient(0f,0f,0f,height,
                intArrayOf(ThemeUi.withAlpha(base,106),ThemeUi.withAlpha(base,0),
                    ThemeUi.withAlpha(base,0),ThemeUi.withAlpha(base,36),ThemeUi.withAlpha(base,205)),
                floatArrayOf(0f,.115f,.52f,.68f,1f),Shader.TileMode.CLAMP)
        }

        /** Image-first landscapes retain the scene; small artwork is never a
         *  token stamp unless the user selected the small cover option. */
        fun sideCoverFraction(t: AppTheme, fontScale: Float): Float = when {
            fontScale >= 1.3f -> .33f
            t.playerLayout == AppTheme.LAYOUT_COMPACT -> .34f
            t.backgroundStyle in setOf("scene_a0","scene_d4","scene_e5","scene_e6","scene_e3") -> .37f
            t.backgroundStyle in setOf("silver_lines","scene_g4","scene_e4","scene_e7","scene_d6") -> .43f
            t.playerLayout == StudioCollection.DECK -> .43f
            t.playerLayout == StudioCollection.REACTOR -> .39f
            else -> .40f
        }

        fun radialCoverFraction(t: AppTheme): Float = when (t.controlFinish) {
            "satellite","patina","obsidian","frost","filigree","washi","lead" -> .66f
            else -> .72f
        }
    }
}
