package com.musmusik.app

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class LibraryActivity : AppCompatActivity() {

    private data class Track(
        val uri: String,
        val title: String,
        val artist: String,
        val duration: Long,
        val albumId: Long
    )

    private val tracks = mutableListOf<Track>()
    private val shown = mutableListOf<Track>()
    private val coverCache = HashMap<Long, Bitmap?>()
    private var query = ""
    private lateinit var trackList: ListView
    private lateinit var emptyText: TextView

    private val requestAudio = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            loadTracks()
        } else {
            Toast.makeText(this, "Нет доступа к музыке на телефоне", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_library)

        trackList = findViewById(R.id.trackList)
        emptyText = findViewById(R.id.emptyText)

        findViewById<EditText>(R.id.searchField).addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString() ?: ""
                rebuildList()
            }
        })

        trackList.setOnItemClickListener { _, _, position, _ ->
            val t = shown[position]
            setResult(RESULT_OK, Intent().putExtra("uri", t.uri))
            finish()
        }

        ensurePermission()
    }

    private fun ensurePermission() {
        val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE
        if (ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED) {
            loadTracks()
        } else {
            requestAudio.launch(perm)
        }
    }

    private fun loadTracks() {
        tracks.clear()
        coverCache.clear()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.ALBUM_ID
        )
        contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection,
            "${MediaStore.Audio.Media.IS_MUSIC} != 0",
            null,
            "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val uri = Uri.withAppendedPath(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    id.toString()
                )
                tracks.add(
                    Track(
                        uri = uri.toString(),
                        title = c.getString(1) ?: "Без названия",
                        artist = c.getString(2) ?: "Неизвестный исполнитель",
                        duration = c.getLong(3),
                        albumId = c.getLong(4)
                    )
                )
            }
        }
        rebuildList()
    }

    private fun rebuildList() {
        shown.clear()
        val q = query.trim().lowercase()
        for (t in tracks) {
            if (q.isEmpty() ||
                t.title.lowercase().contains(q) ||
                t.artist.lowercase().contains(q)
            ) shown.add(t)
        }

        if (shown.isEmpty()) {
            emptyText.visibility = View.VISIBLE
            emptyText.text =
                if (q.isEmpty()) "Музыка не найдена" else "Ничего не найдено по запросу"
            trackList.visibility = View.GONE
        } else {
            emptyText.visibility = View.GONE
            trackList.visibility = View.VISIBLE
        }

        val inflater = LayoutInflater.from(this)
        trackList.adapter = object : ArrayAdapter<Track>(
            this,
            R.layout.item_track,
            shown
        ) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = convertView
                    ?: inflater.inflate(R.layout.item_track, parent, false)
                val t = shown[position]
                v.findViewById<TextView>(R.id.text1).text = t.title
                v.findViewById<TextView>(R.id.text2).text =
                    "${t.artist} · ${formatDuration(t.duration)}"
                val art = v.findViewById<ImageView>(R.id.albumArt)
                val cover = loadCover(t.albumId)
                if (cover != null) {
                    art.setImageBitmap(cover)
                } else {
                    art.setImageDrawable(null)
                }
                return v
            }
        }
    }

    private fun loadCover(albumId: Long): Bitmap? {
        if (coverCache.containsKey(albumId)) return coverCache[albumId]
        val artUri = ContentUris.withAppendedId(
            Uri.parse("content://media/external/audio/albumart"),
            albumId
        )
        val bmp = try {
            BitmapFactory.decodeStream(contentResolver.openInputStream(artUri))?.let {
                Bitmap.createScaledBitmap(it, 128, 128, true)
            }
        } catch (e: Exception) {
            null
        }
        coverCache[albumId] = bmp
        return bmp
    }

    private fun formatDuration(ms: Long): String {
        val total = ms / 1000
        return String.format("%d:%02d", total / 60, total % 60)
    }
}
