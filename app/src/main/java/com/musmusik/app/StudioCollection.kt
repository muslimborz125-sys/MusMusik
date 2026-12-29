package com.musmusik.app

/** Stable theme IDs keep existing selections, custom JSON and favourites intact. */
internal val rightAlignedScenes = setOf("scene_d4", "scene_e7", "scene_g4", "scene_e4", "scene_d2", "silver_lines")
internal val openScenes = rightAlignedScenes + setOf("scene_a1", "scene_d6", "scene_e3", "scene_c1",
    "scene_g5", "scene_b1", "scene_d5", "scene_a0", "scene_c0", "scene_f5", "scene_f6", "scene_d7", "zen", "mesh", "scene_e6", "scene_d0", "scene_f4")

object StudioCollection {
    const val SCENE = "panoramic"
    const val SLEEVE = "sleeve"
    const val DECK = "monitor"
    const val ORBIT = "orbital"
    const val TYPE = "folio"
    const val STATION = "station"
    const val REACTOR = "reactor"
    const val GALLERY = "artwall"
    const val IMMERSIVE = "full_bleed"

    val layouts = listOf(
        SCENE to "Панорама", STATION to "У окна", REACTOR to "Неоновая трасса",
        DECK to "Усилитель", ORBIT to "Орбита", SLEEVE to "Конверт пластинки",
        TYPE to "Типографика", GALLERY to "Галерея", IMMERSIVE to "Обложка на весь экран"
    )

    val scenes = listOf(
        "a0" to "Изумрудный водопад", "a1" to "Комната в Токио", "a2" to "Неоновое шоссе",
        "b0" to "Кольца Сатурна", "b1" to "Поезд среди сакуры", "b2" to "Золотая опера",
        "c0" to "Тихий океан", "c1" to "Звёздная колыбель", "c2" to "Полярное сияние",
        "d0" to "Буря на холсте", "d1" to "Маки", "d2" to "Горы тушью", "d3" to "Витраж",
        "d4" to "Караван", "d5" to "Стрелиция", "d6" to "Старая библиотека", "d7" to "Литое стекло",
        "e0" to "Синтвейв", "e1" to "Пиксельный переулок", "e2" to "Под дождём", "e3" to "К морю",
        "e4" to "Детектив", "e5" to "Тихоокеанское шоссе", "e6" to "Воздушный замок", "e7" to "Альпы",
        "f0" to "Бархат", "f1" to "Малахит", "f2" to "Белые арки", "f3" to "Бетон",
        "f4" to "Жидкий хром", "f5" to "Фарфор", "f6" to "Твид", "f7" to "Угли",
        "g0" to "Проигрыватель", "g1" to "Магнитная лента", "g2" to "Оптоволокно", "g3" to "Капли",
        "g4" to "Млечный путь", "g5" to "Вишня", "g6" to "Летний ветер", "g7" to "Фестиваль"
    ).map { ("scene_" + it.first) to it.second }

    private fun AppTheme.scene(key: String, layout: String, vis: String, bar: String,
                               art: String, library: String = libraryLayout, type: String = typography,
                               particles: String = "none"): AppTheme = copy(
        backgroundStyle = "scene_" + key, playerLayout = layout, coverStyle = art,
        visualizer = vis, progressStyle = bar, libraryLayout = library, typography = type,
        decoration = particles, texture = "none", darken = 0f, showParticles = true,
        glow = layout == REACTOR || layout == ORBIT || layout == "glass",
        controlsPosition = AppTheme.POSITION_BOTTOM,
        buttonShape = when (layout) {
            DECK, TYPE -> AppTheme.SHAPE_SQUARE
            STATION, ORBIT, SCENE, SLEEVE -> AppTheme.SHAPE_CIRCLE
            else -> buttonShape
        }
    )

