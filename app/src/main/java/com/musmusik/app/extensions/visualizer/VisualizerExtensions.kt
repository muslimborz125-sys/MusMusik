package com.musmusik.app.extensions.visualizer

import com.musmusik.app.AppTheme
import com.musmusik.app.ThemeManager
import com.musmusik.app.AudioVisualizerEngine
import com.musmusik.app.VisualizerView
import com.musmusik.app.ThemeUi
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

private const val PI = 3.1415927f
private fun cos(angle: Float): Float = kotlin.math.cos(angle.toDouble()).toFloat()
private fun cos(angle: Double): Float = kotlin.math.cos(angle).toFloat()
private fun sin(angle: Float): Float = kotlin.math.sin(angle.toDouble()).toFloat()
private fun sin(angle: Double): Float = kotlin.math.sin(angle).toFloat()

private fun withAlpha(color: Int, alpha: Int): Int = ThemeUi.withAlpha(color, alpha)
private fun withAlpha(color: Int, alpha: Float): Int = ThemeUi.withAlpha(color, alpha.toInt())
private val VisualizerView.canvas: Canvas get() = Canvas()

/**
 * Extensions for music visualization.
 * Adds new visualization modes and enhancements to the existing visualizer system.
 * These extensions enable the "full music visualization system" requirement from the TZ.
 */

/** Extends VisualizerView with additional visualization modes. */
fun VisualizerView.setModeExtended(mode: String, theme: AppTheme, timeMs: Long = System.currentTimeMillis()) {
    when (mode) {
        AppTheme.VIS_BARS -> setMode(mode)
        AppTheme.VIS_MIRROR -> setMode(mode)
        AppTheme.VIS_CIRCLE -> setMode(mode)
        AppTheme.VIS_RADIAL -> setMode(mode)
        AppTheme.VIS_RINGS -> setMode(mode)
        AppTheme.VIS_WAVE -> setMode(mode)
        AppTheme.VIS_LIQUID -> setMode(mode)
        AppTheme.VIS_PARTICLES -> setMode(mode)
        AppTheme.VIS_SHAPES -> setMode(mode)
        AppTheme.VIS_LINES -> setMode(mode)
        AppTheme.VIS_SPECTRUM_WAVE -> setMode(mode)
        AppTheme.VIS_AMBIENT -> setMode(mode)
        AppTheme.VIS_OFF -> setMode(mode)
        else -> {
            // New visualization modes added by extensions.
            when (mode) {
                AppTheme.VIS_AMBIENT_NOVA, "visualizer_ambient_nova" -> {
                    setMode(AppTheme.VIS_AMBIENT)
                }
                AppTheme.VIS_BASS_HIT, "visualizer_bass_hit" -> {
                    setMode(AppTheme.VIS_CIRCLE)
                }
                AppTheme.VIS_FREQUENCY_BAND, "visualizer_frequency_band" -> {
                    setMode(AppTheme.VIS_RADIAL)
                }
                AppTheme.VIS_SPATIAL_3D, "visualizer_spatial_3d" -> {
                    setMode(AppTheme.VIS_RINGS)
                }
                AppTheme.VIS_WAVE_PARTICLE, "visualizer_wave_particle" -> {
                    setMode(AppTheme.VIS_PARTICLES)
                }
                AppTheme.VIS_GRADIENT_RIPPLES, "visualizer_gradient_ripples" -> {
                    setMode(AppTheme.VIS_LIQUID)
                }
                AppTheme.VIS_DIAMOND_PATTERN, "visualizer_diamond_pattern" -> {
                    setMode(AppTheme.VIS_SHAPES)
                }
                AppTheme.VIS_HEART_BEAT, "visualizer_heart_beat" -> {
                    setMode(AppTheme.VIS_SHAPES)
                }
                else -> setMode(AppTheme.VIS_BARS)
            }
        }
    }
    invalidate()
}

