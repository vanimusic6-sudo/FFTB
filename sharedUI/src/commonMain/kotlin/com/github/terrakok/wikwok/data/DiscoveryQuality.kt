package com.github.terrakok.wikwok.data

import kotlin.random.Random

/** Editorial starting points, not a fixed feed: each batch also searches a rotating
 * subject for new material. These titles are resolved through MediaWiki redirects. */
internal object DiscoveryTopics {
    private val pairs = listOf(
        "Black hole" to "Чёрная дыра", "Octopus" to "Осьминоги", "Turing machine" to "Машина Тьюринга",
        "Antikythera mechanism" to "Антикитерский механизм", "Plate tectonics" to "Тектоника плит",
        "Fibonacci sequence" to "Числа Фибоначчи", "Northern lights" to "Полярное сияние",
        "Photosynthesis" to "Фотосинтез", "Quantum entanglement" to "Квантовая запутанность",
        "Roman concrete" to "Римский бетон", "Voyager 1" to "Вояджер-1", "Mantis shrimp" to "Ротоногие",
        "Optical illusion" to "Оптическая иллюзия", "Antibiotic resistance" to "Устойчивость к антибиотикам",
        "Enigma machine" to "Энигма", "Deep sea" to "Глубоководная зона",
        "Gravitational wave" to "Гравитационная волна", "Tardigrade" to "Тихоходки",
        "Möbius strip" to "Лист Мёбиуса", "Pompeii" to "Помпеи",
        "Superconductivity" to "Сверхпроводимость", "Echolocation" to "Эхолокация",
        "Great Barrier Reef" to "Большой Барьерный риф", "Babbage's Analytical Engine" to "Аналитическая машина",
        "Hubble Space Telescope" to "Хаббл (телескоп)", "Bioluminescence" to "Биолюминесценция",
        "Fractal" to "Фрактал", "Printing press" to "Печатный станок",
        "Lightning" to "Молния", "Memory (psychology)" to "Память (психология)",
        "Solar sail" to "Солнечный парус", "Mimicry" to "Мимикрия",
        "Archimedes' principle" to "Закон Архимеда", "Silk Road" to "Великий шёлковый путь",
        "Volcano" to "Вулкан", "Circadian rhythm" to "Циркадный ритм",
        "James Webb Space Telescope" to "Джеймс Уэбб (телескоп)", "Electric eel" to "Электрические угри",
        "Penrose triangle" to "Треугольник Пенроуза", "Rosetta Stone" to "Розеттский камень",
        "Maglev" to "Маглев", "Coral bleaching" to "Обесцвечивание кораллов",
        "Neutron star" to "Нейтронная звезда", "Evolution" to "Эволюция",
        "Chaos theory" to "Теория хаоса", "Göbekli Tepe" to "Гёбекли-Тепе",
        "Hydrothermal vent" to "Гидротермальный источник", "Human brain" to "Головной мозг человека",
        "Exoplanet" to "Экзопланета", "Carnivorous plant" to "Хищные растения",
        "Game theory" to "Теория игр", "Terracotta Army" to "Терракотовая армия",
        "Laser" to "Лазер", "DNA" to "Дезоксирибонуклеиновая кислота",
        "Dark matter" to "Тёмная материя", "Migration (ecology)" to "Миграция животных",
        "Fourier transform" to "Преобразование Фурье", "Antikythera mechanism" to "Антикитерский механизм",
        "Biosphere" to "Биосфера", "Placebo" to "Плацебо",
        "Space elevator" to "Космический лифт", "Mycelium" to "Мицелий",
        "Cryptography" to "Криптография", "Machu Picchu" to "Мачу-Пикчу",
        "Thermoelectric effect" to "Термоэлектрические явления", "Synesthesia" to "Синестезия",
        "Pulsar" to "Пульсар", "Endosymbiont theory" to "Теория симбиогенеза",
        "Golden ratio" to "Золотое сечение", "Steam engine" to "Паровая машина",
        "Ocean current" to "Морское течение", "Immune system" to "Иммунная система",
        "Space colonization" to "Колонизация космоса", "Bacterial communication" to "Чувство кворума",
        "Information theory" to "Теория информации", "Ancient Egyptian technology" to "Технологии Древнего Египта",
        "Nuclear fusion" to "Термоядерный синтез", "Neuroplasticity" to "Нейропластичность",
        "Astrobiology" to "Астробиология", "Cuttlefish" to "Каракатицы",
        "Topology" to "Топология", "History of writing" to "История письменности",
        "Aerodynamics" to "Аэродинамика", "Dream" to "Сновидение"
    ).distinct()
    private val themes = listOf(
        "space exploration" to "исследование космоса", "animal adaptations" to "приспособления животных",
        "history of inventions" to "история изобретений", "archaeology ancient civilizations" to "археология древних цивилизаций",
        "natural phenomena" to "природные явления", "human perception" to "восприятие человека",
        "computer science algorithms" to "информатика алгоритмы", "oceanography" to "океанология",
        "optics physics" to "оптика физика", "evolutionary biology" to "эволюционная биология",
        "materials science" to "материаловедение", "geology" to "геология",
        "mathematical paradox" to "математический парадокс", "history of science" to "история науки",
        "neuroscience" to "нейробиология", "robotics" to "робототехника",
        "meteorology atmospheric phenomena" to "атмосферные явления метеорология",
        "animal sensory systems" to "органы чувств животных", "industrial design inventions" to "промышленный дизайн изобретения",
        "history of medicine discoveries" to "история медицины открытия", "astronomical observations" to "астрономические наблюдения",
        "unusual chemical compounds" to "необычные химические соединения", "paleontology fossils" to "палеонтология ископаемые",
        "human cognition memory" to "когнитивная психология память", "architecture engineering" to "архитектура инженерия",
        "ancient languages writing systems" to "древние языки письменность", "marine ecosystems" to "морские экосистемы",
        "sound acoustics" to "звук акустика", "renewable energy technology" to "возобновляемая энергетика технологии",
        "planetary geology" to "планетология геология", "insect behaviour" to "поведение насекомых",
        "cryptography information security" to "криптография история", "mathematics geometry" to "математика геометрия",
        "human physiology" to "физиология человека", "archaeological discoveries" to "археологические открытия",
        "scientific instruments" to "научные приборы", "optical phenomena" to "оптические явления",
        "microbiology symbiosis" to "микробиология симбиоз", "transport engineering history" to "история транспорта инженерия",
        "music acoustics instruments" to "музыкальные инструменты акустика", "earth science minerals" to "минералогия науки о Земле",
        "climate science ice ages" to "климатология ледниковые периоды", "mathematical logic" to "математическая логика",
        "ecology adaptation" to "экология адаптация", "human visual perception" to "зрительное восприятие",
        "materials engineering alloys" to "сплавы материаловедение"
    )
    // Installation-specific shuffled decks; walk through the deck without
    // repeating a seed until a complete cycle. A new cycle uses a new order.
    fun titles(language: Language, turn: Int, seed: Int = 0): List<String> {
        if (language.code !in setOf("en", "ru")) return emptyList()
        val batch = 10
        val batches = (pairs.size + batch - 1) / batch
        val cycle = turn / batches
        val deck = pairs.shuffled(Random(seed xor (cycle * 1009)))
        return deck.drop((turn % batches) * batch).take(batch)
            .map { if (language.code == "ru") it.second else it.first }
    }
    fun theme(language: Language, turn: Int, seed: Int = 0): String? {
        val cycle = turn / themes.size
        val theme = themes.shuffled(Random(seed xor (cycle * 7919)))[turn % themes.size]
        return if (language.code == "ru") theme.second else if (language.code == "en") theme.first else null
    }
    fun topicOffset(turn: Int, seed: Int): Int = Random(seed xor (turn * 104729)).nextInt(0, 6) * 18

}

