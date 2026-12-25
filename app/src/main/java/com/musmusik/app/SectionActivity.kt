package com.musmusik.app

import android.animation.ValueAnimator
import android.content.ContentUris
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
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

    private val engineListener: () -> Unit = {
        runOnUiThread {
            updateNowPlayingBar()
            trackList.invalidateViews()
        }
    }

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
                PlayerEngine.playAt(PlayerEngine.queuePos)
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
        nowPlayingBar.setOnClickListener { startActivity(Intent(this, MainActivity::class.java)) }
        nowPlayingText.setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java))
        }
        nowPlayingCover.setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java))
        }

        buildList()
        applyTheme()
    }

    override fun onResume() {
        super.onResume()
        PlayerEngine.addListener(engineListener)
        MetadataScanner.addListener(metadataListener)
        applyTheme()
        updateNowPlayingBar()
        trackList.invalidateViews()
        if (type == "playlist") {
            refreshSection()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 4202) {
            val uri = MetadataEditor.pendingWriteUri
            val meta = MetadataEditor.pendingWriteMeta
            MetadataEditor.pendingWriteUri = null
            MetadataEditor.pendingWriteMeta = null
            if (resultCode == RESULT_OK && uri != null && meta != null) {
                Thread {
                    val outcome = TagWriter.writeToFile(applicationContext, uri, meta)
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) {
                            val msg = when {
                                outcome.embedded -> "Метаданные записаны в теги файла"
                                outcome.updated -> "Метаданные записаны"
                                else -> "Не удалось записать теги"
                            }
                            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                            refreshSection(force = true)
                        }
                    }
                }.start()
            }
        }
    }

    private var sectionTheme = defaultTheme()

    private fun applyTheme() {
        val theme = ThemeManager.current(this)
        sectionTheme = theme
        ThemeUi.applyWindow(this, theme)
        val bg = findViewById<BackgroundView>(R.id.sectionBackground)
        if (bg != null) {
            bg.setTheme(theme)
            bg.setAnimateAllowed(Motion.enabled(this, theme) && !AppearanceSettings.effectsOff(this))
            bg.setPlaying(PlayerEngine.isPlaying())
            applyDynamicBackground(theme)
        }
        findViewById<View>(R.id.sectionRoot)?.background = android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)
        findViewById<View>(R.id.sectionHero)?.let {
            ThemeUi.styleCard(it, theme, 26f, strong = true, hero = true, elevated = true)
        }
        findViewById<View>(R.id.sectionCover)?.background = ThemeUi.rounded(theme.surface, 16f)
        val artIds = intArrayOf(R.id.art1, R.id.art2, R.id.art3, R.id.art4)
        for (id in artIds) {
            findViewById<ImageView>(id)?.let { art ->
                art.background = ThemeUi.rounded(theme.surface, 10f)
                ThemeUi.applyCoverShape(art, theme, 10f)
            }
        }
        findViewById<TextView>(R.id.sectionTitle)?.apply {
            setTextColor(theme.textPrimary)
            ThemeUi.applyTypeface(this, theme, true)
            maxLines = 2
        }
        findViewById<TextView>(R.id.sectionSub1)?.setTextColor(theme.textSecondary)
        findViewById<TextView>(R.id.sectionSub2)?.setTextColor(theme.textSecondary)
        emptyText.setTextColor(theme.textSecondary)
        ThemeUi.styleTextButton(findViewById(R.id.btnPlayAll), theme, true)
        ThemeUi.styleTextButton(findViewById(R.id.btnShuffle), theme, false)
        ThemeUi.styleTextButton(findViewById(R.id.btnAddTracks), theme, false)
        ThemeUi.styleCard(selBar, theme, 20f, strong = true, elevated = false)
        selCount.setTextColor(theme.playing)
        val smallButtons = listOf(
            R.id.btnSelClose, R.id.btnSelAll, R.id.btnSelFav, R.id.btnSelPl,
            R.id.btnSelHide, R.id.btnSelDel
        )
        for (id in smallButtons) {
            findViewById<Button>(id)?.let { ThemeUi.styleTextButton(it, theme, false) }
        }
        ThemeUi.styleMini(nowPlayingBar, nowPlayingCover, nowPlayingText, theme)
        nowPlayingText.setTextColor(theme.textPrimary)
        Transport.apply(barPlay, theme, true)
        ThemeUi.styleIconButton(findViewById(R.id.barPrev), theme, false)
        ThemeUi.styleIconButton(findViewById(R.id.barNext), theme, false)
        ThemeUi.applyCoverShape(nowPlayingCover, theme, 12f)
        ThemeUi.styleList(trackList, theme)
        trackList.invalidateViews()
    }

    private fun applyDynamicBackground(theme: AppTheme) {
        val bg = findViewById<BackgroundView>(R.id.sectionBackground) ?: return
        val useDynamic = theme.dynamicCover || AppearanceSettings.dynamicCover(this)
        val extracted = if (useDynamic && PlayerEngine.isPrepared) CoverPalette.extract(PlayerEngine.cover) else null
        if (extracted != null) {
            bg.setDynamicColors(
                ThemeUi.blend(theme.accent, extracted, 0.65f),
                ThemeUi.blend(theme.background, extracted, 0.10f),
                ThemeUi.blend(theme.backgroundEnd, extracted, 0.14f)
            )
        } else {
            bg.setDynamicColors(null, null, null)
        }
    }

    private fun withAlphaSafe(color: Int, alpha: Int): Int =
        ThemeUi.withAlpha(color, alpha)

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onPause() {
        super.onPause()
        PlayerEngine.removeListener(engineListener)
        MetadataScanner.removeListener(metadataListener)
        if (::trackList.isInitialized) {
            for (i in 0 until trackList.childCount) {
                val bar = trackList.getChildAt(i)?.findViewById<View>(R.id.playingBar)
                (bar?.getTag(R.id.playingBar) as? ValueAnimator)?.cancel()
                bar?.alpha = 1f
            }
        }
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
                nowPlayingCover.imageTintList = null
            } else {
                val t = ThemeManager.current(this)
                nowPlayingCover.setImageDrawable(PlaceholderArtDrawable(t, PlayerEngine.title))
                nowPlayingCover.imageTintList = null
            }
            applyDynamicBackground(ThemeManager.current(this))
            findViewById<BackgroundView>(R.id.sectionBackground)?.setPlaying(PlayerEngine.isPlaying())
            barPlay.setImageResource(
                if (PlayerEngine.isPlaying()) R.drawable.ic_pause else R.drawable.ic_play
            )
            nowPlayingBar.visibility = View.VISIBLE
        } else {
            nowPlayingBar.visibility = View.GONE
            findViewById<BackgroundView>(R.id.sectionBackground)?.setPlaying(false)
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

    private fun toggleFavorite(uri: String, currentlyFav: Boolean) {
        if (!currentlyFav) {
            prefs.edit().putBoolean("fav_$uri", true)
                .putLong("favtime_$uri", System.currentTimeMillis()).apply()
        } else {
            prefs.edit().putBoolean("fav_$uri", false)
                .remove("favtime_$uri").apply()
        }
    }

    private fun movePlaylistTrack(uri: String, delta: Int) {
        if (PlaylistStore.moveTrack(this, playlistName, uri, delta)) {
            loadContent()
            fillHeader()
            buildList(preservePosition = false)
            Toast.makeText(
                this,
                if (delta < 0) "Трек перемещён выше" else "Трек перемещён ниже",
                Toast.LENGTH_SHORT
            ).show()
        } else {
            Toast.makeText(this, "Дальше двигать некуда", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showTrackMenu(e: Entry) {
        val fav = isFav(e.uri)
        val options = ArrayList<String>()
        val actions = ArrayList<() -> Unit>()

        fun add(text: String, action: () -> Unit) {
            options.add(text)
            actions.add(action)
        }

        if (type == "playlist") {
            add("Убрать из плейлиста") {
                PlaylistStore.removeTrack(this, playlistName, e.uri)
                loadContent()
                fillHeader()
                buildList()
                Toast.makeText(this, "Убрано из «$playlistName»", Toast.LENGTH_SHORT).show()
            }
            val playlistUris = PlaylistStore.tracks(this, playlistName)
            val currentIndex = playlistUris.indexOf(e.uri)
            if (currentIndex > 0) {
                add("⬆ Переместить вверх") { movePlaylistTrack(e.uri, -1) }
            }
            if (currentIndex >= 0 && currentIndex < playlistUris.lastIndex) {
                add("⬇ Переместить вниз") { movePlaylistTrack(e.uri, 1) }
            }
        }
        add(if (fav) "Убрать из избранного" else "Добавить в избранное") {
            toggleFavorite(e.uri, fav)
            trackList.invalidateViews()
        }
        add("Воспроизвести далее") {
            if (PlayerEngine.queueSize() == 0) {
                PlayerEngine.setQueue(listOf(e.uri), 0)
                PlayerEngine.playAt(0)
            } else {
                PlayerEngine.insertAfterCurrent(e.uri, e.title)
                Toast.makeText(this, "Играет следующим", Toast.LENGTH_SHORT).show()
            }
        }
        add("В конец очереди") {
            if (PlayerEngine.queueSize() == 0) {
                PlayerEngine.setQueue(listOf(e.uri), 0)
                PlayerEngine.playAt(0)
            } else {
                PlayerEngine.addToQueueEnd(e.uri, e.title)
                Toast.makeText(this, "Добавлено в конец очереди", Toast.LENGTH_SHORT).show()
            }
        }
        add("Добавить в плейлист…") { showAddToPlaylistDialogFor(listOf(e.uri)) }
        add("Поделиться") {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, "${e.artist} — ${e.title}")
            }
            startActivity(Intent.createChooser(send, "Поделиться"))
        }
        add("Поиск на YouTube") {
            val q = URLEncoder.encode("${e.artist} ${e.title}", "UTF-8")
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$q")))
            } catch (ex: Exception) {
                Toast.makeText(this, "Нет браузера", Toast.LENGTH_SHORT).show()
            }
        }
        add("Подробнее") {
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
                .showThemed()
        }
        add("Редактировать") { openEditor(e) }
        add("Выбрать…") { enterSelection(e) }
        add("Отмена") {}

        AlertDialog.Builder(this)
            .setTitle(e.title)
            .setItems(options.toTypedArray()) { _, which ->
                actions.getOrNull(which)?.invoke()
            }
            .showThemed()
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
                        .showThemed()
                } else {
                    val name = names[which - 1]
                    var added = 0
                    for (u in uris) {
                        if (PlaylistStore.addTrack(this, name, u)) added++
                    }
                    Toast.makeText(this, "Добавлено в «$name»: $added", Toast.LENGTH_SHORT).show()
                }
            }
            .showThemed()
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
        if (type == "playlist") {
            val customPath = PlaylistStore.coverPath(this, playlistName)
            if (customPath.isNotBlank() && java.io.File(customPath).isFile) {
                val bmp = try {
                    BitmapFactory.decodeFile(customPath)?.let {
                        if (maxOf(it.width, it.height) > 360) {
                            val ratio = 360f / maxOf(it.width, it.height)
                            Bitmap.createScaledBitmap(it, (it.width * ratio).toInt().coerceAtLeast(1),
                                (it.height * ratio).toInt().coerceAtLeast(1), true)
                        } else it
                    }
                } catch (_: Exception) { null }
                if (bmp != null) {
                    for (a in arts) a.setImageBitmap(bmp)
                    return
                }
            }
            val mood = PlaylistMoods.byId(PlaylistStore.mood(this, playlistName))
            if (mood != null) {
                val empty = 0
                // Show mood colour on header tiles when no custom photo exists.
                for (a in arts) {
                    a.setImageDrawable(ThemeUi.rounded(mood.color, 4f))
                }
                return
            }
        }
        if (list.isEmpty()) {
            val t = ThemeManager.current(this)
            for (a in arts) {
                a.setImageDrawable(PlaceholderArtDrawable(t, findViewById<TextView>(R.id.sectionTitle)?.text?.toString() ?: "MusMusik"))
                a.imageTintList = null
            }
            return
        }
        for (i in arts.indices) {
            val albumId = list[i % list.size]
            val bmp = loadCover(albumId, ids[albumId])
            if (bmp != null) {
                arts[i].setImageBitmap(bmp)
                arts[i].imageTintList = null
            } else {
                val t = ThemeManager.current(this)
                arts[i].setImageDrawable(PlaceholderArtDrawable(t, albumId.toString()))
                arts[i].imageTintList = null
            }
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
            "playlist" -> entries.toList()
            "smart" -> if (intent.getStringExtra("title") == "Избранное") {
                TrackSorting.favorites(entries, { it.title }, { it.artist })
            } else entries.toList()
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
                val theme = sectionTheme
                val row = v.findViewById<View>(R.id.trackRow)
                val bar = v.findViewById<View>(R.id.playingBar)
                val t1 = v.findViewById<TextView>(R.id.text1)
                val t2 = v.findViewById<TextView>(R.id.text2)
                t1.text = e.title
                val playing = e.available && PlayerEngine.isPrepared &&
                    PlayerEngine.currentUri() == e.uri
                if (e.available) {
                    val count = prefs.getInt("play_${e.uri}", 0)
                    val plays = if (count > 0) " · слушали: $count" else ""
                    t2.text = "${e.artist} · ${formatDuration(e.duration)}$plays"
                    t1.setTextColor(if (playing) theme.playing else theme.textPrimary)
                    t2.setTextColor(
                        if (playing) ThemeUi.withAlpha(theme.playing, 225) else theme.textSecondary
                    )
                    row.background = if (playing) ThemeUi.playingRowBackground(theme, v.context)
                    else ThemeUi.normalRowBackground(theme, v.context)
                    row.clipToOutline = true
                    row.elevation = if (playing && theme.glow) dp(4).toFloat()
                    else if (theme.glow) dp(1).toFloat() else 0f
                    ThemeUi.applyTypeface(t1, theme, playing)
                    ThemeUi.applyTypeface(t2, theme)
                    t1.maxLines = if (theme.libraryLayout == "compact") 1 else 2
                    if (playing) {
                        bar.visibility = View.VISIBLE
                        bar.background = ThemeUi.rounded(theme.playing, 100f)
                        pulseIndicator(bar, Motion.enabled(this@SectionActivity, theme))
                    } else {
                        bar.visibility = View.GONE
                        (bar.getTag(R.id.playingBar) as? ValueAnimator)?.cancel()
                        bar.setTag(R.id.playingBar, null)
                        bar.alpha = 1f
                    }
                } else {
                    t2.text = "файл не найден"
                    t1.setTextColor(0xFF6B6B6B.toInt())
                    t2.setTextColor(0xFF6B6B6B.toInt())
                    row.background = ThemeUi.normalRowBackground(theme, v.context)
                    row.clipToOutline = true
                    row.elevation = 0f
                    bar.visibility = View.GONE
                    (bar.getTag(R.id.playingBar) as? ValueAnimator)?.cancel()
                    bar.setTag(R.id.playingBar, null)
                    bar.alpha = 1f
                }
                val art = v.findViewById<ImageView>(R.id.albumArt)
                art.background = ThemeUi.rounded(theme.surface, 12f)
                if (e.available) {
                    val cover = loadCover(e.albumId, e.uri)
                    if (cover != null) {
                        art.setImageBitmap(cover)
                        art.imageTintList = null
                    } else {
                        art.setImageDrawable(PlaceholderArtDrawable(theme, e.album.ifBlank { e.title }))
                        art.imageTintList = null
                    }
                } else {
                    art.setImageDrawable(PlaceholderArtDrawable(theme, e.title))
                    art.imageTintList = null
                }
                ThemeUi.applyCoverShape(art, theme, 12f)
                val check = v.findViewById<ImageView>(R.id.selCheck)
                check.imageTintList = ColorStateList.valueOf(theme.accent)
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
                val more = v.findViewById<ImageView>(R.id.menuMore)
                more.imageTintList = ColorStateList.valueOf(theme.textSecondary)
                more.setOnClickListener {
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

    private fun pulseIndicator(bar: View, animate: Boolean) {
        (bar.getTag(R.id.playingBar) as? ValueAnimator)?.cancel()
        bar.alpha = 1f
        if (animate) {
            val anim = ValueAnimator.ofFloat(1f, 0.32f).apply {
                duration = 520
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                addUpdateListener { bar.alpha = it.animatedValue as Float }
                start()
            }
            bar.setTag(R.id.playingBar, anim)
        } else {
            bar.setTag(R.id.playingBar, null)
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
