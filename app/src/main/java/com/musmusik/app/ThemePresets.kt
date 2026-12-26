package com.musmusik.app

import org.json.JSONArray
import org.json.JSONObject

/**
 * Complete visual theme for MusMusik.
 *
 * Pure data + JSON helpers (no Android imports) so all presets and custom
 * themes can be serialized and unit-tested on the JVM.
 *
 * Every theme is a full design system: background art direction, decoration,
 * player composition, cover treatment, progress bar, visualizer, animation
 * character, typography and card language — not just a colour swap.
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
    val custom: Boolean = false,
    // ---- Full design system fields -------------------------------------
    val backgroundStyle: String = BG_GRADIENT,
    val texture: String = TEX_NONE,
    val decoration: String = DECO_NONE,
    val playerLayout: String = LAYOUT_CLASSIC,
    val progressStyle: String = PROGRESS_GRADIENT,
    val visualizer: String = VIS_BARS,
    val coverStyle: String = COVER_STYLE_ROUNDED,
    val animationStyle: String = ANIM_SMOOTH,
    val cardStyle: String = CARD_GLASS,
    val typography: String = FONT_SANS,
    val cornerScale: Float = 1f,
    val density: String = DENSITY_COMFORTABLE,
    val darken: Float = 0f,
    val imageUri: String = "",
    val imageBlur: Float = 0f,
    val coverSize: String = COVER_SIZE_AUTO,
    val showDecorations: Boolean = true,
    val showParticles: Boolean = true,
    val dynamicCover: Boolean = false,
    val motionSpeed: Int = 100,
    val motionIntensity: Int = 100,
    val imageOpacity: Int = 100,
    val coverScale: Int = 100,
    val signalGain: Int = 100,
    val visualizerOpacity: Int = 100,
    val visualizerScale: Int = 100,
    val textureStrength: Int = 100,
    val controlFinish: String = "auto",
    val miniStyle: String = "float",
    val libraryLayout: String = LIB_LIST,
    /** Keep the neutral layout and artwork when editing a copy or exporting it. */
    val isStandard: Boolean = false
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

        // Background art directions
        const val BG_GRADIENT = "gradient"
        const val BG_MESH = "mesh"
        const val BG_NEBULA = "nebula"
        const val BG_STARS = "stars"
        const val BG_AURORA = "aurora"
        const val BG_MARBLE = "marble"
        const val BG_DECO = "deco"
        const val BG_INK = "ink"
        const val BG_SAKURA = "sakura"
        const val BG_FOREST = "forest"
        const val BG_OCEAN = "ocean"
        const val BG_RAIN = "rain"
        const val BG_NEON_CITY = "neon_city"
        const val BG_VINYL = "vinyl"
        const val BG_FILM = "film"
        const val BG_BLUEPRINT = "blueprint"
        const val BG_CONCRETE = "concrete"
        const val BG_LIBRARY = "library"
        const val BG_PAPER = "paper"
        const val BG_LIQUID = "liquid"
        const val BG_SYNTH = "synth"
        const val BG_PIXEL = "pixel"
        const val BG_GOTHIC = "gothic"
        const val BG_OIL = "oil"
        const val BG_WATERCOLOR = "watercolor"
        const val BG_DESERT = "desert"
        const val BG_SNOW = "snow"
        const val BG_CASSETTE = "cassette"
        const val BG_STUDIO = "studio"
        const val BG_BAROQUE = "baroque"
        const val BG_ZEN = "zen"
        const val BG_COSMOS = "cosmos"
        const val BG_FIRE = "fire"
        const val BG_CANDY = "candy"
        const val BG_SWISS = "swiss"
        const val BG_BLACK = "black"
        const val BG_HOLO = "holo"
        const val BG_CERAMIC = "ceramic"
        const val BG_WOOD = "wood"
        const val BG_TEXTILE = "textile"
        const val BG_CHROME = "chrome"
        const val BG_STAINED = "stained"
        const val BG_BOTANICAL = "botanical"
        const val BG_MONOLITH = "monolith"
        const val BG_GEOMETRIC = "geometric"
        const val BG_NOISE = "noise"

        // Textures
        const val TEX_NONE = "none"
        const val TEX_GRAIN = "grain"
        const val TEX_PAPER = "paper"
        const val TEX_CANVAS = "canvas"
        const val TEX_SCANLINES = "scanlines"
        const val TEX_DOTS = "dots"
        const val TEX_GRID = "grid"
        const val TEX_BRUSH = "brush"
        const val TEX_FIBER = "fiber"

        // Decorative layers
        const val DECO_NONE = "none"
        const val DECO_FRAME = "frame"
        const val DECO_DECO_CORNERS = "deco_corners"
        const val DECO_STARS = "stars"
        const val DECO_PETALS = "petals"
        const val DECO_RAIN = "rain"
        const val DECO_ORNAMENT = "ornament"
        const val DECO_LINES = "lines"
        const val DECO_CIRCLES = "circles"
        const val DECO_VINES = "vines"
        const val DECO_CIRCUIT = "circuit"
        const val DECO_HALFTONE = "halftone"
        const val DECO_WAVES = "waves"
        const val DECO_CROSS = "cross"
        const val DECO_BORDER_DOUBLE = "border_double"

        // Player compositions
        const val LAYOUT_CLASSIC = "classic"
        const val LAYOUT_MINIMAL = "minimal"
        const val LAYOUT_HERO = "hero"
        const val LAYOUT_VINYL = "vinyl"
        const val LAYOUT_CIRCLE = "circle"
        const val LAYOUT_CINEMATIC = "cinematic"
        const val LAYOUT_SPLIT = "split"
        const val LAYOUT_COMPACT = "compact"
        const val LAYOUT_GLASS = "glass"
        const val LAYOUT_POSTER = "poster"
        const val LAYOUT_MAGAZINE = "magazine"
        const val LAYOUT_CASSETTE = "cassette"

        // Progress styles
        const val PROGRESS_GRADIENT = "gradient"
        const val PROGRESS_THIN = "thin"
        const val PROGRESS_GLOW = "glow"
        const val PROGRESS_THICK = "thick"
        const val PROGRESS_MOVING = "moving"
        const val PROGRESS_WAVE = "wave"
        const val PROGRESS_SPECTRUM = "spectrum"
        const val PROGRESS_RING = "ring"
        const val PROGRESS_BLOCKS = "blocks"
        const val PROGRESS_NEON = "neon"
        const val PROGRESS_GLASS = "glass"
        const val PROGRESS_GRADIENT_TWO = "gradient_two"
        const val PROGRESS_PULSE = "pulse"
        const val PROGRESS_BLOCKS_DYNAMIC = "blocks_dynamic"
        const val PROGRESS_RING_DUAL = "ring_dual"
        const val PROGRESS_WAVE_ANIMATED = "wave_animated"
        const val PROGRESS_SPECTRUM_RADAR = "spectrum_radar"
        const val PROGRESS_MINIMAL_LINE = "minimal_line"

        // Visualizers
        const val VIS_BARS = "bars"
        const val VIS_MIRROR = "mirror"
        const val VIS_CIRCLE = "circle"
        const val VIS_RADIAL = "radial"
        const val VIS_RINGS = "rings"
        const val VIS_WAVE = "wave"
        const val VIS_LIQUID = "liquid"
        const val VIS_PARTICLES = "particles"
        const val VIS_SHAPES = "shapes"
        const val VIS_LINES = "lines"
        const val VIS_SPECTRUM_WAVE = "spectrum_wave"
        const val VIS_AMBIENT = "ambient"
        const val VIS_OFF = "off"
        const val VIS_AMBIENT_NOVA = "ambient_nova"
        const val VIS_BASS_HIT = "bass_hit"
        const val VIS_FREQUENCY_BAND = "frequency_band"
        const val VIS_SPATIAL_3D = "spatial_3d"
        const val VIS_WAVE_PARTICLE = "wave_particle"
        const val VIS_GRADIENT_RIPPLES = "gradient_ripples"
        const val VIS_DIAMOND_PATTERN = "diamond_pattern"
        const val VIS_HEART_BEAT = "heart_beat"

        // Cover treatments
        const val COVER_STYLE_PLAIN = "plain"
        const val COVER_STYLE_ROUNDED = "rounded"
        const val COVER_STYLE_CIRCLE = "circle"
        const val COVER_STYLE_VINYL = "vinyl"
        const val COVER_STYLE_FRAME = "frame"
        const val COVER_STYLE_METAL = "metal"
        const val COVER_STYLE_GLASS = "glass"
        const val COVER_STYLE_FLOATING = "floating"
        const val COVER_STYLE_MASK = "mask"
        const val COVER_STYLE_CINEMA = "cinema"
        const val COVER_STYLE_HEX = "hex"
        const val COVER_STYLE_GEM = "gem"
        const val COVER_STYLE_ART_DECO = "art_deco"
        const val COVER_STYLE_ART_ORGANIC = "art_organic"
        const val COVER_STYLE_ART_STAINED = "art_stained"
        const val COVER_STYLE_ART_GEOMETRIC = "art_geometric"
        const val COVER_STYLE_ART_WATERCOLOR = "art_watercolor"
        const val COVER_STYLE_ART_OIL = "art_oil"
        const val COVER_STYLE_ART_PIXEL = "art_pixel"
        const val COVER_STYLE_ART_GLASS_BLOCK = "art_glass_block"
        const val COVER_STYLE_ART_MOSAIC = "art_mosaic"
        const val COVER_STYLE_ART_BLUR = "art_blur"
        const val COVER_STYLE_ART_GRAD_OVERLAY = "art_grad_overlay"

        // Animation character
        const val ANIM_MINIMAL = "minimal"
        const val ANIM_SMOOTH = "smooth"
        const val ANIM_DYNAMIC = "dynamic"
        const val ANIM_CINEMATIC = "cinematic"
        const val ANIM_ENERGETIC = "energetic"
        const val ANIM_OFF = "off"
        const val ANIM_PULSE = "pulse"
        const val ANIM_SPRING = "spring"

        // Card languages
        const val CARD_GLASS = "glass"
        const val CARD_FLAT = "flat"
        const val CARD_OUTLINE = "outline"
        const val CARD_SOLID = "solid"
        const val CARD_ELEVATED = "elevated"
        const val CARD_TICKET = "ticket"
        const val CARD_SHARP = "sharp"
        const val CARD_PILL = "pill"
        const val CARD_MAGAZINE = "magazine"

        // Typography
        const val FONT_SANS = "sans"
        const val FONT_SERIF = "serif"
        const val FONT_MONO = "mono"
        const val FONT_CONDENSED = "condensed"
        const val FONT_DISPLAY = "display"
        const val FONT_ROUNDED = "rounded"

        // Density
        const val DENSITY_COMPACT = "compact"
        const val DENSITY_COMFORTABLE = "comfortable"
        const val DENSITY_SPACIOUS = "spacious"

        // Cover sizing
        const val COVER_SIZE_AUTO = "auto"
        const val COVER_SIZE_SMALL = "small"
        const val COVER_SIZE_MEDIUM = "medium"
        const val COVER_SIZE_LARGE = "large"

        // Library layouts
        const val LIB_LIST = "list"
        const val LIB_COMPACT = "compact"
        const val LIB_CARDS = "cards"
        const val LIB_GRID = "grid"
        const val LIB_GALLERY = "gallery"
        const val LIB_ART = "art"
        const val LIB_MINIMAL = "minimal"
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
        put("backgroundStyle", backgroundStyle)
        put("texture", texture)
        put("decoration", decoration)
        put("playerLayout", playerLayout)
        put("progressStyle", progressStyle)
        put("visualizer", visualizer)
        put("coverStyle", coverStyle)
        put("animationStyle", animationStyle)
        put("cardStyle", cardStyle)
        put("typography", typography)
        put("cornerScale", cornerScale.toDouble())
        put("density", density)
        put("darken", darken.toDouble())
        put("imageUri", imageUri)
        put("imageBlur", imageBlur.toDouble())
        put("coverSize", coverSize)
        put("showDecorations", showDecorations)
        put("showParticles", showParticles)
        put("dynamicCover", dynamicCover)
        put("motionSpeed", motionSpeed)
        put("motionIntensity", motionIntensity)
        put("imageOpacity", imageOpacity)
        put("coverScale", coverScale)
        put("signalGain", signalGain)
        put("visualizerOpacity", visualizerOpacity)
        put("visualizerScale", visualizerScale)
        put("textureStrength", textureStrength)
        put("controlFinish", controlFinish)
        put("miniStyle", miniStyle)
        put("libraryLayout", libraryLayout)
        if (isStandard) put("isStandard", true)
    }

    fun label(): String = when (playerLayout) {
        LAYOUT_MINIMAL -> "Минимализм"
        LAYOUT_HERO -> "Крупная обложка"
        LAYOUT_VINYL -> "Винил"
        LAYOUT_CIRCLE -> "Круглая сцена"
        LAYOUT_CINEMATIC -> "Кинематограф"
        LAYOUT_SPLIT -> "Асимметрия"
        LAYOUT_COMPACT -> "Компактный"
        LAYOUT_GLASS -> "Стекло"
        LAYOUT_POSTER -> "Постер"
        LAYOUT_MAGAZINE -> "Журнал"
        LAYOUT_CASSETTE -> "Кассета"
        else -> StudioCollection.layouts.firstOrNull { it.first == playerLayout }?.second ?: "Классика"
    }
}

