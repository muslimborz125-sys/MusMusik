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
        durationSec: Int = 0
    ): String {
        // 1) Lyrics from LRCLIB (cached locally) - highest confidence.
        val lyrics = try {
            LrclibApi.getLyrics(artist, title, album, durationSec)
        } catch (e: Exception) {
            ""
        }
        if (lyrics == "__INSTRUMENTAL__") return "Инструментал"
        val fromLyrics = LanguageDetector.detectFromLyrics(cleanLyricsForDetection(lyrics))
        if (fromLyrics.isNotBlank()) return fromLyrics

        // 2) MusicBrainz release text-representation language.
        
        // 3) Heuristics (rare-script >=30% is handled inside detector) on title/artist/album.
        return LanguageDetector.detect(title, artist, album, country, genre, artistOrigin)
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
        fun add(raw: String, weight: Double) {
            val norm = GenreNormalizer.normalize(raw)
            if (norm.isBlank() || norm == GenreNormalizer.OTHER || !GenreNormalizer.isReal(norm)) return
            votes[norm] = (votes[norm] ?: 0.0) + weight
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

        // MusicBrainz track + artist tags.
        val mbid = best.mbid.ifBlank { accepted.firstOrNull { it.mbid.isNotBlank() }?.mbid.orEmpty() }
        if (mbid.isNotBlank()) {
            val recTags = try { MusicBrainz.recordingGenres(mbid) } catch (e: Exception) { emptyList() }
            for (t in recTags) add(t, 1.1)
        }
        val artistTags = try { MusicBrainz.artistGenres(artist.ifBlank { best.artist }) } catch (e: Exception) { emptyList() }
        for (t in artistTags) add(t, 0.9)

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
        // Missing/"Без альбома"/"unnamed"/folder-like album must always go through
        // the real Chromaprint/AcoustID chain, just like unknown artists.
        val rawAlbumIsUnknown = FileNameParser.isBadAlbum(
            nativeAlbumRaw, track.path, rejectFolders = true
        )
        val normalizedNativeGenreEarly = GenreNormalizer.normalize(nativeGenreRaw)
        val hasKnownCover = listOf(nativeCover, localCover, storedCover).any {
            it.isNotBlank() && java.io.File(it).exists()
        }
        // Run the acoustic fingerprint for ALL tracks with unknown artist/album,
        // missing year/genre/cover — and later also when filename lookup fails.
        val fingerprintRequired = rawArtistIsUnknown || rawAlbumIsUnknown ||
            nativeYear <= 0 || !GenreNormalizer.isReal(normalizedNativeGenreEarly) ||
            !hasKnownCover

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

        // Step 1: acoustic fingerprint via native Chromaprint + AcoustID for every
        // track without artist/album or with missing year/genre/cover.
        var fingerprintAttempted = false
        if (fingerprintRequired) {
            fingerprintAttempted = true
            val fingerprinted = tryAcousticRecognition(
                context, track, apiKey, tagTitle, tagArtist, parsedTitle, parsedArtist,
                nativeAlbumRaw, nativeYear, nativeGenreRaw, nativeCover
            )
            if (fingerprinted != null) return fingerprinted
        }

        if (!titleUsable) {
            if (!fingerprintAttempted) {
                fingerprintAttempted = true
                val fingerprinted = tryAcousticRecognition(
                    context, track, apiKey, tagTitle, tagArtist, parsedTitle, parsedArtist,
                    nativeAlbumRaw, nativeYear, nativeGenreRaw, nativeCover
                )
                if (fingerprinted != null) return fingerprinted
            }
            return fallbackMeta(
                track, tagTitle, tagArtist, parsedTitle, parsedArtist,
                tagAlbum, nativeYear, nativeGenreRaw, nativeCover
            )
        }

        // Glued "<unknown>" cards like "Музыка нас связала МИРАЖ" or
        // "Группа Блестящие За четыре моря": top-5 iTunes/Deezer, ±4 s,
        // bag-of-words >= 60 % independent of word order.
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
            val built = buildFromAccepted(
                context, track, queryTitle, queryArtist, accepted,
                queryFeatured = featuredFromNativeTitle
            )
            // Result by filename is incomplete (e.g. no album/year/genre/cover):
            // still run the acoustic fingerprint chain.
            if (false && !fingerprintAttempted && !isRecognizedComplete(built, track.path)) {
                fingerprintAttempted = true
                val fingerprinted = tryAcousticRecognition(
                    context, track, apiKey, tagTitle, tagArtist, parsedTitle, parsedArtist,
                    nativeAlbumRaw, nativeYear, nativeGenreRaw, nativeCover
                )
                if (fingerprinted != null) return fingerprinted
            }
            return built
        }

        // Filename search gave no exact match: identify by sound.
        if (!fingerprintAttempted) {
            fingerprintAttempted = true
            val fingerprinted = tryAcousticRecognition(
                context, track, apiKey, tagTitle, tagArtist, parsedTitle, parsedArtist,
                nativeAlbumRaw, nativeYear, nativeGenreRaw, nativeCover
            )
            if (fingerprinted != null) return fingerprinted
        }

        val goodNative = tagTitle.isNotBlank() && tagArtist.isNotBlank()
        if (goodNative) {
            // Tags are good, but cover, year, real genre or album may still be missing.
            val existingCover = nativeCover.ifBlank {
                MetadataStore.get(track.uri)?.coverPath.orEmpty()
            }
            val hasCover = existingCover.isNotBlank() && java.io.File(existingCover).exists()
            val normalizedNativeGenre = GenreNormalizer.normalize(nativeGenreRaw)
            val needEnrich = !hasCover || nativeYear <= 0 ||
                !GenreNormalizer.isReal(normalizedNativeGenre) ||
                FileNameParser.isBadAlbum(tagAlbum)
            if (needEnrich) {
                val candidate = try {
                    findCoverCandidate(track, queryTitle, queryArtist)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
                if (candidate != null) {
                    val downloaded = if (!hasCover && candidate.coverUrl.isNotBlank()) {
                        withContext(Dispatchers.IO) {
                            CoverArt.downloadUrl(context, track.uri, candidate.coverUrl)
                        }
                    } else ""
                    val coverOut = downloaded.ifBlank { existingCover }
                    val albumOut = singleAlbum(
                        tagTitle,
                        tagArtist,
                        sanitizeAlbum(tagAlbum, track.path).ifBlank {
                            sanitizeAlbum(candidate.album)
                        }
                    )
                    val candidateGenre = GenreNormalizer.normalize(candidate.genre)
                    val genreOut = when {
                        GenreNormalizer.isReal(normalizedNativeGenre) -> normalizedNativeGenre
                        GenreNormalizer.isReal(candidateGenre) -> candidateGenre
                        candidateGenre.isNotBlank() -> candidateGenre
                        else -> normalizedNativeGenre
                    }
                    val yearOut = nativeYear.takeIf { it > 0 } ?: candidate.year
                    val language = resolveLanguage(
                        context = context,
                        title = tagTitle,
                        artist = tagArtist,
                        album = albumOut,
                        country = candidate.country,
                        genre = genreOut,
                        artistOrigin = "",
                        releaseId = candidate.releaseId,
                        durationSec = (track.duration / 1000L).toInt()
                    )
                    if (coverOut.isNotBlank() || albumOut != tagAlbum ||
                        yearOut > 0 || genreOut != normalizedNativeGenre
                    ) {
                        return TrackMeta(
                            title = tagTitle,
                            artist = tagArtist,
                            album = albumOut,
                            year = yearOut,
                            genre = genreOut,
                            language = language,
                            coverPath = coverOut,
                            source = MetadataStore.SOURCE_ONLINE,
                            updatedAt = System.currentTimeMillis()
                        )
                    }
                }
            }
        }
        return fallbackMeta(
            track, tagTitle, tagArtist, parsedTitle, parsedArtist,
            tagAlbum, nativeYear, nativeGenreRaw, nativeCover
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
        nativeYear: Int,
        nativeGenre: String,
        nativeCover: String
    ): TrackMeta? {
        return try {
            recognizeByFingerprint(
                context, track, apiKey, tagTitle, tagArtist, parsedTitle, parsedArtist,
                nativeAlbum, nativeYear, nativeGenre, nativeCover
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
        nativeYear: Int,
        nativeGenre: String,
        nativeCover: String
    ): TrackMeta? {
        // Real native Chromaprint fingerprint (MediaExtractor + MediaCodec -> PCM).
        val fp = withContext(Dispatchers.IO) {
            AudioFingerprint.generate(context, track.uri, track.duration)
        } ?: return null
        val durationSec = fp.durationSec.takeIf { it > 0 }
            ?: (track.duration / 1000L).toInt()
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
        val year = mb?.year?.takeIf { it > 0 } ?: nativeYear
        val country = mb?.country ?: ""
        val language = resolveLanguage(context, titleOut, artistOut, albumOut, country, genre, "", mb?.releaseId.orEmpty())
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
                    // Fuzzy fallback: duration ±12s and >=55% word overlap.
                    if (!TrackMatcher.durationMatches(track.duration, it.durationMs)) return@filter false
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
                TrackMatcher.isAcceptable(title, artist, track.duration, it) ||
                    (TrackMatcher.durationMatches(track.duration, it.durationMs) &&
                        TrackMatcher.bagOfWordsSimilarity("$cleanTitle $cleanArtist".trim(), "${it.artist} ${it.title}".trim()) >= 0.55)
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
        val versioned = TrackMatcher.isVersioned(queryTitle) ||
            TrackMatcher.isVersioned(track.displayName)
        val nonCompilation = allAccepted.filter { !TrackMatcher.isCompilationAlbum(it.album) }
        val pool = if (versioned) allAccepted else nonCompilation.ifEmpty { allAccepted }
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

        // Original release year: earliest date among all duration-matched results,
        // preferring non-compilation/single/studio entries for original tracks.
        val nonCompYears = allAccepted.filter {
            it.year in 1850..2100 && !TrackMatcher.isCompilationAlbum(it.album)
        }.map { it.year }
        val allYears = allAccepted.map { it.year }.filter { it in 1850..2100 }
        val earliestOriginal = nonCompYears.ifEmpty { allYears }.minOrNull()
        val year = when {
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
            genre = GenreNormalizer.normalize(
                best.genre.ifBlank {
                    track.localMeta?.genre.orEmpty().ifBlank { track.tagGenre }
                }
            )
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
            releaseId = best.releaseId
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
        val nativeYear = year.takeIf { it > 0 } ?: track.localMeta?.year ?: track.tagYear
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
                ),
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
                ),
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
        val pool = realVotes.ifEmpty { votes }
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
