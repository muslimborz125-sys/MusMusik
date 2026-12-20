package com.musmusik.app

import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Strict metadata matching helpers. Online candidates are accepted only when
 * both the duration and the normalized title/artist match well enough.
 *
 * Duration tolerance is intentionally relaxed to ±12 seconds because different
 * releases/remasters often differ slightly, and we still rely on title/artist
 * matching to avoid wrong merges.
 */
object TrackMatcher {

    const val MAX_DURATION_DIFF_MS = 12000L
    private const val MIN_SIMILARITY = 0.75

    private val compilationRegex = safeRegex(
        "(?i)(?:\\bhits\\b|\\bbest\\s+of\\b|\\bbest\\b|\\bgreatest\\b|" +
            "\\bcollection\\b|\\bcompilation\\b|\\bplaylist\\b|" +
            "\\bvarious\\s+artists\\b|\\bsoundtrack\\b|саундтрек|музыка\\s+из|" +
            "сборник|хиты|лучших\\s+песен|лучшие\\s+песни|любимые\\s+песни|" +
            "\\btop\\s*\\d+\\b|\\bremaster(?:ed)?\\b|\\bost\\b|" +
            "\\bcovers?\\b|\\btribute\\b|" +
            "(?:^|\\s)(?:40|50|100)(?:$|\\s))"
    )
    private val bagOfWordsStopWords = setOf(
        "the", "a", "an", "and", "of", "feat", "ft", "with", "группа", "group"
    )

    private val bracketRegex = safeRegex("\\([^)]*\\)|\\[[^\\]]*\\]|\\{[^}]*\\}")
    private val featRegex = safeRegex(
        "(?i)\\b(feat(?:uring)?|ft|при участии|с участием)\\b.*$"
    )
    private val noiseSuffix = safeRegex(
        "(?i)(?:\\s+(?:official|video|audio|lyrics?|visualizer|remaster(?:ed)?|" +
            "radio edit|original mix|extended mix|extended|single version|album version|" +
            "bass boosted|slowed|reverb|nightcore|speed up|hq|hd|mv|clip))+$"
    )
    private val combining = safeRegex("\\p{Mn}+")
    private val punctuation = safeRegex("[^\\p{L}\\p{N}\\s]+")
    private val apostrophes = safeRegex("[’'`´]")
    private val spaces = safeRegex("\\s+")

    fun normalize(input: String): String {
        if (input.isBlank()) return ""
        var s = bracketRegex.replace(input, " ")
        s = featRegex.replace(s, " ")
        s = Normalizer.normalize(s, Normalizer.Form.NFKD)
        s = combining.replace(s, "")
        s = apostrophes.replace(s, "")
        s = s.lowercase()
        s = punctuation.replace(s, " ")
        s = spaces.replace(s, " ").trim()
        val stripped = spaces.replace(noiseSuffix.replace(s, " "), " ").trim()
        return stripped.ifBlank { s }
    }

    fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            val ca = a[i - 1]
            for (j in 1..b.length) {
                val cost = if (ca == b[j - 1]) 0 else 1
                cur[j] = min(min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            val tmp = prev
            prev = cur
            cur = tmp
        }
        return prev[b.length]
    }

    private fun tokens(s: String): Set<String> =
        s.split(' ').filter { it.length > 1 }.toSet()

    fun bagTokens(s: String): Set<String> =
        normalize(s).split(' ').filter { it.length > 1 && it !in bagOfWordsStopWords }.toSet()

    /** Order-independent word overlap (bag of words), used for glued artist+title names. */
    fun bagOfWordsSimilarity(a: String, b: String): Double {
        val ta = bagTokens(a)
        val tb = bagTokens(b)
        if (ta.isEmpty() || tb.isEmpty()) return 0.0
        val common = ta.count { it in tb }
        return common.toDouble() / max(ta.size, tb.size)
    }

    fun bagOfWordsMatches(a: String, b: String, minSimilarity: Double = 0.60): Boolean =
        bagOfWordsSimilarity(a, b) >= minSimilarity

    fun containsAllTokens(container: String, phrase: String): Boolean {
        val ct = bagTokens(container)
        val pt = bagTokens(phrase)
        if (pt.isEmpty() || ct.isEmpty()) return false
        return pt.all { it in ct }
    }

    fun isCompilationAlbum(album: String): Boolean =
        album.isNotBlank() && compilationRegex.containsMatchIn(album.lowercase())

