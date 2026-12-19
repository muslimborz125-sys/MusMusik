package com.musmusik.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MetadataModelsTest {

    private fun reliable(source: String, confidence: Double = 0.9, status: FieldStatus = FieldStatus.HIGH) =
        FieldInfo(source, confidence, status, "test")

    @Test
    fun fieldInfoStatusIsIndependentAndClamped() {
        val unknown = FieldInfo.unknown()
        assertFalse(unknown.isKnown)
        assertFalse(unknown.isReliable)
        val review = FieldInfo.of("x", 0.5, FieldStatus.NEEDS_REVIEW)
        assertEquals(FieldStatus.NEEDS_REVIEW, review.status)
        assertFalse(review.isReliable)
        val manual = FieldInfo.manual()
        assertEquals(FieldStatus.CONFIRMED, manual.status)
        assertTrue(manual.isReliable)
        assertEquals(1.0, FieldInfo.of("x", 5.0, FieldStatus.HIGH).confidence, 0.0001)

        val meta = TrackMeta(
            title = "Midnight Rain", artist = "Nova", album = "Album",
            year = 2000, genre = "Рок", language = "Английский",
            titleInfo = reliable("catalog"),
            artistInfo = FieldInfo.unknown(),
            albumInfo = FieldInfo.unknown(),
            genreInfo = FieldInfo.unknown(),
            yearInfo = FieldInfo.unknown(),
            languageInfo = FieldInfo.unknown()
        )
        assertTrue(meta.titleInfo.isReliable)
        assertFalse(meta.artistInfo.isReliable)
        assertTrue(meta.hasUncertainFields)
        assertEquals(FieldInfo.unknown(), meta.infoFor(FieldKind.GENRE))
    }

    @Test
    fun manualEditsAreNeverOverwritten() {
        val existing = TrackMeta(
            title = "My Title", artist = "My Artist", album = "My Album",
            year = 1994, genre = "Рок", language = "Русский",
            isManuallyEdited = true,
            titleInfo = FieldInfo.manual(), artistInfo = FieldInfo.manual(),
            albumInfo = FieldInfo.manual(), yearInfo = FieldInfo.manual(),
            genreInfo = FieldInfo.manual(), languageInfo = FieldInfo.manual()
        )
        val proposed = TrackMeta(
            title = "Other", artist = "Other", album = "Other Album",
            year = 2020, genre = "Поп", language = "Английский",
            titleInfo = reliable("catalog"), artistInfo = reliable("catalog"),
            albumInfo = reliable("catalog"), yearInfo = reliable("catalog"),
            genreInfo = reliable("catalog"), languageInfo = reliable("catalog")
        )
        assertEquals(existing, MetadataFieldMerger.merge(existing, proposed, protectManual = true))
    }

    @Test
    fun reliableValuesBeatDubiousProposalsAndEmptyFieldsAreFilled() {
        val existing = TrackMeta(
            title = "Midnight Rain", artist = "Nova", album = "Real Album",
            titleInfo = reliable("catalog", 0.90, FieldStatus.CONFIRMED),
            artistInfo = reliable("catalog", 0.88),
            albumInfo = reliable("catalog", 0.86)
        )
        val proposed = TrackMeta(
            title = "Midnight Rain", artist = "Wrong", album = "Wrong Album",
            year = 2010, genre = "Рок", language = "Английский",
            titleInfo = FieldInfo("guess", 0.4, FieldStatus.NEEDS_REVIEW),
            artistInfo = FieldInfo("guess", 0.4, FieldStatus.NEEDS_REVIEW),
            albumInfo = FieldInfo("guess", 0.4, FieldStatus.NEEDS_REVIEW),
            yearInfo = reliable("catalog", 0.8),
            genreInfo = reliable("tags", 0.8),
            languageInfo = reliable("lyrics", 0.85)
        )
        val merged = MetadataFieldMerger.merge(existing, proposed)
        assertEquals("Midnight Rain", merged.title)
        assertEquals("Nova", merged.artist)
        assertEquals("Real Album", merged.album)
        assertEquals(2010, merged.year)
        assertEquals("Рок", merged.genre)
        assertEquals("Английский", merged.language)
    }

    @Test
    fun yearOriginalAndEditionStayConsistentWithWinningYear() {
        val existing = TrackMeta(
            year = 2015, originalYear = 0, editionYear = 2015,
            yearInfo = reliable("catalog_edition", 0.9),
            album = "Album", albumInfo = reliable("catalog", 0.85)
        )
        val proposed = TrackMeta(
            year = 1999, originalYear = 1999, editionYear = 2015,
            yearInfo = reliable("release_group_original", 0.96),
            album = "Album", albumInfo = reliable("catalog", 0.9)
        )
        val merged = MetadataFieldMerger.merge(existing, proposed)
        assertEquals(1999, merged.year)
        assertEquals(1999, merged.originalYear)
        assertEquals(2015, merged.editionYear)
    }

    @Test
    fun multipleGenresAndLanguagesArePreserved() {
        val existing = TrackMeta(
            genre = "Рок", genres = listOf("Рок", "Альтернатива и инди"),
            language = "Русский", languages = listOf("Русский", "Английский"),
            genreInfo = reliable("catalog"), languageInfo = reliable("lyrics"),
            title = "Midnight Rain", titleInfo = reliable("tags")
        )
        val proposed = TrackMeta(
            genre = "Рок", genres = listOf("Рок"),
            language = "Русский", languages = listOf("Русский"),
            genreInfo = reliable("catalog"), languageInfo = reliable("lyrics"),
            title = "Midnight Rain", titleInfo = reliable("tags")
        )
        val merged = MetadataFieldMerger.merge(existing, proposed)
        assertTrue(merged.genres.contains("Альтернатива и инди"))
        assertTrue(merged.languages.contains("Английский"))
    }

    @Test
    fun completenessRequiresAllFieldsAndReliableEvidence() {
        val cover = File.createTempFile("musmusik-cover", ".img")
        try {
            cover.writeBytes(byteArrayOf(1, 2, 3))
            val base = TrackMeta(
                title = "Midnight Rain", artist = "Nova", album = "Album",
                year = 2000, genre = "Рок", language = "Английский",
                coverPath = cover.absolutePath
            )
            // Filled values with unknown field evidence must still be checked.
            assertFalse(MetadataCompleteness.isComplete(base, ""))

            val trusted = base.copy(
                titleInfo = reliable("tags"),
                artistInfo = reliable("tags"),
                albumInfo = reliable("tags"),
                genreInfo = reliable("catalog"),
                yearInfo = reliable("catalog"),
                languageInfo = reliable("lyrics")
            )
            assertTrue(MetadataCompleteness.isComplete(trusted, ""))

            val oneDubious = trusted.copy(yearInfo = FieldInfo("guess", 0.3, FieldStatus.NEEDS_REVIEW))
            assertFalse(MetadataCompleteness.isComplete(oneDubious, ""))

            val manual = oneDubious.copy(isManuallyEdited = true)
            assertTrue(MetadataCompleteness.isComplete(manual, ""))
        } finally {
            cover.delete()
        }
    }

    @Test
    fun releaseTypeFollowsWinningAlbum() {
        val existing = TrackMeta(
            title = "Midnight Rain", artist = "Nova",
            album = "Studio Album", releaseType = ReleaseType.ALBUM,
            albumInfo = reliable("catalog", 0.9),
            titleInfo = reliable("tags"), artistInfo = reliable("tags")
        )
        val proposed = TrackMeta(
            title = "Midnight Rain", artist = "Nova",
            album = "", releaseType = ReleaseType.UNKNOWN,
            albumInfo = FieldInfo.unknown(),
            titleInfo = reliable("tags"), artistInfo = reliable("tags")
        )
        val kept = MetadataFieldMerger.merge(existing, proposed)
        assertEquals("Studio Album", kept.album)
        assertEquals(ReleaseType.ALBUM, kept.releaseType)

        val newSingle = proposed.copy(
            album = "New Single", releaseType = ReleaseType.SINGLE,
            albumInfo = reliable("catalog", 0.95)
        )
        val changed = MetadataFieldMerger.merge(existing, newSingle)
        assertEquals("New Single", changed.album)
        assertEquals(ReleaseType.SINGLE, changed.releaseType)
    }
}
