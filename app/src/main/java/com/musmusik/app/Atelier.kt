package com.musmusik.app

/**
 * Preset assignments are made once. The renderer uses the saved component keys,
 * so duplicating, exporting or remixing a design does not lose its material.
 */
internal enum class Cap {
    FACET, SWITCH, VELVET, FOLD, LAMP, LENS, LEAF, TYPE, RECORD, STONE, GRAIN, LACQUER, ORBIT, DAUB, ARCH, NEON, DECK, PIXEL, DROP, PATCH, COAL
}

internal data class Finish(val cap: Cap, val base: Int, val rim: Int, val voice: Voice, val hz: Int)

internal object Atelier {
    private data class Recipe(val face: String, val label: String, val track: String, val shape: String, val finish: Finish)
    private val recipes = linkedMapOf(
        "p01" to Recipe("deco", "Чёрная эмаль", "inlay", "square",
            Finish(Cap.FACET, 0x171316, 0xf5c666, Voice.BRASS, 1340)),
        "p02" to Recipe("lathe", "Точёный алюминий", "fader", "circle",
            Finish(Cap.SWITCH, 0xc3cfdd, 0xf5f9ff, Voice.STEEL, 1850)),
        "p03" to Recipe("velvet", "Бархат", "cord", "circle",
            Finish(Cap.VELVET, 0x760d32, 0xe2a76b, Voice.CLOTH, 320)),
        "p04" to Recipe("malachite", "Малахит", "emerald", "circle",
            Finish(Cap.FACET, 0x065743, 0x87f1a4, Voice.ROCK, 623)),
        "p05" to Recipe("ivory", "Слоновая кость", "foil", "rounded",
            Finish(Cap.FOLD, 0xfff0cd, 0xb6864e, Voice.PORCELAIN, 1150)),
        "lofi" to Recipe("lamplight", "Свет лампы", "lamp", "rounded",
            Finish(Cap.LAMP, 0x632f2b, 0xffc47b, Voice.WOOD, 376)),
        "coast" to Recipe("seafoam", "Морская пена", "sail", "circle",
            Finish(Cap.LENS, 0x116991, 0x9ef7ff, Voice.WATER, 695)),
        "summer" to Recipe("petals", "Подсолнух", "sunflower", "circle",
            Finish(Cap.LEAF, 0x285637, 0xffce58, Voice.PORCELAIN, 1620)),
        "matsuri" to Recipe("washi", "Праздничная бумага", "lantern", "circle",
            Finish(Cap.LAMP, 0x992435, 0xffb871, Voice.PAPER, 853)),
        "p06" to Recipe("swiss", "Швейцарская сетка", "ruler", "square",
            Finish(Cap.TYPE, 0x19191a, 0xef371e, Voice.PAPER, 1300)),
        "p07" to Recipe("matte", "Матовый диск", "splice", "circle",
            Finish(Cap.RECORD, 0x303033, 0xe9e9ec, Voice.LATCH, 277)),
        "p08" to Recipe("letterpress", "Тиснение", "nib", "rounded",
            Finish(Cap.FOLD, 0xfcf8e8, 0x406592, Voice.PAPER, 1650)),
        "p09" to Recipe("bauhaus", "Геометрия Баухауса", "bau", "square",
            Finish(Cap.TYPE, 0x0b3e76, 0xf9b817, Voice.WOOD, 810)),
        "p10" to Recipe("pebble", "Галька", "sand", "circle",
            Finish(Cap.STONE, 0x51473d, 0xccc4a1, Voice.ROCK, 278)),
        "p11" to Recipe("wood", "Влажное дерево", "fern", "circle",
            Finish(Cap.GRAIN, 0x412921, 0x87d589, Voice.WOOD, 255)),
        "p12" to Recipe("bubble", "Глубина", "current", "circle",
            Finish(Cap.LENS, 0x005573, 0x82f8ff, Voice.WATER, 420)),
        "p13" to Recipe("sakura", "Фарфор с сакурой", "bloom", "circle",
            Finish(Cap.LACQUER, 0x821f42, 0xe29d82, Voice.PORCELAIN, 2100)),
        "p14" to Recipe("sandstone", "Песчаник", "dunes", "circle",
            Finish(Cap.STONE, 0xfebb73, 0xb75128, Voice.ROCK, 405)),
        "p15" to Recipe("leaf", "Лист", "vine", "rounded",
            Finish(Cap.LEAF, 0x175637, 0x9ee469, Voice.CLOTH, 641)),
        "p16" to Recipe("plasma", "Плазма", "jet", "circle",
            Finish(Cap.ORBIT, 0x50265c, 0xef91f9, Voice.CHIP, 811)),
        "p17" to Recipe("satellite", "Орбитальный модуль", "ring_dual", "circle",
            Finish(Cap.ORBIT, 0x1e3558, 0xfdb556, Voice.STEEL, 946)),
        "p18" to Recipe("starlight", "Звёздный свет", "stars", "circle",
            Finish(Cap.ORBIT, 0x122034, 0xb1eeff, Voice.GLASS, 3230)),
        "p19" to Recipe("frost", "Морозное стекло", "curtain", "rounded",
            Finish(Cap.LENS, 0x154458, 0x6dfbe9, Voice.GLASS, 2388)),
        "p20" to Recipe("impasto", "Масляная краска", "oil", "rounded",
            Finish(Cap.DAUB, 0x553525, 0xeebb67, Voice.PAPER, 380)),
        "p21" to Recipe("wash", "Пятно акварели", "wash", "circle",
            Finish(Cap.DAUB, 0xc8dfea, 0x217e95, Voice.WATER, 980)),
        "p22" to Recipe("sumi", "Японская печать", "sumi", "square",
            Finish(Cap.DAUB, 0x282421, 0xc02a22, Voice.PAPER, 571)),
        "p23" to Recipe("lead", "Витражная эмаль", "panes", "rounded",
            Finish(Cap.FACET, 0x2a3663, 0x5bdcdc, Voice.GLASS, 1650)),
        "p24" to Recipe("marble", "Белый мрамор", "column", "rounded",
            Finish(Cap.ARCH, 0xf7eddb, 0xb58b50, Voice.ROCK, 486)),
        "p25" to Recipe("cement", "Литой бетон", "slab", "square",
            Finish(Cap.TYPE, 0xc5bfb1, 0xf1642d, Voice.ROCK, 193)),
        "p26" to Recipe("cad", "Чертёж", "cad_measure", "square",
            Finish(Cap.TYPE, 0x18395b, 0x99dafe, Voice.CHIP, 1812)),
        "p27" to Recipe("filigree", "Чернёное серебро", "gothic_rail", "rounded",
            Finish(Cap.ARCH, 0x362843, 0xceb0ff, Voice.BRASS, 879)),
        "p28" to Recipe("patina", "Патинированная латунь", "groove", "circle",
            Finish(Cap.RECORD, 0x532f17, 0xffca74, Voice.LATCH, 388)),
        "p29" to Recipe("dash", "Синтвейв", "highway", "square",
            Finish(Cap.NEON, 0x311945, 0xff61c4, Voice.CHIP, 550)),
        "p30" to Recipe("bakelite", "Клавиши деки", "tape", "square",
            Finish(Cap.DECK, 0x24232a, 0xf4ae62, Voice.LATCH, 538)),
        "p31" to Recipe("pixel", "Пиксельные клавиши", "level", "square",
            Finish(Cap.PIXEL, 0xffe26e, 0xff6891, Voice.CHIP, 1262)),
        "p32" to Recipe("tunnel", "Световой тоннель", "tube", "rounded",
            Finish(Cap.NEON, 0x161830, 0x59eaff, Voice.CHIP, 2160)),
        "p33" to Recipe("fiber", "Оптоволокно", "fiber_line", "square",
            Finish(Cap.FACET, 0x253410, 0xd1ff48, Voice.STATIC, 1200)),
        "p34" to Recipe("uv", "Ультрафиолет", "violet_drop", "rounded",
            Finish(Cap.LENS, 0x4b176c, 0xf78bff, Voice.WATER, 1304)),
        "p35" to Recipe("sign", "Вывеска", "lanes", "rounded",
            Finish(Cap.NEON, 0x103757, 0x6bc6ff, Voice.CHIP, 1035)),
        "p36" to Recipe("noir", "Киносеребро", "film", "circle",
            Finish(Cap.DECK, 0x151515, 0xe7e8eb, Voice.LATCH, 720)),
        "p37" to Recipe("amber", "Янтарь", "sunset", "circle",
            Finish(Cap.LAMP, 0x873612, 0xffcd72, Voice.BRASS, 669)),
        "p38" to Recipe("pearl", "Жемчужина", "dream_cloud", "circle",
            Finish(Cap.STONE, 0xecd9fb, 0x976cad, Voice.GLASS, 2740)),
        "p39" to Recipe("horizon", "Горизонт", "summit", "rounded",
            Finish(Cap.FOLD, 0x123446, 0x8ed6e0, Voice.PAPER, 985)),
        "p40" to Recipe("crystal", "Хрустальная линза", "fluid", "circle",
            Finish(Cap.LENS, 0x2d567a, 0xb9edff, Voice.GLASS, 1917)),
        "p41" to Recipe("prism", "Спектральная призма", "spectrum_light", "rounded",
            Finish(Cap.FACET, 0xcad5ff, 0xf69be9, Voice.GLASS, 3620)),
        "p42" to Recipe("toffee", "Карамель", "candy", "circle",
            Finish(Cap.DROP, 0xc20752, 0xffa6d3, Voice.RUBBER, 780)),
        "p43" to Recipe("pigment", "Цветовые поля", "field", "rounded",
            Finish(Cap.TYPE, 0xffc13b, 0xef4231, Voice.RUBBER, 477)),
        "p44" to Recipe("leather", "Кожаный переплёт", "bookmark", "rounded",
            Finish(Cap.PATCH, 0x4b2618, 0xe9b26d, Voice.WOOD, 525)),
        "p45" to Recipe("album", "Архивная бумага", "photo", "square",
            Finish(Cap.FOLD, 0xf4dbb8, 0xb38154, Voice.PAPER, 1110)),
        "p46" to Recipe("glaze", "Глазурь", "cobalt", "circle",
            Finish(Cap.DROP, 0xfff9ee, 0x2652a0, Voice.PORCELAIN, 2645)),
        "p47" to Recipe("cashmere", "Кашемир", "stitch", "rounded",
            Finish(Cap.PATCH, 0x904437, 0xfddcaa, Voice.CLOTH, 910)),
        "p48" to Recipe("mercury", "Жидкий хром", "silver", "rounded",
            Finish(Cap.SWITCH, 0xd1dce9, 0xffffff, Voice.STEEL, 2520)),
        "p49" to Recipe("obsidian", "Обсидиан", "lava", "rounded",
            Finish(Cap.COAL, 0x39211d, 0xff8840, Voice.EMBER, 318)),
        "p50" to Recipe("glitch", "Разрыв сигнала", "signal", "square",
            Finish(Cap.PIXEL, 0x242731, 0x82f8fc, Voice.STATIC, 2530))
    )
    val finishes = recipes.values.map { it.face to it.label }
    private val materials = recipes.values.associateBy { it.face }
    fun profile(face: String) = materials[face]?.finish
    fun defaultShape(finish: String) = materials[finish]?.shape
    fun custom(key: String) = key in materials

