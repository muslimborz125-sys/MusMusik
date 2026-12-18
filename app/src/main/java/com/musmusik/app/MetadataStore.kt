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
    val updatedAt: Long = 0L,
    val isManuallyEdited: Boolean = false,
    /** True once the track was fully processed; never re-scanned on app start. */
    val verified: Boolean = false,
    /** Version of the metadata pipeline that produced this entry. */
    val pipelineVersion: Int = 0
) {
    val hasData: Boolean
        get() = title.isNotBlank() || artist.isNotBlank() || album.isNotBlank() ||
                year > 0 || genre.isNotBlank()

    /** Complete enough to skip every network request (all 6 fields + valid cover). */
    val hasCompleteNativeData: Boolean
        get() = MetadataCompleteness.isComplete(this)
}

/**
 * Strict completeness rule for skipping online enrichment. Network lookup may
 * be skipped ONLY when title, artist, album, year, real genre and cover are all
 * present, and album/artist are not folder names or placeholders.
 */
object MetadataCompleteness {

    private val unknownArtists = setOf(
        "<unknown>", "unknown", "unknown artist", "неизвестный исполнитель",
        "неизвестен", "unknown_artist"
    )

    fun isComplete(meta: TrackMeta?, path: String = ""): Boolean {
        if (meta == null) return false
        val title = meta.title.trim()
        if (title.isBlank() || FileNameParser.isJunk(title) ||
            FileNameParser.isGenericTitle(title) || FileNameParser.looksBad(title)
        ) return false
        val artist = meta.artist.trim()
        if (artist.isBlank() || artist.lowercase() in unknownArtists ||
            FileNameParser.isJunk(artist) || FileNameParser.isGenericTitle(artist) ||
            FileNameParser.looksBad(artist) || FileNameParser.isFolderLike(artist, path)
        ) return false
        val album = meta.album.trim()
        if (album.isBlank() || FileNameParser.isBadAlbum(album, path, rejectFolders = true)) {
            return false
        }
        if (meta.year <= 0) return false
        val genre = GenreNormalizer.normalize(meta.genre)
        if (genre.isBlank() || !GenreNormalizer.isReal(genre)) return false
        if (meta.coverPath.isBlank() || !java.io.File(meta.coverPath).exists()) return false
        return true
    }
}

/**
 * Permanent on-device metadata cache. Everything recognized online is stored
 * in filesDir/track_metadata.json (and covers in filesDir/covers) so that the
 * library stays fully populated without an internet connection.
 */
object MetadataStore {

