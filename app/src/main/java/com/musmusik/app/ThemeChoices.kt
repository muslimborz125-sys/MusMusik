package com.musmusik.app

/** Human readable labels for every selectable theme component. */
object ThemeChoices {

    val playerLayouts: List<Pair<String, String>> = StudioCollection.layouts + listOf(
        AppTheme.LAYOUT_CLASSIC to "Классика",
        AppTheme.LAYOUT_MINIMAL to "Минимализм",
        AppTheme.LAYOUT_HERO to "Крупная обложка",
        AppTheme.LAYOUT_VINYL to "Винил",
        AppTheme.LAYOUT_CIRCLE to "Круглая сцена",
        AppTheme.LAYOUT_CINEMATIC to "Кинематограф",
        AppTheme.LAYOUT_SPLIT to "Асимметрия",
        AppTheme.LAYOUT_COMPACT to "Компактный",
        AppTheme.LAYOUT_GLASS to "Стекло",
        AppTheme.LAYOUT_POSTER to "Постер",
        AppTheme.LAYOUT_MAGAZINE to "Журнал",
        AppTheme.LAYOUT_CASSETTE to "Кассета"
    )

    val progressStyles: List<Pair<String, String>> = listOf(
        AppTheme.PROGRESS_GRADIENT to "Градиент",
        AppTheme.PROGRESS_THIN to "Тонкая линия",
        AppTheme.PROGRESS_GLOW to "Свечение",
        AppTheme.PROGRESS_THICK to "Толстая",
        AppTheme.PROGRESS_MOVING to "Бегущий блик",
        AppTheme.PROGRESS_WAVE to "Волна",
        AppTheme.PROGRESS_SPECTRUM to "Спектр",
        AppTheme.PROGRESS_RING to "Круговой прогресс",
        AppTheme.PROGRESS_BLOCKS to "Блоки",
        AppTheme.PROGRESS_NEON to "Неон",
        AppTheme.PROGRESS_GLASS to "Стекло",
        AppTheme.PROGRESS_GRADIENT_TWO to "Два тона",
        AppTheme.PROGRESS_PULSE to "Пульсация",
        AppTheme.PROGRESS_BLOCKS_DYNAMIC to "Блоки динамические",
        AppTheme.PROGRESS_RING_DUAL to "Кольца двойные",
        AppTheme.PROGRESS_WAVE_ANIMATED to "Волна анимированная",
        AppTheme.PROGRESS_SPECTRUM_RADAR to "Спектр радар",
        AppTheme.PROGRESS_MINIMAL_LINE to "Тонкая линия минимализм"
    ) + Atelier.tracks

