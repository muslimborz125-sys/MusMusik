package com.musmusik.app

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Multi-stage metadata analysis pipeline.
 *
 * Stage 1 — base tag/filename cleaning ([TagCleaner]).
 * Stage 2 — primary AcoustID/chromaprint fingerprint lookup; picks a MusicBrainz
 *           recording ID and an official/early release using [ReleaseSelector].
 * Stage 3 — MusicBrainz enrichment with valid User-Agent and <=1 req/s
 *           ([ApiThrottle]), release scoring Album > EP > Single >
 *           Compilation > Live, CoverArtArchive cover by release ID.
 * Stage 4 — if fingerprinting fails/unavailable: fuzzy catalog search over
 *           cleaned title/artist via MusicBrainz Search or keyless iTunes with
 *           a strict ±3 second duration window ([FallbackSearch]).
 * Stage 5 — lightweight local BPM/key/energy analysis ([AudioAnalyzer]),
 *           persisted on [TrackMeta] for smart playlists.
 * Stage 6 — the scanner passes only validated fields/covers to [TagWriter].
 *
 * Network failures, timeouts, rate limits and corrupt media are handled
 * gracefully; the pipeline falls back to the cleaned local data instead of
 * throwing.
 */
object MetadataPipeline {
    private const val TAG = "MetadataPipeline"

