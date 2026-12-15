package com.musmusik.app

import android.content.ContentUris
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.net.URLEncoder
import java.util.Collections

class SectionActivity : AppCompatActivity() {

    private data class Track(
        val uri: String,
        val title: String,
        val artist: String,
        val duration: Long,
        val albumId: Long,
        val album: String,
        val size: Long,
        val year: Int,
        val trackNo: Int
    )

    private val tracks = mutableListOf<Track>()
    private val coverCache = HashMap<Long, Bitmap?>()
    private var type = ""
    private lateinit var prefs: SharedPreferences

    private lateinit var trackList: ListView
    private lateinit var emptyText: TextView
    private lateinit var nowPlayingBar: View
    private lateinit var nowPlayingText: TextView
    private lateinit var nowPlayingCover: ImageView
    private lateinit var barPlay: ImageButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_section)

        PlayerEngine.init(this)

        prefs = getSharedPreferences("musmusik", MODE_PRIVATE)
        type = intent.getStringExtra("type") ?: ""
        findViewById<TextView>(R.id.sectionTitle).text = intent.getStringExtra("title") ?: ""
        findViewById<TextView>(R.id.sectionSub1).text = intent.getStringExtra("sub1") ?: ""
        findViewById<TextView>(R.id.sectionSub2).text = intent.getStringExtra("sub2") ?: ""

        trackList = findViewById(R.id.sectionList)
        emptyText = findViewById(R.id.sectionEmpty)
        nowPlayingBar = findViewById(R.id.nowPlayingBar)
        nowPlayingText = findViewById(R.id.nowPlayingText)
        nowPlayingCover = findViewById(R.id.nowPlayingCover)
        barPlay = findViewById(R.id.barPlay)

        val uris = intent.getStringArrayListExtra("uris") ?: ArrayList()
        loadTracks(uris)
        fillHeader()

        findViewById<Button>(R.id.btnPlayAll).setOnClickListener {
            if (tracks.isEmpty()) return@setOnClickListener
            PlayerEngine.setQueue(ArrayList(tracks.map { it.uri }), 0)
            PlayerEngine.playAt(0)
            updateNowPlayingBar()
        }
        findViewById<Button>(R.id.btnShuffle).setOnClickListener {
            if (tracks.isEmpty()) return@setOnClickListener
            val list = ArrayList(tracks.map { it.uri })
            Collections.shuffle(list)
            PlayerEngine.setQueue(list, 0)
            PlayerEngine.playAt(0)
            updateNowPlayingBar()
        }

        trackList.setOnItemClickListener { _, _, position, _ ->
            val uris2 = ArrayList(tracks.map { it.uri })
            PlayerEngine.setQueue(uris2, position)
            PlayerEngine.playAt(position)
            updateNowPlayingBar()
        }

        trackList.setOnItemLongClickListener { _, _, position, _ ->
            val t = tracks.getOrNull(position) ?: return@setOnItemLongClickListener false
            showTrackMenu(t)
            true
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

    private fun isFav(uri: String): Boolean = prefs.getBoolean("fav_$uri", false)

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
            "Отмена"
        )
        AlertDialog.Builder(this)
            .setTitle(track.title)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        prefs.edit().putBoolean("fav_${track.uri}", !fav).apply()
                        trackList.invalidateViews()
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
                    3 -> showAddToPlaylistDialogFor(listOf(track.uri))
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
                                "Слушали: ${prefs.getInt("play_${track.uri}", 0)} раз"
                            )
                            .setPositiveButton("Ок", null)
                            .show()
                    }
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

    private fun loadTracks(filter: List<String>) {
        tracks.clear()
        coverCache.clear()
        val wanted = HashSet(filter)
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.YEAR,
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
                if (!wanted.contains(uri.toString())) continue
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
                        trackNo = c.getInt(8)
                    )
                )
            }
        }
    }

    private fun fillHeader() {
        val ids = LinkedHashSet<Long>()
        for (t in tracks) ids.add(t.albumId)
        val list = ids.toList().take(4)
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
            val bmp = loadCover(list[i % list.size])
            if (bmp != null) arts[i].setImageBitmap(bmp)
            else arts[i].setImageResource(R.drawable.ic_music_note)
        }
    }

    private fun isRu(t: Track): Boolean {
        val c = t.title.trim().firstOrNull() ?: return false
        return c.code in 0x0400..0x04FF
    }

    private fun startsWithDigit(s: String): Boolean {
        val c = s.trim().firstOrNull() ?: return false
        return c.isDigit()
    }

    private fun buildList() {
        val sorted = if (type == "album") {
            tracks.sortedWith(
                compareBy<Track> { it.trackNo }.thenBy { it.title.lowercase() }
            )
        } else {
            tracks.sortedWith(
                compareBy<Track> { if (isRu(it)) 1 else 0 }
                    .thenBy { if (startsWithDigit(it.title)) 0 else 1 }
                    .thenBy { it.title.lowercase() }
            )
        }
        tracks.clear()
        tracks.addAll(sorted)

        if (tracks.isEmpty()) {
            emptyText.visibility = View.VISIBLE
            trackList.visibility = View.GONE
        } else {
            emptyText.visibility = View.GONE
            trackList.visibility = View.VISIBLE
        }

        val inflater = LayoutInflater.from(this)
        val adapter = object : ArrayAdapter<Track>(this, R.layout.item_track, tracks) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = convertView ?: inflater.inflate(R.layout.item_track, parent, false)
                val t = tracks[position]
                val t1 = v.findViewById<TextView>(R.id.text1)
                t1.text = t.title
                val count = prefs.getInt("play_${t.uri}", 0)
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
                v.findViewById<ImageView>(R.id.selCheck).visibility = View.GONE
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