    val visualizers: List<Pair<String, String>> = listOf(
        "meter" to "Стрелочные индикаторы",
        "champagne_bubbles" to "Пузырьки шампанского", "impasto" to "Масляные мазки",
        "watercolour" to "Акварельные пятна", "drafting" to "Чертёж частот",
        "tape_levels" to "Лампы магнитофона", "book_pages" to "Страницы",
        "rain_glass" to "Капли на оконном стекле", "dream_veil" to "Жемчужные дуги",
        "loom" to "Частотные нити", "portico" to "Колоннада", "syrup" to "Капли",
        "headlights" to "Световые следы", "reflection" to "Отражение",
        "chrome_arc" to "Стальные дуги", "facets" to "Световые призмы", "jets" to "Струи",
        "silver_thread" to "Серебряная нить", "sand_garden" to "Борозды на песке",
        "forest_air" to "Туман у водопада", "deep_current" to "Подводные лучи",
        "sakura_drift" to "Цветение", "dune_light" to "Марево над дюнами",
        "fronds" to "Молодые побеги",
        "tide" to "Морская волна", "wind_petals" to "Лепестки на ветру",
        "festival" to "Фейерверки", "fan_rays" to "Веер лучей",
        "silk_rings" to "Мягкие кольца", "mineral" to "Прожилки камня",
        "brush" to "Штрихи тушью", "vaults" to "Своды", "flames" to "Пламя",
        "ridge" to "Горный рельеф", "star_map" to "Созвездие", "reed" to "Травы",
        "filaments" to "Световые волокна",
        "caustics" to "Блики воды", "curtains" to "Сияние", "quanta" to "Пиксельный спектр",
        AppTheme.VIS_BARS to "Столбики",
        AppTheme.VIS_MIRROR to "Зеркальные столбики",
        AppTheme.VIS_CIRCLE to "Круг",
        AppTheme.VIS_RADIAL to "Радиальные лучи",
        AppTheme.VIS_RINGS to "Кольца",
        AppTheme.VIS_WAVE to "Волна",
        AppTheme.VIS_LIQUID to "Жидкость",
        AppTheme.VIS_PARTICLES to "Частицы",
        AppTheme.VIS_SHAPES to "Фигуры",
        AppTheme.VIS_LINES to "Линии",
        AppTheme.VIS_SPECTRUM_WAVE to "Спектр-волна",
        AppTheme.VIS_AMBIENT to "Эмбиент",
        AppTheme.VIS_OFF to "Выключен",
        AppTheme.VIS_AMBIENT_NOVA to "Амбиент Нова",
        AppTheme.VIS_BASS_HIT to "Удар баса",
        AppTheme.VIS_FREQUENCY_BAND to "Частотный ряд",
        AppTheme.VIS_SPATIAL_3D to "3D Спектр",
        AppTheme.VIS_WAVE_PARTICLE to "Волна-Частица",
        AppTheme.VIS_GRADIENT_RIPPLES to "Круги на воде",
        AppTheme.VIS_DIAMOND_PATTERN to "Ромбы",
        AppTheme.VIS_HEART_BEAT to "Удар сердца"
    )

    val coverStyles: List<Pair<String, String>> = listOf(
        AppTheme.COVER_STYLE_PLAIN to "Плоская",
        AppTheme.COVER_STYLE_ROUNDED to "Скруглённая",
        AppTheme.COVER_STYLE_CIRCLE to "Круглая",
        AppTheme.COVER_STYLE_VINYL to "Винил",
        AppTheme.COVER_STYLE_FRAME to "Декоративная рамка",
        AppTheme.COVER_STYLE_METAL to "Металл",
        AppTheme.COVER_STYLE_GLASS to "Стекло",
        AppTheme.COVER_STYLE_FLOATING to "Парящая",
        AppTheme.COVER_STYLE_MASK to "Маска",
        AppTheme.COVER_STYLE_CINEMA to "Кинематограф",
        AppTheme.COVER_STYLE_HEX to "Шестигранник",
        AppTheme.COVER_STYLE_GEM to "Кристалл",
        AppTheme.COVER_STYLE_ART_DECO to "Ар-деко",
        AppTheme.COVER_STYLE_ART_ORGANIC to "Органика",
        AppTheme.COVER_STYLE_ART_STAINED to "Витраж",
        AppTheme.COVER_STYLE_ART_GEOMETRIC to "Геометрия",
        AppTheme.COVER_STYLE_ART_WATERCOLOR to "Акварель",
        AppTheme.COVER_STYLE_ART_OIL to "Масляная живопись",
        AppTheme.COVER_STYLE_ART_PIXEL to "Пиксель-арт",
        AppTheme.COVER_STYLE_ART_GLASS_BLOCK to "Стекло-мозаика",
        AppTheme.COVER_STYLE_ART_MOSAIC to "Мозаика",
        AppTheme.COVER_STYLE_ART_BLUR to "Размытие",
        AppTheme.COVER_STYLE_ART_GRAD_OVERLAY to "Тонирование",
        "lancet" to "Стрельчатая арка", "print" to "Фотокарточка",
        "enso" to "Рисунок тушью", "tape_deck" to "Кассета", "stitched" to "Нашивка"
    )

    val animations: List<Pair<String, String>> = listOf(
        AppTheme.ANIM_MINIMAL to "Сдержанная",
        AppTheme.ANIM_SMOOTH to "Плавная",
        AppTheme.ANIM_DYNAMIC to "Динамичная",
        AppTheme.ANIM_CINEMATIC to "Кинематографичная",
        AppTheme.ANIM_ENERGETIC to "Энергичная",
        AppTheme.ANIM_OFF to "Без анимации",
        AppTheme.ANIM_PULSE to "Пульсация",
        AppTheme.ANIM_SPRING to "Пружиновая"
    )

