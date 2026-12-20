package com.musmusik.app

/**
 * Pure-Kotlin metadata model shared by the recognizer, store, scanner and
 * tests. Keeping the data model free of Android imports makes the matching
 * and confidence rules deterministic and unit-testable on the JVM.
 */

data class Candidate(
    val title: String,
    val artist: String,
    val album: String = "",
    val year: Int = 0,
    val genre: String = "",
    val durationMs: Long = 0L,
    val coverUrl: String = "",
    val source: String = "",
    val country: String = "",
    val language: String = "",
    val mbid: String = "",
    val releaseId: String = "",
    val releaseGroupId: String = "",
    val albumId: Long = 0L,
    val trackId: String = "",
    val contributors: List<String> = emptyList(),
    val genres: List<String> = emptyList(),
    val popularity: Int = 0,
    /** First release year of the release group (original release), 0 if unknown. */
    val originalYear: Int = 0,
    /** Year of this concrete edition/release, 0 if unknown. */
    val editionYear: Int = 0,
    /** "single", "album", "ep", "compilation", "live", "soundtrack", ... */
    val releaseType: String = "",
    val secondaryTypes: List<String> = emptyList(),
    val trackCount: Int = 0
)

data class AlbumInfo(
    val year: Int,
    val genre: String,
    val coverUrl: String,
    val title: String,
    val genres: List<String> = emptyList(),
    val recordType: String = "",
    val originalYear: Int = 0,
    val trackCount: Int = 0
)

enum class ReleaseType(val value: String) {
    ALBUM("album"),
    SINGLE("single"),
    EP("ep"),
    COMPILATION("compilation"),
    LIVE("live"),
    SOUNDTRACK("soundtrack"),
    REMIX("remix"),
    UNKNOWN("unknown");

    companion object {
        fun fromRaw(raw: String?): ReleaseType {
            val v = raw.orEmpty().trim().lowercase()
            return when {
                v.isBlank() -> UNKNOWN
                v.contains("compil") || v.contains("сборник") -> COMPILATION
                v.contains("soundtrack") || v.contains("саундтрек") || v == "ost" -> SOUNDTRACK
                v.contains("live") || v.contains("концерт") -> LIVE
                v.contains("remix") || v.contains("ремикс") -> REMIX
                v == "ep" || v.contains("extended play") || v.contains("мини-альбом") -> EP
                v.contains("single") || v.contains("сингл") -> SINGLE
                v.contains("album") || v.contains("альбом") -> ALBUM
                else -> UNKNOWN
            }
        }
    }
}

enum class FieldKind(val key: String) {
    TITLE("title"),
    ARTIST("artist"),
    ALBUM("album"),
    GENRE("genre"),
    YEAR("year"),
    LANGUAGE("language")
}

enum class FieldStatus(val value: String) {
    /** Corroborated by independent evidence / manual input. */
    CONFIRMED("confirmed"),
    /** One strong source, usable without extra checks. */
    HIGH("high"),
    /** Filled, but a second source or manual check is recommended. */
    NEEDS_REVIEW("needs_review"),
    UNKNOWN("unknown");

    companion object {
        fun fromRaw(raw: String?): FieldStatus = when (raw.orEmpty().trim().lowercase()) {
            "confirmed", "подтверждено" -> CONFIRMED
            "high", "высокая" -> HIGH
            "needs_review", "review", "требуется_проверка" -> NEEDS_REVIEW
            else -> UNKNOWN
        }
    }
}

/** Provenance + independent confidence for one metadata field. */
data class FieldInfo(
    val source: String = "",
    val confidence: Double = 0.0,
    val status: FieldStatus = FieldStatus.UNKNOWN,
    val note: String = ""
) {
    val isReliable: Boolean
        get() = status == FieldStatus.CONFIRMED || status == FieldStatus.HIGH
    val isKnown: Boolean
        get() = status != FieldStatus.UNKNOWN && confidence > 0.0

    companion object {
        fun unknown(): FieldInfo = FieldInfo()
        fun manual(): FieldInfo = FieldInfo(
            source = "manual",
            confidence = 1.0,
            status = FieldStatus.CONFIRMED,
            note = "manual"
        )
        fun of(source: String, confidence: Double, status: FieldStatus, note: String = ""): FieldInfo =
            FieldInfo(source = source, confidence = confidence.coerceIn(0.0, 1.0), status = status, note = note)
    }
}

object ManualFields {
    const val TITLE = "title"
    const val ARTIST = "artist"
    const val ALBUM = "album"
    const val YEAR = "year"
    const val GENRE = "genre"
    const val LANGUAGE = "language"
    const val COVER = "cover"

