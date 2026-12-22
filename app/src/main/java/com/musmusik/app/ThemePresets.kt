package com.musmusik.app

import org.json.JSONArray
import org.json.JSONObject

/**
 * Complete visual theme for the app and the player.
 *
 * Pure data + JSON helpers (no Android imports) so the 50 presets and custom
 * theme serialization can be unit-tested on the JVM.
 */
data class AppTheme(
    val id: String,
    val name: String,
    val category: String,
    val background: Int,
    val backgroundEnd: Int,
    val surface: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val accent: Int,
    val accentSecondary: Int,
    val playing: Int,
    val buttonBg: Int,
    val buttonIcon: Int,
    val playerBackground: Int,
    val playerBackgroundEnd: Int,
    /** circle | rounded | square */
    val buttonShape: String = SHAPE_ROUNDED,
    /** start | center | end */
    val controlsAlign: String = ALIGN_CENTER,
    /** bottom | top */
    val controlsPosition: String = POSITION_BOTTOM,
    /** rounded | circle | square */
    val coverShape: String = COVER_ROUNDED,
    /** gradient | glass | solid */
    val playerStyle: String = STYLE_GRADIENT,
    val glow: Boolean = true,
    val animate: Boolean = true,
    val bigCover: Boolean = true,
    val custom: Boolean = false
) {
    companion object {
        const val SHAPE_CIRCLE = "circle"
        const val SHAPE_ROUNDED = "rounded"
        const val SHAPE_SQUARE = "square"

        const val ALIGN_START = "start"
        const val ALIGN_CENTER = "center"
        const val ALIGN_END = "end"

        const val POSITION_BOTTOM = "bottom"
        const val POSITION_TOP = "top"

        const val COVER_ROUNDED = "rounded"
        const val COVER_CIRCLE = "circle"
        const val COVER_SQUARE = "square"

        const val STYLE_GRADIENT = "gradient"
        const val STYLE_GLASS = "glass"
        const val STYLE_SOLID = "solid"
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("category", category)
        put("background", toHex(background))
        put("backgroundEnd", toHex(backgroundEnd))
        put("surface", toHex(surface))
        put("textPrimary", toHex(textPrimary))
        put("textSecondary", toHex(textSecondary))
        put("accent", toHex(accent))
        put("accentSecondary", toHex(accentSecondary))
        put("playing", toHex(playing))
        put("buttonBg", toHex(buttonBg))
        put("buttonIcon", toHex(buttonIcon))
        put("playerBackground", toHex(playerBackground))
        put("playerBackgroundEnd", toHex(playerBackgroundEnd))
        put("buttonShape", buttonShape)
        put("controlsAlign", controlsAlign)
        put("controlsPosition", controlsPosition)
        put("coverShape", coverShape)
        put("playerStyle", playerStyle)
        put("glow", glow)
        put("animate", animate)
        put("bigCover", bigCover)
        put("custom", custom)
    }

}


