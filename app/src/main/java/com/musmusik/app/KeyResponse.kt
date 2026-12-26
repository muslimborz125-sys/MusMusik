package com.musmusik.app

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.*
import android.graphics.drawable.Drawable
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.*

/** A short-lived overlay can pass the edge of a key without taking touch events from its neighbours.
 * Each anchor owns at most one response, including when a track changes on a double tap. */
internal class KeyResponse(private val theme: AppTheme, private val direction: Int, private val radius: Float) :
    Drawable(), View.OnAttachStateChangeListener {
    companion object {
        fun stop(view: View) {
            (view.getTag(R.id.keyResponse) as? KeyResponse)?.animator?.cancel()
        }

        fun play(view: View, t: AppTheme) {
            if (!KeyArt.supports(t) || view.width <= 0 || !view.isAttachedToWindow || !view.isShown) return
            if (view !is PlayerButton && view !is android.widget.TextView) return
            stop(view)
            if (t.motionIntensity == 0 || !Motion.enabled(view.context,t)) return
            val side = when(view.id) {
                R.id.btnPrev, R.id.barPrev -> -1
                R.id.btnNext, R.id.barNext -> 1
                else -> 0
            }
            val host = view.rootView.findViewById<View>(android.R.id.content) ?: return
            val position = IntArray(2)
            val root = IntArray(2)
            view.getLocationInWindow(position)
            host.getLocationInWindow(root)
            val x = position[0]-root[0]+view.width/2
            val y = position[1]-root[1]+view.height/2
            val r = min(view.height,view.width)*.5f
            val effect = KeyResponse(t,side,r)
            val edge = ceil(r*3.3f).toInt()
            effect.setBounds(x-edge,y-edge,x+edge,y+edge)
            host.overlay.add(effect)
            view.addOnAttachStateChangeListener(effect)
            view.setTag(R.id.keyResponse,effect)
            val ms = when (t.controlFinish) {
                "petals","lamplight" -> 590L
                "washi","seafoam" -> 470L
                "lathe","velvet" -> 240L
                else -> 360L
            }
            effect.animator.apply {
                duration = Motion.duration(view.context,t,ms)
                interpolator = LinearInterpolator()
                addUpdateListener {
                    if (view.windowVisibility != View.VISIBLE || !view.isShown) it.cancel()
                    else {
                        effect.progress = it.animatedFraction
                        effect.invalidateSelf()
                    }
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        host.overlay.remove(effect)
                        view.removeOnAttachStateChangeListener(effect)
                        if (view.getTag(R.id.keyResponse) === effect) view.setTag(R.id.keyResponse,null)
                    }
                })
                start()
            }
        }
    }

    private val animator = ValueAnimator.ofFloat(0f,1f)
    override fun onViewDetachedFromWindow(v: View) { animator.cancel() }
    override fun onViewAttachedToWindow(v: View) = Unit
    internal var progress = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val leaf = Path().apply {
        moveTo(0f,-9f); cubicTo(8f,-4f,6f,3f,0f,9f); cubicTo(-6f,2f,-4f,-5f,0f,-9f)
    }
    private val arc = RectF()
    private val shine = RadialGradient(0f,0f,1f,0xffffbd5e.toInt(),0x00ff7836,Shader.TileMode.CLAMP)
    private var opacity = 255
    override fun setAlpha(alpha: Int) { opacity = alpha }
    override fun setColorFilter(filter: ColorFilter?) { p.colorFilter = filter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    override fun draw(canvas: Canvas) {
        canvas.save()
        canvas.translate(bounds.exactCenterX(),bounds.exactCenterY())
        paintFrame(canvas)
        canvas.restore()
    }

    internal fun paintFrame(c: Canvas) {
        val u = progress
        val travel = 1f-(1f-u)*(1f-u)
        val power = (sin(PI*u).toFloat() * theme.motionIntensity*.01f).coerceIn(0f,1f)
        if (power <= 0) return
        c.save()
        c.scale(if(direction<0) -radius/50 else radius/50, radius/50)
        val drift = if (direction==0) 0f else 38f * travel
        fun brush(rgb: Int, strength: Float=1f, width: Float=0f) = p.apply {
            shader = null
            color = rgb or Color.BLACK
            alpha = (power*strength*opacity).toInt().coerceIn(0,255)
            style = if(width==0f) Paint.Style.FILL else Paint.Style.STROKE
            strokeWidth = width
        }
        fun pool(size: Float, opacity: Float) {
            c.save()
            c.translate(drift*.65f,0f)
            c.scale(size,size)
            c.drawCircle(0f,0f,1f,brush(0xffffff,opacity).apply { shader = shine })
            c.restore()
        }
        when (theme.controlFinish) {
            "lamplight" -> {
                pool(55f+47f*travel,.50f)
                for(i in 0..3) {
                    val x = -44f+i*28f+sin(u*5f+i)*9f
                    c.drawCircle(x+drift,-29f-(28f+10*i)*u,1.3f+i%2,brush(0xffdb99,.82f))
                }
            }
            "seafoam" -> {
                // Short jets leave the surface and fall back under gravity.
                for (i in 0..11) {
                    val side = if(i%2==0) 1f else -1f
                    val speed = 37f+(i*19%46)
                    val x = side*(27f+speed*u)+drift
                    val y = -8f-(141f+i*17%119)*u+224f*u*u
                    c.save()
                    c.translate(x,y)
                    c.rotate(side*(23f+121f*u))
                    val size = 1.65f+i%4*.63f
                    c.drawOval(-size,-size*1.6f,size,size*1.6f,brush(0x56dfff,.87f))
                    c.drawCircle(-.55f,-size*.53f,size*.61f,brush(0xffffff))
                    c.restore()
                }
                val spread = 29f+44f*travel
                c.drawOval(-spread,22f,spread,29f+18f*u,brush(0xc5faff,.7f,1.8f))
            }
            "petals" -> for(i in 0..5) {
                val angle = (i-2.5f)*.54f
                val reach = 39f+(44f+i%3*13f)*travel
                c.save()
                c.translate(sin(angle)*reach+drift+13f*u, -cos(angle)*reach+41f*u*u)
                c.rotate(53f*i+u*(if(i%2==0) 120f else -165f))
                c.scale(.83f,.72f+.56f*abs(cos(i+u*5f)))
                c.drawPath(leaf,brush(if(i%2==0) 0xffcd28 else 0xffef98))
                c.drawLine(0f,3f,0f,8f,brush(0xde7509,.72f,1.55f))
                c.restore()
            }
            "washi" -> {
                pool(72f,.66f)
                c.translate(drift*.56f,0f)
                for (i in 0..13) {
                    c.rotate(360f/14)
                    val reach = 40f+(24f+i%3*10f)*travel
                    c.drawLine(0f,-reach,0f,-reach+8f*(1-u),brush(if(i%2==0) 0xff7752 else 0xffda83,1f,2f))
                    c.drawCircle(0f,-reach-5f,1.4f,brush(0xffedb5))
                }
            }
            "deco","ivory" -> {
                val pearl = theme.controlFinish=="ivory"
                val x = -44f+88f*u
                val y = -36f+8f*cos(PI.toFloat()*u*2)
                c.translate(x,y)
                c.rotate(22f)
                val col = if (pearl) 0xffffff else 0xffde8a
                c.drawLine(0f,0f,0f,61f,brush(col,if(pearl) .44f else .24f,6f))
                c.drawLine(0f,-11f,0f,14f,brush(col,.97f,2.4f))
                c.drawLine(-9f,0f,9f,0f,brush(col,.94f,2f))
                c.drawCircle(0f,0f,3.8f,brush(0xfffbe6))
            }
            "lathe" -> {
                val start = 164f+u*146f
                arc.set(-36f,-36f,36f,36f)
                c.drawArc(arc,start,56f,false,brush(0xffffff,.86f,4f))
                c.drawArc(arc,start+160f,77f,false,brush(0x293848,.42f,5f))
            }
            "velvet" -> {
                c.translate(drift*.22f,0f)
                c.scale(1f,1-.16f*power)
                arc.set(-40f,-40f,40f,40f)
                c.drawArc(arc,159f,180f,false,brush(0x24020c,.5f,6f))
                c.drawArc(arc,-22f,180f,false,brush(0xffb769,.4f,4f))
            }
            "malachite" -> {
                val x = -32f+70f*u
                val y = 41f-(x+32f)*.55f+4f*sin(u*PI.toFloat())
                c.drawLine(x-14f,y+8f,x,y,brush(0xffda81,.62f,2.4f))
                c.drawCircle(x,y,5.2f,brush(0x91ffc8,.6f))
                c.drawCircle(x,y,2.8f,brush(0xfff9d1))
                c.drawLine(x,y-8f,x,y+8f,brush(0xfff1a2,.82f,1.2f))
            }
        }
        c.restore()
    }
}
