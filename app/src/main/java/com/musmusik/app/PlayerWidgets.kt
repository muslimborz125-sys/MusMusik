package com.musmusik.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Small motion toolkit that respects the user's reduced-motion setting,
 * Android's global animator scale and the active theme's animation character.
 */
object Motion {
    fun enabled(context: Context, theme: AppTheme): Boolean =
        !AppearanceSettings.animationsOff(context, theme) && !AppearanceSettings.effectsOff(context)

    fun duration(context: Context, theme: AppTheme, baseMs: Long): Long {
        if (!enabled(context, theme)) return 0L
        val scale = when (theme.animationStyle) {
            AppTheme.ANIM_MINIMAL -> 0.65f
            AppTheme.ANIM_DYNAMIC -> 1.1f
            AppTheme.ANIM_PULSE -> 1.24f
            AppTheme.ANIM_SPRING -> 1.18f
            AppTheme.ANIM_CINEMATIC -> 1.35f
            AppTheme.ANIM_ENERGETIC -> 0.8f
            else -> 1f
        }
        return (baseMs * scale * 100f / theme.motionSpeed.coerceIn(50, 200)).toLong().coerceAtLeast(1L)
    }

    fun animateIn(view: View, theme: AppTheme, delay: Long = 0L, distanceDp: Float = 16f, trackChange: Boolean = false) {
        val ctx = view.context
        if (!enabled(ctx, theme)) {
            view.animate().cancel()
            view.scaleX = 1f
            view.scaleY = 1f
            view.alpha = 1f
            view.translationX = 0f
            view.translationY = 0f
            return
        }
        val d = ctx.resources.displayMetrics.density
        view.animate().cancel()
        view.alpha = 0f
        val distance = distanceDp * d * (theme.motionIntensity / 100f)
        view.translationX = if (theme.animationStyle == AppTheme.ANIM_DYNAMIC) distance * 1.5f else 0f
        view.translationY = distance * when (theme.animationStyle) {
            AppTheme.ANIM_MINIMAL, AppTheme.ANIM_PULSE, AppTheme.ANIM_DYNAMIC -> 0f
            AppTheme.ANIM_CINEMATIC -> .35f
            AppTheme.ANIM_ENERGETIC -> 1.45f
            else -> 1f
        }
        if (trackChange && theme.animationStyle != AppTheme.ANIM_MINIMAL) {
            when(theme.controlFinish) {
                "patina" -> { view.translationX = -distance*5; view.translationY = 0f }
                "bakelite" -> { view.translationX = 0f; view.translationY = -distance*4 }
                "noir" -> { view.translationX = 0f; view.translationY = distance*2.7f }
                "pearl","uv","plasma","horizon" -> { view.translationX = 0f; view.translationY = 0f }
                "glitch" -> { view.translationX = distance*1.6f; view.translationY = 0f }
            }
        }
        val scale = 1f + theme.motionIntensity * when (theme.animationStyle) {
            AppTheme.ANIM_CINEMATIC -> .00055f
            AppTheme.ANIM_ENERGETIC -> -.0014f
            AppTheme.ANIM_PULSE -> -.001f
            AppTheme.ANIM_SPRING -> -.0006f
            else -> 0f
        }
        view.scaleX = scale
        view.scaleY = scale
        view.animate()
            .alpha(1f)
            .translationX(0f).translationY(0f).scaleX(1f).scaleY(1f)
            .setStartDelay(delay)
            .setDuration(duration(ctx, theme, 420L))
            .setInterpolator(when (theme.animationStyle) {
                AppTheme.ANIM_SPRING -> android.view.animation.OvershootInterpolator(1.3f)
                AppTheme.ANIM_ENERGETIC -> android.view.animation.OvershootInterpolator(.6f)
                AppTheme.ANIM_CINEMATIC -> android.view.animation.AccelerateDecelerateInterpolator()
                else -> DecelerateInterpolator()
            })
            .start()
    }

    fun fade(view: View, theme: AppTheme, show: Boolean) {
        val ctx = view.context
        if (!enabled(ctx, theme)) {
            view.alpha = if (show) 1f else 0f
            return
        }
        view.animate()
            .alpha(if (show) 1f else 0f)
            .setDuration(duration(ctx, theme, 220L))
            .start()
    }

    fun press(view: View, theme: AppTheme) {
        val ctx = view.context
        view.animate().cancel()
        view.scaleX = 1f
        view.scaleY = 1f
        if (!enabled(ctx, theme)) return
        // The highlight follows the local key, the outer motion lives on the window.
        val squash = when(theme.controlFinish) {
            "lathe","deco" -> .00042f
            "malachite" -> .00056f
            "velvet" -> .00142f
            "ivory" -> .00029f
            "mercury", "bubble", "toffee", "crystal", "seafoam", "uv" -> .0016f
            "letterpress", "swiss", "matte", "cad", "cement" -> .00035f
            else -> .0008f
        }
        val spring = squash > .001f
        val stroke = if (squash < .0006f) 48L else 78L
        view.animate()
            .setInterpolator(DecelerateInterpolator())
            .scaleX(1f - (if (squash > .001f) -.0004f else squash) * theme.motionIntensity)
            .scaleY(1f - squash * theme.motionIntensity)
            .setDuration(duration(ctx, theme, stroke))
            .withEndAction {
                view.animate()
                    .setInterpolator(if (spring) android.view.animation.OvershootInterpolator(1.7f) else DecelerateInterpolator())
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(duration(ctx, theme, if(spring) 205L else 105L))
                    .start()
            }
            .start()
    }
}

/** Extracts a usable accent colour from album artwork for dynamic cover themes. */
object CoverPalette {
    fun extract(bitmap: Bitmap?): Int? {
        if (bitmap == null || bitmap.width <= 0 || bitmap.height <= 0) return null
        return try {
            val small = Bitmap.createScaledBitmap(bitmap, 16, 16, true)
            val pixels = IntArray(16 * 16)
            small.getPixels(pixels, 0, 16, 0, 0, 16, 16)
            if (small !== bitmap) small.recycle()
            var bestScore = -1.0
            var best = 0
            var rSum = 0.0; var gSum = 0.0; var bSum = 0.0; var weight = 0.0
            for (p in pixels) {
                val r = Color.red(p); val g = Color.green(p); val b = Color.blue(p)
                val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
                val sat = if (mx == 0) 0.0 else (mx - mn) / mx.toDouble()
                val lum = (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0
                // Prefer vivid mid-tones, avoid near-black/white.
                val score = sat * (0.35 + lum) * (1.0 - kotlin.math.abs(lum - 0.55))
                if (score > 0.04) {
                    rSum += r * score; gSum += g * score; bSum += b * score; weight += score
                }
                if (score > bestScore) { bestScore = score; best = p }
            }
            if (weight > 0.01) {
                val r = (rSum / weight).toInt().coerceIn(0, 255)
                val g = (gSum / weight).toInt().coerceIn(0, 255)
                val b = (bSum / weight).toInt().coerceIn(0, 255)
                Color.rgb(r, g, b)
            } else if (bestScore > 0.0) {
                best
            } else null
        } catch (_: Throwable) {
            null
        }
    }
}

internal val AppTheme.hasDial: Boolean
    get() = progressStyle == AppTheme.PROGRESS_RING || progressStyle == AppTheme.PROGRESS_RING_DUAL

/** Leave space for the corners of square artwork inside a circular timeline. */
internal fun AppTheme.dialCoverFraction(): Float = when (coverStyle) {
    "vinyl", "circle", "hex", "gem", "art_geometric", "art_watercolor" -> .77f
    "cinema", "mask", "art_deco" -> .64f
    else -> .56f
}

/**
 * Interactive progress bar with ten real visual styles, animated thumb and
 * true touch seeking. Wave/spectrum styles use real waveform/FFT data when a
 * visualizer is attached; otherwise they stay calm instead of simulating audio.
 */
class WaveSeekBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    interface OnSeekListener {
        fun onSeek(progress: Int, fromUser: Boolean)
        fun onStartTracking() {}
        fun onStopTracking() {}
    }

