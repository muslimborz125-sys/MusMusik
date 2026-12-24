package com.musmusik.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.media.audiofx.Visualizer
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Real audio analysis using Android's [Visualizer] attached to the
 * MediaPlayer audio session. All values come from the actual played PCM/FFT;
 * nothing is simulated. If the platform refuses access (e.g. missing
 * RECORD_AUDIO permission) the engine stays inactive and views show a neutral
 * idle state instead of fake motion.
 */
object AudioVisualizerEngine {
    const val BAND_COUNT = 64

    private var visualizer: Visualizer? = null
    private var attachedSession = 0
    private var enabled = false
    private var lastError: String = ""

    private val bands = FloatArray(BAND_COUNT)
    private val newBands = FloatArray(BAND_COUNT)
    private val edges = IntArray(BAND_COUNT + 1)
    private var lastBins = 0
    private var lastRate = 0
    private var bassEnd = 1
    private var midEnd = 2
    private var failedSession = -1
    private var retryAt = 0L
    private val waveform = FloatArray(256)
    private val lock = Any()

    @Volatile var level: Float = 0f; private set
    @Volatile var bass: Float = 0f; private set
    @Volatile var mid: Float = 0f; private set
    @Volatile var treble: Float = 0f; private set
    @Volatile var isActive: Boolean = false; private set

    val error: String get() = lastError

    fun attach(context: Context, sessionId: Int): Boolean {
        if (sessionId == 0) return false
        synchronized(this) {
            if (enabled && attachedSession == sessionId && visualizer != null) return true
            if (sessionId == failedSession && android.os.SystemClock.elapsedRealtime() < retryAt) return false
            releaseInternal()
            return try {
                val sizeRange = Visualizer.getCaptureSizeRange()
                val captureSize = sizeRange[1].coerceAtMost(1024).coerceAtLeast(256)
                val v = Visualizer(sessionId)
                visualizer = v
                check(v.setCaptureSize(captureSize) == Visualizer.SUCCESS)
                val result = v.setDataCaptureListener(
                    object : Visualizer.OnDataCaptureListener {
                        override fun onWaveFormDataCapture(
                            visualizer: Visualizer?, waveForm: ByteArray?, samplingRate: Int
                        ) {
                            if (visualizer !== v || this@AudioVisualizerEngine.visualizer !== v || waveForm == null || waveForm.isEmpty()) return
                            synchronized(lock) {
                                val n = min(waveform.size, waveForm.size)
                                for (i in 0 until n) {
                                    // Android delivers unsigned 8-bit PCM. Silence is 128.
                                    val sample = waveForm[i * waveForm.size / n].toInt() and 255
                                    waveform[i] = (sample - 128) / 128f
                                }
                            }
                        }

                        override fun onFftDataCapture(
                            visualizer: Visualizer?, fft: ByteArray?, samplingRate: Int
                        ) {
                            if (this@AudioVisualizerEngine.visualizer !== v || fft == null || fft.size < 4) return
                            processFft(fft, samplingRate)
                        }
                    },
                    Visualizer.getMaxCaptureRate() * 3 / 4,
                    true,
                    true
                )
                check(result == Visualizer.SUCCESS && v.setEnabled(true) == Visualizer.SUCCESS)
                failedSession = -1
                attachedSession = sessionId
                enabled = true
                isActive = true
                lastError = ""
                true
            } catch (e: Throwable) {
                lastError = e.message ?: e.javaClass.simpleName
                releaseInternal()
                failedSession = sessionId
                retryAt = android.os.SystemClock.elapsedRealtime() + 5000L
                false
            }
        }
    }

