package com.musmusik.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.provider.OpenableColumns

object PlayerEngine {

    private var appContext: Context? = null

    private val queue = mutableListOf<String>()
    var queuePos = -1
        private set

    var player: MediaPlayer? = null
        private set
    var isPrepared = false
        private set
    var finished = false
        private set
    var title = ""
        private set
    var artist: String? = null
        private set
    var cover: Bitmap? = null
        private set

    var onUpdated: (() -> Unit)? = null

    fun init(context: Context) {
        if (appContext == null) appContext = context.applicationContext
    }

    fun isPlaying() = try { player?.isPlaying == true } catch (e: Exception) { false }
    fun position(): Int = try { player?.currentPosition ?: 0 } catch (e: Exception) { 0 }
    fun duration(): Int = try { player?.duration ?: 0 } catch (e: Exception) { 0 }

    fun setQueue(uris: List<String>, startIndex: Int) {
        queue.clear()
        queue.addAll(uris)
        queuePos = if (uris.isEmpty()) -1 else startIndex.coerceIn(0, uris.size - 1)
    }

    fun playAt(index: Int) {
        if (index < 0 || index >= queue.size) return
        queuePos = index
        play(Uri.parse(queue[index]), 0)
    }

    fun playNext(): Boolean {
        if (queuePos < queue.size - 1) {
            playAt(queuePos + 1)
            return true
        }
        return false
    }

    fun playPrev(): Boolean {
        if (queuePos > 0) {
            playAt(queuePos - 1)
            return true
        }
        return false
    }

    fun play(uri: Uri, startAt: Int = 0) {
        val context = appContext ?: return
        release()
        finished = false
        val prefs = context.getSharedPreferences("musmusik", Context.MODE_PRIVATE)
        prefs.edit().putInt("play_$uri", prefs.getInt("play_$uri", 0) + 1).apply()
        try {
            val r = MediaMetadataRetriever()
            r.setDataSource(context, uri)
            val t = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            val a = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            val art = r.embeddedPicture
            r.release()
            cover = if (art != null) scale(BitmapFactory.decodeByteArray(art, 0, art.size)) else null
            title = t ?: cleanFileName(getFileName(uri))
            artist = a
        } catch (e: Exception) {
            cover = null
            title = cleanFileName(getFileName(uri))
            artist = null
        }
        try {
            val p = MediaPlayer()
            p.setAudioAttributes(
                android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            p.setDataSource(context, uri)
            p.setOnCompletionListener {
                if (queuePos < queue.size - 1) {
                    queuePos++
                    play(Uri.parse(queue[queuePos]), 0)
                } else {
                    finished = true
                    onUpdated?.invoke()
                }
            }
            p.prepare()
            isPrepared = true
            if (startAt > 0) p.seekTo(startAt)
            p.start()
            player = p
            PlaybackService.startFor(context)
        } catch (e: Exception) {
            isPrepared = false
            player = null
            title = "Ошибка: ${e.message}"
            artist = null
            cover = null
        }
        onUpdated?.invoke()
    }

    fun pause() {
        try { player?.pause() } catch (e: Exception) {}
        onUpdated?.invoke()
    }

    fun resume() {
        try {
            if (player != null && isPrepared) {
                if (finished) {
                    player?.seekTo(0)
                    finished = false
                }
                player?.start()
            }
        } catch (e: Exception) {}
        onUpdated?.invoke()
    }

    fun seekTo(pos: Int) {
        try { player?.seekTo(pos) } catch (e: Exception) {}
        onUpdated?.invoke()
    }

    fun stop() {
        val context = appContext ?: return
        release()
        title = ""
        artist = null
        cover = null
        queue.clear()
        queuePos = -1
        PlaybackService.stopFor(context)
        onUpdated?.invoke()
    }

    private fun release() {
        try { player?.release() } catch (e: Exception) {}
        player = null
        isPrepared = false
    }

    private fun scale(bitmap: Bitmap?): Bitmap? {
        if (bitmap == null) return null
        val w = bitmap.width
        val h = bitmap.height
        val ratio = 512f / maxOf(w, h)
        if (ratio >= 1f) return bitmap
        return Bitmap.createScaledBitmap(bitmap, (w * ratio).toInt(), (h * ratio).toInt(), true)
    }

    private fun getFileName(uri: Uri): String {
        return try {
            appContext?.contentResolver?.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && nameIndex >= 0) cursor.getString(nameIndex) else null
            } ?: ""
        } catch (e: Exception) {
            ""
        }
    }

    private fun cleanFileName(fileName: String): String {
        var name = fileName.substringBeforeLast(".")
        name = name.replace('_', ' ')
        val regex = Regex("^\\s*\\(([^)]*)\\)\\s*(.+?)(?:\\s*[-–—]\\s*(.+))?$")
        val match = regex.find(name)
        if (match != null) {
            val middle = match.groupValues[2].trim()
            val after = match.groupValues[3].trim()
            return if (after.isNotEmpty()) "$middle — $after" else middle
        }
        val dashMatch = Regex("^(.+?)\\s*[-–—]\\s*(.+)$").find(name)
        if (dashMatch != null) {
            return "${dashMatch.groupValues[1].trim()} — ${dashMatch.groupValues[2].trim()}"
        }
        return name.trim()
    }
}
