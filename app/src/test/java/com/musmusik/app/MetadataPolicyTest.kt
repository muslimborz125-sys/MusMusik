package com.musmusik.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MetadataPolicyTest {

    private fun cand(
        title: String,
        artist: String = "Nova",
        album: String = "Album",
        year: Int = 0,
        durationMs: Long = 200_000L,
        source: String = "itunes",
        genre: String = "",
        genres: List<String> = emptyList(),
        releaseType: String = "",
        secondaryTypes: List<String> = emptyList(),
        trackCount: Int = 0,
        originalYear: Int = 0,
        editionYear: Int = 0,
        releaseGroupId: String = "",
        popularity: Int = 0
    ) = Candidate(
        title = title,
        artist = artist,
        album = album,
        year = year,
        genre = genre,
        genres = genres,
        durationMs = durationMs,
        source = source,
        releaseType = releaseType,
        secondaryTypes = secondaryTypes,
        trackCount = trackCount,
        originalYear = originalYear,
        editionYear = editionYear,
        releaseGroupId = releaseGroupId,
        popularity = popularity
    )

    @Test
    fun studioQueryRejectsRemixLiveAndWrongArtist() {
        val studio = cand("Midnight Rain")
        val remix = cand("Midnight Rain (DJ Alpha Remix)", album = "Remixes", source = "deezer")
        val live = cand("Midnight Rain (Live)", album = "Live at Hall", releaseType = "live", source = "musicbrainz")
        val otherArtist = cand("Midnight Rain", artist = "Different Band")
        val ranked = MetadataPolicy.rankCandidates("Midnight Rain", "Nova", 200_000L,
            listOf(remix, live, otherArtist, studio))
        val best = MetadataPolicy.findBestCandidate("Midnight Rain", "Nova", 200_000L,
            listOf(remix, live, otherArtist, studio))
        assertNotNull(best)
        assertEquals("itunes", best!!.candidate.source)
        val remixRow = ranked.first { it.candidate.source == "deezer" }
        val liveRow = ranked.first { it.candidate.source == "musicbrainz" }
        val otherRow = ranked.first { it.candidate.artist == "Different Band" }
        assertFalse(remixRow.acceptable)
        assertFalse(liveRow.acceptable)
        assertFalse(otherRow.acceptable)
    }

    @Test
    fun catalogAlbumDoesNotBreakTitleMatching() {
        // Regression: album used to be appended to the version-profile base
        // title, rejecting every catalog candidate with a real album.
        val ranked = MetadataPolicy.rankCandidates("Midnight Rain", "Nova", 200_000L,
            listOf(cand("Midnight Rain", album = "Completely Different Album Name")))
        assertEquals(1, ranked.size)
        assertTrue(ranked[0].acceptable)
        assertTrue(ranked[0].titleScore > 0.99)
    }

    @Test
    fun versionSpecificQueryPicksMatchingVariant() {
        val slowed = cand("Midnight Rain (Slowed + Reverb)", album = "Single", releaseType = "single")
        val original = cand("Midnight Rain")
        val best = MetadataPolicy.findBestCandidate("Midnight Rain (Slowed + Reverb)", "Nova", 200_000L,
            listOf(original, slowed))
        assertEquals("Midnight Rain (Slowed + Reverb)", best?.candidate?.title)

        val studio = MetadataPolicy.findBestCandidate("Midnight Rain", "Nova", 200_000L,
            listOf(original, slowed))
        assertEquals("Midnight Rain", studio?.candidate?.title)
    }

    @Test
    fun differentRemixersAreNotConfused() {
        val alpha = cand("Midnight Rain (Alpha Remix)", album = "Single")
        val beta = cand("Midnight Rain (Beta Remix)", album = "Single", source = "deezer")
        val best = MetadataPolicy.findBestCandidate("Midnight Rain (Alpha Remix)", "Nova", 200_000L,
            listOf(beta, alpha))
        assertEquals("Midnight Rain (Alpha Remix)", best?.candidate?.title)
        val betaRow = MetadataPolicy.rankCandidates("Midnight Rain (Alpha Remix)", "Nova", 200_000L,
            listOf(beta)).first()
        assertFalse(betaRow.acceptable)
    }

    @Test
    fun durationMismatchRejects() {
        val ranked = MetadataPolicy.rankCandidates("Midnight Rain", "Nova", 60_000L,
            listOf(cand("Midnight Rain", durationMs = 240_000L)))
        assertFalse(ranked.first().acceptable)
    }

    @Test
    fun albumIsNeverSynthesizedFromTrackTitle() {
        val res = MetadataPolicy.resolveAlbum("Midnight Rain", "", "", emptyList())
        assertEquals("", res.album)
        assertEquals(ReleaseType.UNKNOWN, res.releaseType)
        assertEquals(FieldStatus.UNKNOWN, res.status)

        val syntheticNative = MetadataPolicy.resolveAlbum("Midnight Rain", "", "Midnight Rain", emptyList())
        assertEquals("", syntheticNative.album)
        assertEquals("rejected_title_as_album", syntheticNative.note)
    }

    @Test
    fun catalogConfirmedTitleReleaseIsAllowedAndTyped() {
        val rankedSingle = MetadataPolicy.rankCandidates("Midnight Rain", "Nova", 200_000L,
            listOf(cand("Midnight Rain", album = "Midnight Rain", releaseType = "single", trackCount = 1)))
        val single = MetadataPolicy.resolveAlbum("Midnight Rain", "", "", rankedSingle)
        assertEquals("Midnight Rain", single.album)
        assertEquals(ReleaseType.SINGLE, single.releaseType)
        assertEquals("catalog_confirmed_single_release", single.note)

        val rankedAlbum = MetadataPolicy.rankCandidates("Midnight Rain", "Nova", 200_000L,
            listOf(cand("Midnight Rain", album = "Midnight Rain", releaseType = "album", trackCount = 10)))
        val album = MetadataPolicy.resolveAlbum("Midnight Rain", "", "", rankedAlbum)
        assertEquals("Midnight Rain", album.album)
        assertEquals(ReleaseType.ALBUM, album.releaseType)
        assertEquals("catalog_confirmed_album_release", album.note)
    }

    @Test
    fun realCatalogAlbumPreferredOverTitleNamedSingle() {
        val single = cand("Midnight Rain", album = "Midnight Rain", source = "itunes", releaseType = "single", trackCount = 1)
        val real = cand("Midnight Rain", album = "Real Album", source = "deezer", releaseType = "album", trackCount = 12)
        val ranked = MetadataPolicy.rankCandidates("Midnight Rain", "Nova", 200_000L, listOf(single, real))
        val res = MetadataPolicy.resolveAlbum("Midnight Rain", "", "", ranked)
        assertEquals("Real Album", res.album)
        assertEquals(ReleaseType.ALBUM, res.releaseType)
        assertEquals(FieldStatus.HIGH, res.status)
    }

    @Test
    fun rejectedCandidateNeverProvidesAlbumOrGenre() {
        val wrong = cand("Midnight Rain", artist = "Someone Else", album = "Unrelated Album", genre = "Rock")
        val ranked = MetadataPolicy.rankCandidates("Midnight Rain", "Nova", 200_000L, listOf(wrong))
        assertFalse(ranked.first().acceptable)
        val album = MetadataPolicy.resolveAlbum("Midnight Rain", "", "", ranked)
        assertEquals("", album.album)
        val genre = MetadataPolicy.resolveGenres("", ranked)
        assertEquals(FieldStatus.UNKNOWN, genre.status)
        assertEquals("", genre.primary)
    }

    @Test
    fun nativeRealAlbumAndReleaseTypes() {
        val native = MetadataPolicy.resolveAlbum("Midnight Rain", "/Music/Artist/Album/01.mp3", "Native Album", emptyList())
        assertEquals("Native Album", native.album)
        assertEquals(FieldStatus.HIGH, native.status)
        assertEquals(ReleaseType.ALBUM, native.releaseType)

        assertEquals(ReleaseType.EP, MetadataPolicy.classifyReleaseType(cand("Midnight Rain", album = "My EP", releaseType = "ep")))
        assertEquals(ReleaseType.COMPILATION, MetadataPolicy.classifyReleaseType(cand("Midnight Rain", album = "Greatest Hits")))
        assertEquals(ReleaseType.LIVE, MetadataPolicy.classifyReleaseType(cand("Midnight Rain", album = "Live at Hall", releaseType = "live")))
        assertEquals(ReleaseType.SOUNDTRACK, MetadataPolicy.classifyReleaseType(cand("Midnight Rain", album = "Original Motion Picture Soundtrack")))
        assertEquals(ReleaseType.REMIX, MetadataPolicy.classifyReleaseType(cand("Midnight Rain", album = "Remixes", releaseType = "remix")))
        assertEquals(ReleaseType.SINGLE, MetadataPolicy.classifyReleaseType(cand("Midnight Rain", album = "Midnight Rain", trackCount = 1)))
    }

    @Test
    fun originalYearPreferredOverReissueEdition() {
        val mb = cand(
            "Midnight Rain", album = "Album", year = 2015, releaseType = "album", trackCount = 10,
            originalYear = 1999, editionYear = 2015, source = "musicbrainz"
        )
        val res = MetadataPolicy.resolveYear(
            "Midnight Rain", "Nova", "", explicitYear = 0, nativeYear = 0,
            best = mb, accepted = listOf(mb)
        )
        assertEquals(1999, res.year)
        assertEquals(1999, res.originalYear)
        assertEquals(2015, res.editionYear)
        assertEquals("release_group_original", res.source)
        assertTrue(res.confidence >= 0.88)
        assertTrue(res.status == FieldStatus.HIGH || res.status == FieldStatus.CONFIRMED)
    }

    @Test
    fun nativeReissueYearDoesNotOverrideCatalogOriginal() {
        val mb = cand(
            "Midnight Rain", year = 2015, originalYear = 1999, editionYear = 2015, source = "musicbrainz"
        )
        val res = MetadataPolicy.resolveYear(
            "Midnight Rain", "Nova", "", explicitYear = 0, nativeYear = 2015,
            best = mb, accepted = listOf(mb)
        )
        assertEquals(1999, res.year)
        assertEquals(1999, res.originalYear)
        assertEquals(2015, res.editionYear)
    }

    @Test
    fun explicitTitleYearIsEditionOnly() {
        val mb = cand("Midnight Rain", year = 2015, originalYear = 1975, editionYear = 2015, source = "musicbrainz")
        val res = MetadataPolicy.resolveYear(
            "Midnight Rain", "Nova", "", explicitYear = 2015, nativeYear = 0,
            best = mb, accepted = listOf(mb)
        )
        assertEquals(1975, res.year)
        assertEquals(2015, res.editionYear)
    }

    @Test
    fun editionOnlyCatalogYearIsMarkedNeedsReview() {
        val it = cand("Midnight Rain", year = 2012, editionYear = 2012, source = "itunes")
        val res = MetadataPolicy.resolveYear(
            "Midnight Rain", "Nova", "", explicitYear = 0, nativeYear = 0,
            best = it, accepted = listOf(it)
        )
        assertEquals(2012, res.year)
        assertEquals(0, res.originalYear)
        assertEquals(2012, res.editionYear)
        assertEquals("catalog_edition", res.source)
        assertEquals(FieldStatus.NEEDS_REVIEW, res.status)
    }

    @Test
    fun nativeTagYearPreservedWhenNoCatalogYear() {
        val res = MetadataPolicy.resolveYear(
            "Midnight Rain", "Nova", "", explicitYear = 0, nativeYear = 2005,
            best = null, accepted = emptyList()
        )
        assertEquals(2005, res.year)
        assertEquals("tags", res.source)
        assertEquals(FieldStatus.HIGH, res.status)
    }

    @Test
    fun liveVersionDoesNotBorrowStudioYear() {
        val studio = cand("Midnight Rain", album = "Album", releaseType = "album", originalYear = 1990, editionYear = 1990, year = 1990, source = "musicbrainz")
        val live = cand("Midnight Rain (Live)", album = "Live at Hall", releaseType = "live", originalYear = 2020, editionYear = 2020, year = 2020, source = "musicbrainz")
        val res = MetadataPolicy.resolveYear(
            "Midnight Rain (Live)", "Nova", "", explicitYear = 0, nativeYear = 0,
            best = live, accepted = listOf(studio, live)
        )
        assertEquals(2020, res.year)
        assertEquals(2020, res.originalYear)
    }

    @Test
    fun nonMatchingBestCandidateCannotLeakYear() {
        val studio = cand("Midnight Rain", album = "Album", releaseType = "album", originalYear = 1990, editionYear = 1990, year = 1990, source = "musicbrainz")
        val res = MetadataPolicy.resolveYear(
            "Midnight Rain (Live)", "Nova", "", explicitYear = 0, nativeYear = 0,
            best = studio, accepted = emptyList()
        )
        assertEquals(0, res.year)
        assertEquals(FieldStatus.UNKNOWN, res.status)
    }

    @Test
    fun genreVotingRequiresAcceptedSourcesAndKeepsUnknownUnknown() {
        val unknown = MetadataPolicy.resolveGenres("", emptyList())
        assertEquals(FieldStatus.UNKNOWN, unknown.status)
        assertEquals("", unknown.primary)

        val jazzTagOnly = MetadataPolicy.resolveGenres("Jazz", emptyList())
        assertEquals(FieldStatus.UNKNOWN, jazzTagOnly.status)

        val rock1 = cand("Midnight Rain", source = "itunes", genre = "Rock", durationMs = 200_000L)
        val rock2 = cand("Midnight Rain", source = "deezer", genre = "rock", durationMs = 202_000L)
        val diverse = cand("Midnight Rain", source = "musicbrainz", genres = listOf("Indie Rock", "Dance Pop"), durationMs = 201_000L)
        val ranked = MetadataPolicy.rankCandidates("Midnight Rain", "Nova", 200_000L, listOf(rock1, rock2, diverse))
        val res = MetadataPolicy.resolveGenres("", ranked)
        assertEquals(GenreNormalizer.ROCK, res.primary)
        assertTrue(res.genres.contains(GenreNormalizer.ROCK))
        assertTrue(res.genres.size >= 2)
        assertEquals(FieldStatus.CONFIRMED, res.status)
        assertEquals("multiple_sources", res.source)
    }
}
