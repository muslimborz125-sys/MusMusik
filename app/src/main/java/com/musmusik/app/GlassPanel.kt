package com.musmusik.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.ViewTreeObserver
import android.widget.LinearLayout

/** Refract the existing scene at the edge of the glass, without capturing the window. */
internal class GlassPanel(context: Context, private val source: BackgroundView) :
    LinearLayout(context), ViewTreeObserver.OnScrollChangedListener {
    private val radius = 26f * resources.displayMetrics.density
    private val pane = RectF()
    private val matrix = Matrix()
    private val pos = IntArray(2)
    private val origin = IntArray(2)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var frame: Bitmap? = null
    private var overlay: Drawable? = null
    private var refract = false

    init { setWillNotDraw(false) }

    fun style(t: AppTheme) {
        refract = !AppearanceSettings.effectsOff(context)
        overlay = ThemeUi.lens(t, 26f, open = true)
        if (!refract) releaseShader()
        invalidate()
    }

    private fun releaseShader() {
        frame = null
        paint.shader = null
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        source.sceneFrame.onFrameReady = { invalidate() }
        viewTreeObserver.addOnScrollChangedListener(this)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnScrollChangedListener(this)
        source.sceneFrame.onFrameReady = null
        releaseShader()
        super.onDetachedFromWindow()
    }

    override fun onScrollChanged() { if (refract) invalidate() }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val image = if (refract) source.sceneFrame.currentFrame else null
        if (image != null && !image.isRecycled && source.width > 0 && source.height > 0) {
            if (frame !== image) {
                frame = image
                paint.shader = BitmapShader(image, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            }
            source.getLocationInWindow(origin)
            getLocationInWindow(pos)
            val x = pos[0] - origin[0]
            val y = pos[1] - origin[1]
            val w = width.toFloat()
            val h = height.toFloat()
            // The narrow bevel bends the light more than the centre of the pane.
            // Both samples reuse the bounded background and the same shader.
            for (i in 0..1) {
                val inset = if (i == 0) 0f else radius * .14f
                val zoom = if (i == 0) 1.18f else 1.055f
                matrix.setScale(source.width * zoom / image.width, source.height * zoom / image.height)
                matrix.postTranslate((1 - zoom) * w / 2f - x * zoom, (1 - zoom) * h / 2f - y * zoom)
                paint.shader?.setLocalMatrix(matrix)
                pane.set(inset, inset, w - inset, h - inset)
                val r = radius - inset
                canvas.drawRoundRect(pane, r, r, paint)
            }
        }
        overlay?.let {
            it.setBounds(0, 0, width, height)
            it.draw(canvas)
        }
    }
}
