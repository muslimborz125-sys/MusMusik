package com.musmusik.app

import android.Manifest
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.musmusik.app.extensions.cover.setCoverStyleExtended
import com.musmusik.app.extensions.progress.setProgressStyleExtended
import com.musmusik.app.extensions.visualizer.setModeExtended
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var rootFrame: FrameLayout
    private lateinit var backgroundView: BackgroundView
    private lateinit var scroll: ScrollView
    private lateinit var content: LinearLayout

    private lateinit var topBar: LinearLayout
    private lateinit var headerText: TextView
    private lateinit var btnBack: ImageButton
    private lateinit var btnTheme: ImageButton
    private lateinit var btnQueue: ImageButton

    private lateinit var stageVis: VisualizerView
    private lateinit var artwork: ArtworkView
    private lateinit var titleRow: LinearLayout
    private lateinit var titleBlock: LinearLayout
    private lateinit var trackName: TextView
    private lateinit var artistText: TextView
    private lateinit var btnHeart: ImageButton

    private lateinit var seekBar: WaveSeekBar
    private lateinit var timesRow: LinearLayout
    private lateinit var timeText: TextView
    private lateinit var counterText: TextView
    private lateinit var durationText: TextView
    private lateinit var barVis: VisualizerView

    private lateinit var controlsRow: LinearLayout
    private lateinit var btnShuffle: ImageButton
    private lateinit var btnPrev: ImageButton
    private lateinit var btnPlay: ImageButton
    private lateinit var btnNext: ImageButton
    private lateinit var btnRepeat: ImageButton

    private lateinit var secondaryRow: LinearLayout
    private lateinit var btnStop: ImageButton
    private lateinit var timerButton: TextView

    private lateinit var lastTrackBar: LinearLayout
    private lateinit var lastTrackName: TextView
    private lateinit var btnLastPlay: ImageButton
    private lateinit var btnLastClose: ImageButton

    private var theme: AppTheme = defaultTheme()
    private var builtSignature = ""
    private val styledCards = ArrayList<Pair<View, String>>()
    private var coverSizePx = 0
    private var wasPlaying = false
    private var shownFav = false
    private var sleepTimerEndAt = 0L
    private var askedNotif = false
    private var askedAudio = false

    private val handler = Handler(Looper.getMainLooper())
    private val engineListener: () -> Unit = { runOnUiThread { refreshTrackInfo() } }

    private val requestPerms = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val audioAsked = results.containsKey(Manifest.permission.RECORD_AUDIO)
        val audioGranted = results[Manifest.permission.RECORD_AUDIO] == true
        if (audioAsked && !audioGranted) {
            Toast.makeText(this, "Визуализатору нужен доступ к аудио — эффекты отключены", Toast.LENGTH_LONG).show()
        }
        if (audioGranted) {
            attachVisualizer()
            refreshTrackInfo()
        }
    }

    private val updater = object : Runnable {
        override fun run() {
            if (PlayerEngine.isPrepared) {
                val duration = PlayerEngine.duration()
                val position = PlayerEngine.position()
                if (duration > 0) {
                    seekBar.setMaxDuration(duration)
                    if (!seekBar.isDragging) seekBar.setProgressMs(position)
                    timeText.text = formatTime(position)
                    durationText.text = formatTime(duration)
                }
                val playing = PlayerEngine.isPlaying()
                if (playing != wasPlaying) {
                    wasPlaying = playing
                    btnPlay.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
                    applyPlaybackVisualState(playing)
                }
                if (playing) {
                    attachVisualizer()
                    stageVis.setPlaying(true)
                    barVis.setPlaying(true)
                }
                updateTimerUi()
            }
            handler.postDelayed(this, 250)
        }
    }

    private fun formatTime(ms: Int): String {
        val totalSeconds = (ms / 1000).coerceAtLeast(0)
        return String.format(java.util.Locale.US, "%d:%02d", totalSeconds / 60, totalSeconds % 60)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun screenWidthDp(): Float = resources.displayMetrics.widthPixels / resources.displayMetrics.density
    private fun isNarrow(): Boolean = screenWidthDp() < 360f

    override fun onCreate(savedInstanceState: Bundle?) {
        installCrashHandler()
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("musmusik", MODE_PRIVATE)
        PlayerEngine.init(this)
        rootFrame = FrameLayout(this)
        backgroundView = BackgroundView(this)
        rootFrame.addView(backgroundView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_NEVER
            setBackgroundColor(Color.TRANSPARENT)
        }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(Color.TRANSPARENT)
        }
        scroll.addView(content, FrameLayout.LayoutParams(MATCH_PARENT, WRAP))
        rootFrame.addView(scroll, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        setContentView(rootFrame)
        buildComponents()
    }

    override fun onResume() {
        super.onResume()
        theme = ThemeManager.current(this)
        val sig = themeSignature(theme)
        if (sig != builtSignature) {
            builtSignature = sig
            rebuildLayout(theme)
        } else {
            applyTheme(theme)
        }
        PlayerEngine.addListener(engineListener)
        refreshTrackInfo()
        maybeRequestPermissions()
        attachVisualizer()
        handler.removeCallbacks(updater)
        handler.post(updater)
    }

    override fun onPause() {
        super.onPause()
        if (PlayerEngine.isPrepared) savePosition(PlayerEngine.position())
        PlayerEngine.removeListener(engineListener)
        handler.removeCallbacks(updater)
        AudioVisualizerEngine.release()
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(updater)
        AudioVisualizerEngine.release()
    }

    private fun themeSignature(t: AppTheme): String = listOf(
        t.id, t.playerLayout, t.progressStyle, t.visualizer, t.coverStyle,
        t.backgroundStyle, t.animationStyle, t.cardStyle, t.typography,
        t.density, t.cornerScale, t.darken, t.showDecorations, t.showParticles,
        t.dynamicCover, t.imageUri, t.imageBlur, t.controlsAlign, t.buttonShape,
        t.coverSize, t.libraryLayout, t.texture, t.decoration, t.glow,
        t.background, t.backgroundEnd, t.surface, t.accent, t.accentSecondary,
        t.playing, t.textPrimary, t.textSecondary
    ).joinToString("|")

    private fun visualizerAllowed(): Boolean =
        theme.visualizer != AppTheme.VIS_OFF &&
            AppearanceSettings.visualizerEnabled(this) &&
            !AppearanceSettings.effectsOff(this)

    private fun hasAudioPermission(): Boolean =
        Build.VERSION.SDK_INT < 23 ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun maybeRequestPermissions() {
        val missing = ArrayList<String>()
        if (!askedNotif && Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            askedNotif = true
            missing.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (!askedAudio && PlayerEngine.isPrepared && visualizerAllowed() && !hasAudioPermission()) {
            askedAudio = true
            missing.add(Manifest.permission.RECORD_AUDIO)
        }
        if (missing.isNotEmpty()) requestPerms.launch(missing.toTypedArray())
    }

    private fun attachVisualizer() {
        if (!visualizerAllowed() || !PlayerEngine.isPrepared) {
            if (!visualizerAllowed()) AudioVisualizerEngine.release()
            return
        }
        if (!hasAudioPermission()) return
        val session = PlayerEngine.audioSessionId()
        if (session != 0) AudioVisualizerEngine.attach(this, session)
    }

    // ───────────────────────── playback actions ─────────────────────────

    private fun onPlayClicked() {
        if (PlayerEngine.isPrepared) {
            if (PlayerEngine.isPlaying()) {
                PlayerEngine.pause()
                savePosition(PlayerEngine.position())
            } else {
                PlayerEngine.resume()
            }
            refreshTrackInfo()
        } else {
            playLastTrack()
        }
    }

    private fun onStopClicked() {
        if (PlayerEngine.isPrepared) savePosition(PlayerEngine.position())
        PlayerEngine.stop()
        AudioVisualizerEngine.release()
        refreshTrackInfo()
    }

    private fun onRepeatClicked() {
        when (PlayerEngine.cycleRepeat()) {
            PlayerEngine.REPEAT_OFF -> {
                Toast.makeText(this, "Повтор выключен", Toast.LENGTH_SHORT).show()
            }
            PlayerEngine.REPEAT_QUEUE -> {
                Toast.makeText(this, "Повтор очереди включён", Toast.LENGTH_SHORT).show()
            }
            PlayerEngine.REPEAT_ONE -> {
                Toast.makeText(this, "Повтор трека включён", Toast.LENGTH_SHORT).show()
            }
        }
        refreshControlStates()
    }

    private fun onShuffleClicked() {
        PlayerEngine.toggleShuffle()
        val on = PlayerEngine.isShuffled()
        btnShuffle.alpha = if (on) 1f else 0.4f
        Toast.makeText(
            this,
            if (on) "Перемешивание включено" else "Перемешивание выключено",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun toggleFavorite() {
        val uri = PlayerEngine.currentUri() ?: return
        val fav = isFav(uri)
        prefs.edit().putBoolean("fav_$uri", !fav).apply()
        updateHeart()
        Toast.makeText(
            this,
            if (fav) "Убрано из избранного" else "Добавлено в избранное",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun savePosition(pos: Int) {
        prefs.edit().putInt("last_pos", pos).apply()
    }

    private fun isFav(uri: String): Boolean = prefs.getBoolean("fav_$uri", false)

    private fun updateHeart() {
        val uri = PlayerEngine.currentUri()
        if (uri == null) {
            btnHeart.alpha = 0.4f
            btnHeart.setImageResource(R.drawable.heart_empty)
            shownFav = false
            return
        }
        val fav = isFav(uri)
        if (fav != shownFav) {
            shownFav = fav
            btnHeart.setImageResource(if (fav) R.drawable.heart_filled else R.drawable.heart_empty)
        }
        btnHeart.alpha = if (fav) 1f else 0.6f
        btnHeart.contentDescription = if (fav) "Убрать из избранного" else "Добавить в избранное"
    }

    private fun refreshControlStates() {
        btnShuffle.alpha = if (PlayerEngine.isShuffled()) 1f else 0.4f
        when (PlayerEngine.repeatMode()) {
            PlayerEngine.REPEAT_OFF -> {
                btnRepeat.setImageResource(R.drawable.ic_repeat)
                btnRepeat.alpha = 0.4f
            }
            PlayerEngine.REPEAT_QUEUE -> {
                btnRepeat.setImageResource(R.drawable.ic_repeat)
                btnRepeat.alpha = 1f
            }
            PlayerEngine.REPEAT_ONE -> {
                btnRepeat.setImageResource(R.drawable.ic_repeat_one)
                btnRepeat.alpha = 1f
            }
        }
    }

    private fun applyPlaybackVisualState(playing: Boolean) {
        artwork.setPlaying(playing)
        seekBar.setPlaying(playing)
        stageVis.setPlaying(playing)
        barVis.setPlaying(playing)
        backgroundView.setPlaying(playing)
        btnPlay.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
        if (playing) attachVisualizer()
    }

    private fun setupLastTrackBar() {
        if (PlayerEngine.isPrepared) {
            lastTrackBar.visibility = View.GONE
            return
        }
        val savedUri = prefs.getString("last_uri", null)
        if (savedUri != null && !prefs.getBoolean("last_dismissed", false)) {
            lastTrackName.text = prefs.getString("last_title", "Последний трек")
            lastTrackBar.visibility = View.VISIBLE
        } else {
            lastTrackBar.visibility = View.GONE
        }
    }

    private fun playLastTrack() {
        val saved = prefs.getString("last_uri", null) ?: return
        PlayerEngine.setQueue(listOf(saved), 0)
        PlayerEngine.play(android.net.Uri.parse(saved), prefs.getInt("last_pos", 0))
        refreshTrackInfo()
    }

    private fun refreshTrackInfo() {
        if (PlayerEngine.isPrepared) {
            trackName.text = PlayerEngine.title
            artistText.text = PlayerEngine.artist ?: ""
            artwork.setCover(PlayerEngine.cover, PlayerEngine.title)
            lastTrackBar.visibility = View.GONE
            counterText.text = if (PlayerEngine.queueSize() > 0) "${PlayerEngine.queuePos + 1}/${PlayerEngine.queueSize()}" else ""
            wasPlaying = PlayerEngine.isPlaying()
            applyPlaybackVisualState(wasPlaying)
            refreshControlStates()
            updateDynamicPalette()
            maybeRequestPermissions()
            attachVisualizer()
        } else {
            trackName.text = "Трек не выбран"
            artistText.text = ""
            timeText.text = "0:00"
            durationText.text = "0:00"
            counterText.text = ""
            seekBar.setMaxDuration(1)
            seekBar.setProgressMs(0)
            artwork.setCover(null, "MusMusik")
            wasPlaying = false
            applyPlaybackVisualState(false)
            updateDynamicPalette()
            setupLastTrackBar()
        }
        updateHeart()
        updateTimerUi()
    }

    private fun updateDynamicPalette() {
        val useDynamic = theme.dynamicCover || AppearanceSettings.dynamicCover(this)
        val extracted = if (useDynamic && PlayerEngine.isPrepared) CoverPalette.extract(PlayerEngine.cover) else null
        if (extracted != null) {
            val accent = ThemeUi.blend(theme.accent, extracted, 0.65f)
            val secondary = ThemeUi.blend(theme.accentSecondary, extracted, 0.4f)
            backgroundView.setDynamicColors(
                accent,
                ThemeUi.blend(theme.background, extracted, 0.10f),
                ThemeUi.blend(theme.backgroundEnd, extracted, 0.14f)
            )
            stageVis.setColorOverrides(accent, secondary)
            barVis.setColorOverrides(accent, secondary)
        } else {
            backgroundView.setDynamicColors(null, null, null)
            stageVis.setColorOverrides(null, null)
            barVis.setColorOverrides(null, null)
        }
    }

    // ───────────────────────── sleep timer ─────────────────────────

    private val timerLabels = arrayOf("Выкл", "5 минут", "10 минут", "15 минут", "30 минут", "45 минут", "60 минут")
    private val timerMinutes = intArrayOf(0, 5, 10, 15, 30, 45, 60)

    private fun showTimerDialog() {
        AlertDialog.Builder(this)
            .setTitle("Таймер сна")
            .setItems(timerLabels) { _, which -> setSleepTimer(timerMinutes[which]) }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun setSleepTimer(minutes: Int) {
        if (minutes <= 0) {
            sleepTimerEndAt = 0L
            Toast.makeText(this, "Таймер сна выключен", Toast.LENGTH_SHORT).show()
        } else {
            sleepTimerEndAt = SystemClock.elapsedRealtime() + minutes * 60_000L
            Toast.makeText(this, "Воспроизведение остановится через $minutes мин", Toast.LENGTH_SHORT).show()
        }
        updateTimerUi()
        ThemeUi.styleChip(timerButton, theme, sleepTimerEndAt > 0)
    }

    private fun updateTimerUi() {
        if (!::timerButton.isInitialized) return
        if (sleepTimerEndAt > 0L) {
            val left = sleepTimerEndAt - SystemClock.elapsedRealtime()
            if (left <= 0L) {
                sleepTimerEndAt = 0L
                if (PlayerEngine.isPrepared && PlayerEngine.isPlaying()) {
                    savePosition(PlayerEngine.position())
                    PlayerEngine.pause()
                    Toast.makeText(this, "Таймер сна: воспроизведение остановлено", Toast.LENGTH_SHORT).show()
                    refreshTrackInfo()
                }
                timerButton.text = "Таймер"
                ThemeUi.styleChip(timerButton, theme, false)
            } else {
                val sec = (left / 1000).toInt()
                timerButton.text = String.format(java.util.Locale.US, "Таймер %d:%02d", sec / 60, sec % 60)
            }
        } else if (timerButton.text != "Таймер") {
            timerButton.text = "Таймер"
        }
    }

    // ───────────────────────── component setup ─────────────────────────

    private fun makeIcon(res: Int, desc: String, click: () -> Unit): ImageButton =
        ImageButton(this).apply {
            setImageResource(res)
            contentDescription = desc
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = null
            setOnClickListener { click() }
        }

    private fun buildComponents() {
        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        headerText = TextView(this).apply {
            id = R.id.headerText
            textSize = 11f
            letterSpacing = 0.16f
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        btnBack = makeIcon(R.drawable.ic_arrow_back, "Назад") { finish() }
        btnTheme = makeIcon(R.drawable.ic_palette, "Темы и оформление") {
            startActivity(Intent(this@MainActivity, ThemeSettingsActivity::class.java))
        }
        btnQueue = makeIcon(R.drawable.ic_queue, "Очередь") {
            startActivity(Intent(this@MainActivity, QueueActivity::class.java))
        }.apply { id = R.id.btnQueue }

        stageVis = VisualizerView(this)
        artwork = ArtworkView(this).apply { id = R.id.coverImage }

        titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleBlock = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        trackName = TextView(this).apply {
            id = R.id.trackName
            text = "Трек не выбран"
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        artistText = TextView(this).apply {
            id = R.id.artistText
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        titleBlock.addView(trackName, LinearLayout.LayoutParams(MATCH_PARENT, WRAP))
        titleBlock.addView(artistText, LinearLayout.LayoutParams(MATCH_PARENT, WRAP).apply { topMargin = dp(2) })
        btnHeart = makeIcon(R.drawable.heart_empty, "Избранное") { toggleFavorite() }.apply { id = R.id.btnHeart }
        titleRow.addView(titleBlock, LinearLayout.LayoutParams(0, WRAP, 1f))
        titleRow.addView(btnHeart, LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginStart = dp(6) })

        seekBar = WaveSeekBar(this).apply { id = R.id.seekBar }
        seekBar.setOnSeekListener(object : WaveSeekBar.OnSeekListener {
            override fun onSeek(progress: Int, fromUser: Boolean) {
                if (fromUser && PlayerEngine.isPrepared) {
                    PlayerEngine.seekTo(progress)
                    timeText.text = formatTime(progress)
                }
            }
        })
        timesRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        timeText = TextView(this).apply { id = R.id.timeText; text = "0:00"; textSize = 12f }
        counterText = TextView(this).apply { id = R.id.counterText; textSize = 12f; gravity = Gravity.CENTER }
        durationText = TextView(this).apply { id = R.id.durationText; text = "0:00"; textSize = 12f }
        timesRow.addView(timeText, LinearLayout.LayoutParams(WRAP, WRAP))
        timesRow.addView(counterText, LinearLayout.LayoutParams(0, WRAP, 1f))
        timesRow.addView(durationText, LinearLayout.LayoutParams(WRAP, WRAP))

        barVis = VisualizerView(this)

        controlsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        btnShuffle = makeIcon(R.drawable.ic_shuffle, "Перемешивание") { onShuffleClicked() }.apply { id = R.id.btnShuffle }
        btnPrev = makeIcon(R.drawable.ic_prev, "Назад") {
            PlayerEngine.playPrev(); refreshTrackInfo()
        }.apply { id = R.id.btnPrev }
        btnPlay = makeIcon(R.drawable.ic_play, "Играть") { onPlayClicked() }.apply { id = R.id.btnPlay }
        btnNext = makeIcon(R.drawable.ic_next, "Вперёд") {
            PlayerEngine.playNext(); refreshTrackInfo()
        }.apply { id = R.id.btnNext }
        btnRepeat = makeIcon(R.drawable.ic_repeat, "Повтор") { onRepeatClicked() }.apply { id = R.id.btnRepeat }

        secondaryRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        btnStop = makeIcon(R.drawable.ic_stop, "Стоп") { onStopClicked() }.apply { id = R.id.btnStop }
        timerButton = TextView(this).apply {
            text = "Таймер"
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(dp(12), 0, dp(12), 0)
            minHeight = dp(38)
            setOnClickListener { showTimerDialog() }
        }
        secondaryRow.addView(btnStop, LinearLayout.LayoutParams(dp(40), dp(40)))
        secondaryRow.addView(timerButton, LinearLayout.LayoutParams(WRAP, dp(38)).apply { marginStart = dp(8) })

        lastTrackBar = LinearLayout(this).apply {
            id = R.id.lastTrackBar
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            visibility = View.GONE
        }
        lastTrackName = TextView(this).apply {
            id = R.id.lastTrackName
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            textSize = 14f
        }
        btnLastPlay = makeIcon(R.drawable.ic_play, "Играть последний трек") { playLastTrack() }.apply { id = R.id.btnLastPlay }
        btnLastClose = makeIcon(R.drawable.ic_close, "Убрать") {
            prefs.edit().putBoolean("last_dismissed", true).apply()
            lastTrackBar.visibility = View.GONE
        }.apply { id = R.id.btnLastClose }
        lastTrackBar.addView(lastTrackName, LinearLayout.LayoutParams(0, WRAP, 1f))
        lastTrackBar.addView(btnLastPlay, LinearLayout.LayoutParams(dp(40), dp(40)))
        lastTrackBar.addView(btnLastClose, LinearLayout.LayoutParams(dp(40), dp(40)))
    }

    private fun detachView(v: View) {
        (v.parent as? ViewGroup)?.removeView(v)
    }

    private fun detachShared() {
        detachView(topBar)
        topBar.removeAllViews()
        detachView(stageVis)
        detachView(artwork)
        detachView(titleRow)
        detachView(seekBar)
        detachView(timesRow)
        detachView(barVis)
        detachView(controlsRow)
        detachView(secondaryRow)
        detachView(lastTrackBar)
    }

    private fun headerLabel(layout: String): String = when (layout) {
        AppTheme.LAYOUT_MINIMAL -> "СЕЙЧАС ИГРАЕТ"
        AppTheme.LAYOUT_HERO -> "КРУПНАЯ ОБЛОЖКА"
        AppTheme.LAYOUT_VINYL -> "ВИНИЛ · СЕЙЧАС ИГРАЕТ"
        AppTheme.LAYOUT_CIRCLE -> "КРУГ · СЕЙЧАС ИГРАЕТ"
        AppTheme.LAYOUT_CINEMATIC -> "КИНОЗАЛ · СЕЙЧАС ИГРАЕТ"
        AppTheme.LAYOUT_SPLIT -> "АСИММЕТРИЯ"
        AppTheme.LAYOUT_COMPACT -> "КОМПАКТ · СЕЙЧАС ИГРАЕТ"
        AppTheme.LAYOUT_GLASS -> "СТЕКЛО · СЕЙЧАС ИГРАЕТ"
        AppTheme.LAYOUT_POSTER -> "АФИША · СЕЙЧАС ИГРАЕТ"
        AppTheme.LAYOUT_MAGAZINE -> "ЖУРНАЛ · СЕЙЧАС ИГРАЕТ"
        AppTheme.LAYOUT_CASSETTE -> "ДЕКА · СЕЙЧАС ИГРАЕТ"
        else -> "СЕЙЧАС ИГРАЕТ"
    }

    private fun linearVis(mode: String): Boolean = when (mode) {
        AppTheme.VIS_BARS, AppTheme.VIS_MIRROR, AppTheme.VIS_WAVE,
        AppTheme.VIS_LINES, AppTheme.VIS_SPECTRUM_WAVE -> true
        else -> false
    }

    private fun circularVis(mode: String): Boolean =
        mode != AppTheme.VIS_OFF && !linearVis(mode)

    private fun barHeightDp(t: AppTheme): Int = when (t.playerLayout) {
        AppTheme.LAYOUT_HERO -> 62
        AppTheme.LAYOUT_CINEMATIC -> 72
        AppTheme.LAYOUT_COMPACT -> 40
        AppTheme.LAYOUT_MINIMAL -> 34
        AppTheme.LAYOUT_CASSETTE -> 40
        AppTheme.LAYOUT_POSTER -> 50
        else -> 54
    }

    private fun seekHeightDp(style: String): Int = when (style) {
        AppTheme.PROGRESS_WAVE, AppTheme.PROGRESS_SPECTRUM -> 46
        AppTheme.PROGRESS_RING -> 56
        AppTheme.PROGRESS_THICK -> 36
        else -> 34
    }

    private fun computeCoverSize(t: AppTheme): Int {
        val dm = resources.displayMetrics
        val screenW = dm.widthPixels.toFloat()
        val screenH = dm.heightPixels.toFloat()
        val layoutFactor = when (t.playerLayout) {
            AppTheme.LAYOUT_MINIMAL -> 0.42f
            AppTheme.LAYOUT_COMPACT -> 0.30f
            AppTheme.LAYOUT_SPLIT -> 0.44f
            AppTheme.LAYOUT_HERO -> 0.82f
            AppTheme.LAYOUT_CINEMATIC -> 0.90f
            AppTheme.LAYOUT_POSTER -> 0.62f
            AppTheme.LAYOUT_MAGAZINE -> 0.62f
            AppTheme.LAYOUT_GLASS -> 0.66f
            AppTheme.LAYOUT_VINYL -> 0.72f
            AppTheme.LAYOUT_CIRCLE -> 0.62f
            AppTheme.LAYOUT_CASSETTE -> 0.55f
            else -> if (t.bigCover) 0.70f else 0.56f
        }
        val densityScale = when (t.density) {
            AppTheme.DENSITY_COMPACT -> 0.86f
            AppTheme.DENSITY_SPACIOUS -> 1.06f
            else -> 1f
        }
        val coverScale = when (t.coverSize) {
            AppTheme.COVER_SIZE_SMALL -> 0.76f
            AppTheme.COVER_SIZE_MEDIUM -> 0.9f
            AppTheme.COVER_SIZE_LARGE -> 1.12f
            else -> 1f
        }
        val base = minOf(screenW * layoutFactor, screenH * 0.42f) * densityScale * coverScale
        return base.toInt().coerceIn(dp(96), minOf(screenW - dp(36).toFloat(), dp(380).toFloat()).toInt())
    }

    private fun prepareTopBar(t: AppTheme) {
        detachView(topBar)
        topBar.removeAllViews()
        headerText.text = headerLabel(t.playerLayout)
        topBar.addView(btnBack, LinearLayout.LayoutParams(dp(40), dp(40)))
        topBar.addView(headerText, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
            marginStart = dp(6); marginEnd = dp(6)
        })
        topBar.addView(btnTheme, LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(6) })
        topBar.addView(btnQueue, LinearLayout.LayoutParams(dp(40), dp(40)))
    }

    private fun prepareControlsRow(t: AppTheme) {
        detachView(controlsRow)
        controlsRow.removeAllViews()
        val narrow = isNarrow()
        val playMargin = if (narrow) 6 else 10
        controlsRow.addView(btnShuffle, LinearLayout.LayoutParams(dp(40), dp(40)))
        controlsRow.addView(btnPrev, LinearLayout.LayoutParams(dp(46), dp(46)).apply { marginStart = dp(4) })
        controlsRow.addView(btnPlay, LinearLayout.LayoutParams(dp(72), dp(72)).apply {
            marginStart = dp(playMargin); marginEnd = dp(playMargin)
        })
        controlsRow.addView(btnNext, LinearLayout.LayoutParams(dp(46), dp(46)))
        controlsRow.addView(btnRepeat, LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginStart = dp(4) })
        controlsRow.gravity = when (t.controlsAlign) {
            AppTheme.ALIGN_START -> Gravity.START
            AppTheme.ALIGN_END -> Gravity.END
            else -> Gravity.CENTER
        }
    }

    // ───────────────────────── layout composition ─────────────────────────

    private fun rebuildLayout(t: AppTheme) {
        detachShared()
        styledCards.clear()
        content.removeAllViews()
        val narrow = isNarrow()
        val hPad = if (narrow) 12 else 16
        val topPad = when (t.density) {
            AppTheme.DENSITY_COMPACT -> 8
            AppTheme.DENSITY_SPACIOUS -> 16
            else -> 12
        }
        content.setPadding(dp(hPad), dp(topPad), dp(hPad), dp(24))
        content.gravity = Gravity.CENTER_HORIZONTAL
        coverSizePx = computeCoverSize(t)
        artwork.setForcedStyle(
            when (t.playerLayout) {
                AppTheme.LAYOUT_VINYL -> AppTheme.COVER_STYLE_VINYL
                AppTheme.LAYOUT_CIRCLE -> AppTheme.COVER_STYLE_CIRCLE
                AppTheme.LAYOUT_CASSETTE -> AppTheme.COVER_STYLE_FRAME
                else -> null
            }
        )
        prepareTopBar(t)

        val stageSize = coverSizePx
        val stagePad = dp(28)
        val stageW = stageSize + stagePad
        val barH = dp(barHeightDp(t))
        val linear = linearVis(t.visualizer)

        fun matchWrap(top: Int = 0): LinearLayout.LayoutParams =
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP).apply { topMargin = dp(top) }

        fun add(view: View, params: LinearLayout.LayoutParams) = content.addView(view, params)

        fun stageFrame(): FrameLayout {
            detachView(stageVis)
            detachView(artwork)
            val stage = FrameLayout(this)
            stage.addView(stageVis, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            stage.addView(artwork, FrameLayout.LayoutParams(stageSize, stageSize, Gravity.CENTER))
            stageVis.post {
                if (stageVis.width > 0 && stageVis.height > 0) {
                    stageVis.setStage(
                        stageVis.width / 2f, stageVis.height / 2f,
                        stageSize / 2f * 0.86f
                    )
                }
            }
            return stage
        }

        fun progressBlock(): LinearLayout {
            detachView(seekBar)
            detachView(timesRow)
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(8), dp(12), dp(6))
            }
            col.addView(seekBar, LinearLayout.LayoutParams(MATCH_PARENT, dp(seekHeightDp(t.progressStyle))))
            col.addView(timesRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP))
            return col
        }

        fun addBar(top: Int = 6) {
            if (!linear) return
            detachView(barVis)
            add(barVis, LinearLayout.LayoutParams(MATCH_PARENT, barH).apply { topMargin = dp(top) })
        }

        fun addTitle(parent: LinearLayout, top: Int = 0) {
            detachView(titleRow)
            parent.addView(titleRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP).apply { topMargin = dp(top) })
        }

        fun addSecondary(parent: LinearLayout, top: Int = 4) {
            detachView(secondaryRow)
            parent.addView(secondaryRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP).apply { topMargin = dp(top) })
        }

        fun addLast() {
            detachView(lastTrackBar)
            add(lastTrackBar, matchWrap(10))
        }

        when (t.playerLayout) {
            AppTheme.LAYOUT_MINIMAL -> {
                add(topBar, matchWrap(0))
                val stage = stageFrame()
                add(stage, LinearLayout.LayoutParams(MATCH_PARENT, stageW).apply { topMargin = dp(8) })
                addTitle(content, 12)
                addBar(4)
                val progress = progressBlock()
                styledCards.add(progress to "none")
                add(progress, matchWrap(4))
                prepareControlsRow(t)
                add(controlsRow, matchWrap(10))
                addSecondary(content, 4)
                addLast()
            }
            AppTheme.LAYOUT_HERO -> {
                add(topBar, matchWrap(0))
                val stage = stageFrame()
                add(stage, LinearLayout.LayoutParams(MATCH_PARENT, stageW).apply { topMargin = dp(4) })
                addBar(4)
                val info = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(14), dp(14), dp(14), dp(14))
                }
                addTitle(info)
                styledCards.add(info to "hero")
                add(info, matchWrap(10))
                val progress = progressBlock()
                styledCards.add(progress to "soft")
                add(progress, matchWrap(8))
                prepareControlsRow(t)
                add(controlsRow, matchWrap(12))
                addSecondary(content, 4)
                addLast()
            }
            AppTheme.LAYOUT_VINYL -> {
                add(topBar, matchWrap(0))
                val deck = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(14), dp(14), dp(14), dp(12))
                }
                val stage = stageFrame()
                deck.addView(stage, LinearLayout.LayoutParams(MATCH_PARENT, stageW))
                addTitle(deck, 6)
                if (linear) {
                    detachView(barVis)
                    deck.addView(barVis, LinearLayout.LayoutParams(MATCH_PARENT, barH).apply { topMargin = dp(4) })
                }
                deck.addView(progressBlock(), LinearLayout.LayoutParams(MATCH_PARENT, WRAP).apply { topMargin = dp(4) })
                prepareControlsRow(t)
                deck.addView(controlsRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP).apply { topMargin = dp(10) })
                addSecondary(deck, 2)
                styledCards.add(deck to "glass")
                add(deck, matchWrap(12))
                addLast()
            }
            AppTheme.LAYOUT_CIRCLE -> {
                add(topBar, matchWrap(0))
                val stage = stageFrame()
                add(stage, LinearLayout.LayoutParams(MATCH_PARENT, stageW).apply { topMargin = dp(6) })
                val info = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12), dp(12), dp(12), dp(12))
                }
                addTitle(info)
                styledCards.add(info to "soft")
                add(info, matchWrap(8))
                addBar(4)
                val progress = progressBlock()
                styledCards.add(progress to "none")
                add(progress, matchWrap(4))
                prepareControlsRow(t)
                add(controlsRow, matchWrap(10))
                addSecondary(content, 4)
                addLast()
            }
            AppTheme.LAYOUT_CINEMATIC -> {
                val heroWrap = FrameLayout(this)
                val stage = stageFrame()
                heroWrap.addView(stage, FrameLayout.LayoutParams(MATCH_PARENT, stageW, Gravity.CENTER))
                heroWrap.addView(topBar, FrameLayout.LayoutParams(MATCH_PARENT, WRAP, Gravity.TOP))
                add(heroWrap, matchWrap(0))
                val info = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(6), dp(6), dp(6), dp(6))
                }
                addTitle(info)
                styledCards.add(info to "none")
                add(info, matchWrap(2))
                addBar(4)
                val progress = progressBlock()
                styledCards.add(progress to "none")
                add(progress, matchWrap(2))
                prepareControlsRow(t)
                add(controlsRow, matchWrap(10))
                addSecondary(content, 4)
                addLast()
            }
            AppTheme.LAYOUT_SPLIT -> {
                add(topBar, matchWrap(0))
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val stage = stageFrame()
                row.addView(stage, LinearLayout.LayoutParams(stageW, stageW))
                val right = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(2), dp(2), dp(2), dp(2))
                }
                addTitle(right)
                if (linear) {
                    detachView(barVis)
                    right.addView(barVis, LinearLayout.LayoutParams(MATCH_PARENT, dp(46)).apply { topMargin = dp(4) })
                }
                row.addView(right, LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(6) })
                add(row, matchWrap(8))
                val progress = progressBlock()
                styledCards.add(progress to "glass")
                add(progress, matchWrap(8))
                prepareControlsRow(t)
                add(controlsRow, matchWrap(10))
                addSecondary(content, 4)
                addLast()
            }
            AppTheme.LAYOUT_COMPACT -> {
                add(topBar, matchWrap(0))
                val panel = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12), dp(12), dp(12), dp(10))
                }
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val stage = stageFrame()
                row.addView(stage, LinearLayout.LayoutParams(stageW, stageW))
                detachView(titleRow)
                row.addView(titleRow, LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(8) })
                panel.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP))
                if (linear) {
                    detachView(barVis)
                    panel.addView(barVis, LinearLayout.LayoutParams(MATCH_PARENT, barH).apply { topMargin = dp(6) })
                }
                panel.addView(progressBlock(), LinearLayout.LayoutParams(MATCH_PARENT, WRAP).apply { topMargin = dp(4) })
                prepareControlsRow(t)
                panel.addView(controlsRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP).apply { topMargin = dp(8) })
                addSecondary(panel, 2)
                styledCards.add(panel to "glass")
                add(panel, matchWrap(8))
                addLast()
            }
            AppTheme.LAYOUT_GLASS -> {
                add(topBar, matchWrap(0))
                val panel = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(14), dp(14), dp(14), dp(12))
                }
                val stage = stageFrame()
                panel.addView(stage, LinearLayout.LayoutParams(MATCH_PARENT, stageW))
                addTitle(panel, 4)
                if (linear) {
                    detachView(barVis)
                    panel.addView(barVis, LinearLayout.LayoutParams(MATCH_PARENT, barH).apply { topMargin = dp(4) })
                }
                panel.addView(progressBlock(), LinearLayout.LayoutParams(MATCH_PARENT, WRAP).apply { topMargin = dp(4) })
                prepareControlsRow(t)
                panel.addView(controlsRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP).apply { topMargin = dp(8) })
                addSecondary(panel, 2)
                styledCards.add(panel to "hero")
                add(panel, matchWrap(8))
                addLast()
            }
            AppTheme.LAYOUT_POSTER -> {
                add(topBar, matchWrap(0))
                addTitle(content, 8)
                val frame = FrameLayout(this).apply { setPadding(dp(8), dp(8), dp(8), dp(8)) }
                val stage = stageFrame()
                frame.addView(stage, FrameLayout.LayoutParams(MATCH_PARENT, stageW, Gravity.CENTER))
                styledCards.add(frame to "outline")
                add(frame, matchWrap(10))
                addBar(4)
                val progress = progressBlock()
                styledCards.add(progress to "none")
                add(progress, matchWrap(2))
                prepareControlsRow(t)
                add(controlsRow, matchWrap(10))
                addSecondary(content, 4)
                addLast()
            }
            AppTheme.LAYOUT_MAGAZINE -> {
                add(topBar, matchWrap(0))
                addTitle(content, 6)
                val rule = View(this)
                styledCards.add(rule to "divider")
                add(rule, LinearLayout.LayoutParams(dp(64), dp(3)).apply { topMargin = dp(8) })
                val stage = stageFrame()
                add(stage, LinearLayout.LayoutParams(MATCH_PARENT, stageW).apply {
                    topMargin = dp(4); marginStart = dp(18)
                })
                addBar(4)
                val progress = progressBlock()
                styledCards.add(progress to "magazine")
                add(progress, matchWrap(8))
                prepareControlsRow(t)
                add(controlsRow, matchWrap(10))
                addSecondary(content, 4)
                addLast()
            }
            AppTheme.LAYOUT_CASSETTE -> {
                add(topBar, matchWrap(0))
                val deck = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                }
                val stage = stageFrame()
                deck.addView(stage, LinearLayout.LayoutParams(MATCH_PARENT, stageW))
                addTitle(deck, 4)
                if (linear) {
                    detachView(barVis)
                    deck.addView(barVis, LinearLayout.LayoutParams(MATCH_PARENT, barH).apply { topMargin = dp(4) })
                }
                deck.addView(progressBlock(), LinearLayout.LayoutParams(MATCH_PARENT, WRAP).apply { topMargin = dp(4) })
                prepareControlsRow(t)
                deck.addView(controlsRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP).apply { topMargin = dp(8) })
                addSecondary(deck, 2)
                styledCards.add(deck to "outline")
                add(deck, matchWrap(8))
                addLast()
            }
            else -> {
                add(topBar, matchWrap(0))
                val stage = stageFrame()
                add(stage, LinearLayout.LayoutParams(MATCH_PARENT, stageW).apply { topMargin = dp(8) })
                val info = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12), dp(12), dp(12), dp(12))
                }
                addTitle(info)
                styledCards.add(info to "glass")
                add(info, matchWrap(12))
                addBar(6)
                val progress = progressBlock()
                styledCards.add(progress to "soft")
                add(progress, matchWrap(8))
                prepareControlsRow(t)
                add(controlsRow, matchWrap(12))
                addSecondary(content, 4)
                addLast()
            }
        }
        applyTheme(t)
    }

    private fun installCrashHandler() {
        val appContext = applicationContext
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            val trace = buildCrashTrace(thread, throwable)
            var crashFile: File? = null
            try {
                val file = File(appContext.filesDir, CrashActivity.CRASH_FILE)
                file.writeText(trace)
                crashFile = file
            } catch (error: Throwable) {
                Log.e(TAG, "Failed to save crash stacktrace", error)
            }
            try {
                appContext.getSharedPreferences("musmusik", MODE_PRIVATE)
                    .edit()
                    .putString("last_crash", trace)
                    .commit()
            } catch (error: Throwable) {
                Log.e(TAG, "Failed to persist crash report", error)
            }
            try {
                val intent = Intent(appContext, CrashActivity::class.java).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TASK or
                            Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                    )
                    putExtra(CrashActivity.EXTRA_TRACE_FILE, crashFile?.absolutePath.orEmpty())
                }
                appContext.startActivity(intent)
            } catch (error: Throwable) {
                Log.e(TAG, "Failed to open crash screen", error)
            }
            try {
                // Give the system a moment to start the separate :crash process.
                Thread.sleep(150L)
            } catch (_: Throwable) {
            }
            try {
                android.os.Process.killProcess(android.os.Process.myPid())
            } catch (_: Throwable) {
            }
            Runtime.getRuntime().halt(1)
        }
    }

    private fun buildCrashTrace(thread: Thread, throwable: Throwable): String {
        val writer = StringWriter()
        val printer = PrintWriter(writer)
        printer.println("MusMusik crash report")
        printer.println("Time: ${java.util.Date()}")
        printer.println("Thread: ${thread.name} (id=${thread.id})")
        printer.println(
            "Device: ${Build.MANUFACTURER} ${Build.MODEL}, " +
                "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
        )
        printer.println()
        throwable.printStackTrace(printer)
        printer.flush()
        return writer.toString()
    }

    private fun applyCoverStyleSafely(t: AppTheme) {
        try {
            artwork.setCoverStyleExtended(t.coverStyle, t)
        } catch (error: Throwable) {
            Log.e(TAG, "Cover style extension failed for ${t.coverStyle}", error)
            try {
                artwork.setForcedStyle(null)
            } catch (_: Throwable) {
            }
        }
    }

    private fun applyProgressStyleSafely(view: WaveSeekBar, t: AppTheme) {
        try {
            view.setProgressStyleExtended(t.progressStyle, t)
        } catch (error: Throwable) {
            Log.e(TAG, "Progress style extension failed for ${t.progressStyle}", error)
            try {
                view.setStyle(t.progressStyle)
            } catch (_: Throwable) {
            }
        }
    }

    private fun applyProgressStyleSafely(view: VisualizerView, t: AppTheme) {
        try {
            view.setProgressStyleExtended(t.progressStyle, t)
        } catch (error: Throwable) {
            Log.e(TAG, "Visualizer progress style failed for ${t.progressStyle}", error)
            try {
                view.setTheme(t)
            } catch (_: Throwable) {
            }
        }
    }

    private fun applyVisualizerModeSafely(view: VisualizerView, t: AppTheme) {
        try {
            view.setModeExtended(t.visualizer, t)
        } catch (error: Throwable) {
            Log.e(TAG, "Visualizer mode extension failed for ${t.visualizer}", error)
            try {
                view.setMode(t.visualizer)
            } catch (_: Throwable) {
            }
        }
    }

    private fun applyTheme(t: AppTheme) {
        if (!::rootFrame.isInitialized || !::backgroundView.isInitialized ||
            !::content.isInitialized || !::headerText.isInitialized ||
            !::artwork.isInitialized || !::seekBar.isInitialized ||
            !::stageVis.isInitialized || !::barVis.isInitialized ||
            !::titleBlock.isInitialized || !::controlsRow.isInitialized ||
            !::secondaryRow.isInitialized || !::lastTrackBar.isInitialized
        ) {
            Log.w(TAG, "applyTheme skipped: views are not initialized yet")
            return
        }
        ThemeUi.applyWindow(this, t)
        backgroundView.setTheme(t)
        backgroundView.setAnimateAllowed(Motion.enabled(this, t) && !AppearanceSettings.effectsOff(this))
        backgroundView.setPlaying(PlayerEngine.isPlaying())
        rootFrame.setBackgroundColor(Color.TRANSPARENT)
        val narrow = isNarrow()
        val hPad = if (narrow) 12 else 16
        val topPad = when (t.density) {
            AppTheme.DENSITY_COMPACT -> 8
            AppTheme.DENSITY_SPACIOUS -> 16
            else -> 12
        }
        content.setPadding(dp(hPad), dp(topPad), dp(hPad), dp(24))

        ThemeUi.styleIconButton(btnBack, t, false)
        ThemeUi.styleIconButton(btnTheme, t, false)
        ThemeUi.styleIconButton(btnQueue, t, false)
        headerText.setTextColor(t.accent)
        headerText.typeface = ThemeUi.typeface(t, true)
        headerText.letterSpacing = when (t.typography) {
            AppTheme.FONT_MONO -> 0.12f
            AppTheme.FONT_SERIF -> 0.10f
            else -> 0.16f
        }
        headerText.textSize = if (narrow) 10f else 11f

        artwork.setTheme(t)
        applyCoverStyleSafely(t)
        artwork.setAnimateAllowed(Motion.enabled(this, t))
        artwork.setPlaying(PlayerEngine.isPlaying())

        val startAligned = t.playerLayout in listOf(
            AppTheme.LAYOUT_SPLIT, AppTheme.LAYOUT_MAGAZINE,
            AppTheme.LAYOUT_POSTER, AppTheme.LAYOUT_MINIMAL, AppTheme.LAYOUT_CASSETTE
        )
        titleBlock.gravity = if (startAligned) Gravity.START else Gravity.CENTER_HORIZONTAL
        trackName.gravity = if (startAligned) Gravity.START else Gravity.CENTER_HORIZONTAL
        artistText.gravity = if (startAligned) Gravity.START else Gravity.CENTER_HORIZONTAL
        trackName.setTextColor(t.textPrimary)
        artistText.setTextColor(t.textSecondary)
        trackName.typeface = ThemeUi.typeface(t, true)
        artistText.typeface = ThemeUi.typeface(t, false)
        trackName.textSize = when (t.playerLayout) {
            AppTheme.LAYOUT_POSTER -> 27f
            AppTheme.LAYOUT_MAGAZINE -> 28f
            AppTheme.LAYOUT_MINIMAL -> 22f
            AppTheme.LAYOUT_COMPACT -> 17f
            AppTheme.LAYOUT_CINEMATIC -> 26f
            AppTheme.LAYOUT_CASSETTE -> 18f
            AppTheme.LAYOUT_SPLIT -> if (narrow) 16f else 18f
            else -> if (narrow) 19f else 21f
        }
        trackName.letterSpacing = when (t.typography) {
            AppTheme.FONT_DISPLAY -> 0.02f
            AppTheme.FONT_SERIF -> 0.01f
            AppTheme.FONT_MONO -> 0.03f
            else -> 0.005f
        }
        artistText.textSize = when (t.playerLayout) {
            AppTheme.LAYOUT_COMPACT -> 11f
            AppTheme.LAYOUT_POSTER, AppTheme.LAYOUT_MAGAZINE -> 12f
            else -> 13.5f
        }
        artistText.isAllCaps = t.playerLayout == AppTheme.LAYOUT_POSTER || t.playerLayout == AppTheme.LAYOUT_MAGAZINE
        artistText.letterSpacing = if (artistText.isAllCaps) 0.10f else 0.02f
        if (t.playerLayout == AppTheme.LAYOUT_CINEMATIC) {
            trackName.setShadowLayer(dp(8).toFloat(), 0f, dp(2).toFloat(), 0xCC000000.toInt())
            artistText.setShadowLayer(dp(6).toFloat(), 0f, dp(1).toFloat(), 0xAA000000.toInt())
        } else {
            trackName.setShadowLayer(0f, 0f, 0f, 0)
            artistText.setShadowLayer(0f, 0f, 0f, 0)
        }

        ThemeUi.styleIconButton(btnHeart, t, false, iconTint = t.playing)

        seekBar.setTheme(t)
        applyProgressStyleSafely(seekBar, t)
        seekBar.setAnimateAllowed(Motion.enabled(this, t))
        seekBar.setPlaying(PlayerEngine.isPlaying())
        timeText.setTextColor(t.textSecondary)
        counterText.setTextColor(t.textSecondary)
        durationText.setTextColor(t.textSecondary)
        timeText.typeface = ThemeUi.typeface(t, false)
        counterText.typeface = ThemeUi.typeface(t, false)
        durationText.typeface = ThemeUi.typeface(t, false)
        val timeSize = if (narrow) 11f else 12f
        timeText.textSize = timeSize
        counterText.textSize = timeSize
        durationText.textSize = timeSize

        val visAllowed = visualizerAllowed()
        val effectsOff = AppearanceSettings.effectsOff(this)
        val reduced = !Motion.enabled(this, t) || AppearanceSettings.reduceMotion(this)
        stageVis.setTheme(t)
        applyVisualizerModeSafely(stageVis, t)
        stageVis.setEffectsOff(effectsOff)
        stageVis.setReducedMotion(reduced)
        stageVis.setPlaying(PlayerEngine.isPlaying())
        barVis.setTheme(t)
        applyProgressStyleSafely(barVis, t)
        applyVisualizerModeSafely(barVis, t)
        barVis.setEffectsOff(effectsOff)
        barVis.setReducedMotion(reduced)
        barVis.setPlaying(PlayerEngine.isPlaying())
        stageVis.visibility = if (visAllowed && circularVis(t.visualizer)) View.VISIBLE else View.GONE
        barVis.visibility = if (visAllowed && linearVis(t.visualizer)) View.VISIBLE else View.GONE

        ThemeUi.styleIconButton(btnShuffle, t, false)
        ThemeUi.styleIconButton(btnPrev, t, false)
        ThemeUi.styleIconButton(btnPlay, t, true)
        ThemeUi.styleIconButton(btnNext, t, false)
        ThemeUi.styleIconButton(btnRepeat, t, false)
        ThemeUi.styleIconButton(btnStop, t, false)
        applyControlSizes()
        controlsRow.gravity = when (t.controlsAlign) {
            AppTheme.ALIGN_START -> Gravity.START
            AppTheme.ALIGN_END -> Gravity.END
            else -> Gravity.CENTER
        }
        secondaryRow.gravity = Gravity.CENTER
        ThemeUi.styleChip(timerButton, t, sleepTimerEndAt > 0L)
        timerButton.typeface = ThemeUi.typeface(t, true)

        for ((view, kind) in styledCards) {
            when (kind) {
                "hero" -> ThemeUi.styleCard(view, t, 26f, strong = true, hero = true)
                "glass" -> ThemeUi.styleCard(view, t, 24f, strong = true, elevated = true)
                "soft" -> ThemeUi.styleCard(view, t, 22f, strong = false, elevated = false)
                "outline" -> {
                    view.background = ThemeUi.glassCard(t, 18f, 90, strong = false)
                    view.clipToOutline = true
                    view.elevation = if (t.glow) dp(3).toFloat() else 0f
                }
                "magazine" -> {
                    view.background = ThemeUi.glassCard(t, 4f, 20, strong = false)
                    view.clipToOutline = true
                    view.elevation = 0f
                }
                "divider" -> view.background = ThemeUi.rounded(t.accent, 100f)
                else -> {
                    view.background = null
                    view.elevation = 0f
                }
            }
        }

        lastTrackBar.background = ThemeUi.glassCard(t, 20f, 60, strong = true)
        lastTrackName.setTextColor(t.textPrimary)
        lastTrackName.typeface = ThemeUi.typeface(t, false)
        ThemeUi.styleIconButton(btnLastPlay, t, true)
        ThemeUi.styleIconButton(btnLastClose, t, false)

        refreshControlStates()
        updateHeart()
        updateTimerUi()
        updateDynamicPalette()
    }

    private fun applyControlSizes() {
        val narrow = isNarrow()
        val dScale = when (theme.density) {
            AppTheme.DENSITY_COMPACT -> 0.88f
            AppTheme.DENSITY_SPACIOUS -> 1.06f
            else -> 1f
        }
        val play = dp(((if (narrow) 60f else 72f) * dScale).toInt().coerceIn(52, 82))
        val side = dp(((if (narrow) 42f else 48f) * dScale).toInt().coerceIn(36, 56))
        val small = dp(((if (narrow) 36f else 42f) * dScale).toInt().coerceIn(32, 48))
        setViewSize(btnPlay, play)
        setViewSize(btnPrev, side)
        setViewSize(btnNext, side)
        setViewSize(btnShuffle, small)
        setViewSize(btnRepeat, small)
        setIconPadding(btnPlay, (play * 0.27f).toInt())
        setIconPadding(btnPrev, (side * 0.26f).toInt())
        setIconPadding(btnNext, (side * 0.26f).toInt())
        setIconPadding(btnShuffle, (small * 0.25f).toInt())
        setIconPadding(btnRepeat, (small * 0.25f).toInt())
        setIconPadding(btnStop, dp(10))
        setIconPadding(btnHeart, dp(10))
    }

    private fun setViewSize(v: View, px: Int) {
        val lp = v.layoutParams ?: return
        if (lp.width != px || lp.height != px) {
            lp.width = px
            lp.height = px
            v.layoutParams = lp
        }
    }

    private fun setIconPadding(v: ImageButton, px: Int) {
        v.setPadding(px, px, px, px)
    }

    companion object {
        private const val TAG = "MainActivity"
        private const val MATCH_PARENT = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
