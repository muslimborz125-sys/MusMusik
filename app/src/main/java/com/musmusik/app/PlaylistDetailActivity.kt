package com.musmusik.app

import android.content.ContentUris
import android.content.Intent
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
import android.widget.ImageView
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class PlaylistDetailActivity : AppCompatActivity() {

    private data class MediaRow(
        val title: String,
        val artist: String,
        val duration: Long,
        val albumId: Long
    )

    private data class Entry(
        val uri: String,
        val title: String,
        val artist: String,
        val duration: Long,
        val albumId: Long,
        val available: Boolean
    )

    private val entries = mutableListOf<Entry>()
    private val coverCache = HashMap<Long, Bitmap?>()
    private var playlistName = ""

    private lateinit var listView: ListView
    private lateinit var emptyText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_playlist_detail)

        playlistName = intent.getStringExtra("playlist_name") ?: ""
        findViewById<TextView>(R.id.playlistTitle).text = playlistName
        listView = findViewById(R.id.playlistList)
        emptyText = findViewById(R.id.emptyText)

        findViewById<Button>(R.id.btnAddTracks).setOnClickListener {
            val i = Intent(this, LibraryActivity::class.java)
            i.putExtra("add_to_playlist", playlistName)
            startActivity(i)
        }

        listView.setOnItemClickListener { _, _, position, _ ->
            val entry = entries.getOrNull(position) ?: return@setOnItemClickListener
            if (!entry.available) return@setOnItemClickListener
            val uris = ArrayList(entries.filter { it.available }.map { it.uri })
            val index = uris.indexOf(entry.uri)
            PlayerEngine.setQueue(uris, index)
            PlayerEngine.playAt(index)
        }

        listView.setOnItemLongClickListener { _, _, position, _ ->
            val entry = entries.getOrNull(position) ?: return@setOnItemLongClickListener false
            AlertDialog.Builder(this)
                .setTitle(entry.title)
                .setItems(arrayOf("Убрать из плейлиста", "Отмена")) { _, which ->
                    if (which == 0) {
                        PlaylistStore.removeTrack(this, playlistName, entry.uri)
                        loadPlaylist()
                        Toast.makeText(this, "Убрано из «$playlistName»", Toast.LENGTH_SHORT).show()
                    }
                }
                .show()
            true
        }
    }

    override fun onResume() {
        super.onResume()
        loadPlaylist()
    }

    private fun loadPlaylist() {
        entries.clear()
        val byUri = HashMap<String, MediaRow>()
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
            null
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val uri = Uri.withAppendedPath(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    id.toString()
                )
                byUri[uri.toString()] = MediaRow(
                    title = c.getString(1) ?: "Без названия",
                    artist = c.getString(2) ?: "Неизвестный исполнитель",
                    duration = c.getLong(3),
                    albumId = c.getLong(4)
                )
            }
        }

        val uris = PlaylistStore.tracks(this, playlistName)
        for (uri in uris) {
            val row = byUri[uri]
            if (row != null) {
                entries.add(Entry(uri, row.title, row.artist, row.duration, row.albumId, true))
            } else {
                entries.add(Entry(uri, "Трек недоступен", "", 0, 0, false))
            }
        }

        if (entries.isEmpty()) {
            emptyText.visibility = View.VISIBLE
            listView.visibility = View.GONE
        } else {
            emptyText.visibility = View.GONE
            listView.visibility = View.VISIBLE
        }

        val inflater = LayoutInflater.from(this)
        val adapter = object : ArrayAdapter<Entry>(this, R.layout.item_track, entries) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = convertView
                    ?: inflater.inflate(R.layout.item_track, parent, false)
                val e = entries[position]
                v.findViewById<TextView>(R.id.text1).text = e.title
                v.findViewById<TextView>(R.id.text2).text =
                    if (e.available) "${e.artist} · ${formatDuration(e.duration)}"
                    else "файл не найден"
                val art = v.findViewById<ImageView>(R.id.albumArt)
                if (e.available) {
                    val cover = loadCover(e.albumId)
                    if (cover != null) art.setImageBitmap(cover) else art.setImageDrawable(null)
                } else {
                    art.setImageDrawable(null)
                }
                val fav = v.findViewById<ImageView>(R.id.favIcon)
                fav.setImageDrawable(null)
                return v
            }
        }
        listView.adapter = adapter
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
