package com.musmusik.app

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import androidx.core.view.doOnPreDraw
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import android.content.res.ColorStateList
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class QueueActivity : AppCompatActivity() {

    private val adapter = QueueAdapter()
    private lateinit var shuffle: PlayerButton
    private var generation = 0
    private val covers = AlbumThumbnails()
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

        findViewById<View>(R.id.queueBack).setOnClickListener { finish() }
        listView = findViewById(R.id.queueList)
        emptyText = findViewById(R.id.emptyText)

        listView.adapter = adapter
        shuffle = findViewById(R.id.queueShuffle)
        shuffle.setOnClickListener {
            val t = ThemeManager.current(this)
            TouchFeedback.trigger(it,t)
            PlayerEngine.toggleShuffle()
        }
        listView.setOnItemClickListener { _, _, _, id ->
            PlayerEngine.playAt(PlayerEngine.indexOfOccurrence(id))
        }

        listView.setOnItemLongClickListener { _, _, _, id ->
            AlertDialog.Builder(this)
                .setTitle("Убрать из очереди?")
                .setPositiveButton("Убрать") { _, _ ->
                    val index = PlayerEngine.indexOfOccurrence(id)
                    if (index < 0) return@setPositiveButton
                    PlayerEngine.removeFromQueue(index)
                    Toast.makeText(this, "Убрано из очереди", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Отмена", null)
                .showThemed()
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
        ThemeUi.styleIconButton(findViewById(R.id.queueBack), theme)
        ThemeUi.styleIconButton(shuffle, theme)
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
        findViewById<View>(R.id.queueRoot)?.background = ThemeUi.gradient(ThemeUi.withAlpha(theme.background,226),ThemeUi.withAlpha(theme.background,178))
        findViewById<TextView>(R.id.queueTitle)?.let {
            it.setTextColor(theme.textPrimary)
            it.typeface = ThemeUi.typeface(theme, true, this@QueueActivity)
        }
        findViewById<TextView>(R.id.queueSubtitle)?.let {
            it.setTextColor(ThemeUi.readable(theme.textSecondary, theme.background, 6.0))
            it.typeface = ThemeUi.typeface(theme, false, this@QueueActivity)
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
        generation++
        for (i in 0 until listView.childCount) reset(listView.getChildAt(i))
        super.onPause()
        PlayerEngine.removeListener(engineListener)
        MetadataScanner.removeListener(metadataListener)
    }

    override fun onDestroy() {
        refreshHandler.removeCallbacksAndMessages(null)
        covers.close()
        super.onDestroy()
    }

    private fun refresh() {
        val q = PlayerEngine.queueSnapshot()
        val t = ThemeManager.current(this)
        shuffle.isSelected = PlayerEngine.isShuffled()
        shuffle.isEnabled = q.size > 1
        shuffle.alpha = if (!shuffle.isEnabled) .42f else if (shuffle.isSelected) 1f else .84f
        shuffle.contentDescription = if (shuffle.isSelected) "Играть по порядку" else "Перемешать"
        findViewById<TextView>(R.id.queueSubtitle).text = if (q.isEmpty()) ""
            else trackCount(q.size) + (if (shuffle.isSelected) "  ·  Вразброс" else "") + "  ·  Удерживайте трек, чтобы убрать"
        emptyText.visibility = if (q.isEmpty()) View.VISIBLE else View.GONE
        listView.visibility = if (q.isEmpty()) View.GONE else View.VISIBLE
        findViewById<BackgroundView>(R.id.queueBackground).setPlaying(PlayerEngine.isPlaying())

        val ids = LongArray(q.size) { PlayerEngine.occurrenceAt(it) }
        val moving = adapter.ids.isNotEmpty() && !ids.contentEquals(adapter.ids)
        val animate = moving && listView.childCount > 0 && Motion.enabled(this,t) && t.motionIntensity > 0
        val old = mutableMapOf<Long, Float>()
        if (animate) for (i in 0 until listView.childCount) {
            val row = listView.getChildAt(i)
            val id = row.tag as? Long ?: continue
            old[id] = row.y
        }
        val prior = adapter.ids
        adapter.ids = ids
        adapter.q = q
        adapter.theme = t
        adapter.notifyDataSetChanged()
        if (!moving) return
        val revision = ++generation
        if (!animate) return
        val soft = when (Atelier.profile(t.controlFinish)?.cap) {
            Cap.DROP, Cap.VELVET, Cap.LEAF, Cap.PATCH, Cap.LENS -> true
            else -> false
        }
        val easing = if (soft) android.view.animation.OvershootInterpolator(.48f)
            else android.view.animation.DecelerateInterpolator(1.7f)
        val duration = Motion.duration(this,t,if(soft) 370L else 270L)
        // ListView may recycle a different view for every rank. Match the last *visible*
        // position by occurrence, including fractional positions during a second shuffle.
        listView.doOnPreDraw {
            if (generation != revision) return@doOnPreDraw
            for (i in 0 until listView.childCount) {
                val row = listView.getChildAt(i)
                val id = row.tag as? Long ?: continue
                reset(row)
                val origin = old[id] ?: when (val from = prior.indexOf(id)) {
                    -1 -> row.top + dp(18).toFloat()
                    in 0 until listView.firstVisiblePosition -> -row.height.toFloat()
                    else -> listView.height.toFloat()
                }
                if (kotlin.math.abs(origin-row.top)<1f) continue
                row.translationY = origin-row.top
                row.scaleX = 1f - (if (soft) .00065f else .00025f)*t.motionIntensity
                row.alpha = .76f
                row.translationZ = dp(if (soft) 6 else 3).toFloat()
                row.animate().translationY(0f).scaleX(1f).alpha(1f).translationZ(0f)
                    .setInterpolator(easing).setDuration(duration).start()
            }
        }
    }

    private fun reset(row: View) {
        row.animate().cancel()
        row.translationY = 0f
        row.translationZ = 0f
        row.alpha = 1f
        row.scaleX = 1f
    }

    private inner class QueueAdapter : BaseAdapter() {
        var ids = LongArray(0)
        var q = emptyList<String>()
        lateinit var theme: AppTheme
        private val inflater by lazy { LayoutInflater.from(this@QueueActivity) }
        override fun hasStableIds() = true
        override fun getItemId(position: Int) = ids.getOrNull(position) ?: -1L
        override fun getCount() = ids.size
        override fun getItem(position: Int) = q[position]

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val v = convertView
                ?: inflater.inflate(R.layout.item_queue_track, parent, false)
            if (v.tag != getItemId(position)) reset(v)
            v.tag = getItemId(position)
            val row = v.findViewById<View>(R.id.queueRow)
            val t1 = v.findViewById<TextView>(R.id.text1)
            val t2 = v.findViewById<TextView>(R.id.text2)
            val current = position == PlayerEngine.queuePos
            ThemeUi.applyTypeface(t1, theme, current)
            ThemeUi.applyTypeface(t2, theme)
            val number = v.findViewById<TextView>(R.id.queueNumber)
            row.isSelected = current
            number.text = when {
                !current -> (position + 1).toString()
                PlayerEngine.isPlaying() -> "▶"
                else -> "Ⅱ"
            }
            number.setTextColor(ThemeUi.readable(if (current) theme.playing else theme.textSecondary, theme.surface))
            number.contentDescription = if (current) "Текущий трек, ${position + 1} из ${q.size}" else number.text
            row.background = if (current) ThemeUi.playingRowBackground(theme, v.context)
            else if (theme.isStandard) null else ThemeUi.normalRowBackground(theme, v.context)
            row.clipToOutline = true
            row.elevation = if (current && theme.glow) dp(3).toFloat() else 0f
            t1.setTextColor(ThemeUi.trackInk(theme,current))
            t2.setTextColor(ThemeUi.trackInk(theme,current,true))
            number.background = if (current && Atelier.custom(theme.controlFinish)) MaterialFace(theme,true) else null
            if(current && number.background != null) number.setTextColor(MaterialFace.symbol(theme,true))
            number.minHeight = dp(34)
            val meta = MetadataStore.get(q[position])
            t1.text = meta?.title?.takeIf { it.isNotBlank() }
                ?: PlayerEngine.queueTitleAt(position)
            val art = v.findViewById<android.widget.ImageView>(R.id.queueArt)
            ThemeUi.applyCoverShape(art, theme, 9f)
            val image = if (current) PlayerEngine.cover else null
            if (image != null) {
                covers.cancel(art)
                art.setImageBitmap(image)
            } else covers.bind(art, theme, t1.text.toString(), uri = q[position])
            t2.text = meta?.artist?.takeIf { it.isNotBlank() }
                ?: (if (current) PlayerEngine.artist else null).orEmpty()
            t2.visibility = if (t2.text.isBlank()) View.GONE else View.VISIBLE
            return v
        }
    }
}