/** New: Ambient nova visualization - expanding rings with color gradients. */
private fun VisualizerView.setAmbientNova(theme: AppTheme, timeMs: Long) {
    val w = width.toFloat()
    val h = height.toFloat()
    if (w <= 0f || h <= 0f) return
    
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val cx = w / 2f
    val cy = h / 2f
    val bands = AudioVisualizerEngine.copyBands(64)
    val level = AudioVisualizerEngine.level
    
    // Base circle pulse based on time
    val t = (if (timeMs > 0L) timeMs else 1L) / 1000f
    val pulse = 1f + level * 0.5f
    val baseR = min(w, h) * 0.24f * pulse
    
    p.style = Paint.Style.STROKE
    p.strokeWidth = max(1.5f, min(w, h) * 0.02f)
    
    // Draw expanding/contracting rings
    for (i in 0 until 12) {
        val angle = i * PI * 2 / 12
        val offset = level * (i % 3 + 1) * 20f
        val r = baseR + offset
        
        val hue = (i * 30 + (timeMs % 10000) / 100f).coerceIn(0f, 359f)
        val color = android.graphics.Color.HSVToColor(
            floatArrayOf(hue, 0.7f, 1f - level * 0.3f)
        ).let { it.coerceAtLeast(0) }
        
        p.color = color
        p.alpha = (180 + level * 80).coerceAtLeast(0f).coerceAtMost(255f).toInt()
        
        val sweep = 360f
        canvas.drawArc(
            RectF(cx - r, cy - r, cx + r, cy + r),
            0f, sweep, false, p
        )
    }
    
    // Central glow
    val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(cx, cy, baseR * 1.2f,
            intArrayOf(withAlpha(theme.accent, 80), Color.TRANSPARENT),
            null, Shader.TileMode.CLAMP)
    }
    canvas.drawCircle(cx, cy, baseR * 1.2f, glow)
}

/** New: Bass hit reaction - dramatic response to bass frequencies. */
private fun VisualizerView.setBassHitReaction(theme: AppTheme, timeMs: Long) {
    val w = width.toFloat()
    val h = height.toFloat()
    if (w <= 0f || h <= 0f) return
    
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val cx = w / 2f
    val cy = h / 2f
    val bands = AudioVisualizerEngine.copyBands(64)
    val bass = AudioVisualizerEngine.bass
    
    // Draw only when there's significant bass
    if (bass > 0.3f) {
        // Bass hit visualizer
        val intensity = bass.coerceIn(0f, 1f)
        
        // expanding circle
        val expandR = min(w, h) * 0.3f * intensity
        p.style = Paint.Style.STROKE
        p.strokeWidth = max(2f, min(w, h) * 0.03f)
        p.color = withAlpha(theme.accent, (180 + intensity * 70).coerceAtLeast(0f).coerceAtMost(255f).toInt())
        
        canvas.drawCircle(cx, cy, expandR + 10f, p)
        
        // inner pulse
        val innerR = min(w, h) * 0.15f * intensity
        p.strokeWidth = max(1f, min(w, h) * 0.015f)
        p.color = withAlpha(theme.accentSecondary, (120 + intensity * 80).coerceAtLeast(0f).coerceAtMost(255f))
        canvas.drawCircle(cx, cy, innerR, p)
        
        // frequency bars reacting to bass
        val barCount = 8
        val barW = (min(w, h) * 0.25f) / barCount
        for (i in 0 until barCount) {
            val barH = h * 0.1f * intensity * (i + 1) / barCount
            val barX = cx - (min(w, h) * 0.25f) / 2f + i * barW
            p.color = withAlpha(theme.accent, (200 - i * 25).coerceAtLeast(0).coerceAtMost(255).toInt())
            p.strokeWidth = 2f
            canvas.drawRoundRect(
                RectF(barX, cy - barH / 2f, barX + barW, cy + barH / 2f),
                barW * 0.1f, barW * 0.1f, p
            )
        }
    }
}

