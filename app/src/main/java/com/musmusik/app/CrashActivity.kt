package com.musmusik.app

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File

/**
 * Простой экран ошибки. Запускается в отдельном процессе (:crash),
 * поэтому может показать стектрейс даже после падения основного процесса.
 */
class CrashActivity : Activity() {

    companion object {
        const val CRASH_FILE = "last_crash.txt"
        const val EXTRA_TRACE_FILE = "trace_file"
        const val EXTRA_TRACE_TEXT = "trace_text"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            window.statusBarColor = Color.rgb(18, 18, 22)
            window.navigationBarColor = Color.rgb(18, 18, 22)
        } catch (_: Throwable) {
        }

        val trace = loadTrace()
        val density = resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(18, 18, 22))
            setPadding(dp(18), dp(28), dp(18), dp(18))
            fitsSystemWindows = true
        }

        val title = TextView(this).apply {
            text = "MusMusik — ошибка запуска"
            textSize = 19f
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
        }

        val subtitle = TextView(this).apply {
            text = "Полный стектрейс сохранён в файл и показан ниже."
            textSize = 12f
            setTextColor(Color.rgb(190, 190, 200))
            setPadding(0, dp(6), 0, dp(10))
        }

        val errorText = TextView(this).apply {
            text = trace
            textSize = 11.5f
            setTextColor(Color.rgb(255, 220, 220))
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = true
            addView(
                errorText,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        val copyButton = Button(this).apply {
            text = "Копировать"
            textSize = 15f
            gravity = Gravity.CENTER
            setOnClickListener {
                try {
                    val clipboard = getSystemService(CLIPBOARD_SERVICE) as? ClipboardManager
                        ?: throw IllegalStateException("Clipboard is unavailable")
                    clipboard.setPrimaryClip(ClipData.newPlainText("MusMusik crash", trace))
                    Toast.makeText(this@CrashActivity, "Стектрейс скопирован", Toast.LENGTH_SHORT).show()
                } catch (e: Throwable) {
                    Toast.makeText(
                        this@CrashActivity,
                        "Не удалось скопировать: ${e.message ?: e.javaClass.simpleName}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

        root.addView(
            title,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        root.addView(
            subtitle,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )
        root.addView(
            copyButton,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14) }
        )

        setContentView(root)
    }

    private fun loadTrace(): String {
        val path = try {
            intent?.getStringExtra(EXTRA_TRACE_FILE).orEmpty()
        } catch (_: Throwable) {
            ""
        }
        val inlineTrace = try {
            intent?.getStringExtra(EXTRA_TRACE_TEXT).orEmpty()
        } catch (_: Throwable) {
            ""
        }
        if (inlineTrace.isNotBlank()) return inlineTrace

        val candidates = ArrayList<File>()
        if (path.isNotBlank()) candidates.add(File(path))
        try {
            candidates.add(File(filesDir, CRASH_FILE))
        } catch (_: Throwable) {
        }
        try {
            candidates.add(File(applicationContext.filesDir, CRASH_FILE))
        } catch (_: Throwable) {
        }
        for (file in candidates) {
            try {
                if (file.exists()) {
                    val text = file.readText()
                    if (text.isNotBlank()) return text
                }
            } catch (_: Throwable) {
            }
        }
        return "Не удалось прочитать файл со стектрейсом.\nПуть: $path"
    }
}
