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
    private var dirty = false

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

    fun put(uri: String, meta: TrackMeta, save: Boolean = true) {
        initIfNeeded()
        synchronized(lock) {
            map[uri] = meta
            coverCache.remove(uri)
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

    /** Marks a track as processed online even if nothing was found. */
    fun markNotFound(uri: String, save: Boolean = true) {
        put(uri, TrackMeta(source = SOURCE_NONE, updatedAt = System.currentTimeMillis()), save)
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
            val target = File(ctx.filesDir, FILE_NAME)
            val tmp = File(ctx.filesDir, "$FILE_NAME.tmp")
            tmp.writeText(root.toString())
            if (!tmp.renameTo(target)) {
                target.writeText(root.toString())
                tmp.delete()
            }
            dirty = false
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

    private val countryMap = mapOf(
        "RO" to "Румынский", "ROU" to "Румынский", "MD" to "Румынский", "MDA" to "Румынский",
        "ES" to "Испанский", "ESP" to "Испанский", "MX" to "Испанский", "MEX" to "Испанский",
        "AR" to "Испанский", "ARG" to "Испанский", "CO" to "Испанский", "COL" to "Испанский",
        "CL" to "Испанский", "CHL" to "Испанский", "PE" to "Испанский", "PER" to "Испанский",
        "VE" to "Испанский", "VEN" to "Испанский", "EC" to "Испанский", "ECU" to "Испанский",
        "GT" to "Испанский", "GTM" to "Испанский", "CU" to "Испанский", "CUB" to "Испанский",
        "BO" to "Испанский", "BOL" to "Испанский", "DO" to "Испанский", "DOM" to "Испанский",
        "HN" to "Испанский", "HND" to "Испанский", "PY" to "Испанский", "PRY" to "Испанский",
        "SV" to "Испанский", "SLV" to "Испанский", "NI" to "Испанский", "NIC" to "Испанский",
        "CR" to "Испанский", "CRI" to "Испанский", "PA" to "Испанский", "PAN" to "Испанский",
        "UY" to "Испанский", "URY" to "Испанский", "PR" to "Испанский", "PRI" to "Испанский",
        "PT" to "Португальский", "PRT" to "Португальский", "BR" to "Португальский",
        "BRA" to "Португальский", "AO" to "Португальский", "AGO" to "Португальский",
        "MZ" to "Португальский", "MOZ" to "Португальский", "CV" to "Португальский",
        "CPV" to "Португальский",
        "FR" to "Французский", "FRA" to "Французский", "BE" to "Французский",
        "BEL" to "Французский", "SN" to "Французский", "SEN" to "Французский",
        "CI" to "Французский", "CIV" to "Французский", "ML" to "Французский",
        "MLI" to "Французский", "BF" to "Французский", "BFA" to "Французский",
        "NE" to "Французский", "NER" to "Французский", "TG" to "Французский",
        "TGO" to "Французский", "BJ" to "Французский", "BEN" to "Французский",
        "GA" to "Французский", "GAB" to "Французский", "CG" to "Французский",
        "COG" to "Французский", "CD" to "Французский", "COD" to "Французский",
        "MG" to "Французский", "MDG" to "Французский", "HT" to "Французский",
        "HTI" to "Французский", "LU" to "Французский", "LUX" to "Французский",
        "MC" to "Французский", "MCO" to "Французский",
        "DE" to "Немецкий", "DEU" to "Немецкий", "AT" to "Немецкий", "AUT" to "Немецкий",
        "LI" to "Немецкий", "LIE" to "Немецкий",
        "IT" to "Итальянский", "ITA" to "Итальянский", "SM" to "Итальянский",
        "SMR" to "Итальянский", "VA" to "Итальянский", "VAT" to "Итальянский",
        "TR" to "Турецкий", "TUR" to "Турецкий",
        "PL" to "Польский", "POL" to "Польский",
        "NL" to "Нидерландский", "NLD" to "Нидерландский",
        "SE" to "Шведский", "SWE" to "Шведский",
        "NO" to "Норвежский", "NOR" to "Норвежский",
        "DK" to "Датский", "DNK" to "Датский",
        "FI" to "Финский", "FIN" to "Финский",
        "CZ" to "Чешский", "CZE" to "Чешский",
        "SK" to "Словацкий", "SVK" to "Словацкий",
        "HU" to "Венгерский", "HUN" to "Венгерский",
        "BG" to "Болгарский", "BGR" to "Болгарский",
        "HR" to "Хорватский", "HRV" to "Хорватский",
        "RS" to "Сербский", "SRB" to "Сербский",
        "SI" to "Словенский", "SVN" to "Словенский",
        "LT" to "Литовский", "LTU" to "Литовский",
        "LV" to "Латышский", "LVA" to "Латышский",
        "EE" to "Эстонский", "EST" to "Эстонский",
        "UA" to "Украинский", "UKR" to "Украинский",
        "VN" to "Вьетнамский", "VNM" to "Вьетнамский",
        "ID" to "Индонезийский", "IDN" to "Индонезийский"
    )

    const val UNKNOWN = "Язык не определён"

    fun fromCode(code: String): String {
        if (code.isBlank()) return ""
        return codeMap[code.trim().lowercase()] ?: ""
    }

    fun detect(
        title: String? = null,
        artist: String? = null,
        album: String? = null,
        country: String? = null,
        genre: String? = null
    ): String {
        val joined = listOfNotNull(title, artist, album)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        if (joined.isBlank()) return ""

        // 1) Script of the title/artist/album.
        for (ch in joined) {
            val code = ch.code
            when {
                code in 0x0400..0x04FF -> {
                    return if (joined.any { it in "ІіЇїЄєҐґ" }) "Украинский" else "Русский"
                }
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

        val lower = joined.lowercase()
        // 2) Distinctive Latin diacritics.
        if (lower.any { it in "ășțşţ" }) return "Румынский"
        if (lower.any { it in "ñ¿¡" }) return "Испанский"
        if (lower.any { it in "ãõ" }) return "Португальский"
        if (lower.contains('ß')) return "Немецкий"
        if (lower.any { it in "ğı" }) return "Турецкий"
        if (lower.any { it in "œ" }) return "Французский"
        if (lower.any { it in "łąćęśźż" }) return "Польский"
        if (lower.any { it in "řěůďťňľĺŕ" }) return "Чешский"
        if (lower.any { it in "őű" }) return "Венгерский"

        // 3) Genre hints from iTunes / Deezer / MusicBrainz.
        val g = genre.orEmpty().lowercase()
        if (g.isNotBlank()) {
            when {
                g.contains("romanian") || g.contains("manele") || g.contains("moldov") ||
                    g.contains("румын") || g.contains("молдав") -> return "Румынский"
                g.contains("russian") || g.contains("русск") -> return "Русский"
                g.contains("ukrain") || g.contains("украин") -> return "Украинский"
                g.contains("spanish") || g.contains("latina") || g.contains("latin") ||
                    g.contains("reggaeton") || g.contains("flamenco") -> return "Испанский"
                g.contains("portuguese") || g.contains("sertanejo") ||
                    g.contains("bossa") || g.contains("fado") -> return "Португальский"
                g.contains("french") || g.contains("chanson") -> return "Французский"
                g.contains("german") || g.contains("schlager") ||
                    g.contains("volksmusik") -> return "Немецкий"
                g.contains("italian") || g.contains("canzone") -> return "Итальянский"
                g.contains("turkish") || g.contains("arabesk") ||
                    g.contains("turk") -> return "Турецкий"
                g.contains("polish") || g.contains("disco polo") -> return "Польский"
            }
        }

        // 4) Country from MusicBrainz / store metadata.
        val c = country.orEmpty().trim().uppercase()
        if (c.isNotBlank()) {
            countryMap[c]?.let { return it }
        }

        // 5) Diacritics that are shared between several languages.
        if (lower.any { it in "äöü" }) return "Немецкий"
        if (lower.any { it in "àâçéèêëîïôùûüÿ" }) return "Французский"
        if (lower.any { it in "áíóú" }) return "Испанский"

        return if (joined.any { it.isLetter() }) "Английский" else ""
    }
}

object FileNameParser {

    private val junkBrackets = Regex(
        "(?i)\\s*[\\[(][^\\])]*(official|lyrics?|audio|video|visualizer|remaster(ed)?|hq|hd|mv|clip|music video|bass boosted|slowed|reverb|nightcore|speed up|radio edit|original mix|extended mix|single version|album version|премьера|клип|премьера клипа)[^\\])]*[\\])]"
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
        t = t.replace(junkBrackets, " ")
        t = t.replace(Regex("(?i)\\s+(feat\\.?|ft\\.?)\\s+.*$"), " ")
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

    fun isGenericTitle(s: String): Boolean {
        val v = s.trim()
        if (v.isBlank()) return true
        val lower = v.lowercase()
        if (lower in setOf(
                "unknown", "<unknown>", "unknown artist", "unknown title",
                "неизвестный исполнитель", "без названия", "untitled",
                "track", "трек", "audio", "aud", "song", "recording", "file", "music", "музыка"
            )
        ) return true
        if (Regex("^(track|трек|audio|aud|song|recording|file|mp3|music|музыка)[\\s._\\-#]*\\d+$",
                RegexOption.IGNORE_CASE).matches(v)
        ) return true
        if (Regex("^[0-9\\s._\\-#]+$").matches(v)) return true
        if (Regex("^[0-9a-fA-F]{8,}$").matches(v)) return true
        return false
    }

    fun looksBad(s: String): Boolean {
        val lower = s.lowercase()
        if (lower == "без названия" || lower == "<unknown>" || lower.isBlank()) return true
        if (lower.contains("official video") || lower.contains("official audio")) return true
        if (lower.contains("bass boosted") || lower.contains("slowed + reverb")) return true
        if (Regex("(?i).*\\.(mp3|flac|wav|ogg|m4a|aac|opus)$").matches(s.trim())) return true
        return false
    }
}
