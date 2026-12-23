package com.musmusik.app.extensions.player

import com.musmusik.app.AppTheme
import com.musmusik.app.ArtworkView
import com.musmusik.app.R
import com.musmusik.app.VisualizerView
import com.musmusik.app.WaveSeekBar
import com.musmusik.app.ThemeUi
import android.content.Context
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView

private val MATCH_PARENT = ViewGroup.LayoutParams.MATCH_PARENT
private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

private fun seekHeightDp(context: Context, style: String): Int {
    val h = when (style) {
        AppTheme.PROGRESS_THIN, AppTheme.PROGRESS_MINIMAL_LINE -> 6
        AppTheme.PROGRESS_THICK, AppTheme.PROGRESS_RING, AppTheme.PROGRESS_RING_DUAL -> 14
        AppTheme.PROGRESS_SPECTRUM, AppTheme.PROGRESS_SPECTRUM_RADAR -> 12
        else -> 10
    }
    return ThemeUi.dp(context, h)
}

private fun progressBlock(context: Context, theme: AppTheme): LinearLayout {
    return LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        setPadding(
            ThemeUi.dp(context, 12),
            ThemeUi.dp(context, 8),
            ThemeUi.dp(context, 12),
            ThemeUi.dp(context, 4)
        )
        addView(
            WaveSeekBar(context).apply { id = R.id.seekBar },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ThemeUi.dp(context, 10)
            )
        )
    }
}

/**
 * Extensions for player layout compositions.
 * Adds new player layout types beyond the existing 15+ layouts.
 * These extensions enable the "many player variants" requirement from the TZ.
 */
fun FrameLayout.playerStage(
    context: Context,
    theme: AppTheme,
    coverSize: Int,
    onCoverClick: () -> Unit = {}
): FrameLayout {
    val stage = FrameLayout(context).apply {
        addView(ArtworkView(context).apply {
            id = R.id.coverImage
            layoutParams = FrameLayout.LayoutParams(coverSize, coverSize, android.view.Gravity.CENTER)
        })
        addView(VisualizerView(context).apply {
            id = android.view.View.generateViewId()
            layoutParams = FrameLayout.LayoutParams(coverSize, coverSize, android.view.Gravity.CENTER)
        })
    }
    stage.setOnClickListener { onCoverClick() }
    return stage
}

/**
 * Creates a hero/minimal player layout composition.
 * Hero layout: large cover with minimal UI around it.
 */
fun LinearLayout.heroLayout(
    context: Context,
    theme: AppTheme,
    coverSize: Int,
    progressX: Int,
    progressY: Int,
    controlsY: Int
): LinearLayout {
    val panel = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        )
        setPadding(
            ThemeUi.dp(context, 14),
            ThemeUi.dp(context, 14),
            ThemeUi.dp(context, 14),
            ThemeUi.dp(context, 12)
        )
    }
    
    // Large cover area
    val coverArea = FrameLayout(context).apply {
        layoutParams = LinearLayout.LayoutParams(coverSize, coverSize)
        setPadding(0, 0, 0, ThemeUi.dp(context, 4))
    }
    
    // Add cover + visualizer stage
    coverArea.apply {
        addView(
            FrameLayout(context).playerStage(context, theme, coverSize) { /* cover click */ },
            FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, android.view.Gravity.CENTER)
        )
    }
    panel.addView(coverArea)
    
    // Progress bar
    val progressBar = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            seekHeightDp(context, theme.progressStyle)
        )
        setPadding(
            ThemeUi.dp(context, 12),
            ThemeUi.dp(context, 4),
            ThemeUi.dp(context, 12),
            ThemeUi.dp(context, 4)
        )
    }
    progressBar.addView(
        com.musmusik.app.WaveSeekBar(context).apply { id = R.id.seekBar },
        LinearLayout.LayoutParams(MATCH_PARENT, seekHeightDp(context, theme.progressStyle))
    )
    // Add times row
    progressBar.addView(
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                ThemeUi.dp(context, 30)
            )
            addView(
                TextView(context).apply {
                    id = R.id.timeText
                    text = "0:00"
                    textSize = 12f
                    setTextColor(theme.textSecondary)
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                TextView(context).apply {
                    id = R.id.counterText
                    textSize = 12f
                    setTextColor(theme.textSecondary)
                    gravity = android.view.Gravity.CENTER
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                TextView(context).apply {
                    id = R.id.durationText
                    text = "0:00"
                    textSize = 12f
                    setTextColor(theme.textSecondary)
                },
                LinearLayout.LayoutParams(WRAP, WRAP)
            )
        },
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
    )
    panel.addView(progressBar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP))
    
    // Controls row
    val controls = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            ThemeUi.dp(context, 72)
        )
        setGravity(android.view.Gravity.CENTER_VERTICAL)
        setPadding(
            ThemeUi.dp(context, 12),
            0,
            ThemeUi.dp(context, 12),
            0
        )
    }
    // Add navigation buttons
    controls.addView(
        ImageView(context).apply {
            id = R.id.btnPrev
            setImageResource(R.drawable.ic_prev)
            layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 46), ThemeUi.dp(context, 46))
            setOnClickListener { /* prev track */ }
        },
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )
    controls.addView(
        ImageView(context).apply {
            id = R.id.btnPlay
            setImageResource(if (/* playing */ false) R.drawable.ic_pause else R.drawable.ic_play)
            layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 72), ThemeUi.dp(context, 72))
            setOnClickListener { /* toggle play */ }
        },
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )
    controls.addView(
        ImageView(context).apply {
            id = R.id.btnNext
            setImageResource(R.drawable.ic_next)
            layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 46), ThemeUi.dp(context, 46))
            setOnClickListener { /* next track */ }
        },
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )
    // Add shuffle/repeat
    controls.addView(
        ImageView(context).apply {
            id = R.id.btnShuffle
            setImageResource(R.drawable.ic_shuffle)
            layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 40), ThemeUi.dp(context, 40))
            setAlpha(if (/* shuffled */ false) 1f else 0.4f)
        },
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )
    controls.addView(
        ImageView(context).apply {
            id = R.id.btnRepeat
            setImageResource(R.drawable.ic_repeat)
            layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 40), ThemeUi.dp(context, 40))
            setAlpha(0.4f)
        },
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )
    panel.addView(controls, LinearLayout.LayoutParams(MATCH_PARENT, WRAP))
    
    // Secondary row (timer, favorites)
    val secondary = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            ThemeUi.dp(context, 38)
        )
        setGravity(android.view.Gravity.CENTER_VERTICAL)
        setPadding(
            ThemeUi.dp(context, 12),
            ThemeUi.dp(context, 4),
            ThemeUi.dp(context, 12),
            ThemeUi.dp(context, 4)
        )
    }
    secondary.addView(
        TextView(context).apply {
            text = "Таймер"
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(WRAP, WRAP)
            setPadding(ThemeUi.dp(context, 12), 0, ThemeUi.dp(context, 12), 0)
        },
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )
    secondary.addView(
        ImageView(context).apply {
            id = R.id.btnHeart
            setImageResource(R.drawable.heart_empty)
            layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 44), ThemeUi.dp(context, 44))
            setAlpha(0.4f)
        },
        LinearLayout.LayoutParams(ThemeUi.dp(context, 44), ThemeUi.dp(context, 44))
    )
    panel.addView(secondary, LinearLayout.LayoutParams(MATCH_PARENT, WRAP))
    
    return panel
}

