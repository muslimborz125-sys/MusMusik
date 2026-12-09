package com.musmusik.app

import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private var mediaPlayer: MediaPlayer? = null
    private lateinit var trackName: TextView

    private val pickMusic = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let { playMusic(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        trackName = findViewById(R.id.trackName)
        findViewById<Button>(R.id.btnPick).setOnClickListener {
            pickMusic.launch(arrayOf("audio/*"))
        }
        findViewById<Button>(R.id.btnStop).setOnClickListener {
            stopMusic()
            trackName.text = "Трек не выбран"
        }
    }

    private fun playMusic(uri: Uri) {
        mediaPlayer?.release()
        mediaPlayer = null
        try {
            mediaPlayer = MediaPlayer.create(this, uri)
            if (mediaPlayer != null) {
                trackName.text = uri.lastPathSegment ?: "Играет музыка"
                mediaPlayer!!.setOnCompletionListener {
                    trackName.text = "Трек закончился"
                }
            } else {
                trackName.text = "Не удалось открыть файл"
            }
        } catch (e: Exception) {
            trackName.text = "Ошибка: ${e.message}"
        }
    }

    private fun stopMusic() {
        mediaPlayer?.release()
        mediaPlayer = null
    }

    override fun onDestroy() {
        super.onDestroy()
        mediaPlayer?.release()
        mediaPlayer = null
    }
}
