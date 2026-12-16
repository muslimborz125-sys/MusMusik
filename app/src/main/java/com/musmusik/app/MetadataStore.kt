package com.musmusik.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

data class TrackMeta(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val year: Int = 0,
    val genre: String = "",
    val language: String = "",
    val coverPath: String = "",
    val source: String = "",
    val mbid: String = "",
    val updatedAt: Long = 0L
) {
    val hasData: Boolean
        get() = title.isNotBlank() || artist.isNotBlank() || album.isNotBlank() ||
                year > 0 || genre.isNotBlank()
}

/**
 * Permanent on-device metadata cache. Everything recognized online is stored
 * in filesDir/track_metadata.json (and covers in filesDir/covers) so that the
 * library stays fully populated without an internet connection.
 */
object MetadataStore {

    private const val FILE_NAME = "track_metadata.json"
    private const val COVERS_DIR = "covers"
    private const val COVER_MAX_SIZE = 320

    private val lock = Any()
    private val map = HashMap<String, TrackMeta>()
    private val coverCache = HashMap<String, Bitmap?>()
    private var appContext: Context? = null
    private var loaded = false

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
                        map[key] = TrackMeta(
                            title = o.optString("title"),
                            artist = o.optString("artist"),
                            album = o.optString("album"),
                            year = o.optInt("year"),
                            genre = o.optString("genre"),
                            language = o.optString("language"),
                            coverPath = o.optString("coverPath"),
                            source = o.optString("source"),
                            mbid = o.optString("mbid"),
                            updatedAt = o.optLong("updatedAt")
                        )
                    }
                }
            } catch (e: Exception) {
            }
            loaded = true
        }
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

    fun put(uri: String, meta: TrackMeta) {
        initIfNeeded()
        synchronized(lock) {
            map[uri] = meta
            coverCache.remove(uri)
            saveLocked()
        }
    }

    /** Marks a track as processed online even if nothing was found. */
    fun markNotFound(uri: String) {
        put(uri, TrackMeta(source = SOURCE_NONE, updatedAt = System.currentTimeMillis()))
    }

    fun remove(uri: String) {
        initIfNeeded()
        synchronized(lock) {
            map.remove(uri)
            coverCache.remove(uri)
            saveLocked()
        }
    }

    fun clearAll() {
        initIfNeeded()
        synchronized(lock) {
            map.clear()
            coverCache.clear()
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
                root.put(uri, o)
            }
            File(ctx.filesDir, FILE_NAME).writeText(root.toString())
        } catch (e: Exception) {
        }
    }

    fun saveCover(context: Context, uri: String, bytes: ByteArray): String {
        return try {
            val dir = File(context.filesDir, COVERS_DIR)
            if (!dir.exists()) dir.mkdirs()
            val f = File(dir, md5(uri) + ".img")
            f.writeBytes(bytes)
            synchronized(lock) { coverCache.remove(uri) }
            f.absolutePath
        } catch (e: Exception) {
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
            s.hashCode().toString()
        }
    }

    const val SOURCE_ONLINE = "online"
    const val SOURCE_TAGS = "tags"
    const val SOURCE_NONE = "none"
}

object LanguageDetector {

    private val codeMap = mapOf(
        "rus" to "Русский",
        "eng" to "Английский",
        "deu" to "Немецкий",
        "ger" to "Немецкий",
        "fra" to "Французский",
        "fre" to "Французский",
        "spa" to "Испанский",
        "ita" to "Итальянский",
        "por" to "Португальский",
        "ukr" to "Украинский",
        "pol" to "Польский",
        "jpn" to "Японский",
        "kor" to "Корейский",
        "zho" to "Китайский",
        "chi" to "Китайский",
        "tur" to "Турецкий",
        "ara" to "Арабский",
        "heb" to "Иврит",
        "ell" to "Греческий",
        "gre" to "Греческий",
        "nld" to "Нидерландский",
        "dut" to "Нидерландский",
        "swe" to "Шведский",
        "nor" to "Норвежский",
        "dan" to "Датский",
        "fin" to "Финский",
        "ces" to "Чешский",
        "cze" to "Чешский",
        "hun" to "Венгерский",
        "ron" to "Румынский",
        "rum" to "Румынский",
        "bul" to "Болгарский",
        "srp" to "Сербский",
        "hrv" to "Хорватский",
        "slk" to "Словацкий",
        "slo" to "Словацкий",
        "slv" to "Словенский",
        "lit" to "Литовский",
        "lav" to "Латышский",
        "est" to "Эстонский",
        "kat" to "Грузинский",
        "geo" to "Грузинский",
        "hye" to "Армянский",
        "arm" to "Армянский",
        "aze" to "Азербайджанский",
        "kaz" to "Казахский",
        "uzb" to "Узбекский",
        "tha" to "Тайский",
        "hin" to "Хинди",
        "vie" to "Вьетнамский",
        "ind" to "Индонезийский"
    )