    fun similarity(a: String, b: String): Double {
        if (a.isBlank() || b.isBlank()) return 0.0
        if (a == b) return 1.0
        val lev = 1.0 - levenshtein(a, b).toDouble() / max(a.length, b.length)
        val ta = tokens(a)
        val tb = tokens(b)
        val token = if (ta.isEmpty() || tb.isEmpty()) {
            0.0
        } else {
            val common = ta.count { it in tb }
            common.toDouble() / max(ta.size, tb.size)
        }
        var result = max(lev, token)
        if (ta.isNotEmpty() && tb.isNotEmpty() &&
            (ta.containsAll(tb) || tb.containsAll(ta)) &&
            min(ta.size, tb.size) >= 2
        ) {
            result = max(result, 0.8)
        }
        return result
    }

    fun titleMatches(queryTitle: String, candidateTitle: String): Boolean {
        val a = normalize(queryTitle)
        val b = normalize(candidateTitle)
        if (a.isBlank() || b.isBlank()) return false
        if (a == b) return true
        return similarity(a, b) >= MIN_SIMILARITY
    }

    fun artistMatches(queryArtist: String, candidateArtist: String): Boolean {
        val a = normalize(queryArtist)
        val b = normalize(candidateArtist)
        if (a.isBlank()) return true
        if (b.isBlank()) return false
        if (a == b) return true
        val ta = tokens(a)
        val tb = tokens(b)
        if (ta.isNotEmpty() && tb.isNotEmpty() &&
            (ta.containsAll(tb) || tb.containsAll(ta))
        ) {
            val shorter = if (ta.size <= tb.size) ta else tb
            if (shorter.sumOf { it.length } >= 3) return true
        }
        return similarity(a, b) >= MIN_SIMILARITY
    }

    fun durationMatches(fileDurationMs: Long, candidateDurationMs: Long): Boolean {
        if (candidateDurationMs <= 0L) return false
        // Unknown local duration (MediaStore did not provide it) should not
        // discard an otherwise exact title+artist match.
        if (fileDurationMs <= 0L) return true
        return abs(fileDurationMs - candidateDurationMs) <= MAX_DURATION_DIFF_MS
    }

    /** Handles names without a dash, e.g. "Carly Rae Jepsen Call Me Maybe". */
    private fun combinedPhraseMatch(
        queryTitle: String,
        queryArtist: String,
        candidate: Candidate
    ): Boolean {
        val combined = normalize("$queryTitle $queryArtist")
        val title = normalize(candidate.title)
        val artist = normalize(candidate.artist)
        if (title.isBlank()) return false
        if (!containsAllTokens(combined, title)) return false
        if (artist.isNotBlank() && !containsAllTokens(combined, artist)) return false
        return true
    }

    fun isVersioned(title: String): Boolean = Regex(
        "(?i)\\b(remix|rmx|slowed|reverb|speed\\s*up|sped\\s*up|nightcore|cover|live|acoustic|instrumental|karaoke|edit|mix|version)\\b"
    ).containsMatchIn(title)

    fun isAcceptable(
        queryTitle: String,
        queryArtist: String,
        fileDurationMs: Long,
        candidate: Candidate
    ): Boolean {
        if (candidate.title.isBlank()) return false
        if (!durationMatches(fileDurationMs, candidate.durationMs)) return false
        val normalTitle = titleMatches(queryTitle, candidate.title)
        val normalArtist = queryArtist.isBlank() || artistMatches(queryArtist, candidate.artist)
        if (normalTitle && normalArtist) return true
        // Hard anti-spoof: when the file already has a valid artist, a candidate
        // by another main artist must never be accepted through the combined
        // phrase fallback ("Кристина Орбакайте" -> "Xcho", etc.).
        if (queryArtist.isNotBlank()) return false
        return combinedPhraseMatch(queryTitle, queryArtist, candidate)
    }

    fun score(
        queryTitle: String,
        queryArtist: String,
        fileDurationMs: Long,
        candidate: Candidate
    ): Double {
        val nt = normalize(queryTitle)
        val nct = normalize(candidate.title)
        val titleSim = if (nt.isBlank() || nct.isBlank()) 0.0 else similarity(nt, nct)
        val na = normalize(queryArtist)
        val artistSim = if (na.isBlank()) {
            0.85
        } else {
            val nca = normalize(candidate.artist)
            if (nca.isBlank()) 0.0 else {
                val s = similarity(na, nca)
                if (artistMatches(na, nca)) max(s, 0.8) else s
            }
        }
        val durScore = if (fileDurationMs > 0L && candidate.durationMs > 0L) {
            val diff = abs(fileDurationMs - candidate.durationMs).toDouble()
            (1.0 - (diff / MAX_DURATION_DIFF_MS).coerceIn(0.0, 1.0) * 0.5)
        } else 0.0
        var s = titleSim * 0.55 + artistSim * 0.30 + durScore * 0.15
        if (candidate.year in 1850..2100) s += 0.01
        if (candidate.coverUrl.isNotBlank()) s += 0.01
        if (isCompilationAlbum(candidate.album)) s -= 0.25
        return s
    }
}
