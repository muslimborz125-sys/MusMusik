package com.musmusik.app

/**
 * Single clean Russian genre dictionary. Keeps all sections free of duplicate
 * genres written in different languages (Pop / Поп / Russian Pop etc.).
 *
 * The online genre resolver combines real track/artist tags from MusicBrainz,
 * Last.fm and Deezer album genres and votes them into this dictionary.
 */
object GenreNormalizer {

    const val POP = "Поп"
    const val ROCK = "Рок"
    const val RAP = "Рэп и хип-хоп"
    const val ELECTRONIC = "Электроника"
    const val DANCE = "Танцевальная музыка"
    const val PHONK = "Фонк"
    const val INDIE = "Инди"
    const val METAL = "Метал"
    const val PUNK = "Панк"
    const val RNB = "R&B / Соул"
    const val JAZZ = "Джаз"
    const val CHANSON = "Шансон"
    const val CLASSICAL = "Классика"

    // Legacy categories kept so old cached libraries keep working.
    const val REGGAE = "Регги"
    const val FOLK = "Фолк"
    const val LATIN = "Латина"
    const val BLUES = "Блюз"
    const val SOUNDTRACK = "Саундтрек"
    const val OTHER = "Другое"

    val all: List<String> = listOf(
        POP,
        ROCK,
        RAP,
        ELECTRONIC,
        DANCE,
        PHONK,
        INDIE,
        METAL,
        PUNK,
        RNB,
        JAZZ,
        CHANSON,
        CLASSICAL,
        REGGAE,
        FOLK,
        LATIN,
        BLUES,
        OTHER
    )

    private val noiseExact = setOf(
        "seen live", "seenlive", "favorites", "favourites", "favorite", "favourite",
        "my favorites", "my favourites", "favorite songs", "favourite songs",
        "russian", "english", "russia", "usa", "us", "uk", "british", "american",
        "soundtrack", "soundtracks", "ost", "original soundtrack",
        "awesome", "love", "loved", "best", "cool", "good", "great", "amazing",
        "music", "songs", "song", "album", "track", "spotify", "lastfm", "last.fm",
        "female vocalists", "male vocalists", "vocal", "vocals", "instrumental",
        "instrumental music", "russian music", "english music"
    )

    private val yearTagRegex = Regex("^(?:19|20)\\d{2}s?$")

    fun isNoiseTag(raw: String): Boolean {
        val g = raw.trim().lowercase()
        if (g.isBlank()) return true
        if (g in noiseExact) return true
        if (yearTagRegex.matches(g)) return true
        if (g.startsWith("seen live")) return true
        return false
    }

    fun label(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        val n = normalize(trimmed)
        if (n.isBlank()) return trimmed
        if (n == OTHER && !trimmed.equals("другое", true) &&
            !trimmed.equals("other", true) && !trimmed.equals("неизвестный жанр", true)
        ) {
            return trimmed
        }
        return n
    }

    private val exact = mapOf(
        "pop" to POP, "поп" to POP, "pop music" to POP,
        "rock" to ROCK, "рок" to ROCK, "alternative" to ROCK,
        "alternative rock" to ROCK, "indie rock" to ROCK,
        "metal" to METAL, "heavy metal" to METAL, "метал" to METAL,
        "punk" to PUNK, "punk rock" to PUNK, "панк" to PUNK,
        "hip-hop" to RAP, "hip hop" to RAP,
        "hip-hop/rap" to RAP, "hip hop/rap" to RAP,
        "rap" to RAP, "рэп" to RAP,
        "dance" to DANCE, "dance music" to DANCE, "dance-pop" to POP,
        "electronic" to ELECTRONIC, "electronica" to ELECTRONIC,
        "house" to ELECTRONIC, "techno" to ELECTRONIC,
        "phonk" to PHONK, "drift phonk" to PHONK, "фонк" to PHONK,
        "r&b" to RNB, "r&b/soul" to RNB, "r & b" to RNB, "soul" to RNB,
        "classical" to CLASSICAL, "классика" to CLASSICAL,
        "chanson" to CHANSON, "шансон" to CHANSON,
        "jazz" to JAZZ, "джаз" to JAZZ,
        "reggae" to REGGAE, "регги" to REGGAE,
        "folk" to FOLK, "фолк" to FOLK,
        "latin" to LATIN, "латина" to LATIN,
        "blues" to BLUES, "блюз" to BLUES,
        "indie" to INDIE, "инди" to INDIE,
        "другое" to OTHER, "other" to OTHER,
        "неизвестный жанр" to OTHER
    )

