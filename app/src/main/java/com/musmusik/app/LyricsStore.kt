package com.musmusik.app

import android.util.Log

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * Local persistent cache for lyrics fetched from LRCLIB. Keeping the text
 * locally lets us re-detect the language instantly without another network
 * request and satisfies the offline-first library behaviour.
 */
object LyricsStore {

    private const val FILE_NAME = "lyrics_cache.json"
    private const val MAX_ENTRIES = 5000
    private const val MAX_LYRICS_CHARS = 16000

    private val lock = Any()
    private val map = HashMap<String, String>()
    private var appContext: Context? = null
    private var loaded = false
    private var dirty = false

    fun init(context: Context) {
        if (appContext == null) appContext = context.applicationContext
        ensureLoaded()
    }

    private fun ensureLoaded() {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            val ctx = appContext
            if (ctx != null) {
                try {
                    val f = File(ctx.filesDir, FILE_NAME)
                    if (f.exists()) {
                        val root = JSONObject(f.readText())
                        val keys = root.keys()
                        while (keys.hasNext()) {
                            val key = keys.next()
                            val value = root.optString(key)
                            if (value.isNotBlank()) map[key] = value
                        }
                    }
                } catch (e: Exception) {
                    Log.w("LyricsStore", "Failed to load cached lyrics", e)
                }
            }
            loaded = true
        }
    }

    private fun key(artist: String, title: String): String =
        artist.trim().lowercase() + "|" + title.trim().lowercase()

    fun get(artist: String, title: String): String? {
        if (artist.isBlank() || title.isBlank()) return null
        initIfNeeded()
        return synchronized(lock) { map[key(artist, title)] }
    }

    fun put(artist: String, title: String, lyrics: String) {
        if (artist.isBlank() || title.isBlank() || lyrics.isBlank()) return
        initIfNeeded()
        val k = key(artist, title)
        synchronized(lock) {
            if (!map.containsKey(k) && map.size >= MAX_ENTRIES) return
            map[k] = lyrics.take(MAX_LYRICS_CHARS)
            dirty = true
        }
    }

    fun flush() {
        initIfNeeded()
        synchronized(lock) {
            if (!dirty) return
            val ctx = appContext ?: return
            try {
                val root = JSONObject()
                for ((k, v) in map) root.put(k, v)
                val target = File(ctx.filesDir, FILE_NAME)
                val tmp = File(ctx.filesDir, "$FILE_NAME.tmp")
                tmp.writeText(root.toString())
                if (!tmp.renameTo(target)) {
                    target.writeText(root.toString())
                    tmp.delete()
                }
                dirty = false
            } catch (e: Exception) {
                Log.w("LyricsStore", "Failed to persist lyrics cache", e)
            }
        }
    }

    private fun initIfNeeded() {
        if (!loaded) ensureLoaded()
    }
}
