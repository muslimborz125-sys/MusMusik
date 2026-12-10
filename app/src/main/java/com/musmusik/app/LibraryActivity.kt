package com.musmusik.app

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.content.SharedPreferences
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
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.ListView
import android.widget.SectionIndexer
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class LibraryActivity : AppCompatActivity() {

    private data class Track(
        val uri: String,
        val title: String,
        val artist: String,
        val duration: Long,
        val albumId: Long,
        val album: String,
        val size: Long,
        val year: Int,
        val dateAdded: Long,
        val dateModified: Long
    )

    private val tracks = mutableListOf<Track>()
    private val shown = mutableListOf<Track>()
    private val coverCache = HashMap<Long, Bitmap?>()
    private var query = ""
    private var sortMode = 0
    private var sortReverse = false

    private val sortNames = arrayOf(
        "НАЗВАНИЕ", "ИСПОЛНИТЕЛЬ", "АЛЬБОМ", "ГОД", "РАЗМЕР",
        "ПРОДОЛЖИТЕЛЬНОСТЬ", "ДАТА ДОБАВЛЕНИЯ", "ДАТА ИЗМЕНЕНИЯ", "ПО СЛУШАНИЯМ"
    )

    private lateinit var trackList: ListView
    private lateinit var emptyText: TextView
    private lateinit var btnSort: Button
    private lateinit var nowPlayingBar: View
    private lateinit var nowPlayingText: TextView
    private lateinit var nowPlayingCover: ImageView
    private lateinit var prefs: SharedPreferences

    private val requestAudio = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            loadTracks()
        } else {
            Toast.makeText(this, "Нет доступа к музыке на телефоне", Toast.LENGTH_LONG).show()
            finish()
        }
            private val requestNotif = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_library)
                PlayerEngine.init(this)
                        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) {
            requestNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
        }



        prefs = getSharedPreferences("musmusik", MODE_PRIVATE)
        sortMode = prefs.getInt("sort_mode", 0)
        sortReverse = prefs.getBoolean("sort_reverse", false)
        trackList = findViewById(R.id.trackList)
        emptyText = findViewById(R.id.emptyText)
        btnSort = findViewById(R.id.btnSort)
        nowPlayingBar = findViewById(R.id.nowPlayingBar)
        nowPlayingText = findViewById(R.id.nowPlayingText)
        nowPlayingCover = findViewById(R.id.nowPlayingCover)
        btnSort.text = "СОРТИРОВКА: ${sortNames[sortMode]} ${if (sortReverse) "↑" else "↓"}"

        findViewById<EditText>(R.id.searchField).addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString() ?: ""
                rebuildList()
            }
        })

        btnSort.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Сортировка")
                .setItems(sortNames) { _, which ->
                    if (which == sortMode) {
                        sortReverse = !sortReverse
                    } else {
                        sortMode = which
                        sortReverse = false
                    }
                    prefs.edit().putInt("sort_mode", sortMode)
                        .putBoolean("sort_reverse", sortReverse).apply()
                    btnSort.text = "СОРТИРОВКА: ${sortNames[sortMode]} ${if (sortReverse) "↑" else "↓"}"
                    rebuildList()
                }
                .show()
        }

        trackList.setOnItemClickListener { _, _, position, _ ->
            val uris = ArrayList(shown.map { it.uri })
            PlayerEngine.setQueue(uris, position)
            PlayerEngine.playAt(position)
            updateNowPlayingBar()
        }

        nowPlayingBar.setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java))
        }

        ensurePermission()
    }

    override fun onResume() {
        super.onResume()
        PlayerEngine.onUpdated = { runOnUiThread { updateNowPlayingBar() } }
        updateNowPlayingBar()
    }

    override fun onPause() {
        super.onPause()
        PlayerEngine.onUpdated = null
    }

    private fun updateNowPlayingBar() {
        if (PlayerEngine.isPrepared && PlayerEngine.title.isNotEmpty()) {
            nowPlayingText.text = PlayerEngine.title
            val art = PlayerEngine.cover
            if (art != null) {
                nowPlayingCover.setImageBitmap(art)
            } else {
                nowPlayingCover.setImageDrawable(null)
            }
            nowPlayingBar.visibility = View.VISIBLE
        } else {
            nowPlayingBar.visibility = View.GONE
        }
    }

    private fun playCount(uri: String): Int = prefs.getInt("play_$uri", 0)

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
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DATE_MODIFIED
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
                        albumId = c.getLong(4),
                        album = c.getString(5) ?: "Без альбома",
                        size = c.getLong(6),
                        year = c.getInt(7),
                        dateAdded = c.getLong(8),
                        dateModified = c.getLong(9)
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

        val byTitle = compareBy<Track> { it.title.lowercase() }
        val byArtist = compareBy<Track> { it.artist.lowercase() }
        val byAlbum = compareBy<Track> { it.album.lowercase() }
        val byYear = compareBy<Track> { it.year }
        val bySize = compareBy<Track> { it.size }
        val byDuration = compareBy<Track> { it.duration }
        val byAdded = compareBy<Track> { it.dateAdded }
        val byModified = compareBy<Track> { it.dateModified }
        val byPlays = compareBy<Track> { playCount(it.uri) }

        val comparator = when (sortMode) {
            0 -> byTitle
            1 -> byArtist
            2 -> byAlbum
            3 -> byYear
            4 -> bySize
            5 -> byDuration
            6 -> byAdded
            7 -> byModified
            else -> byPlays
        }
        if (sortReverse) shown.sortWith(comparator.reversed()) else shown.sortWith(comparator)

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
        val adapter = object : ArrayAdapter<Track>(
            this,
            R.layout.item_track,
            shown
        ), SectionIndexer {

            private var sections = emptyArray<String>()
            private var sectionPositions = IntArray(0)

            fun computeSections() {
                val map = LinkedHashMap<String, Int>()
                for (i in shown.indices) {
                    val label = sectionLabel(shown[i])
                    if (!map.containsKey(label)) map[label] = i
                }
                sections = map.keys.toTypedArray()
                sectionPositions = map.values.toIntArray()
            }

            private fun sectionLabel(t: Track): String = when (sortMode) {
                0 -> letterOf(t.title)
                1 -> letterOf(t.artist)
                2 -> letterOf(t.album)
                3 -> if (t.year > 0) t.year.toString() else "?"
                4 -> "${t.size / (1024 * 1024)} МБ"
                5 -> formatDuration(t.duration)
                6 -> daysAgo(t.dateAdded)
                7 -> daysAgo(t.dateModified)
                else -> playCount(t.uri).toString()
            }

            private fun letterOf(s: String): String {
                val c = s.trim().firstOrNull()?.uppercase() ?: return "#"
                return if (c[0].isLetter()) c else "#"
            }

            private fun daysAgo(epochSeconds: Long): String {
                if (epochSeconds <= 0) return "?"
                val days = (System.currentTimeMillis() / 1000 - epochSeconds) / 86400
                return when {
                    days <= 0 -> "сегодня"
                    else -> "$days дн. назад"
                }
            }

            override fun getSections(): Array<out Any?> = sections

            override fun getPositionForSection(sectionIndex: Int): Int =
                sectionPositions.getOrElse(sectionIndex) { 0 }

            override fun getSectionForPosition(position: Int): Int {
                var result = 0
                for (i in sectionPositions.indices) {
                    if (sectionPositions[i] <= position) result = i else break
                }
                return result
            }

            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = convertView
                    ?: inflater.inflate(R.layout.item_track, parent, false)
                val t = shown[position]
                v.findViewById<TextView>(R.id.text1).text = t.title
                val count = playCount(t.uri)
                val plays = if (count > 0) " · слушали: $count" else ""
                v.findViewById<TextView>(R.id.text2).text =
                    "${t.artist} · ${formatDuration(t.duration)}$plays"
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
        adapter.computeSections()
        trackList.adapter = adapter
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
