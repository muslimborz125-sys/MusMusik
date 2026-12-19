package com.musmusik.app

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log

/**
 * Fast local pass: reads embedded ID3/MP4/Vorbis tags and embedded cover art
 * directly from the file. No network is involved. Every extracted field gets
 * its own confidence/status record; missing or doubtful values stay unknown so
 * the online pass can enrich them.
 */
object LocalTags {

    private const val TAG = "LocalTags"

    fun read(context: Context, uri: String, path: String = ""): TrackMeta? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, Uri.parse(uri))
            fun value(key: Int): String =
                try {
                    retriever.extractMetadata(key)?.trim().orEmpty()
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to read metadata key $key for $uri", e)
                    ""
                }

            val rawTitle = value(MediaMetadataRetriever.METADATA_KEY_TITLE)
            val rawArtist = value(MediaMetadataRetriever.METADATA_KEY_ARTIST).ifBlank {
                value(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
            }
            val rawAlbum = value(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            val rawYear = value(MediaMetadataRetriever.METADATA_KEY_YEAR)
            val rawGenre = value(MediaMetadataRetriever.METADATA_KEY_GENRE)

            val titleTag = FileNameParser.cleanTagValue(rawTitle)
            val artistTag = FileNameParser.cleanTagValue(rawArtist)
            val albumTag = FileNameParser.cleanTagValue(rawAlbum)

            val title = FileNameParser.cleanDisplayTitle(FileNameParser.sanitize(titleTag.value))
                .takeIf { !FileNameParser.isGenericTitle(it) && !FileNameParser.looksBad(it) }
                .orEmpty()
            val artist = FileNameParser.sanitize(artistTag.value)
                .takeIf {
                    !FileNameParser.isJunk(it) && !FileNameParser.looksBad(it) &&
                        !FileNameParser.isGenericTitle(it) &&
                        !FileNameParser.isFolderLike(it, path)
                }
                .orEmpty()
            val tagAlbum = FileNameParser.sanitize(albumTag.value)
                .takeIf {
                    !FileNameParser.isBadAlbum(it, path, rejectFolders = true) &&
                        !it.equals(title, ignoreCase = true)
                }
                .orEmpty()
            val prefixHint = artistTag.albumHint.ifBlank { titleTag.albumHint }
                .ifBlank { albumTag.albumHint }
            val album = tagAlbum.ifBlank {
                val hint = FileNameParser.sanitize(prefixHint)
                hint.takeIf {
                    it.isNotBlank() &&
                        !FileNameParser.isBadAlbum(it, path, rejectFolders = true) &&
                        !it.equals(title, ignoreCase = true)
                }.orEmpty()
            }
            val year = Regex("\\d{4}").find(rawYear)?.value?.toIntOrNull()
                ?.takeIf { it in 1850..2100 } ?: 0
            val genreRaw = GenreNormalizer.normalize(rawGenre)
            val genre = genreRaw.takeIf { GenreNormalizer.isReal(it) }.orEmpty()

            val langGuess = LanguageDetector.detectWithConfidence(
                title = title,
                artist = artist,
                album = album,
                genre = genre,
                originalTitle = titleTag.value.ifBlank { rawTitle }
            )
            val language = langGuess.language.takeIf { it.isNotBlank() } ?: LanguageDetector.UNKNOWN
            val langInfo = languageInfoOf(langGuess)

            var coverPath = ""
            try {
                val picture = retriever.embeddedPicture
                if (picture != null && picture.size > 512) {
                    coverPath = MetadataStore.saveCover(context, uri, picture)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to read embedded cover for $uri", e)
            }

            if (title.isBlank() && artist.isBlank() && album.isBlank() &&
                coverPath.isBlank() && year <= 0 && genre.isBlank()
            ) {
                null
            } else {
                TrackMeta(
                    title = title,
                    artist = artist,
                    album = album,
                    year = year,
                    genre = genre,
                    language = language,
                    coverPath = coverPath,
                    source = MetadataStore.SOURCE_TAGS,
                    updatedAt = System.currentTimeMillis(),
                    titleInfo = if (title.isNotBlank()) {
                        FieldInfo(SOURCE_TAGS, 0.82, FieldStatus.HIGH, "embedded_tag")
                    } else FieldInfo.unknown(),
                    artistInfo = if (artist.isNotBlank()) {
                        FieldInfo(SOURCE_TAGS, 0.82, FieldStatus.HIGH, "embedded_tag")
                    } else FieldInfo.unknown(),
                    albumInfo = if (album.isNotBlank()) {
                        FieldInfo(SOURCE_TAGS, 0.76, FieldStatus.HIGH, "embedded_tag")
                    } else FieldInfo.unknown(),
                    yearInfo = if (year > 0) {
                        FieldInfo(SOURCE_TAGS, 0.75, FieldStatus.HIGH, "embedded_tag")
                    } else FieldInfo.unknown(),
                    genreInfo = if (genre.isNotBlank()) {
                        FieldInfo(SOURCE_TAGS, 0.72, FieldStatus.HIGH, "embedded_tag")
                    } else FieldInfo.unknown(),
                    languageInfo = langInfo
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read local tags for $uri", e)
            null
        } finally {
            try {
                retriever.release()
            } catch (e: Exception) {
                Log.w(TAG, "Failed to release MediaMetadataRetriever", e)
            }
        }
    }

    private const val SOURCE_TAGS = MetadataStore.SOURCE_TAGS

    private fun languageInfoOf(guess: LanguageDetector.LanguageGuess): FieldInfo {
        val lang = guess.language
        if (lang.isBlank()) {
            return FieldInfo(SOURCE_TAGS, guess.confidence.coerceAtLeast(0.0), FieldStatus.UNKNOWN, guess.method)
        }
        // LocalTags only sees embedded tags/title text. Script/word heuristics
        // are never enough to mark a language as CONFIRMED without lyric or
        // dedicated vocal analysis.
        val status = when {
            guess.confidence >= 0.72 -> FieldStatus.HIGH
            else -> FieldStatus.NEEDS_REVIEW
        }
        return FieldInfo(SOURCE_TAGS, guess.confidence, status, guess.method)
    }

    fun isComplete(meta: TrackMeta?, path: String = ""): Boolean =
        MetadataCompleteness.isComplete(meta, path)
}
