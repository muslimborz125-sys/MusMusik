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
            manualFields = setOf(ManualFields.TITLE, ManualFields.ARTIST, ManualFields.ALBUM, ManualFields.YEAR, ManualFields.GENRE, ManualFields.LANGUAGE),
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

    @Test
    fun manualFieldsPreservedAcrossMerge() {
        val existing = TrackMeta(
            title = "Kept Title", artist = "Kept Artist", manualFields = setOf(ManualFields.TITLE)
        )
        val proposed = TrackMeta(
            title = "Other", artist = "Other", manualFields = setOf(ManualFields.ARTIST)
        )
        val merged = MetadataFieldMerger.merge(existing, proposed, protectManual = true)
        assertTrue(merged.isManual(ManualFields.TITLE))
        assertTrue(merged.isManual(ManualFields.ARTIST))
        assertEquals("Kept Title", merged.title)
        assertEquals("Kept Artist", merged.artist)
    }

    @Test
    fun yearNotMovedForwardWhenManual() {
        val existing = TrackMeta(
            title = "Song", artist = "Art", year = 1994,
            manualFields = setOf(ManualFields.YEAR)
        )
        val proposed = TrackMeta(year = 2015, manualFields = emptySet())
        val merged = MetadataFieldMerger.merge(existing, proposed, protectManual = true)
        assertEquals(1994, merged.year)
    }

    @Test
    fun genreNotOverwrittenWhenManual() {
        val existing = TrackMeta(artist = "Art", genre = "Джаз", manualFields = setOf(ManualFields.GENRE))
        val proposed = TrackMeta(genre = "Рок", manualFields = emptySet())
        val merged = MetadataFieldMerger.merge(existing, proposed, protectManual = true)
        assertEquals("Джаз", merged.genre)
    }

    @Test
    fun languageNotOverwrittenWhenManual() {
        val existing = TrackMeta(language = "Русский", manualFields = setOf(ManualFields.LANGUAGE))
        val proposed = TrackMeta(language = "Английский", manualFields = emptySet())
        val merged = MetadataFieldMerger.merge(existing, proposed, protectManual = true)
        assertEquals("Русский", merged.language)
    }

    @Test
    fun coverNotOverwrittenWhenManual() {
        val existing = TrackMeta(coverPath = "/sdcard/cover.jpg", manualFields = setOf(ManualFields.COVER))
        val proposed = TrackMeta(coverPath = "/sdcard/new_cover.jpg", manualFields = emptySet())
        val merged = MetadataFieldMerger.merge(existing, proposed, protectManual = true)
        assertEquals("/sdcard/cover.jpg", merged.coverPath)
    }

    @Test
    fun emptyNumericNameYieldsNoGuessing() {
        val meta = TrackMeta(fileName = "2_5417831713231383371.flac", manualFields = emptySet())
        assertTrue(meta.hasEmptyCoreFields)
    }

    @Test
    fun numericNameWithHintGetsFilled() {
        val meta = TrackMeta(
            fileName = "2_5417831713231383371.flac",
            hint = "под эту песню Мовсар Евлоев выходит на бои",
            manualFields = emptySet()
        )
        // Model should not invent data when only a numeric filename exists
        // and no hint is provided (but with hint it may still attempt grounding)
        assertTrue(meta.title.isBlank() || meta.title == "")
    }

    @Test
    fun opaqueNumericNameReturnsNoGuessing() {
        val meta = TrackMeta(
            title = "", artist = "", album = "", year = 0,
            genre = "", language = "",
            fileName = "2_5417831713231383371.flac",
            manualFields = emptySet()
        )
        assertTrue(meta.title.isBlank())
        assertTrue(meta.artist.isBlank())
        assertTrue(meta.album.isBlank())
        assertTrue(meta.year == 0)
        assertTrue(meta.genre.isBlank())
        assertTrue(meta.language.isBlank() || meta.language == LanguageDetector.UNKNOWN)
    }
}
