package com.musmusik.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.provider.OpenableColumns

object PlayerEngine {

    private var appContext: Context? = null

    private val queue = mutableListOf<String>()
    private val queueTitles = mutableListOf<String>()
    private val originalQueue = mutableListOf<String>()
    private val originalTitles = mutableListOf<String>()
    var queuePos = -1
        private set

    const val REPEAT_OFF = 0
    const val REPEAT_QUEUE = 1
    const val REPEAT_ONE = 2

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

    private val listeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()

    fun addListener(listener: () -> Unit) {
        if (!listeners.contains(listener)) listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    private fun notifyUpdated() {
        for (listener in listeners) {
            try {
                listener()
            } catch (e: Exception) {
                Log.w("PlayerEngine", "Playback listener failed", e)
            }
        }
    }

    fun init(context: Context) {
        if (appContext == null) appContext = context.applicationContext
        MetadataStore.init(context)
    }

    private val imageWorker = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var coverWork: java.util.concurrent.Future<*>? = null
    private var mediaGeneration = 0L
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    // Owned by playback, so closing the player or preview cannot cancel a timer.
    var sleepDeadline = 0L
        private set
    private val sleepAction = Runnable {
        sleepDeadline = 0L
        if (isPlaying()) pause() else notifyUpdated()
    }

    fun setSleepTimer(minutes: Int) {
        mainHandler.removeCallbacks(sleepAction)
        val delay = minutes.coerceIn(0, 60) * 60000L
        sleepDeadline = if (delay > 0) android.os.SystemClock.elapsedRealtime() + delay else 0L
        if (delay > 0) mainHandler.postDelayed(sleepAction, delay)
    }

    fun onMetadataUpdated(uri: String) {
        if (uri.isBlank()) return
        mainHandler.post {
            val current = currentUri() ?: return@post
            if (current != uri) return@post
            val meta = MetadataStore.get(uri) ?: return@post
            var changed = false
            if (meta.title.isNotBlank() && meta.title != title) {
                title = meta.title
                changed = true
            }
            if (meta.artist.isNotBlank() && meta.artist != artist) {
                artist = meta.artist
                changed = true
            }
            val metaCover = MetadataStore.cover(uri)
            if (metaCover != null) {
                cover = metaCover
                changed = true
            }
            if (!changed) return@post
            if (queuePos >= 0 && queuePos < queueTitles.size) queueTitles[queuePos] = title
            val original = originalQueue.indexOf(uri)
            if (original in originalTitles.indices) originalTitles[original] = title
            prefs()?.edit()?.putString("last_title", title)?.apply()
            notifyUpdated()
        }
    }

    private fun prefs() =
        appContext?.getSharedPreferences("musmusik", Context.MODE_PRIVATE)

    fun isPlaying() = try { player?.isPlaying == true } catch (e: Exception) { false }
    fun position(): Int = try { player?.currentPosition ?: 0 } catch (e: Exception) { 0 }
    fun duration(): Int = try { player?.duration ?: 0 } catch (e: Exception) { 0 }
    fun audioSessionId(): Int = try { player?.audioSessionId ?: 0 } catch (e: Exception) { 0 }

    fun queueSnapshot(): List<String> = queue.toList()
    fun queueTitleAt(index: Int): String =
        queueTitles.getOrNull(index) ?: "Трек ${index + 1}"
    fun queueSize(): Int = queue.size
    fun currentUri(): String? = queue.getOrNull(queuePos)

    fun repeatMode(): Int = prefs()?.getInt("repeat_mode", REPEAT_OFF) ?: REPEAT_OFF

    fun cycleRepeat(): Int {
        val next = (repeatMode() + 1) % 3
        prefs()?.edit()?.putInt("repeat_mode", next)?.apply()
        notifyUpdated()
        return next
    }

    fun isShuffled(): Boolean = prefs()?.getBoolean("shuffle", false) ?: false

    fun toggleShuffle() {
        val p = prefs() ?: return
        if (queue.size < 2) {
            p.edit().putBoolean("shuffle", !isShuffled()).apply()
            notifyUpdated()
            return
        }
        if (!isShuffled()) {
            originalQueue.clear()
            originalQueue.addAll(queue)
            originalTitles.clear()
            originalTitles.addAll(queueTitles)
            val curPos = queuePos
            val currentUri = queue.getOrNull(curPos)
            val currentTitle = queueTitles.getOrNull(curPos)
            val order = queue.indices.filter { it != curPos }.shuffled()
            val othersU = order.map { queue[it] }
            val othersT = order.map { queueTitleAt(it) }
            queue.clear()
            queueTitles.clear()
            if (currentUri != null) { queue.add(currentUri); queueTitles.add(currentTitle ?: "Текущий трек") }
            queue.addAll(othersU)
            queueTitles.addAll(othersT)
            queuePos = if (currentUri != null) 0 else -1
            p.edit().putBoolean("shuffle", true).apply()
        } else {
            val currentUri = queue.getOrNull(queuePos)
            queue.clear()
            queue.addAll(originalQueue)
            queueTitles.clear()
            queueTitles.addAll(originalTitles)
            queuePos = currentUri?.let { queue.indexOf(it) } ?: -1
            p.edit().putBoolean("shuffle", false).apply()
        }
        notifyUpdated()
    }

    fun setQueue(uris: List<String>, startIndex: Int) {
        setQueue(uris, null, startIndex)
    }

    fun setQueue(uris: List<String>, titles: List<String>?, startIndex: Int) {
        queue.clear()
        queue.addAll(uris)
        queueTitles.clear()
        queueTitles.addAll(uris.indices.map { titles?.getOrNull(it) ?: "Трек ${it + 1}" })
        originalQueue.clear()
        originalQueue.addAll(uris)
        originalTitles.clear()
        originalTitles.addAll(queueTitles)
        queuePos = if (uris.isEmpty()) -1 else startIndex.coerceIn(0, uris.size - 1)
        if (isShuffled() && queue.size > 1) {
            val cur = queuePos
            val currentUri = queue[cur]
            val currentTitle = queueTitles.getOrNull(cur)
            val order = queue.indices.filter { it != cur }.shuffled()
            val othersU = order.map { queue[it] }
            val othersT = order.map { queueTitleAt(it) }
            queue.clear()
            queueTitles.clear()
            queue.add(currentUri)
            queueTitles.add(currentTitle ?: "Текущий трек")
            queue.addAll(othersU)
            queueTitles.addAll(othersT)
            queuePos = 0
        }
        notifyUpdated()
    }

    fun addToQueueEnd(uri: String, name: String) {
        if (queuePos < 0) {
            queue.add(uri); queueTitles.add(name); queuePos = 0
        } else {
            queue.add(uri); queueTitles.add(name)
        }
        notifyUpdated()
    }

    fun insertAfterCurrent(uri: String, name: String) {
        if (queuePos < 0) {
            queue.add(uri); queueTitles.add(name); queuePos = 0
        } else {
            queue.add(queuePos + 1, uri)
            queueTitles.add(queuePos + 1, name)
        }
        notifyUpdated()
    }

    fun removeFromQueue(index: Int) {
        if (index < 0 || index >= queue.size) return
        val wasCurrent = index == queuePos
        queue.removeAt(index)
        if (index < queueTitles.size) queueTitles.removeAt(index)
        originalQueue.clear()
        originalQueue.addAll(queue)
        originalTitles.clear()
        originalTitles.addAll(queueTitles)
        if (wasCurrent) {
            if (queue.isEmpty()) {
                stop()
            } else {
                if (queuePos >= queue.size) queuePos = queue.size - 1
                playAt(queuePos)
            }
        } else if (index < queuePos) {
            queuePos--
        }
        notifyUpdated()
    }

    fun playAt(index: Int) {
        if (index < 0 || index >= queue.size) return
        queuePos = index
        play(Uri.parse(queue[index]), 0)
    }

    fun canAdvance(): Boolean = queuePos in queue.indices &&
        (queuePos < queue.lastIndex || repeatMode() == REPEAT_QUEUE)

    fun isFavorite(): Boolean = currentUri()?.let { prefs()?.getBoolean("fav_$it", false) } == true

    fun toggleFavorite() {
        val uri = currentUri() ?: return
        val editor = prefs()?.edit() ?: return
        val selected = !isFavorite()
        editor.putBoolean("fav_$uri", selected)
        if (selected) editor.putLong("favtime_$uri", System.currentTimeMillis())
        else editor.remove("favtime_$uri")
        editor.apply()
        notifyUpdated()
    }

    fun playNext(): Boolean {
        if (queue.isEmpty() || queuePos < 0) return false
        if (queuePos < queue.size - 1) {
            playAt(queuePos + 1)
            return true
        }
        if (repeatMode() == REPEAT_QUEUE) {
            playAt(0)
            return true
        }
        return false
    }

    fun playPrev(): Boolean {
        if (queue.isEmpty() || queuePos < 0) return false
        if (queuePos > 0) {
            playAt(queuePos - 1)
            return true
        }
        if (repeatMode() == REPEAT_QUEUE) {
            playAt(queue.size - 1)
            return true
        }
        seekTo(0)
        return true
    }

    fun play(uri: Uri, startAt: Int = 0) {
        val context = appContext ?: return
        release()
        finished = false
        val prefs = context.getSharedPreferences("musmusik", Context.MODE_PRIVATE)
        prefs.edit()
            .putInt("play_$uri", prefs.getInt("play_$uri", 0) + 1)
            .putString("last_uri", uri.toString())
            .putInt("last_pos", startAt)
            .putBoolean("last_dismissed", false)
            .apply()
        val uriStr = uri.toString()
        val meta = MetadataStore.get(uriStr)
        val metaTitle = meta?.title?.takeIf { it.isNotBlank() }
        val metaArtist = meta?.artist?.takeIf { it.isNotBlank() }
        val metaCover = MetadataStore.cover(uriStr)
        var artwork: ByteArray? = null
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val t = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            val a = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            cover = metaCover
            if (metaCover == null) artwork = retriever.embeddedPicture
            title = metaTitle
                ?: FileNameParser.cleanDisplayTitle(t.orEmpty()).takeIf { it.isNotBlank() }
                ?: cleanFileName(getFileName(uri))
            artist = metaArtist
                ?: FileNameParser.sanitize(a.orEmpty()).takeIf { it.isNotBlank() }
            if (queuePos >= 0 && queuePos < queueTitles.size) {
                queueTitles[queuePos] = title
                val original = originalQueue.indexOf(uriStr)
                if (original in originalTitles.indices) originalTitles[original] = title
            }
            prefs.edit().putString("last_title", title).apply()
        } catch (e: Exception) {
            cover = metaCover
            title = metaTitle ?: cleanFileName(getFileName(uri))
            artist = metaArtist
        } finally {
            try {
                retriever.release()
            } catch (e: Exception) {
                Log.w("PlayerEngine", "Metadata retriever release failed", e)
            }
        }
        try {
            val p = MediaPlayer()
            player = p
            p.setAudioAttributes(
                android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            p.setDataSource(context, uri)
            p.setOnCompletionListener {
                val size = queue.size
                if (size == 0 || queuePos !in 0 until size) {
                    finished = true
                    notifyUpdated()
                    return@setOnCompletionListener
                }
                when (repeatMode()) {
                    REPEAT_ONE -> playAt(queuePos)
                    REPEAT_QUEUE -> {
                        queuePos = (queuePos + 1) % size
                        playAt(queuePos)
                    }
                    else -> {
                        if (queuePos < size - 1) {
                            playAt(queuePos + 1)
                        } else {
                            finished = true
                            notifyUpdated()
                        }
                    }
                }
            }
            p.prepare()
            isPrepared = true
            if (startAt > 0) p.seekTo(startAt)
            p.start()
            PlaybackService.startFor(context)
            artwork?.let { data ->
                val request = mediaGeneration
                coverWork = imageWorker.submit {
                    val decoded = runCatching { decodeCover(data) }.getOrNull()
                    if (decoded != null) mainHandler.post {
                        if (mediaGeneration == request && isPrepared && cover == null) {
                            cover = decoded
                            notifyUpdated()
                        }
                    }
                }
            }
        } catch (e: Exception) {
            release()
            title = "Ошибка: ${e.message}"
            artist = null
            cover = null
        }
        notifyUpdated()
    }

    fun pause() {
        try {
            player?.pause()
            if (isPrepared) prefs()?.edit()?.putInt("last_pos", position())?.apply()
        } catch (e: Exception) {
            Log.w("PlayerEngine", "Pause failed", e)
        }
        notifyUpdated()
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
        } catch (e: Exception) {
            Log.w("PlayerEngine", "Resume failed", e)
        }
        notifyUpdated()
    }