    fun arrange(originals: List<AppTheme>): List<AppTheme> {
        val catalog = originals.map { t ->
            when (t.id) {
                "p01" -> t.scene("b2", GALLERY, "fan_rays", "thin", "art_deco", "list", "serif")
                "p02" -> t.copy(playerLayout = DECK, visualizer = "meter", progressStyle = "minimal_line", glow = false)
                "p03" -> t.scene("f0", "hero", "silk_rings", "glass", "frame", "art", "display")
                "p04" -> t.scene("f1", "split", "mineral", "moving", "gem", "cards", "display")
                "p05" -> t.copy(playerLayout = TYPE, visualizer = "champagne_bubbles", decoration = "none", texture = "paper", glow = false)
                "p06" -> t.copy(playerLayout = TYPE, libraryLayout = "minimal", coverSize = "large", coverScale = 110, background = 0xfffafaf8.toInt(), backgroundEnd = 0xffe6e7e5.toInt(), decoration = "none", backgroundStyle = "neutral", glow = false)
                "p07" -> t.copy(playerLayout = SCENE, backgroundStyle = "silver_lines", visualizer = "silver_thread", decoration = "none", coverSize = "large", coverScale = 118)
                "p08" -> t.copy(playerLayout = "minimal", coverSize = "large", coverScale = 123, libraryLayout = "list", typography = "serif", decoration = "none")
                "p09" -> t.copy(playerLayout = "magazine", coverStyle = "art_geometric", libraryLayout = "grid", typography = "russo", decoration = "none", imageOpacity = 100)
                "p10" -> t.copy(playerLayout = "minimal",coverStyle = "art_organic", coverSize = "large", coverScale = 128, visualizer = "sand_garden", cardStyle = "outline", decoration = "none")
                "p11" -> t.scene("a0", SCENE, "forest_air", "thin", "art_organic", "list", "serif").copy(coverScale = 126)
                "p12" -> t.scene("c0", ORBIT, "deep_current", "wave", "circle", "gallery")
                "p13" -> t.scene("b1", GALLERY, "sakura_drift", "minimal_line", "art_watercolor", "list", "serif", "petals")
                    .copy(textSecondary = 0xff523044.toInt(), playing = 0xff952049.toInt(), accent = 0xffae3258.toInt())
                "p14" -> t.scene("d4", SCENE, "dune_light", "gradient_two", "plain", "minimal", "condensed").copy(coverScale = 135)
                "p15" -> t.scene("d5", "split", "fronds", "gradient", "art_organic", "cards", "display").copy(coverScale = 128)
                "p16" -> t.scene("c1", ORBIT, "ambient_nova", "glow", "circle", "art", "sans", "stars").copy(glow = false)
                "p17" -> t.scene("b0", ORBIT, "circle", "ring_dual", "circle", "compact", "mono", "stars")
                    .copy(accent = 0xffffc588.toInt(), accentSecondary = 0xff94beff.toInt(), buttonBg = 0xffffc588.toInt())
                "p18" -> t.scene("g4", SCENE, "star_map", "neon", "floating", "minimal", "mono", "stars")
                "p19" -> t.scene("c2", SCENE, "curtains", "moving", "glass", "gallery", "sans", "stars").copy(coverSize = "large")
                "p20" -> t.scene("d0", GALLERY, "impasto", "thick", "art_oil", "art", "display")
                "p21" -> t.scene("d1", "magazine", "watercolour", "wave_animated", "art_watercolor", "gallery", "serif")
                "p22" -> t.scene("d2", SCENE, "brush", "thin", "enso", "minimal", "serif")
                "p23" -> t.scene("d3", "circle", "diamond_pattern", "glow", "art_stained", "grid", "serif")
                "p24" -> t.scene("f2", TYPE, "portico", "thin", "plain", "list", "display")
                "p25" -> t.scene("f3", "poster", "frequency_band", "blocks", "plain", "compact", "russo").copy(buttonShape = "square")
                "p26" -> t.copy(playerLayout = DECK, visualizer = "drafting", progressStyle = "blocks_dynamic")
                "p27" -> t.copy(name = "Gothic Cathedral", playerLayout = ORBIT, backgroundStyle = "vaults",
                    background = 0xff14151b.toInt(), backgroundEnd = 0xff30313b.toInt(), surface = 0xff30313b.toInt(),
                    textSecondary = 0xffc1c3cf.toInt(), accent = 0xffd5d6de.toInt(), accentSecondary = 0xff898c9b.toInt(),
                    buttonBg = 0xff78658f.toInt(), playing = 0xffd5d6de.toInt(), visualizer = "vaults",
                    typography = "display", decoration = "none", controlsAlign = "center", coverStyle = "lancet")
                "p28" -> t.scene("g0", SLEEVE, "off", "thin", "vinyl", "gallery", "serif")
                "p29" -> t.scene("e0", REACTOR, "spatial_3d", "neon", "art_grad_overlay", "grid", "mono")
                "p30" -> t.scene("g1", "cassette", "tape_levels", "blocks_dynamic", "tape_deck", "compact", "mono")
                "p31" -> t.scene("e1", STATION, "quanta", "blocks", "plain", "grid", "russo")
                    .copy(background = 0xff160d2b.toInt(), backgroundEnd = 0xff100c20.toInt(),
                        surface = 0xff27183e.toInt(), textPrimary = 0xfffff4ff.toInt(), textSecondary = 0xffcbb9f3.toInt(),
                        accent = 0xff61f4e3.toInt(), accentSecondary = 0xffff75af.toInt(), playing = 0xff61f4e3.toInt(),
                        buttonShape = "square", buttonBg = 0xff61f4e3.toInt(), texture = "scanlines", textureStrength = 55)
                "p32" -> t.scene("a2", REACTOR, "headlights", "neon", "mask", "cards", "condensed")
                    .copy(accent = 0xff5fe6ff.toInt(), accentSecondary = 0xffff4797.toInt(), buttonBg = 0xff5fe6ff.toInt())
                "p33" -> t.scene("g2", "circle", "filaments", "pulse", "hex", "minimal", "mono")
                "p34" -> t.scene("g3", ORBIT, "jets", "glow", "art_organic", "gallery", "sans", "rain")
                "p35" -> t.scene("e2", SCENE, "caustics", "neon", "cinema", "list", "condensed", "rain")
                    .copy(accent = 0xff69c8ff.toInt(),accentSecondary = 0xfff45a59.toInt(),buttonBg = 0xffc93733.toInt())
                "p36" -> t.scene("e4", SCENE, "off", "thin", "print", "minimal", "display")
                "p37" -> t.scene("e5", SCENE, "reflection", "gradient", "art_grad_overlay", "gallery", "serif")
                "p38" -> t.scene("e6", SCENE, "dream_veil", "wave", "floating", "art", "rounded")
                "p39" -> t.scene("e7", SCENE, "ridge", "moving", "cinema", "grid", "sans")
                "p40" -> t.scene("d7", "glass", "liquid", "glass", "glass", "cards", "rounded")
                "p41" -> t.copy(playerLayout = ORBIT, visualizer = "facets", coverStyle = "gem", decoration = "none")
                "p42" -> t.scene("g5", SCENE, "syrup", "pulse", "circle", "grid", "rounded")
                "p43" -> t.copy(playerLayout = IMMERSIVE, buttonShape = "rounded", dynamicCover = true, visualizer = "ambient")
                "p44" -> t.scene("d6", SCENE, "book_pages", "minimal_line", "frame", "list", "display").copy(buttonShape = "rounded")
                "p45" -> t.copy(name = "Sepia Memories", playerLayout = "hero", coverStyle = "print", backgroundStyle = "paper", decoration = "none", typography = "display", texture = "grain", progressStyle = "blocks")
                "p46" -> t.scene("f5", "minimal", "rings", "gradient", "circle", "gallery", "serif")
                "p47" -> t.scene("f6", "split", "loom", "thin", "stitched", "art", "serif").copy(imageOpacity = 72)
                "p48" -> t.scene("f4", ORBIT, "chrome_arc", "moving", "art_organic", "compact", "mono")
                "p49" -> t.scene("f7", ORBIT, "flames", "glow", "gem", "cards", "condensed")
                else -> t.copy(playerLayout = "minimal", progressStyle = "spectrum_radar", visualizer = "lines", decoration = "none", texture = "scanlines", coverSize = "large")
            }
        }
        fun anime(id: String, name: String, art: String, accent: Int, layout: String, vis: String,
                  bar: String, cover: String, font: String, particles: String = "none") =
            catalog.first { it.id == "p35" }.copy(id = id, name = name, category = "Аниме",
                background = 0xff0f1223.toInt(), backgroundEnd = 0xff10101c.toInt(),
                surface = 0xff1d2132.toInt(), textPrimary = 0xfffff8f2.toInt(), textSecondary = 0xffd5d3df.toInt(),
                accent = accent, buttonBg = accent, playing = accent, accentSecondary = 0xffadbfff.toInt(),
                buttonIcon = ThemeCustomization.contrastText(accent), cardStyle = "flat"
            ).scene(art, layout, vis, bar, cover, "list", font, particles)
        val additions = listOf(
            anime("lofi", "Tokyo Lo-Fi", "a1", 0xffffba7b.toInt(), STATION, "rain_glass", "thin", "vinyl", "serif", "rain"),
            anime("coast", "Blue Line", "e3", 0xff92e4ff.toInt(), SCENE, "tide", "gradient", "rounded", "sans"),
            anime("summer", "Sunflower", "g6", 0xffffda63.toInt(), GALLERY, "wind_petals", "thin", "art_organic", "display"),
            anime("matsuri", "Matsuri", "g7", 0xffff907f.toInt(), ORBIT, "festival", "moving", "circle", "serif", "stars")
        )
        val order = listOf("lofi", "p11", "p32", "p17", "p28", "p06", "p01", "p30", "coast", "p40", "p13", "p16")
        return (catalog + additions).map { theme ->
            val mini = when (theme.backgroundStyle) {
                "silver_lines", AppTheme.BG_GEOMETRIC -> "strip"
                "scene_a0", "scene_d5" -> "glass"
                "scene_d4" -> "gradient"
                else -> when (theme.playerLayout) {
                TYPE, "minimal", DECK -> "strip"
                STATION, ORBIT, "glass" -> "glass"
                GALLERY, SLEEVE, "hero" -> "sleeve"
                REACTOR -> "pulse"
                IMMERSIVE -> "gradient"
                else -> "float"
                }
            }
            Atelier.style(theme.copy(miniStyle = mini, controlsAlign = AppTheme.ALIGN_CENTER,
                showParticles = theme.showParticles || theme.backgroundStyle == "vaults"))
        }.sortedBy { order.indexOf(it.id).let { i -> if (i < 0) 100 else i } }
    }
}
