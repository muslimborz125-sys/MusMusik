package com.musmusik.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat

/**
 * Theme catalog: realistic live-composed previews of all 54 designer presets,
 * search, category filters, favourites, custom themes, independent component
 * mixing and appearance/performance switches. One tap applies a full theme.
 */
class ThemeSettingsActivity : AppCompatActivity() {

    private lateinit var backgroundView: BackgroundView
    private lateinit var scroll: ScrollView
    private lateinit var root: LinearLayout
    private lateinit var headerTitle: TextView
    private lateinit var headerSubtitle: TextView
    private lateinit var backButton: ImageButton

    private lateinit var standardRow: LinearLayout
    private lateinit var libraryChoice: Button
    private lateinit var previewCard: LinearLayout
    private lateinit var previewView: ThemePreviewView
    private lateinit var previewActive: TextView
    private lateinit var previewCategory: TextView
    private lateinit var editorButton: Button
    private lateinit var resetMixButton: Button
    private lateinit var createButton: Button
    private lateinit var importButton: Button
    private lateinit var searchInput: EditText
    private lateinit var categoryRow: LinearLayout
    private lateinit var hintText: TextView
    private lateinit var themesContainer: LinearLayout
    private lateinit var mixHeader: TextView
    private lateinit var mixReset: TextView
    private lateinit var mixContainer: LinearLayout
    private lateinit var appearanceContainer: LinearLayout
    private lateinit var toolsContainer: LinearLayout

    private var selectedCategory: String = FEATURED
    private var query: String = ""
    private var hasBuilt = false

