package com.musmusik.app

import android.Manifest
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat

class SettingsActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "SettingsActivity"
        private const val REQUEST_EXPORT_REPORT = 4201
        private const val REQUEST_WRITE_ALL_TAGS = 4203
        @Volatile private var pendingConsentUris: List<String> = emptyList()
        @Volatile private var pendingConsentMeta: Map<String, TrackMeta> = emptyMap()
    }

    private lateinit var prefs: SharedPreferences
    private lateinit var switchAuto: SwitchCompat
    private lateinit var providerSpinner: Spinner
    private lateinit var keyField: EditText
    private lateinit var baseUrlField: EditText
    private lateinit var modelField: EditText
    private lateinit var acoustIdField: EditText
    private lateinit var statusText: TextView
    private lateinit var writeAllButton: Button
    private lateinit var themeButton: Button
    private lateinit var rescanButton: Button
    private lateinit var fullRebuildButton: Button
    private lateinit var exportButton: Button
    private lateinit var backButton: Button

    private val scannerListener: (MetadataScanner.Progress) -> Unit = { p ->
        runOnUiThread { updateStatus(p) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        MetadataStore.init(this)
        prefs = getSharedPreferences("musmusik", MODE_PRIVATE)

        switchAuto = findViewById(R.id.switchAutoMetadata)
        providerSpinner = findViewById(R.id.aiProvider)
        keyField = findViewById(R.id.aiApiKey)
        baseUrlField = findViewById(R.id.aiBaseUrl)
        modelField = findViewById(R.id.aiModel)
        acoustIdField = findViewById(R.id.acoustIdKey)
        statusText = findViewById(R.id.settingsStatus)
        writeAllButton = findViewById(R.id.btnWriteAllTags)
        themeButton = findViewById(R.id.btnThemes)
        rescanButton = findViewById(R.id.btnRescan)
        fullRebuildButton = findViewById(R.id.btnFullRebuild)
        exportButton = findViewById(R.id.btnExportReport)
        backButton = findViewById(R.id.btnBack)
        applyTheme()

        switchAuto.isChecked = prefs.getBoolean("auto_metadata", true)
        switchAuto.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("auto_metadata", checked).apply()
            if (checked) MetadataScanner.startAuto(this) else MetadataScanner.cancel()
        }

        setupProviderSpinner()

        keyField.setText(prefs.getString(AiRouter.API_KEY, "").orEmpty().trim())
        baseUrlField.setText(prefs.getString(AiRouter.BASE_URL, "").orEmpty().trim())
        modelField.setText(prefs.getString(AiRouter.MODEL, "").orEmpty().trim())
        acoustIdField.setText(prefs.getString(AcoustIdConfig.PREF_KEY, "").orEmpty().trim())

        keyField.addTextChangedListener(simpleWatcher { value ->
            prefs.edit().putString(AiRouter.API_KEY, value).apply()
        })
        baseUrlField.addTextChangedListener(simpleWatcher { value ->
            prefs.edit().putString(AiRouter.BASE_URL, value).apply()
        })
        modelField.addTextChangedListener(simpleWatcher { value ->
            prefs.edit().putString(AiRouter.MODEL, value).apply()
        })
        acoustIdField.addTextChangedListener(simpleWatcher { value ->
            prefs.edit().putString(AcoustIdConfig.PREF_KEY, value).apply()
        })

        findViewById<Button>(R.id.btnRescan).setOnClickListener {
            if (MetadataScanner.isRunning()) {
                Toast.makeText(this, "Распознавание уже выполняется", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val online = NetworkUtils.isOnline(this)
            MetadataScanner.start(this, force = true)
            val message = if (online) {
                "Запущено пересканирование библиотеки"
            } else {
                "Нет интернета — читаются только встроенные теги"
            }
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnFullRebuild).setOnClickListener {
            if (MetadataScanner.isRunning()) {
                Toast.makeText(this, "Распознавание уже выполняется", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val online = NetworkUtils.isOnline(this)
            MetadataScanner.start(this, force = true, ignoreCache = true)
            val message = if (online) {
                "Запущено полное обновление с нуля (ручные правки сохранены)"
            } else {
                "Нет интернета — читаются только встроенные теги"
            }
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        }

        themeButton.setOnClickListener {
            startActivity(Intent(this, ThemeSettingsActivity::class.java))
        }

        writeAllButton.setOnClickListener {
            writeAllTags(writeAllButton, filterUris = null)
        }

        exportButton.setOnClickListener {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), REQUEST_EXPORT_REPORT)
                return@setOnClickListener
            }
            exportScanReport(exportButton)
        }

        val advanced = findViewById<TextView>(R.id.advancedSettings)
        val card = advanced.parent as android.view.ViewGroup
        fun expand(open: Boolean) {
            advanced.isSelected = open
            advanced.text = if (open) "ИИ-распознавание  ↑" else "ИИ-распознавание  ↓"
            advanced.contentDescription = if (open) "ИИ-распознавание, свернуть" else "ИИ-распознавание, развернуть"
            for (i in 1 until card.childCount) card.getChildAt(i).visibility = if (open) View.VISIBLE else View.GONE
        }
        advanced.setOnClickListener { expand(!advanced.isSelected) }
        expand(savedInstanceState?.getBoolean("advanced") == true)
        backButton.setOnClickListener { finish() }
        findViewById<View>(R.id.settingsUp).setOnClickListener { finish() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("advanced",findViewById<View>(R.id.advancedSettings).isSelected)
        super.onSaveInstanceState(outState)
    }

    private fun applyTheme() {
        val theme = ThemeManager.current(this)
        ThemeUi.applyWindow(this, theme)
        ThemeUi.styleIconButton(findViewById(R.id.settingsUp), theme, false)
        val bg = findViewById<BackgroundView>(R.id.settingsBackground)
        if (bg != null) {
            bg.visibility = View.GONE
        }
        window.decorView.background = android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)
        findViewById<View>(R.id.settingsRoot)?.setBackgroundColor(theme.background)
        for (id in listOf(R.id.btnRescan, R.id.btnFullRebuild, R.id.btnExportReport,
            R.id.btnBack, R.id.btnWriteAllTags)) {
            findViewById<Button>(id)?.let { ScreenChrome.action(it, theme, false) }
        }
        findViewById<Button>(R.id.btnThemes)?.let {
            ScreenChrome.action(it, theme, true)
            it.text = "Выбрать тему  ·  ${theme.name}"
            it.isAllCaps = false
            it.maxLines = 2
            it.ellipsize = android.text.TextUtils.TruncateAt.END
            it.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(
                ThemeCustomization.contrastText(theme.accent)
            ))
        }
        for (id in listOf(R.id.aiApiKey, R.id.aiBaseUrl, R.id.aiModel, R.id.acoustIdKey)) {
            findViewById<EditText>(id)?.let {
                ThemeUi.styleInput(it, theme)
                it.setPadding(dp(14), 0, dp(14), 0)
                it.gravity = android.view.Gravity.CENTER_VERTICAL
            }
        }
        ThemeUi.styleSpinner(providerSpinner, theme)
        providerSpinner.setPopupBackgroundDrawable(android.graphics.drawable.ColorDrawable(theme.surface))
        switchAuto.setTextColor(theme.textPrimary)
        switchAuto.tintSwitch(theme)
        statusText.setTextColor(ThemeUi.readable(theme.playing, theme.surface))
        val root = window.decorView
        fun walk(view: View) {
            if (view.tag == "card") {
                ScreenChrome.surface(view, theme, 16f)
            }
            if (view is TextView) {
                when {
                    view === statusText || view === switchAuto -> {}
                    view is Button || view is EditText || view is SwitchCompat -> {}
                    view.tag == "accent" -> {
                        view.setTextColor(ThemeUi.readable(theme.textPrimary, theme.surface))
                        view.typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
                    }
                    else -> {
                        val sp = view.textSize / resources.displayMetrics.scaledDensity
                        val inCard = generateSequence(view.parent as? View) { it.parent as? View }.any { it.tag == "card" }
                        val fill = if (inCard) theme.surface else theme.background
                        view.setTextColor(ThemeUi.readable(if (sp >= 13.2f) theme.textPrimary else theme.textSecondary, fill))
                    }
                }
            }
            if (view is android.view.ViewGroup) {
                for (i in 0 until view.childCount) walk(view.getChildAt(i))
            }
        }
        walk(root)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun writeAllTags(button: Button, filterUris: Collection<String>?) {
        button.isEnabled = false
        button.text = "Запись тегов…"
        val ctx = applicationContext
        val all = MetadataStore.all()
        val targets: Map<String, TrackMeta> = if (filterUris == null) {
            all.filterValues { meta ->
                meta.title.isNotBlank() || meta.artist.isNotBlank() ||
                    meta.album.isNotBlank() || meta.genre.isNotBlank()
            }
        } else {
            filterUris.mapNotNull { uri -> all[uri]?.let { uri to it } }.toMap()
        }
        if (targets.isEmpty()) {
            button.isEnabled = true
            button.text = "ЗАПИСАТЬ ДАННЫЕ В ТЕГИ ФАЙЛОВ"
            Toast.makeText(this, "Нет данных для записи", Toast.LENGTH_SHORT).show()
            return
        }
        val total = targets.size
        statusText.visibility = View.VISIBLE
        statusText.text = "Запись тегов: 0 из $total…"
        val activity = this
        Thread {
            var embedded = 0
            var updated = 0
            var failed = 0
            var processed = 0
            val consentNeeded = ArrayList<String>()
            val consentMeta = HashMap<String, TrackMeta>()
            for ((uri, meta) in targets) {
                val outcome = try {
                    TagWriter.writeToFile(ctx, uri, meta)
                } catch (e: Exception) {
                    TagWriter.WriteOutcome(reason = e.message ?: "error")
                }
                if (outcome.embedded) embedded++
                else if (outcome.updated) updated++
                else failed++
                if (outcome.needsConsent) {
                    consentNeeded.add(uri)
                    consentMeta[uri] = meta
                }
                processed++
                if (processed % 5 == 0 || processed == total) {
                    val done = processed
                    val em = embedded
                    val up = updated
                    runOnUiThread {
                        if (!activity.isFinishing && !activity.isDestroyed) {
                            statusText.text = "Запись тегов: $done из $total (в файл: $em, медиатека: $up)…"
                        }
                    }
                }
            }
            val finalEmbedded = embedded
            val finalUpdated = updated
            val finalFailed = failed
            val summary = "Готово: записано в теги файлов — $finalEmbedded, обновлено в медиатеке — $finalUpdated" +
                (if (finalFailed > 0) ", не удалось — $finalFailed" else "")
            runOnUiThread {
                if (!activity.isFinishing && !activity.isDestroyed) {
                    button.isEnabled = true
                    button.text = "ЗАПИСАТЬ ДАННЫЕ В ТЕГИ ФАЙЛОВ"
                    statusText.text = summary
                    Toast.makeText(activity, summary, Toast.LENGTH_LONG).show()
                }
            }
            if (consentNeeded.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                runOnUiThread {
                    if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                    // Android allows at most 2000 URIs per write request.
                    val chunk = consentNeeded.take(2000)
                    val sender = TagWriter.writeRequestIntentSender(ctx, chunk)
                    if (sender != null) {
                        pendingConsentUris = chunk
                        pendingConsentMeta = consentMeta
                        try {
                            @Suppress("DEPRECATION")
                            activity.startIntentSenderForResult(sender, REQUEST_WRITE_ALL_TAGS, null, 0, 0, 0)
                        } catch (e: Exception) {
                            Log.w(TAG, "Write-all consent request failed", e)
                            Toast.makeText(activity, "Не удалось запросить разрешение на запись", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }.start()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_WRITE_ALL_TAGS) {
            val uris = pendingConsentUris
            pendingConsentUris = emptyList()
            pendingConsentMeta = emptyMap()
            if (resultCode == RESULT_OK && uris.isNotEmpty()) {
                writeAllTags(writeAllButton, filterUris = uris)
            } else if (resultCode != RESULT_OK) {
                Toast.makeText(this, "Без разрешения Android нельзя изменить теги файлов", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        MetadataScanner.addListener(scannerListener)
        applyTheme()
    }

    private fun setupProviderSpinner() {
        val labels = AiRouter.providers.map { it.second }
        val ids = AiRouter.providers.map { it.first }
        val adapter = object : ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, labels) {
            private fun colored(view: View): View = view.apply {
                (this as? TextView)?.setTextColor(ThemeManager.current(context).textPrimary)
            }

            override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup): View =
                colored(super.getView(position, convertView, parent))

            override fun getDropDownView(position: Int, convertView: View?, parent: android.view.ViewGroup): View =
                colored(super.getDropDownView(position, convertView, parent))
        }
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        providerSpinner.adapter = adapter

        val saved = prefs.getString(AiRouter.PROVIDER, AiRouter.AUTO).orEmpty()
        val idx = ids.indexOf(saved).takeIf { it >= 0 } ?: 0
        providerSpinner.setSelection(idx)

        providerSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val value = ids.getOrNull(position) ?: AiRouter.AUTO
                prefs.edit().putString(AiRouter.PROVIDER, value).apply()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun simpleWatcher(onChange: (String) -> Unit): TextWatcher = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        override fun afterTextChanged(s: Editable?) { onChange(s?.toString()?.trim().orEmpty()) }
    }

    private fun exportScanReport(button: Button) {
        button.isEnabled = false
        val appContext = applicationContext
        Thread {
            try {
                val savedName = ScanReportExporter.export(appContext)
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        Toast.makeText(this, "Сохранено в Download: $savedName", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to export scan report", e)
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        Toast.makeText(this, "Не удалось сохранить отчёт: ${e.message ?: "ошибка"}", Toast.LENGTH_LONG).show()
                    }
                }
            } finally {
                runOnUiThread { if (!isFinishing && !isDestroyed) button.isEnabled = true }
            }
        }.start()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_EXPORT_REPORT) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                exportScanReport(findViewById(R.id.btnExportReport))
            } else {
                Toast.makeText(this, "Для сохранения в Download нужно разрешение на запись", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onPause() {
        super.onPause()
        MetadataScanner.removeListener(scannerListener)
    }

    private fun updateStatus(p: MetadataScanner.Progress) {
        if (p.running && p.total > 0) {
            statusText.visibility = View.VISIBLE
            val current = if (p.current.isNotBlank()) " • ${p.current}" else ""
            statusText.text = "Распознано ${p.done} из ${p.total} треков…$current"
        } else {
            val aiError = MetadataScanner.lastAiError
            if (aiError.isNotBlank() && p.done > 0) {
                statusText.visibility = View.VISIBLE
                statusText.text = "Основные данные распознаны. Проверка ИИ не завершена: $aiError"
            } else {
                statusText.visibility = View.GONE
                statusText.text = ""
            }
        }
    }
}

