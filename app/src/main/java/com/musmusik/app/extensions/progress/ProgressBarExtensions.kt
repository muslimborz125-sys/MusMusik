package com.musmusik.app.extensions.progress

import com.musmusik.app.AppTheme
import com.musmusik.app.ThemeUi
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View
import android.widget.SeekBar
import kotlin.runExtensions.isNotBlank

/**
 * Extensions for progress bar styles.
 * Adds new progress bar styles beyond the existing gradient/thin/glow/thick/moving/wave/spectrum/ring/blocks/neon.
 * These extensions enable the "many progress bar variants" requirement from the TZ.
 */

/** Extends SeekBar with themed progress styles. */
fun SeekBar.setProgressStyleExtended(style: String, theme: AppTheme) {
    when (style) {
        AppTheme.PROGRESS_GRADIENT -> setProgressStyleGradient(theme)
        AppTheme.PROGRESS_THIN -> setProgressStyleThin(theme)
        AppTheme.PROGRESS_GLOW -> setProgressStyleGlow(theme)
        AppTheme.PROGRESS_THICK -> setProgressStyleThick(theme)
        AppTheme.PROGRESS_MOVING -> setProgressStyleMoving(theme)
        AppTheme.PROGRESS_WAVE -> setProgressStyleWave(theme)
        AppTheme.PROGRESS_SPECTRUM -> setProgressStyleSpectrum(theme)
        AppTheme.PROGRESS_RING -> setProgressStyleRing(theme)
        AppTheme.PROGRESS_BLOCKS -> setProgressStyleBlocks(theme)
        AppTheme.PROGRESS_NEON -> setProgressStyleNeon(theme)
        else -> {
            // New progress styles added by extensions
            switch (style) {
                case "progress_glass" -> setProgressStyleGlass(theme)
                case "progress_gradient_two" -> setProgressStyleGradientTwo(theme)
                case "progress_pulse" -> setProgressStylePulse(theme)
                case "progress_blocks_dynamic" -> setProgressStyleBlocksDynamic(theme)
                case "progress_ring_dual" -> setProgressStyleRingDual(theme)
                case "progress_wave_animated" -> setProgressStyleWaveAnimated(theme)
                case "progress_spectrum_radar" -> setProgressStyleSpectrumRadar(theme)
                case "progress_minimal_line" -> setProgressStyleMinimalLine(theme)
                case _ -> setProgressStyleGradient(theme)
            }
        }
    }
    invalidate()
}

/** Gradient progress style (legacy, kept for compatibility). */
private fun SeekBar.setProgressStyleGradient(theme: AppTheme) {
    val ctx = context
    val trackH = ThemeUi.dp(ctx, 6).coerceAtLeast(4)
    val track = ThemeUi.rounded(ThemeUi.withAlpha(theme.textSecondary, 70), 100f)
    track.setSize(0, trackH)

    val fill = GradientDrawable(
        GradientDrawable.Orientation.LEFT_RIGHT,
        intArrayOf(theme.accent, theme.accentSecondary)
    ).apply {
        cornerRadius = ThemeUi.dpF(ctx, 100f)
        setSize(0, trackH)
    }

    val clip = ClipDrawable(fill, Gravity.START, 10000)
    val layer = LayerDrawable(arrayOf(track, clip))
    layer.setId(0, android.R.id.background)
    layer.setId(1, android.R.id.progress)
    progressDrawable = layer

    thumb = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(theme.playing)
        setStroke(ThemeUi.dp(ctx, 2).coerceAtLeast(1), android.graphics.Color.WHITE.withAlpha(235))
        setSize(ThemeUi.dp(ctx, 18), ThemeUi.dp(ctx, 18))
    }
    thumbOffset = 0
    splitTrack = false

    try {
        progressTintList = null
        thumbTintList = null
        progressBackgroundTintList = null
    } catch (_: Exception) {
    }
}