    companion object {
        private const val FEATURED = "Подборка"
        private const val ALL_CATEGORY = "Все"
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun dpF(v: Float): Float = v * resources.displayMetrics.density

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val frame = FrameLayout(this)
        backgroundView = BackgroundView(this)
        frame.addView(backgroundView, FrameLayout.LayoutParams(MATCH, MATCH))
        scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_NEVER
            setBackgroundColor(Color.TRANSPARENT)
        }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(34))
            setBackgroundColor(Color.TRANSPARENT)
        }
        scroll.addView(root, FrameLayout.LayoutParams(MATCH, WRAP))
        frame.addView(scroll, FrameLayout.LayoutParams(MATCH, MATCH))
        setContentView(frame)

        buildLayout()
        hasBuilt = true
    }

    override fun onResume() {
        super.onResume()
        if (hasBuilt) renderAll()
    }

    // ───────────────────────── layout ─────────────────────────

    private fun buildLayout() {
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        backButton = PlayerButton(this).apply {
            setImageResource(R.drawable.ic_arrow_back)
            contentDescription = "Назад"
            setOnClickListener { finish() }
        }
        topRow.addView(backButton, LinearLayout.LayoutParams(dp(48), dp(48)))
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, 0, 0)
        }
        headerTitle = TextView(this).apply {
            text = "Оформление"
            textSize = 26f
            setTypeface(typeface, Typeface.BOLD)
        }
        headerSubtitle = TextView(this).apply {
            text = "${ThemeCatalog.presets.size} авторские темы · стандартный вид"
            textSize = 12f
        }
        titleCol.addView(headerTitle)
        titleCol.addView(headerSubtitle)
        topRow.addView(titleCol, LinearLayout.LayoutParams(0, WRAP, 1f))
        root.addView(topRow)

        previewCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(14) }
        }
        val stacked = resources.configuration.screenWidthDp < 360 || resources.configuration.fontScale > 1.25f
        val previewBody = LinearLayout(this).apply {
            orientation = if (stacked) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        previewView = ThemePreviewView(this).apply {
            setSeedText("Midnight Drive")
            contentDescription = "Открыть плеер"
            setOnClickListener {
                startActivity(android.content.Intent(this@ThemeSettingsActivity, MainActivity::class.java))
            }
        }
        previewBody.addView(previewView, if (stacked)
            LinearLayout.LayoutParams(MATCH, dp(188)) else LinearLayout.LayoutParams(dp(108), dp(166)))
        val metaCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(if (stacked) dp(4) else dp(14), dp(8), dp(4), dp(8))
        }
        metaCol.addView(TextView(this).apply {
            text = "СЕЙЧАС В ПЛЕЕРЕ"
            textSize = 10.5f
            letterSpacing = .08f
            tag = "currentLabel"
        })
        previewActive = TextView(this).apply {
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        previewCategory = TextView(this).apply {
            textSize = 12.5f
            maxLines = 2
            setPadding(0, dp(4), 0, dp(8))
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        metaCol.addView(previewActive)
        metaCol.addView(previewCategory)
        editorButton = Button(this).apply {
            isAllCaps = false
            textSize = 14f
            text = "Редактор"
            setOnClickListener { openEditorForActive() }
        }
        metaCol.addView(editorButton, LinearLayout.LayoutParams(MATCH, WRAP))
        previewBody.addView(metaCol, if (stacked) LinearLayout.LayoutParams(MATCH, WRAP)
            else LinearLayout.LayoutParams(0, WRAP, 1f))
        previewCard.addView(previewBody)
        resetMixButton = Button(this).apply {
            isAllCaps = false
            textSize = 13f
            text = "Вернуть целую тему"
            visibility = View.GONE
            setOnClickListener { resetMix() }
        }
        previewCard.addView(resetMixButton, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) })
        root.addView(previewCard)
        addSectionTitle("Стандартное оформление", dp(20))
        standardRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        root.addView(standardRow, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(10) })
        libraryChoice = Button(this).apply {
            isAllCaps = false
            textSize = 14f
            setOnClickListener { chooseLibraryTheme() }
        }
        root.addView(libraryChoice, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) })

        addSectionTitle("Каталог тем", dp(22))
        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(10) }
        }
        createButton = Button(this).apply {
            text = "＋  Создать свою тему"
            isAllCaps = false
            textSize = 13f
            setOnClickListener { openEditorCopy(ThemeManager.current(this@ThemeSettingsActivity)) }
        }
        actionRow.addView(createButton, LinearLayout.LayoutParams(0, WRAP, 1f))
        importButton = Button(this).apply {
            text = "Импорт"
            isAllCaps = false
            textSize = 12.5f
            setOnClickListener { showImportDialog() }
        }
        actionRow.addView(importButton, LinearLayout.LayoutParams(dp(92), WRAP).apply { marginStart = dp(8) })
        root.addView(actionRow)

        searchInput = EditText(this).apply {
            hint = "Поиск темы по названию или категории"
            textSize = 13.5f
            setSingleLine()
            setPadding(dp(14), 0, dp(14), 0)
            layoutParams = LinearLayout.LayoutParams(MATCH, dp(48)).apply { topMargin = dp(12) }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    query = s?.toString().orEmpty().trim()
                    if (hasBuilt) renderThemes(ThemeManager.current(this@ThemeSettingsActivity), false)
                }
            })
        }
        root.addView(searchInput)

        val catScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(12) }
        }
        categoryRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        catScroll.addView(categoryRow)
        root.addView(catScroll)

        hintText = TextView(this).apply {
            text = "Настроить плеер, обложки и эффекты   ↓"
            gravity = Gravity.CENTER
            minHeight = dp(48)
            setOnClickListener { scroll.smoothScrollTo(0, mixHeader.let { (it.parent as View).top - dp(28) }) }
            textSize = 13f
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) }
        }
        root.addView(hintText)

        themesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(10) }
        }
        root.addView(themesContainer)

        addSectionTitle("МИКС КОМПОНЕНТОВ", dp(22))
        val mixHeadRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        mixHeader = TextView(this).apply { textSize = 13f }
        mixReset = TextView(this).apply {
            minHeight = dp(48)
            gravity = Gravity.CENTER
            text = "Сбросить микс"
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(10), dp(6), dp(4), dp(6))
            setOnClickListener { resetMix() }
        }
        mixHeadRow.addView(mixHeader, LinearLayout.LayoutParams(0, WRAP, 1f))
        mixHeadRow.addView(mixReset)
        root.addView(mixHeadRow)
        mixContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(6), dp(12), dp(8))
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(6) }
        }
        root.addView(mixContainer)

        addSectionTitle("ЭФФЕКТЫ И ПРОИЗВОДИТЕЛЬНОСТЬ", dp(24))
        appearanceContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(6), dp(12), dp(8))
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(6) }
        }
        root.addView(appearanceContainer)

        addSectionTitle("ЭКСПОРТ И ИМПОРТ", dp(24))
        toolsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(6) }
        }
        root.addView(toolsContainer)
    }

    private fun addSectionTitle(text: String, top: Int) {
        val tv = TextView(this).apply {
            this.text = text
            textSize = 18f
            letterSpacing = 0f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(2), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = top }
        }
        tv.tag = "sectionTitle"
        root.addView(tv)
    }

    // ───────────────────────── render ─────────────────────────

    private fun renderAll() {
        val theme = ThemeManager.current(this)
        applyChrome(theme)
        renderPreview(theme)
        renderCategories(theme)
        renderThemes(theme, false)
        renderMix(theme)
        renderAppearance(theme)
        renderTools(theme)
    }

    private fun applyChrome(theme: AppTheme) {
        ThemeUi.applyWindow(this, theme)
        // Keep the scene in the previews. Chrome uses the active palette on a quiet field.
        backgroundView.visibility = View.GONE
        headerTitle.setTextColor(theme.textPrimary)
        headerTitle.typeface = ThemeUi.typeface(theme, true, this@ThemeSettingsActivity)
        headerSubtitle.setTextColor(theme.textSecondary)
        ThemeUi.styleIconButton(backButton, theme, false)
        standardRow.removeAllViews()
        StandardDesign.all(this).forEach { choice ->
            val option = TextView(this).apply {
                text = if (choice.id == StandardDesign.SYSTEM) "Система" else choice.name
                contentDescription = "Стандартное оформление, " + choice.name
                gravity = Gravity.CENTER
                textSize = 14f
                minHeight = dp(48)
                setOnClickListener { applyFullTheme(choice) }
                ThemeUi.styleTab(this, theme, theme.id == choice.id)
            }
            standardRow.addView(option, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
        val label = if (ThemeManager.libraryId(this) == null) "Как у плеера" else ThemeManager.library(this).name
        libraryChoice.text = "Медиатека  ·  $label"
        ScreenChrome.action(libraryChoice, theme, false)
        ScreenChrome.surface(previewCard, theme, 18f)
        ScreenChrome.action(createButton, theme, true)
        ScreenChrome.action(importButton, theme, false)
        ScreenChrome.action(editorButton, theme, false)
        ScreenChrome.action(resetMixButton, theme, false)
        ThemeUi.styleInput(searchInput, theme)
        searchInput.setHintTextColor(ThemeUi.readable(theme.textSecondary, theme.surface))
        hintText.setTextColor(ThemeUi.readable(theme.accent, theme.background))
        hintText.background = ScreenChrome.touch(theme.background, theme, 12f)
        root.setBackgroundColor(theme.background)
        previewActive.setTextColor(ThemeUi.readable(theme.textPrimary, theme.surface))
        previewCard.findViewWithTag<TextView>("currentLabel")?.setTextColor(ThemeUi.readable(theme.accent, theme.surface))
        previewCategory.setTextColor(ThemeUi.readable(theme.textSecondary, theme.surface))
        mixHeader.setTextColor(ThemeUi.readable(theme.textSecondary, theme.background))
        mixReset.setTextColor(ThemeUi.readable(theme.accent, theme.background))
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i)
            if (child.tag == "sectionTitle" && child is TextView) child.setTextColor(ThemeUi.readable(theme.textPrimary, theme.background))
        }
    }

    private fun renderPreview(theme: AppTheme) {
        previewView.setTheme(theme)
        previewView.demo(true)
        previewActive.text = "Активна: ${theme.name}"
        previewCategory.text = "Демо · ${theme.category} · ${theme.label()}"
        val isCustom = ThemeManager.customThemes(this).any { it.id == theme.id }
        editorButton.text = if (isCustom) "Изменить" else "Своя копия"
        val hasMix = ThemeManager.overrides(this).isNotEmpty()
        resetMixButton.visibility = if (hasMix) View.VISIBLE else View.GONE
        resetMixButton.text = "Вернуть целую тему «${theme.name}»"
    }

    private fun categories(): List<String> =
        listOf(FEATURED, ALL_CATEGORY, ThemeCatalog.FAVORITES_CATEGORY) + ThemeCatalog.categories + ThemeCatalog.CUSTOM_CATEGORY

    private fun renderCategories(theme: AppTheme) {
        categoryRow.removeAllViews()
        for (cat in categories()) {
            val chip = TextView(this).apply {
                text = cat
                textSize = 12.5f
                gravity = Gravity.CENTER
                setPadding(dp(14), 0, dp(14), 0)
                layoutParams = LinearLayout.LayoutParams(WRAP, dp(48)).apply { marginEnd = dp(8) }
                ThemeUi.styleTab(this, theme, cat == selectedCategory)
                setOnClickListener {
                    if (selectedCategory != cat) {
                        selectedCategory = cat
                        val active = ThemeManager.current(this@ThemeSettingsActivity)
                        renderCategories(active)
                        renderThemes(active, false)
                    }
                }
            }
            categoryRow.addView(chip)
        }
    }

    private fun themesForCategory(category: String): List<AppTheme> = when (category) {
        FEATURED -> ThemeCatalog.presets.take(8)
        ALL_CATEGORY -> ThemeManager.allThemes(this)
        ThemeCatalog.CUSTOM_CATEGORY -> ThemeManager.customThemes(this)
        ThemeCatalog.FAVORITES_CATEGORY -> {
            val fav = ThemeManager.favoriteThemes(this)
            ThemeManager.allThemes(this).filter { it.id in fav }
        }
        else -> ThemeCatalog.inCategory(category)
    }

    private fun renderThemes(activeTheme: AppTheme, keepScroll: Boolean = true) {
        val savedY = scroll.scrollY
        themesContainer.removeAllViews()
        var list = if (query.isNotEmpty() && selectedCategory == FEATURED) ThemeManager.allThemes(this) else themesForCategory(selectedCategory)
        if (query.isNotEmpty()) {
            val q = query.lowercase()
            list = list.filter { it.name.lowercase().contains(q) || it.category.lowercase().contains(q) }
        }
        if (list.isEmpty()) {
            val empty = TextView(this).apply {
                text = if (query.isNotEmpty()) "Ничего не найдено по запросу «$query»."
                else if (selectedCategory == ThemeCatalog.CUSTOM_CATEGORY) "Своих тем пока нет.\nНажми «Создать свою тему», чтобы собрать свою палитру и плеер."
                else if (selectedCategory == ThemeCatalog.FAVORITES_CATEGORY) "В избранном пока пусто.\nНажми ⋮ на карточке темы и добавь её в избранное."
                else "В этой категории пока нет тем."
                textSize = 13.5f
                gravity = Gravity.CENTER
                setTextColor(activeTheme.textSecondary)
                setPadding(dp(16), dp(30), dp(16), dp(30))
                background = ThemeUi.glassCard(activeTheme, 20f, 35)
            }
            themesContainer.addView(empty, LinearLayout.LayoutParams(MATCH, WRAP))
            return
        }
        val cardH = ((resources.displayMetrics.widthPixels - dp(32) - dp(10)) / 2f * 1.67f)
            .toInt().coerceIn(dp(188), dp(346))
        if (list.size == 1) {
            val result = list.single()
            val row = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                background = ThemeUi.rounded(activeTheme.surface, 18f)
                setOnClickListener { applyFullTheme(result) }
                setOnLongClickListener { showThemeMenu(result); true }
            }
            row.addView(buildThemeCard(result, result.id == activeTheme.id, activeTheme, cardH),
                LinearLayout.LayoutParams(0, WRAP, 1.15f))
            val details = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14),dp(12),dp(12),dp(12))
            }
            fun line(value: String, heading: Boolean = false) {
                details.addView(TextView(this).apply {
                    text = value
                    textSize = if (heading) 12f else 14f
                    if (!heading) setTypeface(typeface, Typeface.BOLD)
                    val ink = if (heading) activeTheme.textSecondary else activeTheme.textPrimary
                    setTextColor(ThemeUi.readable(ink, activeTheme.surface))
                    setPadding(0,if (heading) dp(10) else dp(2),0,0)
                })
            }
            line("Демо · ${result.category}", true)
            line(result.label())
            line("Материал", true)
            line(ThemeChoices.label(ThemeChoices.finishes, result.controlFinish))
            line("Прогресс", true)
            line(ThemeChoices.label(ThemeChoices.progressStyles, result.progressStyle))
            line("Визуализатор", true)
            line(ThemeChoices.label(ThemeChoices.visualizers, result.visualizer))
            row.addView(details, LinearLayout.LayoutParams(0, WRAP, 1f))
            themesContainer.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
            if (keepScroll) scroll.post { scroll.scrollTo(0, savedY) }
            return
        }
        var i = 0
        while (i < list.size) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { if (i > 0) topMargin = dp(10) }
            }
            val leftTheme = list[i]
            row.addView(buildThemeCard(leftTheme, leftTheme.id == activeTheme.id, activeTheme, cardH),
                LinearLayout.LayoutParams(0, WRAP, 1f))
            val rightTheme = list.getOrNull(i + 1)
            if (rightTheme != null) {
                row.addView(buildThemeCard(rightTheme, rightTheme.id == activeTheme.id, activeTheme, cardH),
                    LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(10) })
            } else {
                row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f).apply { marginStart = dp(10) })
            }
            themesContainer.addView(row)
            i += 2
        }
        if (keepScroll) scroll.post { scroll.scrollTo(0, savedY) }
    }

    private fun buildThemeCard(theme: AppTheme, active: Boolean, displayTheme: AppTheme, previewH: Int): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(7))
            background = ThemeUi.rounded(displayTheme.surface, 16f,
                ThemeUi.withAlpha(if (active) displayTheme.accent else displayTheme.textPrimary, if (active) 190 else 24), if (active) 1.5f else 0.8f)
            clipToOutline = true
            elevation = 0f
        }
        val previewWrap = FrameLayout(this)
        val preview = ThemePreviewView(this).apply {
            setTheme(theme)
            setSeedText(theme.name)
            demo(query.isNotBlank() && theme.name.equals(query, ignoreCase = true))
            contentDescription = "Демо · ${theme.name}"
        }
        previewWrap.addView(preview, FrameLayout.LayoutParams(MATCH, previewH))
        card.addView(previewWrap, LinearLayout.LayoutParams(MATCH, previewH))
        val pigments = LinearLayout(this)
        for (color in intArrayOf(theme.background,theme.surface,theme.accent,theme.accentSecondary,theme.playing)) {
            pigments.addView(View(this).apply { background=ThemeUi.rounded(color,3f) },
                LinearLayout.LayoutParams(0,dp(5),1f).apply { marginEnd=dp(3) })
        }
        card.addView(pigments,LinearLayout.LayoutParams(MATCH,WRAP).apply {
            topMargin=dp(9); marginStart=dp(6); marginEnd=dp(3)
        })

        val nameRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP)
        }
        val name = TextView(this).apply {
            text = theme.name
            textSize = 14f
            setPadding(dp(6), dp(7), dp(6), 0)
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setTextColor(ThemeUi.readable(displayTheme.textPrimary, displayTheme.surface))
        }
        card.addView(name, LinearLayout.LayoutParams(MATCH, WRAP))
        val sub = TextView(this).apply {
            text = if (active) "✓ АКТИВНА" else "Демо · ${theme.category}"
            textSize = 11f
            setPadding(dp(6), 0, 0, 0)
            letterSpacing = 0.07f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setTextColor(ThemeUi.readable(if (active) displayTheme.playing else displayTheme.textSecondary, displayTheme.surface))
            if (active) setTypeface(typeface, Typeface.BOLD)
        }
        nameRow.addView(sub, LinearLayout.LayoutParams(0, WRAP, 1f))

        val fav = ThemeManager.favoriteThemes(this).contains(theme.id)
        val favBtn = ImageButton(this).apply {
            setImageResource(if (fav) R.drawable.heart_filled else R.drawable.heart_empty)
            contentDescription = if (fav) "Убрать из избранного" else "В избранное"
            background = null
            setPadding(dp(14), dp(14), dp(14), dp(14))
            imageTintList = ColorStateList.valueOf(ThemeUi.readable(if (fav) displayTheme.playing else displayTheme.textSecondary, displayTheme.surface, 3.0))
            setOnClickListener {
                val now = ThemeManager.toggleFavorite(this@ThemeSettingsActivity, theme.id)
                Toast.makeText(this@ThemeSettingsActivity,
                    if (now) "Добавлено в избранное" else "Убрано из избранного", Toast.LENGTH_SHORT).show()
                renderThemes(ThemeManager.current(this@ThemeSettingsActivity), true)
            }
        }
        // Preserve the label under the preview. On a narrow card the two
        // full-size actions get their own line instead of squeezing its text.
        val controls = if (resources.configuration.screenWidthDp <= 380 || resources.configuration.fontScale > 1.15f)
            LinearLayout(this).apply { gravity = Gravity.END } else nameRow
        controls.addView(favBtn, LinearLayout.LayoutParams(dp(48), dp(48)))
        val more = ImageButton(this).apply {
            setImageResource(R.drawable.ic_more_vert)
            contentDescription = "Действия с темой"
            background = null
            setPadding(dp(14), dp(14), dp(14), dp(14))
            imageTintList = ColorStateList.valueOf(displayTheme.textSecondary)
            setOnClickListener { showThemeMenu(theme) }
        }
        controls.addView(more, LinearLayout.LayoutParams(dp(48), dp(48)))
        card.addView(nameRow)
        if (controls !== nameRow) card.addView(controls, LinearLayout.LayoutParams(MATCH, WRAP))

        card.setOnClickListener { applyFullTheme(theme) }
        card.setOnLongClickListener { showThemeMenu(theme); true }
        return card
    }

    private fun chooseLibraryTheme() {
        val themes = ThemeManager.allThemes(this)
        val options = listOf("Как у плеера") + themes.map { it.name }
        val selected = themes.indexOfFirst { it.id == ThemeManager.libraryId(this) } + 1
        AlertDialog.Builder(this)
            .setTitle("Оформление медиатеки")
            .setSingleChoiceItems(options.toTypedArray(), selected) { dialog, index ->
                ThemeManager.setLibrary(this, themes.getOrNull(index - 1)?.id)
                dialog.dismiss()
                renderAll()
            }
            .setNegativeButton("Отмена", null)
            .showThemed()
    }

    private fun applyFullTheme(theme: AppTheme) {
        ThemeManager.setActive(this, theme.id)
        ThemeManager.clearPlayerOverrides(this)
        Toast.makeText(this, "Тема «${theme.name}» применена", Toast.LENGTH_SHORT).show()
        val savedY = scroll.scrollY
        renderAll()
        scroll.post { scroll.scrollTo(0, savedY) }
    }

    private fun showThemeMenu(theme: AppTheme) {
        val fav = ThemeManager.favoriteThemes(this).contains(theme.id)
        val isCustom = ThemeManager.customThemes(this).any { it.id == theme.id }
        val items = ArrayList<String>()
        items.add("Применить целиком")
        items.add("Только для медиатеки")
        items.add(if (fav) "Убрать из избранного" else "Добавить в избранное")
        items.add("Открыть в редакторе как копию")
        if (isCustom) {
            items.add("Редактировать")
            items.add("Дублировать")
            items.add("Удалить")
        }
        items.add("Экспортировать JSON")
        AlertDialog.Builder(this)
            .setTitle(theme.name)
            .setItems(items.toTypedArray()) { _, which ->
                when (items[which]) {
                    "Применить целиком" -> {
                        ThemeManager.setLibrary(this, null)
                        applyFullTheme(theme)
                    }
                    "Только для медиатеки" -> {
                        ThemeManager.setLibrary(this, theme.id)
                        renderAll()
                    }
                    "Добавить в избранное", "Убрать из избранного" -> {
                        ThemeManager.toggleFavorite(this, theme.id)
                        renderThemes(ThemeManager.current(this), true)
                    }
                    "Открыть в редакторе как копию" -> openEditorCopy(theme)
                    "Редактировать" -> openEditor(theme, existing = true)
                    "Дублировать" -> duplicateTheme(theme)
                    "Удалить" -> confirmDelete(theme)
                    "Экспортировать JSON" -> showExportDialog(theme)
                }
            }
            .setNegativeButton("Закрыть", null)
            .showThemed()
    }

    private fun openEditorForActive() {
        val current = ThemeManager.current(this)
        val existing = ThemeManager.customThemes(this).firstOrNull { it.id == current.id }
        if (existing != null) openEditor(current, existing = true) else openEditorCopy(current)
    }

    private fun openEditorCopy(base: AppTheme) {
        val copy = base.copy(
            id = ThemeManager.nextCustomId(this),
            name = if (base.custom) "${base.name} копия" else base.name,
            category = ThemeCatalog.CUSTOM_CATEGORY,
            custom = true
        )
        openEditor(copy, existing = false)
    }

    private fun openEditor(theme: AppTheme, existing: Boolean) {
        val intent = Intent(this, ThemeEditorActivity::class.java)
        intent.putExtra(ThemeEditorActivity.EXTRA_THEME_JSON, theme.toJson().toString())
        intent.putExtra(ThemeEditorActivity.EXTRA_EXISTING, existing)
        startActivity(intent)
    }

    private fun duplicateTheme(theme: AppTheme) {
        val copy = theme.copy(
            id = ThemeManager.nextCustomId(this),
            name = "${theme.name} копия",
            category = ThemeCatalog.CUSTOM_CATEGORY,
            custom = true
        )
        ThemeManager.saveCustom(this, copy)
        selectedCategory = ThemeCatalog.CUSTOM_CATEGORY
        Toast.makeText(this, "Создана копия темы", Toast.LENGTH_SHORT).show()
        renderAll()
    }

    private fun confirmDelete(theme: AppTheme) {
        AlertDialog.Builder(this)
            .setTitle("Удалить тему «${theme.name}»?")
            .setMessage("Это действие нельзя отменить.")
            .setPositiveButton("Удалить") { _, _ ->
                ThemeManager.deleteCustom(this, theme.id)
                Toast.makeText(this, "Тема удалена", Toast.LENGTH_SHORT).show()
                renderAll()
            }
            .setNegativeButton("Отмена", null)
            .showThemed()
    }

    // ───────────────────────── mixing ─────────────────────────

    private data class MixComponent(
        val key: String,
        val title: String,
        val options: List<Pair<String, String>>,
        val current: (AppTheme) -> String
    )

    private fun mixComponents(): List<MixComponent> = listOf(
        MixComponent("playerLayout", "Плеер · макет", ThemeChoices.playerLayouts) { it.playerLayout },
        MixComponent("progressStyle", "Прогресс-бар", ThemeChoices.progressStyles) { it.progressStyle },
        MixComponent("visualizer", "Визуализатор", ThemeChoices.visualizers) { it.visualizer },
        MixComponent("miniStyle", "Мини-плеер", ThemeChoices.miniStyles) { it.miniStyle },
        MixComponent("controlsPosition", "Панель управления", ThemeChoices.positions) { it.controlsPosition },
        MixComponent("coverStyle", "Обложка", ThemeChoices.coverStyles) { it.coverStyle },
        MixComponent("coverSize", "Размер обложки", ThemeChoices.coverSizes) { it.coverSize },
        MixComponent("controlFinish", "Материал кнопок", ThemeChoices.finishes) { it.controlFinish },
        MixComponent("buttonShape", "Форма кнопок", ThemeChoices.buttonShapes) { it.buttonShape },
        MixComponent("controlsAlign", "Выравнивание кнопок", ThemeChoices.aligns) { it.controlsAlign },
        MixComponent("density", "Плотность", ThemeChoices.densities) { it.density },
        MixComponent("animationStyle", "Анимация", ThemeChoices.animations) { it.animationStyle },
        MixComponent("backgroundStyle", "Фон", ThemeChoices.backgrounds) { it.backgroundStyle },
        MixComponent("cardStyle", "Карточки", ThemeChoices.cards) { it.cardStyle },
        MixComponent("typography", "Шрифт", ThemeChoices.typography) { it.typography },
        MixComponent("decoration", "Декор", ThemeChoices.decorations) { it.decoration },
        MixComponent("texture", "Текстура", ThemeChoices.textures) { it.texture },
        MixComponent("libraryLayout", "Библиотека", ThemeChoices.libraryLayouts) { it.libraryLayout }
    )

    private fun renderMix(theme: AppTheme) {
        mixContainer.removeAllViews()
        ScreenChrome.surface(mixContainer, theme, 18f)
        mixContainer.clipToOutline = true
        val overrides = ThemeManager.overrides(this)
        val base = ThemeManager.baseTheme(this)
        mixHeader.text = if (overrides.isEmpty()) "Всё как в теме «${base.name}»"
        else "Изменено компонентов: ${overrides.size}"
        mixReset.alpha = if (overrides.isEmpty()) 0.45f else 1f
        val library = ThemeManager.library(this)
        val parts = mixComponents().associateBy { it.key }
        val sections = listOf(
            "Композиция" to listOf("playerLayout","coverStyle","coverSize","progressStyle","visualizer"),
            "Управление" to listOf("controlFinish","buttonShape","controlsAlign","controlsPosition","animationStyle"),
            "Сцена и текст" to listOf("backgroundStyle","decoration","texture","typography","density"),
            "Медиатека" to listOf("libraryLayout","miniStyle","cardStyle")
        )
        for ((group,keys) in sections) {
            mixContainer.addView(groupTitle(group,theme))
            for ((idx, key) in keys.withIndex()) {
                val comp = parts.getValue(key)
                if (idx > 0) {
                    val divider = View(this).apply {
                        setBackgroundColor(ThemeUi.withAlpha(theme.textSecondary, 35))
                    }
                    mixContainer.addView(divider, LinearLayout.LayoutParams(MATCH, dp(1)))
                }
                val overridden = overrides.containsKey(comp.key)
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = dp(58)
                    setPadding(dp(4), dp(8), dp(4), dp(8))
                    background = ScreenChrome.touch(theme.surface, theme, 10f)
                    setOnClickListener { showMixDialog(comp) }
                }
                val title = TextView(this).apply {
                    text = if (overridden) "● ${comp.title}" else comp.title
                    textSize = 14f
                    setTextColor(ThemeUi.readable(if (overridden) theme.accent else theme.textPrimary, theme.surface))
                    maxLines = 2
                    ellipsize = android.text.TextUtils.TruncateAt.END
                }
                val value = TextView(this).apply {
                    text = ThemeChoices.label(comp.options, comp.current(if (ThemeManager.libraryComponent(comp.key)) library else theme)) + "  ›"
                    textSize = 12.5f
                    gravity = Gravity.START
                    maxLines = 3
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setTextColor(ThemeUi.readable(theme.textSecondary, theme.surface))
                }
                if (key in listOf("controlFinish","progressStyle","visualizer","coverStyle","miniStyle")) {
                    row.addView(ThemePreviewView(this).apply {
                        component = key
                        contentDescription = "Демо · ${comp.title}"
                        setTheme(if (ThemeManager.libraryComponent(key)) library else theme)
                    },LinearLayout.LayoutParams(dp(74),dp(48)).apply { marginEnd=dp(8) })
                }
                val description = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                description.addView(title, LinearLayout.LayoutParams(MATCH, WRAP))
                description.addView(value, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(3) })
                row.addView(description, LinearLayout.LayoutParams(0, WRAP, 1f))
                mixContainer.addView(row)
            }
        }
    }

    private fun groupTitle(label: String,t: AppTheme) = TextView(this).apply {
        text = label
        textSize = 15f
        setTypeface(typeface, Typeface.BOLD)
        setPadding(dp(4), dp(14), dp(4), dp(8))
        setTextColor(ThemeUi.readable(t.accent,t.surface))
    }

    private fun showMixDialog(comp: MixComponent) {
        val pinned = ThemeManager.libraryComponent(comp.key) && ThemeManager.libraryId(this) != null
        val theme = if (pinned) ThemeManager.library(this) else ThemeManager.current(this)
        val base = if (pinned) ThemeManager.libraryBase(this) else ThemeManager.baseTheme(this)
        val baseValue = comp.current(base)
        val labels = ArrayList<String>()
        labels.add("Как в теме · ${ThemeChoices.label(comp.options, baseValue)}")
        for ((_, label) in comp.options) labels.add(label)
        val checked = if (ThemeManager.overrides(this).containsKey(comp.key)) {
            ThemeChoices.indexOf(comp.options, comp.current(theme)) + 1
        } else 0
        StudioPicker.show(this, comp.title, comp.key, labels, checked, sample = { i ->
            val mix = ThemeManager.overrides(this).toMutableMap()
            if (i == 0) mix.remove(comp.key) else mix[comp.key] = comp.options[i - 1].first
            ThemeManager.applyOverrides(base, if (pinned) mix.filterKeys(ThemeManager::libraryComponent) else mix)
        }) { i ->
            ThemeManager.setOverride(this, comp.key, if (i == 0) null else comp.options[i - 1].first)
            renderAll()
        }
    }

    private fun resetMix() {
        if (ThemeManager.overrides(this).isEmpty()) {
            Toast.makeText(this, "Микс не изменён", Toast.LENGTH_SHORT).show()
            return
        }
        ThemeManager.clearOverrides(this)
        Toast.makeText(this, "Возвращена целая тема", Toast.LENGTH_SHORT).show()
        renderAll()
    }

    // ───────────────────────── appearance ─────────────────────────

    private fun renderAppearance(theme: AppTheme) {
        appearanceContainer.removeAllViews()
        ScreenChrome.surface(appearanceContainer, theme, 18f)
        appearanceContainer.clipToOutline = true
        data class ToggleRow(val title: String, val subtitle: String, val value: Boolean, val set: (Boolean) -> Unit)
        val settings = ThemeManager.prefs(this)
        fun feedbackOption(key: String, title: String, note: String, default: Boolean = false) =
            ToggleRow(title,note,settings.getBoolean(key,default)) {
                settings.edit().putBoolean(key,it).apply()
            }
        val rows = listOf(
            feedbackOption(TouchFeedback.SOUND,"Звуки кнопок","Короткие звуки управления в плеере и мини-плеере"),
            feedbackOption(TouchFeedback.MUTE,"Тишина во время музыки","Отключать звуки кнопок при воспроизведении",true),
            feedbackOption(TouchFeedback.TOUCH,"Тактильный отклик","Учитывает настройку вибрации Android"),
            feedbackOption(TouchFeedback.FIRM,"Выразительный отклик","Более отчётливое нажатие, если устройство поддерживает"),
            ToggleRow("Режим производительности", "Отключает тяжёлые эффекты и анимации", AppearanceSettings.performanceMode(this)) {
                AppearanceSettings.setPerformanceMode(this, it)
                renderAll()
            },
            ToggleRow("Меньше движения", "Спокойные переходы, без пульсаций", AppearanceSettings.reduceMotion(this)) {
                AppearanceSettings.setReduceMotion(this, it)
                renderAll()
            },
            ToggleRow("Цвета из обложки", "Акцент и фон подстраиваются под трек", AppearanceSettings.dynamicCover(this)) {
                AppearanceSettings.setDynamicCover(this, it)
                renderAll()
            },
            ToggleRow("Визуализатор", "Анализ музыки плеера. Android запрашивает разрешение «Микрофон». Звук вокруг не записывается.", AppearanceSettings.visualizerEnabled(this)) {
                AppearanceSettings.setVisualizerEnabled(this, it)
                renderAll()
            }
        )
        for ((idx, rowDef) in rows.withIndex()) {
            if (idx == 0 || idx == 4) appearanceContainer.addView(groupTitle(
                if (idx==0) "Звук и вибрация" else "Движение и сигнал",theme))
            else {
                appearanceContainer.addView(View(this).apply {
                    setBackgroundColor(ThemeUi.withAlpha(theme.textSecondary, 35))
                }, LinearLayout.LayoutParams(MATCH, dp(1)))
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(2), dp(8), dp(2), dp(8))
            }
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val title = TextView(this).apply {
                text = rowDef.title
                textSize = 13f
                setTextColor(theme.textPrimary)
            }
            val sub = TextView(this).apply {
                text = rowDef.subtitle
                textSize = 12f
                setTextColor(theme.textSecondary)
            }
            col.addView(title)
            col.addView(sub)
            row.addView(col, LinearLayout.LayoutParams(0, WRAP, 1f))
            val sw = SwitchCompat(this).apply {
                contentDescription = rowDef.title
                isChecked = rowDef.value
                tintSwitch(theme)
                setOnCheckedChangeListener { _, checked -> rowDef.set(checked) }
            }
            row.addView(sw, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginStart = dp(8) })
            row.setOnClickListener { sw.toggle() }
            row.minimumHeight = dp(48)
            appearanceContainer.addView(row)
        }
        appearanceContainer.addView(groupTitle("Звук кнопок · " +
            ThemeChoices.label(ThemeChoices.finishes,theme.controlFinish),theme))
        val packs = TouchFeedback.packs
        fun packLabel() = "Звук · " + packs[settings.getInt(TouchFeedback.PACK,0).coerceIn(packs.indices)]
        val packButton = Button(this).apply {
            isAllCaps = false
            text = packLabel()
            ScreenChrome.action(this,theme,false)
            setOnClickListener {
                AlertDialog.Builder(this@ThemeSettingsActivity).setTitle("Звук кнопок")
                    .setSingleChoiceItems(packs.toTypedArray(),settings.getInt(TouchFeedback.PACK,0)) { dialog,index ->
                        settings.edit().putInt(TouchFeedback.PACK,index).apply()
                        text = packLabel()
                        dialog.dismiss()
                    }.showThemed(theme)
            }
        }
        appearanceContainer.addView(packButton,LinearLayout.LayoutParams(MATCH,WRAP))
        val volume = TextView(this).apply {
            setTextColor(theme.textPrimary)
            text = "Громкость отклика · " + settings.getInt(TouchFeedback.VOLUME,30) + "%"
        }
        appearanceContainer.addView(volume)
        appearanceContainer.addView(android.widget.SeekBar(this).apply {
            contentDescription = "Громкость отклика"
            max = 100
            progress = settings.getInt(TouchFeedback.VOLUME,30)
            minimumHeight = dp(48)
            progressTintList = ColorStateList.valueOf(theme.accent)
            thumbTintList = progressTintList
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(view: android.widget.SeekBar, value: Int, user: Boolean) {
                    volume.text = "Громкость отклика · $value%"
                    if(user) settings.edit().putInt(TouchFeedback.VOLUME,value).apply()
                }
                override fun onStartTrackingTouch(view: android.widget.SeekBar) = Unit
                override fun onStopTrackingTouch(view: android.widget.SeekBar) = Unit
            })
        },LinearLayout.LayoutParams(MATCH,dp(48)))
        appearanceContainer.addView(Button(this).apply {
            text = "Прослушать пример"
            isAllCaps = false
            isSoundEffectsEnabled = false
            ScreenChrome.action(this,theme,true)
            setOnClickListener { TouchFeedback.trigger(this,theme,demo=true) }
        },LinearLayout.LayoutParams(MATCH,WRAP))
    }

    private fun renderTools(theme: AppTheme) {
        toolsContainer.removeAllViews()
        val exportBtn = Button(this).apply {
            text = "Экспорт текущей темы"
            isAllCaps = false
            textSize = 12f
            setOnClickListener { showExportDialog(ThemeManager.current(this@ThemeSettingsActivity)) }
        }
        val importBtn = Button(this).apply {
            text = "Импорт JSON"
            isAllCaps = false
            textSize = 12f
            setOnClickListener { showImportDialog() }
        }
        ScreenChrome.action(exportBtn, theme, false)
        ScreenChrome.action(importBtn, theme, false)
        toolsContainer.addView(exportBtn, LinearLayout.LayoutParams(0, dp(48), 1f))
        toolsContainer.addView(importBtn, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(8) })
    }

    private fun showExportDialog(theme: AppTheme) {
        val json = ThemeManager.exportTheme(theme)
        val box = EditText(this).apply {
            setText(json)
            textSize = 11f
            isFocusable = false
            setPadding(dp(10), dp(10), dp(10), dp(10))
            ThemeUi.styleInput(this, theme)
        }
        AlertDialog.Builder(this)
            .setTitle("Экспорт «${theme.name}»")
            .setView(box)
            .setPositiveButton("Копировать") { _, _ ->
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("MusMusik theme", json))
                Toast.makeText(this, "JSON темы скопирован", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Закрыть", null)
            .showThemed()
    }

    private fun showImportDialog() {
        val theme = ThemeManager.current(this)
        val input = EditText(this).apply {
            hint = "Вставьте JSON темы сюда"
            textSize = 12f
            minLines = 5
            maxLines = 10
            gravity = Gravity.TOP or Gravity.START
            setPadding(dp(10), dp(10), dp(10), dp(10))
            ThemeUi.styleInput(this, theme)
        }
        val wrap = FrameLayout(this).apply { setPadding(dp(18), dp(8), dp(18), 0) }
        wrap.addView(input, FrameLayout.LayoutParams(MATCH, WRAP))
        AlertDialog.Builder(this)
            .setTitle("Импорт темы")
            .setView(wrap)
            .setPositiveButton("Импортировать") { _, _ ->
                val parsed = ThemeManager.importTheme(input.text.toString())
                if (parsed == null) {
                    Toast.makeText(this, "Не удалось разобрать JSON темы", Toast.LENGTH_LONG).show()
                } else {
                    val exists = ThemeManager.allThemes(this).any { it.id == parsed.id }
                    val prepared = if (exists || parsed.id.isBlank()) parsed.copy(
                        id = ThemeManager.nextCustomId(this),
                        name = "${parsed.name} (импорт)"
                    ) else parsed.copy(id = parsed.id.ifBlank { ThemeManager.nextCustomId(this) })
                    ThemeManager.saveCustom(this, prepared)
                    ThemeManager.setActive(this, prepared.id)
                    ThemeManager.clearPlayerOverrides(this)
                    Toast.makeText(this, "Тема «${prepared.name}» импортирована и применена", Toast.LENGTH_SHORT).show()
                    renderAll()
                }
            }
            .setNegativeButton("Отмена", null)
            .showThemed()
    }
}


