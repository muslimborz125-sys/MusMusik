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

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var rootFrame: FrameLayout
    private lateinit var backgroundView: BackgroundView
    private lateinit var sceneScrim: PlayerSceneScrim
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
    private val draft by lazy {
        intent.getStringExtra(EXTRA_DRAFT)?.let { ThemeManager.importTheme(it) }
    }
    private var builtSignature = ""
    private val styledCards = ArrayList<Pair<View, String>>()
    private var jacket: ArtworkView? = null
    private var lastPresentedUri: String? = null
    private var displayDuration = 0
    private var wasPlaying = false
    private var shownFav = false
    private val sleepTimerEndAt get() = PlayerEngine.sleepDeadline
    private var displayedSeconds = -1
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
                    if (!seekBar.isDragging) {
                        val elapsed = formatTime(position)
                        if (timeText.text != elapsed) timeText.text = elapsed
                    }
                    artwork.setPlaybackFraction(seekBar.progress().toFloat()/duration)
                    if (displayDuration != duration) {
                        durationText.text = formatTime(duration)
                        displayDuration = duration
                    }
                }
                val playing = PlayerEngine.isPlaying()
                if (playing != wasPlaying) {
                    wasPlaying = playing
                    btnPlay.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
                    applyPlaybackVisualState(playing)
                }
                if (playing && !AudioVisualizerEngine.isActive) attachVisualizer()
            }
            if (sleepTimerEndAt != 0L || displayedSeconds != 0) updateTimerUi()
            handler.postDelayed(this, 250)
        }
    }

    private fun formatTime(ms: Int): String {
        val totalSeconds = (ms / 1000).coerceAtLeast(0)
        return String.format(java.util.Locale.US, "%d:%02d", totalSeconds / 60, totalSeconds % 60)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun screenWidthDp(): Float = resources.configuration.screenWidthDp.toFloat()
    private fun isNarrow(): Boolean = screenWidthDp() <= 360f
    private fun compactComposition(): Boolean = screenWidthDp() < 340f ||
        resources.configuration.screenHeightDp < 700 || resources.configuration.fontScale >= 1.3f

    private fun sceneSubjectFirst(t: AppTheme): Boolean = t.playerLayout == StudioCollection.SCENE &&
        t.backgroundStyle in setOf("silver_lines","scene_e4","scene_d2")

    private fun compactTransport(t: AppTheme): Boolean = compactComposition() ||
        (isNarrow() && t.playerLayout == StudioCollection.TYPE) || sceneSubjectFirst(t)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("musmusik", MODE_PRIVATE)
        PlayerEngine.init(this)
        rootFrame = FrameLayout(this)
        backgroundView = BackgroundView(this)
        rootFrame.addView(backgroundView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        sceneScrim = PlayerSceneScrim(this)
        rootFrame.addView(sceneScrim, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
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
        theme = draft ?: ThemeManager.current(this)
        val sig = themeSignature(theme)
        if (sig != builtSignature) {
            builtSignature = sig
            rebuildLayout(theme)
            Motion.animateIn(content, theme, distanceDp = 12f)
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
        handler.removeCallbacks(clearFeedback)
        clearFeedback.run()
        if (::artwork.isInitialized) applyPlaybackVisualState(false)
        AudioVisualizerEngine.release()
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(updater)
    }

    private fun themeSignature(t: AppTheme): String = t.toString() + "|" +
        AppearanceSettings.performanceMode(this) + "|" + AppearanceSettings.visualizerEnabled(this)

    private fun visualizerAllowed(): Boolean =
        theme.visualizer != AppTheme.VIS_OFF &&
            AppearanceSettings.visualizerEnabled(this) &&
            !AppearanceSettings.effectsOff(this)

    // A reactive timeline can display the live signal without a second visualizer.
    private fun needsAudioSignal(): Boolean {
        if (visualizerAllowed()) return true
        if (!AppearanceSettings.visualizerEnabled(this) || AppearanceSettings.effectsOff(this) ||
            !Motion.enabled(this, theme)) return false
        return when (theme.progressStyle) {
            AppTheme.PROGRESS_PULSE, AppTheme.PROGRESS_WAVE, AppTheme.PROGRESS_WAVE_ANIMATED,
            AppTheme.PROGRESS_SPECTRUM, AppTheme.PROGRESS_SPECTRUM_RADAR,
            AppTheme.PROGRESS_BLOCKS_DYNAMIC -> true
            else -> false
        }
    }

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
        if (!askedAudio && PlayerEngine.isPrepared && (needsAudioSignal() ||
            (theme.miniStyle == "pulse" && AppearanceSettings.visualizerEnabled(this) && Motion.enabled(this, theme))) && !hasAudioPermission()) {
            askedAudio = true
            missing.add(Manifest.permission.RECORD_AUDIO)
        }
        if (missing.isNotEmpty()) requestPerms.launch(missing.toTypedArray())
    }

    private fun attachVisualizer() {
        val ready = needsAudioSignal() && PlayerEngine.isPrepared && PlayerEngine.isPlaying() && hasAudioPermission()
        val active = ready && AudioVisualizerEngine.attach(this, PlayerEngine.audioSessionId())
        if (!ready && AudioVisualizerEngine.isActive) AudioVisualizerEngine.release()
        stageVis.setPlaying(active)
        barVis.setPlaying(active)
        seekBar.setSignalAvailable(active)
        backgroundView.setSignalAvailable(active)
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

    private var notice: TextView? = null
    private val clearFeedback = Runnable {
        notice?.let { rootFrame.overlay.remove(it) }
        notice = null
    }

    private fun feedback(anchor: View, message: String) {
        handler.removeCallbacks(clearFeedback)
        clearFeedback.run()
        anchor.announceForAccessibility(message)
        if (rootFrame.width == 0) return
        // Overlay has no input target or layout weight. Keep the time and actions visible.
        val area = android.graphics.Rect(0, 0, anchor.width, anchor.height)
        rootFrame.offsetDescendantRectToMyCoords(anchor, area)
        val label = TextView(this).apply {
            text = message
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = ThemeUi.rounded(ThemeUi.withAlpha(theme.surface, 247), 16f)
            setTextColor(ThemeUi.readable(theme.textPrimary, theme.surface))
            measure(View.MeasureSpec.makeMeasureSpec(rootFrame.width - dp(24), View.MeasureSpec.AT_MOST),
                View.MeasureSpec.UNSPECIFIED)
        }
        val left = (area.centerX() - label.measuredWidth / 2)
            .coerceIn(dp(12),rootFrame.width - dp(12) - label.measuredWidth)
        // Find the closest free vertical gap above the controls. Decks and
        // posters put the title on opposite sides of the album.
        val avoid = listOf(controlsRow, secondaryRow, titleRow, timesRow, seekBar, topBar)
            .filter { it.isShown }.map {
                val rect = android.graphics.Rect(0, 0, it.width, it.height)
                rootFrame.offsetDescendantRectToMyCoords(it, rect)
                rect
            }.sortedByDescending { it.bottom }
        var bottom = minOf(area.top, rootFrame.height) - dp(4)
        for (box in avoid) {
            if (box.bottom <= bottom - label.measuredHeight) break
            if (box.top < bottom) bottom = box.top - dp(4)
        }
        if (bottom < label.measuredHeight) bottom = dp(60) + label.measuredHeight
        label.layout(left,bottom - label.measuredHeight,left + label.measuredWidth,bottom)
        rootFrame.overlay.add(label)
        notice = label
        handler.postDelayed(clearFeedback, 1600L)
    }

    private fun onRepeatClicked() {
        feedback(btnRepeat, when (PlayerEngine.cycleRepeat()) {
            PlayerEngine.REPEAT_QUEUE -> "Повтор очереди"
            PlayerEngine.REPEAT_ONE -> "Повтор трека"
            else -> "Без повтора"
        })
        refreshControlStates()
    }

    private fun onShuffleClicked() {
        PlayerEngine.toggleShuffle()
        feedback(btnShuffle, if (PlayerEngine.isShuffled()) "Вразброс" else "По порядку")
        refreshControlStates()
    }

    private fun toggleFavorite() {
        val uri = PlayerEngine.currentUri() ?: return
        PlayerEngine.toggleFavorite()
        updateHeart()
        feedback(btnHeart, if (isFav(uri)) "В избранном" else "Из избранного убрано")
    }

    private fun savePosition(pos: Int) {
        prefs.edit().putInt("last_pos", pos).apply()
    }

    private fun isFav(uri: String): Boolean = prefs.getBoolean("fav_$uri", false)

    private fun updateHeart() {
        val uri = PlayerEngine.currentUri()
        val etched = Atelier.custom(theme.controlFinish)
        val ink = if (etched) MaterialFace.symbol(theme,false) else theme.textPrimary
        if (uri == null) {
            btnHeart.setColorFilter(ink)
            btnHeart.alpha = 0.5f
            btnHeart.setImageResource(R.drawable.heart_empty)
            shownFav = false
            return
        }
        val fav = isFav(uri)
        if (fav != shownFav) {
            shownFav = fav
            btnHeart.setImageResource(if (fav) R.drawable.heart_filled else R.drawable.heart_empty)
        }
        btnHeart.setColorFilter(when {
            !fav -> ink
            etched -> MaterialFace.symbol(theme,false,theme.playing)
            else -> theme.playing
        })
        btnHeart.alpha = if (fav) 1f else 0.92f
        btnHeart.contentDescription = if (fav) "Убрать из избранного" else "Добавить в избранное"
    }

    private fun refreshControlStates() {
        btnShuffle.isSelected = PlayerEngine.isShuffled()
        btnRepeat.isSelected = PlayerEngine.repeatMode() != PlayerEngine.REPEAT_OFF
        btnShuffle.contentDescription = if (btnShuffle.isSelected) "Играть по порядку" else "Перемешать"
        btnRepeat.contentDescription = when (PlayerEngine.repeatMode()) {
            PlayerEngine.REPEAT_QUEUE -> "Повтор очереди"
            PlayerEngine.REPEAT_ONE -> "Повтор трека"
            else -> "Повтор выключен"
        }
        if (theme.isStandard) {
            for (button in listOf(btnShuffle, btnRepeat)) {
                button.imageTintList = android.content.res.ColorStateList.valueOf(
                    if (button.isSelected) theme.accent else theme.textPrimary)
            }
        }
        btnShuffle.alpha = if (btnShuffle.isSelected) 1f else 0.92f
        when (PlayerEngine.repeatMode()) {
            PlayerEngine.REPEAT_OFF -> {
                btnRepeat.setImageResource(R.drawable.ic_repeat)
                btnRepeat.alpha = 0.92f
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
        backgroundView.setPlaying(playing)
        btnPlay.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
        btnPlay.contentDescription = if (playing) "Пауза" else "Играть"
        if (playing) attachVisualizer() else {
            stageVis.setPlaying(false)
            barVis.setPlaying(false)
            seekBar.setSignalAvailable(false)
            AudioVisualizerEngine.release()
        }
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
            val uri = PlayerEngine.currentUri()
            if (uri != lastPresentedUri && lastPresentedUri != null) {
                Motion.animateIn(artwork, theme, distanceDp = 6f, trackChange = true)
                Motion.animateIn(titleBlock, theme, distanceDp = 5f)
            }
            if (uri != lastPresentedUri) {
                collapseTrackTitle()
            }
            lastPresentedUri = uri
            val identity = uri ?: PlayerEngine.title.ifBlank { "MusMusik" }
            val artLabel = PlayerEngine.title.ifBlank { identity }
            jacket?.setCover(PlayerEngine.cover, artLabel)
            if (theme.playerLayout == StudioCollection.IMMERSIVE) {
                backgroundView.setAlbumBackground(PlayerEngine.cover, identity)
            } else backgroundView.setAlbumBackground(null)
            trackName.text = PlayerEngine.title
            artistText.text = PlayerEngine.artist ?: ""
            artwork.setCover(PlayerEngine.cover, artLabel)
            lastTrackBar.visibility = View.GONE
            counterText.text = if (PlayerEngine.queueSize() > 0) "${PlayerEngine.queuePos + 1}/${PlayerEngine.queueSize()}" else ""
            wasPlaying = PlayerEngine.isPlaying()
            applyPlaybackVisualState(wasPlaying)
            refreshControlStates()
            updateDynamicPalette()
            maybeRequestPermissions()
            attachVisualizer()
        } else {
            lastPresentedUri = null
            jacket?.setCover(null, "MusMusik")
            backgroundView.setAlbumBackground(null, if (theme.playerLayout == StudioCollection.IMMERSIVE) theme.id else null)
            trackName.text = "Трек не выбран"
            artistText.text = ""
            timeText.text = "0:00"
            durationText.text = "0:00"
            displayDuration = 0
            counterText.text = ""
            artwork.setPlaybackFraction(0f)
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
        val useDynamic = theme.dynamicCover || AppearanceSettings.dynamicCover(this) ||
            (theme.playerLayout == StudioCollection.IMMERSIVE && theme.backgroundStyle != AppTheme.BG_BLACK)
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
            .showThemed(theme)
    }

    private fun setSleepTimer(minutes: Int) {
        PlayerEngine.setSleepTimer(minutes)
        displayedSeconds = -1
        val message = if (minutes > 0) "Пауза через " + minutes + " мин" else "Таймер сна выключен"
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        updateTimerUi()
    }

    private fun styleTimer(t: AppTheme, active: Boolean) {
        val ink = if(active) ThemeCustomization.contrastText(t.accent)
            else ThemeUi.readable(t.textPrimary,t.background,4.5)
        timerButton.background = android.graphics.drawable.InsetDrawable(
            KeyArt.timer(t, active, resources.displayMetrics.density), 0, dp(6), 0, dp(6))
        timerButton.setTextColor(ink)
        timerButton.elevation = 0f
        val clock = androidx.appcompat.content.res.AppCompatResources
            .getDrawable(this, R.drawable.ic_sleep_timer)?.mutate()
        clock?.setTint(ink)
        timerButton.setCompoundDrawablesRelativeWithIntrinsicBounds(clock,null,null,null)
        timerButton.compoundDrawablePadding = dp(6)
    }

    private fun updateTimerUi() {
        if (!::timerButton.isInitialized) return
        val left = (sleepTimerEndAt - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        val seconds = ((left + 999L) / 1000L).toInt()
        if (displayedSeconds == seconds) return
        if (displayedSeconds <= 0 || seconds == 0) styleTimer(theme, seconds > 0)
        displayedSeconds = seconds
        timerButton.text = if (seconds > 0)
            String.format(java.util.Locale.US, "Таймер %d:%02d", seconds / 60, seconds % 60) else "Таймер"
    }

    // ───────────────────────── component setup ─────────────────────────

    private fun makeIcon(res: Int, desc: String, click: () -> Unit): ImageButton =
        PlayerButton(this).apply {
            setImageResource(res)
            contentDescription = desc
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = null
            isSoundEffectsEnabled = false
            setOnClickListener {
                val look = this@MainActivity.theme
                TouchFeedback.trigger(this, look, id == R.id.btnPlay || id == R.id.btnStop)
                Motion.press(this, look)
                click()
            }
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
            if (draft != null) finish() else startActivity(Intent(this@MainActivity, ThemeSettingsActivity::class.java))
        }
        if (draft != null) btnTheme.contentDescription = "Вернуться к редактированию"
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
        titleBlock.setOnClickListener {
            val expand = trackName.maxLines != Int.MAX_VALUE
            if (expand) {
                trackName.maxLines = Int.MAX_VALUE
                artistText.maxLines = Int.MAX_VALUE
                trackName.ellipsize = null
                artistText.ellipsize = null
            } else collapseTrackTitle()
        }

        seekBar = WaveSeekBar(this).apply { id = R.id.seekBar }
        seekBar.setOnSeekListener(object : WaveSeekBar.OnSeekListener {
            override fun onSeek(progress: Int, fromUser: Boolean) {
                if (fromUser && PlayerEngine.isPrepared) {
                    timeText.text = formatTime(progress)
                    artwork.setPlaybackFraction(progress.toFloat()/PlayerEngine.duration().coerceAtLeast(1))
                }
            }
            override fun onStopTracking() {
                if (PlayerEngine.isPrepared) {
                    TouchFeedback.trigger(seekBar, theme)
                    AudioVisualizerEngine.clearSignal()
                    PlayerEngine.seekTo(seekBar.progress())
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
        btnStop = makeIcon(R.drawable.ic_stop, "Остановить воспроизведение") { onStopClicked() }.apply {
            id = R.id.btnStop
            androidx.appcompat.widget.TooltipCompat.setTooltipText(this, contentDescription)
        }
        timerButton = TextView(this).apply {
            text = "Таймер"
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(dp(12), 0, dp(12), 0)
            minHeight = dp(48)
            setSingleLine(true)
            isSoundEffectsEnabled = false
            setOnClickListener {
                TouchFeedback.trigger(this, this@MainActivity.theme)
                showTimerDialog()
            }
        }
        secondaryRow.addView(btnHeart, LinearLayout.LayoutParams(dp(48), dp(48)))
        secondaryRow.addView(timerButton, LinearLayout.LayoutParams(WRAP, WRAP).apply {
            marginStart = dp(12)
            marginEnd = dp(12)
        })
        secondaryRow.addView(btnStop, LinearLayout.LayoutParams(dp(48), dp(48)))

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
        lastTrackBar.addView(btnLastPlay, LinearLayout.LayoutParams(dp(48), dp(48)))
        lastTrackBar.addView(btnLastClose, LinearLayout.LayoutParams(dp(48), dp(48)))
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

    private fun headerLabel(t: AppTheme): String = when {
        draft != null -> "Примерка · " + t.name
        t.isStandard -> "Сейчас играет"
        t.coverStyle == "tape_deck" -> "CASSETTE  /  A"
        t.playerLayout == StudioCollection.DECK && t.backgroundStyle != AppTheme.BG_BLUEPRINT -> "MUS / HI-FI"
        t.playerLayout == StudioCollection.TYPE && t.controlFinish == "swiss" -> "SWISS GRID"
        t.controlFinish == "marble" -> t.name
        t.playerLayout == StudioCollection.TYPE -> "MUSMUSIK  /  LP"
        else -> t.name
    }

    private fun circularVis(mode: String): Boolean =
        mode != AppTheme.VIS_OFF && !linearVis(mode)

    private fun barHeightDp(t: AppTheme): Int {
        val short = compactComposition()
        if(t.visualizer=="meter") return if(short && t.controlFinish=="bakelite") 64 else 88
        if(short && t.visualizer=="vaults") return 29
        if (resources.configuration.fontScale >= 1.3f && t.visualizer != "meter")
            return if (t.playerLayout == StudioCollection.TYPE) 26 else 34
        return when (t.playerLayout) {
            AppTheme.LAYOUT_HERO -> 62
            StudioCollection.TYPE -> if (short || isNarrow() || resources.configuration.fontScale >= 1.3f) 26 else 54
            StudioCollection.STATION -> 38
            StudioCollection.SCENE -> if (short) 38 else 46
            AppTheme.LAYOUT_CINEMATIC -> 72
            AppTheme.LAYOUT_COMPACT -> 40
            AppTheme.LAYOUT_MINIMAL -> 34
            AppTheme.LAYOUT_CASSETTE -> 40
            AppTheme.LAYOUT_POSTER -> 50
            else -> 54
        }
    }

    private fun seekHeightDp(style: String) = if (style == "sail" || style == "lava") 54 else 48

    private fun computeCoverSize(t: AppTheme): Int {
        val scale = resources.displayMetrics.density
        val height = resources.configuration.screenHeightDp
        val measuredCover = coverPixels(t, screenWidthDp() * scale, height * scale, scale)
        val cover = if (!t.isStandard && resources.configuration.fontScale >= 1.3f)
            (measuredCover * .72f).toInt().coerceAtLeast(dp(42)) else measuredCover
        val largeText = (resources.configuration.fontScale - 1f).coerceIn(0f, .8f)
        val reserved = when {
            t.playerLayout == StudioCollection.TYPE -> if (isNarrow()) 534 else if(compactComposition()) 506 else 475
            t.isStandard && t.playerLayout == AppTheme.LAYOUT_HERO -> if (height < 720) 465 else 440
            else -> return cover
        }
        return minOf(cover, dp((height - reserved - largeText * 130).toInt().coerceAtLeast(92)))
    }

    private fun prepareTopBar(t: AppTheme) {
        detachView(topBar)
        topBar.removeAllViews()
        headerText.text = headerLabel(t)
        topBar.addView(btnBack, LinearLayout.LayoutParams(dp(48), dp(48)))
        topBar.addView(headerText, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
            marginStart = dp(6); marginEnd = dp(6)
        })
        topBar.addView(btnTheme, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(6) })
        topBar.addView(btnQueue, LinearLayout.LayoutParams(dp(48), dp(48)))
    }

    private fun prepareControlsRow(t: AppTheme) {
        detachView(controlsRow)
        controlsRow.removeAllViews()
        val narrow = isNarrow()
        val playMargin = if (screenWidthDp() < 340) 0 else if (narrow) 4 else 8
        controlsRow.addView(btnShuffle, LinearLayout.LayoutParams(dp(48), dp(48)))
        controlsRow.addView(btnPrev, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(4) })
        controlsRow.addView(btnPlay, LinearLayout.LayoutParams(dp(72), dp(72)).apply {
            marginStart = dp(playMargin); marginEnd = dp(playMargin)
        })
        controlsRow.addView(btnNext, LinearLayout.LayoutParams(dp(48), dp(48)))
        controlsRow.addView(btnRepeat, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(4) })
        controlsRow.gravity = Gravity.CENTER_VERTICAL or when (t.controlsAlign) {
            AppTheme.ALIGN_START -> Gravity.START
            AppTheme.ALIGN_END -> Gravity.END
            else -> Gravity.CENTER
        }
    }

    // ───────────────────────── layout composition ─────────────────────────

    private fun rebuildLayout(t: AppTheme) {
        detachShared()
        jacket = null
        styledCards.clear()
        content.removeAllViews()
        val narrow = isNarrow()
        val hPad = if (screenWidthDp() < 340) 8 else if (narrow) 12 else 16
        val topPad = when (t.density) {
            AppTheme.DENSITY_COMPACT -> 8
            AppTheme.DENSITY_SPACIOUS -> 16
            else -> 12
        }
        content.setPadding(dp(hPad), dp(topPad), dp(hPad), dp(24))
        content.gravity = Gravity.CENTER_HORIZONTAL
        val coverSizePx = computeCoverSize(t)
        artwork.setForcedStyle(null)
        prepareTopBar(t)
        titleRow.setPadding(0, 0, 0, 0)
        detachView(btnHeart)
        if (t.isStandard && t.playerLayout == AppTheme.LAYOUT_HERO) {
            titleRow.addView(btnHeart, LinearLayout.LayoutParams(dp(48), dp(48)))
        } else {
            secondaryRow.addView(btnHeart, 0, LinearLayout.LayoutParams(dp(48), dp(48)))
        }

        val radial = circularVis(t.visualizer) && visualizerAllowed()
        val dial = t.hasDial
        val available = dp(screenWidthDp().toInt() - 2 * hPad)
        val monitor = t.hifiDeck && resources.configuration.screenHeightDp >= 720
        val maxStage = if (monitor) minOf((available*.66f).toInt(),dp(resources.configuration.screenHeightDp-553))
        else if (t.botanicalSplit) (available * .50f).toInt()
        else if (t.wideSceneArt) (available * (if (compactComposition() || sceneSubjectFirst(t)) .335f else
            PlayerSceneScrim.sideCoverFraction(t, resources.configuration.fontScale))).toInt()
        else if (t.hifiDeck || t.stoneSplit) (available * .51f).toInt()
        else when (t.playerLayout) {
            StudioCollection.SLEEVE -> (available * .66f).toInt()
            StudioCollection.DECK, StudioCollection.SCENE, StudioCollection.STATION,
            StudioCollection.IMMERSIVE, AppTheme.LAYOUT_COMPACT, StudioCollection.REACTOR ->
                (available * (if (compactComposition() || sceneSubjectFirst(t)) .31f else PlayerSceneScrim.sideCoverFraction(t, resources.configuration.fontScale))).toInt()
            AppTheme.LAYOUT_SPLIT -> (available * (if(compactComposition()) .37f else PlayerSceneScrim.sideCoverFraction(t, resources.configuration.fontScale))).toInt()
            AppTheme.LAYOUT_VINYL, AppTheme.LAYOUT_GLASS, AppTheme.LAYOUT_CASSETTE -> available - dp(28)
            AppTheme.LAYOUT_MAGAZINE, AppTheme.LAYOUT_POSTER -> available - dp(18)
            else -> available
        }.coerceAtLeast(dp(42))
        // Reserve space for two title lines and both control rows even with a radial field.
        val height = resources.configuration.screenHeightDp
        val budget = if (!KeyArt.supports(t)) maxStage else when (t.playerLayout) {
            StudioCollection.GALLERY -> dp(height - if (compactComposition()) 501 else 478)
            StudioCollection.ORBIT -> dp(height - if(t.controlFinish=="filigree") 478 else 450)
            AppTheme.LAYOUT_CIRCLE -> dp(height - if(compactComposition()) 461 else 455)
            AppTheme.LAYOUT_CASSETTE -> dp(height - 505)
            AppTheme.LAYOUT_GLASS -> dp(height - 482)
            AppTheme.LAYOUT_HERO -> dp(height - if(compactComposition()) 476 else 469)
            StudioCollection.TYPE -> dp(height - if(t.controlFinish=="swiss" && !linearVis(t.visualizer)) 474 else if(compactTransport(t)) 525 else 501)
            AppTheme.LAYOUT_MINIMAL -> dp(height - if(linearVis(t.visualizer)) (if(compactComposition()) 471 else 452) else if(compactComposition()) 444 else 425)
            AppTheme.LAYOUT_MAGAZINE -> dp(height - if(linearVis(t.visualizer)) (if(compactComposition()) 521 else 497) else if(compactComposition()) 472 else 443)
            else -> maxStage
        }.coerceAtLeast(dp(76))
        // Keep a real text column beside the malachite, leaf and fabric sleeves.
        val split = t.playerLayout == AppTheme.LAYOUT_SPLIT
        val artLimit = if (split) {
            val textDp = if (resources.configuration.fontScale >= 1.3f) 212 else 180
            (available - dp(textDp + 10)).coerceAtLeast(dp(86))
        } else maxStage
        val stageW = minOf(artLimit, maxStage, budget, when {
            dial -> (coverSizePx * (if (radial) 1.52f else 1.23f)).toInt()
            radial -> (coverSizePx * 1.32f).toInt()
            else -> coverSizePx + dp(6)
        })
        val dialSize = (stageW * if (radial) .78f else 1f).toInt()
        val stageSize = when {
            dial -> (dialSize * t.dialCoverFraction()).toInt()
            radial -> (stageW * (if(compactComposition()) .66f else PlayerSceneScrim.radialCoverFraction(t))).toInt()
            else -> minOf(coverSizePx, stageW)
        }
        val barH = dp(barHeightDp(t))
        val linear = linearVis(t.visualizer) && visualizerAllowed()

        fun matchWrap(top: Int = 0): LinearLayout.LayoutParams =
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP).apply { topMargin = dp(top) }

        fun add(view: View, params: LinearLayout.LayoutParams) = content.addView(view, params)

        fun stageFrame(): FrameLayout {
            detachView(stageVis)
            detachView(artwork)
            val stage = FrameLayout(this)
            stage.addView(stageVis, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            stage.addView(artwork, FrameLayout.LayoutParams(stageSize, stageSize, Gravity.CENTER))
            if (dial) {
                stage.addView(seekBar, FrameLayout.LayoutParams(dialSize, dialSize, Gravity.CENTER))
            }
            stage.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                if (radial && stageVis.width > 0) {
                    val radius = if (dial) dialSize * .455f else stageSize * .477f
                    stageVis.setStage(stageVis.width / 2f, stageVis.height / 2f, radius)
                }
            }
            return stage
        }

        fun progressBlock(): LinearLayout {
            if (!dial) detachView(seekBar)
            detachView(timesRow)
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(1), 0, dp(1), dp(3))
            }
            if (!dial) col.addView(seekBar, LinearLayout.LayoutParams(MATCH_PARENT, dp(seekHeightDp(t.progressStyle))))
            if (dial) col.visibility = View.GONE
            else col.addView(timesRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP))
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

        fun space(weight: Float = 1f, minHeight: Int = 0) {
            add(View(this), LinearLayout.LayoutParams(MATCH_PARENT, dp(minHeight), weight))
        }

        fun transport() {
            prepareControlsRow(t)
            add(controlsRow, matchWrap(10))
        }

        fun titleWithCover(right: Boolean = false, parent: LinearLayout = content) {
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            val art = stageFrame()
            val artWidth = stageW
            val labelParams = LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                val gap = dp(if(compactComposition() || sceneSubjectFirst(t)) 8 else 12)
                if (right) marginEnd = gap else marginStart = gap
            }
            if (right) row.addView(titleRow, labelParams)
            row.addView(art, LinearLayout.LayoutParams(artWidth, artWidth))
            if (!right) row.addView(titleRow, labelParams)
            parent.addView(row, matchWrap(6))
        }

        fun rule() {
            val line = View(this)
            line.setBackgroundColor(ThemeUi.withAlpha(t.textPrimary, 106))
            add(line, LinearLayout.LayoutParams(MATCH_PARENT, dp(1).coerceAtLeast(1)).apply { topMargin = dp(10) })
        }

        when (t.playerLayout) {
            StudioCollection.SCENE, StudioCollection.IMMERSIVE -> {
                add(topBar, matchWrap())
                space(1f, if(sceneSubjectFirst(t)) 48 else if (height < 700) 12 else 30)
                if (t.playerLayout == StudioCollection.IMMERSIVE || t.backgroundStyle == "silver_lines") {
                    addBar(0)
                    titleWithCover(true)
                } else {
                    titleWithCover(right = t.backgroundStyle in rightAlignedScenes)
                    addBar(0)
                }
                add(progressBlock(), matchWrap(3))
                transport()
                addSecondary(content, 12)
                addLast()
            }
            StudioCollection.STATION -> {
                add(topBar, matchWrap())
                space(1f, if (height < 700) 12 else 36)
                val desk = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(6), dp(4), dp(6), dp(6))
                    background = ThemeUi.gradient(Color.TRANSPARENT, ThemeUi.withAlpha(t.backgroundEnd, 125))
                }
                titleWithCover(parent = desk)
                if (linear) desk.addView(barVis, LinearLayout.LayoutParams(MATCH_PARENT, barH))
                desk.addView(progressBlock(), matchWrap())
                prepareControlsRow(t)
                desk.addView(controlsRow, matchWrap(2))
                addSecondary(desk, 4)
                add(desk, matchWrap())
                addLast()
            }
            StudioCollection.REACTOR -> {
                add(topBar, matchWrap())
                val nameplate = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(10), dp(6), dp(10), dp(6))
                    background = ThemeUi.gradient(ThemeUi.withAlpha(t.background, 166), ThemeUi.withAlpha(t.background, 0), android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT)
                }
                addTitle(nameplate)
                add(nameplate, matchWrap(8))
                space(1f, if (height < 700) 12 else 24)
                val bank = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
                bank.addView(stageFrame(), LinearLayout.LayoutParams(stageW, stageW))
                if (linear) bank.addView(barVis, LinearLayout.LayoutParams(0, barH, 1f).apply { marginStart = dp(12) })
                add(bank, matchWrap())
                transport()
                add(progressBlock(), matchWrap(8))
                addSecondary(content, 6)
                addLast()
            }
            StudioCollection.DECK -> {
                add(topBar, matchWrap())
                space(if(t.hifiDeck) .35f else .54f, 10)
                if (monitor) {
                    add(stageFrame(), LinearLayout.LayoutParams(stageW,stageW).apply { gravity=Gravity.CENTER_HORIZONTAL })
                    addTitle(content,12)
                } else titleWithCover(right = t.backgroundStyle == "scene_f4")
                space(.46f, 8)
                rule()
                addBar(12)
                add(progressBlock(), matchWrap(8))
                transport()
                addSecondary(content, 8)
                addLast()
            }
            StudioCollection.ORBIT -> {
                add(topBar, matchWrap())
                space(if(t.submerged) .08f else .65f, 6)
                val orbit = stageFrame()
                add(orbit, LinearLayout.LayoutParams(stageW, stageW).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                })
                space(.6f, 4)
                addTitle(content, 6)
                addBar(2)
                add(progressBlock(), matchWrap(8))
                transport()
                addSecondary(content, 8)
                addLast()
            }
            StudioCollection.GALLERY -> {
                add(topBar, matchWrap())
                space(1f, if (height < 700 && KeyArt.supports(t)) 4 else 26)
                val museum = stageFrame()
                add(museum, LinearLayout.LayoutParams(stageW, stageW).apply {
                    gravity = if (t.backgroundStyle in listOf("scene_b1", "scene_g6", "scene_c2")) Gravity.END else Gravity.START
                })
                addTitle(content, 4)
                addBar(4)
                add(progressBlock(), matchWrap(6))
                transport()
                addSecondary(content, 6)
                addLast()
            }
            StudioCollection.TYPE -> {
                add(topBar, matchWrap())
                rule()
                addTitle(content, if (height < 700 || narrow) 4 else 12)
                space(.55f, 8)
                val art = stageFrame()
                add(art, LinearLayout.LayoutParams(stageW, stageW).apply { gravity = Gravity.END })
                space(.45f, 6)
                rule()
                addBar(4)
                transport()
                add(progressBlock(), matchWrap(12))
                addSecondary(content, 10)
                addLast()
            }
            StudioCollection.SLEEVE -> {
                add(topBar, matchWrap())
                space(.7f, 10)
                val record = FrameLayout(this)
                record.addView(stageFrame(), FrameLayout.LayoutParams(stageW, stageW, Gravity.END or Gravity.CENTER_VERTICAL))
                jacket = ArtworkView(this).also {
                    it.setTheme(t)
                    it.setForcedStyle(AppTheme.COVER_STYLE_PLAIN)
                    it.setAnimateAllowed(false)
                    it.rotation = -5f
                    val side = (stageSize * .93f).toInt()
                    record.addView(it, FrameLayout.LayoutParams(side, side, Gravity.START or Gravity.CENTER_VERTICAL))
                }
                if (dial) record.getChildAt(0).bringToFront()
                add(record, LinearLayout.LayoutParams(MATCH_PARENT, stageW + dp(8)))
                space(.6f, 8)
                addTitle(content)
                rule()
                addBar(2)
                add(progressBlock(), matchWrap(4))
                transport()
                addSecondary(content, 6)
                addLast()
            }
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
                add(topBar, matchWrap())
                if (t.isStandard) space(.4f, 4)
                add(stageFrame(), LinearLayout.LayoutParams(MATCH_PARENT, stageW).apply { topMargin = dp(4) })
                addBar(4)
                if (t.isStandard) {
                    space(.3f, 8)
                    titleRow.setPadding(dp(9), 0, 0, 0)
                    addTitle(content)
                } else {
                    val info = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(14), dp(14), dp(14), dp(14))
                    }
                    addTitle(info)
                    styledCards.add(info to "hero")
                    add(info, matchWrap(10))
                }
                add(progressBlock(), matchWrap(if (t.isStandard) 0 else 8))
                prepareControlsRow(t)
                add(controlsRow, matchWrap(12))
                if (t.isStandard) space(.3f)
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
                if (narrow) info.setPadding(dp(6),dp(4),dp(6),dp(4))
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
                add(topBar, matchWrap())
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
                styledCards.add(progress to "none")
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
                val panel = GlassPanel(this, backgroundView).apply {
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
                styledCards.add(panel to "lens")
                add(panel, matchWrap(8))
                addLast()
            }
            AppTheme.LAYOUT_POSTER -> {
                add(topBar, matchWrap(0))
                addTitle(content, 8)
                val frame = FrameLayout(this).apply { setPadding(dp(8), dp(8), dp(8), dp(8)) }
                val stage = stageFrame()
                frame.addView(stage, FrameLayout.LayoutParams(MATCH_PARENT, stageW, Gravity.CENTER))
                styledCards.add(frame to "none")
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
                styledCards.add(progress to "none")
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
                styledCards.add(progress to "none")
                add(progress, matchWrap(8))
                prepareControlsRow(t)
                add(controlsRow, matchWrap(12))
                addSecondary(content, 4)
                addLast()
            }
        }
        // Follow the cover through embedded rows, jackets and framed layouts.
        if (dial) {
            var anchor = seekBar.parent as View
            while ((anchor.parent as? LinearLayout)?.orientation != LinearLayout.VERTICAL) {
                anchor = anchor.parent as View
            }
            val group = anchor.parent as LinearLayout
            val wide = resources.configuration.fontScale > 1.15f
            val clockWidth = if (wide) MATCH_PARENT else minOf(available - group.paddingLeft - group.paddingRight,
                maxOf(dialSize, dp(219)))
            val align = (anchor.layoutParams as LinearLayout.LayoutParams).gravity
            group.addView(timesRow, group.indexOfChild(anchor) + 1,
                LinearLayout.LayoutParams(clockWidth, WRAP).apply {
                    gravity = if (align == -1) Gravity.CENTER_HORIZONTAL else align
                    bottomMargin = dp(6)
                })
        }
        if (StudioCollection.layouts.none { it.first == t.playerLayout }) {
            val gap = when {
                t.botanicalSplit -> 1.77f
                t.playerLayout == AppTheme.LAYOUT_MAGAZINE && t.backgroundStyle == AppTheme.BG_GEOMETRIC -> .18f
                t.playerLayout in listOf("split", "compact", "minimal") -> 1f
                else -> .62f
            }
            val index = if (content.getChildAt(0) === topBar) 1 else 0
            content.addView(View(this), index, LinearLayout.LayoutParams(MATCH_PARENT, 0, gap))
            space(1f - gap * .5f)
        }
        if (t.controlsPosition == AppTheme.POSITION_TOP && controlsRow.parent != null) {
            detachView(controlsRow)
            content.addView(controlsRow, minOf(1, content.childCount), matchWrap(4))
        }
        applyTheme(t)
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

    private fun collapseTrackTitle() {
        trackName.maxLines = 2
        artistText.maxLines = 2
        trackName.ellipsize = android.text.TextUtils.TruncateAt.END
        artistText.ellipsize = android.text.TextUtils.TruncateAt.END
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
        sceneScrim.setTheme(t)
        backgroundView.setAnimateAllowed(Motion.enabled(this, t) && !AppearanceSettings.effectsOff(this))
        backgroundView.setPlaying(PlayerEngine.isPlaying())
        rootFrame.setBackgroundColor(Color.TRANSPARENT)
        val narrow = isNarrow()
        val hPad = if (screenWidthDp() < 340) 8 else if (narrow) 12 else 16
        val topPad = when (t.density) {
            AppTheme.DENSITY_COMPACT -> 8
            AppTheme.DENSITY_SPACIOUS -> 16
            else -> 12
        }
        content.setPadding(dp(hPad), dp(topPad), dp(hPad), dp(24))

        ThemeUi.styleIconButton(btnBack, t, false)
        ThemeUi.styleIconButton(btnTheme, t, false)
        ThemeUi.styleIconButton(btnQueue, t, false)
        headerText.setTextColor(ThemeUi.readable(t.textPrimary,t.background,4.5))
        headerText.typeface = ThemeUi.typeface(t, true, this@MainActivity)
        headerText.letterSpacing = when (t.typography) {
            AppTheme.FONT_MONO -> 0.08f
            AppTheme.FONT_SERIF -> 0.045f
            else -> 0.06f
        }
        headerText.textSize = if (narrow) 13f else 14f
        if (t.isStandard) headerText.letterSpacing = .01f
        headerText.background = null
        headerText.setPadding(dp(6),dp(5),dp(6),dp(5))
        headerText.isAllCaps = t.typography == AppTheme.FONT_MONO

        artwork.setTheme(t)
        applyCoverStyleSafely(t)
        artwork.setAnimateAllowed(Motion.enabled(this, t))
        artwork.setPlaying(PlayerEngine.isPlaying())

        val startAligned = !(t.hifiDeck && resources.configuration.screenHeightDp >= 720) &&
            ((t.isStandard && t.playerLayout == AppTheme.LAYOUT_HERO) || t.playerLayout in listOf(
            StudioCollection.STATION, StudioCollection.SCENE, StudioCollection.GALLERY, StudioCollection.DECK,
            StudioCollection.REACTOR, StudioCollection.TYPE, StudioCollection.IMMERSIVE, StudioCollection.SLEEVE,
            AppTheme.LAYOUT_SPLIT, AppTheme.LAYOUT_MAGAZINE,
            AppTheme.LAYOUT_POSTER, AppTheme.LAYOUT_MINIMAL, AppTheme.LAYOUT_CASSETTE
        ))
        titleBlock.gravity = if (startAligned) Gravity.START else Gravity.CENTER_HORIZONTAL
        trackName.gravity = if (startAligned) Gravity.START else Gravity.CENTER_HORIZONTAL
        artistText.gravity = if (startAligned) Gravity.START else Gravity.CENTER_HORIZONTAL
        trackName.setTextColor(ThemeUi.readable(t.textPrimary, t.background))
        val legible = ThemeUi.readable(t.textSecondary, t.background, 6.0)
        artistText.setTextColor(legible)
        trackName.typeface = ThemeUi.typeface(t, true, this@MainActivity)
        artistText.typeface = ThemeUi.typeface(t, false, this@MainActivity)
        collapseTrackTitle()
        trackName.textSize = when (t.playerLayout) {
            AppTheme.LAYOUT_HERO -> if (t.isStandard) (if (narrow) 22f else 25f) else 21f
            StudioCollection.TYPE -> if (narrow || resources.configuration.fontScale >= 1.3f) 24f else 36f
            StudioCollection.GALLERY, StudioCollection.SLEEVE -> if(narrow && KeyArt.supports(t)) 24f else 29f
            StudioCollection.IMMERSIVE -> 28f
            StudioCollection.STATION, StudioCollection.DECK -> if (narrow) 19f else 22f
            StudioCollection.REACTOR, StudioCollection.SCENE -> if (sceneSubjectFirst(t)) 23f else if (narrow) 22f else 25f
            AppTheme.LAYOUT_POSTER -> 27f
            AppTheme.LAYOUT_MAGAZINE -> if(narrow && t.controlFinish=="bauhaus") 23f else 28f
            AppTheme.LAYOUT_MINIMAL -> if(t.controlFinish=="letterpress" && !narrow) 27f else 22f
            AppTheme.LAYOUT_COMPACT -> if (compactComposition()) 17f else 21f
            AppTheme.LAYOUT_CINEMATIC -> 26f
            AppTheme.LAYOUT_CASSETTE -> 18f
            AppTheme.LAYOUT_SPLIT -> if (compactComposition()) (if(narrow) 18f else 20f) else if(narrow) 20f else 22f
            else -> if (narrow) 19f else 21f
        }
        trackName.letterSpacing = when (t.typography) {
            AppTheme.FONT_DISPLAY -> 0.02f
            AppTheme.FONT_SERIF -> 0.01f
            AppTheme.FONT_MONO -> 0.03f
            else -> 0.005f
        }
        artistText.maxLines = 2
        artistText.textSize = when (t.playerLayout) {
            AppTheme.LAYOUT_HERO -> if (t.isStandard) 16f else 13.5f
            AppTheme.LAYOUT_SPLIT -> 14f
            AppTheme.LAYOUT_COMPACT -> 13f
            AppTheme.LAYOUT_POSTER, AppTheme.LAYOUT_MAGAZINE -> if(compactComposition()) 12f else 14f
            else -> if(compactComposition()) 13.5f else 14f
        }
        val uppercase = t.playerLayout == AppTheme.LAYOUT_POSTER && t.typography == AppTheme.FONT_DISPLAY
        artistText.setAllCaps(uppercase)
        artistText.letterSpacing = if (uppercase) 0.10f else 0.02f
        val wash = t.labelOpacity()
        val photo = t.backgroundStyle.startsWith("scene_") || t.imageUri.isNotEmpty() ||
            t.playerLayout == StudioCollection.IMMERSIVE || t.backgroundStyle == AppTheme.BG_GEOMETRIC
        if (photo) {
            val shade = if (ThemeCustomization.luminance(t.textPrimary) < .48) Color.WHITE else Color.BLACK
            val shadow = ThemeUi.withAlpha(shade, 205)
            trackName.setShadowLayer(dp(4).toFloat(), 0f, 1f, shadow)
            artistText.setShadowLayer(dp(3).toFloat(), 0f, 1f, shadow)
            headerText.setShadowLayer(dp(3).toFloat(), 0f, 1f, shadow)
            titleBlock.background = if (PlayerSceneScrim.supports(t) || t.controlFinish in listOf("mercury","impasto","prism","filigree","marble","wash","noir") || t.backgroundStyle in openScenes || t.backgroundStyle=="scene_g6" || t.backgroundStyle==AppTheme.BG_GEOMETRIC) null else ThemeUi.gradient(ThemeUi.withAlpha(t.background, if (startAligned) 130 else 96),
                ThemeUi.withAlpha(t.background, if (startAligned) 0 else 96),
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT).apply { cornerRadius = dp(12).toFloat() }
        } else {
            trackName.setShadowLayer(0f, 0f, 0f, 0)
            artistText.setShadowLayer(0f, 0f, 0f, 0)
            headerText.setShadowLayer(0f, 0f, 0f, 0)
            titleBlock.background = null
        }

        // Preserve the artwork: protect only the text, not the whole background.
        if (wash > 0) {
            val followLines = when (t.backgroundStyle) {
                "scene_f1", "scene_b1", "scene_d5", "scene_f2", "scene_f6" -> true
                else -> false
            }
            titleBlock.background = SceneLabels(t.background, wash, trackName, artistText, followLines = followLines)
            trackName.setShadowLayer(0f, 0f, 0f, 0)
            artistText.setShadowLayer(0f, 0f, 0f, 0)
            artistText.setTextColor(ThemeUi.readable(t.textSecondary, t.background, if (followLines) 10.5 else 8.0))
        }
        titleBlock.setPadding(dp(6), dp(4), dp(6), dp(4))
        ThemeUi.styleIconButton(btnHeart, t)
        btnHeart.imageTintList = null

        seekBar.setTheme(t)
        applyProgressStyleSafely(seekBar, t)
        seekBar.setAnimateAllowed(Motion.enabled(this, t))
        seekBar.setPlaying(PlayerEngine.isPlaying())
        timeText.setTextColor(legible)
        counterText.setTextColor(legible)
        durationText.setTextColor(legible)
        timeText.typeface = ThemeUi.typeface(t, false, this@MainActivity)
        counterText.typeface = ThemeUi.typeface(t, false, this@MainActivity)
        durationText.typeface = ThemeUi.typeface(t, false, this@MainActivity)
        for (clock in listOf(timeText, durationText, counterText)) {
            clock.setSingleLine()
            clock.fontFeatureSettings = "tnum"
            clock.includeFontPadding = true
            clock.setPadding(0, dp(2), 0, dp(3))
        }
        timesRow.background = if (photo && !PlayerSceneScrim.supports(t) && t.controlFinish !in listOf("pearl","toffee","horizon","mercury","noir","amber","glaze","crystal","sumi","album","marble","wash") && !t.cherryGrove && t.backgroundStyle!=AppTheme.BG_GEOMETRIC && !t.botanicalSplit) ThemeUi.rounded(ThemeUi.withAlpha(t.background,99),10f) else null
        if (wash > 0) {
            timesRow.background = SceneLabels(t.background, wash * 2 / 3, timeText, durationText)
        }
        timesRow.setPadding(dp(6), if (wash > 0) dp(2) else 0, dp(6), if (wash > 0) dp(2) else 0)
        counterText.ellipsize = android.text.TextUtils.TruncateAt.END
        val timeSize = if (compactTransport(t)) (if(narrow) 12f else 13f) else if (narrow) 13f else 14f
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
        stageVis.setPlaying(false)
        barVis.setTheme(t)
        applyProgressStyleSafely(barVis, t)
        applyVisualizerModeSafely(barVis, t)
        barVis.setEffectsOff(effectsOff)
        barVis.setReducedMotion(reduced)
        barVis.setPlaying(false)
        stageVis.visibility = if (visAllowed && circularVis(t.visualizer)) View.VISIBLE else View.GONE
        barVis.visibility = if (visAllowed && linearVis(t.visualizer)) View.VISIBLE else View.GONE

        for (button in listOf(btnShuffle, btnPrev, btnPlay, btnNext, btnRepeat)) {
            Transport.apply(button, t, button === btnPlay)
        }
        ThemeUi.styleIconButton(btnStop, t, false, t.textPrimary)
        applyControlSizes()
        controlsRow.gravity = Gravity.CENTER_VERTICAL or when (t.controlsAlign) {
            AppTheme.ALIGN_START -> Gravity.START
            AppTheme.ALIGN_END -> Gravity.END
            else -> Gravity.CENTER
        }
        secondaryRow.gravity = Gravity.CENTER_VERTICAL or Gravity.CENTER_HORIZONTAL
        styleTimer(t, sleepTimerEndAt > 0L)
        timerButton.typeface = ThemeUi.typeface(t, false, this@MainActivity)

        for ((view, kind) in styledCards) {
            when (kind) {
                "lens" -> {
                    (view as GlassPanel).style(t)
                }
                "hero", "soft", "glass" -> {
                    view.background = if (kind == "glass") ThemeUi.glassCard(t, 20f, 52)
                    else ThemeUi.rounded(ThemeUi.withAlpha(t.background, 106), 18f)
                    view.clipToOutline = false
                }
                "outline" -> {
                    view.background = if(t.controlFinish=="bakelite") ThemeUi.rounded(
                        ThemeUi.withAlpha(t.background,165),8f,ThemeUi.withAlpha(t.textPrimary,78),1f
                    ) else ThemeUi.glassCard(t, 18f, 90, strong = false)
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
        lastTrackName.typeface = ThemeUi.typeface(t, false, this@MainActivity)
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
        val screen = screenWidthDp().toInt()
        val outer = if (screen < 340) 8 else if (narrow) 12 else 16
        val inner = when (theme.playerLayout) {
            AppTheme.LAYOUT_GLASS, AppTheme.LAYOUT_CASSETTE, AppTheme.LAYOUT_VINYL -> 14
            AppTheme.LAYOUT_COMPACT -> 12
            StudioCollection.STATION -> 6
            else -> 0
        }
        val gaps = 8 + 2 * (if (screen < 340) 0 else if (narrow) 4 else 8)
        val room = (screen - 2 * outer - 2 * inner - gaps).coerceAtLeast(244)
        val preferred = if (compactTransport(theme)) (if(narrow) 60f else 72f) else if (narrow) 76f else 84f
        val play = dp((preferred * dScale).toInt()
            .coerceIn(56, 88).coerceAtMost((room - 192).coerceAtLeast(52)))
        val side = ((dp(room - 96) - play) / 2).coerceIn(dp(48), dp(if(compactTransport(theme)) 52 else 54))
        val small = dp(48)
        setViewSize(btnPlay, play)
        setViewSize(btnPrev, side)
        setViewSize(btnNext, side)
        setViewSize(btnShuffle, small)
        setViewSize(btnRepeat, small)
        setIconPadding(btnPlay, (play * 0.25f).toInt())
        setIconPadding(btnPrev, (side * 0.23f).toInt())
        setIconPadding(btnNext, (side * 0.23f).toInt())
        setIconPadding(btnShuffle, (small * 0.23f).toInt())
        setIconPadding(btnRepeat, (small * 0.23f).toInt())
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
        const val EXTRA_DRAFT = "com.musmusik.app.DRAFT_THEME"
        private const val TAG = "MainActivity"
        private const val MATCH_PARENT = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
