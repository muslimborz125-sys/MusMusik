package com.musmusik.app

/**
 * Single clean Russian genre dictionary. Keeps all sections free of duplicate
 * genres written in different languages (Pop / Поп / Russian Pop etc.).
 */
object GenreNormalizer {

    const val SOUNDTRACK = "Саундтрек"
    const val OTHER = "Другое"

    val all: List<String> = listOf(
        "Поп",
        "Рок",
        "Рэп и хип-хоп",
        "Электроника",
        "R&B / Соул",
        "Классика",
        "Шансон",
        "Джаз",
        "Регги",
        "Фолк",
        "Латина",
        "Блюз",
        "Инди",
        SOUNDTRACK,
        OTHER
    )

    fun label(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        val n = normalize(trimmed)
        if (n == OTHER && !trimmed.equals("другое", true) &&
            !trimmed.equals("other", true) && !trimmed.equals("неизвестный жанр", true)
        ) {
            return trimmed
        }
        return n
    }

    private val exact = mapOf(
        "pop" to "Поп", "поп" to "Поп", "pop music" to "Поп",
        "rock" to "Рок", "рок" to "Рок", "alternative" to "Рок",
        "alternative rock" to "Рок", "indie rock" to "Рок",
        "metal" to "Рок", "heavy metal" to "Рок",
        "hip-hop" to "Рэп и хип-хоп", "hip hop" to "Рэп и хип-хоп",
        "hip-hop/rap" to "Рэп и хип-хоп", "hip hop/rap" to "Рэп и хип-хоп",
        "rap" to "Рэп и хип-хоп", "рэп" to "Рэп и хип-хоп",
        "dance" to "Электроника", "electronic" to "Электроника",
        "electronica" to "Электроника", "house" to "Электроника",
        "phonk" to "Электроника", "techno" to "Электроника",
        "r&b" to "R&B / Соул", "r&b/soul" to "R&B / Соул",
        "r & b" to "R&B / Соул", "soul" to "R&B / Соул",
        "classical" to "Классика", "классика" to "Классика",
        "chanson" to "Шансон", "шансон" to "Шансон",
        "jazz" to "Джаз", "джаз" to "Джаз",
        "reggae" to "Регги", "регги" to "Регги",
        "folk" to "Фолк", "фолк" to "Фолк",
        "latin" to "Латина", "латина" to "Латина",
        "blues" to "Блюз", "блюз" to "Блюз",
        "indie" to "Инди", "инди" to "Инди",
        "soundtrack" to SOUNDTRACK, "original score" to SOUNDTRACK,
        "score" to SOUNDTRACK, "саундтрек" to SOUNDTRACK,
        "другое" to OTHER, "other" to OTHER,
        "неизвестный жанр" to OTHER
    )

    fun normalize(raw: String): String {
        val g = raw.trim().lowercase()
        if (g.isBlank()) return ""
        exact[g]?.let { return it }
        if (g.contains("r&b") || g.contains("r & b") || g.contains("rnb") ||
            g.contains("soul") || g.contains("funk") || g.contains("соул")
        ) return "R&B / Соул"
        if (g.contains("hip-hop") || g.contains("hip hop") || g.contains("rap") ||
            g.contains("trap") || g.contains("drill") || g.contains("grime") ||
            g.contains("рэп") || g.contains("хип-хоп") || g.contains("хип хоп")
        ) return "Рэп и хип-хоп"
        if (g.contains("rock") || g.contains("metal") || g.contains("punk") ||
            g.contains("grunge") || g.contains("alternative") || g.contains("рок") ||
            g.contains("метал") || g.contains("панк")
        ) return "Рок"
        if (g.contains("dance") || g.contains("electronic") || g.contains("electronica") ||
            g.contains("house") || g.contains("phonk") || g.contains("techno") ||
            g.contains("trance") || g.contains("dubstep") || g.contains("edm") ||
            g.contains("electro") || g.contains("drum and bass") || g.contains("dnb") ||
            g.contains("ambient") || g.contains("synth") || g.contains("club") ||
            g.contains("электрон") || g.contains("танцев")
        ) return "Электроника"
        if (g.contains("classical") || g.contains("opera") || g.contains("symphon") ||
            g.contains("orchestra") || g.contains("классик") || g.contains("опера")
        ) return "Классика"
        if (g.contains("chanson") || g.contains("шансон")) return "Шансон"
        if (g.contains("jazz") || g.contains("джаз")) return "Джаз"
        if (g.contains("reggae") || g.contains("ska") || g.contains("регги")) return "Регги"
        if (g.contains("latin") || g.contains("salsa") || g.contains("reggaeton") ||
            g.contains("bachata") || g.contains("mambo") || g.contains("латин")
        ) return "Латина"
        if (g.contains("folk") || g.contains("country") || g.contains("bluegrass") ||
            g.contains("фолк") || g.contains("кантри")
        ) return "Фолк"
        if (g.contains("blues") || g.contains("блюз")) return "Блюз"
        if (g.contains("indie") || g.contains("инди")) return "Инди"
        if (g.contains("pop") || g.contains("поп") || g.contains("шлягер")) return "Поп"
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