object ThemeJson {
    fun fromJson(o: JSONObject): AppTheme? {
        val id = o.optString("id").trim()
        if (id.isBlank()) return null
        val fallback = ThemeCatalog.presets.first()
        fun str(key: String, def: String): String = o.optString(key, def).ifBlank { def }
        fun valid(key: String, allowed: Set<String>, def: String): String =
            o.optString(key, def).takeIf { it in allowed } ?: def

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
            buttonShape = valid("buttonShape", setOf(AppTheme.SHAPE_CIRCLE, AppTheme.SHAPE_ROUNDED, AppTheme.SHAPE_SQUARE), AppTheme.SHAPE_ROUNDED),
            controlsAlign = valid("controlsAlign", setOf(AppTheme.ALIGN_START, AppTheme.ALIGN_CENTER, AppTheme.ALIGN_END), AppTheme.ALIGN_CENTER),
            controlsPosition = valid("controlsPosition", setOf(AppTheme.POSITION_BOTTOM, AppTheme.POSITION_TOP), AppTheme.POSITION_BOTTOM),
            coverShape = valid("coverShape", setOf(AppTheme.COVER_ROUNDED, AppTheme.COVER_CIRCLE, AppTheme.COVER_SQUARE), AppTheme.COVER_ROUNDED),
            playerStyle = valid("playerStyle", setOf(AppTheme.STYLE_GRADIENT, AppTheme.STYLE_GLASS, AppTheme.STYLE_SOLID), AppTheme.STYLE_GRADIENT),
            glow = o.optBoolean("glow", true),
            animate = o.optBoolean("animate", true),
            bigCover = o.optBoolean("bigCover", true),
            custom = o.optBoolean("custom", true),
            backgroundStyle = str("backgroundStyle", AppTheme.BG_GRADIENT),
            texture = str("texture", AppTheme.TEX_NONE),
            decoration = str("decoration", AppTheme.DECO_NONE),
            playerLayout = str("playerLayout", AppTheme.LAYOUT_CLASSIC),
            progressStyle = str("progressStyle", AppTheme.PROGRESS_GRADIENT),
            visualizer = str("visualizer", AppTheme.VIS_BARS),
            coverStyle = str("coverStyle", AppTheme.COVER_STYLE_ROUNDED),
            animationStyle = str("animationStyle", AppTheme.ANIM_SMOOTH),
            cardStyle = str("cardStyle", AppTheme.CARD_GLASS),
            typography = str("typography", AppTheme.FONT_SANS),
            cornerScale = o.optDouble("cornerScale", 1.0).toFloat().coerceIn(0f, 3f),
            density = str("density", AppTheme.DENSITY_COMFORTABLE),
            darken = o.optDouble("darken", 0.0).toFloat().coerceIn(0f, 1f),
            imageUri = o.optString("imageUri", ""),
            imageBlur = o.optDouble("imageBlur", 0.0).toFloat().coerceIn(0f, 40f),
            coverSize = str("coverSize", AppTheme.COVER_SIZE_AUTO),
            showDecorations = o.optBoolean("showDecorations", true),
            showParticles = o.optBoolean("showParticles", true),
            dynamicCover = o.optBoolean("dynamicCover", false),
            motionSpeed = o.optInt("motionSpeed", 100).coerceIn(50, 200),
            motionIntensity = o.optInt("motionIntensity", 100).coerceIn(0, 150),
            imageOpacity = o.optInt("imageOpacity", 100).coerceIn(0, 100),
            coverScale = o.optInt("coverScale", 100).coerceIn(65, 135),
            signalGain = o.optInt("signalGain", 100).coerceIn(35, 200),
            visualizerOpacity = o.optInt("visualizerOpacity", 100).coerceIn(10, 100),
            visualizerScale = o.optInt("visualizerScale", 100).coerceIn(60, 115),
            textureStrength = o.optInt("textureStrength", 100).coerceIn(0, 180),
            controlFinish = str("controlFinish", "auto"),
            miniStyle = str("miniStyle", "float"),
            libraryLayout = str("libraryLayout", AppTheme.LIB_LIST),
            isStandard = o.optBoolean("isStandard", false)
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

    fun contrastRatio(first: Int, second: Int): Double {
        fun relative(color: Int): Double {
            fun channel(shift: Int): Double {
                val v = ((color ushr shift) and 255) / 255.0
                return if (v <= .04045) v / 12.92 else Math.pow((v + .055) / 1.055, 2.4)
            }
            return .2126 * channel(16) + .7152 * channel(8) + .0722 * channel(0)
        }
        val a = relative(first)
        val b = relative(second)
        return (maxOf(a, b) + .05) / (minOf(a, b) + .05)
    }

    fun contrastText(background: Int): Int =
        if (contrastRatio(background, 0xFF0D0F14.toInt()) > contrastRatio(background, -1))
            0xFF0D0F14.toInt() else -1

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
        AccentSwatch("copper", "Медь", 0xFFE89B5A.toInt(), 0xFFFFD08A.toInt(), 0xFFFFC08F.toInt()),
        AccentSwatch("mono", "Графит", 0xFFE8E8E8.toInt(), 0xFF9A9A9A.toInt(), 0xFFFFFFFF.toInt()),
        AccentSwatch("blood", "Кровь", 0xFFE53935.toInt(), 0xFFFF7043.toInt(), 0xFFFF8A80.toInt())
    )