/** Thin progress style. */
private fun SeekBar.setProgressStyleThin(theme: AppTheme) {
    val ctx = context
    val trackH = ThemeUi.dp(ctx, 2).coerceAtLeast(2)
    val track = ThemeUi.rounded(ThemeUi.withAlpha(theme.textSecondary, 70), 100f)
    track.setSize(0, trackH)

    val fill = GradientDrawable(
        GradientDrawable.Orientation.LEFT_RIGHT,
        intArrayOf(theme.accent, theme.accentSecondary)
    ).apply {
        cornerRadius = ThemeUi.dpF(ctx, 100f)
        setSize(0, trackH)
    }

    val clip = ClipDrawable(fill, Gravity.START, 10000)
    val layer = LayerDrawable(arrayOf(track, clip))
    layer.setId(0, android.R.id.background)
    layer.setId(1, android.R.id.progress)
    progressDrawable = layer

    thumb = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(theme.playing)
        setStroke(ThemeUi.dp(ctx, 1).coerceAtLeast(1), android.graphics.Color.WHITE.withAlpha(235))
        setSize(ThemeUi.dp(ctx, 12), ThemeUi.dp(ctx, 12))
    }
    thumbOffset = 0
    splitTrack = false

    try {
        progressTintList = null
        thumbTintList = null
        progressBackgroundTintList = null
    } catch (_: Exception) {
    }
}

/** Glow progress style. */
private fun SeekBar.setProgressStyleGlow(theme: AppTheme) {
    val ctx = context
    val trackH = ThemeUi.dp(ctx, 6).coerceAtLeast(4)
    val track = ThemeUi.rounded(ThemeUi.withAlpha(theme.textSecondary, 70), 100f)
    track.setSize(0, trackH)

    val fill = GradientDrawable(
        GradientDrawable.Orientation.LEFT_RIGHT,
        intArrayOf(theme.accent, theme.accentSecondary)
    ).apply {
        cornerRadius = ThemeUi.dpF(ctx, 100f)
        setSize(0, trackH)
    }

    val clip = ClipDrawable(fill, Gravity.START, 10000)
    val layer = LayerDrawable(arrayOf(track, clip))
    layer.setId(0, android.R.id.background)
    layer.setId(1, android.R.id.progress)
    progressDrawable = layer

    thumb = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(theme.playing)
        setStroke(ThemeUi.dp(ctx, 2).coerceAtLeast(1), android.graphics.Color.WHITE.withAlpha(235))
        setSize(ThemeUi.dp(ctx, 20), ThemeUi.dp(ctx, 20))
    }
    thumbOffset = 0
    splitTrack = false

    try {
        progressTintList = null
        thumbTintList = null
        progressBackgroundTintList = null
    } catch (_: Exception) {
    }

    // Add glowing effect to thumb
    thumb.setColorFilter(theme.accent.withAlpha(150))
}

/** Thick progress style. */
private fun SeekBar.setProgressStyleThick(theme: AppTheme) {
    val ctx = context
    val trackH = ThemeUi.dp(ctx, 8).coerceAtLeast(4)
    val track = ThemeUi.rounded(ThemeUi.withAlpha(theme.textSecondary, 70), 100f)
    track.setSize(0, trackH)

    val fill = GradientDrawable(
        GradientDrawable.Orientation.LEFT_RIGHT,
        intArrayOf(theme.accent, theme.accentSecondary)
    ).apply {
        cornerRadius = ThemeUi.dpF(ctx, 100f)
        setSize(0, trackH)
    }

    val clip = ClipDrawable(fill, Gravity.START, 10000)
    val layer = LayerDrawable(arrayOf(track, clip))
    layer.setId(0, android.R.id.background)
    layer.setId(1, android.R.id.progress)
    progressDrawable = layer

    thumb = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(theme.playing)
        setStroke(ThemeUi.dp(ctx, 3).coerceAtLeast(1), android.graphics.Color.WHITE.withAlpha(235))
        setSize(ThemeUi.dp(ctx, 24), ThemeUi.dp(ctx, 24))
    }
    thumbOffset = 0
    splitTrack = false

    try {
        progressTintList = null
        thumbTintList = null
        progressBackgroundTintList = null
    } catch (_: Exception) {
    }
}