object ThemeJson {
        fun fromJson(o: JSONObject): AppTheme? {
            val id = o.optString("id").trim()
            if (id.isBlank()) return null
            val fallback = ThemeCatalog.presets.first()
            return AppTheme(
                id = id,
                name = o.optString("name").trim().ifBlank { "Моя тема" },
                category = o.optString("category").trim().ifBlank { ThemeCatalog.CUSTOM_CATEGORY },
                background = parseColorHex(o.optString("background"), fallback.background),
                backgroundEnd = parseColorHex(o.optString("backgroundEnd"), fallback.backgroundEnd),
                surface = parseColorHex(o.optString("surface"), fallback.surface),
                textPrimary = parseColorHex(o.optString("textPrimary"), fallback.textPrimary),
                textSecondary = parseColorHex(o.optString("textSecondary"), fallback.textSecondary),
                accent = parseColorHex(o.optString("accent"), fallback.accent),
                accentSecondary = parseColorHex(o.optString("accentSecondary"), fallback.accentSecondary),
                playing = parseColorHex(o.optString("playing"), fallback.playing),
                buttonBg = parseColorHex(o.optString("buttonBg"), fallback.buttonBg),
                buttonIcon = parseColorHex(o.optString("buttonIcon"), fallback.buttonIcon),
                playerBackground = parseColorHex(o.optString("playerBackground"), fallback.playerBackground),
                playerBackgroundEnd = parseColorHex(o.optString("playerBackgroundEnd"), fallback.playerBackgroundEnd),
                buttonShape = o.optString("buttonShape", AppTheme.SHAPE_ROUNDED)
                    .takeIf { it in setOf(AppTheme.SHAPE_CIRCLE, AppTheme.SHAPE_ROUNDED, AppTheme.SHAPE_SQUARE) }
                    ?: AppTheme.SHAPE_ROUNDED,
                controlsAlign = o.optString("controlsAlign", AppTheme.ALIGN_CENTER)
                    .takeIf { it in setOf(AppTheme.ALIGN_START, AppTheme.ALIGN_CENTER, AppTheme.ALIGN_END) }
                    ?: AppTheme.ALIGN_CENTER,
                controlsPosition = o.optString("controlsPosition", AppTheme.POSITION_BOTTOM)
                    .takeIf { it in setOf(AppTheme.POSITION_BOTTOM, AppTheme.POSITION_TOP) }
                    ?: AppTheme.POSITION_BOTTOM,
                coverShape = o.optString("coverShape", AppTheme.COVER_ROUNDED)
                    .takeIf { it in setOf(AppTheme.COVER_ROUNDED, AppTheme.COVER_CIRCLE, AppTheme.COVER_SQUARE) }
                    ?: AppTheme.COVER_ROUNDED,
                playerStyle = o.optString("playerStyle", AppTheme.STYLE_GRADIENT)
                    .takeIf { it in setOf(AppTheme.STYLE_GRADIENT, AppTheme.STYLE_GLASS, AppTheme.STYLE_SOLID) }
                    ?: AppTheme.STYLE_GRADIENT,
                glow = o.optBoolean("glow", true),
                animate = o.optBoolean("animate", true),
                bigCover = o.optBoolean("bigCover", true),
                custom = o.optBoolean("custom", true)
            )
        }

        fun listToJson(list: List<AppTheme>): String {
            val arr = JSONArray()
            for (t in list) arr.put(t.toJson())
            return arr.toString()
        }

        fun listFromJson(raw: String?): List<AppTheme> {
            if (raw.isNullOrBlank()) return emptyList()
            return try {
                val arr = JSONArray(raw)
                val out = ArrayList<AppTheme>(arr.length())
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { o -> fromJson(o)?.let { out.add(it) } }
                }
                out
            } catch (e: Exception) {
                emptyList()
            }
        }
}

/** Simple, visual customization building blocks for the theme editor. */
data class AccentSwatch(
    val id: String,
    val name: String,
    val accent: Int,
    val accentSecondary: Int,
    val playing: Int
)

data class BackgroundSwatch(
    val id: String,
    val name: String,
    val background: Int,
    val backgroundEnd: Int,
    val surface: Int,
    val textPrimary: Int = 0xFFF3F4F8.toInt(),
    val textSecondary: Int = 0xFFB8BCC8.toInt()
)

object ThemeCustomization {

    private fun pureBlend(a: Int, b: Int, ratio: Float): Int {
        val r = ratio.coerceIn(0f, 1f)
        val ar = (a shr 16) and 0xFF; val ag = (a shr 8) and 0xFF; val ab = a and 0xFF
        val br = (b shr 16) and 0xFF; val bg = (b shr 8) and 0xFF; val bb = b and 0xFF
        val rr = (ar + (br - ar) * r).toInt().coerceIn(0, 255)
        val rg = (ag + (bg - ag) * r).toInt().coerceIn(0, 255)
        val rb = (ab + (bb - ab) * r).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (rr shl 16) or (rg shl 8) or rb
    }