    val cards: List<Pair<String, String>> = listOf(
        AppTheme.CARD_GLASS to "Стекло",
        AppTheme.CARD_FLAT to "Плоская",
        AppTheme.CARD_OUTLINE to "Контур",
        AppTheme.CARD_SOLID to "Сплошная",
        AppTheme.CARD_ELEVATED to "Объёмная",
        AppTheme.CARD_TICKET to "Билет",
        AppTheme.CARD_SHARP to "Острые углы",
        AppTheme.CARD_PILL to "Капсула",
        AppTheme.CARD_MAGAZINE to "Журнальная"
    )

    val finishes = listOf(
        "auto" to "По макету", "ink" to "Минимализм", "brass" to "Латунь",
        "metal" to "Алюминий", "lens" to "Линза", "neon" to "Неон",
        "enamel" to "Фарфор", "arcade" to "Аркада", "thread" to "Вышивка",
        "opal" to "Перламутр", "vinyl" to "Пластинка"
    ) + Atelier.finishes

    val typography: List<Pair<String, String>> = listOf(
        AppTheme.FONT_SANS to "Sans",
        AppTheme.FONT_SERIF to "Serif",
        AppTheme.FONT_MONO to "Mono",
        AppTheme.FONT_CONDENSED to "Condensed",
        AppTheme.FONT_DISPLAY to "Display · Prata",
        AppTheme.FONT_ROUNDED to "Rounded · Marmelad",
        "russo" to "Russo One"
    )

    val backgrounds: List<Pair<String, String>> = StudioCollection.scenes + listOf(
        "neutral" to "Нейтральная бумага", "silver_lines" to "Серебряные линии", "vaults" to "Соборные своды",
        AppTheme.BG_GRADIENT to "Градиент",
        AppTheme.BG_MESH to "Меш",
        AppTheme.BG_NEBULA to "Туманность",
        AppTheme.BG_STARS to "Звёзды",
        AppTheme.BG_AURORA to "Сияние",
        AppTheme.BG_MARBLE to "Мрамор",
        AppTheme.BG_DECO to "Ар-деко",
        AppTheme.BG_INK to "Тушь",
        AppTheme.BG_SAKURA to "Сакура",
        AppTheme.BG_FOREST to "Лес",
        AppTheme.BG_OCEAN to "Океан",
        AppTheme.BG_RAIN to "Дождь",
        AppTheme.BG_NEON_CITY to "Неоновый город",
        AppTheme.BG_VINYL to "Винил",
        AppTheme.BG_FILM to "Плёнка",
        AppTheme.BG_BLUEPRINT to "Чертёж",
        AppTheme.BG_CONCRETE to "Бетон",
        AppTheme.BG_LIBRARY to "Библиотека",
        AppTheme.BG_PAPER to "Бумага",
        AppTheme.BG_LIQUID to "Жидкость",
        AppTheme.BG_SYNTH to "Синтвейв",
        AppTheme.BG_PIXEL to "Пиксели",
        AppTheme.BG_GOTHIC to "Готика",
        AppTheme.BG_OIL to "Живопись",
        AppTheme.BG_WATERCOLOR to "Акварель",
        AppTheme.BG_DESERT to "Пустыня",
        AppTheme.BG_SNOW to "Снег",
        AppTheme.BG_CASSETTE to "Кассета",
        AppTheme.BG_STUDIO to "Студия",
        AppTheme.BG_BAROQUE to "Барокко",
        AppTheme.BG_ZEN to "Дзен",
        AppTheme.BG_COSMOS to "Космос",
        AppTheme.BG_FIRE to "Огонь",
        AppTheme.BG_CANDY to "Конфеты",
        AppTheme.BG_SWISS to "Швейцарский",
        AppTheme.BG_BLACK to "Чёрный",
        AppTheme.BG_HOLO to "Голография",
        AppTheme.BG_CERAMIC to "Керамика",
        AppTheme.BG_WOOD to "Дерево",
        AppTheme.BG_TEXTILE to "Текстиль",
        AppTheme.BG_CHROME to "Хром",
        AppTheme.BG_STAINED to "Витраж",
        AppTheme.BG_BOTANICAL to "Ботаника",
        AppTheme.BG_MONOLITH to "Монолит",
        AppTheme.BG_GEOMETRIC to "Геометрия",
        AppTheme.BG_NOISE to "Шум"
    )