    suspend fun recognize(
        context: Context,
        track: ScanTrack,
        acoustIdKey: String
    ): TrackMeta? {
        val existing = MetadataStore.get(track.uri)
        val cleaned = cleanTrack(track, existing)
        var base = baseMeta(track, cleaned, existing)

        val online = try {
            NetworkUtils.isOnline(context)
        } catch (_: Exception) {
            true
        }
        val key = acoustIdKey.trim()
        val needFingerprint = online && key.isNotBlank()

        val (fpResult, analyzed) = try {
            AudioAnalysisService.analyzeResult(context, track, base, needFingerprint, key)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Audio analysis stage failed for ${track.displayName}", e)
            null to base
        }
        base = analyzed

        if (needFingerprint && fpResult != null) {
            val acoustic = tryAcoustic(context, track, cleaned, base, key, fpResult)
            if (acoustic != null) return acoustic
        }

        if (online) {
            val fallback = try {
                FallbackSearch.search(
                    title = cleaned.searchTitle.ifBlank { cleaned.title },
                    artist = cleaned.searchArtist.ifBlank { cleaned.artist },
                    durationMs = track.duration,
                    albumHint = cleaned.albumHint.ifBlank { cleaned.rawAlbum }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Fallback search failed for ${track.displayName}", e)
                null
            }
            if (fallback != null) {
                val built = buildFromCandidate(context, track, cleaned, base, fallback, "fallback", 0.82)
                if (built != null) return built
            }
        }

        return base.takeIf { it.hasData || it.audioAnalyzedAt > 0L }
    }

    private fun cleanTrack(track: ScanTrack, existing: TrackMeta?): TagCleaner.Cleaned {
        val local = track.localMeta
        val title = local?.title?.takeIf { it.isNotBlank() } ?: track.tagTitle
        val artist = local?.artist?.takeIf { it.isNotBlank() } ?: track.tagArtist
        val album = local?.album?.takeIf { it.isNotBlank() } ?: track.tagAlbum
        val year = local?.year?.takeIf { it > 0 } ?: track.tagYear
        val genre = local?.genre?.takeIf { it.isNotBlank() } ?: track.tagGenre
        val cover = listOf(
            local?.coverPath.orEmpty(),
            existing?.coverPath.orEmpty()
        ).firstOrNull { it.isNotBlank() && java.io.File(it).exists() }
            ?: local?.coverPath.orEmpty()
        return TagCleaner.clean(
            TagCleaner.RawInput(
                title = title,
                artist = artist,
                album = album,
                year = year,
                genre = genre,
                displayName = track.displayName,
                path = track.path,
                durationMs = track.duration,
                coverPath = cover,
                language = local?.language.orEmpty()
            )
        )
    }

    private fun baseMeta(
        track: ScanTrack,
        cleaned: TagCleaner.Cleaned,
        existing: TrackMeta?
    ): TrackMeta {
        val title = cleaned.title
        val artist = cleaned.artist
        val album = cleaned.album
        val genre = cleaned.genre
        val language = cleaned.language.ifBlank {
            LanguageDetector.detectWithConfidence(title, artist, album, genre).language
                .takeIf { it != LanguageDetector.UNKNOWN }.orEmpty()
        }
        val cover = cleaned.coverPath.takeIf {
            it.isNotBlank() && java.io.File(it).exists()
        } ?: existing?.coverPath.orEmpty()
        return TrackMeta(
            title = title,
            artist = artist,
            album = album,
            year = cleaned.year,
            genre = genre,
            language = language,
            coverPath = cover,
            source = if (title.isNotBlank() || artist.isNotBlank() || album.isNotBlank()) {
                MetadataStore.SOURCE_TAGS
            } else MetadataStore.SOURCE_NONE,
            updatedAt = System.currentTimeMillis(),
            genres = if (genre.isNotBlank()) listOf(genre) else emptyList(),
            languages = if (language.isNotBlank()) listOf(language) else emptyList(),
            titleInfo = if (title.isNotBlank()) {
                FieldInfo(MetadataStore.SOURCE_TAGS, 0.80, FieldStatus.HIGH, "clean_tag")
            } else FieldInfo.unknown(),
            artistInfo = if (artist.isNotBlank()) {
                FieldInfo(MetadataStore.SOURCE_TAGS, 0.80, FieldStatus.HIGH, "clean_tag")
            } else FieldInfo.unknown(),
            albumInfo = if (album.isNotBlank()) {
                FieldInfo(MetadataStore.SOURCE_TAGS, 0.72, FieldStatus.HIGH, "clean_tag")
            } else FieldInfo.unknown(),
            yearInfo = if (cleaned.year in 1850..2100) {
                FieldInfo(MetadataStore.SOURCE_TAGS, 0.72, FieldStatus.HIGH, "clean_tag")
            } else FieldInfo.unknown(),
            genreInfo = if (genre.isNotBlank()) {
                FieldInfo(MetadataStore.SOURCE_TAGS, 0.70, FieldStatus.HIGH, "clean_tag")
            } else FieldInfo.unknown(),
            languageInfo = if (language.isNotBlank()) {
                FieldInfo(MetadataStore.SOURCE_TAGS, 0.68, FieldStatus.NEEDS_REVIEW, "local_language")
            } else FieldInfo.unknown(),
            bpm = existing?.bpm ?: 0,
            musicalKey = existing?.musicalKey.orEmpty(),
            keyConfidence = existing?.keyConfidence ?: 0.0,
            energy = existing?.energy ?: 0.0,
            audioAnalyzedAt = existing?.audioAnalyzedAt ?: 0L,
            sourceModifiedAt = existing?.sourceModifiedAt?.takeIf { it > 0L }
                ?: track.sourceModifiedAt.takeIf { it > 0L } ?: 0L,
            sourceSize = existing?.sourceSize?.takeIf { it > 0L }
                ?: track.sourceSize.takeIf { it > 0L } ?: 0L
        )
    }

    private suspend fun tryAcoustic(
        context: Context,
        track: ScanTrack,
        cleaned: TagCleaner.Cleaned,
        base: TrackMeta,
        key: String,
        fp: AudioFingerprint.Result
    ): TrackMeta? {
        if (fp.fingerprint.isBlank() || fp.durationSec <= 0) return null
        val matches = try {
            withContext(Dispatchers.IO) {
                AcoustId.lookupAll(key, fp.fingerprint, fp.durationSec)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "AcoustID stage failed", e)
            emptyList()
        }
        if (matches.isEmpty()) return null

        val best = matches.maxWithOrNull(
            compareBy<AcoustId.Match> { m ->
                val c = m.candidate
                var score = m.score
                if (cleaned.artist.isNotBlank() &&
                    TrackMatcher.artistMatches(cleaned.artist, c.artist)
                ) score += 0.25
                if (cleaned.title.isNotBlank() &&
                    TrackMatcher.titleMatches(cleaned.title, c.title)
                ) score += 0.25
                if (c.mbid.isNotBlank()) score += 0.05
                val relKind = ReleaseType.fromRaw(c.releaseType)
                score += when (relKind) {
                    ReleaseType.ALBUM -> 0.03
                    ReleaseType.EP -> 0.02
                    ReleaseType.SINGLE -> 0.01
                    else -> 0.0
                }
                score
            }.thenBy { it.candidate.mbid }
        )?.candidate ?: return null

        // Stage 3: MusicBrainz recording lookup gives the full release list,
        // which is scored again with ReleaseSelector for official/early album.
        val mb = if (best.mbid.isNotBlank()) {
            withContext(Dispatchers.IO) {
                try {
                    val first = MusicBrainz.byRecordingId(best.mbid)
                    if (first != null) {
                        try {
                            MusicBrainz.enrich(first)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            first
                        }
                    } else null
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "MusicBrainz enrichment failed", e)
                    null
                }
            }
        } else null

        val merged = mergeCandidates(best, mb)
        return buildFromCandidate(context, track, cleaned, base, merged, "acoustid", 0.90)
    }

