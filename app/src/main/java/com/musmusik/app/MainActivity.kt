package com.musmusik.app

import android.Manifest
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var trackName: TextView
    private lateinit var timeText: TextView
    private lateinit var seekBar: SeekBar
    private lateinit var btnPause: Button
    private lateinit var coverImage: ImageView
    private lateinit var lastTrackBar: View
    private lateinit var lastTrackName: TextView
    private lateinit var prefs: SharedPreferences

    private val handler = Handler(Looper.getMainLooper())
    private var wasPlaying = false

    private val updater = object : Runnable {
        override fun run() {
            if (PlayerEngine.isPrepared) {
                val duration = PlayerEngine.duration()
                val position = PlayerEngine.position()
                if (duration > 0) {
                    seekBar.max = duration
                    if (!seekBar.isPressed) seekBar.progress = position
                    timeText.text = "${formatTime(position)} / ${formatTime(duration)}"
                }
                val playing = PlayerEngine.isPlaying()
                if (playing != wasPlaying) {
                    btnPause.text = if (playing) "Пауза" else "Продолжить"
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

    private fun installCrashReporter() {
        val system = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                val trace = Log.getStackTraceString(e)
                prefs.edit().putString("last_crash", trace.takeLast(4000)).commit()
            } catch (ignored: Exception) {}
            system?.uncaughtException(t, e)
        }
    }

    private fun showCrashReportIfExists() {
        val crash = prefs.getString("last_crash", null) ?: return
        AlertDialog.Builder(this)
            .setTitle("Отчёт о сбое")
            .setMessage(crash)
            .setPositiveButton("Понятно, стереть") { d, _ ->
                prefs.edit().remove("last_crash").apply()
                d.dismiss()
            }
            .setNegativeButton("Оставить") { d, _ -> d.dismiss() }
            .show()
    }

    private val pickMusic = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            try {
                contentResolver.takePersistableUriPermission(
                    it,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (e: Exception) {}
            PlayerEngine.setQueue(listOf(it.toString()), 0)
            PlayerEngine.play(it, 0)
            refreshTrackInfo()
        }
    }

    private val requestNotif = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = getSharedPreferences("musmusik", MODE_PRIVATE)
        installCrashReporter()

        PlayerEngine.init(this)

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) {
            requestNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        trackName = findViewById(R.id.trackName)
        timeText = findViewById(R.id.timeText)
        seekBar = findViewById(R.id.seekBar)
        btnPause = findViewById(R.id.btnPause)
        coverImage = findViewById(R.id.coverImage)
        lastTrackBar = findViewById(R.id.lastTrackBar)
        lastTrackName = findViewById(R.id.lastTrackName)

        findViewById<Button>(R.id.btnPick).setOnClickListener {
            startActivity(Intent(this, LibraryActivity::class.java))
        }
        findViewById<Button>(R.id.btnPick).setOnLongClickListener {
            pickMusic.launch(arrayOf("audio/*"))
            true
        }

        btnPause.setOnClickListener {
            if (PlayerEngine.isPrepared) {
                if (PlayerEngine.isPlaying()) {
                    PlayerEngine.pause()
                    savePosition(PlayerEngine.position())
                } else {
                    PlayerEngine.resume()
                }
            }
        }

        findViewById<Button>(R.id.btnPrev).setOnClickListener {
            if (PlayerEngine.playPrev()) refreshTrackInfo()
        }

        findViewById<Button>(R.id.btnNext).setOnClickListener {
            if (PlayerEngine.playNext()) refreshTrackInfo()
        }

        findViewById<Button>(R.id.btnStop).setOnClickListener {
            PlayerEngine.stop()
            trackName.text = "Трек не выбран"
            timeText.text = "0:00 / 0:00"
            seekBar.progress = 0
            btnPause.text = "Пауза"
            wasPlaying = false
            coverImage.visibility = View.GONE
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

        setupLastTrackBar()
        showCrashReportIfExists()
        handler.post(updater)
    }

    override fun onResume() {
        super.onResume()
        PlayerEngine.onUpdated = { runOnUiThread { refreshTrackInfo() } }
        refreshTrackInfo()
    }

    override fun onPause() {
        super.onPause()
        if (PlayerEngine.isPrepared) savePosition(PlayerEngine.position())
        PlayerEngine.onUpdated = null
    }

    private fun setupLastTrackBar() {
        val savedUri = prefs.getString("last_uri", null)
        if (savedUri != null && !prefs.getBoolean("last_dismissed", false)) {
            lastTrackName.text = prefs.getString("last_title", "Последний трек")
            lastTrackBar.visibility = View.VISIBLE
        }
        findViewById<Button>(R.id.btnLastPlay).setOnClickListener {
            val saved = prefs.getString("last_uri", null)
            if (saved != null) {
                lastTrackBar.visibility = View.GONE
                PlayerEngine.setQueue(listOf(saved), 0)
                PlayerEngine.play(Uri.parse(saved), prefs.getInt("last_pos", 0))
                refreshTrackInfo()
            }
        }
        findViewById<Button>(R.id.btnLastClose).setOnClickListener {
            lastTrackBar.visibility = View.GONE
            prefs.edit().putBoolean("last_dismissed", true).apply()
        }
    }

    private fun savePosition(pos: Int) {
        prefs.edit().putInt("last_pos", pos).apply()
    }

    private fun refreshTrackInfo() {
        if (PlayerEngine.isPrepared) {
            trackName.text = if (!PlayerEngine.artist.isNullOrBlank())
                "${PlayerEngine.artist} — ${PlayerEngine.title}"
            else
                PlayerEngine.title
            PlayerEngine.cover?.let {
                coverImage.setImageBitmap(it)
                coverImage.visibility = View.VISIBLE
            } ?: run { coverImage.visibility = View.GONE }
            wasPlaying = PlayerEngine.isPlaying()
            if (wasPlaying) btnPause.text = "Пауза"
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(updater)
    }
}