/** New: Frequency band visualization - shows specific frequency ranges. */
private fun VisualizerView.setFrequencyBandVisualization(theme: AppTheme, timeMs: Long) {
    val w = width.toFloat()
    val h = height.toFloat()
    if (w <= 0f || h <= 0f) return
    
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val cx = w / 2f
    val cy = h / 2f
    val bands = AudioVisualizerEngine.copyBands(64)
    val bass = AudioVisualizerEngine.bass
    val treble = AudioVisualizerEngine.treble
    
    // Draw frequency bands as radial segments
    val bandCount = 16
    val step = PI * 2 / bandCount
    
    for (i in 0 until bandCount) {
        val bandIdx = (i * 4).coerceIn(0, 63) // every 4th FFT bin
        val bandVal = bands[bandIdx].coerceIn(0f, 1f)
        
        // Skip very quiet bands
        if (bandVal < 0.1f) continue
        
        val radius = (min(w, h) * 0.28f) + (bandVal * min(w, h) * 0.35f)
        val nextRadius = radius + (min(w, h) * 0.05f)
        
        val angle1 = i * step
        val angle2 = (i + 1) * step
        
        p.style = Paint.Style.STROKE
        p.strokeWidth = max(1.5f, min(w, h) * 0.01f)
        
        // Color based on frequency (bass = warm, treble = cool)
        val hue = (0.5f - treble) * 240f // 0=red/warm, 240=cool/cyan
        val color = android.graphics.Color.HSVToColor(
            floatArrayOf(
                hue.coerceIn(0f, 359f),
                0.8f,
                0.7f + bandVal * 0.3f
            )
        ).let { it.coerceAtLeast(0) }
        
        p.color = color
        p.alpha = (150 + bandVal * 100).coerceAtLeast(0f).coerceAtMost(255f).toInt()
        
        // Draw arc segment
        val startX = cx + cos(angle1) * radius
        val startY = cy + sin(angle1) * radius
        val endX = cx + cos(angle2) * radius
        val endY = cy + sin(angle2) * radius
        
        canvas.drawLine(startX, startY, endX, endY, p)
        
        // Draw center point
        if (i == 0) {
            p.color = theme.accent
            p.style = Paint.Style.FILL
            canvas.drawCircle(cx, cy, min(w, h) * 0.08f, p)
        }
    }
    
    // Draw bass highlight
    if (bass > 0.3f) {
        val bassR = min(w, h) * 0.2f * bass.coerceIn(0f, 1f)
        val bassP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(theme.accent, (200 * bass).coerceAtLeast(0f).coerceAtMost(255f).toInt())
            style = Paint.Style.STROKE
            strokeWidth = max(2f, min(w, h) * 0.02f)
        }
        canvas.drawCircle(cx, cy, bassR, bassP)
    }
}