/**
 * Creates a vinyl player layout composition.
 * Vinyl-themed player with record visualizer aesthetic.
 */
fun LinearLayout.vinylLayout(
    context: Context,
    theme: AppTheme,
    coverSize: Int,
    stagePad: Int = 12
): LinearLayout {
    val deck = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.MATCH_PARENT
        )
        setPadding(
            ThemeUi.dp(context, 14),
            ThemeUi.dp(context, 14),
            ThemeUi.dp(context, 14),
            ThemeUi.dp(context, 12)
        )
    }
    
    // Stage frame (cover + visualizer)
    val stage = FrameLayout(context).apply {
        layoutParams = LinearLayout.LayoutParams(coverSize, coverSize)
    }
    stage.apply {
        addView(
            FrameLayout(context).playerStage(context, theme, coverSize) { /* cover click */ },
            FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, android.view.Gravity.CENTER)
        )
    }
    deck.addView(stage, LinearLayout.LayoutParams(MATCH_PARENT, coverSize))
    
    // Progress block
    deck.addView(
        progressBlock(context, theme),
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
    )
    
    // Controls
    deck.addView(
        ImageView(context).apply {
            id = R.id.btnShuffle
            setImageResource(R.drawable.ic_shuffle)
            layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 40), ThemeUi.dp(context, 40))
        },
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )
    deck.addView(
        ImageView(context).apply {
            id = R.id.btnPrev
            setImageResource(R.drawable.ic_prev)
            layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 46), ThemeUi.dp(context, 46))
        },
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )
    deck.addView(
        ImageView(context).apply {
            id = R.id.btnPlay
            setImageResource(if (/* playing */ false) R.drawable.ic_pause else R.drawable.ic_play)
            layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 72), ThemeUi.dp(context, 72))
        },
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )
    deck.addView(
        ImageView(context).apply {
            id = R.id.btnNext
            setImageResource(R.drawable.ic_next)
            layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 46), ThemeUi.dp(context, 46))
        },
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )
    deck.addView(
        ImageView(context).apply {
            id = R.id.btnRepeat
            setImageResource(R.drawable.ic_repeat)
            layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 40), ThemeUi.dp(context, 40))
        },
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )
    
    // Secondary row
    deck.addView(
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
            setPadding(ThemeUi.dp(context, 14), ThemeUi.dp(context, 8), ThemeUi.dp(context, 14), ThemeUi.dp(context, 8))
            addView(
                ImageView(context).apply {
                    id = R.id.btnStop
                    setImageResource(R.drawable.ic_stop)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 40), ThemeUi.dp(context, 40))
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                TextView(context).apply {
                    text = "Таймер"
                    textSize = 12f
                    layoutParams = LinearLayout.LayoutParams(WRAP, WRAP)
                    setPadding(ThemeUi.dp(context, 12), 0, ThemeUi.dp(context, 12), 0)
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
        },
        LinearLayout.LayoutParams(WRAP, ThemeUi.dp(context, 38))
    )
    
    // Title area
    deck.addView(
        TextView(context).apply {
            text = "Название композиции"
            textSize = 18f
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
            setPadding(0, ThemeUi.dp(context, 6), 0, 0)
        },
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
    )
    
    return deck
}

/**
 * Creates a circular player layout composition.
 * Player with circular cover and circular progress.
 */
