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

        fun durationMillis(finish: String) = when (finish) {
            "petals","lamplight","leaf" -> 590L
            "pebble","sakura","wood","bubble" -> 760L
            "swiss","letterpress","bauhaus" -> 260L
            "matte" -> 415L
            "washi","seafoam" -> 470L
            "deco" -> 485L
            "lathe" -> 478L
            "velvet" -> 630L
            "malachite" -> 640L
            "ivory" -> 570L
            "plasma","wash","glaze","pearl","filigree" -> 640L
            "satellite","frost","dash","amber","obsidian","fiber","mercury","horizon","prism","pigment" -> 520L
            "pixel","glitch","bakelite","cement","album" -> 290L
            "marble","sandstone","leather","lead" -> 380L
            "crystal","starlight","toffee" -> 455L
            "tunnel","uv","sign","cad" -> 315L
            "impasto","sumi","noir" -> 430L
            else -> 360L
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
            val primary = view.id == R.id.btnPlay || view.id == R.id.barPlay
            val auxiliary = !primary && side == 0
            val effect = KeyResponse(t,side,if (auxiliary) r*.72f else r)
            val edge = ceil(r * if (auxiliary) 2.4f else 3.3f).toInt()
            effect.setBounds(x-edge,y-edge,x+edge,y+edge)
            host.overlay.add(effect)
            view.addOnAttachStateChangeListener(effect)
            view.setTag(R.id.keyResponse,effect)
            effect.animator.apply {
                val length = durationMillis(t.controlFinish)
                duration = Motion.duration(view.context,t,if (auxiliary) length*2/3 else length)
                interpolator = LinearInterpolator()
                addUpdateListener {
                    if (view.windowVisibility != View.VISIBLE || !view.isShown) it.cancel()
                    else {
                        effect.progress = it.animatedFraction
                        if (effect.hasFinishLight) view.invalidate()
                        effect.invalidateSelf()
                    }
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        host.overlay.remove(effect)
                        view.removeOnAttachStateChangeListener(effect)
                        if (view.getTag(R.id.keyResponse) === effect) {
                            view.setTag(R.id.keyResponse,null)
                            if (effect.hasFinishLight) view.invalidate()
                        }
                    }
                })
                start()
            }
        }
    }

    private val detail = TouchArt()
    val hasFinishLight = TouchArt.lit(theme.controlFinish)
    fun surface(c: Canvas) = detail.light(c,theme,progress,direction)
    private val animator = ValueAnimator.ofFloat(0f,1f)
    override fun onViewDetachedFromWindow(v: View) { animator.cancel() }
    override fun onViewAttachedToWindow(v: View) = Unit
    internal var progress = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val leaf = Path().apply {
        moveTo(0f,-9f); cubicTo(8f,-4f,6f,3f,0f,9f); cubicTo(-6f,2f,-4f,-5f,0f,-9f)
    }
    private val arc = RectF()
    private val stroke = Path()
    private val blossom = Path().apply {
        moveTo(0f,9f)
        cubicTo(-12f,-1f,-6f,-13f,0f,-6f)
        cubicTo(7f,-13f,11f,1f,0f,9f)
    }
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
            "swiss" -> {
                val x = 43f+10f*travel
                val y = 44f-17f*u
                val color = brush(theme.accent,.94f,2.7f)
                color.strokeCap = Paint.Cap.BUTT
                c.drawLine(x,-y,x,y,color)
                c.drawLine(-x,-y,-x,y,color)
                color.strokeCap = Paint.Cap.ROUND
            }
            "matte" -> {
                val r = 32f+travel*34f
                c.drawCircle(drift*.4f,0f,r,brush(theme.textPrimary,.72f,2.2f-u))
                c.drawCircle(drift*.4f,0f,r+9,brush(theme.textSecondary,.53f,1f))
            }
            "letterpress" -> {
                c.drawRoundRect(-42f,-40f,42f,40f,10f,10f,brush(0x714f31,.26f,5f))
                c.drawLine(-30f,38f,30f,38f,brush(0xffffff,.91f,2.3f))
                c.drawLine(-30f,-39f,30f,-39f,brush(0x513a2b,.54f,2.3f))
            }
            "bauhaus" -> {
                c.translate(drift*.35f,0f)
                val d = travel*19f
                c.drawCircle(30f+d,-33f-d,9f,brush(0xf4af13))
                c.drawRect(-49f-d,25f,-37f-d,42f,brush(0x173d72))
                c.drawLine(-39f,43f+d,16f,43f+d,brush(0xd52a20,.98f,4f))
            }
            "pebble" -> {
                val r = 43f+travel*43f
                for(i in 0..1) {
                    val q = r-i*11f
                    c.drawOval(-q,31f-q*.25f,q,31f+q*.25f,brush(0x70553b,.46f,1.3f))
                    c.drawOval(-q,32f-q*.25f,q,32f+q*.25f,brush(0xfffae6,.71f,1.2f))
                }
                for(i in 0..18) {
                    val x = (i-9)*r*.096f+drift*.28f
                    val y = 24f-(54f+(i*17%40))*u+128f*u*u
                    c.drawCircle(x,y,.9f+i%2*.63f,brush(0x78542e,.8f))
                }
            }
            "bubble" -> {
                // Small pockets of air accelerate upwards with a slight lateral drift.
                val r = 37f+62f*travel
                c.drawCircle(drift*.3f,0f,r,brush(0x72f4fe,.51f,1.65f))
                c.drawCircle(drift*.3f,0f,r-6,brush(0x7ad4fa,.28f,2f))
                for(i in 0..7) {
                    val sign = if(i%2==0) 1f else -1f
                    val x = sign*(28f+i*3f+9*sin(i*1.6f+u*6f))+drift*.63f
                    val y = 16f-(i*17%49)-(55f+i%3*12)*u-43*u*u
                    val size = (2.7f+i%3*2f)*(1f+.24f*travel)
                    c.drawCircle(x,y,size,brush(0x147dae,.43f))
                    c.drawCircle(x,y,size,brush(0x80eaff,.9f,1.25f))
                    c.drawCircle(x-size*.32f,y-size*.5f,size*.31f,brush(0xe5ffff))
                }
            }
            "wood","sakura" -> {
                val pink = theme.controlFinish=="sakura"
                for(i in 0..5) {
                    val phase = i*2.39f
                    val x = (if(i%2==0) 1 else -1)*(35f+4f*i)+15f*sin(u*5+phase)+drift
                    val y = -63f+6f*(i%4)+(if(pink) 109f else 122f)*u*u + 17f*sin(phase+u*3)
                    c.save()
                    c.translate(x,y)
                    c.rotate(i*47f+127f*u+26f*cos(phase+u*5))
                    c.scale(.50f+.59f*abs(sin(phase+u*5)),if(pink) 1f else 1.24f)
                    if(pink) {
                        c.drawPath(blossom,brush(if(i%2==0) 0xf782a6 else 0xffc5d3))
                        c.drawPath(blossom,brush(0xbb264f,.80f,.95f))
                    } else {
                        c.drawPath(leaf,brush(if(i%2==0) 0x92d065 else 0xb8e798))
                        c.drawLine(0f,-5f,0f,10f,brush(0x276241,.92f,1.25f))
                    }
                    c.restore()
                }
            }
            "sandstone" -> {
                for(i in 0..31) {
                    val x = -52f+i*3.2f+drift+33f*u
                    val y = 24f+9f*sin(i*.36f+u*4)-(60+i*17%91)*u+130f*u*u
                    c.drawCircle(x,y,1f+i%4*.43f,brush(if(i%3==0) 0xe99345 else 0xffde9c))
                }
            }
            "leaf" -> for(side in -1..1 step 2) {
                c.save()
                c.scale(side.toFloat(),1f)
                val bend = 43f+travel*22f
                val tip = 19f-travel*74f
                stroke.rewind()
                stroke.moveTo(20f,37f)
                stroke.quadTo(bend+4f,42f,bend,tip)
                c.drawPath(stroke,brush(0xa6ec86,.98f,1.8f))
                c.translate(bend,tip)
                for(j in -1..1 step 2) {
                    c.save()
                    c.rotate(j*travel*53f)
                    c.translate(0f,-7f)
                    c.scale(travel*1.58f,1.28f)
                    c.drawPath(leaf,brush(if(j>0) 0x64d891 else 0xd5f890))
                    c.restore()
                }
                c.restore()
            }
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
            else -> detail.paint(c,theme,u,power,drift)
        }
        c.restore()
    }
}