    const val FILE_NAME = "track_metadata.json"
    const val COVERS_DIR = "covers"
    const val COVER_MAX_SIZE = 320
    const val PIPELINE_VERSION = 2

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
                            updatedAt = o.optLong("updatedAt"),
                            isManuallyEdited = o.optBoolean("isManuallyEdited", false),
                            verified = if (o.has("verified")) {
                                o.optBoolean("verified", false)
                            } else {
                                // Migrate older caches: every persisted entry was
                                // already processed once, so do not re-scan on launch.
                                o.optString("source").isNotBlank() || o.optLong("updatedAt") > 0L
                            },
                            pipelineVersion = o.optInt("pipelineVersion", 0)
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
                verified = true,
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
    const val SOURCE_MANUAL = "manual"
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
        "ID" to "Индонезийский", "IDN" to "Индонезийский",
        "US" to "Английский", "USA" to "Английский",
        "UNITED STATES" to "Английский", "UNITED KINGDOM" to "Английский",
        "GB" to "Английский", "GBR" to "Английский", "UK" to "Английский",
        "AU" to "Английский", "AUS" to "Английский",
        "CA" to "Английский", "CAN" to "Английский",
        "NZ" to "Английский", "NZL" to "Английский",
        "IE" to "Английский", "IRL" to "Английский",
        "ZA" to "Английский", "ZAF" to "Английский",
        "RU" to "Русский", "RUS" to "Русский", "RUSSIA" to "Русский",
        "BY" to "Русский", "BLR" to "Русский",
        "KZ" to "Русский", "KAZ" to "Русский",
        "KG" to "Русский", "KGZ" to "Русский",
        "JP" to "Японский", "JPN" to "Японский",
        "KR" to "Корейский", "KOR" to "Корейский",
        "CN" to "Китайский", "CHN" to "Китайский",
        "GE" to "Грузинский", "GEO" to "Грузинский",
        "AM" to "Армянский", "ARM" to "Армянский",
        "AZ" to "Азербайджанский", "AZE" to "Азербайджанский",
        "UZ" to "Узбекский", "UZB" to "Узбекский"
    )

    const val UNKNOWN = "Неизвестен"

    val all: List<String> = listOf(
        "Русский", "Английский", "Испанский", "Французский", "Немецкий",
        "Румынский", "Молдавский", "Итальянский", "Португальский", "Украинский",
        "Белорусский", "Польский", "Турецкий", "Татарский", "Башкирский",
        "Киргизский", "Таджикский", "Персидский", "Корейский", "Японский",
        "Китайский", "Арабский", "Греческий", "Иврит", "Нидерландский",
        "Шведский", "Норвежский", "Датский", "Финский", "Чешский",
        "Венгерский", "Болгарский", "Сербский", "Хорватский", "Словацкий",
        "Словенский", "Литовский", "Латышский", "Эстонский", "Грузинский",
        "Армянский", "Азербайджанский", "Казахский", "Узбекский", "Тайский",
        "Хинди", "Вьетнамский", "Индонезийский", "Инструментал", "Неизвестен"
    )

    private val bracketSegment = Regex("\\[[^\\]]*]|\\([^)]*\\)|\\{[^}]*\\}")
    private val arabicRecitationWords = Regex(
        "(?i)\\b(?:surat|surah|suurat|quran|qur'an|qur’an|koran|juz|ayat|ayah)\\b"
    )
    private val arabicNamePrefix = Regex("(?i)(?:^|\\s)(?:al|ad|as|ash|at|ar|an|az)-[\\p{L}]+")
    private val reciterMarkers = Regex(
        "(?i)\\b(?:abdullah|abdul|abdur|sheikh|shaykh|qari|qori|reciter|recitation|" +
            "mishary|sudais|sudays|alafasy|afasy|ghamdi|shatri|husary|minshawi|" +
            "muaiqly|dossary|basit|ajmi|maher|shaker|jamal)\\b"
    )

    /** Removes English/Latin bracketed descriptors like "(Radio Edit)" or
     *  "(Original Motion Picture Soundtrack)" before Cyrillic detection. */
    fun stripLatinBrackets(title: String?): String {
        if (title.isNullOrBlank()) return ""
        val cleaned = bracketSegment.replace(title) { m ->
            val inner = m.value
            val hasCyrillic = inner.any { it in '\u0400'..'\u04FF' }
            val hasLetter = inner.any { it.isLetter() }
            if (!hasCyrillic && hasLetter) " " else inner
        }
        return cleaned.replace(Regex("\\s+"), " ").trim()
    }

    /** Priority 1: Cyrillic in the song title itself locks the language. */
    fun titleCyrillicLanguage(title: String?): String {
        val cleaned = stripLatinBrackets(title)
        val letters = cleaned.filter { it.isLetter() }
        if (letters.isEmpty()) return ""
        val cyr = cleaned.count { it in '\u0400'..'\u04FF' }
        if (cyr <= 0) return ""
        if (cleaned.any { it in "ўЎ" }) return "Белорусский"
        val srp = cleaned.count { it in "ђјљњћџЂЈЉЊЋЏ" }
        if (srp > 0 && srp.toDouble() / cyr >= 0.03) return "Сербский"
        val ukr = cleaned.count { it in "іїєґІЇЄҐ" }
        return if (ukr > 0) "Украинский" else "Русский"
    }

    /** Priority 2: Quran recitation titles/artists are Arabic, not Romance. */
    fun detectArabicRecitation(title: String? = null, artist: String? = null, album: String? = null): String {
        val t = title.orEmpty()
        val a = artist.orEmpty()
        val al = album.orEmpty()
        val context = "$t $a $al"
        if (arabicRecitationWords.containsMatchIn(t) ||
            arabicRecitationWords.containsMatchIn(context)
        ) return "Арабский"
        val hasPrefix = arabicNamePrefix.containsMatchIn(t)
        if (hasPrefix && (reciterMarkers.containsMatchIn(context) ||
                a.contains("Abdullah", ignoreCase = true) ||
                a.contains("Abdul", ignoreCase = true))
        ) return "Арабский"
        if (reciterMarkers.containsMatchIn(a) &&
            Regex("(?i)\\b(?:al|ad|as)-").containsMatchIn(t)
        ) return "Арабский"
        return ""
    }

    fun detectTitlePriority(
        title: String? = null,
        artist: String? = null,
        album: String? = null
    ): String {
        val cyr = titleCyrillicLanguage(title)
        if (cyr.isNotBlank()) return cyr
        return detectArabicRecitation(title, artist, album)
    }

    /** True when the title alone reliably fixes the language (no LRCLIB needed). */
    fun titleLanguageLocked(title: String? = null, artist: String? = null, album: String? = null): Boolean {
        if (titleCyrillicLanguage(title).isNotBlank()) return true
        if (detectArabicRecitation(title, artist, album).isNotBlank()) return true
        val cleaned = stripLatinBrackets(title)
        val letters = cleaned.filter { it.isLetter() }
        if (letters.isEmpty()) return false
        val total = letters.length.toDouble()
        fun share(predicate: (Char) -> Boolean): Double = letters.count(predicate) / total
        return share { it in '\uAC00'..'\uD7AF' || it in '\u1100'..'\u11FF' || it in '\u3130'..'\u318F' } >= 0.30 ||
            share { it in '\u3040'..'\u30FF' } >= 0.30 ||
            share { it in '\u4E00'..'\u9FFF' } >= 0.30 ||
            share { it in '\u0590'..'\u05FF' } >= 0.30 ||
            share { it in '\u0600'..'\u06FF' } >= 0.30 ||
            share { it in '\u0900'..'\u097F' } >= 0.30 ||
            share { it in '\u0E00'..'\u0E7F' } >= 0.30 ||
            share { it in '\u0530'..'\u058F' } >= 0.30 ||
            share { it in '\u10A0'..'\u10FF' } >= 0.30 ||
            share { it in '\u0370'..'\u03FF' } >= 0.30
    }

    private val latinWordLists: Map<String, Set<String>> = mapOf(
        "Английский" to setOf(
            "the", "you", "love", "my", "is", "in", "we", "i", "me", "to",
            "and", "on", "all", "what", "how", "dirty", "bird", "night",
            "she", "he", "they", "dont", "are", "was", "were", "with", "for",
            "this", "that", "when", "where", "why", "of", "it", "be", "not",
            "have", "has", "had", "can", "will", "just", "like", "want", "feel",
            "heart", "baby", "tonight", "forever", "know", "go", "been", "from",
            "at", "as", "but", "or", "so", "if", "no", "yes", "oh", "hey", "stay",
            "time", "do", "does", "did", "im", "ive", "ill", "id", "youre", "youve",
            "your", "yourself", "we're", "were", "theyre", "dont", "cant", "wont",
            "never", "always", "together", "world", "life", "dream", "away"
        ),
        "Испанский" to setOf(
            "el", "la", "los", "las", "de", "del", "que", "con", "por", "mi",
            "te", "y", "en", "un", "una", "uno", "para", "es", "son", "como",
            "pero", "todo", "nada", "tu", "tú", "yo", "quiero", "siento", "eres",
            "soy", "estoy", "sin", "ti", "solo", "sólo", "toca", "mucho", "poco",
            "aqui", "aquí", "siempre", "nunca", "bien", "loco", "loca", "beso",
            "besos", "amor", "corazon", "corazón", "vida", "noche", "fuego",
            "bailar", "música", "musica", "canción", "cancion", "se", "su", "sus",
            "al", "lo", "le", "les", "nos", "hay", "muy", "sobre", "cuando",
            "donde", "porque", "más", "mas", "también", "tambien", "sí"
        ),
        "Французский" to setOf(
            "le", "la", "les", "des", "je", "tu", "amour", "mon", "une", "de",
            "du", "au", "aux", "un", "et", "est", "dans", "pour", "avec", "vous",
            "nous", "pas", "quoi", "coeur", "cœur", "nuit", "suis", "ma", "mes",
            "ce", "cette", "ces", "qui", "sur", "sans", "elle", "bonjour", "merci",
            "toujours", "jamais", "aime", "toi", "moi", "bien", "très", "tres",
            "monde", "il", "ils", "elles", "ne", "se", "me", "lui", "ton", "ta",
            "tes", "son", "sa", "ses", "plus", "comme", "tout", "tous", "toute",
            "toutes", "es", "sommes", "êtes", "sont", "ai", "as", "avons", "avez",
            "ont", "à", "a", "en"
        ),
        "Немецкий" to setOf(
            "der", "die", "das", "und", "ich", "nicht", "mit", "ein", "eine",
            "einen", "einem", "einer", "liebe", "nacht", "mein", "meine", "dein",
            "deine", "bist", "ist", "wir", "ihr", "sie", "es", "auf", "für", "fur",
            "von", "zu", "den", "dem", "des", "du", "er", "hast", "willst",
            "kannst", "mich", "dich", "dir", "mir", "uns", "euch", "kein", "keine",
            "oder", "aber", "immer", "nie", "herz", "schön", "schon", "zeit",
            "welt", "leben", "bin", "sind", "seid", "habe", "hat", "haben", "sehr",
            "auch", "noch", "nur", "wie", "was", "wer", "wo", "wann", "warum"
        ),
        "Румынский" to setOf(
            "și", "să", "în", "cu", "mă", "si", "sa", "in", "ma", "sunt", "este",
            "nu", "pe", "la", "pentru", "iubire", "iubesc", "noapte", "eu", "tu",
            "el", "ea", "noi", "voi", "ei", "ele", "te", "din", "ce", "mai",
            "dragoste", "inima", "inimă", "vreau", "știu", "stiu", "doi", "doi",
            "frumoasa", "frumoasă", "ochii", "tine", "mine", "viața", "viata",
            "azi", "mereu", "niciodata", "niciodată", "dor", "care", "cine",
            "unde", "când", "cand", "cum", "dar", "sau", "foarte", "visez", "vise"
        ),
        "Итальянский" to setOf(
            "il", "lo", "la", "gli", "le", "che", "sono", "amore", "notte", "ciao",
            "bella", "bello", "della", "dello", "degli", "delle", "non", "sei",
            "mio", "mia", "tuo", "tua", "suo", "sua", "voglio", "cuore", "sempre",
            "mai", "perché", "perche", "questo", "questa", "anche", "più", "piu",
            "bene", "grazie", "mondo", "vita", "solo", "tutto", "tutti", "un",
            "uno", "una", "di", "del", "dei", "e", "è", "a", "ad", "al", "alla",
            "in", "nel", "nella", "con", "su", "sul", "sulla", "da", "dal",
            "dalla", "tra", "fra", "come", "dove", "quando", "ma", "o", "se",
            "molto", "poco", "noi", "voi", "loro", "io", "tu", "lui", "lei",
            "per", "ti"
        ),
        "Португальский" to setOf(
            "não", "nao", "você", "voce", "meu", "minha", "coração", "coracao",
            "obrigado", "muito", "bem", "estou", "sou", "ela", "ele", "já", "ja",
            "só", "so", "tudo", "nada", "amor", "noite", "saudade", "quero",
            "sempre", "nunca", "de", "do", "da", "dos", "das", "em", "no", "na",
            "que", "com", "para", "por", "um", "uma", "e", "é", "o", "a", "os",
            "as", "se", "te", "me", "meu", "minha", "seu", "sua"
        )
    )

    private val lyricDiacriticHints: Map<String, String> = mapOf(
        "Румынский" to "șțăîâ",
        "Испанский" to "ñ¿¡",
        "Немецкий" to "ßäöü",
        "Французский" to "çœèêà",
        "Португальский" to "ãõ"
    )

    private val lyricSyncedTags = Regex("\\[[^\\]]*]")

    /** Detect language strictly from the actual song lyrics text. */
    fun detectFromLyrics(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val cleaned = lyricSyncedTags.replace(raw, " ").trim()
        if (cleaned.isBlank()) return ""
        val letters = cleaned.filter { it.isLetter() }
        if (letters.length < 4) return ""
        val total = letters.length.toDouble()
        fun share(predicate: (Char) -> Boolean): Double =
            letters.count(predicate) / total

        if (share { it in '\uAC00'..'\uD7AF' || it in '\u1100'..'\u11FF' || it in '\u3130'..'\u318F' } >= 0.30) {
            return "Корейский"
        }
        if (share { it in '\u3040'..'\u30FF' } >= 0.05) return "Японский"
        if (share { it in '\u4E00'..'\u9FFF' } >= 0.30) return "Китайский"
        val cyrCount = letters.count { it in '\u0400'..'\u04FF' }
        if (cyrCount.toDouble() / total >= 0.30) {
            val ukr = letters.count { it in "іїєґІЇЄҐ" }
            return if (ukr > 0 && ukr.toDouble() / cyrCount >= 0.03) "Украинский" else "Русский"
        }
        if (share { it in '\u0590'..'\u05FF' } >= 0.30) return "Иврит"
        if (share { it in '\u0600'..'\u06FF' } >= 0.30) return "Арабский"
        if (share { it in '\u0900'..'\u097F' } >= 0.30) return "Хинди"
        if (share { it in '\u0E00'..'\u0E7F' } >= 0.30) return "Тайский"
        if (share { it in '\u0530'..'\u058F' } >= 0.30) return "Армянский"
        if (share { it in '\u10A0'..'\u10FF' } >= 0.30) return "Грузинский"
        if (share { it in '\u0370'..'\u03FF' } >= 0.30) return "Греческий"

        val lower = cleaned.lowercase()
            .replace(Regex("[’'`´]"), "")
            .replace(Regex("[^\\p{L}]+"), " ")
            .trim()
        if (lower.isBlank()) return ""
        val tokens = lower.split(' ').filter { it.isNotBlank() }
        if (tokens.size < 2) return ""
        val freq = HashMap<String, Int>()
        for (t in tokens) freq[t] = (freq[t] ?: 0) + 1

        val scores = HashMap<String, Int>()
        for ((language, dictionary) in latinWordLists) {
            var score = 0
            for (w in dictionary) {
                val c = freq[w] ?: 0
                if (c > 0) score += minOf(c, 5)
            }
            if (score > 0) scores[language] = score
        }
        // Distinctive characters are a useful tie-breaker but never dominate
        // the real function-word frequency.
        val lowerChars = cleaned.lowercase()
        for ((language, chars) in lyricDiacriticHints) {
            val count = lowerChars.count { it in chars }
            if (count > 0) {
                scores[language] = (scores[language] ?: 0) + minOf(count, 10) * 2
            }
        }
        if (scores.isEmpty()) return ""
        return scores.maxByOrNull { it.value }?.key.orEmpty()
    }

    private fun latinWordScores(words: String): Map<String, Int> {
        if (words.isBlank()) return emptyMap()
        val tokens = words.split(' ').filter { it.isNotBlank() }.toSet()
        if (tokens.isEmpty()) return emptyMap()
        val scores = LinkedHashMap<String, Int>()
        for ((language, dictionary) in latinWordLists) {
            val score = dictionary.count { it in tokens }
            if (score > 0) scores[language] = score
        }
        return scores
    }

    private fun detectUniqueScriptAndDiacritics(joined: String, lower: String): String {
        val letters = joined.filter { it.isLetter() }
        if (letters.isEmpty()) return ""
        val total = letters.length.toDouble()
        fun share(predicate: (Char) -> Boolean): Double =
            letters.count(predicate) / total

        // Rare alphabets must make up at least 30% of the letters, otherwise
        // a single decorative symbol (e.g. "Λ" in "T0X!cΛN†") would falsely
        // classify the whole track as Greek.
        if (share { it in '\uAC00'..'\uD7AF' || it in '\u1100'..'\u11FF' || it in '\u3130'..'\u318F' } >= 0.30) {
            return "Корейский"
        }
        if (share { it in '\u3040'..'\u30FF' } >= 0.30) return "Японский"
        if (share { it in '\u4E00'..'\u9FFF' } >= 0.30) return "Китайский"
        val cyrCount = letters.count { it in '\u0400'..'\u04FF' }
        if (cyrCount.toDouble() / total >= 0.30) {
            val ukr = letters.count { it in "іїєґІЇЄҐ" }
            return if (ukr > 0) "Украинский" else "Русский"
        }
        if (share { it in '\u0590'..'\u05FF' } >= 0.30) return "Иврит"
        if (share { it in '\u0600'..'\u06FF' } >= 0.30) return "Арабский"
        if (share { it in '\u0900'..'\u097F' } >= 0.30) return "Хинди"
        if (share { it in '\u0E00'..'\u0E7F' } >= 0.30) return "Тайский"
        if (share { it in '\u0530'..'\u058F' } >= 0.30) return "Армянский"
        if (share { it in '\u10A0'..'\u10FF' } >= 0.30) return "Грузинский"
        if (share { it in '\u0370'..'\u03FF' } >= 0.30) return "Греческий"

        // Strict language-specific Latin characters (checked before heuristics).
        if (lower.any { it in "șțăîâ" }) return "Румынский"
        if (lower.any { it in "ñ¿¡" }) return "Испанский"
        if (lower.any { it in "ßäöü" }) return "Немецкий"
        if (lower.any { it in "çœèêà" }) return "Французский"
        return ""
    }

    private fun countryLanguage(country: String?): String {
        val key = country.orEmpty().trim().uppercase()
        if (key.isBlank()) return ""
        return countryMap[key].orEmpty()
    }

    private fun genreLanguage(genre: String?): String {
        val g = genre.orEmpty().lowercase()
        if (g.isBlank()) return ""
        return when {
            g.contains("romanian") || g.contains("manele") || g.contains("moldov") ||
                g.contains("румын") || g.contains("молдав") -> "Румынский"
            g.contains("russian") || g.contains("русск") -> "Русский"
            g.contains("ukrain") || g.contains("украин") -> "Украинский"
            g.contains("spanish") || g.contains("latina") || g.contains("latin") ||
                g.contains("reggaeton") || g.contains("flamenco") -> "Испанский"
            g.contains("portuguese") || g.contains("sertanejo") ||
                g.contains("bossa") || g.contains("fado") -> "Португальский"
            g.contains("french") || g.contains("chanson") -> "Французский"
            g.contains("german") || g.contains("schlager") ||
                g.contains("volksmusik") -> "Немецкий"
            g.contains("italian") || g.contains("canzone") -> "Итальянский"
            g.contains("turkish") || g.contains("arabesk") ||
                g.contains("turk") -> "Турецкий"
            g.contains("polish") || g.contains("disco polo") -> "Польский"
            g.contains("japanese") || g.contains("j-pop") -> "Японский"
            g.contains("korean") || g.contains("k-pop") -> "Корейский"
            else -> ""
        }
    }

    private fun latinWordsOf(lower: String): String =
        lower.replace(Regex("[’'`]"), "")
            .replace(Regex("[^\\p{L}]+"), " ")
            .trim()

    fun needsArtistOrigin(title: String? = null, artist: String? = null, album: String? = null): Boolean {
        val joined = listOfNotNull(title, artist, album)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        if (joined.isBlank()) return false
        val lower = joined.lowercase()
        if (detectUniqueScriptAndDiacritics(joined, lower).isNotBlank()) return false
        val scores = latinWordScores(latinWordsOf(lower))
        if (scores.isEmpty()) return true
        val max = scores.values.max()
        return scores.values.count { it == max } > 1
    }

    fun fromCode(code: String): String {
        if (code.isBlank()) return ""
        return codeMap[code.trim().lowercase()] ?: ""
    }

    fun detect(
        title: String? = null,
        artist: String? = null,
        album: String? = null,
        country: String? = null,
        genre: String? = null,
        artistCountry: String? = null
    ): String {
        val cleanedTitle = stripLatinBrackets(title)
        val joined = listOfNotNull(cleanedTitle, artist, album)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        if (joined.isBlank()) return ""
        val lower = joined.lowercase()

        // 1) Cyrillic in the title itself always wins over everything else.
        val cyrTitle = titleCyrillicLanguage(title)
        if (cyrTitle.isNotBlank()) return cyrTitle

        // 2) Quran recitation / Arabic special words (Al-, Ad-, As-, Surat, Quran).
        val arabic = detectArabicRecitation(title, artist, album)
        if (arabic.isNotBlank()) return arabic

        // 3) Other unique scripts / script-specific diacritics, checked on the
        // title first so a Latin artist does not drown out a non-Latin title.
        val titleUnique = if (cleanedTitle.isNotBlank()) {
            detectUniqueScriptAndDiacritics(cleanedTitle, cleanedTitle.lowercase())
        } else ""
        if (titleUnique.isNotBlank()) {
            if (titleUnique != "Русский" && titleUnique != "Украинский") return titleUnique
            // Cyrillic was already handled only for the title; do not let an
            // artist/album script alone force Russian on a Latin title.
        }
        if (cleanedTitle.filter { it.isLetter() }.isEmpty()) {
            val otherUnique = listOfNotNull(artist, album)
                .filter { it.isNotBlank() }
                .map { detectUniqueScriptAndDiacritics(it, it.lowercase()) }
                .firstOrNull { it.isNotBlank() }
                .orEmpty()
            if (otherUnique.isNotBlank()) return otherUnique
        }

        // 4) Latin-script function words + artist country/genre.
        val titleWords = latinWordScores(latinWordsOf(cleanedTitle.lowercase()))
        val allWords = latinWordScores(latinWordsOf(lower))
        val scores = if (titleWords.isNotEmpty()) titleWords else allWords
        val countryLang = countryLanguage(artistCountry).ifBlank { countryLanguage(country) }
        val genreLang = genreLanguage(genre)
        if (scores.isNotEmpty()) {
            val maxScore = scores.values.max()
            val top = scores.filterValues { it == maxScore }.keys.toList()
            if (top.size == 1) return top[0]
            if (countryLang.isNotBlank()) return countryLang
            if (genreLang.isNotBlank()) return genreLang
            // Ambiguous tie without confirmation: do not guess a random language.
            return ""
        }
        if (countryLang.isNotBlank()) return countryLang
        if (genreLang.isNotBlank()) return genreLang

        // 5) Shared diacritics in the title/joined text.
        val diacriticSource = if (cleanedTitle.isNotBlank()) cleanedTitle.lowercase() else lower
        if (diacriticSource.any { it in "ãõ" }) return "Португальский"
        if (diacriticSource.any { it in "ğı" }) return "Турецкий"
        if (diacriticSource.any { it in "łąćęśźż" }) return "Польский"
        if (diacriticSource.any { it in "řěůďťňľĺŕ" }) return "Чешский"
        if (diacriticSource.any { it in "őű" }) return "Венгерский"
        if (diacriticSource.any { it in "áíóú" }) return "Испанский"
        if (diacriticSource.any { it in "éëîïôùûüÿ" }) return "Французский"

        // 6) Latin-script heuristic: English titles/phrases ("In The Woods",
        // "Nobody's bay bay bay") without a better language signal are English.
        val titleLatinLetters = cleanedTitle.filter { it.isLetter() }
        val titleTokens = latinWordsOf(cleanedTitle.lowercase())
            .split(' ').filter { it.length >= 2 && it.all { ch -> ch.code in 97..122 } }
        val joinedLatinTokens = latinWordsOf(lower)
            .split(' ').filter { it.length >= 2 && it.all { ch -> ch.code in 97..122 } }
        if (titleLatinLetters.isNotEmpty() && titleLatinLetters.all { it.code < 128 }) {
            if (titleTokens.size >= 2) return "Английский"
            if (titleTokens.size == 1 && joinedLatinTokens.size >= 3) return "Английский"
        }

        // Insufficient data: never default everything to Russian.
        return ""
    }
}