    private fun processFft(fft: ByteArray, samplingRate: Int) {
        val bins = fft.size / 2
        if (bins <= 0) return
        // The callback rate is expressed in milli-Hz. Rebuild only on format change.
        if (lastBins != bins || lastRate != samplingRate) {
            lastBins = bins
            lastRate = samplingRate
            val hzPerBin = samplingRate.coerceAtLeast(1) / 1000f / fft.size
            for (i in edges.indices) {
                edges[i] = bins.toFloat().pow(i / BAND_COUNT.toFloat()).toInt().coerceIn(1, bins)
            }
            bassEnd = edges.count { it * hzPerBin < 180f }.coerceIn(1, BAND_COUNT - 2)
            midEnd = edges.count { it * hzPerBin < 3500f }.coerceIn(bassEnd + 1, BAND_COUNT - 1)
        }
        for (b in 0 until BAND_COUNT) {
            val i0 = edges[b].coerceAtMost(bins - 1)
            val i1 = edges[b + 1].coerceIn(i0 + 1, bins)
            var sum = 0f
            var count = 0
            for (i in i0 until i1) {
                val re = fft[i * 2].toInt()
                val im = fft[i * 2 + 1].toInt()
                sum += hypot(re.toDouble(), im.toDouble()).toFloat()
                count++
            }
            val mag = if (count > 0) sum / count else 0f
            // Normalize 8-bit FFT magnitudes into a pleasant 0..1 range.
            var norm = (mag / 70f).coerceIn(0f, 1f)
            // Slight perceptual tilt so treble isn't invisible.
            norm = (norm * (1f + b / BAND_COUNT.toFloat() * 0.6f)).coerceIn(0f, 1f)
            newBands[b] = norm
        }
        var bassSum = 0f; var midSum = 0f; var trebleSum = 0f
        for (b in 0 until BAND_COUNT) {
            when {
                b < bassEnd -> bassSum += newBands[b]
                b < midEnd -> midSum += newBands[b]
                else -> trebleSum += newBands[b]
            }
        }
        val newBass = (bassSum / bassEnd).coerceIn(0f, 1f)
        val newMid = (midSum / (midEnd - bassEnd)).coerceIn(0f, 1f)
        val newTreble = (trebleSum / (BAND_COUNT - midEnd)).coerceIn(0f, 1f)
        val newLevel = ((newBass + newMid + newTreble) / 3f).coerceIn(0f, 1f)
        synchronized(lock) {
            for (i in 0 until BAND_COUNT) {
                val target = newBands[i]
                val cur = bands[i]
                // fast attack, gentle release
                bands[i] = if (target > cur) cur + (target - cur) * 0.65f
                else cur + (target - cur) * 0.16f
            }
        }
        level = if (newLevel > level) level + (newLevel - level) * 0.6f else level + (newLevel - level) * 0.12f
        bass = if (newBass > bass) bass + (newBass - bass) * 0.7f else bass + (newBass - bass) * 0.12f
        mid = if (newMid > mid) mid + (newMid - mid) * 0.6f else mid + (newMid - mid) * 0.12f
        treble = if (newTreble > treble) treble + (newTreble - treble) * 0.6f else treble + (newTreble - treble) * 0.15f
    }

    /** Decays values to zero when playback is paused/stopped. */
    fun decay() {
        synchronized(lock) {
            for (i in 0 until BAND_COUNT) bands[i] *= 0.82f
            for (i in 0 until waveform.size) waveform[i] *= 0.8f
        }
        level *= 0.8f; bass *= 0.8f; mid *= 0.8f; treble *= 0.8f
    }

    fun copyBands(count: Int, out: FloatArray = FloatArray(count)): FloatArray {
        synchronized(lock) {
            if (count <= 0) return out
            for (i in 0 until count) {
                val pos = i * (BAND_COUNT - 1) / max(1, count - 1).toFloat()
                val lo = pos.toInt().coerceIn(0, BAND_COUNT - 1)
                val hi = (lo + 1).coerceAtMost(BAND_COUNT - 1)
                val f = pos - lo
                out[i] = (bands[lo] * (1f - f) + bands[hi] * f).coerceIn(0f, 1f)
            }
        }
        return out
    }

    fun copyWaveform(count: Int, out: FloatArray = FloatArray(count)): FloatArray {
        synchronized(lock) {
            if (count <= 0) return out
            for (i in 0 until count) {
                val pos = i * (waveform.size - 1) / max(1, count - 1).toFloat()
                val lo = pos.toInt().coerceIn(0, waveform.size - 1)
                val hi = (lo + 1).coerceAtMost(waveform.size - 1)
                val f = pos - lo
                out[i] = waveform[lo] * (1f - f) + waveform[hi] * f
            }
        }
        return out
    }

    fun release() {
        synchronized(this) {
            releaseInternal()
        }
    }

    private fun releaseInternal() {
        try {
            visualizer?.enabled = false
        } catch (_: Throwable) {
        }
        try {
            visualizer?.release()
        } catch (_: Throwable) {
        }
        visualizer = null
        enabled = false
        isActive = false
        attachedSession = 0
        synchronized(lock) {
            for (i in 0 until BAND_COUNT) bands[i] = 0f
            for (i in 0 until waveform.size) waveform[i] = 0f
        }
        level = 0f; bass = 0f; mid = 0f; treble = 0f
    }
}

/**
 * Audio-reactive visualizer with many genuinely different render modes.
 * Every shape is driven by real FFT/waveform data from [AudioVisualizerEngine].
 */
class VisualizerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {
    private var theme: AppTheme = defaultTheme()
    private var mode: String = AppTheme.VIS_BARS
    private var playing = false
    private var attached = false
    private var windowVisible = true
    private var effectsOff = false
    private var reducedMotion = false
    private var accentOverride: Int? = null
    private var secondaryOverride: Int? = null
    private var stageCx = -1f
    private var stageCy = -1f
    private var stageRadius = -1f
    private var timeMs = 0L
    private var decayTicks = 0

    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            if (!attached || !windowVisible || !shouldTick()) return
            val now = android.os.SystemClock.uptimeMillis()
            if (!playing) {
                if (decayTicks > 0) {
                    AudioVisualizerEngine.decay()
                    decayTicks--
                }
            }
            timeMs = now
            invalidate()
            if (playing) {
                val delay = if (effectsOff) 90L else if (reducedMotion) 66L else 33L
                handler.postDelayed(this, delay)
            } else if (decayTicks > 0) {
                handler.postDelayed(this, 50L)
            }
        }
    }

    private fun shouldTick(): Boolean =
        isShown && !effectsOff && mode != AppTheme.VIS_OFF && (playing || decayTicks > 0)

    private fun updateTicker() {
        handler.removeCallbacks(ticker)
        if (attached && windowVisible && shouldTick()) {
            timeMs = android.os.SystemClock.uptimeMillis()
            handler.post(ticker)
        }
    }

    private val bandsBuffer = FloatArray(64)
    private val waveBuffer = FloatArray(64)
    private val silentBuffer = FloatArray(64)
    private val detailPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trace = Path()
    private var sampleFrame = false

    /** Fixed still for catalog swatches only. Playback never calls this method. */
    internal fun setPreviewSample() {
        check(!isAttachedToWindow)
        sampleFrame = true
        for (i in bandsBuffer.indices) {
            bandsBuffer[i] = .12f + .78f * abs(sin(i * .83f) * cos(i * .128f))
            waveBuffer[i] = sin(i * .38f) * cos(i * .15f)
        }
    }

    fun setTheme(theme: AppTheme) {
        this.theme = theme
        invalidate()
    }

    fun setMode(mode: String) {
        if (this.mode == mode) return
        this.mode = mode
        updateTicker()
        invalidate()
    }

    fun setPlaying(playing: Boolean) {
        if (this.playing == playing) return
        this.playing = playing
        if (playing) decayTicks = 0 else if (decayTicks == 0) decayTicks = 18
        updateTicker()
        invalidate()
    }

    fun setEffectsOff(off: Boolean) {
        if (effectsOff == off) return
        effectsOff = off
        updateTicker()
        invalidate()
    }

    fun setReducedMotion(reduced: Boolean) {
        reducedMotion = reduced
    }

    fun setColorOverrides(accent: Int?, secondary: Int?) {
        accentOverride = accent
        secondaryOverride = secondary
        invalidate()
    }

    /** Center and radius for circular visualizers (in view coordinates). */
    fun setStage(cx: Float, cy: Float, radius: Float) {
        stageCx = cx; stageCy = cy; stageRadius = radius
        invalidate()
    }

    fun clearStage() {
        stageCx = -1f; stageCy = -1f; stageRadius = -1f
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

    private fun accent(): Int = accentOverride ?: theme.accent
    private fun secondary(): Int = secondaryOverride ?: theme.accentSecondary
    private fun playingAccent(): Int = theme.playing

    private fun alpha(c: Int, a: Int): Int =
        Color.argb(a.coerceIn(0, 255), Color.red(c), Color.green(c), Color.blue(c))

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (mode == AppTheme.VIS_OFF) return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val active = sampleFrame || ((playing || decayTicks > 0) && !effectsOff && AudioVisualizerEngine.isActive)
        val bands = if (sampleFrame) bandsBuffer else if (active) AudioVisualizerEngine.copyBands(64, bandsBuffer) else silentBuffer
        val wave = if (sampleFrame) waveBuffer else if (active) AudioVisualizerEngine.copyWaveform(64, waveBuffer) else silentBuffer
        val level = if (sampleFrame) .48f else if (active) AudioVisualizerEngine.level else 0f
        val bass = if (sampleFrame) .68f else if (active) AudioVisualizerEngine.bass else 0f
        val mid = if (sampleFrame) .42f else if (active) AudioVisualizerEngine.mid else 0f
        val treble = if (sampleFrame) .26f else if (active) AudioVisualizerEngine.treble else 0f
        val t = if (!active || reducedMotion) 0f else (timeMs % 3600000L) / 1000f
        val cx = if (stageCx >= 0f) stageCx else w / 2f
        val cy = if (stageCy >= 0f) stageCy else h / 2f
        val baseR = if (stageRadius > 0f) stageRadius else min(w, h) * 0.24f
        when (mode) {
            AppTheme.VIS_BARS -> drawBars(canvas, w, h, bands, active)
            AppTheme.VIS_MIRROR -> drawMirror(canvas, w, h, bands, active)
            AppTheme.VIS_CIRCLE -> drawCircle(canvas, cx, cy, baseR, bands, t, active)
            AppTheme.VIS_RADIAL -> drawRadial(canvas, cx, cy, baseR, bands, t, active)
            AppTheme.VIS_RINGS -> drawRings(canvas, cx, cy, baseR, bass, mid, level, t, active)
            AppTheme.VIS_WAVE -> drawWave(canvas, w, h, wave, level, active)
            AppTheme.VIS_LIQUID -> drawLiquid(canvas, cx, cy, baseR, bands, bass, level, t, active)
            AppTheme.VIS_PARTICLES -> drawParticles(canvas, cx, cy, baseR, bands, bass, level, treble, t, active)
            AppTheme.VIS_SHAPES -> drawShapes(canvas, cx, cy, baseR, bass, mid, treble, level, t, active)
            AppTheme.VIS_LINES -> drawLines(canvas, w, h, bands, level, t, active)
            AppTheme.VIS_SPECTRUM_WAVE -> drawSpectrumWave(canvas, w, h, bands, active)
            AppTheme.VIS_AMBIENT -> drawAmbient(canvas, w, h, bass, mid, treble, level, t, active)
            AppTheme.VIS_AMBIENT_NOVA, AppTheme.VIS_BASS_HIT, AppTheme.VIS_FREQUENCY_BAND,
            AppTheme.VIS_SPATIAL_3D, AppTheme.VIS_WAVE_PARTICLE, AppTheme.VIS_GRADIENT_RIPPLES,
            AppTheme.VIS_DIAMOND_PATTERN, AppTheme.VIS_HEART_BEAT, "meter" ->
                drawStudio(canvas, w, h, cx, cy, baseR, bands, wave, bass, mid, treble)
            else -> drawBars(canvas, w, h, bands, active)
        }
    }

    /** Extra modes use the same frame and filters as the original spectrum. */
    private fun drawStudio(c: Canvas, w: Float, h: Float, x: Float, y: Float, radius: Float,
                           band: FloatArray, wave: FloatArray, low: Float, body: Float, high: Float) {
        val p = detailPaint
        p.reset()
        p.isAntiAlias = true
        p.strokeCap = Paint.Cap.ROUND
        p.strokeWidth = max(1.5f, min(w, h) * .012f)
        p.style = Paint.Style.STROKE
        val r = min(radius, min(w, h) * .38f)
        when (mode) {
            "meter" -> {
                // Both dials measure frequency groups, never fictitious stereo channels.
                for (i in 0..1) {
                    val ox = w * if (i == 0) .247f else .753f
                    val length = min(w * .245f, h * 1.04f)
                    val pivot = h * 1.18f
                    p.style = Paint.Style.FILL
                    p.color = alpha(theme.surface, 218)
                    c.drawRoundRect(ox - w * .235f, 0f, ox + w * .235f, h, h * .09f, h * .09f, p)
                    for (j in 0..24) {
                        val angle = (j - 12) * .07f
                        val inner = length * if (j % 4 == 0) .84f else .94f
                        p.strokeWidth = if (j % 4 == 0) h * .017f else h * .008f
                        p.color = if (j > 19) 0xfffa6141.toInt() else accent()
                        c.drawLine(ox + sin(angle) * length, pivot - cos(angle) * length,
                            ox + sin(angle) * inner, pivot - cos(angle) * inner, p)
                    }
                    val v = if (i == 0) low else (body + high) * .7f
                    val a = -.84f + 1.68f * kotlin.math.sqrt(v.coerceIn(0f, 1f))
                    p.color = theme.textPrimary
                    p.strokeWidth = h * .017f
                    c.drawLine(ox, pivot, ox + sin(a) * length, pivot - cos(a) * length, p)
                    p.textSize = h * .135f
                    p.textAlign = Paint.Align.CENTER
                    p.typeface = android.graphics.Typeface.MONOSPACE
                    c.drawText(if (i == 0) "LOW" else "MID • HIGH", ox, h * .84f, p)
                }
            }
            AppTheme.VIS_FREQUENCY_BAND -> {
                p.style = Paint.Style.FILL
                for (i in 0 until 32) {
                    val count = (kotlin.math.sqrt(band[i * 2]) * 10).toInt()
                    for (j in 0..count) {
                        p.color = if (j > 7) secondary() else alpha(accent(), 100 + j * 18)
                        c.drawRect(i * w / 32, h - (j + .85f) * h / 11, (i + .78f) * w / 32, h - j * h / 11, p)
                    }
                }
            }
            AppTheme.VIS_SPATIAL_3D -> {
                for (k in 6 downTo 0) {
                    trace.rewind()
                    p.color = alpha(ThemeUi.blend(accent(), secondary(), k / 6f), 250 - k * 28)
                    for (i in 0..45) {
                        val px = w * (.065f + (i / 45f - .5f) * (.86f - .04f * k) + .43f + k * .008f)
                        val py = h * (.96f - .07f * k - kotlin.math.sqrt(band[i + k * 3]) * .51f)
                        if (i == 0) trace.moveTo(px, py) else trace.lineTo(px, py)
                    }
                    c.drawPath(trace, p)
                }
            }
            AppTheme.VIS_WAVE_PARTICLE, AppTheme.VIS_HEART_BEAT -> {
                trace.rewind()
                p.strokeWidth = max(1.4f, h * .021f)
                for (i in wave.indices) {
                    val px = w * i / wave.lastIndex
                    val py = h * (.5f - wave[i] * .46f)
                    if (mode == AppTheme.VIS_WAVE_PARTICLE) {
                        p.color = ThemeUi.blend(accent(), secondary(), i / 63f)
                        p.style = Paint.Style.FILL
                        c.drawCircle(px, py, h * (.011f + band[i] * .056f), p)
                    } else {
                        val taper = 1f - abs(i / 31.5f - 1f)
                        val v = h * .5f + (py - h * .5f) * taper * taper
                        if (i == 0) trace.moveTo(px, v) else trace.lineTo(px, v)
                    }
                }
                p.color = accent()
                c.drawPath(trace, p)
            }
            AppTheme.VIS_GRADIENT_RIPPLES -> {
                for (i in 0..3) {
                    p.color = alpha(ThemeUi.blend(accent(), secondary(), i / 3f), 200 - i * 36)
                    val rx = r * (1.01f + i * .074f + band[i * 14] * .12f)
                    c.drawOval(x - rx, y - rx * .9f, x + rx, y + rx * .9f, p)
                }
            }
            AppTheme.VIS_BASS_HIT -> {
                p.color = alpha(accent(), 60 + (low * 180).toInt())
                p.strokeWidth = r * (.015f + low * .14f)
                c.drawCircle(x, y, r * (1.01f + low * .2f), p)
                p.color = secondary()
                p.strokeWidth = r * .014f
                c.drawCircle(x, y, r * (1.12f + body * .18f), p)
            }
            AppTheme.VIS_DIAMOND_PATTERN -> {
                for (i in 0..2) {
                    c.save()
                    c.rotate(45f + (i - 1) * (8f + high * 28f), x, y)
                    val side = r * (.76f + i * .08f + band[6 + i * 20] * .12f)
                    p.color = alpha(if (i == 1) accent() else secondary(), 205 - i * 35)
                    c.drawRect(x - side, y - side, x + side, y + side, p)
                    c.restore()
                }
            }
            else -> {
                for (i in band.indices) {
                    val a = i * .09817477f
                    val f = 1.03f + .28f * band[i]
                    p.color = alpha(if (i % 3 == 0) secondary() else accent(), 95 + (155 * band[i]).toInt())
                    p.strokeWidth = r * (.008f + high * .022f)
                    c.drawLine(x + r * cos(a), y + r * sin(a), x + f * r * cos(a), y + f * r * sin(a), p)
                    c.drawCircle(x + f * r * cos(a), y + f * r * sin(a), r * (.013f + band[i] * .02f), p)
                }
            }
        }
    }


    private fun drawBars(c: Canvas, w: Float, h: Float, bands: FloatArray, active: Boolean) {
        val n = 36
        val gap = w * 0.004f
        val bw = (w - gap * (n - 1)) / n
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, h, 0f, h * 0.25f,
            intArrayOf(accent(), secondary(), playingAccent()), null, Shader.TileMode.CLAMP)
        for (i in 0 until n) {
            val v = sample(bands, i, n)
            val bh = if (active) max(2f, h * 0.08f + h * 0.62f * v) else 2f
            val x = i * (bw + gap)
            c.drawRoundRect(x, h - bh, x + bw, h, bw * 0.45f, bw * 0.45f, p)
        }
    }

    private fun drawMirror(c: Canvas, w: Float, h: Float, bands: FloatArray, active: Boolean) {
        val n = 44
        val gap = w * 0.003f
        val bw = (w - gap * (n - 1)) / n
        val mid = h / 2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, w, 0f,
            intArrayOf(accent(), secondary(), accent()), null, Shader.TileMode.CLAMP)
        for (i in 0 until n) {
            val idx = if (i < n / 2) i else n - 1 - i
            val v = sample(bands, idx, n / 2)
            val bh = if (active) max(1.5f, h * 0.05f + h * 0.42f * v) else 1.5f
            val x = i * (bw + gap)
            c.drawRoundRect(x, mid - bh, x + bw, mid + bh, bw * 0.45f, bw * 0.45f, p)
        }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = alpha(playingAccent(), 80); strokeWidth = 1.2f
        }
        c.drawLine(0f, mid, w, mid, line)
    }

    private fun drawCircle(c: Canvas, cx: Float, cy: Float, r: Float, bands: FloatArray, t: Float, active: Boolean) {
        val n = 64
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
            style = Paint.Style.STROKE
        }
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = alpha(accent(), 45)
            strokeWidth = r * 0.06f
        }
        if (active) c.drawCircle(cx, cy, r * 1.02f, glow)
        for (i in 0 until n) {
            val ang = (i.toFloat() / n) * (PI * 2).toFloat() - (if (reducedMotion) 0f else t * 0.15f)
            val v = sample(bands, i, n)
            val len = if (active) r * (0.08f + 0.42f * v) else r * 0.06f
            val r0 = r * 1.06f
            val r1 = r0 + len
            val x0 = cx + cos(ang) * r0
            val y0 = cy + sin(ang) * r0
            val x1 = cx + cos(ang) * r1
            val y1 = cy + sin(ang) * r1
            p.color = if (i % 2 == 0) accent() else secondary()
            p.alpha = (140 + 115 * v).toInt().coerceIn(0, 255)
            p.strokeWidth = max(2f, r * 0.035f)
            c.drawLine(x0, y0, x1, y1, p)
        }
        // baseline ring
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = alpha(secondary(), 60)
            strokeWidth = max(1.2f, r * 0.012f)
        }
        c.drawCircle(cx, cy, r * 1.06f, ring)
    }

    private fun drawRadial(c: Canvas, cx: Float, cy: Float, r: Float, bands: FloatArray, t: Float, active: Boolean) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        for (layer in 0 until 4) {
            val path = Path()
            val n = 72
            val baseR = r * (1.15f + layer * 0.22f)
            for (i in 0..n) {
                val ang = i.toFloat() / n * (PI * 2).toFloat()
                val v = sample(bands, (i + layer * 7) % 64, 64)
                val rr = baseR + (if (active) r * 0.22f * v else 0f) * (1f - layer * 0.15f)
                val x = cx + cos(ang) * rr
                val y = cy + sin(ang) * rr
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            p.color = alpha(if (layer % 2 == 0) accent() else secondary(), 110 - layer * 22)
            p.strokeWidth = max(1.5f, r * 0.018f)
            c.drawPath(path, p)
        }
        if (active) {
            val fill = Paint(Paint.ANTI_ALIAS_FLAG)
            fill.shader = RadialGradient(cx, cy, r * 1.5f,
                intArrayOf(alpha(accent(), 35), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, r * 1.5f, fill)
        }
    }

    private fun drawRings(c: Canvas, cx: Float, cy: Float, r: Float, bass: Float, mid: Float, level: Float, t: Float, active: Boolean) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val pulse = if (active) bass else 0f
        for (i in 0 until 5) {
            val rr = r * (1.08f + i * 0.18f) + (if (active) r * 0.22f * pulse * (1f - i * 0.12f) else 0f)
            p.color = alpha(if (i % 2 == 0) accent() else secondary(), (150 - i * 24).coerceAtLeast(20))
            p.strokeWidth = max(1.5f, r * (0.035f - i * 0.004f) * (0.7f + pulse * 0.8f))
            c.drawCircle(cx, cy, rr, p)
        }
        if (active) {
            val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                color = alpha(playingAccent(), 200)
                strokeWidth = max(2f, r * 0.03f)
            }
            val sweep = 40f + 220f * mid
            val rot = if (reducedMotion) 0f else t * 24f
            c.drawArc(RectF(cx - r * 1.3f, cy - r * 1.3f, cx + r * 1.3f, cy + r * 1.3f),
                rot, sweep, false, arc)
        }
    }

    private fun drawWave(c: Canvas, w: Float, h: Float, wave: FloatArray, level: Float, active: Boolean) {
        val mid = h / 2f
        val n = 64
        val path = Path()
        val fill = Path()
        for (i in 0 until n) {
            val x = i * w / (n - 1).toFloat()
            val sample = if (active) wave[i] else 0f
            val y = mid + sample * h * 0.42f
            if (i == 0) {
                path.moveTo(x, y)
                fill.moveTo(x, mid)
                fill.lineTo(x, y)
            } else {
                path.lineTo(x, y)
                fill.lineTo(x, y)
            }
        }
        fill.lineTo(w, mid)
        fill.close()
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        fillPaint.shader = LinearGradient(0f, 0f, 0f, h,
            intArrayOf(alpha(accent(), 80), alpha(secondary(), 20)), null, Shader.TileMode.CLAMP)
        c.drawPath(fill, fillPaint)
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = max(2.5f, h * 0.035f)
            color = accent()
        }
        if (active && level > 0.02f) {
            line.setShadowLayer(12f, 0f, 0f, alpha(secondary(), 180))
        }
        c.drawPath(path, line)
        val base = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = alpha(secondary(), 50); strokeWidth = 1.2f }
        c.drawLine(0f, mid, w, mid, base)
    }

    private fun drawLiquid(c: Canvas, cx: Float, cy: Float, r: Float, bands: FloatArray, bass: Float, level: Float, t: Float, active: Boolean) {
        val n = 48
        val path = Path()
        val pulse = if (active) 1f + bass * 0.22f else 1f
        for (i in 0..n) {
            val ang = i.toFloat() / n * (PI * 2).toFloat()
            val v = sample(bands, i % 64, 64)
            val wobble = if (active) r * (0.10f + 0.26f * v) else r * 0.03f
            val rr = r * 0.92f * pulse + wobble + sin(ang * 3f + (if (reducedMotion) 0f else t * 1.2f)) * r * (if (active) 0.05f + level * 0.08f else 0.01f)
            val x = cx + cos(ang) * rr
            val y = cy + sin(ang) * rr
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        fill.shader = RadialGradient(cx - r * 0.3f, cy - r * 0.35f, r * 2.1f,
            intArrayOf(alpha(0xFFFFFFFF.toInt(), 80), alpha(accent(), 130), alpha(secondary(), 45)),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        c.drawPath(path, fill)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = alpha(0xFFFFFFFF.toInt(), 110)
            strokeWidth = max(1.5f, r * 0.02f)
        }
        c.drawPath(path, stroke)
        // orbiting highlight
        val hx = cx + cos(t * 0.7f) * r * 0.55f
        val hy = cy + sin(t * 0.7f) * r * 0.55f
        val glow = Paint(Paint.ANTI_ALIAS_FLAG)
        glow.shader = RadialGradient(hx, hy, r * 0.45f,
            intArrayOf(alpha(0xFFFFFFFF.toInt(), 70), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        c.drawCircle(hx, hy, r * 0.45f, glow)
    }

    private fun drawParticles(c: Canvas, cx: Float, cy: Float, r: Float, bands: FloatArray, bass: Float, level: Float, treble: Float, t: Float, active: Boolean) {
        if (effectsOff && !active) return
        val rnd = Random((theme.id.hashCode() * 7).toLong())
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val count = if (effectsOff) 28 else 64
        for (i in 0 until count) {
            val baseAng = rnd.nextFloat() * (PI * 2).toFloat()
            val orbit = r * (0.45f + rnd.nextFloat() * 0.9f)
            val speed = 0.2f + rnd.nextFloat() * 0.8f
            val band = bands[(i * 7) % 64]
            val ang = baseAng + (if (reducedMotion) 0f else t * speed * (0.4f + level))
            val rr = orbit * (1f + (if (active) bass * 0.25f + band * 0.25f else 0f))
            val x = cx + cos(ang) * rr
            val y = cy + sin(ang) * rr
            val size = (1.2f + rnd.nextFloat() * 2.6f) * (1f + (if (active) level * 1.8f + treble else 0f))
            val a = if (active) (60 + 180 * band + 60 * level).toInt().coerceIn(25, 255) else 35
            p.color = alpha(if (i % 3 == 0) secondary() else accent(), a)
            c.drawCircle(x, y, size, p)
            if (i % 5 == 0 && active && !effectsOff) {
                val nextAng = ang + 0.25f
                val nx = cx + cos(nextAng) * rr
                val ny = cy + sin(nextAng) * rr
                p.style = Paint.Style.STROKE
                p.strokeWidth = 1.2f
                p.color = alpha(playingAccent(), (40 + 90 * band).toInt().coerceIn(0, 255))
                c.drawLine(x, y, nx, ny, p)
                p.style = Paint.Style.FILL
            }
        }
        if (active) {
            val glow = Paint(Paint.ANTI_ALIAS_FLAG)
            glow.shader = RadialGradient(cx, cy, r * 1.8f,
                intArrayOf(alpha(accent(), (40 + 60 * bass).toInt()), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, r * 1.8f, glow)
        }
    }

    private fun drawShapes(c: Canvas, cx: Float, cy: Float, r: Float, bass: Float, mid: Float, treble: Float, level: Float, t: Float, active: Boolean) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 7) {
            val ang = i * (PI * 2 / 7).toFloat() + (if (reducedMotion) 0f else t * (0.12f + i * 0.02f))
            val dist = r * (0.9f + i * 0.13f) * (1f + (if (active) level * 0.16f else 0f))
            val x = cx + cos(ang) * dist
            val y = cy + sin(ang) * dist
            val size = r * (0.12f + i * 0.015f) * (1f + (if (active) bass * 0.7f + treble * 0.3f else 0f))
            val sides = 3 + (i % 4)
            val path = Path()
            val rot = if (reducedMotion) 0f else t * (0.4f + i * 0.1f) * (if (active) 1f + level * 2f else 0.2f)
            for (s in 0 until sides) {
                val a = rot + s * (PI * 2 / sides).toFloat()
                val px = x + cos(a) * size
                val py = y + sin(a) * size
                if (s == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            path.close()
            val col = if (i % 2 == 0) accent() else secondary()
            p.color = alpha(col, 120 + (if (active) (level * 120).toInt() else 0))
            p.strokeWidth = max(1.5f, r * 0.018f)
            c.drawPath(path, p)
            if (i % 3 == 0) {
                fill.color = alpha(col, if (active) 25 + (bass * 45).toInt() else 12)
                c.drawPath(path, fill)
            }
        }
        if (active) {
            val core = Paint(Paint.ANTI_ALIAS_FLAG)
            core.shader = RadialGradient(cx, cy, r * (0.5f + bass * 0.5f),
                intArrayOf(alpha(playingAccent(), 100), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, r * (0.5f + bass * 0.5f), core)
        }
    }

    private fun drawLines(c: Canvas, w: Float, h: Float, bands: FloatArray, level: Float, t: Float, active: Boolean) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
        }
        val n = 28
        for (i in 0 until n) {
            val v = sample(bands, i, n)
            val y = h * (i + 0.5f) / n
            val len = if (active) w * (0.06f + 0.44f * v) else w * 0.04f
            val fromLeft = i % 2 == 0
            val x0 = if (fromLeft) 0f else w
            val x1 = if (fromLeft) len else w - len
            p.color = alpha(if (i % 3 == 0) secondary() else accent(), (70 + 150 * v).toInt().coerceIn(20, 255))
            p.strokeWidth = max(1.5f, h * 0.012f)
            if (active && v > 0.2f) p.setShadowLayer(8f, 0f, 0f, alpha(playingAccent(), 120))
            else p.clearShadowLayer()
            c.drawLine(x0, y, x1, y, p)
        }
        if (active) {
            val sweepY = if (reducedMotion) h / 2f else ((t * 0.25f) % 1f) * h
            val sweep = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = alpha(0xFFFFFFFF.toInt(), 45 + (level * 90).toInt())
                strokeWidth = 1.5f
            }
            c.drawLine(0f, sweepY, w, sweepY, sweep)
        }
    }

    private fun drawSpectrumWave(c: Canvas, w: Float, h: Float, bands: FloatArray, active: Boolean) {
        val mid = h / 2f
        val n = 64
        val top = Path()
        val bottom = Path()
        for (i in 0 until n) {
            val x = i * w / (n - 1).toFloat()
            val v = if (active) bands[i] else 0f
            val amp = h * 0.42f * v
            if (i == 0) {
                top.moveTo(x, mid - amp)
                bottom.moveTo(x, mid + amp)
            } else {
                top.lineTo(x, mid - amp)
                bottom.lineTo(x, mid + amp)
            }
        }
        val shape = Path().apply {
            addPath(top)
            addPath(bottom)
            close()
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        fill.shader = LinearGradient(0f, 0f, w, 0f,
            intArrayOf(accent(), secondary(), playingAccent()), null, Shader.TileMode.CLAMP)
        fill.alpha = 150
        c.drawPath(shape, fill)
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = alpha(0xFFFFFFFF.toInt(), 120)
            strokeWidth = 1.6f
            strokeJoin = Paint.Join.ROUND
        }
        c.drawPath(top, line)
        c.drawPath(bottom, line)
        val center = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = alpha(secondary(), 60); strokeWidth = 1f }
        c.drawLine(0f, mid, w, mid, center)
    }

    private fun drawAmbient(c: Canvas, w: Float, h: Float, bass: Float, mid: Float, treble: Float, level: Float, t: Float, active: Boolean) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val blobs = listOf(
            Triple(w * 0.22f, h * 0.35f, bass),
            Triple(w * 0.78f, h * 0.28f, mid),
            Triple(w * 0.5f, h * 0.75f, treble),
            Triple(w * 0.85f, h * 0.8f, level)
        )
        for ((i, item) in blobs.withIndex()) {
            val (bx, by, v) = item
            val drift = if (reducedMotion) 0f else sin(t * (0.3f + i * 0.1f) + i) * w * 0.06f
            val radius = max(w, h) * (0.22f + (if (active) v * 0.25f else 0f))
            val col = when (i) { 0 -> accent(); 1 -> secondary(); 2 -> playingAccent(); else -> accent() }
            p.shader = RadialGradient(bx + drift, by, radius,
                intArrayOf(alpha(col, if (active) 85 + (v * 80).toInt() else 35), alpha(col, 22), Color.TRANSPARENT),
                floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            c.drawCircle(bx + drift, by, radius, p)
        }
    }

    private fun sample(bands: FloatArray, index: Int, count: Int): Float {
        if (bands.isEmpty()) return 0f
        val pos = (index % count) * bands.size / max(1, count).toFloat()
        val lo = pos.toInt().coerceIn(0, bands.size - 1)
        val hi = (lo + 1).coerceAtMost(bands.size - 1)
        val f = pos - lo
        return (bands[lo] * (1f - f) + bands[hi] * f).coerceIn(0f, 1f)
    }
}
