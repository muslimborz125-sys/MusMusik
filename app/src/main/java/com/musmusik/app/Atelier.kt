package com.musmusik.app

/**
 * Preset assignments are made once. The renderer uses the saved component keys,
 * so duplicating, exporting or remixing a design does not lose its material.
 */
internal object Atelier {
    private data class Recipe(val face: String, val label: String, val track: String, val shape: String = "rounded")
    private val recipes = linkedMapOf(
        "p01" to Recipe("deco", "Чёрная эмаль", "inlay", "square"),
        "p02" to Recipe("lathe", "Точёный алюминий", "fader", "circle"),
        "p03" to Recipe("velvet", "Бархат", "cord", "circle"),
        "p04" to Recipe("malachite", "Малахит", "emerald", "circle"),
        "p05" to Recipe("ivory", "Слоновая кость", "thin"),
        "lofi" to Recipe("lamplight", "Свет лампы", "lamp"),
        "coast" to Recipe("seafoam", "Морская пена", "sail", "circle"),
        "summer" to Recipe("petals", "Подсолнух", "sunflower", "circle"),
        "matsuri" to Recipe("washi", "Праздничная бумага", "lantern", "circle"),
        "p06" to Recipe("swiss", "Швейцарская сетка", "ruler", "square"),
        "p07" to Recipe("matte", "Матовый диск", "thin", "circle"),
        "p08" to Recipe("letterpress", "Тиснение", "minimal_line"),
        "p09" to Recipe("bauhaus", "Геометрия Баухауса", "bau", "square"),
        "p10" to Recipe("pebble", "Галька", "sand", "circle"),
        "p11" to Recipe("wood", "Влажное дерево", "fern", "circle"),
        "p12" to Recipe("bubble", "Глубина", "current", "circle"),
        "p13" to Recipe("sakura", "Фарфор с сакурой", "bloom", "circle"),
        "p14" to Recipe("sandstone", "Песчаник", "dunes", "circle"),
        "p15" to Recipe("leaf", "Лист", "vine"),
        "p16" to Recipe("plasma", "Плазма", "moving", "circle"),
        "p17" to Recipe("satellite", "Орбитальный модуль", "ring_dual", "circle"),
        "p18" to Recipe("starlight", "Звёздный свет", "stars", "circle"),
        "p19" to Recipe("frost", "Морозное стекло", "curtain"),
        "p20" to Recipe("impasto", "Масляная краска", "oil"),
        "p21" to Recipe("wash", "Пятно акварели", "wash", "circle"),
        "p22" to Recipe("sumi", "Японская печать", "sumi", "square"),
        "p23" to Recipe("lead", "Витражная эмаль", "panes"),
        "p24" to Recipe("marble", "Белый мрамор", "inlay"),
        "p25" to Recipe("cement", "Литой бетон", "blocks", "square"),
        "p26" to Recipe("cad", "Чертёж", "ruler", "square"),
        "p27" to Recipe("filigree", "Чернёное серебро", "inlay"),
        "p28" to Recipe("patina", "Патинированная латунь", "groove", "circle"),
        "p29" to Recipe("dash", "Синтвейв", "highway", "square"),
        "p30" to Recipe("bakelite", "Клавиши деки", "tape", "square"),
        "p31" to Recipe("pixel", "Пиксельные клавиши", "level", "square"),
        "p32" to Recipe("tunnel", "Световой тоннель", "neon"),
        "p33" to Recipe("fiber", "Оптоволокно", "level", "square"),
        "p34" to Recipe("uv", "Ультрафиолет", "fluid"),
        "p35" to Recipe("sign", "Вывеска", "neon"),
        "p36" to Recipe("noir", "Киносеребро", "film", "circle"),
        "p37" to Recipe("amber", "Янтарь", "gradient_two", "circle"),
        "p38" to Recipe("pearl", "Жемчужина", "curtain", "circle"),
        "p39" to Recipe("horizon", "Горизонт", "thin"),
        "p40" to Recipe("crystal", "Хрустальная линза", "fluid", "circle"),
        "p41" to Recipe("prism", "Спектральная призма", "spectrum_light"),
        "p42" to Recipe("toffee", "Карамель", "candy", "circle"),
        "p43" to Recipe("pigment", "Цветовые поля", "gradient_two"),
        "p44" to Recipe("leather", "Кожаный переплёт", "cord"),
        "p45" to Recipe("album", "Архивная бумага", "photo", "square"),
        "p46" to Recipe("glaze", "Глазурь", "fluid", "circle"),
        "p47" to Recipe("cashmere", "Кашемир", "stitch"),
        "p48" to Recipe("mercury", "Жидкий хром", "silver"),
        "p49" to Recipe("obsidian", "Обсидиан", "lava"),
        "p50" to Recipe("glitch", "Разрыв сигнала", "signal", "square")
    )
    val finishes = recipes.values.map { it.face to it.label }
    private val materials = finishes.map { it.first }.toSet()
    fun defaultShape(finish: String) = recipes.values.firstOrNull { it.face == finish }?.shape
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
        "wash", "impasto", "pigment" -> 1.015f to .90f
        "prism", "starlight", "sign", "dash", "glitch" -> .90f to .96f
        else -> .94f to .94f
    }

    fun style(t: AppTheme): AppTheme {
        val recipe = recipes[t.id] ?: return t
        return t.copy(controlFinish = recipe.face, progressStyle = recipe.track, buttonShape = recipe.shape)
    }

    val tracks = listOf(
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
    val animated = setOf("sail", "lava", "curtain", "current", "fluid", "lamp", "silver", "signal")
    val linear = setOf("silver_thread", "forest_air", "sakura_drift", "dune_light", "fronds",
        "tide", "wind_petals", "fan_rays", "brush", "vaults", "ridge", "star_map", "reed", "caustics", "curtains", "quanta")
}
