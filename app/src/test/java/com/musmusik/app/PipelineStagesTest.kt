package com.musmusik.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

class PipelineStagesTest {

    @Test
    fun tagCleanerRemovesBitrateOfficialNoiseAndSites() {
        assertEquals(
            "Midnight Rain",
            TagCleaner.cleanField("  Midnight Rain [320kbps] (Official Audio) https://vk.com/example  ")
        )
        assertEquals(
            "Nova",
            TagCleaner.cleanField("Nova [FLAC] (Official Video) t.me/channel")
        )
        assertEquals(
            "Album Name",
            TagCleaner.cleanField("Album Name 256 kbps")
        )
        val cleaned = TagCleaner.clean(
            TagCleaner.RawInput(
                title = "Nova - Midnight Rain [320kbps] (Official Audio)",
                displayName = "Nova - Midnight Rain [320kbps] (Official Audio).mp3",
                path = "/storage/emulated/0/Music/Nova - Midnight Rain.mp3",
                durationMs = 200_000L
            )
        )
        assertEquals("Midnight Rain", cleaned.title)
        assertEquals("Nova", cleaned.artist)
        assertTrue(cleaned.searchTitle.isNotBlank())
    }

    @Test
    fun releaseSelectorPrefersTypeThenOfficialThenEarliestAlbum() {
        fun r(id: String, type: String, status: String, date: String, sec: List<String> = emptyList()) =
            ReleaseSelector.ReleaseInfo(
                id = id, title = id, status = status, date = date,
                primaryType = type, secondaryTypes = sec, firstReleaseDate = date
            )

        val earliestOfficialAlbum = r("album2005", "Album", "Official", "2005-05-01")
        val laterAlbum = r("album2007", "Album", "Official", "2007-01-01")
        val bootlegAlbum = r("albumBootleg", "Album", "Bootleg", "2001-01-01")
        val ep = r("ep", "EP", "Official", "2003-01-01")
        val single = r("single", "Single", "Official", "2002-01-01")
        val compilation = r("comp", "Album", "Official", "2000-01-01", listOf("Compilation"))
        val live = r("live", "Album", "Official", "1999-01-01", listOf("Live"))

        assertEquals(
            "album2005",
            ReleaseSelector.selectBest(listOf(live, compilation, single, ep, laterAlbum, earliestOfficialAlbum, bootlegAlbum))?.id
        )
        assertEquals("ep", ReleaseSelector.selectBest(listOf(live, compilation, single, ep))?.id)
        assertEquals("single", ReleaseSelector.selectBest(listOf(live, compilation, single))?.id)
        assertEquals("comp", ReleaseSelector.selectBest(listOf(live, compilation))?.id)
        assertEquals("live", ReleaseSelector.selectBest(listOf(live))?.id)
        // Official wins within the same release type even if a bootleg is earlier.
        assertEquals(
            "album2005",
            ReleaseSelector.selectBest(listOf(bootlegAlbum, earliestOfficialAlbum))?.id
        )
    }