private val lowValueTitle = Regex(
    "^(list of|lists of|timeline of|index of|outline of|season |category:|template:|список |списки |перечень |шаблон:|категория:|хронология )|" +
        "(\\(disambiguation\\)|\\(значения\\)|school district|electoral district|railway station|municipal council|football season|избирательный округ|сельское поселение)$",
    RegexOption.IGNORE_CASE
)
private val lowValueLead = Regex(
    "\\b(is|was) (a|an) (unincorporated community|village|municipality|civil parish|school district|electoral district|railway station|football club)\\b|" +
        "(^|[—–-] )((бывшее )?село|деревня|посёлок|поселок|муниципалитет|сельское поселение|железнодорожная станция|футбольный клуб)\\s+(в|на|из)",
    RegexOption.IGNORE_CASE
)
private val lowValueCategory = Regex(
    "(^|:)(villages in |populated places in |civil parishes |school districts |electoral districts |railway stations in |football clubs in |elections in |local elections |schools in |" +
        "населённые пункты |населенные пункты |сельские поселения |избирательные округа |железнодорожные станции |футбольные клубы |выборы в |школы )",
    RegexOption.IGNORE_CASE
)

private val directoryLead = Regex("^(?:[^.!?]{0,100}?)(?:is|was) (?:a|an) (?:[a-z ]{0,30})(?:footballer|cricketer|politician|road|highway|bus route|school|company|television episode)\\b|(?:—|–)\\s*(?:[а-яё]+\\s+){0,3}(?:футболист|хоккеист|политик|автодорога|автобусный маршрут|эпизод телесериала)\\b", RegexOption.IGNORE_CASE)
private val explanationSignal = Regex("because|discovered|phenomenon|process|mechanism|theory|experiment|invention|principle|adaptation|allows|causes|due to|consists of|originated|evolved|remarkable|потому|явление|механизм|процесс|теори|эксперимент|изобрет|принцип|адаптац|позволя|приводит|вследствие|благодаря|обнаружен|возникает|состоит|необычн|отличается", RegexOption.IGNORE_CASE)
private fun explanationHits(a: WikipediaArticle) = explanationSignal.findAll(a.extract.take(1000)).take(5).count()