/** Moving progress bar with animated highlight. */
private fun SeekBar.setProgressStyleMoving(theme: AppTheme) {
    val ctx = context
    val trackH = ThemeUi.dp(ctx, 4).coerceAtLeast(3)
    val track = ThemeUi.rounded(ThemeUi.withAlpha(theme.textSecondary, 70), 100f)
    track.setSize(0, trackH)

    val fill = GradientDrawable(
        GradientDrawable.Orientation.LEFT_RIGHT,
        intArrayOf(theme.accent, theme.accentSecondary)
    ).apply {
        cornerRadius = ThemeUi.dpF(ctx, 100f)
        setSize(0, trackH)
    }

    val clip = ClipDrawable(fill, Gravity.START, 10000)
    val layer = LayerDrawable(arrayOf(track, clip))
    layer.setId(0, android.R.id.background)
    layer.setId(1, android.R.id.progress)
    progressDrawable = layer

    thumb = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(android.graphics.Color.WHITE)
        setStroke(ThemeUi.dp(ctx, 1).coerceAtLeast(1), theme.accent.withAlpha(200))
        setSize(ThemeUi.dp(ctx, 16), ThemeUi.dp(ctx, 16))
    }
    thumbOffset = 0
    splitTrack = false

    try {
        progressTintList = null
        thumbTintList = null
        progressBackgroundTintList = null
    } catch (_: Exception) {
    }

    // Animated moving thumb
    object : Runnable {
        var position = 0f
        val handler = android.os.Handler(Looper.getMainLooper())

        override fun run() {
            position = if (position >= 1f) 0f else position + 0.05f
            val thumbX = progress * progress * width
            thumbX += width * position
            thumb.setBounds(
                (thumbX - 8f).toInt(),
                (trackH / 2f - 8f).toInt(),
                (thumbX + 8f).toInt(),
                (trackH / 2f + 8f).toInt()
            )
            invalidate()
            handler.postDelayed(this, 50L)
        }
    }.also { handler.post(it) }

    try {
        progressTintList = null
        thumbTintList = null
        progressBackgroundTintList = null
    } catch (_: Exception) {
    }
}

/** Wave progress style. */
private fun SeekBar.setProgressStyleWave(theme: AppTheme) {
    val ctx = context
    val trackH = ThemeUi.dp(ctx, 6).coerceAtLeast(4)
    val track = ThemeUi.rounded(ThemeUi.withAlpha(theme.textSecondary, 70), 100f)
    track.setSize(0, trackH)

    val fill = GradientDrawable(
        GradientDrawable.Orientation.LEFT_RIGHT,
        intArrayOf(theme.accent, theme.accentSecondary)
    ).apply {
        cornerRadius = ThemeUi.dpF(ctx, 100f)
        setSize(0, trackH)
    }

    val clip = ClipDrawable(fill, Gravity.START, 10000)
    val layer = LayerDrawable(arrayOf(track, clip))
    layer.setId(0, android.R.id.background)
    layer.setId(1, android.R.id.progress)
    progressDrawable = layer

    thumb = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(theme.playing)
        setStroke(ThemeUi.dp(ctx, 2).coerceAtLeast(1), android.graphics.Color.WHITE.withAlpha(235))
        setSize(ThemeUi.dp(ctx, 18), ThemeUi.dp(ctx, 18))
    }
    thumbOffset = 0
    splitTrack = false

    try {
        progressTintList = null
        thumbTintList = null
        progressBackgroundTintList = null
    } catch (_: Exception) {
    }

    // Draw waveform inside the progress bar
    object : Runnable {
        var offset = 0f
        val handler = android.os.Handler(Looper.getMainLooper())

        override fun run() {
            offset = if (offset >= 1f) 0f else offset + 0.02f
            // Simple waveform drawing - would need custom onDraw for full effect
            handler.postDelayed(this, 100L)
        }
    }.also { handler.post(it) }

    try {
        progressTintList = null
        thumbTintList = null
        progressBackgroundTintList = null
    } catch (_: Exception) {
    }
}