object FileNameParser {

    private val junkBrackets = Regex(
        "(?i)\\s*[\\[(][^\\])]*(official|lyrics?|audio|video|visualizer|remaster(?:ed)?(?:\\s*\\d{4})?|" +
            "bass\\s*boost(?:ed)?|slowed|reverb|nightcore|sped\\s*up|speed\\s*up|" +
            "single\\s+mix|single\\s+version|radio\\s+edit|original\\s+mix|extended\\s+mix|" +
            "original\\s+motion\\s+picture|motion\\s+picture|soundtrack|\\bost\\b|" +
            "album\\s+version|hq|hd|mv|clip|music video|премьера|клип|премьера клипа|" +
            "лучших\\s+песен|сборник|drivemusic|mp3xa|\\bcover\\b)[^\\])]*[\\])]"
    )
    private val coverBracket = Regex("(?i)\\s*[\\[(]([^\\])]+?)\\s+cover[\\])]")
    private val leadingBracket = Regex("^\\s*[\\[(]([^\\])]{1,80})[\\])]\\s+")
    private val leadingNoiseWords = Regex(
        "(?i)(?:лучших\\s+песен|лучшие\\s+песни|сборник|best|hits|top|bass\\s*boost|" +
            "slowed|reverb|nightcore|speed\\s*up|official|lyrics?|audio|video|clip|" +
            "remaster|single\\s+mix|radio\\s+edit|original\\s+motion\\s+picture|" +
            "soundtrack|\\bost\\b|cover)"
    )
    private val acronymBracket = Regex("^(?:[\\p{L}\\p{N}]\\.){2,}[\\p{L}\\p{N}]?\\.?$")
    private val bracketYear = Regex("\\s*[\\[(]\\s*(?:19[5-9]\\d|20(?:[0-1]\\d|2[0-6]))\\s*[\\])]")
    private val explicitYearRegex = Regex("(?<!\\d)(?:19[5-9]\\d|20(?:[0-1]\\d|2[0-6]))(?!\\d)")
    private val featBrackets = Regex(
        "(?i)\\s*[\\[(](feat\\.?|ft\\.?|with|при участии)[^\\])]*[\\])]"
    )
    private val trackPrefix = Regex("^\\s*\\d{1,3}\\s*[\\.\\-–—\\)]\\s*")
    private val dashSplit = Regex("^(.{2,}?)\\s+[-–—]\\s+(.+)$")
    private val adDomain = Regex(
        "(?i)\\s*[\\[(]?\\s*(?:https?://)?(?:www\\.)?(?:[a-z0-9*_-]+\\.)+(?:me|cc|ru|com|net|org|io|tv|fm|info|biz|xyz|top|site|online|club|link|pro|su|by|kz|ua)\\b/?[^\\s\\])]*\\s*[\\])]?"
    )
    private val techTail = Regex(
        "(?i)(?:\\s*[\\[(]?\\s*(?:audio\\s*cutter|audiocutter|audio\\s*format|audioformat|cutter|convert(?:er)?|lyric\\s+video\\s+from.*|lyrics?\\s+video|official\\s+video|official\\s+audio|music\\s+video|video\\s+clip|клип|премьера\\s+клипа|audio)\\s*[\\])]?\\s*)+$"
    )
    private val techAny = Regex(
        "(?i)\\b(?:audio\\s*cutter|audiocutter|audio\\s*format|audioformat|cutter|convert(?:er)?)\\b"
    )
    private val featTail = Regex("(?i)\\s+(?:feat\\.?|ft\\.?|при участии)\\s+.*$")
    private val unclosedBracket = Regex("\\s*[\\[(\\{][^\\])}]*$")
    private val emptyBrackets = Regex("\\(\\s*\\)|\\[\\s*\\]|\\{\\s*\\}")
    private val searchNoiseWords = Regex(
        "(?i)russian\\s*music\\s*stars|lyrics?\\s*video|" +
            "\\b(?:official\\s+video|official\\s+audio|official)\\b"
    )
    // Junk words that should be stripped from search queries (user-requested).
    private val queryJunkWords = Regex(
        "(?i)\\b(?:группа|песня|трек|музыка|слушать|скачать|полная\\s+версия|full|original|hq|hd)\\b"
    )
    private val unknownToken = Regex(
        "(?i)<\\s*unknown\\s*>|\\bunknown(?:\\s+artist)?\\b|неизвестный\\s+исполнитель"
    )
    private val artistSeparator = Regex(
        "(?i)\\s*(?:,|;|&|×|\\s+x\\s+|\\bfeat\\.?(?=\\s|$)|\\bfeature\\b|\\bft\\.?(?=\\s|$)|(?<=\\s)with(?=\\s)|(?<=\\s)vs\\.?(?=\\s|$))\\s*"
    )
    private val spaces = Regex("\\s+")
    private val backtick = Regex("[`´]")

