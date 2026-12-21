package com.musmusik.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiMetadataVerifierTest {

    private fun candidate(
        title: String = "Midnight Rain",
        artist: String = "Nova",
        album: String = "Real Album",
        year: Int = 2005,
        genre: String = "Рок",
        releaseType: String = "album"
    ) = AiMetadataVerifier.AiCandidate(
        title = title,
        artist = artist,
        album = album,
        year = year,
        genre = genre,
        durationMs = 200_000L,
        source = "itunes",
        releaseType = releaseType
    )

    private fun input(fileName: String = "Nova - Midnight Rain.mp3", candidates: List<AiMetadataVerifier.AiCandidate> = listOf(candidate())) =
        AiMetadataVerifier.AiTrackInput(
            fileName = fileName,
            title = "Midnight Rain",
            artist = "Nova",
            candidates = candidates,
            manualFields = emptySet()
        )

    @Test
    fun parseMalformedOrPartialResponses() {
        assertNull(AiMetadataVerifier.parseContentForTests("not json at all", 2))
        assertNull(AiMetadataVerifier.parseContentForTests("{\"results\":[]}", 2))
        assertNull(AiMetadataVerifier.parseContentForTests("{\"results\":[{\"index\":5,\"candidate\":-1}]}", 2))

        val partial = AiMetadataVerifier.parseContentForTests(
            "```json\n{\"results\":[{\"index\":0,\"candidate\":0,\"confidence\":\"high\",\"artist\":\"Artist\",\"title\":\"Midnight Rain\"}]}\n```",
            2
        )
        assertNotNull(partial)
        assertTrue(partial!!.containsKey(0))
        assertFalse(partial.containsKey(1))
    }

    @Test
    fun invalidCandidateIndexAndMissingTrackAreReportedNotSkipped() {
        val chunk = listOf(input(), input())
        val parsed = mapOf(
            0 to AiMetadataVerifier.AiTrackResult(candidateIndex = 0, confidence = "high"),
            1 to AiMetadataVerifier.AiTrackResult(candidateIndex = 4, confidence = "high")
        )
        val validation = AiMetadataVerifier.validateChunkResults(chunk, parsed)
        assertEquals(setOf(0), validation.accepted.keys)
        assertTrue(validation.error.contains("несуществующего"))

        val missing = AiMetadataVerifier.validateChunkResults(
            chunk,
            mapOf(0 to AiMetadataVerifier.AiTrackResult(candidateIndex = 0))
        )
        assertEquals(setOf(0), missing.accepted.keys)
        assertTrue(missing.error.contains("неполный"))

        val foreign = AiMetadataVerifier.validateChunkResults(
            chunk,
            mapOf(0 to AiMetadataVerifier.AiTrackResult(candidateIndex = 0),
                9 to AiMetadataVerifier.AiTrackResult(candidateIndex = 0))
        )
        assertTrue(foreign.error.contains("чужого"))
    }

    @Test
    fun aiFirstWithoutCandidatesAcceptsConfidentCorrectionButNotLowConfidence() {
        val meta = TrackMeta(title = "Midnight Rain", artist = "", album = "", manualFields = emptySet())
        val result = AiMetadataVerifier.AiTrackResult(
            artist = "Invented Artist",
            title = "Invented Title",
            album = "Invented Album",
            year = 1999,
            genre = "Рок",
            language = "Английский",
            genres = emptyList(),
            confidence = "high",
            candidateIndex = -1
        )
        // Empty candidates means AI-first mode: a high-confidence model draft
        // may correct unlocked non-empty tags (e.g. manual tag editor help).
        val applied = AiMetadataVerifier.applyResult(meta, result, "Midnight Rain.mp3", emptyList())
        assertEquals("Invented Title", applied.title)
        assertEquals("Invented Artist", applied.artist)
        assertEquals("Invented Album", applied.album)
        assertEquals(1999, applied.year)

        // Low-confidence replacements of already-valid real tags stay rejected.
        val low = AiMetadataVerifier.applyResult(
            meta.copy(title = "Another Song", artist = "Existing Band"),
            result.copy(confidence = "low"),
            "Another Song.mp3",
            emptyList()
        )
        assertEquals("Another Song", low.title)
        assertEquals("Existing Band", low.artist)
    }

    @Test
    fun groundedCandidateFillsFieldsWithPerFieldStatus() {
        val meta = TrackMeta(title = "Midnight Rain", artist = "", album = "", manualFields = emptySet())
        val result = AiMetadataVerifier.AiTrackResult(
            artist = "Nova",
            title = "Midnight Rain",
            album = "Real Album",
            year = 2005,
            genre = "Рок",
            language = "",
            genres = listOf("Рок"),
            confidence = "high",
            candidateIndex = 0
        )
        val applied = AiMetadataVerifier.applyResult(meta, result, "Nova - Midnight Rain.mp3", listOf(candidate()))
        assertEquals("Nova", applied.artist)
        assertEquals("Real Album", applied.album)
        assertEquals(2005, applied.year)
        assertEquals("Рок", applied.genre)
        assertEquals(ReleaseType.ALBUM, applied.releaseType)
        assertEquals(FieldStatus.HIGH, applied.artistInfo.status)
        assertEquals(FieldStatus.HIGH, applied.albumInfo.status)
    }

    @Test
    fun candidateForAnotherTrackIsRejectedEntirely() {
        val meta = TrackMeta(title = "Midnight Rain", artist = "Nova", album = "", manualFields = emptySet())
        val wrong = candidate(title = "Different Midnight Rain", artist = "Other Band")
        val result = AiMetadataVerifier.AiTrackResult(
            artist = "Other Band", title = "Different Midnight Rain", album = "Wrong Album",
            year = 2010, genre = "Рок", confidence = "high", candidateIndex = 0
        )
        assertEquals(meta, AiMetadataVerifier.applyResult(meta, result, "Nova - Midnight Rain.mp3", listOf(wrong)))
    }

    @Test
    fun outOfRangeCandidateIndexIsRejected() {
        val meta = TrackMeta(title = "Midnight Rain", artist = "Nova", manualFields = emptySet())
        val result = AiMetadataVerifier.AiTrackResult(
            artist = "Nova", title = "Midnight Rain", album = "Real Album",
            confidence = "high", candidateIndex = 3
        )
        assertEquals(meta, AiMetadataVerifier.applyResult(meta, result, "Nova - Midnight Rain.mp3", listOf(candidate())))
    }

    @Test
    fun manualEditProtectionAndNoYearMoveForward() {
        val manual = TrackMeta(title = "My Midnight Rain", artist = "My Artist", manualFields = setOf(ManualFields.TITLE, ManualFields.ARTIST), pipelineVersion = 0)
        val result = AiMetadataVerifier.AiTrackResult(
            artist = "Nova", title = "Midnight Rain", album = "Real Album",
            year = 2005, confidence = "high", candidateIndex = 0
        )
        val manualApplied = AiMetadataVerifier.applyResult(manual, result, "Nova - Midnight Rain.mp3", listOf(candidate()))
        // Hard manual locks are never overwritten.
        assertEquals("My Midnight Rain", manualApplied.title)
        assertEquals("My Artist", manualApplied.artist)
        // A candidate that does not match the manually corrected title/artist
        // cannot replace the locked metadata.
        assertEquals("", manualApplied.album)

        val meta = TrackMeta(
            title = "Midnight Rain", artist = "Nova", year = 1995,
            yearInfo = FieldInfo("catalog", 0.9, FieldStatus.HIGH),
            manualFields = emptySet()
        )
        val later = result.copy(year = 2015)
        val applied = AiMetadataVerifier.applyResult(
            meta, later, "Nova - Midnight Rain.mp3",
            listOf(candidate(year = 2015))
        )
        assertEquals(1995, applied.year)
        assertEquals("Real Album", applied.album)
    }

    @Test
    fun badApiResponseContentIsNotTrusted() {
        // A response with only a candidate index and no verification belongs to
        // the catalog fallback, but the index must still be valid.
        val parsed = AiMetadataVerifier.parseContentForTests(
            "{\"results\":[{\"index\":0,\"candidate\":9,\"confidence\":\"high\"}]}", 1
        )
        assertNotNull(parsed)
        val validation = AiMetadataVerifier.validateChunkResults(listOf(input()), parsed!!)
        assertTrue(validation.accepted.isEmpty())
        assertTrue(validation.error.isNotBlank())
    }

    @Test
    fun offlineRedactionDoesNotLeakSecretsInLogs() {
        val redacted = HttpClient.redactUrl(
            "https://api.acoustid.org/v2/lookup?client=secret123&fingerprint=abc&format=json"
        )
        assertFalse(redacted.contains("secret123"))
        assertFalse(redacted.contains("abc"))
        assertTrue(redacted.contains("client=***"))
    }
}