fun LinearLayout.circularLayout(
    context: Context,
    theme: AppTheme,
    coverSize: Int,
    progressX: Int,
    progressY: Int
): LinearLayout {
    val panel = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        )
        setPadding(
            ThemeUi.dp(context, 12),
            ThemeUi.dp(context, 12),
            ThemeUi.dp(context, 12),
            ThemeUi.dp(context, 12)
        )
    }
    
    // Circular stage
    val stage = FrameLayout(context).apply {
        layoutParams = LinearLayout.LayoutParams(coverSize, coverSize)
    }
    stage.apply {
        addView(
            FrameLayout(context).playerStage(context, theme, coverSize) { /* cover click */ },
            FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, android.view.Gravity.CENTER)
        )
    }
    panel.addView(stage, LinearLayout.LayoutParams(MATCH_PARENT, coverSize))
    
    // Progress
    panel.addView(
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
            setPadding(ThemeUi.dp(context, 12), ThemeUi.dp(context, 8), ThemeUi.dp(context, 12), ThemeUi.dp(context, 4))
            addView(
                com.musmusik.app.WaveSeekBar(context).apply { id = R.id.seekBar },
                LinearLayout.LayoutParams(MATCH_PARENT, seekHeightDp(context, theme.progressStyle))
            )
            addView(
                LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, ThemeUi.dp(context, 30))
                    addView(
                        TextView(context).apply {
                            text = "0:00"
                            textSize = 12f
                            setTextColor(theme.textSecondary)
                        },
                        LinearLayout.LayoutParams(0, WRAP, 1f)
                    )
                    addView(
                        TextView(context).apply {
                            id = R.id.counterText
                            textSize = 12f
                            setTextColor(theme.textSecondary)
                            gravity = android.view.Gravity.CENTER
                        },
                        LinearLayout.LayoutParams(0, WRAP, 1f)
                    )
                    addView(
                        TextView(context).apply {
                            text = "0:00"
                            textSize = 12f
                            setTextColor(theme.textSecondary)
                        },
                        LinearLayout.LayoutParams(WRAP, WRAP)
                    )
                },
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
            )
        },
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
    )
    
    // Controls
    panel.addView(
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, ThemeUi.dp(context, 72))
            setGravity(android.view.Gravity.CENTER_VERTICAL)
            setPadding(ThemeUi.dp(context, 12), 0, ThemeUi.dp(context, 12), 0)
            addView(
                ImageView(context).apply {
                    id = R.id.btnShuffle
                    setImageResource(R.drawable.ic_shuffle)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 40), ThemeUi.dp(context, 40))
                    setAlpha(if (/* shuffled */ false) 1f else 0.4f)
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                ImageView(context).apply {
                    id = R.id.btnPrev
                    setImageResource(R.drawable.ic_prev)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 46), ThemeUi.dp(context, 46))
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                ImageView(context).apply {
                    id = R.id.btnPlay
                    setImageResource(if (/* playing */ false) R.drawable.ic_pause else R.drawable.ic_play)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 72), ThemeUi.dp(context, 72))
                    setOnClickListener { /* toggle */ }
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                ImageView(context).apply {
                    id = R.id.btnNext
                    setImageResource(R.drawable.ic_next)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 46), ThemeUi.dp(context, 46))
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                ImageView(context).apply {
                    id = R.id.btnRepeat
                    setImageResource(R.drawable.ic_repeat)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 40), ThemeUi.dp(context, 40))
                    setAlpha(0.4f)
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
        },
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
    )
    
    // Secondary row
    panel.addView(
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, ThemeUi.dp(context, 38))
            setGravity(android.view.Gravity.CENTER_VERTICAL)
            setPadding(ThemeUi.dp(context, 12), ThemeUi.dp(context, 4), ThemeUi.dp(context, 12), ThemeUi.dp(context, 4))
            addView(
                ImageView(context).apply {
                    id = R.id.btnStop
                    setImageResource(R.drawable.ic_stop)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 40), ThemeUi.dp(context, 40))
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                TextView(context).apply {
                    text = "Таймер"
                    textSize = 12f
                    layoutParams = LinearLayout.LayoutParams(WRAP, WRAP)
                    setPadding(ThemeUi.dp(context, 12), 0, ThemeUi.dp(context, 12), 0)
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                ImageView(context).apply {
                    id = R.id.btnHeart
                    setImageResource(R.drawable.heart_empty)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 44), ThemeUi.dp(context, 44))
                    setAlpha(0.4f)
                },
                LinearLayout.LayoutParams(ThemeUi.dp(context, 44), ThemeUi.dp(context, 44))
            )
        },
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
    )
    
    return panel
}

/**
 * Creates a compact player layout composition.
 * Compact, space-efficient player design.
 */
fun LinearLayout.compactLayout(
    context: Context,
    theme: AppTheme,
    coverSize: Int
): LinearLayout {
    val panel = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        )
        setPadding(
            ThemeUi.dp(context, 12),
            ThemeUi.dp(context, 12),
            ThemeUi.dp(context, 12),
            ThemeUi.dp(context, 10)
        )
    }
    
    // Cover + progress in one row
    val topRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            coverSize * 1.2f.toInt()
        )
        setGravity(android.view.Gravity.CENTER_VERTICAL)
        setPadding(
            ThemeUi.dp(context, 8),
            0,
            ThemeUi.dp(context, 8),
            0
        )
    }
    
    // Cover
    topRow.addView(
        com.musmusik.app.ArtworkView(context).apply {
            id = R.id.coverImage
            layoutParams = LinearLayout.LayoutParams(coverSize, coverSize)
        },
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )
    
    // Progress bar
    topRow.addView(
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
            setPadding(ThemeUi.dp(context, 8), 0, 0, 0)
            addView(
                com.musmusik.app.WaveSeekBar(context).apply { id = R.id.seekBar },
                LinearLayout.LayoutParams(MATCH_PARENT, seekHeightDp(context, theme.progressStyle))
            )
            addView(
                LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, ThemeUi.dp(context, 30))
                    addView(
                        TextView(context).apply {
                            text = "0:00"
                            textSize = 11f
                            setTextColor(theme.textSecondary)
                        },
                        LinearLayout.LayoutParams(0, WRAP, 1f)
                    )
                    addView(
                        TextView(context).apply {
                            id = R.id.counterText
                            textSize = 11f
                            setTextColor(theme.textSecondary)
                            gravity = android.view.Gravity.CENTER
                        },
                        LinearLayout.LayoutParams(0, WRAP, 1f)
                    )
                    addView(
                        TextView(context).apply {
                            text = "0:00"
                            textSize = 11f
                            setTextColor(theme.textSecondary)
                        },
                        LinearLayout.LayoutParams(WRAP, WRAP)
                    )
                },
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
            )
        },
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )
    
    panel.addView(topRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP))
    
    // Controls in a compact bar
    val controls = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, ThemeUi.dp(context, 44))
        setGravity(android.view.Gravity.CENTER_VERTICAL)
        setPadding(
            ThemeUi.dp(context, 10),
            0,
            ThemeUi.dp(context, 10),
            0
        )
    }
    controls.addView(
        ImageView(context).apply {
            id = R.id.btnPrev
            setImageResource(R.drawable.ic_prev)
            layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 36), ThemeUi.dp(context, 36))
        },
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )
    controls.addView(
        ImageView(context).apply {
            id = R.id.btnPlay
            setImageResource(if (/* playing */ false) R.drawable.ic_pause else R.drawable.ic_play)
            layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 44), ThemeUi.dp(context, 44))
        },
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )
    controls.addView(
        ImageView(context).apply {
            id = R.id.btnNext
            setImageResource(R.drawable.ic_next)
            layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 36), ThemeUi.dp(context, 44))
        },
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )
    controls.addView(
        ImageView(context).apply {
            id = R.id.btnShuffle
            setImageResource(R.drawable.ic_shuffle)
            layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 32), ThemeUi.dp(context, 32))
            setAlpha(if (/* shuffled */ false) 1f else 0.4f)
        },
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )
    controls.addView(
        ImageView(context).apply {
            id = R.id.btnRepeat
            setImageResource(R.drawable.ic_repeat)
            layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 32), ThemeUi.dp(context, 44))
            setAlpha(0.4f)
        },
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )
    panel.addView(controls, LinearLayout.LayoutParams(MATCH_PARENT, WRAP))
    
    // Secondary row with timer and favorite
    panel.addView(
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, ThemeUi.dp(context, 36))
            setGravity(android.view.Gravity.CENTER_VERTICAL)
            setPadding(ThemeUi.dp(context, 8), ThemeUi.dp(context, 4), ThemeUi.dp(context, 8), ThemeUi.dp(context, 4))
            addView(
                TextView(context).apply {
                    text = "Таймер"
                    textSize = 10f
                    layoutParams = LinearLayout.LayoutParams(WRAP, WRAP)
                    setPadding(ThemeUi.dp(context, 6), 0, 0, 0)
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                ImageView(context).apply {
                    id = R.id.btnHeart
                    setImageResource(R.drawable.heart_empty)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 32), ThemeUi.dp(context, 32))
                    setAlpha(0.4f)
                },
                LinearLayout.LayoutParams(ThemeUi.dp(context, 32), ThemeUi.dp(context, 32))
            )
        },
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
    )
    
    return panel
}