    fun normalize(raw: String): String {
        val g = raw.trim().lowercase()
        if (g.isBlank()) return ""
        if (isNoiseTag(g)) return ""
        exact[g]?.let { return it }

        // Specific sub-genres must be checked before their parent genre
        // (e.g. "pop punk" -> Панк, "indie rock" -> Инди, "metalcore" -> Метал).
        if (g.contains("phonk") || g.contains("фонк")) return PHONK
        if (g.contains("punk") || g.contains("панк")) return PUNK
        if (g.contains("metal") || g.contains("метал")) return METAL
        if (g.contains("indie") || g.contains("инди")) return INDIE
        if (g.contains("r&b") || g.contains("r & b") || g.contains("rnb") ||
            g.contains("soul") || g.contains("funk") || g.contains("соул")
        ) return RNB
        if (g.contains("hip-hop") || g.contains("hip hop") || g.contains("rap") ||
            g.contains("trap") || g.contains("drill") || g.contains("grime") ||
            g.contains("рэп") || g.contains("хип-хоп") || g.contains("хип хоп")
        ) return RAP
        if (g == "dance" || g == "dance music" || g.contains("танцев") ||
            g == "edm" || g == "club" || g == "disco" || g == "dancefloor"
        ) return DANCE
        if (g.contains("electronic") || g.contains("electronica") ||
            g.contains("house") || g.contains("techno") || g.contains("trance") ||
            g.contains("dubstep") || g.contains("ambient") || g.contains("synth") ||
            g.contains("electro") || g.contains("drum and bass") || g.contains("dnb") ||
            g.contains("idm") || g.contains("электрон")
        ) return ELECTRONIC
        if (g.contains("classical") || g.contains("opera") || g.contains("symphon") ||
            g.contains("orchestra") || g.contains("классик") || g.contains("опера")
        ) return CLASSICAL
        if (g.contains("chanson") || g.contains("шансон")) return CHANSON
        if (g.contains("jazz") || g.contains("джаз")) return JAZZ
        if (g.contains("reggae") || g.contains("ska") || g.contains("регги")) return REGGAE
        if (g.contains("latin") || g.contains("salsa") || g.contains("reggaeton") ||
            g.contains("bachata") || g.contains("mambo") || g.contains("латин")
        ) return LATIN
        if (g.contains("folk") || g.contains("country") || g.contains("bluegrass") ||
            g.contains("фолк") || g.contains("кантри")
        ) return FOLK
        if (g.contains("blues") || g.contains("блюз")) return BLUES
        if (g.contains("rock") || g.contains("grunge") || g.contains("alternative") ||
            g.contains("рок")
        ) return ROCK
        if (g.contains("pop") || g.contains("поп") || g.contains("шлягер")) return POP
        if (g.contains("soundtrack") || g.contains("score") ||
            Regex("\\bost\\b").containsMatchIn(g) || g.contains("саундтрек") ||
            g.contains("киномузык")
        ) return SOUNDTRACK
        return OTHER
    }

    fun isReal(raw: String): Boolean {
        val n = normalize(raw)
        return n.isNotBlank() && n != SOUNDTRACK && n != OTHER
    }

    fun firstReal(genres: Iterable<String>): String {
        for (g in genres) {
            if (isReal(g)) return normalize(g)
        }
        for (g in genres) {
            if (g.isNotBlank()) return normalize(g)
        }
        return ""
    }
}