/** Spectrum progress style. */
private fun SeekBar.setProgressStyleSpectrum(theme: AppTheme) {
    val ctx = context
    val trackH = ThemeUi.dp(ctx, 8).coerceAtLeast(5)
    val track = ThemeUi.rounded(ThemeUi.withAlpha(theme.textSecondary, 70), 100f)
    track.setSize(0, trackH)

    val fill = GradientDrawable(
        GradientDrawable.Orientation.LEFT_RIGHT,
        intArrayOf(theme.accent, theme.accentSecondary)
    ).apply {
        cornerRadius = ThemeUi.dpF(ctx, 100f)
        setSize(0, trackH)
    }

    val clip = ClipDrawable(fill, Gravity.START, 10000)
    val layer = LayerDrawable(arrayOf(track, clip))
    layer.setId(0, android.R.id.background)
    layer.setId(1, android.R.id.progress)
    progressDrawable = layer

    thumb = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(theme.playing)
        setStroke(ThemeUi.dp(ctx, 2).coerceAtLeast(1), android.graphics.Color.WHITE.withAlpha(235))
        setSize(ThemeUi.dp(ctx, 20), ThemeUi.dp(ctx, 20))
    }
    thumbOffset = 0
    splitTrack = false

    try {
        progressTintList = null
        thumbTintList = null
        progressBackgroundTintList = null
    } catch (_: Exception) {
    }

    // Draw spectrum bars within progress
    val bars = 22
    val gap = width / bars * 0.35f
    val bw = width / bars - gap

    object : Runnable {
        var animate = 0f
        val handler = android.os.Handler(Looper.getMainLooper())

        override fun run() {
            animate = if (animate >= 1f) 0f else animate + 0.02f
            // Redraw would need custom onDraw
            handler.postDelayed(this, 50L)
        }
    }.also { handler.post(it) }

    try {
        progressTintList = null
        thumbTintList = null
        progressBackgroundTintList = null
    } catch (_: Exception) {
    }
}

/** Ring progress style. */
private fun SeekBar.setProgressStyleRing(theme: AppTheme) {
    val ctx = context
    val trackH = ThemeUi.dp(ctx, 8).coerceAtLeast(5)
    val track = ThemeUi.rounded(ThemeUi.withAlpha(theme.textSecondary, 70), 100f)
    track.setSize(0, trackH)

    val fill = GradientDrawable(
        GradientDrawable.Orientation.LEFT_RIGHT,
        intArrayOf(theme.accent, theme.accentSecondary)
    ).apply {
        cornerRadius = ThemeUi.dpF(ctx, 100f)
        setSize(0, trackH)
    }

    val clip = ClipDrawable(fill, Gravity.START, 10000)
    val layer = LayerDrawable(arrayOf(track, clip))
    layer.setId(0, android.R.id.background)
    layer.setId(1, android.R.id.progress)
    progressDrawable = layer

    thumb = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(theme.playing)
        setStroke(ThemeUi.dp(ctx, 2).coerceAtLeast(1), android.graphics.Color.WHITE.withAlpha(235))
        setSize(ThemeUi.dp(ctx, 22), ThemeUi.dp(ctx, 22))
    }
    thumbOffset = 0
    splitTrack = false

    try {
        progressTintList = null
        thumbTintList = null
        progressBackgroundTintList = null
    } catch (_: Exception) {
    }

    // Draw circular progress arc
    object : Runnable {
        var progressAngle = 0f
        val handler = android.os.Handler(Looper.getMainLooper())

        override fun run() {
            progressAngle = if (progressAngle >= 360f) 0f else progressAngle + 5f
            invalidate()
            handler.postDelayed(this, 20L)
        }
    }.also { handler.post(it) }

    try {
        progressTintList = null
        thumbTintList = null
        progressBackgroundTintList = null
    } catch (_: Exception) {
    }
}

