package com.musmusik.app

import android.Manifest
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.view.Gravity
import android.widget.LinearLayout
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var trackName: TextView
    private lateinit var artistText: TextView
    private lateinit var timeText: TextView
    private lateinit var durationText: TextView
    private lateinit var counterText: TextView
    private lateinit var seekBar: SeekBar
    private lateinit var btnPlay: ImageButton
    private lateinit var btnPrev: ImageButton
    private lateinit var btnNext: ImageButton
    private lateinit var btnStop: ImageButton
    private lateinit var btnShuffle: ImageButton
    private lateinit var btnRepeat: ImageButton
    private lateinit var btnHeart: ImageButton
    private lateinit var coverImage: ImageView
    private lateinit var lastTrackBar: View
    private lateinit var lastTrackName: TextView
    private lateinit var prefs: SharedPreferences

    private val handler = Handler(Looper.getMainLooper())
    private var wasPlaying = false
    private var shownFav = false

    private val engineListener: () -> Unit = { runOnUiThread { refreshTrackInfo() } }

    private val updater = object : Runnable {
        override fun run() {
            if (PlayerEngine.isPrepared) {
                val duration = PlayerEngine.duration()
                val position = PlayerEngine.position()
                if (duration > 0) {
                    seekBar.max = duration
                    if (!seekBar.isPressed) seekBar.progress = position
                    timeText.text = formatTime(position)
                    durationText.text = formatTime(duration)
                }
                val playing = PlayerEngine.isPlaying()
                if (playing != wasPlaying) {
                    btnPlay.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
                    wasPlaying = playing
                }
            }
            handler.postDelayed(this, 500)
        }
    }

    private fun formatTime(ms: Int): String {
        val totalSeconds = ms / 1000
        return String.format("%d:%02d", totalSeconds / 60, totalSeconds % 60)
    }

    private val requestNotif = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = getSharedPreferences("musmusik", MODE_PRIVATE)

        PlayerEngine.init(this)

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) {
            requestNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        trackName = findViewById(R.id.trackName)
        artistText = findViewById(R.id.artistText)
        timeText = findViewById(R.id.timeText)
        durationText = findViewById(R.id.durationText)
        counterText = findViewById(R.id.counterText)
        seekBar = findViewById(R.id.seekBar)
        btnPlay = findViewById(R.id.btnPlay)
        btnPrev = findViewById(R.id.btnPrev)
        btnNext = findViewById(R.id.btnNext)
        btnStop = findViewById(R.id.btnStop)
        btnShuffle = findViewById(R.id.btnShuffle)
        btnRepeat = findViewById(R.id.btnRepeat)
        btnHeart = findViewById(R.id.btnHeart)
        coverImage = findViewById(R.id.coverImage)
        lastTrackBar = findViewById(R.id.lastTrackBar)
        lastTrackName = findViewById(R.id.lastTrackName)

        btnPlay.setOnClickListener {
            if (PlayerEngine.isPrepared) {
                if (PlayerEngine.isPlaying()) {
                    PlayerEngine.pause()
                    savePosition(PlayerEngine.position())
                } else {
                    PlayerEngine.resume()
                }
            } else {
                playLastTrack()
            }
        }

        findViewById<ImageButton>(R.id.btnLastPlay).setOnClickListener {
            playLastTrack()
        }

        findViewById<ImageButton>(R.id.btnLastClose).setOnClickListener {
            prefs.edit().putBoolean("last_dismissed", true).apply()
            lastTrackBar.visibility = View.GONE
        }

        btnPrev.setOnClickListener {
            PlayerEngine.playPrev()
            refreshTrackInfo()
        }

        btnNext.setOnClickListener {
            PlayerEngine.playNext()
            refreshTrackInfo()
        }

        btnStop.setOnClickListener {
            if (PlayerEngine.isPrepared) savePosition(PlayerEngine.position())
            PlayerEngine.stop()
            trackName.text = "Трек не выбран"
            artistText.text = ""
            timeText.text = "0:00"
            durationText.text = "0:00"
            counterText.text = ""
            seekBar.progress = 0
            btnPlay.setImageResource(R.drawable.ic_play)
            wasPlaying = false
            coverImage.visibility = View.GONE
            updateHeart()
            setupLastTrackBar()
        }

        btnShuffle.setOnClickListener {
            PlayerEngine.toggleShuffle()
            val on = PlayerEngine.isShuffled()
            btnShuffle.alpha = if (on) 1f else 0.4f
            Toast.makeText(
                this,
                if (on) "Перемешивание включено" else "Перемешивание выключено",
                Toast.LENGTH_SHORT
            ).show()
        }

        btnRepeat.setOnClickListener {
            when (PlayerEngine.cycleRepeat()) {
                PlayerEngine.REPEAT_OFF -> {
                    btnRepeat.setImageResource(R.drawable.ic_repeat)
                    btnRepeat.alpha = 0.4f
                    Toast.makeText(this, "Повтор выключен", Toast.LENGTH_SHORT).show()
                }
                PlayerEngine.REPEAT_QUEUE -> {
                    btnRepeat.setImageResource(R.drawable.ic_repeat)
                    btnRepeat.alpha = 1f
                    Toast.makeText(this, "Повтор очереди включён", Toast.LENGTH_SHORT).show()
                }
                PlayerEngine.REPEAT_ONE -> {
                    btnRepeat.setImageResource(R.drawable.ic_repeat_one)
                    btnRepeat.alpha = 1f
                    Toast.makeText(this, "Повтор трека включён", Toast.LENGTH_SHORT).show()
                }
            }
        }

        btnHeart.setOnClickListener {
            val uri = PlayerEngine.currentUri() ?: return@setOnClickListener
            val fav = isFav(uri)
            prefs.edit().putBoolean("fav_$uri", !fav).apply()
            updateHeart()
            Toast.makeText(
                this,
                if (fav) "Убрано из избранного" else "Добавлено в избранное",
                Toast.LENGTH_SHORT
            ).show()
        }

        findViewById<ImageButton>(R.id.btnQueue).setOnClickListener {
            startActivity(Intent(this, QueueActivity::class.java))
        }

        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser && PlayerEngine.isPrepared) {
                    PlayerEngine.seekTo(progress)
                }
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        handler.post(updater)
    }

    override fun onResume() {
        super.onResume()
        PlayerEngine.addListener(engineListener)
        applyTheme()
        refreshTrackInfo()
    }

    private fun applyTheme() {
        val theme = ThemeManager.current(this)
        ThemeUi.applyWindow(this, theme)
        val root = findViewById<View>(R.id.playerRoot)
        root.background = ThemeUi.playerBackground(theme)
        findViewById<TextView>(R.id.headerText)?.setTextColor(theme.accent)
        trackName.setTextColor(theme.textPrimary)
        artistText.setTextColor(theme.textSecondary)
        timeText.setTextColor(theme.textSecondary)
        durationText.setTextColor(theme.textSecondary)
        counterText.setTextColor(theme.textSecondary)

        findViewById<View>(R.id.infoCard)?.let {
            ThemeUi.styleCard(it, theme, 24f, strong = true, elevated = true)
        }
        findViewById<View>(R.id.progressCard)?.let {
            ThemeUi.styleCard(it, theme, 22f, strong = false, elevated = false)
        }
        ThemeUi.styleSeekBar(seekBar, theme)

        val cover = coverImage
        val screenH = resources.displayMetrics.heightPixels
        val desired = minOf(
            dp(if (theme.bigCover) 300 else 220),
            (screenH * 0.32f).toInt().coerceAtLeast(dp(150))
        )
        val lp = cover.layoutParams
        if (lp.width != desired || lp.height != desired) {
            lp.width = desired
            lp.height = desired
            cover.layoutParams = lp
        }
        cover.setPadding(dp(8), dp(8), dp(8), dp(8))
        cover.background = ThemeUi.heroBackground(theme, 30f)
        cover.clipToOutline = true
        ThemeUi.applyCoverShape(cover, theme, 26f)
        cover.elevation = if (theme.glow) dp(14).toFloat() else 0f

        val controls = findViewById<LinearLayout>(R.id.playerControls)
        val parent = controls.parent as? LinearLayout
        if (parent != null && parent.tag != theme.controlsPosition) {
            parent.removeView(controls)
            if (theme.controlsPosition == AppTheme.POSITION_TOP) {
                parent.addView(controls, 1.coerceAtMost(parent.childCount))
            } else {
                val anchor = parent.findViewById<View>(R.id.secondaryControls)
                val idx = if (anchor != null) parent.indexOfChild(anchor) else parent.childCount
                parent.addView(controls, idx.coerceIn(0, parent.childCount))
            }
            parent.tag = theme.controlsPosition
        }
        controls.gravity = when (theme.controlsAlign) {
            AppTheme.ALIGN_START -> Gravity.START or Gravity.CENTER_VERTICAL
            AppTheme.ALIGN_END -> Gravity.END or Gravity.CENTER_VERTICAL
            else -> Gravity.CENTER
        }
        val controlButtons = listOf(btnShuffle, btnPrev, btnPlay, btnNext, btnRepeat)
        for (b in controlButtons) {
            ThemeUi.styleIconButton(b, theme, accentFill = b === btnPlay)
        }
        ThemeUi.styleIconButton(btnStop, theme, false)
        ThemeUi.styleIconButton(btnHeart, theme, false, iconTint = theme.playing)
        val queue = findViewById<ImageButton>(R.id.btnQueue)
        ThemeUi.styleIconButton(queue, theme, false)
        val lastPlay = findViewById<ImageButton>(R.id.btnLastPlay)
        val lastClose = findViewById<ImageButton>(R.id.btnLastClose)
        ThemeUi.styleIconButton(lastPlay, theme, true)
        ThemeUi.styleIconButton(lastClose, theme, false)
        lastTrackBar.background = ThemeUi.glassCard(theme, 20f, 60, strong = true)
        lastTrackName.setTextColor(theme.textPrimary)

        // Keep button state alphas after the theme reset.
        btnShuffle.alpha = if (PlayerEngine.isShuffled()) 1f else 0.4f
        btnRepeat.alpha = if (PlayerEngine.repeatMode() == PlayerEngine.REPEAT_OFF) 0.4f else 1f
        updateHeart()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onPause() {
        super.onPause()
        if (PlayerEngine.isPrepared) savePosition(PlayerEngine.position())
        PlayerEngine.removeListener(engineListener)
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
        PlayerEngine.play(Uri.parse(saved), prefs.getInt("last_pos", 0))
        refreshTrackInfo()
    }

    private fun savePosition(pos: Int) {
        prefs.edit().putInt("last_pos", pos).apply()
    }

    private fun isFav(uri: String): Boolean = prefs.getBoolean("fav_$uri", false)

    private fun updateHeart() {
        val uri = PlayerEngine.currentUri() ?: run {
            btnHeart.alpha = 0.4f
            btnHeart.setImageResource(R.drawable.heart_empty)
            shownFav = false
            return
        }
        val fav = isFav(uri)
        if (fav != shownFav) {
            btnHeart.setImageResource(if (fav) R.drawable.heart_filled else R.drawable.heart_empty)
            btnHeart.alpha = if (fav) 1f else 0.6f
            shownFav = fav
        }
    }

    private fun refreshTrackInfo() {
        if (PlayerEngine.isPrepared) {
            trackName.text = PlayerEngine.title
            artistText.text = PlayerEngine.artist ?: ""
            PlayerEngine.cover?.let {
                coverImage.setImageBitmap(it)
                coverImage.visibility = View.VISIBLE
            } ?: run { coverImage.visibility = View.GONE }
            wasPlaying = PlayerEngine.isPlaying()
            btnPlay.setImageResource(if (wasPlaying) R.drawable.ic_pause else R.drawable.ic_play)
            lastTrackBar.visibility = View.GONE
            if (PlayerEngine.queueSize() > 0) {
                counterText.text = "${PlayerEngine.queuePos + 1}/${PlayerEngine.queueSize()}"
            } else {
                counterText.text = ""
            }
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
        } else {
            setupLastTrackBar()
        }
        updateHeart()
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(updater)
    }
}