    private val junkValues = setOf(
        "telegram", "telegram audio", "tg", "audios", "audio", "music", "musik",
        "download", "downloads", "download music", "downloads music", "music download",
        "bluetooth", "audiocutter", "audio cutter", "audioformat", "audio format",
        "unknown", "unknown artist", "unknown title", "<unknown>", "неизвестный исполнитель",
        "без названия", "untitled", "sdcard", "storage", "emulated", "0", "sound",
        "sounds", "voice", "voice notes", "record", "records", "recordings", "rec",
        "whatsapp", "whatsapp audio", "загрузки", "музыка", "аудио", "мои треки",
        "mymusic", "my music", "music files", "файлы", "прочее",
        "без альбома", "нет альбома", "unknown album", "no album", "album unknown",
        "<unknown album>", "неизвестный альбом", "unnamed", "unnamed album",
        "unnamed artist", "unknown_artist"
    )

    private val folderNames = setOf(
        "audios", "audio", "music", "musik", "mymusic", "my music", "music files",
        "telegram", "telegram audio", "tg", "download", "downloads", "download music",
        "downloads music", "music download", "bluetooth", "unnamed", "untitled",
        "sdcard", "storage", "emulated", "0", "whatsapp", "whatsapp audio",
        "recordings", "recording", "rec", "voice", "voice notes", "sounds", "sound",
        "files", "загрузки", "музыка", "аудио", "мои треки", "прочее"
    )