    val core: List<String> = listOf(TITLE, ARTIST, ALBUM, YEAR, GENRE, LANGUAGE)

    fun nonEmpty(
        title: String = "",
        artist: String = "",
        album: String = "",
        year: Int = 0,
        genre: String = "",
        language: String = "",
        coverPath: String = ""
    ): Set<String> {
        val out = LinkedHashSet<String>()
        if (title.isNotBlank()) out.add(TITLE)
        if (artist.isNotBlank()) out.add(ARTIST)
        if (album.isNotBlank()) out.add(ALBUM)
        if (year > 0) out.add(YEAR)
        if (genre.isNotBlank()) out.add(GENRE)
        if (language.isNotBlank() && language != LanguageDetector.UNKNOWN) out.add(LANGUAGE)
        if (coverPath.isNotBlank()) out.add(COVER)
        return out
    }

    fun nonEmpty(meta: TrackMeta): Set<String> = nonEmpty(
        title = meta.title,
        artist = meta.artist,
        album = meta.album,
        year = meta.year,
        genre = meta.genre,
        language = meta.language,
        coverPath = meta.coverPath
    )
}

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
    /** Field keys (see [ManualFields]) explicitly locked by the user. */
    val manualFields: Set<String> = emptySet(),
    /** True once the track was fully processed; legacy aggregate flag. */
    val verified: Boolean = false,
    /** Version of the metadata pipeline that produced this entry. */
    val pipelineVersion: Int = 0,
    /** Additional normalized genres (primary [genre] is always first when present). */
    val genres: List<String> = emptyList(),
    /** All detected vocal languages; primary [language] is the best one. */
    val languages: List<String> = emptyList(),
    val originalYear: Int = 0,
    val editionYear: Int = 0,
    val releaseType: ReleaseType = ReleaseType.UNKNOWN,
    val titleInfo: FieldInfo = FieldInfo(),
    val artistInfo: FieldInfo = FieldInfo(),
    val albumInfo: FieldInfo = FieldInfo(),
    val genreInfo: FieldInfo = FieldInfo(),
    val yearInfo: FieldInfo = FieldInfo(),
    val languageInfo: FieldInfo = FieldInfo(),
    /** Set when a network/AI/partial failure should be retried on the next scan. */
    val needsRetry: Boolean = false,
    val bpm: Int = 0,
    val musicalKey: String = "",
    val keyConfidence: Double = 0.0,
    val energy: Double = 0.0,
    val audioAnalyzedAt: Long = 0L,
    /** MediaStore DATE_MODIFIED at the time this entry was produced. */
    val sourceModifiedAt: Long = 0L,
    /** MediaStore SIZE at the time this entry was produced. */
    val sourceSize: Long = 0L
) {
    /** Backwards-compatible aggregate lock flag derived from [manualFields]. */
    val isManuallyEdited: Boolean
        get() = manualFields.isNotEmpty()

    fun isManual(field: String): Boolean = field in manualFields

    /** True when one of the six core fields is empty/unknown. */
    val hasEmptyCoreFields: Boolean
        get() = title.isBlank() || artist.isBlank() || album.isBlank() ||
            year <= 0 || genre.isBlank() || !GenreNormalizer.isReal(GenreNormalizer.normalize(genre)) ||
            language.isBlank() || language == LanguageDetector.UNKNOWN

    val hasData: Boolean
        get() = title.isNotBlank() || artist.isNotBlank() || album.isNotBlank() ||
                year > 0 || genre.isNotBlank()

    /** Complete enough to skip every network request (all 6 fields + valid cover). */
    val hasCompleteNativeData: Boolean
        get() = MetadataCompleteness.isComplete(this)

    fun infoFor(kind: FieldKind): FieldInfo = when (kind) {
        FieldKind.TITLE -> titleInfo
        FieldKind.ARTIST -> artistInfo
        FieldKind.ALBUM -> albumInfo
        FieldKind.GENRE -> genreInfo
        FieldKind.YEAR -> yearInfo
        FieldKind.LANGUAGE -> languageInfo
    }

    fun withInfo(kind: FieldKind, info: FieldInfo): TrackMeta = when (kind) {
        FieldKind.TITLE -> copy(titleInfo = info)
        FieldKind.ARTIST -> copy(artistInfo = info)
        FieldKind.ALBUM -> copy(albumInfo = info)
        FieldKind.GENRE -> copy(genreInfo = info)
        FieldKind.YEAR -> copy(yearInfo = info)
        FieldKind.LANGUAGE -> copy(languageInfo = info)
    }

    /** True when any of the six core fields is unknown or needs verification. */
    val hasUncertainFields: Boolean
        get() = listOf(
            FieldKind.TITLE to titleInfo,
            FieldKind.ARTIST to artistInfo,
            FieldKind.ALBUM to albumInfo,
            FieldKind.GENRE to genreInfo,
            FieldKind.YEAR to yearInfo,
            FieldKind.LANGUAGE to languageInfo
        ).any { (_, info) -> info.status == FieldStatus.NEEDS_REVIEW || info.status == FieldStatus.UNKNOWN }
}

