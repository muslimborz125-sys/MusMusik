package com.musmusik.app

import android.content.ContentUris
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.ArrayAdapter
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.net.URLEncoder

class SectionActivity : AppCompatActivity() {

    private data class Entry(
        val uri: String,
        val title: String,
        val artist: String,
        val duration: Long,
        val albumId: Long,
        val album: String,
        val size: Long,
        val year: Int,
        val trackNo: Int,
        val available: Boolean,
        val language: String = "",
        val genre: String = ""
    )

    private val entries = mutableListOf<Entry>()
    private val coverCache = HashMap<Long, Bitmap?>()
    private var type = ""
    private var playlistName = ""
    private lateinit var prefs: SharedPreferences

    private var selectionMode = false
    private val selectedUris = HashSet<String>()

    private lateinit var trackList: ListView
    private lateinit var emptyText: TextView
    private lateinit var selBar: View
    private lateinit var selCount: TextView
    private lateinit var nowPlayingBar: View
    private lateinit var nowPlayingText: TextView
    private lateinit var nowPlayingCover: ImageView
    private lateinit var barPlay: ImageButton

    private val engineListener: () -> Unit = { runOnUiThread { updateNowPlayingBar() } }

    private val refreshHandler = Handler(Looper.getMainLooper())
    private var refreshScheduled = false
    private var pendingRefresh = false
    private var scrollState = AbsListView.OnScrollListener.SCROLL_STATE_IDLE
    private var trackAdapter: BaseAdapter? = null
    private var activeEditor: MetadataEditor? = null