    fun luminance(color: Int): Double {
        val r = ((color shr 16) and 0xFF) / 255.0
        val g = ((color shr 8) and 0xFF) / 255.0
        val b = (color and 0xFF) / 255.0
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    fun contrastText(background: Int): Int =
        if (luminance(background) > 0.62) 0xFF0D0F14.toInt() else 0xFFFFFFFF.toInt()

    val accents: List<AccentSwatch> = listOf(
        AccentSwatch("violet", "Виолет", 0xFF9B6CFF.toInt(), 0xFFFF4FD8.toInt(), 0xFFD6B8FF.toInt()),
        AccentSwatch("pink", "Роза", 0xFFFF4D8F.toInt(), 0xFFFF9A6B.toInt(), 0xFFFF9EC2.toInt()),
        AccentSwatch("sunset", "Закат", 0xFFFF7A45.toInt(), 0xFFFFC857.toInt(), 0xFFFFB27A.toInt()),
        AccentSwatch("gold", "Золото", 0xFFFFC247.toInt(), 0xFFFFE08A.toInt(), 0xFFFFDB80.toInt()),
        AccentSwatch("lime", "Лайм", 0xFF7CFF6B.toInt(), 0xFF3EE6B0.toInt(), 0xFFB4FF9E.toInt()),
        AccentSwatch("emerald", "Изумруд", 0xFF2EE6A6.toInt(), 0xFF56D8FF.toInt(), 0xFF7FFFD0.toInt()),
        AccentSwatch("cyan", "Океан", 0xFF2ECBFF.toInt(), 0xFF6F8CFF.toInt(), 0xFF8BE4FF.toInt()),
        AccentSwatch("azure", "Лазурь", 0xFF4F8CFF.toInt(), 0xFF7C4DFF.toInt(), 0xFF9DBBFF.toInt()),
        AccentSwatch("cherry", "Алый", 0xFFFF4E5E.toInt(), 0xFFFF8080.toInt(), 0xFFFF8E9A.toInt()),
        AccentSwatch("magenta", "Маджента", 0xFFFF2ED1.toInt(), 0xFF8C6CFF.toInt(), 0xFFFF7CE4.toInt()),
        AccentSwatch("ice", "Лёд", 0xFFBFE9FF.toInt(), 0xFF89C4FF.toInt(), 0xFFE0F5FF.toInt()),
        AccentSwatch("copper", "Медь", 0xFFE89B5A.toInt(), 0xFFFFD08A.toInt(), 0xFFFFC08F.toInt())
    )

    val backgrounds: List<BackgroundSwatch> = listOf(
        BackgroundSwatch("obsidian", "Обсидиан", 0xFF0B0C11.toInt(), 0xFF171922.toInt(), 0xFF222532.toInt()),
        BackgroundSwatch("midnight", "Полночь", 0xFF070B18.toInt(), 0xFF111A36.toInt(), 0xFF1B2447.toInt()),
        BackgroundSwatch("forest", "Лес", 0xFF0B1912.toInt(), 0xFF123021.toInt(), 0xFF1A3D2B.toInt()),
        BackgroundSwatch("plum", "Слива", 0xFF160B1E.toInt(), 0xFF2B1238.toInt(), 0xFF3B1B4D.toInt()),
        BackgroundSwatch("ocean", "Океан", 0xFF06141F.toInt(), 0xFF0B2A40.toInt(), 0xFF123B57.toInt()),
        BackgroundSwatch("sunset", "Закат", 0xFF1D0F0B.toInt(), 0xFF3A1B12.toInt(), 0xFF52261A.toInt()),
        BackgroundSwatch("rose", "Роза", 0xFF1A0B14.toInt(), 0xFF35172B.toInt(), 0xFF4A203C.toInt()),
        BackgroundSwatch("cosmos", "Космос", 0xFF090A1C.toInt(), 0xFF16183F.toInt(), 0xFF22255C.toInt())
    )

    fun withAccent(theme: AppTheme, swatch: AccentSwatch): AppTheme = theme.copy(
        accent = swatch.accent,
        accentSecondary = swatch.accentSecondary,
        playing = swatch.playing,
        buttonBg = swatch.accent,
        buttonIcon = contrastText(swatch.accent)
    )

    fun withBackground(theme: AppTheme, swatch: BackgroundSwatch): AppTheme = theme.copy(
        background = swatch.background,
        backgroundEnd = swatch.backgroundEnd,
        surface = swatch.surface,
        textPrimary = swatch.textPrimary,
        textSecondary = swatch.textSecondary,
        playerBackground = swatch.background,
        playerBackgroundEnd = pureBlend(swatch.backgroundEnd, theme.accent, 0.10f)
    )

    fun accentById(id: String?): AccentSwatch? = accents.firstOrNull { it.id == id }
    fun backgroundById(id: String?): BackgroundSwatch? = backgrounds.firstOrNull { it.id == id }
}

object ThemeCatalog {
    const val CUSTOM_CATEGORY = "Мои темы"