/** Quality is separate from user preference. Search deliberately bypasses this gate. */
internal fun discoveryEligible(a: WikipediaArticle, curated: Boolean = false): Boolean {
    if (a.source.isRss) return a.title.length >= 12 && a.extract.length >= 65 && !lowValueTitle.containsMatchIn(a.title)
    if (a.thumbnail.isNullOrBlank() || a.title.length < 2 || a.extract.length < 150) return false
    if (lowValueTitle.containsMatchIn(a.title)) return false
    if (a.source == EducationSource.WIKIPEDIA && !curated) {
        if (lowValueLead.containsMatchIn(a.extract.take(300)) ||
            a.categories.any { lowValueCategory.containsMatchIn(it) }) return false
        if (a.extract.length < 240 || a.pageLength in 1..1800) return false
        if (directoryLead.containsMatchIn(a.extract.take(260)) && explanationHits(a) < 2) return false
        if (topicOf(a) == "other" && explanationHits(a) == 0 && a.pageLength in 1..6500) return false
    }
    if (a.source == EducationSource.WIKIVOYAGE && (a.extract.length < 320 || explanationHits(a) == 0)) return false
    if (a.source == EducationSource.ARTIC && a.extract.length < 180) return false
    return true
}

internal fun editorialScore(a: WikipediaArticle): Float =
    explanationHits(a) * .48f +
        (a.extract.length.coerceAtMost(700) / 700f) * .55f +
        (a.pageLength.coerceIn(0, 35000) / 35000f) * .30f +
        (if (a.thumbnailWidth != null && a.thumbnailWidth >= 500) .25f else 0f) +
        (if (a.editorial) .35f else 0f)