    private val typoPattern = Regex(
        "(?i)\\b(?:camila\\s+cambelo|camila\\s+cabello|the\\s+weeknd|weeknd|" +
            "sean\\s+paul|dualipa|dua\\s+lipa|system\\s+of\\s+a\\s+down|" +
            "linkin\\s+park|imagine\\s+dragons)\\b"
    )

    private fun canonicalTypo(matched: String): String {
        val key = spaces.replace(matched.lowercase(), " ")
        return when (key) {
            "camila cambelo", "camila cabello" -> "Camila Cabello"
            "the weeknd", "weeknd" -> "The Weeknd"
            "sean paul" -> "Sean Paul"
            "dualipa", "dua lipa" -> "Dua Lipa"
            "system of a down" -> "System of a Down"
            "linkin park" -> "Linkin Park"
            "imagine dragons" -> "Imagine Dragons"
            else -> matched
        }
    }

    /** Extracts an explicit year (1950..2026) from a title/album/filename,
     * ignoring years hidden inside remaster/compilation/noise descriptors. */
    fun extractExplicitYear(vararg values: String?): Int {
        for (value in values) {
            if (value.isNullOrBlank()) continue
            var v = stripLeadingNoiseBrackets(value)
            v = v.replace(coverBracket, " ")
            v = v.replace(junkBrackets, " ")
            if (TrackMatcher.isCompilationAlbum(v)) continue
            val match = explicitYearRegex.find(v) ?: continue
            val y = match.value.toIntOrNull() ?: continue
            if (y in 1950..2026) return y
        }
        return 0
    }

