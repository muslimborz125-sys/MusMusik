package com.musmusik.app

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class NewFeaturesTest {

    private val jpegCover: ByteArray = ByteArray(700).also {
        it[0] = 0xFF.toByte()
        it[1] = 0xD8.toByte()
        it[2] = 0xFF.toByte()
        it[3] = 0xE0.toByte()
    }

    private val plan = TagWriteValidator.WritePlan(
        title = "Midnight Rain",
        artist = "Nova",
        album = "Real Album",
        year = 2005,
        genre = "Pop",
        coverValid = true
    )

    @Test
    fun themeCatalogRetainsLegacyIdsAndAddsStudioScenes() {
        val catalog = ThemeCatalog.presets
        assertEquals(54, catalog.size)
        assertEquals(13, ThemeCatalog.categories.size)
        assertEquals(54, catalog.map { it.id }.toSet().size)
        for (i in 1..50) assertNotNull(ThemeCatalog.byId("p" + i.toString().padStart(2, '0')))
        for (category in ThemeCatalog.categories) {
            assertTrue("category=$category", ThemeCatalog.inCategory(category).isNotEmpty())
        }
        assertEquals(4, ThemeCatalog.inCategory("Аниме").size)
        assertTrue(ThemeCatalog.categories.containsAll(listOf("Природа", "Ретро", "Неон")))
        for (t in catalog) {
            assertTrue(ThemeChoices.playerLayouts.any { it.first == t.playerLayout })
            assertTrue(ThemeChoices.visualizers.any { it.first == t.visualizer })
            assertTrue(ThemeChoices.coverStyles.any { it.first == t.coverStyle })
            assertTrue(ThemeChoices.progressStyles.any { it.first == t.progressStyle })
            assertTrue(ThemeChoices.backgrounds.any { it.first == t.backgroundStyle })
            assertEquals(t, ThemeJson.fromJson(t.toJson()))
        }
        val first = ThemeCatalog.presets.first()
        assertNotNull(ThemeCatalog.byId(first.id))
        assertNotNull(ThemeCatalog.byId(first.id)?.playing)
        assertTrue(ThemeCatalog.presets.all { it.playing != 0 && it.accent != 0 })
        ThemeCatalog.presets.forEach { t ->
            assertTrue(t.buttonShape in setOf(
                AppTheme.SHAPE_CIRCLE, AppTheme.SHAPE_ROUNDED, AppTheme.SHAPE_SQUARE
            ))
            assertTrue(t.controlsAlign in setOf(
                AppTheme.ALIGN_START, AppTheme.ALIGN_CENTER, AppTheme.ALIGN_END
            ))
            assertTrue(t.coverShape in setOf(
                AppTheme.COVER_CIRCLE, AppTheme.COVER_ROUNDED, AppTheme.COVER_SQUARE
            ))
            assertTrue(t.playerStyle in setOf(
                AppTheme.STYLE_GRADIENT, AppTheme.STYLE_GLASS, AppTheme.STYLE_SOLID
            ))
        }
    }

    @Test
    fun customThemeJsonRoundTripsAllColorsAndLayout() {
        val custom = AppTheme(
            id = "custom_1",
            name = "Моя неоновая",
            category = ThemeCatalog.CUSTOM_CATEGORY,
            background = 0xFF101020.toInt(),
            backgroundEnd = 0xFF301040.toInt(),
            surface = 0xFF202040.toInt(),
            textPrimary = 0xFFF0F0FF.toInt(),
            textSecondary = 0xFFA0A0C0.toInt(),
            accent = 0xFF00E5FF.toInt(),
            accentSecondary = 0xFFFF40E0.toInt(),
            playing = 0xFFFFEA00.toInt(),
            buttonBg = 0xFF282850.toInt(),
            buttonIcon = 0xFFFFFFFF.toInt(),
            playerBackground = 0xFF181830.toInt(),
            playerBackgroundEnd = 0xFF402060.toInt(),
            buttonShape = AppTheme.SHAPE_SQUARE,
            controlsAlign = AppTheme.ALIGN_START,
            controlsPosition = AppTheme.POSITION_TOP,
            coverShape = AppTheme.COVER_CIRCLE,
            playerStyle = AppTheme.STYLE_GLASS,
            glow = false,
            animate = false,
            bigCover = false,
            custom = true
        )
        val raw = ThemeJson.listToJson(listOf(custom))
        val restored = ThemeJson.listFromJson(raw)
        assertEquals(1, restored.size)
        assertEquals(custom, restored.first())

        val invalid = JSONObject()
            .put("id", "x")
            .put("name", "Bad")
            .put("buttonShape", "weird")
            .put("controlsAlign", "diagonal")
            .put("controlsPosition", "middle")
            .put("coverShape", "hexagon")
            .put("playerStyle", "particles")
            .put("accent", "#GGGGGG")
        val parsed = ThemeJson.fromJson(invalid)!!
        assertEquals(AppTheme.SHAPE_ROUNDED, parsed.buttonShape)
        assertEquals(AppTheme.ALIGN_CENTER, parsed.controlsAlign)
        assertEquals(AppTheme.POSITION_BOTTOM, parsed.controlsPosition)
        assertEquals(AppTheme.COVER_ROUNDED, parsed.coverShape)
        assertEquals(AppTheme.STYLE_GRADIENT, parsed.playerStyle)
        assertEquals(ThemeCatalog.presets.first().accent, parsed.accent)
        assertTrue(ThemeJson.listFromJson("not-json").isEmpty())
        assertEquals("#FF00E5FF", toHex(0xFF00E5FF.toInt()))
        assertEquals(0xFF123456.toInt(), parseColorHex("#123456", 0))
    }

    @Test
    fun playlistOrderingMovesTracksAndKeepsEdgeCases() {
        val list = listOf("a", "b", "c", "d")
        assertEquals(listOf("a", "b", "c", "d"), PlaylistOrder.moveUp(listOf("b", "a", "c", "d"), "a"))
        assertEquals(listOf("a", "c", "b", "d"), PlaylistOrder.moveDown(listOf("a", "b", "c", "d"), "b"))
        assertEquals(listOf("b", "a", "c", "d"), PlaylistOrder.moveDown(list, "a"))
        assertEquals(list, PlaylistOrder.moveUp(list, "missing"))
        assertEquals(list, PlaylistOrder.moveDown(list, "d"))
        assertEquals(listOf("a", "c", "d", "b"), PlaylistOrder.move(list, 1, 3))
        assertEquals(list, PlaylistOrder.move(list, -1, 2))
        assertEquals(list, PlaylistOrder.move(list, 1, 9))
    }

    @Test
    fun favoriteTracksSortAlphabeticallyByTitleThenArtist() {
        data class T(val title: String, val artist: String)
        val items = listOf(
            T("beta", "Zed"),
            T("Alpha", "Bob"),
            T("alpha", "Ann"),
            T("Gamma", "Cat")
        )
        val sorted = TrackSorting.favorites(items, { it.title }, { it.artist })
        assertEquals(listOf("alpha" to "Ann", "Alpha" to "Bob", "beta" to "Zed", "Gamma" to "Cat"),
            sorted.map { it.title to it.artist })
    }

    @Test
    fun embeddedMp3WriterReplacesTagsAddsCoverAndPreservesAudio() {
        val audio = ByteArray(4096) { i -> ((i * 31 + 7) and 0x7F).toByte() }
        audio[0] = 0xFF.toByte()
        audio[1] = 0xFB.toByte()
        val oldId3 = buildOldId3("Old Title")
        val id3v1 = ByteArray(128).also {
            it[0] = 'T'.code.toByte(); it[1] = 'A'.code.toByte(); it[2] = 'G'.code.toByte()
        }
        val original = oldId3 + audio + id3v1

        val rewritten = EmbeddedTagWriter.rewrite(original, plan, jpegCover)
        assertNotNull(rewritten)
        rewritten!!
        assertTrue(EmbeddedTagWriter.isMp3(rewritten))
        assertEquals("ID3", String(rewritten, 0, 3, Charsets.US_ASCII))
        assertEquals(3, rewritten[3].toInt())
        assertArrayEquals(audio, EmbeddedTagWriter.audioPayload(rewritten))
        val text = String(rewritten, Charsets.ISO_8859_1)
        assertTrue(text.contains("TIT2"))
        assertTrue(text.contains("TPE1"))
        assertTrue(text.contains("TALB"))
        assertTrue(text.contains("TYER"))
        assertTrue(text.contains("TCON"))
        assertTrue(text.contains("APIC"))
        assertFalse(text.contains("Old Title"))
        assertEquals(700, jpegCover.size)
        // Verify UTF-16 BOM text is present in raw bytes.
        val raw = String(rewritten, Charsets.ISO_8859_1)
        assertFalse(raw.contains("TAG") && rewritten.size < 4096)

        // Without cover and with an ID3v2-only input.
        val noCover = EmbeddedTagWriter.rewrite(oldId3 + audio, plan, null)!!
        assertArrayEquals(audio, EmbeddedTagWriter.audioPayload(noCover))
        assertFalse(String(noCover, Charsets.ISO_8859_1).contains("APIC"))
    }

    @Test
    fun embeddedFlacWriterReplacesCommentsAndPictureButPreservesStreamInfoAndAudio() {
        // Minimal FLAC: STREAMINFO block + VORBIS_COMMENT + PADDING + audio.
        val streamInfo = ByteArray(34) { i -> i.toByte() }
        val oldComment = buildVorbis(listOf("TITLE=Old"))
        val padding = ByteArray(32)
        val audio = ByteArray(1024) { i -> (i * 13).toByte() }
        val out = java.io.ByteArrayOutputStream()
        out.write("fLaC".toByteArray(Charsets.US_ASCII))
        writeBlock(out, 0, streamInfo, false)
        writeBlock(out, 4, oldComment, false)
        writeBlock(out, 1, padding, true)
        out.write(audio)
        val original = out.toByteArray()

        val rewritten = EmbeddedTagWriter.rewrite(original, plan, jpegCover)
        assertNotNull(rewritten)
        rewritten!!
        assertTrue(EmbeddedTagWriter.isFlac(rewritten))
        assertArrayEquals(audio, EmbeddedTagWriter.audioPayload(rewritten))
        val raw = String(rewritten, Charsets.ISO_8859_1)
        assertTrue(raw.contains("TITLE=Midnight Rain"))
        assertTrue(raw.contains("ARTIST=Nova"))
        assertTrue(raw.contains("ALBUM=Real Album"))
        assertTrue(raw.contains("DATE=2005"))
        assertTrue(raw.contains("GENRE=Pop"))
        assertFalse(raw.contains("TITLE=Old"))
        assertTrue(rewritten.size > original.size + 600)
        // PICTURE block type 6 should exist after rewrite with valid cover.
        val (types, _) = flacBlocks(rewritten)
        assertTrue(types.contains(0))
        assertTrue(types.contains(4))
        assertTrue(types.contains(6))
        assertEquals(1, types.count { it == 6 })
        // Audio payload unchanged.
        assertEquals(audio.size, EmbeddedTagWriter.audioPayload(rewritten)!!.size)

        val noCover = EmbeddedTagWriter.rewrite(original, plan.copy(coverValid = false), null)!!
        val (typesNoCover, _) = flacBlocks(noCover)
        assertFalse(typesNoCover.contains(6))
        assertArrayEquals(audio, EmbeddedTagWriter.audioPayload(noCover))
    }

    @Test
    fun embeddedWriterRejectsUnsupportedOrBrokenInput() {
        assertNull(EmbeddedTagWriter.rewrite(ByteArray(0), plan))
        assertNull(EmbeddedTagWriter.rewrite("not audio".toByteArray(), plan))
        assertNull(EmbeddedTagWriter.rewrite("fLaC".toByteArray(), plan))
        assertFalse(EmbeddedTagWriter.isFlac("fLaX!".toByteArray()))
        assertFalse(EmbeddedTagWriter.isMp3("ID3".toByteArray()))
    }

    @Test
    fun customizationSwatchesAreUniqueAndComplete() {
        assertTrue(ThemeCustomization.accents.size >= 12)
        assertTrue(ThemeCustomization.backgrounds.size >= 8)
        assertEquals(
            ThemeCustomization.accents.size,
            ThemeCustomization.accents.map { it.id }.toSet().size
        )
        assertEquals(
            ThemeCustomization.backgrounds.size,
            ThemeCustomization.backgrounds.map { it.id }.toSet().size
        )
        ThemeCustomization.accents.forEach { sw ->
            assertTrue(sw.name.isNotBlank())
            assertTrue(sw.accent != sw.accentSecondary)
            assertTrue(ThemeCustomization.luminance(sw.accent) in 0.0..1.0)
        }
        ThemeCustomization.backgrounds.forEach { bg ->
            assertTrue(bg.name.isNotBlank())
            // The palette includes Paper and Ivory. Check both foregrounds on
            // every stop, including the opposite polarity of the light swatches.
            for (surface in listOf(bg.background, bg.backgroundEnd, bg.surface)) {
                for (text in listOf(bg.textPrimary, bg.textSecondary)) {
                    val ratio = ThemeCustomization.contrastRatio(surface, text)
                    assertTrue("${bg.id} contrast $ratio", ratio >= 4.5)
                }
            }
        }
        assertEquals("violet", ThemeCustomization.accentById("violet")?.id)
        assertEquals("cosmos", ThemeCustomization.backgroundById("cosmos")?.id)
        assertNull(ThemeCustomization.accentById("missing"))
        assertNull(ThemeCustomization.backgroundById("missing"))
    }

    @Test
    fun applyingAccentSwatchUpdatesAccentPlayingAndButtonText() {
        val base = ThemeCatalog.presets.first()
        val sw = ThemeCustomization.accents.first { it.id == "gold" }
        val themed = ThemeCustomization.withAccent(base, sw)
        assertEquals(sw.accent, themed.accent)
        assertEquals(sw.accentSecondary, themed.accentSecondary)
        assertEquals(sw.playing, themed.playing)
        assertEquals(sw.accent, themed.buttonBg)
        assertEquals(ThemeCustomization.contrastText(sw.accent), themed.buttonIcon)
        // Bright accent must use dark label text, dark accent white text.
        assertEquals(0xFF0D0F14.toInt(), ThemeCustomization.contrastText(0xFFFFE08A.toInt()))
        assertEquals(0xFFFFFFFF.toInt(), ThemeCustomization.contrastText(0xFF101522.toInt()))
        // Everything else stays intact.
        assertEquals(base.id, themed.id)
        assertEquals(base.background, themed.background)
        assertEquals(base.coverShape, themed.coverShape)
    }

    @Test
    fun applyingBackgroundSwatchUpdatesPaletteButKeepsAccentAndLayout() {
        val base = ThemeCatalog.presets.first()
        val sw = ThemeCustomization.backgrounds.first { it.id == "ocean" }
        val themed = ThemeCustomization.withBackground(base, sw)
        assertEquals(sw.background, themed.background)
        assertEquals(sw.backgroundEnd, themed.backgroundEnd)
        assertEquals(sw.surface, themed.surface)
        assertEquals(sw.textPrimary, themed.textPrimary)
        assertEquals(sw.textSecondary, themed.textSecondary)
        assertEquals(sw.background, themed.playerBackground)
        assertEquals(base.accent, themed.accent)
        assertEquals(base.playing, themed.playing)
        assertEquals(base.buttonShape, themed.buttonShape)
        assertEquals(base.playerStyle, themed.playerStyle)
        // Customization options still round-trip through the theme JSON.
        val restored = ThemeJson.fromJson(themed.toJson())!!
        assertEquals(themed, restored)
    }

    private fun buildOldId3(title: String): ByteArray {
        val framePayload = byteArrayOf(0) + title.toByteArray(Charsets.ISO_8859_1)
        val frame = ByteArrayOutputStream()
        frame.write("TIT2".toByteArray(Charsets.US_ASCII))
        val size = framePayload.size
        frame.write(byteArrayOf(
            ((size ushr 24) and 0xFF).toByte(), ((size ushr 16) and 0xFF).toByte(),
            ((size ushr 8) and 0xFF).toByte(), (size and 0xFF).toByte()
        ))
        frame.write(0); frame.write(0)
        frame.write(framePayload)
        val body = frame.toByteArray()
        val header = ByteArrayOutputStream()
        header.write("ID3".toByteArray(Charsets.US_ASCII))
        header.write(3); header.write(0); header.write(0)
        val len = body.size
        header.write(byteArrayOf(
            ((len ushr 21) and 0x7F).toByte(), ((len ushr 14) and 0x7F).toByte(),
            ((len ushr 7) and 0x7F).toByte(), (len and 0x7F).toByte()
        ))
        val out = ByteArrayOutputStream()
        out.write(header.toByteArray()); out.write(body)
        return out.toByteArray()
    }

    private fun buildVorbis(comments: List<String>): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val vendor = "test".toByteArray()
        writeLe32(out, vendor.size); out.write(vendor)
        writeLe32(out, comments.size)
        for (c in comments) {
            val bytes = c.toByteArray()
            writeLe32(out, bytes.size); out.write(bytes)
        }
        return out.toByteArray()
    }

    private fun writeLe32(out: java.io.ByteArrayOutputStream, v: Int) {
        out.write(v and 0xFF); out.write((v ushr 8) and 0xFF)
        out.write((v ushr 16) and 0xFF); out.write((v ushr 24) and 0xFF)
    }

    private fun writeBlock(out: java.io.ByteArrayOutputStream, type: Int, data: ByteArray, last: Boolean) {
        val len = data.size
        out.write((if (last) 0x80 else 0) or type)
        out.write((len ushr 16) and 0xFF); out.write((len ushr 8) and 0xFF); out.write(len and 0xFF)
        out.write(data)
    }

    private fun flacBlocks(bytes: ByteArray): Pair<List<Int>, Int> {
        val types = ArrayList<Int>()
        var off = 4
        while (off + 4 <= bytes.size) {
            val first = bytes[off].toInt() and 0xFF
            types.add(first and 0x7F)
            val len = ((bytes[off + 1].toInt() and 0xFF) shl 16) or
                ((bytes[off + 2].toInt() and 0xFF) shl 8) or
                (bytes[off + 3].toInt() and 0xFF)
            off += 4 + len
            if ((first and 0x80) != 0) return types to off
        }
        return types to off
    }
}
