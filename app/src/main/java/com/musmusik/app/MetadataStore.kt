package com.musmusik.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Permanent on-device metadata cache. Everything recognized (offline or online)
 * is stored in filesDir/track_metadata.json and covers in filesDir/covers so
 * the library stays fully populated without an internet connection.
 *
 * All writes are persisted atomically and failures are logged instead of being
 * swallowed silently.
 */
object MetadataStore {

    private const val TAG = "MetadataStore"
    const val FILE_NAME = "track_metadata.json"
    const val COVERS_DIR = "covers"
    const val COVER_MAX_SIZE = 320
    /** v4: per-field confidence/status model, grounded year/album/language logic. */
    const val PIPELINE_VERSION = 4

    private val lock = Any()
    private val map = HashMap<String, TrackMeta>()
    private val coverCache = HashMap<String, Bitmap?>()
    private var appContext: Context? = null
    private var loaded = false
    private var dirty = false

    @Volatile
    var revision: Long = 0L
        private set

    fun init(context: Context) {
        if (appContext == null) appContext = context.applicationContext
        ensureLoaded()
    }

    private fun ensureLoaded() {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            val ctx = appContext ?: return
            try {
                val f = File(ctx.filesDir, FILE_NAME)
                if (f.exists()) {
                    val root = JSONObject(f.readText())
                    val keys = root.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        val o = root.optJSONObject(key) ?: continue
                        try {
                            map[key] = parseStored(key, o)
                        } catch (e: Exception) {
                            Log.e(TAG, "Skipping corrupted metadata entry for $key", e)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load metadata cache", e)
                // Preserve the unreadable file for diagnostics instead of losing it
                // silently when the next successful save overwrites it.
                try {
                    val f = File(ctx.filesDir, FILE_NAME)
                    if (f.exists()) {
                        val backup = File(ctx.filesDir, "$FILE_NAME.corrupt")
                        if (!backup.exists()) f.copyTo(backup)
                    }
                } catch (copyError: Exception) {
                    Log.e(TAG, "Failed to back up corrupted metadata cache", copyError)
                }
            }
            loaded = true
        }
    }

    private fun parseStored(uri: String, o: JSONObject): TrackMeta {
        val source = o.optString("source")
        val manual = o.optBoolean("isManuallyEdited", false)
        fun legacyInfo(valuePresent: Boolean): FieldInfo = when {
            !valuePresent -> FieldInfo.unknown()
            manual -> FieldInfo.manual()
            else -> FieldInfo(
                source = source,
                confidence = 0.5,
                status = FieldStatus.NEEDS_REVIEW,
                note = "legacy_migration"
            )
        }
        val title = o.optString("title")
        val artist = o.optString("artist")
        val album = o.optString("album")
        val year = o.optInt("year")
        val genre = o.optString("genre")
        val language = o.optString("language")
        val genres = parseStrings(o.optJSONArray("genres"))
            .ifEmpty { if (genre.isNotBlank()) listOf(genre) else emptyList() }
        val languages = parseStrings(o.optJSONArray("languages"))
            .ifEmpty { if (language.isNotBlank() && language != LanguageDetector.UNKNOWN) listOf(language) else emptyList() }
        val verified = if (o.has("verified")) {
            o.optBoolean("verified", false)
        } else {
            source.isNotBlank() || o.optLong("updatedAt") > 0L
        }
        return TrackMeta(
            title = title,
            artist = artist,
            album = album,
            year = year,
            genre = genre,
            language = language,
            coverPath = o.optString("coverPath"),
            source = source,
            mbid = o.optString("mbid"),
            updatedAt = o.optLong("updatedAt"),
            isManuallyEdited = manual,
            verified = verified,
            pipelineVersion = o.optInt("pipelineVersion", 0),
            genres = genres,
            languages = languages,
            originalYear = o.optInt("originalYear", 0),
            editionYear = o.optInt("editionYear", 0),
            releaseType = ReleaseType.fromRaw(o.optString("releaseType")),
            titleInfo = parseInfo(o.optJSONObject("titleInfo")) ?: legacyInfo(title.isNotBlank()),
            artistInfo = parseInfo(o.optJSONObject("artistInfo")) ?: legacyInfo(artist.isNotBlank()),
            albumInfo = parseInfo(o.optJSONObject("albumInfo")) ?: legacyInfo(album.isNotBlank()),
            genreInfo = parseInfo(o.optJSONObject("genreInfo")) ?: legacyInfo(genre.isNotBlank()),
            yearInfo = parseInfo(o.optJSONObject("yearInfo")) ?: legacyInfo(year > 0),
            languageInfo = parseInfo(o.optJSONObject("languageInfo")) ?: legacyInfo(
                language.isNotBlank() && language != LanguageDetector.UNKNOWN
            ),
            needsRetry = o.optBoolean("needsRetry", false),
            sourceModifiedAt = o.optLong("sourceModifiedAt", 0L),
            sourceSize = o.optLong("sourceSize", 0L)
        )
    }

    private fun parseInfo(o: JSONObject?): FieldInfo? {
        if (o == null) return null
        val status = FieldStatus.fromRaw(o.optString("status"))
        val confidence = o.optDouble("confidence", 0.0).let { if (it.isNaN()) 0.0 else it }
        return FieldInfo(
            source = o.optString("source"),
            confidence = confidence.coerceIn(0.0, 1.0),
            status = status,
            note = o.optString("note")
        )
    }

    private fun parseStrings(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val s = arr.optString(i).trim()
            if (s.isNotBlank()) out.add(s)
        }
        return out
    }