/** Quiet application chrome: use palette, not the player’s ornamental material for tool buttons. */
internal object ScreenChrome {
    fun touch(fill: Int, theme: AppTheme, radius: Float, stroke: Boolean = false): android.graphics.drawable.Drawable {
        val content = ThemeUi.rounded(fill, radius, ThemeUi.withAlpha(theme.textPrimary, if (stroke) 35 else 0), if (stroke) 1f else 0f)
        val ink = ThemeCustomization.contrastText(fill)
        return android.graphics.drawable.RippleDrawable(
            ColorStateList.valueOf(ThemeUi.withAlpha(ink, 28)), content, null)
    }

    fun surface(view: View, theme: AppTheme, radius: Float = 16f) {
        view.background = ThemeUi.rounded(theme.surface, radius, ThemeUi.withAlpha(theme.textPrimary, 24), .8f)
        view.elevation = 0f
    }

    fun action(button: Button, theme: AppTheme, primary: Boolean) {
        val fill = if (primary) theme.accent else ThemeUi.blend(theme.surface, theme.accent, .085f)
        val label = if (primary) ThemeCustomization.contrastText(fill) else ThemeUi.readable(theme.textPrimary, fill)
        button.backgroundTintList = null
        button.background = touch(fill, theme, 12f, !primary)
        button.stateListAnimator = null
        button.elevation = 0f
        button.isAllCaps = false
        button.setTextColor(ColorStateList(
            arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
            intArrayOf(ThemeUi.withAlpha(label, 115), label)
        ))
        button.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val d = button.resources.displayMetrics.density
        button.minHeight = (48 * d).toInt()
        button.setPaddingRelative((12 * d).toInt(), (7 * d).toInt(), (12 * d).toInt(), (7 * d).toInt())
    }
}