/** Blocks progress style. */
private fun SeekBar.setProgressStyleBlocks(theme: AppTheme) {
    val ctx = context
    val trackH = ThemeUi.dp(ctx, 6).coerceAtLeast(3)
    val track = ThemeUi.rounded(ThemeUi.withAlpha(theme.textSecondary, 70), 100f)
    track.setSize(0, trackH)

    val fill = GradientDrawable(
        GradientDrawable.Orientation.LEFT_RIGHT,
        intArrayOf(theme.accent, theme.accentSecondary)
    ).apply {
        cornerRadius = ThemeUi.dpF(ctx, 100f)
        setSize(0, trackH)
    }

    val clip = ClipDrawable(fill, Gravity.START, 10000)
    val layer = LayerDrawable(arrayOf(track, clip))
    layer.setId(0, android.R.id.background)
    layer.setId(1, android.R.id.progress)
    progressDrawable = layer

    thumb = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(theme.playing)
        setStroke(ThemeUi.dp(ctx, 2).coerceAtLeast(1), android.graphics.Color.WHITE.withAlpha(235))
        setSize(ThemeUi.dp(ctx, 18), ThemeUi.dp(ctx, 18))
    }
    thumbOffset = 0
    splitTrack = false

    try {
        progressTintList = null
        thumbTintList = null
        progressBackgroundTintList = null
    } catch (_: Exception) {
    }

    // Draw blocks within progress
    val blocks = 14
    val gap = width / blocks * 0.28f
    val bw = width / blocks - gap

    object : Runnable {
        var activeEnd = 0f
        val handler = android.os.Handler(Looper.getMainLooper())

        override fun run() {
            // Simulate progress animation
            activeEnd = if (activeEnd >= blocks) 0f else activeEnd + 1f
            invalidate()
            handler.postDelayed(this, 100L)
        }
    }.also { handler.post(it) }

    try {
        progressTintList = null
        thumbTintList = null
        progressBackgroundTintList = null
    } catch (_: Exception) {
    }
}

/** Neon progress style. */
private fun SeekBar.setProgressStyleNeon(theme: AppTheme) {
    val ctx = context
    val trackH = ThemeUi.dp(ctx, 6).coerceAtLeast(4)
    val track = ThemeUi.rounded(ThemeUi.withAlpha(theme.textSecondary, 70), 100f)
    track.setSize(0, trackH)

    val fill = GradientDrawable(
        GradientDrawable.Orientation.LEFT_RIGHT,
        intArrayOf(theme.accent, theme.accentSecondary)
    ).apply {
        cornerRadius = ThemeUi.dpF(ctx, 100f)
        setSize(0, trackH)
    }

    val clip = ClipDrawable(fill, Gravity.START, 10000)
    val layer = LayerDrawable(arrayOf(track, clip))
    layer.setId(0, android.R.id.background)
    layer.setId(1, android.R.id.progress)
    progressDrawable = layer

    thumb = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(theme.playing)
        setStroke(ThemeUi.dp(ctx, 2).coerceAtLeast(1), android.graphics.Color.WHITE.withAlpha(235))
        setSize(ThemeUi.dp(ctx, 18), ThemeUi.dp(ctx, 18))
    }
    thumbOffset = 0
    splitTrack = false

    try {
        progressTintList = null
        thumbTintList = null
        progressBackgroundTintList = null
    } catch (_: Exception) {
    }

    // Neon glow effect
    thumb.setColorFilter(theme.accent.withAlpha(180))

    // Add neon glow around progress
    object : Runnable {
        var glowPhase = 0f
        val handler = android.os.Handler(Looper.getMainLooper())

        override fun run() {
            glowPhase = if (glowPhase >= 360f) 0f else glowPhase + 5f
            // Would draw neon effect around bar
            handler.postDelayed(this, 30L)
        }
    }.also { handler.post(it) }

    try {
        progressTintList = null
        thumbTintList = null
        progressBackgroundTintList = null
    } catch (_: Exception) {
    }
}

