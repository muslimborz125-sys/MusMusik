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
        val dateModified: Long,
        val trackNo: Int
    )

    private sealed class Row {
        data class Header(val label: String) : Row()
        data class TrackRow(val track: Track) : Row()
    }

    private val tracks = mutableListOf<Track>()
    private val shown = mutableListOf<Row>()
    private val coverCache = HashMap<Long, Bitmap?>()
    private var query = ""
    private var sortMode = 0
    private var sortReverse = false
    private var onlyFav = false
    private var addToPlaylist: String? = null

    private val sortNames = arrayOf(
        "НАЗВАНИЕ", "ИСПОЛНИТЕЛЬ", "АЛЬБОМ", "ГОД", "РАЗМЕР",
        "ПРОДОЛЖИТЕЛЬНОСТЬ", "ДАТА ДОБАВЛЕНИЯ", "ДАТА ИЗМЕНЕНИЯ", "ПО СЛУШАНИЯМ"
    )

    private lateinit var trackList: ListView
    private lateinit var emptyText: TextView
    private lateinit var btnSort: Button
    private lateinit var btnFav: Button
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
    }

    private val requestNotif = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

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
        addToPlaylist = intent.getStringExtra("add_to_playlist")

        trackList = findViewById(R.id.trackList)
        emptyText = findViewById(R.id.emptyText)
        btnSort = findViewById(R.id.btnSort)
        btnFav = findViewById(R.id.btnFav)
        nowPlayingBar = findViewById(R.id.nowPlayingBar)
        nowPlayingText = findViewById(R.id.nowPlayingText)
        nowPlayingCover = findViewById(R.id.nowPlayingCover)

        findViewById<Button>(R.id.btnPlaylists).setOnClickListener {
            startActivity(Intent(this, PlaylistActivity::class.java))
        }

        btnFav.setOnClickListener {
            onlyFav = !onlyFav
            updateFavButton()
            rebuildList()
        }
        updateFavButton()

        if (addToPlaylist != null) {
            btnSort.text = "ГОТОВО"
            btnSort.setOnClickListener { finish() }
            Toast.makeText(
                this,
                "Тапай треки — добавятся в «$addToPlaylist»",
                Toast.LENGTH_LONG
            ).show()
        } else {
            btnSort.text = "СОРТИРОВКА: ${sortNames[sortMode]} ${if (sortReverse) "↑" else "↓"}"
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
                        btnSort.text =
                            "СОРТИРОВКА: ${sortNames[sortMode]} ${if (sortReverse) "↑" else "↓"}"
                        rebuildList()
                    }
                    .show()
            }
        }

        findViewById<EditText>(R.id.searchField).addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString() ?: ""
                rebuildList()
            }
        })

        trackList.setOnItemClickListener { _, _, position, _ ->
            val track = (shown.getOrNull(position) as? Row.TrackRow)?.track
                ?: return@setOnItemClickListener
            val target = addToPlaylist
            if (target != null) {
                val added = PlaylistStore.addTrack(this, target, track.uri)
                Toast.makeText(
                    this,
                    if (added) "Добавлено в «$target»" else "Уже в «$target»",
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                val uris = ArrayList<String>()
                for (r in shown) {
                    if (r is Row.TrackRow) uris.add(r.track.uri)
                }
                var index = 0
                for (i in 0 until position) {
                    if (shown[i] is Row.TrackRow) index++
                }
                PlayerEngine.setQueue(uris, index)
                PlayerEngine.playAt(index)
                updateNowPlayingBar()
            }
        }

        trackList.setOnItemLongClickListener { _, _, position, _ ->
            val track = (shown.getOrNull(position) as? Row.TrackRow)?.track
                ?: return@setOnItemLongClickListener false
            showTrackMenu(track)
            true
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

    private fun updateFavButton() {
        btnFav.text = if (onlyFav) "ИЗБРАННОЕ: ВКЛ" else "ИЗБРАННОЕ: ВЫКЛ"
    }

    private fun isFav(uri: String): Boolean = prefs.getBoolean("fav_$uri", false)

    private fun showTrackMenu(track: Track) {
        val fav = isFav(track.uri)
        val options = arrayOf(
            if (fav) "Убрать из избранного" else "Добавить в избранное",
            "Добавить в плейлист…"
        )
        AlertDialog.Builder(this)
            .setTitle(track.title)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        prefs.edit().putBoolean("fav_${track.uri}", !fav).apply()
                        if (onlyFav && fav) {
                            rebuildList()
                        } else {
                            trackList.invalidateViews()
                        }
                    }
                    1 -> showAddToPlaylistDialog(track)
                }
            }
            .show()
    }

    private fun showAddToPlaylistDialog(track: Track) {
        val names = PlaylistStore.names(this).toTypedArray()
        val items = mutableListOf("＋ Новый плейлист")
        items.addAll(names)
        AlertDialog.Builder(this)
            .setTitle("Добавить в плейлист")
            .setItems(items.toTypedArray()) { _, which ->
                if (which == 0) {
                    askNewPlaylistName { name ->
                        PlaylistStore.create(this, name)
                        PlaylistStore.addTrack(this, name, track.uri)
                        Toast.makeText(this, "Добавлено в «$name»", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    val name = names[which - 1]
                    val added = PlaylistStore.addTrack(this, name, track.uri)
                    Toast.makeText(
                        this,
                        if (added) "Добавлено в «$name»" else "Уже в «$name»",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            .show()
    }

    private fun askNewPlaylistName(onCreated: (String) -> Unit) {
        val input = EditText(this)
        AlertDialog.Builder(this)
            .setTitle("Название плейлиста")
            .setView(input)
            .setPositiveButton("Создать") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) onCreated(name)
            }
            .setNegativeButton("Отмена", null)
            .show()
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
            MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.TRACK
        )
        contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection,
            "${MediaStore.Audio.Media.IS_MUSIC} != 0",
            null,
            null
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
                        dateModified = c.getLong(9),
                        trackNo = c.getInt(10)
                    )
                )
            }
        }
        rebuildList()
    }

    private fun headerFor(t: Track): String = when (sortMode) {
        0 -> letterOf(t.title)
        1 -> letterOf(t.artist)
        2 -> t.album
        3 -> if (t.year > 0) t.year.toString() else "Год неизвестен"
        4 -> sizeBucket(t.size)
        5 -> durationBucket(t.duration)
        6 -> daysBucket(t.dateAdded)
        7 -> daysBucket(t.dateModified)
        else -> playsBucket(playCount(t.uri))
    }

    private fun sizeBucket(bytes: Long): String {
        val mb = bytes / (1024 * 1024)
        return when {
            mb < 1 -> "меньше 1 МБ"
            mb < 5 -> "1–5 МБ"
            mb < 10 -> "5–10 МБ"
            mb < 20 -> "10–20 МБ"
            mb < 50 -> "20–50 МБ"
            else -> "50+ МБ"
        }
    }

    private fun durationBucket(ms: Long): String {
        val m = ms / 60000
        return if (m < 1) "меньше минуты" else "$m мин"
    }

    private fun daysBucket(epochSeconds: Long): String {
        if (epochSeconds <= 0) return "давно"
        val days = (System.currentTimeMillis() / 1000 - epochSeconds) / 86400
        return when {
            days <= 0 -> "сегодня"
            days == 1L -> "вчера"
            days <= 6 -> "$days дн. назад"
            days <= 30 -> "до месяца назад"
            else -> "давно"
        }
    }

    private fun playsBucket(count: Int): String = when {
        count == 0 -> "не слушали"
        count <= 2 -> "1–2 раза"
        count <= 5 -> "3–5 раз"
        count <= 10 -> "6–10 раз"
        else -> "10+ раз"
    }

    private fun letterOf(s: String): String {
        val c = s.trim().firstOrNull()?.uppercase() ?: return "#"
        return if (c[0].isLetter()) c else "#"
    }

    private fun rebuildList() {
        shown.clear()
        val q = query.trim().lowercase()
        val filtered = tracks.filter { t ->
            val okQuery = q.isEmpty() ||
                t.title.lowercase().contains(q) ||
                t.artist.lowercase().contains(q)
            okQuery && (!onlyFav || isFav(t.uri))
        }

        val byTitle = compareBy<Track> { it.title.lowercase() }
        val byArtist = compareBy<Track> { it.artist.lowercase() }
            .thenBy { it.title.lowercase() }
        val byAlbum = compareBy<Track> { it.album.lowercase() }
            .thenBy { it.trackNo }
            .thenBy { it.title.lowercase() }
        val bySize = compareBy<Track> { it.size }.thenBy { it.title.lowercase() }
        val byDuration = compareBy<Track> { it.duration }.thenBy { it.title.lowercase() }
        val byAdded = compareBy<Track> { it.dateAdded }.thenBy { it.title.lowercase() }
        val byModified = compareBy<Track> { it.dateModified }.thenBy { it.title.lowercase() }
        val byPlays = compareBy<Track> { playCount(it.uri) }.thenBy { it.title.lowercase() }

        val sorted: List<Track> = if (sortMode == 3) {
            val cmp = if (sortReverse)
                compareBy<Track>({ it.year <= 0 }, { -it.year })
            else
                compareBy<Track>({ it.year <= 0 }, { it.year })
            filtered.sortedWith(cmp)
        } else {
            val comparator = when (sortMode) {
                0 -> byTitle
                1 -> byArtist
                2 -> byAlbum
                4 -> bySize
                5 -> byDuration
                6 -> byAdded
                7 -> byModified
                else -> byPlays
            }
            if (sortReverse) filtered.sortedWith(comparator.reversed())
            else filtered.sortedWith(comparator)
        }

        var lastLabel: String? = null
        for (t in sorted) {
            val label = headerFor(t)
            if (label != lastLabel) {
                shown.add(Row.Header(label))
                lastLabel = label
            }
            shown.add(Row.TrackRow(t))
        }

        if (shown.isEmpty()) {
            emptyText.visibility = View.VISIBLE
            emptyText.text = when {
                q.isNotEmpty() -> "Ничего не найдено по запросу"
                onlyFav -> "В избранном пока пусто — тапни сердечко у трека"
                else -> "Музыка не найдена"
            }
            trackList.visibility = View.GONE
        } else {
            emptyText.visibility = View.GONE
            trackList.visibility = View.VISIBLE
        }

        val inflater = LayoutInflater.from(this)
        val adapter = object : ArrayAdapter<Row>(
            this,
            R.layout.item_track,
            shown
        ) {
            override fun getCount(): Int = shown.size
            override fun getItem(position: Int): Row = shown[position]

            override fun getViewTypeCount(): Int = 2
            override fun getItemViewType(position: Int): Int =
                if (shown[position] is Row.Header) 0 else 1

            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val row = shown[position]
                if (row is Row.Header) {
                    val v = (convertView?.takeIf { it.tag == "header" }
                        ?: inflater.inflate(R.layout.item_header, parent, false))
                    v.tag = "header"
                    v.findViewById<TextView>(R.id.headerText).text = row.label
                    return v
                }
                val t = (row as Row.TrackRow).track
                val v = (convertView?.takeIf { it.tag == "track" }
                    ?: inflater.inflate(R.layout.item_track, parent, false))
                v.tag = "track"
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
                val fav = v.findViewById<ImageView>(R.id.favIcon)
                fav.setImageResource(if (isFav(t.uri)) R.drawable.heart_filled else R.drawable.heart_empty)
                fav.setOnClickListener {
                    val now = !isFav(t.uri)
                    prefs.edit().putBoolean("fav_${t.uri}", now).apply()
                    if (onlyFav && !now) {
                        rebuildList()
                    } else {
                        trackList.invalidateViews()
                    }
                }
                return v
            }
        }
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
