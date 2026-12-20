package com.musmusik.app

/**
 * Stage 1 of the metadata pipeline: reads/normalizes base tags and filename.
 *
 * All methods are pure Kotlin and deterministic so tag cleaning can be tested
 * on the JVM without Android. The cleaner removes common release-site noise
 * such as "[320kbps]", "(Official Audio)", bitrate/codec markers, URLs,
 * Telegram/channel watermarks, repeated whitespace and decorative separators.
 */
object TagCleaner {

    const val SOURCE_TAGS = "tags"
    const val SOURCE_FILENAME = "filename"

    data class RawInput(
        val title: String = "",
        val artist: String = "",
        val album: String = "",
        val year: Int = 0,
        val genre: String = "",
        val displayName: String = "",
        val path: String = "",
        val durationMs: Long = 0L,
        val coverPath: String = "",
        val language: String = ""
    )

    data class Cleaned(
        val title: String = "",
        val artist: String = "",
        val album: String = "",
        val year: Int = 0,
        val genre: String = "",
        val language: String = "",
        val durationMs: Long = 0L,
        val coverPath: String = "",
        val searchTitle: String = "",
        val searchArtist: String = "",
        val albumHint: String = "",
        val explicitYear: Int = 0,
        val rawTitle: String = "",
        val rawArtist: String = "",
        val rawAlbum: String = ""
    )

    /** Cleans one raw tag value without interpreting meaning. */
    fun cleanField(raw: String): String =
        FileNameParser.cleanMetadataValue(raw).value

    fun cleanForSearch(raw: String, path: String = ""): String =
        FileNameParser.cleanForSearch(cleanField(raw), path)

    /**
     * Produces the canonical cleaned base metadata. Local embedded tags win
     * over the filename, but junk/placeholder values are dropped so they can
     * never overwrite real catalog metadata later.
     */
    fun clean(input: RawInput): Cleaned {
        val titleClean = FileNameParser.cleanMetadataValue(input.title)
        val artistClean = FileNameParser.cleanMetadataValue(input.artist)
        val albumClean = FileNameParser.cleanMetadataValue(input.album)

        val rawTitle = input.title.trim()
        val rawArtist = input.artist.trim()
        val rawAlbum = input.album.trim()

        var tagTitle = titleClean.value
        var tagArtist = artistClean.value
        var tagAlbum = albumClean.value

        if (tagTitle.isBlank() || FileNameParser.isGenericTitle(tagTitle) ||
            FileNameParser.looksBad(tagTitle)
        ) {
            tagTitle = ""
        }
        if (tagArtist.isBlank() || FileNameParser.isJunk(tagArtist) ||
            FileNameParser.isGenericTitle(tagArtist) ||
            FileNameParser.looksBad(tagArtist) ||
            FileNameParser.isFolderLike(tagArtist, input.path)
        ) {
            tagArtist = ""
        }
        if (tagAlbum.isBlank() ||
            FileNameParser.isBadAlbum(tagAlbum, input.path, rejectFolders = input.path.isNotBlank())
        ) {
            tagAlbum = ""
        }

        val parsed = FileNameParser.parse(input.displayName, input.path)
        var parsedTitle = FileNameParser.cleanTitle(FileNameParser.sanitize(parsed.first.trim()))
        var parsedArtist = FileNameParser.cleanMetadataValue(parsed.second).value
        if (FileNameParser.isGenericTitle(parsedTitle) || FileNameParser.looksBad(parsedTitle)) {
            parsedTitle = ""
        }
        if (FileNameParser.isJunk(parsedArtist) || FileNameParser.looksBad(parsedArtist)) {
            parsedArtist = ""
        }

        // Tags like "Artist - Title" placed entirely in the title field.
        if (tagArtist.isBlank() && tagTitle.isNotBlank()) {
            val split = splitArtistTitle(tagTitle)
            if (split != null) {
                tagTitle = split.first
                tagArtist = split.second
            }
        }

        val title = tagTitle.ifBlank { parsedTitle }
        val artist = tagArtist.ifBlank { parsedArtist }
        val prefixHint = artistClean.albumHint.ifBlank { titleClean.albumHint }
            .ifBlank { albumClean.albumHint }
        val fileAlbumHint = FileNameParser.leadingAlbumHint(input.displayName)
        val albumHint = FileNameParser.cleanMetadataValue(prefixHint).value
            .ifBlank { fileAlbumHint }

        var album = tagAlbum
        if (album.isBlank()) {
            val hint = FileNameParser.cleanMetadataValue(albumHint).value
            if (hint.isNotBlank() &&
                !FileNameParser.isBadAlbum(hint, input.path, rejectFolders = input.path.isNotBlank()) &&
                !hint.equals(title, ignoreCase = true)
            ) {
                album = hint
            }
        }
        if (album.equals(title, ignoreCase = true)) {
            // Do not copy a track title into the album field unless the catalog
            // explicitly confirms it as a real release.
            album = ""
        }

        val year = when {
            input.year in 1850..2100 -> input.year
            else -> {
                val extracted = FileNameParser.extractExplicitYear(
                    titleClean.value, albumClean.value, input.displayName
                )
                if (extracted in 1850..2100) extracted else 0
            }
        }
        val explicitYear = FileNameParser.extractExplicitYear(
            rawTitle, input.displayName, rawAlbum
        ).takeIf { it in 1850..2100 } ?: 0

        val genreNorm = GenreNormalizer.normalize(GenreNormalizer.normalize(input.genre))
        val genre = if (GenreNormalizer.isReal(genreNorm)) genreNorm else ""

        val langInput = input.language.trim()
        val language = if (langInput.isNotBlank() && langInput != LanguageDetector.UNKNOWN) {
            langInput
        } else {
            val guess = LanguageDetector.detectWithConfidence(
                title = title,
                artist = artist,
                album = album,
                genre = genre,
                originalTitle = rawTitle
            )
            guess.language.takeIf { it.isNotBlank() } ?: ""
        }

        val cover = input.coverPath.takeIf { it.isNotBlank() && java.io.File(it).exists() }
            ?: input.coverPath

        return Cleaned(
            title = title,
            artist = artist,
            album = album,
            year = year,
            genre = genre,
            language = language,
            durationMs = input.durationMs.coerceAtLeast(0L),
            coverPath = cover,
            searchTitle = FileNameParser.cleanForSearch(title, input.path),
            searchArtist = FileNameParser.cleanForSearch(artist, ""),
            albumHint = albumHint,
            explicitYear = explicitYear,
            rawTitle = rawTitle,
            rawArtist = rawArtist,
            rawAlbum = rawAlbum
        )
    }

    /** Splits "Artist - Title" or "Title - Artist" only when both sides are usable. */
    internal fun splitArtistTitle(value: String): Pair<String, String>? {
        val m = Regex("^(.{2,80}?)\\s+[-–—]\\s+(.{1,120})$").find(value) ?: return null
        val artist = cleanField(m.groupValues[1])
        val title = FileNameParser.cleanTitle(cleanField(m.groupValues[2]))
        if (artist.isBlank() || title.isBlank() ||
            FileNameParser.isJunk(artist) || FileNameParser.looksBad(artist)
        ) return null
        return title to artist
    }
}