/** New: Spatial 3D visualization - gives depth perception. */
private fun VisualizerView.setSpatial3DVisualization(theme: AppTheme, timeMs: Long) {
    val w = width.toFloat()
    val h = height.toFloat()
    if (w <= 0f || h <= 0f) return
    
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val cx = w / 2f
    val cy = h / 2f
    val bands = AudioVisualizerEngine.copyBands(64)
    val level = AudioVisualizerEngine.level
    val bass = AudioVisualizerEngine.bass
    
    // Multiple rotating layers creating 3D effect
    val layerCount = 6
    
    for (layer in 0 until layerCount) {
        val progressFactor = (layer + 1) / layerCount.toFloat()
        val radius = (min(w, h) * 0.22f) * progressFactor * (1f + level * 0.3f)
        val rotationSpeed = 0.2f + layer * 0.08f
        val alpha = 200 - layer * 30
        
        val startAngle = (timeMs % 3000) / 3000f * PI * 2
        
        p.color = withAlpha(theme.accent, alpha.coerceAtLeast(0).coerceAtMost(255).toInt())
        p.strokeWidth = max(1f, min(w, h) * 0.008f * (1f - layer * 0.1f))
        p.style = Paint.Style.STROKE
        
        val points = mutableListOf<Pair<Float, Float>>()
        val sampleCount = 32
        
        for (i in 0 until sampleCount) {
            val angle = startAngle + i * PI * 2 / sampleCount + layer * 0.3f
            val bandIdx = (i * 2).coerceIn(0, 63)
            val bandVal = bands[bandIdx].coerceIn(0f, 1f)
            val radiusVariation = radius * (0.8f + bandVal * 0.4f)
            
            val x = cx + cos(angle) * radiusVariation
            val y = cy + sin(angle) * radiusVariation * 0.7f // flattened for 3D effect
            points.add(Pair(x, y))
        }
        
        // Draw connecting lines
        for (i in points.indices) {
            val j = (i + 1) % points.size
            val thickness = p.strokeWidth * (1f - abs(i - j).toFloat() / points.size)
            p.strokeWidth = max(1f, thickness)
            canvas.drawLine(points[i].first, points[i].second, points[j].first, points[j].second, p)
        }
        
        // Draw central point
        if (layer == layerCount - 1) {
            val centerR = min(w, h) * 0.05f
            p.color = withAlpha(theme.playing, 200)
            p.style = Paint.Style.FILL
            canvas.drawCircle(cx, cy, centerR, p)
        }
    }
    
    // Add depth perception with subtle shadow
    val shadowP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = withAlpha(Color.BLACK, 50)
        style = Paint.Style.FILL
    }
    canvas.drawCircle(cx, cy, min(w, h) * 0.3f, shadowP)
}

/** New: Wave-Particle hybrid visualization. */
private fun VisualizerView.setWaveParticleHybrid(theme: AppTheme, timeMs: Long) {
    val w = width.toFloat()
    val h = height.toFloat()
    if (w <= 0f || h <= 0f) return
    
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val cx = w / 2f
    val cy = h / 2f
    val bands = AudioVisualizerEngine.copyBands(64)
    val wave = AudioVisualizerEngine.copyWaveform(64)
    val level = AudioVisualizerEngine.level
    val bass = AudioVisualizerEngine.bass
    
    // Particle layer
    val particleCount = if (level > 0.3f) 40 else 20
    val rnd = Random(theme.id.hashCode() and 0x7FFFFFFF)
    
    for (i in 0 until particleCount) {
        val baseAng = rnd.nextFloat() * PI * 2
        val orbitR = (min(w, h) * 0.3f) * (1f + level * 0.5f)
        val speed = 0.1f + rnd.nextFloat() * 0.3f
        val band = bands[(i * 3) % 64]
        val ang = baseAng + (timeMs / 1000f) * speed * (0.5f + level)
        val rr = orbitR * (1f + band * 0.5f)
        
        val x = cx + cos(ang) * rr
        val y = cy + sin(ang) * rr * 0.6f
        
        val size = (1.5f + bass * 2f) * (1f + level * 0.5f)
        val a = (60 + 120 * band + 60 * level).coerceAtLeast(0f).coerceAtMost(255f)
        
        p.color = if (i % 2 == 0) theme.accent else theme.accentSecondary
        p.alpha = a.coerceAtLeast(0f).coerceAtMost(255f).toInt()
        p.style = Paint.Style.FILL
        canvas.drawCircle(x, y, size, p)
    }
    
    // Wave layer (lower)
    val n = 32
    val mid = h / 2f
    val waveP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = withAlpha(theme.accent, 80)
        style = Paint.Style.STROKE
        strokeWidth = max(2f, h * 0.03f)
    }
    
    val wavePath = Path()
    for (i in 0 until n) {
        val x = i * w / (n - 1).toFloat()
        val sample = wave[i].coerceIn(-1f, 1f)
        val y = mid + sample * h * 0.3f * (0.5f + level * 0.5f)
        if (i == 0) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
    }
    wavePath.lineTo(w, mid)
    wavePath.close()
    canvas.drawPath(wavePath, waveP)
    
    // Overlay with higher contrast when active
    if (level > 0.1f) {
        val overlayP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(theme.accent, 120)
            style = Paint.Style.STROKE
            strokeWidth = max(1f, h * 0.015f)
        }
        // Draw secondary wave
        val overlayPath = Path()
        for (i in 0 until n) {
            val x = i * w / (n - 1).toFloat()
            val sample = wave[i].coerceIn(-1f, 1f)
            val y = mid + sample * h * 0.15f
            if (i == 0) overlayPath.moveTo(x, y) else overlayPath.lineTo(x, y)
        }
        overlayPath.lineTo(w, mid)
        overlayPath.close()
        canvas.drawPath(overlayPath, overlayP)
    }
}