/**
 * Creates a split-screen player layout composition.
 * Asymmetric layout with cover on left, controls/info on right.
 */
fun LinearLayout.splitLayout(
    context: Context,
    theme: AppTheme,
    coverSize: Int
): LinearLayout {
    val row = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        )
        gravity = android.view.Gravity.CENTER_VERTICAL
        setPadding(
            ThemeUi.dp(context, 6),
            ThemeUi.dp(context, 6),
            ThemeUi.dp(context, 6),
            ThemeUi.dp(context, 6)
        )
    }
    
    // Left: cover stage
    val leftStage = FrameLayout(context).apply {
        layoutParams = LinearLayout.LayoutParams(coverSize, coverSize)
    }
    leftStage.apply {
        addView(
            FrameLayout(context).playerStage(context, theme, coverSize) { /* cover click */ },
            FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, android.view.Gravity.CENTER)
        )
    }
    row.addView(leftStage, LinearLayout.LayoutParams(coverSize, coverSize))
    
    // Right: info + controls
    val rightColumn = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
        setPadding(ThemeUi.dp(context, 8), ThemeUi.dp(context, 8), ThemeUi.dp(context, 8), ThemeUi.dp(context, 8))
    }
    
    // Title info
    rightColumn.addView(
        TextView(context).apply {
            text = "Название композиции"
            textSize = 20f
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
            setTypeface(null, android.graphics.Typeface.BOLD)
        },
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
    )
    rightColumn.addView(
        TextView(context).apply {
            text = "Исполнитель"
            textSize = 14f
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
            setTextColor(android.graphics.Color.GRAY)
        },
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
    )
    
    // Progress bar
    rightColumn.addView(
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
            setPadding(ThemeUi.dp(context, 8), ThemeUi.dp(context, 4), ThemeUi.dp(context, 8), ThemeUi.dp(context, 4))
            addView(
                com.musmusik.app.WaveSeekBar(context).apply { id = R.id.seekBar },
                LinearLayout.LayoutParams(MATCH_PARENT, seekHeightDp(context, theme.progressStyle))
            )
            addView(
                LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, ThemeUi.dp(context, 30))
                    addView(
                        TextView(context).apply {
                            text = "0:00"
                            textSize = 12f
                            setTextColor(theme.textSecondary)
                        },
                        LinearLayout.LayoutParams(0, WRAP, 1f)
                    )
                    addView(
                        TextView(context).apply {
                            id = R.id.counterText
                            textSize = 12f
                            setTextColor(theme.textSecondary)
                            gravity = android.view.Gravity.CENTER
                        },
                        LinearLayout.LayoutParams(0, WRAP, 1f)
                    )
                    addView(
                        TextView(context).apply {
                            text = "0:00"
                            textSize = 12f
                            setTextColor(theme.textSecondary)
                        },
                        LinearLayout.LayoutParams(WRAP, WRAP)
                    )
                },
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
            )
        },
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
    )
    
    // Controls row
    rightColumn.addView(
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, ThemeUi.dp(context, 72))
            setGravity(android.view.Gravity.CENTER_VERTICAL)
            setPadding(ThemeUi.dp(context, 12), 0, ThemeUi.dp(context, 12), 0)
            addView(
                ImageView(context).apply {
                    id = R.id.btnShuffle
                    setImageResource(R.drawable.ic_shuffle)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 40), ThemeUi.dp(context, 40))
                    setAlpha(if (/* shuffled */ false) 1f else 0.4f)
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                ImageView(context).apply {
                    id = R.id.btnPrev
                    setImageResource(R.drawable.ic_prev)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 46), ThemeUi.dp(context, 46))
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                ImageView(context).apply {
                    id = R.id.btnPlay
                    setImageResource(if (/* playing */ false) R.drawable.ic_pause else R.drawable.ic_play)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 72), ThemeUi.dp(context, 72))
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                ImageView(context).apply {
                    id = R.id.btnNext
                    setImageResource(R.drawable.ic_next)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 46), ThemeUi.dp(context, 46))
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                ImageView(context).apply {
                    id = R.id.btnRepeat
                    setImageResource(R.drawable.ic_repeat)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 40), ThemeUi.dp(context, 40))
                    setAlpha(0.4f)
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
        },
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
    )
    
    // Secondary row
    rightColumn.addView(
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, ThemeUi.dp(context, 38))
            setGravity(android.view.Gravity.CENTER_VERTICAL)
            setPadding(ThemeUi.dp(context, 8), ThemeUi.dp(context, 4), ThemeUi.dp(context, 8), ThemeUi.dp(context, 4))
            addView(
                TextView(context).apply {
                    text = "Таймер"
                    textSize = 12f
                    layoutParams = LinearLayout.LayoutParams(WRAP, WRAP)
                    setPadding(ThemeUi.dp(context, 12), 0, ThemeUi.dp(context, 12), 0)
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                ImageView(context).apply {
                    id = R.id.btnHeart
                    setImageResource(R.drawable.heart_empty)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 44), ThemeUi.dp(context, 44))
                    setAlpha(0.4f)
                },
                LinearLayout.LayoutParams(ThemeUi.dp(context, 44), ThemeUi.dp(context, 44))
            )
        },
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
    )
    
    row.addView(rightColumn, LinearLayout.LayoutParams(0, WRAP, 1f))
    return row
}