/**
 * Strict completeness rule for skipping online enrichment. Network lookup may
 * be skipped ONLY when all six core fields are present with a reliable
 * assessment, album/artist are not folder names or placeholders, and a cover
 * is already stored locally.
 */
object MetadataCompleteness {

    private val unknownArtists = setOf(
        "<unknown>", "unknown", "unknown artist", "неизвестный исполнитель",
        "неизвестен", "unknown_artist"
    )

    fun isComplete(meta: TrackMeta?, path: String = ""): Boolean {
        if (meta == null) return false
        val title = meta.title.trim()
        if (title.isBlank() || FileNameParser.isJunk(title) ||
            FileNameParser.isGenericTitle(title) || FileNameParser.looksBad(title)
        ) return false
        val artist = meta.artist.trim()
        if (artist.isBlank() || artist.lowercase() in unknownArtists ||
            FileNameParser.isJunk(artist) || FileNameParser.isGenericTitle(artist) ||
            FileNameParser.looksBad(artist) || FileNameParser.isFolderLike(artist, path)
        ) return false
        val album = meta.album.trim()
        if (album.isBlank() || FileNameParser.isBadAlbum(album, path, rejectFolders = true)) {
            return false
        }
        if (meta.year <= 0) return false
        val genre = GenreNormalizer.normalize(meta.genre)
        if (genre.isBlank() || !GenreNormalizer.isReal(genre)) return false
        if (meta.language.isBlank() || meta.language == LanguageDetector.UNKNOWN) return false
        if (meta.coverPath.isBlank() || !java.io.File(meta.coverPath).exists()) return false
        if (meta.manualFields.isNotEmpty()) return true
        // A reliable fast-path result skips heavy network work only when every
        // field carries evidence that is at least "high confidence".
        return listOf(
            meta.titleInfo, meta.artistInfo, meta.albumInfo,
            meta.genreInfo, meta.yearInfo, meta.languageInfo
        ).all { it.isReliable }
    }
}

object MetadataFieldMerger {

    private fun validTitle(v: String): Boolean =
        v.isNotBlank() && !FileNameParser.isJunk(v) && !FileNameParser.isGenericTitle(v) && !FileNameParser.looksBad(v)

    private fun validArtist(v: String): Boolean =
        v.isNotBlank() && !FileNameParser.isJunk(v) && !FileNameParser.isGenericTitle(v) && !FileNameParser.looksBad(v)

    private fun validAlbum(v: String): Boolean =
        v.isNotBlank() && !FileNameParser.isBadAlbum(v, "", rejectFolders = false) &&
            !FileNameParser.isGenericTitle(v)

    private fun chooseString(
        oldValue: String,
        oldInfo: FieldInfo,
        newValue: String,
        newInfo: FieldInfo,
        valid: (String) -> Boolean
    ): Pair<String, FieldInfo> {
        val oldOk = oldValue.isNotBlank() && valid(oldValue)
        val newOk = newValue.isNotBlank() && valid(newValue)
        if (!newOk) return oldValue to oldInfo
        if (!oldOk) return newValue to newInfo
        if (TrackMatcher.normalize(oldValue) == TrackMatcher.normalize(newValue) &&
            TrackMatcher.normalize(oldValue).isNotBlank()
        ) {
            return if (newInfo.confidence > oldInfo.confidence) oldValue to newInfo else oldValue to oldInfo
        }
        if (oldInfo.status == FieldStatus.CONFIRMED && newInfo.status != FieldStatus.CONFIRMED &&
            newInfo.confidence < oldInfo.confidence
        ) return oldValue to oldInfo
        if (oldInfo.isReliable && !newInfo.isReliable) return oldValue to oldInfo
        if (newInfo.isReliable && !oldInfo.isReliable) return newValue to newInfo
        return if (newInfo.confidence > oldInfo.confidence) newValue to newInfo else oldValue to oldInfo
    }

