package com.musmusik.app

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Coordinates metadata resolution:
 *  - embedded tags/cover from the local pass are reused first
 *  - real Chromaprint/AcoustID fingerprint for untitled files (e.g. track01.mp3)
 *  - parallel iTunes + Deezer lookup for normal tracks
 *  - throttled MusicBrainz fallback (1 req/sec only there)
 *  - strict duration (±4 s) and title/artist (>=75%) validation
 *  - earliest release year for original tracks
 *  - all contributors are preserved in the artist string
 *  - cover download even when native title/artist are already good
 */
object MetadataRecognizer {

    private data class ArtistInfo(
        val genre: String = "",
        val language: String = "",
        val country: String = ""
    )

    private val artistCache = ConcurrentHashMap<String, ArtistInfo>()
    private val artistGenreCache = ConcurrentHashMap<String, String>()
    private val artistGenreMiss = ConcurrentHashMap.newKeySet<String>()
    private val artistOriginCache = ConcurrentHashMap<String, String>()
    private val artistOriginMiss = ConcurrentHashMap.newKeySet<String>()
    private val queryCache = ConcurrentHashMap<String, List<Candidate>>()

    fun resetCaches() {
        artistCache.clear()
        artistGenreCache.clear()
        artistGenreMiss.clear()
        artistOriginCache.clear()
        artistOriginMiss.clear()
        queryCache.clear()
    }

    private fun lastFmApiKey(context: Context): String {
        return try {
            context.getSharedPreferences("musmusik", Context.MODE_PRIVATE)
                .getString("lastfm_api_key", "")?.trim().orEmpty()
        } catch (e: Exception) {
            ""
        }
    }

    private fun cleanLyricsForDetection(raw: String): String {
        if (raw.isBlank()) return ""
        // Strip LRC timestamps like [00:12.34] and metadata tags.
        val noTs = raw.replace(Regex("\\[[^\\]]*]"), " ")
        return noTs.replace(Regex("\\s+"), " ").trim()
    }