    private fun mergeCandidates(acoustic: Candidate, mb: Candidate?): Candidate {
        if (mb == null) return acoustic
        val genres = LinkedHashSet<String>()
        if (mb.genre.isNotBlank()) genres.add(mb.genre)
        genres.addAll(acoustic.genres)
        genres.addAll(mb.genres)
        return acoustic.copy(
            title = mb.title.ifBlank { acoustic.title },
            artist = mb.artist.ifBlank { acoustic.artist },
            album = mb.album.ifBlank { acoustic.album },
            year = mb.year.takeIf { it in 1850..2100 } ?: acoustic.year,
            originalYear = mb.originalYear.takeIf { it in 1850..2100 } ?: acoustic.originalYear,
            editionYear = mb.editionYear.takeIf { it in 1850..2100 } ?: acoustic.editionYear,
            genre = mb.genre.ifBlank { acoustic.genre },
            genres = genres.toList(),
            durationMs = mb.durationMs.takeIf { it > 0L } ?: acoustic.durationMs,
            country = mb.country.ifBlank { acoustic.country },
            language = mb.language.ifBlank { acoustic.language },
            mbid = acoustic.mbid.ifBlank { mb.mbid },
            releaseId = mb.releaseId.ifBlank { acoustic.releaseId },
            releaseGroupId = mb.releaseGroupId.ifBlank { acoustic.releaseGroupId },
            contributors = (acoustic.contributors + mb.contributors)
                .distinctBy { it.lowercase() },
            releaseType = mb.releaseType.ifBlank { acoustic.releaseType },
            secondaryTypes = mb.secondaryTypes.ifEmpty { acoustic.secondaryTypes },
            trackCount = mb.trackCount.takeIf { it > 0 } ?: acoustic.trackCount,
            source = "acoustid"
        )
    }

    private suspend fun buildFromCandidate(
        context: Context,
        track: ScanTrack,
        cleaned: TagCleaner.Cleaned,
        base: TrackMeta,
        candidateIn: Candidate,
        sourceLabel: String,
        confidence: Double
    ): TrackMeta? {
        var cand = candidateIn
        if (cand.source == "musicbrainz" &&
            (cand.genre.isBlank() || cand.releaseId.isBlank() || cand.releaseGroupId.isBlank())
        ) {
            cand = withContext(Dispatchers.IO) {
                try {
                    MusicBrainz.enrich(cand)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "MusicBrainz enrich failed for ${track.displayName}", e)
                    cand
                }
            }
        }

        val title = TagCleaner.cleanField(cand.title)
            .ifBlank { cleaned.title }
            .ifBlank { FileNameParser.cleanDisplayTitle(track.displayName) }
        if (title.isBlank()) return null
        val artist = TagCleaner.cleanField(cand.artist)
            .ifBlank { cleaned.artist }
        val rawAlbum = TagCleaner.cleanField(cand.album)
        val album = rawAlbum.takeIf {
            it.isNotBlank() &&
                !FileNameParser.isBadAlbum(it, track.path, rejectFolders = true) &&
                !it.equals(title, ignoreCase = true)
        }.orEmpty()

