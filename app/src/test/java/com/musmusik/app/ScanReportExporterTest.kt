package com.musmusik.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanReportExporterTest {

    @Test
    fun formatsCompactPipeSeparatedLineWithSourceAndStatus() {
        val meta = TrackMeta(
            title = "Song",
            artist = "Artist",
            album = "Album",
            year = 2020,
            genre = "Pop",
            language = "Английский",
            genres = listOf("Pop", "Rock"),
            languages = listOf("Английский", "Русский"),
            titleInfo = FieldInfo("tags", 0.8, FieldStatus.HIGH),
            artistInfo = FieldInfo("tags", 0.8, FieldStatus.HIGH),
            albumInfo = FieldInfo.unknown(),
            yearInfo = FieldInfo("tags", 0.78, FieldStatus.HIGH),
            genreInfo = FieldInfo("tags", 0.72, FieldStatus.HIGH),
            languageInfo = FieldInfo("lyrics", 0.9, FieldStatus.CONFIRMED)
        )
        val line = ScanReportExporter.formatLine("Song.mp3", 185_000L, meta)
        assertEquals(
            "Song.mp3 | 3:05 | Song [tags, high] | Artist [tags, high] | Album [—, unknown] | " +
                "2020 [tags, high] | Pop, Rock [tags, high] | Английский, Русский [lyrics, confirmed]",
            line
        )
        assertEquals("—", ScanReportExporter.formatDuration(0L))
        assertEquals("1:01:01", ScanReportExporter.formatDuration(3_661_000L))
        assertTrue(ScanReportExporter.sanitize(" A | B\nC ").contains("A / B C"))
    }

    @Test
    fun unprocessedTracksRenderUnknownPlaceholders() {
        assertEquals(
            "New Track.mp3 | 3:05 | — [—, unknown] | — [—, unknown] | — [—, unknown] | " +
                "— [—, unknown] | — [—, unknown] | — [—, unknown]",
            ScanReportExporter.formatEntry("New Track.mp3", 185_000L, null)
        )
    }
}
