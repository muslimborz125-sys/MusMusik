package com.musmusik.app

/**
 * Pure validation for safe tag/cover write-back.
 *
 * Nothing is written unless the value is non-empty, plausible and not junk.
 * Cover bytes must carry a valid image signature and minimum size. Keeping
 * this independent of Android lets the exact write rules be unit-tested.
 */
object TagWriteValidator {

    data class WritePlan(
        val title: String? = null,
        val artist: String? = null,
        val album: String? = null,
        val year: Int? = null,
        val genre: String? = null,
        val coverValid: Boolean = false,
        val coverReason: String = ""
    ) {
        val isEmpty: Boolean
            get() = title == null && artist == null && album == null &&
                year == null && genre == null
    }

    fun isValidImage(bytes: ByteArray): Boolean {
        if (bytes.size < 512) return false
        val jpeg = bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()
        val png = bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'N'.code.toByte() && bytes[3] == 'G'.code.toByte()
        val webp = bytes.size > 12 &&
            bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()
        return jpeg || png || webp
    }

    fun isValidImageFile(path: String): Boolean {
        if (path.isBlank()) return false
        return try {
            val f = java.io.File(path)
            if (!f.isFile || f.length() < 512L) return false
            val head = ByteArray(12)
            java.io.FileInputStream(f).use { input ->
                var read = 0
                while (read < head.size) {
                    val n = input.read(head, read, head.size - read)
                    if (n < 0) break
                    read += n
                }
                if (read < 2) return false
                // Validate signature on available header bytes (size checked above).
                val probe = if (read >= 12) head else head.copyOf(read)
                if (probe.size >= 4 && probe[0] == 0x89.toByte() && probe[1] == 'P'.code.toByte() &&
                    probe[2] == 'N'.code.toByte() && probe[3] == 'G'.code.toByte()
                ) true
                else if (probe.size >= 2 && probe[0] == 0xFF.toByte() && probe[1] == 0xD8.toByte()) true
                else if (probe.size >= 12 && probe[0] == 'R'.code.toByte() && probe[1] == 'I'.code.toByte() &&
                    probe[2] == 'F'.code.toByte() && probe[3] == 'F'.code.toByte() &&
                    probe[8] == 'W'.code.toByte() && probe[9] == 'E'.code.toByte() &&
                    probe[10] == 'B'.code.toByte() && probe[11] == 'P'.code.toByte()
                ) true
                else false
            }
        } catch (e: Exception) {
            false
        }
    }

    private fun cleanValue(raw: String): String =
        FileNameParser.cleanMetadataValue(raw).value
            .replace(Regex("[\\p{Cntrl}\\u0000\\uFFFD]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    fun isValidTitle(raw: String): Boolean {
        val v = cleanValue(raw)
        return v.isNotBlank() && v.length <= 300 &&
            !FileNameParser.isJunk(v) && !FileNameParser.isGenericTitle(v) &&
            !FileNameParser.looksBad(v)
    }

    fun isValidArtist(raw: String): Boolean {
        val v = cleanValue(raw)
        return v.isNotBlank() && v.length <= 300 &&
            !FileNameParser.isJunk(v) && !FileNameParser.isGenericTitle(v) &&
            !FileNameParser.looksBad(v) &&
            !v.equals("unknown", true) && !v.equals("<unknown>", true)
    }

    fun isValidAlbum(raw: String): Boolean {
        val v = cleanValue(raw)
        return v.isNotBlank() && v.length <= 300 &&
            !FileNameParser.isBadAlbum(v, "", rejectFolders = false) &&
            !FileNameParser.isGenericTitle(v)
    }

    /**
     * Builds a validated write plan. Values are cleaned once more; invalid or
     * empty fields are dropped (never written as empty strings).
     */
    fun plan(meta: TrackMeta, coverPathOverride: String = meta.coverPath): WritePlan {
        val title = cleanValue(meta.title)
            .takeIf { meta.title.isNotBlank() && trusted(meta, ManualFields.TITLE, meta.titleInfo.isReliable) &&
                isValidTitle(it) }
        val artist = cleanValue(meta.artist)
            .takeIf { meta.artist.isNotBlank() && trusted(meta, ManualFields.ARTIST, meta.artistInfo.isReliable) &&
                isValidArtist(it) }
        val album = cleanValue(meta.album)
            .takeIf { meta.album.isNotBlank() && trusted(meta, ManualFields.ALBUM, meta.albumInfo.isReliable) &&
                isValidAlbum(it) }
        val year = meta.year.takeIf {
            it in 1850..2100 && trusted(meta, ManualFields.YEAR, meta.yearInfo.isReliable)
        }
        val genreRaw = GenreNormalizer.normalize(meta.genre)
        val genre = genreRaw.takeIf {
            meta.genre.isNotBlank() && GenreNormalizer.isReal(it) &&
                trusted(meta, ManualFields.GENRE, meta.genreInfo.isReliable)
        }
        val coverValid = isValidImageFile(coverPathOverride)
        val coverReason = when {
            coverPathOverride.isBlank() -> "missing"
            coverValid -> "ok"
            else -> "invalid_image"
        }
        return WritePlan(
            title = title,
            artist = artist,
            album = album,
            year = year,
            genre = genre,
            coverValid = coverValid,
            coverReason = coverReason
        )
    }

    private fun trusted(meta: TrackMeta, field: String, reliable: Boolean): Boolean =
        field in meta.manualFields || reliable
}
