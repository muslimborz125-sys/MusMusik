package com.musmusik.app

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
        "inh" to "Ингушский",
        "kaz" to "Казахский",
        "uzb" to "Узбекский",
        "tha" to "Тайский",
        "hin" to "Хинди",
        "vie" to "Вьетнамский",
        "ind" to "Индонезийский"
    )

    const val INSTRUMENTAL = "Инструментал"
    const val UNKNOWN = "Неизвестен"

    val all: List<String> = listOf(
        "Русский", "Английский", "Испанский", "Французский", "Немецкий",
        "Румынский", "Молдавский", "Итальянский", "Португальский", "Украинский",
        "Белорусский", "Польский", "Турецкий", "Татарский", "Башкирский",
        "Ингушский", "Киргизский", "Таджикский", "Персидский", "Корейский", "Японский",
        "Китайский", "Арабский", "Греческий", "Иврит", "Нидерландский",
        "Шведский", "Норвежский", "Датский", "Финский", "Чешский",
        "Венгерский", "Болгарский", "Сербский", "Хорватский", "Словацкий",
        "Словенский", "Литовский", "Латышский", "Эстонский", "Грузинский",
        "Армянский", "Азербайджанский", "Казахский", "Узбекский", "Тайский",
        "Хинди", "Вьетнамский", "Индонезийский", INSTRUMENTAL, UNKNOWN
    )

    data class LanguageGuess(
        val language: String,
        val confidence: Double,
        val method: String,
        val alternatives: List<String> = emptyList()
    )

    private val bracketSegment = safeRegex("\\[[^\\]]*\\]|\\([^)]*\\)|\\{[^}]*\\}")
    // Ingush self-designation "Г1алг1ай" / "ГIалгIай" (palochka or digit 1
    // variants). It shares Cyrillic letters with Russian, so check it before
    // generic Cyrillic fallback.
    private val ingushMarker = safeRegex("(?iu)г[1iіӏl]алг[1iіӏl]ай")
    private val arabicRecitationWords = safeRegex(
        "(?iu)\\b(?:surat|surah|suurat|quran|qur'an|qur’an|koran|juz|ayat|ayah)\\b"
    )
    private val arabicNamePrefix = safeRegex("(?iu)(?:^|\\s)(?:al|ad|as|ash|at|ar|an|az)-[\\p{L}]+")
    private val reciterMarkers = safeRegex(
        "(?iu)\\b(?:abdullah|abdul|abdur|sheikh|shaykh|qari|qori|reciter|recitation|" +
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

    fun isIngushText(text: String?): Boolean =
        !text.isNullOrBlank() && ingushMarker.containsMatchIn(text)

    /** Priority 1: Cyrillic in the song title itself locks the language. */
    fun titleCyrillicLanguage(title: String?): String {
        val cleaned = stripLatinBrackets(title)
        val letters = cleaned.filter { it.isLetter() }
        if (letters.isEmpty()) return ""
        val cyr = cleaned.count { it in '\u0400'..'\u04FF' }
        if (cyr <= 0) return ""
        if (ingushMarker.containsMatchIn(cleaned)) return "Ингушский"
        if (cleaned.any { it in "ўЎ" }) return "Белорусский"
        val srp = cleaned.count { it in "ђјљњћџЂЈЉЊЋЏ" }
        if (srp > 0 && srp.toDouble() / cyr >= 0.03) return "Сербский"
        val ukr = cleaned.count { it in "іїєґІЇЄҐ" }
        return if (ukr > 0 && ukr.toDouble() / cyr >= 0.02) "Украинский" else "Русский"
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
            Regex("(?iu)\\b(?:al|ad|as)-").containsMatchIn(t)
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


    private val lyricSyncedTags = safeRegex("\\[[^\\]]*\\]")

    private val instrumentalWords = safeRegex(
        "(?iu)(?<![\\p{L}])(?:instrumental|инструментал(?:ьный|ьная)?|karaoke|караоке|backing\\s*track|minus\\s*one|минус(?:овка)?)(?![\\p{L}])"
    )

    /** Explicit instrumental markers only; lack of lyrics alone is not proof. */
    fun isInstrumental(title: String? = null, album: String? = null, genre: String? = null): Boolean {
        val text = listOfNotNull(title, album, genre).joinToString(" ")
        if (text.isBlank()) return false
        return instrumentalWords.containsMatchIn(text)
    }

    private fun scriptLanguages(letters: CharSequence): List<Pair<String, Double>> {
        if (letters.isEmpty()) return emptyList()
        val total = letters.length.toDouble()
        fun share(predicate: (Char) -> Boolean): Double = letters.count(predicate) / total
        val out = ArrayList<Pair<String, Double>>()
        val ko = share { it in '\uAC00'..'\uD7AF' || it in '\u1100'..'\u11FF' || it in '\u3130'..'\u318F' }
        val ja = share { it in '\u3040'..'\u30FF' }
        val zh = share { it in '\u4E00'..'\u9FFF' }
        if (ko >= 0.30) out.add("Корейский" to 0.95)
        if (ja >= 0.10) out.add("Японский" to 0.93)
        else if (zh >= 0.30) out.add("Китайский" to 0.93)
        val cyrCount = letters.count { it in '\u0400'..'\u04FF' }
        if (cyrCount.toDouble() / total >= 0.30) {
            val cyrText = letters.filter { it in '\u0400'..'\u04FF' }
            val ukr = cyrText.count { it in "іїєґІЇЄҐ" }
            val bel = cyrText.count { it in "ўЎ" }
            val srp = cyrText.count { it in "ђјљњћџЂЈЉЊЋЏ" }
            val lang = when {
                bel > 0 && bel.toDouble() / cyrCount >= 0.02 -> "Белорусский"
                srp > 0 && srp.toDouble() / cyrCount >= 0.03 -> "Сербский"
                ukr > 0 && ukr.toDouble() / cyrCount >= 0.02 -> "Украинский"
                else -> "Русский"
            }
            out.add(lang to 0.93)
        }
        if (share { it in '\u0590'..'\u05FF' } >= 0.30) out.add("Иврит" to 0.93)
        if (share { it in '\u0600'..'\u06FF' } >= 0.30) out.add("Арабский" to 0.93)
        if (share { it in '\u0900'..'\u097F' } >= 0.30) out.add("Хинди" to 0.93)
        if (share { it in '\u0E00'..'\u0E7F' } >= 0.30) out.add("Тайский" to 0.93)
        if (share { it in '\u0530'..'\u058F' } >= 0.30) out.add("Армянский" to 0.93)
        if (share { it in '\u10A0'..'\u10FF' } >= 0.30) out.add("Грузинский" to 0.93)
        if (share { it in '\u0370'..'\u03FF' } >= 0.30) out.add("Греческий" to 0.93)
        return out
    }

    /**
     * Detailed lyric-based detection. Returns the primary language, its
     * confidence, the method and any other clearly present languages (mixed
     * Russian/English choruses, bilingual songs, etc.).
     */
    fun detectFromLyricsDetailed(raw: String?): LanguageGuess {
        if (raw.isNullOrBlank()) return LanguageGuess("", 0.0, "no_lyrics")
        val cleaned = lyricSyncedTags.replace(raw, " ").trim()
        if (cleaned.isBlank()) return LanguageGuess("", 0.0, "no_lyrics")
        val letters = cleaned.filter { it.isLetter() }
        if (letters.length < 4) return LanguageGuess("", 0.0, "too_short")

        val scores = LinkedHashMap<String, Double>()
        if (ingushMarker.containsMatchIn(cleaned)) scores["Ингушский"] = 95.0
        val script = scriptLanguages(letters)
        for ((lang, conf) in script) scores[lang] = maxOf(scores[lang] ?: 0.0, conf * 100.0)

        val lower = cleaned.lowercase()
            .replace(Regex("[’'`´]"), "")
            .replace(Regex("[^\\p{L}]+"), " ")
            .trim()
        val tokens = if (lower.isBlank()) emptyList() else lower.split(' ').filter { it.isNotBlank() }
        if (tokens.size >= 2) {
            val freq = HashMap<String, Int>()
            for (t in tokens) freq[t] = (freq[t] ?: 0) + 1
            for ((language, dictionary) in latinWordLists) {
                var score = 0
                for (w in dictionary) {
                    val c = freq[w] ?: 0
                    if (c > 0) score += minOf(c, 5)
                }
                if (score > 0) scores[language] = (scores[language] ?: 0.0) + score * 3.0
            }
            val lowerChars = cleaned.lowercase()
            for ((language, chars) in lyricDiacriticHints) {
                val count = lowerChars.count { it in chars }
                if (count > 0) scores[language] = (scores[language] ?: 0.0) + minOf(count, 10) * 4.0
            }
        }
        if (scores.isEmpty()) return LanguageGuess("", 0.0, "lyrics_unknown")
        val sorted = scores.entries.sortedByDescending { it.value }
        val top = sorted.first()
        val second = sorted.getOrNull(1)
        val totalScore = sorted.sumOf { it.value }.coerceAtLeast(1.0)
        val share = top.value / totalScore
        val margin = if (second == null) 1.0 else (top.value - second.value) / top.value
        val confidence = when {
            top.value >= 80.0 -> 0.90
            top.value >= 16.0 && margin >= 0.25 -> 0.82
            top.value >= 6.0 -> 0.68
            else -> 0.45
        }
        val alternatives = ArrayList<String>()
        alternatives.add(top.key)
        for (e in sorted.drop(1)) {
            if (alternatives.size >= 2) break
            if (e.value >= 4.0 && e.value / top.value >= 0.25) alternatives.add(e.key)
        }
        // A very ambiguous Latin-only result should not be presented as fact.
        val language = if (top.value < 3.0 || (share < 0.45 && margin < 0.15)) "" else top.key
        return LanguageGuess(
            language = language,
            confidence = if (language.isBlank()) 0.0 else confidence,
            method = "lyrics",
            alternatives = if (language.isBlank()) emptyList() else alternatives
        )
    }

    /** Detect language strictly from actual song lyrics text (primary language). */
    fun detectFromLyrics(raw: String?): String = detectFromLyricsDetailed(raw).language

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
        if (ingushMarker.containsMatchIn(joined)) return "Ингушский"
        val script = scriptLanguages(letters)
        if (script.isNotEmpty()) return script.maxByOrNull { it.second }?.first.orEmpty()
        if (lower.any { it in "șțăîâ" }) return "Румынский"
        if (lower.any { it in "ñ¿¡" }) return "Испанский"
        if (lower.any { it in "ßäöü" }) return "Немецкий"
        if (lower.any { it in "çœèêà" }) return "Французский"
        return ""
    }

    private fun latinWordsOf(lower: String): String =
        lower.replace(Regex("[’'`]"), "")
            .replace(Regex("[^\\p{L}]+"), " ")
            .trim()

    /**
     * Kept for binary compatibility. Language is never inferred from the
     * artist's country of origin; this function always returns false.
     */
    @Deprecated("Country of origin is not a language signal")
    fun needsArtistOrigin(title: String? = null, artist: String? = null, album: String? = null): Boolean = false

    fun fromCode(code: String): String {
        if (code.isBlank()) return ""
        return codeMap[code.trim().lowercase()] ?: ""
    }

    /**
     * Language guess with independent confidence. Neither country nor artist
     * origin is used. Explicit instrumental markers win. Weak Latin-script
     * guesses get low confidence so callers can mark them as needing review.
     */
    fun detectWithConfidence(
        title: String? = null,
        artist: String? = null,
        album: String? = null,
        genre: String? = null,
        originalTitle: String? = null
    ): LanguageGuess {
        if (isInstrumental(title, album, genre) || isInstrumental(originalTitle, album, genre)) {
            return LanguageGuess(INSTRUMENTAL, 0.85, "instrumental_marker")
        }
        val cyrTitle = titleCyrillicLanguage(title)
        if (cyrTitle.isNotBlank()) {
            return LanguageGuess(cyrTitle, 0.82, "title_script")
        }
        val cyrOriginal = titleCyrillicLanguage(originalTitle)
        if (cyrOriginal.isNotBlank()) {
            return LanguageGuess(cyrOriginal, 0.82, "title_script")
        }
        val arabic = detectArabicRecitation(title, artist, album)
        if (arabic.isNotBlank()) return LanguageGuess(arabic, 0.85, "arabic_recitation")

        val cleanedTitle = stripLatinBrackets(title)
        val titleLetters = cleanedTitle.filter { it.isLetter() }
        if (titleLetters.isNotEmpty()) {
            val script = scriptLanguages(titleLetters)
            if (script.isNotEmpty()) {
                val top = script.maxByOrNull { it.second }!!
                val alts = script.filter { it.first != top.first }.map { it.first }
                // A script in the title is strong evidence but not a vocal/lyrics
                // confirmation; keep it at HIGH confidence, not CONFIRMED.
                return LanguageGuess(top.first, minOf(top.second, 0.82), "title_script", alts)
            }
            val lowerTitle = cleanedTitle.lowercase()
            val diacritic = detectUniqueScriptAndDiacritics(cleanedTitle, lowerTitle)
            if (diacritic.isNotBlank()) {
                return LanguageGuess(diacritic, 0.72, "title_diacritics")
            }
            val titleWords = latinWordScores(latinWordsOf(lowerTitle))
            if (titleWords.isNotEmpty()) {
                val sorted = titleWords.entries.sortedByDescending { it.value }
                val top = sorted.first()
                val second = sorted.getOrNull(1)
                val unambiguous = second == null || top.value >= second.value + 2
                if (top.value >= 2 && unambiguous) {
                    val conf = if (top.value >= 4) 0.78 else if (top.value >= 3) 0.68 else 0.58
                    return LanguageGuess(top.key, conf, "title_words")
                }
                if (top.value >= 1 && second != null && top.value == second.value) {
                    return LanguageGuess("", 0.0, "title_ambiguous")
                }
            }
        }

        // Fall back to the album name only when the title has no letters.
        // Artist names are intentionally not used for Latin-script guessing:
        // an English artist name says nothing about the vocal language.
        if (titleLetters.isEmpty()) {
            val cleanedAlbum = stripLatinBrackets(album)
            val albumLetters = cleanedAlbum.filter { it.isLetter() }
            if (albumLetters.isNotEmpty()) {
                val script = scriptLanguages(albumLetters)
                if (script.isNotEmpty()) {
                    val top = script.maxByOrNull { it.second }!!
                    return LanguageGuess(top.first, minOf(top.second * 0.85, 0.76), "album_script")
                }
            }
        }
        return LanguageGuess("", 0.0, "unknown")
    }

    /** Compatibility helper; country/artist origin are never accepted as signals. */
    fun detect(
        title: String? = null,
        artist: String? = null,
        album: String? = null,
        genre: String? = null
    ): String = detectWithConfidence(title, artist, album, genre).language
}
