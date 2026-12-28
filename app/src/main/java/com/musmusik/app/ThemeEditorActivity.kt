package com.musmusik.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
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
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat

/**
 * Full custom theme editor with instant live preview. Every visual aspect of
 * the theme can be edited here: palette, background art/texture/image,
 * player composition, cover treatment, progress bar, visualizer, animation,
 * cards, typography, corner geometry and density.
 */
class ThemeEditorActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_THEME_JSON = "theme_json"
        const val EXTRA_EXISTING = "theme_existing"
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }

    private lateinit var backgroundView: BackgroundView
    private lateinit var headerTitle: TextView
    private lateinit var headerSubtitle: TextView
    private lateinit var backButton: ImageButton
    private lateinit var saveButton: Button
    private lateinit var previewCard: LinearLayout
    private lateinit var previewView: ThemePreviewView
    private lateinit var previewMeta: TextView
    private lateinit var scroll: ScrollView
    private lateinit var content: LinearLayout
    private lateinit var nameInput: EditText
    private lateinit var imageUriInput: EditText

    private var theme: AppTheme = defaultTheme()
    private var original: AppTheme = defaultTheme()
    private var existing = false
    private var suppress = false
    private var advanced = false
    private val refreshers = ArrayList<() -> Unit>()
    private val seekUpdaters = ArrayList<() -> Unit>()
    private val colorRows = ArrayList<Triple<String, View, TextView>>()

    private val imagePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {
            }
            updateTheme(theme.copy(imageUri = uri.toString(), imageBlur = maxOf(theme.imageBlur, 6f)))
            imageUriInput.setText(uri.toString())
            Toast.makeText(this, "Фон из изображения применён", Toast.LENGTH_SHORT).show()
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("studioDraft", theme.toJson().toString())
        outState.putBoolean("advanced", advanced)
        outState.putString("studioOriginal", original.toJson().toString())
        super.onSaveInstanceState(outState)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val json = intent.getStringExtra(EXTRA_THEME_JSON)
        val parsed = if (json != null) ThemeJson.fromJson(org.json.JSONObject(json)) else null
        theme = parsed ?: defaultTheme().copy(
            id = ThemeManager.nextCustomId(this),
            name = "Моя тема",
            category = ThemeCatalog.CUSTOM_CATEGORY,
            custom = true
        )
        original = theme
        savedInstanceState?.getString("studioOriginal")?.let { raw ->
            ThemeJson.fromJson(org.json.JSONObject(raw))?.let { original = it }
        }
        savedInstanceState?.getString("studioDraft")?.let { raw ->
            ThemeJson.fromJson(org.json.JSONObject(raw))?.let { theme = it }
        }
        existing = intent.getBooleanExtra(EXTRA_EXISTING, false) ||
            ThemeManager.customThemes(this).any { it.id == theme.id }

        advanced = savedInstanceState?.getBoolean("advanced") ?: false
        buildRoot()
        buildContent()
        refreshControls()
        applyChrome(theme)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = confirmExit()
        })
    }

    private fun buildRoot() {
        val frame = FrameLayout(this)
        backgroundView = BackgroundView(this)
        frame.addView(backgroundView, FrameLayout.LayoutParams(MATCH, MATCH))

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), 0)
            setBackgroundColor(Color.TRANSPARENT)
        }
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        backButton = PlayerButton(this).apply {
            setImageResource(R.drawable.ic_arrow_back)
            contentDescription = "Назад"
            setOnClickListener { confirmExit() }
        }
        topBar.addView(backButton, LinearLayout.LayoutParams(dp(48), dp(48)))
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), 0, 0, 0)
        }
        headerTitle = TextView(this).apply {
            text = "Редактор темы"
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
        }
        headerSubtitle = TextView(this).apply {
            text = "Предпросмотр · нажмите для примерки"
            textSize = 12f
        }
        titleCol.addView(headerTitle)
        titleCol.addView(headerSubtitle)
        topBar.addView(titleCol, LinearLayout.LayoutParams(0, WRAP, 1f))
        saveButton = Button(this).apply {
            text = "Сохранить"
            isAllCaps = false
            textSize = 13f
            setOnClickListener { saveTheme(finishAfter = false) }
        }
        topBar.addView(saveButton, LinearLayout.LayoutParams(WRAP, WRAP))
        column.addView(topBar)

        previewCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) }
        }
        previewView = ThemePreviewView(this).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH, dp((resources.configuration.screenHeightDp / 5).coerceIn(90, 194)))
            setSeedText("Midnight Drive")
            contentDescription = "Открыть плеер с текущим оформлением"
            setOnClickListener {
                startActivity(android.content.Intent(this@ThemeEditorActivity, MainActivity::class.java)
                    .putExtra(MainActivity.EXTRA_DRAFT, theme.toJson().toString()))
            }
        }
        previewCard.addView(previewView)
        previewMeta = TextView(this).apply {
            textSize = 12f
            setPadding(dp(4), dp(6), dp(4), 0)
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        previewCard.addView(previewMeta)
        column.addView(previewCard)

        scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_NEVER
            setBackgroundColor(Color.TRANSPARENT)
            layoutParams = LinearLayout.LayoutParams(MATCH, 0, 1f).apply { topMargin = dp(8) }
        }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(0), dp(2), dp(0), dp(30))
        }
        scroll.addView(content, FrameLayout.LayoutParams(MATCH, WRAP))
        column.addView(scroll)
        frame.addView(column, FrameLayout.LayoutParams(MATCH, MATCH))
        setContentView(frame)
    }

    // ───────────────────────── section builders ─────────────────────────

    private fun sectionTitle(text: String, top: Int = 16): TextView {
        val tv = TextView(this).apply {
            this.text = text
            textSize = 16f
            letterSpacing = 0f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(4), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(top) }
            tag = "sectionTitle"
        }
        content.addView(tv)
        return tv
    }

    private fun sectionCard(): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(6) }
            tag = "sectionCard"
        }
        content.addView(card)
        return card
    }

    private fun labelText(t: String, size: Float = 14f): TextView = TextView(this).apply {
        text = t
        textSize = size
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
    }

    private fun addChoiceRow(parent: LinearLayout, title: String, options: List<Pair<String, String>>,
                             getter: (AppTheme) -> String, setter: (AppTheme, String) -> AppTheme) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(58)
            setPadding(dp(4), dp(9), dp(4), dp(9))
            setOnClickListener {
                val checked = ThemeChoices.indexOf(options, getter(theme))
                StudioPicker.show(this@ThemeEditorActivity, title, StudioPicker.key(options),
                    options.map { it.second }, checked, sample = { i -> setter(theme, options[i].first) }) { which ->
                    val next = setter(theme, options[which].first)
                    if (next.imageUri != theme.imageUri) imageUriInput.setText(next.imageUri)
                    updateTheme(next)
                }
            }
        }
        val titleView = labelText(title).apply { maxLines = 2 }
        val valueView = TextView(this).apply {
            textSize = 12.5f
            gravity = Gravity.START
            maxLines = 3
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        val key = StudioPicker.key(options)
        if (key in listOf("controlFinish","visualizer","progressStyle","coverStyle")) {
            val sample = ThemePreviewView(this).apply {
                component = key
                contentDescription = "Демо · $title"
            }
            row.addView(sample,LinearLayout.LayoutParams(dp(72),dp(48)).apply { marginEnd=dp(8) })
            refreshers.add { sample.setTheme(theme) }
        }
        val description = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        description.addView(titleView, LinearLayout.LayoutParams(MATCH, WRAP))
        description.addView(valueView, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(3) })
        row.addView(description, LinearLayout.LayoutParams(0, WRAP, 1f))
        parent.addView(row)
        refreshers.add {
            row.background = ScreenChrome.touch(theme.surface, theme, 10f)
            titleView.setTextColor(ThemeUi.readable(theme.textPrimary, theme.surface))
            valueView.setTextColor(ThemeUi.readable(theme.accent,theme.surface))
            val changed = getter(theme) != getter(original)
            valueView.text = (if (changed) "● " else "") + ThemeChoices.label(options, getter(theme)) + "  ›"
        }
    }

    private fun addSliderRow(parent: LinearLayout, title: String, max: Int, getter: (AppTheme) -> Int,
                             setter: (AppTheme, Int) -> AppTheme, format: (Int) -> String) {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(2), dp(8), dp(2), dp(4))
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleView = labelText(title)
        val valueView = TextView(this).apply { textSize = 12f }
        head.addView(titleView, LinearLayout.LayoutParams(0, WRAP, 1f))
        head.addView(valueView)
        col.addView(head)
        val seek = SeekBar(this).apply { this.max = max }
        col.addView(seek, LinearLayout.LayoutParams(MATCH, dp(48)))
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser && !suppress) {
                    theme = setter(theme, progress)
                    valueView.text = format(progress)
                    previewView.setTheme(theme)
                }
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {
                updateTheme(theme)
                if (title == "Скорость переходов" || title == "Амплитуда движения") Motion.animateIn(previewView, theme)
            }
        })
        parent.addView(col)
        refreshers.add {
            titleView.setTextColor(theme.textPrimary)
            valueView.setTextColor(theme.textSecondary)
            val v = getter(theme)
            valueView.text = format(v)
            if (seek.progress != v) seek.progress = v
            ThemeUi.styleSeekBar(seek, theme)
        }
    }

    private fun addToggleRow(parent: LinearLayout, title: String, getter: (AppTheme) -> Boolean,
                             setter: (AppTheme, Boolean) -> AppTheme) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(6), dp(2), dp(6))
        }
        val titleView = labelText(title)
        row.addView(titleView, LinearLayout.LayoutParams(0, WRAP, 1f))
        val sw = SwitchCompat(this)
        sw.setOnCheckedChangeListener { _, checked ->
            if (!suppress && getter(theme) != checked) updateTheme(setter(theme, checked))
        }
        row.addView(sw, LinearLayout.LayoutParams(WRAP, WRAP))
        parent.addView(row)
        refreshers.add {
            titleView.setTextColor(theme.textPrimary)
            sw.isChecked = getter(theme)
            sw.tintSwitch(theme)
        }
    }

    private fun divider(parent: LinearLayout) {
        val v = View(this)
        parent.addView(v, LinearLayout.LayoutParams(MATCH, dp(1)).apply { topMargin = dp(2); bottomMargin = dp(2) })
        refreshers.add { v.setBackgroundColor(ThemeUi.withAlpha(theme.textSecondary, 30)) }
    }

    // ───────────────────────── content ─────────────────────────

    private fun buildContent() {
        // Name
        sectionTitle("НАЗВАНИЕ", 8)
        val nameCard = sectionCard()
        nameInput = EditText(this).apply {
            hint = "Название темы"
            textSize = 14f
            setSingleLine()
            setPadding(dp(12), 0, dp(12), 0)
            setText(theme.name)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    if (!suppress) {
                        theme = theme.copy(name = s?.toString().orEmpty())
                        refreshChromeOnly()
                    }
                }
            })
        }
        nameCard.addView(nameInput, LinearLayout.LayoutParams(MATCH, dp(48)))
        refreshers.add {
            ThemeUi.styleInput(nameInput, theme)
            if (!nameInput.hasFocus() && nameInput.text.toString() != theme.name) nameInput.setText(theme.name)
        }

        // Colors
        sectionTitle("БЫСТРАЯ НАСТРОЙКА")
        val quick = sectionCard()
        quick.addView(labelText("Акцент").also { label -> refreshers.add { label.setTextColor(theme.textPrimary) } })
        addPaletteRow(quick, ThemeCustomization.accents.map { Triple(it.id, it.name, it.accent) }) { id ->
            val a = ThemeCustomization.accents.firstOrNull { it.id == id } ?: return@addPaletteRow
            updateTheme(ThemeCustomization.withAccent(theme, a))
        }
        quick.addView(labelText("Фон").also { label -> refreshers.add { label.setTextColor(theme.textPrimary) } })
        addPaletteRow(quick, ThemeCustomization.backgrounds.map { Triple(it.id, it.name, it.background) }) { id ->
            val b = ThemeCustomization.backgrounds.firstOrNull { it.id == id } ?: return@addPaletteRow
            updateTheme(ThemeCustomization.withBackground(theme, b))
        }
        addChoiceRow(quick, "Макет плеера", ThemeChoices.playerLayouts, { it.playerLayout }) { t, v -> t.copy(playerLayout = v) }
        addSliderRow(quick, "Амплитуда движения", 150, { it.motionIntensity },
            { t, v -> t.copy(motionIntensity = v) }, { "$it%" })

        addChoiceRow(quick, "Стиль обложки", ThemeChoices.coverStyles, { it.coverStyle }) { t, v -> t.copy(coverStyle = v) }
        addChoiceRow(quick, "Визуализатор", ThemeChoices.visualizers, { it.visualizer }) { t, v -> t.copy(visualizer = v) }
        addChoiceRow(quick, "Стиль прогресс-бара", ThemeChoices.progressStyles, { it.progressStyle }) { t, v -> t.copy(progressStyle = v) }
        addChoiceRow(quick, "Материал кнопок", ThemeChoices.finishes, { it.controlFinish }) { t, v -> t.copy(controlFinish = v) }
        val toggle = Button(this).apply {
            isAllCaps = false
            minHeight = dp(48)
        }
        content.addView(toggle, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(12) })
        val firstDetail = content.childCount
        sectionTitle("ТОЧНЫЕ ЦВЕТА")
        val colorCard = sectionCard()
        data class ColorDef(
            val key: String,
            val title: String,
            val getter: (AppTheme) -> Int,
            val setter: (AppTheme, Int) -> AppTheme
        )
        val colorDefs = listOf(
            ColorDef("accent", "Акцент", { t: AppTheme -> t.accent }, { t: AppTheme, c: Int -> t.copy(accent = c, buttonBg = c, buttonIcon = ThemeCustomization.contrastText(c)) }),
            ColorDef("accentSecondary", "Вторичный акцент", { t: AppTheme -> t.accentSecondary }, { t: AppTheme, c: Int -> t.copy(accentSecondary = c) }),
            ColorDef("playing", "Активный / прогресс", { t: AppTheme -> t.playing }, { t: AppTheme, c: Int -> t.copy(playing = c) }),
            ColorDef("textPrimary", "Основной текст", { t: AppTheme -> t.textPrimary }, { t: AppTheme, c: Int -> t.copy(textPrimary = c) }),
            ColorDef("textSecondary", "Неактивный текст", { t: AppTheme -> t.textSecondary }, { t: AppTheme, c: Int -> t.copy(textSecondary = c) }),
            ColorDef("background", "Фон (верх)", { t: AppTheme -> t.background }, { t: AppTheme, c: Int -> t.copy(background = c, playerBackground = c) }),
            ColorDef("backgroundEnd", "Фон (низ)", { t: AppTheme -> t.backgroundEnd }, { t: AppTheme, c: Int -> t.copy(backgroundEnd = c, playerBackgroundEnd = c) }),
            ColorDef("surface", "Поверхность карточек", { t: AppTheme -> t.surface }, { t: AppTheme, c: Int -> t.copy(surface = c) }),
            ColorDef("buttonBg", "Кнопка", { t: AppTheme -> t.buttonBg }, { t: AppTheme, c: Int -> t.copy(buttonBg = c) }),
            ColorDef("buttonIcon", "Иконка кнопки", { t: AppTheme -> t.buttonIcon }, { t: AppTheme, c: Int -> t.copy(buttonIcon = c) })
        )
        for ((key, title, getter, setter) in colorDefs) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(2), dp(7), dp(2), dp(7))
                setOnClickListener { showColorPicker(title, getter(theme)) { color -> updateTheme(setter(theme, color)) } }
            }
            val titleView = labelText(title)
            val hex = TextView(this).apply { textSize = 11.5f; setPadding(0, 0, dp(8), 0) }
            val swatch = View(this)
            row.addView(titleView, LinearLayout.LayoutParams(0, WRAP, 1f))
            row.addView(hex, LinearLayout.LayoutParams(WRAP, WRAP))
            row.addView(swatch, LinearLayout.LayoutParams(dp(28), dp(28)))
            colorCard.addView(row)
            colorRows.add(Triple(key, swatch, hex))
            refreshers.add {
                titleView.setTextColor(theme.textPrimary)
                hex.setTextColor(theme.textSecondary)
                val c = getter(theme)
                hex.text = toHex(c)
                swatch.background = ThemeUi.rounded(c, 8f)
            }
        }

        // Background
        sectionTitle("ФОН И АТМОСФЕРА")
        val bgCard = sectionCard()
        addChoiceRow(bgCard, "Фоновый рисунок", ThemeChoices.backgrounds, { it.backgroundStyle }) { t, v -> t.copy(backgroundStyle = v, imageUri = "") }
        addChoiceRow(bgCard, "Текстура", ThemeChoices.textures, { it.texture }) { t, v -> t.copy(texture = v) }
        addSliderRow(bgCard, "Выраженность текстуры", 180, { it.textureStrength },
            { t, v -> t.copy(textureStrength = v) }, { "$it%" })
        addChoiceRow(bgCard, "Декор", ThemeChoices.decorations, { it.decoration }) { t, v -> t.copy(decoration = v, showDecorations = true, showParticles = t.showParticles || v in listOf("stars", "rain", "petals")) }
        addSliderRow(bgCard, "Затемнение фона", 100, { (it.darken * 100).toInt().coerceIn(0, 100) },
            { t, v -> t.copy(darken = v / 100f) }, { "$it%" })
        addSliderRow(bgCard, "Непрозрачность рисунка", 100, { it.imageOpacity },
            { t, v -> t.copy(imageOpacity = v) }, { "$it%" })
        addSliderRow(bgCard, "Размытие фото", 40, { it.imageBlur.toInt().coerceIn(0, 40) },
            { t, v -> t.copy(imageBlur = v.toFloat()) }, { "$it px" })

        val uriCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(2), dp(6), dp(2), dp(4))
        }
        val uriLabel = labelText("Своё изображение / фото", 12f)
        uriCol.addView(uriLabel)
        imageUriInput = EditText(this).apply {
            hint = "Путь или content:// URI"
            textSize = 12f
            setSingleLine()
            setText(theme.imageUri)
            setPadding(dp(10), 0, dp(10), 0)
        }
        uriCol.addView(imageUriInput, LinearLayout.LayoutParams(MATCH, dp(48)).apply { topMargin = dp(6) })
        val uriButtons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(6) }
        }
        val pickBtn = Button(this).apply {
            text = "Выбрать фото"
            isAllCaps = false
            textSize = 11.5f
            setOnClickListener { imagePicker.launch(arrayOf("image/*")) }
        }
        val applyUriBtn = Button(this).apply {
            text = "Применить URI"
            isAllCaps = false
            textSize = 11.5f
            setOnClickListener {
                val raw = imageUriInput.text.toString().trim()
                updateTheme(theme.copy(imageUri = raw, imageBlur = if (raw.isBlank()) 0f else maxOf(theme.imageBlur, 4f)))
                Toast.makeText(this@ThemeEditorActivity,
                    if (raw.isBlank()) "Фото убрано" else "Фото фона применено", Toast.LENGTH_SHORT).show()
            }
        }
        val clearBtn = Button(this).apply {
            text = "Убрать"
            isAllCaps = false
            textSize = 11.5f
            setOnClickListener {
                imageUriInput.setText("")
                updateTheme(theme.copy(imageUri = "", imageBlur = 0f))
            }
        }
        uriButtons.addView(pickBtn, LinearLayout.LayoutParams(0, dp(48), 1f))
        uriButtons.addView(applyUriBtn, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(6) })
        uriButtons.addView(clearBtn, LinearLayout.LayoutParams(dp(78), dp(48)).apply { marginStart = dp(6) })
        uriCol.addView(uriButtons)
        bgCard.addView(uriCol)
        refreshers.add {
            uriLabel.setTextColor(theme.textPrimary)
            ThemeUi.styleInput(imageUriInput, theme)
            ScreenChrome.action(pickBtn, theme, false)
            ScreenChrome.action(applyUriBtn, theme, false)
            ScreenChrome.action(clearBtn, theme, false)
        }
        divider(bgCard)
        addToggleRow(bgCard, "Показывать декор", { it.showDecorations }) { t, v -> t.copy(showDecorations = v) }
        addToggleRow(bgCard, "Частицы и атмосфера", { it.showParticles }) { t, v -> t.copy(showParticles = v) }

        // Player & components
        sectionTitle("ПЛЕЕР И КОМПОНЕНТЫ")
        val playerCard = sectionCard()

        addChoiceRow(playerCard, "Размер обложки", ThemeChoices.coverSizes, { it.coverSize }) { t, v -> t.copy(coverSize = v) }
        addSliderRow(playerCard, "Масштаб обложки", 70, { it.coverScale - 65 },
            { t, v -> t.copy(coverScale = v + 65) }, { "${it + 65}%" })
        addSliderRow(playerCard, "Чувствительность", 165, { it.signalGain - 35 },
            { t, v -> t.copy(signalGain = v + 35) }, { "${it + 35}%" })
        addSliderRow(playerCard, "Масштаб визуализации", 55, { it.visualizerScale - 60 },
            { t, v -> t.copy(visualizerScale = v + 60) }, { "${it + 60}%" })
        addSliderRow(playerCard, "Непрозрачность визуализации", 90, { it.visualizerOpacity - 10 },
            { t, v -> t.copy(visualizerOpacity = v + 10) }, { "${it + 10}%" })
        addChoiceRow(playerCard, "Анимация", ThemeChoices.animations, { it.animationStyle }) { t, v -> t.copy(animationStyle = v) }
        addChoiceRow(playerCard, "Стиль карточек", ThemeChoices.cards, { it.cardStyle }) { t, v -> t.copy(cardStyle = v) }
        addChoiceRow(playerCard, "Типографика", ThemeChoices.typography, { it.typography }) { t, v -> t.copy(typography = v) }
        addChoiceRow(playerCard, "Форма кнопок", ThemeChoices.buttonShapes, { it.buttonShape }) { t, v -> t.copy(buttonShape = v) }
        addChoiceRow(playerCard, "Выравнивание управления", ThemeChoices.aligns, { it.controlsAlign }) { t, v -> t.copy(controlsAlign = v) }
        addChoiceRow(playerCard, "Плотность", ThemeChoices.densities, { it.density }) { t, v -> t.copy(density = v) }
        addChoiceRow(playerCard, "Панель управления", ThemeChoices.positions, { it.controlsPosition }) { t, v -> t.copy(controlsPosition = v) }
        addChoiceRow(playerCard, "Мини-плеер", ThemeChoices.miniStyles, { it.miniStyle }) { t, v -> t.copy(miniStyle = v) }
        addChoiceRow(playerCard, "Макет библиотеки", ThemeChoices.libraryLayouts, { it.libraryLayout }) { t, v -> t.copy(libraryLayout = v) }
        addSliderRow(playerCard, "Скругление углов", 140, { ((it.cornerScale - 0.2f) * 100).toInt().coerceIn(0, 140) },
            { t, v -> t.copy(cornerScale = 0.2f + v / 100f) }, { String.format(java.util.Locale.US, "%.2f×", 0.2f + it / 100f) })
        divider(playerCard)
        addToggleRow(playerCard, "Свечение и тени", { it.glow }) { t, v -> t.copy(glow = v) }
        addToggleRow(playerCard, "Анимации включены", { it.animate }) { t, v -> t.copy(animate = v) }
        addSliderRow(playerCard, "Скорость переходов", 150, { it.motionSpeed - 50 },
            { t, v -> t.copy(motionSpeed = v + 50) }, { (it + 50).toString() + "%" })
        addToggleRow(playerCard, "Динамические цвета из обложки", { it.dynamicCover }) { t, v -> t.copy(dynamicCover = v) }

        val endDetail = content.childCount
        val groups = (firstDetail until endDetail step 2).map { index ->
            val heading = content.getChildAt(index) as TextView
            val panel = content.getChildAt(index+1)
            val label = heading.text.toString()
            heading.minHeight = dp(48)
            heading.gravity = Gravity.CENTER_VERTICAL
            fun reveal(open: Boolean) {
                heading.isSelected = open
                heading.text = (if (open) "−   " else "＋   ") + label
                panel.visibility = if (advanced && open) View.VISIBLE else View.GONE
            }
            reveal(false)
            heading.setOnClickListener { reveal(!heading.isSelected) }
            heading to panel
        }
        fun expand(show: Boolean) {
            advanced = show
            toggle.text = if (show) "Свернуть подробные настройки" else "Подробнее · цвета, эффекты и медиатека"
            toggle.isSelected = show
            for ((heading,panel) in groups) {
                heading.visibility = if (show) View.VISIBLE else View.GONE
                panel.visibility = if (show && heading.isSelected) View.VISIBLE else View.GONE
            }
        }
        toggle.setOnClickListener { expand(!advanced) }
        refreshers.add { ScreenChrome.action(toggle, theme, false) }
        expand(advanced)

        // Actions
        sectionTitle("ДЕЙСТВИЯ")
        val actionsCard = sectionCard()
        fun actionButton(text: String, primary: Boolean, click: () -> Unit): Button {
            val b = Button(this).apply {
                this.text = text
                minHeight = dp(48)
                isAllCaps = false
                textSize = 12f
                setOnClickListener { click() }
            }
            refreshers.add { ScreenChrome.action(b, theme, primary) }
            return b
        }
        fun actionRow(vararg views: Button) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(6) }
            }
            for ((i, v) in views.withIndex()) {
                row.addView(v, LinearLayout.LayoutParams(0, WRAP, 1f).apply { if (i > 0) marginStart = dp(6) })
            }
            actionsCard.addView(row)
        }
        actionRow(
            actionButton("Сохранить и применить", true) { saveTheme(finishAfter = false) },
            actionButton("Дублировать", false) { duplicateCurrent() }
        )
        actionRow(
            actionButton("Сбросить изменения", false) { resetChanges() },
            actionButton("К стандартной", false) { confirmResetDefault() }
        )
        actionRow(
            actionButton("Экспорт JSON", false) { showExportDialog() },
            actionButton("Импорт JSON", false) { showImportDialog() }
        )
        actionRow(actionButton("Удалить тему", false) { confirmDelete() })
    }

    private fun addPaletteRow(
        parent: LinearLayout,
        swatches: List<Triple<String, String, Int>>,
        onPick: (String) -> Unit
    ) {
        val scrollH = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(4); bottomMargin = dp(4) }
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val swatchViews = ArrayList<Pair<View, Int>>()
        for ((id, name, color) in swatches) {
            val sw = View(this).apply {
                background = ThemeUi.circle(color, ThemeUi.withAlpha(0xFFFFFFFF.toInt(), 120), 1.2f)
                layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(8) }
                contentDescription = name
                setOnClickListener { onPick(id) }
            }
            row.addView(sw)
            swatchViews.add(sw to color)
        }
        scrollH.addView(row)
        parent.addView(scrollH)
        refreshers.add {
            for ((v, color) in swatchViews) {
                val selected = color == theme.accent || color == theme.background
                v.isSelected = selected
                v.background = ThemeUi.circle(
                    color,
                    ThemeUi.withAlpha(
                        if (selected) theme.textPrimary else 0xFFFFFFFF.toInt(),
                        if (selected) 235 else 120
                    ),
                    if (selected) 3f else 1.2f
                )
            }
        }
    }

    // ───────────────────────── state ─────────────────────────

    private fun updateTheme(newTheme: AppTheme) {
        theme = newTheme
        previewView.setTheme(theme)
        applyChrome(theme)
        refreshControls()
    }

    private fun refreshControls() {
        suppress = true
        previewView.setTheme(theme)
        previewView.demo(true)
        previewMeta.text = "${theme.name} · ${ThemeCatalog.CUSTOM_CATEGORY} · ${theme.label()} · ${ThemeChoices.label(ThemeChoices.progressStyles, theme.progressStyle)}"
        for (r in refreshers) r()
        suppress = false
    }

    private fun refreshChromeOnly() {
        previewMeta.text = "${theme.name} · ${ThemeCatalog.CUSTOM_CATEGORY} · ${theme.label()}"
        applyChrome(theme)
    }

    private fun applyChrome(t: AppTheme) {
        ThemeUi.applyWindow(this, t)
        backgroundView.visibility = View.GONE
        (backgroundView.parent as View).setBackgroundColor(t.background)
        headerTitle.setTextColor(ThemeUi.readable(t.textPrimary,t.background))
        headerTitle.typeface = ThemeUi.typeface(t, true, this@ThemeEditorActivity)
        headerSubtitle.setTextColor(ThemeUi.readable(t.textSecondary,t.background))
        ThemeUi.styleIconButton(backButton, t, false)
        ScreenChrome.action(saveButton, t, true)
        ScreenChrome.surface(previewCard, t, 16f)
        previewCard.clipToOutline = true
        previewMeta.setTextColor(ThemeUi.readable(t.textSecondary,t.surface))
        for (i in 0 until content.childCount) {
            val v = content.getChildAt(i)
            when (v.tag) {
                "sectionTitle" -> (v as? TextView)?.setTextColor(ThemeUi.readable(t.textPrimary, t.background))
                "sectionCard" -> {
                    ScreenChrome.surface(v, t, 16f)
                    v.clipToOutline = true
                }
            }
        }
        previewMeta.text = "${theme.name} · ${theme.label()} · ${ThemeChoices.label(ThemeChoices.progressStyles, theme.progressStyle)}"
    }

    // ───────────────────────── dialogs & actions ─────────────────────────

    private fun showColorPicker(title: String, current: Int, onPicked: (Int) -> Unit) {
        val t = theme
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), 0)
        }
        val input = EditText(this).apply {
            hint = "#RRGGBB"
            textSize = 14f
            setSingleLine()
            setText(toHex(current))
            setPadding(dp(10), 0, dp(10), 0)
            ThemeUi.styleInput(this, t)
        }
        box.addView(input, LinearLayout.LayoutParams(MATCH, dp(48)))
        val grid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) }
        }
        val palette = listOf(
            0xFFFFFFFF, 0xFF000000, 0xFFF5F5F5, 0xFF9E9E9E, 0xFF616161, 0xFF212121,
            0xFFFF4D5E, 0xFFFF7A45, 0xFFFFC247, 0xFF7CFF6B, 0xFF2EE6A6, 0xFF2ECBFF,
            0xFF4F8CFF, 0xFF9B6CFF, 0xFFFF2ED1, 0xFFE89B5A, 0xFFB8872F, 0xFF8FD3FF
        ).map { it.toInt() }
        for (rowIdx in 0 until 3) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (colIdx in 0 until 6) {
                val c = palette[rowIdx * 6 + colIdx]
                val sw = View(this).apply {
                    background = ThemeUi.circle(c, ThemeUi.withAlpha(0xFFFFFFFF.toInt(), 140), 1f)
                    layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                        marginEnd = dp(6); bottomMargin = dp(6)
                    }
                    setOnClickListener { input.setText(toHex(c)) }
                }
                row.addView(sw)
            }
            grid.addView(row)
        }
        box.addView(grid)
        val dialog = AlertDialog.Builder(this)
            .setTitle(title)
            .setView(box)
            .setPositiveButton("Применить", null)
            .setNegativeButton("Отмена", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val raw = input.text.toString().trim()
                val valid = Regex("^#?([0-9a-fA-F]{6}|[0-9a-fA-F]{8})$").matches(raw)
                if (!valid) {
                    Toast.makeText(this, "Введите цвет в формате #RRGGBB", Toast.LENGTH_SHORT).show()
                } else {
                    onPicked(parseColorHex(raw, current))
                    dialog.dismiss()
                }
            }
        }
        dialog.show()
        dialog.applyStudioColors(theme)
    }

    private fun isDirty(): Boolean = theme != original

    private fun confirmExit() {
        if (!isDirty()) {
            finish()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Сохранить изменения темы?")
            .setMessage("Изменения ещё не сохранены.")
            .setPositiveButton("Сохранить") { _, _ -> saveTheme(finishAfter = true) }
            .setNegativeButton("Выйти без сохранения") { _, _ -> finish() }
            .setNeutralButton("Отмена", null)
            .showThemed(theme)
    }

    private fun saveTheme(finishAfter: Boolean) {
        val cleanName = theme.name.trim().ifBlank { "Моя тема" }
        var prepared = theme.copy(
            name = cleanName,
            category = ThemeCatalog.CUSTOM_CATEGORY,
            custom = true,
            id = theme.id.ifBlank { ThemeManager.nextCustomId(this) }
        )
        if (ThemeManager.customThemes(this).any { it.id == prepared.id && !existing }) {
            prepared = prepared.copy(id = ThemeManager.nextCustomId(this))
        }
        val saved = ThemeManager.saveCustom(this, prepared)
        ThemeManager.setActive(this, saved.id)
        ThemeManager.clearPlayerOverrides(this)
        theme = saved
        original = saved
        existing = true
        previewView.setTheme(saved)
        applyChrome(saved)
        refreshControls()
        Toast.makeText(this, "Тема «${saved.name}» сохранена и применена", Toast.LENGTH_SHORT).show()
        if (finishAfter) finish()
    }

    private fun duplicateCurrent() {
        val baseName = theme.name.trim().ifBlank { "Моя тема" }
        val copy = theme.copy(
            id = ThemeManager.nextCustomId(this),
            name = "$baseName копия",
            category = ThemeCatalog.CUSTOM_CATEGORY,
            custom = true
        )
        val saved = ThemeManager.saveCustom(this, copy)
        ThemeManager.setActive(this, saved.id)
        ThemeManager.clearPlayerOverrides(this)
        theme = saved
        original = saved
        existing = true
        refreshControls()
        applyChrome(saved)
        Toast.makeText(this, "Создана копия «${saved.name}»", Toast.LENGTH_SHORT).show()
    }

    private fun resetChanges() {
        updateTheme(original)
        Toast.makeText(this, "Изменения сброшены к исходной теме", Toast.LENGTH_SHORT).show()
    }

    private fun confirmResetDefault() {
        AlertDialog.Builder(this)
            .setTitle("Сбросить к стандартной теме?")
            .setMessage("Палитра и оформление вернутся к базовой теме «${defaultTheme().name}». Название сохранится.")
            .setPositiveButton("Сбросить") { _, _ ->
                val base = defaultTheme().copy(
                    id = theme.id,
                    name = theme.name,
                    category = ThemeCatalog.CUSTOM_CATEGORY,
                    custom = true
                )
                updateTheme(base)
            }
            .setNegativeButton("Отмена", null)
            .showThemed(theme)
    }

    private fun confirmDelete() {
        val stored = ThemeManager.customThemes(this).any { it.id == original.id }
        if (!stored) {
            AlertDialog.Builder(this)
                .setTitle("Закрыть без сохранения?")
                .setMessage("Эта тема ещё не сохранена, поэтому удалять нечего.")
                .setPositiveButton("Закрыть") { _, _ -> finish() }
                .setNegativeButton("Отмена", null)
                .showThemed(theme)
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Удалить тему «${theme.name}»?")
            .setMessage("Тема будет удалена из сохранённых. Это действие нельзя отменить.")
            .setPositiveButton("Удалить") { _, _ ->
                ThemeManager.deleteCustom(this, original.id)
                Toast.makeText(this, "Тема удалена", Toast.LENGTH_SHORT).show()
                finish()
            }
            .setNegativeButton("Отмена", null)
            .showThemed(theme)
    }

    private fun showExportDialog() {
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
            .showThemed(theme)
    }

    private fun showImportDialog() {
        val input = EditText(this).apply {
            hint = "Вставьте JSON темы"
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
            .setTitle("Импорт темы в редактор")
            .setView(wrap)
            .setPositiveButton("Загрузить") { _, _ ->
                val parsed = ThemeManager.importTheme(input.text.toString())
                if (parsed == null) {
                    Toast.makeText(this, "Не удалось разобрать JSON темы", Toast.LENGTH_LONG).show()
                } else {
                    val next = parsed.copy(
                        id = ThemeManager.nextCustomId(this),
                        name = parsed.name.ifBlank { "Импорт" },
                        category = ThemeCatalog.CUSTOM_CATEGORY,
                        custom = true
                    )
                    updateTheme(next)
                    Toast.makeText(this, "Тема загружена в редактор — сохраните её", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Отмена", null)
            .showThemed(theme)
    }
}

