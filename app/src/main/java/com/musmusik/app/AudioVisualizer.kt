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
import kotlin.math.sqrt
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
        if (sessionId <= 0) return false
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

    internal fun processFft(fft: ByteArray, samplingRate: Int) {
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
        clearSignal()
    }

    internal fun clearSignal() {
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

    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            if (!attached || !windowVisible || !shouldTick()) return
            timeMs = android.os.SystemClock.uptimeMillis()
            invalidate()
            handler.nextPlayerFrame(this, if (reducedMotion || mode == "mini") 66L else 33L)
        }
    }

    private fun shouldTick(): Boolean =
        isShown && playing && !effectsOff && mode != AppTheme.VIS_OFF && AudioVisualizerEngine.isActive

    private fun updateTicker() {
        handler.removeCallbacks(ticker)
        if (attached && windowVisible && shouldTick()) {
            timeMs = android.os.SystemClock.uptimeMillis()
            handler.post(ticker)
        }
    }

    private val collection = CollectionSignal()
    private val individual = IndividualSignal()
    private val bandsBuffer = FloatArray(64)
    private val waveBuffer = FloatArray(64)
    private val silentBuffer = FloatArray(64)
    private val detailPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trace = Path()
    private var sampleFrame = false
    private var samplePhase = 0f
    private val spectrum = Path()
    private val waveFill = Path()
    private val waveInk = Paint(Paint.ANTI_ALIAS_FLAG)

    /** Isolated demo signal used only by the detached component in the studio. */
    internal fun setPreviewSample(phase: Float = 0f) {
        check(!isAttachedToWindow)
        sampleFrame = true
        samplePhase = phase
        timeMs = (1000f * phase).toLong()
        for (i in bandsBuffer.indices) {
            bandsBuffer[i] = .12f + .78f * abs(sin(i * .83f + phase * 3f) * cos(i * .128f - phase))
            waveBuffer[i] = sin(i * .38f + phase * 5f) * cos(i * .15f - phase)
        }
    }

    fun setTheme(theme: AppTheme) {
        this.theme = theme
        signalFill.shader = null
        alpha = theme.visualizerOpacity / 100f
        invalidate()
    }

    fun setMode(mode: String) {
        if (this.mode == mode) return
        this.mode = mode
        collection.clear()
        updateTicker()
        invalidate()
    }

    fun setPlaying(playing: Boolean) {
        if (this.playing == playing) return
        this.playing = playing
        if (!playing) collection.clear()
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
        if (reducedMotion == reduced) return
        reducedMotion = reduced
        updateTicker()
        invalidate()
    }

    fun setColorOverrides(accent: Int?, secondary: Int?) {
        signalFill.shader = null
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
        val active = sampleFrame || (playing && !effectsOff && AudioVisualizerEngine.isActive)
        val idleInstrument = mode == "meter" || mode == "tape_levels"
        if (!active && !idleInstrument) return
        val bands = if (sampleFrame) bandsBuffer else if (active) AudioVisualizerEngine.copyBands(64, bandsBuffer) else silentBuffer
        val wave = if (sampleFrame) waveBuffer else if (active) AudioVisualizerEngine.copyWaveform(64, waveBuffer) else silentBuffer
        val gain = theme.signalGain / 100f
        if (gain != 1f && active) {
            for (i in bands.indices) {
                bands[i] = (bands[i] * gain).coerceIn(0f, 1f)
                wave[i] = (wave[i] * gain).coerceIn(-1f, 1f)
            }
        }
        fun signal(v: Float, phase: Float) = when {
            !active -> 0f
            sampleFrame -> ((.46f + .38f * sin(samplePhase * 3f + phase)) * gain).coerceIn(0f, 1f)
            else -> (v * gain).coerceIn(0f, 1f)
        }
        val level = signal(AudioVisualizerEngine.level, 0f)
        val bass = signal(AudioVisualizerEngine.bass, .8f)
        val mid = signal(AudioVisualizerEngine.mid, 2.8f)
        val treble = signal(AudioVisualizerEngine.treble, 4.1f)
        // An open Android session can deliver silence. Hold the spectrum's
        // decorative phase still and leave ambient rain to BackgroundView.
        val audible = sampleFrame || bands.any { it > .001f } || wave.any { abs(it) > .001f }
        if (!audible && !idleInstrument) return
        val t = if (!active || !audible || reducedMotion) 0f else (timeMs % 3600000L) / 1000f * theme.motionSpeed / 100f
        val cx = if (stageCx >= 0f) stageCx else w / 2f
        val cy = if (stageCy >= 0f) stageCy else h / 2f
        val scale = theme.visualizerScale / 100f
        val limit = min(w, h) * .485f
        val baseR = if (stageRadius > 0f) stageRadius else min(w, h) * .24f
        val bounded = min(limit, baseR + (limit - baseR) * scale)
        // Do not shrink the entire radial field beneath an opaque cover.
        if (stageRadius < 0 && scale != 1f) {
            val fit = if (idleInstrument) min(scale, 1f) else scale
            canvas.scale(min(fit, 1f), fit, cx, cy)
        }
        when (mode) {
            "mini" -> {
                val p = detailPaint
                p.style = Paint.Style.FILL
                val dx = w / 8f
                for (i in 0..7) {
                    var peak = 0f
                    for (j in 0..7) peak = max(peak, bands[i*8 + j])
                    val amp = (0.055f + .43f * peak) * h
                    p.color = ThemeUi.blend(accent(), secondary(), i / 7f)
                    canvas.drawRoundRect((i+.16f)*dx, cy-amp, (i+.84f)*dx, cy+amp, dx, dx, p)
                }
            }
            AppTheme.VIS_BARS -> drawBars(canvas, w, h, bands, active)
            AppTheme.VIS_MIRROR -> drawMirror(canvas, w, h, bands, active)
            AppTheme.VIS_CIRCLE -> drawCircle(canvas, cx, cy, baseR, bands, t, active, bounded)
            AppTheme.VIS_RADIAL -> drawRadial(canvas, cx, cy, baseR, bands, bounded)
            AppTheme.VIS_RINGS -> drawRings(canvas, cx, cy, baseR, bass, mid, bounded, t, active)
            AppTheme.VIS_WAVE -> drawWave(canvas, w, h, wave, level, active)
            AppTheme.VIS_LIQUID -> drawLiquid(canvas, cx, cy, min(baseR, bounded * .64f), bands, bass, level, t, active)
            AppTheme.VIS_PARTICLES -> drawParticles(canvas, cx, cy, min(baseR, bounded * .65f), bands, bass, level, treble, t, active)
            AppTheme.VIS_SHAPES -> drawShapes(canvas,cx,cy,baseR,bounded,bands,bass,mid,treble,t)
            "facets","chrome_arc","jets" ->
                collection.crown(canvas,mode,cx,cy,baseR,bounded,bands,bass,mid,treble,t,accent(),secondary())
            "flames" -> drawFire(canvas,cx,cy,baseR,bounded,bands,bass,t)
            "silver_thread" -> collection.silver(canvas,w,h,wave,level,t,accent())
            "forest_air" -> collection.mist(canvas,w,h,bands,t,accent(),secondary())
            "deep_current" -> collection.depth(canvas,cx,cy,baseR,bounded,bands,bass,t,accent())
            "sakura_drift" -> collection.blossom(canvas,w,h,bands,t,accent())
            "dune_light" -> collection.dunes(canvas,w,h,bands,t,accent(),secondary())
            "fronds" -> collection.sprouts(canvas,w,h,bands,t,accent(),secondary())
            "sand_garden" -> collection.sand(canvas,cx,cy,baseR,bounded,bass,mid,t,accent())
            "tide" -> collection.tide(canvas,w,h,bands,wave,t,accent())
            "wind_petals" -> collection.wind(canvas,w,h,bands,t,accent(),level)
            "fan_rays", "champagne_bubbles", "impasto", "watercolour", "drafting",
            "book_pages", "rain_glass", "tape_levels", "ridge" ->
                individual.draw(canvas,mode,w,h,bands,wave,accent(),secondary())
            "dream_veil" -> individual.dream(canvas,cx,cy,baseR,bounded,bands,accent(),secondary())
            "filaments" -> collection.filaments(canvas,cx,cy,baseR,bounded,bands,bass,t,accent(),secondary())
            "festival" -> collection.festival(canvas,cx,cy,baseR,bounded,bands,t,accent())
            "silk_rings" -> collection.velvet(canvas,cx,cy,baseR,bounded,bass,mid,accent())
            "mineral" -> collection.mineral(canvas,cx,cy,baseR,bounded,bands,accent(),secondary())
            in Atelier.linear -> drawSceneSignal(canvas,w,h,bands,wave,t)
            AppTheme.VIS_LINES -> drawLines(canvas, w, h, bands, level, t, active)
            AppTheme.VIS_SPECTRUM_WAVE -> drawSpectrumWave(canvas, w, h, bands, active)
            AppTheme.VIS_AMBIENT -> drawAmbient(canvas, w, h, bass, mid, treble, level, t, active)
            AppTheme.VIS_AMBIENT_NOVA, AppTheme.VIS_BASS_HIT, AppTheme.VIS_FREQUENCY_BAND,
            AppTheme.VIS_SPATIAL_3D, AppTheme.VIS_WAVE_PARTICLE, AppTheme.VIS_GRADIENT_RIPPLES,
            AppTheme.VIS_DIAMOND_PATTERN, AppTheme.VIS_HEART_BEAT, "meter" ->
                drawStudio(canvas, w, h, cx, cy, min(baseR, bounded * .68f), bands, wave, bass, mid, treble)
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
                    val length = min(w * .246f, h * .79f)
                    val pivot = h * .84f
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
                    val reading = collection.needle(i,v,timeMs,sampleFrame || reducedMotion || !playing || effectsOff)
                    val a = -.84f + 1.68f * kotlin.math.sqrt(reading)
                    p.color = theme.textPrimary
                    p.strokeWidth = h * .017f
                    c.drawLine(ox, pivot, ox + sin(a) * length, pivot - cos(a) * length, p)
                    c.drawCircle(ox, pivot, h * .044f, p)
                    // Keep the entire label below the needle, including at the extremes.
                    p.color = ThemeUi.blend(theme.surface, theme.background, .5f)
                    c.drawRect(ox - w * .228f, h * .81f, ox + w * .228f, h * .98f, p)
                    p.color = theme.textPrimary
                    p.textSize = min(h * .148f, w * .056f)
                    p.textAlign = Paint.Align.CENTER
                    p.typeface = android.graphics.Typeface.MONOSPACE
                    c.drawText(if (i == 0) "LOW" else "MID • HIGH", ox, h * .954f, p)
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

    private fun drawCircle(c: Canvas, cx: Float, cy: Float, r: Float, bands: FloatArray, t: Float, active: Boolean, limit: Float) {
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
            val r0 = r * 1.06f
            val r1 = r0 + max(0f, limit - r0) * (.13f + .83f * v)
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

    private fun drawRadial(c: Canvas, cx: Float, cy: Float, r: Float, bands: FloatArray, limit: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        for (layer in 0 until 4) {
            val path = Path()
            val n = 72
            val baseR = r + (limit - r) * (.09f + layer * .205f)
            for (i in 0..n) {
                val ang = i.toFloat() / n * (PI * 2).toFloat()
                val v = sample(bands, (i + layer * 7) % 64, 64)
                val rr = baseR + (limit - r) * .24f * v
                val x = cx + cos(ang) * rr
                val y = cy + sin(ang) * rr
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            p.color = alpha(if (layer % 2 == 0) accent() else secondary(), 110 - layer * 22)
            p.strokeWidth = max(1.5f, r * 0.018f)
            c.drawPath(path, p)
        }
        if (limit > 0f) {
            val fill = Paint(Paint.ANTI_ALIAS_FLAG)
            fill.shader = RadialGradient(cx, cy, limit,
                intArrayOf(alpha(accent(), 35), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, limit, fill)
        }
    }

    private fun drawRings(c: Canvas, cx: Float, cy: Float, r: Float, bass: Float, mid: Float, limit: Float, t: Float, active: Boolean) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val pulse = if (active) bass else 0f
        for (i in 0 until 5) {
            val rr = r + (limit - r) * (.07f + i * .17f + pulse * .21f)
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
            val a = r + (limit - r) * .46f
            c.drawArc(RectF(cx - a, cy - a, cx + a, cy + a),
                rot, sweep, false, arc)
        }
    }

    private val signalFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val signalStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val lensLight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(0f,0f,1f,0x46ffffff,Color.TRANSPARENT,Shader.TileMode.CLAMP)
    }
    private var cachedWaveHeight = 0f
    private var cachedLiquidRadius = 0f
    private var cachedX = 0f
    private var cachedY = 0f

    private fun drawWave(c: Canvas, w: Float, h: Float, wave: FloatArray, level: Float, active: Boolean) {
        val mid = h / 2f
        val n = 64
        val path = trace
        path.rewind()
        val dx = w / (n - 1)
        var lastY = mid + wave[0] * h * .42f
        path.moveTo(0f, lastY)
        for (i in 1 until n) {
            val y = mid + wave[i] * h * .42f
            path.quadTo((i-1)*dx, lastY, (i-.5f)*dx, (lastY+y)*.5f)
            lastY = y
        }
        path.lineTo(w, lastY)
        val fill = waveFill
        fill.set(path)
        fill.lineTo(w, mid)
        fill.lineTo(0f, mid)
        fill.close()
        if (cachedWaveHeight != h || signalFill.shader == null) {
            cachedLiquidRadius = 0f
            cachedWaveHeight = h
            signalFill.shader = LinearGradient(0f, 0f, 0f, h,
                alpha(accent(), 80), alpha(secondary(), 20), Shader.TileMode.CLAMP)
        }
        c.drawPath(fill, signalFill)
        val line = signalStroke
        val width = max(2.5f, h * .035f)
        if (active && level > .02f) {
            // A translucent shoulder follows the same path without a per-frame blur.
            line.color = alpha(secondary(), 48)
            line.strokeWidth = width * 3f
            c.drawPath(path, line)
        }
        line.color = accent()
        line.strokeWidth = width
        c.drawPath(path, line)
        line.color = alpha(secondary(), 50)
        line.strokeWidth = 1.2f
        c.drawLine(0f, mid, w, mid, line)
    }

    private fun drawLiquid(c: Canvas, cx: Float, cy: Float, r: Float, bands: FloatArray, bass: Float, level: Float, t: Float, active: Boolean) {
        val n = 48
        val path = trace
        path.rewind()
        val pulse = if (active) 1f + bass * 0.22f else 1f
        for (i in 0..n) {
            val ang = i.toFloat() / n * (PI * 2).toFloat()
            val v = sample(bands, i, n)
            val wobble = if (active) r * (0.10f + 0.26f * v) else r * 0.03f
            val rr = r * 0.92f * pulse + wobble + sin(ang * 3f + (if (reducedMotion) 0f else t * 1.2f)) * r * (if (active) 0.05f + level * 0.08f else 0.01f)
            val x = cx + cos(ang) * rr
            val y = cy + sin(ang) * rr
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        if (cachedLiquidRadius != r || cachedX != cx || cachedY != cy || signalFill.shader == null) {
            cachedWaveHeight = 0f
            cachedLiquidRadius = r
            cachedX = cx
            cachedY = cy
            signalFill.shader = RadialGradient(cx - r * .3f, cy - r * .35f, r * 2.1f,
                intArrayOf(alpha(Color.WHITE, 80), alpha(accent(), 130), alpha(secondary(), 45)),
                floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP)
        }
        c.drawPath(path, signalFill)
        signalStroke.color = alpha(Color.WHITE, 110)
        signalStroke.strokeWidth = max(1.5f, r * .02f)
        c.drawPath(path, signalStroke)
        // orbiting highlight
        val hx = cx + cos(t * 0.7f) * r * 0.55f
        val hy = cy + sin(t * 0.7f) * r * 0.55f
        c.save()
        c.translate(hx, hy)
        c.scale(r * .45f, r * .45f)
        c.drawCircle(0f, 0f, 1f, lensLight)
        c.restore()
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

    /** Confine each centre to its own angular sector. Different velocities
     * used to accumulate phase error until all shapes collapsed onto a ray. */
    private fun drawShapes(c: Canvas, cx: Float, cy: Float, inner: Float, outer: Float,
                           bands: FloatArray, bass: Float, mid: Float, treble: Float, time: Float) {
        val p = detailPaint
        p.shader = null
        val room = (outer-inner).coerceAtLeast(1f)
        for (i in 0 until 12) {
            val signal = when (i%3) { 0 -> bass; 1 -> mid; else -> treble }
            val energy = (signal*.45f + bands[i*5]*.55f).coerceIn(0f,1f)
            val phase = i*2.39f + time*(.48f+i*.052f)
            // One orbit, with independently bounded offsets. Neighbours can never share a ray.
            val turn = if(theme.controlFinish=="bauhaus") time*.12f else 0f
            val angle = i*.523599f + .115f*sin(phase) + turn
            val radius = inner+room*(.51f+.13f*cos(phase*1.7f))
            val size = min(radius*.12f, room*(.19f+energy*.14f))
            val x = cx+cos(angle)*radius
            val y = cy+sin(angle)*radius
            p.color = when(i%3) { 0 -> accent(); 1 -> secondary(); else -> 0xffe6a51a.toInt() }
            p.style = if(i%4==0) Paint.Style.STROKE else Paint.Style.FILL
            p.strokeWidth = max(1f, size*.22f)
            if (i%4==1) {
                c.drawCircle(x,y,size,p)
            } else {
                val n = if (i%2==0) 3 else 4
                val rotation = phase*(if (i%3==0) -1.7f else .93f)+energy*.55f
                trace.rewind()
                for(j in 0 until n) {
                    val a = rotation+6.283185f*j/n
                    val xx = x+size*cos(a)
                    val yy = y+size*sin(a)
                    if(j==0) trace.moveTo(xx,yy) else trace.lineTo(xx,yy)
                }
                trace.close()
                c.drawPath(trace,p)
            }
        }
    }

    // Bake both layers of the tongue once. Keep all 64 bins live, without
    // rasterising 128 new cubic paths for every FFT frame.
    private object Flame {
        const val W = 64
        const val H = 128
        val strip = android.graphics.Bitmap.createBitmap(W*8,H,android.graphics.Bitmap.Config.ARGB_8888)
        init {
            val c = Canvas(strip)
            val ink = Paint(Paint.ANTI_ALIAS_FLAG)
            val tongue = Path().apply {
                moveTo(-28f,0f)
                cubicTo(-30f,-54f,14f,-76f,0f,-126f)
                cubicTo(30f,-92f,28f,-37f,28f,0f)
                close()
            }
            c.translate(W*.5f,H.toFloat())
            for (i in 0..7) {
                val heat = i/7f
                // Feather the tips and keep the warm core, so a moving
                // spectrum reads as firelight instead of solid yellow spikes.
                ink.shader = LinearGradient(0f,-126f,0f,0f,intArrayOf(
                    0x00ff842e, ThemeUi.blend(0x64ff6b22,0xc0ffc451.toInt(),heat),
                    ThemeUi.blend(0xb6b52e12.toInt(),0xefff7826.toInt(),heat)),
                    floatArrayOf(0f,.53f,1f), Shader.TileMode.CLAMP)
                c.drawPath(tongue,ink)
                c.save()
                c.scale(.58f,.72f)
                ink.shader = LinearGradient(0f,-126f,0f,0f,intArrayOf(
                    0x00ff9827,ThemeUi.blend(0x94ff9a25.toInt(),0xe8ffd46a.toInt(),heat),
                    ThemeUi.blend(0xc8ee5b20.toInt(),0xfff9d27f.toInt(),heat)),
                    floatArrayOf(0f,.68f,1f), Shader.TileMode.CLAMP)
                c.drawPath(tongue,ink)
                c.restore()
                c.translate(W.toFloat(),0f)
            }
        }
    }

    private val fireSource = android.graphics.Rect()
    private val fireTarget = RectF()
    private val firePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private fun drawFire(c: Canvas, x: Float, y: Float, radius: Float, limit: Float,
                         bins: FloatArray, low: Float, t: Float) {
        val p = detailPaint
        p.style = Paint.Style.FILL
        p.shader = null
        val span = (limit-radius).coerceAtLeast(0f)
        if (span < .1f) return
        c.save()
        // Mirror adjacent frequency pairs into an upward arch. All 64 real
        // FFT bins still contribute, but the fire does not jump to one side
        // just because a single note sits high in the spectrum. No generated
        // signal; flicker only shapes a non-zero measured amplitude.
        c.rotate(-112.5f,x,y)
        val step = 225f/63f
        for(i in 0 until 64) {
            if (i > 0) c.rotate(step,x,y)
            val band = (31-min(i,63-i))*2
            val signal = max(bins[band],bins[band+1])
            val amp = (signal*.86f+low*.14f).coerceIn(0f,1f)
            val position = sin(PI.toFloat()*i/63f).coerceAtLeast(0f)
            val flicker = .77f+.14f*sin(1.84f*i+4*t)+.09f*cos(2.15f*i-3.5f*t)
            val len = span*sqrt(amp)*(.5f+.5f*position)*flicker
            if (len < .1f) continue
            val drift = .27f*len*sin(i*1.8f+t*4f)
            val start = y-radius
            val half = (.034f+.02f*amp)*radius
            val offset = (amp*7f+.5f).toInt()*Flame.W
            fireSource.set(offset,0,offset+Flame.W,Flame.H)
            fireTarget.set(-half,-len,half,0f)
            c.save()
            c.translate(x,start)
            c.skew(drift/len,0f)
            firePaint.alpha = (115+125*amp).toInt()
            c.drawBitmap(Flame.strip,fireSource,fireTarget,firePaint)
            c.restore()
            if (amp>.54f && i%8==0) {
                p.color = alpha(0xffffc476.toInt(),(76+100*amp).toInt())
                c.drawCircle(x+drift,start-len*.88f-span*.10f,span*.022f,p)
            }
        }
        c.restore()
    }

    private fun drawSceneSignal(c: Canvas, w: Float, h: Float, bands: FloatArray, wave: FloatArray, t: Float) {
        val p=detailPaint
        p.shader=null
        p.style=Paint.Style.STROKE
        p.strokeCap=Paint.Cap.ROUND
        val a=accent()
        val b=secondary()
        if (mode=="loom" || mode=="reflection") {
            collection.threads(c,w,h,bands,wave,a,b,mode=="reflection")
            return
        }
        var lastX=0f
        var lastY=h*.6f
        val n=when(mode) {
            "vaults" -> 15
            "star_map" -> 19
            "portico" -> 16
            "syrup","headlights" -> 28
            else -> 48
        }
        val dx=w/n
        for(i in 0 until n) {
            val index=if(mode=="vaults") abs(i-7)*8 else i*64/n
            val amp=bands[index].coerceIn(0f,1f)
            val x=(i+.5f)*dx
            val y=h*(.84f-amp*.72f)
            val color = ThemeUi.blend(a,b,i.toFloat()/n)
            p.color=color
            p.strokeWidth=max(1f,h*.029f)
            when(mode) {
                "portico" -> {
                    p.strokeWidth=dx*.34f
                    p.strokeCap=Paint.Cap.BUTT
                    c.drawLine(x,h*.94f,x,y,p)
                    p.strokeWidth=max(1f,h*.036f)
                    c.drawLine(x-dx*.35f,y,x+dx*.35f,y,p)
                    c.drawLine(x-dx*.31f,h*.94f,x+dx*.31f,h*.94f,p)
                }
                "syrup" -> {
                    val r=dx*(.18f+.27f*sqrt(amp))
                    p.style=Paint.Style.FILL
                    c.drawCircle(x,y,r,p)
                    c.drawRoundRect(x-r*.35f,y,x+r*.35f,h*.91f,r,r,p)
                    p.color=0xbbffffff.toInt()
                    c.drawCircle(x-r*.25f,y-r*.36f,r*.31f,p)
                }
                "headlights" -> {
                    val depth=h*.4f*sqrt(amp)
                    val shift=(x-w*.5f)*.1f*amp
                    p.strokeWidth=max(1f,dx*.31f)
                    c.drawLine(x,h*.5f,x+shift,h*.5f-depth,p)
                    p.color=alpha(b,185)
                    c.drawLine(x,h*.55f,x+shift,h*.55f+depth,p)
                    p.color=Color.WHITE
                    c.drawPoint(x+shift,h*.5f-depth,p)
                }
                "vaults" -> {
                    trace.rewind()
                    trace.moveTo(x-dx*.45f,h*.95f)
                    trace.quadTo(x-dx*.45f,y+h*.16f,x,y)
                    trace.quadTo(x+dx*.45f,y+h*.16f,x+dx*.45f,h*.95f)
                    c.drawPath(trace,p)
                }
                "star_map" -> {
                    val yy=y*.73f+h*(.12f+.11f*sin(i*7.9f))
                    p.color=alpha(color,145)
                    if(i>0) c.drawLine(lastX,lastY,x,yy,p)
                    p.color=Color.WHITE
                    c.drawCircle(x,yy,h*(.018f+.032f*amp),p)
                    lastY=yy
                }
                "reed" -> {
                    val offset=dx*sin(i*.7f+t)*.55f
                    trace.rewind()
                    trace.moveTo(x,h*.92f)
                    trace.quadTo(x+offset*2,h*.75f,x+offset,y)
                    c.drawPath(trace,p)
                    c.drawOval(x+offset-dx*.27f,y-h*.043f,x+offset+dx*.27f,y+h*.05f,p)
                }
                "caustics" -> for(j in 0..2) {
                    val yy = h*(.29f+j*.19f + sin(x/w*24f+t+j)*(.04f+amp*.125f))
                    p.color=alpha(color,65+(amp*190).toInt())
                    c.drawLine(x-dx*.45f,yy,x+dx*.39f,yy+h*.014f,p)
                }
                "quanta" -> {
                    p.style=Paint.Style.FILL
                    for(j in 0..(amp*7).toInt()) {
                        val yy=h*(.9f-j*.116f)
                        p.color=if(j>4) b else a
                        c.drawRect(x-dx*.4f,yy-h*.08f,x+dx*.4f,yy,p)
                    }
                }
                "curtains" -> {
                    val yy=h*(.46f+.2f*sin(i*.2f+t*.68f))
                    p.strokeWidth=dx*1.06f
                    for(j in 0..6) {
                        p.color=alpha(color,186-28*j)
                        val length=h*(.11f+amp*.31f)
                        c.drawLine(x,yy+length*.48f-j*length/6,x,yy+length*.48f-(j+1)*length/6,p)
                    }
                }
                "brush" -> {
                    val yy=h*(.5f+.31f*wave[index])
                    p.strokeWidth=h*(.014f+amp*.073f)
                    if(i>0) c.drawLine(lastX,lastY,x,yy,p)
                    lastY=yy
                }
                else -> {
                    c.drawLine(lastX,lastY,x,y,p)
                    p.color=alpha(color,83)
                    c.drawLine(x,y,x,h*.91f,p)
                    lastY=y
                }
            }
            lastX=x
        }
        p.strokeCap=Paint.Cap.BUTT
        p.style=Paint.Style.FILL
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
        val top = spectrum
        top.rewind()
        val dx = w / (n - 1)
        var last = mid - h * .42f * bands[0]
        top.moveTo(0f, last)
        for (i in 1 until n) {
            val y = mid - h * .42f * bands[i]
            top.quadTo((i - 1) * dx, last, (i - .5f) * dx, (last + y) / 2)
            last = y
        }
        top.lineTo(w, last)
        waveFill.set(top)
        waveFill.lineTo(w, mid)
        waveFill.lineTo(0f, mid)
        waveFill.close()
        val p = waveInk
        val gradient = LinearGradient(0f, 0f, w, 0f,
            intArrayOf(accent(), secondary(), playingAccent()), null, Shader.TileMode.CLAMP)
        c.save()
        repeat(2) {
            p.style = Paint.Style.FILL
            p.shader = gradient
            p.alpha = if (active) 126 else 45
            c.drawPath(waveFill, p)
            p.alpha = 255
            p.style = Paint.Style.STROKE
            p.strokeWidth = max(1.6f, h * .025f)
            c.drawPath(top, p)
            c.scale(1f, -1f, 0f, mid)
        }
        c.restore()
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

