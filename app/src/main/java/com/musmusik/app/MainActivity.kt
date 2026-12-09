package com.musmusik.app

import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private var mediaPlayer: MediaPlayer? = null
    private var isPrepared = false
    private lateinit var trackName: TextView
    private lateinit var timeText: TextView
    private lateinit var seekBar: SeekBar
    private lateinit var btnPause: Button

    private val handler = Handler(Looper.getMainLooper())

    private val updater = object : Runnable {
        override fun run() {
            val mp = mediaPlayer
            if (mp != null && isPrepared) {
                val duration = mp.duration
                val position = mp.currentPosition
                if (duration > 0) {
                    seekBar.max = duration
                    if (!seekBar.isPressed) {
                        seekBar.progress = position
                    }
                    timeText.text = "${formatTime(position)} / ${formatTime(duration)}"
                }
            }
            handler.postDelayed(this, 500)
        }
    }

    private fun formatTime(ms: Int): String {
        val totalSeconds = ms / 1000
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        return String.format("%d:%02d", minutes, seconds)
    }

    private val pickMusic = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let { playMusic(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        trackName = findViewById(R.id.trackName)
        timeText = findViewById(R.id.timeText)
        seekBar = findViewById(R.id.seekBar)
        btnPause = findViewById(R.id.btnPause)

        findViewById<Button>(R.id.btnPick).setOnClickListener {
            pickMusic.launch(arrayOf("audio/*"))
        }

        btnPause.setOnClickListener {
            val mp = mediaPlayer
            if (mp != null && isPrepared) {
                if (mp.isPlaying) {
                    mp.pause()
                    btnPause.text = "Продолжить"
                } else {
                    mp.start()
                    btnPause.text = "Пауза"
                }
            }
        }

        findViewById<Button>(R.id.btnStop).setOnClickListener {
            stopMusic()
            trackName.text = "Трек не выбран"
            timeText.text = "0:00 / 0:00"
            seekBar.progress = 0
            btnPause.text = "Пауза"
        }

        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser && isPrepared) {
                    mediaPlayer?.seekTo(progress)
                }
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        handler.post(updater)
    }

    private fun getFileName(uri: Uri): String {
        return try {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && nameIndex >= 0) cursor.getString(nameIndex) else null
            } ?: "Играет музыка"
        } catch (e: Exception) {
            "Играет музыка"
        }
    }

    private fun getTrackTitle(uri: Uri, fallback: String): String {
        return try {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(this, uri)
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            retriever.release()
            when {
                title != null && artist != null -> "$artist — $title"
                title != null -> title
                else -> fallback
            }
        } catch (e: Exception) {
            fallback
        }
    }

    private fun playMusic(uri: Uri) {
        stopMusic()
        try {
            val player = MediaPlayer()
            player.setAudioAttributes(
                android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            player.setDataSource(this, uri)
            player.setOnErrorListener { _, what, extra ->
                trackName.text = "Ошибка плеера: $what / $extra"
                true
            }
            player.setOnCompletionListener {
                btnPause.text = "Пауза"
                seekBar.progress = seekBar.max
            }
            player.prepare()
            isPrepared = true
            player.start()
            mediaPlayer = player
            trackName.text = getTrackTitle(uri, getFileName(uri))
            seekBar.max = player.duration
            timeText.text = "0:00 / ${formatTime(player.duration)}"
        } catch (e: Exception) {
            trackName.text = "Ошибка: ${e.message}"
        }
    }

    private fun stopMusic() {
        mediaPlayer?.release()
        mediaPlayer = null
        isPrepared = false
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(updater)
        mediaPlayer?.release()
        mediaPlayer = null
    }
}
