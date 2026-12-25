package com.musmusik.app.extensions.animation

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.res.Resources
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.AnticipateInterpolator
import android.view.animation.AnticipateOvershootInterpolator
import android.view.animation.Interpolator
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.SeekBar
import android.widget.TextView
import com.musmusik.app.AppearanceSettings
import com.musmusik.app.AppTheme

/**
 * Extensions for animation styles and systems.
 * Adds new animation styles beyond the existing smooth/minimal/energetic/cinematic/off.
 * These extensions enable the "unified animation system" requirement from the TZ.
 */

/** Extends View with themed animation operations. */
fun View.animateByStyle(style: String, duration: Long = 300L, interpolator: Interpolator? = null): ObjectAnimator {
    val anim = ObjectAnimator.ofFloat(this, "alpha", 0f, 1f)
    when (style) {
        "minimal" -> {
            anim.duration = duration
            anim.interpolator = AccelerateDecelerateInterpolator()
        }
        "smooth" -> {
            anim.duration = duration
            anim.interpolator = AccelerateDecelerateInterpolator()
        }
        "dynamic" -> {
            anim.duration = duration
            anim.interpolator = AnticipateInterpolator()
        }
        "cinematic" -> {
            anim.duration = duration + 150L
            anim.interpolator = OvershootInterpolator(2f)
        }
        "energetic" -> {
            anim.duration = duration.coerceAtMost(200L)
            anim.interpolator = AnticipateOvershootInterpolator()
        }
        "off" -> {
            anim.duration = 0L
        }
        else -> {
            anim.duration = duration
            anim.interpolator = AccelerateDecelerateInterpolator()
        }
    }
    if (interpolator != null) {
        anim.interpolator = interpolator
    }
    return anim
}

/** Convenience extension: fade in. */
fun View.fadeIn(duration: Long = 300L): ObjectAnimator =
    animateByStyle("minimal", duration)

/** Convenience extension: fade out. */
fun View.fadeOut(duration: Long = 300L): ObjectAnimator =
    ObjectAnimator.ofFloat(this, "alpha", 1f, 0f).apply {
        this.duration = duration
        interpolator = AccelerateDecelerateInterpolator()
    }

/** Convenience extension: slide up. */
fun View.slideUp(distance: Float = 0f, duration: Long = 300L): ObjectAnimator {
    val d = if (distance == 0f) 20f.dp() else distance
    return ObjectAnimator.ofFloat(this, "translationY", d, 0f).apply {
        this.duration = duration
        interpolator = AccelerateDecelerateInterpolator()
    }
}

/** Convenience extension: slide down. */
fun View.slideDown(distance: Float = 0f, duration: Long = 300L): ObjectAnimator {
    val d = if (distance == 0f) 20f.dp() else distance
    return ObjectAnimator.ofFloat(this, "translationY", 0f, d).apply {
        this.duration = duration
        interpolator = AccelerateDecelerateInterpolator()
    }
}

/** Convenience extension: slide left. */
fun View.slideLeft(distance: Float = 0f, duration: Long = 300L): ObjectAnimator {
    val d = if (distance == 0f) 20f.dp() else distance
    return ObjectAnimator.ofFloat(this, "translationX", d, 0f).apply {
        this.duration = duration
        interpolator = AccelerateDecelerateInterpolator()
    }
}

/** Convenience extension: slide right. */
fun View.slideRight(distance: Float = 0f, duration: Long = 300L): ObjectAnimator {
    val d = if (distance == 0f) 20f.dp() else distance
    return ObjectAnimator.ofFloat(this, "translationX", 0f, d).apply {
        this.duration = duration
        interpolator = AccelerateDecelerateInterpolator()
    }
}

/** Convenience extension: scale pop. */
fun View.scalePop(duration: Long = 200L): ObjectAnimator {
    val scaleXAnim = ObjectAnimator.ofFloat(this, "scaleX", 1.2f, 1f).apply {
        this.duration = duration
        interpolator = AnticipateOvershootInterpolator()
    }
    ObjectAnimator.ofFloat(this, "scaleY", 1.2f, 1f).apply {
        this.duration = duration
        interpolator = AnticipateOvershootInterpolator()
        start()
    }
    return scaleXAnim
}

/** Convenience extension: rotate. */
fun View.rotateBy(angle: Float, duration: Long = 300L): ObjectAnimator {
    return ObjectAnimator.ofFloat(this, "rotation", 0f, angle).apply {
        this.duration = duration
        interpolator = AccelerateDecelerateInterpolator()
    }
}

/** Convenience extension: pulse glow. */
fun View.pulseGlow(theme: AppTheme, baseDuration: Long = 2000L): ObjectAnimator {
    return ObjectAnimator.ofFloat(this, View.ALPHA, Color.alpha(theme.accent) / 255f, 0f).apply {
        this.duration = baseDuration
        repeatCount = ObjectAnimator.INFINITE
        repeatMode = ObjectAnimator.REVERSE
        interpolator = LinearInterpolator()
    }
}

/** Convenience extension: color transition. */
fun View.colorTransition(toColor: Int, duration: Long = 300L): ObjectAnimator {
    val fromColor = (background as? ColorDrawable)?.color ?: 0
    return ObjectAnimator.ofArgb(this, "backgroundColor", fromColor, toColor).apply {
        this.duration = duration
    }
}