    @Test
    fun catalogParsingSelectsOfficialEarliestAlbumAndReleaseId() {
        val releases = JSONArray()
            .put(releaseJson("rel-single", "Single", "Official", "2018-01-01", "rg-single"))
            .put(releaseJson("rel-album-2007", "Album", "Official", "2007-03-01", "rg-album"))
            .put(releaseJson("rel-comp", "Album", "Official", "2004-01-01", "rg-comp", listOf("Compilation")))
            .put(releaseJson("rel-album-2005", "Album", "Official", "2005-05-01", "rg-album"))
        val rec = JSONObject()
            .put("id", "rec-1")
            .put("title", "Midnight Rain")
            .put("length", 200_000)
            .put("artists", JSONArray().put(JSONObject().put("name", "Nova")))
            .put("releasegroups", JSONArray().put(JSONObject().put("id", "rg-album").put("title", "Real Album")))
            .put("releases", releases)
        val root = JSONObject()
            .put("status", "ok")
            .put("results", JSONArray().put(
                JSONObject().put("score", 0.95).put("recordings", JSONArray().put(rec))
            ))
        val hit = CatalogParsing.parseAcoustId(root).single()
        assertEquals("rec-1", hit.candidate.mbid)
        assertEquals("rel-album-2005", hit.candidate.releaseId)
        assertEquals("rg-album", hit.candidate.releaseGroupId)
        assertEquals(2005, hit.candidate.originalYear)
        assertEquals(2005, hit.candidate.editionYear)
        assertEquals("album", hit.candidate.releaseType)
        assertEquals("Real Album", hit.candidate.album)

        val mbRec = JSONObject()
            .put("id", "rec-1")
            .put("title", "Midnight Rain")
            .put("length", 200_000)
            .put("artist-credit", JSONArray().put(JSONObject().put("name", "Nova")))
            .put("releases", releases)
        val candidate = CatalogParsing.parseMusicBrainzRecording(mbRec, "Real Album", "Nova")
        assertNotNull(candidate)
        assertEquals("rel-album-2005", candidate!!.releaseId)
        assertEquals("rg-album", candidate.releaseGroupId)
        assertEquals(2005, candidate.originalYear)

        // AcoustID release-groups use "type" instead of MusicBrainz's "primary-type".
        val typeOnlyRelease = JSONObject()
            .put("id", "rel-type-only")
            .put("title", "Type Album")
            .put("status", "Official")
            .put("date", "2010-01-01")
            .put("release-group", JSONObject()
                .put("id", "rg-type")
                .put("title", "Type Album")
                .put("type", "Album")
                .put("first-release-date", "2010-01-01"))
        val typeOnlyRec = JSONObject()
            .put("id", "rec-2")
            .put("title", "Midnight Rain")
            .put("length", 200_000)
            .put("artist-credit", JSONArray().put(JSONObject().put("name", "Nova")))
            .put("releases", JSONArray().put(typeOnlyRelease))
        val typeOnlyCandidate = CatalogParsing.parseMusicBrainzRecording(typeOnlyRec, "", "Nova")
        assertNotNull(typeOnlyCandidate)
        assertEquals("rel-type-only", typeOnlyCandidate!!.releaseId)
        assertEquals("rg-type", typeOnlyCandidate.releaseGroupId)
        assertEquals("album", typeOnlyCandidate.releaseType)
    }

    private fun releaseJson(
        id: String,
        primary: String,
        status: String,
        date: String,
        rgId: String,
        secondary: List<String> = emptyList()
    ): JSONObject = JSONObject()
        .put("id", id)
        .put("title", "Real Album")
        .put("status", status)
        .put("date", date)
        .put("release-group", JSONObject()
            .put("id", rgId)
            .put("primary-type", primary)
            .put("first-release-date", date)
            .put("secondary-types", JSONArray(secondary)))

    @Test
    fun fallbackSearchUsesThreeSecondWindowAndFuzzyNames() {
        val inWindow = Candidate(
            title = "Midnight Rain", artist = "Nova", album = "Real Album",
            durationMs = 202_500L, source = "itunes", releaseType = "album"
        )
        val outsideWindow = Candidate(
            title = "Midnight Rain", artist = "Nova", album = "Real Album",
            durationMs = 203_500L, source = "itunes", releaseType = "album"
        )
        assertTrue(
            FallbackSearch.isAcceptable("Midnight Rain", "Nova", 200_000L, inWindow)
        )
        assertFalse(
            FallbackSearch.isAcceptable("Midnight Rain", "Nova", 200_000L, outsideWindow)
        )
        val best = FallbackSearch.selectBest(
            "Midnight Rain [320kbps] (Official Audio) (Remastered)",
            "Nova",
            200_000L,
            listOf(outsideWindow, inWindow),
            "Real Album"
        )
        assertEquals(inWindow, best)
    }