/**
 * Creates a magazine-style player layout.
 * Grid-based layout with magazine aesthetics.
 */
fun LinearLayout.magazineLayout(
    context: Context,
    theme: AppTheme,
    coverSize: Int
): LinearLayout {
    val panel = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        )
        setPadding(
            ThemeUi.dp(context, 16),
            ThemeUi.dp(context, 12),
            ThemeUi.dp(context, 16),
            ThemeUi.dp(context, 8)
        )
    }
    
    // Title section
    panel.addView(
        TextView(context).apply {
            text = "Название альбома"
            textSize = 24f
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(theme.textPrimary)
        },
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
    )
    panel.addView(
        TextView(context).apply {
            text = "Исполнитель"
            textSize = 16f
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
            setTextColor(theme.textSecondary)
        },
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
    )
    
    // Cover + progress area
    val coverArea = FrameLayout(context).apply {
        layoutParams = LinearLayout.LayoutParams(coverSize, coverSize)
    }
    coverArea.addView(
        com.musmusik.app.ArtworkView(context).apply {
            id = R.id.coverImage
            layoutParams = LinearLayout.LayoutParams(coverSize, coverSize)
        },
        FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, android.view.Gravity.CENTER)
    )
    
    // Add progress bar below cover
    panel.addView(coverArea, LinearLayout.LayoutParams(coverSize, coverSize))
    panel.addView(
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, seekHeightDp(context, theme.progressStyle))
            setPadding(ThemeUi.dp(context, 12), ThemeUi.dp(context, 8), ThemeUi.dp(context, 12), ThemeUi.dp(context, 4))
            addView(
                com.musmusik.app.WaveSeekBar(context).apply { id = R.id.seekBar },
                LinearLayout.LayoutParams(MATCH_PARENT, seekHeightDp(context, theme.progressStyle))
            )
            addView(
                LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, ThemeUi.dp(context, 30))
                    addView(
                        TextView(context).apply {
                            text = "0:00"
                            textSize = 12f
                            setTextColor(theme.textSecondary)
                        },
                        LinearLayout.LayoutParams(0, WRAP, 1f)
                    )
                    addView(
                        TextView(context).apply {
                            id = R.id.counterText
                            textSize = 12f
                            setTextColor(theme.textSecondary)
                            gravity = android.view.Gravity.CENTER
                        },
                        LinearLayout.LayoutParams(0, WRAP, 1f)
                    )
                    addView(
                        TextView(context).apply {
                            text = "0:00"
                            textSize = 12f
                            setTextColor(theme.textSecondary)
                        },
                        LinearLayout.LayoutParams(WRAP, WRAP)
                    )
                },
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
            )
        },
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
    )
    
    // Controls
    panel.addView(
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, ThemeUi.dp(context, 72))
            setGravity(android.view.Gravity.CENTER_VERTICAL)
            setPadding(ThemeUi.dp(context, 16), 0, ThemeUi.dp(context, 16), 0)
            addView(
                ImageView(context).apply {
                    id = R.id.btnShuffle
                    setImageResource(R.drawable.ic_shuffle)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 40), ThemeUi.dp(context, 40))
                    setAlpha(if (/* shuffled */ false) 1f else 0.4f)
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                ImageView(context).apply {
                    id = R.id.btnPrev
                    setImageResource(R.drawable.ic_prev)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 46), ThemeUi.dp(context, 46))
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                ImageView(context).apply {
                    id = R.id.btnPlay
                    setImageResource(if (/* playing */ false) R.drawable.ic_pause else R.drawable.ic_play)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 72), ThemeUi.dp(context, 72))
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                ImageView(context).apply {
                    id = R.id.btnNext
                    setImageResource(R.drawable.ic_next)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 46), ThemeUi.dp(context, 46))
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                ImageView(context).apply {
                    id = R.id.btnRepeat
                    setImageResource(R.drawable.ic_repeat)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 40), ThemeUi.dp(context, 40))
                    setAlpha(0.4f)
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
        },
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
    )
    
    // Secondary row
    panel.addView(
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, ThemeUi.dp(context, 38))
            setGravity(android.view.Gravity.CENTER_VERTICAL)
            setPadding(ThemeUi.dp(context, 16), ThemeUi.dp(context, 4), ThemeUi.dp(context, 16), ThemeUi.dp(context, 4))
            addView(
                TextView(context).apply {
                    text = "Таймер"
                    textSize = 12f
                    layoutParams = LinearLayout.LayoutParams(WRAP, WRAP)
                    setPadding(ThemeUi.dp(context, 12), 0, ThemeUi.dp(context, 12), 0)
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                ImageView(context).apply {
                    id = R.id.btnHeart
                    setImageResource(R.drawable.heart_empty)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 44), ThemeUi.dp(context, 44))
                    setAlpha(0.4f)
                },
                LinearLayout.LayoutParams(ThemeUi.dp(context, 44), ThemeUi.dp(context, 44))
            )
        },
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
    )
    
    return panel
}

/**
 * Creates a glass-style player layout.
 * Transparent glass aesthetic with subtle effects.
 */
