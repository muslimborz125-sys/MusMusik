package com.musmusik.app.extensions.visualizer

import com.musmusik.app.AppTheme
import com.musmusik.app.VisualizerView

/** Preserve saved names. Rendering belongs to the attached view and its real Canvas. */
fun VisualizerView.setModeExtended(mode: String, theme: AppTheme, timeMs: Long = 0L) {
    setTheme(theme)
    setMode(mode.removePrefix("visualizer_"))
}
