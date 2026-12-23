package com.musmusik.app.extensions.progress

import android.graphics.Color
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.widget.SeekBar
import com.musmusik.app.AppTheme
import com.musmusik.app.ThemeUi
import com.musmusik.app.VisualizerView
import com.musmusik.app.WaveSeekBar

/**
 * Extensions for progress bar styles.
 * Adds new progress bar styles beyond the existing gradient/thin/glow/thick/moving/wave/spectrum/ring/blocks/neon.
 * These extensions enable the "many progress bar variants" requirement from the TZ.
 */

/** Parameters describing the look of one progress style. */
private data class ProgressStyleSpec(
    val heightDp: Int,
    val thumbDp: Int,
    val strokeDp: Int,
    val fillColors: (AppTheme) -> IntArray,
    val thumbColor: (AppTheme) -> Int
)

private fun progressSpec(style: String): ProgressStyleSpec {
    val twoTone = { t: AppTheme -> intArrayOf(t.accent, t.accentSecondary) }
    val threeTone = { t: AppTheme -> intArrayOf(t.accent, t.accentSecondary, t.background) }
    return when (style) {
        AppTheme.PROGRESS_THIN, AppTheme.PROGRESS_MINIMAL_LINE ->
            ProgressStyleSpec(2, 10, 1, twoTone) { it.playing }
        AppTheme.PROGRESS_GLOW ->
            ProgressStyleSpec(6, 20, 2, twoTone) { it.playing }
        AppTheme.PROGRESS_THICK ->
            ProgressStyleSpec(8, 24, 3, twoTone) { it.playing }
        AppTheme.PROGRESS_MOVING ->
            ProgressStyleSpec(4, 16, 1, twoTone) { Color.WHITE }
        AppTheme.PROGRESS_WAVE, AppTheme.PROGRESS_WAVE_ANIMATED ->
            ProgressStyleSpec(6, 18, 2, twoTone) { it.playing }
        AppTheme.PROGRESS_SPECTRUM, AppTheme.PROGRESS_SPECTRUM_RADAR ->
            ProgressStyleSpec(8, 20, 2, twoTone) { it.playing }
        AppTheme.PROGRESS_RING, AppTheme.PROGRESS_RING_DUAL ->
            ProgressStyleSpec(8, 22, 2, twoTone) { it.playing }
        AppTheme.PROGRESS_BLOCKS, AppTheme.PROGRESS_BLOCKS_DYNAMIC ->
            ProgressStyleSpec(6, 18, 2, twoTone) { it.playing }
        AppTheme.PROGRESS_NEON ->
            ProgressStyleSpec(6, 18, 2, twoTone) { it.accent }
        AppTheme.PROGRESS_GLASS ->
            ProgressStyleSpec(6, 18, 2, twoTone) { it.playing }
        AppTheme.PROGRESS_GRADIENT_TWO ->
            ProgressStyleSpec(6, 18, 2, threeTone) { it.playing }
        AppTheme.PROGRESS_PULSE ->
            ProgressStyleSpec(6, 20, 2, twoTone) { it.playing }
        else -> ProgressStyleSpec(6, 18, 2, twoTone) { it.playing }
    }
}

/** Extends SeekBar with themed progress styles. */
fun SeekBar.setProgressStyleExtended(style: String, theme: AppTheme) {
    val normalized = when (style) {
        "progress_glass" -> AppTheme.PROGRESS_GLASS
        "progress_gradient_two" -> AppTheme.PROGRESS_GRADIENT_TWO
        "progress_pulse" -> AppTheme.PROGRESS_PULSE
        "progress_blocks_dynamic" -> AppTheme.PROGRESS_BLOCKS_DYNAMIC
        "progress_ring_dual" -> AppTheme.PROGRESS_RING_DUAL
        "progress_wave_animated" -> AppTheme.PROGRESS_WAVE_ANIMATED
        "progress_spectrum_radar" -> AppTheme.PROGRESS_SPECTRUM_RADAR
        "progress_minimal_line" -> AppTheme.PROGRESS_MINIMAL_LINE
        else -> style
    }
    val spec = progressSpec(normalized)
    val ctx = context
    val trackH = ThemeUi.dp(ctx, spec.heightDp).coerceAtLeast(2)

    val trackColor = if (normalized == AppTheme.PROGRESS_GLASS) {
        ThemeUi.withAlpha(theme.surface, 70)
    } else {
        ThemeUi.withAlpha(theme.textSecondary, 70)
    }
    val track = ThemeUi.rounded(trackColor, 100f)
    track.setSize(0, trackH)

    val fill = GradientDrawable(
        GradientDrawable.Orientation.LEFT_RIGHT,
        spec.fillColors(theme)
    ).apply {
        cornerRadius = ThemeUi.dpF(ctx, 100f)
        setSize(0, trackH)
    }

    val clip = ClipDrawable(fill, Gravity.START, 10000)
    val layer = LayerDrawable(arrayOf(track, clip))
    layer.setId(0, android.R.id.background)
    layer.setId(1, android.R.id.progress)
    progressDrawable = layer

    val strokeColor = when (normalized) {
        AppTheme.PROGRESS_NEON, AppTheme.PROGRESS_GLASS, AppTheme.PROGRESS_MOVING ->
            ThemeUi.withAlpha(theme.accent, 200)
        else -> ThemeUi.withAlpha(Color.WHITE, 235)
    }
    thumb = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(spec.thumbColor(theme))
        setStroke(ThemeUi.dp(ctx, spec.strokeDp).coerceAtLeast(1), strokeColor)
        setSize(ThemeUi.dp(ctx, spec.thumbDp), ThemeUi.dp(ctx, spec.thumbDp))
    }
    thumbOffset = 0
    splitTrack = false

    try {
        progressTintList = null
        thumbTintList = null
        progressBackgroundTintList = null
    } catch (_: Exception) {
    }
    invalidate()
}

/** Compat extension for the custom WaveSeekBar used by the player. */
fun WaveSeekBar.setProgressStyleExtended(style: String, theme: AppTheme) {
    setTheme(theme)
    setStyle(style)
}

/** Visualizer bars accept the same named progress style without failing. */
fun VisualizerView.setProgressStyleExtended(style: String, theme: AppTheme) {
    setTheme(theme)
    invalidate()
}