fun LinearLayout.glassLayout(
    context: Context,
    theme: AppTheme,
    coverSize: Int
): LinearLayout {
    val panel = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        )
        setPadding(
            ThemeUi.dp(context, 14),
            ThemeUi.dp(context, 14),
            ThemeUi.dp(context, 14),
            ThemeUi.dp(context, 12)
        )
    }
    
    // Glass-covered stage
    val stage = FrameLayout(context).apply {
        layoutParams = LinearLayout.LayoutParams(coverSize, coverSize)
        setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
    }
    stage.addView(
        FrameLayout(context).playerStage(context, theme, coverSize) { /* cover click */ },
        FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, android.view.Gravity.CENTER)
    )
    // Apply glass styling
    stage.setBackground(ThemeUi.glassCard(theme, 22f, 42, strong = true))
    panel.addView(stage, LinearLayout.LayoutParams(MATCH_PARENT, coverSize))
    
    // Progress bar with glass styling
    panel.addView(
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, seekHeightDp(context, theme.progressStyle))
            setPadding(ThemeUi.dp(context, 12), ThemeUi.dp(context, 4), ThemeUi.dp(context, 12), ThemeUi.dp(context, 4))
            addView(
                com.musmusik.app.WaveSeekBar(context).apply { id = R.id.seekBar },
                LinearLayout.LayoutParams(MATCH_PARENT, seekHeightDp(context, theme.progressStyle))
            )
            addView(
                LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, ThemeUi.dp(context, 30))
                    addView(
                        TextView(context).apply {
                            text = "0:00"
                            textSize = 12f
                            setTextColor(theme.textSecondary)
                        },
                        LinearLayout.LayoutParams(0, WRAP, 1f)
                    )
                    addView(
                        TextView(context).apply {
                            id = R.id.counterText
                            textSize = 12f
                            setTextColor(theme.textSecondary)
                            gravity = android.view.Gravity.CENTER
                        },
                        LinearLayout.LayoutParams(0, WRAP, 1f)
                    )
                    addView(
                        TextView(context).apply {
                            text = "0:00"
                            textSize = 12f
                            setTextColor(theme.textSecondary)
                        },
                        LinearLayout.LayoutParams(WRAP, WRAP)
                    )
                },
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
            )
        },
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
    )
    
    // Controls with glass styling
    panel.addView(
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, ThemeUi.dp(context, 72))
            setGravity(android.view.Gravity.CENTER_VERTICAL)
            setPadding(ThemeUi.dp(context, 14), 0, ThemeUi.dp(context, 14), 0)
            addView(
                ImageView(context).apply {
                    id = R.id.btnShuffle
                    setImageResource(R.drawable.ic_shuffle)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 40), ThemeUi.dp(context, 40))
                    setAlpha(if (/* shuffled */ false) 1f else 0.4f)
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                ImageView(context).apply {
                    id = R.id.btnPrev
                    setImageResource(R.drawable.ic_prev)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 46), ThemeUi.dp(context, 46))
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                ImageView(context).apply {
                    id = R.id.btnPlay
                    setImageResource(if (/* playing */ false) R.drawable.ic_pause else R.drawable.ic_play)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 72), ThemeUi.dp(context, 72))
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                ImageView(context).apply {
                    id = R.id.btnNext
                    setImageResource(R.drawable.ic_next)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 46), ThemeUi.dp(context, 46))
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                ImageView(context).apply {
                    id = R.id.btnRepeat
                    setImageResource(R.drawable.ic_repeat)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 40), ThemeUi.dp(context, 40))
                    setAlpha(0.4f)
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
        },
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
    )
    
    // Secondary row
    panel.addView(
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, ThemeUi.dp(context, 38))
            setGravity(android.view.Gravity.CENTER_VERTICAL)
            setPadding(ThemeUi.dp(context, 14), ThemeUi.dp(context, 4), ThemeUi.dp(context, 14), ThemeUi.dp(context, 4))
            addView(
                TextView(context).apply {
                    text = "Таймер"
                    textSize = 12f
                    layoutParams = LinearLayout.LayoutParams(WRAP, WRAP)
                    setPadding(ThemeUi.dp(context, 12), 0, ThemeUi.dp(context, 12), 0)
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                ImageView(context).apply {
                    id = R.id.btnHeart
                    setImageResource(R.drawable.heart_empty)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 44), ThemeUi.dp(context, 44))
                    setAlpha(0.4f)
                },
                LinearLayout.LayoutParams(ThemeUi.dp(context, 44), ThemeUi.dp(context, 44))
            )
        },
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
    )
    
    return panel
}

/**
 * Creates a poster player layout.
 * Cinematic poster-style player.
 */
