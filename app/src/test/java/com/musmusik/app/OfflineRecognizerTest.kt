package com.musmusik.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineRecognizerTest {

    @Test
    fun offlineRecognitionUsesTagsWithoutInventingAlbumOrLanguageConfirmation() {
        val local = TrackMeta(
            title = "Снег",
            artist = "Nova",
            album = "Снег", // synthetic title-as-album from a bad tagger
            year = 2012,
            genre = "Поп",
            source = "tags",
            titleInfo = FieldInfo("tags", 0.82, FieldStatus.HIGH, "embedded_tag"),
            artistInfo = FieldInfo("tags", 0.82, FieldStatus.HIGH, "embedded_tag"),
            albumInfo = FieldInfo("tags", 0.76, FieldStatus.HIGH, "embedded_tag"),
            yearInfo = FieldInfo("tags", 0.75, FieldStatus.HIGH, "embedded_tag"),
            genreInfo = FieldInfo("tags", 0.72, FieldStatus.HIGH, "embedded_tag")
        )
        val track = ScanTrack(
            uri = "file:///music/Nova/-/01.mp3",
            path = "/storage/emulated/0/Music/Nova/01.mp3",
            displayName = "Nova - Снег.mp3",
            tagTitle = "Снег",
            tagArtist = "Nova",
            tagAlbum = "Снег",
            tagYear = 2012,
            tagGenre = "Поп",
            duration = 190_000L,
            localMeta = local
        )
        val meta = MetadataRecognizer.recognizeOffline(track)
        assertNotNull(meta)
        meta!!
        assertEquals("Снег", meta.title)
        assertEquals("Nova", meta.artist)
        // The track title must not be copied into album even when a broken
        // embedded tag contains it.
        assertEquals("", meta.album)
        assertEquals(FieldStatus.UNKNOWN, meta.albumInfo.status)
        assertEquals(ReleaseType.UNKNOWN, meta.releaseType)
        assertEquals(2012, meta.year)
        assertEquals(2012, meta.editionYear)
        assertEquals(0, meta.originalYear)
        assertEquals("Поп", meta.genre)
        assertEquals("Русский", meta.language)
        assertEquals(FieldStatus.HIGH, meta.languageInfo.status)
        assertFalse(meta.needsRetry)
    }

    @Test
    fun offlineFilenameFallbackParsesArtistAndNeverFillsUnknownCatalog() {
        val track = ScanTrack(
            uri = "file:///music/missing-tags.mp3",
            path = "/storage/emulated/0/Music/missing-tags.mp3",
            displayName = "(Old Days) Эндшпиль - Малиновый рассвет.mp3",
            tagTitle = "",
            tagArtist = "",
            tagAlbum = "",
            tagYear = 0,
            tagGenre = "",
            duration = 200_000L,
            localMeta = null
        )
        val meta = MetadataRecognizer.recognizeOffline(track)
        assertNotNull(meta)
        meta!!
        assertEquals("Малиновый рассвет", meta.title)
        assertEquals("Эндшпиль", meta.artist)
        assertEquals("", meta.album)
        assertEquals(0, meta.year)
        assertEquals("", meta.genre)
        assertEquals("Русский", meta.language)
        assertEquals(FieldStatus.NEEDS_REVIEW, meta.titleInfo.status)
        assertEquals(FieldStatus.NEEDS_REVIEW, meta.artistInfo.status)
        assertTrue(meta.languageInfo.status == FieldStatus.HIGH)
    }

    @Test
    fun offlineUnknownJunkFileDoesNotInventMetadata() {
        val track = ScanTrack(
            uri = "file:///music/1234567890.mp3",
            path = "/storage/emulated/0/Music/1234567890.mp3",
            displayName = "1234567890.mp3",
            tagTitle = "",
            tagArtist = "",
            tagAlbum = "",
            tagYear = 0,
            tagGenre = "",
            duration = 100_000L,
            localMeta = null
        )
        val meta = MetadataRecognizer.recognizeOffline(track)
        assertEquals(null, meta)
    }
}
