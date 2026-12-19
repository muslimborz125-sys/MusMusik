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
