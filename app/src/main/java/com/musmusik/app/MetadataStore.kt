package com.musmusik.app

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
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
    /** Public backup shared across reinstalls: Download/MusMusik/musmusik_backup.json */
    const val BACKUP_FILE_NAME = "musmusik_backup.json"
    const val BACKUP_RELATIVE_DIR = "MusMusik"
    /** v5: AcoustID release-scored pipeline, fallback search, local audio analysis. */
    const val PIPELINE_VERSION = 5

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
        // First launch after a reinstall: the private cache is empty, but the
        // public Download/MusMusik backup may still be there.
        restoreFromBackupIfNeeded()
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
        val storedManualFields = parseStrings(o.optJSONArray("manualFields")).toSet()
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
        val coverPath = o.optString("coverPath")
        // Legacy aggregate flag -> per-field locks, so old manual edits keep
        // being protected after the migration.
        val manualFields = storedManualFields.ifEmpty {
            if (manual) {
                ManualFields.nonEmpty(
                    title = title, artist = artist, album = album, year = year,
                    genre = genre, language = language, coverPath = coverPath
                )
            } else emptySet()
        }
        return TrackMeta(
            title = title,
            artist = artist,
            album = album,
            year = year,
            genre = genre,
            language = language,
            coverPath = coverPath,
            source = source,
            mbid = o.optString("mbid"),
            updatedAt = o.optLong("updatedAt"),
            manualFields = manualFields,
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
            bpm = o.optInt("bpm", 0).coerceIn(0, 400),
            musicalKey = o.optString("musicalKey").trim(),
            keyConfidence = o.optDouble("keyConfidence", 0.0).let { if (it.isNaN()) 0.0 else it.coerceIn(0.0, 1.0) },
            energy = o.optDouble("energy", 0.0).let { if (it.isNaN()) 0.0 else it.coerceIn(0.0, 1.0) },
            audioAnalyzedAt = o.optLong("audioAnalyzedAt", 0L),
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

    private fun metaToJson(m: TrackMeta): JSONObject = JSONObject().apply {
        put("title", m.title)
        put("artist", m.artist)
        put("album", m.album)
        put("year", m.year)
        put("genre", m.genre)
        put("language", m.language)
        put("coverPath", m.coverPath)
        put("source", m.source)
        put("mbid", m.mbid)
        put("updatedAt", m.updatedAt)
        // Kept for older app versions reading the same file.
        put("isManuallyEdited", m.isManuallyEdited)
        put("manualFields", JSONArray(m.manualFields.toList()))
        put("verified", m.verified)
        put("pipelineVersion", m.pipelineVersion)
        put("genres", JSONArray(m.genres))
        put("languages", JSONArray(m.languages))
        put("originalYear", m.originalYear)
        put("editionYear", m.editionYear)
        put("releaseType", m.releaseType.value)
        put("titleInfo", infoToJson(m.titleInfo))
        put("artistInfo", infoToJson(m.artistInfo))
        put("albumInfo", infoToJson(m.albumInfo))
        put("genreInfo", infoToJson(m.genreInfo))
        put("yearInfo", infoToJson(m.yearInfo))
        put("languageInfo", infoToJson(m.languageInfo))
        put("needsRetry", m.needsRetry)
        put("bpm", m.bpm)
        put("musicalKey", m.musicalKey)
        put("keyConfidence", m.keyConfidence)
        put("energy", m.energy)
        put("audioAnalyzedAt", m.audioAnalyzedAt)
        put("sourceModifiedAt", m.sourceModifiedAt)
        put("sourceSize", m.sourceSize)
    }

    private fun saveLocked() {
        val ctx = appContext ?: return
        try {
            val root = JSONObject()
            for ((uri, m) in map) {
                root.put(uri, metaToJson(m))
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

    // ---- Public backup: Download/MusMusik/musmusik_backup.json ----

    private fun backupRelativePath(): String =
        Environment.DIRECTORY_DOWNLOADS + "/" + BACKUP_RELATIVE_DIR + "/"

    @Suppress("DEPRECATION")
    private fun legacyBackupFile(): File = File(
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
        "$BACKUP_RELATIVE_DIR/$BACKUP_FILE_NAME"
    )

    /** Existing backup entry in MediaStore.Downloads, if any. */
    private fun backupContentUri(ctx: Context): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        return try {
            ctx.contentResolver.query(
                collection,
                arrayOf(MediaStore.Downloads._ID),
                "${MediaStore.Downloads.DISPLAY_NAME}=? AND ${MediaStore.Downloads.RELATIVE_PATH}=?",
                arrayOf(BACKUP_FILE_NAME, backupRelativePath()),
                null
            )?.use { c ->
                if (c.moveToFirst()) ContentUris.withAppendedId(collection, c.getLong(0)) else null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to query metadata backup", e)
            null
        }
    }

    private fun writeBackupFile(ctx: Context, payload: String) {
        val bytes = payload.toByteArray(Charsets.UTF_8)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = ctx.contentResolver
            val existing = backupContentUri(ctx)
            if (existing != null) {
                try {
                    resolver.openOutputStream(existing, "wt")?.use {
                        it.write(bytes)
                        it.flush()
                    }
                    return
                } catch (e: Exception) {
                    Log.w(TAG, "Could not overwrite existing backup, inserting a new one", e)
                }
            }
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, BACKUP_FILE_NAME)
                put(MediaStore.Downloads.MIME_TYPE, "application/json")
                put(MediaStore.Downloads.RELATIVE_PATH, backupRelativePath())
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return
            try {
                resolver.openOutputStream(uri, "w")?.use {
                    it.write(bytes)
                    it.flush()
                }
                resolver.update(
                    uri,
                    ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) },
                    null, null
                )
            } catch (e: Exception) {
                Log.e(TAG, "Failed to write metadata backup", e)
                try {
                    resolver.delete(uri, null, null)
                } catch (cleanup: Exception) {
                    Log.w(TAG, "Failed to clean up broken backup", cleanup)
                }
            }
        } else {
            val file = legacyBackupFile()
            file.parentFile?.mkdirs()
            file.writeText(payload)
        }
    }

    private fun readBackupFile(ctx: Context): String {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val uri = backupContentUri(ctx) ?: return ""
                ctx.contentResolver.openInputStream(uri)?.use {
                    it.readBytes().toString(Charsets.UTF_8)
                }.orEmpty()
            } else {
                val file = legacyBackupFile()
                if (file.exists()) file.readText() else ""
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read metadata backup", e)
            ""
        }
    }

    /**
     * Mirrors the whole metadata cache and the AI key into the public
     * Download/MusMusik/musmusik_backup.json so a reinstall can restore them.
     * Called after a scan or a manual edit, never from every [put].
     */
    fun backupNow(context: Context) {
        init(context)
        val ctx = context.applicationContext
        synchronized(lock) {
            try {
                val root = JSONObject()
                root.put("version", 1)
                root.put("savedAt", System.currentTimeMillis())
                val meta = JSONObject()
                for ((uri, m) in map) meta.put(uri, metaToJson(m))
                root.put("metadata", meta)
                val key = try {
                    ctx.getSharedPreferences("musmusik", Context.MODE_PRIVATE)
                        .getString(AiRouter.API_KEY, "").orEmpty()
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to read AI key for backup", e)
                    ""
                }
                root.put("ai_api_key", key)
                writeBackupFile(ctx, root.toString())
            } catch (e: Exception) {
                Log.e(TAG, "Failed to create metadata backup", e)
            }
        }
    }

    /** Restores cache + AI key from the public backup when the local cache is empty. */
    private fun restoreFromBackupIfNeeded() {
        synchronized(lock) {
            if (map.isNotEmpty()) return
            val ctx = appContext ?: return
            val raw = readBackupFile(ctx)
            if (raw.isBlank()) return
            try {
                val root = JSONObject(raw)
                val meta = root.optJSONObject("metadata") ?: root.optJSONObject("tracks") ?: JSONObject()
                val keys = meta.keys()
                var restored = 0
                while (keys.hasNext()) {
                    val key = keys.next()
                    val o = meta.optJSONObject(key) ?: continue
                    try {
                        map[key] = parseStored(key, o)
                        restored++
                    } catch (e: Exception) {
                        Log.e(TAG, "Skipping corrupted backup entry for $key", e)
                    }
                }
                val key = root.optString("ai_api_key").trim()
                if (key.isNotBlank()) {
                    val prefs = ctx.getSharedPreferences("musmusik", Context.MODE_PRIVATE)
                    if (prefs.getString(AiRouter.API_KEY, "").isNullOrBlank()) {
                        prefs.edit().putString(AiRouter.API_KEY, key).apply()
                    }
                } else {
                    Log.d(TAG, "Backup has no AI key")
                }
                if (restored > 0) {
                    Log.i(TAG, "Restored $restored tracks from public backup")
                    saveLocked()
                } else {
                    Log.d(TAG, "Backup contained no tracks to restore")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to restore metadata backup", e)
            }
        }
    }

    fun saveCover(context: Context, uri: String, bytes: ByteArray): String {
        return try {
            if (bytes.isEmpty()) return ""
            if (!TagWriteValidator.isValidImage(bytes)) {
                Log.w(TAG, "Rejected invalid cover bytes for $uri")
                return ""
            }
            val dir = File(context.filesDir, COVERS_DIR)
            val f = File(dir, md5(uri) + ".img")
            if (!SafeFileWriter.writeAtomic(f, bytes) { TagWriteValidator.isValidImage(it) }) {
                Log.w(TAG, "Failed to atomically save cover for $uri")
                return ""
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