    val categories: List<String> = listOf(
        "Природа", "Музыка", "Неон", "Космос", "Закат",
        "Океан", "Ретро", "Минимализм", "Аниме", "Киберпанк"
    )

    val presets: List<AppTheme> = buildPresets()

    val custom: List<AppTheme> = emptyList()

    fun byId(id: String): AppTheme? = presets.firstOrNull { it.id == id }

    fun inCategory(category: String): List<AppTheme> = presets.filter { it.category == category }

    private fun aliases(categories: Collection<String>): List<AppTheme> =
        presets.filter { it.category in categories }

    private fun buildPresets(): List<AppTheme> {
        val out = ArrayList<AppTheme>(50)
        var index = 0
        fun add(category: String, seeds: List<Seed>) {
            for (seed in seeds) {
                out.add(buildTheme(index, category, seed))
                index++
            }
        }
        add(
            "Природа",
            listOf(
                Seed("Лесное утро", "#0E1F16", "#16382A", "#1E4634", "#53D769", "#A8E063", "#8CFFB0"),
                Seed("Луг", "#132018", "#23361D", "#2F4728", "#9ACD32", "#E4D96F", "#C9F27B"),
                Seed("Горный ручей", "#0C1E24", "#123840", "#194B54", "#4DD0E1", "#80DEEA", "#7FF3E6"),
                Seed("Земля", "#1B140F", "#332317", "#46301F", "#C98B4B", "#E8C07D", "#F4B86A"),
                Seed("Хвоя", "#0B1713", "#17332A", "#21483C", "#2ECC71", "#7CFC9A", "#69F0AE")
            )
        )
        add(
            "Музыка",
            listOf(
                Seed("Винил", "#161218", "#2A1F31", "#382842", "#B388FF", "#FF6EC7", "#D4A6FF"),
                Seed("Концерт", "#1A0F0F", "#38191C", "#4C2328", "#FF5252", "#FFB74D", "#FF8A80"),
                Seed("Джаз", "#17130B", "#332B18", "#473C22", "#FFB300", "#FFD54F", "#FFC947"),
                Seed("Студия", "#10151C", "#1D2B40", "#263A56", "#4FA3FF", "#9C7BFF", "#7FC4FF"),
                Seed("Рок", "#121212", "#282828", "#3A3A3A", "#FF3D00", "#FFC400", "#FF6E40")
            )
        )
        add(
            "Неон",
            listOf(
                Seed("Неон-розовый", "#0A0614", "#19082E", "#261046", "#FF2ED1", "#00F0FF", "#FF66E5"),
                Seed("Кибер-лайм", "#050F0A", "#0A2618", "#103824", "#39FF14", "#00E5FF", "#8CFF6B"),
                Seed("Электрик", "#070B1A", "#101C3D", "#182957", "#7C4DFF", "#18FFFF", "#B388FF"),
                Seed("Ультрафиолет", "#10051A", "#2A0A45", "#3C1263", "#D500F9", "#FF4081", "#F566FF"),
                Seed("Мятный неон", "#041414", "#0A2D2D", "#0F4444", "#1DE9B6", "#64FFDA", "#64FFDA")
            )
        )
        add(
            "Космос",
            listOf(
                Seed("Туманность", "#080A1F", "#181A4A", "#24286B", "#8C9EFF", "#FF80AB", "#B0BEFF"),
                Seed("Марс", "#1A0A08", "#3B1611", "#511F18", "#FF7043", "#FFAB91", "#FF9671"),
                Seed("Сатурн", "#10100A", "#2B2412", "#3D341B", "#FFD180", "#B39DDB", "#FFE082"),
                Seed("Чёрная дыра", "#050507", "#15151C", "#222230", "#7E8BFF", "#C4B5FD", "#A0AAFF"),
                Seed("Созвездие", "#080D24", "#14225A", "#1C2F7A", "#4FC3F7", "#FFD54F", "#81D4FA")
            )
        )
        add(
            "Закат",
            listOf(
                Seed("Апельсиновый", "#220D08", "#4A1D0E", "#632916", "#FF8A3D", "#FFD166", "#FFB347"),
                Seed("Розовый закат", "#240C1A", "#4B1A35", "#662447", "#FF6B9D", "#FFC1E3", "#FF8FB8"),
                Seed("Пурпур", "#1A0A26", "#3D1757", "#522073", "#E040FB", "#FF9E80", "#EE7BFF"),
                Seed("Золотой час", "#201708", "#4A3411", "#61461A", "#FFC107", "#FFE082", "#FFD54F"),
                Seed("Море и солнце", "#1B0E18", "#42213D", "#5B2E54", "#FF7E5F", "#FEB47B", "#FF9D7A")
            )
        )
        add(
            "Океан",
            listOf(
                Seed("Глубина", "#051520", "#0B2C42", "#103A56", "#29B6F6", "#00E5FF", "#4FC3F7"),
                Seed("Тропики", "#06201C", "#0C4038", "#11584D", "#26D0CE", "#A8FF78", "#5CF2E8"),
                Seed("Лагуна", "#071A2B", "#0F3554", "#164C73", "#00C6FF", "#7FDBFF", "#5AD8FF"),
                Seed("Ночь на воде", "#050D1C", "#0D1F40", "#132C59", "#5C7CFF", "#64FFDA", "#8CA2FF"),
                Seed("Бриз", "#0A1A24", "#17374A", "#214D64", "#4DD0E1", "#B2EBF2", "#80DEEA")
            )
        )
        add(
            "Ретро",
            listOf(
                Seed("Кассета", "#1C160F", "#3A2B17", "#4F3B21", "#F5A623", "#F8E71C", "#FFC857"),
                Seed("Пиксель", "#12121C", "#26263F", "#35355A", "#FF4C60", "#4CD7F6", "#FF7088"),
                Seed("Синтвейв", "#170A22", "#35134D", "#4D1D6E", "#F72585", "#4CC9F0", "#FF5CB3"),
                Seed("Старое радио", "#1E1511", "#3F2B20", "#573B2B", "#E6A15C", "#F2D388", "#F0B97A"),
                Seed("Аркада", "#09130A", "#163018", "#224726", "#7CFC00", "#FFEA00", "#B6FF5A")
            )
        )
        add(
            "Минимализм",
            listOf(
                Seed("Графит", "#121212", "#1E1E1E", "#2A2A2A", "#E0E0E0", "#9E9E9E", "#FFFFFF"),
                Seed("Туман", "#15171A", "#23272B", "#31363B", "#B0BEC5", "#78909C", "#CFD8DC"),
                Seed("Песок", "#191713", "#2E2A22", "#403A2F", "#E0C9A6", "#BFA680", "#F1DFC0"),
                Seed("Зима", "#10151B", "#1E2733", "#2A3645", "#CFE8FF", "#8FB3D9", "#E8F4FF"),
                Seed("Чистый лист", "#171717", "#272727", "#333333", "#F5F5F5", "#A0A0A0", "#FFFFFF")
            )
        )
        add(
            "Аниме",
            listOf(
                Seed("Сакура", "#22101A", "#431E31", "#5A2A42", "#FF8FAB", "#FFC2D1", "#FFA6C1"),
                Seed("Небо", "#0B1A2E", "#17345C", "#21467A", "#7FD8FF", "#FFE082", "#A6E6FF"),
                Seed("Магическая девушка", "#1F0F2B", "#41205A", "#592E7A", "#FF7BFF", "#FFE66D", "#FF9EFF"),
                Seed("Летний день", "#0A2020", "#154040", "#1E5C5C", "#66FFCC", "#FFB3BA", "#8CFFE0"),
                Seed("Ночной город", "#0F1024", "#20224A", "#2E3166", "#FF6B9A", "#66FCF1", "#FF8FB3")
            )
        )
        add(
            "Киберпанк",
            listOf(
                Seed("Найт-сити", "#080716", "#16123A", "#221A57", "#FF00A8", "#00F0FF", "#FF4FD8"),
                Seed("Хром", "#0B0F14", "#1B2530", "#283646", "#00E5FF", "#FFD600", "#5CF2FF"),
                Seed("Алый код", "#14060A", "#340E16", "#4A1622", "#FF1744", "#00E676", "#FF5C7A"),
                Seed("Неон-токио", "#0B0618", "#25104A", "#351C63", "#B026FF", "#00FFD1", "#D36BFF"),
                Seed("Матрица", "#04100A", "#0B2617", "#123824", "#00FF66", "#AEEA00", "#66FF9E")
            )
        )
        return out
    }