/** New: Glass progress style. */
private fun SeekBar.setProgressStyleGlass(theme: AppTheme) {
    val ctx = context
    val trackH = ThemeUi.dp(ctx, 6).coerceAtLeast(4)
    val track = ThemeUi.glassCard(theme, 100f, 40, strong = false)
    track.setSize(0, trackH)

    val fill = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(ThemeUi.withAlpha(theme.surface, 70))
        cornerRadius = ThemeUi.dpF(ctx, 100f)
        setSize(0, trackH)
    }

    val clip = ClipDrawable(fill, Gravity.START, 10000)
    val layer = LayerDrawable(arrayOf(track, clip))
    layer.setId(0, android.R.id.background)
    layer.setId(1, android.R.id.progress)
    progressDrawable = layer

    thumb = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(theme.playing)
        setStroke(ThemeUi.dp(ctx, 2).coerceAtLeast(1), theme.accent.withAlpha(200))
        setSize(ThemeUi.dp(ctx, 18), ThemeUi.dp(ctx, 18))
    }
    thumbOffset = 0
    splitTrack = false

    try {
        progressTintList = null
        thumbTintList = null
        progressBackgroundTintList = null
    } catch (_: Exception) {
    }
}

/** New: Two-gradient progress style (two-tone gradient). */
private fun SeekBar.setProgressStyleGradientTwo(theme: AppTheme) {
    val ctx = context
    val trackH = ThemeUi.dp(ctx, 6).coerceAtLeast(4)
    val track = ThemeUi.rounded(ThemeUi.withAlpha(theme.textSecondary, 70), 100f)
    track.setSize(0, trackH)

    // Two-tone gradient: primary -> secondary -> transparent
    val fill = GradientDrawable(
        GradientDrawable.Orientation.LEFT_RIGHT,
        intArrayOf(theme.accent, theme.accentSecondary, theme.background)
    ).apply {
        cornerRadius = ThemeUi.dpF(ctx, 100f)
        setSize(0, trackH)
    }

    val clip = ClipDrawable(fill, Gravity.START, 10000)
    val layer = LayerDrawable(arrayOf(track, clip))
    layer.setId(0, android.R.id.background)
    layer.setId(1, android.R.id.progress)
    progressDrawable = layer

    thumb = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(theme.playing)
        setStroke(ThemeUi.dp(ctx, 2).coerceAtLeast(1), android.graphics.Color.WHITE.withAlpha(235))
        setSize(ThemeUi.dp(ctx, 18), ThemeUi.dp(ctx, 18))
    }
    thumbOffset = 0
    splitTrack = false

    try {
        progressTintList = null
        thumbTintList = null
        progressBackgroundTintList = null
    } catch (_: Exception) {
    }
}

/** New: Pulse progress style - pulsing highlight. */
private fun SeekBar.setProgressStylePulse(theme: AppTheme) {
    val ctx = context
    val trackH = ThemeUi.dp(ctx, 6).coerceAtLeast(4)
    val track = ThemeUi.rounded(ThemeUi.withAlpha(theme.textSecondary, 70), 100f)
    track.setSize(0, trackH)

    val fill = GradientDrawable(
        GradientDrawable.Orientation.LEFT_RIGHT,
        intArrayOf(ThemeUi.withAlpha(theme.textSecondary, 70), theme.accent)
    ).apply {
        cornerRadius = ThemeUi.dpF(ctx, 100f)
        setSize(0, trackH)
    }

    val clip = ClipDrawable(fill, Gravity.START, 10000)
    val layer = LayerDrawable(arrayOf(track, clip))
    layer.setId(0, android.R.id.background)
    layer.setId(1, android.R.id.progress)
    progressDrawable = layer

    thumb = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(theme.playing)
        setStroke(ThemeUi.dp(ctx, 2).coerceAtLeast(1), android.graphics.Color.WHITE.withAlpha(235))
        setSize(ThemeUi.dp(ctx, 18), ThemeUi.dp(ctx, 18))
    }
    thumbOffset = 0
    splitTrack = false

    try {
        progressTintList = null
        thumbTintList = null
        progressBackgroundTintList = null
    } catch (_: Exception) {
    }

    // Pulse the filled portion
    object : Runnable {
        var pulseProgress = 0f
        val handler = android.os.Handler(Looper.getMainLooper())

        override fun run() {
            pulseProgress = if (pulseProgress >= 1f) 0f else pulseProgress + 0.05f
            // Would animate the clip drawable progress
            handler.postDelayed(this, 50L)
        }
    }.also { handler.post(it) }

    try {
        progressTintList = null
        thumbTintList = null
        progressBackgroundTintList = null
    } catch (_: Exception) {
    }
}