    const val UNKNOWN = "Язык не определён"

    fun fromCode(code: String): String {
        if (code.isBlank()) return ""
        return codeMap[code.trim().lowercase()] ?: ""
    }

    fun detect(vararg texts: String?): String {
        val joined = texts.filterNotNull().filter { it.isNotBlank() }.joinToString(" ")
        if (joined.isBlank()) return ""
        for (ch in joined) {
            val code = ch.code
            when {
                code in 0x0400..0x04FF -> return "Русский"
                code in 0x0370..0x03FF -> return "Греческий"
                code in 0x0590..0x05FF -> return "Иврит"
                code in 0x0600..0x06FF -> return "Арабский"
                code in 0x0900..0x097F -> return "Хинди"
                code in 0x0E00..0x0E7F -> return "Тайский"
                code in 0x0530..0x058F -> return "Армянский"
                code in 0x10A0..0x10FF -> return "Грузинский"
                code in 0x3040..0x30FF -> return "Японский"
                code in 0xAC00..0xD7AF -> return "Корейский"
                code in 0x4E00..0x9FFF -> return "Китайский"
            }
        }
        return if (joined.any { it.isLetter() }) "Английский" else ""
    }
}

object FileNameParser {

    private val junkBrackets = Regex(
        "(?i)\\s*[\\[(][^\\])]*(official|lyrics?|audio|video|visualizer|remaster(ed)?|hq|hd|mv|clip|music video|премьера|клип|премьера клипа)[^\\])]*[\\])]"
    )
    private val featBrackets = Regex(
        "(?i)\\s*[\\[(](feat\\.?|ft\\.?|with|при участии)[^\\])]*[\\])]"
    )
    private val trackPrefix = Regex("^\\s*\\d{1,3}\\s*[\\.\\-–—\\)]\\s*")
    private val dashSplit = Regex("^(.{2,}?)\\s+[-–—]\\s+(.+)$")

    private val genericFolders = setOf(
        "music", "musik", "audio", "download", "downloads", "downloads music",
        "music download", "sdcard", "storage", "emulated", "0", "sound", "sounds",
        "загрузки", "музыка", "аудио", "мои треки", "mymusic"
    )

    fun parse(displayName: String, path: String): Pair<String, String> {
        var name = displayName
        if (name.isBlank() && path.isNotBlank()) name = path.substringAfterLast('/')
        name = name.substringBeforeLast('.').replace('_', ' ')
        name = name.replace(junkBrackets, " ")
        name = name.replace(trackPrefix, " ")
        name = name.replace(Regex("(?i)^\\s*\\[?audio\\]?\\s*"), " ")
        name = name.replace(Regex("\\s+"), " ").trim()

        val folder = path.substringBeforeLast('/', "").substringAfterLast('/').trim()

        val m = dashSplit.find(name)
        if (m != null) {
            var artist = m.groupValues[1].trim()
            var title = m.groupValues[2].trim()
            if (artist.all { it.isDigit() } || artist.matches(Regex("(?i)(track|трек)\\s*\\d+"))) {
                artist = ""
            }
            if (title.isBlank()) title = artist
            if (artist.isBlank()) {
                return title to folderArtist(folder)
            }
            return title to artist
        }
        return name to folderArtist(folder)
    }

    fun cleanForSearch(title: String): String {
        var t = title.replace(featBrackets, " ")
        t = t.replace(Regex("\\s+"), " ").trim()
        return t
    }

    fun stripFeat(s: String): String = cleanForSearch(s)

    private fun folderArtist(folder: String): String {
        val f = folder.trim()
        if (f.isBlank()) return ""
        if (f.lowercase() in genericFolders) return ""
        if (f.matches(Regex("^\\d+$"))) return ""
        return f
    }

    fun isFileNameLike(title: String, displayName: String): Boolean {
        val base = displayName.substringBeforeLast('.').replace('_', ' ')
            .replace(Regex("\\s+"), " ").trim()
        val t = title.replace(Regex("\\s+"), " ").trim()
        return t.equals(base, true)
    }

    fun looksBad(s: String): Boolean {
        val lower = s.lowercase()
        if (lower == "без названия" || lower == "<unknown>" || lower.isBlank()) return true
        if (lower.contains("official video") || lower.contains("official audio")) return true
        if (Regex("(?i).*\\.(mp3|flac|wav|ogg|m4a|aac|opus)$").matches(s.trim())) return true
        return false
    }
}