    /** Material-specific compression while a key is held. Motion settings are
     * applied by PlayerButton; the numbers never change the interactive hitbox. */
    fun pressScale(finish: String): Pair<Float, Float> = when (finish) {
        "deco", "cad", "swiss", "bauhaus", "pixel", "cement" -> .97f to .97f
        "lathe", "patina", "mercury", "satellite" -> .95f to .95f
        "velvet", "cashmere" -> .97f to .87f
        "malachite", "marble", "pebble", "sandstone" -> .98f to .94f
        "ivory", "letterpress", "album", "washi", "sumi" -> .98f to .96f
        "bubble", "seafoam", "crystal", "toffee" -> .95f to .88f
        "leaf", "wood", "sakura", "petals" -> .90f to .97f
        "plasma", "uv", "fiber", "frost", "tunnel" -> .91f to .91f
        "bakelite", "leather", "glaze", "noir" -> .96f to .90f
        "matte", "lead", "filigree", "obsidian" -> .975f to .95f
        "amber", "horizon", "lamplight", "pearl" -> .93f to .96f
        "wash", "impasto", "pigment" -> 1f to .90f
        "prism", "starlight", "sign", "dash", "glitch" -> .90f to .96f
        else -> .94f to .94f
    }

    fun style(t: AppTheme): AppTheme {
        val recipe = recipes[t.id] ?: return t
        return t.copy(controlFinish = recipe.face, progressStyle = recipe.track, buttonShape = recipe.shape)
    }

