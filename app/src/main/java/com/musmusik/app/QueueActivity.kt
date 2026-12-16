package com.musmusik.app

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class QueueActivity : AppCompatActivity() {

    private lateinit var listView: ListView
    private lateinit var emptyText: TextView

    private val engineListener: () -> Unit = { runOnUiThread { refresh() } }

    private val refreshHandler = Handler(Looper.getMainLooper())
    private var refreshScheduled = false

    private val metadataListener: (MetadataScanner.Progress) -> Unit = { p ->
        if (p.done > 0) {
            runOnUiThread {
                if (!refreshScheduled && !isFinishing) {
                    refreshScheduled = true
                    refreshHandler.postDelayed({
                        refreshScheduled = false
                        if (!isFinishing && !isDestroyed) refresh()
                    }, 1200)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_queue)

        listView = findViewById(R.id.queueList)
        emptyText = findViewById(R.id.emptyText)

        listView.setOnItemClickListener { _, _, position, _ ->
            PlayerEngine.playAt(position)
            refresh()
        }

        listView.setOnItemLongClickListener { _, _, position, _ ->
            AlertDialog.Builder(this)
                .setTitle("Убрать из очереди?")
                .setPositiveButton("Убрать") { _, _ ->
                    PlayerEngine.removeFromQueue(position)
                    refresh()
                    Toast.makeText(this, "Убрано из очереди", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Отмена", null)
                .show()
            true
        }
    }

    override fun onResume() {
        super.onResume()
        PlayerEngine.addListener(engineListener)
        MetadataScanner.addListener(metadataListener)
        refresh()
    }

    override fun onPause() {
        super.onPause()
        PlayerEngine.removeListener(engineListener)
        MetadataScanner.removeListener(metadataListener)
    }

    private fun refresh() {
        val q = PlayerEngine.queueSnapshot()
        val pos = PlayerEngine.queuePos
        if (q.isEmpty()) {
            emptyText.visibility = View.VISIBLE
            listView.visibility = View.GONE
            return
        }
        emptyText.visibility = View.GONE
        listView.visibility = View.VISIBLE
        val inflater = LayoutInflater.from(this)
        listView.adapter = object : ArrayAdapter<String>(
            this,
            R.layout.item_queue_track,
            q
        ) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = convertView
                    ?: inflater.inflate(R.layout.item_queue_track, parent, false)
                val t1 = v.findViewById<TextView>(R.id.text1)
                val t2 = v.findViewById<TextView>(R.id.text2)
                if (position == pos) {
                    t1.setTextColor(0xFFB388FF.toInt())
                    t2.setTextColor(0xFFB388FF.toInt())
                } else {
                    t1.setTextColor(0xFFE0E0E0.toInt())
                    t2.setTextColor(0xFF8E8E93.toInt())
                }
                val meta = MetadataStore.get(q[position])
                t1.text = meta?.title?.takeIf { it.isNotBlank() }
                    ?: PlayerEngine.queueTitleAt(position)
                t2.text = meta?.artist?.takeIf { it.isNotBlank() } ?: "${position + 1}"
                return v
            }
        }
    }
}
