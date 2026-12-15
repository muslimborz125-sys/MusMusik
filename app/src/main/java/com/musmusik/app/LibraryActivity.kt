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
import android.widget.GridView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory
import java.net.URLEncoder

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

    private data class AlbumCard(
        val name: String,
        val coverAlbumId: Long,
        val uris: MutableList<String> = mutableListOf(),
        val durations: MutableList<Long> = mutableListOf()
    )

    private data class ArtistCard(
        val name: String,
        val uris: MutableList<String> = mutableListOf(),
        val durations: MutableList<Long> = mutableListOf(),
        val albums: MutableSet<String> = hashSetOf()
    )

    private sealed class Row {
        data class Header(val label: String) : Row()
        data class TrackRow(val track: Track) : Row()
    }

    private val tracks = mutableListOf<Track>()
    private val albums = mutableListOf<AlbumCard>()
    private val artists = mutableListOf<ArtistCard>()
    private val shown = mutableListOf<Row>()
    private val coverCache = HashMap<Long, Bitmap?>()
    private var query = ""
    private var sortMode = 0
    private var sortReverse = false
    private var onlyFav = false
    private var addToPlaylist: String? = null
    private var currentTab = 0

    private var selectionMode = false
    private val selectedUris = HashSet<String>()

    private val sortNames = arrayOf(
        "НАЗВАНИЕ", "ИСПОЛНИТЕЛЬ", "АЛЬБОМ", "ГОД", "РАЗМЕР",
        "ПРОДОЛЖИТЕЛЬНОСТЬ", "ДАТА ДОБАВЛЕНИЯ", "ДАТА ИЗМЕНЕНИЯ", "ПО СЛУШАНИЯМ"
    )

    private val tabIds = intArrayOf(
        R.id.tabTracks, R.id.tabAlbums, R.id.tabArtists, R.id.tabGenres,
        R.id.tabYears, R.id.tabPlaylists, R.id.tabFolders
    )
    private val tabNames = arrayOf(
        "ТРЕКИ", "АЛЬБОМЫ", "ИСПОЛНИТЕЛИ", "ЖАНРЫ", "ГОДА", "ПЛЕЙЛИСТЫ", "ПАПКИ"
    )

    private lateinit var trackList: ListView
    private lateinit var albumGrid: GridView
    private lateinit var artistGrid: GridView
    private lateinit var emptyText: TextView
    private lateinit var searchField: EditText
    private lateinit var btnSort: Button
    private lateinit var btnFav: Button
    private lateinit var selBar: View
    private lateinit var selCount: TextView
    private lateinit var nowPlayingBar: View
    private lateinit var nowPlayingText: TextView
    private lateinit var nowPlayingCover: ImageView
    private lateinit var barPlay: ImageButton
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
        albumGrid = findViewById(R.id.albumGrid)
        artistGrid = findViewById(R.id.artistGrid)
        emptyText = findViewById(R.id.emptyText)
        searchField = findViewById(R.id.searchField)
        btnSort = findViewById(R.id.btnSort)
        btnFav = findViewById(R.id.btnFav)
        selBar = findViewById(R.id.selBar)
        selCount = findViewById(R.id.selCount)
        nowPlayingBar = findViewById(R.id.nowPlayingBar)
        nowPlayingText = findViewById(R.id.nowPlayingText)
        nowPlayingCover = findViewById(R.id.nowPlayingCover)
        barPlay = findViewById(R.id.barPlay)

        if (addToPlaylist != null) {
            findViewById<View>(R.id.tabScroll).visibility = View.GONE
        }

        for (i in tabIds.indices) {
            findViewById<TextView>(tabIds[i]).setOnClickListener {
                if (i == 5) {
                    startActivity(Intent(this, PlaylistActivity::class.java))
                } else {
                    selectTab(i)
                }
            }
        }

        btnFav.setOnClickListener {
            onlyFav = !onlyFav
            updateFavButton()
            rebuildList()
        }
        updateFavButton()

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

        searchField.addTextChangedListener(object : TextWatcher {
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
            } else if (selectionMode) {
                toggleSelect(track)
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
            if (!selectionMode) showTrackMenu(track)
            true
        }

        albumGrid.setOnItemClickListener { _, _, position, _ ->
            val a = albums.getOrNull(position) ?: return@setOnItemClickListener
            openSection("album", a.name, "${a.uris.size} Песни",
                formatTotal(a.durations.sum()), a.uris)
        }

        artistGrid.setOnItemClickListener { _, _, position, _ ->
            val c = artists.getOrNull(position) ?: return@setOnItemClickListener
            openSection("artist", c.name,
                "${c.albums.size} Альбомы • ${c.uris.size} Песни",
                formatTotal(c.durations.sum()), c.uris)
        }

        findViewById<ImageButton>(R.id.btnSelClose).setOnClickListener {
            exitSelection()
        }
        findViewById<Button>(R.id.btnSelAll).setOnClickListener {
            for (r in shown) {
                if (r is Row.TrackRow) selectedUris.add(r.track.uri)
            }
            updateSelBar()
            trackList.invalidateViews()
        }
        findViewById<Button>(R.id.btnSelFav).setOnClickListener {
            if (selectedUris.isEmpty()) return@setOnClickListener
            for (uri in selectedUris) {
                prefs.edit().putBoolean("fav_$uri", true).apply()
            }
            Toast.makeText(this, "Добавлено в избранное: ${selectedUris.size}", Toast.LENGTH_SHORT).show()
            trackList.invalidateViews()
        }
        findViewById<Button>(R.id.btnSelPl).setOnClickListener {
            if (selectedUris.isEmpty()) return@setOnClickListener
            showAddToPlaylistDialogFor(selectedUris.toList())
        }

        findViewById<ImageButton>(R.id.barPrev).setOnClickListener {
            PlayerEngine.playPrev()
            updateNowPlayingBar()
        }
        barPlay.setOnClickListener {
            if (PlayerEngine.isPrepared) {
                if (PlayerEngine.isPlaying()) PlayerEngine.pause() else PlayerEngine.resume()
            }
        }
        findViewById<ImageButton>(R.id.barNext).setOnClickListener {
            PlayerEngine.playNext()
            updateNowPlayingBar()
        }

        nowPlayingText.setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java))
        }
        nowPlayingCover.setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java))
        }

        selectTab(0)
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

    private fun openSection(type: String, title: String, sub1: String, sub2: String, uris: List<String>) {
        val i = Intent(this, SectionActivity::class.java)
        i.putExtra("type", type)
        i.putExtra("title", title)
        i.putExtra("sub1", sub1)
        i.putExtra("sub2", sub2)
        i.putStringArrayListExtra("uris", ArrayList(uris))
        startActivity(i)
    }

    private fun selectTab(index: Int) {
        currentTab = index
        for (i in tabIds.indices) {
            val tv = findViewById<TextView>(tabIds[i])
            if (i == index) {
                tv.setTextColor(0xFFFFFFFF.toInt())
                tv.setBackgroundResource(R.drawable.tab_underline)
            } else {
                tv.setTextColor(0xFF8E8E93.toInt())
                tv.background = null
            }
        }

        trackList.visibility = View.GONE
        albumGrid.visibility = View.GONE
        artistGrid.visibility = View.GONE
        emptyText.visibility = View.GONE

        val isTracks = index == 0
        searchField.visibility = if (isTracks) View.VISIBLE else View.GONE
        btnSort.visibility = if (isTracks) View.VISIBLE else View.GONE
        btnFav.visibility = if (isTracks) View.VISIBLE else View.GONE
        if (!isTracks && selectionMode) exitSelection()

        when (index) {
            0 -> rebuildList()
            1 -> showAlbums()
            2 -> showArtists()
            else -> {
                emptyText.visibility = View.VISIBLE
                emptyText.text = "Раздел «${tabNames[index]}» появится в следующем заходе"
            }
        }
    }

    private fun showAlbums() {
        if (albums.isEmpty()) {
            emptyText.visibility = View.VISIBLE
            emptyText.text = "Альбомов не найдено"
            albumGrid.visibility = View.GONE
            return
        }
        albumGrid.visibility = View.VISIBLE
        val inflater = LayoutInflater.from(this)
        albumGrid.adapter = object : ArrayAdapter<AlbumCard>(
            this, R.layout.item_album, albums
        ) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = convertView ?: inflater.inflate(R.layout.item_album, parent, false)
                val a = albums[position]
                val art = v.findViewById<ImageView>(R.id.albumArt)
                val cover = loadCover(a.coverAlbumId)
                if (cover != null) {
                    art.setImageBitmap(cover)
                } else {
                    art.setImageResource(R.drawable.ic_music_note)
                }
                v.findViewById<TextView>(R.id.albumName).text = a.name
                v.findViewById<TextView>(R.id.albumCount).text = "${a.uris.size} Песни"
                return v
            }
        }
    }

    private fun showArtists() {
        if (artists.isEmpty()) {
            emptyText.visibility = View.VISIBLE
            emptyText.text = "Исполнителей не найдено"
            artistGrid.visibility = View.GONE
            return
        }
        artistGrid.visibility = View.VISIBLE
        val inflater = LayoutInflater.from(this)
        artistGrid.adapter = object : ArrayAdapter<ArtistCard>(
            this, R.layout.item_artist, artists
        ) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = convertView ?: inflater.inflate(R.layout.item_artist, parent, false)
                val c = artists[position]
                val art = v.findViewById<ImageView>(R.id.artistArt)
                val cover = loadCover(coverIdOf(c))
                if (cover != null) {
                    val rd = RoundedBitmapDrawableFactory.create(resources, cover)
                    rd.isCircular = true
                    art.setImageDrawable(rd)
                } else {
                    art.setImageResource(R.drawable.ic_music_note)
                }
                v.findViewById<TextView>(R.id.artistName).text = c.name
                v.findViewById<TextView>(R.id.artistSub).text =
                    "${c.albums.size} Альбомы • ${c.uris.size} Песни"
                return v
            }
        }
    }

    private fun coverIdOf(c: ArtistCard): Long {
        for (t in tracks) {
            if (t.uri == c.uris.firstOrNull()) return t.albumId
        }
        return 0
    }

    private fun updateFavButton() {
        btnFav.text = if (onlyFav) "ИЗБРАННОЕ: ВКЛ" else "ИЗБРАННОЕ: ВЫКЛ"
    }

    private fun isFav(uri: String): Boolean = prefs.getBoolean("fav_$uri", false)

    private fun enterSelection(first: Track) {
        selectionMode = true
        selectedUris.clear()
        selectedUris.add(first.uri)
        searchField.visibility = View.GONE
        btnSort.visibility = View.GONE
        btnFav.visibility = View.GONE
        selBar.visibility = View.VISIBLE
        updateSelBar()
        trackList.invalidateViews()
    }

    private fun exitSelection() {
        selectionMode = false
        selectedUris.clear()
        selBar.visibility = View.GONE
        searchField.visibility = View.VISIBLE
        btnSort.visibility = View.VISIBLE
        btnFav.visibility = View.VISIBLE
        trackList.invalidateViews()
    }

    private fun toggleSelect(track: Track) {
        if (!selectedUris.add(track.uri)) selectedUris.remove(track.uri)
        updateSelBar()
        trackList.invalidateViews()
    }

    private fun updateSelBar() {
        selCount.text = "Выбрано: ${selectedUris.size}"
    }

    private fun showTrackMenu(track: Track) {
        val fav = isFav(track.uri)
        val options = arrayOf(
            if (fav) "Убрать из избранного" else "Добавить в избранное",
            "Воспроизвести далее",
            "В конец очереди",
            "Добавить в плейлист…",
            "Поделиться",
            "Поиск на YouTube",
            "Подробнее",
            "Выбрать…",
            "Отмена"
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
                    1 -> {
                        if (PlayerEngine.queueSize() == 0) {
                            PlayerEngine.setQueue(listOf(track.uri), 0)
                            PlayerEngine.playAt(0)
                        } else {
                            PlayerEngine.insertAfterCurrent(track.uri, track.title)
                            Toast.makeText(this, "Играет следующим", Toast.LENGTH_SHORT).show()
                        }
                    }
                    2 -> {
                        if (PlayerEngine.queueSize() == 0) {
                            PlayerEngine.setQueue(listOf(track.uri), 0)
                            PlayerEngine.playAt(0)
                        } else {
                            PlayerEngine.addToQueueEnd(track.uri, track.title)
                            Toast.makeText(this, "Добавлено в конец очереди", Toast.LENGTH_SHORT).show()
                        }
                    }
                    3 -> showAddToPlaylistDialog(track)
                    4 -> {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, "${track.artist} — ${track.title}")
                        }
                        startActivity(Intent.createChooser(send, "Поделиться"))
                    }
                    5 -> {
                        val q = URLEncoder.encode("${track.artist} ${track.title}", "UTF-8")
                        try {
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$q")))
                        } catch (e: Exception) {
                            Toast.makeText(this, "Нет браузера", Toast.LENGTH_SHORT).show()
                        }
                    }
                    6 -> {
                        val sizeMb = track.size / (1024 * 1024)
                        AlertDialog.Builder(this)
                            .setTitle(track.title)
                            .setMessage(
                                "Исполнитель: ${track.artist}\n" +
                                "Альбом: ${track.album}\n" +
                                "Год: ${if (track.year > 0) track.year.toString() else "неизвестен"}\n" +
                                "Длительность: ${formatDuration(track.duration)}\n" +
                                "Размер: ~$sizeMb МБ\n" +
                                "Слушали: ${playCount(track.uri)} раз"
                            )
                            .setPositiveButton("Ок", null)
                            .show()
                    }
                    7 -> enterSelection(track)
                }
            }
            .show()
    }

    private fun showAddToPlaylistDialog(track: Track) {
        showAddToPlaylistDialogFor(listOf(track.uri))
    }

    private fun showAddToPlaylistDialogFor(uris: List<String>) {
        val names = PlaylistStore.names(this).toTypedArray()
        val items = mutableListOf("＋ Новый плейлист")
        items.addAll(names)
        AlertDialog.Builder(this)
            .setTitle("Добавить в плейлист (${uris.size})")
            .setItems(items.toTypedArray()) { _, which ->
                if (which == 0) {
                    askNewPlaylistName { name ->
                        PlaylistStore.create(this, name)
                        for (u in uris) PlaylistStore.addTrack(this, name, u)
                        Toast.makeText(this, "Добавлено в «$name»", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    val name = names[which - 1]
                    var added = 0
                    for (u in uris) {
                        if (PlaylistStore.addTrack(this, name, u)) added++
                    }
                    Toast.makeText(this, "Добавлено в «$name»: $added", Toast.LENGTH_SHORT).show()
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
                nowPlayingCover.setImageResource(R.drawable.ic_music_note)
            }
            barPlay.setImageResource(
                if (PlayerEngine.isPlaying()) R.drawable.ic_pause else R.drawable.ic_play
            )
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
        buildAlbums()
        buildArtists()
        rebuildList()
    }

    private fun normalize(s: String): String =
        s.trim().replace(Regex("\\s+"), " ")

    private fun splitArtist(s: String): List<String> =
        s.split(Regex("(?i)\\s*(?:feat\\.?|ft\\.?|&)\\s*|\\s*,\\s*"))
            .map { normalize(it) }
            .filter { it.isNotEmpty() }

    private fun buildAlbums() {
        albums.clear()
        val map = LinkedHashMap<String, AlbumCard>()
        for (t in tracks) {
            val key = t.album.trim().lowercase().ifEmpty { "без альбома" }
            val card = map.getOrPut(key) {
                AlbumCard(
                    name = t.album.trim().ifEmpty { "Без альбома" },
                    coverAlbumId = t.albumId
                )
            }
            card.uris.add(t.uri)
            card.durations.add(t.duration)
        }
        albums.addAll(map.values.sortedBy { it.name.lowercase() })
    }

    private fun buildArtists() {
        artists.clear()

        val soloTracks = LinkedHashMap<String, MutableList<Track>>()
        val soloNames = HashMap<String, String>()
        val duetTracks = LinkedHashMap<String, Pair<String, MutableList<Track>>>()

        for (t in tracks) {
            val parts = splitArtist(t.artist)
            if (parts.size <= 1) {
                val key = normalize(t.artist)
                if (key.isEmpty()) continue
                soloTracks.getOrPut(key) { mutableListOf() }.add(t)
                if (!soloNames.containsKey(key)) soloNames[key] = t.artist.trim()
            } else {
                val key = normalize(t.artist)
                duetTracks.getOrPut(key) { Pair(t.artist.trim(), mutableListOf()) }.second.add(t)
            }
        }

        val bigDuets = HashMap<String, Pair<String, MutableList<Track>>>()
        for ((key, p) in duetTracks) {
            if (p.second.size >= 3) bigDuets[key] = p
        }

        val soloInBig = HashSet<String>()
        for ((_, p) in bigDuets) {
            for (part in splitArtist(p.first)) {
                val sk = normalize(part)
                if (sk.isNotEmpty()) soloInBig.add(sk)
            }
        }

        val soloCards = HashMap<String, ArtistCard>()
        val mergedSolo = HashMap<String, MutableList<Track>>()

        for ((key, list) in soloTracks) {
            if (list.size >= 3) {
                val card = ArtistCard(soloNames[key] ?: key)
                for (t in list) {
                    card.uris.add(t.uri)
                    card.durations.add(t.duration)
                    card.albums.add(t.album.trim().lowercase())
                }
                artists.add(card)
                soloCards[key] = card
            } else if (soloInBig.contains(key)) {
                mergedSolo[key] = list
            }
        }

        for ((_, p) in duetTracks) {
            val name = p.first
            val list = p.second
            if (list.size >= 3) {
                val card = ArtistCard(name)
                for (t in list) {
                    card.uris.add(t.uri)
                    card.durations.add(t.duration)
                    card.albums.add(t.album.trim().lowercase())
                }
                for (part in splitArtist(name)) {
                    val sk = normalize(part)
                    for (t in mergedSolo[sk] ?: emptyList()) {
                        card.uris.add(t.uri)
                        card.durations.add(t.duration)
                        card.albums.add(t.album.trim().lowercase())
                    }
                }
                artists.add(card)
            } else {
                for (t in list) {
                    for (part in splitArtist(t.artist)) {
                        val sk = normalize(part)
                        soloCards[sk]?.let { c ->
                            c.uris.add(t.uri)
                            c.durations.add(t.duration)
                            c.albums.add(t.album.trim().lowercase())
                        }
                    }
                }
            }
        }

        artists.sortBy { it.name.lowercase() }
    }

    private fun isRu(t: Track): Boolean {
        val c = t.title.trim().firstOrNull() ?: return false
        return c.code in 0x0400..0x04FF
    }

    private fun startsWithDigit(s: String): Boolean {
        val c = s.trim().firstOrNull() ?: return false
        return c.isDigit()
    }

    private fun formatTotal(ms: Long): String {
        val total = ms / 1000
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) String.format("%d:%02d:%02d", h, m, s)
        else String.format("%d:%02d", m, s)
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
        if (currentTab != 0) return
        shown.clear()
        val q = query.trim().lowercase()
        val filtered = tracks.filter { t ->
            val okQuery = q.isEmpty() ||
                t.title.lowercase().contains(q) ||
                t.artist.lowercase().contains(q)
            okQuery && (!onlyFav || isFav(t.uri))
        }

        val byTitle = compareBy<Track> { if (isRu(it)) 1 else 0 }
            .thenBy { if (startsWithDigit(it.title)) 0 else 1 }
            .thenBy { it.title.lowercase() }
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
                onlyFav -> "В избранном пока пусто — тапни сердечко в меню трека"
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
                val t1 = v.findViewById<TextView>(R.id.text1)
                t1.text = t.title
                val count = playCount(t.uri)
                val plays = if (count > 0) " · слушали: $count" else ""
                v.findViewById<TextView>(R.id.text2).text =
                    "${t.artist} · ${formatDuration(t.duration)}$plays"
                val playing = PlayerEngine.isPrepared && PlayerEngine.currentUri() == t.uri
                t1.setTextColor(if (playing) 0xFFB388FF.toInt() else 0xFFE0E0E0.toInt())
                val art = v.findViewById<ImageView>(R.id.albumArt)
                val cover = loadCover(t.albumId)
                if (cover != null) {
                    art.setImageBitmap(cover)
                } else {
                    art.setImageResource(R.drawable.ic_music_note)
                }
                val check = v.findViewById<ImageView>(R.id.selCheck)
                if (selectionMode) {
                    check.visibility = View.VISIBLE
                    if (selectedUris.contains(t.uri)) {
                        check.setImageResource(R.drawable.ic_check_circle)
                    } else {
                        check.setImageResource(R.drawable.ic_circle_outline)
                    }
                } else {
                    check.visibility = View.GONE
                }
                v.findViewById<ImageView>(R.id.menuMore).setOnClickListener {
                    showTrackMenu(t)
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
