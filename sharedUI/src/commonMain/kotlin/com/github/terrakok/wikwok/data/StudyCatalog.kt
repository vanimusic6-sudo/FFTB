package com.github.terrakok.wikwok.data

internal enum class StudySubject(val ru: String, val en: String) {
    COMPUTING("Информатика", "Computing"), ALGEBRA("Алгебра", "Algebra"), PHYSICS("Физика", "Physics")
}
internal enum class StudyVisual { BINARY, LINE, OHM }
internal data class StudyQuestion(val prompt: String, val options: List<String>, val correct: Int, val explanation: String)
internal data class StudyUnit(
    val id: String, val subject: StudySubject, val title: String, val rule: String,
    val explanation: String, val visual: StudyVisual, val questions: List<StudyQuestion>,
    val videoUrl: String? = null, val videoTitle: String? = null
)
internal val studyCatalog = listOf(
    StudyUnit("binary", StudySubject.COMPUTING, "Двоичная система", "Каждый следующий разряд вдвое тяжелее предыдущего.",
        "Компьютер хранит два состояния: 0 и 1. Четыре разряда имеют веса 8, 4, 2 и 1. Сложи веса включённых разрядов.",
        StudyVisual.BINARY, listOf(
            StudyQuestion("Чему равно 1011₂ в десятичной системе?", listOf("9","11","13","15"), 1, "8 + 0 + 2 + 1 = 11."),
            StudyQuestion("Как записать 6 в двоичной системе?", listOf("101","110","111","100"), 1, "4 + 2 = 6, поэтому 110₂."),
            StudyQuestion("Чему равно 1001₂?", listOf("8","10","9","12"), 2, "8 + 1 = 9.")
        ), "https://www.youtube.com/watch?v=uyQmDfDReVo", "Двоичная система счисления с нуля · Умскул (полный урок)"),
    StudyUnit("binary_place", StudySubject.COMPUTING, "Вес разряда", "Вес разряда с номером n справа равен 2ⁿ, начиная с нуля.",
        "Передвинуть единицу на один разряд влево — значит удвоить её значение. Например, 0010₂ = 2, а 0100₂ = 4.",
        StudyVisual.BINARY, listOf(
            StudyQuestion("Какой вес у четвёртого разряда справа?", listOf("4","8","16","2"), 1, "Нумерация с нуля: 2³ = 8."),
            StudyQuestion("Как изменится 0011₂ при сдвиге влево на один разряд?", listOf("Станет 5","Станет 6","Станет 4","Станет 3"), 1, "3 × 2 = 6."),
            StudyQuestion("Чему равно 0100₂?", listOf("2","8","4","1"), 2, "Включён только разряд с весом 4.")
        )),
    StudyUnit("linear", StudySubject.ALGEBRA, "Линейная функция", "y = kx + b. Коэффициент k задаёт наклон, b — пересечение с осью y.",
        "Представь движение по прямой: за каждый шаг x значение y меняется на k. Начальное значение при x = 0 равно b.",
        StudyVisual.LINE, listOf(
            StudyQuestion("Для y = 2x + 3 найди y при x = 4.", listOf("8","10","11","14"), 2, "2 × 4 + 3 = 11."),
            StudyQuestion("Где y = 3x − 2 пересекает ось y?", listOf("−2","3","2","0"), 0, "Подставь x = 0: y = −2."),
            StudyQuestion("У какой функции график убывает?", listOf("y = 2x","y = x + 3","y = −2x + 1","y = 4"), 2, "Отрицательный k означает убывание.")
        )),
    StudyUnit("slope", StudySubject.ALGEBRA, "Наклон прямой", "k = Δy / Δx при Δx ≠ 0.",
        "Если x увеличился на 2, а y на 6, наклон равен 3. Отрицательный наклон означает, что y уменьшается при росте x.",
        StudyVisual.LINE, listOf(
            StudyQuestion("При росте x на 2 значение y увеличилось на 8. Чему равен k?", listOf("2","4","6","8"), 1, "8 / 2 = 4."),
            StudyQuestion("При росте x на 3 значение y уменьшилось на 6. Найди k.", listOf("−3","2","−2","3"), 2, "−6 / 3 = −2."),
            StudyQuestion("Какой наклон у y = 5?", listOf("0","1","5","−5"), 0, "y не меняется при изменении x.")
        )),
    StudyUnit("ohm", StudySubject.PHYSICS, "Закон Ома", "I = U / R для участка с постоянным сопротивлением.",
        "Напряжение создаёт электрическое поле, а сопротивление ограничивает ток. При неизменном R удвоение напряжения удваивает ток.",
        StudyVisual.OHM, listOf(
            StudyQuestion("U = 12 В, R = 4 Ом. Найди I.", listOf("2 А","3 А","4 А","48 А"), 1, "12 / 4 = 3 А."),
            StudyQuestion("Что произойдёт с током при удвоении R и постоянном U?", listOf("Удвоится","Не изменится","Уменьшится вдвое","Уменьшится на 2 А"), 2, "I обратно пропорционален R."),
            StudyQuestion("I = 2 А, R = 5 Ом. Найди U.", listOf("10 В","7 В","2,5 В","3 В"), 0, "U = I × R = 10 В.")
        ), "https://www.youtube.com/watch?v=6Ex772MxG8Y", "Закон Ома: что меняется при постоянном R · Сократий #Shorts"),
    StudyUnit("resistance", StudySubject.PHYSICS, "Сопротивление", "R = U / I при I ≠ 0.",
        "У двух омических проводников при одинаковом напряжении больший ток течёт через проводник с меньшим сопротивлением.",
        StudyVisual.OHM, listOf(
            StudyQuestion("U = 9 В, I = 3 А. Найди R.", listOf("3 Ом","6 Ом","12 Ом","27 Ом"), 0, "R = 9 / 3 = 3 Ом."),
            StudyQuestion("При одинаковом напряжении какой резистор пропускает больший ток?", listOf("10 Ом","8 Ом","4 Ом","12 Ом"), 2, "Меньшее сопротивление даёт больший ток."),
            StudyQuestion("U = 6 В, R = 2 Ом. Найди I.", listOf("2 А","3 А","4 А","12 А"), 1, "I = 6 / 2 = 3 А.")
        ))
)

internal fun studyPriority(correct: Int, attempts: Int): Float =
    if (attempts == 0) .55f else 1f - correct.coerceIn(0, attempts).toFloat() / attempts
