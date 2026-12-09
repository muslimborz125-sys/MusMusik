package com.musmusik.app

import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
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
                trackName.text = "Трек закончился"
            }
            player.prepare()
            player.start()
            mediaPlayer = player
            trackName.text = getFileName(uri)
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