    fun extractCoverArtist(value: String): String? {
        val m = coverBracket.find(value) ?: return null
        val artist = sanitize(m.groupValues[1].trim())
        return artist.takeIf { it.isNotBlank() && !isJunk(it) }
    }

    private fun isLeadingNoise(content: String): Boolean {
        val trimmed = content.trim()
        if (leadingNoiseWords.containsMatchIn(trimmed)) return true
        if (acronymBracket.matches(trimmed)) return true
        return false
    }

    private fun stripLeadingNoiseBrackets(input: String): String {
        var s = input
        while (true) {
            val m = leadingBracket.find(s) ?: break
            val content = m.groupValues[1]
            if (!isLeadingNoise(content)) break
            s = leadingBracket.replaceFirst(s, " ")
        }
        return s
    }

    fun parse(displayName: String, path: String): Pair<String, String> {
        var name = displayName
        if (name.isBlank() && path.isNotBlank()) name = path.substringAfterLast('/')
        name = name.substringBeforeLast('.').replace('_', ' ')
        name = sanitize(name)
        val coverArtist = extractCoverArtist(name)
        name = name.replace(coverBracket, " ")
        name = stripLeadingNoiseBrackets(name)
        name = name.replace(junkBrackets, " ")
        name = name.replace(trackPrefix, " ")
        name = name.replace(Regex("(?i)^\\s*\\[?audio\\]?\\s*"), " ")
        name = spaces.replace(name, " ").trim()

        val m = dashSplit.find(name)
        if (m != null) {
            var artist = sanitize(m.groupValues[1].trim())
            var title = sanitize(m.groupValues[2].trim())
            if (artist.all { it.isDigit() } ||
                artist.matches(Regex("(?i)(track|трек|audio)\\s*\\d+"))
            ) {
                artist = ""
            }
            if (title.isBlank()) title = artist
            if (artist.isBlank() || isJunk(artist) || isFolderLike(artist, path)) {
                return title to (coverArtist ?: "")
            }
            return title to artist
        }
        // Cover filenames like "Believer (Romy Wave Cover)" carry the cover
        // artist inside the bracket; pair it with the song title.
        if (coverArtist != null) return name to coverArtist
        // Never use the parent folder name as the artist.
        return name to ""
    }