    private var theme: AppTheme = defaultTheme()
    private var inputTheme: AppTheme? = null
    private var style: String = AppTheme.PROGRESS_GRADIENT
    private var progressValue: Int = 0
    private var maxValue: Int = 1
    private var playing = false
    private var animateAllowed = true
    private var attached = false
    private var windowVisible = true
    private var dragging = false
    private var timeMs = 0L
    private var listener: OnSeekListener? = null
    private var signalAvailable = false

    fun setSignalAvailable(value: Boolean) {
        if (signalAvailable == value) return
        signalAvailable = value
        updateTicker()
        invalidate()
    }

    private var previousAngle = Float.NaN
    private var swept = 0f
    private var previewPhase: Float? = null

    /** For detached, labelled studio samples only. */
    internal fun showSample(phase: Float) {
        check(!isAttachedToWindow)
        previewPhase = phase
        timeMs = (phase * 1000).toLong()
        for (i in peaks.indices) peaks[i] = .15f + .72f * kotlin.math.abs(sin(i * .49f + phase * 3f) * cos(i * .27f))
        for (i in samples.indices) samples[i] = sin(i * .51f + phase * 5) * cos(i * .16f + phase)
    }
    private val artTrack = ArtTrack()
    private val peaks = FloatArray(36)
    private val samples = FloatArray(64)
    private val painter = Paint(Paint.ANTI_ALIAS_FLAG)
    private var startProgress = 0

    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            if (!attached) return
            timeMs = android.os.SystemClock.uptimeMillis()
            invalidate()
            handler.nextPlayerFrame(this)
        }
    }

    val isDragging: Boolean get() = dragging

    init {
        isClickable = true
        isFocusable = true
        contentDescription = "Прогресс воспроизведения"
    }

    fun setOnSeekListener(l: OnSeekListener?) { listener = l }

    fun setTheme(t: AppTheme) {
        if (inputTheme != t) {
            inputTheme = t
            // Light accent colours still need to stand out on paper and pastel scenes.
            val start = ThemeUi.readable(t.accent, t.background, 3.0)
            val end = ThemeUi.readable(t.accentSecondary, t.background, 3.0)
            val active = ThemeUi.readable(t.playing, t.background, 3.0)
            theme = if (start == t.accent && end == t.accentSecondary && active == t.playing) t
                else t.copy(accent = start, accentSecondary = end, playing = active)
        }
        style = t.progressStyle
        updateTicker()
        invalidate()
    }

    fun setStyle(s: String) {
        style = s
        updateTicker()
        invalidate()
    }

    fun setPlaying(p: Boolean) {
        if (playing == p) return
        playing = p
        updateTicker()
        invalidate()
    }

    fun setAnimateAllowed(allowed: Boolean) {
        animateAllowed = allowed
        updateTicker()
        invalidate()
    }

    fun setMaxDuration(maxMs: Int) {
        val m = maxMs.coerceAtLeast(1)
        if (maxValue != m) {
            maxValue = m
            invalidate()
        }
    }

    fun setProgressMs(ms: Int) {
        if (dragging) return
        val clamped = ms.coerceIn(0, maxValue)
        if (progressValue != clamped) {
            progressValue = clamped
            invalidate()
        }
    }

    fun progress(): Int = progressValue

    private fun updateTicker() {
        val need = attached && windowVisible && visibility == View.VISIBLE && animateAllowed &&
            playing && when (style) {
                in Atelier.animated, AppTheme.PROGRESS_MOVING -> true
                AppTheme.PROGRESS_PULSE, AppTheme.PROGRESS_WAVE,
                AppTheme.PROGRESS_WAVE_ANIMATED, AppTheme.PROGRESS_SPECTRUM,
                AppTheme.PROGRESS_SPECTRUM_RADAR, AppTheme.PROGRESS_BLOCKS_DYNAMIC -> signalAvailable
                else -> false
            }
        handler.removeCallbacks(ticker)
        if (need) {
            timeMs = android.os.SystemClock.uptimeMillis()
            handler.post(ticker)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        attached = true
        updateTicker()
    }

    override fun onDetachedFromWindow() {
        attached = false
        if (dragging) progressValue = startProgress.coerceAtMost(maxValue)
        dragging = false
        handler.removeCallbacks(ticker)
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        windowVisible = visibility == View.VISIBLE
        updateTicker()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        updateTicker()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (isRing()) {
                    val distance = kotlin.math.hypot(event.x - width * .5f, event.y - height * .5f)
                    val radius = ringRadius(width.toFloat(), height.toFloat())
                    if (distance < radius * .4f || kotlin.math.abs(distance - radius) > dp(24f)) return false
                }
                previousAngle = Float.NaN
                dragging = true
                startProgress = progressValue
                parent?.requestDisallowInterceptTouchEvent(true)
                listener?.onStartTracking()
                updateFromTouch(event.x, event.y)
                updateTicker()
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragging) {
                    updateFromTouch(event.x, event.y)
                    return true
                }
            }
            MotionEvent.ACTION_UP -> {
                if (dragging) {
                    updateFromTouch(event.x, event.y)
                    dragging = false
                    parent?.requestDisallowInterceptTouchEvent(false)
                    listener?.onStopTracking()
                    updateTicker()
                    performClick()
                    invalidate()
                    return true
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    progressValue = startProgress.coerceAtMost(maxValue)
                    dragging = false
                    parent?.requestDisallowInterceptTouchEvent(false)
                    listener?.onSeek(progressValue, true)
                    updateTicker()
                    invalidate()
                    return true
                }
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onInitializeAccessibilityNodeInfo(info: android.view.accessibility.AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = android.widget.SeekBar::class.java.name
        info.rangeInfo = android.view.accessibility.AccessibilityNodeInfo.RangeInfo.obtain(
            android.view.accessibility.AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT,
            0f, maxValue.toFloat(), progressValue.toFloat())
        info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS)
        info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
        info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
    }

    override fun performAccessibilityAction(action: Int, arguments: android.os.Bundle?): Boolean {
        if (!isEnabled || dragging) return super.performAccessibilityAction(action, arguments)
        val step = min(10000, max(1, maxValue / 20))
        val next = when (action) {
            android.R.id.accessibilityActionSetProgress -> {
                val key = android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE
                if (arguments == null || !arguments.containsKey(key)) return false
                arguments.getFloat(key).toInt()
            }
            android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> progressValue + step
            android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> progressValue - step
            else -> return super.performAccessibilityAction(action, arguments)
        }
        setProgressMs(next)
        listener?.onSeek(progressValue, true)
        listener?.onStopTracking()
        sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SELECTED)
        return true
    }

    private fun isRing() = style == AppTheme.PROGRESS_RING || style == AppTheme.PROGRESS_RING_DUAL
    private fun ringRadius(w: Float, h: Float) = min(w, h) * .435f

    private fun updateFromTouch(x: Float, y: Float) {
        val pad = dp(10f)
        val ratio = if (isRing()) {
            val dx = x - width * .5f
            val dy = height * .5f - y
            if (kotlin.math.hypot(dx, dy) < min(width, height) * .17f) return
            val raw = (kotlin.math.atan2(dx, dy) / (2 * PI)).toFloat()
            val angle = if (raw < 0f) raw + 1f else raw
            // Unwrap across twelve o'clock. Dragging past the end must not restart a track.
            if (previousAngle.isNaN()) swept = angle else {
                val delta = angle - previousAngle
                swept = (swept + delta - kotlin.math.round(delta)).coerceIn(0f, 1f)
            }
            previousAngle = angle
            swept
        } else ((x - pad) / (width - 2 * pad).coerceAtLeast(1f)).coerceIn(0f, 1f)
        val newProgress = (ratio * maxValue).toInt().coerceIn(0, maxValue)
        if (newProgress != progressValue) {
            progressValue = newProgress
            listener?.onSeek(newProgress, true)
            invalidate()
        }
    }

    private fun dp(v: Float): Float = v * resources.displayMetrics.density

    private fun alpha(c: Int, a: Int): Int =
        Color.argb(a.coerceIn(0, 255), Color.red(c), Color.green(c), Color.blue(c))

    private fun ratio(): Float =
        (progressValue.toFloat() / maxValue.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val t = (timeMs % 3600000L) / 1000f
        val r = ratio()
        when (style) {
            in Atelier.trackKeys -> artTrack.draw(canvas, style, theme, w, h, dp(1f), r, t, dragging,
                previewPhase != null || animateAllowed)
            AppTheme.PROGRESS_MINIMAL_LINE -> drawLineTrack(canvas, w, h, r, t, 1.25f, false, false)
            AppTheme.PROGRESS_GLASS -> {
                drawLineTrack(canvas, w, h, r, t, 10f, false, false)
                painter.shader = null
                painter.color = alpha(Color.WHITE, 135)
                painter.strokeWidth = dp(1.3f)
                canvas.drawLine(dp(14f), h * .5f - dp(3f), w - dp(14f), h * .5f - dp(3f), painter)
            }
            AppTheme.PROGRESS_GRADIENT_TWO -> drawLineTrack(canvas, w, h, r, t, 8f, false, false)
            AppTheme.PROGRESS_PULSE -> {
                val pulse = previewPhase?.let { .45f + .4f * sin(it * 5f) } ?: if (playing && animateAllowed && signalAvailable) AudioVisualizerEngine.bass else 0f
                drawLineTrack(canvas, w, h, r, t, 4f + pulse * 8f, true, false)
            }
            AppTheme.PROGRESS_RING_DUAL, AppTheme.PROGRESS_RING -> drawRing(canvas, w, h, r)
            AppTheme.PROGRESS_WAVE_ANIMATED, AppTheme.PROGRESS_WAVE -> drawWave(canvas, w, h, r, t)
            AppTheme.PROGRESS_SPECTRUM_RADAR, AppTheme.PROGRESS_SPECTRUM -> drawSpectrum(canvas, w, h, r, t)
            AppTheme.PROGRESS_BLOCKS_DYNAMIC, AppTheme.PROGRESS_BLOCKS -> drawBlocks(canvas, w, h, r, t)
            AppTheme.PROGRESS_THIN -> drawLineTrack(canvas, w, h, r, t, 2.5f, false, false)
            AppTheme.PROGRESS_THICK -> drawLineTrack(canvas, w, h, r, t, 13f, false, false)
            AppTheme.PROGRESS_GLOW -> drawLineTrack(canvas, w, h, r, t, 7f, true, false)
            AppTheme.PROGRESS_NEON -> drawLineTrack(canvas, w, h, r, t, 6f, true, true)
            AppTheme.PROGRESS_MOVING -> drawLineTrack(canvas, w, h, r, t, 8f, true, false)
            else -> drawLineTrack(canvas, w, h, r, t, 6f, false, false)
        }
    }

    private fun drawLineTrack(canvas: Canvas, w: Float, h: Float, r: Float, t: Float, trackDp: Float, glow: Boolean, neon: Boolean) {
        val pad = dp(10f)
        val cy = h / 2f
        val left = pad
        val right = w - pad
        val usable = right - left
        val trackH = dp(trackDp)
        val trackRect = RectF(left, cy - trackH / 2f, right, cy + trackH / 2f)
        val fillRight = left + usable * r

        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        trackPaint.color = alpha(theme.textSecondary, if (neon) 48 else 70)
        canvas.drawRoundRect(trackRect, trackH / 2f, trackH / 2f, trackPaint)

        if (r > 0f) {
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            fillPaint.shader = LinearGradient(
                left, 0f, right, 0f,
                intArrayOf(theme.accent, ThemeUi.blend(theme.accent, theme.accentSecondary, 0.55f), theme.accentSecondary),
                null, Shader.TileMode.CLAMP
            )
            if (style == AppTheme.PROGRESS_GRADIENT_TWO) {
                fillPaint.shader = LinearGradient(left, 0f, right, 0f, intArrayOf(theme.accent,
                    theme.accent, theme.accentSecondary, theme.accentSecondary), floatArrayOf(0f,.45f,.55f,1f), Shader.TileMode.CLAMP)
            }
            if (glow || neon) {
                val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                glowPaint.color = alpha(if (neon) theme.playing else theme.accent, if (neon) 150 else 95)
                glowPaint.alpha = if (neon) 70 else 46
                canvas.drawRoundRect(RectF(left, cy - trackH / 2f - dp(1f), fillRight, cy + trackH / 2f + dp(1f)), trackH / 2f, trackH / 2f, glowPaint)
            }
            val fillRect = RectF(left, cy - trackH / 2f, fillRight, cy + trackH / 2f)
            canvas.drawRoundRect(fillRect, trackH / 2f, trackH / 2f, fillPaint)

            if (style == AppTheme.PROGRESS_NEON) {
                val core = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = alpha(0xFFFFFFFF.toInt(), 200)
                    strokeWidth = dp(1.6f)
                    strokeCap = Paint.Cap.ROUND
                }
                canvas.drawLine(left, cy, fillRight, cy, core)
            }
            if (style == AppTheme.PROGRESS_MOVING && (animateAllowed || previewPhase != null)) {
                // Moving light streak inside the filled area.
                val streakW = dp(46f)
                val span = (fillRight - left).coerceAtLeast(1f)
                val phase = ((t * 0.55f) % 1f)
                val sx = left - streakW + (span + streakW * 2f) * phase
                val x0 = sx.coerceIn(left, fillRight)
                val x1 = (sx + streakW).coerceIn(left, fillRight)
                if (x1 > x0) {
                    val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
                    sheen.shader = LinearGradient(x0, 0f, x1, 0f,
                        intArrayOf(Color.TRANSPARENT, alpha(0xFFFFFFFF.toInt(), 170), Color.TRANSPARENT),
                        null, Shader.TileMode.CLAMP)
                    canvas.drawRoundRect(RectF(x0, cy - trackH / 2f, x1, cy + trackH / 2f), trackH / 2f, trackH / 2f, sheen)
                }
            }
        }
        drawThumb(canvas, fillRight, cy, r, t, when (style) { AppTheme.PROGRESS_MINIMAL_LINE -> .65f; AppTheme.PROGRESS_THIN -> .8f; else -> 1f })
    }

    private fun drawThumb(canvas: Canvas, x: Float, cy: Float, r: Float, t: Float, scale: Float) {
        val base = dp(8f) * scale
        val pulse = if (animateAllowed && playing) 1f + 0.12f * sin(t * 4.2f) else 1f
        val dragScale = if (dragging) 1.25f else 1f
        val radius = base * pulse * dragScale
        if (theme.glow && (animateAllowed || previewPhase != null)) {
            val glow = Paint(Paint.ANTI_ALIAS_FLAG)
            glow.shader = RadialGradient(x, cy, radius * 2.6f,
                intArrayOf(alpha(theme.playing, 150), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
            canvas.drawCircle(x, cy, radius * 2.6f, glow)
        }
        val thumb = Paint(Paint.ANTI_ALIAS_FLAG)
        thumb.color = if (theme.backgroundStyle == AppTheme.BG_SWISS || theme.backgroundStyle == AppTheme.BG_PAPER) theme.accent else 0xFFFFFFFF.toInt()
        if (theme.backgroundStyle == AppTheme.BG_BLACK || theme.backgroundStyle == AppTheme.BG_SWISS) thumb.color = theme.accent
        canvas.drawCircle(x, cy, radius, thumb)
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = theme.accent
            strokeWidth = dp(2.2f)
        }
        canvas.drawCircle(x, cy, radius, ring)
        val inner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (theme.backgroundStyle == AppTheme.BG_SWISS || theme.backgroundStyle == AppTheme.BG_PAPER) 0xFFFFFFFF.toInt() else theme.playing
        }
        canvas.drawCircle(x, cy, radius * 0.42f, inner)
    }

    private fun drawWave(canvas: Canvas, w: Float, h: Float, r: Float, t: Float) {
        val pad = dp(10f)
        val left = pad
        val right = w - pad
        val usable = right - left
        val mid = h / 2f
        val maxAmp = h * 0.36f
        val n = 64
        val active = previewPhase != null || (playing && signalAvailable && animateAllowed)
        val wave = if (previewPhase != null) samples else if (active) AudioVisualizerEngine.copyWaveform(n, samples) else null
        val thumbX = left + usable * r

        val basePath = Path()
        val fillPath = Path()
        for (i in 0 until n) {
            val x = left + usable * i / (n - 1).toFloat()
            val v = if (wave != null) wave[i].coerceIn(-1f, 1f) else 0f
            val y = mid - v * maxAmp
            if (style == AppTheme.PROGRESS_WAVE_ANIMATED && i % 2 == 0) {
                painter.shader = null
                painter.color = alpha(if (x < thumbX) theme.accentSecondary else theme.textSecondary, 146)
                painter.strokeWidth = dp(2f)
                canvas.drawLine(x, y, x, h - y, painter)
            }
            if (i == 0) {
                basePath.moveTo(x, y)
                fillPath.moveTo(x, mid)
                fillPath.lineTo(x, y)
            } else {
                basePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(right, mid)
        fillPath.close()

        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        fill.shader = LinearGradient(left, 0f, right, 0f,
            intArrayOf(theme.accent, theme.accentSecondary), null, Shader.TileMode.CLAMP)
        fill.alpha = 60
        canvas.drawPath(fillPath, fill)

        // Dim full waveform
        val dim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(2f)
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
            color = alpha(theme.textSecondary, 110)
        }
        canvas.drawPath(basePath, dim)

        // Highlighted played section.
        canvas.save()
        canvas.clipRect(left, 0f, thumbX, h)
        val hi = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(2.6f)
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
            shader = LinearGradient(left, 0f, right, 0f,
                intArrayOf(theme.accent, theme.accentSecondary), null, Shader.TileMode.CLAMP)
        }
        canvas.drawPath(basePath, hi)
        canvas.restore()
        drawThumb(canvas, thumbX, mid, r, t, 0.85f)
    }

    private fun drawSpectrum(canvas: Canvas, w: Float, h: Float, r: Float, t: Float) {
        val pad = dp(10f)
        val left = pad
        val right = w - pad
        val usable = right - left
        val n = 36
        val gap = min(dp(2.2f), usable * .42f / n)
        val bw = (usable - gap * (n - 1)) / n
        val thumbX = left + usable * r
        val active = previewPhase != null || (playing && signalAvailable && animateAllowed)
        val bands = if (previewPhase != null) peaks else if (active) AudioVisualizerEngine.copyBands(n, peaks) else null
        val baseH = dp(4f)
        val p = painter
        p.shader = LinearGradient(0f, h, 0f, 0f,
            intArrayOf(theme.accent, theme.accentSecondary), null, Shader.TileMode.CLAMP)
        for (i in 0 until n) {
            val x = left + i * (bw + gap)
            val played = (x + bw / 2f) <= thumbX
            val v = if (bands != null) bands[i] else 0.08f
            val bh = if (active) max(baseH, h * 0.16f + h * 0.72f * v) else baseH
            p.alpha = if (played) 255 else 70
            val top = if (style == AppTheme.PROGRESS_SPECTRUM_RADAR || !active) (h - bh) * .5f else h - bh
            canvas.drawRoundRect(x, top, x + bw, top + bh, bw * .5f, bw * .5f, p)
        }
        drawThumb(canvas, thumbX, h / 2f, r, t, 0.85f)
    }

    private fun drawBlocks(canvas: Canvas, w: Float, h: Float, r: Float, t: Float) {
        val pad = dp(10f)
        val left = pad
        val right = w - pad
        val usable = right - left
        val n = 28
        val gap = min(dp(3f), usable * .40f / n)
        val bw = (usable - gap * (n - 1)) / n
        val bh = dp(9f)
        val cy = h / 2f
        val filled = r * n
        val dynamic = style == AppTheme.PROGRESS_BLOCKS_DYNAMIC && (previewPhase != null || (playing && animateAllowed && signalAvailable))
        if (dynamic && previewPhase == null) AudioVisualizerEngine.copyBands(n, peaks)
        val idle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = alpha(theme.textSecondary, 62) }
        painter.alpha = 255
        painter.shader = LinearGradient(left, 0f, right, 0f, theme.accent, theme.accentSecondary, Shader.TileMode.CLAMP)
        for (i in 0 until n) {
            val x = left + i * (bw + gap)
            val delta = if (dynamic) peaks[i] * h * .28f else 0f
            val hh = bh / 2f + delta
            canvas.drawRoundRect(x, cy - hh, x + bw, cy + hh, dp(2f), dp(2f), if (i < filled) painter else idle)
        }
        drawThumb(canvas, left + r * usable, cy, r, t, .74f)
    }

    private val dial = Paint(Paint.ANTI_ALIAS_FLAG)
    private var sweep: SweepGradient? = null
    private var sweepTheme: AppTheme? = null
    private var sweepX = 0f
    private var sweepY = 0f

    private fun drawRing(canvas: Canvas, w: Float, h: Float, r: Float) {
        val cx = w * .5f
        val cy = h * .5f
        val radius = ringRadius(w, h)
        val weight = (radius * .046f).coerceIn(dp(1.8f), dp(5.5f))
        if (sweepTheme != theme || cx != sweepX || cy != sweepY) {
            sweep = SweepGradient(cx, cy, intArrayOf(theme.accent, theme.accentSecondary,
                theme.playing, theme.accent), null)
            sweepTheme = theme
            sweepX = cx
            sweepY = cy
        }
        val p = dial
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeWidth = weight + dp(1.6f)
        p.color = alpha(theme.background, 170)
        canvas.drawCircle(cx, cy, radius, p)
        p.strokeWidth = weight
        p.color = alpha(theme.textSecondary, 106)
        canvas.drawCircle(cx, cy, radius, p)
        canvas.save()
        canvas.rotate(-90f, cx, cy)
        if (style == AppTheme.PROGRESS_RING_DUAL) {
            // Inner minute divisions, kept clear of the image.
            for (i in 0 until 60) {
                val major = i % 5 == 0
                p.strokeWidth = weight * if (major) .42f else .24f
                p.color = alpha(if (i < r * 60) theme.accent else theme.textSecondary, if (major) 226 else 108)
                canvas.drawLine(cx + radius * .93f, cy, cx + radius * (if (major) .882f else .91f), cy, p)
                canvas.rotate(6f, cx, cy)
            }
        }
        if (r > 0f) {
            p.strokeWidth = weight
            p.color = Color.WHITE
            p.shader = sweep
            canvas.drawArc(cx-radius, cy-radius, cx+radius, cy+radius, 0f, 360f*r, false, p)
            p.shader = null
        }
        canvas.rotate(360f * r, cx, cy)
        val marker = weight * (if (dragging) 1.65f else 1.16f)
        p.style = Paint.Style.FILL
        p.color = alpha(theme.background, 220)
        canvas.drawCircle(cx + radius, cy, marker + weight * .45f, p)
        p.color = theme.accent
        canvas.drawCircle(cx + radius, cy, marker, p)
        p.color = ThemeCustomization.contrastText(theme.accent)
        canvas.drawCircle(cx + radius, cy, marker * .38f, p)
        if (style == AppTheme.PROGRESS_RING_DUAL) {
            val x = cx + radius
            p.color = theme.accent
            for (sign in intArrayOf(-1, 1)) {
                val y = cy + marker * 2f * sign
                canvas.drawRect(x - marker * .6f, y - marker * .65f, x + marker * .6f, y + marker * .65f, p)
                p.strokeWidth = weight * .35f
                canvas.drawLine(x,cy+sign*marker,x,y,p)
            }
        }
        canvas.restore()
    }
}