    private data class Seed(
        val name: String,
        val bg: String,
        val bg2: String,
        val surface: String,
        val accent: String,
        val accent2: String,
        val playing: String
    )

    private fun buildTheme(index: Int, category: String, seed: Seed): AppTheme {
        val shapes = listOf(
            AppTheme.SHAPE_ROUNDED, AppTheme.SHAPE_CIRCLE, AppTheme.SHAPE_ROUNDED,
            AppTheme.SHAPE_SQUARE, AppTheme.SHAPE_ROUNDED
        )
        val aligns = listOf(
            AppTheme.ALIGN_CENTER, AppTheme.ALIGN_START, AppTheme.ALIGN_END,
            AppTheme.ALIGN_CENTER, AppTheme.ALIGN_CENTER
        )
        val positions = listOf(
            AppTheme.POSITION_BOTTOM, AppTheme.POSITION_BOTTOM, AppTheme.POSITION_BOTTOM,
            AppTheme.POSITION_TOP, AppTheme.POSITION_BOTTOM
        )
        val covers = listOf(
            AppTheme.COVER_ROUNDED, AppTheme.COVER_CIRCLE, AppTheme.COVER_ROUNDED,
            AppTheme.COVER_SQUARE, AppTheme.COVER_ROUNDED
        )
        val styles = listOf(
            AppTheme.STYLE_GRADIENT, AppTheme.STYLE_GLASS, AppTheme.STYLE_GRADIENT,
            AppTheme.STYLE_SOLID, AppTheme.STYLE_GLASS
        )
        val i = index % 5
        val bg = parseColorHex(seed.bg, 0xFF1C1C1E.toInt())
        val bg2 = parseColorHex(seed.bg2, bg)
        val surface = parseColorHex(seed.surface, bg2)
        val accent = parseColorHex(seed.accent, 0xFFB388FF.toInt())
        val accent2 = parseColorHex(seed.accent2, accent)
        val playing = parseColorHex(seed.playing, accent2)
        return AppTheme(
            id = "preset_${index + 1}",
            name = seed.name,
            category = category,
            background = bg,
            backgroundEnd = bg2,
            surface = surface,
            textPrimary = 0xFFF2F2F5.toInt(),
            textSecondary = 0xFFB6B8C2.toInt(),
            accent = accent,
            accentSecondary = accent2,
            playing = playing,
            buttonBg = accent,
            buttonIcon = 0xFFFFFFFF.toInt(),
            playerBackground = bg,
            playerBackgroundEnd = bg2,
            buttonShape = shapes[i],
            controlsAlign = aligns[i],
            controlsPosition = positions[i],
            coverShape = covers[i],
            playerStyle = styles[i],
            glow = i != 3,
            animate = i != 4,
            bigCover = i != 2,
            custom = false
        )
    }

    private fun defaultTheme(): AppTheme = presets.first()
}

fun defaultTheme(): AppTheme = ThemeCatalog.presets.first()

fun parseColorHex(raw: String?, fallback: Int): Int {
    if (raw.isNullOrBlank()) return fallback
    var s = raw.trim()
    if (s.startsWith("#")) s = s.substring(1)
    else if (s.startsWith("0x", ignoreCase = true)) s = s.substring(2)
    return try {
        when (s.length) {
            6 -> (0xFF000000L or s.toLong(16)).toInt()
            8 -> s.toLong(16).toInt()
            3 -> {
                val r = s[0].toString().repeat(2)
                val g = s[1].toString().repeat(2)
                val b = s[2].toString().repeat(2)
                (0xFF000000L or "$r$g$b".toLong(16)).toInt()
            }
            else -> fallback
        }
    } catch (e: Exception) {
        fallback
    }
}

fun toHex(color: Int): String = String.format("#%08X", color)