    fun seekTo(pos: Int) {
        try {
            player?.seekTo(pos)
        } catch (e: Exception) {
            Log.w("PlayerEngine", "Seek failed", e)
        }
        notifyUpdated()
    }

    fun stop() {
        setSleepTimer(0)
        val context = appContext ?: return
        if (isPrepared) prefs()?.edit()?.putInt("last_pos", position())?.apply()
        release()
        title = ""
        artist = null
        cover = null
        queue.clear()
        queueTitles.clear()
        originalQueue.clear()
        originalTitles.clear()
        queuePos = -1
        PlaybackService.stopFor(context)
        notifyUpdated()
    }

    private fun release() {
        mediaGeneration++
        coverWork?.cancel(false)
        coverWork = null
        try {
            player?.release()
        } catch (e: Exception) {
            Log.w("PlayerEngine", "Player release failed", e)
        }
        player = null
        isPrepared = false
    }

    private fun decodeCover(bytes: ByteArray): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (options.outWidth < 1 || options.outHeight < 1) return null
        options.inJustDecodeBounds = false
        options.inSampleSize = 1
        val longest = maxOf(options.outWidth, options.outHeight)
        while (longest / options.inSampleSize >= 1200) options.inSampleSize *= 2
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        val w = bitmap.width
        val h = bitmap.height
        val ratio = 512f / maxOf(w, h)
        if (ratio >= 1f) return bitmap
        return Bitmap.createScaledBitmap(bitmap, (w * ratio).toInt().coerceAtLeast(1), (h * ratio).toInt().coerceAtLeast(1), true)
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
