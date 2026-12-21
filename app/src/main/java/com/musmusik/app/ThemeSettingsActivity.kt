package com.musmusik.app

import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

/**
 * Theme picker + custom theme editor.
 *
 * 50 built-in presets (10 categories × 5) plus unlimited user themes with
 * custom colors, highlights, button layout/positions/shapes and player look.
 */
class ThemeSettingsActivity : AppCompatActivity() {

    private lateinit var categorySpinner: Spinner
    private lateinit var themeSpinner: Spinner
    private lateinit var previewCard: LinearLayout
    private lateinit var previewTitle: TextView
    private lateinit var previewSubtitle: TextView
    private lateinit var previewHighlight: TextView
    private lateinit var applyButton: Button
    private lateinit var customList: LinearLayout
    private lateinit var root: LinearLayout

    private var categories: List<String> = emptyList()
    private var shownThemes: List<AppTheme> = emptyList()

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val scroll = ScrollView(this)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
        }
        scroll.addView(root)
        setContentView(scroll)
        applyScreenTheme()

        fun label(text: String, size: Float = 13f): TextView = TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(0xFFE0E0E0.toInt())
            setPadding(0, dp(14), 0, dp(4))
        }

        root.addView(TextView(this).apply {
            text = "Темы и оформление"
            textSize = 22f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(Color.WHITE)
        })
        root.addView(TextView(this).apply {
            text = "50 готовых тем (Природа, Музыка, Неон и ещё 7 категорий по 5 тем) + свои темы."
            textSize = 12f
            setTextColor(0xFF9E9E9E.toInt())
            setPadding(0, dp(6), 0, dp(4))
        })

        root.addView(label("Категория"))
        categorySpinner = Spinner(this).apply {
            background = ThemeUi.rounded(0xFF2C2C2E.toInt(), 10f)
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        root.addView(categorySpinner, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        root.addView(label("Тема"))
        themeSpinner = Spinner(this).apply {
            background = ThemeUi.rounded(0xFF2C2C2E.toInt(), 10f)
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        root.addView(themeSpinner, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        previewCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14) }
        }
        previewTitle = TextView(this).apply {
            text = "Название трека"
            textSize = 17f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        previewSubtitle = TextView(this).apply {
            text = "Исполнитель · 3:42"
            textSize = 13f
        }
        previewHighlight = TextView(this).apply {
            text = "▶ Сейчас играет — яркое выделение"
            textSize = 14f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, dp(10), 0, 0)
        }
        previewCard.addView(previewTitle)
        previewCard.addView(previewSubtitle)
        previewCard.addView(previewHighlight)
        root.addView(previewCard)

        applyButton = Button(this).apply {
            text = "ПРИМЕНИТЬ ТЕМУ"
            isAllCaps = false
            setOnClickListener { applySelected() }
        }
        root.addView(applyButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(14) })

        val createButton = Button(this).apply {
            text = "＋ Создать свою тему"
            isAllCaps = false
            setOnClickListener {
                val base = shownThemes.getOrNull(themeSpinner.selectedItemPosition)
                    ?: ThemeManager.current(this@ThemeSettingsActivity)
                openCustomEditor(base, null)
            }
        }
        root.addView(createButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })

        root.addView(label("Мои темы", 15f))
        customList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(customList)

        val back = Button(this).apply {
            text = "НАЗАД"
            setOnClickListener { finish() }
        }
        root.addView(back, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(18) })

        categories = ThemeCatalog.categories + ThemeCatalog.CUSTOM_CATEGORY
        val catAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, categories)
        catAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        categorySpinner.adapter = catAdapter
        categorySpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                populateThemes(categories.getOrElse(position) { categories.first() })
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        val active = ThemeManager.current(this)
        val activeCategoryIdx = categories.indexOf(active.category).takeIf { it >= 0 } ?: 0
        categorySpinner.setSelection(activeCategoryIdx)

        themeSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                shownThemes.getOrNull(position)?.let { updatePreview(it) }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        applyScreenTheme()
        refreshCustomList()
        populateThemes(categories[activeCategoryIdx], active.id)
    }

    private fun applyScreenTheme() {
        val theme = ThemeManager.current(this)
        root.background = ThemeUi.screenBackground(theme)
        if (::applyButton.isInitialized) {
            ThemeUi.styleTextButton(applyButton, theme, primary = true)
        }
    }

    override fun onResume() {
        super.onResume()
        applyScreenTheme()
    }

    private fun populateThemes(category: String, selectId: String? = null) {
        val list = if (category == ThemeCatalog.CUSTOM_CATEGORY) {
            ThemeManager.customThemes(this)
        } else {
            ThemeCatalog.inCategory(category)
        }
        shownThemes = list
        val names = if (list.isEmpty()) listOf("Нет тем — создайте свою") else list.map { it.name }
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, names)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        themeSpinner.adapter = adapter
        val target = selectId?.let { id -> list.indexOfFirst { it.id == id } }?.takeIf { it >= 0 } ?: 0
        if (list.isNotEmpty()) {
            themeSpinner.setSelection(target)
            updatePreview(list[target])
        }
        applyButton.isEnabled = list.isNotEmpty()
    }

    private fun updatePreview(theme: AppTheme) {
        previewCard.background = ThemeUi.rounded(theme.surface, 16f, theme.accent, 1.5f)
        previewCard.elevation = if (theme.glow) dp(6).toFloat() else 0f
        previewTitle.setTextColor(theme.textPrimary)
        previewSubtitle.setTextColor(theme.textSecondary)
        previewHighlight.setTextColor(theme.playing)
        ThemeUi.styleTextButton(applyButton, theme, primary = true)
        root.setBackgroundColor(theme.background)
        root.background = ThemeUi.screenBackground(theme)
    }

    private fun applySelected() {
        val theme = shownThemes.getOrNull(themeSpinner.selectedItemPosition) ?: return
        ThemeManager.setActive(this, theme.id)
        updatePreview(theme)
        Toast.makeText(this, "Тема «${theme.name}» применена", Toast.LENGTH_SHORT).show()
    }

    private fun refreshCustomList() {
        customList.removeAllViews()
        val custom = ThemeManager.customThemes(this)
        if (custom.isEmpty()) {
            customList.addView(TextView(this).apply {
                text = "Своих тем пока нет"
                textSize = 13f
                setTextColor(0xFF9E9E9E.toInt())
                setPadding(0, dp(6), 0, dp(6))
            })
            return
        }
        val theme = ThemeManager.current(this)
        for (item in custom) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, dp(6), 0, dp(6))
            }
            row.addView(TextView(this).apply {
                text = item.name
                textSize = 14f
                setTextColor(theme.textPrimary)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            fun small(text: String, onClick: () -> Unit): Button = Button(this).apply {
                this.text = text
                textSize = 11f
                isAllCaps = false
                minWidth = 0
                minimumWidth = 0
                setPadding(dp(8), dp(4), dp(8), dp(4))
                setOnClickListener { onClick() }
            }
            row.addView(small("▶") {
                ThemeManager.setActive(this, item.id)
                refreshCustomList()
                applyScreenTheme()
                Toast.makeText(this, "Тема «${item.name}» применена", Toast.LENGTH_SHORT).show()
            })
            row.addView(small("✎") {
                openCustomEditor(item, item)
            })
            row.addView(small("🗑") {
                AlertDialog.Builder(this)
                    .setTitle("Удалить тему «${item.name}»?")
                    .setPositiveButton("Удалить") { _, _ ->
                        ThemeManager.deleteCustom(this, item.id)
                        refreshCustomList()
                        applyScreenTheme()
                        populateThemes(ThemeCatalog.CUSTOM_CATEGORY)
                    }
                    .setNegativeButton("Отмена", null)
                    .show()
            })
            customList.addView(row)
        }
    }

    private fun openCustomEditor(base: AppTheme, existing: AppTheme?) {
        val theme = existing ?: base.copy(
            id = ThemeManager.nextCustomId(this),
            name = "${base.name} (моя)",
            category = ThemeCatalog.CUSTOM_CATEGORY,
            custom = true
        )
        val ctx = this
        val scroll = ScrollView(ctx)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        scroll.addView(box)

        fun editRow(label: String, value: String, numeric: Boolean = false): EditText {
            box.addView(TextView(ctx).apply {
                text = label
                textSize = 12f
                setTextColor(0xFFB0B0B0.toInt())
                setPadding(0, dp(8), 0, dp(2))
            })
            return EditText(ctx).apply {
                setText(value)
                textSize = 14f
                setTextColor(0xFFE8E8E8.toInt())
                setBackground(ThemeUi.rounded(0xFF2C2C2E.toInt(), 8f))
                setPadding(dp(10), dp(8), dp(10), dp(8))
                if (numeric) inputType = InputType.TYPE_CLASS_NUMBER else inputType = InputType.TYPE_CLASS_TEXT
                box.addView(this, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ))
            }
        }

        val nameField = editRow("Название темы", theme.name)
        val backgroundField = editRow("Фон (верх), #RRGGBB", toHex(theme.background))
        val backgroundEndField = editRow("Фон (низ), #RRGGBB", toHex(theme.backgroundEnd))
        val surfaceField = editRow("Поверхность карточек", toHex(theme.surface))
        val textPrimaryField = editRow("Основной текст", toHex(theme.textPrimary))
        val textSecondaryField = editRow("Второстепенный текст", toHex(theme.textSecondary))
        val accentField = editRow("Акцент / кнопки", toHex(theme.accent))
        val accent2Field = editRow("Дополнительный акцент", toHex(theme.accentSecondary))
        val playingField = editRow("Выделение играющего трека", toHex(theme.playing))
        val buttonBgField = editRow("Фон кнопок управления", toHex(theme.buttonBg))
        val buttonIconField = editRow("Цвет иконок кнопок", toHex(theme.buttonIcon))
        val playerBgField = editRow("Фон плеера (верх)", toHex(theme.playerBackground))
        val playerBg2Field = editRow("Фон плеера (низ)", toHex(theme.playerBackgroundEnd))

        fun spinnerRow(label: String, options: List<Pair<String, String>>, selected: String): Spinner {
            box.addView(TextView(ctx).apply {
                text = label
                textSize = 12f
                setTextColor(0xFFB0B0B0.toInt())
                setPadding(0, dp(10), 0, dp(2))
            })
            val sp = Spinner(ctx).apply {
                background = ThemeUi.rounded(0xFF2C2C2E.toInt(), 8f)
                adapter = ArrayAdapter(ctx, android.R.layout.simple_spinner_item, options.map { it.second }).also {
                    it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                }
                setSelection(options.indexOfFirst { it.first == selected }.coerceAtLeast(0))
            }
            box.addView(sp, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))
            return sp
        }

        val shapeSpinner = spinnerRow(
            "Форма кнопок",
            listOf(
                AppTheme.SHAPE_CIRCLE to "Круглые",
                AppTheme.SHAPE_ROUNDED to "Скруглённые",
                AppTheme.SHAPE_SQUARE to "Квадратные"
            ),
            theme.buttonShape
        )
        val alignSpinner = spinnerRow(
            "Расположение кнопок",
            listOf(
                AppTheme.ALIGN_START to "Слева",
                AppTheme.ALIGN_CENTER to "По центру",
                AppTheme.ALIGN_END to "Справа"
            ),
            theme.controlsAlign
        )
        val positionSpinner = spinnerRow(
            "Позиция блока управления",
            listOf(
                AppTheme.POSITION_TOP to "Сверху (над названием)",
                AppTheme.POSITION_BOTTOM to "Снизу (под названием)"
            ),
            theme.controlsPosition
        )
        val coverSpinner = spinnerRow(
            "Форма обложки",
            listOf(
                AppTheme.COVER_CIRCLE to "Круглая",
                AppTheme.COVER_ROUNDED to "Скруглённая",
                AppTheme.COVER_SQUARE to "Квадратная"
            ),
            theme.coverShape
        )
        val styleSpinner = spinnerRow(
            "Стиль плеера",
            listOf(
                AppTheme.STYLE_GRADIENT to "Градиент",
                AppTheme.STYLE_GLASS to "Стекло",
                AppTheme.STYLE_SOLID to "Однотонный"
            ),
            theme.playerStyle
        )

        fun check(label: String, checked: Boolean): CheckBox = CheckBox(ctx).apply {
            text = label
            textSize = 14f
            setTextColor(0xFFE0E0E0.toInt())
            isChecked = checked
            box.addView(this)
        }
        val glowCheck = check("Свечение / тень карточек и кнопок", theme.glow)
        val animateCheck = check("Анимация обложки при воспроизведении", theme.animate)
        val bigCoverCheck = check("Большая обложка в плеере", theme.bigCover)

        val shapeValues = listOf(AppTheme.SHAPE_CIRCLE, AppTheme.SHAPE_ROUNDED, AppTheme.SHAPE_SQUARE)
        val alignValues = listOf(AppTheme.ALIGN_START, AppTheme.ALIGN_CENTER, AppTheme.ALIGN_END)
        val positionValues = listOf(AppTheme.POSITION_TOP, AppTheme.POSITION_BOTTOM)
        val coverValues = listOf(AppTheme.COVER_CIRCLE, AppTheme.COVER_ROUNDED, AppTheme.COVER_SQUARE)
        val styleValues = listOf(AppTheme.STYLE_GRADIENT, AppTheme.STYLE_GLASS, AppTheme.STYLE_SOLID)

        val dialog = AlertDialog.Builder(ctx)
            .setTitle(if (existing == null) "Своя тема" else "Изменить тему")
            .setView(scroll)
            .setPositiveButton("Сохранить", null)
            .setNegativeButton("Отмена", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = nameField.text.toString().trim()
                if (name.isBlank()) {
                    Toast.makeText(ctx, "Введите название темы", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                fun colorOf(field: EditText, fallback: Int): Int =
                    parseColorHex(field.text.toString(), fallback)
                val saved = AppTheme(
                    id = theme.id,
                    name = name,
                    category = ThemeCatalog.CUSTOM_CATEGORY,
                    background = colorOf(backgroundField, theme.background),
                    backgroundEnd = colorOf(backgroundEndField, theme.backgroundEnd),
                    surface = colorOf(surfaceField, theme.surface),
                    textPrimary = colorOf(textPrimaryField, theme.textPrimary),
                    textSecondary = colorOf(textSecondaryField, theme.textSecondary),
                    accent = colorOf(accentField, theme.accent),
                    accentSecondary = colorOf(accent2Field, theme.accentSecondary),
                    playing = colorOf(playingField, theme.playing),
                    buttonBg = colorOf(buttonBgField, theme.buttonBg),
                    buttonIcon = colorOf(buttonIconField, theme.buttonIcon),
                    playerBackground = colorOf(playerBgField, theme.playerBackground),
                    playerBackgroundEnd = colorOf(playerBg2Field, theme.playerBackgroundEnd),
                    buttonShape = shapeValues.getOrElse(shapeSpinner.selectedItemPosition) { AppTheme.SHAPE_ROUNDED },
                    controlsAlign = alignValues.getOrElse(alignSpinner.selectedItemPosition) { AppTheme.ALIGN_CENTER },
                    controlsPosition = positionValues.getOrElse(positionSpinner.selectedItemPosition) { AppTheme.POSITION_BOTTOM },
                    coverShape = coverValues.getOrElse(coverSpinner.selectedItemPosition) { AppTheme.COVER_ROUNDED },
                    playerStyle = styleValues.getOrElse(styleSpinner.selectedItemPosition) { AppTheme.STYLE_GRADIENT },
                    glow = glowCheck.isChecked,
                    animate = animateCheck.isChecked,
                    bigCover = bigCoverCheck.isChecked,
                    custom = true
                )
                val stored = ThemeManager.saveCustom(ctx, saved)
                ThemeManager.setActive(ctx, stored.id)
                dialog.dismiss()
                Toast.makeText(ctx, "Тема сохранена и применена", Toast.LENGTH_SHORT).show()
                refreshCustomList()
                applyScreenTheme()
                val customIdx = categories.indexOf(ThemeCatalog.CUSTOM_CATEGORY)
                if (customIdx >= 0) categorySpinner.setSelection(customIdx)
                populateThemes(ThemeCatalog.CUSTOM_CATEGORY, stored.id)
            }
        }
        dialog.show()
    }
}