    private fun infoToJson(info: FieldInfo): JSONObject = JSONObject().apply {
        put("source", info.source)
        put("confidence", info.confidence)
        put("status", info.status.value)
        put("note", info.note)
    }

    fun get(uri: String): TrackMeta? {
        initIfNeeded()
        synchronized(lock) { return map[uri] }
    }

    fun all(): Map<String, TrackMeta> {
        initIfNeeded()
        synchronized(lock) { return HashMap(map) }
    }

    fun isScanned(uri: String): Boolean {
        initIfNeeded()
        synchronized(lock) { return map.containsKey(uri) }
    }

    fun isManuallyEdited(uri: String): Boolean {
        initIfNeeded()
        synchronized(lock) { return map[uri]?.isManuallyEdited == true }
    }

    fun hasCompleteNativeData(uri: String, path: String = ""): Boolean {
        initIfNeeded()
        synchronized(lock) {
            val meta = map[uri] ?: return false
            return MetadataCompleteness.isComplete(meta, path)
        }
    }

    fun isMetadataComplete(
        uri: String,
        path: String = "",
        meta: TrackMeta? = get(uri)
    ): Boolean {
        if (meta == null) return false
        return MetadataCompleteness.isComplete(meta, path)
    }

    /** Full rebuild: forget every cached card except manually edited tracks. */
    fun clearNonManual() {
        initIfNeeded()
        synchronized(lock) {
            val keys = map.filterValues { !it.isManuallyEdited }.keys.toList()
            if (keys.isEmpty()) return
            for (key in keys) {
                map.remove(key)
                coverCache.remove(key)
            }
            revision++
            saveLocked()
        }
    }

    fun put(uri: String, meta: TrackMeta, save: Boolean = true) {
        initIfNeeded()
        synchronized(lock) {
            map[uri] = meta
            coverCache.remove(uri)
            revision++
            if (save) saveLocked() else dirty = true
        }
    }

    /** Writes all deferred [put] changes to disk. */
    fun flush() {
        initIfNeeded()
        synchronized(lock) {
            if (dirty) saveLocked()
        }
    }

    /** Marks a track as finally processed even if nothing was found online. */
    fun markNotFound(uri: String, save: Boolean = true) {
        put(
            uri,
            TrackMeta(
                source = SOURCE_NONE,
                updatedAt = System.currentTimeMillis(),
                verified = false,
                needsRetry = false,
                pipelineVersion = PIPELINE_VERSION
            ),
            save
        )
    }

    fun remove(uri: String) {
        initIfNeeded()
        synchronized(lock) {
            map.remove(uri)
            coverCache.remove(uri)
            revision++
            saveLocked()
        }
    }

    fun clearAll() {
        initIfNeeded()
        synchronized(lock) {
            map.clear()
            coverCache.clear()
            revision++
            saveLocked()
        }
    }

    private fun initIfNeeded() {
        if (!loaded) ensureLoaded()
    }