        val releaseKind = MetadataPolicy.classifyReleaseType(cand)
        val genreCandidate = GenreNormalizer.normalize(cand.genre)
        val genre = if (GenreNormalizer.isReal(genreCandidate)) genreCandidate else cleaned.genre
        val genres = LinkedHashSet<String>()
        if (genre.isNotBlank()) genres.add(genre)
        for (g in cand.genres) {
            val n = GenreNormalizer.normalize(g)
            if (GenreNormalizer.isReal(n)) genres.add(n)
        }

        val originalYear = cand.originalYear.takeIf { it in 1850..2100 } ?: 0
        val editionYear = cand.editionYear.takeIf { it in 1850..2100 } ?: 0
        val year = originalYear.takeIf { it > 0 }
            ?: cand.year.takeIf { it in 1850..2100 }
            ?: editionYear.takeIf { it > 0 }
            ?: cleaned.year

        val languageGuess = LanguageDetector.detectWithConfidence(
            title = title,
            artist = artist,
            album = album,
            genre = genre,
            originalTitle = cleaned.rawTitle
        )
        val language = if (languageGuess.language.isNotBlank()) {
            languageGuess.language
        } else {
            cleaned.language.takeIf { it != LanguageDetector.UNKNOWN }.orEmpty()
        }
        val languages = if (language.isBlank()) emptyList() else {
            val list = LinkedHashSet<String>()
            list.add(language)
            for (alt in languageGuess.alternatives) {
                if (alt.isNotBlank() && alt != LanguageDetector.UNKNOWN) list.add(alt)
            }
            list.toList()
        }

        val downloadedCover = try {
            withContext(Dispatchers.IO) {
                when {
                    cand.coverUrl.isNotBlank() ->
                        CoverArt.downloadUrl(context, track.uri, cand.coverUrl)
                    cand.releaseId.isNotBlank() || cand.releaseGroupId.isNotBlank() ->
                        CoverArt.download(context, track.uri, cand.releaseId, cand.releaseGroupId)
                    else -> ""
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Cover download failed for ${track.displayName}", e)
            ""
        }
        val cover = downloadedCover.ifBlank { cleaned.coverPath }

        val src = sourceLabel
        val titleConf = if (cleaned.title.isNotBlank() &&
            TrackMatcher.titleMatches(cleaned.title, title)
        ) minOf(0.96, confidence + 0.04) else confidence
        val artistConf = if (cleaned.artist.isNotBlank() &&
            TrackMatcher.artistMatches(cleaned.artist, artist)
        ) minOf(0.96, confidence + 0.04) else confidence
        val titleStatus = if (titleConf >= 0.88) FieldStatus.CONFIRMED else FieldStatus.HIGH
        val artistStatus = if (artistConf >= 0.88) FieldStatus.CONFIRMED else FieldStatus.HIGH

        return base.copy(
            title = title,
            artist = artist,
            album = album,
            year = year,
            genre = genre,
            language = language,
            coverPath = cover,
            source = MetadataStore.SOURCE_ONLINE,
            mbid = cand.mbid,
            updatedAt = System.currentTimeMillis(),
            genres = genres.toList(),
            languages = languages,
            originalYear = originalYear,
            editionYear = editionYear,
            releaseType = releaseKind,
            titleInfo = FieldInfo(src, titleConf, titleStatus, "catalog_pipeline"),
            artistInfo = FieldInfo(src, artistConf, artistStatus, "catalog_pipeline"),
            albumInfo = if (album.isNotBlank()) {
                FieldInfo(src, (confidence - 0.06).coerceAtLeast(0.55), FieldStatus.HIGH, "release_scored")
            } else FieldInfo.unknown(),
            genreInfo = if (genre.isNotBlank()) {
                FieldInfo(src, (confidence - 0.12).coerceAtLeast(0.5), FieldStatus.HIGH, "catalog_genre")
            } else FieldInfo.unknown(),
            yearInfo = if (year in 1850..2100) {
                FieldInfo(src, (confidence - 0.08).coerceAtLeast(0.55), FieldStatus.HIGH, "release_date")
            } else FieldInfo.unknown(),
            languageInfo = if (language.isNotBlank()) {
                FieldInfo("heuristic", languageGuess.confidence.coerceIn(0.0, 1.0), FieldStatus.NEEDS_REVIEW, "catalog_text")
            } else FieldInfo.unknown(),
            verified = true,
            needsRetry = false
        )
    }
}