    @Test
    fun audioAnalyzerFindsTempoEnergyAndKeyOnSyntheticAudio() {
        val sampleRate = 11025
        val seconds = 12
        val pcm = ShortArray(sampleRate * seconds)
        // 120 BPM = one decaying 1 kHz burst every 0.5 s, plus a quiet A-major pad.
        for (i in pcm.indices) {
            val t = i.toDouble() / sampleRate
            val beatPhase = t % 0.5
            val burst = if (beatPhase < 0.05) {
                18000.0 * exp(-beatPhase * 55.0) *
                    sin(2.0 * PI * 1000.0 * t)
            } else 0.0
            val pad = 1800.0 * (
                sin(2.0 * PI * 220.0 * t) +
                    sin(2.0 * PI * 277.18 * t) +
                    sin(2.0 * PI * 329.63 * t)
                ) / 3.0
            pcm[i] = (burst + pad).toInt().coerceIn(-32768, 32767).toShort()
        }
        val analysis = AudioAnalyzer.analyze(pcm, sampleRate)
        assertNotNull(analysis)
        analysis!!
        assertTrue("bpm=${analysis.bpm}", analysis.bpm in 110..130)
        assertTrue("energy=${analysis.energy}", analysis.energy in 0.35..0.65)
        assertEquals("medium", AudioAnalyzer.energyLabel(analysis.energy))
        assertTrue("key=${analysis.musicalKey}", analysis.musicalKey.isNotBlank())
        assertTrue(analysis.keyConfidence in 0.0..1.0)
        assertTrue(AudioAnalyzer.isHighEnergy(0.8))
        assertTrue(AudioAnalyzer.isLowEnergy(0.2))
    }

    @Test
    fun safeTagWriteValidatesFieldsAndCoverBytes() {
        val reliable = FieldInfo("test", 0.95, FieldStatus.CONFIRMED, "test")
        val meta = TrackMeta(
            title = "  Midnight Rain [320kbps]  ",
            artist = "Nova",
            album = "Real Album",
            year = 2005,
            genre = "Поп",
            titleInfo = reliable, artistInfo = reliable, albumInfo = reliable,
            yearInfo = reliable, genreInfo = reliable
        )
        val plan = TagWriteValidator.plan(meta, "/nonexistent")
        assertEquals("Midnight Rain", plan.title)
        assertEquals(2005, plan.year)
        assertTrue(plan.genre != null)
        assertFalse(plan.coverValid)
        assertFalse(plan.isEmpty)

        val bad = TrackMeta(title = "   ", artist = "<unknown>", year = 12)
        val badPlan = TagWriteValidator.plan(bad)
        assertTrue(badPlan.isEmpty)

        val jpeg = ByteArray(600)
        jpeg[0] = 0xFF.toByte(); jpeg[1] = 0xD8.toByte()
        assertTrue(TagWriteValidator.isValidImage(jpeg))
        assertFalse(TagWriteValidator.isValidImage(ByteArray(600)))

        val dir = File(System.getProperty("java.io.tmpdir"), "musmusik-test-${System.nanoTime()}")
        val target = File(dir, "cover.img")
        assertTrue(SafeFileWriter.writeAtomic(target, jpeg) { TagWriteValidator.isValidImage(it) })
        assertTrue(target.exists())
        assertFalse(SafeFileWriter.writeAtomic(target, ByteArray(600)) { TagWriteValidator.isValidImage(it) })
        assertEquals(600, target.length())
        val coverMeta = TrackMeta(
            title = "Song", artist = "Art", album = "Album",
            coverPath = target.absolutePath,
            titleInfo = reliable, artistInfo = reliable, albumInfo = reliable
        )
        assertTrue(TagWriteValidator.plan(coverMeta).coverValid)
        target.delete(); dir.delete()
    }

    @Test
    fun smartPlaylistsUseStoredEnergyBpm() {
        val workout = TrackMeta(title = "Fast", bpm = 128, energy = 0.8, audioAnalyzedAt = 1L)
        val calm = TrackMeta(title = "Calm", bpm = 75, energy = 0.2, audioAnalyzedAt = 1L)
        assertTrue(SmartPlaylists.isEnergetic(workout))
        assertTrue(SmartPlaylists.isWorkout(workout))
        assertFalse(SmartPlaylists.isEnergetic(calm))
        assertTrue(SmartPlaylists.isCalm(calm))
        val map = mapOf("a" to workout, "b" to calm)
        assertEquals(listOf("a"), SmartPlaylists.energeticUris(listOf("a", "b")) { map[it] })
        assertEquals(listOf("b"), SmartPlaylists.calmUris(listOf("a", "b")) { map[it] })
        assertNull(FallbackSearch.selectBest("", "", 1000L, listOf()))
    }
}
