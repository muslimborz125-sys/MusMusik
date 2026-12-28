package com.musmusik.app

import android.Manifest
import android.animation.ValueAnimator
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.ArrayAdapter
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.GridView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.net.URLEncoder

class LibraryActivity : AppCompatActivity() {

    private data class Track(
        val uri: String,
        val title: String,
        val artist: String,
        val duration: Long,
        val albumId: Long,
        val album: String,
        val genre: String,
        val size: Long,
        val year: Int,
        val dateAdded: Long,
        val dateModified: Long,
        val trackNo: Int,
        val path: String,
        val language: String = ""
    )

    private data class AlbumCard(
        val name: String,
        val coverAlbumId: Long,
        val uris: MutableList<String> = mutableListOf(),
        val durations: MutableList<Long> = mutableListOf(),
        val key: String = name.lowercase()
    )

    private data class ArtistCard(
        val name: String,
        val uris: MutableList<String> = mutableListOf(),
        val durations: MutableList<Long> = mutableListOf(),
        val albums: MutableSet<String> = hashSetOf()
    )

    private data class GenreCard(
        val name: String,
        val coverAlbumId: Long,
        val uris: MutableList<String> = mutableListOf(),
        val durations: MutableList<Long> = mutableListOf()
    )

    private data class YearCard(
        val year: Int,
        val uris: MutableList<String> = mutableListOf(),
        val durations: MutableList<Long> = mutableListOf()
    )

    private data class FolderCard(
        val name: String,
        val path: String,
        val uris: MutableList<String> = mutableListOf(),
        val durations: MutableList<Long> = mutableListOf()
    )

    private data class LanguageCard(
        val name: String,
        val coverAlbumId: Long,
        val uris: MutableList<String> = mutableListOf(),
        val durations: MutableList<Long> = mutableListOf()
    )

    private sealed class Row {
        data class Header(val label: String) : Row()
        data class TrackRow(val track: Track) : Row()
    }

