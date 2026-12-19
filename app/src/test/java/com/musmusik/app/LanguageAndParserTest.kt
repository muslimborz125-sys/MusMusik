package com.musmusik.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageAndParserTest {

    @Test
    fun artistOriginIsNeverLanguageEvidence() {
        // Cyrillic title must win over any artist spelling/origin.
        assertEquals("Русский", LanguageDetector.detect("Снег", "Foreign Artist", "Foreign Album", "Pop"))
        val guess = LanguageDetector.detectWithConfidence("Снег", "Foreign Artist", "Foreign Album", "Pop")
        assertEquals("Русский", guess.language)
        assertTrue(guess.confidence <= 0.82)
        @Suppress("DEPRECATION")
        val needsOrigin = LanguageDetector.needsArtistOrigin("Снег", "Foreign Artist")
        assertFalse(needsOrigin)
    }

    @Test
    fun scriptTitleIsHighConfidenceNotConfirmed() {
        val korean = LanguageDetector.detectWithConfidence("사랑", null, null, null)
        assertEquals("Корейский", korean.language)
        assertEquals("title_script", korean.method)
        assertTrue(korean.confidence in 0.30..0.82)
        assertEquals("Украинский", LanguageDetector.detect("Ніч і день", null, null, null))
        assertEquals("Сербский", LanguageDetector.detect("Ево љубави", null, null, null))
    }

    @Test
    fun instrumentalNeverGetsRandomLanguage() {
        val guess = LanguageDetector.detectWithConfidence("Song (Instrumental)", "Artist", "OST", "Electronic")
        assertEquals(LanguageDetector.INSTRUMENTAL, guess.language)
        assertEquals("instrumental_marker", guess.method)
        assertTrue(guess.confidence <= 0.86)
        assertEquals(LanguageDetector.INSTRUMENTAL, LanguageDetector.detect("Караоке - Минусовка"))
    }

    @Test
    fun emptyTitleAndArtistGiveUnknownNotGuessedLanguage() {
        val guess = LanguageDetector.detectWithConfidence(null, "English Artist", "English Album", null)
        assertTrue(guess.language.isBlank() || guess.language == LanguageDetector.UNKNOWN)
        assertEquals(0.0, guess.confidence, 0.001)
    }

    @Test
    fun lyricsDetectionSupportsBilingualAndMultipleLanguages() {
        val mixed = LanguageDetector.detectFromLyricsDetailed(
            "Я люблю тебя, мой друг\nI love you tonight\nYou are my heart forever"
        )
        assertTrue(mixed.language == "Русский" || mixed.language == "Английский")
        assertTrue(mixed.alternatives.size >= 2)
        assertTrue(mixed.confidence > 0.5)

        val short = LanguageDetector.detectFromLyricsDetailed("la la")
        assertTrue(short.language.isBlank())
        assertEquals(0.0, short.confidence, 0.001)
    }

    @Test
    fun filenameParserExtractsArtistTitleWithoutFolderInference() {
        val parsed = FileNameParser.parse("01. Artist - Song (Live) [Official Video].mp3", "/music/Artist/Album/01.mp3")
        assertEquals("Song (Live)", parsed.first)
        assertEquals("Artist", parsed.second)

        val noDash = FileNameParser.parse("Song.mp3", "/storage/emulated/0/Music/Artist/Song.mp3")
        assertEquals("Song", noDash.first)
        assertEquals("", noDash.second)

        val cover = FileNameParser.parse("Believer (Romy Wave Cover).mp3", "")
        assertEquals("Believer", cover.first)
        assertEquals("Romy Wave", cover.second)

        // Leading bracketed release descriptor must not leak into the artist.
        val albumPrefix = FileNameParser.parse(
            "(Gangsta's Paradise) Coolio feat. L.V. - Gangsta's Paradise (feat. L.V.).mp3", ""
        )
        assertEquals("Gangsta's Paradise (feat. L.V.)", albumPrefix.first)
        assertEquals("Coolio feat. L.V.", albumPrefix.second)

        val albumPrefix2 = FileNameParser.parse(
            "(Fitz and The Tantrums) Fitz and The Tantrums - HandClap.mp3", ""
        )
        assertEquals("HandClap", albumPrefix2.first)
        assertEquals("Fitz and The Tantrums", albumPrefix2.second)

        val nestedPrefix = FileNameParser.parse(
            "(Ты меня ждешь [Лучшие песни]) Надежда Кадышева и Ансамбль Золотое Кольцо - Через реченьку мосток.mp3", ""
        )
        assertEquals("Через реченьку мосток", nestedPrefix.first)
        assertEquals("Надежда Кадышева и Ансамбль Золотое Кольцо", nestedPrefix.second)
    }

    @Test
    fun versionProfileHandlesParenthesesSquareAndCurlyBrackets() {
        val paren = MetadataPolicy.versionProfile("Song (Live)")
        assertEquals("song", paren.baseTitle)
        assertTrue(MetadataPolicy.FLAG_LIVE in paren.flags)

        val square = MetadataPolicy.versionProfile("Song [Remix]")
        assertEquals("song", square.baseTitle)
        assertTrue(MetadataPolicy.FLAG_REMIX in square.flags)

        val curly = MetadataPolicy.versionProfile("Song {Acoustic}")
        assertEquals("song", curly.baseTitle)
        assertTrue(MetadataPolicy.FLAG_ACOUSTIC in curly.flags)

        val mixed = MetadataPolicy.versionProfile("Song [Club Mix] {2020 Remaster}")
        assertEquals("song", mixed.baseTitle)
    }

    @Test
    fun explicitYearIgnoresRemasterNoise() {
        assertEquals(0, FileNameParser.extractExplicitYear("Song (2015 Remaster)", "Album"))
        assertEquals(1999, FileNameParser.extractExplicitYear("Song (1999)", "Album"))
        assertNotEquals(2015, FileNameParser.extractExplicitYear("Song (2015 Remaster)"))
    }

    @Test
    fun ingushMarkersAreDetectedAndSupported() {
        assertTrue(LanguageDetector.all.contains("Ингушский"))
        assertEquals("Ингушский", LanguageDetector.detect("Г1алг1ай к1анти (NEW 2014)", "Лема Нальгиева"))
        assertEquals("Ингушский", LanguageDetector.detect("ГIалгIайче", "ЛКН"))
        assertEquals("Ингушский", LanguageDetector.fromCode("inh"))
        assertTrue(LanguageDetector.isIngushText("ГIалгIайче"))
        assertFalse(LanguageDetector.isIngushText("Русский романс"))
    }

    @Test
    fun lyricAlternativesAreCappedToPrimaryLanguages() {
        val multilang = LanguageDetector.detectFromLyricsDetailed(
            "I love you tonight you are my heart forever\n" +
                "I want you baby stay with me tonight my love\n" +
                "El la noche te quiero mucho mi amor\n" +
                "Je t'aime toujours mon amour avec toi\n" +
                "Der die das und ich nicht mit ein eine Nacht"
        )
        assertTrue(multilang.alternatives.isNotEmpty())
        assertTrue(multilang.alternatives.size <= 2)
    }

    @Test
    fun embeddedTagPrefixAndDecorSymbolsAreCleaned() {
        val artistTag = FileNameParser.cleanTagValue("(Night at the Roxbury) Haddaway")
        assertEquals("Haddaway", artistTag.value)
        assertEquals("Night at the Roxbury", artistTag.albumHint)

        val plain = FileNameParser.cleanTagValue("►Alexandra Stan")
        assertEquals("Alexandra Stan", plain.value)
        assertEquals("Till I Collapse", FileNameParser.cleanTagValue("'Till I Collapse").value)
        assertEquals(
            "Night at the Roxbury",
            FileNameParser.leadingAlbumHint("(Night at the Roxbury) Haddaway - What Is Love.mp3")
        )

        val symbol = FileNameParser.parse("(Saxobeats) ►Alexandra Stan - Mr Sex of beat.mp3", "")
        assertEquals("Mr Sex of beat", symbol.first)
        assertEquals("Alexandra Stan", symbol.second)
    }

    @Test
    fun featuredArtistsNeverSwallowTrackTitles() {
        assertEquals(
            listOf("Ollane"),
            FileNameParser.featuredArtists("Эндшпиль feat. Ollane - Приятная")
        )
        assertEquals(
            listOf("L.V."),
            FileNameParser.featuredArtists("Coolio feat. L.V. - Gangsta's Paradise (feat. L.V.)")
        )
        assertEquals(
            listOf("Эндшпиль", "Ollane"),
            FileNameParser.splitArtists("Эндшпиль, Ollane, Ollane - Приятная")
        )
        assertEquals(
            listOf("Coolio", "L.V."),
            FileNameParser.splitArtists("Coolio, L.V., L.V. - Gangsta's Paradise (, L.V.)")
        )
    }

    @Test
    fun genreNormalizerIsDeterministicAndFiltersNoise() {
        assertEquals(GenreNormalizer.ROCK, GenreNormalizer.normalize("Classic Rock"))
        assertEquals(GenreNormalizer.ALTERNATIVE, GenreNormalizer.normalize("Indie Rock"))
        assertEquals(GenreNormalizer.ELECTRONIC, GenreNormalizer.normalize("synthwave"))
        assertEquals(GenreNormalizer.ALTERNATIVE, GenreNormalizer.normalize("Альтернатива"))
        assertEquals(GenreNormalizer.CLASSICAL, GenreNormalizer.normalize("Классическая"))
        assertEquals(GenreNormalizer.POP, GenreNormalizer.normalize("Латинская"))
        assertEquals(GenreNormalizer.POP, GenreNormalizer.normalize("Ретро"))
        assertEquals("", GenreNormalizer.normalize("seen live"))
        assertFalse(GenreNormalizer.isReal(GenreNormalizer.normalize("favorites")))
        assertTrue(GenreNormalizer.isReal("Jazz"))
    }
}
