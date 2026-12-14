package com.musmusik.app

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class PlaylistActivity : AppCompatActivity() {

    private val names = mutableListOf<String>()

    private lateinit var listView: ListView
    private lateinit var emptyText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_playlists)

        listView = findViewById(R.id.playlistList)
        emptyText = findViewById(R.id.emptyText)

        findViewById<Button>(R.id.btnCreate).setOnClickListener {
            askName("Название плейлиста", "") { name ->
                PlaylistStore.create(this, name)
                refresh()
            }
        }

        listView.setOnItemClickListener { _, _, position, _ ->
            val name = names.getOrNull(position) ?: return@setOnItemClickListener
            val i = Intent(this, PlaylistDetailActivity::class.java)
            i.putExtra("playlist_name", name)
            startActivity(i)
        }

        listView.setOnItemLongClickListener { _, _, position, _ ->
            val name = names.getOrNull(position) ?: return@setOnItemLongClickListener false
            AlertDialog.Builder(this)
                .setTitle(name)
                .setItems(arrayOf("Переименовать", "Удалить", "Отмена")) { _, which ->
                    when (which) {
                        0 -> askName("Новое название", name) { newName ->
                            PlaylistStore.rename(this, name, newName)
                            refresh()
                        }
                        1 -> AlertDialog.Builder(this)
                            .setTitle("Удалить «$name»?")
                            .setPositiveButton("Удалить") { _, _ ->
                                PlaylistStore.delete(this, name)
                                refresh()
                            }
                            .setNegativeButton("Отмена", null)
                            .show()
                    }
                }
                .show()
            true
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        names.clear()
        names.addAll(PlaylistStore.names(this))

        if (names.isEmpty()) {
            emptyText.visibility = View.VISIBLE
            listView.visibility = View.GONE
        } else {
            emptyText.visibility = View.GONE
            listView.visibility = View.VISIBLE
        }

        val adapter = object : ArrayAdapter<String>(
            this,
            android.R.layout.simple_list_item_2,
            names
        ) {
            override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup): View {
                val v = convertView
                    ?: layoutInflater.inflate(android.R.layout.simple_list_item_2, parent, false)
                val text1 = v.findViewById<TextView>(android.R.id.text1)
                val text2 = v.findViewById<TextView>(android.R.id.text2)
                text1.setTextColor(0xFFE0E0E0.toInt())
                text2.setTextColor(0xFF8E8E93.toInt())
                val name = names[position]
                text1.text = name
                val c = PlaylistStore.count(context, name)
                text2.text = if (c == 0) "пусто" else "треков: $c"
                return v
            }
        }
        listView.adapter = adapter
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
            .show()
    }
}