    /**
     * Merges newly recognized metadata into an existing entry.
     *
     * - Manual edits are never replaced by automatic results.
     * - Reliable/confirmed existing values are not overwritten by doubtful ones.
     * - Empty/unknown fields are filled from the new result.
     */
    fun merge(existing: TrackMeta?, proposed: TrackMeta, protectManual: Boolean = true): TrackMeta {
        if (existing == null) return proposed
        val locked = if (protectManual) existing.manualFields else emptySet()

        val mergedTitle = chooseString(
            existing.title, existing.titleInfo, proposed.title, proposed.titleInfo, ::validTitle
        )
        val title = if (ManualFields.TITLE in locked) existing.title else mergedTitle.first
        val titleInfo = if (ManualFields.TITLE in locked) existing.titleInfo else mergedTitle.second

        val mergedArtist = chooseString(
            existing.artist, existing.artistInfo, proposed.artist, proposed.artistInfo, ::validArtist
        )
        val artist = if (ManualFields.ARTIST in locked) existing.artist else mergedArtist.first
        val artistInfo = if (ManualFields.ARTIST in locked) existing.artistInfo else mergedArtist.second

        val mergedAlbum = chooseString(
            existing.album, existing.albumInfo, proposed.album, proposed.albumInfo, ::validAlbum
        )
        val album = if (ManualFields.ALBUM in locked) existing.album else mergedAlbum.first
        val albumInfo = if (ManualFields.ALBUM in locked) existing.albumInfo else mergedAlbum.second

        val mergedGenre = chooseString(
            existing.genre, existing.genreInfo, proposed.genre, proposed.genreInfo,
            { it.isNotBlank() && GenreNormalizer.isReal(GenreNormalizer.normalize(it)) }
        )
        val genre = if (ManualFields.GENRE in locked) existing.genre else mergedGenre.first
        val genreInfo = if (ManualFields.GENRE in locked) existing.genreInfo else mergedGenre.second

        // Year: never move an earlier confirmed/original year forward to a
        // later reissue year when the new value is less reliable.
        val yearPair: Pair<Int, FieldInfo> = if (ManualFields.YEAR in locked) {
            existing.year to existing.yearInfo
        } else run {
            val newYearOk = proposed.year in 1850..2100
            val oldYearOk = existing.year in 1850..2100
            if (!newYearOk) return@run existing.year to existing.yearInfo
            if (!oldYearOk) return@run proposed.originalYear.takeIf { it in 1850..2100 && it <= proposed.year }
                ?.let { it to proposed.yearInfo } ?: (proposed.year to proposed.yearInfo)
            val oldEffective = if (existing.originalYear in 1850..2100) existing.originalYear else existing.year
            val newEffective = if (proposed.originalYear in 1850..2100) proposed.originalYear else proposed.year
            when {
                existing.yearInfo.status == FieldStatus.CONFIRMED && proposed.yearInfo.status != FieldStatus.CONFIRMED &&
                    proposed.yearInfo.confidence < existing.yearInfo.confidence -> existing.year to existing.yearInfo
                existing.yearInfo.isReliable && !proposed.yearInfo.isReliable -> existing.year to existing.yearInfo
                newEffective > oldEffective && existing.yearInfo.isReliable -> existing.year to existing.yearInfo
                newEffective < oldEffective && proposed.yearInfo.isReliable -> proposed.year to proposed.yearInfo
                proposed.yearInfo.confidence >= existing.yearInfo.confidence -> proposed.year to proposed.yearInfo
                else -> existing.year to existing.yearInfo
            }
        }
        val year = yearPair.first
        val yearInfo = yearPair.second

        val (language, languageInfo) = run {
            if (ManualFields.LANGUAGE in locked) return@run existing.language to existing.languageInfo
            if (proposed.language.isBlank() || proposed.language == LanguageDetector.UNKNOWN) {
                existing.language to existing.languageInfo
            } else if (existing.language.isBlank() || existing.language == LanguageDetector.UNKNOWN) {
                proposed.language to proposed.languageInfo
            } else if (TrackMatcher.normalize(existing.language) == TrackMatcher.normalize(proposed.language)) {
                existing.language to if (proposed.languageInfo.confidence > existing.languageInfo.confidence) {
                    proposed.languageInfo
                } else existing.languageInfo
            } else if (existing.languageInfo.status == FieldStatus.CONFIRMED &&
                proposed.languageInfo.status != FieldStatus.CONFIRMED
            ) {
                existing.language to existing.languageInfo
            } else if (existing.languageInfo.isReliable && !proposed.languageInfo.isReliable) {
                existing.language to existing.languageInfo
            } else if (proposed.languageInfo.confidence > existing.languageInfo.confidence) {
                proposed.language to proposed.languageInfo
            } else existing.language to existing.languageInfo
        }

        val coverPath = when {
            ManualFields.COVER in locked -> existing.coverPath
            proposed.coverPath.isNotBlank() && java.io.File(proposed.coverPath).exists() -> proposed.coverPath
            existing.coverPath.isNotBlank() && java.io.File(existing.coverPath).exists() -> existing.coverPath
            else -> proposed.coverPath.ifBlank { existing.coverPath }
        }

        // Keep original/edition metadata consistent with the year that actually
        // won, instead of mixing years from two different versions/editions.
        val usedProposedYear = year == proposed.year && yearInfo == proposed.yearInfo
        val originalYear = when {
            usedProposedYear && proposed.originalYear in 1850..2100 -> proposed.originalYear
            !usedProposedYear && existing.originalYear in 1850..2100 -> existing.originalYear
            proposed.originalYear in 1850..2100 -> proposed.originalYear
            existing.originalYear in 1850..2100 -> existing.originalYear
            else -> 0
        }
        val editionYear = when {
            usedProposedYear && proposed.editionYear in 1850..2100 -> proposed.editionYear
            !usedProposedYear && existing.editionYear in 1850..2100 -> existing.editionYear
            proposed.editionYear in 1850..2100 -> proposed.editionYear
            existing.editionYear in 1850..2100 -> existing.editionYear
            else -> 0
        }
        val genres = LinkedHashSet<String>()
        if (ManualFields.GENRE in locked) {
            genres.addAll(existing.genres)
        } else {
            if (GenreNormalizer.isReal(GenreNormalizer.normalize(genre))) genres.add(genre)
            val genreSources = proposed.genres + existing.genres
            for (g in genreSources) {
                val norm = GenreNormalizer.normalize(g)
                if (GenreNormalizer.isReal(norm)) genres.add(norm)
            }
        }
        val languages = LinkedHashSet<String>()
        if (ManualFields.LANGUAGE in locked) {
            languages.addAll(existing.languages)
        } else {
            if (language.isNotBlank() && language != LanguageDetector.UNKNOWN) languages.add(language)
            val languageSources = existing.languages + proposed.languages
            for (l in languageSources) {
                if (l.isNotBlank() && l != LanguageDetector.UNKNOWN) languages.add(l)
            }
        }

        return proposed.copy(
            title = title,
            artist = artist,
            album = album,
            year = year,
            genre = genre,
            language = language,
            coverPath = coverPath,
            source = when {
                proposed.source.isNotBlank() && proposed.source != "none" -> proposed.source
                existing.source.isNotBlank() -> existing.source
                else -> proposed.source
            },
            mbid = proposed.mbid.ifBlank { existing.mbid },
            manualFields = existing.manualFields + proposed.manualFields,
            verified = proposed.verified || existing.verified,
            genres = genres.toList(),
            languages = languages.toList(),
            originalYear = originalYear,
            editionYear = editionYear,
            releaseType = when {
                album == proposed.album && albumInfo == proposed.albumInfo &&
                    proposed.releaseType != ReleaseType.UNKNOWN -> proposed.releaseType
                album == existing.album && existing.releaseType != ReleaseType.UNKNOWN ->
                    existing.releaseType
                proposed.releaseType != ReleaseType.UNKNOWN -> proposed.releaseType
                else -> existing.releaseType
            },
            titleInfo = titleInfo,
            artistInfo = artistInfo,
            albumInfo = albumInfo,
            genreInfo = genreInfo,
            yearInfo = yearInfo,
            languageInfo = languageInfo,
            needsRetry = proposed.needsRetry,
            bpm = if (proposed.audioAnalyzedAt > 0L) proposed.bpm else existing.bpm,
            musicalKey = if (proposed.audioAnalyzedAt > 0L) proposed.musicalKey else existing.musicalKey,
            keyConfidence = if (proposed.audioAnalyzedAt > 0L) proposed.keyConfidence else existing.keyConfidence,
            energy = if (proposed.audioAnalyzedAt > 0L) proposed.energy else existing.energy,
            audioAnalyzedAt = if (proposed.audioAnalyzedAt > 0L) proposed.audioAnalyzedAt else existing.audioAnalyzedAt,
            sourceModifiedAt = proposed.sourceModifiedAt.takeIf { it > 0L } ?: existing.sourceModifiedAt,
            sourceSize = proposed.sourceSize.takeIf { it > 0L } ?: existing.sourceSize
        )
    }
}