    /** Last path segment of the parent directory ("/storage/.../Music/a.mp3" -> "Music"). */
    fun folderName(path: String): String =
        path.replace('\\', '/').substringBeforeLast('/', "")
            .substringAfterLast('/').trim()

    /**
     * True when [value] is a known storage folder name or equals the actual
     * parent folder of the track. Such values must never be shown as an album
     * or artist in place of real metadata.
     */
    fun isKnownFolderName(value: String): Boolean =
        value.trim().lowercase() in folderNames

    fun isFolderLike(value: String, path: String = "", includeKnownNames: Boolean = true): Boolean {
        val v = value.trim().lowercase()
        if (v.isBlank()) return false
        if (includeKnownNames && v in folderNames) return true
        val folder = folderName(path).lowercase()
        if (folder.isNotBlank()) {
            if (v == folder || v == folder.replace('_', ' ').trim()) return true
        }
        return false
    }

    private fun stripFolderNames(text: String, path: String): String {
        var s = text
        val names = LinkedHashSet<String>()
        val folder = folderName(path)
        if (folder.isNotBlank()) names.add(folder)
        names.addAll(folderNames)
        for (name in names) {
            if (name.isBlank()) continue
            s = s.replace(
                Regex("(?i)(?<![\\p{L}\\p{N}])" + Regex.escape(name) + "(?![\\p{L}\\p{N}])"),
                " "
            )
        }
        return spaces.replace(s, " ").trim()
    }

