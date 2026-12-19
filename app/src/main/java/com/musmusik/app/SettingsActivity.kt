package com.musmusik.app

import android.Manifest
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat

class SettingsActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "SettingsActivity"
        private const val REQUEST_EXPORT_REPORT = 4201
    }

    private lateinit var prefs: SharedPreferences
    private lateinit var switchAuto: SwitchCompat
    private lateinit var keyField: EditText
    private lateinit var statusText: TextView

    private val scannerListener: (MetadataScanner.Progress) -> Unit = { p ->
        runOnUiThread { updateStatus(p) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        MetadataStore.init(this)
        prefs = getSharedPreferences("musmusik", MODE_PRIVATE)

        switchAuto = findViewById(R.id.switchAutoMetadata)
        keyField = findViewById(R.id.acoustIdKey)
        statusText = findViewById(R.id.settingsStatus)

        switchAuto.isChecked = prefs.getBoolean("auto_metadata", true)
        switchAuto.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("auto_metadata", checked).apply()
            if (checked) {
                MetadataScanner.startAuto(this)
            } else {
                MetadataScanner.cancel()
            }
        }

        keyField.setText(prefs.getString("acoustid_key", "").orEmpty().trim())
        keyField.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val value = s?.toString()?.trim() ?: ""
                prefs.edit().putString("acoustid_key", value).apply()
            }
        })

        val groqField = findViewById<EditText>(R.id.groqKey)
        groqField.setText(prefs.getString("groq_api_key", "").orEmpty().trim())
        groqField.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val value = s?.toString()?.trim() ?: ""
                prefs.edit().putString("groq_api_key", value).apply()
            }
        })

        val lastFmField = findViewById<EditText>(R.id.lastFmKey)
        lastFmField.setText(prefs.getString("lastfm_api_key", "").orEmpty())
        lastFmField.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val value = s?.toString()?.trim() ?: ""
                prefs.edit().putString("lastfm_api_key", value).apply()
            }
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

        val exportButton = findViewById<Button>(R.id.btnExportReport)
        exportButton.setOnClickListener {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(
                    arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE),
                    REQUEST_EXPORT_REPORT
                )
                return@setOnClickListener
            }
            exportScanReport(exportButton)
        }

        findViewById<Button>(R.id.btnBack).setOnClickListener { finish() }
    }

    private fun exportScanReport(button: Button) {
        button.isEnabled = false
        val appContext = applicationContext
        Thread {
            try {
                val savedName = ScanReportExporter.export(appContext, MetadataStore.all())
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        Toast.makeText(
                            this,
                            "Сохранено в Download: $savedName",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to export scan report", e)
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        Toast.makeText(
                            this,
                            "Не удалось сохранить отчёт: ${e.message ?: "ошибка"}",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            } finally {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) button.isEnabled = true
                }
            }
        }.start()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_EXPORT_REPORT) {
            if (grantResults.isNotEmpty() &&
                grantResults[0] == PackageManager.PERMISSION_GRANTED
            ) {
                exportScanReport(findViewById(R.id.btnExportReport))
            } else {
                Toast.makeText(
                    this,
                    "Для сохранения в Download нужно разрешение на запись",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        MetadataScanner.addListener(scannerListener)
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