    val tracks = listOf(
        "gothic_rail" to "Стрельчатая вязь", "cad_measure" to "Размерная линия",
        "fiber_line" to "Световод", "violet_drop" to "Капля ультрафиолета",
        "dream_cloud" to "Жемчужный туман", "bookmark" to "Закладка",
        "foil" to "Фольга",
        "splice" to "Склейка",
        "nib" to "Перо",
        "jet" to "Плазменный след",
        "column" to "Колонна",
        "slab" to "Монолит",
        "tube" to "Неоновая трубка",
        "lanes" to "Вывески",
        "sunset" to "Дорожка солнца",
        "summit" to "Высотная отметка",
        "field" to "Цветовая граница",
        "cobalt" to "Фарфоровая плитка",

        "sail" to "Парусник на волнах", "lava" to "Лава", "emerald" to "Изумруд",
        "inlay" to "Инкрустация", "cord" to "Ювелирный шнур", "fader" to "Фейдер",
        "lamp" to "Огонёк", "sunflower" to "Подсолнух", "lantern" to "Фонарик",
        "ruler" to "Линейка", "bau" to "Баухаус", "sand" to "Сад камней",
        "fern" to "Папоротник", "current" to "Течение", "bloom" to "Сакура",
        "dunes" to "Барханы", "vine" to "Побег", "stars" to "Созвездие",
        "curtain" to "Полярное сияние", "oil" to "Мазок", "wash" to "Акварель",
        "sumi" to "Кисть и печать", "panes" to "Стёкла", "groove" to "Дорожка пластинки",
        "highway" to "Шоссе", "tape" to "Магнитная лента", "level" to "Уровень",
        "fluid" to "Жидкость", "film" to "Киноплёнка", "spectrum_light" to "Спектр света",
        "candy" to "Леденец", "photo" to "Фотоальбом", "stitch" to "Стежки",
        "silver" to "Жидкое серебро", "signal" to "Сигнал"
    )
    val trackKeys = tracks.map { it.first }.toSet()
    val animated = setOf("fiber_line", "violet_drop", "dream_cloud","jet","sunset","tube","sail", "lava", "curtain", "current", "fluid", "lamp", "silver", "signal")
    val linear = setOf("champagne_bubbles", "impasto", "watercolour", "drafting", "tape_levels", "book_pages", "rain_glass", "loom", "portico", "syrup", "headlights", "reflection", "silver_thread", "forest_air", "sakura_drift", "dune_light", "fronds",
        "tide", "wind_petals", "fan_rays", "brush", "vaults", "ridge", "star_map", "reed", "caustics", "curtains", "quanta")
}
