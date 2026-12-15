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
        val available: Boolean
    )

    private val entries = mutableListOf<Entry>()
    private val coverCache = HashMap<Long, Bitmap?>()
    private var type = ""
    private var playlistName = ""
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
        playlistName = intent.getStringExtra("playlist_name") ?: ""

        findViewById<TextView>(R.id.sectionTitle).text = intent.getStringExtra("title") ?: ""
        findViewById<TextView>(R.id.sectionSub1).text = intent.getStringExtra("sub1") ?: ""
        findViewById<TextView>(R.id.sectionSub2).text = intent.getStringExtra("sub2") ?: ""

        trackList = findViewById(R.id.sectionList)
        emptyText = findViewById(R.id.sectionEmpty)
        nowPlayingBar = findViewById(R.id.nowPlayingBar)
        nowPlayingText = findViewById(R.id.nowPlayingText)
        nowPlayingCover = findViewById(R.id.nowPlayingCover)
        barPlay = findViewById(R.id.barPlay)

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
            val avail = entries.filter
