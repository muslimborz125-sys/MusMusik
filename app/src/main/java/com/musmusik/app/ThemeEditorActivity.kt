package com.musmusik.app

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

/**
 * Visual custom theme editor.
 *
 * The main flow is point-and-tap: pick a background mood, an accent palette and
 * a few shape options, with live preview and sensible defaults. Exact hex
 * colors and button alignment stay available in a collapsed "advanced" block
 * for users who want full control.
 */
class ThemeEditorActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_THEME_JSON = "theme_json"
        const val EXTRA_EXISTING = "existing"
    }

    private lateinit var state: AppTheme
    private var existing = false

    private lateinit var scroll: ScrollView
    private lateinit var root: LinearLayout
    private lateinit var titleView: TextView
    private lateinit var subtitleView: TextView
    private lateinit var backButton: ImageButton
    private lateinit var saveTopButton: Button
    private lateinit var saveBottomButton: Button
    private lateinit var previewCard: LinearLayout
    private lateinit var previewLabel: TextView
    private lateinit var previewMode: TextView
    private lateinit var previewPlayer: LinearLayout
    private lateinit var previewCover: ImageView
    private lateinit var previewTitle: TextView
    private lateinit var previewSubtitle: TextView
    private lateinit var previewProgressFill: View
    private lateinit var previewProgressRest: View
    private lateinit var previewControlsRow: LinearLayout
    private lateinit var previewShuffle: ImageButton
    private lateinit var previewPlay: ImageButton
    private lateinit var previewNext: ImageButton
    private lateinit var nameField: EditText
    private lateinit var advancedToggle: TextView
    private lateinit var advancedContainer: LinearLayout

    private val accentLabels = mutableListOf<TextView>()
    private val secondaryLabels = mutableListOf<TextView>()
    private val stylers = mutableListOf<(AppTheme) -> Unit>()
    private val hexFields = LinkedHashMap<String, EditText>()
    private val backgroundTiles = mutableListOf<Pair<BackgroundSwatch, TextView>>()
    private val accentTiles = mutableListOf<Pair<AccentSwatch, TextView>>()
    private val toggleChips = mutableListOf<Pair<() -> Boolean, () -> Unit>>()
    private var toggleViews = mutableListOf<TextView>()
    private var advancedVisible = false
    private var selectedBackgroundId: String? = null
    private var selectedAccentId: String? = null
    private var syncingHex = false

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val fallback = ThemeManager.current(this)
        val raw = intent.getStringExtra(EXTRA_THEME_JSON)
        state = raw?.let { ThemeJson.fromJson(org.json.JSONObject(it)) } ?: fallback
        existing = intent.getBooleanExtra(EXTRA_EXISTING, false)
        if (state.category != ThemeCatalog.CUSTOM_CATEGORY) {
            state = state.copy(category = ThemeCatalog.CUSTOM_CATEGORY, custom = true)
        }
        selectedBackgroundId = bestBackgroundId(state)
        selectedAccentId = bestAccentId(state)

        buildLayout()
        applyStateTheme()
    }

    private fun bestBackgroundId(theme: AppTheme): String? =
        ThemeCustomization.backgrounds.minByOrNull { sw ->
            Math.abs(sw.background - theme.background) + Math.abs(sw.backgroundEnd - theme.backgroundEnd)
        }?.id

    private fun bestAccentId(theme: AppTheme): String? =
        ThemeCustomization.accents.minByOrNull { sw ->
            Math.abs(sw.accent - theme.accent) + Math.abs(sw.accentSecondary - theme.accentSecondary)
        }?.id

    private fun buildLayout() {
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
            setPadding(dp(12), 0, dp(8), 0)
        }
        titleView = TextView(this).apply {
            text = if (existing) "Изменить тему" else "Своя тема"
            textSize = 22f
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        subtitleView = TextView(this).apply {
            text = "Настрой внешний вид в пару касаний"
            textSize = 11.5f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        titleCol.addView(titleView)
        titleCol.addView(subtitleView)
        topRow.addView(titleCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        saveTopButton = Button(this).apply {
            text = "СОХРАНИТЬ"
            textSize = 10.5f
            isAllCaps = false
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(14), 0, dp(14), 0)
            setOnClickListener { saveTheme() }
        }
        topRow.addView(saveTopButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, dp(42)
        ))
        root.addView(topRow)

        // Live preview card.
        previewCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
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
            text = "ПРЕДПРОСМОТР"
            textSize = 10.5f
            setTypeface(typeface, Typeface.BOLD)
            letterSpacing = 0.14f
        }
        previewMode = TextView(this).apply {
            textSize = 10.5f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            gravity = Gravity.END
        }
        previewHead.addView(previewLabel, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        previewHead.addView(previewMode, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        previewCard.addView(previewHead)

        previewPlayer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        previewCard.addView(previewPlayer)

        val infoRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        previewCover = ImageView(this).apply {
            setImageResource(R.drawable.ic_music_note)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        infoRow.addView(previewCover, LinearLayout.LayoutParams(dp(66), dp(66)))
        val infoCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginStart = dp(12) }
        }
        previewTitle = TextView(this).apply {
            text = "Ночной плейлист"
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        previewSubtitle = TextView(this).apply {
            text = state.name
            textSize = 12f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        infoCol.addView(previewTitle)
        infoCol.addView(previewSubtitle)
        infoRow.addView(infoCol)
        previewPlayer.addView(infoRow)

        val progress = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(5)
            ).apply { topMargin = dp(12) }
        }
        previewProgressFill = View(this)
        previewProgressRest = View(this)
        progress.addView(previewProgressFill, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 3f))
        progress.addView(previewProgressRest, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 2f))
        previewPlayer.addView(progress)

        previewControlsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }
        previewShuffle = ImageButton(this).apply {
            setImageResource(R.drawable.ic_shuffle)
            contentDescription = "Перемешивание"
            setPadding(dp(11), dp(11), dp(11), dp(11))
        }
        previewControlsRow.addView(previewShuffle, LinearLayout.LayoutParams(dp(40), dp(40)))
        previewPlay = ImageButton(this).apply {
            setImageResource(R.drawable.ic_play)
            contentDescription = "Играть"
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }
        previewControlsRow.addView(previewPlay, LinearLayout.LayoutParams(dp(50), dp(50)).apply {
            marginStart = dp(8); marginEnd = dp(8)
        })
        previewNext = ImageButton(this).apply {
            setImageResource(R.drawable.ic_next)
            contentDescription = "Вперёд"
            setPadding(dp(11), dp(11), dp(11), dp(11))
        }
        previewControlsRow.addView(previewNext, LinearLayout.LayoutParams(dp(40), dp(40)))
        previewPlayer.addView(previewControlsRow)
        root.addView(previewCard)

        addSectionLabel("НАЗВАНИЕ ТЕМЫ", topMargin = 18)
        nameField = EditText(this).apply {
            setText(state.name)
            hint = "Например, «Мой неон»"
            inputType = InputType.TYPE_CLASS_TEXT
            maxLines = 1
            setSingleLine(true)
            textSize = 14.5f
        }
        root.addView(nameField, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(48)
        ).apply { topMargin = dp(6) })

        addSectionLabel("ФОН И НАСТРОЕНИЕ", topMargin = 20)
        val backgroundGrid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        root.addView(backgroundGrid)
        buildBackgroundTiles(backgroundGrid)

        addSectionLabel("АКЦЕНТ И НАСТРОЕНИЕ", topMargin = 20)
        val accentGrid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        root.addView(accentGrid)
        buildAccentTiles(accentGrid)

        addSectionLabel("ФОРМА И СТИЛЬ", topMargin = 20)
        addChoiceSection(
            root, "Форма кнопок",
            listOf(
                AppTheme.SHAPE_ROUNDED to "Скруглённые",
                AppTheme.SHAPE_CIRCLE to "Круглые",
                AppTheme.SHAPE_SQUARE to "Квадратные"
            ),
            { state.buttonShape },
            { value -> state = state.copy(buttonShape = value) }
        )
        addChoiceSection(
            root, "Форма обложки",
            listOf(
                AppTheme.COVER_ROUNDED to "Скруглённая",
                AppTheme.COVER_CIRCLE to "Круглая",
                AppTheme.COVER_SQUARE to "Квадратная"
            ),
            { state.coverShape },
            { value -> state = state.copy(coverShape = value) }
        )
        addChoiceSection(
            root, "Стиль плеера",
            listOf(
                AppTheme.STYLE_GRADIENT to "Градиент",
                AppTheme.STYLE_GLASS to "Стекло",
                AppTheme.STYLE_SOLID to "Однотонный"
            ),
            { state.playerStyle },
            { value -> state = state.copy(playerStyle = value) }
        )
        addChoiceSection(
            root, "Кнопки управления",
            listOf(
                AppTheme.POSITION_BOTTOM to "Снизу",
                AppTheme.POSITION_TOP to "Сверху"
            ),
            { state.controlsPosition },
            { value -> state = state.copy(controlsPosition = value) }
        )

        addSectionLabel("ЭФФЕКТЫ", topMargin = 20)
        val togglesRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(42)
            ).apply { topMargin = dp(8) }
        }
        root.addView(togglesRow)
        buildToggles(togglesRow)

        advancedToggle = TextView(this).apply {
            text = "ТОЧНЫЕ НАСТРОЙКИ  ▾"
            textSize = 11.5f
            setTypeface(typeface, Typeface.BOLD)
            letterSpacing = 0.06f
            gravity = Gravity.CENTER
            setOnClickListener {
                advancedVisible = !advancedVisible
                advancedContainer.visibility = if (advancedVisible) View.VISIBLE else View.GONE
                applyStateTheme()
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(44)
            ).apply { topMargin = dp(18) }
        }
        root.addView(advancedToggle)

        advancedContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        root.addView(advancedContainer)
        val advancedNote = TextView(this).apply {
            text = "Для продвинутых: точные цвета в формате #RRGGBB и выравнивание кнопок."
            textSize = 11.5f
            setPadding(0, dp(2), 0, dp(6))
        }
        secondaryLabels.add(advancedNote)
        advancedContainer.addView(advancedNote)
        addChoiceSection(
            advancedContainer, "Выравнивание кнопок",
            listOf(
                AppTheme.ALIGN_START to "Слева",
                AppTheme.ALIGN_CENTER to "По центру",
                AppTheme.ALIGN_END to "Справа"
            ),
            { state.controlsAlign },
            { value -> state = state.copy(controlsAlign = value) }
        )
        buildAdvancedFields(advancedContainer)

        saveBottomButton = Button(this).apply {
            text = "СОХРАНИТЬ И ПРИМЕНИТЬ"
            isAllCaps = false
            textSize = 13f
            setOnClickListener { saveTheme() }
        }
        root.addView(saveBottomButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(52)
        ).apply { topMargin = dp(18) })

        stylers.add { t ->
            previewSubtitle.text = nameField.text.toString().trim().ifBlank { t.name }
        }
        nameField.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                previewSubtitle.text = nameField.text.toString().trim().ifBlank { state.name }
            }
        })
    }

    private fun addSectionLabel(text: String, topMargin: Int = 16): TextView {
        val label = TextView(this).apply {
            this.text = text
            textSize = 11f
            setTypeface(typeface, Typeface.BOLD)
            letterSpacing = 0.14f
            setPadding(0, dp(topMargin), 0, 0)
        }
        accentLabels.add(label)
        root.addView(label)
        return label
    }

    private fun addSecondaryLabel(text: String, parent: LinearLayout, topMargin: Int = 8): TextView {
        val label = TextView(this).apply {
            this.text = text
            textSize = 11.5f
            setPadding(0, dp(topMargin), 0, dp(3))
        }
        secondaryLabels.add(label)
        parent.addView(label)
        return label
    }

    private fun buildBackgroundTiles(parent: LinearLayout) {
        val swatches = ThemeCustomization.backgrounds
        var i = 0
        while (i < swatches.size) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(58)
                ).apply { if (i > 0) topMargin = dp(8) }
            }
            for (j in 0..1) {
                val sw = swatches.getOrNull(i + j)
                if (sw != null) {
                    val tile = TextView(this).apply {
                        textSize = 12f
                        setTypeface(typeface, Typeface.BOLD)
                        gravity = Gravity.BOTTOM or Gravity.START
                        setPadding(dp(12), dp(8), dp(10), dp(8))
                        layoutParams = LinearLayout.LayoutParams(
                            0, LinearLayout.LayoutParams.MATCH_PARENT, 1f
                        ).apply { if (j > 0) marginStart = dp(8) }
                        setOnClickListener {
                            selectedBackgroundId = sw.id
                            state = ThemeCustomization.withBackground(state, sw)
                            applyStateTheme()
                        }
                    }
                    backgroundTiles.add(sw to tile)
                    row.addView(tile)
                } else {
                    row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f).apply { marginStart = dp(8) })
                }
            }
            parent.addView(row)
            i += 2
        }
        stylers.add { restyleBackgroundTiles(it) }
    }

    private fun restyleBackgroundTiles(display: AppTheme) {
        for ((sw, tile) in backgroundTiles) {
            val selected = sw.id == selectedBackgroundId
            tile.background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    ThemeUi.blend(sw.background, state.accent, 0.16f),
                    sw.backgroundEnd,
                    sw.surface
                )
            ).apply {
                cornerRadius = dp(16).toFloat()
                setStroke(
                    dp(if (selected) 2 else 1).coerceAtLeast(1),
                    if (selected) display.playing else ThemeUi.withAlpha(Color.WHITE, 38)
                )
            }
            tile.setTextColor(sw.textPrimary)
            tile.text = if (selected) "✓  ${sw.name}" else sw.name
        }
    }

    private fun buildAccentTiles(parent: LinearLayout) {
        val swatches = ThemeCustomization.accents
        var i = 0
        while (i < swatches.size) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(42)
                ).apply { if (i > 0) topMargin = dp(8) }
            }
            for (j in 0..2) {
                val sw = swatches.getOrNull(i + j)
                if (sw != null) {
                    val tile = TextView(this).apply {
                        textSize = 11f
                        setTypeface(typeface, Typeface.BOLD)
                        gravity = Gravity.CENTER
                        maxLines = 1
                        setPadding(dp(5), 0, dp(5), 0)
                        layoutParams = LinearLayout.LayoutParams(
                            0, LinearLayout.LayoutParams.MATCH_PARENT, 1f
                        ).apply { if (j > 0) marginStart = dp(8) }
                        setOnClickListener {
                            selectedAccentId = sw.id
                            state = ThemeCustomization.withAccent(state, sw)
                            applyStateTheme()
                        }
                    }
                    accentTiles.add(sw to tile)
                    row.addView(tile)
                } else {
                    row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f).apply { marginStart = dp(8) })
                }
            }
            parent.addView(row)
            i += 3
        }
        stylers.add { restyleAccentTiles(it) }
    }

    private fun restyleAccentTiles(display: AppTheme) {
        for ((sw, tile) in accentTiles) {
            val selected = sw.id == selectedAccentId
            tile.background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(sw.accent, sw.accentSecondary)
            ).apply {
                cornerRadius = dp(15).toFloat()
                setStroke(
                    dp(if (selected) 2 else 1).coerceAtLeast(1),
                    if (selected) Color.WHITE else ThemeUi.withAlpha(Color.WHITE, 45)
                )
            }
            tile.setTextColor(ThemeCustomization.contrastText(sw.accent))
            tile.text = if (selected) "✓ ${sw.name}" else sw.name
        }
    }

    private fun addChoiceSection(
        parent: LinearLayout,
        title: String,
        options: List<Pair<String, String>>,
        selectedProvider: () -> String,
        onSelect: (String) -> Unit
    ) {
        val label = TextView(this).apply {
            text = title
            textSize = 12.5f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(14), 0, 0)
        }
        accentLabels.add(label)
        parent.addView(label)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(40)
            ).apply { topMargin = dp(8) }
        }
        parent.addView(row)
        val views = LinkedHashMap<String, TextView>()
        options.forEachIndexed { index, (value, text) ->
            val chip = TextView(this).apply {
                textSize = 11f
                gravity = Gravity.CENTER
                maxLines = 1
                setPadding(dp(4), 0, dp(4), 0)
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.MATCH_PARENT, 1f
                ).apply { if (index > 0) marginStart = dp(8) }
                setOnClickListener {
                    onSelect(value)
                    applyStateTheme()
                }
            }
            views[value] = chip
            row.addView(chip)
        }
        stylers.add { t ->
            val selected = selectedProvider()
            for ((value, text) in options) {
                val chip = views[value] ?: continue
                ThemeUi.styleChip(chip, t, value == selected)
                chip.text = if (value == selected) "✓ $text" else text
            }
        }
    }

    private fun buildToggles(row: LinearLayout) {
        data class ToggleDef(
            val label: String,
            val getter: () -> Boolean,
            val setter: (Boolean) -> Unit
        )
        val defs = listOf(
            ToggleDef("Свечение", { state.glow }, { state = state.copy(glow = it) }),
            ToggleDef("Анимация", { state.animate }, { state = state.copy(animate = it) }),
            ToggleDef("Большая обложка", { state.bigCover }, { state = state.copy(bigCover = it) })
        )
        defs.forEachIndexed { index, def ->
            val chip = TextView(this).apply {
                textSize = 11f
                gravity = Gravity.CENTER
                maxLines = 1
                setPadding(dp(4), 0, dp(4), 0)
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.MATCH_PARENT, 1f
                ).apply { if (index > 0) marginStart = dp(8) }
                setOnClickListener {
                    def.setter(!def.getter())
                    applyStateTheme()
                }
            }
            toggleChips.add(def.getter to { def.setter(!def.getter()) })
            toggleViews.add(chip)
            row.addView(chip)
        }
        stylers.add { t ->
            defs.forEachIndexed { index, def ->
                val chip = toggleViews.getOrNull(index) ?: return@forEachIndexed
                val on = def.getter()
                ThemeUi.styleChip(chip, t, on)
                chip.text = if (on) "✓ ${def.label}" else def.label
            }
        }
    }

    private fun buildAdvancedFields(parent: LinearLayout) {
        val specs = listOf(
            "background" to "Фон (верх)",
            "backgroundEnd" to "Фон (низ)",
            "surface" to "Поверхность карточек",
            "textPrimary" to "Основной текст",
            "textSecondary" to "Второстепенный текст",
            "accent" to "Акцент",
            "accentSecondary" to "Дополнительный акцент",
            "playing" to "Цвет активного трека",
            "buttonBg" to "Фон кнопок",
            "buttonIcon" to "Цвет иконок кнопок",
            "playerBackground" to "Фон плеера (верх)",
            "playerBackgroundEnd" to "Фон плеера (низ)"
        )
        for ((key, label) in specs) {
            addSecondaryLabel(label, parent, topMargin = 9)
            val field = EditText(this).apply {
                textSize = 13f
                typeface = android.graphics.Typeface.MONOSPACE
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                maxLines = 1
                setSingleLine(true)
                hint = "#RRGGBB"
                setText(toHex(colorByKey(state, key)))
            }
            hexFields[key] = field
            field.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: android.text.Editable?) {
                    if (syncingHex) return
                    val raw = s?.toString()?.trim().orEmpty()
                    if (raw.matches(Regex("#[0-9a-fA-F]{6}"))) {
                        state = withColor(state, key, parseColorHex(raw, colorByKey(state, key)))
                    }
                }
            })
            stylers.add { t ->
                ThemeUi.styleInput(field, t)
                field.setPadding(dp(14), 0, dp(14), 0)
                field.gravity = Gravity.CENTER_VERTICAL
            }
            parent.addView(field, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(46)
            ).apply { topMargin = dp(4) })
        }
    }

    private fun colorByKey(theme: AppTheme, key: String): Int = when (key) {
        "background" -> theme.background
        "backgroundEnd" -> theme.backgroundEnd
        "surface" -> theme.surface
        "textPrimary" -> theme.textPrimary
        "textSecondary" -> theme.textSecondary
        "accent" -> theme.accent
        "accentSecondary" -> theme.accentSecondary
        "playing" -> theme.playing
        "buttonBg" -> theme.buttonBg
        "buttonIcon" -> theme.buttonIcon
        "playerBackground" -> theme.playerBackground
        "playerBackgroundEnd" -> theme.playerBackgroundEnd
        else -> theme.accent
    }

    private fun withColor(theme: AppTheme, key: String, color: Int): AppTheme = when (key) {
        "background" -> theme.copy(background = color)
        "backgroundEnd" -> theme.copy(backgroundEnd = color)
        "surface" -> theme.copy(surface = color)
        "textPrimary" -> theme.copy(textPrimary = color)
        "textSecondary" -> theme.copy(textSecondary = color)
        "accent" -> theme.copy(accent = color)
        "accentSecondary" -> theme.copy(accentSecondary = color)
        "playing" -> theme.copy(playing = color)
        "buttonBg" -> theme.copy(buttonBg = color)
        "buttonIcon" -> theme.copy(buttonIcon = color)
        "playerBackground" -> theme.copy(playerBackground = color)
        "playerBackgroundEnd" -> theme.copy(playerBackgroundEnd = color)
        else -> theme
    }

    private fun syncHexFields() {
        if (hexFields.isEmpty()) return
        syncingHex = true
        for ((key, field) in hexFields) {
            field.setText(toHex(colorByKey(state, key)))
        }
        syncingHex = false
    }

    private fun applyStateTheme() {
        val theme = state
        ThemeUi.applyWindow(this, theme)
        root.background = ThemeUi.screenBackground(theme)
        scroll.background = ThemeUi.screenBackground(theme)
        titleView.setTextColor(theme.textPrimary)
        subtitleView.setTextColor(theme.textSecondary)
        ThemeUi.styleIconButton(backButton, theme, false)
        ThemeUi.styleTextButton(saveTopButton, theme, true)
        ThemeUi.styleTextButton(saveBottomButton, theme, true)
        ThemeUi.styleInput(nameField, theme)
        nameField.setTextColor(theme.textPrimary)
        nameField.setHintTextColor(ThemeUi.withAlpha(theme.textSecondary, 180))
        nameField.setPadding(dp(14), 0, dp(14), 0)
        nameField.gravity = Gravity.CENTER_VERTICAL
        for (label in accentLabels) label.setTextColor(theme.accent)
        for (label in secondaryLabels) label.setTextColor(theme.textSecondary)
        ThemeUi.styleChip(advancedToggle, theme, advancedVisible)
        advancedToggle.text = if (advancedVisible) "ТОЧНЫЕ НАСТРОЙКИ  ▴" else "ТОЧНЫЕ НАСТРОЙКИ  ▾"
        for (styler in stylers) styler(theme)
        syncHexFields()
        updatePreview(theme)
    }

    private fun updatePreview(theme: AppTheme) {
        val bg = ThemeUi.playerBackground(theme).apply {
            cornerRadius = dp(26).toFloat()
            setStroke(dp(1).coerceAtLeast(1), ThemeUi.withAlpha(theme.accent, 125))
        }
        previewCard.background = bg
        previewCard.clipToOutline = true
        previewCard.elevation = if (theme.glow) dp(6).toFloat() else 0f
        previewLabel.setTextColor(theme.accent)
        previewMode.setTextColor(theme.textSecondary)
        previewMode.text = "${playerStyleName(theme.playerStyle)} · ${coverShapeName(theme.coverShape)}"
        previewTitle.setTextColor(theme.textPrimary)
        previewSubtitle.setTextColor(theme.textSecondary)
        val liveName = if (::nameField.isInitialized) {
            nameField.text?.toString()?.trim().orEmpty()
        } else ""
        previewSubtitle.text = liveName.ifBlank { state.name }

        previewCover.background = ThemeUi.primaryGradient(theme, 20f)
        previewCover.imageTintList = android.content.res.ColorStateList.valueOf(
            ThemeCustomization.contrastText(theme.accent)
        )
        previewCover.setPadding(dp(16), dp(16), dp(16), dp(16))
        previewCover.clipToOutline = true
        ThemeUi.applyCoverShape(previewCover, theme, 20f)

        previewProgressFill.background = ThemeUi.primaryGradient(theme, 100f)
        previewProgressRest.background = ThemeUi.rounded(
            ThemeUi.withAlpha(theme.textSecondary, 65), 100f
        )

        ThemeUi.styleIconButton(previewShuffle, theme, accentFill = false)
        ThemeUi.styleIconButton(previewPlay, theme, accentFill = true)
        ThemeUi.styleIconButton(previewNext, theme, accentFill = false)

        // Mirror the chosen controls position inside the mini player.
        if (previewControlsRow.parent != null) {
            previewPlayer.removeView(previewControlsRow)
        }
        if (theme.controlsPosition == AppTheme.POSITION_TOP) {
            previewPlayer.addView(previewControlsRow, 0.coerceAtMost(previewPlayer.childCount))
        } else {
            previewPlayer.addView(previewControlsRow)
        }
        previewControlsRow.gravity = when (theme.controlsAlign) {
            AppTheme.ALIGN_START -> Gravity.START or Gravity.CENTER_VERTICAL
            AppTheme.ALIGN_END -> Gravity.END or Gravity.CENTER_VERTICAL
            else -> Gravity.CENTER
        }
    }

    private fun playerStyleName(style: String): String = when (style) {
        AppTheme.STYLE_GLASS -> "Стекло"
        AppTheme.STYLE_SOLID -> "Однотонный"
        else -> "Градиент"
    }

    private fun coverShapeName(shape: String): String = when (shape) {
        AppTheme.COVER_CIRCLE -> "круглая обложка"
        AppTheme.COVER_SQUARE -> "квадратная обложка"
        else -> "скруглённая обложка"
    }

    private fun saveTheme() {
        if (syncingHex) return
        val name = nameField.text.toString().trim().ifBlank { "Моя тема" }
        fun color(key: String): Int = parseColorHex(
            hexFields[key]?.text?.toString().orEmpty(),
            colorByKey(state, key)
        )
        val saved = state.copy(
            name = name,
            category = ThemeCatalog.CUSTOM_CATEGORY,
            background = color("background"),
            backgroundEnd = color("backgroundEnd"),
            surface = color("surface"),
            textPrimary = color("textPrimary"),
            textSecondary = color("textSecondary"),
            accent = color("accent"),
            accentSecondary = color("accentSecondary"),
            playing = color("playing"),
            buttonBg = color("buttonBg"),
            buttonIcon = color("buttonIcon"),
            playerBackground = color("playerBackground"),
            playerBackgroundEnd = color("playerBackgroundEnd"),
            custom = true
        )
        val stored = ThemeManager.saveCustom(this, saved)
        ThemeManager.setActive(this, stored.id)
        Toast.makeText(this, "Тема «${stored.name}» сохранена и применена", Toast.LENGTH_SHORT).show()
        finish()
    }
}