fun LinearLayout.posterLayout(
    context: Context,
    theme: AppTheme,
    coverSize: Int
): LinearLayout {
    val frame = FrameLayout(context).apply {
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, coverSize + 60)
        setPadding(ThemeUi.dp(context, 8), ThemeUi.dp(context, 8), ThemeUi.dp(context, 8), ThemeUi.dp(context, 8))
    }
    
    // Top bar with title
    val topBar = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, ThemeUi.dp(context, 50))
        setGravity(android.view.Gravity.CENTER_VERTICAL)
        setPadding(ThemeUi.dp(context, 12), 0, ThemeUi.dp(context, 12), 0)
        addView(
            ImageView(context).apply {
                id = R.id.btnBack
                setImageResource(R.drawable.ic_arrow_back)
                layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 40), ThemeUi.dp(context, 40))
            },
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        addView(
            TextView(context).apply {
                text = "Название композиции"
                textSize = 18f
                layoutParams = LinearLayout.LayoutParams(WRAP, WRAP)
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(theme.textPrimary)
            },
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        addView(
            ImageView(context).apply {
                id = android.view.View.generateViewId()
                setImageResource(R.drawable.ic_more_vert)
                layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 40), ThemeUi.dp(context, 40))
            },
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
    }
    frame.addView(topBar, FrameLayout.LayoutParams(MATCH_PARENT, WRAP, android.view.Gravity.TOP))
    
    // Cover area
    val coverArea = FrameLayout(context).apply {
        layoutParams = FrameLayout.LayoutParams(coverSize, coverSize, android.view.Gravity.CENTER)
    }
    coverArea.addView(
        com.musmusik.app.ArtworkView(context).apply {
            id = R.id.coverImage
            layoutParams = LinearLayout.LayoutParams(coverSize, coverSize)
        },
        FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, android.view.Gravity.CENTER)
    )
    frame.addView(coverArea)
    
    // Progress bar
    frame.addView(
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, seekHeightDp(context, theme.progressStyle))
            setPadding(ThemeUi.dp(context, 16), ThemeUi.dp(context, 8), ThemeUi.dp(context, 16), ThemeUi.dp(context, 4))
            addView(
                com.musmusik.app.WaveSeekBar(context).apply { id = R.id.seekBar },
                LinearLayout.LayoutParams(MATCH_PARENT, seekHeightDp(context, theme.progressStyle))
            )
            addView(
                LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, ThemeUi.dp(context, 30))
                    addView(
                        TextView(context).apply {
                            text = "0:00"
                            textSize = 12f
                            setTextColor(theme.textSecondary)
                        },
                        LinearLayout.LayoutParams(0, WRAP, 1f)
                    )
                    addView(
                        TextView(context).apply {
                            id = R.id.counterText
                            textSize = 12f
                            setTextColor(theme.textSecondary)
                            gravity = android.view.Gravity.CENTER
                        },
                        LinearLayout.LayoutParams(0, WRAP, 1f)
                    )
                    addView(
                        TextView(context).apply {
                            text = "0:00"
                            textSize = 12f
                            setTextColor(theme.textSecondary)
                        },
                        LinearLayout.LayoutParams(WRAP, WRAP)
                    )
                },
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
            )
        },
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
    )
    
    // Controls
    frame.addView(
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, ThemeUi.dp(context, 72))
            setGravity(android.view.Gravity.CENTER_VERTICAL)
            setPadding(ThemeUi.dp(context, 24), 0, ThemeUi.dp(context, 24), 0)
            addView(
                ImageView(context).apply {
                    id = R.id.btnShuffle
                    setImageResource(R.drawable.ic_shuffle)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 40), ThemeUi.dp(context, 40))
                    setAlpha(if (/* shuffled */ false) 1f else 0.4f)
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                ImageView(context).apply {
                    id = R.id.btnPrev
                    setImageResource(R.drawable.ic_prev)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 46), ThemeUi.dp(context, 46))
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                ImageView(context).apply {
                    id = R.id.btnPlay
                    setImageResource(if (/* playing */ false) R.drawable.ic_pause else R.drawable.ic_play)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 72), ThemeUi.dp(context, 72))
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                ImageView(context).apply {
                    id = R.id.btnNext
                    setImageResource(R.drawable.ic_next)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 46), ThemeUi.dp(context, 46))
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                ImageView(context).apply {
                    id = R.id.btnRepeat
                    setImageResource(R.drawable.ic_repeat)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 40), ThemeUi.dp(context, 40))
                    setAlpha(0.4f)
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
        },
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
    )
    
    // Secondary info row
    frame.addView(
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, ThemeUi.dp(context, 38))
            setGravity(android.view.Gravity.CENTER_VERTICAL)
            setPadding(ThemeUi.dp(context, 24), ThemeUi.dp(context, 4), ThemeUi.dp(context, 24), ThemeUi.dp(context, 4))
            addView(
                TextView(context).apply {
                    text = "Таймер"
                    textSize = 12f
                    layoutParams = LinearLayout.LayoutParams(WRAP, WRAP)
                    setPadding(ThemeUi.dp(context, 12), 0, ThemeUi.dp(context, 12), 0)
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                ImageView(context).apply {
                    id = R.id.btnHeart
                    setImageResource(R.drawable.heart_empty)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 44), ThemeUi.dp(context, 44))
                    setAlpha(0.4f)
                },
                LinearLayout.LayoutParams(ThemeUi.dp(context, 44), ThemeUi.dp(context, 44))
            )
        },
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
    )
    
    return LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
        addView(frame, LinearLayout.LayoutParams(MATCH_PARENT, WRAP))
    }
}

/**
 * Creates a cassette player layout.
 * Vinyl/cassette-style player with deck aesthetics.
 */
