package com.musmusik.app

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri

/**
 * Fast local pass: reads embedded ID3/MP4/Vorbis tags and embedded cover art
 * directly from the file. No network is involved.
 */
object LocalTags {

    fun read(context: Context, uri: String): TrackMeta? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, Uri.parse(uri))
            fun value(key: Int): String =
                try {
                    retriever.extractMetadata(key)?.trim().orEmpty()
                } catch (e: Exception) {
                    ""
                }

            val rawTitle = value(MediaMetadataRetriever.METADATA_KEY_TITLE)
            val rawArtist = value(MediaMetadataRetriever.METADATA_KEY_ARTIST).ifBlank {
                value(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
            }
            val rawAlbum = value(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            val rawYear = value(MediaMetadataRetriever.METADATA_KEY_YEAR)
            val rawGenre = value(MediaMetadataRetriever.METADATA_KEY_GENRE)

            val title = FileNameParser.cleanDisplayTitle(FileNameParser.sanitize(rawTitle))
                .takeIf { !FileNameParser.isGenericTitle(it) && !FileNameParser.looksBad(it) }
                .orEmpty()
            val artist = FileNameParser.sanitize(rawArtist)
                .takeIf { !FileNameParser.isJunk(it) && !FileNameParser.looksBad(it) }
                .orEmpty()
            val album = FileNameParser.sanitize(rawAlbum)
                .takeIf { !FileNameParser.isBadAlbum(it) }
                .orEmpty()
            val year = Regex("\\d{4}").find(rawYear)?.value?.toIntOrNull() ?: 0
            val genre = GenreNormalizer.normalize(rawGenre)
            val language = LanguageDetector.detect(title, artist, album, "", genre)

            var coverPath = ""
            try {
                val picture = retriever.embeddedPicture
                if (picture != null && picture.size > 512) {
                    coverPath = MetadataStore.saveCover(context, uri, picture)
                }
            } catch (e: Exception) {
            }

            if (title.isBlank() && artist.isBlank() && album.isBlank() &&
                coverPath.isBlank()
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
                    updatedAt = System.currentTimeMillis()
                )
            }
        } catch (e: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (e: Exception) {
            }
        }
    }

    fun isComplete(meta: TrackMeta?): Boolean {
        if (meta == null) return false
        if (meta.title.isBlank() || meta.artist.isBlank() || meta.album.isBlank()) return false
        if (meta.year <= 0 || meta.coverPath.isBlank()) return false
        if (meta.genre.isBlank() || !GenreNormalizer.isReal(meta.genre)) return false
        if (FileNameParser.isBadAlbum(meta.album)) return false
        if (FileNameParser.isJunk(meta.title) || FileNameParser.isJunk(meta.artist) ||
            FileNameParser.isJunk(meta.album)
        ) return false
        if (FileNameParser.isGenericTitle(meta.title) || FileNameParser.looksBad(meta.title)) {
            return false
        }
        return java.io.File(meta.coverPath).exists()
    }
}