    val textures: List<Pair<String, String>> = listOf(
        AppTheme.TEX_NONE to "Без текстуры",
        AppTheme.TEX_GRAIN to "Зерно",
        AppTheme.TEX_PAPER to "Бумага",
        AppTheme.TEX_CANVAS to "Холст",
        AppTheme.TEX_SCANLINES to "Скан-линии",
        AppTheme.TEX_DOTS to "Точки",
        AppTheme.TEX_GRID to "Сетка",
        AppTheme.TEX_BRUSH to "Мазки",
        AppTheme.TEX_FIBER to "Волокно"
    )

    val decorations: List<Pair<String, String>> = listOf(
        AppTheme.DECO_NONE to "Без декора",
        AppTheme.DECO_FRAME to "Рамка",
        AppTheme.DECO_DECO_CORNERS to "Уголки ар-деко",
        AppTheme.DECO_STARS to "Звёзды",
        AppTheme.DECO_PETALS to "Лепестки",
        AppTheme.DECO_RAIN to "Дождь",
        AppTheme.DECO_ORNAMENT to "Орнамент",
        AppTheme.DECO_LINES to "Линии",
        AppTheme.DECO_CIRCLES to "Круги",
        AppTheme.DECO_VINES to "Лианы",
        AppTheme.DECO_CIRCUIT to "Схема",
        AppTheme.DECO_HALFTONE to "Полутон",
        AppTheme.DECO_WAVES to "Волны",
        AppTheme.DECO_CROSS to "Кресты",
        AppTheme.DECO_BORDER_DOUBLE to "Двойная рамка"
    )

    val libraryLayouts: List<Pair<String, String>> = listOf(
        AppTheme.LIB_LIST to "Список",
        AppTheme.LIB_COMPACT to "Компактный список",
        AppTheme.LIB_CARDS to "Карточки",
        AppTheme.LIB_GRID to "Сетка",
        AppTheme.LIB_GALLERY to "Галерея",
        AppTheme.LIB_ART to "Крупное искусство",
        AppTheme.LIB_MINIMAL to "Минимализм"
    )

    val miniStyles = listOf("dock" to "Компактная", "float" to "Плавающая", "glass" to "Стекло",
        "pulse" to "Спектр", "strip" to "Полоса", "sleeve" to "Крупная обложка", "gradient" to "Градиент")
    val positions = listOf("bottom" to "Внизу", "top" to "Наверху")

    val coverSizes: List<Pair<String, String>> = listOf(
        AppTheme.COVER_SIZE_AUTO to "Авто",
        AppTheme.COVER_SIZE_SMALL to "Маленькая",
        AppTheme.COVER_SIZE_MEDIUM to "Средняя",
        AppTheme.COVER_SIZE_LARGE to "Большая"
    )

    val densities: List<Pair<String, String>> = listOf(
        AppTheme.DENSITY_COMPACT to "Плотная",
        AppTheme.DENSITY_COMFORTABLE to "Комфортная",
        AppTheme.DENSITY_SPACIOUS to "Просторная"
    )

    val buttonShapes: List<Pair<String, String>> = listOf(
        AppTheme.SHAPE_CIRCLE to "Круглые",
        AppTheme.SHAPE_ROUNDED to "Скруглённые",
        AppTheme.SHAPE_SQUARE to "Квадратные"
    )

    val aligns: List<Pair<String, String>> = listOf(
        AppTheme.ALIGN_START to "Слева",
        AppTheme.ALIGN_CENTER to "По центру",
        AppTheme.ALIGN_END to "Справа"
    )

    fun label(list: List<Pair<String, String>>, value: String): String =
        list.firstOrNull { it.first == value }?.second ?: value

    fun indexOf(list: List<Pair<String, String>>, value: String): Int =
        list.indexOfFirst { it.first == value }.let { if (it < 0) 0 else it }
}