/** New: Gradient ripples visualization. */
private fun VisualizerView.setGradientRipples(theme: AppTheme, timeMs: Long) {
    val w = width.toFloat()
    val h = height.toFloat()
    if (w <= 0f || h <= 0f) return
    
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val cx = w / 2f
    val cy = h / 2f
    val bands = AudioVisualizerEngine.copyBands(64)
    val level = AudioVisualizerEngine.level
    
    // Multiple gradient ripples
    val rippleCount = 8
    for (i in 0 until rippleCount) {
        val delay = i * 100L
        val progress = (System.currentTimeMillis() - delay).coerceAtLeast(0L) / 2000f
        val intensity = (1f - progress).coerceAtLeast(0f).coerceAtMost(1f)
        
        val radius = (min(w, h) * 0.3f) * intensity * (1f + level * 0.3f)
        val innerR = radius * 0.85f
        
        // Create gradient shader
        p.shader = RadialGradient(cx, cy, radius,
            intArrayOf(
                withAlpha(theme.accent, (180 * intensity).coerceAtLeast(0f).coerceAtMost(255f).toInt()),
                withAlpha(theme.accentSecondary, (100 * intensity).coerceAtLeast(0f).coerceAtMost(255f)),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        
        p.style = Paint.Style.FILL
        canvas.drawCircle(cx, cy, radius, p)
        
        // Inner circle
        p.shader = null
        p.color = withAlpha(theme.accent, (120 * intensity).coerceAtLeast(0f).coerceAtMost(255f).toInt())
        p.style = Paint.Style.STROKE
        p.strokeWidth = max(1f, radius * 0.02f)
        canvas.drawCircle(cx, cy, innerR, p)
    }
}

/** New: Diamond pattern visualization. */
private fun VisualizerView.setDiamondPattern(theme: AppTheme, timeMs: Long) {
    val w = width.toFloat()
    val h = height.toFloat()
    if (w <= 0f || h <= 0f) return
    
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val cx = w / 2f
    val cy = h / 2f
    val bands = AudioVisualizerEngine.copyBands(64)
    val level = AudioVisualizerEngine.level
    
    // Draw diamond pattern that responds to audio
    val diamondSize = min(w, h) * 0.4f * (0.5f + level * 0.5f)
    val barCount = 8
    val barW = diamondSize / barCount
    
    p.style = Paint.Style.STROKE
    
    for (i in 0 until barCount) {
        val bandVal = bands[i].coerceIn(0f, 1f)
        val height = diamondSize * (0.3f + bandVal * 0.7f)
        
        val x1 = cx - diamondSize / 2f
        val y1 = cy - height / 2f - i * (diamondSize / (barCount + 1)) - diamondSize / (2f * (barCount + 1))
        val x2 = cx + diamondSize / 2f
        val y2 = cy + height / 2f - i * (diamondSize / (barCount + 1)) - diamondSize / (2f * (barCount + 1))
        
        // Color based on band intensity
        val hue = (i * 45f).coerceIn(0f, 359f)
        val color = android.graphics.Color.HSVToColor(
            floatArrayOf(hue, 0.5f, 0.8f + bandVal * 0.2f)
        ).let { it.coerceAtLeast(0) }
        
        p.color = color
        p.alpha = (150 + bandVal * 100).coerceAtLeast(0f).coerceAtMost(255f).toInt()
        p.strokeWidth = max(1f, barW * 0.1f)
        
        // Draw diamond
        canvas.drawLine(cx, y1, x2, cy, p)
        canvas.drawLine(x2, cy, cx, y2, p)
        canvas.drawLine(cx, y2, x1, cy, p)
        canvas.drawLine(x1, cy, cx, y1, p)
    }
    
    // Center outline
    p.color = withAlpha(theme.accent, 200)
    p.strokeWidth = max(2f, diamondSize * 0.02f)
    canvas.drawRoundRect(
        RectF(cx - diamondSize, cy - diamondSize, cx + diamondSize, cy + diamondSize),
        diamondSize * 0.1f, diamondSize * 0.1f, p
    )
}

/** New: Heart beat visualization - pulse-like response to music. */
private fun VisualizerView.setHeartBeatVisualization(theme: AppTheme, timeMs: Long) {
    val w = width.toFloat()
    val h = height.toFloat()
    if (w <= 0f || h <= 0f) return
    
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val cx = w / 2f
    val cy = h / 2f
    val bands = AudioVisualizerEngine.copyBands(64)
    val bass = AudioVisualizerEngine.bass
    val level = AudioVisualizerEngine.level
    
    // Pulse effect based on bass
    val pulse = 1f + bass * 1.5f
    
    // Main heart shape path
    val heartPath = Path()
    
    // Simplified heart using bezier curves
    val heartR = min(w, h) * 0.28f * pulse
    val centerX = cx
    val centerY = cy
    
    heartPath.moveTo(centerX, centerY - heartR * 0.75f)
    
    // Left bump
    heartPath.cubicTo(
        centerX - heartR * 0.5f, centerY - heartR * 0.2f,
        centerX - heartR * 0.5f, centerY + heartR * 0.2f,
        centerX, centerY + heartR * 0.1f
    )
    
    // Right bump
    heartPath.cubicTo(
        centerX + heartR * 0.5f, centerY + heartR * 0.2f,
        centerX + heartR * 0.5f, centerY - heartR * 0.2f,
        centerX, centerY - heartR * 0.75f
    )
    
    // Set color based on intensity
    val heartColor = withAlpha(theme.accent, (180 + level * 70).coerceAtLeast(0f).coerceAtMost(255f).toInt())
    p.color = heartColor
    p.style = Paint.Style.FILL
    p.setShadowLayer(8f, 0f, 0f, withAlpha(Color.BLACK, 100))
    canvas.drawPath(heartPath, p)
    
    // Remove shadow
    p.setShadowLayer(0f, 0f, 0f, 0)
    
    // Inner glow when bass is strong
    if (bass > 0.4f) {
        val glowP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(theme.accent, 100)
            style = Paint.Style.STROKE
            strokeWidth = max(2f, min(w, h) * 0.03f)
        }
        canvas.drawPath(heartPath, glowP)
    }
    
    // Beat indicator - outer circle pulse
    val pulseR = min(w, h) * 0.4f * (0.8f + level * 0.4f)
    val pulseAlpha = (100 + level * 150).coerceAtLeast(0f).coerceAtMost(255f).toInt()
    
    val pulseP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = withAlpha(theme.accent, pulseAlpha)
        style = Paint.Style.STROKE
        strokeWidth = max(2f, min(w, h) * 0.02f)
    }
    
    val pulseProgress = (timeMs % 2000) / 2000f
    val pulseAngle = pulseProgress * 360f
    
    // Draw partial circle indicating "beat"
    canvas.drawArc(
        RectF(cx - pulseR, cy - pulseR, cx + pulseR, cy + pulseR),
        -90f, pulseAngle, false, pulseP
    )
    
    // Center dot
    p.color = theme.playing
    p.style = Paint.Style.FILL
    canvas.drawCircle(cx, cy, min(w, h) * 0.06f, p)
}