    private fun resolveLanguage(
        context: Context,
        title: String,
        artist: String,
        album: String,
        country: String,
        genre: String,
        artistOrigin: String,
        releaseId: String = "",
        durationMs: Long = 0L,
        originalTitle: String = ""
    ): String {
        // Priority 1 (Cyrillic title) and Priority 2 (Arabic recitation cues)
        // are decided BEFORE LRCLIB so wrong lyrics/English brackets can never
        // override them. The file's original title is checked too so an online
        // title variant cannot erase a Cyrillic/Arabic lock.
        val priority = LanguageDetector.detectTitlePriority(title, artist, album)
            .ifBlank { LanguageDetector.detectTitlePriority(originalTitle, artist, album) }
        if (priority.isNotBlank()) return priority

        // Priority 3) Strict LRCLIB lookup: duration ±10 s + artist name check.
        val lrc = try {
            LrclibApi.lookup(
                artist = artist,
                title = title,
                album = album,
                durationSec = (durationMs / 1000L).toInt().coerceAtLeast(0)
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        if (lrc?.instrumental == true) return "Инструментал"
        val fromLyrics = LanguageDetector.detectFromLyrics(
            cleanLyricsForDetection(lrc?.lyrics.orEmpty())
        )
        if (fromLyrics.isNotBlank()) return fromLyrics

        // Priority 4) Latin-script / fallback heuristics, unknown when insufficient.
        return LanguageDetector.detect(title, artist, album, country, genre, artistOrigin)
            .ifBlank { LanguageDetector.UNKNOWN }
    }

    private fun normalizeGenreList(values: List<String>): List<String> {
        val out = LinkedHashSet<String>()
        for (v in values) {
            val g = GenreNormalizer.normalize(v)
            if (g.isNotBlank()) out.add(g)
        }
        return out.toList()
    }

    private data class ResolvedVariant(
        val score: Double,
        val rec: Candidate,
        val accepted: List<Candidate>
    )

    private fun resolveGenres(
        context: Context,
        title: String,
        artist: String,
        accepted: List<Candidate>,
        best: Candidate,
        nativeGenre: String
    ): List<String> {
        val votes = LinkedHashMap<String, Double>()
        val voteCounts = HashMap<String, Int>()
        fun add(raw: String, weight: Double) {
            val norm = GenreNormalizer.normalize(raw)
            if (norm.isBlank() || norm == GenreNormalizer.OTHER || !GenreNormalizer.isReal(norm)) return
            votes[norm] = (votes[norm] ?: 0.0) + weight
            voteCounts[norm] = (voteCounts[norm] ?: 0) + 1
        }

        // Accepted candidates genres (iTunes/Deezer/etc.) - weight by popularity/source a bit.
        for (c in accepted.take(10)) {
            val base = when {
                TrackMatcher.isCompilationAlbum(c.album) -> 0.4
                else -> 1.0
            }
            val popBoost = if (c.popularity > 0) (c.popularity.coerceAtMost(1000) / 1000.0) * 0.3 else 0.0
            val w = base + popBoost
            if (c.genres.isNotEmpty()) {
                for (g in c.genres) add(g, w)
            } else {
                add(c.genre, w)
            }
        }

        // Deezer album genres (explicit source).
        for (c in accepted) {
            if (c.source == "deezer" && c.albumId > 0L) {
                val info = try { DeezerApi.albumInfo(c.albumId) } catch (e: Exception) { null }
                if (info != null) {
                    for (g in info.genres) add(g, 1.2)
                    add(info.genre, 1.0)
                }
            }
        }

        // MusicBrainz track tags as an additional vote when catalogs gave no real genre.
        val mbid = best.mbid.ifBlank { accepted.firstOrNull { it.mbid.isNotBlank() }?.mbid.orEmpty() }
        if (mbid.isNotBlank() && votes.keys.none { GenreNormalizer.isReal(it) }) {
            val recTags = try {
                MusicBrainz.recordingGenres(mbid)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            for (t in recTags) add(t, 1.1)
        }

        // Last.fm top tags (optional key).
        val apiKey = lastFmApiKey(context)
        if (apiKey.isNotBlank()) {
            val trackTags = try { LastFmApi.trackTopTags(artist.ifBlank { best.artist }, title.ifBlank { best.title }, apiKey) } catch (e: Exception) { emptyList() }
            val maxTrack = trackTags.maxOfOrNull { it.weight } ?: 0.0
            for (t in trackTags.take(10)) {
                val w = if (maxTrack > 0) (t.weight / maxTrack) else 0.5
                add(t.name, 0.8 + (w * 0.6))
            }
            val artistTop = try { LastFmApi.artistTopTags(artist.ifBlank { best.artist }, apiKey) } catch (e: Exception) { emptyList() }
            val maxArtist = artistTop.maxOfOrNull { it.weight } ?: 0.0
            for (t in artistTop.take(10)) {
                val w = if (maxArtist > 0) (t.weight / maxArtist) else 0.5
                add(t.name, 0.5 + (w * 0.4))
            }
        }

        // Native genre as weak fallback.
        add(nativeGenre, 0.25)

        return votes.entries
            .filter { (genre, weight) ->
                // A single random "Jazz" tag is not trusted without confirmation.
                if (genre != GenreNormalizer.JAZZ) return@filter true
                (voteCounts[genre] ?: 0) >= 2 || weight >= 1.8
            }
            .sortedWith(compareByDescending<Map.Entry<String, Double>> { it.value }.thenBy { it.key })
            .map { it.key }
            .take(3)
    }

    private fun hasStrongNameMatch(title: String, artist: String, candidate: Candidate): Boolean {
        if (title.isBlank() || candidate.title.isBlank()) return false
        val titleOk = TrackMatcher.titleMatches(title, candidate.title) ||
            TrackMatcher.bagOfWordsSimilarity(title, candidate.title) >= 0.8
        val artistOk = artist.isBlank() || candidate.artist.isBlank() ||
            TrackMatcher.artistMatches(artist, candidate.artist) ||
            TrackMatcher.bagOfWordsSimilarity(artist, candidate.artist) >= 0.8
        return titleOk && artistOk
    }

    private fun looksLikeOfficialRelease(c: Candidate): Boolean {
        val album = c.album.trim()
        if (album.isBlank()) return false
        if (TrackMatcher.isCompilationAlbum(album)) return false
        // Prefer non-live/non-remix-looking album containers when possible.
        val bad = Regex("(?i)\\b(live|remix|bootleg|karaoke|cover)\\b")
        return !bad.containsMatchIn(album)
    }

    suspend fun recognize(context: Context, track: ScanTrack, apiKey: String): TrackMeta? {
        if (MetadataStore.isManuallyEdited(track.uri)) return MetadataStore.get(track.uri)
        return recognizeInternal(context, track, apiKey)
    }

    /**
     * Real catalog candidates for the grounded AI verifier. Uses the same
     * cached iTunes/Deezer search as the regular pass, so usually no extra
     * network requests are needed.
     */
    suspend fun collectCandidatesForAi(
        context: Context,
        track: ScanTrack,
        meta: TrackMeta
    ): List<AiMetadataVerifier.AiCandidate> {
        val parsed = FileNameParser.parse(track.displayName, track.path)
        val title = meta.title.ifBlank { track.localMeta?.title.orEmpty() }
            .ifBlank { track.tagTitle }.ifBlank { parsed.first }
        val artist = meta.artist.ifBlank { track.localMeta?.artist.orEmpty() }
            .ifBlank { track.tagArtist }.ifBlank { parsed.second }
        val cleanTitle = FileNameParser.cleanForSearch(title, track.path)
        if (cleanTitle.isBlank()) return emptyList()
        val query = buildQuery(title, artist, track.path).ifBlank { cleanTitle }
        val raw = try {
            searchRawWithLimit(query, 10)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
        if (raw.isEmpty()) return emptyList()
        val enriched = try {
            enrichDeezerAll(raw, 3)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            raw
        }
        return enriched
            .distinctBy {
                "${it.source}|${it.artist.lowercase()}|${it.title.lowercase()}|${it.album.lowercase()}"
            }
            .sortedByDescending { c ->
                TrackMatcher.score(title, artist, track.duration, c)
            }
            .take(3)
            .map { c ->
                val g = GenreNormalizer.normalize(c.genre)
                AiMetadataVerifier.AiCandidate(
                    title = c.title,
                    artist = c.artist,
                    album = c.album,
                    year = c.year,
                    genre = if (GenreNormalizer.isReal(g)) g else "",
                    durationMs = c.durationMs,
                    source = c.source
                )
            }
    }

    /**
     * Full re-scan support for manually edited tracks: lookup uses the user's
     * corrected artist/title so only empty fields (album/year/genre/language)
     * can be filled in later by [MetadataScanner].
     */
    suspend fun recognizeForManualFill(
        context: Context,
        track: ScanTrack,
        apiKey: String,
        manual: TrackMeta
    ): TrackMeta? {
        val lookupTrack = track.copy(
            tagTitle = manual.title.ifBlank { track.tagTitle },
            tagArtist = manual.artist.ifBlank { track.tagArtist },
            tagAlbum = manual.album.ifBlank { track.tagAlbum },
            tagYear = if (manual.year > 0) manual.year else track.tagYear,
            tagGenre = manual.genre.ifBlank { track.tagGenre },
            localMeta = manual
        )
        return recognizeInternal(context, lookupTrack, apiKey)
    }

    private suspend fun recognizeInternal(
        context: Context,
        track: ScanTrack,
        apiKey: String
    ): TrackMeta? {
        val local = track.localMeta
        val nativeTitleRaw = local?.title?.takeIf { it.isNotBlank() } ?: track.tagTitle.trim()
        val nativeArtistRaw = local?.artist?.takeIf { it.isNotBlank() } ?: track.tagArtist.trim()
        val nativeAlbumRaw = local?.album?.takeIf { it.isNotBlank() } ?: track.tagAlbum.trim()
        val nativeGenreRaw = local?.genre?.takeIf { it.isNotBlank() } ?: track.tagGenre.trim()
        val nativeYear = local?.year?.takeIf { it > 0 } ?: track.tagYear
        val storedMeta = MetadataStore.get(track.uri)
        val localCover = local?.coverPath.orEmpty()
        val storedCover = storedMeta?.coverPath.orEmpty()
        val nativeCover = listOf(localCover, storedCover)
            .firstOrNull { it.isNotBlank() && java.io.File(it).exists() }
            ?: localCover.ifBlank { storedCover }
        val rawArtistIsUnknown = nativeArtistRaw.isBlank() ||
            FileNameParser.isJunk(nativeArtistRaw) ||
            FileNameParser.isGenericTitle(nativeArtistRaw) ||
            nativeArtistRaw.trim().equals("<unknown>", ignoreCase = true) ||
            FileNameParser.looksBad(nativeArtistRaw) ||
            FileNameParser.isFolderLike(nativeArtistRaw, track.path)

        val featuredFromNativeTitle = FileNameParser.featuredArtists(nativeTitleRaw)
        var tagTitle = if (FileNameParser.looksBad(nativeTitleRaw) ||
            FileNameParser.isGenericTitle(nativeTitleRaw)
        ) "" else FileNameParser.cleanTitle(FileNameParser.sanitize(nativeTitleRaw))
        var tagArtist = if (FileNameParser.isJunk(nativeArtistRaw) ||
            FileNameParser.looksBad(nativeArtistRaw) ||
            FileNameParser.isGenericTitle(nativeArtistRaw) ||
            FileNameParser.isFolderLike(nativeArtistRaw, track.path)
        ) "" else FileNameParser.sanitize(nativeArtistRaw)
        val tagAlbum = if (FileNameParser.isBadAlbum(nativeAlbumRaw, track.path, rejectFolders = true)) "" else
            FileNameParser.sanitize(nativeAlbumRaw)
        val artistUnknownEffective = rawArtistIsUnknown ||
            FileNameParser.cleanForSearch(nativeArtistRaw).isBlank()

        val explicitYear = FileNameParser.extractExplicitYear(
            nativeTitleRaw, track.tagTitle, tagTitle,
            nativeAlbumRaw, track.tagAlbum, tagAlbum, track.displayName
        ).takeIf { it > 0 } ?: 0

        if (featuredFromNativeTitle.isNotEmpty()) {
            val names = LinkedHashSet<String>()
            names.addAll(FileNameParser.splitArtists(tagArtist))
            names.addAll(featuredFromNativeTitle)
            tagArtist = names.joinToString(", ")
        }

        val parsed = FileNameParser.parse(track.displayName, track.path)
        var parsedTitle = FileNameParser.cleanTitle(FileNameParser.sanitize(parsed.first.trim()))
        var parsedArtist = FileNameParser.sanitize(parsed.second.trim())
        if (FileNameParser.isGenericTitle(parsedTitle) || FileNameParser.looksBad(parsedTitle)) {
            parsedTitle = ""
        }
        if (FileNameParser.isJunk(parsedArtist) || FileNameParser.looksBad(parsedArtist)) {
            parsedArtist = ""
        }

        if (tagArtist.isBlank() && tagTitle.isNotBlank()) {
            val split = splitArtistTitle(tagTitle)
            if (split != null) {
                tagTitle = split.first
                tagArtist = split.second
            }
        }

        val queryTitle = tagTitle.ifBlank { parsedTitle }
        val queryArtistRaw = tagArtist.ifBlank { parsedArtist }
        val queryArtist = if (queryArtistRaw.isBlank()) "" else {
            val cleaned = FileNameParser.cleanForSearch(queryArtistRaw)
            if (cleaned.isBlank() || FileNameParser.isJunk(queryArtistRaw)) "" else cleaned
        }
        val titleUsable = queryTitle.isNotBlank() &&
            !FileNameParser.isGenericTitle(queryTitle) &&
            !FileNameParser.looksBad(queryTitle)
        val goodNative = tagTitle.isNotBlank() && tagArtist.isNotBlank()

        var fingerprintAttempted = false

        if (!titleUsable) {
            if (!fingerprintAttempted && !goodNative) {
                fingerprintAttempted = true
                val fingerprinted = tryAcousticRecognition(
                    context, track, apiKey, tagTitle, tagArtist, parsedTitle, parsedArtist,
                    nativeAlbumRaw, explicitYear, nativeGenreRaw, nativeCover
                )
                if (fingerprinted != null) return fingerprinted
            }
            return fallbackMeta(
                track, tagTitle, tagArtist, parsedTitle, parsedArtist,
                tagAlbum, explicitYear, nativeGenreRaw, nativeCover
            )
        }

        // Glued "<unknown>" cards like "Музыка нас связала МИРАЖ" or
        // "Группа Блестящие За четыре моря": top-5 iTunes/Deezer, duration
        // match and bag-of-words >= 60 % independent of word order.
        if (artistUnknownEffective && queryTitle.isNotBlank()) {
            val artistGluedInTitle = queryArtist.isNotBlank() &&
                TrackMatcher.containsAllTokens(queryTitle, queryArtist)
            if (queryArtist.isBlank() || artistGluedInTitle) {
                val special = try {
                    findUnknownCombinedMatches(track, queryTitle)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emptyList()
                }
                if (special.isNotEmpty()) {
                    return buildFromAccepted(
                        context, track, queryTitle, queryArtist, special,
                        queryFeatured = featuredFromNativeTitle
                    )
                }
            }
        }

        var accepted = try {
            findAcceptedOnline(track, queryTitle, queryArtist, allowMusicBrainz = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }

        // If the first query (maybe full filename without a dash) was not enough,
        // retry with the parsed filename title/artist pair.
        if (accepted.isEmpty() && parsedTitle.isNotBlank() &&
            !parsedTitle.equals(queryTitle, true)
        ) {
            accepted = try {
                findAcceptedOnline(track, parsedTitle, parsedArtist, allowMusicBrainz = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
        }

        if (accepted.isNotEmpty()) {
            // Track found by name/tags: never run the heavy Chromaprint/AcoustID pass.
            return buildFromAccepted(
                context, track, queryTitle, queryArtist, accepted,
                queryFeatured = featuredFromNativeTitle
            )
        }

        if (goodNative) {
            // Tags are good, but cover, year, real genre, album or language may
            // still be missing/undetermined. Always resolve language through
            // LRCLIB strict lookup unless the title already locks it.
            val existingCover = nativeCover.ifBlank {
                MetadataStore.get(track.uri)?.coverPath.orEmpty()
            }
            val hasCover = existingCover.isNotBlank() && java.io.File(existingCover).exists()
            val normalizedNativeGenre = GenreNormalizer.normalize(nativeGenreRaw)
            val needEnrich = !hasCover || explicitYear <= 0 && nativeYear <= 0 ||
                !GenreNormalizer.isReal(normalizedNativeGenre) ||
                FileNameParser.isBadAlbum(tagAlbum)
            val candidate = if (needEnrich) {
                try {
                    findCoverCandidate(track, queryTitle, queryArtist)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
            } else null
            val downloaded = if (!hasCover && candidate != null &&
                candidate.coverUrl.isNotBlank()
            ) {
                withContext(Dispatchers.IO) {
                    CoverArt.downloadUrl(context, track.uri, candidate.coverUrl)
                }
            } else ""
            val coverOut = downloaded.ifBlank { existingCover }
            val albumOut = singleAlbum(
                tagTitle,
                tagArtist,
                sanitizeAlbum(tagAlbum, track.path).ifBlank {
                    candidate?.let { sanitizeAlbum(it.album) }.orEmpty()
                }
            )
            val rawCandidateGenre = candidate?.let { GenreNormalizer.normalize(it.genre) }.orEmpty()
            val candidateGenre = if (rawCandidateGenre == GenreNormalizer.JAZZ &&
                normalizedNativeGenre != GenreNormalizer.JAZZ
            ) "" else rawCandidateGenre
            val genreOut = when {
                GenreNormalizer.isReal(normalizedNativeGenre) -> normalizedNativeGenre
                GenreNormalizer.isReal(candidateGenre) -> candidateGenre
                candidateGenre.isNotBlank() -> candidateGenre
                else -> normalizedNativeGenre
            }
            val yearOut = when {
                explicitYear > 0 -> explicitYear
                nativeYear > 0 -> nativeYear
                candidate != null && candidate.year in 1850..2100 -> candidate.year
                else -> 0
            }
            val language = resolveLanguage(
                context = context,
                title = tagTitle,
                artist = tagArtist,
                album = albumOut,
                country = candidate?.country.orEmpty(),
                genre = genreOut,
                artistOrigin = "",
                releaseId = candidate?.releaseId.orEmpty(),
                durationMs = track.duration
            ).ifBlank { LanguageDetector.UNKNOWN }
            return TrackMeta(
                title = tagTitle,
                artist = tagArtist,
                album = albumOut,
                year = yearOut,
                genre = genreOut,
                language = language,
                coverPath = coverOut,
                source = if (candidate != null || coverOut.isNotBlank()) {
                    MetadataStore.SOURCE_ONLINE
                } else {
                    MetadataStore.SOURCE_TAGS
                },
                updatedAt = System.currentTimeMillis()
            )
        }

        // No usable tags and no exact name match: identify by actual sound.
        if (!fingerprintAttempted) {
            fingerprintAttempted = true
            val fingerprinted = tryAcousticRecognition(
                context, track, apiKey, tagTitle, tagArtist, parsedTitle, parsedArtist,
                nativeAlbumRaw, explicitYear, nativeGenreRaw, nativeCover
            )
            if (fingerprinted != null) return fingerprinted
        }

        return fallbackMeta(
            track, tagTitle, tagArtist, parsedTitle, parsedArtist,
            tagAlbum, explicitYear, nativeGenreRaw, nativeCover
        )
    }

    private suspend fun tryAcousticRecognition(
        context: Context,
        track: ScanTrack,
        apiKey: String,
        tagTitle: String,
        tagArtist: String,
        parsedTitle: String,
        parsedArtist: String,
        nativeAlbum: String,
        explicitYear: Int,
        nativeGenre: String,
        nativeCover: String
    ): TrackMeta? {
        return try {
            recognizeByFingerprint(
                context, track, apiKey, tagTitle, tagArtist, parsedTitle, parsedArtist,
                nativeAlbum, explicitYear, nativeGenre, nativeCover
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    private suspend fun recognizeByFingerprint(
        context: Context,
        track: ScanTrack,
        apiKey: String,
        tagTitle: String,
        tagArtist: String,
        parsedTitle: String,
        parsedArtist: String,
        nativeAlbum: String,
        explicitYear: Int,
        nativeGenre: String,
        nativeCover: String
    ): TrackMeta? {
        // Real native Chromaprint fingerprint (MediaExtractor + MediaCodec -> PCM).
        val fp = withContext(Dispatchers.IO) {
            AudioFingerprint.generate(context, track.uri, track.duration)
        } ?: return null
        val durationSec = fp.durationSec.takeIf { it > 0 }
            ?: 0
        if (durationSec <= 0 || fp.fingerprint.isBlank()) return null

        val matches = withContext(Dispatchers.IO) {
            try {
                AcoustId.lookupAll(apiKey, fp.fingerprint, durationSec)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
        }
        if (matches.isEmpty()) return null

        val existingTitle = tagTitle.ifBlank { parsedTitle }
        val existingArtist = tagArtist.ifBlank { parsedArtist }

        // Anti-spoof: if existing name matches iTunes/Deezer with same duration (±12s),
        // do not overwrite with AcoustID result.
        if (existingTitle.isNotBlank() && existingArtist.isNotBlank()) {
            val existingCandidates = try {
                findAcceptedOnline(track, existingTitle, existingArtist, allowMusicBrainz = false)
            } catch (e: Exception) {
                emptyList()
            }
            val existingOk = existingCandidates.any { c ->
                TrackMatcher.durationMatches(track.duration, c.durationMs) &&
                    hasStrongNameMatch(existingTitle, existingArtist, c)
            }
            if (existingOk) return null
        }

        // Try to resolve each AcoustID variant via iTunes/Deezer and pick the most popular official.
        val resolved = ArrayList<ResolvedVariant>()
        for (m in matches.take(5)) {
            val rec = m.candidate
            if (rec.title.isBlank()) continue
            // Never let a fingerprint replace valid embedded artist/title tags
            // with a different song/artist.
            if (tagArtist.isNotBlank() && rec.artist.isNotBlank() &&
                !TrackMatcher.artistMatches(tagArtist, rec.artist)
            ) continue
            if (tagTitle.isNotBlank() && !TrackMatcher.titleMatches(tagTitle, rec.title)) continue
            val recAlbum = sanitizeAlbum(rec.album)
            val acceptedStrict = try {
                findAcceptedOnline(track, rec.title, rec.artist, allowMusicBrainz = true)
            } catch (e: Exception) {
                emptyList()
            }
            val acceptedBase = acceptedStrict.ifEmpty {
                try { findFingerprintMatches(track, rec.title, rec.artist) } catch (e: Exception) { emptyList() }
            }
            val accepted = if (recAlbum.isBlank()) acceptedBase else acceptedBase.map { c ->
                if (sanitizeAlbum(c.album).isBlank()) c.copy(album = recAlbum, releaseGroupId = c.releaseGroupId.ifBlank { rec.releaseGroupId }) else c
            }
            if (accepted.isNotEmpty()) {
                resolved.add(ResolvedVariant(m.score, rec, accepted))
            } else {
                // Keep as fallback candidate without online confirmation.
                resolved.add(ResolvedVariant(m.score, rec, emptyList()))
            }
        }
        if (resolved.isEmpty()) return null

        val bestResolved = resolved.maxByOrNull { rv ->
            val top = rv.accepted.sortedByDescending { c ->
                var s = 0.0
                if (looksLikeOfficialRelease(c)) s += 1000.0
                s += c.popularity.coerceAtLeast(0)
                s += TrackMatcher.score(rv.rec.title, rv.rec.artist, track.duration, c) * 10.0
                s
            }.take(3)
            val topPop = top.maxOfOrNull { it.popularity } ?: 0
            (rv.score * 100.0) + topPop / 1000.0 + (if (top.any { looksLikeOfficialRelease(it) }) 5.0 else 0.0)
        } ?: return null

        val rec = bestResolved.rec
        val accepted = bestResolved.accepted
        if (accepted.isNotEmpty()) {
            val built = buildFromAccepted(
                context, track, rec.title, rec.artist, accepted,
                FileNameParser.featuredArtists(rec.title)
            )
            return fillAcoustIdFallbacks(context, track, built, rec, nativeCover)
        }

        // Direct AcoustID result + MusicBrainz details + Cover Art Archive (fallback).
        val firstMb: Candidate? = if (rec.mbid.isNotBlank()) {
            withContext(Dispatchers.IO) {
                try { MusicBrainz.byRecordingId(rec.mbid) } catch (e: Exception) { null }
            }
        } else null
        val mb: Candidate? = if (firstMb != null) {
            withContext(Dispatchers.IO) {
                try { MusicBrainz.enrich(firstMb) } catch (e: Exception) { firstMb }
            }
        } else null
        val titleOut = FileNameParser.cleanTitle(FileNameParser.sanitize(rec.title))
            .ifBlank { tagTitle.ifBlank { parsedTitle } }
        val artistOut = mergeArtists(rec.artist, rec.contributors, emptyList())
            .ifBlank { tagArtist.ifBlank { parsedArtist } }
        val albumBase = sanitizeAlbum(mb?.album?.ifBlank { rec.album } ?: rec.album)
            .ifBlank { sanitizeAlbum(nativeAlbum, track.path) }
        val albumOut = singleAlbum(titleOut, artistOut, albumBase)
        val genre = GenreNormalizer.firstReal(
            listOfNotNull(mb?.genre, GenreNormalizer.normalize(nativeGenre).takeIf { it.isNotBlank() })
        )
        val year = when {
            explicitYear > 0 -> explicitYear
            mb != null && mb.year > 0 -> mb.year
            else -> track.localMeta?.year?.takeIf { it > 0 } ?: track.tagYear
        }
        val country = mb?.country ?: ""
        val language = resolveLanguage(
            context = context,
            title = titleOut,
            artist = artistOut,
            album = albumOut,
            country = country,
            genre = genre,
            artistOrigin = "",
            releaseId = mb?.releaseId.orEmpty(),
            durationMs = track.duration,
            originalTitle = tagTitle
        )
        val cover = withContext(Dispatchers.IO) {
            CoverArt.download(
                context,
                track.uri,
                mb?.releaseId ?: "",
                mb?.releaseGroupId?.ifBlank { rec.releaseGroupId } ?: rec.releaseGroupId
            )
        }
        return TrackMeta(
            title = titleOut,
            artist = artistOut,
            album = albumOut,
            year = year,
            genre = genre,
            language = language,
            coverPath = cover.ifBlank { nativeCover },
            source = MetadataStore.SOURCE_ONLINE,
            mbid = rec.mbid,
            updatedAt = System.currentTimeMillis()
        )
    }

    /** Extra candidates from iTunes/Deezer for a trusted AcoustID title+artist. */
    private suspend fun findFingerprintMatches(
        track: ScanTrack,
        title: String,
        artist: String
    ): List<Candidate> {
        val queries = LinkedHashSet<String>()
        buildQuery(title, artist, track.path).takeIf { it.isNotBlank() }?.let { queries.add(it) }
        val cleanTitle = FileNameParser.cleanForSearch(title, track.path)
        if (cleanTitle.isNotBlank()) queries.add(cleanTitle)
        for (q in queries) {
            val raw = try {
                searchRaw(q)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            if (raw.isEmpty()) continue
            fun matches(c: Candidate): Boolean =
                c.title.isNotBlank() &&
                    TrackMatcher.titleMatches(title, c.title) &&
                    (artist.isBlank() || c.artist.isBlank() ||
                        TrackMatcher.artistMatches(artist, c.artist))
            val candidateIds = raw.filter { matches(it) }
            if (candidateIds.isEmpty()) continue
            val albumIds = candidateIds
                .filter { it.source == "deezer" && it.albumId > 0L }
                .map { it.albumId }
                .distinct()
                .take(10)
            val enriched = enrichDeezerAlbums(raw, albumIds).filter { matches(it) }
            if (enriched.isNotEmpty()) {
                return enriched.sortedByDescending { c ->
                    TrackMatcher.score(title, artist, track.duration, c) +
                        (if (c.coverUrl.isNotBlank()) 0.02 else 0.0)
                }.take(10)
            }
        }
        return emptyList()
    }

    /** Fills any remaining AcoustID gaps (album/cover/genre/year) and applies
     *  the single fallback: album = track title when there is no official album. */
    private suspend fun fillAcoustIdFallbacks(
        context: Context,
        track: ScanTrack,
        built: TrackMeta,
        rec: Candidate,
        nativeCover: String
    ): TrackMeta {
        var result = built
        val recAlbum = sanitizeAlbum(rec.album)
        if (recAlbum.isNotBlank() &&
            (result.album.isBlank() || result.album.equals(result.title, ignoreCase = true))
        ) {
            result = result.copy(album = recAlbum)
        }

        val missingGenre = !GenreNormalizer.isReal(GenreNormalizer.normalize(result.genre))
        if (result.year <= 0 || missingGenre || result.album.isBlank()) {
            val firstMb: Candidate? = if (rec.mbid.isNotBlank()) {
                withContext(Dispatchers.IO) {
                    try {
                        MusicBrainz.byRecordingId(rec.mbid)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null
                    }
                }
            } else null
            val mb: Candidate? = if (firstMb != null) {
                withContext(Dispatchers.IO) {
                    try {
                        MusicBrainz.enrich(firstMb)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        firstMb
                    }
                }
            } else null
            if (mb != null) {
                val mbGenre = GenreNormalizer.normalize(mb.genre)
                result = result.copy(
                    album = result.album.ifBlank { sanitizeAlbum(mb.album) },
                    year = if (result.year > 0) result.year else mb.year,
                    genre = if (GenreNormalizer.isReal(mbGenre) && missingGenre) {
                        mbGenre
                    } else result.genre,
                    language = result.language.ifBlank { mb.language },
                    mbid = result.mbid.ifBlank { mb.mbid }
                )
            }
        }

        var cover = result.coverPath
        if (cover.isBlank() || !java.io.File(cover).exists()) {
            val mbId = result.mbid.ifBlank { rec.mbid }
            val groupId = rec.releaseGroupId
            if (groupId.isNotBlank() || mbId.isNotBlank()) {
                val downloaded = withContext(Dispatchers.IO) {
                    CoverArt.download(context, track.uri, "", groupId)
                }
                if (downloaded.isNotBlank()) cover = downloaded
            }
        }

        val albumOut = singleAlbum(result.title, result.artist, result.album)
        return result.copy(
            album = albumOut,
            coverPath = cover.ifBlank { nativeCover },
            genre = result.genre,
            mbid = result.mbid.ifBlank { rec.mbid }
        )
    }

    private fun isRecognizedComplete(meta: TrackMeta, path: String): Boolean =
        MetadataCompleteness.isComplete(meta, path)

    private fun singleAlbum(title: String, artist: String, album: String): String {
        val existing = album.trim()
        if (existing.isNotBlank()) return existing
        val t = title.trim()
        val a = artist.trim()
        if (t.isBlank() || a.isBlank()) return ""
        if (FileNameParser.isJunk(t) || FileNameParser.looksBad(t) ||
            FileNameParser.isGenericTitle(t) || FileNameParser.isJunk(a) ||
            FileNameParser.looksBad(a) || FileNameParser.isGenericTitle(a)
        ) return ""
        return t
    }

    private suspend fun findAcceptedOnline(
        track: ScanTrack,
        title: String,
        artist: String,
        allowMusicBrainz: Boolean
    ): List<Candidate> {
        val cleanTitle = FileNameParser.cleanForSearch(title, track.path)
        val cleanArtist = FileNameParser.cleanForSearch(artist)
        if (cleanTitle.isBlank()) return emptyList()
        val queries = LinkedHashSet<String>()
        val fullQuery = buildQuery(title, artist, track.path)
        if (fullQuery.isNotBlank()) queries.add(fullQuery)
        // Substring fallback when full query is too specific/dirty.
        if (fullQuery.isBlank()) {
            val tokens = cleanTitle.split(Regex("\\s+")).filter { it.length > 2 }
            if (tokens.size >= 3) {
                queries.add(tokens.take(3).joinToString(" "))
                queries.add(tokens.takeLast(3).joinToString(" "))
            } else if (tokens.isNotEmpty()) {
                queries.add(tokens.take(2).joinToString(" "))
            }
        }
        if (cleanTitle.isNotBlank()) queries.add(cleanTitle)

        var networkFailure: Throwable? = null
        var accepted: List<Candidate> = emptyList()
        for (q in queries) {
            val raw = try {
                searchRaw(q)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (networkFailure == null) networkFailure = e
                emptyList()
            }
            if (raw.isNotEmpty()) {
                val enriched = enrichDeezer(raw, title, artist, track.duration)
                accepted = enriched.filter {
                    val strict = TrackMatcher.isAcceptable(title, artist, track.duration, it)
                    if (strict) return@filter true
                    // Fuzzy fallback: duration ±12s and >=55% word overlap. When
                    // a valid artist is known, the main artist must still match.
                    if (!TrackMatcher.durationMatches(track.duration, it.durationMs)) return@filter false
                    if (cleanArtist.isNotBlank() &&
                        !TrackMatcher.artistMatches(cleanArtist, it.artist)
                    ) return@filter false
                    val queryPhrase = listOf(cleanTitle, cleanArtist).filter { s -> s.isNotBlank() }.joinToString(" ")
                    val candPhrase = "${it.artist} ${it.title}".trim()
                    TrackMatcher.bagOfWordsSimilarity(queryPhrase, candPhrase) >= 0.55
                }
            }
            if (accepted.isNotEmpty()) break
        }

        if (accepted.isEmpty() && allowMusicBrainz && cleanTitle.isNotBlank()) {
            val mb = withContext(Dispatchers.IO) {
                try {
                    MusicBrainz.searchCandidates(cleanTitle, cleanArtist, track.tagAlbum)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emptyList()
                }
            }
            accepted = mb.filter {
                TrackMatcher.isAcceptable(title, artist, track.duration, it)
            }
        }

        if (accepted.isEmpty() && networkFailure != null) {
            throw IOException("Online metadata lookup failed", networkFailure)
        }
        return accepted
    }

    private suspend fun findUnknownCombinedMatches(
        track: ScanTrack,
        combinedTitle: String
    ): List<Candidate> {
        val query = FileNameParser.cleanForSearch(combinedTitle, track.path)
        if (query.isBlank()) return emptyList()
        val raw = searchRawWithLimit(query, 5)
        val enriched = enrichDeezerAll(raw, 5)
        return enriched.filter { c ->
            c.title.isNotBlank() &&
                TrackMatcher.durationMatches(track.duration, c.durationMs) &&
                TrackMatcher.bagOfWordsSimilarity(
                    query, "${c.artist} ${c.title}"
                ) >= 0.60
        }.sortedByDescending { c ->
            TrackMatcher.bagOfWordsSimilarity(query, "${c.artist} ${c.title}") +
                TrackMatcher.score(query, "", track.duration, c) * 0.1 -
                if (TrackMatcher.isCompilationAlbum(c.album)) 0.2 else 0.0
        }.take(10)
    }

    private suspend fun searchRaw(query: String): List<Candidate> =
        searchRawWithLimit(query, 10)

    private suspend fun searchRawWithLimit(query: String, limit: Int): List<Candidate> {
        val key = "$limit|${query.trim().lowercase()}"
        queryCache[key]?.let { return it }
        val (itunesResult, deezerResult) = coroutineScope {
            val a = async(Dispatchers.IO) {
                try {
                    Result.success<List<Candidate>>(ItunesApi.search(query, limit))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure<List<Candidate>>(e)
                }
            }
            val b = async(Dispatchers.IO) {
                try {
                    Result.success<List<Candidate>>(DeezerApi.searchBasic(query, limit))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure<List<Candidate>>(e)
                }
            }
            a.await() to b.await()
        }
        if (itunesResult.isFailure && deezerResult.isFailure) {
            throw IOException(
                "Online metadata lookup failed",
                itunesResult.exceptionOrNull() ?: deezerResult.exceptionOrNull()
            )
        }
        val raw = ArrayList<Candidate>()
        itunesResult.getOrNull()?.let { raw.addAll(it) }
        deezerResult.getOrNull()?.let { raw.addAll(it) }
        val result = raw.toList()
        if (result.isNotEmpty()) queryCache[key] = result
        return result
    }

    private suspend fun enrichDeezer(
        raw: List<Candidate>,
        title: String,
        artist: String,
        durationMs: Long
    ): List<Candidate> {
        val albumIds = raw.filter {
            it.source == "deezer" && it.albumId > 0L &&
                TrackMatcher.isAcceptable(title, artist, durationMs, it)
        }.map { it.albumId }
            .distinct()
            .take(10)
        return enrichDeezerAlbums(raw, albumIds)
    }

    private suspend fun enrichDeezerAll(
        raw: List<Candidate>,
        maxIds: Int = 5
    ): List<Candidate> {
        val albumIds = raw.filter { it.source == "deezer" && it.albumId > 0L }
            .map { it.albumId }
            .distinct()
            .take(maxIds)
        return enrichDeezerAlbums(raw, albumIds)
    }

    private suspend fun enrichDeezerAlbums(
        raw: List<Candidate>,
        albumIds: List<Long>
    ): List<Candidate> {
        if (albumIds.isEmpty()) return raw
        val infos: Map<Long, AlbumInfo?> = coroutineScope {
            albumIds.map { id ->
                async(Dispatchers.IO) {
                    val info = try {
                        DeezerApi.albumInfo(id)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null
                    }
                    id to info
                }
            }.associate { it.await() }
        }
        return raw.map { c ->
            val info = infos[c.albumId]
            if (info != null) {
                c.copy(
                    year = if (c.year > 0) c.year else info.year,
                    genre = c.genre.ifBlank { info.genre },
                    coverUrl = c.coverUrl.ifBlank { info.coverUrl },
                    album = c.album.ifBlank { info.title }
                )
            } else c
        }
    }

    private suspend fun findCoverCandidate(
        track: ScanTrack,
        title: String,
        artist: String
    ): Candidate? {
        val cleanTitle = FileNameParser.cleanForSearch(title, track.path)
        if (cleanTitle.isBlank()) return null
        val queries = LinkedHashSet<String>()
        buildQuery(title, artist, track.path).takeIf { it.isNotBlank() }?.let { queries.add(it) }
        queries.add(cleanTitle)
        for (query in queries) {
            val raw = try {
                searchRaw(query)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                continue
            }
            val lookupArtist = if (query == cleanTitle) "" else artist
            val enriched = enrichDeezer(raw, title, lookupArtist, track.duration)
            val acceptable = enriched.filter {
                TrackMatcher.isAcceptable(title, lookupArtist, track.duration, it)
            }
            if (acceptable.isNotEmpty()) {
                return acceptable.maxByOrNull { candidate ->
                    TrackMatcher.score(title, artist, track.duration, candidate) +
                        (if (candidate.coverUrl.isNotBlank()) 0.05 else 0.0)
                }
            }
        }
        return null
    }

    private suspend fun buildFromAccepted(
        context: Context,
        track: ScanTrack,
        queryTitle: String,
        queryArtist: String,
        accepted: List<Candidate>,
        queryFeatured: List<String>
    ): TrackMeta {
        val allAccepted = accepted
        val explicitYear = FileNameParser.extractExplicitYear(
            queryTitle, track.localMeta?.title, track.tagTitle,
            track.localMeta?.album, track.tagAlbum, track.displayName
        )
        val versioned = TrackMatcher.isVersioned(queryTitle) ||
            TrackMatcher.isVersioned(track.displayName)
        val nonCompilation = allAccepted.filter { !TrackMatcher.isCompilationAlbum(it.album) }
        // Never substitute another cover/compilation release when an official
        // single or studio release is available (fall back only if none exist).
        val pool = nonCompilation.ifEmpty { allAccepted }
        var best = pool.maxByOrNull {
            TrackMatcher.score(queryTitle, queryArtist, track.duration, it)
        } ?: allAccepted.first()

        if (best.source == "deezer" && best.trackId.isNotBlank()) {
            val extra = withContext(Dispatchers.IO) {
                try {
                    DeezerApi.trackContributors(best.trackId)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emptyList()
                }
            }
            if (extra.isNotEmpty()) {
                best = best.copy(contributors = (best.contributors + extra).distinctBy { it.lowercase() })
            }
        }

        if (best.source == "musicbrainz" && (best.genre.isBlank() || best.country.isBlank())) {
            val currentBest = best
            best = withContext(Dispatchers.IO) {
                try {
                    MusicBrainz.enrich(currentBest)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    currentBest
                }
            }
        }

        val mainArtistForCache = best.artist.ifBlank { queryArtist }
        val cachedArtist = lookupArtistInfo(mainArtistForCache)

        // Original release year:
        // 1) explicit year in title/album ("The Black Pearl (2020)", "Дальнобойщик 2001")
        // 2) earliest original release of this artist, ignoring late compilations
        //    ("Best", "40", "Remastered 2024/2025")
        val artistForYears = queryArtist.ifBlank { best.artist }
        fun sameArtistForYear(c: Candidate): Boolean =
            artistForYears.isBlank() ||
                c.artist.isBlank() ||
                TrackMatcher.artistMatches(artistForYears, c.artist)
        val eligibleYears = allAccepted.filter { sameArtistForYear(it) }
        val nonCompYears = eligibleYears.filter {
            it.year in 1850..2100 && !TrackMatcher.isCompilationAlbum(it.album)
        }.map { it.year }
        val allYears = eligibleYears.map { it.year }.filter { it in 1850..2100 }
        val earliestOriginal = nonCompYears.ifEmpty { allYears }.minOrNull()
        val year = when {
            explicitYear > 0 -> explicitYear
            !versioned && earliestOriginal != null -> earliestOriginal
            best.year in 1850..2100 -> best.year
            earliestOriginal != null -> earliestOriginal
            else -> track.localMeta?.year?.takeIf { it > 0 } ?: track.tagYear
        }

        val genres = resolveGenres(
            context = context,
            title = queryTitle,
            artist = mainArtistForCache,
            accepted = allAccepted,
            best = best,
            nativeGenre = track.localMeta?.genre.orEmpty().ifBlank { track.tagGenre }
        )
        var genre = genres.firstOrNull().orEmpty()
        if (genre.isBlank()) {
            val fallbackGenre = GenreNormalizer.normalize(
                best.genre.ifBlank {
                    track.localMeta?.genre.orEmpty().ifBlank { track.tagGenre }
                }
            )
            // Single unconfirmed Jazz fallback is ignored as well.
            genre = if (fallbackGenre == GenreNormalizer.JAZZ) "" else fallbackGenre
        }

        val albumRaw = sanitizeAlbum(best.album).ifBlank {
            nonCompilation.firstOrNull { sanitizeAlbum(it.album).isNotBlank() }
                ?.let { sanitizeAlbum(it.album) }.orEmpty()
        }.ifBlank {
            allAccepted.firstOrNull { sanitizeAlbum(it.album).isNotBlank() }
                ?.let { sanitizeAlbum(it.album) }.orEmpty()
        }.ifBlank {
            sanitizeAlbum(
                track.localMeta?.album?.takeIf { it.isNotBlank() } ?: track.tagAlbum,
                track.path
            )
        }

        val coverUrl = best.coverUrl.ifBlank {
            (nonCompilation.firstOrNull { it.coverUrl.isNotBlank() }
                ?: allAccepted.firstOrNull { it.coverUrl.isNotBlank() })?.coverUrl ?: ""
        }
        val downloadedCover = when {
            coverUrl.isNotBlank() -> withContext(Dispatchers.IO) {
                CoverArt.downloadUrl(context, track.uri, coverUrl)
            }
            best.releaseId.isNotBlank() || best.releaseGroupId.isNotBlank() -> withContext(Dispatchers.IO) {
                CoverArt.download(context, track.uri, best.releaseId, best.releaseGroupId)
            }
            else -> ""
        }
        val coverPath = downloadedCover.ifBlank {
            val localCover = track.localMeta?.coverPath.orEmpty()
            if (localCover.isNotBlank() && java.io.File(localCover).exists()) localCover else ""
        }

        val titleOut = FileNameParser.cleanTitle(FileNameParser.sanitize(best.title))
            .ifBlank { FileNameParser.cleanTitle(FileNameParser.sanitize(queryTitle)) }
        val featuredFromCandidate = FileNameParser.featuredArtists(best.title)
        val artistOut = mergeArtists(
            best.artist.ifBlank { queryArtist.ifBlank { track.localMeta?.artist ?: track.tagArtist } },
            best.contributors,
            queryFeatured + featuredFromCandidate
        ).ifBlank { queryArtist }

        // Singles without an official album use the track title as the album
        // so they never pile up in the "Без альбома" section.
        val album = singleAlbum(titleOut, artistOut, albumRaw)

        val country = best.country
        var artistOrigin = ""
        if (best.language.isBlank() &&
            LanguageDetector.needsArtistOrigin(titleOut, artistOut, album)
        ) {
            artistOrigin = resolveArtistCountry(artistOut).ifBlank {
                cachedArtist?.country.orEmpty()
            }
        }
        val language = resolveLanguage(
            context = context,
            title = titleOut,
            artist = artistOut,
            album = album,
            country = country,
            genre = genre,
            artistOrigin = artistOrigin,
            releaseId = best.releaseId,
            durationMs = track.duration,
            originalTitle = queryTitle
        )

        if (genre.isNotBlank() || language.isNotBlank() || country.isNotBlank()) {
            val info = ArtistInfo(
                genre = genre.ifBlank { cachedArtist?.genre.orEmpty() },
                language = language.ifBlank { cachedArtist?.language.orEmpty() },
                country = artistOrigin.ifBlank { country.ifBlank { cachedArtist?.country.orEmpty() } }
            )
            val parts = FileNameParser.splitArtists(artistOut)
            for (part in parts) {
                val key = part.lowercase().trim()
                if (key.isNotBlank()) {
                    artistCache[key] = info
                }
            }
            if (parts.size > 1) {
                val joined = parts.joinToString(" ") { it.lowercase() }
                artistCache[joined] = info
            }
        }

        return TrackMeta(
            title = titleOut,
            artist = artistOut,
            album = album,
            year = year,
            genre = genre,
            language = language,
            coverPath = coverPath,
            source = MetadataStore.SOURCE_ONLINE,
            mbid = best.mbid,
            updatedAt = System.currentTimeMillis()
        )
    }

    private fun fallbackMeta(
        track: ScanTrack,
        tagTitle: String,
        tagArtist: String,
        parsedTitle: String,
        parsedArtist: String,
        album: String,
        year: Int,
        genreRaw: String,
        nativeCover: String
    ): TrackMeta? {
        val localTitle = track.localMeta?.title.orEmpty().trim()
        val localArtist = track.localMeta?.artist.orEmpty().trim()
        val localAlbum = track.localMeta?.album.orEmpty().trim()
        val nativeTitle = tagTitle.ifBlank { localTitle }
        val nativeArtist = tagArtist.ifBlank { localArtist }
        val nativeAlbum = album.ifBlank { localAlbum }
        val explicitFallbackYear = FileNameParser.extractExplicitYear(
            nativeTitle, nativeAlbum, track.displayName
        )
        val nativeYear = when {
            year > 0 -> year
            explicitFallbackYear > 0 -> explicitFallbackYear
            else -> track.localMeta?.year?.takeIf { it > 0 } ?: track.tagYear
        }
        val nativeGenre = GenreNormalizer.normalize(
            genreRaw.ifBlank { track.localMeta?.genre.orEmpty() }
        )
        val goodNative = nativeTitle.isNotBlank() &&
            !FileNameParser.looksBad(nativeTitle) &&
            !FileNameParser.isGenericTitle(nativeTitle) &&
            nativeArtist.isNotBlank() &&
            !FileNameParser.isJunk(nativeArtist) &&
            !FileNameParser.looksBad(nativeArtist) &&
            !FileNameParser.isGenericTitle(nativeArtist)
        if (goodNative) {
            val cleanAlbum = singleAlbum(
                nativeTitle, nativeArtist, sanitizeAlbum(nativeAlbum, track.path)
            )
            return TrackMeta(
                title = nativeTitle,
                artist = nativeArtist,
                album = cleanAlbum,
                year = nativeYear,
                genre = nativeGenre,
                language = LanguageDetector.detect(
                    nativeTitle, nativeArtist, cleanAlbum, "", nativeGenre
                ).ifBlank { LanguageDetector.UNKNOWN },
                coverPath = nativeCover,
                source = MetadataStore.SOURCE_TAGS,
                updatedAt = System.currentTimeMillis()
            )
        }
        if (parsedTitle.isNotBlank() &&
            !FileNameParser.looksBad(parsedTitle) &&
            !FileNameParser.isGenericTitle(parsedTitle)
        ) {
            val artist = parsedArtist.ifBlank { nativeArtist }
            val cleanAlbum = singleAlbum(
                parsedTitle, artist, sanitizeAlbum(nativeAlbum, track.path)
            )
            return TrackMeta(
                title = parsedTitle,
                artist = artist,
                album = cleanAlbum,
                year = nativeYear,
                genre = nativeGenre,
                language = LanguageDetector.detect(
                    parsedTitle, artist, cleanAlbum, "", nativeGenre
                ).ifBlank { LanguageDetector.UNKNOWN },
                coverPath = nativeCover,
                source = MetadataStore.SOURCE_NONE,
                updatedAt = System.currentTimeMillis()
            )
        }
        return null
    }

    private fun sanitizeAlbum(value: String, path: String = ""): String {
        val s = FileNameParser.sanitize(value)
        // Local/tag albums reject folder names; online candidates may legitimately
        // have an album titled like a folder (e.g. Madonna — Music).
        val rejectFolders = path.isNotBlank()
        if (s.isBlank() || FileNameParser.isBadAlbum(s, path, rejectFolders)) return ""
        return s
    }

    private fun mergeArtists(
        mainArtist: String,
        contributors: List<String>,
        extra: List<String>
    ): String {
        val names = LinkedHashMap<String, String>()
        fun add(raw: String) {
            for (part in FileNameParser.splitArtists(raw)) {
                val key = part.lowercase()
                if (key.isNotBlank() && !names.containsKey(key)) names[key] = part
            }
        }
        add(mainArtist)
        for (c in contributors) add(c)
        for (e in extra) add(e)
        return names.values.joinToString(", ")
    }

    private fun buildQuery(title: String, artist: String, path: String = ""): String {
        val t = FileNameParser.cleanForSearch(title, path)
        val a = FileNameParser.cleanForSearch(artist)
        return buildString {
            if (t.isNotBlank()) append(t)
            if (a.isNotBlank()) {
                if (isNotEmpty()) append(' ')
                append(a)
            }
        }.trim()
    }

    private fun lookupArtistInfo(artist: String): ArtistInfo? {
        val parts = FileNameParser.splitArtists(artist)
        for (part in parts) {
            val key = part.lowercase().trim()
            if (key.isNotBlank()) {
                artistCache[key]?.let { return it }
            }
        }
        if (parts.size > 1) {
            val joined = parts.joinToString(" ") { it.lowercase() }
            artistCache[joined]?.let { return it }
        }
        return null
    }

    private fun voteGenre(
        accepted: List<Candidate>,
        artistPrimaryGenre: String,
        localGenre: String
    ): String {
        data class Bucket(var weight: Double = 0.0, var count: Int = 0)
        val votes = LinkedHashMap<String, Bucket>()
        fun add(raw: String, weight: Double) {
            val norm = GenreNormalizer.normalize(raw)
            if (norm.isBlank() || norm == GenreNormalizer.OTHER) return
            val b = votes.getOrPut(norm) { Bucket() }
            b.weight += weight
            b.count += 1
        }
        for (c in accepted) {
            val norm = GenreNormalizer.normalize(c.genre)
            if (norm.isBlank() || norm == GenreNormalizer.OTHER) continue
            val weight = when {
                !GenreNormalizer.isReal(norm) -> 0.05
                TrackMatcher.isCompilationAlbum(c.album) -> 0.35
                else -> 1.0
            }
            add(c.genre, weight)
        }
        val artistNorm = GenreNormalizer.normalize(artistPrimaryGenre)
        if (GenreNormalizer.isReal(artistNorm)) add(artistPrimaryGenre, 2.0)
        val hasRealVote = votes.keys.any { GenreNormalizer.isReal(it) }
        if (!hasRealVote) {
            val localNorm = GenreNormalizer.normalize(localGenre)
            if (localNorm.isNotBlank()) add(localGenre, 0.5)
        }
        if (votes.isEmpty()) return ""
        val realVotes = votes.filterKeys { GenreNormalizer.isReal(it) }
            .filter { (genre, bucket) ->
                if (genre != GenreNormalizer.JAZZ) return@filter true
                bucket.count >= 2 || bucket.weight >= 1.8
            }
        val pool = realVotes.ifEmpty {
            votes.filterKeys { it == GenreNormalizer.JAZZ }.let { jaz ->
                if (jaz.values.any { it.count >= 2 || it.weight >= 1.8 }) jaz else emptyMap()
            }
        }
        if (pool.isEmpty()) return ""
        return pool.maxWithOrNull(
            compareBy<Map.Entry<String, Bucket>> { it.value.weight }
                .thenBy { if (it.key == artistNorm) 1 else 0 }
                .thenBy { it.value.count }
        )?.key.orEmpty()
    }

    /** Primary genre of the artist, voted from a cached iTunes artist search. */
    private suspend fun resolveArtistGenre(artist: String): String {
        val parts = FileNameParser.splitArtists(artist)
        val key = (parts.firstOrNull() ?: artist).trim()
        if (key.isBlank()) return ""
        val cacheKey = key.lowercase()
        artistGenreCache[cacheKey]?.let { return it }
        if (artistGenreMiss.contains(cacheKey)) return ""
        val results = withContext(Dispatchers.IO) {
            try {
                ItunesApi.search(FileNameParser.cleanForSearch(key), 10)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
        }
        val filtered = results.filter { c ->
            c.genre.isNotBlank() &&
                (c.artist.isBlank() || TrackMatcher.artistMatches(key, c.artist))
        }
        val use = filtered.ifEmpty { results }
        val weights = HashMap<String, Double>()
        for (c in use) {
            val norm = GenreNormalizer.normalize(c.genre)
            if (!GenreNormalizer.isReal(norm)) continue
            val weight = if (TrackMatcher.isCompilationAlbum(c.album)) 0.4 else 1.0
            weights[norm] = (weights[norm] ?: 0.0) + weight
        }
        val found = weights.maxByOrNull { it.value }?.key.orEmpty()
        if (found.isNotBlank()) {
            artistGenreCache[cacheKey] = found
            val existing = artistCache[cacheKey] ?: ArtistInfo()
            artistCache[cacheKey] = existing.copy(genre = found)
            return found
        }
        artistGenreMiss.add(cacheKey)
        return ""
    }

    /** Artist country of origin via MusicBrainz (cached once per artist). */
    private suspend fun resolveArtistCountry(artist: String): String {
        val parts = FileNameParser.splitArtists(artist)
        val key = (parts.firstOrNull() ?: artist).lowercase().trim()
        if (key.isBlank()) return ""
        artistOriginCache[key]?.let { return it }
        if (artistOriginMiss.contains(key)) return ""
        val found = withContext(Dispatchers.IO) {
            try {
                MusicBrainz.artistCountry(key)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ""
            }
        }
        if (found.isNotBlank()) {
            artistOriginCache[key] = found
            return found
        }
        artistOriginMiss.add(key)
        return ""
    }

    private fun splitArtistTitle(value: String): Pair<String, String>? {
        val m = Regex("^(.{2,80}?)\\s+[-–—]\\s+(.{1,120})$").find(value) ?: return null
        val artist = FileNameParser.sanitize(m.groupValues[1].trim())
        val title = FileNameParser.cleanTitle(FileNameParser.sanitize(m.groupValues[2].trim()))
        if (artist.isBlank() || title.isBlank() || FileNameParser.isJunk(artist)) return null
        return title to artist
    }
}

/** Online field auto-lookup used by the manual metadata editor (🔍 buttons). */
object ManualMetadataLookup {

    enum class Field { ARTIST, ALBUM, YEAR, GENRE, LANGUAGE }

    private suspend fun searchAll(query: String): List<Candidate> {
        if (query.isBlank()) return emptyList()
        return coroutineScope {
            val a = async(Dispatchers.IO) {
                try { ItunesApi.search(query, 15) } catch (e: CancellationException) { throw e } catch (e: Exception) { emptyList() }
            }
            val b = async(Dispatchers.IO) {
                try { DeezerApi.searchBasic(query, 15) } catch (e: CancellationException) { throw e } catch (e: Exception) { emptyList() }
            }
            val out = ArrayList<Candidate>()
            a.await()?.let { out.addAll(it) }
            b.await()?.let { out.addAll(it) }
            out
        }
    }

    private suspend fun enrichAlbums(raw: List<Candidate>): List<Candidate> {
        val ids = raw.filter { it.source == "deezer" && it.albumId > 0L }
            .map { it.albumId }.distinct().take(8)
        if (ids.isEmpty()) return raw
        val infos = coroutineScope {
            ids.map { id ->
                async(Dispatchers.IO) {
                    val info = try { DeezerApi.albumInfo(id) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
                    id to info
                }
            }.associate { it.await() }
        }
        return raw.map { c ->
            val info = infos[c.albumId]
            if (info != null) {
                c.copy(
                    year = if (c.year > 0) c.year else info.year,
                    genre = c.genre.ifBlank { info.genre },
                    genres = if (c.genres.isNotEmpty()) c.genres else info.genres,
                    coverUrl = c.coverUrl.ifBlank { info.coverUrl },
                    album = c.album.ifBlank { info.title }
                )
            } else c
        }
    }

    suspend fun lookup(
        field: Field,
        title: String,
        artist: String,
        album: String,
        durationMs: Long
    ): String {
        val cleanTitle = FileNameParser.cleanForSearch(title)
        val cleanArtist = FileNameParser.cleanForSearch(artist)
        if (cleanTitle.isBlank() && field != Field.LANGUAGE) return ""
        if (field == Field.LANGUAGE) {
            val priority = LanguageDetector.detectTitlePriority(title, artist, album)
            if (priority.isNotBlank()) return priority
            val lrc = try {
                LrclibApi.lookup(
                    artist = artist,
                    title = title,
                    album = album,
                    durationSec = (durationMs / 1000L).toInt().coerceAtLeast(0)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (lrc?.instrumental == true) return "Инструментал"
            val fromLyrics = LanguageDetector.detectFromLyrics(lrc?.lyrics)
            if (fromLyrics.isNotBlank()) return fromLyrics
            return LanguageDetector.detect(title, artist, album, "", "")
                .ifBlank { LanguageDetector.UNKNOWN }
        }
        if (field == Field.YEAR) {
            val explicit = FileNameParser.extractExplicitYear(title, album)
            if (explicit > 0) return explicit.toString()
        }
        val queries = LinkedHashSet<String>()
        if (field == Field.ARTIST) {
            queries.add(cleanTitle)
            if (cleanArtist.isNotBlank()) queries.add("$cleanTitle $cleanArtist")
        } else {
            val full = listOf(cleanTitle, cleanArtist).filter { it.isNotBlank() }.joinToString(" ")
            if (full.isNotBlank()) queries.add(full)
            if (cleanTitle != full) queries.add(cleanTitle)
        }
        val seen = HashSet<String>()
        val candidates = ArrayList<Candidate>()
        for (q in queries) {
            val raw = searchAll(q)
            if (raw.isEmpty()) continue
            val enriched = enrichAlbums(raw)
            for (c in enriched) {
                val key = "${c.source}|${c.title.lowercase()}|${c.artist.lowercase()}|${c.album.lowercase()}"
                if (seen.add(key)) candidates.add(c)
            }
            if (candidates.size >= 6 && field != Field.ARTIST) break
        }
        if (candidates.isEmpty()) return ""

        val acceptable = candidates.filter { c ->
            if (c.title.isBlank()) return@filter false
            val titleOk = TrackMatcher.titleMatches(cleanTitle, c.title) ||
                TrackMatcher.bagOfWordsSimilarity(cleanTitle, c.title) >= 0.8
            if (!titleOk) return@filter false
            
            if (field != Field.ARTIST && cleanArtist.isNotBlank()) {
                if (c.artist.isBlank() || !TrackMatcher.artistMatches(cleanArtist, c.artist)) {
                    return@filter false
                }
            }
            true
        }
        val pool = acceptable.ifEmpty { candidates.filter { it.title.isNotBlank() && (TrackMatcher.titleMatches(cleanTitle, it.title) || TrackMatcher.bagOfWordsSimilarity(cleanTitle, it.title) >= 0.65) } }
        if (pool.isEmpty()) return ""
        val sorted = pool.sortedByDescending { c ->
            var score = TrackMatcher.score(
                cleanTitle,
                if (field == Field.ARTIST) "" else cleanArtist,
                durationMs,
                c
            )
            if (cleanArtist.isNotBlank() && TrackMatcher.artistMatches(cleanArtist, c.artist)) {
                score += 0.15
            }
            if (TrackMatcher.isCompilationAlbum(c.album)) score -= 0.2
            if (c.coverUrl.isNotBlank()) score += 0.01
            score
        }
        val best = sorted.first()

        return when (field) {
            Field.ARTIST -> best.artist.trim()
            Field.ALBUM -> {
                val a = FileNameParser.sanitize(best.album)
                if (a.isNotBlank() && !FileNameParser.isBadAlbum(a)) a else cleanTitle
            }
            Field.YEAR -> {
                val explicit = FileNameParser.extractExplicitYear(title, album, cleanTitle)
                if (explicit > 0) explicit.toString()
                else {
                    val artistKey = cleanArtist.ifBlank { best.artist }
                    val eligible = sorted.filter { c ->
                        c.year in 1850..2100 &&
                            (artistKey.isBlank() || c.artist.isBlank() ||
                                TrackMatcher.artistMatches(artistKey, c.artist))
                    }
                    val nonComp = eligible.filter { !TrackMatcher.isCompilationAlbum(it.album) }.map { it.year }
                    val years = nonComp.ifEmpty { eligible.map { it.year } }
                    val y = years.minOrNull() ?: best.year
                    if (y in 1850..2100) y.toString() else ""
                }
            }
            Field.GENRE -> {
                val votes = HashMap<String, Double>()
                val counts = HashMap<String, Int>()
                fun add(raw: String, weight: Double) {
                    val norm = GenreNormalizer.normalize(raw)
                    if (norm.isBlank() || norm == GenreNormalizer.OTHER || !GenreNormalizer.isReal(norm)) return
                    votes[norm] = (votes[norm] ?: 0.0) + weight
                    counts[norm] = (counts[norm] ?: 0) + 1
                }
                for (c in sorted.take(12)) {
                    val w = if (TrackMatcher.isCompilationAlbum(c.album)) 0.4 else 1.0
                    if (c.genres.isNotEmpty()) c.genres.forEach { add(it, w) }
                    else add(c.genre, w)
                }
                votes.entries
                    .filter { (g, w) -> g != GenreNormalizer.JAZZ || (counts[g] ?: 0) >= 2 || w >= 1.8 }
                    .maxByOrNull { it.value }?.key.orEmpty()
            }
            Field.LANGUAGE -> {
                val priority = LanguageDetector.detectTitlePriority(title, artist, album)
                if (priority.isNotBlank()) return priority
                val lrc = try {
                    LrclibApi.lookup(
                        artist = artist,
                        title = title,
                        album = album,
                        durationSec = (durationMs / 1000L).toInt().coerceAtLeast(0)
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
                if (lrc?.instrumental == true) return "Инструментал"
                val fromLyrics = LanguageDetector.detectFromLyrics(lrc?.lyrics)
                if (fromLyrics.isNotBlank()) return fromLyrics
                LanguageDetector.detect(
                    title, artist, album, "", best.genre
                ).ifBlank { LanguageDetector.UNKNOWN }
            }
        }
    }
}
