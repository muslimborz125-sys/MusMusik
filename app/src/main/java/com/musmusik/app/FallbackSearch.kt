package com.musmusik.app

import org.json.JSONObject
import kotlin.math.abs

/**
 * Stage 4 fallback: fuzzy catalog search by cleaned title/artist when acoustic
 * fingerprinting is unavailable or produced no match.
 *
 * Uses MusicBrainz Search (throttled, keyless) and keyless iTunes Search.
 * Candidate acceptance requires:
 *  - cleaned title/artist fuzzy match;
 *  - duration tolerance of ±3 seconds when both sides know the duration.
 */
object FallbackSearch {
    const val DURATION_TOLERANCE_MS = 3000L

    fun durationMatches(fileDurationMs: Long, candidateDurationMs: Long): Boolean {
        if (candidateDurationMs <= 0L) return false
        if (fileDurationMs <= 0L) return true
        return abs(fileDurationMs - candidateDurationMs) <= DURATION_TOLERANCE_MS
    }

    fun isAcceptable(
        cleanTitle: String,
        cleanArtist: String,
        fileDurationMs: Long,
        candidate: Candidate
    ): Boolean {
        if (candidate.title.isBlank()) return false
        if (!durationMatches(fileDurationMs, candidate.durationMs)) return false
        if (!TrackMatcher.titleMatches(cleanTitle, candidate.title)) return false
        if (cleanArtist.isNotBlank() && !TrackMatcher.artistMatches(cleanArtist, candidate.artist)) {
            return false
        }
        return true
    }

    /**
     * Deterministically selects the best fallback candidate with a strict ±3 s
     * duration window. Pure and JVM-testable.
     */
    fun selectBest(
        title: String,
        artist: String,
        durationMs: Long,
        candidates: List<Candidate>,
        albumHint: String = ""
    ): Candidate? {
        val cleanTitle = TagCleaner.cleanField(title).ifBlank { FileNameParser.cleanForSearch(title) }
        val cleanArtist = TagCleaner.cleanField(artist).ifBlank { FileNameParser.cleanForSearch(artist) }
        if (cleanTitle.isBlank()) return null
        val hint = TrackMatcher.normalize(albumHint)
        return candidates
            .filter { isAcceptable(cleanTitle, cleanArtist, durationMs, it) }
            .maxWithOrNull(
                compareBy<Candidate> { c ->
                    var score = TrackMatcher.score(cleanTitle, cleanArtist, durationMs, c)
                    if (hint.isNotBlank() && TrackMatcher.normalize(c.album) == hint) score += 0.05
                    // Prefer proper album releases over compilations/singles.
                    score += when (MetadataPolicy.classifyReleaseType(c)) {
                        ReleaseType.ALBUM -> 0.04
                        ReleaseType.EP -> 0.025
                        ReleaseType.SINGLE -> 0.015
                        else -> 0.0
                    }
                    if (c.originalYear in 1850..2100) score += 0.005
                    score
                }
                    .thenBy { c ->
                        when (MetadataPolicy.classifyReleaseType(c)) {
                            ReleaseType.ALBUM -> 5
                            ReleaseType.EP -> 4
                            ReleaseType.SINGLE -> 3
                            else -> 1
                        }
                    }
                    .thenBy { it.title }
            )
    }

    /** Queries MusicBrainz Search with cleaned title/artist. */
    fun searchMusicBrainz(
        cleanTitle: String,
        cleanArtist: String,
        albumHint: String = ""
    ): List<Candidate> {
        if (cleanTitle.isBlank()) return emptyList()
        val query = buildString {
            append("recording:\"").append(escape(cleanTitle)).append("\"")
            if (cleanArtist.isNotBlank()) {
                append(" AND artist:\"").append(escape(cleanArtist)).append("\"")
            }
        }
        val url = "https://musicbrainz.org/ws/2/recording/?query=" +
            PipelineHttp.encodeQuery(query) + "&fmt=json&limit=5"
        val root = try {
            PipelineHttp.getJson(url, throttle = true)
        } catch (e: Exception) {
            null
        } ?: return emptyList()
        return CatalogParsing.parseMusicBrainzSearch(root, albumHint, cleanArtist)
    }

    /** Queries keyless iTunes Search with cleaned title/artist. */
    fun searchItunes(
        cleanTitle: String,
        cleanArtist: String,
        limit: Int = 10
    ): List<Candidate> {
        if (cleanTitle.isBlank()) return emptyList()
        val term = listOf(cleanTitle, cleanArtist).filter { it.isNotBlank() }.joinToString(" ")
        val url = "https://itunes.apple.com/search?term=${PipelineHttp.encodeQuery(term)}" +
            "&media=music&entity=song&limit=${limit.coerceIn(1, 25)}"
        val root = try {
            PipelineHttp.getJson(url)
        } catch (e: Exception) {
            null
        } ?: return emptyList()
        return CatalogParsing.parseItunes(root)
    }

    /**
     * Stage 4 orchestration: MusicBrainz Search first (throttled), then keyless
     * iTunes. Any timeout/rate-limit/malformed response yields an empty/missing
     * result instead of crashing.
     */
    fun search(
        title: String,
        artist: String,
        durationMs: Long,
        albumHint: String = ""
    ): Candidate? {
        val cleanTitle = TagCleaner.cleanForSearch(title)
        val cleanArtist = TagCleaner.cleanForSearch(artist)
        if (cleanTitle.isBlank()) return null
        val collected = ArrayList<Candidate>()
        val mb = searchMusicBrainz(cleanTitle, cleanArtist, albumHint)
        collected.addAll(mb)
        selectBest(cleanTitle, cleanArtist, durationMs, collected, albumHint)?.let { return it }
        val itunes = searchItunes(cleanTitle, cleanArtist)
        collected.addAll(itunes)
        return selectBest(cleanTitle, cleanArtist, durationMs, collected, albumHint)
    }

    private fun escape(s: String): String =
        s.replace("\\", "\\\\").replace("\"", "\\\"")
}
