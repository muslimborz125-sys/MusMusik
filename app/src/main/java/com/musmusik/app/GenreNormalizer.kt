package com.musmusik.app

/**
 * Single clean Russian genre dictionary. Genres are split into clear,
 * non-overlapping sections so electronic, alternative/indie and pop tracks are
 * no longer all dumped into "Рок".
 */
object GenreNormalizer {

    const val POP = "Поп"
    const val ROCK = "Рок"
    const val ALTERNATIVE = "Альтернатива и инди"
    const val RAP = "Рэп и хип-хоп"
    const val ELECTRONIC = "Электроника"
    const val RNB = "R&B / Соул"
    const val SOUNDTRACK = "Саундтреки"
    const val CHANSON_FOLK = "Шансон и фолк"
    const val JAZZ = "Джаз"
    const val CLASSICAL = "Классика"
    const val OTHER = "Другое"

    // Legacy aliases kept so older code/cached libraries keep compiling.
    const val INDIE = ALTERNATIVE
    const val DANCE = ELECTRONIC
    const val PHONK = RAP
    const val METAL = ROCK
    const val PUNK = ROCK
    const val CHANSON = CHANSON_FOLK
    const val FOLK = CHANSON_FOLK
    const val REGGAE = RNB
    const val LATIN = POP
    const val BLUES = RNB

    val all: List<String> = listOf(
        ROCK,
        ALTERNATIVE,
        POP,
        RAP,
        ELECTRONIC,
        RNB,
        SOUNDTRACK,
        CHANSON_FOLK,
        JAZZ,
        CLASSICAL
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

    private val yearTagRegex = safeRegex("^(?:19|20)\\d{2}s?$")

    fun isNoiseTag(raw: String): Boolean {
        val g = raw.trim().lowercase()
        if (g.isBlank()) return true
        // Do not drop standalone soundtrack markers: they are a real category now.
        if (g == "soundtrack" || g == "soundtracks" || g == "ost" ||
            g == "original soundtrack"
        ) return false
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
        "dance pop" to POP, "dance-pop" to POP, "electropop" to POP,
        "electro-pop" to POP, "k-pop" to POP, "j-pop" to POP,
        "rock" to ROCK, "рок" to ROCK, "classic rock" to ROCK,
        "hard rock" to ROCK, "alternative" to ALTERNATIVE,
        "alternative rock" to ALTERNATIVE, "alt rock" to ALTERNATIVE,
        "indie" to ALTERNATIVE, "indie rock" to ALTERNATIVE,
        "indie pop" to ALTERNATIVE, "synthpop" to ALTERNATIVE,
        "synth-pop" to ALTERNATIVE, "new wave" to ALTERNATIVE,
        "darkwave" to ALTERNATIVE, "dark wave" to ALTERNATIVE,
        "metal" to ROCK, "heavy metal" to ROCK, "метал" to ROCK,
        "punk" to ROCK, "punk rock" to ROCK, "панк" to ROCK,
        "hip-hop" to RAP, "hip hop" to RAP,
        "hip-hop/rap" to RAP, "hip hop/rap" to RAP,
        "rap" to RAP, "рэп" to RAP,
        "dance" to ELECTRONIC, "dance music" to ELECTRONIC,
        "electronic" to ELECTRONIC, "electronica" to ELECTRONIC,
        "house" to ELECTRONIC, "techno" to ELECTRONIC,
        "phonk" to RAP, "drift phonk" to RAP, "фонк" to RAP,
        "r&b" to RNB, "r&b/soul" to RNB, "r & b" to RNB, "soul" to RNB,
        "classical" to CLASSICAL, "классика" to CLASSICAL,
        "chanson" to CHANSON_FOLK, "шансон" to CHANSON_FOLK,
        "folk" to CHANSON_FOLK, "фолк" to CHANSON_FOLK,
        "jazz" to JAZZ, "джаз" to JAZZ,
        "reggae" to RNB, "регги" to RNB,
        "blues" to RNB, "блюз" to RNB,
        "soundtrack" to SOUNDTRACK, "soundtracks" to SOUNDTRACK,
        "original soundtrack" to SOUNDTRACK, "ost" to SOUNDTRACK,
        "саундтрек" to SOUNDTRACK, "саундтреки" to SOUNDTRACK,
        "другое" to OTHER, "other" to OTHER,
        "неизвестный жанр" to OTHER
    )

    fun normalize(raw: String): String {
        val g = raw.trim().lowercase()
        if (g.isBlank()) return ""
        if (isNoiseTag(g)) return ""
        exact[g]?.let { return it }

        // Specific sub-genres must be checked before their parent genre.
        if (g.contains("phonk") || g.contains("фонк")) return RAP
        if (g.contains("alternative") || g.contains("альтернатив") ||
            g.contains("indie") || g.contains("инди") ||
            g.contains("synthpop") || g.contains("synth-pop") ||
            g.contains("new wave") || g.contains("new-wave") ||
            g.contains("darkwave") || g.contains("dark wave") ||
            g.contains("shoegaze") || g.contains("dream pop") ||
            g.contains("gothic rock") || g.contains("post-punk") ||
            g.contains("post punk")
        ) return ALTERNATIVE
        if (g.contains("r&b") || g.contains("r & b") || g.contains("rnb") ||
            g.contains("soul") || g.contains("funk") || g.contains("соул") ||
            g.contains("blues") || g.contains("блюз") ||
            g.contains("reggae") || g.contains("ska") || g.contains("регги")
        ) return RNB
        if (g.contains("hip-hop") || g.contains("hip hop") || g.contains("rap") ||
            g.contains("trap") || g.contains("drill") || g.contains("grime") ||
            g.contains("рэп") || g.contains("хип-хоп") || g.contains("хип хоп")
        ) return RAP
        if (g.contains("soundtrack") || g.contains("cinematic") ||
            Regex("\\bost\\b").containsMatchIn(g) || g.contains("score") ||
            g.contains("саундтрек") || g.contains("киномузык")
        ) return SOUNDTRACK
        if (g.contains("jazz") || g.contains("джаз") || g.contains("bebop") ||
            g.contains("swing") || g.contains("bossa nova")
        ) return JAZZ
        if (g.contains("classical") || g.contains("opera") || g.contains("symphon") ||
            g.contains("orchestra") || g.contains("классик") || g.contains("классич") ||
            g.contains("опера")
        ) return CLASSICAL
        if (g.contains("chanson") || g.contains("шансон") || g.contains("folk") ||
            g.contains("country") || g.contains("bluegrass") ||
            g.contains("фолк") || g.contains("кантри") || g.contains("эстрад")
        ) return CHANSON_FOLK
        if (g.contains("metal") || g.contains("метал") || g.contains("punk") ||
            g.contains("панк") || g.contains("grunge") ||
            g.contains("rock") || g.contains("рок")
        ) return ROCK
        if (g.contains("pop") || g.contains("поп") || g.contains("шлягер") ||
            g.contains("latin") || g.contains("латин") || g.contains("ретро")
        ) return POP
        if (g.contains("electronic") || g.contains("electronica") ||
            g.contains("house") || g.contains("techno") || g.contains("trance") ||
            g.contains("dubstep") || g.contains("ambient") || g.contains("synth") ||
            g.contains("electro") || g.contains("drum and bass") || g.contains("dnb") ||
            g.contains("idm") || g.contains("edm") || g.contains("club") ||
            g.contains("disco") || g.contains("танцев") || g.contains("электрон")
        ) return ELECTRONIC
        return OTHER
    }

    fun isReal(raw: String): Boolean {
        val n = normalize(raw)
        return n.isNotBlank() && n != OTHER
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
