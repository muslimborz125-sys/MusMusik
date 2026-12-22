package com.musmusik.app

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

/**
 * Visual theme gallery: 50 ready-made presets + custom themes.
 *
 * One tap applies a theme instantly. Categories are simple chips and every
 * card carries its own color preview, so there are no raw lists or hex fields
 * in the main flow. Custom themes open a focused visual editor.
 */
class ThemeSettingsActivity : AppCompatActivity() {

    private lateinit var scroll: ScrollView
    private lateinit var root: LinearLayout
    private lateinit var headerTitle: TextView
    private lateinit var headerSubtitle: TextView
    private lateinit var backButton: ImageButton
    private lateinit var previewCard: LinearLayout
    private lateinit var previewLabel: TextView
    private lateinit var previewActive: TextView
    private lateinit var previewCover: View
    private lateinit var previewTitle: TextView
    private lateinit var previewSubtitle: TextView
    private lateinit var previewPlay: TextView
    private lateinit var previewProgressFill: View
    private lateinit var previewProgressRest: View
    private lateinit var createButton: Button
    private lateinit var categoryRow: LinearLayout
    private lateinit var themesContainer: LinearLayout
    private lateinit var hintText: TextView

    private var selectedCategory: String = ALL_CATEGORY
    private var hasBuilt = false