    private fun saveLocked() {
        val ctx = appContext ?: return
        try {
            val root = JSONObject()
            for ((uri, m) in map) {
                val o = JSONObject()
                o.put("title", m.title)
                o.put("artist", m.artist)
                o.put("album", m.album)
                o.put("year", m.year)
                o.put("genre", m.genre)
                o.put("language", m.language)
                o.put("coverPath", m.coverPath)
                o.put("source", m.source)
                o.put("mbid", m.mbid)
                o.put("updatedAt", m.updatedAt)
                o.put("isManuallyEdited", m.isManuallyEdited)
                o.put("verified", m.verified)
                o.put("pipelineVersion", m.pipelineVersion)
                o.put("genres", JSONArray(m.genres))
                o.put("languages", JSONArray(m.languages))
                o.put("originalYear", m.originalYear)
                o.put("editionYear", m.editionYear)
                o.put("releaseType", m.releaseType.value)
                o.put("titleInfo", infoToJson(m.titleInfo))
                o.put("artistInfo", infoToJson(m.artistInfo))
                o.put("albumInfo", infoToJson(m.albumInfo))
                o.put("genreInfo", infoToJson(m.genreInfo))
                o.put("yearInfo", infoToJson(m.yearInfo))
                o.put("languageInfo", infoToJson(m.languageInfo))
                o.put("needsRetry", m.needsRetry)
                o.put("sourceModifiedAt", m.sourceModifiedAt)
                o.put("sourceSize", m.sourceSize)
                root.put(uri, o)
            }
            val target = File(ctx.filesDir, FILE_NAME)
            val tmp = File(ctx.filesDir, "$FILE_NAME.tmp")
            val payload = root.toString()
            tmp.writeText(payload)
            if (!tmp.renameTo(target)) {
                target.writeText(payload)
                if (!tmp.delete()) Log.w(TAG, "Could not delete temporary metadata file")
            }
            dirty = false
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save metadata cache; will retry on next flush", e)
            dirty = true
        }
    }

    fun saveCover(context: Context, uri: String, bytes: ByteArray): String {
        return try {
            if (bytes.isEmpty()) return ""
            val dir = File(context.filesDir, COVERS_DIR)
            if (!dir.exists() && !dir.mkdirs()) {
                Log.e(TAG, "Could not create covers directory")
                return ""
            }
            val f = File(dir, md5(uri) + ".img")
            val tmp = File(dir, md5(uri) + ".tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(f)) {
                f.writeBytes(bytes)
                tmp.delete()
            }
            synchronized(lock) { coverCache.remove(uri) }
            f.absolutePath
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save cover for $uri", e)
            ""
        }
    }

    fun hasCover(uri: String): Boolean {
        val m = get(uri) ?: return false
        return m.coverPath.isNotBlank() && File(m.coverPath).exists()
    }

    fun cover(uri: String): Bitmap? {
        initIfNeeded()
        synchronized(lock) {
            if (coverCache.containsKey(uri)) return coverCache[uri]
        }
        val meta = get(uri)
        val path = meta?.coverPath ?: ""
        var bmp: Bitmap? = null
        if (path.isNotBlank()) {
            try {
                val raw = BitmapFactory.decodeFile(path)
                if (raw != null) {
                    val max = maxOf(raw.width, raw.height)
                    bmp = if (max > COVER_MAX_SIZE) {
                        val ratio = COVER_MAX_SIZE.toFloat() / max
                        Bitmap.createScaledBitmap(
                            raw,
                            (raw.width * ratio).toInt().coerceAtLeast(1),
                            (raw.height * ratio).toInt().coerceAtLeast(1),
                            true
                        )
                    } else raw
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to decode cover $path", e)
            }
        }
        synchronized(lock) { coverCache[uri] = bmp }
        return bmp
    }

    private fun md5(s: String): String {
        return try {
            val d = MessageDigest.getInstance("MD5").digest(s.toByteArray())
            d.joinToString("") { "%02x".format(it) }
        } catch (e: Exception) {
            Log.e(TAG, "MD5 unavailable, using hashCode for cover name", e)
            s.hashCode().toString()
        }
    }

    const val SOURCE_ONLINE = "online"
    const val SOURCE_TAGS = "tags"
    const val SOURCE_NONE = "none"
    const val SOURCE_MANUAL = "manual"
}
