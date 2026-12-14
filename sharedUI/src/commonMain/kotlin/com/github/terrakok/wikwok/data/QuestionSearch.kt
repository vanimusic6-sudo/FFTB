package com.github.terrakok.wikwok.data

/** A lightweight, bilingual question parser. It expands only known concepts;
 * no generated answers and no claims of embedding/LLM semantic retrieval. */
internal object QuestionSearch {
    private val filler = setOf("почему","зачем","как","что","такое","такой","такая","какие","какой","какая","сколько","когда","где","кто",
        "расскажи","объясни","можно","ли","мне","про","пожалуйста","появил","появилась","происходит","работает","устроен",
        "why","how","what","which","who","when","where","does","did","do","is","are","was","were","the","a","an","can","could","would",
        "tell","me","about","explain","please","work","works","happen","happens")
    private val concepts = listOf(
        Triple(listOf("небо","голуб"),"Рэлеевское рассеяние","Rayleigh scattering"),
        Triple(listOf("sky","blue"),"Рэлеевское рассеяние","Rayleigh scattering"),
        Triple(listOf("океан","свет"),"Биолюминесценция","Bioluminescence"),
        Triple(listOf("sea","glow"),"Биолюминесценция","Bioluminescence"),
        Triple(listOf("сн","вид"),"Сновидение","Dream"),
        Triple(listOf("сон","вид"),"Сновидение","Dream"),
        Triple(listOf("dream","sleep"),"Сновидение","Dream"),
        Triple(listOf("кораб","плав"),"Закон Архимеда","Archimedes' principle"),
        Triple(listOf("ship","float"),"Закон Архимеда","Archimedes' principle"),
        Triple(listOf("самол","лет"),"Подъёмная сила","Lift (force)"),
        Triple(listOf("airplane","fly"),"Подъёмная сила","Lift (force)"),
        Triple(listOf("чёрн","дыр"),"Чёрная дыра","Black hole"),
        Triple(listOf("черн","дыр"),"Чёрная дыра","Black hole"),
        Triple(listOf("black","hole"),"Чёрная дыра","Black hole"),
        Triple(listOf("луна","прилив"),"Прилив и отлив","Tide"),
        Triple(listOf("moon","tide"),"Прилив и отлив","Tide"),
        Triple(listOf("магнит","притяг"),"Магнетизм","Magnetism"),
        Triple(listOf("растен","свет"),"Фотосинтез","Photosynthesis"),
        Triple(listOf("plant","light"),"Фотосинтез","Photosynthesis"),
        Triple(listOf("интернет","работ"),"Интернет","Internet"),
        Triple(listOf("птиц","мигр"),"Миграция птиц","Bird migration"),
        Triple(listOf("земл","вращ"),"Вращение Земли","Earth\u0027s rotation"),
        Triple(listOf("гром","молн"),"Молния","Lightning"),
        Triple(listOf("гравитац","врем"),"Гравитационное замедление времени","Gravitational time dilation"),
        Triple(listOf("врем","замедл"),"Замедление времени","Time dilation"),
        Triple(listOf("internet","work"),"Интернет","Internet")
    )
    private fun tokens(value: String) = value.lowercase().replace('ё','е').map { if (it.isLetterOrDigit()) it else ' ' }
        .joinToString("").split(' ').filter { it.isNotBlank() }
    fun isQuestion(text: String): Boolean = text.trim().endsWith("?") ||
        tokens(text).firstOrNull()?.let { it in filler } == true
    fun queries(text: String, language: Language): List<String> {
        val raw = text.trim().take(160)
        if (!isQuestion(raw)) return listOf(raw)
        val words = tokens(raw)
        val normalized = words.joinToString(" ")
        val concept = concepts.firstOrNull { (patterns, _, _) -> patterns.all { normalized.contains(it.replace('ё','е')) } }
        val key = words.filterNot { it in filler }.filter { it.length >= 2 }.take(8).joinToString(" ")
        return listOfNotNull(concept?.let { if (language.code == "ru") it.second else if (language.code == "en") it.third else null },
            key.takeIf { it.isNotBlank() }, raw).distinct().take(3)
    }
    fun rank(query: String, variants: List<String>, items: List<WikipediaArticle>): List<WikipediaArticle> {
        val keys = tokens(query).filterNot { it in filler }.filter { it.length >= 3 }.toSet()
        val concept = variants.firstOrNull().orEmpty()
        fun score(a: WikipediaArticle): Float {
            val title = tokens(a.title).joinToString(" ")
            val body = tokens(a.extract.take(1600)).joinToString(" ")
            val matched = keys.count { key -> title.contains(key.take(5)) }
            val context = keys.count { key -> body.contains(key.take(5)) }
            val exact = if (title == tokens(concept).joinToString(" ")) 8f else 0f
            return exact + matched * 2.4f + context * .65f
        }
        return items.distinctBy { it.identity }.sortedByDescending(::score)
    }
}
