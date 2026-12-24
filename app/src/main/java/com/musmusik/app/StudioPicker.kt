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
        ThemeChoices.buttonShapes -> "buttonShape"
        ThemeChoices.aligns -> "controlsAlign"
        ThemeChoices.positions -> "controlsPosition"
        else -> "density"
    }

    fun show(activity: Activity, title: String, key: String, labels: List<String>, initial: Int,
             sample: (Int) -> AppTheme, accept: (Int) -> Unit) {
        val theme = ThemeManager.current(activity)
        fun dp(value: Int) = ThemeUi.dp(activity, value)
        val full = key in listOf("playerLayout", "animationStyle", "controlsPosition", "density")
        val tall = full || key == "backgroundStyle"
        var choice = initial.coerceIn(labels.indices)
        val grid = GridView(activity).apply {
            numColumns = if (resources.configuration.screenWidthDp >= 530) 3 else 2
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
                    addView(swatch, LinearLayout.LayoutParams(-1, dp(if (tall) 192 else 95)))
                    addView(TextView(activity).apply {
                        textSize = 12f
                        gravity = Gravity.CENTER
                        maxLines = 2
                        ellipsize = android.text.TextUtils.TruncateAt.END
                        setPadding(dp(3), 0, dp(3), 0)
                    }, LinearLayout.LayoutParams(-1, dp(43)))
                }
                (row.getChildAt(0) as ThemePreviewView).setTheme(sample(position))
                val selected = position == choice
                val caption = row.getChildAt(1) as TextView
                caption.text = if (selected) "✓  " + labels[position] else labels[position]
                caption.setTextColor(if (selected) theme.accent else theme.textPrimary)
                row.isSelected = selected
                row.background = ThemeUi.rounded(theme.surface, 15f, if (selected) theme.accent else null, 2f)
                return row
            }
        }
        grid.adapter = adapter
        grid.setOnItemClickListener { _, row, i, _ ->
            choice = i
            adapter.notifyDataSetChanged()
            if (key == "animationStyle") Motion.animateIn(row, sample(i))
        }
        val height = dp((activity.resources.configuration.screenHeightDp * .63f).toInt().coerceIn(156, 610))
        val wrapper = LinearLayout(activity).apply { addView(grid, LinearLayout.LayoutParams(-1, height)) }
        AlertDialog.Builder(activity)
            .setTitle(title)
            .setView(wrapper)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Применить") { _, _ -> accept(choice) }
            .show()
        grid.setSelection(choice)
    }
}