    private val pickCover = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri -> activeEditor?.onImagePicked(uri) }

    private val metadataListener: (MetadataScanner.Progress) -> Unit = { p ->
        if (p.done > 0) {
            runOnUiThread {
                if (!refreshScheduled && !isFinishing) {
                    refreshScheduled = true
                    refreshHandler.postDelayed({
                        refreshScheduled = false
                        if (!isFinishing && !isDestroyed) {
                            refreshSection()
                        }
                    }, 1200)
                }
            }
        }
    }

    private val deleteLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            exitSelection()
            loadContent()
            fillHeader()
            buildList()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_section)

        PlayerEngine.init(this)

        prefs = getSharedPreferences("musmusik", MODE_PRIVATE)
        type = intent.getStringExtra("type") ?: ""
        playlistName = intent.getStringExtra("playlist_name") ?: ""

        findViewById<TextView>(R.id.sectionTitle).text = intent.getStringExtra("title") ?: ""
        findViewById<TextView>(R.id.sectionSub1).text = intent.getStringExtra("sub1") ?: ""
        findViewById<TextView>(R.id.sectionSub2).text = intent.getStringExtra("sub2") ?: ""

        trackList = findViewById(R.id.sectionList)
        emptyText = findViewById(R.id.sectionEmpty)
        selBar = findViewById(R.id.selBar)
        selCount = findViewById(R.id.selCount)
        nowPlayingBar = findViewById(R.id.nowPlayingBar)
        nowPlayingText = findViewById(R.id.nowPlayingText)
        nowPlayingCover = findViewById(R.id.nowPlayingCover)
        barPlay = findViewById(R.id.barPlay)
        trackList.setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(view: AbsListView?, newState: Int) {
                scrollState = newState
                if (newState == AbsListView.OnScrollListener.SCROLL_STATE_IDLE && pendingRefresh) {
                    pendingRefresh = false
                    refreshSection()
                }
            }
            override fun onScroll(view: AbsListView?, firstVisibleItem: Int,
                                  visibleItemCount: Int, totalItemCount: Int) {}
        })

        val addBtn = findViewById<Button>(R.id.btnAddTracks)
        if (type == "playlist") {
            addBtn.visibility = View.VISIBLE
            addBtn.setOnClickListener {
                val i = Intent(this, LibraryActivity::class.java)
                i.putExtra("add_to_playlist", playlistName)
                startActivity(i)
            }
        }

        loadContent()
        fillHeader()

        findViewById<Button>(R.id.btnPlayAll).setOnClickListener {
            val avail = entries.filter { it.available }
            if (avail.isEmpty()) return@setOnClickListener
            PlayerEngine.setQueue(ArrayList(avail.map { it.uri }), 0)
            PlayerEngine.playAt(0)
            markPlayed(avail[0].uri)
            updateNowPlayingBar()
        }
        findViewById<Button>(R.id.btnShuffle).setOnClickListener {
            val avail = entries.filter { it.available }
            if (avail.isEmpty()) return@setOnClickListener
            val list = ArrayList(avail.map { it.uri })
            java.util.Collections.shuffle(list)
            PlayerEngine.setQueue(list, 0)
            PlayerEngine.playAt(0)
            markPlayed(list[0])
            updateNowPlayingBar()
        }

        trackList.setOnItemClickListener { _, _, position, _ ->
            val e = entries.getOrNull(position) ?: return@setOnItemClickListener
            if (!e.available) return@setOnItemClickListener
            if (selectionMode) {
                toggleSelect(e)
            } else {
                val avail = entries.filter { it.available }
                val uris = ArrayList(avail.map { it.uri })
                val index = uris.indexOf(e.uri)
                PlayerEngine.setQueue(uris, index)
                PlayerEngine.playAt(index)
                markPlayed(e.uri)
                updateNowPlayingBar()
            }
        }

        trackList.setOnItemLongClickListener { _, _, position, _ ->
            val e = entries.getOrNull(position) ?: return@setOnItemLongClickListener false
            if (e.available && !selectionMode) {
                showTrackMenu(e)
                true
            } else {
                false
            }
        }

        findViewById<Button>(R.id.btnSelClose).setOnClickListener { exitSelection() }
        findViewById<Button>(R.id.btnSelAll).setOnClickListener {
            for (e in entries) {
                if (e.available) selectedUris.add(e.uri)
            }
            updateSelBar()
            trackList.invalidateViews()
        }
        findViewById<Button>(R.id.btnSelFav).setOnClickListener {
            if (selectedUris.isEmpty()) return@setOnClickListener
            val now = System.currentTimeMillis()
            for (uri in selectedUris) {
                prefs.edit().putBoolean("fav_$uri", true)
                    .putLong("favtime_$uri", now).apply()
            }
            Toast.makeText(this, "Добавлено в избранное: ${selectedUris.size}", Toast.LENGTH_SHORT).show()
            trackList.invalidateViews()
        }
        findViewById<Button>(R.id.btnSelPl).setOnClickListener {
            if (selectedUris.isEmpty()) return@setOnClickListener
            showAddToPlaylistDialogFor(selectedUris.toList())
        }
        findViewById<Button>(R.id.btnSelHide).setOnClickListener {
            if (selectedUris.isEmpty()) return@setOnClickListener
            for (uri in selectedUris) {
                prefs.edit().putBoolean("hidden_$uri", true).apply()
            }
            Toast.makeText(this, "Скрыто: ${selectedUris.size}", Toast.LENGTH_SHORT).show()
            exitSelection()
            loadContent()
            fillHeader()
            buildList()
        }
        findViewById<Button>(R.id.btnSelDel).setOnClickListener {
            if (selectedUris.isEmpty()) return@setOnClickListener
            confirmDelete(selectedUris.toList())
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

        buildList()
    }

    override fun onResume() {
        super.onResume()
        PlayerEngine.addListener(engineListener)
        MetadataScanner.addListener(metadataListener)
        updateNowPlayingBar()
        if (type == "playlist") {
            refreshSection()
        }
    }

    override fun onPause() {
        super.onPause()
        PlayerEngine.removeListener(engineListener)
        MetadataScanner.removeListener(metadataListener)
    }

    private fun markPlayed(uri: String) {
        prefs.edit().putLong("lastplay_$uri", System.currentTimeMillis()).apply()
    }

    private fun refreshSection(force: Boolean = false) {
        if (isFinishing || isDestroyed) return
        if (!force && scrollState != AbsListView.OnScrollListener.SCROLL_STATE_IDLE) {
            pendingRefresh = true
            return
        }
        pendingRefresh = false
        loadContent()
        fillHeader()
        buildList(preservePosition = true)
    }

    private fun initialMetaFor(e: Entry): TrackMeta {
        val stored = MetadataStore.get(e.uri) ?: TrackMeta()
        return stored.copy(
            title = stored.title.ifBlank { e.title },
            artist = stored.artist.ifBlank { e.artist },
            album = stored.album.ifBlank { e.album },
            year = if (stored.year > 0) stored.year else e.year,
            genre = stored.genre.ifBlank { e.genre },
            language = stored.language.ifBlank { e.language }
        )
    }

    private fun openEditor(e: Entry) {
        activeEditor = MetadataEditor(
            activity = this,
            uri = e.uri,
            durationMs = e.duration,
            initial = initialMetaFor(e),
            launchPicker = { pickCover.launch("image/*") },
            onSaved = {
                refreshHandler.post {
                    if (!isFinishing && !isDestroyed) refreshSection(force = true)
                }
            }
        )
        activeEditor?.show()
    }

    private fun isFav(uri: String): Boolean = prefs.getBoolean("fav_$uri", false)

    private fun isHidden(uri: String): Boolean = prefs.getBoolean("hidden_$uri", false)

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

    private fun enterSelection(first: Entry) {
        selectionMode = true
        selectedUris.clear()
        selectedUris.add(first.uri)
        selBar.visibility = View.VISIBLE
        updateSelBar()
        trackList.invalidateViews()
    }

    private fun exitSelection() {
        selectionMode = false
        selectedUris.clear()
        selBar.visibility = View.GONE
        trackList.invalidateViews()
    }

    private fun toggleSelect(e: Entry) {
        if (!selectedUris.add(e.uri)) selectedUris.remove(e.uri)
        updateSelBar()
        trackList.invalidateViews()
    }

    private fun updateSelBar() {
        selCount.text = "Выбрано: ${selectedUris.size}"
    }

    private fun confirmDelete(uris: List<String>) {
        val mediaUris = uris.mapNotNull { runCatching { Uri.parse(it) }.getOrNull() }
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                val pi = MediaStore.createDeleteRequest(contentResolver, mediaUris)
                deleteLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                return
            } catch (e: Exception) {
                hideAfterDelete(mediaUris)
                return
            }
        }
        var ok = 0
        for (u in mediaUris) {
            try {
                if (contentResolver.delete(u, null, null) > 0) ok++
            } catch (e: Exception) {
                android.util.Log.w("SectionActivity", "Failed to delete media item", e)
            }
        }
        if (ok > 0) {
            Toast.makeText(this, "Удалено: $ok", Toast.LENGTH_SHORT).show()
            exitSelection()
            loadContent()
            fillHeader()
            buildList()
        } else {
            hideAfterDelete(mediaUris)
        }
    }

    private fun hideAfterDelete(uris: List<Uri>) {
        for (u in uris) {
            prefs.edit().putBoolean("hidden_$u", true).apply()
        }
        Toast.makeText(this, "Файлы скрыты (система не разрешила удаление)", Toast.LENGTH_LONG).show()
        exitSelection()
        loadContent()
        fillHeader()
        buildList()
    }

    private fun showTrackMenu(e: Entry) {
        val fav = isFav(e.uri)
        val list = mutableListOf<String>()
        if (type == "playlist") list.add("Убрать из плейлиста")
        list.add(if (fav) "Убрать из избранного" else "Добавить в избранное")
        list.add("Воспроизвести далее")
        list.add("В конец очереди")
        list.add("Добавить в плейлист…")
        list.add("Поделиться")
        list.add("Поиск на YouTube")
        list.add("Подробнее")
        list.add("Редактировать")
        list.add("Выбрать…")
        list.add("Отмена")
        val options = list.toTypedArray()
        val offset = if (type == "playlist") 1 else 0

        AlertDialog.Builder(this)
            .setTitle(e.title)
            .setItems(options) { _, which ->
                when (which - offset) {
                    -1 -> {
                        PlaylistStore.removeTrack(this, playlistName, e.uri)
                        loadContent()
                        fillHeader()
                        buildList()
                        Toast.makeText(this, "Убрано из «$playlistName»", Toast.LENGTH_SHORT).show()
                    }
                    0 -> {
                        if (!fav) {
                            prefs.edit().putBoolean("fav_${e.uri}", true)
                                .putLong("favtime_${e.uri}", System.currentTimeMillis()).apply()
                        } else {
                            prefs.edit().putBoolean("fav_${e.uri}", false)
                                .remove("favtime_${e.uri}").apply()
                        }
                        trackList.invalidateViews()
                    }
                    1 -> {
                        if (PlayerEngine.queueSize() == 0) {
                            PlayerEngine.setQueue(listOf(e.uri), 0)
                            PlayerEngine.playAt(0)
                        } else {
                            PlayerEngine.insertAfterCurrent(e.uri, e.title)
                            Toast.makeText(this, "Играет следующим", Toast.LENGTH_SHORT).show()
                        }
                    }
                    2 -> {
                        if (PlayerEngine.queueSize() == 0) {
                            PlayerEngine.setQueue(listOf(e.uri), 0)
                            PlayerEngine.playAt(0)
                        } else {
                            PlayerEngine.addToQueueEnd(e.uri, e.title)
                            Toast.makeText(this, "Добавлено в конец очереди", Toast.LENGTH_SHORT).show()
                        }
                    }
                    3 -> showAddToPlaylistDialogFor(listOf(e.uri))
                    4 -> {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, "${e.artist} — ${e.title}")
                        }
                        startActivity(Intent.createChooser(send, "Поделиться"))
                    }
                    5 -> {
                        val q = URLEncoder.encode("${e.artist} ${e.title}", "UTF-8")
                        try {
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$q")))
                        } catch (ex: Exception) {
                            Toast.makeText(this, "Нет браузера", Toast.LENGTH_SHORT).show()
                        }
                    }
                    6 -> {
                        val sizeMb = e.size / (1024 * 1024)
                        val meta = MetadataStore.get(e.uri)
                        AlertDialog.Builder(this)
                            .setTitle(e.title)
                            .setMessage(
                                "Исполнитель: ${e.artist}\n" +
                                "Альбом: ${e.album.ifEmpty { "Без альбома" }}\n" +
                                "Жанр: ${meta?.genre?.takeIf { it.isNotEmpty() } ?: e.genre.ifEmpty { "неизвестен" }}\n" +
                                "Год: ${if (e.year > 0) e.year.toString() else "неизвестен"}\n" +
                                "Язык: ${e.language.ifEmpty { meta?.language ?: "неизвестен" }}\n" +
                                "Длительность: ${formatDuration(e.duration)}\n" +
                                "Размер: ~$sizeMb МБ\n" +
                                "Слушали: ${prefs.getInt("play_${e.uri}", 0)} раз"
                            )
                            .setPositiveButton("Ок", null)
                            .setNeutralButton("Редактировать") { d, _ ->
                                d.dismiss()
                                openEditor(e)
                            }
                            .show()
                    }
                    7 -> openEditor(e)
                    8 -> enterSelection(e)
                }
            }
            .show()
    }

    private fun showAddToPlaylistDialogFor(uris: List<String>) {
        val names = PlaylistStore.names(this).toTypedArray()
        val items = mutableListOf("＋ Новый плейлист")
        items.addAll(names)
        AlertDialog.Builder(this)
            .setTitle("Добавить в плейлист (${uris.size})")
            .setItems(items.toTypedArray()) { _, which ->
                if (which == 0) {
                    val input = android.widget.EditText(this)
                    AlertDialog.Builder(this)
                        .setTitle("Название плейлиста")
                        .setView(input)
                        .setPositiveButton("Создать") { _, _ ->
                            val name = input.text.toString().trim()
                            if (name.isNotEmpty()) {
                                PlaylistStore.create(this, name)
                                for (u in uris) PlaylistStore.addTrack(this, name, u)
                                Toast.makeText(this, "Добавлено в «$name»", Toast.LENGTH_SHORT).show()
                            }
                        }
                        .setNegativeButton("Отмена", null)
                        .show()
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

    private fun loadContent() {
        entries.clear()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.DATA
        )
        val byUri = HashMap<String, Array<Any>>()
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
                val uriStr = uri.toString()
                val meta = MetadataStore.get(uriStr)
                val path = c.getString(9) ?: ""
                val rawTitle = FileNameParser.cleanDisplayTitle(c.getString(1) ?: "")
                    .ifEmpty { "Без названия" }
                val rawArtist = FileNameParser.sanitize(c.getString(2) ?: "")
                val rawAlbum = FileNameParser.sanitize(c.getString(5) ?: "")
                val title = meta?.title?.takeIf {
                    it.isNotBlank() && !FileNameParser.isJunk(it)
                } ?: rawTitle
                val artist = resolveArtist(meta, rawArtist, path)
                val album = resolveAlbum(meta, rawAlbum, path)
                val year = if (meta != null && meta.year > 0) meta.year else c.getInt(7)
                val genre = meta?.genre?.takeIf { it.isNotBlank() }
                    ?.let { GenreNormalizer.label(it) } ?: ""
                val language = meta?.language?.takeIf { it.isNotBlank() }
                    ?: LanguageDetector.detect(title, artist, album, genre)
                        .ifBlank { LanguageDetector.UNKNOWN }
                byUri[uriStr] = arrayOf(
                    title,
                    artist,
                    c.getLong(3),
                    c.getLong(4),
                    album,
                    c.getLong(6),
                    year,
                    c.getInt(8),
                    language,
                    genre
                )
            }
        }

        if (type == "playlist") {
            val uris = PlaylistStore.tracks(this, playlistName)
            for (u in uris) {
                if (isHidden(u)) continue
                val row = byUri[u]
                if (row != null) {
                    entries.add(
                        Entry(
                            uri = u,
                            title = row[0] as String,
                            artist = row[1] as String,
                            duration = row[2] as Long,
                            albumId = row[3] as Long,
                            album = row[4] as String,
                            size = row[5] as Long,
                            year = row[6] as Int,
                            trackNo = row[7] as Int,
                            available = true,
                            language = row[8] as String,
                            genre = row[9] as String
                        )
                    )
                } else {
                    entries.add(Entry(u, "Трек недоступен", "", 0, 0, "", 0, 0, 0, false))
                }
            }
        } else {
            val wanted = intent.getStringArrayListExtra("uris") ?: ArrayList()
            for (u in wanted) {
                if (isHidden(u)) continue
                val row = byUri[u] ?: continue
                entries.add(
                    Entry(
                        uri = u,
                        title = row[0] as String,
                        artist = row[1] as String,
                        duration = row[2] as Long,
                        albumId = row[3] as Long,
                        album = row[4] as String,
                        size = row[5] as Long,
                        year = row[6] as Int,
                        trackNo = row[7] as Int,
                        available = true,
                        language = row[8] as String,
                        genre = row[9] as String
                    )
                )
            }
        }
    }

    private fun resolveArtist(meta: TrackMeta?, rawArtist: String, path: String): String {
        val unknown = setOf("<unknown>", "unknown", "unknown artist", "неизвестный исполнитель")
        val m = meta?.artist?.trim().orEmpty()
        if (m.isNotBlank() && m.lowercase() !in unknown &&
            !FileNameParser.isJunk(m) && !FileNameParser.isGenericTitle(m) &&
            !FileNameParser.looksBad(m) &&
            (meta?.source == MetadataStore.SOURCE_ONLINE || !FileNameParser.isFolderLike(m, path))
        ) return m
        val raw = rawArtist.trim()
        if (raw.isNotBlank() && raw.lowercase() !in unknown &&
            !FileNameParser.isJunk(raw) && !FileNameParser.isGenericTitle(raw) &&
            !FileNameParser.looksBad(raw) && !FileNameParser.isFolderLike(raw, path)
        ) return raw
        return "Неизвестный исполнитель"
    }

    private fun resolveAlbum(meta: TrackMeta?, rawAlbum: String, path: String): String {
        val m = meta?.album?.trim().orEmpty()
        val online = meta?.source == MetadataStore.SOURCE_ONLINE
        if (m.isNotBlank() &&
            !FileNameParser.isBadAlbum(m, path, rejectFolders = !online) &&
            (online || !FileNameParser.isFolderLike(m, path))
        ) return m
        val raw = rawAlbum.trim()
        if (raw.isNotBlank() &&
            !FileNameParser.isBadAlbum(raw, path, rejectFolders = true)
        ) return raw
        return ""
    }

    private fun fillHeader() {
        val ids = LinkedHashMap<Long, String>()
        for (e in entries) {
            if (e.available && !ids.containsKey(e.albumId)) ids[e.albumId] = e.uri
        }
        val list = ids.keys.toList().take(4)
        val arts = listOf(
            findViewById<ImageView>(R.id.art1),
            findViewById<ImageView>(R.id.art2),
            findViewById<ImageView>(R.id.art3),
            findViewById<ImageView>(R.id.art4)
        )
        if (list.isEmpty()) {
            for (a in arts) a.setImageResource(R.drawable.ic_music_note)
            return
        }
        for (i in arts.indices) {
            val albumId = list[i % list.size]
            val bmp = loadCover(albumId, ids[albumId])
            if (bmp != null) arts[i].setImageBitmap(bmp)
            else arts[i].setImageResource(R.drawable.ic_music_note)
        }
    }

    private fun isRu(title: String): Boolean {
        val c = title.trim().firstOrNull() ?: return false
        return c.code in 0x0400..0x04FF
    }

    private fun startsWithDigit(s: String): Boolean {
        val c = s.trim().firstOrNull() ?: return false
        return c.isDigit()
    }

    private fun buildList(preservePosition: Boolean = false) {
        val first = if (preservePosition) trackList.firstVisiblePosition else 0
        val top = if (preservePosition) trackList.getChildAt(0)?.top ?: 0 else 0
        val sorted = when (type) {
            "album" -> entries.sortedWith(
                compareBy<Entry> { it.trackNo }.thenBy { it.title.lowercase() }
            )
            "playlist", "smart" -> entries.toList()
            else -> entries.sortedWith(
                compareBy<Entry> { if (isRu(it.title)) 1 else 0 }
                    .thenBy { if (startsWithDigit(it.title)) 0 else 1 }
                    .thenBy { it.title.lowercase() }
            )
        }
        entries.clear()
        entries.addAll(sorted)

        if (entries.none { it.available }) {
            emptyText.visibility = View.VISIBLE
            trackList.visibility = View.GONE
        } else {
            emptyText.visibility = View.GONE
            trackList.visibility = View.VISIBLE
        }

        val adapter = trackAdapter ?: object : BaseAdapter() {
            private val inflater = LayoutInflater.from(this@SectionActivity)
            override fun hasStableIds(): Boolean = true
            override fun getCount(): Int = entries.size
            override fun getItem(position: Int): Any = entries[position]
            override fun getItemId(position: Int): Long = entries[position].uri.hashCode().toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = convertView ?: inflater.inflate(R.layout.item_track, parent, false)
                val e = entries[position]
                val t1 = v.findViewById<TextView>(R.id.text1)
                t1.text = e.title
                if (e.available) {
                    val count = prefs.getInt("play_${e.uri}", 0)
                    val plays = if (count > 0) " · слушали: $count" else ""
                    v.findViewById<TextView>(R.id.text2).text =
                        "${e.artist} · ${formatDuration(e.duration)}$plays"
                    t1.setTextColor(0xFFE0E0E0.toInt())
                } else {
                    v.findViewById<TextView>(R.id.text2).text = "файл не найден"
                    t1.setTextColor(0xFF6B6B6B.toInt())
                }
                val playing = e.available && PlayerEngine.isPrepared &&
                    PlayerEngine.currentUri() == e.uri
                if (playing) t1.setTextColor(0xFFB388FF.toInt())
                val art = v.findViewById<ImageView>(R.id.albumArt)
                if (e.available) {
                    val cover = loadCover(e.albumId, e.uri)
                    if (cover != null) art.setImageBitmap(cover)
                    else art.setImageResource(R.drawable.ic_music_note)
                } else {
                    art.setImageResource(R.drawable.ic_music_note)
                }
                val check = v.findViewById<ImageView>(R.id.selCheck)
                if (selectionMode) {
                    check.visibility = View.VISIBLE
                    if (selectedUris.contains(e.uri)) {
                        check.setImageResource(R.drawable.ic_check_circle)
                    } else {
                        check.setImageResource(R.drawable.ic_circle_outline)
                    }
                } else {
                    check.visibility = View.GONE
                }
                v.findViewById<ImageView>(R.id.menuMore).setOnClickListener {
                    if (e.available) showTrackMenu(e)
                }
                return v
            }
        }.also {
            trackAdapter = it
            trackList.adapter = it
        }
        adapter.notifyDataSetChanged()
        if (preservePosition && scrollState == AbsListView.OnScrollListener.SCROLL_STATE_IDLE) {
            trackList.setSelectionFromTop(first, top)
        }
    }

    private fun loadCover(albumId: Long, uri: String? = null): Bitmap? {
        if (uri != null) {
            val metaCover = MetadataStore.cover(uri)
            if (metaCover != null) return metaCover
        }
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
