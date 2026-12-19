package com.musmusik.app

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * Coordinates on-device metadata resolution.
 *
 * The pipeline is offline-first: embedded tags and file/folder names are parsed
 * locally, then (only when needed and the device is online) iTunes + Deezer are
 * queried in parallel. MusicBrainz is a throttled fallback, AcoustID is used
 * only for untitled/unknown tracks with a configured application key, and
 * LRCLIB is used strictly for actual lyrics-based language detection.
 *
 * Every field gets its own confidence, status and source. Candidate selection
 * is version-aware and deterministic: popularity never decides metadata, album
 * names are never synthesized from the track title, and original-release years
 * are separated from edition/reissue years.
 */
object MetadataRecognizer {

    private const val TAG = "MetadataRecognizer"
    private const val SOURCE_TAGS = "tags"
    private const val SOURCE_FILENAME = "filename"
    private const val SOURCE_NONE = "none"

    internal data class LanguageResolution(
        val language: String,
        val languages: List<String>,
        val info: FieldInfo
    )

    private data class ResolvedVariant(
        val score: Double,
        val rec: Candidate,
        val accepted: List<Candidate>
    )

    private val queryCache = ConcurrentHashMap<String, List<Candidate>>()

    fun resetCaches() {
        queryCache.clear()
    }

    private fun lastFmApiKey(context: Context): String {
        return try {
            context.getSharedPreferences("musmusik", Context.MODE_PRIVATE)
                .getString("lastfm_api_key", "")?.trim().orEmpty()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read Last.fm key", e)
            ""
        }
    }

    private fun cleanLyricsForDetection(raw: String): String {
        if (raw.isBlank()) return ""
        val noTs = raw.replace(safeRegex("\\[[^\\]]*\\]"), " ")
        return noTs.replace(Regex("\\s+"), " ").trim()
    }

    private fun statusFor(confidence: Double): FieldStatus = when {
        confidence >= 0.88 -> FieldStatus.CONFIRMED
        confidence >= 0.80 -> FieldStatus.HIGH
        confidence > 0.0 -> FieldStatus.NEEDS_REVIEW
        else -> FieldStatus.UNKNOWN
    }

    private fun languageStatus(confidence: Double): FieldStatus = when {
        confidence >= 0.88 -> FieldStatus.CONFIRMED
        confidence >= 0.80 -> FieldStatus.HIGH
        confidence > 0.0 -> FieldStatus.NEEDS_REVIEW
        else -> FieldStatus.UNKNOWN
    }

    private fun instrumentalResolution(source: String, confidence: Double, method: String): LanguageResolution =
        LanguageResolution(
            language = LanguageDetector.INSTRUMENTAL,
            languages = listOf(LanguageDetector.INSTRUMENTAL),
            info = FieldInfo(source, confidence, languageStatus(confidence), method)
        )

    private fun heuristicLanguage(
        title: String,
        artist: String,
        album: String,
        genre: String,
        originalTitle: String
    ): LanguageResolution {
        val guess = LanguageDetector.detectWithConfidence(
            title = title,
            artist = artist,
            album = album,
            genre = genre,
            originalTitle = originalTitle
        )
        if (guess.language.isBlank()) {
            return LanguageResolution(
                language = LanguageDetector.UNKNOWN,
                languages = emptyList(),
                info = FieldInfo("heuristic", 0.0, FieldStatus.UNKNOWN, guess.method)
            )
        }
        val isInstrumental = guess.language == LanguageDetector.INSTRUMENTAL
        val langs = if (isInstrumental) {
            listOf(LanguageDetector.INSTRUMENTAL)
        } else {
            val list = LinkedHashSet<String>()
            list.add(guess.language)
            for (alt in guess.alternatives) {
                if (alt.isNotBlank() && alt != LanguageDetector.UNKNOWN) list.add(alt)
            }
            list.toList()
        }
        val status = languageStatus(guess.confidence)
        val source = when {
            isInstrumental -> "instrumental_marker"
            guess.method.startsWith("title_script") -> "title_script"
            guess.method.startsWith("title_diacritics") -> "title_diacritics"
            guess.method.startsWith("title_words") -> "title_words"
            guess.method.startsWith("album") -> "album_script"
            guess.method.startsWith("arabic") -> "arabic_recitation"
            else -> "heuristic"
        }
        return LanguageResolution(
            language = guess.language,
            languages = langs,
            info = FieldInfo(source, guess.confidence, status, guess.method)
        )
    }

    private fun hasVocalEvidence(
        title: String,
        artist: String,
        album: String,
        genre: String,
        originalTitle: String
    ): Boolean {
        val normGenre = GenreNormalizer.normalize(genre)
        if (normGenre in setOf(
                GenreNormalizer.POP, GenreNormalizer.RAP, GenreNormalizer.RNB,
                GenreNormalizer.ROCK, GenreNormalizer.ALTERNATIVE, GenreNormalizer.CHANSON_FOLK
            )
        ) return true
        val text = listOf(title, artist, album, originalTitle)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        if (safeRegex("(?iu)(?:\\bfeat\\.?|\\bft\\.?|\\bfeaturing\\b|при\\s+участии)")
                .containsMatchIn(text)
        ) return true
        if (artist.contains('&') || artist.contains(',')) return true
        if (FileNameParser.featuredArtists(title).isNotEmpty() ||
            FileNameParser.featuredArtists(originalTitle).isNotEmpty()
        ) return true
        return false
    }

    /**
     * Language selection: actual lyrics (LRCLIB) and specialized script/recitation
     * signals only. Country of origin and artist nationality are never used.
     * Missing evidence yields UNKNOWN, and explicit instrumental markers yield
     * "Инструментал" instead of a random language.
     */
    internal suspend fun resolveLanguage(
        title: String,
        artist: String,
        album: String,
        genre: String,
        durationMs: Long,
        originalTitle: String = ""
    ): LanguageResolution {
        // Explicit markers / dedicated lyric API result win over title guesses.
        if (LanguageDetector.isInstrumental(title, album, genre) ||
            LanguageDetector.isInstrumental(originalTitle, album, genre)
        ) {
            return instrumentalResolution("instrumental_marker", 0.86, "instrumental_marker")
        }

        // Cyrillic title / Quran recitation are strong script locks that wrong
        // lyrics or Latin bracket descriptors must not override.
        val priority = LanguageDetector.detectTitlePriority(title, artist, album)
            .ifBlank { LanguageDetector.detectTitlePriority(originalTitle, artist, album) }
        if (priority.isNotBlank()) {
            return LanguageResolution(
                language = priority,
                languages = listOf(priority),
                info = FieldInfo("title_script", 0.80, FieldStatus.HIGH, "title_or_recitation")
            )
        }

        // Strict LRCLIB lookup: duration ±10 s + artist/title validation.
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
            Log.w(TAG, "LRCLIB lookup failed for language detection", e)
            null
        }
        if (lrc?.instrumental == true) {
            // LRCLIB occasionally marks a vocal track as instrumental. Never
            // override clear vocal evidence (features, pop/rap genres, etc.).
            if (!hasVocalEvidence(title, artist, album, genre, originalTitle)) {
                return instrumentalResolution("lrclib_instrumental", 0.95, "lrclib_instrumental")
            }
        }
        val lyrics = lrc?.lyrics
        if (!lyrics.isNullOrBlank()) {
            val cleaned = cleanLyricsForDetection(lyrics)
            val guess = LanguageDetector.detectFromLyricsDetailed(cleaned)
            if (guess.language.isNotBlank()) {
                val langs = ArrayList<String>()
                langs.add(guess.language)
                for (alt in guess.alternatives) {
                    if (langs.size >= 2) break
                    if (alt.isNotBlank() && alt != LanguageDetector.UNKNOWN &&
                        alt != guess.language && !langs.contains(alt)
                    ) langs.add(alt)
                }
                return LanguageResolution(
                    language = guess.language,
                    languages = langs,
                    info = FieldInfo(
                        "lrclib_lyrics",
                        guess.confidence,
                        languageStatus(guess.confidence),
                        guess.method
                    )
                )
            }
        }

