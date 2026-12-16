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
    val isManuallyEdited: Boolean = false
) {
    val hasData: Boolean
        get() = title.isNotBlank() || artist.isNotBlank() || album.isNotBlank() ||
                year > 0 || genre.isNotBlank()

    /** Native tags are good enough to skip all network requests. */
    val hasCompleteNativeData: Boolean
        get() = title.isNotBlank() && artist.isNotBlank() && album.isNotBlank() &&
                year > 0 && coverPath.isNotBlank()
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
                            isManuallyEdited = o.optBoolean("isManuallyEdited", false)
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

    fun hasCompleteNativeData(uri: String): Boolean {
        initIfNeeded()
        synchronized(lock) {
            val meta = map[uri] ?: return false
            return meta.hasCompleteNativeData &&
                java.io.File(meta.coverPath).exists() &&
                !FileNameParser.isJunk(meta.title) &&
                !FileNameParser.isJunk(meta.artist) &&
                !FileNameParser.isJunk(meta.album) &&
                !FileNameParser.looksBad(meta.title) &&
                !FileNameParser.isGenericTitle(meta.title) &&
                !FileNameParser.looksBad(meta.artist) &&
                !FileNameParser.looksBad(meta.album)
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

    /** Marks a track as processed online even if nothing was found. */
    fun markNotFound(uri: String, save: Boolean = true) {
        put(uri, TrackMeta(source = SOURCE_NONE, updatedAt = System.currentTimeMillis()), save)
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
        "ID" to "Индонезийский", "IDN" to "Индонезийский"
    )

    const val UNKNOWN = "Язык не определён"

    val all: List<String> = listOf(
        "Русский", "Английский", "Испанский", "Французский", "Немецкий",
        "Румынский", "Итальянский", "Португальский", "Украинский", "Польский",
        "Турецкий", "Корейский", "Японский", "Китайский", "Арабский",
        "Греческий", "Иврит", "Нидерландский", "Шведский", "Норвежский",
        "Датский", "Финский", "Чешский", "Венгерский", "Болгарский",
        "Сербский", "Хорватский", "Словацкий", "Словенский", "Литовский",
        "Латышский", "Эстонский", "Грузинский", "Армянский", "Азербайджанский",
        "Казахский", "Узбекский", "Тайский", "Хинди", "Вьетнамский",
        "Индонезийский"
    )

    private fun detectLatinLanguage(words: String): String {
        if (words.isBlank()) return ""
        val tokens = words.split(' ').filter { it.isNotBlank() }.toSet()
        if (tokens.isEmpty()) return ""
        fun score(vararg list: String): Int = list.count { it in tokens }

        val languages = listOf(
            "Английский" to score(
                "i", "you", "the", "and", "love", "night", "my", "me", "we", "she",
                "he", "they", "dont", "is", "are", "was", "were", "with", "for",
                "this", "that", "what", "when", "where", "how", "why", "to", "of",
                "in", "on", "it", "be", "not", "have", "has", "had", "can", "will",
                "just", "like", "want", "feel", "heart", "baby", "tonight", "forever",
                "know", "go", "been", "from", "at", "as", "but", "or", "so", "if",
                "all", "no", "yes", "oh", "hey", "stay", "time"
            ),
            "Испанский" to score(
                "que", "uno", "una", "los", "las", "por", "para", "con", "del",
                "corazon", "corazón", "amor", "vida", "noche", "fuego", "bailar",
                "es", "son", "como", "pero", "todo", "nada", "mi", "tu", "te",
                "yo", "quiero", "amo", "sin", "ti", "solo", "toca",
                "mucho", "poco", "aqui", "aquí", "siempre", "nunca", "bien",
                "loco", "loca", "beso", "besos"
            ),
            "Французский" to score(
                "le", "les", "des", "une", "dans", "pour", "avec", "vous",
                "nous", "je", "pas", "quoi", "coeur", "cœur", "amour", "nuit",
                "et", "est", "suis", "mon", "ma", "mes", "ce", "cette", "qui",
                "sur", "sans", "elle", "bonjour", "merci", "toujours", "jamais",
                "aime", "toi", "moi", "bien", "tres", "très", "monde"
            ),
            "Немецкий" to score(
                "der", "die", "das", "und", "ich", "nicht", "mit", "ein",
                "eine", "liebe", "nacht", "mein", "dein", "bist", "ist", "wir",
                "ihr", "sie", "auf", "für", "von", "zu", "den", "dem", "du",
                "hast", "willst", "kannst", "mich", "dich", "dir", "mir",
                "kein", "keine", "oder", "aber", "immer", "nie", "herz",
                "schön", "schon", "zeit", "welt", "leben"
            ),
            "Румынский" to score(
                "și", "sunt", "este", "nu", "pe", "cu", "pentru", "iubire",
                "iubesc", "noapte", "eu", "te", "în", "din", "ce", "mai",
                "dragoste", "inima", "inimă", "vreau", "știu", "stiu", "doi",
                "frumoasa", "frumoasă", "ochii", "tine", "mine", "viața",
                "viata", "azi", "mereu", "niciodata", "niciodată", "dor"
            ),
            "Итальянский" to score(
                "il", "lo", "gli", "che", "sono", "amore", "notte", "ciao",
                "bella", "bello", "della", "dello", "degli", "delle", "non",
                "sei", "mio", "mia", "tuo", "tua", "voglio", "cuore", "sempre",
                "mai", "perché", "perche", "questo", "questa", "anche", "più",
                "piu", "bene", "grazie", "mondo", "vita", "solo", "tutto"
            ),
            "Португальский" to score(
                "não", "nao", "você", "voce", "meu", "minha", "coração",
                "coracao", "obrigado", "muito", "bem", "estou", "sou", "ela",
                "ele", "já", "so", "só", "tudo", "nada", "amor", "noite",
                "saudade", "quero", "sempre", "nunca"
            )
        )
        val best = languages.maxByOrNull { it.second } ?: return ""
        return if (best.second >= 1) best.first else ""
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
        // 2) Characteristic words for Latin-script languages (scored, not first-match).
        val words = lower.replace(Regex("[’'`]"), "")
            .replace(Regex("[^\\p{L}]+"), " ")
            .trim()
        val wordLang = detectLatinLanguage(words)
        if (wordLang.isNotBlank()) return wordLang

        // 3) Distinctive Latin diacritics.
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
        "(?i)\\s*[\\[(][^\\])]*(official|lyrics?|audio|video|visualizer|remaster(ed)?|hq|hd|mv|clip|music video|radio edit|original mix|extended mix|single version|album version|премьера|клип|премьера клипа|drivemusic|mp3xa)[^\\])]*[\\])]"
    )
    private val featBrackets = Regex(
        "(?i)\\s*[\\[(](feat\\.?|ft\\.?|with|при участии)[^\\])]*[\\])]"
    )
    private val trackPrefix = Regex("^\\s*\\d{1,3}\\s*[\\.\\-–—\\)]\\s*")
    private val dashSplit = Regex("^(.{2,}?)\\s+[-–—]\\s+(.+)$")
    private val adDomain = Regex(
        "(?i)\\s*[\\[(]?\\s*(?:https?://)?(?:www\\.)?[a-z0-9][a-z0-9-]{1,40}\\.(?:me|cc|ru|com|net|org|io|tv|fm|info|biz|xyz|top|site|online|club|link|pro|su|by|kz|ua)\\b/?[^\\s\\])]*\\s*[\\])]?"
    )
    private val techTail = Regex(
        "(?i)(?:\\s*[\\[(]?\\s*(?:audio\\s*cutter|audiocutter|audio\\s*format|audioformat|cutter|convert(?:er)?|lyric\\s+video\\s+from.*|lyrics?\\s+video|official\\s+video|official\\s+audio|music\\s+video|video\\s+clip|клип|премьера\\s+клипа|audio)\\s*[\\])]?\\s*)+$"
    )
    private val techAny = Regex(
        "(?i)\\b(?:audio\\s*cutter|audiocutter|audio\\s*format|audioformat|cutter|convert(?:er)?)\\b"
    )
    private val featTail = Regex("(?i)\\s+(?:feat\\.?|ft\\.?|при участии)\\s+.*$")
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
        "mymusic", "my music", "music files", "файлы", "прочее"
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

    fun parse(displayName: String, path: String): Pair<String, String> {
        var name = displayName
        if (name.isBlank() && path.isNotBlank()) name = path.substringAfterLast('/')
        name = name.substringBeforeLast('.').replace('_', ' ')
        name = sanitize(name)
        name = name.replace(junkBrackets, " ")
        name = name.replace(trackPrefix, " ")
        name = name.replace(Regex("(?i)^\\s*\\[?audio\\]?\\s*"), " ")
        name = spaces.replace(name, " ").trim()

        val folder = path.substringBeforeLast('/', "").substringAfterLast('/').trim()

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
            if (artist.isBlank() || isJunk(artist)) {
                return title to folderArtist(folder)
            }
            return title to artist
        }
        return name to folderArtist(folder)
    }

    fun cleanForSearch(title: String): String {
        var t = sanitize(title)
        t = t.replace(featBrackets, " ")
        t = t.replace(junkBrackets, " ")
        t = t.replace(featTail, " ")
        t = t.replace(techTail, " ")
        t = t.replace(techAny, " ")
        t = spaces.replace(t, " ").trim()
        return t
    }

    fun sanitize(input: String): String {
        var s = input.replace(backtick, "")
        s = adDomain.replace(s, " ")
        s = techTail.replace(s, " ")
        s = techAny.replace(s, " ")
        s = spaces.replace(s, " ").trim()
        s = typoPattern.replace(s) { canonicalTypo(it.value) }
        return spaces.replace(s, " ").trim()
    }

    /** Cleans technical noise but keeps "feat./ft." so contributors are not lost. */
    fun cleanDisplayTitle(title: String): String {
        var t = title.replace(junkBrackets, " ")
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
        var t = title.replace(featBrackets, " ")
        t = t.replace(featTail, " ")
        return spaces.replace(sanitize(t), " ").trim()
    }

    private fun folderArtist(folder: String): String {
        val f = folder.trim()
        if (f.isBlank()) return ""
        if (isJunk(f)) return ""
        if (f.matches(Regex("^\\d+$"))) return ""
        return f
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