/** Convenience extension: spring animation. */
fun View.springBy(distance: Float, tension: Float = 2f): ObjectAnimator {
    return ObjectAnimator.ofFloat(this, "translationX", 0f, distance).apply {
        this.duration = 400L
        interpolator = OvershootInterpolator(tension)
    }
}

/** Animation builder for themed component appearances. */
object AnimationBuilder {

    /** Fade in then out sequence. */
    fun sequence(
        views: List<View>,
        fadeDuration: Long = 300L,
        pauseBetween: Long = 100L
    ): Unit = views.forEachIndexed { index, view ->
        view.animateByStyle("minimal", fadeDuration).start()
        if (index < views.size - 1) {
            Thread.sleep(pauseBetween)
        }
    }

    /** Staggered entrance sequence. */
    fun staggeredEntrance(
        views: List<View>,
        baseDuration: Long = 300L,
        staggerAmount: Long = 50L
    ): Unit = views.forEachIndexed { index, view ->
        val delay = index * staggerAmount
        view.animateByStyle("minimal", baseDuration).apply { startDelay = delay }.start()
    }

    /** Bounce entrance. */
    fun bounceEntrance(view: View, duration: Long = 500L): ObjectAnimator {
        return ObjectAnimator.ofFloat(view, "translationY", 40f.dp(), 0f).apply {
            this.duration = duration
            interpolator = OvershootInterpolator(2f)
        }
    }

    /** Card flip effect. */
    fun cardFlip(view: View, reverse: Boolean = false): ObjectAnimator {
        val start = if (reverse) 180f else 0f
        val end = if (reverse) 0f else 180f
        view.cameraDistance = 800f * view.context.resources.displayMetrics.density
        return ObjectAnimator.ofFloat(view, "rotationY", start, end).apply {
            duration = 400L
        }
    }

    /** Text typewriter effect. */
    fun typewriter(textView: TextView, fullText: String, speed: Long = 50L): ObjectAnimator {
        textView.text = ""
        return ObjectAnimator.ofFloat(textView, "alpha", 1f, 1f).apply {
            duration = fullText.length * speed
            repeatCount = 0
            addUpdateListener { anim ->
                val count = (fullText.length * anim.animatedFraction).toInt()
                    .coerceIn(0, fullText.length)
                textView.text = fullText.substring(0, count)
            }
        }
    }

    /** Progress bar animated reveal. */
    fun progressReveal(view: SeekBar, fromProgress: Int, toProgress: Int, duration: Long = 300L): ObjectAnimator {
        return ObjectAnimator.ofInt(view, "progress", fromProgress, toProgress).apply {
            this.duration = duration
            if (view is android.widget.SeekBar) {
                view.isIndeterminate = false
            }
        }
    }
}

/** Convenience extension: dp helper for animations. */
fun Int.dp(): Int = (this * Resources.getSystem().displayMetrics.density).toInt()

/** Convenience extension: sp helper for text sizes in animations. */
fun Int.sp(): Int = (this * Resources.getSystem().displayMetrics.scaledDensity).toInt()

/** Theme-aware animation starter. */
fun View.startThemedAnimation(theme: AppTheme, animation: String, duration: Long = 300L): ObjectAnimator {
    return when (animation) {
        "fade" -> fadeIn(duration).also { it.start() }
        "fade_out" -> fadeOut(duration).also { it.start() }
        "slide_up" -> slideUp(20f.dp(), duration).also { it.start() }
        "slide_down" -> slideDown(20f.dp(), duration).also { it.start() }
        "scale_pop" -> scalePop(duration).also { it.start() }
        "rotate" -> rotateBy(90f, duration).also { it.start() }
        "pulse_glow" -> pulseGlow(theme, duration).also { it.start() }
        "color_transition" -> colorTransition(theme.accent, duration).also { it.start() }
        "spring" -> springBy(20f.dp()).also { it.start() }
        else -> fadeIn(duration).also { it.start() }
    }
}

/** Interpolator extensions for animation styles. */
fun AccelerateDecelerateInterpolator.themed(theme: AppTheme): AccelerateDecelerateInterpolator {
    return AccelerateDecelerateInterpolator()
}

fun OvershootInterpolator.themed(theme: AppTheme, tension: Float = 2.0f): OvershootInterpolator {
    return OvershootInterpolator(tension)
}

fun AnticipateInterpolator.themed(theme: AppTheme): AnticipateInterpolator {
    return AnticipateInterpolator()
}

fun AnticipateOvershootInterpolator.themed(theme: AppTheme): AnticipateOvershootInterpolator {
    return AnticipateOvershootInterpolator()
}

/** Reduce motion compatibility extension. */
fun View.reduceMotionAnimation(theme: AppTheme, normalAnim: ObjectAnimator, reducedMotionAnim: ObjectAnimator): ObjectAnimator {
    val shouldReduce = AppearanceSettings.reduceMotion(context)
    return if (shouldReduce) reducedMotionAnim else normalAnim
}

/** Animation cancellation with themed easing. */
fun View.cancelAndReverse(normal: ObjectAnimator, reduced: ObjectAnimator, theme: AppTheme): Unit {
    val target = if (AppearanceSettings.reduceMotion(context)) reduced else normal
    target.cancel()
    target.reverse()
    target.start()
}

// Helper extension for dp in animations
private fun Float.dp(): Float = (this * Resources.getSystem().displayMetrics.density).coerceAtLeast(1f)