        // No usable lyrics: weak title/script heuristic, marked for review.
        return heuristicLanguage(title, artist, album, genre, originalTitle)
    }

    private suspend fun resolveGenres(
        context: Context,
        artist: String,
        title: String,
        ranked: List<MetadataPolicy.RankedCandidate>,
        best: Candidate?,
        nativeGenre: String
    ): MetadataPolicy.GenreResolution {
        if (ranked.isEmpty() && nativeGenre.isBlank()) {
            return MetadataPolicy.resolveGenres(nativeGenre, ranked, emptyList())
        }
        val extraTags = ArrayList<Pair<String, Double>>()

        // MusicBrainz recording tags are an independent source (not artist-wide
        // popularity). Use only when a concrete recording id is known.
        val mbid = best?.mbid?.takeIf { it.isNotBlank() }
            ?: ranked.firstOrNull { it.acceptable && it.candidate.mbid.isNotBlank() }?.candidate?.mbid.orEmpty()
        if (mbid.isNotBlank()) {
            val recTags = try {
                MusicBrainz.recordingGenres(mbid)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "MusicBrainz recording genres failed", e)
                emptyList()
            }
            for (t in recTags) extraTags.add(t to 1.15)
        }

        // Optional Last.fm tags when the user configured a key.
        val apiKey = lastFmApiKey(context)
        if (apiKey.isNotBlank()) {
            val tagArtist = artist.ifBlank { best?.artist.orEmpty() }
            val tagTitle = title.ifBlank { best?.title.orEmpty() }
            if (tagArtist.isNotBlank() && tagTitle.isNotBlank()) {
                val trackTags = try {
                    LastFmApi.trackTopTags(tagArtist, tagTitle, apiKey)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emptyList()
                }
                val maxTrack = trackTags.maxOfOrNull { it.weight } ?: 0.0
                for (t in trackTags.take(10)) {
                    val w = if (maxTrack > 0) t.weight / maxTrack else 0.5
                    extraTags.add(t.name to (0.8 + w * 0.6))
                }
            }
            if (tagArtist.isNotBlank()) {
                val artistTags = try {
                    LastFmApi.artistTopTags(tagArtist, apiKey)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emptyList()
                }
                val maxArtist = artistTags.maxOfOrNull { it.weight } ?: 0.0
                for (t in artistTags.take(10)) {
                    val w = if (maxArtist > 0) t.weight / maxArtist else 0.5
                    extraTags.add(t.name to (0.45 + w * 0.35))
                }
            }
        }
        return MetadataPolicy.resolveGenres(nativeGenre, ranked, extraTags)
    }

    private fun fieldInfoOf(resolution: MetadataPolicy.AlbumResolution): FieldInfo =
        if (resolution.album.isBlank()) FieldInfo.unknown()
        else FieldInfo(resolution.source, resolution.confidence, resolution.status, resolution.note)

    private fun fieldInfoOf(resolution: MetadataPolicy.YearResolution): FieldInfo =
        if (resolution.year <= 0) FieldInfo.unknown()
        else FieldInfo(resolution.source, resolution.confidence, resolution.status, resolution.note)

    private fun fieldInfoOf(resolution: MetadataPolicy.GenreResolution): FieldInfo =
        if (resolution.primary.isBlank()) FieldInfo.unknown()
        else FieldInfo(resolution.source, resolution.confidence, resolution.status, "votes")

    suspend fun recognize(context: Context, track: ScanTrack, apiKey: String): TrackMeta? {
        if (MetadataStore.isManuallyEdited(track.uri)) return MetadataStore.get(track.uri)
        return recognizeInternal(context, track, apiKey)
    }

    /**
     * Real catalog candidates for the grounded AI verifier. Uses the same cached
     * iTunes/Deezer search as the regular pass, so usually no extra requests are
     * needed.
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
            Log.w(TAG, "AI candidate search failed", e)
            emptyList()
        }
        if (raw.isEmpty()) return emptyList()
        val enriched = try {
            enrichDeezerAll(raw, 3)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "AI candidate enrichment failed", e)
            raw
        }
        val ranked = MetadataPolicy.rankCandidates(
            queryTitle = title,
            queryArtist = artist,
            durationMs = track.duration,
            candidates = enriched,
            queryContext = track.displayName,
            albumHint = track.tagAlbum
        ).filter { it.acceptable }
        return ranked
            .distinctBy {
                "${it.candidate.source}|${it.candidate.artist.lowercase()}|" +
                    "${it.candidate.title.lowercase()}|${it.candidate.album.lowercase()}"
            }
            .take(3)
            .map { r ->
                val c = r.candidate
                val g = GenreNormalizer.normalize(c.genre)
                AiMetadataVerifier.AiCandidate(
                    title = c.title,
                    artist = c.artist,
                    album = c.album,
                    year = c.originalYear.takeIf { it in 1850..2100 }
                        ?: c.year.takeIf { it in 1850..2100 } ?: 0,
                    genre = if (GenreNormalizer.isReal(g)) g else "",
                    durationMs = c.durationMs,
                    source = c.source,
                    releaseType = MetadataPolicy.classifyReleaseType(c).value
                )
            }
    }

    /**
     * Full re-scan support for manually edited tracks: lookup uses the user's
     * corrected artist/title so only empty fields can be filled later.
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

    /**
     * Offline-only recognition from embedded tags and the file/folder name.
     * No catalog, lyric, cover or fingerprint request is made. The scanner
     * stores this result with needsRetry=true so online enrichment can happen
     * when connectivity returns.
     */
    fun recognizeOffline(track: ScanTrack): TrackMeta? {
        val local = track.localMeta
        val storedMeta = MetadataStore.get(track.uri)
        val nativeTitleRaw = local?.title?.takeIf { it.isNotBlank() } ?: track.tagTitle.trim()
        val nativeArtistRaw = local?.artist?.takeIf { it.isNotBlank() } ?: track.tagArtist.trim()
        val nativeAlbumRaw = local?.album?.takeIf { it.isNotBlank() } ?: track.tagAlbum.trim()
        val nativeGenreRaw = local?.genre?.takeIf { it.isNotBlank() } ?: track.tagGenre.trim()
        val localCover = local?.coverPath.orEmpty()
        val storedCover = storedMeta?.coverPath.orEmpty()
        val nativeCover = listOf(localCover, storedCover)
            .firstOrNull { it.isNotBlank() && java.io.File(it).exists() }
            ?: localCover.ifBlank { storedCover }

        val titleTag = FileNameParser.cleanTagValue(nativeTitleRaw)
        val artistTag = FileNameParser.cleanTagValue(nativeArtistRaw)
        val albumTag = FileNameParser.cleanTagValue(nativeAlbumRaw)
        val cleanNativeTitle = titleTag.value.ifBlank { nativeTitleRaw }
        val cleanNativeArtist = artistTag.value.ifBlank { nativeArtistRaw }
        val cleanNativeAlbum = albumTag.value.ifBlank { nativeAlbumRaw }

        val featuredFromNativeTitle = FileNameParser.featuredArtists(cleanNativeTitle)
        var tagTitle = if (FileNameParser.looksBad(cleanNativeTitle) ||
            FileNameParser.isGenericTitle(cleanNativeTitle)
        ) "" else FileNameParser.cleanTitle(FileNameParser.sanitize(cleanNativeTitle))
        var tagArtist = if (FileNameParser.isJunk(cleanNativeArtist) ||
            FileNameParser.looksBad(cleanNativeArtist) ||
            FileNameParser.isGenericTitle(cleanNativeArtist) ||
            FileNameParser.isFolderLike(cleanNativeArtist, track.path)
        ) "" else FileNameParser.sanitize(cleanNativeArtist)
        var tagAlbum = if (FileNameParser.isBadAlbum(cleanNativeAlbum, track.path, rejectFolders = true)) "" else
            FileNameParser.sanitize(cleanNativeAlbum)

        val prefixAlbumHint = artistTag.albumHint.ifBlank { titleTag.albumHint }
            .ifBlank { albumTag.albumHint }
        if (tagAlbum.isBlank() && prefixAlbumHint.isNotBlank()) {
            val hint = FileNameParser.sanitize(prefixAlbumHint)
            if (hint.isNotBlank() &&
                !FileNameParser.isBadAlbum(hint, track.path, rejectFolders = true) &&
                !hint.equals(tagTitle, ignoreCase = true)
            ) {
                tagAlbum = hint
            }
        }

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
        val explicitYear = FileNameParser.extractExplicitYear(
            nativeTitleRaw, track.tagTitle, tagTitle,
            nativeAlbumRaw, track.tagAlbum, tagAlbum, track.displayName
        ).takeIf { it > 0 } ?: 0

        return fallbackMeta(
            track, tagTitle, tagArtist, parsedTitle, parsedArtist,
            tagAlbum, explicitYear, nativeGenreRaw, nativeCover
        )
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

        val titleTag = FileNameParser.cleanTagValue(nativeTitleRaw)
        val artistTag = FileNameParser.cleanTagValue(nativeArtistRaw)
        val albumTag = FileNameParser.cleanTagValue(nativeAlbumRaw)
        val cleanNativeTitle = titleTag.value.ifBlank { nativeTitleRaw }
        val cleanNativeArtist = artistTag.value.ifBlank { nativeArtistRaw }
        val cleanNativeAlbum = albumTag.value.ifBlank { nativeAlbumRaw }

        val rawArtistIsUnknown = cleanNativeArtist.isBlank() ||
            FileNameParser.isJunk(cleanNativeArtist) ||
            FileNameParser.isGenericTitle(cleanNativeArtist) ||
            cleanNativeArtist.trim().equals("<unknown>", ignoreCase = true) ||
            FileNameParser.looksBad(cleanNativeArtist) ||
            FileNameParser.isFolderLike(cleanNativeArtist, track.path)

        val featuredFromNativeTitle = FileNameParser.featuredArtists(cleanNativeTitle)
        var tagTitle = if (FileNameParser.looksBad(cleanNativeTitle) ||
            FileNameParser.isGenericTitle(cleanNativeTitle)
        ) "" else FileNameParser.cleanTitle(FileNameParser.sanitize(cleanNativeTitle))
        var tagArtist = if (FileNameParser.isJunk(cleanNativeArtist) ||
            FileNameParser.looksBad(cleanNativeArtist) ||
            FileNameParser.isGenericTitle(cleanNativeArtist) ||
            FileNameParser.isFolderLike(cleanNativeArtist, track.path)
        ) "" else FileNameParser.sanitize(cleanNativeArtist)
        var tagAlbum = if (FileNameParser.isBadAlbum(cleanNativeAlbum, track.path, rejectFolders = true)) "" else
            FileNameParser.sanitize(cleanNativeAlbum)
        val tagPrefixHint = artistTag.albumHint.ifBlank { titleTag.albumHint }
            .ifBlank { albumTag.albumHint }
        val fileNameAlbumHint = FileNameParser.leadingAlbumHint(track.displayName)
        if (tagAlbum.isBlank() && tagPrefixHint.isNotBlank()) {
            val hint = FileNameParser.sanitize(tagPrefixHint)
            if (hint.isNotBlank() &&
                !FileNameParser.isBadAlbum(hint, track.path, rejectFolders = true) &&
                !hint.equals(tagTitle, ignoreCase = true)
            ) {
                tagAlbum = hint
            }
        }
        val artistUnknownEffective = rawArtistIsUnknown ||
            FileNameParser.cleanForSearch(cleanNativeArtist).isBlank()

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
                    val top = special.first()
                    return buildFromAccepted(
                        context, track, top.title, top.artist, special,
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
            Log.w(TAG, "Online lookup failed for ${track.displayName}", e)
            emptyList()
        }

        if (accepted.isEmpty() && parsedTitle.isNotBlank() &&
            !parsedTitle.equals(queryTitle, true)
        ) {
            accepted = try {
                findAcceptedOnline(track, parsedTitle, parsedArtist, allowMusicBrainz = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
        }

        // Reversed "Title - Artist" tags: only accept a swapped query when it
        // strictly matches both names and the duration, then correct the fields.
        if (accepted.isEmpty() && queryTitle.isNotBlank() && queryArtist.isNotBlank()) {
            val swappedRaw = try {
                findAcceptedOnline(track, queryArtist, queryTitle, allowMusicBrainz = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            val swappedStrict = swappedRaw.filter { c ->
                TrackMatcher.durationMatches(track.duration, c.durationMs) &&
                    TrackMatcher.titleMatches(queryArtist, c.title) &&
                    TrackMatcher.artistMatches(queryTitle, c.artist)
            }
            if (swappedStrict.isNotEmpty()) {
                return buildFromAccepted(
                    context, track, queryArtist, queryTitle, swappedStrict,
                    queryFeatured = FileNameParser.featuredArtists(queryArtist)
                )
            }
        }

        if (goodNative) {
            val existingCover = nativeCover
            val hasCover = existingCover.isNotBlank() && java.io.File(existingCover).exists()
            val normalizedNativeGenre = GenreNormalizer.normalize(nativeGenreRaw)
            val effectiveAlbumHint = tagAlbum.ifBlank { tagPrefixHint }.ifBlank { fileNameAlbumHint }
            val needEnrich = !hasCover ||
                (explicitYear <= 0 && nativeYear <= 0) ||
                !GenreNormalizer.isReal(normalizedNativeGenre) ||
                FileNameParser.isBadAlbum(tagAlbum, track.path, rejectFolders = true) ||
                tagAlbum.isBlank()
            val enrichmentPool: List<Candidate> = if (!needEnrich) {
                emptyList()
            } else if (accepted.isNotEmpty()) {
                accepted
            } else {
                try {
                    listOfNotNull(findCoverCandidate(track, queryTitle, queryArtist))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Cover/catalog enrichment failed for ${track.displayName}", e)
                    emptyList()
                }
            }
            val ranked = if (enrichmentPool.isNotEmpty()) {
                MetadataPolicy.rankCandidates(
                    queryTitle = queryTitle,
                    queryArtist = queryArtist,
                    durationMs = track.duration,
                    candidates = enrichmentPool,
                    queryContext = track.displayName,
                    albumHint = effectiveAlbumHint
                )
            } else emptyList()
            val acceptedBest = ranked.firstOrNull { it.acceptable }?.candidate
                ?: enrichmentPool.firstOrNull()
            val acceptedList = ranked.filter { it.acceptable }.map { it.candidate }
                .ifEmpty { if (acceptedBest != null) listOf(acceptedBest) else emptyList() }

            val downloaded = if (!hasCover && acceptedBest != null &&
                acceptedBest.coverUrl.isNotBlank()
            ) {
                withContext(Dispatchers.IO) {
                    CoverArt.downloadUrl(context, track.uri, acceptedBest.coverUrl)
                }
            } else ""
            val coverOut = downloaded.ifBlank { existingCover }

            val albumRes = MetadataPolicy.resolveAlbum(
                title = tagTitle,
                path = track.path,
                nativeAlbum = tagAlbum,
                ranked = ranked,
                nativeSource = SOURCE_TAGS
            )
            val yearRes = MetadataPolicy.resolveYear(
                queryTitle = tagTitle,
                queryArtist = queryArtist,
                queryContext = track.displayName,
                explicitYear = explicitYear,
                nativeYear = nativeYear,
                best = acceptedBest,
                accepted = acceptedList,
                albumHint = effectiveAlbumHint
            )
            val genreRes = resolveGenres(
                context = context,
                artist = tagArtist,
                title = tagTitle,
                ranked = ranked,
                best = acceptedBest,
                nativeGenre = nativeGenreRaw
            )
            val langRes = resolveLanguage(
                title = tagTitle,
                artist = tagArtist,
                album = albumRes.album,
                genre = genreRes.primary,
                durationMs = track.duration,
                originalTitle = tagTitle
            )
            val titleInfo = local?.titleInfo?.takeIf {
                local.title == tagTitle && it.isReliable
            } ?: FieldInfo(SOURCE_TAGS, 0.80, FieldStatus.HIGH, "embedded_tag")
            val artistInfo = local?.artistInfo?.takeIf {
                local.artist == tagArtist && it.isReliable
            } ?: FieldInfo(SOURCE_TAGS, 0.80, FieldStatus.HIGH, "embedded_tag")
            return TrackMeta(
                title = tagTitle,
                artist = tagArtist,
                album = albumRes.album,
                year = yearRes.year,
                genre = genreRes.primary,
                language = langRes.language,
                coverPath = coverOut,
                source = if (acceptedBest != null || downloaded.isNotBlank()) {
                    MetadataStore.SOURCE_ONLINE
                } else MetadataStore.SOURCE_TAGS,
                updatedAt = System.currentTimeMillis(),
                genres = genreRes.genres,
                languages = langRes.languages,
                originalYear = yearRes.originalYear,
                editionYear = yearRes.editionYear,
                releaseType = albumRes.releaseType,
                titleInfo = titleInfo,
                artistInfo = artistInfo,
                albumInfo = fieldInfoOf(albumRes),
                genreInfo = fieldInfoOf(genreRes),
                yearInfo = fieldInfoOf(yearRes),
                languageInfo = langRes.info
            )
        }

        if (accepted.isNotEmpty()) {
            return buildFromAccepted(
                context, track, queryTitle, queryArtist, accepted,
                queryFeatured = featuredFromNativeTitle
            )
        }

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
            Log.w(TAG, "Fingerprint recognition failed for ${track.displayName}", e)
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
        // AcoustID requires a user-supplied application key. Without a key we
        // avoid expensive PCM decoding / fingerprint generation entirely.
        if (apiKey.isBlank()) return null

        val fp = withContext(Dispatchers.IO) {
            AudioFingerprint.generate(context, track.uri, track.duration)
        } ?: return null
        val durationSec = fp.durationSec.takeIf { it > 0 } ?: 0
        if (durationSec <= 0 || fp.fingerprint.isBlank()) return null

        val matches = withContext(Dispatchers.IO) {
            try {
                AcoustId.lookupAll(apiKey, fp.fingerprint, durationSec)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "AcoustID lookup failed", e)
                emptyList()
            }
        }
        if (matches.isEmpty()) return null

        val existingTitle = tagTitle.ifBlank { parsedTitle }
        val existingArtist = tagArtist.ifBlank { parsedArtist }

        if (existingTitle.isNotBlank() && existingArtist.isNotBlank()) {
            val existingCandidates = try {
                findAcceptedOnline(track, existingTitle, existingArtist, allowMusicBrainz = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            val existingOk = existingCandidates.any { c ->
                TrackMatcher.durationMatches(track.duration, c.durationMs) &&
                    hasStrongNameMatch(existingTitle, existingArtist, c)
            }
            if (existingOk) return null
        }

        val resolved = ArrayList<ResolvedVariant>()
        for (m in matches.take(5)) {
            val rec = m.candidate
            if (rec.title.isBlank()) continue
            if (tagArtist.isNotBlank() && rec.artist.isNotBlank() &&
                !TrackMatcher.artistMatches(tagArtist, rec.artist)
            ) continue
            if (tagTitle.isNotBlank() && !TrackMatcher.titleMatches(tagTitle, rec.title)) continue
            val recAlbum = sanitizeAlbum(rec.album)
            val acceptedStrict = try {
                findAcceptedOnline(track, rec.title, rec.artist, allowMusicBrainz = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            val acceptedBase = acceptedStrict.ifEmpty {
                try { findFingerprintMatches(track, rec.title, rec.artist) } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emptyList()
                }
            }
            val accepted = if (recAlbum.isBlank()) acceptedBase else acceptedBase.map { c ->
                if (sanitizeAlbum(c.album).isBlank()) {
                    c.copy(
                        album = recAlbum,
                        releaseGroupId = c.releaseGroupId.ifBlank { rec.releaseGroupId }
                    )
                } else c
            }
            resolved.add(ResolvedVariant(m.score, rec, accepted))
        }
        if (resolved.isEmpty()) return null

        val bestResolved = resolved.maxByOrNull { rv ->
            val ranked = MetadataPolicy.rankCandidates(
                queryTitle = rv.rec.title,
                queryArtist = rv.rec.artist,
                durationMs = track.duration,
                candidates = rv.accepted,
                queryContext = track.displayName,
                albumHint = nativeAlbum
            )
            val bestScore = ranked.firstOrNull { it.acceptable }?.score ?: 0.0
            rv.score * 0.25 + bestScore * 0.75
        } ?: return null

        val rec = bestResolved.rec
        val accepted = bestResolved.accepted
        if (accepted.isNotEmpty()) {
            val built = buildFromAccepted(
                context, track, rec.title, rec.artist, accepted,
                queryFeatured = FileNameParser.featuredArtists(rec.title)
            )
            return fillAcoustIdFallbacks(context, track, built, rec, nativeCover)
        }

        val firstMb: Candidate? = if (rec.mbid.isNotBlank()) {
            withContext(Dispatchers.IO) {
                try { MusicBrainz.byRecordingId(rec.mbid) } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
            }
        } else null
        val mb: Candidate? = if (firstMb != null) {
            withContext(Dispatchers.IO) {
                try { MusicBrainz.enrich(firstMb) } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    firstMb
                }
            }
        } else null
        val titleOut = FileNameParser.cleanTitle(FileNameParser.sanitize(rec.title))
            .ifBlank { tagTitle.ifBlank { parsedTitle } }
        val artistOut = mergeArtists(rec.artist, rec.contributors, emptyList())
            .ifBlank { tagArtist.ifBlank { parsedArtist } }
        val nativeAlbumClean = sanitizeAlbum(nativeAlbum, track.path)
        val candidatesForRank = listOfNotNull(mb, rec)
        val ranked = MetadataPolicy.rankCandidates(
            queryTitle = titleOut,
            queryArtist = artistOut,
            durationMs = track.duration,
            candidates = candidatesForRank,
            queryContext = track.displayName,
            albumHint = nativeAlbumClean
        )
        val acceptedCandidates = ranked.filter { it.acceptable }.map { it.candidate }
        val best = ranked.firstOrNull { it.acceptable }?.candidate ?: mb ?: rec
        val albumRes = MetadataPolicy.resolveAlbum(
            title = titleOut,
            path = track.path,
            nativeAlbum = nativeAlbumClean,
            ranked = ranked,
            nativeSource = SOURCE_TAGS
        )
        val yearRes = MetadataPolicy.resolveYear(
            queryTitle = titleOut,
            queryArtist = artistOut,
            queryContext = track.displayName,
            explicitYear = explicitYear,
            nativeYear = track.localMeta?.year?.takeIf { it > 0 } ?: track.tagYear,
            best = best,
            accepted = acceptedCandidates,
            albumHint = nativeAlbumClean
        )
        val genreRes = resolveGenres(
            context = context,
            artist = artistOut,
            title = titleOut,
            ranked = ranked,
            best = best,
            nativeGenre = nativeGenre
        )
        val langRes = resolveLanguage(
            title = titleOut,
            artist = artistOut,
            album = albumRes.album,
            genre = genreRes.primary,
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
        val titleStatus = if (acceptedCandidates.isNotEmpty()) FieldStatus.HIGH else FieldStatus.NEEDS_REVIEW
        return TrackMeta(
            title = titleOut,
            artist = artistOut,
            album = albumRes.album,
            year = yearRes.year,
            genre = genreRes.primary,
            language = langRes.language,
            coverPath = cover.ifBlank { nativeCover },
            source = MetadataStore.SOURCE_ONLINE,
            mbid = rec.mbid,
            updatedAt = System.currentTimeMillis(),
            genres = genreRes.genres,
            languages = langRes.languages,
            originalYear = yearRes.originalYear,
            editionYear = yearRes.editionYear,
            releaseType = albumRes.releaseType,
            titleInfo = FieldInfo("acoustid", if (acceptedCandidates.isNotEmpty()) 0.84 else 0.66, titleStatus, "fingerprint"),
            artistInfo = FieldInfo("acoustid", if (acceptedCandidates.isNotEmpty()) 0.84 else 0.66, titleStatus, "fingerprint"),
            albumInfo = fieldInfoOf(albumRes),
            genreInfo = fieldInfoOf(genreRes),
            yearInfo = fieldInfoOf(yearRes),
            languageInfo = langRes.info
        )
    }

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

    private suspend fun fillAcoustIdFallbacks(
        context: Context,
        track: ScanTrack,
        built: TrackMeta,
        rec: Candidate,
        nativeCover: String
    ): TrackMeta {
        var result = built
        val recAlbum = sanitizeAlbum(rec.album)
        val titleNorm = TrackMatcher.normalize(result.title)
        val recAlbumNorm = TrackMatcher.normalize(recAlbum)
        if (result.album.isBlank() && recAlbum.isNotBlank() &&
            !(titleNorm.isNotBlank() && recAlbumNorm == titleNorm)
        ) {
            result = result.copy(
                album = recAlbum,
                albumInfo = FieldInfo("acoustid", 0.72, FieldStatus.NEEDS_REVIEW, "acoustid_release")
            )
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
                val mbAlbum = sanitizeAlbum(mb.album)
                val canUseMbAlbum = result.album.isBlank() && mbAlbum.isNotBlank() &&
                    TrackMatcher.normalize(mbAlbum) != titleNorm
                val mbGenre = GenreNormalizer.normalize(mb.genre)
                val mbYear = mb.originalYear.takeIf { it in 1850..2100 }
                    ?: mb.year.takeIf { it in 1850..2100 } ?: 0
                result = result.copy(
                    album = if (canUseMbAlbum) mbAlbum else result.album,
                    albumInfo = if (canUseMbAlbum) {
                        FieldInfo("musicbrainz", 0.72, FieldStatus.NEEDS_REVIEW, "release")
                    } else result.albumInfo,
                    year = if (result.year > 0) result.year else mbYear,
                    originalYear = if (result.year > 0) result.originalYear else {
                        mb.originalYear.takeIf { it in 1850..2100 } ?: 0
                    },
                    editionYear = if (result.year > 0) result.editionYear else {
                        mb.editionYear.takeIf { it in 1850..2100 } ?: mbYear
                    },
                    yearInfo = if (result.year <= 0 && mbYear > 0) {
                        FieldInfo("musicbrainz", 0.75, FieldStatus.NEEDS_REVIEW, "release_group")
                    } else result.yearInfo,
                    genre = if (GenreNormalizer.isReal(mbGenre) && missingGenre) mbGenre else result.genre,
                    genreInfo = if (GenreNormalizer.isReal(mbGenre) && missingGenre) {
                        FieldInfo("musicbrainz", 0.70, FieldStatus.NEEDS_REVIEW, "recording_tag")
                    } else result.genreInfo,
                    genres = if (GenreNormalizer.isReal(mbGenre) && missingGenre) {
                        (listOf(mbGenre) + result.genres).distinct().take(3)
                    } else result.genres,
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

        return result.copy(
            coverPath = cover.ifBlank { nativeCover },
            mbid = result.mbid.ifBlank { rec.mbid }
        )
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
        val displayBase = track.displayName.replace('_', ' ')
        val hasDashSeparator = Regex("\\s+[-–—]\\s+").containsMatchIn(displayBase)
        val wholeCleanName = if (cleanArtist.isBlank() && !hasDashSeparator) {
            FileNameParser.cleanForSearch(displayBase, track.path)
        } else ""
        val queries = LinkedHashSet<String>()
        val fullQuery = buildQuery(title, artist, track.path)
        if (fullQuery.isNotBlank()) queries.add(fullQuery)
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
        // Files without " - " often have artist and title glued together in
        // the filename; always search the whole cleaned filename as fallback.
        if (wholeCleanName.isNotBlank()) queries.add(wholeCleanName)

        val queryProfile = MetadataPolicy.versionProfile(title, track.displayName)
        fun versionOk(c: Candidate): Boolean {
            val releaseType = MetadataPolicy.classifyReleaseType(c)
            val profile = MetadataPolicy.versionProfile(
                c.title,
                c.album,
                if (releaseType == ReleaseType.LIVE) "Live" else "",
                if (releaseType == ReleaseType.REMIX) "Remix" else ""
            )
            return MetadataPolicy.versionCompatibility(queryProfile, profile).compatible
        }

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
                accepted = enriched.filter { candidate ->
                    if (!versionOk(candidate)) return@filter false
                    val strict = TrackMatcher.isAcceptable(title, artist, track.duration, candidate)
                    if (strict) return@filter true
                    if (wholeCleanName.isNotBlank() &&
                        TrackMatcher.isAcceptable(wholeCleanName, "", track.duration, candidate)
                    ) return@filter true
                    if (!TrackMatcher.durationMatches(track.duration, candidate.durationMs)) return@filter false
                    if (wholeCleanName.isNotBlank()) {
                        val candArtistInName = candidate.artist.isNotBlank() &&
                            TrackMatcher.containsAllTokens(wholeCleanName, candidate.artist)
                        val nameTitleSim = TrackMatcher.similarity(
                            TrackMatcher.normalize(wholeCleanName),
                            TrackMatcher.normalize(candidate.title)
                        )
                        if (candArtistInName &&
                            (nameTitleSim >= 0.60 ||
                                TrackMatcher.bagOfWordsSimilarity(
                                    wholeCleanName,
                                    "${candidate.artist} ${candidate.title}"
                                ) >= 0.55)
                        ) return@filter true
                    }
                    if (cleanArtist.isNotBlank() &&
                        !TrackMatcher.artistMatches(cleanArtist, candidate.artist)
                    ) return@filter false
                    val queryPhrase = listOf(cleanTitle, cleanArtist)
                        .filter { s -> s.isNotBlank() }.joinToString(" ")
                    val candPhrase = "${candidate.artist} ${candidate.title}".trim()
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
                    Log.w(TAG, "MusicBrainz search failed", e)
                    emptyList()
                }
            }
            accepted = mb.filter {
                versionOk(it) && TrackMatcher.isAcceptable(title, artist, track.duration, it)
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
            .take(8)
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
                val genres = LinkedHashSet<String>()
                genres.addAll(c.genres)
                if (c.genre.isNotBlank()) genres.add(c.genre)
                genres.addAll(info.genres)
                if (info.genre.isNotBlank()) genres.add(info.genre)
                val editionYear = c.editionYear.takeIf { it in 1850..2100 }
                    ?: info.year.takeIf { it in 1850..2100 } ?: 0
                val originalYear = c.originalYear.takeIf { it in 1850..2100 }
                    ?: info.originalYear.takeIf { it in 1850..2100 } ?: 0
                c.copy(
                    year = c.year.takeIf { it in 1850..2100 }
                        ?: originalYear.takeIf { it > 0 } ?: editionYear,
                    originalYear = originalYear,
                    editionYear = editionYear,
                    genre = c.genre.ifBlank { info.genre },
                    genres = genres.toList(),
                    coverUrl = c.coverUrl.ifBlank { info.coverUrl },
                    album = c.album.ifBlank { info.title },
                    releaseType = c.releaseType.ifBlank { info.recordType },
                    trackCount = if (c.trackCount > 0) c.trackCount else info.trackCount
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
                return MetadataPolicy.rankCandidates(
                    queryTitle = title,
                    queryArtist = lookupArtist,
                    durationMs = track.duration,
                    candidates = acceptable,
                    queryContext = track.displayName,
                    albumHint = track.tagAlbum
                ).firstOrNull { it.acceptable }?.candidate
                    ?: acceptable.maxByOrNull { c ->
                        TrackMatcher.score(title, artist, track.duration, c) +
                            (if (c.coverUrl.isNotBlank()) 0.05 else 0.0)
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
        val explicitYear = FileNameParser.extractExplicitYear(
            queryTitle, track.localMeta?.title, track.tagTitle,
            track.localMeta?.album, track.tagAlbum, track.displayName
        )

        val initialRanked = MetadataPolicy.rankCandidates(
            queryTitle = queryTitle,
            queryArtist = queryArtist,
            durationMs = track.duration,
            candidates = accepted,
            queryContext = track.displayName,
            albumHint = track.tagAlbum
        )
        val acceptableInitial = initialRanked.filter { it.acceptable }
        val nonCompilationAccepted = accepted.filter { !TrackMatcher.isCompilationAlbum(it.album) }
        val candidatePool = if (acceptableInitial.isNotEmpty()) {
            acceptableInitial.map { it.candidate }.filter { !TrackMatcher.isCompilationAlbum(it.album) }
                .ifEmpty { acceptableInitial.map { it.candidate } }
        } else {
            // Accepted list was already strictly validated; policy may still
            // rank lower due to an unusual glued query. Keep only version-safe
            // candidates from the original accepted list.
            nonCompilationAccepted.ifEmpty { accepted }
        }
        var best = candidatePool.maxByOrNull { c ->
            MetadataPolicy.rankCandidates(
                queryTitle, queryArtist, track.duration, listOf(c),
                queryContext = track.displayName, albumHint = track.tagAlbum
            ).firstOrNull()?.score ?: 0.0
        } ?: candidatePool.firstOrNull() ?: accepted.first()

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
                best = best.copy(
                    contributors = (best.contributors + extra).distinctBy { it.lowercase() }
                )
            }
        }

        if (best.source == "musicbrainz" && (best.genre.isBlank() || best.releaseId.isBlank())) {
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

        val bestKey = "${best.source}|${best.trackId}|${best.albumId}|" +
            "${TrackMatcher.normalize(best.artist)}|${TrackMatcher.normalize(best.title)}|" +
            "${TrackMatcher.normalize(best.album)}"
        val allAccepted = accepted.map { c ->
            val key = "${c.source}|${c.trackId}|${c.albumId}|" +
                "${TrackMatcher.normalize(c.artist)}|${TrackMatcher.normalize(c.title)}|" +
                "${TrackMatcher.normalize(c.album)}"
            if (key == bestKey) best else c
        }.toMutableList()
        if (allAccepted.none { c ->
                "${c.source}|${c.trackId}|${c.albumId}|" +
                    "${TrackMatcher.normalize(c.artist)}|${TrackMatcher.normalize(c.title)}|" +
                    "${TrackMatcher.normalize(c.album)}" == bestKey
            }
        ) allAccepted.add(0, best)

        val ranked = MetadataPolicy.rankCandidates(
            queryTitle = queryTitle,
            queryArtist = queryArtist,
            durationMs = track.duration,
            candidates = allAccepted,
            queryContext = track.displayName,
            albumHint = track.tagAlbum
        )
        val acceptedRanked = ranked.filter { it.acceptable }
        val rankedForUse = if (acceptedRanked.isNotEmpty()) ranked else ranked
        val bestRanked = acceptedRanked.firstOrNull { it.candidate == best }
            ?: acceptedRanked.firstOrNull()
            ?: ranked.firstOrNull { it.candidate == best }
            ?: ranked.firstOrNull()
        if (bestRanked != null) best = bestRanked.candidate

        val titleOut = FileNameParser.cleanTitle(FileNameParser.sanitize(best.title))
            .ifBlank { FileNameParser.cleanTitle(FileNameParser.sanitize(queryTitle)) }
        val featuredFromCandidate = FileNameParser.featuredArtists(best.title)
        val artistOut = mergeArtists(
            best.artist.ifBlank {
                queryArtist.ifBlank { track.localMeta?.artist ?: track.tagArtist }
            },
            best.contributors,
            queryFeatured + featuredFromCandidate
        ).ifBlank { queryArtist }

        val nativeAlbum = sanitizeAlbum(
            track.localMeta?.album?.takeIf { it.isNotBlank() } ?: track.tagAlbum,
            track.path
        )
        val albumRes = MetadataPolicy.resolveAlbum(
            title = titleOut,
            path = track.path,
            nativeAlbum = nativeAlbum,
            ranked = rankedForUse,
            nativeSource = SOURCE_TAGS
        )

        val acceptedCandidates = rankedForUse.filter { it.acceptable }.map { it.candidate }
        val yearRes = MetadataPolicy.resolveYear(
            queryTitle = titleOut,
            queryArtist = artistOut,
            queryContext = track.displayName,
            explicitYear = explicitYear,
            nativeYear = track.localMeta?.year?.takeIf { it > 0 } ?: track.tagYear,
            best = best,
            accepted = acceptedCandidates.ifEmpty { listOf(best) },
            albumHint = track.tagAlbum
        )

        val genreRes = resolveGenres(
            context = context,
            artist = artistOut,
            title = titleOut,
            ranked = rankedForUse,
            best = best,
            nativeGenre = track.localMeta?.genre.orEmpty().ifBlank { track.tagGenre }
        )

        val langRes = resolveLanguage(
            title = titleOut,
            artist = artistOut,
            album = albumRes.album,
            genre = genreRes.primary,
            durationMs = track.duration,
            originalTitle = queryTitle
        )

        val coverUrl = best.coverUrl.ifBlank {
            (rankedForUse.firstOrNull { it.acceptable && it.candidate.coverUrl.isNotBlank() }
                ?.candidate?.coverUrl).orEmpty()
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

        val titleScore = bestRanked?.titleScore ?: 0.0
        val artistScore = bestRanked?.artistScore ?: 0.0
        val durationScore = bestRanked?.durationScore ?: 0.0
        val bestNormTitle = TrackMatcher.normalize(titleOut)
        val bestNormArtist = TrackMatcher.normalize(artistOut)
        val independentSources = allAccepted.filter { c ->
            c.album.isNotBlank() ||
                c.source.isNotBlank()
        }.map { it.source }.filter { it.isNotBlank() }.toSet()
        val titleSources = allAccepted.filter { c ->
            TrackMatcher.normalize(c.title) == bestNormTitle &&
                (artistOut.isBlank() || TrackMatcher.artistMatches(artistOut, c.artist))
        }.map { it.source }.filter { it.isNotBlank() }.toSet()
        val artistSources = allAccepted.filter { c ->
            TrackMatcher.normalize(c.artist) == bestNormArtist &&
                TrackMatcher.titleMatches(titleOut, c.title)
        }.map { it.source }.filter { it.isNotBlank() }.toSet()

        val titleConfidence = when {
            titleSources.size >= 2 -> 0.94
            titleScore >= 0.98 && durationScore >= 0.85 -> 0.93
            titleScore >= 0.90 -> 0.85
            titleScore >= 0.75 -> 0.74
            else -> 0.62
        }
        val artistConfidence = when {
            artistSources.size >= 2 -> 0.94
            artistScore >= 0.98 && titleScore >= 0.90 -> 0.92
            artistScore >= 0.90 -> 0.84
            artistScore >= 0.75 -> 0.72
            else -> 0.58
        }
        val titleStatus = if (titleSources.size >= 2) FieldStatus.CONFIRMED else statusFor(titleConfidence)
        val artistStatus = if (artistSources.size >= 2) FieldStatus.CONFIRMED else statusFor(artistConfidence)
        val titleSource = if (titleSources.size >= 2) "multiple_sources"
        else best.source.ifBlank { "catalog" }
        val artistSource = if (artistSources.size >= 2) "multiple_sources"
        else best.source.ifBlank { "catalog" }

        return TrackMeta(
            title = titleOut,
            artist = artistOut,
            album = albumRes.album,
            year = yearRes.year,
            genre = genreRes.primary,
            language = langRes.language,
            coverPath = coverPath,
            source = MetadataStore.SOURCE_ONLINE,
            mbid = best.mbid,
            updatedAt = System.currentTimeMillis(),
            genres = genreRes.genres,
            languages = langRes.languages,
            originalYear = yearRes.originalYear,
            editionYear = yearRes.editionYear,
            releaseType = albumRes.releaseType,
            titleInfo = FieldInfo(titleSource, titleConfidence, titleStatus, "catalog_match"),
            artistInfo = FieldInfo(artistSource, artistConfidence, artistStatus, "catalog_match"),
            albumInfo = fieldInfoOf(albumRes),
            genreInfo = fieldInfoOf(genreRes),
            yearInfo = fieldInfoOf(yearRes),
            languageInfo = langRes.info
        ).also {
            // Keep independentSources meaningful for future diagnostics without
            // affecting field values.
            if (independentSources.isEmpty() && it.source.isBlank()) it.copy(source = SOURCE_NONE)
        }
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
        val tagYear = track.localMeta?.year?.takeIf { it in 1850..2100 }
            ?: track.tagYear.takeIf { it in 1850..2100 }
            ?: 0
        val explicitYearOut = when {
            year in 1850..2100 -> year
            explicitFallbackYear in 1850..2100 -> explicitFallbackYear
            else -> 0
        }
        val yearFromTag = tagYear > 0
        val nativeYear = if (tagYear > 0) tagYear else explicitYearOut
        val nativeGenre = GenreNormalizer.normalize(
            genreRaw.ifBlank { track.localMeta?.genre.orEmpty() }
        ).takeIf { GenreNormalizer.isReal(it) }.orEmpty()

        val goodNative = nativeTitle.isNotBlank() &&
            !FileNameParser.looksBad(nativeTitle) &&
            !FileNameParser.isGenericTitle(nativeTitle) &&
            nativeArtist.isNotBlank() &&
            !FileNameParser.isJunk(nativeArtist) &&
            !FileNameParser.looksBad(nativeArtist) &&
            !FileNameParser.isGenericTitle(nativeArtist)

        if (goodNative) {
            val albumRes = MetadataPolicy.resolveAlbum(
                title = nativeTitle,
                path = track.path,
                nativeAlbum = sanitizeAlbum(nativeAlbum, track.path),
                ranked = emptyList(),
                nativeSource = SOURCE_TAGS
            )
            val lang = heuristicLanguage(nativeTitle, nativeArtist, albumRes.album, nativeGenre, nativeTitle)
            val yearInfo = if (nativeYear > 0) {
                if (yearFromTag) {
                    FieldInfo(SOURCE_TAGS, 0.78, FieldStatus.HIGH, "tag_year")
                } else {
                    FieldInfo(SOURCE_FILENAME, 0.60, FieldStatus.NEEDS_REVIEW, "explicit_edition_year")
                }
            } else FieldInfo.unknown()
            return TrackMeta(
                title = nativeTitle,
                artist = nativeArtist,
                album = albumRes.album,
                year = nativeYear,
                genre = nativeGenre,
                language = lang.language,
                coverPath = nativeCover,
                source = if (track.localMeta != null || track.tagTitle.isNotBlank() ||
                    track.tagArtist.isNotBlank() || track.tagAlbum.isNotBlank()
                ) MetadataStore.SOURCE_TAGS else MetadataStore.SOURCE_NONE,
                updatedAt = System.currentTimeMillis(),
                genres = if (nativeGenre.isNotBlank()) listOf(nativeGenre) else emptyList(),
                languages = lang.languages,
                originalYear = 0,
                editionYear = nativeYear,
                releaseType = albumRes.releaseType,
                titleInfo = track.localMeta?.titleInfo?.takeIf { it.isReliable }
                    ?: FieldInfo(SOURCE_TAGS, 0.78, FieldStatus.HIGH, "embedded_tag"),
                artistInfo = track.localMeta?.artistInfo?.takeIf { it.isReliable }
                    ?: FieldInfo(SOURCE_TAGS, 0.78, FieldStatus.HIGH, "embedded_tag"),
                albumInfo = fieldInfoOf(albumRes),
                genreInfo = if (nativeGenre.isNotBlank()) {
                    FieldInfo(SOURCE_TAGS, 0.72, FieldStatus.HIGH, "embedded_tag")
                } else FieldInfo.unknown(),
                yearInfo = yearInfo,
                languageInfo = lang.info
            )
        }
        if (parsedTitle.isNotBlank() &&
            !FileNameParser.looksBad(parsedTitle) &&
            !FileNameParser.isGenericTitle(parsedTitle)
        ) {
            val artist = parsedArtist.ifBlank { nativeArtist }
            val albumRes = MetadataPolicy.resolveAlbum(
                title = parsedTitle,
                path = track.path,
                nativeAlbum = sanitizeAlbum(nativeAlbum, track.path),
                ranked = emptyList(),
                nativeSource = SOURCE_TAGS
            )
            val lang = heuristicLanguage(parsedTitle, artist, albumRes.album, nativeGenre, parsedTitle)
            val yearInfo = when {
                yearFromTag -> FieldInfo(SOURCE_TAGS, 0.72, FieldStatus.HIGH, "tag_year")
                explicitYearOut in 1850..2100 ->
                    FieldInfo(SOURCE_FILENAME, 0.58, FieldStatus.NEEDS_REVIEW, "explicit_year")
                else -> FieldInfo.unknown()
            }
            return TrackMeta(
                title = parsedTitle,
                artist = artist,
                album = albumRes.album,
                year = nativeYear,
                genre = nativeGenre,
                language = lang.language,
                coverPath = nativeCover,
                source = if (nativeArtist.isNotBlank() || nativeAlbum.isNotBlank() ||
                    nativeGenre.isNotBlank()
                ) MetadataStore.SOURCE_TAGS else MetadataStore.SOURCE_NONE,
                updatedAt = System.currentTimeMillis(),
                genres = if (nativeGenre.isNotBlank()) listOf(nativeGenre) else emptyList(),
                languages = lang.languages,
                originalYear = 0,
                editionYear = nativeYear,
                releaseType = albumRes.releaseType,
                titleInfo = FieldInfo(SOURCE_FILENAME, 0.62, FieldStatus.NEEDS_REVIEW, "filename"),
                artistInfo = if (parsedArtist.isNotBlank()) {
                    FieldInfo(SOURCE_FILENAME, 0.60, FieldStatus.NEEDS_REVIEW, "filename")
                } else if (nativeArtist.isNotBlank()) {
                    FieldInfo(SOURCE_TAGS, 0.78, FieldStatus.HIGH, "embedded_tag")
                } else FieldInfo.unknown(),
                albumInfo = fieldInfoOf(albumRes),
                genreInfo = if (nativeGenre.isNotBlank()) {
                    FieldInfo(SOURCE_TAGS, 0.72, FieldStatus.HIGH, "embedded_tag")
                } else FieldInfo.unknown(),
                yearInfo = yearInfo,
                languageInfo = lang.info
            )
        }
        return null
    }

    private fun sanitizeAlbum(value: String, path: String = ""): String {
        val s = FileNameParser.sanitize(value)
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

    private fun hasStrongNameMatch(title: String, artist: String, candidate: Candidate): Boolean {
        if (title.isBlank() || candidate.title.isBlank()) return false
        val titleOk = TrackMatcher.titleMatches(title, candidate.title) ||
            TrackMatcher.bagOfWordsSimilarity(title, candidate.title) >= 0.8
        val artistOk = artist.isBlank() || candidate.artist.isBlank() ||
            TrackMatcher.artistMatches(artist, candidate.artist) ||
            TrackMatcher.bagOfWordsSimilarity(artist, candidate.artist) >= 0.8
        return titleOk && artistOk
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
                try { ItunesApi.search(query, 15) } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emptyList()
                }
            }
            val b = async(Dispatchers.IO) {
                try { DeezerApi.searchBasic(query, 15) } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emptyList()
                }
            }
            val out = ArrayList<Candidate>()
            a.await().let { out.addAll(it) }
            b.await().let { out.addAll(it) }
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
                    val info = try { DeezerApi.albumInfo(id) } catch (e: CancellationException) {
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
                val genres = LinkedHashSet<String>()
                genres.addAll(c.genres)
                if (c.genre.isNotBlank()) genres.add(c.genre)
                genres.addAll(info.genres)
                if (info.genre.isNotBlank()) genres.add(info.genre)
                val editionYear = c.editionYear.takeIf { it in 1850..2100 }
                    ?: info.year.takeIf { it in 1850..2100 } ?: 0
                val originalYear = c.originalYear.takeIf { it in 1850..2100 }
                    ?: info.originalYear.takeIf { it in 1850..2100 } ?: 0
                c.copy(
                    year = c.year.takeIf { it in 1850..2100 }
                        ?: originalYear.takeIf { it > 0 } ?: editionYear,
                    originalYear = originalYear,
                    editionYear = editionYear,
                    genre = c.genre.ifBlank { info.genre },
                    genres = genres.toList(),
                    coverUrl = c.coverUrl.ifBlank { info.coverUrl },
                    album = c.album.ifBlank { info.title },
                    releaseType = c.releaseType.ifBlank { info.recordType },
                    trackCount = if (c.trackCount > 0) c.trackCount else info.trackCount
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
            val language = MetadataRecognizer.resolveLanguage(
                title = title,
                artist = artist,
                album = album,
                genre = "",
                durationMs = durationMs
            )
            return language.language.takeIf {
                it.isNotBlank() && it != LanguageDetector.UNKNOWN
            }.orEmpty()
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
        val lookupArtist = if (field == Field.ARTIST) "" else cleanArtist
        val ranked = MetadataPolicy.rankCandidates(
            queryTitle = cleanTitle,
            queryArtist = lookupArtist,
            durationMs = durationMs,
            candidates = candidates,
            albumHint = album
        )
        val acceptable = ranked.filter { it.acceptable }.map { it.candidate }
        if (acceptable.isEmpty()) return ""
        val best = acceptable.first()
        return when (field) {
            Field.ARTIST -> best.artist.trim()
            Field.ALBUM -> MetadataPolicy.resolveAlbum(
                title = best.title.ifBlank { title },
                path = "",
                nativeAlbum = "",
                ranked = ranked,
                nativeSource = "online"
            ).album
            Field.YEAR -> {
                val explicit = FileNameParser.extractExplicitYear(title, album, cleanTitle)
                val yearRes = MetadataPolicy.resolveYear(
                    queryTitle = cleanTitle,
                    queryArtist = cleanArtist,
                    queryContext = title,
                    explicitYear = explicit,
                    nativeYear = 0,
                    best = best,
                    accepted = acceptable,
                    albumHint = album
                )
                if (yearRes.year in 1850..2100) yearRes.year.toString() else ""
            }
            Field.GENRE -> MetadataPolicy.resolveGenres(
                nativeGenre = "",
                ranked = ranked,
                extraTags = emptyList()
            ).primary
            Field.LANGUAGE -> ""
        }
    }
}
