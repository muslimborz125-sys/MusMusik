package com.musmusik.app

import android.content.res.ColorStateList
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.TextView

private fun counted(n: Int, one: String, few: String, many: String): String {
    val noun = when {
        n % 100 in 11..14 -> many
        n % 10 == 1 -> one
        n % 10 in 2..4 -> few
        else -> many
    }
    return "$n $noun"
}

internal fun trackCount(n: Int) = counted(n, "трек", "трека", "треков")
internal fun albumCount(n: Int) = counted(n, "альбом", "альбома", "альбомов")

/** Bounded shelves, populated only for the visible home page. Reuse the library thumbnail cache. */
internal class LibraryHome(
    private val rows: LinearLayout,
    private val theme: AppTheme,
    private val covers: AlbumThumbnails
) {
    class Entry(
        val title: String, val detail: String, val seed: String, val albumId: Long,
        val uri: String?, val open: () -> Unit, val menu: (() -> Unit)? = null
    )

    private val context = rows.context
    private fun dp(value: Int) = ThemeUi.dp(context, value)
    private fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private fun label(value: String, size: Float, bold: Boolean, color: Int) = TextView(context).apply {
        text = value
        typeface = ThemeUi.typeface(theme, bold, context)
        textSize = size
        setTextColor(ThemeUi.readable(color, theme.background))
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }

    private fun heading(title: String, action: (() -> Unit)?) {
        val heading = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), if (rows.childCount == 0) 0 else dp(14), dp(18), 0)
            minimumHeight = dp(50)
            addView(label(title, 20f, true, theme.textPrimary).apply { maxLines = 2 }, LayoutParams(0, WRAP_CONTENT, 1f))
            if (action != null) {
                val more = label("Все", 14f, true, theme.accent).apply {
                    gravity = Gravity.CENTER
                    minWidth = dp(48)
                    minHeight = dp(48)
                    contentDescription = "Открыть раздел «$title»"
                    setOnClickListener { action() }
                }
                addView(more)
            }
        }
        rows.addView(heading)
    }

    private fun art(entry: Entry, large: Boolean) = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        ThemeUi.applyCoverShape(this, theme, if (large) 15f else 9f)
        covers.bind(this, theme, entry.seed, entry.albumId, entry.uri)
    }

    private fun View.bindActions(item: Entry) {
        setOnClickListener { item.open() }
        item.menu?.let { show -> setOnLongClickListener { show(); true } }
        foreground = android.graphics.drawable.RippleDrawable(
            ColorStateList.valueOf(ThemeUi.withAlpha(theme.accent, 44)), null,
            ThemeUi.rounded(android.graphics.Color.WHITE, 14f))
    }

    fun shelf(title: String, items: List<Entry>, large: Boolean, all: (() -> Unit)? = null) {
        if (items.isEmpty()) return
        heading(title, all)
        if (items.size == 1) {
            val item = items.first()
            val side = dp(if (large) (context.resources.configuration.screenWidthDp / 3).coerceIn(96, 144) else 80)
            val hero = LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                background = if (large) ThemeUi.rounded(ThemeUi.blend(theme.surface, theme.accent, .07f), 16f) else null
                clipToOutline = large
                addView(art(item, true), LayoutParams(side, side))
                addView(column().apply {
                    addView(label(item.title, 18f, true, theme.textPrimary).apply { maxLines = 2 })
                    addView(label(item.detail, 14f, false, theme.textSecondary))
                    if (large) addView(ImageView(context).apply {
                        setImageResource(R.drawable.ic_play)
                        imageTintList = ColorStateList.valueOf(theme.buttonIcon)
                        background = ThemeUi.rounded(theme.buttonBg, 22f)
                        setPadding(dp(7), dp(7), dp(7), dp(7))
                    }, LayoutParams(dp(36), dp(36)).apply { topMargin = dp(8) })
                }, LayoutParams(0, WRAP_CONTENT, 1f).apply {
                    marginStart = dp(16)
                    marginEnd = dp(8)
                    topMargin = dp(8)
                    bottomMargin = dp(8)
                })
                bindActions(item)
            }
            rows.addView(hero, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                marginStart = dp(18)
                marginEnd = dp(18)
            })
            return
        }
        val strip = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            setPadding(dp(18), 0, dp(6), 0)
        }
        val shelf = LinearLayout(context)
        val fraction = if (!large) .31f else if (items.size == 2) .40f else .36f
        val width = dp((context.resources.configuration.screenWidthDp * fraction).toInt().coerceIn(114, 216))
        for (item in items) {
            val tile = column().apply {
                addView(art(item, true), LayoutParams(width, width))
                addView(label(item.title, 15f, true, theme.textPrimary).apply { maxLines = 2 },
                    LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) })
                addView(label(item.detail, 13f, false, theme.textSecondary))
                bindActions(item)
            }
            shelf.addView(tile, LayoutParams(width, WRAP_CONTENT).apply { marginEnd = dp(12) })
        }
        strip.addView(shelf)
        rows.addView(strip)
    }

    fun list(title: String, items: List<Entry>, all: () -> Unit) {
        if (items.isEmpty()) return
        heading(title, all)
        for (item in items) {
            val row = LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(18), dp(6), dp(8), dp(6))
                addView(art(item, false), LayoutParams(dp(50), dp(50)))
                addView(column().apply {
                    addView(label(item.title, 16f, false, theme.textPrimary))
                    addView(label(item.detail, 13f, false, theme.textSecondary))
                }, LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = dp(12) })
                item.menu?.let { show ->
                    addView(ImageButton(context).apply {
                        setImageResource(R.drawable.ic_more_vert)
                        contentDescription = "Действия с треком «" + item.title + "»"
                        ThemeUi.styleIconButton(this, theme, false, theme.textSecondary)
                        setOnClickListener { show() }
                    }, LayoutParams(dp(48), dp(48)))
                }
                bindActions(item)
            }
            rows.addView(row)
        }
    }
}