    fun cleanForSearch(title: String, path: String = ""): String {
        var t = sanitize(title)
        t = t.replace(coverBracket, " ")
        t = stripLeadingNoiseBrackets(t)
        t = t.replace(featBrackets, " ")
        t = t.replace(junkBrackets, " ")
        t = t.replace(bracketYear, " ")
        t = t.replace(featTail, " ")
        t = t.replace(techTail, " ")
        t = t.replace(techAny, " ")
        t = t.replace(unclosedBracket, " ")
        t = t.replace(searchNoiseWords, " ")
        t = t.replace(queryJunkWords, " ")
        t = t.replace(unknownToken, " ")
        t = t.replace(Regex("[<>]"), " ")
        t = t.replace(emptyBrackets, " ")
        val withoutFolders = stripFolderNames(t, path)
        if (withoutFolders.isNotBlank()) t = withoutFolders
        t = spaces.replace(t, " ").trim()
        if (isJunk(t) || isGenericTitle(t)) return ""
        return t
    }

    fun sanitize(input: String): String {
        var s = input.replace('\\', ' ').replace(backtick, "")
        s = adDomain.replace(s, " ")
        s = techTail.replace(s, " ")
        s = techAny.replace(s, " ")
        s = spaces.replace(s, " ").trim()
        s = typoPattern.replace(s) { canonicalTypo(it.value) }
        return spaces.replace(s, " ").trim()
    }

    fun isBadAlbum(
        album: String,
        path: String = "",
        rejectFolders: Boolean = path.isNotBlank()
    ): Boolean {
        val a = album.trim()
        if (a.isBlank()) return true
        if (isJunk(a) || looksBad(a)) return true
        if (rejectFolders && isFolderLike(a, path, includeKnownNames = true)) return true
        val lower = a.lowercase()
        return lower == "без альбома" || lower == "нет альбома" ||
            lower == "unknown album" || lower == "no album" ||
            lower == "unnamed" || lower == "unedited"
    }

    /** Cleans technical noise but keeps "feat./ft." so contributors are not lost. */
    fun cleanDisplayTitle(title: String): String {
        var t = title.replace(coverBracket, " ")
        t = stripLeadingNoiseBrackets(t)
        t = t.replace(junkBrackets, " ")
        return spaces.replace(sanitize(t), " ").trim()
    }

    fun stripFeat(s: String): String = cleanForSearch(s)

    fun splitArtists(value: String): List<String> {
        val cleaned = sanitize(value)
        if (cleaned.isBlank()) return emptyList()
        val parts = artistSeparator.split(cleaned)
            .map { spaces.replace(it, " ").trim() }
            .filter { it.isNotBlank() && !isJunk(it) }
        return parts.distinctBy { it.lowercase() }
    }

    fun featuredArtists(title: String): List<String> {
        val found = mutableListOf<String>()
        val bracket = Regex("(?i)[\\[(](?:feat\\.?|ft\\.?|with|при участии)\\s+([^\\])]+)[\\])]")
        bracket.findAll(title).forEach { found.addAll(splitArtists(it.groupValues[1])) }
        val tail = Regex("(?i)\\s+(?:feat\\.?|ft\\.?|при участии)\\s+(.+)$").find(title)
        tail?.let { found.addAll(splitArtists(it.groupValues[1])) }
        return found.distinctBy { it.lowercase() }
    }

    fun cleanTitle(title: String): String {
        var t = title.replace(coverBracket, " ")
        t = stripLeadingNoiseBrackets(t)
        t = t.replace(junkBrackets, " ")
        t = t.replace(featBrackets, " ")
        t = t.replace(featTail, " ")
        t = t.replace(unclosedBracket, " ")
        t = t.replace(searchNoiseWords, " ")
        t = t.replace(emptyBrackets, " ")
        return spaces.replace(sanitize(t), " ").trim()
    }

    fun isFileNameLike(title: String, displayName: String): Boolean {
        val base = displayName.substringBeforeLast('.').replace('_', ' ')
            .replace(Regex("\\s+"), " ").trim()
        val t = title.replace(Regex("\\s+"), " ").trim()
        return t.equals(base, true)
    }

    fun isJunk(s: String): Boolean {
        val v = s.trim()
        if (v.isBlank()) return true
        val lower = v.lowercase()
        if (lower in junkValues) return true
        if (lower.startsWith("telegram") || lower.startsWith("audiocutter") ||
            lower.startsWith("audio format") || lower.startsWith("audioformat")
        ) return true
        if (lower.matches(Regex("^[0-9\\s._\\-#]+$"))) return true
        return false
    }

    fun isGenericTitle(s: String): Boolean {
        val v = s.trim()
        if (v.isBlank()) return true
        if (isJunk(v)) return true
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
        if (isJunk(s)) return true
        if (lower.contains("official video") || lower.contains("official audio")) return true
        if (lower.contains("bass boosted") || lower.contains("slowed + reverb")) return true
        if (lower.contains("lyric video") || lower.contains("lyrics video")) return true
        if (Regex("(?i).*\\.(mp3|flac|wav|ogg|m4a|aac|opus)$").matches(s.trim())) return true
        return false
    }
}