    val backgrounds: List<BackgroundSwatch> = listOf(
        BackgroundSwatch("obsidian", "Обсидиан", 0xFF0B0C11.toInt(), 0xFF171922.toInt(), 0xFF222532.toInt()),
        BackgroundSwatch("midnight", "Полночь", 0xFF070B18.toInt(), 0xFF111A36.toInt(), 0xFF1B2447.toInt()),
        BackgroundSwatch("forest", "Лес", 0xFF0B1912.toInt(), 0xFF123021.toInt(), 0xFF1A3D2B.toInt()),
        BackgroundSwatch("plum", "Слива", 0xFF160B1E.toInt(), 0xFF2B1238.toInt(), 0xFF3B1B4D.toInt()),
        BackgroundSwatch("ocean", "Океан", 0xFF06141F.toInt(), 0xFF0B2A40.toInt(), 0xFF123B57.toInt()),
        BackgroundSwatch("sunset", "Закат", 0xFF1D0F0B.toInt(), 0xFF3A1B12.toInt(), 0xFF52261A.toInt()),
        BackgroundSwatch("rose", "Роза", 0xFF1A0B14.toInt(), 0xFF35172B.toInt(), 0xFF4A203C.toInt()),
        BackgroundSwatch("cosmos", "Космос", 0xFF090A1C.toInt(), 0xFF16183F.toInt(), 0xFF22255C.toInt()),
        BackgroundSwatch("paper", "Бумага", 0xFFF3EEE3.toInt(), 0xFFE7DFCF.toInt(), 0xFFFBF8F1.toInt(),
            0xFF1E1B17.toInt(), 0xFF6B6257.toInt()),
        BackgroundSwatch("ivory", "Слоновая кость", 0xFFF7F5F0.toInt(), 0xFFE8E6E0.toInt(), 0xFFFFFFFF.toInt(),
            0xFF141414.toInt(), 0xFF666666.toInt())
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
    const val FAVORITES_CATEGORY = "Избранные"

    val categories: List<String> = listOf(
        "Аниме", "Luxury", "Минимализм", "Природа", "Космос", "Искусство",
        "Архитектура", "Ретро", "Неон", "Кино", "Абстракция",
        "Винтаж", "Эксперимент"
    )

    private fun fallbackPreset(): AppTheme = AppTheme(
        id = "fallback",
        name = "MusMusik",
        category = "Luxury",
        background = 0xFF0B0C11.toInt(),
        backgroundEnd = 0xFF171922.toInt(),
        surface = 0xFF222532.toInt(),
        textPrimary = 0xFFF3F4F8.toInt(),
        textSecondary = 0xFFB8BCC8.toInt(),
        accent = 0xFF9B6CFF.toInt(),
        accentSecondary = 0xFFFF4FD8.toInt(),
        playing = 0xFFD6B8FF.toInt(),
        buttonBg = 0xFF9B6CFF.toInt(),
        buttonIcon = 0xFF0D0F14.toInt(),
        playerBackground = 0xFF0B0C11.toInt(),
        playerBackgroundEnd = 0xFF171922.toInt()
    )

    // Static theme construction must never be able to kill the process with
    // ExceptionInInitializerError because of one bad preset value.
    val presets: List<AppTheme> = try {
        StudioCollection.arrange(buildPresets()).ifEmpty { listOf(fallbackPreset()) }
    } catch (error: Throwable) {
        System.err.println(
            "MusMusik ThemeCatalog: preset initialization failed " +
                "(${error.javaClass.simpleName}: ${error.message}); using fallback theme"
        )
        listOf(fallbackPreset())
    }

    val custom: List<AppTheme> = emptyList()

    fun byId(id: String): AppTheme? = presets.firstOrNull { it.id == id }

    fun inCategory(category: String): List<AppTheme> = presets.filter { it.category == category }

    private fun hex(s: String): Int = parseColorHex(s, 0xFF000000.toInt())

    private fun t(
        id: String, name: String, category: String,
        bg: String, bgEnd: String, surface: String,
        text: String, text2: String,
        accent: String, accent2: String, playing: String,
        bgStyle: String, deco: String = AppTheme.DECO_NONE,
        layout: String = AppTheme.LAYOUT_CLASSIC,
        progress: String = AppTheme.PROGRESS_GRADIENT,
        vis: String = AppTheme.VIS_BARS,
        cover: String = AppTheme.COVER_STYLE_ROUNDED,
        anim: String = AppTheme.ANIM_SMOOTH,
        card: String = AppTheme.CARD_GLASS,
        font: String = AppTheme.FONT_SANS,
        button: String = AppTheme.SHAPE_ROUNDED,
        align: String = AppTheme.ALIGN_CENTER,
        pos: String = AppTheme.POSITION_BOTTOM,
        coverShape: String = AppTheme.COVER_ROUNDED,
        playerStyle: String = AppTheme.STYLE_GRADIENT,
        glow: Boolean = true,
        texture: String = AppTheme.TEX_NONE,
        corner: Float = 1f,
        density: String = AppTheme.DENSITY_COMFORTABLE,
        darken: Float = 0f,
        coverSize: String = AppTheme.COVER_SIZE_AUTO,
        library: String = AppTheme.LIB_LIST,
        bigCover: Boolean = true,
        animate: Boolean = true,
        particles: Boolean = true,
        decorations: Boolean = true,
        dynamicCover: Boolean = false
    ): AppTheme {
        val a = hex(accent)
        return AppTheme(
            id = id, name = name, category = category,
            background = hex(bg), backgroundEnd = hex(bgEnd), surface = hex(surface),
            textPrimary = hex(text), textSecondary = hex(text2),
            accent = a, accentSecondary = hex(accent2), playing = hex(playing),
            buttonBg = a, buttonIcon = ThemeCustomization.contrastText(a),
            playerBackground = hex(bg), playerBackgroundEnd = hex(bgEnd),
            buttonShape = button, controlsAlign = align, controlsPosition = pos,
            coverShape = coverShape, playerStyle = playerStyle,
            glow = glow, animate = animate, bigCover = bigCover, custom = false,
            backgroundStyle = bgStyle, texture = texture, decoration = deco,
            playerLayout = layout, progressStyle = progress, visualizer = vis,
            coverStyle = cover, animationStyle = anim, cardStyle = card,
            typography = font, cornerScale = corner, density = density,
            darken = darken, coverSize = coverSize, showDecorations = decorations,
            showParticles = particles, dynamicCover = dynamicCover, libraryLayout = library
        )
    }

    private fun buildPresets(): List<AppTheme> = listOf(
        // ───────────────────────── LUXURY ─────────────────────────
        t("p01", "Or Noir", "Luxury", "#0B0906", "#1A140B", "#221B10", "#F8F0DC", "#C8B68C",
            "#E8B84B", "#FFE3A0", "#FFD77A", AppTheme.BG_DECO, AppTheme.DECO_DECO_CORNERS,
            AppTheme.LAYOUT_CLASSIC, AppTheme.PROGRESS_GLOW, AppTheme.VIS_RINGS,
            AppTheme.COVER_STYLE_METAL, AppTheme.ANIM_CINEMATIC, AppTheme.CARD_OUTLINE,
            AppTheme.FONT_SERIF, AppTheme.SHAPE_SQUARE, AppTheme.ALIGN_CENTER, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_SQUARE, AppTheme.STYLE_SOLID, texture = AppTheme.TEX_GRAIN,
            corner = 0.55f, density = AppTheme.DENSITY_SPACIOUS, library = AppTheme.LIB_ART),
        t("p02", "Platinum", "Luxury", "#0E1014", "#1B1F27", "#222731", "#F4F6FA", "#AEB6C4",
            "#D7DEE8", "#9FB4CE", "#FFFFFF", AppTheme.BG_CHROME, AppTheme.DECO_LINES,
            AppTheme.LAYOUT_GLASS, AppTheme.PROGRESS_THIN, AppTheme.VIS_LINES,
            AppTheme.COVER_STYLE_METAL, AppTheme.ANIM_SMOOTH, AppTheme.CARD_GLASS,
            AppTheme.FONT_SANS, AppTheme.SHAPE_CIRCLE, AppTheme.ALIGN_CENTER, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_SQUARE, AppTheme.STYLE_GLASS, texture = AppTheme.TEX_SCANLINES,
            corner = 0.8f, library = AppTheme.LIB_GALLERY),
        t("p03", "Velvet Royale", "Luxury", "#16070B", "#2B0E16", "#381520", "#F9EDE4", "#D0A9A2",
            "#D9A441", "#F2D48A", "#FFE4A8", AppTheme.BG_BAROQUE, AppTheme.DECO_ORNAMENT,
            AppTheme.LAYOUT_CLASSIC, AppTheme.PROGRESS_GRADIENT, AppTheme.VIS_LIQUID,
            AppTheme.COVER_STYLE_FRAME, AppTheme.ANIM_CINEMATIC, AppTheme.CARD_ELEVATED,
            AppTheme.FONT_SERIF, AppTheme.SHAPE_CIRCLE, AppTheme.ALIGN_CENTER, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_ROUNDED, AppTheme.STYLE_GRADIENT, texture = AppTheme.TEX_CANVAS,
            density = AppTheme.DENSITY_SPACIOUS, library = AppTheme.LIB_ART),
        t("p04", "Emerald Estate", "Luxury", "#06140F", "#0D2A20", "#12362A", "#EEF7EF", "#A9C9B7",
            "#3FCB9A", "#E6C87A", "#8FF0C9", AppTheme.BG_MARBLE, AppTheme.DECO_BORDER_DOUBLE,
            AppTheme.LAYOUT_SPLIT, AppTheme.PROGRESS_MOVING, AppTheme.VIS_AMBIENT,
            AppTheme.COVER_STYLE_GEM, AppTheme.ANIM_CINEMATIC, AppTheme.CARD_MAGAZINE,
            AppTheme.FONT_SERIF, AppTheme.SHAPE_SQUARE, AppTheme.ALIGN_START, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_SQUARE, AppTheme.STYLE_SOLID, texture = AppTheme.TEX_GRAIN,
            corner = 0.35f, density = AppTheme.DENSITY_SPACIOUS, library = AppTheme.LIB_ART),
        t("p05", "Champagne", "Luxury", "#F6EFE2", "#E9DCC4", "#FFF9EE", "#241D12", "#7A6A4F",
            "#B8872F", "#D9AE57", "#9C6B1C", AppTheme.BG_CERAMIC, AppTheme.DECO_FRAME,
            AppTheme.LAYOUT_MAGAZINE, AppTheme.PROGRESS_THIN, AppTheme.VIS_WAVE,
            AppTheme.COVER_STYLE_FRAME, AppTheme.ANIM_SMOOTH, AppTheme.CARD_MAGAZINE,
            AppTheme.FONT_SERIF, AppTheme.SHAPE_SQUARE, AppTheme.ALIGN_START, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_SQUARE, AppTheme.STYLE_SOLID, glow = false, texture = AppTheme.TEX_PAPER,
            corner = 0.45f, density = AppTheme.DENSITY_SPACIOUS, library = AppTheme.LIB_ART),
        // ───────────────────────── МИНИМАЛИЗМ ─────────────────────────
        t("p06", "Swiss Grid", "Минимализм", "#F2F1EC", "#E8E6DF", "#FFFFFF", "#111111", "#6A6A66",
            "#E02D1B", "#111111", "#E02D1B", AppTheme.BG_SWISS, AppTheme.DECO_NONE,
            AppTheme.LAYOUT_MINIMAL, AppTheme.PROGRESS_THIN, AppTheme.VIS_OFF,
            AppTheme.COVER_STYLE_PLAIN, AppTheme.ANIM_MINIMAL, AppTheme.CARD_SHARP,
            AppTheme.FONT_SANS, AppTheme.SHAPE_SQUARE, AppTheme.ALIGN_START, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_SQUARE, AppTheme.STYLE_SOLID, glow = false, corner = 0.1f,
            density = AppTheme.DENSITY_COMPACT, coverSize = AppTheme.COVER_SIZE_SMALL,
            library = AppTheme.LIB_MINIMAL, particles = false, decorations = false),
        t("p07", "Monochrome", "Минимализм", "#050505", "#101010", "#161616", "#F5F5F5", "#8C8C8C",
            "#FFFFFF", "#BDBDBD", "#FFFFFF", AppTheme.BG_BLACK, AppTheme.DECO_NONE,
            AppTheme.LAYOUT_MINIMAL, AppTheme.PROGRESS_THIN, AppTheme.VIS_WAVE,
            AppTheme.COVER_STYLE_PLAIN, AppTheme.ANIM_MINIMAL, AppTheme.CARD_FLAT,
            AppTheme.FONT_SANS, AppTheme.SHAPE_CIRCLE, AppTheme.ALIGN_CENTER, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_SQUARE, AppTheme.STYLE_SOLID, glow = false, corner = 0.2f,
            density = AppTheme.DENSITY_COMPACT, library = AppTheme.LIB_MINIMAL, particles = false),
        t("p08", "Paper White", "Минимализм", "#FAF8F3", "#EFEBE1", "#FFFFFF", "#1C1B18", "#77736A",
            "#2F5D8A", "#7FA7C9", "#2F5D8A", AppTheme.BG_PAPER, AppTheme.DECO_NONE,
            AppTheme.LAYOUT_MINIMAL, AppTheme.PROGRESS_THIN, AppTheme.VIS_OFF,
            AppTheme.COVER_STYLE_ROUNDED, AppTheme.ANIM_MINIMAL, AppTheme.CARD_FLAT,
            AppTheme.FONT_SANS, AppTheme.SHAPE_ROUNDED, AppTheme.ALIGN_CENTER, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_ROUNDED, AppTheme.STYLE_SOLID, glow = false, texture = AppTheme.TEX_PAPER,
            corner = 0.7f, density = AppTheme.DENSITY_SPACIOUS, library = AppTheme.LIB_LIST,
            particles = false, decorations = false),
        t("p09", "Bauhaus", "Минимализм", "#F0E9D8", "#E4D9C1", "#FFF8E8", "#181818", "#5C5548",
            "#D62828", "#1D4E89", "#D62828", AppTheme.BG_GEOMETRIC, AppTheme.DECO_CIRCLES,
            AppTheme.LAYOUT_SPLIT, AppTheme.PROGRESS_BLOCKS, AppTheme.VIS_SHAPES,
            AppTheme.COVER_STYLE_MASK, AppTheme.ANIM_DYNAMIC, AppTheme.CARD_SHARP,
            AppTheme.FONT_DISPLAY, AppTheme.SHAPE_SQUARE, AppTheme.ALIGN_START, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_SQUARE, AppTheme.STYLE_SOLID, glow = false, corner = 0.15f,
            density = AppTheme.DENSITY_COMFORTABLE, library = AppTheme.LIB_CARDS),
        t("p10", "Zen Stone", "Минимализм", "#D9D4C8", "#C6C0B2", "#ECE8DE", "#24221D", "#6D6659",
            "#7C6A4E", "#A89474", "#5E4F38", AppTheme.BG_ZEN, AppTheme.DECO_CIRCLES,
            AppTheme.LAYOUT_COMPACT, AppTheme.PROGRESS_WAVE, AppTheme.VIS_AMBIENT,
            AppTheme.COVER_STYLE_CIRCLE, AppTheme.ANIM_MINIMAL, AppTheme.CARD_FLAT,
            AppTheme.FONT_SANS, AppTheme.SHAPE_CIRCLE, AppTheme.ALIGN_CENTER, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_CIRCLE, AppTheme.STYLE_SOLID, glow = false, texture = AppTheme.TEX_GRAIN,
            corner = 1.2f, density = AppTheme.DENSITY_SPACIOUS, library = AppTheme.LIB_LIST,
            bigCover = false),
        // ───────────────────────── ПРИРОДА ─────────────────────────
        t("p11", "Forest Mist", "Природа", "#07130D", "#0F2A1D", "#163B2A", "#ECF5EE", "#9DBBAA",
            "#6FCF97", "#BFE8A8", "#9BE7B4", AppTheme.BG_FOREST, AppTheme.DECO_VINES,
            AppTheme.LAYOUT_HERO, AppTheme.PROGRESS_WAVE, AppTheme.VIS_WAVE,
            AppTheme.COVER_STYLE_FLOATING, AppTheme.ANIM_SMOOTH, AppTheme.CARD_GLASS,
            AppTheme.FONT_SERIF, AppTheme.SHAPE_CIRCLE, AppTheme.ALIGN_CENTER, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_ROUNDED, AppTheme.STYLE_GLASS, texture = AppTheme.TEX_CANVAS,
            density = AppTheme.DENSITY_SPACIOUS, library = AppTheme.LIB_GALLERY),
        t("p12", "Ocean Deep", "Природа", "#03141F", "#082C42", "#0E3C58", "#EAF7FF", "#97BED2",
            "#31C4E8", "#6C8CFF", "#8CE7FF", AppTheme.BG_OCEAN, AppTheme.DECO_WAVES,
            AppTheme.LAYOUT_HERO, AppTheme.PROGRESS_WAVE, AppTheme.VIS_RADIAL,
            AppTheme.COVER_STYLE_ROUNDED, AppTheme.ANIM_SMOOTH, AppTheme.CARD_GLASS,
            AppTheme.FONT_SANS, AppTheme.SHAPE_CIRCLE, AppTheme.ALIGN_CENTER, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_ROUNDED, AppTheme.STYLE_GRADIENT, library = AppTheme.LIB_GRID),
        t("p13", "Sakura", "Природа", "#F8ECEF", "#F0D7DE", "#FFF7F9", "#2B1B20", "#8A6B73",
            "#D95C7F", "#F0A3B8", "#C9486C", AppTheme.BG_SAKURA, AppTheme.DECO_PETALS,
            AppTheme.LAYOUT_MAGAZINE, AppTheme.PROGRESS_THIN, AppTheme.VIS_PARTICLES,
            AppTheme.COVER_STYLE_FRAME, AppTheme.ANIM_SMOOTH, AppTheme.CARD_MAGAZINE,
            AppTheme.FONT_SERIF, AppTheme.SHAPE_CIRCLE, AppTheme.ALIGN_CENTER, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_ROUNDED, AppTheme.STYLE_SOLID, glow = false, texture = AppTheme.TEX_PAPER,
            density = AppTheme.DENSITY_SPACIOUS, library = AppTheme.LIB_GALLERY),
        t("p14", "Desert Dunes", "Природа", "#2A160C", "#4A2714", "#5C341D", "#FFF1E0", "#D9B79B",
            "#F29B4B", "#FFD08A", "#FFBE7A", AppTheme.BG_DESERT, AppTheme.DECO_NONE,
            AppTheme.LAYOUT_CINEMATIC, AppTheme.PROGRESS_GRADIENT, AppTheme.VIS_SPECTRUM_WAVE,
            AppTheme.COVER_STYLE_CINEMA, AppTheme.ANIM_CINEMATIC, AppTheme.CARD_FLAT,
            AppTheme.FONT_DISPLAY, AppTheme.SHAPE_ROUNDED, AppTheme.ALIGN_START, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_ROUNDED, AppTheme.STYLE_GRADIENT, texture = AppTheme.TEX_GRAIN,
            library = AppTheme.LIB_CARDS),
        t("p15", "Botanical", "Природа", "#0A1610", "#143222", "#1C4430", "#F0F6EC", "#A8C2A4",
            "#A4D65E", "#4FB286", "#C8F08A", AppTheme.BG_BOTANICAL, AppTheme.DECO_VINES,
            AppTheme.LAYOUT_SPLIT, AppTheme.PROGRESS_GRADIENT, AppTheme.VIS_LIQUID,
            AppTheme.COVER_STYLE_ROUNDED, AppTheme.ANIM_SMOOTH, AppTheme.CARD_ELEVATED,
            AppTheme.FONT_SANS, AppTheme.SHAPE_ROUNDED, AppTheme.ALIGN_START, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_ROUNDED, AppTheme.STYLE_GLASS, library = AppTheme.LIB_GALLERY),
        // ───────────────────────── КОСМОС ─────────────────────────
        t("p16", "Nebula Drift", "Космос", "#07061A", "#15113A", "#201A52", "#F0EDFF", "#A7A0D8",
            "#8E7CFF", "#FF6FCB", "#C4B5FD", AppTheme.BG_NEBULA, AppTheme.DECO_STARS,
            AppTheme.LAYOUT_HERO, AppTheme.PROGRESS_GLOW, AppTheme.VIS_PARTICLES,
            AppTheme.COVER_STYLE_GLASS, AppTheme.ANIM_CINEMATIC, AppTheme.CARD_GLASS,
            AppTheme.FONT_DISPLAY, AppTheme.SHAPE_CIRCLE, AppTheme.ALIGN_CENTER, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_ROUNDED, AppTheme.STYLE_GLASS, library = AppTheme.LIB_GALLERY),
        t("p17", "Orbit", "Космос", "#050A18", "#0E1B3A", "#172A52", "#EAF2FF", "#98B0D8",
            "#FF9B52", "#6FA8FF", "#FFB47A", AppTheme.BG_COSMOS, AppTheme.DECO_STARS,
            AppTheme.LAYOUT_CIRCLE, AppTheme.PROGRESS_RING, AppTheme.VIS_CIRCLE,
            AppTheme.COVER_STYLE_CIRCLE, AppTheme.ANIM_SMOOTH, AppTheme.CARD_GLASS,
            AppTheme.FONT_SANS, AppTheme.SHAPE_CIRCLE, AppTheme.ALIGN_CENTER, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_CIRCLE, AppTheme.STYLE_GLASS, library = AppTheme.LIB_GRID),
        t("p18", "Starfield", "Космос", "#03040A", "#0A1024", "#121A36", "#F2F6FF", "#8A9AC2",
            "#7FD1FF", "#B9A8FF", "#C8E6FF", AppTheme.BG_STARS, AppTheme.DECO_STARS,
            AppTheme.LAYOUT_POSTER, AppTheme.PROGRESS_NEON, AppTheme.VIS_LINES,
            AppTheme.COVER_STYLE_FLOATING, AppTheme.ANIM_MINIMAL, AppTheme.CARD_OUTLINE,
            AppTheme.FONT_MONO, AppTheme.SHAPE_SQUARE, AppTheme.ALIGN_START, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_SQUARE, AppTheme.STYLE_SOLID, corner = 0.25f,
            library = AppTheme.LIB_MINIMAL),
        t("p19", "Aurora Borealis", "Космос", "#04100F", "#0A2428", "#11343A", "#ECFFF8", "#9AC9C3",
            "#42E8C4", "#7F7CFF", "#9BFFE4", AppTheme.BG_AURORA, AppTheme.DECO_LINES,
            AppTheme.LAYOUT_GLASS, AppTheme.PROGRESS_MOVING, AppTheme.VIS_AMBIENT,
            AppTheme.COVER_STYLE_GLASS, AppTheme.ANIM_SMOOTH, AppTheme.CARD_GLASS,
            AppTheme.FONT_SANS, AppTheme.SHAPE_CIRCLE, AppTheme.ALIGN_CENTER, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_ROUNDED, AppTheme.STYLE_GLASS, dynamicCover = true,
            library = AppTheme.LIB_GALLERY),
        // ───────────────────────── ИСКУССТВО ─────────────────────────
        t("p20", "Oil Masterpiece", "Искусство", "#140F0C", "#2A1B12", "#3A2618", "#FBF1E4", "#D0B49A",
            "#E7A84B", "#C4553D", "#FFD08A", AppTheme.BG_OIL, AppTheme.DECO_FRAME,
            AppTheme.LAYOUT_POSTER, AppTheme.PROGRESS_THICK, AppTheme.VIS_LIQUID,
            AppTheme.COVER_STYLE_FRAME, AppTheme.ANIM_CINEMATIC, AppTheme.CARD_MAGAZINE,
            AppTheme.FONT_SERIF, AppTheme.SHAPE_SQUARE, AppTheme.ALIGN_START, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_SQUARE, AppTheme.STYLE_SOLID, texture = AppTheme.TEX_BRUSH,
            corner = 0.3f, density = AppTheme.DENSITY_SPACIOUS, library = AppTheme.LIB_ART),
        t("p21", "Watercolor", "Искусство", "#F5F1EA", "#E9E3F0", "#FFFDF8", "#221E1A", "#7C736A",
            "#4A90C2", "#D97B8F", "#5B9BD5", AppTheme.BG_WATERCOLOR, AppTheme.DECO_NONE,
            AppTheme.LAYOUT_MAGAZINE, AppTheme.PROGRESS_WAVE, AppTheme.VIS_WAVE,
            AppTheme.COVER_STYLE_FLOATING, AppTheme.ANIM_SMOOTH, AppTheme.CARD_MAGAZINE,
            AppTheme.FONT_SERIF, AppTheme.SHAPE_ROUNDED, AppTheme.ALIGN_CENTER, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_ROUNDED, AppTheme.STYLE_SOLID, glow = false, texture = AppTheme.TEX_PAPER,
            density = AppTheme.DENSITY_SPACIOUS, library = AppTheme.LIB_ART),
        t("p22", "Ink Wash", "Искусство", "#EFE8DA", "#DFD5C2", "#F8F2E6", "#1B1814", "#6E6558",
            "#B23A2E", "#2C2A28", "#B23A2E", AppTheme.BG_INK, AppTheme.DECO_CIRCLES,
            AppTheme.LAYOUT_SPLIT, AppTheme.PROGRESS_THIN, AppTheme.VIS_RINGS,
            AppTheme.COVER_STYLE_FRAME, AppTheme.ANIM_MINIMAL, AppTheme.CARD_OUTLINE,
            AppTheme.FONT_SERIF, AppTheme.SHAPE_SQUARE, AppTheme.ALIGN_START, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_SQUARE, AppTheme.STYLE_SOLID, glow = false, texture = AppTheme.TEX_PAPER,
            corner = 0.2f, density = AppTheme.DENSITY_SPACIOUS, library = AppTheme.LIB_ART),
        t("p23", "Stained Glass", "Искусство", "#080A14", "#151A35", "#1E2446", "#F6F0E4", "#B9B4CC",
            "#FFB347", "#FF5E7E", "#FFD36E", AppTheme.BG_STAINED, AppTheme.DECO_ORNAMENT,
            AppTheme.LAYOUT_CINEMATIC, AppTheme.PROGRESS_GLOW, AppTheme.VIS_SHAPES,
            AppTheme.COVER_STYLE_GEM, AppTheme.ANIM_CINEMATIC, AppTheme.CARD_OUTLINE,
            AppTheme.FONT_SERIF, AppTheme.SHAPE_SQUARE, AppTheme.ALIGN_CENTER, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_SQUARE, AppTheme.STYLE_GLASS, library = AppTheme.LIB_GALLERY),
        // ───────────────────────── АРХИТЕКТУРА ─────────────────────────
        t("p24", "Marble Hall", "Архитектура", "#EDEAE4", "#DAD5CC", "#FBF9F5", "#1B1916", "#6F6A62",
            "#A88A56", "#3E4A5A", "#8B6F3F", AppTheme.BG_MARBLE, AppTheme.DECO_BORDER_DOUBLE,
            AppTheme.LAYOUT_SPLIT, AppTheme.PROGRESS_THIN, AppTheme.VIS_LINES,
            AppTheme.COVER_STYLE_FRAME, AppTheme.ANIM_MINIMAL, AppTheme.CARD_OUTLINE,
            AppTheme.FONT_SERIF, AppTheme.SHAPE_SQUARE, AppTheme.ALIGN_START, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_SQUARE, AppTheme.STYLE_SOLID, glow = false, texture = AppTheme.TEX_GRAIN,
            corner = 0.15f, density = AppTheme.DENSITY_SPACIOUS, library = AppTheme.LIB_ART),
        t("p25", "Brutalist", "Архитектура", "#17181A", "#26282C", "#303338", "#F0F0EE", "#A5A8AD",
            "#D9D9D6", "#8E9298", "#FFFFFF", AppTheme.BG_CONCRETE, AppTheme.DECO_NONE,
            AppTheme.LAYOUT_COMPACT, AppTheme.PROGRESS_BLOCKS, AppTheme.VIS_BARS,
            AppTheme.COVER_STYLE_PLAIN, AppTheme.ANIM_MINIMAL, AppTheme.CARD_SOLID,
            AppTheme.FONT_CONDENSED, AppTheme.SHAPE_SQUARE, AppTheme.ALIGN_START, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_SQUARE, AppTheme.STYLE_SOLID, glow = false, texture = AppTheme.TEX_GRAIN,
            corner = 0.05f, density = AppTheme.DENSITY_COMPACT, coverSize = AppTheme.COVER_SIZE_SMALL,
            library = AppTheme.LIB_COMPACT),
        t("p26", "Blueprint", "Архитектура", "#0A2547", "#103867", "#16477C", "#EAF3FF", "#A8C4E6",
            "#8FD3FF", "#FFFFFF", "#C4E8FF", AppTheme.BG_BLUEPRINT, AppTheme.DECO_CIRCUIT,
            AppTheme.LAYOUT_POSTER, AppTheme.PROGRESS_BLOCKS, AppTheme.VIS_LINES,
            AppTheme.COVER_STYLE_MASK, AppTheme.ANIM_DYNAMIC, AppTheme.CARD_OUTLINE,
            AppTheme.FONT_MONO, AppTheme.SHAPE_SQUARE, AppTheme.ALIGN_START, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_SQUARE, AppTheme.STYLE_SOLID, corner = 0.2f,
            library = AppTheme.LIB_CARDS),
        t("p27", "Monolith", "Архитектура", "#0D0E10", "#1B1D21", "#25282E", "#F2F2F0", "#A0A4AA",
            "#C7A76C", "#7E858F", "#E3C58C", AppTheme.BG_MONOLITH, AppTheme.DECO_LINES,
            AppTheme.LAYOUT_SPLIT, AppTheme.PROGRESS_THICK, AppTheme.VIS_BARS,
            AppTheme.COVER_STYLE_FLOATING, AppTheme.ANIM_CINEMATIC, AppTheme.CARD_ELEVATED,
            AppTheme.FONT_CONDENSED, AppTheme.SHAPE_SQUARE, AppTheme.ALIGN_END, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_SQUARE, AppTheme.STYLE_SOLID, library = AppTheme.LIB_CARDS),
        // ───────────────────────── РЕТРО ─────────────────────────
        t("p28", "Vinyl Club", "Ретро", "#1A120B", "#2F1F12", "#3D2918", "#F8EBDD", "#C9AC8C",
            "#E8A04C", "#FFD08A", "#FFC070", AppTheme.BG_VINYL, AppTheme.DECO_NONE,
            AppTheme.LAYOUT_VINYL, AppTheme.PROGRESS_WAVE, AppTheme.VIS_RINGS,
            AppTheme.COVER_STYLE_VINYL, AppTheme.ANIM_SMOOTH, AppTheme.CARD_ELEVATED,
            AppTheme.FONT_SERIF, AppTheme.SHAPE_CIRCLE, AppTheme.ALIGN_CENTER, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_CIRCLE, AppTheme.STYLE_GRADIENT, texture = AppTheme.TEX_GRAIN,
            library = AppTheme.LIB_GALLERY),
        t("p29", "Synthwave", "Ретро", "#12071F", "#2B0F45", "#3D1860", "#FFEAF8", "#D8A8E8",
            "#FF3FA4", "#4CE0F0", "#FF7AC8", AppTheme.BG_SYNTH, AppTheme.DECO_LINES,
            AppTheme.LAYOUT_HERO, AppTheme.PROGRESS_NEON, AppTheme.VIS_BARS,
            AppTheme.COVER_STYLE_CINEMA, AppTheme.ANIM_ENERGETIC, AppTheme.CARD_ELEVATED,
            AppTheme.FONT_DISPLAY, AppTheme.SHAPE_ROUNDED, AppTheme.ALIGN_CENTER, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_ROUNDED, AppTheme.STYLE_GLASS, library = AppTheme.LIB_GRID),
        t("p30", "Cassette", "Ретро", "#23170D", "#3B2716", "#4B331D", "#FBF0E0", "#D6B995",
            "#F2994A", "#F2C94C", "#FFB86B", AppTheme.BG_CASSETTE, AppTheme.DECO_FRAME,
            AppTheme.LAYOUT_CASSETTE, AppTheme.PROGRESS_BLOCKS, AppTheme.VIS_BARS,
            AppTheme.COVER_STYLE_FRAME, AppTheme.ANIM_DYNAMIC, AppTheme.CARD_TICKET,
            AppTheme.FONT_MONO, AppTheme.SHAPE_SQUARE, AppTheme.ALIGN_START, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_SQUARE, AppTheme.STYLE_SOLID, texture = AppTheme.TEX_GRAIN,
            corner = 0.4f, library = AppTheme.LIB_COMPACT),
        t("p31", "Arcade", "Ретро", "#07100A", "#0E2214", "#15301D", "#E9FFE9", "#8FBF96",
            "#7CFF4F", "#FFE94A", "#B4FF6B", AppTheme.BG_PIXEL, AppTheme.DECO_HALFTONE,
            AppTheme.LAYOUT_COMPACT, AppTheme.PROGRESS_BLOCKS, AppTheme.VIS_BARS,
            AppTheme.COVER_STYLE_MASK, AppTheme.ANIM_ENERGETIC, AppTheme.CARD_SHARP,
            AppTheme.FONT_MONO, AppTheme.SHAPE_SQUARE, AppTheme.ALIGN_CENTER, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_SQUARE, AppTheme.STYLE_SOLID, corner = 0f,
            density = AppTheme.DENSITY_COMPACT, library = AppTheme.LIB_GRID),
        // ───────────────────────── НЕОН ─────────────────────────
        t("p32", "Neon Rain", "Неон", "#060914", "#101A33", "#172443", "#F0F6FF", "#9DB2D6",
            "#FF4FA3", "#3FE0FF", "#FF7AC0", AppTheme.BG_RAIN, AppTheme.DECO_RAIN,
            AppTheme.LAYOUT_CINEMATIC, AppTheme.PROGRESS_NEON, AppTheme.VIS_RADIAL,
            AppTheme.COVER_STYLE_GLASS, AppTheme.ANIM_CINEMATIC, AppTheme.CARD_GLASS,
            AppTheme.FONT_SANS, AppTheme.SHAPE_CIRCLE, AppTheme.ALIGN_CENTER, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_ROUNDED, AppTheme.STYLE_GLASS, dynamicCover = true,
            library = AppTheme.LIB_GALLERY),
        t("p33", "Cyber Lime", "Неон", "#050B09", "#0B1F18", "#103026", "#EDFFF7", "#93C9B8",
            "#B6FF3C", "#00E5C3", "#D2FF6B", AppTheme.BG_NEON_CITY, AppTheme.DECO_CIRCUIT,
            AppTheme.LAYOUT_GLASS, AppTheme.PROGRESS_NEON, AppTheme.VIS_MIRROR,
            AppTheme.COVER_STYLE_GEM, AppTheme.ANIM_ENERGETIC, AppTheme.CARD_GLASS,
            AppTheme.FONT_DISPLAY, AppTheme.SHAPE_CIRCLE, AppTheme.ALIGN_CENTER, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_ROUNDED, AppTheme.STYLE_GLASS, library = AppTheme.LIB_GRID),
        t("p34", "Ultraviolet", "Неон", "#12061F", "#2A0B48", "#3C1466", "#F8ECFF", "#C8A4E8",
            "#D46BFF", "#FF3F8E", "#F09BFF", AppTheme.BG_MESH, AppTheme.DECO_CIRCLES,
            AppTheme.LAYOUT_GLASS, AppTheme.PROGRESS_GLOW, AppTheme.VIS_LIQUID,
            AppTheme.COVER_STYLE_GEM, AppTheme.ANIM_DYNAMIC, AppTheme.CARD_GLASS,
            AppTheme.FONT_SANS, AppTheme.SHAPE_CIRCLE, AppTheme.ALIGN_CENTER, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_ROUNDED, AppTheme.STYLE_GLASS, dynamicCover = true,
            library = AppTheme.LIB_GALLERY),
        t("p35", "Night Tokyo", "Неон", "#0A0718", "#1E1245", "#2C1B63", "#F4F0FF", "#B3A8DA",
            "#FF3FA3", "#2EE6FF", "#FF86C6", AppTheme.BG_NEON_CITY, AppTheme.DECO_CIRCUIT,
            AppTheme.LAYOUT_SPLIT, AppTheme.PROGRESS_NEON, AppTheme.VIS_CIRCLE,
            AppTheme.COVER_STYLE_FRAME, AppTheme.ANIM_DYNAMIC, AppTheme.CARD_OUTLINE,
            AppTheme.FONT_CONDENSED, AppTheme.SHAPE_SQUARE, AppTheme.ALIGN_START, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_SQUARE, AppTheme.STYLE_GLASS, library = AppTheme.LIB_CARDS),
        // ───────────────────────── КИНО ─────────────────────────
        t("p36", "Film Noir", "Кино", "#0A0A0A", "#191919", "#222222", "#F4EFE4", "#A8A296",
            "#E8D8B0", "#9E9E9E", "#FFFFFF", AppTheme.BG_FILM, AppTheme.DECO_FRAME,
            AppTheme.LAYOUT_CINEMATIC, AppTheme.PROGRESS_THIN, AppTheme.VIS_OFF,
            AppTheme.COVER_STYLE_CINEMA, AppTheme.ANIM_CINEMATIC, AppTheme.CARD_OUTLINE,
            AppTheme.FONT_SERIF, AppTheme.SHAPE_SQUARE, AppTheme.ALIGN_CENTER, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_SQUARE, AppTheme.STYLE_SOLID, glow = false, texture = AppTheme.TEX_GRAIN,
            corner = 0.15f, density = AppTheme.DENSITY_SPACIOUS, library = AppTheme.LIB_ART,
            particles = false),
        t("p37", "Golden Hour", "Кино", "#1C0F08", "#3D2110", "#522C16", "#FFF2E2", "#D9B294",
            "#FFA24A", "#FFD98A", "#FFC47A", AppTheme.BG_FILM, AppTheme.DECO_LINES,
            AppTheme.LAYOUT_HERO, AppTheme.PROGRESS_GRADIENT, AppTheme.VIS_WAVE,
            AppTheme.COVER_STYLE_CINEMA, AppTheme.ANIM_CINEMATIC, AppTheme.CARD_GLASS,
            AppTheme.FONT_SERIF, AppTheme.SHAPE_CIRCLE, AppTheme.ALIGN_CENTER, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_ROUNDED, AppTheme.STYLE_GRADIENT, dynamicCover = true,
            library = AppTheme.LIB_GALLERY),
        t("p38", "Dreamscape", "Кино", "#171322", "#2A213F", "#372C52", "#F5EFFF", "#B9AED4",
            "#C9A7FF", "#7FE3E0", "#E3CCFF", AppTheme.BG_AURORA, AppTheme.DECO_CIRCLES,
            AppTheme.LAYOUT_HERO, AppTheme.PROGRESS_WAVE, AppTheme.VIS_LIQUID,
            AppTheme.COVER_STYLE_FLOATING, AppTheme.ANIM_CINEMATIC, AppTheme.CARD_GLASS,
            AppTheme.FONT_SERIF, AppTheme.SHAPE_CIRCLE, AppTheme.ALIGN_CENTER, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_ROUNDED, AppTheme.STYLE_GLASS, dynamicCover = true,
            library = AppTheme.LIB_GALLERY),
        t("p39", "Panorama", "Кино", "#081014", "#10252B", "#16343C", "#ECFAFC", "#9BC2C9",
            "#4FD1C5", "#F6AD55", "#8EF0E6", AppTheme.BG_MONOLITH, AppTheme.DECO_WAVES,
            AppTheme.LAYOUT_CINEMATIC, AppTheme.PROGRESS_MOVING, AppTheme.VIS_SPECTRUM_WAVE,
            AppTheme.COVER_STYLE_CINEMA, AppTheme.ANIM_CINEMATIC, AppTheme.CARD_FLAT,
            AppTheme.FONT_DISPLAY, AppTheme.SHAPE_ROUNDED, AppTheme.ALIGN_START, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_ROUNDED, AppTheme.STYLE_GRADIENT, library = AppTheme.LIB_CARDS),
        // ───────────────────────── АБСТРАКЦИЯ ─────────────────────────
        t("p40", "Liquid Glass", "Абстракция", "#0A1320", "#12263D", "#1A3552", "#F2F8FF", "#A6C0D9",
            "#6FE3FF", "#A78BFF", "#B2F0FF", AppTheme.BG_LIQUID, AppTheme.DECO_CIRCLES,
            AppTheme.LAYOUT_GLASS, AppTheme.PROGRESS_GLOW, AppTheme.VIS_LIQUID,
            AppTheme.COVER_STYLE_GLASS, AppTheme.ANIM_SMOOTH, AppTheme.CARD_GLASS,
            AppTheme.FONT_SANS, AppTheme.SHAPE_CIRCLE, AppTheme.ALIGN_CENTER, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_ROUNDED, AppTheme.STYLE_GLASS, dynamicCover = true,
            library = AppTheme.LIB_GALLERY),
        t("p41", "Holo Prism", "Абстракция", "#0E0E18", "#1D1B33", "#2A2748", "#F6F4FF", "#BDB8DD",
            "#FF7AD9", "#7AE8FF", "#FFA6E8", AppTheme.BG_HOLO, AppTheme.DECO_LINES,
            AppTheme.LAYOUT_POSTER, AppTheme.PROGRESS_MOVING, AppTheme.VIS_SHAPES,
            AppTheme.COVER_STYLE_GEM, AppTheme.ANIM_DYNAMIC, AppTheme.CARD_OUTLINE,
            AppTheme.FONT_DISPLAY, AppTheme.SHAPE_SQUARE, AppTheme.ALIGN_START, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_SQUARE, AppTheme.STYLE_GLASS, library = AppTheme.LIB_CARDS),
        t("p42", "Candy Pop", "Абстракция", "#FFF2F7", "#FFE0EC", "#FFFFFF", "#2A1720", "#8C6274",
            "#FF4F8B", "#35C6F4", "#FF6FA5", AppTheme.BG_CANDY, AppTheme.DECO_HALFTONE,
            AppTheme.LAYOUT_COMPACT, AppTheme.PROGRESS_BLOCKS, AppTheme.VIS_BARS,
            AppTheme.COVER_STYLE_ROUNDED, AppTheme.ANIM_ENERGETIC, AppTheme.CARD_PILL,
            AppTheme.FONT_ROUNDED, AppTheme.SHAPE_CIRCLE, AppTheme.ALIGN_CENTER, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_CIRCLE, AppTheme.STYLE_GRADIENT, glow = false, corner = 2f,
            density = AppTheme.DENSITY_COMFORTABLE, library = AppTheme.LIB_GRID,
            bigCover = false),
        t("p43", "Color Field", "Абстракция", "#0C1024", "#1A2148", "#232C5E", "#F4F4FF", "#A8AFD6",
            "#FF5E5B", "#5BA8FF", "#FF8A80", AppTheme.BG_MESH, AppTheme.DECO_CIRCLES,
            AppTheme.LAYOUT_MAGAZINE, AppTheme.PROGRESS_THICK, AppTheme.VIS_AMBIENT,
            AppTheme.COVER_STYLE_PLAIN, AppTheme.ANIM_SMOOTH, AppTheme.CARD_MAGAZINE,
            AppTheme.FONT_DISPLAY, AppTheme.SHAPE_SQUARE, AppTheme.ALIGN_START, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_SQUARE, AppTheme.STYLE_SOLID, dynamicCover = true,
            library = AppTheme.LIB_ART),
        // ───────────────────────── ВИНТАЖ ─────────────────────────
        t("p44", "Old Library", "Винтаж", "#1B130C", "#2F2115", "#3E2C1C", "#F7EDDC", "#C8B296",
            "#D9A85B", "#A67C52", "#EBC784", AppTheme.BG_LIBRARY, AppTheme.DECO_ORNAMENT,
            AppTheme.LAYOUT_CLASSIC, AppTheme.PROGRESS_THICK, AppTheme.VIS_WAVE,
            AppTheme.COVER_STYLE_FRAME, AppTheme.ANIM_SMOOTH, AppTheme.CARD_ELEVATED,
            AppTheme.FONT_SERIF, AppTheme.SHAPE_SQUARE, AppTheme.ALIGN_CENTER, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_SQUARE, AppTheme.STYLE_SOLID, texture = AppTheme.TEX_PAPER,
            density = AppTheme.DENSITY_SPACIOUS, library = AppTheme.LIB_ART),
        t("p45", "Sepia Film", "Винтаж", "#20170F", "#3A2A1B", "#4A3624", "#F4E8D4", "#C4AE92",
            "#D6A56A", "#9C7B52", "#E8C896", AppTheme.BG_FILM, AppTheme.DECO_FRAME,
            AppTheme.LAYOUT_MAGAZINE, AppTheme.PROGRESS_THIN, AppTheme.VIS_OFF,
            AppTheme.COVER_STYLE_FRAME, AppTheme.ANIM_MINIMAL, AppTheme.CARD_MAGAZINE,
            AppTheme.FONT_SERIF, AppTheme.SHAPE_SQUARE, AppTheme.ALIGN_START, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_SQUARE, AppTheme.STYLE_SOLID, glow = false, texture = AppTheme.TEX_GRAIN,
            corner = 0.2f, density = AppTheme.DENSITY_SPACIOUS, library = AppTheme.LIB_ART,
            particles = false),
        t("p46", "Ceramic", "Винтаж", "#EDE6D8", "#DDD2BE", "#FBF6EA", "#25211A", "#746B5C",
            "#3E6B8A", "#C27A5A", "#2F5875", AppTheme.BG_CERAMIC, AppTheme.DECO_BORDER_DOUBLE,
            AppTheme.LAYOUT_CLASSIC, AppTheme.PROGRESS_GRADIENT, AppTheme.VIS_RINGS,
            AppTheme.COVER_STYLE_FRAME, AppTheme.ANIM_MINIMAL, AppTheme.CARD_OUTLINE,
            AppTheme.FONT_SERIF, AppTheme.SHAPE_CIRCLE, AppTheme.ALIGN_CENTER, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_ROUNDED, AppTheme.STYLE_SOLID, glow = false, corner = 1.1f,
            density = AppTheme.DENSITY_SPACIOUS, library = AppTheme.LIB_GALLERY),
        // ───────────────────────── ЭКСПЕРИМЕНТ ─────────────────────────
        t("p47", "Textile", "Эксперимент", "#E9E1D2", "#D6CCB8", "#F6F0E4", "#211D17", "#6E6557",
            "#274C77", "#B0413E", "#274C77", AppTheme.BG_TEXTILE, AppTheme.DECO_CROSS,
            AppTheme.LAYOUT_SPLIT, AppTheme.PROGRESS_BLOCKS, AppTheme.VIS_SHAPES,
            AppTheme.COVER_STYLE_MASK, AppTheme.ANIM_DYNAMIC, AppTheme.CARD_TICKET,
            AppTheme.FONT_ROUNDED, AppTheme.SHAPE_SQUARE, AppTheme.ALIGN_START, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_SQUARE, AppTheme.STYLE_SOLID, glow = false, corner = 0.5f,
            density = AppTheme.DENSITY_COMFORTABLE, library = AppTheme.LIB_CARDS),
        t("p48", "Chrome Dream", "Эксперимент", "#0C0E12", "#1B1F26", "#262B34", "#F4F7FB", "#AAB2BE",
            "#E6EDF5", "#7CD8FF", "#FFFFFF", AppTheme.BG_CHROME, AppTheme.DECO_LINES,
            AppTheme.LAYOUT_COMPACT, AppTheme.PROGRESS_MOVING, AppTheme.VIS_LINES,
            AppTheme.COVER_STYLE_METAL, AppTheme.ANIM_DYNAMIC, AppTheme.CARD_GLASS,
            AppTheme.FONT_DISPLAY, AppTheme.SHAPE_CIRCLE, AppTheme.ALIGN_CENTER, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_ROUNDED, AppTheme.STYLE_GLASS, library = AppTheme.LIB_GALLERY,
            bigCover = false),
        t("p49", "Fire Spirit", "Эксперимент", "#170705", "#33100A", "#451810", "#FFF0E6", "#D9A48E",
            "#FF6B2C", "#FFC24A", "#FFA35C", AppTheme.BG_FIRE, AppTheme.DECO_CIRCLES,
            AppTheme.LAYOUT_HERO, AppTheme.PROGRESS_GLOW, AppTheme.VIS_PARTICLES,
            AppTheme.COVER_STYLE_GEM, AppTheme.ANIM_ENERGETIC, AppTheme.CARD_ELEVATED,
            AppTheme.FONT_DISPLAY, AppTheme.SHAPE_CIRCLE, AppTheme.ALIGN_CENTER, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_ROUNDED, AppTheme.STYLE_GLASS, dynamicCover = true,
            library = AppTheme.LIB_GRID),
        t("p50", "Noise Static", "Эксперимент", "#0F0F10", "#1C1C1E", "#262629", "#F2F2F2", "#9B9B9E",
            "#E8E8E8", "#FF5C5C", "#FFFFFF", AppTheme.BG_NOISE, AppTheme.DECO_HALFTONE,
            AppTheme.LAYOUT_MINIMAL, AppTheme.PROGRESS_THIN, AppTheme.VIS_BARS,
            AppTheme.COVER_STYLE_PLAIN, AppTheme.ANIM_MINIMAL, AppTheme.CARD_SHARP,
            AppTheme.FONT_MONO, AppTheme.SHAPE_SQUARE, AppTheme.ALIGN_CENTER, AppTheme.POSITION_BOTTOM,
            AppTheme.COVER_SQUARE, AppTheme.STYLE_SOLID, glow = false, texture = AppTheme.TEX_GRAIN,
            corner = 0f, density = AppTheme.DENSITY_COMPACT,
            coverSize = AppTheme.COVER_SIZE_SMALL, library = AppTheme.LIB_COMPACT)
    )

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
