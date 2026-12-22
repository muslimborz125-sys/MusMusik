package com.musmusik.app

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import android.content.res.ColorStateList
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class QueueActivity : AppCompatActivity() {

    private lateinit var listView: ListView
    private lateinit var emptyText: TextView

    private val engineListener: () -> Unit = { runOnUiThread { refresh() } }

    private val refreshHandler = Handler(Looper.getMainLooper())
    private var refreshScheduled = false

    private val metadataListener: (MetadataScanner.Progress) -> Unit = { p ->
        if (p.done > 0) {
            runOnUiThread {
                if (!refreshScheduled && !isFinishing) {
                    refreshScheduled = true
                    refreshHandler.postDelayed({
                        refreshScheduled = false
                        if (!isFinishing && !isDestroyed) refresh()
                    }, 1200)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_queue)

        listView = findViewById(R.id.queueList)
        emptyText = findViewById(R.id.emptyText)

        listView.setOnItemClickListener { _, _, position, _ ->
            PlayerEngine.playAt(position)
            refresh()
        }

        listView.setOnItemLongClickListener { _, _, position, _ ->
            AlertDialog.Builder(this)
                .setTitle("Убрать из очереди?")
                .setPositiveButton("Убрать") { _, _ ->
                    PlayerEngine.removeFromQueue(position)
                    refresh()
                    Toast.makeText(this, "Убрано из очереди", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Отмена", null)
                .show()
            true
        }
    }

    override fun onResume() {
        super.onResume()
        PlayerEngine.addListener(engineListener)
        MetadataScanner.addListener(metadataListener)
        applyTheme()
        refresh()
    }

    private fun applyTheme() {
        val theme = ThemeManager.current(this)
        ThemeUi.applyWindow(this, theme)
        val bg = findViewById<BackgroundView>(R.id.queueBackground)
        if (bg != null) {
            bg.setTheme(theme)
            bg.setAnimateAllowed(Motion.enabled(this, theme) && !AppearanceSettings.effectsOff(this))
            bg.setPlaying(PlayerEngine.isPlaying())
            val useDynamic = theme.dynamicCover || AppearanceSettings.dynamicCover(this)
            val extracted = if (useDynamic && PlayerEngine.isPrepared) CoverPalette.extract(PlayerEngine.cover) else null
            if (extracted != null) {
                bg.setDynamicColors(
                    ThemeUi.blend(theme.accent, extracted, 0.65f),
                    ThemeUi.blend(theme.background, extracted, 0.10f),
                    ThemeUi.blend(theme.backgroundEnd, extracted, 0.14f)
                )
            } else {
                bg.setDynamicColors(null, null, null)
            }
        }
        findViewById<View>(R.id.queueRoot)?.background = android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)
        findViewById<TextView>(R.id.queueTitle)?.let {
            it.setTextColor(theme.textPrimary)
            it.typeface = ThemeUi.typeface(theme, true)
        }
        findViewById<TextView>(R.id.queueSubtitle)?.let {
            it.setTextColor(theme.textSecondary)
            it.typeface = ThemeUi.typeface(theme, false)
        }
        emptyText.setTextColor(theme.textSecondary)
        listView.divider = null
        listView.dividerHeight = 0
        listView.selector = android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)
        listView.clipToPadding = false
        listView.setPadding(0, 0, 0, dp(10))
        listView.invalidateViews()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onPause() {
        super.onPause()
        PlayerEngine.removeListener(engineListener)
        MetadataScanner.removeListener(metadataListener)
    }

    private fun refresh() {
        val q = PlayerEngine.queueSnapshot()
        val pos = PlayerEngine.queuePos
        if (q.isEmpty()) {
            emptyText.visibility = View.VISIBLE
            listView.visibility = View.GONE
            return
        }
        emptyText.visibility = View.GONE
        listView.visibility = View.VISIBLE
        val inflater = LayoutInflater.from(this)
        listView.adapter = object : ArrayAdapter<String>(
            this,
            R.layout.item_queue_track,
            q
        ) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = convertView
                    ?: inflater.inflate(R.layout.item_queue_track, parent, false)
                val theme = ThemeManager.current(this@QueueActivity)
                val row = v.findViewById<View>(R.id.queueRow)
                val t1 = v.findViewById<TextView>(R.id.text1)
                val t2 = v.findViewById<TextView>(R.id.text2)
                val current = position == pos
                row.background = if (current) ThemeUi.playingRowBackground(theme, v.context)
                else ThemeUi.normalRowBackground(theme, v.context)
                row.clipToOutline = true
                row.elevation = if (current && theme.glow) dp(3).toFloat() else 0f
                if (current) {
                    t1.setTextColor(theme.playing)
                    t2.setTextColor(theme.playing)
                } else {
                    t1.setTextColor(theme.textPrimary)
                    t2.setTextColor(theme.textSecondary)
                }
                val meta = MetadataStore.get(q[position])
                t1.text = meta?.title?.takeIf { it.isNotBlank() }
                    ?: PlayerEngine.queueTitleAt(position)
                t2.text = meta?.artist?.takeIf { it.isNotBlank() } ?: "${position + 1}"
                return v
            }
        }
    }
}
