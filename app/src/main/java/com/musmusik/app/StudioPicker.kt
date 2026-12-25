package com.musmusik.app

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog

/** One chooser for overrides and saved designs. Only Apply writes a setting. */
internal object StudioPicker {
    fun key(options: List<Pair<String, String>>) = when (options) {
        ThemeChoices.playerLayouts -> "playerLayout"
        ThemeChoices.progressStyles -> "progressStyle"
        ThemeChoices.coverStyles -> "coverStyle"
        ThemeChoices.coverSizes -> "coverSize"
        ThemeChoices.visualizers -> "visualizer"
        ThemeChoices.backgrounds -> "backgroundStyle"
        ThemeChoices.animations -> "animationStyle"
        ThemeChoices.cards -> "cardStyle"
        ThemeChoices.miniStyles -> "miniStyle"
        ThemeChoices.typography -> "typography"
        ThemeChoices.libraryLayouts -> "libraryLayout"
        ThemeChoices.decorations -> "decoration"
        ThemeChoices.textures -> "texture"
        ThemeChoices.finishes -> "controlFinish"
        ThemeChoices.buttonShapes -> "buttonShape"
        ThemeChoices.aligns -> "controlsAlign"
        ThemeChoices.positions -> "controlsPosition"
        else -> "density"
    }

    fun show(activity: Activity, title: String, key: String, labels: List<String>, initial: Int,
             sample: (Int) -> AppTheme, accept: (Int) -> Unit) {
        if (labels.isEmpty()) return
        val theme = sample(initial.coerceIn(labels.indices))
        val demo = key in listOf("progressStyle", "visualizer", "miniStyle", "animationStyle")
        fun dp(value: Int) = ThemeUi.dp(activity, value)
        val full = key in listOf("playerLayout", "animationStyle", "controlsPosition", "density")
        val tall = full || key == "backgroundStyle"
        var choice = initial.coerceIn(labels.indices)
        val grid = GridView(activity).apply {
            numColumns = when {
                resources.configuration.fontScale > 1.35f && resources.configuration.screenWidthDp < 420 -> 1
                resources.configuration.screenWidthDp >= 580 -> 3
                else -> 2
            }
            horizontalSpacing = dp(8)
            verticalSpacing = dp(10)
            selector = android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)
            setPadding(dp(13), dp(12), dp(13), dp(16))
            clipToPadding = false
            setBackgroundColor(theme.background)
        }
        val adapter = object : BaseAdapter() {
            override fun getCount() = labels.size
            override fun getItem(position: Int) = labels[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, recycled: View?, parent: ViewGroup): View {
                val row = recycled as? LinearLayout ?: LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(4), dp(4), dp(4), dp(3))
                    val swatch = ThemePreviewView(activity)
                    swatch.component = if (full) "" else key
                    addView(swatch, LinearLayout.LayoutParams(-1, dp(if (tall) 202 else if (key == "progressStyle") 88 else 100)))
                    addView(TextView(activity).apply {
                        textSize = 12f
                        gravity = Gravity.CENTER
                        maxLines = 2
                        ellipsize = android.text.TextUtils.TruncateAt.END
                        setPadding(dp(3), 0, dp(3), 0)
                        minHeight = dp(38)
                    }, LinearLayout.LayoutParams(-1, -2))
                }
                val selected = position == choice
                val preview = row.getChildAt(0) as ThemePreviewView
                preview.setTheme(sample(position))
                preview.demo(selected && demo)
                row.animate().cancel()
                row.alpha = 1f
                row.translationX = 0f
                row.translationY = 0f
                row.scaleX = 1f
                row.scaleY = 1f
                val caption = row.getChildAt(1) as TextView
                caption.text = if (selected) "✓  " + labels[position] else labels[position]
                caption.setTextColor(ThemeUi.readable(if (selected) theme.accent else theme.textPrimary, theme.surface))
                row.isSelected = selected
                row.background = ThemeUi.rounded(theme.surface, 15f, if (selected) theme.accent else null, 2f)
                return row
            }
        }
        grid.adapter = adapter
        grid.setOnItemClickListener { _, _, i, _ ->
            choice = i
            adapter.notifyDataSetChanged()
            if (key == "animationStyle") grid.post {
                grid.getChildAt(i - grid.firstVisiblePosition)?.let { Motion.animateIn(it, sample(i)) }
            }
        }
        val screen = activity.resources.configuration
        // AppCompat stacks the actions when the font is enlarged. Allow the
        // grid to shrink before a third button can end up below the window.
        val compact = screen.screenHeightDp < 480
        val largeText = screen.fontScale > 1.15f
        val reserved = when {
            compact -> if (largeText) 212 else 158
            largeText -> (290 + (screen.fontScale - 1f) * 114).toInt()
            else -> 228
        }
        val height = dp(minOf((screen.screenHeightDp * .6f).toInt(),
            screen.screenHeightDp - reserved).coerceIn(74, 680))
        val wrapper = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            if (demo && !compact) addView(TextView(activity).apply {
                setTextColor(ThemeUi.readable(theme.textSecondary, theme.surface))
                textSize = 12f
                text = if (key == "animationStyle") "Коснись варианта для повтора" else "Демонстрация на тестовом сигнале"
                setPadding(dp(18), dp(6), dp(12), dp(9))
            })
            addView(grid, LinearLayout.LayoutParams(-1, height, 1f))
        }
        val builder = AlertDialog.Builder(activity)
            .setTitle(title)
            .setView(wrapper)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Применить") { _, _ -> accept(choice) }
        val player = key !in listOf("libraryLayout", "miniStyle", "cardStyle")
        if (player) builder.setNeutralButton("Примерить", null)
        val dialog = builder.showThemed(theme)
        dialog.window?.setLayout(dp((screen.screenWidthDp - 20).coerceIn(230, 680)), -2)
        for (id in listOf(AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEUTRAL)) {
            dialog.getButton(id)?.apply {
                isAllCaps = false
                textSize = 14f
                minWidth = 0
                minimumWidth = 0
                minimumHeight = dp(48)
                setPadding(dp(6), 0, dp(6), 0)
            }
        }
        // A preview never writes the override or discards the selection underneath.
        if (player) dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            val draft = ThemeManager.exportTheme(sample(choice))
            activity.startActivity(android.content.Intent(activity, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_DRAFT, draft))
        }
        grid.setSelection(choice)
    }
}