    private class SimpleCardAdapter<T : Any>(
        private val context: android.content.Context,
        private val layout: Int,
        private val idOf: (T) -> Long,
        private val bind: (View, T) -> Unit
    ) : BaseAdapter() {
        private val items = mutableListOf<T>()
        override fun hasStableIds(): Boolean = true
        override fun getCount(): Int = items.size
        override fun getItem(position: Int): Any = items[position]
        override fun getItemId(position: Int): Long = idOf(items[position])
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val v = convertView ?: LayoutInflater.from(context).inflate(layout, parent, false)
            bind(v, items[position])
            return v
        }
        fun update(newItems: List<T>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }
    }

    private val tracks = mutableListOf<Track>()
    private val albums = mutableListOf<AlbumCard>()
    private val artists = mutableListOf<ArtistCard>()
    private val genres = mutableListOf<GenreCard>()
    private val years = mutableListOf<YearCard>()
    private val languages = mutableListOf<LanguageCard>()
    private val folders = mutableListOf<FolderCard>()
    private val shown = mutableListOf<Row>()
    private val covers = AlbumThumbnails()
    private var pendingPlaylistCoverName: String? = null
    private var query = ""
    private var sortMode = 0
    private var sortReverse = false
    private var cardSort = 0
    private var cardSortReverse = false
    private var addToPlaylist: String? = null
    private enum class Page(val navId: Int, val title: String) {
        HOME(R.id.navHome, "MusMusik"),
        LIBRARY(R.id.navLibrary, "Медиатека"),
        SEARCH(R.id.navSearch, "Поиск"),
        FAVORITES(R.id.navFav, "Избранное")
    }

    private var page = Page.HOME
    private var libraryTab = 0

    private val pageBack = object : androidx.activity.OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            when {
                selectionMode -> exitSelection()
                page == Page.SEARCH && query.isNotEmpty() -> searchField.text.clear()
                else -> navigate(Page.HOME)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("page", page.name)
        outState.putInt("tab", libraryTab)
        super.onSaveInstanceState(outState)
    }

    private fun setupNavigation(state: Bundle?) {
        val start = if (addToPlaylist == null && ThemeManager.library(this).isStandard) Page.HOME else Page.LIBRARY
        page = Page.values().firstOrNull { it.name == state?.getString("page") } ?: start
        libraryTab = (state?.getInt("tab") ?: 0).coerceIn(tabIds.indices)
        currentTab = if (page == Page.LIBRARY) libraryTab else 0
        onBackPressedDispatcher.addCallback(this, pageBack)
        Page.values().forEach { destination ->
            findViewById<View>(destination.navId).setOnClickListener { navigate(destination) }
        }
        findViewById<View>(R.id.clearSearch).setOnClickListener { searchField.text.clear() }
        searchField.setOnEditorActionListener { _, action, _ ->
            if (action == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) {
                closeKeyboard()
                true
            } else false
        }
    }

    private fun closeKeyboard() {
        searchField.clearFocus()
        getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            ?.hideSoftInputFromWindow(searchField.windowToken, 0)
    }

    private fun navigate(destination: Page, tab: Int = libraryTab) {
        if (selectionMode) exitSelection()
        if (page == Page.SEARCH && destination != page) closeKeyboard()
        page = destination
        selectTab(if (page == Page.LIBRARY) tab else 0)
        if (page == Page.SEARCH) {
            searchField.requestFocus()
            searchField.post {
                if (searchField.isShown && searchField.hasFocus()) {
                    getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                        ?.showSoftInput(searchField, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
                }
            }
        }
    }

    private fun updateNavigation() {
        val theme = libraryTheme
        val browsing = addToPlaylist == null && !selectionMode
        val searching = page == Page.SEARCH || addToPlaylist != null
        val controls = (audioPermissionGranted || currentTab == 6) && !selectionMode && page != Page.HOME
        fun show(id: Int, visible: Boolean) {
            findViewById<View>(id).visibility = if (visible) View.VISIBLE else View.GONE
        }
        show(R.id.bottomNav, browsing && audioPermissionGranted)
        show(R.id.tabScroll, browsing && page == Page.LIBRARY && audioPermissionGranted)
        show(R.id.searchField, controls && searching)
        show(R.id.clearSearch, controls && searching && query.isNotEmpty())
        show(R.id.btnSort, controls)
        btnSort.layoutParams = (btnSort.layoutParams as android.widget.LinearLayout.LayoutParams).apply {
            weight = if (searching) 0f else 1f
            width = if (searching) dp(48) else 0
        }
        updateSortButton(sortCount)
        findViewById<View>(R.id.sortRow).background = null
        show(R.id.librarySubtitle, addToPlaylist != null)
        pageBack.isEnabled = selectionMode || (audioPermissionGranted && browsing && page != Page.HOME)
        findViewById<TextView>(R.id.libraryTitle).apply {
            text = when {
                !audioPermissionGranted -> "MusMusik"
                addToPlaylist != null -> "Добавить треки"
                else -> page.title
            }
            textSize = if (resources.configuration.screenWidthDp < 360) 22f else 26f
        }
        findViewById<TextView>(R.id.librarySubtitle).text = addToPlaylist
        findViewById<View>(R.id.bottomNav).background = ThemeUi.rounded(theme.background, 0f)
        Page.values().forEach { item ->
            findViewById<TextView>(item.navId).apply {
                isSelected = page == item
                val color = if (isSelected) theme.accent else theme.textSecondary
                setTextColor(ThemeUi.readable(color, theme.background))
                compoundDrawableTintList = ColorStateList.valueOf(currentTextColor)
                typeface = ThemeUi.typeface(theme, isSelected, this@LibraryActivity)
                if (item == Page.FAVORITES) {
                    setCompoundDrawablesWithIntrinsicBounds(0,
                        if (isSelected) R.drawable.heart_filled else R.drawable.heart_empty, 0, 0)
                }
            }
        }
    }

    private fun renderHome() {
        val rows = findViewById<android.widget.LinearLayout>(R.id.homeRows)
        val offsets = (0 until rows.childCount).map { rows.getChildAt(it).scrollX }
        rows.removeAllViews()
        trackList.visibility = View.GONE
        emptyText.visibility = if (tracks.isEmpty()) View.VISIBLE else View.GONE
        emptyText.text = "На устройстве пока нет музыки"
        findViewById<View>(R.id.homePage).visibility = if (tracks.isEmpty()) View.GONE else View.VISIBLE
        if (tracks.isEmpty()) return
        val home = LibraryHome(rows, libraryTheme, covers)
        fun entries(items: List<Track>) = items.mapIndexed { index, track ->
            LibraryHome.Entry(track.title, track.artist, track.title, track.albumId, track.uri, {
                markPlayed(track.uri)
                PlayerEngine.setQueue(items.map { it.uri }, items.map { it.title }, index)
                PlayerEngine.playAt(PlayerEngine.queuePos)
                updateNowPlayingBar()
            }, { showTrackMenu(track) })
        }
        val recent = tracks.map { it to lastPlay(it.uri) }.filter { it.second > 0 }
            .sortedByDescending { it.second }.take(8).map { it.first }
        val added = tracks.sortedByDescending { it.dateAdded }
        if (recent.isNotEmpty()) {
            home.shelf("Недавно слушали", entries(recent), true)
        } else {
            home.shelf("Новые треки", entries(added.take(8)), true) { navigate(Page.LIBRARY, 0) }
        }
        // Reserve the first shelf for listening. Favourites can be reached directly
        // without repeating any of the eight sleeves above or the rows below.
        val seen = (if (recent.isEmpty()) added.take(8) else recent).mapTo(hashSetOf()) { it.uri }
        val picks = added.asSequence().filter { it.uri !in seen && isFav(it.uri) }.take(6).toList()
        if (picks.isNotEmpty()) {
            home.shelf("Избранное", entries(picks), false) { navigate(Page.FAVORITES) }
            seen.addAll(picks.map { it.uri })
        }
        if (albums.isNotEmpty()) {
            val cards = albums.sortedByDescending { it.uris.size }.take(8).map { a ->
                LibraryHome.Entry(a.name, trackCount(a.uris.size), a.name, a.coverAlbumId, a.uris.firstOrNull(), {
                    openSection("album", a.name, trackCount(a.uris.size), formatTotal(a.durations.sum()), a.uris)
                })
            }
            home.shelf("Альбомы", cards, false) { navigate(Page.LIBRARY, 1) }
        }
        val rest = added.filterNot { it.uri in seen }
        home.list(if (recent.isEmpty()) "Ещё в медиатеке" else "Недавно добавлены",
            entries(rest.take(6))) { navigate(Page.LIBRARY, 0) }
        offsets.forEachIndexed { index, x ->
            if (x != 0) rows.getChildAt(index)?.let { view -> view.post { view.scrollTo(x, 0) } }
        }
    }

    private var currentTab = 0

    private var selectionMode = false
    private val selectedUris = HashSet<String>()

    private val sortNames = arrayOf(
        "Название", "Исполнитель", "Альбом", "Год", "Размер",
        "Длительность", "Дата добавления", "Дата изменения", "Прослушивания"
    )

    private val cardSortNames = arrayOf("По алфавиту", "По числу треков")

    private val tabIds = intArrayOf(
        R.id.tabTracks, R.id.tabAlbums, R.id.tabArtists, R.id.tabGenres,
        R.id.tabYears, R.id.tabLanguages, R.id.tabPlaylists, R.id.tabFolders
    )
    private val tabNames = arrayOf(
        "ТРЕКИ", "АЛЬБОМЫ", "ИСПОЛНИТЕЛИ", "ЖАНРЫ", "ГОДА", "ЯЗЫКИ", "ПЛЕЙЛИСТЫ", "ПАПКИ"
    )

    private lateinit var trackList: GridView
    private var libraryTheme = defaultTheme()
    private var gridMode = false
    private lateinit var albumGrid: GridView
    private lateinit var artistGrid: GridView
    private lateinit var playlistList: ListView
    private lateinit var folderList: ListView
    private lateinit var emptyText: TextView
    private lateinit var searchField: EditText
    private lateinit var btnSort: Button
    private var sortCount = 0
    private lateinit var selBar: View
    private lateinit var selCount: TextView
    private lateinit var nowPlayingBar: MiniPlayerBar
    private lateinit var nowPlayingText: TextView
    private lateinit var nowPlayingCover: ImageView
    private lateinit var barPlay: ImageButton
    private lateinit var metadataProgress: TextView
    private lateinit var prefs: SharedPreferences

    private val refreshHandler = Handler(Looper.getMainLooper())
    private var refreshScheduled = false
    private var wasScanRunning = false
    private var pendingRefresh = false
    private var trackScrollState = AbsListView.OnScrollListener.SCROLL_STATE_IDLE
    private var gridScrollState = AbsListView.OnScrollListener.SCROLL_STATE_IDLE
    private var trackAdapter: BaseAdapter? = null
    private var albumAdapter: SimpleCardAdapter<AlbumCard>? = null
    private var genreAdapter: SimpleCardAdapter<GenreCard>? = null
    private var yearAdapter: SimpleCardAdapter<YearCard>? = null
    private var languageAdapter: SimpleCardAdapter<LanguageCard>? = null
    private var artistAdapter: SimpleCardAdapter<ArtistCard>? = null
    private var activeEditor: MetadataEditor? = null
    private var audioPermissionGranted = false
    private var seenMetadataRevision = -1L

    private val pickCover = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri -> activeEditor?.onImagePicked(uri) }

    private val pickPlaylistCover = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        val name = pendingPlaylistCoverName
        pendingPlaylistCoverName = null
        if (uri != null && !name.isNullOrBlank()) savePlaylistCoverFromGallery(name, uri)
    }

    private val engineListener: () -> Unit = {
        runOnUiThread {
            updateNowPlayingBar()
            trackList.invalidateViews()
        }
    }

    private val metadataListener: (MetadataScanner.Progress) -> Unit = { p ->
        runOnUiThread { onMetadataProgress(p) }
    }

    private val musicAccess: String
        get() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
            else Manifest.permission.READ_EXTERNAL_STORAGE

    private fun hasMusicAccess() =
        ContextCompat.checkSelfPermission(this, musicAccess) == PackageManager.PERMISSION_GRANTED

    private val requestAudio = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        prefs.edit().putBoolean("asked_library_access", true).apply()
        if (granted) enableLibrary() else selectTab(currentTab)
    }

    private val deleteLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            exitSelection()
            loadTracks()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_library)

        try {
            PlayerEngine.init(this)
        } catch (error: Throwable) {
            android.util.Log.e("LibraryActivity", "PlayerEngine initialization failed", error)
        }
        seenMetadataRevision = MetadataStore.revision

        prefs = getSharedPreferences("musmusik", MODE_PRIVATE)
        sortMode = prefs.getInt("sort_mode", 0).coerceIn(0, sortNames.size - 1)
        sortReverse = prefs.getBoolean("sort_reverse", false)
        cardSort = prefs.getInt("cards_sort", 0).coerceIn(0, cardSortNames.size - 1)
        cardSortReverse = prefs.getBoolean("cards_reverse", false)
        addToPlaylist = intent.getStringExtra("add_to_playlist")
        showCrashReportIfExists()

        trackList = findViewById(R.id.trackList)
        albumGrid = findViewById(R.id.albumGrid)
        artistGrid = findViewById(R.id.artistGrid)
        playlistList = findViewById(R.id.playlistList)
        folderList = findViewById(R.id.folderList)
        emptyText = findViewById(R.id.emptyText)
        searchField = findViewById(R.id.searchField)
        btnSort = findViewById(R.id.btnSort)
        selBar = findViewById(R.id.selBar)
        selCount = findViewById(R.id.selCount)
        nowPlayingBar = findViewById(R.id.nowPlayingBar)
        nowPlayingText = findViewById(R.id.nowPlayingText)
        nowPlayingCover = findViewById(R.id.nowPlayingCover)
        barPlay = findViewById(R.id.barPlay)
        metadataProgress = findViewById(R.id.metadataProgress)
        trackList.setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(view: AbsListView?, scrollState: Int) {
                trackScrollState = scrollState
                if (scrollState == AbsListView.OnScrollListener.SCROLL_STATE_IDLE && pendingRefresh) {
                    pendingRefresh = false
                    refreshLibraryFromStore()
                }
            }
            override fun onScroll(view: AbsListView?, firstVisibleItem: Int,
                                  visibleItemCount: Int, totalItemCount: Int) {}
        })
        val gridScroll = object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(view: AbsListView?, scrollState: Int) {
                gridScrollState = scrollState
                if (scrollState == AbsListView.OnScrollListener.SCROLL_STATE_IDLE && pendingRefresh) {
                    pendingRefresh = false
                    refreshLibraryFromStore()
                }
            }
            override fun onScroll(view: AbsListView?, firstVisibleItem: Int,
                                  visibleItemCount: Int, totalItemCount: Int) {}
        }
        albumGrid.setOnScrollListener(gridScroll)
        artistGrid.setOnScrollListener(gridScroll)
        findViewById<View>(R.id.btnSettings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        if (addToPlaylist != null) {
            findViewById<View>(R.id.tabScroll).visibility = View.GONE
        }

        playlistList.addHeaderView(
            layoutInflater.inflate(R.layout.playlist_header, playlistList, false),
            null, false
        )

        for (i in tabIds.indices) {
            findViewById<TextView>(tabIds[i]).setOnClickListener { selectTab(i) }
        }

        setupNavigation(savedInstanceState)
        btnSort.setOnClickListener { onSortClick() }

        searchField.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString() ?: ""
                if (page == Page.SEARCH || addToPlaylist != null) {
                    updateNavigation()
                    rebuildList()
                }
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
                markPlayed(track.uri)
                PlayerEngine.setQueue(uris, shown.filterIsInstance<Row.TrackRow>().map { it.track.title }, index)
                PlayerEngine.playAt(PlayerEngine.queuePos)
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
            when (currentTab) {
                1 -> {
                    val list = sortedAlbums()
                    val a = list.getOrNull(position) ?: return@setOnItemClickListener
                    openSection("album", a.name, trackCount(a.uris.size),
                        formatTotal(a.durations.sum()), a.uris)
                }
                3 -> {
                    val list = sortedGenres()
                    val g = list.getOrNull(position) ?: return@setOnItemClickListener
                    openSection("genre", g.name, trackCount(g.uris.size),
                        formatTotal(g.durations.sum()), g.uris)
                }
                4 -> {
                    val list = sortedYears()
                    val y = list.getOrNull(position) ?: return@setOnItemClickListener
                    val title = if (y.year > 0) y.year.toString() else "Год неизвестен"
                    openSection("year", title, trackCount(y.uris.size),
                        formatTotal(y.durations.sum()), y.uris)
                }
                5 -> {
                    val list = sortedLanguages()
                    val l = list.getOrNull(position) ?: return@setOnItemClickListener
                    openSection("language", l.name, trackCount(l.uris.size),
                        formatTotal(l.durations.sum()), l.uris)
                }
            }
        }

        artistGrid.setOnItemClickListener { _, _, position, _ ->
            val list = sortedArtists()
            val c = list.getOrNull(position) ?: return@setOnItemClickListener
            openSection("artist", c.name,
                albumCount(c.albums.size) + " • " + trackCount(c.uris.size),
                formatTotal(c.durations.sum()), c.uris)
        }

        playlistList.setOnItemClickListener { _, _, position, _ ->
            val pos = position - playlistList.headerViewsCount
            if (pos < 0) return@setOnItemClickListener
            if (pos == 0) {
                askName("Название плейлиста", "") { name ->
                    PlaylistStore.create(this, name)
                    refreshPlaylists()
                }
            } else {
                val name = sortedPlaylists().getOrNull(pos - 1) ?: return@setOnItemClickListener
                openPlaylist(name)
            }
        }

        playlistList.setOnItemLongClickListener { _, _, position, _ ->
            val pos = position - playlistList.headerViewsCount
            if (pos <= 0) return@setOnItemLongClickListener false
            val name = sortedPlaylists().getOrNull(pos - 1) ?: return@setOnItemLongClickListener false
            showPlaylistVisualDialog(name)
            true
        }

        folderList.setOnItemClickListener { _, _, position, _ ->
            val f = sortedFolders().getOrNull(position) ?: return@setOnItemClickListener
            openSection("folder", f.name, trackCount(f.uris.size), f.path, f.uris)
        }

        findViewById<Button>(R.id.btnSelClose).setOnClickListener { exitSelection() }
        findViewById<Button>(R.id.btnSelAll).setOnClickListener {
            for (r in shown) {
                if (r is Row.TrackRow) selectedUris.add(r.track.uri)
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
            loadTracks()
        }
        findViewById<Button>(R.id.btnSelDel).setOnClickListener {
            if (selectedUris.isEmpty()) return@setOnClickListener
            confirmDelete(selectedUris.toList())
        }

        findViewById<ImageButton>(R.id.barPrev).setOnClickListener {
            TouchFeedback.trigger(it, libraryTheme)
            PlayerEngine.playPrev()
            updateNowPlayingBar()
        }
        barPlay.setOnClickListener {
            TouchFeedback.trigger(it, libraryTheme, true)
            if (PlayerEngine.isPrepared) {
                if (PlayerEngine.isPlaying()) PlayerEngine.pause() else PlayerEngine.resume()
            }
        }
        findViewById<ImageButton>(R.id.barNext).setOnClickListener {
            TouchFeedback.trigger(it, libraryTheme)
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

        applyTheme()
        selectTab(currentTab)
        findViewById<Button>(R.id.grantMusicAccess).setOnClickListener {
            if (hasMusicAccess()) enableLibrary()
            else if (needsSettings()) {
                startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", packageName, null)))
            } else requestAudio.launch(musicAccess)
        }
        if (hasMusicAccess()) enableLibrary()
        else if (!prefs.getBoolean("asked_library_access", false) && savedInstanceState == null) {
            requestAudio.launch(musicAccess)
        }
    }

    override fun onResume() {
        super.onResume()
        PlayerEngine.addListener(engineListener)
        MetadataScanner.addListener(metadataListener)
        if (!audioPermissionGranted && hasMusicAccess()) enableLibrary()
        if (audioPermissionGranted && !hasMusicAccess()) {
            audioPermissionGranted = false
            selectTab(currentTab)
        }
        applyTheme()
        updateNowPlayingBar()
        trackList.invalidateViews()
        if (audioPermissionGranted && MetadataStore.revision != seenMetadataRevision) {
            refreshLibraryFromStore()
        }
        if (currentTab == 6) refreshPlaylists()
        if (page == Page.FAVORITES || (page == Page.HOME && homeNeedsRefresh)) rebuildList(true)
        homeNeedsRefresh = false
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
                            refreshLibraryFromStore(force = true)
                        }
                    }
                }.start()
            }
        }
    }

    private fun applyTheme() {
        val theme = ThemeManager.library(this)
        libraryTheme = theme
        ThemeUi.applyWindow(this, theme)
        val bg = findViewById<BackgroundView>(R.id.libraryBackground)
        if (bg != null) {
            bg.setTheme(theme)
            bg.setAnimateAllowed(false)
            bg.setPlaying(PlayerEngine.isPlaying())
        }
        val artHeader = theme.backgroundStyle.startsWith("scene_") || theme.imageUri.isNotEmpty()
        val headerAlpha = when (theme.controlFinish) {
            "swiss","letterpress","bauhaus" -> 208
            "sakura" -> 158
            "wood","leaf" -> 74
            "sandstone","bubble" -> 114
            "lamplight" -> 56
            "petals","seafoam" -> 128
            "deco" -> 164
            "impasto","lead","marble","wash","glaze" -> 168
            "noir","starlight","satellite","cashmere","sign","horizon" -> 154
            "pigment","toffee","sumi","cement" -> 192
            "filigree","bakelite","patina","leather","album" -> 136
            else -> 90
        }
        val panelAlpha = when (theme.controlFinish) {
            "swiss","letterpress" -> 235
            "bauhaus" -> 244
            "sakura","pebble" -> 231
            "wood" -> 185
            "leaf" -> 205
            "bubble" -> 207
            "sandstone" -> 192
            "lamplight" -> 193
            "seafoam" -> 201
            "petals" -> 208
            "washi","velvet","malachite" -> 218
            "deco" -> 247
            "ivory" -> 253
            "wash","marble","sumi","album","glaze","toffee","cashmere" -> 232
            "starlight","plasma","frost","noir","pearl","uv","amber","horizon" -> 201
            "cad","fiber","mercury","glitch","cement","pixel","bakelite","obsidian" -> 241
            else -> if (artHeader) 226 else 165
        }
        val sheet = ThemeUi.withAlpha(theme.background, panelAlpha)
        findViewById<View>(R.id.libraryRoot).background = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(ThemeUi.withAlpha(theme.background, headerAlpha), sheet, sheet)
        ).apply {
            if (android.os.Build.VERSION.SDK_INT >= 29) setColors(
                intArrayOf(ThemeUi.withAlpha(theme.background, headerAlpha), sheet, ThemeUi.withAlpha(theme.backgroundEnd, 235)),
                floatArrayOf(0f, .22f, 1f)
            )
        }
        applyDynamicBackground(theme)
        findViewById<PlayerButton>(R.id.brandBadge).apply {
            ThemeUi.styleIconButton(this,theme,false)
            isSoundEffectsEnabled = false
            setOnClickListener {
                TouchFeedback.trigger(it,theme)
                startActivity(Intent(this@LibraryActivity, ThemeSettingsActivity::class.java))
            }
        }
        findViewById<TextView>(R.id.libraryTitle)?.let {
            it.setTextColor(theme.textPrimary)
            it.typeface = ThemeUi.typeface(theme, true, this@LibraryActivity)
        }
        findViewById<TextView>(R.id.librarySubtitle)?.let {
            it.text = theme.name
            it.maxLines = 1
            it.ellipsize = android.text.TextUtils.TruncateAt.END
            it.setTextColor(theme.textSecondary)
            it.typeface = ThemeUi.typeface(theme, false, this@LibraryActivity)
        }
        if (::searchField.isInitialized) {
            ThemeUi.styleInput(searchField, theme)
            searchField.setTextColor(theme.textPrimary)
            searchField.setHintTextColor(theme.textSecondary)
            searchField.setPadding(dp(14), 0, dp(14), 0)
            searchField.gravity = android.view.Gravity.CENTER_VERTICAL
            try {
                searchField.setCompoundDrawableTintList(ColorStateList.valueOf(theme.textSecondary))
            } catch (_: Exception) {
            }
        }
        findViewById<ArtworkView>(R.id.accessRecord).apply {
            setTheme(theme)
            setForcedStyle(null)
            setCover(null, "MusMusik")
            setAnimateAllowed(false)
        }
        findViewById<TextView>(R.id.accessTitle).apply {
            setTextColor(theme.textPrimary)
            typeface = ThemeUi.typeface(theme, true, this@LibraryActivity)
        }
        findViewById<TextView>(R.id.accessDetail).setTextColor(theme.textSecondary)
        ThemeUi.styleTextButton(findViewById<Button>(R.id.grantMusicAccess), theme, true)
        if (::emptyText.isInitialized) emptyText.setTextColor(theme.textSecondary)
        if (::metadataProgress.isInitialized) metadataProgress.setTextColor(theme.playing)
        btnSort.compoundDrawableTintList = ColorStateList.valueOf(ThemeUi.readable(theme.textPrimary, theme.surface, 3.0))
        ThemeUi.styleIconButton(findViewById(R.id.clearSearch), theme)
        findViewById<ImageButton>(R.id.btnSettings)?.let {
            ThemeUi.styleIconButton(it, theme, false)
        }
        if (::selBar.isInitialized) {
            ThemeUi.styleCard(selBar, theme, 20f, strong = true, elevated = false)
            selCount.setTextColor(theme.playing)
        }
        val smallButtons = listOf(
            R.id.btnSelClose, R.id.btnSelAll, R.id.btnSelFav, R.id.btnSelPl,
            R.id.btnSelHide, R.id.btnSelDel
        )
        for (id in smallButtons) {
            findViewById<Button>(id)?.let { ThemeUi.styleTextButton(it, theme, false) }
        }
        if (::nowPlayingBar.isInitialized) {
            ThemeUi.styleMini(nowPlayingBar, nowPlayingCover, nowPlayingText, theme)
            nowPlayingText.setTextColor(ThemeUi.readable(theme.textPrimary, theme.surface))
            nowPlayingBar.style(theme)
        }
        if (::barPlay.isInitialized) {
            Transport.apply(barPlay, theme, true)
            findViewById<ImageButton>(R.id.barPrev)?.let { ThemeUi.styleIconButton(it, theme, false) }
            findViewById<ImageButton>(R.id.barNext)?.let { ThemeUi.styleIconButton(it, theme, false) }
            ThemeUi.applyCoverShape(nowPlayingCover, theme, 12f)
        }
        if (::trackList.isInitialized) {
            val wantGrid = theme.libraryLayout == AppTheme.LIB_GRID || theme.libraryLayout == AppTheme.LIB_GALLERY
            val changeMode = wantGrid != gridMode
            gridMode = wantGrid
            // Reserve a 48dp overflow target alongside at least 84sp of caption.
            val width = resources.configuration.screenWidthDp
            val minimum = 48 + (84 * resources.configuration.fontScale).toInt()
            val fit = ((width - 20 + 8) / (minimum + 8)).coerceAtLeast(1)
            val limit = when {
                !gridMode -> 1
                theme.libraryLayout == AppTheme.LIB_GALLERY -> 4
                width >= 510 -> 3
                else -> 2
            }
            trackList.numColumns = minOf(fit, limit)
            trackList.horizontalSpacing = if (gridMode) dp(8) else 0
            trackList.verticalSpacing = if (gridMode) dp(10) else 0
            trackList.selector = android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)
            if (changeMode) {
                // A sectioned list and an album grid have different row indices and recycling pools.
                // Discard the pending GridView layout before reusing the adapter with new columns.
                val first = trackList.firstVisiblePosition.coerceAtLeast(0)
                val anchor = shown.asSequence().drop(first).filterIsInstance<Row.TrackRow>().firstOrNull()?.track?.uri
                trackList.adapter = trackAdapter
                rebuildList(false)
                if (first > 0 && anchor != null) {
                    val target = shown.indexOfFirst { it is Row.TrackRow && it.track.uri == anchor }
                    if (target >= 0) trackList.setSelection(target)
                }
            }
            val hPad = when (theme.libraryLayout) {
                AppTheme.LIB_COMPACT -> 8
                AppTheme.LIB_CARDS, AppTheme.LIB_GRID -> 10
                AppTheme.LIB_MINIMAL -> 14
                else -> 12
            }
            // Keep the native fast-scroll thumb outside the 48dp overflow menu.
            trackList.scrollBarStyle = View.SCROLLBARS_OUTSIDE_OVERLAY
            trackList.setPaddingRelative(dp(hPad), dp(4), dp(hPad + 12), dp(10))
            trackList.invalidateViews()
        }
        if (::albumGrid.isInitialized) {
            albumGrid.selector = android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)
            albumGrid.invalidateViews()
        }
        if (::artistGrid.isInitialized) {
            artistGrid.selector = android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)
            artistGrid.invalidateViews()
        }
        if (::playlistList.isInitialized) {
            playlistList.selector = android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)
            playlistList.setPadding(dp(14), dp(2), dp(14), dp(10))
            playlistList.clipToPadding = false
            playlistList.invalidateViews()
        }
        if (::folderList.isInitialized) {
            folderList.selector = android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)
            folderList.setPadding(dp(14), dp(2), dp(14), dp(10))
            folderList.clipToPadding = false
            folderList.invalidateViews()
        }
        styleTabs(theme)
        updateSortButton()
        updateNavigation()
    }

    private fun applyDynamicBackground(theme: AppTheme) {
        val bg = findViewById<BackgroundView>(R.id.libraryBackground) ?: return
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

    private fun styleTabs(theme: AppTheme) {
        findViewById<android.widget.HorizontalScrollView>(R.id.tabScroll).apply {
            isHorizontalFadingEdgeEnabled = true
            setFadingEdgeLength(dp(18))
        }
        for (i in tabIds.indices) {
            val tv = findViewById<TextView>(tabIds[i]) ?: continue
            ThemeUi.styleTab(tv, theme, i == currentTab)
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

    private var homeNeedsRefresh = false

    override fun onPause() {
        homeNeedsRefresh = true
        super.onPause()
        updateMiniSpectrum(false)
        findViewById<BackgroundView>(R.id.libraryBackground)?.setPlaying(false)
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

    private fun onMetadataProgress(p: MetadataScanner.Progress) {
        if (p.running && p.total > 0) {
            metadataProgress.visibility = View.VISIBLE
            val current = if (p.current.isNotBlank()) " • ${p.current}" else ""
            metadataProgress.text = "Распознано ${p.done} из ${p.total} треков…$current"
        } else {
            metadataProgress.visibility = View.GONE
        }
        val hasResult = p.done > 0 || wasScanRunning
        wasScanRunning = p.running
        if (hasResult) scheduleLibraryRefresh()
    }

    private fun scheduleLibraryRefresh() {
        if (refreshScheduled) return
        refreshScheduled = true
        refreshHandler.postDelayed({
            refreshScheduled = false
            refreshLibraryFromStore()
        }, 1200)
    }

    private fun isUserScrolling(): Boolean =
        trackScrollState != AbsListView.OnScrollListener.SCROLL_STATE_IDLE ||
            gridScrollState != AbsListView.OnScrollListener.SCROLL_STATE_IDLE

    private fun currentGrid(): AbsListView? = when (currentTab) {
        1, 3, 4, 5 -> albumGrid
        2 -> artistGrid
        else -> null
    }

    private fun refreshLibraryFromStore(force: Boolean = false) {
        if (isFinishing || isDestroyed || !audioPermissionGranted) return
        if (!force && isUserScrolling()) {
            pendingRefresh = true
            return
        }
        pendingRefresh = false
        if (currentTab == 0) {
            loadTracks(preservePosition = true)
        } else {
            val grid = currentGrid()
            val first = grid?.firstVisiblePosition ?: 0
            val top = grid?.getChildAt(0)?.top ?: 0
            loadTracks()
            applyCardSort()
            if (grid != null && grid.count > 0) grid.setSelectionFromTop(first.coerceIn(0, grid.count - 1), top)
        }
        seenMetadataRevision = MetadataStore.revision
        PlayerEngine.onMetadataUpdated(PlayerEngine.currentUri() ?: "")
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
            .showThemed(ThemeManager.library(this@LibraryActivity))
    }

    private fun markPlayed(uri: String) {
        prefs.edit().putLong("lastplay_$uri", System.currentTimeMillis()).apply()
    }

    private fun lastPlay(uri: String): Long = prefs.getLong("lastplay_$uri", 0)

    private fun isHidden(uri: String): Boolean = prefs.getBoolean("hidden_$uri", false)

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
                android.util.Log.w("LibraryActivity", "Failed to delete media item", e)
            }
        }
        if (ok > 0) {
            Toast.makeText(this, "Удалено: $ok", Toast.LENGTH_SHORT).show()
            exitSelection()
            loadTracks()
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
        loadTracks()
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

    private fun openPlaylist(name: String) {
        val uris = PlaylistStore.tracks(this, name)
        val i = Intent(this, SectionActivity::class.java)
        i.putExtra("type", "playlist")
        i.putExtra("playlist_name", name)
        i.putExtra("title", name)
        i.putExtra("sub1", trackCount(uris.size))
        i.putExtra("sub2", "")
        i.putStringArrayListExtra("uris", ArrayList(uris))
        startActivity(i)
    }

    private fun updateSortButton(count: Int = tracks.size) {
        val label = if (currentTab == 0) sortNames[sortMode] else cardSortNames[cardSort]
        val desc = if (currentTab == 0) sortReverse else (cardSort == 1) != cardSortReverse
        val summary = label + if (desc) " ↓" else " ↑"
        sortCount = count
        btnSort.apply {
            val labelWithCount = if (currentTab == 0) trackCount(count) + "  ·  " + summary else summary
            text = if (page == Page.SEARCH || addToPlaylist != null) "" else labelWithCount
            contentDescription = "Сортировка, $labelWithCount"
            setPadding(dp(12), 0, dp(12), 0)
            val surface = ThemeUi.blend(libraryTheme.surface, libraryTheme.accent, .06f)
            backgroundTintList = null
            background = ScreenChrome.touch(surface, libraryTheme, 12f, true)
            setTextColor(ThemeUi.readable(libraryTheme.textPrimary, surface, 5.0))
            compoundDrawableTintList = ColorStateList.valueOf(ThemeUi.readable(libraryTheme.textPrimary, surface, 3.0))
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        }
    }

    private fun onSortClick() {
        if (currentTab == 0) {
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
                    updateSortButton()
                    rebuildList()
                }
                .showThemed(ThemeManager.library(this@LibraryActivity))
        } else {
            AlertDialog.Builder(this)
                .setTitle("Сортировка")
                .setItems(cardSortNames) { _, which ->
                    if (which == cardSort) {
                        cardSortReverse = !cardSortReverse
                    } else {
                        cardSort = which
                        cardSortReverse = false
                    }
                    prefs.edit().putInt("cards_sort", cardSort)
                        .putBoolean("cards_reverse", cardSortReverse).apply()
                    updateSortButton()
                    applyCardSort()
                }
                .showThemed(ThemeManager.library(this@LibraryActivity))
        }
    }

    private fun applyCardSort() {
        when (currentTab) {
            1 -> showAlbums()
            2 -> showArtists()
            3 -> showGenres()
            4 -> showYears()
            5 -> showLanguages()
            6 -> refreshPlaylists()
            7 -> refreshFolders()
        }
    }

    private fun sortedLanguages(): List<LanguageCard> {
        val base = languages.sortedBy { it.name.lowercase() }
        return if (cardSort == 1) {
            val s = base.sortedByDescending { it.uris.size }
            if (cardSortReverse) s.reversed() else s
        } else {
            if (cardSortReverse) base.reversed() else base
        }
    }

    private fun sortedAlbums(): List<AlbumCard> {
        val base = albums.sortedBy { it.name.lowercase() }
        return if (cardSort == 1) {
            val s = base.sortedByDescending { it.uris.size }
            if (cardSortReverse) s.reversed() else s
        } else {
            if (cardSortReverse) base.reversed() else base
        }
    }

    private fun sortedGenres(): List<GenreCard> {
        val base = genres.sortedBy { it.name.lowercase() }
        return if (cardSort == 1) {
            val s = base.sortedByDescending { it.uris.size }
            if (cardSortReverse) s.reversed() else s
        } else {
            if (cardSortReverse) base.reversed() else base
        }
    }

    private fun sortedYears(): List<YearCard> {
        val known = years.filter { it.year > 0 }
        val unknown = years.filter { it.year <= 0 }
        val sortedKnown = if (cardSort == 1) {
            val s = known.sortedByDescending { it.uris.size }
            if (cardSortReverse) s.reversed() else s
        } else {
            val s = known.sortedByDescending { it.year }
            if (cardSortReverse) s.reversed() else s
        }
        return sortedKnown + unknown
    }

    private fun sortedArtists(): List<ArtistCard> {
        val base = artists.sortedBy { it.name.lowercase() }
        return if (cardSort == 1) {
            val s = base.sortedByDescending { it.uris.size }
            if (cardSortReverse) s.reversed() else s
        } else {
            if (cardSortReverse) base.reversed() else base
        }
    }

    private fun sortedPlaylists(): List<String> {
        val base = PlaylistStore.names(this).sortedBy { it.lowercase() }
        return if (cardSort == 1) {
            val s = base.sortedByDescending { PlaylistStore.count(this, it) }
            if (cardSortReverse) s.reversed() else s
        } else {
            if (cardSortReverse) base.reversed() else base
        }
    }

    private fun sortedFolders(): List<FolderCard> {
        val base = folders.sortedBy { it.name.lowercase() }
        return if (cardSort == 1) {
            val s = base.sortedByDescending { it.uris.size }
            if (cardSortReverse) s.reversed() else s
        } else {
            if (cardSortReverse) base.reversed() else base
        }
    }

    private fun selectTab(index: Int) {
        currentTab = index
        if (page == Page.LIBRARY) libraryTab = index
        findViewById<View>(R.id.homePage).visibility = View.GONE
        val theme = libraryTheme
        styleTabs(theme)

        trackList.visibility = View.GONE
        albumGrid.visibility = View.GONE
        artistGrid.visibility = View.GONE
        playlistList.visibility = View.GONE
        folderList.visibility = View.GONE
        emptyText.visibility = View.GONE
        val needsPermission = !audioPermissionGranted && index != 6
        findViewById<View>(R.id.libraryAccess).visibility = if (needsPermission) View.VISIBLE else View.GONE
        findViewById<Button>(R.id.grantMusicAccess).text =
            if (needsPermission && needsSettings()) "Открыть настройки" else "Разрешить доступ"

        if (index != 0 && selectionMode) exitSelection()
        updateSortButton()
        updateNavigation()
        if (needsPermission) return
        if (page == Page.LIBRARY && addToPlaylist == null) {
            val scroll = findViewById<android.widget.HorizontalScrollView>(R.id.tabScroll)
            val tab = findViewById<TextView>(tabIds[index])
            scroll.post {
                val x = tab.left + (tab.width - scroll.width) / 2 + scroll.paddingLeft
                scroll.scrollTo(x.coerceAtLeast(0), 0)
            }
        }

        when (index) {
            0 -> { trackList.visibility = View.VISIBLE; rebuildList() }
            1 -> { albumGrid.visibility = View.VISIBLE; showAlbums() }
            2 -> { artistGrid.visibility = View.VISIBLE; showArtists() }
            3 -> { albumGrid.visibility = View.VISIBLE; showGenres() }
            4 -> { albumGrid.visibility = View.VISIBLE; showYears() }
            5 -> { albumGrid.visibility = View.VISIBLE; showLanguages() }
            6 -> { playlistList.visibility = View.VISIBLE; refreshPlaylists() }
            7 -> { folderList.visibility = View.VISIBLE; refreshFolders() }
        }
    }

    private fun showAlbums() {
        if (albums.isEmpty()) {
            albumGrid.visibility = View.GONE
            emptyText.visibility = View.VISIBLE
            emptyText.text = "Альбомов не найдено"
            return
        }
        albumGrid.visibility = View.VISIBLE
        emptyText.visibility = View.GONE
        val list = sortedAlbums()
        val existing = albumAdapter
        if (existing != null && albumGrid.adapter === existing) {
            existing.update(list)
            return
        }
        val adapter = SimpleCardAdapter<AlbumCard>(
            this, R.layout.item_album,
            { it.key.hashCode().toLong() }
        ) { v, a ->
            val theme = libraryTheme
            ThemeUi.styleCard(v, theme, 22f, elevated = true)
            if (theme.isStandard) v.background = null
            val art = v.findViewById<ImageView>(R.id.albumArt)
            art.background = ThemeUi.rounded(theme.surface, 16f)
            ThemeUi.applyCoverShape(art, theme, 16f)
            covers.bind(art, theme, a.name, a.coverAlbumId, a.uris.firstOrNull())
            v.findViewById<TextView>(R.id.albumName).apply {
                typeface = ThemeUi.typeface(theme, true, context)
                maxLines = 2
                text = a.name
                setTextColor(theme.textPrimary)
            }
            v.findViewById<TextView>(R.id.albumCount).apply {
                text = trackCount(a.uris.size)
                setTextColor(ThemeUi.trackInk(theme, false, true))
            }
        }
        albumAdapter = adapter
        albumGrid.adapter = adapter
        adapter.update(list)
    }

    private fun showGenres() {
        if (genres.isEmpty()) {
            albumGrid.visibility = View.GONE
            emptyText.visibility = View.VISIBLE
            emptyText.text = "Жанров не найдено"
            return
        }
        albumGrid.visibility = View.VISIBLE
        emptyText.visibility = View.GONE
        val list = sortedGenres()
        val existing = genreAdapter
        if (existing != null && albumGrid.adapter === existing) {
            existing.update(list)
            return
        }
        val adapter = SimpleCardAdapter<GenreCard>(
            this, R.layout.item_album,
            { it.name.lowercase().hashCode().toLong() }
        ) { v, g ->
            val theme = libraryTheme
            ThemeUi.styleCard(v, theme, 22f, elevated = true)
            if (theme.isStandard) v.background = null
            val art = v.findViewById<ImageView>(R.id.albumArt)
            art.background = ThemeUi.rounded(theme.surface, 16f)
            ThemeUi.applyCoverShape(art, theme, 16f)
            covers.bind(art, theme, g.name, g.coverAlbumId, g.uris.firstOrNull())
            v.findViewById<TextView>(R.id.albumName).apply {
                typeface = ThemeUi.typeface(theme, true, context)
                maxLines = 2
                text = g.name
                setTextColor(theme.textPrimary)
            }
            v.findViewById<TextView>(R.id.albumCount).apply {
                text = trackCount(g.uris.size)
                setTextColor(theme.textSecondary)
            }
        }
        genreAdapter = adapter
        albumGrid.adapter = adapter
        adapter.update(list)
    }

    private fun showYears() {
        if (years.isEmpty()) {
            albumGrid.visibility = View.GONE
            emptyText.visibility = View.VISIBLE
            emptyText.text = "Годов не найдено"
            return
        }
        albumGrid.visibility = View.VISIBLE
        emptyText.visibility = View.GONE
        val list = sortedYears()
        val existing = yearAdapter
        if (existing != null && albumGrid.adapter === existing) {
            existing.update(list)
            return
        }
        val adapter = SimpleCardAdapter<YearCard>(
            this, R.layout.item_year,
            { it.year.toLong() + 10000L }
        ) { v, y ->
            val theme = libraryTheme
            ThemeUi.styleCard(v, theme, 22f, strong = false, elevated = true)
            val t = v.findViewById<TextView>(R.id.yearText)
            t.setTextColor(theme.textPrimary)
            if (y.year > 0) {
                t.text = y.year.toString()
                t.textSize = 26f
            } else {
                t.text = "Год неизвестен"
                t.textSize = 16f
            }
            v.findViewById<TextView>(R.id.yearCount).apply {
                text = trackCount(y.uris.size)
                setTextColor(theme.textSecondary)
            }
        }
        yearAdapter = adapter
        albumGrid.adapter = adapter
        adapter.update(list)
    }

    private fun showLanguages() {
        if (languages.isEmpty()) {
            albumGrid.visibility = View.GONE
            emptyText.visibility = View.VISIBLE
            emptyText.text = "Языков не найдено"
            return
        }
        albumGrid.visibility = View.VISIBLE
        emptyText.visibility = View.GONE
        val list = sortedLanguages()
        val existing = languageAdapter
        if (existing != null && albumGrid.adapter === existing) {
            existing.update(list)
            return
        }
        val adapter = SimpleCardAdapter<LanguageCard>(
            this, R.layout.item_album,
            { it.name.lowercase().hashCode().toLong() }
        ) { v, l ->
            val theme = libraryTheme
            ThemeUi.styleCard(v, theme, 22f, elevated = true)
            if (theme.isStandard) v.background = null
            val art = v.findViewById<ImageView>(R.id.albumArt)
            art.background = ThemeUi.rounded(theme.surface, 16f)
            ThemeUi.applyCoverShape(art, theme, 16f)
            covers.bind(art, theme, l.name, l.coverAlbumId, l.uris.firstOrNull())
            v.findViewById<TextView>(R.id.albumName).apply {
                typeface = ThemeUi.typeface(theme, true, context)
                maxLines = 2
                text = l.name
                setTextColor(theme.textPrimary)
            }
            v.findViewById<TextView>(R.id.albumCount).apply {
                text = trackCount(l.uris.size)
                setTextColor(theme.textSecondary)
            }
        }
        languageAdapter = adapter
        albumGrid.adapter = adapter
        adapter.update(list)
    }

    private fun showArtists() {
        if (artists.isEmpty()) {
            artistGrid.visibility = View.GONE
            emptyText.visibility = View.VISIBLE
            emptyText.text = "Исполнителей не найдено"
            return
        }
        artistGrid.visibility = View.VISIBLE
        emptyText.visibility = View.GONE
        val list = sortedArtists()
        val existing = artistAdapter
        if (existing != null && artistGrid.adapter === existing) {
            existing.update(list)
            return
        }
        val adapter = SimpleCardAdapter<ArtistCard>(
            this, R.layout.item_artist,
            { it.name.lowercase().hashCode().toLong() }
        ) { v, c ->
            val theme = libraryTheme
            ThemeUi.styleCard(v, theme, 22f, elevated = true)
            if (theme.isStandard) v.background = null
            val art = v.findViewById<ImageView>(R.id.artistArt)
            art.background = ThemeUi.circle(
                ThemeUi.blend(theme.surface, theme.accent, 0.30f),
                ThemeUi.withAlpha(theme.accent, 130),
                1.5f
            )
            art.clipToOutline = true
            covers.bind(art, theme, c.name, coverIdOf(c), c.uris.firstOrNull())
            v.findViewById<TextView>(R.id.artistName).apply {
                typeface = ThemeUi.typeface(theme, true, context)
                maxLines = 2
                text = c.name
                setTextColor(theme.textPrimary)
            }
            v.findViewById<TextView>(R.id.artistSub).apply {
                text = albumCount(c.albums.size) + " · " + trackCount(c.uris.size)
                setTextColor(ThemeUi.trackInk(theme, false, true))
            }
        }
        artistAdapter = adapter
        artistGrid.adapter = adapter
        adapter.update(list)
    }

    private fun refreshPlaylists() {
        val names = sortedPlaylists()
        emptyText.visibility = View.GONE
        playlistList.visibility = View.VISIBLE
        fillSmartHeader()
        val inflater = LayoutInflater.from(this)
        playlistList.adapter = object : ArrayAdapter<String>(
            this, R.layout.item_playlist, names
        ) {
            override fun getCount(): Int = names.size + 1
            override fun getItem(position: Int): String? =
                if (position == 0) null else names[position - 1]

            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val theme = libraryTheme
                if (position == 0) {
                    val tv = TextView(this@LibraryActivity)
                    tv.text = "＋  Новый плейлист"
                    tv.setTextColor(theme.accent)
                    tv.textSize = 15f
                    tv.setTypeface(tv.typeface, android.graphics.Typeface.BOLD)
                    tv.gravity = android.view.Gravity.CENTER
                    tv.background = ThemeUi.glassCard(theme, 20f, 80, strong = true)
                    tv.setPadding(dp(16), dp(15), dp(16), dp(15))
                    tv.elevation = if (theme.glow) dp(2).toFloat() else 0f
                    return tv
                }
                val v = convertView?.takeIf { it.tag == "playlist" }
                    ?: inflater.inflate(R.layout.item_playlist, parent, false)
                v.tag = "playlist"
                val name = names[position - 1]
                val rowView = v.findViewById<View>(R.id.playlistRow)
                ThemeUi.styleCard(rowView, theme, 22f, elevated = true)
                val nameView = v.findViewById<TextView>(R.id.playlistName)
                nameView.text = name
                nameView.setTextColor(theme.textPrimary)
                val c = PlaylistStore.count(this@LibraryActivity, name)
                val countView = v.findViewById<TextView>(R.id.playlistCount)
                val moodId = PlaylistStore.mood(this@LibraryActivity, name)
                val mood = PlaylistMoods.byId(moodId)
                val moodLabel = if (mood != null) " · ${mood.emoji} ${mood.label}" else ""
                countView.text = (if (c == 0) "пусто" else trackCount(c)) + moodLabel
                countView.setTextColor(theme.textSecondary)
                val box = v.findViewById<View>(R.id.playlistCoverBox)
                val art = v.findViewById<ImageView>(R.id.playlistCover)
                val moodOverlay = v.findViewById<TextView>(R.id.playlistMood)
                val customPath = PlaylistStore.coverPath(this@LibraryActivity, name)
                fun bindDefault() {
                    if (mood != null) {
                        covers.cancel(art)
                        art.setImageDrawable(null)
                        moodOverlay.visibility = View.VISIBLE
                        moodOverlay.text = mood.emoji
                        moodOverlay.setTextColor(0xFFFFFFFF.toInt())
                        box.background = ThemeUi.playlistMoodBackground(mood.color, theme, this@LibraryActivity)
                    } else {
                        moodOverlay.visibility = View.GONE
                        box.background = ThemeUi.rounded(theme.surface, 14f)
                        val firstUri = PlaylistStore.tracks(this@LibraryActivity, name).firstOrNull()
                        val id = firstUri?.let { u -> tracks.firstOrNull { it.uri == u }?.albumId }
                        covers.bind(art, theme, name, id, firstUri)
                    }
                }
                if (customPath.isBlank()) bindDefault() else {
                    moodOverlay.visibility = View.GONE
                    box.background = ThemeUi.rounded(theme.surface, 14f, theme.accent, 1f)
                    covers.bind(art, theme, name, custom = customPath, missing = ::bindDefault)
                }
                ThemeUi.applyCoverShape(art, theme, 12f)
                val moreView = v.findViewById<TextView>(R.id.playlistMore)
                moreView.setTextColor(theme.textSecondary)
                moreView.setOnClickListener { showPlaylistVisualDialog(name) }
                return v
            }
        }
    }

    private fun fillSmartHeader() {
        val popular = tracks.filter { playCount(it.uri) > 0 }
            .sortedByDescending { playCount(it.uri) }
            .take(200)
        val cutoff = System.currentTimeMillis() / 1000 - 90L * 24 * 60 * 60
        val added = tracks.filter { it.dateAdded >= cutoff }
            .sortedByDescending { it.dateAdded }
        val played = tracks.filter { lastPlay(it.uri) > 0 }
            .sortedByDescending { lastPlay(it.uri) }
        val fav = TrackSorting.favorites(tracks.filter { isFav(it.uri) }, { it.title }, { it.artist })
        val energetic = tracks.mapNotNull { t ->
            val m = MetadataStore.get(t.uri)
            if (SmartPlaylists.isEnergetic(m)) t to (m?.energy ?: 0.0) else null
        }.sortedByDescending { it.second }.map { it.first }

        val smart = listOf(
            Triple("Популярное", popular, 0),
            Triple("Последние добавленные", added, 1),
            Triple("Недавно прослушанные", played, 2),
            Triple("Избранное", fav, 3),
            Triple("Энергичные", energetic, 4)
        )

        val cardIds = intArrayOf(R.id.smartCard1, R.id.smartCard2, R.id.smartCard3, R.id.smartCard4, R.id.smartCard5)
        val coverIds = intArrayOf(R.id.smartCover1, R.id.smartCover2, R.id.smartCover3, R.id.smartCover4, R.id.smartCover5)
        val titleIds = intArrayOf(R.id.smartTitle1, R.id.smartTitle2, R.id.smartTitle3, R.id.smartTitle4, R.id.smartTitle5)
        val countIds = intArrayOf(R.id.smartCount1, R.id.smartCount2, R.id.smartCount3, R.id.smartCount4, R.id.smartCount5)
        val playIds = intArrayOf(R.id.smartPlay1, R.id.smartPlay2, R.id.smartPlay3, R.id.smartPlay4, R.id.smartPlay5)
        val theme = ThemeManager.library(this)

        for (i in smart.indices) {
            val root = playlistList.findViewById<View>(cardIds[i]) ?: continue
            val (title, list, idx) = smart[i]
            ThemeUi.styleCard(root, theme, 20f, strong = true, elevated = true)
            val first = list.firstOrNull()
            val img = root.findViewById<ImageView>(coverIds[i])
            covers.bind(img, theme, title, first?.albumId, first?.uri)
            val titleView = root.findViewById<TextView>(titleIds[idx])
            titleView.text = title
            ThemeUi.liftText(titleView, 8f)
            val countView = root.findViewById<TextView>(countIds[idx])
            countView.text = if (list.isEmpty()) "пусто" else trackCount(list.size)
            ThemeUi.liftText(countView, 7f)
            val playView = root.findViewById<ImageButton>(playIds[idx])
            ThemeUi.styleIconButton(playView, theme, accentFill = true)
            root.clipToOutline = true
            root.setOnClickListener {
                if (list.isEmpty()) {
                    Toast.makeText(this, "Подборка пуста", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                openSection("smart", title, trackCount(list.size),
                    formatTotal(list.sumOf { it.duration }), list.map { it.uri })
            }
            root.findViewById<ImageButton>(playIds[idx]).setOnClickListener {
                if (list.isEmpty()) {
                    Toast.makeText(this, "Подборка пуста", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                PlayerEngine.setQueue(ArrayList(list.map { it.uri }), 0)
                PlayerEngine.playAt(0)
                updateNowPlayingBar()
            }
        }
    }

    private fun refreshFolders() {
        if (folders.isEmpty()) {
            folderList.visibility = View.GONE
            emptyText.visibility = View.VISIBLE
            emptyText.text = "Папок не найдено"
            return
        }
        folderList.visibility = View.VISIBLE
        val list = sortedFolders()
        val inflater = LayoutInflater.from(this)
        folderList.adapter = object : ArrayAdapter<FolderCard>(
            this, R.layout.item_folder, list
        ) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = convertView ?: inflater.inflate(R.layout.item_folder, parent, false)
                val theme = libraryTheme
                val f = list[position]
                val rowView = v.findViewById<View>(R.id.folderRow)
                ThemeUi.styleCard(rowView, theme, 22f, elevated = true)
                val icon = v.findViewById<ImageView>(R.id.folderIcon)
                icon.background = ThemeUi.rounded(
                    ThemeUi.blend(theme.surface, theme.accent, 0.20f),
                    14f,
                    ThemeUi.withAlpha(theme.accent, 95),
                    1f
                )
                icon.imageTintList = ColorStateList.valueOf(theme.accent)
                v.findViewById<TextView>(R.id.folderName).apply {
                    text = f.name
                    setTextColor(theme.textPrimary)
                }
                v.findViewById<TextView>(R.id.folderCount).apply {
                    text = trackCount(f.uris.size)
                    setTextColor(theme.textSecondary)
                }
                v.findViewById<TextView>(R.id.folderMore)?.setTextColor(theme.textSecondary)
                return v
            }
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun coverIdOf(c: ArtistCard): Long {
        for (t in tracks) {
            if (t.uri == c.uris.firstOrNull()) return t.albumId
        }
        return 0
    }

    private fun isFav(uri: String): Boolean = prefs.getBoolean("fav_$uri", false)

    private fun enterSelection(first: Track) {
        if (page == Page.HOME) navigate(Page.LIBRARY, 0)
        closeKeyboard()
        selectionMode = true
        selectedUris.clear()
        selectedUris.add(first.uri)
        updateNavigation()
        selBar.visibility = View.VISIBLE
        updateSelBar()
        trackList.invalidateViews()
    }

    private fun exitSelection() {
        selectionMode = false
        selectedUris.clear()
        selBar.visibility = View.GONE
        updateNavigation()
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
            "Редактировать",
            "Выбрать…",
            "Отмена"
        )
        AlertDialog.Builder(this)
            .setTitle(track.title)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        if (!fav) {
                            prefs.edit().putBoolean("fav_${track.uri}", true)
                                .putLong("favtime_${track.uri}", System.currentTimeMillis()).apply()
                        } else {
                            prefs.edit().putBoolean("fav_${track.uri}", false)
                                .remove("favtime_${track.uri}").apply()
                        }
                        if (page == Page.FAVORITES) rebuildList(true) else trackList.invalidateViews()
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
                                "Альбом: ${track.album.ifEmpty { "Без альбома" }}\n" +
                                "Жанр: ${track.genre.ifEmpty { "неизвестен" }}\n" +
                                "Год: ${if (track.year > 0) track.year.toString() else "неизвестен"}\n" +
                                "Язык: ${track.language.ifEmpty { "неизвестен" }}\n" +
                                "Длительность: ${formatDuration(track.duration)}\n" +
                                "Размер: ~$sizeMb МБ\n" +
                                "Слушали: ${playCount(track.uri)} раз"
                            )
                            .setPositiveButton("Ок", null)
                            .setNeutralButton("Редактировать") { d, _ ->
                                d.dismiss()
                                openEditor(track)
                            }
                            .showThemed(ThemeManager.library(this@LibraryActivity))
                    }
                    7 -> openEditor(track)
                    8 -> enterSelection(track)
                }
            }
            .showThemed(ThemeManager.library(this@LibraryActivity))
    }

    private fun initialMetaFor(track: Track): TrackMeta {
        val stored = MetadataStore.get(track.uri) ?: TrackMeta()
        return stored.copy(
            title = stored.title.ifBlank { track.title },
            artist = stored.artist.ifBlank { track.artist },
            album = stored.album.ifBlank { track.album },
            year = if (stored.year > 0) stored.year else track.year,
            genre = stored.genre.ifBlank { track.genre },
            language = stored.language.ifBlank { track.language }
        )
    }

    private fun openEditor(track: Track) {
        activeEditor = MetadataEditor(
            activity = this,
            uri = track.uri,
            durationMs = track.duration,
            initial = initialMetaFor(track),
            launchPicker = { pickCover.launch("image/*") },
            onSaved = {
                refreshHandler.post {
                    if (!isFinishing && !isDestroyed) {
                        refreshLibraryFromStore(force = true)
                    }
                }
            }
        )
        activeEditor?.show()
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
                    askName("Название плейлиста", "") { name ->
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
            .showThemed(ThemeManager.library(this@LibraryActivity))
    }

    private fun askName(title: String, prefill: String, onOk: (String) -> Unit) {
        val input = EditText(this)
        input.setText(prefill)
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(input)
            .setPositiveButton("ОК") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) onOk(name)
            }
            .setNegativeButton("Отмена", null)
            .showThemed(ThemeManager.library(this@LibraryActivity))
    }

    private var spectrumAttached = false

    private fun updateMiniSpectrum(playing: Boolean) {
        val view = findViewById<VisualizerView>(R.id.miniSpectrum)
        val enabled = playing && libraryTheme.miniStyle == "pulse" &&
            AppearanceSettings.visualizerEnabled(this) && Motion.enabled(this, libraryTheme) &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (enabled && AudioVisualizerEngine.attach(this, PlayerEngine.audioSessionId())) {
            spectrumAttached = true
            view.setTheme(libraryTheme)
            view.setMode("mini")
            view.visibility = View.VISIBLE
            view.setPlaying(true)
        } else {
            if (spectrumAttached) AudioVisualizerEngine.release()
            spectrumAttached = false
            view.visibility = View.GONE
            view.setPlaying(false)
        }
    }

    private fun updateNowPlayingBar() {
        updateMiniSpectrum(PlayerEngine.isPrepared && PlayerEngine.isPlaying())
        if (PlayerEngine.isPrepared && PlayerEngine.title.isNotEmpty()) {
            val theme = ThemeManager.library(this)
            nowPlayingText.text = PlayerEngine.title
            nowPlayingBar.sync()
            nowPlayingText.typeface = ThemeUi.typeface(theme, true, this@LibraryActivity)
            val art = PlayerEngine.cover
            if (art != null) {
                nowPlayingCover.setImageBitmap(art)
                nowPlayingCover.imageTintList = null
            } else {
                nowPlayingCover.setImageDrawable(PlaceholderArtDrawable(theme, PlayerEngine.title))
                nowPlayingCover.imageTintList = null
            }
            barPlay.setImageResource(
                if (PlayerEngine.isPlaying()) R.drawable.ic_pause else R.drawable.ic_play
            )
            barPlay.contentDescription = if (PlayerEngine.isPlaying()) "Пауза" else "Играть"
            nowPlayingBar.visibility = View.VISIBLE
            findViewById<BackgroundView>(R.id.libraryBackground)?.setPlaying(PlayerEngine.isPlaying())
            applyDynamicBackground(theme)
        } else {
            nowPlayingBar.visibility = View.GONE
            findViewById<BackgroundView>(R.id.libraryBackground)?.setPlaying(false)
        }
    }

    private fun playCount(uri: String): Int = prefs.getInt("play_$uri", 0)

    private fun needsSettings() = prefs.getBoolean("asked_library_access", false) &&
        !shouldShowRequestPermissionRationale(musicAccess)

    private fun enableLibrary() {
        if (audioPermissionGranted) return
        audioPermissionGranted = true
        loadTracks(render = false)
        selectTab(currentTab)
        MetadataScanner.startAuto(this)
    }

    private fun loadTracks(preservePosition: Boolean = false, render: Boolean = true) {
        tracks.clear()
        covers.clear()
        val useGenreColumn = Build.VERSION.SDK_INT >= 30
        var loaded = queryTracks(includeGenreColumn = useGenreColumn)
        if (loaded.isEmpty() && useGenreColumn) {
            loaded = queryTracks(includeGenreColumn = false)
        }
        tracks.addAll(loaded)
        buildAlbums()
        buildArtists()
        buildGenres()
        buildYears()
        buildLanguages()
        buildFolders()
        seenMetadataRevision = MetadataStore.revision
        if (currentTab == 0 && render) rebuildList(preservePosition)
    }

    private fun queryTracks(includeGenreColumn: Boolean): List<Track> {
        val projection = mutableListOf(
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
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.DATA
        )
        if (includeGenreColumn) projection.add(MediaStore.Audio.Media.GENRE)
        val genreByTrackId: Map<Long, String> =
            if (includeGenreColumn) emptyMap() else loadGenresFromTable()
        val result = mutableListOf<Track>()
        try {
            contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection.toTypedArray(),
                "${MediaStore.Audio.Media.IS_MUSIC} != 0",
                null,
                null
            )?.use { c ->
                fun idx(column: String): Int = c.getColumnIndex(column)
                fun text(i: Int): String = if (i >= 0) c.getString(i) ?: "" else ""
                fun num(i: Int): Long = if (i >= 0) c.getLong(i) else 0L
                fun int(i: Int): Int = if (i >= 0) c.getInt(i) else 0
                val iId = idx(MediaStore.Audio.Media._ID)
                val iTitle = idx(MediaStore.Audio.Media.TITLE)
                val iArtist = idx(MediaStore.Audio.Media.ARTIST)
                val iDuration = idx(MediaStore.Audio.Media.DURATION)
                val iAlbumId = idx(MediaStore.Audio.Media.ALBUM_ID)
                val iAlbum = idx(MediaStore.Audio.Media.ALBUM)
                val iGenre = idx(MediaStore.Audio.Media.GENRE)
                val iSize = idx(MediaStore.Audio.Media.SIZE)
                val iYear = idx(MediaStore.Audio.Media.YEAR)
                val iAdded = idx(MediaStore.Audio.Media.DATE_ADDED)
                val iModified = idx(MediaStore.Audio.Media.DATE_MODIFIED)
                val iTrack = idx(MediaStore.Audio.Media.TRACK)
                val iData = idx(MediaStore.Audio.Media.DATA)
                if (iId < 0) return@use
                while (c.moveToNext()) {
                    val id = c.getLong(iId)
                    val uri = Uri.withAppendedPath(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        id.toString()
                    )
                    if (isHidden(uri.toString())) continue
                    val rawGenre = if (iGenre >= 0) text(iGenre) else genreByTrackId[id] ?: ""
                    val path = text(iData)
                    val rawTitle = FileNameParser.cleanDisplayTitle(text(iTitle))
                        .ifEmpty { "Без названия" }
                    val meta = MetadataStore.get(uri.toString())
                    val rawArtist = FileNameParser.sanitize(text(iArtist))
                    val rawAlbum = FileNameParser.sanitize(text(iAlbum))
                    val title = meta?.title?.takeIf {
                        it.isNotBlank() && !FileNameParser.isJunk(it)
                    } ?: rawTitle
                    val artist = resolveArtist(meta, rawArtist, path)
                    val album = resolveAlbum(meta, rawAlbum, path)
                    val genreRaw = meta?.genre?.takeIf { it.isNotBlank() } ?: rawGenre
                    val genre = GenreNormalizer.label(genreRaw)
                    val year = if (meta != null && meta.year > 0) meta.year else int(iYear)
                    val language = meta?.language?.takeIf { it.isNotBlank() }
                        ?: LanguageDetector.detect(title, artist, album, genre)
                            .ifBlank { LanguageDetector.UNKNOWN }
                    result.add(
                        Track(
                            uri = uri.toString(),
                            title = title,
                            artist = artist,
                            duration = num(iDuration),
                            albumId = num(iAlbumId),
                            album = album,
                            genre = genre,
                            size = num(iSize),
                            year = year,
                            dateAdded = num(iAdded),
                            dateModified = num(iModified),
                            trackNo = int(iTrack),
                            path = path,
                            language = language
                        )
                    )
                }
            }
        } catch (e: Exception) {
            android.util.Log.w("LibraryActivity", "Failed to query audio tracks", e)
            return emptyList()
        }
        return result
    }

    /** Real artist only: never a folder name or "unknown" placeholder. */
    private fun resolveArtist(meta: TrackMeta?, rawArtist: String, path: String): String {
        val unknownPlaceholders = setOf(
            "<unknown>", "unknown", "unknown artist", "неизвестный исполнитель"
        )
        val m = meta?.artist?.trim().orEmpty()
        val metaValid = m.isNotBlank() && m.lowercase() !in unknownPlaceholders &&
            !FileNameParser.isJunk(m) && !FileNameParser.isGenericTitle(m) &&
            !FileNameParser.looksBad(m) &&
            (meta?.source == MetadataStore.SOURCE_ONLINE || !FileNameParser.isFolderLike(m, path))
        if (metaValid) return m
        val raw = rawArtist.trim()
        if (raw.isNotBlank() && raw.lowercase() !in unknownPlaceholders &&
            !FileNameParser.isJunk(raw) && !FileNameParser.isGenericTitle(raw) &&
            !FileNameParser.looksBad(raw) && !FileNameParser.isFolderLike(raw, path)
        ) return raw
        return "Неизвестный исполнитель"
    }

    /** Real album only: folder names and placeholders fall back to "Без альбома". */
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

    private fun mainArtistKey(artist: String): String {
        val first = FileNameParser.splitArtists(artist).firstOrNull()?.trim().orEmpty()
        return (first.ifBlank { artist.trim() }).lowercase()
    }

    private fun loadGenresFromTable(): Map<Long, String> {
        val map = HashMap<Long, String>()
        try {
            val genresUri = MediaStore.Audio.Genres.EXTERNAL_CONTENT_URI
            contentResolver.query(
                genresUri,
                arrayOf(MediaStore.Audio.Genres._ID, MediaStore.Audio.Genres.NAME),
                null,
                null,
                null
            )?.use genreList@{ gc ->
                val iId = gc.getColumnIndex(MediaStore.Audio.Genres._ID)
                val iName = gc.getColumnIndex(MediaStore.Audio.Genres.NAME)
                if (iId < 0 || iName < 0) return@genreList
                while (gc.moveToNext()) {
                    val genreId = gc.getLong(iId)
                    val name = gc.getString(iName) ?: continue
                    if (name.isBlank()) continue
                    try {
                        val membersUri = MediaStore.Audio.Genres.Members.getContentUri("external", genreId)
                        contentResolver.query(
                            membersUri,
                            arrayOf(MediaStore.Audio.Media._ID),
                            null,
                            null,
                            null
                        )?.use memberList@{ mc ->
                            val mi = mc.getColumnIndex(MediaStore.Audio.Media._ID)
                            if (mi < 0) return@memberList
                            while (mc.moveToNext()) map[mc.getLong(mi)] = name
                        }
                    } catch (e: Exception) {
                        android.util.Log.w("LibraryActivity", "Failed to read track members", e)
                    }
                }
            }
        } catch (e: Exception) {
            android.util.Log.w("LibraryActivity", "Failed to resolve album members", e)
        }
        return map
    }

    private fun normalize(s: String): String =
        s.trim().replace(Regex("\\s+"), " ")

    private fun splitArtist(s: String): List<String> =
        FileNameParser.splitArtists(s).map { normalize(it) }.filter { it.isNotEmpty() }

    private fun buildAlbums() {
        albums.clear()
        val map = LinkedHashMap<String, AlbumCard>()
        for (t in tracks) {
            val albumName = t.album.trim()
            // Composite key: album name + main artist so identically named
            // albums by different artists never merge into one card.
            val key = if (albumName.isEmpty()) {
                "без альбома"
            } else {
                albumName.lowercase() + "|" + mainArtistKey(t.artist)
            }
            val card = map.getOrPut(key) {
                AlbumCard(
                    name = albumName.ifEmpty { "Без альбома" },
                    coverAlbumId = t.albumId,
                    key = key
                )
            }
            card.uris.add(t.uri)
            card.durations.add(t.duration)
        }
        albums.addAll(map.values)
    }

    private fun buildGenres() {
        genres.clear()
        val map = LinkedHashMap<String, GenreCard>()
        for (t in tracks) {
            val raw = GenreNormalizer.label(t.genre)
            val key = raw.lowercase().ifEmpty { "неизвестный жанр" }
            val card = map.getOrPut(key) {
                GenreCard(
                    name = raw.ifEmpty { "Неизвестный жанр" },
                    coverAlbumId = t.albumId
                )
            }
            card.uris.add(t.uri)
            card.durations.add(t.duration)
        }
        val known = map.values.filter { it.name != "Неизвестный жанр" && it.uris.isNotEmpty() }
        genres.addAll(if (known.isNotEmpty()) known else map.values.filter { it.uris.isNotEmpty() })
    }

    private fun buildLanguages() {
        languages.clear()
        val map = LinkedHashMap<String, LanguageCard>()
        for (t in tracks) {
            val raw = t.language.trim().ifEmpty { LanguageDetector.UNKNOWN }
            val key = raw.lowercase()
            val card = map.getOrPut(key) {
                LanguageCard(
                    name = raw,
                    coverAlbumId = t.albumId
                )
            }
            card.uris.add(t.uri)
            card.durations.add(t.duration)
        }
        languages.addAll(map.values)
    }

    private fun buildYears() {
        years.clear()
        val map = LinkedHashMap<Int, YearCard>()
        val unknown = YearCard(0)
        for (t in tracks) {
            if (t.year > 0) {
                val card = map.getOrPut(t.year) { YearCard(t.year) }
                card.uris.add(t.uri)
                card.durations.add(t.duration)
            } else {
                unknown.uris.add(t.uri)
                unknown.durations.add(t.duration)
            }
        }
        years.addAll(map.values)
        if (unknown.uris.isNotEmpty()) years.add(unknown)
    }

    private fun buildFolders() {
        folders.clear()
        val map = LinkedHashMap<String, FolderCard>()
        for (t in tracks) {
            val dir = t.path.substringBeforeLast('/', "")
            if (dir.isEmpty()) continue
            val card = map.getOrPut(dir) {
                FolderCard(dir.substringAfterLast('/'), dir)
            }
            card.uris.add(t.uri)
            card.durations.add(t.duration)
        }
        folders.addAll(map.values)
    }

    private fun buildArtists() {
        artists.clear()
        val map = LinkedHashMap<String, ArtistCard>()
        for (t in tracks) {
            val rawArtist = normalize(t.artist)
            val parts = splitArtist(t.artist).ifEmpty {
                if (rawArtist.isNotBlank() && !FileNameParser.isJunk(rawArtist) &&
                    !FileNameParser.looksBad(rawArtist)
                ) listOf(rawArtist) else emptyList()
            }
            val seen = HashSet<String>()
            for (part in parts) {
                val key = normalize(part).lowercase()
                if (key.isEmpty() || !seen.add(key)) continue
                val card = map.getOrPut(key) { ArtistCard(part) }
                card.uris.add(t.uri)
                card.durations.add(t.duration)
                card.albums.add(t.album.trim().lowercase())
            }
        }
        artists.addAll(map.values)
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
        2 -> {
            val album = t.album.trim().ifEmpty { "Без альбома" }
            val artist = FileNameParser.splitArtists(t.artist).firstOrNull()?.trim().orEmpty()
            if (album == "Без альбома" || artist.isBlank()) album else "$album — $artist"
        }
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

    private fun rebuildList(preservePosition: Boolean = false) {
        if (!audioPermissionGranted) return
        if (currentTab != 0) return
        if (page == Page.HOME) {
            renderHome()
            return
        }
        val first = if (preservePosition) trackList.firstVisiblePosition else 0
        val top = if (preservePosition) trackList.getChildAt(0)?.top ?: 0 else 0
        shown.clear()
        val q = if (page == Page.SEARCH || addToPlaylist != null) query.trim() else ""
        val filtered = tracks.filter { t ->
            (page != Page.FAVORITES || isFav(t.uri)) &&
                (q.isEmpty() || t.title.contains(q, true) || t.artist.contains(q, true) ||
                    t.album.contains(q, true) || t.genre.contains(q, true))
        }

        val byTitle = compareBy<Track> { if (isRu(it)) 1 else 0 }
            .thenBy { if (startsWithDigit(it.title)) 0 else 1 }
            .thenBy { it.title.lowercase() }
        val byArtist = compareBy<Track> { it.artist.lowercase() }
            .thenBy { it.title.lowercase() }
        val byAlbum = compareBy<Track> { it.album.lowercase() }
            .thenBy { mainArtistKey(it.artist) }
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
            if (!gridMode && page == Page.LIBRARY && (!libraryTheme.isStandard || sorted.size > 32) && label != lastLabel) {
                shown.add(Row.Header(label))
                lastLabel = label
            }
            shown.add(Row.TrackRow(t))
        }

        updateSortButton(filtered.size)
        if (shown.isEmpty()) {
            emptyText.visibility = View.VISIBLE
            emptyText.text = if (q.isNotEmpty()) "Ничего не найдено по запросу"
            else if (page == Page.FAVORITES) "Здесь появятся треки, которые вы отметите сердцем"
            else "Музыка не найдена"
            trackList.visibility = View.GONE
        } else {
            emptyText.visibility = View.GONE
            trackList.visibility = View.VISIBLE
        }

        val adapter = trackAdapter ?: object : BaseAdapter() {
            private val inflater = LayoutInflater.from(this@LibraryActivity)

            override fun hasStableIds(): Boolean = true
            override fun getCount(): Int = shown.size
            override fun getItem(position: Int): Any = shown[position]
            override fun getItemId(position: Int): Long {
                return when (val row = shown[position]) {
                    is Row.Header -> ("header:" + row.label).hashCode().toLong() + 0x100000000L
                    is Row.TrackRow -> row.track.uri.hashCode().toLong()
                }
            }

            override fun getViewTypeCount(): Int = 2
            override fun getItemViewType(position: Int): Int =
                if (shown[position] is Row.Header) 0 else 1

            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val row = shown[position]
                if (row is Row.Header) {
                    val v = (convertView?.takeIf { it.tag == "header" }
                        ?: inflater.inflate(R.layout.item_header, parent, false))
                    v.tag = "header"
                    val ht = v.findViewById<TextView>(R.id.headerText)
                    ht.text = row.label
                    ht.setTextColor(if (KeyArt.supports(libraryTheme))
                        ThemeUi.readable(libraryTheme.accent, libraryTheme.background) else libraryTheme.accent)
                    return v
                }
                val t = (row as Row.TrackRow).track
                val layout = if (gridMode) R.layout.item_track_grid else R.layout.item_track
                val v = convertView?.takeIf { it.tag == layout } ?: inflater.inflate(layout, parent, false)
                v.tag = layout
                val theme = libraryTheme
                val mode = theme.libraryLayout
                val itemRoot = v.findViewById<View>(R.id.trackItemRoot)
                val rowRoot = v.findViewById<View>(R.id.trackRow)
                val bar = v.findViewById<View>(R.id.playingBar)
                val t1 = v.findViewById<TextView>(R.id.text1)
                val t2 = v.findViewById<TextView>(R.id.text2)
                t1.text = t.title
                val count = playCount(t.uri)
                val plays = if (count > 0 && !theme.isStandard) " · слушали: $count" else ""
                t2.text = "${t.artist} · ${formatDuration(t.duration)}$plays"
                val playing = PlayerEngine.isPrepared && PlayerEngine.currentUri() == t.uri
                t1.setTextColor(ThemeUi.trackInk(theme,playing))
                t2.setTextColor(ThemeUi.trackInk(theme,playing,true))
                t1.setTypeface(ThemeUi.typeface(theme, playing && !KeyArt.supports(theme), this@LibraryActivity))
                t2.setTypeface(ThemeUi.typeface(theme, false, this@LibraryActivity))
                val artView = v.findViewById<ImageView>(R.id.albumArt)
                when (mode) {
                    AppTheme.LIB_MINIMAL -> {
                        artView.visibility = View.GONE
                        t1.textSize = 14f
                        t2.textSize = 12f
                        rowRoot.setPadding(dp(10), dp(8), dp(6), dp(8))
                        itemRoot.setPadding(0, 0, 0, dp(2))
                    }
                    AppTheme.LIB_COMPACT -> {
                        artView.visibility = View.VISIBLE
                        setArtBox(artView, 38)
                        t1.textSize = 13.5f
                        t2.textSize = 12f
                        rowRoot.setPadding(dp(8), dp(6), dp(6), dp(6))
                        itemRoot.setPadding(0, 0, 0, dp(4))
                    }
                    AppTheme.LIB_ART -> {
                        artView.visibility = View.VISIBLE
                        setArtBox(artView, 84)
                        t1.textSize = 17f
                        t2.textSize = 13f
                        rowRoot.setPadding(dp(12), dp(12), dp(8), dp(12))
                        itemRoot.setPadding(dp(2), 0, dp(2), dp(10))
                    }
                    AppTheme.LIB_GALLERY -> {
                        artView.visibility = View.VISIBLE
                        setArtBox(artView, 66)
                        t1.textSize = 15.5f
                        t2.textSize = 12.5f
                        rowRoot.setPadding(dp(10), dp(10), dp(8), dp(10))
                        itemRoot.setPadding(dp(2), 0, dp(2), dp(10))
                    }
                    AppTheme.LIB_CARDS -> {
                        artView.visibility = View.VISIBLE
                        setArtBox(artView, 54)
                        t1.textSize = 15f
                        t2.textSize = 12f
                        rowRoot.setPadding(dp(10), dp(9), dp(6), dp(9))
                        itemRoot.setPadding(dp(2), 0, dp(2), dp(8))
                    }
                    AppTheme.LIB_GRID -> {
                        artView.visibility = View.VISIBLE
                        setArtBox(artView, 56)
                        t1.textSize = 14.5f
                        t2.textSize = 12f
                        rowRoot.setPadding(dp(10), dp(9), dp(6), dp(9))
                        itemRoot.setPadding(dp(4), 0, dp(4), dp(8))
                    }
                    else -> {
                        artView.visibility = View.VISIBLE
                        setArtBox(artView, 52)
                        t1.textSize = 15.5f
                        t2.textSize = 12.5f
                        rowRoot.setPadding(dp(10), dp(9), dp(6), dp(9))
                        itemRoot.setPadding(0, 0, 0, dp(8))
                    }
                }
                if (theme.isStandard && mode == AppTheme.LIB_LIST) {
                    setArtBox(artView, 50)
                    t1.textSize = 16f
                    t2.textSize = 13f
                    rowRoot.setPadding(dp(6), dp(6), 0, dp(6))
                    itemRoot.setPadding(0, 0, 0, dp(2))
                }
                if (!gridMode) {
                    val time = v.findViewById<TextView>(R.id.rowDuration)
                    val column = mode==AppTheme.LIB_MINIMAL && theme.controlFinish in listOf("swiss","matte","sandstone","noir","sumi","fiber","starlight","glitch") &&
                        resources.configuration.fontScale <= 1.35f
                    time.visibility = if(column) View.VISIBLE else View.GONE
                    if(column) {
                        time.text = formatDuration(t.duration)
                        time.setTextColor(ThemeUi.trackInk(theme,playing,true))
                        time.typeface = ThemeUi.typeface(theme,false,this@LibraryActivity)
                        t2.text = t.artist+plays
                        t1.textSize = if(theme.controlFinish=="swiss") 16f else 15f
                        t2.textSize = 12f
                        // Reserve the indicator gutter on every row so changing songs never moves the column.
                        rowRoot.setPadding(if(playing) 0 else dp(11),dp(7),0,dp(7))
                    }
                    if (mode==AppTheme.LIB_LIST && theme.controlFinish in listOf("sakura","letterpress","leather","marble","sign","cashmere","album")) {
                        t1.typeface = ThemeUi.typeface(theme,true,this@LibraryActivity)
                        t2.textSize = 12.5f
                        rowRoot.setPadding(dp(6),dp(7),0,dp(7))
                        itemRoot.setPadding(0,0,0,dp(2))
                    }
                }
                val compactCaption = gridMode && theme.controlFinish in listOf("lathe","bubble","bauhaus","lead","frost","dash","pixel","toffee","wash","horizon","glaze","fiber","pigment")
                if (gridMode) {
                    val cols = trackList.numColumns.coerceAtLeast(1)
                    // Align captions to the sleeve. The second line belongs to the artist.
                    v.findViewById<View>(R.id.trackCaption).setPaddingRelative(if (compactCaption) 0 else dp(6),0,0,0)
                    val cell = (parent.width - trackList.paddingStart - trackList.paddingEnd -
                        (cols - 1) * dp(8)) / cols
                    val inset = if (mode == AppTheme.LIB_GALLERY && theme.controlFinish!="bubble") 0 else dp(5)
                    rowRoot.setPadding(inset, inset, inset, dp(2))
                    itemRoot.setPadding(0, 0, 0, 0)
                    artView.layoutParams = artView.layoutParams.apply {
                        width = ViewGroup.LayoutParams.MATCH_PARENT
                        height = (cell - 2 * inset).coerceIn(dp(72), dp(298))
                    }
                    t1.textSize = if (cols >= 3) 12f else 14f
                    t2.textSize = 12f
                    t2.text = t.artist.ifBlank { formatDuration(t.duration) }
                    t2.visibility = if (cols >= 3 && !compactCaption) View.GONE else View.VISIBLE
                }
                t1.maxLines = if ((compactCaption && resources.configuration.fontScale < 1.3f) || mode == AppTheme.LIB_COMPACT || mode == AppTheme.LIB_MINIMAL) 1 else 2
                t1.minLines = if (gridMode && !compactCaption) 2 else 1
                val cardMode = mode == AppTheme.LIB_CARDS || gridMode
                rowRoot.background = when {
                    playing -> ThemeUi.playingRowBackground(theme, v.context)
                    theme.controlFinish=="deco" && !gridMode -> android.graphics.drawable.LayerDrawable(
                        arrayOf(android.graphics.drawable.ColorDrawable(ThemeUi.withAlpha(theme.accent,62)))
                    ).apply {
                        setLayerHeight(0,1)
                        setLayerGravity(0,android.view.Gravity.BOTTOM or android.view.Gravity.FILL_HORIZONTAL)
                        setLayerInsetLeft(0,dp(72))
                    }
                    theme.controlFinish=="leather" -> ThemeUi.rounded(ThemeUi.withAlpha(theme.surface,105),3f,
                        ThemeUi.withAlpha(theme.accent,61),1f)
                    theme.controlFinish=="cashmere" -> ThemeUi.rounded(ThemeUi.withAlpha(theme.surface,104),9f,
                        ThemeUi.withAlpha(theme.accent,81),1f).apply {
                        setStroke(dp(1),ThemeUi.withAlpha(theme.accent,88),dp(4).toFloat(),dp(3).toFloat())
                    }
                    theme.controlFinish=="bakelite" -> ThemeUi.gradient(
                        ThemeUi.withAlpha(theme.surface,198),ThemeUi.withAlpha(theme.background,151),
                        android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM
                    ).apply { cornerRadius=dp(3).toFloat() }
                    theme.controlFinish in listOf("obsidian","prism","tunnel") && cardMode ->
                        ThemeUi.rounded(ThemeUi.withAlpha(theme.surface,123),6f)
                    theme.controlFinish=="crystal" && cardMode -> ThemeUi.lens(theme,16f)
                    theme.controlFinish=="bubble" && gridMode -> ThemeUi.gradient(
                        ThemeUi.withAlpha(theme.accent,35),ThemeUi.withAlpha(theme.surface,163)
                    ).apply { cornerRadius=dp(12).toFloat() }
                    theme.controlFinish=="leaf" && cardMode -> ThemeUi.rounded(ThemeUi.withAlpha(theme.surface,75),18f)
                    theme.controlFinish=="wood" && mode==AppTheme.LIB_LIST -> ThemeUi.rounded(ThemeUi.withAlpha(theme.background,104),13f)
                    theme.controlFinish=="malachite" && cardMode -> ThemeUi.rounded(ThemeUi.withAlpha(theme.surface,66),10f)
                    cardMode && !KeyArt.supports(theme) -> ThemeUi.glassCard(theme, 18f, 46, strong = false)
                    else -> null
                }
                rowRoot.clipToOutline = true
                rowRoot.elevation = if (cardMode && theme.glow) dp(1).toFloat() else 0f
                if (playing && !theme.isStandard) {
                    bar.visibility = View.VISIBLE
                    bar.background = ThemeUi.rounded(theme.playing, 100f)
                    pulseIndicator(bar, false)
                } else {
                    bar.visibility = View.GONE
                    (bar.getTag(R.id.playingBar) as? ValueAnimator)?.cancel()
                    bar.setTag(R.id.playingBar, null)
                    bar.alpha = 1f
                }
                val art = artView
                art.background = ThemeUi.rounded(theme.surface, 12f)
                if (art.visibility == View.VISIBLE) {
                    covers.bind(art, theme, t.title, t.albumId, t.uri)
                    ThemeUi.applyCoverShape(art, theme, 12f)
                } else {
                    covers.cancel(art)
                    art.setImageDrawable(null)
                }
                val check = v.findViewById<ImageView>(R.id.selCheck)
                check.imageTintList = ColorStateList.valueOf(theme.accent)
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
                val more = v.findViewById<ImageView>(R.id.menuMore)
                ThemeUi.styleRowMenu(more,theme,playing)
                more.setOnClickListener {
                    TouchFeedback.trigger(it,theme)
                    showTrackMenu(t)
                }
                return v
            }
        }.also {
            trackAdapter = it
            trackList.adapter = it
        }
        adapter.notifyDataSetChanged()
        if (shown.isNotEmpty() && !isUserScrolling()) {
            if (preservePosition && first > 0) trackList.setSelectionFromTop(first.coerceIn(shown.indices), top)
            else trackList.setSelection(0)
        }
    }

    private fun setArtBox(view: ImageView, sizeDp: Int) {
        val lp = view.layoutParams
        if (lp != null && (lp.width != dp(sizeDp) || lp.height != dp(sizeDp))) {
            lp.width = dp(sizeDp)
            lp.height = dp(sizeDp)
            view.layoutParams = lp
        }
    }

    private fun showPlaylistVisualDialog(name: String) {
        val labels = ArrayList<String>()
        val actions = ArrayList<() -> Unit>()
        fun add(label: String, action: () -> Unit) {
            labels.add(label); actions.add(action)
        }
        add("🖼 Выбрать фото из галереи") {
            pendingPlaylistCoverName = name
            pickPlaylistCover.launch("image/*")
        }
        if (PlaylistStore.coverPath(this, name).isNotBlank()) {
            add("✖ Убрать фото") {
                PlaylistStore.clearCover(this, name)
                refreshPlaylists()
            }
        }
        add("🎭 Настроение / иконка") { showMoodPicker(name) }
        add("✏ Переименовать") {
            askName("Новое название", name) { newName ->
                PlaylistStore.rename(this, name, newName)
                refreshPlaylists()
            }
        }
        add("🗑 Удалить") {
            AlertDialog.Builder(this)
                .setTitle("Удалить «$name»?")
                .setPositiveButton("Удалить") { _, _ ->
                    PlaylistStore.delete(this, name)
                    refreshPlaylists()
                }
                .setNegativeButton("Отмена", null)
                .showThemed(ThemeManager.library(this@LibraryActivity))
        }
        add("Отмена") {}
        AlertDialog.Builder(this)
            .setTitle("Настройки плейлиста «$name»")
            .setItems(labels.toTypedArray()) { _, which -> actions.getOrNull(which)?.invoke() }
            .showThemed(ThemeManager.library(this@LibraryActivity))
    }

    private fun showMoodPicker(name: String) {
        val current = PlaylistStore.mood(this, name)
        val labels = ArrayList<String>()
        labels.add("Без настроения")
        for (m in PlaylistMoods.all) labels.add("${m.emoji} ${m.label}")
        val selected = if (current == PlaylistMoods.NONE) 0 else {
            PlaylistMoods.all.indexOfFirst { it.id == current }.takeIf { it >= 0 }?.plus(1) ?: 0
        }
        AlertDialog.Builder(this)
            .setTitle("Настроение / иконка плейлиста")
            .setSingleChoiceItems(labels.toTypedArray(), selected) { dialog, which ->
                val id = if (which == 0) PlaylistMoods.NONE else PlaylistMoods.all[which - 1].id
                PlaylistStore.setMood(this, name, id)
                dialog.dismiss()
                refreshPlaylists()
            }
            .setNegativeButton("Отмена", null)
            .showThemed(ThemeManager.library(this@LibraryActivity))
    }

    private fun savePlaylistCoverFromGallery(name: String, uri: Uri) {
        val app = applicationContext
        Thread {
            var encoded: ByteArray? = null
            try {
                val raw = contentResolver.openInputStream(uri)?.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    var total = 0
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > 20 * 1024 * 1024) break
                        out.write(buf, 0, n)
                    }
                    out.toByteArray()
                }
                if (raw != null && raw.isNotEmpty()) {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
                    val maxOriginal = maxOf(bounds.outWidth, bounds.outHeight)
                    var sample = 1
                    while (maxOriginal / sample > 1024) sample *= 2
                    val decoded = BitmapFactory.decodeByteArray(
                        raw, 0, raw.size, BitmapFactory.Options().apply { inSampleSize = sample }
                    )
                    if (decoded != null) {
                        val ratio = if (maxOf(decoded.width, decoded.height) > 512) {
                            512f / maxOf(decoded.width, decoded.height)
                        } else 1f
                        val scaled = if (ratio < 1f) {
                            Bitmap.createScaledBitmap(
                                decoded,
                                (decoded.width * ratio).toInt().coerceAtLeast(1),
                                (decoded.height * ratio).toInt().coerceAtLeast(1),
                                true
                            )
                        } else decoded
                        val baos = java.io.ByteArrayOutputStream()
                        scaled.compress(Bitmap.CompressFormat.JPEG, 88, baos)
                        encoded = baos.toByteArray()
                    }
                }
            } catch (_: Exception) {
                encoded = null
            }
            val bytes = encoded
            val saved = if (bytes != null && bytes.isNotEmpty()) {
                PlaylistStore.saveCustomCover(app, name, bytes)
            } else ""
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    Toast.makeText(
                        this,
                        if (saved.isNotBlank()) "Обложка плейлиста обновлена" else "Не удалось открыть изображение",
                        Toast.LENGTH_SHORT
                    ).show()
                    refreshPlaylists()
                }
            }
        }.start()
    }

    override fun onDestroy() {
        covers.close()
        super.onDestroy()
    }

    private fun formatDuration(ms: Long): String {
        val total = ms / 1000
        return String.format("%d:%02d", total / 60, total % 60)
    }
}

