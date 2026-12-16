package com.musmusik.app

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Coordinates metadata resolution:
 *  - real Chromaprint/AcoustID fingerprint for untitled files (e.g. track01.mp3)
 *  - parallel iTunes + Deezer lookup for normal tracks
 *  - throttled MusicBrainz fallback
 *  - strict duration (±4 s) and title/artist (>=75%) validation
 *  - earliest release year across all matched results
 *  - cover download only from an exactly matched candidate
 */
object MetadataRecognizer {

    suspend fun recognize(context: Context, track: ScanTrack, apiKey: String): TrackMeta? {
        val rawTitle = track.tagTitle.trim()
        val rawArtist = track.tagArtist.trim()
        var tagTitle = if (FileNameParser.looksBad(rawTitle) || FileNameParser.isGenericTitle(rawTitle)) "" else rawTitle
        var tagArtist = if (rawArtist.equals("Неизвестный исполнитель", true) ||
            rawArtist.equals("<unknown>", true) ||
            FileNameParser.isGenericTitle(rawArtist)
        ) "" else rawArtist

        val parsed = FileNameParser.parse(track.displayName, track.path)
        var parsedTitle = parsed.first.trim()
        var parsedArtist = parsed.second.trim()
        if (FileNameParser.isGenericTitle(parsedTitle) || FileNameParser.looksBad(parsedTitle)) parsedTitle = ""
        if (FileNameParser.isGenericTitle(parsedArtist)) parsedArtist = ""

        if (tagArtist.isBlank() && tagTitle.isNotBlank()) {
            val split = splitArtistTitle(tagTitle)
            if (split != null) {
                tagTitle = split.first
                tagArtist = split.second
            }
        }

        val queryTitle = tagTitle.ifBlank { parsedTitle }
        val queryArtist = tagArtist.ifBlank { parsedArtist }
        val titleUsable = queryTitle.isNotBlank() &&
            !FileNameParser.isGenericTitle(queryTitle) &&
            !FileNameParser.looksBad(queryTitle)

        if (!titleUsable) {
            return recognizeByFingerprint(context, track, apiKey, tagTitle, tagArtist, parsedTitle, parsedArtist)
        }

        val accepted = try {
            findAcceptedOnline(track, queryTitle, queryArtist, allowMusicBrainz = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
        if (accepted.isNotEmpty()) {
            return buildFromAccepted(context, track, queryTitle, queryArtist, accepted)
        }
        return fallbackMeta(track, tagTitle, tagArtist, parsedTitle, parsedArtist)
    }

    private suspend fun recognizeByFingerprint(
        context: Context,
        track: ScanTrack,
        apiKey: String,
        tagTitle: String,
        tagArtist: String,
        parsedTitle: String,
        parsedArtist: String
    ): TrackMeta? {
        val fingerprint = withContext(Dispatchers.IO) {
            AudioFingerprint.generate(context, track.uri)
        }
        if (!fingerprint.isNullOrBlank() && track.duration >= 5000L) {
            val rec = withContext(Dispatchers.IO) {
                try {
                    AcoustId.lookup(apiKey, fingerprint, (track.duration / 1000L).toInt())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
            }
            if (rec != null && rec.title.isNotBlank()) {
                val accepted = try {
                    findAcceptedOnline(track, rec.title, rec.artist, allowMusicBrainz = true)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emptyList()
                }
                if (accepted.isNotEmpty()) {
                    return buildFromAccepted(context, track, rec.title, rec.artist, accepted)
                }
                // Direct AcoustID result + MusicBrainz details + Cover Art Archive.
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
                val album = mb?.album?.ifBlank { rec.album } ?: rec.album
                val genre = mb?.genre ?: ""
                val year = mb?.year ?: 0
                val country = mb?.country ?: ""
                val language = mb?.language?.ifBlank {
                    LanguageDetector.detect(rec.title, rec.artist, album, country, genre)
                } ?: LanguageDetector.detect(rec.title, rec.artist, album, country, genre)
                val cover = withContext(Dispatchers.IO) {
                    CoverArt.download(
                        context,
                        track.uri,
                        mb?.releaseId ?: "",
                        mb?.releaseGroupId?.ifBlank { rec.releaseGroupId } ?: rec.releaseGroupId
                    )
                }
                return TrackMeta(
                    title = rec.title.ifBlank { tagTitle.ifBlank { parsedTitle } },
                    artist = rec.artist.ifBlank { tagArtist.ifBlank { parsedArtist } },
                    album = album.ifBlank { track.tagAlbum.trim() },
                    year = if (year > 0) year else track.tagYear,
                    genre = genre.ifBlank { track.tagGenre.trim() },
                    language = language,
                    coverPath = cover,
                    source = MetadataStore.SOURCE_ONLINE,
                    mbid = rec.mbid,
                    updatedAt = System.currentTimeMillis()
                )
            }
        }
        return fallbackMeta(track, tagTitle, tagArtist, parsedTitle, parsedArtist)
    }

    private suspend fun findAcceptedOnline(
        track: ScanTrack,
        title: String,
        artist: String,
        allowMusicBrainz: Boolean
    ): List<Candidate> {
        val query = buildQuery(title, artist)
        val cleanTitle = FileNameParser.cleanForSearch(title)
        val cleanArtist = FileNameParser.cleanForSearch(artist)

        var all: List<Candidate> = emptyList()
        var networkFailure: Throwable? = null
        if (query.isNotBlank()) {
            val (itunesResult, deezerResult) = coroutineScope {
                val a = async(Dispatchers.IO) {
                    try {
                        Result.success<List<Candidate>>(ItunesApi.search(query))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Result.failure<List<Candidate>>(e)
                    }
                }
                val b = async(Dispatchers.IO) {
                    try {
                        Result.success<List<Candidate>>(DeezerApi.searchBasic(query))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Result.failure<List<Candidate>>(e)
                    }
                }
                a.await() to b.await()
            }
            if (itunesResult.isFailure && deezerResult.isFailure) {
                networkFailure = itunesResult.exceptionOrNull() ?: deezerResult.exceptionOrNull()
            }

            val raw = ArrayList<Candidate>()
            itunesResult.getOrNull()?.let { raw.addAll(it) }
            val deezerList = deezerResult.getOrNull().orEmpty()
            if (deezerList.isNotEmpty()) {
                val acceptedDeezer = deezerList.filter {
                    TrackMatcher.isAcceptable(title, artist, track.duration, it)
                }
                val albumIds = acceptedDeezer.map { it.albumId }
                    .filter { it > 0L }
                    .distinct()
                    .take(4)
                val infos: Map<Long, AlbumInfo?> = if (albumIds.isEmpty()) {
                    emptyMap()
                } else {
                    coroutineScope {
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
                }
                for (c in deezerList) {
                    val info = infos[c.albumId]
                    if (info != null) {
                        raw.add(
                            c.copy(
                                year = if (c.year > 0) c.year else info.year,
                                genre = c.genre.ifBlank { info.genre },
                                coverUrl = c.coverUrl.ifBlank { info.coverUrl },
                                album = c.album.ifBlank { info.title }
                            )
                        )
                    } else {
                        raw.add(c)
                    }
                }
            }
            all = raw
        }

        var accepted = all.filter {
            TrackMatcher.isAcceptable(title, artist, track.duration, it)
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

    private suspend fun buildFromAccepted(
        context: Context,
        track: ScanTrack,
        queryTitle: String,
        queryArtist: String,
        accepted: List<Candidate>
    ): TrackMeta {
        var best = accepted.maxByOrNull {
            TrackMatcher.score(queryTitle, queryArtist, track.duration, it)
        } ?: accepted.first()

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

        // Earliest release year across all validated candidates = original release.
        val years = ArrayList<Int>()
        for (c in accepted) if (c.year in 1850..2100) years.add(c.year)
        if (best.year in 1850..2100) years.add(best.year)
        val year = years.minOrNull() ?: track.tagYear

        val genre = best.genre.ifBlank {
            accepted.firstOrNull { it.genre.isNotBlank() }?.genre ?: track.tagGenre.trim()
        }
        val album = best.album.ifBlank {
            accepted.firstOrNull { it.album.isNotBlank() }?.album ?: track.tagAlbum.trim()
        }
        val coverUrl = best.coverUrl.ifBlank {
            accepted.firstOrNull { it.coverUrl.isNotBlank() }?.coverUrl ?: ""
        }
        val coverPath = when {
            coverUrl.isNotBlank() -> withContext(Dispatchers.IO) {
                CoverArt.downloadUrl(context, track.uri, coverUrl)
            }
            best.releaseId.isNotBlank() || best.releaseGroupId.isNotBlank() -> withContext(Dispatchers.IO) {
                CoverArt.download(context, track.uri, best.releaseId, best.releaseGroupId)
            }
            else -> ""
        }

        val titleOut = best.title.ifBlank { queryTitle }
        val artistOut = best.artist.ifBlank {
            queryArtist.ifBlank { track.tagArtist.trim() }
        }
        val language = best.language.ifBlank {
            LanguageDetector.detect(titleOut, artistOut, album, best.country, genre)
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
        parsedArtist: String
    ): TrackMeta? {
        val nativeTitle = tagTitle.ifBlank { track.tagTitle.trim() }
        val nativeArtist = tagArtist.ifBlank { track.tagArtist.trim() }
        val goodNative = nativeTitle.isNotBlank() &&
            !FileNameParser.looksBad(nativeTitle) &&
            !FileNameParser.isGenericTitle(nativeTitle) &&
            nativeArtist.isNotBlank() &&
            !nativeArtist.equals("Неизвестный исполнитель", true) &&
            !nativeArtist.equals("<unknown>", true) &&
            !FileNameParser.isGenericTitle(nativeArtist)
        if (goodNative) {
            return TrackMeta(
                title = nativeTitle,
                artist = nativeArtist,
                album = track.tagAlbum.trim(),
                year = track.tagYear,
                genre = track.tagGenre.trim(),
                language = LanguageDetector.detect(
                    nativeTitle, nativeArtist, track.tagAlbum.trim(), "", track.tagGenre.trim()
                ),
                source = MetadataStore.SOURCE_TAGS,
                updatedAt = System.currentTimeMillis()
            )
        }
        if (parsedTitle.isNotBlank() &&
            !FileNameParser.looksBad(parsedTitle) &&
            !FileNameParser.isGenericTitle(parsedTitle)
        ) {
            val artist = parsedArtist.ifBlank { nativeArtist }
            return TrackMeta(
                title = parsedTitle,
                artist = artist,
                album = track.tagAlbum.trim(),
                year = track.tagYear,
                genre = track.tagGenre.trim(),
                language = LanguageDetector.detect(
                    parsedTitle, artist, track.tagAlbum.trim(), "", track.tagGenre.trim()
                ),
                source = MetadataStore.SOURCE_NONE,
                updatedAt = System.currentTimeMillis()
            )
        }
        return null
    }

    private fun buildQuery(title: String, artist: String): String {
        val t = FileNameParser.cleanForSearch(title)
        val a = FileNameParser.cleanForSearch(artist)
        return buildString {
            append(t)
            if (a.isNotBlank()) {
                if (isNotEmpty()) append(' ')
                append(a)
            }
        }.trim()
    }

    private fun splitArtistTitle(value: String): Pair<String, String>? {
        val m = Regex("^(.{2,80}?)\\s+[-–—]\\s+(.{1,120})$").find(value) ?: return null
        val artist = m.groupValues[1].trim()
        val title = m.groupValues[2].trim()
        if (artist.isBlank() || title.isBlank()) return null
        return title to artist
    }
}