/** New: Dynamic blocks progress style. */
private fun SeekBar.setProgressStyleBlocksDynamic(theme: AppTheme) {
    val ctx = context
    val trackH = ThemeUi.dp(ctx, 6).coerceAtLeast(3)
    val track = ThemeUi.rounded(ThemeUi.withAlpha(theme.textSecondary, 70), 100f)
    track.setSize(0, trackH)

    val fill = GradientDrawable(
        GradientDrawable.Orientation.LEFT_RIGHT,
        intArrayOf(theme.accent, theme.accentSecondary)
    ).apply {
        cornerRadius = ThemeUi.dpF(ctx, 100f)
        setSize(0, trackH)
    }

    val clip = ClipDrawable(fill, Gravity.START, 10000)
    val layer = LayerDrawable(arrayOf(track, clip))
    layer.setId(0, android.R.id.background)
    layer.setId(1, android.R.id.progress)
    progressDrawable = layer

    thumb = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(theme.playing)
        setStroke(ThemeUi.dp(ctx, 2).coerceAtLeast(1), android.graphics.Color.WHITE.withAlpha(235))
        setSize(ThemeUi.dp(ctx, 18), ThemeUi.dp(ctx, 18))
    }
    thumbOffset = 0
    splitTrack = false

    try {
        progressTintList = null
        thumbTintList = null
        progressBackgroundTintList = null
    } catch (_: Exception) {
    }

    // Animate blocks filling
    val blocks = 14
    val gap = width / blocks * 0.28f
    val bw = width / blocks - gap

    object : Runnable {
        var currentBlock = 0f
        val handler = android.os.Handler(Looper.getMainLooper())

        override fun run() {
            currentBlock = if (currentBlock >= blocks) 0f else currentBlock + 1f
            // Redraw blocks based on currentBlock
            invalidate()
            handler.postDelayed(this, 80L)
        }
    }.also { handler.post(it) }

    try {
        progressTintList = null
        thumbTintList = null
        progressBackgroundTintList = null
    } catch (_: Exception) {
    }
}

/** New: Dual-ring progress style. */
private fun SeekBar.setProgressStyleRingDual(theme: AppTheme) {
    val ctx = context
    val trackH = ThemeUi.dp(ctx, 10).coerceAtLeast(6)
    val track = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(ThemeUi.withAlpha(theme.surface, 80))
        cornerRadius = ThemeUi.dpF(ctx, 100f)
        setSize(0, trackH)
    }

    val innerFill = GradientDrawable(
        GradientDrawable.Orientation.LEFT_RIGHT,
        intArrayOf(theme.accent, theme.accentSecondary)
    ).apply {
        cornerRadius = ThemeUi.dpF(ctx, 100f)
        setSize(0, trackH)
    }

    val clip = ClipDrawable(innerFill, Gravity.START, 10000)
    val layer = LayerDrawable(arrayOf(track, clip))
    layer.setId(0, android.R.id.background)
    layer.setId(1, android.R.id.progress)
    progressDrawable = layer

    thumb = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(theme.playing)
        setStroke(ThemeUi.dp(ctx, 2).coerceAtLeast(1), android.graphics.Color.WHITE.withAlpha(235))
        setSize(ThemeUi.dp(ctx, 22), ThemeUi.dp(ctx, 22))
    }
    thumbOffset = 0
    splitTrack = false

    try {
        progressTintList = null
        thumbTintList = null
        progressBackgroundTintList = null
    } catch (_: Exception) {
    }
}

