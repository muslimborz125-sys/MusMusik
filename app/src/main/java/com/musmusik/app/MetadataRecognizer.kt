package com.musmusik.app

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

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
    private val artistGenreMiss = ConcurrentHashMap.newKeySet<String>()
    private val queryCache = ConcurrentHashMap<String, List<Candidate>>()

    fun resetCaches() {
        artistCache.clear()
        artistGenreMiss.clear()
        queryCache.clear()
    }

    suspend fun recognize(context: Context, track: ScanTrack, apiKey: String): TrackMeta? {
        if (MetadataStore.isManuallyEdited(track.uri)) return MetadataStore.get(track.uri)

        val local = track.localMeta
        val nativeTitleRaw = local?.title?.takeIf { it.isNotBlank() } ?: track.tagTitle.trim()
        val nativeArtistRaw = local?.artist?.takeIf { it.isNotBlank() } ?: track.tagArtist.trim()
        val nativeAlbumRaw = local?.album?.takeIf { it.isNotBlank() } ?: track.tagAlbum.trim()
        val nativeGenreRaw = local?.genre?.takeIf { it.isNotBlank() } ?: track.tagGenre.trim()
        val nativeYear = local?.year?.takeIf { it > 0 } ?: track.tagYear
        val nativeCover = local?.coverPath.orEmpty()

        val featuredFromNativeTitle = FileNameParser.featuredArtists(nativeTitleRaw)
        var tagTitle = if (FileNameParser.looksBad(nativeTitleRaw) ||
            FileNameParser.isGenericTitle(nativeTitleRaw)
        ) "" else FileNameParser.cleanTitle(FileNameParser.sanitize(nativeTitleRaw))
        var tagArtist = if (FileNameParser.isJunk(nativeArtistRaw) ||
            FileNameParser.looksBad(nativeArtistRaw) ||
            FileNameParser.isGenericTitle(nativeArtistRaw)
        ) "" else FileNameParser.sanitize(nativeArtistRaw)
        val tagAlbum = if (FileNameParser.isJunk(nativeAlbumRaw)) "" else
            FileNameParser.sanitize(nativeAlbumRaw)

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
        val queryArtist = tagArtist.ifBlank { parsedArtist }
        val titleUsable = queryTitle.isNotBlank() &&
            !FileNameParser.isGenericTitle(queryTitle) &&
            !FileNameParser.looksBad(queryTitle)

        if (!titleUsable) {
            return recognizeByFingerprint(
                context, track, apiKey, tagTitle, tagArtist, parsedTitle, parsedArtist,
                nativeAlbumRaw, nativeYear, nativeGenreRaw, nativeCover
            )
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
            return buildFromAccepted(
                context, track, queryTitle, queryArtist, accepted,
                queryFeatured = featuredFromNativeTitle
            )
        }

        val goodNative = tagTitle.isNotBlank() && tagArtist.isNotBlank()
        if (goodNative) {
            // Tags are already good, but a cover may be missing.
            val hasCover = nativeCover.isNotBlank() ||
                MetadataStore.get(track.uri)?.coverPath?.let {
                    it.isNotBlank() && java.io.File(it).exists()
                } == true
            if (!hasCover) {
                val coverCandidate = try {
                    findCoverCandidate(track, queryTitle, queryArtist)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
                if (coverCandidate != null) {
                    val coverPath = withContext(Dispatchers.IO) {
                        CoverArt.downloadUrl(context, track.uri, coverCandidate.coverUrl)
                    }
                    if (coverPath.isNotBlank()) {
                        return TrackMeta(
                            title = tagTitle,
                            artist = tagArtist,
                            album = tagAlbum,
                            year = nativeYear,
                            genre = GenreNormalizer.normalize(nativeGenreRaw),
                            language = LanguageDetector.detect(
                                tagTitle, tagArtist, tagAlbum, "",
                                GenreNormalizer.normalize(nativeGenreRaw)
                            ),
                            coverPath = coverPath,
                            source = MetadataStore.SOURCE_TAGS,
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
                    return buildFromAccepted(
                        context, track, rec.title, rec.artist, accepted, emptyList()
                    )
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
                val album = sanitizeAlbum(mb?.album?.ifBlank { rec.album } ?: rec.album)
                    .ifBlank { FileNameParser.sanitize(nativeAlbum) }
                val genre = GenreNormalizer.firstReal(
                    listOfNotNull(mb?.genre, nativeGenre)
                )
                val year = mb?.year?.takeIf { it > 0 } ?: nativeYear
                val country = mb?.country ?: ""
                val artistOut = mergeArtists(rec.artist, rec.contributors, emptyList())
                val titleOut = FileNameParser.cleanTitle(FileNameParser.sanitize(rec.title))
                val language = mb?.language?.ifBlank {
                    LanguageDetector.detect(titleOut, artistOut, album, country, genre)
                } ?: LanguageDetector.detect(titleOut, artistOut, album, country, genre)
                val cover = withContext(Dispatchers.IO) {
                    CoverArt.download(
                        context,
                        track.uri,
                        mb?.releaseId ?: "",
                        mb?.releaseGroupId?.ifBlank { rec.releaseGroupId } ?: rec.releaseGroupId
                    )
                }
                return TrackMeta(
                    title = titleOut.ifBlank { tagTitle.ifBlank { parsedTitle } },
                    artist = artistOut.ifBlank { tagArtist.ifBlank { parsedArtist } },
                    album = album,
                    year = year,
                    genre = genre,
                    language = language,
                    coverPath = cover.ifBlank { nativeCover },
                    source = MetadataStore.SOURCE_ONLINE,
                    mbid = rec.mbid,
                    updatedAt = System.currentTimeMillis()
                )
            }
        }
        return fallbackMeta(
            track, tagTitle, tagArtist, parsedTitle, parsedArtist,
            FileNameParser.sanitize(nativeAlbum), nativeYear, nativeGenre, nativeCover
        )
    }

    private suspend fun findAcceptedOnline(
        track: ScanTrack,
        title: String,
        artist: String,
        allowMusicBrainz: Boolean
    ): List<Candidate> {
        val cleanTitle = FileNameParser.cleanForSearch(title)
        val cleanArtist = FileNameParser.cleanForSearch(artist)
        if (cleanTitle.isBlank()) return emptyList()
        val queries = LinkedHashSet<String>()
        val fullQuery = buildQuery(title, artist)
        if (fullQuery.isNotBlank()) queries.add(fullQuery)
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
                    TrackMatcher.isAcceptable(title, artist, track.duration, it)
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

    private suspend fun searchRaw(query: String): List<Candidate> {
        val key = query.trim().lowercase()
        queryCache[key]?.let { return it }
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
        val acceptedDeezer = raw.filter {
            it.source == "deezer" && TrackMatcher.isAcceptable(title, artist, durationMs, it)
        }
        val albumIds = acceptedDeezer.map { it.albumId }
            .filter { it > 0L }
            .distinct()
            .take(4)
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
        val query = buildQuery(title, artist)
        if (query.isBlank()) return null
        val raw = try {
            searchRaw(query)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return null
        }
        val enriched = enrichDeezer(raw, title, artist, track.duration)
        val withCover = enriched.filter {
            it.coverUrl.isNotBlank() &&
                TrackMatcher.isAcceptable(title, artist, track.duration, it)
        }
        return withCover.maxByOrNull {
            TrackMatcher.score(title, artist, track.duration, it)
        }
    }

    private suspend fun buildFromAccepted(
        context: Context,
        track: ScanTrack,
        queryTitle: String,
        queryArtist: String,
        accepted: List<Candidate>,
        queryFeatured: List<String>
    ): TrackMeta {
        var allAccepted = accepted
        val validYears = accepted.map { it.year }.filter { it in 1850..2100 }
        val earliestYear = validYears.minOrNull()
        val versioned = TrackMatcher.isVersioned(queryTitle)
        val pool = if (!versioned && earliestYear != null) {
            val earliest = accepted.filter { it.year == earliestYear }
            earliest.ifEmpty { accepted }
        } else accepted
        var best = pool.maxByOrNull {
            TrackMatcher.score(queryTitle, queryArtist, track.duration, it)
        } ?: accepted.first()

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

        val year = when {
            !versioned && earliestYear != null -> earliestYear
            best.year in 1850..2100 -> best.year
            earliestYear != null -> earliestYear
            else -> track.localMeta?.year?.takeIf { it > 0 } ?: track.tagYear
        }

        val genreCandidates = ArrayList<String>()
        genreCandidates.add(best.genre)
        genreCandidates.addAll(allAccepted.map { it.genre })
        if (best.genre.isBlank()) genreCandidates.add(cachedArtist?.genre.orEmpty())
        genreCandidates.add(track.localMeta?.genre.orEmpty())
        genreCandidates.add(track.tagGenre)
        var genre = GenreNormalizer.firstReal(genreCandidates).ifBlank {
            GenreNormalizer.normalize(genreCandidates.firstOrNull { it.isNotBlank() }.orEmpty())
        }
        if (genre.isBlank() || genre == GenreNormalizer.SOUNDTRACK) {
            val artistGenre = resolveArtistGenre(mainArtistForCache)
            if (artistGenre.isNotBlank()) {
                val normalized = GenreNormalizer.normalize(artistGenre)
                if (GenreNormalizer.isReal(normalized)) {
                    genre = normalized
                } else if (genre.isBlank()) {
                    genre = normalized
                }
            }
        }

        val album = sanitizeAlbum(best.album).ifBlank {
            sanitizeAlbum(
                allAccepted.firstOrNull { sanitizeAlbum(it.album).isNotBlank() }?.album.orEmpty()
            )
        }.ifBlank {
            sanitizeAlbum(track.localMeta?.album?.takeIf { it.isNotBlank() } ?: track.tagAlbum)
        }

        val coverUrl = best.coverUrl.ifBlank {
            allAccepted.firstOrNull { it.coverUrl.isNotBlank() }?.coverUrl ?: ""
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

        val country = best.country.ifBlank { cachedArtist?.country.orEmpty() }
        val language = best.language.ifBlank { cachedArtist?.language.orEmpty() }.ifBlank {
            LanguageDetector.detect(titleOut, artistOut, album, country, genre)
        }

        if (genre.isNotBlank() || language.isNotBlank() || country.isNotBlank()) {
            val info = ArtistInfo(
                genre = genre.ifBlank { cachedArtist?.genre.orEmpty() },
                language = language.ifBlank { cachedArtist?.language.orEmpty() },
                country = country.ifBlank { cachedArtist?.country.orEmpty() }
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
            val cleanAlbum = sanitizeAlbum(nativeAlbum)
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
            val cleanAlbum = sanitizeAlbum(nativeAlbum)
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

    private fun sanitizeAlbum(value: String): String {
        val s = FileNameParser.sanitize(value)
        if (s.isBlank() || FileNameParser.isJunk(s)) return ""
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

    /** One cached iTunes request per artist for tracks whose genre is still missing. */
    private suspend fun resolveArtistGenre(artist: String): String {
        val parts = FileNameParser.splitArtists(artist)
        val key = (parts.firstOrNull() ?: artist).lowercase().trim()
        if (key.isBlank()) return ""
        lookupArtistInfo(artist)?.let { cached ->
            if (GenreNormalizer.isReal(cached.genre)) return cached.genre
        }
        if (artistGenreMiss.contains(key)) return ""
        val found = withContext(Dispatchers.IO) {
            try {
                ItunesApi.search(key, 5)
                    .map { it.genre }
                    .firstOrNull { GenreNormalizer.isReal(it) }
                    .orEmpty()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ""
            }
        }
        if (found.isNotBlank()) {
            val normalized = GenreNormalizer.normalize(found)
            val existing = artistCache[key] ?: ArtistInfo()
            artistCache[key] = existing.copy(genre = normalized)
            return normalized
        }
        artistGenreMiss.add(key)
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