    companion object {
        private const val ALL_CATEGORY = "Все"
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(30))
        }
        scroll.addView(root)
        setContentView(scroll)

        buildLayout()
        hasBuilt = true
        renderAll()
    }

    override fun onResume() {
        super.onResume()
        if (hasBuilt) renderAll()
    }

    private fun buildLayout() {
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        backButton = ImageButton(this).apply {
            setImageResource(R.drawable.ic_arrow_back)
            contentDescription = "Назад"
            setPadding(dp(11), dp(11), dp(11), dp(11))
            setOnClickListener { finish() }
        }
        topRow.addView(backButton, LinearLayout.LayoutParams(dp(46), dp(46)))
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        headerTitle = TextView(this).apply {
            text = "Оформление"
            textSize = 25f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            letterSpacing = 0.01f
        }
        headerSubtitle = TextView(this).apply {
            text = "Темы, цвета и стиль плеера"
            textSize = 12.5f
        }
        titleCol.addView(headerTitle)
        titleCol.addView(headerSubtitle)
        topRow.addView(titleCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(topRow)

        previewCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(15))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
        }
        val previewHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        previewLabel = TextView(this).apply {
            text = "ЖИВОЙ ПРОСМОТР"
            textSize = 10.5f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            letterSpacing = 0.14f
        }
        previewActive = TextView(this).apply {
            textSize = 10.5f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            gravity = Gravity.END
        }
        previewHead.addView(previewLabel, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        previewHead.addView(previewActive, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        previewCard.addView(previewHead)

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }
        previewCover = View(this)
        body.addView(previewCover, LinearLayout.LayoutParams(dp(64), dp(64)))
        val infoCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginStart = dp(13) }
        }
        previewTitle = TextView(this).apply {
            text = "Ночной плейлист"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        previewSubtitle = TextView(this).apply {
            text = "MusMusik · твой звук"
            textSize = 12f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        infoCol.addView(previewTitle)
        infoCol.addView(previewSubtitle)
        body.addView(infoCol)
        previewPlay = TextView(this).apply {
            text = "▶"
            textSize = 15f
            gravity = Gravity.CENTER
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        body.addView(previewPlay, LinearLayout.LayoutParams(dp(44), dp(44)))
        previewCard.addView(body)

        val progress = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(5)
            ).apply { topMargin = dp(14) }
        }
        previewProgressFill = View(this)
        previewProgressRest = View(this)
        progress.addView(previewProgressFill, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 3f))
        progress.addView(previewProgressRest, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 2f))
        previewCard.addView(progress)
        root.addView(previewCard)

        createButton = Button(this).apply {
            text = "＋  СОЗДАТЬ СВОЮ ТЕМУ"
            isAllCaps = false
            textSize = 13f
            setOnClickListener { openEditor(null) }
        }
        root.addView(createButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(50)
        ).apply { topMargin = dp(12) })

        val categoriesScroll = android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
        }
        categoryRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        categoriesScroll.addView(categoryRow)
        root.addView(categoriesScroll)

        hintText = TextView(this).apply {
            text = "Нажми на тему, чтобы сразу применить её"
            textSize = 11.5f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        root.addView(hintText)

        themesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        root.addView(themesContainer)
    }

    private fun renderAll() {
        val theme = ThemeManager.current(this)
        applyChrome(theme)
        updatePreview(theme)
        renderCategories(theme)
        renderThemes(theme)
    }

    private fun applyChrome(theme: AppTheme) {
        ThemeUi.applyWindow(this, theme)
        root.background = ThemeUi.screenBackground(theme)
        scroll.background = ThemeUi.screenBackground(theme)
        headerTitle.setTextColor(theme.textPrimary)
        headerSubtitle.setTextColor(theme.textSecondary)
        ThemeUi.styleIconButton(backButton, theme, false)
        ThemeUi.styleTextButton(createButton, theme, true)
        hintText.setTextColor(theme.textSecondary)
    }

    private fun updatePreview(theme: AppTheme) {
        val bg = ThemeUi.playerBackground(theme).apply {
            cornerRadius = dp(26).toFloat()
            setStroke(dp(1).coerceAtLeast(1), ThemeUi.withAlpha(theme.accent, 120))
        }
        previewCard.background = bg
        previewCard.clipToOutline = true
        previewCard.elevation = if (theme.glow) dp(6).toFloat() else 0f
        previewLabel.setTextColor(theme.accent)
        previewActive.text = "Активна: ${theme.name}"
        previewActive.setTextColor(theme.playing)
        previewCover.background = ThemeUi.primaryGradient(theme, 18f)
        previewTitle.setTextColor(theme.textPrimary)
        previewSubtitle.setTextColor(theme.textSecondary)
        previewPlay.background = ThemeUi.iconButtonBackground(theme, this, accentFill = true)
        previewPlay.setTextColor(ThemeCustomization.contrastText(theme.accent))
        previewPlay.elevation = if (theme.glow) dp(4).toFloat() else 0f
        previewProgressFill.background = ThemeUi.primaryGradient(theme, 100f)
        previewProgressRest.background = ThemeUi.rounded(
            ThemeUi.withAlpha(theme.textSecondary, 65), 100f
        )
    }

    private fun categories(): List<String> =
        listOf(ALL_CATEGORY) + ThemeCatalog.categories + ThemeCatalog.CUSTOM_CATEGORY

    private fun renderCategories(theme: AppTheme) {
        categoryRow.removeAllViews()
        for (cat in categories()) {
            val chip = TextView(this).apply {
                text = cat
                textSize = 12.5f
                gravity = Gravity.CENTER
                setPadding(dp(15), 0, dp(15), 0)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, dp(38)
                ).apply { marginEnd = dp(8) }
                ThemeUi.styleChip(this, theme, cat == selectedCategory)
                setOnClickListener {
                    if (selectedCategory != cat) {
                        selectedCategory = cat
                        val active = ThemeManager.current(this@ThemeSettingsActivity)
                        renderCategories(active)
                        renderThemes(active)
                    }
                }
            }
            categoryRow.addView(chip)
        }
    }

    private fun themesForCategory(category: String): List<AppTheme> =
        if (category == ALL_CATEGORY) ThemeManager.allThemes(this)
        else if (category == ThemeCatalog.CUSTOM_CATEGORY) ThemeManager.customThemes(this)
        else ThemeCatalog.inCategory(category)

    private fun renderThemes(activeTheme: AppTheme) {
        themesContainer.removeAllViews()
        val list = themesForCategory(selectedCategory)
        if (list.isEmpty()) {
            val empty = TextView(this).apply {
                text = "Своих тем пока нет.\nНажми «Создать свою тему», чтобы собрать свою палитру."
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(activeTheme.textSecondary)
                setPadding(dp(16), dp(34), dp(16), dp(34))
                background = ThemeUi.glassCard(activeTheme, 22f, 35)
            }
            themesContainer.addView(empty, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))
            return
        }
        var i = 0
        while (i < list.size) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { if (i > 0) topMargin = dp(10) }
            }
            val leftTheme = list[i]
            row.addView(
                buildThemeCard(leftTheme, leftTheme.id == activeTheme.id, activeTheme),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            val rightTheme = list.getOrNull(i + 1)
            if (rightTheme != null) {
                row.addView(
                    buildThemeCard(rightTheme, rightTheme.id == activeTheme.id, activeTheme),
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        .apply { marginStart = dp(10) }
                )
            } else {
                row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f).apply { marginStart = dp(10) })
            }
            themesContainer.addView(row)
            i += 2
        }
    }

    private fun buildThemeCard(theme: AppTheme, active: Boolean, displayTheme: AppTheme): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(9))
            background = if (active) ThemeUi.playingRowBackground(displayTheme, this@ThemeSettingsActivity)
            else ThemeUi.glassCard(displayTheme, 22f, 36)
            clipToOutline = true
            elevation = if (theme.glow || active) dp(3).toFloat() else 0f
        }
        val swatch = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(9), 0, dp(9), 0)
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    ThemeUi.blend(theme.background, theme.accent, 0.40f),
                    theme.backgroundEnd,
                    ThemeUi.blend(theme.surface, theme.backgroundEnd, 0.35f)
                )
            ).apply { cornerRadius = dp(14).toFloat() }
            clipToOutline = true
        }
        val miniCover = View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(theme.accent, theme.accentSecondary)
            ).apply { cornerRadius = dp(11).toFloat() }
        }
        swatch.addView(miniCover, LinearLayout.LayoutParams(dp(38), dp(38)))
        val bars = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginStart = dp(9) }
        }
        val bar1 = View(this).apply {
            background = ThemeUi.rounded(theme.textPrimary, 100f)
        }
        bars.addView(bar1, LinearLayout.LayoutParams(dp(58), dp(6)))
        val bar2 = View(this).apply {
            background = ThemeUi.rounded(ThemeUi.withAlpha(theme.textSecondary, 220), 100f)
        }
        bars.addView(bar2, LinearLayout.LayoutParams(dp(38), dp(5)).apply { topMargin = dp(6) })
        swatch.addView(bars)
        val dot = View(this).apply {
            background = ThemeUi.circle(theme.playing, ThemeUi.withAlpha(Color.WHITE, 160), 1f)
        }
        swatch.addView(dot, LinearLayout.LayoutParams(dp(14), dp(14)))
        card.addView(swatch, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(62)
        ))

        val name = TextView(this).apply {
            text = theme.name
            textSize = 13.5f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setTextColor(displayTheme.textPrimary)
            setPadding(0, dp(8), 0, 0)
        }
        card.addView(name)

        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(3) }
        }
        val subtitle = TextView(this).apply {
            text = if (active) "✓  ${theme.category.uppercase()}" else theme.category.uppercase()
            textSize = 9.5f
            letterSpacing = 0.08f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(if (active) displayTheme.playing else displayTheme.textSecondary)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        footer.addView(subtitle, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        if (theme.custom) {
            val edit = ImageButton(this).apply {
                setImageResource(R.drawable.ic_edit)
                contentDescription = "Изменить тему"
                setPadding(dp(6), dp(6), dp(6), dp(6))
                background = null
                imageTintList = android.content.res.ColorStateList.valueOf(displayTheme.accent)
                setOnClickListener { openEditor(theme) }
            }
            footer.addView(edit, LinearLayout.LayoutParams(dp(28), dp(28)))
            val delete = ImageButton(this).apply {
                setImageResource(R.drawable.ic_delete)
                contentDescription = "Удалить тему"
                setPadding(dp(6), dp(6), dp(6), dp(6))
                background = null
                imageTintList = android.content.res.ColorStateList.valueOf(displayTheme.textSecondary)
                setOnClickListener { confirmDelete(theme) }
            }
            footer.addView(delete, LinearLayout.LayoutParams(dp(28), dp(28)).apply {
                marginStart = dp(2)
            })
        }
        card.addView(footer)

        card.setOnClickListener {
            if (ThemeManager.activeId(this) != theme.id) {
                ThemeManager.setActive(this, theme.id)
                Toast.makeText(this, "Тема «${theme.name}» применена", Toast.LENGTH_SHORT).show()
            }
            val y = scroll.scrollY
            renderAll()
            scroll.post { scroll.scrollTo(0, y) }
        }
        return card
    }

    private fun openEditor(existing: AppTheme?) {
        val base = existing ?: ThemeManager.current(this).let { current ->
            current.copy(
                id = ThemeManager.nextCustomId(this),
                name = "Моя тема",
                category = ThemeCatalog.CUSTOM_CATEGORY,
                custom = true
            )
        }
        selectedCategory = ThemeCatalog.CUSTOM_CATEGORY
        val intent = android.content.Intent(this, ThemeEditorActivity::class.java)
        intent.putExtra(ThemeEditorActivity.EXTRA_THEME_JSON, base.toJson().toString())
        intent.putExtra(ThemeEditorActivity.EXTRA_EXISTING, existing != null)
        startActivity(intent)
    }

    private fun confirmDelete(theme: AppTheme) {
        val activeTheme = ThemeManager.current(this)
        AlertDialog.Builder(this)
            .setTitle("Удалить тему «${theme.name}»?")
            .setMessage("Это действие нельзя отменить.")
            .setPositiveButton("Удалить") { _, _ ->
                ThemeManager.deleteCustom(this, theme.id)
                renderAll()
                Toast.makeText(this, "Тема удалена", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }
}