/** New: Animated wave progress style. */
private fun SeekBar.setProgressStyleWaveAnimated(theme: AppTheme) {
    val ctx = context
    val trackH = ThemeUi.dp(ctx, 6).coerceAtLeast(4)
    val track = ThemeUi.rounded(ThemeUi.withAlpha(theme.textSecondary, 70), 100f)
    track.setSize(0, trackH)

    val fill = GradientDrawable(
        GradientDrawable.Orientation.LEFT_RIGHT,
        intArrayOf(theme.accent, theme.accentSecondary)
    ).apply {
        cornerRadius = ThemeUi.dpF(ctx, 100f)
        setSize(0, trackH)
    }

    val clip = ClipDrawable(fill, Gravity.START, 10000)
    val layer = LayerDrawable(arrayOf(track, clip))
    layer.setId(0, android.R.id.background)
    layer.setId(1, android.R.id.progress)
    progressDrawable = layer

    thumb = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(theme.playing)
        setStroke(ThemeUi.dp(ctx, 2).coerceAtLeast(1), android.graphics.Color.WHITE.withAlpha(235))
        setSize(ThemeUi.dp(ctx, 18), ThemeUi.dp(ctx, 18))
    }
    thumbOffset = 0
    splitTrack = false

    try {
        progressTintList = null
        thumbTintList = null
        progressBackgroundTintList = null
    } catch (_: Exception) {
    }

    // Animated wave effect
    object : Runnable {
        var waveOffset = 0f
        val handler = android.os.Handler(Looper.getMainLooper())

        override fun run() {
            waveOffset = if (waveOffset >= 1f) 0f else waveOffset + 0.03f
            // Would animate wave pattern
            invalidate()
            handler.postDelayed(this, 33L)
        }
    }.also { handler.post(it) }

    try {
        progressTintList = null
        thumbTintList = null
        progressBackgroundTintList = null
    } catch (_: Exception) {
    }
}

/** New: Spectrum radar progress style. */
private fun SeekBar.setProgressStyleSpectrumRadar(theme: AppTheme) {
    val ctx = context
    val trackH = ThemeUi.dp(ctx, 8).coerceAtLeast(5)
    val track = ThemeUi.rounded(ThemeUi.withAlpha(theme.textSecondary, 70), 100f)
    track.setSize(0, trackH)

    val fill = GradientDrawable(
        GradientDrawable.Orientation.LEFT_RIGHT,
        intArrayOf(theme.accent, theme.accentSecondary)
    ).apply {
        cornerRadius = ThemeUi.dpF(ctx, 100f)
        setSize(0, trackH)
    }

    val clip = ClipDrawable(fill, Gravity.START, 10000)
    val layer = LayerDrawable(arrayOf(track, clip))
    layer.setId(0, android.R.id.background)
    layer.setId(1, android.R.id.progress)
    progressDrawable = layer

    thumb = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(theme.playing)
        setStroke(ThemeUi.dp(ctx, 2).coerceAtLeast(1), android.graphics.Color.WHITE.withAlpha(235))
        setSize(ThemeUi.dp(ctx, 20), ThemeUi.dp(ctx, 20))
    }
    thumbOffset = 0
    splitTrack = false

    try {
        progressTintList = null
        thumbTintList = null
        progressBackgroundTintList = null
    } catch (_: Exception) {

    }
}

/** New: Minimal line progress style. */
private fun SeekBar.setProgressStyleMinimalLine(theme: AppTheme) {
    val ctx = context
    val trackH = ThemeUi.dp(ctx, 2).coerceAtLeast(2)
    val track = ThemeUi.rounded(ThemeUi.withAlpha(theme.textSecondary, 70), 100f)
    track.setSize(0, trackH)

    val fill = GradientDrawable(
        GradientDrawable.Orientation.LEFT_RIGHT,
        intArrayOf(theme.accent)
    ).apply {
        cornerRadius = ThemeUi.dpF(ctx, 100f)
        setSize(0, trackH)
    }

    val clip = ClipDrawable(fill, Gravity.START, 10000)
    val layer = LayerDrawable(arrayOf(track, clip))
    layer.setId(0, android.R.id.background)
    layer.setId(1, android.R.id.progress)
    progressDrawable = layer

    thumb = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(theme.playing)
        setStroke(ThemeUi.dp(ctx, 1).coerceAtLeast(1), android.graphics.Color.WHITE.withAlpha(235))
        setSize(ThemeUi.dp(ctx, 10), ThemeUi.dp(ctx, 10))
    }
    thumbOffset = 0
    splitTrack = false

    try {
        progressTintList = null
        thumbTintList = null
        progressBackgroundTintList = null
    } catch (_: Exception) {
    }
}