/**
 * Album artwork renderer with twelve genuinely different cover treatments:
 * plain, rounded, circular, vinyl disc, frame, metal, glass, floating shadow,
 * geometric mask, cinema, hexagon and gem facets. Falls back to a unique
 * generated placeholder when artwork is missing.
 */
class ArtworkView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {
    private var theme: AppTheme = defaultTheme()
    private var cover: Bitmap? = null
    private var seedText: String = "MusMusik"
    private var playing = false
    private var animateAllowed = true
    private var forcedStyle: String? = null
    private var attached = false
    private var windowVisible = true
    private var rotation = 0f
    private val frames = ArtFrames()
    private var playbackFraction = 0f
    fun setPlaybackFraction(value: Float) {
        val next = value.coerceIn(0f,1f)
        if (playbackFraction == next) return
        playbackFraction = next
        if (effectiveStyle() == "tape_deck" || effectiveStyle() == "vinyl") invalidate()
    }
    private var timeMs = 0L
    private var placeholder: PlaceholderArtDrawable? = null
    private var placeholderSeed = ""

    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            if (!attached) return
            val now = android.os.SystemClock.uptimeMillis()
            if (timeMs == 0L) timeMs = now
            val dt = ((now - timeMs).coerceAtMost(60L)) / 1000f
            timeMs = now
            val style = effectiveStyle()
            if (playing && (style == AppTheme.COVER_STYLE_VINYL || style == "tape_deck")) {
                rotation = (rotation + 55f * dt) % 360f
            }
            invalidate()
            handler.nextPlayerFrame(this)
        }
    }

    fun setTheme(t: AppTheme) {
        if (theme == t) return
        theme = t
        placeholder = null
        updateTicker()
        invalidate()
    }

    fun setForcedStyle(style: String?) {
        if (forcedStyle == style) return
        forcedStyle = style
        updateTicker()
        invalidate()
    }

    fun setCover(bitmap: Bitmap?, title: String) {
        if (bitmap !== cover) {
            filteredSource = null
            filtered = null
        }
        cover = bitmap
        val newSeed = title.ifBlank { "MusMusik" }
        if (newSeed != seedText) {
            seedText = newSeed
            placeholder = null
        }
        invalidate()
    }

    fun setPlaying(p: Boolean) {
        if (playing == p) return
        playing = p
        updateTicker()
        invalidate()
    }

    fun setAnimateAllowed(allowed: Boolean) {
        animateAllowed = allowed
        updateTicker()
        invalidate()
    }

    private fun effectiveStyle(): String = forcedStyle ?: theme.coverStyle

    private fun updateTicker() {
        val style = effectiveStyle()
        val animatedStyle = style == "tape_deck" || style == AppTheme.COVER_STYLE_VINYL ||
            style == AppTheme.COVER_STYLE_FLOATING || style == AppTheme.COVER_STYLE_GLASS
        val need = attached && windowVisible && visibility == View.VISIBLE &&
            animateAllowed && playing && animatedStyle
        handler.removeCallbacks(ticker)
        if (need) {
            timeMs = android.os.SystemClock.uptimeMillis()
            handler.post(ticker)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        attached = true
        updateTicker()
    }

    override fun onDetachedFromWindow() {
        attached = false
        handler.removeCallbacks(ticker)
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        windowVisible = visibility == View.VISIBLE
        updateTicker()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        updateTicker()
    }

    private fun dp(v: Float): Float = v * resources.displayMetrics.density

    private fun alpha(c: Int, a: Int): Int =
        Color.argb(a.coerceIn(0, 255), Color.red(c), Color.green(c), Color.blue(c))

    private fun roundRectPath(rect: RectF, radius: Float): Path = Path().apply {
        addRoundRect(rect, radius, radius, Path.Direction.CW)
    }

    private fun polygonPath(cx: Float, cy: Float, r: Float, sides: Int, rotationDeg: Float): Path {
        val p = Path()
        for (i in 0 until sides) {
            val a = (rotationDeg + i * 360f / sides) * PI.toFloat() / 180f
            val x = cx + cos(a) * r
            val y = cy + sin(a) * r
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.close()
        return p
    }

    private fun octagonPath(cx: Float, cy: Float, r: Float): Path {
        return polygonPath(cx, cy, r, 8, 22.5f)
    }

    private fun cutCornerPath(rect: RectF, cut: Float): Path = Path().apply {
        moveTo(rect.left + cut, rect.top)
        lineTo(rect.right - cut, rect.top)
        lineTo(rect.right, rect.top + cut)
        lineTo(rect.right, rect.bottom - cut)
        lineTo(rect.right - cut, rect.bottom)
        lineTo(rect.left + cut, rect.bottom)
        lineTo(rect.left, rect.bottom - cut)
        lineTo(rect.left, rect.top + cut)
        close()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val size = min(w, h)
        val cx = w / 2f
        val cy = h / 2f
        val style = effectiveStyle()
        val t = (timeMs % 3600000L) / 1000f

        if (style == AppTheme.COVER_STYLE_VINYL) {
            drawVinyl(canvas, cx, cy, size * 0.47f)
            if (theme.playerLayout == StudioCollection.SLEEVE) frames.arm(canvas, cx, cy, size*.47f, playbackFraction, theme.accent)
            return
        }

        if (frames.draw(canvas, theme, style, size, playbackFraction, rotation, ::drawArtworkContent)) return
        val bobOffset = if (animateAllowed && playing && (style == AppTheme.COVER_STYLE_FLOATING || style == AppTheme.COVER_STYLE_GLASS)) {
            sin(t * 1.6f) * dp(3f)
        } else 0f

        val half = size * 0.46f
        val ry = if (style == AppTheme.COVER_STYLE_CINEMA) half * .64f else half
        val rect = RectF(cx - half, cy - ry + bobOffset, cx + half, cy + ry + bobOffset)

        // Shadows and under-glows.
        if (theme.glow || style == AppTheme.COVER_STYLE_FLOATING || style == AppTheme.COVER_STYLE_GLASS) {
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            shadowPaint.shader = RadialGradient(cx, rect.bottom + dp(8f), half * 1.25f,
                intArrayOf(alpha(0x000000, if (style == AppTheme.COVER_STYLE_FLOATING) 170 else 120), Color.TRANSPARENT),
                null, Shader.TileMode.CLAMP)
            canvas.save()
            canvas.scale(1f, 0.32f, cx, rect.bottom + dp(8f))
            canvas.drawCircle(cx, rect.bottom + dp(8f), half * 1.25f, shadowPaint)
            canvas.restore()
        }
        if (theme.glow) {
            val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            glowPaint.shader = RadialGradient(cx, cy + bobOffset, half * 1.45f,
                intArrayOf(alpha(theme.accent, when (theme.controlFinish) {
                    "fiber", "uv", "prism" -> 28
                    "velvet", "pearl", "glaze", "crystal" -> 38
                    else -> 70
                }), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
            canvas.drawCircle(cx, cy + bobOffset, half * 1.45f, glowPaint)
        }

        val clip = when (style) {
            AppTheme.COVER_STYLE_ART_DECO -> cutCornerPath(rect, half * .19f)
            AppTheme.COVER_STYLE_ART_GEOMETRIC -> polygonPath(cx, cy, half, 5, -90f)
            AppTheme.COVER_STYLE_ART_ORGANIC -> Path().apply {
                moveTo(cx, rect.top)
                cubicTo(rect.right, rect.top, rect.right, cy - half * .20f, rect.right - half * .06f, cy + half * .18f)
                cubicTo(cx + half * .78f, rect.bottom, cx, rect.bottom, cx - half * .41f, cy + half * .90f)
                cubicTo(rect.left - half * .4f, cy + half * .6f, rect.left + half * .05f, rect.top, cx, rect.top)
                close()
            }
            AppTheme.COVER_STYLE_ART_WATERCOLOR -> Path().apply {
                for (i in 0..127) {
                    val a = i * .049087385f
                    val radius = half * (.92f + .045f * sin(a * 3 + .3f) + .022f * sin(a * 5) + .009f * sin(a * 11))
                    val u = cx + radius * cos(a)
                    val v = cy + radius * sin(a)
                    if (i == 0) moveTo(u, v) else lineTo(u, v)
                }
                close()
            }
            AppTheme.COVER_STYLE_CIRCLE -> Path().apply { addCircle(cx, cy + bobOffset, half, Path.Direction.CW) }
            AppTheme.COVER_STYLE_PLAIN -> Path().apply { addRect(rect, Path.Direction.CW) }
            AppTheme.COVER_STYLE_HEX -> polygonPath(cx, cy + bobOffset, half * 1.03f, 6, 0f)
            AppTheme.COVER_STYLE_ART_STAINED -> roundRectPath(rect, 0f)
            AppTheme.COVER_STYLE_GEM -> octagonPath(cx, cy + bobOffset, half * 1.03f)
            AppTheme.COVER_STYLE_MASK -> cutCornerPath(rect, half * 0.28f)
            AppTheme.COVER_STYLE_FRAME -> roundRectPath(rect, dp(3f))
            AppTheme.COVER_STYLE_METAL -> roundRectPath(rect, dp(8f))
            AppTheme.COVER_STYLE_CINEMA -> Path().apply { addRect(rect, Path.Direction.CW) }
            AppTheme.COVER_STYLE_GLASS -> roundRectPath(rect, dp(20f) * theme.cornerScale)
            AppTheme.COVER_STYLE_FLOATING -> roundRectPath(rect, dp(24f) * theme.cornerScale)
            else -> roundRectPath(rect, dp(18f) * theme.cornerScale)
        }

        canvas.save()
        canvas.clipPath(clip)
        drawArtworkContent(canvas, rect)
        val stained=style==AppTheme.COVER_STYLE_ART_STAINED
        if (style.startsWith("art_") && !stained) drawFinish(canvas, rect, style)
        canvas.restore()
        if (stained) drawFinish(canvas, rect, style)

        // Style-specific finishing layers.
        when (style) {
            AppTheme.COVER_STYLE_PLAIN -> {
                val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.STROKE
                    color = alpha(theme.textPrimary, 35)
                    strokeWidth = dp(1f)
                }
                canvas.drawRect(rect, edge)
            }
            AppTheme.COVER_STYLE_ROUNDED, AppTheme.COVER_STYLE_CIRCLE -> {
                val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.STROKE
                    color = alpha(0xFFFFFFFF.toInt(), 45)
                    strokeWidth = dp(1.2f)
                }
                canvas.drawPath(clip, edge)
            }
            AppTheme.COVER_STYLE_FRAME -> {
                val outer = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.STROKE
                    color = theme.accent
                    strokeWidth = dp(2.2f)
                }
                canvas.drawRoundRect(rect, dp(3f), dp(3f), outer)
                val innerRect = RectF(rect.left + dp(7f), rect.top + dp(7f), rect.right - dp(7f), rect.bottom - dp(7f))
                val inner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.STROKE
                    color = alpha(theme.accent, 150)
                    strokeWidth = dp(1.2f)
                }
                if (theme.controlFinish != "velvet" && rect.width() >= dp(120f)) {
                    canvas.drawRoundRect(innerRect, dp(2f), dp(2f), inner)
                }
                val d = min(dp(9f),rect.width()*.071f)
                inner.strokeWidth = d*.16f
                for (i in 0..3) {
                    canvas.save()
                    canvas.rotate(i*90f,cx,cy)
                    canvas.translate(rect.left,rect.top)
                    canvas.drawLine(0f,d*3f,d*3f,0f,inner)
                    canvas.drawArc(-d,-d,d,d,0f,90f,false,inner)
                    if (theme.controlFinish == "velvet") {
                        canvas.drawArc(d,d,d*4f,d*4f,180f,270f,false,inner)
                        canvas.drawArc(0f,0f,d*6f,d*6f,0f,90f,false,inner)
                    }
                    canvas.restore()
                }
            }
            AppTheme.COVER_STYLE_METAL -> {
                val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.STROKE
                    strokeWidth = dp(7f)
                    shader = LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                        intArrayOf(0xFFF5F8FF.toInt(), theme.accent, 0xFF6E7A8A.toInt(), 0xFFFFFFFF.toInt(), theme.accent),
                        floatArrayOf(0f, 0.3f, 0.55f, 0.8f, 1f), Shader.TileMode.CLAMP)
                }
                canvas.drawRoundRect(rect, dp(8f), dp(8f), border)
                val inner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.STROKE
                    color = alpha(0xFF000000.toInt(), 130)
                    strokeWidth = dp(1.2f)
                }
                val inset = RectF(rect.left + dp(5f), rect.top + dp(5f), rect.right - dp(5f), rect.bottom - dp(5f))
                canvas.drawRoundRect(inset, dp(5f), dp(5f), inner)
                val shine = Paint(Paint.ANTI_ALIAS_FLAG)
                shine.shader = LinearGradient(rect.left, rect.top, rect.right, rect.top + rect.height() * 0.4f,
                    intArrayOf(alpha(0xFFFFFFFF.toInt(), 80), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
                canvas.drawRoundRect(rect, dp(8f), dp(8f), shine)
            }
            AppTheme.COVER_STYLE_GLASS -> {
                val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
                sheen.shader = LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                    intArrayOf(alpha(Color.WHITE, 62), alpha(Color.WHITE, 8), Color.TRANSPARENT, alpha(theme.accent, 34)),
                    floatArrayOf(0f, 0.35f, 0.62f, 1f), Shader.TileMode.CLAMP)
                canvas.drawRoundRect(rect, dp(20f) * theme.cornerScale, dp(20f) * theme.cornerScale, sheen)
                val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.STROKE
                    color = alpha(0xFFFFFFFF.toInt(), 135)
                    strokeWidth = dp(1.6f)
                }
                canvas.drawRoundRect(rect, dp(20f) * theme.cornerScale, dp(20f) * theme.cornerScale, border)
                // A short reflection keeps the centre and the jacket's own frame clear.
                val corner = dp(20f) * theme.cornerScale
                border.color = alpha(Color.WHITE, 218)
                border.strokeWidth = dp(2.1f)
                canvas.drawArc(rect.left, rect.top, rect.left + 2 * corner, rect.top + 2 * corner,
                    195f, 62f, false, border)
            }
            AppTheme.COVER_STYLE_FLOATING -> {
                val highlight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.STROKE
                    color = alpha(0xFFFFFFFF.toInt(), 75)
                    strokeWidth = dp(1.4f)
                }
                if (theme.controlFinish == "pearl") {
                    highlight.color = alpha(0xff352647.toInt(), 134)
                    highlight.strokeWidth = dp(2.6f)
                    canvas.drawPath(clip, highlight)
                    highlight.color = alpha(0xfff9efff.toInt(), 222)
                    highlight.strokeWidth = dp(1.2f)
                }
                canvas.drawPath(clip, highlight)
            }
            AppTheme.COVER_STYLE_MASK -> {
                val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.STROKE
                    color = alpha(theme.accent, 210)
                    strokeWidth = dp(2f)
                }
                canvas.drawPath(clip, edge)
            }
            AppTheme.COVER_STYLE_CINEMA -> {
                // Letterbox bars with sprocket holes.
                val barH = rect.height() * 0.085f
                val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = alpha(0x000000, 225) }
                canvas.drawRect(rect.left, rect.top, rect.right, rect.top + barH, bar)
                canvas.drawRect(rect.left, rect.bottom - barH, rect.right, rect.bottom, bar)
                val hole = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = alpha(0xFFD8D8D8.toInt(), 170) }
                val count = 7
                for (i in 0 until count) {
                    val x = rect.left + rect.width() * (0.08f + i * 0.84f / (count - 1)) - dp(4f)
                    canvas.drawRoundRect(x, rect.top + barH * 0.32f, x + dp(8f), rect.top + barH * 0.68f, dp(2f), dp(2f), hole)
                    canvas.drawRoundRect(x, rect.bottom - barH * 0.68f, x + dp(8f), rect.bottom - barH * 0.32f, dp(2f), dp(2f), hole)
                }
                val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.STROKE
                    color = alpha(theme.accent, 150)
                    strokeWidth = dp(1.4f)
                }
                canvas.drawRect(rect, edge)
            }
            AppTheme.COVER_STYLE_HEX -> {
                val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.STROKE
                    color = alpha(theme.accent, 220)
                    strokeWidth = dp(2.2f)
                }
                canvas.drawPath(clip, edge)
                val innerClip = polygonPath(cx, cy + bobOffset, half * 0.88f, 6, 0f)
                val innerEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.STROKE
                    color = alpha(0xFFFFFFFF.toInt(), 65)
                    strokeWidth = dp(1f)
                }
                canvas.drawPath(innerClip, innerEdge)
            }
            AppTheme.COVER_STYLE_GEM -> {
                // Facet highlights across the octagon.
                val facet = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = alpha(0xFFFFFFFF.toInt(), 32) }
                val facet2 = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = alpha(theme.accent, 45) }
                val tri1 = Path().apply {
                    moveTo(rect.left, rect.top); lineTo(rect.right, rect.top); lineTo(cx, cy + bobOffset); close()
                }
                val tri2 = Path().apply {
                    moveTo(rect.left, rect.bottom); lineTo(rect.right, rect.bottom); lineTo(cx, cy + bobOffset); close()
                }
                canvas.save()
                canvas.clipPath(clip)
                canvas.drawPath(tri1, facet)
                canvas.drawPath(tri2, facet2)
                canvas.restore()
                val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.STROKE
                    color = alpha(0xFFFFFFFF.toInt(), 120)
                    strokeWidth = dp(1.8f)
                }
                canvas.drawPath(clip, edge)
                val innerEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.STROKE
                    color = alpha(theme.accent, 190)
                    strokeWidth = dp(1.2f)
                }
                canvas.drawPath(octagonPath(cx, cy + bobOffset, half * 0.88f), innerEdge)
            }
        }
    }

    private fun drawFinish(canvas: Canvas, rect: RectF, style: String) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val u = rect.width()
        val h = rect.height()
        val l = rect.left
        val top = rect.top
        when (style) {
            AppTheme.COVER_STYLE_ART_DECO -> {
                p.style = Paint.Style.STROKE
                p.strokeWidth = u * .005f
                p.color = theme.accent
                for (inset in listOf(.018f, .046f)) {
                    val edge = RectF(rect).apply { inset(inset * u, inset * u) }
                    canvas.drawPath(cutCornerPath(edge, u * .085f), p)
                }
                for (k in 0..3) {
                    canvas.save()
                    canvas.rotate(k * 90f, rect.centerX(), rect.centerY())
                    for (i in -2..2) {
                        canvas.drawLine(rect.centerX(), top, rect.centerX() + i * u * .025f,
                            top + u * (.13f - kotlin.math.abs(i) * .026f), p)
                    }
                    canvas.restore()
                }
            }
            AppTheme.COVER_STYLE_ART_STAINED -> {
                // Bevelled panes keep the central illustration untouched.
                for (edge in 0..3) {
                    canvas.save()
                    canvas.rotate(edge * 90f, rect.centerX(), rect.centerY())
                    for (i in 0 until 8) {
                        val x = l + i * u / 8
                        val step = u / 8
                        val facet = Path().apply {
                            moveTo(x, top - .032f * u)
                            lineTo(x + step, top - .032f * u)
                            lineTo(x + step * .90f, top)
                            lineTo(x + step * .10f, top)
                            close()
                        }
                        p.style = Paint.Style.FILL
                        p.color = alpha(when ((i + edge) % 3) {
                            0 -> theme.accent
                            1 -> theme.accentSecondary
                            else -> theme.playing
                        }, 186)
                        canvas.drawPath(facet, p)
                        p.style = Paint.Style.STROKE
                        p.strokeWidth = u * .005f
                        p.color = alpha(theme.background, 226)
                        canvas.drawPath(facet, p)
                    }
                    canvas.restore()
                }
            }
            AppTheme.COVER_STYLE_ART_GLASS_BLOCK, AppTheme.COVER_STYLE_ART_MOSAIC -> {
                val glass = style == AppTheme.COVER_STYLE_ART_GLASS_BLOCK
                val count = if (glass) 5 else 9
                val d = u / count
                for (i in 0 until count) for (j in 0 until count) {
                    if (i in 1 until count - 1 && j in 1 until count - 1) continue
                    val x = l + i * d
                    val y = top + j * d
                    p.style = Paint.Style.FILL
                    p.color = alpha(if ((i + j) % 2 == 0) theme.accent else theme.accentSecondary,
                        9 + (i * 193 + j * 67) % 54)
                    canvas.drawRect(x, y, x + d, y + d, p)
                    p.style = Paint.Style.STROKE
                    p.strokeWidth = u * if (glass) .008f else .003f
                    p.color = if (glass) 0x70ffffff else 0x76000000
                    canvas.drawRect(x, y, x + d, y + d, p)
                }
            }
            AppTheme.COVER_STYLE_ART_GRAD_OVERLAY, AppTheme.COVER_STYLE_ART_WATERCOLOR -> {
                p.shader = LinearGradient(l, top, rect.right, rect.bottom, alpha(theme.accent, 132),
                    alpha(theme.accentSecondary, 25), Shader.TileMode.CLAMP)
                canvas.drawRect(rect, p)
            }
            AppTheme.COVER_STYLE_ART_OIL -> {
                p.style = Paint.Style.STROKE
                p.color = theme.accent
                p.strokeWidth = u * .018f
                canvas.drawRect(rect, p)
                // Short adjacent strokes catch the light on one side of the paint ridge.
                p.strokeCap = Paint.Cap.ROUND
                p.strokeWidth = u * .004f
                for (i in 0..76) {
                    val x=l+u*((i*.618034f)%1f)
                    val y=top+h*((i*.73177f)%1f)
                    val dx=u*(.058f+.047f*cos(i*1.7f))
                    val dy=h*(.041f*sin(14f*x/u)+.029f*cos(i*.81f))
                    p.color=alpha(Color.BLACK,29)
                    canvas.drawLine(x,y+u*.005f,x+dx,y+dy+u*.005f,p)
                    p.color=alpha(Color.WHITE,55)
                    canvas.drawLine(x,y,x+dx,y+dy,p)
                }
            }
        }
    }


    private var filteredSource: Bitmap? = null
    private var filtered: Bitmap? = null
    private var filterMode = ""
    private fun drawArtworkContent(canvas: Canvas, rect: RectF) {
        val mode = effectiveStyle()
        val srcImage = cover
        val bmp = if (srcImage != null && !srcImage.isRecycled &&
            (mode == AppTheme.COVER_STYLE_ART_BLUR || mode == AppTheme.COVER_STYLE_ART_PIXEL)) {
            if (srcImage !== filteredSource || mode != filterMode) {
                filterMode = mode
                filteredSource = srcImage
                val side = if (mode == AppTheme.COVER_STYLE_ART_PIXEL) 24 else 13
                val longest = max(srcImage.width, srcImage.height)
                filtered = Bitmap.createScaledBitmap(srcImage, max(1, side * srcImage.width / longest),
                    max(1, side * srcImage.height / longest), true)
            }
            filtered
        } else srcImage
        if (bmp != null && !bmp.isRecycled) {
            val bw = bmp.width.toFloat()
            val bh = bmp.height.toFloat()
            val targetAspect = rect.width() / rect.height().coerceAtLeast(1f)
            val srcAspect = bw / bh.coerceAtLeast(1f)
            val src: Rect
            if (srcAspect > targetAspect) {
                val cropW = (bh * targetAspect).toInt().coerceAtLeast(1)
                val left = ((bw - cropW) / 2f).toInt().coerceAtLeast(0)
                src = Rect(left, 0, (left + cropW).coerceAtMost(bmp.width), bmp.height)
            } else {
                val cropH = (bw / targetAspect).toInt().coerceAtLeast(1)
                val top = ((bh - cropH) / 2f).toInt().coerceAtLeast(0)
                src = Rect(0, top, bmp.width, (top + cropH).coerceAtMost(bmp.height))
            }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            paint.isFilterBitmap = mode != AppTheme.COVER_STYLE_ART_PIXEL
            // Keep wide and portrait jackets intact. The neutral mount fills unused
            // space within the selected silhouette without stretching the image.
            if (mode == "print" || srcAspect / targetAspect !in .82f..1.22f) {
                if (mode != "print") {
                    paint.color = ThemeUi.blend(theme.surface, theme.background, .4f)
                    canvas.drawRect(rect, paint)
                    paint.color = Color.WHITE
                }
                val fit = min(rect.width()/bw,rect.height()/bh)
                val dx = bw*fit/2
                val dy = bh*fit/2
                canvas.drawBitmap(bmp,null,RectF(rect.centerX()-dx,rect.centerY()-dy,rect.centerX()+dx,rect.centerY()+dy),paint)
            } else canvas.drawBitmap(bmp, src, rect, paint)
        } else {
            if (placeholder == null || placeholderSeed != seedText) {
                placeholder = PlaceholderArtDrawable(theme, seedText)
                placeholderSeed = seedText
            }
            val ph = placeholder
            if (ph != null) {
                ph.setBounds(rect.left.toInt(), rect.top.toInt(), rect.right.toInt(), rect.bottom.toInt())
                ph.draw(canvas)
            }
        }
    }

    private fun drawVinyl(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        val t = (timeMs % 3600000L) / 1000f
        // Shadow
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG)
        shadow.shader = RadialGradient(cx, cy + radius * 0.85f, radius * 1.2f,
            intArrayOf(alpha(0x000000, 160), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        canvas.save()
        canvas.scale(1f, 0.28f, cx, cy + radius * 0.85f)
        canvas.drawCircle(cx, cy + radius * 0.85f, radius * 1.2f, shadow)
        canvas.restore()

        if (theme.glow) {
            val glow = Paint(Paint.ANTI_ALIAS_FLAG)
            glow.shader = RadialGradient(cx, cy, radius * 1.35f,
                intArrayOf(alpha(theme.accent, 80), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
            canvas.drawCircle(cx, cy, radius * 1.35f, glow)
        }

        val disc = Paint(Paint.ANTI_ALIAS_FLAG)
        disc.shader = RadialGradient(cx - radius * 0.3f, cy - radius * 0.35f, radius * 1.7f,
            intArrayOf(0xFF2A2A2E.toInt(), 0xFF101012.toInt(), 0xFF030303.toInt()),
            floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, radius, disc)

        // Grooves
        val groove = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        var r = radius * 0.90f
        var idx = 0
        while (r > radius * 0.40f) {
            groove.color = alpha(0xFFFFFFFF.toInt(), if (idx % 3 == 0) 26 else 13)
            groove.strokeWidth = max(1f, radius * 0.006f)
            canvas.drawCircle(cx, cy, r, groove)
            r -= radius * 0.045f
            idx++
        }

        // Rotating sheen + label artwork
        canvas.save()
        canvas.rotate(rotation, cx, cy)
        val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
        sheen.shader = SweepGradient(cx, cy,
            intArrayOf(Color.TRANSPARENT, alpha(0xFFFFFFFF.toInt(), 46), Color.TRANSPARENT, Color.TRANSPARENT, alpha(0xFFFFFFFF.toInt(), 28), Color.TRANSPARENT),
            floatArrayOf(0f, 0.12f, 0.28f, 0.55f, 0.72f, 0.9f))
        canvas.drawCircle(cx, cy, radius, sheen)

        val labelR = radius * 0.60f
        val labelClip = Path().apply { addCircle(cx, cy, labelR, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(labelClip)
        val labelRect = RectF(cx - labelR, cy - labelR, cx + labelR, cy + labelR)
        drawArtworkContent(canvas, labelRect)
        canvas.restore()
        val labelRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = alpha(theme.accent, 210)
            strokeWidth = max(1.5f, radius * 0.022f)
        }
        canvas.drawCircle(cx, cy, labelR, labelRing)
        canvas.restore()

        // Spindle hole
        val hole = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0A0A0A.toInt() }
        canvas.drawCircle(cx, cy, radius * 0.055f, hole)
        val holeRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = alpha(theme.accent, 160)
            strokeWidth = max(1.2f, radius * 0.015f)
        }
        canvas.drawCircle(cx, cy, radius * 0.055f, holeRing)
        val shine = Paint(Paint.ANTI_ALIAS_FLAG)
        shine.shader = RadialGradient(cx - radius * 0.1f, cy - radius * 0.1f, radius * 0.10f,
            intArrayOf(alpha(0xFFFFFFFF.toInt(), 150), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, radius * 0.10f, shine)
        if (animateAllowed && playing) {
            val pulse = 0.5f + 0.5f * sin(t * 2f)
            val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = alpha(theme.playing, (40 + pulse * 70).toInt())
                strokeWidth = max(1.2f, radius * 0.012f)
            }
            canvas.drawCircle(cx, cy, radius * 1.02f, ring)
        }
    }
}
