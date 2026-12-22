package com.musmusik.app.extensions.animation

import com.musmusik.app.AppTheme
import android.animation.ObjectAnimator
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.Animation
import android.view.animation.AnswerAnimation
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.animation.RotateAnimation
import android.viewanimation.ScaleAnimation
import android.viewanimation.TranslateAnimation
import kotlin.runExtensions.isNotBlank

/**
 * Extensions for animation styles and systems.
 * Adds new animation styles beyond the existing smooth/minimal/energetic/cinematic/off.
 * These extensions enable the "unified animation system" requirement from the TZ.
 */

/** Extends View with themed animation operations. */
fun View.animateByStyle(style: String, duration: Long = 300L, interpolator: android.view.animation.Interpolator = null): ObjectAnimator {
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
    return anim
}

/** Convenience extension: fade in. */
fun View.fadeIn(duration: Long = 300L): ObjectAnimator =
    animateByStyle("minimal", duration)

/** Convenience extension: fade out. */
fun View.fadeOut(duration: Long = 300L): ObjectAnimator =
    animateByStyle("minimal", duration).apply { reverse = true }

/** Convenience extension: slide up. */
fun View.slideUp(distance: Float = 0f, duration: Long = 300L): ObjectAnimator {
    val d = if (distance == 0f) dp(20f) else distance
    return ObjectAnimator.ofFloat(this, "translationY", d, 0f).apply {
        duration = duration
        interpolator = AccelerateDecelerateInterpolator()
    }
}

/** Convenience extension: slide down. */
fun View.slideDown(distance: Float = 0f, duration: Long = 300L): ObjectAnimator {
    val d = if (distance == 0f) dp(20f) else distance
    return ObjectAnimator.ofFloat(this, "translationY", 0f, d).apply {
        duration = duration
        interpolator = AccelerateDecelerateInterpolator()
    }
}

/** Convenience extension: slide left. */
fun View.slideLeft(distance: Float = 0f, duration: Long = 300L): ObjectAnimator {
    val d = if (distance == 0f) dp(20f) else distance
    return ObjectAnimator.ofFloat(this, "translationX", d, 0f).apply {
        duration = duration
        interpolator = AccelerateDecelerateInterpolator()
    }
}

/** Convenience extension: slide right. */
fun View.slideRight(distance: Float = 0f, duration: Long = 300L): ObjectAnimator {
    val d = if (distance == 0f) dp(20f) else distance
    return ObjectAnimator.ofFloat(this, "translationX", 0f, d).apply {
        duration = duration
        interpolator = AccelerateDecelerateInterpolator()
    }
}

/** Convenience extension: scale pop. */
fun View.scalePop(duration: Long = 200L): ObjectAnimator {
    return ObjectAnimator.ofFloat(this, "scaleX", 1.2f, 1f).apply {
        duration = duration
        interpolator = AnticipateOvershootInterpolator()
    }.also {
        ObjectAnimator.ofFloat(this, "scaleY", 1.2f, 1f).also { it.duration = duration; it.interpolator = AnticipateOvershootInterpolator(); it.start() }
    }
}

/** Convenience extension: rotate. */
fun View.rotateBy(angle: Float, duration: Long = 300L): ObjectAnimator {
    return ObjectAnimator.ofFloat(this, "rotation", 0f, angle).apply {
        duration = duration
        interpolator = AccelerateDecelerateInterpolator()
    }
}

/** Convenience extension: pulse glow. */
fun View.pulseGlow(theme: AppTheme, baseDuration: Long = 2000L): ObjectAnimator {
    return ObjectAnimator.ofInt(this, "alpha", theme.accent.alpha, 0).apply {
        duration = baseDuration
        repeatCount = ObjectAnimator.INFINITE
        repeatMode = ObjectAnimator.REVERSE
        interpolator = LinearInterpolator()
    }
}

/** Convenience extension: color transition. */
fun View.colorTransition(toColor: Int, duration: Long = 300L): ObjectAnimator {
    return ObjectAnimator.ofInt(this, "backgroundColor", android.graphics.Color.toColor(background as? Int ?: 0), toColor).apply {
        duration = duration
        evaluator = android.animation.TypeEvaluator<Int> { start, end ->
            start.coerceAtMost(end).coerceAtLeast(start) // simple evaluator
        }
    }
}

/** Convenience extension: spring animation. */
fun View.springBy(distance: Float, springConfig: android.animation.SpringForce.SpringConfig = null): ObjectAnimator {
    val config = springConfig ?: android.animation.SpringForce.SpringConfig(150.0, 15.0)
    return ObjectAnimator.ofFloat(this, "translationX", 0f, distance).apply {
        it.force = android.animation.SpringForce()
        it.spring = config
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
        view.animateByStyle("minimal", baseDuration).setStartDelay(delay).start()
    }

    /** Bounce entrance. */
    fun bounceEntrance(view: View, duration: Long = 500L): ObjectAnimator {
        return ObjectAnimator.ofFloat(view, "translationY", dp(40f), 0f).apply {
            duration = duration
            interpolator = OvershootInterpolator(2f)
        }
    }

    /** Card flip effect. */
    fun cardFlip(view: View, reverse: Boolean = false): ObjectAnimator {
        val start = if (reverse) 180f else 0f
        val end = if (reverse) 0f else 180f
        return ObjectAnimator.ofFloat(view, "rotationY", start, end).apply {
            duration = 400L
            perspectiveY = 800f
        }
    }

    /** Text typewriter effect. */
    fun typewriter(textView: TextView, fullText: String, speed: Long = 50L): ObjectAnimator {
        textView.text = ""
        return ObjectAnimator.ofInt(textView, "textLength", 0, fullText.length).apply {
            duration = fullText.length * speed
            repeatCount = 0
            evaluator = android.animation.ObjectAnimator.IntEvaluator()
            updateListener = { textView.text = fullText.substring(0, it.intValue) }
        }
    }

    /** Progress bar animated reveal. */
    fun progressReveal(view: SeekBar, fromProgress: Int, toProgress: Int, duration: Long = 300L): ObjectAnimator {
        return ObjectAnimator.ofInt(view, "progress", fromProgress, toProgress).apply {
            duration = duration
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
        "fade" -> fadeIn(duration).also { start() }
        "fade_out" -> fadeOut(duration).also { start() }
        "slide_up" -> slideUp(dp(20f), duration).also { start() }
        "slide_down" -> slideDown(dp(20f), duration).also { start() }
        "scale_pop" -> scalePop(duration).also { start() }
        "rotate" -> rotateBy(90f, duration).also { start() }
        "pulse_glow" -> pulseGlow(theme, duration).also { start() }
        "color_transition" -> colorTransition(theme.accent, duration).also { start() }
        "spring" -> springBy(dp(20f)).also { start() }
        else -> fadeIn(duration).also { start() }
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
    val shouldReduce = com.musmusik.app.AppearanceSettings.reduceMotion(theme.context)
    return if (shouldReduce) reducedMotionAnim else normalAnim
}

/** Animation cancellation with themed easing. */
fun View.cancelAndReverse(normal: ObjectAnimator, reduced: ObjectAnimator, theme: AppTheme): Unit {
    val target = if (AppearanceSettings.reduceMotion(theme.context)) reversed else normal
    target.cancel()
    target.reverse()
    target.start()
}

// Helper extension for dp in animations
private fun Int.dp(): Float = (this * Resources.getSystem().displayMetrics.density).coerceAtLeast(1f).toFloat()