fun LinearLayout.cassetteLayout(
    context: Context,
    theme: AppTheme,
    coverSize: Int
): LinearLayout {
    val deck = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        )
        setPadding(
            ThemeUi.dp(context, 14),
            ThemeUi.dp(context, 12),
            ThemeUi.dp(context, 14),
            ThemeUi.dp(context, 8)
        )
    }
    
    // Deck stage
    val stage = FrameLayout(context).apply {
        layoutParams = LinearLayout.LayoutParams(coverSize, coverSize + 40)
    }
    stage.apply {
        // Add cassette body decoration
        val body = View(context).apply {
            layoutParams = LinearLayout.LayoutParams((coverSize * 0.8f).toInt(), (coverSize * 0.2f).toInt())
            setBackground(ThemeUi.glassCard(theme, 16f, 40, strong = false))
            setPadding(0, 0, 0, ThemeUi.dp(context, 4))
        }
        addView(
            FrameLayout(context).playerStage(context, theme, coverSize.toInt()) { /* cover click */ },
            FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, android.view.Gravity.CENTER)
        )
        // Add cassette housing
        addView(body, LinearLayout.LayoutParams((coverSize * 0.8f).toInt(), (coverSize * 0.2f).toInt()).apply {
            gravity = android.view.Gravity.CENTER
            topMargin = -(coverSize * 0.1f).toInt()
        })
    }
    deck.addView(stage, LinearLayout.LayoutParams(MATCH_PARENT, coverSize + 40))
    
    // Progress block
    deck.addView(
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
            setPadding(ThemeUi.dp(context, 12), ThemeUi.dp(context, 8), ThemeUi.dp(context, 12), ThemeUi.dp(context, 4))
            addView(
                com.musmusik.app.WaveSeekBar(context).apply { id = R.id.seekBar },
                LinearLayout.LayoutParams(MATCH_PARENT, seekHeightDp(context, theme.progressStyle))
            )
            addView(
                LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, ThemeUi.dp(context, 30))
                    addView(
                        TextView(context).apply {
                            text = "0:00"
                            textSize = 12f
                            setTextColor(theme.textSecondary)
                        },
                        LinearLayout.LayoutParams(0, WRAP, 1f)
                    )
                    addView(
                        TextView(context).apply {
                            id = R.id.counterText
                            textSize = 12f
                            setTextColor(theme.textSecondary)
                            gravity = android.view.Gravity.CENTER
                        },
                        LinearLayout.LayoutParams(0, WRAP, 1f)
                    )
                    addView(
                        TextView(context).apply {
                            text = "0:00"
                            textSize = 12f
                            setTextColor(theme.textSecondary)
                        },
                        LinearLayout.LayoutParams(WRAP, WRAP)
                    )
                },
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
            )
        },
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
    )
    
    // Controls
    deck.addView(
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, ThemeUi.dp(context, 72))
            setGravity(android.view.Gravity.CENTER_VERTICAL)
            setPadding(ThemeUi.dp(context, 14), 0, ThemeUi.dp(context, 14), 0)
            addView(
                ImageView(context).apply {
                    id = R.id.btnShuffle
                    setImageResource(R.drawable.ic_shuffle)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 40), ThemeUi.dp(context, 40))
                    setAlpha(if (/* shuffled */ false) 1f else 0.4f)
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                ImageView(context).apply {
                    id = R.id.btnPrev
                    setImageResource(R.drawable.ic_prev)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 46), ThemeUi.dp(context, 46))
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                ImageView(context).apply {
                    id = R.id.btnPlay
                    setImageResource(if (/* playing */ false) R.drawable.ic_pause else R.drawable.ic_play)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 72), ThemeUi.dp(context, 72))
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                ImageView(context).apply {
                    id = R.id.btnNext
                    setImageResource(R.drawable.ic_next)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 46), ThemeUi.dp(context, 46))
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                ImageView(context).apply {
                    id = R.id.btnRepeat
                    setImageResource(R.drawable.ic_repeat)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 40), ThemeUi.dp(context, 40))
                    setAlpha(0.4f)
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
        },
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
    )
    
    // Secondary row
    deck.addView(
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, ThemeUi.dp(context, 38))
            setGravity(android.view.Gravity.CENTER_VERTICAL)
            setPadding(ThemeUi.dp(context, 14), ThemeUi.dp(context, 4), ThemeUi.dp(context, 14), ThemeUi.dp(context, 4))
            addView(
                TextView(context).apply {
                    text = "Таймер"
                    textSize = 12f
                    layoutParams = LinearLayout.LayoutParams(WRAP, WRAP)
                    setPadding(ThemeUi.dp(context, 12), 0, ThemeUi.dp(context, 12), 0)
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                ImageView(context).apply {
                    id = R.id.btnHeart
                    setImageResource(R.drawable.heart_empty)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 44), ThemeUi.dp(context, 44))
                    setAlpha(0.4f)
                },
                LinearLayout.LayoutParams(ThemeUi.dp(context, 44), ThemeUi.dp(context, 44))
            )
        },
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
    )
    
    return deck
}

/**
 * Creates a minimal player layout.
 * Ultra-minimal player with only essential elements.
 */
fun LinearLayout.minimalLayout(
    context: Context,
    theme: AppTheme,
    coverSize: Int
): LinearLayout {
    val panel = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        )
        setPadding(
            ThemeUi.dp(context, 8),
            ThemeUi.dp(context, 8),
            ThemeUi.dp(context, 8),
            ThemeUi.dp(context, 4)
        )
    }
    
    // Cover only (large)
    panel.addView(
        FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(coverSize, coverSize)
            addView(
                com.musmusik.app.ArtworkView(context).apply {
                    id = R.id.coverImage
                    layoutParams = LinearLayout.LayoutParams(coverSize, coverSize)
                },
                FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, android.view.Gravity.CENTER)
            )
        },
        LinearLayout.LayoutParams(MATCH_PARENT, coverSize)
    )
    
    // Minimal progress
    panel.addView(
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, seekHeightDp(context, theme.progressStyle))
            setPadding(ThemeUi.dp(context, 8), ThemeUi.dp(context, 4), ThemeUi.dp(context, 8), ThemeUi.dp(context, 2))
            addView(
                com.musmusik.app.WaveSeekBar(context).apply { id = R.id.seekBar },
                LinearLayout.LayoutParams(MATCH_PARENT, seekHeightDp(context, theme.progressStyle))
            )
            addView(
                LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, ThemeUi.dp(context, 24))
                    addView(
                        TextView(context).apply {
                            text = "0:00"
                            textSize = 10f
                            setTextColor(theme.textSecondary)
                        },
                        LinearLayout.LayoutParams(0, WRAP, 1f)
                    )
                    addView(
                        TextView(context).apply {
                            text = "0:00"
                            textSize = 10f
                            setTextColor(theme.textSecondary)
                        },
                        LinearLayout.LayoutParams(WRAP, WRAP)
                    )
                },
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
            )
        },
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
    )
    
    // Only play button + timer
    panel.addView(
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, ThemeUi.dp(context, 44))
            setGravity(android.view.Gravity.CENTER_VERTICAL)
            setPadding(ThemeUi.dp(context, 8), 0, ThemeUi.dp(context, 8), 0)
            addView(
                ImageView(context).apply {
                    id = R.id.btnPlay
                    setImageResource(if (/* playing */ false) R.drawable.ic_pause else R.drawable.ic_play)
                    layoutParams = LinearLayout.LayoutParams(ThemeUi.dp(context, 44), ThemeUi.dp(context, 44))
                    setOnClickListener { /* toggle play */ }
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
            addView(
                TextView(context).apply {
                    text = "Таймер"
                    textSize = 11f
                    layoutParams = LinearLayout.LayoutParams(WRAP, WRAP)
                    setPadding(ThemeUi.dp(context, 8), 0, 0, 0)
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
        },
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP)
    )
    
    return panel
}